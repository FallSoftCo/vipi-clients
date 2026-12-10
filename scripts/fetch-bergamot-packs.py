#!/usr/bin/env python3
"""Pin and fetch Mozilla Firefox Translations v3.0 (Bergamot, MPL-2.0) language packs.

Generates a deterministic SHA-256 manifest (`data/translation/bergamot-v3-manifest.json`)
grouping Mozilla Remote Settings records strictly by coherent `(version, architecture)`
bundles, and fetches/verifies Play Asset Delivery pack directories without committing
binary model weights into Git.
"""

from __future__ import annotations

import argparse
from collections import defaultdict
import hashlib
import io
import json
from pathlib import Path
import sys
import time
import urllib.request

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_MANIFEST = ROOT / "data" / "translation" / "bergamot-v3-manifest.json"
DEFAULT_PACKS_ROOT = ROOT / "android" / "assetpacks"
RECORDS_URL = (
    "https://firefox.settings.services.mozilla.com/v1/buckets/main/"
    "collections/translations-models-v2/records"
)
CDN_BASE = "https://firefox-settings-attachments.cdn.mozilla.net/"

# Maps Mozilla BCP-47 source/target tags to Vipi canonical language codes.
MOZILLA_TO_VIPI = {
    "nb": "no",
    "zh-Hans": "zh",
}

# Skip zh-Hant as a duplicate of canonical 'zh' (zh-Hans) until Vipi tracks script variants.
SKIP_MOZILLA_CODES = {"zh-Hant", "nn"}

# English display names for languages beyond ML Kit or needing canonical labels.
DISPLAY_NAMES = {
    "af": "Afrikaans",
    "ar": "Arabic",
    "az": "Azerbaijani",
    "be": "Belarusian",
    "bg": "Bulgarian",
    "bn": "Bengali",
    "bs": "Bosnian",
    "ca": "Catalan",
    "cs": "Czech",
    "da": "Danish",
    "de": "German",
    "el": "Greek",
    "es": "Spanish",
    "et": "Estonian",
    "eu": "Basque",
    "fa": "Persian",
    "fi": "Finnish",
    "fr": "French",
    "gl": "Galician",
    "gu": "Gujarati",
    "he": "Hebrew",
    "hi": "Hindi",
    "hr": "Croatian",
    "hu": "Hungarian",
    "id": "Indonesian",
    "is": "Icelandic",
    "it": "Italian",
    "ja": "Japanese",
    "kn": "Kannada",
    "ko": "Korean",
    "lt": "Lithuanian",
    "lv": "Latvian",
    "ml": "Malayalam",
    "mr": "Marathi",
    "ms": "Malay",
    "nl": "Dutch",
    "no": "Norwegian",
    "pl": "Polish",
    "pt": "Portuguese",
    "ro": "Romanian",
    "ru": "Russian",
    "sk": "Slovak",
    "sl": "Slovenian",
    "sq": "Albanian",
    "sr": "Serbian",
    "sv": "Swedish",
    "ta": "Tamil",
    "te": "Telugu",
    "th": "Thai",
    "tl": "Tagalog",
    "tr": "Turkish",
    "ug": "Uyghur",
    "uk": "Ukrainian",
    "ur": "Urdu",
    "vi": "Vietnamese",
    "zh": "Chinese",
}


def version_tuple(version: str) -> tuple[int, ...]:
    return tuple(int(part) if part.isdigit() else 0 for part in str(version).split("."))


def pack_name_for(vipi_code: str) -> str:
    clean = vipi_code.lower().replace("-", "_")
    return f"bergamot_{clean}"


def fetch_json(url: str) -> dict:
    req = urllib.request.Request(
        url, headers={"User-Agent": "Vipi-Bergamot-Packer/1.0"}
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def generate_manifest(manifest_path: Path) -> None:
    payload = fetch_json(RECORDS_URL)
    records = payload["data"]

    arch_rank = {"base-memory": 3, "base": 2, "tiny": 1}
    by_pair: dict[tuple[str, str], dict[tuple[str, str], dict[str, dict]]] = (
        defaultdict(lambda: defaultdict(dict))
    )
    for rec in records:
        src = rec.get("sourceLanguage")
        tgt = rec.get("targetLanguage")
        ft = rec.get("fileType")
        if not src or not tgt or not ft:
            continue
        if ft not in ("model", "lex", "vocab", "srcvocab", "trgvocab"):
            continue
        bkey = (str(rec.get("version", "0")), str(rec.get("architecture", "unknown")))
        by_pair[(src, tgt)][bkey][ft] = rec

    selected: dict[tuple[str, str], tuple[tuple[str, str], dict[str, dict]]] = {}
    for pair, bundles in by_pair.items():
        valid = [
            (bk, files)
            for bk, files in bundles.items()
            if "model" in files
            and ("vocab" in files or ("srcvocab" in files and "trgvocab" in files))
        ]
        if not valid:
            continue
        selected[pair] = max(
            valid, key=lambda kv: (version_tuple(kv[0][0]), arch_rank.get(kv[0][1], 0))
        )

    mozilla_langs = sorted(
        {s for s, t in selected if s != "en"} | {t for s, t in selected if t != "en"}
    )

    languages = []
    total_compressed = 0
    total_decompressed = 0

    for moz in mozilla_langs:
        if moz in SKIP_MOZILLA_CODES:
            continue
        if ("en", moz) not in selected or (moz, "en") not in selected:
            continue
        vipi_code = MOZILLA_TO_VIPI.get(moz, moz)
        pack_name = pack_name_for(vipi_code)

        directions = {}
        lang_comp = 0
        lang_decomp = 0
        for dir_key, pair in (("en_to_xx", ("en", moz)), ("xx_to_en", (moz, "en"))):
            (ver, arch), files = selected[pair]
            entries = []
            for ft in sorted(files):
                rec = files[ft]
                att = rec["attachment"]
                comp_sz = int(att["size"])
                decomp_sz = int(rec.get("decompressedSize") or 0)
                decomp_hash = str(rec.get("decompressedHash") or "").lower()
                if len(decomp_hash) != 64:
                    raise RuntimeError(
                        f"Missing SHA-256 decompressedHash for {pair} {ft}"
                    )
                lang_comp += comp_sz
                lang_decomp += decomp_sz
                entries.append(
                    {
                        "file_type": ft,
                        "name": rec["name"],
                        "url": CDN_BASE + att["location"],
                        "compressed_bytes": comp_sz,
                        "compressed_sha256": str(att["hash"]).lower(),
                        "decompressed_bytes": decomp_sz,
                        "decompressed_sha256": decomp_hash,
                    }
                )
            directions[dir_key] = {
                "source": pair[0],
                "target": pair[1],
                "version": ver,
                "architecture": arch,
                "files": entries,
            }

        total_compressed += lang_comp
        total_decompressed += lang_decomp
        languages.append(
            {
                "vipi_code": vipi_code,
                "mozilla_code": moz,
                "name_en": DISPLAY_NAMES.get(vipi_code, vipi_code),
                "pack_name": pack_name,
                "compressed_bytes": lang_comp,
                "decompressed_bytes": lang_decomp,
                "directions": directions,
            }
        )

    languages.sort(key=lambda row: row["vipi_code"])
    manifest = {
        "schema": "vipi-bergamot-manifest-1",
        "license": "MPL-2.0",
        "upstream_catalog": RECORDS_URL,
        "language_count": len(languages),
        "total_compressed_bytes": total_compressed,
        "total_decompressed_bytes": total_decompressed,
        "languages": languages,
    }
    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    manifest_path.write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(
        f"Wrote {manifest_path}: {len(languages)} bidirectional languages "
        f"({total_compressed / 1e6:.1f} MB zst / {total_decompressed / 1e6:.1f} MB extracted)"
    )


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def ensure_zstandard():
    try:
        import zstandard

        return zstandard
    except ImportError as exc:
        raise SystemExit(
            "zstandard is required for --fetch (run with python3 -m pip install zstandard "
            "or uvx --with zstandard python3 scripts/fetch-bergamot-packs.py ...)"
        ) from exc


def download_bytes(url: str, expected_sha256: str) -> bytes:
    for attempt in range(1, 5):
        try:
            req = urllib.request.Request(
                url, headers={"User-Agent": "Vipi-Bergamot-Packer/1.0"}
            )
            with urllib.request.urlopen(req, timeout=120) as resp:
                data = resp.read()
            actual = hashlib.sha256(data).hexdigest()
            if actual != expected_sha256:
                raise ValueError(
                    f"Compressed SHA-256 mismatch for {url}: expected {expected_sha256}, got {actual}"
                )
            return data
        except Exception as err:
            if attempt == 4:
                raise
            print(f"  retry {attempt}/4 for {url}: {err}", file=sys.stderr)
            time.sleep(2 * attempt)
    raise AssertionError("unreachable")


def fetch_packs(
    manifest_path: Path,
    packs_root: Path,
    selected_codes: list[str] | None,
    verify_only: bool,
) -> None:
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    rows = manifest["languages"]
    if selected_codes is not None:
        want = set(selected_codes)
        rows = [r for r in rows if r["vipi_code"] in want]
        missing = sorted(want - {r["vipi_code"] for r in rows})
        if missing:
            raise SystemExit(f"Unknown Bergamot language code(s): {missing}")

    zstd = None if verify_only else ensure_zstandard()
    dctx = zstd.ZstdDecompressor() if zstd else None

    verified_files = 0
    downloaded_files = 0
    for row in rows:
        code = row["vipi_code"]
        pack_dir = (
            packs_root
            / row["pack_name"]
            / "src"
            / "main"
            / "assets"
            / "bergamot"
            / code
        )
        if not verify_only:
            pack_dir.mkdir(parents=True, exist_ok=True)
        for dir_key, dinfo in row["directions"].items():
            sub = pack_dir / dir_key
            if not verify_only:
                sub.mkdir(parents=True, exist_ok=True)
            for fentry in dinfo["files"]:
                dest = sub / fentry["name"]
                exp_sz = fentry["decompressed_bytes"]
                exp_sha = fentry["decompressed_sha256"]
                if (
                    dest.exists()
                    and dest.stat().st_size == exp_sz
                    and sha256_file(dest) == exp_sha
                ):
                    verified_files += 1
                    continue
                if verify_only:
                    raise SystemExit(
                        f"Missing or corrupt Bergamot pack file: {dest} (expected {exp_sha})"
                    )
                raw_zst = download_bytes(fentry["url"], fentry["compressed_sha256"])
                with dctx.stream_reader(io.BytesIO(raw_zst)) as reader:
                    dec = reader.read()
                if len(dec) != exp_sz:
                    raise RuntimeError(
                        f"Decompressed size mismatch for {dest}: expected {exp_sz}, got {len(dec)}"
                    )
                dec_sha = hashlib.sha256(dec).hexdigest()
                if dec_sha != exp_sha:
                    raise RuntimeError(
                        f"Decompressed SHA-256 mismatch for {dest}: expected {exp_sha}, got {dec_sha}"
                    )
                tmp = dest.with_suffix(dest.suffix + ".tmp")
                tmp.write_bytes(dec)
                tmp.replace(dest)
                downloaded_files += 1
                verified_files += 1
        print(
            f"  [ok] {row['pack_name']:14s} ({code}: {row['name_en']}, "
            f"{row['decompressed_bytes'] / 1e6:.1f} MB)"
        )

    print(
        f"Verified {verified_files} files across {len(rows)} packs "
        f"({downloaded_files} freshly downloaded)."
    )


def generate_gradle_modules(manifest_path: Path, packs_root: Path) -> None:
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    count = 0
    for row in manifest["languages"]:
        pack_name = row["pack_name"]
        pack_dir = packs_root / pack_name
        pack_dir.mkdir(parents=True, exist_ok=True)
        gradle_file = pack_dir / "build.gradle.kts"
        content = (
            'plugins { id("com.android.asset-pack") }\n\n'
            "assetPack {\n"
            f'    packName.set("{pack_name}")\n'
            '    dynamicDelivery { deliveryType.set("on-demand") }\n'
            "}\n"
        )
        if (
            not gradle_file.exists()
            or gradle_file.read_text(encoding="utf-8") != content
        ):
            gradle_file.write_text(content, encoding="utf-8")
        count += 1
    print(
        f"Generated/verified {count} Play Asset Delivery module definitions under {packs_root}"
    )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, default=DEFAULT_MANIFEST)
    parser.add_argument("--packs-root", type=Path, default=DEFAULT_PACKS_ROOT)
    parser.add_argument("--generate-manifest", action="store_true")
    parser.add_argument("--generate-gradle", action="store_true")
    parser.add_argument("--fetch", action="store_true")
    parser.add_argument("--verify-only", action="store_true")
    parser.add_argument(
        "--languages",
        default="",
        help="Comma-separated Vipi language codes (or 'all' for every language in manifest)",
    )
    args = parser.parse_args()

    if args.generate_manifest:
        generate_manifest(args.manifest)

    if args.generate_gradle:
        generate_gradle_modules(args.manifest, args.packs_root)

    if args.fetch or args.verify_only:
        sel = None
        if args.languages and args.languages.lower() != "all":
            sel = [x.strip() for x in args.languages.split(",") if x.strip()]
        fetch_packs(args.manifest, args.packs_root, sel, verify_only=args.verify_only)

    if not (
        args.generate_manifest or args.generate_gradle or args.fetch or args.verify_only
    ):
        parser.print_help()
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
