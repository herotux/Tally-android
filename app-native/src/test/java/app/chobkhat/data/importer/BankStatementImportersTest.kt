package app.chobkhat.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BankStatementImportersTest {
    @Test fun parsesPersianCsvRowsAndDirections() {
        val csv = """
            شماره حساب,تاریخ تراکنش,ساعت تراکنش,شماره پیگیری,مبلغ,موجودی,شرح تراکنش,نوع عملیات
            123,۱۴۰۵/۰۹/۱۰,۰۷:۳۲,9001,"6,200","855,578",کارمزد,برداشت
            123,۱۴۰۵/۰۹/۱۴,۰۷:۴۷,9002,"678,000,000","678,605,578",پرداخت تسهیلات,واریز
        """.trimIndent()
        val parsed = BankStatementImporters.parseCsv(csv)
        assertEquals(2, parsed.rows.size)
        assertEquals(StatementTransaction.Direction.EXPENSE, parsed.rows[0].direction)
        assertEquals(6200L, parsed.rows[0].amount)
        assertEquals(StatementTransaction.Direction.INCOME, parsed.rows[1].direction)
        assertEquals(678000000L, parsed.rows[1].amount)
        assertEquals("9002", parsed.rows[1].serial)
    }

    @Test fun parsesDelimitedTextWithTabs() {
        val text = "نوع تراکنش\tمبلغ تراکنش\tتاریخ تراکنش\tشرح تراکنش\nواریز\t12000\t1405/09/01\tواریز حقوق"
        val parsed = BankStatementImporters.parseText(text)
        assertEquals(1, parsed.rows.size)
        assertTrue(parsed.rows.single().description.contains("حقوق"))
    }
}
