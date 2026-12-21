# Card: Immersion Browser, Speech, Media & Receipt OCR

Covers **15 bugs**: `I12b.1`, `I14.1`–`I14.5`, `A11.1`–`A11.3`, `A13.4`, `A14.1`–`A14.5`.
Root cause: Rapid feature waves (`7ae62642`, `a11d3106`, `55b0272a`) shipped parsers, bridges, codecs, caches, and audio controllers without shared golden vectors, timeouts/epochs, `finally`/`defer` cleanup, or real-device memory/audio tests.

## Bugs & Origins

| KB ID | Origin | Intro SHA -> Fix SHA | Failure |
| :--- | :--- | :--- | :--- |
| `KB-XP-I12b.1` | `ONE_SIDED_PORT` | `137c9c6e` -> `18da21d5` | `ReceiptLayoutParser.swift` kept greedy regex (`"2 ¥1,200"` / unary minus) after Android switched to token-adjacency. |
| `KB-IOS-I14.1` | `FEATURE_WAVE_ADDITION` | `a11d3106` -> `b3955fbf` | Stuck Reader spinner: missing `readerPageLoadTimeout` and fenced `readerExtractTimeoutID`. |
| `KB-IOS-I14.2` | `FEATURE_WAVE_ADDITION` | `a11d3106` -> `b3955fbf` | Reader spoke untranslated source text (`?? article.title`, `?? paragraph.text`, catch returning raw `chunk`). |
| `KB-IOS-I14.3` | `ORIGINAL_IMPL` | `805471f9` -> `b3955fbf` | Non-atomic TTS cache sidecars bricked utterances; ONNX pack store lacked `markCorruptPackRemoved` self-heal. |
| `KB-IOS-I14.4` | `ORIGINAL_IMPL` | `36efa2ce` -> `b3955fbf` | Synchronous `@MainActor` `FileManager.copyItem` for large video without streaming chunking or `0o600`. |
| `KB-IOS-I14.5` | `FEATURE_WAVE_ADDITION` | `64286451` -> `b3955fbf` | `OggOpusDecoder` unbounded `while true` loop (+ `SpeechPlayback` unbounded `scheduled.count >= 3` wait). |
| `KB-XP-A11.1` | `FEATURE_WAVE_ADDITION` | `7ae62642` -> `32cc3d5f` | Greedy regex bound `¥` left to qty `2` (`"2 ¥1,200"` = 600× undercharge); missed 3-dec currencies/discounts. |
| `KB-AND-A11.2` | `FEATURE_WAVE_ADDITION` | `7ae62642` -> `32cc3d5f` | `TabSplitSheet` currency switch kept stale minor-scaled strings, dropped `serviceInput`, lacked 32-participant cap. |
| `KB-XP-A11.3` | `FEATURE_WAVE_ADDITION` | `7ae62642` -> `32cc3d5f` | Missing `parseCanonicalUuid` / `isAuthorizedPaymentRequest` allowed incoming `payment_request` spoofing. |
| `KB-AND-A13.4` | `FEATURE_WAVE_ADDITION` | `a11d3106` -> `801a83c3` | `ImmersionBrowserBridge` lacked monotonic `navigationEpoch` reset in `onPageStarted`, letting stale `bridgeHello` hijack `init`. |
| `KB-AND-A14.1` | `ORIGINAL_IMPL` | `428d6cb9` -> `4bec01ca` | `PrivateSpeechCache.erase()` swallowed errors and lacked `finally` ordering for pool clear & lease invalidation. |
| `KB-AND-A14.2` | `FEATURE_WAVE_ADDITION` | `73cb873f` -> `4bec01ca` | `VoiceNotePlaybackController` proximity logic changed `AudioManager.mode` / `communicationDevice` during active calls. |
| `KB-AND-A14.3` | `FEATURE_WAVE_ADDITION` | `55b0272a` -> `4bec01ca` | `MediaMetadataStripper` held dual 4096px `ARGB_8888` bitmaps simultaneously (134 MB peak heap spike). |
| `KB-AND-A14.4` | `FEATURE_WAVE_ADDITION` | `adc59e74` -> `4bec01ca` | STT assumed 16-bit PCM without reading `MediaFormat.KEY_PCM_ENCODING` (float-PCM static). |
| `KB-AND-A14.5` | `FEATURE_WAVE_ADDITION` | `41f4fc60` -> `4bec01ca` | `MicCapture` `AudioRecordingCallback` unregister / focus abandon not guaranteed in `finally`. |

## Wrong Shortcut vs. Required Invariant
- **Wrong shortcut:** Falling back to `?? sourceText` on translation failure, greedy regex currency parsing, assuming 16-bit PCM, leaving two full-res bitmaps alive, or calling `unregister`/`release`/`erase` outside `finally`/`defer`.
- **Required invariant:** Explicit typed errors (never substitute untranslated text), shared `qa/protocol/receipt-currency-vectors-v1.json` + payment-auth vectors on both OSes, monotonic `navigationEpoch` + fenced timeouts on WebView bridges, bounded decode loops, atomic cache self-heal, `CallAudioArbitration.isVoiceCallActive` guard, `MAX_PNG_DIMENSION = 2048` + eager recycle, and `finally`/`defer` teardown.

## Stop & Check Before Editing
1. Does any failure path silently return untranslated source text, swallow an `erase()` error, or skip `unregister`/`release`/`close` when an exception is thrown?
2. If touching OCR, TabSplit, or payment requests, did you update **both** Kotlin & Swift and run `qa/protocol/receipt-currency-vectors-v1.json`?
3. Are loops bounded on malformed streams, PCM encoding read from `MediaFormat`, bitmaps eagerly recycled, and `AudioManager` gated on active voice calls?

## Verification
- Shared `receipt-currency-vectors-v1.json` (29+ vectors), corrupt-cache/float-PCM/Ogg-fuzz tests, and `navigationEpoch` tests.
- Physical Pixel 6 active-call + voice-note proximity + 4K transparent PNG heap test; iPhone SE Reader/video streaming smoke.
