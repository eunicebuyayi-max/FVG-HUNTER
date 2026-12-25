# FVG HUNTER
**Zone. Confirm. Strike.**

Android signal-app project for XAUUSD, GBPUSD and EURUSD. Manual MT5 execution only; no auto-trading.

## Build and install
A push to `main` starts **Actions → Android APK**. Download the `FVG-HUNTER-APK` artifact and install `app-debug.apk`. Grant notification permission. For better background reliability set Android Settings → Apps → FVG HUNTER → Battery → Unrestricted and allow background activity.

## Data and honesty
The service currently calls `https://biquote.io/api/{SYMBOL}` and validates bid/ask plus quote timestamp when provided. It does not invent prices. It polls every 30 seconds while started and reports DATA OFFLINE for failed/invalid responses. BiQuote candle history schema has not yet been verified, so this initial commit does not claim live candle-based signals.

## Current implementation boundary
Included: Compose screens, Room signal-history database, foreground service with START/STOP notification action, bounded partial wake lock during quote checks, basic M15 three-candle FVG and close-through IFVG calculation engine, and unit tests. Not yet complete: retrieving and parsing candle intervals, premium/discount and sweep validation, H1 bias, M5/M3 BOS/sweep/retest confirmations, actual signal persistence/notifications, settings persistence/wiring, custom attached splash/logo/icon, and session filtering. The UI intentionally shows WAITING rather than fabricated signals. Android may still stop a service due to manufacturer battery controls; START_STICKY is not a guarantee. No reboot receiver is included.

Run `gradle testDebugUnitTest assembleDebug` with JDK 17 and Android SDK.

## CI
GitHub Actions runs unit tests and creates the debug APK artifact on pushes to `main`.
