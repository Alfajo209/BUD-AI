package com.bud.ai.tools.device

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.text.format.Formatter
import com.bud.ai.tools.Outcome
import com.bud.ai.tools.ParamSpec
import com.bud.ai.tools.ParamType
import com.bud.ai.tools.Risk
import com.bud.ai.tools.Tool
import com.bud.ai.tools.ToolArgs
import com.bud.ai.tools.ToolCategory
import com.bud.ai.tools.ToolException
import com.bud.ai.tools.ToolResult
import com.bud.ai.tools.ToolSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/** Switches the torch and waits for Android to report the new state. Needs no camera permission. */
class FlashlightTool(context: Context) : Tool {

    private val cameraManager = context.applicationContext.getSystemService(CameraManager::class.java)
    private val torchId: String? = runCatching {
        cameraManager?.cameraIdList?.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    /** Last state Android reported; null until the first callback. */
    private val torchState = MutableStateFlow<Boolean?>(null)

    init {
        val id = torchId
        if (id != null) {
            cameraManager?.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (cameraId == id) torchState.value = enabled
                    }

                    override fun onTorchModeUnavailable(cameraId: String) {
                        if (cameraId == id) torchState.value = false
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        }
    }

    override val spec = ToolSpec(
        name = "flashlight",
        title = "Flashlight",
        category = ToolCategory.PHONE_SETTINGS,
        description = "Turns the flashlight on or off and checks that it changed.",
        params = listOf(ParamSpec("state", ParamType.Choice(listOf("on", "off", "toggle")), "On, off or toggle")),
        risk = Risk.SAFE,
        examples = listOf("Turn on the flashlight", "Torch off"),
    )

    override fun isAvailable() = torchId != null
    override val unavailableReason = "This phone has no flashlight BUD can control."

    override fun label(args: ToolArgs) = when (args.text("state")) {
        "on" -> "Turning the flashlight on"
        "off" -> "Turning the flashlight off"
        else -> "Switching the flashlight"
    }

    override suspend fun execute(args: ToolArgs): ToolResult {
        val id = torchId ?: throw ToolException(unavailableReason)
        val target = when (args.text("state")) {
            "on" -> true
            "off" -> false
            else -> !(torchState.value ?: false)
        }
        try {
            cameraManager!!.setTorchMode(id, target)
        } catch (e: Exception) {
            throw ToolException("The flashlight is unavailable right now. Another app may be using the camera.")
        }
        // Verify: wait for Android's torch callback to report the new state.
        val confirmed = withTimeoutOrNull(VERIFY_TIMEOUT_MS) { torchState.first { it == target } } != null
        if (!confirmed) throw ToolException("Android didn't confirm the flashlight changed. Another app may be using the camera.")
        return ToolResult.Done(if (target) "Flashlight is on." else "Flashlight is off.", Outcome.VERIFIED)
    }

    private companion object {
        const val VERIFY_TIMEOUT_MS = 1500L
    }
}

/** Sets media, ring or alarm volume, then reads the level back. Needs no permission. */
class VolumeTool(context: Context) : Tool {

    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)

    override val spec = ToolSpec(
        name = "set_volume",
        title = "Volume",
        category = ToolCategory.PHONE_SETTINGS,
        description = "Sets media, ringer or alarm volume to a level, or turns it up, down, mutes or unmutes it.",
        params = listOf(
            ParamSpec("stream", ParamType.Choice(listOf("media", "ring", "alarm")), "Which volume (default media)", required = false),
            ParamSpec("level", ParamType.Integer(0, 100), "Volume in percent", required = false),
            ParamSpec("change", ParamType.Choice(listOf("up", "down", "mute", "unmute")), "Relative change", required = false),
        ),
        risk = Risk.SAFE,
        examples = listOf("Set volume to 40%", "Volume up", "Mute the ringer"),
    )

    override fun isAvailable() = audio != null

    private fun streamOf(args: ToolArgs) = when (args.textOrNull("stream")) {
        "ring" -> AudioManager.STREAM_RING to "Ringer"
        "alarm" -> AudioManager.STREAM_ALARM to "Alarm"
        else -> AudioManager.STREAM_MUSIC to "Media"
    }

    override fun label(args: ToolArgs) = "Changing ${streamOf(args).second.lowercase()} volume"

    override suspend fun execute(args: ToolArgs): ToolResult {
        val am = audio ?: throw ToolException(unavailableReason)
        val (stream, name) = streamOf(args)
        val level = args.intOrNull("level")
        val change = args.textOrNull("change")
        if (level == null && change == null) {
            return ToolResult.Failed("Tell me a level from 0 to 100, or say up, down, mute or unmute.", retryable = false)
        }
        val max = am.getStreamMaxVolume(stream)
        val flags = AudioManager.FLAG_SHOW_UI
        try {
            if (level != null) {
                am.setStreamVolume(stream, (level / 100f * max).roundToInt().coerceIn(0, max), flags)
            } else {
                val direction = when (change) {
                    "up" -> AudioManager.ADJUST_RAISE
                    "down" -> AudioManager.ADJUST_LOWER
                    "mute" -> AudioManager.ADJUST_MUTE
                    else -> AudioManager.ADJUST_UNMUTE
                }
                am.adjustStreamVolume(stream, direction, flags)
            }
        } catch (e: SecurityException) {
            throw ToolException("Android won't let apps change the ${name.lowercase()} volume right now (Do Not Disturb may be on).")
        }
        // Verify by reading back what Android actually applied.
        val now = am.getStreamVolume(stream)
        val muted = am.isStreamMute(stream)
        val percent = if (max == 0) 0 else (now * 100f / max).roundToInt()
        val message = if (muted || now == 0) "$name volume is now muted." else "$name volume is now $percent%."
        return ToolResult.Done(message, Outcome.VERIFIED)
    }
}

/** Reads battery, storage, time and date. */
class DeviceInfoTool(context: Context) : Tool {

    private val app = context.applicationContext

    override val spec = ToolSpec(
        name = "device_info",
        title = "Device information",
        category = ToolCategory.DEVICE,
        description = "Tells you the battery level, free storage, the time or the date.",
        params = listOf(ParamSpec("topic", ParamType.Choice(listOf("battery", "storage", "time", "date")), "What to read")),
        risk = Risk.SAFE,
        examples = listOf("Battery status", "How much storage is free?", "What time is it?", "What's the date?"),
    )

    override fun label(args: ToolArgs) = when (args.text("topic")) {
        "battery" -> "Reading battery status"
        "storage" -> "Reading storage"
        "time" -> "Checking the time"
        else -> "Checking the date"
    }

    override suspend fun execute(args: ToolArgs): ToolResult {
        val message = when (args.text("topic")) {
            "battery" -> battery()
            "storage" -> storage()
            "time" -> "It's ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())}."
            else -> "Today is ${DateFormat.getDateInstance(DateFormat.FULL).format(Date())}."
        }
        return ToolResult.Done(message, Outcome.INFORMATION)
    }

    private fun battery(): String {
        val bm = app.getSystemService(BatteryManager::class.java) ?: throw ToolException("Battery information is unavailable on this phone.")
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (level !in 0..100) throw ToolException("Battery information is unavailable on this phone.")
        val charging = Build.VERSION.SDK_INT >= 23 && bm.isCharging
        return "Your battery is at $level%" + if (charging) " and charging." else "."
    }

    private fun storage(): String {
        val stat = StatFs(Environment.getDataDirectory().path)
        val free = Formatter.formatShortFileSize(app, stat.availableBytes)
        val total = Formatter.formatShortFileSize(app, stat.totalBytes)
        return "You have $free free out of $total of internal storage."
    }
}
