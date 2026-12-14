package com.bud.ai.assistant.understanding

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

/**
 * Understands the time phrases people say to an assistant: "at 6 pm", "6:30 p.m.", "18:30",
 * "tomorrow at 9", "in 10 minutes", "tonight", "on Friday at noon". No network, no model.
 */
object TimeParser {

    data class Extraction(
        /** The moment meant, or null when the text names no time. */
        val dateTime: LocalDateTime?,
        /** The text with the time phrases removed, e.g. the reminder's subject. */
        val rest: String,
    )

    private val words = mapOf(
        "a" to 1.0, "an" to 1.0, "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0, "eleven" to 11.0,
        "twelve" to 12.0, "fifteen" to 15.0, "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0,
        "forty five" to 45.0, "forty-five" to 45.0, "sixty" to 60.0, "half" to 0.5, "half a" to 0.5, "half an" to 0.5,
    )

    private const val NUM = """(?:\d+|half an?|half|forty[- ]five|an?|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty|thirty|forty|sixty)"""
    private const val UNIT = """(?:hours?|hrs?|minutes?|mins?|seconds?|secs?)"""

    private val component = Regex("""\b($NUM)\s*($UNIT)\b""")
    private val relative = Regex("""\b(?:in|after)\s+((?:$NUM\s*$UNIT\b(?:\s*(?:and\s+)?)?)+)""")
    private val day = Regex("""\b(?:on\s+)?(day after tomorrow|tomorrow|today|tonight)\b""")
    private val weekday = Regex("""\b(?:on\s+|next\s+|this\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b""")
    private val meridiem = Regex("""(?:\bat\s+)?\b(\d{1,2})(?:[:.](\d{2}))?\s*([ap])\.?\s?m\b\.?""")
    private val clock24 = Regex("""(?:\bat\s+)?\b([01]?\d|2[0-3])[:.]([0-5]\d)\b""")
    private val namedTime = Regex("""(?:\bat\s+)?\b(noon|midday|midnight)\b""")
    private val oClock = Regex("""(?:\bat\s+)?\b(\d{1,2})\s*o'?\s?clock\b""")
    private val bareAt = Regex("""\bat\s+(\d{1,2})\b""")
    private val partOfDay = Regex("""\b(?:in the\s+|this\s+)?(morning|afternoon|evening|night)\b""")

    /** Sum of every duration in the text ("1 hour 30 minutes" → 5400), or null if none. */
    fun parseDuration(text: String): Int? {
        var total = 0.0
        var found = false
        for (m in component.findAll(text.lowercase(Locale.ROOT))) {
            val n = m.groupValues[1].let { it.toDoubleOrNull() ?: words[it] } ?: continue
            val unit = m.groupValues[2]
            total += n * when {
                unit.startsWith("h") -> 3600
                unit.startsWith("m") -> 60
                else -> 1
            }
            found = true
        }
        return if (found && total >= 1) total.toInt() else null
    }

    fun extract(text: String, now: LocalDateTime): Extraction {
        val lower = text.lowercase(Locale.ROOT)
        val source = if (lower.length == text.length) text else lower
        val buf = StringBuilder(lower)
        val removed = mutableListOf<IntRange>()

        fun take(regex: Regex): MatchResult? {
            // Match on a snapshot: MatchResult reads groups lazily from its input, which is blanked below.
            val m = regex.find(buf.toString()) ?: return null
            for (i in m.range) buf.setCharAt(i, ' ')
            removed += m.range
            return m
        }

        fun rest(): String = cleanRest(source, removed)

        take(relative)?.let { m ->
            val seconds = parseDuration(m.groupValues[1])
            if (seconds != null) return Extraction(now.plusSeconds(seconds.toLong()).withNano(0), rest())
        }

        val dayWord = take(day)?.groupValues?.get(1)
        val weekdayWord = if (dayWord == null) take(weekday)?.groupValues?.get(1) else null

        var hour: Int? = null
        var minute = 0
        var ambiguous = false // an hour 1–12 with no am/pm
        take(meridiem)?.let { m ->
            val h = m.groupValues[1].toInt()
            if (h in 1..12) {
                minute = m.groupValues[2].toIntOrNull() ?: 0
                hour = if (m.groupValues[3] == "a") h % 12 else h % 12 + 12
            }
        } ?: take(clock24)?.let { m ->
            val h = m.groupValues[1].toInt()
            hour = h
            minute = m.groupValues[2].toInt()
            ambiguous = h in 1..12
        } ?: take(namedTime)?.let { m ->
            hour = if (m.groupValues[1] == "midnight") 0 else 12
        } ?: (take(oClock) ?: take(bareAt))?.let { m ->
            val h = m.groupValues[1].toInt()
            if (h in 0..23) {
                hour = h
                ambiguous = h in 1..12
            }
        }
        if (minute !in 0..59) minute = 0

        val part = take(partOfDay)?.groupValues?.get(1) ?: if (dayWord == "tonight") "night" else null

        if (hour == null && dayWord == null && weekdayWord == null && part == null) {
            return Extraction(null, text.trim())
        }

        // Apply morning/afternoon/evening to an ambiguous hour.
        if (hour != null && ambiguous && part != null) {
            val h = hour!!
            hour = when (part) {
                "morning" -> h % 12
                else -> if (h < 12) h + 12 else h
            }
            ambiguous = false
        }
        if (hour == null) {
            hour = when (part) {
                "morning" -> 9
                "afternoon" -> 14
                "evening" -> 18
                "night" -> 20
                else -> 9
            }
        }

        val today = now.toLocalDate()
        val explicitDate: LocalDate? = when (dayWord) {
            "today", "tonight" -> today
            "tomorrow" -> today.plusDays(1)
            "day after tomorrow" -> today.plusDays(2)
            else -> weekdayWord?.let { nextWeekday(today, DayOfWeek.valueOf(it.uppercase(Locale.ROOT))) }
        }

        val h = hour!!
        val result: LocalDateTime = if (explicitDate != null) {
            // A named day: guess am/pm the way people usually mean it (1–6 → afternoon, 7–11 → morning).
            val h24 = if (ambiguous) (if (h in 1..6) h + 12 else h) else h
            var t = LocalDateTime.of(explicitDate, LocalTime.of(h24, minute))
            if (weekdayWord != null && explicitDate == today && !t.isAfter(now)) t = t.plusDays(7)
            t
        } else if (ambiguous) {
            // No day: the next time this hour comes round, am or pm.
            listOf(h % 12, h % 12 + 12)
                .map { LocalDateTime.of(today, LocalTime.of(it, minute)) }
                .firstOrNull { it.isAfter(now) }
                ?: LocalDateTime.of(today.plusDays(1), LocalTime.of(h % 12, minute))
        } else {
            val t = LocalDateTime.of(today, LocalTime.of(h, minute))
            if (t.isAfter(now)) t else t.plusDays(1)
        }
        return Extraction(result, rest())
    }

    private fun nextWeekday(today: LocalDate, target: DayOfWeek): LocalDate {
        val ahead = (target.value - today.dayOfWeek.value + 7) % 7
        return today.plusDays(ahead.toLong())
    }

    private val leading = Regex("""^(?:(?:to|that|about|for|at|on|by|me to)\s+)+""", RegexOption.IGNORE_CASE)
    private val trailing = Regex("""(?:\s+(?:at|on|by|in|for|from))+$""", RegexOption.IGNORE_CASE)

    private fun cleanRest(source: String, removed: List<IntRange>): String {
        val sb = StringBuilder(source)
        for (r in removed) for (i in r) sb.setCharAt(i, ' ')
        return sb.toString()
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim(',', '.', ' ')
            .replace(leading, "")
            .replace(trailing, "")
            .trim()
    }
}
