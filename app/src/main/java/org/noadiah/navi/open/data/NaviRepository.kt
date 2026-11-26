package org.noadiah.navi.open.data

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import org.noadiah.navi.open.core.ClipboardHistoryStore
import org.noadiah.navi.open.core.DomainPackManager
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
 * - 將 `assets/navi.sqlite`（`schema_version = 3`）原子解壓至本地，並在背景執行舊版記憶與專業領域包 v2 遷移。
 */
object NaviRepository {
    private const val EXPECTED_SCHEMA_VERSION = 3

    @Volatile
    private var initialized = false

    lateinit var preferencesStore: SharedPreferencesKeyValueStore
        private set

    var databaseFile: File? = null
        private set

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
            initialized = true
            scheduleBackgroundMaintenance(appContext)
        }
    }

    private fun configureClipboardProviders(appContext: Context) {
        val clipboardManager = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

        // 被動元數據檢查：僅讀取 ClipDescription（不呼叫 primaryClip），在 Android 12+ 絕不觸發系統剪貼簿讀取提示。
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

        // 主動單次讀取：僅在用戶點開「剪貼簿」面板或「管理剪貼簿」頁（syncNow）時呼叫一次。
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
                if (db != null && db.exists()) {
                    kotlinx.coroutines.runBlocking {
                        DomainPackManager.shared.migrateInstalledPacksIfNeeded(db)
                    }
                    val mem = UserMemoryStore(NaviSettingsStore.defaults)
                    if (mem.needsLexiconMigration) {
                        NaviLexiconEngine(databaseFile = db, options = EngineOptions.load(), memory = mem).use { engine ->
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
            val needsCopy = !targetFile.exists() ||
                targetFile.length() == 0L ||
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
                cachedGroups = null
            }
            targetFile
        } catch (_: Throwable) {
            if (targetFile.exists() && targetFile.length() > 0L) targetFile else null
        }
    }

    fun makeEngine(context: Context, options: EngineOptions = EngineOptions.load()): InputEngine {
        ensureInitialized(context)
        val db = databaseFile
        if (db != null && db.exists()) {
            return try {
                NaviLexiconEngine(databaseFile = db, options = options)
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
