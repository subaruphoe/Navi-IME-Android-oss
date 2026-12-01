package org.noadiah.navi.open.core

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encodeToString
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 用戶輸入記憶庫（對齊 iOS Build 24 v2 架構）：
 * 1. `unigrams` 僅記錄詞庫外、不含語法虛詞簇的 `2–5` 字用戶自組詞（組 1 趟即記牢，存規範吳語學堂讀音以支援跨方案召回）；
 * 2. `bigramStats` 僅記錄實詞間的上下文搭配（供上屏後聯想預測列使用，不干預組字期詞庫固有詞頻與正字法偏好）；
 * 3. `selectionPrefs` 記錄輸入鍵 → 選詞動態偏好（競爭衰減，上限 `maxSelectionCount = 4`），不寫入 `unigrams` 亦不影響正字法組內寫法；
 * 4. 採用雙層 LFU-Aging 高低水位線淘汰（`> 1500` 壓回 `1200`），容量永久封頂；
 * 5. 主體持久化於獨立原子檔案 `NaviMemory/typing_memory.json`（自動遷移舊版 `KeyValueStore` 鍵），
 *    平時於鍵盤收起／App 退至背景時非阻塞寫入，並以 20 秒靜止閒置作為保底，支援雲端備份與 JSON 導入／導出。
 */
class UserMemoryStore(
    private val store: KeyValueStore? = NaviSettingsStore.defaults,
    explicitStorageDirectory: File? = null
) {
    @Serializable(with = LearnedItemSerializer::class)
    data class LearnedItem(
        var text: String,
        var reading: String,
        var count: Int,
        var lastUsed: Int,
        var isUserCoined: Boolean = true
    )

    object LearnedItemSerializer : KSerializer<LearnedItem> {
        override val descriptor: SerialDescriptor = buildClassSerialDescriptor("LearnedItem") {
            element<String>("text")
            element<String>("reading")
            element<Int>("count")
            element<Int>("lastUsed")
            element<Boolean>("isUserCoined", isOptional = true)
        }

        override fun serialize(encoder: Encoder, value: LearnedItem) {
            val jsonEncoder = encoder as JsonEncoder
            val obj = buildJsonObject {
                put("text", value.text)
                put("reading", value.reading)
                put("count", value.count)
                put("lastUsed", value.lastUsed)
                put("isUserCoined", value.isUserCoined)
            }
            jsonEncoder.encodeJsonElement(obj)
        }

        override fun deserialize(decoder: Decoder): LearnedItem {
            val jsonDecoder = decoder as JsonDecoder
            val obj = jsonDecoder.decodeJsonElement().jsonObject
            return LearnedItem(
                text = obj["text"]?.jsonPrimitive?.content ?: "",
                reading = obj["reading"]?.jsonPrimitive?.content ?: "",
                count = obj["count"]?.jsonPrimitive?.intOrNull ?: 0,
                lastUsed = obj["lastUsed"]?.jsonPrimitive?.intOrNull ?: 0,
                isUserCoined = obj["isUserCoined"]?.jsonPrimitive?.booleanOrNull ?: false
            )
        }
    }

    @Serializable
    data class BigramStat(
        var count: Int,
        var lastUsed: Int
    )

    data class Stats(
        val wordCount: Int = 0,
        val bigramCount: Int = 0,
        val revision: Int = 0
    )

    data class LearnedEntrySummary(
        val inputKey: String,
        val text: String,
        val reading: String,
        val count: Int,
        val lastUsed: Int
    ) {
        val id: String get() = "$inputKey:$text"
    }

    data class CoinedSnapshot(
        val revision: Int,
        val items: List<Pair<String, LearnedItem>>
    )

    data class MigrationResult(
        val changed: Boolean,
        val stats: Stats
    )

    @Serializable
    data class BackupArchive(
        val schemaVersion: Int = 2,
        val exportedAt: String = Instant.now().toString(),
        val revision: Int = 0,
        val unigrams: Map<String, List<LearnedItem>> = emptyMap(),
        val bigrams: Map<String, Map<String, Int>> = emptyMap(),
        val bigramStats: Map<String, Map<String, BigramStat>>? = null,
        val selectionPrefs: Map<String, Map<String, BigramStat>>? = null
    )

    data class CloudBackupInfo(
        val backedUpAtEpochSeconds: Double,
        val wordCount: Int,
        val bigramCount: Int
    ) {
        val backedUpAtEpochMs: Long get() = (backedUpAtEpochSeconds * 1000.0).toLong()
    }

    sealed class BackupError(override val message: String) : Exception(message) {
        class InvalidJSONData : BackupError("備份檔案格式弗正確，嘸沒辦法解析打字記憶。")
        class NoCloudBackupFound : BackupError("Google 雲端裏向暫時嘸沒尋着打字記憶備份。")
    }

    private data class Payload(
        var schemaVersion: Int = 2,
        var migrationVersion: Int = CURRENT_MIGRATION_VERSION,
        var revision: Int = 0,
        var unigrams: MutableMap<String, MutableList<LearnedItem>> = mutableMapOf(),
        var bigramStats: MutableMap<String, MutableMap<String, BigramStat>> = mutableMapOf(),
        var selectionPrefs: MutableMap<String, MutableMap<String, BigramStat>> = mutableMapOf()
    ) {
        val legacyBigramCounts: Map<String, Map<String, Int>>
            get() {
                val out = LinkedHashMap<String, Map<String, Int>>(bigramStats.size)
                for ((prev, nextMap) in bigramStats) {
                    val counts = LinkedHashMap<String, Int>(nextMap.size)
                    for ((word, stat) in nextMap) {
                        if (stat.count > 0) counts[word] = stat.count
                    }
                    if (counts.isNotEmpty()) out[prev] = counts
                }
                return out
            }

        fun deepCopy(): Payload {
            val uCopy = LinkedHashMap<String, MutableList<LearnedItem>>(unigrams.size)
            for ((k, list) in unigrams) {
                uCopy[k] = list.map { it.copy() }.toMutableList()
            }
            val bCopy = LinkedHashMap<String, MutableMap<String, BigramStat>>(bigramStats.size)
            for ((prev, map) in bigramStats) {
                bCopy[prev] = map.mapValuesTo(LinkedHashMap(map.size)) { it.value.copy() }
            }
            val sCopy = LinkedHashMap<String, MutableMap<String, BigramStat>>(selectionPrefs.size)
            for ((k, map) in selectionPrefs) {
                sCopy[k] = map.mapValuesTo(LinkedHashMap(map.size)) { it.value.copy() }
            }
            return Payload(
                schemaVersion = schemaVersion,
                migrationVersion = migrationVersion,
                revision = revision,
                unigrams = uCopy,
                bigramStats = bCopy,
                selectionPrefs = sCopy
            )
        }
    }

    private class UndoSnapshot(
        val previousRevision: Int,
        val previousDirty: Boolean,
        val unigramEntries: MutableMap<String, List<LearnedItem>?> = mutableMapOf(),
        val bigramEntries: MutableMap<String, Map<String, BigramStat>?> = mutableMapOf(),
        val selectionPrefEntries: MutableMap<String, Map<String, BigramStat>?> = mutableMapOf()
    )

    // LFU-Aging 水位線與配額參數
    var maxUnigramsPerKey: Int = 6
    var unigramHighWatermark: Int = 1500
    var unigramLowWatermark: Int = 1200
    var maxBigramsPerContext: Int = 8
    var bigramPerContextTarget: Int = 6
    var bigramHighWatermark: Int = 1500
    var bigramLowWatermark: Int = 1200
    var maxSelectionCount: Int = 4
    var maxSelectionTargetsPerKey: Int = 6
    var selectionHighWatermark: Int = 1200
    var selectionLowWatermark: Int = 900

    /**
     * 鎖序：`persistenceLock` → 短暫取 `lock` 快照／交換 → 釋放 `lock` 後才執行檔案讀寫與 `KeyValueStore` 更新。
     * 嚴禁在持有 `lock` 期間做磁碟 I/O，確保打字執行緒永不被磁碟寫入阻塞。
     */
    private val persistenceLock = ReentrantLock()
    private val lock = ReentrantLock()
    val storageFile: File? = resolveStorageFile(store, explicitStorageDirectory)

    private var payload = Payload()
    private var lastSyncedCounter: Int = -1
    private var mutationGeneration: Long = 0L
    private var unigramRevision: Int = 0
    private var cachedCoinedItems: List<Pair<String, LearnedItem>> = emptyList()
    private var lastUndoSnapshot: UndoSnapshot? = null

    /** 連續無打字活動這麼久（秒）後才在背景落盤（主路徑由鍵盤收起與 App 退背景即時 `flushAsync()` 觸發）。 */
    var saveDelay: Double = 20.0
    private var isDirty: Boolean = false
    private var pendingSave: ScheduledFuture<*>? = null

    private fun migrateLegacyCloudKeys() {
        val s = store ?: return
        if (!s.hasKey(NaviSettingsKey.cloudAutoBackup) && s.hasKey(LEGACY_CLOUD_AUTO_BACKUP)) {
            s.setBoolean(NaviSettingsKey.cloudAutoBackup, s.getBoolean(LEGACY_CLOUD_AUTO_BACKUP, true))
            s.remove(LEGACY_CLOUD_AUTO_BACKUP)
        }
        if (!s.hasKey(NaviSettingsKey.lastCloudBackupTimestamp) && s.hasKey(LEGACY_LAST_CLOUD_BACKUP_TIMESTAMP)) {
            s.setDouble(NaviSettingsKey.lastCloudBackupTimestamp, s.getDouble(LEGACY_LAST_CLOUD_BACKUP_TIMESTAMP, 0.0))
            s.remove(LEGACY_LAST_CLOUD_BACKUP_TIMESTAMP)
        }
        if (!s.hasKey(NaviSettingsKey.lastCloudBackupWordCount) && s.hasKey(LEGACY_LAST_CLOUD_BACKUP_WORD_COUNT)) {
            s.setInt(NaviSettingsKey.lastCloudBackupWordCount, s.getInt(LEGACY_LAST_CLOUD_BACKUP_WORD_COUNT, 0))
            s.remove(LEGACY_LAST_CLOUD_BACKUP_WORD_COUNT)
        }
        if (!s.hasKey(NaviSettingsKey.lastCloudBackupBigramCount) && s.hasKey(LEGACY_LAST_CLOUD_BACKUP_BIGRAM_COUNT)) {
            s.setInt(NaviSettingsKey.lastCloudBackupBigramCount, s.getInt(LEGACY_LAST_CLOUD_BACKUP_BIGRAM_COUNT, 0))
            s.remove(LEGACY_LAST_CLOUD_BACKUP_BIGRAM_COUNT)
        }
        if (!s.hasKey(CLOUD_STORAGE_KEY) && s.hasKey(LEGACY_CLOUD_STORAGE_KEY)) {
            s.setBytes(CLOUD_STORAGE_KEY, s.getBytes(LEGACY_CLOUD_STORAGE_KEY))
            s.remove(LEGACY_CLOUD_STORAGE_KEY)
        }
    }

    init {
        migrateLegacyCloudKeys()
        val file = storageFile
        val decodedFromFile = if (file != null && file.exists()) {
            try {
                decodePayload(file.readBytes())
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        if (decodedFromFile != null) {
            payload = decodedFromFile
            if (store?.hasKey(STORAGE_KEY) == true) {
                store.remove(STORAGE_KEY)
            }
        } else if (store != null) {
            val legacyBytes = store.getBytes(STORAGE_KEY)
            val migrated = legacyBytes?.let {
                try {
                    decodePayload(it)
                } catch (_: Throwable) {
                    null
                }
            }
            if (migrated != null) {
                payload = migrated
                if (file != null) {
                    val encoded = try {
                        encodePayload(migrated)
                    } catch (_: Throwable) {
                        null
                    }
                    if (encoded != null && writeFileAtomically(file, encoded)) {
                        store.remove(STORAGE_KEY)
                    }
                }
            }
        }

        if (store != null) {
            lastSyncedCounter = store.getInt(NaviSettingsKey.userMemoryCounter, 0)
        }
        pruneUnigramsIfNeededLocked()
        pruneBigramsIfNeededLocked()
        pruneSelectionPrefsIfNeededLocked()
        rebuildCoinedCacheLocked()
    }

    /** 本地持久化檔案是否已建立於磁碟。 */
    val hasPersistedFile: Boolean
        get() = storageFile?.exists() == true

    /** 舊版升級或導入舊備份後，是否尚待 `NaviLexiconEngine` 執行一次性詞庫與虛詞簇深度清洗。 */
    val needsLexiconMigration: Boolean
        get() = lock.withLock {
            payload.migrationVersion < CURRENT_MIGRATION_VERSION &&
                (payload.unigrams.isNotEmpty() || payload.bigramStats.isNotEmpty())
        }

    /** 由 `NaviLexiconEngine` 提供詞庫與虛詞簇判定，一次性清洗升級上來或舊備份導入的記憶（只持記憶體鎖，落盤由呼叫端在鎖外觸發）。 */
    fun applyLexiconMigration(
        transform: (
            unigrams: Map<String, List<LearnedItem>>,
            bigramStats: Map<String, Map<String, BigramStat>>
        ) -> Pair<Map<String, List<LearnedItem>>, Map<String, Map<String, BigramStat>>>
    ): MigrationResult = lock.withLock {
        if (payload.migrationVersion >= CURRENT_MIGRATION_VERSION) {
            return@withLock MigrationResult(false, computeStats(payload))
        }
        val (cleanedUni, cleanedBi) = transform(payload.unigrams, payload.bigramStats)
        val didModify = cleanedUni != payload.unigrams || cleanedBi != payload.bigramStats
        payload.unigrams = cleanedUni.mapValuesTo(mutableMapOf()) { (_, list) ->
            list.map { it.copy() }.toMutableList()
        }
        payload.bigramStats = cleanedBi.mapValuesTo(mutableMapOf()) { (_, m) ->
            m.mapValuesTo(mutableMapOf()) { it.value.copy() }
        }
        payload.migrationVersion = CURRENT_MIGRATION_VERSION
        if (didModify) {
            payload.revision += 1
        }
        pruneUnigramsIfNeededLocked()
        pruneBigramsIfNeededLocked()
        rebuildCoinedCacheLocked()
        lastUndoSnapshot = null
        mutationGeneration += 1L
        isDirty = true
        MigrationResult(true, computeStats(payload))
    }

    private fun rebuildCoinedCacheLocked() {
        val flat = ArrayList<Pair<String, LearnedItem>>()
        for ((key, list) in payload.unigrams) {
            for (item in list) {
                if (item.isUserCoined) {
                    flat.add(key to item.copy())
                }
            }
        }
        val rev = payload.revision
        flat.sortWith { lhs, rhs ->
            val sA = retentionScore(lhs.second.count, lhs.second.lastUsed, rev)
            val sB = retentionScore(rhs.second.count, rhs.second.lastUsed, rev)
            when {
                sA != sB -> sB.compareTo(sA)
                lhs.second.lastUsed != rhs.second.lastUsed -> rhs.second.lastUsed.compareTo(lhs.second.lastUsed)
                else -> lhs.second.text.compareTo(rhs.second.text)
            }
        }
        cachedCoinedItems = flat
        unigramRevision += 1
    }

    /** 跨進程／跨實例同步檢查：若 `userMemoryCounter` 更新過，在 `lock` 之外讀取 `typing_memory.json`。 */
    fun reloadIfNeeded() {
        val s = store ?: return
        persistenceLock.withLock {
            val targetCounter: Int = lock.withLock {
                if (isDirty) return@withLock -1
                val currentCounter = s.getInt(NaviSettingsKey.userMemoryCounter, 0)
                if (currentCounter != lastSyncedCounter) currentCounter else -1
            }
            if (targetCounter < 0) return@withLock

            val file = storageFile
            val loadedPayload: Payload = when {
                file != null && file.exists() -> {
                    try {
                        decodePayload(file.readBytes())
                    } catch (_: Throwable) {
                        Payload()
                    }
                }
                else -> {
                    val legacyBytes = s.getBytes(STORAGE_KEY)
                    if (legacyBytes != null) {
                        try {
                            decodePayload(legacyBytes)
                        } catch (_: Throwable) {
                            Payload()
                        }
                    } else {
                        Payload()
                    }
                }
            }

            lock.withLock {
                if (isDirty) return@withLock
                payload = loadedPayload
                pruneUnigramsIfNeededLocked()
                pruneBigramsIfNeededLocked()
                pruneSelectionPrefsIfNeededLocked()
                rebuildCoinedCacheLocked()
                lastUndoSnapshot = null
                lastSyncedCounter = targetCounter
            }
        }
    }

    fun stats(): Stats {
        reloadIfNeeded()
        return lock.withLock { computeStats(payload) }
    }

    fun coinedSnapshot(): CoinedSnapshot = lock.withLock {
        CoinedSnapshot(revision = unigramRevision, items = cachedCoinedItems)
    }

    fun allLearnedEntries(limit: Int = 1500): List<LearnedEntrySummary> {
        reloadIfNeeded()
        return lock.withLock {
            val entries = ArrayList<LearnedEntrySummary>(cachedCoinedItems.size)
            for ((key, item) in cachedCoinedItems) {
                entries.add(
                    LearnedEntrySummary(
                        inputKey = key,
                        text = item.text,
                        reading = item.reading,
                        count = item.count,
                        lastUsed = item.lastUsed
                    )
                )
            }
            entries.sortWith { a, b ->
                when {
                    a.count != b.count -> b.count.compareTo(a.count)
                    a.lastUsed != b.lastUsed -> b.lastUsed.compareTo(a.lastUsed)
                    else -> a.text.compareTo(b.text)
                }
            }
            entries.take(max(0, limit))
        }
    }

    fun removeLearnedEntry(inputKey: String, text: String) {
        val key = normalizeKey(inputKey)
        if (key.isEmpty() || text.isEmpty()) return
        reloadIfNeeded()
        var changed = false
        lock.withLock {
            val list = payload.unigrams[key] ?: return@withLock
            val removed = list.removeAll { it.text == text }
            if (!removed) return@withLock
            if (list.isEmpty()) {
                payload.unigrams.remove(key)
            }
            payload.revision += 1
            mutationGeneration += 1L
            lastUndoSnapshot = null
            rebuildCoinedCacheLocked()
            isDirty = true
            pendingSave?.cancel(false)
            pendingSave = null
            changed = true
        }
        if (changed) {
            persistIfNeeded()
        }
    }

    /** 按繁體詞條文字（及可選規範讀音）刪除已記憶的自組詞（跨拼音方案與九鍵通用，無需知曉原錄入鍵）。 */
    fun removeLearnedEntries(
        text: String,
        canonicalReading: String? = null,
        persistAsync: Boolean = true
    ): Boolean {
        if (text.isEmpty()) return false
        val normalizedReading = canonicalReading?.trim() ?: ""
        var changed = false
        lock.withLock {
            val hasExactReadingMatch = normalizedReading.isNotEmpty() && payload.unigrams.values.any { list ->
                list.any { it.text == text && it.reading == normalizedReading }
            }
            val emptyKeys = mutableListOf<String>()
            for ((key, list) in payload.unigrams) {
                val removed = if (hasExactReadingMatch) {
                    list.removeAll { it.text == text && it.reading == normalizedReading }
                } else {
                    list.removeAll { it.text == text }
                }
                if (removed) {
                    changed = true
                    if (list.isEmpty()) {
                        emptyKeys.add(key)
                    }
                }
            }
            for (k in emptyKeys) {
                payload.unigrams.remove(k)
            }
            if (changed) {
                val prefTarget = "text:$text"
                val emptyPrefKeys = mutableListOf<String>()
                for ((selKey, targets) in payload.selectionPrefs) {
                    if (targets.remove(prefTarget) != null && targets.isEmpty()) {
                        emptyPrefKeys.add(selKey)
                    }
                }
                for (sk in emptyPrefKeys) {
                    payload.selectionPrefs.remove(sk)
                }
                payload.revision += 1
                mutationGeneration += 1L
                lastUndoSnapshot = null
                rebuildCoinedCacheLocked()
                isDirty = true
                pendingSave?.cancel(false)
                pendingSave = null
            }
        }
        if (changed) {
            if (persistAsync) {
                flushAsync()
            } else {
                persistIfNeeded()
            }
        }
        return changed
    }

    /** 原子記錄單輪上屏產生的自組詞、上下文搭配與選詞動態偏好，並建立單步反悔快照。 */
    fun recordTurn(
        coinedWord: Triple<String, String, String>?,
        bigrams: List<Pair<String, String>>,
        selectionPrefs: List<Pair<String, String>> = emptyList()
    ) {
        val validCoined: Triple<String, String, String>? = coinedWord?.let { (input, trad, canon) ->
            val k = normalizeKey(input)
            if (k.isNotEmpty() && trad.codePointLen() in 2..5) Triple(k, trad, canon) else null
        }
        val validBigrams = bigrams.filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
        val validSelections = selectionPrefs.mapNotNull { (rawKey, target) ->
            val k = normalizeSelectionKey(rawKey)
            if (k.isNotEmpty() && k.length <= 28 && target.isNotEmpty() && target.codePointLen() <= 24) {
                k to target
            } else {
                null
            }
        }
        if (validCoined == null && validBigrams.isEmpty() && validSelections.isEmpty()) return

        lock.withLock {
            val snapshot = UndoSnapshot(previousRevision = payload.revision, previousDirty = isDirty)
            payload.revision += 1
            val rev = payload.revision
            var unigramsMutated = false

            if (validCoined != null) {
                val (cKey, cText, cReading) = validCoined
                snapshot.unigramEntries[cKey] = payload.unigrams[cKey]?.map { it.copy() }
                val list = payload.unigrams.getOrPut(cKey) { mutableListOf() }
                val existing = list.firstOrNull { it.text == cText }
                if (existing != null) {
                    existing.count += 1
                    existing.lastUsed = rev
                    existing.isUserCoined = true
                    if (cReading.isNotEmpty()) existing.reading = cReading
                } else {
                    list.add(
                        LearnedItem(
                            text = cText,
                            reading = cReading,
                            count = 1,
                            lastUsed = rev,
                            isUserCoined = true
                        )
                    )
                }
                list.sortWith { a, b ->
                    val sA = retentionScore(a.count, a.lastUsed, rev)
                    val sB = retentionScore(b.count, b.lastUsed, rev)
                    if (sA != sB) sB.compareTo(sA) else b.lastUsed.compareTo(a.lastUsed)
                }
                while (list.size > maxUnigramsPerKey) {
                    list.removeAt(list.lastIndex)
                }
                unigramsMutated = true
            }

            for ((prev, curr) in validBigrams) {
                if (!snapshot.bigramEntries.containsKey(prev)) {
                    snapshot.bigramEntries[prev] = payload.bigramStats[prev]?.mapValues { it.value.copy() }
                }
                val nextMap = payload.bigramStats.getOrPut(prev) { mutableMapOf() }
                val existing = nextMap[curr]
                if (existing != null) {
                    existing.count += 1
                    existing.lastUsed = rev
                } else {
                    nextMap[curr] = BigramStat(count = 1, lastUsed = rev)
                }
                if (nextMap.size > maxBigramsPerContext) {
                    val keepCount = max(1, min(bigramPerContextTarget, maxBigramsPerContext))
                    val topPairs = nextMap.entries.sortedWith { lhs, rhs ->
                        val sA = retentionScore(lhs.value.count, lhs.value.lastUsed, rev)
                        val sB = retentionScore(rhs.value.count, rhs.value.lastUsed, rev)
                        when {
                            sA != sB -> sB.compareTo(sA)
                            lhs.value.lastUsed != rhs.value.lastUsed -> rhs.value.lastUsed.compareTo(lhs.value.lastUsed)
                            else -> lhs.key.compareTo(rhs.key)
                        }
                    }.take(keepCount)
                    val trimmed = LinkedHashMap<String, BigramStat>(topPairs.size)
                    for (entry in topPairs) trimmed[entry.key] = entry.value
                    payload.bigramStats[prev] = trimmed
                }
            }

            val capCount = max(1, maxSelectionCount)
            for ((selKey, selTarget) in validSelections) {
                if (!snapshot.selectionPrefEntries.containsKey(selKey)) {
                    snapshot.selectionPrefEntries[selKey] = payload.selectionPrefs[selKey]?.mapValues { it.value.copy() }
                }
                val targetMap = payload.selectionPrefs.getOrPut(selKey) { mutableMapOf() }
                val otherKeys = targetMap.keys.filter { it != selTarget }
                for (otherKey in otherKeys) {
                    val otherStat = targetMap[otherKey] ?: continue
                    if (otherStat.count > 1) {
                        otherStat.count -= 1
                    } else {
                        targetMap.remove(otherKey)
                    }
                }
                val existing = targetMap[selTarget]
                if (existing != null) {
                    existing.count = min(capCount, existing.count + 1)
                    existing.lastUsed = rev
                } else {
                    targetMap[selTarget] = BigramStat(count = 1, lastUsed = rev)
                }
                if (targetMap.size > maxSelectionTargetsPerKey) {
                    val topTargets = targetMap.entries.sortedWith { lhs, rhs ->
                        when {
                            lhs.value.count != rhs.value.count -> rhs.value.count.compareTo(lhs.value.count)
                            lhs.value.lastUsed != rhs.value.lastUsed -> rhs.value.lastUsed.compareTo(lhs.value.lastUsed)
                            else -> lhs.key.compareTo(rhs.key)
                        }
                    }.take(maxSelectionTargetsPerKey)
                    val trimmed = LinkedHashMap<String, BigramStat>(topTargets.size)
                    for (entry in topTargets) trimmed[entry.key] = entry.value
                    payload.selectionPrefs[selKey] = trimmed
                }
            }

            lastUndoSnapshot = snapshot
            if (unigramsMutated) {
                pruneUnigramsIfNeededLocked()
                rebuildCoinedCacheLocked()
            }
            if (validBigrams.isNotEmpty()) {
                pruneBigramsIfNeededLocked()
            }
            if (validSelections.isNotEmpty()) {
                pruneSelectionPrefsIfNeededLocked()
            }
            markDirtyLocked(fastSave = unigramsMutated)
        }
    }

    /** 記錄單次自組詞或上下文搭配（`isUserCoined == false` 或字數不在 `2..5` 時不寫入 `unigrams`）。 */
    fun record(
        input: String,
        traditionalText: String,
        reading: String,
        previousContext: String? = null,
        isUserCoined: Boolean = true
    ) {
        val coinedTuple = if (isUserCoined && input.isNotEmpty() && traditionalText.codePointLen() in 2..5) {
            Triple(input, traditionalText, reading)
        } else {
            null
        }
        val bigramList = if (!previousContext.isNullOrEmpty() && traditionalText.isNotEmpty()) {
            listOf(previousContext to traditionalText)
        } else {
            emptyList()
        }
        recordTurn(coinedWord = coinedTuple, bigrams = bigramList)
    }

    /** 撤銷最近一輪 `recordTurn`／`record` 寫入的記憶（供選錯後立即按 Backspace 反悔回滾）。 */
    fun undoLastTurn(): Boolean = lock.withLock {
        val snap = lastUndoSnapshot ?: return@withLock false
        lastUndoSnapshot = null
        var unigramsChanged = false
        for ((key, previousList) in snap.unigramEntries) {
            if (!previousList.isNullOrEmpty()) {
                payload.unigrams[key] = previousList.map { it.copy() }.toMutableList()
            } else {
                payload.unigrams.remove(key)
            }
            unigramsChanged = true
        }
        for ((prev, previousMap) in snap.bigramEntries) {
            if (!previousMap.isNullOrEmpty()) {
                payload.bigramStats[prev] = previousMap.mapValuesTo(mutableMapOf()) { it.value.copy() }
            } else {
                payload.bigramStats.remove(prev)
            }
        }
        for ((selKey, previousTargets) in snap.selectionPrefEntries) {
            if (!previousTargets.isNullOrEmpty()) {
                payload.selectionPrefs[selKey] = previousTargets.mapValuesTo(mutableMapOf()) { it.value.copy() }
            } else {
                payload.selectionPrefs.remove(selKey)
            }
        }
        payload.revision = snap.previousRevision
        if (unigramsChanged) {
            rebuildCoinedCacheLocked()
        }
        if (snap.previousDirty) {
            markDirtyLocked()
        } else {
            mutationGeneration += 1L
            isDirty = false
            pendingSave?.cancel(false)
            pendingSave = null
        }
        true
    }

    private fun schedulePendingSaveLocked(fastSave: Boolean = false) {
        pendingSave?.cancel(false)
        val effectiveSec = if (fastSave) min(saveDelay, 1.2) else saveDelay
        val delayMs = max(1L, (effectiveSec * 1000.0).toLong())
        pendingSave = saveScheduler.schedule(
            Runnable { flush() },
            delayMs,
            TimeUnit.MILLISECONDS
        )
    }

    private fun markDirtyLocked(fastSave: Boolean = false) {
        mutationGeneration += 1L
        isDirty = true
        schedulePendingSaveLocked(fastSave = fastSave)
    }

    /** 用戶正在敲擊字母組字時調用：以非阻塞 `tryLock()` 順延尚未觸發的保底存檔計時器。 */
    fun notifyTypingActivity() {
        if (!lock.tryLock()) return
        try {
            if (isDirty && pendingSave != null) {
                schedulePendingSaveLocked()
            }
        } finally {
            lock.unlock()
        }
    }

    /** 立即同步寫入尚未存檔的記憶（在 `lock` 外執行 JSON 編碼與原子寫檔）。 */
    fun flush() {
        persistIfNeeded()
    }

    /** 非阻塞排入背景存檔佇列立即寫入（鍵盤收起 `onFinishInputView` 或宿主退背景時調用）。 */
    fun flushAsync() {
        lock.withLock {
            pendingSave?.cancel(false)
            pendingSave = null
        }
        saveScheduler.execute { persistIfNeeded() }
    }

    fun learnedItems(input: String): List<LearnedItem> {
        val key = normalizeKey(input)
        if (key.isEmpty()) return emptyList()
        reloadIfNeeded()
        return lock.withLock {
            val list = payload.unigrams[key] ?: return@withLock emptyList()
            val rev = payload.revision
            list.map { it.copy() }.sortedWith { a, b ->
                val sA = retentionScore(a.count, a.lastUsed, rev)
                val sB = retentionScore(b.count, b.lastUsed, rev)
                if (sA != sB) sB.compareTo(sA) else b.lastUsed.compareTo(a.lastUsed)
            }
        }
    }

    /** 查詢指定輸入鍵下各選詞目標的動態個人加分（僅用於整串候選排序，不污染底層 Viterbi 對數機率）。 */
    fun selectionPreferenceBoosts(input: String): Map<String, Int> {
        val key = normalizeSelectionKey(input)
        if (key.isEmpty()) return emptyMap()
        return lock.withLock {
            val targetMap = payload.selectionPrefs[key]
            if (targetMap.isNullOrEmpty()) return@withLock emptyMap()
            var maxLastUsed = Int.MIN_VALUE
            for (stat in targetMap.values) {
                if (stat.lastUsed > maxLastUsed) maxLastUsed = stat.lastUsed
            }
            val boosts = HashMap<String, Int>(targetMap.size)
            for ((target, stat) in targetMap) {
                if (stat.count > 0) {
                    val clamped = min(maxSelectionCount, stat.count)
                    val recencyBonus = if (stat.lastUsed == maxLastUsed) 800 else 0
                    boosts[target] = clamped * 1_450 + recencyBonus
                }
            }
            boosts
        }
    }

    fun topBigrams(afterPrevious: String, limit: Int = 8): List<String> {
        if (afterPrevious.isEmpty() || limit <= 0) return emptyList()
        return lock.withLock {
            val nextMap = payload.bigramStats[afterPrevious]
            if (nextMap.isNullOrEmpty()) return@withLock emptyList()
            val rev = payload.revision
            nextMap.entries.sortedWith { lhs, rhs ->
                val sA = retentionScore(lhs.value.count, lhs.value.lastUsed, rev)
                val sB = retentionScore(rhs.value.count, rhs.value.lastUsed, rev)
                when {
                    sA != sB -> sB.compareTo(sA)
                    lhs.value.lastUsed != rhs.value.lastUsed -> rhs.value.lastUsed.compareTo(lhs.value.lastUsed)
                    else -> lhs.key.compareTo(rhs.key)
                }
            }.take(limit).map { it.key }
        }
    }

    // MARK: - JSON 備份導出與導入

    fun exportBackupArchive(exportedAt: String = Instant.now().toString()): BackupArchive {
        reloadIfNeeded()
        return lock.withLock {
            BackupArchive(
                schemaVersion = 2,
                exportedAt = exportedAt,
                revision = payload.revision,
                unigrams = payload.unigrams.mapValues { (_, list) -> list.map { it.copy() } },
                bigrams = payload.legacyBigramCounts,
                bigramStats = payload.bigramStats.mapValues { (_, m) -> m.mapValues { it.value.copy() } },
                selectionPrefs = if (payload.selectionPrefs.isEmpty()) {
                    null
                } else {
                    payload.selectionPrefs.mapValues { (_, m) -> m.mapValues { it.value.copy() } }
                }
            )
        }
    }

    fun exportJSONData(exportedAt: String = Instant.now().toString()): ByteArray {
        val archive = exportBackupArchive(exportedAt)
        return prettyJson.encodeToString(archive).encodeToByteArray()
    }

    fun importBackupArchive(archive: BackupArchive, merge: Boolean = true): Stats {
        reloadIfNeeded()
        val incomingUnigrams = sanitizeUnigrams(archive.unigrams)
        val incomingBigrams = resolvedBigramStats(archive)
        val incomingSelections = sanitizeSelectionPrefs(archive.selectionPrefs ?: emptyMap())

        val stats = lock.withLock {
            lastUndoSnapshot = null
            if (!merge) {
                val cappedUnigrams = LinkedHashMap<String, MutableList<LearnedItem>>(incomingUnigrams.size)
                for ((key, items) in incomingUnigrams) {
                    cappedUnigrams[key] = items.take(maxUnigramsPerKey).map { it.copy() }.toMutableList()
                }
                payload = Payload(
                    schemaVersion = 2,
                    migrationVersion = 0,
                    revision = max(1, archive.revision),
                    unigrams = cappedUnigrams,
                    bigramStats = incomingBigrams.mapValuesTo(mutableMapOf()) { (_, m) ->
                        m.mapValuesTo(mutableMapOf()) { it.value.copy() }
                    },
                    selectionPrefs = incomingSelections.mapValuesTo(mutableMapOf()) { (_, m) ->
                        m.mapValuesTo(mutableMapOf()) { it.value.copy() }
                    }
                )
            } else {
                var mergedRev = max(payload.revision, archive.revision)
                for ((key, incomingItems) in incomingUnigrams) {
                    val list = payload.unigrams.getOrPut(key) { mutableListOf() }
                    for (item in incomingItems) {
                        val existing = list.firstOrNull { it.text == item.text }
                        if (existing != null) {
                            existing.count = max(existing.count, item.count)
                            existing.lastUsed = max(existing.lastUsed, item.lastUsed)
                            existing.isUserCoined = true
                            if (existing.reading.isEmpty() && item.reading.isNotEmpty()) {
                                existing.reading = item.reading
                            }
                        } else {
                            list.add(item.copy())
                        }
                        mergedRev = max(mergedRev, item.lastUsed)
                    }
                    list.sortWith { a, b ->
                        if (a.count != b.count) b.count.compareTo(a.count) else b.lastUsed.compareTo(a.lastUsed)
                    }
                    while (list.size > maxUnigramsPerKey) list.removeAt(list.lastIndex)
                    if (list.isEmpty()) payload.unigrams.remove(key)
                }

                for ((prev, incomingNextMap) in incomingBigrams) {
                    val localMap = payload.bigramStats.getOrPut(prev) { mutableMapOf() }
                    for ((nextWord, stat) in incomingNextMap) {
                        val existing = localMap[nextWord]
                        if (existing != null) {
                            localMap[nextWord] = BigramStat(
                                count = max(existing.count, stat.count),
                                lastUsed = max(existing.lastUsed, stat.lastUsed)
                            )
                        } else {
                            localMap[nextWord] = stat.copy()
                        }
                        mergedRev = max(mergedRev, stat.lastUsed)
                    }
                    if (localMap.size > maxBigramsPerContext) {
                        val keepCount = max(1, min(bigramPerContextTarget, maxBigramsPerContext))
                        val top = localMap.entries.sortedWith { lhs, rhs ->
                            val sA = retentionScore(lhs.value.count, lhs.value.lastUsed, mergedRev)
                            val sB = retentionScore(rhs.value.count, rhs.value.lastUsed, mergedRev)
                            if (sA != sB) sB.compareTo(sA) else lhs.key.compareTo(rhs.key)
                        }.take(keepCount)
                        val trimmed = LinkedHashMap<String, BigramStat>(top.size)
                        for (e in top) trimmed[e.key] = e.value
                        payload.bigramStats[prev] = trimmed
                    } else if (localMap.isEmpty()) {
                        payload.bigramStats.remove(prev)
                    }
                }

                for ((selKey, incomingTargets) in incomingSelections) {
                    val localTargets = payload.selectionPrefs.getOrPut(selKey) { mutableMapOf() }
                    for ((target, stat) in incomingTargets) {
                        val existing = localTargets[target]
                        if (existing != null) {
                            localTargets[target] = BigramStat(
                                count = min(maxSelectionCount, max(existing.count, stat.count)),
                                lastUsed = max(existing.lastUsed, stat.lastUsed)
                            )
                        } else {
                            localTargets[target] = BigramStat(
                                count = min(maxSelectionCount, stat.count),
                                lastUsed = stat.lastUsed
                            )
                        }
                        mergedRev = max(mergedRev, stat.lastUsed)
                    }
                    if (localTargets.isEmpty()) payload.selectionPrefs.remove(selKey)
                }
                payload.revision = mergedRev + 1
                payload.migrationVersion = 0
            }
            pruneUnigramsIfNeededLocked()
            pruneBigramsIfNeededLocked()
            pruneSelectionPrefsIfNeededLocked()
            rebuildCoinedCacheLocked()
            mutationGeneration += 1L
            isDirty = true
            pendingSave?.cancel(false)
            pendingSave = null
            computeStats(payload)
        }
        persistIfNeeded()
        return stats
    }

    fun importJSONData(data: ByteArray, merge: Boolean = true): Stats {
        val archive = decodeArchive(data)
        return importBackupArchive(archive, merge)
    }

    // MARK: - Android Google Cloud / Auto Backup 鏡像同步

    fun backupToCloud(nowEpochSeconds: Double = System.currentTimeMillis() / 1000.0): CloudBackupInfo {
        flush()
        val data = exportJSONData()
        val currentStats = stats()
        persistenceLock.withLock {
            writeCloudSnapshot(data, currentStats, nowEpochSeconds)
        }
        return CloudBackupInfo(nowEpochSeconds, currentStats.wordCount, currentStats.bigramCount)
    }

    private fun writeCloudSnapshot(
        data: ByteArray,
        stats: Stats,
        nowEpochSeconds: Double
    ) {
        val file = mirrorBackupFile()
        writeFileAtomically(file, data)
        store?.let { s ->
            if (data.size <= MAX_KVS_PAYLOAD_BYTES) {
                s.setBytes(CLOUD_STORAGE_KEY, data)
            } else {
                s.remove(CLOUD_STORAGE_KEY)
            }
            s.setDouble(NaviSettingsKey.lastCloudBackupTimestamp, nowEpochSeconds)
            s.setInt(NaviSettingsKey.lastCloudBackupWordCount, stats.wordCount)
            s.setInt(NaviSettingsKey.lastCloudBackupBigramCount, stats.bigramCount)
            s.setInt(NaviSettingsKey.lastCloudBackupRevision, stats.revision)
        }
    }

    fun cloudBackupInfo(): CloudBackupInfo? {
        val ts = store?.getDouble(NaviSettingsKey.lastCloudBackupTimestamp, 0.0) ?: 0.0
        if (ts > 0.0) {
            val wc = store?.getInt(NaviSettingsKey.lastCloudBackupWordCount, 0) ?: 0
            val bc = store?.getInt(NaviSettingsKey.lastCloudBackupBigramCount, 0) ?: 0
            return CloudBackupInfo(ts, wc, bc)
        }
        val data = loadCloudBackupData() ?: return null
        val archive = try {
            decodeArchive(data)
        } catch (_: Throwable) {
            return null
        }
        val wc = sanitizeUnigrams(archive.unigrams).values.sumOf { it.size }
        val bc = resolvedBigramStats(archive).values.sumOf { it.size }
        return CloudBackupInfo(System.currentTimeMillis() / 1000.0, wc, bc)
    }

    private fun loadCloudBackupData(): ByteArray? {
        val file = mirrorBackupFile()
        if (file.exists()) {
            val bytes = try {
                file.readBytes()
            } catch (_: Throwable) {
                null
            }
            if (bytes != null && bytes.isNotEmpty()) return bytes
        }
        store?.getBytes(CLOUD_STORAGE_KEY)?.let { if (it.isNotEmpty()) return it }
        return null
    }

    fun restoreFromCloud(merge: Boolean = true): Stats {
        val data = loadCloudBackupData() ?: throw BackupError.NoCloudBackupFound()
        val updated = importJSONData(data, merge)
        store?.setInt(NaviSettingsKey.lastCloudBackupRevision, updated.revision)
        return updated
    }

    /** 條件式自動備份：由宿主 App 於前景／背景切換時呼叫，距離上次備份滿 24 小時且修訂號有新增時更新備份鏡像。 */
    fun performConditionalCloudSync(
        nowEpochSeconds: Double = System.currentTimeMillis() / 1000.0
    ): CloudBackupInfo? {
        flush()
        reloadIfNeeded()
        val s = store ?: return null
        val autoBackupEnabled = if (!s.hasKey(NaviSettingsKey.cloudAutoBackup)) {
            true
        } else {
            s.getBoolean(NaviSettingsKey.cloudAutoBackup, true)
        }
        if (!autoBackupEnabled) return null

        val (isEmpty, currentRevision) = lock.withLock {
            val empty = payload.unigrams.isEmpty() && payload.bigramStats.isEmpty() && payload.selectionPrefs.isEmpty()
            empty to payload.revision
        }
        if (isEmpty || currentRevision <= 0) return null

        val lastBackup = s.getDouble(NaviSettingsKey.lastCloudBackupTimestamp, 0.0)
        val lastRevision = s.getInt(NaviSettingsKey.lastCloudBackupRevision, 0)
        if (lastBackup > 0.0 && currentRevision <= lastRevision) return null
        if (lastBackup > 0.0 && nowEpochSeconds - lastBackup < AUTO_BACKUP_INTERVAL_SECONDS) return null

        return try {
            backupToCloud(nowEpochSeconds)
        } catch (_: Throwable) {
            null
        }
    }

    fun clear() {
        persistenceLock.withLock {
            val clearGen: Long = lock.withLock {
                mutationGeneration += 1L
                isDirty = false
                pendingSave?.cancel(false)
                pendingSave = null
                lastUndoSnapshot = null
                payload = Payload()
                rebuildCoinedCacheLocked()
                mutationGeneration
            }
            try {
                storageFile?.delete()
            } catch (_: Throwable) {}
            store?.let { s ->
                s.remove(STORAGE_KEY)
                val nextCounter = s.getInt(NaviSettingsKey.userMemoryCounter, 0) + 1
                s.setInt(NaviSettingsKey.userMemoryCounter, nextCounter)
                lock.withLock {
                    if (mutationGeneration == clearGen) {
                        lastSyncedCounter = nextCounter
                    }
                }
            }
        }
    }

    // MARK: - LFU-Aging 水位線淘汰實作

    private fun pruneUnigramsIfNeededLocked() {
        val high = max(1, unigramHighWatermark)
        val low = max(0, min(unigramLowWatermark, high))
        val totalWords = payload.unigrams.values.sumOf { it.size }
        if (totalWords <= high) return

        val rev = payload.revision
        data class Entry(val key: String, val item: LearnedItem, val score: Double)
        val flattened = ArrayList<Entry>(totalWords)
        for ((key, list) in payload.unigrams) {
            for (item in list) {
                flattened.add(Entry(key, item, retentionScore(item.count, item.lastUsed, rev)))
            }
        }
        flattened.sortWith { lhs, rhs ->
            when {
                lhs.score != rhs.score -> rhs.score.compareTo(lhs.score)
                lhs.item.lastUsed != rhs.item.lastUsed -> rhs.item.lastUsed.compareTo(lhs.item.lastUsed)
                else -> lhs.item.text.compareTo(rhs.item.text)
            }
        }
        val rebuilt = LinkedHashMap<String, MutableList<LearnedItem>>()
        for (entry in flattened.take(low)) {
            rebuilt.getOrPut(entry.key) { mutableListOf() }.add(entry.item)
        }
        payload.unigrams = rebuilt
    }

    private fun pruneBigramsIfNeededLocked() {
        val high = max(1, bigramHighWatermark)
        val low = max(0, min(bigramLowWatermark, high))
        val totalPairs = payload.bigramStats.values.sumOf { it.size }
        if (totalPairs <= high) return

        val rev = payload.revision
        data class Entry(val prev: String, val next: String, val stat: BigramStat, val score: Double)
        val flattened = ArrayList<Entry>(totalPairs)
        for ((prev, nextMap) in payload.bigramStats) {
            for ((nextWord, stat) in nextMap) {
                flattened.add(Entry(prev, nextWord, stat, retentionScore(stat.count, stat.lastUsed, rev)))
            }
        }
        flattened.sortWith { lhs, rhs ->
            when {
                lhs.score != rhs.score -> rhs.score.compareTo(lhs.score)
                lhs.stat.lastUsed != rhs.stat.lastUsed -> rhs.stat.lastUsed.compareTo(lhs.stat.lastUsed)
                lhs.prev != rhs.prev -> lhs.prev.compareTo(rhs.prev)
                else -> lhs.next.compareTo(rhs.next)
            }
        }
        val rebuilt = LinkedHashMap<String, MutableMap<String, BigramStat>>()
        for (entry in flattened.take(low)) {
            rebuilt.getOrPut(entry.prev) { mutableMapOf() }[entry.next] = entry.stat
        }
        payload.bigramStats = rebuilt
    }

    private fun pruneSelectionPrefsIfNeededLocked() {
        val high = max(1, selectionHighWatermark)
        val low = max(0, min(selectionLowWatermark, high))
        val totalItems = payload.selectionPrefs.values.sumOf { it.size }
        if (totalItems <= high) return

        val rev = payload.revision
        data class Entry(val key: String, val target: String, val stat: BigramStat, val score: Double)
        val flattened = ArrayList<Entry>(totalItems)
        for ((key, targetMap) in payload.selectionPrefs) {
            for ((target, stat) in targetMap) {
                flattened.add(Entry(key, target, stat, retentionScore(stat.count, stat.lastUsed, rev)))
            }
        }
        flattened.sortWith { lhs, rhs ->
            when {
                lhs.score != rhs.score -> rhs.score.compareTo(lhs.score)
                lhs.stat.lastUsed != rhs.stat.lastUsed -> rhs.stat.lastUsed.compareTo(lhs.stat.lastUsed)
                lhs.key != rhs.key -> lhs.key.compareTo(rhs.key)
                else -> lhs.target.compareTo(rhs.target)
            }
        }
        val rebuilt = LinkedHashMap<String, MutableMap<String, BigramStat>>()
        for (entry in flattened.take(low)) {
            rebuilt.getOrPut(entry.key) { mutableMapOf() }[entry.target] = entry.stat
        }
        payload.selectionPrefs = rebuilt
    }

    private fun persistIfNeeded() {
        persistenceLock.withLock {
            val snapshot: Pair<Payload, Long>? = lock.withLock {
                pendingSave?.cancel(false)
                pendingSave = null
                if (!isDirty) return@withLock null
                pruneUnigramsIfNeededLocked()
                pruneBigramsIfNeededLocked()
                pruneSelectionPrefsIfNeededLocked()
                payload.deepCopy() to mutationGeneration
            }
            if (snapshot == null) return@withLock
            val (snapPayload, snapGen) = snapshot
            val file = storageFile
            if (file == null) {
                lock.withLock {
                    if (mutationGeneration == snapGen) {
                        isDirty = false
                    }
                }
                return@withLock
            }
            val encoded = try {
                encodePayload(snapPayload)
            } catch (_: Throwable) {
                return@withLock
            }
            if (!writeFileAtomically(file, encoded)) return@withLock

            var updatedCounter: Int? = null
            store?.let { s ->
                if (s.hasKey(STORAGE_KEY)) {
                    s.remove(STORAGE_KEY)
                }
                val nextCounter = s.getInt(NaviSettingsKey.userMemoryCounter, 0) + 1
                s.setInt(NaviSettingsKey.userMemoryCounter, nextCounter)
                updatedCounter = nextCounter
            }
            lock.withLock {
                if (updatedCounter != null) {
                    lastSyncedCounter = updatedCounter!!
                }
                if (mutationGeneration == snapGen) {
                    isDirty = false
                }
            }
        }
    }

    companion object {
        const val CURRENT_MIGRATION_VERSION = 1
        const val STORAGE_KEY = "navi.userMemory.v1"
        private const val TEST_DIRECTORY_STORE_KEY = "navi.userMemory.testStorageDir"
        const val DEFAULT_STORAGE_FILENAME = "typing_memory.json"
        const val CLOUD_STORAGE_KEY = "navi.cloud.userMemory.v1"
        const val DEFAULT_BACKUP_FILENAME = "NaviTypingMemory.json"
        const val defaultBackupFilename = DEFAULT_BACKUP_FILENAME
        const val MAX_KVS_PAYLOAD_BYTES = 512 * 1024

        private const val LEGACY_CLOUD_AUTO_BACKUP = "navi.memory.iCloudAutoBackup"
        private const val LEGACY_LAST_CLOUD_BACKUP_TIMESTAMP = "navi.memory.lastICloudBackupTimestamp"
        private const val LEGACY_LAST_CLOUD_BACKUP_WORD_COUNT = "navi.memory.lastICloudBackupWordCount"
        private const val LEGACY_LAST_CLOUD_BACKUP_BIGRAM_COUNT = "navi.memory.lastICloudBackupBigramCount"
        private const val LEGACY_CLOUD_STORAGE_KEY = "navi.icloud.userMemory.v1"

        const val AUTO_BACKUP_INTERVAL_SECONDS = 24.0 * 60.0 * 60.0
        private val LOG2_INV = 1.0 / ln(2.0)

        private val saveScheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "navi.userMemory.save").apply { isDaemon = true }
        }

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val prettyJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        fun defaultStorageDirectory(): File =
            File(NaviSettingsStore.appSupportDirectory, "NaviMemory")

        fun mirrorBackupFile(): File =
            File(File(NaviSettingsStore.appSupportDirectory, "CloudBackup"), DEFAULT_BACKUP_FILENAME)

        private fun resolveStorageFile(store: KeyValueStore?, explicitDir: File?): File? {
            if (explicitDir != null) {
                return File(explicitDir, DEFAULT_STORAGE_FILENAME)
            }
            if (store == null) return null
            if (store === NaviSettingsStore.defaults) {
                return File(defaultStorageDirectory(), DEFAULT_STORAGE_FILENAME)
            }
            val existing = store.getString(TEST_DIRECTORY_STORE_KEY)
            val dirPath = if (!existing.isNullOrEmpty()) {
                existing
            } else {
                val fresh = File(
                    System.getProperty("java.io.tmpdir"),
                    "navi-memory-suite-${UUID.randomUUID()}"
                ).absolutePath
                store.setString(TEST_DIRECTORY_STORE_KEY, fresh)
                fresh
            }
            return File(dirPath, DEFAULT_STORAGE_FILENAME)
        }

        private fun writeFileAtomically(file: File, bytes: ByteArray): Boolean {
            return try {
                val parent = file.parentFile
                if (parent != null && !parent.exists()) {
                    parent.mkdirs()
                }
                val tmp = File(parent ?: File("."), "${file.name}.tmp.${UUID.randomUUID()}")
                tmp.writeBytes(bytes)
                try {
                    Files.move(
                        tmp.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                    )
                } catch (_: Throwable) {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                true
            } catch (_: Throwable) {
                false
            }
        }

        fun normalizeKey(input: String): String {
            val lower = input.trim().lowercase()
            if (lower.startsWith("t9:") || lower.startsWith("mdt9:")) {
                return ""
            }
            if (lower.startsWith("md:")) {
                val suffix = lower.drop(3).filter { it in 'a'..'z' }
                return if (suffix.isEmpty()) "" else "md:$suffix"
            }
            return lower.filter { it in 'a'..'z' }
        }

        fun normalizeSelectionKey(input: String): String {
            val lower = input.trim().lowercase()
            if (lower.startsWith("lx:[")) {
                val suffix = lower.drop(3).filter {
                    it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '[' || it == ']'
                }.take(24)
                return "lx:$suffix"
            }
            if (lower.startsWith("mdt9:")) {
                val suffix = lower.drop(5).filter {
                    it in 'a'..'z' || it in '2'..'9'
                }.take(20)
                return if (suffix.isEmpty()) "" else "mdt9:$suffix"
            }
            if (lower.startsWith("md:")) {
                val suffix = lower.drop(3).filter {
                    it in 'a'..'z'
                }.take(20)
                return if (suffix.isEmpty()) "" else "md:$suffix"
            }
            if (lower.startsWith("t9:")) {
                val suffix = lower.drop(3).filter {
                    it in 'a'..'z' || it in '2'..'9'
                }.take(20)
                return if (suffix.isEmpty()) "" else "t9:$suffix"
            }
            return normalizeKey(input).take(16)
        }

        private fun isCleanBigramContext(text: String, maxLen: Int): Boolean {
            val body = if (text.startsWith("md:")) text.drop(3) else text
            return isCleanTokenText(body, maxLen)
        }

        /** LFU-Aging 保留分數：`log2(count + 1) * 1000 - (currentRevision - lastUsed)`。 */
        fun retentionScore(count: Int, lastUsed: Int, currentRevision: Int): Double {
            val freq = (ln((max(1, count) + 1).toDouble()) * LOG2_INV) * 1000.0
            val age = max(0, currentRevision - lastUsed).toDouble()
            return freq - age
        }

        internal fun isCleanTokenText(text: String, maxLen: Int): Boolean {
            if (text.isEmpty()) return false
            val cpLen = text.codePointLen()
            if (cpLen !in 1..maxLen) return false
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                if (Character.isWhitespace(cp)) return false
                if (cp in 0x1F000..0x1FAFF ||
                    cp in 0x2600..0x27BF ||
                    cp in 0x2300..0x23FF ||
                    cp in 0x2B00..0x2BFF ||
                    cp == 0xFE0F ||
                    cp == 0x200D
                ) {
                    return false
                }
                when (Character.getType(cp).toByte()) {
                    Character.CONTROL,
                    Character.FORMAT,
                    Character.PRIVATE_USE,
                    Character.SURROGATE,
                    Character.SPACE_SEPARATOR,
                    Character.LINE_SEPARATOR,
                    Character.PARAGRAPH_SEPARATOR,
                    Character.DASH_PUNCTUATION,
                    Character.START_PUNCTUATION,
                    Character.END_PUNCTUATION,
                    Character.CONNECTOR_PUNCTUATION,
                    Character.OTHER_PUNCTUATION,
                    Character.INITIAL_QUOTE_PUNCTUATION,
                    Character.FINAL_QUOTE_PUNCTUATION,
                    Character.MATH_SYMBOL,
                    Character.CURRENCY_SYMBOL,
                    Character.MODIFIER_SYMBOL,
                    Character.OTHER_SYMBOL -> return false
                }
                i += Character.charCount(cp)
            }
            return true
        }

        private fun sanitizeUnigrams(raw: Map<String, List<LearnedItem>>): MutableMap<String, MutableList<LearnedItem>> {
            val out = LinkedHashMap<String, MutableList<LearnedItem>>()
            for ((rawKey, list) in raw) {
                val key = normalizeKey(rawKey)
                if (key.isEmpty()) continue
                val dedup = mutableListOf<LearnedItem>()
                for (origItem in list) {
                    val textLen = origItem.text.codePointLen()
                    val sylCount = origItem.reading.split(" ").count { it.isNotEmpty() }
                    if (!origItem.isUserCoined ||
                        origItem.count <= 0 ||
                        textLen !in 2..5 ||
                        !isCleanTokenText(origItem.text, 5) ||
                        origItem.reading.isEmpty() ||
                        sylCount != textLen
                    ) {
                        continue
                    }
                    val item = origItem.copy(isUserCoined = true)
                    val existing = dedup.firstOrNull { it.text == item.text }
                    if (existing != null) {
                        existing.count = max(existing.count, item.count)
                        existing.lastUsed = max(existing.lastUsed, item.lastUsed)
                        if (existing.reading.isEmpty() && item.reading.isNotEmpty()) {
                            existing.reading = item.reading
                        }
                    } else {
                        dedup.add(item)
                    }
                }
                if (dedup.isNotEmpty()) {
                    out[key] = dedup
                }
            }
            return out
        }

        private fun sanitizeBigramStats(
            raw: Map<String, Map<String, BigramStat>>
        ): MutableMap<String, MutableMap<String, BigramStat>> {
            val out = LinkedHashMap<String, MutableMap<String, BigramStat>>()
            for ((prev, nextMap) in raw) {
                if (!isCleanBigramContext(prev, 8)) continue
                val cleanNext = LinkedHashMap<String, BigramStat>()
                for ((nextWord, stat) in nextMap) {
                    if (isCleanTokenText(nextWord, 6) && stat.count > 0) {
                        cleanNext[nextWord] = stat.copy()
                    }
                }
                if (cleanNext.isNotEmpty()) {
                    out[prev] = cleanNext
                }
            }
            return out
        }

        private fun sanitizeSelectionPrefs(
            raw: Map<String, Map<String, BigramStat>>
        ): MutableMap<String, MutableMap<String, BigramStat>> {
            val out = LinkedHashMap<String, MutableMap<String, BigramStat>>()
            for ((rawKey, targetMap) in raw) {
                val key = normalizeSelectionKey(rawKey)
                if (key.isEmpty() || key.length > 28) continue
                val cleanMap = LinkedHashMap<String, BigramStat>()
                for ((target, stat) in targetMap) {
                    if (target.isNotEmpty() && target.codePointLen() <= 24 && stat.count > 0) {
                        cleanMap[target] = BigramStat(count = min(4, stat.count), lastUsed = stat.lastUsed)
                    }
                }
                if (cleanMap.isNotEmpty()) {
                    out[key] = cleanMap
                }
            }
            return out
        }

        private fun resolvedBigramStats(archive: BackupArchive): MutableMap<String, MutableMap<String, BigramStat>> {
            if (!archive.bigramStats.isNullOrEmpty()) {
                return sanitizeBigramStats(archive.bigramStats)
            }
            val converted = LinkedHashMap<String, Map<String, BigramStat>>()
            for ((prev, nextMap) in archive.bigrams) {
                if (!isCleanBigramContext(prev, 8)) continue
                val sub = LinkedHashMap<String, BigramStat>()
                for ((nextWord, count) in nextMap) {
                    if (isCleanTokenText(nextWord, 6) && count > 0) {
                        sub[nextWord] = BigramStat(count = count, lastUsed = archive.revision)
                    }
                }
                if (sub.isNotEmpty()) converted[prev] = sub
            }
            return sanitizeBigramStats(converted)
        }

        private fun computeStats(payload: Payload): Stats {
            val wordCount = payload.unigrams.values.sumOf { list -> list.count { it.isUserCoined } }
            val bigramCount = payload.bigramStats.values.sumOf { it.size }
            return Stats(wordCount = wordCount, bigramCount = bigramCount, revision = payload.revision)
        }

        private fun encodePayload(payload: Payload): ByteArray {
            val root = buildJsonObject {
                put("schemaVersion", 2)
                put("migrationVersion", payload.migrationVersion)
                put("revision", payload.revision)
                put("unigrams", buildJsonObject {
                    for ((k, list) in payload.unigrams) {
                        put(k, buildJsonArray {
                            for (item in list) {
                                add(json.encodeToJsonElement(LearnedItem.serializer(), item))
                            }
                        })
                    }
                })
                put("bigramStats", buildJsonObject {
                    for ((prev, map) in payload.bigramStats) {
                        put(prev, buildJsonObject {
                            for ((nextWord, stat) in map) {
                                put(nextWord, json.encodeToJsonElement(BigramStat.serializer(), stat))
                            }
                        })
                    }
                })
                if (payload.selectionPrefs.isNotEmpty()) {
                    put("selectionPrefs", buildJsonObject {
                        for ((k, map) in payload.selectionPrefs) {
                            put(k, buildJsonObject {
                                for ((target, stat) in map) {
                                    put(target, json.encodeToJsonElement(BigramStat.serializer(), stat))
                                }
                            })
                        }
                    })
                }
            }
            return json.encodeToString(JsonObject.serializer(), root).encodeToByteArray()
        }

        private fun decodePayload(bytes: ByteArray): Payload {
            val obj = json.parseToJsonElement(bytes.decodeToString()).jsonObject
            val rev = obj["revision"]?.jsonPrimitive?.intOrNull ?: 0
            val schemaVer = obj["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
            // 舊版升級存檔（無 migrationVersion 欄位）預設為 0，觸發一次性詞庫對齊清洗
            val migVer = obj["migrationVersion"]?.jsonPrimitive?.intOrNull ?: 0

            val rawUnigrams = LinkedHashMap<String, List<LearnedItem>>()
            obj["unigrams"]?.jsonObject?.forEach { (k, v) ->
                val items = v.jsonArray.mapNotNull { elem ->
                    try {
                        json.decodeFromJsonElement(LearnedItem.serializer(), elem)
                    } catch (_: Throwable) {
                        null
                    }
                }
                rawUnigrams[k] = items
            }
            val cleanUnigrams = sanitizeUnigrams(rawUnigrams)

            val cleanBigrams: MutableMap<String, MutableMap<String, BigramStat>> = when {
                obj.containsKey("bigramStats") -> {
                    val rawStats = LinkedHashMap<String, Map<String, BigramStat>>()
                    obj["bigramStats"]?.jsonObject?.forEach { (prev, subElem) ->
                        val subMap = LinkedHashMap<String, BigramStat>()
                        subElem.jsonObject.forEach { (nextWord, statElem) ->
                            try {
                                subMap[nextWord] = json.decodeFromJsonElement(BigramStat.serializer(), statElem)
                            } catch (_: Throwable) {}
                        }
                        rawStats[prev] = subMap
                    }
                    sanitizeBigramStats(rawStats)
                }
                obj.containsKey("bigrams") -> {
                    val migrated = LinkedHashMap<String, MutableMap<String, BigramStat>>()
                    obj["bigrams"]?.jsonObject?.forEach { (prev, subElem) ->
                        if (isCleanBigramContext(prev, 8)) {
                            val cleanNext = LinkedHashMap<String, BigramStat>()
                            subElem.jsonObject.forEach { (nextWord, cntElem) ->
                                val cnt = cntElem.jsonPrimitive.intOrNull ?: 0
                                if (isCleanTokenText(nextWord, 6) && cnt > 0) {
                                    cleanNext[nextWord] = BigramStat(count = cnt, lastUsed = rev)
                                }
                            }
                            if (cleanNext.isNotEmpty()) migrated[prev] = cleanNext
                        }
                    }
                    migrated
                }
                else -> mutableMapOf()
            }

            val cleanPrefs: MutableMap<String, MutableMap<String, BigramStat>> = if (obj.containsKey("selectionPrefs")) {
                val rawPrefs = LinkedHashMap<String, Map<String, BigramStat>>()
                obj["selectionPrefs"]?.jsonObject?.forEach { (k, subElem) ->
                    val subMap = LinkedHashMap<String, BigramStat>()
                    subElem.jsonObject.forEach { (target, statElem) ->
                        try {
                            subMap[target] = json.decodeFromJsonElement(BigramStat.serializer(), statElem)
                        } catch (_: Throwable) {}
                    }
                    rawPrefs[k] = subMap
                }
                sanitizeSelectionPrefs(rawPrefs)
            } else {
                mutableMapOf()
            }

            return Payload(
                schemaVersion = schemaVer,
                migrationVersion = migVer,
                revision = rev,
                unigrams = cleanUnigrams,
                bigramStats = cleanBigrams,
                selectionPrefs = cleanPrefs
            )
        }

        private fun decodeArchive(data: ByteArray): BackupArchive {
            val str = try {
                data.decodeToString()
            } catch (_: Throwable) {
                throw BackupError.InvalidJSONData()
            }
            val trimmed = str.trim()
            if (!trimmed.startsWith("{")) throw BackupError.InvalidJSONData()
            try {
                val obj = json.parseToJsonElement(trimmed).jsonObject
                val knownArchiveKeys = setOf("schemaVersion", "unigrams", "bigrams", "bigramStats", "selectionPrefs", "revision")
                if (obj.keys.none { it in knownArchiveKeys }) {
                    throw BackupError.InvalidJSONData()
                }
                if (obj.containsKey("exportedAt") || obj.containsKey("schemaVersion")) {
                    try {
                        return json.decodeFromString<BackupArchive>(trimmed)
                    } catch (_: Throwable) {}
                }
                val raw = decodePayload(data)
                return BackupArchive(
                    schemaVersion = 2,
                    exportedAt = Instant.now().toString(),
                    revision = raw.revision,
                    unigrams = raw.unigrams,
                    bigrams = raw.legacyBigramCounts,
                    bigramStats = raw.bigramStats,
                    selectionPrefs = raw.selectionPrefs.ifEmpty { null }
                )
            } catch (e: BackupError) {
                throw e
            } catch (_: Throwable) {
                throw BackupError.InvalidJSONData()
            }
        }
    }
}
