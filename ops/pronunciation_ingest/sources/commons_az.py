"""Phase 2 RAM A–Z frequency ranker & batch `imageinfo` enricher for Wikimedia Commons.

Pairs with `commons_az_scan.py`: parses all scanned A–Z titles in RAM, ranks single words
FIRST across A–Z via `SurfaceFrequencyRanker` with anchor-speaker continuity, and batches
`prop=imageinfo` strictly for the winning top `limit` titles to preserve per-file `extmetadata`
license gating.
"""

from __future__ import annotations

import urllib.parse
from dataclasses import dataclass
from pathlib import Path
from typing import Literal

from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import canonical_lang_code, normalize_term
from ops.pronunciation_ingest.selector import KNOWN_PROLIFIC_ANCHORS
from ops.pronunciation_ingest.sources.commons_az_scan import (
    DEFAULT_MAX_TITLE_SCAN,
    fetch_category_file_counts,
    load_or_scan_titles_cache,
    scan_allpages_prefix_titles,
    scan_category_titles,
)
from ops.pronunciation_ingest.sources.commons_studio_catalog import (
    GERMAN_GRAMMAR_SUBCATEGORIES,
)
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lang_catalog import (
    VIPI_TO_COMMONS_CATEGORIES,
    VIPI_TO_COMMONS_PREFIXES,
    VIPI_TO_LL_EXTRA_CATEGORIES,
    VIPI_TO_LL_ISO3,
)
from ops.pronunciation_ingest.sources.lingualibre import (
    COMMONS_API_URL,
    candidate_from_commons_page,
    infer_hyphenated_speakers,
    is_lingualibre_style_title,
    parse_lingualibre_filename,
)
from ops.pronunciation_ingest.sources.wiktionary_commons import (
    _KNOWN_STUDIO_PREFIXES,
    _candidate_from_commons_page,
    parse_commons_audio_filename,
)

__all__ = [
    "DEFAULT_MAX_TITLE_SCAN",
    "ParsedTitleEntry",
    "batch_fetch_imageinfo_candidates",
    "fetch_category_file_counts",
    "fetch_commons_az",
    "fetch_lingualibre_category_az",
    "load_or_scan_titles_cache",
    "parse_titles_for_language",
    "scan_allpages_prefix_titles",
    "scan_category_titles",
    "select_top_az_titles",
]

_IMAGEINFO_BATCH_MAX_TITLES = 50
_IMAGEINFO_BATCH_MAX_URL_BYTES = 3500
_NO_SPACE_LANGS = frozenset({"zh", "ja", "th"})
_AMBIGUOUS_ISO_TAGS = frozenset({"mis", "und", "mul", "other", "qxx"})
_EXT_PRIORITY: dict[str, int] = {
    ".flac": 4,
    ".wav": 3,
    ".ogg": 2,
    ".oga": 2,
    ".opus": 2,
    ".mp3": 1,
}


@dataclass(slots=True)
class ParsedTitleEntry:
    """Lightweight metadata parsed strictly from a Wikimedia Commons `File:` title."""

    title: str
    canonical_key: str
    speaker_key: str
    is_phrase: bool
    is_studio: bool
    ext_priority: int


def _ext_priority(title: str) -> int:
    dot = title.rfind(".")
    return _EXT_PRIORITY.get(title[dot:].lower(), 0) if dot >= 0 else 0


def _phrase_ok(canonical_key: str, canon_lang: str, max_phrase_words: int = 3) -> bool:
    if canon_lang in _NO_SPACE_LANGS:
        compact = "".join(canonical_key.split())
        return bool(compact) and len(compact) <= max_phrase_words * 4
    words = canonical_key.split()
    return bool(words) and len(words) <= max_phrase_words


def parse_titles_for_language(
    titles: list[str],
    lang: str,
    *,
    mode: Literal["lingualibre", "commons"],
    max_phrase_words: int = 3,
) -> list[ParsedTitleEntry]:
    """Parse raw Commons `File:` titles into `(canonical_key, speaker_key)` rows in RAM."""
    canon_lang = canonical_lang_code(lang)
    known_speakers = infer_hyphenated_speakers(titles)
    parsed_entries: list[ParsedTitleEntry] = []
    for title in titles:
        if mode == "lingualibre" or is_lingualibre_style_title(title):
            ll_parsed = parse_lingualibre_filename(title, known_speakers=known_speakers)
            if ll_parsed is None:
                continue
            iso, speaker, display_term = ll_parsed
            if iso in _AMBIGUOUS_ISO_TAGS:
                item_lang = canon_lang
            else:
                try:
                    item_lang = canonical_lang_code(iso)
                except ValueError:
                    item_lang = canon_lang
            if item_lang != canon_lang:
                continue
            ck = normalize_term(display_term, canon_lang)
            if not ck or not _phrase_ok(ck, canon_lang, max_phrase_words):
                continue
            parsed_entries.append(
                ParsedTitleEntry(
                    title=title,
                    canonical_key=ck,
                    speaker_key=f"ll|{speaker.strip().lower()}",
                    is_phrase=len(ck.split()) > 1,
                    is_studio=False,
                    ext_priority=_ext_priority(title),
                )
            )
            continue

        c_parsed = parse_commons_audio_filename(title)
        if c_parsed is None:
            continue
        item_lang, region_tag, display_term = c_parsed
        if item_lang != canon_lang:
            continue
        ck = normalize_term(display_term, canon_lang)
        if not ck or not _phrase_ok(ck, canon_lang, max_phrase_words):
            continue
        slug_low = (title[5:] if title.startswith("File:") else title).lower()
        parsed_entries.append(
            ParsedTitleEntry(
                title=title,
                canonical_key=ck,
                speaker_key=f"cm|{region_tag.lower()}",
                is_phrase=len(ck.split()) > 1,
                is_studio=slug_low.startswith(_KNOWN_STUDIO_PREFIXES),
                ext_priority=_ext_priority(title),
            )
        )
    return parsed_entries


def select_top_az_titles(
    entries: list[ParsedTitleEntry],
    *,
    lang: str,
    ranker: SurfaceFrequencyRanker,
    limit: int,
    core_term_window: int = 5500,
    per_core_term: int = 2,
    per_tail_term: int = 1,
) -> list[str]:
    """Frequency-rank ALL parsed A–Z titles in RAM (single words first!) and pick top `limit`."""
    if limit <= 0 or not entries:
        return []
    canon_lang = canonical_lang_code(lang)

    dedup: dict[tuple[str, str], ParsedTitleEntry] = {}
    for entry in entries:
        pair = (entry.canonical_key, entry.speaker_key)
        prev = dedup.get(pair)
        if prev is None or (entry.is_studio, entry.ext_priority, entry.title) > (
            prev.is_studio,
            prev.ext_priority,
            prev.title,
        ):
            dedup[pair] = entry

    by_term: dict[str, list[ParsedTitleEntry]] = {}
    for entry in dedup.values():
        by_term.setdefault(entry.canonical_key, []).append(entry)

    single_scored: list[tuple[str, float]] = []
    phrase_scored: list[tuple[str, float]] = []
    for ck, term_entries in by_term.items():
        base_score = ranker.score(ck)
        if len(ck.split()) == 1:
            consensus = min(0.35, 0.09 * max(0, len(term_entries) - 1))
            single_scored.append((ck, base_score + consensus))
        else:
            phrase_scored.append((ck, base_score))

    single_scored.sort(key=lambda item: (-item[1], item[0]))
    phrase_scored.sort(key=lambda item: (-item[1], item[0]))

    high_phrases = [ck for ck, sc in phrase_scored if sc >= 4.0]
    other_phrases = [ck for ck, sc in phrase_scored if sc < 4.0]
    phrase_slot_cap = max(0, int(min(limit, core_term_window) * 0.10))
    single_keys = [ck for ck, _ in single_scored]
    core_single_cutoff = max(
        0, core_term_window - min(len(high_phrases), phrase_slot_cap)
    )
    ordered_terms = (
        single_keys[:core_single_cutoff]
        + high_phrases[:phrase_slot_cap]
        + single_keys[core_single_cutoff:]
        + high_phrases[phrase_slot_cap:]
        + other_phrases
    )

    known_anchors = KNOWN_PROLIFIC_ANCHORS.get(canon_lang, set())
    anchor_vocab = set(single_keys[: max(100, min(core_term_window, len(single_keys)))])
    if not anchor_vocab:
        anchor_vocab = set(ordered_terms[:core_term_window])

    speaker_cov: dict[str, float] = {}
    for ck in anchor_vocab:
        w = ranker.score(ck)
        for entry in by_term[ck]:
            spk_name = entry.speaker_key.split("|", 1)[-1]
            mult = 1.15 if spk_name in known_anchors else 1.0
            if entry.is_studio:
                mult *= 1.08
            speaker_cov[entry.speaker_key] = (
                speaker_cov.get(entry.speaker_key, 0.0) + w * mult
            )

    provisional_anchor = (
        max(speaker_cov.items(), key=lambda kv: (kv[1], kv[0]))[0]
        if speaker_cov
        else None
    )

    selected: list[str] = []
    for idx, ck in enumerate(ordered_terms):
        if len(selected) >= limit:
            break
        quota = max(1, per_core_term if idx < core_term_window else per_tail_term)
        ranked_entries = sorted(
            by_term[ck],
            key=lambda e: (
                1
                if (provisional_anchor and e.speaker_key == provisional_anchor)
                else 0,
                1 if e.is_studio else 0,
                speaker_cov.get(e.speaker_key, 0.0),
                e.ext_priority,
                e.title,
            ),
            reverse=True,
        )
        take = min(quota, limit - len(selected))
        selected.extend(e.title for e in ranked_entries[:take])
    return selected


def _chunk_titles_url_safe(titles: list[str]) -> list[list[str]]:
    chunks: list[list[str]] = []
    cur: list[str] = []
    cur_bytes = 0
    for title in titles:
        enc_len = len(urllib.parse.quote(title, safe="")) + 3
        if cur and (
            len(cur) >= _IMAGEINFO_BATCH_MAX_TITLES
            or cur_bytes + enc_len > _IMAGEINFO_BATCH_MAX_URL_BYTES
        ):
            chunks.append(cur)
            cur = []
            cur_bytes = 0
        cur.append(title)
        cur_bytes += enc_len
    if cur:
        chunks.append(cur)
    return chunks


def batch_fetch_imageinfo_candidates(
    titles: list[str],
    *,
    lang: str,
    mode: Literal["lingualibre", "commons"],
    client: PoliteHttpClient,
) -> list[AudioCandidate]:
    """Phase 2: Fetch verified `extmetadata` & `audio_url` strictly for selected A–Z titles."""
    canon_lang = canonical_lang_code(lang)
    by_norm_title: dict[str, AudioCandidate] = {}

    for chunk in _chunk_titles_url_safe(titles):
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
            cand = (
                candidate_from_commons_page(page, fallback_lang=canon_lang)
                if mode == "lingualibre"
                else _candidate_from_commons_page(page, lang_filter=canon_lang)
            )
            if cand is None or cand.lang != canon_lang:
                continue
            page_title = str(page.get("title") or "").strip()
            for alias in [page_title, *reverse_norm.get(page_title, [])]:
                if alias:
                    by_norm_title[alias] = cand
                    by_norm_title[alias.replace("_", " ")] = cand

    ordered: list[AudioCandidate] = []
    seen_slugs: set[str] = set()
    for title in titles:
        cand = by_norm_title.get(title) or by_norm_title.get(title.replace("_", " "))
        if cand is not None and cand.slug not in seen_slugs:
            seen_slugs.add(cand.slug)
            ordered.append(cand)
    return ordered


def fetch_lingualibre_category_az(
    lang: str,
    *,
    ranker: SurfaceFrequencyRanker,
    limit: int = 15000,
    core_term_window: int = 5500,
    max_title_scan: int = DEFAULT_MAX_TITLE_SCAN,
    titles_cache_path: Path | None = None,
    refresh_titles: bool = False,
    iso3_override: str | None = None,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """2-phase A–Z Lingua Libre category crawl: full title scan -> RAM rank -> batch `imageinfo`."""
    http = client or PoliteHttpClient()
    canon_lang = canonical_lang_code(lang)
    iso_codes = (
        (iso3_override,)
        if iso3_override
        else VIPI_TO_LL_ISO3.get(canon_lang, (canon_lang,))
    )
    categories = [f"Category:Lingua Libre pronunciation-{iso3}" for iso3 in iso_codes]
    if not iso3_override:
        for extra_cat in VIPI_TO_LL_EXTRA_CATEGORIES.get(canon_lang, ()):
            if extra_cat not in categories:
                categories.append(extra_cat)

    titles = load_or_scan_titles_cache(
        titles_cache_path,
        categories=categories,
        max_title_scan=max_title_scan,
        refresh=refresh_titles,
        client=http,
    )
    entries = parse_titles_for_language(titles, canon_lang, mode="lingualibre")
    selected_titles = select_top_az_titles(
        entries,
        lang=canon_lang,
        ranker=ranker,
        limit=limit,
        core_term_window=core_term_window,
    )
    return batch_fetch_imageinfo_candidates(
        selected_titles, lang=canon_lang, mode="lingualibre", client=http
    )


def fetch_commons_az(
    lang: str,
    *,
    ranker: SurfaceFrequencyRanker,
    limit: int = 15000,
    core_term_window: int = 5500,
    max_title_scan: int = DEFAULT_MAX_TITLE_SCAN,
    titles_cache_path: Path | None = None,
    refresh_titles: bool = False,
    client: PoliteHttpClient | None = None,
) -> list[AudioCandidate]:
    """2-phase A–Z Wikimedia Commons category/prefix crawl -> RAM rank -> batch `imageinfo`."""
    http = client or PoliteHttpClient()
    canon_lang = canonical_lang_code(lang)
    categories = list(VIPI_TO_COMMONS_CATEGORIES.get(canon_lang, ()))
    if canon_lang == "de":
        for subcat in GERMAN_GRAMMAR_SUBCATEGORIES:
            if subcat not in categories:
                categories.append(subcat)
    prefixes = VIPI_TO_COMMONS_PREFIXES.get(canon_lang, ())
    if not categories and not prefixes:
        return []

    titles = load_or_scan_titles_cache(
        titles_cache_path,
        categories=categories,
        prefixes=prefixes,
        max_title_scan=max_title_scan,
        refresh=refresh_titles,
        client=http,
    )
    entries = parse_titles_for_language(titles, canon_lang, mode="commons")
    selected_titles = select_top_az_titles(
        entries,
        lang=canon_lang,
        ranker=ranker,
        limit=limit,
        core_term_window=core_term_window,
    )
    return batch_fetch_imageinfo_candidates(
        selected_titles, lang=canon_lang, mode="commons", client=http
    )
