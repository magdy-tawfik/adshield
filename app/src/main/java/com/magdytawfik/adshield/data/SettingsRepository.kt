package com.magdytawfik.adshield.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "adshield_settings")

/**
 * Single source of truth for settings. Exposes a hot [StateFlow] for the UI and a plain
 * [current] snapshot for the VPN thread, which must not block on a coroutine to read a setting.
 */
class SettingsRepository(private val context: Context, scope: CoroutineScope) {

    private object Keys {
        val protectionEnabled = booleanPreferencesKey("protection_enabled")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val themeMode = stringPreferencesKey("theme_mode")
        val upstreamMode = stringPreferencesKey("upstream_mode")
        val customUpstream = stringPreferencesKey("custom_upstream")
        val splitMode = stringPreferencesKey("split_mode")
        val splitPackages = stringSetPreferencesKey("split_packages")
        val enabledLists = stringSetPreferencesKey("enabled_lists")
        val autoUpdateHours = intPreferencesKey("auto_update_hours")
        val wifiOnly = booleanPreferencesKey("wifi_only")
        val startOnBoot = booleanPreferencesKey("start_on_boot")
        val retentionDays = intPreferencesKey("retention_days")
        val detailedLog = booleanPreferencesKey("detailed_log")
        val whitelistDomains = stringSetPreferencesKey("whitelist_domains")
        val lastUpdateMillis = longPreferencesKey("last_update_millis")
        val blockThirdPartyCookies = booleanPreferencesKey("block_third_party_cookies")
        val browserDarkMode = booleanPreferencesKey("browser_dark_mode")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            protectionEnabled = prefs[Keys.protectionEnabled] ?: false,
            onboardingDone = prefs[Keys.onboardingDone] ?: false,
            themeMode = prefs[Keys.themeMode] ?: AppSettings.THEME_SYSTEM,
            upstreamMode = prefs[Keys.upstreamMode] ?: AppSettings.UPSTREAM_DOH,
            customUpstream = prefs[Keys.customUpstream] ?: "",
            splitMode = prefs[Keys.splitMode] ?: AppSettings.SPLIT_ALL_EXCEPT,
            splitPackages = prefs[Keys.splitPackages] ?: emptySet(),
            enabledLists = prefs[Keys.enabledLists] ?: emptySet(),
            autoUpdateHours = prefs[Keys.autoUpdateHours] ?: 24,
            wifiOnly = prefs[Keys.wifiOnly] ?: false,
            startOnBoot = prefs[Keys.startOnBoot] ?: true,
            retentionDays = prefs[Keys.retentionDays] ?: 7,
            detailedLog = prefs[Keys.detailedLog] ?: true,
            whitelistDomains = prefs[Keys.whitelistDomains] ?: emptySet(),
            lastUpdateMillis = prefs[Keys.lastUpdateMillis] ?: 0L,
            blockThirdPartyCookies = prefs[Keys.blockThirdPartyCookies] ?: true,
            browserDarkMode = prefs[Keys.browserDarkMode] ?: true
        )
    }

    val state: StateFlow<AppSettings> = settings.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )

    /** Latest snapshot, safe to read from the VPN thread without suspending. */
    @Volatile
    var current: AppSettings = AppSettings()
        private set

    init {
        scope.launch(Dispatchers.IO) {
            settings.collect { current = it }
        }
    }

    suspend fun setProtectionEnabled(enabled: Boolean) = put { it[Keys.protectionEnabled] = enabled }

    suspend fun setOnboardingDone(done: Boolean) = put { it[Keys.onboardingDone] = done }

    suspend fun setThemeMode(mode: String) = put { it[Keys.themeMode] = mode }

    suspend fun setUpstreamMode(mode: String) = put { it[Keys.upstreamMode] = mode }

    suspend fun setCustomUpstream(value: String) = put { it[Keys.customUpstream] = value }

    suspend fun setSplitMode(mode: String) = put { it[Keys.splitMode] = mode }

    suspend fun setSplitPackages(packages: Set<String>) = put { it[Keys.splitPackages] = packages }

    suspend fun setEnabledLists(ids: Set<String>) = put { it[Keys.enabledLists] = ids }

    suspend fun setAutoUpdateHours(hours: Int) = put { it[Keys.autoUpdateHours] = hours }

    suspend fun setWifiOnly(value: Boolean) = put { it[Keys.wifiOnly] = value }

    suspend fun setStartOnBoot(value: Boolean) = put { it[Keys.startOnBoot] = value }

    suspend fun setRetentionDays(days: Int) = put { it[Keys.retentionDays] = days }

    suspend fun setDetailedLog(value: Boolean) = put { it[Keys.detailedLog] = value }

    suspend fun setWhitelist(domains: Set<String>) = put { it[Keys.whitelistDomains] = domains }

    suspend fun setLastUpdate(millis: Long) = put { it[Keys.lastUpdateMillis] = millis }

    suspend fun setBlockThirdPartyCookies(value: Boolean) = put { it[Keys.blockThirdPartyCookies] = value }

    suspend fun setBrowserDarkMode(value: Boolean) = put { it[Keys.browserDarkMode] = value }

    private suspend fun put(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { prefs ->
            block(prefs)
            // Keep the hot snapshot in step immediately, so the service sees a change before
            // the flow collector runs.
            current = prefs.toSettings()
        }
    }

    private fun Preferences.toSettings(): AppSettings = AppSettings(
        protectionEnabled = this[Keys.protectionEnabled] ?: current.protectionEnabled,
        onboardingDone = this[Keys.onboardingDone] ?: current.onboardingDone,
        themeMode = this[Keys.themeMode] ?: current.themeMode,
        upstreamMode = this[Keys.upstreamMode] ?: current.upstreamMode,
        customUpstream = this[Keys.customUpstream] ?: current.customUpstream,
        splitMode = this[Keys.splitMode] ?: current.splitMode,
        splitPackages = this[Keys.splitPackages] ?: current.splitPackages,
        enabledLists = this[Keys.enabledLists] ?: current.enabledLists,
        autoUpdateHours = this[Keys.autoUpdateHours] ?: current.autoUpdateHours,
        wifiOnly = this[Keys.wifiOnly] ?: current.wifiOnly,
        startOnBoot = this[Keys.startOnBoot] ?: current.startOnBoot,
        retentionDays = this[Keys.retentionDays] ?: current.retentionDays,
        detailedLog = this[Keys.detailedLog] ?: current.detailedLog,
        whitelistDomains = this[Keys.whitelistDomains] ?: current.whitelistDomains,
        lastUpdateMillis = this[Keys.lastUpdateMillis] ?: current.lastUpdateMillis,
        blockThirdPartyCookies = this[Keys.blockThirdPartyCookies] ?: current.blockThirdPartyCookies,
        browserDarkMode = this[Keys.browserDarkMode] ?: current.browserDarkMode
    )
}
