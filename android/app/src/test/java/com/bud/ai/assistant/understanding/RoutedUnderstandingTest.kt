package com.bud.ai.assistant.understanding

import com.bud.ai.data.server.ServerAnswer
import com.bud.ai.data.server.ServerPlanning
import com.bud.ai.tools.ToolCall
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class RoutedUnderstandingTest {
    private val now = LocalDateTime.of(2026, 12, 14, 10, 0)
    private val rules = RulePlanner { now }

    private fun routed(answer: ServerAnswer?, calls: MutableList<String> = mutableListOf()) = RoutedUnderstanding(
        rules,
        server = { answer?.let { a -> ServerPlanning { text, _, _ -> calls += text; a } } },
        now = { now },
    )

    @Test
    fun `not paired means on-phone rules`() = runBlocking {
        val u = routed(null).understand("turn on the flashlight")
        assertEquals(PlanSource.RULES, u.source)
        assertEquals(Plan.UseTool(ToolCall("flashlight", mapOf("state" to "on"))), u.plan)
    }

    @Test
    fun `server answer is used when valid`() = runBlocking {
        val call = ToolCall("set_volume", mapOf("level" to "20"))
        val u = routed(ServerAnswer.Tool(call)).understand("make it quieter, like 20")
        assertEquals(PlanSource.SERVER, u.source)
        assertEquals(Plan.UseTool(call), u.plan)
    }

    @Test
    fun `unavailable or invalid server falls back to the phone and says so`() = runBlocking {
        for (answer in listOf(ServerAnswer.Unavailable("the server can't be reached"), ServerAnswer.Invalid("unknown tool"))) {
            val u = routed(answer).understand("turn off the flashlight")
            assertEquals(PlanSource.RULES, u.source)
            assertEquals(Plan.UseTool(ToolCall("flashlight", mapOf("state" to "off"))), u.plan)
            assertTrue(u.note!!.contains("phone handled it"))
        }
    }

    @Test
    fun `multi-step, greeting and help stay on the phone`() = runBlocking {
        val calls = mutableListOf<String>()
        val r = routed(ServerAnswer.Reply("hi"), calls)
        assertTrue(r.understand("turn on the flashlight and set volume to 30%").plan is Plan.MultiStep)
        assertEquals(Plan.Greeting, r.understand("hello").plan)
        assertEquals(Plan.Help, r.understand("help").plan)
        assertEquals(emptyList<String>(), calls)
    }
}
