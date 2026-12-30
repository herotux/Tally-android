package app.chobkhat.ui

import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import app.chobkhat.data.sms.SmsImportManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.chobkhat.core.format.formatAmount
import app.chobkhat.speech.TinyAsrVoiceButton
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.CounterpartyEntity
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import androidx.room.withTransaction
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Date
import java.util.UUID
import kotlin.math.abs

private enum class TransactionFilter(val label: String) {
    ALL("همه"), INCOME("دریافت"), EXPENSE("پرداخت"), TRANSFER("جابجایی"), ADJUSTMENT("اصلاح موجودی"), LOAN("قرض و طلب")
}

private fun TransactionEntity.isTransfer(): Boolean = kind.equals("transfer", true) || kind.contains("جابجایی")
private fun TransactionEntity.isAdjustment(): Boolean = kind.equals("balance_adjustment", true) || kind.equals("adjust", true)
private fun TransactionEntity.isLoan(): Boolean = kind.equals("loan", true) || payloadJson.contains("loanId")
private fun TransactionEntity.isIncome(): Boolean {
    val value = kind.lowercase()
    return value == "income" || value.contains("درآمد") || value.contains("دریافت")
}
private fun TransactionEntity.isExpense(): Boolean {
    val value = kind.lowercase()
    return value == "expense" || value.contains("هزینه") || value.contains("پرداخت")
}
private fun transactionBalanceDelta(item: TransactionEntity): Long = when {
    item.isExpense() -> -abs(item.amountMinor)
    item.isIncome() -> abs(item.amountMinor)
    else -> item.amountMinor
}

private fun transactionMeta(item: TransactionEntity): JSONObject =
    runCatching { JSONObject(item.payloadJson) }.getOrDefault(JSONObject())

private data class TransferInfo(
    val sourceAccountId: String,
    val destinationAccountId: String,
    val sourceAmount: Long,
    val destinationAmount: Long,
    val pairedTransaction: TransactionEntity? = null
)

private data class LegacyTransferKey(val amount: Long, val title: String, val timestamp: Long, val negative: Boolean)
private data class TransferIndexes(val pairs: Map<String, TransactionEntity>, val infos: Map<String, TransferInfo>)

private fun buildTransferIndexes(all: List<TransactionEntity>): TransferIndexes {
    val transfers = all.filter { it.isTransfer() }
    val groups = transfers.associate { it.id to transactionMeta(it).optString("transferGroupId") }
    val pairs = mutableMapOf<String, TransactionEntity>()
    val grouped = transfers.filter { !groups[it.id].isNullOrBlank() }.groupBy { groups[it.id].orEmpty() }
    grouped.values.forEach { rows ->
        rows.forEach { item ->
            val matches = rows.filter { it.id != item.id && ((it.amountMinor < 0) != (item.amountMinor < 0)) }
            if (matches.size == 1) pairs[item.id] = matches.single()
        }
    }
    val legacy = transfers.filter { groups[it.id].isNullOrBlank() }.groupBy {
        LegacyTransferKey(abs(it.amountMinor), it.title, it.occurredAtEpochMillis, it.amountMinor < 0)
    }
    legacy.forEach { (key, rows) ->
        val opposite = LegacyTransferKey(key.amount, key.title, key.timestamp, !key.negative)
        val matches = legacy[opposite].orEmpty()
        rows.forEach { item ->
            val candidates = matches.filter { it.id != item.id }
            if (candidates.size == 1) pairs[item.id] = candidates.single()
        }
    }
    val infos = transfers.mapNotNull { item ->
        val pair = pairs[item.id]
        val info = if (pair != null) {
            val source = if (item.amountMinor < 0) item else pair
            val destination = if (item.amountMinor > 0) item else pair
            TransferInfo(source.accountId, destination.accountId, abs(source.amountMinor), abs(destination.amountMinor), pair)
        } else {
            val meta = transactionMeta(item)
            val destinationId = meta.optString("destinationAccountId").ifBlank { meta.optString("to") }
            if (destinationId.isBlank()) null else {
                val destinationAmount = meta.optString("toAmount").toLongOrNull() ?: meta.optLong("toAmount", abs(item.amountMinor))
                TransferInfo(item.accountId, destinationId, abs(item.amountMinor), abs(destinationAmount))
            }
        }
        info?.let { item.id to it }
    }.toMap()
    return TransferIndexes(pairs, infos)
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(modifier: Modifier = Modifier, onSmsReviewClick: () -> Unit = {}, onDraftsClick: () -> Unit = {}, onStatementImportClick: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val transactions by db.transactions().observeAll().collectAsState(initial = emptyList())
    val pendingSms by db.smsInbox().observeUnreviewed().collectAsState(initial = emptyList())
    val pendingDrafts by db.transactionDrafts().observeAll().collectAsState(initial = emptyList())
    val accounts by db.accounts().observeAll().collectAsState(initial = emptyList())
    val counterparties by db.counterparties().observeAll().collectAsState(initial = emptyList())

    var typeFilter by rememberSaveable { mutableStateOf(TransactionFilter.ALL) }
    var accountFilter by rememberSaveable { mutableStateOf("") }
    var categoryFilter by rememberSaveable { mutableStateOf("") }
    var personFilter by rememberSaveable { mutableStateOf("") }
    var fromAccountFilter by rememberSaveable { mutableStateOf("") }
    var toAccountFilter by rememberSaveable { mutableStateOf("") }
    var minAmountFilter by rememberSaveable { mutableStateOf("") }
    var maxAmountFilter by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedPeriod by rememberSaveable { mutableStateOf<HomePeriod?>(null) }
    var periodAnchor by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var rangeStart by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var rangeEnd by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var showPeriodDialog by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    val selectedRange = selectedPeriod?.let { homeDateRange(it, periodAnchor, rangeStart, rangeEnd) }
    val accountNames = remember(accounts) { accounts.associate { it.id to it.name } }
    val counterpartyNames = remember(counterparties) { counterparties.associate { it.id to it.name } }
    val transferIndexes = remember(transactions) { buildTransferIndexes(transactions) }
    val metadataById = remember(transactions) { transactions.associate { it.id to transactionMeta(it) } }
    val searchHaystackById = remember(transactions, accountNames, counterpartyNames, transferIndexes, metadataById) {
        transactions.associate { tx ->
            val meta = metadataById[tx.id] ?: JSONObject()
            val transfer = transferIndexes.infos[tx.id]
            val person = meta.optString("counterpartyId")
            tx.id to listOf(tx.title, tx.kind, meta.optString("category"), tx.amountMinor.toString(),
                formatAmount(abs(tx.amountMinor)), accountNames[tx.accountId].orEmpty(),
                transfer?.let { accountNames[it.sourceAccountId].orEmpty() }.orEmpty(),
                transfer?.let { accountNames[it.destinationAccountId].orEmpty() }.orEmpty(),
                counterpartyNames[person].orEmpty(), meta.optString("description"), meta.optString("hashtags")).joinToString(" ")
        }
    }
    val categories = remember(metadataById) {
        metadataById.values.map { it.optString("category") }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val visible = remember(transactions, accountNames, counterpartyNames, typeFilter, accountFilter, categoryFilter, personFilter,
        fromAccountFilter, toAccountFilter, minAmountFilter, maxAmountFilter, query, selectedRange) {
        val filtered = transactions.filter { tx ->
            val meta = metadataById[tx.id] ?: JSONObject()
            val transfer = transferIndexes.infos[tx.id]
            val matchesPeriod = selectedRange == null ||
                (tx.occurredAtEpochMillis >= selectedRange.start && tx.occurredAtEpochMillis < selectedRange.end)
            val matchesType = when (typeFilter) {
                TransactionFilter.ALL -> true
                TransactionFilter.INCOME -> tx.isIncome()
                TransactionFilter.EXPENSE -> tx.isExpense()
                TransactionFilter.TRANSFER -> tx.isTransfer()
                TransactionFilter.ADJUSTMENT -> tx.isAdjustment()
                TransactionFilter.LOAN -> tx.isLoan()
            }
            val category = meta.optString("category")
            val person = meta.optString("counterpartyId")
            val amount = abs(tx.amountMinor)
            val minAmount = minAmountFilter.toLongOrNull()
            val maxAmount = maxAmountFilter.toLongOrNull()
            val accountMatches = accountFilter.isBlank() || tx.accountId == accountFilter ||
                transfer?.sourceAccountId == accountFilter || transfer?.destinationAccountId == accountFilter
            val haystack = searchHaystackById[tx.id].orEmpty()
            matchesPeriod && matchesType && accountMatches &&
                (categoryFilter.isBlank() || category == categoryFilter) &&
                (personFilter.isBlank() || person == personFilter) &&
                (fromAccountFilter.isBlank() || transfer?.sourceAccountId == fromAccountFilter) &&
                (toAccountFilter.isBlank() || transfer?.destinationAccountId == toAccountFilter) &&
                (minAmount == null || amount >= minAmount) && (maxAmount == null || amount <= maxAmount) &&
                (query.isBlank() || haystack.contains(query.trim(), ignoreCase = true))
        }
        val emitted = mutableSetOf<String>()
        filtered.filter { tx ->
            if (!tx.isTransfer()) true
            else if (tx.id in emitted) false
            else {
                emitted += tx.id
                transferIndexes.pairs[tx.id]?.let { emitted += it.id }
                true
            }
        }
    }
    val activeFilterCount = listOf(accountFilter, categoryFilter, personFilter, fromAccountFilter, toAccountFilter,
        minAmountFilter, maxAmountFilter).count { it.isNotBlank() } + if (typeFilter != TransactionFilter.ALL) 1 else 0
    val persianDate = remember { SimpleDateFormat("d MMMM yyyy", ULocale("fa_IR@calendar=persian")) }

    Column(modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        ChobPageHeader(
            title = "تراکنش‌ها",
            subtitle = "${visible.size} مورد از ${transactions.size} تراکنش"
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = onStatementImportClick) { Text("واردسازی") }
            TextButton(onClick = onDraftsClick) {
                Text(if (pendingDrafts.isEmpty()) "پیش‌نویس‌ها" else "پیش‌نویس‌ها (${pendingDrafts.size})")
            }
            IconButton(onClick = {
                if (!refreshing) scope.launch {
                    refreshing = true
                    runCatching {
                        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                            SmsImportManager.importRecent(context, db) else 0
                    }.onSuccess { count -> notice = if (count > 0) "$count پیامک جدید بررسی شد." else "اطلاعات تراکنش‌ها به‌روز است." }
                     .onFailure { notice = it.localizedMessage ?: "به‌روزرسانی انجام نشد." }
                    refreshing = false
                }
            }, enabled = !refreshing) {
                if (refreshing) CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Refresh, contentDescription = "به‌روزرسانی تراکنش‌ها")
            }
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.BadgedBox(badge = {
                if (pendingSms.isNotEmpty()) {
                    androidx.compose.material3.Badge {
                        Text(if (pendingSms.size > 99) "۹۹+" else pendingSms.size.toString())
                    }
                }
            }) {
                IconButton(onClick = onSmsReviewClick) {
                    Icon(
                        Icons.Outlined.Notifications,
                        contentDescription = "پیامک‌های بانکی",
                        tint = if (pendingSms.isNotEmpty()) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("جست‌وجو در تراکنش‌ها") },
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                modifier = Modifier.weight(1f).clickable { showPeriodDialog = true },
                shape = RoundedCornerShape(14.dp),
                color = if (selectedPeriod == null) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(selectedRange?.label ?: "همه زمان‌ها", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text("⌄", style = MaterialTheme.typography.titleMedium)
                }
            }
            FilledTonalButton(onClick = { showFilters = true }) {
                Icon(Icons.Outlined.FilterList, contentDescription = null)
                Spacer(Modifier.width(5.dp))
                Text(if (activeFilterCount == 0) "فیلترها" else "فیلترها ($activeFilterCount)")
            }
            if (selectedPeriod != null) IconButton(onClick = { selectedPeriod = null }) {
                Text("×", style = MaterialTheme.typography.titleLarge)
            }
        }
        if (showPeriodDialog) {
            HomePeriodDialog(
                period = selectedPeriod ?: HomePeriod.MONTH,
                anchor = selectedRange?.start ?: periodAnchor,
                rangeStart = if (selectedPeriod == HomePeriod.RANGE) rangeStart else periodAnchor,
                rangeEnd = if (selectedPeriod == HomePeriod.RANGE) rangeEnd else periodAnchor,
                onDismiss = { showPeriodDialog = false },
                onApply = { newPeriod, anchor, start, end ->
                    selectedPeriod = newPeriod; periodAnchor = anchor
                    rangeStart = start; rangeEnd = end; showPeriodDialog = false
                }
            )
        }
        if (activeFilterCount > 0) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (typeFilter != TransactionFilter.ALL) FilterChip(true, { typeFilter = TransactionFilter.ALL }, label = { Text(typeFilter.label + " ×") })
                accountNames[accountFilter]?.let { name -> FilterChip(true, { accountFilter = "" }, label = { Text("$name ×") }) }
                if (categoryFilter.isNotBlank()) FilterChip(true, { categoryFilter = "" }, label = { Text("$categoryFilter ×") })
                counterpartyNames[personFilter]?.let { name -> FilterChip(true, { personFilter = "" }, label = { Text("$name ×") }) }
                accountNames[fromAccountFilter]?.let { name -> FilterChip(true, { fromAccountFilter = "" }, label = { Text("از $name ×") }) }
                accountNames[toAccountFilter]?.let { name -> FilterChip(true, { toAccountFilter = "" }, label = { Text("به $name ×") }) }
                if (minAmountFilter.isNotBlank() || maxAmountFilter.isNotBlank()) FilterChip(true, { minAmountFilter = ""; maxAmountFilter = "" },
                    label = { Text("مبلغ ×") })
            }
        }
        Spacer(Modifier.height(8.dp))
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (transactions.isEmpty()) "هنوز تراکنشی ثبت نشده است." else "تراکنشی با این فیلترها پیدا نشد.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                items(visible, key = { it.id }) { tx ->
                    val meta = remember(tx.payloadJson) { transactionMeta(tx) }
                    val counterparty = counterpartyNames[meta.optString("counterpartyId")]
                    val pair = transferIndexes.pairs[tx.id]
                    val transfer = transferIndexes.infos[tx.id]
                    val color = when {
                        tx.isIncome() -> MaterialTheme.colorScheme.primary
                        tx.isExpense() -> MaterialTheme.colorScheme.error
                        tx.isAdjustment() -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { selectedId = tx.id },
                        shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(Modifier.size(42.dp), shape = RoundedCornerShape(12.dp), color = color.copy(alpha = .12f)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(when {
                                        tx.isTransfer() -> Icons.Outlined.SwapHoriz
                                        tx.isIncome() -> Icons.Outlined.ArrowDownward
                                        tx.isExpense() -> Icons.Outlined.ArrowUpward
                                        else -> Icons.Outlined.AccountBalanceWallet
                                    }, contentDescription = null, tint = color)
                                }
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(tx.title.ifBlank { if (tx.isTransfer()) "جابجایی" else "تراکنش بدون عنوان" },
                                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!counterparty.isNullOrBlank()) Text("طرف‌حساب: $counterparty",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    listOf(
                                        if (transfer != null) "از ${accountNames[transfer.sourceAccountId] ?: "حساب حذف‌شده"} به ${accountNames[transfer.destinationAccountId] ?: "حساب حذف‌شده"}"
                                        else accountNames[tx.accountId] ?: "حساب حذف‌شده",
                                        meta.optString("category").takeIf { it.isNotBlank() } ?: transactionKindLabel(tx),
                                        persianDate.format(Date(tx.occurredAtEpochMillis))
                                    ).joinToString("  •  "),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(when {
                                    tx.isTransfer() -> formatAmount(abs(tx.amountMinor))
                                    tx.isIncome() -> "+ " + formatAmount(abs(tx.amountMinor))
                                    tx.isExpense() -> "− " + formatAmount(abs(tx.amountMinor))
                                    else -> (if (tx.amountMinor > 0) "+ " else "− ") + formatAmount(abs(tx.amountMinor))
                                },
                                    color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Text(transactionKindLabel(tx), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (tx.isTransfer() && transfer == null) Text("ناقص", color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            Column(Modifier.fillMaxWidth().heightIn(max = 650.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp).padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("فیلتر تراکنش‌ها", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("نوع تراکنش", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    TransactionFilter.values().forEach { item ->
                        FilterChip(typeFilter == item, {
                            typeFilter = item
                            if (item !in listOf(TransactionFilter.ALL, TransactionFilter.INCOME, TransactionFilter.EXPENSE)) {
                                categoryFilter = ""; personFilter = ""
                            }
                            if (item != TransactionFilter.TRANSFER) {
                                fromAccountFilter = ""; toAccountFilter = ""
                            }
                        }, label = { Text(item.label) })
                    }
                }
                Text("حساب", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    FilterChip(accountFilter.isBlank(), { accountFilter = "" }, label = { Text("همه حساب‌ها") })
                    accounts.forEach { account -> FilterChip(accountFilter == account.id, { accountFilter = account.id }, label = { Text(account.name) }) }
                }
                if (typeFilter == TransactionFilter.TRANSFER || typeFilter == TransactionFilter.ALL) {
                    Text("حساب مبدأ", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        FilterChip(fromAccountFilter.isBlank(), { fromAccountFilter = "" }, label = { Text("همه") })
                        accounts.forEach { account -> FilterChip(fromAccountFilter == account.id, { fromAccountFilter = account.id }, label = { Text(account.name) }) }
                    }
                    Text("حساب مقصد", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        FilterChip(toAccountFilter.isBlank(), { toAccountFilter = "" }, label = { Text("همه") })
                        accounts.forEach { account -> FilterChip(toAccountFilter == account.id, { toAccountFilter = account.id }, label = { Text(account.name) }) }
                    }
                }
                Text("محدوده مبلغ", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AmountField(minAmountFilter, { minAmountFilter = it }, "از", modifier = Modifier.weight(1f))
                    AmountField(maxAmountFilter, { maxAmountFilter = it }, "تا", modifier = Modifier.weight(1f))
                }
                if (typeFilter == TransactionFilter.INCOME || typeFilter == TransactionFilter.EXPENSE || typeFilter == TransactionFilter.ALL) {
                    Text("دسته‌بندی", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        FilterChip(categoryFilter.isBlank(), { categoryFilter = "" }, label = { Text("همه دسته‌ها") })
                        categories.forEach { category -> FilterChip(categoryFilter == category, { categoryFilter = category }, label = { Text(category) }) }
                    }
                    Text("طرف‌حساب", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        FilterChip(personFilter.isBlank(), { personFilter = "" }, label = { Text("همه اشخاص") })
                        counterparties.forEach { person -> FilterChip(personFilter == person.id, { personFilter = person.id }, label = { Text(person.name) }) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = {
                        typeFilter = TransactionFilter.ALL; accountFilter = ""; categoryFilter = ""; personFilter = ""
                        fromAccountFilter = ""; toAccountFilter = ""; minAmountFilter = ""; maxAmountFilter = ""; query = ""
                        selectedPeriod = null
                    }) {
                        Text("پاک‌کردن همه")
                    }
                    Button(onClick = { showFilters = false }) { Text("نمایش ${visible.size} تراکنش") }
                }
            }
        }
    }

    val selected = transactions.firstOrNull { it.id == selectedId }
    selected?.let { tx ->
        val transfer = transferIndexes.infos[tx.id]
        val meta = transactionMeta(tx)
        val linked = meta.has("loanId") || meta.has("commitmentId") || tx.isLoan()
        TransactionDetailSheet(
            item = tx, accountName = accountNames[tx.accountId] ?: "حساب حذف‌شده",
            personName = counterpartyNames[meta.optString("counterpartyId")].orEmpty(),
            transferInfo = transfer,
            sourceAccountName = transfer?.let { accountNames[it.sourceAccountId] }.orEmpty(),
            destinationAccountName = transfer?.let { accountNames[it.destinationAccountId] }.orEmpty(),
            linked = linked,
            onReceiptPathsChange = { paths ->
                scope.launch {
                    db.withTransaction {
                        val current = db.transactions().get(tx.id) ?: return@withTransaction
                        val metaWithReceipts = transactionMeta(current).put("receiptImagePaths", org.json.JSONArray().apply { paths.forEach(::put) })
                        db.transactions().upsert(current.copy(payloadJson = metaWithReceipts.toString()))
                        transfer?.pairedTransaction?.let { pair ->
                            val pairMeta = transactionMeta(pair).put("receiptImagePaths", org.json.JSONArray().apply { paths.forEach(::put) })
                            db.transactions().upsert(pair.copy(payloadJson = pairMeta.toString()))
                        }
                    }
                }
            },
            onDismiss = { selectedId = null },
            onEdit = {
                if (!linked && (!tx.isTransfer() || transfer != null) && !tx.isAdjustment()) {
                    editingId = tx.id; selectedId = null
                } else notice = "این نوع تراکنش باید از صفحه مربوط به خودش ویرایش شود."
            },
            onDelete = {
                if (linked || (tx.isTransfer() && transfer == null)) {
                    notice = "برای جلوگیری از به‌هم‌خوردن مانده حساب، این تراکنش از اینجا حذف نمی‌شود."
                } else scope.launch {
                    runCatching {
                        db.withTransaction {
                            db.transactions().delete(tx.id)
                            if (transfer?.pairedTransaction != null) {
                                db.accounts().adjustBalance(tx.accountId, -transactionBalanceDelta(tx))
                                val pair = transfer.pairedTransaction
                                db.transactions().delete(pair.id)
                                db.accounts().adjustBalance(pair.accountId, -transactionBalanceDelta(pair))
                            } else if (transfer != null) {
                                db.accounts().adjustBalance(transfer.sourceAccountId, transfer.sourceAmount)
                                db.accounts().adjustBalance(transfer.destinationAccountId, -transfer.destinationAmount)
                            } else {
                                db.accounts().adjustBalance(tx.accountId, -transactionBalanceDelta(tx))
                            }
                        }
                    }.onFailure { notice = it.message ?: "حذف تراکنش انجام نشد." }
                }
                selectedId = null
            }
        )
    }

    val editing = transactions.firstOrNull { it.id == editingId }
    editing?.let { tx ->
        val transfer = transferIndexes.infos[tx.id]
        TransactionEditSheet(
            item = tx, transferInfo = transfer, accounts = accounts.filter { !it.archived },
            counterparties = counterparties, onDismiss = { editingId = null },
            onSave = { title, amount, destinationAmount, accountId, destinationId, dateMillis, category, description, personId, receiptPaths ->
                scope.launch {
                    runCatching {
                        db.withTransaction {
                            val current = db.transactions().get(tx.id) ?: error("تراکنش پیدا نشد.")
                            if (current.isTransfer()) {
                                val info = transfer ?: error("اطلاعات حساب مقصد پیدا نشد.")
                                val targetTo = destinationId ?: error("حساب مقصد را انتخاب کن.")
                                require(accountId != targetTo)
                                if (info.pairedTransaction != null) {
                                    val other = info.pairedTransaction
                                    val sourceOld = if (current.amountMinor < 0) current else other
                                    val destinationOld = if (current.amountMinor > 0) current else other
                                    db.accounts().adjustBalance(sourceOld.accountId, -sourceOld.amountMinor)
                                    db.accounts().adjustBalance(destinationOld.accountId, -destinationOld.amountMinor)
                                    val group = transactionMeta(sourceOld).optString("transferGroupId").ifBlank { UUID.randomUUID().toString() }
                                    val receiptArray = org.json.JSONArray().apply { receiptPaths.forEach(::put) }
                                    val sourceMeta = transactionMeta(sourceOld).put("transferGroupId", group).put("category", "جابجایی").put("description", description).put("receiptImagePaths", receiptArray)
                                    val destMeta = transactionMeta(destinationOld).put("transferGroupId", group).put("category", "جابجایی").put("receiptImagePaths", receiptArray)
                                    db.transactions().upsert(sourceOld.copy(accountId = accountId, title = title, amountMinor = -amount,
                                        occurredAtEpochMillis = dateMillis, payloadJson = sourceMeta.toString()))
                                    db.transactions().upsert(destinationOld.copy(accountId = targetTo, title = title, amountMinor = destinationAmount,
                                        occurredAtEpochMillis = dateMillis, payloadJson = destMeta.toString()))
                                } else {
                                    db.accounts().adjustBalance(info.sourceAccountId, info.sourceAmount)
                                    db.accounts().adjustBalance(info.destinationAccountId, -info.destinationAmount)
                                    val meta = transactionMeta(current).put("account", accountId)
                                        .put("destinationAccountId", targetTo).put("to", targetTo)
                                        .put("toAmount", destinationAmount).put("amount", amount)
                                        .put("category", "جابجایی").put("description", description)
                                        .put("receiptImagePaths", org.json.JSONArray().apply { receiptPaths.forEach(::put) })
                                    db.transactions().upsert(current.copy(accountId = accountId, title = title, amountMinor = amount,
                                        occurredAtEpochMillis = dateMillis, payloadJson = meta.toString()))
                                }
                                db.accounts().adjustBalance(accountId, -amount)
                                db.accounts().adjustBalance(targetTo, destinationAmount)
                            } else {
                                val signed = if (current.amountMinor < 0) -amount else amount
                                val newDelta = when {
                                    current.isExpense() -> -amount
                                    current.isIncome() -> amount
                                    else -> signed
                                }
                                val meta = transactionMeta(current).put("category", category).put("description", description)
                                    .put("counterpartyId", personId.orEmpty())
                                    .put("receiptImagePaths", org.json.JSONArray().apply { receiptPaths.forEach(::put) })
                                db.accounts().adjustBalance(current.accountId, -transactionBalanceDelta(current))
                                db.accounts().adjustBalance(accountId, newDelta)
                                db.transactions().upsert(current.copy(accountId = accountId, title = title, amountMinor = signed,
                                    occurredAtEpochMillis = dateMillis, payloadJson = meta.toString()))
                            }
                        }
                    }.onSuccess { editingId = null }.onFailure { notice = it.message ?: "ویرایش تراکنش انجام نشد." }
                }
            }
        )
    }
    notice?.let { message ->
        AlertDialog(onDismissRequest = { notice = null }, title = { Text("پیام") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { notice = null }) { Text("باشه") } })
    }
}

private fun transactionKindLabel(tx: TransactionEntity): String = when {
    tx.isTransfer() -> "جابجایی"
    tx.isAdjustment() -> "اصلاح موجودی"
    tx.isLoan() -> "قرض و طلب"
    tx.isIncome() -> "دریافت"
    tx.isExpense() -> "پرداخت"
    tx.amountMinor >= 0 -> "دریافت"
    else -> "پرداخت"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionDetailSheet(
    item: TransactionEntity, accountName: String, personName: String,
    transferInfo: TransferInfo?, sourceAccountName: String, destinationAccountName: String, linked: Boolean,
    onReceiptPathsChange: (List<String>) -> Unit,
    onDismiss: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit
) {
    var confirmDelete by remember(item.id) { mutableStateOf(false) }
    var receiptPaths by remember(item.id) { mutableStateOf(runCatching {
        val array = transactionMeta(item).optJSONArray("receiptImagePaths") ?: org.json.JSONArray()
        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
    }.getOrDefault(emptyList())) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(item.title.ifBlank { transactionKindLabel(item) }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(when {
                item.isTransfer() -> formatAmount(abs(item.amountMinor))
                item.isIncome() -> "+ " + formatAmount(abs(item.amountMinor))
                item.isExpense() -> "− " + formatAmount(abs(item.amountMinor))
                else -> (if (item.amountMinor >= 0) "+ " else "− ") + formatAmount(abs(item.amountMinor))
            },
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                color = when {
                    item.isTransfer() -> MaterialTheme.colorScheme.tertiary
                    item.isExpense() -> MaterialTheme.colorScheme.error
                    item.isIncome() -> MaterialTheme.colorScheme.primary
                    item.isAdjustment() -> MaterialTheme.colorScheme.secondary
                    else -> MaterialTheme.colorScheme.onSurface
                })
            DetailLine("نوع", transactionKindLabel(item))
            if (item.isTransfer() && transferInfo != null) {
                DetailLine("حساب مبدأ", sourceAccountName)
                DetailLine("حساب مقصد", destinationAccountName)
                if (transferInfo.sourceAmount != transferInfo.destinationAmount) {
                    DetailLine("مبلغ مقصد", formatAmount(transferInfo.destinationAmount))
                }
            } else DetailLine("حساب", accountName)
            DetailLine("تاریخ", SimpleDateFormat("d MMMM yyyy", ULocale("fa_IR@calendar=persian")).format(Date(item.occurredAtEpochMillis)))
            transactionMeta(item).optString("category").takeIf { it.isNotBlank() }?.let { DetailLine("دسته‌بندی", it) }
            if (personName.isNotBlank()) DetailLine("طرف‌حساب", personName)
            transactionMeta(item).optString("description").takeIf { it.isNotBlank() }?.let { DetailLine("توضیحات", it) }
            ReceiptAttachmentsEditor(imagePaths = receiptPaths, onChange = { receiptPaths = it; onReceiptPathsChange(it) })
            if (linked) Text("این تراکنش به پرونده مالی متصل است؛ تغییرات مبلغ آن باید از صفحه همان پرونده انجام شود.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { confirmDelete = true }, enabled = !linked && (!item.isTransfer() || transferInfo != null), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Delete, contentDescription = null); Spacer(Modifier.width(5.dp)); Text("حذف")
                }
                Button(onClick = onEdit, enabled = !linked && !item.isAdjustment() && (!item.isTransfer() || transferInfo != null), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Edit, contentDescription = null); Spacer(Modifier.width(5.dp)); Text("ویرایش")
                }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("حذف تراکنش؟") },
        text = { Text("این تراکنش از سوابق حذف می‌شود و موجودی حساب‌ها به‌صورت خودکار اصلاح خواهد شد.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("حذف") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("انصراف") } }
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionEditSheet(
    item: TransactionEntity, transferInfo: TransferInfo?, accounts: List<AccountEntity>,
    counterparties: List<CounterpartyEntity>, onDismiss: () -> Unit,
    onSave: (String, Long, Long, String, String?, Long, String, String, String?, List<String>) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val isTransfer = item.isTransfer()
    var title by remember(item.id) { mutableStateOf(item.title) }
    var amount by remember(item.id) { mutableStateOf((transferInfo?.sourceAmount ?: abs(item.amountMinor)).toString()) }
    var destinationAmount by remember(item.id) { mutableStateOf((transferInfo?.destinationAmount ?: abs(item.amountMinor)).toString()) }
    var accountId by remember(item.id, transferInfo?.destinationAccountId) { mutableStateOf(transferInfo?.sourceAccountId ?: item.accountId) }
    var destinationId by remember(item.id, transferInfo?.destinationAccountId) { mutableStateOf(transferInfo?.destinationAccountId.orEmpty()) }
    var dateMillis by remember(item.id) { mutableLongStateOf(item.occurredAtEpochMillis) }
    var category by remember(item.id) { mutableStateOf(transactionMeta(item).optString("category")) }
    var description by remember(item.id) { mutableStateOf(transactionMeta(item).optString("description")) }
    var personId by remember(item.id) { mutableStateOf(transactionMeta(item).optString("counterpartyId").takeIf { it.isNotBlank() }) }
    var receiptPaths by remember(item.id) { mutableStateOf(runCatching { val array = transactionMeta(item).optJSONArray("receiptImagePaths") ?: org.json.JSONArray(); (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) } }.getOrDefault(emptyList())) }
    var showDate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val dateLabel = SimpleDateFormat("EEEE d MMMM yyyy", ULocale("fa_IR@calendar=persian")).format(Date(dateMillis))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text("ویرایش تراکنش", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(title, { title = it }, modifier = Modifier.fillMaxWidth(), label = { Text("عنوان") }, singleLine = true)
            AmountField(amount, { amount = it }, if (isTransfer) "مبلغ مبدأ" else "مبلغ",
                currency = accounts.firstOrNull { it.id == accountId }?.currencyCode ?: "ریال")
            TransactionAccountPicker("حساب مبدأ", accountId, accounts, onPick = { accountId = it })
            if (isTransfer) {
                TransactionAccountPicker("حساب مقصد", destinationId, accounts.filter { it.id != accountId }, onPick = { destinationId = it })
                AmountField(destinationAmount, { destinationAmount = it }, "مبلغ مقصد",
                    currency = accounts.firstOrNull { it.id == destinationId }?.currencyCode ?: "ریال")
            }
            Surface(Modifier.fillMaxWidth().clickable { showDate = true }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(dateLabel + "  ·  تغییر تاریخ", Modifier.padding(14.dp))
            }
            if (!isTransfer) {
                OutlinedTextField(category, { category = it }, modifier = Modifier.fillMaxWidth(), label = { Text("دسته‌بندی") }, singleLine = true)
                OutlinedTextField(description, { description = it }, modifier = Modifier.fillMaxWidth(), label = { Text("توضیحات") }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> description = if (description.isBlank()) recognized else description + " " + recognized.trim() }) }, singleLine = true)
                CounterpartyPicker(database = db, selectedId = personId, onSelected = { personId = it?.id }, label = "طرف‌حساب")
            }
            ReceiptAttachmentsEditor(imagePaths = receiptPaths, onChange = { receiptPaths = it })
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = {
                val n = amount.toLongOrNull()
                val destinationValue = if (isTransfer) destinationAmount.toLongOrNull() else n
                when {
                    title.isBlank() -> error = "عنوان را وارد کن."
                    n == null || n <= 0L || destinationValue == null || destinationValue <= 0L -> error = "مبلغ معتبر وارد کن."
                    accountId.isBlank() -> error = "حساب را انتخاب کن."
                    isTransfer && (destinationId.isBlank() || destinationId == accountId) -> error = "حساب مقصد باید متفاوت باشد."
                    else -> onSave(title.trim(), n, destinationValue, accountId, if (isTransfer) destinationId else null,
                        dateMillis, category, description.trim(), personId, receiptPaths)
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("ذخیره تغییرات") }
        }
    }
    if (showDate) HomePeriodDialog(HomePeriod.DAY, dateMillis, dateMillis, dateMillis,
        onDismiss = { showDate = false },
        onApply = { _, _, start, _ -> dateMillis = start; showDate = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionAccountPicker(title: String, selectedId: String, accounts: List<AccountEntity>, onPick: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val selected = accounts.firstOrNull { it.id == selectedId }
    val filtered = remember(accounts, search) {
        accounts.filter { it.name.contains(search.trim(), true) || it.currencyCode.contains(search.trim(), true) || it.payloadJson.contains(search.trim(), true) || search.isBlank() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(Modifier.fillMaxWidth().clickable { search = ""; expanded = true }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Row(Modifier.padding(horizontal = 13.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(selected?.name ?: "انتخاب حساب", Modifier.weight(1f))
                Text("⌄", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (expanded) ModalBottomSheet(onDismissRequest = { expanded = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("انتخاب حساب", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("جستجوی حساب") }, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(filtered, key = { it.id }) { account ->
                    ListItem(
                        headlineContent = { Text(account.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(account.currencyCode, style = MaterialTheme.typography.labelSmall) },
                        trailingContent = { if (account.id == selectedId) Text("✓", color = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.fillMaxWidth().clickable { onPick(account.id); expanded = false }
                    )
                }
                if (filtered.isEmpty()) item { Text("حسابی پیدا نشد.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
