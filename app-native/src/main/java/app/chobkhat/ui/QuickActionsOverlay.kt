package app.chobkhat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

private data class QuickCategory(
    val id: String,
    val title: String,
    val icon: ImageVector
)

private val quickExpenseCategories = listOf(
    QuickCategory("food", "خوراک", Icons.Outlined.Restaurant),
    QuickCategory("shopping", "خرید", Icons.Outlined.ShoppingCart),
    QuickCategory("transport", "حمل‌ونقل", Icons.Outlined.DirectionsCar),
    QuickCategory("home", "خانه", Icons.Outlined.Home),
    QuickCategory("health", "سلامت", Icons.Outlined.LocalHospital),
    QuickCategory("bills", "قبوض", Icons.Outlined.ReceiptLong),
    QuickCategory("entertainment", "تفریح", Icons.Outlined.Movie),
    QuickCategory("clothing", "پوشاک", Icons.Outlined.Checkroom)
)

/**
 * Floating quick actions. The category fan is intentionally separate from the
 * operation fan: choosing Expense replaces the first fan with category shortcuts.
 */
@Composable
fun QuickActionsOverlay(
    onExpenseCategorySelected: (String) -> Unit,
    onOtherAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var categoriesExpanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        val operationActions = listOf(
            Triple("هزینه", Icons.Outlined.AttachMoney, "expense"),
            Triple("درآمد", Icons.Outlined.TrendingUp, "income"),
            Triple("انتقال", Icons.Outlined.SwapHoriz, "transfer"),
            Triple("یادآور", Icons.Outlined.Notifications, "reminder")
        )
        val operationOffsets = listOf(
            IntOffset((-76).dp.roundToPx(), (-84).dp.roundToPx()),
            IntOffset((-154).dp.roundToPx(), (-28).dp.roundToPx()),
            IntOffset((-88).dp.roundToPx(), (-166).dp.roundToPx()),
            IntOffset((-174).dp.roundToPx(), (-126).dp.roundToPx())
        )
        operationActions.forEachIndexed { index, action ->
            AnimatedVisibility(
                visible = menuExpanded && !categoriesExpanded,
                modifier = Modifier.align(Alignment.BottomEnd).offset {
                    operationOffsets[index]
                },
                enter = scaleIn(animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f)) + fadeIn(),
                exit = scaleOut(animationSpec = spring()) + fadeOut()
            ) {
                QuickIconButton(action.second, action.first) {
                    if (action.third == "expense") {
                        categoriesExpanded = true
                    } else {
                        menuExpanded = false
                        onOtherAction(action.third)
                    }
                }
            }
        }

        val categoryOffsets = listOf(
            IntOffset((-72).dp.roundToPx(), (-82).dp.roundToPx()),
            IntOffset((-150).dp.roundToPx(), (-42).dp.roundToPx()),
            IntOffset((-198).dp.roundToPx(), (-112).dp.roundToPx()),
            IntOffset((-188).dp.roundToPx(), (-194).dp.roundToPx()),
            IntOffset((-126).dp.roundToPx(), (-258).dp.roundToPx()),
            IntOffset((-48).dp.roundToPx(), (-302).dp.roundToPx()),
            IntOffset((36).dp.roundToPx(), (-260).dp.roundToPx()),
            IntOffset((54).dp.roundToPx(), (-174).dp.roundToPx())
        )
        quickExpenseCategories.forEachIndexed { index, category ->
            AnimatedVisibility(
                visible = categoriesExpanded,
                modifier = Modifier.align(Alignment.BottomEnd).offset {
                    categoryOffsets[index]
                },
                enter = scaleIn(
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = 360f),
                    initialScale = 0.35f
                ) + fadeIn(),
                exit = scaleOut(animationSpec = spring()) + fadeOut()
            ) {
                QuickIconButton(category.icon, category.title) {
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
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp)
        ) {
            Icon(
                if (menuExpanded || categoriesExpanded) Icons.Outlined.Close else Icons.Outlined.Add,
                contentDescription = if (menuExpanded || categoriesExpanded) "بستن میان‌برها" else "عملیات سریع"
            )
        }

        if (menuExpanded || categoriesExpanded) {
            Surface(
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Box(Modifier.size(1.dp))
            }
        }
    }
}

@Composable
private fun QuickIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(52.dp)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.primary,
        shadowElevation = 3.dp,
        tonalElevation = 2.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(23.dp))
        }
    }
}
