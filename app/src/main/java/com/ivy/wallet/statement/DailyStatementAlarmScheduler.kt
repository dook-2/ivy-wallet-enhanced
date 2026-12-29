package com.ivy.wallet.statement

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.getSystemService
import com.ivy.data.datastore.DailyStatementSchedulePreferences
import com.ivy.domain.statement.DailyStatementSchedule
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DailyStatementAlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: DailyStatementSchedulePreferences,
) {
    suspend fun scheduleNext() {
        if (!preferences.isEnabled()) {
            cancel()
            return
        }
        val alarmManager = context.getSystemService<AlarmManager>() ?: return
        val zone = ZoneId.systemDefault()
        val next = DailyStatementSchedule.nextOccurrence(
            after = Instant.now(),
            zoneId = zone,
            localTime = preferences.generationTime(),
        )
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
        val intent = Intent(context, DailyStatementAlarmReceiver::class.java)
            .setAction(ACTION_GENERATE_STATEMENT)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_GENERATE_STATEMENT =
            "com.ivy.wallet.action.GENERATE_DAILY_STATEMENT"
        private const val REQUEST_CODE = 73105
    }
}
