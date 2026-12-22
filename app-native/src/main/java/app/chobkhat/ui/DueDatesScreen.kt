package app.chobkhat.ui

import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Date

@Composable
fun DueDatesScreen(
    onInstallmentsClick: () -> Unit,
    onChecksClick: () -> Unit,
    onDebtsReceivablesClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val dateLabel = SimpleDateFormat("EEEE، d MMMM yyyy", ULocale("fa_IR@calendar=persian"))
        .format(Date(System.currentTimeMillis()))

    Column(modifier.fillMaxSize().background(scheme.background)) {
        Column(
            Modifier.fillMaxWidth()
                .background(scheme.primary, RoundedCornerShape(bottomStart = 30.dp, bottomEnd = 30.dp))
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("سررسید", style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold, color = scheme.onPrimary)
                    Text("اقساط، چک‌ها و حساب اشخاص را یک‌جا پیگیری کن",
                        style = MaterialTheme.typography.bodySmall, color = scheme.onPrimary.copy(alpha = .82f))
                }
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null,
                    tint = scheme.onPrimary, modifier = Modifier.size(34.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DueShortcut("اقساط", Icons.Outlined.Event, onInstallmentsClick, Modifier.weight(1f))
                DueShortcut("چک‌ها", Icons.Outlined.ReceiptLong, onChecksClick, Modifier.weight(1f))
                DueShortcut("بدهی و طلب", Icons.Outlined.CurrencyExchange, onDebtsReceivablesClick, Modifier.weight(1f))
            }
        }

        Surface(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp).offset(y = (-18).dp),
            shape = RoundedCornerShape(24.dp), color = scheme.surface, tonalElevation = 3.dp
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(shape = RoundedCornerShape(14.dp), color = scheme.primaryContainer) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null,
                        tint = scheme.onPrimaryContainer, modifier = Modifier.padding(12.dp).size(28.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("امروز", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(dateLabel, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    Text("برای مشاهده موارد سررسیدشده، یکی از بخش‌های بالا را انتخاب کن.",
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("مدیریت سررسیدها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            DueNavigationRow("برنامه اقساط", "اقساط پرداختنی و دریافتنی و موارد معوق", Icons.Outlined.Event, onInstallmentsClick)
            DueNavigationRow("چک‌ها", "چک‌های دریافتی، پرداختی و وضعیت وصول", Icons.Outlined.ReceiptLong, onChecksClick)
            DueNavigationRow("بدهی و طلب", "مانده حساب اشخاص و ثبت تسویه‌ها", Icons.Outlined.CurrencyExchange, onDebtsReceivablesClick)
        }
    }
}

@Composable
private fun DueShortcut(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier.height(112.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.onPrimary.copy(alpha = .13f)
    ) {
        Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(29.dp))
            Spacer(Modifier.height(9.dp))
            Text(label, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold,
                fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
private fun DueNavigationRow(
    title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit
) {
    Surface(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(17.dp), color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(Modifier.padding(horizontal = 15.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(10.dp).size(23.dp))
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
