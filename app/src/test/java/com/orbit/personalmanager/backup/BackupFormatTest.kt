package com.orbit.personalmanager.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic data only. Covers DAT-02 and T31: a valid backup round-trips; anything else is refused before writing. */
class BackupFormatTest {
    private val columns = mapOf(
        "intentions" to setOf("id", "title", "created_at", "status", "description", "tags", "related_ids", "outcome", "completed_at"),
        "intention_policies" to setOf("intention_id", "tracking_mode", "recommendation_importance"),
        "daily_policy_versions" to setOf("intention_id", "effective_date"),
        "today_memberships" to setOf("intention_id", "local_date"),
        "daily_snapshots" to setOf("intention_id", "local_date", "disposition"),
        "daily_decisions" to setOf("id", "intention_id", "local_date", "to_disposition"),
        "activity_sessions" to setOf("id", "intention_id", "title", "local_date", "duration_seconds", "note"),
        "reminder_activations" to setOf("intention_id", "kind"),
        "reminder_day_states" to setOf("intention_id", "local_date"),
        "reminder_deliveries" to setOf("id", "intention_id", "occurrence_key"),
        "recommendation_feedback" to setOf("id", "intention_id", "action"),
        "recommendation_exposures" to setOf("intention_id", "local_date", "shown_at"),
    )

    private fun intention(id: Long, related: String = "[]") = linkedMapOf<String, Any?>(
        "id" to id, "title" to "閱讀 $id", "created_at" to 1_765_000_000_000L, "status" to "ACTIVE",
        "description" to "第一行\n\"引號\"", "tags" to "[\"學習\"]", "related_ids" to related, "outcome" to "", "completed_at" to null,
    )

    private fun document(
        tables: Map<String, List<Map<String, Any?>>> = mapOf(
            "intentions" to listOf(intention(1, "[2]"), intention(2)),
            "daily_snapshots" to listOf(mapOf("intention_id" to 1L, "local_date" to "2026-12-15", "disposition" to "SKIPPED")),
            "daily_decisions" to listOf(mapOf("id" to 3L, "intention_id" to 1L, "local_date" to "2026-12-15", "to_disposition" to "SKIPPED")),
            "activity_sessions" to listOf(
                mapOf("id" to 10L, "intention_id" to 1L, "title" to "閱讀", "local_date" to "2026-12-15", "duration_seconds" to 1500L, "note" to ""),
                mapOf("id" to 11L, "intention_id" to null, "title" to "散步", "local_date" to "2026-12-15", "duration_seconds" to null, "note" to "時長未知"),
            ),
        ),
        schema: Int = 7,
    ) = BackupDocument(
        version = 1, schema = schema, exportedAtMillis = 1_765_800_000_000L, zoneId = "Asia/Taipei", appVersion = "1.0.0",
        tables = tables,
        preferences = mapOf(
            "appearance" to mapOf("theme" to BackupPreference(PreferenceType.STRING, "DARK")),
            "orbit_settings" to mapOf("day_start_minutes" to BackupPreference(PreferenceType.INT, 180)),
            "tags" to mapOf("catalog" to BackupPreference(PreferenceType.STRING_SET, setOf("學習", "運動"))),
        ),
    )

    private fun decode(text: String, schema: Int = 7) = BackupFormat.decode(text, schema, columns)

    @Test
    fun restoreResetsSettingsFilesTheBackupLeftOut() {
        val restored = BackupFormat.restoredPreferences(document())
        assertEquals(BackupFormat.PREFERENCES.keys, restored.keys)
        assertEquals(emptyMap<String, BackupPreference>(), restored["reminder_settings"])
        assertEquals(mapOf("day_start_minutes" to BackupPreference(PreferenceType.INT, 180)), restored["orbit_settings"])
        assertEquals(document().preferences["tags"], restored["tags"])
    }

    @Test
    fun roundTripKeepsRowsSettingsAndUnknownDurations() {
        val original = document()
        val restored = decode(BackupFormat.encode(original))
        assertEquals(original.tables, restored.tables)
        assertEquals(original.preferences, restored.preferences)
        assertEquals(original.exportedAtMillis, restored.exportedAtMillis)
        assertNull(restored.tables.getValue("activity_sessions")[1]["duration_seconds"])
        assertEquals(2, restored.rowCount("activity_sessions"))
    }

    @Test
    fun olderDatabaseVersionIsAcceptedAndNewerIsRefused() {
        assertEquals(6, decode(BackupFormat.encode(document(schema = 6))).schema)
        val newer = assertThrows(BackupFormatException::class.java) { decode(BackupFormat.encode(document(schema = 8))) }
        assertTrue(newer.newer)
        val newerFormat = BackupFormat.encode(document()).replace("\"version\":1", "\"version\":2")
        assertTrue(assertThrows(BackupFormatException::class.java) { decode(newerFormat) }.newer)
    }

    @Test
    fun brokenOrForeignFilesAreRefused() {
        val valid = BackupFormat.encode(document())
        listOf(
            "",
            "not json",
            valid.dropLast(1),
            "{\"format\":\"other\",\"version\":1}",
            "[]",
            valid.replace("\"intentions\":", "\"intentions_x\":"),
            valid.replace("\"title\":\"閱讀 1\"", "\"title\":\"閱讀 1\",\"surprise\":1"),
        ).forEach { text ->
            assertThrows(text.take(40), BackupFormatException::class.java) { decode(text) }
        }
    }

    @Test
    fun referencesToMissingItemsAreRefused() {
        fun refused(tables: Map<String, List<Map<String, Any?>>>) =
            assertThrows(BackupFormatException::class.java) { decode(BackupFormat.encode(document(tables))) }
        refused(mapOf("intentions" to listOf(intention(1, "[9]"))))
        refused(mapOf("intentions" to listOf(intention(1), intention(1))))
        refused(mapOf(
            "intentions" to listOf(intention(1)),
            "today_memberships" to listOf(mapOf("intention_id" to 5L, "local_date" to "2026-12-15")),
        ))
        refused(mapOf(
            "intentions" to listOf(intention(1)),
            "daily_decisions" to listOf(mapOf("id" to 1L, "intention_id" to 1L, "local_date" to "2026-12-15", "to_disposition" to "SKIPPED")),
        ))
        refused(mapOf(
            "intentions" to listOf(intention(1)),
            "activity_sessions" to listOf(mapOf("id" to 1L, "intention_id" to 1L, "title" to "x", "local_date" to "2026-12-15",
                "duration_seconds" to -5L, "note" to "")),
        ))
    }

    @Test
    fun aVersion7BackupStillReadsAfterTheVersion8Columns() {
        // A v7 file has no deadline, updated_at, deadline reminder or exposure data; restore leaves those NULL.
        val v8 = columns + mapOf(
            "intentions" to columns.getValue("intentions") + setOf("deadline_date", "updated_at"),
            "intention_policies" to columns.getValue("intention_policies") + "deadline_reminder_days",
        )
        val restored = BackupFormat.decode(BackupFormat.encode(document(schema = 7)), 8, v8)
        assertEquals(7, restored.schema)
        assertEquals(0, restored.rowCount("recommendation_exposures"))
        assertTrue("deadline_date" !in restored.tables.getValue("intentions")[0])
    }

    @Test
    fun exposuresMustBelongToAnItem() {
        val tables = mapOf(
            "intentions" to listOf(intention(1)),
            "recommendation_exposures" to listOf(mapOf("intention_id" to 2L, "local_date" to "2026-12-15", "shown_at" to 1L)),
        )
        assertThrows(BackupFormatException::class.java) { decode(BackupFormat.encode(document(tables))) }
    }

    @Test
    fun unknownSettingsAreSkippedButWrongTypesAreRefused() {
        val text = BackupFormat.encode(document()).replace(
            "\"preferences\":{",
            "\"preferences\":{\"future_file\":{\"x\":{\"type\":\"int\",\"value\":1}},",
        )
        assertEquals(setOf("appearance", "orbit_settings", "tags"), decode(text).preferences.keys)
        val wrong = BackupFormat.encode(document()).replace("\"type\":\"int\",\"value\":180", "\"type\":\"int\",\"value\":\"180\"")
        assertThrows(BackupFormatException::class.java) { decode(wrong) }
    }
}
