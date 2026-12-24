package com.ivy.domain.statement

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Calculates the next local wall-clock generation time.
 *
 * DST gaps are resolved by java.time by moving the local time forward by the
 * gap. During an overlap, the earlier valid offset is selected, so generation
 * occurs at most once per local calendar date.
 */
object DailyStatementSchedule {
    fun nextOccurrence(
        after: Instant,
        zoneId: ZoneId,
        localTime: LocalTime = LocalTime.of(DEFAULT_GENERATION_HOUR, DEFAULT_GENERATION_MINUTE),
    ): Instant {
        val localDate = after.atZone(zoneId).toLocalDate()
        val todayOccurrence = localDate.atTime(localTime).atZone(zoneId).toInstant()
        return if (todayOccurrence.isAfter(after)) {
            todayOccurrence
        } else {
            localDate.plusDays(1).atTime(localTime).atZone(zoneId).toInstant()
        }
    }

    /**
     * Returns missing local dates through [through]. With no existing markers,
     * only [through] is generated, avoiding fabricated pre-install history.
     * Once a first marker exists, gaps after it are backfilled even if a later
     * date was generated manually or out of order.
     */
    fun missingDatesThrough(
        through: LocalDate,
        generatedDates: Set<LocalDate>,
    ): List<LocalDate> {
        val firstDate = generatedDates.minOrNull() ?: through
        if (firstDate.isAfter(through)) return emptyList()

        return generateSequence(firstDate) { it.plusDays(1) }
            .takeWhile { !it.isAfter(through) }
            .filterNot { it in generatedDates }
            .toList()
    }

    private const val DEFAULT_GENERATION_HOUR = 0
    private const val DEFAULT_GENERATION_MINUTE = 5
}
