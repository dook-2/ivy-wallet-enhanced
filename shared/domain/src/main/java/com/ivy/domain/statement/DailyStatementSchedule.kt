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
        localTime: LocalTime = LocalTime.of(0, 5),
    ): Instant {
        val localDate = after.atZone(zoneId).toLocalDate()
        val todayOccurrence = localDate.atTime(localTime).atZone(zoneId).toInstant()
        return if (todayOccurrence.isAfter(after)) {
            todayOccurrence
        } else {
            localDate.plusDays(1).atTime(localTime).atZone(zoneId).toInstant()
        }
    }
}
