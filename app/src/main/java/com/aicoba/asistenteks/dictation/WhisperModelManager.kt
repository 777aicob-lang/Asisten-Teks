package com.aicoba.asistenteks.dictation

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Private model store with HTTP byte-range resume for interrupted downloads. */
class WhisperModelManager(context: Context) {
    private val root = File(context.filesDir, "models").apply { mkdirs() }
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun installed(): List<ModelInfo> = MODELS.mapNotNull { (name, bytes, url) ->
        File(root, "ggml-$name.bin").takeIf { it.isFile && it.length() > MIN_BYTES }?.let { ModelInfo(name, it, bytes, url) }
    }

    /** Re-tapping after a failure resumes from the saved .partial file when the server supports Range. */
    fun download(name: String, progress: (Long, Long) -> Unit, complete: (Result<File>) -> Unit) {
        val model = MODELS.firstOrNull { it.first == name } ?: run {
            main.post { complete(Result.failure(IllegalArgumentException("Unknown model"))) }
            return
        }
        worker.execute {
            val destination = File(root, "ggml-$name.bin")
            val partial = File(root, "ggml-$name.bin.partial")
            val result = runCatching {
                if (destination.isFile && destination.length() > MIN_BYTES) {
                    val existingSize = destination.length()
                    main.post { progress(existingSize, model.second) }
                    return@runCatching destination
                }

                var offset = partial.takeIf { it.isFile }?.length() ?: 0L
                var connection = openConnection(model.third, offset)
                var status = connection.responseCode
                if (status == HttpURLConnection.HTTP_REQUESTED_RANGE_NOT_SATISFIABLE && offset > 0L) {
                    val total = parseUnsatisfiedTotal(connection.getHeaderField("Content-Range"))
                    connection.disconnect()
                    if (total != null && partial.length() == total && total > MIN_BYTES) {
                        promote(partial, destination)
                        return@runCatching destination
                    }
                    // The server's object may have changed; restart cleanly once.
                    partial.delete()
                    offset = 0L
                    connection = openConnection(model.third, 0L)
                    status = connection.responseCode
                }
                if (status != HttpURLConnection.HTTP_OK && status != HttpURLConnection.HTTP_PARTIAL) {
                    connection.disconnect()
                    error("Model server returned HTTP $status")
                }

                val responseStart: Long
                val serverTotal: Long?
                if (status == HttpURLConnection.HTTP_PARTIAL) {
                    val range = parseContentRange(connection.getHeaderField("Content-Range"))
                        ?: error("Invalid byte-range response")
                    responseStart = range.first
                    serverTotal = range.third
                    if (responseStart != offset) error("Server resumed at the wrong byte")
                    val expectedSpan = range.second - range.first + 1L
                    val declaredSpan = connection.contentLengthLong
                    if (declaredSpan > 0L && declaredSpan != expectedSpan) error("Invalid partial response length")
                } else {
                    // A server ignoring Range returned the whole object; safely restart, don't append.
                    responseStart = 0L
                    serverTotal = connection.contentLengthLong.takeIf { it > 0L }
                    offset = 0L
                }

                val expectedTotal = serverTotal ?: model.second
                var downloaded = offset
                var lastReported = offset
                try {
                    connection.inputStream.use { input ->
                        FileOutputStream(partial, responseStart > 0L).use { fileOutput ->
                            val output = fileOutput.buffered()
                            val buffer = ByteArray(128 * 1024)
                            while (true) {
                                if (Thread.currentThread().isInterrupted) throw InterruptedException("Download interrupted")
                                val size = input.read(buffer)
                                if (size < 0) break
                                output.write(buffer, 0, size)
                                downloaded += size
                                if (downloaded - lastReported >= PROGRESS_STEP_BYTES) {
                                    lastReported = downloaded
                                    val current = downloaded
                                    main.post { progress(current, expectedTotal) }
                                }
                            }
                            output.flush()
                            fileOutput.fd.sync()
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                val actual = partial.length()
                main.post { progress(actual, expectedTotal) }
                if (actual <= MIN_BYTES) error("Downloaded model is incomplete; retry to resume")
                if (serverTotal != null && actual != serverTotal) error("Download stopped at $actual of $serverTotal bytes; retry to resume")
                promote(partial, destination)
                destination
            }
            // Keep partial data on failure/interruption; the next Download tap issues Range from its size.
            main.post { complete(result) }
        }
    }

    private fun openConnection(url: String, offset: Long): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 90_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "AsistenTeks-Android")
            if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
        }

    private fun parseContentRange(value: String?): Triple<Long, Long, Long?>? {
        val match = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)", RegexOption.IGNORE_CASE).matchEntire(value?.trim().orEmpty()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val total = match.groupValues[3].toLongOrNull()
        if (end < start || (total != null && end >= total)) return null
        return Triple(start, end, total)
    }

    private fun parseUnsatisfiedTotal(value: String?): Long? =
        Regex("bytes\\s+\\*/(\\d+)", RegexOption.IGNORE_CASE).matchEntire(value?.trim().orEmpty())?.groupValues?.get(1)?.toLongOrNull()

    private fun promote(partial: File, destination: File) {
        val staged = File(root, destination.name + ".ready")
        if (staged.exists()) staged.delete()
        if (!partial.renameTo(staged)) {
            partial.copyTo(staged, overwrite = true)
            partial.delete()
        }
        if (destination.exists() && !destination.delete()) error("Could not replace prior model")
        if (!staged.renameTo(destination)) {
            staged.copyTo(destination, overwrite = true)
            staged.delete()
        }
    }

    fun close() { worker.shutdownNow() }

    data class ModelInfo(val name: String, val file: File, val expectedBytes: Long, val url: String)

    private companion object {
        const val MIN_BYTES = 10_000_000L
        const val PROGRESS_STEP_BYTES = 1_048_576L
        val MODELS = listOf(
            Triple("small", 466_000_000L, "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small.bin"),
            Triple("medium", 1_500_000_000L, "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-medium.bin"),
        )
    }
}
