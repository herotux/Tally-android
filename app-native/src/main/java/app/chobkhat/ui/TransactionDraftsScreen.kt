package app.chobkhat.ui

import android.Manifest
import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import app.chobkhat.core.format.formatAmount
import app.chobkhat.speech.TinyAsrVoiceButton
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionDraftEntity
import app.chobkhat.data.local.TransactionEntity
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDraftsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val drafts by db.transactionDrafts().observeAll().collectAsState(initial = emptyList())
    val accounts by db.accounts().observeActive().collectAsState(initial = emptyList())
    var editingId by remember { mutableStateOf<String?>(null) }
    var kind by remember { mutableStateOf("expense") }
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("سایر") }
    var description by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf("") }
    var targetAccountId by remember { mutableStateOf("") }
    var imagePaths by remember { mutableStateOf(emptyList<String>()) }
    var audioPath by remember { mutableStateOf("") }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showDateDialog by remember { mutableStateOf(false) }
    val dateLabel = remember(dateMillis) { SimpleDateFormat("EEEE d MMMM yyyy", ULocale("fa_IR@calendar=persian")).format(Date(dateMillis)) }
    var error by remember { mutableStateOf("") }
    var recording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var pendingAudioFile by remember { mutableStateOf<File?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun resetEditor() {
        editingId = null; kind = "expense"; title = ""; amountText = ""; category = "سایر"
        description = ""; accountId = accounts.firstOrNull()?.id.orEmpty()
        imagePaths = emptyList(); audioPath = ""; targetAccountId = ""; dateMillis = System.currentTimeMillis(); error = ""
    }
    fun openDraft(item: TransactionDraftEntity) {
        editingId = item.id; kind = item.kind; title = item.title; targetAccountId = item.targetAccountId
        amountText = item.amountMinor?.toString().orEmpty(); category = item.category
        description = item.description; accountId = item.accountId.ifBlank { accounts.firstOrNull()?.id.orEmpty() }
        imagePaths = runCatching { val a = JSONArray(item.imageUrisJson); (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) } }.getOrDefault(emptyList())
        audioPath = item.audioPath; dateMillis = item.occurredAtEpochMillis; error = ""
    }
    fun startRecording() {
        runCatching {
            val directory = File(context.filesDir, "transaction-drafts").apply { mkdirs() }
            val file = File(directory, "voice-${UUID.randomUUID()}.m4a")
            val newRecorder = MediaRecorder()
            newRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            newRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            newRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            newRecorder.setOutputFile(file.absolutePath)
            newRecorder.prepare()
            newRecorder.start()
            recorder = newRecorder; pendingAudioFile = file; recording = true; error = ""
        }.onFailure { error = it.localizedMessage ?: "شروع ضبط صدا ممکن نشد." }
    }
    fun stopRecording() {
        runCatching { recorder?.stop() }.onFailure { pendingAudioFile?.delete() }
        runCatching { recorder?.release() }
        recorder = null; recording = false
        audioPath = pendingAudioFile?.takeIf { it.exists() && it.length() > 0L }?.absolutePath.orEmpty()
        pendingAudioFile = null
    }
    val audioPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else error = "برای ضبط یادداشت صوتی، اجازه میکروفون لازم است."
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }; runCatching { recorder?.release() }
            runCatching { mediaPlayer?.release() }
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "بازگشت") }
            Column(Modifier.weight(1f)) {
                Text("پیش‌نویس‌های تراکنش", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${drafts.size} مورد برای تکمیل", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (editingId == null) Button(onClick = { resetEditor(); editingId = "new" }) { Text("پیش‌نویس جدید") }
        }
        if (editingId != null) {
            Column(Modifier.fillMaxSize().padding(top = 12.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (editingId == "new") "یادداشت مالی سریع" else "تکمیل پیش‌نویس", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = kind == "expense", onClick = { kind = "expense" }, label = { Text("هزینه") })
                    FilterChip(selected = kind == "income", onClick = { kind = "income" }, label = { Text("درآمد") })
                    FilterChip(selected = kind == "transfer", onClick = { kind = "transfer" }, label = { Text("انتقال") })
                }
                OutlinedTextField(title, { title = it }, modifier = Modifier.fillMaxWidth(), label = { Text("عنوان یا یادآوری") }, singleLine = true)
                OutlinedTextField(amountText, { amountText = it.map { ch ->
                    when (ch) {
                        in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                        in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                        else -> ch
                    }
                }.filter(Char::isDigit).joinToString("") }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("مبلغ (اختیاری تا زمان ثبت نهایی)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(category, { category = it }, modifier = Modifier.fillMaxWidth(), label = { Text("دسته‌بندی") }, singleLine = true)
                OutlinedTextField(description, { description = it }, modifier = Modifier.fillMaxWidth(), label = { Text("توضیحات") }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> description = if (description.isBlank()) recognized else description + " " + recognized.trim() }) }, minLines = 2)
                Surface(Modifier.fillMaxWidth().clickable { showDateDialog = true }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text("تاریخ تراکنش: $dateLabel  ·  تغییر تاریخ", Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                }
                if (accounts.isNotEmpty()) {
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text((if (kind == "transfer") "حساب مبدأ: " else "حساب: ") + (accounts.firstOrNull { it.id == accountId }?.name ?: "انتخاب حساب"))
                        }
                        DropdownMenu(expanded, { expanded = false }) {
                            accounts.forEach { account -> DropdownMenuItem(text = { Text(account.name) }, onClick = { accountId = account.id; expanded = false }) }
                        }
                    }
                    if (kind == "transfer") {
                        var targetExpanded by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(onClick = { targetExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("حساب مقصد: " + (accounts.firstOrNull { it.id == targetAccountId }?.name ?: "انتخاب حساب مقصد"))
                            }
                            DropdownMenu(expanded = targetExpanded, onDismissRequest = { targetExpanded = false }) {
                                accounts.filter { it.id != accountId }.forEach { account ->
                                    DropdownMenuItem(text = { Text(account.name) }, onClick = { targetAccountId = account.id; targetExpanded = false })
                                }
                            }
                        }
                    }
                }
                ReceiptAttachmentsEditor(imagePaths, { imagePaths = it })
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("یادداشت صوتی", style = MaterialTheme.typography.titleSmall)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (recording) {
                                Button(onClick = { stopRecording() }) { Icon(Icons.Outlined.Stop, contentDescription = null); Text("پایان ضبط") }
                                Text("در حال ضبط…", color = MaterialTheme.colorScheme.error)
                            } else {
                                OutlinedButton(onClick = {
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
                                    else audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                                }) { Icon(Icons.Outlined.Mic, contentDescription = null); Text(if (audioPath.isBlank()) "ضبط صدا" else "ضبط مجدد") }
                                if (audioPath.isNotBlank()) {
                                    IconButton(onClick = {
                                        runCatching {
                                            mediaPlayer?.release()
                                            mediaPlayer = MediaPlayer().apply {
                                                setDataSource(audioPath); setOnCompletionListener { it.release(); mediaPlayer = null }; prepare(); start()
                                            }
                                        }.onFailure { error = "پخش فایل صوتی ممکن نشد." }
                                    }) { Icon(Icons.Outlined.PlayArrow, contentDescription = "پخش صدا") }
                                    Text("یادداشت صوتی پیوست شده", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { if (recording) stopRecording(); resetEditor() }, modifier = Modifier.weight(1f)) { Text("انصراف") }
                    Button(onClick = {
                        if (recording) stopRecording()
                        val now = System.currentTimeMillis()
                        val id = editingId?.takeIf { it != "new" } ?: UUID.randomUUID().toString()
                        val old = drafts.firstOrNull { it.id == id }
                        val amount = amountText.toLongOrNull()?.takeIf { it > 0L }
                        val draft = TransactionDraftEntity(
                            id = id, createdAt = old?.createdAt ?: now, updatedAt = now, kind = kind,
                            title = title.trim(), amountMinor = amount, category = category.trim(),
                            description = description.trim(), accountId = accountId, targetAccountId = targetAccountId,
                            imageUrisJson = JSONArray().apply { imagePaths.forEach(::put) }.toString(), audioPath = audioPath,
                            occurredAtEpochMillis = dateMillis
                        )
                        scope.launch {
                            runCatching { db.transactionDrafts().upsert(draft) }
                                .onSuccess { resetEditor() }
                                .onFailure { error = it.localizedMessage ?: "ذخیره پیش‌نویس انجام نشد." }
                        }
                    }, modifier = Modifier.weight(1f)) { Text("ذخیره پیش‌نویس") }
                }
                if (editingId != "new") {
                    Button(onClick = {
                        val value = amountText.toLongOrNull()?.takeIf { it > 0L }
                        val selectedAccount = accounts.firstOrNull { it.id == accountId }
                        val destinationAccount = accounts.firstOrNull { it.id == targetAccountId }
                        when {
                            value == null -> error = "برای ثبت نهایی مبلغ را وارد کن."
                            selectedAccount == null -> error = "حساب مبدأ را انتخاب کن."
                            kind == "transfer" && destinationAccount == null -> error = "حساب مقصد را انتخاب کن."
                            kind == "transfer" && destinationAccount?.id == selectedAccount.id -> error = "حساب مبدأ و مقصد باید متفاوت باشند."
                            kind == "transfer" && destinationAccount?.currencyCode != selectedAccount.currencyCode -> error = "انتقال مستقیم فقط بین حساب‌های هم‌ارز امکان‌پذیر است."
                            else -> scope.launch {
                                val id = editingId ?: return@launch
                                val current = drafts.firstOrNull { it.id == id } ?: return@launch
                                runCatching {
                                    db.withTransaction {
                                        val transferId = UUID.randomUUID().toString()
                                        val basePayload = JSONObject().put("category", category.ifBlank { "سایر" })
                                            .put("description", description.trim())
                                            .put("receiptImagePaths", JSONArray().apply { imagePaths.forEach(::put) })
                                            .put("draftAudioPath", audioPath).put("sourceDraftId", id)
                                        if (kind == "transfer") {
                                            val destination = destinationAccount ?: throw IllegalStateException("حساب مقصد انتخاب نشده است.")
                                            val outPayload = JSONObject(basePayload.toString())
                                                .put("transferId", transferId).put("transferGroupId", transferId).put("transferDirection", "out")
                                                .put("counterpartyAccountId", destination.id).toString()
                                            val inPayload = JSONObject(basePayload.toString())
                                                .put("transferId", transferId).put("transferGroupId", transferId).put("transferDirection", "in")
                                                .put("counterpartyAccountId", selectedAccount.id).toString()
                                            val label = title.trim().ifBlank { "انتقال بین حساب‌ها" }
                                            db.transactions().upsert(TransactionEntity(
                                                id = "$transferId-out", accountId = selectedAccount.id,
                                                title = "$label · به ${destination.name}", amountMinor = -value,
                                                occurredAtEpochMillis = current.occurredAtEpochMillis,
                                                kind = "transfer", payloadJson = outPayload
                                            ))
                                            db.transactions().upsert(TransactionEntity(
                                                id = "$transferId-in", accountId = destination.id,
                                                title = "$label · از ${selectedAccount.name}", amountMinor = value,
                                                occurredAtEpochMillis = current.occurredAtEpochMillis,
                                                kind = "transfer", payloadJson = inPayload
                                            ))
                                            db.accounts().adjustBalance(selectedAccount.id, -value)
                                            db.accounts().adjustBalance(destination.id, value)
                                        } else {
                                            val signed = if (kind == "income") value else -value
                                            db.transactions().upsert(TransactionEntity(
                                                id = UUID.randomUUID().toString(), accountId = selectedAccount.id,
                                                title = title.trim().ifBlank { category.ifBlank { "تراکنش" } },
                                                amountMinor = signed, occurredAtEpochMillis = current.occurredAtEpochMillis,
                                                kind = kind, payloadJson = basePayload.toString()
                                            ))
                                            db.accounts().adjustBalance(selectedAccount.id, signed)
                                        }
                                        db.transactionDrafts().delete(id)
                                    }
                                }.onSuccess { resetEditor() }.onFailure { error = it.localizedMessage ?: "ثبت تراکنش انجام نشد." }
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("ثبت نهایی تراکنش") }
                    OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Delete, contentDescription = null); Text("حذف پیش‌نویس")
                    }
                }
            }
        } else if (drafts.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("هنوز پیش‌نویسی نداری. می‌توانی رسید یا یادداشت صوتی را ذخیره کنی و بعداً تکمیلش کنی.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(drafts, key = { it.id }) { item ->
                    Surface(Modifier.fillMaxWidth().clickable { openDraft(item) }, shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(item.title.ifBlank { "پیش‌نویس بدون عنوان" }, fontWeight = FontWeight.SemiBold)
                                val draftCurrency = accounts.firstOrNull { it.id == item.accountId }?.currencyCode ?: "IRR"
                                val draftUnit = if (draftCurrency == "IRT") "تومان" else "ریال"
                                val draftDate = SimpleDateFormat("d MMMM", ULocale("fa_IR@calendar=persian")).format(Date(item.occurredAtEpochMillis))
                                Text(listOf(item.category, item.amountMinor?.let { "${formatAmount(it)} $draftUnit" } ?: "مبلغ وارد نشده",
                                    if (item.imageUrisJson != "[]") "رسید تصویری" else "",
                                    if (item.audioPath.isNotBlank()) "یادداشت صوتی" else "", draftDate)
                                    .filter(String::isNotBlank).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("برای تکمیل لمس کن", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            Text(when (item.kind) { "income" -> "درآمد"; "transfer" -> "انتقال"; else -> "هزینه" }, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
    if (showDateDialog) HomePeriodDialog(HomePeriod.DAY, dateMillis, dateMillis, dateMillis,
        onDismiss = { showDateDialog = false }, onApply = { _, _, start, _ -> dateMillis = start; showDateDialog = false })
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false }, title = { Text("حذف پیش‌نویس؟") },
        text = { Text("فایل‌های پیوست این پیش‌نویس هم از حافظه برنامه حذف خواهند شد.") },
        confirmButton = { TextButton(onClick = {
            val item = drafts.firstOrNull { it.id == editingId }
            scope.launch {
                item?.let {
                    runCatching { JSONArray(it.imageUrisJson).let { a -> (0 until a.length()).forEach { i -> File(a.optString(i)).delete() } } }
                    File(it.audioPath).takeIf { f -> f.exists() }?.delete()
                    db.transactionDrafts().delete(it.id)
                }
                confirmDelete = false; resetEditor()
            }
        }) { Text("حذف") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("انصراف") } }
    )
}
