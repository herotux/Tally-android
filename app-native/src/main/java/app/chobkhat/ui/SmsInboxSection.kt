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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import app.chobkhat.data.sms.BankSmsAnalyzer
import app.chobkhat.data.sms.SmsImportManager
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun SmsInboxSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val messages by db.smsInbox().observeUnreviewed().collectAsState(initial = emptyList())
    val accounts by db.accounts().observeAll().collectAsState(initial = emptyList())
    var hasPermission by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) }
    var hasReadPermission by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        hasPermission = grants[Manifest.permission.RECEIVE_SMS] == true || context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        hasReadPermission = grants[Manifest.permission.READ_SMS] == true || context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("پیامک‌های بانکی", style = MaterialTheme.typography.titleLarge)
            if (messages.isNotEmpty()) Text(messages.size.toString(), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge)
        }
        Button(
            onClick = {
                scope.launch {
                    importing = true
                    importStatus = null
                    runCatching { SmsImportManager.importRecent(context, db) }
                        .onSuccess { importStatus = "تعداد $it پیامک اخیر بررسی شد؛ پیامک‌های تکراری دوباره ثبت نمی‌شوند." }
                        .onFailure { importStatus = it.localizedMessage ?: "ورود پیامک‌ها انجام نشد." }
                    importing = false
                }
            },
            enabled = hasReadPermission && !importing,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (importing) "در حال بررسی پیامک‌های قبلی…" else "واردکردن پیامک‌های قبلی") }
        importStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
                Text("پیامک بانکی بررسی‌نشده‌ای وجود ندارد.", Modifier.padding(14.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            messages.forEach { message ->
                val account = accounts.firstOrNull { it.id == message.accountId }
                val bankId = runCatching { JSONObject(account?.payloadJson ?: "{}").optString("bankId") }.getOrNull()
                val parsed = BankSmsAnalyzer.analyze(message.sender, message.body, bankId)
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(account?.name ?: message.sender.ifBlank { "فرستنده نامشخص" },
                                style = MaterialTheme.typography.titleSmall)
                            Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(message.receivedAt)),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (message.accountId == null) {
                            Text("حساب نامشخص؛ این پیامک به هیچ حسابی متصل نشده و تا زمان تعیین حساب قابل ثبت نیست.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (parsed != null) {
                            val isIncome = parsed.kind == "income"
                            Text(if (isIncome) "واریز شناسایی شد" else "برداشت شناسایی شد",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isIncome) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                            Text("مبلغ: ${parsed.amountMinor} ریال", style = MaterialTheme.typography.bodyMedium)
                            parsed.balanceAfterMinor?.let { Text("مانده پس از تراکنش: $it ریال", style = MaterialTheme.typography.bodySmall) }
                            Text("تحلیلگر: " + when (parsed.provider) {
                                "sepah" -> "بانک سپه"
                                "blu" -> "بلوبانک"
                                else -> "عمومی"
                            } + " · اطمینان: " + when (parsed.confidence) {
                                "high" -> "زیاد"
                                "medium" -> "متوسط"
                                else -> "پایین"
                            }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (account != null) {
                                Button(onClick = {
                                    scope.launch {
                                        error = null
                                        runCatching {
                                            db.withTransaction {
                                                val fresh = db.accounts().get(account.id)
                                                    ?: throw IllegalStateException("حساب انتخاب‌شده دیگر وجود ندارد.")
                                                val transactionId = "bank-sms-${message.id}"
                                                if (db.transactions().get(transactionId) == null) {
                                                    val signedAmount = if (isIncome) parsed.amountMinor else -parsed.amountMinor
                                                    val payload = JSONObject()
                                                        .put("category", "بانکی")
                                                        .put("description", message.body)
                                                        .put("bankProvider", parsed.provider)
                                                        .put("bankSmsId", message.id)
                                                        .put("bankBalanceAfterMinor", parsed.balanceAfterMinor ?: JSONObject.NULL)
                                                        .put("bankConfidence", parsed.confidence)
                                                        .toString()
                                                    db.transactions().upsert(TransactionEntity(
                                                        id = transactionId,
                                                        accountId = fresh.id,
                                                        title = parsed.title,
                                                        amountMinor = signedAmount,
                                                        occurredAtEpochMillis = message.receivedAt,
                                                        kind = parsed.kind,
                                                        payloadJson = payload
                                                    ))
                                                    db.accounts().adjustBalance(fresh.id, signedAmount)
                                                }
                                                db.smsInbox().markReviewed(message.id)
                                            }
                                        }.onFailure { error = it.localizedMessage ?: "ثبت تراکنش انجام نشد." }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("تأیید و ثبت تراکنش") }
                            }
                        } else {
                            Text("قالب این پیامک هنوز به‌طور مطمئن قابل تشخیص نیست؛ تراکنشی ثبت نمی‌شود.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(message.body, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = {
                            scope.launch { db.smsInbox().markReviewed(message.id) }
                        }, modifier = Modifier.fillMaxWidth()) { Text("نادیده‌گرفتن پیامک") }
                    }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
