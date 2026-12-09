package com.uviewer_android.data.llm

import java.util.Locale
import kotlin.math.abs

/** What should be sent inside Google's `generationConfig.thinkingConfig`. */
internal data class GoogleThinkingConfig(
    val thinkingLevel: String? = null,
    val thinkingBudget: Int? = null
)

/** Thinking support reported by Ollama's `/api/show`. */
internal data class OllamaThinkingSupport(
    val supported: Boolean,
    /** Named effort values the model advertises; empty for on/off models. */
    val values: List<String> = emptyList()
)

internal enum class OpenCodeProtocol {
    RESPONSES,
    CHAT_COMPLETIONS,
    MESSAGES,
    GENERATE_CONTENT
}

/** How a Claude model can turn thinking off. */
internal enum class ClaudeThinkingDisable {
    /** `thinking: {type: "disabled"}` is accepted. */
    DISABLED,

    /** The model only turns thinking off between tool calls. */
    BETWEEN_TOOLS,

    /** The model always thinks; the lowest effort is the best available. */
    UNSUPPORTED
}

/**
 * Translates the app-wide [LlmThinkingLevel] ladder into the values each
 * provider and model actually accepts.
 *
 * Providers disagree about both the field shape and the accepted values, so
 * the mapping is kept out of `LlmClient`. Every helper here is pure, which
 * makes the request payloads testable without network access.
 *
 * Rule of thumb: a level the model supports is forwarded unchanged, a level
 * the model is known to reject is clamped to the closest supported one, and a
 * model whose capabilities are unknown is never clamped.
 */
internal object LlmThinkingMapping {

    private val LOW_TO_HIGH = listOf(
        LlmThinkingLevel.LOW,
        LlmThinkingLevel.MEDIUM,
        LlmThinkingLevel.HIGH
    )
    private val LOW_TO_XHIGH = LOW_TO_HIGH + LlmThinkingLevel.XHIGH
    private val MINIMAL_TO_HIGH = listOf(LlmThinkingLevel.MINIMAL) + LOW_TO_HIGH
    private val MINIMAL_AND_HIGH = listOf(
        LlmThinkingLevel.MINIMAL,
        LlmThinkingLevel.HIGH
    )
    private val MINIMAL_MEDIUM_HIGH = listOf(
        LlmThinkingLevel.MINIMAL,
        LlmThinkingLevel.MEDIUM,
        LlmThinkingLevel.HIGH
    )
    private val LOW_AND_HIGH = listOf(
        LlmThinkingLevel.LOW,
        LlmThinkingLevel.HIGH
    )

    /** Claude 4.6 adds `max`; 4.7/4.8 add `xhigh` as well. */
    private val CLAUDE_MAX_EFFORTS = LOW_TO_HIGH + LlmThinkingLevel.MAX
    private val CLAUDE_FULL_EFFORTS = LOW_TO_XHIGH + LlmThinkingLevel.MAX

    /**
     * The `api` object of an OpenCode model can list several protocols; the
     * dedicated Gemini endpoint wins over the generic chat translation.
     */
    private val OPENCODE_PROTOCOL_PRIORITY = listOf(
        OpenCodeProtocol.RESPONSES,
        OpenCodeProtocol.MESSAGES,
        OpenCodeProtocol.GENERATE_CONTENT,
        OpenCodeProtocol.CHAT_COMPLETIONS
    )

    /** OpenAI-style effort value that switches reasoning off. */
    private const val OPENCODE_DISABLED_EFFORT = "none"

    /**
     * `claude-opus-4-5`, `claude-sonnet-4.6`, `claude-3-7-sonnet`, but also
     * integer versions such as `claude-opus-5`; the minor part is optional.
     */
    private val CLAUDE_VERSION = Regex("""claude[^0-9]*(\d+)(?:[.-](\d+))?""")

    fun closestSupported(
        requested: LlmThinkingLevel,
        supported: Collection<LlmThinkingLevel>
    ): LlmThinkingLevel {
        val ordered = supported.distinct().sortedBy { it.ordinal }
        if (ordered.isEmpty()) return requested
        // Closest by distance; a tie resolves to the lower level so an
        // unsupported request never silently escalates.
        return ordered.minWith(
            compareBy({ abs(it.ordinal - requested.ordinal) }, { it.ordinal })
        )
    }

    /**
     * Returns `null` for `default`, which must not add a thinking field at all.
     * Gemini 2.5 still takes the legacy budget, Gemma only accepts an on/off
     * toggle, and every other Gemini model takes a named level.
     */
    fun googleThinkingConfig(model: String, level: LlmThinkingLevel): GoogleThinkingConfig? {
        if (level == LlmThinkingLevel.DEFAULT) return null
        val key = modelKey(model)
        return when {
            key.startsWith("gemini-2.5") -> GoogleThinkingConfig(
                thinkingBudget = googleThinkingBudget(key, level)
            )

            key.startsWith("gemma") -> GoogleThinkingConfig(
                thinkingLevel = gemmaLevel(level)
            )

            else -> GoogleThinkingConfig(thinkingLevel = googleLevel(key, level))
        }
    }

    /** Levels offered by the settings UI for the selected Google model. */
    fun googleOptions(model: String): List<LlmThinkingLevel> {
        val key = modelKey(model)
        if (key.isBlank()) return LlmThinkingLevel.entries
        if (key.startsWith("gemini-2.5")) {
            // The budget ladder can express every level, but 2.5 Pro cannot
            // turn thinking off at all.
            return if (key.startsWith("gemini-2.5-pro")) {
                LlmThinkingLevel.entries.filter { it != LlmThinkingLevel.NONE }
            } else {
                LlmThinkingLevel.entries
            }
        }
        if (key.startsWith("gemma")) {
            return listOf(
                LlmThinkingLevel.DEFAULT,
                LlmThinkingLevel.MINIMAL,
                LlmThinkingLevel.HIGH
            )
        }
        val supported = googleSupportedLevels(key) ?: return LlmThinkingLevel.entries
        return listOf(LlmThinkingLevel.DEFAULT) + supported
    }

    /**
     * Ollama's `think` field takes either a boolean or one of the effort names
     * the model advertises. Returns `null` when the field should be omitted.
     */
    fun ollamaThink(level: LlmThinkingLevel, support: OllamaThinkingSupport?): Any? {
        if (level == LlmThinkingLevel.DEFAULT) return null
        if (support == null) {
            // Capability discovery failed: forward the requested value and let
            // the server decide instead of clamping to a guessed range.
            return if (level == LlmThinkingLevel.NONE) false else level.storageKey
        }
        if (!support.supported) return null
        if (support.values.isEmpty()) {
            // The model only exposes an on/off switch.
            return level != LlmThinkingLevel.NONE
        }
        if (support.values.contains(level.storageKey)) return level.storageKey
        if (level == LlmThinkingLevel.NONE) return false
        val named = support.values.mapNotNull { LlmThinkingLevel.fromStorageKeyOrNull(it) }
        return if (named.isEmpty()) {
            support.values.first()
        } else {
            closestSupported(level, named).storageKey
        }
    }

    /** Claude replaced fixed thinking budgets with adaptive thinking in 4.6. */
    fun usesAdaptiveThinking(model: String): Boolean {
        val (major, minor) = claudeVersion(model) ?: return false
        return major > 4 || (major == 4 && minor >= 6)
    }

    /**
     * Effort hint for adaptive thinking. `xhigh` and `max` are only sent to
     * models whose documented range includes them.
     */
    fun claudeEffort(model: String, level: LlmThinkingLevel): String {
        val requested = when (level) {
            LlmThinkingLevel.MINIMAL -> LlmThinkingLevel.LOW
            else -> level
        }
        val supported = claudeSupportedEfforts(model) ?: return requested.storageKey
        return closestSupported(requested, supported).storageKey
    }

    /** `null` when the model's effort range is not known. */
    private fun claudeSupportedEfforts(model: String): List<LlmThinkingLevel>? {
        val (major, minor) = claudeVersion(model) ?: return null
        return when {
            major >= 5 -> CLAUDE_FULL_EFFORTS
            major == 4 && minor >= 7 -> CLAUDE_FULL_EFFORTS
            major == 4 && minor >= 6 -> CLAUDE_MAX_EFFORTS
            else -> null
        }
    }

    private fun claudeVersion(model: String): Pair<Int, Int>? {
        val match = CLAUDE_VERSION.find(model.lowercase(Locale.US)) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        // `claude-opus-5` has no minor part; treat it as x.0.
        val minor = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        return major to minor
    }

    /**
     * `disabled` is not available on every Claude model: Opus 5.5 and the
     * Fable/Mythos 5.x models always think, and Sonnet 5.5 only turns thinking
     * off between tool calls.
     */
    fun claudeThinkingDisable(model: String): ClaudeThinkingDisable {
        // Normalise `opus-5.5` and `opus-5-5` to the same shape.
        val key = modelKey(model).replace('.', '-')
        return when {
            key.contains("opus-5-5") -> ClaudeThinkingDisable.UNSUPPORTED
            key.contains("fable") || key.contains("mythos") -> ClaudeThinkingDisable.UNSUPPORTED
            key.contains("sonnet-5-5") -> ClaudeThinkingDisable.BETWEEN_TOOLS
            else -> ClaudeThinkingDisable.DISABLED
        }
    }

    /** Budget for providers that still require `thinking.budget_tokens`. */
    fun anthropicBudget(level: LlmThinkingLevel): Int {
        return when (level) {
            LlmThinkingLevel.MINIMAL -> 1024
            LlmThinkingLevel.LOW -> 2048
            LlmThinkingLevel.MEDIUM -> 4096
            LlmThinkingLevel.HIGH -> 8192
            LlmThinkingLevel.XHIGH -> 12288
            LlmThinkingLevel.MAX -> 15000
            else -> 2048
        }
    }

    /**
     * Models whose protocol is not known from the model list. This is only a
     * fallback; the `api` field of the OpenCode model entry wins whenever it
     * is available, because prefixes cannot tell e.g. Qwen3.8 Max (chat) from
     * Qwen3.8 Flash (messages).
     */
    fun openCodeProtocol(model: String): OpenCodeProtocol {
        val normalized = model.lowercase(Locale.US)
        return when {
            normalized.startsWith("claude-") || normalized.contains("anthropic/") ->
                OpenCodeProtocol.MESSAGES

            normalized.startsWith("gpt-") ||
                normalized.startsWith("grok-") ||
                normalized.startsWith("muse-") -> OpenCodeProtocol.RESPONSES

            normalized.startsWith("minimax-") ||
                normalized.startsWith("qwen3.") -> OpenCodeProtocol.MESSAGES

            // Gemini models have a native generateContent endpoint; the
            // gateway's chat translation does not forward thinkingLevel.
            normalized.startsWith("gemini") -> OpenCodeProtocol.GENERATE_CONTENT

            else -> OpenCodeProtocol.CHAT_COMPLETIONS
        }
    }

    /**
     * Maps the `api` field of an OpenCode model entry onto a protocol this
     * client can speak. Returns `null` for values it does not recognise.
     */
    fun openCodeProtocolFromApi(api: String?): OpenCodeProtocol? {
        val normalized = api
            ?.lowercase(Locale.US)
            ?.filter { it.isLetterOrDigit() }
            .orEmpty()
        return when {
            normalized.isEmpty() -> null
            normalized.contains("responses") -> OpenCodeProtocol.RESPONSES
            normalized.contains("messages") -> OpenCodeProtocol.MESSAGES
            normalized.contains("chat") -> OpenCodeProtocol.CHAT_COMPLETIONS
            normalized.contains("completion") -> OpenCodeProtocol.CHAT_COMPLETIONS
            normalized.contains("generatecontent") ||
                normalized.contains("generativeai") -> OpenCodeProtocol.GENERATE_CONTENT

            else -> null
        }
    }

    /**
     * Resolves the protocol from the keys of an OpenCode `api` object, which
     * is an object per protocol (`{"responses": {"base_url": ...}}`), not a
     * plain string.
     */
    fun openCodeProtocolFromApis(apiNames: Collection<String>): OpenCodeProtocol? {
        return preferredOpenCodeProtocol(apiNames.mapNotNull { openCodeProtocolFromApi(it) })
    }

    fun preferredOpenCodeProtocol(protocols: Collection<OpenCodeProtocol>): OpenCodeProtocol? {
        return OPENCODE_PROTOCOL_PRIORITY.firstOrNull { it in protocols }
            ?: protocols.firstOrNull()
    }

    /** Levels offered by the settings picker for an OpenCode model. */
    fun openCodeOptions(model: String): List<LlmThinkingLevel> {
        if (model.isBlank()) return LlmThinkingLevel.entries
        val cannotDisable = modelKey(model).contains("claude") &&
            claudeThinkingDisable(model) == ClaudeThinkingDisable.UNSUPPORTED
        return if (cannotDisable) {
            LlmThinkingLevel.entries.filter { it != LlmThinkingLevel.NONE }
        } else {
            LlmThinkingLevel.entries
        }
    }

    /**
     * Effort value for the OpenAI-style reasoning fields. Levels are only
     * clamped when the model list reported its supported efforts; otherwise
     * the requested level is forwarded unchanged.
     *
     * `reasoningToggle` mirrors `capabilities.reasoning.toggle`: some models
     * (DeepSeek, for one) keep an on/off switch next to the effort list, and
     * omitting the field there means "server default" (high), not off.
     */
    fun openCodeEffort(
        level: LlmThinkingLevel,
        supportedValues: List<String>,
        reasoningSupported: Boolean? = null,
        reasoningToggle: Boolean? = null,
        model: String? = null
    ): String? {
        if (level == LlmThinkingLevel.DEFAULT) return null
        // The model list says this model does not reason at all, so the field
        // must be omitted instead of sending a level it will ignore.
        if (reasoningSupported == false) return null
        if (level == LlmThinkingLevel.NONE) {
            // DeepSeek turns reasoning off with `thinking.type: "disabled"`
            // (Chat Completions) or `reasoning.effort: "none"` (Responses), so
            // the switch works even when the effort list has no `none` and no
            // `toggle` flag was reported.
            if (model != null && isDeepSeekModel(model)) return OPENCODE_DISABLED_EFFORT
            // `none` is not an effort, so it only works when the model
            // advertises it or exposes the separate toggle flag.
            return when {
                supportedValues.contains(OPENCODE_DISABLED_EFFORT) -> OPENCODE_DISABLED_EFFORT
                reasoningToggle == true -> OPENCODE_DISABLED_EFFORT
                // No metadata at all: keep forwarding the request.
                supportedValues.isEmpty() && reasoningToggle == null -> OPENCODE_DISABLED_EFFORT
                else -> null
            }
        }
        if (supportedValues.isEmpty()) return level.storageKey
        if (supportedValues.contains(level.storageKey)) return level.storageKey
        if (model != null && isDeepSeekModel(model)) {
            return deepSeekEffort(level, supportedValues)
        }
        val named = supportedValues.mapNotNull { LlmThinkingLevel.fromStorageKeyOrNull(it) }
        return if (named.isEmpty()) supportedValues.first() else closestSupported(level, named).storageKey
    }

    /**
     * DeepSeek documents a two-step ladder, so medium and the upper levels all
     * mean `high` (the generic nearest-value rule would pick `low` for medium)
     * and minimal/low mean `low`.
     */
    private fun deepSeekEffort(
        level: LlmThinkingLevel,
        supportedValues: List<String>
    ): String? {
        val mapped = when (level) {
            LlmThinkingLevel.MINIMAL,
            LlmThinkingLevel.LOW -> "low"

            LlmThinkingLevel.MEDIUM,
            LlmThinkingLevel.HIGH,
            LlmThinkingLevel.XHIGH -> "high"

            LlmThinkingLevel.MAX -> "max"
            else -> level.storageKey
        }
        if (supportedValues.contains(mapped)) return mapped
        val named = supportedValues.mapNotNull { LlmThinkingLevel.fromStorageKeyOrNull(it) }
        return if (named.isEmpty()) supportedValues.first() else closestSupported(level, named).storageKey
    }

    /**
     * DeepSeek's Chat Completions endpoint rejects `reasoning_effort: "none"`
     * with HTTP 400; reasoning is disabled with `thinking: {type: "disabled"}`
     * and no effort field at all.
     */
    fun deepSeekUsesThinkingToggle(model: String): Boolean {
        return isDeepSeekModel(model)
    }

    private fun isDeepSeekModel(model: String): Boolean {
        return modelKey(model).contains("deepseek")
    }

    /** Level actually sent for a Google request, or `null` when omitted. */
    fun googleAppliedLevel(model: String, level: LlmThinkingLevel): LlmThinkingLevel? {
        val config = googleThinkingConfig(model, level) ?: return null
        config.thinkingLevel?.let { name ->
            return LlmThinkingLevel.fromStorageKeyOrNull(name) ?: level
        }
        val budget = config.thinkingBudget ?: return level
        return when {
            budget <= 0 -> LlmThinkingLevel.NONE
            budget <= 128 -> LlmThinkingLevel.MINIMAL
            budget <= 1024 ->
                if (level == LlmThinkingLevel.MINIMAL) LlmThinkingLevel.MINIMAL else LlmThinkingLevel.LOW

            budget <= 8192 -> LlmThinkingLevel.MEDIUM
            else -> LlmThinkingLevel.HIGH
        }
    }

    /** Level actually sent to Ollama, or `null` when the field is omitted. */
    fun ollamaAppliedLevel(
        level: LlmThinkingLevel,
        support: OllamaThinkingSupport?
    ): LlmThinkingLevel? {
        return when (val value = ollamaThink(level, support)) {
            null -> null
            is Boolean -> if (value) level else LlmThinkingLevel.NONE
            is String -> LlmThinkingLevel.fromStorageKeyOrNull(value) ?: level
            else -> level
        }
    }

    /** Level actually sent for an OpenAI-style OpenCode request. */
    fun openCodeAppliedLevel(
        level: LlmThinkingLevel,
        supportedValues: List<String>,
        reasoningSupported: Boolean?,
        reasoningToggle: Boolean? = null,
        model: String? = null
    ): LlmThinkingLevel? {
        // A model without reasoning is already "off", so `none` is never a
        // downgrade there and no warning should be shown.
        if (level == LlmThinkingLevel.NONE && reasoningSupported == false) {
            return LlmThinkingLevel.NONE
        }
        val effort = openCodeEffort(
            level,
            supportedValues,
            reasoningSupported,
            reasoningToggle,
            model
        ) ?: return null
        return LlmThinkingLevel.fromStorageKeyOrNull(effort) ?: level
    }

    /** Level actually sent for a Claude Messages request. */
    fun claudeAppliedLevel(model: String, level: LlmThinkingLevel): LlmThinkingLevel? {
        if (level == LlmThinkingLevel.DEFAULT) return null
        if (!usesAdaptiveThinking(model)) {
            // Models that predate adaptive thinking disable it by omission.
            return if (level == LlmThinkingLevel.NONE) null else level
        }
        if (level == LlmThinkingLevel.NONE) {
            return when (claudeThinkingDisable(model)) {
                ClaudeThinkingDisable.UNSUPPORTED -> LlmThinkingLevel.LOW
                else -> LlmThinkingLevel.NONE
            }
        }
        return LlmThinkingLevel.fromStorageKeyOrNull(claudeEffort(model, level)) ?: level
    }

    /**
     * `thinkingLevel` values documented per Google model family. `null` means
     * the family is unknown, in which case the requested level is forwarded
     * unchanged.
     */
    private fun googleSupportedLevels(key: String): List<LlmThinkingLevel>? {
        return when {
            key.startsWith("gemini-4-neon") ||
                key.startsWith("gemini-4-hydrogen") -> LOW_TO_XHIGH

            // Only the documented Gemini 4 models are clamped; a new family
            // member keeps whatever level the user picked.
            key.startsWith("gemini-4-carbon") ||
                key.startsWith("gemini-4-argon") -> LOW_TO_HIGH

            key.startsWith("gemini-3.8") ||
                key.startsWith("gemini-3.7") -> LOW_TO_HIGH

            key.startsWith("gemini-3.6") ||
                key.startsWith("gemini-3.5") -> MINIMAL_TO_HIGH

            // The image variant only exposes an on/off style pair, so it has
            // to be matched before the plain Flash-Lite entry below.
            key.startsWith("gemini-3.1-flash-lite-image") -> MINIMAL_AND_HIGH

            key.startsWith("gemini-3.1-flash-lite") -> MINIMAL_TO_HIGH

            key.startsWith("gemini-3-flash-preview") -> MINIMAL_TO_HIGH

            key.contains("nano-banana-3") -> MINIMAL_MEDIUM_HIGH

            key.startsWith("gemini-robotics-er-2") -> MINIMAL_TO_HIGH

            key.startsWith("gemini-3.1-pro") -> LOW_TO_HIGH

            key.startsWith("gemini-3-pro-preview") -> LOW_AND_HIGH

            else -> null
        }
    }

    private fun googleLevel(key: String, level: LlmThinkingLevel): String {
        // Google has no "off" switch and no `max` name; both map to the
        // closest neighbour before clamping to what the model supports.
        val requested = when (level) {
            LlmThinkingLevel.NONE -> LlmThinkingLevel.MINIMAL
            LlmThinkingLevel.MAX -> LlmThinkingLevel.XHIGH
            else -> level
        }
        val supported = googleSupportedLevels(key) ?: return requested.storageKey
        return closestSupported(requested, supported).storageKey
    }

    private fun googleThinkingBudget(key: String, level: LlmThinkingLevel): Int {
        val budget = when (level) {
            LlmThinkingLevel.NONE -> 0
            LlmThinkingLevel.MINIMAL,
            LlmThinkingLevel.LOW -> 1024

            LlmThinkingLevel.MEDIUM -> 8192
            else -> 24576
        }
        // 2.5 Pro cannot disable thinking and rejects budgets below 128.
        return if (key.startsWith("gemini-2.5-pro")) budget.coerceAtLeast(128) else budget
    }

    /**
     * Gemma on the Gemini API is an on/off toggle: `minimal` disables thinking
     * and `high` enables it. Every other name is rejected with HTTP 400.
     */
    private fun gemmaLevel(level: LlmThinkingLevel): String {
        return if (level.ordinal >= LlmThinkingLevel.HIGH.ordinal) "high" else "minimal"
    }

    private fun modelKey(model: String): String {
        return model.lowercase(Locale.US).trim().removePrefix("models/")
    }
}
