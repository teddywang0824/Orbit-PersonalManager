package com.orbit.personalmanager.data

/**
 * Database v8 only adds columns and a table (ADR 0014): an optional deadline, the last-modified time, the
 * deadline reminder lead and recommendation exposures. Existing rows keep every value; the new columns
 * stay NULL, and updated_at is never backfilled from created_at. Plain SQL so a JVM test can run it.
 */
internal object SchemaV8 {
    val migrationFrom7: List<String> = listOf(
        "ALTER TABLE intentions ADD COLUMN deadline_date TEXT",
        "ALTER TABLE intentions ADD COLUMN updated_at INTEGER",
        "ALTER TABLE intention_policies ADD COLUMN deadline_reminder_days INTEGER",
        """
        CREATE TABLE recommendation_exposures (
            intention_id INTEGER NOT NULL,
            local_date TEXT NOT NULL,
            shown_at INTEGER NOT NULL,
            PRIMARY KEY (intention_id, local_date),
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
        """.trimIndent(),
        "CREATE INDEX index_recommendation_exposures_local_date ON recommendation_exposures(local_date)",
    )
}
