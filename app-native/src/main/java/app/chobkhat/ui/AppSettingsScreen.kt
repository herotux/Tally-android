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
import app.chobkhat.data.local.FullBackupManager
import app.chobkhat.data.local.TallyBackupImporter
import app.chobkhat.data.local.InstallmentBackupManager
import app.chobkhat.data.local.InstallmentBackupReport
import app.chobkhat.data.local.TallyRestoreReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import android.os.Handler
import android.os.Looper

@Composable
fun AppSettingsScreen(
    onBack: () -> Unit,
    onChartSettingsClick: () -> Unit,
    onHomeLayoutClick: () -> Unit,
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
    var pendingInstallmentJson by remember { mutableStateOf<String?>(null) }
    var installmentPreview by remember { mutableStateOf<InstallmentBackupReport?>(null) }
    var fullBackupFile by remember { mutableStateOf<File?>(null) }
    var fullBackupPreview by remember { mutableStateOf<FullBackupManager.Report?>(null) }

    val fullBackupExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                val temporary = File(context.cacheDir, "chobkhat-full-backup-${System.currentTimeMillis()}.zip")
                try {
                    val report = withContext(Dispatchers.IO) { FullBackupManager.create(context, temporary) }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            temporary.inputStream().use { input -> input.copyTo(output) }
                        } ?: error("فایل مقصد برای نوشتن باز نشد.")
                    }
                    onRestoreFinished("پشتیبان کامل چوب‌خط ذخیره شد؛ دو پایگاه‌داده، تنظیمات و فایل‌های داخلی همراه آن هستند.")
                } catch (e: Exception) {
                    restoreError = e.message ?: "ساخت پشتیبان کامل ناموفق بود."
                } finally {
                    temporary.delete()
                }
            }
        }
    }

    val fullBackupImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val temporary = File(context.cacheDir, "chobkhat-restore-${System.currentTimeMillis()}.zip")
                try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            temporary.outputStream().use { output -> input.copyTo(output) }
                        } ?: error("فایل پشتیبان قابل خواندن نیست.")
                    }
                    val report = withContext(Dispatchers.IO) { FullBackupManager.inspect(context, temporary) }
                    fullBackupFile?.delete()
                    fullBackupFile = temporary
                    fullBackupPreview = report
                    restoreError = null
                } catch (e: Exception) {
                    temporary.delete()
                    restoreError = e.message ?: "فایل پشتیبان کامل معتبر نیست."
                }
            }
        }
    }
    val installmentExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = withContext(Dispatchers.IO) { InstallmentBackupManager.export(db) }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(json) }
                            ?: error("فایل پشتیبان برای نوشتن باز نشد.")
                    }
                    onRestoreFinished("پشتیبان اقساط با موفقیت ذخیره شد.")
                } catch (e: Exception) {
                    restoreError = e.message ?: "ساخت پشتیبان اقساط ناموفق بود."
                }
            }
        }
    }
    val installmentImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val json = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: error("فایل پشتیبان قابل خواندن نیست.")
                    }
                    installmentPreview = withContext(Dispatchers.Default) { InstallmentBackupManager.inspect(json) }
                    pendingInstallmentJson = json
                    restoreError = null
                } catch (e: Exception) {
                    restoreError = e.message ?: "فایل پشتیبان اقساط معتبر نیست."
                }
            }
        }
    }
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
        ChobPageHeader(
            title = "تنظیمات",
            subtitle = "شخصی‌سازی و مدیریت برنامه",
            onBack = onBack
        )
        SettingsSectionHeading("بازخورد لمسی", "تنظیم واکنش لمسی هنگام کار با نمودارها")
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
        SettingsSectionHeading("شخصی‌سازی برنامه", "تنظیم صفحه خانه و نمودار")
        SettingsEntry({ Icon(Icons.Outlined.PieChart, contentDescription = null) },
            "چیدمان صفحه خانه", "انتخاب بخش‌های نمایشی و جابه‌جایی ترتیب کارت‌ها", onClick = onHomeLayoutClick)
        SettingsEntry({ Icon(Icons.Outlined.PieChart, contentDescription = null) },
            "تنظیمات نمودار", "انتخاب شیوه نمایش مبلغ در مرکز نمودار خانه", onClick = onChartSettingsClick)

        SettingsSectionHeading("پشتیبان و اطلاعات", "ذخیره و بازیابی کامل اطلاعات چوب‌خط")
        SettingsEntry({ Icon(Icons.Outlined.Backup, contentDescription = null) },
            "گرفتن پشتیبان کامل", "حساب‌ها، تراکنش‌ها، اقساط، هدف‌ها، کارها، تنظیمات و فایل‌های داخلی",
            onClick = { fullBackupExportPicker.launch("chobkhat-backup-${System.currentTimeMillis()}.zip") })
        SettingsEntry({ Icon(Icons.Outlined.Backup, contentDescription = null) },
            "بازیابی پشتیبان کامل", "بازگردانی دو پایگاه‌داده و فایل‌های همراه؛ نیازمند راه‌اندازی دوباره برنامه",
            onClick = { fullBackupImportPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) })
        SettingsEntry({ Icon(Icons.Outlined.Backup, contentDescription = null) },
            "ذخیره پشتیبان اقساط", "ذخیره برنامه‌ها، پرداخت‌های ناقص و چندقسطی، پیش‌پرداخت‌ها و تراکنش‌های مرتبط",
            onClick = { installmentExportPicker.launch("chobkhat-installments-backup.json") })
        SettingsEntry({ Icon(Icons.Outlined.Backup, contentDescription = null) },
            "بازیابی پشتیبان اقساط", "ادغام سوابق اقساط؛ حساب‌های غایب از روی تصویر پشتیبان ساخته می‌شوند",
            onClick = { installmentImportPicker.launch(arrayOf("application/json", "text/plain", "*/*")) })
        SettingsEntry({ Icon(Icons.Outlined.Backup, contentDescription = null) },
            "بازیابی پشتیبان تالی", "جایگزینی اطلاعات فعلی با اطلاعات موجود در فایل پشتیبان",
            onClick = { picker.launch(arrayOf("application/json", "text/plain", "*/*")) })
        restoreError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }

    val fullDetails = fullBackupPreview
    if (fullBackupFile != null && fullDetails != null) {
        AlertDialog(
            onDismissRequest = {
                fullBackupFile?.delete()
                fullBackupFile = null
                fullBackupPreview = null
            },
            title = { Text("تأیید بازیابی کامل") },
            text = {
                Text(
                    "این عملیات اطلاعات فعلی را با نسخه داخل فایل جایگزین می‌کند.\n\n" +
                    "حجم پایگاه‌داده مالی: ${fullDetails.mainDatabaseBytes / 1024} کیلوبایت\n" +
                    "حجم پایگاه‌داده هدف‌ها: ${fullDetails.goalsDatabaseBytes / 1024} کیلوبایت\n" +
                    "تعداد فایل‌های همراه: ${fullDetails.fileCount}\n\n" +
                    "سلامت هر دو پایگاه‌داده و هش فایل‌های داخل پشتیبان بررسی شده است. پس از بازیابی، برنامه برای بارگذاری اطلاعات دوباره راه‌اندازی می‌شود."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val archive = fullBackupFile ?: return@TextButton
                    fullBackupFile = null
                    fullBackupPreview = null
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) { FullBackupManager.restore(context, archive) }
                            archive.delete()
                            onRestoreFinished("بازیابی کامل انجام شد؛ برنامه اکنون دوباره راه‌اندازی می‌شود.")
                            Handler(Looper.getMainLooper()).postDelayed({
                                android.os.Process.killProcess(android.os.Process.myPid())
                            }, 1200L)
                        } catch (e: Exception) {
                            archive.delete()
                            restoreError = e.message ?: "بازیابی کامل ناموفق بود."
                        }
                    }
                }) { Text("جایگزینی و بازیابی") }
            },
            dismissButton = {
                TextButton(onClick = {
                    fullBackupFile?.delete()
                    fullBackupFile = null
                    fullBackupPreview = null
                }) { Text("انصراف") }
            }
        )
    }

    val installmentDetails = installmentPreview
    if (pendingInstallmentJson != null && installmentDetails != null) {
        AlertDialog(
            onDismissRequest = { pendingInstallmentJson = null; installmentPreview = null },
            title = { Text("بازیابی پشتیبان اقساط") },
            text = {
                Text("این عملیات سوابق را با شناسه‌های اصلی ادغام می‌کند. حساب‌های غایب از روی پشتیبان ساخته می‌شوند؛ مانده حساب‌های موجود تغییر نمی‌کند و تراکنش‌های موجود دوباره ثبت نمی‌شوند.\n\nحساب‌های مرتبط: ${installmentDetails.accounts}\nبرنامه‌ها: ${installmentDetails.plans}\nاقساط: ${installmentDetails.installments}\nپرداخت‌های تکی: ${installmentDetails.individualPayments}\nپرداخت‌های چندقسطی: ${installmentDetails.batchPayments}\nتخصیص‌ها: ${installmentDetails.allocations}\nپیش‌پرداخت‌ها: ${installmentDetails.advances}\nتراکنش‌های مرتبط: ${installmentDetails.transactions}")
            },
            confirmButton = {
                TextButton(onClick = {
                    val json = pendingInstallmentJson ?: return@TextButton
                    pendingInstallmentJson = null
                    installmentPreview = null
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) { InstallmentBackupManager.restore(db, json) }
                            onRestoreFinished("${result.installments} قسط، ${result.individualPayments} پرداخت تکی و ${result.batchPayments} پرداخت چندقسطی بازیابی شد.")
                        } catch (e: Exception) {
                            restoreError = e.message ?: "بازیابی پشتیبان اقساط ناموفق بود."
                        }
                    }
                }) { Text("ادغام و بازیابی") }
            },
            dismissButton = {
                TextButton(onClick = { pendingInstallmentJson = null; installmentPreview = null }) { Text("انصراف") }
            }
        )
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
private fun SettingsSectionHeading(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(description, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingsEntry(icon: @Composable () -> Unit, title: String, description: String,
    onClick: () -> Unit = {}) {
    Surface(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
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
        }
    }
}
