package com.magdytawfik.adshield.ui.screens

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magdytawfik.adshield.data.AppSettings
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.lists.ListRepository
import com.magdytawfik.adshield.vpn.VpnController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val lists: ListRepository,
    private val vpn: VpnController
) : ViewModel() {

    val state: StateFlow<AppSettings> = settings.state

    fun setTheme(mode: String) = viewModelScope.launch { settings.setThemeMode(mode) }

    fun setRetention(days: Int) = viewModelScope.launch { settings.setRetentionDays(days) }

    fun setDetailedLog(value: Boolean) = viewModelScope.launch { settings.setDetailedLog(value) }

    fun setWifiOnly(value: Boolean) = viewModelScope.launch { settings.setWifiOnly(value) }

    fun setStartOnBoot(value: Boolean) = viewModelScope.launch { settings.setStartOnBoot(value) }

    fun setAutoUpdateHours(hours: Int) = viewModelScope.launch {
        settings.setAutoUpdateHours(hours)
        ListRepository.scheduleUpdates(context, hours)
    }

    fun setDoh(enabled: Boolean) = viewModelScope.launch {
        settings.setUpstreamMode(if (enabled) AppSettings.UPSTREAM_DOH else AppSettings.UPSTREAM_PLAIN)
        vpn.restart()
    }

    fun setCustomUpstream(value: String) = viewModelScope.launch {
        settings.setCustomUpstream(value.trim())
        vpn.restart()
    }

    fun setBlockThirdPartyCookies(value: Boolean) =
        viewModelScope.launch { settings.setBlockThirdPartyCookies(value) }

    fun setBrowserDarkMode(value: Boolean) =
        viewModelScope.launch { settings.setBrowserDarkMode(value) }

    /** Serialises settings plus the whitelist so a user can move them between installs. */
    fun exportJson(): String {
        val current = settings.current
        val json = JSONObject()
        json.put("version", 1)
        json.put("themeMode", current.themeMode)
        json.put("upstreamMode", current.upstreamMode)
        json.put("customUpstream", current.customUpstream)
        json.put("splitMode", current.splitMode)
        json.put("autoUpdateHours", current.autoUpdateHours)
        json.put("wifiOnly", current.wifiOnly)
        json.put("startOnBoot", current.startOnBoot)
        json.put("retentionDays", current.retentionDays)
        json.put("detailedLog", current.detailedLog)
        json.put("blockThirdPartyCookies", current.blockThirdPartyCookies)
        json.put("browserDarkMode", current.browserDarkMode)
        json.put("whitelist", JSONArray(current.whitelistDomains.toList()))
        json.put("splitPackages", JSONArray(current.splitPackages.toList()))
        json.put("enabledLists", JSONArray(current.enabledLists.ifEmpty { com.magdytawfik.adshield.lists.ListSources.defaultEnabledIds }.toList()))
        return json.toString(2)
    }

    fun importJson(text: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = runCatching {
                val json = JSONObject(text)
                settings.setThemeMode(json.optString("themeMode", settings.current.themeMode))
                settings.setUpstreamMode(json.optString("upstreamMode", settings.current.upstreamMode))
                settings.setCustomUpstream(json.optString("customUpstream", ""))
                settings.setSplitMode(json.optString("splitMode", settings.current.splitMode))
                settings.setAutoUpdateHours(json.optInt("autoUpdateHours", 24))
                settings.setWifiOnly(json.optBoolean("wifiOnly", false))
                settings.setStartOnBoot(json.optBoolean("startOnBoot", true))
                settings.setRetentionDays(json.optInt("retentionDays", 7))
                settings.setDetailedLog(json.optBoolean("detailedLog", true))
                settings.setBlockThirdPartyCookies(json.optBoolean("blockThirdPartyCookies", true))
                settings.setBrowserDarkMode(json.optBoolean("browserDarkMode", true))
                json.optJSONArray("whitelist")?.let { array ->
                    settings.setWhitelist(array.toStringSet())
                }
                json.optJSONArray("splitPackages")?.let { array ->
                    settings.setSplitPackages(array.toStringSet())
                }
                json.optJSONArray("enabledLists")?.let { array ->
                    settings.setEnabledLists(array.toStringSet())
                }
                lists.rebuildSnapshot()
                true
            }.getOrDefault(false)
            onDone(ok)
        }
    }

    private fun JSONArray.toStringSet(): Set<String> {
        val out = LinkedHashSet<String>()
        for (i in 0 until length()) {
            val value = optString(i, "")
            if (value.isNotBlank()) out.add(value)
        }
        return out
    }
}
