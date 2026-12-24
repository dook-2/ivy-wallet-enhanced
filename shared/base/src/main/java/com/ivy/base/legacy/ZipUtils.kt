@file:Suppress("CyclomaticComplexMethod", "NestedBlockDepth", "ComplexCondition")

package com.ivy.base.legacy

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val ModeWrite = "w"
private const val ModeRead = "r"
private const val MaxZipEntries = 10_000
private const val MaxUncompressedBytes = 512L * 1024L * 1024L
private const val CopyBufferSize = 64 * 1024

fun zip(context: Context, zipFile: Uri, files: List<File>) {
    context.contentResolver.openFileDescriptor(zipFile, ModeWrite).use { descriptor ->
        descriptor?.fileDescriptor?.let {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(it))).use { outStream ->
                zip(outStream, files)
            }
        }
    }
}

/** Writes a ZIP archive directly to an app-private file. */
fun zip(zipFile: File, files: List<File>) {
    zipFile.parentFile?.mkdirs()
    ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { outStream ->
        zip(outStream, files)
    }
}

private fun zip(
    outStream: ZipOutputStream,
    files: List<File>,
    includeParentFolder: Boolean = false
) {
    files.forEach { file ->
        if (file.isDirectory) {
            file.mkdir()
            zip(outStream, file.listFiles()?.toList() ?: emptyList(), includeParentFolder = true)
        } else {
            val fileLoc: String =
                if (file.parent.isNullOrEmpty() || !includeParentFolder) {
                    file.name
                } else {
                    (file.parent!!).substring(
                        file.parent!!.lastIndexOf("/")
                    ) + "/" + file.name
                }

            outStream.putNextEntry(ZipEntry(fileLoc))
            BufferedInputStream(FileInputStream(file)).use { inStream ->
                inStream.copyTo(outStream)
            }
        }
    }
}

fun unzip(context: Context, zipFile: Uri, location: File) {
    context.contentResolver.openFileDescriptor(zipFile, ModeRead).use { descriptor ->
        descriptor?.fileDescriptor?.let {
            unzip(FileInputStream(it), location)
        }
    }
}

/**
 * Extracts archives only beneath the requested directory. Rejects path traversal,
 * duplicate output paths, excessive entry counts and oversized expanded archives.
 */
@Suppress("ThrowsCount")
fun unzip(fileInputStream: FileInputStream, location: File) {
    ZipInputStream(BufferedInputStream(fileInputStream)).use { zipInputStream ->
        if (location.exists() && !location.isDirectory) {
            throw IllegalStateException("Location file must be directory or not exist")
        }
        if (!location.isDirectory && !location.mkdirs()) {
            throw IOException("Unable to create extraction directory")
        }

        val root = location.canonicalFile.toPath()
        val extractedPaths = HashSet<String>()
        val buffer = ByteArray(CopyBufferSize)
        var entryCount = 0
        var totalBytes = 0L

        while (true) {
            val entry = zipInputStream.nextEntry ?: break
            entryCount++
            if (entryCount > MaxZipEntries) {
                throw IOException("ZIP archive contains too many entries")
            }

            // ZIP entry names must be relative paths using ZIP's forward-slash
            // separator. File(parent, child) can reinterpret a leading slash as
            // a child path on some JVMs, so canonical containment alone is not
            // sufficient to reject absolute archive entries.
            val entryName = entry.name
            if (
                entryName.startsWith("/") ||
                entryName.startsWith("\\") ||
                entryName.contains('\\') ||
                Regex("^[A-Za-z]:").containsMatchIn(entryName)
            ) {
                throw IOException("ZIP archive contains an absolute or platform-specific path")
            }

            val output = File(location, entryName).canonicalFile
            val outputPath = output.toPath()
            if (!outputPath.startsWith(root) || outputPath == root) {
                throw IOException("ZIP entry attempts to write outside extraction directory")
            }
            if (!extractedPaths.add(outputPath.toString())) {
                throw IOException("ZIP archive contains duplicate output paths")
            }

            if (entry.isDirectory) {
                if (!output.isDirectory && !output.mkdirs()) {
                    throw IOException("Unable to create extracted directory")
                }
            } else {
                val parent = output.parentFile
                if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
                    throw IOException("Unable to create extracted parent directory")
                }
                BufferedOutputStream(FileOutputStream(output)).use { out ->
                    while (true) {
                        val read = zipInputStream.read(buffer)
                        if (read < 0) break
                        totalBytes += read
                        if (totalBytes > MaxUncompressedBytes) {
                            throw IOException("ZIP archive expands beyond the permitted size")
                        }
                        out.write(buffer, 0, read)
                    }
                }
            }
            zipInputStream.closeEntry()
        }
    }
}
