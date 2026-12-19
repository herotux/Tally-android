package app.chobkhat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class CenterDisplayOption(val value: String, val title: String, val description: String)

private val centerDisplayOptions = listOf(
    CenterDisplayOption("out", "هزینه‌ها", "مجموع هزینه‌های بازه جاری"),
    CenterDisplayOption("in", "درآمد", "مجموع درآمدهای بازه جاری"),
    CenterDisplayOption("both", "درآمد و هزینه", "نمایش هم‌زمان هر دو مبلغ"),
    CenterDisplayOption("none", "بدون مبلغ", "فقط عنوان نمودار در مرکز")
)

@Composable
fun ChartSettingsScreen(
    selectedMode: String,
    onModeSelected: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "بازگشت")
            }
            Text("تنظیمات نمودار", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Text(
            "مشخص کن در مرکز نمودار داشبورد چه چیزی نمایش داده شود. با لمس مرکز نمودار، خلاصه مالی باز می‌شود.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        centerDisplayOptions.forEach { option ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = if (selectedMode == option.value) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (selectedMode == option.value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(option.title, fontWeight = FontWeight.SemiBold)
                        Text(option.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RadioButton(selected = selectedMode == option.value, onClick = { onModeSelected(option.value) })
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f),
            shape = MaterialTheme.shapes.large
        ) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("پیش‌نمایش مرکز نمودار · برای تغییر لمس کن", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    modifier = Modifier.size(112.dp).clickable {
                        onModeSelected(when (selectedMode) {
                            "out" -> "in"
                            "in" -> "both"
                            "both" -> "none"
                            else -> "out"
                        })
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (selectedMode == "both") {
                                Text("درآمد", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text("۰", fontWeight = FontWeight.Bold)
                                Text("هزینه", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                Text("۰", fontWeight = FontWeight.Bold)
                            } else {
                                Text(
                                    when (selectedMode) {
                                        "in" -> "درآمد"
                                        "none" -> "دسته‌بندی‌ها"
                                        else -> "هزینه‌ها"
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (selectedMode != "none") Text("۰", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        Text(
            "این انتخاب ذخیره می‌شود و در دفعات بعد نیز حفظ خواهد شد.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
