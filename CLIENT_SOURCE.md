# Vipi Client Source

This repository and corresponding-source archive contain the native Android and
Apple clients, live transliteration/tutorial data, and build tools. The private
ciphertext relay (`FallSoftCo/vipi-backend`), company signing credentials,
provider secrets, and private operations are excluded. When exported via
`scripts/prepare-client-source.py`, `SOURCE_MANIFEST.json` records the exact
source revision, file hashes, and included generated assets.

Qualification APKs and simulator builds must not be submitted as production
releases.

## Shared Inputs

Keep the directory structure intact. In Shallow (one-word) immersion mode, each
eligible message introduces at most one new word and repeats previously
introduced words; in Deep mode, full messages are translated. The authenticated
original text stays intact in encrypted local storage, and learning history
belongs to the account and language pair on that device.

On Android, Vipi runs a strictly offline three-tier translation stack across 65
languages: ML Kit GenAI Prompt API (system AICore / Gemini Nano) when already
available on supported devices, 56 SHA-256-verified Mozilla Firefox Translations
v3.0 (Bergamot, MPL-2.0) neural language packs delivered on demand via Google
Play Asset Delivery, and Google ML Kit Translate fallback. On iOS, Vipi uses
Apple Translation (with the iOS ML Kit adapter for Swahili). The repository pins
upstream Mozilla model URLs and SHA-256 checksums in
`data/translation/bergamot-v3-manifest.json` without committing large binary
model weights or custom dictionary catalogs.

- `data/translation/bergamot-v3-manifest.json` pins the 56 Mozilla Bergamot v3.0
  packs (`bergamot_af`..`bergamot_zh`). `scripts/fetch-bergamot-packs.py` fetches
  and SHA-256-verifies those packs into Play Asset Delivery modules when
  assembling a release bundle.

- `data/readings/` supplies live Chinese Pinyin data (`chinese-ordinary.json`),
  its provenance (`chinese-ordinary.provenance.json`), reviewed overrides, and
  exporter (`scripts/export-marked-chinese-readings.mjs`). Verify before building:
  ```sh
  python3 scripts/check-client-reading-data.py
  ```
- `data/tutorial/` supplies the bundled interactive immersion tutorial
  (`coffee-lesson.json` and `source-messages.json`).

Source-language detection uses Google ML Kit language identification on Android
and Apple NaturalLanguage on iOS. Detection is advisory and is not a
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

eSpeak NG and Sonic sources are in `android/vendor/`, with pinned revisions
recorded in `android/vendor/speech-provenance.json`. JNI/CMake sources (including
eSpeak NG, Sonic, and the Bergamot native translation runtime configured in
`bergamot.cmake`) are in `android/app/src/main/cpp/`.
`scripts/build-android-speech-data.py` regenerates the compiled speech assets
(`android/app/src/main/assets/speech/`, shared by both Android and iOS) from
those pinned sources. Full third-party notices live under
`android/app/src/main/assets/legal/`.

Production release bundles require `VIPI_WORKOS_CLIENT_ID`,
`VIPI_FIREBASE_CONFIG_FILE`, `VIPI_UPLOAD_STORE_FILE`,
`VIPI_UPLOAD_STORE_PASSWORD`, `VIPI_UPLOAD_KEY_ALIAS`, and
`VIPI_UPLOAD_KEY_PASSWORD` supplied via private environment/files:

```sh
python3 scripts/fetch-bergamot-packs.py
python3 scripts/build-android-release.py --with-bergamot-packs
```

## Apple

The recorded toolchain is Xcode 26.6, Swift 6, XcodeGen 2.46.0, and CocoaPods
1.17.0, with iOS deployment target 18.0. Preserve `ios/Podfile.lock` and
`ios/Package.resolved`. Prepare the pinned `libsignal` source and official
native archives, then generate the workspace:

```sh
python3 ios/prepare-libsignal.py --fetch
LANG=en_US.UTF-8 LC_ALL=en_US.UTF-8 scripts/prepare-ios-project.sh
```

`--fetch` downloads only missing pinned public inputs and refuses to overwrite
conflicting source or artifacts. Open `ios/Vipi.xcworkspace` rather than the
generated `.xcodeproj`.

Build for iOS Simulator (arm64):

```sh
xcodebuild -workspace ios/Vipi.xcworkspace -scheme VipiSimulator \
  -configuration Simulator -sdk iphonesimulator \
  -destination 'generic/platform=iOS Simulator' -jobs 2 \
  ARCHS=arm64 EXCLUDED_ARCHS= CODE_SIGNING_ALLOWED=NO build
```

The `Simulator` configuration excludes the incompatible ML Kit arm64-simulator
slice. Use your own signing team/profiles and provider configuration for
physical device builds.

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

Apple third-party dependency notices are bundled in `ios/Vipi/ThirdPartyNotices`.

## Licenses

Client license texts are in [LICENSE](LICENSE), [android/LICENSE](android/LICENSE),
and [ios/LICENSE](ios/LICENSE) (`AGPL-3.0-only`). Third-party libraries,
linguistic data, and speech voices retain their own notices and licenses.
Synthetic backup (`qa/backup/`) and speech/corpus (`qa/immersion/`) fixtures are
test inputs only, not runtime translation catalogs.
