package app.chobkhat.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
    @Test fun parsesBluBankXlsxWithSeparateDebitAndCreditColumns() {
        val shared = listOf(
            "مانده (ریال)", "برداشت (ریال)", "واریز (ریال)", "نوع تراکنش",
            "شرح سند", "شماره سند", "تاریخ", "ردیف",
            "خرید از فروشگاه",
            "خرید کالا و خدمات از پایانه فروش 15586268 پرداخت الکترونیک سامان",
            "14058648801080", "1405/10/06 17:27:53",
            "دریافت از کارت",
            "انتقال از کارت شماره: 5892101536633726 بنام: حمید صیدی از درگاه اینترنتی بانک سپه",
            "14058638548642", "1405/10/06 12:37:30"
        )
        val sharedXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            shared.forEach { append("<si><t>").append(it).append("</t></si>") }
            append("</sst>")
        }
        fun sharedCell(ref: String, index: Int) = """<c r="$ref" t="s"><v>$index</v></c>"""
        fun numberCell(ref: String, value: String) = """<c r="$ref" t="n"><v>$value</v></c>"""
        val sheetXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><dimension ref="A1"/><sheetData>""")
            append("""<row r="11">""")
            listOf("B11" to 0, "C11" to 1, "D11" to 2, "G11" to 3, "K11" to 4, "P11" to 5, "R11" to 6, "S11" to 7)
                .forEach { append(sharedCell(it.first, it.second)) }
            append("</row><row r=\"12\">")
            append(numberCell("B12", "4.3469707E7"))
            append(numberCell("C12", "900000.0"))
            append(numberCell("D12", "0.0"))
            append(sharedCell("G12", 8)); append(sharedCell("K12", 9))
            append(sharedCell("P12", 10)); append(sharedCell("R12", 11))
            append(numberCell("S12", "1.0"))
            append("</row><row r=\"13\">")
            append(numberCell("B13", "5.5019707E7"))
            append(numberCell("C13", "0.0"))
            append(numberCell("D13", "5.5E7"))
            append(sharedCell("G13", 12)); append(sharedCell("K13", 13))
            append(sharedCell("P13", 14)); append(sharedCell("R13", 15))
            append(numberCell("S13", "2.0"))
            append("</row></sheetData></worksheet>")
        }
        val bytes = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
                zip.write(sharedXml.toByteArray(Charsets.UTF_8)); zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zip.write(sheetXml.toByteArray(Charsets.UTF_8)); zip.closeEntry()
            }
        }.toByteArray()

        val parsed = BankStatementImporters.parseXlsx(ByteArrayInputStream(bytes))
        assertEquals(2, parsed.rows.size)
        assertEquals(900000L, parsed.rows[0].amount)
        assertEquals(StatementTransaction.Direction.EXPENSE, parsed.rows[0].direction)
        assertEquals(55000000L, parsed.rows[1].amount)
        assertEquals(StatementTransaction.Direction.INCOME, parsed.rows[1].direction)
        assertEquals("14058638548642", parsed.rows[1].serial)
    }

    @Test fun parsesScientificNotationAmounts() {
        val parsed = BankStatementImporters.parseCsv(
            """تاریخ تراکنش,مبلغ تراکنش,نوع تراکنش,شرح تراکنش
1405/10/06,4.3469707E7,برداشت,آزمایش"""
        )
        assertEquals(1, parsed.rows.size)
        assertEquals(43469707L, parsed.rows.single().amount)
    }

}
