package com.fvghunter.app

import kotlinx.coroutines.*

data class PairSnapshot(
    val symbol:String,
    val quote:MarketQuote?,
    val zone:Zone?,
    val status:String,
    val confirmation:EntryConfirm=EntryConfirm(),
    val signal:SignalCandidate?=null,
    val error:String?=null,
    val h1Bias:String="FLAT"
)

class MarketScanner(private val provider:BiQuoteProvider) {
    suspend fun scan(symbol:String,entryTf:String="5m",h1Filter:Boolean=true,ifvgEnabled:Boolean=true):PairSnapshot {
        return try {
            val quote=provider.quote(symbol)
            if(quote.marketClosed)return PairSnapshot(symbol,quote,null,"MARKET CLOSED")
            val q=coroutineScope {
                val m15Task=async(Dispatchers.IO){provider.candles(symbol,"15m",192)}
                val h1Task=async(Dispatchers.IO){provider.candles(symbol,"1h",72)}
                val entryTask=async(Dispatchers.IO){if(entryTf=="3m")provider.m3(symbol) else if(entryTf=="5m")provider.candles(symbol,"5m",288) else error("Unsupported entry timeframe")}
                Triple(m15Task.await(),h1Task.await(),entryTask.await())
            }
            val m15=q.first;val h1=q.second;val entry=q.third
            val now=System.currentTimeMillis()/1000
            val entryAge=if(entryTf=="3m")180L else 300L
            require(m15.isNotEmpty()&&now-m15.last().time<=31*60){"Stale M15 candles"}
            require(h1.isNotEmpty()&&now-h1.last().time<=2*60*60+60){"Stale H1 candles"}
            require(entry.isNotEmpty()&&now-entry.last().time<=entryAge*2+60){"Stale entry candles"}
            val h1Direction=if(h1.size>=2) when { h1.last().close>h1[h1.lastIndex-1].close->Direction.BUY; h1.last().close<h1[h1.lastIndex-1].close->Direction.SELL; else->null } else null
            if(m15.size<30||h1.size<3||entry.size<8) return PairSnapshot(symbol,quote,null,"WAITING",error="Not enough closed candles",h1Bias=h1Direction?.name?:"FLAT")
            val lastClose=m15.last().close
            val maxMove=if(symbol=="XAUUSD")0.03 else 0.01
            require(kotlin.math.abs(quote.mid-lastClose)/lastClose<=maxMove){"Quote spike rejected"}
            val zones=FvgEngine.detectFvgs(symbol,m15).filter { z ->
                if(!FvgEngine.isFresh(z,System.currentTimeMillis()/1000)) return@filter false
                val index=m15.indexOfFirst { it.time==z.createdAt }
                if(index<3)return@filter false
                val prior=m15.subList((index-12).coerceAtLeast(0),(index-2).coerceAtLeast(1))
                val sweepBars=m15.subList((index-2).coerceAtLeast(0),index+1)
                if(prior.isEmpty())return@filter false
                val sweptLow=sweepBars.any{it.low<prior.minOf{p->p.low}&&it.close>prior.minOf{p->p.low}}
                val sweptHigh=sweepBars.any{it.high>prior.maxOf{p->p.high}&&it.close<prior.maxOf{p->p.high}}
                val range=m15.subList((index-40).coerceAtLeast(0),index+1)
                val midpoint=(range.maxOf{it.high}+range.minOf{it.low})/2.0
                if(z.direction==Direction.BUY) z.top<=midpoint&&sweptLow else z.bottom>=midpoint&&sweptHigh
            }.filter { !h1Filter||h1Direction==null||it.direction==h1Direction }.takeLast(2)
            val activeZones=zones.mapNotNull { zone ->
                val flipped=FvgEngine.detectInverse(zone,m15)
                when { flipped!=null&&ifvgEnabled->flipped;flipped!=null&&!ifvgEnabled->null;else->zone }
            }
            val selected=activeZones.lastOrNull()
            if(selected==null) return PairSnapshot(symbol,quote,null,"WAITING",h1Bias=h1Direction?.name?:"FLAT")
            val inside=FvgEngine.isInside(quote.mid,selected)
            if(!inside) return PairSnapshot(symbol,quote,selected,"WAITING",h1Bias=h1Direction?.name?:"FLAT")
            val confirm=if(selected.kind==ZoneKind.IFVG) FvgEngine.inverseConfirmation(entry,selected) else FvgEngine.normalConfirmation(entry,selected)
            val candidate=FvgEngine.candidate(selected,quote.mid,entry)
            val status=if(candidate!=null)"SIGNAL" else if(confirm.count>0)"ENTRY FORMING" else "IN ZONE"
            PairSnapshot(symbol,quote,selected,status,confirm,candidate,h1Bias=h1Direction?.name?:"FLAT")
        } catch(e:Exception) {
            PairSnapshot(symbol,null,null,if(e.message?.contains("HTTP 404")==true)"MARKET CLOSED" else "DATA OFFLINE",error=e.message)
        }
    }
}
