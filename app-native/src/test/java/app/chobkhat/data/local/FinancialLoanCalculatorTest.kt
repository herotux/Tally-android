package app.chobkhat.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class FinancialLoanCalculatorTest {
    private fun draw(id: String, amount: Long, due: String, date: String = "1405-01-01") =
        FinancialLoanEntryEntity(id, "loan", "draw", amount, "account", date, dueDate = due)

    private fun payment(id: String, amount: Long, date: String = "1405-02-01") =
        FinancialLoanEntryEntity(id, "loan", "payment", amount, "account", date)

    @Test
    fun allocatesPaymentToOldestDueDrawFirst() {
        val result = FinancialLoanCalculator.calculate(
            listOf(
                draw("later", 700, "1405-03-01"),
                draw("earlier", 300, "1405-02-01"),
                payment("pay", 350)
            ),
            "1405-02-15"
        )

        assertEquals(650L, result.remainingMinor)
        assertEquals(300L, result.draws.first { it.draw.id == "earlier" }.paidMinor)
        assertEquals(50L, result.draws.first { it.draw.id == "later" }.paidMinor)
        assertEquals("1405-03-01", result.nextDueDate)
        assertEquals(0L, result.overdueAmountMinor)
    }

    @Test
    fun includesDrawFeesAndExtraInAmountOwed() {
        val draw = draw("draw", 1_000, "1405-02-01").copy(feeMinor = 50, extraMinor = 100)
        val result = FinancialLoanCalculator.calculate(listOf(draw, payment("pay", 1_050)), "1405-02-10")

        assertEquals(1_150L, result.totalOwedMinor)
        assertEquals(1_050L, result.totalPaidMinor)
        assertEquals(100L, result.remainingMinor)
        assertEquals(100L, result.overdueAmountMinor)
    }

    @Test
    fun paymentAddOnsDoNotReduceDebtTwice() {
        val result = FinancialLoanCalculator.calculate(
            listOf(draw("draw", 1_000, "1405-02-01"),
                payment("pay", 400).copy(feeMinor = 20, extraMinor = 30)),
            "1405-02-10"
        )

        assertEquals(600L, result.remainingMinor)
        assertEquals(400L, result.totalPaidMinor)
    }

    @Test
    fun fullyPaidOldestDrawMovesNextDueToNextOutstandingDraw() {
        val result = FinancialLoanCalculator.calculate(
            listOf(draw("first", 200, "1405-01-10"), draw("second", 500, "1405-02-10"),
                payment("pay", 200, "1405-02-01")),
            "1405-02-05"
        )

        assertEquals("1405-02-10", result.nextDueDate)
        assertEquals(0L, result.overdueAmountMinor)
        assertEquals(500L, result.nextDueAmountMinor)
    }

    @Test
    fun paymentBeforeDrawIsCarriedForwardToTheLaterDraw() {
        val result = FinancialLoanCalculator.calculate(
            listOf(
                draw("draw", 500, "1405-03-01", date = "1405-03-01"),
                payment("early", 200, date = "1405-02-15")
            ),
            "1405-03-10"
        )

        assertEquals(300L, result.remainingMinor)
        assertEquals(200L, result.totalPaidMinor)
        assertEquals(0L, result.unappliedPaymentMinor)
    }

    @Test
    fun explicitDueDrawsAreAllocatedBeforeUndatedDraws() {
        val result = FinancialLoanCalculator.calculate(
            listOf(
                draw("undated", 500, "", date = "1405-01-01"),
                draw("dated", 300, "1405-03-01", date = "1405-02-01"),
                payment("pay", 350, date = "1405-03-02")
            ),
            "1405-03-10"
        )

        assertEquals(0L, result.draws.first { it.draw.id == "dated" }.remainingMinor)
        assertEquals(450L, result.draws.first { it.draw.id == "undated" }.remainingMinor)
    }

    @Test
    fun undatedOutstandingDrawsUseMonthlyReminderNotOverdueStatus() {
        val result = FinancialLoanCalculator.calculate(
            listOf(
                draw("first", 200, "", date = "1405-01-01"),
                draw("second", 400, "", date = "1405-02-01"),
                payment("pay", 200, date = "1405-02-02")
            ),
            "1405-05-10"
        ) { "1405-03-01" }

        assertEquals(null, result.nextDueDate)
        assertEquals(0L, result.overdueAmountMinor)
        assertEquals("1405-03-01", result.monthlyReminderDate)
        assertEquals(400L, result.monthlyReminderAmountMinor)
    }

    @Test
    fun overpaymentIsReportedInsteadOfSilentlyDiscarded() {
        val result = FinancialLoanCalculator.calculate(
            listOf(draw("draw", 300, "1405-02-01"), payment("pay", 450)),
            "1405-02-10"
        )

        assertEquals(0L, result.remainingMinor)
        assertEquals(150L, result.unappliedPaymentMinor)
    }

    @Test
    fun dueAmountAggregatesOutstandingDrawsThroughCurrentDueDate() {
        val result = FinancialLoanCalculator.calculate(
            listOf(
                draw("first", 200, "1405-02-01"),
                draw("second", 300, "1405-02-01"),
                draw("later", 500, "1405-03-01"),
                payment("pay", 250, "1405-02-10")
            ),
            "1405-02-10"
        )

        assertEquals("1405-02-01", result.nextDueDate)
        assertEquals(250L, result.nextDueAmountMinor)
        assertEquals(250L, result.overdueAmountMinor)
    }


    @Test
    fun lendingDrawTransferChargeReducesCashAndIsOwed() {
        assertEquals(-1_050L, financialLoanAccountImpact("lend", "draw", 1_000L, 50L, 100L))
    }

    @Test
    fun borrowingDrawChargesAreOwedOnTopButDoNotReduceCashReceived() {
        assertEquals(1_000L, financialLoanAccountImpact("borrow", "draw", 1_000L, 50L))
    }

    @Test
    fun lendingPaymentExtraIsAdditionalCashReceived() {
        assertEquals(430L, financialLoanAccountImpact("lend", "payment", 400L, 0L, 30L))
    }

    @Test
    fun borrowingPaymentTransferChargeIsAdditionalCashOutflow() {
        assertEquals(-420L, financialLoanAccountImpact("borrow", "payment", 400L, 20L))
    }

}
