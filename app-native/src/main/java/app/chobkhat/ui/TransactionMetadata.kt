package app.chobkhat.ui

import app.chobkhat.data.local.TransactionEntity
import org.json.JSONObject

/** Returns the actual category, not the free-form transaction description. */
internal fun TransactionEntity.categoryLabel(): String {
    val payload = runCatching { JSONObject(payloadJson) }.getOrNull()
    val saved = payload?.optString("category").orEmpty().trim()
    if (saved.isNotBlank()) return saved
    val legacy = payload?.optString("cat").orEmpty().trim()
    if (legacy.isNotBlank()) return legacy
    return title.ifBlank { "سایر" }
}
