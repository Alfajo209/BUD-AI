package com.bud.ai.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolExecutorTest {

    /** A fake tool that counts executions. */
    private class CountingTool(name: String, risk: Risk) : Tool {
        var runs = 0
        override val spec = ToolSpec(
            name = name,
            title = name,
            category = ToolCategory.DEVICE,
            description = "",
            params = listOf(
                ParamSpec("text", ParamType.Text, ""),
                ParamSpec("n", ParamType.Integer(1, 10), "", required = false),
                ParamSpec("mode", ParamType.Choice(listOf("a", "b")), "", required = false),
                ParamSpec("at", ParamType.DateTime, "", required = false),
            ),
            risk = risk,
            examples = emptyList(),
        )

        override fun confirmation(args: ToolArgs) = ConfirmationText("Confirm", "Do it?", emptyList(), "Go")

        override suspend fun execute(args: ToolArgs): ToolResult {
            runs++
            return ToolResult.Done("ran ${args.text("text")}", Outcome.VERIFIED)
        }
    }

    private val safe = CountingTool("safe", Risk.SAFE)
    private val risky = CountingTool("risky", Risk.CONFIRM)
    private var now = 0L
    private val executor = ToolExecutor(ToolRegistry(listOf(safe, risky)), clock = { now }, confirmationTtlMs = 1000)

    @Test
    fun `safe tool runs immediately`() = runBlocking {
        val r = executor.run(ToolCall("safe", mapOf("text" to "hi")))
        assertEquals(ToolResult.Done("ran hi", Outcome.VERIFIED), r)
        assertEquals(1, safe.runs)
    }

    @Test
    fun `unknown tool is refused`() = runBlocking {
        val r = executor.run(ToolCall("format_phone"))
        assertTrue(r is ToolResult.Failed && "unknown tool" in r.message)
    }

    @Test
    fun `invalid arguments are refused before anything runs`() = runBlocking {
        val cases = listOf(
            mapOf("n" to "3"), // missing required
            mapOf("text" to "x", "extra" to "1"), // unknown argument
            mapOf("text" to "x", "n" to "11"), // out of range
            mapOf("text" to "x", "n" to "two"), // not a number
            mapOf("text" to "x", "mode" to "c"), // not an allowed choice
            mapOf("text" to "x", "at" to "tomorrow"), // not ISO date-time
        )
        for (args in cases) {
            val r = executor.run(ToolCall("safe", args))
            assertTrue("$args should fail", r is ToolResult.Failed)
        }
        assertEquals(0, safe.runs)
    }

    @Test
    fun `arguments are normalised`() {
        val v = executor.registry.validate(ToolCall("safe", mapOf("text" to "  hi ", "mode" to "B", "at" to "2026-12-15T18:30")))
        v as Validation.Valid
        assertEquals(mapOf("text" to "hi", "mode" to "b", "at" to "2026-12-15T18:30"), v.args.values)
    }

    @Test
    fun `risky tool waits for confirmation and runs exactly once`() = runBlocking {
        val r = executor.run(ToolCall("risky", mapOf("text" to "msg")))
        r as ToolResult.NeedsConfirmation
        assertEquals(0, risky.runs)
        assertTrue(executor.hasPending(r.token))

        assertEquals(ToolResult.Done("ran msg", Outcome.VERIFIED), executor.confirm(r.token))
        assertEquals(1, risky.runs)

        // A second tap (or a retried request) must not run it again.
        assertTrue(executor.confirm(r.token) is ToolResult.Failed)
        assertEquals(1, risky.runs)
    }

    @Test
    fun `declined request never runs`() = runBlocking {
        val r = executor.run(ToolCall("risky", mapOf("text" to "msg"))) as ToolResult.NeedsConfirmation
        executor.decline(r.token)
        assertFalse(executor.hasPending(r.token))
        assertTrue(executor.confirm(r.token) is ToolResult.Failed)
        assertEquals(0, risky.runs)
    }

    @Test
    fun `expired confirmation never runs`() = runBlocking {
        val r = executor.run(ToolCall("risky", mapOf("text" to "msg"))) as ToolResult.NeedsConfirmation
        now += 5_000
        assertTrue(executor.confirm(r.token) is ToolResult.Failed)
        assertEquals(0, risky.runs)
    }

    @Test
    fun `made-up tokens are refused`() = runBlocking {
        assertTrue(executor.confirm("not-a-token") is ToolResult.Failed)
    }

    @Test
    fun `tool exceptions become failures`() = runBlocking {
        val broken = object : Tool {
            override val spec = safe.spec.copy(name = "broken")
            override suspend fun execute(args: ToolArgs): ToolResult = throw ToolException("No flashlight")
        }
        val ex = ToolExecutor(ToolRegistry(listOf(broken)))
        assertEquals(ToolResult.Failed("No flashlight"), ex.run(ToolCall("broken", mapOf("text" to "x"))))
    }
}
