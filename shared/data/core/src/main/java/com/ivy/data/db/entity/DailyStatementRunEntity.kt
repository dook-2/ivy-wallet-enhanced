package com.ivy.data.db.entity

import androidx.room.Entity

/**
 * Records that a daily statement was generated for a local calendar date and time zone.
 *
 * Financial totals are deliberately not stored here: they are recalculated from the
 * transaction ledger so edits, deletions, and backdated entries cannot leave stale totals.
 */
@Entity(
    tableName = "daily_statement_runs",
    primaryKeys = ["statementDate", "zoneId"]
)
data class DailyStatementRunEntity(
    /** ISO-8601 local date (yyyy-MM-dd). */
    val statementDate: String,
    /** IANA time-zone identifier used to define the reporting day. */
    val zoneId: String,
    /** Generation timestamp in epoch milliseconds. */
    val generatedAtEpochMillis: Long
)
