package com.fvghunter.app

import kotlin.math.abs

data class Candle(val time:Long,val open:Double,val high:Double,val low:Double,val close:Double)
enum class Direction { BUY, SELL }
enum class ZoneKind { FVG, IFVG }
data class Zone(val symbol:String,val direction:Direction,val kind:ZoneKind,val bottom:Double,val top:Double,val createdAt:Long)
data class EntryConfirm(val sweep:Boolean=false,val bos:Boolean=false,val retest:Boolean=false) {
    val count get()=listOf(sweep,bos,retest).count{it}
}
data class SignalCandidate(val zone:Zone,val entry:Double,val stop:Double,val target:Double,val confirmation:EntryConfirm,val reason:String)

object FvgEngine {
    private const val MAX_AGE_SECONDS=24*60*60L
    fun detectFvgs(symbol:String,candles:List<Candle>):List<Zone> {
        if(candles.size<3)return emptyList()
        val out=mutableListOf<Zone>()
        for(i in 2 until candles.size) {
            val a=candles[i-2];val b=candles[i-1];val c=candles[i]
            val body=abs(b.close-b.open);val range=(b.high-b.low).coerceAtLeast(0.0)
            if(range<=0)continue
            if(c.low>a.high&&b.close>b.open&&body/range>=0.60)
                out+=Zone(symbol,Direction.BUY,ZoneKind.FVG,a.high,c.low,c.time)
            if(c.high<a.low&&b.close<b.open&&body/range>=0.60)
                out+=Zone(symbol,Direction.SELL,ZoneKind.FVG,c.high,a.low,c.time)
        }
        return out
    }
    fun detectInverse(zone:Zone,candles:List<Candle>):Zone? {
        if(zone.kind!=ZoneKind.FVG||candles.isEmpty())return null
        val after=candles.filter { it.time>zone.createdAt }
        val flipIndex=after.indexOfFirst { candle ->
            if(zone.direction==Direction.SELL) candle.close>zone.top else candle.close<zone.bottom
        }
        if(flipIndex<0)return null
        val flippedDirection=if(zone.direction==Direction.SELL)Direction.BUY else Direction.SELL
        val invalidated=after.drop(flipIndex+1).any { candle ->
            if(flippedDirection==Direction.BUY) candle.close<zone.bottom else candle.close>zone.top
        }
        return if(invalidated)null else zone.copy(direction=flippedDirection,kind=ZoneKind.IFVG)
    }
    fun isFresh(zone:Zone,nowSeconds:Long)=nowSeconds>=zone.createdAt&&nowSeconds-zone.createdAt<=MAX_AGE_SECONDS
    fun isInside(price:Double,zone:Zone)=price in zone.bottom..zone.top
    fun midpoint(candles:List<Candle>):Double? {
        if(candles.isEmpty())return null
        return (candles.maxOf{it.high}+candles.minOf{it.low})/2.0
    }
    fun sweptLow(candles:List<Candle>,zone:Zone):Boolean {
        if(zone.direction!=Direction.BUY||candles.size<3)return false
        val recent=candles.takeLast(3);val prior=candles.dropLast(3).takeLast(8)
        return prior.isNotEmpty()&&recent.any{it.low<prior.minOf{p->p.low}&&it.close>prior.minOf{p->p.low}&&isInside(it.close,zone)}
    }
    fun sweptHigh(candles:List<Candle>,zone:Zone):Boolean {
        if(zone.direction!=Direction.SELL||candles.size<3)return false
        val recent=candles.takeLast(3);val prior=candles.dropLast(3).takeLast(8)
        return prior.isNotEmpty()&&recent.any{it.high>prior.maxOf{p->p.high}&&it.close<prior.maxOf{p->p.high}&&isInside(it.close,zone)}
    }
    fun bos(candles:List<Candle>,direction:Direction):Boolean {
        if(candles.size<6)return false
        val prior=candles.dropLast(1).takeLast(5);val last=candles.last()
        val range=last.high-last.low
        if(range<=0||abs(last.close-last.open)/range<0.60)return false
        return if(direction==Direction.BUY) last.close>prior.maxOf{it.high}&&last.close>last.open
            else last.close<prior.minOf{it.low}&&last.close<last.open
    }
    fun smallFvgRetest(candles:List<Candle>,bigZone:Zone):Boolean =
        detectFvgs(bigZone.symbol,candles).any{it.direction==bigZone.direction&&it.bottom>=bigZone.bottom&&it.top<=bigZone.top&&isInside(candles.last().close,bigZone)}
    fun normalConfirmation(candles:List<Candle>,zone:Zone):EntryConfirm {
        val sweep=if(zone.direction==Direction.BUY)sweptLow(candles,zone) else sweptHigh(candles,zone)
        return EntryConfirm(sweep,bos(candles,zone.direction),smallFvgRetest(candles,zone))
    }
    fun inverseConfirmation(candles:List<Candle>,zone:Zone):EntryConfirm {
        val c=normalConfirmation(candles,zone)
        return EntryConfirm(c.sweep,c.bos,c.retest)
    }
    fun normalConfirmed(c:EntryConfirm)=c.count>=2
    fun inverseConfirmed(c:EntryConfirm)=c.count>=1
    fun candidate(zone:Zone,price:Double,entryCandles:List<Candle>,riskReward:Double=2.0):SignalCandidate? {
        if(!isInside(price,zone))return null
        val confirmation=if(zone.kind==ZoneKind.IFVG)inverseConfirmation(entryCandles,zone) else normalConfirmation(entryCandles,zone)
        if(if(zone.kind==ZoneKind.IFVG) !inverseConfirmed(confirmation) else !normalConfirmed(confirmation))return null
        val pad=(zone.top-zone.bottom)*0.10
        val stop=if(zone.direction==Direction.BUY)zone.bottom-pad else zone.top+pad
        val risk=abs(price-stop)
        if(risk<=0)return null
        val target=if(zone.direction==Direction.BUY)price+risk*riskReward else price-risk*riskReward
        return SignalCandidate(zone,price,stop,target,confirmation,"M15 ${zone.direction} ${zone.kind}; entry confirmation sweep=${confirmation.sweep}, BOS=${confirmation.bos}, retest=${confirmation.retest}")
    }
}
