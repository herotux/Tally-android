package app.chobkhat.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.People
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
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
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

private data class RingSlot(val centerX: Float, val centerY: Float, val angle: Double)
private data class RingLayout(
    val width: Float,
    val height: Float,
    val tileSize: Float,
    val tileHeight: Float,
    val labelWidth: Float,
    val tileRadius: Float,
    val donutSize: Float,
    val centerX: Float,
    val centerY: Float,
    val slots: List<RingSlot>
)
private data class RingSlice(
    val categoryIndex: Int,
    val amount: Long,
    val sweepFraction: Double,
    val startFraction: Double,
    val tileAngle: Double
)
private data class RingLeader(val start: Offset, val end: Offset, val color: Color, val angularError: Double)

private const val TAU = 2.0 * PI
private const val DONUT_GAP = 0.64
private const val MAX_CUSTOM_RING_CATEGORIES = 5

/** Non-negative saturating addition keeps imported monetary totals from wrapping around. */
private fun safeAddAmount(first: Long, second: Long): Long =
    if (second > 0L && first > Long.MAX_VALUE - second) Long.MAX_VALUE else first + second

/** Mirrors Tally's responsive ringLayout: category tiles and donut share one measured circle. */
private fun ringLayout(count: Int, width: Float): RingLayout {
    val safeWidth = max(240f, width)
    var tile = 92f
    while (tile > 34f && (TAU * (safeWidth - tile) / 2.0 / max(1, count)) < tile * 0.96) {
        tile -= 1f
    }
    val radius = (safeWidth - tile) / 2f
    val center = safeWidth / 2f
    val donut = max(90f, 2f * (radius - DONUT_GAP.toFloat() * tile))
    val iconSize = min(tile * 0.56f, 50f).coerceAtLeast(tile * 0.42f)
    // A taller, narrower card lets Persian category names wrap to two lines.
    val tileHeight = tile + 24f
    val labelWidth = tile * 0.82f
    // Move icons slightly outward to give leader lines more breathing room.
    val desiredIconOrbitRadius = donut * 0.40f + iconSize / 2f + 30f
    val chartHeight = safeWidth + 64f
    val centerY = chartHeight / 2f
    val maximumIconOrbitRadius = max(
        0f,
        min((safeWidth - tile) / 2f, chartHeight / 2f - tileHeight + iconSize / 2f)
    )
    val iconOrbitRadius = min(desiredIconOrbitRadius, maximumIconOrbitRadius)
    val slots = List(count) { index ->
        val angle = -PI / 2.0 + (if (count == 1) 0.0 else (index - 0.5) / count * TAU)
        val iconCenterX = center + iconOrbitRadius * cos(angle).toFloat()
        val iconCenterY = centerY + iconOrbitRadius * sin(angle).toFloat()
        RingSlot(
            centerX = iconCenterX,
            centerY = iconCenterY + tileHeight / 2f - iconSize / 2f,
            angle = normalizeFraction(angle / TAU + 0.25)
        )
    }
    return RingLayout(safeWidth, chartHeight, tile, tileHeight, labelWidth, radius, donut, center, centerY, slots)
}

private fun normalizeFraction(value: Double): Double = ((value % 1.0) + 1.0) % 1.0

private fun circularDistance(first: Double, second: Double): Double {
    val difference = normalizeFraction(first - second)
    return min(difference, 1.0 - difference)
}

/** Nearest point in a slice, kept just inside its edges to avoid landing in a rounded segment gap. */
private fun nearestInSlice(angle: Double, start: Double, width: Double): Double {
    val edge = min(0.01, width / 2.0)
    val relative = normalizeFraction(angle - start)
    if (relative >= edge && relative <= width - edge) return angle
    val first = start + edge
    val last = start + width - edge
    return if (circularDistance(angle, first) < circularDistance(angle, last)) first else last
}

private fun segmentsCross(a: Offset, b: Offset, c: Offset, d: Offset): Boolean {
    fun cross(p: Offset, q: Offset, r: Offset): Float =
        (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
    val abC = cross(a, b, c)
    val abD = cross(a, b, d)
    val cdA = cross(c, d, a)
    val cdB = cross(c, d, b)
    return abC * abD < 0f && cdA * cdB < 0f
}

/**
 * Port of Tally's 360-step rotation search. Slices are assigned in tile order; the selected
 * rotation minimizes the distance between each slice and its tile while heavily penalizing crossings.
 */
private fun chooseRingRotation(slices: List<RingSlice>, layout: RingLayout, iconSize: Float): Double {
    if (slices.isEmpty()) return 0.0
    var bestRotation = 0.0
    var bestCost = Double.POSITIVE_INFINITY
    val startRadius = layout.donutSize * 0.40
    for (step in 0 until 360) {
        val rotation = step / 360.0
        val leaders = slices.mapNotNull { slice ->
            val angle = nearestInSlice(
                slice.tileAngle,
                slice.startFraction + rotation,
                max(0.001, slice.sweepFraction - 0.002)
            )
            val radians = angle * TAU - PI / 2.0
            val start = Offset(
                layout.centerX + startRadius.toFloat() * cos(radians).toFloat(),
                layout.centerY + startRadius.toFloat() * sin(radians).toFloat()
            )
            val slot = layout.slots.getOrNull(slice.categoryIndex) ?: return@mapNotNull null
            val iconCenter = Offset(
                slot.centerX,
                slot.centerY - layout.tileHeight / 2f + iconSize / 2f
            )
            val bottomY = slot.centerY + layout.tileHeight / 2f - 2f
            val denominator = iconCenter.y - start.y
            val fraction = if (kotlin.math.abs(denominator) > 0.001f) {
                (bottomY - start.y) / denominator
            } else -1f
            val bottomX = start.x + (iconCenter.x - start.x) * fraction
            val end = if (
                fraction > 0f && fraction < 1f &&
                start.y > bottomY + 2f &&
                kotlin.math.abs(bottomX - slot.centerX) < layout.tileSize / 2f - 6f
            ) {
                Offset(bottomX, bottomY)
            } else {
                val dx = iconCenter.x - start.x
                val dy = iconCenter.y - start.y
                val length = hypot(dx, dy).coerceAtLeast(1f)
                Offset(
                    iconCenter.x - dx / length * (iconSize / 2f + 5f),
                    iconCenter.y - dy / length * (iconSize / 2f + 5f)
                )
            }
            Triple(start, end, circularDistance(angle, slice.tileAngle))
        }
        // Score the same endpoints that are actually drawn, rather than idealized radial endpoints.
        var cost = leaders.sumOf { it.third * it.third }
        for (first in leaders.indices) {
            for (second in first + 1 until leaders.size) {
                if (segmentsCross(
                        leaders[first].first, leaders[first].second,
                        leaders[second].first, leaders[second].second
                    )
                ) cost += 10.0
            }
        }
        if (cost < bestCost - 1e-12) {
            bestCost = cost
            bestRotation = rotation
        }
    }
    return bestRotation
}

/** Calculates leader endpoints against the actual donut and tile geometry, not fixed radii. */
private fun buildRingLeaders(
    slices: List<RingSlice>,
    layout: RingLayout,
    rotation: Double,
    iconSize: Float,
    categories: List<RingCategory>
): List<RingLeader> {
    val outerDonutRadius = layout.donutSize / 2f * 0.80f
    return slices.mapNotNull { slice ->
        val angle = nearestInSlice(
            slice.tileAngle,
            slice.startFraction + rotation,
            max(0.001, slice.sweepFraction - 0.002)
        )
        val radians = angle * TAU - PI / 2.0
        val start = Offset(
            layout.centerX + outerDonutRadius * cos(radians).toFloat(),
            layout.centerY + outerDonutRadius * sin(radians).toFloat()
        )
        val slot = layout.slots.getOrNull(slice.categoryIndex) ?: return@mapNotNull null
        val categoryColor = categories.getOrNull(slice.categoryIndex)?.color ?: return@mapNotNull null
        val iconCenter = Offset(slot.centerX, slot.centerY - layout.tileHeight / 2f + iconSize / 2f)
        val bottomY = slot.centerY + layout.tileHeight / 2f - 2f
        val denominator = iconCenter.y - start.y
        val fraction = if (kotlin.math.abs(denominator) > 0.001f) (bottomY - start.y) / denominator else -1f
        val bottomX = start.x + (iconCenter.x - start.x) * fraction
        val end = if (
            fraction > 0f && fraction < 1f &&
            start.y > bottomY + 2f &&
            kotlin.math.abs(bottomX - slot.centerX) < layout.tileSize / 2f - 6f
        ) {
            Offset(bottomX, bottomY)
        } else {
            val dx = iconCenter.x - start.x
            val dy = iconCenter.y - start.y
            val length = hypot(dx, dy).coerceAtLeast(1f)
            val stopRadius = iconSize / 2f + 5f
            Offset(
                iconCenter.x - dx / length * stopRadius,
                iconCenter.y - dy / length * stopRadius
            )
        }
        if (hypot(end.x - start.x, end.y - start.y) < 4f) null
        else RingLeader(start, end, categoryColor, circularDistance(angle, slice.tileAngle))
    }
}

/** Category-first home visualization, with Tally's slice ordering and leader-line optimization. */
@Composable
fun CategoryRing(
    expenseAmounts: Map<String, Long>,
    incomeTotal: Long,
    expenseTotal: Long,
    currencyUnit: String,
    centerMode: String,
    onCenterModeChange: () -> Unit,
    onCategorySelected: (String) -> Unit,
    selectedCategory: String? = null,
    modifier: Modifier = Modifier
) {
    val normalizedAmounts = remember(expenseAmounts) {
        buildMap {
            expenseAmounts.forEach { (rawName, rawAmount) ->
                val name = rawName.trim()
                if (name.isNotEmpty()) {
                    val amount = rawAmount.coerceAtLeast(0L)
                    put(name, safeAddAmount(get(name) ?: 0L, amount))
                }
            }
        }
    }
    val categories = remember(normalizedAmounts) {
        val customPalette = listOf(
            Color(0xFF5C9E91), Color(0xFFB58BC8), Color(0xFFD18A58),
            Color(0xFF6D9CC8), Color(0xFFB97886), Color(0xFF8C9B65)
        )
        val knownNames = ringCategories.flatMap { listOf(it.title) + it.aliases }.toSet()
        val customEntries = normalizedAmounts.entries
            .filter { (name, amount) -> name !in knownNames && amount > 0L }
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
        // Always show every built-in category around the ring, even when its current
        // amount is zero. This keeps the category map stable and matches the reference UI.
        val known = ringCategories.dropLast(1)
        val custom = customEntries.take(MAX_CUSTOM_RING_CATEGORIES).mapIndexed { index, entry ->
            RingCategory(entry.key, Icons.Outlined.MoreHoriz, customPalette[index % customPalette.size])
        }
        // Keep the radial layout bounded. Less-used custom categories remain represented in "سایر".
        val overflowNames = customEntries.drop(MAX_CUSTOM_RING_CATEGORIES).map { it.key }
        val other = ringCategories.last().copy(aliases = overflowNames)
        // "سایر" is also a permanent built-in slot, not a conditional category.
        (known + custom + other)
    }
    val categoryAmounts = remember(normalizedAmounts, categories) {
        categories.associate { category ->
            val amount = (listOf(category.title) + category.aliases).distinct()
                .fold(0L) { total, name -> safeAddAmount(total, normalizedAmounts[name] ?: 0L) }
            category.title to amount
        }
    }
    // Double accumulation avoids Long overflow when several imported categories approach Long.MAX_VALUE.
    val visibleTotal = categoryAmounts.values.sumOf { it.toDouble() }
    val emptyRingColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.075f)

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth()
        ) {
            val width = maxWidth.value.coerceAtLeast(240f)
            // Category count can change after backup restore while the measured width stays the same.
            // Include it in the remember keys so slot count always matches the current categories.
            val layout = remember(width, categories.size) { ringLayout(categories.size, width) }
            val iconSize = min(layout.tileSize * 0.56f, 50f).coerceAtLeast(layout.tileSize * 0.42f)
            val labelSize = (layout.tileSize * 0.13f).coerceIn(9f, 12f)
            val slices = remember(categoryAmounts, layout) {
                val positioned = categories.indices.map { index ->
                    index to layout.slots[index].angle
                }.toMap()
                val positive = categories.indices.mapNotNull { index ->
                    val amount = categoryAmounts[categories[index].title] ?: 0L
                    if (amount > 0L && visibleTotal > 0L) {
                        Triple(index, amount, amount.toDouble() / visibleTotal.toDouble())
                    } else null
                }.sortedBy { positioned[it.first] ?: 1.0 }
                var start = 0.0
                positive.map { (index, amount, sweep) ->
                    RingSlice(index, amount, sweep, start, positioned[index] ?: 0.0).also {
                        start += sweep
                    }
                }
            }
            val rotation = remember(slices, layout, iconSize) { chooseRingRotation(slices, layout, iconSize) }
            val leaders = remember(slices, layout, rotation, iconSize, categories) {
                buildRingLeaders(slices, layout, rotation, iconSize, categories)
            }
            val shareByIndex = remember(categoryAmounts, visibleTotal, categories) {
                categories.map { category ->
                    val amount = categoryAmounts[category.title] ?: 0L
                    if (visibleTotal > 0L && amount > 0L) {
                        (amount.toDouble() * 100.0 / visibleTotal).toInt().coerceAtLeast(1)
                    } else 0
                }
            }
            Box(Modifier.fillMaxWidth().height(layout.height.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val densityScale = density
                    leaders.forEach { leader ->
                        drawLine(
                            color = leader.color.copy(alpha = 0.85f),
                            start = Offset(leader.start.x * densityScale, leader.start.y * densityScale),
                            end = Offset(leader.end.x * densityScale, leader.end.y * densityScale),
                            strokeWidth = 1.8.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawCircle(
                            color = leader.color,
                            radius = 2.2.dp.toPx(),
                            center = Offset(leader.start.x * densityScale, leader.start.y * densityScale)
                        )
                    }
                }

                Canvas(
                    modifier = Modifier
                        .size((layout.donutSize * 0.80f).dp)
                        .align(Alignment.Center)
                ) {
                    val radius = size.minDimension / 2f
                    val strokeWidth = radius * 0.15f
                    val arcRadius = radius - strokeWidth / 2f
                    val topLeft = Offset(
                        (size.width - arcRadius * 2f) / 2f,
                        (size.height - arcRadius * 2f) / 2f
                    )
                    val arcSize = androidx.compose.ui.geometry.Size(arcRadius * 2f, arcRadius * 2f)
                    if (slices.isEmpty()) {
                        drawArc(
                            color = emptyRingColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                    } else {
                        slices.forEach { slice ->
                            val category = categories.getOrNull(slice.categoryIndex) ?: return@forEach
                            drawArc(
                                color = category.color,
                                startAngle = ((slice.startFraction + rotation) * 360.0 - 90.0).toFloat(),
                                sweepAngle = (slice.sweepFraction * 360.0).toFloat(),
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                            )
                        }
                    }
                }

                categories.forEachIndexed { index, category ->
                    val slot = layout.slots[index]
                    val amount = categoryAmounts[category.title] ?: 0L
                    val share = shareByIndex[index]
                    val iconTint = if (category.color.luminance() < 0.48f) Color.White else Color(0xFF202124)
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .absoluteOffset(
                                x = (slot.centerX - layout.centerX).dp,
                                y = (slot.centerY - layout.centerY).dp
                            )
                            .width(layout.labelWidth.dp)
                            .height(layout.tileHeight.dp)
                            .clickable { onCategorySelected(category.title) }
                            .semantics {
                                contentDescription = "ثبت هزینه در دسته ${category.title}، سهم ${share} درصد"
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Top
                    ) {
                        Surface(
                            modifier = Modifier.size(iconSize.dp),
                            shape = CircleShape,
                            color = category.color,
                            contentColor = iconTint,
                            shadowElevation = if (category.title == selectedCategory) 14.dp else 1.dp
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    category.icon,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size((iconSize * 0.46f).dp)
                                )
                            }
                        }
                        Text(
                            category.title,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = labelSize.sp,
                            lineHeight = (labelSize * 1.08f).sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (share > 0) "$share٪" else "—",
                            color = category.color,
                            fontSize = labelSize.sp,
                            lineHeight = (labelSize * 1.1f).sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }

                Surface(
                    onClick = onCenterModeChange,
                    modifier = Modifier
                        .size((layout.donutSize - layout.donutSize * 0.32f).dp)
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
        }
        Text(
            "برای ثبت سریع، دسته را لمس کن؛ برای دیدن گزارش بازه‌های زمانی، مرکز نمودار را لمس کن",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CenterAmount(title: String, amount: Long, unit: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Text(formatAmount(amount), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
        Text(unit, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
