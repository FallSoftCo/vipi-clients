# Vipi Clients Failure Knowledge Base

Structured memory of all **48 RC5–RC6 client bugs** (`23` `ios/` + `25` `android/`) extracted from forensic `git blame` (`bug_source_attribution_rc6.md`). Check your idea **before** editing code.

## Quick Commands (`<50ms`, stdlib-only)
```bash
python3 scripts/query-failure-kb.py --plan "move ScrollPosition into @Observable UIState"
python3 scripts/query-failure-kb.py --files android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt
python3 scripts/query-failure-kb.py --topic pushkit
python3 scripts/query-failure-kb.py --staged
python3 scripts/query-failure-kb.py --validate
```

## Cards (`docs/failure-kb/cards/`)
- [ios-vault-and-background-locks.md](cards/ios-vault-and-background-locks.md) — `0xdead10cc`, `MessageVault` callers (`I15.1`–`I15.2`, `I16.1`–`I16.3`)
- [ui-state-scroll-and-layout.md](cards/ui-state-scroll-and-layout.md) — `@Observable` `ScrollPosition`, 375pt/large-font layout (`I16b.1`–`I16b.2`, `A8.1`, `I10b`)
- [calls-pushkit-and-fgs.md](cards/calls-pushkit-and-fgs.md) — PushKit/CallKit `resetEpoch`, API 34+ FGS, TURN, headless HANGUP (`I13.1`–`I13.2`, `I15.3`, `A12.1`–`A12.2`, `A15.3`–`A15.5`)
- [crypto-gv2-and-receipts.md](cards/crypto-gv2-and-receipts.md) — GV2 markers, SKDM skip backoff, sealed-receipt loops (`I13.3`–`I13.4`, `I16.4`, `A12.3`–`A12.4`, `A15.1`–`A15.2`, `A15.6`)
- [auth-restore-and-escape-hatches.md](cards/auth-restore-and-escape-hatches.md) — guest-safe restore, sign-out traps, `403 account_deleted`, `max_age=0` (`A13.1`–`A13.3`, `A15b.1`–`A15b.2`)
- [immersion-speech-media-and-ocr.md](cards/immersion-speech-media-and-ocr.md) — Reader timeouts/TTS, OCR, TabSplit, audio arbitration, PCM/Ogg, erase (`I12b.1`, `I14.1`–`I14.5`, `A11.1`–`A11.3`, `A13.4`, `A14.1`–`A14.5`)
- [release-debug-hygiene.md](cards/release-debug-hygiene.md) — Release WMO Swift 6, `#if DEBUG` watchdogs, test hooks (`I12a.1`–`I12a.3`, `I15.4`)

## Diff Monitor & Commit Gate
- Pre-commit runs `python3 scripts/monitor-agent-diff.py --staged` (behavioral warnings + `KB-*` IDs).
- Commit-msg requires valid `KB-Checked: <matched KB-* IDs>` for matching prod commits, and `Test-Change-Reason: <reason>` whenever tests are weakened/deleted/skipped.
- Schema index: [index.json](index.json) (never edit cards without keeping `index.json` passing `--validate`).
