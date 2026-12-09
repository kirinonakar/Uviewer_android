package com.uviewer_android.data.llm

import com.uviewer_android.data.repository.CredentialsManager
import com.uviewer_android.data.repository.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Small REST client for the providers used by the selection action.
 *
 * The client deliberately builds provider-specific JSON instead of sharing a
 * generic request object. This keeps each provider's thinking option precise
 * and makes it possible to omit the option completely for `default`.
 */
class LlmClient(
    private val credentialsManager: CredentialsManager,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    // AppContainer keeps this client app-scoped, so this ID remains stable for
    // the client conversation instead of changing on every request.
    private val openCodeSessionId = UUID.randomUUID().toString()

    /** Cached `/api/show` answers; capability discovery runs once per model. */
    private val ollamaThinkingCache = ConcurrentHashMap<String, OllamaThinkingSupport>()

    /**
     * OpenCode metadata caches, keyed by `provider:model` so Go and Zen never
     * reuse each other's answers.
     */
    private val openCodeReasoningEfforts = ConcurrentHashMap<String, List<String>>()
    private val openCodeReasoningSupport = ConcurrentHashMap<String, Boolean>()
    private val openCodeReasoningToggle = ConcurrentHashMap<String, Boolean>()
    private val openCodeProtocols = ConcurrentHashMap<String, OpenCodeProtocol>()
    private val openCodeBaseUrls =
        ConcurrentHashMap<String, Map<OpenCodeProtocol, String?>>()

    /** Last metadata lookup attempt per `provider:model`, for retry backoff. */
    private val openCodeMetadataAttempts = ConcurrentHashMap<String, Long>()

    suspend fun complete(selectedText: String): LlmCompletion {
        require(selectedText.isNotBlank()) { "No text was selected." }

        val provider = userPreferencesRepository.llmProvider.value
        val apiKey = apiKeyFor(provider)
        val model = userPreferencesRepository.getLlmModelName(provider).trim()
            .ifBlank { provider.defaultModel }
        val thinkingLevel = userPreferencesRepository.getLlmThinkingLevel(provider)
        val systemPrompt = userPreferencesRepository.llmSystemPrompt.value
            .ifBlank { UserPreferencesRepository.DEFAULT_LLM_SYSTEM_PROMPT }

        return withContext(Dispatchers.IO) {
            val send: (LlmThinkingLevel) -> String = { level ->
                when (provider) {
                    LlmProvider.GOOGLE -> requestGoogle(
                        apiKey = requireNotNull(apiKey),
                        model = model,
                        thinkingLevel = level,
                        systemPrompt = systemPrompt,
                        selectedText = selectedText
                    )

                    LlmProvider.OLLAMA_CLOUD -> requestOllamaCloud(
                        apiKey = requireNotNull(apiKey),
                        model = model,
                        thinkingLevel = level,
                        systemPrompt = systemPrompt,
                        selectedText = selectedText
                    )

                    LlmProvider.OPENCODE_GO,
                    LlmProvider.ZEN -> requestOpenCode(
                        provider = provider,
                        apiKey = apiKey,
                        model = model,
                        thinkingLevel = level,
                        systemPrompt = systemPrompt,
                        selectedText = selectedText
                    )
                }
            }
            val requestedLevel = thinkingLevel.takeIf { it != LlmThinkingLevel.DEFAULT }
            try {
                LlmCompletion(
                    text = send(thinkingLevel),
                    requestedThinkingLevel = requestedLevel,
                    // Report what was really sent so the UI can name the level
                    // instead of guessing that "the closest one" was used.
                    appliedThinkingLevel = appliedThinkingLevel(
                        provider = provider,
                        apiKey = apiKey,
                        model = model,
                        level = thinkingLevel
                    )
                )
            } catch (e: IOException) {
                // Retry once without the thinking option so a rejected level
                // never blocks the explanation. Only errors that name the
                // thinking option are retried; any other 400/422 keeps its
                // original error instead of silently running with a different
                // setting than the user picked.
                if (thinkingLevel == LlmThinkingLevel.DEFAULT || !e.isRejectedThinkingOption()) {
                    throw e
                }
                LlmCompletion(
                    text = send(LlmThinkingLevel.DEFAULT),
                    requestedThinkingLevel = requestedLevel,
                    appliedThinkingLevel = null
                )
            }
        }
    }

    suspend fun listModels(): List<LlmModelOption> {
        val provider = userPreferencesRepository.llmProvider.value
        val apiKey = apiKeyFor(provider)

        return withContext(Dispatchers.IO) {
            when (provider) {
                LlmProvider.GOOGLE -> listGoogleModels(requireNotNull(apiKey))
                LlmProvider.OLLAMA_CLOUD -> listOllamaCloudModels(requireNotNull(apiKey))
                LlmProvider.OPENCODE_GO,
                LlmProvider.ZEN -> listOpenCodeModels(provider, apiKey)
            }
        }
    }

    private fun apiKeyFor(provider: LlmProvider): String? {
        val configuredApiKey = credentialsManager.getLlmApiKey(provider)
        if (configuredApiKey != null || provider == LlmProvider.ZEN) return configuredApiKey
        throw IllegalStateException("Configure an API key for ${provider.displayName()} in Settings.")
    }

    private fun listGoogleModels(apiKey: String): List<LlmModelOption> {
        val models = mutableListOf<LlmModelOption>()
        var pageToken: String? = null
        var pageCount = 0

        do {
            val url = buildString {
                append("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000")
                pageToken?.let {
                    append("&pageToken=")
                    append(encodeQueryParameter(it))
                }
            }
            val request = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .header("x-goog-api-client", "uviewer-android/1.0")
                .get()
                .build()
            val page = execute(request) { it }
            val modelArray = page.optJSONArray("models")
            for (index in 0 until (modelArray?.length() ?: 0)) {
                val model = modelArray?.optJSONObject(index) ?: continue
                val supportedActions = model.optJSONArray("supportedGenerationMethods")
                val supportsGenerateContent = (0 until (supportedActions?.length() ?: 0))
                    .any { actionIndex -> supportedActions?.optString(actionIndex) == "generateContent" }
                if (!supportsGenerateContent) continue

                val id = model.optString("baseModelId").ifBlank {
                    model.optString("name").removePrefix("models/")
                }.trim()
                if (id.isNotBlank()) {
                    models += LlmModelOption(
                        id = id,
                        displayName = model.optString("displayName").ifBlank { id }
                    )
                }
            }
            pageToken = page.optString("nextPageToken").takeIf { it.isNotBlank() }
            pageCount++
        } while (pageToken != null && pageCount < MAX_MODEL_PAGES)

        return models.distinctBy { it.id }
    }

    private fun listOllamaCloudModels(apiKey: String): List<LlmModelOption> {
        val request = Request.Builder()
            .url("https://ollama.com/api/tags")
            .header("Authorization", "Bearer $apiKey")
            .get()
            .build()

        return execute(request) { response ->
            val modelArray = response.optJSONArray("models")
            buildList {
                for (index in 0 until (modelArray?.length() ?: 0)) {
                    val model = modelArray?.optJSONObject(index) ?: continue
                    val id = model.optString("name").ifBlank { model.optString("model") }.trim()
                    if (id.isNotBlank()) add(LlmModelOption(id))
                }
            }.distinctBy { it.id }
        }
    }

    private fun listOpenCodeModels(
        provider: LlmProvider,
        apiKey: String?
    ): List<LlmModelOption> {
        var failure: IOException? = null
        for (url in openCodeModelListUrls(provider)) {
            try {
                return fetchOpenCodeModels(provider, url, apiKey)
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure ?: IOException("OpenCode returned no models.")
    }

    /**
     * The inference endpoints document `api`/`capabilities`; the older Zen
     * paths stay as a fallback for accounts that still use them.
     */
    private fun openCodeModelListUrls(provider: LlmProvider): List<String> {
        return when (provider) {
            LlmProvider.OPENCODE_GO -> listOf(
                "https://opencode.ai/inference/go/v1/models",
                "https://opencode.ai/zen/go/v1/models"
            )

            LlmProvider.ZEN -> listOf(
                "https://opencode.ai/inference/v1/models",
                "https://opencode.ai/zen/v1/models"
            )

            else -> error("Unsupported OpenCode provider")
        }
    }

    private fun fetchOpenCodeModels(
        provider: LlmProvider,
        url: String,
        apiKey: String?
    ): List<LlmModelOption> {
        val builder = Request.Builder()
            .url(url)
            .header("x-opencode-session", openCodeSessionId)
        if (apiKey != null) builder.header("Authorization", "Bearer $apiKey")
        val request = builder.get().build()

        return execute(request) { response ->
            val modelArray = response.optJSONArray("data") ?: response.optJSONArray("models")
            buildList {
                for (index in 0 until (modelArray?.length() ?: 0)) {
                    val model = modelArray?.optJSONObject(index) ?: continue
                    val id = model.optString("id")
                        .ifBlank { model.optString("name") }
                        .ifBlank { model.optString("model") }
                        .trim()
                    if (id.isNotBlank()) {
                        rememberOpenCodeMetadata(provider, id, model)
                        add(
                            LlmModelOption(
                                id = id,
                                displayName = model.optString("name").ifBlank { id }
                            )
                        )
                    }
                }
            }.distinctBy { it.id }
        }
    }

    private fun openCodeCacheKey(provider: LlmProvider, model: String): String {
        return "${provider.storageKey}:$model"
    }

    /**
     * Stores the metadata of one model entry. Its `api` field is an object per
     * protocol (`{"responses": {"base_url": ...}}`), not a plain string, and
     * the base URL it carries is the endpoint the gateway expects.
     */
    private fun rememberOpenCodeMetadata(
        provider: LlmProvider,
        modelId: String,
        model: JSONObject
    ) {
        val key = openCodeCacheKey(provider, modelId)
        val reasoning = model.optJSONObject("capabilities")?.optJSONObject("reasoning")
        reasoning?.optJSONArray("effort")?.let { efforts ->
            openCodeReasoningEfforts[key] = (0 until efforts.length())
                .map { efforts.optString(it).trim() }
                .filter { it.isNotEmpty() }
        }
        // `supported: false` is different from "no metadata": the field has to
        // be omitted instead of forwarding the user's level.
        if (reasoning != null && reasoning.has("supported")) {
            openCodeReasoningSupport[key] = reasoning.optBoolean("supported")
        }
        // `toggle: true` means `none` switches reasoning off even though it is
        // not part of the effort list (DeepSeek).
        if (reasoning != null && reasoning.has("toggle")) {
            openCodeReasoningToggle[key] = reasoning.optBoolean("toggle")
        }

        val api = model.optJSONObject("api") ?: return
        val baseUrls = mutableMapOf<OpenCodeProtocol, String?>()
        val names = api.keys()
        while (names.hasNext()) {
            val name = names.next()
            val protocol = LlmThinkingMapping.openCodeProtocolFromApi(name) ?: continue
            if (baseUrls.containsKey(protocol)) continue
            baseUrls[protocol] = api.optJSONObject(name)
                ?.optString("base_url")
                ?.trim()
                ?.takeIf { it.startsWith("https://") }
        }
        if (baseUrls.isEmpty()) return
        openCodeBaseUrls[key] = baseUrls
        LlmThinkingMapping.preferredOpenCodeProtocol(baseUrls.keys)?.let { protocol ->
            openCodeProtocols[key] = protocol
        }
    }

    private fun requestGoogle(
        apiKey: String,
        model: String,
        thinkingLevel: LlmThinkingLevel,
        systemPrompt: String,
        selectedText: String
    ): String {
        val requestJson = googleRequestBody(model, thinkingLevel, systemPrompt, selectedText)

        val googleModel = model.removePrefix("models/")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/" +
            "${encodePathSegment(googleModel)}:generateContent"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .header("x-goog-api-client", "uviewer-android/1.0")
            .post(requestJson.toString().jsonRequestBody())
            .build()

        return execute(request) { response -> parseGoogleResponse(response) }
    }

    /**
     * Shared by the direct Google call and OpenCode's Gemini endpoint so both
     * keep the same `thinkingConfig` shape.
     */
    private fun googleRequestBody(
        model: String,
        thinkingLevel: LlmThinkingLevel,
        systemPrompt: String,
        selectedText: String
    ): JSONObject {
        val requestJson = JSONObject()
            .put(
                "systemInstruction",
                JSONObject()
                    .put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", selectedText)))
                )
            )

        // `default` intentionally does not add generationConfig or any
        // thinking field. Gemini 2.5 expects the legacy budget inside
        // thinkingConfig, Gemini 3/4 expect thinkingConfig.thinkingLevel, and
        // Gemma only accepts the `minimal`/`high` on/off toggle.
        LlmThinkingMapping.googleThinkingConfig(model, thinkingLevel)?.let { thinking ->
            val thinkingConfig = JSONObject()
            thinking.thinkingLevel?.let { thinkingConfig.put("thinkingLevel", it) }
            thinking.thinkingBudget?.let { thinkingConfig.put("thinkingBudget", it) }
            requestJson.put(
                "generationConfig",
                JSONObject().put("thinkingConfig", thinkingConfig)
            )
        }
        return requestJson
    }

    private fun parseGoogleResponse(response: JSONObject): String {
        val candidates = response.optJSONArray("candidates")
            ?: throw IOException("Google returned no candidates.")
        val text = buildString {
            for (i in 0 until candidates.length()) {
                val parts = candidates.optJSONObject(i)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: continue
                for (j in 0 until parts.length()) {
                    val part = parts.optJSONObject(j) ?: continue
                    if (!part.optBoolean("thought", false)) {
                        append(part.optString("text", ""))
                    }
                }
            }
        }
        return text.requireResponseText()
    }

    private fun requestOllamaCloud(
        apiKey: String,
        model: String,
        thinkingLevel: LlmThinkingLevel,
        systemPrompt: String,
        selectedText: String
    ): String {
        val requestJson = JSONObject()
            .put("model", model)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", selectedText))
            )
            .put("stream", false)

        // Ollama calls this field `think` and accepts either a boolean or one
        // of the effort names the model advertises. Ask `/api/show` for
        // `thinking.values` instead of assuming every model understands
        // `low`/`high`; Default omits the field entirely.
        if (thinkingLevel != LlmThinkingLevel.DEFAULT) {
            val think = LlmThinkingMapping.ollamaThink(
                level = thinkingLevel,
                support = ollamaThinkingSupport(apiKey, model)
            )
            if (think != null) requestJson.put("think", think)
        }

        val request = Request.Builder()
            .url("https://ollama.com/api/chat")
            .header("Authorization", "Bearer $apiKey")
            .post(requestJson.toString().jsonRequestBody())
            .build()

        return execute(request) { response ->
            response.optJSONObject("message")
                ?.optString("content", "")
                .orEmpty()
                .requireResponseText()
        }
    }

    /**
     * Reads the model's thinking capabilities once and caches them. A failure
     * is not fatal: the request still goes out and the requested level is
     * forwarded, matching the previous behaviour of trusting the model name.
     */
    private fun ollamaThinkingSupport(apiKey: String, model: String): OllamaThinkingSupport? {
        ollamaThinkingCache[model]?.let { return it }
        return try {
            val request = Request.Builder()
                .url("https://ollama.com/api/show")
                .header("Authorization", "Bearer $apiKey")
                .post(JSONObject().put("model", model).toString().jsonRequestBody())
                .build()
            execute(request) { response ->
                val values = response.optJSONObject("thinking")
                    ?.optJSONArray("values")
                    ?.let { array ->
                        (0 until array.length())
                            .map { array.optString(it).trim() }
                            .filter { it.isNotEmpty() }
                    }
                    .orEmpty()
                val capabilities = response.optJSONArray("capabilities")
                val supportsThinking = values.isNotEmpty() ||
                    (0 until (capabilities?.length() ?: 0))
                        .any { capabilities?.optString(it) == "thinking" }
                OllamaThinkingSupport(supportsThinking, values)
            }.also { ollamaThinkingCache[model] = it }
        } catch (_: IOException) {
            null
        }
    }

    /**
     * Loads the OpenCode model list once so protocol and reasoning metadata
     * are known even when the model picker was never opened. A failure is
     * ignored: the prefix-based fallback still builds a usable request.
     */
    private fun ensureOpenCodeMetadata(
        provider: LlmProvider,
        apiKey: String?,
        model: String
    ) {
        val key = openCodeCacheKey(provider, model)
        if (openCodeProtocols.containsKey(key) || openCodeReasoningEfforts.containsKey(key)) {
            return
        }
        // A failed lookup is retried after a cool-down instead of being
        // disabled until the next app start.
        val now = System.currentTimeMillis()
        val lastAttempt = openCodeMetadataAttempts[key]
        if (lastAttempt != null && now - lastAttempt < OPENCODE_METADATA_RETRY_MS) return
        openCodeMetadataAttempts[key] = now
        runCatching { listOpenCodeModels(provider, apiKey) }
    }

    /**
     * Reports the level the request will actually use so the UI can name it
     * instead of guessing that the closest supported value was picked.
     */
    private fun appliedThinkingLevel(
        provider: LlmProvider,
        apiKey: String?,
        model: String,
        level: LlmThinkingLevel
    ): LlmThinkingLevel? {
        return when (provider) {
            LlmProvider.GOOGLE -> LlmThinkingMapping.googleAppliedLevel(model, level)

            LlmProvider.OLLAMA_CLOUD -> LlmThinkingMapping.ollamaAppliedLevel(
                level,
                ollamaThinkingSupport(requireNotNull(apiKey), model)
            )

            LlmProvider.OPENCODE_GO,
            LlmProvider.ZEN -> {
                val apiModel = normalizeOpenCodeModel(model)
                val key = openCodeCacheKey(provider, apiModel)
                val protocol = openCodeProtocols[key]
                    ?: LlmThinkingMapping.openCodeProtocol(apiModel)
                when (protocol) {
                    OpenCodeProtocol.MESSAGES ->
                        LlmThinkingMapping.claudeAppliedLevel(apiModel, level)

                    OpenCodeProtocol.GENERATE_CONTENT ->
                        LlmThinkingMapping.googleAppliedLevel(apiModel, level)

                    OpenCodeProtocol.RESPONSES,
                    OpenCodeProtocol.CHAT_COMPLETIONS ->
                        LlmThinkingMapping.openCodeAppliedLevel(
                            level = level,
                            supportedValues = openCodeReasoningEfforts[key].orEmpty(),
                            reasoningSupported = openCodeReasoningSupport[key],
                            reasoningToggle = openCodeReasoningToggle[key],
                            model = apiModel
                        )
                }
            }
        }
    }

    private fun requestOpenCode(
        provider: LlmProvider,
        apiKey: String?,
        model: String,
        thinkingLevel: LlmThinkingLevel,
        systemPrompt: String,
        selectedText: String
    ): String {
        val apiModel = normalizeOpenCodeModel(model)
        val sessionId = openCodeSessionId
        ensureOpenCodeMetadata(provider, apiKey, apiModel)
        val metadataKey = openCodeCacheKey(provider, apiModel)
        val protocol = openCodeProtocols[metadataKey]
            ?: LlmThinkingMapping.openCodeProtocol(apiModel)
        // The model list reports where each protocol lives; fall back to the
        // provider base URL when the metadata is unavailable.
        val baseUrl = openCodeBaseUrls[metadataKey]?.get(protocol)
            ?: if (protocol == OpenCodeProtocol.GENERATE_CONTENT) {
                generateContentBaseUrl(provider)
            } else {
                defaultOpenCodeBaseUrl(provider)
            }
        val reasoningEfforts = openCodeReasoningEfforts[metadataKey].orEmpty()
        val reasoningSupported = openCodeReasoningSupport[metadataKey]
        val reasoningToggle = openCodeReasoningToggle[metadataKey]

        return when (protocol) {
            OpenCodeProtocol.RESPONSES -> requestOpenCodeResponses(
                url = "$baseUrl/responses",
                apiKey = apiKey,
                model = apiModel,
                thinkingLevel = thinkingLevel,
                systemPrompt = systemPrompt,
                selectedText = selectedText,
                reasoningEfforts = reasoningEfforts,
                reasoningSupported = reasoningSupported,
                reasoningToggle = reasoningToggle,
                sessionId = sessionId
            )

            OpenCodeProtocol.CHAT_COMPLETIONS -> requestOpenCodeChatCompletions(
                url = "$baseUrl/chat/completions",
                apiKey = apiKey,
                model = apiModel,
                thinkingLevel = thinkingLevel,
                systemPrompt = systemPrompt,
                selectedText = selectedText,
                reasoningEfforts = reasoningEfforts,
                reasoningSupported = reasoningSupported,
                reasoningToggle = reasoningToggle,
                sessionId = sessionId
            )

            OpenCodeProtocol.MESSAGES -> requestOpenCodeMessages(
                url = "$baseUrl/messages",
                apiKey = apiKey,
                model = apiModel,
                thinkingLevel = thinkingLevel,
                systemPrompt = systemPrompt,
                selectedText = selectedText,
                reasoningSupported = reasoningSupported,
                sessionId = sessionId
            )

            OpenCodeProtocol.GENERATE_CONTENT -> requestOpenCodeGenerateContent(
                url = generateContentUrl(baseUrl, apiModel),
                apiKey = apiKey,
                model = apiModel,
                thinkingLevel = thinkingLevel,
                systemPrompt = systemPrompt,
                selectedText = selectedText,
                sessionId = sessionId
            )
        }
    }

    private fun defaultOpenCodeBaseUrl(provider: LlmProvider): String {
        return when (provider) {
            LlmProvider.OPENCODE_GO -> "https://opencode.ai/zen/go/v1"
            LlmProvider.ZEN -> "https://opencode.ai/zen/v1"
            else -> error("Unsupported OpenCode provider")
        }
    }

    /** Gemini's native endpoint differs between OpenCode Go and Zen. */
    private fun generateContentBaseUrl(provider: LlmProvider): String {
        return when (provider) {
            LlmProvider.OPENCODE_GO -> "https://opencode.ai/inference/go/google"
            LlmProvider.ZEN -> "https://opencode.ai/inference/google"
            else -> "https://opencode.ai/inference/google"
        }
    }

    /** Avoids doubling `/v1beta` when the metadata base URL already has it. */
    private fun generateContentUrl(baseUrl: String, model: String): String {
        val trimmed = baseUrl.trimEnd('/')
        val prefix = if (trimmed.endsWith("/v1beta")) trimmed else "$trimmed/v1beta"
        return "$prefix/models/${encodePathSegment(model)}:generateContent"
    }

    private fun requestOpenCodeResponses(
        url: String,
        apiKey: String?,
        model: String,
        thinkingLevel: LlmThinkingLevel,
        systemPrompt: String,
        selectedText: String,
        reasoningEfforts: List<String>,
        reasoningSupported: Boolean?,
        reasoningToggle: Boolean?,
        sessionId: String?
    ): String {
        val requestJson = JSONObject()
            .put("model", model)
            .put("instructions", systemPrompt)
            .put("input", selectedText)
            .put("store", false)

        // OpenAI-compatible Responses APIs use reasoning.effort. Default is
        // deliberately omitted, and the effort is only clamped when the model
        // list reported which values this model supports.
        val effort = LlmThinkingMapping.openCodeEffort(
            level = thinkingLevel,
            supportedValues = reasoningEfforts,
            reasoningSupported = reasoningSupported,
            reasoningToggle = reasoningToggle,
            model = model
        )
        if (effort != null) {
            requestJson.put("reasoning", JSONObject().put("effort", effort))
        }

        val request = openCodeRequest(url, apiKey, requestJson, sessionId)
        return execute(request) { response ->
            val directText = response.optString("output_text", "")
            if (directText.isNotBlank()) return@execute directText

            val output = response.optJSONArray("output")
            val text = buildString {
                for (i in 0 until (output?.length() ?: 0)) {
                    val item = output?.optJSONObject(i) ?: continue
                    append(item.optString("text", ""))
                    val content = item.optJSONArray("content")
                    for (j in 0 until (content?.length() ?: 0)) {
                        val part = content?.optJSONObject(j) ?: continue
                        append(part.optString("text", ""))
                    }
                }
            }
            text.requireResponseText()
        }
    }

    private fun requestOpenCodeChatCompletions(
        url: String,
        apiKey: String?,
        model: String,
        thinkingLevel: LlmThinkingLevel,
        systemPrompt: String,
        selectedText: String,
        reasoningEfforts: List<String>,
        reasoningSupported: Boolean?,
        reasoningToggle: Boolean?,
        sessionId: String?
    ): String {
        val requestJson = JSONObject()
            .put("model", model)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", selectedText))
            )
            .put("stream", false)

        val effort = LlmThinkingMapping.openCodeEffort(
            level = thinkingLevel,
            supportedValues = reasoningEfforts,
            reasoningSupported = reasoningSupported,
            reasoningToggle = reasoningToggle,
            model = model
        )
        if (LlmThinkingMapping.deepSeekUsesThinkingToggle(model) &&
            thinkingLevel == LlmThinkingLevel.NONE
        ) {
            // DeepSeek returns HTTP 400 for `reasoning_effort: "none"`; its
            // Chat Completions switch is `thinking.type` and the effort must
            // be omitted.
            requestJson.put("thinking", JSONObject().put("type", "disabled"))
        } else if (effort != null) {
            requestJson.put("reasoning_effort", effort)
        }

        val request = openCodeRequest(url, apiKey, requestJson, sessionId)
        return execute(request) { response ->
            val choices = response.optJSONArray("choices")
                ?: throw IOException("OpenCode returned no choices.")
            val text = buildString {
                for (i in 0 until choices.length()) {
                    val message = choices.optJSONObject(i)?.optJSONObject("message") ?: continue
                    append(jsonTextValue(message.opt("content")))
                }
            }
            text.requireResponseText()
        }
    }

    private fun requestOpenCodeMessages(
        url: String,
        apiKey: String?,
        model: String,
        thinkingLevel: LlmThinkingLevel,
        systemPrompt: String,
        selectedText: String,
        reasoningSupported: Boolean?,
        sessionId: String?
    ): String {
        val requestJson = JSONObject()
            .put("model", model)
            .put("system", systemPrompt)
            .put(
                "messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", selectedText))
            )

        val adaptiveThinking = LlmThinkingMapping.usesAdaptiveThinking(model)
        val thinkingBudget = LlmThinkingMapping.anthropicBudget(thinkingLevel)
        val thinkingEnabled = thinkingLevel != LlmThinkingLevel.DEFAULT &&
            thinkingLevel != LlmThinkingLevel.NONE
        // `max_tokens` covers the thinking budget and the visible answer, so
        // leave headroom instead of letting a large budget starve the answer.
        requestJson.put(
            "max_tokens",
            when {
                adaptiveThinking && thinkingEnabled -> ANTHROPIC_MAX_OUTPUT_TOKENS
                adaptiveThinking -> ANTHROPIC_BASE_MAX_TOKENS
                else -> (ANTHROPIC_BASE_MAX_TOKENS + thinkingBudget)
                    .coerceAtMost(ANTHROPIC_MAX_OUTPUT_TOKENS)
            }
        )

        // The model list can state that this model does not reason at all;
        // in that case the thinking field must be omitted.
        val thinkingSupported = reasoningSupported != false
        if (adaptiveThinking && thinkingSupported) {
            when {
                thinkingEnabled -> {
                    // Claude 4.6+ replaced fixed budgets with adaptive thinking
                    // plus an effort hint.
                    requestJson.put("thinking", JSONObject().put("type", "adaptive"))
                    requestJson.put(
                        "output_config",
                        JSONObject().put(
                            "effort",
                            LlmThinkingMapping.claudeEffort(model, thinkingLevel)
                        )
                    )
                }

                // Newer Claude models think by default, so `none` has to be
                // sent explicitly instead of being omitted like `default`.
                // Not every model accepts `disabled`, though.
                thinkingLevel == LlmThinkingLevel.NONE -> when (
                    LlmThinkingMapping.claudeThinkingDisable(model)
                ) {
                    ClaudeThinkingDisable.DISABLED ->
                        requestJson.put("thinking", JSONObject().put("type", "disabled"))

                    ClaudeThinkingDisable.BETWEEN_TOOLS ->
                        requestJson.put("thinking", JSONObject().put("type", "between_tools"))

                    // Thinking cannot be turned off at all, so run at the
                    // lowest effort instead of failing the request.
                    ClaudeThinkingDisable.UNSUPPORTED -> {
                        requestJson.put("thinking", JSONObject().put("type", "adaptive"))
                        requestJson.put("output_config", JSONObject().put("effort", "low"))
                    }
                }

                else -> Unit
            }
        } else if (thinkingEnabled && thinkingSupported) {
            // Anthropic has no `none` effort value; omitting the field
            // disables extended thinking on the models that predate adaptive
            // thinking, which is exactly what `none` means here.
            requestJson.put(
                "thinking",
                JSONObject()
                    .put("type", "enabled")
                    .put("budget_tokens", thinkingBudget)
            )
        }

        val request = openCodeRequest(url, apiKey, requestJson, sessionId)
        return execute(request) { response ->
            val content = response.optJSONArray("content")
                ?: throw IOException("OpenCode returned no message content.")
            val text = buildString {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i) ?: continue
                    if (part.optString("type") == "text") {
                        append(part.optString("text", ""))
                    }
                }
            }
            text.requireResponseText()
        }
    }

    private fun requestOpenCodeGenerateContent(
        url: String,
        apiKey: String?,
        model: String,
        thinkingLevel: LlmThinkingLevel,
        systemPrompt: String,
        selectedText: String,
        sessionId: String?
    ): String {
        // Gemini keeps its own request shape behind the gateway, so reuse the
        // Google payload instead of translating the level into an effort.
        val requestJson = googleRequestBody(model, thinkingLevel, systemPrompt, selectedText)
        val request = openCodeRequest(url, apiKey, requestJson, sessionId)
        return execute(request) { response -> parseGoogleResponse(response) }
    }

    private fun openCodeRequest(
        url: String,
        apiKey: String?,
        body: JSONObject,
        sessionId: String?
    ): Request {
        val builder = Request.Builder()
            .url(url)
        if (apiKey != null) {
            builder.header("Authorization", "Bearer $apiKey")
        }
        if (sessionId != null) {
            builder.header("x-opencode-session", sessionId)
        }
        return builder
            .post(body.toString().jsonRequestBody())
            .build()
    }

    private fun <T> execute(request: Request, parse: (JSONObject) -> T): T {
        try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val body = try {
                    JSONObject(rawBody)
                } catch (_: Exception) {
                    throw IOException("Provider returned an invalid response.")
                }
                if (!response.isSuccessful) {
                    throw HttpErrorException(response.code, providerError(body, response.code))
                }
                return parse(body)
            }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException(e.message ?: "LLM request failed.", e)
        }
    }

    /**
     * Only treat a 400/422 as a rejected thinking option when the provider
     * says so. Retrying every bad request with `default` silently ignored the
     * level the user picked.
     */
    private fun IOException.isRejectedThinkingOption(): Boolean {
        if (this !is HttpErrorException) return false
        if (statusCode != 400 && statusCode != 422) return false
        val text = message.orEmpty().lowercase(Locale.US)
        return THINKING_ERROR_HINTS.any { text.contains(it) }
    }

    private fun providerError(body: JSONObject, statusCode: Int): String {
        val error = body.opt("error")
        val message = when (error) {
            is JSONObject -> error.optString("message", "")
            is String -> error
            else -> body.optString("message", "")
        }.trim()
        return if (message.isNotBlank()) {
            message.take(500)
        } else {
            "LLM request failed (HTTP $statusCode)."
        }
    }

    private fun String.requireResponseText(): String {
        val result = trim()
        if (result.isBlank()) throw IOException("The provider returned an empty response.")
        return result
    }

    private fun jsonTextValue(value: Any?): String {
        return when (value) {
            is String -> value
            is JSONArray -> buildString {
                for (i in 0 until value.length()) append(jsonTextValue(value.opt(i)))
            }
            is JSONObject -> value.optString("text", "")
            else -> ""
        }
    }

    private fun normalizeOpenCodeModel(model: String): String {
        return model.trim()
            .removePrefix("opencode-go/")
            .removePrefix("opencode-zen/")
            .removePrefix("zen/")
    }

    private fun encodePathSegment(value: String): String {
        return java.net.URLEncoder.encode(value, Charsets.UTF_8.name())
            .replace("+", "%20")
    }

    private fun encodeQueryParameter(value: String): String {
        return java.net.URLEncoder.encode(value, Charsets.UTF_8.name())
    }

    private fun JSONObject.jsonRequestBody() =
        toString().toRequestBody(JSON_MEDIA_TYPE)

    private fun String.jsonRequestBody() =
        toRequestBody(JSON_MEDIA_TYPE)

    private class HttpErrorException(
        val statusCode: Int,
        message: String
    ) : IOException(message)

    private companion object {
        const val MAX_MODEL_PAGES = 10

        /** Headroom for the answer while extended thinking shares `max_tokens`. */
        const val ANTHROPIC_BASE_MAX_TOKENS = 16_384
        const val ANTHROPIC_MAX_OUTPUT_TOKENS = 32_000

        /** How long a failed OpenCode metadata lookup waits before retrying. */
        const val OPENCODE_METADATA_RETRY_MS = 5 * 60 * 1000L

        /**
         * Fragments providers use when they reject a thinking option, so a
         * plain bad request is not mistaken for a rejected level.
         */
        val THINKING_ERROR_HINTS = listOf(
            "thinking",
            "reasoning",
            "effort",
            "budget_tokens"
        )

        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .callTimeout(150, TimeUnit.SECONDS)
                .build()
        }
    }
}

/**
 * Result of an explanation request.
 *
 * [requestedThinkingLevel] is the level the user picked (`null` for `default`)
 * and [appliedThinkingLevel] is the level the payload actually used (`null`
 * when the parameter was omitted). The UI compares them and names the level
 * that ran, which is accurate both for clamps and for a retry with `default`.
 */
data class LlmCompletion(
    val text: String,
    val requestedThinkingLevel: LlmThinkingLevel? = null,
    val appliedThinkingLevel: LlmThinkingLevel? = null
)

private fun LlmProvider.displayName(): String {
    return when (this) {
        LlmProvider.GOOGLE -> "Google"
        LlmProvider.OLLAMA_CLOUD -> "Ollama Cloud"
        LlmProvider.OPENCODE_GO -> "OpenCode Go"
        LlmProvider.ZEN -> "OpenCode Zen"
    }
}
