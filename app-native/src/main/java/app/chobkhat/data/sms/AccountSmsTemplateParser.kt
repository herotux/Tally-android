package app.chobkhat.data.sms

import app.chobkhat.data.local.AccountEntity
import org.json.JSONObject

/**
 * Per-account user-defined SMS templates.
 * Supported placeholders: {amount} (required), {balance}, and {account}.
 * Literal text is escaped, so users never need to learn regular expressions.
 */
object AccountSmsTemplateParser {
    private val placeholder = Regex("\\{(amount|balance|account)\\}")

    fun analyze(account: AccountEntity, body: String): BankSmsAnalysis? {
        if (body.isBlank()) return null
        val meta = runCatching { JSONObject(account.payloadJson) }.getOrNull() ?: return null
        val income = meta.optString("smsIncomeTemplate").trim()
        val expense = meta.optString("smsExpenseTemplate").trim()
        val unit = meta.optString("smsTemplateUnit", "IRR")
        return match(income, "income", unit, body)
            ?: match(expense, "expense", unit, body)
    }

    fun match(template: String, kind: String, unit: String, body: String): BankSmsAnalysis? {
        if (template.isBlank() || placeholder.findAll(template).count { it.groupValues[1] == "amount" } != 1) return null
        val normalizedBody = normalizeText(body)
        val otpMarkers = listOf("رمز پویا", "کد تایید", "کد تأیید", "رمز یکبار مصرف", "otp")
        if (otpMarkers.any { normalizedBody.contains(normalizeText(it)) }) return null
        val regex = runCatching { compile(normalizeText(template)) }.getOrNull() ?: return null
        val found = regex.find(normalizedBody) ?: return null
        val amountRaw = found.groups["amount"]?.value ?: return null
        val amount = digits(amountRaw).toLongOrNull()?.takeIf { it > 0L } ?: return null
        val multiplier = if (unit == "IRT") 10L else 1L
        val amountMinor = runCatching { Math.multiplyExact(amount, multiplier) }.getOrNull() ?: return null
        val balance = found.groups["balance"]?.value?.let { digits(it).toLongOrNull() }
            ?.let { runCatching { Math.multiplyExact(it, multiplier) }.getOrNull() }
        val account = found.groups["account"]?.value?.let(::digits)?.takeIf { it.isNotBlank() }
        return BankSmsAnalysis(
            provider = "custom",
            kind = kind,
            amountMinor = amountMinor,
            balanceAfterMinor = balance,
            title = if (kind == "income") "واریز بانکی" else "برداشت بانکی",
            confidence = "high",
            accountNumber = account
        )
    }

    private fun compile(template: String): Regex {
        val out = StringBuilder()
        var cursor = 0
        placeholder.findAll(template).forEach { match ->
            appendLiteral(out, template.substring(cursor, match.range.first))
            val name = match.groupValues[1]
            val capture = when (name) {
                "account" -> "[0-9]{6,24}"
                else -> "[0-9]+(?:[,٬،.\\s]+[0-9]+)*"
            }
            out.append("(?<").append(name).append(">").append(capture).append(")")
            cursor = match.range.last + 1
        }
        appendLiteral(out, template.substring(cursor))
        return Regex(out.toString())
    }

    private fun appendLiteral(out: StringBuilder, value: String) {
        value.forEach { ch ->
            if (ch.isWhitespace()) out.append("\\s*")
            else out.append(Regex.escape(ch.toString()))
        }
    }

    private fun normalizeText(value: String): String = value.mapNotNull { ch ->
        when (ch) {
            in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
            in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
            'ي', 'ى' -> 'ی'
            'ك' -> 'ک'
            '\\u200c' -> null
            '\\u200e', '\\u200f', '\\u202a', '\\u202b', '\\u202c', '\\u2066', '\\u2067', '\\u2068', '\\u2069' -> ' '
            else -> ch
        }
    }.joinToString("").lowercase()

    private fun digits(value: String): String = normalizeText(value).filter(Char::isDigit)
}
