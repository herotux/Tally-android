package app.chobkhat.vehicles

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import app.chobkhat.core.format.formatAmount
import app.chobkhat.speech.TinyAsrVoiceButton
import app.chobkhat.core.date.financeDateMillis
import app.chobkhat.core.date.financeDateLabel
import app.chobkhat.core.date.financeTodayDate
import app.chobkhat.ui.JalaliDatePickerField
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Date
import java.util.UUID
import kotlin.math.abs

private enum class VehicleTab(val title: String) { SUMMARY("نمای کلی"), MONEY("هزینه و درآمد"), SERVICE("سرویس‌ها"), DOCS("مدارک") }

@Composable
fun VehicleManagerScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { VehicleDatabase.get(context) }
    val ledger = remember(context) { DatabaseProvider.get(context) }
    val vehicles by db.vehicles().observeVehicles().collectAsState(initial = emptyList())
    val accounts by ledger.accounts().observeActive().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(VehicleTab.SUMMARY) }
    var vehicleDialog by remember { mutableStateOf(false) }
    var entryDialog by remember { mutableStateOf(false) }
    var entryKind by remember { mutableStateOf("expense") }
    var serviceDialog by remember { mutableStateOf(false) }
    var docMenu by remember { mutableStateOf(false) }
    var docType by remember { mutableStateOf(VehicleCategories.documentTypes.first()) }
    var showDocDetails by rememberSaveable { mutableStateOf(false) }
    var pendingDocExpiry by rememberSaveable { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    val vehicle = vehicles.firstOrNull { it.id == selectedId }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && vehicle != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            scope.launch {
                db.vehicles().upsertDocument(VehicleDocumentEntity(
                    UUID.randomUUID().toString(), vehicle.id, docType, docType, uri.toString(),
                    System.currentTimeMillis(), pendingDocExpiry.takeIf { it.isNotBlank() }?.let(::financeDateMillis), "", System.currentTimeMillis()
                ).also { VehicleReminderScheduler.scheduleDocument(context, it, vehicle.name) })
                notice = "مدرک به پرونده اضافه شد."
            }
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        if (vehicle == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("وسایل نقلیه", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("مدیریت هزینه‌ها، سرویس‌ها و مدارک شخصی", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { vehicleDialog = true }) { Icon(Icons.Outlined.Add, contentDescription = "افزودن وسیله") }
            }
            Spacer(Modifier.height(12.dp))
            if (vehicles.isEmpty()) VehicleEmpty("هنوز وسیله‌ای ثبت نکرده‌ای", "خودرو یا موتورسیکلتت را اضافه کن تا سوابقش را یک‌جا نگه داری.", "ثبت اولین وسیله") { vehicleDialog = true }
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(vehicles, key = { it.id }) { item ->
                    Card(onClick = { selectedId = item.id; tab = VehicleTab.SUMMARY }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(listOf(item.brand, item.model, item.plate).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { item.vehicleType },
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("کارکرد: " + item.odometerKm + " کیلومتر", style = MaterialTheme.typography.labelSmall)
                            }
                            Text("‹", style = MaterialTheme.typography.headlineMedium)
                        }
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selectedId = null }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "بازگشت") }
                Column(Modifier.weight(1f)) {
                    Text(vehicle.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(listOf(vehicle.brand, vehicle.model, vehicle.plate).filter { it.isNotBlank() }.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {
                    scope.launch {
                        val dao = db.vehicles()
                        dao.getAllDocuments().filter { it.vehicleId == vehicle.id }.forEach { VehicleReminderScheduler.cancel(context, "document", it.id) }
                        dao.getAllServices().filter { it.vehicleId == vehicle.id }.forEach { VehicleReminderScheduler.cancel(context, "service", it.id) }
                        dao.archiveVehicle(vehicle.id, System.currentTimeMillis())
                        selectedId = null
                        notice = "وسیله بایگانی شد."
                    }
                }) { Icon(Icons.Outlined.Archive, "بایگانی") }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                VehicleTab.values().forEach { item -> FilterChip(selected = tab == item, onClick = { tab = item }, label = { Text(item.title) }) }
            }
            Spacer(Modifier.height(10.dp))
            when (tab) {
                VehicleTab.SUMMARY -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text("کیلومتر فعلی", color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(vehicle.odometerKm.toString() + " کیلومتر", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(vehicle.vehicleType + " • " + vehicle.modelYear, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { entryKind = "expense"; entryDialog = true }, modifier = Modifier.weight(1f)) { Icon(Icons.Outlined.Payments, null); Spacer(Modifier.width(5.dp)); Text("ثبت هزینه") }
                        Button(onClick = { entryKind = "income"; entryDialog = true }, modifier = Modifier.weight(1f)) { Icon(Icons.Outlined.Payments, null); Spacer(Modifier.width(5.dp)); Text("ثبت درآمد") }
                    }
                    OutlinedButton(onClick = { serviceDialog = true }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Build, null); Spacer(Modifier.width(6.dp)); Text("ثبت سرویس یا تعمیر") }
                    OutlinedButton(onClick = { tab = VehicleTab.DOCS }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text("مدارک و بیمه‌نامه‌ها") }
                    Text("مشخصات وسیله", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    VehicleInfo("نوع وسیله", vehicle.vehicleType)
                    VehicleInfo("برند و مدل", (vehicle.brand + " " + vehicle.model).trim().ifBlank { "ثبت نشده" })
                    VehicleInfo("سال ساخت", vehicle.modelYear.ifBlank { "ثبت نشده" })
                    VehicleInfo("پلاک", vehicle.plate.ifBlank { "ثبت نشده" })
                }
                VehicleTab.MONEY -> {
                    val entries by db.vehicles().observeEntries(vehicle.id).collectAsState(initial = emptyList())
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("سوابق مالی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { entryKind = "expense"; entryDialog = true }) { Icon(Icons.Outlined.Add, "ثبت مورد") }
                        }
                        if (entries.isEmpty()) VehicleEmpty("سابقه مالی وجود ندارد", "هزینه سوخت، تعمیرات یا درآمد را ثبت کن.", "ثبت هزینه") { entryKind = "expense"; entryDialog = true }
                        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(entries, key = { it.id }) { row ->
                                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                    Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(if (row.kind == "income") Icons.Outlined.Payments else Icons.Outlined.LocalGasStation, null,
                                            tint = if (row.kind == "income") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(row.title, fontWeight = FontWeight.SemiBold)
                                            Text(row.category + " • " + vehicleDate(row.occurredAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(formatAmount(row.amountMinor), fontWeight = FontWeight.Bold,
                                                color = if (row.kind == "income") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                                            Text(if (row.currencyCode == "IRT") "تومان" else "ریال", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                VehicleTab.SERVICE -> {
                    val services by db.vehicles().observeServices(vehicle.id).collectAsState(initial = emptyList())
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("دفترچه سرویس", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { serviceDialog = true }) { Icon(Icons.Outlined.Add, "ثبت سرویس") }
                        }
                        if (services.isEmpty()) VehicleEmpty("دفترچه سرویس خالی است", "تعویض روغن، قطعات و تعمیرات را همراه کیلومتر ثبت کن.", "ثبت سرویس") { serviceDialog = true }
                        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(services, key = { it.id }) { item ->
                                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(item.title, fontWeight = FontWeight.SemiBold)
                                        if (item.description.isNotBlank()) Text(item.description, style = MaterialTheme.typography.bodySmall)
                                        Text(listOfNotNull(item.odometerKm?.let { it.toString() + " کیلومتر" }, vehicleDate(item.performedAt),
                                            item.nextDueOdometerKm?.let { "یادآوری در " + it + " کیلومتر" }, item.nextDueAt?.let { "موعد سرویس: " + vehicleDate(it) }).joinToString(" • "),
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        item.costMinor?.let { Text("هزینه ثبت‌شده: " + formatAmount(it) + " تومان", style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }
                    }
                }
                VehicleTab.DOCS -> {
                    val documents by db.vehicles().observeDocuments(vehicle.id).collectAsState(initial = emptyList())
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("مدارک وسیله", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            Box {
                                IconButton(onClick = { docMenu = true }) { Icon(Icons.Outlined.AttachFile, "افزودن مدرک") }
                                DropdownMenu(docMenu, { docMenu = false }) {
                                    VehicleCategories.documentTypes.forEach { type ->
                                        DropdownMenuItem(text = { Text(type) }, onClick = { docType = type; docMenu = false; pendingDocExpiry = ""; showDocDetails = true })
                                    }
                                }
                            }
                        }
                        if (documents.isEmpty()) VehicleEmpty("مدرکی ثبت نشده", "تصویر یا PDF بیمه‌نامه، کارت خودرو و معاینه فنی را اضافه کن.", "افزودن مدرک") { docMenu = true }
                        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(documents, key = { it.id }) { item ->
                                Surface(Modifier.fillMaxWidth().clickable {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(Uri.parse(item.uri), context.contentResolver.getType(Uri.parse(item.uri)) ?: "application/octet-stream")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }) }.onFailure { notice = "بازکردن فایل ممکن نشد." }
                                }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(item.title, fontWeight = FontWeight.SemiBold)
                                            Text("افزوده‌شده " + vehicleDate(item.createdAt) + (item.expiryAt?.let { " • انقضا: " + vehicleDate(it) } ?: " • بدون تاریخ انقضا"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(onClick = { scope.launch { VehicleReminderScheduler.cancel(context, "document", item.id); db.vehicles().deleteDocument(item.id) } }) { Icon(Icons.Outlined.Delete, "حذف مدرک") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }


    if (showDocDetails && vehicle != null) {
        AlertDialog(
            onDismissRequest = { showDocDetails = false },
            title = { Text("مشخصات مدرک") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(docType, style = MaterialTheme.typography.titleSmall)
                    JalaliDatePickerField(
                        value = pendingDocExpiry,
                        onValueChange = { pendingDocExpiry = it },
                        label = "تاریخ انقضا (اختیاری)",
                        allowEmpty = true
                    )
                    Text("برای بیمه‌نامه و معاینه فنی، تاریخ انقضا را وارد کن تا یادآوری دریافت کنی.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(onClick = { showDocDetails = false; picker.launch(arrayOf("image/*", "application/pdf")) }) { Text("انتخاب فایل") }
            },
            dismissButton = { TextButton(onClick = { showDocDetails = false }) { Text("انصراف") } }
        )
    }

    if (vehicleDialog) VehicleCreateDialog(onDismiss = { vehicleDialog = false }) { name, type, brand, model, year, plate, km ->
        scope.launch {
            val now = System.currentTimeMillis()
            db.vehicles().upsertVehicle(VehicleEntity(UUID.randomUUID().toString(), name, type, brand, model, year, plate, "", "", null, null,
                km.toLongOrNull() ?: 0L, false, now, now))
            vehicleDialog = false
            notice = "وسیله نقلیه ثبت شد."
        }
    }

    if (entryDialog && vehicle != null) VehicleMoneyDialog(entryKind, accounts, { entryDialog = false }) { title, category, amount, accountId, km, note ->
        val account = accounts.firstOrNull { it.id == accountId }
        if (account == null) notice = "ابتدا یک حساب فعال در چوب‌خط بساز."
        else scope.launch {
            val entryId = UUID.randomUUID().toString()
            val transactionId = "vehicle-" + entryId
            val now = System.currentTimeMillis()
            val signed = if (entryKind == "expense") -abs(amount) else abs(amount)
            val payload = JSONObject().put("source", "vehicle_manager").put("vehicleId", vehicle.id)
                .put("vehicleEntryId", entryId).put("vehicleCategory", category).put("category", category).toString()
            runCatching {
                ledger.withTransaction {
                    if (ledger.transactions().get(transactionId) == null) {
                        check(ledger.accounts().get(accountId) != null) { "حساب انتخاب‌شده پیدا نشد." }
                        ledger.transactions().upsert(TransactionEntity(transactionId, accountId, title, signed, now, entryKind, payload))
                        ledger.accounts().adjustBalance(accountId, signed)
                    }
                }
                db.vehicles().upsertEntry(VehicleEntryEntity(entryId, vehicle.id, entryKind, category, title, abs(amount),
                    account.currencyCode, now, km.toLongOrNull(), accountId, transactionId, note, now))
                db.vehicles().upsertVehicle(vehicle.copy(odometerKm = maxOf(vehicle.odometerKm, km.toLongOrNull() ?: 0L), updatedAt = now))
                entryDialog = false
                notice = "ثبت شد و به تراکنش‌های چوب‌خط متصل شد."
            }.onFailure { notice = it.message ?: "ثبت اطلاعات انجام نشد." }
        }
    }

    if (serviceDialog && vehicle != null) VehicleServiceForm({ serviceDialog = false }) { title, description, km, nextKm, nextDate, cost ->
        scope.launch {
            val now = System.currentTimeMillis()
            db.vehicles().upsertService(VehicleServiceEntity(UUID.randomUUID().toString(), vehicle.id, title, description, now,
                km.toLongOrNull(), cost.toLongOrNull(), nextDate.takeIf { it.isNotBlank() }?.let(::financeDateMillis), nextKm.toLongOrNull(), now).also { VehicleReminderScheduler.scheduleService(context, it, vehicle.name) })
            db.vehicles().upsertVehicle(vehicle.copy(odometerKm = maxOf(vehicle.odometerKm, km.toLongOrNull() ?: 0L), updatedAt = now))
            serviceDialog = false
            notice = "سابقه سرویس ذخیره شد."
        }
    }

    notice?.let { message -> AlertDialog(onDismissRequest = { notice = null }, title = { Text("چوب‌خط") },
        text = { Text(message) }, confirmButton = { TextButton(onClick = { notice = null }) { Text("متوجه شدم") } }) }
}

@Composable
private fun VehicleCreateDialog(onDismiss: () -> Unit, onSave: (String, String, String, String, String, String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }; var type by rememberSaveable { mutableStateOf("خودرو") }
    var brand by rememberSaveable { mutableStateOf("") }; var model by rememberSaveable { mutableStateOf("") }
    var year by rememberSaveable { mutableStateOf("") }; var plate by rememberSaveable { mutableStateOf("") }
    var km by rememberSaveable { mutableStateOf("") }; var menu by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("وسیله نقلیه جدید") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("نام دلخواه *") }, singleLine = true)
            Box { OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) { Text(type) }
                DropdownMenu(menu, { menu = false }) { listOf("خودرو", "موتورسیکلت", "کامیون", "وانت", "سایر").forEach { DropdownMenuItem(text = { Text(it) }, onClick = { type = it; menu = false }) } } }
            OutlinedTextField(brand, { brand = it }, label = { Text("برند") }, singleLine = true)
            OutlinedTextField(model, { model = it }, label = { Text("مدل") }, singleLine = true)
            OutlinedTextField(year, { year = it }, label = { Text("سال ساخت") }, singleLine = true)
            OutlinedTextField(plate, { plate = it }, label = { Text("شماره پلاک") }, singleLine = true)
            OutlinedTextField(km, { km = it.filter(Char::isDigit) }, label = { Text("کیلومتر فعلی") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
    }, confirmButton = { Button(onClick = { if (name.isNotBlank()) onSave(name, type, brand, model, year, plate, km) }, enabled = name.isNotBlank()) { Text("ثبت") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun VehicleMoneyDialog(kind: String, accounts: List<AccountEntity>, onDismiss: () -> Unit,
    onSave: (String, String, Long, String, String, String) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }; var category by rememberSaveable { mutableStateOf(if (kind == "income") VehicleCategories.incomes.first() else VehicleCategories.expenses.first()) }
    var amount by rememberSaveable { mutableStateOf("") }; var account by rememberSaveable { mutableStateOf(accounts.firstOrNull()?.id.orEmpty()) }
    var km by rememberSaveable { mutableStateOf("") }; var note by rememberSaveable { mutableStateOf("") }
    var catMenu by remember { mutableStateOf(false) }; var accountMenu by remember { mutableStateOf(false) }
    val options = if (kind == "income") VehicleCategories.incomes else VehicleCategories.expenses
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (kind == "income") "ثبت درآمد" else "ثبت هزینه") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("عنوان") }, singleLine = true)
            Box { OutlinedButton(onClick = { catMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(category) }
                DropdownMenu(catMenu, { catMenu = false }) { options.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { category = it; catMenu = false }) } } }
            OutlinedTextField(amount, { amount = it.filter(Char::isDigit) }, label = { Text("مبلغ (" + (if (accounts.firstOrNull { it.id == account }?.currencyCode == "IRT") "تومان" else "ریال") + ")") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Box { OutlinedButton(onClick = { accountMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(accounts.firstOrNull { it.id == account }?.name ?: "انتخاب حساب") }
                DropdownMenu(accountMenu, { accountMenu = false }) { accounts.forEach { DropdownMenuItem(text = { Text(it.name) }, onClick = { account = it.id; accountMenu = false }) } } }
            OutlinedTextField(km, { km = it.filter(Char::isDigit) }, label = { Text("کیلومتر (اختیاری)") }, singleLine = true)
            OutlinedTextField(note, { note = it }, label = { Text("یادداشت") }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else note + " " + recognized.trim() }) }, minLines = 2)
        }
    }, confirmButton = { Button(onClick = { amount.toLongOrNull()?.takeIf { it > 0 }?.let { onSave(title.ifBlank { category }, category, it, account, km, note) } },
        enabled = amount.toLongOrNull()?.let { it > 0 } == true && account.isNotBlank()) { Text("ثبت و اتصال به حساب") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun VehicleServiceForm(onDismiss: () -> Unit, onSave: (String, String, String, String, String, String) -> Unit) {
    var title by rememberSaveable { mutableStateOf(VehicleCategories.serviceTypes.first()) }; var description by rememberSaveable { mutableStateOf("") }
    var km by rememberSaveable { mutableStateOf("") }; var nextKm by rememberSaveable { mutableStateOf("") }; var nextDate by rememberSaveable { mutableStateOf("") }; var cost by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("ثبت سرویس یا تعمیر") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Box { OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) { Text(title) }
                DropdownMenu(menu, { menu = false }) { VehicleCategories.serviceTypes.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { title = it; menu = false }) } } }
            OutlinedTextField(description, { description = it }, label = { Text("شرح کار") }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> description = if (description.isBlank()) recognized else description + " " + recognized.trim() }) }, minLines = 2)
            OutlinedTextField(km, { km = it.filter(Char::isDigit) }, label = { Text("کیلومتر هنگام سرویس") }, singleLine = true)
            OutlinedTextField(nextKm, { nextKm = it.filter(Char::isDigit) }, label = { Text("یادآوری در کیلومتر") }, singleLine = true)
            JalaliDatePickerField(value = nextDate, onValueChange = { nextDate = it }, label = "تاریخ سرویس بعدی (اختیاری)", allowEmpty = true)
            OutlinedTextField(cost, { cost = it.filter(Char::isDigit) }, label = { Text("هزینه (تومان، اختیاری)") }, singleLine = true)
        }
    }, confirmButton = { Button(onClick = { onSave(title, description, km, nextKm, nextDate, cost) }) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun VehicleInfo(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun VehicleEmpty(title: String, body: String, action: String, onAction: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.padding(24.dp)) {
            Icon(Icons.Outlined.DirectionsCar, null, modifier = Modifier.size(42.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onAction) { Text(action) }
        }
    }
}

private fun vehicleDate(epoch: Long): String =
    android.icu.text.SimpleDateFormat("d MMM yyyy", android.icu.util.ULocale("fa_IR@calendar=persian")).format(Date(epoch))
