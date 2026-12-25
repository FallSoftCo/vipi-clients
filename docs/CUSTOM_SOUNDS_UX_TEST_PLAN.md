# Recordable Custom Notification Sounds (E2EE) — UX & Physical Hardware Test Plan

This document specifies the cross-platform UX, acoustic safety, end-to-end encryption (E2EE), OS notification pipeline, and physical-hardware verification matrix for Phase 3 Recordable Custom Notification Sounds across Android (`co.fallsoft.vipi.sounds`) and iOS (`VipiCore`).

---

## 1. Non-Negotiable Safety & Architecture Invariants

| Invariant | Canonical Rule | Shared Vector / Code Anchor |
| :--- | :--- | :--- |
| **Global default policy** | **`allow_trusted_friends`** (`Allow trusted friends` — never `ask_per_friend` by default) | `CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY` / `qa/protocol/custom-sounds-vectors-v1.json` |
| **Per-entity overrides** | `inherit`, `allow`, `mute_custom_use_default`, `silent` (supported per 1:1 contact and per Groups v2 chat) | `CustomSoundPeerOverride` |
| **Supported slots** | `message` (1:1 chat), `call_me` (distinct "Call Me" knock chime; live incoming WebRTC call ringtone stays separate), `group` (1 shared sound per Groups v2 chat — zero multi-sender group cacophony) | `CustomSoundSlot` |
| **Clip duration** | Recommended `0.5s – 4.0s`; hard cap **`<= 5,000 ms`** (`<= 0 ms` and `> 5,000 ms` rejected) | `CustomSoundsPolicy.MAX_DURATION_MS` |
| **Payload cap** | Encrypted / encoded blob **`<= 256 KiB` (`262,144` bytes)** | `CustomSoundsPolicy.MAX_PAYLOAD_BYTES` |
| **Loudness & peak mastering** | ITU-R BS.1770-4 K-weighted target **`-16.0 LUFS`**, `4x` oversampled true-peak ceiling **`-1.0 dBTP` (`<= 0.89125` linear)**, silence-only floor **`<= -60.0 LUFS` rejected** | `CustomSoundAudioNormalizer` |
| **Anti-jump-scare envelope** | Mandatory **`50 ms` raised-cosine fade-in** (`sample[0] == 0.0`, `> 20 dB` attenuation across `0..10 ms`) + **`20 ms` raised-cosine de-click fade-out** (`sample[last] == 0.0`) | `CustomSoundAudioNormalizer.normalize` |
| **Safe containers** | `.caf` (`caff` v1), `.opus`/`.ogg` (`OggS` + `OpusHead`), `.m4a` (`ftypM4A ` / `ftypmp4a`); strict path-traversal, bidi, executable, and video-track rejection | `CustomSoundsCore.validateSoundContainer` |
| **Zero push-header leak** | Outer APNs / FCM wake payloads carry **zero** sound metadata (`custom_sound`, `media_id`, `sha256`, `sender_id`, or custom `aps.sound` filenames forbidden) | `CustomSoundsCore.validateOuterPushPayload` |
| **Android channel churn budget** | Deterministic `vipi_{peer\|callme\|group}_<entityHash8>_<soundHash8>`; **`max 2` channel rotations per rolling 24h** (`86,400,000 ms`), `16` dynamic channel LRU cap, user OS override preservation | `CustomSoundsCore.resolveAndroidNotificationChannel` |

---

## 2. Recording, Trimming & Preview UX Qualification

### 2.1 Capture & Inline Trimmer (`<= 5.0s`)
1. **Hold-to-record & tap-to-record parity:**
   - Hold mic button for `2.4s` and release: recording stops cleanly, displays waveform with drag handles, and enables **1-tap Preview**.
   - Hold mic button past `5.0s`: capture auto-stops deterministically at `5,000 ms` with subtle haptic tick and zero buffer overrun.
   - Tap-and-release `< 150 ms` accidental micro-tap or pure room silence (`<= -60.0 LUFS`): displays calm inline prompt (*"Too quiet to hear — try recording a gentle chime"*) without saving or uploading.
2. **Audio session teardown hygiene:**
   - Trigger incoming phone/VoIP call, lock screen, or swipe-dismiss sheet mid-recording: verify Android `AudioRecordingCallback` unregisters and audio focus abandons inside `finally`, and iOS `AVAudioSession` restores prior category cleanly.
3. **Live trim & deterministic `-16.0 LUFS` + `50 ms` fade-in preview:**
   - Record a clip starting with an abrupt clap/airhorn blast at `t = 0 ms`, then drag start/end trim handles.
   - Tap **Preview**: confirm preview plays the **post-`CustomSoundAudioNormalizer` buffer** (never raw unnormalized mic PCM), audibly demonstrating the smooth `50 ms` fade-in, `-16.0 LUFS` loudness, and `-1.0 dBTP` ceiling before encryption/upload.
4. **Curated calm presets & 1-tap revert:**
   - Verify 1-tap switching between *Chime*, *Drop*, *Pebble*, *Wood*, custom recording, and **Revert to Default**.
   - Tapping **Revert to Default** immediately emits a signed E2EE `removed: true` v1 manifest tombstone (`updatedAtMs > previous`), clearing the custom chime on peers' devices upon next foreground sync.

### 2.2 Receiver Sovereignty & Anti-Annoyance Controls
1. **Global setting (`"Me"` -> Notifications -> Friends' notification sounds):**
   - Fresh install / new account defaults to **`Allow trusted friends`** (never `Ask per friend`).
   - Switching to `Ask per friend` silences unapproved contacts' custom sounds to the OS default tone while preserving contacts explicitly marked `Allow`.
   - Switching to `Always use my default` plays the standard OS tone for all contacts without explicit per-contact `Allow`.
2. **Contact Sheet & Group Info 1-tap override:**
   - From any 1:1 Contact Sheet (or Android/iOS notification long-press deep link), verify 1-tap **Preview their sound** and instant toggle to **Mute custom sound (use my default)** (`mute_custom_use_default`) or **Silent** (`silent`).
   - In **Groups v2 Group Info**, verify single group-level custom sound slot (`slot: "group"`): individual members' personal 1:1 custom sounds never play in group notifications (`slot_mismatch` guard), and any member can set a local per-group `mute_custom_use_default` override.
3. **Distinct `CallMe` slot vs. live WebRTC calls:**
   - Assign Sound A to `message` and Sound B to `call_me`:
     - Regular chat message plays Sound A.
     - `CallMe` knock card plays Sound B.
     - Live incoming WebRTC audio/video call plays the full continuous call ringtone (CallKit / Telecom / ringtone audio route) and is never truncated to a 5-second notification chime.

---

## 3. Physical iOS Hardware Qualification (iPhone SE & iPad)

> Simulators do not faithfully reproduce APNs NSE memory Jetsam limits (`24 MB`), hardware Silent Switch routing, or cross-process `UNNotificationSound` container resolution. Run all steps below on physical iOS/iPadOS hardware.

1. **NSE `UNNotificationSound(named:)` container path verification:**
   - Foreground app downloads E2EE blob from Bunny Storage, verifies `SHA-256` and `byteLength <= 262,144`, decodes, runs receiver safety check, transcodes to mono `22.05/24 kHz` IMA4 `.caf`, and atomically writes `vipi_<slot>_<entityHash8>_<soundHash12>.caf`.
   - Verify locked-screen APNs wake processed by `VipiNotificationService` (NSE) plays the custom `.caf` sound reliably across both main-app `Library/Sounds/` and shared App Group `Library/Sounds/` sync paths.
2. **Zero-network, `< 24 MB` Jetsam & `< 30s` NSE budget:**
   - Confirm `VipiNotificationService` performs **zero** network downloads for custom sounds: if the `.caf` file is not yet cached locally (`isLocalAssetReady == false`), NSE immediately falls back to `.default` within `< 50 ms`.
   - Confirm zero `MessageVault` SQLCipher master keys are copied into unprotected shared plist files (`0o600` + `NSFileProtectionCompleteUntilFirstUserAuthentication` on cached `.caf` files).
   - Measure NSE peak resident memory (`<= 14 MB`, well under the `24 MB` iOS NSE Jetsam ceiling) across 20 consecutive push wakes.
3. **LRU cache cap (`20` files / `5 MiB`) & hardware routing:**
   - Seed 25 distinct peer custom sounds: confirm LRU eviction prunes oldest `.caf` files cleanly to `<= 20` files and `<= 5 MiB` total disk usage.
   - Verify physical **Silent Switch** (ringer muted -> haptic only, zero speaker bleed), **Focus / DND** (`SILENT`), **AirPods / Bluetooth A2DP** routing, and active **CallKit** call non-interruption.

---

## 4. Physical Android Hardware Qualification (Pixel 6, Android 14+)

1. **`FileProvider` + immutable `NotificationChannel` playback in Doze & locked screen:**
   - Foreground app writes verified mono `.m4a`/`.opus` to app-private `filesDir/notification_sounds/vipi_<slot>_<entityHash8>_<soundHash12>.m4a` and exposes a read-only `FileProvider` URI with `FLAG_GRANT_READ_URI_PERMISSION` to `com.android.systemui` and `android`.
   - Put physical Android device into locked-screen idle / Doze (`adb shell dumpsys deviceidle force-idle`), deliver real FCM message from peer, and verify `SystemUI` plays the custom sound cleanly with zero `SecurityException` in `logcat`.
2. **Rolling 24h `max 2` channel rotation budget & OS Settings bloat guard:**
   - Peer sets Sound 1 -> creates `vipi_peer_<e8>_<s1>` (`rotationsUsed = 1`, `remaining = 1`).
   - Peer rotates to Sound 2 within 1h -> deletes `vipi_peer_<e8>_<s1>`, creates `vipi_peer_<e8>_<s2>` (`rotationsUsed = 2`, `remaining = 0`).
   - Peer rotates to Sound 3 (or cycles `reset -> set`) within 24h -> **blocked** (`rotation_budget_exhausted`), notification posts cleanly on `vipi_messages_alerts` default channel without creating a 3rd dynamic channel.
   - Inspect `adb shell dumpsys notification` to confirm zero orphaned channels and `<= 16` dynamic channels total.
3. **User OS channel override preservation:**
   - In Android System Settings -> App Notifications, manually customize importance or sound on `vipi_peer_<e8>_<s2>`.
   - Peer rotates to a new sound after 24h: confirm Vipi detects `userModifiedOsSettings == true` and preserves the user's customized channel (`user_os_override_preserved`).
4. **Hardware audio routing & active-call arbitration:**
   - Verify speaker, wired USB-C headset, and Bluetooth earbuds routing on physical hardware.
   - During an active Vipi WebRTC voice call, verify incoming chat notifications never clobber `AudioManager.mode` or `communicationDevice` (`CallAudioArbitration.isVoiceCallActive` invariant).

---

## 5. Hard Safety Silencer & Lifecycle Regression Matrix

Every row below **must** suppress custom sound playback even when `peerOverride == ALLOW`:

| Regression Scenario | Setup | Expected Outcome |
| :--- | :--- | :--- |
| **Jump-scare transient** | Full-scale `0 dBFS` step / square / `t=0` airhorn burst | Output `sample[0] == 0.0`, `0..10 ms` attenuated `> 20 dB`, `-16.0 LUFS`, true peak `<= -1.0 dBTP` (`0.89125`) |
| **Inter-sample `fs/4` overshoot** | `12 kHz` cosine at `48 kHz` with `45°` phase offset | `4x` Catmull-Rom oversampled true peak `<= 0.89125` (`-1.0 dBTP`) |
| **Unaccepted Message Request** | Stranger or pending invite sends message + custom sound manifest | `fallback_default` (`message_request`); blob never auto-downloaded |
| **Blocked peer** | Blocked peer sends message or `CallMe` | `silent` (`blocked_peer`); dynamic Android channel & cached sound file deleted |
| **Identity-key / safety-number change** | Trusted peer reinstalls / rotates Signal identity key (unreviewed warning active) | `fallback_default` (`identity_key_changed`) until user reviews safety number |
| **Downtime / Etiquette / OS DND** | Recipient in Alone Time downtime, Etiquette quiet window, or OS DND | `silent` (`recipient_downtime` / `etiquette_quiet_window` / `os_dnd_active`) |
| **Rapid message burst** | Same peer or group sends 6 messages within `5s` | Message 1 plays custom sound; Messages 2–6 within `15s` cooldown return `silent` (`burst_rate_limited`); message at `+15.0s` plays again |
| **Guest mode / Signed-out** | Active Guest session or signed-out device | Guest -> `fallback_default` (`guest_mode`); Signed-out -> `silent` (`signed_out`) |
| **Tampered / stale / expired manifest** | Wrong `SHA-256`, `byteLength > 262,144`, `durationMs > 5,000`, `age > 90d`, or stale `updatedAtMs` | Rejected (`hash_mismatch` / `payload_too_large` / `duration_too_long` / `manifest_expired` / `stale_manifest_revision`) -> `fallback_default` |
| **`.vipihistory` export exclusion** | Export encrypted `.vipihistory` backup and restore on a fresh device | Ephemeral `.caf`/`.m4a` cache files and OS-specific `NotificationChannel` IDs are **excluded** from `.vipihistory`; restored chats fall back cleanly to default tone until fresh E2EE sync |
| **Full `AccountDeletion` & Sign-Out** | Execute full local/remote `AccountDeletion` (and sign-out cleanup) | `filesDir/notification_sounds/`, iOS `Library/Sounds/vipi_*`, all `vipi_peer_*` / `vipi_callme_*` / `vipi_group_*` `NotificationChannel` entries, and rotation history are 100% wiped (`0` residual files/channels) |
