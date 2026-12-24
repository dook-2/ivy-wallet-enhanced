@file:Suppress("NestedBlockDepth")

package com.ivy.data.backup

import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject

/**
 * Portable authenticated encryption for user-managed backup files.
 *
 * Each file has a random salt and nonce. The passphrase is never persisted;
 * callers must request it again when restoring on this or another device.
 */
class PassphraseBackupCipher @Inject constructor() {

    fun encrypt(
        plaintextFile: File,
        encryptedFile: File,
        passphrase: CharArray,
    ) {
        require(plaintextFile.canonicalFile != encryptedFile.canonicalFile) {
            "Input and output files must be different"
        }
        require(passphrase.size >= MIN_PASSPHRASE_LENGTH) {
            "Use a backup passphrase with at least $MIN_PASSPHRASE_LENGTH characters"
        }

        encryptedFile.parentFile?.mkdirs()
        val salt = ByteArray(SALT_LENGTH).also(random::nextBytes)
        val nonce = ByteArray(NONCE_LENGTH).also(random::nextBytes)
        val header = createHeader(salt, nonce)
        val cipher = createCipher(Cipher.ENCRYPT_MODE, passphrase, salt, nonce, header)

        try {
            FileInputStream(plaintextFile).use { input ->
                FileOutputStream(encryptedFile).use { output ->
                    output.write(header)
                    process(input, output, cipher)
                }
            }
        } catch (exception: Exception) {
            encryptedFile.delete()
            throw exception
        }
    }

    /**
     * Decrypts to a temporary file. The caller must not import/use that file
     * until this method returns successfully, because GCM authenticates the
     * complete ciphertext only when doFinal() verifies the tag.
     */
    fun decrypt(
        encryptedFile: File,
        plaintextFile: File,
        passphrase: CharArray,
    ) {
        require(encryptedFile.canonicalFile != plaintextFile.canonicalFile) {
            "Input and output files must be different"
        }
        require(passphrase.isNotEmpty()) { "Backup passphrase must not be empty" }

        plaintextFile.parentFile?.mkdirs()
        try {
            FileInputStream(encryptedFile).use { fileInput ->
                val input = DataInputStream(fileInput)
                val header = ByteArray(HEADER_LENGTH)
                input.readFully(header)
                val parsed = parseHeader(header)
                val cipher = createCipher(
                    Cipher.DECRYPT_MODE,
                    passphrase,
                    parsed.salt,
                    parsed.nonce,
                    header,
                )
                FileOutputStream(plaintextFile).use { output ->
                    try {
                        process(input, output, cipher)
                    } catch (exception: AEADBadTagException) {
                        throw InvalidBackupPassphraseException(exception)
                    }
                }
            }
        } catch (exception: Exception) {
            plaintextFile.delete()
            throw exception
        }
    }

    private fun createCipher(
        mode: Int,
        passphrase: CharArray,
        salt: ByteArray,
        nonce: ByteArray,
        header: ByteArray,
    ): Cipher {
        val keySpec = PBEKeySpec(passphrase, salt, KDF_ITERATIONS, KEY_LENGTH_BITS)
        val keyBytes = try {
            SecretKeyFactory.getInstance(KDF_ALGORITHM)
                .generateSecret(keySpec)
                .encoded
        } finally {
            keySpec.clearPassword()
        }
        return try {
            Cipher.getInstance(CIPHER_TRANSFORMATION).apply {
                init(mode, SecretKeySpec(keyBytes, KEY_ALGORITHM), GCMParameterSpec(TAG_LENGTH_BITS, nonce))
                updateAAD(header)
            }
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun process(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        cipher: Cipher,
    ) {
        val buffer = ByteArray(BUFFER_SIZE)
        var read = input.read(buffer)
        while (read >= 0) {
            if (read > 0) {
                cipher.update(buffer, 0, read)?.let(output::write)
            }
            read = input.read(buffer)
        }
        cipher.doFinal()?.let(output::write)
    }

    private fun createHeader(salt: ByteArray, nonce: ByteArray): ByteArray =
        ByteBuffer.allocate(HEADER_LENGTH)
            .order(ByteOrder.BIG_ENDIAN)
            .put(MAGIC)
            .putInt(KDF_ITERATIONS)
            .put(salt)
            .put(nonce)
            .array()

    private fun parseHeader(header: ByteArray): Header {
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        val magic = ByteArray(MAGIC.size)
        buffer.get(magic)
        require(magic.contentEquals(MAGIC)) { "Unsupported or invalid encrypted backup file" }

        val iterations = buffer.int
        require(iterations == KDF_ITERATIONS) { "Unsupported encrypted backup key-derivation parameters" }

        val salt = ByteArray(SALT_LENGTH).also(buffer::get)
        val nonce = ByteArray(NONCE_LENGTH).also(buffer::get)
        return Header(salt, nonce)
    }

    private data class Header(
        val salt: ByteArray,
        val nonce: ByteArray,
    )

    companion object {
        private val MAGIC = "IVYBKP01".toByteArray(Charsets.US_ASCII)
        private const val HEADER_LENGTH = 8 + 4 + 16 + 12
        private const val SALT_LENGTH = 16
        private const val NONCE_LENGTH = 12
        private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val KDF_ITERATIONS = 600_000
        private const val KEY_LENGTH_BITS = 256
        private const val KEY_ALGORITHM = "AES"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_LENGTH_BITS = 128
        private const val BUFFER_SIZE = 64 * 1024
        private const val MIN_PASSPHRASE_LENGTH = 12
        private val random = SecureRandom()
    }
}

class InvalidBackupPassphraseException(cause: Throwable) :
    SecurityException("The backup passphrase is incorrect or the backup file is damaged", cause)
