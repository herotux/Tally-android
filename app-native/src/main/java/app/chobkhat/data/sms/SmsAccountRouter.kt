package app.chobkhat.data.sms

import app.chobkhat.data.local.ChobKhatDatabase
import app.chobkhat.data.local.SmsInboxEntity
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

/** Stores transaction-like bank messages and routes them only when evidence identifies one account. */
internal object SmsAccountRouter {
    private fun digits(value: String): String = value.mapNotNull { ch ->
        when (ch) {
            in '۰'..'۹' -> (ch.code - '۰'.code).toString()
            in '٠'..'٩' -> (ch.code - '٠'.code).toString()
            else -> if (ch.isDigit()) ch.toString() else null
        }
    }.joinToString("")

    private fun containsFullNumber(body: String, rawNumber: String): Boolean {
        val number = digits(rawNumber)
        if (number.length < 8) return false
        val normalizedBody = body.map { ch ->
            when (ch) {
                in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                else -> ch
            }
        }.joinToString("")
        val pattern = number.map { Regex.escape(it.toString()) }.joinToString("[\\s,،.\\-_/]*")
        return Regex("(?<!\\d)$pattern(?!\\d)").containsMatchIn(normalizedBody)
    }

    private fun normalizeSender(value: String): String {
        val normalized = value.map { ch ->
            when (ch) {
                in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                else -> ch
            }
        }.joinToString("").lowercase().filter { it.isLetterOrDigit() }
        return when {
            normalized.startsWith("0098") -> "0" + normalized.drop(4)
            normalized.startsWith("98") && normalized.length >= 12 -> "0" + normalized.drop(2)
            else -> normalized
        }
    }

    internal fun resolveAccountId(accounts: List<Pair<String, String>>, messageBody: String): String? {
        if (accounts.isEmpty()) return null
        val matches = accounts.filter { (_, rawNumber) -> containsFullNumber(messageBody, rawNumber) }
        return when {
            matches.size == 1 -> matches.single().first
            matches.size > 1 -> null
            accounts.size == 1 && digits(accounts.single().second).length < 8 -> accounts.single().first
            else -> null
        }
    }

    /** Sepah messages are routed only by an exact full bank-account number in the SMS body. */
    internal fun resolveSepahAccountId(accounts: List<Pair<String, String>>, messageBody: String): String? {
        val matches = accounts.filter { (_, rawNumber) -> containsFullNumber(messageBody, rawNumber) }
        return matches.singleOrNull()?.first
    }

    private fun accountIdentifiers(payloadJson: String): List<String> = runCatching {
        val meta = JSONObject(payloadJson)
        listOf("bankAccountNumber", "bankCardNumber", "bankIban", "bankSheba", "iban")
            .map { digits(meta.optString(it)) }
            .filter { it.length >= 8 }
            .distinct()
    }.getOrDefault(emptyList())

    private fun routeAccount(
        accounts: List<app.chobkhat.data.local.AccountEntity>,
        body: String,
        provider: String,
        linkedIds: Set<String>,
        extractedAccountNumber: String?
    ): String? {
        // Sepah is strict: no sender-only, bank-only, card, IBAN, or partial-number routing.
        // The full bankAccountNumber must appear in the actual transaction SMS.
        if (provider == "sepah") {
            val sepahAccounts = accounts.mapNotNull { account ->
                val meta = runCatching { JSONObject(account.payloadJson) }.getOrNull() ?: return@mapNotNull null
                if (!meta.optString("bankId").equals("sepah", true)) return@mapNotNull null
                account.id to meta.optString("bankAccountNumber")
            }
            return resolveSepahAccountId(sepahAccounts, body)
        }

        // If the SMS exposes an account number, route only by that exact bankAccountNumber.
        // A matching card/IBAN or a single account from the same bank must not override a mismatch.
        if (!extractedAccountNumber.isNullOrBlank()) {
            val exactMatches = accounts.filter { account ->
                val stored = runCatching {
                    JSONObject(account.payloadJson).optString("bankAccountNumber")
                }.getOrDefault("")
                digits(stored) == digits(extractedAccountNumber)
            }
            return exactMatches.singleOrNull()?.id
        }

        // A per-account template may extract an account number when the generic parser
        // cannot identify a standard account-number field.
        val templateMatches = accounts.filter { account ->
            val extracted = AccountSmsTemplateParser.analyze(account, body)?.accountNumber
            !extracted.isNullOrBlank() && accountIdentifiers(account.payloadJson).any { it == digits(extracted) }
        }
        if (templateMatches.size == 1) return templateMatches.single().id
        if (templateMatches.size > 1) return null

        val identifierMatches = accounts.filter { account ->
            accountIdentifiers(account.payloadJson).any { identifier -> containsFullNumber(body, identifier) }
        }
        if (identifierMatches.size == 1) return identifierMatches.single().id
        if (identifierMatches.size > 1) return null

        if (provider != "generic") {
            val bankMatches = accounts.filter { account ->
                runCatching { JSONObject(account.payloadJson).optString("bankId").equals(provider, true) }.getOrDefault(false)
            }
            if (bankMatches.size == 1) return bankMatches.single().id
            if (bankMatches.size > 1) return null
        }

        // Preserve the old sender-link fallback only when it identifies one account and
        // that account has no stored bank identifiers. Never guess between numbered accounts.
        val linked = accounts.filter { it.id in linkedIds }
        return linked.singleOrNull()?.id
    }

    suspend fun store(
        db: ChobKhatDatabase,
        sender: String,
        body: String,
        receivedAt: Long,
        source: String
    ) {
        if (sender.isBlank() || body.isBlank()) return
        val links = db.accountSmsSenders().findEnabledSenders().filter {
            normalizeSender(it.sender) == normalizeSender(sender)
        }
        val accounts = db.accounts().getAllNow()
        val linkedIds = links.map { it.accountId }.toSet()
        val analysis = BankSmsAnalyzer.analyze(sender, body)
        val hasMatchingCustomTemplate = accounts.any { account ->
            account.id in linkedIds && AccountSmsTemplateParser.analyze(account, body) != null
        }

        // A linked sender is not enough: only a recognized transaction or a matching
        // account-specific template may enter the review inbox. This blocks ads, OTPs,
        // bills and carrier top-ups that happen to contain an amount.
        if (analysis == null && !hasMatchingCustomTemplate) return

        val detectedBankId = BankSmsAnalyzer.detectBankId(sender, body) ?: analysis?.provider ?: "generic"
        if (detectedBankId == "sepah" && analysis == null) return

        val accountNumber = analysis?.accountNumber?.let(::digits).orEmpty()
        if (accountNumber.isNotBlank() &&
            db.smsAccountSuggestionDecisions().isDismissed(accountNumber)
        ) return

        val accountId = routeAccount(
            accounts, body, detectedBankId, linkedIds,
            analysis?.accountNumber
        )

        val normalizedBody = body.map { ch ->
            when (ch) {
                in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                'ي' -> 'ی'
                'ك' -> 'ک'
                else -> ch
            }
        }.joinToString("").lowercase().filter(Char::isLetterOrDigit)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalizedBody.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val stableKey = "bank-sms:$receivedAt:$digest"
        db.smsInbox().insert(
            SmsInboxEntity(
                id = UUID.nameUUIDFromBytes(stableKey.toByteArray(Charsets.UTF_8)).toString(),
                sender = sender,
                body = body,
                receivedAt = receivedAt,
                accountId = accountId,
                source = source
            )
        )
    }
}
