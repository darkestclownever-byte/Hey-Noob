package com.ultrahacker.heynoob.download

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/**
 * Extracts verified asset-pack archives.
 *
 * Security: guards against Zip-Slip by rejecting any entry whose canonical
 * path escapes the destination directory. Only extracts after the caller has
 * verified the archive's SHA-256.
 */
class ArchiveExtractor {

    @Throws(IOException::class)
    fun extractZip(archive: File, destDir: File): Boolean {
        if (!destDir.exists()) destDir.mkdirs()
        val destCanonical = destDir.canonicalPath

        ZipFile(archive).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val outFile = File(destDir, entry.name)
                val outCanonical = outFile.canonicalPath
                if (!outCanonical.startsWith(destCanonical + File.separator) &&
                    outCanonical != destCanonical
                ) {
                    // Zip-Slip attempt — abort the whole extraction.
                    throw IOException("Blocked path traversal in archive: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        outFile.outputStream().use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                }
            }
        }
        return true
    }
}