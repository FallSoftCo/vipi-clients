# Vipi Client Architecture

Vipi provides free, end-to-end encrypted direct and group messaging with
on-device language immersion in **Shallow** (one new word per message) and
**Deep** (full-message) modes. See [PRODUCT.md](PRODUCT.md) for the user
experience and [MAINTAINERS](../MAINTAINERS) for the complete 14-subsystem
directory map.

## Core Design Principles

1. **Two 100% native apps, zero shared runtime engine:** iOS (`Swift 6 / SwiftUI`)
   and Android (`Kotlin / Jetpack Compose`) each own their UI, state management,
   immersion orchestration, translation adapters, transliteration, speech, and
   encrypted SQLite storage. Only wire contracts, design tokens, licensed
   reading/tutorial assets, and cross-platform test vectors are shared.
2. **Mirrored subsystem topology:** Both clients organize production code into
   the same 14 subsystems (`App`, `Auth`, `Crypto`, `Transport`, `Chat`,
   `Groups`, `Media`, `Immersion`, `Readings`, `Speech`, `Backup`,
   `Notifications`, `UI`, and isolated `DebugQualification`/`debug`), plus pure
   fast-tested core packages (`ios/VipiCore/`, `android/core/`).
3. **Zero homemade cryptography:** Both clients link official `libsignal`
   (`0.105.0`, Swift and Java bindings) for PQXDH, Double Ratchet, Sender Keys,
   and Sealed Sender. The private relay service (`FallSoftCo/vipi-backend`)
   carries opaque ciphertext envelopes and public prekey bundles only.

## Components

| Concern | Implementation |
| --- | --- |
| **iOS client** | Swift 6 (`SWIFT_STRICT_CONCURRENCY=complete`), SwiftUI, Keychain, SQLite WAL, `VipiNotificationService`, `VipiClip` |
| **Android client** | Kotlin 2.4, Jetpack Compose, Android Keystore, SQLite WAL, WorkManager, FCM |
| **E2EE protocol** | Official `libsignal 0.105.0` (classical + Kyber1024 PQXDH, Double Ratchet, Sealed Sender, group sender keys & pairwise control) |
| **Authentication** | WorkOS AuthKit native PKCE sign-in; WorkOS authenticates identity only and never holds message decryption keys |
| **Ciphertext relay** | Private HTTPS + WebSocket relay (`api.mambovipi.app`, separate repo `FallSoftCo/vipi-backend`); 72-hour bounded ciphertext TTL |
| **On-device translation** | Apple Translation (+ Google ML Kit for Swahili on iOS) and Google ML Kit on Android; platform-managed downloads |
| **Transliteration** | On-device Pinyin (`data/readings/chinese-ordinary.json`), Kuromoji/Apple Japanese Romaji, Korean, Arabic, Hindi, Russian reading guides |
| **Speech synthesis** | `AVSpeechSynthesizer` / Android TTS with word-level timing, Native Human `.vpack` packs, and on-demand Piper VITS neural voices via `PermissiveIpaPhonemizer` |
| **Push wake hints** | Opaque APNs/FCM wake hints containing no message body, sender identity, or plaintext |
| **Encrypted backups** | User-initiated `.vipihistory` authenticated local archives with a recovery secret never sent to the relay |

## Account & Device Trust Model

- WorkOS authenticates the person via system browser PKCE with exact redirect
  validation; the relay maps the subject to an opaque Vipi user ID.
- Device identity keys are generated on-device and protected by iOS Keychain
  (`AfterFirstUnlockThisDeviceOnly`) or Android Keystore.
- Public usernames are normalized, rate-limited, and discoverable only via exact
  lookup or friend invitation links — never bulk directory enumeration.
- Re-enrolling on a new phone revokes the prior device credential and surfaces
  an explicit peer identity change until verified.

## Durable Encrypted Messaging Pipeline

1. **`MessageVault`** (`Crypto/` & `Chat/`): Native SQLite with `WAL` and
   `FULL` synchronization. Values are authenticated and encrypted using
   per-account AES-256-GCM keys with associated data binding `(version, account,
   namespace, id)`. Database directories are excluded from generic OS backups.
   All mutations run inside synchronous transactions; network `await`s never
   occur inside a vault transaction.
2. **`DurableSignalStore`** (`Crypto/`): Implements official `libsignal`
   identity, session, prekey, signed prekey, Kyber1024 post-quantum prekey, and
   sender-key callbacks directly atop `MessageVault`. Changed peer identities
   are strictly rejected until explicitly resolved by the user.
3. **`MessageJournal`** (`Chat/`): Persists outgoing plaintext drafts before
   encryption, commits Signal ratchet advances atomically alongside outgoing
   ciphertext (so retries send identical ciphertext without double-advancing the
   ratchet), binds `(message_id, sender, recipient, created_at)` inside the
   encrypted payload, and commits received plaintext + deduplication markers
   before acknowledging the relay.
4. **`MessagingCore` & `Transport/`**: Binds messages to their recipient device,
   validates incoming routing inside the receive transaction, enforces strict
   HTTPS in production (loopback HTTP allowed in Debug only), and consumes
   content-free WebSocket inbox wake hints (`ForegroundEvents` /
   `ForegroundInboxEvents`).
5. **Group messaging (`Groups/`):** Authenticated group membership state machine
   (`GroupsMembership`), encrypted group titles (`GroupTitleCrypto`), pairwise
   control envelopes (`GroupsControlCrypto`), sender-key media/text fanout
   (`GroupsCrypto`), and deterministic operation cancellation/recovery. See
   [GROUPS_PROTOCOL.md](GROUPS_PROTOCOL.md).

## On-Device Immersion, Readings & Speech

- **Shallow mode (`IncrementalWords`):** Persists a per-account, per-language
  vocabulary plan in `MessageVault`, introducing at most one new eligible word
  per message while repeating previously introduced words.
- **Deep mode (`ConversationImmersion` / `FullMessageTranslation`):** Translates
  full messages on-device with bounded retries, LRU resident memory caching, and
  durable vault caching.
- **Original authority:** The authenticated original message is never overwritten;
  holding any bubble reveals it immediately, tapping plays practice-language
  speech with word highlighting (`Speech/`), and double-tapping toggles script
  vs. transliteration (`Readings/`).
- **Advisory language detection:** Uses Apple `NaturalLanguage` on iOS and
  Google ML Kit Language ID on Android, falling back to the conversation
  language without blocking display.

## Push Notifications & Encrypted Backups

- **Notifications (`Notifications/`, `VipiNotificationService/`):** Relay push
  payloads contain an opaque inbox-change hint only. On iOS,
  `VipiNotificationService` decrypts previews on-device when permitted; on
  Android, `VipiMessagingService` schedules bounded `InboxWorker` sync via
  WorkManager without running a permanent foreground service.
- **History Backups (`Backup/`):** Cross-platform `.vipihistory` archives
  authenticate and encrypt local chat history with a user-held recovery secret,
  staging imports atomically before replacing local state.
