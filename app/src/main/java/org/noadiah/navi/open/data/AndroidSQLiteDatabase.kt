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
        val selectionArgs = params.map {
            when (it) {
                is SQLiteDatabase.Value.Text -> it.value
                is SQLiteDatabase.Value.IntVal -> it.value.toString()
            }
        }.toTypedArray()

        db.rawQuery(sql, selectionArgs).use { cursor ->
            val row = object : SQLiteDatabase.Row {
                override fun string(index: Int): String =
                    if (cursor.isNull(index)) "" else (cursor.getString(index) ?: "")

                override fun optionalString(index: Int): String? =
                    if (cursor.isNull(index)) null else cursor.getString(index)

                override fun int(index: Int): Int =
                    if (cursor.isNull(index)) 0 else cursor.getInt(index)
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
