package app.chobkhat.ui

import androidx.compose.foundation.Canvas
import android.icu.util.Calendar as IcuCalendar
import android.icu.util.ULocale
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
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chobkhat.core.format.formatAmount
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TransactionEntity
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max

@Composable
fun HomeScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val accounts by db.accounts().observeActive().collectAsState(initial = emptyList())
    val currency = remember(accounts) {
        accounts.firstOrNull { it.currencyCode == "IRR" }?.currencyCode ?: accounts.firstOrNull()?.currencyCode ?: "IRR"
    }
    val now = remember { System.currentTimeMillis() }
    val monthStart = remember(now) { IcuCalendar.getInstance(ULocale("fa_IR@calendar=persian")).apply {
        timeInMillis = now
        set(IcuCalendar.DAY_OF_MONTH, 1)
        set(IcuCalendar.HOUR_OF_DAY, 0)
        set(IcuCalendar.MINUTE, 0)
        set(IcuCalendar.SECOND, 0)
        set(IcuCalendar.MILLISECOND, 0)
    }.timeInMillis }
    val monthEnd = remember(monthStart) { IcuCalendar.getInstance(ULocale("fa_IR@calendar=persian")).apply {
        timeInMillis = monthStart
        add(IcuCalendar.MONTH, 1)
    }.timeInMillis }
    val weekStart = remember(now) { Calendar.getInstance().apply {
        timeInMillis = now; add(Calendar.DAY_OF_YEAR, -6); set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis }
    val monthTx by db.transactions().observeBetweenForCurrency(currency, monthStart, monthEnd).collectAsState(initial = emptyList())
    val weekTx by db.transactions().observeBetweenForCurrency(currency, weekStart, now + 1).collectAsState(initial = emptyList())
    val recent by db.transactions().observeRecentForCurrency(currency, 6).collectAsState(initial = emptyList())
    val currencyAccounts = accounts.filter { it.currencyCode == currency }
    val balance = currencyAccounts.sumOf { it.balanceMinor }
    val income = monthTx.filter { it.isIncome() }.sumOf { abs(it.amountMinor) }
    val expense = monthTx.filter { it.isExpense() }.sumOf { abs(it.amountMinor) }
    val unit = when (currency) { "IRR" -> "ریال"; "IRT" -> "تومان"; else -> currency }
    var showBalance by remember { mutableStateOf(true) }
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("چوب‌خط", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("نمای کلی وضعیت مالی", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, border = CardDefaults.outlinedCardBorder()) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = "حساب‌ها", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Card(
            Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = CardDefaults.outlinedCardBorder(), elevation = CardDefaults.cardElevation(0.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("موجودی حساب‌ها", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showBalance = !showBalance }, modifier = Modifier.size(32.dp)) {
                        Icon(if (showBalance) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            contentDescription = if (showBalance) "پنهان کردن موجودی" else "نمایش موجودی")
                    }
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (showBalance) formatAmount(balance) else "••••••••",
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 31.sp), fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(unit, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 5.dp))
                }
                Text(
                    if (currencyAccounts.isEmpty()) "برای شروع، یک حساب اضافه کن."
                    else "بر پایهٔ ${currencyAccounts.size} حساب",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard("درآمد این ماه", income, unit, true, Modifier.weight(1f))
            MetricCard("هزینه این ماه", expense, unit, false, Modifier.weight(1f))
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("روند هفتگی", "هزینه‌های ۷ روز اخیر")
            Card(
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder(), elevation = CardDefaults.cardElevation(0.dp)
            ) {
                WeeklyChart(weekTx, Modifier.padding(14.dp))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle("حساب‌های من", "${currencyAccounts.size} حساب")
            if (currencyAccounts.isEmpty()) {
                EmptyPanel(Icons.Outlined.AccountBalanceWallet, "هنوز حسابی ثبت نشده", "بعد از افزودن حساب، موجودی آن را اینجا می‌بینی.")
            } else {
                Card(
                    Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder(), elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Column(Modifier.padding(horizontal = 14.dp)) {
                        currencyAccounts.take(4).forEachIndexed { index, account ->
                            AccountRow(account, unit, showBalance)
                            if (index < minOf(currencyAccounts.size, 4) - 1) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .55f))
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle("تراکنش‌های اخیر", if (recent.isEmpty()) "هنوز تراکنشی ثبت نشده" else "آخرین فعالیت‌ها")
            if (recent.isEmpty()) {
                EmptyPanel(Icons.Outlined.ReceiptLong, "هنوز چیزی ثبت نکرده‌ای", "با ثبت اولین درآمد یا هزینه، این بخش به‌روز می‌شود.")
            } else {
                Card(
                    Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder(), elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        recent.forEachIndexed { index, tx ->
                            TransactionRow(tx, unit)
                            if (index < recent.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .55f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, amount: Long, unit: String, positive: Boolean, modifier: Modifier) {
    Card(
        modifier, shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder(), elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (positive) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward, null,
                    tint = if (positive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.size(17.dp))
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(formatAmount(amount), fontWeight = FontWeight.SemiBold, fontSize = 18.sp, maxLines = 1)
            Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyPanel(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AccountRow(account: AccountEntity, unit: String, visible: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(42.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.AccountBalanceWallet, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.width(12.dp))
        Text(account.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (visible) formatAmount(account.balanceMinor) else "••••••", fontWeight = FontWeight.SemiBold)
            Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TransactionRow(tx: TransactionEntity, unit: String) {
    val income = tx.isIncome()
    val expense = tx.isExpense()
    val color = when { income -> MaterialTheme.colorScheme.primary; expense -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurface }
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(if (income) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward, null, tint = color)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(tx.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (income) "دریافت" else if (expense) "پرداخت" else "تراکنش", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text((if (income) "+ " else if (expense) "− " else "") + formatAmount(abs(tx.amountMinor)), color = color, fontWeight = FontWeight.SemiBold)
            Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WeeklyChart(transactions: List<TransactionEntity>, modifier: Modifier = Modifier) {
    val dayData = (6 downTo 0).map { offset ->
        val day = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -offset); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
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
        val amount = transactions.filter { it.isExpense() && it.occurredAtEpochMillis >= start && it.occurredAtEpochMillis < day.timeInMillis }.sumOf { abs(it.amountMinor) }
        amount to label
    }
    val totals = dayData.map { it.first }
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val maxAmount = max(1L, totals.maxOrNull() ?: 0L)
    val labels = dayData.map { it.second }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (totals.all { it == 0L }) {
            Text(
                "هنوز هزینه‌ای برای نمایش ثبت نشده است.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            Canvas(Modifier.fillMaxWidth().height(68.dp)) {
                val gap = 10.dp.toPx()
                val barWidth = (size.width - gap * 6) / 7
                totals.forEachIndexed { index, amount ->
                    val height = (size.height * .9f * amount.toFloat() / maxAmount.toFloat()).coerceAtLeast(4.dp.toPx())
                    val x = index * (barWidth + gap)
                    drawRoundRect(track, Offset(x, 0f), Size(barWidth, size.height), CornerRadius(7.dp.toPx()))
                    drawRoundRect(primary, Offset(x, size.height - height), Size(barWidth, height), CornerRadius(7.dp.toPx()))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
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
