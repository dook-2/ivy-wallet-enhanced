package com.ivy.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.legacy.Theme
import com.ivy.base.legacy.refreshWidget
import com.ivy.data.backup.EncryptedBackupDataUseCase
import com.ivy.data.datastore.DailyStatementSchedulePreferences
import com.ivy.data.datastore.ExpenseReminderPreferences
import com.ivy.data.datastore.ExpenseReminderSettings
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.write.WriteSettingsDao
import com.ivy.data.model.primitive.AssetCode
import com.ivy.domain.RootScreen
import com.ivy.domain.statement.CatchUpDailyStatementsUseCase
import com.ivy.domain.statement.ExpenseReminderSchedule
import com.ivy.domain.usecase.csv.ExportCsvUseCase
import com.ivy.domain.usecase.exchange.SyncExchangeRatesUseCase
import com.ivy.frp.monad.Res
import com.ivy.legacy.IvyWalletCtx
import com.ivy.legacy.LogoutLogic
import com.ivy.legacy.domain.action.settings.UpdateSettingsAct
import com.ivy.legacy.utils.getISOFormattedDateTime
import com.ivy.legacy.utils.ioThread
import com.ivy.legacy.utils.timeNowUTC
import com.ivy.legacy.utils.uiThread
import com.ivy.ui.ComposeViewModel
import com.ivy.wallet.domain.action.global.StartDayOfMonthAct
import com.ivy.wallet.domain.action.global.UpdateStartDayOfMonthAct
import com.ivy.wallet.domain.action.settings.SettingsAct
import com.ivy.widget.balance.WalletBalanceWidgetReceiver
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import javax.inject.Inject

@Stable
@SuppressLint("StaticFieldLeak")
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsDao: SettingsDao,
    private val ivyContext: IvyWalletCtx,
    private val logoutLogic: LogoutLogic,
    private val sharedPrefs: SharedPrefs,
    private val encryptedBackupDataUseCase: EncryptedBackupDataUseCase,
    private val startDayOfMonthAct: StartDayOfMonthAct,
    private val updateStartDayOfMonthAct: UpdateStartDayOfMonthAct,
    private val syncExchangeRatesUseCase: SyncExchangeRatesUseCase,
    private val settingsAct: SettingsAct,
    private val updateSettingsAct: UpdateSettingsAct,
    private val settingsWriter: WriteSettingsDao,
    private val exportCsvUseCase: ExportCsvUseCase,
    private val dailyStatementSchedulePreferences: DailyStatementSchedulePreferences,
    private val catchUpDailyStatements: CatchUpDailyStatementsUseCase,
    private val expenseReminderPreferences: ExpenseReminderPreferences,
    @ApplicationContext private val context: Context
) : ComposeViewModel<SettingsState, SettingsEvent>() {

    private val currencyCode = mutableStateOf("")
    private val name = mutableStateOf("")
    private val currentTheme = mutableStateOf<Theme>(Theme.AUTO)
    private val lockApp = mutableStateOf(false)
    private val showNotifications = mutableStateOf(true)
    private val dailyStatementsEnabled = mutableStateOf(true)
    private val dailyStatementGenerationTime = mutableStateOf("00:05")
    private val expenseRemindersEnabled = mutableStateOf(false)
    private val expenseRemindersPaused = mutableStateOf(false)
    private val expenseReminderActiveFrom = mutableStateOf("07:00")
    private val expenseReminderActiveUntil = mutableStateOf("22:00")
    private val expenseReminderActiveDays = mutableStateOf(DayOfWeek.values().toSet())
    private val hideCurrentBalance = mutableStateOf(false)
    private val hideIncome = mutableStateOf(false)
    private val treatTransfersAsIncomeExpense = mutableStateOf(false)
    private val startDateOfMonth = mutableIntStateOf(1)
    private val progressState = mutableStateOf(false)

    @Composable
    override fun uiState(): SettingsState {
        LaunchedEffect(Unit) {
            onStart()
        }

        return SettingsState(
            currencyCode = getCurrencyCode(),
            name = getName(),
            currentTheme = getCurrentTheme(),
            lockApp = getLockApp(),
            showNotifications = getShowNotifications(),
            dailyStatementsEnabled = dailyStatementsEnabled.value,
            dailyStatementGenerationTime = dailyStatementGenerationTime.value,
            expenseRemindersEnabled = expenseRemindersEnabled.value,
            expenseRemindersPaused = expenseRemindersPaused.value,
            expenseReminderActiveFrom = expenseReminderActiveFrom.value,
            expenseReminderActiveUntil = expenseReminderActiveUntil.value,
            expenseReminderActiveDays = expenseReminderActiveDays.value,
            hideCurrentBalance = getHideCurrentBalance(),
            treatTransfersAsIncomeExpense = getTreatTransfersAsIncomeExpense(),
            startDateOfMonth = getStartDateOfMonth(),
            progressState = getProgressState(),
            hideIncome = getHideIncome(),
            languageOptionVisible = isLanguageOptionVisible()
        )
    }

    private suspend fun onStart() {
        initializeCurrency()
        initializeName()
        initializeCurrentTheme()
        initializeLockApp()
        initializeShowNotifications()
        initializeDailyStatementSchedule()
        initializeExpenseReminderSettings()
        initializeHideCurrentBalance()
        initializeHideIncome()
        initializeTransfersAsIncomeExpense()
        initializeStartDateOfMonth()
    }

    private suspend fun initializeCurrency() {
        val settings = ioThread {
            settingsDao.findFirst()
        }

        currencyCode.value = settings.currency
    }

    private suspend fun initializeName() {
        val settings = ioThread {
            settingsDao.findFirst()
        }

        name.value = settings.name
    }

    private suspend fun initializeCurrentTheme() {
        currentTheme.value = settingsAct(Unit).theme
    }

    private fun initializeLockApp() {
        lockApp.value = sharedPrefs.getBoolean(SharedPrefs.APP_LOCK_ENABLED, false)
    }

    private fun initializeShowNotifications() {
        showNotifications.value = sharedPrefs.getBoolean(
            SharedPrefs.SHOW_NOTIFICATIONS, true
        )
    }

    private suspend fun initializeDailyStatementSchedule() {
        dailyStatementsEnabled.value = dailyStatementSchedulePreferences.isEnabled()
        dailyStatementGenerationTime.value =
            dailyStatementSchedulePreferences.generationTime().toString()
    }

    private suspend fun initializeExpenseReminderSettings() {
        val settings = expenseReminderPreferences.getSettings()
        expenseRemindersEnabled.value = settings.enabled
        expenseRemindersPaused.value = settings.paused
        expenseReminderActiveFrom.value = settings.activeFrom.toString()
        expenseReminderActiveUntil.value = settings.activeUntil.toString()
        expenseReminderActiveDays.value = settings.activeDays
    }

    private fun initializeHideCurrentBalance() {
        hideCurrentBalance.value =
            sharedPrefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false)
    }

    private fun initializeHideIncome() {
        hideIncome.value =
            sharedPrefs.getBoolean(SharedPrefs.HIDE_INCOME, false)
    }

    private fun initializeTransfersAsIncomeExpense() {
        treatTransfersAsIncomeExpense.value =
            sharedPrefs.getBoolean(SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE, false)
    }

    private suspend fun initializeStartDateOfMonth() {
        startDateOfMonth.intValue = startDayOfMonthAct(Unit)
    }

    @Composable
    private fun getCurrencyCode(): String {
        return currencyCode.value
    }

    @Composable
    private fun getName(): String {
        return name.value
    }

    @Composable
    private fun getCurrentTheme(): Theme {
        return currentTheme.value
    }

    @Composable
    private fun getLockApp(): Boolean {
        return lockApp.value
    }

    @Composable
    private fun getShowNotifications(): Boolean {
        return showNotifications.value
    }

    @Composable
    private fun getHideCurrentBalance(): Boolean {
        return hideCurrentBalance.value
    }

    @Composable
    private fun getHideIncome(): Boolean {
        return hideIncome.value
    }

    @Composable
    private fun getTreatTransfersAsIncomeExpense(): Boolean {
        return treatTransfersAsIncomeExpense.value
    }

    @Composable
    private fun getStartDateOfMonth(): String {
        return startDateOfMonth.intValue.toString()
    }

    @Composable
    private fun getProgressState(): Boolean {
        return progressState.value
    }

    private fun isLanguageOptionVisible(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }

    @Suppress("CyclomaticComplexMethod")
    override fun onEvent(event: SettingsEvent) {
        when (event) {
            is SettingsEvent.SetCurrency -> setCurrency(event.newCurrency)
            is SettingsEvent.SetName -> setName(event.newName)
            is SettingsEvent.ExportToCsv -> exportToCSV(event.rootScreen)
            is SettingsEvent.BackupData -> exportEncryptedBackup(event.rootScreen, event.passphrase)
            SettingsEvent.SwitchTheme -> switchTheme()
            is SettingsEvent.SetLockApp -> setLockApp(event.lockApp)
            is SettingsEvent.SetShowNotifications -> setShowNotifications(event.showNotifications)
            is SettingsEvent.SetDailyStatementsEnabled ->
                setDailyStatementsEnabled(event.enabled)
            is SettingsEvent.SetDailyStatementGenerationTime ->
                setDailyStatementGenerationTime(event.time)
            is SettingsEvent.SetExpenseRemindersEnabled -> setExpenseRemindersEnabled(event.enabled)
            is SettingsEvent.SetExpenseRemindersPaused -> setExpenseRemindersPaused(event.paused)
            is SettingsEvent.SetExpenseReminderHours ->
                setExpenseReminderHours(event.activeFrom, event.activeUntil)
            is SettingsEvent.SetExpenseReminderDay ->
                setExpenseReminderDay(event.day, event.active)
            SettingsEvent.SnoozeExpenseReminders -> snoozeExpenseReminders()
            is SettingsEvent.SetHideCurrentBalance -> setHideCurrentBalance(
                event.hideCurrentBalance
            )

            is SettingsEvent.SetHideIncome -> setHideIncome(
                event.hideIncome
            )

            is SettingsEvent.SetTransfersAsIncomeExpense -> setTransfersAsIncomeExpense(
                event.treatTransfersAsIncomeExpense
            )

            is SettingsEvent.SetStartDateOfMonth -> setStartDateOfMonth(event.startDate)

            SettingsEvent.DeleteCloudUserData -> deleteCloudUserData()
            SettingsEvent.DeleteAllUserData -> deleteAllUserData()
            SettingsEvent.SwitchLanguage -> switchLanguage()
        }
    }

    private fun setCurrency(newCurrency: String) {
        currencyCode.value = newCurrency

        viewModelScope.launch {
            ioThread {
                settingsWriter.save(
                    settingsDao.findFirst().copy(
                        currency = newCurrency
                    )
                )
                AssetCode.from(newCurrency).onRight {
                    syncExchangeRatesUseCase.sync(it)
                }
            }
        }
    }

    private fun setName(newName: String) {
        name.value = newName

        viewModelScope.launch {
            ioThread {
                settingsWriter.save(
                    settingsDao.findFirst().copy(
                        name = newName
                    )
                )
            }
        }
    }

    private fun exportToCSV(rootScreen: RootScreen) {
        ivyContext.createNewFile(
            "IvyWalletExport_${
                timeNowUTC().getISOFormattedDateTime()
            }.csv"
        ) { fileUri ->
            viewModelScope.launch {
                exportCsvUseCase.exportToFile(
                    outputFile = fileUri
                )

                rootScreen.shareCSVFile(
                    fileUri = fileUri
                )
            }
        }
    }

    private fun exportEncryptedBackup(rootScreen: RootScreen, passphrase: String) {
        ivyContext.createNewFile(
            "IvyWalletBackup_${
                timeNowUTC().getISOFormattedDateTime()
            }.ivybackup"
        ) { fileUri ->
            viewModelScope.launch(Dispatchers.IO) {
                val passphraseChars = passphrase.toCharArray()
                progressState.value = true
                try {
                    encryptedBackupDataUseCase.exportToFile(
                        destinationUri = fileUri,
                        passphrase = passphraseChars,
                    )
                    sharedPrefs.putBoolean(SharedPrefs.DATA_BACKUP_COMPLETED, true)
                    ivyContext.dataBackupCompleted = true

                    uiThread {
                        rootScreen.shareZipFile(fileUri = fileUri)
                    }
                } catch (exception: Exception) {
                    Log.e("SettingsViewModel", "Encrypted backup export failed", exception)
                } finally {
                    passphraseChars.fill(0.toChar())
                    progressState.value = false
                }
            }
        }
    }

    private fun switchTheme() {
        viewModelScope.launch {
            settingsAct.getSettingsWithNextTheme().run {
                updateSettingsAct(this)
                ivyContext.switchTheme(this.theme)
                currentTheme.value = this.theme
            }
        }
    }

    private fun setLockApp(lock: Boolean) {
        lockApp.value = lock

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.APP_LOCK_ENABLED, lock)
            refreshWidget(WalletBalanceWidgetReceiver::class.java)
        }
    }

    private fun setShowNotifications(notificationsShow: Boolean) {
        showNotifications.value = notificationsShow

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.SHOW_NOTIFICATIONS, notificationsShow)
        }
    }

    private fun setDailyStatementsEnabled(enabled: Boolean) {
        dailyStatementsEnabled.value = enabled
        viewModelScope.launch(Dispatchers.IO) {
            try {
                dailyStatementSchedulePreferences.setEnabled(enabled)
                if (enabled) {
                    catchUpDailyStatements()
                }
            } catch (exception: Exception) {
                Log.e("SettingsViewModel", "Unable to update daily statement schedule", exception)
            } finally {
                context.sendBroadcast(
                    Intent(DailyStatementSchedulePreferences.ACTION_RESCHEDULE)
                        .setPackage(context.packageName)
                )
            }
        }
    }

    private fun setDailyStatementGenerationTime(time: LocalTime) {
        dailyStatementGenerationTime.value = time.toString()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                dailyStatementSchedulePreferences.setGenerationTime(time)
            } catch (exception: Exception) {
                Log.e("SettingsViewModel", "Unable to update daily statement generation time", exception)
            } finally {
                context.sendBroadcast(
                    Intent(DailyStatementSchedulePreferences.ACTION_RESCHEDULE)
                        .setPackage(context.packageName)
                )
            }
        }
    }

    private fun setExpenseRemindersEnabled(enabled: Boolean) {
        expenseRemindersEnabled.value = enabled
        persistExpenseReminderSettings()
    }

    private fun setExpenseRemindersPaused(paused: Boolean) {
        expenseRemindersPaused.value = paused
        persistExpenseReminderSettings()
    }

    private fun setExpenseReminderHours(activeFrom: LocalTime, activeUntil: LocalTime) {
        if (activeFrom.isAfter(activeUntil)) {
            Log.e("SettingsViewModel", "Expense reminder active hours cannot cross midnight")
            return
        }
        expenseReminderActiveFrom.value = activeFrom.toString()
        expenseReminderActiveUntil.value = activeUntil.toString()
        persistExpenseReminderSettings()
    }

    private fun setExpenseReminderDay(day: DayOfWeek, active: Boolean) {
        val updatedDays = expenseReminderActiveDays.value.toMutableSet().apply {
            if (active) add(day) else remove(day)
        }
        if (updatedDays.isEmpty()) {
            Log.e("SettingsViewModel", "At least one expense reminder weekday must remain active")
            return
        }
        expenseReminderActiveDays.value = updatedDays
        persistExpenseReminderSettings()
    }

    private fun snoozeExpenseReminders() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val snoozeUntil = Instant.now().plus(
                    Duration.ofHours(ExpenseReminderSchedule.DEFAULT_INTERVAL_HOURS),
                )
                expenseReminderPreferences.setSnoozedUntil(snoozeUntil)
            } catch (exception: Exception) {
                Log.e("SettingsViewModel", "Unable to snooze expense reminders", exception)
            } finally {
                requestExpenseReminderReschedule()
            }
        }
    }

    private fun persistExpenseReminderSettings() {
        val settings = ExpenseReminderSettings(
            enabled = expenseRemindersEnabled.value,
            paused = expenseRemindersPaused.value,
            activeFrom = LocalTime.parse(expenseReminderActiveFrom.value),
            activeUntil = LocalTime.parse(expenseReminderActiveUntil.value),
            activeDays = expenseReminderActiveDays.value,
        )
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existing = expenseReminderPreferences.getSettings()
                expenseReminderPreferences.updateSettings(
                    settings.copy(snoozedUntil = existing.snoozedUntil)
                )
            } catch (exception: Exception) {
                Log.e("SettingsViewModel", "Unable to update expense reminder settings", exception)
            } finally {
                requestExpenseReminderReschedule()
            }
        }
    }

    private fun requestExpenseReminderReschedule() {
        context.sendBroadcast(
            Intent(ExpenseReminderPreferences.ACTION_RESCHEDULE).setPackage(context.packageName)
        )
    }

    private fun setHideCurrentBalance(hideBalance: Boolean) {
        hideCurrentBalance.value = hideBalance

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, hideBalance)
        }
    }

    private fun setHideIncome(isHideIncome: Boolean) {
        hideIncome.value = isHideIncome

        viewModelScope.launch {
            sharedPrefs.putBoolean(SharedPrefs.HIDE_INCOME, isHideIncome)
        }
    }

    private fun setTransfersAsIncomeExpense(setTransfersAsIncomeExpense: Boolean) {
        treatTransfersAsIncomeExpense.value = setTransfersAsIncomeExpense

        viewModelScope.launch {
            sharedPrefs.putBoolean(
                SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE,
                treatTransfersAsIncomeExpense.value
            )
        }
    }

    private fun setStartDateOfMonth(startDate: Int) {
        viewModelScope.launch {
            when (val res = updateStartDayOfMonthAct(startDate)) {
                is Res.Err -> {}
                is Res.Ok -> {
                    startDateOfMonth.intValue = res.data
                }
            }
        }
    }

    private fun deleteCloudUserData() {
        viewModelScope.launch {
            cloudLogout()
        }
    }

    private fun cloudLogout() {
        viewModelScope.launch {
            logoutLogic.cloudLogout()
        }
    }

    private fun deleteAllUserData() {
        viewModelScope.launch {
            logout()
        }
    }

    private fun logout() {
        viewModelScope.launch {
            logoutLogic.logout()
        }
    }

    private fun switchLanguage() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS)
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.data = Uri.fromParts("package", context.packageName, null)
            context.applicationContext.startActivity(intent)
        }
    }
}
