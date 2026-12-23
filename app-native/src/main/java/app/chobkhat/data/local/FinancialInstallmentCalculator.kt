package app.chobkhat.data.local

import java.math.BigDecimal
import java.math.RoundingMode

enum class InstallmentPattern {
    EQUAL,
    INCREASING,
    DECREASING,
    CUSTOM,
    FINAL_BALLOON,
    ANNUITY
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
    val interestMode: InstallmentInterestMode = InstallmentInterestMode.NONE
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
        require(spec.downPaymentMinor in 0L..spec.principalMinor) { "پیش‌پرداخت معتبر نیست." }
        require(spec.intervalDays >= 0) { "فاصله اقساط معتبر نیست." }
        require(spec.interestRateBasisPoints >= 0) { "نرخ سود نمی‌تواند منفی باشد." }
        require(spec.interestMode != InstallmentInterestMode.NONE || spec.interestRateBasisPoints == 0) {
            "برای روش بدون سود، نرخ سود باید صفر باشد."
        }

        val financed = spec.principalMinor - spec.downPaymentMinor
        require(financed > 0L || spec.installmentCount == 1) { "پس از پیش‌پرداخت، مبلغی برای قسط‌بندی باقی نمانده است." }
        val principalParts = principalParts(spec, financed)
        if (spec.pattern == InstallmentPattern.CUSTOM) {
            require(spec.customDueDates.size == spec.installmentCount) { "برای هر قسط باید تاریخ سررسید تعیین شود." }
            require(spec.customDueDates.all { Regex("\\d{4,}-\\d{2}-\\d{2}").matches(it) }) { "تاریخ‌های اقساط معتبر نیستند." }
            require(spec.customDueDates.zipWithNext().all { (a, b) -> b >= a }) { "تاریخ سررسیدها باید به ترتیب صعودی باشند." }
        }
        val rows = mutableListOf<CalculatedInstallment>()
        fun dueDate(index: Int): String = if (spec.pattern == InstallmentPattern.CUSTOM)
            spec.customDueDates[index] else dueDateForPeriod(spec.firstDueDate, index, spec.intervalDays)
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

        return InstallmentSchedule(
            contractPrincipalMinor = spec.principalMinor,
            downPaymentMinor = spec.downPaymentMinor,
            financedPrincipalMinor = financed,
            totalInterestMinor = totalInterest,
            totalPayableMinor = safeAdd(spec.downPaymentMinor, rows.sumOf { it.totalMinor }),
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
                require(spec.customPrincipalAmounts.sum() == financed) { "جمع مبالغ اقساط باید برابر مانده پس از پیش‌پرداخت باشد." }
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
                val first = if (spec.pattern == InstallmentPattern.INCREASING) financed - adjustment
                    else financed + adjustment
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
                }.also { require(it.all { amount -> amount > 0L } && it.sum() == financed) }
            }
            InstallmentPattern.EQUAL, InstallmentPattern.ANNUITY -> splitEvenly(financed, count)
        }
        require(parts.all { it >= 0L } && parts.sum() == financed) { "جمع مبالغ اقساط با مبلغ قرارداد سازگار نیست." }
        return parts
    }

    private fun splitEvenly(amount: Long, count: Int): List<Long> {
        val base = amount / count
        val remainder = (amount % count).toInt()
        return List(count) { base + if (it < remainder) 1L else 0L }
    }

    private fun safeAdd(a: Long, b: Long): Long = Math.addExact(a, b)
}
