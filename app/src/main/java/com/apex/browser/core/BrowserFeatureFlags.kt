package com.apex.browser.core

/**
 * Central switches for engine-level features. Keeping these in one place makes
 * the browser easier to tune and mirrors the flag systems used by large
 * browser projects.
 */
object BrowserFeatureFlags {
    const val WEBRENDER = true
    const val GPU_COMPOSITING = true
    const val HARDWARE_VIDEO_DECODING = true
    const val FORCE_HIGH_REFRESH_RATE = true
    const val SPECULATIVE_PRECONNECT = true
    const val GLOBAL_PRIVACY_CONTROL = true
    const val DO_NOT_TRACK = true
    const val HTTPS_FIRST = true
    const val NETWORK_STATE_PARTITIONING = true
}
