package com.apex.browser.tor

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Everything about talking to Orbot — Android's standard Tor daemon app.
 * Orbot owns circuit building and bridge transports (obfs4, Snowflake,
 * meek); Apex detects it, asks it to start Tor or rotate to a new
 * circuit, opens it (for bridge configuration), and falls back to its
 * store page when it is missing.
 */
object OrbotController {

    const val ACTION_START = "org.torproject.android.intent.ACTION_START"
    const val ACTION_STOP = "org.torproject.android.intent.ACTION_STOP"
    const val ACTION_NEWNYM = "org.torproject.android.intent.ACTION_NEWNYM"

    fun isOrbotInstalled(context: Context): Boolean =
        installedPackage(context) != null

    /** The Orbot-family package actually installed (release, else alpha). */
    fun installedPackage(context: Context): String? {
        val pm = context.packageManager
        return listOf(TorConfig.ORBOT_PACKAGE, TorConfig.ORBOT_ALPHA_PACKAGE)
            .firstOrNull { pkg ->
                runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
            }
    }

    fun launchIntent(context: Context): Intent? {
        val pm = context.packageManager
        for (pkg in listOf(TorConfig.ORBOT_PACKAGE, TorConfig.ORBOT_ALPHA_PACKAGE)) {
            pm.getLaunchIntentForPackage(pkg)?.let { return it }
        }
        return null
    }

    /**
     * Sends a documented Orbot control broadcast (start Tor, or NEWNYM to
     * rotate to a fresh circuit/exit). Returns false when Orbot is not
     * installed; explicit-package broadcasts reach stopped apps.
     */
    fun sendControlBroadcast(context: Context, action: String): Boolean {
        // Target the package that is actually installed (alpha-only
        // installs must not get broadcasts addressed to the release app).
        val pkg = installedPackage(context) ?: return false
        val intent = Intent(action).apply {
            setPackage(pkg)
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        }
        return runCatching {
            context.sendBroadcast(intent)
            true
        }.getOrDefault(false)
    }

    fun requestTorStart(context: Context): Boolean =
        sendControlBroadcast(context, ACTION_START)

    /** Asks Orbot for a new circuit (new exit node/IP). */
    fun requestNewCircuit(context: Context): Boolean =
        sendControlBroadcast(context, ACTION_NEWNYM)

    fun openOrbot(context: Context): Boolean {
        val intent = launchIntent(context) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Store page for Orbot (Play first via market://, then web fallback).
     * The market intent is pinned to the Play Store package: an
     * unpinned ACTION_VIEW for the market scheme can be claimed by any
     * installed app, which could show a fake Orbot page when the real
     * store is absent. Devices without the Play Store package fail
     * closed to the https fallback below.
     */
    fun openStorePage(context: Context): Boolean {
        val market = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=${TorConfig.ORBOT_PACKAGE}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .setPackage("com.android.vending")
        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=${TorConfig.ORBOT_PACKAGE}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(market) }
            .recoverCatching { context.startActivity(web) }
            .isSuccess
    }
}
