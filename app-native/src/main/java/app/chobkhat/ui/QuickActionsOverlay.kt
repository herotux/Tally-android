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
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TrendingUp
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
    QuickCategory("قبوض", Icons.Outlined.ReceiptLong, Color(0xFF45B8AC)),
    QuickCategory("خرید", Icons.Outlined.ShoppingBag, Color(0xFF70B7F5)),
    QuickCategory("سایر", Icons.Outlined.MoreHoriz, Color(0xFFB0B7C3))
)

private val quickActions = listOf(
    QuickAction("هزینه", "expense", Icons.Outlined.AttachMoney, Color(0xFFFFA33D)),
    QuickAction("درآمد", "income", Icons.Outlined.TrendingUp, Color(0xFF45B8AC)),
    QuickAction("انتقال", "transfer", Icons.Outlined.SwapHoriz, Color(0xFF72A7FF)),
    QuickAction("یادآور", "reminder", Icons.Outlined.Notifications, Color(0xFFB58BFF)),
    QuickAction("هدف", "goal", Icons.Outlined.Flag, Color(0xFFFFC857)),
    QuickAction("کار", "task", Icons.Outlined.CheckCircle, Color(0xFF65B6E8)),
    QuickAction("خلاصه", "summary", Icons.Outlined.Assessment, Color(0xFF72C99B)),
    QuickAction("سایر", "more", Icons.Outlined.MoreHoriz, Color(0xFFB0B7C3))
)

private fun normalizeDegrees(value: Float): Float {
    return ((value + 540f) % 360f) - 180f
}

@Composable
fun QuickActionsOverlay(
    onExpenseCategorySelected: (String) -> Unit,
    onOtherAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var categoriesExpanded by remember { mutableStateOf(false) }
    val wheelRotation = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    CompositionLocalProvider {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val width = maxWidth
            val height = maxHeight

            // The FAB and its orbit share one exact center. The 90dp inset keeps
            // every 48dp action fully inside the available area on compact phones.
            val fabCenterX = (width - 90.dp).coerceAtLeast(90.dp)
            val fabCenterY = (height - 90.dp).coerceAtLeast(90.dp)
            val fabSize = 56.dp
            val actionSize = 48.dp
            val orbitRadius = 64.dp

            if (menuExpanded || categoriesExpanded) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.10f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            menuExpanded = false
                            categoriesExpanded = false
                        }
                )
            }

            // Eight actions are distributed at equal 45-degree intervals around
            // the unchanged FAB center, rather than positioned from a second anchor.
            quickActions.forEachIndexed { index, action ->
                val angle = (-90f + index * 45f) * PI.toFloat() / 180f
                val left = fabCenterX + orbitRadius * cos(angle) - actionSize / 2
                val top = fabCenterY + orbitRadius * sin(angle) - actionSize / 2
                AnimatedVisibility(
                    visible = menuExpanded && !categoriesExpanded,
                    modifier = Modifier.offset(x = left, y = top),
                    enter = scaleIn(spring(dampingRatio = 0.62f, stiffness = 420f)) + fadeIn(),
                    exit = scaleOut(spring()) + fadeOut()
                ) {
                    QuickActionIcon(action) {
                        if (action.key == "expense") {
                            menuExpanded = false
                            categoriesExpanded = true
                        } else {
                            menuExpanded = false
                            onOtherAction(action.key)
                        }
                    }
                }
            }

            if (categoriesExpanded) {
                // A wheel with eight equally spaced items on a full circular track.
                // Only the left-facing arc is rendered; dragging rotates the track,
                // bringing the next categories into view without clipping the screen.
                val wheelRadiusY = (height * 0.39f).coerceIn(150.dp, 250.dp)
                val wheelRadiusPx = with(density) { wheelRadiusY.toPx() }
                val centerY = height / 2
                val itemStep = 45f
                val visibleArc = 76f
                val pillWidth = 144.dp
                val pillHeight = 54.dp

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(230.dp)
                        .fillMaxHeight()
                        .pointerInput(wheelRadiusPx) {
                            detectDragGestures(
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val degrees = (dragAmount.y / wheelRadiusPx) * 90f
                                    scope.launch {
                                        wheelRotation.snapTo(wheelRotation.value + degrees)
                                    }
                                },
                                onDragEnd = {
                                    scope.launch {
                                        val target = (wheelRotation.value / itemStep).roundToInt() * itemStep
                                        wheelRotation.animateTo(
                                            target,
                                            spring(dampingRatio = 0.72f, stiffness = 280f)
                                        )
                                    }
                                }
                            )
                        }
                ) {
                    quickExpenseCategories.forEachIndexed { index, category ->
                        val rawAngle = 180f + index * itemStep + wheelRotation.value
                        val delta = normalizeDegrees(rawAngle - 180f)
                        if (kotlin.math.abs(delta) <= visibleArc) {
                            val radians = delta * PI.toFloat() / 180f
                            val centerX = width - 84.dp - (1f - cos(radians)) * 54.dp
                            val itemCenterY = centerY + wheelRadiusY * sin(radians)
                            val left = (centerX - pillWidth / 2).coerceIn(4.dp, (width - pillWidth - 4.dp).coerceAtLeast(4.dp))
                            val top = (itemCenterY - pillHeight / 2).coerceIn(4.dp, (height - pillHeight - 4.dp).coerceAtLeast(4.dp))
                            AnimatedVisibility(
                                visible = true,
                                modifier = Modifier.offset(x = left, y = top),
                                enter = scaleIn(spring(dampingRatio = 0.68f, stiffness = 360f)) + fadeIn(),
                                exit = scaleOut(spring()) + fadeOut()
                            ) {
                                CategoryPill(category) {
                                    categoriesExpanded = false
                                    menuExpanded = false
                                    scope.launch { wheelRotation.snapTo(0f) }
                                    onExpenseCategorySelected(category.title)
                                }
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 4.dp
                    ) {
                        Text(
                            "برای چرخاندن گردونه، بالا و پایین بکش",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                    x = fabCenterX - fabSize / 2,
                    y = fabCenterY - fabSize / 2
                ).size(fabSize),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 5.dp)
            ) {
                Icon(
                    if (menuExpanded || categoriesExpanded) Icons.Outlined.Close else Icons.Outlined.Add,
                    contentDescription = if (menuExpanded || categoriesExpanded) "بستن میان‌برها" else "افزودن سریع"
                )
            }
        }
    }
}

@Composable
private fun QuickActionIcon(action: QuickAction, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { contentDescription = action.title },
        shape = CircleShape,
        color = action.tint.copy(alpha = 0.17f),
        contentColor = action.tint,
        shadowElevation = 5.dp,
        tonalElevation = 2.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                action.icon,
                contentDescription = action.title,
                tint = action.tint,
                modifier = Modifier.size(25.dp)
            )
        }
    }
}

@Composable
private fun CategoryPill(category: QuickCategory, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(144.dp).height(54.dp)
            .semantics { contentDescription = category.title },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 7.dp,
        tonalElevation = 3.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(shape = CircleShape, color = category.tint.copy(alpha = 0.17f)) {
                Icon(
                    category.icon,
                    contentDescription = null,
                    tint = category.tint,
                    modifier = Modifier.padding(8.dp).size(21.dp)
                )
            }
            Text(
                text = category.title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        }
    }
}
