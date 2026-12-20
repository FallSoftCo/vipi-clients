#!/usr/bin/env python3
"""Curate and deterministically package Vipi's four Zero-GPL reading lexicons.

Reads prototype TSV.gz lexicons produced from verified Zero-GPL upstreams
(CC0-1.0, CC BY 4.0, CC BY-SA 4.0, Apache-2.0, MIT, Unicode License), applies
audited curation fixes (e.g. stripping Thai maiyamok `ๆ` keys so runtime
reduplication expands cleanly, fixing top-frequency English-bias / isolated
neural-vocalizer glitches), writes deterministic mtime=0 gzip files under
`data/readings/`, mirrors byte-identical copies into
`ios/VipiCore/Sources/VipiCore/Resources/`, and emits `*.provenance.json`.
"""

import argparse
import gzip
import hashlib
import io
import json
from pathlib import Path
import re
import unicodedata

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_INPUT = Path(
    "/home/ai/.gemini/antigravity-cli/brain/"
    "28031b9e-85e0-4e30-88df-d2c4d9891035/scratch/lexicon-research/out"
)

ASCII_READING_RE = re.compile(r"^[a-z][a-z'\-]*[a-z']$|^[a-z]$")

FA_OVERRIDES = {
    "خوشوقتم": "khoshvaqtam",
    "عصر": "asr",
    "خوشحالم": "khoshhalam",
}

UR_OVERRIDES = {
    "اللہ": "allah",
    "مل": "mil",
    "ملتے": "milte",
    "بہتر": "behtar",
    "براہ": "barah",
    "دیر": "der",
    "چل": "chal",
    "تر": "tar",
    "سن": "sun",
    "ڈی": "di",
    "ٹریفک": "traffic",
    "واش": "wash",
    "ہوٹل": "hotel",
    "وائی": "wai",
    "فائی": "fai",
    "پروگرام": "program",
}

HE_OVERRIDES = {
    "טובה": "tova",
    "נעים": "na'im",
    "בבוקר": "baboker",
    "נתראה": "nitra'e",
    "מזג": "mezeg",
    "מאחר": "me'acher",
    "הבית": "habayit",
    "אתן": "aten",
    "הולכת": "holekhet",
    "מתי": "matai",
    "בצהריים": "batzohorayim",
    "וויפי": "waifai",
}

SPECS = [
    {
        "language": "th",
        "policy": "th-readings-1",
        "source_file": "th-reading-cc0-v1.tsv.gz",
        "runtime_data": "thai-reading.tsv.gz",
        "provenance_file": "thai-reading.provenance.json",
        "strip_substring": "ๆ",
        "overrides": {},
        "license": "CC0-1.0 + Apache-2.0 + Unicode-3.0",
        "upstreams": [
            {
                "name": "wannaphong/thai-romanization (thai2rom-dataset)",
                "license": "CC0-1.0 / Apache-2.0",
                "attribution": "thai2rom-dataset (CC0-1.0) and thai-romanization (Apache-2.0) by Wannaphong Phatthiyaphaibun.",
                "url": "https://github.com/wannaphong/thai-romanization",
            },
            {
                "name": "PyThaiNLP corpus (tnc_freq.txt, words_th.txt)",
                "license": "CC0-1.0",
                "attribution": "PyThaiNLP tnc_freq.txt and words_th.txt (CC0-1.0).",
                "url": "https://github.com/PyThaiNLP/pythainlp",
            },
            {
                "name": "PyThaiNLP icubrk_th.txt (ICU Thai BreakIterator dictionary)",
                "license": "Unicode License Agreement (2016) / Unicode-3.0",
                "attribution": "Copyright © Unicode, Inc. ICU Thai word-break dictionary.",
                "url": "https://www.unicode.org/license.txt",
            },
            {
                "name": "PyThaiNLP thai2rom_onnx",
                "license": "Apache-2.0",
                "attribution": "PyThaiNLP thai2rom_onnx (Apache-2.0) fallback for rare OOV ICU tokens.",
                "url": "https://github.com/PyThaiNLP/pythainlp",
            },
        ],
        "semantics": (
            "Frequency-ordered RTGS Thai reading lexicon derived from pure CC0-1.0, "
            "Apache-2.0, and Unicode-licensed sources (zero GPL/LGPL, zero CC BY-SA). "
            "Keys containing maiyamok (ๆ) are excluded so runtime ICU/NLTokenizer "
            "segmentation expands reduplication cleanly."
        ),
    },
    {
        "language": "fa",
        "policy": "fa-readings-1",
        "source_file": "fa-reading-v1.tsv.gz",
        "runtime_data": "persian-reading.tsv.gz",
        "provenance_file": "persian-reading.provenance.json",
        "strip_substring": None,
        "overrides": FA_OVERRIDES,
        "license": "CC0-1.0 + MIT + Apache-2.0 + CC-BY-SA-4.0",
        "upstreams": [
            {
                "name": "MahtaFetrat/HomoRich-G2P-Persian",
                "license": "CC0-1.0",
                "attribution": "HomoRich-G2P-Persian (CC0-1.0 Public Domain).",
                "url": "https://huggingface.co/datasets/MahtaFetrat/HomoRich-G2P-Persian",
            },
            {
                "name": "mehdi-hf/persian-g2p-tiny (base google/byt5-small)",
                "license": "MIT / Apache-2.0",
                "attribution": "persian-g2p-tiny (MIT) fine-tuned from google/byt5-small (Apache-2.0).",
                "url": "https://huggingface.co/mehdi-hf/persian-g2p-tiny",
            },
            {
                "name": "HermitDave FrequencyWords 2018 (fa_50k.txt)",
                "license": "MIT / CC-BY-SA-4.0",
                "attribution": "Copyright (c) 2016 Hermit Dave (MIT code; CC BY-SA 4.0 OpenSubtitles-derived frequencies).",
                "url": "https://github.com/hermitdave/FrequencyWords",
            },
            {
                "name": "rspeer/wordfreq (fa)",
                "license": "Apache-2.0 / CC-BY-SA-4.0",
                "attribution": "wordfreq by Robyn Speer (Apache-2.0 code; CC BY-SA 4.0 frequency data).",
                "url": "https://github.com/rspeer/wordfreq",
            },
        ],
        "semantics": (
            "Frequency-ordered learner phonetic Persian (Farsi) reading lexicon retaining "
            "both ZWNJ and stripped-ZWNJ forms with curated conversational overrides; "
            "zero GPL/LGPL sources."
        ),
    },
    {
        "language": "ur",
        "policy": "ur-readings-1",
        "source_file": "ur-reading-v1.tsv.gz",
        "runtime_data": "urdu-reading.tsv.gz",
        "provenance_file": "urdu-reading.provenance.json",
        "strip_substring": None,
        "overrides": UR_OVERRIDES,
        "license": "CC-BY-SA-4.0 + Apache-2.0 + MIT",
        "upstreams": [
            {
                "name": "Kaikki / English Wiktionary Urdu",
                "license": "CC-BY-SA-4.0",
                "attribution": "Wiktionary contributors via Kaikki.org (CC BY-SA 4.0).",
                "url": "https://kaikki.org/dictionary/index.html",
            },
            {
                "name": "humair025/zuhri",
                "license": "Apache-2.0",
                "attribution": "humair025/zuhri Urdu G2P dataset (Apache-2.0).",
                "url": "https://huggingface.co/datasets/humair025/zuhri",
            },
            {
                "name": "AI4Bharat IndicXlit v1.0 (wasi-master/indicxlit-onnx)",
                "license": "MIT",
                "attribution": "Copyright (c) 2022 AI4Bharat (MIT License); ONNX export wasi-master/indicxlit-onnx.",
                "url": "https://github.com/AI4Bharat/IndicXlit",
            },
            {
                "name": "HermitDave FrequencyWords 2018 (ur_full.txt) & rspeer/wordfreq",
                "license": "MIT / Apache-2.0 / CC-BY-SA-4.0",
                "attribution": "Frequency selection from HermitDave FrequencyWords and rspeer/wordfreq (CC BY-SA 4.0 data).",
                "url": "https://github.com/hermitdave/FrequencyWords",
            },
        ],
        "semantics": (
            "Frequency-ordered clean learner Roman Urdu reading lexicon with deterministic "
            "noon-ghunna nasalization, zero dotted circles, and curated overrides for "
            "top-frequency IndicXlit English-bias spellings; zero GPL/LGPL sources."
        ),
    },
    {
        "language": "he",
        "policy": "he-readings-1",
        "source_file": "he-reading-v1.tsv.gz",
        "runtime_data": "hebrew-reading.tsv.gz",
        "provenance_file": "hebrew-reading.provenance.json",
        "strip_substring": None,
        "overrides": HE_OVERRIDES,
        "license": "CC-BY-4.0 + CC-BY-SA-4.0 + MIT + Apache-2.0",
        "upstreams": [
            {
                "name": "dicta-il/dictabert-large-char-menaked",
                "license": "CC-BY-4.0",
                "attribution": "DictaBERT-large-char-menaked by Dicta (The Israel Center for Text Analysis), CC BY 4.0.",
                "url": "https://huggingface.co/dicta-il/dictabert-large-char-menaked",
            },
            {
                "name": "Kaikki / English Wiktionary Hebrew",
                "license": "CC-BY-SA-4.0",
                "attribution": "Wiktionary contributors via Kaikki.org (CC BY-SA 4.0).",
                "url": "https://kaikki.org/dictionary/index.html",
            },
            {
                "name": "elazarg/nakdimon v2.0.0",
                "license": "MIT",
                "attribution": "Nakdimon Hebrew diacritizer by Elazar Gershuni (MIT License).",
                "url": "https://github.com/elazarg/nakdimon",
            },
            {
                "name": "HermitDave FrequencyWords 2018 (he_50k.txt) & rspeer/wordfreq",
                "license": "MIT / Apache-2.0 / CC-BY-SA-4.0",
                "attribution": "Frequency selection from HermitDave FrequencyWords and rspeer/wordfreq (CC BY-SA 4.0 data).",
                "url": "https://github.com/hermitdave/FrequencyWords",
            },
        ],
        "semantics": (
            "Frequency-ordered Modern Israeli Hebrew phonetic reading lexicon built from "
            "DictaBERT (CC BY 4.0), canonical Wiktionary lemmas (CC BY-SA 4.0), and "
            "Nakdimon v2.0.0 (MIT) with curated conversational overrides; zero GPL/LGPL sources."
        ),
    },
]


def deterministic_gzip(raw: bytes) -> bytes:
    buf = io.BytesIO()
    with gzip.GzipFile(
        filename="", mode="wb", fileobj=buf, compresslevel=9, mtime=0
    ) as gz:
        gz.write(raw)
    return buf.getvalue()


def validate_entry(lang: str, key: str, value: str) -> None:
    if (
        not key
        or not value
        or "\t" in key
        or "\n" in key
        or "\t" in value
        or "\n" in value
    ):
        raise ValueError(f"[{lang}] malformed entry: {key!r} -> {value!r}")
    if "\u25cc" in key or "\u25cc" in value:
        raise ValueError(f"[{lang}] dotted circle in {key!r} -> {value!r}")
    if not ASCII_READING_RE.match(value):
        raise ValueError(f"[{lang}] non-clean ASCII reading: {key!r} -> {value!r}")
    for ch in value:
        if unicodedata.category(ch).startswith("M"):
            raise ValueError(f"[{lang}] combining mark in {key!r} -> {value!r}")


def process_spec(spec: dict, input_dir: Path, out_dir: Path, ios_dir: Path) -> dict:
    lang = spec["language"]
    src = input_dir / spec["source_file"]
    if not src.is_file():
        raise FileNotFoundError(f"Missing source lexicon: {src}")
    seen: dict[str, str] = {}
    order: list[str] = []
    stripped = 0
    strip_sub = spec["strip_substring"]
    with gzip.open(src, "rt", encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if not line:
                continue
            key, value = line.split("\t", 1)
            key = unicodedata.normalize("NFC", key)
            if strip_sub and strip_sub in key:
                stripped += 1
                continue
            if key in seen:
                continue
            value = spec["overrides"].get(key, value)
            validate_entry(lang, key, value)
            seen[key] = value
            order.append(key)
    added_overrides = 0
    for key, value in spec["overrides"].items():
        key = unicodedata.normalize("NFC", key)
        validate_entry(lang, key, value)
        if key not in seen:
            seen[key] = value
            order.append(key)
            added_overrides += 1
    raw = "".join(f"{k}\t{seen[k]}\n" for k in order).encode("utf-8")
    gz_bytes = deterministic_gzip(raw)
    sha256 = hashlib.sha256(gz_bytes).hexdigest()

    out_path = out_dir / spec["runtime_data"]
    out_path.write_bytes(gz_bytes)
    ios_path = ios_dir / spec["runtime_data"]
    ios_path.write_bytes(gz_bytes)

    prov = {
        "schema": "vipi-reading-data-provenance-1",
        "language": lang,
        "policy": spec["policy"],
        "runtime_data": spec["runtime_data"],
        "entries": len(order),
        "bytes": len(gz_bytes),
        "uncompressed_bytes": len(raw),
        "sha256": sha256,
        "source_export": "scripts/curate-reading-lexicons.py",
        "license": spec["license"],
        "upstreams": spec["upstreams"],
        "curation": {
            "stripped_keys": stripped,
            "overrides_applied": len(spec["overrides"]),
            "overrides_added": added_overrides,
        },
        "reproduce": (
            f"python3 scripts/curate-reading-lexicons.py --input-dir <lexicon-out-dir>"
        ),
        "semantics": spec["semantics"],
    }
    prov_path = out_dir / spec["provenance_file"]
    prov_path.write_text(
        json.dumps(prov, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
    )
    return prov


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input-dir", type=Path, default=DEFAULT_INPUT)
    args = parser.parse_args()
    out_dir = ROOT / "data/readings"
    ios_dir = ROOT / "ios/VipiCore/Sources/VipiCore/Resources"
    out_dir.mkdir(parents=True, exist_ok=True)
    ios_dir.mkdir(parents=True, exist_ok=True)
    results = [process_spec(spec, args.input_dir, out_dir, ios_dir) for spec in SPECS]
    print(
        json.dumps(
            [
                {
                    "lang": r["language"],
                    "file": r["runtime_data"],
                    "entries": r["entries"],
                    "bytes": r["bytes"],
                    "sha256": r["sha256"],
                    "curation": r["curation"],
                }
                for r in results
            ],
            indent=2,
        )
    )


if __name__ == "__main__":
    main()
