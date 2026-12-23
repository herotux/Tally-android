package app.chobkhat.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FinancialInstallmentCalculatorTest {
    private val dateForPeriod: (String, Int, Int) -> String = { first, index, _ -> "$first+$index" }

    @Test
    fun equalInstallmentsDistributeRemainderWithoutLosingMoney() {
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(100L, 3, "1405-01-01", 30), dateForPeriod
        )
        assertEquals(listOf(34L, 33L, 33L), result.installments.map { it.principalMinor })
        assertEquals(100L, result.installments.sumOf { it.totalMinor })
        assertEquals("1405-01-01+2", result.installments.last().dueDate)
    }

    @Test
    fun increasingAndDecreasingSchedulesHaveExactPrincipalTotals() {
        val increasing = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(600L, 3, "D", 30, InstallmentPattern.INCREASING, stepMinor = 10L), dateForPeriod
        )
        val decreasing = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(600L, 3, "D", 30, InstallmentPattern.DECREASING, stepMinor = 10L), dateForPeriod
        )
        assertEquals(listOf(190L, 200L, 210L), increasing.installments.map { it.principalMinor })
        assertEquals(listOf(210L, 200L, 190L), decreasing.installments.map { it.principalMinor })
        assertEquals(600L, increasing.installments.sumOf { it.principalMinor })
        assertEquals(600L, decreasing.installments.sumOf { it.principalMinor })
    }

    @Test
    fun steppedSchedulesRemainMonotonicWhenRemainderExists() {
        val increasing = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(600L, 4, "D", 30, InstallmentPattern.INCREASING, stepMinor = 1L), dateForPeriod
        )
        val decreasing = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(600L, 4, "D", 30, InstallmentPattern.DECREASING, stepMinor = 1L), dateForPeriod
        )
        assertEquals(600L, increasing.installments.sumOf { it.principalMinor })
        assertEquals(600L, decreasing.installments.sumOf { it.principalMinor })
        assertEquals(true, increasing.installments.zipWithNext().all { (a, b) -> b.principalMinor >= a.principalMinor })
        assertEquals(true, decreasing.installments.zipWithNext().all { (a, b) -> b.principalMinor <= a.principalMinor })
    }

    @Test
    fun steppedScheduleUsesAnnualSpecialInstallmentsAndCustomFinalPayment() {
        val chronologicalDateForPeriod: (String, Int, Int) -> String = { first, index, _ ->
            "$first+${index.toString().padStart(3, '0')}"
        }
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(
                principalMinor = 1_500_000_000L,
                installmentCount = 84,
                firstDueDate = "1403-01-19",
                intervalDays = 0,
                pattern = InstallmentPattern.STEPPED,
                steppedRegularMinor = 19_481_000L,
                steppedFirstAnnualMinor = 60_000_000L,
                steppedAnnualDecreaseMinor = 8_571_640L,
                steppedFinalMinor = 23_382_899L
            ), chronologicalDateForPeriod
        )
        val rows = result.installments
        assertEquals(84, rows.size)
        assertEquals(60_000_000L, rows[0].totalMinor)
        assertEquals(19_481_000L, rows[1].totalMinor)
        assertEquals(51_428_360L, rows[12].totalMinor)
        assertEquals(42_856_720L, rows[24].totalMinor)
        assertEquals(8_570_160L, rows[72].totalMinor)
        assertEquals(23_382_899L, rows[83].totalMinor)
        assertEquals(1_500_000_000L, rows.sumOf { it.principalMinor })
        assertEquals(rows.sumOf { it.totalMinor } - 1_500_000_000L, result.totalInterestMinor)
        assertEquals(rows.sumOf { it.totalMinor }, result.totalPayableMinor)
    }

    @Test
    fun mellatLoanUsesRealTwelveInstallmentSteppedDecreaseForAll120Payments() {
        // Bank values are entered in rial: 4,800,000 toman = 48,000,000 rial.
        val regular = 10_909_000L
        val firstSpecial = 48_000_000L
        val specialDecrease = 4_800_000L
        val count = 120
        val specialAmounts = (0 until count step 12).map { period ->
            firstSpecial - specialDecrease * (period / 12)
        }
        assertEquals(
            listOf(48_000_000L, 43_200_000L, 38_400_000L, 33_600_000L, 28_800_000L,
                24_000_000L, 19_200_000L, 14_400_000L, 9_600_000L, 4_800_000L),
            specialAmounts
        )
        val total = specialAmounts.sum() + regular * (count - specialAmounts.size)
        assertEquals(1_463_990_000L, total)

        val chronologicalDateForPeriod: (String, Int, Int) -> String = { firstDate, index, _ ->
            "${firstDate}+${index.toString().padStart(3, '0')}"
        }
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(
                principalMinor = total,
                installmentCount = count,
                firstDueDate = "D",
                intervalDays = 30,
                pattern = InstallmentPattern.STEPPED,
                steppedRegularMinor = regular,
                steppedFirstAnnualMinor = firstSpecial,
                steppedAnnualDecreaseMinor = specialDecrease,
                steppedInterval = 12
            ), chronologicalDateForPeriod
        )

        val rows = result.installments
        assertEquals(count, rows.size)
        assertEquals(specialAmounts, (0 until count step 12).map { rows[it].totalMinor })
        assertEquals(regular, rows[1].totalMinor)
        assertEquals(regular, rows[11].totalMinor)
        assertEquals(regular, rows[118].totalMinor)
        assertEquals(regular, rows[119].totalMinor)
        assertEquals(total, rows.sumOf { it.totalMinor })
        assertEquals(total, result.totalPayableMinor)
        assertEquals(0L, result.totalInterestMinor)
        assertEquals(total, rows.sumOf { it.principalMinor })
        assertEquals(true, rows.zipWithNext().all { (a, b) -> b.dueDate > a.dueDate })
    }


    @Test
    fun annualFeeSteppedLoanCalculatesRegularAndSpecialInstallmentsAutomatically() {
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(
                principalMinor = 1_200_000_000L,
                installmentCount = 120,
                firstDueDate = "1405-01-01",
                intervalDays = 30,
                pattern = InstallmentPattern.STEPPED,
                steppedInterval = 12,
                steppedAnnualFeeRateBasisPoints = 400
            )
        ) { first, index, _ -> "$first+${index.toString().padStart(3, '0')}" }

        val rows = result.installments
        assertEquals(120, rows.size)
        assertEquals(48_000_000L, rows[0].totalMinor)
        assertEquals(43_200_000L, rows[12].totalMinor)
        assertEquals(4_800_000L, rows[108].totalMinor)
        assertEquals(10_909_091L, rows[1].totalMinor)
        assertEquals(10_909_090L, rows[119].totalMinor)
        assertEquals(0L, rows[0].principalMinor)
        assertEquals(10_909_091L, rows[1].principalMinor)
        assertEquals(1_200_000_000L, rows.sumOf { it.principalMinor })
        assertEquals(264_000_000L, result.totalInterestMinor)
        assertEquals(1_464_000_000L, result.totalPayableMinor)
    }

    @Test
    fun steppedScheduleRejectsSpecialInstallmentThatWouldReachZero() {
        assertThrows(IllegalArgumentException::class.java) {
            FinancialInstallmentCalculator.calculate(
                InstallmentScheduleSpec(
                    principalMinor = 10_000L,
                    installmentCount = 25,
                    firstDueDate = "D",
                    intervalDays = 30,
                    pattern = InstallmentPattern.STEPPED,
                    steppedRegularMinor = 500L,
                    steppedFirstAnnualMinor = 1_000L,
                    steppedAnnualDecreaseMinor = 500L,
                    steppedInterval = 12
                ), dateForPeriod
            )
        }
    }
    @Test
    fun downPaymentIsRemovedBeforeInstallmentsAreCalculated() {
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(1_000L, 3, "D", 30, downPaymentMinor = 250L), dateForPeriod
        )
        assertEquals(750L, result.financedPrincipalMinor)
        assertEquals(1_000L, result.totalPayableMinor)
        assertEquals(750L, result.installments.sumOf { it.principalMinor })
    }

    @Test
    fun upfrontPaymentReducesThePrincipalBeforeFlatInterestIsCalculated() {
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(
                principalMinor = 10_000L,
                installmentCount = 2,
                firstDueDate = "D",
                intervalDays = 30,
                downPaymentMinor = 1_000L,
                interestRateBasisPoints = 100,
                interestMode = InstallmentInterestMode.FLAT_PER_PERIOD
            ), dateForPeriod
        )
        assertEquals(9_000L, result.financedPrincipalMinor)
        assertEquals(listOf(4_590L, 4_590L), result.installments.map { it.totalMinor })
        assertEquals(180L, result.totalInterestMinor)
        assertEquals(10_180L, result.totalPayableMinor)
    }

    @Test
    fun fullUpfrontPaymentCannotCreateZeroValueInstallments() {
        assertThrows(IllegalArgumentException::class.java) {
            FinancialInstallmentCalculator.calculate(
                InstallmentScheduleSpec(1_000L, 1, "D", 30, downPaymentMinor = 1_000L),
                dateForPeriod
            )
        }
    }

    @Test
    fun finalBalloonAndCustomSchedulesAreRespected() {
        val balloon = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(1_000L, 3, "D", 30, InstallmentPattern.FINAL_BALLOON, finalBalloonMinor = 400L), dateForPeriod
        )
        assertEquals(listOf(300L, 300L, 400L), balloon.installments.map { it.principalMinor })
        val custom = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(1_000L, 3, "D", 30, InstallmentPattern.CUSTOM, customPrincipalAmounts = listOf(100L, 250L, 650L),
                customDueDates = listOf("1405-01-01", "1405-02-05", "1405-03-20")), dateForPeriod
        )
        assertEquals(listOf(100L, 250L, 650L), custom.installments.map { it.principalMinor })
    }

    @Test
    fun flatInterestIsAddedToEveryPeriodAndSummed() {
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(10_000L, 4, "D", 30, interestRateBasisPoints = 100,
                interestMode = InstallmentInterestMode.FLAT_PER_PERIOD), dateForPeriod
        )
        assertEquals(400L, result.totalInterestMinor)
        assertEquals(10_400L, result.totalPayableMinor)
    }

    @Test
    fun reducingBalanceInterestFallsAsPrincipalIsRepaid() {
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(10_000L, 3, "D", 30, interestRateBasisPoints = 100,
                interestMode = InstallmentInterestMode.REDUCING_BALANCE), dateForPeriod
        )
        val interest = result.installments.map { it.interestMinor }
        assertEquals(listOf(100L, 67L, 33L), interest)
        assertEquals(10_200L, result.totalPayableMinor)
    }

    @Test
    fun annuityKeepsPaymentAmountsNearlyEqualAndSettlesPrincipal() {
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(10_000L, 3, "D", 30, InstallmentPattern.ANNUITY,
                interestRateBasisPoints = 100, interestMode = InstallmentInterestMode.REDUCING_BALANCE), dateForPeriod
        )
        assertEquals(10_000L, result.installments.sumOf { it.principalMinor })
        assertEquals(0L, result.installments.last().principalMinor.let { 10_000L - result.installments.sumOf { row -> row.principalMinor } })
        assertEquals(10_000L + result.totalInterestMinor, result.totalPayableMinor)
        val totals = result.installments.map { it.totalMinor }
        assertEquals(totals[0], totals[1])
        assertEquals(3, result.installments.size)
    }

    @Test
    fun customScheduleUsesUserProvidedDueDatesInOrder() {
        val result = FinancialInstallmentCalculator.calculate(
            InstallmentScheduleSpec(600L, 2, "ignored", 30, InstallmentPattern.CUSTOM,
                customPrincipalAmounts = listOf(200L, 400L),
                customDueDates = listOf("1405-02-10", "1405-04-25")), dateForPeriod
        )
        assertEquals(listOf("1405-02-10", "1405-04-25"), result.installments.map { it.dueDate })
    }

    @Test
    fun onePaymentAllocatesAcrossOldestDueInstallmentsFirst() {
        val result = allocateInstallmentPayment(
            1_400L,
            listOf(
                InstallmentPaymentTarget("later", 2, "1405-02-01", 1_000L),
                InstallmentPaymentTarget("oldest", 1, "1405-01-01", 1_000L),
                InstallmentPaymentTarget("undated", 3, "", 500L)
            )
        )
        assertEquals(listOf(
            InstallmentPaymentAllocation("oldest", 1_000L),
            InstallmentPaymentAllocation("later", 400L)
        ), result.allocations)
        assertEquals(0L, result.unallocatedMinor)
    }

    @Test
    fun paymentExcessIsReturnedAsUnallocatedCredit() {
        val result = allocateInstallmentPayment(
            1_500L,
            listOf(InstallmentPaymentTarget("one", 1, "1405-01-01", 1_000L))
        )
        assertEquals(500L, result.unallocatedMinor)
    }

    @Test
    fun manualAllocationMustExactlyMatchPaymentAndCannotOverpay() {
        val targets = listOf(
            InstallmentPaymentTarget("one", 1, "1405-01-01", 500L),
            InstallmentPaymentTarget("two", 2, "1405-02-01", 700L)
        )
        val result = validateManualInstallmentAllocations(
            900L, targets,
            listOf(InstallmentPaymentAllocation("one", 500L), InstallmentPaymentAllocation("two", 400L))
        )
        assertEquals(900L, result.sumOf { it.amountMinor })
        assertThrows(IllegalArgumentException::class.java) {
            validateManualInstallmentAllocations(900L, targets,
                listOf(InstallmentPaymentAllocation("one", 600L), InstallmentPaymentAllocation("two", 300L)))
        }
    }

    @Test
    fun reschedulingDistributesRemainingBalanceWithoutLosingMinorUnits() {
        assertEquals(listOf(34L, 33L, 33L), distributeRemainingInstallmentBalance(100L, 3))
        assertEquals(emptyList<Long>(), distributeRemainingInstallmentBalance(0L, 0))
        assertThrows(IllegalArgumentException::class.java) {
            distributeRemainingInstallmentBalance(2L, 3)
        }
    }

    @Test
    fun manualAllocationCanKeepTheRemainderAsFutureCredit() {
        val targets = listOf(
            InstallmentPaymentTarget("one", 1, "1405-01-01", 500L),
            InstallmentPaymentTarget("two", 2, "1405-02-01", 700L)
        )
        val allocations = validateManualInstallmentAllocations(
            1_000L, targets, listOf(InstallmentPaymentAllocation("one", 500L)),
            allowUnallocated = true
        )
        assertEquals(500L, allocations.sumOf { it.amountMinor })
        assertEquals(500L, 1_000L - allocations.sumOf { it.amountMinor })
    }

    @Test
    fun customScheduleMustMatchFinancedPrincipal() {
        assertThrows(IllegalArgumentException::class.java) {
            FinancialInstallmentCalculator.calculate(
                InstallmentScheduleSpec(1_000L, 2, "D", 30, InstallmentPattern.CUSTOM,
                    customPrincipalAmounts = listOf(300L, 300L)), dateForPeriod
            )
        }
    }
}
