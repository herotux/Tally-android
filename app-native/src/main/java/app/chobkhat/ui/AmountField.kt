package app.chobkhat.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.math.RoundingMode

private fun amountLatinDigits(value: String): String = value.map { c ->
    when (c) {
        in '۰'..'۹' -> ('0'.code + c.code - '۰'.code).toChar()
        in '٠'..'٩' -> ('0'.code + c.code - '٠'.code).toChar()
        else -> c
    }
}.joinToString("")

private fun amountPersianDigits(value: String): String = value.map { c ->
    if (c in '0'..'9') ('۰'.code + c.code - '0'.code).toChar() else c
}.joinToString("")

internal fun amountCurrencyLabel(code: String?): String = when (code?.uppercase()) {
    "IRR" -> "ریال"
    "IRT" -> "تومان"
    null, "" -> ""
    else -> code
}

private class GroupedAmountTransformation : VisualTransformation {
    override fun filter(text: androidx.compose.ui.text.AnnotatedString): TransformedText {
        val raw = text.text
        val grouped = amountPersianDigits(raw.reversed().chunked(3).joinToString(",").reversed())
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val safe = offset.coerceIn(0, raw.length)
                if (safe == 0) return 0
                val separatorsBefore = ((safe - 1) / 3).coerceAtLeast(0)
                return (safe + separatorsBefore).coerceAtMost(grouped.length)
            }
            override fun transformedToOriginal(offset: Int): Int =
                grouped.take(offset.coerceIn(0, grouped.length)).count { it.isDigit() }.coerceIn(0, raw.length)
        }
        return TransformedText(androidx.compose.ui.text.AnnotatedString(grouped), mapping)
    }
}

private fun evaluateAmountExpression(raw: String): String? {
    val source = amountLatinDigits(raw).replace(",", "").replace("×", "*").replace("÷", "/").replace("−", "-").trim()
    if (source.isBlank()) return null
    return runCatching {
        var index = 0
        fun spaces() { while (index < source.length && source[index].isWhitespace()) index++ }
        fun factor(): BigDecimal {
            spaces()
            var sign = BigDecimal.ONE
            if (index < source.length && (source[index] == '+' || source[index] == '-')) {
                if (source[index] == '-') sign = BigDecimal.ONE.negate()
                index++
            }
            spaces()
            val start = index
            var dots = 0
            while (index < source.length && (source[index].isDigit() || source[index] == '.')) {
                if (source[index] == '.') dots++
                index++
            }
            require(index > start && dots <= 1)
            return BigDecimal(source.substring(start, index)).multiply(sign)
        }
        fun term(): BigDecimal {
            var value = factor()
            while (true) {
                spaces()
                if (index >= source.length || (source[index] != '*' && source[index] != '/')) return value
                val op = source[index++]
                val next = factor()
                value = if (op == '*') value.multiply(next) else value.divide(next, 0, RoundingMode.HALF_UP)
            }
        }
        var result = term()
        while (true) {
            spaces()
            if (index >= source.length) break
            val op = source[index++]
            require(op == '+' || op == '-')
            val next = term()
            result = if (op == '+') result.add(next) else result.subtract(next)
        }
        require(result.signum() >= 0)
        result.setScale(0, RoundingMode.HALF_UP).toPlainString()
    }.getOrNull()
}

/** A shared amount field with grouped digits, stronger amount typography and an optional docked calculator. */
@Composable
fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    currency: String? = null,
    enabled: Boolean = true
) {
    var calculatorOpen by rememberSaveable { mutableStateOf(false) }
    var expression by remember(value, calculatorOpen) { mutableStateOf(value) }
    val result = remember(expression) { evaluateAmountExpression(expression) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = if (calculatorOpen) expression else value,
            onValueChange = { incoming ->
                if (calculatorOpen) expression = incoming
                else onValueChange(amountLatinDigits(incoming).filter(Char::isDigit))
            },
            readOnly = calculatorOpen,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            label = { Text(label) },
            placeholder = { Text("۰") },
            suffix = { if (!currency.isNullOrBlank()) Text(amountCurrencyLabel(currency)) },
            trailingIcon = {
                IconButton(enabled = enabled, onClick = {
                    expression = value
                    calculatorOpen = !calculatorOpen
                }) { Icon(Icons.Outlined.Calculate, contentDescription = "ماشین‌حساب مبلغ") }
            },
            textStyle = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
            visualTransformation = if (calculatorOpen) VisualTransformation.None else GroupedAmountTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        if (calculatorOpen) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        result?.let { "نتیجه: " + amountPersianDigits(it.reversed().chunked(3).joinToString(",").reversed()) } ?: expression,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    listOf(listOf("۷", "۸", "۹", "÷"), listOf("۴", "۵", "۶", "×"),
                        listOf("۱", "۲", "۳", "−"), listOf("پاک", "۰", "⌫", "+")).forEach { line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            line.forEach { key ->
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(11.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    onClick = {
                                        expression = when (key) {
                                            "پاک" -> ""
                                            "⌫" -> expression.dropLast(1)
                                            else -> expression + key
                                        }
                                    }
                                ) {
                                    Text(key, Modifier.padding(vertical = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { calculatorOpen = false }, modifier = Modifier.weight(1f)) { Text("بستن") }
                        androidx.compose.material3.Button(
                            onClick = {
                                result?.let(onValueChange)
                                calculatorOpen = false
                            },
                            enabled = result != null,
                            modifier = Modifier.weight(1f)
                        ) { Text("ثبت نتیجه") }
                    }
                }
            }
        }
    }
}
