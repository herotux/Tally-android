package app.chobkhat.goals.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import app.chobkhat.speech.TinyAsrVoiceButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.chobkhat.ui.ChobPageHeader
import app.chobkhat.goals.data.GoalRepository
import app.chobkhat.goals.data.GoalsDatabase
import app.chobkhat.goals.domain.GoalEngine
import app.chobkhat.goals.domain.GoalStatus
import app.chobkhat.goals.domain.GoalSnapshot
import app.chobkhat.goals.domain.KeyResultSnapshot
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

@Composable
fun GoalsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repository = remember(context) { GoalRepository(GoalsDatabase.get(context).goalsDao()) }
    val goalsFlow = remember(repository) { repository.observeGoals() }
    val goals by goalsFlow.collectAsState(initial = emptyList())
    val rootGoals = goals.filter { it.parentId == null }
    val activeRootGoalCount = rootGoals.count { it.status == app.chobkhat.goals.domain.GoalStatus.ACTIVE }
    val scope = rememberCoroutineScope()
    var showCreate by remember { mutableStateOf(false) }
    var mandalaMode by remember { mutableStateOf(false) }
    var selectedRootId by remember { mutableStateOf<String?>(null) }
    var activeMandalaNodeId by remember { mutableStateOf<String?>(null) }
    val selectedRoot = rootGoals.firstOrNull { it.id == selectedRootId } ?: rootGoals.firstOrNull()
    val activeMandalaNode = goals.firstOrNull { it.id == activeMandalaNodeId } ?: selectedRoot
    val selectedChildren = goals.filter { it.parentId == activeMandalaNode?.id }

    Column(modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        ChobPageHeader(
            title = "اهداف من",
            subtitle = "از خواسته تا نتیجه؛ قدم‌به‌قدم",
            actions = {
                Button(onClick = { showCreate = true }, enabled = activeRootGoalCount == 0) {
                    Text("هدف جدید")
                }
            }
        )
        if (activeRootGoalCount > 0) {
            Text("سقف نسخه رایگان: یک هدف اصلی فعال. هدف‌های قبلی و زیرهدف‌ها باقی می‌مانند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(18.dp))
        if (rootGoals.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = !mandalaMode,
                    onClick = { mandalaMode = false; activeMandalaNodeId = null },
                    label = { Text("فهرست") }
                )
                FilterChip(
                    selected = mandalaMode,
                    onClick = { mandalaMode = true; activeMandalaNodeId = selectedRoot?.id },
                    label = { Text("ماندالا") }
                )
            }
        }
        if (rootGoals.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            ) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("هنوز هدفی تعریف نکردی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("یک نتیجه مشخص انتخاب کن؛ بعد می‌توانی آن را به شاخص‌های قابل‌اندازه‌گیری و اقدام‌های کوچک‌تر تقسیم کنی.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { showCreate = true }) { Text("تعریف اولین هدف") }
                }
            }
        } else if (mandalaMode && selectedRoot != null && activeMandalaNode != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("هدف اصلی", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(rootGoals, key = { it.id }) { root ->
                        if (root.id == selectedRoot.id) Button(onClick = { selectedRootId = root.id; activeMandalaNodeId = root.id }) { Text(root.title, maxLines = 1) }
                        else OutlinedButton(onClick = { selectedRootId = root.id; activeMandalaNodeId = root.id }) { Text(root.title, maxLines = 1) }
                    }
                }
                if (activeMandalaNode.id != selectedRoot.id) {
                    OutlinedButton(onClick = { activeMandalaNodeId = activeMandalaNode.parentId }) {
                        Text("بازگشت به سطح قبل")
                    }
                }
                GoalMandala(
                    root = activeMandalaNode,
                    children = selectedChildren,
                    selectedChildId = null,
                    onChildSelected = { activeMandalaNodeId = it }
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(rootGoals, key = { it.id }) { goal ->
                    GoalCard(goal = goal, allGoals = goals, repository = repository)
                }
            }
        }
    }

    if (showCreate) {
        CreateGoalDialog(
            onDismiss = { showCreate = false },
            onCreate = { title, description, metricTitle, target ->
                scope.launch {
                    val id = repository.createGoal(title, description)
                    if (metricTitle.isNotBlank() && target > 0.0) {
                        repository.addNumericKeyResult(id, metricTitle, target)
                    }
                    showCreate = false
                }
            }
        )
    }
}

@Composable
private fun GoalCard(
    goal: GoalSnapshot,
    allGoals: List<GoalSnapshot>,
    repository: GoalRepository,
    depth: Int = 0
) {
    val children = allGoals.filter { it.parentId == goal.id }
    val scope = rememberCoroutineScope()
    val actionsFlow = remember(repository, goal.id) { repository.observeActions(goal.id) }
    val keyResultsFlow = remember(repository, goal.id) { repository.observeKeyResults(goal.id) }
    val actions by actionsFlow.collectAsState(initial = emptyList())
    val keyResults by keyResultsFlow.collectAsState(initial = emptyList())
    var showAddAction by remember { mutableStateOf(false) }
    var showAddSubgoal by remember { mutableStateOf(false) }
    var showMetricEditor by remember { mutableStateOf<KeyResultSnapshot?>(null) }

    val progress = GoalEngine.calculate(
        goal = goal,
        keyResults = keyResults,
        actions = actions,
        todayEpochDay = todayEpochDay()
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(goal.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                when (goal.status) {
                    GoalStatus.ACTIVE -> "فعال"
                    GoalStatus.PAUSED -> "متوقف"
                    GoalStatus.COMPLETED -> "تکمیل‌شده"
                    GoalStatus.ARCHIVED -> "بایگانی‌شده"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (goal.status == GoalStatus.ACTIVE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { scope.launch { repository.setGoalStatus(goal.id, GoalStatus.COMPLETED) } }) { Text("تکمیل هدف") }
                    TextButton(onClick = { scope.launch { repository.setGoalStatus(goal.id, GoalStatus.ARCHIVED) } }) { Text("بایگانی") }
                }
            } else if (goal.status == GoalStatus.COMPLETED) {
                TextButton(onClick = { scope.launch { repository.setGoalStatus(goal.id, GoalStatus.ARCHIVED) } }) { Text("انتقال به بایگانی") }
            }
            if (goal.description.isNotBlank()) {
                Text(goal.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (keyResults.isNotEmpty()) {
                keyResults.forEach { metric ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(metric.title, style = MaterialTheme.typography.bodyMedium)
                            Text("${formatGoalNumber((GoalEngine.metricProgress(metric) * 100).toInt().toDouble())}٪", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                        LinearProgressIndicator(
                            progress = GoalEngine.metricProgress(metric).toFloat(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(onClick = { showMetricEditor = metric }, modifier = Modifier.align(Alignment.End)) {
                            Text("ثبت مقدار فعلی")
                        }
                    }
                }
                Text("پیشرفت نتیجه: ${formatGoalNumber((progress.outcomePercent ?: 0).toDouble())}٪", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            } else {
                Text("برای این هدف هنوز شاخص نتیجه تعریف نشده؛ فعلاً پیشرفت اقدام‌ها جداگانه محاسبه می‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("اقدام‌ها: ${formatGoalNumber(progress.completedActions.toDouble())} از ${formatGoalNumber(progress.totalActions.toDouble())}", style = MaterialTheme.typography.labelLarge)
                Text("پیشرفت اجرایی: ${formatGoalNumber(progress.executionPercent.toDouble())}٪", style = MaterialTheme.typography.labelMedium)
            }
            LinearProgressIndicator(progress = progress.executionPercent / 100f, modifier = Modifier.fillMaxWidth())
            if (progress.isOverdue) {
                Text("این هدف از زمان‌بندی عقب افتاده است.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (actions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    actions.forEach { action ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = action.completed,
                                onCheckedChange = { checked -> scope.launch { repository.setActionCompleted(action, checked) } }
                            )
                            Text(action.title, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            OutlinedButton(onClick = { showAddAction = true }, modifier = Modifier.fillMaxWidth()) {
                Text("افزودن اقدام")
            }
            OutlinedButton(onClick = { showAddSubgoal = true }, modifier = Modifier.fillMaxWidth()) {
                Text("افزودن زیرهدف")
            }
            if (children.isNotEmpty()) {
                Text("زیرهدف‌ها", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                children.forEach { child ->
                    GoalCard(
                        goal = child,
                        allGoals = allGoals,
                        repository = repository,
                        depth = depth + 1
                    )
                }
            }
        }
    }

    if (showAddSubgoal) {
        CreateSubgoalDialog(
            onDismiss = { showAddSubgoal = false },
            onCreate = { title, description ->
                scope.launch {
                    repository.createSubgoal(goal.id, title, description)
                    showAddSubgoal = false
                }
            }
        )
    }

    if (showAddAction) {
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddAction = false },
            title = { Text("اقدام جدید") },
            text = {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("چه کاری باید انجام شود؟") }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank()) scope.launch { repository.addAction(goal.id, title); showAddAction = false }
                }) { Text("افزودن") }
            },
            dismissButton = { TextButton(onClick = { showAddAction = false }) { Text("انصراف") } }
        )
    }

    showMetricEditor?.let { metric ->
        var current by remember(metric.id) { mutableStateOf(metric.currentValue.toString()) }
        AlertDialog(
            onDismissRequest = { showMetricEditor = null },
            title = { Text("به‌روزرسانی شاخص") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(metric.title)
                    OutlinedTextField(value = current, onValueChange = { current = it }, label = { Text("مقدار فعلی") }, singleLine = true)
                    Text("مقدار هدف: ${formatGoalNumber(metric.targetValue)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    parseGoalNumber(current)?.let { value ->
                        scope.launch { repository.updateKeyResultProgress(metric, value); showMetricEditor = null }
                    }
                }) { Text("ثبت") }
            },
            dismissButton = { TextButton(onClick = { showMetricEditor = null }) { Text("انصراف") } }
        )
    }
}

@Composable
private fun CreateGoalDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String, Double) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var metricTitle by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعریف هدف") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("عنوان هدف") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("چرا این هدف مهم است؟") }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> description = if (description.isBlank()) recognized else description + " " + recognized.trim() }) }, minLines = 2)
                Text("شاخص نتیجه (اختیاری)", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(value = metricTitle, onValueChange = { metricTitle = it }, label = { Text("مثلاً مبلغ پس‌انداز") }, singleLine = true)
                OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("مقدار هدف (عدد)") }, singleLine = true)
                Text("شاخص نتیجه کمک می‌کند پیشرفت واقعی از تعداد کارهای انجام‌شده جدا بماند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onCreate(title.trim(), description.trim(), metricTitle.trim(), parseGoalNumber(target) ?: 0.0) }
            ) { Text("ساخت هدف") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}


private fun todayEpochDay(): Long {
    val local = Calendar.getInstance()
    return GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis / 86_400_000L
}

private fun parseGoalNumber(raw: String): Double? {
    val normalized = buildString {
        raw.trim().forEach { char ->
            when (char) {
                in '۰'..'۹' -> append(('0'.code + (char.code - '۰'.code)).toChar())
                in '٠'..'٩' -> append(('0'.code + (char.code - '٠'.code)).toChar())
                '٫', ',' -> append('.')
                '٬', ' ' -> Unit
                else -> append(char)
            }
        }
    }
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
}

private fun formatGoalNumber(value: Double): String =
    java.text.NumberFormat.getNumberInstance(java.util.Locale("fa", "IR")).apply {
        maximumFractionDigits = 2
    }.format(value)

@Composable
private fun CreateSubgoalDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("افزودن زیرهدف") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("عنوان زیرهدف") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("توضیحات") }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> description = if (description.isBlank()) recognized else description + " " + recognized.trim() }) }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { onCreate(title.trim(), description.trim()) }) {
                Text("افزودن")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}
