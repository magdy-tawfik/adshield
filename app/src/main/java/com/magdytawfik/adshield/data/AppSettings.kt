package com.magdytawfik.adshield.data

/** Immutable view of every user-facing setting, read once per change instead of per keystroke. */
data class AppSettings(
    val protectionEnabled: Boolean = false,
    val onboardingDone: Boolean = false,
    val themeMode: String = THEME_SYSTEM,
    val upstreamMode: String = UPSTREAM_DOH,
    val customUpstream: String = "",
    val splitMode: String = SPLIT_ALL_EXCEPT,
    val splitPackages: Set<String> = emptySet(),
    val enabledLists: Set<String> = emptySet(),
    val autoUpdateHours: Int = 24,
    val wifiOnly: Boolean = false,
    val startOnBoot: Boolean = true,
    val retentionDays: Int = 7,
    val detailedLog: Boolean = true,
    val whitelistDomains: Set<String> = emptySet(),
    val lastUpdateMillis: Long = 0L,
    val blockThirdPartyCookies: Boolean = true,
    val browserDarkMode: Boolean = true
) {
    val isDoh: Boolean get() = upstreamMode == UPSTREAM_DOH

    companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"

        const val UPSTREAM_DOH = "doh"
        const val UPSTREAM_PLAIN = "plain"

        const val SPLIT_ALL_EXCEPT = "all_except"
        const val SPLIT_ONLY = "only"
    }
}
