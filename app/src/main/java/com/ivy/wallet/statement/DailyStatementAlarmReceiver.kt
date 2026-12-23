package com.ivy.wallet.statement

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.ivy.data.datastore.DailyStatementSchedulePreferences
import com.ivy.domain.statement.CatchUpDailyStatementsUseCase
import com.ivy.domain.statement.GenerateDailyStatementUseCase
import com.ivy.wallet.android.notification.IvyNotificationChannel
import com.ivy.wallet.android.notification.NotificationService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@AndroidEntryPoint
class DailyStatementAlarmReceiver : BroadcastReceiver() {

    @Inject lateinit var scheduler: DailyStatementAlarmScheduler
    @Inject lateinit var generateDailyStatement: GenerateDailyStatementUseCase
    @Inject lateinit var catchUpDailyStatements: CatchUpDailyStatementsUseCase
    @Inject lateinit var notificationService: NotificationService
    @Inject lateinit var schedulePreferences: DailyStatementSchedulePreferences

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
                        val expenditure = statement.expenditure.entries.joinToString { (asset, amount) ->
                            "$asset ${amount.toPlainString()}"
                        }.ifBlank { "No recorded expenditure" }
                        val closingBalances = statement.accountBalances.values
                            .flatMap { it.closing.entries }
                            .groupBy({ it.key }, { it.value })
                            .mapValues { (_, amounts) ->
                                amounts.fold(java.math.BigDecimal.ZERO) { total, amount ->
                                    total.add(amount)
                                }
                            }
                            .entries
                            .joinToString { (asset, amount) -> "$asset ${amount.toPlainString()}" }
                        showStatementNotification(
                            context,
                            statement.date.toString(),
                            expenditure,
                            closingBalances,
                            statement.transactionCount,
                        )
                    }
                    DailyStatementSchedulePreferences.ACTION_RESCHEDULE,
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> Unit
                }
            } catch (_: Exception) {
                // A failed generation is not recorded by the use case; the next
                // app launch or scheduled run can safely retry it.
            } finally {
                try {
                    scheduler.scheduleNext()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun showStatementNotification(
        context: Context,
        statementDate: String,
        expenditure: String,
        closingBalances: String,
        transactionCount: Int,
    ) {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) return

        val expenditureText = expenditure.ifBlank { "No recorded expenditure" }
        val notification = notificationService.defaultIvyNotification(
            channel = IvyNotificationChannel.DAILY_STATEMENT,
        )
            .setContentTitle("Daily statement · $statementDate")
            .setContentText(
                "Spent: $expenditureText · Closing: ${closingBalances.ifBlank { "—" }} · " +
                    "$transactionCount transactions"
            )
        notificationService.showNotification(notification, NOTIFICATION_ID)
    }

    private companion object {
        const val NOTIFICATION_ID = 73105
    }
}
