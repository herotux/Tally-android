package app.chobkhat.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class TallyBalanceCalculatorTest {
    @Test
    fun appliesExpenseIncomeAdjustmentAndLoanDirections() {
        val result = TallyBalanceCalculator.calculate(
            openingBalances = mapOf("wallet" to 1_000L, "bank" to 5_000L),
            movements = listOf(
                TallyBalanceMovement("wallet", "expense", 250L),
                TallyBalanceMovement("wallet", "income", 100L),
                TallyBalanceMovement("wallet", "adjust", -50L),
                TallyBalanceMovement("bank", "loan", 700L, direction = "in"),
                TallyBalanceMovement("bank", "loan", 200L, direction = "out")
            )
        )

        assertEquals(800L, result["wallet"])
        assertEquals(5_500L, result["bank"])
    }

    @Test
    fun transferDebitsSourceAndCreditsDestinationAmount() {
        val result = TallyBalanceCalculator.calculate(
            openingBalances = mapOf("source" to 2_000L, "destination" to 300L),
            movements = listOf(
                TallyBalanceMovement(
                    accountId = "source",
                    kind = "transfer",
                    amount = 1_000L,
                    destinationAccountId = "destination",
                    destinationAmount = 970L
                )
            )
        )

        assertEquals(1_000L, result["source"])
        assertEquals(1_270L, result["destination"])
    }

    @Test
    fun missingTransferDestinationDoesNotCreateAnAccount() {
        val result = TallyBalanceCalculator.calculate(
            openingBalances = mapOf("source" to 2_000L),
            movements = listOf(
                TallyBalanceMovement("source", "transfer", 500L, destinationAccountId = "missing")
            )
        )

        assertEquals(mapOf("source" to 1_500L), result)
    }
}
