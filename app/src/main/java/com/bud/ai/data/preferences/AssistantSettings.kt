package com.bud.ai.data.preferences

/** Non-visual settings that already work in Stage 1. */
data class AssistantSettings(
    val speakResponses: Boolean = false,
    val speechRate: Float = 1f,
    val showTimestamps: Boolean = true,
)
