package com.uviewer_android.ui.viewer

import com.uviewer_android.data.llm.LlmThinkingLevel

sealed class LlmUiState {
    data object Idle : LlmUiState()

    data class Loading(
        val selectedText: String
    ) : LlmUiState()

    data class Success(
        val selectedText: String,
        val response: String,
        /** Level the user picked, or null for `default`. */
        val requestedThinkingLevel: LlmThinkingLevel? = null,
        /** Level actually used, or null when the parameter was omitted. */
        val appliedThinkingLevel: LlmThinkingLevel? = null
    ) : LlmUiState()

    data class Error(
        val selectedText: String,
        val message: String
    ) : LlmUiState()
}
