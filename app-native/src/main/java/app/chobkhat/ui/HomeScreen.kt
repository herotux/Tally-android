package app.chobkhat.ui

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar as IcuCalendar
import android.icu.util.ULocale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chobkhat.core.format.formatAmount
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import java.util.Calendar
import java.util.Date
import kotlin.math.abs
import kotlin.math.max


internal enum class HomePeriod(val label: String) { DAY("روز"), RANGE("بازه"), MONTH("ماه"), YEAR("سال") }
internal data class HomeDateRange(val start: Long, val end: Long, val label: String)

internal fun homeDateRange(period: HomePeriod, anchor: Long, rangeStart: Long, rangeEnd: Long): HomeDateRange {
    val locale = ULocale("fa_IR@calendar=persian")
    val calendar = IcuCalendar.getInstance(locale).apply { timeInMillis = anchor }
    val startCalendar = (calendar.clone() as IcuCalendar).apply {
        when (period) {
            HomePeriod.DAY -> Unit
            HomePeriod.RANGE -> timeInMillis = rangeStart
            HomePeriod.MONTH -> { set(IcuCalendar.DAY_OF_MONTH, 1) }
            HomePeriod.YEAR -> { set(IcuCalendar.DAY_OF_YEAR, 1) }
        }
        set(IcuCalendar.HOUR_OF_DAY, 0); set(IcuCalendar.MINUTE, 0); set(IcuCalendar.SECOND, 0); set(IcuCalendar.MILLISECOND, 0)
    }
    val endCalendar = (startCalendar.clone() as IcuCalendar).apply {
        when (period) {
            HomePeriod.DAY -> add(IcuCalendar.DAY_OF_MONTH, 1)
            HomePeriod.RANGE -> { timeInMillis = rangeEnd; add(IcuCalendar.DAY_OF_MONTH, 1) }
            HomePeriod.MONTH -> add(IcuCalendar.MONTH, 1)
            HomePeriod.YEAR -> add(IcuCalendar.YEAR, 1)
        }
    }
    val formatter = SimpleDateFormat("d MMMM yyyy", locale)
    val label = when (period) {
        HomePeriod.DAY -> formatter.format(Date(startCalendar.timeInMillis))
        HomePeriod.RANGE -> if (rangeStart == rangeEnd) formatter.format(Date(rangeStart)) else formatter.format(Date(rangeStart)) + " تا " + formatter.format(Date(rangeEnd))
        HomePeriod.MONTH -> SimpleDateFormat("MMMM yyyy", locale).format(Date(startCalendar.timeInMillis))
        HomePeriod.YEAR -> SimpleDateFormat("yyyy", locale).format(Date(startCalendar.timeInMillis))
    }
    return HomeDateRange(startCalendar.timeInMillis, endCalendar.timeInMillis, label)
}

internal fun jalaliMonthStartMillis(year: Int, month: Int): Long = IcuCalendar.getInstance(ULocale("fa_IR@calendar=persian")).run {
    clear(); set(IcuCalendar.YEAR, year); set(IcuCalendar.MONTH, month); set(IcuCalendar.DAY_OF_MONTH, 1);
    set(IcuCalendar.HOUR_OF_DAY, 0); set(IcuCalendar.MINUTE, 0); set(IcuCalendar.SECOND, 0); set(IcuCalendar.MILLISECOND, 0); timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomePeriodDialog(
    period: HomePeriod, anchor: Long, rangeStart: Long, rangeEnd: Long,
    onDismiss: () -> Unit, onApply: (HomePeriod, Long, Long, Long) -> Unit
) {
    val locale = ULocale("fa_IR@calendar=persian")
    val today = remember { IcuCalendar.getInstance(locale).apply { timeInMillis = System.currentTimeMillis(); set(IcuCalendar.HOUR_OF_DAY, 0); set(IcuCalendar.MINUTE, 0); set(IcuCalendar.SECOND, 0); set(IcuCalendar.MILLISECOND, 0) }.timeInMillis }
    var tab by remember { mutableStateOf(period) }
    var monthCursor by remember { mutableLongStateOf(anchor) }
    var pickedStart by remember { mutableLongStateOf(if (period == HomePeriod.RANGE) rangeStart else anchor) }
    var pickedEnd by remember { mutableLongStateOf(if (period == HomePeriod.RANGE) rangeEnd else anchor) }
    var rangeFirst by remember { mutableStateOf(period != HomePeriod.RANGE || rangeEnd >= rangeStart) }
    val monthCalendar = IcuCalendar.getInstance(locale).apply { timeInMillis = monthCursor }
    val year = monthCalendar.get(IcuCalendar.YEAR)
    val month = monthCalendar.get(IcuCalendar.MONTH)
    val monthDays = monthCalendar.getActualMaximum(IcuCalendar.DAY_OF_MONTH)
    val firstDay = (monthCalendar.clone() as IcuCalendar).apply { set(IcuCalendar.DAY_OF_MONTH, 1) }.get(IcuCalendar.DAY_OF_WEEK) % 7
    val dayCells = buildList<Long?> { repeat(firstDay) { add(null) }; for (day in 1..monthDays) { add((monthCalendar.clone() as IcuCalendar).apply { set(IcuCalendar.DAY_OF_MONTH, day); set(IcuCalendar.HOUR_OF_DAY, 0); set(IcuCalendar.MINUTE, 0); set(IcuCalendar.SECOND, 0); set(IcuCalendar.MILLISECOND, 0) }.timeInMillis) } }
    val monthNames = listOf("فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور", "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند")
    val fmt = remember { SimpleDateFormat("d MMMM yyyy", locale) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("انتخاب بازه زمانی", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    HomePeriod.values().forEachIndexed { index, item -> SegmentedButton(selected = tab == item, onClick = { tab = item }, shape = SegmentedButtonDefaults.itemShape(index, HomePeriod.values().size)) { Text(item.label) } }
                }
                when (tab) {
                    HomePeriod.DAY, HomePeriod.RANGE -> {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { monthCursor = (IcuCalendar.getInstance(locale).apply { timeInMillis = monthCursor; add(IcuCalendar.MONTH, -1) }).timeInMillis }) { Text("ماه قبل") }
                            Text(SimpleDateFormat("MMMM yyyy", locale).format(Date(monthCursor)), fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { val next = IcuCalendar.getInstance(locale).apply { timeInMillis = monthCursor; add(IcuCalendar.MONTH, 1) }.timeInMillis; if (next <= today) monthCursor = next }) { Text("ماه بعد") }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEach { Text(it, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelSmall) } }
                        dayCells.chunked(7).forEach { week -> Row(Modifier.fillMaxWidth()) { week.forEach { day ->
                            Box(Modifier.weight(1f).height(38.dp), contentAlignment = Alignment.Center) {
                                if (day == null) Spacer(Modifier.size(1.dp)) else {
                                    val selected = if (tab == HomePeriod.DAY) day == pickedStart else day == pickedStart || day == pickedEnd || (day!! > minOf(pickedStart, pickedEnd) && day < maxOf(pickedStart, pickedEnd))
                                    val disabled = day!! > today
                                    Surface(onClick = { if (!disabled) { if (tab == HomePeriod.DAY) { pickedStart = day; pickedEnd = day } else if (rangeFirst) { pickedStart = day; pickedEnd = day; rangeFirst = false } else { pickedEnd = day; rangeFirst = true; if (pickedEnd < pickedStart) { val swap = pickedStart; pickedStart = pickedEnd; pickedEnd = swap } } } }, enabled = !disabled, shape = RoundedCornerShape(10.dp), color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, modifier = Modifier.size(34.dp)) { Box(contentAlignment = Alignment.Center) { Text(IcuCalendar.getInstance(locale).apply { timeInMillis = day }.get(IcuCalendar.DAY_OF_MONTH).toString(), color = if (disabled) MaterialTheme.colorScheme.onSurface.copy(alpha = .3f) else MaterialTheme.colorScheme.onSurface) } }
                                }
                            }
                        } } }
                        if (tab == HomePeriod.RANGE) Text(if (!rangeFirst) "روز پایان را انتخاب کن" else "از ${fmt.format(Date(pickedStart))} تا ${fmt.format(Date(pickedEnd))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HomePeriod.MONTH -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { monthCursor = jalaliMonthStartMillis(year - 1, 0) }) { Text("سال قبل") }
                            Text(year.toString(), fontWeight = FontWeight.Bold)
                            TextButton(onClick = { if (year < IcuCalendar.getInstance(locale).get(IcuCalendar.YEAR)) monthCursor = jalaliMonthStartMillis(year + 1, 0) }) { Text("سال بعد") }
                        }
                        monthNames.chunked(3).forEachIndexed { rowIndex, names -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { names.forEachIndexed { col, name ->
                            val monthIndex = rowIndex * 3 + col
                            val chosen = tab == HomePeriod.MONTH && IcuCalendar.getInstance(locale).apply { timeInMillis = pickedStart }.get(IcuCalendar.YEAR) == year && IcuCalendar.getInstance(locale).apply { timeInMillis = pickedStart }.get(IcuCalendar.MONTH) == monthIndex
                            FilterChip(selected = chosen, onClick = { pickedStart = jalaliMonthStartMillis(year, monthIndex); pickedEnd = pickedStart }, label = { Text(name) }, modifier = Modifier.weight(1f))
                        } } }
                    }
                    HomePeriod.YEAR -> {
                        val currentYear = IcuCalendar.getInstance(locale).get(IcuCalendar.YEAR)
                        (0..3).forEach { row -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { (0..2).forEach { col ->
                            val y = currentYear - 11 + row * 3 + col
                            FilterChip(selected = IcuCalendar.getInstance(locale).apply { timeInMillis = pickedStart }.get(IcuCalendar.YEAR) == y, onClick = { pickedStart = jalaliMonthStartMillis(y, 0); pickedEnd = pickedStart }, label = { Text(y.toString()) }, modifier = Modifier.weight(1f))
                        } } }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = tab != HomePeriod.RANGE || rangeFirst, onClick = { val chosenPeriod = tab; val start = if (tab == HomePeriod.RANGE) minOf(pickedStart, pickedEnd) else pickedStart; val end = if (tab == HomePeriod.RANGE) maxOf(pickedStart, pickedEnd) else pickedStart; onApply(chosenPeriod, start, start, end) }) { Text("اعمال بازه") } },
        dismissButton = { Row { TextButton(onClick = { onApply(HomePeriod.DAY, today, today, today) }) { Text("امروز") }; TextButton(onClick = onDismiss) { Text("انصراف") } } }
    )
}
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    centerMode: String = "out",
    onExpenseCategorySelected: (String) -> Unit = {},
    highlightedCategory: String? = null,
    onSettingsClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onInstallmentsClick: () -> Unit = {},
    onChecksClick: () -> Unit = {},
    onDebtsReceivablesClick: () -> Unit = {}
) {
    val context = LocalContext.current
    var showSummarySheet by rememberSaveable { mutableStateOf(false) }
    val db = remember(context) { DatabaseProvider.get(context) }
    val accounts by db.accounts().observeActive().collectAsState(initial = emptyList())
    val currency = remember(accounts) {
        accounts.firstOrNull { it.currencyCode == "IRR" }?.currencyCode
            ?: accounts.firstOrNull()?.currencyCode ?: "IRR"
    }
    val now = remember { System.currentTimeMillis() }
    var selectedPeriod by rememberSaveable { mutableStateOf(HomePeriod.MONTH) }
    var periodAnchor by rememberSaveable { mutableLongStateOf(now) }
    var rangeStart by rememberSaveable { mutableLongStateOf(now) }
    var rangeEnd by rememberSaveable { mutableLongStateOf(now) }
    var showPeriodDialog by rememberSaveable { mutableStateOf(false) }
    val selectedRange = remember(selectedPeriod, periodAnchor, rangeStart, rangeEnd) {
        homeDateRange(selectedPeriod, periodAnchor, rangeStart, rangeEnd)
    }
    val monthStart = selectedRange.start
    val monthEnd = selectedRange.end
    val monthLabel = selectedRange.label
    val weekStart = remember(now) {
        Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, -6)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val monthTx by db.transactions()
        .observeBetweenForCurrency(currency, monthStart, monthEnd)
        .collectAsState(initial = emptyList())
    val weekTx by db.transactions()
        .observeBetweenForCurrency(currency, weekStart, now + 1)
        .collectAsState(initial = emptyList())
    val recent by db.transactions()
        .observeRecentForCurrency(currency, 5)
        .collectAsState(initial = emptyList())

    val currencyAccounts = accounts.filter { it.currencyCode == currency }
    val balance = currencyAccounts.sumOf { it.balanceMinor }
    val income = monthTx.filter { it.isIncome() }.sumOf { abs(it.amountMinor) }
    val expense = monthTx.filter { it.isExpense() }.sumOf { abs(it.amountMinor) }
    val weekExpense = weekTx.filter { it.isExpense() }.sumOf { abs(it.amountMinor) }
    val unit = when (currency) {
        "IRR" -> "ریال"
        "IRT" -> "تومان"
        else -> currency
    }
    var showBalance by remember { mutableStateOf(true) }
    val expenseAmounts = remember(monthTx) {
        monthTx.filter { it.isExpense() }
            .groupBy { it.categoryLabel() }
            .mapValues { (_, items) -> items.sumOf { abs(it.amountMinor) } }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        HomeHeader(onSettingsClick, onSearchClick)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = {
                val cal = IcuCalendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { timeInMillis = periodAnchor }
                when (selectedPeriod) {
                    HomePeriod.DAY -> cal.add(IcuCalendar.DAY_OF_MONTH, -1)
                    HomePeriod.RANGE -> {
                        val span = ((rangeEnd - rangeStart) / 86_400_000L + 1).toInt()
                        rangeStart = IcuCalendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { timeInMillis = rangeStart; add(IcuCalendar.DAY_OF_MONTH, -span) }.timeInMillis
                        rangeEnd = IcuCalendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { timeInMillis = rangeEnd; add(IcuCalendar.DAY_OF_MONTH, -span) }.timeInMillis
                    }
                    HomePeriod.MONTH -> cal.add(IcuCalendar.MONTH, -1)
                    HomePeriod.YEAR -> cal.add(IcuCalendar.YEAR, -1)
                }
                periodAnchor = cal.timeInMillis
            }) { Icon(Icons.Outlined.ChevronRight, contentDescription = "بازه قبلی") }
            Surface(modifier = Modifier.weight(1f).clickable { showPeriodDialog = true }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text(monthLabel, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(7.dp))
                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "انتخاب بازه زمانی", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(enabled = selectedRange.end < now, onClick = {
                val cal = IcuCalendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { timeInMillis = periodAnchor }
                when (selectedPeriod) {
                    HomePeriod.DAY -> cal.add(IcuCalendar.DAY_OF_MONTH, 1)
                    HomePeriod.RANGE -> {
                        val span = ((rangeEnd - rangeStart) / 86_400_000L + 1).toInt()
                        rangeStart = IcuCalendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { timeInMillis = rangeStart; add(IcuCalendar.DAY_OF_MONTH, span) }.timeInMillis
                        rangeEnd = IcuCalendar.getInstance(ULocale("fa_IR@calendar=persian")).apply { timeInMillis = rangeEnd; add(IcuCalendar.DAY_OF_MONTH, span) }.timeInMillis
                    }
                    HomePeriod.MONTH -> cal.add(IcuCalendar.MONTH, 1)
                    HomePeriod.YEAR -> cal.add(IcuCalendar.YEAR, 1)
                }
                periodAnchor = minOf(cal.timeInMillis, now)
            }) { Icon(Icons.Outlined.ChevronLeft, contentDescription = "بازه بعدی") }
        }
        if (showPeriodDialog) {
            HomePeriodDialog(period = selectedPeriod, anchor = periodAnchor, rangeStart = rangeStart, rangeEnd = rangeEnd,
                onDismiss = { showPeriodDialog = false },
                onApply = { newPeriod, anchor, start, end ->
                    selectedPeriod = newPeriod; periodAnchor = anchor; rangeStart = start; rangeEnd = end; showPeriodDialog = false
                })
        }

        val homeSections: Map<String, @Composable () -> Unit> = mapOf(
            "balance" to {
                    BalanceCard(
                        balance = balance,
                        unit = unit,
                        accountCount = currencyAccounts.size,
                        visible = showBalance,
                        onToggleVisibility = { showBalance = !showBalance }
                    )
            },
            "chart" to {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("هزینه‌ها بر اساس دسته", monthLabel)
                        CategoryRing(
                            expenseAmounts = expenseAmounts,
                            incomeTotal = income,
                            expenseTotal = expense,
                            currencyUnit = unit,
                            centerMode = centerMode,
                            onCenterModeChange = { showSummarySheet = true },
                            onCategorySelected = onExpenseCategorySelected,
                            selectedCategory = highlightedCategory,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
            },
            "monthly" to {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeading("خلاصه این بازه", monthLabel)
                        MonthlyFlowCard(income, expense, unit)
                    }
            },
            "weekly" to {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeading("روند هزینه‌ها", "هفت روز گذشته")
                        WeeklySpendingCard(weekTx, weekExpense, unit)
                    }
            },
            "accounts" to {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeading("حساب‌های من", "${currencyAccounts.size} حساب")
                        if (currencyAccounts.isEmpty()) {
                            EmptyPanel(
                                Icons.Outlined.AccountBalanceWallet,
                                "هنوز حسابی ثبت نشده",
                                "با افزودن حساب، موجودی آن را در این بخش می‌بینی."
                            )
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(Modifier.padding(horizontal = 16.dp)) {
                                    currencyAccounts.take(3).forEachIndexed { index, account ->
                                        AccountRow(account, unit, showBalance)
                                        if (index < minOf(currencyAccounts.size, 3) - 1) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                        }
                                    }
                                }
                            }
                        }
                    }
            },
            "recent" to {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeading("تراکنش‌های اخیر", "آخرین فعالیت‌های مالی")
                        if (recent.isEmpty()) {
                            EmptyPanel(
                                Icons.AutoMirrored.Outlined.ReceiptLong,
                                "هنوز تراکنشی ثبت نشده",
                                "پس از ثبت اولین درآمد یا هزینه، فعالیت‌ها اینجا نمایش داده می‌شوند."
                            )
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(Modifier.padding(horizontal = 16.dp)) {
                                    recent.forEachIndexed { index, tx ->
                                        TransactionRow(tx, unit)
                                        if (index < recent.lastIndex) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                        }
                                    }
                                }
                            }
                        }
                    }
            },
            "sms" to {
                    SmsInboxSection()
            },
            "commitments" to {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeading("مدیریت تعهدات مالی", "دسترسی سریع به اقساط، چک‌ها و حساب اشخاص")
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = onInstallmentsClick, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Outlined.Event, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text("اقساط")
                            }
                            FilledTonalButton(onClick = onChecksClick, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text("چک‌ها")
                            }
                            FilledTonalButton(onClick = onDebtsReceivablesClick, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Outlined.CurrencyExchange, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text("بدهی و طلب")
                            }
                        }
                    }
                }
            }
        )
        val prefs = context.getSharedPreferences("chobkhat_preferences", android.content.Context.MODE_PRIVATE)
        val savedOrder = (prefs.getString("home_section_order", null) ?: "balance,chart,monthly,weekly,accounts,recent,sms,commitments")
            .split(",").map { it.trim() }.filter { it in homeSections }.distinct()
        val sectionOrder = savedOrder + homeSections.keys.filter { it !in savedOrder }
        val visibleSections = remember(prefs) {
            val stored = prefs.getStringSet("home_visible_sections", null)
            if (!prefs.getBoolean("home_commitments_visibility_initialized", false)) {
                val migrated = (stored ?: setOf("balance", "chart", "monthly", "weekly", "accounts", "recent", "sms")) + "commitments"
                prefs.edit()
                    .putStringSet("home_visible_sections", migrated)
                    .putBoolean("home_commitments_visibility_initialized", true)
                    .apply()
                migrated
            } else {
                stored ?: setOf("balance", "chart", "monthly", "weekly", "accounts", "recent", "sms", "commitments")
            }
        }
        sectionOrder.filter { it in visibleSections }.forEach { section -> homeSections[section]?.invoke() }
        Spacer(Modifier.height(8.dp))
    }
    if (showSummarySheet) {
        CategorySummarySheet(currency = currency, unit = unit, onDismiss = { showSummarySheet = false })
    }
}

@Composable
private fun HomeHeader(onSettingsClick: () -> Unit, onSearchClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("خانه", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("نمای کلی وضعیت مالی", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onSearchClick) { Icon(Icons.Outlined.Search, contentDescription = "جست‌وجوی همه‌چیز") }
            IconButton(onClick = onSettingsClick) { Icon(Icons.Outlined.Settings, contentDescription = "تنظیمات") }
        }
    }
}

@Composable
private fun BalanceCard(
    balance: Long,
    unit: String,
    accountCount: Int,
    visible: Boolean,
    onToggleVisibility: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.AccountBalanceWallet,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "موجودی کل حساب‌ها",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onToggleVisibility, modifier = Modifier.size(44.dp)) {
                    Icon(
                        if (visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                        contentDescription = if (visible) "پنهان کردن موجودی" else "نمایش موجودی",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (visible) formatAmount(balance) else "••••••••",
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.displayMedium.copy(fontSize = 30.sp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    unit,
                    modifier = Modifier.padding(bottom = 5.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Text(
                if (accountCount == 0) "برای شروع، یک حساب اضافه کن."
                else "مجموع موجودی ${accountCount} حساب فعال",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MonthlyFlowCard(income: Long, expense: Long, unit: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlowMetric(
                title = "درآمد",
                amount = income,
                unit = unit,
                positive = true,
                modifier = Modifier.weight(1f)
            )
            Box(
                Modifier
                    .width(1.dp)
                    .height(48.dp)
                    .background(MaterialTheme.colorScheme.outline)
            )
            FlowMetric(
                title = "هزینه",
                amount = expense,
                unit = unit,
                positive = false,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun FlowMetric(
    title: String,
    amount: Long,
    unit: String,
    positive: Boolean,
    modifier: Modifier = Modifier
) {
    val semanticColor = if (positive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Column(
        modifier = modifier.padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Surface(shape = CircleShape, color = semanticColor.copy(alpha = .10f)) {
                Icon(
                    if (positive) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward,
                    contentDescription = null,
                    tint = semanticColor,
                    modifier = Modifier.padding(6.dp).size(16.dp)
                )
            }
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            formatAmount(amount),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            unit,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WeeklySpendingCard(transactions: List<TransactionEntity>, total: Long, unit: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    formatAmount(total),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    unit,
                    modifier = Modifier.padding(bottom = 3.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "جمع هزینه‌ها",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            WeeklyChart(transactions)
        }
    }
}

@Composable
private fun EmptyPanel(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AccountRow(account: AccountEntity, unit: String, visible: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.AccountBalanceWallet,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            account.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                if (visible) formatAmount(account.balanceMinor) else "••••••",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TransactionRow(tx: TransactionEntity, unit: String) {
    val income = tx.isIncome()
    val expense = tx.isExpense()
    val semanticColor = when {
        income -> MaterialTheme.colorScheme.primary
        expense -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = semanticColor.copy(alpha = .10f),
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (income) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward,
                    contentDescription = null,
                    tint = semanticColor
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                tx.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (income) "دریافت" else if (expense) "پرداخت" else "تراکنش",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                (if (income) "+ " else if (expense) "− " else "") + formatAmount(abs(tx.amountMinor)),
                color = semanticColor,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WeeklyChart(transactions: List<TransactionEntity>) {
    val dayData = (6 downTo 0).map { offset ->
        val day = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -offset)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = day.timeInMillis
        val label = when (day.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SATURDAY -> "ش"
            Calendar.SUNDAY -> "ی"
            Calendar.MONDAY -> "د"
            Calendar.TUESDAY -> "س"
            Calendar.WEDNESDAY -> "چ"
            Calendar.THURSDAY -> "پ"
            else -> "ج"
        }
        day.add(Calendar.DAY_OF_YEAR, 1)
        val amount = transactions
            .filter { it.isExpense() && it.occurredAtEpochMillis >= start && it.occurredAtEpochMillis < day.timeInMillis }
            .sumOf { abs(it.amountMinor) }
        amount to label
    }
    val values = dayData.map { it.first }
    val maxAmount = max(1L, values.maxOrNull() ?: 0L)
    val brand = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Canvas(Modifier.fillMaxWidth().height(76.dp)) {
                val gap = 9.dp.toPx()
                val barWidth = (size.width - gap * 6) / 7
                values.forEachIndexed { index, amount ->
                    val x = index * (barWidth + gap)
                    val barHeight = if (amount == 0L) 3.dp.toPx()
                    else (size.height * .92f * amount.toFloat() / maxAmount.toFloat()).coerceAtLeast(5.dp.toPx())
                    drawRoundRect(
                        color = track,
                        topLeft = Offset(x, 0f),
                        size = Size(barWidth, size.height),
                        cornerRadius = CornerRadius(5.dp.toPx())
                    )
                    drawRoundRect(
                        color = brand,
                        topLeft = Offset(x, size.height - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(5.dp.toPx())
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                dayData.forEach { (_, label) ->
                    Text(label, style = MaterialTheme.typography.labelSmall, color = muted)
                }
            }
        }
    }
}

private fun TransactionEntity.isIncome(): Boolean {
    val value = kind.lowercase()
    return value == "income" || value.contains("درآمد") || value.contains("دریافت")
}

private fun TransactionEntity.isExpense(): Boolean {
    val value = kind.lowercase()
    return value == "expense" || value.contains("هزینه") || value.contains("پرداخت")
}
