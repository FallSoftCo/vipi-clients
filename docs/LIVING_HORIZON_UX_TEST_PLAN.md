# The Living Horizon (`0× / 1× / 2×`) & `"Me"` UX, Gesture & Accessibility Test Plan

**Scope:** Spatial root Information Architecture (**The Living Horizon** — zero tabs, zero separate header, zero dashboards), **Bottom Universal Omnibar** + **`[ ⊞ ]` Live Capability Atlas**, **`"Me"`** zero-LLM adaptive endless-scroll vault thread (`-1`, flanked by sideways **`Mirror`** and **`Alone Time`**), and **`LocalPresenceArbiter`** (`"I'm Around"` TTL + unified `LocalRoutine`).

> **Spatial Altitude Alignment:** The pure-core compaction, resting-band, full-fill snap detent, touch-axis arbitration, isolated drafts, and Omnibar routing engine below anchors the canonical vertical-altitude map (`-1` `"Me"` ← `Mirror` / → `Alone Time` · `0` Chat List · `+0.5` continuous scroll-to-fill Living Horizon · `+1` Broadcasts · `+2` occupied-only VipiTown → `Wayfinder` · `+3` Connections). First-Friday monthly feature releases are **Parcels** (replacing legacy *"Vipi Drops"*).

**Canonical Golden Fixture:** [`qa/protocol/me-bot-intents-v1.json`](../qa/protocol/me-bot-intents-v1.json)
- Pure-core Kotlin implementation: `android/core/src/main/kotlin/co/fallsoft/vipi/mebot/` & `android/core/src/main/kotlin/co/fallsoft/vipi/horizon/`
- Pure-core Swift 6 implementation: `ios/VipiCore/Sources/VipiCore/MeBot/`

---

## 1. Horizon `0× / 1× / 2×` Scroll-Physics & State Machine Invariants

```mermaid
stateDiagram-v2
    [*] --> Resting1x: "Cold Launch (76pt calm sky | 116pt live peek)"
    Resting1x --> Compacted0x: "People River downward scroll >= 72pt (52pt sky bar)"
    Compacted0x --> Resting1x: "People River scroll back <= 24pt (48pt hysteresis band)"
    Resting1x --> Expanded2x: "Top overscroll pull >= 35% (84pt) OR fling >= 650pt/s (>=10% pull) OR Tap / A11y action"
    Compacted0x --> Expanded2x: "Tap 0x sky bar OR VoiceOver / TalkBack expand action (latches savedRiverScrollOffsetPt)"
    Expanded2x --> Resting1x: "Collapse when savedRiverScrollOffsetPt < 72pt (exact offset restored)"
    Expanded2x --> Compacted0x: "Collapse when savedRiverScrollOffsetPt >= 72pt (exact offset restored, zero jump)"
```

### 1.1 Hard Quantitative Thresholds & Motion Budgets
| Parameter | Canonical Value | Invariant Verified on Hardware |
| --- | :---: | --- |
| **`0×` Compacted Sky Bar Height** | `52 pt / dp` | Displays `VipiMark`, practice-language pill, live `"N around"` count, and own posed Avatar without clipping at Dynamic Type XL. |
| **`1×` Serene Empty-Day Sky Height** | `76 pt / dp` | Rendered when `aroundPeerCount == 0`, no active Ritual window (`05:00–11:30` / `20:00–02:00`), `untriedDropCount == 0`, and `commuteDelayMinutes < 6`. Never renders empty placeholder boxes or ghost-town tiles. |
| **`1×` Live Peek Horizon Height** | `116 pt / dp` | Peeks live VipiTown avatars, active Ritual cluster, untried First-Friday Parcel, or `>= +6m` commute pulse above the Chat List. |
| **`1× → 0×` Compaction / Hysteresis** | `>= 72 pt` / `<= 24 pt` | Prevents rapid `0× ↔ 1×` oscillation when resting a thumb near the threshold. |
| **`1× ↔ 2×` Snap Detent & Fling** | `>= 35%` (`84 / 240 pt`) or `>= 650 pt/s` (`>= 10%` pull) | Fires exactly **1** light `VipiHaptics` detent tick on crossing/snapping; `< 35%` slow pull springs cleanly back to `1×` with `0` haptic ticks. |
| **Momentum Carry-Over Guard** | `gestureStartedAtTop == true` | Fast upward fling from deep scroll (`420 pt → 0 pt`) stops cleanly at `1×` top of People River and **never** accidentally flings `2×` VipiTown open. |
| **Scroll-Offset Preservation** | Exact `savedRiverScrollOffsetPt` | Tapping the `0×` sky bar at `420 pt` deep scroll unfolds `2×`; collapsing `2×` restores `riverScrollOffsetPt == 420 pt` at `0×` with `< 1 pt` drift and zero scroll-to-top reset. |
| **`Reduce Motion` / Power Saver** | `120 ms` (`reduced_fade`) | Under iOS `UIAccessibility.isReduceMotionEnabled`, Android `ANIMATOR_DURATION_SCALE == 0`, or Power Saver, replaces `320 ms` spring physics with a `120 ms` crossfade and suppresses bounce haptics. |
| **`.searchable` Removal Invariant** | `0` top pull-down search drawers | Inbox search lives exclusively in the **Bottom Universal Omnibar** (evolving `HomeView.swift` / `ChatsInbox.kt`), giving `100%` of upward top-overscroll ownership to unfolding `1× → 2×`. |

---

## 2. Gesture Non-Conflict Matrix (`HomeInboxSwipeRow.swift` & Compose Swipe Rows)

Because **The Living Horizon** operates strictly along the **vertical (`Y`) axis** while inbox triage operates strictly along the **horizontal (`X`) axis**, axis latching must satisfy deterministic mutual exclusion (`LivingHorizonPhysics.classifyTouchAxis`):

| Gesture Vector | Condition | Winning Recognizer | Locked-Out Recognizers |
| --- | --- | --- | --- |
| **Leading-Edge Back Pop (LTR)** | `settledOffset == 0` and `startX < 20 pt` | `NavigationStack` / Android Predictive Back | `HomeInboxSwipeRow`, Living Horizon pull |
| **Leading-Edge Back Pop (RTL `ar`/`he`)** | `settledOffset == 0` and `(viewportWidth - startX) < 20 pt` | `NavigationStack` RTL pop | `HomeInboxSwipeRow`, Living Horizon pull |
| **Horizontal Row Triage Swipe** | `abs(dx) > abs(dy) * 1.4` outside leading `20 pt` | `HomeInboxSwipeRow` (`Pin` / `Read` vs `Mute` / `Archive`) | People River vertical scroll, Horizon `1× → 2×` unfold |
| **Vertical / Diagonal Pull at Top** | `abs(dx) <= abs(dy) * 1.4` at `scrollOffset == 0` | Living Horizon `1× → 2×` overscroll | `HomeInboxSwipeRow` (`activeTranslation` snapped to `0`, no accidental Pin/Mute) |
| **Open Row + Vertical Scroll** | `openSwipeID != nil` and user scrolls vertically | People River / Living Horizon; open swipe row auto-closes cleanly | Secondary row swipe |

### Physical-Device Verification Steps (iPhone SE `375×667 pt`, iPad, Pixel 6)
1. Park People River at `scrollOffset == 0` (`1×`). Perform 20 diagonal pulls (`~30°` off vertical) starting directly on top of the pinned `"Me"` row and first contact row: assert `openSwipeID == nil` across all 20 pulls and Horizon unfolds smoothly past `84 pt`.
2. Perform 20 horizontal triage swipes (`Pin`/`Read` and `Mute`/`Archive`) on row #1 while at `scrollOffset == 0`: assert Horizon `headerHeightPt` remains locked at its `1×` resting height (`0 pt` vertical rubber-band jitter).
3. Inside `2×` VipiTown & "The Room", verify horizontal panning/tapping between zone tiles or `Town ↔ Bubbles` never triggers parent navigation pop or underlying People River row swipes.

---

## 3. Room Tethered Composer & Isolated `roomDrafts[peer]` Safety Verification

Juggling 3–5 live friends inside `2×` **VipiTown & "The Room"** above one shared bottom composer must make wrong-recipient sends mechanically impossible:

1. **Draft Stashing Proof:** Focus **Maya**'s bubble → type `"private surprise party note"` (do not send) → tap **Alex**'s bubble.
   - **Pass Criteria:** Composer text clears immediately to `""` (or Alex's prior draft); Maya's avatar displays the saved-draft pencil badge (`savedDraftPeers.contains(maya)`); curved Guava/Ink visual tether connects **Alex**'s bubble to the composer border; composer placeholder reads `"Message Alex…"`; Send pill embeds **Alex**'s circular avatar; light selection haptic fires.
2. **Voice-Note Draft Isolation:** Record/lock a voice draft on Maya → tap Alex → assert voice draft pauses and stashes under `roomDrafts[maya]` without attaching to Alex's send action.
3. **1:1 E2EE Vault Unity:** Send `"Train delayed 10m"` to Alex from `2×` The Room → tap `"Expand full chat →"` (or collapse to `1×` People River and open Alex's thread) → assert the message appears as a standard LibSignal 1:1 `MessageVault` timeline bubble with zero duplicate "Room DB" storage.
4. **Sign-Out / Erasure Wipe:** Trigger sign-out or `AccountDeletion.eraseLocal` with unsent drafts in `roomDrafts` → assert `roomDrafts` is wiped `100%` clean in memory and on disk.

---

## 4. Accessibility (`VoiceOver` / `TalkBack`) & Dynamic Type `AX3` (`XXXL`) Protocol

### 4.1 Equal Non-Gesture Reachability (Zero Hidden Gestures)
- **Screen-Reader Actions on Horizon Header (`0×` & `1×`):**
  - Exposes explicit accessibility label (*"Living Horizon, 2 friends around, Japanese practice"*) + custom rotor/actions: **`"Expand real-time stage"`** (`0×/1× → 2×`) and **`"Switch practice language"`**.
  - Inside `2×`, exposes **`"Collapse to people river"`** (`2× → 1×/0×`, restoring exact prior focus & scroll offset) and Android `BackHandler` / iOS Escape dismissal.
- **Focus Order Linearization:**
  1. `0× / 1×` Horizon sky bar
  2. People River rows (`"Me"` personal vault squircle → optional `Wayfinder` local-service squircle → 1:1 & Groups v2 human circles)
  3. Bottom Universal Omnibar text field
  4. `[ ⊞ ]` Live Capability Atlas button (`44×44 pt` / `48×48 dp` minimum touch target)
- **Room Bubble Announcement (`2×`):** Each active friend bubble groups avatar + zone + freshness + latest immersed message into one coherent announcement (*"Alex, In Transit, active now. Latest message: Train delayed 10 minutes. Double-tap to target composer to Alex; custom actions: Expand full chat, Walkie burst, Nudge."*).

### 4.2 Dynamic Type `AX3` (`Accessibility XXXL`) on Compact `375×667 pt` iPhone SE
- At `DynamicTypeSize.accessibility3` (iOS) and `fontScale = 2.0` (Android Pixel 6):
  - `0×` sky bar wraps/truncates zero critical controls (wordmark collapses gracefully to compact `VipiMark` icon; language pill moves cleanly when `languageFitsToolbar == false`, preserving `HomeView.swift` width-measurement discipline).
  - At least `3.5` People River rows remain visible above the docked Omnibar at `1×` on iPhone SE (`375×667 pt`).
  - Inline `"Me"` Tier 1 cards, disambiguation chips, and journal cue chips switch automatically from horizontal `HStack`/`Row` to vertical `FlowRow`/stacked pills with zero clipped text or `< 44 pt` hit targets.

---

## 5. Right-to-Left (`ar` Arabic & `he` Hebrew) Verification Matrix

Run with OS/app locale set to **`ar`** and **`he`**, and separately with OS locale `en` + practice language `ar` / `he`:

1. **Horizon Header & Omnibar Mirroring:**
   - `VipiMark` mirrors to leading (right) edge; Avatar/profile anchor sits on trailing (left) edge; `[ ⊞ ]` Live Capability Atlas sits on trailing (left) side of the Omnibar.
2. **Swipe & Navigation Edge Mirroring:**
   - Right-edge `[355..375 pt]` on a `375 pt` screen is reserved for `SYSTEM_BACK_EDGE` interactive pop (`LivingHorizonPhysics.classifyTouchAxis(..., isRightToLeft: true)`).
   - `HomeInboxSwipeRow` mirrors leading (`Pin` / `Read`, swipe right-to-left in RTL) and trailing (`Mute` / `Archive`, swipe left-to-right in RTL) trays seamlessly.
3. **Bidi Literal Integrity in `"Me"`:**
   - Arabic immersed receipts containing LTR clock ranges, handles, and hashtags (e.g., `✓ تم ضبط وقت الهدوء على 11:00 PM – 7:00 AM`, `@maya_c`, `#tokyo`) preserve exact token order without mangled colons, flipped AM/PM spans, or swallowed `@`/`#` prefixes.

---

## 6. `"Me"` Zero-Separation Immersion & Deterministic NLU Acceptance Criteria

1. **Zero UI-Locale Islands:**
   - With `knownLanguage = "en"` and `targetLanguage = "ja"` (or any of the 14 curated Day-1 locales: `en`, `es`, `fr`, `de`, `it`, `pt`, `ja`, `ko`, `zh`, `ar`, `hi`, `ru`, `tr`, `sw`), **every** visible surface inside `"Me"` renders in active Shallow/Deep immersion: user journal entries, `"Me"` prompts, disambiguation buttons, 1-line collapsed receipts (`✓ おやすみ時間を 11:00 PM – 7:00 AM に設定`), cue chips (`チェックリスト作成`, `リマインド`), timeline day dividers, and composer placeholder (`メモを書くかVipiを調整…`).
2. **Universal Hold-to-Reveal Safety Net:**
   - Pressing and holding anywhere on the `"Me"` timeline sets `isHoldingToReveal = true`, revealing `knownLanguage` across **all** visible journal bubbles, bot cards, receipts, cue chips, and buttons simultaneously within `<= 1` frame (`16 ms`), and restoring `targetLanguage` cleanly on finger release.
3. **Capture-First Narrative Guard (Zero Scolding, Zero False Hijacks):**
   - Freeform journal entries containing clock times, routine words, or destructive verbs in reflective prose (e.g., *"couldn't sleep 11 to 7 last night, was exhausted"*, *"thinking about whether to delete my old social accounts"*) **always** save immediately as encrypted local `me-chat-*` journal entries with **zero** `"I didn't understand"` replies and **zero** unintended vault setting mutations.
   - Pure reflections emit `0` cue chips (quiet silence); actionable braindumps emit `<= 2` deterministic chips (`Make checklist`, `Remind me`, `Open chat: {TrustedFriend}` — strictly excluding untrusted Message Request peers).
4. **100% Offline & Zero-Quota Canned Chrome:**
   - Enable Airplane Mode on Pixel 6 and iPhone SE → execute multi-turn teaching (`"when I say shh, mean pause my routine tonight"` → `"shh"` → `"undo"`), slot-generalized frame induction (`"11-7 bed"` → `"12-8 bed"`), 15-step Undo, and journal capture: assert `< 1 ms` engine turn latency, `0` network sockets opened, and canned `"Me"` prompts/receipts never consume rolling 24-hour free immersion slots.
5. **Cryptographic & Trust Honesty in Omnibar:**
   - Routing `"wayfind ..."` from the Omnibar opens `Wayfinder` with its explicit non-E2EE squircle badge (`Local Service · Not E2EE · Zero Server Location History`), visually distinct from `"Me"` (encrypted local vault squircle) and 1:1/Group E2EE human circle avatars.

---

## 7. `"I'm Around"` TTL, `LocalPresenceArbiter` & Widget Auto-Decay Verification

1. **3-Tier Deterministic Precedence (`Manual Exception > Settled Geofence > Unified LocalRoutine`):**
   - Configure `LocalRoutine` downtime `23:00–07:00` (`sleeping`). At `23:30`, tap **`"I'm Around · 1h"`** (`cafe`) in `2×` Horizon or on the Home-Screen Widget: assert active zone switches immediately to `cafe` (`sourceTier = "manual_exception"`, `aroundUntilMs = now + 1h`).
   - Advance/reach `expiresAtMs`: assert status decays automatically to active settled geofence or `sleeping` routine with **zero** stuck `"At a café"` state.
2. **3-Minute Geofence Anti-Flapping Dwell (`180,000 ms`) & Zero Coordinate Leak:**
   - Simulate brief `90 s` geofence entry/exit jitter: assert `LocalPresenceArbiter` holds steady on `default_routine` without broadcasting flapping transitions.
   - Sustained `>= 3 min` dwell transitions zone cleanly; inspect outgoing Sender Key plaintext before `groupEncrypt` to verify **only** `{ zone, vibe, around_until_ms, micro_note }` is serialized (**zero** `lat`, `lon`, `radius_m`, or full routine timetable).
3. **Symmetric Visibility (Anti-Lurk Law):**
   - Toggle **`"Pause VipiTown (Quiet)"`**: assert `emitsBroadcast == false` AND `canViewLivePeerOccupancy == false` (live peer zone occupancy dims/hides locally while paused, leaving only explicit `open_door` invitations visible).
4. **Zero-Vault-Key Widget & Zero-Budget Auto-Decay:**
   - Verify iOS `ToggleRoomAvailabilityIntent` (`openAppWhenRun = false`) and Android Glance `ActionCallback` execute inside the main app process (Widget Extension holds **zero** `MessageVault` / Signal keys, reading only sanitized `widget-room.json`).
   - Verify `LocalPresenceArbiter.buildWidgetAutoDecaySchedule` pre-schedules deterministic `+15m`, `+30m`, and exact `aroundUntilMs` `TimelineEntry` snapshots so expired friends fade out on the Home Screen on schedule with **zero** background network requests or extra `WidgetKit` reload budget spent.

---

## 8. Integration Note for Android `:app` Wiring

`"horizon"`, `"mebot"`, and `"alonetime"` are registered in `PURE_CORE_ONLY_PACKAGES` in `scripts/check-android-architecture.py`, and both `qa/protocol/me-bot-intents-v1.json` and `qa/protocol/alone-time-vectors-v1.json` are registered in `scripts/prepare-client-source.py` so `:app` and `Vipi` can wire directly onto the pure-core spines cleanly.
