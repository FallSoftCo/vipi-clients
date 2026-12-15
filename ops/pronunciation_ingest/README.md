# Vipi Multi-Source Native Pronunciation Ingestion Pipeline (`ops/pronunciation_ingest`)

Deterministic, strictly commercial-safe offline compiler producing Vipi's unified `.vpack` v1 containers for both:

1. **Stage 1 Offline Core Packs** (`{lang}-core-v1.vpack`, `<= 15.5 MB`, ~5,500 top conversational surface forms)
2. **Stage 2 Hybrid `k ≈ 100` Privacy CDN Buckets** (`v1/{lang}/b/{bucket_hex}.vpack` + `v1/{lang}/bloom-v1.bin` + `catalog-v1.json`)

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

Any `NC`, `ND`, `GFDL`-only, `GPL`, `LGPL`, `AGPL`, `proprietary`, restricted, or blank/unknown license is hard-rejected and audit-logged. Every generated pack emits a companion `THIRD_PARTY_AUDIO_NOTICES.json` attribution ledger.

## Supported Clean Open Sources (`sources/`)

- `lingualibre.py` — Wikimedia Commons API / Lingua Libre category, word search, SPARQL, and offline JSONL dumps (preserving Arabic `tashkeel` display text while stripping in canonical lookup keys)
- `wiktionary_commons.py` — Wikimedia Commons studio/prefix collections (`De-*`, `Sw-ke-*`, `En-us/uk-*`) + Kaikki `wiktextract` JSONL IPA, dialect tags, and strict per-file Commons `extmetadata` verification
- `shtooka.py` — Pure-Python Shtooka SWAC `index.tags.txt` audio-only ingestor (zero GPL tools)
- `common_voice.py` — Mozilla Common Voice (`CC0-1.0`) TSV ingestor (`up_votes >= 2`, `down_votes == 0`, `1–6` words, `<= 4.5s`)
- `tatoeba.py` — Tatoeba `sentences_with_audio.csv` ingestor allowlisting only `CC0` / `CC BY` rows (`<= 6` words)
- `fleurs.py` — Google FLEURS (`CC BY 4.0`) manifest ingestor for underserved/long-tail languages (`sw`, `ar`, `ja`, `ko`, etc.)

## Usage

```bash
# Build from local source dumps
python3 -m ops.pronunciation_ingest build \
  --lang es \
  --lingualibre-jsonl /path/to/ll-spa.jsonl \
  --kaikki-jsonl /path/to/kaikki-es.jsonl \
  --common-voice-tsv /path/to/cv-es/validated.tsv \
  --output-dir /tmp/out-es

# Verify any .vpack file or directory of buckets
python3 -m ops.pronunciation_ingest verify /tmp/out-es

# Run pytest suite
pytest ops/pronunciation_ingest/tests/
```
