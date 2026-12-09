package com.uviewer_android.data.llm

import java.util.Locale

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
    MESSAGES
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
    private val LOW_AND_HIGH = listOf(
        LlmThinkingLevel.LOW,
        LlmThinkingLevel.HIGH
    )

    /** `claude-opus-4-5`, `claude-sonnet-4.6`, `claude-3-7-sonnet`, ... */
    private val CLAUDE_VERSION = Regex("""claude[^0-9]*(\d+)[.-](\d+)""")

    fun closestSupported(
        requested: LlmThinkingLevel,
        supported: Collection<LlmThinkingLevel>
    ): LlmThinkingLevel {
        val ordered = supported.distinct().sortedBy { it.ordinal }
        return ordered.lastOrNull { it.ordinal <= requested.ordinal } ?: ordered.first()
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
        // Capability discovery failed: forward the requested name instead of
        // silently rewriting it, and let the server decide.
        val capabilities = support ?: OllamaThinkingSupport(
            supported = true,
            values = LOW_TO_HIGH.map { it.storageKey }
        )
        if (!capabilities.supported) return null
        if (capabilities.values.isEmpty()) {
            // The model only exposes an on/off switch.
            return level != LlmThinkingLevel.NONE
        }
        if (capabilities.values.contains(level.storageKey)) return level.storageKey
        if (level == LlmThinkingLevel.NONE) return false
        val named = capabilities.values.mapNotNull { LlmThinkingLevel.fromStorageKeyOrNull(it) }
        return if (named.isEmpty()) {
            capabilities.values.first()
        } else {
            closestSupported(level, named).storageKey
        }
    }

    /** Claude 4.5+ replaced fixed thinking budgets with adaptive thinking. */
    fun usesAdaptiveThinking(model: String): Boolean {
        val match = CLAUDE_VERSION.find(model.lowercase(Locale.US)) ?: return false
        val major = match.groupValues[1].toIntOrNull() ?: return false
        val minor = match.groupValues[2].toIntOrNull() ?: return false
        return major > 4 || (major == 4 && minor >= 5)
    }

    fun claudeEffort(level: LlmThinkingLevel): String {
        return when (level) {
            LlmThinkingLevel.MINIMAL,
            LlmThinkingLevel.LOW -> "low"

            LlmThinkingLevel.MEDIUM -> "medium"

            LlmThinkingLevel.HIGH,
            LlmThinkingLevel.XHIGH -> "high"

            LlmThinkingLevel.MAX -> "max"

            else -> "high"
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

            else -> OpenCodeProtocol.CHAT_COMPLETIONS
        }
    }

    /**
     * Effort value for the OpenAI-style reasoning fields. Levels are only
     * clamped when the model list reported its supported efforts; otherwise
     * the requested level is forwarded unchanged.
     */
    fun openCodeEffort(level: LlmThinkingLevel, supportedValues: List<String>): String? {
        if (level == LlmThinkingLevel.DEFAULT) return null
        if (supportedValues.isEmpty()) return level.storageKey
        if (supportedValues.contains(level.storageKey)) return level.storageKey
        // Thinking cannot be disabled on this model, so leave the field out
        // and let the model use its own default.
        if (level == LlmThinkingLevel.NONE) return null
        val named = supportedValues.mapNotNull { LlmThinkingLevel.fromStorageKeyOrNull(it) }
        return if (named.isEmpty()) supportedValues.first() else closestSupported(level, named).storageKey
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

            key.startsWith("gemini-4") -> LOW_TO_HIGH

            key.startsWith("gemini-3.8") ||
                key.startsWith("gemini-3.7") -> LOW_TO_HIGH

            key.startsWith("gemini-3.6") ||
                key.startsWith("gemini-3.5") -> MINIMAL_TO_HIGH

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
