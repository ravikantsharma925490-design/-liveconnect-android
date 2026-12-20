package com.example.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log

/**
 * Persistent local SQLite database (liveconnect.db) matching the attached server/db.ts schema.
 * Auto-creates tables and runs idempotent column migrations without ever deleting existing data.
 */
class LiveConnectDatabaseHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        try {
            db.enableWriteAheadLogging()
        } catch (t: Throwable) {
            Log.w(TAG, "WAL mode enable skipped: ${t.message}")
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        applySchemaAndMigrations(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Non-destructive: preserve all existing user data and apply additive migrations.
        applySchemaAndMigrations(db)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) {
            applySchemaAndMigrations(db)
        }
    }

    private fun applySchemaAndMigrations(db: SQLiteDatabase) {
        db.beginTransaction()
        try {
            for (stmt in LiveConnectSchema.TABLE_STATEMENTS) {
                db.execSQL(stmt)
            }
            for ((table, column, definition) in LiveConnectSchema.COLUMN_MIGRATIONS) {
                ensureColumn(db, table, column, definition)
            }
            for (indexStmt in LiveConnectSchema.INDEX_STATEMENTS) {
                db.execSQL(indexStmt)
            }
            seedDefaultSettings(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun ensureColumn(db: SQLiteDatabase, table: String, column: String, definition: String) {
        var exists = false
        db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0 && cursor.getString(nameIdx) == column) {
                    exists = true
                    break
                }
            }
        }
        if (!exists) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
        }
    }

    private fun seedDefaultSettings(db: SQLiteDatabase) {
        val nowIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            .format(java.util.Date())
        val defaults = listOf(
            "maintenance_mode" to "false",
            "maintenance_message" to "LiveConnect is currently undergoing scheduled maintenance. Please check back shortly.",
            "warning_threshold" to "3",
            "warning_auto_action" to "suspend",
            "warning_suspend_days" to "7",
            "official_chat_moderators_enabled" to "false"
        )
        for ((key, value) in defaults) {
            db.execSQL(
                "INSERT OR IGNORE INTO app_settings (key, value, updated_by, updated_at) VALUES (?, ?, ?, ?)",
                arrayOf(key, value, "system", nowIso)
            )
        }
    }

    fun countUserTables(): Int {
        val db = readableDatabase
        db.rawQuery(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata')",
            null
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    fun isWalEnabled(): Boolean {
        return try {
            readableDatabase.isWriteAheadLoggingEnabled
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        const val DATABASE_NAME = "liveconnect.db"
        const val DATABASE_VERSION = 1
        private const val TAG = "LiveConnectDB"

        @Volatile
        private var instance: LiveConnectDatabaseHelper? = null

        fun getInstance(context: Context): LiveConnectDatabaseHelper {
            instance?.let { return it }
            synchronized(this) {
                instance?.let { return it }
                return LiveConnectDatabaseHelper(context.applicationContext).also { instance = it }
            }
        }
    }
}
