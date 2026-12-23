package com.ivy.data.backup

import android.content.Context
import android.net.Uri
import com.ivy.base.threading.DispatchersProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import javax.inject.Inject

/**
 * Coordinates portable encrypted backup files while reusing Ivy's existing
 * backup serialization and import compatibility implementation.
 *
 * Plaintext archives are kept only in the app's no-backup temporary directory
 * and are deleted on both success and failure.
 */
class EncryptedBackupDataUseCase @Inject constructor(
    private val backupDataUseCase: BackupDataUseCase,
    private val backupCipher: PassphraseBackupCipher,
    @ApplicationContext private val context: Context,
    private val dispatchersProvider: DispatchersProvider,
) {
    suspend fun exportToFile(
        destinationUri: Uri,
        passphrase: CharArray,
    ) = withContext(dispatchersProvider.io) {
        val plaintextZip = File.createTempFile("ivy-plain-", ".zip", context.noBackupFilesDir)
        val encryptedFile = File.createTempFile("ivy-encrypted-", ".ivybackup", context.noBackupFilesDir)
        try {
            // BackupDataUseCase clears cacheDir after exporting. Keep our staging
            // archive outside cacheDir so that cleanup cannot remove it prematurely.
            backupDataUseCase.exportToFile(Uri.fromFile(plaintextZip))
            backupCipher.encrypt(plaintextZip, encryptedFile, passphrase)
            val output = requireNotNull(context.contentResolver.openOutputStream(destinationUri)) {
                "Unable to open the selected backup destination"
            }
            output.use { destination ->
                FileInputStream(encryptedFile).use { source -> source.copyTo(destination) }
            }
        } finally {
            plaintextZip.delete()
            encryptedFile.delete()
        }
    }

    suspend fun importBackupFile(
        encryptedBackupUri: Uri,
        passphrase: CharArray,
        onProgress: suspend (progressPercent: Double) -> Unit = {},
    ): ImportResult = withContext(dispatchersProvider.io) {
        val encryptedFile = File.createTempFile("ivy-import-", ".ivybackup", context.noBackupFilesDir)
        val plaintextZip = File.createTempFile("ivy-restored-", ".zip", context.noBackupFilesDir)
        try {
            val input = requireNotNull(context.contentResolver.openInputStream(encryptedBackupUri)) {
                "Unable to open the selected encrypted backup"
            }
            input.use { source ->
                FileOutputStream(encryptedFile).use { destination -> source.copyTo(destination) }
            }

            // GCM authentication completes before the existing importer receives
            // the plaintext archive. A wrong passphrase or tampered file is never imported.
            backupCipher.decrypt(encryptedFile, plaintextZip, passphrase)
            backupDataUseCase.importBackupFile(
                backupFileUri = Uri.fromFile(plaintextZip),
                onProgress = onProgress,
                failOnError = true,
            )
        } finally {
            encryptedFile.delete()
            plaintextZip.delete()
        }
    }
}
