# Phase 5 — Full Built-In Vipi Keyboard & Multilingual-Aware Autocorrect Specification

> **Status:** Locked Architecture, Pure-Core Scorer Contract & Hardware UX Test Protocol  
> **Canonical Golden Vectors:** [`qa/protocol/keyboard-autocorrect-vectors-v1.json`](../qa/protocol/keyboard-autocorrect-vectors-v1.json)  
> **Pure-Core Engines:** `android/core/src/main/kotlin/co/fallsoft/vipi/immersion/` (`:core`) · `ios/VipiCore/Sources/VipiCore/Keyboard/` (`VipiCore`)

---

## 1. Product Purpose & Locked Scope

When active, Vipi's built-in keyboard is **the only soft keyboard inside `Chats` and `"Me"`** — delivering full native typing parity (spatial autocorrect, dynamic bigram hit-boxes, 2-finger rollover, long-press accent fans, hold-to-repeat backspace, spacebar cursor trackpad scrub, numbers/symbols/emoji, swipe/glide typing, and on-device OS dictation) alongside zero-friction multilingual practice.

### 1.1 Non-Negotiable Architectural Boundaries
1. **In-App Scoped, Never a System-Wide IME Extension:** Vipi's keyboard runs strictly inside the Vipi app process (`UIInputView` bound to `UITextView.inputView` on iOS; low-allocation custom `View`/`Canvas` in the IME slot with `showSoftInputOnFocus = false` on Android). Zero OS Settings setup, zero "Allow Full Access" prompt, and zero `MessageVault` exposure to external processes.
2. **100% Offline, Deterministic, Zero-LLM Scoring:** Every keystroke, candidate rank, diacritic restoration, and language-inertia transition runs locally in deterministic integer fixed-point math (`millipoints`, `1000 mp = 1.0 edit`) with zero network calls, zero bundled neural weights, and byte-for-byte parity across Kotlin (`:core`) and Swift 6 (`VipiCore`).
3. **Practice-First Language Ergonomics:** Opens on the active **Practice (`targetLanguage`)** layout by default with 1-tap `Known ↔ Practice Native ↔ Practice Romanized` switching and subtle phonetic keycap hints (`ㅂ b/p`, `ش sh`) enabled by default for non-Latin scripts.
4. **Unified Single Top Strip (`0` Stacked Bars):** Typing candidates share the single top strip slot with `LiveComposerLens` (`EDITING` shows live typing candidates; `600 ms` idle end-of-draft pause transitions smoothly into `LENS_VISIBLE`), preventing vertical crowding on compact `375×667` (`iPhone SE`) viewports.
5. **Strict Context-Gated OS Keyboard Fallback:** Automatic handoff to the system OS keyboard occurs **strictly** for authentication, passkey/credential autofill, password, one-time-code (`OTP`), email, URL, `@username` handle fields, and not-yet-built script layouts — plus seamless Bluetooth / iPad Magic Keyboard hardware pass-through.

---

## 2. The Bilingual & Code-Switched Autocorrect Problem

Monolingual OS keyboards fail language learners and bilingual texters across six distinct failure modes:

| # | Failure Mode | Real-World Example | Vipi Invariant |
| :-: | :--- | :--- | :--- |
| **F1** | **Cross-lingual lookalike mangling** | English autocorrect rewrites `"hola"` -> `"hold"`, `"gracias"` -> `"gracious"`, `"pero"` -> `"per"`, `"demain"` -> `"domain"`, `"merci"` -> `"mercy"`, `"morgen"` -> `"morgan"`, `"nicht"` -> `"night"`. | Valid words in **either** `knownLanguage` or `targetLanguage` are protected by the Dual-Lexicon Shield — **zero false-positive mangling**. |
| **F2** | **Romanized non-Latin mangling** | Typing romanized Japanese/Arabic/Hindi inside English (`"arigato"` -> `"arrogant"`, `"ashita"` -> `"ashtray"`, `"kawaii"` -> `"Hawaii"`, `"bokra"` -> `"okra"`, `"yalla"` -> `"yall"`, `"bhai"` -> `"chai"`, `"theek"` -> `"cheek"`, `"milte"` -> `"melted"`). | Paired non-Latin target languages load their romanized anchor lexicon (including Arabizi `7abibi`/`mar7aba` and Greeklish `8a`/`3ero`) into the preservation & typo-recovery shield. |
| **F3** | **False-friend diacritic clobbering** | Blindly restoring `uber` -> `über` inside English `"I took an uber"` or `cafe` -> `café` inside `"Meet at the cafe"` when English owns the clause. | Diacritic auto-restoration fires **only** when `effectiveLanguage == targetLanguage` (via active target mode without strong Known-language clause override, or via mid-sentence target inertia). |
| **F4** | **Minimal-pair semantic corruption** | Blindly rewriting Spanish `"ano"` -> `"año"`, `"papa"` -> `"papá"`, `"esta"` -> `"está"`, `"hablo"` -> `"habló"`, French `"ou"` -> `"où"`, or German `"schon"` -> `"schön"`. | When both unaccented and accented forms are attested words in `targetLanguage`, Spacebar commit preserves the typed form (`AMBIGUOUS_DIACRITIC_MINIMAL_PAIR`) and places the accented twin at **Suggestion Slot #1**. |
| **F5** | **Keyboard geometry mismatch** | Scoring French `AZERTY` or German `QWERTZ` key slips using `QWERTY` distances (`z` is next to `a` on `AZERTY`, `z` is next to `u` on `QWERTZ`, `m` is next to `l` on `AZERTY`). | Weighted Damerau-Levenshtein uses exact 2D quarter-key coordinates for the active physical layout (`QWERTY`, `AZERTY`, `QWERTZ`). |
| **F6** | **Hostile re-correction loops** | User backspaces an unwanted autocorrect, hits Space again, and the keyboard stubbornly re-applies the exact same unwanted replacement. | A single immediate Backspace atomically reverts `committed + delimiter -> original` **and** inserts `original` into per-session `suppressedWords`. |

---

## 3. Deterministic Zero-LLM Dual-Lexicon Scorer Architecture

### 3.1 Seven-Gate Decision Pipeline

```mermaid
flowchart TD
    A["Token Commit Trigger (Space / Punctuation)"] --> G1["Gate 1: Structural & Literal Bypass\n(len < 2, @handle, URL, email, #tag, OTP/digits,\nALL-CAPS, camelCase, non-Latin run, mid-sentence Proper Noun)"]
    G1 -- "Protected" --> NC1["NO_CHANGE (LITERAL_PROTECTED)"]
    G1 -- "Alphabetic word" --> G2["Gate 2: User-Override & Personal Vault\n(session.suppressedWords + MessageVault personalLexicon)"]
    G2 -- "Suppressed / Personal" --> NC2["NO_CHANGE (USER_OVERRIDE_SUPPRESSED / PERSONAL_LEXICON_MATCH)"]
    G2 -- "Unseen" --> G3["Gate 3: Language-Switch Inertia FSM\n(keyboardMode + preceding sentence tokens -> effectiveLanguage)"]
    G3 --> G4["Gate 4: Exact Dual-Lexicon, Diacritic, Romanized & Slang Shield"]
    G4 -- "Exact in effectiveLanguage" --> NC3["NO_CHANGE (EXACT_PRIMARY_WORD or AMBIGUOUS_DIACRITIC_MINIMAL_PAIR)"]
    G4 -- "Unambiguous target diacritic\n& effectiveLanguage == targetLanguage" --> DR["DIACRITIC_RESTORATION (DIACRITIC_RESTORED)"]
    G4 -- "Valid in secondary language,\nromanized target, or chat slang" --> NC4["NO_CHANGE (FOREIGN_LEXICON_PROTECTED /\nROMANIZED_TARGET_PROTECTED / SLANG_PROTECTED)"]
    G4 -- "Out-of-vocabulary typo" --> G5["Gate 5: Dual-Lexicon Spatial Damerau-Levenshtein Scorer\n(quarter-key dSq + transposition + freq + langPrior - 2*editCost)"]
    G5 -- "Below score floor / over distance cap /\ncross-language tie < 120 mp" --> NC5["NO_CHANGE (NO_CONFIDENT_CANDIDATE / AMBIGUOUS_CROSS_LANGUAGE_TIE)"]
    G5 -- "Clear winner" --> G6["Gate 6: Casing Transfer & Undo Record Registration"]
    G6 --> AC["AUTOCORRECT (SPATIAL_TYPO_CORRECTED)"]
```

### 3.2 Language-Switch Inertia FSM (Gate 3)

Given `(knownLanguage, targetLanguage)`, `keyboardMode` (`KNOWN`, `PRACTICE_NATIVE`, `PRACTICE_ROMANIZED`), and `precedingTokens` in the active clause (reset across `.`, `!`, `?`, `。`, `؟`, `\n`):

1. Each preceding alphabetic token `t` (length `>= 2`, plus Spanish/French single-letter markers where unambiguous) is tagged:
   - **`KNOWN_EXCLUSIVE`**: present in `knownLexicon` and absent from `targetLexicon`, `targetDiacriticSkeletons`, and `targetRomanizedLexicon`.
   - **`TARGET_EXCLUSIVE`**: present in `targetLexicon`, `targetDiacriticSkeletons`, or `targetRomanizedLexicon`, and absent from `knownLexicon`.
   - **`SHARED_OR_NEUTRAL`**: present in both lexicons (e.g., `"hotel"`, `"taxi"`, `"no"`, `"cafe"`, `"uber"`) or neither.
2. **Base language** from `keyboardMode`:
   - `KNOWN` -> `knownLanguage`
   - `PRACTICE_NATIVE` or `PRACTICE_ROMANIZED` -> `targetLanguage`
3. **Deterministic inertia handoff:**
   - **Known -> Target mid-sentence switch:** When `base == knownLanguage` and the most recent non-neutral token is `TARGET_EXCLUSIVE` **and** either (a) the immediately preceding token is `TARGET_EXCLUSIVE` (e.g. `"hasta"` before `"manana"`, `"al"` before `"cafe"`) or (b) at least `2` of the last `3` non-neutral tokens are `TARGET_EXCLUSIVE`, `effectiveLanguage` transitions to `targetLanguage`.
   - **Target -> Known safety override (prevents English clobbering on Practice-default open):** When `base == targetLanguage` (`PRACTICE_NATIVE`) and the last `2+` consecutive non-neutral tokens immediately preceding the current word are `KNOWN_EXCLUSIVE` (e.g. `"I took an"` before `"uber"`, `"Meet me at the"` before `"cafe"`), `effectiveLanguage` transitions to `knownLanguage`.

### 3.3 Quarter-Key Spatial Geometry & Integer Millipoint Scorer (Gate 5)

To guarantee exact cross-platform parity without IEEE-754 floating-point drift, key centers are encoded in **integer quarter-key coordinates** `(xQuarter, yQuarter)` where `1.0 key pitch = 4 units` (`1.0 key² = 16 dSq`):

- **Row 0 (`y = 0`, stagger `0`):** `x = 0, 4, 8, 12, ...`
- **Row 1 (`y = 4`, stagger `+0.25 key = +1`):** `x = 1, 5, 9, 13, ...`
- **Row 2 (`y = 8`, stagger `+0.75 key = +3`):** `x = 3, 7, 11, 15, ...`

Squared Euclidean distance $d^2 = (x_1 - x_2)^2 + (y_1 - y_2)^2$ maps to substitution cost in millipoints (`mp`):

| Operation / Spatial Relationship | Condition | Cost (`mp`) |
| :--- | :--- | :---: |
| Exact character match | `a == b` | `0` |
| Missing target diacritic (`allowCheapDiacritic`) | `foldAsciiBase(a) == foldAsciiBase(b)` | `180` (`320` if inactive) |
| Direct horizontal / vertical key neighbor | `dSq <= 25` (`<= 1.25` keys) | `450` |
| Near-diagonal key neighbor | `25 < dSq <= 52` (`<= 1.80` keys) | `720` |
| Two-key stretch | `52 < dSq <= 64` (`<= 2.00` keys) | `950` |
| Distant non-adjacent key substitution | `dSq > 64` or off-layout | `1350` |
| Adjacent transposition (2-finger rollover slip) | `ab -> ba` (`a != b`) | `420` (+ `180` per missing accent) |
| Fat-finger extra insertion adjacent to neighbor | `dSq <= 25` to adjacent char | `600` (`1000` if non-adjacent) |
| Omitted character deletion | missing char from candidate | `950` |

**Length-Gated Edit Ceilings (protects unknown names & loanwords):**
- `len <= 2`: `0 mp` (never spatially rewritten; protects `"y"`, `"o"`, `"a"`, `"si"`, `"tu"`, `"ou"`, `"la"`, `"je"`)
- `len in 3..4`: `maxEditCostMp = 1050` (allows 1 adjacent/stretch edit or 1 transposition; rejects 2-edit rewrites and distant `1350 mp` single-letter jumps)
- `len in 5..7`: `maxEditCostMp = 1550`
- `len >= 8`: `maxEditCostMp = 2100`

**Total Candidate Score (`millipoints`):**

$$\text{Score}(w, L) = 5000 + 60 \cdot \text{freqTier}(w) + \mathbb{I}[L = L_{\text{eff}}] \cdot 250 + \mathbb{I}[\text{base}(s_0) = \text{base}(w_0)] \cdot 150 - 2 \cdot \text{editCostMp}(s, w)$$

- **Commit floor:** `Score >= 3200 mp`.
- **Cross-language tie veto:** If the top `knownLanguage` candidate and top `targetLanguage` candidate differ by `< 120 mp` and `bestEditCostMp >= 900 mp`, commit `NO_CHANGE` (`AMBIGUOUS_CROSS_LANGUAGE_TIE`) and surface both in the candidate strip.
- **Bilingual typo recovery:** Because `langPrior` is `+250 mp` (smaller than a single edit penalty of `840–900 mp`), a genuine foreign-word typo inside an English sentence (e.g., `"Many thanks gracais"` -> `"gracias"`, `"Thank you arigatpu"` -> `"arigatou"`) cleanly selects the secondary-language dictionary word rather than distorting it into English (`"gracious"`).

### 3.4 Single-Backspace Revert & Encrypted Vault Adaptation

1. **Immediate Single-Backspace Revert:** Every committed replacement (`AUTOCORRECT` or `DIACRITIC_RESTORATION`) stores an ephemeral `UndoRecord(prefixBeforeWord, originalToken, committedSegment)`. If the very next keystroke is `Backspace`:
   - The engine atomically replaces `prefixBeforeWord + committedSegment` with `prefixBeforeWord + originalToken` (removing the delimiter **and** restoring the exact pre-correction spelling in a single press).
   - `asciiLowercase(originalToken)` is inserted into `session.suppressedWords`.
   - Any subsequent commit of that token in the session returns `NO_CHANGE` (`USER_OVERRIDE_SUPPRESSED`) — **zero re-correction loops**.
2. **Private `MessageVault` Personalization:** Tokens explicitly kept or typed repeatedly (`>= 2` confirmed commits) promote into the user's encrypted `MessageVault` personal unigram/bigram table (LRU-capped, 100% offline, never accessible from app extensions, and cryptographically wiped on account deletion).

### 3.5 Context-Gated OS Keyboard Fallback Detector (`KeyboardFallbackPolicy`)

| Priority | Field / Context Signal | Route | Reason | Inline Token Autocorrect |
| :-: | :--- | :--- | :--- | :---: |
| 1 | `isSecureTextEntry == true` | `OS_SYSTEM_KEYBOARD` | `SECURE_ENTRY` | Suppressed |
| 2 | `PASSWORD` / `NEW_PASSWORD` | `OS_SYSTEM_KEYBOARD` | `PASSWORD_FIELD` | Suppressed |
| 3 | `ONE_TIME_CODE` | `OS_SYSTEM_KEYBOARD` | `OTP_AUTOFILL` | Suppressed |
| 4 | `AUTHENTICATION` / `CREDIT_CARD` / `PHONE_NUMBER` / `hasSystemAutofillCredentialHint` | `OS_SYSTEM_KEYBOARD` | `AUTH_AUTOFILL` | Suppressed |
| 5 | `EMAIL_ADDRESS` (or Omnibar `user@domain` query) | `OS_SYSTEM_KEYBOARD` | `EMAIL_FIELD` | Suppressed |
| 6 | `URL` (or Omnibar `https://` / `www.` query) | `OS_SYSTEM_KEYBOARD` | `URL_FIELD` | Suppressed |
| 7 | `USERNAME` (or Omnibar `@handle` query) | `OS_SYSTEM_KEYBOARD` | `USERNAME_FIELD` | Suppressed |
| 8 | `activeLanguage` outside supported built-in script set | `OS_SYSTEM_KEYBOARD` | `UNSUPPORTED_SCRIPT` | OS-managed |
| 9 | `hasHardwareKeyboardAttached == true` (Magic Keyboard / Bluetooth) | `HARDWARE_PASSTHROUGH` | `HARDWARE_KEYBOARD` | Active except literal spans |
| 10 | `CHAT_COMPOSER` / `ME_COMPOSER` / `SEARCH_OMNIBAR` | `VIPI_BUILTIN_KEYBOARD` | `NONE` | Active; **suppressed inline** on `@handle`, `https://`, `email`, `#tag`, digits |

> [!IMPORTANT]
> Inside `CHAT_COMPOSER` and `ME_COMPOSER`, typing an inline `@mention` or `https://` link **never** swaps to the OS keyboard mid-sentence (which would cause a timeline height jump); instead `suppressAutocorrectForActiveToken = true` disables autocorrect for that token while keeping `VIPI_BUILTIN_KEYBOARD` mounted.

---

## 4. Native Renderer & Unified Strip Integration

- **iOS (`UIInputView`):** Pre-allocated key views bound to `UITextView.inputView` (`sub-8 ms` touch-down popup + `VipiHaptics`, 2-finger rollover flush on overlapping `touchesBegan`, zero per-keypress SwiftUI diffing).
- **Android (`View` / `Canvas`):** Custom low-allocation keyboard panel occupying the exact IME height slot (`showSoftInputOnFocus = false`), driving `TextFieldValue` / `InputConnection` composition ranges directly.
- **Unified Top Strip (`36 pt / dp`):**
  - While composing a token (`LiveComposerLensPhase.EDITING`): renders `[ "TypedLiteral" | TopCandidate | RunnerUp ]` plus the compact `[ Practice ↔ Known ]` pill.
  - After `600 ms` idle with collapsed end-of-draft cursor (`LiveComposerLensPhase.LENS_VISIBLE`): cross-fades in place into `LiveComposerLens` preview without adding a second bar above the keyboard.

---

## 5. Rigorous UX & Physical-Device Test Plan

### 5.1 Glide / Swipe Path Ambiguity (DTW Dual-Lexicon Protocol)
- **S1.1 Cross-language swipe collision:** On `(en, es)` `QWERTY`, swiping path `p-e-r-o` (`"pero"` Spanish vs `"per"`/`"pro"` English) must rank exact-length path match `"pero"` ahead of truncated `"per"` and require explicit candidate-tap if normalized DTW path-cost margin between two distinct-language candidates is `< 8%`.
- **S1.2 Short-glide vs slow-tap disambiguation:** Finger travel `< 0.85 × keyWidth` or duration `< 90 ms` between touch-down and touch-up resolves as a single key tap (or long-press accent fan if stationary `>= 280 ms`), never emitting phantom 2-letter swipe words.
- **S1.3 Vertical drift abort:** Lifting or dragging `> 24 pt / dp` above the top candidate strip cancels an in-progress glide trail cleanly with zero text mutation.

### 5.2 Accidental Autocorrect Undo via Single Backspace
- **S2.1 Atomic single-backspace revert:** Type `"manana"` + `Space` in `es` (`"mañana "`) -> press `Backspace` **once** -> verify buffer equals `"manana"` (both trailing space and `ñ` replacement reverted in one keystroke) and `"mañana"` remains clickable in the candidate strip if the user changes their mind.
- **S2.2 Immediate re-space suppression:** Press `Space` immediately after S2.1 -> verify buffer commits `"manana "` (`USER_OVERRIDE_SUPPRESSED`), never re-applying `"mañana"`.
- **S2.3 Session persistence & isolation:** Type `"nos vemos manana "` later in the same draft -> verify `"manana"` remains suppressed; close/reset session -> verify default `"mañana"` restoration resumes cleanly.
- **S2.4 Stale-undo expiry & hold-backspace safety:** Commit `"teh "` -> `"the "`, then `"cat "` -> press `Backspace` -> verify normal deletion (`"the cat"`), never reverting `"the"`. Holding `Backspace` `> 1.5 s` accelerates character -> word delete and stops cleanly at newline boundaries without crashing on empty buffer.

### 5.3 Bilingual Sentence Mid-Switch & Code-Switching
- **S3.1 Known -> Target mid-sentence inertia:** In `(en, es)` on `KNOWN (en)` keyboard, type `"I am heading out, ahora vamos al cafe "` -> verify `"ahora"`, `"vamos"`, `"al"` are preserved verbatim and `"cafe"` restores to `"café"` via Spanish clause inertia.
- **S3.2 Target -> Known English protection on Practice-default open:** Open composer on `(en, de)` (keyboard opens on `de` `PRACTICE_NATIVE` by default) and type `"I took an uber "` without tapping `Known` -> verify English clause inertia (`"I took an"`) keeps `"uber"` as `"uber"` (zero `"über"` clobbering!).
- **S3.3 Foreign typo inside English matrix sentence:** In `(en, es)` on `KNOWN (en)` keyboard, type `"Many thanks gracais "` -> verify spatial transposition fixes `"gracais"` -> `"gracias"` (never English `"gracious"`).
- **S3.4 Romanized non-Latin burst:** In `(en, ja)`, `(en, ar)`, and `(en, hi)`, type `"konnichiwa arigato ashita "`, `"mar7aba yalla 7abibi bokra "`, and `"namaste bhai theek hai kal milte "` -> verify `0` tokens mangled.

### 5.4 RTL/LTR BiDi Cursor, Selection & Combining-Mark Deletion
- **S4.1 Mixed RTL/LTR cursor & spacebar trackpad scrub:** In `(en, ar)` and `(en, he)`, type mixed BiDi text `"Meet at مطعم القدس at 7"` -> scrub horizontally across Spacebar -> verify visual caret movement matches thumb direction monotonically without BiDi cursor trapping at script boundaries.
- **S4.2 Peelable non-Latin combining marks (`KeyboardBackspacePolicy`):**
  - Arabic harakat: `"بِ"` + `Backspace` -> `"ب"` (peels kasra `U+0650`, preserves base beh `U+0628`); `"مَّ"` -> `"مّ"` -> `"م"`.
  - Hebrew niqqud: `"שָ"` + `Backspace` -> `"ש"`.
  - Devanagari matra: `"कि"` + `Backspace` -> `"क"`.
  - Thai tone/vowel mark: `"ที่"` + `Backspace` -> `"ที"`.
- **S4.3 Hangul jamo automaton vs precomposed grapheme deletion:** Active composing `"한"` steps back `"한"` -> `"하"` -> `"ㅎ"` -> `""`, while committed `"한"` deletes in one press; Latin `"café"` (NFC `U+00E9` and NFD `e + U+0301`), ZWJ emoji `"👩🏽‍💻"`, and flag `"🇯🇵"` delete as a single extended grapheme cluster with zero orphaned surrogates or modifiers.

### 5.5 Accessibility (VoiceOver / TalkBack), Dynamic Type & Hardware Keyboards
- **S5.1 Touch-explore & lift-to-type parity:** Under iOS VoiceOver and Android TalkBack, dragging across keys announces localized key label + optional phonetic learner hint (`"ㅂ, b or p"`) without firing unintended commits until lift-to-type / double-tap; `message-send` and `[Known ↔ Practice]` toggle expose explicit accessibility roles and traits.
- **S5.2 Polite autocorrect & revert announcements:** Committing an autocorrect posts a non-interrupting polite announcement of the replacement word; single-backspace revert announces `"Reverted to <original>"`.
- **S5.3 Compact `375×667` + Dynamic Type AX3:** On `iPhone SE (375×667)` at Accessibility `AX3`, verify key grid + unified candidate/`LiveComposerLens` strip leaves `>= 2.5` visible chat timeline lines with `0` clipped keycaps and `0` timeline height jump when toggling `Known ↔ Practice` or typing `@mention` / URL tokens.
- **S5.4 Hardware keyboard pass-through:** Attach iPad Magic Keyboard / Bluetooth keyboard -> verify `KeyboardFallbackPolicy` returns `HARDWARE_PASSTHROUGH` (soft key grid collapses, `Cmd/Ctrl+Shift+L` toggles the compact composing/transliteration strip).

### 5.6 Physical Hardware & Automated Gate Matrix
1. **Shared Golden Vectors (100% pass required in both engines):** `qa/protocol/keyboard-autocorrect-vectors-v1.json` executed by Kotlin `:core:test` (`KeyboardAutocorrectVectorsTest`) and Swift 6 `VipiCoreTests` (`KeyboardAutocorrectVectorTests`).
2. **Dedicated Physical Devices (required on native UI wiring):**
   - **Pixel 6 (`adb`, `arm64-v8a`):** Sub-frame canvas touch latency, TalkBack touch-explore, on-device `SpeechRecognizer` dictation handoff, `0` ANRs.
   - **iPhone SE (`375×667`, `arm64`):** Zero height jump vs OS keyboard on auth fields, sub-8 ms `UIInputView` touch-down haptics, RTL Arabic/Hebrew scrub, VoiceOver lift-to-type, `0` `cpu_resource` / `.ips` crashes.
   - **iPad (`arm64`):** Floating/split keyboard safety + Magic Keyboard hardware pass-through.
