package com.orbit.personalmanager.backup

/**
 * Orbit's backup file (DAT-02, T31). It is a dump of the user's own tables, row by row, plus the few
 * settings kept outside the database. Columns are named as in the database and values keep their stored
 * form (epoch milliseconds, ISO dates, enum names, JSON lists), so nothing is converted or rounded and a
 * column added later is carried over without changing the format. An unknown duration stays null.
 */
internal data class BackupDocument(
    val version: Int,
    val schema: Int,
    val exportedAtMillis: Long,
    val zoneId: String,
    val appVersion: String,
    val tables: Map<String, List<Map<String, Any?>>>,
    val preferences: Map<String, Map<String, BackupPreference>>,
) {
    fun rowCount(table: String): Int = tables[table]?.size ?: 0
}

/** One stored setting. [type] is the SharedPreferences type, so it is written back as the same type. */
internal data class BackupPreference(val type: PreferenceType, val value: Any)

internal enum class PreferenceType(val code: String) {
    BOOLEAN("boolean"), INT("int"), LONG("long"), STRING("string"), STRING_SET("stringSet");

    companion object {
        fun of(code: Any?): PreferenceType? = entries.find { it.code == code }
    }
}

internal object BackupFormat {
    const val FORMAT = "orbit-backup"
    const val VERSION = 1
    const val MAX_ROWS = 200_000
    const val MAX_BYTES = 64L * 1024 * 1024

    /**
     * The tables a backup holds, parents first, which is also the order rows are written back. The running
     * timer is left out: a backup is a record of saved data, and restoring is refused while a timer runs.
     */
    val TABLES = listOf(
        "intentions",
        "intention_policies",
        "daily_policy_versions",
        "today_memberships",
        "daily_snapshots",
        "daily_decisions",
        "activity_sessions",
        "reminder_activations",
        "reminder_day_states",
        "reminder_deliveries",
        "recommendation_feedback",
        "recommendation_exposures",
    )

    /** Settings kept outside the database: file → key → type. Anything else in a file is ignored on export. */
    val PREFERENCES: Map<String, Map<String, PreferenceType>> = mapOf(
        "appearance" to mapOf("theme" to PreferenceType.STRING),
        "orbit_settings" to mapOf(
            "day_start_minutes" to PreferenceType.INT,
            "intentions_compact" to PreferenceType.BOOLEAN,
        ),
        "reminder_settings" to mapOf(
            "quiet_start" to PreferenceType.INT,
            "quiet_end" to PreferenceType.INT,
            "daily_limit" to PreferenceType.INT,
            "cooldown_hours" to PreferenceType.INT,
        ),
        "tags" to mapOf("catalog" to PreferenceType.STRING_SET),
    )

    /**
     * The settings a restore writes: every known file, each with only [document]'s values for it. Export leaves out
     * files that held nothing, so a file missing from the backup means its defaults, not "keep the current values".
     */
    fun restoredPreferences(document: BackupDocument): Map<String, Map<String, BackupPreference>> =
        PREFERENCES.mapValues { (file, keys) -> document.preferences[file].orEmpty().filterKeys { it in keys } }

    /** Rows whose intention_id must name an item in the same backup; only activities may have none. */
    private val INTENTION_CHILDREN = TABLES - "intentions"
    private const val OPTIONAL_INTENTION_TABLE = "activity_sessions"

    fun encode(document: BackupDocument): String = BackupJson.write(linkedMapOf(
        "format" to FORMAT,
        "version" to document.version,
        "schema" to document.schema,
        "exportedAt" to document.exportedAtMillis,
        "zone" to document.zoneId,
        "app" to document.appVersion,
        "tables" to TABLES.filter { it in document.tables }.associateWith { document.tables.getValue(it) },
        "preferences" to document.preferences.mapValues { (_, values) ->
            values.mapValues { (_, preference) ->
                linkedMapOf(
                    "type" to preference.type.code,
                    "value" to ((preference.value as? Set<*>)?.map { it as String }?.sorted() ?: preference.value),
                )
            }
        },
    ))

    /**
     * Reads and checks a backup against the database it would replace. [schema] is the current database
     * version and [columns] its columns per table. Throws [BackupFormatException] with a short reason;
     * nothing has been written at that point.
     */
    fun decode(text: String, schema: Int, columns: Map<String, Set<String>>): BackupDocument {
        val root = BackupJson.read(text) as? Map<*, *> ?: fail("not an Orbit backup")
        if (root["format"] != FORMAT) fail("not an Orbit backup")
        val version = (root["version"] as? Long)?.toInt() ?: fail("missing format version")
        if (version > VERSION) throw BackupFormatException("made by a newer version of Orbit (format $version)", newer = true)
        if (version < 1) fail("unknown format version $version")
        val backupSchema = (root["schema"] as? Long)?.toInt() ?: fail("missing database version")
        if (backupSchema > schema) throw BackupFormatException("made by a newer version of Orbit (database $backupSchema)", newer = true)
        if (backupSchema < 1) fail("unknown database version $backupSchema")
        val exportedAt = root["exportedAt"] as? Long ?: fail("missing backup time")
        val zone = root["zone"] as? String ?: ""
        val app = root["app"] as? String ?: ""

        val rawTables = root["tables"] as? Map<*, *> ?: fail("missing tables")
        val tables = LinkedHashMap<String, List<Map<String, Any?>>>()
        var total = 0
        for ((name, rows) in rawTables) {
            if (name !in TABLES) fail("unknown table $name")
            name as String
            val known = columns[name] ?: fail("unknown table $name")
            val list = rows as? List<*> ?: fail("$name is not a list")
            total += list.size
            if (total > MAX_ROWS) fail("more than $MAX_ROWS rows")
            tables[name] = list.mapIndexed { index, row ->
                val map = row as? Map<*, *> ?: fail("$name row ${index + 1} is not an object")
                map.entries.associate { (column, value) ->
                    if (column !in known) fail("unknown column $name.$column")
                    column as String to scalar(value) { "$name.$column" }
                }
            }
        }
        val document = BackupDocument(version, backupSchema, exportedAt, zone, app, tables, preferences(root["preferences"]))
        checkReferences(document)
        return document
    }

    private fun scalar(value: Any?, where: () -> String): Any? = when (value) {
        null, is Long, is String -> value
        is Double -> value
        is Boolean -> if (value) 1L else 0L
        else -> fail("${where()} is not a single value")
    }

    private fun preferences(raw: Any?): Map<String, Map<String, BackupPreference>> {
        if (raw == null) return emptyMap()
        val files = raw as? Map<*, *> ?: fail("preferences are not an object")
        val result = LinkedHashMap<String, Map<String, BackupPreference>>()
        for ((file, values) in files) {
            // Settings this version does not know are skipped, not refused: they never affect stored data.
            val known = PREFERENCES[file] ?: continue
            val entries = values as? Map<*, *> ?: fail("preferences $file are not an object")
            result[file as String] = entries.entries.mapNotNull { (key, entry) ->
                val expected = known[key] ?: return@mapNotNull null
                val map = entry as? Map<*, *> ?: fail("preference $file.$key is not an object")
                if (PreferenceType.of(map["type"]) != expected) fail("preference $file.$key has the wrong type")
                key as String to BackupPreference(expected, preferenceValue(expected, map["value"]) { "$file.$key" })
            }.toMap()
        }
        return result
    }

    private fun preferenceValue(type: PreferenceType, value: Any?, where: () -> String): Any = when (type) {
        PreferenceType.BOOLEAN -> value as? Boolean
        PreferenceType.INT -> (value as? Long)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
        PreferenceType.LONG -> value as? Long
        PreferenceType.STRING -> value as? String
        PreferenceType.STRING_SET -> (value as? List<*>)?.map { it as? String ?: fail("preference ${where()} is not text") }?.toSet()
    } ?: fail("preference ${where()} has the wrong value")

    /** Every reference inside the backup points at a row in the same backup, before any row is written. */
    private fun checkReferences(document: BackupDocument) {
        val intentions = document.tables["intentions"].orEmpty()
        val ids = HashSet<Long>()
        intentions.forEachIndexed { index, row ->
            val id = row["id"] as? Long ?: fail("item ${index + 1} has no id")
            if (id <= 0 || !ids.add(id)) fail("item id $id is repeated or invalid")
            if ((row["title"] as? String).isNullOrBlank()) fail("item $id has no title")
        }
        intentions.forEach { row ->
            (row["tags"] as? String)?.let { listOf(it) { "item ${row["id"]} tags" } }
            (row["related_ids"] as? String)?.let { encoded ->
                listOf(encoded) { "item ${row["id"]} relations" }.forEach { related ->
                    if (related !is Long || related !in ids) fail("item ${row["id"]} is related to a missing item")
                }
            }
        }
        for (table in INTENTION_CHILDREN) {
            document.tables[table].orEmpty().forEachIndexed { index, row ->
                val owner = row["intention_id"]
                when {
                    owner == null && table == OPTIONAL_INTENTION_TABLE -> Unit
                    owner !is Long || owner !in ids -> fail("$table row ${index + 1} belongs to a missing item")
                }
            }
        }
        document.tables["activity_sessions"].orEmpty().forEachIndexed { index, row ->
            val duration = row["duration_seconds"]
            if (duration != null && (duration !is Long || duration < 0)) fail("activity ${index + 1} has an invalid duration")
        }
        val snapshots = document.tables["daily_snapshots"].orEmpty().map { it["intention_id"] to it["local_date"] }.toSet()
        document.tables["daily_decisions"].orEmpty().forEachIndexed { index, row ->
            if (row["intention_id"] to row["local_date"] !in snapshots) fail("daily decision ${index + 1} has no day row")
        }
    }

    private fun listOf(encoded: String, where: () -> String): List<Any?> =
        try {
            BackupJson.read(encoded) as? List<*>
        } catch (_: BackupFormatException) {
            null
        } ?: fail("${where()} are not a list")

    private fun fail(reason: String): Nothing = throw BackupFormatException(reason)
}
