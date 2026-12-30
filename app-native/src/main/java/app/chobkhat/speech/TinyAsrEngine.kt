package app.chobkhat.speech

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owns one TinyASR model instance and one active Persian streaming session.
 * Calls into native code are serialized on background threads.
 */
class TinyAsrEngine(context: Context) : AutoCloseable {
    private val modelManager = TinyAsrModelManager(context.applicationContext)
    private var modelsHandle: Long = 0L
    private var sessionHandle: Long = 0L
    private val committed = StringBuilder()
    private val loadMutex = Mutex()

    val isLoaded: Boolean get() = modelsHandle != 0L
    val isListening: Boolean get() = sessionHandle != 0L

    suspend fun load(onProgress: (String, Long, Long) -> Unit = { _, _, _ -> }) {
        loadMutex.withLock {
            withContext(Dispatchers.IO) {
                if (modelsHandle != 0L) return@withContext
                val files = modelManager.ensureInstalled(onProgress)
                val handle = TinyAsrNative.nativeLoad(files.asrFile.absolutePath, files.vadFile.absolutePath)
                check(handle != 0L) {
                    TinyAsrNative.nativeLastError().ifBlank { "بارگذاری موتور تشخیص گفتار ناموفق بود." }
                }
                modelsHandle = handle
            }
        }
    }

    suspend fun start() = withContext(Dispatchers.IO) {
        check(modelsHandle != 0L) { "ابتدا مدل گفتار را بارگذاری کن." }
        check(sessionHandle == 0L) { "جلسه تشخیص گفتار از قبل فعال است." }
        committed.setLength(0)
        val handle = TinyAsrNative.nativeNewSession(modelsHandle, "fa")
        check(handle != 0L) {
            TinyAsrNative.nativeLastError().ifBlank { "شروع تشخیص گفتار ناموفق بود." }
        }
        sessionHandle = handle
    }

    suspend fun push(pcm16LittleEndian: ByteArray, length: Int = pcm16LittleEndian.size): String =
        withContext(Dispatchers.Default) {
            check(sessionHandle != 0L) { "جلسه تشخیص گفتار فعال نیست." }
            require(length in 2..pcm16LittleEndian.size && length % 2 == 0)
            val events = TinyAsrNative.nativePushAudio(sessionHandle, pcm16LittleEndian, 0, length)
            applyEvents(events)
        }

    suspend fun finish(): String = withContext(Dispatchers.Default) {
        if (sessionHandle == 0L) return@withContext committed.toString()
        val handle = sessionHandle
        sessionHandle = 0L
        try {
            applyEvents(TinyAsrNative.nativeFinishSession(handle))
        } finally {
            TinyAsrNative.nativeFreeSession(handle)
        }
    }

    private fun applyEvents(json: String?): String {
        if (json.isNullOrBlank()) return committed.toString()
        val events = JSONArray(json)
        var partial = ""
        for (index in 0 until events.length()) {
            val event = events.optJSONObject(index) ?: continue
            when (event.optString("type")) {
                "commit" -> appendWords(event.optJSONArray("words"))
                "partial" -> {
                    val open = wordsText(event.optJSONArray("open"))
                    val tail = wordsText(event.optJSONArray("tail"))
                    partial = listOf(open, tail).filter { it.isNotBlank() }.joinToString(" ")
                }
                "replace" -> {
                    val replacement = wordsText(event.optJSONArray("words"))
                    if (replacement.isNotBlank()) {
                        committed.setLength(0)
                        committed.append(replacement)
                    }
                }
            }
        }
        return if (partial.isBlank()) committed.toString()
        else listOf(committed.toString(), partial).filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun appendWords(words: JSONArray?) {
        val text = wordsText(words)
        if (text.isBlank()) return
        if (committed.isNotEmpty() && !committed.last().isWhitespace()) committed.append(' ')
        committed.append(text)
    }

    private fun wordsText(words: JSONArray?): String {
        if (words == null) return ""
        val output = StringBuilder()
        for (index in 0 until words.length()) {
            val word = words.optJSONObject(index)?.optString("text").orEmpty()
            if (word.isBlank()) continue
            if (output.isNotEmpty() && !word.startsWith("\n") && !word.startsWith("،") &&
                !word.startsWith(".") && !word.startsWith("؟") && !word.startsWith("!") &&
                !word.startsWith("؛") && !word.startsWith(":")) output.append(' ')
            output.append(word)
        }
        return output.toString().trim()
    }

    fun cancelSession() {
        val session = sessionHandle
        sessionHandle = 0L
        if (session != 0L) TinyAsrNative.nativeFreeSession(session)
    }

    override fun close() {
        cancelSession()
        val models = modelsHandle
        modelsHandle = 0L
        if (models != 0L) TinyAsrNative.nativeFreeModels(models)
    }
}
