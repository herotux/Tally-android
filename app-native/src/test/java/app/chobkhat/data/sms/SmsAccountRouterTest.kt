package app.chobkhat.data.sms

import org.junit.Assert.assertEquals
import org.junit.Test

class SmsAccountRouterTest {
    @Test
    fun routesOnlyToAccountWhoseFullNumberAppearsInMessage() {
        assertEquals(
            "sepah-primary",
            SmsAccountRouter.resolveAccountId(
                listOf("sepah-primary" to "20303320108", "sepah-backup" to "99887766554"),
                "واریز به سپرده ۲۰۳۰۳۳۲۰۱۰۸ مبلغ ۳,۰۰۰,۰۰۰ ریال"
            )
        )
    }

    @Test
    fun doesNotGuessWhenSeveralLinkedAccountsDoNotMatch() {
        assertEquals(
            null,
            SmsAccountRouter.resolveAccountId(
                listOf("first" to "20303320108", "second" to "99887766554"),
                "برداشت مبلغ 500000 ریال"
            )
        )
    }

    @Test
    fun doesNotGuessWhenTwoAccountsHaveTheSameNumber() {
        assertEquals(
            null,
            SmsAccountRouter.resolveAccountId(
                listOf("first" to "20303320108", "second" to "20303320108"),
                "واریز به سپرده 20303320108"
            )
        )
    }

    @Test
    fun keepsLegacySenderRoutingOnlyForOneAccountWithoutAccountNumber() {
        assertEquals(
            "only-account",
            SmsAccountRouter.resolveAccountId(listOf("only-account" to ""), "واریز 500000 ریال")
        )
    }

    @Test
    fun doesNotUseSenderOnlyFallbackWhenMultipleAccountsAreLinked() {
        assertEquals(
            null,
            SmsAccountRouter.resolveAccountId(
                listOf("first" to "", "second" to ""),
                "واریز 500000 ریال"
            )
        )
    }

    @Test
    fun doesNotUsePartialNumberOrLastFourDigits() {
        assertEquals(
            null,
            SmsAccountRouter.resolveAccountId(
                listOf("sepah-primary" to "20303320108"),
                "واریز به سپرده 20108 مبلغ 500000 ریال"
            )
        )
    }
    @Test
    fun sepahRoutesOnlyWhenFullBankAccountNumberAppears() {
        assertEquals(
            "sepah-primary",
            SmsAccountRouter.resolveSepahAccountId(
                listOf("sepah-primary" to "20303320108", "sepah-secondary" to "99887766554"),
                "بانک سپه\nبرداشت:3,600,000\nحساب: ۲۰۳۰۳۳۲۰۱۰۸\nمانده:35,959"
            )
        )
    }

    @Test
    fun sepahDoesNotRouteWhenAccountNumberIsMissingEvenForOneAccount() {
        assertEquals(
            null,
            SmsAccountRouter.resolveSepahAccountId(
                listOf("sepah-primary" to "20303320108"),
                "بانک سپه\nبرداشت:3,600,000\nمانده:35,959"
            )
        )
    }

    @Test
    fun sepahDoesNotRouteByLastFourDigits() {
        assertEquals(
            null,
            SmsAccountRouter.resolveSepahAccountId(
                listOf("sepah-primary" to "20303320108"),
                "بانک سپه\nبرداشت:3,600,000\nحساب: 20108"
            )
        )
    }

    @Test
    fun sepahDoesNotGuessWhenMultipleConfiguredAccountsMatchMessage() {
        assertEquals(
            null,
            SmsAccountRouter.resolveSepahAccountId(
                listOf("first" to "20303320108", "second" to "20303320108"),
                "بانک سپه\nواریز:3,600,000\nحساب:20303320108"
            )
        )
    }

}
