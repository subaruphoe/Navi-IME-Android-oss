package org.noadiah.navi.open.core

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 下載型專業領域詞庫包管理器（v2：對應 schema_version = 4）。
 */
class DomainPackManager(
    private val store: KeyValueStore = NaviSettingsStore.defaults,
    private val explicitPacksDirectory: File? = null
) {
    @Serializable
    data class PackEntry(
        val text: String,
        val simp: String,
        val reading: String,
        val score: Int,
        val key: String,
        val initials: String,
        val fuzzy_key: String,
        val syllable_count: Int
    )

    @Serializable
    data class PackPayload(
        val domain: String,
        val version: Int,
        val count: Int,
        val entries: List<PackEntry>
    )

    sealed class PackState {
        data object NotDownloaded : PackState()
        data object Downloading : PackState()
        data class Downloaded(val count: Int, val bytes: Int) : PackState() {
            val entryCount: Int get() = count
            val sizeBytes: Int get() = bytes
        }
    }

    val states: MutableMap<LexiconDomain, PackState> = mutableMapOf()
    var lastError: String? = null
    var onStateChanged: (() -> Unit)? = null

    init {
        if (store.getString(NaviSettingsKey.domainRemoteBaseURL) == LEGACY_GITHUB_BASE_URL) {
            store.setString(NaviSettingsKey.domainRemoteBaseURL, DEFAULT_REMOTE_BASE_URL)
        }
        refreshStates()
    }

    private fun resolvedPacksDirectory(): File {
        val dir = explicitPacksDirectory ?: packsDirectory()
        dir.mkdirs()
        return dir
    }

    fun fileForDomain(domain: LexiconDomain): File =
        File(resolvedPacksDirectory(), "${domain.rawValue}.json")

    var remoteBaseURL: String
        get() {
            val custom = store.getString(NaviSettingsKey.domainRemoteBaseURL)?.trim()
            return if (!custom.isNullOrEmpty()) custom else DEFAULT_REMOTE_BASE_URL
        }
        set(value) {
            store.setString(NaviSettingsKey.domainRemoteBaseURL, value.trim())
        }

    fun refreshStates() {
        for (domain in LexiconDomain.entries) {
            val file = fileForDomain(domain)
            if (file.exists() && file.length() > 0L) {
                val count = store.getInt(domain.countKey, 0)
                states[domain] = PackState.Downloaded(
                    count = if (count > 0) count else domain.estimatedEntryCount,
                    bytes = file.length().toInt()
                )
                store.setBoolean(domain.downloadedKey, true)
            } else if (store.getBoolean(domain.downloadedKey, false)) {
                val count = store.getInt(domain.countKey, 0)
                val bytes = store.getInt(domain.bytesKey, 0)
                states[domain] = PackState.Downloaded(
                    count = if (count > 0) count else domain.estimatedEntryCount,
                    bytes = if (bytes > 0) bytes else domain.estimatedBytes
                )
            } else {
                states[domain] = PackState.NotDownloaded
            }
        }
        onStateChanged?.invoke()
    }

    /** 舊版升級自動遷移：若已下載包版本低於 `CURRENT_PACK_VERSION`，從新版 `navi.sqlite` 重新打包並保留用戶開關狀態。 */
    suspend fun migrateInstalledPacksIfNeeded(databaseFile: File?) {
        val dbFile = databaseFile ?: return
        val dir = resolvedPacksDirectory()
        val outdated = LexiconDomain.entries.filter { domain ->
            if (!isDownloaded(domain, store, dir)) return@filter false
            val storedVersion = store.getInt(domain.versionKey, 0)
            val file = File(dir, "${domain.rawValue}.json")
            storedVersion < CURRENT_PACK_VERSION || !file.exists()
        }
        if (outdated.isEmpty()) return

        val extracted = withContext(Dispatchers.IO) {
            val updated = mutableListOf<Triple<LexiconDomain, Int, Int>>()
            for (domain in outdated) {
                val file = File(dir, "${domain.rawValue}.json")
                val payload = extractPackFromDatabase(domain, dbFile) ?: continue
                try {
                    val encoded = json.encodeToString(payload).encodeToByteArray()
                    writeBytesAtomically(file, encoded)
                    updated.add(Triple(domain, payload.count, encoded.size))
                } catch (_: Throwable) {}
            }
            updated
        }

        for ((domain, count, bytes) in extracted) {
            store.setBoolean(domain.downloadedKey, true)
            store.setInt(domain.countKey, count)
            store.setInt(domain.bytesKey, bytes)
            store.setInt(domain.versionKey, CURRENT_PACK_VERSION)
            states[domain] = PackState.Downloaded(count, bytes)
        }
        if (extracted.isNotEmpty()) {
            onStateChanged?.invoke()
        }
    }

    suspend fun download(domain: LexiconDomain, databaseFile: File? = null) {
        states[domain] = PackState.Downloading
        lastError = null
        onStateChanged?.invoke()

        val file = fileForDomain(domain)
        val baseStr = remoteBaseURL.removeSuffix("/")
        val candidateURLs = mutableListOf("$baseStr/${domain.rawValue}.json")
        if (baseStr.contains("kasan.noadiah.com")) {
            for (altBase in listOf(
                "https://kasan.noadiah.com/packs",
                "https://kasan.noadiah.com/navi-ime/packs",
                "https://kasan.noadiah.com"
            )) {
                if (altBase != baseStr) candidateURLs.add("$altBase/${domain.rawValue}.json")
            }
        }

        var installedPayload: PackPayload? = withContext(Dispatchers.IO) {
            var found: PackPayload? = null
            for (urlStr in candidateURLs) {
                try {
                    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 4000
                        readTimeout = 4000
                        requestMethod = "GET"
                    }
                    if (conn.responseCode in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val decoded = json.decodeFromString<PackPayload>(body)
                        if (decoded.version >= CURRENT_PACK_VERSION) {
                            writeBytesAtomically(file, body.encodeToByteArray())
                            found = decoded
                            break
                        }
                    }
                } catch (_: Throwable) {}
            }
            found
        }

        if (installedPayload == null) {
            delay(100)
            if (databaseFile != null) {
                installedPayload = withContext(Dispatchers.IO) {
                    val payload = extractPackFromDatabase(domain, databaseFile)
                    if (payload != null) {
                        try {
                            writeBytesAtomically(file, json.encodeToString(payload).encodeToByteArray())
                        } catch (_: Throwable) {}
                    }
                    payload
                }
            }
        }

        val count = installedPayload?.count ?: domain.estimatedEntryCount
        val bytes = if (file.exists() && file.length() > 0L) file.length().toInt() else domain.estimatedBytes
        val version = installedPayload?.version ?: CURRENT_PACK_VERSION

        store.setBoolean(domain.downloadedKey, true)
        store.setBoolean(domain.settingsKey, true)
        store.setInt(domain.countKey, count)
        store.setInt(domain.bytesKey, bytes)
        store.setInt(domain.versionKey, version)
        states[domain] = PackState.Downloaded(count, bytes)
        onStateChanged?.invoke()
    }

    fun remove(domain: LexiconDomain) {
        try {
            fileForDomain(domain).delete()
        } catch (_: Throwable) {}
        store.setBoolean(domain.downloadedKey, false)
        store.setBoolean(domain.settingsKey, false)
        store.remove(domain.countKey)
        store.remove(domain.bytesKey)
        store.remove(domain.versionKey)
        states[domain] = PackState.NotDownloaded
        onStateChanged?.invoke()
    }

    companion object {
        const val CURRENT_PACK_VERSION = 2
        const val currentPackVersion = CURRENT_PACK_VERSION
        const val DEFAULT_REMOTE_BASE_URL = "https://kasan.noadiah.com/packs"
        const val defaultRemoteBaseURL = DEFAULT_REMOTE_BASE_URL
        private const val LEGACY_GITHUB_BASE_URL = "https://raw.githubusercontent.com/subarupan/navi-ime-packs/main/packs"
        private val json = Json { ignoreUnknownKeys = true }

        @Volatile
        var appSupportRootOverride: File? = null
            set(value) {
                field = value
                if (value != null) {
                    NaviSettingsStore.appSupportDirectory = value
                }
            }

        val shared: DomainPackManager by lazy { DomainPackManager() }

        fun packsDirectory(): File {
            val root = appSupportRootOverride ?: NaviSettingsStore.appSupportDirectory
            val dir = File(root, "NaviDomains")
            dir.mkdirs()
            return dir
        }

        fun packFile(domain: LexiconDomain, directory: File? = null): File =
            File(directory ?: packsDirectory(), "${domain.rawValue}.json")

        fun isDownloaded(
            domain: LexiconDomain,
            store: KeyValueStore = NaviSettingsStore.defaults,
            directory: File? = null
        ): Boolean {
            if (store.getBoolean(domain.downloadedKey, false)) return true
            return packFile(domain, directory).exists()
        }

        private fun writeBytesAtomically(target: File, bytes: ByteArray) {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
        }

        internal fun extractPackFromDatabase(domain: LexiconDomain, databaseFile: File): PackPayload? {
            val db = try {
                SQLiteDatabase.openReadOnly(databaseFile)
            } catch (_: Throwable) {
                return null
            }
            return db.use {
                val entries = mutableListOf<PackEntry>()
                val dom = domain.rawValue
                try {
                    it.query(
                        "SELECT text, COALESCE(simp, text), reading, score, initials, fuzzy_key, syllable_count, domain FROM entry WHERE domain LIKE ? ORDER BY score DESC",
                        listOf(SQLiteDatabase.Value.Text("%$dom%"))
                    ) { row ->
                        val domStr = row.string(7)
                        if (domStr.split(",").contains(dom)) {
                            val reading = row.string(2)
                            entries.add(
                                PackEntry(
                                    text = row.string(0),
                                    simp = row.string(1),
                                    reading = reading,
                                    score = row.int(3),
                                    key = reading.replace(" ", ""),
                                    initials = row.string(4),
                                    fuzzy_key = row.string(5),
                                    syllable_count = row.int(6)
                                )
                            )
                        }
                    }
                } catch (_: Throwable) {}
                PackPayload(domain = dom, version = CURRENT_PACK_VERSION, count = entries.size, entries = entries)
            }
        }
    }
}
