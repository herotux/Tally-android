package app.chobkhat.goals.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import app.chobkhat.goals.data.*
import app.chobkhat.ui.JalaliDatePickerField
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import androidx.room.withTransaction
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToLong
import app.chobkhat.goals.domain.GoalSnapshot
import app.chobkhat.goals.domain.GoalEngine
import app.chobkhat.goals.domain.GoalEntitlements
import app.chobkhat.goals.domain.GoalAnalytics
import app.chobkhat.goals.domain.GoalProgressHistoryPoint
import app.chobkhat.goals.domain.GoalCapability
import java.util.GregorianCalendar
import java.util.TimeZone
import app.chobkhat.core.date.financeDateMillis
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

private enum class PlannerSection(val label: String) {
    GOALS("اهداف"), TASKS("کارها و یادداشت‌ها"), SHOPPING("فهرست خرید"), REPORTS("گزارش‌ها")
}

@Composable
fun PlannerScreen(modifier: Modifier = Modifier) {
    var section by remember { mutableStateOf(PlannerSection.GOALS) }
    Column(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("برنامه‌ریزی", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("هدف‌ها، کارهای روزمره و خریدها در یک جا", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                items(PlannerSection.values().toList(), key = { it.name }) { item ->
                    FilterChip(selected = section == item, onClick = { section = item }, label = { Text(item.label) })
                }
            }
        }
        when (section) {
            PlannerSection.GOALS -> GoalsScreen(Modifier.fillMaxSize())
            PlannerSection.TASKS -> TasksNotesScreen(Modifier.fillMaxSize())
            PlannerSection.SHOPPING -> ShoppingScreen(Modifier.fillMaxSize())
            PlannerSection.REPORTS -> GoalsReportScreen(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun TasksNotesScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dao = remember(context) { GoalsDatabase.get(context).goalsDao() }
    val repo = remember(context) { PlannerRepository(dao) }
    val goalRepo = remember(context) { GoalRepository(dao) }
    val goals by remember(goalRepo) { goalRepo.observeGoals() }.collectAsState(initial = emptyList())
    val tasks by remember(repo) { repo.observeTasks() }.collectAsState(initial = emptyList())
    val notes by remember(repo) { repo.observeNotes() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var notesMode by remember { mutableStateOf(false) }
    var taskDialog by remember { mutableStateOf(false) }
    var noteDialog by remember { mutableStateOf(false) }
    var editNote by remember { mutableStateOf<PlannerNoteEntity?>(null) }
    var editTask by remember { mutableStateOf<PlannerTaskEntity?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilterChip(selected = !notesMode, onClick = { notesMode = false }, label = { Text("کارها") })
            FilterChip(selected = notesMode, onClick = { notesMode = true }, label = { Text("یادداشت‌ها") })
            Spacer(Modifier.weight(1f))
            Button(onClick = { if (notesMode) { editNote = null; noteDialog = true } else taskDialog = true }) {
                Text(if (notesMode) "یادداشت جدید" else "کار جدید")
            }
        }
        Spacer(Modifier.height(10.dp))
        if (!notesMode) {
            Text("کارهای من", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (tasks.isEmpty()) EmptyPlanner("هنوز کاری ثبت نکردی", "کارهای کوچک را اینجا ثبت کن و بعد از انجام علامت بزن.")
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tasks, key = { it.id }) { task ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Checkbox(task.completed, { checked ->
                                scope.launch {
                                    repo.setTaskCompleted(task, checked)
                                    if (checked) TaskReminderScheduler.cancel(context, task.id)
                                    else TaskReminderScheduler.schedule(context, task.copy(completed = false))
                                }
                            })
                            Column(Modifier.weight(1f)) {
                                Text(task.title, fontWeight = FontWeight.Medium)
                                if (task.description.isNotBlank()) Text(task.description, style = MaterialTheme.typography.bodySmall)
                                val details = buildList {
                                    task.dueAtEpochDay?.let { add("موعد: " + taskDateLabel(it)) }
                                    add("اولویت: " + priorityLabel(task.priority))
                                    if (task.reminderEnabled) add("یادآور روشن")
                                }
                                Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column {
                                TextButton(onClick = { editTask = task }) { Text("ویرایش") }
                                TextButton(onClick = {
                                    scope.launch { repo.deleteTask(task.id); TaskReminderScheduler.cancel(context, task.id) }
                                }) { Text("حذف") }
                            }
                        }
                    }
                }
            }
        } else {
            Text("یادداشت‌ها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (notes.isEmpty()) EmptyPlanner("هنوز یادداشتی نداری", "ایده‌ها و اطلاعاتی را که باید یادت بماند اینجا نگه دار.")
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(notes, key = { it.id }) { note ->
                    Card(onClick = { editNote = note; noteDialog = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(note.title.ifBlank { "یادداشت بدون عنوان" }, fontWeight = FontWeight.SemiBold)
                                Text(note.body, maxLines = 3, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { scope.launch { repo.deleteNote(note.id) } }) { Text("حذف") }
                        }
                    }
                }
            }
        }
    }
    if (taskDialog) TaskDialog(null, goals, { taskDialog = false }) { _, title, description, goalId, dueAt, priority, reminder ->
        if (reminder && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        scope.launch {
            val saved = repo.addTask(title, description, goalId, dueAt, priority, reminder)
            TaskReminderScheduler.schedule(context, saved)
            taskDialog = false
        }
    }
    editTask?.let { task ->
        TaskDialog(task, goals, { editTask = null }) { original, title, description, goalId, dueAt, priority, reminder ->
            if (reminder && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            scope.launch {
                val updated = task.copy(title = title, description = description, goalId = goalId, dueAtEpochDay = dueAt,
                    priority = priority, reminderEnabled = reminder, updatedAt = System.currentTimeMillis())
                repo.updateTask(task, title, description, goalId, dueAt, priority, reminder)
                TaskReminderScheduler.cancel(context, task.id)
                TaskReminderScheduler.schedule(context, updated)
                editTask = null
            }
        }
    }
    if (noteDialog) NoteDialog(editNote, goals, { noteDialog = false }) { title, body, goalId ->
        scope.launch { repo.saveNote(editNote?.id, title, body, goalId); noteDialog = false }
    }
}

@Composable
private fun ShoppingScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dao = remember(context) { GoalsDatabase.get(context).goalsDao() }
    val repo = remember(context) { PlannerRepository(dao) }
    val financialDb = remember(context) { DatabaseProvider.get(context) }
    val accounts by financialDb.accounts().observeActive().collectAsState(initial = emptyList())
    val purchaseAccounts = accounts.filter { it.currencyCode == "IRR" || it.currencyCode == "IRT" }
    val goalRepo = remember(context) { GoalRepository(dao) }
    val goals by remember(goalRepo) { goalRepo.observeGoals() }.collectAsState(initial = emptyList())
    val lists by remember(repo) { repo.observeShoppingLists() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var selectedId by remember { mutableStateOf<String?>(null) }
    var newList by remember { mutableStateOf(false) }
    var newItem by remember { mutableStateOf(false) }
    var editActualPrice by remember { mutableStateOf<ShoppingItemEntity?>(null) }
    var confirmPurchase by remember { mutableStateOf<ShoppingItemEntity?>(null) }
    var purchaseError by remember { mutableStateOf<String?>(null) }
    val selected = lists.firstOrNull { it.id == selectedId }
    val itemsFlow = remember(repo, selectedId) { selectedId?.let { repo.observeShoppingItems(it) } }
    val entries = itemsFlow?.collectAsState(initial = emptyList())?.value.orEmpty()

    Column(modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(if (selected == null) "فهرست‌های خرید" else selected.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (selected != null) TextButton(onClick = { selectedId = null }) { Text("بازگشت") }
            Button(onClick = { if (selected == null) newList = true else newItem = true }) { Text(if (selected == null) "فهرست جدید" else "افزودن کالا") }
        }
        Spacer(Modifier.height(10.dp))
        if (selected == null) {
            if (lists.isEmpty()) EmptyPlanner("فهرست خریدی نداری", "برای خانه، سفر یا هر برنامه‌ای یک فهرست جدا بساز.")
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lists, key = { it.id }) { list ->
                    val flow = remember(repo, list.id) { repo.observeShoppingItems(list.id) }
                    val listItems by flow.collectAsState(initial = emptyList())
                    Card(onClick = { selectedId = list.id }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(list.title, fontWeight = FontWeight.SemiBold)
                                Text(listItems.count { it.checked }.toString() + " از " + listItems.size + " قلم تهیه شده", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { scope.launch { repo.deleteShoppingList(list.id); if (selectedId == list.id) selectedId = null } }) { Text("حذف") }
                        }
                    }
                }
            }
        } else {
            if (entries.isEmpty()) EmptyPlanner("این فهرست خالی است", "کالاها را اضافه کن و هنگام تهیه تیک بزن.")
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(entries, key = { it.id }) { item ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) {
                            Checkbox(item.checked, { checked -> scope.launch { repo.setShoppingItemChecked(item, checked) } }, enabled = !item.purchased)
                            Column(Modifier.weight(1f)) {
                                Text(item.title, fontWeight = FontWeight.Medium)
                                Text(item.quantity.toString() + " " + item.unit, style = MaterialTheme.typography.bodySmall)
                                item.estimatedUnitPrice?.let { Text("تخمینی: " + money(it) + " تومان", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                item.actualUnitPrice?.let { Text("واقعی: " + money(it) + " تومان", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                                if (item.purchased) Text("خرید ثبت شد", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            Column {
                                if (!item.purchased) {
                                    TextButton(onClick = { editActualPrice = item }) { Text(if (item.actualUnitPrice == null) "قیمت واقعی" else "ویرایش قیمت") }
                                    if (item.actualUnitPrice != null) TextButton(onClick = { purchaseError = null; confirmPurchase = item }) { Text("ثبت خرید") }
                                }
                                TextButton(onClick = { scope.launch { repo.deleteShoppingItem(item.id) } }, enabled = !item.purchased) { Text("حذف") }
                            }
                        }
                    }
                }
            }
            val estimatedTotal = entries.sumOf { ((it.estimatedUnitPrice ?: 0L).toDouble() * it.quantity).roundToLong() }
            val actualTotal = entries.sumOf { ((it.actualUnitPrice ?: 0L).toDouble() * it.quantity).roundToLong() }
            if (entries.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("برآورد هزینه: " + money(estimatedTotal) + " تومان", fontWeight = FontWeight.SemiBold)
                Text("جمع قیمت‌های واقعی واردشده: " + money(actualTotal) + " تومان", fontWeight = FontWeight.SemiBold)
                if (entries.any { it.actualUnitPrice != null }) Text("اختلاف واقعی با برآورد: " + money(actualTotal - estimatedTotal) + " تومان", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("برای ثبت در حساب، قیمت واقعی را وارد کن و «ثبت خرید» را بزن.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (newList) ShoppingListDialog(goals, { newList = false }) { title, goalId ->
        scope.launch { selectedId = repo.createShoppingList(title, goalId); newList = false }
    }
    if (newItem && selectedId != null) ShoppingItemDialog({ newItem = false }) { title, qty, unit, price ->
        scope.launch { repo.addShoppingItem(selectedId!!, title, qty, unit, price); newItem = false }
    }
    editActualPrice?.let { item ->
        ActualPriceDialog(item, onDismiss = { editActualPrice = null }) { price ->
            scope.launch { repo.setActualPrice(item.id, price); editActualPrice = null }
        }
    }
    confirmPurchase?.let { item ->
        PurchaseConfirmDialog(item, purchaseAccounts, onDismiss = { confirmPurchase = null }) { accountId ->
            scope.launch {
                runCatching {
                    val currentItem = dao.getShoppingItem(item.id) ?: error("کالا پیدا نشد")
                    if (currentItem.purchaseTransactionId.isNotBlank()) {
                        dao.markShoppingItemPurchased(currentItem.id, currentItem.purchaseTransactionId)
                    } else {
                        val account = financialDb.accounts().get(accountId) ?: error("حساب انتخاب‌شده پیدا نشد")
                        val priceToman = currentItem.actualUnitPrice ?: error("قیمت واقعی وارد نشده")
                        val totalToman = (priceToman.toDouble() * currentItem.quantity).roundToLong()
                        require(totalToman > 0L) { "مبلغ خرید باید بیشتر از صفر باشد." }
                        val amountMinor = if (account.currencyCode == "IRR") Math.multiplyExact(totalToman, 10L) else totalToman
                        val transactionId = UUID.randomUUID().toString()
                        val payload = JSONObject()
                            .put("category", "خرید")
                            .put("description", "ثبت از فهرست خرید «" + (selected?.title.orEmpty()) + "»")
                            .put("shoppingItemId", currentItem.id)
                            .put("shoppingListId", currentItem.listId)
                            .put("quantity", currentItem.quantity)
                            .put("unit", currentItem.unit)
                            .put("actualUnitPriceToman", priceToman)
                            .put("source", "chobkhat_shopping_list")
                            .toString()
                        var savedTransactionId = transactionId
                        financialDb.withTransaction {
                            val existing = financialDb.transactions().findShoppingPurchase(currentItem.id)
                            if (existing != null) {
                                savedTransactionId = existing.id
                            } else {
                                financialDb.transactions().upsert(TransactionEntity(
                                    id = transactionId, accountId = account.id, title = currentItem.title,
                                    amountMinor = -amountMinor, occurredAtEpochMillis = System.currentTimeMillis(),
                                    kind = "expense", payloadJson = payload
                                ))
                                financialDb.accounts().adjustBalance(account.id, -amountMinor)
                            }
                        }
                        check(dao.markShoppingItemPurchased(currentItem.id, savedTransactionId) == 1) { "خرید قبلاً ثبت شده یا وضعیت کالا تغییر کرده است." }
                    }
                }.onSuccess { confirmPurchase = null }
                 .onFailure { purchaseError = it.message ?: "ثبت خرید انجام نشد." }
            }
        }
    }
    purchaseError?.let { message ->
        AlertDialog(onDismissRequest = { purchaseError = null }, title = { Text("ثبت خرید انجام نشد") },
            text = { Text(message) }, confirmButton = { TextButton(onClick = { purchaseError = null }) { Text("باشه") } })
    }
}

@Composable
private fun ActualPriceDialog(item: ShoppingItemEntity, onDismiss: () -> Unit, onSave: (Long?) -> Unit) {
    var price by remember(item.id) { mutableStateOf(item.actualUnitPrice?.toString().orEmpty()) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("قیمت واقعی کالا") },
        text = { OutlinedTextField(price, { price = it }, label = { Text("قیمت هر واحد به تومان") }, singleLine = true) },
        confirmButton = { TextButton(enabled = number(price)?.let { it >= 0.0 } == true, onClick = { onSave(number(price)?.toLong()) }) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun PurchaseConfirmDialog(
    item: ShoppingItemEntity,
    accounts: List<app.chobkhat.data.local.AccountEntity>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var selectedId by remember(item.id) { mutableStateOf(accounts.firstOrNull()?.id) }
    var expanded by remember { mutableStateOf(false) }
    val account = accounts.firstOrNull { it.id == selectedId }
    val total = ((item.actualUnitPrice ?: 0L).toDouble() * item.quantity).roundToLong()
    AlertDialog(onDismissRequest = onDismiss, title = { Text("تأیید خرید") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(item.title + " · " + money(total) + " تومان")
            Text("این عملیات یک تراکنش هزینه در حساب انتخاب‌شده ثبت می‌کند و موجودی حساب را کاهش می‌دهد.", style = MaterialTheme.typography.bodySmall)
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth(), enabled = accounts.isNotEmpty()) {
                    Text(account?.name ?: "حسابی برای ثبت وجود ندارد")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    accounts.forEach { option -> DropdownMenuItem(text = { Text(option.name) }, onClick = { selectedId = option.id; expanded = false }) }
                }
            }
        } },
        confirmButton = { TextButton(enabled = account != null && total > 0L, onClick = { account?.id?.let(onConfirm) }) { Text("تأیید و ثبت تراکنش") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun GoalsReportScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dao = remember(context) { GoalsDatabase.get(context).goalsDao() }
    val repository = remember(context) { GoalRepository(dao) }
    val goals by remember(repository) { repository.observeGoals() }.collectAsState(initial = emptyList())
    val activeCount = goals.count { it.status == app.chobkhat.goals.domain.GoalStatus.ACTIVE && it.parentId == null }
    val completedCount = goals.count { it.status == app.chobkhat.goals.domain.GoalStatus.COMPLETED && it.parentId == null }
    LaunchedEffect(goals) {
        goals.filter { it.parentId == null }.forEach { repository.recordProgressSnapshot(it.id) }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("گزارش اهداف", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("روند نتیجه را از میزان انجام کارها جدا ببین.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ReportMetricCard("اهداف فعال", formatGoalNumber(activeCount.toDouble()), Modifier.weight(1f))
            ReportMetricCard("تکمیل‌شده", formatGoalNumber(completedCount.toDouble()), Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        if (goals.isEmpty()) EmptyPlanner("هنوز هدفی برای گزارش وجود ندارد", "بعد از تعریف هدف، روند و پیش‌بینی آن را اینجا می‌بینی.")
        else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(goals.filter { it.parentId == null }, key = { it.id }) { goal -> GoalReportCard(goal, repository) }
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("تحلیل پیشرفته", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("اشتراکی", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                        Text("مقایسه چندهدفه، تشخیص الگوهای تکرارشونده، پیشنهاد بازتنظیم برنامه و گزارش‌های دوره‌ای در این لایه قرار می‌گیرند.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("نمودار تاریخی و برآورد سرعت فعلی در دسترس است؛ قابلیت‌های تحلیلی پیشرفته پس از اتصال سیستم اشتراک فعال می‌شوند.",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalReportCard(goal: app.chobkhat.goals.domain.GoalSnapshot, repository: GoalRepository) {
    val actions by remember(repository, goal.id) { repository.observeActions(goal.id) }.collectAsState(initial = emptyList())
    val metrics by remember(repository, goal.id) { repository.observeKeyResults(goal.id) }.collectAsState(initial = emptyList())
    val historyRows by remember(repository, goal.id) { repository.observeProgressHistory(goal.id) }.collectAsState(initial = emptyList())
    val history = historyRows.map { GoalProgressHistoryPoint(it.recordedAtEpochDay, it.outcomePercent, it.executionPercent) }
    val today = plannerTodayEpochDay()
    val progress = GoalEngine.calculate(goal, metrics, actions, today)
    val forecast = GoalAnalytics.forecast(history, today)
    val insight = GoalAnalytics.insight(progress.outcomePercent, progress.executionPercent, goal.dueAtEpochDay, forecast, today)
    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(goal.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ReportValue("نتیجه", progress.outcomePercent?.let { "$it٪" } ?: "بدون شاخص", Modifier.weight(1f))
                ReportValue("اقدام‌ها", "${progress.executionPercent}٪", Modifier.weight(1f))
            }
            if (progress.outcomePercent != null) LinearProgressIndicator(progress.outcomePercent / 100f, modifier = Modifier.fillMaxWidth())
            Text("روند تاریخی", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (history.count { it.outcomePercent != null } >= 2) {
                GoalHistoryChart(history)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("● نتیجه", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                    Text("● اجرای اقدام‌ها", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelSmall)
                }
            } else {
                Text("برای رسم نمودار، پیشرفت را در دست‌کم دو روز متفاوت ثبت کن. ثبت‌های روزانه خودکار نگهداری می‌شوند.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            Text("پیش‌بینی تحقق", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (forecast.projectedFinishDay != null) {
                Text("با سرعت فعلی: حدود ${taskDateLabel(forecast.projectedFinishDay)}", style = MaterialTheme.typography.bodyMedium)
                Text("رشد برآوردی هفتگی: ${String.format(java.util.Locale.US, "%.1f", forecast.weeklyOutcomeChange ?: 0.0)} واحد درصد · ${forecast.confidenceLabel}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (goal.dueAtEpochDay != null) {
                    Text(if (forecast.projectedFinishDay <= goal.dueAtEpochDay) "برآورد فعلی: در مسیر موعد هدف" else "برآورد فعلی: دیرتر از موعد هدف",
                        color = if (forecast.projectedFinishDay <= goal.dueAtEpochDay) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium)
                }
            } else {
                Text(forecast.confidenceLabel + "؛ برای پیش‌بینی به حداقل سه ثبت در روزهای متفاوت و روند مثبت نیاز است.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("برداشت از روند", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Text(insight, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (progress.isOverdue) Text("از زمان‌بندی عقب افتاده", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ReportValue(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun GoalHistoryChart(points: List<GoalProgressHistoryPoint>) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val samples = points.sortedBy { it.day }.takeLast(30)
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        val left = 8.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 8.dp.toPx()
        val width = right - left
        val height = bottom - top
        for (i in 0..4) {
            val y = top + height * i / 4f
            drawLine(grid, Offset(left, y), Offset(right, y), strokeWidth = 1.dp.toPx())
        }
        fun drawSeries(values: List<Pair<Long, Int>>, color: androidx.compose.ui.graphics.Color) {
            if (values.size < 2) return
            val minDay = samples.first().day.toFloat()
            val maxDay = samples.last().day.toFloat().coerceAtLeast(minDay + 1f)
            val path = Path()
            values.forEachIndexed { index, point ->
                val x = left + ((point.first.toFloat() - minDay) / (maxDay - minDay)) * width
                val y = bottom - (point.second.coerceIn(0, 100) / 100f) * height
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            values.forEach { point ->
                val x = left + ((point.first.toFloat() - minDay) / (maxDay - minDay)) * width
                val y = bottom - (point.second.coerceIn(0, 100) / 100f) * height
                drawCircle(color, radius = 3.dp.toPx(), center = Offset(x, y))
            }
        }
        drawSeries(samples.mapNotNull { p -> p.outcomePercent?.let { p.day to it } }, primary)
        drawSeries(samples.map { it.day to it.executionPercent }, secondary)
    }
}

private fun plannerTodayEpochDay(): Long = System.currentTimeMillis() / 86_400_000L

@Composable
private fun ReportMetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}

private fun plannerTodayEpochDay(): Long {
    val local = Calendar.getInstance()
    return GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
    }.timeInMillis / 86_400_000L
}

@Composable
private fun GoalReportCard(goal: app.chobkhat.goals.domain.GoalSnapshot, repository: GoalRepository) {
    val actions by remember(repository, goal.id) { repository.observeActions(goal.id) }.collectAsState(initial = emptyList())
    val metrics by remember(repository, goal.id) { repository.observeKeyResults(goal.id) }.collectAsState(initial = emptyList())
    val progress = GoalEngine.calculate(goal, metrics, actions, plannerTodayEpochDay())
    Card(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(goal.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("پیشرفت نتیجه: " + (progress.outcomePercent?.let { "$it٪" } ?: "شاخصی ثبت نشده"),
                style = MaterialTheme.typography.bodyMedium)
            if (progress.outcomePercent != null) LinearProgressIndicator(progress.outcomePercent / 100f, modifier = Modifier.fillMaxWidth())
            Text("پیشرفت اجرایی: ${progress.executionPercent}٪ · ${progress.completedActions} از ${progress.totalActions} اقدام",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearProgressIndicator(progress.executionPercent / 100f, modifier = Modifier.fillMaxWidth())
            if (progress.isOverdue) Text("از زمان‌بندی عقب افتاده", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun EmptyPlanner(title: String, description: String) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun BasicPlannerDialog(title: String, label: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(value, { value = it }, label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton(enabled = value.isNotBlank(), onClick = { onSave(value.trim()) }) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun NoteDialog(note: PlannerNoteEntity?, goals: List<GoalSnapshot>, onDismiss: () -> Unit, onSave: (String, String, String?) -> Unit) {
    var title by remember(note?.id) { mutableStateOf(note?.title.orEmpty()) }
    var body by remember(note?.id) { mutableStateOf(note?.body.orEmpty()) }
    var goalId by remember(note?.id) { mutableStateOf(note?.goalId) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (note == null) "یادداشت جدید" else "ویرایش یادداشت") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("عنوان") }, singleLine = true)
            OutlinedTextField(body, { body = it }, label = { Text("متن یادداشت") }, minLines = 4)
            GoalLinkPicker(goals, goalId, { goalId = it })
        } },
        confirmButton = { TextButton(enabled = title.isNotBlank() || body.isNotBlank(), onClick = { onSave(title, body, goalId) }) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}


@Composable
private fun TaskDialog(
    task: PlannerTaskEntity?,
    goals: List<GoalSnapshot>,
    onDismiss: () -> Unit,
    onSave: (PlannerTaskEntity?, String, String, String?, Long?, Int, Boolean) -> Unit
) {
    var title by remember(task?.id) { mutableStateOf(task?.title.orEmpty()) }
    var description by remember(task?.id) { mutableStateOf(task?.description.orEmpty()) }
    var goalId by remember(task?.id) { mutableStateOf(task?.goalId) }
    var dueDate by remember(task?.id) { mutableStateOf(task?.dueAtEpochDay?.let(::taskDateInput).orEmpty()) }
    var priority by remember(task?.id) { mutableIntStateOf(task?.priority ?: 1) }
    var reminder by remember(task?.id) { mutableStateOf(task?.reminderEnabled ?: false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (task == null) "کار جدید" else "ویرایش کار") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("عنوان کار") }, singleLine = true)
            OutlinedTextField(description, { description = it }, label = { Text("توضیحات (اختیاری)") }, minLines = 2)
            JalaliDatePickerField(dueDate, { dueDate = it }, "تاریخ انجام", allowEmpty = true)
            Text("اولویت", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(0 to "کم", 1 to "معمولی", 2 to "زیاد").forEach { (value, label) ->
                    FilterChip(selected = priority == value, onClick = { priority = value }, label = { Text(label) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("یادآوری در روز سررسید")
                    Text("ساعت ۹ صبح", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = reminder, onCheckedChange = { reminder = it })
            }
            GoalLinkPicker(goals, goalId, { goalId = it })
        } },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && (!reminder || dueDate.isNotBlank()), onClick = {
                val dueAt = dueDate.takeIf(String::isNotBlank)?.let(::taskEpochDay)
                onSave(task, title.trim(), description.trim(), goalId, dueAt, priority, reminder)
            }) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

private fun taskEpochDay(jalaliDate: String): Long? {
    val millis = financeDateMillis(jalaliDate) ?: return null
    val local = Calendar.getInstance().apply { timeInMillis = millis }
    return GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
    }.timeInMillis / 86_400_000L
}

private fun taskDateInput(epochDay: Long): String {
    val utc = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { timeInMillis = epochDay * 86_400_000L }
    val local = Calendar.getInstance().apply {
        clear()
        set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH), 12, 0, 0)
    }
    return SimpleDateFormat("yyyy-MM-dd", ULocale("fa_IR@calendar=persian;numbers=latn")).format(local.time)
}

private fun taskDateLabel(epochDay: Long): String {
    val utc = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { timeInMillis = epochDay * 86_400_000L }
    val local = Calendar.getInstance().apply {
        clear()
        set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH), 12, 0, 0)
    }
    return SimpleDateFormat("d MMMM yyyy", ULocale("fa_IR@calendar=persian")).format(local.time)
}

private fun priorityLabel(priority: Int): String = when (priority) {
    2 -> "زیاد"
    0 -> "کم"
    else -> "معمولی"
}

@Composable
private fun ShoppingListDialog(goals: List<GoalSnapshot>, onDismiss: () -> Unit, onSave: (String, String?) -> Unit) {
    var title by remember { mutableStateOf("") }
    var goalId by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("فهرست خرید جدید") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("نام فهرست") }, singleLine = true)
            GoalLinkPicker(goals, goalId, { goalId = it })
        } },
        confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = { onSave(title.trim(), goalId) }) { Text("ساخت فهرست") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun GoalLinkPicker(goals: List<GoalSnapshot>, selectedId: String?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTitle = goals.firstOrNull { it.id == selectedId }?.title ?: "بدون اتصال به هدف"
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("هدف مرتبط: " + selectedTitle, maxLines = 1)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("بدون اتصال به هدف") }, onClick = { onSelect(null); expanded = false })
            goals.forEach { goal ->
                DropdownMenuItem(text = { Text(goal.title, maxLines = 1) }, onClick = { onSelect(goal.id); expanded = false })
            }
        }
    }
}

@Composable
private fun ShoppingItemDialog(onDismiss: () -> Unit, onSave: (String, Double, String, Long?) -> Unit) {
    var title by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("۱") }
    var unit by remember { mutableStateOf("عدد") }
    var price by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("افزودن کالا") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("نام کالا") }, singleLine = true)
            OutlinedTextField(quantity, { quantity = it }, label = { Text("تعداد / مقدار") }, singleLine = true)
            OutlinedTextField(unit, { unit = it }, label = { Text("واحد (عدد، کیلو، بسته)") }, singleLine = true)
            OutlinedTextField(price, { price = it }, label = { Text("قیمت تخمینی هر واحد (تومان)") }, singleLine = true)
        } },
        confirmButton = { TextButton(enabled = title.isNotBlank() && number(quantity)?.let { it > 0 } == true, onClick = {
            onSave(title.trim(), number(quantity) ?: 1.0, unit.ifBlank { "عدد" }, number(price)?.toLong())
        }) { Text("افزودن") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

private fun number(raw: String): Double? {
    val normalized = buildString {
        raw.trim().forEach { c ->
            when (c) {
                in '۰'..'۹' -> append(('0'.code + c.code - '۰'.code).toChar())
                in '٠'..'٩' -> append(('0'.code + c.code - '٠'.code).toChar())
                '٫', ',' -> append('.')
                '٬', ' ' -> Unit
                else -> append(c)
            }
        }
    }
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

private fun money(value: Long): String = NumberFormat.getNumberInstance(Locale("fa", "IR")).format(value.coerceAtLeast(0))
