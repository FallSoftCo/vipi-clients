# Card: iOS MessageVault & Background Locks (`0xdead10cc`)

Covers **5 iOS bugs**: `I15.1`, `I15.2`, `I16.1`, `I16.2`, `I16.3`.
Root cause: `MessageVault` (SQLite in the shared App Group container) was patched caller-by-caller across `RC6-I5` -> `RC6-I15` -> `RC6-I16` instead of enforcing a single background-access capability gate.

## Bugs & Origins

| KB ID | Origin | Intro SHA -> Fix SHA | Failure |
| :--- | :--- | :--- | :--- |
| `KB-IOS-I15.1` | `FEATURE_WAVE_ADDITION` | `400ced34` -> `01333bbe` | `handleNSEVaultCommit()` reopened SQLite/groups while suspended without `!isInBackground` or `shouldAbort`, causing `0xdead10cc`. |
| `KB-IOS-I15.2` | `ORIGINAL_IMPL` | `d300fb6a` -> `01333bbe` | `ChatReadLedger` actor held raw `MessageVault` without background abort guard or `notedSeen`/`pendingNoteIDs` fence (dropped rapid-scroll receipts + `0xdead10cc`). |
| `KB-IOS-I16.1` | `ORIGINAL_IMPL` | `feba08a6` -> `f215abe6` | `ConversationImmersion.warmTask` accessed `MessageVault` in background without `shouldAbort` (missed by `I5` & `I15`). |
| `KB-IOS-I16.2` | `ORIGINAL_IMPL` | `feba08a6` -> `f215abe6` | Uncancelled `ChatSession.translationReplay` task queried `MessageVault` after entering background (missed by `I5` & `I15`). |
| `KB-IOS-I16.3` | `ORIGINAL_IMPL` | `ae31202a` -> `f215abe6` | `registeringChatFeatures` persisted to vault on background transition (missed by `I5` & `I15`). |

## Wrong Shortcut vs. Required Invariant
- **Wrong shortcut:** Guarding the single crash stack trace reported today while leaving raw `MessageVault` handles open inside detached `Task`s, actors, warmup loops, and NSE-commit observers.
- **Required invariant:** Every `MessageVault` open, read, or write outside foreground main-thread control MUST acquire a background-safe access guard (`!isInBackground` + `shouldAbort` re-check at transaction boundaries) and cancel in-flight warmup/replay tasks on `.background`.

## Stop & Check Before Editing
1. Did you run `git grep -l MessageVault -- ios/` and account for **every** caller (NSE commit, read ledger, immersion warmup, translation replay, feature registration)?
2. Does this async `Task` or actor hold a raw `MessageVault` reference across an `await` where `scenePhase` can transition to `.background`?
3. What prevents SQLite from opening or holding a shared-container file lock while iOS suspends the process (`0xdead10cc`)?

## Verification
- Physical iOS device open -> rapid scroll -> background -> NSE preview commit -> resume smoke: **0 `0xdead10cc` kills**, **0 `.ips` crash reports**.
- Concurrency tests covering `notedSeen`/`pendingNoteIDs` fencing and abort-on-background transitions.
