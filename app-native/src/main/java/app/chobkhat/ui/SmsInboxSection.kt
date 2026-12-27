package app.chobkhat.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.chobkhat.data.local.DatabaseProvider
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
fun SmsInboxSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val messages by db.smsInbox().observeUnreviewed().collectAsState(initial = emptyList())
    var hasPermission by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) }
    var hasReadPermission by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        hasPermission = grants[Manifest.permission.RECEIVE_SMS] == true || context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        hasReadPermission = grants[Manifest.permission.READ_SMS] == true || context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("پیامک‌های تراکنشی بررسی‌نشده", style = MaterialTheme.typography.titleLarge)
            if (messages.isNotEmpty()) Text(messages.size.toString(), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge)
        }
        if (!hasPermission || !hasReadPermission) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("برای دریافت پیامک‌های بانکی و انتخاب فرستنده از پیامک‌های قبلی، اجازه دریافت و خواندن پیامک لازم است.",
                        style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { permissionLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)) }) {
                        Text("فعال‌کردن دسترسی پیامک")
                    }
                }
            }
        } else if (messages.isEmpty()) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text("پیامک بررسی‌نشده‌ای وجود ندارد.", Modifier.padding(14.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            messages.forEach { message ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(message.sender.ifBlank { "فرستنده نامشخص" }, style = MaterialTheme.typography.titleSmall)
                            Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(message.receivedAt)),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (message.accountId == null) {
                            Text(
                                "حساب نامشخص؛ شماره حساب این پیامک با حساب‌های معرفی‌شده تطبیق داده نشد و به هیچ حسابی متصل نشده است.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Text(message.body, style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = {
                            scope.launch { db.smsInbox().markReviewed(message.id) }
                        }) { Text("علامت‌گذاری به‌عنوان بررسی‌شده") }
                    }
                }
            }
        }
    }
}
