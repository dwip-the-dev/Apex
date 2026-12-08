package com.apex.browser.tor

/** Outcome of probing a SOCKS endpoint (see [TorSocksClient]). */
data class TorTestResult(
    val reachable: Boolean,
    /** Tor Project check confirmed this SOCKS endpoint exits through Tor. */
    val torConfirmed: Boolean = false,
    val exitIp: String? = null,
    val message: String = ""
)

/**
 * The Tor routing the running GeckoView process was actually created
 * with. Gecko proxy prefs are startup-only, so this can differ from the
 * saved settings until Apex restarts — [TorController.restartPending]
 * compares the two.
 */
data class TorApplied(
    val enabled: Boolean,
    val socksHost: String,
    val socksPort: Int
)
