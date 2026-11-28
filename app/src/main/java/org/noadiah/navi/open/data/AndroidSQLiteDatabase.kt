package org.noadiah.navi.open.data

import android.database.sqlite.SQLiteDatabase as PlatformSQLiteDatabase
import org.noadiah.navi.open.core.SQLiteDatabase
import java.io.File

/**
 * 使用 Android 原生 `android.database.sqlite.SQLiteDatabase` 實作詞庫唯讀查詢介面。
 * 開啟連線時套用 `SQLiteDatabase.PRAGMAS`（64MB `mmap`、2MB 頁快取限額），並在收到記憶體警告或鍵盤收起時支援 `releaseMemory()`。
 */
class AndroidSQLiteDatabase(file: File) : SQLiteDatabase {
    private val db: PlatformSQLiteDatabase = PlatformSQLiteDatabase.openDatabase(
        file.absolutePath,
        null,
        PlatformSQLiteDatabase.OPEN_READONLY or PlatformSQLiteDatabase.NO_LOCALIZED_COLLATORS
    )

    init {
        for (pragma in SQLiteDatabase.PRAGMAS) {
            try {
                db.rawQuery(pragma, null).use { it.moveToFirst() }
            } catch (_: Throwable) {
            }
        }
    }

    override fun query(
        sql: String,
        params: List<SQLiteDatabase.Value>,
        body: (SQLiteDatabase.Row) -> Unit
    ) {
        val cursorFactory = PlatformSQLiteDatabase.CursorFactory { _, masterQuery, editTable, query ->
            for ((i, p) in params.withIndex()) {
                val idx = i + 1
                when (p) {
                    is SQLiteDatabase.Value.Text -> query.bindString(idx, p.value)
                    is SQLiteDatabase.Value.IntVal -> query.bindLong(idx, p.value.toLong())
                    is SQLiteDatabase.Value.Int64Val -> query.bindLong(idx, p.value)
                }
            }
            android.database.sqlite.SQLiteCursor(masterQuery, editTable, query)
        }

        db.rawQueryWithFactory(cursorFactory, sql, null, "").use { cursor ->
            val row = object : SQLiteDatabase.Row {
                override fun string(index: Int): String =
                    if (cursor.isNull(index)) "" else (cursor.getString(index) ?: "")

                override fun optionalString(index: Int): String? =
                    if (cursor.isNull(index)) null else cursor.getString(index)

                override fun int(index: Int): Int =
                    if (cursor.isNull(index)) 0 else cursor.getInt(index)

                override fun optionalInt(index: Int): Int? =
                    if (cursor.isNull(index)) null else cursor.getInt(index)

                override fun decodeSyllables(index: Int, vocab: List<String>): Pair<String, Int> {
                    if (cursor.isNull(index)) return "" to 0
                    val bytes = cursor.getBlob(index) ?: return "" to 0
                    val sylCount = bytes.size ushr 1
                    if (sylCount <= 0) return "" to 0
                    if (sylCount == 1) {
                        val id = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
                        return (if (id in vocab.indices) vocab[id] else "") to 1
                    }
                    val sb = StringBuilder(sylCount * 4)
                    for (idx in 0 until sylCount) {
                        if (idx > 0) sb.append(' ')
                        val id = ((bytes[idx * 2].toInt() and 0xFF) shl 8) or (bytes[idx * 2 + 1].toInt() and 0xFF)
                        if (id in vocab.indices) {
                            sb.append(vocab[id])
                        }
                    }
                    return sb.toString() to sylCount
                }
            }
            while (cursor.moveToNext()) {
                body(row)
            }
        }
    }

    override fun releaseMemory() {
        try {
            db.rawQuery("PRAGMA shrink_memory", null).use { it.moveToFirst() }
        } catch (_: Throwable) {
        }
        try {
            PlatformSQLiteDatabase.releaseMemory()
        } catch (_: Throwable) {
        }
    }

    override fun close() {
        try {
            db.close()
        } catch (_: Throwable) {
        }
    }
}
