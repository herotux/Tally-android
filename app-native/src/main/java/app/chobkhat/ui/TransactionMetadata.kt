package app.chobkhat.ui

import app.chobkhat.data.local.TransactionEntity
import org.json.JSONObject

/** Pure category resolution, kept independent of Android APIs for local unit tests. */
internal fun resolveCategoryLabel(savedCategory: String?, legacyCategory: String?): String {
    val saved = savedCategory.orEmpty().trim()
    if (saved.isNotBlank()) return saved

    val legacy = legacyCategory.orEmpty().trim()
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
    return "سایر"
}

/** Returns the actual category, not the free-form transaction description. */
internal fun TransactionEntity.categoryLabel(): String {
    val payload = runCatching { JSONObject(payloadJson) }.getOrNull()
    val saved = payload?.optString("category")?.takeUnless { it == JSONObject.NULL } 
    val legacy = payload?.optString("cat")?.takeUnless { it == JSONObject.NULL }
    return resolveCategoryLabel(saved, legacy)
}
