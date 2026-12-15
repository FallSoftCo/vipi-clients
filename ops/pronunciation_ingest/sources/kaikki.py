"""Kaikki wiktextract JSONL downloader & IPA/audio extractor with strict Commons gating."""

from __future__ import annotations

import gzip
import json
import os
import secrets
import shutil
import urllib.parse
from dataclasses import dataclass, field
from pathlib import Path

from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import canonical_lang_code, normalize_term
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lang_catalog import VIPI_TO_KAIKKI_NAME
from ops.pronunciation_ingest.sources.lingualibre import COMMONS_FILE_BASE_URL
from ops.pronunciation_ingest.sources.wiktionary_commons import (
    _KNOWN_STUDIO_PREFIXES,
    CommonsFileMeta,
    _commons_file_url,
    fetch_commons_file_metadata,
    parse_commons_audio_filename,
)

KAIKKI_BASE_URL = "https://kaikki.org/dictionary"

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
    "pt": {"brazil": "pt-BR", "portugal": "pt-PT"},
    "de": {"germany": "de-DE", "austria": "de-AT", "switzerland": "de-CH"},
    "sw": {"kenya": "sw-KE", "tanzania": "sw-TZ"},
    "ar": {
        "egypt": "ar-EG",
        "levant": "ar-LB",
        "morocco": "ar-MA",
        "algeria": "ar-DZ",
    },
}


@dataclass(slots=True)
class KaikkiExtractionResult:
    """Both verified audio candidates and IPA/dialect enrichments from Kaikki JSONL."""

    candidates: list[AudioCandidate] = field(default_factory=list)
    ipa_by_key: dict[str, str] = field(default_factory=dict)
    ipa_by_key_region: dict[tuple[str, str], str] = field(default_factory=dict)


def _region_from_kaikki_tags(tags: list[str], canon_lang: str) -> str:
    table = _KAIKKI_REGION_MAP.get(canon_lang, {})
    for tag in tags:
        norm = tag.strip().lower().replace(" ", "-")
        if norm in table:
            return table[norm]
    return canon_lang


def fetch_kaikki_jsonl(
    lang: str,
    cache_dir: Path,
    *,
    client: PoliteHttpClient | None = None,
) -> Path | None:
    """Download & decompress Kaikki Wiktionary JSONL for `lang` into `cache_dir/kaikki`."""
    canon_lang = canonical_lang_code(lang)
    lang_name = VIPI_TO_KAIKKI_NAME.get(canon_lang)
    if not lang_name:
        return None
    kaikki_dir = cache_dir / "kaikki"
    jsonl_path = kaikki_dir / f"{canon_lang}.jsonl"
    if jsonl_path.is_file() and jsonl_path.stat().st_size > 0:
        return jsonl_path

    encoded_name = urllib.parse.quote(lang_name, safe="")
    url = f"{KAIKKI_BASE_URL}/{encoded_name}/kaikki.org-dictionary-{encoded_name}.jsonl.gz"
    gz_path = kaikki_dir / f"{canon_lang}.jsonl.gz"
    http = client or PoliteHttpClient()
    try:
        if not gz_path.is_file() or gz_path.stat().st_size == 0:
            http.download_to_file_streaming(url, gz_path)
        tmp_path = (
            kaikki_dir / f".{jsonl_path.name}.tmp.{os.getpid()}.{secrets.token_hex(6)}"
        )
        try:
            with gzip.open(gz_path, "rb") as gzf, tmp_path.open("wb") as out_fh:
                shutil.copyfileobj(gzf, out_fh, length=262_144)
                out_fh.flush()
                os.fsync(out_fh.fileno())
            os.replace(tmp_path, jsonl_path)
        except BaseException:
            tmp_path.unlink(missing_ok=True)
            raise
        return jsonl_path
    except (RuntimeError, OSError, EOFError):
        return None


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
                is_studio=slug.lower().startswith(_KNOWN_STUDIO_PREFIXES),
            )
        )
    return result
