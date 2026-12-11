# ExitBell 🔔

**Paper value is not exit value.** ExitBell is a native Android app for Solana
long-tail tokens that answers one question before you need it: *if I sold this
position all at once into this pool, what might I actually get?*

The same $500 loses an estimated **0.2%** in a $513,563 PumpSwap pool and
**49.1%** in a $1,036 pump-fun pool (real CoinGecko snapshot, 2026-12-10).
Wallets show you the $500. ExitBell shows you the door.

Built for the CoinGecko Long Tail — Seeker (Solana Mobile) track. **All work
was built from 1 December 2026** (app built 11 December 2026). Data by
CoinGecko API.

- **APK:** `exitbell.apk` in this repo (debug-signed, installable) — also see
  Releases if present. Package `com.seeker_app`, min SDK 26, target SDK 37.
- **No API key** is in the APK, repo, or build config. **No funds ever move:**
  signing is a message proof only, never a trade or transfer. No safety,
  scam, or buy/sell claims.

![Home](screenshots/01-home.png) ![Thin door](screenshots/02-thin-door.png) ![Wallet](screenshots/03-wallet.png)

*Images are honest UI renders generated from the app's real bundled data and
exact math, not device screenshots — the build VM has no KVM/emulator
acceleration. Install the APK to see the real app; the demo video script in
`SUBMISSION.md` shows the wallet flow on a device/emulator with Fake Wallet.*

## What it does

1. **Exit-capacity slider** ($100–$10,000 hypothetical position) over real
   CoinGecko pools: estimated proceeds, haircut %, plain-language band
   ("You can leave quietly" → "Paper value, mostly"), capacity at a 10%
   haircut, reserve / volume / pool age. Constant-product approximation,
   balanced-pool assumption, **before pool fees, routing and MEV** (CoinGecko's
   pool payload has no fee field, so we do not invent one). Bonding-curve and
   concentrated-liquidity pools are labelled **rough estimate**. Reserves are
   never summed across pools; this is a single-pool estimate.
2. **Wallet connect + sign** via Seeker Connect over Mobile Wallet Adapter
   (template flow, preserved), connected address shown, optional real
   holdings via read-only Solana RPC (`getTokenAccountsByOwner`, SPL +
   Token-2022, configurable RPC, graceful timeout — the demo never depends
   on it).
3. **Check any mint**: paste a mint address or `solana:` URI (Base58-validated),
   persistent on-device watchlist.
4. **Local alert**: set a haircut threshold; checked when you refresh and
   delivered as an Android notification. No background price hammering.
5. **Never blank**: bundled timestamped snapshot → keyless live price →
   live reserves through your proxy, every number labelled with its mode
   and time. Live price and stale reserve are never blended into one
   confident number.

## How CoinGecko API is used

Data by CoinGecko API, attributed on every data screen.

- **Bundled snapshot** (`app/src/main/assets/fallback_snapshot.json`): 6 real
  SOL-quoted pools captured **2026-12-10T15:52:54.056Z** from CoinGecko
  onchain `trending_pools` / `new_pools` (reserve_in_usd, price, volume,
  transactions, dex, pool created). Shown as OFFLINE SNAPSHOT with its
  timestamp, never as live. Newer prices were deliberately not mixed in.
- **Keyless live price** (no key, user-triggered, cached ≥60s, stops on 429):
  `GET /api/v3/simple/token_price/solana?contract_addresses={one mint}&vs_currencies=usd`.
  Verified 2026-12-11: keyless allows exactly 1 contract address per call;
  onchain endpoints return 401 without a key, so reserves are not fetched
  keyless.
- **Live pool reserves via a proxy you control**: `proxy/` contains a small
  allowlisted CoinGecko proxy (Cloudflare Worker + zero-dependency Node),
  GET-only, exact-path and query-param allowlists, success-only caching, key
  only in a server-side header/secret. The app calls
  `{proxy}/onchain/networks/solana/tokens/{mint}/pools?include=base_token,quote_token,dex`.
  **Honest status: we did not deploy a public proxy instance for judging.**
  The installed APK therefore runs on keyless price + labelled snapshot;
  point Settings → Proxy base URL at your own deployment of `proxy/` (with
  your key as a platform secret) to enable live reserves. See `proxy/README.md`.

## How Solana Mobile is used

- Scaffolded with the official CLI, unmodified template first built and
  verified, then features added on top:
  `npx solana-mobile@latest create seeker-app --template kotlin-compose-minimal --skip-install`
  (solana-mobile **0.7.0**, template `gh:solana-mobile/templates/mobile/kotlin-compose-minimal`).
  Native Kotlin + Jetpack Compose. No wrapped web, no WebView.
- **Seeker Connect** (`com.solanamobile:seeker-connect` 0.2.0 +
  `seeker-connect-compose`) over **Mobile Wallet Adapter**
  (`MwaSeekerLink`, local association). Targeting, per the SDK: learned
  wallet URI → certified-device App Link → **any MWA wallet through the
  `solana-wallet:` chooser**, so judges can run connect/sign with the
  official **Fake Wallet** on an emulator or a real wallet on Seeker.
  `connect()`, `signMessages()` (message proof), `disconnect()`, cached
  authorization restore, `SeekerConnectButton` + `SeekerConnectDialogs`.
  Chain `solana:mainnet`, dapp identity ExitBell.
- **Solana JSON-RPC** (read-only, configurable): holdings for the connected
  wallet. Public RPC is rate-limited, so failures fall back cleanly.

## Setup

Requirements: JDK 21, Android SDK platform 37.0, build-tools 36.0.0+
(the template's AGP 9.3.2 default), Gradle wrapper included (9.7.1).

```sh
cp .env.example .env   # documentation only; the app needs no keys
./gradlew testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/debug/app-debug.apk
# Wallet on an emulator: npx solana-mobile@latest device install fakewallet
```

Unit tests (`ExitMathTest`) cover the exit math vectors: zero cases, tiny vs
pool, position = base side (exactly 50% haircut), position = total reserve
(66.67%), 1% fee, capacities, real snapshot contrast, Base58 validation.

`scripts/` also contains the build-VM toolchain notes used here
(`BUILD_NOTES.md`): that VM blocks JVM TCP, so dependencies were pre-fetched
over HTTPS into a local file Maven repo and Gradle run in-process. A normal
machine needs none of that — `./gradlew` above is the real build.

## Limits, plainly

- Estimates, not quotes. Balanced-pool CPMM approximation; rough for
  bonding curves / CLMM. Before fees, routing, MEV, and other sellers.
- Snapshot pools may be dead by judging. That is the point of the timestamp,
  and sample tokens are not endorsements.
- No deployed proxy yet (above), QR camera scanning is not bundled (paste a
  mint or `solana:` URI from any scanner), alerts check on refresh rather
  than in the background.

Data by CoinGecko API. Solana Mobile template and Seeker Connect are
Apache-2.0 (Solana Mobile). ExitBell code: MIT.
