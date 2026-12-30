package app.chobkhat.ui

import app.chobkhat.goals.ui.PlannerScreen
import app.chobkhat.vehicles.VehicleManagerScreen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private data class MainDestination(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val destinations = listOf(
    MainDestination("خانه", Icons.Outlined.Home),
    MainDestination("تراکنش‌ها", Icons.Outlined.SwapHoriz),
    MainDestination("دارایی", Icons.Outlined.AccountBalanceWallet),
    MainDestination("برنامه", Icons.Outlined.Flag),
    MainDestination("سررسید", Icons.Outlined.Event),
    MainDestination("خودرو", Icons.Outlined.DirectionsCar)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChobKhatApp() {
    var selected by remember { mutableIntStateOf(0) }
    var showTransactionForm by remember { mutableStateOf(false) }
    var showGlobalSearch by remember { mutableStateOf(false) }
    var showSmsReview by remember { mutableStateOf(false) }
    var showDraftsScreen by remember { mutableStateOf(false) }
    var showStatementImport by remember { mutableStateOf(false) }
    var settingsPage by remember { mutableIntStateOf(0) }
    var selectedExpenseCategory by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val view = LocalView.current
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
                if (settingsPage == 0 && selectedExpenseCategory == null && !showTransactionForm && !showGlobalSearch && !showSmsReview && !showDraftsScreen && !showStatementImport) {
                    Surface(color = scheme.surface, border = BorderStroke(1.dp, scheme.outline),
                        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)) {
                        NavigationBar(containerColor = scheme.surface, contentColor = scheme.onSurface, tonalElevation = 0.dp) {
                            destinations.forEachIndexed { index, destination ->
                                NavigationBarItem(
                                    selected = selected == index,
                                    onClick = { selected = index; selectedExpenseCategory = null },
                                    icon = { Icon(destination.icon, contentDescription = destination.title) },
                                    label = { Text(destination.title, style = MaterialTheme.typography.labelSmall) },
                                    alwaysShowLabel = true,
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = scheme.primary, selectedTextColor = scheme.primary,
                                        indicatorColor = scheme.primaryContainer, unselectedIconColor = scheme.onSurfaceVariant,
                                        unselectedTextColor = scheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    showGlobalSearch -> GlobalSearchScreen(onBack = { showGlobalSearch = false }, modifier = Modifier.fillMaxSize())
                    showSmsReview -> Column(Modifier.fillMaxSize().padding(16.dp)) {
                        androidx.compose.material3.TextButton(onClick = { showSmsReview = false }) { androidx.compose.material3.Text("بازگشت به تراکنش‌ها") }
                        Text("ثبت تراکنش از پیامک", style = MaterialTheme.typography.headlineSmall)
                        androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
                        SmsInboxSection(Modifier.weight(1f).verticalScroll(rememberScrollState()))
                    }
                    showDraftsScreen -> TransactionDraftsScreen(onBack = { showDraftsScreen = false }, modifier = Modifier.fillMaxSize())
                    showStatementImport -> BankStatementImportScreen(onBack = { showStatementImport = false }, modifier = Modifier.fillMaxSize())
                    showTransactionForm -> ModalBottomSheet(
                        onDismissRequest = { showTransactionForm = false },
                        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    ) {
                        CreateTransactionScreen(
                            onBack = { showTransactionForm = false },
                            onSaved = {
                                showTransactionForm = false
                                selected = 0
                                scope.launch { snackbarHostState.showSnackbar("تراکنش ثبت شد.") }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(max = 900.dp)
                        )
                    }
                    selectedExpenseCategory != null -> ModalBottomSheet(
                        onDismissRequest = { selectedExpenseCategory = null },
                        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
                    ) {
                        CreateExpenseScreen(
                            category = selectedExpenseCategory!!,
                            onBack = { selectedExpenseCategory = null },
                            onSaved = {
                                selectedExpenseCategory = null
                                selected = 0
                                scope.launch { snackbarHostState.showSnackbar("هزینه ثبت شد.") }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(max = 760.dp)
                        )
                    }
                    settingsPage == 1 -> AppSettingsScreen(
                        onBack = { settingsPage = 0 },
                        onChartSettingsClick = { settingsPage = 2 },
                        onHomeLayoutClick = { settingsPage = 3 },
                        onRestoreFinished = { message ->
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    settingsPage in 4..6 -> FinancialCommitmentsScreen(
                        onBack = { settingsPage = 0 },
                        section = settingsPage - 4,
                        modifier = Modifier.fillMaxSize()
                    )
                    settingsPage == 3 -> HomeLayoutSettingsScreen(
                        onBack = { settingsPage = 1 },
                        modifier = Modifier.fillMaxSize()
                    )
                    settingsPage == 2 -> ChartSettingsScreen(
                        selectedMode = chartCenterMode,
                        onModeSelected = { mode ->
                            chartCenterMode = mode
                            preferences.edit().putString("chart_center_mode", mode).apply()
                        },
                        onBack = { settingsPage = 1 },
                        modifier = Modifier.fillMaxSize()
                    )
                    selected == 1 -> TransactionsScreen(modifier = Modifier.fillMaxSize(), onSmsReviewClick = { showSmsReview = true }, onDraftsClick = { showDraftsScreen = true }, onStatementImportClick = { showStatementImport = true })
                    selected == 2 -> AccountManagementScreen(modifier = Modifier.fillMaxSize())
                    selected == 0 -> Box(Modifier.fillMaxSize()) {
                        HomeScreen(
                            modifier = Modifier.fillMaxSize(),
                            centerMode = chartCenterMode,
                            highlightedCategory = selectedExpenseCategory,
                            onExpenseCategorySelected = { category ->
                                val enabled = preferences.getBoolean("category_haptic_enabled", true)
                                if (enabled) {
                                    val feedback = when (preferences.getString("category_haptic_strength", "medium")) {
                                        "soft" -> HapticFeedbackConstants.CLOCK_TICK
                                        "strong" -> HapticFeedbackConstants.LONG_PRESS
                                        else -> HapticFeedbackConstants.VIRTUAL_KEY
                                    }
                                    view.performHapticFeedback(feedback)
                                }
                                selectedExpenseCategory = category
                            },
                            onSettingsClick = { settingsPage = 1 },
                            onSearchClick = { showGlobalSearch = true },
                        )
                        FloatingActionButton(
                            onClick = { showTransactionForm = true },
                            modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomRight).padding(18.dp)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "ثبت تراکنش جدید")
                        }
                    }
                    selected == 3 -> PlannerScreen(modifier = Modifier.fillMaxSize())
                    selected == 5 -> VehicleManagerScreen(modifier = Modifier.fillMaxSize())
                    selected == 4 -> DueDatesScreen(
                        onInstallmentsClick = { settingsPage = 4 },
                        onChecksClick = { settingsPage = 5 },
                        onDebtsReceivablesClick = { settingsPage = 6 },
                        modifier = Modifier.fillMaxSize()
                    )
                    else -> FeaturePlaceholder(destinations[selected].title, Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun FeaturePlaceholder(title: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}
