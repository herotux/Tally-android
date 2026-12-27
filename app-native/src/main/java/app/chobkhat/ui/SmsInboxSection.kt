package app.chobkhat.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.chobkhat.core.date.financeDateLabel
import app.chobkhat.core.date.financeNextMonth
import app.chobkhat.core.date.financeTodayDate
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.sms.SmsHistoryImporter
import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import java.util.Date
import kotlinx.coroutines.launch

@Composable
fun SmsInboxSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val messages by db.smsInbox().observeUnreviewed().collectAsState(initial = emptyList())
    var hasReceivePermission by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) }
    var hasReadPermission by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) }
    var startDate by rememberSaveable { mutableStateOf(financeNextMonth(financeTodayDate(), -1)) }
    var endDate by rememberSaveable { mutableStateOf(financeTodayDate()) }
    var showImportRange by rememberSaveable { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importSummary by remember { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        hasReceivePermission = grants[Manifest.permission.RECEIVE_SMS] == true ||
            context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        hasReadPermission = grants[Manifest.permission.READ_SMS] == true ||
            context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("پیامک‌های تراکنشی بررسی‌نشده", style = MaterialTheme.typography.titleLarge)
            if (messages.isNotEmpty()) Text(messages.size.toString(), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge)
        }

        if (!hasReadPermission || !hasReceivePermission) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "برای واردکردن پیامک‌های قبلی، دسترسی خواندن پیامک و برای دریافت خودکار پیامک‌های جدید، دسترسی دریافت پیامک لازم است.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
                    }) { Text("تنظیم دسترسی پیامک") }
                }
            }
        }

        if (hasReadPermission) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("ورود پیامک‌های قبلی", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "پیامک‌های بانکی صندوق گوشی را در بازه انتخابی می‌خواند. موارد تکراری و پیامک‌هایی که قبلاً بررسی شده‌اند دوباره وارد صف نمی‌شوند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { showImportRange = !showImportRange }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (showImportRange) "بستن انتخاب بازه" else "انتخاب بازه و بررسی پیامک‌ها")
                    }
                    if (showImportRange) {
                        JalaliDatePickerField(
                            value = startDate,
                            onValueChange = { startDate = it },
                            label = "از تاریخ",
                            modifier = Modifier.fillMaxWidth()
                        )
                        JalaliDatePickerField(
                            value = endDate,
                            onValueChange = { endDate = it },
                            label = "تا تاریخ",
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (startDate.isNotBlank() && endDate.isNotBlank() &&
                            app.chobkhat.core.date.financeDateMillis(startDate) != null &&
                            app.chobkhat.core.date.financeDateMillis(endDate) != null &&
                            app.chobkhat.core.date.financeDateMillis(startDate)!! > app.chobkhat.core.date.financeDateMillis(endDate)!!
                        ) {
                            Text("تاریخ شروع باید قبل از تاریخ پایان باشد.", color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = {
                                importing = true
                                importError = null
                                importSummary = null
                                scope.launch {
                                    runCatching { SmsHistoryImporter.importRange(context, startDate, endDate) }
                                        .onSuccess { result ->
                                            importSummary = if (result.linkedSenderCount == 0) {
                                                "هنوز فرستنده پیامک بانکی به هیچ حسابی متصل نشده است. ابتدا فرستنده بانک را در تنظیمات همان حساب ثبت کن."
                                            } else {
                                                "بررسی‌شده: ${result.scanned} پیامک • واردشده: ${result.imported} • تکراری/قبلاً ثبت‌شده: ${result.duplicates} • پیامک با فرستنده نامرتبط: ${result.ignoredSenders}"
                                            }
                                        }
                                        .onFailure { importError = it.message ?: "خواندن پیامک‌ها انجام نشد." }
                                    importing = false
                                }
                            },
                            enabled = !importing && startDate.isNotBlank() && endDate.isNotBlank() &&
                                app.chobkhat.core.date.financeDateMillis(startDate) != null &&
                                app.chobkhat.core.date.financeDateMillis(endDate) != null &&
                                app.chobkhat.core.date.financeDateMillis(startDate)!! <= app.chobkhat.core.date.financeDateMillis(endDate)!!,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (importing) "در حال بررسی پیامک‌ها…" else "شروع بررسی بازه") }
                    }
                    importSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                    importError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }
        }

        if (messages.isEmpty()) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text("پیامک بررسی‌نشده‌ای وجود ندارد.", Modifier.padding(14.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            messages.forEach { message ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(message.sender.ifBlank { "فرستنده نامشخص" }, style = MaterialTheme.typography.titleSmall)
                            Text(SimpleDateFormat("d MMM yyyy، HH:mm", ULocale("fa_IR@calendar=persian")).format(Date(message.receivedAt)),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
