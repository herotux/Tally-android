package app.chobkhat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.chobkhat.core.format.formatAmount
import app.chobkhat.core.date.financeLatinDigits
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.ChobKhatDatabase
import org.json.JSONObject

internal enum class FinancialWizardType { INSTALLMENT, CHECK, LEND, BORROW }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun FinancialRecordWizardSheet(
    type: FinancialWizardType,
    initial: app.chobkhat.data.local.FinancialCommitmentEntity? = null,
    accounts: List<AccountEntity> = emptyList(),
    database: ChobKhatDatabase? = null,
    onDismiss: () -> Unit,
    onCommitmentSave: ((String, String, String, Long, String, String, Int, String, Int, String, String, String) -> Unit)? = null,
    onLoanSave: ((String, Long, AccountEntity, String, String, String, Long, Long, String?) -> Unit)? = null
) {
    val isLoan = type == FinancialWizardType.LEND || type == FinancialWizardType.BORROW
    val kind = when (type) {
        FinancialWizardType.INSTALLMENT -> "installment"
        FinancialWizardType.CHECK -> "check"
        FinancialWizardType.LEND -> "lend"
        FinancialWizardType.BORROW -> "borrow"
    }
    val titleText = when (type) {
        FinancialWizardType.INSTALLMENT -> if (initial == null) "ساخت برنامه اقساط" else "ویرایش برنامه اقساط"
        FinancialWizardType.CHECK -> if (initial == null) "ثبت چک" else "ویرایش چک"
        FinancialWizardType.LEND -> "ثبت طلب"
        FinancialWizardType.BORROW -> "ثبت بدهی"
    }
    val stepTitles = listOf("اطلاعات پایه", "مبلغ و زمان", "بازبینی و ثبت")
    var step by remember(type, initial?.id) { mutableIntStateOf(0) }
    var direction by remember(initial?.id) { mutableStateOf(initial?.direction ?: "pay") }
    var title by remember(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var person by remember(initial?.id) { mutableStateOf(initial?.person.orEmpty()) }
    var counterpartyId by remember(initial?.id) { mutableStateOf<String?>(null) }
    var amount by remember(initial?.id) { mutableStateOf(initial?.amountMinor?.toString().orEmpty()) }
    var currency by remember(initial?.id) { mutableStateOf(initial?.currencyCode ?: accounts.firstOrNull()?.currencyCode ?: "IRR") }
    var due by remember(initial?.id, type) {
        mutableStateOf(initial?.dueDate ?: if (type == FinancialWizardType.LEND || type == FinancialWizardType.BORROW) "" else app.chobkhat.core.date.financeTodayDate())
    }
    var recordDate by remember(initial?.id) { mutableStateOf(app.chobkhat.core.date.financeTodayDate()) }
    var count by remember(initial?.id) { mutableStateOf((initial?.parts?.takeIf { it > 0 } ?: 12).toString()) }
    var amountMode by remember(initial?.id) { mutableStateOf(if (initial != null && type == FinancialWizardType.INSTALLMENT) "each" else "total") }
    var frequencyDays by remember(initial?.id) { mutableIntStateOf(runCatching { JSONObject(initial?.payloadJson ?: "{}").optInt("frequencyDays", 0) }.getOrDefault(0)) }
    var checkNo by remember(initial?.id) { mutableStateOf(initial?.checkNumber.orEmpty()) }
    var bank by remember(initial?.id) { mutableStateOf(initial?.bankName.orEmpty()) }
    var note by remember(initial?.id) { mutableStateOf(initial?.note.orEmpty()) }
    var transferFee by remember(initial?.id) { mutableStateOf("0") }
    var extraAmount by remember(initial?.id) { mutableStateOf("0") }
    var accountId by remember(type, accounts) { mutableStateOf(accounts.firstOrNull { it.currencyCode == currency }?.id ?: accounts.firstOrNull()?.id.orEmpty()) }
    var accountMenuExpanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val account = accounts.firstOrNull { it.id == accountId }
    val parsedAmount = amount.financeLatinDigits().toLongOrNull()
    val parsedCount = count.financeLatinDigits().toIntOrNull() ?: 0
    val parsedFee = transferFee.financeLatinDigits().toLongOrNull()
    val parsedExtra = extraAmount.financeLatinDigits().toLongOrNull()
    val validDate = Regex("\\d{4,}-\\d{2}-\\d{2}").matches(due.financeLatinDigits())
    val installmentTotal = when (amountMode) {
        "each" -> parsedAmount?.takeIf { parsedCount in 1..360 && it <= Long.MAX_VALUE / parsedCount }?.times(parsedCount)
        else -> parsedAmount
    }
    val baseAmount = if (amountMode == "total" && parsedCount > 0) (parsedAmount ?: 0L) / parsedCount else parsedAmount ?: 0L
    val stepCount = stepTitles.size

    fun validateCurrentStep(): Boolean {
        error = when (step) {
            0 -> when {
                isLoan && person.isBlank() -> "نام طرف حساب را وارد کن."
                !isLoan && title.isBlank() -> "عنوان را وارد کن."
                else -> ""
            }
            1 -> when {
                parsedAmount == null || parsedAmount <= 0L -> "مبلغ معتبر وارد کن."
                currency.isBlank() -> "واحد پول را مشخص کن."
                isLoan && !Regex("\\d{4,}-\\d{2}-\\d{2}").matches(recordDate.financeLatinDigits()) -> "تاریخ ثبت را به شکل سال-ماه-روز شمسی وارد کن."
                isLoan && due.isNotBlank() && !validDate -> "سررسید را به شکل سال-ماه-روز شمسی وارد کن."
                isLoan && due.isNotBlank() && due.financeLatinDigits() < recordDate.financeLatinDigits() -> "سررسید نمی‌تواند پیش از تاریخ ثبت باشد."
                isLoan && (parsedFee == null || parsedFee < 0L) -> if (type == FinancialWizardType.BORROW) "هزینه اضافه روی بدهی معتبر وارد کن." else "کارمزد انتقال معتبر وارد کن."
                type == FinancialWizardType.LEND && (parsedExtra == null || parsedExtra < 0L) -> "مبلغ اضافه معتبر وارد کن."
                !isLoan && !validDate -> "تاریخ را به شکل سال-ماه-روز شمسی وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && parsedCount !in 1..360 -> "تعداد اقساط باید بین ۱ تا ۳۶۰ باشد."
                type == FinancialWizardType.INSTALLMENT && initial == null && amountMode == "total" && parsedAmount < parsedCount.toLong() -> "مبلغ کل باید حداقل به اندازه تعداد اقساط باشد."
                type == FinancialWizardType.INSTALLMENT && initial == null && amountMode == "each" && installmentTotal == null -> "مبلغ کل برنامه بیش از حد مجاز است."
                isLoan && account == null -> "حساب را انتخاب کن."
                isLoan && account?.currencyCode != currency -> "واحد پول حساب با پرونده هماهنگ نیست."
                else -> ""
            }
            else -> ""
        }
        return error.isBlank()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.92f).imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(titleText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("مرحله ${step + 1} از $stepCount", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stepTitles[step], style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                LinearProgressIndicator(progress = (step + 1).toFloat() / stepCount, modifier = Modifier.fillMaxWidth())
            }

            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (step) {
                    0 -> {
                        if (!isLoan) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = direction == "pay", onClick = { direction = "pay" }, label = { Text("پرداختنی") })
                                FilterChip(selected = direction == "receive", onClick = { direction = "receive" }, label = { Text("دریافتنی") })
                            }
                            OutlinedTextField(title, { title = it; error = "" }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("عنوان") }, singleLine = true)
                        }
                        OutlinedTextField(person, { person = it; counterpartyId = null; error = "" }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("طرف حساب (اختیاری)".takeIf { !isLoan } ?: "طرف حساب") }, singleLine = true)
                        if (isLoan && database != null) {
                            CounterpartyPicker(
                                database = database,
                                selectedId = counterpartyId,
                                onSelected = { selected ->
                                    counterpartyId = selected?.id
                                    if (selected != null) person = selected.name
                                }
                            )
                        }
                        if (isLoan) {
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                Text(if (type == FinancialWizardType.LEND) "این پرونده برای مبلغی است که از شخص دیگری طلب دارید." else "این پرونده برای مبلغی است که به شخص دیگری بدهکار هستید.",
                                    Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    1 -> {
                        AmountField(value = amount, onValueChange = { amount = it; error = "" }, label = if (type == FinancialWizardType.INSTALLMENT && initial != null) "مبلغ هر قسط" else "مبلغ",
                            currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                        if (!isLoan) {
                            OutlinedTextField(currency, { currency = it.uppercase().take(8); error = "" },
                                modifier = Modifier.fillMaxWidth(), label = { Text("واحد پول") }, singleLine = true)
                        }
                        if (isLoan) {
                            OutlinedTextField(recordDate, { recordDate = it.take(10); error = "" }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("تاریخ ثبت (شمسی)") }, supportingText = { Text("به شکل سال-ماه-روز") }, singleLine = true)
                            OutlinedTextField(due, { due = it.take(10); error = "" }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("سررسید اختیاری (شمسی)") }, supportingText = { Text("در صورت نداشتن سررسید خالی بگذار") }, singleLine = true)
                        } else {
                            OutlinedTextField(due, { due = it.take(10); error = "" }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("تاریخ سررسید (شمسی)") },
                                supportingText = { Text("به شکل سال-ماه-روز") }, singleLine = true)
                        }
                        if (isLoan) {
                            Box {
                                OutlinedButton(onClick = { accountMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(account?.name ?: "انتخاب حساب")
                                }
                                DropdownMenu(expanded = accountMenuExpanded, onDismissRequest = { accountMenuExpanded = false }) {
                                    accounts.forEach { item ->
                                        DropdownMenuItem(text = { Text(item.name) }, onClick = {
                                            accountId = item.id
                                            currency = item.currencyCode
                                            accountMenuExpanded = false
                                        })
                                    }
                                }
                            }
                            AmountField(value = transferFee, onValueChange = { transferFee = it }, label = if (type == FinancialWizardType.BORROW) "هزینه اضافه روی بدهی" else "کارمزد انتقال", currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                            if (type == FinancialWizardType.LEND) {
                                AmountField(value = extraAmount, onValueChange = { extraAmount = it }, label = "مبلغ اضافه / توافقی", currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                            }
                        }
                        if (type == FinancialWizardType.INSTALLMENT) {
                            if (initial == null) {
                                Text("مبلغ واردشده مربوط به چیست؟", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = amountMode == "total", onClick = { amountMode = "total" }, label = { Text("کل قرارداد") })
                                    FilterChip(selected = amountMode == "each", onClick = { amountMode = "each" }, label = { Text("هر قسط") })
                                }
                                OutlinedTextField(count, { count = it.financeLatinDigits().filter(Char::isDigit).take(3); error = "" },
                                    modifier = Modifier.fillMaxWidth(), label = { Text("تعداد اقساط") }, singleLine = true)
                            } else {
                                OutlinedTextField(count, {}, modifier = Modifier.fillMaxWidth(),
                                    label = { Text("تعداد کل اقساط") }, singleLine = true, readOnly = true)
                                Text("تغییرات مبلغ و فاصله زمانی روی اقساط باز اعمال می‌شود؛ اقساط تسویه‌شده دست‌نخورده می‌مانند.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("فاصله پرداخت", style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = frequencyDays == 7, onClick = { frequencyDays = 7 }, label = { Text("هفتگی") })
                                FilterChip(selected = frequencyDays == 14, onClick = { frequencyDays = 14 }, label = { Text("دو هفته") })
                                FilterChip(selected = frequencyDays == 0, onClick = { frequencyDays = 0 }, label = { Text("ماهانه") })
                            }
                            if (parsedAmount != null && parsedAmount > 0 && parsedCount in 1..360 && installmentTotal != null) {
                                Text("مبلغ کل برنامه: ${formatAmount(installmentTotal)} · مبلغ پایه هر قسط: ${formatAmount(baseAmount)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (type == FinancialWizardType.CHECK) {
                            OutlinedTextField(checkNo, { checkNo = it }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("شماره چک") }, singleLine = true)
                            OutlinedTextField(bank, { bank = it }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("بانک") }, singleLine = true)
                        }
                    }
                    else -> {
                        OutlinedTextField(note, { note = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("توضیحات (اختیاری)") }, minLines = 3)
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("خلاصه اطلاعات", fontWeight = FontWeight.Bold)
                                if (!isLoan) WizardDetailLine("عنوان", title)
                                WizardDetailLine("نوع", when (type) {
                                    FinancialWizardType.INSTALLMENT -> if (direction == "pay") "اقساط پرداختنی" else "اقساط دریافتنی"
                                    FinancialWizardType.CHECK -> if (direction == "pay") "چک صادرشده" else "چک دریافتی"
                                    FinancialWizardType.LEND -> "طلب"
                                    FinancialWizardType.BORROW -> "بدهی"
                                })
                                WizardDetailLine("طرف حساب", person.ifBlank { "ثبت نشده" })
                                WizardDetailLine("مبلغ", "${formatAmount(parsedAmount ?: 0L)} ${if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency}")
                                if (isLoan) {
                                    WizardDetailLine("تاریخ ثبت", recordDate)
                                    WizardDetailLine("سررسید", due.ifBlank { "بدون سررسید مشخص" })
                                } else WizardDetailLine("سررسید", due)
                                if (isLoan) {
                                    WizardDetailLine("حساب", account?.name ?: "انتخاب نشده")
                                    WizardDetailLine(if (type == FinancialWizardType.BORROW) "هزینه اضافه روی بدهی" else "کارمزد انتقال", formatAmount(transferFee.financeLatinDigits().toLongOrNull() ?: 0L))
                                    if (type == FinancialWizardType.LEND) WizardDetailLine("مبلغ اضافه", formatAmount(extraAmount.financeLatinDigits().toLongOrNull() ?: 0L))
                                }
                                if (type == FinancialWizardType.INSTALLMENT && initial == null) {
                                    WizardDetailLine("تعداد اقساط", parsedCount.toString())
                                    WizardDetailLine("مبلغ کل برنامه", formatAmount(installmentTotal ?: 0L))
                                    WizardDetailLine("دوره", when (frequencyDays) { 7 -> "هفتگی"; 14 -> "هر دو هفته"; else -> "ماهانه" })
                                }
                                if (type == FinancialWizardType.CHECK) {
                                    WizardDetailLine("شماره چک", checkNo.ifBlank { "ثبت نشده" })
                                    WizardDetailLine("بانک", bank.ifBlank { "ثبت نشده" })
                                }
                                if (note.isNotBlank()) WizardDetailLine("توضیحات", note)
                            }
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }

            Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step > 0) {
                    OutlinedButton(onClick = { step--; error = "" }, modifier = Modifier.weight(1f)) { Text("مرحله قبل") }
                } else {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("انصراف") }
                }
                Button(onClick = {
                    if (!validateCurrentStep()) return@Button
                    if (step < stepCount - 1) {
                        step++
                    } else {
                        val n = parsedAmount ?: return@Button
                        if (isLoan) {
                            val selected = account ?: return@Button
                            val fee = transferFee.financeLatinDigits().toLongOrNull() ?: 0L
                            val extra = extraAmount.financeLatinDigits().toLongOrNull() ?: 0L
                            if (fee < 0L || extra < 0L) return@Button
                            onLoanSave?.invoke(person.trim(), n, selected, recordDate.financeLatinDigits(), due.financeLatinDigits(), note.trim(), fee, extra, counterpartyId)
                        } else {
                            val parts = if (type == FinancialWizardType.INSTALLMENT && initial == null) parsedCount else (initial?.parts ?: 1)
                            onCommitmentSave?.invoke(title.trim(), direction, person.trim(), n, currency, due.financeLatinDigits(),
                                if (parts == 0) 1 else parts, amountMode, frequencyDays, checkNo.trim(), bank.trim(), note.trim())
                        }
                    }
                }, modifier = Modifier.weight(1f)) {
                    Text(if (step == stepCount - 1) "تأیید و ثبت" else "ادامه")
                }
            }
        }
    }
}

@Composable
private fun WizardDetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun CommitmentWizardSheet(
    initial: app.chobkhat.data.local.FinancialCommitmentEntity?,
    kind: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Long, String, String, Int, String, Int, String, String, String) -> Unit
) {
    FinancialRecordWizardSheet(
        type = if (kind == "installment") FinancialWizardType.INSTALLMENT else FinancialWizardType.CHECK,
        initial = initial,
        onDismiss = onDismiss,
        onCommitmentSave = onSave
    )
}

@Composable
internal fun LoanWizardSheet(
    kind: String,
    accounts: List<AccountEntity>,
    database: ChobKhatDatabase,
    onDismiss: () -> Unit,
    onSave: (String, Long, AccountEntity, String, String, String, Long, Long, String?) -> Unit
) {
    FinancialRecordWizardSheet(
        type = if (kind == "lend") FinancialWizardType.LEND else FinancialWizardType.BORROW,
        accounts = accounts,
        database = database,
        onDismiss = onDismiss,
        onLoanSave = onSave
    )
}
