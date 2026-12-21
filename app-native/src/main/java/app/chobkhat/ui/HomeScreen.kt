package app.chobkhat.ui

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar as IcuCalendar
import android.icu.util.ULocale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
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


private enum class HomePeriod(val label: String) {
    DAY("روز"), WEEK("هفته"), MONTH("ماه"), YEAR("سال")
}

private data class HomeDateRange(val start: Long, val end: Long, val label: String)

private fun homeDateRange(period: HomePeriod, offset: Int, now: Long): HomeDateRange {
    val locale = ULocale("fa_IR@calendar=persian")
    val calendar = IcuCalendar.getInstance(locale).apply {
        timeInMillis = now
        when (period) {
            HomePeriod.DAY -> add(IcuCalendar.DAY_OF_MONTH, offset)
            HomePeriod.WEEK -> {
                val backToSaturday = get(IcuCalendar.DAY_OF_WEEK) % 7
                add(IcuCalendar.DAY_OF_MONTH, -backToSaturday + offset * 7)
            }
            HomePeriod.MONTH -> { set(IcuCalendar.DAY_OF_MONTH, 1); add(IcuCalendar.MONTH, offset) }
            HomePeriod.YEAR -> { set(IcuCalendar.DAY_OF_YEAR, 1); add(IcuCalendar.YEAR, offset) }
        }
        set(IcuCalendar.HOUR_OF_DAY, 0)
        set(IcuCalendar.MINUTE, 0)
        set(IcuCalendar.SECOND, 0)
        set(IcuCalendar.MILLISECOND, 0)
    }
    val start = calendar.timeInMillis
    val endCalendar = (calendar.clone() as IcuCalendar).apply {
        when (period) {
            HomePeriod.DAY -> add(IcuCalendar.DAY_OF_MONTH, 1)
            HomePeriod.WEEK -> add(IcuCalendar.DAY_OF_MONTH, 7)
            HomePeriod.MONTH -> add(IcuCalendar.MONTH, 1)
            HomePeriod.YEAR -> add(IcuCalendar.YEAR, 1)
        }
    }
    val pattern = when (period) {
        HomePeriod.DAY -> "d MMMM yyyy"
        HomePeriod.WEEK -> "d MMMM"
        HomePeriod.MONTH -> "MMMM yyyy"
        HomePeriod.YEAR -> "yyyy"
    }
    val formatter = SimpleDateFormat(pattern, locale)
    val label = if (period == HomePeriod.WEEK) {
        formatter.format(Date(start)) + " تا " +
            SimpleDateFormat("d MMMM yyyy", locale).format(Date(endCalendar.timeInMillis - 1))
    } else formatter.format(Date(start))
    return HomeDateRange(start, endCalendar.timeInMillis, label)
}

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    centerMode: String = "out",
    onExpenseCategorySelected: (String) -> Unit = {},
    highlightedCategory: String? = null,
    onSettingsClick: () -> Unit = {},
    onSearchClick: () -> Unit = {}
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
    var periodOffset by rememberSaveable { mutableIntStateOf(0) }
    val selectedRange = remember(selectedPeriod, periodOffset, now) {
        homeDateRange(selectedPeriod, periodOffset, now)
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
        HomeHeader(monthLabel, onSettingsClick, onSearchClick)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                HomePeriod.values().forEachIndexed { index, period ->
                    SegmentedButton(
                        selected = selectedPeriod == period,
                        onClick = { selectedPeriod = period; periodOffset = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index, HomePeriod.values().size)
                    ) { Text(period.label, fontSize = 11.sp) }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { periodOffset-- }) {
                    Icon(Icons.Outlined.ChevronRight, contentDescription = "بازه قبلی")
                }
                Text(monthLabel, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { if (periodOffset < 0) periodOffset++ }, enabled = periodOffset < 0) {
                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "بازه بعدی")
                }
            }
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
            }
        )
        val prefs = context.getSharedPreferences("chobkhat_preferences", android.content.Context.MODE_PRIVATE)
        val savedOrder = (prefs.getString("home_section_order", null) ?: "balance,chart,monthly,weekly,accounts,recent,sms")
            .split(",").map { it.trim() }.filter { it in homeSections }.distinct()
        val sectionOrder = savedOrder + homeSections.keys.filter { it !in savedOrder }
        val visibleSections = prefs.getStringSet("home_visible_sections", setOf("balance", "chart", "monthly", "weekly", "accounts", "recent", "sms")) ?: emptySet()
        sectionOrder.filter { it in visibleSections }.forEach { section -> homeSections[section]?.invoke() }
        Spacer(Modifier.height(8.dp))
    }
    if (showSummarySheet) {
        CategorySummarySheet(currency = currency, unit = unit, onDismiss = { showSummarySheet = false })
    }
}

@Composable
private fun HomeHeader(monthLabel: String, onSettingsClick: () -> Unit, onSearchClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "خانه",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                "نمای کلی وضعیت مالی",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Text(monthLabel, modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            IconButton(onClick = onSearchClick) {
                Icon(Icons.Outlined.Search, contentDescription = "جست‌وجوی همه‌چیز")
            }
            IconButton(onClick = onSettingsClick) {
                Icon(Icons.Outlined.Settings, contentDescription = "تنظیمات برنامه")
            }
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
