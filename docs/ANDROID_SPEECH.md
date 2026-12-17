# Android offline speech

`LocalVoice` uses a 100% offline, eSpeak-free speech stack:

1. **Native Human Pronunciation `.vpack` packs** (Tap 1 primary playback across
   all 65 languages, fetched on demand from `https://voices.mambovipi.app`).
2. **Google Speech Services offline TTS** (`com.google.android.tts`, Priority 1
   fallback for full sentences and rare words).
3. **Vipi Neural VITS ONNX voices** (`data/speech/neural-voices.json`, 20
   eSpeak-free Piper VITS models covering OS-TTS gap languages including Core-11
   Swahili `sw`, Mandarin `zh` pinyin, Galician/Haitian Creole/Hindi grapheme
   `text`, and 16 transparent-orthography `rule_ipa` voices phonemized on device
   by Vipi's clean-room `PermissiveIpaPhonemizer`).
4. **Other installed non-network system TTS engines** (Priority 3 fallback).

Pair playback normalizes to one 24 kHz mono PCM stream, keeps private rendered
audio in a generation-scoped disposable cache, and removes failed temporary
files cleanly. Cross-platform Kotlin/Swift phonemizer parity is verified against
`qa/protocol/phonemizer-vectors-v1.json`.
