package com.apex.browser.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.apex.browser.ApexApplication

/** Handles actions posted on Apex's own download notifications. */
class DownloadActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_CANCEL) return
        val entryId = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
        if (entryId < 0L) return
        runCatching { ApexApplication.instance.downloads.cancelById(entryId) }
    }

    companion object {
        const val ACTION_CANCEL = "com.apex.browser.DOWNLOAD_CANCEL"
        const val EXTRA_DOWNLOAD_ID = "com.apex.browser.DOWNLOAD_ID"
    }
}
