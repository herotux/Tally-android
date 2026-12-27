package app.chobkhat.data.sms

import app.chobkhat.data.local.ChobKhatDatabase
import app.chobkhat.data.local.SmsInboxEntity
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

/**
 * Routes a bank message to the account whose full account number is present in the SMS.
 * Sender links remain an allow-list; they are not sufficient to choose between accounts
 * that share the same bank sender.
 */
internal object SmsAccountRouter {
    private fun digits(value: String): String = value.mapNotNull { ch ->
        when (ch) {
            in '۰'..'۹' -> (ch.code - '۰'.code).toString()
            in '٠'..'٩' -> (ch.code - '٠'.code).toString()
            else -> if (ch.isDigit()) ch.toString() else null
        }
    }.joinToString("")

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

    /**
     * Pure resolver used by tests. A sender-only fallback is allowed only when exactly
     * one linked account exists and that account has no usable account number.
     */
    internal fun resolveAccountId(
        accounts: List<Pair<String, String>>,
        messageBody: String
    ): String? {
        if (accounts.isEmpty()) return null
        val bodyDigits = digits(messageBody)
        val matches = accounts.filter { (_, rawNumber) ->
            val number = digits(rawNumber)
            number.length >= 8 && bodyDigits.contains(number)
        }
        return when {
            matches.size == 1 -> matches.single().first
            matches.size > 1 -> null
            accounts.size == 1 && digits(accounts.single().second).length < 8 -> accounts.single().first
            else -> null
        }
    }

    suspend fun store(
        db: ChobKhatDatabase,
        sender: String,
        body: String,
        receivedAt: Long,
        source: String
    ) {
        if (sender.isBlank() || body.isBlank()) return
        val normalizedSender = normalizeSender(sender)
        val links = db.accountSmsSenders().findEnabledSenders().filter {
            normalizeSender(it.sender) == normalizedSender
        }.distinctBy { it.accountId }
        if (links.isEmpty()) return

        val accounts = links.mapNotNull { link ->
            db.accounts().get(link.accountId)?.let { account ->
                val accountNumber = runCatching {
                    JSONObject(account.payloadJson).optString("bankAccountNumber")
                }.getOrDefault("")
                account.id to accountNumber
            }
        }
        val accountId = resolveAccountId(accounts, body)

        // Stable fingerprint: duplicate delivery through aliases/listeners must not create
        // another inbox item. Include account routing so an unmatched item never shadows
        // a correctly matched one.
        val normalizedBody = body.map { ch ->
            when (ch) {
                in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
                in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
                else -> ch
            }
        }.joinToString("").lowercase().filter(Char::isLetterOrDigit)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalizedBody.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val stableKey = "bank-sms:$receivedAt:$digest:${accountId ?: "unassigned"}"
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
