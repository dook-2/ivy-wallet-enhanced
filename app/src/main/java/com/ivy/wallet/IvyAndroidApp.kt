@file:Suppress("TooGenericExceptionCaught")

package com.ivy.wallet

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.ivy.base.legacy.appContext
import com.ivy.data.datastore.DailyStatementSchedulePreferences
import com.ivy.domain.statement.CatchUpDailyStatementsUseCase
import com.ivy.wallet.statement.ExpenseReminderAlarmScheduler
import com.ivy.wallet.statement.DailyStatementAlarmScheduler
import com.ivy.wallet.statement.DailyStatementNotificationPublisher
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import timber.log.Timber.DebugTree
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/**
 * Created by iliyan on 24.02.18.
 */
@HiltAndroidApp
class IvyAndroidApp : Application(), Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var dailyStatementAlarmScheduler: DailyStatementAlarmScheduler

    @Inject
    lateinit var catchUpDailyStatements: CatchUpDailyStatementsUseCase

    @Inject
    lateinit var dailyStatementSchedulePreferences: DailyStatementSchedulePreferences

    @Inject
    lateinit var dailyStatementNotificationPublisher: DailyStatementNotificationPublisher

    @Inject
    lateinit var expenseReminderAlarmScheduler: ExpenseReminderAlarmScheduler

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        appContext = this

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (dailyStatementSchedulePreferences.isEnabled()) {
                    val now = Instant.now()
                    val zone = ZoneId.systemDefault()
                    val generated = catchUpDailyStatements(now, zone)
                    val yesterday = now.atZone(zone).toLocalDate().minusDays(1)
                    val generationTime = dailyStatementSchedulePreferences.generationTime()
                    if (!now.atZone(zone).toLocalTime().isBefore(generationTime)) {
                        generated.firstOrNull { it.date == yesterday }?.let {
                            dailyStatementNotificationPublisher.publish(it)
                        }
                    }
                }
            } catch (exception: Exception) {
                Timber.e(exception, "Daily statement catch-up failed")
            } finally {
                try {
                    dailyStatementAlarmScheduler.scheduleNext()
                } catch (exception: Exception) {
                    Timber.e(exception, "Daily statement alarm scheduling failed")
                }
                try {
                    expenseReminderAlarmScheduler.scheduleNext()
                } catch (exception: Exception) {
                    Timber.e(exception, "Expense reminder alarm scheduling failed")
                }
            }
        }

        if (BuildConfig.DEBUG) {
            Timber.plant(DebugTree())
        }
    }
}
