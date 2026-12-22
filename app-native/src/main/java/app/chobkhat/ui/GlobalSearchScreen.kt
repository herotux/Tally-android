package app.chobkhat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.TransactionEntity
import app.chobkhat.data.local.SmsInboxEntity
import app.chobkhat.data.local.TallyOperationalRecordEntity
import app.chobkhat.data.local.TallyBackupRecordEntity
import kotlinx.coroutines.flow.flowOf
import app.chobkhat.core.format.formatAmount

private data class SearchHit(val title: String, val detail: String, val section: String, val haystack: String)

@Composable
fun GlobalSearchScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    var query by rememberSaveable { mutableStateOf("") }
    val searchActive = query.isNotBlank()
    val accountsFlow = remember(db, searchActive) { if (searchActive) db.accounts().observeAll() else flowOf(emptyList<AccountEntity>()) }
    val transactionsFlow = remember(db, searchActive) { if (searchActive) db.transactions().observeAll() else flowOf(emptyList<TransactionEntity>()) }
    val messagesFlow = remember(db, searchActive) { if (searchActive) db.smsInbox().observeAll() else flowOf(emptyList<SmsInboxEntity>()) }
    val operationalFlow = remember(db, searchActive) { if (searchActive) db.tallyBackup().observeAllOperationalRecords() else flowOf(emptyList<TallyOperationalRecordEntity>()) }
    val archivedFlow = remember(db, searchActive) { if (searchActive) db.tallyBackup().observeAllBackupRecords() else flowOf(emptyList<TallyBackupRecordEntity>()) }
    val accounts by accountsFlow.collectAsState(initial = emptyList())
    val transactions by transactionsFlow.collectAsState(initial = emptyList())
    val messages by messagesFlow.collectAsState(initial = emptyList())
    val operational by operationalFlow.collectAsState(initial = emptyList())
    val archived by archivedFlow.collectAsState(initial = emptyList())

    val searchIndex = remember(accounts, transactions, messages, operational, archived, query.isNotBlank()) {
        if (query.isBlank()) emptyList() else buildList {
            accounts.forEach { add(SearchHit(it.name, "حساب • ${it.currencyCode}", "حساب‌ها", "${it.name} ${it.currencyCode} ${it.balanceMinor} ${formatAmount(it.balanceMinor)} ${it.payloadJson}")) }
            transactions.forEach { add(SearchHit(it.title.ifBlank { "تراکنش" }, "تراکنش • ${it.kind}", "تراکنش‌ها", "${it.title} ${it.kind} ${it.amountMinor} ${formatAmount(it.amountMinor)} ${it.categoryLabel()} ${it.occurredAtEpochMillis} ${it.payloadJson}")) }
            messages.forEach { add(SearchHit(it.sender, it.body.take(110), "پیامک‌ها", "${it.sender} ${it.body}")) }
            operational.forEach {
                add(SearchHit(it.title.ifBlank { it.recordId }, "${it.collectionName} • ${it.status} • ${it.dateValue}", "اطلاعات پشتیبان", "${it.title} ${it.kind} ${it.status} ${it.person} ${it.groupId} ${it.accountId} ${it.currency} ${it.dateValue} ${it.amount ?: ""} ${it.payloadJson}"))
            }
            archived.forEach {
                add(SearchHit(it.recordId, it.collectionName, "اطلاعات بایگانی‌شده", "${it.collectionName} ${it.recordId} ${it.payloadJson}"))
            }
        }.map { it.copy(haystack = normalizeSearchText(it.haystack)) }
            .distinctBy { "${it.section}:${it.title}:${it.detail}" }
    }
    val normalizedQuery = remember(query) { normalizeSearchText(query.trim()) }
    val hits = remember(searchIndex, normalizedQuery) {
        if (normalizedQuery.isBlank()) emptyList()
        else searchIndex.asSequence().filter { it.haystack.contains(normalizedQuery) }.take(150).toList()
    }

    Column(modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "بازگشت") }
            Column(Modifier.weight(1f)) {
                Text("جست‌وجوی همه‌چیز", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("حساب‌ها، تراکنش‌ها، پیامک‌ها و اطلاعات پشتیبان", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text("نام، مبلغ، توضیح، دسته، شماره یا هر عبارت…") },
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(10.dp))
        if (query.isBlank()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("عبارت موردنظرت را جست‌وجو کن.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (hits.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("نتیجه‌ای پیدا نشد.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Text("${hits.size} نتیجه", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
                items(hits) { hit ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(hit.title, fontWeight = FontWeight.SemiBold)
                            Text(hit.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(hit.section, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

private fun normalizeSearchText(value: String): String = value.lowercase().map { char ->
    when (char) {
        in '۰'..'۹' -> ('0'.code + char.code - '۰'.code).toChar()
        in '٠'..'٩' -> ('0'.code + char.code - '٠'.code).toChar()
        'ي' -> 'ی'
        'ك' -> 'ک'
        else -> char
    }
}.joinToString("")
