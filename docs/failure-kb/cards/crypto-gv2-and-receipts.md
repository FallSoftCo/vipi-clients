# Card: Crypto, Groups v2 & Sealed Receipts

Covers **8 bugs**: `I13.3`, `I13.4`, `I16.4`, `A12.3`, `A12.4`, `A15.1`, `A15.2`, `A15.6`.
Root cause: Twin-platform crypto state machines drifted on one-sided ports (`A15.1`, `A15.2`), overloaded raw bytes/strings (`"identity-change" != nil`), dropped permanent `4xx` handling (ratchet-advancing retries), or added partial-cache acks without looping until drained.

## Bugs & Origins

| KB ID | Origin | Intro SHA -> Fix SHA | Failure |
| :--- | :--- | :--- | :--- |
| `KB-IOS-I13.3` | `FEATURE_WAVE_ADDITION` | `8f54bbc7` -> `d118f3a1` | Infinite sealed-receipt retry advanced Double Ratchet on failure; lacked persisted encrypted envelope and terminal `4xx` drop. |
| `KB-IOS-I13.4` | `FEATURE_WAVE_ADDITION` | `8f54bbc7` -> `d118f3a1` | `>25` group 2nd-reinstall lockout: `canAutoAcceptLargeGroupIdentityChangeInTransaction` treated `"identity-change" != nil` as blocking, conflating `[1]` vs `[2]`. |
| `KB-IOS-I16.4` | `RC_FIX_REGRESSION` | `d118f3a1` -> `f215abe6` | `RC6-I13` added partial-batch cached sealed acks without updating `ChatActivityEvents.swift` to loop on strict progress until drained. |
| `KB-AND-A12.3` | `FEATURE_WAVE_ADDITION` | `55b0272a` -> `95972471` | `ChatSessionLifecycle.kt` swallowed `Exception` without caching the encrypted sealed-receipt envelope or dropping terminal `4xx`, advancing Double Ratchet forever. |
| `KB-AND-A12.4` | `FEATURE_WAVE_ADDITION` | `86595918` -> `95972471` | GV2 unblock left `"group-sk-skip"` backoff unpurged during identity-recovery / SKDM device swap. |
| `KB-XP-A15.1` | `ONE_SIDED_PORT` | `d118f3a1` -> `b78f3259` | Android `SignalKeys.kt` lacked port of `ACCEPTED_UNVERIFIED_MARKER` (`byteArrayOf(2)`), still writing `byteArrayOf(1)` and locking out 2nd reinstall in `>25` groups. |
| `KB-XP-A15.2` | `ONE_SIDED_PORT` | `0ab85102` -> `b78f3259` | Android lacked port of `"peer-recovery-needed"` guard in `GroupsV2SenderKeys` and `KIND_SK_SKIP` (`REASON_IDENTITY_CHANGED`) backoff in `GroupsV2SkdmDistributor`. |
| `KB-AND-A15.6` | `RC_FIX_REGRESSION` | `95972471` -> `b78f3259` | `ChatSessionLifecycle.kt` called `SealedReceiptOutbox.sendBatch` once instead of `drainPeerDeliveryReceipts`, stranding remaining IDs on partial-cache ack (mirror of `I16.4`). |

## Wrong Shortcut vs. Required Invariant
- **Wrong shortcut:** Treating any non-nil marker row as blocking, retrying uncached sealed receipts on `4xx` / swallowed errors, calling `sendBatch` once when cache can return partial acks, or shipping a GV2 marker/backoff fix on only one mobile OS.
- **Required invariant:**
  - Use explicit typed marker enums (`ACCEPTED_UNVERIFIED_MARKER` `[2]` vs unreviewed `[1]`) mirrored across both `SignalKeys.kt` and `SignalKeys.swift`.
  - Cache sealed-receipt ciphertext envelopes before send, drop terminal `4xx`, and **loop on strict progress** until all pending IDs drain.
  - Purge `KIND_SK_SKIP` / `"group-sk-skip"` on identity recovery and SKDM device swap.
  - Pin every GV2/receipt state rule in `qa/protocol/groups-v2-vectors-v1.json` and run both Kotlin and Swift tests.

## Stop & Check Before Editing
1. Am I touching `SignalKeys`, `GroupsV2SenderKeys`, `GroupsV2SkdmDistributor`, or `SealedReceiptOutbox` on only one platform without updating the twin and `qa/protocol/groups-v2-vectors-v1.json`?
2. On partial-cache acks or retry errors, does the drain loop make strict forward progress without re-encrypting / advancing the Double Ratchet or stranding tail IDs?
3. Does identity recovery purge **every** `"group-sk-skip"` / `KIND_SK_SKIP` entry and distinguish `[1]` from `[2]`?

## Verification
- Both Kotlin & Swift suites asserting shared `qa/protocol/groups-v2-vectors-v1.json` + partial-ack drain property tests.
- Live Android ↔ `vipi-backend` ↔ iOS reinstall and >25-group recovery test when wire semantics change.
