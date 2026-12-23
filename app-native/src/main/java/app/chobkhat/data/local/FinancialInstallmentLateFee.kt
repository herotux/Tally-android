package app.chobkhat.data.local

import java.math.BigDecimal
import java.math.RoundingMode

enum class InstallmentLateFeeMode {
    NONE,
    FIXED_PER_INSTALLMENT,
    PERCENT_PER_STARTED_MONTH
}

/**
 * Computes a transparent, non-compounding late fee on the originally scheduled installment.
 * Partial payments reduce the remaining principal due, but do not retroactively erase an already
 * accrued fee. The caller supplies overdue days after validating the Jalali dates.
 */
fun calculateInstallmentLateFeeMinor(
    scheduledAmountMinor: Long,
    overdueDays: Int,
    graceDays: Int,
    mode: InstallmentLateFeeMode,
    fixedFeeMinor: Long = 0L,
    rateBasisPointsPerMonth: Int = 0,
    capMinor: Long = 0L
): Long {
    require(scheduledAmountMinor >= 0L) { "مبلغ قسط معتبر نیست." }
    require(overdueDays >= 0) { "روزهای دیرکرد معتبر نیست." }
    require(graceDays >= 0) { "مهلت ارفاقی معتبر نیست." }
    require(fixedFeeMinor >= 0L && rateBasisPointsPerMonth >= 0 && capMinor >= 0L) {
        "تنظیم جریمه دیرکرد معتبر نیست."
    }
    val billableDays = (overdueDays - graceDays).coerceAtLeast(0)
    if (billableDays == 0 || mode == InstallmentLateFeeMode.NONE) return 0L
    val raw = when (mode) {
        InstallmentLateFeeMode.NONE -> 0L
        InstallmentLateFeeMode.FIXED_PER_INSTALLMENT -> fixedFeeMinor
        InstallmentLateFeeMode.PERCENT_PER_STARTED_MONTH -> {
            val startedMonths = (billableDays + 29) / 30
            BigDecimal(scheduledAmountMinor)
                .multiply(BigDecimal(rateBasisPointsPerMonth))
                .multiply(BigDecimal(startedMonths))
                .divide(BigDecimal(10_000), 0, RoundingMode.HALF_UP)
                .longValueExact()
        }
    }
    return if (capMinor > 0L) minOf(raw, capMinor) else raw
}
