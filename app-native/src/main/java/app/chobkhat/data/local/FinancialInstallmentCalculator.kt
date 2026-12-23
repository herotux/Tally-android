package app.chobkhat.data.local

import java.math.BigDecimal
import java.math.RoundingMode
import app.chobkhat.core.date.financeAdjustInstallmentDueDate

enum class InstallmentPattern {
    EQUAL,
    INCREASING,
    DECREASING,
    CUSTOM,
    FINAL_BALLOON,
    ANNUITY,
    STEPPED
}

enum class InstallmentInterestMode {
    NONE,
    FLAT_PER_PERIOD,
    REDUCING_BALANCE
}

data class InstallmentScheduleSpec(
    val principalMinor: Long,
    val installmentCount: Int,
    val firstDueDate: String,
    val intervalDays: Int,
    val pattern: InstallmentPattern = InstallmentPattern.EQUAL,
    val stepMinor: Long = 0L,
    val downPaymentMinor: Long = 0L,
    val finalBalloonMinor: Long = 0L,
    val customPrincipalAmounts: List<Long> = emptyList(),
    val customDueDates: List<String> = emptyList(),
    val steppedRegularMinor: Long = 0L,
    val steppedFirstMinor: Long = 0L,
    val steppedAnnualDecreaseMinor: Long = 0L,
    val steppedInterval: Int = 12,
    val steppedFinalMinor: Long = 0L,
    /** Interest rate in basis points per installment period; 100 bps = 1%. */
    val interestRateBasisPoints: Int = 0,
    val interestMode: InstallmentInterestMode = InstallmentInterestMode.NONE,
    val skipFridays: Boolean = false,
    val holidayDates: Set<String> = emptySet()
)

data class CalculatedInstallment(
    val number: Int,
    val dueDate: String,
    val principalMinor: Long,
    val interestMinor: Long,
    val totalMinor: Long
)

data class InstallmentSchedule(
    val contractPrincipalMinor: Long,
    val downPaymentMinor: Long,
    val financedPrincipalMinor: Long,
    val totalInterestMinor: Long,
    val totalPayableMinor: Long,
    val installments: List<CalculatedInstallment>
)

object FinancialInstallmentCalculator {
    fun calculate(
        spec: InstallmentScheduleSpec,
        dueDateForPeriod: (firstDate: String, periodIndex: Int, intervalDays: Int) -> String
    ): InstallmentSchedule {
        require(spec.principalMinor > 0L) { "مبلغ قرارداد باید بیشتر از صفر باشد." }
        require(spec.installmentCount in 1..600) { "تعداد اقساط باید بین ۱ تا ۶۰۰ باشد." }
        require(spec.downPaymentMinor in 0L until spec.principalMinor) { "پیش‌پرداخت باید کمتر از مبلغ قرارداد باشد." }
        require(spec.intervalDays >= 0) { "فاصله اقساط معتبر نیست." }
        require(spec.interestRateBasisPoints >= 0) { "نرخ سود نمی‌تواند منفی باشد." }
        require(spec.interestMode != InstallmentInterestMode.NONE || spec.interestRateBasisPoints == 0) {
            "برای روش بدون سود، نرخ سود باید صفر باشد."
        }

        val financed = spec.principalMinor - spec.downPaymentMinor
        require(financed > 0L) { "پس از پیش‌پرداخت، مبلغی برای قسط‌بندی باقی نمانده است." }
        val principalParts = principalParts(spec, financed)
        if (spec.pattern == InstallmentPattern.CUSTOM) {
            require(spec.customDueDates.size == spec.installmentCount) { "برای هر قسط باید تاریخ سررسید تعیین شود." }
            require(spec.customDueDates.all { Regex("\\d{4,}-\\d{2}-\\d{2}").matches(it) }) { "تاریخ‌های اقساط معتبر نیستند." }
            require(spec.customDueDates.zipWithNext().all { (a, b) -> b > a }) { "تاریخ سررسیدها باید به ترتیب صعودی و بدون تکرار باشند." }
        }
        val rows = mutableListOf<CalculatedInstallment>()
        fun dueDate(index: Int): String {
            val raw = if (spec.pattern == InstallmentPattern.CUSTOM)
                spec.customDueDates[index] else dueDateForPeriod(spec.firstDueDate, index, spec.intervalDays)
            return financeAdjustInstallmentDueDate(raw, spec.skipFridays, spec.holidayDates)
        }
        var outstanding = financed
        var totalInterest = 0L

        if (spec.interestMode == InstallmentInterestMode.REDUCING_BALANCE &&
            spec.pattern == InstallmentPattern.ANNUITY && spec.interestRateBasisPoints > 0) {
            val rate = BigDecimal(spec.interestRateBasisPoints).divide(BigDecimal(10_000), 12, RoundingMode.HALF_UP)
            val onePlus = BigDecimal.ONE.add(rate)
            val factor = onePlus.pow(spec.installmentCount)
            val payment = BigDecimal(financed).multiply(rate)
                .multiply(factor)
                .divide(factor.subtract(BigDecimal.ONE), 0, RoundingMode.HALF_UP)
                .longValueExact()
            repeat(spec.installmentCount) { index ->
                val interest = BigDecimal(outstanding).multiply(rate).setScale(0, RoundingMode.HALF_UP).longValueExact()
                val principal = if (index == spec.installmentCount - 1) outstanding
                    else (payment - interest).coerceIn(0L, outstanding)
                val total = safeAdd(principal, interest)
                rows += CalculatedInstallment(index + 1,
                    dueDate(index), principal, interest, total)
                outstanding -= principal
                totalInterest = safeAdd(totalInterest, interest)
            }
        } else {
            principalParts.forEachIndexed { index, principal ->
                val interest = when (spec.interestMode) {
                    InstallmentInterestMode.NONE -> 0L
                    InstallmentInterestMode.FLAT_PER_PERIOD -> BigDecimal(financed)
                        .multiply(BigDecimal(spec.interestRateBasisPoints))
                        .divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP)
                        .longValueExact()
                    InstallmentInterestMode.REDUCING_BALANCE -> BigDecimal(outstanding)
                        .multiply(BigDecimal(spec.interestRateBasisPoints))
                        .divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP)
                        .longValueExact()
                }
                rows += CalculatedInstallment(index + 1,
                    dueDate(index), principal, interest, safeAdd(principal, interest))
                outstanding -= principal
                totalInterest = safeAdd(totalInterest, interest)
            }
        }

        require(rows.zipWithNext().all { (a, b) -> b.dueDate > a.dueDate }) {
            "پس از اعمال تعطیلات، تاریخ دو قسط تکراری یا نامرتب شده است؛ تاریخ‌ها را اصلاح کن."
        }
        return InstallmentSchedule(
            contractPrincipalMinor = spec.principalMinor,
            downPaymentMinor = spec.downPaymentMinor,
            financedPrincipalMinor = financed,
            totalInterestMinor = totalInterest,
            totalPayableMinor = safeAdd(spec.downPaymentMinor, rows.fold(0L) { total, row -> safeAdd(total, row.totalMinor) }),
            installments = rows
        )
    }

    private fun principalParts(spec: InstallmentScheduleSpec, financed: Long): List<Long> {
        val count = spec.installmentCount
        if (financed == 0L) return List(count) { 0L }
        val parts = when (spec.pattern) {
            InstallmentPattern.CUSTOM -> {
                require(spec.customPrincipalAmounts.size == count) { "برای هر قسط باید یک مبلغ تعیین شود." }
                require(spec.customPrincipalAmounts.all { it > 0L }) { "مبلغ اقساط باید بیشتر از صفر باشد." }
                require(spec.customPrincipalAmounts.fold(0L) { total, amount -> Math.addExact(total, amount) } == financed) { "جمع مبالغ اقساط باید برابر مانده پس از پیش‌پرداخت باشد." }
                spec.customPrincipalAmounts
            }
            InstallmentPattern.STEPPED -> calculateSteppedInstallmentAmounts(
                count = count,
                regularMinor = spec.steppedRegularMinor,
                firstSpecialMinor = spec.steppedFirstMinor,
                annualDecreaseMinor = spec.steppedAnnualDecreaseMinor,
                interval = spec.steppedInterval,
                finalMinor = spec.steppedFinalMinor
            )
            InstallmentPattern.FINAL_BALLOON -> {
                require(count >= 2) { "قسط نهایی متفاوت به حداقل دو قسط نیاز دارد." }
                require(spec.finalBalloonMinor in 1L until financed) { "مبلغ قسط نهایی معتبر نیست." }
                splitEvenly(financed - spec.finalBalloonMinor, count - 1) + spec.finalBalloonMinor
            }
            InstallmentPattern.INCREASING, InstallmentPattern.DECREASING -> {
                require(spec.stepMinor >= 0L) { "گام تغییر اقساط معتبر نیست." }
                val steps = count.toLong() * (count - 1L) / 2L
                val adjustment = Math.multiplyExact(spec.stepMinor, steps)
                val first = if (spec.pattern == InstallmentPattern.INCREASING) Math.subtractExact(financed, adjustment)
                    else Math.addExact(financed, adjustment)
                require(first > 0L) { "گام تغییر انتخاب‌شده با مبلغ کل سازگار نیست." }
                val base = first / count
                val remainder = (first % count).toInt()
                List(count) { index ->
                    val stepped = if (spec.pattern == InstallmentPattern.INCREASING) {
                        safeAdd(base, Math.multiplyExact(spec.stepMinor, index.toLong()))
                    } else {
                        base - Math.multiplyExact(spec.stepMinor, index.toLong())
                    }
                    val carriesRemainder = if (spec.pattern == InstallmentPattern.INCREASING) index >= count - remainder
                        else index < remainder
                    stepped + if (carriesRemainder) 1L else 0L
                }.also { require(it.all { amount -> amount > 0L } && it.fold(0L) { total, amount -> Math.addExact(total, amount) } == financed) }
            }
            InstallmentPattern.EQUAL, InstallmentPattern.ANNUITY -> splitEvenly(financed, count)
        }
        require(parts.all { it >= 0L } && parts.fold(0L) { total, amount -> Math.addExact(total, amount) } == financed) { "جمع مبالغ اقساط با مبلغ قرارداد سازگار نیست." }
        return parts
    }

    private fun splitEvenly(amount: Long, count: Int): List<Long> {
        val base = amount / count
        val remainder = (amount % count).toInt()
        return List(count) { base + if (it < remainder) 1L else 0L }
    }

    private fun safeAdd(a: Long, b: Long): Long = Math.addExact(a, b)
}


/**
 * Builds a stepped schedule: one special installment at the start of each interval,
 * fixed regular installments between them, and an optional custom final installment.
 * All values are payment amounts in the selected currency's minor unit.
 */
fun calculateSteppedInstallmentAmounts(
    count: Int,
    regularMinor: Long,
    firstSpecialMinor: Long,
    annualDecreaseMinor: Long,
    interval: Int = 12,
    finalMinor: Long = 0L
): List<Long> {
    require(count in 1..600) { "تعداد اقساط باید بین ۱ تا ۶۰۰ باشد." }
    require(regularMinor > 0L && firstSpecialMinor > 0L) { "مبلغ قسط عادی و قسط ویژه باید بیشتر از صفر باشد." }
    require(annualDecreaseMinor >= 0L) { "میزان کاهش سالانه نمی‌تواند منفی باشد." }
    require(interval in 1..count) { "فاصله اقساط ویژه معتبر نیست." }
    require(finalMinor >= 0L) { "مبلغ قسط پایانی معتبر نیست." }
    val rows = List(count) { index ->
        when {
            index == count - 1 && finalMinor > 0L -> finalMinor
            index % interval == 0 -> Math.subtractExact(
                firstSpecialMinor,
                Math.multiplyExact(annualDecreaseMinor, (index / interval).toLong())
            )
            else -> regularMinor
        }
    }
    require(rows.all { it > 0L }) { "مبلغ یکی از اقساط پلکانی صفر یا منفی شده است." }
    return rows
}

/** Splits a remaining balance exactly; no minor unit is lost. */
fun distributeRemainingInstallmentBalance(totalMinor: Long, installmentCount: Int): List<Long> {
    require(totalMinor >= 0L) { "مانده بدهی نمی‌تواند منفی باشد." }
    require(installmentCount in 0..360) { "تعداد اقساط معتبر نیست." }
    if (installmentCount == 0) {
        require(totalMinor == 0L) { "برای مانده بدهی، حداقل یک قسط لازم است." }
        return emptyList()
    }
    require(totalMinor >= installmentCount.toLong()) { "مانده بدهی برای این تعداد قسط کافی نیست." }
    return List(installmentCount) { index ->
        totalMinor / installmentCount + if (index < (totalMinor % installmentCount).toInt()) 1L else 0L
    }
}

enum class InstallmentPaymentAllocationPolicy {
    OLDEST_DUE_FIRST,
    INSTALLMENT_ORDER
}

data class InstallmentPaymentTarget(
    val commitmentId: String,
    val part: Int,
    val dueDate: String,
    val remainingMinor: Long
)

data class InstallmentPaymentAllocation(
    val commitmentId: String,
    val amountMinor: Long
)

data class InstallmentPaymentAllocationResult(
    val allocations: List<InstallmentPaymentAllocation>,
    val unallocatedMinor: Long
)

/** Allocates one real payment across several scheduled installments without duplicating cash movement. */
fun allocateInstallmentPayment(
    amountMinor: Long,
    targets: List<InstallmentPaymentTarget>,
    policy: InstallmentPaymentAllocationPolicy = InstallmentPaymentAllocationPolicy.OLDEST_DUE_FIRST
): InstallmentPaymentAllocationResult {
    require(amountMinor > 0L) { "مبلغ پرداخت باید بیشتر از صفر باشد." }
    require(targets.all { it.commitmentId.isNotBlank() && it.remainingMinor >= 0L }) {
        "اطلاعات اقساط برای تخصیص پرداخت معتبر نیست."
    }
    require(targets.map { it.commitmentId }.distinct().size == targets.size) {
        "هر قسط باید فقط یک‌بار در فهرست تخصیص باشد."
    }
    val ordered = when (policy) {
        InstallmentPaymentAllocationPolicy.OLDEST_DUE_FIRST -> targets.sortedWith(
            compareBy<InstallmentPaymentTarget> { it.dueDate.isBlank() }
                .thenBy { it.dueDate }
                .thenBy { it.part }
                .thenBy { it.commitmentId }
        )
        InstallmentPaymentAllocationPolicy.INSTALLMENT_ORDER -> targets.sortedWith(
            compareBy<InstallmentPaymentTarget> { it.part }
                .thenBy { it.dueDate }
                .thenBy { it.commitmentId }
        )
    }
    var remaining = amountMinor
    val allocations = mutableListOf<InstallmentPaymentAllocation>()
    ordered.forEach { target ->
        if (remaining > 0L && target.remainingMinor > 0L) {
            val applied = minOf(remaining, target.remainingMinor)
            allocations += InstallmentPaymentAllocation(target.commitmentId, applied)
            remaining -= applied
        }
    }
    return InstallmentPaymentAllocationResult(allocations, remaining)
}

/** Validates a user-selected allocation map before any account transaction is written. */
fun validateManualInstallmentAllocations(
    amountMinor: Long,
    targets: List<InstallmentPaymentTarget>,
    allocations: List<InstallmentPaymentAllocation>,
    allowUnallocated: Boolean = false
): List<InstallmentPaymentAllocation> {
    require(amountMinor > 0L) { "مبلغ پرداخت باید بیشتر از صفر باشد." }
    require(allocations.isNotEmpty()) { "حداقل یک قسط را برای تخصیص انتخاب کن." }
    require(allocations.all { it.amountMinor > 0L }) { "مبلغ تخصیص هر قسط باید بیشتر از صفر باشد." }
    require(allocations.map { it.commitmentId }.distinct().size == allocations.size) {
        "یک قسط را دوبار انتخاب کرده‌ای."
    }
    val targetById = targets.associateBy { it.commitmentId }
    allocations.forEach { allocation ->
        val target = targetById[allocation.commitmentId] ?: error("یکی از اقساط انتخاب‌شده پیدا نشد.")
        require(allocation.amountMinor <= target.remainingMinor) { "مبلغ تخصیص از مانده قسط بیشتر است." }
    }
    val allocatedTotal = allocations.fold(0L) { total, item -> Math.addExact(total, item.amountMinor) }
    require(allocatedTotal <= amountMinor && (allowUnallocated || allocatedTotal == amountMinor)) {
        "جمع مبالغ تخصیص نمی‌تواند از مبلغ پرداخت بیشتر باشد و باید مازاد مجاز باشد."
    }
    return allocations.sortedBy { targetById[it.commitmentId]?.part ?: Int.MAX_VALUE }
}
