package com.apex.browser.tor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Second relaunch path for restart-to-apply. Some OEM builds silently
 * drop activity PendingIntents delivered by alarms, but a system-delivered
 * broadcast to a manifest receiver still runs (and may start the activity
 * from onReceive). TorController.restart schedules both an activity
 * PendingIntent alarm and a broadcast alarm to this receiver; whichever
 * the platform honours first relaunches the app.
 */
class RelaunchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        runCatching { context.startActivity(launch) }
    }
}
