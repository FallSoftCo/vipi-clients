# Vipi Clients — Agent Testing & Physical Device Mandate

## 1. Attached Physical Devices Are 100% Dedicated to Vipi Testing
- **All attached physical devices** — Android phones connected via `adb` on Linux (e.g., Pixel 6) and iOS/iPadOS devices attached to `apple@macbook-pro` (e.g., iPhone SE, iPad) — are **fully dedicated to Vipi testing as if they are production users**.
- **Never hold back** from installing test/debug builds, clearing test state, or executing full unit, instrumented, UI, hardware, and live two-device E2E suites on attached phones.
- **Use physical hardware thoroughly and ceaselessly** to test everything simulation cannot prove: real `arm64` ML Kit translation/OCR, CoreML / ONNX Runtime inference, hardware mic/speaker/`AVAudioSession`/`AudioManager`, CallKit, Secure Enclave / Android KeyStore / SQLCipher, real `WKWebView` / Chromium `WebView` SSRF & cookie wipes, real `arm64` WebRTC DTLS-SRTP calls, real touch/swipe/pager gesture physics, and live **Android ↔ `vipi-backend` ↔ iOS** device-to-device E2E runs.
- Always discover attached devices before testing:
  - Android: `adb devices -l` (pass `ANDROID_SERIAL=<physical-serial>`)
  - iOS: `ssh apple@macbook-pro "xcrun xctrace list devices; xcrun devicectl list devices"` (run `scripts/test-ios.sh --scheme Vipi --configuration Debug --destination 'platform=iOS,id=<UDID>'`)

## 2. Zero Fake Tests & Real Cross-Platform Proof
- Test count is never proof of coverage. Never add mock-theater tests, `bounds.height > 0` tautologies, constant-mirroring assertions, reflection no-ops, or self-referential "matches Android/iOS" assertions.
- All cross-platform wire schemas must be validated against the shared canonical fixture `qa/protocol/wire-vectors-v1.json` in both Android (`:core:test` / `:app:testDebugUnitTest`) and iOS (`VipiCoreTests` / `VipiCryptoTests`), **and** proven live end-to-end across real Android + real `vipi-backend` + real iOS hardware.
- Keep all tests deterministic and idempotent across repeat runs on the same device/simulator.

## 3. Repository Guardrails
- On `apple@macbook-pro`, **NEVER open foreground `Terminal.app` windows** (`open -a Terminal` is forbidden). Run all `xcodebuild`, `codesign`, and physical-device test jobs silently in the background via the persistent Aqua-session `tmux` server (`~/Library/LaunchAgents/co.fallsoft.vipi.tmux-aqua.plist`): `/opt/homebrew/bin/tmux -L vipi-aqua new-window -d -t vipi -n <job> "<cmd> > /tmp/<job>.log 2>&1; echo \$? > /tmp/<job>.exit"`.
- Follow the tiered architecture gates instead of arbitrary file-splitting: Kotlin (`scripts/check-android-architecture.py`: `800` soft / `1,200` hard LOC, pooled `VipiHttpClients`, pure `:core`, anti-slicing warnings), Swift (`scripts/check-ios-structure.py`: `700` soft / `1,100` hard LOC, anti-`internal @State` warnings, `xcrun swift-format lint --strict`, 0 Swift 6 warnings), plus `./gradlew checkKotlinFormat` and `:app:lintDebug` (0 errors).
- On `apple@macbook-pro`, never touch `~/Development/vipi-invitations-ios-20261129`, and always clean up temporary staging directories and DerivedData.
- Never run `grep -rn` across `android/` (hits `.gradle`).
