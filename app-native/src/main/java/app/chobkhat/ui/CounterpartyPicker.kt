package app.chobkhat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.chobkhat.data.local.ChobKhatDatabase
import app.chobkhat.data.local.CounterpartyEntity
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun CounterpartyPicker(
    database: ChobKhatDatabase,
    selectedId: String?,
    onSelected: (CounterpartyEntity?) -> Unit,
    label: String = "طرف‌حساب"
) {
    val people by database.counterparties().observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var pickerOpen by remember { mutableStateOf(false) }
    var addOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    val selected = people.firstOrNull { it.id == selectedId }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(
            modifier = Modifier.fillMaxWidth().clickable { query = ""; pickerOpen = true },
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 15.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(selected?.name ?: "انتخاب طرف‌حساب", modifier = Modifier.weight(1f))
                Text(if (selected == null) "انتخاب" else "تغییر", color = MaterialTheme.colorScheme.primary)
            }
        }
        if (selected != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onSelected(null) }) { Text("حذف انتخاب") }
            }
        }
    }

    if (pickerOpen) {
        AlertDialog(
            onDismissRequest = { pickerOpen = false },
            title = { Text("انتخاب طرف‌حساب") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("جست‌وجوی نام یا شماره تماس") }
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(people.filter {
                            query.isBlank() || it.name.contains(query, true) || it.phone.contains(query, true)
                        }, key = { it.id }) { person ->
                            Surface(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    onSelected(person); pickerOpen = false
                                },
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(person.name, fontWeight = FontWeight.SemiBold)
                                    if (person.phone.isNotBlank()) Text(person.phone, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if (people.isEmpty() || people.none { query.isBlank() || it.name.contains(query, true) || it.phone.contains(query, true) }) {
                        Text("موردی پیدا نشد.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { name = query.trim(); phone = ""; pickerOpen = false; addOpen = true }) {
                    Text("+ افزودن طرف‌حساب جدید")
                }
            },
            dismissButton = { TextButton(onClick = { pickerOpen = false }) { Text("بستن") } }
        )
    }

    if (addOpen) {
        AlertDialog(
            onDismissRequest = { addOpen = false },
            title = { Text("افزودن طرف‌حساب") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text("نام طرف‌حساب") })
                    OutlinedTextField(phone, { phone = it }, modifier = Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text("شماره تماس (اختیاری)") })
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    val person = CounterpartyEntity(UUID.randomUUID().toString(), name.trim(), phone.trim())
                    scope.launch {
                        database.counterparties().upsert(person)
                        onSelected(person)
                        addOpen = false
                    }
                }) { Text("ذخیره و انتخاب") }
            },
            dismissButton = { TextButton(onClick = { addOpen = false }) { Text("انصراف") } }
        )
    }
}
