package com.ivy.wallet.statement

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.getSystemService
import com.ivy.data.datastore.ExpenseReminderPreferences
import com.ivy.domain.statement.ExpenseReminderSchedule
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExpenseReminderAlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: ExpenseReminderPreferences,
) {
    suspend fun scheduleNext() {
        val settings = preferences.getSettings()
        if (!settings.enabled || settings.paused) {
            cancel()
            return
        }

        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val schedule = ExpenseReminderSchedule(
            activeFrom = settings.activeFrom,
            activeUntil = settings.activeUntil,
            interval = Duration.ofHours(3),
            activeDays = settings.activeDays,
        )
        val nextRegular = schedule.nextOccurrence(now, zone)
        val nextSnooze = settings.snoozedUntil?.takeIf {
            it.isAfter(now) && schedule.isWithinActiveHours(it, zone)
        }
        val next = nextSnooze?.takeIf { it.isBefore(nextRegular) } ?: nextRegular

        val alarmManager = context.getSystemService<AlarmManager>() ?: return
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            next.toEpochMilli(),
            pendingIntent(),
        )
    }

    fun cancel() {
        context.getSystemService<AlarmManager>()?.cancel(pendingIntent())
    }

    private fun pendingIntent(): PendingIntent {
        val intent = Intent(context, ExpenseReminderAlarmReceiver::class.java)
            .setAction(ACTION_EXPENSE_REMINDER)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_EXPENSE_REMINDER =
            "com.ivy.wallet.action.EXPENSE_REMINDER"
        private const val REQUEST_CODE = 73106
    }
}
