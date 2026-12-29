package app.chobkhat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.chobkhat.core.format.formatAmount
import app.chobkhat.core.date.financeLatinDigits
import app.chobkhat.core.date.financeDateMillis
import app.chobkhat.data.local.AccountEntity
import app.chobkhat.data.local.ChobKhatDatabase
import app.chobkhat.data.local.FinancialInstallmentCalculator
import app.chobkhat.data.local.InstallmentInterestMode
import app.chobkhat.data.local.InstallmentPattern
import app.chobkhat.data.local.InstallmentScheduleSpec
import app.chobkhat.speech.TinyAsrVoiceButton
import org.json.JSONObject

internal enum class FinancialWizardType { INSTALLMENT, CHECK, LEND, BORROW }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FinancialRecordWizardSheet(
    type: FinancialWizardType,
    initial: app.chobkhat.data.local.FinancialCommitmentEntity? = null,
    accounts: List<AccountEntity> = emptyList(),
    database: ChobKhatDatabase? = null,
    onDismiss: () -> Unit,
    onCommitmentSave: ((String, String, String, Long, String, String, Int, String, Int, String, String, String, String, Long, Long, String, String, Int, String, Long, AccountEntity?, String) -> Unit)? = null,
    onLoanSave: ((String, Long, AccountEntity, String, String, String, Long, Long, String?) -> Unit)? = null
) {
    val isLoan = type == FinancialWizardType.LEND || type == FinancialWizardType.BORROW
    val kind = when (type) {
        FinancialWizardType.INSTALLMENT -> "installment"
        FinancialWizardType.CHECK -> "check"
        FinancialWizardType.LEND -> "lend"
        FinancialWizardType.BORROW -> "borrow"
    }
    val titleText = when (type) {
        FinancialWizardType.INSTALLMENT -> if (initial == null) "ساخت برنامه اقساط" else "ویرایش برنامه اقساط"
        FinancialWizardType.CHECK -> if (initial == null) "ثبت چک" else "ویرایش چک"
        FinancialWizardType.LEND -> "ثبت طلب"
        FinancialWizardType.BORROW -> "ثبت بدهی"
    }
    val stepTitles = listOf("اطلاعات پایه", "مبلغ و زمان", "بازبینی و ثبت")
    var step by remember(type, initial?.id) { mutableIntStateOf(0) }
    var direction by remember(initial?.id) { mutableStateOf(initial?.direction ?: "pay") }
    var title by remember(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var person by remember(initial?.id) { mutableStateOf(initial?.person.orEmpty()) }
    var counterpartyId by remember(initial?.id) { mutableStateOf<String?>(null) }
    var amount by remember(initial?.id) { mutableStateOf(initial?.amountMinor?.toString().orEmpty()) }
    var currency by remember(initial?.id) { mutableStateOf(initial?.currencyCode ?: accounts.firstOrNull()?.currencyCode ?: "IRR") }
    var due by remember(initial?.id, type) {
        mutableStateOf(initial?.dueDate ?: if (type == FinancialWizardType.LEND || type == FinancialWizardType.BORROW) "" else app.chobkhat.core.date.financeTodayDate())
    }
    var recordDate by remember(initial?.id) { mutableStateOf(app.chobkhat.core.date.financeTodayDate()) }
    var count by remember(initial?.id) { mutableStateOf((initial?.parts?.takeIf { it > 0 } ?: 12).toString()) }
    var amountMode by remember(initial?.id) { mutableStateOf(if (initial != null && type == FinancialWizardType.INSTALLMENT) "each" else "total") }
    var frequencyDays by remember(initial?.id) { mutableIntStateOf(runCatching { JSONObject(initial?.payloadJson ?: "{}").optInt("frequencyDays", 0) }.getOrDefault(0)) }
    var installmentPattern by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optString("schedulePattern", "equal")) }
    var stepAmount by remember(initial?.id) { mutableStateOf("0") }
    var balloonAmount by remember(initial?.id) { mutableStateOf("0") }
    var steppedRegularAmount by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optLong("steppedRegularMinor", 0L).toString()) }
    var steppedFirstAnnualAmount by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optLong("steppedFirstAnnualMinor", 0L).toString()) }
    var steppedAnnualDecrease by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optLong("steppedAnnualDecreaseMinor", 0L).toString()) }
    var steppedInterval by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optInt("steppedInterval", 12).toString()) }
    var steppedFinalAmount by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optLong("steppedFinalMinor", 0L).toString()) }
    var steppedCalculationMode by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optString("steppedCalculationMode", "annualFee")) }
    var steppedAnnualFeePercent by remember(initial?.id) { mutableStateOf((JSONObject(initial?.payloadJson ?: "{}").optInt("steppedAnnualFeeRateBasisPoints", 400) / 100).toString()) }
    var customAmounts by remember(initial?.id) { mutableStateOf("") }
    var customDates by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optString("customDates", "")) }
    var interestPercent by remember(initial?.id) { mutableStateOf("0") }
    var interestMode by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optString("interestMode", "none")) }
    var downPayment by remember(initial?.id) { mutableStateOf("0") }
    var advanceAccountId by remember(type, accounts) { mutableStateOf(accounts.firstOrNull { it.currencyCode == currency }?.id ?: accounts.firstOrNull()?.id.orEmpty()) }
    var advanceAccountMenuExpanded by remember { mutableStateOf(false) }
    var lateFeeMode by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optString("lateFeeMode", "none")) }
    var lateFeeGraceDays by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optInt("lateFeeGraceDays", 0).toString()) }
    var lateFeeFixed by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optLong("lateFeeFixedMinor", 0L).toString()) }
    var lateFeeRatePercent by remember(initial?.id) { mutableStateOf((JSONObject(initial?.payloadJson ?: "{}").optInt("lateFeeRateBasisPoints", 0) / 100).toString()) }
    var lateFeeCap by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optLong("lateFeeCapMinor", 0L).toString()) }
    var skipFridays by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optBoolean("skipFridays", false)) }
    var holidayDates by remember(initial?.id) { mutableStateOf(JSONObject(initial?.payloadJson ?: "{}").optString("holidayDates", "")) }
    var checkNo by remember(initial?.id) { mutableStateOf(initial?.checkNumber.orEmpty()) }
    var bank by remember(initial?.id) { mutableStateOf(initial?.bankName.orEmpty()) }
    var note by remember(initial?.id) { mutableStateOf(initial?.note.orEmpty()) }
    var transferFee by remember(initial?.id) { mutableStateOf("0") }
    var extraAmount by remember(initial?.id) { mutableStateOf("0") }
    var accountId by remember(type, accounts) { mutableStateOf(accounts.firstOrNull { it.currencyCode == currency }?.id ?: accounts.firstOrNull()?.id.orEmpty()) }
    var accountMenuExpanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val account = accounts.firstOrNull { it.id == accountId }
    val initialSchedulePayload = remember(initial?.id) { JSONObject(initial?.payloadJson ?: "{}") }
    val amountEditable = initial == null || (
        initialSchedulePayload.optString("schedulePattern", "equal") == "equal" &&
            initialSchedulePayload.optString("interestMode", "none") == "none"
    )
    val parsedAmount = amount.financeLatinDigits().toLongOrNull()
    val parsedCount = count.financeLatinDigits().toIntOrNull() ?: 0
    val parsedFee = transferFee.financeLatinDigits().toLongOrNull()
    val parsedExtra = extraAmount.financeLatinDigits().toLongOrNull()
    val parsedStep = stepAmount.financeLatinDigits().toLongOrNull() ?: 0L
    val parsedBalloon = balloonAmount.financeLatinDigits().toLongOrNull() ?: 0L
    val parsedSteppedRegular = steppedRegularAmount.financeLatinDigits().toLongOrNull() ?: 0L
    val parsedSteppedFirstAnnual = steppedFirstAnnualAmount.financeLatinDigits().toLongOrNull() ?: 0L
    val parsedSteppedAnnualDecrease = steppedAnnualDecrease.financeLatinDigits().toLongOrNull() ?: 0L
    val parsedSteppedInterval = steppedInterval.financeLatinDigits().toIntOrNull() ?: 0
    val parsedSteppedFinal = steppedFinalAmount.financeLatinDigits().toLongOrNull() ?: 0L
    val parsedSteppedAnnualFeeBps = (steppedAnnualFeePercent.financeLatinDigits().toIntOrNull() ?: 0) * 100
    val parsedInterestBps = if (interestMode == "none") 0 else (interestPercent.financeLatinDigits().toIntOrNull() ?: 0) * 100
    val parsedDownPayment = downPayment.financeLatinDigits().toLongOrNull() ?: 0L
    val advanceAccount = accounts.firstOrNull { it.id == advanceAccountId }
    val parsedGraceDays = lateFeeGraceDays.financeLatinDigits().toIntOrNull()
    val parsedLateFeeFixed = lateFeeFixed.financeLatinDigits().toLongOrNull()
    val parsedLateFeeRateBps = (lateFeeRatePercent.financeLatinDigits().toIntOrNull() ?: 0) * 100
    val parsedLateFeeCap = lateFeeCap.financeLatinDigits().toLongOrNull()
    val customAmountTokens = customAmounts.split(',', '،', ';', '؛').map { it.trim().financeLatinDigits() }
    val customPrincipalParts = customAmountTokens.mapNotNull { it.toLongOrNull() }.filter { it > 0L }
    val customAmountsValid = customAmountTokens.size == parsedCount && customAmountTokens.all { it.toLongOrNull()?.let { value -> value > 0L } == true }
    val customDateTokens = customDates.split(',', '،', ';', '؛').map { it.trim().financeLatinDigits() }
    val customDueDates = customDateTokens.filter { it.isNotBlank() }
    val customDatesValid = customDateTokens.size == parsedCount && customDateTokens.all { it.isNotBlank() }
    val holidayDateTokens = holidayDates.split(',', '،', ';', '؛').map { it.trim().financeLatinDigits() }.filter { it.isNotBlank() }
    val holidayDateSet = holidayDateTokens.toSet()
    val holidayDatesValid = holidayDateTokens.all { financeDateMillis(it) != null } && holidayDateTokens.size == holidayDateSet.size
    val validDate = Regex("\\d{4,}-\\d{2}-\\d{2}").matches(due.financeLatinDigits())
    val installmentTotal = when (amountMode) {
        "each" -> parsedAmount?.takeIf { parsedCount in 1..360 && it <= Long.MAX_VALUE / parsedCount }?.times(parsedCount)
        else -> parsedAmount
    }
    val baseAmount = if (amountMode == "total" && parsedCount > 0) (parsedAmount ?: 0L) / parsedCount else parsedAmount ?: 0L
    val selectedPattern = when (installmentPattern) {
        "increasing" -> InstallmentPattern.INCREASING
        "decreasing" -> InstallmentPattern.DECREASING
        "custom" -> InstallmentPattern.CUSTOM
        "balloon" -> InstallmentPattern.FINAL_BALLOON
        "annuity" -> InstallmentPattern.ANNUITY
        "stepped" -> InstallmentPattern.STEPPED
        else -> InstallmentPattern.EQUAL
    }
    val selectedInterestMode = when (interestMode) {
        "flat" -> InstallmentInterestMode.FLAT_PER_PERIOD
        "reducing" -> InstallmentInterestMode.REDUCING_BALANCE
        else -> InstallmentInterestMode.NONE
    }
    val generatedSchedule = if (type == FinancialWizardType.INSTALLMENT && initial == null &&
        installmentTotal != null && parsedCount in 1..360 && validDate) {
        runCatching {
            FinancialInstallmentCalculator.calculate(
                InstallmentScheduleSpec(
                    principalMinor = installmentTotal,
                    downPaymentMinor = parsedDownPayment,
                    installmentCount = parsedCount,
                    firstDueDate = due.financeLatinDigits(),
                    intervalDays = frequencyDays,
                    pattern = selectedPattern,
                    stepMinor = parsedStep,
                    finalBalloonMinor = parsedBalloon,
                    steppedRegularMinor = parsedSteppedRegular,
                    steppedFirstAnnualMinor = parsedSteppedFirstAnnual,
                    steppedAnnualDecreaseMinor = parsedSteppedAnnualDecrease,
                    steppedInterval = parsedSteppedInterval,
                    steppedFinalMinor = parsedSteppedFinal,
                    steppedAnnualFeeRateBasisPoints = if (installmentPattern == "stepped" && steppedCalculationMode == "annualFee") parsedSteppedAnnualFeeBps else 0,
                    customPrincipalAmounts = customPrincipalParts,
                    customDueDates = customDueDates,
                    interestRateBasisPoints = parsedInterestBps,
                    interestMode = selectedInterestMode,
                    skipFridays = skipFridays,
                    holidayDates = holidayDateSet
                ),
                ::financeInstallmentDate
            )
        }.getOrNull()
    } else null
    val stepCount = stepTitles.size

    fun validateCurrentStep(): Boolean {
        error = when (step) {
            0 -> when {
                isLoan && person.isBlank() -> "نام طرف حساب را وارد کن."
                !isLoan && title.isBlank() -> "عنوان را وارد کن."
                else -> ""
            }
            1 -> when {
                parsedAmount == null || parsedAmount <= 0L -> "مبلغ معتبر وارد کن."
                currency.isBlank() -> "واحد پول را مشخص کن."
                isLoan && !Regex("\\d{4,}-\\d{2}-\\d{2}").matches(recordDate.financeLatinDigits()) -> "تاریخ ثبت را به شکل سال-ماه-روز شمسی وارد کن."
                isLoan && due.isNotBlank() && !validDate -> "سررسید را به شکل سال-ماه-روز شمسی وارد کن."
                isLoan && due.isNotBlank() && due.financeLatinDigits() < recordDate.financeLatinDigits() -> "سررسید نمی‌تواند پیش از تاریخ ثبت باشد."
                isLoan && (parsedFee == null || parsedFee < 0L) -> if (type == FinancialWizardType.BORROW) "هزینه اضافه روی بدهی معتبر وارد کن." else "کارمزد انتقال معتبر وارد کن."
                type == FinancialWizardType.LEND && (parsedExtra == null || parsedExtra < 0L) -> "مبلغ اضافه معتبر وارد کن."
                !isLoan && !validDate -> "تاریخ را به شکل سال-ماه-روز شمسی وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && parsedCount !in 1..360 -> "تعداد اقساط باید بین ۱ تا ۳۶۰ باشد."
                type == FinancialWizardType.INSTALLMENT && initial == null && amountMode == "total" && parsedAmount < parsedCount.toLong() -> "مبلغ کل باید حداقل به اندازه تعداد اقساط باشد."
                type == FinancialWizardType.INSTALLMENT && initial == null && amountMode == "each" && installmentTotal == null -> "مبلغ کل برنامه بیش از حد مجاز است."
                type == FinancialWizardType.INSTALLMENT && initial == null && (parsedDownPayment < 0L || parsedDownPayment >= (installmentTotal ?: 0L)) -> "پیش‌پرداخت باید کمتر از مبلغ کل قرارداد باشد."
                type == FinancialWizardType.INSTALLMENT && initial == null && parsedDownPayment > 0L && (advanceAccount == null || advanceAccount.currencyCode != currency) -> "برای پیش‌پرداخت، حسابی با واحد پول یکسان انتخاب کن."
                type == FinancialWizardType.INSTALLMENT && !holidayDatesValid -> "یکی از تاریخ‌های تعطیل واردشده معتبر یا یکتا نیست."
                type == FinancialWizardType.INSTALLMENT && (parsedGraceDays == null || parsedGraceDays !in 0..3650) -> "مهلت ارفاقی باید بین صفر تا ۳۶۵۰ روز باشد."
                type == FinancialWizardType.INSTALLMENT && (parsedLateFeeFixed == null || parsedLateFeeFixed < 0L || parsedLateFeeCap == null || parsedLateFeeCap < 0L) -> "مبالغ جریمه دیرکرد معتبر نیستند."
                type == FinancialWizardType.INSTALLMENT && lateFeeMode == "fixed" && (parsedLateFeeFixed ?: 0L) <= 0L -> "مبلغ جریمه ثابت باید بیشتر از صفر باشد."
                type == FinancialWizardType.INSTALLMENT && lateFeeMode == "monthly" && parsedLateFeeRateBps <= 0 -> "درصد جریمه ماهانه باید بیشتر از صفر باشد."
                type == FinancialWizardType.INSTALLMENT && initial == null && parsedInterestBps < 0 -> "نرخ سود معتبر نیست."
                type == FinancialWizardType.INSTALLMENT && initial == null && interestMode != "none" && parsedInterestBps <= 0 -> "برای محاسبه سود، نرخ مثبت وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.INCREASING && parsedStep <= 0L -> "مبلغ افزایش هر قسط را وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.DECREASING && parsedStep <= 0L -> "مبلغ کاهش هر قسط را وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.FINAL_BALLOON && parsedBalloon <= 0L -> "مبلغ قسط نهایی را وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.STEPPED && steppedCalculationMode == "manual" && parsedSteppedRegular <= 0L -> "مبلغ قسط عادی را وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.STEPPED && steppedCalculationMode == "manual" && parsedSteppedFirstAnnual <= 0L -> "مبلغ قسط ویژه سال اول را وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.STEPPED && steppedCalculationMode == "manual" && parsedSteppedAnnualDecrease < 0L -> "میزان کاهش سالانه معتبر نیست."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.STEPPED && steppedCalculationMode == "annualFee" && parsedSteppedAnnualFeeBps !in 1..10_000 -> "نرخ کارمزد سالانه باید بین ۱ تا ۱۰۰ درصد باشد."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.STEPPED &&
                    (if (steppedCalculationMode == "annualFee") parsedSteppedInterval !in 2..parsedCount else parsedSteppedInterval !in 1..parsedCount) ->
                    "فاصله اقساط ویژه با تعداد اقساط سازگار نیست."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.STEPPED && steppedCalculationMode == "annualFee" && parsedDownPayment != 0L -> "در محاسبه خودکار کارمزد دوره‌ای، پیش‌پرداخت فعلاً پشتیبانی نمی‌شود."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.STEPPED && parsedSteppedFinal < 0L -> "مبلغ قسط پایانی معتبر نیست."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.CUSTOM && !customAmountsValid -> "مبلغ تمام اقساط را به ترتیب و با ویرگول وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.CUSTOM && !customDatesValid -> "تاریخ سررسید تمام اقساط را وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial == null && selectedPattern == InstallmentPattern.CUSTOM && customDueDates.any { financeDateMillis(it) == null } -> "یکی از تاریخ‌های سررسید معتبر نیست."
                type == FinancialWizardType.INSTALLMENT && initial != null && installmentPattern == "custom" && !customDatesValid -> "تاریخ تمام اقساط نامنظم را وارد کن."
                type == FinancialWizardType.INSTALLMENT && initial != null && installmentPattern == "custom" && customDueDates.any { financeDateMillis(it) == null } -> "یکی از تاریخ‌های سررسید معتبر نیست."
                type == FinancialWizardType.INSTALLMENT && initial == null && generatedSchedule == null -> "ترکیب مبلغ‌ها و روش محاسبه اقساط معتبر نیست."
                isLoan && account == null -> "حساب را انتخاب کن."
                isLoan && account?.currencyCode != currency -> "واحد پول حساب با پرونده هماهنگ نیست."
                else -> ""
            }
            else -> ""
        }
        return error.isBlank()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.92f).imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(titleText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("مرحله ${step + 1} از $stepCount", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stepTitles[step], style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                LinearProgressIndicator(progress = (step + 1).toFloat() / stepCount, modifier = Modifier.fillMaxWidth())
            }

            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (step) {
                    0 -> {
                        if (!isLoan) {
                            WizardChoiceGrid(
                                label = "نوع برنامه",
                                options = listOf("pay" to "پرداختنی", "receive" to "دریافتنی"),
                                selected = direction,
                                onSelected = { direction = it; error = "" }
                            )
                            OutlinedTextField(title, { title = it; error = "" }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("عنوان") }, singleLine = true)
                        }
                        OutlinedTextField(person, { person = it; counterpartyId = null; error = "" }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("طرف حساب (اختیاری)".takeIf { !isLoan } ?: "طرف حساب") }, singleLine = true)
                        if (isLoan && database != null) {
                            CounterpartyPicker(
                                database = database,
                                selectedId = counterpartyId,
                                onSelected = { selected ->
                                    counterpartyId = selected?.id
                                    if (selected != null) person = selected.name
                                }
                            )
                        }
                        if (isLoan) {
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                Text(if (type == FinancialWizardType.LEND) "این پرونده برای مبلغی است که از شخص دیگری طلب دارید." else "این پرونده برای مبلغی است که به شخص دیگری بدهکار هستید.",
                                    Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    1 -> {
                        AmountField(value = amount, onValueChange = { amount = it; error = "" }, label = if (type == FinancialWizardType.INSTALLMENT && initial != null) "مبلغ هر قسط" else "مبلغ",
                            currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency,
                            enabled = amountEditable)
                        if (!isLoan) {
                            OutlinedTextField(currency, { currency = it.uppercase().take(8); error = "" },
                                modifier = Modifier.fillMaxWidth(), label = { Text("واحد پول") }, singleLine = true)
                        }
                        if (isLoan) {
                            JalaliDatePickerField(recordDate, { recordDate = it; error = "" }, "تاریخ ثبت (شمسی)")
                            JalaliDatePickerField(due, { due = it; error = "" }, "سررسید اختیاری (شمسی)", allowEmpty = true)
                        } else {
                            JalaliDatePickerField(due, { due = it; error = "" }, "تاریخ سررسید (شمسی)")
                        }
                        if (isLoan) {
                            Box {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("حساب", style = MaterialTheme.typography.labelLarge)
                                    OutlinedButton(onClick = { accountMenuExpanded = true }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(account?.name ?: "انتخاب حساب")
                                            Text("⌄", style = MaterialTheme.typography.titleMedium)
                                        }
                                    }
                                }
                                DropdownMenu(expanded = accountMenuExpanded, onDismissRequest = { accountMenuExpanded = false }) {
                                    accounts.forEach { item ->
                                        DropdownMenuItem(text = { Text(item.name) }, onClick = {
                                            accountId = item.id
                                            currency = item.currencyCode
                                            accountMenuExpanded = false
                                        })
                                    }
                                }
                            }
                            AmountField(value = transferFee, onValueChange = { transferFee = it }, label = if (type == FinancialWizardType.BORROW) "هزینه اضافه روی بدهی" else "کارمزد انتقال", currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                            if (type == FinancialWizardType.LEND) {
                                AmountField(value = extraAmount, onValueChange = { extraAmount = it }, label = "مبلغ اضافه / توافقی", currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                            }
                        }
                        if (type == FinancialWizardType.INSTALLMENT) {
                            if (initial == null) {
                                if (installmentPattern != "stepped" || steppedCalculationMode != "annualFee") {
                                    AmountField(downPayment, { downPayment = it.financeLatinDigits().filter(Char::isDigit); error = "" },
                                        label = "پیش‌پرداخت", currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                                }
                                if (parsedDownPayment > 0L) {
                                    Box {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("حساب پیش‌پرداخت", style = MaterialTheme.typography.labelLarge)
                                            OutlinedButton(onClick = { advanceAccountMenuExpanded = true }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Text(advanceAccount?.name ?: "انتخاب حساب")
                                                    Text("⌄", style = MaterialTheme.typography.titleMedium)
                                                }
                                            }
                                        }
                                        DropdownMenu(expanded = advanceAccountMenuExpanded, onDismissRequest = { advanceAccountMenuExpanded = false }) {
                                            accounts.filter { it.currencyCode == currency }.forEach { item ->
                                                DropdownMenuItem(text = { Text(item.name) }, onClick = {
                                                    advanceAccountId = item.id
                                                    advanceAccountMenuExpanded = false
                                                })
                                            }
                                        }
                                    }
                                    Text("پیش‌پرداخت همین حالا در گردش حساب ثبت می‌شود و از اصل مبلغ قسط‌بندی‌شده کم خواهد شد.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (installmentPattern != "stepped") {
                                    WizardChoiceGrid(
                                        label = "مبلغ واردشده مربوط به چیست؟",
                                        options = listOf("total" to "کل قرارداد", "each" to "مبلغ هر قسط"),
                                        selected = amountMode,
                                        onSelected = { amountMode = it; error = "" }
                                    )
                                }
                                OutlinedTextField(count, { count = it.financeLatinDigits().filter(Char::isDigit).take(3); error = "" },
                                    modifier = Modifier.fillMaxWidth(), label = { Text("تعداد اقساط") }, singleLine = true)
                            } else {
                                OutlinedTextField(count, {}, modifier = Modifier.fillMaxWidth(),
                                    label = { Text("تعداد کل اقساط") }, singleLine = true, readOnly = true)
                                Text(if (amountEditable)
                                    "تغییر مبلغ و فاصله زمانی روی اقساط باز اعمال می‌شود؛ اقساط تسویه‌شده دست‌نخورده می‌مانند."
                                    else "برای حفظ روش قسط‌بندی و سود محاسبه‌شده، مبلغ این برنامه از این بخش قابل تغییر نیست.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            WizardChoiceGrid(
                                label = "فاصله پرداخت",
                                options = listOf("7" to "هفتگی", "14" to "هر دو هفته", "0" to "ماهانه"),
                                selected = frequencyDays.toString(),
                                onSelected = { frequencyDays = it.toInt(); error = "" }
                            )
                            if (initial != null && installmentPattern == "custom") {
                                OutlinedTextField(customDates, { customDates = it; error = "" }, modifier = Modifier.fillMaxWidth(),
                                    label = { Text("تاریخ سررسید اقساط به ترتیب") },
                                    supportingText = { Text("تاریخ‌های شمسی را به شکل سال-ماه-روز و با ویرگول جدا کن.") }, minLines = 2)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = skipFridays, onCheckedChange = { skipFridays = it; error = "" })
                                Text("سررسید جمعه به روز کاری بعد منتقل شود")
                            }
                            OutlinedTextField(
                                value = holidayDates,
                                onValueChange = { holidayDates = it; error = "" },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("تعطیلات دلخواه (اختیاری)") },
                                supportingText = { Text("تاریخ‌های شمسی را به شکل سال-ماه-روز و با ویرگول جدا کن.") },
                                minLines = 2
                            )
                            WizardChoiceGrid(
                                label = "جریمه دیرکرد",
                                options = listOf("none" to "بدون جریمه", "fixed" to "مبلغ ثابت", "monthly" to "درصد ماهانه"),
                                selected = lateFeeMode,
                                onSelected = { lateFeeMode = it; error = "" }
                            )
                            OutlinedTextField(lateFeeGraceDays, { lateFeeGraceDays = it.financeLatinDigits().filter(Char::isDigit).take(4); error = "" },
                                modifier = Modifier.fillMaxWidth(), label = { Text("مهلت ارفاقی (روز)") }, singleLine = true)
                            if (lateFeeMode == "fixed") {
                                AmountField(lateFeeFixed, { lateFeeFixed = it; error = "" }, label = "جریمه ثابت هر قسط معوق",
                                    currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                            } else if (lateFeeMode == "monthly") {
                                OutlinedTextField(lateFeeRatePercent, { lateFeeRatePercent = it.financeLatinDigits().filter(Char::isDigit).take(3); error = "" },
                                    modifier = Modifier.fillMaxWidth(), label = { Text("درصد جریمه برای هر ۳۰ روز دیرکرد") }, singleLine = true)
                            }
                            if (lateFeeMode != "none") {
                                AmountField(lateFeeCap, { lateFeeCap = it; error = "" }, label = "سقف جریمه (صفر = بدون سقف)",
                                    currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                                Text("جریمه بر مبنای مبلغ اولیه قسط و پس از پایان مهلت ارفاقی محاسبه می‌شود؛ هر ۳۰ روز آغازشده یک دوره است.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (initial == null) {
                                CompactChoiceFlow(
                                    label = "روش قسط‌بندی",
                                    options = listOf(
                                        "equal" to "مساوی",
                                        "increasing" to "افزایشی",
                                        "decreasing" to "کاهشی",
                                        "custom" to "نامنظم",
                                        "balloon" to "قسط نهایی متفاوت",
                                        "annuity" to "سود اقساط مساوی",
                                        "stepped" to "اقساط پلکانی"
                                    ),
                                    selected = installmentPattern,
                                    onSelected = {
                                        installmentPattern = it
                                        if (it == "stepped") { amountMode = "total"; interestMode = "none" }
                                        error = ""
                                    }
                                )
                                Text(
                                    "یک روش را انتخاب کن؛ گزینه‌های مربوط به همان روش در ادامه نمایش داده می‌شوند.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (installmentPattern == "increasing" || installmentPattern == "decreasing") {
                                    AmountField(stepAmount, { stepAmount = it; error = "" },
                                        label = if (installmentPattern == "increasing") "میزان افزایش هر قسط" else "میزان کاهش هر قسط",
                                        currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                                }
                                if (installmentPattern == "balloon") {
                                    AmountField(balloonAmount, { balloonAmount = it; error = "" }, label = "مبلغ قسط پایانی",
                                        currency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency)
                                }
                                if (installmentPattern == "stepped") {
                                    val steppedCurrency = if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency
                                    CompactChoiceRow(
                                        label = "روش محاسبه",
                                        options = listOf("annualFee" to "خودکار", "manual" to "دستی"),
                                        selected = steppedCalculationMode,
                                        onSelected = { steppedCalculationMode = it; error = "" }
                                    )
                                    if (steppedCalculationMode == "annualFee") {
                                        OutlinedTextField(steppedAnnualFeePercent, { steppedAnnualFeePercent = it.financeLatinDigits().filter(Char::isDigit).take(3); error = "" },
                                            modifier = Modifier.fillMaxWidth(), label = { Text("نرخ کارمزد سالانه (درصد)") }, singleLine = true)
                                        Text("قسط‌های ویژه فقط کارمزد همان دوره‌اند؛ قسط‌های عادی اصل وام را به‌صورت مساوی بازپرداخت می‌کنند. مبلغ هر دو نوع قسط خودکار محاسبه می‌شود.",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        AmountField(steppedRegularAmount, { steppedRegularAmount = it; error = "" },
                                            label = "مبلغ قسط عادی", currency = steppedCurrency)
                                        AmountField(steppedFirstAnnualAmount, { steppedFirstAnnualAmount = it; error = "" },
                                            label = "مبلغ قسط ویژه سال اول", currency = steppedCurrency)
                                        AmountField(steppedAnnualDecrease, { steppedAnnualDecrease = it; error = "" },
                                            label = "میزان کاهش قسط ویژه در هر دوره", currency = steppedCurrency)
                                        AmountField(steppedFinalAmount, { steppedFinalAmount = it; error = "" },
                                            label = "مبلغ قسط پایانی (اختیاری)", currency = steppedCurrency)
                                    }
                                    OutlinedTextField(steppedInterval, { steppedInterval = it.financeLatinDigits().filter(Char::isDigit); error = "" },
                                        modifier = Modifier.fillMaxWidth(), label = { Text("فاصله اقساط ویژه (تعداد قسط)") }, singleLine = true)
                                }
                                if (installmentPattern == "custom") {
                                    OutlinedTextField(customAmounts, { customAmounts = it; error = "" }, modifier = Modifier.fillMaxWidth(),
                                        label = { Text("مبالغ اقساط به ترتیب، جداشده با ویرگول") },
                                        supportingText = { Text("جمع مبالغ باید برابر مبلغ قرارداد پس از کسر پیش‌پرداخت باشد.") }, minLines = 2)
                                    OutlinedTextField(customDates, { customDates = it; error = "" }, modifier = Modifier.fillMaxWidth(),
                                        label = { Text("تاریخ سررسید هر قسط به ترتیب") },
                                        supportingText = { Text("تاریخ‌های شمسی را به شکل سال-ماه-روز و با ویرگول جدا کن.") }, minLines = 2)
                                }
                                if (installmentPattern != "stepped") {
                                    WizardChoiceGrid(
                                        label = "روش محاسبه سود",
                                        options = listOf("none" to "بدون سود", "flat" to "سود ثابت", "reducing" to "سود مانده"),
                                        selected = interestMode,
                                        onSelected = { interestMode = it; error = "" }
                                    )
                                    if (interestMode != "none") {
                                        OutlinedTextField(interestPercent, { interestPercent = it.financeLatinDigits().filter(Char::isDigit).take(3); error = "" },
                                            modifier = Modifier.fillMaxWidth(), label = { Text("نرخ سود هر دوره (درصد)") }, singleLine = true)
                                    }
                                }
                            }
                            generatedSchedule?.let { schedule ->
                                if (schedule.downPaymentMinor > 0L) Text("پیش‌پرداخت: ${formatAmount(schedule.downPaymentMinor)} · اصل باقی‌مانده: ${formatAmount(schedule.financedPrincipalMinor)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("کل پرداخت با پیش‌پرداخت: ${formatAmount(schedule.totalPayableMinor)} · ${if (installmentPattern == "stepped" && steppedCalculationMode == "annualFee") "کارمزد" else "سود"}: ${formatAmount(schedule.totalInterestMinor)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                Text("نمونه مبلغ قسط اول: ${formatAmount(schedule.installments.firstOrNull()?.totalMinor ?: 0L)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (installmentPattern == "stepped" && steppedCalculationMode == "annualFee") {
                                    val firstSpecial = schedule.installments.firstOrNull()
                                    val nextSpecial = schedule.installments.getOrNull(parsedSteppedInterval)
                                    val regular = schedule.installments.firstOrNull { it.number > 1 && it.interestMinor == 0L }
                                    if (firstSpecial != null && regular != null) {
                                        Text("قسط عادی: ${formatAmount(regular.totalMinor)} · اولین قسط ویژه: ${formatAmount(firstSpecial.totalMinor)}",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (firstSpecial != null && nextSpecial != null) {
                                        Text("کاهش قسط ویژه در هر دوره: ${formatAmount(firstSpecial.totalMinor - nextSpecial.totalMinor)}",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        if (type == FinancialWizardType.CHECK) {
                            OutlinedTextField(checkNo, { checkNo = it }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("شماره چک") }, singleLine = true)
                            OutlinedTextField(bank, { bank = it }, modifier = Modifier.fillMaxWidth(),
                                label = { Text("بانک") }, singleLine = true)
                        }
                    }
                    else -> {
                        OutlinedTextField(note, { note = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("توضیحات (اختیاری)") },
                            trailingIcon = { TinyAsrVoiceButton(onText = { recognized -> note = if (note.isBlank()) recognized else "$note ${recognized.trim()}" }) },
                            minLines = 3)
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("خلاصه اطلاعات", fontWeight = FontWeight.Bold)
                                if (!isLoan) WizardDetailLine("عنوان", title)
                                WizardDetailLine("نوع", when (type) {
                                    FinancialWizardType.INSTALLMENT -> if (direction == "pay") "اقساط پرداختنی" else "اقساط دریافتنی"
                                    FinancialWizardType.CHECK -> if (direction == "pay") "چک صادرشده" else "چک دریافتی"
                                    FinancialWizardType.LEND -> "طلب"
                                    FinancialWizardType.BORROW -> "بدهی"
                                })
                                WizardDetailLine("طرف حساب", person.ifBlank { "ثبت نشده" })
                                WizardDetailLine("مبلغ", "${formatAmount(parsedAmount ?: 0L)} ${if (currency == "IRR") "ریال" else if (currency == "IRT") "تومان" else currency}")
                                if (isLoan) {
                                    WizardDetailLine("تاریخ ثبت", recordDate)
                                    WizardDetailLine("سررسید", due.ifBlank { "بدون سررسید مشخص" })
                                } else WizardDetailLine("سررسید", due)
                                if (isLoan) {
                                    WizardDetailLine("حساب", account?.name ?: "انتخاب نشده")
                                    WizardDetailLine(if (type == FinancialWizardType.BORROW) "هزینه اضافه روی بدهی" else "کارمزد انتقال", formatAmount(transferFee.financeLatinDigits().toLongOrNull() ?: 0L))
                                    if (type == FinancialWizardType.LEND) WizardDetailLine("مبلغ اضافه", formatAmount(extraAmount.financeLatinDigits().toLongOrNull() ?: 0L))
                                }
                                if (type == FinancialWizardType.INSTALLMENT && initial == null) {
                                    WizardDetailLine("تعداد اقساط", parsedCount.toString())
                                    WizardDetailLine("مبلغ کل قرارداد", formatAmount(installmentTotal ?: 0L))
                                    WizardDetailLine("پیش‌پرداخت", formatAmount(parsedDownPayment))
                                    WizardDetailLine("اصل باقی‌مانده برای اقساط", formatAmount((installmentTotal ?: 0L) - parsedDownPayment))
                                    WizardDetailLine("روش قسط‌بندی", when (installmentPattern) {
                                        "increasing" -> "افزایشی"; "decreasing" -> "کاهشی"; "custom" -> "نامنظم"
                                        "balloon" -> "قسط نهایی متفاوت"; "annuity" -> "اقساط مساوی با سود مانده"; "stepped" -> "اقساط پلکانی"; else -> "مساوی"
                                    })
                                    WizardDetailLine(if (installmentPattern == "stepped" && steppedCalculationMode == "annualFee") "کارمزد کل" else "سود کل", formatAmount(generatedSchedule?.totalInterestMinor ?: 0L))
                                    WizardDetailLine("دوره", when (frequencyDays) { 7 -> "هفتگی"; 14 -> "هر دو هفته"; else -> "ماهانه" })
                                }
                                if (type == FinancialWizardType.CHECK) {
                                    WizardDetailLine("شماره چک", checkNo.ifBlank { "ثبت نشده" })
                                    WizardDetailLine("بانک", bank.ifBlank { "ثبت نشده" })
                                }
                                if (note.isNotBlank()) WizardDetailLine("توضیحات", note)
                            }
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }

            Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step > 0) {
                    OutlinedButton(onClick = { step--; error = "" }, modifier = Modifier.weight(1f)) { Text("مرحله قبل") }
                } else {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("انصراف") }
                }
                Button(onClick = {
                    if (!validateCurrentStep()) return@Button
                    if (step < stepCount - 1) {
                        step++
                    } else {
                        val n = parsedAmount ?: return@Button
                        if (isLoan) {
                            val selected = account ?: return@Button
                            val fee = transferFee.financeLatinDigits().toLongOrNull() ?: 0L
                            val extra = extraAmount.financeLatinDigits().toLongOrNull() ?: 0L
                            if (fee < 0L || extra < 0L) return@Button
                            onLoanSave?.invoke(person.trim(), n, selected, recordDate.financeLatinDigits(), due.financeLatinDigits(), note.trim(), fee, extra, counterpartyId)
                        } else {
                            val parts = if (type == FinancialWizardType.INSTALLMENT && initial == null) parsedCount else (initial?.parts ?: 1)
                            onCommitmentSave?.invoke(title.trim(), direction, person.trim(), n, currency, due.financeLatinDigits(),
                                if (parts == 0) 1 else parts, amountMode, frequencyDays, checkNo.trim(), bank.trim(), note.trim(),
                                installmentPattern, parsedStep, parsedBalloon, customAmounts, customDates, parsedInterestBps, interestMode,
                                 parsedDownPayment, advanceAccount,
                                 JSONObject().put("lateFeeMode", lateFeeMode)
                                     .put("lateFeeGraceDays", parsedGraceDays ?: 0)
                                     .put("lateFeeFixedMinor", parsedLateFeeFixed ?: 0L)
                                     .put("lateFeeRateBasisPoints", parsedLateFeeRateBps)
                                     .put("lateFeeCapMinor", parsedLateFeeCap ?: 0L)
                                     .put("skipFridays", skipFridays)
                                     .put("holidayDates", holidayDates)
                                     .put("steppedRegularMinor", parsedSteppedRegular)
                                     .put("steppedFirstAnnualMinor", parsedSteppedFirstAnnual)
                                     .put("steppedAnnualDecreaseMinor", parsedSteppedAnnualDecrease)
                                     .put("steppedInterval", parsedSteppedInterval)
                                     .put("steppedFinalMinor", parsedSteppedFinal)
                                     .put("steppedCalculationMode", steppedCalculationMode)
                                     .put("steppedAnnualFeeRateBasisPoints", parsedSteppedAnnualFeeBps).toString())
                        }
                    }
                }, modifier = Modifier.weight(1f)) {
                    Text(if (step == stepCount - 1) "تأیید و ثبت" else "ادامه")
                }
            }
        }
    }
}


@Composable
private fun CompactChoiceRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelected: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(
                Modifier.fillMaxWidth().padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                options.forEach { (value, title) ->
                    val isSelected = selected == value
                    Surface(
                        modifier = Modifier.weight(1f).height(36.dp).clickable { onSelected(value) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactChoiceFlow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelected: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            options.forEach { (value, title) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelected(value) },
                    label = { Text(title, style = MaterialTheme.typography.labelMedium) },
                    shape = RoundedCornerShape(10.dp)
                )
            }
        }
    }
}

@Composable
private fun WizardChoiceGrid(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelected: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        options.chunked(2).forEach { rowOptions ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowOptions.forEach { (value, title) ->
                    val isSelected = selected == value
                    Surface(
                        modifier = Modifier.weight(1f).height(54.dp).clickable { onSelected(value) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (rowOptions.size == 1) Spacer(Modifier.weight(1f).height(54.dp))
            }
        }
    }
}

@Composable
private fun WizardDetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun CommitmentWizardSheet(
    initial: app.chobkhat.data.local.FinancialCommitmentEntity?,
    kind: String,
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Long, String, String, Int, String, Int, String, String, String, String, Long, Long, String, String, Int, String, Long, AccountEntity?, String) -> Unit
) {
    FinancialRecordWizardSheet(
        type = if (kind == "installment") FinancialWizardType.INSTALLMENT else FinancialWizardType.CHECK,
        initial = initial,
        accounts = accounts,
        onDismiss = onDismiss,
        onCommitmentSave = onSave
    )
}

@Composable
internal fun LoanWizardSheet(
    kind: String,
    accounts: List<AccountEntity>,
    database: ChobKhatDatabase,
    onDismiss: () -> Unit,
    onSave: (String, Long, AccountEntity, String, String, String, Long, Long, String?) -> Unit
) {
    FinancialRecordWizardSheet(
        type = if (kind == "lend") FinancialWizardType.LEND else FinancialWizardType.BORROW,
        accounts = accounts,
        database = database,
        onDismiss = onDismiss,
        onLoanSave = onSave
    )
}
