package app.chobkhat.speech

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owns one TinyASR model instance and one active Persian streaming session.
 * Calls into native code are serialized on the caller's IO thread.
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

