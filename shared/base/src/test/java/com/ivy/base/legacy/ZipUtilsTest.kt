package com.ivy.base.legacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipUtilsTest {

    @Test
    fun extractsValidEntryWithinDestination() {
        withTempDirectory { root ->
            val archive = File(root, "valid.zip")
            writeZip(archive, "folder/data.json", "valid")
            val destination = File(root, "out")

            unzip(FileInputStream(archive), destination)

            assertEquals("valid", File(destination, "folder/data.json").readText())
        }
    }

    @Test
    fun writesAndReadsPrivateFileArchive() {
        withTempDirectory { root ->
            val source = File(root, "data.json").apply { writeText("{\"valid\":true}") }
            val archive = File(root, "backup.zip")
            val destination = File(root, "restored")

            zip(archive, listOf(source))
            unzip(FileInputStream(archive), destination)

            assertEquals(source.readText(), File(destination, source.name).readText())
        }
    }

    @Test
    fun rejectsParentDirectoryTraversal() {
        withTempDirectory { root ->
            val archive = File(root, "traversal.zip")
            writeZip(archive, "../escaped.txt", "must not escape")
            val destination = File(root, "out")

            val failure = runCatching {
                unzip(FileInputStream(archive), destination)
            }.exceptionOrNull()

            assertTrue(failure is java.io.IOException)
            assertFalse(File(root, "escaped.txt").exists())
        }
    }

    @Test
    fun rejectsAbsolutePathEntry() {
        withTempDirectory { root ->
            val archive = File(root, "absolute.zip")
            val outside = File(root.parentFile, "ivy-zip-test-escaped-${System.nanoTime()}.txt")
            writeZip(archive, outside.absolutePath, "must not escape")
            val destination = File(root, "out")

            val failure = runCatching {
                unzip(FileInputStream(archive), destination)
            }.exceptionOrNull()

            assertTrue(failure is java.io.IOException)
            assertFalse(outside.exists())
        }
    }

    private fun writeZip(file: File, entryName: String, value: String) {
        ZipOutputStream(file.outputStream()).use { output ->
            output.putNextEntry(ZipEntry(entryName))
            output.write(value.toByteArray())
            output.closeEntry()
        }
    }

    private fun withTempDirectory(block: (File) -> Unit) {
        val directory = Files.createTempDirectory("ivy-zip-test").toFile()
        try {
            block(directory)
        } finally {
            directory.deleteRecursively()
        }
    }
}
