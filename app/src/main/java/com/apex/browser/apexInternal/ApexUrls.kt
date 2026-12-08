package com.apex.browser.apexInternal

enum class ApexPage { HOME, TOOLS, GAMES, NONE }

/** Maps an internal apex:// URL to its native page (pure, unit-tested). */
fun apexPageFor(url: String?): ApexPage {
    val normalized = url?.trim()?.lowercase()?.trimEnd('/') ?: return ApexPage.NONE
    return when {
        normalized == "apex://home" || normalized == "apex://newtab" -> ApexPage.HOME
        normalized == "apex://tools" || normalized.startsWith("apex://tools/") -> ApexPage.TOOLS
        normalized == "apex://games" || normalized.startsWith("apex://games/") -> ApexPage.GAMES
        else -> ApexPage.NONE
    }
}

/** Canonical apex:// URL for user input, or null when input is not apex://. */
fun canonicalApexUrl(input: String): String? {
    val trimmed = input.trim().lowercase().trimEnd('/')
    if (!trimmed.startsWith("apex://")) return null
    return when (apexPageFor(trimmed)) {
        ApexPage.TOOLS -> "apex://tools"
        ApexPage.GAMES -> "apex://games"
        else -> "apex://home"
    }
}

