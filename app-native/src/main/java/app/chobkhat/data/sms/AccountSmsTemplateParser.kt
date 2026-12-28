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
        val compiled = runCatching { compile(normalizeText(template)) }.getOrNull() ?: return null
        val found = compiled.regex.find(normalizedBody) ?: return null
        val amountRaw = compiled.groupIndices["amount"]?.let { found.groups[it]?.value } ?: return null
        val amount = digits(amountRaw).toLongOrNull()?.takeIf { it > 0L } ?: return null
        val multiplier = if (unit == "IRT") 10L else 1L
        val amountMinor = runCatching { Math.multiplyExact(amount, multiplier) }.getOrNull() ?: return null
        val balance = compiled.groupIndices["balance"]?.let { found.groups[it]?.value }
            ?.let { digits(it).toLongOrNull() }
            ?.let { runCatching { Math.multiplyExact(it, multiplier) }.getOrNull() }
        val account = compiled.groupIndices["account"]?.let { found.groups[it]?.value }
            ?.let(::digits)?.takeIf { it.isNotBlank() }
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

    private data class CompiledTemplate(
        val regex: Regex,
        val groupIndices: Map<String, Int>
    )

    private fun compile(template: String): CompiledTemplate {
        val out = StringBuilder()
        val groupIndices = mutableMapOf<String, Int>()
        var groupIndex = 0
        var cursor = 0
        placeholder.findAll(template).forEach { match ->
            appendLiteral(out, template.substring(cursor, match.range.first))
            val name = match.groupValues[1]
            val capture = when (name) {
                "account" -> "[0-9]{6,24}"
                else -> "[0-9]+(?:[,٬،.\\s]+[0-9]+)*"
            }
            groupIndex += 1
            groupIndices.putIfAbsent(name, groupIndex)
            out.append("(").append(capture).append(")")
            cursor = match.range.last + 1
        }
        appendLiteral(out, template.substring(cursor))
        return CompiledTemplate(Regex(out.toString()), groupIndices)
    }

    private fun appendLiteral(out: StringBuilder, value: String) {
        value.forEach { ch ->
            if (ch.isWhitespace()) out.append("\\s*")
            else out.append(Regex.escape(ch.toString()))
        }
    }

    private fun normalizeText(value: String): String = value.mapNotNull { ch ->
        when {
            ch in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
            ch in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
            ch == 'ي' || ch == 'ى' -> 'ی'
            ch == 'ك' -> 'ک'
            ch.code == 0x200c -> null
            ch.code in setOf(0x200e, 0x200f, 0x202a, 0x202b, 0x202c, 0x2066, 0x2067, 0x2068, 0x2069) -> ' '
            else -> ch
        }
    }.joinToString("").lowercase()

    private fun digits(value: String): String = normalizeText(value).filter(Char::isDigit)
}
