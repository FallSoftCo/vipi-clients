# Vipi Client Source

This repository and corresponding-source archive contain the native Android and
Apple clients, live transliteration/vision/tutorial data, and build tools. The
private ciphertext relay (`FallSoftCo/vipi-backend`), company signing
credentials, provider secrets, and private operations are excluded. When
exported via `scripts/prepare-client-source.py`, `SOURCE_MANIFEST.json` records
the exact source revision, file hashes, and included generated assets.

Qualification APKs and simulator builds must not be submitted as production
releases.

## Shared Inputs

Keep the directory structure intact. In Shallow (one-word) immersion mode, each
eligible message introduces at most one new word and repeats previously
introduced words; in Deep mode, full messages are translated. The authenticated
original text stays intact in encrypted local storage, and learning history
belongs to the account and language pair on that device.

Both clients store per-account chat and Signal protocol state in platform
SQLite databases (WAL mode, backup-excluded, no SQLCipher) with
application-layer AES-256-GCM value encryption keyed via `AndroidKeyStore` on
Android and iOS Keychain (with `NSFileProtectionCompleteUntilFirstUserAuthentication`)
on iOS. Messaging uses `libsignal` `0.105.0` (PQXDH, Double Ratchet, Sealed
Sender, and Groups v2 Sender Keys); 1:1 voice calling uses WebRTC DTLS-SRTP
(`io.getstream:stream-webrtc-android:1.3.10` on Android, `stasel/WebRTC 159.0.0`
on iOS).

On Android, Vipi runs a strictly offline three-tier translation stack across 65
languages: ML Kit GenAI Prompt API (system AICore / Gemini Nano) when already
available on supported devices, 56 SHA-256-verified Mozilla Firefox Translations
v3.0 (Bergamot, MPL-2.0) neural language packs delivered on demand via Google
Play Asset Delivery, and Google ML Kit Translate (`17.0.3`) fallback for
non-Bergamot languages (such as Swahili, Welsh, Esperanto, Irish, Haitian
Creole, Georgian, Macedonian, and Maltese), 32-bit devices, and sideloaded
builds. On iOS, Vipi uses Apple Translation where supported on the device, with
Vipi's vendored MPL-2.0 Bergamot XCFramework (`VipiBergamot.xcframework`, built
from `android/vendor/bergamot/` + `ios/VipiBergamot/`) and 63 on-demand
SHA-256-verified bidirectional packs (56 Mozilla MPL-2.0 + 7 Helsinki-NLP
OPUS-MT CC-BY-4.0 incl. Swahili = 64 verified languages with `en` pivot)
delivered over cookie-free HTTPS from
`https://voices.mambovipi.app/models/bergamot/v1/` (pinned in
`data/translation/bergamot-ios-catalog-v1.json`). The repository pins upstream
model URLs and SHA-256 checksums without committing large binary model weights
or custom dictionary catalogs.

- `data/translation/bergamot-v3-manifest.json` pins the 56 Mozilla Bergamot v3.0
  packs (`bergamot_af`..`bergamot_zh`). `scripts/fetch-bergamot-packs.py` fetches
  and SHA-256-verifies those packs into Play Asset Delivery modules when
  assembling an Android release bundle.
- `data/translation/bergamot-ios-catalog-v1.json` pins all 63 bidirectional iOS
  Bergamot CDN packs (`af`..`zh` incl. `sw, cy, eo, ga, ht, mk, mt`, 64 languages
  with `en` pivot) served at `https://voices.mambovipi.app/models/bergamot/v1/`.
- `data/speech/neural-voices.json` pins 20 optional eSpeak-free Piper VITS
  neural voice packs downloaded on demand from HuggingFace and GitHub Releases
  (`neural-voices-v1`), phonemized on device by Vipi's clean-room permissive
  IPA/pinyin/grapheme phonemizer (`PermissiveIpaPhonemizer` /
  `PiperPhonemizer`). Human pronunciation `.vpack` packs across 65 languages
  are fetched on demand at runtime from `https://voices.mambovipi.app` (not
  bundled in the app binary).
- `data/readings/` supplies live Chinese Pinyin data (`chinese-ordinary.json`),
  its provenance (`chinese-ordinary.provenance.json`), reviewed overrides, and
  exporter (`scripts/export-marked-chinese-readings.mjs`). Verify before building:
  ```sh
  python3 scripts/check-client-reading-data.py
  ```
- `data/scriptcore/` supplies bundled INT8 AI4Bharat IndicXlit models, rules,
  and HermitDave frequency lexicons for offline Romanized script normalization.
- `data/vision/` supplies bundled SigLIP2 FP16 vocabulary embeddings and
  `provenance.json` pinning optional on-demand Android Photo Vision ONNX models
  (D-FINE-S Objects365 and SigLIP2).
- `data/browser/vipi-immersion-dom.js` supplies the isolated DOM helper used by
  the in-app Immersion Browser (`WebView` / `WKWebView`).
- `data/tutorial/` supplies the bundled interactive immersion tutorial
  (`coffee-lesson.json` and `source-messages.json`).

Source-language detection uses Google ML Kit Language Identification (`17.0.6`)
on Android, and Apple `NaturalLanguage` (`NLLanguageRecognizer`) alongside
vendored Apache-2.0 Google CLD3 (compiled inside `VipiBergamot.xcframework`) on
iOS (zero Google ML Kit SDKs on iOS). Detection is advisory and is not a
translation-quality score.

Do not update dependency lockfiles during an ordinary reproduction.

## Android

The build pins Gradle 9.3.1, Android Gradle Plugin 9.1.1, Kotlin 2.4.0,
compile SDK 37, target API 36, minimum API 29, NDK 29.0.14206865, and CMake
3.22.1. Use Java 17 or newer (Java 21 recommended). Set `JAVA_HOME` and
`ANDROID_HOME` to compatible installed tools.

```sh
scripts/build-android.sh checkKotlinFormat :core:test :app:testDebugUnitTest :app:assembleDebug
```

To build instrumented tests for an emulator or ARM64 device:

```sh
scripts/build-android.sh -PvipiQaAbi=arm64-v8a \
  :app:assembleDebug :app:assembleDebugAndroidTest
```

Mozilla Bergamot inference sources are in `android/vendor/bergamot/`, with
pinned revisions recorded in `android/vendor/bergamot-provenance.json`.
JNI/CMake sources (the Bergamot native translation runtime configured in
`bergamot.cmake`) are in `android/app/src/main/cpp/`. Full third-party notices
live under `android/app/src/main/assets/legal/` and `android/NOTICE`.

Production release bundles require `VIPI_WORKOS_CLIENT_ID`,
`VIPI_FIREBASE_CONFIG_FILE`, `VIPI_UPLOAD_STORE_FILE`,
`VIPI_UPLOAD_STORE_PASSWORD`, `VIPI_UPLOAD_KEY_ALIAS`, and
`VIPI_UPLOAD_KEY_PASSWORD` supplied via private environment/files:

```sh
python3 scripts/fetch-bergamot-packs.py
python3 scripts/build-android-release.py --with-bergamot-packs
```

## Apple

The recorded toolchain is Xcode 26.6, Swift 6 (`SWIFT_STRICT_CONCURRENCY:
complete`), and XcodeGen 2.46.0, with iOS deployment target 18.0 (zero CocoaPods
dependency). The project includes the main `Vipi` app, the
`VipiNotificationService` Notification Service Extension, the `VipiClip` App
Clip, and the local `VipiCore`, `VipiBergamot`, and `OnnxRuntime` Swift
packages. Preserve `ios/Package.resolved`. Prepare the pinned `libsignal`,
`onnxruntime`, and `VipiBergamot` local Swift packages, then generate the Xcode
project:

```sh
python3 ios/prepare-libsignal.py --fetch
python3 ios/prepare-onnxruntime.py --fetch
python3 ios/prepare-bergamot.py --build
LANG=en_US.UTF-8 LC_ALL=en_US.UTF-8 scripts/prepare-ios-project.sh
```

`--fetch` downloads only missing pinned public inputs and refuses to overwrite
conflicting source or artifacts. Open `ios/Vipi.xcodeproj` directly.

Build for iOS Simulator (arm64):

```sh
xcodebuild -project ios/Vipi.xcodeproj -scheme VipiSimulator \
  -configuration Simulator -sdk iphonesimulator \
  -destination 'generic/platform=iOS Simulator' -jobs 2 \
  ARCHS=arm64 EXCLUDED_ARCHS= CODE_SIGNING_ALLOWED=NO build
```

Both `ios-arm64` and `ios-arm64-simulator` slices link `VipiBergamot` and
`onnxruntime` natively. Use your own signing team/profiles and provider
configuration for physical device builds.

### Rebuilding `libsignal`

Both clients pin official `libsignal` `0.105.0` at
`4beb029d8a941f81e7d9c6d8af1ed25a677569a8`. The pinned upstream
`.github/workflows/ios_artifacts.yml` is the canonical build recipe (Rust
1.98.1, `rust-src`, Apple iOS targets, `protoc`). From `vendor/libsignal/source`:

```sh
export CARGO_BUILD_JOBS=2
export CARGO_TARGET_DIR="$(pwd)/../target"
cargo fetch --locked
export CARGO_NET_OFFLINE=true
CARGO_BUILD_TARGET=aarch64-apple-ios swift/build_ffi.sh --release
CARGO_BUILD_TARGET=aarch64-apple-ios-sim swift/build_ffi.sh --release
git diff --exit-code -- Cargo.lock
```

Apple third-party dependency notices are bundled in `ios/Vipi/ThirdPartyNotices`
and summarized in `ios/NOTICE`.

## Licenses

Client license texts are in [LICENSE](LICENSE), [android/LICENSE](android/LICENSE),
and [ios/LICENSE](ios/LICENSE) (`AGPL-3.0-only`). Third-party libraries,
linguistic data, and speech voices retain their own notices and licenses.
Synthetic backup (`qa/backup/`) and speech/corpus (`qa/immersion/`) fixtures are
test inputs only, not runtime translation catalogs.
