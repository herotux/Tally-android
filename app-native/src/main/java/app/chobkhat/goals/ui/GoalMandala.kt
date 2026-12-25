package app.chobkhat.goals.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.chobkhat.goals.domain.GoalSnapshot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun GoalMandala(
    root: GoalSnapshot,
    children: List<GoalSnapshot>,
    selectedChildId: String?,
    onChildSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant
    BoxWithConstraints(modifier.fillMaxWidth().height(340.dp)) {
        val centerX = maxWidth / 2
        val centerY = 166.dp
        val radius = (maxWidth.value / 2f - 54f).coerceIn(72f, 128f)
        Canvas(Modifier.matchParentSize()) {
            drawCircle(outline.copy(alpha = 0.55f), radius = radius.dp.toPx(), center = Offset(size.width / 2f, centerY.toPx()), style = Stroke(width = 1.dp.toPx()))
            drawCircle(outline.copy(alpha = 0.35f), radius = (radius * 0.58f).dp.toPx(), center = Offset(size.width / 2f, centerY.toPx()), style = Stroke(width = 1.dp.toPx()))
            children.forEachIndexed { index, _ ->
                val angle = -PI / 2.0 + (2.0 * PI * index / children.size.coerceAtLeast(1))
                val x = centerX.toPx() + cos(angle).toFloat() * radius.dp.toPx()
                val y = centerY.toPx() + sin(angle).toFloat() * radius.dp.toPx()
                drawLine(outline.copy(alpha = 0.65f), Offset(size.width / 2f, centerY.toPx()), Offset(x, y), strokeWidth = 1.dp.toPx())
                drawCircle(primary.copy(alpha = 0.10f), 38.dp.toPx(), Offset(x, y))
            }
        }
        Surface(
            modifier = Modifier.offset(x = centerX - 56.dp, y = centerY - 56.dp).size(112.dp),
            shape = CircleShape,
            color = primary,
            shadowElevation = 2.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(root.title, color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        children.forEachIndexed { index, child ->
            val angle = -PI / 2.0 + (2.0 * PI * index / children.size.coerceAtLeast(1))
            val dx = cos(angle).toFloat() * radius
            val dy = sin(angle).toFloat() * radius
            Surface(
                onClick = { onChildSelected(child.id) },
                modifier = Modifier.offset(x = centerX - 42.dp + dx.dp, y = centerY - 42.dp + dy.dp).size(84.dp),
                shape = CircleShape,
                color = if (child.id == selectedChildId) primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (child.id == selectedChildId) Color.White else MaterialTheme.colorScheme.onSurface,
                shadowElevation = if (child.id == selectedChildId) 3.dp else 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(child.title, modifier = Modifier.size(72.dp), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (children.isEmpty()) {
            Text("برای دیدن شاخه‌ها، زیرهدف اضافه کن", modifier = Modifier.align(Alignment.BottomCenter), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
