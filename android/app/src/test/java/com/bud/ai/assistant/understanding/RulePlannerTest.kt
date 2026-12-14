package com.bud.ai.assistant.understanding

import com.bud.ai.tools.ToolCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class RulePlannerTest {
    private val planner = RulePlanner(now = { LocalDateTime.of(2026, 12, 14, 10, 0) })

    private fun call(text: String): ToolCall {
        val plan = planner.plan(text)
        assertTrue("\"$text\" → $plan", plan is Plan.UseTool)
        return (plan as Plan.UseTool).call
    }

    private fun tool(name: String, vararg args: Pair<String, String>) = ToolCall(name, mapOf(*args))

    @Test
    fun `open apps`() {
        assertEquals(tool("open_app", "name" to "WhatsApp"), call("Open WhatsApp"))
        assertEquals(tool("open_app", "name" to "YouTube"), call("launch the YouTube app"))
        assertEquals(tool("open_app", "name" to "Google Maps"), call("can you open Google Maps"))
        assertEquals(tool("open_camera"), call("open the camera"))
        assertEquals(tool("open_camera", "mode" to "video"), call("record a video"))
    }

    @Test
    fun `settings pages`() {
        assertEquals(tool("open_settings", "page" to "wifi"), call("turn on wifi"))
        assertEquals(tool("open_settings", "page" to "wifi"), call("Open Wi-Fi settings"))
        assertEquals(tool("open_settings", "page" to "bluetooth"), call("switch off bluetooth"))
        assertEquals(tool("open_settings", "page" to "display"), call("change the brightness"))
        assertEquals(tool("open_settings", "page" to "settings"), call("open settings"))
        assertEquals(tool("open_settings", "page" to "airplane"), call("turn on airplane mode"))
        assertEquals(tool("open_settings", "page" to "battery"), call("open battery saver"))
    }

    @Test
    fun `device operations`() {
        assertEquals(tool("flashlight", "state" to "on"), call("turn on the flashlight"))
        assertEquals(tool("flashlight", "state" to "off"), call("torch off"))
        assertEquals(tool("flashlight", "state" to "toggle"), call("Toggle the flashlight"))
        assertEquals(tool("set_volume", "level" to "40"), call("set volume to 40%"))
        assertEquals(tool("set_volume", "change" to "up"), call("volume up"))
        assertEquals(tool("set_volume", "stream" to "ring", "change" to "mute"), call("mute the ringer volume"))
        assertEquals(tool("set_volume", "stream" to "alarm", "level" to "100"), call("alarm volume to max"))
        assertEquals(tool("open_settings", "page" to "volume"), call("volume"))
        assertEquals(tool("device_info", "topic" to "battery"), call("Battery status"))
        assertEquals(tool("device_info", "topic" to "storage"), call("how much free space do I have"))
        assertEquals(tool("device_info", "topic" to "time"), call("what time is it?"))
        assertEquals(tool("device_info", "topic" to "date"), call("what's the date"))
    }

    @Test
    fun `calls are prepared`() {
        assertEquals(tool("prepare_call", "recipient" to "Mom"), call("Call Mom"))
        assertEquals(tool("prepare_call", "recipient" to "98765 43210"), call("dial 98765 43210"))
        assertTrue(planner.plan("call Ravi on WhatsApp") is Plan.Clarify)
    }

    @Test
    fun `messages are prepared`() {
        assertEquals(
            tool("prepare_message", "recipient" to "Mom", "message" to "I'm on my way", "app" to "sms"),
            call("Text Mom saying I'm on my way"),
        )
        assertEquals(
            tool("prepare_message", "recipient" to "Ravi", "message" to "see you at 6", "app" to "whatsapp"),
            call("Send a WhatsApp message to Ravi saying see you at 6"),
        )
        assertEquals(
            tool("prepare_message", "recipient" to "Priya", "message" to "running late", "app" to "whatsapp"),
            call("WhatsApp Priya that running late"),
        )
        assertEquals(
            tool("prepare_message", "recipient" to "Dad", "message" to "dinner is ready", "app" to "whatsapp"),
            call("tell Dad on WhatsApp that dinner is ready"),
        )
        assertEquals(
            tool("prepare_message", "recipient" to "Anu", "message" to "call me", "app" to "sms"),
            call("send a message to Anu saying that call me"),
        )
        assertTrue(planner.plan("message Mom") is Plan.Clarify)
    }

    @Test
    fun `reminders alarms and timers`() {
        assertEquals(
            tool("create_reminder", "title" to "Call Mom", "at" to "2026-12-14T18:00"),
            call("Remind me to call Mom at 6 pm"),
        )
        assertEquals(
            tool("create_reminder", "title" to "Pay the bill", "at" to "2026-12-15T09:00"),
            call("remind me tomorrow at 9 to pay the bill"),
        )
        assertEquals(
            tool("create_reminder", "title" to "Drink water", "at" to "2026-12-14T11:00"),
            call("Remind me to drink water in 1 hour"),
        )
        assertTrue(planner.plan("remind me to call the bank") is Plan.Clarify)
        assertEquals(tool("set_alarm", "hour" to "6", "minute" to "30"), call("set an alarm for 6:30 am"))
        assertEquals(tool("set_alarm", "hour" to "7", "minute" to "0"), call("wake me up at 7 tomorrow morning"))
        assertTrue(planner.plan("set an alarm") is Plan.Clarify)
        assertEquals(tool("set_timer", "seconds" to "600"), call("Set a timer for 10 minutes"))
        assertTrue(planner.plan("start a timer") is Plan.Clarify)
    }

    @Test
    fun `reminder wins over call words inside it`() {
        assertEquals("create_reminder", call("remind me to call Mom at 5 pm").tool)
    }

    @Test
    fun `multi-step requests are split only when every part is a request`() {
        assertEquals(
            Plan.MultiStep(listOf(tool("flashlight", "state" to "on"), tool("set_timer", "seconds" to "300"))),
            planner.plan("turn on the flashlight and set a timer for 5 minutes"),
        )
        assertEquals(
            Plan.MultiStep(listOf(tool("set_volume", "level" to "50"), tool("open_app", "name" to "YouTube"))),
            planner.plan("set volume to 50% then open YouTube"),
        )
        // "and" inside a message is not a second step.
        assertEquals(
            tool("prepare_message", "recipient" to "Mom", "message" to "buy milk and eggs", "app" to "sms"),
            call("text Mom saying buy milk and eggs"),
        )
        assertEquals(tool("open_app", "name" to "Tom and Jerry"), call("open Tom and Jerry"))
    }

    @Test
    fun `conversation and unknown requests`() {
        assertEquals(Plan.Help, planner.plan("help"))
        assertEquals(Plan.Help, planner.plan("What can you do?"))
        assertEquals(Plan.Greeting, planner.plan("Hello"))
        assertTrue(planner.plan("write me a poem about the sea") is Plan.Unsupported)
        assertTrue(planner.plan("   ") is Plan.Unsupported)
    }
}
