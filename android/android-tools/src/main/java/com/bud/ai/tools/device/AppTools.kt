package com.bud.ai.tools.device

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import com.bud.ai.tools.AppEntry
import com.bud.ai.tools.AppMatch
import com.bud.ai.tools.AppMatcher
import com.bud.ai.tools.ChoiceOption
import com.bud.ai.tools.Outcome
import com.bud.ai.tools.ParamSpec
import com.bud.ai.tools.ParamType
import com.bud.ai.tools.Resolution
import com.bud.ai.tools.Risk
import com.bud.ai.tools.Tool
import com.bud.ai.tools.ToolArgs
import com.bud.ai.tools.ToolCall
import com.bud.ai.tools.ToolCategory
import com.bud.ai.tools.ToolResult
import com.bud.ai.tools.ToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opens any app that appears in the app drawer. */
class OpenAppTool(context: Context) : Tool {

    private val launcher = Launcher(context)
    private val pm = launcher.app.packageManager

    override val spec = ToolSpec(
        name = NAME,
        title = "Open an app",
        category = ToolCategory.APPLICATIONS,
        description = "Opens an installed app by its name.",
        params = listOf(
            ParamSpec("name", ParamType.Text, "App name as shown in the app drawer"),
            ParamSpec("package", ParamType.Text, "Exact package name, when already known", required = false),
        ),
        risk = Risk.SAFE,
        examples = listOf("Open WhatsApp", "Launch YouTube", "Open Calculator"),
        opensScreen = true,
    )

    override fun label(args: ToolArgs) = "Opening ${args.text("name")}"

    private suspend fun installedApps(): List<AppEntry> = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0).map {
            AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.activityInfo.name)
        }
    }

    override suspend fun resolve(args: ToolArgs): Resolution {
        val apps = installedApps()
        val name = args.text("name")
        val pkg = args.textOrNull("package")
        val match = if (pkg != null) {
            apps.firstOrNull { it.packageName == pkg }?.let { AppMatch.One(it) } ?: AppMatch.None
        } else {
            AppMatcher.match(name, apps)
        }
        return when (match) {
            is AppMatch.One -> Resolution.Ready(
                mapOf("name" to match.app.label, "package" to match.app.packageName, ACTIVITY to match.app.activityName),
            )
            is AppMatch.Several -> Resolution.Stop(
                ToolResult.NeedsChoice(
                    "I found more than one app for \"$name\". Which one?",
                    match.apps.map { ChoiceOption(it.label, it.packageName, ToolCall(NAME, mapOf("name" to it.label, "package" to it.packageName))) },
                ),
            )
            AppMatch.None -> Resolution.Stop(
                ToolResult.Failed("I couldn't find an app called \"$name\" on this phone.", retryable = false),
            )
        }
    }

    override suspend fun execute(args: ToolArgs): ToolResult {
        val label = args.text("name")
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(args.text("package"), args.text(ACTIVITY))
            .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        launcher.start(intent, label)
        return ToolResult.Done("Opening $label.", Outcome.HANDED_OFF)
    }

    companion object {
        const val NAME = "open_app"
        private const val ACTIVITY = "_activity"
    }
}

class OpenCameraTool(context: Context) : Tool {
    private val launcher = Launcher(context)

    override val spec = ToolSpec(
        name = "open_camera",
        title = "Open the camera",
        category = ToolCategory.APPLICATIONS,
        description = "Opens the camera app ready for a photo or a video. BUD never takes pictures itself.",
        params = listOf(ParamSpec("mode", ParamType.Choice(listOf("photo", "video")), "Photo or video", required = false)),
        risk = Risk.SAFE,
        examples = listOf("Open the camera", "Record a video"),
        opensScreen = true,
    )

    override fun label(args: ToolArgs) = "Opening the camera"

    override suspend fun execute(args: ToolArgs): ToolResult {
        val video = args.textOrNull("mode") == "video"
        val action = if (video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        launcher.start(Intent(action), "the camera")
        return ToolResult.Done(if (video) "Opening the camera for video." else "Opening the camera.", Outcome.HANDED_OFF)
    }
}
