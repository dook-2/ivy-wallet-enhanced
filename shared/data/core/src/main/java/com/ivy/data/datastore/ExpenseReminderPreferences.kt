@file:Suppress("DataClassDefaultValues")

package com.ivy.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

private const val DefaultStartHour = 7
private const val DefaultStartMinute = 0
private const val DefaultEndHour = 22
private const val DefaultEndMinute = 0

data class ExpenseReminderSettings(
    val enabled: Boolean = false,
    val paused: Boolean = false,
    val activeFrom: LocalTime = LocalTime.of(DefaultStartHour, DefaultStartMinute),
    val activeUntil: LocalTime = LocalTime.of(DefaultEndHour, DefaultEndMinute),
    val activeDays: Set<DayOfWeek> = DayOfWeek.values().toSet(),
    val snoozedUntil: Instant? = null,
)

/**
 * Stores the user's expense-reminder preferences locally. The reminder schedule
 * itself remains deterministic and is calculated by the domain layer.
 */
@Singleton
class ExpenseReminderPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val enabledKey = booleanPreferencesKey("expense_reminders_enabled")
    private val pausedKey = booleanPreferencesKey("expense_reminders_paused")
    private val activeFromKey = intPreferencesKey("expense_reminders_active_from_minute")
    private val activeUntilKey = intPreferencesKey("expense_reminders_active_until_minute")
    private val activeDaysKey = stringSetPreferencesKey("expense_reminders_active_days")
    private val snoozedUntilKey = longPreferencesKey("expense_reminders_snoozed_until")

    suspend fun getSettings(): ExpenseReminderSettings {
        val values = context.dataStore.data.first()
        val activeDays = values[activeDaysKey]
            ?.mapNotNull { name -> DayOfWeek.values().firstOrNull { it.name == name } }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: DayOfWeek.values().toSet()
        return ExpenseReminderSettings(
            enabled = values[enabledKey] ?: false,
            paused = values[pausedKey] ?: false,
            activeFrom = values[activeFromKey]?.toLocalTime() ?: LocalTime.of(DefaultStartHour, DefaultStartMinute),
            activeUntil = values[activeUntilKey]?.toLocalTime() ?: LocalTime.of(DefaultEndHour, DefaultEndMinute),
            activeDays = activeDays,
            snoozedUntil = values[snoozedUntilKey]?.let(Instant::ofEpochMilli),
        )
    }

    suspend fun updateSettings(settings: ExpenseReminderSettings) {
        require(settings.activeDays.isNotEmpty()) { "Select at least one active weekday" }
        require(!settings.activeFrom.isAfter(settings.activeUntil)) {
            "Active hours must be within the same local day"
        }
        context.dataStore.edit { values ->
            values[enabledKey] = settings.enabled
            values[pausedKey] = settings.paused
            values[activeFromKey] = settings.activeFrom.toMinuteOfDay()
            values[activeUntilKey] = settings.activeUntil.toMinuteOfDay()
            values[activeDaysKey] = settings.activeDays.map { it.name }.toSet()
            if (settings.snoozedUntil == null) {
                values.remove(snoozedUntilKey)
            } else {
                values[snoozedUntilKey] = settings.snoozedUntil.toEpochMilli()
            }
        }
    }

    suspend fun setSnoozedUntil(instant: Instant?) {
        context.dataStore.edit { values ->
            if (instant == null) {
                values.remove(snoozedUntilKey)
            } else {
                values[snoozedUntilKey] = instant.toEpochMilli()
            }
        }
    }

    private fun Int.toLocalTime(): LocalTime {
        val safeMinute = coerceIn(0, MINUTES_PER_DAY - 1)
        return LocalTime.of(safeMinute / MINUTES_PER_HOUR, safeMinute % MINUTES_PER_HOUR)
    }

    private fun LocalTime.toMinuteOfDay(): Int = hour * MINUTES_PER_HOUR + minute

    companion object {
        const val ACTION_RESCHEDULE = "com.ivy.wallet.action.RESCHEDULE_EXPENSE_REMINDERS"
        private const val MINUTES_PER_HOUR = 60
        private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
    }
}
