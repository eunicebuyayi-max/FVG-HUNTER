package com.fvghunter.app
import org.junit.Assert.*
import org.junit.Test
class FvgEngineTest {
 @Test fun bullishFvg(){val c=listOf(Candle(1,10.0,11.0,9.0,10.0),Candle(2,10.2,13.0,10.1,12.8),Candle(3,12.0,13.0,11.5,12.5));assertEquals(Direction.BUY,FvgEngine.detectFvgs("XAUUSD",c).single().direction)}
 @Test fun bearishFvg(){val c=listOf(Candle(1,12.0,13.0,11.0,12.0),Candle(2,11.8,11.9,9.0,9.2),Candle(3,10.0,10.5,9.0,9.5));assertEquals(Direction.SELL,FvgEngine.detectFvgs("XAUUSD",c).single().direction)}
 @Test fun buyIfvg(){val z=Zone("GBPUSD",Direction.SELL,ZoneKind.FVG,1.20,1.21,1);assertEquals(Direction.BUY,FvgEngine.detectInverse(z,listOf(Candle(2,1.21,1.23,1.20,1.22)))?.direction)}
 @Test fun sellIfvg(){val z=Zone("XAUUSD",Direction.BUY,ZoneKind.FVG,2600.0,2610.0,1);assertEquals(Direction.SELL,FvgEngine.detectInverse(z,listOf(Candle(2,2601.0,2605.0,2590.0,2595.0)))?.direction)}
 @Test fun confirmation(){assertTrue(FvgEngine.normalConfirmed(EntryConfirm(true,true,false)));assertFalse(FvgEngine.normalConfirmed(EntryConfirm(true,false,false)))}
 @Test fun inverseNeedsCloseBeyondZone(){val z=Zone("XAUUSD",Direction.BUY,ZoneKind.FVG,2600.0,2610.0,1);val wickOnly=listOf(Candle(2,2605.0,2615.0,2601.0,2608.0));assertNull(FvgEngine.detectInverse(z,wickOnly))}
 @Test fun zonesExpireAfter24Hours(){val z=Zone("XAUUSD",Direction.BUY,ZoneKind.FVG,2600.0,2610.0,100);assertTrue(FvgEngine.isFresh(z,100+86400));assertFalse(FvgEngine.isFresh(z,100+86401))}
 @Test fun inverseStaysFlippedOnRetestClose(){val z=Zone("GBPUSD",Direction.SELL,ZoneKind.FVG,1.20,1.21,1);val bars=listOf(Candle(2,1.21,1.23,1.20,1.22),Candle(3,1.22,1.225,1.205,1.208));assertEquals(ZoneKind.IFVG,FvgEngine.detectInverse(z,bars)?.kind);assertEquals(Direction.BUY,FvgEngine.detectInverse(z,bars)?.direction)}
 @Test fun inverseInvalidatesOnCloseBackThrough(){val z=Zone("GBPUSD",Direction.SELL,ZoneKind.FVG,1.20,1.21,1);val bars=listOf(Candle(2,1.21,1.23,1.20,1.22),Candle(3,1.205,1.21,1.19,1.195));assertNull(FvgEngine.detectInverse(z,bars))}
}
