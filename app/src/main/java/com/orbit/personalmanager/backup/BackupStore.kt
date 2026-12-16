package com.orbit.personalmanager.backup

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.content.edit
import androidx.sqlite.db.SupportSQLiteDatabase
import com.orbit.personalmanager.data.IntentionDatabase
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.ZoneId

/** What a restore did. A refused or failed restore has not changed anything. */
internal enum class RestoreResult { RESTORED, TIMER_RUNNING }

/**
 * Reads and writes backup files for Settings → 資料 → 本地備份與恢復. Export reads every backed-up table
 * and setting. Restore replaces them in one database transaction: it is refused while a timer runs, a
 * copy of the current data is kept in app storage first, and any failure rolls everything back (T31).
 */
internal class BackupStore(private val context: Context, private val clock: Clock = Clock.systemDefaultZone()) {
    private val database get() = IntentionDatabase.get(context)

    fun export(): BackupDocument {
        val db = database.openHelper.readableDatabase
        val tables = BackupFormat.TABLES.associateWith { table -> db.rows(table) }
        val preferences = BackupFormat.PREFERENCES.mapValues { (file, keys) ->
            val stored = context.getSharedPreferences(file, Context.MODE_PRIVATE).all
            keys.mapNotNull { (key, type) -> stored[key]?.takeIf { type.holds(it) }?.let { key to BackupPreference(type, it) } }.toMap()
        }.filterValues { it.isNotEmpty() }
        return BackupDocument(
            version = BackupFormat.VERSION,
            schema = db.version,
            exportedAtMillis = clock.millis(),
            zoneId = ZoneId.systemDefault().id,
            appVersion = appVersion(),
            tables = tables,
            preferences = preferences,
        )
    }

    private fun appVersion(): String =
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        } catch (_: Exception) {
            ""
        }

    fun write(document: BackupDocument, uri: Uri) {
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("cannot open $uri")
        stream.bufferedWriter(Charsets.UTF_8).use { it.write(BackupFormat.encode(document)) }
    }

    /** Reads and checks a backup file. Throws [BackupFormatException] or [IOException]; nothing is written. */
    fun read(uri: Uri): BackupDocument {
        val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("cannot open $uri")
        val text = stream.use { input ->
            val bytes = input.readNBytesCompat(BackupFormat.MAX_BYTES + 1)
            if (bytes.size > BackupFormat.MAX_BYTES) throw BackupFormatException("file is too large")
            bytes.toString(Charsets.UTF_8)
        }
        val db = database.openHelper.readableDatabase
        return BackupFormat.decode(text, db.version, BackupFormat.TABLES.associateWith { db.columns(it) })
    }

    /** Intention IDs before a restore, so their reminders can be cancelled once it has committed. */
    fun currentIntentionIds(): List<Long> =
        database.openHelper.readableDatabase.query("SELECT id FROM intentions").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
        }

    fun timerRunning(): Boolean =
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM active_timer").use {
            it.moveToFirst() && it.getLong(0) > 0
        }

    /**
     * Replaces the backed-up tables with [document]'s rows, then its settings. Settings are written only
     * after the database has committed, so a failed restore leaves both untouched.
     */
    fun restore(document: BackupDocument): RestoreResult {
        if (timerRunning()) return RestoreResult.TIMER_RUNNING
        keepSafetyCopy()
        var refused = false
        database.runInTransaction {
            val db = database.openHelper.writableDatabase
            if (db.query("SELECT COUNT(*) FROM active_timer").use { it.moveToFirst() && it.getLong(0) > 0 }) {
                refused = true
                return@runInTransaction
            }
            BackupFormat.TABLES.asReversed().forEach { db.delete(it, null, null) }
            for (table in BackupFormat.TABLES) {
                document.tables[table].orEmpty().forEach { row -> db.insert(table, SQLiteDatabase.CONFLICT_ABORT, row.values()) }
            }
            db.query("PRAGMA foreign_key_check").use { if (it.moveToFirst()) throw BackupFormatException("broken reference in ${it.getString(0)}") }
        }
        if (refused) return RestoreResult.TIMER_RUNNING
        document.preferences.forEach { (file, values) ->
            val known = BackupFormat.PREFERENCES[file] ?: return@forEach
            context.getSharedPreferences(file, Context.MODE_PRIVATE).edit(commit = true) {
                known.keys.forEach { remove(it) }
                values.forEach { (key, preference) -> put(key, preference) }
            }
        }
        return RestoreResult.RESTORED
    }

    /** The current data, saved in app storage before a restore. The newest [SAFETY_COPIES] are kept. */
    private fun keepSafetyCopy() {
        val folder = File(context.filesDir, SAFETY_FOLDER).apply { mkdirs() }
        File(folder, "pre-restore-${clock.millis()}.json").writeText(BackupFormat.encode(export()), Charsets.UTF_8)
        folder.listFiles { file -> file.name.startsWith("pre-restore-") }.orEmpty()
            .sortedByDescending { it.name.removePrefix("pre-restore-").removeSuffix(".json").toLongOrNull() ?: 0L }
            .drop(SAFETY_COPIES).forEach { it.delete() }
    }

    private companion object {
        const val SAFETY_FOLDER = "backups"
        const val SAFETY_COPIES = 3
    }
}

private fun SupportSQLiteDatabase.rows(table: String): List<Map<String, Any?>> =
    query("SELECT * FROM `$table` ORDER BY rowid").use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(LinkedHashMap<String, Any?>().apply {
                    for (index in 0 until cursor.columnCount) put(cursor.getColumnName(index), cursor.value(index))
                })
            }
        }
    }

private fun Cursor.value(index: Int): Any? = when (getType(index)) {
    Cursor.FIELD_TYPE_NULL -> null
    Cursor.FIELD_TYPE_INTEGER -> getLong(index)
    Cursor.FIELD_TYPE_FLOAT -> getDouble(index)
    Cursor.FIELD_TYPE_STRING -> getString(index)
    else -> throw BackupFormatException("column ${getColumnName(index)} holds binary data")
}

private fun SupportSQLiteDatabase.columns(table: String): Set<String> =
    query("PRAGMA table_info(`$table`)").use { cursor ->
        val name = cursor.getColumnIndexOrThrow("name")
        buildSet { while (cursor.moveToNext()) add(cursor.getString(name)) }
    }

private fun Map<String, Any?>.values(): ContentValues = ContentValues(size).also { values ->
    forEach { (column, value) ->
        when (value) {
            null -> values.putNull(column)
            is Long -> values.put(column, value)
            is Double -> values.put(column, value)
            is String -> values.put(column, value)
            else -> throw BackupFormatException("column $column holds an unsupported value")
        }
    }
}

private fun PreferenceType.holds(value: Any): Boolean = when (this) {
    PreferenceType.BOOLEAN -> value is Boolean
    PreferenceType.INT -> value is Int
    PreferenceType.LONG -> value is Long
    PreferenceType.STRING -> value is String
    PreferenceType.STRING_SET -> value is Set<*>
}

private fun SharedPreferences.Editor.put(key: String, preference: BackupPreference) {
    when (preference.type) {
        PreferenceType.BOOLEAN -> putBoolean(key, preference.value as Boolean)
        PreferenceType.INT -> putInt(key, preference.value as Int)
        PreferenceType.LONG -> putLong(key, preference.value as Long)
        PreferenceType.STRING -> putString(key, preference.value as String)
        PreferenceType.STRING_SET -> putStringSet(key, (preference.value as Set<*>).map { it as String }.toSet())
    }
}

/** InputStream.readNBytes needs API 33; this reads at most [limit] bytes on every supported version. */
private fun java.io.InputStream.readNBytesCompat(limit: Long): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (total < limit) {
        val read = read(buffer, 0, minOf(buffer.size.toLong(), limit - total).toInt())
        if (read < 0) break
        out.write(buffer, 0, read)
        total += read
    }
    return out.toByteArray()
}
