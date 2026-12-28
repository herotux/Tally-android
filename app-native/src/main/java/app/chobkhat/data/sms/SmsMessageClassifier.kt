package app.chobkhat.data.sms

/**
 * First-stage SMS classification. This class does not create transactions:
 * it only rejects known non-transaction families and decides whether a
 * message has enough ledger evidence to be passed to a bank parser.
 */
internal enum class SmsMessageClass {
    TRANSACTION_CANDIDATE,
    OTP,
    SECURITY,
    FAILED_TRANSACTION,
    ADVERTISEMENT,
    CARRIER_SERVICE,
    BILL_OR_UTILITY,
    INFORMATIONAL,
    UNKNOWN
}

internal object SmsMessageClassifier {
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

    private val amountPattern = Regex("""(?:مبلغ\s*[:：]?\s*[0-9][0-9,٬.]*|(?:واریز|وصول|برداشت|خرید\s*اینترنتی)\s*[:：]\s*[0-9][0-9,٬.]*|[0-9][0-9,٬.]*\s*(?:ریال|تومان))""")
    private val numericPattern = Regex("""[0-9][0-9,٬.]*""")
    private val ledgerVerbPattern = Regex(
        """(?:واریز|وصول|برداشت|خرید\s*(?:اینترنتی|با\s*کارت)|تراکنش\s*خرید|کسر\s*از\s*(?:حساب|کارت)|پرداخت\s*از\s*(?:حساب|کارت))"""
    )

    fun classify(sender: String, body: String, bankId: String? = null): SmsMessageClass {
        if (body.isBlank()) return SmsMessageClass.UNKNOWN

        val text = normalize(body)
        val senderText = normalize(sender)

        // Authentication and one-time codes are never completed money movements.
        if (
            Regex("""(?:رمز\s*(?:پویا|یکبار\s*مصرف)|رمز\s*:\s*[0-9]{4,}|کد\s*(?:تایید|تأیید|امنیتی)\s*[:：]?\s*[0-9]{4,}|\botp\b)""")
                .containsMatchIn(text) ||
            (text.contains("رمز") && !ledgerVerbPattern.containsMatchIn(text))
        ) return SmsMessageClass.OTP

        // Login, device, and account-security notifications are not transactions.
        if (
            listOf(
                "ورود به موبایل بانک", "ورود به همراه بانک", "ورود به حساب",
                "ورود موفق", "دستگاه جدید", "تغییر رمز", "فعال سازی رمز",
                "فعال‌سازی رمز", "هشدار امنیتی", "تلاش ناموفق برای ورود"
            ).any(text::contains)
        ) return SmsMessageClass.SECURITY

        // A failed or cancelled operation must not become a completed transaction.
        if (
            listOf(
                "تراکنش ناموفق", "پرداخت ناموفق", "عملیات ناموفق",
                "انجام نشد", "موفق نبود", "لغو شد", "خطا در انجام",
                "تراکنش ناموفق بود", "عدم انجام تراکنش"
            ).any(text::contains)
        ) return SmsMessageClass.FAILED_TRANSACTION

        // Utility bills and bill reminders are excluded even when they contain an amount.
        if (
            listOf(
                "شناسه قبض", "شناسه پرداخت", "قبض تلفن", "قبض برق",
                "قبض گاز", "قبض آب", "پرداخت قبض", "صورتحساب تلفن",
                "صورتحساب برق", "بدهی قبض"
            ).any(text::contains) ||
            (text.contains("قبض") && !text.contains("برداشت از حساب"))
        ) return SmsMessageClass.BILL_OR_UTILITY

        // Carrier packages/top-ups and carrier promotions are not bank transactions.
        val carrierSender = listOf("همراه اول", "ایرانسل", "رایتل", "mci", "irancell")
            .any(senderText::contains)
        val carrierContent = listOf(
            "بسته اینترنت", "بسته‌ی اینترنت", "بسته اینترنتی",
            "شارژ سیم کارت", "شارژ سیم‌کارت", "شارژ اعتباری",
            "خرید شارژ", "تمدید بسته", "هدیه اینترنت"
        ).any(text::contains)
        if (carrierSender || carrierContent) return SmsMessageClass.CARRIER_SERVICE

        // Marketing language is rejected unless a parser-specific transaction template
        // is independently recognized later. Do not reject on the word "شارژ" alone.
        if (
            listOf(
                "پیشنهاد ویژه", "تخفیف ویژه", "جشنواره فروش",
                "فرصت محدود", "همین حالا خرید کنید", "هدیه رایگان",
                "برای خرید کلیک", "تبلیغات"
            ).any(text::contains)
        ) return SmsMessageClass.ADVERTISEMENT

        val provider = bankId?.lowercase()?.takeIf { it.isNotBlank() }
            ?: BankSmsAnalyzer.detectBankId(sender, body)

        // Dedicated parsers are responsible for validating their bank's exact template.
        if (provider == "sepah") {
            return if (ledgerVerbPattern.containsMatchIn(text) && numericPattern.containsMatchIn(text)) {
                SmsMessageClass.TRANSACTION_CANDIDATE
            } else {
                SmsMessageClass.INFORMATIONAL
            }
        }
        if (provider == "blu") {
            val bluMovement = listOf("از حساب شما پرید", "به حساب شما نشست")
                .any(text::contains)
            return if (
                (ledgerVerbPattern.containsMatchIn(text) || bluMovement) &&
                amountPattern.containsMatchIn(text)
            ) {
                SmsMessageClass.TRANSACTION_CANDIDATE
            } else {
                SmsMessageClass.INFORMATIONAL
            }
        }

        val hasAmount = amountPattern.containsMatchIn(text)
        val hasLedgerVerb = ledgerVerbPattern.containsMatchIn(text)
        val hasBankEvidence = listOf(
            "حساب", "سپرده", "کارت", "مانده", "موجودی", "تراکنش",
            "شماره پیگیری", "پذیرنده", "پایانه", "بانک",
            "از حساب شما", "به حساب شما"
        ).any(text::contains)

        // Generic messages need all three independent signals. A bare "واریز:"
        // or a number with a currency unit is not sufficient evidence.
        return when {
            hasAmount && hasLedgerVerb && hasBankEvidence -> SmsMessageClass.TRANSACTION_CANDIDATE
            hasAmount && hasLedgerVerb -> SmsMessageClass.UNKNOWN
            else -> SmsMessageClass.INFORMATIONAL
        }
    }
}
