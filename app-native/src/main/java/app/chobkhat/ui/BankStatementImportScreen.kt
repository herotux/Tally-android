package app.chobkhat.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import app.chobkhat.data.importer.BankStatementImporters
import app.chobkhat.data.importer.StatementParseResult
import app.chobkhat.data.importer.StatementUnit
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.DatabaseProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BankStatementImportScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val accounts by db.accounts().observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var selectedAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var accountMenu by remember { mutableStateOf(false) }
    var sourceUnit by remember { mutableStateOf<StatementUnit?>(null) }
    var parsed by remember { mutableStateOf<StatementParseResult?>(null) }
    var fileName by remember { mutableStateOf("") }
    var textInput by remember { mutableStateOf("") }
    var useText by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var importedCount by remember { mutableIntStateOf(0) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            busy = true; message = null
            try {
                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else "statement"
                } ?: "statement"
                val result = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        if (name.endsWith(".xlsx", true) || name.endsWith(".xlsm", true)) BankStatementImporters.parseXlsx(input)
                        else BankStatementImporters.parseCsv(input.bufferedReader(Charsets.UTF_8).readText())
                    } ?: error("فایل قابل خواندن نیست.")
                }
                fileName = name
                parsed = result
                useText = false
            } catch (e: Exception) { message = e.message ?: "خواندن فایل ناموفق بود." }
            finally { busy = false }
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("بازگشت") }
            Spacer(Modifier.width(8.dp))
            Text("واردسازی گردش حساب", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Text("فایل CSV کشاورزی، Excel کیوبانک یا متن جدولی", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        ExposedDropdownMenuBox(expanded = accountMenu, onExpandedChange = { accountMenu = it }) {
            OutlinedTextField(
                value = selectedAccount?.name ?: "انتخاب حساب مقصد",
                onValueChange = {}, readOnly = true, modifier = Modifier.fillMaxWidth().menuAnchor(),
                label = { Text("حساب مقصد") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(accountMenu) },
                shape = RoundedCornerShape(14.dp)
            )
            ExposedDropdownMenu(expanded = accountMenu, onDismissRequest = { accountMenu = false }) {
                accounts.filterNot { it.archived }.forEach { account ->
                    DropdownMenuItem(text = { Text(account.name) }, onClick = { selectedAccount = account; accountMenu = false })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !useText, onClick = { useText = false }, label = { Text("انتخاب فایل") })
            FilterChip(selected = useText, onClick = { useText = true }, label = { Text("ورود متن") })
        }
        if (useText) {
            OutlinedTextField(
                value = textInput, onValueChange = { textInput = it; parsed = null },
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                minLines = 5, maxLines = 9, label = { Text("متن خروجی گردش حساب") },
                placeholder = { Text("متن جدول را اینجا جای‌گذاری کن…") }
            )
            Button(onClick = {
                runCatching { BankStatementImporters.parseText(textInput) }
                    .onSuccess { parsed = it; fileName = "ورودی متنی"; message = null }
                    .onFailure { message = it.message ?: "قالب متن شناسایی نشد." }
            }, enabled = textInput.isNotBlank()) { Text("تحلیل متن") }
        } else {
            OutlinedButton(onClick = { picker.launch(arrayOf("text/csv", "text/comma-separated-values", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "*/*")) },
                modifier = Modifier.fillMaxWidth(), enabled = !busy) {
                Text(if (busy) "در حال خواندن فایل…" else if (fileName.isBlank()) "انتخاب فایل CSV یا XLSX" else "تغییر فایل: $fileName")
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("واحد مبلغ فایل", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = sourceUnit == StatementUnit.RIAL, onClick = { sourceUnit = StatementUnit.RIAL }, label = { Text("ریال") })
            FilterChip(selected = sourceUnit == StatementUnit.TOMAN, onClick = { sourceUnit = StatementUnit.TOMAN }, label = { Text("تومان") })
        }
        Text(if (sourceUnit == null) "واحد مبلغ را قبل از ثبت انتخاب کن." else "واحد مطابق خروجی بانک انتخاب شده؛ موجودی حساب تغییر نمی‌کند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        parsed?.let { result ->
            Spacer(Modifier.height(12.dp))
            Text("${result.bank} · ${result.rows.size} تراکنش", fontWeight = FontWeight.Bold)
            if (result.warnings.isNotEmpty()) result.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(result.rows) { row ->
                    Card(shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(11.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (row.direction.name == "INCOME") "واریز" else "برداشت", fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.weight(1f))
                                Text(row.amount.toString() + if (sourceUnit == StatementUnit.RIAL) " ریال" else " تومان")
                            }
                            if (row.description.isNotBlank()) Text(row.description, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            Text("${row.dateText}  ${row.timeText}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Button(onClick = {
                val account = selectedAccount ?: return@Button
                scope.launch {
                    busy = true; message = null
                    try {
                        val entities = withContext(Dispatchers.Default) { result.rows.map { BankStatementImporters.toEntity(account.id, account.currencyCode, requireNotNull(sourceUnit), it) } }
                        val inserted = db.withTransaction {
                            val fresh = entities.filter { db.transactions().get(it.id) == null }
                            db.transactions().insertAll(fresh)
                            fresh.size
                        }
                        importedCount = inserted
                        message = "واردسازی انجام شد: $inserted تراکنش جدید؛ ${entities.size - inserted} مورد تکراری نادیده گرفته شد."
                    } catch (e: Exception) { message = e.message ?: "ثبت تراکنش‌ها ناموفق بود." }
                    finally { busy = false }
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = selectedAccount != null && sourceUnit != null && result.rows.isNotEmpty() && !busy) {
                Text(if (busy) "در حال ثبت…" else "ثبت ${result.rows.size} تراکنش")
            }
        }
        message?.let { Text(it, color = if (importedCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(8.dp))
    }
}
