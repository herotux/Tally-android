package app.chobkhat.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private data class MainDestination(
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

private val destinations = listOf(
    MainDestination("خانه", Icons.Outlined.Home),
    MainDestination("تراکنش‌ها", Icons.Outlined.SwapHoriz),
    MainDestination("حساب‌ها", Icons.Outlined.AccountBalanceWallet),
    MainDestination("برنامه", Icons.Outlined.Flag),
    MainDestination("گزارش‌ها", Icons.Outlined.Analytics),
    MainDestination("تنظیمات", Icons.Outlined.Settings)
)

@Composable
fun ChobKhatApp() {
    var selected by remember { mutableIntStateOf(0) }
    var selectedExpenseCategory by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("chobkhat_preferences", android.content.Context.MODE_PRIVATE) }
    var chartCenterMode by remember { mutableStateOf(preferences.getString("chart_center_mode", "out") ?: "out") }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = scheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Surface(
                    color = scheme.surface,
                    border = BorderStroke(1.dp, scheme.outline),
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                ) {
                    NavigationBar(
                        containerColor = scheme.surface,
                        contentColor = scheme.onSurface,
                        tonalElevation = 0.dp
                    ) {
                        destinations.forEachIndexed { index, destination ->
                            NavigationBarItem(
                                selected = selected == index,
                                onClick = {
                                    selected = index
                                    selectedExpenseCategory = null
                                },
                                icon = {
                                    Icon(
                                        destination.icon,
                                        contentDescription = destination.title
                                    )
                                },
                                label = {
                                    Text(
                                        destination.title,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                alwaysShowLabel = true,
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = scheme.primary,
                                    selectedTextColor = scheme.primary,
                                    indicatorColor = scheme.primaryContainer,
                                    unselectedIconColor = scheme.onSurfaceVariant,
                                    unselectedTextColor = scheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                if (selectedExpenseCategory != null) {
                    CreateExpenseScreen(
                        category = selectedExpenseCategory!!,
                        onBack = { selectedExpenseCategory = null },
                        onSaved = {
                            selectedExpenseCategory = null
                            selected = 0
                            scope.launch { snackbarHostState.showSnackbar("هزینه ثبت شد.") }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    when (selected) {
                        0 -> HomeScreen(
                            modifier = Modifier.fillMaxSize(),
                            centerMode = chartCenterMode,
                            onSummaryOpen = { /* the summary sheet is opened by the dashboard */ },
                            onExpenseCategorySelected = { category -> selectedExpenseCategory = category }
                        )
                        5 -> ChartSettingsScreen(
                            selectedMode = chartCenterMode,
                            onModeSelected = { mode ->
                                chartCenterMode = mode
                                preferences.edit().putString("chart_center_mode", mode).apply()
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        else -> FeaturePlaceholder(
                            title = destinations[selected].title,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturePlaceholder(title: String, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall
        )
    }
}
