package com.bud.ai.tools.device

import android.content.Intent
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.bud.ai.tools.Outcome
import com.bud.ai.tools.ParamSpec
import com.bud.ai.tools.ParamType
import com.bud.ai.tools.Risk
import com.bud.ai.tools.Tool
import com.bud.ai.tools.ToolArgs
import com.bud.ai.tools.ToolCategory
import com.bud.ai.tools.ToolResult
import com.bud.ai.tools.ToolSpec

/**
 * Opens Android settings pages. Android does not let ordinary apps switch Wi-Fi, Bluetooth, mobile data or
 * airplane mode themselves, so BUD opens the right page (or quick panel) and the user flips the switch.
 */
class OpenSettingsTool(context: Context) : Tool {

    private val launcher = Launcher(context)

    private class Page(val title: String, val note: String? = null, val intent: () -> Intent)

    private val switchNote = "Android only lets you switch this yourself, so tap the switch there."

    private val pages: Map<String, Page> = linkedMapOf(
        "settings" to Page("Settings") { Intent(Settings.ACTION_SETTINGS) },
        "wifi" to Page("Wi-Fi settings", switchNote) { Intent(Settings.ACTION_WIFI_SETTINGS) },
        "bluetooth" to Page("Bluetooth settings", switchNote) { Intent(Settings.ACTION_BLUETOOTH_SETTINGS) },
        "internet" to Page("the internet panel", switchNote) {
            if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            else Intent(Settings.ACTION_WIRELESS_SETTINGS)
        },
        "volume" to Page("the volume panel") {
            if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_VOLUME) else Intent(Settings.ACTION_SOUND_SETTINGS)
        },
        "airplane" to Page("airplane mode settings", switchNote) { Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS) },
        "display" to Page("display settings") { Intent(Settings.ACTION_DISPLAY_SETTINGS) },
        "sound" to Page("sound settings") { Intent(Settings.ACTION_SOUND_SETTINGS) },
        "battery" to Page("battery settings") { Intent(Intent.ACTION_POWER_USAGE_SUMMARY) },
        "location" to Page("location settings", switchNote) { Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
        "apps" to Page("app settings") { Intent(Settings.ACTION_APPLICATION_SETTINGS) },
        "storage" to Page("storage settings") { Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) },
        "date_time" to Page("date & time settings") { Intent(Settings.ACTION_DATE_SETTINGS) },
        "security" to Page("security settings") { Intent(Settings.ACTION_SECURITY_SETTINGS) },
        "accessibility" to Page("accessibility settings") { Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
        "nfc" to Page("NFC settings", switchNote) { Intent(Settings.ACTION_NFC_SETTINGS) },
    )

    override val spec = ToolSpec(
        name = "open_settings",
        title = "Open a settings page",
        category = ToolCategory.PHONE_SETTINGS,
        description = "Opens Wi-Fi, Bluetooth, internet, volume, display, sound, battery, location, apps, storage, " +
            "airplane mode, date & time, security, accessibility or NFC settings.",
        params = listOf(ParamSpec("page", ParamType.Choice(pages.keys.toList()), "Which settings page")),
        risk = Risk.SAFE,
        examples = listOf("Turn on Wi-Fi", "Open Bluetooth settings", "Display settings"),
        opensScreen = true,
    )

    override fun label(args: ToolArgs) = "Opening ${pages.getValue(args.text("page")).title}"

    override suspend fun execute(args: ToolArgs): ToolResult {
        val page = pages.getValue(args.text("page"))
        launcher.start(page.intent(), page.title)
        val message = "Opening ${page.title}." + (page.note?.let { " $it" } ?: "")
        return ToolResult.Done(message, Outcome.HANDED_OFF)
    }
}
