@file:Suppress("DataClassFunctions", "DataClassDefaultValues")

package com.ivy.domain.statement

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Calculates fixed wall-clock expense-reminder slots.
 *
 * Slots are anchored to [activeFrom] (for example 07:00, 10:00, ... 22:00),
 * never to the time of the previous reminder or transaction. The end time is
 * inclusive. Overnight windows are intentionally rejected; they should be
 * represented as two local-day windows to keep weekday semantics unambiguous.
 */
data class ExpenseReminderSchedule(
    val activeFrom: LocalTime = LocalTime.of(DEFAULT_START_HOUR, DEFAULT_START_MINUTE),
    val activeUntil: LocalTime = LocalTime.of(DEFAULT_END_HOUR, DEFAULT_END_MINUTE),
    val interval: Duration = Duration.ofHours(DEFAULT_INTERVAL_HOURS),
    val activeDays: Set<DayOfWeek> = DayOfWeek.values().toSet(),
) {
    init {
        require(!activeFrom.isAfter(activeUntil)) {
            "Expense reminder active hours must be within the same local day"
        }
        require(!interval.isZero && !interval.isNegative) {
            "Expense reminder interval must be positive"
        }
        require(activeDays.isNotEmpty()) {
            "At least one active weekday must be selected"
        }
    }

    fun occurrencesForDate(date: LocalDate, zoneId: ZoneId): List<Instant> {
        if (date.dayOfWeek !in activeDays) return emptyList()

        val occurrences = mutableListOf<Instant>()
        val end = date.atTime(activeUntil)
        var slot = date.atTime(activeFrom)
        while (!slot.isAfter(end)) {
            // java.time shifts nonexistent DST wall-clock times forward and
            // selects the earlier offset when a wall-clock time is ambiguous.
            val instant = slot.atZone(zoneId).toInstant()
            if (occurrences.lastOrNull() != instant) occurrences += instant
            // LocalDateTime deliberately prevents LocalTime wrapping at midnight.
            slot = slot.plus(interval)
        }
        return occurrences
    }

    fun isWithinActiveHours(instant: Instant, zoneId: ZoneId): Boolean {
        val local = instant.atZone(zoneId)
        return local.dayOfWeek in activeDays &&
            !local.toLocalTime().isBefore(activeFrom) &&
            !local.toLocalTime().isAfter(activeUntil)
    }

    fun nextOccurrence(
        after: Instant,
        zoneId: ZoneId,
        snoozedUntil: Instant? = null,
    ): Instant {
        val firstDate = after.atZone(zoneId).toLocalDate()
        var regularOccurrence: Instant? = null
        for (dayOffset in 0..MAX_LOOKAHEAD_DAYS) {
            val candidate = occurrencesForDate(firstDate.plusDays(dayOffset.toLong()), zoneId)
                .firstOrNull { it.isAfter(after) }
            if (candidate != null) {
                regularOccurrence = candidate
                break
            }
        }
        val regular = requireNotNull(regularOccurrence) {
            "Unable to calculate the next expense reminder occurrence"
        }
        val snooze = snoozedUntil?.takeIf {
            it.isAfter(after) && isWithinActiveHours(it, zoneId) && it.isBefore(regular)
        }
        return snooze ?: regular
    }

    companion object {
        const val DEFAULT_START_HOUR = 7
        const val DEFAULT_START_MINUTE = 0
        const val DEFAULT_END_HOUR = 22
        const val DEFAULT_END_MINUTE = 0
        const val DEFAULT_INTERVAL_HOURS = 3L
        private const val MAX_LOOKAHEAD_DAYS = 7
    }
}
