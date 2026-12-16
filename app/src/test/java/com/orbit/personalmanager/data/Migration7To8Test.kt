package com.orbit.personalmanager.data

import com.orbit.personalmanager.backup.BackupJson
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Builds a v7 database from Room's exported schema, fills it with synthetic rows, runs the v7→v8 SQL and
 * checks that every value survives, the new columns are NULL, and the result matches Room's v8 schema.
 */
class Migration7To8Test {
    private lateinit var db: Connection

    @Before
    fun openV7() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        db.exec("PRAGMA foreign_keys = ON")
        schema(7).entities().forEach { entity ->
            db.exec((entity["createSql"] as String).replace("\${TABLE_NAME}", entity["tableName"] as String))
            entity.indices().forEach { db.exec((it["createSql"] as String).replace("\${TABLE_NAME}", entity["tableName"] as String)) }
        }
        db.exec(
            """INSERT INTO intentions (id, title, created_at, status, description, tags, related_ids, outcome, completed_at) VALUES
               (1, '閱讀', 1765000000000, 'ACTIVE', '每天一點', '["學習"]', '[2]', '', NULL),
               (2, '散步', 1765000100000, 'COMPLETED', '', '[]', '[]', '走完了', 1765900000000)""",
        )
        db.exec(
            """INSERT INTO intention_policies (intention_id, tracking_mode, tracking_period, tracking_target, schedule_mode,
               schedule_weekdays, reminder_local_minute, reminder_weekdays, reminder_condition, recommendation_enabled,
               recommendation_importance) VALUES (1, 'DURATION', 'DAY', '30', 'DAILY', 127, 540, 127, 'NO_ACTIVITY', 1, 3)""",
        )
        db.exec("INSERT INTO today_memberships (intention_id, local_date) VALUES (1, '2026-12-15')")
        db.exec(
            """INSERT INTO activity_sessions (id, intention_id, title, local_date, zone_id, duration_seconds, segments, note, source, created_at)
               VALUES ('a1', 1, '閱讀', '2026-12-15', 'Asia/Taipei', NULL, '', '時長未知', 'MANUAL', 1765800000000),
                      ('a2', NULL, '午睡', '2026-12-15', 'Asia/Taipei', 1200, '', '', 'MANUAL', 1765800001000)""",
        )
    }

    @After
    fun close() = db.close()

    @Test
    fun existingRowsKeepEveryValueAndNewColumnsStayNull() {
        migrate()
        db.query("SELECT id, title, created_at, status, description, tags, related_ids, outcome, completed_at, deadline_date, updated_at FROM intentions ORDER BY id") {
            assertTrue(it.next())
            assertEquals(listOf<Any?>(1L, "閱讀", 1765000000000L, "ACTIVE", "每天一點", "[\"學習\"]", "[2]", "", null, null, null), it.row(11))
            assertTrue(it.next())
            assertEquals(listOf<Any?>(2L, "散步", 1765000100000L, "COMPLETED", "", "[]", "[]", "走完了", 1765900000000L, null, null), it.row(11))
        }
        db.query("SELECT recommendation_importance, reminder_local_minute, deadline_reminder_days FROM intention_policies") {
            assertTrue(it.next())
            assertEquals(listOf<Any?>(3L, 540L, null), it.row(3))
        }
        db.query("SELECT id, duration_seconds FROM activity_sessions ORDER BY id") {
            assertTrue(it.next()); assertEquals("a1", it.getString(1)); it.getLong(2); assertTrue(it.wasNull())
            assertTrue(it.next()); assertEquals(1200L, it.getLong(2))
        }
        assertEquals(1L, db.count("today_memberships"))
        assertEquals(0L, db.count("recommendation_exposures"))
        db.query("PRAGMA foreign_key_check") { assertTrue("foreign key problems", !it.next()) }
    }

    @Test
    fun migratedTablesMatchRoomsVersion8Schema() {
        migrate()
        val expected = schema(8).entities()
        assertEquals(expected.map { it["tableName"] }.toSet(), db.tables() - "sqlite_sequence")
        expected.forEach { entity ->
            val table = entity["tableName"] as String
            @Suppress("UNCHECKED_CAST")
            val fields = (entity["fields"] as List<Map<String, Any?>>).associate {
                it["columnName"] as String to (it["affinity"] as String to (it["notNull"] == true))
            }
            val actual = LinkedHashMap<String, Pair<String, Boolean>>()
            db.query("PRAGMA table_info(`$table`)") { while (it.next()) actual[it.getString("name")] = it.getString("type") to (it.getInt("notnull") == 1) }
            assertEquals(table, fields, actual)
            val indices = entity.indices().map { it["name"] }.toSet()
            val actualIndices = HashSet<String>()
            db.query("PRAGMA index_list(`$table`)") { while (it.next()) if (it.getString("origin") == "c") actualIndices += it.getString("name") }
            assertEquals(table, indices, actualIndices)
        }
    }

    @Test
    fun exposuresAreOnePerItemAndDayAndNeedAnItem() {
        migrate()
        db.exec("INSERT INTO recommendation_exposures (intention_id, local_date, shown_at) VALUES (1, '2026-12-16', 1)")
        assertThrows(SQLException::class.java) {
            db.exec("INSERT INTO recommendation_exposures (intention_id, local_date, shown_at) VALUES (1, '2026-12-16', 2)")
        }
        assertThrows(SQLException::class.java) {
            db.exec("INSERT INTO recommendation_exposures (intention_id, local_date, shown_at) VALUES (9, '2026-12-16', 2)")
        }
        assertThrows(SQLException::class.java) { db.exec("DELETE FROM intentions WHERE id = 1") }
        db.query("SELECT shown_at FROM recommendation_exposures") { assertTrue(it.next()); assertEquals(1L, it.getLong(1)) }
    }

    @Test
    fun updatedAtIsNotBackfilledFromCreatedAt() {
        migrate()
        db.query("SELECT COUNT(*) FROM intentions WHERE updated_at IS NOT NULL") { it.next(); assertEquals(0, it.getInt(1)) }
    }

    private fun migrate() = SchemaV8.migrationFrom7.forEach { db.exec(it) }

    private fun schema(version: Int): Map<*, *> {
        val file = File("schemas/com.orbit.personalmanager.data.IntentionDatabase/$version.json")
        return (BackupJson.read(file.readText(Charsets.UTF_8)) as Map<*, *>)["database"] as Map<*, *>
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<*, *>.entities() = this["entities"] as List<Map<String, Any?>>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.indices() = this["indices"] as? List<Map<String, Any?>> ?: emptyList()

    private fun Connection.exec(sql: String) = createStatement().use { it.execute(sql) }

    private fun <T> Connection.query(sql: String, read: (java.sql.ResultSet) -> T): T =
        createStatement().use { statement -> statement.executeQuery(sql).use(read) }

    private fun Connection.count(table: String) = query("SELECT COUNT(*) FROM $table") { it.next(); it.getLong(1) }

    private fun Connection.tables() = query("SELECT name FROM sqlite_master WHERE type = 'table'") {
        buildSet { while (it.next()) add(it.getString(1)) }
    }

    /** SQLite returns small integers as Int and large ones as Long; compare them all as Long. */
    private fun java.sql.ResultSet.row(columns: Int): List<Any?> = (1..columns).map { index ->
        when (val value = getObject(index)) {
            is Number -> value.toLong()
            else -> value
        }
    }
}
