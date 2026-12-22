package app.chobkhat.data.local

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
    val overdueAmountMinor: Long
)

object FinancialLoanCalculator {
    fun calculate(
        entries: List<FinancialLoanEntryEntity>,
        today: String
    ): FinancialLoanBalance {
        val draws = entries.asSequence()
            .filter { it.entryKind == "draw" }
            .sortedWith(compareBy<FinancialLoanEntryEntity> { it.dueDate.ifBlank { "9999-99-99" } }
                .thenBy { it.dateValue }.thenBy { it.createdAt }.thenBy { it.id })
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
        payments.forEach { payment ->
            var unapplied = payment.amountMinor.coerceAtLeast(0L)
            for (index in balances.indices) {
                if (unapplied == 0L) break
                val current = balances[index]
                if (current.remainingMinor <= 0L) continue
                val applied = minOf(unapplied, current.remainingMinor)
                balances[index] = current.copy(
                    paidMinor = safeAdd(current.paidMinor, applied),
                    remainingMinor = current.remainingMinor - applied
                )
                unapplied -= applied
            }
        }

        val total = balances.fold(0L) { acc, item -> safeAdd(acc, item.originalOwedMinor) }
        val left = balances.fold(0L) { acc, item -> safeAdd(acc, item.remainingMinor) }
        val paid = total - left
        val dueRows = balances.filter { it.remainingMinor > 0L && it.draw.dueDate.isNotBlank() }
            .sortedWith(compareBy<FinancialLoanDrawBalance> { it.draw.dueDate }
                .thenBy { it.draw.dateValue }.thenBy { it.draw.createdAt })

        val next = dueRows.firstOrNull()
        val overdue = dueRows.asSequence()
            .filter { it.draw.dueDate <= today }
            .fold(0L) { acc, item -> safeAdd(acc, item.remainingMinor) }

        return FinancialLoanBalance(
            totalOwedMinor = total,
            totalPaidMinor = paid,
            remainingMinor = left,
            draws = balances,
            nextDueDate = next?.draw?.dueDate,
            nextDueAmountMinor = next?.remainingMinor ?: 0L,
            overdueAmountMinor = overdue
        )
    }

    private fun safeAdd(a: Long, b: Long, c: Long = 0L): Long {
        val first = if (b > 0L && a > Long.MAX_VALUE - b) Long.MAX_VALUE
            else if (b < 0L && a < Long.MIN_VALUE - b) Long.MIN_VALUE else a + b
        return if (c > 0L && first > Long.MAX_VALUE - c) Long.MAX_VALUE
            else if (c < 0L && first < Long.MIN_VALUE - c) Long.MIN_VALUE else first + c
    }
}
