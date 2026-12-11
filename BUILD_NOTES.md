# Build notes / template origin / wallet code map

Date: 2026-12-11.

## Template origin (proof)

- Command: `npx solana-mobile@latest create seeker-app --template kotlin-compose-minimal --skip-install`
- CLI: solana-mobile **0.7.0**; template `gh:solana-mobile/templates/mobile/kotlin-compose-minimal`
  ("A minimal native Android template … Kotlin, Jetpack Compose, and Seeker Connect").
- Initial template commit in this repo's history: `ceaea22 chore: initial commit`.
- Chosen over Expo templates: native Kotlin, no node_modules/RN native build,
  and — verified in the Seeker Connect SDK source (`MwaSeekerLink.kt`, repo
  solana-mobile/seeker-connect @ 8e55896) — wallet targeting falls back to
  **any MWA wallet through the `solana-wallet:` chooser** when no certified
  wallet is present, so Fake Wallet works. The AAR manifest carries the
  Android 11+ `<queries>` for that scheme.
- Baseline first: the **unmodified** template was built before any feature
  code — BUILD SUCCESSFUL in 1m 39s, `com.seeker_app`, min 26 / target 37,
  12 MB, apksigner v2 verifies (sha256 eba5f82c…dd25). Then ExitBell added.

## Toolchain (build VM)

Under `~/workspace/superteam/android-toolchain/` (not in repo): Temurin JDK
21.0.13.1, Android cmdline-tools 15859902 (sdkmanager 22.0), platform
android-37.0 r02, build-tools 36.0.0 + 37.0.0, platform-tools 37.0.4
(adb 1.0.41), Gradle 9.7.1 (zip sha256 matches wrapper properties),
AGP 9.3.2, Kotlin 2.4.10, Compose BOM 2026.08.00, seeker-connect 0.2.0.
Env: `scripts/env.sh` (no secrets).

VM quirk: JVM TCP (incl. Gradle daemon / Kotlin daemon / test executor
localhost, and direct Maven HTTPS) is blocked by the VM `other_tcp` policy,
while curl/python HTTPS works. So SDK/Gradle/Maven artifacts were pre-fetched
over HTTPS (`scripts/fetch_deps.py`, `scripts/repair_local_repo.py`) into a
local file Maven repo put first via `scripts/offline-init.gradle`, and Gradle
run **in-process** (`scripts/build.sh`: direct `java … GradleMain
--no-daemon`, client JVM args exactly matching `org.gradle.jvmargs=-Xmx1400m`,
`--max-workers=2`). Template `settings.gradle.kts` stays pristine — a normal
machine just runs `./gradlew testDebugUnitTest assembleDebug`.
Unit tests here were run with JUnitCore directly (Gradle's test executor
needs TCP): **OK (9 tests)**.

## Wallet code map (preserve this)

- `MainViewModel.kt` (template, only identity/chain changed): one
  `SeekerConnect(SeekerConnectConfig(DappIdentity("ExitBell",
  "https://github.com/Jarkivan/exitbell", "favicon.ico"), chain =
  "solana:mainnet"), MwaSeekerLink(application),
  SharedPreferencesAuthorizationCache(application), dialogs)`.
  `authorization` StateFlow → UI address; `restore()` on init;
  `connect(host)`, `signMessage(host, msg)` → `signMessages(...)` (message
  signing, **not** a transaction), `disconnect()`; errors as
  `SeekerConnectException.code`. Calls launch in the activity's
  `lifecycleScope` — keep that.
- `MainActivity.kt`: `SeekerConnectButton` when disconnected,
  `SeekerConnectDialogs(viewModel.dialogs)` once at the top of the tree.
- Transport: MWA local association (wallet serves a localhost WebSocket);
  INTERNET permission also comes from the MWA clientlib. No relay, no server.
- Fake Wallet: official catalog APK `fakewallet-v1-release.apk`
  (solana-mobile/mobile-wallet-adapter, tag
  `@solana-mobile/wallet-adapter-mobile@2.3.0`, sha256 55005542…746e9,
  verified; package `com.solana.mobilewalletadapter.fakewallet`, handles
  `solana-wallet` BROWSABLE). Install: `npx solana-mobile@latest device
  install fakewallet`.

## Emulator status (honest)

Build VM: `/dev/kvm` absent, no vmx/svm flags exposed, ~1–3 GB RAM available
during the build. x86_64 Android emulation without KVM is software-only and
API 37 AVDs want multiple GB — not a bounded, reliable path here, so no
emulator boot was ground through and **connect/sign was not exercised
on-device in this VM**. It is the unmodified template flow (identity/chain
only), baseline + feature APKs both build and verify; the video step in
SUBMISSION.md must show it on a real device/emulator with Fake Wallet, and
judges can run it themselves from the APK.

## Verified feature APK

`exitbell.apk`: 12,458,532 bytes, sha256
9c1880566d17c4c4abad1afa0100c9a66366613e04d200eb0cdbcf2a03bcfe38,
`com.seeker_app` v1.0, label ExitBell, min 26 / target 37, apksigner v2
verifies, bundled snapshot asset present, no API key (see secrets scan in
SUBMISSION.md). Debug-signed.
