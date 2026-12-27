package app.chobkhat.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
internal fun ReceiptAttachmentsEditor(
    imagePaths: List<String>,
    onChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cameraFile = remember { arrayOfNulls<File>(1) }
    val latestPaths = rememberUpdatedState(imagePaths)
    val latestOnChange = rememberUpdatedState(onChange)
    var attachmentError by remember { mutableStateOf("") }

    fun persist(uri: Uri, sourceFile: File? = null) {
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val directory = File(context.filesDir, "transaction-receipts").apply { mkdirs() }
                    val target = File(directory, "receipt-${UUID.randomUUID()}.jpg")
                    if (sourceFile != null) sourceFile.inputStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                    else context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                        ?: throw IllegalStateException("خواندن تصویر انتخاب‌شده ممکن نشد.")
                    target.absolutePath
                }
            }.onSuccess { saved ->
                latestOnChange.value(latestPaths.value + saved)
                attachmentError = ""
            }.onFailure { attachmentError = it.localizedMessage ?: "ذخیره تصویر رسید انجام نشد." }
        }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching { persist(uri) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val file = cameraFile[0]
        if (captured && file != null && file.exists()) runCatching { persist(Uri.fromFile(file), file) }
        else file?.delete()
        cameraFile[0] = null
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("تصویر رسید", style = MaterialTheme.typography.titleSmall)
        if (attachmentError.isNotBlank()) Text(attachmentError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val file = File(context.cacheDir, "receipt-${UUID.randomUUID()}.jpg")
                cameraFile[0] = file
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                camera.launch(uri)
            }) {
                Icon(Icons.Outlined.AddAPhoto, contentDescription = null)
                Text("دوربین")
            }
            OutlinedButton(onClick = { gallery.launch("image/*") }) {
                Icon(Icons.Outlined.Image, contentDescription = null)
                Text("گالری")
            }
        }
        if (imagePaths.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(imagePaths, key = { it }) { path ->
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(model = File(path), contentDescription = "تصویر رسید",
                                modifier = Modifier.size(76.dp).height(76.dp))
                            IconButton(onClick = { onChange(imagePaths - path) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "حذف تصویر")
                            }
                        }
                    }
                }
            }
        }
    }
}
