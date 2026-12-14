package com.bud.ai.assistant

import com.bud.ai.assistant.understanding.Plan
import com.bud.ai.assistant.understanding.Understanding
import com.bud.ai.tools.Outcome
import com.bud.ai.tools.ToolCall
import com.bud.ai.tools.ToolExecutor
import com.bud.ai.tools.ToolResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow

/** Events emitted while BUD handles one request. The UI and orb are driven only by these. */
sealed interface EngineEvent {
    data class Phase(val state: OrbState, val label: String) : EngineEvent
    data class Progress(val label: String, val fraction: Float?) : EngineEvent
    /** A streamed piece of the reply text. */
    data class Chunk(val text: String) : EngineEvent
    data class Completed(val outcome: Outcome? = null) : EngineEvent
    data class Failed(val message: String, val retryable: Boolean = true) : EngineEvent

    /** The request needs the user (confirmation, a choice or a permission). Ends this run. */
    data class AwaitingUser(val text: String, val action: PendingAction) : EngineEvent

    /** Who understood the request (and why a fallback happened, if it did). */
    data class Source(val label: String, val note: String?) : EngineEvent
}

/** Anything that can answer a request. */
interface AssistantEngine {
    fun handle(input: String): Flow<EngineEvent>

    /** Runs a tool request chosen by the user (a choice card) or re-run after a permission grant. */
    fun runTool(call: ToolCall): Flow<EngineEvent>

    /** Runs a request the user confirmed. */
    fun confirm(token: String): Flow<EngineEvent>

    fun decline(token: String)
}

/**
 * [Understanding] turns words into structured tool requests (BUD model on the owner's server, or on-phone
 * rules), and the [ToolExecutor] (validation + permission layer) decides whether and how they run.
 * Short pacing delays keep each phase visible on the orb; the work itself is real.
 */
class ToolEngine(
    private val understanding: Understanding,
    private val executor: ToolExecutor,
    private val pacingMs: Long = 220,
    private val streamDelayMs: Long = 18,
) : AssistantEngine {

    override fun handle(input: String): Flow<EngineEvent> = flow {
        emit(EngineEvent.Phase(OrbState.PROCESSING, "Understanding your request"))
        delay(pacingMs)
        val understood = understanding.understand(input)
        emit(EngineEvent.Source(understood.source.label, understood.note))
        when (val plan = understood.plan) {
            Plan.Greeting -> reply(GREETING)
            Plan.Help -> reply(helpText())
            is Plan.Clarify -> reply(plan.question)
            is Plan.Unsupported -> reply(UNSUPPORTED)
            is Plan.MultiStep -> runSteps(plan.calls)
            is Plan.UseTool -> {
                val label = executor.label(plan.call)
                emit(EngineEvent.Phase(OrbState.PLANNING, "Planning: $label"))
                delay(pacingMs)
                execute(label) { executor.run(plan.call) }
            }
        }
    }.guarded()

    override fun runTool(call: ToolCall): Flow<EngineEvent> = flow {
        execute(executor.label(call)) { executor.run(call) }
    }.guarded()

    override fun confirm(token: String): Flow<EngineEvent> = flow {
        execute("Carrying out your request") { executor.confirm(token) }
    }.guarded()

    override fun decline(token: String) = executor.decline(token)

    /** Built from the tools this phone can really run, so it never lists something BUD can't do. */
    fun helpText(): String {
        val titles = executor.registry.available().map { it.spec.title.replaceFirstChar { c -> c.lowercase() } }
        val list = if (titles.size > 1) titles.dropLast(1).joinToString(", ") + " and " + titles.last() else titles.joinToString()
        return "Here's what I can do right now: $list. I always ask before preparing a message. " +
            "Open Capabilities from the home screen for examples."
    }

    private suspend fun FlowCollector<EngineEvent>.execute(label: String, block: suspend () -> ToolResult) {
        emit(EngineEvent.Phase(OrbState.EXECUTING, label))
        emit(EngineEvent.Progress(label, null))
        when (val r = block()) {
            is ToolResult.Done -> {
                emit(EngineEvent.Progress(label, 1f))
                stream(r.message)
                emit(EngineEvent.Completed(r.outcome))
            }
            is ToolResult.NeedsConfirmation -> emit(
                EngineEvent.AwaitingUser(r.prompt, PendingAction.Confirm(r.token, r.title, r.details, r.confirmLabel)),
            )
            is ToolResult.NeedsChoice -> emit(EngineEvent.AwaitingUser(r.prompt, PendingAction.Choose(r.options)))
            is ToolResult.NeedsPermission -> emit(
                EngineEvent.AwaitingUser(r.reason, PendingAction.Permission(r.permission, r.label, r.call)),
            )
            is ToolResult.Failed -> emit(EngineEvent.Failed(r.message, r.retryable))
        }
    }

    /**
     * BUD Agent: runs several tool requests in order, checking each result. Steps that only change the phone
     * (flashlight, volume, reading status) run first; the one step allowed to open another app or screen runs
     * last, because Android blocks apps from opening screens once they are in the background. A failure stops
     * the plan and reports exactly what was and wasn't done — nothing is retried behind the user's back.
     */
    private suspend fun FlowCollector<EngineEvent>.runSteps(calls: List<ToolCall>) {
        val (screens, inApp) = calls.partition { executor.opensScreen(it) }
        if (screens.size > 1) {
            reply("I can open only one app or screen per request, because Android doesn't let BUD open a second " +
                "one from the background. Please ask for them one at a time.")
            return
        }
        val ordered = inApp + screens
        emit(EngineEvent.Phase(OrbState.PLANNING, "Planning ${ordered.size} steps"))
        delay(pacingMs)
        val done = mutableListOf<String>()
        ordered.forEachIndexed { i, call ->
            val label = "Step ${i + 1} of ${ordered.size}: ${executor.label(call)}"
            emit(EngineEvent.Phase(OrbState.EXECUTING, label))
            emit(EngineEvent.Progress(label, i.toFloat() / ordered.size))
            val summary = done.joinToString("\n") { "✓ $it" }
            when (val r = executor.run(call)) {
                is ToolResult.Done -> done += r.message
                is ToolResult.Failed -> {
                    val notDone = ordered.drop(i + 1).map { executor.label(it) }
                    val text = buildString {
                        if (done.isNotEmpty()) append(summary).append("\n")
                        append("✗ Step ${i + 1} failed: ${r.message}")
                        if (notDone.isNotEmpty()) append("\nNot done: ${notDone.joinToString()}.")
                    }
                    emit(EngineEvent.Failed(text, retryable = false))
                    return
                }
                // Only the last step can need the user (it is the only one that opens a screen).
                is ToolResult.NeedsConfirmation -> return emit(
                    EngineEvent.AwaitingUser(prefix(summary) + r.prompt, PendingAction.Confirm(r.token, r.title, r.details, r.confirmLabel)),
                )
                is ToolResult.NeedsChoice -> return emit(EngineEvent.AwaitingUser(prefix(summary) + r.prompt, PendingAction.Choose(r.options)))
                is ToolResult.NeedsPermission -> return emit(
                    EngineEvent.AwaitingUser(prefix(summary) + r.reason, PendingAction.Permission(r.permission, r.label, r.call)),
                )
            }
        }
        emit(EngineEvent.Progress("All ${ordered.size} steps", 1f))
        stream(done.joinToString("\n") { "✓ $it" })
        emit(EngineEvent.Completed(if (screens.isNotEmpty()) Outcome.HANDED_OFF else Outcome.VERIFIED))
    }

    private fun prefix(summary: String) = if (summary.isEmpty()) "" else "$summary\n"

    private suspend fun FlowCollector<EngineEvent>.reply(text: String) {
        stream(text)
        emit(EngineEvent.Completed())
    }

    private suspend fun FlowCollector<EngineEvent>.stream(text: String) {
        val words = text.split(" ")  // newlines stay inside words, so multi-line summaries keep their lines
        words.forEachIndexed { i, w ->
            emit(EngineEvent.Chunk(if (i == words.lastIndex) w else "$w "))
            delay(streamDelayMs)
        }
    }

    private fun Flow<EngineEvent>.guarded() = catch { e ->
        if (e is CancellationException) throw e
        emit(EngineEvent.Failed("Unexpected error: ${e.message ?: e.javaClass.simpleName}"))
    }

    companion object {
        const val GREETING = "Hello! I'm BUD. Ask me to open an app, prepare a call or message, set a reminder, " +
            "or say \"help\" to see everything I can do."
        const val UNSUPPORTED = "I can't do that yet. Open conversation needs the BUD language model, which arrives " +
            "in a later phase. Say \"help\" to see what I can do now."
    }
}
