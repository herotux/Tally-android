package app.chobkhat.core.format

/**
 * Formats an integer amount for the Persian UI without converting it to floating point.
 * The caller is responsible for choosing the currency unit (rial, toman, etc.).
 */
fun formatAmount(amount: Long): String {
    val digits = amount.toString()
    val negative = digits.startsWith("-")
    val unsigned = if (negative) digits.substring(1) else digits
    val grouped = unsigned.reversed()
        .chunked(3)
        .joinToString("٬")
        .reversed()
    val persian = grouped.map { char ->
        if (char in '0'..'9') ('۰'.code + (char - '0')).toChar() else char
    }.joinToString("")
    return (if (negative) "−" else "") + persian
}
