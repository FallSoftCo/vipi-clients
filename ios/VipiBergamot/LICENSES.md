# License & Provenance Manifest — `VipiBergamot.xcframework`

Zero GPL / AGPL / LGPL code is compiled or linked into `VipiBergamot.xcframework`.
All bundled components carry permissive or file-level copyleft licenses compatible with
Apple App Store static linking:

| Component | Upstream Source | Version / Commit | License |
|---|---|---|---|
| **Mozilla Bergamot Translator** | `browsermt/bergamot-translator` (via Vipi `android/vendor/bergamot`) | `v0.6.0` (`69c16b73`) | **MPL-2.0** |
| **Marian NMT (fork)** | `browsermt/marian-dev` (`marian-fork/`) | `v1.9.56+69c16b73` | **MIT** |
| **Google Ruy** | `google/ruy` (`marian-fork/src/3rd_party/ruy/`) | vendored in Bergamot | **Apache-2.0** |
| **pytorch/cpuinfo + clog** | `pytorch/cpuinfo` (`ruy/third_party/cpuinfo/`) | vendored in Ruy | **BSD-2-Clause** |
| **Google SentencePiece** | `google/sentencepiece` (`marian-fork/src/3rd_party/sentencepiece/`) | `0.1.94` | **Apache-2.0** |
| **Protobuf-Lite (builtin)** | `protocolbuffers/protobuf` (`sentencepiece/third_party/protobuf-lite/`) | `3.6.1` (`3006001`) | **BSD-3-Clause** |
| **yaml-cpp** | `jbeder/yaml-cpp` (`marian-fork/src/3rd_party/yaml-cpp/`) | vendored in Marian | **MIT** |
| **pathie-cpp** | `Quintus/pathie-cpp` (`marian-fork/src/3rd_party/pathie-cpp/`) | vendored in Marian | **BSD-2-Clause** |
| **Zero-PCRE2 Sentence Splitter** | Vipi `android/app/src/main/cpp/bergamot_ssplit.cpp` | Vipi first-party | **MIT / Vipi** (replaces PCRE2) |
| **Zstandard Single-File Decoder (`zstddeclib.c`)** | `https://github.com/facebook/zstd` | tag `v1.5.7` (`f8745da6ff1ad1e7bab384bd1f9d742439278e99`) | **BSD-3-Clause** (dual BSD-3-Clause / GPLv2; BSD-3-Clause selected) |
| **Google CLD3** | `https://github.com/google/cld3` | commit `b48dc46512566f5a2d41118c8c1116c4f96dc661` | **Apache-2.0** |

## Surgical Patches (`patches/`)

1. **`patches/0001-marian-ios-skip-terminate-handler.patch`**
   - Target: `marian-fork/src/common/logging.cpp`
   - Change: `#ifndef __ANDROID__` → `#if !defined(__ANDROID__) && !defined(__APPLE__)` on `unhandledException()` and `setErrorHandlers()`, preventing Marian from overwriting iOS `std::set_terminate` / crash reporters.
2. **`patches/0002-cpuinfo-apple-feat-dotprod-sysctl.patch`**
   - Target: `marian-fork/src/3rd_party/ruy/third_party/cpuinfo/src/arm/mach/init.c`
   - Change: Query `get_sys_info_by_name("hw.optional.arm.FEAT_DotProd") != 0` first (with fallback to the historical `CPUFAMILY_ARM_*` whitelist), enabling ARMv8.2 `SDOT` on A15+/A16/A17/A18/M2–M4 silicon.
3. **`patches/0003-cld3-top-n-probable-languages.patch`**
   - Target: `third_party/cld3/src/nnet_language_identifier.{h,cc}`
   - Change: Adds `NNetLanguageIdentifier::FindTopNProbableLanguages(text, num_langs)` returning the ranked top-N full-softmax BCP-47 hypotheses (including `-Latn` tags) with exact parity to `MLKitLanguageID.identifyPossibleLanguages`.
