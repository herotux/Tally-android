package app.chobkhat.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import android.content.pm.PackageManager
import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.AccountSmsSenderEntity
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.SmsInboxEntity
import app.chobkhat.data.local.SmsAccountSuggestionDecisionEntity
import app.chobkhat.data.local.TransactionEntity
import app.chobkhat.data.sms.AccountSmsTemplateParser
import app.chobkhat.data.sms.BankSmsAnalyzer
import app.chobkhat.data.sms.SmsImportManager
import app.chobkhat.core.date.financeTodayDate
import app.chobkhat.core.date.financeNextMonth
import androidx.compose.runtime.saveable.rememberSaveable
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.launch
import org.json.JSONObject

private fun smsNormalizedNumber(value: String): String = value.mapNotNull { ch ->
    when (ch) {
        in '۰'..'۹' -> (ch.code - '۰'.code).toString()
        in '٠'..'٩' -> (ch.code - '٠'.code).toString()
        else -> if (ch.isDigit()) ch.toString() else null
    }
}.joinToString("")

private fun findAccountForSms(accounts: List<AccountEntity>, sender: String, body: String, accountNumber: String): AccountEntity? {
    val identifiers = extractSmsBankIdentifiers(body)
    fun normalizeIdentifier(raw: String): String {
        val trimmed = raw.trim()
        val prefix = if (trimmed.startsWith("IR", true)) "IR" else ""
        return prefix + smsNormalizedNumber(if (prefix.isNotEmpty()) trimmed.drop(2) else trimmed)
    }
    val candidates = buildSet {
        listOf(identifiers.card, identifiers.account, identifiers.iban, accountNumber)
            .filter { it.isNotBlank() }
            .map(::normalizeIdentifier)
            .filter { it.length >= 8 }
            .forEach(::add)
    }
    if (candidates.isEmpty()) return null
    val detectedBankId = BankSmsAnalyzer.detectBankId(sender, body) ?: bankIdFromCard(identifiers.card) ?: bankIdFromSheba(identifiers.iban).orEmpty()
    val matches = accounts.filter { account ->
        val payload = runCatching { JSONObject(account.payloadJson) }.getOrDefault(JSONObject())
        val savedBankId = payload.optString("bankId")
        val bankCompatible = detectedBankId.isBlank() || savedBankId.isBlank() ||
            savedBankId.equals(detectedBankId, ignoreCase = true)
        val saved = listOf("bankAccountNumber", "bankCardNumber", "bankIban", "accountNumber", "cardNumber", "iban")
            .map { payload.optString(it) }
            .filter { it.isNotBlank() }
            .map(::normalizeIdentifier)
        bankCompatible && saved.any { it in candidates }
    }
    return matches.singleOrNull()
}
private fun smsDigits(value: String): String = value.mapNotNull { ch ->
    when (ch) {
        in '۰'..'۹' -> (ch.code - '۰'.code).toString()
        in '٠'..'٩' -> (ch.code - '٠'.code).toString()
        else -> if (ch.isDigit()) ch.toString() else null
    }
}.joinToString("")

private fun smsBankName(provider: String, sender: String, body: String): String {
    val known = mapOf(
        "sepah" to "بانک سپه", "blu" to "بلوبانک", "mellat" to "بانک ملت",
        "melli" to "بانک ملی", "tejarat" to "بانک تجارت", "saderat" to "بانک صادرات",
        "parsian" to "بانک پارسیان", "pasargad" to "بانک پاسارگاد", "saman" to "بانک سامان",
        "maskan" to "بانک مسکن", "keshavarzi" to "بانک کشاورزی", "refah" to "بانک رفاه", "postbank" to "پست بانک"
    )
    return known[provider] ?: Regex("""بانک\s*[\u0600-\u06FF]+""").find(body)?.value
        ?: sender.takeIf { it.contains("بانک") } ?: "بانک"
}

private data class SmsBankIdentifiers(val card: String, val account: String, val iban: String)
private fun extractSmsBankIdentifiers(body: String): SmsBankIdentifiers {
    val normalized = body.map { ch ->
        when (ch) {
            in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
            in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
            else -> ch
        }
    }.joinToString("")
    val card = Regex("""(?<!\d)(\d{16})(?!\d)""").find(normalized)?.groupValues?.get(1).orEmpty()
    val account = Regex("""(?:حساب|سپرده)\s*[:：]?\s*([0-9۰-۹]{8,20})""").find(body)
        ?.groupValues?.get(1)?.let(::smsDigits).orEmpty()
    val iban = Regex("""(?i)IR\s*([0-9۰-۹]{24})""").find(body)?.groupValues?.get(1)
        ?.let { "IR" + smsDigits(it) }.orEmpty()
    return SmsBankIdentifiers(card, account, iban)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmsAccountPickerSheet(
    accounts: List<AccountEntity>,
    selectedId: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(accounts, search) {
        accounts.filter { account ->
            account.name.contains(search.trim(), ignoreCase = true) ||
                account.currencyCode.contains(search.trim(), ignoreCase = true) ||
                account.payloadJson.contains(search.trim(), ignoreCase = true) ||
                search.isBlank()
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("انتخاب حساب", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = search, onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("جستجوی نام یا شماره حساب") },
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.height(6.dp))
            LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(filtered, key = { it.id }) { account ->
                    ListItem(
                        headlineContent = { Text(account.name, maxLines = 1) },
                        supportingContent = { Text(account.currencyCode, style = MaterialTheme.typography.labelSmall) },
                        trailingContent = { if (account.id == selectedId) Text("✓", color = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.fillMaxWidth().clickable { onPick(account.id) }
                    )
                }
                if (filtered.isEmpty()) item {
                    Text("حسابی پیدا نشد.", Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsInboxSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val messages by db.smsInbox().observeUnreviewed().collectAsState(initial = emptyList())
    val accounts by db.accounts().observeAll().collectAsState(initial = emptyList())
    var hasPermission by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) }
    var hasReadPermission by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) }
    var hasBluNotificationAccess by remember {
        mutableStateOf(NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName))
    }
    val notificationSettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        hasBluNotificationAccess = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    var showRangeImport by rememberSaveable { mutableStateOf(false) }
    var rangeStart by rememberSaveable { mutableStateOf(financeNextMonth(financeTodayDate(), -1)) }
    var rangeEnd by rememberSaveable { mutableStateOf(financeTodayDate()) }
    var createAccountFor by remember { mutableStateOf<SmsInboxEntity?>(null) }
    var selectedSmsId by remember { mutableStateOf<String?>(null) }
    var accountPickerMessageId by remember { mutableStateOf<String?>(null) }
    var newAccountName by remember { mutableStateOf("") }
    val selectedAccountIds = remember { mutableStateMapOf<String, String>() }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        hasPermission = grants[Manifest.permission.RECEIVE_SMS] == true || context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        hasReadPermission = grants[Manifest.permission.READ_SMS] == true || context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }
    val jalaliDate = remember { SimpleDateFormat("d MMM yyyy · HH:mm", ULocale("fa_IR@calendar=persian")) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("پیامک‌های بانکی", style = MaterialTheme.typography.titleLarge)
                Text("${messages.size} پیامک در انتظار بررسی", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (messages.isNotEmpty()) Badge { Text(messages.size.toString()) }
        }
        Button(onClick = {
            scope.launch {
                importing = true; importStatus = null
                runCatching { SmsImportManager.importRecent(context, db) }
                    .onSuccess { importStatus = "تعداد $it پیامک اخیر بررسی شد؛ موارد تکراری دوباره ثبت نمی‌شوند." }
                    .onFailure { importStatus = it.localizedMessage ?: "ورود پیامک‌ها انجام نشد." }
                importing = false
            }
        }, enabled = hasReadPermission && !importing, modifier = Modifier.fillMaxWidth()) {
            Text(if (importing) "در حال بررسی پیامک‌های قبلی…" else "واردکردن پیامک‌های قبلی")
        }
        importStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        OutlinedButton(
            onClick = { showRangeImport = true },
            enabled = hasReadPermission && !importing,
            modifier = Modifier.fillMaxWidth()
        ) { Text("ورود پیامک‌ها در بازه تاریخی") }
        if (showRangeImport) {
            AlertDialog(
                onDismissRequest = { showRangeImport = false },
                title = { Text("بازه ورود پیامک‌ها") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        JalaliDatePickerField(value = rangeStart, onValueChange = { rangeStart = it }, label = "از تاریخ")
                        JalaliDatePickerField(value = rangeEnd, onValueChange = { rangeEnd = it }, label = "تا تاریخ")
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        showRangeImport = false
                        scope.launch {
                            importing = true
                            importStatus = null
                            runCatching { SmsImportManager.importRange(context, db, rangeStart, rangeEnd) }
                                .onSuccess { importStatus = "تعداد $it پیامک در بازه انتخابی بررسی شد؛ موارد نامرتبط یا تکراری دوباره ثبت نمی‌شوند." }
                                .onFailure { importStatus = it.localizedMessage ?: "ورود پیامک‌ها انجام نشد." }
                            importing = false
                        }
                    }, enabled = rangeStart.isNotBlank() && rangeEnd.isNotBlank()) { Text("شروع ورود") }
                },
                dismissButton = { TextButton(onClick = { showRangeImport = false }) { Text("انصراف") } }
            )
        }
        if (!hasBluNotificationAccess) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("برای دریافت اعلان‌های تراکنش بلوبانک، دسترسی اعلان را فعال کن. برنامه فقط اعلان‌های خود بلوبانک را پردازش می‌کند.")
                    OutlinedButton(onClick = {
                        notificationSettingsLauncher.launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }, modifier = Modifier.fillMaxWidth()) { Text("فعال‌کردن دسترسی اعلان بلوبانک") }
                }
            }
        }
        if (!hasPermission || !hasReadPermission) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("برای دریافت و بررسی پیامک‌های بانکی، اجازه دریافت و خواندن پیامک لازم است.")
                    Button(onClick = { permissionLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)) }) {
                        Text("فعال‌کردن دسترسی پیامک")
                    }
                }
            }
        }
        if (messages.isEmpty()) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text("پیامک بانکی بررسی‌نشده‌ای وجود ندارد.", Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            messages.forEach { message ->
                val linkedAccount = accounts.firstOrNull { it.id == message.accountId }
                val identifiers = remember(message.id) { extractSmsBankIdentifiers(message.body) }
                var receiptPaths by remember(message.id) { mutableStateOf(emptyList<String>()) }
                val selectedId = message.accountId ?: selectedAccountIds[message.id].orEmpty()
                val extractedNumber = identifiers.account.ifBlank { BankSmsAnalyzer.analyze(message.sender, message.body)?.accountNumber.orEmpty() }
                val autoMatchedAccount = remember(accounts, message.id, message.body, extractedNumber) {
                    findAccountForSms(accounts, message.sender, message.body, extractedNumber)
                }
                val account = accounts.firstOrNull { it.id == selectedId } ?: linkedAccount ?: autoMatchedAccount
                LaunchedEffect(message.id, message.accountId, autoMatchedAccount?.id) {
                    if (message.accountId.isNullOrBlank() && autoMatchedAccount != null) {
                        selectedAccountIds[message.id] = autoMatchedAccount.id
                        db.smsInbox().assignAccount(message.id, autoMatchedAccount.id)
                    }
                }
                val storedBankId = runCatching { JSONObject(account?.payloadJson ?: "{}").optString("bankId") }.getOrNull().orEmpty()
                val detectedBankId = storedBankId.ifBlank { BankSmsAnalyzer.detectBankId(message.sender, message.body) ?: bankIdFromCard(identifiers.card) ?: bankIdFromSheba(identifiers.iban).orEmpty() }
                val parsed = account?.let { AccountSmsTemplateParser.analyze(it, message.body) }
                    ?: BankSmsAnalyzer.analyze(message.sender, message.body, detectedBankId)
                val suggestedAccountNumber = identifiers.account.ifBlank { parsed?.accountNumber.orEmpty() }
                val bankName = smsBankName(detectedBankId.ifBlank { "generic" }, message.sender, message.body)
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { selectedSmsId = message.id },
                    shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(bankName, style = MaterialTheme.typography.titleSmall)
                            Text(parsed?.let { "${if (it.kind == "income") "واریز" else "برداشت"} · ${it.amountMinor} ریال" } ?: "نیازمند بررسی",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(jalaliDate.format(Date(message.receivedAt)) + " · " + message.sender,
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        Text("بررسی", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (selectedSmsId == message.id) ModalBottomSheet(
                    onDismissRequest = { selectedSmsId = null },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ) {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 26.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(bankName, style = MaterialTheme.typography.titleSmall)
                                Text(message.sender, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(jalaliDate.format(Date(message.receivedAt)), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (parsed != null) {
                            val isIncome = parsed.kind == "income"
                            Text(if (isIncome) "واریز شناسایی شد" else "برداشت شناسایی شد",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isIncome) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                            Text("مبلغ: ${parsed.amountMinor} ریال", style = MaterialTheme.typography.bodyMedium)
                            parsed.balanceAfterMinor?.let { Text("مانده پس از تراکنش: $it ریال", style = MaterialTheme.typography.bodySmall) }
                            Text("تحلیلگر: " + when (parsed.provider) { "sepah" -> "بانک سپه"; "blu" -> "بلوبانک"; else -> "عمومی" } +
                                " · اطمینان: " + when (parsed.confidence) { "high" -> "زیاد"; "medium" -> "متوسط"; else -> "پایین" },
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text("اطلاعات تراکنش از این قالب پیامک با اطمینان کافی استخراج نشد؛ می‌توانی پیامک را نادیده بگیری.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (account == null) {
                            Text(
                                if (parsed != null && suggestedAccountNumber.isNotBlank())
                                    "این تراکنش بانکی است، اما شماره حساب آن در حساب‌های ثبت‌شده پیدا نشد."
                                else "حساب متناظر پیدا نشد. می‌توانی حساب موجود را دستی انتخاب کنی.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            var suppressFutureSuggestions by remember(message.id) { mutableStateOf(false) }
                            OutlinedButton(onClick = {
                                selectedSmsId = null
                                accountPickerMessageId = message.id
                            }, modifier = Modifier.fillMaxWidth()) { Text("انتخاب حساب موجود") }
                            if (parsed != null && suggestedAccountNumber.isNotBlank()) {
                                Text(
                                    "شماره حساب شناسایی‌شده: ${suggestedAccountNumber}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = suppressFutureSuggestions,
                                        onCheckedChange = { suppressFutureSuggestions = it }
                                    )
                                    Text("اگر رد کردم، برای این شماره دیگر نپرس", style = MaterialTheme.typography.bodySmall)
                                }
                                OutlinedButton(onClick = {
                                    createAccountFor = message
                                    newAccountName = bankName
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Text("ساخت حساب با این شماره")
                                }
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            if (suppressFutureSuggestions) {
                                                db.smsAccountSuggestionDecisions().dismiss(
                                                    SmsAccountSuggestionDecisionEntity(suggestedAccountNumber)
                                                )
                                            }
                                            db.smsInbox().markReviewed(message.id)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("رد پیشنهاد") }
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("حساب پیشنهادی: ${account.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                TextButton(onClick = {
                                    selectedSmsId = null
                                    accountPickerMessageId = message.id
                                }) { Text("تغییر حساب") }
                            }
                            if (parsed != null) {
                                ReceiptAttachmentsEditor(imagePaths = receiptPaths, onChange = { receiptPaths = it })
                                Button(onClick = {
                                scope.launch {
                                    error = null
                                    runCatching {
                                        db.withTransaction {
                                            val fresh = db.accounts().get(account.id) ?: throw IllegalStateException("حساب انتخاب‌شده دیگر وجود ندارد.")
                                            val transactionId = "bank-sms-${message.id}"
                                            if (db.transactions().get(transactionId) == null) {
                                                val signedAmount = if (parsed.kind == "income") parsed.amountMinor else -parsed.amountMinor
                                                val payload = JSONObject()
                                                    .put("category", "بانکی")
                                                    .put("description", bankName)
                                                    .put("bankName", bankName)
                                                    .put("bankProvider", parsed.provider)
                                                    .put("bankSmsId", message.id)
                                                    .put("bankBalanceAfterMinor", parsed.balanceAfterMinor ?: JSONObject.NULL)
                                                    .put("bankConfidence", parsed.confidence)
                                                    .put("originalSmsBody", message.body)
                                                    .put("receiptImagePaths", org.json.JSONArray().apply { receiptPaths.forEach(::put) })
                                                    .toString()
                                                db.transactions().upsert(TransactionEntity(
                                                    id = transactionId, accountId = fresh.id, title = parsed.title,
                                                    amountMinor = signedAmount, occurredAtEpochMillis = message.receivedAt,
                                                    kind = parsed.kind, payloadJson = payload
                                                ))
                                                db.accounts().adjustBalance(fresh.id, signedAmount)
                                            }
                                            db.smsInbox().markReviewed(message.id)
                                        }
                                    }.onFailure { error = it.localizedMessage ?: "ثبت تراکنش انجام نشد." }
                                }
                                }, modifier = Modifier.fillMaxWidth()) { Text("تأیید و ثبت تراکنش") }
                            }
                        }
                        Text(message.body, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = {
                            scope.launch { db.smsInbox().markReviewed(message.id) }
                            selectedSmsId = null
                        }, modifier = Modifier.fillMaxWidth()) { Text("نادیده‌گرفتن پیامک") }
                    }
                    }
                }
            }
        }
        accountPickerMessageId?.let { targetId ->
            val targetMessage = messages.firstOrNull { it.id == targetId }
            if (targetMessage != null) {
                SmsAccountPickerSheet(
                    accounts = accounts.filter { !it.archived },
                    selectedId = selectedAccountIds[targetId] ?: targetMessage.accountId.orEmpty(),
                    onDismiss = { accountPickerMessageId = null },
                    onPick = { accountId ->
                        selectedAccountIds[targetId] = accountId
                        scope.launch { db.smsInbox().assignAccount(targetId, accountId) }
                        accountPickerMessageId = null
                    }
                )
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }

    createAccountFor?.let { message ->
        val identifiers = extractSmsBankIdentifiers(message.body)
        val parsed = BankSmsAnalyzer.analyze(message.sender, message.body)
        val suggestedAccountNumber = identifiers.account.ifBlank { parsed?.accountNumber.orEmpty() }
        val inferredProvider = parsed?.provider?.takeIf { it != "generic" }
            ?: BankSmsAnalyzer.detectBankId(message.sender, message.body)
            ?: bankIdFromCard(identifiers.card) ?: bankIdFromSheba(identifiers.iban) ?: "generic"
        val bankName = smsBankName(inferredProvider, message.sender, message.body)
        AlertDialog(
            onDismissRequest = { createAccountFor = null },
            title = { Text("ایجاد حساب بانکی") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("حسابی با اطلاعات قابل استخراج از پیامک ساخته می‌شود. موجودی اولیه صفر است و می‌توانی بعداً اطلاعات حساب را کامل کنی.")
                    OutlinedTextField(newAccountName, { newAccountName = it }, label = { Text("نام حساب") }, singleLine = true)
                    if (identifiers.card.isNotBlank()) Text("شماره کارت شناسایی‌شده: •••• ${identifiers.card.takeLast(4)}")
                    if (suggestedAccountNumber.isNotBlank()) Text("شماره حساب شناسایی‌شده: •••• ${suggestedAccountNumber.takeLast(4)}")
                    if (identifiers.iban.isNotBlank()) Text("شماره شبا شناسایی‌شده: •••• ${identifiers.iban.takeLast(4)}")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newAccountName.isBlank()) return@TextButton
                    val provider = parsed?.provider?.takeIf { it != "generic" }
                        ?: BankSmsAnalyzer.detectBankId(message.sender, message.body)
                        ?: bankIdFromCard(identifiers.card)
                        ?: bankIdFromSheba(identifiers.iban)
                        ?: "generic"
                    val payload = JSONObject().put("accountType", "bank")
                        .put("bankId", if (provider == "generic") "" else provider)
                        .put("bankName", bankName)
                        .put("bankCardNumber", identifiers.card)
                        .put("bankCardLast4", identifiers.card.takeLast(4))
                        .put("bankAccountNumber", suggestedAccountNumber)
                        .put("bankAccountLast4", suggestedAccountNumber.takeLast(4))
                        .put("bankIban", identifiers.iban)
                        .put("bankIbanLast4", smsDigits(identifiers.iban).takeLast(4))
                    val newAccount = AccountEntity(
                        id = UUID.randomUUID().toString(), name = newAccountName.trim(), balanceMinor = 0L,
                        currencyCode = "IRR", archived = false, payloadJson = payload.toString()
                    )
                    scope.launch {
                        runCatching {
                            db.withTransaction {
                                db.accounts().upsert(newAccount)
                                db.smsInbox().assignAccount(message.id, newAccount.id)
                                if (message.sender.isNotBlank()) db.accountSmsSenders().add(AccountSmsSenderEntity(newAccount.id, message.sender))
                            }
                        }.onFailure { error = it.localizedMessage ?: "ساخت حساب انجام نشد." }
                        createAccountFor = null
                    }
                }) { Text("ساخت حساب و اتصال پیامک") }
            },
            dismissButton = { TextButton(onClick = { createAccountFor = null }) { Text("انصراف") } }
        )
    }
}
