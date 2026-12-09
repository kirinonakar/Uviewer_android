package com.uviewer_android.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.res.stringResource
import com.uviewer_android.R
import com.uviewer_android.data.repository.UserPreferencesRepository
import com.uviewer_android.data.llm.LlmProvider
import com.uviewer_android.data.llm.LlmModelOption
import com.uviewer_android.data.llm.LlmPromptPreset
import com.uviewer_android.data.llm.LlmThinkingLevel
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Palette
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.uviewer_android.data.WebDavServer
import com.uviewer_android.data.repository.FileRepository
import com.uviewer_android.ui.AppViewModelProvider
import com.uviewer_android.ui.theme.SettingsBackground
import com.uviewer_android.ui.theme.SettingsCard
import androidx.compose.foundation.isSystemInDarkTheme


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory)
) {
    val backupActions = rememberSettingsBackupActions(viewModel)
    val servers by viewModel.servers.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val fontSize by viewModel.fontSize.collectAsState()
    val fontFamily by viewModel.fontFamily.collectAsState()
    val docBackgroundColor by viewModel.docBackgroundColor.collectAsState()
    val appLanguage by viewModel.appLanguage.collectAsState()
    val systemLanguage by viewModel.systemLanguage.collectAsState()
    val invertImageControl by viewModel.invertImageControl.collectAsState()
    val dualPageOrder by viewModel.dualPageOrder.collectAsState()
    val customDocBackgroundColor by viewModel.customDocBackgroundColor.collectAsState()
    val customDocTextColor by viewModel.customDocTextColor.collectAsState()

    val persistZoom by viewModel.persistZoom.collectAsState()
    val sharpeningAmount by viewModel.sharpeningAmount.collectAsState()
    val imageViewMode by viewModel.imageViewMode.collectAsState()
    val volumeKeyPaging by viewModel.volumeKeyPaging.collectAsState()
    val cacheSize by viewModel.cacheSize.collectAsState()
    val maxCacheSize by viewModel.maxCacheSize.collectAsState()
    val llmProvider by viewModel.llmProvider.collectAsState()
    val llmModelName by viewModel.llmModelName.collectAsState()
    val llmThinkingLevel by viewModel.llmThinkingLevel.collectAsState()
    val llmApiKeyConfigured by viewModel.llmApiKeyConfigured.collectAsState()
    val llmModels by viewModel.llmModels.collectAsState()
    val llmModelsLoading by viewModel.llmModelsLoading.collectAsState()
    val llmModelsError by viewModel.llmModelsError.collectAsState()
    val llmSystemPrompt by viewModel.llmSystemPrompt.collectAsState()
    val llmPromptPresets by viewModel.llmPromptPresets.collectAsState()
    val selectedLlmPromptPresetId by viewModel.selectedLlmPromptPresetId.collectAsState()


    var showAddDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showFontDialog by remember { mutableStateOf(false) }
    var showDocBgDialog by remember { mutableStateOf(false) }
    var showAppLanguageDialog by remember { mutableStateOf(false) }
    var showSystemLanguageDialog by remember { mutableStateOf(false) }
    var showDualPageOrderDialog by remember { mutableStateOf(false) }
    var showImageViewModeDialog by remember { mutableStateOf(false) }
    var showCacheLimitDialog by remember { mutableStateOf(false) }
    var showLlmProviderDialog by remember { mutableStateOf(false) }
    var showLlmModelDialog by remember { mutableStateOf(false) }
    var showLlmThinkingDialog by remember { mutableStateOf(false) }
    var showLlmApiKeyDialog by remember { mutableStateOf(false) }
    var showLlmPromptDialog by remember { mutableStateOf(false) }


    val isDark = isSystemInDarkTheme() || themeMode == UserPreferencesRepository.THEME_DARK
    val backgroundColor = if (isDark) MaterialTheme.colorScheme.background else SettingsBackground
    val cardColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f) else SettingsCard

    Scaffold(
        containerColor = backgroundColor,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = backgroundColor,
                shadowElevation = 0.dp
            ) {

                TopAppBar(
                    windowInsets = WindowInsets.statusBars,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        scrolledContainerColor = androidx.compose.ui.graphics.Color.Transparent
                    ),
                    title = { Text(stringResource(R.string.title_settings), style = MaterialTheme.typography.titleMedium) }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item {
                SettingsGroup(title = stringResource(R.string.section_appearance), color = cardColor, tonalElevation = if (isDark) 1.dp else 0.dp) {
                    val themeLabel = when (themeMode) {
                        UserPreferencesRepository.THEME_LIGHT -> stringResource(R.string.theme_light)
                        UserPreferencesRepository.THEME_DARK -> stringResource(R.string.theme_dark)
                        else -> stringResource(R.string.theme_system)
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.theme)) },
                        supportingContent = { Text(themeLabel) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showThemeDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    val appLanguageLabel = when (appLanguage) {
                        UserPreferencesRepository.LANG_EN -> stringResource(R.string.lang_en)
                        UserPreferencesRepository.LANG_KO -> stringResource(R.string.lang_ko)
                        UserPreferencesRepository.LANG_JA -> stringResource(R.string.lang_ja)
                        else -> stringResource(R.string.lang_system)
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.language)) },
                        supportingContent = { Text(appLanguageLabel) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showAppLanguageDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    val systemLanguageLabel = when (systemLanguage) {
                        UserPreferencesRepository.LANG_EN -> stringResource(R.string.lang_en)
                        UserPreferencesRepository.LANG_KO -> stringResource(R.string.lang_ko)
                        UserPreferencesRepository.LANG_JA -> stringResource(R.string.lang_ja)
                        else -> stringResource(R.string.lang_system)
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.language_system)) },
                        supportingContent = { Text(systemLanguageLabel) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showSystemLanguageDialog = true }
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.section_llm), color = cardColor, tonalElevation = if (isDark) 1.dp else 0.dp) {
                    val providerLabel = when (llmProvider) {
                        LlmProvider.GOOGLE -> stringResource(R.string.llm_provider_google)
                        LlmProvider.OLLAMA_CLOUD -> stringResource(R.string.llm_provider_ollama_cloud)
                        LlmProvider.OPENCODE_GO -> stringResource(R.string.llm_provider_opencode_go)
                        LlmProvider.ZEN -> stringResource(R.string.llm_provider_zen)
                    }
                    val thinkingLabel = when (llmThinkingLevel) {
                        LlmThinkingLevel.DEFAULT -> stringResource(R.string.llm_thinking_default)
                        LlmThinkingLevel.NONE -> stringResource(R.string.llm_thinking_none)
                        LlmThinkingLevel.MINIMAL -> stringResource(R.string.llm_thinking_minimal)
                        LlmThinkingLevel.LOW -> stringResource(R.string.llm_thinking_low)
                        LlmThinkingLevel.MEDIUM -> stringResource(R.string.llm_thinking_medium)
                        LlmThinkingLevel.HIGH -> stringResource(R.string.llm_thinking_high)
                        LlmThinkingLevel.XHIGH -> stringResource(R.string.llm_thinking_xhigh)
                        LlmThinkingLevel.MAX -> stringResource(R.string.llm_thinking_max)
                    }
                    val promptPresetName = llmPromptPresets
                        .firstOrNull { it.id == selectedLlmPromptPresetId }
                        ?.name
                        ?: stringResource(R.string.llm_prompt_custom)
                    val apiKeyStatus = when {
                        llmApiKeyConfigured -> stringResource(R.string.llm_api_key_configured)
                        llmProvider == LlmProvider.ZEN -> stringResource(R.string.llm_api_key_public)
                        else -> stringResource(R.string.llm_api_key_not_configured)
                    }

                    ListItem(
                        headlineContent = { Text(stringResource(R.string.llm_provider)) },
                        supportingContent = { Text(providerLabel) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showLlmProviderDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.llm_model_name)) },
                        supportingContent = { Text(llmModelName, maxLines = 1) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showLlmModelDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.llm_thinking_level)) },
                        supportingContent = { Text(thinkingLabel) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showLlmThinkingDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.llm_api_key)) },
                        supportingContent = {
                            Text(apiKeyStatus)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showLlmApiKeyDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.llm_system_prompt)) },
                        supportingContent = {
                            Column {
                                Text(promptPresetName)
                                Text(
                                    llmSystemPrompt,
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showLlmPromptDialog = true }
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.section_reading), color = cardColor, tonalElevation = if (isDark) 1.dp else 0.dp) {
                    val docBgLabel = when (docBackgroundColor) {
                        UserPreferencesRepository.DOC_BG_WHITE -> stringResource(R.string.doc_bg_white)
                        UserPreferencesRepository.DOC_BG_SEPIA -> stringResource(R.string.doc_bg_sepia)
                        UserPreferencesRepository.DOC_BG_DARK -> stringResource(R.string.doc_bg_dark)
                        UserPreferencesRepository.DOC_BG_COMFORT -> stringResource(R.string.doc_bg_comfort)
                        UserPreferencesRepository.DOC_BG_CUSTOM -> stringResource(R.string.doc_bg_custom)
                        else -> stringResource(R.string.doc_bg_white)
                    }

                    ListItem(
                        headlineContent = { Text(stringResource(R.string.document_background)) },
                        supportingContent = { Text(docBgLabel) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showDocBgDialog = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    
                    var showCustomColorDialog by remember { mutableStateOf(false) }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.manual_color_picker)) },
                        supportingContent = { Text("${stringResource(R.string.background_color)}: $customDocBackgroundColor, ${stringResource(R.string.text_color)}: $customDocTextColor") },
                        trailingContent = { Icon(Icons.Default.Palette, contentDescription = null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showCustomColorDialog = true }
                    )
                    
                    if (showCustomColorDialog) {
                        com.uviewer_android.ui.theme.UviewerAlertDialog(
                            onDismissRequest = { showCustomColorDialog = false },
                            shape = RoundedCornerShape(28.dp),
                            title = { Text(stringResource(R.string.manual_color_picker)) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Text(stringResource(R.string.text_color), style = MaterialTheme.typography.labelMedium)
                                    HSLColorPicker(
                                        initialColor = customDocTextColor,
                                        onColorChanged = { viewModel.setCustomDocTextColor(it) }
                                    )
                                    
                                    Text(stringResource(R.string.background_color), style = MaterialTheme.typography.labelMedium)
                                    HSLColorPicker(
                                        initialColor = customDocBackgroundColor,
                                        onColorChanged = { viewModel.setCustomDocBackgroundColor(it) }
                                    )
                                    
                                    Spacer(Modifier.height(8.dp))
                                    Text("Preview:", style = MaterialTheme.typography.labelMedium)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(60.dp)
                                            .background(
                                                try { Color(android.graphics.Color.parseColor(customDocBackgroundColor)) } catch (e: Exception) { Color.White },
                                                shape = MaterialTheme.shapes.small
                                            )
                                            .padding(8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "Sample Text",
                                            color = try { Color(android.graphics.Color.parseColor(customDocTextColor)) } catch (e: Exception) { Color.Black }
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { showCustomColorDialog = false }) { Text(stringResource(R.string.confirm)) }
                            }
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.font_size_fmt, fontSize), style = MaterialTheme.typography.bodyMedium)
                        val fontSizeInteractionSource = remember { MutableInteractionSource() }
                        Slider(
                            value = fontSize.toFloat(),
                            onValueChange = { viewModel.setFontSize(it.toInt()) },
                            valueRange = 12f..36f,
                            thumb = {
                                SliderDefaults.Thumb(
                                    interactionSource = remember { MutableInteractionSource() },
                                    thumbSize = androidx.compose.ui.unit.DpSize(16.dp, 16.dp),
                                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary)
                                )
                            },
                            track = { sliderState ->
                                SliderDefaults.Track(
                                    sliderState = sliderState,
                                    modifier = Modifier.height(4.dp),
                                    colors = SliderDefaults.colors(
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                        inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                )
                            },
                            interactionSource = fontSizeInteractionSource
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    val fontLabel = when(fontFamily) {
                        "serif" -> stringResource(R.string.font_serif)
                        "sans-serif" -> stringResource(R.string.font_sans_serif)
                        "monospace" -> stringResource(R.string.font_monospace)
                        else -> stringResource(R.string.font_default)
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.font_family)) },
                        supportingContent = { Text(fontLabel) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showFontDialog = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.volume_key_paging)) },
                        trailingContent = {
                            Switch(
                                checked = volumeKeyPaging,
                                onCheckedChange = { viewModel.setVolumeKeyPaging(it) }
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.section_image_viewer), color = cardColor, tonalElevation = if (isDark) 1.dp else 0.dp) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.persist_zoom)) },
                        supportingContent = { Text(stringResource(R.string.persist_zoom_desc)) },
                        trailingContent = {
                            Switch(
                                checked = persistZoom,
                                onCheckedChange = { viewModel.setPersistZoom(it) }
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.sharpening_amount_fmt, sharpeningAmount), style = MaterialTheme.typography.bodyMedium)
                        val sharpeningInteractionSource = remember { MutableInteractionSource() }
                        Slider(
                            value = sharpeningAmount.toFloat(),
                            onValueChange = { viewModel.setSharpeningAmount(it.toInt()) },
                            valueRange = 0f..10f,
                            thumb = {
                                SliderDefaults.Thumb(
                                    interactionSource = remember { MutableInteractionSource() },
                                    thumbSize = androidx.compose.ui.unit.DpSize(16.dp, 16.dp),
                                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary)
                                )
                            },
                            track = { sliderState ->
                                SliderDefaults.Track(
                                    sliderState = sliderState,
                                    modifier = Modifier.height(4.dp),
                                    colors = SliderDefaults.colors(
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                        inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                )
                            },
                            interactionSource = sharpeningInteractionSource
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    ListItem(
                        headlineContent = { Text(stringResource(R.string.invert_image_control)) },
                        supportingContent = { Text(stringResource(R.string.invert_image_control_desc)) },
                        trailingContent = {
                            Switch(
                                checked = invertImageControl,
                                onCheckedChange = { viewModel.setInvertImageControl(it) }
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    val orderLabel = if (dualPageOrder == 0) stringResource(R.string.dual_page_ltr) else stringResource(R.string.dual_page_rtl)
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.dual_page_order)) },
                        supportingContent = { Text(orderLabel) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showDualPageOrderDialog = true }
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    val modeLabel = when(imageViewMode) {
                        0 -> stringResource(R.string.image_view_single)
                        1 -> stringResource(R.string.image_view_dual)
                        2 -> stringResource(R.string.image_view_split)
                        3 -> stringResource(R.string.image_view_vertical)
                        else -> stringResource(R.string.image_view_single)
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.image_view_mode)) },
                        supportingContent = { Text(modeLabel) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showImageViewModeDialog = true }
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.section_storage), color = cardColor, tonalElevation = if (isDark) 1.dp else 0.dp) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.app_cache)) },
                        supportingContent = { Text(stringResource(R.string.cache_size_fmt, cacheSize)) },
                        trailingContent = {
                            TextButton(onClick = { viewModel.clearCache() }) {
                                Text(stringResource(R.string.clear_cache))
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    ListItem(
                        headlineContent = { Text(stringResource(R.string.cache_limit)) },
                        supportingContent = { Text(FileRepository.formatFileSize(maxCacheSize)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showCacheLimitDialog = true }
                    )
                }
            }

            item {
                SettingsGroup(title = stringResource(R.string.section_webdav), color = cardColor, tonalElevation = if (isDark) 1.dp else 0.dp) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.add_server_menu), color = MaterialTheme.colorScheme.primary) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { showAddDialog = true }
                    )

                    if (servers.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                    
                    servers.forEachIndexed { index, server ->
                        ServerItemRow(
                            server = server,
                            onDelete = { viewModel.deleteServer(server) }
                        )
                        if (index < servers.size - 1) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
            item {
                SettingsBackupSection(backupActions, cardColor, isDark)
            }
        }

        if (showAddDialog) {
            AddServerDialog(
                onDismiss = { showAddDialog = false },
                onAdd = { name, url, user, pass ->
                    viewModel.addServer(name, url, user, pass)
                    showAddDialog = false
                }
            )
        }

        if (showThemeDialog) {
            ThemeSelectionDialog(
                currentMode = themeMode,
                onDismiss = { showThemeDialog = false },
                onSelect = { mode ->
                    viewModel.setThemeMode(mode)
                    showThemeDialog = false
                }
            )
        }

        if (showFontDialog) {
            FontSelectionDialog(
                currentFamily = fontFamily,
                onDismiss = { showFontDialog = false },
                onSelect = { family ->
                    viewModel.setFontFamily(family)
                    showFontDialog = false
                }
            )
        }

        if (showDocBgDialog) {
            DocBgSelectionDialog(
                currentBg = docBackgroundColor,
                onDismiss = { showDocBgDialog = false },
                onSelect = { bg ->
                    viewModel.setDocBackgroundColor(bg)
                    showDocBgDialog = false
                }
            )
        }

        if (showAppLanguageDialog) {
            LanguageSelectionDialog(
                title = stringResource(R.string.select_language),
                currentLanguage = appLanguage,
                onDismiss = { showAppLanguageDialog = false },
                onSelect = { lang ->
                    viewModel.setAppLanguage(lang)
                    showAppLanguageDialog = false
                }
            )
        }

        if (showSystemLanguageDialog) {
            LanguageSelectionDialog(
                title = stringResource(R.string.select_system_language),
                currentLanguage = systemLanguage,
                onDismiss = { showSystemLanguageDialog = false },
                onSelect = { lang ->
                    viewModel.setSystemLanguage(lang)
                    showSystemLanguageDialog = false
                }
            )
        }

        if (showDualPageOrderDialog) {
            DualPageOrderSelectionDialog(
                currentOrder = dualPageOrder,
                onDismiss = { showDualPageOrderDialog = false },
                onSelect = { order ->
                    viewModel.setDualPageOrder(order)
                    showDualPageOrderDialog = false
                }
            )
        }

        if (showImageViewModeDialog) {
            ImageViewModeSelectionDialog(
                currentMode = imageViewMode,
                onDismiss = { showImageViewModeDialog = false },
                onSelect = { mode ->
                    viewModel.setImageViewMode(mode)
                    showImageViewModeDialog = false
                }
            )
        }

        if (showCacheLimitDialog) {
            CacheLimitSelectionDialog(
                currentLimit = maxCacheSize,
                onDismiss = { showCacheLimitDialog = false },
                onSelect = { limit ->
                    viewModel.setMaxCacheSize(limit)
                    showCacheLimitDialog = false
                }
            )
        }

        if (showLlmProviderDialog) {
            LlmProviderSelectionDialog(
                currentProvider = llmProvider,
                onDismiss = { showLlmProviderDialog = false },
                onSelect = { provider ->
                    viewModel.setLlmProvider(provider)
                    showLlmProviderDialog = false
                }
            )
        }

        if (showLlmModelDialog) {
            LlmModelNameDialog(
                currentModelName = llmModelName,
                models = llmModels,
                isLoadingModels = llmModelsLoading,
                modelLoadError = llmModelsError,
                onDismiss = { showLlmModelDialog = false },
                onLoadModels = viewModel::loadLlmModels,
                onSave = { modelName ->
                    viewModel.setLlmModelName(modelName)
                    showLlmModelDialog = false
                }
            )
        }

        if (showLlmThinkingDialog) {
            LlmThinkingLevelSelectionDialog(
                provider = llmProvider,
                modelName = llmModelName,
                currentLevel = llmThinkingLevel,
                onDismiss = { showLlmThinkingDialog = false },
                onSelect = { level ->
                    viewModel.setLlmThinkingLevel(level)
                    showLlmThinkingDialog = false
                }
            )
        }

        if (showLlmApiKeyDialog) {
            LlmApiKeyDialog(
                provider = llmProvider,
                isConfigured = llmApiKeyConfigured,
                onDismiss = { showLlmApiKeyDialog = false },
                onSave = { apiKey ->
                    viewModel.saveLlmApiKey(apiKey)
                    showLlmApiKeyDialog = false
                },
                onClear = {
                    viewModel.clearLlmApiKey()
                    showLlmApiKeyDialog = false
                }
            )
        }

        if (showLlmPromptDialog) {
            LlmPromptPresetDialog(
                currentPrompt = llmSystemPrompt,
                presets = llmPromptPresets,
                selectedPresetId = selectedLlmPromptPresetId,
                onDismiss = { showLlmPromptDialog = false },
                onSelectPreset = { presetId ->
                    viewModel.selectLlmPromptPreset(presetId)
                    showLlmPromptDialog = false
                },
                onSavePrompt = { prompt ->
                    viewModel.setLlmSystemPrompt(prompt)
                    showLlmPromptDialog = false
                },
                onSavePreset = { name, prompt ->
                    viewModel.saveLlmPromptPreset(name, prompt)
                    showLlmPromptDialog = false
                },
                onDeletePreset = viewModel::deleteLlmPromptPreset
            )
        }
    }
}


@Composable
fun LlmProviderSelectionDialog(
    currentProvider: LlmProvider,
    onDismiss: () -> Unit,
    onSelect: (LlmProvider) -> Unit
) {
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.select_llm_provider)) },
        text = {
            Column {
                LlmProvider.entries.forEach { provider ->
                    ThemeOptionRow(
                        label = when (provider) {
                            LlmProvider.GOOGLE -> stringResource(R.string.llm_provider_google)
                            LlmProvider.OLLAMA_CLOUD -> stringResource(R.string.llm_provider_ollama_cloud)
                            LlmProvider.OPENCODE_GO -> stringResource(R.string.llm_provider_opencode_go)
                            LlmProvider.ZEN -> stringResource(R.string.llm_provider_zen)
                        },
                        mode = provider.storageKey,
                        currentMode = currentProvider.storageKey,
                        onSelect = { onSelect(provider) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun LlmModelNameDialog(
    currentModelName: String,
    models: List<LlmModelOption>,
    isLoadingModels: Boolean,
    modelLoadError: String?,
    onDismiss: () -> Unit,
    onLoadModels: () -> Unit,
    onSave: (String) -> Unit
) {
    var modelName by remember(currentModelName) { mutableStateOf(currentModelName) }
    val scrollState = rememberScrollState()
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.llm_model_name)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text(stringResource(R.string.llm_model_name)) },
                    placeholder = { Text(stringResource(R.string.llm_model_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onLoadModels,
                        enabled = !isLoadingModels
                    ) {
                        if (isLoadingModels) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(stringResource(R.string.llm_load_models))
                        }
                    }
                }
                modelLoadError?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (models.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.llm_available_models),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    models.forEach { model ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { modelName = model.id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = model.id == modelName.trim(),
                                onClick = { modelName = model.id }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = model.displayName,
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                if (model.displayName != model.id) {
                                    Text(
                                        text = model.id,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else if (!isLoadingModels && modelLoadError == null) {
                    Text(
                        text = stringResource(R.string.llm_no_models_loaded),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(modelName) },
                enabled = modelName.isNotBlank()
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun LlmThinkingLevelSelectionDialog(
    provider: LlmProvider,
    modelName: String,
    currentLevel: LlmThinkingLevel,
    onDismiss: () -> Unit,
    onSelect: (LlmThinkingLevel) -> Unit
) {
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.llm_thinking_level)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                val selectable = LlmThinkingLevel.optionsFor(provider, modelName)
                // Keep the stored level visible even when the selected model
                // does not advertise it, so the current setting is never hidden.
                val options = if (currentLevel in selectable) {
                    selectable
                } else {
                    (selectable + currentLevel).sortedBy { it.ordinal }
                }
                options.forEach { level ->
                    ThemeOptionRow(
                        label = when (level) {
                            LlmThinkingLevel.DEFAULT -> stringResource(R.string.llm_thinking_default)
                            LlmThinkingLevel.NONE -> stringResource(R.string.llm_thinking_none)
                            LlmThinkingLevel.MINIMAL -> stringResource(R.string.llm_thinking_minimal)
                            LlmThinkingLevel.LOW -> stringResource(R.string.llm_thinking_low)
                            LlmThinkingLevel.MEDIUM -> stringResource(R.string.llm_thinking_medium)
                            LlmThinkingLevel.HIGH -> stringResource(R.string.llm_thinking_high)
                            LlmThinkingLevel.XHIGH -> stringResource(R.string.llm_thinking_xhigh)
                            LlmThinkingLevel.MAX -> stringResource(R.string.llm_thinking_max)
                        },
                        mode = level.storageKey,
                        currentMode = currentLevel.storageKey,
                        onSelect = { onSelect(level) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun LlmApiKeyDialog(
    provider: LlmProvider,
    isConfigured: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onClear: () -> Unit
) {
    var apiKey by remember { mutableStateOf("") }
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.llm_api_key)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(stringResource(R.string.llm_api_key)) },
                    placeholder = { Text(stringResource(R.string.llm_api_key_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    )
                )
                Text(
                    text = if (provider == LlmProvider.ZEN && !isConfigured) {
                        stringResource(R.string.llm_api_key_secure_note_zen_public)
                    } else if (isConfigured) {
                        stringResource(R.string.llm_api_key_secure_note_configured)
                    } else {
                        stringResource(R.string.llm_api_key_secure_note)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isConfigured) {
                    TextButton(onClick = onClear) {
                        Text(
                            stringResource(R.string.llm_clear_api_key),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(apiKey) },
                enabled = apiKey.isNotBlank()
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun LlmPromptPresetDialog(
    currentPrompt: String,
    presets: List<LlmPromptPreset>,
    selectedPresetId: String?,
    onDismiss: () -> Unit,
    onSelectPreset: (String) -> Unit,
    onSavePrompt: (String) -> Unit,
    onSavePreset: (String, String) -> Unit,
    onDeletePreset: (String) -> Unit
) {
    var prompt by remember(currentPrompt) { mutableStateOf(currentPrompt) }
    var presetName by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()

    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.llm_system_prompt)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    stringResource(R.string.llm_prompt_presets),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                presets.forEach { preset ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPreset(preset.id) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = preset.id == selectedPresetId,
                            onClick = null
                        )
                        Text(
                            text = preset.name,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        if (!preset.isBuiltIn) {
                            IconButton(onClick = { onDeletePreset(preset.id) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.delete),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text(stringResource(R.string.llm_system_prompt)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 8,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default)
                )
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text(stringResource(R.string.llm_preset_name)) },
                    placeholder = { Text(stringResource(R.string.llm_preset_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                )
                TextButton(
                    onClick = { onSavePreset(presetName, prompt) },
                    enabled = presetName.isNotBlank() && prompt.isNotBlank(),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.llm_save_preset))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSavePrompt(prompt) },
                enabled = prompt.isNotBlank()
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun CacheLimitSelectionDialog(
    currentLimit: Long,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit
) {
    val limits = listOf(
        500 * 1024 * 1024L,
        1024 * 1024 * 1024L,
        2 * 1024 * 1024 * 1024L,
        5 * 1024 * 1024 * 1024L,
        10 * 1024 * 1024 * 1024L
    )
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.cache_limit)) },
        text = {
            Column {
                limits.forEach { limit ->
                    ThemeOptionRow(
                        label = FileRepository.formatFileSize(limit),
                        mode = limit.toString(),
                        currentMode = currentLimit.toString(),
                        onSelect = { onSelect(limit) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun DualPageOrderSelectionDialog(
    currentOrder: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.select_dual_page_order)) },
        text = {
            Column {
                ThemeOptionRow(stringResource(R.string.dual_page_ltr), "0", currentOrder.toString(), { onSelect(0) })
                ThemeOptionRow(stringResource(R.string.dual_page_rtl), "1", currentOrder.toString(), { onSelect(1) })
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun ImageViewModeSelectionDialog(
    currentMode: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.image_view_mode)) },
        text = {
            Column {
                ThemeOptionRow(stringResource(R.string.image_view_single), "0", currentMode.toString(), { onSelect(0) })
                ThemeOptionRow(stringResource(R.string.image_view_dual), "1", currentMode.toString(), { onSelect(1) })
                ThemeOptionRow(stringResource(R.string.image_view_split), "2", currentMode.toString(), { onSelect(2) })
                ThemeOptionRow(stringResource(R.string.image_view_vertical), "3", currentMode.toString(), { onSelect(3) })
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun LanguageSelectionDialog(
    title: String,
    currentLanguage: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(title) },
        text = {
            Column {
                ThemeOptionRow(stringResource(R.string.lang_system), UserPreferencesRepository.LANG_SYSTEM, currentLanguage, onSelect)
                ThemeOptionRow(stringResource(R.string.lang_en), UserPreferencesRepository.LANG_EN, currentLanguage, onSelect)
                ThemeOptionRow(stringResource(R.string.lang_ko), UserPreferencesRepository.LANG_KO, currentLanguage, onSelect)
                ThemeOptionRow(stringResource(R.string.lang_ja), UserPreferencesRepository.LANG_JA, currentLanguage, onSelect)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun DocBgSelectionDialog(
    currentBg: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.select_doc_bg)) },
        text = {
            Column {
                ThemeOptionRow(stringResource(R.string.doc_bg_white), UserPreferencesRepository.DOC_BG_WHITE, currentBg, onSelect)
                ThemeOptionRow(stringResource(R.string.doc_bg_sepia), UserPreferencesRepository.DOC_BG_SEPIA, currentBg, onSelect)
                ThemeOptionRow(stringResource(R.string.doc_bg_comfort), UserPreferencesRepository.DOC_BG_COMFORT, currentBg, onSelect)
                ThemeOptionRow(stringResource(R.string.doc_bg_dark), UserPreferencesRepository.DOC_BG_DARK, currentBg, onSelect)
                ThemeOptionRow(stringResource(R.string.doc_bg_custom), UserPreferencesRepository.DOC_BG_CUSTOM, currentBg, onSelect)
            }

        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun FontSelectionDialog(
    currentFamily: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.select_font_family)) },
        text = {
            Column {
                ThemeOptionRow(stringResource(R.string.font_serif), "serif", currentFamily, onSelect)
                ThemeOptionRow(stringResource(R.string.font_sans_serif), "sans-serif", currentFamily, onSelect)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun ThemeSelectionDialog(
    currentMode: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.select_theme)) },
        text = {
            Column {
                ThemeOptionRow(stringResource(R.string.theme_system), UserPreferencesRepository.THEME_SYSTEM, currentMode, onSelect)
                ThemeOptionRow(stringResource(R.string.theme_light), UserPreferencesRepository.THEME_LIGHT, currentMode, onSelect)
                ThemeOptionRow(stringResource(R.string.theme_dark), UserPreferencesRepository.THEME_DARK, currentMode, onSelect)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun ThemeOptionRow(
    label: String,
    mode: String,
    currentMode: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(mode) }
            .padding(vertical = 12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        RadioButton(
            selected = (mode == currentMode),
            onClick = null // Handled by Row clickable
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = label)
    }
}

@Composable
fun ServerItemRow(
    server: WebDavServer,
    onDelete: () -> Unit
) {
    ListItem(
        modifier = Modifier.fillMaxWidth(),
        headlineContent = { Text(server.name, maxLines = 1) },
        supportingContent = { Text(server.url, maxLines = 1) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        trailingContent = {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete, 
                    contentDescription = stringResource(R.string.delete),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    )
}

@Composable
fun SettingsGroup(
    title: String,
    color: Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
    tonalElevation: androidx.compose.ui.unit.Dp = 1.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = color,
            tonalElevation = tonalElevation
        ) {


            Column(
                modifier = Modifier.padding(vertical = 4.dp),
                content = content
            )
        }
    }
}

@Composable
fun AddServerDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var useHttps by remember { mutableStateOf(true) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    com.uviewer_android.ui.theme.UviewerAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.add_server_menu)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.server_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                )
                
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.use_https), modifier = Modifier.weight(1f))
                    Switch(checked = useHttps, onCheckedChange = { useHttps = it })
                }
                
                if (!useHttps) {
                    Text(
                        text = stringResource(R.string.insecure_connection_warning),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.server_host_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
                )

                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter { char -> char.isDigit() } },
                    label = { Text(stringResource(R.string.server_port)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.username)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.password)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { 
                    val protocol = if (useHttps) "https://" else "http://"
                    val portPart = if (port.isNotEmpty()) ":$port" else ""
                    val cleanHost = host.removePrefix("http://").removePrefix("https://").trim('/')
                    val fullUrl = "$protocol$cleanHost$portPart"
                    onAdd(name, fullUrl, username, password) 
                },
                enabled = name.isNotBlank() && host.isNotBlank()
            ) {
                Text(stringResource(R.string.add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun HSLColorPicker(
    initialColor: String,
    onColorChanged: (String) -> Unit
) {
    // Parse hex to HSL
    fun hexToHsl(hex: String): FloatArray {
        val color = try { android.graphics.Color.parseColor(hex) } catch (e: Exception) { android.graphics.Color.WHITE }
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.RGBToHSL(
            android.graphics.Color.red(color),
            android.graphics.Color.green(color),
            android.graphics.Color.blue(color),
            hsl
        )
        return hsl
    }

    fun hslToHex(h: Float, s: Float, l: Float): String {
        val color = androidx.core.graphics.ColorUtils.HSLToColor(floatArrayOf(h, s, l))
        return String.format("#%06X", 0xFFFFFF and color)
    }

    val initialHsl = remember(initialColor) { hexToHsl(initialColor) }
    var h by remember { mutableFloatStateOf(initialHsl[0]) }
    var s by remember { mutableFloatStateOf(initialHsl[1]) }
    var l by remember { mutableFloatStateOf(initialHsl[2]) }

    // Sync local state if initialColor changes externally (but not while dragging)
    LaunchedEffect(initialColor) {
        val newHsl = hexToHsl(initialColor)
        if (hslToHex(h, s, l) != initialColor) {
            h = newHsl[0]
            s = newHsl[1]
            l = newHsl[2]
        }
    }

    // Debounce the repository update to prevent I/O flood
    LaunchedEffect(h, s, l) {
        kotlinx.coroutines.delay(100)
        onColorChanged(hslToHex(h, s, l))
    }

    val currentColorHex = remember(h, s, l) { hslToHex(h, s, l) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(
                    try { Color(android.graphics.Color.parseColor(currentColorHex)) } 
                    catch (e: Exception) { Color.Gray }, 
                    MaterialTheme.shapes.small
                )
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                currentColorHex, 
                style = MaterialTheme.typography.labelSmall,
                color = if (l > 0.5f) Color.Black else Color.White
            )
        }

        // Hue
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("H", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(16.dp))
            Slider(
                value = h,
                onValueChange = { h = it },
                valueRange = 0f..360f,
                colors = SliderDefaults.colors(
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                ),
                modifier = Modifier.weight(1f).height(32.dp)
            )
        }
        // Saturation
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("S", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(16.dp))
            Slider(
                value = s,
                onValueChange = { s = it },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                ),
                modifier = Modifier.weight(1f).height(32.dp)
            )
        }
        // Lightness
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("L", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(16.dp))
            Slider(
                value = l,
                onValueChange = { l = it },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                ),
                modifier = Modifier.weight(1f).height(32.dp)
            )
        }
    }
}
