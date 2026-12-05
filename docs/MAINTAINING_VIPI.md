# Maintaining Vipi Clients

This repository (`FallSoftCo/vipi-clients`) is the open-source AGPL-3.0-only
home for the native iOS and Android Vipi clients. See [MAINTAINERS](../MAINTAINERS)
for the full 14-subsystem map and [CONTRIBUTING.md](../CONTRIBUTING.md) for local
formatting, architecture checks, and test commands.

## Repository Boundaries

| Repository | Scope |
| --- | --- |
| Public `FallSoftCo/vipi-clients` | Native iOS (`ios/`) and Android (`android/`) apps, pure cores (`ios/VipiCore/`, `android/core/`), shared reading/tutorial assets (`data/`), eSpeak NG/Sonic vendored speech sources, design tokens, and marketing homepage. |
| Private `FallSoftCo/vipi-backend` | Private E2EE ciphertext relay, PostgreSQL migrations, deployment units, and relay operations. |
| Private `FallSoftCo/infrastructure` | Production host, ingress, TLS, and operational runbooks. |
| Private `FallSoftCo/vipi-marketing` | Social campaign tooling and marketing assets. |

Keep private deployment configs, signing credentials, provider tokens, and
customer/QA data out of this repository.

## Build and Verify a Change

- [Android Maintainer Guide](ANDROID_MAINTAINER.md)
- [iOS Maintainer Guide](IOS_MAINTAINER.md)
- [Client Architecture](ARCHITECTURE.md)
- [Chat Features Relay Contract](CHAT_FEATURES_RELAY.md)
- [Groups Protocol](GROUPS_PROTOCOL.md)

| Change Area | Start Here |
| --- | --- |
| iOS startup, inbox, and settings | `ios/Vipi/App/` (`VipiApp.swift`, `ConnectedChatRoot.swift`, `HomeView.swift`, `SettingsView.swift`) |
| iOS direct & group chat | `ios/Vipi/Chat/` (`ChatSession*.swift`, `FriendConversation*.swift`) and `ios/Vipi/Groups/` |
| Android startup, inbox, and direct/group chat | `android/app/src/main/java/co/fallsoft/vipi/MainActivity.kt`, `app/`, `chat/`, `groups/` |
| On-device immersion, readings, and speech | `ios/Vipi/{Immersion,Readings,Speech}/`, `android/app/src/main/java/co/fallsoft/vipi/{immersion,readings,speech}/`, `ios/VipiCore/`, `android/core/`, `data/readings/`, `data/tutorial/`, `scripts/build-android-speech-data.py` |
| Signal E2EE, vault, and journal | `ios/Vipi/Crypto/`, `ios/Vipi/Chat/{MessageVault,MessageJournal,MessagingCore}.swift`, `android/app/src/main/java/co/fallsoft/vipi/crypto/`, `chat/MessageJournal.kt` |
| Static homepage | `release/marketing-homepage/` (`make format-website` / `make check-website`) |

## Review Boundaries

- Place screen-specific UI with its screen and keep wire/persistence/crypto
  behavior in its owning session or store.
- Keep both clients under the 700-LOC per-file ceiling and respect the acyclic
  subsystem boundaries enforced by `make check-architecture`.
- Translation capability, offline voice selection, and transliteration are
  separate verification concerns. Update both clients if a shared reading route
  or wire contract changes.
- Keep debug/qualification harnesses strictly isolated (`ios/Vipi/DebugQualification/`
  under `#if DEBUG`, Android `src/androidTest/`).
