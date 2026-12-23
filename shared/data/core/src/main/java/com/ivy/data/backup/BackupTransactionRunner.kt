package com.ivy.data.backup

import kotlinx.coroutines.CoroutineScope

/**
 * Transaction boundary for importing a complete backup.
 * The supplied scope must inherit the transaction context so child DAO
 * operations launched with async remain inside the same database transaction.
 */
fun interface BackupTransactionRunner {
    suspend fun runInTransaction(block: suspend CoroutineScope.() -> Unit)
}
