package app.chobkhat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.chobkhat.ui.ChobKhatApp
import app.chobkhat.ui.theme.ChobKhatTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        CrashLog.install(applicationContext)
        super.onCreate(savedInstanceState)
        setContent {
            ChobKhatTheme {
                ChobKhatApp()
            }
        }
    }
}
