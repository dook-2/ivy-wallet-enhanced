package com.ivy.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PassphraseBackupCipherTest {

    private val cipher = PassphraseBackupCipher()

    @Test
    fun encryptsAndDecryptsBackupBytes() {
        withTempDirectory { directory ->
            val original = ByteArray(180_000) { index -> (index % 251).toByte() }
            val plaintext = File(directory, "backup.zip").apply { writeBytes(original) }
            val encrypted = File(directory, "backup.ivybackup")
            val restored = File(directory, "restored.zip")
            val passphrase = "correct horse battery staple".toCharArray()

            cipher.encrypt(plaintext, encrypted, passphrase)
            cipher.decrypt(encrypted, restored, passphrase)

            assertTrue(encrypted.length() > original.size)
            assertArrayEquals(original, restored.readBytes())
        }
    }

    @Test
    fun wrongPassphraseFailsAndRemovesPartialPlaintext() {
        withTempDirectory { directory ->
            val plaintext = File(directory, "backup.zip").apply { writeText("private backup contents") }
            val encrypted = File(directory, "backup.ivybackup")
            val restored = File(directory, "restored.zip")
            cipher.encrypt(plaintext, encrypted, "correct horse battery staple".toCharArray())

            val failure = runCatching {
                cipher.decrypt(encrypted, restored, "incorrect passphrase".toCharArray())
            }.exceptionOrNull()

            assertTrue(failure is InvalidBackupPassphraseException)
            assertFalse(restored.exists())
        }
    }

    @Test
    fun modifiedCiphertextFailsAuthentication() {
        withTempDirectory { directory ->
            val plaintext = File(directory, "backup.zip").apply { writeText("private backup contents") }
            val encrypted = File(directory, "backup.ivybackup")
            val restored = File(directory, "restored.zip")
            cipher.encrypt(plaintext, encrypted, "correct horse battery staple".toCharArray())

            val bytes = encrypted.readBytes()
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x01).toByte()
            encrypted.writeBytes(bytes)

            val failure = runCatching {
                cipher.decrypt(encrypted, restored, "correct horse battery staple".toCharArray())
            }.exceptionOrNull()

            assertTrue(failure is InvalidBackupPassphraseException)
            assertFalse(restored.exists())
        }
    }

    @Test
    fun rejectsPassphrasesShorterThanTwelveCharacters() {
        withTempDirectory { directory ->
            val plaintext = File(directory, "backup.zip").apply { writeText("data") }
            val encrypted = File(directory, "backup.ivybackup")

            val failure = runCatching {
                cipher.encrypt(plaintext, encrypted, "short".toCharArray())
            }.exceptionOrNull()

            assertTrue(failure is IllegalArgumentException)
            assertFalse(encrypted.exists())
        }
    }

    @Test
    fun rejectsUnknownBackupFormat() {
        withTempDirectory { directory ->
            val encrypted = File(directory, "unknown.ivybackup").apply { writeBytes(ByteArray(64)) }
            val restored = File(directory, "restored.zip")

            val failure = runCatching {
                cipher.decrypt(encrypted, restored, "correct horse battery staple".toCharArray())
            }.exceptionOrNull()

            assertTrue(failure is IllegalArgumentException)
            assertFalse(restored.exists())
        }
    }

    private fun withTempDirectory(block: (File) -> Unit) {
        val directory = Files.createTempDirectory("ivy-backup-cipher-test").toFile()
        try {
            block(directory)
        } finally {
            directory.deleteRecursively()
        }
    }
}
