# Vipi Alone Time — Restorative Downtime Guardian UX & Hardware Test Plan

## 1. Purpose & Architectural Guardrails

**Vipi Alone Time** (the trailing sideways step off `-1 "Me"`, stepping off the endless scroll into restorative stillness) protects restorative downtime without surveillance, shame, or duplicate scheduling state. Instead of leaving users in an empty vacuum after interrupting a scroll loop, Alone Time pairs **Etiquette** messaging silence with concrete, user-chosen restorative off-ramps inside Vipi.

### Non-Negotiable Architecture & Privacy Invariants
- **Single Unified Routine & Delivery Engine:** Alone Time reuses `LocalRoutineSchedule`, `LocalRoutineEngine`, and `EtiquettePolicy.resolve` directly (`co.fallsoft.vipi.alonetime.*` / `VipiCore/AloneTime/*`). There is zero duplicate routine scheduler or notification-hold database.
- **Cross-Platform Golden Truth:** Both Android (`:core:test`) and iOS (`VipiCoreTests`) assert 100% parity against [`qa/protocol/alone-time-vectors-v1.json`](../qa/protocol/alone-time-vectors-v1.json) (`104` deterministic golden vectors).
- **Zero Server Surveillance:** Watched-app drift monitoring, quick-check passes, and `"Moments Kept"` reflections are **100% local on-device**. Vipi never transmits app package names, bundle IDs, screen-time logs, or scroll-drift counts to any server.
- **Zero Feed-Scraping or Screen-Recording AI:** Off-ramps on the Alone Time Shelf accept only internal Vipi media queue IDs, curated offline hobby presets, and short BCP-47 language tags for 3-minute immersion/grammar bites. Arbitrary URLs, web feeds, and screen capture are rejected fail-closed.
- **Two-Tier Decoupled Rollout:**
  - **Tier 1 (Zero Special OS Permissions — Ships First):** Manual toggle & `LocalRoutine` auto-activation, Lock Screen Live Activity (iOS) / calm ongoing card (Android), Etiquette ping hold with `0..2` VIP bypass, de-saturated Sanctuary Mode, pre-committed Alone Time Shelf (`0..3` items), and local `"Moments Kept"` reflection ledger.
  - **Tier 2 (Opt-In OS Guardian — Decoupled Entitlement Track):** iOS `FamilyControls` / `DeviceActivityMonitor` (+ optional `ManagedSettingsStore` soft shield) and Android `PACKAGE_USAGE_STATS` (`UsageStatsManager`) + window-scoped `specialUse` foreground service (+ optional `SYSTEM_ALERT_WINDOW` soft pause card; **never `AccessibilityService`**).

---

## 2. Tier 1 UX Craft & Functional Verification Gates

### 2.1 Anti-Guilt Copy & Localization Audit
| Check ID | Requirement | Pass Criteria |
| :--- | :--- | :--- |
| **T1-COPY-01** | Zero shame, failure, or time-wasted phrasing across all 14 supported locales | Automated string-catalog grep and human review confirm zero occurrences of punitive copy (*"wasted"*, *"failed"*, *"broke your streak"*, *"streak lost"*, *"bad habit"*, *"relapse"*). All prompts use calm, action-first invitations (*"10 min in — want to drop into your queued tracks or grab your book?"*). |
| **T1-COPY-02** | Zero punitive streak counters in UI or storage schema | `MomentsKeptLedger.parseLocalJson` fails closed (`null`) if any JSON contains `current_streak`, `broken_streaks`, `missed_days`, or `failed_sessions`. UI displays non-punitive cumulative or weekly joy summaries only (*"Moments Kept"*). |
| **T1-COPY-03** | 14-locale layout & RTL integrity | Verify string expansion and bidirectional time formatting (`"Alone Time until 22:30"`) across `ar`, `fa`, `he`, `ur` (RTL) and `de`, `es`, `fr`, `hi`, `id`, `ja`, `ko`, `pt-BR`, `th`, `zh-Hans` without clipping or badge overlap at 200% font scale. |

### 2.2 Guilt-Free 1-Tap Early Exit & Anti-Nag Cooldown
| Check ID | Scenario | Expected Behavior & Latency Gate |
| :--- | :--- | :--- |
| **T1-EXIT-01** | 1-tap early exit from `ACTIVE`, `QUICK_CHECK_PASS`, or `RE_ENTRY_REFLECTION` | Single tap exits Sanctuary Mode in `< 100 ms` main-thread frame time with **zero confirmation dialogs**, **zero guilt prompts**, and **zero countdown delays** (never traps the user). |
| **T1-EXIT-02** | Automatic 30-minute anti-nag cooldown & routine suppression | Early exit transitions to `COOLDOWN` (`1,800,000 ms`), resets `driftCountInWindow` and `quickChecksUsedInWindow` to `0`, projects `PAUSE_ROUTINE` onto `LocalRoutineSchedule` so held chat alerts resume immediately, and suppresses automatic re-activation for the remainder of that dismissed routine block while allowing the next day's scheduled block to activate normally. |
| **T1-EXIT-03** | Manual re-entry during active cooldown | Explicit user manual toggle during `COOLDOWN` honors user intent immediately and enters `ACTIVE` without waiting for cooldown expiry. |

### 2.3 Sanctuary Mode Palette Legibility & Accessibility
| Check ID | Surface & Accessibility Dimension | Pass Criteria |
| :--- | :--- | :--- |
| **T1-SANC-01** | Warm de-saturated palette contrast (Light & Dark themes) | WCAG 2.2 AA contrast verified (`>= 4.5:1` for primary/secondary body text, `>= 3.0:1` for interactive controls and folded-chat pill) in both Light and Dark Sanctuary palettes on calibrated OLED (Pixel 6) and LCD (iPhone SE). |
| **T1-SANC-02** | Unread badge suppression & non-urgent chat folding | When `phase.isSanctuaryActive == true`, numeric unread badges are hidden across Living Horizon; non-urgent direct and group threads fold into a single calm summary row while `"Me"`, validated `0..2` VIP threads, and active urgent-knock breakthrough threads remain directly visible. |
| **T1-SANC-03** | Coarse VipiTown ambient presence privacy | When ambient sharing is enabled, `"alone_time_until"` is rounded to `15m` or `30m` boundaries (never in the past while active, extended cleanly across chained overnight `DOWNTIME` blocks). Disabling ambient sharing or entering `COOLDOWN`/`INACTIVE` emits `preset = "none"` and `aloneTimeUntilMs = null`. Zero private shelf or app-usage details ever appear in presence payloads. |
| **T1-SANC-04** | Screen reader & Reduce Motion compliance | VoiceOver (iOS) and TalkBack (Android) announce folded chat count and 1-tap exit control as top-level actions; `UIAccessibility.isReduceMotionEnabled` / `ANIMATOR_DURATION_SCALE == 0` replaces cross-dissolve and breathing scale animations with instant calm opacity transitions. |

### 2.4 VIP Bypass vs. Trust & Security Hard Gates
| Check ID | Live Cross-Platform Scenario (Android ↔ Backend ↔ iOS) | Expected Authoritative Delivery (`EtiquettePolicy.resolve`) |
| :--- | :--- | :--- |
| **T1-VIP-01** | `0..2` VIP hard cap enforcement | Picker and `AloneTimeVipPolicy` accept at most `2` trusted peers; any 3rd peer is rejected (`vip_cap_exceeded`) and held until window end (`receiver_routine_hold`). |
| **T1-VIP-02** | Validated VIP sends standard E2EE message during Alone Time | Immediate `normal` delivery (`vip_routine_bypass`); sender does **not** see receiver hold metadata; repeated rapid bursts still silence custom audio (`sound = none`). |
| **T1-VIP-03** | Configured VIP peer is blocked or triggers unreviewed Signal identity-key change mid-window | Fail-closed `drop` (`blocked_or_identity_changed`), zero notification, zero sound, zero Lock Screen wake. |
| **T1-VIP-04** | Pending message request or pre-auth guest attempts standard send or `urgent_knock` | Fail-closed `gate` (`untrusted_request_gated`), `sound = none`, `interruption = passive`, `isUrgentKnock = false`. |
| **T1-VIP-05** | Non-VIP trusted friend sends normal message during Alone Time | Held silently in `DeferredThreadStateMachine` (`receiver_routine_hold`, `senderSeesHoldStatus = false`) with zero unread dot until Alone Time (and any chained overnight `DOWNTIME`) ends, collapsing burst messages into a single release notification. |

### 2.5 Alone Time Shelf & `"Moments Kept"` Erasure
| Check ID | Verification Target | Pass Criteria |
| :--- | :--- | :--- |
| **T1-SHELF-01** | Bounded `0..3` off-ramp curation & URL/scraping rejection | Shelf accepts up to 3 curated items (`media_queue`, `offline_hobby`, `immersion_bite` `1..5 min`) and rejects `http://`, `https://`, `javascript:`, `www.*`, path traversal `..`, and uncurated hobby tokens (`arbitrary_url_or_unsafe_ref_forbidden` / `unsupported_hobby_preset`). |
| **T1-LEDGER-01** | Non-punitive moment recording & multi-week gap invariance | Sessions lasting `>= 5 min` increment `quietWindowsKept`; exits `< 5 min` or 14-day gaps leave `quietWindowsKept` unchanged with zero penalty. |
| **T1-ERASE-01** | Atomic `AccountDeletion`, primary-device replacement, & `.vipihistory` export | `AccountDeletion` wipes all 6 local Alone Time vault kinds (`alone-time-*`), removes all App Group keys (`alone_time_guardian_snapshot_v1`, `alone_time_shield_state_v1`), stops OS monitors/FGS, and clears any active shields. `.vipihistory` export strips ephemeral `alone-time-session`, `alone-time-cooldown`, and `alone-time-guardian-tokens`. |

---

## 3. Tier 2 Physical Hardware & OS Guardian Qualification Gates

### 3.1 Anti-Habituation & Intention Budget State Machine
- **Escalating Soft Waiting Room:** Verify `1st drift -> 3s`, `2nd drift -> 5s`, `3rd+ drift -> 8s` (hard-capped at `8s`), resetting cleanly back to `3s` after `COOLDOWN` or natural window completion.
- **Non-Repeating Seeded Micro-Interrupts:** Verify deterministic SHA-256 rotation across `4s inhale / 6s exhale` haptic breath (`CoreHaptics` transient/continuous envelope on iOS; `VibrationEffect.createWaveform` on Android with crisp fallback when haptics disabled), 6 curated reflection prompts, and opt-in front-camera Reflection (`front_camera_mirror`, distinct from the `-1 Mirror` avatar customizer — strictly excluded whenever opt-in is `false` or OS camera permission is `denied`). Assert **zero back-to-back modality repeats** and **zero back-to-back reflection prompt repeats** even across intervening breath cues.
- **`"Quick check (5 min)"` Escape Hatch:** Verify `300s` pass pauses Tier 2 distraction nudges while keeping Tier 1 Etiquette message holding active, schedules a single calm 5-minute anchor ping (*"Done with your quick check? Your Alone Time window is still holding."*), and caps automatic passes at `2` per window before showing a gentle reflection prompt (from which 1-tap early exit remains unconditionally available).

### 3.2 Android Physical Device Qualification (Pixel 6 — `arm64`)
1. **Strict Ban on `AccessibilityService`:**
   - Inspect merged `AndroidManifest.xml` (`aapt2 dump xmltree`) to assert zero `android.permission.BIND_ACCESSIBILITY_SERVICE` services exist anywhere in the APK/AAB. Banking apps and Play Protect must report zero accessibility-overlay warnings.
   - `AndroidGuardianHealthPolicy` must return `forbidden_accessibility_rejected` (`shouldRunSpecialUseFgs = false`) if any runtime config attempts to request accessibility hooks.
2. **Window-Scoped `specialUse` Foreground Service & `onTimeout` Resilience:**
   - Verify `ServiceCompat.startForeground` passes explicit `ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE` on API 34+ and that its required persistent notification serves as the calm Alone Time anchor card (with 1-tap *"End Alone Time"* action).
   - Verify the service stops immediately (`stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()`) on transition to `COOLDOWN` or `INACTIVE`.
   - Trigger `Service.onTimeout(int, int)` callback on physical Pixel 6: verify `AndroidGuardianHealthPolicy` transitions immediately to `tier1_fallback_fgs_timeout`, stops FGS within `< 500 ms` (zero `ForegroundServiceDidNotStopInTimeException` crashes in `logcat`), and preserves Tier 1 Sanctuary Mode and Etiquette holds intact.
3. **Battery Saver & Mid-Session Permission Revocation:**
   - Enable Android Battery Saver (`adb shell cmd power set-mode 1` on Pixel 6): verify polling backs off from `15s` to `60s` (`degraded_battery_saver`) and suppresses `SYSTEM_ALERT_WINDOW` overlay cards in favor of a single low-overhead calm notification.
   - Revoke `PACKAGE_USAGE_STATS` mid-session via `adb shell cmd appops set co.fallsoft.vipi GET_USAGE_STATS ignore`: verify immediate crash-free fallback to `tier1_fallback_permission_revoked` (`shouldRunSpecialUseFgs = false`, zero nag-loop redirects to Settings, Tier 1 Sanctuary preserved).
   - Prepare Play Console `PACKAGE_USAGE_STATS` & `FOREGROUND_SERVICE_SPECIAL_USE` declaration walkthrough video demonstrating user-initiated Alone Time activation, distraction off-ramp nudge, and 1-tap revocation before store submission.

### 3.3 iOS & iPadOS Physical Device Qualification (iPhone SE & iPad — `arm64`)
1. **`FamilyControls` Entitlement & SDK Availability Checklist:**
   - Confirm approved `com.apple.developer.family-controls` (`.individual` user-initiated digital-wellbeing scope) provisioning profiles across main app bundle ID and all Screen Time extension targets (`DeviceActivityMonitor`, `ShieldConfiguration`, `ShieldAction`) **before** enabling Tier 2 build flags on the release train.
   - Guard newer `ManagedSettings` / `ShieldActionResponse` symbols (such as `openParentalControlsApp` where SDK-available) behind compile-time `#if canImport(...)` and runtime `#available(...)` checks, falling back cleanly to local notification deep links into the Alone Time Shelf.
2. **`DeviceActivitySchedule` `>= 15 min` Floor & Past-Activity Accounting:**
   - Verify `IosDeviceActivityPolicy.clampSchedule` clamps any `< 15 min` window up to Apple's mandatory `15 min` minimum (`clampedToMinFloor = true`), handles overnight midnight-spanning schedules (`23:15 -> 00:45`), and sets `includesPastActivity = true` on `DeviceActivityEvent`.
3. **Extension Jetsam RAM Ceiling & `0xdead10cc` Lock Isolation (iPhone SE):**
   - Profile `DeviceActivityMonitor` and `ShieldConfiguration` extensions on physical iPhone SE via `xctrace` Allocations / VM Tracker: peak dirty memory must stay `< 6 MB` (well below iOS extension jetsam limits).
   - Static import & symbol audit must confirm **zero `MessageVault`, SQLCipher, libsignal, WebRTC, or ONNX linkages** inside Screen Time extension targets (`0` `0xdead10cc` terminations across 50 rapid lock/unlock + incoming NSE push cycles).
4. **Minimal App Group Snapshot Privacy & Revocation Recovery:**
   - Inspect App Group container file (`alone_time_guardian_snapshot_v1`) on physical iPhone SE: assert `<= 4,096` bytes, `0o600` / `NSFileProtectionCompleteUntilFirstUserAuthentication` attributes, **only 64-char lowercase SHA-256 opaque token digests** (`opaque_token_hashes`), **zero plaintext bundle IDs or app names**, and **zero `MessageVault` / Signal keys**.
   - Revoke Screen Time authorization in iOS Settings while Alone Time is active: verify `AuthorizationCenter.shared.authorizationStatus` observer degrades gracefully to Tier 1 Sanctuary Mode without crashing or losing the active Etiquette message hold.
