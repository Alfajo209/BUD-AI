package com.bud.ai.tools

/** Validated, normalised arguments of one call. */
class ToolArgs(val values: Map<String, String>) {
    fun text(name: String): String = values.getValue(name)
    fun textOrNull(name: String): String? = values[name]
    fun int(name: String): Int = values.getValue(name).toInt()
    fun intOrNull(name: String): Int? = values[name]?.toInt()
}

/** What [Tool.resolve] decided before anything is executed. */
sealed interface Resolution {
    /** Ready to run (or to confirm) with these final arguments. */
    data class Ready(val args: Map<String, String>) : Resolution

    /** Stop here and show this to the user (choice, permission request or failure). */
    data class Stop(val result: ToolResult) : Resolution
}

/** Text of a confirmation card for a [Risk.CONFIRM] tool. */
data class ConfirmationText(
    val title: String,
    val prompt: String,
    val details: List<Pair<String, String>>,
    val confirmLabel: String,
)

interface Tool {
    val spec: ToolSpec

    /** False when this phone can't run the tool at all (for example, no flashlight). */
    fun isAvailable(): Boolean = true

    /** Shown when [isAvailable] is false. */
    val unavailableReason: String get() = "This phone doesn't support ${spec.title.lowercase()}."

    /** Short progress label, e.g. "Opening WhatsApp". */
    fun label(args: ToolArgs): String = spec.title

    /**
     * Turns the request into concrete arguments: looks up contacts, finds the app, checks times.
     * Must not change anything on the phone.
     */
    suspend fun resolve(args: ToolArgs): Resolution = Resolution.Ready(args.values)

    /** Required for [Risk.CONFIRM] tools. */
    fun confirmation(args: ToolArgs): ConfirmationText =
        error("${spec.name} has no confirmation text")

    /** Performs the action. Called by [ToolExecutor] only, after validation and (if needed) confirmation. */
    suspend fun execute(args: ToolArgs): ToolResult
}
