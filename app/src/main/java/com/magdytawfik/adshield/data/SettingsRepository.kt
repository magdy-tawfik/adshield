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
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.core.DataStoreFactory
import com.magdytawfik.adshield.data.crypto.EncryptedPreferencesSerializer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Settings live in one encrypted blob: the preferences file is AES-GCM ciphertext under a key that
 * stays inside the Android keystore, so nothing readable lands on disk.
 */
private val encryptedStore: DataStore<Preferences> by lazy {
    DataStoreFactory.create(
        serializer = EncryptedPreferencesSerializer(),
        corruptionHandler = ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() },
        produceFile = { File(appContext!!.filesDir, "adshield-settings.enc") }
    )
}

private var appContext: Context? = null

/**
 * Single source of truth for settings. Exposes a hot [StateFlow] for the UI and a plain
 * [current] snapshot for the VPN thread, which must not block on a coroutine to read a setting.
 */
class SettingsRepository(private val context: Context, scope: CoroutineScope) {

    private val dataStore: DataStore<Preferences>
        get() {
            if (appContext == null) {
                val app = context.applicationContext
                appContext = app
                // v1.0.0 stored settings as plaintext preferences; that file is unreadable here
                // and must not stay readable on disk.
                runCatching {
                    File(app.filesDir, "datastore/adshield_settings.preferences_pb").delete()
                }
            }
            return encryptedStore
        }

    private object Keys {
        val protectionEnabled = booleanPreferencesKey("protection_enabled")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val themeMode = stringPreferencesKey("theme_mode")
        val allowPlainDns = booleanPreferencesKey("allow_plain_dns")
        val customDohUrl = stringPreferencesKey("custom_doh_url")
        val customDohAddresses = stringPreferencesKey("custom_doh_addresses")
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
        val tunnelMode = stringPreferencesKey("tunnel_mode")
        val wireGuardConfig = stringPreferencesKey("wireguard_config")
    }

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            protectionEnabled = prefs[Keys.protectionEnabled] ?: false,
            onboardingDone = prefs[Keys.onboardingDone] ?: false,
            themeMode = prefs[Keys.themeMode] ?: AppSettings.THEME_SYSTEM,
            allowPlainDns = prefs[Keys.allowPlainDns] ?: false,
            customDohUrl = prefs[Keys.customDohUrl] ?: "",
            customDohAddresses = prefs[Keys.customDohAddresses] ?: "",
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

            tunnelMode = prefs[Keys.tunnelMode] ?: AppSettings.TUNNEL_LOCAL,

            wireGuardConfig = prefs[Keys.wireGuardConfig] ?: "",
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

    suspend fun setAllowPlainDns(value: Boolean) = put { it[Keys.allowPlainDns] = value }

    suspend fun setCustomDohUrl(value: String) = put { it[Keys.customDohUrl] = value.trim() }

    suspend fun setCustomDohAddresses(value: String) =
        put { it[Keys.customDohAddresses] = value.trim() }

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

    suspend fun setTunnelMode(mode: String) = put { it[Keys.tunnelMode] = mode }

    /**
     * The WireGuard config text, keys included. It lands in the same AES-GCM encrypted blob as
     * every other setting, so the private key is never in plaintext on disk.
     */
    suspend fun setWireGuardConfig(text: String) = put { it[Keys.wireGuardConfig] = text.trim() }

    private suspend fun put(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        dataStore.edit { prefs ->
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
        allowPlainDns = this[Keys.allowPlainDns] ?: current.allowPlainDns,
        customDohUrl = this[Keys.customDohUrl] ?: current.customDohUrl,
        customDohAddresses = this[Keys.customDohAddresses] ?: current.customDohAddresses,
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
    )
}
