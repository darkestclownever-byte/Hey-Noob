package com.ultrahacker.heynoob.security

import java.security.MessageDigest
import java.io.File
import java.io.InputStream

/**
 * Streamed file hashing. Used by the download manager to verify downloaded
 * asset packs against the manifest's expected SHA-256.
 */
object IntegrityCheck {

    fun sha256(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        var read = input.read(buf)
        while (read > 0) {
            md.update(buf, 0, read)
            read = input.read(buf)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256OfFile(path: String): String {
        File(path).inputStream().use { return sha256(it) }
    }

    fun verifyFile(path: String, expected: String): Boolean {
        return try {
            sha256OfFile(path).equals(expected, ignoreCase = true)
        } catch (t: Throwable) {
            false
        }
    }
}