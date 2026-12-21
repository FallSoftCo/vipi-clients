# Card: Release Build & `#if DEBUG` Hygiene (iOS)

Covers **4 iOS bugs**: `I12a.1`, `I12a.2`, `I12a.3`, `I15.4`.
Root cause: Debug-only watchdogs, test env-var hooks (`XCTestConfigurationFilePath`), and launch-arg bypasses (`-vipi-`) leaked into Release builds when call sites were wrapped in `#if DEBUG` while declarations or sibling checks stayed unguarded, and Swift 6 concurrency was only verified in Debug rather than Release WMO.

## Bugs & Origins

| KB ID | Origin | Intro SHA -> Fix SHA | Failure |
| :--- | :--- | :--- | :--- |
| `KB-IOS-I12a.1` | `RC_FIX_REGRESSION` | `49b8b65c` -> `1848981c` | Release WMO Swift 6 warning in `PushKitBridge`: `invokeOnMain` passed non-`@Sendable` `(() -> Void)?` into `DispatchQueue.main.async(execute:)`. |
| `KB-IOS-I12a.2` | `RC_FIX_REGRESSION` | `994b4a6f` -> `1848981c` | `RC6-I12` wrapped `MainThreadHangWatchdog` call sites in `#if DEBUG` in `VipiApp.swift` but omitted `#if DEBUG` around `class MainThreadHangWatchdog` itself. |
| `KB-IOS-I12a.3` | `ORIGINAL_IMPL` | `385f4c65` -> `1848981c` | Unguarded `XCTestConfigurationFilePath` env-var checks in `PushNotifications.swift` and `VipiApp.swift` (copied by `b49defd6`) shipped in Release. |
| `KB-IOS-I15.4` | `FEATURE_WAVE_ADDITION` | `9a23980e` -> `01333bbe` | `arguments.contains { $0.hasPrefix("-vipi-") }` checked outside `#if DEBUG`, disabling auth refresh in Release if flag passed (duplicated by `b49defd6`, missed by `1848981c`). |

## Wrong Shortcut vs. Required Invariant
- **Wrong shortcut:** Guarding the caller in `VipiApp.swift` with `#if DEBUG` while leaving the watchdog class declaration, `VIPI_HANG_WATCHDOG` opt-in, `XCTestConfigurationFilePath`, or `-vipi-` inspection compiled in Release; testing only Debug builds.
- **Required invariant:** Every debug watchdog, test harness hook, `XCTestConfigurationFilePath`, and `-vipi-` launch-argument check MUST sit inside `#if DEBUG` at **both** declaration and every call site (`git grep` all occurrences). Every Swift concurrency/bridge edit passes Release WMO `-warnings-as-errors`.

## Stop & Check Before Editing
1. Is **every** declaration AND **every** caller/opt-in check for `MainThreadHangWatchdog`, `XCTestConfigurationFilePath`, or `-vipi-` wrapped inside `#if DEBUG`?
2. Did you `git grep` for sibling copies of the env var or launch flag across `ios/Vipi/` (remember `b49defd6` duplicated `I12a.3` and `I15.4`!) before stopping?
3. Does a Release WMO build compile with **zero** Swift 6 concurrency warnings on closures passed to `DispatchQueue.main.async`?

## Verification
- `scripts/check-ios-structure.py` + `scripts/monitor-agent-diff.py` (`#if DEBUG` asymmetry detector).
- `xcodebuild` Release WMO build check (via silent `tmux -L vipi-aqua` on `apple@macbook-pro`).
