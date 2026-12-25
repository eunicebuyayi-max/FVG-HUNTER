package com.fvghunter.app

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private val Gold=Color(0xFFFFD700)
private val Green=Color(0xFF00FF88)
private val Red=Color(0xFFFF3B30)
private val Panel=Color(0xFF151515)

class MainActivity:ComponentActivity() {
    private val prices=mutableStateMapOf<String,Double>()
    private val statuses=mutableStateMapOf<String,String>()
    private val zones=mutableStateMapOf<String,String>()
    private val h1Bias=mutableStateMapOf<String,String>()
    private val ranges=mutableStateMapOf<String,String>()
    private val confirms=mutableStateMapOf<String,EntryConfirm>()
    private var serviceStatus by mutableStateOf("SLEEPING")
    private val receiver=object:BroadcastReceiver() {
        override fun onReceive(context:Context?,intent:Intent?) {
            when(intent?.action) {
                HuntingService.ACTION_STATUS -> serviceStatus=intent.getStringExtra("status")?:"UNKNOWN"
                HuntingService.ACTION_PAIR -> {
                    val s=intent.getStringExtra("symbol")?:return
                    val p=intent.getDoubleExtra("price",0.0)
                    if(p>0)prices[s]=p else prices.remove(s)
                    statuses[s]=intent.getStringExtra("status")?:"WAITING"
                    h1Bias[s]=intent.getStringExtra("h1")?:"FLAT"
                    zones[s]=intent.getStringExtra("zone")?:"NONE"
                    val bottom=intent.getDoubleExtra("bottom",0.0);val top=intent.getDoubleExtra("top",0.0)
                    ranges[s]=if(bottom>0&&top>0)"%.5f – %.5f".format(Locale.US,bottom,top) else "—"
                    confirms[s]=EntryConfirm(intent.getBooleanExtra("sweep",false),intent.getBooleanExtra("bos",false),intent.getBooleanExtra("retest",false))
                }
            }
        }
    }
    private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){}
    private val prefs by lazy { getSharedPreferences("hunter_settings",MODE_PRIVATE) }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        serviceStatus=if(getSharedPreferences("hunter_settings",MODE_PRIVATE).getBoolean("is_hunting",false))"HUNTING" else "SLEEPING"
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        val filter=IntentFilter().apply{addAction(HuntingService.ACTION_STATUS);addAction(HuntingService.ACTION_PAIR)}
        ContextCompat.registerReceiver(this,receiver,filter,ContextCompat.RECEIVER_NOT_EXPORTED)
        setContent{HunterApp()}
    }
    override fun onDestroy(){unregisterReceiver(receiver);super.onDestroy()}
    private fun service(action:String){ContextCompat.startForegroundService(this,Intent(this,HuntingService::class.java).setAction(action))}
    private fun openMt5(){
        val launch=packageManager.getLaunchIntentForPackage("net.metaquotes.metatrader5")
        if(launch!=null)startActivity(launch) else startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.metatrader5.com/en/mobile-trading/android")))
    }
    @Composable fun HunterApp(){
        var tab by remember{mutableStateOf("HUNT")}
        var showGuide by remember{mutableStateOf(!prefs.getBoolean("guide_seen",false))}
        var tf by remember{mutableStateOf(prefs.getString("entry_tf","M5")?:"M5")}
        var inverse by remember{mutableStateOf(prefs.getBoolean("ifvg",true))}
        var h1 by remember{mutableStateOf(prefs.getBoolean("h1_filter",true))}
        var session by remember{mutableStateOf(prefs.getBoolean("sessions",false))}
        var sleep by remember{mutableStateOf(prefs.getBoolean("sleep",false))}
        var sticky by remember{mutableStateOf(prefs.getBoolean("sticky",true))}
        var sound by remember{mutableStateOf(prefs.getString("sound","LOUD")?:"LOUD")}
        var enabled by remember{mutableStateOf(mapOf("XAUUSD" to prefs.getBoolean("pair_XAUUSD",true),"GBPUSD" to prefs.getBoolean("pair_GBPUSD",true),"EURUSD" to prefs.getBoolean("pair_EURUSD",true)))}
        val dao=remember{SignalDatabase.get(this).signals()}
        var signals by remember{mutableStateOf(emptyList<SignalEntity>())}
        val scope=rememberCoroutineScope()
        LaunchedEffect(tab){if(tab=="SIGNALS")signals=dao.all()}
        fun save(key:String,value:Boolean){prefs.edit().putBoolean(key,value).apply()}
        MaterialTheme(colorScheme=darkColorScheme(primary=Gold,background=Color.Black,surface=Panel)){
            Column(Modifier.fillMaxSize().background(Color.Black).padding(12.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Image(painter=painterResource(R.drawable.ic_fvg_hunter),contentDescription="FVG HUNTER target logo",modifier=Modifier.size(48.dp))
                    Spacer(Modifier.width(10.dp))
                    Column { Text("FVG HUNTER",color=Gold,fontSize=24.sp,fontWeight=FontWeight.Black);Text("ZONE. CONFIRM. STRIKE.",color=Color.White,fontSize=9.sp,letterSpacing=2.sp) }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.weight(1f)) {
                when(tab){
                    "HUNT"->{
                        Column(Modifier.fillMaxSize()) {
                        Button(onClick={val start=serviceStatus!="HUNTING";service(if(start)HuntingService.ACTION_START else HuntingService.ACTION_STOP);serviceStatus=if(start)"HUNTING" else "SLEEPING"},modifier=Modifier.fillMaxWidth().height(56.dp),colors=ButtonDefaults.buttonColors(containerColor=if(serviceStatus=="HUNTING")Red else Gold)){
                            Text(if(serviceStatus=="HUNTING")"STOP HUNTING" else "START HUNTING",color=Color.Black,fontWeight=FontWeight.Black,fontSize=17.sp)
                        }
                        Text("STATUS: $serviceStatus",color=if(serviceStatus=="HUNTING")Green else Gold,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=8.dp))
                        Text("M15 ZONES • $tf ENTRY • 30-SECOND CHECKS",color=Color.LightGray,fontSize=10.sp)
                        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(bottom=8.dp)){
                            items(listOf("XAUUSD","GBPUSD","EURUSD")){symbol->
                                Card(Modifier.fillMaxWidth().padding(vertical=5.dp),colors=CardDefaults.cardColors(containerColor=Panel),border=BorderStroke(1.dp,Gold)){
                                    Column(Modifier.padding(12.dp)){
                                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(symbol,color=Gold,fontWeight=FontWeight.Bold,fontSize=16.sp);Text(statuses[symbol]?: "WAITING",color=if(statuses[symbol]=="SIGNAL")Green else Gold,fontSize=11.sp,fontWeight=FontWeight.Bold)}
                                        Text(prices[symbol]?.let{"%.5f".format(Locale.US,it)}?:"DATA OFFLINE",color=Color.White,fontSize=22.sp,fontWeight=FontWeight.SemiBold)
                                        Text("H1: ${h1Bias[symbol]?: "FLAT"}   •   Zone: ${zones[symbol]?: "NONE"}",color=Color.White,fontSize=12.sp)
                                        Text("Range: ${ranges[symbol]?: "—"}",color=Color.LightGray,fontSize=11.sp)
                                        val c=confirms[symbol]?:EntryConfirm()
                                        Text("Sweep ${if(c.sweep)"●" else "○"}    BOS ${if(c.bos)"●" else "○"}    Retest ${if(c.retest)"●" else "○"}",color=Gold,fontSize=11.sp)
                                    }
                                }
                            }
                        }
                        }
                    }
                    "SIGNALS"->{
                        Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("SIGNAL HISTORY",color=Gold,fontWeight=FontWeight.Bold);TextButton(onClick={scope.launch{signals=dao.all()}}){Text("REFRESH",color=Gold)}}
                        if(signals.isEmpty())Text("No confirmed signals yet. The app does not invent alerts.",color=Color.LightGray,modifier=Modifier.padding(top=20.dp))
                        LazyColumn(Modifier.weight(1f)){
                            items(signals,key={it.id}){s->
                                Card(Modifier.fillMaxWidth().padding(vertical=5.dp),colors=CardDefaults.cardColors(containerColor=Panel),border=BorderStroke(1.dp,if(s.direction=="BUY")Green else Red)){
                                    Column(Modifier.padding(12.dp)){
                                        Text("${s.direction} ${s.symbol} ${s.kind}",color=if(s.direction=="BUY")Green else Red,fontWeight=FontWeight.Bold,fontSize=16.sp)
                                        Text(SimpleDateFormat("dd MMM HH:mm",Locale.UK).format(Date(s.time)),color=Gold,fontSize=11.sp)
                                        Text("Entry ${s.entry} • SL ${s.stop} • TP1 ${s.target}",color=Color.White,fontSize=12.sp)
                                        Text(s.reason,color=Color.LightGray,fontSize=11.sp)
                                        Row { TextButton(onClick={openMt5()}){Text("OPEN MT5",color=Gold)};TextButton(onClick={scope.launch{dao.delete(s.id);signals=dao.all()}}){Text("DISMISS",color=Gold)} }
                                    }
                                }
                            }
                        }
                        }
                    }
                    else->{
                        LazyColumn(Modifier.fillMaxSize()){
                            item{Text("HUNT SETTINGS",color=Gold,fontWeight=FontWeight.Bold,fontSize=17.sp)}
                            item{Row(verticalAlignment=Alignment.CenterVertically){Text("Entry timeframe",color=Color.White,modifier=Modifier.weight(1f));listOf("M5","M3").forEach{FilterChip(selected=tf==it,onClick={tf=it;prefs.edit().putString("entry_tf",it).apply()},label={Text(it)})}}}
                            items(listOf("XAUUSD","GBPUSD","EURUSD")){s->SettingSwitch(s,enabled[s]==true){v->enabled=enabled.toMutableMap().also{it[s]=v};save("pair_$s",v)}}
                            item{SettingSwitch("Inverse FVG",inverse){inverse=it;save("ifvg",it)}}
                            item{SettingSwitch("H1 direction filter",h1){h1=it;save("h1_filter",it)}}
                            item{SettingSwitch("London + New York only",session){session=it;save("sessions",it)}}
                            item{SettingSwitch("Sleep 22:00–07:00",sleep){sleep=it;save("sleep",it)}}
                            item{SettingSwitch("Sticky notification (Android required)",sticky){sticky=true;save("sticky",true)}}
                            item{Text("Sound mode",color=Color.White);Row{listOf("LOUD","NORMAL","VIBRATE").forEach{FilterChip(selected=sound==it,onClick={sound=it;prefs.edit().putString("sound",it).apply()},label={Text(it,fontSize=10.sp)})}}}
                            item{Text("For background reliability: Android Settings → Apps → FVG HUNTER → Battery → Unrestricted. Allow notifications and background activity.",color=Color.LightGray,fontSize=11.sp,modifier=Modifier.padding(top=12.dp))}
                            item{Text("Sleep mode suppresses signal alerts from 22:00–07:00 when enabled. Android requires an ongoing notification while hunting, so the status notification cannot be disabled.",color=Red,fontSize=10.sp,modifier=Modifier.padding(top=8.dp))}
                        }
                    }
                }
                }
                Row(Modifier.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    listOf("HUNT","SIGNALS","SETTINGS").forEach{item->Button(onClick={tab=item},modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=if(tab==item)Gold else Color.DarkGray,contentColor=Color.Black),contentPadding=PaddingValues(horizontal=4.dp,vertical=10.dp)){Text(item,fontSize=10.sp,fontWeight=FontWeight.Bold)}}
                }
            }
            if(showGuide) AlertDialog(onDismissRequest={showGuide=false},containerColor=Panel,title={Text("KEEP HUNTING ACTIVE",color=Gold)},text={Text("Allow notifications. For longer background operation, open Android Settings → Apps → FVG HUNTER → Battery → Unrestricted, and allow background activity. Android may still manage background services.",color=Color.White)},confirmButton={TextButton(onClick={showGuide=false;prefs.edit().putBoolean("guide_seen",true).apply()}){Text("GOT IT",color=Gold)}})
        }
    }
    @Composable private fun SettingSwitch(label:String,value:Boolean,onChange:(Boolean)->Unit){
        Row(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){Text(label,color=Color.White,modifier=Modifier.weight(1f),fontSize=13.sp);Switch(checked=value,onCheckedChange=onChange)}
    }
}
