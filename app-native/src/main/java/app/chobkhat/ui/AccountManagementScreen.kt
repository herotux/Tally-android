package app.chobkhat.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.AccountSmsSenderEntity
import app.chobkhat.data.local.DatabaseProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SmsSenderPreview(val address: String, val body: String, val date: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountManagementScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val accounts by db.accounts().observeActive().collectAsState(initial = emptyList())
    var selectedAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var showNewAccount by remember { mutableStateOf(false) }
    var accountName by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("IRR") }
    var balance by remember { mutableStateOf("0") }
    var search by remember { mutableStateOf("") }
    var deviceSenders by remember { mutableStateOf<List<SmsSenderPreview>>(emptyList()) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var manualSender by remember { mutableStateOf("") }
    var showSenderPicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val selectedAccountId = selectedAccount?.id.orEmpty()
    val selectedSenders by db.accountSmsSenders().observeForAccount(selectedAccountId).collectAsState(initial = emptyList())

    fun loadSenders() {
        val projection = arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        val latest = linkedMapOf<String, SmsSenderPreview>()
        try {
            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI, projection, null, null, "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val addressIndex = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val bodyIndex = cursor.getColumnIndex(Telephony.Sms.BODY)
                val dateIndex = cursor.getColumnIndex(Telephony.Sms.DATE)
                while (cursor.moveToNext() && latest.size < 300) {
                    val address = cursor.getString(addressIndex)?.trim().orEmpty()
                    if (address.isNotBlank() && !latest.containsKey(address)) {
                        latest[address] = SmsSenderPreview(address, cursor.getString(bodyIndex).orEmpty(), cursor.getLong(dateIndex))
                    }
                }
            }
        } catch (_: SecurityException) {
            error = "اجازه خواندن پیامک‌ها داده نشده است."
        }
        deviceSenders = latest.values.toList()
    }

    val readPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val granted = grants[Manifest.permission.READ_SMS] == true && grants[Manifest.permission.RECEIVE_SMS] == true
        if (granted) {
            loadSenders()
            showSenderPicker = true
        } else error = "برای دریافت پیامک بانکی و دیدن شماره‌های فرستنده، هر دو اجازه لازم است."
    }

    Column(modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("حساب‌ها", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("مدیریت حساب و پیامک‌های بانکی", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { showNewAccount = true }) { Text("حساب جدید") }
        }
        if (accounts.isEmpty()) {
            Text("هنوز حسابی نساخته‌ای.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(accounts, key = { it.id }) { account ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { selectedAccount = account },
                        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(account.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("${account.currencyCode}  •  برای تنظیم پیامک بانکی لمس کن",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    if (showNewAccount) {
        AlertDialog(
            onDismissRequest = { showNewAccount = false },
            title = { Text("افزودن حساب") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(accountName, { accountName = it }, label = { Text("نام حساب") }, singleLine = true)
                    OutlinedTextField(currency, { currency = it.uppercase().take(3) }, label = { Text("واحد پول") }, singleLine = true)
                    OutlinedTextField(balance, { balance = it.filter(Char::isDigit) }, label = { Text("موجودی آغازین") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (accountName.isNotBlank()) {
                        val item = AccountEntity(
                            id = java.util.UUID.randomUUID().toString(),
                            name = accountName.trim(),
                            balanceMinor = balance.toLongOrNull() ?: 0L,
                            currencyCode = currency.ifBlank { "IRR" }
                        )
                        scope.launch {
                            db.accounts().upsert(item)
                            selectedAccount = item
                            accountName = ""; balance = "0"; currency = "IRR"
                            showNewAccount = false
                        }
                    }
                }) { Text("ذخیره") }
            },
            dismissButton = { TextButton(onClick = { showNewAccount = false }) { Text("انصراف") } }
        )
    }

    val account = selectedAccount
    if (account != null) {
        ModalBottomSheet(onDismissRequest = { selectedAccount = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(account.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("خواندن پیامک‌های بانکی", fontWeight = FontWeight.SemiBold)
                        Text("فقط پیامک شماره‌های متصل به این حساب پردازش می‌شود.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = selectedSenders.any { it.enabled }, onCheckedChange = { enabled ->
                        scope.launch {
                            db.accountSmsSenders().setEnabled(account.id, enabled)
                            if (enabled) {
                                val canRead = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
                                val canReceive = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
                                if (!canRead || !canReceive) {
                                    readPermission.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
                                } else if (selectedSenders.isEmpty()) {
                                    loadSenders(); showSenderPicker = true
                                }
                            }
                        }
                    })
                }
                Text("شماره‌های متصل", style = MaterialTheme.typography.titleSmall)
                selectedSenders.forEach { sender ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sender.sender, modifier = Modifier.weight(1f))
                        TextButton(onClick = { scope.launch { db.accountSmsSenders().remove(account.id, sender.sender) } }) {
                            Text("حذف")
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val canRead = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
                        val canReceive = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
                        if (canRead && canReceive) {
                            loadSenders(); showSenderPicker = true
                        } else readPermission.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
                    }) { Text("انتخاب از پیامک‌ها") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            db.accountSmsSenders().add(AccountSmsSenderEntity(account.id, "notification:blu"))
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }
                    }) { Text("بلو؛ دریافت اعلان") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(manualSender, { manualSender = it }, modifier = Modifier.weight(1f),
                        label = { Text("شماره فرستنده جدید") }, singleLine = true)
                    TextButton(onClick = {
                        val value = manualSender.trim()
                        if (value.isNotBlank()) scope.launch {
                            db.accountSmsSenders().add(AccountSmsSenderEntity(account.id, value))
                            manualSender = ""
                        }
                    }) { Text("افزودن") }
                }
                TextButton(onClick = { selectedAccount = null }) { Text("بستن") }
            }
        }
    }

    if (showSenderPicker && account != null) {
        ModalBottomSheet(onDismissRequest = { showSenderPicker = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("انتخاب شماره فرستنده", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("شماره‌ای را انتخاب کن که از آن پیامک واریز و برداشت دریافت می‌کنی.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(search, { search = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("جست‌وجوی شماره یا متن پیام") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(deviceSenders.filter { it.address.contains(search, true) || it.body.contains(search, true) },
                        key = { it.address }) { item ->
                        Row(Modifier.fillMaxWidth().clickable {
                            chosen = if (item.address in chosen) chosen - item.address else chosen + item.address
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = item.address in chosen, onCheckedChange = {
                                chosen = if (it) chosen + item.address else chosen - item.address
                            })
                            Column(Modifier.weight(1f)) {
                                Text(item.address, fontWeight = FontWeight.SemiBold)
                                Text(item.body.take(90), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                            }
                        }
                    }
                }
                Button(onClick = {
                    scope.launch {
                        chosen.forEach { db.accountSmsSenders().add(AccountSmsSenderEntity(account.id, it)) }
                        db.accountSmsSenders().setEnabled(account.id, true)
                        showSenderPicker = false
                        chosen = emptySet(); search = ""
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("ثبت شماره‌های انتخاب‌شده") }
            }
        }
    }
}
