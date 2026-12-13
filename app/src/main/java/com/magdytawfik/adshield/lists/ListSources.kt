package com.magdytawfik.adshield.lists

/**
 * Every blocklist the app knows about, in one place so the set is easy to audit and change.
 *
 * The four lists from the spec are here unchanged. Two extras cover in-app ads, which the four
 * alone miss: AdGuard's mobile third-party ad-server section, and a bundled list of mobile ad-SDK
 * endpoints (AdMob, Unity, ironSource, AppLovin, Vungle/Liftoff, Mintegral, Pangle, Chartboost,
 * InMobi, Meta Audience Network, and the rest). All six are free to use and redistribute.
 */
data class ListSource(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val url: String?,
    val format: Format,
    val enabledByDefault: Boolean,
    val bundledAsset: String?,
    val mobileFocused: Boolean = false
) {
    enum class Format { HOSTS, ADBLOCK }

    val updatable: Boolean get() = url != null
}

object ListSources {

    val ADGUARD_DNS = ListSource(
        id = "adguard_dns",
        nameAr = "AdGuard DNS",
        nameEn = "AdGuard DNS filter",
        url = "https://adguardteam.github.io/HostlistsRegistry/assets/filter_1.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "adguard.txt"
    )

    val STEVEN_BLACK = ListSource(
        id = "steven_black",
        nameAr = "StevenBlack",
        nameEn = "StevenBlack hosts",
        url = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
        format = ListSource.Format.HOSTS,
        enabledByDefault = true,
        bundledAsset = "stevenblack.txt"
    )

    val EASYLIST = ListSource(
        id = "easylist",
        nameAr = "EasyList",
        nameEn = "EasyList",
        url = "https://easylist.to/easylist/easylist.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "easylist.txt"
    )

    val EASYPRIVACY = ListSource(
        id = "easyprivacy",
        nameAr = "EasyPrivacy",
        nameEn = "EasyPrivacy",
        url = "https://easylist.to/easylist/easyprivacy.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "easyprivacy.txt"
    )

    val ADGUARD_MOBILE = ListSource(
        id = "adguard_mobile",
        nameAr = "إعلانات التطبيقات (AdGuard)",
        nameEn = "AdGuard mobile ad servers",
        url = "https://raw.githubusercontent.com/AdguardTeam/AdguardFilters/master/MobileFilter/sections/adservers.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "adguard_mobile.txt",
        mobileFocused = true
    )

    val MOBILE_SDK = ListSource(
        id = "mobile_sdk",
        nameAr = "شبكات إعلانات التطبيقات",
        nameEn = "Mobile ad SDKs",
        url = null,
        format = ListSource.Format.HOSTS,
        enabledByDefault = true,
        bundledAsset = "mobile_sdk.txt",
        mobileFocused = true
    )

    val all: List<ListSource> = listOf(
        ADGUARD_DNS, STEVEN_BLACK, EASYLIST, EASYPRIVACY, ADGUARD_MOBILE, MOBILE_SDK
    )

    val defaultEnabledIds: Set<String> = all.filter { it.enabledByDefault }.map { it.id }.toSet()

    fun byId(id: String): ListSource? = all.firstOrNull { it.id == id }
}
