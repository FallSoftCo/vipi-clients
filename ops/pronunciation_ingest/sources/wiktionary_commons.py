"""Wikimedia Commons (De-*, Sw-ke-*, En-us/uk-*) & Kaikki wiktextract connector."""

from __future__ import annotations

import json
import re
import urllib.parse
from dataclasses import dataclass, field
from pathlib import Path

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
    strip_html,
)

# Studio / high-coverage Commons filename patterns:
#   De-sprechen.ogg, De-at-Haus.ogg, Sw-ke-kitabu.flac, En-us-hello.ogg, Fr-bonjour.ogg
_COMMONS_WORD_RE = re.compile(
    r"^(?:File:)?(?P<lang>[A-Za-z]{2,3})(?:-(?P<region>[A-Za-z]{2,4}))?-(?P<term>.+?)\.(?P<ext>ogg|oga|flac|wav|opus|mp3)$",
    re.IGNORECASE,
)

# Known studio collections on Commons (e.g. Waithera Were's 16.6K Sw-ke-*.flac).
_KNOWN_STUDIO_PREFIXES = ("sw-ke-", "en-us-", "en-uk-", "de-")

# Kaikki/Wiktionary tag -> regional suffix mapping.
_KAIKKI_REGION_MAP: dict[str, dict[str, str]] = {
    "es": {
        "mexico": "es-MX",
        "spain": "es-ES",
        "castilian": "es-ES",
        "argentina": "es-AR",
        "rioplatense": "es-AR",
        "colombia": "es-CO",
        "chile": "es-CL",
        "latin-america": "es-419",
    },
    "en": {
        "us": "en-US",
        "general-american": "en-US",
        "uk": "en-GB",
        "received-pronunciation": "en-GB",
        "australia": "en-AU",
        "canada": "en-CA",
        "ireland": "en-IE",
    },
    "fr": {
        "france": "fr-FR",
        "paris": "fr-FR",
        "canada": "fr-CA",
        "quebec": "fr-CA",
        "belgium": "fr-BE",
        "switzerland": "fr-CH",
    },
    "pt": {
        "brazil": "pt-BR",
        "portugal": "pt-PT",
    },
    "de": {
        "germany": "de-DE",
        "austria": "de-AT",
        "switzerland": "de-CH",
    },
    "sw": {
        "kenya": "sw-KE",
        "tanzania": "sw-TZ",
    },
    "ar": {
        "egypt": "ar-EG",
        "levant": "ar-LB",
        "morocco": "ar-MA",
        "algeria": "ar-DZ",
    },
}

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


@dataclass(slots=True)
class KaikkiExtractionResult:
    """Both verified audio candidates and IPA/dialect enrichments from Kaikki JSONL."""

    candidates: list[AudioCandidate] = field(default_factory=list)
    ipa_by_key: dict[str, str] = field(default_factory=dict)
    ipa_by_key_region: dict[tuple[str, str], str] = field(default_factory=dict)


def parse_commons_audio_filename(filename: str) -> tuple[str, str, str] | None:
    """Parse `De-sprechen.ogg`, `Sw-ke-kitabu.flac`, `En-us-hello.ogg`, etc.

    Returns `(canon_lang, region_tag, display_term)`.
    """
    cleaned = filename.strip().replace("_", " ")
    if cleaned.lower().startswith("file:"):
        cleaned = cleaned[5:]
    # Skip Lingua Libre files (handled by lingualibre connector).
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

    # Disambiguate hyphenated words like "De-gut-gemacht.ogg" where 2nd token is not a region.
    if region_part and region_part not in _VALID_REGION_CODES:
        term_part = f"{region_part}-{term_part}"
        region_part = ""

    # Strip trailing disambiguation numbers like "De-Haus2.ogg" -> "Haus" only if alphabetic stem.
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


def fetch_commons_prefix_audio(
    prefix: str,
    *,
    limit: int = 50,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """Fetch Wikimedia Commons studio collections by filename prefix (`De-`, `Sw-ke-`, `En-us-`)."""
    http = client or PoliteHttpClient()
    candidates: list[AudioCandidate] = []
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
        query = data.get("query")
        if isinstance(query, dict):
            pages = query.get("pages")
            if isinstance(pages, dict):
                for page in pages.values():
                    if not isinstance(page, dict):
                        continue
                    meta = _extract_meta_from_page(page)
                    if meta is None:
                        continue
                    parsed = parse_commons_audio_filename(meta.title)
                    if parsed is None:
                        continue
                    canon_lang, region_tag, display_term = parsed
                    canon_key = normalize_term(display_term, canon_lang)
                    if not canon_key:
                        continue
                    slug = (
                        meta.title[5:] if meta.title.startswith("File:") else meta.title
                    ).replace(" ", "_")
                    is_studio = slug.lower().startswith(_KNOWN_STUDIO_PREFIXES)
                    candidates.append(
                        AudioCandidate(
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
                            is_studio=is_studio,
                        )
                    )
                    remaining -= 1
                    if remaining <= 0:
                        break
        cont = data.get("continue")
        if isinstance(cont, dict) and cont.get("gapcontinue"):
            gap_continue = str(cont["gapcontinue"])
        else:
            break
    return candidates


def _region_from_kaikki_tags(tags: list[str], canon_lang: str) -> str:
    table = _KAIKKI_REGION_MAP.get(canon_lang, {})
    for tag in tags:
        norm = tag.strip().lower().replace(" ", "-")
        if norm in table:
            return table[norm]
    return canon_lang


def load_kaikki_jsonl(
    jsonl_path: Path,
    *,
    lang_filter: str | None = None,
    commons_metadata: dict[str, CommonsFileMeta] | None = None,
    fetch_missing_commons: bool = False,
    client: PoliteHttpClient | None = None,
    audio_root: Path | None = None,
) -> KaikkiExtractionResult:
    """Extract IPA, dialect tags, and Commons-verified audio candidates from Kaikki JSONL."""
    target_lang = canonical_lang_code(lang_filter) if lang_filter else None
    result = KaikkiExtractionResult()
    meta_lookup: dict[str, CommonsFileMeta] = dict(commons_metadata or {})
    pending_rows: list[tuple[str, str, str, str, str, str, str, str | None, str]] = []
    missing_titles: list[str] = []

    with jsonl_path.open("r", encoding="utf-8") as fh:
        for line in fh:
            raw = line.strip()
            if not raw:
                continue
            entry = json.loads(raw)
            if not isinstance(entry, dict):
                continue
            raw_lang = str(entry.get("lang_code") or entry.get("lang") or "").strip()
            word = str(entry.get("word") or "").strip()
            if not raw_lang or not word:
                continue
            try:
                canon_lang = canonical_lang_code(raw_lang)
            except ValueError:
                continue
            if target_lang and canon_lang != target_lang:
                continue

            canon_key = normalize_term(word, canon_lang)
            if not canon_key:
                continue

            # Extract lemma hint from form_of when present.
            lemma = ""
            senses = entry.get("senses")
            if isinstance(senses, list):
                for sense in senses:
                    if not isinstance(sense, dict):
                        continue
                    form_of = sense.get("form_of")
                    if (
                        isinstance(form_of, list)
                        and form_of
                        and isinstance(form_of[0], dict)
                    ):
                        lemma = str(form_of[0].get("word") or "").strip()
                        if lemma:
                            break

            sounds = entry.get("sounds")
            if not isinstance(sounds, list):
                continue

            for snd in sounds:
                if not isinstance(snd, dict):
                    continue
                tags = [str(t) for t in snd.get("tags", []) if isinstance(t, str)]
                region_tag = _region_from_kaikki_tags(tags, canon_lang)

                ipa = str(snd.get("ipa") or "").strip()
                if ipa:
                    result.ipa_by_key.setdefault(canon_key, ipa)
                    result.ipa_by_key_region.setdefault((canon_key, region_tag), ipa)

                audio_name = str(snd.get("audio") or "").strip()
                if not audio_name:
                    continue
                slug = audio_name.replace(" ", "_")
                audio_url = (
                    str(snd.get("ogg_url") or snd.get("mp3_url") or "").strip() or None
                )
                inline_license = str(snd.get("license") or "").strip()
                inline_speaker = str(snd.get("speaker") or "").strip()

                if slug not in meta_lookup and not inline_license:
                    missing_titles.append(slug)

                pending_rows.append(
                    (
                        canon_lang,
                        word,
                        canon_key,
                        region_tag,
                        ipa or result.ipa_by_key.get(canon_key, ""),
                        lemma,
                        slug,
                        audio_url,
                        inline_license or f"__INLINE_SPEAKER__:{inline_speaker}",
                    )
                )

    if fetch_missing_commons and missing_titles:
        fetched = fetch_commons_file_metadata(missing_titles, client=client)
        meta_lookup.update(fetched)

    for (
        canon_lang,
        word,
        canon_key,
        region_tag,
        ipa,
        lemma,
        slug,
        audio_url,
        lic_or_marker,
    ) in pending_rows:
        meta = meta_lookup.get(slug) or meta_lookup.get(slug.replace("_", " "))
        if meta is not None:
            raw_license = meta.raw_license
            speaker_name = meta.speaker_name
            source_url = meta.source_url
            resolved_audio_url = meta.audio_url or audio_url
        elif not lic_or_marker.startswith("__INLINE_SPEAKER__:"):
            raw_license = lic_or_marker
            speaker_name = "Wiktionary Contributor"
            source_url = _commons_file_url(slug)
            resolved_audio_url = audio_url
        else:
            # No verified Commons extmetadata -> blank raw_license so LicenseVerifier hard-rejects!
            raw_license = ""
            speaker_name = lic_or_marker.split(":", 1)[1]
            source_url = _commons_file_url(slug)
            resolved_audio_url = audio_url

        parsed = parse_commons_audio_filename(slug)
        if parsed and region_tag == canon_lang:
            region_tag = parsed[1]

        local_path = (
            (audio_root / slug) if audio_root and (audio_root / slug).exists() else None
        )
        is_studio = slug.lower().startswith(_KNOWN_STUDIO_PREFIXES)

        result.candidates.append(
            AudioCandidate(
                lang=canon_lang,
                display_text=word,
                canonical_key=canon_key,
                speaker_name=speaker_name,
                source_id="wiktionary_commons",
                raw_license=raw_license,
                source_url=source_url,
                base_url=COMMONS_FILE_BASE_URL,
                slug=slug,
                audio_url=resolved_audio_url,
                local_audio_path=local_path,
                region_tag=region_tag,
                ipa=ipa or result.ipa_by_key.get(canon_key, ""),
                lemma=lemma,
                is_phrase=len(canon_key.split()) > 1,
                is_studio=is_studio,
            )
        )
    return result
