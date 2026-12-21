package app.chobkhat.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.TallyBackupImporter
import app.chobkhat.data.local.TallyRestoreReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AppSettingsScreen(
    onBack: () -> Unit,
    onChartSettingsClick: () -> Unit,
    onHomeLayoutClick: () -> Unit,
    onInstallmentsClick: () -> Unit = {},
    onChecksClick: () -> Unit = {},
    onDebtsReceivablesClick: () -> Unit = {},
    onRestoreFinished: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val db = remember(context) { DatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { context.getSharedPreferences("chobkhat_preferences", android.content.Context.MODE_PRIVATE) }
    var hapticEnabled by remember { mutableStateOf(preferences.getBoolean("category_haptic_enabled", true)) }
    var hapticStrength by remember { mutableStateOf(preferences.getString("category_haptic_strength", "medium") ?: "medium") }
    var pendingJson by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<TallyRestoreReport?>(null) }
    var restoreError by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val text = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: error("فایل قابل خواندن نیست.")
                    }
                    val details = withContext(Dispatchers.Default) { TallyBackupImporter.inspect(text) }
                    pendingJson = text
                    preview = details
                    restoreError = null
                } catch (e: Exception) {
                    restoreError = e.message ?: "فایل پشتیبان قابل خواندن نیست."
                }
            }
        }
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "بازگشت")
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("تنظیمات", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("شخصی‌سازی و مدیریت برنامه", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("لرزش هنگام انتخاب دسته", fontWeight = FontWeight.SemiBold)
                        Text("بازخورد لمسی هنگام لمس دسته‌های نمودار خانه",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = hapticEnabled, onCheckedChange = {
                        hapticEnabled = it
                        preferences.edit().putBoolean("category_haptic_enabled", it).apply()
                    })
                }
                Text("شدت لرزش", style = MaterialTheme.typography.labelMedium,
                    color = if (hapticEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("soft" to "کم", "medium" to "متوسط", "strong" to "زیاد").forEachIndexed { index, item ->
                        SegmentedButton(
                            selected = hapticStrength == item.first,
                            onClick = {
                                hapticStrength = item.first
                                preferences.edit().putString("category_haptic_strength", item.first).apply()
                            },
                            enabled = hapticEnabled,
                            shape = SegmentedButtonDefaults.itemShape(index, 3)
                        ) { Text(item.second) }
                    }
                }
            }
        }
        SettingsEntry({ Icon(Icons.Outlined.PieChart, contentDescription = null) },
            "چیدمان صفحه خانه", "انتخاب بخش‌های نمایشی و جابه‌جایی ترتیب کارت‌ها", onClick = onHomeLayoutClick)
        SettingsEntry({ Icon(Icons.Outlined.PieChart, contentDescription = null) },
            "تنظیمات نمودار", "نحوه نمایش مبلغ در مرکز نمودار خانه", onClick = onChartSettingsClick)
        SettingsEntry({ Icon(Icons.Outlined.Event, contentDescription = null) },
            "اقساط", "ساخت برنامه اقساط و پیگیری پرداخت و سررسید", onClick = onInstallmentsClick)
        SettingsEntry({ Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null) },
            "چک‌ها", "مدیریت چک‌های دریافتی و پرداختی و وضعیت وصول", onClick = onChecksClick)
        SettingsEntry({ Icon(Icons.Outlined.CurrencyExchange, contentDescription = null) },
            "بدهی و طلب", "مدیریت بدهی‌ها و مطالبات اشخاص و تسویه حساب", onClick = onDebtsReceivablesClick)
        SettingsEntry({ Icon(Icons.Outlined.Palette, contentDescription = null) },
            "ظاهر برنامه", "رنگ‌بندی و شیوه نمایش", enabled = false)
        SettingsEntry({ Icon(Icons.Outlined.Category, contentDescription = null) },
            "مدیریت دسته‌ها", "ساخت، ویرایش و مرتب‌سازی دسته‌ها", enabled = false)
        SettingsEntry({ Icon(Icons.Outlined.CurrencyExchange, contentDescription = null) },
            "واحد پول و نمایش اعداد", "تنظیم واحد پول و شیوه نمایش مبلغ‌ها", enabled = false)
        SettingsEntry({ Icon(Icons.Outlined.Backup, contentDescription = null) },
            "بازیابی پشتیبان تالی", "بازیابی حساب‌ها، تراکنش‌ها و سایر اطلاعات فایل پشتیبان تالی",
            onClick = { picker.launch(arrayOf("application/json", "text/plain", "*/*")) })
        restoreError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }

    val details = preview
    if (pendingJson != null && details != null) {
        AlertDialog(
            onDismissRequest = { pendingJson = null; preview = null },
            title = { Text("بازیابی پشتیبان تالی") },
            text = {
                Text("اطلاعات فعلی برنامه جایگزین می‌شود.\n\nحساب‌ها: ${details.accounts}\nتراکنش‌ها: ${details.transactions}\nدسته‌ها: ${details.categories}\nوام‌ها: ${details.loans}\nدارایی‌ها: ${details.assets}\n\nاقساط و چک‌ها: ${details.commitments}\nهدف‌های مالی: ${details.financialGoals}\nتغییرات هدف‌ها: ${details.goalMoves}\nکارها: ${details.tasks}\nعادت‌ها: ${details.habits}\nرویدادها: ${details.events}\nدسته‌های سفارشی: ${details.customTypes}\nتنظیمات: ${details.settingsKeys} مورد\n\nنسخه پشتیبان: ${details.formatVersion}\n\nتوجه: ردیف‌های این مجموعه‌ها با فیلدهای اصلی و متن کامل در پایگاه داده ثبت می‌شوند؛ اما بخش‌هایی که هنوز صفحه مدیریت بومی ندارند، فعلاً از داخل برنامه قابل ویرایش نیستند.")
            },
            confirmButton = {
                TextButton(onClick = {
                    val json = pendingJson ?: return@TextButton
                    pendingJson = null
                    preview = null
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) { TallyBackupImporter.restore(db, json) }
                            onRestoreFinished("${result.accounts} حساب و ${result.transactions} تراکنش بازیابی شد. اطلاعات دسته‌ها، وام‌ها، اقساط، چک‌ها، هدف‌ها، کارها و عادت‌ها نیز به‌صورت ساختاریافته همراه با متن کامل هر ردیف ذخیره شد. بخش‌های فاقد صفحه مدیریت بومی هنوز از داخل برنامه قابل ویرایش نیستند.")
                        } catch (e: Exception) {
                            restoreError = e.message ?: "بازیابی پشتیبان انجام نشد."
                        }
                    }
                }) { Text("جایگزینی و بازیابی") }
            },
            dismissButton = {
                TextButton(onClick = { pendingJson = null; preview = null }) { Text("انصراف") }
            }
        )
    }
}

@Composable
private fun SettingsEntry(icon: @Composable () -> Unit, title: String, description: String,
    enabled: Boolean = true, onClick: () -> Unit = {}) {
    Surface(modifier = Modifier.fillMaxWidth().then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                androidx.compose.foundation.layout.Box(Modifier.padding(10.dp)) { icon() }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!enabled) Text("به‌زودی", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
