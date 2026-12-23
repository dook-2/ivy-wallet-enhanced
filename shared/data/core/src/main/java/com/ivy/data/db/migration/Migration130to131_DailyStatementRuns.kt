package com.ivy.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Migration130to131_DailyStatementRuns : Migration(130, 131) {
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
