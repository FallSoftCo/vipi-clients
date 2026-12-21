# Card: UI State Ownership, Scroll & Compact Layout

Covers **3 bugs + `RC6-I10b` refactor lesson**: `I16b.1`, `I16b.2`, `A8.1` (`0a2c6054` `RC6-I10b`).
Root cause: Refactoring SwiftUI-owned value state into `@Observable` solely to burn down lint scores created a **P0 per-frame CPU spin**, while fixed `HStack`/`Row` chrome overlapped or clipped on 375pt iPhone SE and large-font Android screens.

## Bugs & Origins

| KB ID | Origin | Intro SHA -> Fix SHA | Failure |
| :--- | :--- | :--- | :--- |
| `KB-IOS-I16b.1` | `RC_FIX_REGRESSION` | `0a2c6054` -> `c45c2469` | **P0** `RC6-I10b` moved `ScrollPosition` into `@Observable FriendConversationUIState` with `.scrollPosition(Bindable(ui).position)`; scroll feedback mutated `@Observable` every frame, invalidating `ConversationPagedModesContainer` (CPU spin / `cpu_resource` kill). |
| `KB-IOS-I16b.2` | `FEATURE_WAVE_ADDITION` | `c86f3721` -> `c45c2469` | **P2** `.safeAreaInset(edge: .top)` + non-wrapping `HStack` buttons overlapped `"Chatting is paused"` banner content on 375pt iPhone SE (`se_10_after_signin.png`). |
| `KB-AND-A8.1` | `FEATURE_WAVE_ADDITION` | `9cc03b54` -> `45dd424a` | `ChatFooterModeBar` `SubcomposeLayout` crash / clipping under narrow widths and large font scales; fixed via `BoxWithConstraints` + `IntrinsicSize.Min` + `shouldStackModeSegment`. |

## The `RC6-I10b` (`0a2c6054`) Lesson
`0a2c6054` collapsed 83 `@State` vars into `@Observable FriendConversationUIState` to hit an `internal @State` lint target. **Never move framework-owned view state (`ScrollPosition`, `FocusState`, `ScrollViewProxy`, `TextSelection`) into `@Observable` solely to satisfy a style metric.** SwiftUI's observation graph turns every scroll-frame mutation into an ancestor invalidation storm.

## Wrong Shortcut vs. Required Invariant
- **Wrong shortcut:** Putting `ScrollPosition` / `FocusState` / `TextSelection` inside `@Observable` via `Bindable(ui).position`, or assuming desktop/Pro-Max widths and `fontScale=1.0` fit non-wrapping horizontal rows.
- **Required invariant:** Keep SwiftUI-owned scroll/focus/selection bindings as `private @State` on the owning view; use wrapping/stacking responsive containers (`ViewThatFits` / `BoxWithConstraints`) for narrow 375pt viewports and `fontScale >= 1.3`.

## Stop & Check Before Editing
1. Am I moving or declaring `ScrollPosition`, `FocusState`, `ScrollViewProxy`, or `TextSelection` inside an `@Observable` class or binding via `Bindable(...)`?
2. Does every modified `.safeAreaInset`, banner, or footer bar stack cleanly at 375pt width (iPhone SE) and large dynamic type / `fontScale=1.3+`?
3. Did I smoke the changed screen on a real attached iPhone SE / Pixel 6 (scroll, pager swipe, background) checking `0` `cpu_resource` kills, `0` ANRs, and `0` `.ips` crashes?

## Verification
- Static check via `scripts/check-ios-structure.py` and `scripts/monitor-agent-diff.py`.
- Physical iPhone SE (`375pt`) and Pixel 6 (`fontScale=1.3+`) screenshots + CPU/crash inspection.
