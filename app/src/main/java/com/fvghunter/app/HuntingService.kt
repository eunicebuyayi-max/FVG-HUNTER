package com.fvghunter.app
import android.app.*
import android.content.Intent
import android.os.*
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
class HuntingService:Service(){ private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO); private val client=OkHttpClient.Builder().callTimeout(12,TimeUnit.SECONDS).build(); @Volatile private var running=false; private val pairs=listOf("XAUUSD","GBPUSD","EURUSD")
 override fun onBind(i:Intent?)=null
 override fun onStartCommand(i:Intent?,f:Int,id:Int):Int { when(i?.action){ACTION_STOP->stopHunting();ACTION_START->startHunting();else->if(!running)startHunting()}; return START_STICKY }
 private fun startHunting(){if(running)return;running=true;createChannel();startForeground(33,notification(true));scope.launch{while(isActive&&running){val lock=(getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"FvgHunter:Scan");try{lock.acquire(15000);pairs.forEach{checkQuote(it)};sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra("status","HUNTING"))}catch(e:Exception){sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra("status","DATA OFFLINE"))}finally{if(lock.isHeld)lock.release()};delay(30000)}}}
 private fun checkQuote(s:String){val req=Request.Builder().url("https://biquote.io/api/"+s).build();client.newCall(req).execute().use{r->if(!r.isSuccessful)error("HTTP");val j=JSONObject(r.body?.string()?:error("empty"));val q=j.optJSONObject("quote")?:j;val bid=q.optDouble("bid",Double.NaN);val ask=q.optDouble("ask",Double.NaN);val stamp=q.optLong("timestamp",0);if(!bid.isFinite()||!ask.isFinite()||bid<=0||ask<bid)error("invalid quote");if(stamp>0){val sec=if(stamp>10000000000L)System.currentTimeMillis()/1000-stamp/1000 else System.currentTimeMillis()/1000-stamp;if(sec !in 0..120)error("stale")};sendBroadcast(Intent(ACTION_PRICE).setPackage(packageName).putExtra("symbol",s).putExtra("price",(bid+ask)/2))}}
 private fun stopHunting(){running=false;scope.coroutineContext.cancelChildren();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra("status","SLEEPING"))}
 private fun createChannel(){getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL,"FVG HUNTER",NotificationManager.IMPORTANCE_LOW))}
 private fun notification(on:Boolean):Notification{val action=if(on)ACTION_STOP else ACTION_START;val pi=PendingIntent.getService(this,if(on)2 else 1,Intent(this,HuntingService::class.java).setAction(action),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE);return NotificationCompat.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle(if(on)"FVG HUNTER IS HUNTING" else "FVG HUNTER IS SLEEPING").setContentText(if(on)"XAUUSD GBPUSD EURUSD M15 • check every 30 seconds" else "Tap START to hunt").setOngoing(on).addAction(0,if(on)"STOP" else "START",pi).build()}
 override fun onDestroy(){running=false;scope.cancel();super.onDestroy()}
 companion object{const val ACTION_START="com.fvghunter.START";const val ACTION_STOP="com.fvghunter.STOP";const val ACTION_STATUS="com.fvghunter.STATUS";const val ACTION_PRICE="com.fvghunter.PRICE";const val CHANNEL="fvg_hunter_channel"} }
