package app.chobkhat.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import app.chobkhat.data.local.AccountEntity
import org.json.JSONObject

@Composable
fun AccountQrDialog(
    account: AccountEntity,
    onDismiss: () -> Unit
) {
    val payload = remember(account) {
        val meta = runCatching { JSONObject(account.payloadJson) }.getOrDefault(JSONObject())
        JSONObject()
            .put("type", "chobkhat_account")
            .put("version", 1)
            .put("name", account.name)
            .put("currency", account.currencyCode)
            .put("card", meta.optString("bankCardNumber"))
            .put("sheba", meta.optString("bankIban"))
            .put("accountNumber", meta.optString("bankAccountNumber"))
            .toString()
    }
    val qrBitmap = remember(payload) {
        runCatching {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 2,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 720, 720, hints)
            Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888).also { bitmap ->
                for (y in 0 until 720) for (x in 0 until 720) {
                    bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                }
            }
        }.getOrNull()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("کد اشتراک‌گذاری حساب", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (qrBitmap != null) {
                    Image(qrBitmap.asImageBitmap(), contentDescription = "کد QR اطلاعات حساب",
                        modifier = Modifier.size(240.dp).padding(4.dp))
                } else {
                    Text("ساخت کد QR انجام نشد.", color = MaterialTheme.colorScheme.error)
                }
                Text(account.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("با دوربین گوشی اسکن کنید تا اطلاعات بانکی انتخاب‌شده در کد نمایش داده شود.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } }
    )
}
