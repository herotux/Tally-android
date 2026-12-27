package app.chobkhat.data.sms

internal object SmsSenderNormalizer {
    fun normalize(value: String): String {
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

    fun messageId(sender: String, receivedAt: Long, accountId: String): String =
        java.util.UUID.nameUUIDFromBytes(
            "${normalize(sender)}:$receivedAt:$accountId".toByteArray(Charsets.UTF_8)
        ).toString()

    fun legacyMessageId(sender: String, receivedAt: Long, accountId: String): String =
        java.util.UUID.nameUUIDFromBytes(
            "$sender:$receivedAt:$accountId".toByteArray(Charsets.UTF_8)
        ).toString()
}
