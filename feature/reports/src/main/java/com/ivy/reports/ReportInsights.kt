package com.ivy.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ivy.base.model.TransactionType
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.wallet.ui.theme.Gray
import java.text.DecimalFormat
import java.time.ZoneId

private const val MAX_CATEGORY_COUNT = 5
private const val PERCENT_MULTIPLIER = 100
private const val PROGRESS_HEIGHT_DP = 8

/** Spending insights for the filtered report. Only base-currency accounts, so currencies never mix. */
@Composable
internal fun ReportInsights(state: ReportScreenState) {
    val baseAccounts = remember(state.accounts, state.baseCurrency) {
        state.accounts.filter { (it.currency ?: state.baseCurrency) == state.baseCurrency }
            .map { it.id }.toSet()
    }
    val expenses = remember(state.transactions, baseAccounts) {
        state.transactions.filter {
            it.dateTime != null && it.type == TransactionType.EXPENSE && it.accountId in baseAccounts
        }
    }
    if (expenses.isEmpty()) return

    val format = DecimalFormat("#,##0.00")
    fun money(value: Double) = "${state.baseCurrency} ${format.format(value)}"
    val total = expenses.sumOf { it.amount.toDouble() }
    val dates = expenses.mapNotNull { it.dateTime?.atZone(ZoneId.systemDefault())?.toLocalDate() }
    val days = dates.distinct().size.coerceAtLeast(1)
    val largest = expenses.maxBy { it.amount }
    val byCategory = expenses.groupBy { it.categoryId }
        .map { (id, list) -> id to list.sumOf { it.amount.toDouble() } }
        .sortedByDescending { it.second }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(UI.shapes.r4).background(UI.colors.medium).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Spending insights", style = UI.typo.b1.style(fontWeight = FontWeight.ExtraBold))
        if (state.income > 0) {
            val kept = (state.income - state.expenses) / state.income * PERCENT_MULTIPLIER
            Fact("Savings rate", "${kept.toInt()}%")
        }
        Fact("Average per spending day", money(total / days))
        Fact("Expenses recorded", expenses.size.toString())
        Fact("Largest: ${largest.title ?: "Untitled"}", money(largest.amount.toDouble()))

        Text("Top categories", style = UI.typo.b2.style(fontWeight = FontWeight.Bold))
        byCategory.take(MAX_CATEGORY_COUNT).forEach { (id, amount) ->
            val category = state.categories.firstOrNull { it.id.value == id }
            val share = if (total > 0) (amount / total).toFloat() else 0f
            val categoryShare = (share * PERCENT_MULTIPLIER).toInt()
            Fact(
                "${category?.name?.value ?: "Unspecified"} · $categoryShare%",
                money(amount),
            )
            Box(
                Modifier.fillMaxWidth()
                    .height(PROGRESS_HEIGHT_DP.dp)
                    .clip(UI.shapes.rFull)
                    .background(UI.colors.pure)
            ) {
                Box(
                    Modifier.fillMaxWidth(share).fillMaxHeight()
                        .background(category?.let { Color(it.color.value) } ?: Gray)
                )
            }
        }
        if (baseAccounts.size < state.accounts.size) {
            Text("Excludes accounts in other currencies.", style = UI.typo.c.style(color = Gray))
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = UI.typo.b2.style())
        Text(value, style = UI.typo.nB2.style(fontWeight = FontWeight.Bold))
    }
}