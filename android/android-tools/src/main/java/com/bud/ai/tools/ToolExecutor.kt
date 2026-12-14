package com.bud.ai.tools

import kotlinx.coroutines.CancellationException
import java.util.UUID

/**
 * BUD Security + Executor. Every tool request goes through here:
 *
 * 1. validate the request against the registry (unknown tools / bad arguments are refused);
 * 2. resolve it without side effects (contacts, apps, times);
 * 3. SAFE tools run now; CONFIRM tools are held and only run through [confirm] with the token
 *    returned to the user interface. A token works once and expires, so a request can never run twice
 *    or run late.
 */
class ToolExecutor(
    val registry: ToolRegistry,
    private val clock: () -> Long = System::currentTimeMillis,
    private val confirmationTtlMs: Long = 2 * 60_000L,
) {

    private class Pending(val tool: Tool, val args: ToolArgs, val createdAt: Long)

    private val pending = HashMap<String, Pending>()

    suspend fun run(call: ToolCall): ToolResult {
        val (tool, args) = when (val v = registry.validate(call)) {
            is Validation.Invalid -> return ToolResult.Failed("I can't run that request: ${v.reason}.", retryable = false)
            is Validation.Valid -> v.tool to v.args
        }
        if (!tool.isAvailable()) return ToolResult.Failed(tool.unavailableReason, retryable = false)

        val ready = when (val r = guarded { tool.resolve(args) }) {
            is Guarded.Error -> return r.result
            is Guarded.Ok -> when (val res = r.value) {
                is Resolution.Stop -> return res.result
                is Resolution.Ready -> ToolArgs(res.args)
            }
        }

        if (tool.spec.risk == Risk.CONFIRM) {
            val text = tool.confirmation(ready)
            val token = UUID.randomUUID().toString()
            synchronized(pending) {
                prune()
                pending[token] = Pending(tool, ready, clock())
            }
            return ToolResult.NeedsConfirmation(token, text.title, text.prompt, text.details, text.confirmLabel)
        }
        return execute(tool, ready)
    }

    /** Runs a held request. Works once per token. */
    suspend fun confirm(token: String): ToolResult {
        val p = synchronized(pending) { pending.remove(token) }
            ?: return ToolResult.Failed("That request was already handled or cancelled. Ask me again if you still need it.", retryable = false)
        if (clock() - p.createdAt > confirmationTtlMs) {
            return ToolResult.Failed("That confirmation expired, so I didn't do it. Ask me again if you still need it.", retryable = false)
        }
        return execute(p.tool, p.args)
    }

    /** Drops a held request. */
    fun decline(token: String) {
        synchronized(pending) { pending.remove(token) }
    }

    fun hasPending(token: String): Boolean = synchronized(pending) { token in pending }

    /** Whether the request would bring another app or screen to the front. */
    fun opensScreen(call: ToolCall): Boolean = registry.tool(call.tool)?.spec?.opensScreen == true

    fun label(call: ToolCall): String = when (val v = registry.validate(call)) {
        is Validation.Valid -> v.tool.label(v.args)
        is Validation.Invalid -> "Checking request"
    }

    private suspend fun execute(tool: Tool, args: ToolArgs): ToolResult =
        when (val r = guarded { tool.execute(args) }) {
            is Guarded.Ok -> r.value
            is Guarded.Error -> r.result
        }

    private fun prune() {
        val now = clock()
        pending.entries.removeAll { now - it.value.createdAt > confirmationTtlMs }
    }

    private sealed interface Guarded<out T> {
        data class Ok<T>(val value: T) : Guarded<T>
        data class Error(val result: ToolResult.Failed) : Guarded<Nothing>
    }

    private suspend fun <T> guarded(block: suspend () -> T): Guarded<T> = try {
        Guarded.Ok(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ToolException) {
        Guarded.Error(ToolResult.Failed(e.message.orEmpty()))
    } catch (e: SecurityException) {
        Guarded.Error(ToolResult.Failed("Android blocked that action."))
    } catch (e: Exception) {
        Guarded.Error(ToolResult.Failed("Something went wrong: ${e.message ?: e.javaClass.simpleName}"))
    }
}
