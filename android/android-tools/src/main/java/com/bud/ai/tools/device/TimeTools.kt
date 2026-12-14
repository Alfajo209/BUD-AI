package com.bud.ai.tools.device

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.bud.ai.tools.Outcome
import com.bud.ai.tools.ParamSpec
import com.bud.ai.tools.ParamType
import com.bud.ai.tools.Resolution
import com.bud.ai.tools.Risk
import com.bud.ai.tools.Tool
import com.bud.ai.tools.ToolArgs
import com.bud.ai.tools.ToolCategory
import com.bud.ai.tools.ToolResult
import com.bud.ai.tools.ToolSpec
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val timeFormat: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private val dateTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM 'at' ")

internal fun formatWhen(t: LocalDateTime): String = t.format(dateTimeFormat) + t.toLocalTime().format(timeFormat)

/** "1 hour 30 minutes", "45 seconds". */
fun formatDuration(totalSeconds: Int): String {
    val h = totalSeconds / 3600
    val m = totalSeconds % 3600 / 60
    val s = totalSeconds % 60
    fun part(n: Int, unit: String) = if (n == 0) null else "$n $unit${if (n == 1) "" else "s"}"
    return listOfNotNull(part(h, "hour"), part(m, "minute"), part(s, "second")).joinToString(" ").ifEmpty { "0 seconds" }
}

/** Hands an alarm to the Clock app, which shows it so you can check it. */
class SetAlarmTool(context: Context) : Tool {
    private val launcher = Launcher(context)

    override val spec = ToolSpec(
        name = "set_alarm",
        title = "Set an alarm",
        category = ToolCategory.REMINDERS,
        description = "Creates an alarm in your Clock app.",
        params = listOf(
            ParamSpec("hour", ParamType.Integer(0, 23), "Hour, 24-hour clock"),
            ParamSpec("minute", ParamType.Integer(0, 59), "Minute"),
            ParamSpec("label", ParamType.Text, "Alarm label", required = false),
        ),
        risk = Risk.SAFE,
        examples = listOf("Set an alarm for 6:30 am", "Wake me up at 7"),
        opensScreen = true,
    )

    private fun time(args: ToolArgs) = LocalTime.of(args.int("hour"), args.int("minute")).format(timeFormat)

    override fun label(args: ToolArgs) = "Setting an alarm for ${time(args)}"

    override suspend fun execute(args: ToolArgs): ToolResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, args.int("hour"))
            .putExtra(AlarmClock.EXTRA_MINUTES, args.int("minute"))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        args.textOrNull("label")?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        launcher.start(intent, "your Clock app")
        return ToolResult.Done("I've handed an alarm for ${time(args)} to your Clock app. Check it there.", Outcome.HANDED_OFF)
    }
}

class SetTimerTool(context: Context) : Tool {
    private val launcher = Launcher(context)

    override val spec = ToolSpec(
        name = "set_timer",
        title = "Start a timer",
        category = ToolCategory.REMINDERS,
        description = "Starts a countdown timer in your Clock app.",
        params = listOf(
            ParamSpec("seconds", ParamType.Integer(1, 86_400), "Length in seconds"),
            ParamSpec("label", ParamType.Text, "Timer label", required = false),
        ),
        risk = Risk.SAFE,
        examples = listOf("Set a timer for 10 minutes", "Timer for 1 hour 30 minutes"),
        opensScreen = true,
    )

    override fun label(args: ToolArgs) = "Starting a ${formatDuration(args.int("seconds"))} timer"

    override suspend fun execute(args: ToolArgs): ToolResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, args.int("seconds"))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        args.textOrNull("label")?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        launcher.start(intent, "your Clock app")
        return ToolResult.Done(
            "I've handed a ${formatDuration(args.int("seconds"))} timer to your Clock app. Check that it's running.",
            Outcome.HANDED_OFF,
        )
    }
}

/**
 * Creates a reminder as a calendar event. The calendar app opens with the event filled in and you tap
 * Save; the calendar then notifies you. (BUD's own reminder notifications are planned for later.)
 */
class CreateReminderTool(context: Context, private val now: () -> LocalDateTime = LocalDateTime::now) : Tool {
    private val launcher = Launcher(context)

    override val spec = ToolSpec(
        name = "create_reminder",
        title = "Create a reminder",
        category = ToolCategory.REMINDERS,
        description = "Adds a reminder to your calendar at the time you say. Your calendar app opens so you can save it.",
        params = listOf(
            ParamSpec("title", ParamType.Text, "What to be reminded about"),
            ParamSpec("at", ParamType.DateTime, "When, as an ISO local date-time"),
        ),
        risk = Risk.SAFE,
        examples = listOf("Remind me to call Mom at 6 pm", "Remind me tomorrow at 9 to pay the bill"),
        opensScreen = true,
    )

    override fun label(args: ToolArgs) = "Creating a reminder"

    override suspend fun resolve(args: ToolArgs): Resolution {
        if (LocalDateTime.parse(args.text("at")).isBefore(now())) {
            return Resolution.Stop(ToolResult.Failed("That time has already passed. When should I remind you?", retryable = false))
        }
        return Resolution.Ready(args.values)
    }

    override suspend fun execute(args: ToolArgs): ToolResult {
        val at = LocalDateTime.parse(args.text("at"))
        val begin = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val title = args.text("title")
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 15 * 60_000L)
        launcher.start(intent, "your calendar")
        return ToolResult.Done(
            "Your calendar is open with \"$title\" on ${formatWhen(at)}. Tap Save to keep the reminder.",
            Outcome.HANDED_OFF,
        )
    }
}
