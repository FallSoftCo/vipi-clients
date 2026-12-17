# Vipi Clients

**Free, end-to-end encrypted messaging with on-device language immersion.**

Website: [mambovipi.app](https://mambovipi.app) · Android: [Google Play](https://play.google.com/store/apps/details?id=co.fallsoft.vipi)

Use **Immersion** in the chat header to learn one new word at a time (**Shallow** mode) or read entire messages in your target language (**Deep** mode). Tap any message to hear practice-language speech with word-level highlighting, hold to reveal the authenticated original text, and double-tap to switch between native script and transliteration guides (Pinyin, Romaji, Korean, Arabic, Hindi, Russian). Received photos also support on-device **Photo Vision** object labels with tap-to-hear pronunciation.

Licensed under **AGPL-3.0-only** (see [LICENSE](LICENSE), [ios/LICENSE](ios/LICENSE), and [android/LICENSE](android/LICENSE)).

---

## Architecture at a Glance

Vipi ships **two independent, 100% native clients** — **Swift 6 / SwiftUI** for iOS and **Kotlin / Jetpack Compose** for Android — with **no shared cross-platform app engine**. Both codebases mirror an identical 14-subsystem layout documented in [MAINTAINERS](MAINTAINERS):

| Subsystem | iOS (`ios/Vipi/`) | Android (`android/app/src/main/java/co/fallsoft/vipi/`) |
| --- | --- | --- |
| **App & Navigation** | `App/` | `MainActivity.kt`, `app/` |
| **Auth & Invitations** | `Auth/`, `VipiClip/` | `auth/` |
| **Cryptography** | `Crypto/` (`libsignal 0.105.0`, PQXDH, Sealed Sender) | `crypto/` (`libsignal 0.105.0`, PQXDH, Sealed Sender) |
| **Transport** | `Transport/` (HTTPS + WebSocket hints) | `transport/` (HTTPS + WebSocket hints) |
| **Direct Chat** | `Chat/` (`MessageVault`, `MessageJournal`, `ChatSession`) | `chat/` (`MessageJournal`, `ChatSession`, screens) |
| **Group Chat** | `Groups/` (authenticated roster + pairwise/sender-key E2EE) | `groups/` (authenticated roster + pairwise/sender-key E2EE) |
| **Encrypted Media** | `Media/` (photos, video, inline voice notes) | `media/` (photos, video, inline voice notes) |
| **Immersion** | `Immersion/` (Apple Translation + 64-language vendored MPL-2.0 Bergamot + Apache-2.0 CLD3, Vision photo labels) | `immersion/` (3-tier offline: ML Kit GenAI Prompt API, 56 Mozilla Bergamot v3.0 PAD packs, ML Kit Translate; Vision photo labels) |
| **Readings** | `Readings/` (Pinyin, Romaji, Korean, Arabic, Hindi, Russian) | `readings/` (Pinyin, Kuromoji Romaji, Korean, etc.) |
| **Speech** | `Speech/` (`AVSpeech` + Piper VITS neural + Native Human packs) | `speech/` (Android TTS + Piper VITS neural + Native Human packs) |
| **Backups** | `Backup/` (`.vipihistory` encrypted local archives) | `backup/` (`.vipihistory` encrypted local archives) |
| **Notifications** | `Notifications/`, `VipiNotificationService/` | `notifications/` (FCM + WorkManager) |
| **UI Tokens** | `UI/` | `ui/` |
| **Pure Fast Cores** | `ios/VipiCore/` (macOS `swift test`) | `android/core/` (JVM `:core:test`) |

**What is intentionally NOT in this repository:** The private ciphertext relay service and production infrastructure live separately in a private repository (`FallSoftCo/vipi-backend`). No credentials, signing keys, customer data, or provider secrets belong in this repository.

---

## Quick Start

### Prerequisites
- **Common checks:** Python 3.12+, Node 22 (`npm`), `uv` / `uvx`, Bash, zsh, GNU Make.
- **iOS:** macOS with Xcode 26+, Swift 6, XcodeGen 2.46+ (zero CocoaPods).
- **Android:** JDK 21 (17+), Android SDK (`compileSdk 37`, NDK `29.0.14206865`, CMake `3.22.1`).

### Verify Hygiene, Architecture & Pure-Core Tests

```sh
# 1. Install JS formatting tools and run all cross-repo hygiene & architecture gates
npm ci --ignore-scripts
make check

# 2. Fast iOS pure-Swift unit tests (<1s, no Simulator required)
swift test --package-path ios/VipiCore --jobs 2

# 3. Fast Android format check, JVM unit tests (:core + :app), Lint & Debug APK
cd android && ./gradlew checkKotlinFormat :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

### Build iOS Simulator (macOS)

```sh
python3 ios/prepare-libsignal.py --fetch
LANG=en_US.UTF-8 LC_ALL=en_US.UTF-8 scripts/prepare-ios-project.sh
scripts/test-ios.sh --scheme VipiSimulator --action build
```

---

## Documentation

- [Subsystem & Maintainer Map](MAINTAINERS) — Linux-kernel-style directory of every subsystem, invariant, and verification gate
- [Architecture](docs/ARCHITECTURE.md) — cryptography, atomic SQLite vault/journal invariants, immersion pipeline, and push/backup design
- [Contributing Guide](CONTRIBUTING.md) — formatting, testing, architectural rules, and PR workflow
- [Client Source & Reproducible Build Guide](CLIENT_SOURCE.md) — pinned toolchains, `libsignal` rebuild instructions, and licensing details
- [Product Overview](docs/PRODUCT.md) & [Incremental Immersion](docs/INCREMENTAL_IMMERSION.md)
- [iOS Maintainer Guide](docs/IOS_MAINTAINER.md) & [Android Maintainer Guide](docs/ANDROID_MAINTAINER.md)
- [Groups Protocol](docs/GROUPS_PROTOCOL.md) & [Chat Features Wire Spec](docs/CHAT_FEATURES_RELAY.md)
- [Security Policy](SECURITY.md) — how to report vulnerabilities privately
- [Code of Conduct](CODE_OF_CONDUCT.md)
