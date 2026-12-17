package com.squadchat.app.overlay

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat

/** Small entry point for starting and stopping the floating overlay service. */
object OverlayController {

    /** True when the user allowed "Display over other apps" for SquadChat. */
    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    /**
     * Start the foreground overlay service.
     * @return false when Android does not let the app start a foreground service right now.
     */
    fun start(context: Context): Boolean {
        val intent = Intent(context, OverlayService::class.java).setAction(OverlayService.ACTION_START)
        return try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (e: Exception) {
            // e.g. ForegroundServiceStartNotAllowedException when called from the background.
            false
        }
    }

    fun stop(context: Context) {
        try {
            context.stopService(Intent(context, OverlayService::class.java))
        } catch (_: Exception) {
            // Service is already gone.
        }
    }
}
