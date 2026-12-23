package com.ivy.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

private const val FROM_VERSION = 130
private const val TO_VERSION = 131

class Migration130to131_DailyStatementRuns : Migration(FROM_VERSION, TO_VERSION) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS daily_statement_runs (
                statementDate TEXT NOT NULL,
                zoneId TEXT NOT NULL,
                generatedAtEpochMillis INTEGER NOT NULL,
                PRIMARY KEY(statementDate, zoneId)
            )
            """.trimIndent()
        )
    }
}
