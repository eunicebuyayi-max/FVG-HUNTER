package com.fvghunter.app

import android.app.*
import android.content.Intent
import android.os.*
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*
import java.time.ZoneId
import java.time.LocalTime

class HuntingService:Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val scanner by lazy { MarketScanner(BiQuoteProvider()) }
    @Volatile private var running=false
    private val pairs=listOf("XAUUSD","GBPUSD","EURUSD")
    override fun onBind(intent:Intent?)=null
    override fun onCreate(){super.onCreate();createChannels()}
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        when(intent?.action) {
            ACTION_STOP -> stopHunting()
            ACTION_START -> startHunting()
            else -> if(!running) startHunting()
        }
        return START_STICKY
    }
    private fun startHunting() {
        if(running)return
        running=true
        getSharedPreferences("hunter_settings",MODE_PRIVATE).edit().putBoolean("is_hunting",true).apply()
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        startForeground(NOTIFICATION_ID,buildStatusNotification(true,"Starting market checks"))
        scope.launch {
            while(isActive&&running) {
                val started=System.currentTimeMillis()
                val pm=getSystemService(POWER_SERVICE) as PowerManager
                val lock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"FvgHunter:Scan")
                try {
                    lock.acquire(60_000)
                    val prefs=getSharedPreferences("hunter_settings",MODE_PRIVATE)
                    val tf=if(prefs.getString("entry_tf","M5")=="M3")"3m" else "5m"
                    val ifvg=prefs.getBoolean("ifvg",true)
                    val h1=prefs.getBoolean("h1_filter",true)
                    val sessionOnly=prefs.getBoolean("sessions",false)
                    val inSession=isTradingSession()
                    val sleepNow=prefs.getBoolean("sleep",false)&&isSleepTime()
                    val enabled=pairs.filter{prefs.getBoolean("pair_$it",true)}
                    val snapshots=coroutineScope { enabled.map { symbol -> async { symbol to scanner.scan(symbol,tf,h1,ifvg) } }.awaitAll() }
                    var online=0
                    for((symbol,snapshot) in snapshots) {
                        snapshot.quote?.let{online++}
                        sendBroadcast(Intent(ACTION_PAIR).setPackage(packageName)
                            .putExtra("symbol",symbol)
                            .putExtra("price",snapshot.quote?.mid ?: 0.0)
                            .putExtra("status",if(sessionOnly&&!inSession)"OUTSIDE SESSION" else if(sleepNow&&snapshot.signal!=null)"SLEEP MODE" else snapshot.status)
                            .putExtra("h1",snapshot.h1Bias)
                            .putExtra("zone",snapshot.zone?.let{"${it.direction} ${it.kind}"}?:"NONE")
                            .putExtra("bottom",snapshot.zone?.bottom ?: 0.0)
                            .putExtra("top",snapshot.zone?.top ?: 0.0)
                            .putExtra("sweep",snapshot.confirmation.sweep)
                            .putExtra("bos",snapshot.confirmation.bos)
                            .putExtra("retest",snapshot.confirmation.retest))
                        if(!sessionOnly||inSession) snapshot.signal?.let{persistAndAlert(it,!sleepNow)}
                    }
                    val label=if(enabled.isEmpty())"NO PAIRS ENABLED" else "$online/${enabled.size} markets online"
                    val last=SimpleDateFormat("HH:mm",Locale.UK).format(Date())
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID,buildStatusNotification(true,"$label • Last check $last"))
                    sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra("status",if(online>0)"HUNTING" else "DATA OFFLINE").putExtra("last",started))
                } catch(e:Exception) {
                    sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra("status","DATA OFFLINE"))
                } finally { if(lock.isHeld)lock.release() }
                delay((30_000L-(System.currentTimeMillis()-started)).coerceAtLeast(1_000L))
            }
        }
    }
    private suspend fun persistAndAlert(candidate:SignalCandidate,notify:Boolean) {
        val prefs=getSharedPreferences("hunter_signals",MODE_PRIVATE)
        val z=candidate.zone
        val key="${z.symbol}_${z.createdAt}_${z.direction}_${z.kind}"
        if(prefs.getBoolean("sent_$key",false))return
        val last=prefs.getLong("last_${z.symbol}",0L)
        val now=System.currentTimeMillis()
        if(now-last<30*60*1000L)return
        val dao=SignalDatabase.get(this).signals()
        dao.add(SignalEntity(symbol=z.symbol,direction=z.direction.name,kind=z.kind.name,entry=candidate.entry,stop=candidate.stop,target=candidate.target,reason=candidate.reason,time=now))
        prefs.edit().putBoolean("sent_$key",true).putLong("last_${z.symbol}",now).apply()
        if(notify)sendSignalNotification(candidate)
    }
    private fun sendSignalNotification(c:SignalCandidate) {
        val z=c.zone
        val title="FVG HUNTER: ${z.direction} ${z.symbol} ${z.kind}"
        val text="Entry ${fmt(c.entry)} • SL ${fmt(c.stop)} • TP1 ${fmt(c.target)}"
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val soundMode=getSharedPreferences("hunter_settings",MODE_PRIVATE).getString("sound","LOUD")?:"LOUD"
        val channel=when(soundMode){"NORMAL"->SIGNAL_NORMAL_CHANNEL;"VIBRATE"->SIGNAL_VIBRATE_CHANNEL;else->SIGNAL_CHANNEL}
        val n=NotificationCompat.Builder(this,channel)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText("$text\n${c.reason}"))
            .setContentIntent(open).setFullScreenIntent(open,true).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_ALARM)
             .setPriority(NotificationCompat.PRIORITY_MAX)
            .build()
        getSystemService(NotificationManager::class.java).notify((z.symbol+z.createdAt).hashCode(),n)
    }
    private fun isSleepTime():Boolean { val now=java.time.ZonedDateTime.now(ZoneId.of("Africa/Nairobi")).toLocalTime(); return !now.isBefore(LocalTime.of(22,0))||now.isBefore(LocalTime.of(7,0)) }
    private fun isTradingSession():Boolean { val now=java.time.ZonedDateTime.now(ZoneId.of("Africa/Nairobi")).toLocalTime(); val london=!now.isBefore(LocalTime.of(10,0))&&now.isBefore(LocalTime.of(13,0)); val newYork=!now.isBefore(LocalTime.of(16,30))&&now.isBefore(LocalTime.of(20,0)); return london||newYork }
    private fun fmt(v:Double)=String.format(Locale.US,"%.5f",v)
    private fun stopHunting() {
        running=false
        getSharedPreferences("hunter_settings",MODE_PRIVATE).edit().putBoolean("is_hunting",false).apply()
        scope.coroutineContext.cancelChildren()
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID,buildStatusNotification(false,"Tap START to resume"))
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra("status","SLEEPING"))
        stopSelf()
    }
    private fun createChannels() {
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"FVG HUNTER status",NotificationManager.IMPORTANCE_LOW))
        val attrs=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val loud=NotificationChannel(SIGNAL_CHANNEL,"FVG HUNTER loud signals",NotificationManager.IMPORTANCE_HIGH)
        loud.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),attrs);loud.enableVibration(true);loud.vibrationPattern=longArrayOf(0,500,250,700)
        val normal=NotificationChannel(SIGNAL_NORMAL_CHANNEL,"FVG HUNTER normal signals",NotificationManager.IMPORTANCE_HIGH)
        normal.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),attrs);normal.enableVibration(false)
        val vibrate=NotificationChannel(SIGNAL_VIBRATE_CHANNEL,"FVG HUNTER vibration signals",NotificationManager.IMPORTANCE_HIGH)
        vibrate.setSound(null,null);vibrate.enableVibration(true);vibrate.vibrationPattern=longArrayOf(0,500,250,700)
        manager.createNotificationChannel(loud);manager.createNotificationChannel(normal);manager.createNotificationChannel(vibrate)
    }
    private fun buildStatusNotification(on:Boolean,detail:String):Notification {
        val action=if(on)ACTION_STOP else ACTION_START
        val serviceIntent=Intent(this,HuntingService::class.java).setAction(action)
        val pi=if(on) PendingIntent.getService(this,2,serviceIntent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            else PendingIntent.getForegroundService(this,1,serviceIntent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(if(on)"FVG HUNTER IS HUNTING" else "FVG HUNTER IS SLEEPING")
            .setContentText(if(on)"XAUUSD GBPUSD EURUSD M15 • $detail" else "Tap START to begin hunting")
            .setOngoing(on).addAction(0,if(on)"STOP" else "START",pi).build()
    }
    override fun onDestroy(){running=false;scope.cancel();super.onDestroy()}
    companion object {
        const val ACTION_START="com.fvghunter.START";const val ACTION_STOP="com.fvghunter.STOP"
        const val ACTION_STATUS="com.fvghunter.STATUS";const val ACTION_PAIR="com.fvghunter.PAIR"
        const val CHANNEL="fvg_hunter_channel";const val SIGNAL_CHANNEL="fvg_hunter_signals_loud";const val SIGNAL_NORMAL_CHANNEL="fvg_hunter_signals_normal";const val SIGNAL_VIBRATE_CHANNEL="fvg_hunter_signals_vibrate";const val NOTIFICATION_ID=33
    }
}
