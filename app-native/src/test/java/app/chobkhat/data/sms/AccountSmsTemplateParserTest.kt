package app.chobkhat.data.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountSmsTemplateParserTest {
    @Test fun matchesPersianDepositAndBalance() {
        val result = AccountSmsTemplateParser.match(
            "واریز مبلغ {amount} ریال مانده {balance}", "income", "IRR",
            "بانک نمونه: واریز مبلغ 2,500,000 ریال مانده 8,000,000"
        )
        assertEquals("income", result?.kind)
        assertEquals(2_500_000L, result?.amountMinor)
        assertEquals(8_000_000L, result?.balanceAfterMinor)
    }

    @Test fun matchesWithdrawalAndTomanUnit() {
        val result = AccountSmsTemplateParser.match(
            "خرید {amount} تومان از کارت", "expense", "IRT",
            "خرید ۱۲۵٬۰۰۰ تومان از کارت"
        )
        assertEquals("expense", result?.kind)
        assertEquals(1_250_000L, result?.amountMinor)
    }

    @Test fun requiresAmountPlaceholderAndMatchingLiteralText() {
        assertNull(AccountSmsTemplateParser.match("واریز مبلغ", "income", "IRR", "واریز مبلغ 5000"))
        assertNull(AccountSmsTemplateParser.match("برداشت {amount}", "expense", "IRR", "واریز 5000"))
    }

    @Test fun extractsAccountNumberWhenDefined() {
        val result = AccountSmsTemplateParser.match(
            "واریز {amount} به حساب {account}", "income", "IRR",
            "واریز 100000 به حساب 123456789012"
        )
        assertEquals("123456789012", result?.accountNumber)
    }
}
