# Card: Auth, Process Restore & Escape Hatches

Covers **5 Android bugs**: `A13.1`, `A13.2`, `A13.3`, `A15b.1`, `A15b.2`.
Root cause: Scattered auth predicates (`userID != null` vs `profile != null` vs `record != null` vs `reauthenticate == true`) trapped users in half-signed-out states, exposed auth screens to guests on process death, or reused wrong accounts on OAuth/Magic Auth fallback.

## Bugs & Origins

| KB ID | Origin | Intro SHA -> Fix SHA | Failure |
| :--- | :--- | :--- | :--- |
| `KB-AND-A13.1` | `RC_FIX_REGRESSION` | `f9074fee` -> `801a83c3` | `RC6-A10` lazy startup let `VipiModel.kt` restore `KEY_NAV_SCREEN` with `activeUserId == null` without filtering against `guestSafeScreens`. |
| `KB-AND-A13.2` | `FEATURE_WAVE_ADDITION` | `d09c8584` -> `801a83c3` | `forceClearDeviceAndSignOut` guarded `signOut(record.userID)` strictly inside `if (record != null)`, trapping users on `loadFailed` / corrupted deletion state. |
| `KB-AND-A13.3` | `FEATURE_WAVE_ADDITION` | `d09c8584` -> `801a83c3` | `AccountDeletionService.probeAccount()` checked only HTTP `404`/`410`, ignoring backend `403 account_deleted`. |
| `KB-AND-A15b.1` | `FEATURE_WAVE_ADDITION` | `9a23980e` -> `cf7dfb22` | `IdentityAuthority.kt` emitted `max_age=0` only when `reauthenticate == true` and dropped `login_hint` on Magic Auth browser fallback (`MamboAccountSheet.kt`), enabling silent wrong-account reuse. |
| `KB-AND-A15b.2` | `RC_FIX_REGRESSION` | `801a83c3` -> `cf7dfb22` | `RC6-A13` widened `SettingsScreen.kt:316` guard to `userID == null && profile == null`, yet left inner line `335` gated on `if (userID != null)`, hiding `Sign out` for half-signed-out users. |

## Wrong Shortcut vs. Required Invariant
- **Wrong shortcut:** Widening an outer `if` without auditing inner sibling guards (`SettingsScreen.kt:316` vs `:335`), gating emergency sign-out on `record != null`, or assuming only `404`/`410` means deleted.
- **Required invariant:**
  - Single-source auth predicates: `guestSafeScreens` for process-death restore, `shouldShowSettingsSignOut` for Settings sign-out, unconditional device wipe + sign-out escape hatch even when `loadFailed` or `record == null`.
  - Handle backend `403 account_deleted` identically on both Android and iOS (`probeAccount`).
  - Always pass `max_age=0` and `login_hint` on email/Magic Auth browser fallback paths, not only `reauthenticate == true`.

## Stop & Check Before Editing
1. If I widened an outer null-guard (`userID == null && profile == null`), did I check **every** inner `if (userID != null)` / `if (profile != null)` / `if (record != null)` inside that composable or function?
2. Can a user with `userID == null` and `profile != null`, or `loadFailed == true`, or corrupted storage still reach **Sign out** and clear the device?
3. Do email, OAuth, reauth, and Magic Auth fallback all preserve `max_age=0` and `login_hint`, and does `probeAccount` handle `403 account_deleted` on both platforms?

## Verification
- Unit tests across `{loadFailed, record==null, userID==null+profile!=null}`, `{EMAIL, OAuth, reauth, fallback}`, and `403 account_deleted`.
- Process-death restore check (`adb shell am kill` -> relaunch) + real-device sign-out smoke on Pixel 6.
