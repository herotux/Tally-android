package app.chobkhat.speech

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Downloads the official Persian ASR pack and its Silero VAD dependency once.
 * Only compressed upstream artifacts are downloaded; extracted files stay private.
 */
class TinyAsrModelManager(context: Context) {
    data class InstalledModels(val asrFile: File, val vadFile: File)

    private val directory = File(context.noBackupFilesDir, "tinyasr").apply { mkdirs() }

    suspend fun ensureInstalled(onProgress: (String, Long, Long) -> Unit = { _, _, _ -> }): InstalledModels =
        withContext(Dispatchers.IO) {
            val asr = File(directory, "fa.tzf")
            val vad = File(directory, "silero_vad.onnx")
            if (!isValidAsr(asr)) {
                downloadAndExpand(
                    path = "models/fa.tzf.gz",
                    output = asr,
                    expectedSha256 = "88dce8f9af55e337f325834222808017fe5764a35e5a8ac52375b4779808e71f",
                    validateTinyAsrHeader = true,
                    onProgress = { done, total -> onProgress("دریافت مدل فارسی", done, total) }
                )
            }
            if (!vad.isFile || vad.length() == 0L) {
                downloadAndExpand(
                    path = "models/silero_vad.onnx.gz",
                    output = vad,
                    expectedSha256 = "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
                    validateTinyAsrHeader = false,
                    onProgress = { done, total -> onProgress("دریافت مدل تشخیص صدا", done, total) }
                )
            }
            InstalledModels(asr, vad)
        }

    private fun isValidAsr(file: File): Boolean {
        if (!file.isFile || file.length() <= 4L) return false
        return runCatching {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val header = ByteArray(4)
                input.readFully(header)
                header.toString(Charsets.US_ASCII) in VALID_TZF_HEADERS
            }
        }.getOrDefault(false)
    }

    private fun downloadAndExpand(
        path: String,
        output: File,
        expectedSha256: String,
        validateTinyAsrHeader: Boolean,
        onProgress: (Long, Long) -> Unit
    ) {
        val compressed = File(directory, "$path.part".replace('/', '_'))
        val expanded = File(output.parentFile, output.name + ".part")
        compressed.delete()
        expanded.delete()

        val connection = (URL("$BASE_URL/$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ChobKhat-TinyASR/1.0")
        }

        try {
            connection.connect()
            check(connection.responseCode in 200..299) {
                "دریافت مدل ناموفق بود: HTTP ${connection.responseCode}"
            }
            val total = connection.contentLengthLong.coerceAtLeast(-1L)
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(compressed).use { outputStream ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        outputStream.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        downloaded += count
                        onProgress(downloaded, total)
                    }
                    outputStream.fd.sync()
                }
            }
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            check(actualHash.equals(expectedSha256, ignoreCase = true)) {
                "اعتبارسنجی فایل مدل ناموفق بود؛ فایل دریافتی با نسخه رسمی مطابقت ندارد."
            }

            GZIPInputStream(BufferedInputStream(compressed.inputStream())).use { input ->
                FileOutputStream(expanded).use { outputStream ->
                    input.copyTo(outputStream)
                    outputStream.fd.sync()
                }
            }
            check(expanded.length() > 1024L) { "فایل مدل استخراج‌شده معتبر نیست." }

            if (validateTinyAsrHeader) {
                val header = DataInputStream(expanded.inputStream().buffered()).use { input ->
                    val bytes = ByteArray(4)
                    input.readFully(bytes)
                    bytes.toString(Charsets.US_ASCII)
                }
                check(header in VALID_TZF_HEADERS) {
                    val hex = header.toByteArray(Charsets.US_ASCII).joinToString(" ") { "%02X".format(it) }
                    "هدر مدل TinyASR معتبر نیست: $hex"
                }
            }

            if (output.exists()) output.delete()
            check(expanded.renameTo(output)) { "ذخیره مدل روی حافظه ناموفق بود." }
        } finally {
            connection.disconnect()
            compressed.delete()
            expanded.delete()
        }
    }

    private companion object {
        const val BASE_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main"
        val VALID_TZF_HEADERS = setOf("TZF1", "TZF2", "TZF3", "TZF4", "TZF5", "TZF6", "TZF7")
    }
}
