# Vipi Clients — Agent Testing & Failure-KB Mandate

## 1. Attached Physical Devices (100% Dedicated)
- Use attached hardware thoroughly — Android via `adb devices -l` (`ANDROID_SERIAL=<serial>`) and iOS/iPadOS on `apple@macbook-pro` (`xcrun xctrace list devices; xcrun devicectl list devices`). Simulators alone never suffice for ML Kit/CoreML/ONNX, `AVAudioSession`/`AudioManager`, CallKit, KeyStore/Secure Enclave/SQLCipher, WebView security, WebRTC calls, or live **Android ↔ `vipi-backend` ↔ iOS** E2E.

## 2. Check the Failure Knowledge Base **Before** Editing
All **48 RC5–RC6 client bugs** (`23` iOS + `25` Android; `51.6%` feature waves, `20.3%` RC-fix regressions) live in [docs/failure-kb/](docs/failure-kb/README.md) — **query it first** instead of guessing:
```bash
python3 scripts/query-failure-kb.py --plan "<your proposed change>"
python3 scripts/query-failure-kb.py --files <paths...>   # or --staged / --topic <word>
```
- **5 core rules** (details in `docs/failure-kb/cards/`): audit **all** siblings via `git grep` before editing; update both OSes + `qa/protocol/*.json` together (never one-sided); 1 concern per slice & never move `ScrollPosition`/`FocusState` into `@Observable`; separate enums/queues (never overload one flag/nullable/buffer); prove bugfixes fail on base and pass on fix via `scripts/verify-red-green.py`.
- **Commit gates:** `pre-commit` runs `scripts/monitor-agent-diff.py --staged`; `commit-msg` enforces valid `KB-Checked: <matched KB-* IDs>` for matching prod commits and `Test-Change-Reason: <reason>` whenever assertions are weakened/deleted/skipped.

## 3. Repository Guardrails
- On `apple@macbook-pro`, **never open foreground `Terminal.app` windows** — run all `xcodebuild`/`codesign`/device jobs silently via `/opt/homebrew/bin/tmux -L vipi-aqua new-window -d -t vipi -n <job> "<cmd> > /tmp/<job>.log 2>&1; echo \$? > /tmp/<job>.exit"`.
- Keep structural gates green: `scripts/check-android-architecture.py`, `scripts/check-ios-structure.py`, `scripts/test-quality-gates.py`, `scripts/test-hooks-and-blast-radius.py`, `scripts/test-failure-kb-and-monitor.py`, `./gradlew checkKotlinFormat :app:lintDebug`, and `xcrun swift-format lint --strict` (0 Swift 6 Release WMO warnings).
- Never touch `~/Development/vipi-invitations-ios-20261129` on macOS, always clean temp/DerivedData, and never run `grep -rn` across `android/` (hits `.gradle`).
