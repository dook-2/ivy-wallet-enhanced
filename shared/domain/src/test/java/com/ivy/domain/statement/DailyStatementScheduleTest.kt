package com.ivy.domain.statement

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

class DailyStatementScheduleTest {

    @Test
    fun schedulesTodayWhenConfiguredTimeIsStillAhead() {
        val result = DailyStatementSchedule.nextOccurrence(
            after = Instant.parse("2026-12-23T00:00:00Z"),
            zoneId = ZoneId.of("Africa/Accra"),
            localTime = LocalTime.of(0, 5),
        )

        assertEquals(Instant.parse("2026-12-23T00:05:00Z"), result)
    }

    @Test
    fun schedulesTomorrowWhenConfiguredTimeHasPassed() {
        val result = DailyStatementSchedule.nextOccurrence(
            after = Instant.parse("2026-12-23T00:06:00Z"),
            zoneId = ZoneId.of("Africa/Accra"),
            localTime = LocalTime.of(0, 5),
        )

        assertEquals(Instant.parse("2026-12-24T00:05:00Z"), result)
    }

    @Test
    fun schedulesNextDayWhenCurrentInstantEqualsConfiguredTime() {
        val result = DailyStatementSchedule.nextOccurrence(
            after = Instant.parse("2026-12-23T00:05:00Z"),
            zoneId = ZoneId.of("Africa/Accra"),
            localTime = LocalTime.of(0, 5),
        )

        assertEquals(Instant.parse("2026-12-24T00:05:00Z"), result)
    }

    @Test
    fun resolvesNonexistentWallClockTimeAcrossDstGap() {
        val result = DailyStatementSchedule.nextOccurrence(
            after = Instant.parse("2026-03-08T06:00:00Z"),
            zoneId = ZoneId.of("America/New_York"),
            localTime = LocalTime.of(2, 30),
        )

        // 02:30 does not exist on this date; it resolves to 03:30 EDT.
        assertEquals(Instant.parse("2026-03-08T07:30:00Z"), result)
    }
}
