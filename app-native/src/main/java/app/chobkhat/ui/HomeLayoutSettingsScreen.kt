package app.chobkhat.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class HomeSectionOption(val id:String,val title:String,val description:String,val icon:androidx.compose.ui.graphics.vector.ImageVector)
private val homeSectionOptions=listOf(
 HomeSectionOption("balance","موجودی کل حساب‌ها","کارت مجموع موجودی حساب‌های فعال",Icons.Outlined.AccountBalanceWallet),
 HomeSectionOption("chart","نمودار دسته‌بندی هزینه‌ها","نمودار حلقه‌ای دسته‌ها و سهم هرکدام",Icons.Outlined.Category),
 HomeSectionOption("monthly","خلاصه درآمد و هزینه","جمع درآمد و هزینه ماه جاری",Icons.Outlined.Analytics),
 HomeSectionOption("weekly","روند هزینه‌ها","نمودار هزینه‌های هفت روز گذشته",Icons.Outlined.Analytics),
 HomeSectionOption("accounts","حساب‌های من","فهرست حساب‌ها و موجودی هر حساب",Icons.Outlined.AccountBalanceWallet),
 HomeSectionOption("recent","تراکنش‌های اخیر","آخرین فعالیت‌های مالی",Icons.AutoMirrored.Outlined.ReceiptLong),
 HomeSectionOption("sms","پیامک‌های بانکی","پیامک‌های قابل بررسی و ثبت",Icons.Outlined.Sms),
 HomeSectionOption("commitments","مدیریت تعهدات مالی","دکمه‌های دسترسی به اقساط، چک‌ها و بدهی و طلب",Icons.Outlined.CurrencyExchange)
)
@Composable
fun HomeLayoutSettingsScreen(onBack:()->Unit,modifier:Modifier=Modifier){
 val context=LocalContext.current
 val prefs=remember(context){context.getSharedPreferences("chobkhat_preferences",android.content.Context.MODE_PRIVATE)}
 val defaults=homeSectionOptions.map{it.id}
 var order by remember{mutableStateOf((prefs.getString("home_section_order",defaults.joinToString(","))?:defaults.joinToString(",")).split(",").filter{it in defaults}.let{saved->saved+defaults.filter{it !in saved}})}
 var visible by remember{mutableStateOf(prefs.getStringSet("home_visible_sections",defaults.toSet())?.toSet()?:defaults.toSet())}
 fun saveOrder(v:List<String>){order=v;prefs.edit().putString("home_section_order",v.joinToString(",")).apply()}
 fun saveVisible(v:Set<String>){visible=v;prefs.edit().putStringSet("home_visible_sections",v).apply()}
 Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  Row(verticalAlignment=Alignment.CenterVertically){
   IconButton(onClick=onBack){Icon(Icons.AutoMirrored.Outlined.ArrowBack,contentDescription="بازگشت")}
   Column{Text("چیدمان صفحه خانه",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold);Text("بخش‌ها را روشن یا خاموش کن و ترتیبشان را تغییر بده.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
  }
  Text("برای جابه‌جایی هر بخش از پیکان‌ها استفاده کن.",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
  order.forEachIndexed{index,id->
   val item=homeSectionOptions.first{it.id==id}
   Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surface,border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outline)){
    Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
     Icon(item.icon,contentDescription=null,tint=MaterialTheme.colorScheme.primary)
     Column(Modifier.weight(1f)){Text(item.title,style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold);Text(item.description,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
     Column(horizontalAlignment=Alignment.CenterHorizontally){
      TextButton(enabled=index>0,onClick={val n=order.toMutableList();val v=n.removeAt(index);n.add(index-1,v);saveOrder(n)}){Text("بالا")}
      TextButton(enabled=index<order.lastIndex,onClick={val n=order.toMutableList();val v=n.removeAt(index);n.add(index+1,v);saveOrder(n)}){Text("پایین")}
     }
     Switch(checked=id in visible,onCheckedChange={saveVisible(if(it)visible+id else visible-id)})
    }
   }
  }
  TextButton(onClick={saveOrder(defaults);saveVisible(defaults.toSet())},modifier=Modifier.align(Alignment.End)){Text("بازگردانی چیدمان پیش‌فرض")}
 }
}
