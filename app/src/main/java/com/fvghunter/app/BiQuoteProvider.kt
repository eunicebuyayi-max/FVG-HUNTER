package com.fvghunter.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.TimeUnit

data class MarketQuote(val symbol:String,val bid:Double,val ask:Double,val mid:Double,val timestamp:Long,val marketClosed:Boolean)
class BiQuoteProvider {
    private val http=OkHttpClient.Builder().callTimeout(15,TimeUnit.SECONDS).build()
    private fun get(url:String)=http.newCall(Request.Builder().url(url).build()).execute().use { r ->
        check(r.isSuccessful) { "BiQuote HTTP ${r.code}" }
        JSONObject(r.body?.string() ?: error("Empty BiQuote response"))
    }
    suspend fun quote(symbol:String):MarketQuote=withContext(Dispatchers.IO) {
        val j=get("https://biquote.io/api/$symbol")
        val bid=j.optDouble("bid",Double.NaN); val ask=j.optDouble("ask",Double.NaN)
        val mid=j.optDouble("mid",Double.NaN)
        val stamp=j.optString("timestamp","")
        val epoch=runCatching { Instant.parse(stamp).epochSecond }.getOrDefault(0L)
        val closed=j.optString("marketState","").equals("closed",true)
        require(bid.isFinite()&&ask.isFinite()&&mid.isFinite()&&bid>0&&ask>=bid&&mid>0) { "Invalid quote" }
        if(!closed) require(epoch>0 && kotlin.math.abs(System.currentTimeMillis()/1000-epoch)<=120) { "Stale quote" }
        MarketQuote(symbol,bid,ask,mid,epoch,closed)
    }
    suspend fun candles(symbol:String,interval:String,limit:Int=200):List<Candle> = withContext(Dispatchers.IO) {
        require(interval in setOf("1m","5m","15m","1h"))
        val j=get("https://biquote.io/api/$symbol/ohlc?interval=$interval&limit=$limit")
        val arr=j.optJSONArray("bars") ?: error("BiQuote bars missing")
        buildList {
            for(i in 0 until arr.length()) {
                val b=arr.getJSONObject(i)
                if(b.optBoolean("isOpen",false)) continue
                val time=runCatching { Instant.parse(b.getString("openTime")).epochSecond }.getOrDefault(0L)
                val o=b.optDouble("open",Double.NaN);val h=b.optDouble("high",Double.NaN)
                val l=b.optDouble("low",Double.NaN);val c=b.optDouble("close",Double.NaN)
                if(time>0&&o.isFinite()&&h.isFinite()&&l.isFinite()&&c.isFinite()&&h>=l&&h>=maxOf(o,c)&&l<=minOf(o,c))
                    add(Candle(time,o,h,l,c))
            }
        }.sortedBy { it.time }
    }
    suspend fun m3(symbol:String):List<Candle> {
        val one=candles(symbol,"1m",600)
        return one.groupBy { it.time/180 }.toSortedMap().values.mapNotNull { group ->
            if(group.size!=3) return@mapNotNull null
            Candle(group.first().time,group.first().open,group.maxOf{it.high},group.minOf{it.low},group.last().close)
        }
    }
}
