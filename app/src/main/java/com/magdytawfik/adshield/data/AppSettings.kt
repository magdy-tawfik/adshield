package com.magdytawfik.adshield.data

/** Immutable view of every user-facing setting, read once per change instead of per keystroke. */
data class AppSettings(
    val protectionEnabled: Boolean = false,
    val onboardingDone: Boolean = false,
    val themeMode: String = THEME_SYSTEM,
    val allowPlainDns: Boolean = false,
    val customDohUrl: String = "",
    val customDohAddresses: String = "",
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
    val tunnelMode: String = TUNNEL_LOCAL,
    val wireGuardConfig: String = ""
) {
    companion object {
        const val THEME_SYSTEM = "system"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"

        const val SPLIT_ALL_EXCEPT = "all_except"
        const val SPLIT_ONLY = "only"

        /** Local protection (DNS filter) or VPN mode (a WireGuard tunnel the user configured). */
        const val TUNNEL_LOCAL = "local"
        const val TUNNEL_VPN = "vpn"
    }
}
