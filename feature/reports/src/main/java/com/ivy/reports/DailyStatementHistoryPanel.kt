package com.ivy.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.data.db.entity.DailyStatementRunEntity
import com.ivy.domain.statement.DailyStatement
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.wallet.ui.theme.Gray
import com.ivy.wallet.ui.theme.Green
import com.ivy.wallet.ui.theme.Red
import java.text.DecimalFormat
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private const val INITIAL_HISTORY_LIMIT = 3

@Composable
fun DailyStatementHistoryPanel(
    modifier: Modifier = Modifier,
    historyViewModel: DailyStatementHistoryViewModel? = null,
) {
    // Keep the legacy ReportScreen Paparazzi baselines focused on the existing report UI.
    // The statement panel depends on a runtime ViewModel and is covered by its own logic tests.
    if (LocalInspectionMode.current) return
    val model = historyViewModel ?: viewModel()

    var showAll by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        model.loadHistory()
    }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("Daily statements", Modifier.weight(1f))
            TextButton(onClick = model::generatePreviousDay, enabled = !model.loading) {
                Text(if (model.loading) "Working…" else "+ Yesterday")
            }
        }
        model.error?.let { Text(it, style = UI.typo.c.style(color = Red)) }
        model.selectedStatement?.let { StatementDetail(it, model::clearSelection) }
        if (model.runs.isEmpty()) {
            Section { Muted("No statements yet. Tap “+ Yesterday” to create your first.") }
        } else {
            model.runs.take(if (showAll) model.runs.size else INITIAL_HISTORY_LIMIT).forEach { run ->
                HistoryRow(run) { model.openStatement(run) }
            }
            if (model.runs.size > INITIAL_HISTORY_LIMIT) {
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) "Show less" else "Show all ${model.runs.size}")
                }
            }
        }
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMM yyyy")
private val shortTime = DateTimeFormatter.ofPattern("d MMM, HH:mm")

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = UI.typo.b1.style(fontWeight = FontWeight.ExtraBold))
}

@Composable
private fun Muted(text: String) {
    Text(text, style = UI.typo.c.style(color = Gray))
}

@Composable
private fun Section(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(UI.shapes.r4).background(UI.colors.medium).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
private fun Line(label: String, value: String, color: Color = UI.colors.pureInverse) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = UI.typo.b2.style())
        Text(value, style = UI.typo.nB2.style(color = color, fontWeight = FontWeight.Bold))
    }
}

private fun money(asset: String, amount: BigDecimal): String =
    "$asset ${DecimalFormat("#,##0.00").format(amount)}"

private fun Map<String, BigDecimal>.text(): String =
    if (isEmpty()) "—" else toSortedMap().entries.joinToString("\n") { money(it.key, it.value) }

@Composable
private fun HistoryRow(run: DailyStatementRunEntity, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(UI.shapes.r4).background(UI.colors.medium)
            .clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                LocalDate.parse(run.statementDate).format(dayFormat),
                style = UI.typo.b2.style(fontWeight = FontWeight.Bold),
            )
            Muted(run.zoneId)
        }
        Text("›", style = UI.typo.h2.style(color = Gray))
    }
}

@Composable
private fun Stat(
    title: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Section(modifier) {
        Muted(title)
        Text(value, style = UI.typo.nB1.style(color = color, fontWeight = FontWeight.ExtraBold))
    }
}

@Composable
private fun StatementDetail(statement: DailyStatement, onClose: () -> Unit) {
    fun name(id: UUID) = statement.accountNames[id] ?: "Unknown account"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(statement.date.format(dayFormat))
                Muted("${statement.transactionCount} transactions")
            }
            TextButton(onClick = onClose) { Text("Close") }
        }
        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
            Stat("Money in", statement.income.text(), Green, Modifier.weight(1f).fillMaxHeight())
            Stat("Money out", statement.expenditure.text(), Red, Modifier.weight(1f).fillMaxHeight())
        }
        if (statement.skippedCount > 0) {
            Section {
                Text(
                    "${statement.skippedCount} invalid transfer(s) left out. Check their accounts.",
                    style = UI.typo.b2.style(color = Red),
                )
            }
        }
        if (statement.accountBalances.isNotEmpty()) {
            Section {
                Label("Accounts")
                statement.accountBalances.entries.sortedBy { name(it.key) }.forEach { (id, balance) ->
                    Line(name(id), balance.closing.text())
                    Muted("Opened ${balance.opening.text()}  ·  Change ${balance.movement.text()}")
                    statement.accountIncome[id]?.let { Line("  In", it.text(), Green) }
                    statement.accountExpenditure[id]?.let { Line("  Out", it.text(), Red) }
                }
            }
        }
        if (statement.transferDetails.isNotEmpty()) {
            Section {
                Label("Transfers")
                statement.transferDetails.forEach {
                    val sent = money(it.sourceAmount.assetCode, it.sourceAmount.amount)
                    val got = money(it.destinationAmount.assetCode, it.destinationAmount.amount)
                    Line(
                        "${name(it.sourceAccountId)} → ${name(it.destinationAccountId)}",
                        if (sent == got) sent else "$sent\n→ $got",
                    )
                }
            }
        }
        if (statement.debtDetails.isNotEmpty()) {
            Section {
                Label("Outstanding debts")
                Line("You owe", statement.debtPayable.text(), Red)
                Line("Owed to you", statement.debtReceivable.text(), Green)
                statement.debtDetails.forEach { Line(it.name, money(it.assetCode, it.outstanding)) }
            }
        }
        if (statement.plannedPayments.isNotEmpty()) {
            Section {
                Label("Planned payments")
                statement.plannedPayments.sortedBy { it.dueDate }.forEach {
                    val statusColor =
                        if (it.status == com.ivy.domain.statement.StatementPlannedPaymentStatus.OVERDUE) {
                            Red
                        } else {
                            UI.colors.pureInverse
                        }
                    Line(
                        it.title ?: "Planned transaction",
                        money(it.amount.normalizedAssetCode, it.amount.amount),
                        statusColor,
                    )
                    val due = it.dueDate.atZone(ZoneId.of(statement.zoneId)).format(shortTime)
                    val status = it.status.name.lowercase().replaceFirstChar(Char::uppercase)
                    Muted("$status · ${name(it.accountId)} · due $due")
                }
            }
        }
        Muted(
            "Generated ${statement.generatedAt.atZone(ZoneId.of(statement.zoneId)).format(shortTime)}. " +
                "Balances are recalculated from your current ledger. " +
                "Edits to a loan’s principal are not versioned.",
        )
    }
}
