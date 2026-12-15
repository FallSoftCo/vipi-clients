# Vipi Multi-Source Native Pronunciation Ingestion Pipeline (`ops/pronunciation_ingest`)

Deterministic, strictly commercial-safe offline compiler producing Vipi's unified `.vpack` v1 containers across **all 65 supported Vipi languages** (11 Core + 48 ML Kit + 6 Bergamot) for both:

1. **Stage 1 Offline Core Packs** (`v1/{lang}/{lang}-core-v1.vpack`, `<= 15.5 MB`, up to 5,500 top conversational surface forms)
2. **Stage 2 Hybrid `k ≈ 100` Privacy CDN Buckets** (`v1/{lang}/b/{bucket_hex}.vpack` + `v1/{lang}/bloom-v1.bin` + `v1/{lang}/THIRD_PARTY_AUDIO_NOTICES.json` + unified `v1/catalog-v1.json`)

## Strict Commercial-Safe License Policy

Only 7 exact allowlisted licenses (mapped to `.vpack` v1 `license_id` `0..6`) can enter any pack:

| `license_id` | SPDX ID | Legal Code |
| :---: | :--- | :--- |
| `0` | `CC0-1.0` | CC0 1.0 Universal Public Domain Dedication |
| `1` | `PD` | Public Domain |
| `2` | `CC-BY-2.0-FR` | Creative Commons Attribution 2.0 France |
| `3` | `CC-BY-3.0` | Creative Commons Attribution 3.0 Unported |
| `4` | `CC-BY-4.0` | Creative Commons Attribution 4.0 International |
| `5` | `CC-BY-SA-3.0` | Creative Commons Attribution-ShareAlike 3.0 Unported |
| `6` | `CC-BY-SA-4.0` | Creative Commons Attribution-ShareAlike 4.0 International |

Any `NC`, `ND`, `GFDL`-only, `GPL`, `LGPL`, `AGPL`, `proprietary`, restricted, or blank/unknown license is hard-rejected and audit-logged on metadata BEFORE any audio download occurs. Every generated pack and unified CDN tree emits companion `THIRD_PARTY_AUDIO_NOTICES.json` ledgers.

## Supported Commercial-Safe Open Sources (`sources/`)

- `lang_catalog.py` — Canonical 65-language registry mapping every Vipi language across Lingua Libre, Wikimedia Commons categories/studio prefixes, Google FLEURS (60/65 live), Mozilla Common Voice 22.0 (58/65 live, incl. Uyghur `ug`), Tatoeba, Kaikki/Wiktionary, and `FrequencyWords` 2018.
- `lingualibre.py` — Wikimedia Commons API / Lingua Libre category crawler (50 files/batch, incl. `Q9129` Modern Greek), word search, SPARQL, and offline JSONL dumps.
- `wiktionary_commons.py` & `kaikki.py` — Wikimedia Commons pronunciation categories (`Category:{Language} pronunciation`, Spell4Wiki, Shtooka mirrors) + unambiguous studio prefixes (`Sw-ke-*`, `En-us-*`, `De-at-*`) + Kaikki `wiktextract` JSONL IPA extraction.
- `shtooka.py` — Pure-Python Shtooka SWAC `index.tags.txt` parser & safe tar fetcher with runtime license re-verification + Commons Shtooka fallback.
- `fleurs.py` — Google FLEURS (`CC-BY-4.0`) HuggingFace TSV-first selective `.tar.gz` fetcher (skips archives with zero qualifying utterances; relaxes caps to `<= 8` words / `<= 6s` on sparse single-word languages).
- `common_voice.py` — Mozilla Common Voice 22.0 (`CC0-1.0`) ungated HuggingFace TSV-first selective `.tar` fetcher (`up_votes >= 2`, `down_votes == 0`).
- `tatoeba.py` — Tatoeba shared `sentences_with_audio.tar.bz2` + per-language export fetcher allowing ONLY `CC0` / `CC-BY` / `CC-BY-SA` rows.
- `preselector.py` — Metadata-first frequency-prioritized pre-selection (`FrequencyWords` + multi-speaker consensus + provisional anchor continuity) BEFORE downloading raw audio.

## Subcommands

```bash
# 1. Multi-source deep ingest for one or more languages (or 'all' for all 65)
python3 -m ops.pronunciation_ingest ingest \
  --langs es,el,sw \
  --output-dir /mnt/extradrive1/vipi-voices-build \
  --cache-dir /mnt/extradrive1/vipi-voices-cache \
  --max-core-terms 5500 \
  --max-stage2-terms 10000 \
  --workers 12

# 2. Merge & verify multi-host shards into unified v1/catalog-v1.json (Android+iOS parity)
python3 -m ops.pronunciation_ingest merge-catalog \
  --input-dir /mnt/extradrive1/vipi-voices-local \
  --input-dir /mnt/extradrive1/vipi-voices-bld \
  --output-dir /mnt/extradrive1/vipi-voices-unified

# 3. Verify all .vpack files, buckets, Bloom filters & catalog-v1.json parity
python3 -m ops.pronunciation_ingest verify /mnt/extradrive1/vipi-voices-unified

# 4. Resumable SHA-256 Bunny Storage upload (uploads v1/catalog-v1.json atomically LAST + purges Pull Zone)
python3 -m ops.pronunciation_ingest upload-bunny \
  --cdn-root /mnt/extradrive1/vipi-voices-unified \
  --env-file /home/ai/.config/vipi/bunny-voices.env \
  --dry-run

# 5. Run full test suite
pytest ops/pronunciation_ingest/tests/
```
