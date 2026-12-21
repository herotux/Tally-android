package app.chobkhat.ui

import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.chobkhat.core.format.formatAmount
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import java.util.Date
import org.json.JSONObject
import kotlin.math.abs

private enum class TransactionFilter(val label: String) {
    ALL("همه"), INCOME("دریافت"), EXPENSE("پرداخت"), TRANSFER("جابجایی")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val transactions by db.transactions().observeAll().collectAsState(initial = emptyList())
    val accounts by db.accounts().observeActive().collectAsState(initial = emptyList())
    val counterparties by db.counterparties().observeAll().collectAsState(initial = emptyList())
    var filter by rememberSaveable { mutableStateOf(TransactionFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedPeriod by rememberSaveable { mutableStateOf<HomePeriod?>(null) }
    var periodAnchor by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var rangeStart by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var rangeEnd by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var showPeriodDialog by rememberSaveable { mutableStateOf(false) }
    val selectedRange = selectedPeriod?.let { homeDateRange(it, periodAnchor, rangeStart, rangeEnd) }
    val accountNames = remember(accounts) { accounts.associate { it.id to it.name } }
    val counterpartyNames = remember(counterparties) { counterparties.associate { it.id to it.name } }
    val visible = remember(transactions, accountNames, counterpartyNames, filter, query, selectedRange) {
        transactions.filter { tx ->
            val matchesPeriod = selectedRange == null || (tx.occurredAtEpochMillis >= selectedRange.start && tx.occurredAtEpochMillis < selectedRange.end)
            val kind = tx.kind.lowercase()
            val matchesType = when (filter) {
                TransactionFilter.ALL -> true
                TransactionFilter.INCOME -> tx.isIncome()
                TransactionFilter.EXPENSE -> tx.isExpense()
                TransactionFilter.TRANSFER -> kind.contains("transfer") || kind.contains("جابجایی")
            }
            val metadata = runCatching { JSONObject(tx.payloadJson) }.getOrNull()
            val counterpartyName = counterpartyNames[metadata?.optString("counterpartyId").orEmpty()].orEmpty()
            val text = listOf(tx.title, tx.kind, tx.categoryLabel(), tx.amountMinor.toString(), formatAmount(tx.amountMinor), accountNames[tx.accountId].orEmpty(), counterpartyName, tx.payloadJson).joinToString(" ")
            matchesPeriod && matchesType && (query.isBlank() || text.contains(query.trim(), ignoreCase = true))
        }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text("تراکنش‌ها", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("${transactions.size} تراکنش ثبت‌شده", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("جست‌وجو در تراکنش‌ها") },
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(modifier = Modifier.weight(1f).clickable { showPeriodDialog = true }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(selectedRange?.label ?: "همه زمان‌ها  ▾", modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), style = MaterialTheme.typography.labelLarge)
            }
            if (selectedPeriod != null) TextButton(onClick = { selectedPeriod = null }) { Text("پاک کردن") }
        }
        if (showPeriodDialog) {
            HomePeriodDialog(period = selectedPeriod ?: HomePeriod.MONTH, anchor = selectedRange?.start ?: periodAnchor,
                rangeStart = if (selectedPeriod == HomePeriod.RANGE) rangeStart else periodAnchor,
                rangeEnd = if (selectedPeriod == HomePeriod.RANGE) rangeEnd else periodAnchor,
                onDismiss = { showPeriodDialog = false },
                onApply = { newPeriod, anchor, start, end -> selectedPeriod = newPeriod; periodAnchor = anchor; rangeStart = start; rangeEnd = end; showPeriodDialog = false })
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            TransactionFilter.values().forEachIndexed { index, item ->
                SegmentedButton(
                    selected = filter == item,
                    onClick = { filter = item },
                    shape = SegmentedButtonDefaults.itemShape(index, TransactionFilter.values().size)
                ) { Text(item.label, style = MaterialTheme.typography.labelSmall) }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (transactions.isEmpty()) "هنوز تراکنشی ثبت نشده است." else "تراکنشی با این مشخصات پیدا نشد.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                items(visible, key = { it.id }) { tx ->
                    val income = tx.isIncome()
                    val adjustment = tx.kind.equals("balance_adjustment", true) || tx.kind.equals("adjust", true)
                    val transfer = tx.kind.equals("transfer", true) || tx.kind.contains("جابجایی")
                    val color = when {
                        income -> MaterialTheme.colorScheme.primary
                        tx.isExpense() -> MaterialTheme.colorScheme.error
                        adjustment -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(15.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(Modifier.size(42.dp), shape = RoundedCornerShape(12.dp), color = color.copy(alpha = .12f)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(when { adjustment -> Icons.Outlined.AccountBalanceWallet; transfer -> Icons.Outlined.SwapHoriz; income -> Icons.Outlined.ArrowDownward; else -> Icons.Outlined.ArrowUpward },
                                        contentDescription = null, tint = color)
                                }
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(tx.title.ifBlank { when { adjustment -> "اصلاح موجودی"; transfer -> "جابجایی"; else -> "بدون عنوان" } }, fontWeight = FontWeight.SemiBold)
                                val metadata = remember(tx.payloadJson) { runCatching { JSONObject(tx.payloadJson) }.getOrNull() }
                                val counterpartyName = counterpartyNames[metadata?.optString("counterpartyId").orEmpty()]
                                if (!counterpartyName.isNullOrBlank()) {
                                    Text("طرف‌حساب: $counterpartyName", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                val tags = remember(tx.payloadJson) {
                                    val array = metadata?.optJSONArray("hashtags")
                                    (0 until (array?.length() ?: 0)).mapNotNull { index -> array?.optString(index)?.takeIf { it.isNotBlank() } }
                                }
                                if (tags.isNotEmpty()) {
                                    Text(tags.joinToString("  "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 2)
                                }
                                Text(
                                    "${accountNames[tx.accountId] ?: "حساب حذف‌شده"}  •  ${tx.categoryLabel()}  •  " +
                                        SimpleDateFormat("d MMMM yyyy", ULocale("fa_IR@calendar=persian")).format(Date(tx.occurredAtEpochMillis)),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text((if (income) "+ " else if (tx.isExpense()) "− " else "") + formatAmount(abs(tx.amountMinor)),
                                    color = color, fontWeight = FontWeight.Bold)
                                Text(when { income -> "دریافت"; tx.isExpense() -> "پرداخت"; adjustment -> "اصلاح موجودی"; else -> "جابجایی" },
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun TransactionEntity.isIncome(): Boolean {
    val value = kind.lowercase()
    return value == "income" || value.contains("درآمد") || value.contains("دریافت")
}
private fun TransactionEntity.isExpense(): Boolean {
    val value = kind.lowercase()
    return value == "expense" || value.contains("هزینه") || value.contains("پرداخت")
}
