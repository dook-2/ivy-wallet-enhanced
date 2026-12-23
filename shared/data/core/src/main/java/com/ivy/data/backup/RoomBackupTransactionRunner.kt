package com.ivy.data.backup

import androidx.room.withTransaction
import com.ivy.data.db.IvyRoomDatabase
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject

class RoomBackupTransactionRunner @Inject constructor(
    private val database: IvyRoomDatabase,
) : BackupTransactionRunner {
    override suspend fun runInTransaction(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) {
        database.withTransaction {
            coroutineScope {
                block()
            }
        }
    }
}
