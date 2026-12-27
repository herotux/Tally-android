package app.chobkhat.data.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SmsSenderNormalizerTest {
    @Test
    fun normalizesIranianNumbersAcrossPrefixesAndSeparators() {
        assertEquals("09123456789", SmsSenderNormalizer.normalize("+98 912-345-6789"))
        assertEquals("09123456789", SmsSenderNormalizer.normalize("0098 (912) 345 6789"))
        assertEquals("09123456789", SmsSenderNormalizer.normalize("۰۹۱۲۳۴۵۶۷۸۹"))
        assertEquals("09123456789", SmsSenderNormalizer.normalize("٠٩١٢٣٤٥٦٧٨٩"))
    }

    @Test
    fun stableMessageIdDoesNotDependOnSenderFormatting() {
        val first = SmsSenderNormalizer.messageId("+98 912 345 6789", 1_700_000_000_000L, "account-1")
        val second = SmsSenderNormalizer.messageId("09123456789", 1_700_000_000_000L, "account-1")
        assertEquals(first, second)
    }

    @Test
    fun messageIdChangesForDifferentAccountTimestampOrBody() {
        val first = SmsSenderNormalizer.messageId("09123456789", 100L, "account-1", "واریز ۱۰۰۰")
        assertNotEquals(first, SmsSenderNormalizer.messageId("09123456789", 101L, "account-1", "واریز ۱۰۰۰"))
        assertNotEquals(first, SmsSenderNormalizer.messageId("09123456789", 100L, "account-2", "واریز ۱۰۰۰"))
        assertNotEquals(first, SmsSenderNormalizer.messageId("09123456789", 100L, "account-1", "برداشت ۱۰۰۰"))
    }

    @Test
    fun historyImportCanRecognizeRowsFromPreviousIdScheme() {
        val previous = SmsSenderNormalizer.previousMessageId("+98 912 345 6789", 100L, "account-1")
        val legacy = SmsSenderNormalizer.legacyMessageId("+98 912 345 6789", 100L, "account-1")
        assertEquals(previous, SmsSenderNormalizer.previousMessageId("09123456789", 100L, "account-1"))
        assertNotEquals(previous, legacy)
    }
}
