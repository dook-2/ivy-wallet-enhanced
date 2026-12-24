@file:Suppress("TooGenericExceptionCaught")

package com.ivy.wallet.statement

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.ivy.data.datastore.ExpenseReminderPreferences
import com.ivy.domain.statement.ExpenseReminderSchedule
import com.ivy.wallet.android.notification.IvyNotificationChannel
import com.ivy.wallet.android.notification.NotificationService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

@AndroidEntryPoint
class ExpenseReminderAlarmReceiver : BroadcastReceiver() {

    @Inject
    lateinit var scheduler: ExpenseReminderAlarmScheduler

    @Inject
    lateinit var preferences: ExpenseReminderPreferences

    @Inject
    lateinit var notificationService: NotificationService

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent?.action) {
                    ExpenseReminderAlarmScheduler.ACTION_EXPENSE_REMINDER -> {
                        val settings = preferences.getSettings()
                        if (!settings.enabled || settings.paused) return@launch

                        val zone = ZoneId.systemDefault()
                        val now = Instant.now()
                        val schedule = ExpenseReminderSchedule(
                            activeFrom = settings.activeFrom,
                            activeUntil = settings.activeUntil,
                            interval = Duration.ofHours(ExpenseReminderSchedule.DEFAULT_INTERVAL_HOURS),
                            activeDays = settings.activeDays,
                        )
                        if (!schedule.isWithinActiveHours(now, zone)) {
                            return@launch
                        }

                        val snoozedUntil = settings.snoozedUntil
                        if (snoozedUntil != null) {
                            if (schedule.isWithinActiveHours(snoozedUntil, zone)) {
                                // A regular slot that falls before the snooze deadline must
                                // not break the snooze; the scheduler will arm the snooze time.
                                if (snoozedUntil.isAfter(now)) {
                                    return@launch
                                }
                            }
                            preferences.setSnoozedUntil(null)
                        }
                        showReminder(context)
                    }
                    ExpenseReminderPreferences.ACTION_RESCHEDULE,
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        // The finally block recalculates the next alarm for these events.
                    }
                }
            } catch (exception: Exception) {
                // Scheduling is retried after the next app start or configuration change.
                Timber.e(exception, "Expense reminder alarm handling failed")
            } finally {
                try {
                    scheduler.scheduleNext()
                } catch (exception: Exception) {
                    Timber.e(exception, "Unable to reschedule expense reminder alarm")
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun showReminder(context: Context) {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val notification = notificationService.defaultIvyNotification(
            channel = IvyNotificationChannel.TRANSACTION_REMINDER,
        )
            .setContentTitle("Record your expenses")
            .setContentText("Have you recorded today's expenses in Ivy Wallet?")
        notificationService.showNotification(notification, NOTIFICATION_ID)
    }

    private companion object {
        const val NOTIFICATION_ID = 73106
    }
}
