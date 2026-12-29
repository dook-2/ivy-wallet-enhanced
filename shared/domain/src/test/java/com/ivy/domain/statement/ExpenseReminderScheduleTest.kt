@file:Suppress("Wrapping", "NoConsecutiveBlankLines")

package com.ivy.domain.statement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ExpenseReminderScheduleTest {

    private val accra = ZoneId.of("Africa/Accra")

    @Test
    fun createsFixedThreeHourSlotsIncludingActiveHoursEnd() {
        val schedule = ExpenseReminderSchedule()
        val slots = schedule.occurrencesForDate(LocalDate.parse("2026-12-23"), accra)

        assertEquals(
            listOf(
                "2026-12-23T07:00:00Z",
                "2026-12-23T10:00:00Z",
                "2026-12-23T13:00:00Z",
                "2026-12-23T16:00:00Z",
                "2026-12-23T19:00:00Z",
                "2026-12-23T22:00:00Z",
            ).map(Instant::parse),
            slots,
        )
    }

    @Test
    fun nextOccurrenceIsAnchoredToScheduleNotPreviousReminderTime() {
        val schedule = ExpenseReminderSchedule()
        val next = schedule.nextOccurrence(
            after = Instant.parse("2026-12-23T08:42:00Z"),
            zoneId = accra,
        )

        assertEquals(Instant.parse("2026-12-23T10:00:00Z"), next)
    }

    @Test
    fun usesSnoozeBeforeNextRegularSlotWithoutMovingTheFixedSchedule() {
        val schedule = ExpenseReminderSchedule()
        val next = schedule.nextOccurrence(
            after = Instant.parse("2026-12-23T08:00:00Z"),
            zoneId = accra,
            snoozedUntil = Instant.parse("2026-12-23T09:00:00Z"),
        )

        assertEquals(Instant.parse("2026-12-23T09:00:00Z"), next)
    }

    @Test
    fun ignoresSnoozeAfterNextRegularSlotOrOutsideActiveHours() {
        val schedule = ExpenseReminderSchedule()
        val after = Instant.parse("2026-12-23T08:00:00Z")
        assertEquals(
            Instant.parse("2026-12-23T10:00:00Z"),
            schedule.nextOccurrence(
                after = after,
                zoneId = accra,
                snoozedUntil = Instant.parse("2026-12-23T11:00:00Z"),
            ),
        )
        assertEquals(
            Instant.parse("2026-12-23T10:00:00Z"),
            schedule.nextOccurrence(
                after = after,
                zoneId = accra,
                snoozedUntil = Instant.parse("2026-12-23T23:00:00Z"),
            ),
        )
    }


    @Test
    fun snoozeAfterNextRegularSlotIsScheduledOnceThatSlotHasPassed() {
        val schedule = ExpenseReminderSchedule()
        val next = schedule.nextOccurrence(
            after = Instant.parse("2026-12-23T10:00:00Z"),
            zoneId = accra,
            snoozedUntil = Instant.parse("2026-12-23T11:00:00Z"),
        )

        assertEquals(Instant.parse("2026-12-23T11:00:00Z"), next)
    }

    @Test
    fun skipsInactiveWeekdays() {
        val schedule = ExpenseReminderSchedule(
            activeDays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY),
        )

        assertTrue(schedule.occurrencesForDate(LocalDate.parse("2026-12-24"), accra).isEmpty())
        assertEquals(
            6,
            schedule.occurrencesForDate(LocalDate.parse("2026-12-23"), accra).size,
        )
    }

    @Test
    fun supportsCustomIntervalAndRejectsOvernightWindow() {
        val schedule = ExpenseReminderSchedule(
            activeFrom = LocalTime.of(9, 0),
            activeUntil = LocalTime.of(15, 0),
            interval = Duration.ofHours(2),
        )

        assertEquals(
            4,
            schedule.occurrencesForDate(LocalDate.parse("2026-12-23"), accra).size,
        )
    }

    @Test
    fun identifiesSnoozeTimesOutsideActiveHours() {
        val schedule = ExpenseReminderSchedule()
        assertTrue(schedule.isWithinActiveHours(
            Instant.parse("2026-12-23T21:30:00Z"),
            accra,
        ))
        assertTrue(!schedule.isWithinActiveHours(
            Instant.parse("2026-12-23T22:30:00Z"),
            accra,
        ))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOvernightWindow() {
        ExpenseReminderSchedule(
            activeFrom = LocalTime.of(22, 0),
            activeUntil = LocalTime.of(7, 0),
        )
    }

    @Test
    fun resolvesDstGapWithoutDuplicateInstantSlots() {
        val schedule = ExpenseReminderSchedule(
            activeFrom = LocalTime.of(1, 30),
            activeUntil = LocalTime.of(3, 30),
            interval = Duration.ofHours(1),
        )
        val slots = schedule.occurrencesForDate(
            LocalDate.parse("2026-03-08"),
            ZoneId.of("America/New_York"),
        )

        assertEquals(2, slots.distinct().size)
        assertEquals(slots.distinct(), slots)
        assertEquals(Instant.parse("2026-03-08T06:30:00Z"), slots.first())
        assertEquals(Instant.parse("2026-03-08T07:30:00Z"), slots.last())
    }
}
