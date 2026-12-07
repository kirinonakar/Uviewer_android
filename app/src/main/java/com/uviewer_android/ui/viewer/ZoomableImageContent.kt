package com.uviewer_android.ui.viewer

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.BitmapImage
import coil3.DrawableImage
import coil3.compose.AsyncImagePainter
import coil3.compose.SubcomposeAsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Size
import okhttp3.HttpUrl.Companion.toHttpUrl

private const val MAX_IMAGE_SCALE = 20f

private fun String.isAnimationCapableImageSource(): Boolean {
    val source = substringBefore('#').lowercase()
    val candidates = buildList {
        add(source.substringBefore('?'))
        source.substringAfter('?', missingDelimiterValue = "")
            .split('&')
            .mapNotNullTo(this) { parameter ->
                parameter.substringAfter('=', missingDelimiterValue = "")
                    .takeIf { it.isNotEmpty() }
            }
    }

    return candidates.any { candidate ->
        val path = candidate.substringBefore('?')
        path.endsWith(".gif") || path.endsWith(".webp") ||
            path.endsWith(".avif") || path.endsWith(".avifs")
    }
}

private fun AsyncImagePainter.State.containsHdrContent(): Boolean {
    val image = (this as? AsyncImagePainter.State.Success)
        ?.result
        ?.image
        ?: return false
    val bitmap = when (image) {
        is BitmapImage -> image.bitmap
        is DrawableImage -> (image.drawable as? BitmapDrawable)?.bitmap
        else -> null
    } ?: return false

    return bitmap.containsHdrContent()
}

private fun ImageRequest.Builder.decodeOriginalImage(source: String): ImageRequest.Builder =
    apply {
        // Keep source pixels for zooming and split pages instead of decoding at layout size.
        size(Size.ORIGINAL)
        precision(Precision.EXACT)
        if (source.isHighPrecisionImageSource()) {
            bitmapConfig(Bitmap.Config.RGBA_F16)
        }
    }

@Composable
fun ZoomableImage(
    imageUrl: String,
    isWebDav: Boolean,
    authHeader: String?,
    serverUrl: String?,
    scale: Float,
    sharpeningAmount: Int,
    onScaleChanged: (Float) -> Unit,
    secondImageUrl: String? = null,
    isSplit: Boolean = false,
    isRight: Boolean = false,
    loadPreview: Boolean = true,
    remoteRevision: String? = null,
    onImageLoaded: (String) -> Unit = {},
    onHdrStatusChanged: (Boolean) -> Unit = {}
) {
    val currentScale by rememberUpdatedState(scale)
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    // Reset offsets when image changes
    LaunchedEffect(imageUrl) {
        offsetX = 0f
        offsetY = 0f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds() // Prevent overlap when zoomed
            .pointerInput(imageUrl) {
                awaitEachGesture {
                    var zoom = 1f
                    var panX = 0f
                    var panY = 0f
                    var pastTouchSlop = false
                    val touchSlop = viewConfiguration.touchSlop

                    awaitFirstDown(requireUnconsumed = false)
                    
                    do {
                        val event = awaitPointerEvent()
                        val canceled = event.changes.any { it.isConsumed }
                        if (!canceled) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()

                            if (!pastTouchSlop) {
                                zoom *= zoomChange
                                panX += panChange.x
                                panY += panChange.y

                                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                val zoomMotion = kotlin.math.abs(1 - zoom) * centroidSize
                                val panMotion = androidx.compose.ui.geometry.Offset(panX, panY).getDistance()

                                if (zoomMotion > touchSlop ||
                                    panMotion > touchSlop
                                ) {
                                    pastTouchSlop = true
                                }
                            }

                            if (pastTouchSlop) {
                                val centroid = event.calculateCentroid(useCurrent = false)
                                
                                // Pan/Zoom Logic combined
                                if (zoomChange != 1f || panChange != androidx.compose.ui.geometry.Offset.Zero) {
                                    val oldScale = currentScale
                                    val newScale = (oldScale * zoomChange).coerceIn(1f, MAX_IMAGE_SCALE)
                                    onScaleChanged(newScale)
                                    
                                    val scaleChange = newScale / oldScale
                                    val width = size.width
                                    val height = size.height
                                    
                                    // Adjust offsets to keep centroid stable during zoom
                                    offsetX = (panChange.x + (offsetX - (centroid.x - width / 2)) * scaleChange + (centroid.x - width / 2))
                                    offsetY = (panChange.y + (offsetY - (centroid.y - height / 2)) * scaleChange + (centroid.y - height / 2))
                                    
                                    val maxOffsetX = (width * (newScale - 1)) / 2
                                    val maxOffsetY = (height * (newScale - 1)) / 2
                                    offsetX = offsetX.coerceIn(-maxOffsetX, maxOffsetX)
                                    offsetY = offsetY.coerceIn(-maxOffsetY, maxOffsetY)
                                    
                                    // Consume events ONLY IF we are zoomed or performing a transform
                                    if (newScale > 1f || zoomChange != 1f) {
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        }
                    } while (!canceled && event.changes.any { it.pressed })
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxSize().graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offsetX,
                translationY = offsetY
            )
        ) {
            val context = LocalContext.current
            
            // Helper to build ImageRequest
            fun buildRequest(url: String): ImageRequest {
                Log.d("ImageViewer", "ZoomableImage: buildRequest: url=$url, isWebDav=$isWebDav")
                val isAnimated = url.isAnimationCapableImageSource()

                // Handle custom schemes (webdav-zip, waiting-file, webdav-7z)
                if (url.contains("://") || url.startsWith("waiting-file:")) {
                     return ImageRequest.Builder(context)
                        .data(android.net.Uri.parse(url))
                        .decodeOriginalImage(url)
                        .crossfade(false)
                        .apply {
                            if (sharpeningAmount > 0 && !isAnimated) {
                                transformations(SharpenTransformation(sharpeningAmount))
                            }
                        }
                        .allowHardware(false)
                        .build()
                }

                val loaderBuilder = if (isWebDav && serverUrl != null) {
                   val fullUrl = try {
                        val baseHttpUrl = serverUrl.trimEnd('/').toHttpUrl()
                        val builder = baseHttpUrl.newBuilder()
                        url.split("/").filter { it.isNotEmpty() }.forEach {
                            builder.addPathSegment(it)
                        }
                        builder.build().toString()
                    } catch (e: Exception) {
                        val trimmedBase = serverUrl.trimEnd('/')
                        val trimmedPath = if (url.startsWith("/")) url else "/$url"
                        trimmedBase + trimmedPath
                    }
                    Log.d("ImageViewer", "ZoomableImage: Built WebDAV URL: $fullUrl")

                    ImageRequest.Builder(context)
                        .data(fullUrl)
                        .apply {
                            if (remoteRevision != null) {
                                val key = "webdav:$fullUrl:$remoteRevision"
                                memoryCacheKey("$key:sharpen=$sharpeningAmount")
                                diskCacheKey(key)
                            }
                            if (authHeader != null) {
                                httpHeaders(NetworkHeaders.Builder().set("Authorization", authHeader).build())
                                Log.d("ImageViewer", "ZoomableImage: Added Authorization header.")
                            }
                        }
                } else {
                    Log.d("ImageViewer", "ZoomableImage: Requesting Local: $url")
                    ImageRequest.Builder(context)
                        .data(java.io.File(url))
                }
                
                return loaderBuilder
                    .decodeOriginalImage(url)
                    .crossfade(false)
                    .apply {
                        // Transformations break animation playback, including animated AVIF.
                        if (sharpeningAmount > 0 && !isAnimated) {
                            transformations(SharpenTransformation(sharpeningAmount))
                        }
                    }
                    .allowHardware(false) // Disable hardware bitmaps to prevent potential black screen issues
                    .build()
            }
            


            val imageRequest = remember(imageUrl, isWebDav, authHeader, serverUrl, sharpeningAmount, remoteRevision) {
                buildRequest(imageUrl)
            }

            coil3.compose.SubcomposeAsyncImage(
                model = imageRequest,
                contentDescription = null,
                filterQuality = if (sharpeningAmount > 0) FilterQuality.High else FilterQuality.Medium,
                onState = { state ->
                    onHdrStatusChanged(state.containsHdrContent())
                    if (state is AsyncImagePainter.State.Success) onImageLoaded(imageUrl)
                },
                modifier = Modifier.fillMaxSize()
            ) {
                val state = painter.state.collectAsState().value
                when (state) {
                    is coil3.compose.AsyncImagePainter.State.Loading -> {
                        ImageLoadingPreview(imageRequest, loadPreview, isSplit, isRight)
                    }
                    is coil3.compose.AsyncImagePainter.State.Error -> {
                        val errorMsg = state.result.throwable.message ?: "Unknown error"
                        Log.e("ImageViewer", "Failed to load image: $imageUrl", state.result.throwable)
                        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Image Error", color = Color.Red, style = MaterialTheme.typography.bodyMedium)
                                Text(imageUrl.substringAfterLast("/"), color = Color.White, style = MaterialTheme.typography.labelMedium)
                                Text(errorMsg, color = Color.Gray, style = MaterialTheme.typography.labelSmall, maxLines = 3)
                            }
                        }
                    }
                    is coil3.compose.AsyncImagePainter.State.Success -> {
                        ViewerImageContent(state.painter, isSplit, isRight)
                    }
                    else -> {}
                }
            }
        }
    }
}

@Composable
fun ZoomableDualImage(
    firstImageUrl: String?,
    secondImageUrl: String?,
    isWebDav: Boolean,
    authHeader: String?,
    serverUrl: String?,
    scale: Float,
    sharpeningAmount: Int,
    onScaleChanged: (Float) -> Unit,
    loadPreview: Boolean = true,
    firstRevision: String? = null,
    secondRevision: String? = null,
    onImageLoaded: (String) -> Unit = {},
    onHdrStatusChanged: (String, Boolean) -> Unit = { _, _ -> }
) {
    val currentScale by rememberUpdatedState(scale)
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(firstImageUrl, secondImageUrl) {
        offsetX = 0f
        offsetY = 0f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds() // Prevent overlap when zoomed
            .pointerInput(firstImageUrl, secondImageUrl) {
               awaitEachGesture {
                    var zoom = 1f
                    var panX = 0f
                    var panY = 0f
                    var pastTouchSlop = false
                    val touchSlop = viewConfiguration.touchSlop

                    awaitFirstDown(requireUnconsumed = false)
                    
                    do {
                        val event = awaitPointerEvent()
                        val canceled = event.changes.any { it.isConsumed }
                        if (!canceled) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()

                            if (!pastTouchSlop) {
                                zoom *= zoomChange
                                panX += panChange.x
                                panY += panChange.y

                                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                val zoomMotion = kotlin.math.abs(1 - zoom) * centroidSize
                                val panMotion = androidx.compose.ui.geometry.Offset(panX, panY).getDistance()

                                if (zoomMotion > touchSlop ||
                                    panMotion > touchSlop
                                ) {
                                    pastTouchSlop = true
                                }
                            }

                            if (pastTouchSlop) {
                                val centroid = event.calculateCentroid(useCurrent = false)
                                
                                if (zoomChange != 1f || panChange != androidx.compose.ui.geometry.Offset.Zero) {
                                    val oldScale = currentScale
                                    val newScale = (oldScale * zoomChange).coerceIn(1f, MAX_IMAGE_SCALE)
                                    onScaleChanged(newScale)
                                    
                                    val scaleChange = newScale / oldScale
                                    val width = size.width
                                    val height = size.height
                                    
                                     offsetX = (panChange.x + (offsetX - (centroid.x - width / 2)) * scaleChange + (centroid.x - width / 2))
                                     offsetY = (panChange.y + (offsetY - (centroid.y - height / 2)) * scaleChange + (centroid.y - height / 2))
                                     
                                     val maxOffsetX = (width * (newScale - 1)) / 2
                                     val maxOffsetY = (height * (newScale - 1)) / 2
                                     offsetX = offsetX.coerceIn(-maxOffsetX, maxOffsetX)
                                     offsetY = offsetY.coerceIn(-maxOffsetY, maxOffsetY)
                                     
                                    if (newScale > 1f || zoomChange != 1f) {
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        }
                    } while (!canceled && event.changes.any { it.pressed })
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxSize().graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offsetX,
                translationY = offsetY
            )
        ) {
            val context = LocalContext.current
            
            // Helper to build ImageRequest
            fun buildRequest(url: String, revision: String?): ImageRequest {
                Log.d("ImageViewer", "ZoomableDualImage: buildRequest: url=$url, isWebDav=$isWebDav")
                val isAnimated = url.isAnimationCapableImageSource()

                // Handle custom schemes (webdav-zip, waiting-file, webdav-7z)
                if (url.contains("://") || url.startsWith("waiting-file:")) {
                     return ImageRequest.Builder(context)
                        .data(android.net.Uri.parse(url))
                        .decodeOriginalImage(url)
                        .crossfade(false)
                        .apply {
                            if (sharpeningAmount > 0 && !isAnimated) {
                                transformations(SharpenTransformation(sharpeningAmount))
                            }
                        }
                        .allowHardware(false)
                        .build()
                }
                
                val loaderBuilder = if (isWebDav && serverUrl != null) {
                   val fullUrl = try {
                        val baseHttpUrl = serverUrl.trimEnd('/').toHttpUrl()
                        val builder = baseHttpUrl.newBuilder()
                        url.split("/").filter { it.isNotEmpty() }.forEach {
                            builder.addPathSegment(it)
                        }
                        builder.build().toString()
                    } catch (e: Exception) {
                        val trimmedBase = serverUrl.trimEnd('/')
                        val trimmedPath = if (url.startsWith("/")) url else "/$url"
                        trimmedBase + trimmedPath
                    }

                    Log.d("ImageViewer", "ZoomableDualImage: Built WebDAV URL (Dual): $fullUrl")
                    ImageRequest.Builder(context)
                        .data(fullUrl)
                        .apply {
                            if (revision != null) {
                                val key = "webdav:$fullUrl:$revision"
                                memoryCacheKey("$key:sharpen=$sharpeningAmount")
                                diskCacheKey(key)
                            }
                            if (authHeader != null) {
                                httpHeaders(NetworkHeaders.Builder().set("Authorization", authHeader).build())
                                Log.d("ImageViewer", "ZoomableDualImage: Added Authorization header.")
                            }
                        }
                } else {
                    Log.d("ImageViewer", "ZoomableDualImage: Requesting Local (Dual): $url")
                    ImageRequest.Builder(context)
                        .data(java.io.File(url))
                }

                return loaderBuilder
                    .decodeOriginalImage(url)
                    .crossfade(false)
                    .apply {
                        // Transformations break animation playback, including animated AVIF.
                        if (sharpeningAmount > 0 && !isAnimated) {
                            transformations(SharpenTransformation(sharpeningAmount))
                        }
                    }
                    .allowHardware(false)
                    .build()
            }



            val firstImageRequest = remember(firstImageUrl, isWebDav, authHeader, serverUrl, sharpeningAmount, firstRevision) {
                firstImageUrl?.let { buildRequest(it, firstRevision) }
            }

            val secondImageRequest = remember(secondImageUrl, isWebDav, authHeader, serverUrl, sharpeningAmount, secondRevision) {
                secondImageUrl?.let { buildRequest(it, secondRevision) }
            }

            if (firstImageUrl != null && firstImageRequest != null) {
                coil3.compose.SubcomposeAsyncImage(
                    model = firstImageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterEnd,
                    filterQuality = if (sharpeningAmount > 0) FilterQuality.High else FilterQuality.Medium,
                    onLoading = { onHdrStatusChanged(firstImageUrl, false) },
                    onSuccess = { state ->
                        onHdrStatusChanged(firstImageUrl, state.containsHdrContent())
                        onImageLoaded(firstImageUrl)
                    },
                    onError = { onHdrStatusChanged(firstImageUrl, false) },
                    loading = {
                        ImageLoadingPreview(firstImageRequest, loadPreview, alignment = Alignment.CenterEnd)
                    },
                    error = { state ->
                        val errorMsg = state.result.throwable.message ?: "Unknown error"
                        Log.e("ImageViewer", "Failed to load image 1 (Dual): $firstImageUrl", state.result.throwable)
                        Box(Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Error", color = Color.Red, style = MaterialTheme.typography.labelSmall)
                                Text(errorMsg, color = Color.Gray, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            
            if (secondImageUrl != null && secondImageRequest != null) {
                coil3.compose.SubcomposeAsyncImage(
                    model = secondImageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    filterQuality = if (sharpeningAmount > 0) FilterQuality.High else FilterQuality.Medium,
                    onLoading = { onHdrStatusChanged(secondImageUrl, false) },
                    onSuccess = { state ->
                        onHdrStatusChanged(secondImageUrl, state.containsHdrContent())
                        onImageLoaded(secondImageUrl)
                    },
                    onError = { onHdrStatusChanged(secondImageUrl, false) },
                    loading = {
                        ImageLoadingPreview(secondImageRequest, loadPreview, alignment = Alignment.CenterStart)
                    },
                    error = { state ->
                        val errorMsg = state.result.throwable.message ?: "Unknown error"
                        Log.e("ImageViewer", "Failed to load image 2 (Dual): $secondImageUrl", state.result.throwable)
                        Box(Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Error", color = Color.Red, style = MaterialTheme.typography.labelSmall)
                                Text(errorMsg, color = Color.Gray, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}


/** Build the same request as the pager views for an image inside the continuous list. */
private fun buildVerticalImageRequest(
    context: android.content.Context,
    url: String,
    isWebDav: Boolean,
    authHeader: String?,
    serverUrl: String?,
    sharpeningAmount: Int,
    remoteRevision: String?
): ImageRequest {
    val isAnimated = url.isAnimationCapableImageSource()

    // Handle custom schemes (webdav-zip, waiting-file, webdav-7z)
    if (url.contains("://") || url.startsWith("waiting-file:")) {
        return ImageRequest.Builder(context)
            .data(android.net.Uri.parse(url))
            .decodeOriginalImage(url)
            .crossfade(false)
            .apply {
                if (sharpeningAmount > 0 && !isAnimated) {
                    transformations(SharpenTransformation(sharpeningAmount))
                }
            }
            .allowHardware(false)
            .build()
    }

    val loaderBuilder = if (isWebDav && serverUrl != null) {
        val fullUrl = try {
            val baseHttpUrl = serverUrl.trimEnd('/').toHttpUrl()
            val builder = baseHttpUrl.newBuilder()
            url.split("/").filter { it.isNotEmpty() }.forEach {
                builder.addPathSegment(it)
            }
            builder.build().toString()
        } catch (e: Exception) {
            val trimmedBase = serverUrl.trimEnd('/')
            val trimmedPath = if (url.startsWith("/")) url else "/$url"
            trimmedBase + trimmedPath
        }

        ImageRequest.Builder(context)
            .data(fullUrl)
            .apply {
                if (remoteRevision != null) {
                    val key = "webdav:$fullUrl:$remoteRevision"
                    memoryCacheKey("$key:sharpen=$sharpeningAmount")
                    diskCacheKey(key)
                }
                if (authHeader != null) {
                    httpHeaders(NetworkHeaders.Builder().set("Authorization", authHeader).build())
                }
            }
    } else {
        ImageRequest.Builder(context)
            .data(java.io.File(url))
    }

    return loaderBuilder
        .decodeOriginalImage(url)
        .crossfade(false)
        .apply {
            if (sharpeningAmount > 0 && !isAnimated) {
                transformations(SharpenTransformation(sharpeningAmount))
            }
        }
        .allowHardware(false)
        .build()
}

/** A full-width image used by the PDF-like continuous vertical reading mode. */
@Composable
internal fun VerticalContinuousImage(
    imageUrl: String,
    isWebDav: Boolean,
    authHeader: String?,
    serverUrl: String?,
    sharpeningAmount: Int,
    remoteRevision: String? = null,
    onImageLoaded: (String) -> Unit = {},
    onHdrStatusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageRequest = remember(imageUrl, isWebDav, authHeader, serverUrl, sharpeningAmount, remoteRevision) {
        buildVerticalImageRequest(context, imageUrl, isWebDav, authHeader, serverUrl, sharpeningAmount, remoteRevision)
    }

    SubcomposeAsyncImage(
        model = imageRequest,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        filterQuality = if (sharpeningAmount > 0) FilterQuality.High else FilterQuality.Medium,
        onState = { imageState ->
            onHdrStatusChanged(imageState.containsHdrContent())
            if (imageState is AsyncImagePainter.State.Success) onImageLoaded(imageUrl)
        },
        modifier = modifier
    ) {
        val imageState = painter.state.collectAsState().value
        when (imageState) {
            is AsyncImagePainter.State.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp)
                }
            }
            is AsyncImagePainter.State.Error -> {
                val errorMsg = imageState.result.throwable.message ?: "Unknown error"
                Log.e("ImageViewer", "Failed to load image: $imageUrl", imageState.result.throwable)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Image Error", color = Color.Red, style = MaterialTheme.typography.bodyMedium)
                        Text(imageUrl.substringAfterLast("/"), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        Text(errorMsg, color = Color.Gray, style = MaterialTheme.typography.labelSmall, maxLines = 3)
                    }
                }
            }
            is AsyncImagePainter.State.Success -> {
                val intrinsic = imageState.painter.intrinsicSize
                val aspectRatio = if (
                    intrinsic.width > 0f && intrinsic.height > 0f &&
                    intrinsic.width.isFinite() && intrinsic.height.isFinite()
                ) {
                    intrinsic.width / intrinsic.height
                } else {
                    0.72f
                }
                Image(
                    painter = imageState.painter,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio),
                    contentScale = ContentScale.FillWidth
                )
            }
            else -> {}
        }
    }
}
