package app.chobkhat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class QuickCategory(
    val title: String,
    val icon: ImageVector,
    val tint: Color
)

private data class QuickAction(
    val title: String,
    val key: String,
    val icon: ImageVector,
    val tint: Color
)

private val quickExpenseCategories = listOf(
    QuickCategory("خوراک", Icons.Outlined.Restaurant, Color(0xFFFFA33D)),
    QuickCategory("خانه", Icons.Outlined.Home, Color(0xFF72A7FF)),
    QuickCategory("حمل‌ونقل", Icons.Outlined.DirectionsBus, Color(0xFFB58BFF)),
    QuickCategory("سلامت", Icons.Outlined.LocalHospital, Color(0xFFFF7185)),
    QuickCategory("تفریح", Icons.Outlined.Movie, Color(0xFFFFC857)),
    QuickCategory("قبوض", Icons.AutoMirrored.Outlined.ReceiptLong, Color(0xFF45B8AC)),
    QuickCategory("خرید", Icons.Outlined.ShoppingBag, Color(0xFF70B7F5)),
    QuickCategory("سایر", Icons.Outlined.MoreHoriz, Color(0xFFB0B7C3))
)

private val quickActions = listOf(
    QuickAction("هزینه", "expense", Icons.Outlined.AttachMoney, Color(0xFFFFA33D)),
    QuickAction("درآمد", "income", Icons.AutoMirrored.Outlined.TrendingUp, Color(0xFF45B8AC)),
    QuickAction("یادآور", "reminder", Icons.Outlined.Notifications, Color(0xFFB58BFF)),
    QuickAction("کار", "task", Icons.Outlined.WorkOutline, Color(0xFF65B6E8)),
    QuickAction("انتقال", "transfer", Icons.Outlined.SwapHoriz, Color(0xFF72A7FF))
)

private fun wrapDegrees(value: Float): Float = ((value % 360f) + 360f) % 360f

@Composable
fun QuickActionsOverlay(
    onExpenseCategorySelected: (String) -> Unit,
    onOtherAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var categoriesExpanded by remember { mutableStateOf(false) }
    val categoryRotation = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val width = maxWidth
        val height = maxHeight

        // Fixed bottom-left anchor. Both menu states reuse this same center.
        val fabSize = 56.dp
        val actionSize = 48.dp
        val centerX = 34.dp + fabSize / 2
        val centerY = height - 120.dp
        val actionRadius = 72.dp
        val innerCategoryRadius = 52.dp
        val outerCategoryRadius = 92.dp

        if (menuExpanded || categoriesExpanded) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.08f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        menuExpanded = false
                        categoriesExpanded = false
                    }
            )
        }

        if (menuExpanded && !categoriesExpanded) {
            quickActions.forEachIndexed { index, action ->
                // Five evenly spaced points on the right-facing semicircle.
                val angle = (-90f + index * 45f) * PI.toFloat() / 180f
                val x = centerX + actionRadius * cos(angle) - actionSize / 2
                val y = centerY + actionRadius * sin(angle) - actionSize / 2
                AnimatedVisibility(
                    visible = true,
                    modifier = Modifier.offset(x = x, y = y),
                    enter = scaleIn(spring(dampingRatio = 0.62f, stiffness = 420f)) + fadeIn(),
                    exit = scaleOut(spring()) + fadeOut()
                ) {
                    QuickActionIcon(action) {
                        menuExpanded = false
                        if (action.key == "expense") {
                            categoriesExpanded = true
                        } else {
                            onOtherAction(action.key)
                        }
                    }
                }
            }
        }

        if (categoriesExpanded) {
            // The main actions disappear. Categories occupy two concentric
            // semicircular tracks around the exact same FAB anchor.
            val ringAngles = listOf(-78f, -26f, 26f, 78f)
            val itemSize = 54.dp
            val radiusPx = with(density) { outerCategoryRadius.toPx() }
            Box(
                Modifier.fillMaxSize().pointerInput(radiusPx) {
                    detectDragGestures(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val deltaDegrees = (dragAmount.y / radiusPx) * 70f
                            scope.launch {
                                categoryRotation.snapTo(categoryRotation.value + deltaDegrees)
                            }
                        },
                        onDragEnd = {
                            scope.launch {
                                val step = 52f
                                val target = (categoryRotation.value / step).roundToInt() * step
                                categoryRotation.animateTo(
                                    target,
                                    spring(dampingRatio = 0.72f, stiffness = 260f)
                                )
                            }
                        }
                    )
                }
            ) {
                quickExpenseCategories.forEachIndexed { index, category ->
                    val ring = index / 4
                    val slot = index % 4
                    val radius = if (ring == 0) innerCategoryRadius else outerCategoryRadius
                    val angleDegrees = wrapDegrees(ringAngles[slot] + categoryRotation.value + 180f) - 180f
                    val angle = angleDegrees * PI.toFloat() / 180f
                    val rawX = centerX + radius * cos(angle) - itemSize / 2
                    val rawY = centerY + radius * sin(angle) - itemSize / 2
                    val x = rawX.coerceIn(4.dp, (width - itemSize - 4.dp).coerceAtLeast(4.dp))
                    val y = rawY.coerceIn(4.dp, (height - itemSize - 4.dp).coerceAtLeast(4.dp))

                    AnimatedVisibility(
                        visible = abs(angleDegrees) <= 90f,
                        modifier = Modifier.offset(x = x, y = y),
                        enter = scaleIn(spring(dampingRatio = 0.68f, stiffness = 360f)) + fadeIn(),
                        exit = scaleOut(spring()) + fadeOut()
                    ) {
                        CategoryWheelItem(category) {
                            categoriesExpanded = false
                            menuExpanded = false
                            scope.launch { categoryRotation.snapTo(0f) }
                            onExpenseCategorySelected(category.title)
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                when {
                    categoriesExpanded -> {
                        categoriesExpanded = false
                        menuExpanded = true
                    }
                    else -> menuExpanded = !menuExpanded
                }
            },
            modifier = Modifier.offset(
                x = centerX - fabSize / 2,
                y = centerY - fabSize / 2
            ).size(fabSize),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 5.dp)
        ) {
            Icon(
                if (menuExpanded || categoriesExpanded) Icons.Outlined.Close else Icons.Outlined.Add,
                contentDescription = if (menuExpanded || categoriesExpanded) "بستن افزودنی‌ها" else "افزودن"
            )
        }
    }
}

@Composable
private fun QuickActionIcon(action: QuickAction, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { contentDescription = action.title },
        shape = CircleShape,
        color = action.tint.copy(alpha = 0.19f),
        contentColor = action.tint,
        shadowElevation = 5.dp,
        tonalElevation = 2.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(action.icon, contentDescription = action.title, tint = action.tint, modifier = Modifier.size(25.dp))
        }
    }
}

@Composable
private fun CategoryWheelItem(category: QuickCategory, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(54.dp).semantics { contentDescription = category.title },
        shape = CircleShape,
        color = category.tint.copy(alpha = 0.19f),
        contentColor = category.tint,
        shadowElevation = 5.dp,
        tonalElevation = 2.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(category.icon, contentDescription = category.title, tint = category.tint, modifier = Modifier.size(25.dp))
        }
    }
}
