package com.magdytawfik.adshield.lists

import android.content.Context
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.filter.CompiledList
import com.magdytawfik.adshield.filter.FilterEngine
import com.magdytawfik.adshield.filter.FilterSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Properties
import java.util.concurrent.TimeUnit

/**
 * Owns the blocklists on disk and the snapshot the [FilterEngine] serves.
 *
 * Lists live as plain text in `filesDir/lists`. On first run the bundled copies from `assets` are
 * unpacked there, so blocking works offline and before any download. Every update downloads to a
 * temp file, validates it, swaps it in with a rename, recompiles the snapshot and hands it to the
 * engine in one atomic step: the VPN keeps answering from the old snapshot until the new one is
 * completely built.
 */
class ListRepository(
    private val context: Context,
    private val engine: FilterEngine,
    private val settings: SettingsRepository,
    private val httpClient: OkHttpClient
) {

    data class ListState(
        val loading: Boolean = true,
        val updating: Boolean = false,
        val loadedLists: Int = 0,
        val blockedDomains: Int = 0,
        val rules: Int = 0,
        val lastUpdateMillis: Long = 0L,
        val lastError: String? = null
    )

    data class UpdateOutcome(
        val updated: List<String>,
        val unchanged: List<String>,
        val failed: List<String>
    )

    private val mutex = Mutex()
    private val _state = MutableStateFlow(ListState())
    val state: StateFlow<ListState> = _state.asStateFlow()

    private val listsDir: File by lazy { File(context.filesDir, "lists").apply { mkdirs() } }

    /** Unpacks bundled lists and builds the first snapshot. Safe to call on every process start. */
    suspend fun initialize() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _state.value = _state.value.copy(loading = true, lastError = null)
            try {
                for (source in ListSources.all) {
                    val target = File(listsDir, fileNameFor(source))
                    if (!target.exists() || target.length() < MIN_LIST_BYTES) {
                        source.bundledAsset?.let { asset -> copyAsset(asset, target) }
                    }
                }
                rebuildSnapshotLocked()
            } catch (error: Exception) {
                _state.value = _state.value.copy(loading = false, lastError = error.message)
            }
        }
    }

    /**
     * Downloads the enabled lists that have never been fetched (the big ones ship enabled but
     * unbundled, so the first run has to pull them once). Callers fire this without awaiting it:
     * blocking the first paint on a 250k-domain download would be worse than a few seconds of
     * narrower coverage.
     */
    suspend fun refreshMissing(): Boolean = withContext(Dispatchers.IO) {
        val enabled = settings.current.enabledLists.ifEmpty { ListSources.defaultEnabledIds }
        val missing = ListSources.all.filter { it.id in enabled && it.updatable && !hasLocalList(it.id) }
        if (missing.isEmpty()) return@withContext false
        refreshAll(force = false)
        true
    }

    /** Downloads every enabled list that has a URL, then rebuilds and swaps the snapshot. */
    suspend fun refreshAll(force: Boolean = false): UpdateOutcome = withContext(Dispatchers.IO) {
        mutex.withLock {
            _state.value = _state.value.copy(updating = true, lastError = null)
            val updated = ArrayList<String>()
            val unchanged = ArrayList<String>()
            val failed = ArrayList<String>()
            val enabled = settings.current.enabledLists.ifEmpty { ListSources.defaultEnabledIds }
            for (source in ListSources.all) {
                if (source.id !in enabled || !source.updatable) continue
                when (download(source, force)) {
                    DownloadResult.UPDATED -> updated.add(source.id)
                    DownloadResult.NOT_MODIFIED -> unchanged.add(source.id)
                    DownloadResult.FAILED -> failed.add(source.id)
                }
            }
            if (updated.isNotEmpty()) {
                rebuildSnapshotLocked()
                settings.setLastUpdate(System.currentTimeMillis())
            }
            _state.value = _state.value.copy(updating = false)
            if (failed.isNotEmpty() && updated.isEmpty()) {
                _state.value = _state.value.copy(lastError = "تعذر تحديث: " + failed.joinToString(", "))
            }
            UpdateOutcome(updated, unchanged, failed)
        }
    }

    /** Rebuilds the snapshot from what is on disk, e.g. after the user toggles a list. */
    suspend fun rebuildSnapshot() = withContext(Dispatchers.IO) {
        mutex.withLock { rebuildSnapshotLocked() }
    }

    /** True when this list already has usable text on disk (bundled or downloaded before). */
    fun hasLocalList(id: String): Boolean {
        val source = ListSources.byId(id) ?: return false
        val file = File(listsDir, fileNameFor(source))
        return file.exists() && file.length() >= MIN_LIST_BYTES
    }

    /**
     * Downloads one list and rebuilds the snapshot. Used the moment the user switches on a big
     * list that was never downloaded, so the toggle does something visible instead of waiting for
     * the next scheduled update.
     */
    suspend fun refreshList(id: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val source = ListSources.byId(id) ?: return@withLock false
            if (!source.updatable) return@withLock false
            _state.value = _state.value.copy(updating = true, lastError = null)
            val result = download(source, force = true)
            _state.value = _state.value.copy(updating = false)
            if (result == DownloadResult.UPDATED) {
                rebuildSnapshotLocked()
                settings.setLastUpdate(System.currentTimeMillis())
                true
            } else {
                if (result == DownloadResult.FAILED) {
                    _state.value = _state.value.copy(lastError = "تعذر تحميل ${source.nameAr}")
                }
                false
            }
        }
    }

    private suspend fun rebuildSnapshotLocked() {
        val startedAt = System.currentTimeMillis()
        val enabled = settings.current.enabledLists.ifEmpty { ListSources.defaultEnabledIds }
        val compiled = ArrayList<CompiledList>(enabled.size)
        for (source in ListSources.all) {
            if (source.id !in enabled) continue
            val file = File(listsDir, fileNameFor(source))
            if (!file.exists()) continue
            val parsed = runCatching {
                file.bufferedReader().use { reader ->
                    ListParser.parse(reader, source, file.lastModified())
                }
            }.getOrNull() ?: continue
            if (parsed.compiled.domainCount < MIN_DOMAINS_PER_LIST && source.mobileFocused.not()) continue
            compiled.add(parsed.compiled)
        }
        val builder = FilterSnapshot.Builder()
        for (list in compiled) builder.addList(list)
        val snapshot = builder.build()
        val elapsed = System.currentTimeMillis() - startedAt
        android.util.Log.i(
            "AdShield",
            "compiled ${compiled.size} lists, ${snapshot.blockedDomainCount} domains, " +
                "${snapshot.ruleCount} rules in ${elapsed}ms"
        )
        engine.swap(snapshot)
        engine.setUserWhitelist(settings.current.whitelistDomains)
        _state.value = ListState(
            loading = false,
            updating = _state.value.updating,
            loadedLists = compiled.size,
            blockedDomains = snapshot.blockedDomainCount,
            rules = snapshot.ruleCount,
            lastUpdateMillis = settings.current.lastUpdateMillis,
            lastError = _state.value.lastError
        )
    }

    private enum class DownloadResult { UPDATED, NOT_MODIFIED, FAILED }

    private fun download(source: ListSource, force: Boolean): DownloadResult {
        val url = source.url ?: return DownloadResult.FAILED
        val meta = readMeta(source)
        val requestBuilder = Request.Builder().url(url).header("User-Agent", USER_AGENT)
        if (!force) {
            meta.getProperty("etag")?.let { requestBuilder.header("If-None-Match", it) }
            meta.getProperty("lastModified")?.let { requestBuilder.header("If-Modified-Since", it) }
        }
        return try {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (response.code == 304) return DownloadResult.NOT_MODIFIED
                if (!response.isSuccessful) return DownloadResult.FAILED
                val body = response.body ?: return DownloadResult.FAILED
                val temp = File(listsDir, fileNameFor(source) + ".tmp")
                body.byteStream().use { input ->
                    temp.outputStream().use { output -> input.copyTo(output, DEFAULT_BUFFER_SIZE) }
                }
                if (temp.length() < MIN_LIST_BYTES) {
                    temp.delete()
                    return DownloadResult.FAILED
                }
                val target = File(listsDir, fileNameFor(source))
                // Validate that the download actually parses before it can replace a working list.
                val parsed = runCatching {
                    temp.bufferedReader().use { reader ->
                        ListParser.parse(reader, source, System.currentTimeMillis())
                    }
                }.getOrNull()
                if (parsed == null || (parsed.compiled.domainCount < MIN_DOMAINS_PER_LIST && !source.mobileFocused)) {
                    temp.delete()
                    return DownloadResult.FAILED
                }
                if (!temp.renameTo(target)) {
                    target.delete()
                    temp.renameTo(target)
                }
                writeMeta(source, response.header("ETag"), response.header("Last-Modified"))
                DownloadResult.UPDATED
            }
        } catch (error: Exception) {
            DownloadResult.FAILED
        }
    }

    private fun metaFile(source: ListSource) = File(listsDir, "${source.id}.meta")

    private fun readMeta(source: ListSource): Properties {
        val properties = Properties()
        val file = metaFile(source)
        if (file.exists()) {
            runCatching { file.inputStream().use { properties.load(it) } }
        }
        return properties
    }

    private fun writeMeta(source: ListSource, etag: String?, lastModified: String?) {
        val properties = Properties()
        etag?.let { properties.setProperty("etag", it) }
        lastModified?.let { properties.setProperty("lastModified", it) }
        runCatching { metaFile(source).outputStream().use { properties.store(it, null) } }
    }

    private fun copyAsset(assetName: String, target: File) {
        runCatching {
            context.assets.open("lists/$assetName").use { input ->
                target.outputStream().use { output -> input.copyTo(output, DEFAULT_BUFFER_SIZE) }
            }
        }
    }

    private fun fileNameFor(source: ListSource): String = "${source.id}.txt"

    /** Rule counts per list, for the Lists screen. */
    suspend fun listStats(): List<ListStat> = withContext(Dispatchers.IO) {
        val snapshot = engine.current()
        ListSources.all.map { source ->
            val compiled = snapshot.lists.firstOrNull { it.id == source.id }
            ListStat(
                source = source,
                domains = compiled?.domainCount ?: 0,
                rules = compiled?.ruleCount ?: 0,
                updatedAtMillis = File(listsDir, fileNameFor(source)).lastModified()
            )
        }
    }

    data class ListStat(
        val source: ListSource,
        val domains: Int,
        val rules: Int,
        val updatedAtMillis: Long
    )

    companion object {
        private const val MIN_LIST_BYTES = 256L
        private const val MIN_DOMAINS_PER_LIST = 50
        private const val USER_AGENT = "AdShield/1.1 (Android)"

        fun scheduleUpdates(context: Context, hours: Int) {
            val workManager = androidx.work.WorkManager.getInstance(context)
            if (hours <= 0) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = androidx.work.Constraints.Builder()
                .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = androidx.work.PeriodicWorkRequestBuilder<ListUpdateWorker>(
                hours.toLong(), TimeUnit.HOURS
            ).setConstraints(constraints).build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                androidx.work.ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        private const val WORK_NAME = "adshield_list_update"
    }

    /** Reads a list straight from a stream, used by tests. */
    fun parseForTest(reader: BufferedReader, source: ListSource) =
        ListParser.parse(reader, source, 0L)

    fun openListFile(source: ListSource): BufferedReader? {
        val file = File(listsDir, fileNameFor(source))
        if (!file.exists()) return null
        return BufferedReader(InputStreamReader(file.inputStream()))
    }
}
