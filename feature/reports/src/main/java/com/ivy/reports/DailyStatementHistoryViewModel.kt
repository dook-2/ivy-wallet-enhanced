package com.ivy.reports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.ivy.data.db.dao.read.DailyStatementRunDao
import com.ivy.data.db.entity.DailyStatementRunEntity
import com.ivy.domain.statement.DailyStatement
import com.ivy.domain.statement.GenerateDailyStatementUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class DailyStatementHistoryViewModel @Inject constructor(
    private val statementRunDao: DailyStatementRunDao,
    private val generateDailyStatement: GenerateDailyStatementUseCase,
) : androidx.lifecycle.ViewModel() {

    var runs by mutableStateOf<List<DailyStatementRunEntity>>(emptyList())
        private set
    var selectedStatement by mutableStateOf<DailyStatement?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun loadHistory() {
        viewModelScope.launch {
            loading = true
            error = null
            try {
                runs = withContext(Dispatchers.IO) { statementRunDao.findAll() }
            } catch (exception: Exception) {
                error = exception.message ?: "Unable to load statement history"
            } finally {
                loading = false
            }
        }
    }

    fun generatePreviousDay() {
        val zone = ZoneId.systemDefault()
        val date = LocalDate.now(zone).minusDays(1)
        openStatement(date, zone, Instant.now())
    }

    fun openStatement(run: DailyStatementRunEntity) {
        openStatement(
            date = LocalDate.parse(run.statementDate),
            zone = ZoneId.of(run.zoneId),
            generatedAt = Instant.ofEpochMilli(run.generatedAtEpochMillis),
        )
    }

    private fun openStatement(date: LocalDate, zone: ZoneId, generatedAt: Instant) {
        viewModelScope.launch {
            loading = true
            error = null
            try {
                selectedStatement = withContext(Dispatchers.IO) {
                    generateDailyStatement(date, zone, generatedAt)
                }
                loadHistory()
            } catch (exception: Exception) {
                error = exception.message ?: "Unable to generate statement"
            } finally {
                loading = false
            }
        }
    }

    fun clearSelection() {
        selectedStatement = null
    }
}
