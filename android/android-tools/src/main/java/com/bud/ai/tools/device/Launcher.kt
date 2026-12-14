package com.bud.ai.tools.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.bud.ai.tools.ToolException

/** Starts other apps' screens. Failures become user-readable [ToolException]s. */
internal class Launcher(context: Context) {
    val app: Context = context.applicationContext

    fun start(intent: Intent, what: String) {
        try {
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            throw ToolException("I couldn't find an app on this phone that can open $what.")
        } catch (e: SecurityException) {
            throw ToolException("Android blocked BUD from opening $what.")
        }
    }
}
