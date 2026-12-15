"""Shtooka SWAC pack audio-only ingestor (zero GPL tools — pure Python index parser)."""

from __future__ import annotations

import os
import secrets
import shutil
import tarfile
from pathlib import Path

from ops.pronunciation_ingest.license_policy import classify_license
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    normalize_region_tag,
    normalize_term,
)
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lang_catalog import SHTOOKA_COMMONS_CATEGORIES
from ops.pronunciation_ingest.sources.wiktionary_commons import (
    fetch_commons_category_audio,
)

DEFAULT_SHTOOKA_BASE_URL = "https://shtooka.net/project/swac/"
DEFAULT_SHTOOKA_MIRRORS: tuple[str, ...] = ("https://download.shtooka.net/",)

# Commercial-safe Shtooka SWAC packs ONLY (CC-BY-2.0-FR / CC-BY-3.0 / CC0 / PD).
# Every downloaded pack's `index.tags.txt` license is ALSO re-verified at runtime!
SHTOOKA_ALLOWLISTED_PACKS: dict[str, tuple[tuple[str, str], ...]] = {
    "be": (("bel-balmaseda-words", "CC-BY-2.0-FR"),),
    "de": (("deu-balmaseda-words", "CC-BY-2.0-FR"),),
    "en": (("eng-balmaseda-words", "CC-BY-2.0-FR"),),
    "es": (("spa-balmaseda-words", "CC-BY-2.0-FR"),),
    "fr": (
        ("fra-balmaseda-words", "CC-BY-2.0-FR"),
        ("fra-sappey-words", "CC-BY-2.0-FR"),
    ),
    "it": (("ita-balmaseda-words", "CC-BY-2.0-FR"),),
    "nl": (("nld-balmaseda-words", "CC-BY-2.0-FR"),),
    "pl": (("pol-balmaseda-words", "CC-BY-2.0-FR"),),
    "pt": (("por-balmaseda-words", "CC-BY-2.0-FR"),),
    "ru": (("rus-balmaseda-words", "CC-BY-2.0-FR"),),
    "sv": (("swe-balmaseda-words", "CC-BY-2.0-FR"),),
    "uk": (("ukr-balmaseda-words", "CC-BY-2.0-FR"),),
    "zh": (("cmn-balmaseda-hsk1", "CC-BY-2.0-FR"),),
}

_REGION_NAME_TO_ISO: dict[str, str] = {
    "france": "FR",
    "canada": "CA",
    "quebec": "CA",
    "belgium": "BE",
    "switzerland": "CH",
    "united states": "US",
    "usa": "US",
    "united kingdom": "GB",
    "england": "GB",
    "australia": "AU",
    "germany": "DE",
    "austria": "AT",
    "spain": "ES",
    "mexico": "MX",
    "argentina": "AR",
    "colombia": "CO",
    "brazil": "BR",
    "portugal": "PT",
    "italy": "IT",
    "china": "CN",
    "taiwan": "TW",
    "japan": "JP",
    "south korea": "KR",
    "kenya": "KE",
    "tanzania": "TZ",
}


def parse_swac_index_tags(
    index_path: Path,
) -> tuple[dict[str, str], dict[str, dict[str, str]]]:
    """Parse a Shtooka SWAC `index.tags.txt` file into `(global_tags, file_sections)`."""
    global_tags: dict[str, str] = {}
    sections: dict[str, dict[str, str]] = {}
    current_section: str | None = None

    with index_path.open("r", encoding="utf-8", errors="replace") as fh:
        for raw_line in fh:
            line = raw_line.strip()
            if not line or line.startswith("#") or line.startswith(";"):
                continue
            if line.startswith("[") and line.endswith("]"):
                current_section = line[1:-1].strip()
                if current_section.upper() != "GLOBAL":
                    sections.setdefault(current_section, {})
                continue
            if "=" not in line or current_section is None:
                continue
            key, val = line.split("=", 1)
            key = key.strip().upper()
            val = val.strip()
            if current_section.upper() == "GLOBAL":
                global_tags[key] = val
            else:
                sections[current_section][key] = val
    return global_tags, sections


def load_shtooka_pack(
    pack_dir: Path,
    *,
    lang_filter: str | None = None,
    license_override: str | None = None,
) -> list[AudioCandidate]:
    """Ingest a local Shtooka SWAC audio collection directly from `index.tags.txt`."""
    index_path = pack_dir / "index.tags.txt"
    if not index_path.exists():
        raise FileNotFoundError(f"Shtooka SWAC index.tags.txt not found in {pack_dir}")

    global_tags, sections = parse_swac_index_tags(index_path)
    target_lang = canonical_lang_code(lang_filter) if lang_filter else None

    raw_lang = global_tags.get("SWAC_LANG") or global_tags.get("SWAC_SPEAK_LANG") or ""
    default_speaker = (
        global_tags.get("SWAC_SPEAK_NAME")
        or global_tags.get("SWAC_COLL_AUTHORS")
        or "Shtooka Speaker"
    )
    default_license = license_override or global_tags.get("SWAC_COLL_LICENSE", "")
    base_url = global_tags.get("SWAC_COLL_URL") or DEFAULT_SHTOOKA_BASE_URL
    if base_url.startswith("http://shtooka.net"):
        base_url = base_url.replace("http://", "https://", 1)
    if not base_url.endswith("/"):
        base_url = f"{base_url}/"

    default_region_raw = (
        global_tags.get("SWAC_SPEAK_LANG_COUNTRY")
        or global_tags.get("SWAC_SPEAK_LANG_REGION")
        or ""
    )

    candidates: list[AudioCandidate] = []
    for filename, tags in sections.items():
        item_lang_raw = tags.get("SWAC_LANG") or raw_lang
        if not item_lang_raw:
            continue
        try:
            canon_lang = canonical_lang_code(item_lang_raw)
        except ValueError:
            continue
        if target_lang and canon_lang != target_lang:
            continue

        display_text = (tags.get("SWAC_TEXT") or "").strip()
        if not display_text:
            continue
        canon_key = normalize_term(display_text, canon_lang)
        if not canon_key:
            continue

        speaker = (tags.get("SWAC_SPEAK_NAME") or default_speaker).strip()
        raw_license = (tags.get("SWAC_COLL_LICENSE") or default_license).strip()
        ipa = (tags.get("SWAC_PRON_PHON") or "").strip()
        region_raw = (
            tags.get("SWAC_SPEAK_LANG_COUNTRY")
            or tags.get("SWAC_SPEAK_LANG_REGION")
            or default_region_raw
        ).strip()
        iso_country = _REGION_NAME_TO_ISO.get(region_raw.lower(), region_raw)
        region_tag = normalize_region_tag(iso_country, canon_lang)

        local_audio = pack_dir / filename
        if not local_audio.exists():
            # Some SWAC packs list `.flac` in index while shipping `.ogg` or `.mp3`.
            stem = Path(filename).stem
            for ext in (".flac", ".ogg", ".wav", ".mp3", ".opus"):
                alt = pack_dir / f"{stem}{ext}"
                if alt.exists():
                    local_audio = alt
                    break

        slug = f"shtooka/{pack_dir.name}/{filename}"
        source_url = f"{base_url}{filename}"

        candidates.append(
            AudioCandidate(
                lang=canon_lang,
                display_text=display_text,
                canonical_key=canon_key,
                speaker_name=speaker,
                source_id="shtooka_swac",
                raw_license=raw_license,
                source_url=source_url,
                base_url=base_url,
                slug=slug,
                local_audio_path=local_audio if local_audio.exists() else None,
                region_tag=region_tag,
                ipa=ipa,
                is_phrase=len(canon_key.split()) > 1,
                is_studio=True,
                quality_score=0.95,
            )
        )
    return candidates


def _safe_extract_swac_tar(tar_path: Path, dest_dir: Path) -> Path:
    """Safely extract regular files from a SWAC `.tar` archive (blocks path traversal)."""
    dest_dir.mkdir(parents=True, exist_ok=True)
    resolved_root = dest_dir.resolve()
    with tarfile.open(tar_path, mode="r:*") as tf:
        for member in tf.getmembers():
            if not member.isfile():
                continue
            rel = Path(member.name)
            if rel.is_absolute() or ".." in rel.parts:
                continue
            # Flatten leading pack folder if present (e.g. `fra-balmaseda/index.tags.txt`).
            clean_name = rel.name
            if not clean_name:
                continue
            target = (dest_dir / clean_name).resolve()
            if target.parent != resolved_root:
                continue
            extracted = tf.extractfile(member)
            if extracted is None:
                continue
            tmp = dest_dir / f".{clean_name}.tmp.{os.getpid()}.{secrets.token_hex(4)}"
            try:
                with tmp.open("wb") as out_fh:
                    shutil.copyfileobj(extracted, out_fh, length=131_072)
                os.replace(tmp, target)
            except BaseException:
                tmp.unlink(missing_ok=True)
                raise
    return dest_dir


def fetch_shtooka_packs(
    lang: str,
    cache_dir: Path,
    http_client: PoliteHttpClient | None = None,
    *,
    mirror_base_urls: tuple[str, ...] = DEFAULT_SHTOOKA_MIRRORS,
    allow_commons_fallback: bool = True,
    commons_limit: int = 1000,
) -> list[AudioCandidate]:
    """Download, verify license, and load allowlisted Shtooka SWAC packs for `lang`.

    Strict commercial-safe enforcement:
    - Only downloads packs from `SHTOOKA_ALLOWLISTED_PACKS` (never NC/ND/GPL).
    - Re-verifies every extracted pack's `index.tags.txt` `SWAC_COLL_LICENSE` via
      `classify_license()` BEFORE admitting any candidates.
    - When `download.shtooka.net` mirrors are unavailable (e.g. NXDOMAIN), gracefully
      falls back to Wikimedia Commons `Category:Audio files from Shtooka Project (...)`
      where every file is individually verified via Commons `extmetadata`.
    """
    canon_lang = canonical_lang_code(lang)
    http = http_client or PoliteHttpClient()
    shtooka_root = cache_dir / "shtooka" / canon_lang
    candidates: list[AudioCandidate] = []

    for pack_name, expected_lic in SHTOOKA_ALLOWLISTED_PACKS.get(canon_lang, ()):
        if not classify_license(expected_lic).allowed:
            continue
        pack_dir = shtooka_root / pack_name
        index_path = pack_dir / "index.tags.txt"
        if not index_path.is_file():
            downloaded = False
            for base_url in mirror_base_urls:
                base = base_url.rstrip("/")
                for suffix in ("_flac.tar", "_ogg.tar", ".tar"):
                    tar_url = f"{base}/{pack_name}{suffix}"
                    tar_path = shtooka_root / f"{pack_name}{suffix}"
                    try:
                        if not tar_path.is_file() or tar_path.stat().st_size == 0:
                            http.download_to_file_streaming(tar_url, tar_path)
                        _safe_extract_swac_tar(tar_path, pack_dir)
                        if index_path.is_file():
                            downloaded = True
                            break
                    except (RuntimeError, OSError, tarfile.TarError):
                        tar_path.unlink(missing_ok=True)
                        continue
                if downloaded:
                    break

        if not index_path.is_file():
            continue

        # Re-verify actual license inside `index.tags.txt` (reject NC/ND/GPL/blank!).
        global_tags, _sections = parse_swac_index_tags(index_path)
        actual_lic = global_tags.get("SWAC_COLL_LICENSE", "").strip()
        if not classify_license(actual_lic).allowed:
            continue
        candidates.extend(load_shtooka_pack(pack_dir, lang_filter=canon_lang))

    if not candidates and allow_commons_fallback:
        commons_cat = SHTOOKA_COMMONS_CATEGORIES.get(canon_lang)
        if commons_cat:
            try:
                candidates.extend(
                    fetch_commons_category_audio(
                        commons_cat,
                        lang_filter=canon_lang,
                        limit=commons_limit,
                        client=http,
                    )
                )
            except RuntimeError:
                pass
    return candidates
