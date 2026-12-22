package app.chobkhat.data.local

import app.chobkhat.core.date.financeNextMonth

/**
 * Deterministic loan ledger calculation.
 *
 * Draw add-ons are part of the amount owed. Payment add-ons are cash-flow
 * adjustments and do not silently reduce principal. Payments are allocated
 * to the oldest outstanding draw first, using due date and then draw date.
 */
data class FinancialLoanDrawBalance(
    val draw: FinancialLoanEntryEntity,
    val originalOwedMinor: Long,
    val paidMinor: Long,
    val remainingMinor: Long
)

data class FinancialLoanBalance(
    val totalOwedMinor: Long,
    val totalPaidMinor: Long,
    val remainingMinor: Long,
    val draws: List<FinancialLoanDrawBalance>,
    val nextDueDate: String?,
    val nextDueAmountMinor: Long,
    val overdueAmountMinor: Long,
    val unappliedPaymentMinor: Long
)

object FinancialLoanCalculator {
    fun calculate(
        entries: List<FinancialLoanEntryEntity>,
        today: String
    ): FinancialLoanBalance {
        val draws = entries.asSequence()
            .filter { it.entryKind == "draw" }
            .sortedWith(compareBy<FinancialLoanEntryEntity> {
                it.dueDate.ifBlank { financeNextMonth(it.dateValue, 1) }
            }.thenBy { it.dateValue }.thenBy { it.createdAt }.thenBy { it.id })
            .toList()

        val payments = entries.asSequence()
            .filter { it.entryKind != "draw" }
            .sortedWith(compareBy<FinancialLoanEntryEntity> { it.dateValue }
                .thenBy { it.createdAt }.thenBy { it.id })
            .toList()

        val balances = draws.map { draw ->
            val owed = safeAdd(draw.amountMinor, draw.feeMinor, draw.extraMinor)
            FinancialLoanDrawBalance(draw, owed, 0L, owed)
        }.toMutableList()

        // Each payment is applied to the earliest due outstanding draw. This
        // allocation is recalculated from the ledger, so edits/deletions cannot
        // leave stale allocation references behind.
        var unappliedTotal = 0L
        payments.forEach { payment ->
            var unapplied = payment.amountMinor.coerceAtLeast(0L)
            for (index in balances.indices) {
                if (unapplied == 0L) break
                val current = balances[index]
                // A repayment cannot settle a draw that did not exist yet.
                if (current.draw.dateValue > payment.dateValue) continue
                if (current.remainingMinor <= 0L) continue
                val applied = minOf(unapplied, current.remainingMinor)
                balances[index] = current.copy(
                    paidMinor = safeAdd(current.paidMinor, applied),
                    remainingMinor = current.remainingMinor - applied
                )
                unapplied -= applied
            }
            unappliedTotal = safeAdd(unappliedTotal, unapplied)
        }

        val total = balances.fold(0L) { acc, item -> safeAdd(acc, item.originalOwedMinor) }
        val left = balances.fold(0L) { acc, item -> safeAdd(acc, item.remainingMinor) }
        val paid = total - left
        // Tally's fallback reminder for a draw without an explicit due date is
        // one month after that draw. Keep the original stored dueDate untouched.
        val dueRows = balances.filter { it.remainingMinor > 0L }
            .map { item ->
                item to item.draw.dueDate.ifBlank { financeNextMonth(item.draw.dateValue, 1) }
            }
            .sortedWith(compareBy<Pair<FinancialLoanDrawBalance, String>> { it.second }
                .thenBy { it.first.draw.dateValue }.thenBy { it.first.draw.createdAt })

        val next = dueRows.firstOrNull()
        val overdue = dueRows.asSequence()
             .filter { it.second.isNotBlank() && it.second < today }
            .fold(0L) { acc, item -> safeAdd(acc, item.first.remainingMinor) }

        return FinancialLoanBalance(
            totalOwedMinor = total,
            totalPaidMinor = paid,
            remainingMinor = left,
            draws = balances,
            nextDueDate = next?.second,
            nextDueAmountMinor = next?.first?.remainingMinor ?: 0L,
            overdueAmountMinor = overdue,
            unappliedPaymentMinor = unappliedTotal
        )
    }

    private fun safeAdd(a: Long, b: Long, c: Long = 0L): Long {
        val first = if (b > 0L && a > Long.MAX_VALUE - b) Long.MAX_VALUE
            else if (b < 0L && a < Long.MIN_VALUE - b) Long.MIN_VALUE else a + b
        return if (c > 0L && first > Long.MAX_VALUE - c) Long.MAX_VALUE
            else if (c < 0L && first < Long.MIN_VALUE - c) Long.MIN_VALUE else first + c
    }
}
