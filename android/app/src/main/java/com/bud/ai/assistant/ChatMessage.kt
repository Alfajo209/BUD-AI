package com.bud.ai.assistant

import com.bud.ai.tools.ChoiceOption
import com.bud.ai.tools.Outcome
import com.bud.ai.tools.ToolCall

enum class Sender { USER, BUD }

/** Progress of a task BUD is executing. [fraction] null means indeterminate. */
data class TaskProgress(
    val label: String,
    val fraction: Float?,
    val completed: Boolean = false,
)

/** Something BUD needs from the user before it can continue. */
sealed interface PendingAction {
    /** [token] is held by the executor; only it can run the prepared request, once. */
    data class Confirm(
        val token: String,
        val title: String,
        val details: List<Pair<String, String>>,
        val confirmLabel: String,
    ) : PendingAction

    data class Choose(val options: List<ChoiceOption>) : PendingAction

    data class Permission(val permission: String, val label: String, val call: ToolCall) : PendingAction
}

enum class ActionStatus { PENDING, ACCEPTED, DECLINED, EXPIRED }

/** A confirmation, choice or permission card attached to one of BUD's messages. */
data class ActionCard(
    val action: PendingAction,
    val status: ActionStatus = ActionStatus.PENDING,
    /** What the user picked, shown once resolved. */
    val note: String? = null,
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
    val card: ActionCard? = null,
    /** How far BUD could check the result of a tool. */
    val outcome: Outcome? = null,
    /** Who understood the request, e.g. "On-phone rules", plus a fallback note when there was one. */
    val via: String? = null,
)
