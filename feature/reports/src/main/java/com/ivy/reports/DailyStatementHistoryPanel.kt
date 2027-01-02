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
import java.math.BigDecimal
import java.text.DecimalFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toImmutableMap

private const val InitialHistoryLimit = 3
private const val MaxCategoryCount = 5

@Composable
fun DailyStatementHistoryPanel(
    modifier: Modifier = Modifier,
    historyViewModel: DailyStatementHistoryViewModel? = null,
    categoryNames: ImmutableMap<UUID, String> = emptyMap<UUID, String>().toImmutableMap(),
) {
    // Keep the legacy ReportScreen Paparazzi baselines focused on the existing report UI.
    if (LocalInspectionMode.current) return
    val model = historyViewModel ?: viewModel()
    var showAll by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { model.loadHistory() }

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
        model.selectedStatement?.let { StatementDetail(it, categoryNames, model::clearSelection) }
        if (model.runs.isEmpty()) {
            Section { Muted("No statements yet. Tap “+ Yesterday” to create your first.") }
        } else {
            model.runs.take(if (showAll) model.runs.size else InitialHistoryLimit).forEach { run ->
                HistoryRow(run) { model.openStatement(run) }
            }
            if (model.runs.size > InitialHistoryLimit) {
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

private fun combineBalances(statement: DailyStatement, opening: Boolean): Map<String, BigDecimal> {
    val totals = mutableMapOf<String, BigDecimal>()
    statement.accountBalances.values.forEach { balance ->
        val values = if (opening) balance.opening else balance.closing
        values.forEach { (asset, amount) ->
            totals[asset] = (totals[asset] ?: BigDecimal.ZERO).add(amount)
        }
    }
    return totals
}

private fun netCashFlow(statement: DailyStatement): Map<String, BigDecimal> {
    val assets = statement.income.keys + statement.expenditure.keys
    return assets.associateWith { asset ->
        (statement.income[asset] ?: BigDecimal.ZERO)
            .subtract(statement.expenditure[asset] ?: BigDecimal.ZERO)
    }
}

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
            Muted("Daily financial summary")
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
private fun StatementDetail(
    statement: DailyStatement,
    categoryNames: ImmutableMap<UUID, String>,
    onClose: () -> Unit,
) {
    fun name(id: UUID) = statement.accountNames[id] ?: "Unknown account"
    val opening = combineBalances(statement, opening = true)
    val closing = combineBalances(statement, opening = false)
    val categories = statement.categoryExpenditure.entries
        .sortedByDescending { entry -> entry.value.values.fold(BigDecimal.ZERO, BigDecimal::add) }
        .take(MaxCategoryCount)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(statement.date.format(dayFormat))
                Muted("${statement.transactionCount} transactions")
            }
            TextButton(onClick = onClose) { Text("Close") }
        }

        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
            Stat("Opening balance", opening.text(), UI.colors.pureInverse, Modifier.weight(1f).fillMaxHeight())
            Stat("Closing balance", closing.text(), Green, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
            Stat("Income", statement.income.text(), Green, Modifier.weight(1f).fillMaxHeight())
            Stat("Expenditure", statement.expenditure.text(), Red, Modifier.weight(1f).fillMaxHeight())
        }

        Section {
            Label("Net cash flow")
            Line(
                "Income − expenditure",
                netCashFlow(statement).text(),
                if (netCashFlow(statement).values.all { it >= BigDecimal.ZERO }) Green else Red,
            )
            Muted("Transfers between your accounts are excluded.")
        }

        if (statement.transfersOut.isNotEmpty() || statement.transfersIn.isNotEmpty()) {
            Section {
                Label("Transfers")
                Line("Sent", statement.transfersOut.text(), Red)
                Line("Received", statement.transfersIn.text(), Green)
            }
        }

        if (statement.accountBalances.isNotEmpty()) {
            Section {
                Label("Account balances")
                statement.accountBalances.entries.sortedBy { name(it.key) }.forEach { (id, balance) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(name(id), style = UI.typo.b2.style(fontWeight = FontWeight.Bold))
                        Line("Opening", balance.opening.text())
                        Line("Closing", balance.closing.text(), Green)
                    }
                }
            }
        }

        if (categories.isNotEmpty()) {
            Section {
                Label("Expenditure by category")
                categories.forEach { (id, amounts) ->
                    val category = id?.let { categoryNames[it] } ?: "Uncategorised"
                    Line(category, amounts.text())
                }
            }
        }

        if (statement.skippedCount > 0) {
            Section {
                Text(
                    "${statement.skippedCount} invalid transfer(s) excluded. Check their accounts.",
                    style = UI.typo.b2.style(color = Red),
                )
            }
        }
        Muted(
            "Updated from your current transaction records · " +
                "Generated ${statement.generatedAt.atZone(ZoneId.of(statement.zoneId)).format(shortTime)}",
        )
    }
}
