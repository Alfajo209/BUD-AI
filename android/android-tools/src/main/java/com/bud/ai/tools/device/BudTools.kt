package com.bud.ai.tools.device

import android.content.Context
import com.bud.ai.tools.ToolExecutor
import com.bud.ai.tools.ToolRegistry

/** Builds the registry of every Android tool BUD has, wrapped in the executor (security layer). */
object BudTools {
    fun create(context: Context): ToolExecutor {
        val contacts = ContactLookup(context)
        val registry = ToolRegistry(
            listOf(
                OpenAppTool(context),
                OpenCameraTool(context),
                PrepareCallTool(context, contacts),
                PrepareMessageTool(context, contacts),
                OpenSettingsTool(context),
                FlashlightTool(context),
                VolumeTool(context),
                SetAlarmTool(context),
                SetTimerTool(context),
                CreateReminderTool(context),
                DeviceInfoTool(context),
            ),
        )
        return ToolExecutor(registry)
    }
}
