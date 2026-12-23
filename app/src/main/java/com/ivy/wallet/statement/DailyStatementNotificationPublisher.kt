package com.ivy.wallet.statement

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.ivy.domain.statement.DailyStatement
import com.ivy.wallet.android.notification.IvyNotificationChannel
import com.ivy.wallet.android.notification.NotificationService
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DailyStatementNotificationPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notificationService: NotificationService,
) {
    fun publish(statement: DailyStatement) {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val expenditure = statement.expenditure.entries.joinToString { (asset, amount) ->
            "$asset ${amount.toPlainString()}"
        }.ifBlank { "No recorded expenditure" }
        val closingBalances = statement.accountBalances.values
            .flatMap { it.closing.entries }
            .groupBy({ it.key }, { it.value })
            .mapValues { (_, amounts) ->
                amounts.fold(BigDecimal.ZERO) { total, amount -> total.add(amount) }
            }
            .entries
            .joinToString { (asset, amount) -> "$asset ${amount.toPlainString()}" }

        val notification = notificationService.defaultIvyNotification(
            channel = IvyNotificationChannel.DAILY_STATEMENT,
        )
            .setContentTitle("Daily statement · ${statement.date}")
            .setContentText(
                "Spent: $expenditure · Closing: ${closingBalances.ifBlank { "—" }} · " +
                    "${statement.transactionCount} transactions"
            )
        notificationService.showNotification(notification, NOTIFICATION_ID)
    }

    private companion object {
        const val NOTIFICATION_ID = 73105
    }
}
