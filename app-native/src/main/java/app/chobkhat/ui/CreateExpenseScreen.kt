package app.chobkhat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import app.chobkhat.core.format.formatAmount
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.speech.TinyAsrVoiceButton
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun CreateExpenseScreen(
    category: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val database = remember(context) { DatabaseProvider.get(context) }
    val accounts by database.accounts().observeActive().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var amountText by remember { mutableStateOf("") }
    var selectedAccountId by remember { mutableStateOf<String?>(null) }
    var selectedCounterpartyId by remember { mutableStateOf<String?>(null) }
    var hashtagsText by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var accountMenuExpanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var receiptPaths by remember { mutableStateOf(emptyList<String>()) }

    LaunchedEffect(accounts) {
        if (selectedAccountId == null) selectedAccountId = accounts.firstOrNull()?.id
    }
    val selectedAccount = accounts.firstOrNull { it.id == selectedAccountId }
    val amount = amountText.toLatinDigits().filter(Char::isDigit).toLongOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("ثبت هزینه", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            TextButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null)
                Text("بازگشت")
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.large
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("دسته انتخاب‌شده", color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.weight(1f))
                Text(category, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("مبلغ هزینه", style = MaterialTheme.typography.titleMedium)
            AmountField(
                value = amountText,
                onValueChange = { amountText = it; errorMessage = null },
                label = "مبلغ را وارد کن",
                currency = selectedAccount?.currencyCode?.let { if (it == "IRR") "ریال" else if (it == "IRT") "تومان" else it } ?: "ریال",
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "مبلغ را به واحد پول حساب وارد کن.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("برداشت از حساب", style = MaterialTheme.typography.titleMedium)
            androidx.compose.foundation.layout.Box {
                Surface(
                    onClick = { accountMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null)
                        Text(selectedAccount?.name ?: "انتخاب حساب", modifier = Modifier.weight(1f))
                        Text(selectedAccount?.let { formatAmount(it.balanceMinor) } ?: "")
                    }
                }
                DropdownMenu(
                    expanded = accountMenuExpanded,
                    onDismissRequest = { accountMenuExpanded = false }
                ) {
                    accounts.forEach { account ->
                        DropdownMenuItem(
                            text = { Text(account.name) },
                            onClick = {
                                selectedAccountId = account.id
                                accountMenuExpanded = false
                            },
                            leadingIcon = {
                                if (account.id == selectedAccountId) Icon(Icons.Outlined.Check, contentDescription = null)
                            }
                        )
                    }
                }
            }
        }

        CounterpartyPicker(
            database = database,
            selectedId = selectedCounterpartyId,
            onSelected = { selectedCounterpartyId = it?.id },
            label = "طرف‌حساب / فروشنده (اختیاری)"
        )

        OutlinedTextField(value = description, onValueChange = { description = it }, modifier = Modifier.fillMaxWidth(), label = { Text("توضیحات") }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> description = if (description.isBlank()) recognized else description + " " + recognized.trim() }) }, minLines = 2)
        OutlinedTextField(value = hashtagsText, onValueChange = { hashtagsText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("هشتگ‌ها") }, placeholder = { Text("#خرید_خانه، #خوراک، #ضروری") }, supportingText = { Text("هشتگ‌ها را با فاصله یا ویرگول جدا کن.") }, singleLine = true)
        ReceiptAttachmentsEditor(imagePaths = receiptPaths, onChange = { receiptPaths = it })

        if (accounts.isEmpty()) {
            Text(
                "برای ثبت هزینه، ابتدا از بخش حساب‌ها یک حساب اضافه کن.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        errorMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val account = selectedAccount
                if (amount == null || amount <= 0L) {
                    errorMessage = "مبلغ معتبر وارد کن."
                } else if (account == null) {
                    errorMessage = "ابتدا یک حساب انتخاب کن."
                } else {
                    saving = true
                    errorMessage = null
                    scope.launch {
                        runCatching {
                            database.withTransaction {
                                database.transactions().upsert(
                                    TransactionEntity(
                                        id = UUID.randomUUID().toString(),
                                        accountId = account.id,
                                        title = category,
                                        amountMinor = -amount,
                                        occurredAtEpochMillis = System.currentTimeMillis(),
                                        kind = "expense",
                                        payloadJson = org.json.JSONObject().put("category", category).put("description", description.trim()).put("counterpartyId", selectedCounterpartyId.orEmpty()).put("hashtags", parseTransactionHashtags(hashtagsText)).put("receiptImagePaths", org.json.JSONArray().apply { receiptPaths.forEach(::put) }).toString()
                                    )
                                )
                                database.accounts().adjustBalance(account.id, -amount)
                            }
                        }.onSuccess {
                            onSaved()
                        }.onFailure {
                            errorMessage = "ثبت هزینه انجام نشد. دوباره تلاش کن."
                            saving = false
                        }
                    }
                }
            },
            enabled = !saving && accounts.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (saving) "در حال ثبت…" else "ثبت هزینه")
        }
    }
}

private fun String.toLatinDigits(): String = map { char ->
    when (char) {
        in '۰'..'۹' -> ('0'.code + (char.code - '۰'.code)).toChar()
        in '٠'..'٩' -> ('0'.code + (char.code - '٠'.code)).toChar()
        else -> char
    }
}.joinToString("")
