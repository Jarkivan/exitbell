# ExitBell — Superteam submission copy (paste-ready)

**Project name:** ExitBell

**Pitch / description:**
Paper value is not exit value. ExitBell is a native Android (Kotlin +
Jetpack Compose) exit-liquidity guard for Solana long-tail tokens, built
from the official Solana Mobile `kotlin-compose-minimal` template. Move one
slider — your hypothetical position, $100 to $10,000 — and every real
CoinGecko pool shows what selling it all at once into that single pool might
actually fetch: estimated proceeds, haircut %, a plain-language band ("You
can leave quietly" to "Paper value, mostly"), and capacity at a 10% haircut.
The demo contrast is real data: the same $500 loses an estimated 0.2% in a
$513,563 PumpSwap pool and 49.1% in a $1,036 pump-fun pool. Connect your
wallet with Seeker Connect / Mobile Wallet Adapter (message sign-in proof
only, funds never move), optionally load real holdings via Solana RPC, paste
any mint to a persistent watchlist, and set a local haircut alert. Honest by
design: timestamped offline snapshot, keyless live price, live reserves only
through a proxy you control, rough-estimate labels for bonding-curve/CLMM
pools, before fees/routing/MEV, and no safety, scam, or buy/sell claims.
All work built from 1 December 2026. Data by CoinGecko API.

**How is the CoinGecko API used?**
CoinGecko pool reserves are the core of the product — without
`reserve_in_usd` there is no exit math. (1) A bundled snapshot of 6 real
SOL pools captured 2026-12-10T15:52:54Z from onchain trending/new pools,
always labelled OFFLINE SNAPSHOT with its timestamp. (2) Keyless live price
on user action: `/simple/token_price/solana`, one mint per call (the keyless
limit we verified), cached, stops on 429 — no key exists in the app. (3)
Live pool reserves through a small allowlisted proxy in `proxy/` (Cloudflare
Worker + Node; GET-only, exact paths, key server-side only), calling
`/onchain/networks/solana/tokens/{mint}/pools`. Honest status: no public
proxy instance is deployed for judging, so the APK runs on keyless price +
labelled snapshot and Settings accepts your own proxy URL. No API key is in
the APK, repo, or build config. Data by CoinGecko API on every data screen.

**How is Solana / Solana Mobile used?**
Native Android scaffolded with `npx solana-mobile@latest create`
(kotlin-compose-minimal, CLI 0.7.0), no wrapped web. Seeker Connect
(com.solanamobile:seeker-connect 0.2.0) over Mobile Wallet Adapter local
association: connect, sign message, disconnect, cached authorization. It
targets a certified Seeker wallet first and falls back to any MWA wallet via
the solana-wallet chooser, so judges can run connect/sign themselves with
the official Fake Wallet on an emulator. Read-only Solana JSON-RPC
(getTokenAccountsByOwner, SPL + Token-2022, configurable RPC) loads real
holdings for the connected wallet, with clean fallback. Signing is a message
proof only — never a trade or transfer.

**Links:** Repo https://github.com/Jarkivan/exitbell · APK `exitbell.apk` in
the repo root (debug-signed, min SDK 26) · Video: <paste YouTube link>

**X handle:** @annisasolll

**Feedback for CoinGecko / Solana Mobile:**
CoinGecko: keyless onchain 401s are clear, but a tiny keyless reserve-only
endpoint (or a hackathon proxy) would make mobile demos much more honest;
the 1-address keyless simple-price limit was discoverable only by error
10012. A fee field on pools would let us stop saying "before fees".
Solana Mobile: kotlin-compose-minimal + Seeker Connect is genuinely good —
the MWA fallback to any wallet is exactly what judging needs, but it is
buried in SDK source; please say "works with Fake Wallet" in the template
README. Template chain defaults to devnet and identity to yourdapp.com,
easy to ship by accident.

**Anything else:**
Distinct from my Analytics-track entry (that scores the whole tail; ExitBell
is your position vs one pool, on-device, wallet-connected). Limits are in
the README: estimates not quotes, snapshot may be stale/dead by judging
(labelled), no deployed proxy yet, paste-a-mint instead of bundled QR
camera, alerts check on refresh. Unit tests cover the math vectors (9/9).
Images in the repo are labelled UI renders from real data because the build
VM has no KVM; the video shows the real device flow.

---

## Video script (≤3 min) — wallet flow MUST be on device/emulator

Setup first (not filmed): Android Studio emulator (or phone) →
`npx solana-mobile@latest device install fakewallet` → install
`exitbell.apk` → open Fake Wallet once so it has an account. Record screen.

- 0:00–0:20 — "Wallets show paper value. ExitBell shows the door." Home
  screen, snapshot timestamp + Data by CoinGecko API visible.
- 0:20–1:00 — Slider at $500: CLAUDIA −0.2% vs HANS −49.1%. Drag to $5,000,
  watch bands change. Point at rough-estimate + before-fees labels.
- 1:00–1:45 — **Wallet flow on device:** tap Connect with Seeker → Fake
  Wallet opens → approve → address shown → Sign message → approve in Fake
  Wallet → signature shown. Say: message proof only, no funds move.
- 1:45–2:15 — Refresh live price (keyless CoinGecko) on a pool; show the
  live-price vs snapshot-reserve label. Paste a mint, add to watchlist.
- 2:15–2:40 — Alert: threshold 25%, select HANS, Check alert now,
  notification appears.
- 2:40–3:00 — Settings: no key in the app, proxy URL field, honest limits.
  "Data by CoinGecko API. Built from the official Solana Mobile template."

## Secrets scan

Run before push: grep for key/token/secret patterns over repo + APK strings;
only hits are documentation saying there is no key and the proxy's env-var
*names*. See final report / commit message for the exact result.
