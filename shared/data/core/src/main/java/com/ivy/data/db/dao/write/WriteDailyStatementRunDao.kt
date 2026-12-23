package com.ivy.data.db.dao.write

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.ivy.data.db.entity.DailyStatementRunEntity

@Dao
interface WriteDailyStatementRunDao {
    /** Upsert makes generation idempotent for a date/time-zone pair. */
    @Upsert
    suspend fun save(value: DailyStatementRunEntity)

    @Query(
        "DELETE FROM daily_statement_runs " +
            "WHERE statementDate = :statementDate AND zoneId = :zoneId"
    )
    suspend fun deleteByDateAndZone(
        statementDate: String,
        zoneId: String
    )
}
