# FVG HUNTER
**Zone. Confirm. Strike.**

Android signal app for XAUUSD, GBPUSD and EURUSD. Manual MT5 execution only. The app never places trades.

## Build and install
- Push to `main`, or open **Actions → Android APK → Run workflow**.
- Download the `FVG-HUNTER-APK` artifact and install `app-debug.apk`.
- Grant notification permission.
- For longer background operation, open Android **Settings → Apps → FVG HUNTER → Battery → Unrestricted** and allow background activity.

## Data provider
BiQuote is used without an API key:
- Quotes: `GET https://biquote.io/api/{SYMBOL}`
- Candles: `GET https://biquote.io/api/{SYMBOL}/ohlc?interval=15m&limit=192`
- M5 and H1 candles use their respective intervals.
- M3 is aggregated from three completed M1 candles because the provider's documented OHLC intervals do not include M3.
- Forming candles are discarded. Quote timestamps must be within 120 seconds while the market is open. Invalid quotes, stale candles and abnormal price gaps are rejected. Closed-market responses are shown as MARKET CLOSED.

Provider documentation: https://api.biquote.io/docs/

## Implemented
- Kotlin + Jetpack Compose, Room signal history and a foreground service started only by the user.
- START/STOP actions in the app and persistent status notification; after STOP, a sleeping notification offers START.
- Concurrent scans of enabled symbols on a 30-second target cycle; partial wake lock is bounded to each scan and released afterward.
- M15 three-candle FVG detection with a strong middle candle, creation-time liquidity sweep and premium/discount checks, H1 directional filter, two active zones, and 24-hour age limit.
- IFVG requires an actual M15 close through the original zone. A later close back through invalidates the flip. Retest plus one entry confirmation is required.
- Normal FVG entry requires at least two of sweep, strong-body BOS, and small-FVG retest. Entry timeframe is M5 or locally aggregated M3.
- Duplicate-zone suppression, 30-minute per-pair cooldown, Room history, BUY/SELL notifications, sound modes and Nairobi session filter.
- Quiet hours (22:00–07:00 EAT) suppress alerts while still saving qualifying signals.
- Black/gold recreated target launcher icon and first-launch battery/notification guide.

## Important limitations
This is an initial live-scanner implementation, not a proven trading system. Premium/discount uses the recent M15 range midpoint; H1 bias is a simple last-closed-candle direction check; liquidity sweep and small-FVG retest are rule-based approximations. QML is not implemented. TP1 is calculated at 2R, not selected from a verified liquidity pool. No performance or accuracy is claimed. Validate on demo data before relying on alerts.

Android may still restrict or terminate background services depending on OS version and device manufacturer. START_STICKY requests restart after a system kill but cannot guarantee uninterrupted 24/7 operation. The service uses Android's special-use foreground-service type because scanning is explicitly user-started; platform policy and full-screen alert permission can still limit behavior. No boot receiver is included, so hunting does not start after phone restart. Android requires an ongoing notification while a foreground service is active; the notification cannot be disabled during hunting.

The supplied logo artwork is represented by a matching vector target launcher icon and a compact in-app mark; the exact attached raster artwork is not bundled in this repository yet.

## Tests
Unit tests cover bullish FVG, bearish FVG, BUY IFVG, SELL IFVG, wick-only non-flip, IFVG retest persistence, close-back invalidation, 24-hour expiry, and the two-of-three normal confirmation threshold. Run `gradle --no-daemon testDebugUnitTest assembleDebug`.
