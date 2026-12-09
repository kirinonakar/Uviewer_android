package com.uviewer_android.data.llm

/** Providers supported by the in-app text explanation action. */
enum class LlmProvider(
    val storageKey: String,
    val defaultModel: String
) {
    GOOGLE("google", "gemini-3.6-flash"),
    OLLAMA_CLOUD("ollama_cloud", "gpt-oss:120b"),
    OPENCODE_GO("opencode_go", "gpt-5.6-luna"),
    ZEN("zen", "gpt-5.6-sol");

    companion object {
        fun fromStorageKey(value: String?): LlmProvider {
            return entries.firstOrNull { it.storageKey == value } ?: GOOGLE
        }
    }
}

enum class LlmThinkingLevel(val storageKey: String) {
    DEFAULT("default"),
    NONE("none"),
    MINIMAL("minimal"),
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high"),
    XHIGH("xhigh"),
    MAX("max");

    companion object {
        /** Key written by older builds before `disable` was renamed to `none`. */
        private const val LEGACY_DISABLE_KEY = "disable"

        fun fromStorageKeyOrNull(value: String?): LlmThinkingLevel? {
            if (value == LEGACY_DISABLE_KEY) return NONE
            return entries.firstOrNull { it.storageKey == value }
        }

        fun fromStorageKey(value: String?): LlmThinkingLevel {
            return fromStorageKeyOrNull(value) ?: DEFAULT
        }

        fun optionsFor(provider: LlmProvider, model: String? = null): List<LlmThinkingLevel> {
            // Providers whose model list carries no capability metadata show
            // the full ladder; LlmClient maps a level to the closest value the
            // provider actually accepts. Google documents its supported levels
            // per model family, so the picker can hide unusable options, and
            // Claude models that always think cannot offer `none`.
            return when (provider) {
                LlmProvider.GOOGLE -> LlmThinkingMapping.googleOptions(model.orEmpty())
                LlmProvider.OPENCODE_GO,
                LlmProvider.ZEN -> LlmThinkingMapping.openCodeOptions(model.orEmpty())
                else -> entries
            }
        }
    }
}

data class LlmModelOption(
    val id: String,
    val displayName: String = id
)

data class LlmPromptPreset(
    val id: String,
    val name: String,
    val prompt: String,
    val isBuiltIn: Boolean = false
)

fun LlmThinkingLevel.isAllowedFor(provider: LlmProvider): Boolean {
    return this in LlmThinkingLevel.optionsFor(provider)
}
