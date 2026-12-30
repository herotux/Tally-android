package app.chobkhat.data.sms

/**
 * Parsed bank-ledger movement. amountMinor preserves the unit in the original SMS;
 * unit conversion is deliberately not guessed from the number of digits.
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
                '\u200e', '\u200f', '\u202a', '\u202b', '\u202c',
                '\u2066', '\u2067', '\u2068', '\u2069' -> ' '
                else -> ch
            }
        }
        .joinToString("")
        .replace("\u200c", "")
        .lowercase()

    private fun number(raw: String?): Long? =
        raw.orEmpty().filter(Char::isDigit).toLongOrNull()?.takeIf { it > 0L }

    private fun capture(text: String, regex: Regex): Long? =
        regex.find(text)?.groupValues?.getOrNull(1)?.let(::number)

    private val balanceRegex = Regex(
        """(?:مانده|موجودی|باقی\s*مانده)\s*[:：]?\s*([0-9][0-9,٬.]*)"""
    )
    private val accountRegex = Regex(
        """(?:شماره\s*)?(?:حساب|سپرده)\s*[:：]?\s*([0-9]{8,})"""
    )

    fun detectBankId(sender: String, body: String): String? {
        val senderText = normalize(sender)
        val text = normalize(body)
        // Sender identity has priority. Body keywords are a fallback for bank-branded
        // notifications whose Android sender is an app package rather than a short code.
        val source = "$senderText $text"
        return when {
            senderText.contains("notification:blu") || senderText.contains("com.samanpr.blu") ||
                senderText == "blu" || senderText.contains("بلوبانک") -> "blu"
            source.contains("سپه") || source.contains("sepah") || source.contains("sphbank") -> "sepah"
            source.contains("ملت") -> "mellat"
            source.contains("ملی") -> "melli"
            source.contains("تجارت") -> "tejarat"
            source.contains("صادرات") -> "saderat"
            source.contains("پارسیان") -> "parsian"
            source.contains("پاسارگاد") -> "pasargad"
            source.contains("سامان") -> "saman"
            source.contains("مسکن") -> "maskan"
            source.contains("کشاورزی") -> "keshavarzi"
            source.contains("رفاه") -> "refah"
            source.contains("پست بانک") -> "postbank"
            else -> null
        }
    }

    fun analyze(sender: String, body: String, bankId: String? = null): BankSmsAnalysis? {
        if (body.isBlank()) return null

        val classification = SmsMessageClassifier.classify(sender, body, bankId)
        if (classification != SmsMessageClass.TRANSACTION_CANDIDATE) return null

        val text = normalize(body)
        val senderValue = normalize(sender)
        val bank = bankId.orEmpty().ifBlank { detectBankId(sender, body).orEmpty() }.lowercase()
        val provider = when {
            senderValue.contains("notification:blu") || senderValue.contains("com.samanpr.blu") ||
                senderValue == "blu" || bank == "blu" -> "blu"
            bank == "sepah" || senderValue.contains("sepah") || senderValue.contains("sph") ||
                senderValue.contains("سپه") || text.contains("بانک سپه") ||
                text.contains("@ebank.banksepah.ir") || text.contains("@ebank.sphbank.ir") -> "sepah"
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

    /** Sepah patterns are intentionally exact and based on the user's real message corpus. */
    private fun parseSepah(text: String): BankSmsAnalysis? {
        if (Regex("""(?:رمز\s*(?:پویا|یکبار\s*مصرف)|رمز\s*:\s*[0-9]{4,}|کد\s*(?:تایید|تأیید))""")
                .containsMatchIn(text)
        ) return null

        if (text.contains("پرداخت گروهی") && text.contains("واریز گروهی")) {
            return result(
                "sepah", "income",
                capture(text, Regex("""مبلغ\s*[:：]?\s*([0-9][0-9,٬.]*)""")),
                text, "واریز گروهی", "high"
            )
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

    /** Blu's app notification wording is handled separately from SMS bank templates. */
    private fun parseBlu(text: String): BankSmsAnalysis? {
        if (
            listOf("رمز پویا", "رمز یکبار مصرف", "کد تایید", "کد تأیید", "کد امنیتی", "otp")
                .any(text::contains)
        ) return null

        val bluAmount = Regex(
            """([0-9][0-9,٬.]*)\s*(ریال|تومان)\s*[^\n]{0,50}(از\s*حساب(?:\s*شما)?\s*پرید|به\s*حساب(?:\s*شما)?\s*نشست)"""
        )
        val match = bluAmount.find(text)
        if (match != null) {
            var amount = number(match.groupValues[1]) ?: return null
            if (match.groupValues[2] == "تومان") {
                amount = runCatching { Math.multiplyExact(amount, 10L) }.getOrNull() ?: return null
            }
            val kind = if (match.groupValues[3].contains("پرید")) "expense" else "income"
            return result(
                "blu", kind, amount, text,
                if (kind == "income") "واریز بلوبانک" else "برداشت بلوبانک", "high"
            )
        }

        return parseBluDirectional(text)
    }

    private fun parseBluDirectional(text: String): BankSmsAnalysis? {
        val income = Regex(
            """(?:واریز|دریافت)\s*(?:به\s*حساب(?:\s*شما)?\s*)?(?:وجه\s*)?(?:مبلغ\s*[:：]?\s*|[:：]\s*)([0-9][0-9,٬.]*)"""
        )
        capture(text, income)?.let {
            return result("blu", "income", it, text, "واریز بلوبانک", "medium")
        }

        val expense = Regex(
            """(?:برداشت|انتقال|خرید)\s*(?:از\s*(?:حساب|کارت)(?:\s*شما)?\s*)?(?:وجه\s*)?(?:مبلغ\s*[:：]?\s*|[:：]\s*)([0-9][0-9,٬.]*)"""
        )
        capture(text, expense)?.let {
            return result("blu", "expense", it, text, "تراکنش بلوبانک", "medium")
        }
        return null
    }

    /**
     * Generic parsing requires the classifier's three independent signals:
     * amount + explicit ledger verb + banking evidence. A currency amount or
     * "واریز:" by itself is never accepted.
     */
    private fun parseGeneric(text: String): BankSmsAnalysis? {
        val income = Regex(
            """(?:واریز|وصول)\s*(?:به\s*حساب(?:\s*شما)?\s*)?(?:مبلغ\s*[:：]?\s*|[:：]\s*)([0-9][0-9,٬.]*)"""
        )
        capture(text, income)?.let {
            return result("generic", "income", it, text, "واریز بانکی", "high")
        }

        val withdrawal = Regex(
            """برداشت\s*(?:از\s*(?:حساب|سپرده|کارت)(?:\s*شما)?\s*)?(?:مبلغ\s*[:：]?\s*|[:：]\s*)([0-9][0-9,٬.]*)"""
        )
        capture(text, withdrawal)?.let {
            return result("generic", "expense", it, text, "برداشت بانکی", "high")
        }

        val cardPurchase = Regex(
            """(?:خرید\s*(?:اینترنتی|با\s*کارت)|تراکنش\s*خرید)\s*(?:مبلغ\s*[:：]?\s*|[:：]\s*)([0-9][0-9,٬.]*)"""
        )
        capture(text, cardPurchase)?.let {
            return result("generic", "expense", it, text, "خرید بانکی", "medium")
        }

        val accountPayment = Regex(
            """(?:پرداخت|کسر)\s*از\s*(?:حساب|کارت)(?:\s*شما)?\s*(?:مبلغ\s*[:：]?\s*|[:：]\s*)([0-9][0-9,٬.]*)"""
        )
        capture(text, accountPayment)?.let {
            return result("generic", "expense", it, text, "پرداخت بانکی", "medium")
        }

        return null
    }
}
