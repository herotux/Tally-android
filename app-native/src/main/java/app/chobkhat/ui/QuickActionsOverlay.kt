package app.chobkhat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Category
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

private data class QuickCategory(
    val id: String,
    val title: String,
    val icon: ImageVector
)

private val quickExpenseCategories = listOf(
    QuickCategory("groceries", "خواربار", Icons.Outlined.ShoppingCart),
    QuickCategory("food", "رستوران", Icons.Outlined.Restaurant),
    QuickCategory("transport", "حمل‌ونقل", Icons.Outlined.DirectionsBus),
    QuickCategory("housing", "اجاره", Icons.Outlined.Home),
    QuickCategory("bills", "قبوض", Icons.Outlined.ReceiptLong),
    QuickCategory("shopping", "خرید", Icons.Outlined.ShoppingBag),
    QuickCategory("education", "آموزش", Icons.Outlined.School),
    QuickCategory("health", "سلامت", Icons.Outlined.LocalHospital),
    QuickCategory("fun", "تفریح", Icons.Outlined.Movie),
    QuickCategory("family", "خانواده", Icons.Outlined.CardGiftcard),
    QuickCategory("other", "سایر", Icons.Outlined.Category)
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

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(modifier = modifier.fillMaxSize()) {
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
        val operationActions = listOf(
            Triple("هزینه", Icons.Outlined.AttachMoney, "expense"),
            Triple("درآمد", Icons.Outlined.TrendingUp, "income"),
            Triple("انتقال", Icons.Outlined.SwapHoriz, "transfer"),
            Triple("یادآور", Icons.Outlined.Notifications, "reminder")
        )
        val operationOffsets = listOf(
            DpOffset((-76).dp, (-84).dp),
            DpOffset((-154).dp, (-28).dp),
            DpOffset((-88).dp, (-166).dp),
            DpOffset((-174).dp, (-126).dp)
        )
        operationActions.forEachIndexed { index, action ->
            AnimatedVisibility(
                visible = menuExpanded && !categoriesExpanded,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = operationOffsets[index].x, y = operationOffsets[index].y),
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
            DpOffset((-72).dp, (-76).dp),
            DpOffset((-130).dp, (-38).dp),
            DpOffset((-190).dp, (-40).dp),
            DpOffset((-244).dp, (-82).dp),
            DpOffset((-250).dp, (-146).dp),
            DpOffset((-240).dp, (-210).dp),
            DpOffset((-200).dp, (-270).dp),
            DpOffset((-145).dp, (-316).dp),
            DpOffset((-82).dp, (-340).dp),
            DpOffset((-18).dp, (-320).dp),
            DpOffset((-8).dp, (-235).dp)
        )
        quickExpenseCategories.forEachIndexed { index, category ->
            AnimatedVisibility(
                visible = categoriesExpanded,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = categoryOffsets[index].x, y = categoryOffsets[index].y),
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
