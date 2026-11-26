package org.noadiah.navi.open.core

import java.io.Closeable
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import org.sqlite.SQLiteConfig

/**
 * 極簡只讀 SQLite 封裝。
 * 在 JVM 測試與 CLI 中使用 `sqlite-jdbc`；在 Android 執行時可注入 `AndroidSQLiteDatabase`（直接封裝 `android.database.sqlite.SQLiteDatabase`）。
 */
interface SQLiteDatabase : Closeable {
    sealed class Value {
        data class Text(val value: String) : Value()
        data class IntVal(val value: Int) : Value()
    }

    interface Row {
        fun string(index: Int): String
        fun optionalString(index: Int): String?
        fun int(index: Int): Int
    }

    fun query(sql: String, params: List<Value> = emptyList(), body: (Row) -> Unit)

    /** 釋放 SQLite 內部可回收的頁快取與暫存記憶體（於鍵盤收起或系統記憶體吃緊時呼叫）。 */
    fun releaseMemory() {}

    companion object {
        /** 與 iOS `SQLiteDatabase.swift` 一致的連線參數：記憶體映射、記憶體暫存與 2MB 頁快取預算。 */
        val PRAGMAS: List<String> = listOf(
            "PRAGMA mmap_size = 67108864",
            "PRAGMA temp_store = MEMORY",
            "PRAGMA cache_size = -2048"
        )

        @Volatile
        var factory: (File) -> SQLiteDatabase = { file -> JdbcSQLiteDatabase(file) }

        fun openReadOnly(file: File): SQLiteDatabase = factory(file)
    }
}

class JdbcSQLiteDatabase(file: File) : SQLiteDatabase {
    private val connection: Connection
    private val statements = mutableMapOf<String, PreparedStatement>()

    init {
        val config = SQLiteConfig()
        config.setReadOnly(true)
        connection = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}", config.toProperties())
        try {
            connection.createStatement().use { st ->
                for (pragma in SQLiteDatabase.PRAGMAS) {
                    try {
                        st.execute(pragma)
                    } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}
    }

    override fun query(
        sql: String,
        params: List<SQLiteDatabase.Value>,
        body: (SQLiteDatabase.Row) -> Unit
    ) {
        val stmt = statements.getOrPut(sql) { connection.prepareStatement(sql) }
        try {
            stmt.clearParameters()
            for ((i, p) in params.withIndex()) {
                val idx = i + 1
                when (p) {
                    is SQLiteDatabase.Value.Text -> stmt.setString(idx, p.value)
                    is SQLiteDatabase.Value.IntVal -> stmt.setInt(idx, p.value)
                }
            }
            stmt.executeQuery().use { rs ->
                val row = JdbcRow(rs)
                while (rs.next()) {
                    body(row)
                }
            }
        } finally {
            stmt.clearParameters()
        }
    }

    override fun releaseMemory() {
        try {
            connection.createStatement().use { st ->
                st.execute("PRAGMA shrink_memory")
            }
        } catch (_: Throwable) {}
    }

    override fun close() {
        for (stmt in statements.values) {
            try {
                stmt.close()
            } catch (_: Throwable) {}
        }
        statements.clear()
        try {
            connection.close()
        } catch (_: Throwable) {}
    }

    private class JdbcRow(private val rs: ResultSet) : SQLiteDatabase.Row {
        override fun string(index: Int): String = rs.getString(index + 1) ?: ""
        override fun optionalString(index: Int): String? = rs.getString(index + 1)
        override fun int(index: Int): Int = rs.getInt(index + 1)
    }
}
