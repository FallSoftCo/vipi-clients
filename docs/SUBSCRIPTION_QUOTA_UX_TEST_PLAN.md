# Phase 0 Subscription & Rolling 24-Hour Immersion Quota — UX & Physical Hardware Test Plan

This document specifies the cross-platform UX, privacy, billing compliance, offline entitlement verification, and physical-hardware qualification matrix for Vipi's **Rolling 24-Hour Free Immersion Quota (`100/24h`) + Optional Annual Unlimited Immersion Subscription (`vipi.immersion.annual`)** across Android (`co.fallsoft.vipi.quota`) and iOS (`VipiCore`).

---

## 1. Non-Negotiable Product, UX & Privacy Invariants

| Invariant | Canonical Rule | Shared Vector / Code Anchor |
| :--- | :--- | :--- |
| **All core & social features free** | Ordinary E2EE 1:1 & Groups v2 chat, encrypted voice calls, `.vipihistory` backups, **Etiquette**, **Custom Notification Sounds**, **Universal OS Share Target**, **`"Me"` Mode**, **Offline Grammar `0×→2×`**, **Built-In Vipi Keyboard**, **Alone Time**, and **VipiTown** are **never** gated by the immersion quota | `ImmersionQuotaCore.evaluateFreeFeatureAccess` / `VipiFreeFeature` |
| **Free immersion allowance** | **`100` unique countable items per rolling 24-hour (`86,400,000 ms`) sliding window**, free forever (no free trial needed — `100/24h` free forever *is* the trial) | `ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT` (`100`) / `ROLLING_WINDOW_MS` |
| **Zero visible `X/100` meter** | **`showVisibleMeter == false`** across all inbox, chat, composer, browser, OCR, and `"Me"` surfaces — no countdown badge or progress bar ever renders | `ImmersionQuotaPolicy.SHOW_VISIBLE_METER` |
| **Local-only zero-telemetry storage** | Ring buffer (`<= 100` entries) and behavioral trend numeric aggregates (`<= 30` daily buckets, ~1–2 KiB, zero message text, zero peer/contact identifiers) live strictly inside encrypted local `MessageVault` — zero server-side translation telemetry | `QuotaPersistentState` / `QuotaPersistentCodec` |
| **Monotonic `ServerClock` rollback guard** | High-water `lastObservedServerMs` (`effectiveNowMs = max(deviceNowMs, lastObservedServerMs)`) + active entry timestamp guard ensure setting the device clock backward **never** resurrects expired capacity or resets the window | `ImmersionQuotaCore.resolveEffectiveClock` |
| **Silent hard pause at `101+`** | The `101st` new unique item enters **`SILENT_PAUSE`** with zero immediate popup, zero composer banner, and zero fake failure copy; text remains cleanly readable in its original language until the user explicitly initiates an immersion intent | `QuotaEvaluationOutcome.SILENT_PAUSE` / `OPEN_PREFETCHED_CHECKOUT` |
| **Annual SKU & storefront pricing** | Canonical SKU **`vipi.immersion.annual`** (Google Play `basePlanId = "annual"`), regional PPP storefront `displayPrice` / `ProductDetails` authoritative (never hardcoded currency strings), annual billing terms prominent (`>=` any subordinate monthly equivalent), compliance footer (`Restore · Terms · Privacy · Not now`) | `ImmersionQuotaCore.validateCheckoutSheet` |
| **Desktop & legacy entitlements** | **`vipi-desktop`** is always free; `"immersion_unlimited"`, legacy `"base"`, and legacy `"bot_mini"` entitlements bypass the 100/24h cap immediately | `ImmersionQuotaCore.resolveEntitlement` |
| **Offline resilience** | Locally verified store-signed JWS / purchase token + **72-hour (`259,200,000 ms`) provider/backend outage grace** prevent paying subscribers from hitting false limits offline or during relay maintenance | `ImmersionQuotaPolicy.OUTAGE_GRACE_MS` / `OfflineSignedJwsEntitlement` |
| **Backup exclusion & erasure** | All `immersion-quota-*` and `immersion-trend-*` vault records are stripped from `.vipihistory` exports and wiped atomically on `AccountDeletion`, sign-out, and device replacement | `ImmersionQuotaCore.shouldExcludeFromHistoryBackup` / `wipeOnAccountErasure` |

---

## 2. Rolling 24-Hour Sliding Window & Clock-Rollback Qualification

1. **Smooth per-slot 24h sliding expiry (zero midnight double-dipping):**
   - Immerse 40 unique messages at `22:00` local time and 60 unique messages at `23:30` local time (`usedInWindow = 100`).
   - Advance past `00:01` local midnight (and `00:01 UTC`): confirm **`0` slots reset at midnight** (`usedInWindow` remains `100`).
   - At `22:00 + 23h 59m 59.999s` (`+86,399,999 ms`): confirm all 100 entries remain active.
   - At exact `22:00 + 24h 00m 00.000s` (`+86,400,000 ms`): confirm the 40 oldest slots smoothly expire (`usedInWindow = 60`, `remainingFreeInWindow = 40`), while the 60 entries from `23:30` remain active until `23:30 + 24h`.
2. **Monotonic `ServerClock` backward clock-rollback defense:**
   - Sync with `vipi-backend` over authenticated HTTPS (`ServerClock` records `lastObservedServerMs`), then fill `100/100` unique immersions.
   - Disable automatic OS date/time and manually wind the physical device clock backward by `-1 hour`, `-48 hours`, and to `1970`:
     - Verify `rollbackClamped == true`, `usedInWindow == 100`, and `101st` message still enters `SILENT_PAUSE`.
     - Verify offline backward rollback (Airplane Mode enabled before winding clock below `entry.immersedAtMs`) never evicts active ring entries (`effectiveNowMs >= entry.immersedAtMs` guard).
   - Restore automatic OS network time: confirm normal 24h sliding expiry resumes without corrupting ring timestamps.

---

## 3. Exact Counting Matrix (Zero Double-Counting, Zero False Charges)

Verify every row below on physical Android and iOS hardware with `MessageVault` inspection:

| User Action / Surface | Expected Quota Charge | Required Verification |
| :--- | :---: | :--- |
| **New 1:1 E2EE chat message immersed** (Shallow or Deep) | **`+1`** (once per `messageId`) | Scroll away and back 10 times -> still `1` total entry; original `immersedAtMs` unchanged |
| **NSE background preview -> foreground chat open** | **`<= 1`** total | Same `messageId` deduplicated across extension/foreground handoff |
| **New Groups v2 message immersed** | **`+1`** (once per `groupId/messageId`) | Re-opening group thread or syncing history charges `0` additional units |
| **New `"Me"` user journal message immersed** | **`+1`** (once per journal bubble ID) | Editing/re-viewing or canned `"Me"` bot prompts/receipts charge `0` |
| **Photo Vision OCR** | **`+1` per photo** (`photo_ocr`) | Panning, zooming, copying text, or re-opening the same photo within 24h charges `0` |
| **In-App Immersion Browser** | **`+1` per page** (`browser_page`) | Scrolling, Reader Mode reflow, or tapping words on the same page navigation charges `0` |
| **Audio playback / word pronunciation tap** | **`0`** | Works freely even when `usedInWindow == 100` on already-immersed bubbles |
| **Hold-to-reveal native text** | **`0`** | Instant native reveal works at `0..100` and during `SILENT_PAUSE` |
| **Script / romanization / Shallow↔Deep toggle** (counted bubble) | **`0`** | Toggling script or depth on an already-counted message never charges a 2nd unit |
| **`LiveComposerLens` keystroke draft preview** | **`0`** | Typing, pausing, and editing live composer previews never consumes quota slots (even at `100/100`) |
| **Canned `"Me"` prompts, cue chips & system receipts** | **`0`** | System-authored immersed chrome in `"Me"` never charges user quota |
| **Offline Grammar `0× → 1× → 2×` zoom** | **`0`** | Tapping Grammar on an already-counted or resting message never double-counts or blocks at `100/100` |
| **Already-in-target-language message / `.vipihistory` import** | **`0`** | Messages needing zero translation and imported `.vipihistory` archives charge `0` |
| **Missing offline language model / translation failure** | **`0`** | Shows honest missing-model download prompt or retry notice; counts `+1` **only** if retry succeeds |

---

## 4. Silent Hard Pause vs. Honest Missing-Model Copy & Zero-Meter UX

1. **Zero visible `X/100` meter audit:**
   - At `0`, `1`, `50`, `99`, and `100` immersions used, inspect Living Horizon, 1:1 Chat, Groups v2, `"Me"`, Photo Vision OCR, Immersion Browser, and Settings on compact (`375×667` iPhone SE, AX3 Dynamic Type, RTL Arabic) and Android (`Pixel 6`, 200% font scale): confirm **zero `X/100` counter, progress ring, or countdown warning banner** exists anywhere.
2. **Silent arrival of `101+` messages (`SILENT_PAUSE`):**
   - At `100/100` used on a `free` account, receive 5 new incoming messages (`101..105`) from a friend while actively reading the conversation:
     - Messages `101..105` render immediately and cleanly in their original source text.
     - **Zero modal sheet, zero toast, and zero fake error banner** interrupts the active conversation.
     - Messages `1..100` above them retain full audio playback, hold-to-reveal, script toggle, and Grammar `0×→2×`.
3. **Intent-triggered `<30s` checkout & `[Not now]` anti-nag suppression:**
   - Tap message `102` explicitly to immerse (or open Photo Vision OCR / Immersion Browser while at `100/100`):
     - Pre-fetched native one-sheet checkout opens instantaneously (`< 250 ms` UI presentation, `< 30s` end-to-end biometric purchase completion).
   - Tap **`Not now`** to dismiss the sheet:
     - Confirm `checkoutDismissedInPauseWave == true`: paused `101+` bubbles show a subtle, calm paused indicator glyph (never a broken-model error icon), and casual taps on `101+` bubbles do **not** spam repeat popups during that pause wave.
     - Confirm tapping the explicit paused upgrade chip directly (`bypassPauseWaveSuppression == true`) still opens the checkout sheet whenever the user chooses.
   - Wait for 1 rolling-24h slot to expire (`usedInWindow` drops to `99`):
     - Confirm older paused bubbles `101..105` do **not** silently burn the reopened slot in the background; tapping `102` immerses `102` (`+1` unit -> `100/100`) and resets the pause wave cleanly.
4. **Anti-"broken app" honesty check (missing offline pack at `100/100`):**
   - At `100/100` used, switch practice language to an undownloaded offline Bergamot / ML Kit pack:
     - Confirm Vipi surfaces the **honest missing-model download prompt** (`HONEST_MODEL_OR_FAILURE_NOTICE`), never disguising a missing model as a subscription pause or disguising a subscription pause as a translation failure.

---

## 5. `<30s` Native One-Sheet Checkout, StoreKit 2 & Google Play Billing Qualification

### 5.1 Physical iOS Hardware (iPhone SE & iPad — StoreKit 2 Sandbox)
1. **Background `Product.products(for: ["vipi.immersion.annual"])` pre-fetch:**
   - Confirm product metadata is pre-fetched off the main actor so opening the checkout sheet renders localized `Product.displayPrice` on frame 1 with zero loading spinner.
2. **Apple Guideline 3.1.2 / 3.1.1 layout & typography check (`375×667` iPhone SE + AX3 Dynamic Type):**
   - Single primary purchase button launching native StoreKit 2 `product.purchase()` (`Face ID` / `Touch ID`) directly — zero intermediate plan-picker maze, zero free-trial copy.
   - Storefront localized annual price (`Product.displayPrice`, e.g., `$36.00/year` or regional PPP storefront price) rendered at strictly `>=` font size and weight of any secondary monthly equivalent calculation.
   - Footer exposes working **Restore Purchases** (`AppStore.sync()`), **Terms**, **Privacy**, and **Not now** actions without vertical clipping.
   - Direct web billing links stay hidden unless the storefront region and build configuration explicitly permit external purchase links under applicable store rules.
3. **Instant signed-JWS unlock & `101+` backlog drain (`< 15s` end-to-end):**
   - With messages `101..105` paused on screen, tap `103` -> complete Face ID / Touch ID sandbox purchase:
     - Verify local `VerificationResult<Transaction>.verified` JWS unlocks `"immersion_unlimited"` **immediately on-device** before backend webhook round-trip completes.
     - Verify `unlockAndDrainPausedBacklog` immediately immerses tapped message `103` first, followed by visible paused bubbles `101, 102, 104, 105` in deterministic order, while `vipi-backend` reconciliation completes asynchronously.

### 5.2 Physical Android Hardware (Pixel 6 — Play Billing Library + RTDN)
1. **Pre-fetched `ProductDetails` (`vipi.immersion.annual`, `basePlanId == "annual"`):**
   - Confirm `queryProductDetailsAsync` pre-caches the `"annual"` base plan offer token so `launchBillingFlow` starts immediately from the single primary CTA.
   - Verify localized `formattedPrice` across Band A / Band B / Band C test accounts (zero hardcoded `"$36/year"` strings).
2. **Instant purchase acknowledgment, RTDN lifecycle & process-death resilience:**
   - Complete sandbox purchase via Play Billing sheet -> verify immediate local unlock + immediate immersion of tapped bubble & visible `101+` backlog, followed by `vipi-backend` purchase-token verification and acknowledgment.
   - Test Play Console sandbox renewal, cancellation, expiration, and refund/revocation RTDN events:
     - On natural expiry (with reachable backend), account reverts cleanly to `100/24h` free immersion while keeping 100% of message history, `.vipihistory` export, and all social/chat features intact.

---

## 6. 72-Hour Outage Grace & Offline Signed Entitlement Resilience

1. **Airplane Mode / offline subscriber check:**
   - Purchase `"vipi.immersion.annual"` on physical iPhone SE and Pixel 6, immerse `> 150` messages, then enable Airplane Mode and cold-restart the app:
     - Confirm locally verified StoreKit 2 JWS / cached signed entitlement resolves `hasUnlimitedImmersion == true` (`offline_signed_jws`) — paying subscribers **never** hit a `100/24h` wall on a flight or subway.
2. **Simulated `vipi-backend` / store-provider outage (`<= 72h` vs `> 72h`):**
   - With backend unreachable and cached lease timestamp `36h` and `72h` (`259,200,000 ms`) past nominal refresh expiry: confirm `outage_grace_72h` preserves uninterrupted unlimited immersion.
   - Advance past `72h + 1ms` (`259,200,001 ms`) without a valid unexpired local signed JWS: confirm grace expires cleanly (`outage_grace_expired`) to the standard `100/24h` free allowance without crashing or locking chat.
3. **Tamper & cross-account replay rejection:**
   - Verify corrupted JWS signature (`jws_signature_invalid`), mismatched `appAccountToken` / user ID (`jws_account_mismatch`), non-subscription consumable SKU (`jws_unsupported_product`), and refunded/revoked transaction (`entitlement_revoked`) all fail closed to `free_tier_100_per_24h`.

---

## 7. Local Behavioral Trend Advisor (`ImmersionTrendAdvisor`) Qualification

1. **Calm idle-break gating (`HomeView` `considerChatIntervention` & quiet `"Me"` turn):**
   - Seed an engaged 14-day local aggregate (`accountAge >= 5 days`, `activeDays14d >= 5`, `valueScore >= 0.62`, e.g., 9 of 14 active days with accelerating `ema_7d` and audio/reveal/script depth):
     - Confirm reflective prompt **never** fires mid-conversation, while typing, during Alone Time / Etiquette quiet windows, during onboarding, during `AccountDeletion`, for Guest accounts, on `vipi-desktop`, or right after a translation/network error.
     - Navigate back from a conversation to a calm idle inbox break (`700 ms` settle) or quiet `"Me"` turn: confirm calm reflective card appears at most once per session with zero fake urgency (`[See unlimited]` / `[Not now]` / `Don't ask again`).
2. **Escalating anti-nag backoff (`7d -> 21d -> 45d -> permanent`):**
   - Dismissal 1 (`Not now`): suppressed for exact `7 days` (`604,800,000 ms`).
   - Dismissal 2 (`Not now`): suppressed for exact `21 days` (`1,814,400,000 ms`).
   - Dismissal 3 (`Not now`): suppressed for exact `45 days` (`3,888,000,000 ms`).
   - Dismissal 4 (`Not now`) **or** 1st `Don't ask again`: sets `permanentlySilenced = true` (`PERMANENT_SILENCE`) forever.

---

## 8. `.vipihistory` Backup Exclusion & Atomic `AccountDeletion` Wipe

1. **`.vipihistory` export/import hygiene:**
   - Fill `85` quota ring entries and `14` daily trend aggregates, export an encrypted `.vipihistory` archive, and inspect exported record kinds/keys:
     - Confirm `immersion-quota-*`, `immersion-trend-*`, `immersion-pause-*`, and `immersion-entitlement-*` records are **100% excluded** from the backup archive while encrypted chat and `"Me"` journal history round-trip intact.
2. **Atomic `AccountDeletion`, sign-out & device replacement erasure:**
   - Trigger `AccountDeletion` (and repeat for sign-out and device replacement) on physical Pixel 6 and iPhone SE:
     - Verify all 6 local quota/trend vault keys (`immersion-entitlement-cache-v1`, `immersion-pause-state-v1`, `immersion-quota-ring-v1`, `immersion-quota-state-v1`, `immersion-trend-aggregates-v1`, `immersion-trend-backoff-v1`), `ServerClock` anchor state, and paused backlog queues are atomically wiped to zero residual bytes.
