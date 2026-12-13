package com.bud.ai.assistant

enum class Sender { USER, BUD }

/** Progress of a task BUD is executing. [fraction] null means indeterminate. */
data class TaskProgress(
    val label: String,
    val fraction: Float?,
    val completed: Boolean = false,
)

data class ChatMessage(
    val id: Long,
    val sender: Sender,
    val text: String,
    val timestamp: Long,
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    /** Command to re-run when the user taps Retry on a failed reply. */
    val retryCommand: String? = null,
    val task: TaskProgress? = null,
)
