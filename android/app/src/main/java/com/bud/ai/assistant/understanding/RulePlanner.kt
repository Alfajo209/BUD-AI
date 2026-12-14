package com.bud.ai.assistant.understanding

import com.bud.ai.tools.ToolCall
import java.time.LocalDateTime
import java.util.Locale

private const val SEP = """(?:saying|that says|which says|to say|and say|that|:)"""

/** What BUD decided to do with one request. */
sealed interface Plan {
    data object Greeting : Plan
    data object Help : Plan

    /** A structured tool request, sent to the executor (validation + permission layer). */
    data class UseTool(val call: ToolCall) : Plan

    /** Several tool requests from one sentence, in the order the user said them. */
    data class MultiStep(val calls: List<ToolCall>) : Plan

    /** Something is missing; ask the user. */
    data class Clarify(val question: String) : Plan

    data class Unsupported(val text: String) : Plan
}

/**
 * BUD's offline understanding until the BUD model arrives (Phase 5). It recognises common phrasings
 * and produces exactly the same [ToolCall]s the model will emit, so everything after this point —
 * validation, confirmation, execution, verification — is already the real pipeline.
 */
class RulePlanner(private val now: () -> LocalDateTime = LocalDateTime::now) {

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    // ---- reminders, alarms, timers
    private val reminder = rx("""^(?:please\s+)?(?:can you\s+)?(?:remind me|(?:set|create|add|make)\s+(?:a\s+|an\s+)?reminder)\b[,:]?\s*(.*)$""")
    private val timer = rx("""\b(timer|countdown)\b""")
    private val alarm = rx("""\b(alarm|wake me)\b""")

    // ---- communication
    private val messagePatterns = listOf(
        // send a WhatsApp (message) to Ravi saying …  /  text to Mom saying …
        rx("""^(?:please\s+)?(?:send\s+)?(?:an?\s+)?(whats\s?app|sms|text)(?:\s+message)?\s+to\s+(.+?)\s*$SEP\s+(.+)$""") to Triple(1, 2, 3),
        // send a message to Mom saying …
        rx("""^(?:please\s+)?(?:send\s+)?(?:an?\s+)?message\s+to\s+(.+?)\s*$SEP\s+(.+)$""") to Triple(0, 1, 2),
        // text Mom saying …  /  WhatsApp Ravi that …
        rx("""^(?:please\s+)?(whats\s?app|text|message|sms)\s+(.+?)\s*$SEP\s+(.+)$""") to Triple(1, 2, 3),
        // tell Ravi (on WhatsApp) that …
        rx("""^(?:please\s+)?tell\s+(.+?)\s+that\s+(.+)$""") to Triple(0, 1, 2),
    )
    private val messageNoText = rx("""^(?:please\s+)?(?:send\s+)?(?:an?\s+)?(?:(whats\s?app|sms|text)(?:\s+message)?|message)\s+(?:to\s+)?(.+)$""")
    private val viaWhatsApp = rx("""\s+(?:on|via|through|using|in)\s+whats\s?app\b""")
    private val call = rx("""^(?:please\s+)?(?:can you\s+)?(?:make a call to|call|dial|phone|ring)\s+(?:to\s+)?(.+?)(?:\s+(?:now|please))?$""")

    // ---- device
    private val flashlight = rx("""\b(flash ?light|torch)\b""")
    private val off = rx("""\b(off|disable|stop)\b""")
    private val on = rx("""\b(on|enable|start)\b""")
    private val volume = rx("""\b(volume|mute|unmute|louder|quieter)\b""")
    private val camera = rx("""\b(camera|selfie|take an? (?:photo|picture|pic)|record (?:an? )?video)\b""")
    private val battery = rx("""\b(battery|charge|charging)\b""")
    private val storage = rx("""\b(storage|disk space|free space|space left)\b""")
    private val time = rx("""\b(time|clock)\b""")
    private val date = rx("""\b(date|what day|day is it)\b""")
    private val open = rx("""^(?:please\s+)?(?:can you\s+)?(?:open|launch|start|run|go to|show me|show)\s+(?:the\s+|my\s+)?(.+?)(?:\s+app(?:lication)?)?$""")
    private val help = rx("""\b(help|what can you do|commands|capabilities)\b""")
    private val greeting = rx("""^(hi|hello|hey|good (morning|afternoon|evening))\b""")

    /** Settings pages by keyword; checked in order. */
    private val settingsPages = listOf(
        rx("""\bwi-?\s?fi\b|\bwireless\b""") to "wifi",
        rx("""\bbluetooth\b""") to "bluetooth",
        rx("""\b(airplane|aeroplane|flight) mode\b""") to "airplane",
        rx("""\bmobile data\b|\binternet\b|\bcellular\b|\bdata\b""") to "internet",
        rx("""\b(location|gps)\b""") to "location",
        rx("""\bnfc\b""") to "nfc",
        rx("""\b(display|brightness|screen timeout|dark mode)\b""") to "display",
        rx("""\b(sound|ringtone|vibration) settings\b|\bsound\b""") to "sound",
        rx("""\b(battery saver|power saving|battery settings|battery usage)\b""") to "battery",
        rx("""\b(app|apps|application) settings\b|\bmanage apps\b""") to "apps",
        rx("""\bstorage settings\b""") to "storage",
        rx("""\b(date (and|&) time|time|date) settings\b""") to "date_time",
        rx("""\b(security|lock screen|screen lock|fingerprint)\b""") to "security",
        rx("""\baccessibility\b""") to "accessibility",
        rx("""^(?:open\s+|go to\s+|show\s+)?(?:the\s+)?(?:phone\s+|android\s+)?settings$""") to "settings",
    )

    private val connector = rx("""\s*,?\s*\b(?:and then|then|and also|after that|and)\b\s*""")

    /**
     * Splits "turn on the flashlight and set a timer for 5 minutes" into steps — but only when every part is
     * a complete request on its own. Otherwise the sentence is one request ("text Mom saying buy milk and eggs").
     */
    fun plan(input: String): Plan {
        val parts = input.trim().split(connector).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size in 2..MAX_STEPS) {
            val plans = parts.map { planOne(it) }
            if (plans.all { it is Plan.UseTool }) return Plan.MultiStep(plans.map { (it as Plan.UseTool).call })
        }
        return planOne(input)
    }

    private fun planOne(input: String): Plan {
        val raw = input.trim()
        val s = raw.trimEnd('.', '!', '?', ' ')
        if (s.isEmpty()) return Plan.Unsupported(raw)
        val lower = s.lowercase(Locale.ROOT)

        reminder.find(s)?.let { return planReminder(it.groupValues[1]) }
        // Messages next: their text may contain any other keyword ("…saying turn the volume down").
        planMessage(raw)?.let { return it }
        if (volume.containsMatchIn(lower)) return planVolume(lower)
        if (timer.containsMatchIn(lower)) {
            val seconds = TimeParser.parseDuration(lower)?.coerceAtMost(86_400)
                ?: return Plan.Clarify("How long should the timer be? For example: set a timer for 10 minutes.")
            return tool("set_timer", "seconds" to seconds.toString())
        }
        if (alarm.containsMatchIn(lower)) {
            val t = TimeParser.extract(s, now()).dateTime
                ?: return Plan.Clarify("What time should the alarm be? For example: set an alarm for 6:30 am.")
            return tool("set_alarm", "hour" to t.hour.toString(), "minute" to t.minute.toString())
        }
        call.find(s)?.let { m ->
            val who = m.groupValues[1].trim()
            if (viaWhatsApp.containsMatchIn(" $who")) {
                return Plan.Clarify("I can't place WhatsApp calls. I can prepare a normal phone call: say \"call ${viaWhatsApp.replace(" $who", "").trim()}\".")
            }
            return tool("prepare_call", "recipient" to who)
        }
        if (flashlight.containsMatchIn(lower)) {
            val state = when {
                off.containsMatchIn(lower) -> "off"
                on.containsMatchIn(lower) -> "on"
                else -> "toggle"
            }
            return tool("flashlight", "state" to state)
        }
        settingsPages.firstOrNull { it.first.containsMatchIn(lower) }?.let { return tool("open_settings", "page" to it.second) }
        if (battery.containsMatchIn(lower)) return tool("device_info", "topic" to "battery")
        if (storage.containsMatchIn(lower)) return tool("device_info", "topic" to "storage")
        if (camera.containsMatchIn(lower)) {
            return if (lower.contains("video")) tool("open_camera", "mode" to "video") else tool("open_camera")
        }
        open.find(s)?.let { m ->
            val name = m.groupValues[1].trim()
            if (name.isNotEmpty()) return tool("open_app", "name" to name)
        }
        if (help.containsMatchIn(lower)) return Plan.Help
        if (time.containsMatchIn(lower)) return tool("device_info", "topic" to "time")
        if (date.containsMatchIn(lower)) return tool("device_info", "topic" to "date")
        if (greeting.containsMatchIn(lower)) return Plan.Greeting
        return Plan.Unsupported(raw)
    }

    companion object {
        const val MAX_STEPS = 4
    }

    private fun tool(name: String, vararg args: Pair<String, String>) = Plan.UseTool(ToolCall(name, mapOf(*args)))

    private fun planReminder(body: String): Plan {
        val ex = TimeParser.extract(body, now())
        val title = ex.rest.ifBlank { "Reminder" }.replaceFirstChar { it.uppercase() }
        val at = ex.dateTime
            ?: return Plan.Clarify(
                if (ex.rest.isBlank()) "What should I remind you about, and when? For example: remind me to call Mom at 6 pm."
                else "When should I remind you to ${ex.rest}? For example: at 6 pm, or tomorrow at 9.",
            )
        return tool("create_reminder", "title" to title, "at" to at.withSecond(0).withNano(0).toString())
    }

    private fun planVolume(lower: String): Plan {
        val stream = when {
            Regex("""\b(ring|ringer|ringtone|ringing)\b""").containsMatchIn(lower) -> "ring"
            Regex("""\balarm\b""").containsMatchIn(lower) -> "alarm"
            else -> null
        }
        val level = Regex("""\b(\d{1,3})\s*(?:%|percent)?""").find(lower)?.groupValues?.get(1)?.toInt()?.coerceIn(0, 100)
            ?: when {
                Regex("""\b(max|maximum|full)\b""").containsMatchIn(lower) -> 100
                Regex("""\bhalf\b""").containsMatchIn(lower) -> 50
                else -> null
            }
        val change = when {
            Regex("""\bunmute\b""").containsMatchIn(lower) -> "unmute"
            Regex("""\bmute\b""").containsMatchIn(lower) -> "mute"
            Regex("""\b(up|increase|raise|louder)\b""").containsMatchIn(lower) -> "up"
            Regex("""\b(down|decrease|lower|reduce|quieter)\b""").containsMatchIn(lower) -> "down"
            else -> null
        }
        if (level == null && change == null) return tool("open_settings", "page" to "volume")
        val args = buildList {
            stream?.let { add("stream" to it) }
            if (level != null) add("level" to level.toString()) else add("change" to change!!)
        }
        return tool("set_volume", *args.toTypedArray())
    }

    private fun planMessage(raw: String): Plan? {
        for ((pattern, groups) in messagePatterns) {
            val m = pattern.find(raw) ?: continue
            val (appGroup, recipientGroup, textGroup) = groups
            val appWord = if (appGroup > 0) m.groupValues[appGroup] else ""
            var recipient = m.groupValues[recipientGroup].trim()
            var text = m.groupValues[textGroup].trim()
            val whatsapp = appWord.lowercase(Locale.ROOT).startsWith("whats") || viaWhatsApp.containsMatchIn(" $recipient")
            recipient = viaWhatsApp.replace(" $recipient", "").trim().removePrefix("to ").trim()
            text = text.removePrefix("that ").trim()
            if (recipient.isEmpty() || text.isEmpty()) continue
            return Plan.UseTool(
                ToolCall(
                    "prepare_message",
                    mapOf("recipient" to recipient, "message" to text, "app" to if (whatsapp) "whatsapp" else "sms"),
                ),
            )
        }
        messageNoText.find(raw.trimEnd('.', '!', '?'))?.let { m ->
            val who = viaWhatsApp.replace(" " + m.groupValues[2].trim(), "").trim()
            return Plan.Clarify("What should the message to $who say? For example: text $who saying I'm on my way.")
        }
        return null
    }
}
