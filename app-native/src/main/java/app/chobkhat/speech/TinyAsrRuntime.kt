package app.chobkhat.speech

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * One process-wide TinyASR engine shared by every description field.
 * Model download/loading is warmed in the background when the app starts.
 */
object TinyAsrRuntime {
    @Volatile
    private var sharedEngine: TinyAsrEngine? = null

    fun engine(context: Context): TinyAsrEngine =
        sharedEngine ?: synchronized(this) {
            sharedEngine ?: TinyAsrEngine(context.applicationContext).also { sharedEngine = it }
        }

    fun preload(context: Context, scope: CoroutineScope) {
        scope.launch {
            runCatching { engine(context).load() }
        }
    }
}
