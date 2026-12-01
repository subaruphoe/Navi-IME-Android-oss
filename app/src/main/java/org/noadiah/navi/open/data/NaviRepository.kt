package org.noadiah.navi.open.data

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import org.noadiah.navi.open.BuildConfig
import org.noadiah.navi.open.core.ClipboardHistoryStore
import org.noadiah.navi.open.core.DomainPackManager
import org.noadiah.navi.open.core.EmojiCatalog
import org.noadiah.navi.open.core.EngineOptions
import org.noadiah.navi.open.core.FunctionWordGroup
import org.noadiah.navi.open.core.InputEngine
import org.noadiah.navi.open.core.KaomojiLibrary
import org.noadiah.navi.open.core.NaviLexiconEngine
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.SQLiteDatabase
import org.noadiah.navi.open.core.SampleLexiconEngine
import org.noadiah.navi.open.core.UserMemoryStore
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Android 平台資源與核心單例管理中心：
 * - 初始化 SQLite 工廠、檔案儲存目錄、`SharedPreferences`；
 * - 配置 Android 12+ 零系統提示橫幅（Zero-Toast）被動剪貼簿元數據監聽與主動面板單次讀取；
 * - 將 `assets/navi.sqlite`（`schema_version = 4`）與按需九鍵 `assets/navi_t9.sqlite`（`schema_version = 2`）原子解壓至本地，並在背景執行舊版記憶與專業領域包 v2 遷移。
 */
object NaviRepository {
    private const val EXPECTED_SCHEMA_VERSION = 4
    private const val EXPECTED_T9_SCHEMA_VERSION = 2
    private const val DB_STAMP_KEY = "navi.db.stamp.v4"
    private const val T9_DB_STAMP_KEY = "navi.t9db.stamp.v2"
    private const val DB_HASH_TAG = "625cc666"
    private const val T9_DB_HASH_TAG = "5e81e192"

    @Volatile
    private var initialized = false

    lateinit var preferencesStore: SharedPreferencesKeyValueStore
        private set

    var databaseFile: File? = null
        private set

    @Volatile
    var t9DatabaseFile: File? = null
        private set

    private val t9DbLock = Any()
    private val memoryLock = Any()
    @Volatile
    private var sharedMemoryInstance: UserMemoryStore? = null

    @Volatile
    private var cachedGroups: List<FunctionWordGroup>? = null
    private val clipboardGeneration = AtomicInteger(1)
    private var lastObservedClipTimestamp: Long = -1L
    private val maintenanceRunning = AtomicBoolean(false)
    private val maintenanceExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "navi.repo.maintenance").apply { isDaemon = true }
    }

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext

            SQLiteDatabase.factory = { file -> AndroidSQLiteDatabase(file) }
            NaviSettingsStore.appSupportDirectory = appContext.filesDir
            DomainPackManager.appSupportRootOverride = appContext.filesDir

            val store = SharedPreferencesKeyValueStore(appContext)
            preferencesStore = store
            NaviSettingsStore.defaults = store

            configureClipboardProviders(appContext)

            databaseFile = prepareDatabaseFile(appContext)
            loadKaomoji(appContext)
            loadEmojiCatalog(appContext)
            initialized = true
            scheduleBackgroundMaintenance(appContext)
        }
    }

    private fun configureClipboardProviders(appContext: Context) {
        val clipboardManager = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

        ClipboardHistoryStore.systemPasteboardMetadataProvider = {
            try {
                val desc = clipboardManager?.primaryClipDescription
                if (desc == null) {
                    ClipboardHistoryStore.PasteboardMetadata(changeCount = 0, hasTextOrUri = false)
                } else {
                    val ts = desc.timestamp
                    if (ts > 0L && ts != lastObservedClipTimestamp) {
                        lastObservedClipTimestamp = ts
                        clipboardGeneration.incrementAndGet()
                    }
                    val hasText = desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                        desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) ||
                        desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST) ||
                        desc.hasMimeType("text/*")
                    val count = if (ts > 0L) {
                        ((ts xor (ts ushr 32)).toInt() and 0x7FFF_FFFF).coerceAtLeast(1)
                    } else {
                        clipboardGeneration.get()
                    }
                    ClipboardHistoryStore.PasteboardMetadata(
                        changeCount = count,
                        hasTextOrUri = hasText
                    )
                }
            } catch (_: Throwable) {
                null
            }
        }

        ClipboardHistoryStore.systemPasteboardOutcomeProvider = {
            try {
                val clip = clipboardManager?.primaryClip
                if (clip == null || clip.itemCount <= 0) {
                    ClipboardHistoryStore.SystemPasteboardReadOutcome.EmptyContent
                } else {
                    val parts = ArrayList<String>(clip.itemCount)
                    for (i in 0 until clip.itemCount) {
                        val item = clip.getItemAt(i) ?: continue
                        val raw = item.text?.toString()
                            ?: item.uri?.toString()
                            ?: item.coerceToText(appContext)?.toString()
                        if (!raw.isNullOrBlank()) {
                            val cleaned = ClipboardHistoryStore.cleanPasteboardString(raw)
                            if (cleaned.trim().isNotEmpty()) {
                                parts.add(cleaned)
                            }
                        }
                    }
                    val joined = parts.joinToString("\n").trim()
                    if (joined.isEmpty()) {
                        ClipboardHistoryStore.SystemPasteboardReadOutcome.EmptyContent
                    } else {
                        ClipboardHistoryStore.SystemPasteboardReadOutcome.Found(joined)
                    }
                }
            } catch (_: SecurityException) {
                ClipboardHistoryStore.SystemPasteboardReadOutcome.Blocked
            } catch (_: Throwable) {
                ClipboardHistoryStore.SystemPasteboardReadOutcome.Blocked
            }
        }

        clipboardManager?.addPrimaryClipChangedListener {
            clipboardGeneration.incrementAndGet()
            ClipboardHistoryStore.shared.notifyHostInteraction()
        }
        ClipboardHistoryStore.shared.startMonitoring()
    }

    fun scheduleBackgroundMaintenance(context: Context) {
        val appContext = context.applicationContext
        if (!maintenanceRunning.compareAndSet(false, true)) return
        maintenanceExecutor.execute {
            try {
                val db = databaseFile ?: prepareDatabaseFile(appContext)
                prepareT9DatabaseFile(appContext)
                if (db != null && db.exists()) {
                    kotlinx.coroutines.runBlocking {
                        DomainPackManager.shared.migrateInstalledPacksIfNeeded(db)
                    }
                    val mem = sharedMemoryStore(appContext)
                    if (mem.needsLexiconMigration) {
                        NaviLexiconEngine(
                            databaseFile = db,
                            options = EngineOptions.load(),
                            memory = mem,
                            t9DatabaseFileProvider = { prepareT9DatabaseFile(appContext) }
                        ).use { engine ->
                            engine.migrateUpgradedMemoryIfNeeded()
                        }
                    }
                    mem.performConditionalCloudSync()
                }
            } catch (_: Throwable) {
            } finally {
                maintenanceRunning.set(false)
            }
        }
    }

    private fun loadKaomoji(context: Context) {
        try {
            val text = context.assets.open("kaomoji.txt").bufferedReader().use { it.readText() }
            KaomojiLibrary.load(text)
        } catch (_: Throwable) {
        }
    }

    private fun loadEmojiCatalog(context: Context) {
        try {
            val json = context.assets.open("emoji_catalog.json").bufferedReader().use { it.readText() }
            EmojiCatalog.shared.ensureLoadedFromJson(json)
        } catch (_: Throwable) {
        }
    }

    private fun readDatabaseSchemaVersion(file: File): Int {
        if (!file.exists() || file.length() <= 0L) return -1
        return try {
            SQLiteDatabase.openReadOnly(file).use { db ->
                var ver = -1
                db.query("SELECT v FROM meta WHERE k = 'schema_version'") { row ->
                    ver = row.string(0).toIntOrNull() ?: -1
                }
                ver
            }
        } catch (_: Throwable) {
            -1
        }
    }

    private fun prepareDatabaseFile(context: Context): File? {
        val targetFile = File(context.filesDir, "navi.sqlite")
        return try {
            val assetSize = try {
                context.assets.openFd("navi.sqlite").use { it.length }
            } catch (_: Throwable) {
                -1L
            }
            val expectedStamp = "${BuildConfig.VERSION_CODE}:$assetSize:$DB_HASH_TAG"
            val currentStamp = NaviSettingsStore.defaults.getString(DB_STAMP_KEY)
            val needsCopy = !targetFile.exists() ||
                targetFile.length() == 0L ||
                currentStamp != expectedStamp ||
                (assetSize > 0L && targetFile.length() != assetSize) ||
                readDatabaseSchemaVersion(targetFile) != EXPECTED_SCHEMA_VERSION

            if (needsCopy) {
                val tmpFile = File(context.filesDir, "navi.sqlite.tmp")
                context.assets.open("navi.sqlite").use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                tmpFile.renameTo(targetFile)
                NaviSettingsStore.defaults.setString(DB_STAMP_KEY, expectedStamp)
                cachedGroups = null
            }
            targetFile
        } catch (_: Throwable) {
            if (targetFile.exists() && targetFile.length() > 0L) targetFile else null
        }
    }

    fun prepareT9DatabaseFile(context: Context): File? {
        t9DatabaseFile?.takeIf { it.exists() && it.length() > 0L }?.let { return it }
        synchronized(t9DbLock) {
            t9DatabaseFile?.takeIf { it.exists() && it.length() > 0L }?.let { return it }
            val appContext = context.applicationContext
            val targetFile = File(appContext.filesDir, "navi_t9.sqlite")
            return try {
                val assetSize = try {
                    appContext.assets.openFd("navi_t9.sqlite").use { it.length }
                } catch (_: Throwable) {
                    -1L
                }
                val expectedStamp = "${BuildConfig.VERSION_CODE}:$assetSize:$T9_DB_HASH_TAG"
                val currentStamp = NaviSettingsStore.defaults.getString(T9_DB_STAMP_KEY)
                val needsCopy = !targetFile.exists() ||
                    targetFile.length() == 0L ||
                    currentStamp != expectedStamp ||
                    (assetSize > 0L && targetFile.length() != assetSize) ||
                    readDatabaseSchemaVersion(targetFile) != EXPECTED_T9_SCHEMA_VERSION

                if (needsCopy) {
                    val tmpFile = File(appContext.filesDir, "navi_t9.sqlite.tmp")
                    appContext.assets.open("navi_t9.sqlite").use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    tmpFile.renameTo(targetFile)
                    NaviSettingsStore.defaults.setString(T9_DB_STAMP_KEY, expectedStamp)
                }
                t9DatabaseFile = targetFile
                targetFile
            } catch (_: Throwable) {
                if (targetFile.exists() && targetFile.length() > 0L) {
                    t9DatabaseFile = targetFile
                    targetFile
                } else {
                    null
                }
            }
        }
    }

    /**
     * 取得全進程共用的持久化 `UserMemoryStore` 單例（綁定 `NaviSettingsStore.defaults` 與 `filesDir/NaviMemory/typing_memory.json`）。
     * 輸入法服務、皮膚試打頁與設定頁共用同一實例，確保新組詞即時可見並原子落盤。
     */
    fun sharedMemoryStore(context: Context? = null): UserMemoryStore {
        context?.let { ensureInitialized(it) }
        sharedMemoryInstance?.let { return it }
        return synchronized(memoryLock) {
            sharedMemoryInstance ?: UserMemoryStore(NaviSettingsStore.defaults).also {
                sharedMemoryInstance = it
            }
        }
    }

    /** 非阻塞讀取目前已載入的記憶統計（若單例尚未於背景初始化完成，先回傳空統計以免阻塞主線程）。 */
    fun peekMemoryStats(): UserMemoryStore.Stats =
        sharedMemoryInstance?.stats() ?: UserMemoryStore.Stats()

    /** 僅供背景執行緒呼叫：解壓校驗 SQLite 並建立完整 `NaviLexiconEngine`（掛載共用持久化 `UserMemoryStore`）。 */
    fun makeEngine(context: Context, options: EngineOptions = EngineOptions.load()): InputEngine {
        ensureInitialized(context)
        val appContext = context.applicationContext
        val mem = sharedMemoryStore(appContext)
        val db = databaseFile ?: prepareDatabaseFile(appContext)
        if (db != null && db.exists()) {
            return try {
                NaviLexiconEngine(
                    databaseFile = db,
                    options = options,
                    memory = mem,
                    t9DatabaseFileProvider = { prepareT9DatabaseFile(appContext) }
                )
            } catch (_: Throwable) {
                SampleLexiconEngine()
            }
        }
        return SampleLexiconEngine()
    }

    fun loadFunctionWordGroups(context: Context): List<FunctionWordGroup> {
        ensureInitialized(context)
        cachedGroups?.let { return it }
        val db = databaseFile
        val loaded = if (db != null && db.exists()) {
            FunctionWordGroup.load(db).ifEmpty { FunctionWordGroup.samples }
        } else {
            FunctionWordGroup.samples
        }
        cachedGroups = loaded
        return loaded
    }
}
