package com.ivy.data.db.dao.write

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import com.ivy.data.db.entity.DailyStatementRunEntity

@Dao
interface WriteDailyStatementRunDao {
    /**
     * Inserts only the first generation marker for a date/time-zone pair.
     * The composite primary key makes concurrent generation attempts safe.
     *
     * @return row ID, or -1 when a marker already exists.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(value: DailyStatementRunEntity): Long
}
