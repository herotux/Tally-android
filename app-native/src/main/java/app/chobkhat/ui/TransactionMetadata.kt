package app.chobkhat.ui

import app.chobkhat.data.local.TransactionEntity
import org.json.JSONObject

/** Returns the actual category, not the free-form transaction description. */
internal fun TransactionEntity.categoryLabel(): String {
    val payload = runCatching { JSONObject(payloadJson) }.getOrNull()
    val saved = payload?.optString("category").orEmpty().trim()
    if (saved.isNotBlank()) return saved
    val legacy = payload?.optString("cat").orEmpty().trim()
    if (legacy.isNotBlank()) {
        return when (legacy.lowercase()) {
            "groceries" -> "مواد غذایی"
            "food" -> "غذا و رستوران"
            "transport" -> "حمل‌ونقل"
            "housing" -> "اجاره و خانه"
            "bills" -> "قبوض"
            "shopping" -> "خرید"
            "education" -> "آموزش"
            "health" -> "سلامت"
            "fun" -> "تفریح"
            "family" -> "خانواده"
            "other" -> "سایر"
            "income" -> "درآمد"
            "gift" -> "هدیه"
            "otherin" -> "سایر درآمدها"
            else -> legacy
        }
    }
    // A transaction description is not a category. Never turn free-form titles into ring slices.
    return "سایر"
}
