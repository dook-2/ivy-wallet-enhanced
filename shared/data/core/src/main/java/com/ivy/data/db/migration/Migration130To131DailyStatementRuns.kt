package com.ivy.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

private const val FromVersion = 130
private const val ToVersion = 131

class Migration130To131DailyStatementRuns : Migration(FromVersion, ToVersion) {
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
