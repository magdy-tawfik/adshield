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
    val mobileFocused: Boolean = false,
    val category: Category = Category.ADS
) {
    enum class Format { HOSTS, ADBLOCK }

    /** Ads, trackers, annoyances, the bigger opt-in lists and adult content are kept apart. */
    enum class Category { ADS, TRACKERS, ANNOYANCES, EXTENDED, ADULT }

    val updatable: Boolean get() = url != null

    /**
     * Whether a whole-domain `@@` rule from this list is allowed to cancel blocks from other lists.
     *
     * Only the ad and tracker families get that power. A list we add to reduce noise (annoyances)
     * or to filter content (adult) must never be able to un-block a domain that an ad or tracker
     * list blocks: its exceptions exist to stop its own cosmetic rules from breaking a site, and
     * we do not run cosmetic rules at all.
     */
    val mayUnblockDomains: Boolean
        get() = category == Category.ADS || category == Category.TRACKERS || category == Category.EXTENDED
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

    /**
     * Trackers. These are the domains analytics, fingerprinting and cross-site tracking run on,
     * so they matter for apps as much as for pages -- the tunnel sinkholes them for every app.
     */
    val EASYPRIVACY = ListSource(
        id = "easyprivacy",
        nameAr = "EasyPrivacy",
        nameEn = "EasyPrivacy",
        url = "https://easylist.to/easylist/easyprivacy.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "easyprivacy.txt",
        category = ListSource.Category.TRACKERS
    )

    val PETER_LOWE = ListSource(
        id = "peter_lowe",
        nameAr = "Peter Lowe's",
        nameEn = "Peter Lowe's blocklist (ads and trackers)",
        url = "https://adguardteam.github.io/HostlistsRegistry/assets/filter_3.txt",
        // Adblock syntax (`||host^`), not a hosts file. It was declared as HOSTS until 1.5.0, so
        // every line was rejected and the list contributed nothing: 3,566 rules parsed to zero
        // domains. The unit test in ListSourcesTest keeps the declaration honest.
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "peterlowe.txt",
        category = ListSource.Category.TRACKERS
    )

    /**
     * Trackers that ship with the phone itself. These are the endpoints the maker's own services
     * call with the device id, so they are the closest a DNS filter gets to cross-app tracking:
     * whatever an app sends through its own servers cannot be separated at this layer.
     */
    val TRACK_XIAOMI = ListSource(
        id = "track_xiaomi",
        nameAr = "تتبع شاومي",
        nameEn = "HaGeZi Xiaomi tracker blocklist (364 domains)",
        url = "https://adguardteam.github.io/HostlistsRegistry/assets/filter_60.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "xiaomi_trackers.txt",
        category = ListSource.Category.TRACKERS
    )

    val TRACK_SAMSUNG = ListSource(
        id = "track_samsung",
        nameAr = "تتبع سامسونج",
        nameEn = "HaGeZi Samsung tracker blocklist (194 domains)",
        url = "https://adguardteam.github.io/HostlistsRegistry/assets/filter_61.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "samsung_trackers.txt",
        category = ListSource.Category.TRACKERS
    )

    val TRACK_OPPO = ListSource(
        id = "track_oppo",
        nameAr = "تتبع أوبو وريلمي",
        nameEn = "HaGeZi OPPO & Realme tracker blocklist (514 domains)",
        url = "https://adguardteam.github.io/HostlistsRegistry/assets/filter_66.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "oppo_trackers.txt",
        category = ListSource.Category.TRACKERS
    )

    val TRACK_HUAWEI = ListSource(
        id = "track_huawei",
        nameAr = "تتبع هواوي",
        nameEn = "HaGeZi Huawei tracker blocklist (147 domains)",
        url = "https://adguardteam.github.io/HostlistsRegistry/assets/filter_73.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "huawei_trackers.txt",
        category = ListSource.Category.TRACKERS
    )

    val SHADOWWHISPERER = ListSource(
        id = "shadowwhisperer",
        nameAr = "تتبع وأدوات تحليل",
        nameEn = "ShadowWhisperer tracking list (analytics, metrics, location)",
        url = "https://adguardteam.github.io/HostlistsRegistry/assets/filter_69.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "shadowwhisperer.txt",
        category = ListSource.Category.TRACKERS
    )

    /**
     * Pop-ups and page annoyances. Only the domains behind pop-ups and redirects can be stopped
     * here -- a window a site opens from its own domain is out of reach at DNS level, and the UI
     * says so. Counts below are the usable domain rules each list actually yields, measured, not
     * the line count: Fanboy's list is 51k lines and 991 domains.
     *
     * Measured overlap (1.5.0): the pop-up and redirect lists together add ~110,000 domains that
     * no other default list carries, and HaGeZi's Pop-Up Ads and BlocklistProject's redirects are
     * complementary rather than copies (12 domains in common out of 71,360). What they do not add
     * is any way to stop a pop-up served from the site's own domain.
     */
    val ANNOY_POPUP = ListSource(
        id = "annoy_popup",
        nameAr = "نوافذ منبثقة وتحويلات",
        nameEn = "AdGuard DNS Popup Hosts filter",
        url = "https://adguardteam.github.io/HostlistsRegistry/assets/filter_59.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "popup_hosts.txt",
        category = ListSource.Category.ANNOYANCES
    )

    val ANNOY_FANBOY = ListSource(
        id = "annoy_fanboy",
        nameAr = "إزعاجات الصفحات",
        nameEn = "Fanboy's Annoyance List",
        url = "https://easylist.to/easylist/fanboy-annoyance.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "fanboy_annoyance.txt",
        category = ListSource.Category.ANNOYANCES
    )

    /**
     * Ads that hijack the browser: pop-up networks and the domains behind redirect chains. The
     * legit shorteners (t.co, bit.ly, goo.gl, youtu.be and the rest) were checked against this
     * list and are not in it, so enabling it does not break ordinary links.
     */
    val ANNOY_HAGEZI_POPUP = ListSource(
        id = "annoy_hagezi_popup",
        nameAr = "إعلانات النوافذ المزعجة",
        nameEn = "HaGeZi's Pop-Up Ads (71,518 domains)",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/popupads.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = null,
        category = ListSource.Category.ANNOYANCES
    )

    // STALENESS WATCH: BlocklistProject's redirect.txt has not changed since 2026-07-06, and the
    // whole repo has been quiet since 2026-07-20. It still contributes 108,685 domains that no
    // other shipped list carries, so it stays, but revisit it if it is still cold in a few months.
    // The only current alternative is HaGeZi's urlshortener list, which blocks bit.ly and t.co and
    // would break real links, so it is not a drop-in replacement.
    val ANNOY_REDIRECTS = ListSource(
        id = "annoy_redirects",
        nameAr = "تحويلات ومختصرات إعلانية",
        nameEn = "BlocklistProject redirects (108,685 domains)",
        url = "https://raw.githubusercontent.com/blocklistproject/Lists/master/redirect.txt",
        format = ListSource.Format.HOSTS,
        enabledByDefault = true,
        bundledAsset = null,
        category = ListSource.Category.ANNOYANCES
    )

    val ANNOY_ADGUARD = ListSource(
        id = "annoy_adguard",
        nameAr = "إزعاجات (AdGuard)",
        nameEn = "AdGuard Annoyances filter",
        url = "https://filters.adtidy.org/extension/ublock/filters/14.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = null,
        category = ListSource.Category.ANNOYANCES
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

    /**
     * The big lists. They are not bundled: together they are tens of megabytes, and a user who
     * never turns them on should not pay for them in APK size or startup time. Enabling one
     * downloads it immediately.
     */
    val HAGEZI_PRO_PLUS = ListSource(
        id = "hagezi_pro_plus",
        nameAr = "HaGeZi Multi PRO++",
        nameEn = "HaGeZi's Multi PRO++ (aggressive)",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/pro.plus.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = null,
        category = ListSource.Category.EXTENDED
    )

    val OISD_BIG = ListSource(
        id = "oisd_big",
        nameAr = "oisd big",
        nameEn = "oisd big (block, don't break)",
        url = "https://big.oisd.nl/domainswild",
        format = ListSource.Format.HOSTS,
        enabledByDefault = true,
        bundledAsset = null,
        category = ListSource.Category.EXTENDED
    )

    /**
     * The security feed: malware, phishing, scam and command-and-control domains. It is the single
     * biggest maintained DNS list in this family (836,320 domains on 2026-12-14, 17 MB of text),
     * and it is what makes this release stronger rather than just tidier. Not bundled for size:
     * the first run downloads it once and the engine swaps it in when it is ready.
     */
    val HAGEZI_TIF = ListSource(
        id = "hagezi_tif",
        nameAr = "تهديدات واحتيال وبرمجيات خبيثة",
        nameEn = "HaGeZi's Threat Intelligence Feeds",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/tif.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = null,
        category = ListSource.Category.EXTENDED
    )

    val ONEHOSTS_XTRA = ListSource(
        id = "onehosts_xtra",
        nameAr = "1Hosts Xtra (عدوانية)",
        nameEn = "1Hosts Xtra (aggressive, 1.1M rules)",
        url = "https://raw.githubusercontent.com/badmojr/1Hosts/master/Xtra/hosts.txt",
        format = ListSource.Format.HOSTS,
        enabledByDefault = false,
        bundledAsset = null,
        category = ListSource.Category.EXTENDED
    )

    /**
     * Adult content, kept as its own switch. HaGeZi's NSFW list is the same maintainer and the same
     * publishing cadence as the ad lists, 106,431 domains, and it is bigger than the porn-only
     * hosts file it replaces.
     */
    val ADULT = ListSource(
        id = "adult",
        nameAr = "حجب المحتوى للبالغين",
        nameEn = "Adult content (HaGeZi NSFW)",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/nsfw.txt",
        format = ListSource.Format.ADBLOCK,
        enabledByDefault = true,
        bundledAsset = "adult.txt",
        category = ListSource.Category.ADULT
    )

    val all: List<ListSource> = listOf(
        ADGUARD_DNS, STEVEN_BLACK, EASYLIST, ADGUARD_MOBILE, MOBILE_SDK,
        EASYPRIVACY, PETER_LOWE, SHADOWWHISPERER,
        TRACK_XIAOMI, TRACK_SAMSUNG, TRACK_OPPO, TRACK_HUAWEI,
        ANNOY_POPUP, ANNOY_FANBOY, ANNOY_ADGUARD, ANNOY_HAGEZI_POPUP, ANNOY_REDIRECTS,
        HAGEZI_PRO_PLUS, OISD_BIG, HAGEZI_TIF, ONEHOSTS_XTRA,
        ADULT
    )

    val defaultEnabledIds: Set<String> = all.filter { it.enabledByDefault }.map { it.id }.toSet()

    fun byId(id: String): ListSource? = all.firstOrNull { it.id == id }
}
