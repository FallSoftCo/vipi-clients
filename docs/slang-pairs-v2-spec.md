# VSL2 Direct Pairwise Casual Language Pack Specification

## 1. Motivation & Product Architecture

Vipi's `VSL1` single-language hub packs (`slang-{lang}-v1-{sha8}.vsl1.gz`, 65 languages × 5,000 casual phrases) deliver instant casual-register translation for every `en ↔ L` pair and two-hop coverage for all 4,160 non-English `X → Y` directions.

However, routing non-English pairs `X → Y` through an English hub (`X → en → Y`) introduces systematic linguistic loss wherever two languages share richer distinctions than English encodes:

| Distinction Flattened by English | Direct `A ↔ B` Pair Advantage |
|---|---|
| **Kinship specificity** (`older sister`, `older brother`, `maternal/paternal aunt/uncle`, `peer bro`) | `ta` `அக்கா` ↔ `hi` `दीदी` ↔ `ml` `ചേച്ചി` ↔ `te` `అక్క` ↔ `kn` `ಅಕ್ಕ`; `ja` `お姉ちゃん` ↔ `ko` `언니`/`누나` ↔ `zh` `姐姐` |
| **Inclusive vs. exclusive "we"** | `ta` `நாம` (incl.) / `நாங்க` (excl.) ↔ `ml` `നമ്മൾ` / `ഞങ്ങൾ` ↔ `te` `మనం` / `మేము`; `id`/`ms` `kita` vs `kami` |
| **Social & workplace rituals** | `ja` `お疲れ様` ↔ `ko` `수고했어` ↔ `zh` `辛苦了`; `ja` `いただきます` ↔ `ko` `잘 먹을게`; `ja` `ただいま` ↔ `ko` `다녀왔어` |
| **Shared cultural & religious blessings** | `ar` `إن شاء الله` ↔ `tr` `inşallah` ↔ `ur` `ان شاء اللہ` ↔ `fa` `انشاالله` ↔ `id`/`ms` `insyaallah`; `ar` `يعطيك العافية` ↔ `tr` `kolay gelsin`; `ar` `نعيماً` ↔ `tr` `sıhhatler olsun` |
| **Singular vs. plural "you" & gendered agreement** | `es` `tú`/`vosotros` ↔ `pt` `você`/`vocês`; `de` `du`/`ihr` ↔ `nl` `jij`/`jullie`; `hi`↔`ur` & `ar`↔`fa`/`tr` gender/familiarity parity |
| **Curated native slang & regional idioms** | Direct `A → B` translation of each language's 100–250 hand-curated native slang expressions without double-pivot drift |

**`VSL2` solves this directly** by packaging each unordered canonical language pair `A-B` (`lang_a < lang_b`) as a single, self-contained, bidirectional, zero-allocation, `mmap`-safe binary file containing both `A → B` and `B → A` sorted hash-indexed phrase tables over one shared deduplicated UTF-8 string pool.

---

## 2. Storage & Memory Budget Analysis

### Per-Pair Binary Budget
- Records per direction: ~5,250–5,600 (5,000 refined core casual phrases + ~100–250 directly mapped curated native idioms + ~180–300 bespoke pair-specific cultural/kinship/honorific idioms + collision-free Latin folded aliases where safe).
- Fixed record size: **32 bytes** (8-byte aligned).
  - Two directions: `~10,800 × 32 B ≈ 345 KB`.
- Shared deduplicated UTF-8 string pool:
  - Because `A` strings serve as both keys in `A → B` and targets in `B → A` (and symmetrically for `B`), virtually every phrase string is stored **once** rather than twice!
  - Typical pool size: `~260–420 KB` (even for multi-byte Indic/CJK scripts).
- **Total raw `.vsl2` size**: **~650–900 KB** for Latin/CJK/Arabic/Cyrillic pairs and **~1.0–1.25 MB** for dual 3-byte Indic-Indic pairs (strict hard ceiling `< 1.5 MiB` enforced by compiler).
- **Total gzipped `.vsl2.gz` size**: **~250–420 KB**.

### Full 65-Language Matrix Storage Projection
- Unordered bidirectional pairs across all 65 languages: `C(65, 2) = 2,080` pairs (`4,160` ordered directions).
- Projected total CDN storage (gzipped, empirically calibrated from all 30 Tier-1 pairs averaging `369 KB` gzipped): `2,080 × 369 KB ≈ 750 MiB` (`0.73 GiB`, **comfortably under 1 GB total CDN storage!**).
- Projected on-device storage per user: users install only their active conversation pairs (typically 1–3 pairs = **~0.8–2.5 MB raw**).

### iOS Notification Service Extension (`< 24 MB`) Memory Safety
- `Vsl2PairPackReader` opens files via `Data(contentsOf: url, options: .mappedIfSafe)` on iOS and `FileChannel.map(READ_ONLY)` on Android.
- `SlangPairPackLookupProvider.notificationExtension` caps cached `mmap` handles to **2 pair packs** (`~1.4 MB` total clean page-in-on-demand VM, near-zero dirty heap), leaving `> 22 MB` headroom inside the 24 MB NSE limit.

---

## 3. Binary Format (`VSL2`)

All multi-byte integers are **little-endian** with zero implicit padding.

### 3.1 Header (64 bytes, struct `<4sHH8s8sIIIIIII12s`)

| Offset | Size | Type | Field | Description |
|---:|---:|---|---|---|
| 0 | 4 | `char[4]` | `magic` | Exact ASCII bytes `"VSL2"` (`0x56 0x53 0x4C 0x32`) |
| 4 | 2 | `u16` | `version` | Format version: strictly `2` |
| 6 | 2 | `u16` | `flags` | Pack flags: bit 0 = `PACK_FLAG_DIRECT_REFINED` (`1 << 0`); bits 1..15 MUST be `0` (rejected if non-zero) |
| 8 | 8 | `char[8]` | `lang_a` | Canonical lowercase ISO code of language A, trailing-NUL-padded only (interior NULs rejected; `lang_a < lang_b` strictly!) |
| 16 | 8 | `char[8]` | `lang_b` | Canonical lowercase ISO code of language B, trailing-NUL-padded only (interior NULs rejected; `lang_a < lang_b` strictly!) |
| 24 | 4 | `u32` | `ab_off` | Byte offset to sorted `A → B` record array (`>= 64`, strictly disjoint from `ba` when both non-empty) |
| 28 | 4 | `u32` | `ab_count` | Number of 32-byte records in `A → B` table |
| 32 | 4 | `u32` | `ba_off` | Byte offset to sorted `B → A` record array |
| 36 | 4 | `u32` | `ba_count` | Number of 32-byte records in `B → A` table |
| 40 | 4 | `u32` | `pool_off` | Byte offset to shared UTF-8 string pool |
| 44 | 4 | `u32` | `pool_bytes` | Exact byte length of string pool (`pool_off + pool_bytes == file_len`) |
| 48 | 4 | `u32` | `payload_crc32` | IEEE CRC32 over `data[64 : EOF]` |
| 52 | 12 | `u8[12]` | `reserved` | MUST be all `0x00`; readers reject any non-zero byte |

Note that offsets `40..64` (`pool_off`, `pool_bytes`, `payload_crc32`, `reserved[12]`) are intentionally identical to `VSL1`.

### 3.2 Record (32 bytes, 8-byte aligned, struct `<QIHHIHHIHH`)

Each direction table (`ab` and `ba`) is strictly sorted ascending by `(key_hash, exact UTF-8 key bytes)`, guaranteeing `O(log N)` binary search with 100% FNV-1a 64-bit hash-collision safety.

| Offset | Size | Type | Field | Description |
|---:|---:|---|---|---|
| 0 | 8 | `u64` | `key_hash` | FNV-1a 64-bit hash over exact UTF-8 bytes of `key` (`offset=0xcbf29ce484222325`, `prime=0x100000001b3`) |
| 8 | 4 | `u32` | `key_off` | Byte offset into string pool for normalized source `key` |
| 12 | 2 | `u16` | `key_len` | UTF-8 byte length of `key` |
| 14 | 2 | `u16` | `entry_flags` | Entry metadata bitmask (see below) |
| 16 | 4 | `u32` | `target_off` | Byte offset into string pool for direct casual `target` |
| 20 | 2 | `u16` | `target_len` | UTF-8 byte length of `target` |
| 22 | 2 | `u16` | `gloss_len` | UTF-8 byte length of optional cultural/nuance note (`0` if absent) |
| 24 | 4 | `u32` | `gloss_off` | Byte offset into string pool for `gloss` (`0` when `gloss_len == 0`) |
| 28 | 2 | `u16` | `concept_id` | `1..5000` core concept ID, `5001..65535` bespoke cultural pair ID, `0` curated idiom / unlinked |
| 30 | 2 | `u16` | `reserved` | MUST be `0`; readers reject non-zero values |

#### Entry Flag Bits (`u16`)

| Bit(s) | Constant | Meaning |
|---:|---|---|
| `0` | `FLAG_ACCENT_FOLD_SAFE` | Safe to emit a collision-free unaccented alias (ONLY on Latin/Greek profiles with `accent_fold_safe=True`; NEVER on Indic, CJK, Thai, Semitic, Cyrillic, Georgian, or Vietnamese!) |
| `1` | `FLAG_POLARITY_QUESTION` | Key carries explicit `?` question polarity |
| `2` | `FLAG_POLARITY_EXCLAMATION` | Key carries explicit `!` exclamation polarity |
| `3` | `FLAG_IS_CULTURAL_IDIOM` | Bespoke pair-specific cultural/kinship/honorific/regional idiom |
| `4..7` | `REGISTER_MASK` (`>> 4`) | `0=casual`, `1=slang`, `2=idiom`, `3=internet`, `4=polite`, `5=kinship`, `6=honorific` |
| `8` | `FLAG_IS_FOLDED_ALIAS` | Compiler-synthesized unaccented alias pointing to the base entry |
| `9` | `FLAG_DIRECT_REFINED` | Explicitly audited/refined directly `A ↔ B` (non-pivot) |
| `10..15` | Reserved | Always `0` |

### 3.3 Shared UTF-8 String Pool

Immediately follows `ba` at `pool_off`. Every distinct UTF-8 byte sequence (key, target, gloss) is interned once. Empty strings encode as `(offset=0, length=0)`.

---

## 4. Lookup & Automatic VSL2 → VSL1 Fallback Pipeline

`SlangTranslationAugmenter` (both Kotlin `:core` and Swift `VipiCore`) executes:

1. Canonicalize `sourceLang` and `targetLang` (`no`/`nn`→`nb`, `fil`→`tl`, `iw`→`he`, `in`→`id`, `cmn`→`zh`, lowercase base tag). If empty, identical, or input blank → `Passthrough`.
2. **Direct VSL2 lookup (if optional `pairPackProvider` is supplied):**
   - Compute canonical unordered pair `(langA, langB) = sorted(src, dst)`.
   - Fetch `pairPack = pairPackProvider(langA, langB)` (strictly zero-network, `mmap` cache only).
   - If installed, run `SlangNormalizer.normalizeForLookup(text, src)` (exact 6-stage VSL1 normalizer!) and `pairPack.lookupDirect(text, sourceLang: src, targetLang: dst)` (polarity-first → neutral → elongation collapse → collision-free folded alias).
   - On hit with non-empty `target`: reattach envelope via `SlangNormalizer.reattachEnvelope(env, rec.target, targetLang: dst)` and return `DirectBypass(out, gloss)`.
3. **Automatic fallback to 65-pack VSL1 hub:**
   - Whenever a VSL2 pair pack is not downloaded yet or an utterance misses VSL2, fall seamlessly through to VSL1 (`en ↔ L`, two-hop `X → en → Y`, and VSL1 Section 2 shorthand canonicalization pre-NMT).

---

## 5. Content-Addressed Catalog (`pairs-catalog-v2.json`)

- CDN relative path format:
  `pairs/<lang_a>-<lang_b>/pair-<lang_a>-<lang_b>-v2-<gzip_sha256[:8]>.vsl2.gz`
- Catalog schema: `"vipi-slang-pair-cdn-catalog-2"` at `data/slang/pairs-catalog-v2.json`.
- Clients strictly validate:
  - `lang_a < lang_b`, `pair == "{lang_a}-{lang_b}"`
  - `remote_path` matches `^pairs/[a-z]{2,8}-[a-z]{2,8}/pair-[a-z]{2,8}-[a-z]{2,8}-v2-[0-9a-f]{8}\.vsl2\.gz$` with no `..`
  - `0 < gzip_bytes <= raw_bytes <= 8 MiB`
  - 64-char hex `raw_sha256` and `gzip_sha256`
  - HTTPS-only origin (loopback HTTP opt-in strictly for local tests)

---

## 6. Resumable Overlay Architecture & Safety Gates

To scale cleanly from Milestone 1 (30 flagship pairs) → Tier 2 → all 2,080 pairs without multi-gigabyte git bloat:

- Base scaffold is deterministically aligned from `data/slang/sources/{lang_a}.json`, `data/slang/sources/{lang_b}.json`, and `data/slang/canonical_en_phrases_5000_v2.json`.
- Pair-specific direct linguistic intelligence lives in compact, human-auditable, git-tracked overlays at `data/slang/pair_overlays/{lang_a}-{lang_b}.json` (`vipi-slang-pair-overlay-2`):
  - `refinements_ab` / `refinements_ba`: direct `A → B` and `B → A` concept refinements fixing English-bridge semantic drift, register loss, kinship/gender/politeness parity, and duplicate-key collisions across all 5,000 core concepts.
  - `curated_idioms_ab` / `curated_idioms_ba`: direct `A ↔ B` translations of each language's curated native slang/idioms (`origin != "vipi_casual_5k_v2"`).
  - `cultural_pairs_ab` / `cultural_pairs_ba`: 150–300 bespoke pair-specific cultural, kinship, honorific, inclusive/exclusive pronoun, and regional idioms that English collapses.

Every compiled pair MUST pass all mandatory QA gates before emission:
1. **Zero `' / '` or `'／'` slash leaks** in any key or target.
2. **Strict `accent_fold_safe` profile enforcement** (zero folded aliases on Indic, CJK, Thai, Semitic, Cyrillic, Georgian, or Vietnamese!).
3. **Zero control chars, U+FFFD mojibake, placeholders (`{0}`, `%s`, `<...>`, `TODO`), or markdown numbering prefixes**.
4. **Native script verification & formal-register lint** on both `lang_a` and `lang_b` using `scripts/slang_lang_profiles.py`.
5. **0% False-Positive Negative Corpus Gate** across formal/literal sentences in both `lang_a` and `lang_b`.
6. **Size cap `< 1.5 MiB` raw**, deterministic gzip (`mtime=0`), and **100% O(log N) binary-search round-trip verification** for every single record in both `ab` and `ba`.
