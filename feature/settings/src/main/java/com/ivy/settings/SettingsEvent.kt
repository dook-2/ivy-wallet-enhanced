package com.ivy.settings

import com.ivy.domain.RootScreen
import java.time.DayOfWeek
import java.time.LocalTime

sealed interface SettingsEvent {
    data class SetCurrency(val newCurrency: String) : SettingsEvent
    data class SetName(val newName: String) : SettingsEvent
    data class ExportToCsv(val rootScreen: RootScreen) : SettingsEvent
    data class BackupData(val rootScreen: RootScreen, val passphrase: String) : SettingsEvent
    data object SwitchTheme : SettingsEvent
    data class SetLockApp(val lockApp: Boolean) : SettingsEvent
    data class SetShowNotifications(val showNotifications: Boolean) : SettingsEvent
    data class SetDailyStatementsEnabled(val enabled: Boolean) : SettingsEvent
    data class SetDailyStatementGenerationTime(val time: LocalTime) : SettingsEvent
    data class SetExpenseRemindersEnabled(val enabled: Boolean) : SettingsEvent
    data class SetExpenseRemindersPaused(val paused: Boolean) : SettingsEvent
    data class SetExpenseReminderHours(val activeFrom: LocalTime, val activeUntil: LocalTime) : SettingsEvent
    data class SetExpenseReminderDay(val day: DayOfWeek, val active: Boolean) : SettingsEvent
    data object SnoozeExpenseReminders : SettingsEvent
    data class SetHideCurrentBalance(val hideCurrentBalance: Boolean) : SettingsEvent
    data class SetHideIncome(val hideIncome: Boolean) : SettingsEvent
    data class SetTransfersAsIncomeExpense(val treatTransfersAsIncomeExpense: Boolean) :
        SettingsEvent

    data class SetStartDateOfMonth(val startDate: Int) : SettingsEvent
    data object DeleteCloudUserData : SettingsEvent
    data object DeleteAllUserData : SettingsEvent
    data object SwitchLanguage : SettingsEvent
}
