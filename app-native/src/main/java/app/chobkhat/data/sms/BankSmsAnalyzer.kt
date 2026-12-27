package app.chobkhat.data.sms

/**
 * Bank-specific SMS parsing. Parsers are deliberately conservative: messages that look
 * like OTP/authorization notices or do not expose a reliable transaction amount are ignored.
 */
data class BankSmsAnalysis(
    val provider: String,
    val kind: String,
    val amountMinor: Long,
    val balanceAfterMinor: Long?,
    val title: String,
    val confidence: String,
    val accountNumber: String?
)

object BankSmsAnalyzer {
    private fun normalize(value: String): String = value
        .map { ch ->
            when (ch) {
                in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                'ي', 'ى' -> 'ی'
                'ك' -> 'ک'
                'أ', 'إ' -> 'ا'
                '\u200e', '\u200f', '\u202a', '\u202b', '\u202c', '\u2066', '\u2067', '\u2068', '\u2069' -> ' '
                else -> ch
            }
        }
        .joinToString("")
        .replace("\u200c", "")
        .lowercase()

    private fun number(raw: String?): Long? {
        val digits = raw.orEmpty().filter(Char::isDigit)
        return digits.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun capture(text: String, regex: Regex): Long? =
        regex.find(text)?.groupValues?.getOrNull(1)?.let(::number)

    private val balanceRegex = Regex("""(?:مانده|موجودی|باقی\s*مانده)\s*[:：]?\s*([0-9][0-9,٬.]*)""")
    private val accountRegex = Regex("""(?:حساب|سپرده)\s*[:：]?\s*([0-9]{8,})""")

    fun detectBankId(sender: String, body: String): String? {
        val text = normalize("$sender $body")
        return when {
            text.contains("notification:blu") || text.contains("com.samanpr.blu") || text.contains("بلوبانک") || text.contains("blu") -> "blu"
            text.contains("سپه") || text.contains("sepah") || text.contains("sphbank") -> "sepah"
            text.contains("ملت") -> "mellat"
            text.contains("ملی") -> "melli"
            text.contains("تجارت") -> "tejarat"
            text.contains("صادرات") -> "saderat"
            text.contains("پارسیان") -> "parsian"
            text.contains("پاسارگاد") -> "pasargad"
            text.contains("سامان") -> "saman"
            text.contains("مسکن") -> "maskan"
            text.contains("کشاورزی") -> "keshavarzi"
            text.contains("رفاه") -> "refah"
            text.contains("پست بانک") -> "postbank"
            else -> null
        }
    }

    fun analyze(sender: String, body: String, bankId: String? = null): BankSmsAnalysis? {
        if (body.isBlank()) return null
        val text = normalize(body)
        val senderValue = normalize(sender)
        val bank = bankId.orEmpty().ifBlank { detectBankId(sender, body).orEmpty() }.lowercase()
        val provider = when {
            senderValue.contains("notification:blu") || senderValue.contains("blu") || bank == "blu" -> "blu"
            bank == "sepah" || senderValue.contains("sepah") || senderValue.contains("sph") || senderValue.contains("سپه") || text.contains("بانک سپه") || text.contains("@ebank.banksepah.ir") || text.contains("@ebank.sphbank.ir") -> "sepah"
            else -> "generic"
        }
        return when (provider) {
            "sepah" -> parseSepah(text)
            "blu" -> parseBlu(text)
            else -> parseGeneric(text)
        }
    }

    private fun result(
        provider: String,
        kind: String,
        amount: Long?,
        text: String,
        title: String,
        confidence: String
    ): BankSmsAnalysis? {
        val value = amount ?: return null
        if (value <= 0L) return null
        val balance = capture(text, balanceRegex)
        val account = accountRegex.find(text)?.groupValues?.getOrNull(1)
        return BankSmsAnalysis(provider, kind, value, balance, title, confidence, account)
    }

    /** Sepah formats are based on the user's real 362-message export. */
    private fun parseSepah(text: String): BankSmsAnalysis? {
        // OTP / authorization messages are not completed transactions.
        if ((text.contains("رمز") || text.contains("اعتبار")) && !text.contains("مانده")) return null

        if (text.contains("پرداخت گروهی") && Regex("""واریز\s*گروهی""").containsMatchIn(text)) {
            return result("sepah", "income", capture(text, Regex("""مبلغ\s*[:：]?\s*([0-9][0-9,٬.]*)""")),
                text, "واریز گروهی", "high")
        }
        capture(text, Regex("""واریز\s*[:：]\s*([0-9][0-9,٬.]*)"""))?.let {
            return result("sepah", "income", it, text, "واریز بانکی", "high")
        }
        capture(text, Regex("""برداشت\s*[:：]\s*([0-9][0-9,٬.]*)"""))?.let {
            return result("sepah", "expense", it, text, "برداشت بانکی", "high")
        }
        capture(text, Regex("""خرید\s*اینترنتی\s*[:：]\s*([0-9][0-9,٬.]*)"""))?.let {
            return result("sepah", "expense", it, text, "خرید اینترنتی", "high")
        }
        return null
    }

    /**
     * Blu's official notification wording from the legacy Tally implementation.
     * Examples: "1,300,000 ریال از حساب شما پرید" (expense) and
     * "… ریال به حساب شما نشست" (income). Do not generalize these phrases to other banks.
     */
    private fun parseBlu(text: String): BankSmsAnalysis? {
        if (text.contains("رمز") || text.contains("کد تایید") || text.contains("کد تأیید") ||
            text.contains("کد امنیتی") || text.contains("otp")) return null

        val bluAmount = Regex("""([0-9][0-9,٬.]*)\s*(ریال|تومان)?[^\n]{0,50}(از\s*حساب(?:\s*شما)?\s*پرید|به\s*حساب(?:\s*شما)?\s*نشست)""")
        val match = bluAmount.find(text)
        if (match != null) {
            var amount = number(match.groupValues[1]) ?: return null
            val unit = match.groupValues[2]
            if (unit == "تومان") amount *= 10L
            val direction = match.groupValues[3]
            val kind = if (direction.contains("پرید")) "expense" else "income"
            return result("blu", kind, amount, text,
                if (kind == "income") "واریز بلوبانک" else "برداشت بلوبانک", "high")
        }

        // Compatibility with explicit wording used by some Blu notification versions.
        return parseDirectional("blu", text)
    }

    /** Conservative fallback for other banks; unknown wording is left for manual review. */
    private fun parseGeneric(text: String): BankSmsAnalysis? {
        if ((text.contains("رمز") || text.contains("رمز پویا") || text.contains("کد تایید") ||
                text.contains("کد تأیید") || text.contains("اعتبار")) && !text.contains("مانده")) return null
        return parseDirectional("generic", text)
    }

    private fun parseDirectional(provider: String, text: String): BankSmsAnalysis? {
        val income = Regex("""(?:واریز|وصول)\s*(?:مبلغ)?\s*[:：]?\s*([0-9][0-9,٬.]*)""")
        val expense = Regex("""(?:برداشت|خرید اینترنتی|خرید|پرداخت|کسر)\s*(?:مبلغ)?\s*[:：]?\s*([0-9][0-9,٬.]*)""")
        capture(text, income)?.let {
            return result(provider, "income", it, text, "واریز بانکی", "medium")
        }
        capture(text, expense)?.let {
            return result(provider, "expense", it, text, "برداشت بانکی", "medium")
        }
        // Some bank templates put the amount first and the direction later.
        val amount = capture(text, Regex("""مبلغ\s*[:：]?\s*([0-9][0-9,٬.]*)""")) ?: return null
        return when {
            Regex("""واریز|وصول""").containsMatchIn(text) ->
                result(provider, "income", amount, text, "واریز بانکی", "low")
            Regex("""برداشت|خرید|پرداخت|کسر""").containsMatchIn(text) ->
                result(provider, "expense", amount, text, "برداشت بانکی", "low")
            else -> null
        }
    }
}
