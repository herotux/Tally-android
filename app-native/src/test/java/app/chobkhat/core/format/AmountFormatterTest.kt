package app.chobkhat.core.format

import org.junit.Assert.assertEquals
import org.junit.Test

class AmountFormatterTest {
    @Test
    fun formatsZero() {
        assertEquals("۰", formatAmount(0))
    }

    @Test
    fun groupsAndLocalizesDigits() {
        assertEquals("۲۴۸٬۵۰۰٬۰۰۰", formatAmount(248_500_000))
    }

    @Test
    fun preservesNegativeSignAndGroupsMagnitude() {
        assertEquals("−۱٬۲۳۴٬۵۶۷", formatAmount(-1_234_567))
    }

    @Test
    fun supportsLongBoundariesWithoutFloatingPoint() {
        assertEquals("۹٬۲۲۳٬۳۷۲٬۰۳۶٬۸۵۴٬۷۷۵٬۸۰۷", formatAmount(Long.MAX_VALUE))
        assertEquals("−۹٬۲۲۳٬۳۷۲٬۰۳۶٬۸۵۴٬۷۷۵٬۸۰۸", formatAmount(Long.MIN_VALUE))
    }
}
