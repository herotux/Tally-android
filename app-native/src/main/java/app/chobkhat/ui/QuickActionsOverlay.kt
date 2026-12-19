package app.chobkhat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalHospital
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
    QuickCategory("سایر", Icons.Outlined.Add, Color(0xFFB0B7C3))
)

private val quickActions = listOf(
    QuickAction("هزینه", "expense", Icons.Outlined.AttachMoney, Color(0xFFFFA33D)),
    QuickAction("درآمد", "income", Icons.Outlined.TrendingUp, Color(0xFF45B8AC)),
    QuickAction("انتقال", "transfer", Icons.Outlined.SwapHoriz, Color(0xFF72A7FF)),
    QuickAction("یادآور", "reminder", Icons.Outlined.Notifications, Color(0xFFB58BFF))
)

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
    val wheelRadius = with(density) { 230.dp.toPx() }
    val itemStep = 22f
    val maxRotation = ((quickExpenseCategories.size - 1) * itemStep / 2f)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Tap outside closes the active layer without changing the dashboard.
        if (menuExpanded || categoriesExpanded) {
            Box(
                Modifier.fillMaxSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    categoriesExpanded = false
                    menuExpanded = false
                }
            )
        }

        // Four actions occupy a compact arc around the FAB. Positions are measured
        // from the FAB anchor, not from arbitrary points on the screen.
        val orbit = listOf(
            Triple(0.dp, (-138).dp, 0),
            Triple(57.dp, (-129).dp, 1),
            Triple(105.dp, (-73).dp, 2),
            Triple(122.dp, (-8).dp, 3)
        )
        orbit.forEach { (x, y, index) ->
            AnimatedVisibility(
                visible = menuExpanded && !categoriesExpanded,
                modifier = Modifier.align(Alignment.BottomEnd).absoluteOffset(x = x, y = y),
                enter = scaleIn(spring(dampingRatio = 0.62f, stiffness = 420f)) + fadeIn(),
                exit = scaleOut(spring()) + fadeOut()
            ) {
                QuickActionPill(quickActions[index]) {
                    if (quickActions[index].key == "expense") {
                        menuExpanded = false
                        categoriesExpanded = true
                    } else {
                        menuExpanded = false
                        onOtherAction(quickActions[index].key)
                    }
                }
            }
        }

        // A real, draggable wheel: only the central arc is visible at once.
        // Drag vertically to rotate unseen categories into view.
        if (categoriesExpanded) {
            val centerIndex = (quickExpenseCategories.size - 1) / 2f
            val radiusDp = 230f
            val centerY = maxHeight / 2
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(220.dp)
                    .fillMaxHeight()
                    .pointerInput(maxRotation) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val degrees = dragAmount.y / wheelRadius * (180f / PI.toFloat())
                                scope.launch {
                                    wheelRotation.snapTo(
                                        (wheelRotation.value + degrees * 1.15f)
                                            .coerceIn(-maxRotation, maxRotation)
                                    )
                                }
                            },
                            onDragEnd = {
                                scope.launch {
                                    val target = (wheelRotation.value / itemStep).roundToInt() * itemStep
                                    wheelRotation.animateTo(
                                        target.coerceIn(-maxRotation, maxRotation),
                                        spring(dampingRatio = 0.72f, stiffness = 280f)
                                    )
                                }
                            }
                        )
                    }
            ) {
                quickExpenseCategories.forEachIndexed { index, category ->
                    val angle = (index - centerIndex) * itemStep + wheelRotation.value
                    if (kotlin.math.abs(angle) <= 51f) {
                        val radians = angle * PI.toFloat() / 180f
                        val x = -70f + radiusDp * cos(radians) - 74f
                        val y = centerY.value +
                            radiusDp * sin(radians) - 28f
                        AnimatedVisibility(
                            visible = true,
                            modifier = Modifier.align(Alignment.TopEnd)
                                .absoluteOffset(x = x.dp, y = y.dp),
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
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    tonalElevation = 4.dp
                ) {
                    Text(
                        "برای دیدن دسته‌های دیگر، بالا و پایین بکش",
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
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 5.dp)
        ) {
            Icon(
                if (menuExpanded || categoriesExpanded) Icons.Outlined.Close else Icons.Outlined.Add,
                contentDescription = if (menuExpanded || categoriesExpanded) "بستن میان‌برها" else "عملیات سریع"
            )
        }
    }
}

@Composable
private fun QuickActionPill(action: QuickAction, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(72.dp).height(78.dp)
            .semantics { contentDescription = action.title },
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 7.dp,
        tonalElevation = 3.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(shape = CircleShape, color = action.tint.copy(alpha = 0.17f)) {
                Icon(
                    action.icon,
                    contentDescription = null,
                    tint = action.tint,
                    modifier = Modifier.padding(7.dp).size(23.dp)
                )
            }
            Text(
                action.title,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CategoryPill(category: QuickCategory, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(148.dp).height(56.dp)
            .semantics { contentDescription = category.title },
        shape = RoundedCornerShape(19.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 7.dp,
        tonalElevation = 3.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(category.title, style = MaterialTheme.typography.labelLarge)
            Surface(shape = CircleShape, color = category.tint.copy(alpha = 0.17f)) {
                Icon(
                    category.icon,
                    contentDescription = null,
                    tint = category.tint,
                    modifier = Modifier.padding(8.dp).size(22.dp)
                )
            }
        }
    }
}
