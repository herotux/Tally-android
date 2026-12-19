package app.chobkhat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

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
    QuickCategory("خوراک", Icons.Outlined.Restaurant, Color(0xFFFF9F43)),
    QuickCategory("خانه", Icons.Outlined.Home, Color(0xFF6C9EFF)),
    QuickCategory("حمل‌ونقل", Icons.Outlined.DirectionsBus, Color(0xFFB58BFF)),
    QuickCategory("سلامت", Icons.Outlined.LocalHospital, Color(0xFFFF7185)),
    QuickCategory("تفریح", Icons.Outlined.Movie, Color(0xFFFFC857)),
    QuickCategory("قبوض", Icons.Outlined.ReceiptLong, Color(0xFF45B8AC)),
    QuickCategory("خرید", Icons.Outlined.ShoppingBag, Color(0xFF70B7F5)),
    QuickCategory("سایر", Icons.Outlined.Add, Color(0xFFB0B7C3))
)

private val quickActions = listOf(
    QuickAction("هزینه", "expense", Icons.Outlined.AttachMoney, Color(0xFFFF9F43)),
    QuickAction("درآمد", "income", Icons.Outlined.TrendingUp, Color(0xFF45B8AC)),
    QuickAction("انتقال", "transfer", Icons.Outlined.SwapHoriz, Color(0xFF6C9EFF)),
    QuickAction("یادآور", "reminder", Icons.Outlined.Notifications, Color(0xFFB58BFF))
)

/**
 * The operation menu opens around the FAB. Expense categories form a tall,
 * right-edge arc and keep their Persian labels visible.
 */
@Composable
fun QuickActionsOverlay(
    onExpenseCategorySelected: (String) -> Unit,
    onOtherAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var categoriesExpanded by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val categoryTop = 18.dp
        val categoryBottom = (maxHeight - 92.dp).coerceAtLeast(categoryTop)
        val categorySpan = (categoryBottom - categoryTop) / (quickExpenseCategories.size - 1)

        if (menuExpanded || categoriesExpanded) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        categoriesExpanded = false
                        menuExpanded = false
                    }
            )
        }

        // A compact fan centred on the actual plus button, not scattered over the page.
        val actionOffsets = listOf(
            DpOffset((-132).dp, (-78).dp),
            DpOffset((-240).dp, (-140).dp),
            DpOffset((-132).dp, (-202).dp),
            DpOffset((-8).dp, (-140).dp)
        )
        quickActions.forEachIndexed { index, action ->
            AnimatedVisibility(
                visible = menuExpanded && !categoriesExpanded,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = actionOffsets[index].x, y = actionOffsets[index].y),
                enter = scaleIn(animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f)) + fadeIn(),
                exit = scaleOut(animationSpec = spring()) + fadeOut()
            ) {
                QuickActionPill(action) {
                    if (action.key == "expense") {
                        categoriesExpanded = true
                    } else {
                        menuExpanded = false
                        onOtherAction(action.key)
                    }
                }
            }
        }

        // Eight categories travel down the right edge in a broad, left-opening arc.
        quickExpenseCategories.forEachIndexed { index, category ->
            val arcInset = when (index) {
                0, 7 -> 10.dp
                1, 6 -> 24.dp
                2, 5 -> 42.dp
                else -> 54.dp
            }
            AnimatedVisibility(
                visible = categoriesExpanded,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = -arcInset, y = categoryTop + categorySpan * index),
                enter = scaleIn(
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 380f),
                    initialScale = 0.72f
                ) + fadeIn(),
                exit = scaleOut(animationSpec = spring()) + fadeOut()
            ) {
                CategoryPill(category) {
                    categoriesExpanded = false
                    menuExpanded = false
                    onExpenseCategorySelected(category.title)
                }
            }
        }

        FloatingActionButton(
            onClick = {
                if (categoriesExpanded) {
                    categoriesExpanded = false
                    menuExpanded = true
                } else {
                    menuExpanded = !menuExpanded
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
        modifier = Modifier.width(116.dp).height(52.dp)
            .semantics { contentDescription = action.title },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 5.dp,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(action.title, style = MaterialTheme.typography.labelLarge)
            Surface(shape = CircleShape, color = action.tint.copy(alpha = 0.15f)) {
                Icon(
                    action.icon,
                    contentDescription = null,
                    tint = action.tint,
                    modifier = Modifier.padding(7.dp).size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun CategoryPill(category: QuickCategory, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(148.dp).height(50.dp)
            .semantics { contentDescription = category.title },
        shape = RoundedCornerShape(17.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 5.dp,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(category.title, style = MaterialTheme.typography.labelLarge)
            Surface(shape = CircleShape, color = category.tint.copy(alpha = 0.16f)) {
                Icon(
                    category.icon,
                    contentDescription = null,
                    tint = category.tint,
                    modifier = Modifier.padding(7.dp).size(21.dp)
                )
            }
        }
    }
}
