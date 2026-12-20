package app.chobkhat.data.local

internal data class TallyBalanceMovement(
    val accountId: String,
    val kind: String,
    val amount: Long,
    val direction: String = "",
    val destinationAccountId: String? = null,
    val destinationAmount: Long? = null
)

/** Mirrors Tally's applyEntry() rules for account balances. */
internal object TallyBalanceCalculator {
    fun calculate(
        openingBalances: Map<String, Long>,
        movements: List<TallyBalanceMovement>
    ): Map<String, Long> {
        val balances = openingBalances.toMutableMap()
        movements.forEach { entry ->
            if (entry.accountId !in balances) return@forEach
            when (entry.kind.lowercase()) {
                "expense" -> balances[entry.accountId] = balances.getValue(entry.accountId) - entry.amount
                "income", "adjust" -> balances[entry.accountId] = balances.getValue(entry.accountId) + entry.amount
                "transfer" -> {
                    balances[entry.accountId] = balances.getValue(entry.accountId) - entry.amount
                    val destination = entry.destinationAccountId
                    if (destination != null && destination in balances) {
                        balances[destination] = balances.getValue(destination) +
                            (entry.destinationAmount ?: entry.amount)
                    }
                }
                "loan" -> {
                    val delta = if (entry.direction == "in") entry.amount else -entry.amount
                    balances[entry.accountId] = balances.getValue(entry.accountId) + delta
                }
            }
        }
        return balances
    }
}
