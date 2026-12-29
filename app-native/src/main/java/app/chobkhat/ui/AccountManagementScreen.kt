package app.chobkhat.ui

import android.Manifest
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import android.content.Intent
import android.net.Uri
import java.io.File
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.luminance
import app.chobkhat.core.format.formatAmount
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.chobkhat.speech.TinyAsrVoiceButton
import app.chobkhat.data.local.CounterpartyEntity
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.AccountSmsSenderEntity
import app.chobkhat.data.local.TallyOperationalRecordEntity
import app.chobkhat.data.local.TallyBackupRecordEntity
import app.chobkhat.data.local.DatabaseProvider
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val accountEmojiOptions = listOf(
    "💳", "🏦", "💵", "💰", "👛", "🪙", "💎", "📈", "🎯", "🚗", "🏠", "✈️", "🛍️", "🎁", "📦",
    "💻", "📱", "⌚", "📷", "🎧", "🎮", "⚽", "🏀", "🎨", "🎵", "📚", "✏️", "🎓", "🧰", "🔧",
    "🏥", "💊", "🩺", "🐾", "🌱", "🌳", "🌸", "☀️", "🌙", "⭐", "🔥", "💡", "🔑", "🔒", "🛡️",
    "🛒", "🍎", "🍽️", "☕", "🍰", "🎂", "🧳", "🏕️", "⛽", "🚕", "🚙", "🚲", "🛵", "🚆", "🚀",
    "🏡", "🏢", "🏬", "🏭", "🏦", "🏨", "🏫", "🏛️", "🎁", "🧸", "👶", "👨‍👩‍👧", "💍", "💐", "🪴"
)

private val persianAmountTransformation = VisualTransformation { source ->
    val raw = source.text.filter(Char::isDigit)
    val formatted = if (raw.isEmpty()) "" else {
        val grouped = raw.reversed().chunked(3).joinToString("٬").reversed()
        grouped.map { ch -> if (ch in '0'..'9') ('۰'.code + ch.code - '0'.code).toChar() else ch }.joinToString("")
    }
    val separatorsBefore = { offset: Int ->
        val safe = offset.coerceIn(0, raw.length)
        ((raw.length - 1).coerceAtLeast(0) / 3) - ((raw.length - safe - 1).coerceAtLeast(0) / 3)
    }
    val mapping = object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int =
            (offset.coerceIn(0, raw.length) + separatorsBefore(offset)).coerceAtMost(formatted.length)
        override fun transformedToOriginal(offset: Int): Int {
            val prefix = formatted.take(offset.coerceIn(0, formatted.length))
            return prefix.count { it.isDigit() }.coerceIn(0, raw.length)
        }
    }
    TransformedText(AnnotatedString(formatted), mapping)
}

private data class SmsSenderPreview(val address: String, val body: String, val date: Long)

private val accountEmojiTags = mapOf(
    "💳" to "مالی بانک کارت", "🏦" to "بانک مالی", "💵" to "پول نقد مالی", "💰" to "پس انداز پول",
    "👛" to "کیف پول", "🪙" to "سکه پول", "💎" to "دارایی ارزشمند", "📈" to "سرمایه گذاری نمودار",
    "🎯" to "هدف", "🚗" to "خودرو ماشین", "🏠" to "خانه مسکن", "✈️" to "سفر هواپیما",
    "🛍️" to "خرید فروشگاه", "🎁" to "هدیه", "📦" to "بسته", "💻" to "فناوری رایانه",
    "📱" to "تلفن موبایل", "⌚" to "ساعت", "📷" to "دوربین", "🎧" to "موسیقی هدفون",
    "🎮" to "بازی", "⚽" to "ورزش فوتبال", "🏀" to "ورزش بسکتبال", "🎨" to "هنر",
    "🎵" to "موسیقی", "📚" to "کتاب آموزش", "✏️" to "نوشت افزار", "🎓" to "آموزش دانشگاه",
    "🧰" to "ابزار", "🔧" to "تعمیر", "🏥" to "درمان پزشکی", "💊" to "دارو سلامت",
    "🩺" to "پزشکی سلامت", "🐾" to "حیوانات", "🌱" to "گیاه طبیعت", "🌳" to "درخت طبیعت",
    "🌸" to "گل طبیعت", "☀️" to "خورشید", "🌙" to "ماه", "⭐" to "ستاره",
    "🔥" to "آتش", "💡" to "ایده برق", "🔑" to "کلید", "🔒" to "امنیت قفل",
    "🛡️" to "امنیت", "🛒" to "خرید فروشگاه", "🍎" to "خوراک غذا", "🍽️" to "رستوران غذا",
    "☕" to "قهوه نوشیدنی", "🍰" to "شیرینی خوراک", "🎂" to "تولد", "🧳" to "چمدان سفر",
    "🏕️" to "طبیعت کمپ", "⛽" to "بنزین سوخت خودرو", "🚕" to "تاکسی حمل و نقل",
    "🚙" to "خودرو ماشین", "🚲" to "دوچرخه", "🛵" to "موتور", "🚆" to "قطار سفر",
    "🚀" to "فضا", "🏡" to "خانه مسکن", "🏢" to "ساختمان محل کار", "🏬" to "فروشگاه",
    "🏭" to "کارخانه کسب و کار", "🏨" to "هتل سفر", "🏫" to "مدرسه آموزش",
    "🏛️" to "اداره", "🧸" to "اسباب بازی کودک", "👶" to "کودک خانواده",
    "👨‍👩‍👧" to "خانواده", "💍" to "زیورآلات", "💐" to "گل هدیه", "🪴" to "گیاه طبیعت"
)

private fun accountDigits(value: String): String = value.mapNotNull { ch ->
    when (ch) {
        in '۰'..'۹' -> (ch - '۰').toString()
        in '٠'..'٩' -> (ch - '٠').toString()
        else -> if (ch.isDigit()) ch.toString() else null
    }
}.joinToString("")

private fun validBankCard(value: String): Boolean {
    val digits = accountDigits(value)
    if (digits.length != 16 || digits.all { it == '0' }) return false
    return digits.mapIndexed { index, ch ->
        var n = ch.digitToInt()
        if (index % 2 == 0) { n *= 2; if (n > 9) n -= 9 }
        n
    }.sum() % 10 == 0
}

private fun validSheba(value: String): Boolean {
    val compact = value.trim().uppercase().replace(" ", "").removePrefix("IR")
    val raw = "IR" + accountDigits(compact)
    if (!raw.matches(Regex("IR[0-9]{24}"))) return false
    var remainder = 0
    (raw.substring(4) + raw.substring(0, 4)).forEach { ch ->
        val digits = if (ch.isDigit()) ch.toString() else (ch.code - 55).toString()
        digits.forEach { digit -> remainder = (remainder * 10 + digit.digitToInt()) % 97 }
    }
    return remainder == 1
}

private data class AccountBankDefinition(
    val id: String,
    val iban: String?,
    val bins: List<String>,
    val parentId: String? = null
)

private val accountBankRegistry = listOf(
    AccountBankDefinition("melli", "017", listOf("603799", "636214")),
    AccountBankDefinition("mellat", "012", listOf("610433", "991975")),
    AccountBankDefinition("tejarat", "018", listOf("627353", "585983")),
    AccountBankDefinition("saderat", "019", listOf("603769")),
    AccountBankDefinition("sepah", "015", listOf("589210", "627381", "639599", "636949", "639370")),
    AccountBankDefinition("refah", "013", listOf("589463")),
    AccountBankDefinition("maskan", "014", listOf("628023")),
    AccountBankDefinition("keshavarzi", "016", listOf("603770", "639217")),
    AccountBankDefinition("sanat-madan", "011", listOf("627961")),
    AccountBankDefinition("post", "021", listOf("627760")),
    AccountBankDefinition("tosee-saderat", "020", listOf("627648", "207177")),
    AccountBankDefinition("tosee-taavon", "022", listOf("502908")),
    AccountBankDefinition("tosee-credit", "051", listOf("628157")),
    AccountBankDefinition("parsian", "054", listOf("622106", "639194", "627884")),
    AccountBankDefinition("pasargad", "057", listOf("502229", "639347")),
    AccountBankDefinition("karafarin", "053", listOf("627488", "502910")),
    AccountBankDefinition("saman", "056", listOf("621986")),
    AccountBankDefinition("blu", null, listOf("62198618", "62198619"), "saman"),
    AccountBankDefinition("eghtesad-novin", "055", listOf("627412")),
    AccountBankDefinition("sarmayeh", "058", listOf("639607")),
    AccountBankDefinition("sina", "059", listOf("639346")),
    AccountBankDefinition("mehr-iran", "060", listOf("606373")),
    AccountBankDefinition("shahr", "061", listOf("502806", "504706")),
    AccountBankDefinition("gardeshgari", "064", listOf("505416", "505426")),
    AccountBankDefinition("dey", "066", listOf("502938")),
    AccountBankDefinition("iran-zamin", "069", listOf("505785")),
    AccountBankDefinition("resalat", "070", listOf("504172")),
    AccountBankDefinition("melal", "075", listOf("606256")),
    AccountBankDefinition("khavarmianeh", "078", listOf("585947")),
    AccountBankDefinition("iran-venezuela", "095", emptyList()),
    AccountBankDefinition("central-bank", "010", listOf("636795"))
)

internal fun bankIdFromCard(card: String): String? {
    val digits = accountDigits(card)
    return accountBankRegistry.flatMap { bank -> bank.bins.map { it to bank } }
        .sortedByDescending { it.first.length }
        .firstOrNull { (prefix, _) -> digits.startsWith(prefix) }?.second?.id
}

internal fun bankIdFromSheba(sheba: String): String? {
    val compact = sheba.trim().uppercase().replace(" ", "")
    if (!validSheba(compact)) return null
    val code = compact.substring(4, 7)
    return accountBankRegistry.firstOrNull { it.iban == code }?.id
}

private fun compatibleBankIds(first: String, second: String): Boolean {
    if (first == second) return true
    val a = accountBankRegistry.firstOrNull { it.id == first }
    val b = accountBankRegistry.firstOrNull { it.id == second }
    return a?.parentId == second || b?.parentId == first
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountManagementScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bankLogoImageLoader = remember(context) {
        ImageLoader.Builder(context.applicationContext).components { add(SvgDecoder.Factory()) }.build()
    }
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val accounts by db.accounts().observeAll().collectAsState(initial = emptyList())
    val transactionCounts by db.transactions().observeAccountTransactionCounts().collectAsState(initial = emptyList())
    val transactionCountByAccount = remember(transactionCounts) { transactionCounts.associate { it.accountId to it.count } }
    var selectedAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var showAccountHistory by remember { mutableStateOf<AccountEntity?>(null) }
    var showArchivedAccounts by remember { mutableStateOf(false) }
    var showBalanceCorrection by remember { mutableStateOf(false) }
    var correctionBalance by remember { mutableStateOf("") }
    var correctionNote by remember { mutableStateOf("") }
    var showShareDialog by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showMoveAccountDialog by remember { mutableStateOf(false) }
    var accountPendingMove by remember { mutableStateOf<AccountEntity?>(null) }
    var showConfirmMoveDialog by remember { mutableStateOf(false) }
    var pendingMoveTarget by remember { mutableStateOf<AccountEntity?>(null) }
    var shareCard by remember { mutableStateOf(true) }
    var shareSheba by remember { mutableStateOf(true) }
    var shareAccountNumber by remember { mutableStateOf(true) }
    var showNewAccount by remember { mutableStateOf(false) }
    var editingAccountId by remember { mutableStateOf<String?>(null) }
    var accountType by remember { mutableStateOf("bank") }
    var bankCardNumber by remember { mutableStateOf("") }
    var bankSheba by remember { mutableStateOf("") }
    var bankAccountNumber by remember { mutableStateOf("") }
    var bankLogoId by remember { mutableStateOf("") }
    var accountFormError by remember { mutableStateOf<String?>(null) }
    var accountName by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("IRR") }
    var balance by remember { mutableStateOf("0") }
    var accountColor by remember { mutableIntStateOf(0xFF176B5B.toInt()) }
    var accountIcon by remember { mutableStateOf("wallet") }
    var accountEmoji by remember { mutableStateOf("") }
    var customColorHex by remember { mutableStateOf("") }
    var customAccountColors by remember { mutableStateOf<List<String>>(emptyList()) }
    val accountPreferences = remember(context) { context.getSharedPreferences("chobkhat_account_preferences", android.content.Context.MODE_PRIVATE) }
    var customAccountTypes by remember { mutableStateOf(accountPreferences.getStringSet("custom_account_types", emptySet())?.toList()?.sorted().orEmpty()) }
    var newCustomAccountType by remember { mutableStateOf("") }
    var emojiSearch by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var deviceSenders by remember { mutableStateOf<List<SmsSenderPreview>>(emptyList()) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var manualSender by remember { mutableStateOf("") }
    var showSenderPicker by remember { mutableStateOf(false) }
    var smsTemplateAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val loanRecords by db.tallyBackup().observeOperationalRecords("loans").collectAsState(initial = emptyList())
    val assetRecords by db.tallyBackup().observeOperationalRecords("assets").collectAsState(initial = emptyList())
    val counterparties by db.counterparties().observeAll().collectAsState(initial = emptyList())
    var showCounterpartyDialog by remember { mutableStateOf(false) }
    var editingCounterpartyId by remember { mutableStateOf<String?>(null) }
    var counterpartyName by remember { mutableStateOf("") }
    var counterpartyPhone by remember { mutableStateOf("") }
    var counterpartyEmail by remember { mutableStateOf("") }
    var counterpartyNote by remember { mutableStateOf("") }
    var financialRecordType by remember { mutableStateOf<String?>(null) }
    var financialTitle by remember { mutableStateOf("") }
    var financialAmount by remember { mutableStateOf("") }
    var financialCounterpartyId by remember { mutableStateOf<String?>(null) }
    val selectedAccountId = selectedAccount?.id.orEmpty()
    val accountIdBeingEdited = editingAccountId
    val hasTransactionsForEditingAccount by produceState(initialValue = true, accountIdBeingEdited, db) {
        value = accountIdBeingEdited != null
        accountIdBeingEdited?.let { accountId ->
            db.transactions().observeHasTransactionsForAccount(accountId).collect { value = it }
        }
    }
    val accountDetailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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

    var pendingCardPhoto by remember { mutableStateOf<Uri?>(null) }
    val cardPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val photoUri = pendingCardPhoto
        if (captured && photoUri != null) {
            runCatching {
                val image = InputImage.fromFilePath(context, photoUri)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        val candidates = result.textBlocks.flatMap { block ->
                            block.lines.map { line -> accountDigits(line.text) }
                        }.flatMap { digits ->
                            if (digits.length < 16) emptyList()
                            else (0..digits.length - 16).map { digits.substring(it, it + 16) }
                        }.distinct()
                        val valid = candidates.firstOrNull(::validBankCard)
                        val shebaCandidates = result.textBlocks.flatMap { block ->
                            block.lines.map { line -> accountDigits(line.text) }
                        }.flatMap { digits ->
                            if (digits.length < 24) emptyList()
                            else (0..digits.length - 24).map { digits.substring(it, it + 24) }
                        }.distinct()
                        val validIban = shebaCandidates.firstOrNull { validSheba("IR$it") }
                        if (valid != null) {
                            bankCardNumber = valid
                            bankIdFromCard(valid)?.let { bankLogoId = it }
                            Toast.makeText(context, "شماره کارت شناسایی شد؛ قبل از ذخیره آن را بررسی کن.", Toast.LENGTH_LONG).show()
                        } else if (validIban != null) {
                            bankSheba = "IR$validIban"
                            bankIdFromSheba(bankSheba)?.let { bankLogoId = it }
                            Toast.makeText(context, "شماره شبا شناسایی شد؛ قبل از ذخیره آن را بررسی کن.", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, "شماره کارت یا شبای خوانا پیدا نشد؛ تصویر را واضح‌تر و مستقیم بگیر.", Toast.LENGTH_LONG).show()
                        }
                        recognizer.close()
                        runCatching { context.contentResolver.delete(photoUri, null, null) }
                    }
                    .addOnFailureListener {
                        Toast.makeText(context, "خواندن تصویر ناموفق بود. دوباره عکس بگیر.", Toast.LENGTH_LONG).show()
                        recognizer.close()
                        runCatching { context.contentResolver.delete(photoUri, null, null) }
                    }
            }.onFailure {
                Toast.makeText(context, "بازکردن تصویر برای تشخیص شماره کارت ناموفق بود.", Toast.LENGTH_LONG).show()
                runCatching { context.contentResolver.delete(photoUri, null, null) }
            }
        }
        if (!captured && photoUri != null) runCatching { context.contentResolver.delete(photoUri, null, null) }
        pendingCardPhoto = null
    }
    fun captureBankCard() {
        runCatching {
            val file = File(context.cacheDir, "bank-card-${java.util.UUID.randomUUID()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            pendingCardPhoto = uri
            cardPhotoLauncher.launch(uri)
        }.onFailure {
            Toast.makeText(context, "دوربین در دسترس نیست.", Toast.LENGTH_LONG).show()
        }
    }

    val readPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val granted = grants[Manifest.permission.READ_SMS] == true && grants[Manifest.permission.RECEIVE_SMS] == true
        if (granted) {
            loadSenders()
            showSenderPicker = true
        } else error = "برای دریافت پیامک بانکی و دیدن شماره‌های فرستنده، هر دو اجازه لازم است."
    }

    showAccountHistory?.let { historyAccount ->
        AccountHistoryScreen(
            account = historyAccount,
            onBack = { showAccountHistory = null },
            modifier = modifier
        )
        return
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ChobPageHeader(
            title = "حساب‌ها",
            subtitle = "مدیریت حساب و پیامک‌های بانکی",
            actions = {
                Button(onClick = {
                    editingAccountId = null
                    accountName = ""; currency = "IRR"; balance = "0"
                    accountType = "bank"; accountIcon = "bank"; accountEmoji = ""; newCustomAccountType = ""; emojiSearch = ""
                    bankCardNumber = ""; bankSheba = ""; bankAccountNumber = ""; bankLogoId = ""
                    accountColor = 0xFF176B5B.toInt(); customAccountColors = emptyList(); accountFormError = null
                    showNewAccount = true
                }) { Text("حساب جدید") }
            }
        )
        val netWorth = remember(accounts, loanRecords, assetRecords) {
            val accountValue = accounts.asSequence().filter { !it.archived && it.currencyCode.equals("IRR", true) }.sumOf { it.balanceMinor }
            val activeLoans = loanRecords.filter { !it.status.equals("closed", true) && !it.status.equals("paid", true) }
            val receivables = activeLoans.asSequence().filter {
                it.kind.equals("lend", true) || it.kind.equals("receivable", true) || it.direction.equals("to_me", true)
            }.sumOf { it.amount ?: 0L }
            val payables = activeLoans.asSequence().filter {
                it.kind.equals("borrow", true) || it.kind.equals("payable", true) || it.direction.equals("from_me", true)
            }.sumOf { it.amount ?: 0L }
            val otherAssets = assetRecords.asSequence().filter { !it.status.equals("archived", true) }.sumOf { it.amount ?: 0L }
            accountValue + receivables + otherAssets - payables
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ارزش خالص دارایی", style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(formatAmount(netWorth), style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("موجودی حساب‌ها + طلب‌ها + دارایی‌های دیگر − بدهی‌ها",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .78f))
            }
        }

        val activeAccounts = accounts.filterNot { it.archived }
        val archivedAccounts = accounts.filter { it.archived }
        if (activeAccounts.isEmpty()) {
            Text("هنوز حسابی نساخته‌ای.")
        } else {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("حساب‌های من", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    activeAccounts.forEach { account ->
                        val meta = runCatching { org.json.JSONObject(account.payloadJson) }.getOrNull()
                        val cardColor = runCatching {
                            android.graphics.Color.parseColor(meta?.optString("chobkhatColor").orEmpty().ifBlank { "#176B5B" })
                        }.getOrDefault(0xFF176B5B.toInt())
                        val foreground = if (androidx.compose.ui.graphics.Color(cardColor).luminance() > 0.52f) androidx.compose.ui.graphics.Color(0xFF17211E) else androidx.compose.ui.graphics.Color.White
                        Surface(
                            modifier = Modifier.width(232.dp).height(148.dp).clickable { selectedAccount = account },
                            shape = RoundedCornerShape(22.dp),
                            color = androidx.compose.ui.graphics.Color(cardColor),
                            border = androidx.compose.foundation.BorderStroke(1.dp, foreground.copy(alpha = .16f))
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val bankBadge = meta?.optString("bankLogoId").orEmpty()
                                        .ifBlank { meta?.optString("bankId").orEmpty() }
                                    if (bankBadge.isNotBlank()) {
                                        BankLogo(bankBadge, bankLogoImageLoader, Modifier.size(46.dp))
                                    } else if (meta?.optString("chobkhatEmoji").orEmpty().isNotBlank()) {
                                        Text(meta?.optString("chobkhatEmoji").orEmpty(), style = MaterialTheme.typography.headlineMedium)
                                    } else {
                                        Icon(
                                            when (meta?.optString("chobkhatIcon")) {
                                                "bank" -> Icons.Outlined.AccountBalance
                                                "card" -> Icons.Outlined.CreditCard
                                                else -> Icons.Outlined.AccountBalanceWallet
                                            },
                                            contentDescription = null, tint = foreground,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(account.name, color = foreground, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(formatAmount(account.balanceMinor), color = foreground, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (archivedAccounts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("حساب‌های بایگانی‌شده (${archivedAccounts.size})", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { showArchivedAccounts = !showArchivedAccounts }) { Text(if (showArchivedAccounts) "پنهان‌کردن" else "نمایش") }
                }
                if (showArchivedAccounts) archivedAccounts.forEach { archived ->
                    Surface(Modifier.fillMaxWidth().clickable { selectedAccount = archived }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(archived.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            Text(formatAmount(archived.balanceMinor) + " " + archived.currencyCode, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("طرف‌حساب‌ها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("اشخاصی که با آن‌ها معامله، قرض یا تسویه دارید.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (counterparties.isEmpty()) {
                        Text("هنوز طرف‌حسابی ثبت نکرده‌اید.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    } else {
                        counterparties.forEach { person ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(person.name, fontWeight = FontWeight.SemiBold)
                                    if (person.phone.isNotBlank()) Text(person.phone,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = {
                                    editingCounterpartyId = person.id
                                    counterpartyName = person.name
                                    counterpartyPhone = person.phone
                                    counterpartyEmail = person.email
                                    counterpartyNote = person.note
                                    showCounterpartyDialog = true
                                }) { Text("ویرایش") }
                                TextButton(onClick = { scope.launch { db.counterparties().delete(person.id) } }) { Text("حذف") }
                            }
                        }
                    }
                    OutlinedButton(onClick = {
                        editingCounterpartyId = null
                        counterpartyName = ""; counterpartyPhone = ""; counterpartyEmail = ""; counterpartyNote = ""
                        showCounterpartyDialog = true
                    }, modifier = Modifier.fillMaxWidth()) { Text("+ افزودن طرف‌حساب") }
                }
            }
        }
        val receivables = remember(loanRecords) { loanRecords.filter {
            it.kind.equals("lend", true) ||
                it.kind.equals("receivable", true) ||
                it.direction.equals("to_me", true)
        } }
        val payables = remember(loanRecords) { loanRecords.filter {
            it.kind.equals("borrow", true) ||
                it.kind.equals("payable", true) ||
                it.direction.equals("from_me", true)
        } }
        val assets = assetRecords
        FinancialRecordsSection(
            title = "بدهی دیگران به شما",
            subtitle = "قرض‌هایی که به دیگران داده‌اید و باید به شما برگردانند",
            action = "+ قرض دادن",
            records = receivables,
            recordLabel = "طلب از دیگران",
            onAdd = { financialRecordType = "loans"; financialTitle = ""; financialAmount = ""; financialCounterpartyId = null }
        )
        FinancialRecordsSection(
            title = "بدهی شما به دیگران",
            subtitle = "قرض‌هایی که از دیگران گرفته‌اید و باید پس بدهید",
            action = "+ ثبت قرض گرفته‌شده",
            records = payables,
            recordLabel = "بدهی به دیگران",
            onAdd = { financialRecordType = "borrowed"; financialTitle = ""; financialAmount = ""; financialCounterpartyId = null }
        )
        FinancialRecordsSection(
            title = "دارایی‌های دیگر",
            subtitle = "چیزهایی که مالک آن‌ها هستید، مانند خودرو یا طلا",
            action = "افزودن دارایی",
            records = assets,
            recordLabel = "دارایی ثبت‌شده",
            onAdd = { financialRecordType = "assets"; financialTitle = ""; financialAmount = "" }
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    if (showCounterpartyDialog) {
        AlertDialog(
            onDismissRequest = { showCounterpartyDialog = false },
            title = { Text(if (editingCounterpartyId == null) "افزودن طرف‌حساب" else "ویرایش طرف‌حساب") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(counterpartyName, { counterpartyName = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text("نام و نام خانوادگی یا نام مجموعه") }, singleLine = true)
                    OutlinedTextField(counterpartyPhone, { counterpartyPhone = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text("شماره تماس") }, singleLine = true)
                    OutlinedTextField(counterpartyEmail, { counterpartyEmail = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text("رایانامه (اختیاری)") }, singleLine = true)
                    OutlinedTextField(counterpartyNote, { counterpartyNote = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text("توضیحات") },
                        trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> counterpartyNote = if (counterpartyNote.isBlank()) recognized else "$counterpartyNote ${recognized.trim()}" }) }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = counterpartyName.trim()
                    if (name.isNotBlank()) {
                        val now = System.currentTimeMillis()
                        val existing = counterparties.firstOrNull { it.id == editingCounterpartyId }
                        val item = CounterpartyEntity(
                            id = editingCounterpartyId ?: java.util.UUID.randomUUID().toString(),
                            name = name,
                            phone = counterpartyPhone.trim(),
                            email = counterpartyEmail.trim(),
                            note = counterpartyNote.trim(),
                            createdAt = existing?.createdAt ?: now,
                            updatedAt = now
                        )
                        scope.launch { db.counterparties().upsert(item) }
                        showCounterpartyDialog = false
                    }
                }) { Text("ذخیره") }
            },
            dismissButton = { TextButton(onClick = { showCounterpartyDialog = false }) { Text("انصراف") } }
        )
    }

    if (financialRecordType != null) {
        AlertDialog(
            onDismissRequest = { financialRecordType = null },
            title = { Text(if (financialRecordType == "loans") "ثبت قرض داده‌شده" else if (financialRecordType == "borrowed") "ثبت قرض گرفته‌شده" else "افزودن دارایی") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (financialRecordType == "loans" || financialRecordType == "borrowed") {
                        CounterpartyPicker(
                            database = db,
                            selectedId = financialCounterpartyId,
                            onSelected = { person ->
                                financialCounterpartyId = person?.id
                                financialTitle = person?.name.orEmpty()
                            },
                            label = "طرف‌حساب"
                        )
                    } else {
                        OutlinedTextField(
                            value = financialTitle,
                            onValueChange = { financialTitle = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("نام دارایی") }
                        )
                    }
                    AmountField(
                        value = financialAmount,
                        onValueChange = { financialAmount = it },
                        label = "مبلغ یا ارزش",
                        currency = "ریال",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = (financialRecordType == "assets" || !financialCounterpartyId.isNullOrBlank()), onClick = {
                    val title = financialTitle.trim()
                    val amount = financialAmount.toLongOrNull()
                    val type = financialRecordType ?: return@TextButton
                    val collection = if (type == "borrowed") "loans" else type
                    if (title.isNotBlank() && amount != null && amount > 0L && (type == "assets" || !financialCounterpartyId.isNullOrBlank())) {
                        val id = java.util.UUID.randomUUID().toString()
                        val payload = org.json.JSONObject()
                            .put("id", id)
                            .put("title", title)
                            .put("amount", amount)
                            .put("counterpartyId", financialCounterpartyId.orEmpty())
                            .put("person", financialTitle)
                            .put("kind", if (type == "borrowed") "borrow" else if (type == "loans") "lend" else "asset")
                            .put("type", if (type == "borrowed") "payable" else if (type == "loans") "receivable" else "asset")
                            .put("direction", if (type == "borrowed") "from_me" else if (type == "loans") "to_me" else "owned")
                            .toString()
                        scope.launch {
                            db.tallyBackup().saveOperationalRecords(listOf(
                                TallyOperationalRecordEntity(
                                    collectionName = collection,
                                    recordId = id,
                                    title = title,
                                    kind = if (type == "borrowed") "borrow" else if (type == "loans") "lend" else "asset",
                                    status = "active",
                                    amount = amount,
                                    dateValue = System.currentTimeMillis().toString(),
                                    accountId = "",
                                    person = if (type == "loans" || type == "borrowed") title else "",
                                    groupId = "",
                                    part = null,
                                    parts = null,
                                    direction = if (type == "borrowed") "from_me" else if (type == "loans") "to_me" else "owned",
                                    currency = "IRR",
                                    payloadJson = payload
                                )
                            ))
                            db.tallyBackup().saveRecords(listOf(TallyBackupRecordEntity(collection, id, payload)))
                            financialRecordType = null
                        }
                    }
                }) { Text("ذخیره") }
            },
            dismissButton = { TextButton(onClick = { financialRecordType = null }) { Text("انصراف") } }
        )
    }

    if (showNewAccount) {
        ModalBottomSheet(
            onDismissRequest = { showNewAccount = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (editingAccountId == null) "حساب جدید" else "ویرایش حساب",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Column(Modifier.fillMaxWidth().heightIn(max = 660.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
                        color = androidx.compose.ui.graphics.Color(accountColor)) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val previewBankId = bankLogoId.ifBlank {
                                bankIdFromCard(bankCardNumber) ?: bankIdFromSheba(bankSheba).orEmpty()
                            }
                            if (accountType == "bank" && previewBankId.isNotBlank()) {
                                BankLogo(previewBankId, bankLogoImageLoader, Modifier.size(54.dp))
                            } else if (accountEmoji.isNotBlank()) {
                                Text(accountEmoji, style = MaterialTheme.typography.headlineLarge)
                            } else {
                                Icon(when (accountIcon) {
                                    "bank" -> Icons.Outlined.AccountBalance
                                    "card" -> Icons.Outlined.CreditCard
                                    else -> Icons.Outlined.AccountBalanceWallet
                                }, contentDescription = null, modifier = Modifier.size(42.dp),
                                    tint = if (androidx.compose.ui.graphics.Color(accountColor).luminance() > .52f) androidx.compose.ui.graphics.Color(0xFF17211E) else androidx.compose.ui.graphics.Color.White)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(accountName.ifBlank { "نام حساب" }, color = if (androidx.compose.ui.graphics.Color(accountColor).luminance() > .52f) androidx.compose.ui.graphics.Color(0xFF17211E) else androidx.compose.ui.graphics.Color.White,
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(formatAmount(balance.toLongOrNull() ?: 0L) + " " + currency,
                                    color = if (androidx.compose.ui.graphics.Color(accountColor).luminance() > .52f) androidx.compose.ui.graphics.Color(0xFF17211E).copy(alpha = .78f) else androidx.compose.ui.graphics.Color.White.copy(alpha = .82f),
                                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    OutlinedTextField(accountName, { accountName = it.take(30) }, modifier = Modifier.fillMaxWidth(),
                        label = { Text("نام حساب") }, singleLine = true)
                    Text("نوع حساب", style = MaterialTheme.typography.labelLarge)
                    listOf("bank" to "حساب بانکی", "cash" to "نقدی", "card" to "کارت اعتباری",
                        "savings" to "پس‌انداز", "custom" to "حساب دلخواه").chunked(2).forEach { group ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            group.forEach { (key, title) ->
                                FilterChip(selected = accountType == key, onClick = {
                                    accountType = key
                                    accountIcon = when (key) { "bank" -> "bank"; "card" -> "card"; else -> "wallet" }
                                }, label = { Text(title) })
                            }
                        }
                    }
                    if (accountType == "custom") {
                        Text("نوع‌های دلخواه", style = MaterialTheme.typography.labelLarge)
                        customAccountTypes.chunked(2).forEach { group ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                group.forEach { typeName ->
                                    FilterChip(
                                        selected = accountName.isNotBlank() && runCatching {
                                            org.json.JSONObject(accounts.firstOrNull { it.id == editingAccountId }?.payloadJson ?: "{}")
                                                .optString("customTypeName") == typeName
                                        }.getOrDefault(false),
                                        onClick = { newCustomAccountType = typeName },
                                        label = { Text(typeName) }
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = newCustomAccountType,
                                onValueChange = { newCustomAccountType = it.take(24) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("نام نوع حساب دلخواه") }
                            )
                            TextButton(onClick = {
                                val value = newCustomAccountType.trim()
                                if (value.isNotBlank() && customAccountTypes.none { it.equals(value, true) }) {
                                    customAccountTypes = (customAccountTypes + value).sorted()
                                    accountPreferences.edit().putStringSet("custom_account_types", customAccountTypes.toSet()).apply()
                                }
                            }) { Text("افزودن") }
                        }
                        Text("نوع انتخاب‌شده: ${newCustomAccountType.ifBlank { "حساب دلخواه" }}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val currencyLocked = editingAccountId != null && hasTransactionsForEditingAccount
                    Text("واحد پول", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("IRR" to "ریال", "IRT" to "تومان", "USD" to "دلار", "EUR" to "یورو").forEach { (code, title) ->
                            FilterChip(selected = currency == code, enabled = !currencyLocked,
                                onClick = { currency = code }, label = { Text(title) })
                        }
                    }
                    if (currencyLocked) Text("واحد پول حسابی که تراکنش دارد قابل تغییر نیست؛ برای حفظ ارزش سوابق مالی، حساب جداگانه بساز.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AmountField(
                        value = balance,
                        onValueChange = { balance = it },
                        label = if (accountType == "card") "بدهی فعلی کارت" else "موجودی آغازین",
                        currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (accountType == "bank") {
                        Text("شناسه‌های بانکی (اختیاری)", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(bankCardNumber, { bankCardNumber = accountDigits(it).take(16) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("شماره کارت ۱۶ رقمی") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        OutlinedButton(onClick = { captureBankCard() }, modifier = Modifier.fillMaxWidth()) {
                            Text("عکس‌گرفتن و تشخیص شماره کارت")
                        }
                        Text("شماره تشخیص‌داده‌شده را حتماً با کارت اصلی تطبیق بده؛ عکس پس از خواندن از حافظه موقت پاک می‌شود.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(bankSheba, { bankSheba = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(26) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("شماره شبا") })
                        OutlinedTextField(bankAccountNumber, { bankAccountNumber = accountDigits(it).take(20) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("شماره حساب") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Text("نشان بانک", style = MaterialTheme.typography.labelLarge)
                        val bankChoices = listOf(
                            "" to "تشخیص خودکار", "melli" to "ملی", "mellat" to "ملت", "tejarat" to "تجارت",
                            "saderat" to "صادرات", "sepah" to "سپه", "refah" to "رفاه", "maskan" to "مسکن",
                            "keshavarzi" to "کشاورزی", "sanat-madan" to "صنعت و معدن", "post" to "پست بانک",
                            "tosee-saderat" to "توسعه صادرات", "tosee-taavon" to "توسعه تعاون",
                            "parsian" to "پارسیان", "pasargad" to "پاسارگاد", "karafarin" to "کارآفرین",
                            "saman" to "سامان", "blu" to "بلو", "eghtesad-novin" to "اقتصاد نوین",
                            "sarmayeh" to "سرمایه", "sina" to "سینا", "mehr-iran" to "مهر ایران",
                            "shahr" to "شهر", "gardeshgari" to "گردشگری", "dey" to "دی",
                            "iran-zamin" to "ایران‌زمین", "resalat" to "رسالت", "melal" to "ملل",
                            "khavarmianeh" to "خاورمیانه", "iran-venezuela" to "ایران و ونزوئلا",
                            "central-bank" to "بانک مرکزی"
                        )
                        Text("بانک را انتخاب کن؛ با واردکردن شماره کارت یا شبا هم تشخیص خودکار انجام می‌شود.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            bankChoices.forEach { (key, title) ->
                                Surface(Modifier.width(88.dp).clickable { bankLogoId = key },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (bankLogoId == key) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = androidx.compose.foundation.BorderStroke(
                                        if (bankLogoId == key) 2.dp else 1.dp,
                                        if (bankLogoId == key) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                                    Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        if (key.isBlank()) {
                                            Icon(Icons.Outlined.AccountBalance, contentDescription = null, modifier = Modifier.size(34.dp))
                                        } else BankLogo(key, bankLogoImageLoader, Modifier.size(34.dp))
                                        Text(title, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                                    }
                                }
                            }
                        }
                    }
                    Text("رنگ حساب", style = MaterialTheme.typography.labelLarge)
                    val accountPalette = listOf("#15A06F", "#C98500", "#0A91B8", "#7C9A0D", "#A646C9", "#E0578C", "#4B5FD6", "#E0504F", "#2A78D6", "#DF5F2B", "#00897B", "#B0671F", "#5F7389", "#C2185B", "#689F38", "#6A3FB5", "#0288D1", "#A1887F")
                    val availableColors = (accountPalette + customAccountColors).distinct()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        availableColors.chunked(9).forEach { group ->
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                group.forEach { hex ->
                                    val color = android.graphics.Color.parseColor(hex)
                                    Surface(Modifier.size(32.dp).clickable { accountColor = color }, shape = CircleShape,
                                        color = androidx.compose.ui.graphics.Color(color),
                                        border = androidx.compose.foundation.BorderStroke(if (accountColor == color) 3.dp else 1.dp,
                                            if (accountColor == color) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)) {}
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(customColorHex, { customColorHex = it.take(7) }, modifier = Modifier.weight(1f),
                            singleLine = true, label = { Text("رنگ دلخواه؛ مانند #12A4C7") })
                        TextButton(onClick = {
                            runCatching { android.graphics.Color.parseColor(customColorHex.trim()) }
                                .onSuccess { accountColor = it; customAccountColors = (customAccountColors + customColorHex.trim().uppercase()).distinct().takeLast(36) }
                                .onFailure { accountFormError = "کد رنگ معتبر نیست." }
                        }) { Text("اعمال") }
                    }
                    Text("نشان و شکلک حساب", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("wallet", "bank", "card").forEach { key ->
                            FilterChip(selected = accountIcon == key && accountEmoji.isBlank(), onClick = { accountIcon = key; accountEmoji = "" },
                                label = { Text(when (key) { "bank" -> "بانک"; "card" -> "کارت"; else -> "کیف پول" }) })
                        }
                    }
                    OutlinedTextField(
                        value = emojiSearch,
                        onValueChange = { emojiSearch = it.take(24) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("جست‌وجوی شکلک؛ مانند خانه، خودرو یا پول") }
                    )
                    accountEmojiOptions.filter { emojiSearch.isBlank() || accountEmojiTags[it].orEmpty().contains(emojiSearch.trim(), ignoreCase = true) }.chunked(6).forEach { group ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            group.forEach { emoji ->
                                Surface(Modifier.size(40.dp).clickable { accountEmoji = emoji }, shape = RoundedCornerShape(12.dp),
                                    color = if (accountEmoji == emoji) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = androidx.compose.foundation.BorderStroke(if (accountEmoji == emoji) 2.dp else 1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                                    Box(contentAlignment = Alignment.Center) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
                                }
                            }
                        }
                    }
                    OutlinedTextField(accountEmoji, { accountEmoji = it.take(8) }, modifier = Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text("شکلک دلخواه") })
                    accountFormError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { showNewAccount = false }, modifier = Modifier.weight(1f)) { Text("انصراف") }
                    Button(onClick = {
                        val name = accountName.trim()
                    val card = accountDigits(bankCardNumber)
                    val sheba = bankSheba.trim().uppercase().replace(" ", "")
                    when {
                        name.isBlank() -> accountFormError = "نام حساب را وارد کن."
                        accountType == "custom" && newCustomAccountType.isBlank() -> accountFormError = "نوع دلخواه حساب را مشخص کن."
                        accountType == "bank" && card.isNotBlank() && !validBankCard(card) -> accountFormError = "شماره کارت معتبر نیست."
                        accountType == "bank" && sheba.isNotBlank() && !validSheba(sheba) -> accountFormError = "شماره شبا معتبر نیست."
                        else -> {
                            val cardBank = if (card.isBlank()) null else bankIdFromCard(card)
                            val shebaBank = if (sheba.isBlank()) null else bankIdFromSheba(sheba)
                            if (cardBank != null && shebaBank != null && !compatibleBankIds(cardBank, shebaBank)) {
                                accountFormError = "بانک شماره کارت و شبا با یکدیگر مطابقت ندارند."
                                return@Button
                            }
                            val detectedBank = cardBank ?: shebaBank ?: ""

                            val old = accounts.firstOrNull { it.id == editingAccountId }
                            val opening = balance.toLongOrNull() ?: 0L
                            val signedBalance = if (accountType == "card") -kotlin.math.abs(opening) else opening
                            val payload = org.json.JSONObject(old?.payloadJson ?: "{}")
                                .put("accountType", accountType)
                                .put("chobkhatColor", String.format("#%06X", 0xFFFFFF and accountColor))
                                .put("chobkhatIcon", accountIcon)
                                 .put("chobkhatEmoji", accountEmoji)
                                .put("chobkhatCustomColors", org.json.JSONArray(customAccountColors))
                                .put("customTypeName", if (accountType == "custom") newCustomAccountType.trim() else "")
                                .put("bankId", detectedBank.ifBlank { bankLogoId })
                                .put("bankLogoId", bankLogoId.ifBlank { detectedBank })
                                .put("bankCardNumber", card).put("bankCardLast4", card.takeLast(4))
                                .put("bankIban", sheba).put("bankIbanLast4", accountDigits(sheba).takeLast(4))
                                .put("bankAccountNumber", accountDigits(bankAccountNumber))
                                .put("bankAccountLast4", accountDigits(bankAccountNumber).takeLast(4))
                            val item = AccountEntity(
                                id = editingAccountId ?: java.util.UUID.randomUUID().toString(),
                                name = name,
                                balanceMinor = if (editingAccountId == null) signedBalance else (old?.balanceMinor ?: signedBalance),
                                currencyCode = currency,
                                archived = false,
                                payloadJson = payload.toString()
                            )
                            scope.launch {
                                db.accounts().upsert(item)
                                if (editingAccountId != null) {
                                    db.accounts().adjustBalance(item.id, signedBalance - item.balanceMinor)
                                }
                                selectedAccount = item.copy(balanceMinor = signedBalance)
                                showNewAccount = false
                                accountFormError = null
                            }
                        }
                    }
                
                    }, modifier = Modifier.weight(1f)) { Text("ذخیره") }
                }
            }
        }
    }

    val account = selectedAccount
    if (account != null) {
        ModalBottomSheet(sheetState = accountDetailSheetState, onDismissRequest = { selectedAccount = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val meta = runCatching { org.json.JSONObject(account.payloadJson) }.getOrNull()
                val cardColor = runCatching {
                    android.graphics.Color.parseColor(meta?.optString("chobkhatColor").orEmpty().ifBlank { "#176B5B" })
                }.getOrDefault(0xFF176B5B.toInt())
                val foreground = if (androidx.compose.ui.graphics.Color(cardColor).luminance() > .52f) androidx.compose.ui.graphics.Color(0xFF17211E) else androidx.compose.ui.graphics.Color.White
                Surface(shape = RoundedCornerShape(20.dp), color = androidx.compose.ui.graphics.Color(cardColor)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val detailBankLogo = meta?.optString("bankLogoId").orEmpty()
                            .ifBlank { meta?.optString("bankId").orEmpty() }
                        if (detailBankLogo.isNotBlank() && detailBankLogo != "null") {
                            BankLogo(detailBankLogo, bankLogoImageLoader, Modifier.size(64.dp))
                        } else if (meta?.optString("chobkhatEmoji").orEmpty().isNotBlank()) Text(meta?.optString("chobkhatEmoji").orEmpty(), style = MaterialTheme.typography.headlineMedium)
                        else Icon(when (meta?.optString("chobkhatIcon")) {
                            "bank" -> Icons.Outlined.AccountBalance
                            "card" -> Icons.Outlined.CreditCard
                            else -> Icons.Outlined.AccountBalanceWallet
                        }, contentDescription = null, tint = foreground)
                        Text(account.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = foreground)
                        Text(formatAmount(account.balanceMinor), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = foreground)
                    }
                }
                val bankCard = meta?.optString("bankCardNumber").orEmpty()
                val bankShebaValue = meta?.optString("bankIban").orEmpty()
                val bankAccountValue = meta?.optString("bankAccountNumber").orEmpty()
                if (bankCard.isNotBlank() || bankShebaValue.isNotBlank() || bankAccountValue.isNotBlank()) {
                    Text("مشخصات بانکی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (bankCard.isNotBlank()) BankIdentifierRow("شماره کارت", bankCard) { copyAccountValue(context, "شماره کارت", bankCard) }
                            if (bankShebaValue.isNotBlank()) BankIdentifierRow("شماره شبا", bankShebaValue) { copyAccountValue(context, "شماره شبا", bankShebaValue) }
                            if (bankAccountValue.isNotBlank()) BankIdentifierRow("شماره حساب", bankAccountValue) { copyAccountValue(context, "شماره حساب", bankAccountValue) }
                        }
                    }
                }
                LaunchedEffect(account.id) {
                    correctionBalance = kotlin.math.abs(account.balanceMinor).toString()
                    correctionNote = ""
                    showBalanceCorrection = true
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showShareDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("اشتراک‌گذاری")
                    }
                    OutlinedButton(onClick = { showQrDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("کد QR")
                    }
                }
                if (account.id.isNotBlank()) {
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text("اصلاح موجودی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("موجودی ثبت‌شده: ${formatAmount(account.balanceMinor)} ${account.currencyCode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            AmountField(
                                value = correctionBalance,
                                onValueChange = { correctionBalance = it },
                                label = "موجودی واقعی حساب",
                                currency = if (account.currencyCode == "IRR") "ریال" else if (account.currencyCode == "IRT") "تومان" else account.currencyCode,
                                modifier = Modifier.fillMaxWidth()
                            )
                            val entered = correctionBalance.toLongOrNull()
                            if (entered != null) {
                                val normalizedTarget = if (meta?.optString("accountType") == "card") -kotlin.math.abs(entered) else entered
                                val difference = normalizedTarget - account.balanceMinor
                                Text(
                                    if (difference == 0L) "موجودی حساب تغییری نمی‌کند."
                                    else "اختلاف قابل ثبت: ${if (difference > 0) "+" else "−"}${formatAmount(kotlin.math.abs(difference))} ${account.currencyCode}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (difference == 0L) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            OutlinedTextField(correctionNote, { correctionNote = it }, modifier = Modifier.fillMaxWidth(), label = { Text("علت اصلاح (اختیاری)") }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> correctionNote = if (correctionNote.isBlank()) recognized else "$correctionNote ${recognized.trim()}" }) }, minLines = 2)
                            Text("اختلاف موجودی به‌صورت رویداد مستقل در تاریخچه ثبت می‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick = {
                                val raw = correctionBalance.toLongOrNull()
                                if (raw == null) error = "موجودی واردشده معتبر نیست."
                                else {
                                    val target = if (meta?.optString("accountType") == "card") -kotlin.math.abs(raw) else raw
                                    val delta = target - account.balanceMinor
                                    if (delta == 0L) showBalanceCorrection = false else {
                                        val now = System.currentTimeMillis()
                                        val payload = org.json.JSONObject().put("operation", "balance_correction").put("previousBalance", account.balanceMinor).put("newBalance", target).put("delta", delta).put("note", correctionNote.trim()).toString()
                                        scope.launch {
                                            db.accounts().adjustBalance(account.id, delta)
                                            db.transactions().upsert(app.chobkhat.data.local.TransactionEntity(
                                                id = java.util.UUID.randomUUID().toString(), accountId = account.id,
                                                title = if (correctionNote.isBlank()) "اصلاح موجودی حساب" else "اصلاح موجودی: ${correctionNote.trim()}",
                                                amountMinor = delta, occurredAtEpochMillis = now, kind = "balance_adjustment", payloadJson = payload))
                                            selectedAccount = account.copy(balanceMinor = target)
                                            showBalanceCorrection = false
                                        }
                                    }
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text("ثبت اصلاح موجودی") }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        editingAccountId = account.id
                        selectedAccount = null
                        accountName = account.name
                        currency = account.currencyCode
                        balance = kotlin.math.abs(account.balanceMinor).toString()
                        accountType = meta?.optString("accountType").orEmpty().ifBlank { "bank" }
                        newCustomAccountType = meta?.optString("customTypeName").orEmpty()
                        accountIcon = meta?.optString("chobkhatIcon").orEmpty().ifBlank { "wallet" }
                        accountEmoji = meta?.optString("chobkhatEmoji").orEmpty()
                        accountColor = cardColor
                        customAccountColors = buildList {
                            val stored = meta?.optJSONArray("chobkhatCustomColors")
                            if (stored != null) for (index in 0 until stored.length()) {
                                val value = stored.optString(index)
                                if (value.matches(Regex("#[0-9A-Fa-f]{6}"))) add(value.uppercase())
                            }
                        }
                        bankCardNumber = bankCard
                        bankSheba = bankShebaValue
                        bankAccountNumber = bankAccountValue
                        bankLogoId = meta?.optString("bankLogoId").orEmpty().ifBlank { meta?.optString("bankId").orEmpty() }
                        accountFormError = null
                        showNewAccount = true
                    }) { Text("ویرایش حساب") }
                }
                val accountHistoryCount = transactionCountByAccount[account.id] ?: 0
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable {
                        selectedAccount = null
                        showAccountHistory = account
                    },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("تاریخچه حساب", fontWeight = FontWeight.Bold)
                            Text("$accountHistoryCount تراکنش؛ مشاهده گردش کامل حساب",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "مشاهده تاریخچه")
                    }
                }
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("دریافت خودکار تراکنش‌ها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("تنظیم پیامک و اعلان بانکی برای این حساب",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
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
                Text("تنظیمات پیشرفته پیامک", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                OutlinedButton(
                    onClick = { smsTemplateAccount = account; selectedAccount = null },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تعریف قالب اختصاصی واریز و برداشت")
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = {
                        accountPendingMove = account
                        showMoveAccountDialog = true
                    }) { Text("حذف یا انتقال", color = MaterialTheme.colorScheme.error) }
                    if (account.archived) TextButton(onClick = {
                        scope.launch { db.accounts().upsert(account.copy(archived = false)) }
                        selectedAccount = account.copy(archived = false)
                    }) { Text("بازگردانی از بایگانی") }
                    else TextButton(onClick = {
                        scope.launch {
                            db.accounts().upsert(account.copy(archived = true))
                            db.accountSmsSenders().setEnabled(account.id, false)
                        }
                        selectedAccount = account.copy(archived = true)
                    }) { Text("بایگانی") }
                    TextButton(onClick = { selectedAccount = null }) { Text("بستن") }
                }
            }
        }
    }


    if (showMoveAccountDialog) {
        val source = accountPendingMove
        val destinations = accounts.filter {
            source != null && it.id != source.id && !it.archived &&
                it.currencyCode.equals(source.currencyCode, ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showMoveAccountDialog = false; accountPendingMove = null },
            title = { Text("حذف یا انتقال حساب") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("برای جلوگیری از شکستن سوابق، می‌توانی همه ارجاعات مالی این حساب را به حساب دیگری با همان واحد پول منتقل کنی. موجودی حساب مبدأ نیز به موجودی مقصد افزوده می‌شود.")
                    if (destinations.isEmpty()) {
                        Text("حساب فعال دیگری با واحد پول یکسان وجود ندارد. ابتدا حساب مقصد بساز یا این حساب را بایگانی کن.")
                    } else {
                        Text("انتقال سوابق به:")
                        destinations.forEach { target ->
                            TextButton(onClick = {
                                pendingMoveTarget = target
                                showMoveAccountDialog = false
                                showConfirmMoveDialog = true
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text("${target.name}  ·  ${formatAmount(target.balanceMinor)} ${target.currencyCode}")
                            }
                        }
                    }
                    TextButton(onClick = {
                        source?.let { item ->
                            scope.launch {
                                db.accounts().upsert(item.copy(archived = true))
                                db.accountSmsSenders().setEnabled(item.id, false)
                            }
                            selectedAccount = item.copy(archived = true)
                        }
                        showMoveAccountDialog = false
                        accountPendingMove = null
                        Toast.makeText(context, "حساب بایگانی شد؛ هر زمان بخواهی قابل بازگردانی است.", Toast.LENGTH_LONG).show()
                    }, modifier = Modifier.fillMaxWidth()) { Text("بایگانی به‌جای حذف") }
                    Text("بایگانی برگشت‌پذیر است؛ انتقال و حذف دائمی پس از تأیید انجام می‌شود.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    showMoveAccountDialog = false
                    accountPendingMove = null
                }) { Text("انصراف") }
            }
        )
    }

    if (showConfirmMoveDialog) {
        val from = accountPendingMove
        val target = pendingMoveTarget
        AlertDialog(
            onDismissRequest = {
                showConfirmMoveDialog = false
                pendingMoveTarget = null
            },
            title = { Text("تأیید انتقال و حذف") },
            text = {
                Text("تمام تراکنش‌ها، ارجاعات و اطلاعات پشتیبان از «${from?.name.orEmpty()}» به «${target?.name.orEmpty()}» منتقل می‌شوند و موجودی‌ها با هم جمع می‌شوند. حساب مبدأ حذف دائمی خواهد شد. این کار بازگشت خودکار ندارد.")
            },
            confirmButton = {
                TextButton(enabled = from != null && target != null, onClick = {
                    val sourceAccount = from ?: return@TextButton
                    val destination = target ?: return@TextButton
                    scope.launch {
                        try {
                            db.withTransaction {
                                db.transactions().moveAccountTransactions(sourceAccount.id, destination.id)
                                db.smsInbox().moveAccountMessages(sourceAccount.id, destination.id)
                                db.financialLoans().moveAccountLoans(sourceAccount.id, destination.id)
                                db.financialLoanEntries().moveAccountEntries(sourceAccount.id, destination.id)
                                db.tallyBackup().moveOperationalAccountReferences(sourceAccount.id, destination.id)
                                db.tallyBackup().moveRawBackupAccountReferences(sourceAccount.id, destination.id)
                                db.tallyBackup().moveArchiveAccountReferences(sourceAccount.id, destination.id)
                                db.accounts().adjustBalance(destination.id, sourceAccount.balanceMinor)
                                selectedSenders.forEach { sender ->
                                    db.accountSmsSenders().add(sender.copy(accountId = destination.id))
                                }
                                db.accountSmsSenders().deleteForAccount(sourceAccount.id)
                                db.accounts().delete(sourceAccount.id)
                            }
                            Toast.makeText(context, "سوابق و موجودی به «${destination.name}» منتقل شد.", Toast.LENGTH_LONG).show()
                            selectedAccount = null
                        } catch (failure: Exception) {
                            error = "انتقال انجام نشد: ${failure.localizedMessage ?: "خطای نامشخص"}"
                        } finally {
                            showConfirmMoveDialog = false
                            pendingMoveTarget = null
                            accountPendingMove = null
                        }
                    }
                }) { Text("تأیید انتقال و حذف") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showConfirmMoveDialog = false
                    pendingMoveTarget = null
                    showMoveAccountDialog = true
                }) { Text("بازگشت") }
            }
        )
    }

    if (showQrDialog && account != null) {
        AccountQrDialog(account = account, onDismiss = { showQrDialog = false })
    }

    if (showShareDialog && account != null) {
        val shareMeta = runCatching { org.json.JSONObject(account.payloadJson) }.getOrNull()
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("اشتراک‌گذاری اطلاعات حساب") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("مواردی را که می‌خواهی ارسال شوند انتخاب کن.")
                    if (shareMeta?.optString("bankCardNumber").orEmpty().isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = shareCard, onCheckedChange = { shareCard = it })
                            Text("شماره کارت")
                        }
                    }
                    if (shareMeta?.optString("bankIban").orEmpty().isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = shareSheba, onCheckedChange = { shareSheba = it })
                            Text("شماره شبا")
                        }
                    }
                    if (shareMeta?.optString("bankAccountNumber").orEmpty().isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = shareAccountNumber, onCheckedChange = { shareAccountNumber = it })
                            Text("شماره حساب")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val lines = mutableListOf("اطلاعات حساب: ${account.name}")
                    if (shareCard) shareMeta?.optString("bankCardNumber")?.takeIf { it.isNotBlank() }?.let { lines += "شماره کارت: $it" }
                    if (shareSheba) shareMeta?.optString("bankIban")?.takeIf { it.isNotBlank() }?.let { lines += "شماره شبا: $it" }
                    if (shareAccountNumber) shareMeta?.optString("bankAccountNumber")?.takeIf { it.isNotBlank() }?.let { lines += "شماره حساب: $it" }
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, lines.joinToString("\n"))
                    }
                    context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری اطلاعات حساب"))
                    showShareDialog = false
                }) { Text("اشتراک‌گذاری") }
            },
            dismissButton = { TextButton(onClick = { showShareDialog = false }) { Text("انصراف") } }
        )
    }

    smsTemplateAccount?.let { templateAccount ->
        AccountSmsTemplateEditor(
            account = templateAccount,
            onDismiss = {
                smsTemplateAccount = null
                selectedAccount = templateAccount
            },
            onSave = { updated ->
                scope.launch {
                    db.accounts().upsert(updated)
                    smsTemplateAccount = null
                    selectedAccount = updated
                }
            }
        )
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


@Composable
private fun BankIdentifierRow(label: String, value: String, onCopy: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        TextButton(onClick = onCopy) { Text("کپی") }
    }
}

private fun copyAccountValue(context: android.content.Context, label: String, value: String) {
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, "$label کپی شد", Toast.LENGTH_SHORT).show()
}

@Composable
private fun BankLogo(bankId: String, loader: ImageLoader, modifier: Modifier = Modifier) {
    val file = when (bankId) {
        "khavarmianeh" -> "khavar-mianeh"
        else -> bankId
    }
    val supported = setOf("blu", "dey", "eghtesad-novin", "gardeshgari", "iran-venezuela",
        "iran-zamin", "karafarin", "keshavarzi", "khavar-mianeh", "maskan", "mehr-iran", "melal",
        "mellat", "melli", "parsian", "pasargad", "post", "refah", "resalat", "saderat",
        "saman", "sanat-madan", "sarmayeh", "sepah", "shahr", "sina", "tejarat",
        "tosee-saderat", "tosee-taavon")
    if (file !in supported) {
        Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Box(contentAlignment = Alignment.Center) {
                Text(bankId.take(2).uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        return
    }
    val context = LocalContext.current
    AsyncImage(
        model = ImageRequest.Builder(context).data("file:///android_asset/banks/$file.svg").crossfade(true).build(),
        imageLoader = loader,
        contentDescription = "نشان بانک",
        modifier = modifier
    )
}

@Composable
private fun FinancialRecordsSection(
    title: String,
    subtitle: String,
    action: String,
    records: List<TallyOperationalRecordEntity>,
    recordLabel: String,
    onAdd: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (records.isEmpty()) {
                    Text("هنوز موردی ثبت نشده است.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                } else {
                    records.forEach { record ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(record.title.ifBlank { "بدون عنوان" }, fontWeight = FontWeight.SemiBold)
                                Text(recordLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(formatAmount(record.amount ?: 0L), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text(action) }
            }
        }
    }
}
