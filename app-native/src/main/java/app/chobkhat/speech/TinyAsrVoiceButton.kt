package app.chobkhat.speech

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

/**
 * Reusable Persian voice-dictation control for Compose text fields.
 * The first tap downloads and verifies the models; subsequent use is offline.
 */
@Composable
fun TinyAsrVoiceButton(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember(context) { TinyAsrRecorder(TinyAsrRuntime.engine(context)) }
    var recording by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }

    DisposableEffect(recorder) {
        onDispose { recorder.close() }
    }

    fun beginRecording() {
        scope.launch {
            loading = true
            runCatching {
                recorder.start(
                    scope = scope,
                    // TinyASR emits cumulative snapshots. Replace the live dictation
                    // segment instead of appending each snapshot to the field.
                    onText = { transcript ->
                        val spoken = transcript.trim()
                        if (spoken.isNotEmpty()) {
                            val prefix = value.trimEnd()
                            val separator = if (prefix.isEmpty()) "" else " "
                            onValueChange(prefix + separator + spoken)
                        }
                    },
                    onProgress = { _, _, _ -> },
                    onError = { error ->
                        recording = false
                        Toast.makeText(context, error.message ?: "خطا در تشخیص گفتار", Toast.LENGTH_LONG).show()
                    }
                )
            }.onSuccess {
                recording = true
            }.onFailure { error ->
                Toast.makeText(context, error.message ?: "راه‌اندازی تایپ صوتی ناموفق بود", Toast.LENGTH_LONG).show()
            }
            loading = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) beginRecording()
        else Toast.makeText(context, "برای تایپ صوتی باید اجازه استفاده از میکروفون را بدهی.", Toast.LENGTH_LONG).show()
    }

    IconButton(
        modifier = modifier,
        enabled = !loading,
        onClick = {
            if (recording) {
                scope.launch {
                    loading = true
                    runCatching { recorder.stop() }
                        .onSuccess { finalText ->
                            val cleanText = finalText.trim()
                            if (cleanText.isNotEmpty()) {
                                val prefix = value.trimEnd()
                                val separator = if (prefix.isEmpty()) "" else " "
                                onValueChange(prefix + separator + cleanText)
                            }
                        }
                        .onFailure { error ->
                            Toast.makeText(context, error.message ?: "پایان تشخیص گفتار ناموفق بود", Toast.LENGTH_LONG).show()
                        }
                    recording = false
                    loading = false
                }
            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                beginRecording()
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    ) {
        when {
            loading -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            recording -> Icon(Icons.Outlined.Stop, contentDescription = "پایان تایپ صوتی")
            else -> Icon(Icons.Outlined.Mic, contentDescription = "شروع تایپ صوتی")
        }
    }
}
