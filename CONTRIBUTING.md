# Contributing to Vipi Clients

Thank you for contributing to Vipi! This repository holds the open-source
**AGPL-3.0-only** native iOS and Android clients (`FallSoftCo/vipi-clients`).
Read [MAINTAINERS](MAINTAINERS) first to see how both clients mirror a shared
14-subsystem architecture and which invariants apply to your change.

## Local Setup & Hygiene Checks

Install Python 3.12+, Node 22 (`npm`), `uv`, Bash, zsh, and GNU Make:

```sh
npm ci --ignore-scripts
make check
```

`make check` enforces:
- Clean Git whitespace (`git diff --check`)
- Pinned Chinese reading-data SHA-256 provenance (`scripts/check-client-reading-data.py`)
- Client-source archive selection rules (`scripts/test-client-source-selection.py`)
- **iOS structural invariants** (`scripts/check-ios-structure.py`): 14 subsystem folders, zero root `.swift` files, <= 700 LOC per app file, `#if DEBUG` isolation on `DebugQualification/`, `project.yml` path validity, and `ThirdPartyNotices` integrity
- **Android architecture invariants** (`scripts/check-android-architecture.py`): 14 true subpackages, acyclic subsystem dependency DAG, pure JVM `:core`, canonical `strings.xml` (zero hashed `ui_*` keys), JNI/WorkManager/Manifest ABI parity, and <= 700 LOC per main file
- Python formatting & syntax (`ruff 0.15.13` via `uvx`)
- JNI C/C++ formatting (`clang-format 23.1.5` via `uvx`)
- Shell & JS syntax checks and website asset checks

## Formatting Commands

| Area | Format in place | Check without editing |
| --- | --- | --- |
| Python build/check scripts | `make format-python` | `make check-python` |
| Homepage HTML, CSS and JS | `make format-website` | `make check-website` |
| JavaScript tools (`scripts/*.mjs`) | `make format-js` | `make check-js` |
| Android JNI C / C++ | `make format-jni` | `make check-jni-format` |
| Android Kotlin (`:app`, `:core`, tests) | `make format-android` | `make check-android-format` |
| Swift (`ios/**/*.swift`, macOS) | `make format-swift` | `make check-swift-format` |

## Coding & Maintenance Standards

1. **Preserve subsystem boundaries:** Place new files in the matching subsystem folder on iOS and Android (see [MAINTAINERS](MAINTAINERS)). Keep files cohesive and under the 700-LOC ceiling.
2. **Never break OS-upgrade ABIs:**
   - Keep `MainActivity` at `co.fallsoft.vipi.MainActivity`.
   - Keep `VipiApplication`'s `WorkerFactory` alias for legacy `"co.fallsoft.vipi.InboxWorker"`.
   - Keep `android/app/src/main/cpp/bergamot_jni.cpp` symbols synchronized with `co.fallsoft.vipi.immersion.BergamotNative` and `proguard-rules.pro`.
   - Update `VipiNotificationService` shared paths in `ios/project.yml` whenever adding or splitting extension-shared Swift files.
3. **Never leak `#if DEBUG` harnesses into Release builds:** Put all iOS UI/test harnesses under `ios/Vipi/DebugQualification/` guarded at line 1 by `#if DEBUG`.
4. **Keep string keys human-readable:** Add new Android strings to the matching section of `android/app/src/main/res/values/strings.xml` with descriptive semantic names.
5. **Prefer fast pure-core tests:** Put platform-independent logic and unit tests in `ios/VipiCore/` and `android/core/` (or `:app:testDebugUnitTest`) so tests run in under a second without an emulator or simulator.
6. **Keep formatting commits separate from behavior changes**, and preserve pinned bytes on vendored sources (`android/vendor/bergamot`, `data/readings/chinese-ordinary.json`).

## Running Platform Tests

### iOS (macOS)

```sh
# 1. Fast pure-Swift core tests (<1s)
swift test --package-path ios/VipiCore --jobs 2

# 2. Prepare libsignal, onnxruntime, and VipiBergamot + generate Vipi.xcodeproj
python3 ios/prepare-libsignal.py --fetch
python3 ios/prepare-onnxruntime.py --fetch
python3 ios/prepare-bergamot.py --build
LANG=en_US.UTF-8 LC_ALL=en_US.UTF-8 scripts/prepare-ios-project.sh

# 3. Build and run simulator unit tests
scripts/test-ios.sh --scheme VipiSimulator --action build
scripts/test-ios.sh --scheme VipiSimulator --action test --only-testing VipiCryptoTests
```

See [docs/IOS_MAINTAINER.md](docs/IOS_MAINTAINER.md) for simulator and physical-device recipes.

### Android

```sh
cd android
./gradlew checkKotlinFormat :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

For isolated emulator/device instrumentation APKs:

```sh
cd android
./gradlew -PvipiQaAbi=arm64-v8a -PvipiSourceContextQualification=true \
  :app:assembleDebug :app:assembleDebugAndroidTest
```

See [docs/ANDROID_MAINTAINER.md](docs/ANDROID_MAINTAINER.md) for emulator and physical-device recipes.

### Cross-Platform Paired Native Relay E2E

For changes to Signal wire formats, Sealed Sender, direct/group messaging, replies, reactions, or media transfer, run the paired native harness against a local relay checkout (`--backend-dir` / `VIPI_BACKEND_DIR`):

```sh
mkdir -p build
python3 scripts/test-native-chat-actions.py \
  --backend-dir "${VIPI_BACKEND_DIR:-../vipi-backend}" \
  --backend-python "${VIPI_BACKEND_PYTHON:-python3}" \
  --mac "${VIPI_MAC_HOST:?Set VIPI_MAC_HOST}" \
  --run-directory build/native-pair-001 --port 48948 \
  --android "$QA_ANDROID_SERIAL" --android-run 001 \
  --ios "$SIM_ID" --ios-test-run "$IOS_TEST_RUN" --ios-output "$IOS_OUTPUT"
```

## Security Issues

Never open a public issue or PR for a security vulnerability. Follow [SECURITY.md](SECURITY.md).
