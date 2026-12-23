package app.chobkhat.ui

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.ULocale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chobkhat.core.format.formatAmount
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import kotlinx.coroutines.flow.Flow
import kotlin.math.abs

private enum class SummaryPeriod(val title: String) {
    DAY("روزانه"), WEEK("هفتگی"), MONTH("ماهانه"), YEAR("سالانه")
}

private data class SummaryRange(val start: Long, val end: Long, val label: String)

private fun summaryRange(period: SummaryPeriod, offset: Int, now: Long): SummaryRange {
    val locale = ULocale("fa_IR@calendar=persian")
    val cal = Calendar.getInstance(locale).apply {
        timeInMillis = now
        when (period) {
            SummaryPeriod.DAY -> add(Calendar.DAY_OF_MONTH, offset)
            SummaryPeriod.WEEK -> {
                val backToSaturday = get(Calendar.DAY_OF_WEEK) % 7
                add(Calendar.DAY_OF_MONTH, -backToSaturday + offset * 7)
            }
            SummaryPeriod.MONTH -> {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, offset)
            }
            SummaryPeriod.YEAR -> {
                set(Calendar.DAY_OF_YEAR, 1)
                add(Calendar.YEAR, offset)
            }
        }
        when (period) {
            SummaryPeriod.DAY -> Unit
            SummaryPeriod.WEEK -> Unit
            SummaryPeriod.MONTH -> set(Calendar.DAY_OF_MONTH, 1)
            SummaryPeriod.YEAR -> set(Calendar.DAY_OF_YEAR, 1)
        }
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val start = cal.timeInMillis
    val endCal = (cal.clone() as Calendar).apply {
        when (period) {
            SummaryPeriod.DAY -> add(Calendar.DAY_OF_MONTH, 1)
            SummaryPeriod.WEEK -> add(Calendar.DAY_OF_MONTH, 7)
            SummaryPeriod.MONTH -> add(Calendar.MONTH, 1)
            SummaryPeriod.YEAR -> add(Calendar.YEAR, 1)
        }
    }
    val pattern = when (period) {
        SummaryPeriod.DAY -> "d MMMM yyyy"
        SummaryPeriod.WEEK -> "d MMMM"
        SummaryPeriod.MONTH -> "MMMM yyyy"
        SummaryPeriod.YEAR -> "yyyy"
    }
    val formatter = SimpleDateFormat(pattern, locale)
    val label = when (period) {
        SummaryPeriod.WEEK -> "${formatter.format(java.util.Date(start))} تا ${SimpleDateFormat("d MMMM yyyy", locale).format(java.util.Date(endCal.timeInMillis - 1))}"
        else -> formatter.format(java.util.Date(start))
    }
    return SummaryRange(start, endCal.timeInMillis, label)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategorySummarySheet(
    currency: String,
    unit: String,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    var period by remember { mutableStateOf(SummaryPeriod.MONTH) }
    var offset by remember { mutableIntStateOf(0) }
    var expandedCategory by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()
    val range = remember(period, offset) { summaryRange(period, offset, now) }
    val previous = remember(period, offset) { summaryRange(period, offset - 1, now) }
    val currentTx by db.transactions().observeBetweenForCurrency(currency, range.start, range.end)
        .collectAsState(initial = emptyList())
    val previousTx by db.transactions().observeBetweenForCurrency(currency, previous.start, previous.end)
        .collectAsState(initial = emptyList())
    val expenses = remember(currentTx) { currentTx.filter { it.isExpenseReport() } }
    val income = remember(currentTx) { currentTx.asSequence().filter { it.isIncomeReport() }.sumOf { abs(it.amountMinor) } }
    val total = remember(expenses) { expenses.asSequence().sumOf { abs(it.amountMinor) } }
    val previousTotal = remember(previousTx) { previousTx.asSequence().filter { it.isExpenseReport() }.sumOf { abs(it.amountMinor) } }
    val byCategory = remember(expenses) {
        expenses.groupBy { it.categoryLabel() }
            .mapValues { (_, rows) -> rows.sumOf { abs(it.amountMinor) } }
            .toList().sortedByDescending { it.second }
    }
    val elapsedEnd = minOf(System.currentTimeMillis(), range.end)
    val elapsedDays = (((elapsedEnd - range.start).coerceAtLeast(1L)) / 86_400_000L + 1L).coerceAtLeast(1L)
    val dailyAverage = total / elapsedDays
    val comparison = when {
        previousTotal == 0L && total == 0L -> "بدون تغییر"
        previousTotal == 0L -> "در این بازه هزینه ثبت شده"
        total > previousTotal -> "${((total - previousTotal) * 100 / previousTotal).coerceAtLeast(1)}٪ بیشتر از بازه قبل"
        total < previousTotal -> "${((previousTotal - total) * 100 / previousTotal).coerceAtLeast(1)}٪ کمتر از بازه قبل"
        else -> "بدون تغییر نسبت به بازه قبل"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(.92f).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("خلاصه مالی", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("گزارش هزینه‌ها و درآمدها", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "بستن")
                }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SummaryPeriod.values().forEachIndexed { index, item ->
                    SegmentedButton(
                        selected = period == item,
                        onClick = { period = item; offset = 0; expandedCategory = null },
                        shape = SegmentedButtonDefaults.itemShape(index, SummaryPeriod.values().size)
                    ) { Text(item.title, fontSize = 11.sp) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { offset-- ; expandedCategory = null }) {
                    Icon(Icons.Outlined.ChevronRight, contentDescription = "بازه قبلی")
                }
                Text(range.label, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { if (offset < 0) offset++; expandedCategory = null }, enabled = offset < 0) {
                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "بازه بعدی")
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                item {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("مجموع هزینه‌ها", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(formatAmount(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                    Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("درآمد", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(formatAmount(income), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            HorizontalDivider()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("میانگین روزانه", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(formatAmount(dailyAverage), fontWeight = FontWeight.SemiBold)
                                }
                                Text(comparison, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item {
                    Text("هزینه‌ها بر اساس دسته", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (byCategory.isEmpty()) {
                        Text("در این بازه هزینه‌ای ثبت نشده است.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 18.dp))
                    } else if (period == SummaryPeriod.YEAR) {
                        YearlySpendingChart(expenses, range.start, Modifier.fillMaxWidth().height(190.dp))
                    } else {
                        CategoryPieChart(byCategory, Modifier.fillMaxWidth().height(190.dp))
                    }
                }
                items(byCategory, key = { it.first }) { (name, amount) ->
                    val share = if (total > 0) amount * 100 / total else 0
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable { expandedCategory = if (expandedCategory == name) null else name }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(Modifier.size(10.dp), shape = CircleShape, color = reportColor(name)) {}
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, fontWeight = FontWeight.Medium)
                                Text("${share}٪ از هزینه‌ها", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(formatAmount(amount), fontWeight = FontWeight.SemiBold)
                        }
                        LinearProgressIndicator(
                            progress = { if (total > 0) amount.toFloat() / total else 0f },
                            modifier = Modifier.fillMaxWidth().height(5.dp),
                            color = reportColor(name),
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        if (expandedCategory == name) {
                            val recentCategoryTransactions = remember(expenses, name) {
            expenses.asSequence().filter { it.categoryLabel() == name }
                .sortedByDescending { it.occurredAtEpochMillis }.take(5).toList()
        }
        recentCategoryTransactions.forEach { tx ->
                                Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(tx.title, style = MaterialTheme.typography.bodySmall)
                                        Text(SimpleDateFormat("d MMM yyyy", ULocale("fa_IR@calendar=persian")).format(java.util.Date(tx.occurredAtEpochMillis)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(formatAmount(abs(tx.amountMinor)), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryPieChart(items: List<Pair<String, Long>>, modifier: Modifier = Modifier) {
    val total = items.sumOf { it.second }.coerceAtLeast(1L)
    Canvas(modifier) {
        val stroke = 24.dp.toPx()
        val diameter = minOf(size.width, size.height) * .88f
        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
        var angle = -90f
        items.forEach { (name, amount) ->
            val sweep = amount.toFloat() / total * 360f
            drawArc(reportColor(name), angle, sweep, false, topLeft, androidx.compose.ui.geometry.Size(diameter, diameter), style = Stroke(stroke, cap = StrokeCap.Butt))
            angle += sweep
        }
    }
}

private fun reportColor(name: String): Color {
    val known = mapOf(
        "مواد غذایی" to Color(0xFFE6A23C),
        "غذا و رستوران" to Color(0xFFE87955),
        "خوراک" to Color(0xFFE87955),
        "حمل‌ونقل" to Color(0xFF5799D5),
        "اجاره و خانه" to Color(0xFF8A83CE),
        "خانه" to Color(0xFF8A83CE),
        "قبوض" to Color(0xFF43A99B),
        "خرید" to Color(0xFFCF78A5),
        "آموزش" to Color(0xFF7197C9),
        "سلامت" to Color(0xFFD66C72),
        "تفریح" to Color(0xFFB18ACD),
        "خانواده" to Color(0xFF78A77B),
        "سایر" to Color(0xFF89939C)
    )
    return known[name] ?: Color(0xFF89939C)
}

private fun TransactionEntity.isIncomeReport(): Boolean {
    val value = kind.lowercase()
    return value == "income" || value.contains("درآمد") || value.contains("دریافت")
}

private fun TransactionEntity.isExpenseReport(): Boolean {
    val value = kind.lowercase()
    return value == "expense" || value.contains("هزینه") || value.contains("پرداخت")
}


@Composable
private fun YearlySpendingChart(
    transactions: List<TransactionEntity>,
    yearStart: Long,
    modifier: Modifier = Modifier
) {
    val locale = ULocale("fa_IR@calendar=persian")
    val months = remember(transactions, yearStart) {
        val calendar = Calendar.getInstance(locale).apply { timeInMillis = yearStart }
        (0 until 12).map {
            val start = calendar.timeInMillis
            val label = SimpleDateFormat("LLL", locale).format(java.util.Date(start))
            calendar.add(Calendar.MONTH, 1)
            val end = calendar.timeInMillis
            val amount = transactions.filter { tx ->
                tx.occurredAtEpochMillis >= start && tx.occurredAtEpochMillis < end
            }.sumOf { abs(it.amountMinor) }
            Triple(label, amount, start)
        }
    }
    val maxAmount = (months.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val gap = 5.dp.toPx()
            val barWidth = (size.width - gap * 11) / 12
            months.forEachIndexed { index, month ->
                val x = index * (barWidth + gap)
                val height = if (month.second == 0L) 3.dp.toPx()
                else (size.height * month.second.toFloat() / maxAmount.toFloat()).coerceAtLeast(4.dp.toPx())
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = androidx.compose.ui.geometry.Size(barWidth, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
                )
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, size.height - height),
                    size = androidx.compose.ui.geometry.Size(barWidth, height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            months.forEach { month ->
                Text(month.first, style = MaterialTheme.typography.labelSmall, color = labelColor, maxLines = 1, fontSize = 9.sp)
            }
        }
    }
}
