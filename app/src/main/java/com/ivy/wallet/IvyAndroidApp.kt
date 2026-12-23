package com.ivy.wallet

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.ivy.base.legacy.appContext
import com.ivy.wallet.statement.DailyStatementAlarmScheduler
import com.ivy.wallet.statement.DailyStatementSchedulePreferences
import com.ivy.domain.statement.CatchUpDailyStatementsUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import dagger.hilt.android.HiltAndroidApp
import timber.log.Timber
import timber.log.Timber.DebugTree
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
                    catchUpDailyStatements()
                }
            } catch (exception: Exception) {
                Timber.e(exception, "Daily statement catch-up failed")
            } finally {
                try {
                    dailyStatementAlarmScheduler.scheduleNext()
                } catch (exception: Exception) {
                    Timber.e(exception, "Daily statement alarm scheduling failed")
                }
            }
        }

        if (BuildConfig.DEBUG) {
            Timber.plant(DebugTree())
        }
    }
}
