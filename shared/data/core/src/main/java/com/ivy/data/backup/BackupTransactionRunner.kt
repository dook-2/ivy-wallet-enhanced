package com.ivy.data.backup

/**
 * Transaction boundary for importing a complete backup.
 * Keeping this abstraction separate lets JVM tests exercise import mapping
 * without requiring an Android Room runtime.
 */
fun interface BackupTransactionRunner {
    suspend fun runInTransaction(block: suspend () -> Unit)
}
