package com.fvghunter.app

data class PairSnapshot(
    val symbol:String,
    val quote:MarketQuote?,
    val zone:Zone?,
    val status:String,
    val confirmation:EntryConfirm=EntryConfirm(),
    val signal:SignalCandidate?=null,
    val error:String?=null
)

class MarketScanner(private val provider:BiQuoteProvider) {
    suspend fun scan(symbol:String,entryTf:String="5m",h1Filter:Boolean=true,ifvgEnabled:Boolean=true):PairSnapshot {
        return try {
            val quote=provider.quote(symbol)
            if(quote.marketClosed) return PairSnapshot(symbol,quote,null,"MARKET CLOSED")
            val m15=provider.candles(symbol,"15m",192)
            val h1=provider.candles(symbol,"1h",72)
            val entry=when(entryTf){"3m"->provider.m3(symbol);"5m"->provider.candles(symbol,"5m",288);else->error("Unsupported entry timeframe")}
            if(m15.size<30||h1.size<3||entry.size<8) return PairSnapshot(symbol,quote,null,"WAITING",error="Not enough closed candles")
            val rangeHigh=m15.takeLast(40).maxOf{it.high}
            val rangeLow=m15.takeLast(40).minOf{it.low}
            val midpoint=(rangeHigh+rangeLow)/2.0
            val h1Direction=when { h1.last().close>h1[h1.lastIndex-1].close->Direction.BUY; h1.last().close<h1[h1.lastIndex-1].close->Direction.SELL; else->null }
            val recentLow=m15.dropLast(3).takeLast(12).minOf{it.low}
            val recentHigh=m15.dropLast(3).takeLast(12).maxOf{it.high}
            val sweptLow=m15.takeLast(3).any{it.low<recentLow&&it.close>recentLow}
            val sweptHigh=m15.takeLast(3).any{it.high>recentHigh&&it.close<recentHigh}
            val zones=FvgEngine.detectFvgs(symbol,m15).filter { z ->
                FvgEngine.isFresh(z,System.currentTimeMillis()/1000) &&
                if(z.direction==Direction.BUY) z.top<=midpoint&&sweptLow else z.bottom>=midpoint&&sweptHigh
            }.filter { !h1Filter||h1Direction==null||it.direction==h1Direction }.takeLast(2)
            var selected:Zone?=null
            if(ifvgEnabled) {
                selected=zones.asReversed().firstNotNullOfOrNull { FvgEngine.detectInverse(it,m15) }
            }
            if(selected==null) selected=zones.lastOrNull()
            if(selected==null) return PairSnapshot(symbol,quote,null,"WAITING")
            val inside=FvgEngine.isInside(quote.mid,selected)
            if(!inside) return PairSnapshot(symbol,quote,selected,"WAITING")
            val confirm=if(selected.kind==ZoneKind.IFVG) FvgEngine.inverseConfirmation(entry,selected) else FvgEngine.normalConfirmation(entry,selected)
            val candidate=FvgEngine.candidate(selected,quote.mid,entry)
            val status=if(candidate!=null)"SIGNAL" else if(confirm.count>0)"ENTRY FORMING" else "IN ZONE"
            PairSnapshot(symbol,quote,selected,status,confirm,candidate)
        } catch(e:Exception) {
            PairSnapshot(symbol,null,null,if(e.message?.contains("HTTP 404")==true)"MARKET CLOSED" else "DATA OFFLINE",error=e.message)
        }
    }
}
