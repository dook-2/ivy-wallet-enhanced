@file:Suppress("DataClassDefaultValues")

package com.ivy.settings

import com.ivy.base.legacy.Theme
import java.time.DayOfWeek

data class SettingsState(
    val currencyCode: String,
    val name: String,
    val currentTheme: Theme,
    val lockApp: Boolean,
    val showNotifications: Boolean,
    val hideCurrentBalance: Boolean,
    val hideIncome: Boolean,
    val treatTransfersAsIncomeExpense: Boolean,
    val startDateOfMonth: String,
    val progressState: Boolean,
    val languageOptionVisible: Boolean,
    val dailyStatementsEnabled: Boolean = true,
    val dailyStatementGenerationTime: String = "00:05",
    val expenseRemindersEnabled: Boolean = false,
    val expenseRemindersPaused: Boolean = false,
    val expenseReminderActiveFrom: String = "07:00",
    val expenseReminderActiveUntil: String = "22:00",
    val expenseReminderActiveDays: Set<DayOfWeek> = DayOfWeek.values().toSet(),
)
