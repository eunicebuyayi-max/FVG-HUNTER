package com.fvghunter.app

data class Candle(val time:Long,val open:Double,val high:Double,val low:Double,val close:Double)
enum class Direction { BUY, SELL }
enum class ZoneKind { FVG, IFVG }
data class Zone(val symbol:String,val direction:Direction,val kind:ZoneKind,val bottom:Double,val top:Double,val createdAt:Long)
data class EntryConfirm(val sweep:Boolean=false,val bos:Boolean=false,val retest:Boolean=false) { val count get()=listOf(sweep,bos,retest).count{it} }
object FvgEngine {
 fun detectFvgs(symbol:String,candles:List<Candle>):List<Zone> { if(candles.size<3)return emptyList(); val out=mutableListOf<Zone>(); for(i in 2 until candles.size){ val a=candles[i-2]; val b=candles[i-1]; val c=candles[i]; val body=kotlin.math.abs(b.close-b.open); val range=(b.high-b.low).coerceAtLeast(0.0); if(c.low>a.high && b.close>b.open && body>=range*0.5) out+=Zone(symbol,Direction.BUY,ZoneKind.FVG,a.high,c.low,c.time); if(c.high<a.low && b.close<b.open && body>=range*0.5) out+=Zone(symbol,Direction.SELL,ZoneKind.FVG,c.high,a.low,c.time) }; return out }
 fun detectInverse(zone:Zone,candles:List<Candle>):Zone? { if(zone.kind!=ZoneKind.FVG||candles.isEmpty())return null; val close=candles.last().close; return when { zone.direction==Direction.SELL && close>zone.top -> zone.copy(direction=Direction.BUY,kind=ZoneKind.IFVG); zone.direction==Direction.BUY && close<zone.bottom -> zone.copy(direction=Direction.SELL,kind=ZoneKind.IFVG); else -> null } }
 fun isInside(price:Double,zone:Zone)=price in zone.bottom..zone.top
 fun normalConfirmed(c:EntryConfirm)=c.count>=2
 fun inverseConfirmed(c:EntryConfirm)=c.count>=1
}
