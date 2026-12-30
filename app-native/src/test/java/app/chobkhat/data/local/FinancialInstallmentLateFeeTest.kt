package app.chobkhat.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class FinancialInstallmentLateFeeTest {
    @Test
    fun fixedFeeStartsAfterGracePeriod() {
        assertEquals(0L, calculateInstallmentLateFeeMinor(
            100_000L, 5, 5, InstallmentLateFeeMode.FIXED_PER_INSTALLMENT, fixedFeeMinor = 2_000L
        ))
        assertEquals(2_000L, calculateInstallmentLateFeeMinor(
            100_000L, 6, 5, InstallmentLateFeeMode.FIXED_PER_INSTALLMENT, fixedFeeMinor = 2_000L
        ))
    }

    @Test
    fun monthlyPercentageChargesEachStartedThirtyDayPeriod() {
        assertEquals(1_000L, calculateInstallmentLateFeeMinor(
            100_000L, 1, 0, InstallmentLateFeeMode.PERCENT_PER_STARTED_MONTH, rateBasisPointsPerMonth = 100
        ))
        assertEquals(2_000L, calculateInstallmentLateFeeMinor(
            100_000L, 31, 0, InstallmentLateFeeMode.PERCENT_PER_STARTED_MONTH, rateBasisPointsPerMonth = 100
        ))
    }

    @Test
    fun lateFeeCapIsApplied() {
        assertEquals(1_500L, calculateInstallmentLateFeeMinor(
            100_000L, 90, 0, InstallmentLateFeeMode.PERCENT_PER_STARTED_MONTH,
            rateBasisPointsPerMonth = 100, capMinor = 1_500L
        ))
    }

    @Test
    fun noFeeModeNeverCharges() {
        assertEquals(0L, calculateInstallmentLateFeeMinor(
            100_000L, 120, 0, InstallmentLateFeeMode.NONE, fixedFeeMinor = 500L
        ))
    }
}
