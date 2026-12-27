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

    // Include the body so distinct messages sharing a provider timestamp stay distinct.
    fun messageId(sender: String, receivedAt: Long, accountId: String, body: String): String =
        java.util.UUID.nameUUIDFromBytes(
            "v2:${normalize(sender)}:$receivedAt:$accountId:${body.trim()}".toByteArray(Charsets.UTF_8)
        ).toString()

    // Recognize rows imported by earlier app versions.
    fun previousMessageId(sender: String, receivedAt: Long, accountId: String): String =
        java.util.UUID.nameUUIDFromBytes(
            "${normalize(sender)}:$receivedAt:$accountId".toByteArray(Charsets.UTF_8)
        ).toString()

    // Backward-compatible identity for callers and rows created before body-aware IDs.
    fun messageId(sender: String, receivedAt: Long, accountId: String): String =
        previousMessageId(sender, receivedAt, accountId)

    fun legacyMessageId(sender: String, receivedAt: Long, accountId: String): String =
        java.util.UUID.nameUUIDFromBytes(
            "$sender:$receivedAt:$accountId".toByteArray(Charsets.UTF_8)
        ).toString()
}
