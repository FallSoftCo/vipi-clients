# Card: Calls, PushKit, CallKit & Android FGS

Covers **8 bugs**: `I13.1`, `I13.2`, `I15.3`, `A12.1`, `A12.2`, `A15.3`, `A15.4`, `A15.5`.
Root cause: Headless incoming calls cross OS wakeups, async tasks, permissions, and account transitions. Partial fixes left async tasks missing `resetEpoch`, untyped `startForeground` fallbacks, volatile hangup queues, and scattered push-eligibility predicates.

## Bugs & Origins

| KB ID | Origin | Intro SHA -> Fix SHA | Failure |
| :--- | :--- | :--- | :--- |
| `KB-IOS-I13.1` | `FEATURE_WAVE_ADDITION` | `8f54bbc7` -> `d118f3a1` | Cold-launch PushKit ghost ring: missing remaining-TTL check and ring-timeout timer cancellation. |
| `KB-IOS-I13.2` | `ORIGINAL_IMPL` | `385f4c65` -> `d118f3a1` | `requestAuthorization` requested `[.alert, .sound]` without `.badge`, silently dropping app badge permission. |
| `KB-IOS-I15.3` | `RC_FIX_REGRESSION` | `d7ea5fd2` -> `01333bbe` | `RC6-I4` added `resetEpoch` but missed capturing/checking `requestResetEpoch` in `startVoipWatchdog`, `startVoipResolutionTask`, and `handleResolvedHeadlessOffer`. |
| `KB-AND-A12.1` | `FEATURE_WAVE_ADDITION` | `55b0272a` -> `95972471` | **P0** `CallForegroundService` 2-arg `startForeground(id, notif)` fallback on missing mic permission crashed API 34+ with `MissingForegroundServiceTypeException`. |
| `KB-AND-A12.2` | `FEATURE_WAVE_ADDITION` | `55b0272a` -> `95972471` | Lock-screen / background call `turnFromFallback` lacked pre-ring TURN warmup lease & await, dropping calls to STUN-only. |
| `KB-AND-A15.3` | `FEATURE_WAVE_ADDITION` | `9cc03b54` -> `b78f3259` | Headless lock-screen `HANGUP(DECLINED/MISSED)` lived only in volatile `pendingOutboundSignals`, wiped by `.clear()` on teardown. |
| `KB-AND-A15.4` | `FEATURE_WAVE_ADDITION` | `89feb870` -> `b78f3259` | `ensurePushRegistered()` set `FirebaseMessaging.getInstance().isAutoInitEnabled = true` unconditionally, bypassing opt-out. |
| `KB-AND-A15.5` | `RC_FIX_REGRESSION` | `bae1f103` -> `b78f3259` | `RC6-A4` added calls-only `isPushRegistrationAllowed` but left `recoverRetiredRegistration()` checking old `allowed(context)`. |

## Wrong Shortcut vs. Required Invariant
- **Wrong shortcut:** Adding `resetEpoch` or `isPushRegistrationAllowed` to 1 entry point, using 2-arg `startForeground()` as a permission fallback, or storing terminal `HANGUP`s in a clearable in-memory list.
- **Required invariant:**
  - Capture and re-verify `resetEpoch` across **every** async watchdog, resolution, and handoff task after `providerDidReset`.
  - On Android API 34+, **every** `startForeground(` call specifies a typed `foregroundServiceType` (never 2-arg fallback).
  - Persist terminal call `HANGUP(DECLINED/MISSED)` in a durable headless flush queue separate from volatile `pendingOutboundSignals`.
  - Route **all** FCM registration/auto-init/recovery callers through one `isPushRegistrationAllowed` predicate.

## Stop & Check Before Editing
1. If touching `resetEpoch` or CallKit handoff, did you audit `startVoipWatchdog`, `startVoipResolutionTask`, and `handleResolvedHeadlessOffer` (all async siblings)?
2. Does any Android path call 2-arg `startForeground(id, notif)` or clear `pendingOutboundSignals` while a headless decline/missed `HANGUP` is unacked?
3. If editing push registration or recovery, are `ensurePushRegistered`, `recoverRetiredRegistration`, and `isAutoInitEnabled` all gated by the single eligibility predicate?

## Verification
- Property tests for CallKit `resetEpoch` cancellation, TURN lease warmup, and headless `HANGUP` durability.
- Physical iPhone SE locked cold-launch PushKit test + Pixel 6 lock-screen call/decline/miss & mic-denied FGS test.
