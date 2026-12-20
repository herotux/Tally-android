package app.chobkhat.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingBasket
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chobkhat.core.format.formatAmount
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class RingCategory(
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val color: Color,
    val aliases: List<String> = emptyList()
)

private val ringCategories = listOf(
    RingCategory("مواد غذایی", Icons.Outlined.ShoppingBasket, Color(0xFFE6A23C)),
    RingCategory("غذا و رستوران", Icons.Outlined.Restaurant, Color(0xFFE87955), listOf("خوراک")),
    RingCategory("حمل‌ونقل", Icons.Outlined.DirectionsBus, Color(0xFF5799D5), listOf("رفت‌وآمد")),
    RingCategory("اجاره و خانه", Icons.Outlined.Home, Color(0xFF8A83CE), listOf("خانه")),
    RingCategory("قبوض", Icons.AutoMirrored.Outlined.ReceiptLong, Color(0xFF43A99B)),
    RingCategory("خرید", Icons.Outlined.ShoppingBag, Color(0xFFCF78A5)),
    RingCategory("آموزش", Icons.Outlined.School, Color(0xFF7197C9)),
    RingCategory("سلامت", Icons.Outlined.LocalHospital, Color(0xFFD66C72)),
    RingCategory("تفریح", Icons.Outlined.Movie, Color(0xFFB18ACD)),
    RingCategory("خانواده", Icons.Outlined.People, Color(0xFF78A77B)),
    RingCategory("سایر", Icons.Outlined.MoreHoriz, Color(0xFF89939C))
)

/** Category-first home visualization. The ring always represents expenses. */
@Composable
fun CategoryRing(
    expenseAmounts: Map<String, Long>,
    incomeTotal: Long,
    expenseTotal: Long,
    currencyUnit: String,
    centerMode: String,
    onCenterModeChange: () -> Unit,
    onCategorySelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val knownTitles = remember { ringCategories.flatMap { listOf(it.title) + it.aliases }.toSet() }
    val categoryAmounts = remember(expenseAmounts) {
        ringCategories.associate { category ->
            val matchedAmount = (listOf(category.title) + category.aliases)
                .sumOf { expenseAmounts[it] ?: 0L }
            val amount = if (category.title == "سایر") {
                matchedAmount + expenseAmounts.filterKeys { it !in knownTitles }.values.sum()
            } else {
                matchedAmount
            }
            category.title to amount
        }
    }
    val visibleTotal = categoryAmounts.values.sum()
    val ringLinks = remember(categoryAmounts, visibleTotal) {
        buildList {
            var startAngle = -90f
            ringCategories.forEachIndexed { index, category ->
                val amount = categoryAmounts[category.title] ?: 0L
                val sweep = if (visibleTotal > 0L) {
                    amount.toDouble() / visibleTotal.toDouble() * 360.0
                } else 0.0
                if (amount > 0L && sweep > 0.0) add(index to (startAngle + sweep.toFloat() / 2f))
                startAngle += sweep.toFloat()
            }
        }
    }
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.075f)

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(306.dp)
        ) {
            val centerX = maxWidth.value / 2f
            val centerY = maxHeight.value / 2f
            val radius = (minOf(centerX - 38f, centerY - 38f)).coerceAtLeast(82f)
            val tileWidth = 72f
            val tileHeight = 72f
            val chartSize = 146.dp
            val ringRotation = remember(ringLinks, radius) {
                selectRingRotation(ringLinks, ringCategories.size, radius)
            }

            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                // Connect the visible donut edge to the outer edge of each category icon.
                val innerRadius = 64.5.dp.toPx()
                val outerRadius = (radius - 25f).dp.toPx()
                ringLinks.forEach { (index, segmentAngle) ->
                    val tileAngle = -90f + index * 360f / ringCategories.size + ringRotation
                    val segmentRadians = segmentAngle * PI / 180.0
                    val tileRadians = tileAngle * PI / 180.0
                    val start = Offset(
                        center.x + cos(segmentRadians).toFloat() * innerRadius,
                        center.y + sin(segmentRadians).toFloat() * innerRadius
                    )
                    val end = Offset(
                        center.x + cos(tileRadians).toFloat() * outerRadius,
                        center.y + sin(tileRadians).toFloat() * outerRadius
                    )
                    drawLine(
                        color = ringCategories[index].color.copy(alpha = 0.58f),
                        start = start,
                        end = end,
                        strokeWidth = 1.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .size(chartSize)
                    .align(Alignment.Center)
            ) {
                val stroke = 17.dp.toPx()
                val inset = stroke / 2f
                val arcSize = androidx.compose.ui.geometry.Size(
                    size.width - stroke,
                    size.height - stroke
                )
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                if (visibleTotal > 0L) {
                    var startAngle = -90f
                    ringCategories.forEach { category ->
                        val amount = categoryAmounts[category.title] ?: 0L
                        if (amount > 0L) {
                            val sweep = (amount.toDouble() / visibleTotal.toDouble() * 360.0).toFloat()
                            drawArc(
                                color = category.color,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                            startAngle += sweep
                        }
                    }
                }
            }

            ringCategories.forEachIndexed { index, category ->
                val angle = (-90.0 + index * 360.0 / ringCategories.size + ringRotation) * PI / 180.0
                val x = centerX + radius * cos(angle).toFloat() - tileWidth / 2f
                val y = centerY + radius * sin(angle).toFloat() - tileHeight / 2f
                val amount = categoryAmounts[category.title] ?: 0L
                val share = if (visibleTotal > 0L && amount > 0L) {
                    (amount.toDouble() * 100.0 / visibleTotal).toInt().coerceAtLeast(1)
                } else 0
                val iconTint = if (category.color.luminance() < 0.48f) Color.White else Color(0xFF202124)

                Surface(
                    onClick = { onCategorySelected(category.title) },
                    modifier = Modifier
                        .offset(x = x.dp, y = y.dp)
                        .size(width = tileWidth.dp, height = tileHeight.dp)
                        .semantics {
                            contentDescription = "ثبت هزینه در دسته ${category.title}، سهم ${share} درصد"
                        },
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Top
                    ) {
                        Surface(
                            modifier = Modifier.size(50.dp),
                            shape = CircleShape,
                            color = category.color,
                            contentColor = iconTint,
                            shadowElevation = 1.dp,
                            tonalElevation = 0.dp
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    category.icon,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                        }
                        Text(
                            category.title,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Clip
                        )
                        Text(
                            if (share > 0) "$share٪" else "—",
                            color = category.color,
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }

            Surface(
                onClick = onCenterModeChange,
                modifier = Modifier
                    .size(chartSize - 32.dp)
                    .align(Alignment.Center)
                    .semantics { contentDescription = "بازکردن خلاصه مالی نمودار" },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when (centerMode) {
                        "in" -> CenterAmount("درآمد این ماه", incomeTotal, currencyUnit)
                        "both" -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("درآمد", fontSize = 9.sp, color = MaterialTheme.colorScheme.primary)
                            Text(formatAmount(incomeTotal), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text("هزینه", fontSize = 9.sp, color = MaterialTheme.colorScheme.error)
                            Text(formatAmount(expenseTotal), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        "none" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("دسته‌بندی‌ها", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text("نمایش مبلغ خاموش", fontSize = 8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        else -> CenterAmount("هزینه‌های این ماه", expenseTotal, currencyUnit)
                    }
                }
            }
        }
        Text(
            "برای ثبت سریع، دسته را لمس کن؛ برای دیدن گزارش بازه‌های زمانی، مرکز نمودار را لمس کن",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun selectRingRotation(
    links: List<Pair<Int, Float>>,
    itemCount: Int,
    radius: Float
): Float {
    if (links.isEmpty()) return 0f
    if (links.size == 1) {
        val (index, segmentAngle) = links.first()
        val categoryAngle = -90f + index * 360f / itemCount
        return ((segmentAngle - categoryAngle + 360f) % 360f)
    }
    val innerRadius = 68.0
    val outerRadius = (radius - 36f).toDouble()

    fun point(angle: Float, distance: Double): Pair<Double, Double> {
        val radians = angle * PI / 180.0
        return cos(radians) * distance to sin(radians) * distance
    }
    fun intersects(
        a: Pair<Double, Double>,
        b: Pair<Double, Double>,
        c: Pair<Double, Double>,
        d: Pair<Double, Double>
    ): Boolean {
        fun cross(p: Pair<Double, Double>, q: Pair<Double, Double>, r: Pair<Double, Double>) =
            (q.first - p.first) * (r.second - p.second) -
                (q.second - p.second) * (r.first - p.first)
        val abC = cross(a, b, c)
        val abD = cross(a, b, d)
        val cdA = cross(c, d, a)
        val cdB = cross(c, d, b)
        return abC * abD < 0.0 && cdA * cdB < 0.0
    }
    fun angleDistance(first: Float, second: Float): Float {
        val difference = ((first - second + 540f) % 360f) - 180f
        return kotlin.math.abs(difference)
    }

    var bestRotation = 0f
    var bestCost = Double.POSITIVE_INFINITY
    for (rotation in 0 until 360) {
        val segments = links.map { (index, segmentAngle) ->
            val tileAngle = -90f + index * 360f / itemCount + rotation
            Triple(
                point(segmentAngle, innerRadius),
                point(tileAngle, outerRadius),
                angleDistance(segmentAngle, tileAngle)
            )
        }
        var cost = segments.sumOf { it.third.toDouble() * it.third.toDouble() }
        for (first in segments.indices) {
            for (second in first + 1 until segments.size) {
                if (intersects(
                        segments[first].first,
                        segments[first].second,
                        segments[second].first,
                        segments[second].second
                    )
                ) cost += 10000.0
            }
        }
        if (cost < bestCost) {
            bestCost = cost
            bestRotation = rotation.toFloat()
        }
    }
    return bestRotation
}

@Composable
private fun CenterAmount(title: String, amount: Long, unit: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Text(formatAmount(amount), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
        Text(unit, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
