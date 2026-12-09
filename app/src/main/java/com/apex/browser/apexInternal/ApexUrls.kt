package com.apex.browser.apexInternal

enum class ApexPage { HOME, TOOLS, GAMES, DOCS, CHANGELOG, NONE }

/** Maps an internal apex:// URL to its native page (pure, unit-tested). */
fun apexPageFor(url: String?): ApexPage {
    val normalized = url?.trim()?.lowercase()?.trimEnd('/') ?: return ApexPage.NONE
    return when {
        normalized == "apex://home" || normalized == "apex://newtab" -> ApexPage.HOME
        normalized == "apex://tools" || normalized.startsWith("apex://tools/") -> ApexPage.TOOLS
        normalized == "apex://games" || normalized.startsWith("apex://games/") -> ApexPage.GAMES
        normalized == "apex://docs" || normalized.startsWith("apex://docs/") -> ApexPage.DOCS
        normalized == "apex://changelog" || normalized.startsWith("apex://changelog/") -> ApexPage.CHANGELOG
        else -> ApexPage.NONE
    }
}

/**
 * Canonical apex:// URL for user input, or null when input is not a known
 * apex:// destination (home/newtab/tools/games). Unknown apex:// hosts
 * (e.g. apex://unknown) return null rather than falling back to home, so
 * callers can treat them like any other non-internal input.
 */
fun canonicalApexUrl(input: String): String? {
    val trimmed = input.trim().lowercase().trimEnd('/')
    if (!trimmed.startsWith("apex://")) return null
    return when (apexPageFor(trimmed)) {
        ApexPage.TOOLS -> "apex://tools"
        ApexPage.GAMES -> "apex://games"
        ApexPage.DOCS -> "apex://docs"
        ApexPage.CHANGELOG -> "apex://changelog"
        ApexPage.HOME -> "apex://home"
        ApexPage.NONE -> null
    }
}

