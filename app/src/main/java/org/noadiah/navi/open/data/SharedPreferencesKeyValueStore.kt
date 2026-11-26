package org.noadiah.navi.open.data

import android.app.backup.BackupManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import org.noadiah.navi.open.core.KeyValueStore
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.UserMemoryStore
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 基於 Android `SharedPreferences` 的 `KeyValueStore` 實作：
 * - 支援設定與用戶記憶跨 `Activity` / `InputMethodService` 即時同步；
 * - 變更監聽器一律透過主線程 `Handler.post` 非阻塞非同步派發（嚴格遵守無死鎖鎖序規範，絕不在背景寫入執行緒持鎖同步回調 UI）；
 * - 當雲端備份快照或 `userMemoryCounter` 更新且已開啟自動備份時，自動通知 Android `BackupManager` 排程 Google 雲端同步。
 */
class SharedPreferencesKeyValueStore(context: Context) : KeyValueStore {
    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs: SharedPreferences = appContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val listeners = CopyOnWriteArrayList<(String?) -> Unit>()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (Looper.myLooper() == Looper.getMainLooper()) {
            for (l in listeners) {
                l(key)
            }
        } else {
            mainHandler.post {
                for (l in listeners) {
                    l(key)
                }
            }
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
    }

    fun addChangeListener(listener: (String?) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    override fun hasKey(key: String): Boolean =
        prefs.contains(key) || prefs.contains("$BYTES_PREFIX$key")

    override fun getString(key: String): String? =
        try {
            prefs.getString(key, null)
        } catch (_: ClassCastException) {
            null
        }

    override fun setString(key: String, value: String?) {
        val (k, v) = if (value != null && value.startsWith("navi.") && !key.startsWith("navi.")) {
            value to key
        } else {
            key to value
        }
        prefs.edit().apply {
            if (v == null) remove(k) else putString(k, v)
        }.apply()
    }

    override fun getBoolean(key: String, default: Boolean): Boolean =
        try {
            if (!prefs.contains(key)) default else prefs.getBoolean(key, default)
        } catch (_: ClassCastException) {
            default
        }

    override fun setBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun getInt(key: String, default: Int): Int =
        try {
            if (!prefs.contains(key)) default else prefs.getInt(key, default)
        } catch (_: ClassCastException) {
            default
        }

    override fun setInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
        if (key == NaviSettingsKey.USER_MEMORY_COUNTER &&
            getBoolean(NaviSettingsKey.CLOUD_AUTO_BACKUP, true)
        ) {
            notifyBackupManager()
        }
    }

    override fun getDouble(key: String, default: Double): Double {
        if (!prefs.contains(key)) return default
        return try {
            java.lang.Double.longBitsToDouble(prefs.getLong(key, java.lang.Double.doubleToRawLongBits(default)))
        } catch (_: ClassCastException) {
            try {
                prefs.getFloat(key, default.toFloat()).toDouble()
            } catch (_: ClassCastException) {
                default
            }
        }
    }

    override fun setDouble(key: String, value: Double) {
        prefs.edit().putLong(key, java.lang.Double.doubleToRawLongBits(value)).apply()
    }

    override fun getBytes(key: String): ByteArray? {
        val encoded = getString("$BYTES_PREFIX$key") ?: return null
        return try {
            Base64.getDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    override fun setBytes(key: String, value: ByteArray?) {
        if (value == null) {
            prefs.edit().remove("$BYTES_PREFIX$key").apply()
        } else {
            val encoded = Base64.getEncoder().encodeToString(value)
            prefs.edit().putString("$BYTES_PREFIX$key", encoded).apply()
            if (key == UserMemoryStore.CLOUD_STORAGE_KEY || key == UserMemoryStore.STORAGE_KEY) {
                notifyBackupManager()
            }
        }
    }

    override fun remove(key: String) {
        prefs.edit()
            .remove(key)
            .remove("$BYTES_PREFIX$key")
            .apply()
    }

    override fun allKeys(): Set<String> =
        prefs.all.keys.map { it.removePrefix(BYTES_PREFIX) }.toSet()

    private fun notifyBackupManager() {
        try {
            BackupManager.dataChanged(appContext.packageName)
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val PREFS_NAME = "org.noadiah.navi.open.preferences"
        private const val BYTES_PREFIX = "__bytes__:"
    }
}
