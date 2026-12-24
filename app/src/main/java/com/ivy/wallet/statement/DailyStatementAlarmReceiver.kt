@file:Suppress("TooGenericExceptionCaught")

package com.ivy.wallet.statement

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ivy.data.datastore.DailyStatementSchedulePreferences
import com.ivy.domain.statement.CatchUpDailyStatementsUseCase
import com.ivy.domain.statement.GenerateDailyStatementUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@AndroidEntryPoint
class DailyStatementAlarmReceiver : BroadcastReceiver() {

    @Inject
    lateinit var scheduler: DailyStatementAlarmScheduler

    @Inject
    lateinit var generateDailyStatement: GenerateDailyStatementUseCase

    @Inject
    lateinit var catchUpDailyStatements: CatchUpDailyStatementsUseCase

    @Inject
    lateinit var notificationPublisher: DailyStatementNotificationPublisher

    @Inject
    lateinit var schedulePreferences: DailyStatementSchedulePreferences

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent?.action) {
                    DailyStatementAlarmScheduler.ACTION_GENERATE_STATEMENT -> {
                        if (!schedulePreferences.isEnabled()) return@launch
                        val zone = ZoneId.systemDefault()
                        catchUpDailyStatements()
                        val statementDate = LocalDate.now(zone).minusDays(1)
                        val statement = generateDailyStatement(
                            date = statementDate,
                            zoneId = zone,
                            generatedAt = Instant.now(),
                        )
                        notificationPublisher.publish(statement)
                    }
                    DailyStatementSchedulePreferences.ACTION_RESCHEDULE,
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        // The finally block recalculates the next alarm for these events.
                    }
                }
            } catch (exception: Exception) {
                // A failed generation is not recorded by the use case; the next
                // app launch or scheduled run can safely retry it.
                Timber.e(exception, "Daily statement alarm handling failed")
            } finally {
                try {
                    scheduler.scheduleNext()
                } catch (exception: Exception) {
                    Timber.e(exception, "Unable to reschedule daily statement alarm")
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
