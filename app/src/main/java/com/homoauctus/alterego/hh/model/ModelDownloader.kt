package com.homoauctus.alterego.hh.model

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.security.MessageDigest

/**
 * Downloads the model into app-private storage and keeps it only if its SHA-256 matches. Writes to `<name>.part`
 * first, so an interrupted or corrupted download never replaces a good file.
 */
object ModelDownloader {
    const val MAX_BYTES = 1_200_000_000L

    sealed class Outcome {
        data class Done(val file: File) : Outcome()
        data class Failed(val reason: String) : Outcome()
    }

    fun download(
        url: String,
        dest: File,
        expectedSha256: String,
        maxBytes: Long = MAX_BYTES,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Outcome {
        if (!url.startsWith("https://")) return Outcome.Failed("the model must be downloaded over https")
        return fetch(url, dest, expectedSha256, maxBytes, onProgress)
    }

    /** Transport-agnostic core; `download` only admits https. Kept internal so tests can use local files. */
    internal fun fetch(
        url: String,
        dest: File,
        expectedSha256: String,
        maxBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ): Outcome {
        val part = File(dest.parentFile, dest.name + ".part")
        part.delete()
        try {
            val conn: URLConnection = URL(url).openConnection().apply {
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            if (conn is HttpURLConnection && conn.responseCode !in 200..299) {
                return Outcome.Failed("server answered ${conn.responseCode}")
            }
            val total = conn.contentLengthLong
            if (total > maxBytes) return Outcome.Failed("file is larger than the allowed size")

            val digest = MessageDigest.getInstance("SHA-256")
            val written = conn.getInputStream().use { input -> copy(input, part, digest, maxBytes, total, onProgress) }
            if (written < 0) {
                part.delete()
                return Outcome.Failed("file is larger than the allowed size")
            }

            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                part.delete()
                return Outcome.Failed("checksum does not match the published model")
            }
            if (dest.exists() && !dest.delete()) return Outcome.Failed("cannot replace the existing model file")
            if (!part.renameTo(dest)) {
                part.delete()
                return Outcome.Failed("cannot move the downloaded file into place")
            }
            return Outcome.Done(dest)
        } catch (e: IOException) {
            part.delete()
            return Outcome.Failed("network error: ${e.javaClass.simpleName}")
        }
    }

    /** Returns bytes written, or -1 when the limit was exceeded. */
    private fun copy(
        input: InputStream,
        to: File,
        digest: MessageDigest,
        maxBytes: Long,
        total: Long,
        onProgress: (Long, Long) -> Unit,
    ): Long {
        var written = 0L
        val buffer = ByteArray(64 * 1024)
        to.outputStream().use { out ->
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                written += n
                if (written > maxBytes) return -1
                digest.update(buffer, 0, n)
                out.write(buffer, 0, n)
                onProgress(written, total)
            }
        }
        return written
    }
}
