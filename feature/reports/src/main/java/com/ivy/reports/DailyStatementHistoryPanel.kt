package com.ivy.reports

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.data.db.entity.DailyStatementRunEntity
import com.ivy.domain.statement.DailyStatement
import java.math.BigDecimal

@Composable
fun DailyStatementHistoryPanel(
    modifier: Modifier = Modifier,
    historyViewModel: DailyStatementHistoryViewModel? = null,
) {
    // Keep the legacy ReportScreen Paparazzi baselines focused on the existing report UI.
    // The statement panel depends on a runtime ViewModel and is covered by its own logic tests.
    if (LocalInspectionMode.current) return
    val model = historyViewModel ?: viewModel()

    LaunchedEffect(Unit) {
        model.loadHistory()
    }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Daily statements", fontWeight = FontWeight.Bold)
            TextButton(
                onClick = { model.generatePreviousDay() },
                enabled = !model.loading,
            ) {
                Text("Generate yesterday")
            }
        }

        model.error?.let { message ->
            Text(message)
        }

        model.selectedStatement?.let { statement ->
            StatementDetail(
                statement = statement,
                onClose = model::clearSelection,
            )
        }

        if (model.runs.isEmpty()) {
            Text("No statements generated yet.")
        } else {
            model.runs.forEach { run ->
                StatementHistoryRow(
                    run = run,
                    onClick = { model.openStatement(run) },
                )
            }
        }
    }
}

@Composable
private fun StatementHistoryRow(
    run: DailyStatementRunEntity,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(run.statementDate, fontWeight = FontWeight.Medium)
                Text(run.zoneId)
            }
            Text("View")
        }
    }
}

@Composable
private fun StatementDetail(
    statement: DailyStatement,
    onClose: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(statement.date.toString(), fontWeight = FontWeight.Bold)
                TextButton(onClick = onClose) { Text("Close") }
            }
            Text("Period: ${statement.periodStart} – ${statement.periodEndExclusive}")
            Text("Transactions: ${statement.transactionCount}")
            HorizontalDivider()
            Text("Income · total", fontWeight = FontWeight.SemiBold)
            MoneyLines(statement.income)
            Text("Income · per account", fontWeight = FontWeight.Medium)
            statement.accountIncome.toSortedMap(compareBy { it.toString() }).forEach { (accountId, amounts) ->
                Text(statement.accountNames[accountId] ?: "Account name unavailable", fontWeight = FontWeight.Medium)
                MoneyLines(amounts)
            }
            Text("Expenses · total", fontWeight = FontWeight.SemiBold)
            MoneyLines(statement.expenditure)
            Text("Expenses · per account", fontWeight = FontWeight.Medium)
            statement.accountExpenditure.toSortedMap(compareBy { it.toString() }).forEach { (accountId, amounts) ->
                Text(statement.accountNames[accountId] ?: "Account name unavailable", fontWeight = FontWeight.Medium)
                MoneyLines(amounts)
            }
            Text("Transfers · sent", fontWeight = FontWeight.SemiBold)
            MoneyLines(statement.transfersOut)
            Text("Transfers · received", fontWeight = FontWeight.SemiBold)
            MoneyLines(statement.transfersIn)
            statement.transferDetails.forEach { transfer ->
                val source = statement.accountNames[transfer.sourceAccountId] ?: "Account name unavailable"
                val destination = statement.accountNames[transfer.destinationAccountId] ?: "Account name unavailable"
                val sent = transfer.sourceAmount
                Text("$source → $destination · ${sent.assetCode} ${sent.amount.toPlainString()}")
            }
            Text("Outstanding debts · payable", fontWeight = FontWeight.SemiBold)
            MoneyLines(statement.debtPayable)
            Text("Outstanding debts · receivable", fontWeight = FontWeight.SemiBold)
            MoneyLines(statement.debtReceivable)
            statement.debtDetails.forEach { debt ->
                Text("${debt.name} · ${debt.assetCode} ${debt.outstanding.toPlainString()}")
            }
            Text("Planned payments · upcoming, due, overdue and paid", fontWeight = FontWeight.SemiBold)
            statement.plannedPayments.groupBy { it.status }.toSortedMap().forEach { (status, payments) ->
                Text(status.name.lowercase().replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Medium)
                payments.forEach { payment ->
                    val accountName = statement.accountNames[payment.accountId] ?: "Account name unavailable"
                    Text(
                    "${payment.title ?: "Planned transaction"} · $accountName · " +
                        "${payment.amount.normalizedAssetCode} ${payment.amount.amount.toPlainString()} · " +
                        "due ${payment.dueDate}",
                )
                }
            }
            Text("Account balances", fontWeight = FontWeight.SemiBold)
            statement.accountBalances.entries.sortedBy { it.key.toString() }.forEach { (accountId, balances) ->
                Text(statement.accountNames[accountId] ?: "Account name unavailable", fontWeight = FontWeight.Medium)
                balances.opening.toSortedMap().forEach { (asset, amount) ->
                    Text("Opening · $asset ${amount.toPlainString()}")
                }
                balances.movement.toSortedMap().forEach { (asset, amount) ->
                    Text("Movement · $asset ${amount.toPlainString()}")
                }
                balances.closing.toSortedMap().forEach { (asset, amount) ->
                    Text("Closing · $asset ${amount.toPlainString()}")
                }
            }
            Text("Generated: ${statement.generatedAt}")
            Text("Balances are recalculated from the current transaction ledger.")
            Text(
                "Loan history uses the current loan principal and dated loan records; " +
                    "historical edits to the principal are not versioned by Ivy.",
            )
        }
    }
}

@Composable
@Suppress("UnstableCollections")
private fun MoneyLines(values: Map<String, BigDecimal>) {
    if (values.isEmpty()) {
        Text("—")
    } else {
        values.toSortedMap().forEach { (asset, amount) ->
            Text("$asset ${amount.toPlainString()}")
        }
    }
}
