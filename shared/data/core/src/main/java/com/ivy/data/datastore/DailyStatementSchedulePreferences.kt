package com.ivy.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DailyStatementSchedulePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val generationMinuteKey = intPreferencesKey("daily_statement_generation_minute_of_day")
    private val enabledKey = booleanPreferencesKey("daily_statement_generation_enabled")

    suspend fun isEnabled(): Boolean =
        context.dataStore.data.first()[enabledKey] ?: true

    suspend fun setEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[enabledKey] = enabled
        }
    }

    suspend fun generationTime(): LocalTime {
        val storedMinute = context.dataStore.data.first()[generationMinuteKey]
            ?: DEFAULT_GENERATION_MINUTE_OF_DAY
        val minuteOfDay = storedMinute.coerceIn(0, MINUTES_PER_DAY - 1)
        return LocalTime.of(minuteOfDay / MINUTES_PER_HOUR, minuteOfDay % MINUTES_PER_HOUR)
    }

    suspend fun setGenerationTime(time: LocalTime) {
        val minuteOfDay = time.hour * MINUTES_PER_HOUR + time.minute
        context.dataStore.edit { preferences ->
            preferences[generationMinuteKey] = minuteOfDay
        }
    }

    companion object {
        const val ACTION_RESCHEDULE =
            "com.ivy.wallet.action.RESCHEDULE_DAILY_STATEMENT"
        private const val MINUTES_PER_HOUR = 60
        private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
        private const val DEFAULT_GENERATION_MINUTE_OF_DAY = 5 // 00:05 local time
    }
}
