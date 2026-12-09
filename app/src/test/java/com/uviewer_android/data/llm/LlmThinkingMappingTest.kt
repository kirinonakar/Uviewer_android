package com.uviewer_android.data.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmThinkingMappingTest {

    @Test
    fun googleKeepsExtendedLevelsForModelsThatSupportThem() {
        assertEquals(
            "xhigh",
            LlmThinkingMapping.googleThinkingConfig("gemini-4-neon", LlmThinkingLevel.XHIGH)?.thinkingLevel
        )
        assertEquals(
            "xhigh",
            LlmThinkingMapping.googleThinkingConfig("gemini-4-hydrogen", LlmThinkingLevel.MAX)?.thinkingLevel
        )
    }

    @Test
    fun googleClampsOnlyLevelsTheModelRejects() {
        assertEquals(
            "high",
            LlmThinkingMapping.googleThinkingConfig("gemini-4-carbon", LlmThinkingLevel.XHIGH)?.thinkingLevel
        )
        assertEquals(
            "low",
            LlmThinkingMapping.googleThinkingConfig("gemini-4-carbon", LlmThinkingLevel.MINIMAL)?.thinkingLevel
        )
        assertEquals(
            "low",
            LlmThinkingMapping.googleThinkingConfig("gemini-3.7-flash", LlmThinkingLevel.NONE)?.thinkingLevel
        )
    }

    @Test
    fun googleForwardsMinimalWhenTheModelSupportsIt() {
        assertEquals(
            "minimal",
            LlmThinkingMapping.googleThinkingConfig("gemini-3.6-flash", LlmThinkingLevel.MINIMAL)?.thinkingLevel
        )
        assertEquals(
            "minimal",
            LlmThinkingMapping.googleThinkingConfig("gemini-3.5-flash-lite", LlmThinkingLevel.MINIMAL)?.thinkingLevel
        )
    }

    @Test
    fun googleKeepsGemmaOnItsTwoSupportedValues() {
        assertEquals(
            "minimal",
            LlmThinkingMapping.googleThinkingConfig("gemma-4-27b", LlmThinkingLevel.MEDIUM)?.thinkingLevel
        )
        assertEquals(
            "high",
            LlmThinkingMapping.googleThinkingConfig("gemma-4-27b", LlmThinkingLevel.HIGH)?.thinkingLevel
        )
        assertEquals(
            listOf(LlmThinkingLevel.DEFAULT, LlmThinkingLevel.MINIMAL, LlmThinkingLevel.HIGH),
            LlmThinkingMapping.googleOptions("gemma-4-27b")
        )
    }

    @Test
    fun gemini25UsesTheBudgetFieldInsteadOfALevel() {
        val flash = LlmThinkingMapping.googleThinkingConfig("gemini-2.5-flash", LlmThinkingLevel.LOW)
        assertNull(flash?.thinkingLevel)
        assertEquals(1024, flash?.thinkingBudget)

        // 2.5 Pro cannot disable thinking, so the budget never drops to zero.
        val pro = LlmThinkingMapping.googleThinkingConfig("gemini-2.5-pro", LlmThinkingLevel.NONE)
        assertEquals(128, pro?.thinkingBudget)
    }

    @Test
    fun defaultAddsNoGoogleThinkingConfig() {
        assertNull(LlmThinkingMapping.googleThinkingConfig("gemini-4-hydrogen", LlmThinkingLevel.DEFAULT))
    }

    @Test
    fun unknownGoogleModelsAreNotClamped() {
        assertEquals(
            "minimal",
            LlmThinkingMapping.googleThinkingConfig("gemini-9-experimental", LlmThinkingLevel.MINIMAL)?.thinkingLevel
        )
    }

    @Test
    fun ollamaUsesABooleanForToggleOnlyModels() {
        val toggle = OllamaThinkingSupport(supported = true)
        assertEquals(true, LlmThinkingMapping.ollamaThink(LlmThinkingLevel.LOW, toggle))
        assertEquals(false, LlmThinkingMapping.ollamaThink(LlmThinkingLevel.NONE, toggle))
        assertNull(LlmThinkingMapping.ollamaThink(LlmThinkingLevel.DEFAULT, toggle))
    }

    @Test
    fun ollamaForwardsAnAdvertisedLevelUnchanged() {
        val support = OllamaThinkingSupport(true, listOf("minimal", "low", "medium", "high"))
        assertEquals("minimal", LlmThinkingMapping.ollamaThink(LlmThinkingLevel.MINIMAL, support))
    }

    @Test
    fun ollamaClampsToAdvertisedValuesAndSkipsNonThinkingModels() {
        val gptOss = OllamaThinkingSupport(true, listOf("low", "medium", "high"))
        assertEquals("low", LlmThinkingMapping.ollamaThink(LlmThinkingLevel.MINIMAL, gptOss))
        assertEquals("high", LlmThinkingMapping.ollamaThink(LlmThinkingLevel.MAX, gptOss))
        assertNull(LlmThinkingMapping.ollamaThink(LlmThinkingLevel.HIGH, OllamaThinkingSupport(false)))
    }

    @Test
    fun ollamaWithoutCapabilitiesForwardsTheRequestedValue() {
        assertNull(LlmThinkingMapping.ollamaThink(LlmThinkingLevel.DEFAULT, null))
        assertEquals(false, LlmThinkingMapping.ollamaThink(LlmThinkingLevel.NONE, null))
        assertEquals("minimal", LlmThinkingMapping.ollamaThink(LlmThinkingLevel.MINIMAL, null))
        assertEquals("xhigh", LlmThinkingMapping.ollamaThink(LlmThinkingLevel.XHIGH, null))
        assertEquals("max", LlmThinkingMapping.ollamaThink(LlmThinkingLevel.MAX, null))
    }

    @Test
    fun claudeSwitchesToAdaptiveThinkingFrom46Onwards() {
        assertFalse(LlmThinkingMapping.usesAdaptiveThinking("claude-opus-4-5"))
        assertTrue(LlmThinkingMapping.usesAdaptiveThinking("claude-opus-4-6"))
        assertTrue(LlmThinkingMapping.usesAdaptiveThinking("claude-sonnet-5-5"))
        assertFalse(LlmThinkingMapping.usesAdaptiveThinking("claude-3-7-sonnet"))
        assertFalse(LlmThinkingMapping.usesAdaptiveThinking("gpt-5.6-luna"))
    }

    @Test
    fun claudeKeepsXHighAndMaxOnlyWhereTheyAreDocumented() {
        assertEquals("xhigh", LlmThinkingMapping.claudeEffort("claude-opus-5-5", LlmThinkingLevel.XHIGH))
        assertEquals("xhigh", LlmThinkingMapping.claudeEffort("claude-opus-4-8", LlmThinkingLevel.XHIGH))
        assertEquals("high", LlmThinkingMapping.claudeEffort("claude-opus-4-6", LlmThinkingLevel.XHIGH))
        assertEquals("max", LlmThinkingMapping.claudeEffort("claude-opus-5-5", LlmThinkingLevel.MAX))
        assertEquals("max", LlmThinkingMapping.claudeEffort("claude-opus-4-8", LlmThinkingLevel.MAX))
        // Claude 4.6 accepts `max` but not `xhigh`.
        assertEquals("max", LlmThinkingMapping.claudeEffort("claude-opus-4-6", LlmThinkingLevel.MAX))
    }

    @Test
    fun googleCoversTheRemainingDocumentedFamilies() {
        assertEquals(
            "minimal",
            LlmThinkingMapping.googleThinkingConfig("gemini-3.1-flash-lite", LlmThinkingLevel.MINIMAL)?.thinkingLevel
        )
        assertEquals(
            "minimal",
            LlmThinkingMapping.googleThinkingConfig("gemini-3-flash-preview", LlmThinkingLevel.MINIMAL)?.thinkingLevel
        )
        assertEquals(
            "minimal",
            LlmThinkingMapping.googleThinkingConfig("gemini-robotics-er-2-preview", LlmThinkingLevel.MINIMAL)?.thinkingLevel
        )
        assertEquals(
            "high",
            LlmThinkingMapping.googleThinkingConfig("gemini-nano-banana-3", LlmThinkingLevel.XHIGH)?.thinkingLevel
        )
        assertEquals(
            "high",
            LlmThinkingMapping.googleThinkingConfig("gemini-3.1-flash-lite-image", LlmThinkingLevel.MEDIUM)?.thinkingLevel
        )
    }

    @Test
    fun unknownGeminiFourModelsKeepTheirRequestedLevel() {
        assertEquals(
            "xhigh",
            LlmThinkingMapping.googleThinkingConfig("gemini-4-vega", LlmThinkingLevel.XHIGH)?.thinkingLevel
        )
    }

    @Test
    fun openCodeEffortIsOnlyClampedWithCapabilityMetadata() {
        assertNull(LlmThinkingMapping.openCodeEffort(LlmThinkingLevel.DEFAULT, emptyList()))
        assertEquals("xhigh", LlmThinkingMapping.openCodeEffort(LlmThinkingLevel.XHIGH, emptyList()))
        assertEquals(
            "high",
            LlmThinkingMapping.openCodeEffort(LlmThinkingLevel.XHIGH, listOf("low", "medium", "high"))
        )
        assertNull(LlmThinkingMapping.openCodeEffort(LlmThinkingLevel.NONE, listOf("low", "medium", "high")))
    }

    @Test
    fun claudeModelsUseTheMessagesProtocol() {
        assertEquals(OpenCodeProtocol.MESSAGES, LlmThinkingMapping.openCodeProtocol("claude-opus-4-5"))
        assertEquals(OpenCodeProtocol.RESPONSES, LlmThinkingMapping.openCodeProtocol("gpt-5.6-luna"))
        assertEquals(OpenCodeProtocol.CHAT_COMPLETIONS, LlmThinkingMapping.openCodeProtocol("deepseek-chat"))
    }

    @Test
    fun openCodeProtocolComesFromTheModelApiField() {
        assertEquals(
            OpenCodeProtocol.MESSAGES,
            LlmThinkingMapping.openCodeProtocolFromApi("anthropic-messages")
        )
        assertEquals(
            OpenCodeProtocol.RESPONSES,
            LlmThinkingMapping.openCodeProtocolFromApi("openai-responses")
        )
        assertEquals(
            OpenCodeProtocol.CHAT_COMPLETIONS,
            LlmThinkingMapping.openCodeProtocolFromApi("openai-chat-completions")
        )
        assertEquals(
            OpenCodeProtocol.GENERATE_CONTENT,
            LlmThinkingMapping.openCodeProtocolFromApi("google-generative-ai")
        )
        assertNull(LlmThinkingMapping.openCodeProtocolFromApi(null))
        assertNull(LlmThinkingMapping.openCodeProtocolFromApi("something-else"))
    }

    @Test
    fun openCodeProtocolIsReadFromTheApiObjectKeys() {
        assertEquals(
            OpenCodeProtocol.GENERATE_CONTENT,
            LlmThinkingMapping.openCodeProtocolFromApis(
                listOf("google-generative-ai", "openai-chat-completions")
            )
        )
        assertEquals(
            OpenCodeProtocol.MESSAGES,
            LlmThinkingMapping.openCodeProtocolFromApis(listOf("anthropic-messages"))
        )
        assertNull(LlmThinkingMapping.openCodeProtocolFromApis(emptyList()))
    }

    @Test
    fun claudeModelsThatAlwaysThinkCannotDisableIt() {
        assertEquals(
            ClaudeThinkingDisable.UNSUPPORTED,
            LlmThinkingMapping.claudeThinkingDisable("claude-opus-5-5")
        )
        assertEquals(
            ClaudeThinkingDisable.UNSUPPORTED,
            LlmThinkingMapping.claudeThinkingDisable("claude-opus-5.5")
        )
        assertEquals(
            ClaudeThinkingDisable.UNSUPPORTED,
            LlmThinkingMapping.claudeThinkingDisable("claude-fable-5-1")
        )
        assertEquals(
            ClaudeThinkingDisable.BETWEEN_TOOLS,
            LlmThinkingMapping.claudeThinkingDisable("claude-sonnet-5-5")
        )
        assertEquals(
            ClaudeThinkingDisable.DISABLED,
            LlmThinkingMapping.claudeThinkingDisable("claude-opus-4-6")
        )
    }

    @Test
    fun openCodeHidesNoneWhenThinkingCannotBeDisabled() {
        assertFalse(LlmThinkingLevel.NONE in LlmThinkingMapping.openCodeOptions("claude-opus-5-5"))
        assertTrue(LlmThinkingLevel.NONE in LlmThinkingMapping.openCodeOptions("claude-opus-4-6"))
    }

    @Test
    fun claudeIntegerVersionsUseAdaptiveThinking() {
        assertTrue(LlmThinkingMapping.usesAdaptiveThinking("claude-opus-5"))
        assertTrue(LlmThinkingMapping.usesAdaptiveThinking("claude-sonnet-5"))
        assertTrue(LlmThinkingMapping.usesAdaptiveThinking("claude-fable-5"))
        assertTrue(LlmThinkingMapping.usesAdaptiveThinking("claude-mythos-5"))
        assertEquals("xhigh", LlmThinkingMapping.claudeEffort("claude-opus-5", LlmThinkingLevel.XHIGH))
        assertEquals("max", LlmThinkingMapping.claudeEffort("claude-sonnet-5", LlmThinkingLevel.MAX))
    }

    @Test
    fun appliedLevelsReportWhatWasActuallySent() {
        assertNull(LlmThinkingMapping.googleAppliedLevel("gemini-4-hydrogen", LlmThinkingLevel.DEFAULT))
        assertEquals(
            LlmThinkingLevel.LOW,
            LlmThinkingMapping.googleAppliedLevel("gemini-4-carbon", LlmThinkingLevel.MINIMAL)
        )
        assertEquals(
            LlmThinkingLevel.XHIGH,
            LlmThinkingMapping.googleAppliedLevel("gemini-4-hydrogen", LlmThinkingLevel.MAX)
        )
        assertEquals(
            LlmThinkingLevel.HIGH,
            LlmThinkingMapping.ollamaAppliedLevel(
                LlmThinkingLevel.MAX,
                OllamaThinkingSupport(true, listOf("low", "medium", "high"))
            )
        )
        assertNull(
            LlmThinkingMapping.ollamaAppliedLevel(
                LlmThinkingLevel.HIGH,
                OllamaThinkingSupport(false)
            )
        )
        assertEquals(
            LlmThinkingLevel.NONE,
            LlmThinkingMapping.claudeAppliedLevel("claude-opus-4-6", LlmThinkingLevel.NONE)
        )
        assertEquals(
            LlmThinkingLevel.LOW,
            LlmThinkingMapping.claudeAppliedLevel("claude-opus-5-5", LlmThinkingLevel.NONE)
        )
    }

    @Test
    fun openCodeEffortSkipsModelsWithoutReasoning() {
        assertNull(
            LlmThinkingMapping.openCodeEffort(
                LlmThinkingLevel.HIGH,
                listOf("low", "medium", "high"),
                reasoningSupported = false
            )
        )
        assertEquals(
            "high",
            LlmThinkingMapping.openCodeEffort(
                LlmThinkingLevel.HIGH,
                listOf("low", "medium", "high"),
                reasoningSupported = true
            )
        )
    }

    @Test
    fun openCodeSendsNoneWhenTheModelExposesAReasoningToggle() {
        // DeepSeek: effort = [low, high, max] plus toggle = true. Omitting the
        // field would leave the server on its default profile instead of off.
        assertEquals(
            "none",
            LlmThinkingMapping.openCodeEffort(
                level = LlmThinkingLevel.NONE,
                supportedValues = listOf("low", "high", "max"),
                reasoningSupported = true,
                reasoningToggle = true,
                model = "deepseek-v4"
            )
        )
        // A model that does not advertise the toggle must still omit the field.
        assertNull(
            LlmThinkingMapping.openCodeEffort(
                level = LlmThinkingLevel.NONE,
                supportedValues = listOf("low", "high", "max"),
                reasoningSupported = true,
                reasoningToggle = false,
                model = "gpt-5.6-luna"
            )
        )
    }

    @Test
    fun deepSeekUsesItsTwoStepLadder() {
        val efforts = listOf("low", "high", "max")
        assertEquals(
            "low",
            LlmThinkingMapping.openCodeEffort(
                LlmThinkingLevel.MINIMAL,
                efforts,
                model = "deepseek-v4"
            )
        )
        assertEquals(
            "low",
            LlmThinkingMapping.openCodeEffort(
                LlmThinkingLevel.LOW,
                efforts,
                model = "deepseek-v4"
            )
        )
        assertEquals(
            "high",
            LlmThinkingMapping.openCodeEffort(
                LlmThinkingLevel.MEDIUM,
                efforts,
                model = "deepseek-v4"
            )
        )
        assertEquals(
            "high",
            LlmThinkingMapping.openCodeEffort(
                LlmThinkingLevel.XHIGH,
                efforts,
                model = "deepseek-v4"
            )
        )
        assertEquals(
            "max",
            LlmThinkingMapping.openCodeEffort(
                LlmThinkingLevel.MAX,
                efforts,
                model = "deepseek-v4"
            )
        )
    }

    @Test
    fun deepSeekChatCompletionsUseTheThinkingToggle() {
        // DeepSeek rejects `reasoning_effort: "none"` (HTTP 400); the caller
        // must send `thinking: {type: "disabled"}` instead.
        assertTrue(LlmThinkingMapping.deepSeekUsesThinkingToggle("deepseek-flash"))
        assertTrue(LlmThinkingMapping.deepSeekUsesThinkingToggle("deepseek-v4"))
        assertFalse(LlmThinkingMapping.deepSeekUsesThinkingToggle("gpt-5.6-luna"))
    }

    @Test
    fun deepSeekWithoutToggleMetadataIsNotReportedAsADowngrade() {
        // OpenCode Go deepseek reports effort = [low, high, max] and may omit
        // `toggle`; Chat Completions still disables reasoning with
        // thinking.type, so `none` must not be reported as a fallback.
        assertEquals(
            "none",
            LlmThinkingMapping.openCodeEffort(
                LlmThinkingLevel.NONE,
                listOf("low", "high", "max"),
                reasoningSupported = true,
                model = "deepseek-v4"
            )
        )
        assertEquals(
            LlmThinkingLevel.NONE,
            LlmThinkingMapping.openCodeAppliedLevel(
                LlmThinkingLevel.NONE,
                listOf("low", "high", "max"),
                reasoningSupported = true,
                model = "deepseek-v4"
            )
        )
        // A model that never reasons is already off for `none`.
        assertEquals(
            LlmThinkingLevel.NONE,
            LlmThinkingMapping.openCodeAppliedLevel(
                LlmThinkingLevel.NONE,
                emptyList(),
                reasoningSupported = false,
                model = "plain-model"
            )
        )
    }
}
