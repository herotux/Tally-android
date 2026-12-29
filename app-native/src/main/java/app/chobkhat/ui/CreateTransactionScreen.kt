package app.chobkhat.ui

import android.app.DatePickerDialog
import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import app.chobkhat.speech.TinyAsrVoiceButton
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Calendar
import java.util.Date
import java.util.UUID

private val transactionCategories = listOf("خوراک", "خرید", "رفت‌وآمد", "خانه", "قبوض", "سلامت", "تفریح", "سایر")

@Composable
fun CreateTransactionScreen(initialType: String = "expense", onBack: () -> Unit, onSaved: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val accounts by db.accounts().observeActive().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf(initialType) }
    var amountText by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var hashtagsText by remember { mutableStateOf("") }
    var selectedCounterpartyId by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf("خوراک") }
    var sourceId by remember { mutableStateOf<String?>(null) }
    var destinationId by remember { mutableStateOf<String?>(null) }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var receiptPaths by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(accounts) {
        if (sourceId == null) sourceId = accounts.firstOrNull()?.id
        if (destinationId == null) destinationId = accounts.firstOrNull { it.id != sourceId }?.id
    }
    val source = accounts.firstOrNull { it.id == sourceId }
    val destination = accounts.firstOrNull { it.id == destinationId }
    val amount = amountText.map { c -> when(c) {
        in '۰'..'۹' -> ('0'.code + c.code - '۰'.code).toChar()
        in '٠'..'٩' -> ('0'.code + c.code - '٠'.code).toChar()
        else -> c
    }}.filter(Char::isDigit).joinToString("").toLongOrNull()
    val dateLabel = remember(dateMillis) { SimpleDateFormat("EEEE d MMMM yyyy", ULocale("fa_IR@calendar=persian")).format(Date(dateMillis)) }
    val types = listOf("expense" to "خرج", "income" to "دخل", "transfer" to "جابجایی")
    val accent = when(type) {
        "income" -> MaterialTheme.colorScheme.primary
        "transfer" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(MaterialTheme.colorScheme.background)
        .padding(horizontal = 22.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("تراکنش جدید", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null) }
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)).padding(4.dp)) {
                    types.forEach { (key, label) ->
                        val selected = type == key
                        Box(Modifier.weight(1f).background(if (selected) accent.copy(alpha = .18f) else MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(12.dp)).clickable { type = key }.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
                            Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                AmountField(
                    value = amountText,
                    onValueChange = { amountText = it; error = null },
                    label = "مبلغ",
                    currency = source?.currencyCode?.let { if (it == "IRR") "ریال" else if (it == "IRT") "تومان" else it } ?: "ریال",
                    modifier = Modifier.fillMaxWidth()
                )
                AccountPicker("حساب " + if (type == "income") "دریافت" else "مبدأ", source?.name ?: "انتخاب حساب", accounts.map { it.name }) { name ->
                    sourceId = accounts.firstOrNull { it.name == name }?.id
                    if (destinationId == sourceId) destinationId = accounts.firstOrNull { it.id != sourceId }?.id
                }
                if (type == "transfer") {
                    AccountPicker("حساب مقصد", destination?.name ?: "انتخاب حساب مقصد", accounts.filter { it.id != sourceId }.map { it.name }) { name ->
                        destinationId = accounts.firstOrNull { it.name == name && it.id != sourceId }?.id
                    }
                }
                Surface(modifier = Modifier.fillMaxWidth().clickable {
                    val c = Calendar.getInstance().apply { timeInMillis = dateMillis }
                    DatePickerDialog(context, { _, y, m, d ->
                        dateMillis = Calendar.getInstance().apply { set(y, m, d, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text(dateLabel, modifier = Modifier.weight(1f))
                        Text("تغییر تاریخ", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    }
                }
                OutlinedTextField(value = description, onValueChange = { description = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("توضیحات") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null) },
                    trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> description = if (description.isBlank()) recognized else "$description ${recognized.trim()}" }) },
                    singleLine = true, shape = RoundedCornerShape(16.dp))
                OutlinedTextField(value = hashtagsText, onValueChange = { hashtagsText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("هشتگ‌ها") }, placeholder = { Text("#حقوق، #خرید_خانه، #قسط") }, supportingText = { Text("هشتگ‌ها را با فاصله یا ویرگول جدا کن.") }, singleLine = true, shape = RoundedCornerShape(16.dp))
                ReceiptAttachmentsEditor(imagePaths = receiptPaths, onChange = { receiptPaths = it })
                if (type != "transfer") {
                    CounterpartyPicker(
                        database = db,
                        selectedId = selectedCounterpartyId,
                        onSelected = { selectedCounterpartyId = it?.id },
                        label = if (type == "expense") "طرف‌حساب / فروشنده (اختیاری)" else "طرف‌حساب / پرداخت‌کننده (اختیاری)"
                    )
                    Text("دسته‌بندی", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        transactionCategories.take(4).forEach { item -> FilterChip(selected = category == item, onClick = { category = item }, label = { Text(item) }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        transactionCategories.drop(4).forEach { item -> FilterChip(selected = category == item, onClick = { category = item }, label = { Text(item) }) }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Button(onClick = {
                    when {
                        amount == null || amount <= 0L -> error = "مبلغ معتبر وارد کن."
                        source == null -> error = "ابتدا یک حساب انتخاب کن."
                        type == "transfer" && (destination == null || destination.id == source.id) -> error = "حساب مقصد را متفاوت از حساب مبدأ انتخاب کن."
                        else -> {
                            saving = true
                            val title = description.trim().ifBlank { if (type == "transfer") "جابجایی" else category }
                            scope.launch {
                                runCatching {
                                    db.withTransaction {
                                        if (type == "transfer") {
                                            val transferGroupId = UUID.randomUUID().toString()
                                            db.transactions().upsert(TransactionEntity(UUID.randomUUID().toString(), source.id, title, -amount, dateMillis, "transfer",
                                                JSONObject().put("transferGroupId", transferGroupId).put("category", "جابجایی")
                                                    .put("hashtags", parseTransactionHashtags(hashtagsText)).put("description", description.trim())
                                                    .put("receiptImagePaths", org.json.JSONArray().apply { receiptPaths.forEach(::put) }).toString()))
                                            db.transactions().upsert(TransactionEntity(UUID.randomUUID().toString(), destination!!.id, title, amount, dateMillis, "transfer",
                                                JSONObject().put("transferGroupId", transferGroupId).put("category", "جابجایی")
                                                    .put("receiptImagePaths", org.json.JSONArray().apply { receiptPaths.forEach(::put) }).toString()))
                                            db.accounts().adjustBalance(source.id, -amount)
                                            db.accounts().adjustBalance(destination.id, amount)
                                        } else {
                                            val signed = if (type == "income") amount else -amount
                                            db.transactions().upsert(TransactionEntity(UUID.randomUUID().toString(), source.id, title, signed, dateMillis, type, JSONObject().put("category", category).put("description", description.trim()).put("counterpartyId", selectedCounterpartyId.orEmpty()).put("hashtags", parseTransactionHashtags(hashtagsText))
                                                    .put("receiptImagePaths", org.json.JSONArray().apply { receiptPaths.forEach(::put) }).toString()))
                                            db.accounts().adjustBalance(source.id, signed)
                                        }
                                    }
                                }.onSuccess { onSaved() }.onFailure { error = "ثبت تراکنش انجام نشد. دوباره تلاش کن."; saving = false }
                            }
                        }
                    }
                }, modifier = Modifier.fillMaxWidth(), enabled = !saving && accounts.isNotEmpty(), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Outlined.Payments, contentDescription = null); Spacer(Modifier.width(8.dp))
                    Text(if (saving) "در حال ثبت…" else "ثبت تراکنش")
                }
            }
        }
        if (accounts.isEmpty()) Text("برای ثبت تراکنش ابتدا یک حساب بساز.", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun AccountPicker(title: String, selected: String, options: List<String>, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            Surface(modifier = Modifier.fillMaxWidth().clickable { expanded = true }, shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant) { Text(selected, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { onSelected(option); expanded = false }) }
            }
        }
    }
}

internal fun parseTransactionHashtags(raw: String): org.json.JSONArray {
    val result = org.json.JSONArray()
    raw.split(Regex("""[\s،,;；]+"""))
        .map { it.trim().removePrefix("#").trim() }
        .map { it.replace(Regex("""[^\p{L}\p{N}_-]"""), "") }
        .filter { it.isNotBlank() }
        .distinct()
        .forEach { result.put("#$it") }
    return result
}
