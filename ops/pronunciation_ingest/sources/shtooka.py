"""Shtooka SWAC pack audio-only ingestor (zero GPL tools — pure Python index parser)."""

from __future__ import annotations

from pathlib import Path

from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    normalize_region_tag,
    normalize_term,
)

DEFAULT_SHTOOKA_BASE_URL = "https://shtooka.net/project/swac/"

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
