# Phase 1 Etiquette & Unified `LocalRoutine` — UX, Protocol & Hardware Verification Plan

> **Scope:** Cross-platform pure-core verification (`qa/protocol/etiquette-vectors-v1.json`), composer & inbox UX acceptance criteria, adversarial race/burst tests, and physical-hardware end-to-end qualification (`Android` ↔ `vipi-backend` PostgreSQL 16 ↔ `iOS` / `iPadOS`).

---

## 1. Core Architectural Invariants Under Test

| Invariant | Golden Vector / Code Seam | Pass Criterion |
| :--- | :--- | :--- |
| **Send Now, Knock Later** | `EtiquettePayload` (`required_chat_features_version == 0`), `push_wakes` | Ciphertext delivers immediately so early thread open reads full message; notification alert holds until resolved wake time (`<= 48h`, strictly `< 72h` relay TTL). |
| **Receiver Sovereignty** | `EtiquettePolicy.resolve` (12-step precedence matrix) | Senders can only make delivery *quieter*; only receiver settings (`vip` or opt-in `urgent_knock` with global toggle ON + 30m cooldown) can break through active receiver routine. |
| **Zero Exact-Alarm or Label Leakage** | `LocalRoutineEngine.deriveRoutineHint` (`PeerRoutineHint`) | Local schedule (`routine-local`) rounds outward/half-up to **30-min multiples**, strips all IDs/VipiTown zones/custom text to 4 closed enums (`downtime`, `focus`, `lunch`, `after_work`), caps at `4` windows, defaults **ON** for trusted friends, and forces **hard OFF** for Message Requests, blocked peers, guests, and unreviewed identity changes. |
| **Asymmetric Routine-Hold Privacy** | `EtiquettePolicyDecision.senderSeesHoldStatus` | When a receiver's own `"Me"` Daily Routine or opt-in 60-min UTC server quiet window holds an incoming **normal (`standard`)** message, the sender sees normal delivery state only — **never** a `"Held by Bob's routine"` indicator. |
| **Anti-Pull-Forward Immutability** | `EtiquetteMutationGuard` | Once sent, sender cannot pull forward or un-silence a deferred/quiet message; replayed envelopes for the same `message_id` monotonically retain the quieter/later state. |
| **Hidden Unread & Archive Stability While Held** | `DeferredThreadStateMachine` (`ConversationHistory` `held → released`) | While `HELD`, `visibleUnreadCount` excludes held messages (unread dot hidden, app badge `0`, archived chats stay archived). At fire time, state flips `HELD → RELEASED`, bumping unread and auto-unarchiving unmuted chats. |

---

## 2. Composer UX & Accessibility Verification

### 2.1 Long-Press Send 5-Row Etiquette Sheet (`1:1` & `Groups v2`)
- **Entry Gesture & Zero Chrome Bloat:**
  - Verify zero extra permanent buttons are added to the composer row on compact `375×667` (iPhone SE) and Android small-width (`360dp`) viewports.
  - **Tap** on `"message-send"` sends immediately (`standard`, or executes armed one-shot Whisper action and resets armed state).
  - **Long-press** on `"message-send"` triggers crisp selection haptic (`VipiHaptics`) and presents the compact **5-row Etiquette sheet**:
    1. **`Send quietly`** (`silent_now` — delivers immediately, zero push/sound forever).
    2. **`Next open window`** (`next_open` — resolves via `peerRoutineHint` chained `downtime`/`focus` end → `peerTimezoneHint` `07:00` → `09:00` sender-local fallback).
    3. **Upcoming named slot #1** (`>= now + 5m`, deduplicated against `next_open` so two identical `"9:00 AM"` rows never appear).
    4. **Upcoming named slot #2** (`>= now + 5m`, chronological from `mid_morning 9:30`, `lunch 12:30` [or `routine_hint.lunch.start`], `after_work 18:00` [or `routine_hint.after_work.start`], `evening 20:00`, `tomorrow_morning 9:00`).
    5. **`Pick a time…`** (`custom`, strictly bounded to `[now + 5m, now + 48h]`; values `< +5m` show calm inline guard and clamp/disable confirm; values `> +48h` are unreachable).
- **Screen-Reader & Keyboard Parity:**
  - Verify iOS VoiceOver `accessibilityCustomActions` and Android TalkBack `CustomAccessibilityAction` on `"message-send"` expose both `"Send quietly"` and `"Etiquette delivery options"` without requiring a physical long-press gesture.
- **Layout Stress Gates:**
  - Verify 5-row sheet at **Dynamic Type `AX3`** / Android **`200%` font scale**, **RTL (`ar`)**, **Reduce Motion** (`VipiMotion.reducedFade`), and across all **14 supported locales** (`en`, `ar`, `de`, `es`, `fr`, `it`, `ja`, `ko`, `pt`, `pt-BR`, `pt-PT`, `sw`, `zh-Hans`, `zh-Hant`).
- **Groups v2 Per-Member Local-TZ Resolution:**
  - In a Groups v2 conversation with members across `America/New_York`, `Europe/London`, `Asia/Tokyo`, and `Asia/Kolkata`, selecting `"Mid-morning (9:30 AM)"` displays calm copy clarifying member-local delivery (*"Alerts around 9:30 AM in each member's local time"*) and resolves per member's own IANA timezone (`EtiquetteSlotResolver.resolveGroupV2Members`).

### 2.2 Evolved Single-Line Whisper Pill & 14-Locale Formatting
- **Trigger Conditions (`EtiquetteSlotResolver.evaluateWhisperPill`):**
  - **Same-timezone `routine_hint`:** Peer in same timezone (`America/New_York`) is in active `focus` (`09:00–12:00`) or `downtime` (`23:00–07:00`) → Whisper Pill surfaces above composer offering 1-tap `"Hold until 12:00 PM"` / `"Hold until 7:00 AM"`.
  - **Cross-timezone `timezone_hint` fallback:** Peer shares `timezone_hint` only (`>= 2h` offset delta, peer local clock in `22:00–07:00`) → Whisper Pill surfaces localized clock + 1-tap `"Hold until 7:00 AM"` / `"Send quietly"`.
  - **Trust Gate:** Verify Whisper Pill **never** renders for unaccepted Message Requests, blocked contacts, guest threads, or peers with an unreviewed Signal identity change.
- **14-Locale Regression Check (`PeerTimezoneHint.swift:171` & `PeerTimezoneHint.kt`):**
  - Verify zero hardcoded English `"for "` appears in non-English locales (`ja`: `"23:40（マヤ）"`, `zh-Hans`: `"23:40（玛雅）"`, `ko`: `"오후 11:40 (마야)"`, `ar`: `"11:40 م لـ مايا"`, `es`/`pt`: `"23:40 para Maya"`, `fr`: `"23:40 pour Maya"`, `de`: `"23:40 für Maya"`, `it`: `"23:40 per Maya"`, `sw`: `"23:40 kwa Maya"`).

### 2.3 Bubble Micro-Status & Receiver Routine-Hold Hiding
- **Sender Outgoing Bubble:**
  - `silent_now` → subtle crescent glyph + `"Quietly"`.
  - `defer(09:30)` → subtle clock glyph + `"Alert at 9:30 AM"`. Long-pressing or inspecting the sent bubble offers **zero** `"Notify now"` / `"Pull forward"` action.
  - `standard` sent while receiver happens to be in local `downtime` / `focus` / `Alone Time` / server quiet window → renders **standard sent status only** (zero indication that receiver's routine held the alert).
- **Receiver Incoming Bubble (Viewed Early):**
  - Opening the thread before `releaseAtMs` displays the decrypted message normally in timeline order with calm micro-caption `"Arrived silently · alert was held for 9:00 AM"`, and immediately cancels the pending `09:00 AM` local alert.

---

## 3. Critical Race, Burst & Cancellation Edge-Case Matrix

### 3.1 Cross-Message Drain Race (`Charlie` Wakes Phone While `Alice` Stays Held)
> **Why this test is mandatory:** `PushOutbox` is keyed per device and `/v1/inbox` drains all pending envelopes for that device in sequence. Pure server-side hold without local vault handoff would lose Alice's `09:30` alert the moment Charlie texts at `23:10`.

1. **Setup:** Bob's thread with Alice is **archived** (`unread = 0`). Bob's thread with Charlie is in main inbox (`unread = 0`). Time is `23:05` local.
2. **Step 1 (`23:06`):** Alice sends `"See you tomorrow!"` with `etiquette = { mode: "defer", bucket: "mid_morning", deliver_alert_at_ms: <09:30> }`. Server schedules `push_wakes(bob_device, 09:30_utc_bucket)` without sending an immediate push.
3. **Step 2 (`23:10`):** Charlie sends a **normal (`standard`)** message `"You awake?"`. Server sends immediate push; Bob's client wakes in background, drains `/v1/inbox` (receiving **both** Alice's and Charlie's envelopes), and ACKs both on `vipi-backend`.
4. **Required Assertions at `23:10`:**
   - **Charlie:** Notification banner + chime post immediately; Charlie's row shows `unread = 1`.
   - **Alice:** **Zero** notification banner/sound for Alice; Alice's row remains **archived** with `visibleUnreadCount == 0` and unread dot hidden; `MessageVault` persists `deferred-alert` for Alice (`releaseAtMs = 09:30`); `DeferredAlertScheduler` arms 1 OS alarm for Alice at `09:30`.
5. **Required Assertions at `09:30`:**
   - Server `push_wakes` worker runs `EXISTS(SELECT 1 FROM pending_messages ... LIMIT 1)`, sees Alice's envelope was already ACKed at `23:10`, deletes the wake row, and sends **0 wasted APNs/FCM requests**.
   - Bob's local `DeferredAlertScheduler` fires at `09:30`, re-verifies `!blocked && !identityChanged && !muted && stillHeld`, transitions Alice `HELD → RELEASED`, unarchives Alice's row with `unread = 1`, and posts **1** local notification for Alice.

### 3.2 12-Message Burst Collapse & OS Pending-Alarm Ceiling
1. **Setup:** Bob is backgrounded/locked. Alice sends **12 consecutive messages** over 90 seconds, all deferred to `09:30` (or sent `standard` while Bob's local routine `23:00–07:00` is active).
2. **Server Assertions (`push_wakes`):**
   - Coalesced by `(device_id, wake_bucket_at)`: Bob's device has **1** `push_wakes` row for the `09:30` bucket (not 12).
   - Anti-griefing cap: verify a single sender sending 20 deferred messages across distinct timestamps cannot exceed the per-sender bucket share or evict another friend's earlier scheduled wake bucket (device total capped at `<= 12` future buckets across `48h`).
3. **Client Assertions (`DeferredAlertScheduler`):**
   - `UNUserNotificationCenter.getPendingNotificationRequests()` (iOS) / `AlarmManager` + `WorkManager` tag inspection (Android) contains **at most 1** pending request ID for `(accountId, aliceThreadId)` throughout all 12 arrivals.
   - At `09:30`, **exactly 1** collapsed notification posts (*"12 new messages"*, single chime, zero 12-buzz machine-gun burst), and `visibleUnreadCount` transitions `0 → 12` in one vault transaction.

### 3.3 Target-Time Routine Overlap (Awake Now, Deferred Into Future Sleep)
- **Scenario:** At `20:00` (Bob is awake), Alice picks custom time `+6.5h` (`02:30`, inside Bob's `23:00–07:00` `downtime`).
- **Assertion:** `EtiquettePolicy.resolve` evaluates `LocalRoutineEngine.nextOpenAtOrAfter(bobSchedule, 02:30)` (NOT at `now = 20:00`!) and extends `deliverAlertAtMs` to **`07:00`** (`sender_defer_extended_by_receiver_routine`), never waking Bob at `02:30`.

### 3.4 Mandatory Cancellation & `.vipihistory` Stripping Matrix

| Trigger While `HELD` | Vault `deferred-alert*` | OS Alarm (`UNCalendar` / `AlarmManager`) | Unread / Archive Outcome | Notification at Original Fire Time |
| :--- | :--- | :--- | :--- | :--- |
| **Early thread open / mark read** | Deleted atomically | Cancelled immediately | `unread = 0`, stays in current archive state | **0** (cancelled) |
| **Single message deleted or `>72h` expired** | Entry removed (meta updated if siblings remain) | Re-armed to next `min(releaseAtMs)`, or cancelled if empty | Unchanged while remaining held | Fires only for remaining held messages |
| **Chat muted while held** | Kept silent-held until due | Cancelled immediately | Releases at due time with `badge = 0`, stays archived | **0** (suppressed) |
| **Peer blocked / untrusted / identity changed** | Purged fail-closed | Cancelled immediately | `0` unread bump, stays archived | **0** (fail-closed fire-time recheck too) |
| **Sign-out / device replaced / `AccountDeletion.eraseLocal`** | All wiped | `cancelAllDeferredAlerts()` | Vault erased | **0** |
| **`.vipihistory` export → fresh import** | Stripped on export & import (`DeferredThreadStateMachine.shouldStripVaultKindFromBackup`) | **0** alarms armed on restore | Messages imported cleanly into history | **0** zombie alarms |

---

## 4. Physical-Hardware E2E Qualification Protocol

> **Hardware Matrix:** Dedicated **Pixel 6** (Android 14+, real KeyStore/SQLCipher/Doze/FCM) + real **`vipi-backend` (PostgreSQL 16)** + dedicated **iPhone SE (`375×667`) & iPad** (real APNs, `VipiNotificationService` NSE 24 MB / 28s sandbox, Secure Enclave Keychain).

### Gate H1 — Force-Quit iOS APNs `push_wakes` Delivery & NSE Handoff
1. Force-quit Vipi on physical **iPhone SE** (swipe up in App Switcher so `content-available: 1` pushes are dropped by iOS).
2. From physical **Pixel 6**, long-press Send → pick custom time `+6 min` (`deliver_alert_at_ms = T+6m`), send Sealed Sender (`cipher_type == 4`) E2EE message, then put Pixel 6 in **Airplane Mode** (proving zero sender-side knock dependency).
3. Verify on `vipi-backend` PG16: `pending_messages` has `sender_id IS NULL`, `sender_device_id IS NULL`, `required_chat_features_version = 0`; `push_wakes` has 1 row at 30-min UTC bucket + deterministic HMAC jitter (`wake-v1` fingerprint).
4. When `push_wakes` fires APNs `alert` push to force-quit iPhone SE:
   - `VipiNotificationService` wakes under `< 24 MB` Jetsam peak (`0` `0xdead10cc` SQLite lock kills).
   - If `now >= effectiveDeliverAtMs`: NSE renders decrypted preview (or generic preview per user setting) and persists `RELEASED` state.
   - If `now < effectiveDeliverAtMs` (e.g., receiver local routine extended hold): NSE suppresses/downgrades via `com.apple.developer.usernotifications.filtering` (or `.passive` + `sound = nil` fallback when entitlement absent) and arms `UNCalendarNotificationTrigger` in shared notification pipeline.

### Gate H2 — Android Doze Mode & Cold Reboot Re-Arm (`Pixel 6`)
1. Send deferred message from **iPhone SE** to **Pixel 6** targeting `+15 min`.
2. Drain inbox so Pixel 6 holds `deferred-alert` locally, then force deep Doze via `adb shell dumpsys battery unplug && adb shell dumpsys deviceidle force-idle`.
3. Verify `AlarmManager.setAndAllowWhileIdle` (zero restricted `USE_EXACT_ALARM` permission!) + `WorkManager` fallback fires within the OS Doze maintenance allowance and posts 1 collapsed notification on the appropriate `NotificationChannel`.
4. Repeat with another `+15 min` held message and **reboot Pixel 6** (`adb reboot`): verify `BOOT_COMPLETED` receiver unlocks/reads encrypted `deferred-alert-meta` after first unlock (`Direct Boot` safe — zero crash before `ACTION_USER_UNLOCKED`!) and re-arms the pending deferred alert cleanly.

### Gate H3 — Cross-Device Timezone Travel, DST & `urgent_knock` Cooldown
1. Enable opt-in **60-min UTC server quiet window** on iPhone SE in `America/New_York` (`23:00–07:00` → `04:00–12:00 UTC`), then shift device timezone to `Asia/Tokyo` (`14:00–22:00 UTC`) and `Asia/Kolkata` (`17:00–02:00 UTC`). Verify automatic client update to backend + `routine_hint` monotonic `revision` bump on next E2EE message to trusted friends.
2. Mark Pixel 6 as `VIP` (`vip_urgent_only = true`) on iPhone SE and toggle global `urgent_knock` **ON**:
   - First `urgent_knock` during active downtime rings immediately on iPhone SE.
   - Second `urgent_knock` 5 minutes later (`< 30 min` cooldown) is held quietly until routine end with zero sound.
   - Toggle global `urgent_knock` back **OFF** (default): verify subsequent `urgent_knock` during `vip_urgent_only` downtime is held quietly.
