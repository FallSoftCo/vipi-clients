"""Lingua Libre connector (Wikimedia Commons API, SPARQL, and offline JSONL dumps)."""

from __future__ import annotations

import html
import json
import re
import urllib.parse
from pathlib import Path

from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    normalize_region_tag,
    normalize_term,
)
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lang_catalog import (
    VIPI_TO_LL_EXTRA_CATEGORIES,
    VIPI_TO_LL_ISO3,
)

COMMONS_API_URL = "https://commons.wikimedia.org/w/api.php"
LINGUALIBRE_SPARQL_URL = "https://lingualibre.org/bigdata/namespace/wdq/sparql"
COMMONS_FILE_BASE_URL = "https://commons.wikimedia.org/wiki/File:"

_AMBIGUOUS_ISO_TAGS = frozenset({"mis", "und", "mul", "other", "qxx"})

# Standard Lingua Libre Commons filename pattern:
#   File:LL-Q1321 (spa)-Marreromarco-cafetería.wav
#   LL-Q13955 (ara)-Zinou2go-نَعَم.wav
_LL_FILENAME_RE = re.compile(
    r"^(?:File:)?LL-Q\d+\s*\((?P<iso>[a-zA-Z0-9_-]+)\)-(?P<speaker>[^-]+)-(?P<term>.+?)\.(?P<ext>wav|ogg|oga|flac|opus|mp3)$",
    re.IGNORECASE,
)
_HTML_TAG_RE = re.compile(r"<[^>]+>")


def strip_html(value: str) -> str:
    """Remove HTML tags and unescape entities from Commons extmetadata values."""
    return " ".join(html.unescape(_HTML_TAG_RE.sub("", value)).split())


def parse_lingualibre_filename(filename: str) -> tuple[str, str, str] | None:
    """Extract `(iso_code, speaker_name, display_term)` from a Lingua Libre filename."""
    cleaned = filename.strip().replace("_", " ")
    match = _LL_FILENAME_RE.match(cleaned)
    if not match:
        return None
    iso = match.group("iso").strip().lower()
    speaker = match.group("speaker").strip()
    term = match.group("term").strip()
    if not term:
        return None
    return iso, speaker, term


def build_lingualibre_sparql_query(iso3_code: str, limit: int = 500) -> str:
    """Construct a Lingua Libre SPARQL query for recordings in `iso3_code`.

    Note: Lingua Libre SPARQL records do not expose authoritative per-file license
    triples; callers MUST verify each file's license via Wikimedia Commons
    `extmetadata` before commercial ingestion (never assume a default license).
    """
    safe_iso = re.sub(r"[^a-zA-Z0-9_-]", "", iso3_code.lower())
    return (
        "SELECT ?record ?transcription ?audio ?speakerLabel ?regionLabel WHERE {\n"
        "  ?record prop:P2 entity:Q2 .\n"
        f'  ?record prop:P4 ?lang . ?lang prop:P13 "{safe_iso}" .\n'
        "  ?record prop:P7 ?transcription .\n"
        "  ?record prop:P3 ?audio .\n"
        "  ?record prop:P5 ?speaker .\n"
        "  OPTIONAL { ?speaker prop:P14 ?region . ?region rdfs:label ?regionLabel . }\n"
        '  SERVICE wikibase:label { bd:serviceParam wikibase:language "en" . }\n'
        f"}} LIMIT {int(limit)}\n"
    )


def _commons_file_url(title: str) -> str:
    slug = title[5:] if title.startswith("File:") else title
    encoded = urllib.parse.quote(slug.replace(" ", "_"), safe="/():,-.")
    return f"{COMMONS_FILE_BASE_URL}{encoded}"


def _extract_extmeta(info: dict[str, object], key: str) -> str:
    ext = info.get("extmetadata")
    if not isinstance(ext, dict):
        return ""
    entry = ext.get(key)
    if isinstance(entry, dict):
        val = entry.get("value")
        return strip_html(str(val)) if val is not None else ""
    return ""


def candidate_from_commons_page(
    page: dict[str, object],
    *,
    fallback_lang: str | None = None,
) -> AudioCandidate | None:
    """Convert one Wikimedia Commons API `page` dict into an `AudioCandidate`."""
    title = str(page.get("title") or "").strip()
    if not title:
        return None
    parsed = parse_lingualibre_filename(title)
    if parsed is None:
        return None
    iso, fn_speaker, display_term = parsed

    if iso in _AMBIGUOUS_ISO_TAGS:
        if not fallback_lang:
            return None
        canon_lang = canonical_lang_code(fallback_lang)
    else:
        try:
            canon_lang = canonical_lang_code(iso)
        except ValueError:
            if not fallback_lang:
                return None
            canon_lang = canonical_lang_code(fallback_lang)

    imageinfo = page.get("imageinfo")
    info: dict[str, object] = {}
    if isinstance(imageinfo, list) and imageinfo and isinstance(imageinfo[0], dict):
        info = imageinfo[0]

    audio_url = str(info.get("url") or "").strip() or None
    raw_license = _extract_extmeta(info, "LicenseShortName")
    if not raw_license:
        raw_license = _extract_extmeta(info, "License")
    artist = _extract_extmeta(info, "Artist")
    speaker = fn_speaker or artist or str(info.get("user") or "").strip()

    # Preserve Arabic tashkeel in display_text; strip in canonical_key.
    canonical_key = normalize_term(display_term, canon_lang)
    if not canonical_key:
        return None

    region_hint = _extract_extmeta(info, "Categories")
    region_tag = _infer_region_from_text(region_hint, iso, canon_lang)

    slug = title[5:] if title.startswith("File:") else title
    source_url = str(info.get("descriptionurl") or "").strip() or _commons_file_url(
        title
    )
    is_phrase = len(canonical_key.split()) > 1

    return AudioCandidate(
        lang=canon_lang,
        display_text=display_term,
        canonical_key=canonical_key,
        speaker_name=speaker,
        source_id="lingualibre",
        raw_license=raw_license,
        source_url=source_url,
        base_url=COMMONS_FILE_BASE_URL,
        slug=slug.replace(" ", "_"),
        audio_url=audio_url,
        region_tag=region_tag,
        is_phrase=is_phrase,
        is_studio=False,
        extra={"iso3": iso},
    )


def _infer_region_from_text(categories: str, iso: str, canon_lang: str) -> str:
    lower = categories.lower()
    region_keywords: tuple[tuple[str, str], ...] = (
        ("mexico", "es-MX"),
        ("spain", "es-ES"),
        ("argentina", "es-AR"),
        ("colombia", "es-CO"),
        ("canada", "fr-CA"),
        ("quebec", "fr-CA"),
        ("france", "fr-FR"),
        ("belgium", "fr-BE"),
        ("brazil", "pt-BR"),
        ("portugal", "pt-PT"),
        ("united states", "en-US"),
        ("united kingdom", "en-GB"),
        ("england", "en-GB"),
        ("australia", "en-AU"),
        ("austria", "de-AT"),
        ("switzerland", "de-CH"),
        ("germany", "de-DE"),
        ("kenya", "sw-KE"),
        ("tanzania", "sw-TZ"),
        ("egypt", "ar-EG"),
        ("algeria", "ar-DZ"),
        ("morocco", "ar-MA"),
    )
    for kw, tag in region_keywords:
        if kw in lower and tag.startswith(f"{canon_lang}-"):
            return tag
    return normalize_region_tag(None, iso if iso else canon_lang)


def fetch_lingualibre_category(
    lang: str,
    *,
    limit: int = 50,
    iso3_override: str | None = None,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Query Wikimedia Commons API for Lingua Libre category recordings (all 65 languages)."""
    http = client or PoliteHttpClient()
    canon_lang = canonical_lang_code(lang)
    iso_codes = (
        (iso3_override,)
        if iso3_override
        else VIPI_TO_LL_ISO3.get(canon_lang, (canon_lang,))
    )
    categories: list[str] = [
        f"Category:Lingua Libre pronunciation-{iso3}" for iso3 in iso_codes
    ]
    if not iso3_override:
        for extra_cat in VIPI_TO_LL_EXTRA_CATEGORIES.get(canon_lang, ()):
            if extra_cat not in categories:
                categories.append(extra_cat)

    results: list[AudioCandidate] = []
    seen_slugs: set[str] = set()
    for category_title in categories:
        if len(results) >= limit:
            break
        remaining = limit - len(results)
        gcm_continue: str | None = None
        while remaining > 0:
            batch = min(50, remaining)
            params: dict[str, str | int] = {
                "action": "query",
                "format": "json",
                "generator": "categorymembers",
                "gcmtitle": category_title,
                "gcmnamespace": 6,
                "gcmtype": "file",
                "gcmlimit": batch,
                "prop": "imageinfo",
                "iiprop": "url|user|extmetadata|size|mime",
            }
            if gcm_continue:
                params["gcmcontinue"] = gcm_continue
            data = http.get_json(COMMONS_API_URL, params=params)
            query = data.get("query")
            if isinstance(query, dict):
                pages = query.get("pages")
                if isinstance(pages, dict):
                    for page in pages.values():
                        if isinstance(page, dict):
                            cand = candidate_from_commons_page(
                                page, fallback_lang=canon_lang
                            )
                            if (
                                cand is not None
                                and cand.lang == canon_lang
                                and cand.slug not in seen_slugs
                            ):
                                seen_slugs.add(cand.slug)
                                results.append(cand)
                                remaining -= 1
                                if remaining <= 0:
                                    break
            cont = data.get("continue")
            if isinstance(cont, dict) and cont.get("gcmcontinue"):
                gcm_continue = str(cont["gcmcontinue"])
            else:
                break
    return results


def fetch_lingualibre_words(
    lang: str,
    words: list[str],
    *,
    per_word_limit: int = 3,
    iso3_override: str | None = None,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Search Wikimedia Commons for specific Lingua Libre recordings by target word."""
    http = client or PoliteHttpClient()
    canon_lang = canonical_lang_code(lang)
    iso3 = iso3_override or VIPI_TO_LL_ISO3.get(canon_lang, (canon_lang,))[0]

    candidates: list[AudioCandidate] = []
    seen_slugs: set[str] = set()
    for word in words:
        query_str = f'intitle:"LL-" intitle:"({iso3})" intitle:"-{word}."'
        params: dict[str, str | int] = {
            "action": "query",
            "format": "json",
            "generator": "search",
            "gsrnamespace": 6,
            "gsrsearch": query_str,
            "gsrlimit": max(1, min(20, per_word_limit * 2)),
            "prop": "imageinfo",
            "iiprop": "url|user|extmetadata|size|mime",
        }
        data = http.get_json(COMMONS_API_URL, params=params)
        query = data.get("query")
        if not isinstance(query, dict):
            continue
        pages = query.get("pages")
        if not isinstance(pages, dict):
            continue
        target_norm = normalize_term(word, canon_lang)
        matched_for_word = 0
        for page in pages.values():
            if not isinstance(page, dict):
                continue
            cand = candidate_from_commons_page(page, fallback_lang=canon_lang)
            if cand is None or cand.slug in seen_slugs:
                continue
            if cand.canonical_key != target_norm:
                continue
            seen_slugs.add(cand.slug)
            candidates.append(cand)
            matched_for_word += 1
            if matched_for_word >= per_word_limit:
                break
    return candidates


def _fetch_commons_extmetadata_batch(
    slugs: list[str],
    client: PoliteHttpClient,
) -> dict[str, dict[str, str]]:
    """Batch-fetch authoritative Wikimedia Commons `extmetadata` (50 titles/request)."""
    unique_titles: list[str] = []
    seen: set[str] = set()
    for slug in slugs:
        cleaned = slug.strip()
        if not cleaned:
            continue
        title = cleaned if cleaned.startswith("File:") else f"File:{cleaned}"
        norm = title.replace(" ", "_")
        if norm not in seen:
            seen.add(norm)
            unique_titles.append(title)

    meta_map: dict[str, dict[str, str]] = {}
    for start in range(0, len(unique_titles), 50):
        chunk = unique_titles[start : start + 50]
        data = client.get_json(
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

        reverse_norm: dict[str, list[str]] = {}
        normalized = query.get("normalized")
        if isinstance(normalized, list):
            for item in normalized:
                if isinstance(item, dict) and item.get("from") and item.get("to"):
                    reverse_norm.setdefault(str(item["to"]), []).append(
                        str(item["from"])
                    )

        pages = query.get("pages")
        if not isinstance(pages, dict):
            continue
        for page in pages.values():
            if not isinstance(page, dict) or "missing" in page:
                continue
            title = str(page.get("title") or "").strip()
            imageinfo = page.get("imageinfo")
            if (
                not title
                or not isinstance(imageinfo, list)
                or not imageinfo
                or not isinstance(imageinfo[0], dict)
            ):
                continue
            info = imageinfo[0]
            raw_license = _extract_extmeta(
                info, "LicenseShortName"
            ) or _extract_extmeta(info, "License")
            entry = {
                "raw_license": raw_license,
                "audio_url": str(info.get("url") or "").strip(),
                "source_url": str(info.get("descriptionurl") or "").strip(),
                "speaker_name": _extract_extmeta(info, "Artist")
                or str(info.get("user") or "").strip(),
            }
            aliases = [title, *reverse_norm.get(title, [])]
            for alias in aliases:
                key = alias[5:] if alias.startswith("File:") else alias
                meta_map[key] = entry
                meta_map[key.replace(" ", "_")] = entry
    return meta_map


def fetch_lingualibre_sparql(
    lang: str,
    *,
    limit: int = 200,
    iso3_override: str | None = None,
    enrich_commons: bool = True,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Query Lingua Libre SPARQL endpoint and enrich verified license from Commons `extmetadata`.

    Missing licenses are NEVER fabricated; records lacking verified Commons
    `extmetadata` retain `raw_license=""` and are hard-rejected by `LicenseVerifier`.
    """
    http = client or PoliteHttpClient()
    canon_lang = canonical_lang_code(lang)
    iso3 = iso3_override or VIPI_TO_LL_ISO3.get(canon_lang, (canon_lang,))[0]
    sparql = build_lingualibre_sparql_query(iso3, limit=limit)
    payload = http.get_json(
        LINGUALIBRE_SPARQL_URL,
        params={"format": "json", "query": sparql},
        extra_headers={"Accept": "application/sparql-results+json"},
    )
    results_block = payload.get("results")
    if not isinstance(results_block, dict):
        return []
    bindings = results_block.get("bindings")
    if not isinstance(bindings, list):
        return []

    candidates: list[AudioCandidate] = []
    for row in bindings:
        if not isinstance(row, dict):
            continue
        transcription = str((row.get("transcription") or {}).get("value", "")).strip()
        audio_name = str((row.get("audio") or {}).get("value", "")).strip()
        speaker = str((row.get("speakerLabel") or {}).get("value", "")).strip()
        region_raw = str((row.get("regionLabel") or {}).get("value", "")).strip()
        # Never fabricate a default license; blank licenses are enriched via Commons
        # extmetadata below or hard-rejected by LicenseVerifier.
        raw_license = str((row.get("license") or {}).get("value", "")).strip()
        if not transcription or not audio_name:
            continue
        canon_key = normalize_term(transcription, canon_lang)
        if not canon_key:
            continue
        slug = audio_name[5:] if audio_name.startswith("File:") else audio_name
        slug = slug.replace(" ", "_")
        candidates.append(
            AudioCandidate(
                lang=canon_lang,
                display_text=transcription,
                canonical_key=canon_key,
                speaker_name=speaker,
                source_id="lingualibre",
                raw_license=raw_license,
                source_url=_commons_file_url(slug),
                base_url=COMMONS_FILE_BASE_URL,
                slug=slug,
                audio_url=None,
                region_tag=_infer_region_from_text(region_raw, iso3, canon_lang),
                is_phrase=len(canon_key.split()) > 1,
            )
        )

    if enrich_commons and candidates:
        meta_map = _fetch_commons_extmetadata_batch([c.slug for c in candidates], http)
        for cand in candidates:
            meta = meta_map.get(cand.slug) or meta_map.get(cand.slug.replace("_", " "))
            if meta is None:
                continue
            if meta["raw_license"]:
                cand.raw_license = meta["raw_license"]
            if meta["audio_url"]:
                cand.audio_url = meta["audio_url"]
            if meta["source_url"]:
                cand.source_url = meta["source_url"]
            if not cand.speaker_name and meta["speaker_name"]:
                cand.speaker_name = meta["speaker_name"]

    return candidates


def load_lingualibre_jsonl(
    jsonl_path: Path,
    *,
    lang_filter: str | None = None,
    audio_root: Path | None = None,
) -> list[AudioCandidate]:
    """Ingest offline Lingua Libre JSONL dump records (preserving Arabic tashkeel)."""
    target_lang = canonical_lang_code(lang_filter) if lang_filter else None
    candidates: list[AudioCandidate] = []

    with jsonl_path.open("r", encoding="utf-8") as fh:
        for line in fh:
            raw = line.strip()
            if not raw:
                continue
            row = json.loads(raw)
            if not isinstance(row, dict):
                continue

            filename = str(row.get("filename") or row.get("title") or "").strip()
            iso_raw = str(row.get("iso3") or row.get("lang") or "").strip()
            speaker = str(row.get("speaker") or row.get("speaker_name") or "").strip()
            display_term = str(
                row.get("transcription") or row.get("text") or ""
            ).strip()

            if filename and (not iso_raw or not speaker or not display_term):
                parsed = parse_lingualibre_filename(filename)
                if parsed is not None:
                    p_iso, p_speaker, p_term = parsed
                    iso_raw = iso_raw or p_iso
                    speaker = speaker or p_speaker
                    display_term = display_term or p_term

            if not iso_raw or not display_term:
                continue
            try:
                canon_lang = canonical_lang_code(iso_raw)
            except ValueError:
                continue
            if target_lang and canon_lang != target_lang:
                continue

            canon_key = normalize_term(display_term, canon_lang)
            if not canon_key:
                continue

            raw_license = str(
                row.get("license") or row.get("LicenseShortName") or ""
            ).strip()
            slug = (
                filename[5:] if filename.startswith("File:") else filename
            ) or f"LL-{iso_raw}-{speaker}-{display_term}.wav"
            slug = slug.replace(" ", "_")
            source_url = str(row.get("source_url") or "").strip() or _commons_file_url(
                slug
            )
            audio_url = (
                str(row.get("audio_url") or row.get("url") or "").strip() or None
            )

            local_path: Path | None = None
            if row.get("local_path"):
                candidate_path = Path(str(row["local_path"]))
                local_path = (
                    candidate_path
                    if candidate_path.is_absolute() or audio_root is None
                    else audio_root / candidate_path
                )
            elif audio_root is not None:
                maybe = audio_root / slug
                if maybe.exists():
                    local_path = maybe

            region_raw = str(row.get("region") or row.get("dialect") or "").strip()
            region_tag = (
                normalize_region_tag(region_raw, canon_lang)
                if region_raw
                else normalize_region_tag(None, iso_raw)
            )

            candidates.append(
                AudioCandidate(
                    lang=canon_lang,
                    display_text=display_term,
                    canonical_key=canon_key,
                    speaker_name=speaker,
                    source_id="lingualibre",
                    raw_license=raw_license,
                    source_url=source_url,
                    base_url=COMMONS_FILE_BASE_URL,
                    slug=slug,
                    audio_url=audio_url,
                    local_audio_path=local_path,
                    region_tag=region_tag,
                    ipa=str(row.get("ipa") or "").strip(),
                    lemma=str(row.get("lemma") or "").strip(),
                    is_phrase=len(canon_key.split()) > 1,
                )
            )
    return candidates
