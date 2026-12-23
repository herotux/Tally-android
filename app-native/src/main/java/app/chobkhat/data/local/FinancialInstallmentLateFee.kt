package app.chobkhat.data.local

import java.math.BigDecimal
import java.math.RoundingMode
import app.chobkhat.core.date.financeDateMillis
import org.json.JSONObject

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


/** Reads the saved policy from one installment and calculates its fee as of a Jalali date. */
fun installmentLateFeeForRow(
    row: FinancialCommitmentEntity,
    today: String,
    includeSettled: Boolean = false
): Long {
    val payload = runCatching { JSONObject(row.payloadJson) }.getOrDefault(JSONObject())
    val effectiveToday = if (row.status == "done" && !includeSettled) row.settledAt.ifBlank { today } else today
    val dueMillis = financeDateMillis(row.dueDate) ?: return 0L
    val todayMillis = financeDateMillis(effectiveToday) ?: return 0L
    val overdueDays = ((todayMillis - dueMillis) / 86_400_000L).toInt().coerceAtLeast(0)
    val mode = when (payload.optString("lateFeeMode", "none")) {
        "fixed" -> InstallmentLateFeeMode.FIXED_PER_INSTALLMENT
        "monthly" -> InstallmentLateFeeMode.PERCENT_PER_STARTED_MONTH
        else -> InstallmentLateFeeMode.NONE
    }
    return calculateInstallmentLateFeeMinor(
        scheduledAmountMinor = row.amountMinor,
        overdueDays = overdueDays,
        graceDays = payload.optInt("lateFeeGraceDays", 0).coerceAtLeast(0),
        mode = mode,
        fixedFeeMinor = payload.optLong("lateFeeFixedMinor", 0L).coerceAtLeast(0L),
        rateBasisPointsPerMonth = payload.optInt("lateFeeRateBasisPoints", 0).coerceAtLeast(0),
        capMinor = payload.optLong("lateFeeCapMinor", 0L).coerceAtLeast(0L)
    )
}

fun installmentTotalDueMinor(
    row: FinancialCommitmentEntity,
    today: String,
    includeSettled: Boolean = false
): Long = Math.addExact(row.amountMinor, installmentLateFeeForRow(row, today, includeSettled))

fun installmentIsOverdue(row: FinancialCommitmentEntity, today: String): Boolean {
    if (row.status == "done" || row.status == "cancelled" || row.status == "returned") return false
    val dueMillis = financeDateMillis(row.dueDate) ?: return false
    val todayMillis = financeDateMillis(today) ?: return false
    val overdueDays = ((todayMillis - dueMillis) / 86_400_000L).toInt().coerceAtLeast(0)
    val graceDays = runCatching { JSONObject(row.payloadJson).optInt("lateFeeGraceDays", 0) }
        .getOrDefault(0).coerceAtLeast(0)
    return overdueDays > graceDays
}
