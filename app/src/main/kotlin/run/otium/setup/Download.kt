package run.otium.setup

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val TIMEOUT_MS = 15_000
private const val BUFFER_BYTES = 64 * 1024
private const val RANGE_NOT_SATISFIABLE = 416

/** What's smaller is as quickly read anew. A list's signature is, too: glued together from two versions it would end setup. */
private const val WORTH_RESUMING_BYTES = 1024 * 1024L

/**
 * Goes on with what an earlier try left in `part`. Whether it all fits together is for the caller's hash to say; a wrong one leaves no `part`, so the next try starts over.
 * `progress` gets how far it is, below 1, each time a hundredth is in; never if the server doesn't say how much there is.
 */
fun download(url: String, file: File, part: File = File("$file.part"), progress: (Float) -> Unit = {}) {
    val before = part.length().takeIf { it >= WORTH_RESUMING_BYTES } ?: 0L
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        if (before > 0) connection.setRequestProperty("Range", "bytes=$before-")
        val status = connection.responseCode
        if (status == RANGE_NOT_SATISFIABLE) part.delete()
        if (status != HttpURLConnection.HTTP_OK && status != HttpURLConnection.HTTP_PARTIAL) throw IOException("GET $url: HTTP $status")
        var done = if (status == HttpURLConnection.HTTP_PARTIAL) before else 0L
        // Reason: -1 if the server doesn't say
        val size = connection.contentLengthLong.let { if (it < 0) it else it + done }
        var shown = 0L
        connection.inputStream.use { input ->
            FileOutputStream(part, done > 0).use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    val hundredths = if (size > 0) done * 100 / size else 0
                    if (hundredths in shown + 1..99) {
                        shown = hundredths
                        progress(hundredths / 100f)
                    }
                }
            }
        }
    } finally {
        connection.disconnect()
    }
    if (!part.renameTo(file)) throw IOException("couldn't rename $part")
}
