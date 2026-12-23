package com.ivy.data.db.dao.read

import androidx.room.Dao
import androidx.room.Query
import com.ivy.data.db.entity.DailyStatementRunEntity

@Dao
interface DailyStatementRunDao {
    @Query(
        "SELECT * FROM daily_statement_runs " +
            "WHERE statementDate = :statementDate AND zoneId = :zoneId LIMIT 1"
    )
    suspend fun findByDateAndZone(
        statementDate: String,
        zoneId: String
    ): DailyStatementRunEntity?

    @Query("SELECT * FROM daily_statement_runs ORDER BY statementDate DESC, generatedAtEpochMillis DESC")
    suspend fun findAll(): List<DailyStatementRunEntity>
}
