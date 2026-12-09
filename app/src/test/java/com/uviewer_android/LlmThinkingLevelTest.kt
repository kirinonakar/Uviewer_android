package com.uviewer_android

import com.uviewer_android.data.llm.LlmProvider
import com.uviewer_android.data.llm.LlmThinkingLevel
import com.uviewer_android.data.llm.isAllowedFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmThinkingLevelTest {
    @Test
    fun legacyDisableKeyLoadsAsNone() {
        assertEquals(LlmThinkingLevel.NONE, LlmThinkingLevel.fromStorageKey("disable"))
        assertEquals(LlmThinkingLevel.NONE, LlmThinkingLevel.fromStorageKey("none"))
    }

    @Test
    fun everyProviderOffersEveryLevelInOrder() {
        val expected = listOf("default", "none", "minimal", "low", "medium", "high", "xhigh", "max")
        LlmProvider.entries.forEach { provider ->
            assertEquals(expected, LlmThinkingLevel.optionsFor(provider).map { it.storageKey })
        }
    }

    @Test
    fun everyLevelIsSelectableForEveryProvider() {
        LlmProvider.entries.forEach { provider ->
            LlmThinkingLevel.entries.forEach { level ->
                assertTrue("$level should be allowed for $provider", level.isAllowedFor(provider))
            }
        }
    }

    @Test
    fun unknownKeysFallBackToDefault() {
        assertEquals(LlmThinkingLevel.DEFAULT, LlmThinkingLevel.fromStorageKey("bogus"))
        assertEquals(LlmThinkingLevel.DEFAULT, LlmThinkingLevel.fromStorageKey(null))
        assertNull(LlmThinkingLevel.fromStorageKeyOrNull("bogus"))
    }
}
