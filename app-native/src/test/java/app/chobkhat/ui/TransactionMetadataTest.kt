package app.chobkhat.ui

import app.chobkhat.data.local.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
class TransactionMetadataTest {
    private fun transaction(title: String, payload: String) = TransactionEntity(
        id = "test",
        accountId = "account",
        title = title,
        amountMinor = 100L,
        occurredAtEpochMillis = 1L,
        kind = "expense",
        payloadJson = payload
    )

    @Test
    fun usesExplicitCategoryInsteadOfDescription() {
        assertEquals("حمل‌ونقل", transaction("تاکسی اینترنتی", """{"category":"حمل‌ونقل"}""").categoryLabel())
    }

    @Test
    fun mapsLegacyCategoryCodes() {
        assertEquals("مواد غذایی", transaction("خرید سوپرمارکت", """{"cat":"groceries"}""").categoryLabel())
    }

    @Test
    fun doesNotTreatFreeFormTitleAsCategory() {
        assertEquals("سایر", transaction("قهوه با دوستان", "{}").categoryLabel())
    }

    @Test
    fun malformedPayloadFallsBackSafely() {
        assertEquals("سایر", transaction("پرداخت قبض", "{broken").categoryLabel())
    }
}
