package com.ivy.importdata.csvimport

import android.content.Context
import android.net.Uri
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.frp.test.TestIdlingResource
import com.ivy.legacy.domain.deprecated.logic.csv.CSVImporter
import com.ivy.legacy.domain.deprecated.logic.csv.model.ImportType
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.backup.EncryptedBackupDataUseCase
import com.ivy.legacy.utils.asLiveData
import com.ivy.base.legacy.getFileName
import com.ivy.navigation.ImportScreen
import com.ivy.navigation.Navigation
import com.ivy.onboarding.viewmodel.OnboardingViewModel
import com.ivy.wallet.domain.deprecated.logic.csv.CSVMapper
import com.ivy.wallet.domain.deprecated.logic.csv.CSVNormalizer
import com.ivy.data.file.FileSystem
import com.ivy.data.backup.ImportResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class ImportViewModel @Inject constructor(
    private val ivyContext: com.ivy.legacy.IvyWalletCtx,
    private val nav: Navigation,
    private val fileReader: FileSystem,
    private val csvNormalizer: CSVNormalizer,
    private val csvMapper: CSVMapper,
    private val csvImporter: CSVImporter,
    private val backupDataUseCase: BackupDataUseCase,
    private val encryptedBackupDataUseCase: EncryptedBackupDataUseCase
) : ViewModel() {
    private val _importStep = MutableLiveData<ImportStep>()
    val importStep = _importStep.asLiveData()

    private val _importType = MutableLiveData<ImportType>()
    val importType = _importType.asLiveData()

    private val _importProgressPercent = MutableLiveData<Int>()
    val importProgressPercent = _importProgressPercent.asLiveData()

    private val _importResult = MutableLiveData<ImportResult>()
    val importResult = _importResult.asLiveData()

    private val _importError = MutableLiveData<String?>()
    val importError = _importError.asLiveData()

    private var pendingEncryptedBackupUri: Uri? = null

    fun start(screen: ImportScreen) {
        nav.onBackPressed[screen] = {
            when (importStep.value) {
                ImportStep.IMPORT_FROM -> false
                ImportStep.INSTRUCTIONS -> {
                    _importStep.value = ImportStep.IMPORT_FROM
                    true
                }

                ImportStep.ENCRYPTED_BACKUP_PASSWORD -> {
                    pendingEncryptedBackupUri = null
                    _importError.value = null
                    _importStep.value = ImportStep.IMPORT_FROM
                    true
                }

                ImportStep.LOADING -> {
                    // do nothing, disable back
                    true
                }

                ImportStep.RESULT -> {
                    _importStep.value = ImportStep.IMPORT_FROM
                    true
                }

                null -> false
            }
        }
    }

    @ExperimentalStdlibApi
    fun uploadFile(context: Context) {
        val importType = importType.value ?: return

        ivyContext.openFile { fileUri ->
            viewModelScope.launch {
                if (hasEncryptedBackupExtension(context, fileUri)) {
                    pendingEncryptedBackupUri = fileUri
                    _importError.value = null
                    _importStep.value = ImportStep.ENCRYPTED_BACKUP_PASSWORD
                    return@launch
                }

                TestIdlingResource.increment()
                _importStep.value = ImportStep.LOADING
                try {
                    _importResult.value = if (hasCSVExtension(context, fileUri)) {
                        restoreCSVFile(fileUri = fileUri, importType = importType)
                    } else {
                        backupDataUseCase.importBackupFile(
                            backupFileUri = fileUri
                        ) { progressPercent ->
                            com.ivy.legacy.utils.uiThread {
                                _importProgressPercent.value =
                                    (progressPercent * 100).roundToInt()
                            }
                        }
                    }
                    _importStep.value = ImportStep.RESULT
                } finally {
                    TestIdlingResource.decrement()
                }
            }
        }
    }

    fun restoreEncryptedBackup(passphrase: String) {
        val backupUri = pendingEncryptedBackupUri ?: return
        viewModelScope.launch {
            val passphraseChars = passphrase.toCharArray()
            TestIdlingResource.increment()
            _importError.value = null
            _importStep.value = ImportStep.LOADING
            try {
                _importResult.value = encryptedBackupDataUseCase.importBackupFile(
                    encryptedBackupUri = backupUri,
                    passphrase = passphraseChars,
                ) { progressPercent ->
                    com.ivy.legacy.utils.uiThread {
                        _importProgressPercent.value = (progressPercent * 100).roundToInt()
                    }
                }
                _importStep.value = ImportStep.RESULT
            } catch (exception: Exception) {
                Timber.e(exception, "Encrypted backup restore failed")
                _importError.value =
                    "Unable to decrypt this backup. Check the passphrase and file integrity."
                _importStep.value = ImportStep.ENCRYPTED_BACKUP_PASSWORD
            } finally {
                passphraseChars.fill(0.toChar())
                TestIdlingResource.decrement()
            }
        }
    }

    fun cancelEncryptedBackupRestore() {
        pendingEncryptedBackupUri = null
        _importError.value = null
        _importStep.value = ImportStep.IMPORT_FROM
    }

    @ExperimentalStdlibApi
    private suspend fun restoreCSVFile(fileUri: Uri, importType: ImportType): ImportResult {
        return com.ivy.legacy.utils.ioThread {
            val rawCSV = fileReader.read(
                uri = fileUri,
                charset = when (importType) {
                    ImportType.IVY -> Charsets.UTF_16
                    else -> Charsets.UTF_8
                }
            ).getOrNull()
            if (rawCSV.isNullOrBlank()) {
                return@ioThread ImportResult(
                    rowsFound = 0,
                    transactionsImported = 0,
                    accountsImported = 0,
                    categoriesImported = 0,
                    failedRows = persistentListOf()
                )
            }

            val normalizedCSV = csvNormalizer.normalize(
                rawCSV = rawCSV,
                importType = importType
            )

            val mapping = csvMapper.mapping(
                type = importType,
                headerRow = normalizedCSV.split("\n").getOrNull(0)
            )

            return@ioThread try {
                val result = csvImporter.import(
                    csv = normalizedCSV,
                    rowMapping = mapping,
                    onProgress = { progressPercent ->
                        com.ivy.legacy.utils.uiThread {
                            _importProgressPercent.value =
                                (progressPercent * 100).roundToInt()
                        }
                    }
                )

                if (result.failedRows.isNotEmpty()) {
                    Timber.e("Import failed rows: ${result.failedRows}")
                }

                result
            } catch (e: Exception) {
                e.printStackTrace()
                ImportResult(
                    rowsFound = 0,
                    transactionsImported = 0,
                    accountsImported = 0,
                    categoriesImported = 0,
                    failedRows = persistentListOf()
                )
            }
        }
    }

    fun setImportType(importType: ImportType) {
        _importType.value = importType
        _importStep.value = ImportStep.INSTRUCTIONS
    }

    fun skip(
        screen: ImportScreen,
        onboardingViewModel: OnboardingViewModel
    ) {
        if (screen.launchedFromOnboarding) {
            onboardingViewModel.importSkip()
        }

        nav.back()
        resetState()
    }

    fun finish(
        screen: ImportScreen,
        onboardingViewModel: OnboardingViewModel
    ) {
        if (screen.launchedFromOnboarding) {
            val importSuccess = importResult.value?.transactionsImported?.let { it > 0 } ?: false
            onboardingViewModel.importFinished(
                success = importSuccess
            )
        }

        nav.back()
        resetState()
    }

    private fun resetState() {
        pendingEncryptedBackupUri = null
        _importError.value = null
        _importStep.value = ImportStep.IMPORT_FROM
    }

    private suspend fun hasEncryptedBackupExtension(
        context: Context,
        fileUri: Uri
    ): Boolean = com.ivy.legacy.utils.ioThread {
        val fileName = context.getFileName(fileUri)
        if (fileName?.endsWith(suffix = ".ivybackup", ignoreCase = true) == true) {
            return@ioThread true
        }

        // Some document providers omit or rewrite extensions. Detect the
        // authenticated container by its fixed magic header as a fallback.
        context.contentResolver.openInputStream(fileUri)?.use { input ->
            val expectedMagic = "IVYBKP01".toByteArray(Charsets.US_ASCII)
            val header = ByteArray(expectedMagic.size)
            var bytesRead = 0
            while (bytesRead < header.size) {
                val count = input.read(header, bytesRead, header.size - bytesRead)
                if (count < 0) break
                bytesRead += count
            }
            bytesRead == expectedMagic.size && header.contentEquals(expectedMagic)
        } ?: false
    }

    private suspend fun hasCSVExtension(
        context: Context,
        fileUri: Uri
    ): Boolean = com.ivy.legacy.utils.ioThread {
        val fileName = context.getFileName(fileUri)
        fileName?.endsWith(suffix = ".csv", ignoreCase = true) ?: false
    }
}
