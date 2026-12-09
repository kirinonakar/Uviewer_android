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
    fun claudeSwitchesToAdaptiveThinkingFrom45Onwards() {
        assertTrue(LlmThinkingMapping.usesAdaptiveThinking("claude-opus-4-5"))
        assertTrue(LlmThinkingMapping.usesAdaptiveThinking("claude-sonnet-4.6"))
        assertFalse(LlmThinkingMapping.usesAdaptiveThinking("claude-3-7-sonnet"))
        assertFalse(LlmThinkingMapping.usesAdaptiveThinking("gpt-5.6-luna"))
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
}
