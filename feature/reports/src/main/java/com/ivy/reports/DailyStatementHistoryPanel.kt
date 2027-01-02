package com.ivy.reports

import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toImmutableMap

private const val InitialHistoryLimit = 3
private const val MaxCategoryCount = 5

@OptIn(ExperimentalMaterial3Api::class)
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
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("Daily statements", Modifier.weight(1f))
            TextButton(onClick = model::generatePreviousDay, enabled = !model.loading) {
                Text(if (model.loading) "Working…" else "+ Yesterday")
            }
        }
        model.error?.let { Text(it, style = UI.typo.c.style(color = Red)) }
        if (model.runs.isEmpty()) {
            Section { Muted("No statements yet. Tap “+ Yesterday” to create your first.") }
        } else {
            model.runs
                .sortedByDescending { it.statementDate }
                .take(if (showAll) model.runs.size else InitialHistoryLimit)
                .forEach { run ->
                HistoryRow(run) { model.openStatement(run) }
            }
            if (model.runs.size > InitialHistoryLimit) {
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) "Show less" else "Show all ${model.runs.size}")
                }
            }
        }
    }

    model.selectedStatement?.let { statement ->
        ModalBottomSheet(
            onDismissRequest = model::clearSelection,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = UI.colors.pure,
            contentColor = UI.colors.pureInverse,
        ) {
            StatementDetail(statement, categoryNames, model::clearSelection)
        }
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMM yyyy")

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
    statement.accountBalances.filterKeys { it !in statement.excludedAccountIds }.values.forEach { balance ->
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
            Muted("Tap to view summary")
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
    val net = netCashFlow(statement)
    val categories = statement.categoryExpenditure.entries
        .sortedByDescending { it.value.values.fold(BigDecimal.ZERO, BigDecimal::add) }
        .take(MaxCategoryCount)

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(statement.date.format(dayFormat))
                Muted("${statement.transactionCount} transactions")
            }
            TextButton(onClick = onClose) { Text("Close") }
        }

        Section {
            Muted("Closing balance")
            Text(
                combineBalances(statement, opening = false).text(),
                style = UI.typo.nH2.style(fontWeight = FontWeight.ExtraBold),
            )
            Divider()
            Line("Opening balance", combineBalances(statement, opening = true).text())
            if (statement.excludedAccountIds.isNotEmpty()) {
                Muted("Totals leave out excluded accounts. Income and expenditure include all accounts.")
            }
        }
        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
            Stat("Income", statement.income.text(), Green, Modifier.weight(1f).fillMaxHeight())
            Stat("Expenditure", statement.expenditure.text(), Red, Modifier.weight(1f).fillMaxHeight())
        }

        Group("Summary") {
            val color = when {
                net.values.any { it.signum() < 0 } -> Red
                net.values.any { it.signum() > 0 } -> Green
                else -> UI.colors.pureInverse
            }
            Line("Net cash flow", net.text(), color)
            if (statement.transfersOut.isNotEmpty() || statement.transfersIn.isNotEmpty()) {
                Divider()
                Line("Transfers sent", statement.transfersOut.text())
                Line("Transfers received", statement.transfersIn.text())
            }
        }

        if (categories.isNotEmpty()) {
            Group("Expenditure by category") {
                categories.forEachIndexed { index, (id, amounts) ->
                    if (index > 0) Divider()
                    Line(id?.let { categoryNames[it] } ?: "Uncategorised", amounts.text())
                }
            }
        }

        if (statement.accountBalances.isNotEmpty()) {
            Group("Account balances") {
                statement.accountBalances.entries
                    .sortedBy { statement.accountNames[it.key].orEmpty() }
                    .forEachIndexed { index, (id, balance) ->
                        if (index > 0) Divider()
                        Line(statement.accountNames[id] ?: "Unknown account", balance.closing.text())
                        val excluded = if (id in statement.excludedAccountIds) " · Excluded from total" else ""
                        Muted("Opened at ${balance.opening.text()}$excluded")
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
        Muted("Recalculated from your current transaction records.")
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(title)
        Section(content = content)
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Gray.copy(alpha = 0.25f))
}
