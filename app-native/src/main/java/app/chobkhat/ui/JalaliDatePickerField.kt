package app.chobkhat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.chobkhat.core.date.financeDateLabel
import app.chobkhat.core.date.financeDateMillis
import app.chobkhat.core.date.financeLatinDigits
import app.chobkhat.core.date.normalizeFinanceDate
import app.chobkhat.core.date.financeTodayDate

private val jalaliMonthNames = listOf(
    "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
)

@Composable
internal fun JalaliDatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    allowEmpty: Boolean = false
) {
    var open by remember { mutableStateOf(false) }
    val current = value.financeLatinDigits().split("-")
    val fallback = financeTodayDate().split("-")
    var year by remember(value, open) { mutableStateOf(current.getOrNull(0)?.takeIf { it.isNotBlank() } ?: fallback[0]) }
    var month by remember(value, open) { mutableStateOf(current.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 12) ?: fallback[1].toInt()) }
    var day by remember(value, open) { mutableStateOf(current.getOrNull(2)?.toIntOrNull()?.coerceIn(1, 31) ?: fallback[2].toInt()) }

    OutlinedButton(onClick = { open = true }, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                if (value.isBlank()) if (allowEmpty) "بدون تاریخ" else "انتخاب تاریخ"
                else financeDateLabel(value),
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }

    if (open) {
        val normalizedYear = year.financeLatinDigits().toIntOrNull()
        val candidate = normalizedYear?.let { "%04d-%02d-%02d".format(it, month, day) }.orEmpty()
        val valid = candidate.isNotBlank() && financeDateMillis(candidate) != null
        var monthExpanded by remember { mutableStateOf(false) }
        var dayExpanded by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("انتخاب تاریخ شمسی") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = year,
                        onValueChange = { year = it.financeLatinDigits().filter(Char::isDigit).take(4) },
                        label = { Text("سال") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            OutlinedButton(onClick = { monthExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(jalaliMonthNames[month - 1])
                            }
                            DropdownMenu(expanded = monthExpanded, onDismissRequest = { monthExpanded = false }) {
                                jalaliMonthNames.forEachIndexed { index, name ->
                                    DropdownMenuItem(text = { Text(name) }, onClick = {
                                        month = index + 1
                                        day = day.coerceAtMost(if (index < 6) 31 else if (index < 11) 30 else 30)
                                        monthExpanded = false
                                    })
                                }
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            OutlinedButton(onClick = { dayExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("روز $day")
                            }
                            DropdownMenu(expanded = dayExpanded, onDismissRequest = { dayExpanded = false }) {
                                (1..31).forEach { option ->
                                    val optionDate = normalizedYear?.let { "%04d-%02d-%02d".format(it, month, option) }.orEmpty()
                                    val optionValid = optionDate.isNotBlank() && financeDateMillis(optionDate) != null
                                    DropdownMenuItem(
                                        text = { Text(option.toString()) },
                                        enabled = optionValid,
                                        onClick = { day = option; dayExpanded = false }
                                    )
                                }
                            }
                        }
                    }
                    if (!valid) Text("تاریخ انتخاب‌شده معتبر نیست.", color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    if (allowEmpty) TextButton(onClick = { onValueChange(""); open = false }) { Text("پاک‌کردن تاریخ") }
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    onValueChange(normalizeFinanceDate(candidate))
                    open = false
                }) { Text("تأیید") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("انصراف") } }
        )
    }
}
