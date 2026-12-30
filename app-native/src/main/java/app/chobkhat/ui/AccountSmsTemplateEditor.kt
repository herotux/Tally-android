package app.chobkhat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.sms.AccountSmsTemplateParser
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSmsTemplateEditor(
    account: AccountEntity,
    onDismiss: () -> Unit,
    onSave: (AccountEntity) -> Unit
) {
    val original = remember(account.id) { runCatching { JSONObject(account.payloadJson) }.getOrDefault(JSONObject()) }
    var incomeTemplate by remember(account.id) { mutableStateOf(original.optString("smsIncomeTemplate")) }
    var expenseTemplate by remember(account.id) { mutableStateOf(original.optString("smsExpenseTemplate")) }
    var unit by remember(account.id) { mutableStateOf(original.optString("smsTemplateUnit", "IRR").ifBlank { "IRR" }) }
    var sample by remember(account.id) { mutableStateOf("") }
    var tested by remember(account.id) { mutableStateOf(false) }

    val preview = remember(sample, incomeTemplate, expenseTemplate, unit) {
        val income = AccountSmsTemplateParser.match(incomeTemplate, "income", unit, sample)
        income ?: AccountSmsTemplateParser.match(expenseTemplate, "expense", unit, sample)
    }
    val invalidIncome = incomeTemplate.isNotBlank() &&
        Regex("\\{amount\\}").findAll(incomeTemplate).count() != 1
    val invalidExpense = expenseTemplate.isNotBlank() &&
        Regex("\\{amount\\}").findAll(expenseTemplate).count() != 1
    val canSave = !invalidIncome && !invalidExpense

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("قالب پیامک اختصاصی", style = MaterialTheme.typography.titleLarge)
            Text("برای حساب «${account.name}» قالب واریز و برداشت را جدا تعریف کن. متن‌های ثابت باید با پیامک بانک مطابقت داشته باشند.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("راهنمای متغیرها", style = MaterialTheme.typography.titleSmall)
                    Text("{amount} مبلغ تراکنش · {balance} مانده حساب · {account} شماره حساب",
                        style = MaterialTheme.typography.bodySmall)
                    Text("مثال: واریز {amount} ریال؛ مانده {balance}",
                        style = MaterialTheme.typography.bodySmall)
                    Text("فقط {amount} اجباری است. لازم نیست عبارت‌های متغیر را با عدد جایگزین کنی.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("واحد مبلغ داخل پیامک", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = unit == "IRR", onClick = { unit = "IRR"; tested = false }, label = { Text("ریال") })
                FilterChip(selected = unit == "IRT", onClick = { unit = "IRT"; tested = false }, label = { Text("تومان") })
            }
            OutlinedTextField(
                value = incomeTemplate, onValueChange = { incomeTemplate = it; tested = false },
                modifier = Modifier.fillMaxWidth(), label = { Text("قالب پیامک واریز") },
                placeholder = { Text("واریز {amount} ریال به حساب ...") }, minLines = 2
            )
            if (invalidIncome) Text("قالب واریز باید دقیقاً یک {amount} داشته باشد.", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = expenseTemplate, onValueChange = { expenseTemplate = it; tested = false },
                modifier = Modifier.fillMaxWidth(), label = { Text("قالب پیامک برداشت") },
                placeholder = { Text("برداشت {amount} ریال از حساب ...") }, minLines = 2
            )
            if (invalidExpense) Text("قالب برداشت باید دقیقاً یک {amount} داشته باشد.", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
            Text("آزمایش با پیامک واقعی", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = sample, onValueChange = { sample = it; tested = false },
                modifier = Modifier.fillMaxWidth(), label = { Text("متن کامل پیامک نمونه") },
                placeholder = { Text("متن پیامک بانک را اینجا جای‌گذاری کن") }, minLines = 3
            )
            Button(onClick = { tested = true }, enabled = sample.isNotBlank() && canSave && (incomeTemplate.isNotBlank() || expenseTemplate.isNotBlank()),
                modifier = Modifier.fillMaxWidth()) { Text("آزمایش قالب") }
            if (tested) {
                if (preview == null) {
                    Text("این پیامک با هیچ‌کدام از قالب‌ها تطبیق نداشت. متن ثابت قالب و جای متغیرها را بررسی کن.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(if (preview.kind == "income") "نتیجه: واریز" else "نتیجه: برداشت",
                                style = MaterialTheme.typography.titleSmall)
                            Text("مبلغ استخراج‌شده: ${preview.amountMinor} ریال")
                            preview.balanceAfterMinor?.let { Text("مانده: $it ریال") }
                            preview.accountNumber?.let { Text("شماره حساب: •••• ${it.takeLast(4)}") }
                            Text("قالب با موفقیت روی پیامک نمونه تطبیق پیدا کرد.")
                        }
                    }
                }
            }
            Text("قالب اختصاصی این حساب در اولویت تشخیص پیامک‌های همین حساب قرار می‌گیرد؛ قالب سایر حساب‌ها تغییر نمی‌کند.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("انصراف") }
                Button(
                    onClick = {
                        val updated = JSONObject(account.payloadJson)
                            .put("smsIncomeTemplate", incomeTemplate.trim())
                            .put("smsExpenseTemplate", expenseTemplate.trim())
                            .put("smsTemplateUnit", unit)
                        onSave(account.copy(payloadJson = updated.toString()))
                    },
                    enabled = canSave && (incomeTemplate.isBlank() || Regex("\\{amount\\}").findAll(incomeTemplate).count() == 1) &&
                        (expenseTemplate.isBlank() || Regex("\\{amount\\}").findAll(expenseTemplate).count() == 1),
                    modifier = Modifier.weight(1f)
                ) { Text("ذخیره قالب‌ها") }
            }
        }
    }
}
