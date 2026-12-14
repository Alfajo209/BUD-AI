package com.bud.ai.assistant.understanding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class TimeParserTest {
    // Monday 14 December 2026, 10:00.
    private val now = LocalDateTime.of(2026, 12, 14, 10, 0)
    private fun at(text: String) = TimeParser.extract(text, now).dateTime
    private fun dt(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m)

    @Test
    fun `clock times with am and pm`() {
        assertEquals(dt(14, 18), at("at 6 pm"))
        assertEquals(dt(14, 18, 30), at("6:30 p.m."))
        assertEquals(dt(15, 7), at("at 7am")) // already past today
        assertEquals(dt(15, 0), at("12 am"))
        assertEquals(dt(14, 12), at("12 pm"))
    }

    @Test
    fun `24-hour and named times`() {
        assertEquals(dt(14, 18, 30), at("at 18:30"))
        assertEquals(dt(14, 12), at("at noon"))
        assertEquals(dt(15, 0), at("midnight"))
    }

    @Test
    fun `bare hours pick the next one coming`() {
        assertEquals(dt(14, 17), at("at 5")) // 5 am has passed, so 5 pm
        assertEquals(dt(14, 11), at("at 11"))
        assertEquals(dt(14, 21), at("at 9 in the evening"))
        assertEquals(dt(14, 19), at("7 o'clock"))
    }

    @Test
    fun `days and weekdays`() {
        assertEquals(dt(15, 9), at("tomorrow at 9"))
        assertEquals(dt(15, 17), at("tomorrow at 5")) // named day: 1–6 means afternoon
        assertEquals(dt(16, 8, 15), at("day after tomorrow at 8:15 am"))
        assertEquals(dt(18, 12), at("on friday at noon"))
        assertEquals(dt(21, 9), at("on monday")) // today is Monday 10:00, 9:00 has passed → next week
        assertEquals(dt(14, 20), at("tonight"))
        assertEquals(dt(14, 22), at("tonight at 10"))
        assertEquals(dt(15, 9), at("tomorrow morning"))
    }

    @Test
    fun `relative times`() {
        assertEquals(dt(14, 10, 10), at("in 10 minutes"))
        assertEquals(dt(14, 11, 30), at("in 1 hour and 30 minutes"))
        assertEquals(dt(14, 10, 30), at("in half an hour"))
        assertEquals(dt(14, 12), at("in two hours"))
    }

    @Test
    fun `no time`() {
        assertNull(at("call mom"))
        assertNull(at("buy 2 apples"))
    }

    @Test
    fun `rest keeps the subject`() {
        assertEquals("call Mom", TimeParser.extract("to call Mom at 6 pm", now).rest)
        assertEquals("pay the bill", TimeParser.extract("tomorrow at 9 to pay the bill", now).rest)
        assertEquals("take medicine", TimeParser.extract("to take medicine in 2 hours", now).rest)
    }

    @Test
    fun durations() {
        assertEquals(600, TimeParser.parseDuration("set a timer for 10 minutes"))
        assertEquals(5400, TimeParser.parseDuration("1 hour 30 minutes"))
        assertEquals(90, TimeParser.parseDuration("90 seconds"))
        assertEquals(1800, TimeParser.parseDuration("half an hour"))
        assertEquals(300, TimeParser.parseDuration("five mins"))
        assertNull(TimeParser.parseDuration("set a timer"))
    }
}
