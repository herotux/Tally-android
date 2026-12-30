package app.chobkhat.data.importer

import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import android.icu.util.TimeZone
import app.chobkhat.data.local.TransactionEntity
import org.json.JSONObject
import javax.xml.parsers.DocumentBuilderFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.math.RoundingMode
import java.util.zip.ZipInputStream

enum class StatementUnit { RIAL, TOMAN }
data class StatementTransaction(
    val dateText: String, val timeText: String, val amount: Long,
    val direction: Direction, val balance: Long?, val description: String,
    val serial: String?, val sourceBank: String, val rowNumber: Int
) { enum class Direction { INCOME, EXPENSE } }
data class StatementParseResult(val bank: String, val rows: List<StatementTransaction>, val warnings: List<String>)

object BankStatementImporters {
    private val digitMap = mapOf('۰' to '0','۱' to '1','۲' to '2','۳' to '3','۴' to '4','۵' to '5','۶' to '6','۷' to '7','۸' to '8','۹' to '9',
        '٠' to '0','١' to '1','٢' to '2','٣' to '3','٤' to '4','٥' to '5','٦' to '6','٧' to '7','٨' to '8','٩' to '9')
    fun normalizeDigits(value: String) = value.map { digitMap[it] ?: it }.joinToString("")

    fun parseCsv(text: String) = parseTable(parseDelimited(text.removePrefix("\uFEFF"), ','), "بانک کشاورزی")
    fun parseText(text: String): StatementParseResult {
        val cleaned = text.removePrefix("\uFEFF").trim()
        val delimiter = listOf('\t',';','|',',').maxByOrNull { ch -> cleaned.lineSequence().take(8).sumOf { line -> line.count { it == ch } } } ?: '\t'
        return parseTable(parseDelimited(cleaned, delimiter), "متن")
    }

    fun parseXlsx(input: InputStream): StatementParseResult {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == "xl/sharedStrings.xml" || (entry.name.startsWith("xl/worksheets/") && entry.name.endsWith(".xml") && !entry.isDirectory)) entries[entry.name] = zip.readBytes()
                zip.closeEntry()
            }
        }
        val shared = entries["xl/sharedStrings.xml"]?.let(::readSharedStrings).orEmpty()
        val sheet = entries.entries.firstOrNull { it.key.matches(Regex("xl/worksheets/sheet[0-9]+\\.xml")) }?.value
            ?: error("فایل اکسل شیت قابل‌خواندن ندارد.")
        return parseTable(readWorksheet(sheet, shared), "مهر ایران / کیوبانک")
    }

    fun toEntity(accountId: String, accountCurrency: String, sourceUnit: StatementUnit, row: StatementTransaction): TransactionEntity {
        val amount = convertUnit(row.amount, sourceUnit, accountCurrency)
        val date = normalizeDigits(row.dateText).replace('-', '/')
        val time = normalizeDigits(row.timeText).ifBlank { "00:00" }
        val pattern = if (time.count { it == ':' } >= 2) "yyyy/MM/dd HH:mm:ss" else "yyyy/MM/dd HH:mm"
        val formatter = SimpleDateFormat(pattern, ULocale("en_US@calendar=persian"))
        formatter.isLenient = false
        formatter.timeZone = TimeZone.getDefault()
        val timestamp = requireNotNull(runCatching { formatter.parse("$date $time") }.getOrNull()) { "تاریخ نامعتبر: $date $time" }.time
        val fingerprint = row.serial?.takeIf { it.isNotBlank() }?.let { "$accountId|${row.sourceBank}|$it" }
            ?: listOf(accountId,date,time,amount,row.direction.name,row.description,row.balance ?: "").joinToString("|")
        val id = MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        val payload = JSONObject().apply {
            put("statementImport", true); put("statementBank", row.sourceBank); put("statementSerial", row.serial ?: "")
            put("statementBalance", row.balance ?: JSONObject.NULL); put("statementSourceDate", row.dateText)
            put("statementSourceTime", row.timeText); put("statementRow", row.rowNumber); put("amountUnit", sourceUnit.name)
        }.toString()
        return TransactionEntity(id, accountId, row.description.ifBlank { "تراکنش بانکی" },
            if (row.direction == StatementTransaction.Direction.INCOME) kotlin.math.abs(amount) else -kotlin.math.abs(amount),
            timestamp, if (row.direction == StatementTransaction.Direction.INCOME) "income" else "expense", payload)
    }

    private fun convertUnit(value: Long, source: StatementUnit, currency: String): Long {
        val toman = currency.equals("IRT",true) || currency.equals("TOMAN",true)
        return when { source == StatementUnit.RIAL && toman -> value / 10L; source == StatementUnit.TOMAN && !toman -> Math.multiplyExact(value,10L); else -> value }
    }
    private fun parseTable(records: List<List<String>>, bank: String): StatementParseResult {
        val hi = records.indexOfFirst { row ->
            val h = row.joinToString(" ").replace("ي", "ی").replace("ك", "ک")
            val hasDate = h.contains("تاریخ")
            val hasSingleAmount = h.contains("مبلغ")
            val hasDebitCredit = h.contains("برداشت") && h.contains("واریز")
            hasDate && (hasSingleAmount || hasDebitCredit) &&
                (h.contains("شرح") || h.contains("نوع تراکنش") || h.contains("نوع عملیات"))
        }
        require(hi >= 0) {
            "سربرگ تراکنش‌ها شناسایی نشد؛ ستون تاریخ و مبلغ یا ستون‌های برداشت و واریز به‌همراه شرح لازم است."
        }
        val headers = records[hi].map(::canonical)
        fun col(vararg aliases: String) = headers.indexOfFirst { h ->
            aliases.any { h == canonical(it) || h.contains(canonical(it)) }
        }
        val dc = col("تاریخ تراکنش", "تاریخ")
        val tc = col("ساعت تراکنش", "ساعت")
        val ac = col("مبلغ تراکنش", "مبلغ")
        val debit = col("برداشت")
        val credit = col("واریز")
        val bc = col("موجودی", "مانده")
        val desc = col("شرح تراکنش", "شرح سند", "شرح", "توضیحات")
        val dir = col("نوع تراکنش", "نوع عملیات", "وضعیت")
        val serial = col("سریال تراکنش", "شماره سند", "شماره پیگیری", "شناسه واریز", "سریال")
        val warnings = mutableListOf<String>()
        val rows = records.drop(hi + 1).mapIndexedNotNull { offset, cells ->
            fun v(i: Int) = if (i in cells.indices) cells[i].trim() else ""
            val rawDate = v(dc)
            val dateParts = rawDate.trim().split(Regex("\\s+"), limit = 2)
            val date = dateParts.firstOrNull().orEmpty()
            val time = v(tc).ifBlank { dateParts.getOrNull(1).orEmpty() }
            val debitAmount = if (debit >= 0) number(v(debit)) ?: 0L else 0L
            val creditAmount = if (credit >= 0) number(v(credit)) ?: 0L else 0L
            val singleAmount = if (ac >= 0) number(v(ac)) else null
            val amount: Long
            val direction: StatementTransaction.Direction
            when {
                debit >= 0 && credit >= 0 && debitAmount > 0L && creditAmount > 0L -> {
                    warnings += "ردیف ${hi + offset + 2}: هم‌زمان مبلغ برداشت و واریز دارد و وارد نشد."
                    return@mapIndexedNotNull null
                }
                debit >= 0 && credit >= 0 && debitAmount > 0L -> {
                    amount = debitAmount
                    direction = StatementTransaction.Direction.EXPENSE
                }
                debit >= 0 && credit >= 0 && creditAmount > 0L -> {
                    amount = creditAmount
                    direction = StatementTransaction.Direction.INCOME
                }
                singleAmount != null && singleAmount != 0L -> {
                    amount = kotlin.math.abs(singleAmount)
                    val d = v(dir).replace("ي", "ی").replace("ك", "ک")
                    direction = when {
                        d.contains("واریز") || d.contains("وارد") || d.contains("دریافت") -> StatementTransaction.Direction.INCOME
                        d.contains("برداشت") || d.contains("خارج") || d.contains("پرداخت") -> StatementTransaction.Direction.EXPENSE
                        else -> {
                            warnings += "ردیف ${hi + offset + 2}: نوع تراکنش مشخص نیست."
                            return@mapIndexedNotNull null
                        }
                    }
                }
                else -> return@mapIndexedNotNull null
            }
            if (date.isBlank() || amount == 0L) return@mapIndexedNotNull null
            StatementTransaction(
                date, time, amount, direction, number(v(bc)), v(desc),
                v(serial).takeIf { it.isNotBlank() }, bank, hi + offset + 2
            )
        }
        if (rows.isEmpty()) warnings += "هیچ تراکنش معتبری شناسایی نشد."
        return StatementParseResult(bank, rows, warnings)
    }
    private fun canonical(s:String)=normalizeDigits(s).trim().replace("ي","ی").replace("ك","ک").replace("‌","").replace(" ","").lowercase(Locale.ROOT)
    private fun number(s: String): Long? {
        val cleaned = normalizeDigits(s)
            .replace(",", "").replace("٬", "").replace(" ", "")
            .replace("ریال", "").replace("تومان", "").trim()
        return cleaned.toBigDecimalOrNull()
            ?.setScale(0, RoundingMode.HALF_UP)
            ?.let { runCatching { it.longValueExact() }.getOrNull() }
    }

    private fun parseDelimited(text:String, delimiter:Char):List<List<String>> {
        val result=mutableListOf<List<String>>(); var row=mutableListOf<String>(); val cell=StringBuilder(); var quoted=false; var i=0
        while(i<text.length) { val ch=text[i]; when {
            ch=='"' && quoted && i+1<text.length && text[i+1]=='"' -> { cell.append('"'); i++ }
            ch=='"' -> quoted=!quoted
            ch==delimiter && !quoted -> { row+=cell.toString(); cell.clear() }
            (ch=='\n'||ch=='\r') && !quoted -> { if(ch=='\r'&&i+1<text.length&&text[i+1]=='\n') i++; row+=cell.toString(); if(row.any{it.isNotBlank()}) result+=row; row=mutableListOf(); cell.clear() }
            else -> cell.append(ch)
        }; i++ }
        row+=cell.toString(); if(row.any{it.isNotBlank()}) result+=row
        return result
    }
    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun readSharedStrings(bytes: ByteArray): List<String> {
        val document = parseXml(bytes)
        val items = document.getElementsByTagNameNS("*", "si")
        return (0 until items.length).map { index ->
            val item = items.item(index) as org.w3c.dom.Element
            val texts = item.getElementsByTagNameNS("*", "t")
            (0 until texts.length).joinToString("") { textIndex ->
                texts.item(textIndex).textContent.orEmpty()
            }
        }
    }

    private fun readWorksheet(bytes: ByteArray, shared: List<String>): List<List<String>> {
        val document = parseXml(bytes)
        val rowNodes = document.getElementsByTagNameNS("*", "row")
        val rows = mutableListOf<List<String>>()
        for (rowIndex in 0 until rowNodes.length) {
            val rowElement = rowNodes.item(rowIndex) as org.w3c.dom.Element
            val cells = rowElement.getElementsByTagNameNS("*", "c")
            val values = mutableMapOf<Int, String>()
            for (cellIndex in 0 until cells.length) {
                val cell = cells.item(cellIndex) as org.w3c.dom.Element
                val ref = cell.getAttribute("r").ifBlank { "A1" }
                val type = cell.getAttribute("t")
                val valueNodes = cell.getElementsByTagNameNS("*", "v")
                val inlineTextNodes = cell.getElementsByTagNameNS("*", "t")
                val raw = when {
                    valueNodes.length > 0 -> valueNodes.item(0).textContent.orEmpty()
                    inlineTextNodes.length > 0 -> (0 until inlineTextNodes.length)
                        .joinToString("") { inlineTextNodes.item(it).textContent.orEmpty() }
                    else -> ""
                }
                values[columnIndex(ref)] = if (type == "s") {
                    shared.getOrNull(raw.toIntOrNull() ?: -1).orEmpty()
                } else raw
            }
            rows += (0..(values.keys.maxOrNull() ?: -1)).map { values[it].orEmpty() }
        }
        return rows
    }
    private fun columnIndex(ref:String):Int { var n=0; ref.takeWhile{it.isLetter()}.forEach{n=n*26+(it.uppercaseChar()-'A'+1)}; return n-1 }
}
