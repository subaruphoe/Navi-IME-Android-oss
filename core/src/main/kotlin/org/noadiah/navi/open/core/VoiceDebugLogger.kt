package org.noadiah.navi.open.core

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * 輕量線程安全語音輸入除錯日誌工具，將檔案持久化於 `NaviVoiceModel/voice_debug.log`。
 */
object VoiceDebugLogger {
    private val lock = ReentrantLock()
    private const val MAX_LOG_BYTES = 64 * 1024
    private val dateFormatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private fun logFile(): File {
        val dir = File(NaviSettingsStore.appSupportDirectory, "NaviVoiceModel")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "voice_debug.log")
    }

    fun log(tag: String, message: String) {
        lock.withLock {
            try {
                val file = logFile()
                val timeStr = dateFormatter.format(Date())
                val line = "[$timeStr][$tag] $message\n"
                if (file.exists() && file.length() > MAX_LOG_BYTES) {
                    val existing = file.readText(Charsets.UTF_8)
                    val trimmed = existing.takeLast(MAX_LOG_BYTES / 2)
                    file.writeText(trimmed + line, Charsets.UTF_8)
                } else {
                    file.appendText(line, Charsets.UTF_8)
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun readLog(): String = lock.withLock {
        try {
            val file = logFile()
            if (!file.exists()) return "（暫無語音日誌）"
            val text = file.readText(Charsets.UTF_8)
            text.ifBlank { "（暫無語音日誌）" }
        } catch (t: Throwable) {
            "讀取失敗：${t.message}"
        }
    }

    fun clear() {
        lock.withLock {
            try {
                val file = logFile()
                if (file.exists()) {
                    file.writeText("", Charsets.UTF_8)
                }
            } catch (_: Throwable) {
            }
        }
    }
}
