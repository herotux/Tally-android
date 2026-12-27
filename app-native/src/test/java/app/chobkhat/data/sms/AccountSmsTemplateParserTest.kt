package app.chobkhat.data.sms

import app.chobkhat.data.local.AccountEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.json.JSONObject

class AccountSmsTemplateParserTest {
    private fun account(income: String, expense: String, unit: String = "IRR") = AccountEntity(
        id = "a", name = "حساب آزمایشی", balanceMinor = 0L,
        payloadJson = JSONObject()
            .put("smsIncomeTemplate", income)
            .put("smsExpenseTemplate", expense)
            .put("smsTemplateUnit", unit)
            .toString()
    )

    @Test fun matchesPersianDepositAndBalance() {
        val result = AccountSmsTemplateParser.analyze(
            account("واریز مبلغ {amount} ریال مانده {balance}", ""),
            "بانک نمونه: واریز مبلغ 2,500,000 ریال مانده 8,000,000"
        )
        assertEquals("income", result?.kind)
        assertEquals(2_500_000L, result?.amountMinor)
        assertEquals(8_000_000L, result?.balanceAfterMinor)
    }

    @Test fun matchesWithdrawalAndTomanUnit() {
        val result = AccountSmsTemplateParser.analyze(
            account("", "خرید {amount} تومان از کارت", "IRT"),
            "خرید ۱۲۵٬۰۰۰ تومان از کارت"
        )
        assertEquals("expense", result?.kind)
        assertEquals(1_250_000L, result?.amountMinor)
    }

    @Test fun requiresAmountPlaceholderAndMatchingLiteralText() {
        assertNull(AccountSmsTemplateParser.analyze(account("واریز مبلغ", ""), "واریز مبلغ 5000"))
        assertNull(AccountSmsTemplateParser.analyze(account("برداشت {amount}", ""), "واریز 5000"))
    }

    @Test fun extractsAccountNumberWhenDefined() {
        val result = AccountSmsTemplateParser.analyze(
            account("واریز {amount} به حساب {account}", ""),
            "واریز 100000 به حساب 123456789012"
        )
        assertEquals("123456789012", result?.accountNumber)
    }
}
