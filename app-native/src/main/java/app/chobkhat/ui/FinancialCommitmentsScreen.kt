package app.chobkhat.ui

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.ULocale
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import app.chobkhat.data.reminder.InstallmentReminderScheduler

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import app.chobkhat.core.format.formatAmount
import app.chobkhat.data.local.*
import app.chobkhat.speech.TinyAsrVoiceButton
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flowOf
import org.json.JSONObject
import java.util.Date
import java.util.UUID
import kotlin.math.abs

import app.chobkhat.core.date.financeAdjustInstallmentDueDate
import app.chobkhat.core.date.financeDateLabel
import app.chobkhat.core.date.financeDateMillis
import app.chobkhat.core.date.financeIsOverdue
import app.chobkhat.core.date.financeLatinDigits
import app.chobkhat.core.date.financeNextMonth
import app.chobkhat.core.date.financeTodayDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinancialCommitmentsScreen(onBack: () -> Unit, section: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val tab = section.coerceIn(0, 2)
    val accounts by db.accounts().observeActive().collectAsState(initial = emptyList())
    val commitmentsFlow = remember(db, tab) {
        if (tab < 2) db.financialCommitments().observeByKind(if (tab == 0) "installment" else "check")
        else flowOf(emptyList<FinancialCommitmentEntity>())
    }
    val loansFlow = remember(db, tab) {
        if (tab == 2) db.financialLoans().observeAll() else flowOf(emptyList<FinancialLoanEntity>())
    }
    val loanEntriesFlow = remember(db, tab) {
        if (tab == 2) db.financialLoanEntries().observeAll() else flowOf(emptyList<FinancialLoanEntryEntity>())
    }
    val commitments by commitmentsFlow.collectAsState(initial = emptyList())
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    val notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    LaunchedEffect(commitments, tab) {
        if (tab == 0) commitments.forEach { row ->
            if (row.status == "open") InstallmentReminderScheduler.schedule(context, row)
            else InstallmentReminderScheduler.cancel(context, row.id)
        }
    }
    val commitmentPaymentsFlow = remember(db, tab) {
        if (tab == 0) db.financialCommitmentPayments().observeAll()
        else flowOf(emptyList<FinancialCommitmentPaymentEntity>())
    }
    val commitmentPayments by commitmentPaymentsFlow.collectAsState(initial = emptyList())
    val batchPaymentsFlow = remember(db, tab) {
        if (tab == 0) db.financialCommitmentBatchPayments().observeAll()
        else flowOf(emptyList<FinancialCommitmentBatchPaymentEntity>())
    }
    val paymentAllocationsFlow = remember(db, tab) {
        if (tab == 0) db.financialCommitmentPaymentAllocations().observeAll()
        else flowOf(emptyList<FinancialCommitmentPaymentAllocationEntity>())
    }
    val planAdvancesFlow = remember(db, tab) {
        if (tab == 0) db.financialCommitmentPlanAdvances().observeAll()
        else flowOf(emptyList<FinancialCommitmentPlanAdvanceEntity>())
    }
    val batchPayments by batchPaymentsFlow.collectAsState(initial = emptyList())
    val paymentAllocations by paymentAllocationsFlow.collectAsState(initial = emptyList())
    val planAdvances by planAdvancesFlow.collectAsState(initial = emptyList())
    val loans by loansFlow.collectAsState(initial = emptyList())
    val loanEntries by loanEntriesFlow.collectAsState(initial = emptyList())
    val loanEntriesByLoan = remember(loanEntries) { loanEntries.groupBy { it.loanId } }
    val loanBalancesById = remember(loanEntries) {
        loanEntriesByLoan.mapValues { (_, rows) ->
            FinancialLoanCalculator.calculate(rows, financeTodayDate())
        }
    }
    val loanOutstandingById = remember(loanBalancesById) {
        loanBalancesById.mapValues { it.value.remainingMinor }
    }
    fun paidForCommitment(commitmentId: String): Long {
        val recorded = commitmentPayments.asSequence().filter { it.commitmentId == commitmentId }.sumOf { it.amountMinor } +
            paymentAllocations.asSequence().filter { it.commitmentId == commitmentId }.sumOf { it.amountMinor }
        val row = commitments.firstOrNull { it.id == commitmentId }
        return if (row?.status == "done") maxOf(recorded, row.amountMinor) else recorded
    }
    var showEditor by remember { mutableStateOf(false) }
    var editCommitment by remember { mutableStateOf<FinancialCommitmentEntity?>(null) }
    var selectedCommitment by remember { mutableStateOf<FinancialCommitmentEntity?>(null) }
    var settleCommitment by remember { mutableStateOf<FinancialCommitmentEntity?>(null) }
    var batchPaymentPlan by remember { mutableStateOf<List<FinancialCommitmentEntity>?>(null) }
    var reschedulePlan by remember { mutableStateOf<List<FinancialCommitmentEntity>?>(null) }
    var editingBatchPayment by remember { mutableStateOf<Triple<List<FinancialCommitmentEntity>, FinancialCommitmentBatchPaymentEntity, List<FinancialCommitmentPaymentAllocationEntity>>?>(null) }
    var deletingBatchPaymentId by remember { mutableStateOf<String?>(null) }
    var editingCommitmentPayment by remember { mutableStateOf<Pair<FinancialCommitmentEntity, FinancialCommitmentPaymentEntity>?>(null) }
    var selectedLoan by remember { mutableStateOf<FinancialLoanEntity?>(null) }
    var editLoan by remember { mutableStateOf<FinancialLoanEntity?>(null) }
    var showLoanEditor by remember { mutableStateOf(false) }
    var loanKind by remember { mutableStateOf("lend") }
    var paymentLoan by remember { mutableStateOf<FinancialLoanEntity?>(null) }
    var drawLoan by remember { mutableStateOf<FinancialLoanEntity?>(null) }
    var editingLoanEntry by remember { mutableStateOf<Pair<FinancialLoanEntity, FinancialLoanEntryEntity>?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var selectedPeriod by rememberSaveable { mutableStateOf<HomePeriod?>(HomePeriod.MONTH) }
    var periodAnchor by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var rangeStart by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var rangeEnd by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var showPeriodDialog by rememberSaveable { mutableStateOf(false) }
    var directionFilter by rememberSaveable { mutableStateOf("all") }
    var statusFilter by rememberSaveable { mutableStateOf("all") }
    var personQuery by rememberSaveable { mutableStateOf("") }
    var loanKindFilter by rememberSaveable { mutableStateOf("all") }
    var loanStatusFilter by rememberSaveable { mutableStateOf("all") }
    var loanQuery by rememberSaveable { mutableStateOf("") }
    val selectedRange = selectedPeriod?.let { homeDateRange(it, periodAnchor, rangeStart, rangeEnd) }
    val today = financeTodayDate()

    fun lateFeeForCommitment(row: FinancialCommitmentEntity): Long =
        if (row.kind == "installment") installmentLateFeeForRow(row, today) else 0L
    fun totalDueForCommitment(row: FinancialCommitmentEntity): Long =
        if (row.kind == "installment") installmentTotalDueMinor(row, today) else row.amountMinor
    fun overdueForCommitment(row: FinancialCommitmentEntity): Boolean =
        if (row.kind == "installment") installmentIsOverdue(row, today) else financeIsOverdue(row.dueDate, today)

    val lateFeesById = remember(commitments, today) {
        commitments.associate { it.id to lateFeeForCommitment(it) }
    }

    fun loanLeft(id: String): Long = loanOutstandingById[id] ?: 0L

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "بازگشت") }
            Column(Modifier.weight(1f)) {
                Text(listOf("اقساط", "چک‌ها", "بدهی و طلب")[tab], style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(listOf("برنامه پرداخت و پیگیری سررسید اقساط", "مدیریت چک‌های دریافتی و پرداختی", "مدیریت بدهی‌ها و مطالبات اشخاص")[tab], style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (tab == 0 && !notificationsAllowed) {
            OutlinedButton(
                onClick = {
                    val hasRuntimePermission = Build.VERSION.SDK_INT < 33 ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    if (Build.VERSION.SDK_INT >= 33 && !hasRuntimePermission) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}")))
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("فعال‌سازی یادآوری سررسید اقساط") }
        }
        if (tab < 2) {
            val kind = if (tab == 0) "installment" else "check"
            val allRows = commitments
            val normalizedPersonQuery = personQuery.trim()
            val filteredRows = remember(allRows, commitmentPayments, paymentAllocations, directionFilter, statusFilter, normalizedPersonQuery, today) {
                allRows.asSequence().filter { row ->
                    val directionOk = directionFilter == "all" || row.direction == directionFilter
                    val paidForRow = paidForCommitment(row.id)
                    val partialForRow = row.kind == "installment" && paidForRow > 0L && paidForRow < totalDueForCommitment(row)
                    val statusOk = when (statusFilter) {
                        "open" -> row.status == "open" && paidForRow == 0L && !overdueForCommitment(row)
                        "partial" -> partialForRow
                        "overdue" -> row.status == "open" && overdueForCommitment(row)
                        "done" -> row.status == "done"
                        "returned" -> row.status == "returned"
                        else -> true
                    }
                    directionOk && statusOk && (normalizedPersonQuery.isBlank() ||
                        row.person.contains(normalizedPersonQuery, true) || row.title.contains(normalizedPersonQuery, true) ||
                        row.bankName.contains(normalizedPersonQuery, true) || row.checkNumber.contains(normalizedPersonQuery, true))
                }.sortedBy { financeDateMillis(it.dueDate) ?: Long.MAX_VALUE }.toList()
            }
            val dueRows = remember(filteredRows, selectedRange, today) {
                filteredRows.filter { row ->
                    val date = financeDateMillis(row.dueDate)
                    row.status != "done" && date != null &&
                        (selectedRange == null || (date >= selectedRange.start && date < selectedRange.end)) &&
                        !(row.status == "open" && overdueForCommitment(row))
                }
            }
            val overdueRows = remember(filteredRows, today) {
                filteredRows.filter { it.status == "open" && financeIsOverdue(it.dueDate, today) }
            }
            val paidRows = remember(filteredRows, selectedRange) {
                filteredRows.filter { row ->
                    if (row.status != "done") return@filter false
                    val paidDate = financeDateMillis(row.settledAt.ifBlank { row.dueDate })
                    paidDate != null && (selectedRange == null ||
                        (paidDate >= selectedRange.start && paidDate < selectedRange.end))
                }.sortedWith(compareByDescending<FinancialCommitmentEntity> {
                    financeDateMillis(it.settledAt.ifBlank { it.dueDate }) ?: Long.MIN_VALUE
                }.thenByDescending { it.part })
            }
            val plans = remember(allRows, directionFilter, normalizedPersonQuery, tab) {
                if (tab != 0) emptyList()
                else allRows.asSequence().filter { row ->
                    (directionFilter == "all" || row.direction == directionFilter) &&
                        (normalizedPersonQuery.isBlank() || row.person.contains(normalizedPersonQuery, true) || row.title.contains(normalizedPersonQuery, true))
                }.groupBy { it.groupId.ifBlank { it.id } }.values
                    .sortedBy { group -> group.minOfOrNull { financeDateMillis(it.dueDate) ?: Long.MAX_VALUE } ?: Long.MAX_VALUE }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(Modifier.weight(1f).clickable { showPeriodDialog = true },
                    shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Row(Modifier.padding(horizontal = 13.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(selectedRange?.label ?: "همه زمان‌ها", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Text("⌄", style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (selectedPeriod != null) TextButton(onClick = { selectedPeriod = null }) { Text("همه زمان‌ها") }
            }
            if (showPeriodDialog) HomePeriodDialog(
                period = selectedPeriod ?: HomePeriod.MONTH,
                anchor = selectedRange?.start ?: periodAnchor,
                rangeStart = if (selectedPeriod == HomePeriod.RANGE) rangeStart else periodAnchor,
                rangeEnd = if (selectedPeriod == HomePeriod.RANGE) rangeEnd else periodAnchor,
                onDismiss = { showPeriodDialog = false },
                onApply = { period, anchor, startDate, endDate ->
                    selectedPeriod = period; periodAnchor = anchor; rangeStart = startDate; rangeEnd = endDate
                    showPeriodDialog = false
                }
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                FilterChip(directionFilter == "all", { directionFilter = "all" }, label = { Text("همه") })
                FilterChip(directionFilter == "pay", { directionFilter = "pay" }, label = { Text("پرداختنی") })
                FilterChip(directionFilter == "receive", { directionFilter = "receive" }, label = { Text("دریافتنی") })
                FilterChip(statusFilter == "all", { statusFilter = "all" }, label = { Text("همه وضعیت‌ها") })
                FilterChip(statusFilter == "open", { statusFilter = "open" }, label = { Text("پرداخت‌نشده") })
                if (tab == 0) FilterChip(statusFilter == "partial", { statusFilter = "partial" }, label = { Text("پرداخت ناقص") })
                FilterChip(statusFilter == "overdue", { statusFilter = "overdue" }, label = { Text("معوق") })
                FilterChip(statusFilter == "done", { statusFilter = "done" }, label = { Text("تسویه‌شده") })
                if (tab == 1) FilterChip(statusFilter == "returned", { statusFilter = "returned" }, label = { Text("برگشت‌خورده") })
            }
            OutlinedTextField(personQuery, { personQuery = it }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text(if (tab == 0) "جست‌وجوی برنامه یا طرف حساب" else "جست‌وجوی شماره چک، بانک یا طرف حساب") })

            if (tab == 0) {
                val reportRows = allRows.filter { row ->
                    (directionFilter == "all" || row.direction == directionFilter) &&
                        (normalizedPersonQuery.isBlank() || row.person.contains(normalizedPersonQuery, true) ||
                            row.title.contains(normalizedPersonQuery, true))
                }
                val reportGroupIds = reportRows.map { it.groupId }.filter { it.isNotBlank() }.toSet()
                val reportAdvances = planAdvances.filter { it.groupId in reportGroupIds }
                val reportTotal = currencyTotals(
                    reportRows.map { it.currencyCode to it.amountMinor } +
                        reportAdvances.map { advance -> reportRows.firstOrNull { it.groupId == advance.groupId }?.currencyCode.orEmpty() to advance.amountMinor }
                )
                val reportPaid = currencyTotals(
                    reportRows.map { it.currencyCode to paidForCommitment(it.id) } +
                        reportAdvances.map { advance -> reportRows.firstOrNull { it.groupId == advance.groupId }?.currencyCode.orEmpty() to advance.amountMinor }
                )
                val reportRemaining = currencyTotals(reportRows.map { it.currencyCode to
                    (totalDueForCommitment(it) - paidForCommitment(it.id)).coerceAtLeast(0L) })
                val reportLate = currencyTotals(reportRows.map { it.currencyCode to lateFeeForCommitment(it) })
                val reportInterest = currencyTotals(reportRows.map {
                    it.currencyCode to JSONObject(it.payloadJson).optLong("interestMinor", 0L).coerceAtLeast(0L)
                })
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FinanceSummary("کل قراردادها", reportTotal, Modifier.weight(1f), MaterialTheme.colorScheme.onSurface)
                        FinanceSummary("پرداخت‌شده", reportPaid, Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FinanceSummary("مانده با جریمه", reportRemaining, Modifier.weight(1f), MaterialTheme.colorScheme.error)
                        FinanceSummary("جریمه دیرکرد", reportLate, Modifier.weight(1f), MaterialTheme.colorScheme.error)
                    }
                    Text("سود و مبالغ افزوده ثبت‌شده در برنامه‌ها: $reportInterest",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Button(onClick = { editCommitment = null; showEditor = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Add, contentDescription = null); Spacer(Modifier.width(6.dp))
                Text(if (tab == 0) "ساخت برنامه اقساط" else "ثبت چک")
            }
            if (tab == 0 && plans.isNotEmpty()) {
                Text("برنامه‌های اقساط", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
                    items(plans, key = { group -> group.first().groupId.ifBlank { group.first().id } }) { group ->
                        InstallmentPlanCard(group, commitmentPayments, paymentAllocations, planAdvances, lateFeesById,
                            onClick = { selectedCommitment = group.firstOrNull { it.status == "open" } ?: group.first() },
                            onBatchPayment = { batchPaymentPlan = group },
                            onReschedule = { reschedulePlan = group })
                    }
                }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)) {
                if (tab == 0) {
                    item { Text("سررسیدهای بازه انتخابی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                    if (dueRows.isEmpty()) item { FinanceEmpty("در این بازه سررسیدی وجود ندارد.") }
                    else items(dueRows, key = { "due-" + it.id }) { row -> CommitmentCard(row, today, paidForCommitment(row.id), lateFeeForCommitment(row)) { selectedCommitment = row } }
                    item { Text("اقساط معوق", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                    if (overdueRows.isEmpty()) item { FinanceEmpty("قسط معوقی وجود ندارد.") }
                    else items(overdueRows, key = { "late-" + it.id }) { row -> CommitmentCard(row, today, paidForCommitment(row.id)) { selectedCommitment = row } }
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("اقساط پرداخت‌شده", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f))
                            Text(paidRows.size.toString(), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (paidRows.isEmpty()) item { FinanceEmpty("هنوز قسطی به‌طور کامل تسویه نشده است.") }
                    else items(paidRows, key = { "paid-" + it.id }) { row ->
                        PaidInstallmentCard(row, paidForCommitment(row.id)) { selectedCommitment = row }
                    }
                } else {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FinanceSummary("پرداختنی", currencyTotals(filteredRows.filter { it.status == "open" && it.direction == "pay" }.map { it.currencyCode to it.amountMinor }), Modifier.weight(1f), MaterialTheme.colorScheme.error)
                            FinanceSummary("دریافتنی", currencyTotals(filteredRows.filter { it.status == "open" && it.direction == "receive" }.map { it.currencyCode to it.amountMinor }), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (filteredRows.isEmpty()) item { FinanceEmpty("چکی با این فیلترها پیدا نشد.") }
                    else items(filteredRows, key = { it.id }) { row -> CommitmentCard(row, today, lateFeeMinor = 0L) { selectedCommitment = row } }
                }
            }
        } else {
            val normalizedLoanQuery = loanQuery.trim()
            val filteredLoans = remember(loans, loanEntriesByLoan, selectedRange, loanKindFilter, loanStatusFilter, normalizedLoanQuery) {
                loans.filter { loan ->
                    val activityDates = loanEntriesByLoan[loan.id].orEmpty().asSequence().mapNotNull {
                        financeDateMillis(it.dueDate.ifBlank { it.dateValue })
                    }
                    val periodMatches = selectedRange == null ||
                        activityDates.any { it >= selectedRange.start && it < selectedRange.end } ||
                        (financeDateMillis(loan.dateValue)?.let { it >= selectedRange.start && it < selectedRange.end } == true)
                    (loanKindFilter == "all" || loan.kind == loanKindFilter) &&
                        (loanStatusFilter == "all" ||
                            (loanStatusFilter == "overdue" && (loanBalancesById[loan.id]?.overdueAmountMinor ?: 0L) > 0L) ||
                            (loanStatusFilter == "partial" && (loanBalancesById[loan.id]?.totalPaidMinor ?: 0L) > 0L && loanLeft(loan.id) > 0L) ||
                            (loanStatusFilter == "open" && loan.status == "open" &&
                                (loanBalancesById[loan.id]?.overdueAmountMinor ?: 0L) == 0L) ||
                            (loanStatusFilter != "overdue" && loanStatusFilter != "partial" && loanStatusFilter != "open" && loan.status == loanStatusFilter)) &&
                        (normalizedLoanQuery.isBlank() || loan.person.contains(normalizedLoanQuery, true) || loan.note.contains(normalizedLoanQuery, true)) &&
                        periodMatches
                }
            }
            val lend = remember(filteredLoans, loanOutstandingById) { filteredLoans.filter { it.kind == "lend" && loanLeft(it.id) > 0 } }
            val borrow = remember(filteredLoans, loanOutstandingById) { filteredLoans.filter { it.kind == "borrow" && loanLeft(it.id) > 0 } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FinanceSummary("طلب‌ها", currencyTotals(lend.map { it.currencyCode to loanLeft(it.id) }), Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                FinanceSummary("بدهی‌ها", currencyTotals(borrow.map { it.currencyCode to loanLeft(it.id) }), Modifier.weight(1f), MaterialTheme.colorScheme.error)
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                FilterChip(loanKindFilter == "all", { loanKindFilter = "all" }, label = { Text("همه") })
                FilterChip(loanKindFilter == "lend", { loanKindFilter = "lend" }, label = { Text("طلب‌ها") })
                FilterChip(loanKindFilter == "borrow", { loanKindFilter = "borrow" }, label = { Text("بدهی‌ها") })
                FilterChip(loanStatusFilter == "all", { loanStatusFilter = "all" }, label = { Text("همه وضعیت‌ها") })
                FilterChip(loanStatusFilter == "open", { loanStatusFilter = "open" }, label = { Text("باز") })
                FilterChip(loanStatusFilter == "overdue", { loanStatusFilter = "overdue" }, label = { Text("معوق") })
                FilterChip(loanStatusFilter == "partial", { loanStatusFilter = "partial" }, label = { Text("نیمه‌پرداخت‌شده") })
                FilterChip(loanStatusFilter == "cleared", { loanStatusFilter = "cleared" }, label = { Text("تسویه‌شده") })
                FilterChip(loanStatusFilter == "writeoff", { loanStatusFilter = "writeoff" }, label = { Text("بخشوده‌شده") })
            }
            OutlinedTextField(loanQuery, { loanQuery = it }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text("جست‌وجوی طرف حساب") })
            Surface(Modifier.fillMaxWidth().clickable { showPeriodDialog = true }, shape = RoundedCornerShape(13.dp),
                color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.padding(horizontal = 13.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(selectedRange?.label ?: "همه زمان‌ها", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text("⌄", style = MaterialTheme.typography.titleMedium)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { loanKind = "lend"; showLoanEditor = true }, modifier = Modifier.weight(1f)) { Text("ثبت طلب") }
                OutlinedButton(onClick = { loanKind = "borrow"; showLoanEditor = true }, modifier = Modifier.weight(1f)) { Text("ثبت بدهی") }
            }
            if (showPeriodDialog) HomePeriodDialog(
                period = selectedPeriod ?: HomePeriod.MONTH,
                anchor = selectedRange?.start ?: periodAnchor,
                rangeStart = if (selectedPeriod == HomePeriod.RANGE) rangeStart else periodAnchor,
                rangeEnd = if (selectedPeriod == HomePeriod.RANGE) rangeEnd else periodAnchor,
                onDismiss = { showPeriodDialog = false },
                onApply = { period, anchor, startDate, endDate ->
                    selectedPeriod = period; periodAnchor = anchor; rangeStart = startDate; rangeEnd = endDate
                    showPeriodDialog = false
                }
            )
            if (filteredLoans.isEmpty()) FinanceEmpty("بدهی یا طلبی با این فیلترها پیدا نشد.")
            else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(filteredLoans, key = { it.id }) { loan ->
                    LoanCard(loan, loanLeft(loan.id), loanEntries.count { it.loanId == loan.id },
                        (loanBalancesById[loan.id]?.overdueAmountMinor ?: 0L) > 0L,
                        (loanBalancesById[loan.id]?.totalPaidMinor ?: 0L) > 0L) { selectedLoan = loan }
                }
            }
        }
    }

    if (showEditor) CommitmentWizardSheet(editCommitment, if (tab == 0) "installment" else "check", accounts,
        onDismiss = { showEditor = false; editCommitment = null }) { title, direction, person, amount, currency, due, count, amountMode, frequencyDays, checkNo, bank, note, pattern, stepMinor, balloonMinor, customAmounts, customDates, interestRateBps, interestMode, downPaymentMinor, advanceAccount, lateFeeSettingsJson ->
        scope.launch {
            runCatching {
                db.withTransaction {
                    val old = editCommitment
                    val lateFeeSettings = JSONObject(lateFeeSettingsJson)
                    if (old != null) {
                        require(old.status == "open")
                        if (old.kind == "installment" && old.groupId.isNotBlank()) {
                            val schedule = JSONObject(old.payloadJson)
                            val schedulePattern = schedule.optString("schedulePattern", "equal")
                            val interestMode = schedule.optString("interestMode", "none")
                            val canChangeAmount = schedulePattern == "equal" && interestMode == "none"
                            require(canChangeAmount || amount == old.amountMinor) {
                                "برای تغییر مبلغ این نوع برنامه، بازقسط‌بندی جداگانه لازم است."
                            }
                            val intervalDays = frequencyDays.coerceAtLeast(0)
                            val skipFridays = lateFeeSettings.optBoolean("skipFridays", false)
                            val holidayDates = lateFeeSettings.optString("holidayDates", "")
                                .split(',', '،', ';', '؛').map { it.trim().financeLatinDigits() }.filter { it.isNotBlank() }.toSet()
                            val adjustDueDate: (String) -> String = { raw ->
                                financeAdjustInstallmentDueDate(raw, skipFridays, holidayDates)
                            }
                            val openRows = commitments.filter { it.groupId == old.groupId && it.status == "open" }.sortedBy { it.part }
                            require(openRows.isNotEmpty()) { "قسط بازی برای ویرایش وجود ندارد." }
                            require(currency == old.currencyCode || openRows.none { row ->
                                commitmentPayments.any { it.commitmentId == row.id } ||
                                    paymentAllocations.any { it.commitmentId == row.id }
                            }) { "واحد پول برنامه‌ای که پرداخت دارد قابل تغییر نیست." }
                            val customDueDates = (customDates.ifBlank { schedule.optString("customDates", "") })
                                .split(',', '،', ';', '؛').map { it.trim().financeLatinDigits() }.filter { it.isNotBlank() }
                            if (schedulePattern == "custom") {
                                val allPlanRows = commitments.filter { it.groupId == old.groupId }
                                require(customDueDates.size == allPlanRows.size && customDueDates.all { financeDateMillis(it) != null }) {
                                    "تاریخ تمام اقساط نامنظم باید معتبر باشد."
                                }
                                val adjustedDates = customDueDates.map(adjustDueDate)
                                require(adjustedDates.zipWithNext().all { (first, next) -> next > first }) {
                                    "پس از اعمال تعطیلات، تاریخ دو قسط تکراری یا نامرتب شده است."
                                }
                            }
                            val updatedRows = openRows.map { row ->
                                val paidForRow = paidForCommitment(row.id)
                                val updatedAmount = if (canChangeAmount) amount else row.amountMinor
                                require(updatedAmount >= paidForRow) { "مبلغ هر قسط نمی‌تواند از پرداخت‌های ثبت‌شده کمتر باشد." }
                                val offset = row.part - old.part
                                val shiftedDue = if (schedulePattern == "custom") {
                                    adjustDueDate(customDueDates.getOrNull(row.part - 1) ?: row.dueDate)
                                } else adjustDueDate(financeInstallmentDate(due, offset, intervalDays))
                                val payload = JSONObject(row.payloadJson)
                                    .put("title", title).put("direction", direction).put("person", person)
                                    .put("amount", updatedAmount).put("currency", currency).put("due", shiftedDue)
                                    .put("frequencyDays", intervalDays).put("note", note)
                                    .put("lateFeeMode", lateFeeSettings.optString("lateFeeMode", "none"))
                                    .put("lateFeeGraceDays", lateFeeSettings.optInt("lateFeeGraceDays", 0))
                                    .put("lateFeeFixedMinor", lateFeeSettings.optLong("lateFeeFixedMinor", 0L))
                                    .put("lateFeeRateBasisPoints", lateFeeSettings.optInt("lateFeeRateBasisPoints", 0))
                                    .put("lateFeeCapMinor", lateFeeSettings.optLong("lateFeeCapMinor", 0L))
                                    .put("skipFridays", skipFridays)
                                    .put("holidayDates", lateFeeSettings.optString("holidayDates", ""))
                                if (schedulePattern == "custom") payload.put("customDates", customDueDates.joinToString(","))
                                if (canChangeAmount) {
                                    payload.put("principalMinor", updatedAmount).put("interestMinor", 0L)
                                }
                                row.copy(
                                    title = title, direction = direction, person = person,
                                    amountMinor = updatedAmount, currencyCode = currency, dueDate = shiftedDue,
                                    note = note, payloadJson = payload.toString()
                                )
                            }
                            require(updatedRows.zipWithNext().all { (first, next) -> next.dueDate > first.dueDate }) {
                                "تاریخ سررسیدها پس از اعمال تعطیلات باید یکتا و به ترتیب باشند."
                            }
                            val finalizedRows = if (canChangeAmount) {
                                val updatedById = updatedRows.associateBy { it.id }
                                val newScheduledTotal = commitments.filter { it.groupId == old.groupId }
                                    .fold(0L) { total, row -> Math.addExact(total, updatedById[row.id]?.amountMinor ?: row.amountMinor) }
                                val advanceMinor = db.financialCommitmentPlanAdvances().get(old.groupId)?.amountMinor
                                    ?: schedule.optLong("downPaymentMinor", 0L)
                                val newContractAmount = Math.addExact(newScheduledTotal, advanceMinor)
                                updatedRows.map { row ->
                                    row.copy(payloadJson = JSONObject(row.payloadJson)
                                        .put("contractAmount", newContractAmount)
                                        .put("totalPayable", newContractAmount)
                                        .put("downPaymentMinor", advanceMinor)
                                        .put("financedPrincipalMinor", newScheduledTotal).toString())
                                }
                            } else updatedRows
                            db.financialCommitments().upsertAll(finalizedRows)
                        } else {
                            db.financialCommitments().upsert(old.copy(title = title, direction = direction, person = person,
                                amountMinor = amount, currencyCode = currency, dueDate = due, checkNumber = checkNo,
                                bankName = bank, note = note,
                                payloadJson = JSONObject(old.payloadJson).put("title", title).put("direction", direction)
                                    .put("person", person).put("amount", amount).put("currency", currency)
                                    .put("due", due).put("checkNo", checkNo).put("bank", bank).put("note", note).toString()))
                        }
                    } else {
                        val group = if (tab == 0) UUID.randomUUID().toString() else ""
                        val number = if (tab == 0) count.coerceIn(1, 360) else 1
                        val contractAmount = if (tab == 0 && amountMode == "each") Math.multiplyExact(amount, number.toLong()) else amount
                        val schedule = if (tab == 0) {
                            val selectedPattern = when (pattern) {
                                "increasing" -> InstallmentPattern.INCREASING
                                "decreasing" -> InstallmentPattern.DECREASING
                                "custom" -> InstallmentPattern.CUSTOM
                                "balloon" -> InstallmentPattern.FINAL_BALLOON
                                "annuity" -> InstallmentPattern.ANNUITY
                                "stepped" -> InstallmentPattern.STEPPED
                                else -> InstallmentPattern.EQUAL
                            }
                            val selectedInterest = when (interestMode) {
                                "flat" -> InstallmentInterestMode.FLAT_PER_PERIOD
                                "reducing" -> InstallmentInterestMode.REDUCING_BALANCE
                                else -> InstallmentInterestMode.NONE
                            }
                            FinancialInstallmentCalculator.calculate(
                                InstallmentScheduleSpec(
                                    principalMinor = contractAmount,
                                    downPaymentMinor = downPaymentMinor,
                                    installmentCount = number,
                                    firstDueDate = due,
                                    intervalDays = frequencyDays,
                                    pattern = selectedPattern,
                                    stepMinor = stepMinor,
                                    finalBalloonMinor = balloonMinor,
                                    steppedRegularMinor = lateFeeSettings.optLong("steppedRegularMinor", 0L),
                                    steppedFirstAnnualMinor = lateFeeSettings.optLong("steppedFirstAnnualMinor", 0L),
                                    steppedAnnualDecreaseMinor = lateFeeSettings.optLong("steppedAnnualDecreaseMinor", 0L),
                                    steppedInterval = lateFeeSettings.optInt("steppedInterval", 12),
                                    steppedFinalMinor = lateFeeSettings.optLong("steppedFinalMinor", 0L),
                                    customPrincipalAmounts = customAmounts.split(',', '،', ';', '؛')
                                        .mapNotNull { it.trim().financeLatinDigits().toLongOrNull() }.filter { it > 0L },
                                    customDueDates = customDates.split(',', '،', ';', '؛').map { it.trim().financeLatinDigits() }.filter { it.isNotBlank() },
                                    interestRateBasisPoints = interestRateBps,
                                    interestMode = selectedInterest,
                                    skipFridays = lateFeeSettings.optBoolean("skipFridays", false),
                                    holidayDates = lateFeeSettings.optString("holidayDates", "")
                                        .split(',', '،', ';', '؛').map { it.trim().financeLatinDigits() }.filter { it.isNotBlank() }.toSet()
                                ),
                                ::financeInstallmentDate
                            )
                        } else null
                        val newRows = (0 until number).map { i ->
                            val calculated = schedule?.installments?.get(i)
                            val dueDate = calculated?.dueDate ?: due
                            val installmentAmount = calculated?.totalMinor ?: amount
                            require(installmentAmount > 0L) { "مبلغ کل برای این تعداد قسط کافی نیست." }
                            FinancialCommitmentEntity(UUID.randomUUID().toString(), if (tab == 0) "installment" else "check",
                                direction, title, person, installmentAmount, currency, dueDate,
                                checkNumber = checkNo, bankName = bank, groupId = group,
                                part = if (group.isNotBlank()) i + 1 else 0, parts = if (group.isNotBlank()) number else 0,
                                note = note, payloadJson = JSONObject().put("kind", if (tab == 0) "installment" else "check")
                                    .put("direction", direction).put("title", title).put("person", person)
                                    .put("amount", installmentAmount).put("principalMinor", calculated?.principalMinor ?: amount)
                                    .put("interestMinor", calculated?.interestMinor ?: 0L)
                                    .put("contractAmount", contractAmount).put("totalPayable", schedule?.totalPayableMinor ?: amount)
                                    .put("downPaymentMinor", downPaymentMinor)
                                    .put("financedPrincipalMinor", schedule?.financedPrincipalMinor ?: contractAmount)
                                    .put("lateFeeMode", lateFeeSettings.optString("lateFeeMode", "none"))
                                    .put("lateFeeGraceDays", lateFeeSettings.optInt("lateFeeGraceDays", 0))
                                    .put("lateFeeFixedMinor", lateFeeSettings.optLong("lateFeeFixedMinor", 0L))
                                    .put("lateFeeRateBasisPoints", lateFeeSettings.optInt("lateFeeRateBasisPoints", 0))
                                    .put("lateFeeCapMinor", lateFeeSettings.optLong("lateFeeCapMinor", 0L))
                                    .put("skipFridays", lateFeeSettings.optBoolean("skipFridays", false))
                                    .put("holidayDates", lateFeeSettings.optString("holidayDates", ""))
                                    .put("schedulePattern", pattern).put("interestRateBasisPoints", interestRateBps)
                                    .put("interestMode", interestMode).put("customDates", customDates)
                                    .put("steppedRegularMinor", lateFeeSettings.optLong("steppedRegularMinor", 0L))
                                    .put("steppedFirstAnnualMinor", lateFeeSettings.optLong("steppedFirstAnnualMinor", 0L))
                                    .put("steppedAnnualDecreaseMinor", lateFeeSettings.optLong("steppedAnnualDecreaseMinor", 0L))
                                    .put("steppedInterval", lateFeeSettings.optInt("steppedInterval", 12))
                                    .put("steppedFinalMinor", lateFeeSettings.optLong("steppedFinalMinor", 0L))
                                    .put("amountMode", amountMode).put("frequencyDays", frequencyDays)
                                    .put("currency", currency).put("due", dueDate)
                                    .put("checkNo", checkNo).put("bank", bank).put("note", note).toString())
                        }
                        db.financialCommitments().upsertAll(newRows)
                        if (tab == 0 && downPaymentMinor > 0L) {
                            val advance = advanceAccount ?: error("حساب پیش‌پرداخت انتخاب نشده است.")
                            require(advance.currencyCode == currency) { "واحد پول حساب پیش‌پرداخت با برنامه یکسان نیست." }
                            val advanceDate = financeTodayDate()
                            val advanceSigned = if (direction == "receive") downPaymentMinor else -downPaymentMinor
                            val advanceTransactionId = UUID.randomUUID().toString()
                            db.transactions().upsert(TransactionEntity(
                                advanceTransactionId,
                                advance.id,
                                "پیش‌پرداخت برنامه اقساط: $title",
                                advanceSigned,
                                financeDateMillis(advanceDate) ?: error("تاریخ پیش‌پرداخت معتبر نیست."),
                                if (advanceSigned > 0L) "income" else "expense",
                                JSONObject().put("installmentPlanAdvanceGroupId", group)
                                    .put("date", advanceDate).put("amountMinor", downPaymentMinor).toString()
                            ))
                            db.accounts().adjustBalance(advance.id, advanceSigned)
                            db.financialCommitmentPlanAdvances().upsert(
                                FinancialCommitmentPlanAdvanceEntity(group, downPaymentMinor, advance.id, advanceDate, advanceTransactionId)
                            )
                        }
                    }
                }
            }.onSuccess { showEditor = false; editCommitment = null }
                .onFailure { notice = it.message ?: "ذخیره ناموفق بود." }
        }
    }

    selectedCommitment?.let { item ->
        val itemPayments = commitmentPayments.filter { it.commitmentId == item.id }
        val paidMinor = paidForCommitment(item.id)
        CommitmentActions(
            item, paidMinor, itemPayments,
            planAdvance = planAdvances.firstOrNull { it.groupId == item.groupId },
            lateFeeMinor = lateFeeForCommitment(item),
            batchAllocations = paymentAllocations.filter { it.commitmentId == item.id },
            allPaymentAllocations = paymentAllocations,
            batchPayments = batchPayments,
            onEditBatchPayment = { paymentId ->
                val header = batchPayments.firstOrNull { it.id == paymentId }
                val allocationsForPayment = paymentAllocations.filter { it.paymentId == paymentId }
                if (header != null && allocationsForPayment.isNotEmpty()) {
                    val affectedIds = allocationsForPayment.map { it.commitmentId }.toSet()
                    val planRows = if (item.groupId.isBlank()) listOf(item)
                        else commitments.filter { it.groupId == item.groupId }.ifEmpty { listOf(item) }
                    editingBatchPayment = Triple(planRows, header, allocationsForPayment)
                    selectedCommitment = null
                }
            },
            onDeleteBatchPayment = { paymentId -> deletingBatchPaymentId = paymentId; selectedCommitment = null },
            onDismiss = { selectedCommitment = null },
            onSettle = { settleCommitment = item; selectedCommitment = null },
            onReturn = { scope.launch { db.financialCommitments().upsert(item.copy(status = "returned")) }; selectedCommitment = null },
            onReopen = { scope.launch { db.financialCommitments().upsert(item.copy(status = "open")) }; selectedCommitment = null },
            onEdit = { editCommitment = item; selectedCommitment = null; showEditor = true },
            onDelete = {
                scope.launch {
                    runCatching {
                        db.withTransaction {
                            require(db.financialCommitmentPaymentAllocations().getForCommitment(item.id).isEmpty()) {
                                "ابتدا پرداخت چندقسطی مرتبط را حذف کن."
                            }
                            db.financialCommitmentPayments().getForCommitment(item.id).forEach { payment ->
                                val signed = if (item.direction == "receive") payment.amountMinor else -payment.amountMinor
                                db.accounts().adjustBalance(payment.accountId, -signed)
                                if (payment.transactionId.isNotBlank()) db.transactions().delete(payment.transactionId)
                            }
                            db.financialCommitmentPayments().deleteForCommitment(item.id)
                            db.financialCommitments().delete(item.id)
                            if (item.groupId.isNotBlank() && db.financialCommitments().getByGroupId(item.groupId).isEmpty()) {
                                val advance = db.financialCommitmentPlanAdvances().get(item.groupId)
                                if (advance != null) {
                                    val signedAdvance = if (item.direction == "receive") advance.amountMinor else -advance.amountMinor
                                    db.accounts().adjustBalance(advance.accountId, -signedAdvance)
                                    if (advance.transactionId.isNotBlank()) db.transactions().delete(advance.transactionId)
                                    db.financialCommitmentPlanAdvances().delete(item.groupId)
                                }
                            }
                        }
                    }.onFailure { notice = it.message ?: "حذف قسط ناموفق بود." }
                }
                selectedCommitment = null
            },
            onEditPayment = { payment -> editingCommitmentPayment = item to payment },
            onDeletePayment = { payment ->
                scope.launch {
                    runCatching {
                        db.withTransaction {
                            val current = db.financialCommitments().get(item.id) ?: error("قسط پیدا نشد.")
                            val saved = db.financialCommitmentPayments().getForCommitment(item.id)
                                .firstOrNull { it.id == payment.id } ?: error("پرداخت پیدا نشد.")
                            val signed = if (current.direction == "receive") saved.amountMinor else -saved.amountMinor
                            db.accounts().adjustBalance(saved.accountId, -signed)
                            if (saved.transactionId.isNotBlank()) db.transactions().delete(saved.transactionId)
                            db.financialCommitmentPayments().delete(saved.id)
                            refreshInstallmentSettlement(db, current.id)
                        }
                    }.onFailure { notice = it.message ?: "حذف پرداخت ناموفق بود." }
                }
            })
    }

    reschedulePlan?.let { planRows ->
        RescheduleInstallmentPlanDialog(
            currentCount = planRows.count { it.status == "open" || it.status == "done" },
            onDismiss = { reschedulePlan = null }
        ) { newCount, firstDueDate ->
            scope.launch {
                runCatching {
                    val savedSchedule = JSONObject(planRows.firstOrNull()?.payloadJson ?: "{}")
                    val skipFridays = savedSchedule.optBoolean("skipFridays", false)
                    val holidays = savedSchedule.optString("holidayDates", "")
                        .split(',', '،', ';', '؛').map { it.trim().financeLatinDigits() }.filter { it.isNotBlank() }.toSet()
                    rescheduleInstallmentPlan(
                        db, planRows, newCount,
                        { first, index, interval -> financeAdjustInstallmentDueDate(financeInstallmentDate(first, index, interval), skipFridays, holidays) },
                        firstDueDate
                    )
                }.onSuccess { reschedulePlan = null }
                    .onFailure { notice = it.message ?: "تغییر تعداد اقساط ناموفق بود." }
            }
        }
    }

    batchPaymentPlan?.let { planRows ->
        BatchInstallmentPaymentDialog(
            rows = planRows,
            accounts = accounts,
            payments = commitmentPayments,
            allocations = paymentAllocations,
            onDismiss = { batchPaymentPlan = null }
        ) { account, amount, date, note, policy, manualAllocations, allowCredit ->
            scope.launch {
                runCatching {
                    saveBatchInstallmentPayment(db, planRows, account, amount, date, note, policy,
                        manualAllocations = manualAllocations, allowCredit = allowCredit)
                }.onSuccess { batchPaymentPlan = null }
                    .onFailure { notice = it.message ?: "ثبت پرداخت چندقسطی ناموفق بود." }
            }
        }
    }

    editingBatchPayment?.let { (planRows, payment, allocationsForPayment) ->
        BatchInstallmentPaymentDialog(
            rows = planRows,
            accounts = accounts,
            payments = commitmentPayments,
            allocations = paymentAllocations,
            initialPayment = payment,
            initialAllocations = allocationsForPayment,
            onDismiss = { editingBatchPayment = null }
        ) { account, amount, date, note, policy, manualAllocations, allowCredit ->
            scope.launch {
                runCatching {
                    saveBatchInstallmentPayment(db, planRows, account, amount, date, note, policy, payment.id,
                        manualAllocations, allowCredit)
                }.onSuccess { editingBatchPayment = null }
                    .onFailure { notice = it.message ?: "ویرایش پرداخت چندقسطی ناموفق بود." }
            }
        }
    }

    deletingBatchPaymentId?.let { paymentId ->
        AlertDialog(
            onDismissRequest = { deletingBatchPaymentId = null },
            title = { Text("حذف پرداخت چندقسطی؟") },
            text = { Text("تراکنش حساب و تخصیص این پرداخت از همه اقساط برگردانده می‌شود.") },
            confirmButton = {
                TextButton(onClick = {
                    deletingBatchPaymentId = null
                    scope.launch {
                        runCatching { deleteBatchInstallmentPayment(db, paymentId) }
                            .onFailure { notice = it.message ?: "حذف پرداخت چندقسطی ناموفق بود." }
                    }
                }) { Text("حذف پرداخت") }
            },
            dismissButton = { TextButton(onClick = { deletingBatchPaymentId = null }) { Text("انصراف") } }
        )
    }

    editingCommitmentPayment?.let { (item, payment) ->
        val paidExcludingEdited = commitmentPayments.filter { it.commitmentId == item.id && it.id != payment.id }.sumOf { it.amountMinor } +
            paymentAllocations.filter { it.commitmentId == item.id }.sumOf { it.amountMinor }
        val paymentDateForMaximum = if (item.status == "done") item.settledAt.ifBlank { today } else today
        val allowedMaximum = (installmentTotalDueMinor(item, paymentDateForMaximum, includeSettled = true) - paidExcludingEdited).coerceAtLeast(0L)
        CommitmentPaymentDialog(item, accounts, allowedMaximum, initialPayment = payment,
            onDismiss = { editingCommitmentPayment = null }) { account, amount, date, note ->
            scope.launch {
                runCatching {
                    db.withTransaction {
                        val current = db.financialCommitments().get(item.id) ?: error("قسط پیدا نشد.")
                        val saved = db.financialCommitmentPayments().getForCommitment(item.id).firstOrNull { it.id == payment.id } ?: error("پرداخت پیدا نشد.")
                        require(account.currencyCode == current.currencyCode)
                        require(amount > 0L && amount <= allowedMaximum)
                        require(financeDateMillis(date) != null) { "تاریخ پرداخت معتبر نیست." }
                        require((financeDateMillis(date) ?: Long.MAX_VALUE) <= (financeDateMillis(financeTodayDate()) ?: Long.MIN_VALUE)) {
                            "تاریخ پرداخت نمی‌تواند در آینده باشد."
                        }
                        val oldSigned = if (current.direction == "receive") saved.amountMinor else -saved.amountMinor
                        db.accounts().adjustBalance(saved.accountId, -oldSigned)
                        if (saved.transactionId.isNotBlank()) db.transactions().delete(saved.transactionId)
                        val signed = if (current.direction == "receive") amount else -amount
                        val txnId = UUID.randomUUID().toString()
                        db.transactions().upsert(TransactionEntity(txnId, account.id,
                            (if (current.direction == "receive") "دریافت قسط: " else "پرداخت قسط: ") + current.title,
                            signed, financeDateMillis(date) ?: error("تاریخ پرداخت معتبر نیست."),
                            if (signed > 0) "income" else "expense",
                            JSONObject().put("commitmentId", current.id).put("commitmentPaymentId", saved.id).put("date", date).put("edited", true).toString()))
                        db.accounts().adjustBalance(account.id, signed)
                        db.financialCommitmentPayments().upsert(saved.copy(amountMinor = amount, accountId = account.id, dateValue = date, note = note, transactionId = txnId))
                        refreshInstallmentSettlement(db, current.id)
                    }
                }.onSuccess { editingCommitmentPayment = null }.onFailure { notice = it.message ?: "ویرایش پرداخت ناموفق بود." }
            }
        }
    }

    settleCommitment?.let { item ->
        if (item.kind == "installment") {
            val paid = paidForCommitment(item.id)
            val remaining = (totalDueForCommitment(item) - paid).coerceAtLeast(0L)
            CommitmentPaymentDialog(item, accounts, remaining, onDismiss = { settleCommitment = null }) { account, amount, date, note ->
                scope.launch {
                    runCatching {
                        db.withTransaction {
                            val current = db.financialCommitments().get(item.id) ?: error("قسط پیدا نشد.")
                            require(current.status == "open")
                            require(account.currencyCode == current.currencyCode)
                            require(amount > 0L)
                            require(financeDateMillis(date) != null) { "تاریخ پرداخت معتبر نیست." }
                            require((financeDateMillis(date) ?: Long.MAX_VALUE) <= (financeDateMillis(financeTodayDate()) ?: Long.MIN_VALUE)) {
                                "تاریخ پرداخت نمی‌تواند در آینده باشد."
                            }
                            val existing = db.financialCommitmentPayments().getForCommitment(item.id)
                            val paidBefore = existing.sumOf { it.amountMinor } +
                                db.financialCommitmentPaymentAllocations().getForCommitment(item.id).sumOf { it.amountMinor }
                            val currentTotalDue = installmentTotalDueMinor(current, financeTodayDate())
                            require(amount <= currentTotalDue - paidBefore) { "مبلغ پرداخت از مانده قسط و جریمه دیرکرد بیشتر است." }
                            val paymentId = UUID.randomUUID().toString()
                            val txnId = UUID.randomUUID().toString()
                            val signed = if (current.direction == "receive") amount else -amount
                            db.transactions().upsert(TransactionEntity(txnId, account.id,
                                (if (current.direction == "receive") "دریافت قسط: " else "پرداخت قسط: ") + current.title,
                                signed, financeDateMillis(date) ?: System.currentTimeMillis(),
                                if (signed > 0) "income" else "expense",
                                JSONObject().put("commitmentId", current.id).put("commitmentPaymentId", paymentId)
                                    .put("date", date).toString()))
                            db.accounts().adjustBalance(account.id, signed)
                            db.financialCommitmentPayments().upsert(FinancialCommitmentPaymentEntity(
                                paymentId, current.id, amount, account.id, date, note, txnId
                            ))
                            refreshInstallmentSettlement(db, current.id)
                        }
                    }.onSuccess { settleCommitment = null }.onFailure { notice = it.message ?: "ثبت پرداخت ناموفق بود." }
                }
            }
        } else {
            AccountSettlement(item, accounts, onDismiss = { settleCommitment = null }) { account ->
                scope.launch {
                    runCatching {
                        db.withTransaction {
                            val current = db.financialCommitments().get(item.id) ?: error("مورد پیدا نشد.")
                            require(current.status == "open")
                            require(account.currencyCode == current.currencyCode)
                            val signed = if (current.direction == "receive") current.amountMinor else -current.amountMinor
                            val txnId = UUID.randomUUID().toString()
                            db.transactions().upsert(TransactionEntity(txnId, account.id,
                                (if (current.direction == "receive") "وصول چک: " else "پرداخت چک: ") + current.title,
                                signed, financeDateMillis(financeTodayDate()) ?: System.currentTimeMillis(), if (signed > 0) "income" else "expense",
                                JSONObject().put("commitmentId", current.id).toString()))
                            db.accounts().adjustBalance(account.id, signed)
                            db.financialCommitments().upsert(current.copy(status = "done", settlementAccountId = account.id,
                                settledAt = financeTodayDate(), transactionId = txnId))
                        }
                    }.onSuccess { settleCommitment = null }.onFailure { notice = it.message ?: "تسویه ناموفق بود." }
                }
            }
        }
    }

    if (showLoanEditor) LoanWizardSheet(loanKind, accounts, db, onDismiss = { showLoanEditor = false }) { person, amount, account, date, due, note, fee, extra, counterpartyId ->
        scope.launch {
            runCatching {
                db.withTransaction {
                    require(financeDateMillis(date) != null) { "تاریخ ثبت مبلغ معتبر نیست." }
                    require(due.isBlank() || (financeDateMillis(due) != null && due >= date)) {
                        "سررسید باید معتبر و هم‌زمان یا بعد از تاریخ ثبت باشد."
                    }
                    require(amount > 0L && fee >= 0L && extra >= 0L) { "مبلغ و هزینه‌ها معتبر نیستند." }
                    val existing = if (counterpartyId != null) {
                        db.financialLoans().findOpenMatchingCounterparty(loanKind, counterpartyId, account.currencyCode)
                    } else {
                        db.financialLoans().findOpenMatching(loanKind, person, account.currencyCode)
                    }
                    val id = existing?.id ?: UUID.randomUUID().toString()
                    val entryId = UUID.randomUUID().toString()
                    val signed = financialLoanAccountImpact(loanKind, "draw", amount, fee, if (loanKind == "lend") extra else 0L)
                    val now = System.currentTimeMillis()
                    if (existing == null) {
                        db.financialLoans().upsert(FinancialLoanEntity(id, loanKind, person, account.id, account.currencyCode,
                            date, note, "open", JSONObject().put("due", due).put("counterpartyId", counterpartyId ?: JSONObject.NULL).toString(), now))
                    } else if (counterpartyId != null) {
                        db.financialLoans().upsert(existing.copy(
                            person = person,
                            payloadJson = JSONObject(existing.payloadJson).put("counterpartyId", counterpartyId).toString()
                        ))
                    }
                    db.financialLoanEntries().upsert(FinancialLoanEntryEntity(entryId, id, "draw", amount, account.id,
                        date, due, feeMinor = fee, extraMinor = if (loanKind == "lend") extra else 0L,
                        note = note, createdAt = now))
                    db.transactions().upsert(TransactionEntity(entryId, account.id,
                        (if (loanKind == "lend") "قرض به " else "قرض از ") + person, signed, financeDateMillis(date) ?: now,
                        if (signed > 0) "income" else "expense",
                        JSONObject().put("loanId", id).put("entryKind", "draw").put("date", date)
                            .put("fee", fee).put("extra", extra).toString()))
                    db.accounts().adjustBalance(account.id, signed)
                }
            }.onSuccess { showLoanEditor = false }.onFailure { notice = it.message ?: "ثبت ناموفق بود." }
        }
    }

    selectedLoan?.let { loan ->
        LoanActions(loan, loanEntriesByLoan[loan.id].orEmpty(), loanLeft(loan.id),
            onDismiss = { selectedLoan = null },
            onPayment = { paymentLoan = loan; selectedLoan = null },
            onAddDraw = { drawLoan = loan; selectedLoan = null },
            onWriteOff = {
                scope.launch { db.financialLoans().setStatus(loan.id, "writeoff") }
                selectedLoan = null
            },
            onReopen = {
                scope.launch { db.financialLoans().setStatus(loan.id, if (loanLeft(loan.id) == 0L) "cleared" else "open") }
                selectedLoan = null
            },
            onEntryEdit = { entry -> editingLoanEntry = loan to entry; selectedLoan = null },
            onEdit = { editLoan = loan; selectedLoan = null },
            onDelete = {
                scope.launch {
                    runCatching {
                        db.withTransaction {
                            val entries = db.financialLoanEntries().getForLoan(loan.id)
                            entries.forEach { entry ->
                                val signed = financialLoanAccountImpact(
                                    loan.kind, entry.entryKind, entry.amountMinor, entry.feeMinor, entry.extraMinor
                                )
                                if (entry.accountId.isNotBlank()) db.accounts().adjustBalance(entry.accountId, -signed)
                                db.transactions().delete(entry.id)
                            }
                            db.financialLoanEntries().deleteForLoan(loan.id)
                            db.financialLoans().delete(loan.id)
                        }
                    }.onFailure { notice = it.message ?: "حذف پرونده انجام نشد." }
                }
                selectedLoan = null
            })
    }
    editLoan?.let { loan ->
        LoanEditSheet(loan, db, onDismiss = { editLoan = null }) { person, note, counterpartyId ->
            scope.launch {
                runCatching {
                    db.withTransaction {
                        val current = db.financialLoans().get(loan.id) ?: error("پرونده پیدا نشد.")
                        db.financialLoans().upsert(current.copy(
                            person = person,
                            note = note,
                            payloadJson = JSONObject(current.payloadJson).put("person", person).put("note", note)
                                .put("counterpartyId", counterpartyId ?: JSONObject.NULL).toString()
                        ))
                        db.financialLoanEntries().getForLoan(loan.id).forEach { entry ->
                            val transaction = db.transactions().get(entry.id) ?: return@forEach
                            val title = when {
                                entry.entryKind == "draw" && current.kind == "lend" -> "قرض به $person"
                                entry.entryKind == "draw" -> "قرض از $person"
                                current.kind == "lend" -> "دریافت از $person"
                                else -> "بازپرداخت به $person"
                            }
                            db.transactions().upsert(transaction.copy(title = title))
                        }
                    }
                }.onSuccess { editLoan = null }.onFailure { notice = it.message ?: "ویرایش پرونده انجام نشد." }
            }
        }
    }
    editingLoanEntry?.let { (loan, entry) ->
        val deleteEntry: () -> Unit = {
            scope.launch {
                runCatching {
                    db.withTransaction {
                        val currentLoan = db.financialLoans().get(loan.id) ?: error("پرونده پیدا نشد.")
                        val current = db.financialLoanEntries().getForLoan(loan.id).firstOrNull { it.id == entry.id }
                            ?: error("گردش پیدا نشد.")
                        val allEntries = db.financialLoanEntries().getForLoan(loan.id)
                        val remainingEntries = allEntries.filterNot { it.id == current.id }
                        if (current.entryKind == "draw" && remainingEntries.none { it.entryKind == "draw" }) {
                            allEntries.forEach { row ->
                                val impact = financialLoanAccountImpact(
                                    currentLoan.kind, row.entryKind, row.amountMinor, row.feeMinor, row.extraMinor
                                )
                                db.accounts().adjustBalance(row.accountId, -impact)
                                db.transactions().delete(row.id)
                            }
                            db.financialLoanEntries().deleteForLoan(loan.id)
                            db.financialLoans().delete(loan.id)
                        } else {
                            val afterDelete = FinancialLoanCalculator.calculate(remainingEntries, financeTodayDate())
                            require(afterDelete.unappliedPaymentMinor == 0L) {
                                "با حذف این گردش، مبلغ پرداخت‌شده از کل قرض بیشتر می‌شود."
                            }
                            val impact = financialLoanAccountImpact(
                                currentLoan.kind, current.entryKind, current.amountMinor, current.feeMinor, current.extraMinor
                            )
                            db.accounts().adjustBalance(current.accountId, -impact)
                            db.transactions().delete(current.id)
                            db.financialLoanEntries().delete(current.id)
                            db.financialLoans().setStatus(
                                loan.id, if (afterDelete.remainingMinor == 0L) "cleared" else "open"
                            )
                        }
                    }
                }.onSuccess { editingLoanEntry = null }
                    .onFailure { notice = it.message ?: "حذف گردش ناموفق بود." }
            }
        }
        LoanEntryEditDialog(
            entry = entry,
            loan = loan,
            accounts = accounts,
            onDismiss = { editingLoanEntry = null },
            onSave = { updated ->
                scope.launch {
                    runCatching {
                        db.withTransaction {
                            val currentLoan = db.financialLoans().get(loan.id) ?: error("پرونده پیدا نشد.")
                            val current = db.financialLoanEntries().getForLoan(loan.id).firstOrNull { it.id == entry.id }
                                ?: error("گردش پیدا نشد.")
                            require(updated.amountMinor > 0L && updated.feeMinor >= 0L && updated.extraMinor >= 0L)
                            require(updated.accountId.isNotBlank())
                            require(financeDateMillis(updated.dateValue) != null) { "تاریخ واردشده معتبر نیست." }
                            if (current.entryKind == "draw") {
                                require(updated.dueDate.isBlank() || updated.dueDate >= updated.dateValue) {
                                    "سررسید نمی‌تواند پیش از تاریخ ثبت مبلغ باشد."
                                }
                            }
                            val beforeEntries = db.financialLoanEntries().getForLoan(loan.id)
                            val candidateEntries = beforeEntries.map { if (it.id == current.id) updated else it }
                            val firstDrawDate = candidateEntries.filter { it.entryKind == "draw" }
                                .minOfOrNull { it.dateValue }
                            val firstPaymentDate = candidateEntries.filter { it.entryKind == "payment" }
                                .minOfOrNull { it.dateValue }
                            require(firstDrawDate == null || firstPaymentDate == null || firstPaymentDate >= firstDrawDate) {
                                "تاریخ پرداخت نمی‌تواند پیش از نخستین دریافت قرض باشد."
                            }
                            val candidateBalance = FinancialLoanCalculator.calculate(candidateEntries, financeTodayDate())
                            require(candidateBalance.unappliedPaymentMinor == 0L) {
                                "مجموع پرداخت‌ها نمی‌تواند از کل مبلغ بدهی بیشتر شود."
                            }
                            fun signed(row: FinancialLoanEntryEntity): Long = financialLoanAccountImpact(
                                currentLoan.kind, row.entryKind, row.amountMinor, row.feeMinor, row.extraMinor
                            )
                            val oldSigned = signed(current)
                            val newSigned = signed(updated)
                            db.accounts().adjustBalance(current.accountId, -oldSigned)
                            db.accounts().adjustBalance(updated.accountId, newSigned)
                            db.financialLoanEntries().upsert(updated)
                            val txn = db.transactions().get(current.id)
                            if (txn != null) {
                                db.transactions().upsert(txn.copy(
                                    accountId = updated.accountId,
                                    amountMinor = newSigned,
                                    occurredAtEpochMillis = financeDateMillis(updated.dateValue) ?: txn.occurredAtEpochMillis,
                                    kind = if (newSigned >= 0L) "income" else "expense",
                                    payloadJson = JSONObject(txn.payloadJson)
                                        .put("date", updated.dateValue).put("fee", updated.feeMinor)
                                        .put("extra", updated.extraMinor).toString()
                                ))
                            }
                            val newBalance = FinancialLoanCalculator.calculate(
                                db.financialLoanEntries().getForLoan(loan.id), financeTodayDate()
                            )
                            db.financialLoans().setStatus(loan.id, if (newBalance.remainingMinor == 0L) "cleared" else "open")
                        }
                    }.onSuccess { editingLoanEntry = null }
                        .onFailure { notice = it.message ?: "ویرایش گردش ناموفق بود." }
                }
            },
            onDelete = deleteEntry
        )
    }

    drawLoan?.let { loan ->
        LoanDrawDialog(loan, accounts, onDismiss = { drawLoan = null }) { amount, account, date, due, note, fee, extra ->
            scope.launch {
                runCatching {
                    db.withTransaction {
                        val current = db.financialLoans().get(loan.id) ?: error("پرونده پیدا نشد.")
                        require(account.currencyCode == current.currencyCode)
                        require(financeDateMillis(date) != null) { "تاریخ ثبت مبلغ معتبر نیست." }
                        require(due.isBlank() || (Regex("\\d{4,}-\\d{2}-\\d{2}").matches(due) && due >= date)) {
                            "سررسید نمی‌تواند پیش از تاریخ ثبت مبلغ باشد."
                        }
                        val entryId = UUID.randomUUID().toString()
                        val signed = financialLoanAccountImpact(current.kind, "draw", amount, fee, if (current.kind == "lend") extra else 0L)
                        val now = System.currentTimeMillis()
                        db.financialLoanEntries().upsert(FinancialLoanEntryEntity(entryId, current.id, "draw",
                            amount, account.id, date, due, feeMinor = fee,
                            extraMinor = if (current.kind == "lend") extra else 0L, note = note, createdAt = now))
                        db.transactions().upsert(TransactionEntity(entryId, account.id,
                            (if (current.kind == "lend") "قرض بیشتر به " else "دریافت قرض بیشتر از ") + current.person,
                            signed, financeDateMillis(date) ?: now, if (signed > 0) "income" else "expense",
                            JSONObject().put("loanId", current.id).put("entryKind", "draw").put("date", date).toString()))
                        db.accounts().adjustBalance(account.id, signed)
                        db.financialLoans().upsert(current.copy(accountId = account.id))
                    }
                }.onSuccess { drawLoan = null }.onFailure { notice = it.message ?: "ثبت مبلغ جدید ناموفق بود." }
            }
        }
    }

    paymentLoan?.let { loan ->
        val balance = loanBalancesById[loan.id]
        val remaining = loanLeft(loan.id)
        val suggested = balance?.let {
            (it.overdueAmountMinor.takeIf { amount -> amount > 0L } ?: it.nextDueAmountMinor.takeIf { amount -> amount > 0L }
                ?: remaining).coerceAtMost(remaining)
        } ?: remaining
        LoanPayment(loan, remaining, suggested, accounts, onDismiss = { paymentLoan = null }) { amount, account, date, note, fee, extra ->
            scope.launch {
                runCatching {
                    db.withTransaction {
                        val current = db.financialLoans().get(loan.id) ?: error("پرونده پیدا نشد.")
                        val liveEntries = db.financialLoanEntries().getForLoan(current.id)
                        val liveBalance = FinancialLoanCalculator.calculate(liveEntries, financeTodayDate())
                        val liveRemaining = liveBalance.remainingMinor
                        require(current.status == "open" && amount in 1..liveRemaining) {
                            "مبلغ پرداخت نمی‌تواند از مانده واقعی پرونده بیشتر باشد."
                        }
                        require(financeDateMillis(date) != null) { "تاریخ پرداخت معتبر نیست." }
                        require(account.currencyCode == current.currencyCode)
                        val txnId = UUID.randomUUID().toString()
                        val appliedFee = if (current.kind == "borrow") fee else 0L
                        val appliedExtra = if (current.kind == "lend") extra else 0L
                        val signed = financialLoanAccountImpact(current.kind, "payment", amount, appliedFee, appliedExtra)
                        db.financialLoanEntries().upsert(FinancialLoanEntryEntity(txnId, current.id, "payment",
                            amount, account.id, date, feeMinor = appliedFee, extraMinor = appliedExtra, note = note))
                        db.transactions().upsert(TransactionEntity(txnId, account.id,
                            (if (current.kind == "lend") "دریافت از " else "بازپرداخت به ") + current.person,
                            signed, financeDateMillis(date) ?: System.currentTimeMillis(), if (signed > 0) "income" else "expense",
                            JSONObject().put("loanId", current.id).put("entryKind", "payment").put("date", date).toString()))
                        db.accounts().adjustBalance(account.id, signed)
                        if (amount == liveRemaining) db.financialLoans().setStatus(current.id, "cleared")
                    }
                }.onSuccess { paymentLoan = null }.onFailure { notice = it.message ?: "ثبت پرداخت ناموفق بود." }
            }
        }
    }
    notice?.let { AlertDialog(onDismissRequest = { notice = null }, title = { Text("پیام") },
        text = { Text(it) }, confirmButton = { TextButton(onClick = { notice = null }) { Text("باشه") } }) }
}

internal fun financeInstallmentDate(start: String, index: Int, intervalDays: Int): String {
    if (index == 0) return start
    if (intervalDays == 0) return financeNextMonth(start, index)
    val millis = financeDateMillis(start) ?: return start
    val calendar = Calendar.getInstance(ULocale("en_US@calendar=persian"))
    calendar.timeInMillis = millis
    calendar.add(Calendar.DAY_OF_MONTH, index * intervalDays)
    val formatter = SimpleDateFormat("yyyy-MM-dd", ULocale("en_US@calendar=persian"))
    return formatter.format(calendar.time)
}

private fun currencyTotals(rows: List<Pair<String, Long>>): String = rows.groupBy { it.first }
    .map { (currency, values) -> formatAmount(values.sumOf { it.second }) + " " + if (currency == "IRR") "ریال" else currency }
    .joinToString(" / ").ifBlank { "۰" }
@Composable
private fun FinanceSummary(title: String, amount: String, modifier: Modifier, color: androidx.compose.ui.graphics.Color) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(12.dp)) {
            Text(title, color = color, style = MaterialTheme.typography.labelMedium)
            Text(amount, color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }
    }
}
@Composable
private fun FinanceEmpty(label: String) {
    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable
private fun InstallmentPlanCard(
    rows: List<FinancialCommitmentEntity>,
    payments: List<FinancialCommitmentPaymentEntity>,
    allocations: List<FinancialCommitmentPaymentAllocationEntity>,
    advances: List<FinancialCommitmentPlanAdvanceEntity>,
    lateFees: Map<String, Long>,
    onClick: () -> Unit,
    onBatchPayment: () -> Unit,
    onReschedule: () -> Unit
) {
    val first = rows.first()
    val open = rows.filter { it.status == "open" }
    val paid = rows.filter { it.status == "done" }
    val paidByInstallment = rows.associate { row ->
        val recorded = payments.filter { it.commitmentId == row.id }.sumOf { it.amountMinor } +
            allocations.filter { it.commitmentId == row.id }.sumOf { it.amountMinor }
        row.id to if (row.status == "done") maxOf(recorded, row.amountMinor) else recorded
    }
    val advanceAmount = advances.firstOrNull { it.groupId == first.groupId }?.amountMinor ?: 0L
    val remaining = rows.sumOf { (it.amountMinor + (lateFees[it.id] ?: 0L) -
        (paidByInstallment[it.id] ?: if (it.status == "done") it.amountMinor else 0L)).coerceAtLeast(0L) }
    val total = Math.addExact(rows.sumOf { it.amountMinor + (lateFees[it.id] ?: 0L) }, advanceAmount)
    val paidAmount = (total - remaining).coerceAtLeast(0L)
    val next = open.minByOrNull { financeDateMillis(it.dueDate) ?: Long.MAX_VALUE }
    Surface(
        Modifier.width(238.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(first.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(first.person.ifBlank { "بدون طرف حساب" }, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("مانده: " + formatAmount(remaining) + " " + if (first.currencyCode == "IRR") "ریال" else if (first.currencyCode == "IRT") "تومان" else first.currencyCode,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("کل برنامه: " + formatAmount(total) + " · پرداخت‌شده: " + formatAmount(paidAmount),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            advances.firstOrNull { it.groupId == first.groupId }?.let { advance ->
                Text("پیش‌پرداخت: ${formatAmount(advance.amountMinor)}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            LinearProgressIndicator(
                progress = if (total <= 0L) 0f else (paidAmount.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f),
                modifier = Modifier.fillMaxWidth()
            )
            Text("${paid.size} قسط تسویه‌شده از ${rows.size} · ${formatAmount(paidAmount)} پرداخت‌شده",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(next?.let { "سررسید بعدی: ${financeDateLabel(it.dueDate)}" } ?: "همه اقساط تسویه شده‌اند",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            if (open.isNotEmpty()) {
                OutlinedButton(onClick = onBatchPayment, modifier = Modifier.fillMaxWidth()) {
                    Text("ثبت پرداخت چندقسطی")
                }
                TextButton(onClick = onReschedule, modifier = Modifier.fillMaxWidth()) {
                    Text("تغییر تعداد اقساط")
                }
            }
        }
    }
}

@Composable
private fun CommitmentCard(item: FinancialCommitmentEntity, today: String, paidMinor: Long = 0L, lateFeeMinor: Long = 0L, onClick: () -> Unit) {
    val totalDue = item.amountMinor + lateFeeMinor
    val partial = item.kind == "installment" && paidMinor > 0L && paidMinor < totalDue
    val late = item.status == "open" && (if (item.kind == "installment") installmentIsOverdue(item, today) else financeIsOverdue(item.dueDate, today))
    Surface(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(15.dp),
        color = MaterialTheme.colorScheme.surface, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (item.kind == "check") Icons.Outlined.ReceiptLong else Icons.Outlined.Event, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, fontWeight = FontWeight.SemiBold)
                Text(listOf(item.person, if (item.part > 0) "قسط " + item.part + " از " + item.parts else "",
                    financeDateLabel(item.dueDate), item.checkNumber, item.bankName).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(when {
                    item.status == "done" -> "تسویه‌شده"
                    item.status == "returned" -> "برگشت‌خورده"
                    item.status == "cancelled" -> "لغوشده"
                    late -> if (partial) "معوق · پرداخت ناقص" else "سررسید گذشته"
                    partial -> "پرداخت ناقص"
                    else -> "پرداخت‌نشده"
                },
                    color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                    style = MaterialTheme.typography.labelSmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatAmount((totalDue - paidMinor).coerceAtLeast(0L)), fontWeight = FontWeight.Bold)
                if (lateFeeMinor > 0L) Text("جریمه: ${formatAmount(lateFeeMinor)}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error)
                if (paidMinor > 0L) Text("پرداخت‌شده: ${formatAmount(paidMinor)}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (item.direction == "pay") "پرداخت" else "دریافت", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
@Composable
private fun PaidInstallmentCard(
    item: FinancialCommitmentEntity,
    paidMinor: Long,
    onClick: () -> Unit
) {
    Surface(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Event, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.title, fontWeight = FontWeight.SemiBold)
                Text(
                    listOf(
                        item.person,
                        if (item.part > 0) "قسط ${item.part} از ${item.parts}" else "",
                        "پرداخت در ${financeDateLabel(item.settledAt.ifBlank { item.dueDate })}"
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatAmount(paidMinor), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("تسویه‌شده", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun LoanCard(loan: FinancialLoanEntity, remaining: Long, count: Int, overdue: Boolean, partiallyPaid: Boolean, onClick: () -> Unit) {
    Surface(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(15.dp),
        color = MaterialTheme.colorScheme.surface, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.SwapHoriz, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(loan.person, fontWeight = FontWeight.SemiBold)
                Text((if (loan.kind == "lend") "طلب از " else "بدهی به ") + loan.person + " · " + count + " رویداد",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatAmount(remaining), fontWeight = FontWeight.Bold)
                Text(when {
                    loan.status == "writeoff" -> "بخشوده‌شده"
                    loan.status == "cleared" || remaining == 0L -> "تسویه‌شده"
                    overdue -> "معوق"
                    partiallyPaid -> "نیمه‌پرداخت‌شده"
                    else -> "باز"
                }, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
@Composable
private fun CommitmentEditor(initial: FinancialCommitmentEntity?, kind: String, onDismiss: () -> Unit,
    onSave: (String, String, String, Long, String, String, Int, String, Int, String, String, String) -> Unit) {
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var direction by remember(initial) { mutableStateOf(initial?.direction ?: "pay") }
    var person by remember(initial) { mutableStateOf(initial?.person.orEmpty()) }
    var amount by remember(initial) { mutableStateOf(initial?.amountMinor?.toString().orEmpty()) }
    var currency by remember(initial) { mutableStateOf(initial?.currencyCode ?: "IRR") }
    var due by remember(initial) { mutableStateOf(initial?.dueDate ?: financeTodayDate()) }
    var count by remember(initial) { mutableStateOf((initial?.parts ?: 12).toString()) }
    var amountMode by remember(initial) { mutableStateOf("total") }
    var frequencyDays by remember(initial) { mutableIntStateOf(0) }
    var checkNo by remember(initial) { mutableStateOf(initial?.checkNumber.orEmpty()) }
    var bank by remember(initial) { mutableStateOf(initial?.bankName.orEmpty()) }
    var note by remember(initial) { mutableStateOf(initial?.note.orEmpty()) }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (kind == "check") "ثبت چک" else "برنامه اقساط") },
        text = { Column(Modifier.heightIn(max = 500.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row { FilterChip(direction == "pay", { direction = "pay" }, label = { Text("پرداختنی") }); Spacer(Modifier.width(8.dp)); FilterChip(direction == "receive", { direction = "receive" }, label = { Text("دریافتنی") }) }
            OutlinedTextField(title, { title = it }, label = { Text("عنوان") }, singleLine = true)
            OutlinedTextField(person, { person = it }, label = { Text("طرف حساب") }, singleLine = true)
            AmountField(value = amount, onValueChange = { amount = it }, label = "مبلغ", currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
            OutlinedTextField(currency, { currency = it.uppercase().take(8) }, label = { Text("واحد پول") }, singleLine = true)
            OutlinedTextField(due, { due = it.take(10) }, label = { Text("سررسید (سال-ماه-روز شمسی)") }, singleLine = true)
            if (kind == "installment" && initial == null) {
                Text("مبلغ واردشده مربوط به چیست؟", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(amountMode == "total", { amountMode = "total" }, label = { Text("کل قرارداد") })
                    FilterChip(amountMode == "each", { amountMode = "each" }, label = { Text("مبلغ هر قسط") })
                }
                OutlinedTextField(count, { count = it.filter(Char::isDigit).take(3) }, label = { Text("تعداد اقساط") }, singleLine = true)
                Text("فاصله پرداخت", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(frequencyDays == 7, { frequencyDays = 7 }, label = { Text("هفتگی") })
                    FilterChip(frequencyDays == 14, { frequencyDays = 14 }, label = { Text("دو هفته") })
                    FilterChip(frequencyDays == 0, { frequencyDays = 0 }, label = { Text("ماهانه") })
                }
                val parsedAmount = amount.financeLatinDigits().toLongOrNull() ?: 0L
                val parsedCount = count.financeLatinDigits().toIntOrNull() ?: 0
                if (parsedAmount > 0 && parsedCount in 1..360) {
                    val total = if (amountMode == "total") parsedAmount else parsedAmount * parsedCount
                    val each = if (amountMode == "total") parsedAmount / parsedCount else parsedAmount
                    Text("مبلغ کل برنامه: " + formatAmount(total) + " · مبلغ پایه هر قسط: " + formatAmount(each),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (kind == "check") {
                OutlinedTextField(checkNo, { checkNo = it }, label = { Text("شماره چک") }, singleLine = true)
                OutlinedTextField(bank, { bank = it }, label = { Text("بانک") }, singleLine = true)
            }
            OutlinedTextField(note, { note = it }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else "$note ${recognized.trim()}" }) }, label = { Text("توضیحات") }, minLines = 2)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { TextButton(onClick = {
            val n = amount.financeLatinDigits().toLongOrNull()
            val parts = count.financeLatinDigits().toIntOrNull() ?: 0
            when {
                title.isBlank() -> error = "عنوان را وارد کن."
                n == null || n <= 0 -> error = "مبلغ معتبر وارد کن."
                currency.isBlank() -> error = "واحد پول را وارد کن."
                !Regex("\\d{4,}-\\d{2}-\\d{2}").matches(due.financeLatinDigits()) -> error = "تاریخ را به شکل سال-ماه-روز وارد کن."
                kind == "installment" && initial == null && parts !in 1..360 -> error = "تعداد اقساط باید بین ۱ تا ۳۶۰ باشد."
                kind == "installment" && initial == null && amountMode == "total" && n < parts.toLong() -> error = "مبلغ کل باید حداقل به اندازه تعداد اقساط باشد."
                kind == "installment" && initial == null && amountMode == "each" && n > Long.MAX_VALUE / parts.coerceAtLeast(1) -> error = "مبلغ کل برنامه بیش از حد مجاز است."
                else -> onSave(title.trim(), direction, person.trim(), n, currency, due.financeLatinDigits(), if (parts == 0) 1 else parts,
                    amountMode, frequencyDays, checkNo.trim(), bank.trim(), note.trim())
            }
        }) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommitmentActions(item: FinancialCommitmentEntity, paidMinor: Long,
    payments: List<FinancialCommitmentPaymentEntity>,
    planAdvance: FinancialCommitmentPlanAdvanceEntity?,
    lateFeeMinor: Long,
    batchAllocations: List<FinancialCommitmentPaymentAllocationEntity>,
    allPaymentAllocations: List<FinancialCommitmentPaymentAllocationEntity>,
    batchPayments: List<FinancialCommitmentBatchPaymentEntity>,
    onEditBatchPayment: (String) -> Unit,
    onDeleteBatchPayment: (String) -> Unit,
    onDismiss: () -> Unit, onSettle: () -> Unit,
    onReturn: () -> Unit, onReopen: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit,
    onEditPayment: (FinancialCommitmentPaymentEntity) -> Unit,
    onDeletePayment: (FinancialCommitmentPaymentEntity) -> Unit) {
    var confirmDelete by remember(item.id) { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(formatAmount(item.amountMinor) + " " + if (item.currencyCode == "IRR") "ریال" else if (item.currencyCode == "IRT") "تومان" else item.currencyCode,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            FinanceDetailLine("نوع", if (item.kind == "check") if (item.direction == "pay") "چک صادرشده" else "چک دریافتی" else if (item.direction == "pay") "قسط پرداختنی" else "قسط دریافتنی")
            FinanceDetailLine("سررسید", financeDateLabel(item.dueDate))
            if (item.kind == "installment") {
                val schedulePayload = JSONObject(item.payloadJson)
                val schedulePattern = schedulePayload.optString("schedulePattern", "equal")
                planAdvance?.let { FinanceDetailLine("پیش‌پرداخت قرارداد", formatAmount(it.amountMinor)) }
                FinanceDetailLine("روش قسط‌بندی", when (schedulePattern) {
                    "increasing" -> "افزایشی"
                    "decreasing" -> "کاهشی"
                    "custom" -> "نامنظم"
                    "balloon" -> "قسط نهایی متفاوت"
                    "annuity" -> "اقساط مساوی با سود مانده"
                    "stepped" -> "اقساط پلکانی"
                    else -> "مساوی"
                })
                val principalPart = schedulePayload.optLong("principalMinor", item.amountMinor)
                val interestPart = schedulePayload.optLong("interestMinor", 0L)
                FinanceDetailLine("اصل قسط", formatAmount(principalPart))
                if (interestPart > 0L) FinanceDetailLine(
                    if (schedulePattern == "stepped") "مبلغ افزوده قسط" else "سود قسط",
                    formatAmount(interestPart)
                )
                FinanceDetailLine("پرداخت‌شده", formatAmount(paidMinor))
                if (lateFeeMinor > 0L) FinanceDetailLine("جریمه دیرکرد", formatAmount(lateFeeMinor))
                FinanceDetailLine("مانده قسط با جریمه", formatAmount((item.amountMinor + lateFeeMinor - paidMinor).coerceAtLeast(0L)))
                if (payments.isNotEmpty() || batchAllocations.isNotEmpty()) {
                    Text("تاریخچه پرداخت", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    payments.forEach { payment ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(formatAmount(payment.amountMinor), fontWeight = FontWeight.SemiBold)
                                Text(financeDateLabel(payment.dateValue), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (payment.note.isNotBlank()) Text(payment.note, style = MaterialTheme.typography.labelSmall)
                            }
                            Row {
                                TextButton(onClick = { onEditPayment(payment) }) { Text("ویرایش") }
                                TextButton(onClick = { onDeletePayment(payment) }) { Text("حذف") }
                            }
                        }
                    }
                    batchAllocations.forEach { allocation ->
                        val batch = batchPayments.firstOrNull { it.id == allocation.paymentId } ?: return@forEach
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("پرداخت چندقسطی · سهم این قسط: ${formatAmount(allocation.amountMinor)}", fontWeight = FontWeight.SemiBold)
                                Text(financeDateLabel(batch.dateValue), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (batch.note.isNotBlank()) Text(batch.note, style = MaterialTheme.typography.labelSmall)
                                val allocatedTotal = allPaymentAllocations.filter { it.paymentId == batch.id }.sumOf { it.amountMinor }
                                val credit = (batch.amountMinor - allocatedTotal).coerceAtLeast(0L)
                                if (credit > 0L) Text("اعتبار باقی‌مانده: ${formatAmount(credit)}",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            Row {
                                TextButton(onClick = { onEditBatchPayment(batch.id) }) { Text("ویرایش") }
                                TextButton(onClick = { onDeleteBatchPayment(batch.id) }) { Text("حذف") }
                            }
                        }
                    }
                }
            }
            if (item.person.isNotBlank()) FinanceDetailLine("طرف حساب", item.person)
            if (item.checkNumber.isNotBlank()) FinanceDetailLine("شماره چک", item.checkNumber)
            if (item.bankName.isNotBlank()) FinanceDetailLine("بانک", item.bankName)
            if (item.note.isNotBlank()) FinanceDetailLine("توضیحات", item.note)
            val partial = item.kind == "installment" && paidMinor > 0L && paidMinor < item.amountMinor + lateFeeMinor
            FinanceDetailLine("وضعیت", when {
                item.status == "done" -> "تسویه‌شده"
                item.status == "returned" -> "برگشت‌خورده"
                item.status == "cancelled" -> "لغوشده"
                (if (item.kind == "installment") installmentIsOverdue(item, financeTodayDate()) else financeIsOverdue(item.dueDate)) -> if (partial) "معوق · پرداخت ناقص" else "سررسید گذشته"
                partial -> "پرداخت ناقص"
                else -> "پرداخت‌نشده"
            })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.status == "open" && item.kind == "check" && item.direction == "receive") {
                    OutlinedButton(onClick = onReturn, modifier = Modifier.weight(1f)) { Text("برگشت چک") }
                }
                if (item.status == "open") Button(onClick = onSettle, modifier = Modifier.weight(1f)) {
                    Text(if (item.direction == "pay") "ثبت پرداخت" else "ثبت وصول")
                }
                if (item.status == "returned") Button(onClick = onReopen, modifier = Modifier.weight(1f)) { Text("بازگشایی") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.status == "open") OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("ویرایش") }
                if (item.status == "open" || item.status == "returned") OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.weight(1f)) { Text("حذف") }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("حذف مورد مالی؟") },
        text = { Text("این مورد از فهرست اقساط و چک‌ها حذف خواهد شد.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("حذف") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("انصراف") } }
    )
}
@Composable
private fun CommitmentPaymentDialog(item: FinancialCommitmentEntity, accounts: List<AccountEntity>, remainingMinor: Long,
    initialPayment: FinancialCommitmentPaymentEntity? = null,
    onDismiss: () -> Unit, onConfirm: (AccountEntity, Long, String, String) -> Unit) {
    var accountId by remember(item.id, initialPayment?.id) { mutableStateOf(initialPayment?.accountId ?: accounts.firstOrNull { it.currencyCode == item.currencyCode }?.id.orEmpty()) }
    var amount by remember(item.id, remainingMinor, initialPayment?.id) { mutableStateOf((initialPayment?.amountMinor ?: remainingMinor).toString()) }
    var date by remember(item.id, initialPayment?.id) { mutableStateOf(initialPayment?.dateValue ?: financeTodayDate()) }
    var note by remember(item.id, initialPayment?.id) { mutableStateOf(initialPayment?.note.orEmpty()) }
    var expanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val matching = accounts.filter { it.currencyCode == item.currencyCode }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (initialPayment == null) "ثبت پرداخت قسط" else "ویرایش پرداخت قسط") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.title + " · مانده " + formatAmount(remainingMinor))
            AmountField(value = amount, onValueChange = { amount = it; error = "" },
                label = "مبلغ این پرداخت", currency = if (item.currencyCode == "IRR") "ریال" else if (item.currencyCode == "IRT") "تومان" else item.currencyCode)
            JalaliDatePickerField(date, { date = it; error = "" }, "تاریخ پرداخت (شمسی)")
            OutlinedTextField(note, { note = it }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else "$note ${recognized.trim()}" }) }, label = { Text("توضیحات (اختیاری)") }, singleLine = true)
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(matching.firstOrNull { it.id == accountId }?.name ?: "انتخاب حساب")
                }
                DropdownMenu(expanded, { expanded = false }) {
                    matching.forEach { a -> DropdownMenuItem(text = { Text(a.name) }, onClick = { accountId = a.id; expanded = false }) }
                }
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { TextButton(onClick = {
            val parsed = amount.financeLatinDigits().toLongOrNull()
            val account = matching.firstOrNull { it.id == accountId }
            when {
                parsed == null || parsed <= 0L -> error = "مبلغ پرداخت معتبر نیست."
                parsed > remainingMinor -> error = "مبلغ پرداخت از مانده قسط بیشتر است."
                financeDateMillis(date) == null -> error = "تاریخ پرداخت معتبر نیست."
                account == null -> error = "حساب را انتخاب کن."
                else -> onConfirm(account, parsed, date.financeLatinDigits(), note.trim())
            }
        }) { Text(if (initialPayment == null) "ثبت پرداخت" else "ذخیره تغییرات") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun RescheduleInstallmentPlanDialog(
    currentCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, String) -> Unit
) {
    var count by remember(currentCount) { mutableStateOf(currentCount.toString()) }
    var firstDueDate by remember(currentCount) { mutableStateOf(financeTodayDate()) }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تغییر تعداد اقساط") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                JalaliDatePickerField(firstDueDate, { firstDueDate = it; error = "" }, "تاریخ اولین قسط جدید")
                OutlinedTextField(
                    value = count,
                    onValueChange = { count = it.financeLatinDigits().filter(Char::isDigit).take(3); error = "" },
                    label = { Text("تعداد جدید اقساط") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "اقساط تسویه‌شده و پرداخت‌های قبلی حفظ می‌شوند. فقط مانده اقساط باز به‌صورت مساوی بین تعداد جدید تقسیم می‌شود؛ سود یا جریمه تازه‌ای محاسبه نمی‌شود.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = count.toIntOrNull()
                if (parsed == null || parsed !in 1..360) error = "تعداد اقساط باید بین ۱ تا ۳۶۰ باشد."
                else if (financeDateMillis(firstDueDate) == null || firstDueDate.financeLatinDigits() < financeTodayDate().financeLatinDigits())
                    error = "تاریخ اولین قسط جدید باید امروز یا بعد از آن باشد."
                else onConfirm(parsed, firstDueDate)
            }) { Text("بازقسط‌بندی") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}

@Composable
private fun BatchInstallmentPaymentDialog(
    rows: List<FinancialCommitmentEntity>,
    accounts: List<AccountEntity>,
    payments: List<FinancialCommitmentPaymentEntity>,
    allocations: List<FinancialCommitmentPaymentAllocationEntity>,
    initialPayment: FinancialCommitmentBatchPaymentEntity? = null,
    initialAllocations: List<FinancialCommitmentPaymentAllocationEntity> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (AccountEntity, Long, String, String, InstallmentPaymentAllocationPolicy, List<InstallmentPaymentAllocation>?, Boolean) -> Unit
) {
    val currency = rows.firstOrNull()?.currencyCode ?: "IRR"
    val matchingAccounts = accounts.filter { it.currencyCode == currency }
    val targets = rows.map { row ->
        val paid = payments.filter { it.commitmentId == row.id }.sumOf { it.amountMinor } +
            allocations.filter { it.commitmentId == row.id && it.paymentId != initialPayment?.id }.sumOf { it.amountMinor }
        val targetDate = if (row.status == "done" && initialPayment != null)
            row.settledAt.ifBlank { financeTodayDate() } else financeTodayDate()
        val eligibleTotal = if (row.status == "done" && initialAllocations.none { it.commitmentId == row.id }) 0L
            else installmentTotalDueMinor(row, targetDate, includeSettled = initialPayment != null)
        InstallmentPaymentTarget(row.id, row.part, row.dueDate, (eligibleTotal - paid).coerceAtLeast(0L))
    }
    val totalRemaining = targets.sumOf { it.remainingMinor }
    val defaultAmount = targets.filter { it.remainingMinor > 0L }
        .sortedWith(compareBy<InstallmentPaymentTarget> { it.dueDate.isBlank() }.thenBy { it.dueDate }.thenBy { it.part })
        .firstOrNull()?.remainingMinor ?: 0L
    var amount by remember(rows.firstOrNull()?.groupId, initialPayment?.id) { mutableStateOf((initialPayment?.amountMinor ?: defaultAmount).toString()) }
    var accountId by remember(rows.firstOrNull()?.groupId, initialPayment?.id) { mutableStateOf(initialPayment?.accountId ?: matchingAccounts.firstOrNull()?.id.orEmpty()) }
    var date by remember(rows.firstOrNull()?.groupId, initialPayment?.id) { mutableStateOf(initialPayment?.dateValue ?: financeTodayDate()) }
    var note by remember(rows.firstOrNull()?.groupId, initialPayment?.id) { mutableStateOf(initialPayment?.note.orEmpty()) }
    var policy by remember(rows.firstOrNull()?.groupId) { mutableStateOf(InstallmentPaymentAllocationPolicy.OLDEST_DUE_FIRST) }
    var manualMode by remember(rows.firstOrNull()?.groupId, initialPayment?.id) { mutableStateOf(initialPayment != null) }
    var allowCredit by remember(rows.firstOrNull()?.groupId, initialPayment?.id) {
        mutableStateOf(initialPayment != null && initialPayment.amountMinor > initialAllocations.sumOf { it.amountMinor })
    }
    var manualAmounts by remember(rows.firstOrNull()?.groupId, initialPayment?.id) {
        mutableStateOf(rows.sortedBy { it.part }.joinToString(",") { row ->
            initialAllocations.firstOrNull { it.commitmentId == row.id }?.amountMinor?.toString() ?: "0"
        }.takeIf { initialPayment != null }.orEmpty())
    }
    var expanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val parsedAmount = amount.financeLatinDigits().toLongOrNull()
    val manualValues = manualAmounts.split(',', '،', ';', '؛').map { it.trim().financeLatinDigits().toLongOrNull() }
    val manualAllocationRows = if (manualValues.size == rows.size && manualValues.all { it != null && it >= 0L }) {
        rows.sortedBy { it.part }.zip(manualValues.map { it ?: 0L })
            .filter { (_, value) -> value > 0L }
            .map { (row, value) -> InstallmentPaymentAllocation(row.id, value) }
    } else null
    val preview = parsedAmount?.takeIf { it > 0L }?.let { amountValue ->
        runCatching {
            if (manualMode) {
                val valid = validateManualInstallmentAllocations(
                    amountValue, targets, manualAllocationRows.orEmpty(), allowUnallocated = allowCredit
                )
                InstallmentPaymentAllocationResult(valid, amountValue - valid.sumOf { it.amountMinor })
            } else allocateInstallmentPayment(amountValue, targets, policy)
        }.getOrNull()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialPayment == null) "پرداخت چند قسط با یک تراکنش" else "ویرایش پرداخت چندقسطی") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("مانده کل برنامه: ${formatAmount(totalRemaining)}")
                AmountField(
                    value = amount,
                    onValueChange = { amount = it; error = "" },
                    label = "مبلغ پرداخت",
                    currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency
                )
                Text("روش تخصیص", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    FilterChip(
                        selected = policy == InstallmentPaymentAllocationPolicy.OLDEST_DUE_FIRST && !manualMode,
                        onClick = { manualMode = false; policy = InstallmentPaymentAllocationPolicy.OLDEST_DUE_FIRST },
                        label = { Text("قدیمی‌ترین سررسید") }
                    )
                    FilterChip(
                        selected = policy == InstallmentPaymentAllocationPolicy.INSTALLMENT_ORDER && !manualMode,
                        onClick = { manualMode = false; policy = InstallmentPaymentAllocationPolicy.INSTALLMENT_ORDER },
                        label = { Text("ترتیب اقساط") }
                    )
                    FilterChip(selected = manualMode, onClick = { manualMode = true }, label = { Text("انتخاب دستی") })
                }
                if (manualMode) {
                    OutlinedTextField(
                        value = manualAmounts,
                        onValueChange = { manualAmounts = it; error = "" },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("سهم هر قسط به ترتیب شماره، با ویرگول") },
                        supportingText = { Text("برای قسط تسویه‌شده عدد صفر بنویس. جمع سهم‌ها باید برابر مبلغ پرداخت باشد.") },
                        minLines = 2
                    )
                }
                if (preview != null) {
                    Text("تخصیص این پرداخت", style = MaterialTheme.typography.labelLarge)
                    preview.allocations.forEach { allocation ->
                        val row = rows.firstOrNull { it.id == allocation.commitmentId }
                        if (row != null) Text("قسط ${row.part}: ${formatAmount(allocation.amountMinor)}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (preview.unallocatedMinor > 0L) Text("اعتبار باقی‌مانده: ${formatAmount(preview.unallocatedMinor)}", color = MaterialTheme.colorScheme.primary)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowCredit, onCheckedChange = { allowCredit = it; error = "" })
                    Text("نگهداری مبلغ مازاد به‌عنوان اعتبار برای اقساط آینده")
                }
                JalaliDatePickerField(date, { date = it; error = "" }, "تاریخ پرداخت (شمسی)")
                OutlinedTextField(note, { note = it }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else "$note ${recognized.trim()}" }) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("توضیحات (اختیاری)") }, singleLine = true)
                Box {
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(matchingAccounts.firstOrNull { it.id == accountId }?.name ?: "انتخاب حساب")
                    }
                    DropdownMenu(expanded, { expanded = false }) {
                        matchingAccounts.forEach { account ->
                            DropdownMenuItem(text = { Text(account.name) }, onClick = { accountId = account.id; expanded = false })
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = amount.financeLatinDigits().toLongOrNull()
                val account = matchingAccounts.firstOrNull { it.id == accountId }
                when {
                    parsed == null || parsed <= 0L -> error = "مبلغ پرداخت معتبر نیست."
                    parsed > totalRemaining && !allowCredit -> error = "مبلغ پرداخت از مجموع مانده اقساط بیشتر است."
                    financeDateMillis(date) == null -> error = "تاریخ پرداخت معتبر نیست."
                    account == null -> error = "حساب را انتخاب کن."
                    preview == null || (preview.unallocatedMinor > 0L && !allowCredit) -> error = "تخصیص مبلغ به اقساط کامل نیست."
                    else -> onConfirm(account, parsed, date.financeLatinDigits(), note.trim(), policy,
                        if (manualMode) manualAllocationRows else null, allowCredit)
                }
            }) { Text(if (initialPayment == null) "ثبت پرداخت" else "ذخیره تغییرات") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}

@Composable
private fun AccountSettlement(item: FinancialCommitmentEntity, accounts: List<AccountEntity>, onDismiss: () -> Unit,
    onConfirm: (AccountEntity) -> Unit) {
    var accountId by remember { mutableStateOf(accounts.firstOrNull { it.currencyCode == item.currencyCode }?.id.orEmpty()) }
    var expanded by remember { mutableStateOf(false) }
    val matching = accounts.filter { it.currencyCode == item.currencyCode }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (item.direction == "pay") "ثبت پرداخت" else "ثبت دریافت") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.title + " · " + formatAmount(item.amountMinor))
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(matching.firstOrNull { it.id == accountId }?.name ?: "انتخاب حساب") }
                DropdownMenu(expanded, { expanded = false }) {
                    matching.forEach { a -> DropdownMenuItem(text = { Text(a.name) }, onClick = { accountId = a.id; expanded = false }) }
                }
            }
        } },
        confirmButton = { TextButton(enabled = matching.any { it.id == accountId }, onClick = { matching.firstOrNull { it.id == accountId }?.let(onConfirm) }) { Text("ثبت در تراکنش‌ها") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}
@Composable
private fun LoanCreateDialog(kind: String, accounts: List<AccountEntity>, onDismiss: () -> Unit,
    onSave: (String, Long, AccountEntity, String, String) -> Unit) {
    var person by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf(accounts.firstOrNull()?.id.orEmpty()) }
    var date by remember { mutableStateOf(financeTodayDate()) }
    var due by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (kind == "lend") "ثبت طلب" else "ثبت بدهی") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedTextField(person, { person = it }, label = { Text("طرف حساب") }, singleLine = true)
            AmountField(value = amount, onValueChange = { amount = it }, label = "مبلغ", currency = accounts.firstOrNull { it.id == accountId }?.currencyCode ?: "ریال")
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(accounts.firstOrNull { it.id == accountId }?.name ?: "انتخاب حساب") }
                DropdownMenu(expanded, { expanded = false }) { accounts.forEach { a -> DropdownMenuItem(text = { Text(a.name) }, onClick = { accountId = a.id; expanded = false }) } }
            }
            OutlinedTextField(due, { due = it.take(10) }, label = { Text("سررسید (شمسی)") }, singleLine = true)
            OutlinedTextField(note, { note = it }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else "$note ${recognized.trim()}" }) }, label = { Text("توضیحات") })
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { TextButton(onClick = {
            val n = amount.toLongOrNull()
            val account = accounts.firstOrNull { it.id == accountId }
            when { person.isBlank() -> error = "نام طرف حساب را وارد کن."; n == null || n <= 0 -> error = "مبلغ معتبر وارد کن."; account == null -> error = "حساب را انتخاب کن."; else -> onSave(person.trim(), n, account, due.financeLatinDigits(), note.trim()) }
        }) { Text("ثبت") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoanActions(loan: FinancialLoanEntity, entries: List<FinancialLoanEntryEntity>, remaining: Long,
    onDismiss: () -> Unit, onPayment: () -> Unit, onAddDraw: () -> Unit, onWriteOff: () -> Unit,
    onReopen: () -> Unit, onEntryEdit: (FinancialLoanEntryEntity) -> Unit,
    onEdit: () -> Unit, onDelete: () -> Unit) {
    val balance = remember(entries) { FinancialLoanCalculator.calculate(entries, financeTodayDate()) }
    val progress = if (balance.totalOwedMinor > 0L)
        ((balance.totalPaidMinor.toDouble() / balance.totalOwedMinor.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    else 100
    var confirmDelete by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text((if (loan.kind == "lend") "طلب از " else "بدهی به ") + loan.person,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(formatAmount(remaining) + " " + if (loan.currencyCode == "IRR") "ریال" else if (loan.currencyCode == "IRT") "تومان" else loan.currencyCode,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            FinanceDetailLine("نوع پرونده", if (loan.kind == "lend") "طلب" else "بدهی")
            FinanceDetailLine("تاریخ ایجاد", financeDateLabel(loan.dateValue))
            FinanceDetailLine("وضعیت", when {
                loan.status == "writeoff" -> "بخشوده‌شده"
                loan.status == "cleared" || remaining == 0L -> "تسویه‌شده"
                balance.overdueAmountMinor > 0L -> "معوق"
                balance.totalPaidMinor > 0L -> "نیمه‌پرداخت‌شده"
                else -> "باز"
            })
            FinanceDetailLine("مجموع مبلغ تعهدشده", formatAmount(balance.totalOwedMinor))
            FinanceDetailLine("مجموع پرداخت‌شده", formatAmount(balance.totalPaidMinor))
            FinanceDetailLine("مانده سررسیدگذشته", formatAmount(balance.overdueAmountMinor))
            FinanceDetailLine("سررسید بعدی", balance.nextDueDate?.let(::financeDateLabel)
                ?: balance.monthlyReminderDate?.let { "یادآوری ماهانه · " + financeDateLabel(it) }
                ?: "سررسید مشخص نشده")
            if (balance.unappliedPaymentMinor > 0L) {
                FinanceDetailLine("اعتبار پرداخت‌شده برای مبالغ بعدی", formatAmount(balance.unappliedPaymentMinor))
            }
            FinanceDetailLine("مبلغ سررسید بعدی", formatAmount(balance.nextDueAmountMinor))
            LinearProgressIndicator(progress = progress / 100f, modifier = Modifier.fillMaxWidth())
            Text("تسویه‌شده: $progress٪", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("گردش پرونده", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            balance.draws.forEach { drawBalance ->
                val entryEditAction = { onEntryEdit(drawBalance.draw) }
                val entry = drawBalance.draw
                Surface(Modifier.fillMaxWidth().clickable { entryEditAction() }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("افزایش مبلغ", fontWeight = FontWeight.Medium)
                                Text(financeDateLabel(entry.dateValue), style = MaterialTheme.typography.labelSmall)
                            }
                            Text(formatAmount(entry.amountMinor), fontWeight = FontWeight.Bold)
                        }
                        if (entry.feeMinor > 0L) FinanceDetailLine("کارمزد", formatAmount(entry.feeMinor))
                        if (entry.extraMinor > 0L) FinanceDetailLine("مبلغ اضافه", formatAmount(entry.extraMinor))
                        FinanceDetailLine("مانده این بخش", formatAmount(drawBalance.remainingMinor))
                        FinanceDetailLine("سررسید", entry.dueDate.ifBlank { "یادآوری ماهانه" })
                        if (entry.note.isNotBlank()) Text(entry.note, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            entries.filter { it.entryKind != "draw" }.sortedBy { financeDateMillis(it.dateValue) ?: Long.MAX_VALUE }.forEach { entry ->
                Surface(Modifier.fillMaxWidth().clickable { onEntryEdit(entry) }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("پرداخت", fontWeight = FontWeight.Medium)
                            Text(financeDateLabel(entry.dateValue), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (entry.feeMinor > 0L) Text("کارمزد: " + formatAmount(entry.feeMinor), style = MaterialTheme.typography.labelSmall)
                            if (entry.extraMinor > 0L) Text("اضافه: " + formatAmount(entry.extraMinor), style = MaterialTheme.typography.labelSmall)
                            if (entry.note.isNotBlank()) Text(entry.note, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(formatAmount(entry.amountMinor), fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (loan.status == "writeoff") {
                Button(onClick = onReopen, modifier = Modifier.fillMaxWidth()) { Text("بازگشایی پرونده") }
            }
            if (remaining > 0 && loan.status == "open") {
                Button(onClick = onPayment, modifier = Modifier.fillMaxWidth()) {
                    Text(if (loan.kind == "lend") "ثبت دریافت" else "بازپرداخت")
                }
                OutlinedButton(onClick = onAddDraw, modifier = Modifier.fillMaxWidth()) { Text("افزودن مبلغ") }
                TextButton(onClick = onWriteOff, modifier = Modifier.fillMaxWidth()) {
                    Text(if (loan.kind == "lend") "صرف‌نظر از طلب" else "بخشودگی بدهی")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("ویرایش پرونده") }
                OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.weight(1f)) { Text("حذف پرونده") }
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("حذف پرونده؟") },
        text = { Text("تمام گردش‌های این پرونده حذف و تغییرات موجودی حساب‌ها برگردانده می‌شود.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("حذف") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("انصراف") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoanEditSheet(loan: FinancialLoanEntity, database: ChobKhatDatabase, onDismiss: () -> Unit,
    onSave: (String, String, String?) -> Unit) {
    var person by remember(loan.id) { mutableStateOf(loan.person) }
    var counterpartyId by remember(loan.id) {
        mutableStateOf(JSONObject(loan.payloadJson).optString("counterpartyId").takeIf { it.isNotBlank() })
    }
    var note by remember(loan.id) { mutableStateOf(loan.note) }
    var error by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("ویرایش پرونده", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(person, { person = it; counterpartyId = null }, modifier = Modifier.fillMaxWidth(), label = { Text("طرف‌حساب") }, singleLine = true)
            CounterpartyPicker(database, counterpartyId, onSelected = { selected ->
                counterpartyId = selected?.id
                if (selected != null) person = selected.name
            })
            OutlinedTextField(note, { note = it }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else "$note ${recognized.trim()}" }) }, modifier = Modifier.fillMaxWidth(), label = { Text("توضیحات") }, minLines = 2)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = {
                if (person.isBlank()) error = "نام طرف‌حساب را وارد کن."
                else onSave(person.trim(), note.trim(), counterpartyId)
            }, modifier = Modifier.fillMaxWidth()) { Text("ذخیره تغییرات") }
        }
    }
}

@Composable
private fun FinanceDetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
@Composable
private fun LoanEntryEditDialog(
    entry: FinancialLoanEntryEntity,
    loan: FinancialLoanEntity,
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onSave: (FinancialLoanEntryEntity) -> Unit,
    onDelete: () -> Unit
) {
    var amount by remember(entry.id) { mutableStateOf(entry.amountMinor.toString()) }
    var date by remember(entry.id) { mutableStateOf(entry.dateValue) }
    var due by remember(entry.id) { mutableStateOf(entry.dueDate) }
    var fee by remember(entry.id) { mutableStateOf(entry.feeMinor.toString()) }
    var extra by remember(entry.id) { mutableStateOf(entry.extraMinor.toString()) }
    var note by remember(entry.id) { mutableStateOf(entry.note) }
    var accountId by remember(entry.id) { mutableStateOf(entry.accountId) }
    var expanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val matching = accounts.filter { it.currencyCode == loan.currencyCode }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (entry.entryKind == "draw") "ویرایش افزایش مبلغ" else "ویرایش پرداخت") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                AmountField(value = amount, onValueChange = { amount = it }, label = "مبلغ", currency = loan.currencyCode)
                Box {
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(matching.firstOrNull { it.id == accountId }?.name ?: "انتخاب حساب")
                    }
                    DropdownMenu(expanded, { expanded = false }) {
                        matching.forEach { account ->
                            DropdownMenuItem(text = { Text(account.name) }, onClick = {
                                accountId = account.id
                                expanded = false
                            })
                        }
                    }
                }
                OutlinedTextField(date, { date = it.take(10); error = "" },
                    label = { Text("تاریخ شمسی") }, singleLine = true)
                if (entry.entryKind == "draw") {
                    OutlinedTextField(due, { due = it.take(10); error = "" },
                        label = { Text("سررسید اختیاری شمسی") }, singleLine = true)
                }
                if (entry.entryKind == "draw" || loan.kind == "borrow") {
                    AmountField(value = fee, onValueChange = { fee = it }, label = if (entry.entryKind == "draw" && loan.kind == "borrow") "هزینه اضافه روی بدهی" else "کارمزد انتقال", currency = loan.currencyCode)
                }
                if (loan.kind == "lend") {
                    AmountField(value = extra, onValueChange = { extra = it },
                        label = if (entry.entryKind == "draw") "مبلغ اضافه توافقی" else "مبلغ اضافه دریافتی",
                        currency = loan.currencyCode)
                }
                OutlinedTextField(note, { note = it }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else "$note ${recognized.trim()}" }) }, label = { Text("توضیحات") })
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = amount.financeLatinDigits().toLongOrNull()
                val f = fee.financeLatinDigits().toLongOrNull()
                val x = extra.financeLatinDigits().toLongOrNull()
                val normalizedDate = date.financeLatinDigits()
                val normalizedDue = due.financeLatinDigits()
                when {
                    n == null || n <= 0L -> error = "مبلغ معتبر وارد کن."
                    f == null || f < 0L || x == null || x < 0L -> error = "کارمزد و مبلغ اضافه معتبر وارد کن."
                    !Regex("\\d{4,}-\\d{2}-\\d{2}").matches(normalizedDate) -> error = "تاریخ معتبر وارد کن."
                    entry.entryKind == "draw" && normalizedDue.isNotBlank() &&
                        (financeDateMillis(normalizedDue) == null || normalizedDue < normalizedDate) ->
                        error = "سررسید معتبر و هم‌زمان یا بعد از تاریخ ثبت وارد کن."
                    matching.none { it.id == accountId } -> error = "حساب را انتخاب کن."
                    else -> onSave(entry.copy(amountMinor = n, dateValue = normalizedDate,
                        dueDate = if (entry.entryKind == "draw") normalizedDue else "",
                        feeMinor = if (entry.entryKind == "payment" && loan.kind == "lend") 0L else f,
                        extraMinor = if (loan.kind == "lend") x else 0L,
                        accountId = accountId, note = note.trim()))
                }
            }) { Text("ذخیره تغییرات") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { confirmDelete = true }) { Text("حذف گردش", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("انصراف") }
            }
        }
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("حذف این گردش؟") },
        text = { Text("اثر این گردش از موجودی حساب و مانده پرونده حذف می‌شود.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("حذف") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("انصراف") } }
    )
}

@Composable
private fun LoanDrawDialog(loan: FinancialLoanEntity, accounts: List<AccountEntity>, onDismiss: () -> Unit,
    onSave: (Long, AccountEntity, String, String, String, Long, Long) -> Unit) {
    var amount by remember { mutableStateOf("") }
    val matching = accounts.filter { it.currencyCode == loan.currencyCode }
    var accountId by remember { mutableStateOf(matching.firstOrNull()?.id.orEmpty()) }
    var date by remember { mutableStateOf(financeTodayDate()) }
    var due by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var fee by remember { mutableStateOf("0") }
    var extra by remember { mutableStateOf("0") }
    var expanded by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("افزودن مبلغ به پرونده") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            AmountField(value = amount, onValueChange = { amount = it }, label = "مبلغ جدید", currency = loan.currencyCode)
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(matching.firstOrNull { it.id == accountId }?.name ?: "انتخاب حساب")
                }
                DropdownMenu(expanded, { expanded = false }) {
                    matching.forEach { a -> DropdownMenuItem(text = { Text(a.name) }, onClick = { accountId = a.id; expanded = false }) }
                }
            }
            OutlinedTextField(date, { date = it.take(10) }, label = { Text("تاریخ ثبت مبلغ شمسی") }, singleLine = true)
            OutlinedTextField(due, { due = it.take(10) }, label = { Text("سررسید اختیاری شمسی") }, singleLine = true)
            AmountField(value = fee, onValueChange = { fee = it }, label = if (loan.kind == "borrow") "هزینه اضافه روی بدهی" else "کارمزد انتقال", currency = loan.currencyCode)
            if (loan.kind == "lend") AmountField(value = extra, onValueChange = { extra = it }, label = "مبلغ اضافه مورد توافق", currency = loan.currencyCode)
            OutlinedTextField(note, { note = it }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else "$note ${recognized.trim()}" }) }, label = { Text("توضیحات") })
        } },
        confirmButton = { TextButton(enabled = (amount.financeLatinDigits().toLongOrNull() ?: 0L) > 0L &&
            (fee.financeLatinDigits().toLongOrNull()?.let { it >= 0L } == true) &&
            (extra.financeLatinDigits().toLongOrNull()?.let { it >= 0L } == true) &&
            matching.any { it.id == accountId }, onClick = {
                val a = matching.firstOrNull { it.id == accountId }
                val n = amount.financeLatinDigits().toLongOrNull()
                val f = fee.financeLatinDigits().toLongOrNull() ?: 0L
                val x = extra.financeLatinDigits().toLongOrNull() ?: 0L
                if (a != null && n != null && n > 0L) onSave(n, a, date.financeLatinDigits(), due.financeLatinDigits(), note, f, x)
            }) { Text("ثبت مبلغ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun LoanPayment(loan: FinancialLoanEntity, remaining: Long, suggestedAmount: Long, accounts: List<AccountEntity>, onDismiss: () -> Unit,
    onSave: (Long, AccountEntity, String, String, Long, Long) -> Unit) {
    var amount by remember(loan.id, suggestedAmount) { mutableStateOf(suggestedAmount.toString()) }
    var accountId by remember { mutableStateOf(accounts.firstOrNull { it.currencyCode == loan.currencyCode }?.id.orEmpty()) }
    var date by remember { mutableStateOf(financeTodayDate()) }
    var note by remember { mutableStateOf("") }
    var fee by remember { mutableStateOf("0") }
    var extra by remember { mutableStateOf("0") }
    var expanded by remember { mutableStateOf(false) }
    val matching = accounts.filter { it.currencyCode == loan.currencyCode }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (loan.kind == "lend") "دریافت از طرف حساب" else "بازپرداخت بدهی") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("مانده: " + formatAmount(remaining))
            AmountField(value = amount, onValueChange = { amount = it }, label = "مبلغ پرداخت", currency = loan.currencyCode)
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(matching.firstOrNull { it.id == accountId }?.name ?: "انتخاب حساب") }
                DropdownMenu(expanded, { expanded = false }) { matching.forEach { a -> DropdownMenuItem(text = { Text(a.name) }, onClick = { accountId = a.id; expanded = false }) } }
            }
            OutlinedTextField(date, { date = it.take(10) }, label = { Text("تاریخ پرداخت شمسی") }, singleLine = true)
            if (loan.kind == "borrow") {
                AmountField(value = fee, onValueChange = { fee = it }, label = "کارمزد انتقال", currency = loan.currencyCode)
            }
            if (loan.kind == "lend") AmountField(value = extra, onValueChange = { extra = it }, label = "مبلغ اضافه دریافتی", currency = loan.currencyCode)
            OutlinedTextField(note, { note = it }, trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else "$note ${recognized.trim()}" }) }, label = { Text("توضیحات") })
        } },
        confirmButton = { TextButton(enabled = (amount.financeLatinDigits().toLongOrNull()?.let { it in 1..remaining } == true) &&
            (fee.financeLatinDigits().toLongOrNull()?.let { it >= 0L } == true) &&
            (extra.financeLatinDigits().toLongOrNull()?.let { it >= 0L } == true) && matching.any { it.id == accountId },
            onClick = {
                val a = matching.firstOrNull { it.id == accountId }
                val n = amount.financeLatinDigits().toLongOrNull()
                val f = fee.financeLatinDigits().toLongOrNull() ?: 0L
                val x = extra.financeLatinDigits().toLongOrNull() ?: 0L
                if (a != null && n != null) onSave(n, a, date.financeLatinDigits(), note, f, x)
            }) { Text("ثبت پرداخت") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}
