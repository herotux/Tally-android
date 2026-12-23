package app.chobkhat.core.date

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.ULocale
import java.util.Date
import java.util.Locale

private val persianIsoLocale = ULocale("fa_IR@calendar=persian;numbers=latn")
private val persianDisplayLocale = ULocale("fa_IR@calendar=persian")
private val gregorianLocale = ULocale("en_US@calendar=gregorian")

fun String.financeLatinDigits(): String = map { ch ->
    when (ch) {
        in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
        in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
        else -> ch
    }
}.joinToString("")

/**
 * Tally backups historically store ISO dates using the Gregorian calendar, while native forms
 * store the same shape using the Persian calendar. Convert both to one Persian ISO representation
 * before comparing or displaying them. Years >= 1600 are treated as Gregorian; smaller years as
 * Persian. This prevents mixed-calendar string comparisons from marking every record overdue.
 */
fun normalizeFinanceDate(raw: String?): String {
    val value = raw.orEmpty().trim().financeLatinDigits()
    val match = Regex("^(\\d{4,})-(\\d{1,2})-(\\d{1,2})$").matchEntire(value) ?: return ""
    val year = match.groupValues[1].toIntOrNull() ?: return ""
    val month = match.groupValues[2].toIntOrNull() ?: return ""
    val day = match.groupValues[3].toIntOrNull() ?: return ""
    return runCatching {
        val calendar = if (year >= 1600) {
            Calendar.getInstance(gregorianLocale)
        } else {
            Calendar.getInstance(persianIsoLocale)
        }
        calendar.isLenient = false
        calendar.clear()
        calendar.set(year, month - 1, day, 12, 0, 0)
        val millis = calendar.timeInMillis
        SimpleDateFormat("yyyy-MM-dd", persianIsoLocale).format(Date(millis))
    }.getOrDefault("")
}

fun financeTodayDate(): String =
    SimpleDateFormat("yyyy-MM-dd", persianIsoLocale).format(Date())

fun financeDateMillis(raw: String): Long? {
    val normalized = normalizeFinanceDate(raw)
    if (normalized.isBlank()) return null
    val parts = normalized.split("-").mapNotNull { it.toIntOrNull() }
    if (parts.size != 3) return null
    return runCatching {
        Calendar.getInstance(persianIsoLocale).apply {
            isLenient = false
            clear()
            set(parts[0], parts[1] - 1, parts[2], 12, 0, 0)
        }.timeInMillis
    }.getOrNull()
}

fun financeDateLabel(raw: String): String {
    val millis = financeDateMillis(raw) ?: return raw
    return SimpleDateFormat("d MMMM yyyy", persianDisplayLocale).format(Date(millis))
}

fun financeNextMonth(raw: String, offset: Int): String {
    val normalized = normalizeFinanceDate(raw)
    val millis = financeDateMillis(normalized) ?: return ""
    val calendar = Calendar.getInstance(persianIsoLocale).apply {
        timeInMillis = millis
        add(Calendar.MONTH, offset)
    }
    return SimpleDateFormat("yyyy-MM-dd", persianIsoLocale).format(calendar.time)
}

fun financeDaysBetween(startDate: String, endDate: String): Int? {
    val startMillis = financeDateMillis(startDate) ?: return null
    val endMillis = financeDateMillis(endDate) ?: return null
    val startDay = Calendar.getInstance(persianIsoLocale).apply { timeInMillis = startMillis }
        .get(Calendar.JULIAN_DAY)
    val endDay = Calendar.getInstance(persianIsoLocale).apply { timeInMillis = endMillis }
        .get(Calendar.JULIAN_DAY)
    return endDay - startDay
}

fun financeAdjustInstallmentDueDate(
    rawDate: String,
    skipFridays: Boolean,
    holidayDates: Set<String>
): String {
    if (!skipFridays && holidayDates.isEmpty()) return rawDate.financeLatinDigits()
    var current = normalizeFinanceDate(rawDate)
    if (current.isBlank()) return ""
    val normalizedHolidays = holidayDates.mapNotNull { normalizeFinanceDate(it).takeIf(String::isNotBlank) }.toSet()
    repeat(366) {
        val millis = financeDateMillis(current) ?: return current
        val dayOfWeek = Calendar.getInstance(persianIsoLocale).apply { timeInMillis = millis }
            .get(Calendar.DAY_OF_WEEK)
        val isFriday = dayOfWeek == Calendar.FRIDAY
        if (!(skipFridays && isFriday) && current !in normalizedHolidays) return current
        val calendar = Calendar.getInstance(persianIsoLocale).apply {
            timeInMillis = millis
            add(Calendar.DAY_OF_MONTH, 1)
        }
        current = SimpleDateFormat("yyyy-MM-dd", persianIsoLocale).format(calendar.time)
    }
    error("برای این تاریخ، روز کاری در محدوده یک سال آینده پیدا نشد.")
}

fun financeIsOverdue(rawDueDate: String, rawToday: String = financeTodayDate()): Boolean {
    val due = normalizeFinanceDate(rawDueDate)
    val today = normalizeFinanceDate(rawToday)
    return due.isNotBlank() && today.isNotBlank() && due < today
}
