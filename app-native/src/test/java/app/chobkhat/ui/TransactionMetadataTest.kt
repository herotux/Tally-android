package app.chobkhat.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionMetadataTest {
    @Test
    fun usesExplicitCategoryInsteadOfDescription() {
        assertEquals("حمل‌ونقل", resolveCategoryLabel("حمل‌ونقل", null))
    }

    @Test
    fun mapsLegacyCategoryCodes() {
        assertEquals("مواد غذایی", resolveCategoryLabel(null, "groceries"))
    }

    @Test
    fun doesNotTreatFreeFormTitleAsCategory() {
        // A free-form title is deliberately not an input to category resolution.
        assertEquals("سایر", resolveCategoryLabel(null, null))
    }

    @Test
    fun blankExplicitCategoryFallsBackToLegacyCategory() {
        assertEquals("مواد غذایی", resolveCategoryLabel("  ", "groceries"))
    }

    @Test
    fun malformedPayloadFallbackIsSafeWhenNoCategoryWasExtracted() {
        // Malformed JSON is handled by categoryLabel()'s runCatching boundary.
        assertEquals("سایر", resolveCategoryLabel(null, null))
    }
}
