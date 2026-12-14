package com.bud.ai.tools

/** Groups shown on the Capabilities screen. */
enum class ToolCategory(val title: String) {
    APPLICATIONS("Applications"),
    COMMUNICATION("Communication"),
    PHONE_SETTINGS("Phone settings"),
    REMINDERS("Reminders, alarms & timers"),
    DEVICE("Device information"),
}

/** How carefully the executor treats a tool. */
enum class Risk {
    /** Runs straight away: reading device state, opening screens, switching the torch. */
    SAFE,

    /** Prepared first, then shown to the user. Runs only after the user confirms (messages and similar). */
    CONFIRM,
}

/** Argument types. Every argument travels as a string so a language model can emit it as JSON. */
sealed interface ParamType {
    data object Text : ParamType
    data class Integer(val min: Int, val max: Int) : ParamType
    data class Choice(val values: List<String>) : ParamType

    /** ISO-8601 local date-time, e.g. 2026-12-15T18:30. */
    data object DateTime : ParamType
}

data class ParamSpec(
    val name: String,
    val type: ParamType,
    val description: String,
    val required: Boolean = true,
)

/** Everything BUD (and later the model) knows about one tool. */
data class ToolSpec(
    val name: String,
    val title: String,
    val category: ToolCategory,
    val description: String,
    val params: List<ParamSpec>,
    val risk: Risk,
    /** Example phrases, shown on the Capabilities screen. */
    val examples: List<String>,
    /**
     * True when the tool brings another app or Android screen to the front. Android blocks background apps
     * from opening screens, so a multi-step plan may contain at most one of these, run last.
     */
    val opensScreen: Boolean = false,
)

/**
 * A structured tool request. This is the only way anything asks BUD to act:
 * `{"tool": "open_app", "args": {"name": "WhatsApp"}}`.
 */
data class ToolCall(val tool: String, val args: Map<String, String> = emptyMap())

/** How far BUD could check the result. Reported honestly to the user. */
enum class Outcome {
    /** BUD changed something and read the new state back. */
    VERIFIED,

    /** Another app or Android screen was opened; the user finishes there. */
    HANDED_OFF,

    /** Information was read; nothing changed. */
    INFORMATION,
}

data class ChoiceOption(val label: String, val detail: String?, val call: ToolCall)

sealed interface ToolResult {
    data class Done(val message: String, val outcome: Outcome) : ToolResult

    /**
     * The executor is holding a prepared request. It runs only through [ToolExecutor.confirm] with this
     * [token], once. [prompt] is what BUD says; [details] are shown on the confirmation card.
     */
    data class NeedsConfirmation(
        val token: String,
        val title: String,
        val prompt: String,
        val details: List<Pair<String, String>>,
        val confirmLabel: String,
    ) : ToolResult

    /** Several possible targets (e.g. two contacts named Ravi). Each option is a new request. */
    data class NeedsChoice(val prompt: String, val options: List<ChoiceOption>) : ToolResult

    /** An Android runtime permission is missing. Run [call] again once it is granted. */
    data class NeedsPermission(val permission: String, val label: String, val reason: String, val call: ToolCall) : ToolResult

    data class Failed(val message: String, val retryable: Boolean = true) : ToolResult
}

/** Thrown by tools for expected failures; the message is shown to the user. */
class ToolException(message: String) : Exception(message)
