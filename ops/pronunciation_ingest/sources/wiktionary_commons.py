"""Wikimedia Commons studio & pronunciation category connector (`De-*`, `Sw-ke-*`, `En-us/uk-*`)."""

from __future__ import annotations

import re
import urllib.parse
from dataclasses import dataclass

from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    normalize_region_tag,
    normalize_term,
)
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lingualibre import (
    COMMONS_API_URL,
    COMMONS_FILE_BASE_URL,
    candidate_from_commons_page,
    is_lingualibre_style_title,
    strip_html,
)

# Studio / high-coverage Commons filename patterns:
#   De-sprechen.ogg, De-at-Haus.ogg, Sw-ke-kitabu.flac, En-us-hello.ogg, Fr-bonjour.ogg
_COMMONS_WORD_RE = re.compile(
    r"^(?:File:)?(?P<lang>[A-Za-z]{2,3})(?:-(?P<region>[A-Za-z]{2,4}))?-(?P<term>.+?)\.(?P<ext>ogg|oga|flac|wav|opus|mp3)$",
    re.IGNORECASE,
)

# Known studio collections on Commons (e.g. Waithera Were's 16.6K Sw-ke-*.flac, De-*, Nl-*).
_KNOWN_STUDIO_PREFIXES = (
    "sw-ke-",
    "en-us-",
    "en-uk-",
    "de-",
    "nl-",
    "pl-",
    "ru-",
    "uk-",
    "be-",
    "hu-",
    "lv-",
    "cs-",
    "sv-",
    "fr-",
    "ta-",
)

# Known valid two-letter country/dialect codes that appear as 2nd segment in Commons filenames.
_VALID_REGION_CODES = {
    "us",
    "uk",
    "gb",
    "au",
    "ca",
    "nz",
    "ie",
    "mx",
    "es",
    "ar",
    "co",
    "cl",
    "pe",
    "fr",
    "be",
    "ch",
    "de",
    "at",
    "br",
    "pt",
    "ke",
    "tz",
    "eg",
    "dz",
    "ma",
    "lb",
    "jp",
    "kr",
    "cn",
    "tw",
    "it",
}


@dataclass(slots=True)
class CommonsFileMeta:
    """Verified Wikimedia Commons file metadata fetched from `extmetadata`."""

    title: str
    speaker_name: str
    raw_license: str
    audio_url: str | None
    source_url: str


def parse_commons_audio_filename(filename: str) -> tuple[str, str, str] | None:
    """Parse `De-sprechen.ogg`, `Sw-ke-kitabu.flac`, `En-us-hello.ogg`, etc.

    Returns `(canon_lang, region_tag, display_term)`.
    """
    cleaned = filename.strip().replace("_", " ")
    if cleaned.lower().startswith("file:"):
        cleaned = cleaned[5:]
    if cleaned.upper().startswith("LL-Q"):
        return None
    match = _COMMONS_WORD_RE.match(cleaned)
    if not match:
        return None

    lang_part = match.group("lang").lower()
    region_part = (match.group("region") or "").lower()
    term_part = match.group("term").strip()

    try:
        canon_lang = canonical_lang_code(lang_part)
    except ValueError:
        return None

    if region_part and region_part not in _VALID_REGION_CODES:
        term_part = f"{region_part}-{term_part}"
        region_part = ""

    term_part = re.sub(r"\s*\(\d+\)$", "", term_part).strip()
    if not term_part:
        return None

    region_tag = (
        normalize_region_tag(f"{canon_lang}-{region_part}", canon_lang)
        if region_part
        else canon_lang
    )
    return canon_lang, region_tag, term_part


def _commons_file_url(title: str) -> str:
    slug = title[5:] if title.startswith("File:") else title
    encoded = urllib.parse.quote(slug.replace(" ", "_"), safe="/():,-.")
    return f"{COMMONS_FILE_BASE_URL}{encoded}"


def _extract_meta_from_page(page: dict[str, object]) -> CommonsFileMeta | None:
    title = str(page.get("title") or "").strip()
    if not title:
        return None
    imageinfo = page.get("imageinfo")
    if (
        not isinstance(imageinfo, list)
        or not imageinfo
        or not isinstance(imageinfo[0], dict)
    ):
        return None
    info = imageinfo[0]
    ext = info.get("extmetadata")
    ext_dict = ext if isinstance(ext, dict) else {}

    def _get_ext(key: str) -> str:
        entry = ext_dict.get(key)
        if isinstance(entry, dict) and entry.get("value") is not None:
            return strip_html(str(entry["value"]))
        return ""

    raw_license = _get_ext("LicenseShortName") or _get_ext("License")
    speaker = _get_ext("Artist") or str(info.get("user") or "").strip()
    audio_url = str(info.get("url") or "").strip() or None
    source_url = str(info.get("descriptionurl") or "").strip() or _commons_file_url(
        title
    )
    return CommonsFileMeta(
        title=title,
        speaker_name=speaker,
        raw_license=raw_license,
        audio_url=audio_url,
        source_url=source_url,
    )


def fetch_commons_file_metadata(
    filenames: list[str],
    *,
    client: PoliteHttpClient | None = None,
) -> dict[str, CommonsFileMeta]:
    """Batch-fetch Wikimedia Commons `extmetadata` (50 titles/request) for license gating."""
    http = client or PoliteHttpClient()
    meta_map: dict[str, CommonsFileMeta] = {}
    unique = []
    seen: set[str] = set()
    for name in filenames:
        slug = name.strip()
        if not slug:
            continue
        if not slug.startswith("File:"):
            slug = f"File:{slug}"
        norm = slug.replace(" ", "_")
        if norm not in seen:
            seen.add(norm)
            unique.append(slug)

    for start in range(0, len(unique), 50):
        chunk = unique[start : start + 50]
        data = http.get_json(
            COMMONS_API_URL,
            params={
                "action": "query",
                "format": "json",
                "titles": "|".join(chunk),
                "prop": "imageinfo",
                "iiprop": "url|user|extmetadata|size|mime",
            },
        )
        query = data.get("query")
        if not isinstance(query, dict):
            continue
        pages = query.get("pages")
        if not isinstance(pages, dict):
            continue
        for page in pages.values():
            if not isinstance(page, dict) or "missing" in page:
                continue
            meta = _extract_meta_from_page(page)
            if meta is not None:
                key = meta.title[5:] if meta.title.startswith("File:") else meta.title
                meta_map[key.replace(" ", "_")] = meta
                meta_map[key] = meta
    return meta_map


def _candidate_from_commons_page(
    page: dict[str, object],
    *,
    lang_filter: str | None = None,
) -> AudioCandidate | None:
    meta = _extract_meta_from_page(page)
    if meta is None:
        return None
    title = meta.title
    if is_lingualibre_style_title(title):
        ll_cand = candidate_from_commons_page(page, fallback_lang=lang_filter)
        if ll_cand is not None and (not lang_filter or ll_cand.lang == lang_filter):
            return ll_cand
        return None

    parsed = parse_commons_audio_filename(title)
    if parsed is None:
        return None
    canon_lang, region_tag, display_term = parsed
    if lang_filter and canon_lang != lang_filter:
        return None
    canon_key = normalize_term(display_term, canon_lang)
    if not canon_key:
        return None
    slug = (title[5:] if title.startswith("File:") else title).replace(" ", "_")
    return AudioCandidate(
        lang=canon_lang,
        display_text=display_term,
        canonical_key=canon_key,
        speaker_name=meta.speaker_name,
        source_id="wiktionary_commons",
        raw_license=meta.raw_license,
        source_url=meta.source_url,
        base_url=COMMONS_FILE_BASE_URL,
        slug=slug,
        audio_url=meta.audio_url,
        region_tag=region_tag,
        is_phrase=len(canon_key.split()) > 1,
        is_studio=slug.lower().startswith(_KNOWN_STUDIO_PREFIXES),
    )


def fetch_commons_prefix_audio(
    prefix: str,
    *,
    limit: int = 50,
    lang_filter: str | None = None,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Fetch Wikimedia Commons studio collections by filename prefix (`De-`, `Sw-ke-`, `En-us-`)."""
    http = client or PoliteHttpClient()
    target_lang = canonical_lang_code(lang_filter) if lang_filter else None
    candidates: list[AudioCandidate] = []
    seen_slugs: set[str] = set()
    gap_continue: str | None = None
    remaining = limit

    while remaining > 0:
        batch = min(50, remaining)
        params: dict[str, str | int] = {
            "action": "query",
            "format": "json",
            "generator": "allpages",
            "gapnamespace": 6,
            "gapprefix": prefix,
            "gaplimit": batch,
            "prop": "imageinfo",
            "iiprop": "url|user|extmetadata|size|mime",
        }
        if gap_continue:
            params["gapcontinue"] = gap_continue
        data = http.get_json(COMMONS_API_URL, params=params)
        pages = (
            data.get("query", {}).get("pages")
            if isinstance(data.get("query"), dict)
            else None
        )
        if isinstance(pages, dict):
            for page in pages.values():
                if not isinstance(page, dict):
                    continue
                cand = _candidate_from_commons_page(page, lang_filter=target_lang)
                if cand is None or cand.slug in seen_slugs:
                    continue
                seen_slugs.add(cand.slug)
                candidates.append(cand)
                remaining -= 1
                if remaining <= 0:
                    break
        cont = data.get("continue")
        if isinstance(cont, dict) and cont.get("gapcontinue"):
            gap_continue = str(cont["gapcontinue"])
        else:
            break
    return candidates


def fetch_commons_category_audio(
    category_title: str,
    *,
    lang_filter: str | None = None,
    limit: int = 500,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Crawl a Wikimedia Commons pronunciation category (50 files/API call, zero audio DL)."""
    http = client or PoliteHttpClient()
    target_lang = canonical_lang_code(lang_filter) if lang_filter else None
    cat = (
        category_title
        if category_title.startswith("Category:")
        else f"Category:{category_title}"
    )
    candidates: list[AudioCandidate] = []
    seen_slugs: set[str] = set()
    gcm_continue: str | None = None
    remaining = limit

    while remaining > 0:
        batch = min(50, remaining)
        params: dict[str, str | int] = {
            "action": "query",
            "format": "json",
            "generator": "categorymembers",
            "gcmtitle": cat,
            "gcmnamespace": 6,
            "gcmtype": "file",
            "gcmlimit": batch,
            "prop": "imageinfo",
            "iiprop": "url|user|extmetadata|size|mime",
        }
        if gcm_continue:
            params["gcmcontinue"] = gcm_continue
        data = http.get_json(COMMONS_API_URL, params=params)
        pages = (
            data.get("query", {}).get("pages")
            if isinstance(data.get("query"), dict)
            else None
        )
        if isinstance(pages, dict):
            for page in pages.values():
                if not isinstance(page, dict):
                    continue
                cand = _candidate_from_commons_page(page, lang_filter=target_lang)
                if cand is None or cand.slug in seen_slugs:
                    continue
                seen_slugs.add(cand.slug)
                candidates.append(cand)
                remaining -= 1
                if remaining <= 0:
                    break
        cont = data.get("continue")
        if isinstance(cont, dict) and cont.get("gcmcontinue"):
            gcm_continue = str(cont["gcmcontinue"])
        else:
            break
    return candidates
