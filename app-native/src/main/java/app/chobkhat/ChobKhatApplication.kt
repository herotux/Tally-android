package app.chobkhat

import android.app.Application
import app.chobkhat.speech.TinyAsrRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class ChobKhatApplication : Application() {
    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        TinyAsrRuntime.preload(this, warmupScope)
    }
}
