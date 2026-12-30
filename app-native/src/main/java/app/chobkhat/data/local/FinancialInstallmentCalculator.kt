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
    /** Interest rate in basis points per installment period; 100 bps = 1%. */
    val interestRateBasisPoints: Int = 0,
    val interestMode: InstallmentInterestMode = InstallmentInterestMode.NONE,
    val skipFridays: Boolean = false,
    val holidayDates: Set<String> = emptySet(),
    val steppedRegularMinor: Long = 0L,
    val steppedFirstAnnualMinor: Long = 0L,
    val steppedAnnualDecreaseMinor: Long = 0L,
    val steppedInterval: Int = 12,
    val steppedFinalMinor: Long = 0L,
    /** Annual fee rate in basis points for the bank-style stepped loan schedule. */
    val steppedAnnualFeeRateBasisPoints: Int = 0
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
        require(spec.steppedAnnualFeeRateBasisPoints in 0..10_000) { "نرخ کارمزد سالانه باید بین صفر تا ۱۰۰ درصد باشد." }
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

        if (spec.pattern == InstallmentPattern.STEPPED) {
            val payments = steppedPaymentAmounts(spec)
            principalParts.forEachIndexed { index, principal ->
                val payment = payments[index]
                require(payment >= principal) { "جمع اقساط پلکانی از اصل قرارداد کمتر است." }
                val interest = payment - principal
                rows += CalculatedInstallment(index + 1, dueDate(index), principal, interest, payment)
                outstanding -= principal
                totalInterest = safeAdd(totalInterest, interest)
            }
        } else if (spec.interestMode == InstallmentInterestMode.REDUCING_BALANCE &&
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
            InstallmentPattern.STEPPED -> if (spec.steppedAnnualFeeRateBasisPoints > 0) {
                steppedLoanPrincipalParts(spec, financed)
            } else {
                allocatePrincipalByPaymentWeights(financed, steppedPaymentAmounts(spec))
            }
            InstallmentPattern.EQUAL, InstallmentPattern.ANNUITY -> splitEvenly(financed, count)
        }
        require(parts.all { it >= 0L } && parts.fold(0L) { total, amount -> Math.addExact(total, amount) } == financed) { "جمع مبالغ اقساط با مبلغ قرارداد سازگار نیست." }
        return parts
    }

    private fun steppedLoanPrincipalParts(spec: InstallmentScheduleSpec, financed: Long): List<Long> {
        require(spec.steppedInterval in 2..spec.installmentCount) { "فاصله اقساط ویژه باید حداقل ۲ و حداکثر برابر تعداد اقساط باشد." }
        val specialCount = (spec.installmentCount - 1) / spec.steppedInterval + 1
        val regularCount = spec.installmentCount - specialCount
        require(regularCount > 0) { "برای این الگو باید حداقل یک قسط عادی وجود داشته باشد." }
        val regularParts = splitEvenly(financed, regularCount).iterator()
        return List(spec.installmentCount) { index ->
            if (index % spec.steppedInterval == 0) 0L else regularParts.next()
        }
    }

    private fun steppedPaymentAmounts(spec: InstallmentScheduleSpec): List<Long> {
        if (spec.steppedAnnualFeeRateBasisPoints > 0) {
            val principalParts = steppedLoanPrincipalParts(spec, spec.principalMinor - spec.downPaymentMinor)
            var outstanding = spec.principalMinor - spec.downPaymentMinor
            return principalParts.mapIndexed { index, principal ->
                val fee = if (index % spec.steppedInterval == 0) {
                    BigDecimal(outstanding).multiply(BigDecimal(spec.steppedAnnualFeeRateBasisPoints))
                        .divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP).longValueExact()
                } else 0L
                val payment = safeAdd(principal, fee)
                outstanding -= principal
                payment
            }.also { payments -> require(payments.all { it > 0L }) { "مبلغ یکی از اقساط صفر شده است؛ نرخ یا مبلغ قرارداد را بررسی کن." } }
        }
        require(spec.steppedRegularMinor > 0L) { "مبلغ قسط عادی باید بیشتر از صفر باشد." }
        require(spec.steppedFirstAnnualMinor > 0L) { "مبلغ قسط ویژه سال اول باید بیشتر از صفر باشد." }
        require(spec.steppedAnnualDecreaseMinor >= 0L) { "میزان کاهش سالانه معتبر نیست." }
        require(spec.steppedFinalMinor >= 0L) { "مبلغ قسط پایانی معتبر نیست." }
        require(spec.steppedInterval in 1..spec.installmentCount) { "فاصله اقساط ویژه معتبر نیست." }
        return List(spec.installmentCount) { index ->
            when {
                index == spec.installmentCount - 1 && spec.steppedFinalMinor > 0L -> spec.steppedFinalMinor
                index % spec.steppedInterval == 0 -> {
                    val amount = BigDecimal(spec.steppedFirstAnnualMinor)
                        .subtract(BigDecimal(spec.steppedAnnualDecreaseMinor)
                            .multiply(BigDecimal(index / spec.steppedInterval)))
                    require(amount > BigDecimal.ZERO) { "مبلغ قسط ویژه در یکی از سال‌ها صفر یا منفی می‌شود." }
                    amount.longValueExact()
                }
                else -> spec.steppedRegularMinor
            }
        }.also { payments ->
            require(payments.all { it > 0L }) { "مبلغ هیچ‌یک از اقساط نباید صفر یا منفی باشد." }
            val total = payments.fold(0L) { sum, value -> Math.addExact(sum, value) }
            require(total >= spec.principalMinor - spec.downPaymentMinor) {
                "جمع اقساط پلکانی نباید از اصل بدهی پس از پیش‌پرداخت کمتر باشد."
            }
        }
    }

    private fun allocatePrincipalByPaymentWeights(principal: Long, payments: List<Long>): List<Long> {
        val total = payments.fold(java.math.BigInteger.ZERO) { sum, value ->
            sum.add(java.math.BigInteger.valueOf(value))
        }
        val principalBig = java.math.BigInteger.valueOf(principal)
        val allocations = payments.mapIndexed { index, payment ->
            val division = principalBig.multiply(java.math.BigInteger.valueOf(payment))
                .divideAndRemainder(total)
            Triple(index, division[0].longValueExact(), division[1])
        }
        val result = allocations.map { it.second }.toMutableList()
        var remainder = principal - result.sum()
        allocations.sortedWith(compareByDescending<Triple<Int, Long, java.math.BigInteger>> { it.third }
            .thenBy { it.first }).take(remainder.toInt()).forEach { result[it.first]++ }
        require(result.all { it > 0L } && result.sum() == principal) {
            "اصل قرارداد برای تعداد اقساط انتخاب‌شده کافی نیست."
        }
        return result
    }

    private fun splitEvenly(amount: Long, count: Int): List<Long> {
        val base = amount / count
        val remainder = (amount % count).toInt()
        return List(count) { base + if (it < remainder) 1L else 0L }
    }

    private fun safeAdd(a: Long, b: Long): Long = Math.addExact(a, b)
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
