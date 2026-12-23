package app.chobkhat.data.local

import app.chobkhat.core.date.financeNextMonth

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
    val unappliedPaymentMinor: Long,
    val monthlyReminderDate: String?,
    val monthlyReminderAmountMinor: Long
)

/**
 * Cash impact of a loan ledger entry. A borrow draw's charges are owed on top,
 * not deducted from the cash received; only its repayment transfer charge is
 * an additional cash outflow. A lending draw's transfer charge is paid up front.
 */
fun financialLoanAccountImpact(
    kind: String,
    entryKind: String,
    amountMinor: Long,
    feeMinor: Long = 0L,
    extraMinor: Long = 0L
): Long = when (entryKind) {
    "draw" -> if (kind == "lend") -(amountMinor + feeMinor) else amountMinor
    "payment" -> if (kind == "lend") amountMinor + extraMinor else -(amountMinor + feeMinor)
    else -> 0L
}

object FinancialLoanCalculator {
    fun calculate(
        entries: List<FinancialLoanEntryEntity>,
        today: String,
        monthlyReminderFor: (String) -> String = { financeNextMonth(it, 1) }
    ): FinancialLoanBalance {
        val draws = entries.asSequence()
            .filter { it.entryKind == "draw" }
            .sortedWith(compareBy<FinancialLoanEntryEntity> { it.dateValue }
                .thenBy { it.createdAt }.thenBy { it.id })
            .toList()

        // Tally allocates to dated draws first (earliest due date), then undated draws.
        // Ties retain the original oldest-draw order.
        val allocationOrder = draws.sortedWith(
            compareBy<FinancialLoanEntryEntity> { if (it.dueDate.isBlank()) 1 else 0 }
                .thenBy { it.dueDate }
                .thenBy { it.dateValue }
                .thenBy { it.createdAt }
                .thenBy { it.id }
        )
        val payments = entries.asSequence()
            .filter { it.entryKind != "draw" }
            .sortedWith(compareBy<FinancialLoanEntryEntity> { it.dateValue }
                .thenBy { it.createdAt }.thenBy { it.id })
            .toList()

        val balances = draws.map { draw ->
            val owed = safeAdd(draw.amountMinor, draw.feeMinor, draw.extraMinor)
            FinancialLoanDrawBalance(draw, owed, 0L, owed)
        }.toMutableList()
        val indexById = balances.mapIndexed { index, item -> item.draw.id to index }.toMap()

        fun allocate(available: Long, eligibleOnOrBefore: String?): Long {
            var credit = available
            for (draw in allocationOrder) {
                if (credit <= 0L) break
                if (eligibleOnOrBefore != null && draw.dateValue > eligibleOnOrBefore) continue
                val index = indexById[draw.id] ?: continue
                val current = balances[index]
                if (current.remainingMinor <= 0L) continue
                val applied = minOf(credit, current.remainingMinor)
                balances[index] = current.copy(
                    paidMinor = safeAdd(current.paidMinor, applied),
                    remainingMinor = current.remainingMinor - applied
                )
                credit -= applied
            }
            return credit
        }

        // Payments made before a later draw remain as credit and are applied when
        // that draw exists, matching Tally's loan ledger behaviour.
        var credit = 0L
        payments.forEach { payment ->
            credit = safeAdd(credit, payment.amountMinor.coerceAtLeast(0L))
            credit = allocate(credit, payment.dateValue)
        }
        credit = allocate(credit, null)

        val total = balances.fold(0L) { acc, item -> safeAdd(acc, item.originalOwedMinor) }
        val left = balances.fold(0L) { acc, item -> safeAdd(acc, item.remainingMinor) }
        val paid = payments.fold(0L) { acc, item -> safeAdd(acc, item.amountMinor.coerceAtLeast(0L)) }

        val datedOutstanding = balances.filter { it.remainingMinor > 0L && it.draw.dueDate.isNotBlank() }
            .sortedWith(compareBy<FinancialLoanDrawBalance> { it.draw.dueDate }
                .thenBy { it.draw.dateValue }.thenBy { it.draw.createdAt })
        val next = datedOutstanding.firstOrNull()
        val dueThrough = next?.draw?.dueDate?.let { if (it > today) it else today }
        val dueAmount = if (dueThrough == null) 0L else datedOutstanding.asSequence()
            .filter { it.draw.dueDate <= dueThrough }
            .fold(0L) { acc, item -> safeAdd(acc, item.remainingMinor) }
        val overdue = datedOutstanding.asSequence()
            .filter { it.draw.dueDate < today }
            .fold(0L) { acc, item -> safeAdd(acc, item.remainingMinor) }

        // Tally's monthly fallback is a reminder, not a contractual due date.
        // It is based on the oldest still-outstanding undated draw, only when
        // no dated outstanding draw remains.
        val undatedOutstanding = balances.filter { it.remainingMinor > 0L && it.draw.dueDate.isBlank() }
            .sortedWith(compareBy<FinancialLoanDrawBalance> { it.draw.dateValue }
                .thenBy { it.draw.createdAt })
        val reminderDate = if (next == null) undatedOutstanding.firstOrNull()?.draw?.dateValue
            ?.let(monthlyReminderFor) else null
        val reminderAmount = if (reminderDate != null) undatedOutstanding.fold(0L) { acc, item ->
            safeAdd(acc, item.remainingMinor)
        } else 0L

        return FinancialLoanBalance(
            totalOwedMinor = total,
            totalPaidMinor = paid,
            remainingMinor = left,
            draws = balances,
            nextDueDate = next?.draw?.dueDate,
            nextDueAmountMinor = dueAmount,
            overdueAmountMinor = overdue,
            unappliedPaymentMinor = credit,
            monthlyReminderDate = reminderDate,
            monthlyReminderAmountMinor = reminderAmount
        )
    }

    private fun safeAdd(a: Long, b: Long, c: Long = 0L): Long {
        val first = if (b > 0L && a > Long.MAX_VALUE - b) Long.MAX_VALUE
            else if (b < 0L && a < Long.MIN_VALUE - b) Long.MIN_VALUE else a + b
        return if (c > 0L && first > Long.MAX_VALUE - c) Long.MAX_VALUE
            else if (c < 0L && first < Long.MIN_VALUE - c) Long.MIN_VALUE else first + c
    }
}
