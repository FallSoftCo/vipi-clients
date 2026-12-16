"""65-language Commons Studio category map, German grammar subcats & Wiktionary probes.

Provides:
- `GERMAN_GRAMMAR_SUBCATEGORIES`: closed-class, verb, participle, and adjective
  subcategories under `Category:German pronunciation by grammar` (avoiding the
  214k-file noun mega-category).
- `studio_categories_for_language(lang)`: unified Lingua Libre + Commons studio
  categories for all 65 Vipi languages.
- `build_wiktionary_probe_titles(lang, words)`: deterministic 50-title Wiktionary
  existence-check filename candidates (`File:De-{Word}.ogg`, `File:Nl-{word}.ogg`, ...).
- `load_wikipa_covered_words(...)` and `plan_studio_language_gaps(...)`: Stage 2
  gap-diffing and lossless/studio-speaker ranking against `wikipa_index/{lang}.jsonl`.
"""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path

from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import classify_license
from ops.pronunciation_ingest.normalizer import canonical_lang_code, normalize_term
from ops.pronunciation_ingest.script_filter import is_native_script_term
from ops.pronunciation_ingest.selector import KNOWN_PROLIFIC_ANCHORS
from ops.pronunciation_ingest.sources.lang_catalog import (
    VIPI_TO_COMMONS_CATEGORIES,
    VIPI_TO_LL_EXTRA_CATEGORIES,
    VIPI_TO_LL_ISO3,
)
from ops.pronunciation_ingest.sources.ll_title_parser import (
    infer_hyphenated_speakers,
    is_lingualibre_style_title,
    parse_lingualibre_filename,
)
from ops.pronunciation_ingest.sources.wiktionary_commons import (
    _KNOWN_STUDIO_PREFIXES,
    parse_commons_audio_filename,
)

_EXT_PRIORITY: dict[str, int] = {
    ".flac": 4,
    ".wav": 3,
    ".ogg": 2,
    ".oga": 2,
    ".opus": 2,
    ".mp3": 1,
}


def _ext_priority(title: str) -> int:
    dot = title.rfind(".")
    return _EXT_PRIORITY.get(title[dot:].lower(), 0) if dot >= 0 else 0


@dataclass(slots=True)
class StudioTitleEntry:
    """Lightweight metadata parsed from a Wikimedia Commons studio `File:` title."""

    title: str
    canonical_key: str
    speaker_key: str
    is_studio: bool
    ext_priority: int


STUDIO_USER_AGENT = (
    "VipiPronunciationBot/1.1 (https://mambovipi.app; contact@fallsoft.co)"
)
DEFAULT_STUDIO_DIR = Path("/mnt/extradrive1/vipi-builds/commons-studio")
DEFAULT_STUDIO_LOCK_FILE = Path(
    "/mnt/extradrive1/vipi-builds/pronunciation-cache/.wikimedia_fetch.lock"
)
DEFAULT_MAX_NEW_WORDS = 4000
DEFAULT_TOP_FREQ_WINDOW = 10_000
DEFAULT_HEAD_MULTI_SPEAKER_TOP = 2000
DEFAULT_HEAD_CLIPS_PER_WORD = 2
DEFAULT_MAX_CATEGORY_FILES = 120_000

_AMBIGUOUS_ISO_TAGS = frozenset({"mis", "und", "mul", "other", "qxx"})

# Closed-class, adverb, verb, participle, and adjective subcategories under
# `Category:German pronunciation by grammar` (deliberately excluding 214k nouns).
GERMAN_GRAMMAR_SUBCATEGORIES: tuple[str, ...] = (
    "Category:German pronunciation of articles",
    "Category:German pronunciation of conjunctions",
    "Category:German pronunciation of contractions",
    "Category:German pronunciation of interjections",
    "Category:German pronunciation of numbers",
    "Category:German pronunciation of particles",
    "Category:German pronunciation of prepositions",
    "Category:German pronunciation of pronouns",
    "Category:German pronunciation of subjunctions",
    "Category:German pronunciation of adverbs",
    "Category:German pronunciation of verbs",
    "Category:German pronunciation of participles",
    "Category:German pronunciation of adjectives",
)

# Deterministic Wiktionary `File:` templates per language for batched 50-title existence
# probes against missing FrequencyWords (`{word}` = lowercase/canonical, `{Word}` = capitalized).
WIKTIONARY_PROBE_TEMPLATES: dict[str, tuple[str, ...]] = {
    "de": ("De-{Word}.ogg", "De-{word}.ogg", "De-at-{Word}.ogg"),
    "nl": ("Nl-{word}.ogg",),
    "ru": ("Ru-{word}.ogg",),
    "it": ("It-{word}.ogg",),
    "es": ("Es-{word}.ogg", "Es-mx-{word}.ogg", "Es-es-{word}.ogg"),
    "sv": ("Sv-{word}.ogg",),
    "ko": ("Ko-{word}.ogg",),
    "pl": ("Pl-{word}.ogg",),
    "fr": ("Fr-{word}.ogg", "Fr-ca-{word}.ogg"),
    "en": ("En-us-{word}.ogg", "En-uk-{word}.ogg"),
    "pt": ("Pt-br-{word}.ogg", "Pt-pt-{word}.ogg"),
    "uk": ("Uk-{word}.ogg",),
    "cs": ("Cs-{word}.ogg",),
    "hu": ("Hu-{word}.ogg",),
    "be": ("Be-{word}.ogg",),
    "lv": ("Lv-{word}.ogg",),
    "sw": ("Sw-ke-{word}.flac", "Sw-ke-{word}.ogg"),
    "ja": ("Ja-{word}.ogg",),
    "zh": ("Zh-{word}.ogg",),
    "ar": ("Ar-{word}.ogg",),
    "he": ("He-{word}.ogg",),
    "tr": ("Tr-{word}.ogg",),
    "el": ("El-{word}.ogg",),
    "fi": ("Fi-{word}.ogg",),
    "da": ("Da-{word}.ogg",),
    "no": ("No-{word}.ogg", "Nb-{word}.ogg"),
    "ro": ("Ro-{word}.ogg",),
    "bg": ("Bg-{word}.ogg",),
    "ca": ("Ca-{word}.ogg",),
    "eu": ("Eu-{word}.ogg",),
    "eo": ("Eo-{word}.ogg",),
    "fa": ("Fa-{word}.ogg",),
    "hi": ("Hi-{word}.ogg",),
    "bn": ("Bn-{word}.ogg",),
    "id": ("Id-{word}.ogg",),
    "vi": ("Vi-{word}.ogg",),
    "th": ("Th-{word}.ogg",),
    "ta": ("Ta-{word}.ogg",),
    "te": ("Te-{word}.ogg",),
    "ml": ("Ml-{word}.ogg",),
    "mr": ("Mr-{word}.ogg",),
    "kn": ("Kn-{word}.ogg",),
    "ur": ("Ur-{word}.ogg",),
    "ka": ("Ka-{word}.ogg",),
    "sk": ("Sk-{word}.ogg",),
    "sl": ("Sl-{word}.ogg",),
    "sr": ("Sr-{word}.ogg",),
    "hr": ("Hr-{word}.ogg",),
    "bs": ("Bs-{word}.ogg",),
    "lt": ("Lt-{word}.ogg",),
    "et": ("Et-{word}.ogg",),
    "is": ("Is-{word}.ogg",),
    "sq": ("Sq-{word}.ogg",),
    "mk": ("Mk-{word}.ogg",),
    "af": ("Af-{word}.ogg",),
    "cy": ("Cy-{word}.ogg",),
    "ga": ("Ga-{word}.ogg",),
    "gl": ("Gl-{word}.ogg",),
    "tl": ("Tl-{word}.ogg",),
    "ms": ("Ms-{word}.ogg",),
    "az": ("Az-{word}.ogg",),
}


@dataclass(slots=True)
class StudioGapPlan:
    """Stage 2 gap-analysis output ranking missing studio words to verify & fetch."""

    lang: str
    wikipa_covered_words: int
    total_scanned_titles: int
    total_parsed_single_words: int
    total_missing_from_titles: int
    max_new_words: int
    top_freq_targets: list[dict[str, object]]
    wiktionary_probe_words: list[str]
    tail_targets: list[dict[str, object]]

    def to_dict(self) -> dict[str, object]:
        return {
            "lang": self.lang,
            "wikipa_covered_words": self.wikipa_covered_words,
            "total_scanned_titles": self.total_scanned_titles,
            "total_parsed_single_words": self.total_parsed_single_words,
            "total_missing_from_titles": self.total_missing_from_titles,
            "max_new_words": self.max_new_words,
            "top_freq_targets": self.top_freq_targets,
            "wiktionary_probe_words": self.wiktionary_probe_words,
            "tail_targets": self.tail_targets,
        }

    @classmethod
    def from_dict(cls, data: dict[str, object]) -> StudioGapPlan:
        return cls(
            lang=str(data["lang"]),
            wikipa_covered_words=int(data.get("wikipa_covered_words") or 0),
            total_scanned_titles=int(data.get("total_scanned_titles") or 0),
            total_parsed_single_words=int(data.get("total_parsed_single_words") or 0),
            total_missing_from_titles=int(data.get("total_missing_from_titles") or 0),
            max_new_words=int(data.get("max_new_words") or DEFAULT_MAX_NEW_WORDS),
            top_freq_targets=list(data.get("top_freq_targets") or []),  # type: ignore[arg-type]
            wiktionary_probe_words=[
                str(w)
                for w in (data.get("wiktionary_probe_words") or [])  # type: ignore[union-attr]
            ],
            tail_targets=list(data.get("tail_targets") or []),  # type: ignore[arg-type]
        )


def studio_categories_for_language(lang: str) -> list[str]:
    """Return ordered deduplicated Wikimedia studio categories for any of the 65 Vipi langs."""
    canon = canonical_lang_code(lang)
    ordered: list[str] = []
    for iso3 in VIPI_TO_LL_ISO3.get(canon, ()):
        cat = f"Category:Lingua Libre pronunciation-{iso3}"
        if cat not in ordered:
            ordered.append(cat)
    for cat in VIPI_TO_LL_EXTRA_CATEGORIES.get(canon, ()):
        if cat not in ordered:
            ordered.append(cat)
    for cat in VIPI_TO_COMMONS_CATEGORIES.get(canon, ()):
        if cat not in ordered:
            ordered.append(cat)
    if canon == "de":
        for cat in GERMAN_GRAMMAR_SUBCATEGORIES:
            if cat not in ordered:
                ordered.append(cat)
    return ordered


def build_wiktionary_probe_titles(lang: str, words: list[str]) -> list[tuple[str, str]]:
    """Build deterministic `(canonical_word, 'File:...')` probe titles for missing words."""
    canon = canonical_lang_code(lang)
    templates = WIKTIONARY_PROBE_TEMPLATES.get(
        canon, (f"{canon.capitalize()}-{{word}}.ogg",)
    )
    probes: list[tuple[str, str]] = []
    seen_titles: set[str] = set()
    for raw_word in words:
        word = normalize_term(raw_word, canon)
        if not word or len(word.split()) != 1 or not is_native_script_term(word, canon):
            continue
        cap = word[0].upper() + word[1:] if len(word) > 1 else word.upper()
        for tmpl in templates:
            rendered = tmpl.format(word=word, Word=cap)
            title = rendered if rendered.startswith("File:") else f"File:{rendered}"
            if title not in seen_titles:
                seen_titles.add(title)
                probes.append((word, title))
    return probes


def load_wikipa_covered_words(
    lang: str,
    *,
    cache_dir: Path | None = None,
    wikipa_index_path: Path | None = None,
) -> set[str]:
    """Load allowlisted single-word canonical keys already present in `wikipa_index/{lang}.jsonl`."""
    canon = canonical_lang_code(lang)
    idx_path = wikipa_index_path or (
        (cache_dir / "wikipa_index" / f"{canon}.jsonl") if cache_dir else None
    )
    if idx_path is None or not idx_path.is_file():
        return set()
    covered: set[str] = set()
    with idx_path.open("r", encoding="utf-8", errors="replace") as fh:
        for raw_line in fh:
            line = raw_line.strip()
            if not line:
                continue
            try:
                row = json.loads(line)
            except json.JSONDecodeError:
                continue
            if not isinstance(row, dict):
                continue
            if row.get("lang") and str(row.get("lang")) != canon:
                continue
            if row.get("is_phrase"):
                continue
            raw_lic = str(row.get("raw_license") or "")
            if raw_lic and not classify_license(raw_lic).allowed:
                continue
            ck = str(row.get("canonical_key") or "").strip()
            if not ck and row.get("display_text"):
                ck = normalize_term(str(row["display_text"]), canon)
            if ck and len(ck.split()) == 1:
                covered.add(ck)
    return covered


def parse_studio_single_word_titles(
    titles: list[str], lang: str
) -> list[StudioTitleEntry]:
    """Parse mixed Lingua Libre, `(iso)-Speaker-term`, and Commons studio single-word titles."""
    canon = canonical_lang_code(lang)
    known_speakers = infer_hyphenated_speakers(titles)
    entries: list[StudioTitleEntry] = []

    for title in titles:
        if is_lingualibre_style_title(title):
            ll = parse_lingualibre_filename(title, known_speakers=known_speakers)
            if ll is None:
                continue
            iso, speaker, display_term = ll
            if iso in _AMBIGUOUS_ISO_TAGS:
                item_lang = canon
            else:
                try:
                    item_lang = canonical_lang_code(iso)
                except ValueError:
                    item_lang = canon
            if item_lang != canon:
                continue
            ck = normalize_term(display_term, canon)
            if not ck or len(ck.split()) != 1 or not is_native_script_term(ck, canon):
                continue
            entries.append(
                StudioTitleEntry(
                    title=title,
                    canonical_key=ck,
                    speaker_key=f"ll|{speaker.strip().lower()}",
                    is_studio=True,
                    ext_priority=_ext_priority(title),
                )
            )
            continue

        cm = parse_commons_audio_filename(title)
        if cm is None:
            continue
        item_lang, region_tag, display_term = cm
        if item_lang != canon:
            continue
        ck = normalize_term(display_term, canon)
        if not ck or len(ck.split()) != 1 or not is_native_script_term(ck, canon):
            continue
        slug_low = (title[5:] if title.startswith("File:") else title).lower()
        entries.append(
            StudioTitleEntry(
                title=title,
                canonical_key=ck,
                speaker_key=f"cm|{region_tag.lower()}",
                is_studio=slug_low.startswith(_KNOWN_STUDIO_PREFIXES) or True,
                ext_priority=_ext_priority(title),
            )
        )
    return entries


def plan_studio_language_gaps(
    lang: str,
    *,
    titles: list[str],
    wikipa_covered: set[str],
    ranker: SurfaceFrequencyRanker,
    max_new_words: int = DEFAULT_MAX_NEW_WORDS,
    top_freq_window: int = DEFAULT_TOP_FREQ_WINDOW,
    head_multi_speaker_top: int = DEFAULT_HEAD_MULTI_SPEAKER_TOP,
    head_clips_per_word: int = DEFAULT_HEAD_CLIPS_PER_WORD,
    probe_wiktionary: bool = True,
) -> StudioGapPlan:
    """Rank missing single words (Top-2k gets up to 2 speakers so fullband acoustics wins!)."""
    canon = canonical_lang_code(lang)
    entries = parse_studio_single_word_titles(titles, canon)

    # Deduplicate (word, speaker) keeping lossless (.flac/.wav) first, and tally speaker counts.
    dedup: dict[tuple[str, str], StudioTitleEntry] = {}
    speaker_totals: dict[str, int] = {}
    all_parsed_words: set[str] = set()
    for entry in entries:
        all_parsed_words.add(entry.canonical_key)
        speaker_totals[entry.speaker_key] = speaker_totals.get(entry.speaker_key, 0) + 1
        pair = (entry.canonical_key, entry.speaker_key)
        prev = dedup.get(pair)
        if prev is None or (entry.ext_priority, entry.title) > (
            prev.ext_priority,
            prev.title,
        ):
            dedup[pair] = entry

    by_word: dict[str, list[StudioTitleEntry]] = {}
    for entry in dedup.values():
        if entry.canonical_key not in wikipa_covered:
            by_word.setdefault(entry.canonical_key, []).append(entry)

    known_anchors = KNOWN_PROLIFIC_ANCHORS.get(canon, set())
    top_freq_list = (
        ranker.top_single_words(top_freq_window, from_frequency_files_only=True)
        if ranker.has_frequency_files
        else []
    )
    top_freq_rank: dict[str, int] = {
        w: idx for idx, w in enumerate(top_freq_list, start=1)
    }

    def _pick_candidates(word: str) -> dict[str, object]:
        ranked_entries = sorted(
            by_word[word],
            key=lambda e: (
                1 if e.speaker_key.split("|", 1)[-1] in known_anchors else 0,
                1 if e.ext_priority >= 3 else 0,  # Prefer lossless .flac/.wav first
                e.ext_priority,
                speaker_totals.get(e.speaker_key, 0),
                1 if e.speaker_key.startswith("ll|") else 0,
                e.title,
            ),
            reverse=True,
        )
        frank = top_freq_rank.get(word)
        want_clips = (
            max(1, head_clips_per_word)
            if (frank is not None and frank <= head_multi_speaker_top)
            else 1
        )
        primary = ranked_entries[0]
        backups = [e.title for e in ranked_entries[1 : want_clips + 3]]
        return {
            "word": word,
            "freq_rank": frank,
            "score": round(ranker.score(word), 4),
            "max_clips": want_clips,
            "title": primary.title,
            "backups": backups,
        }

    top_freq_targets: list[dict[str, object]] = []
    wiktionary_probe_words: list[str] = []
    for w in top_freq_list:
        if w in wikipa_covered:
            continue
        if w in by_word:
            if len(top_freq_targets) < max_new_words:
                top_freq_targets.append(_pick_candidates(w))
        elif probe_wiktionary:
            wiktionary_probe_words.append(w)

    # Cap deterministic Wiktionary probes sensibly so we never waste API quota beyond budget.
    remaining_after_top = max(0, max_new_words - len(top_freq_targets))
    probe_cap = min(
        len(wiktionary_probe_words), max(500, remaining_after_top * 2), 5000
    )
    wiktionary_probe_words = (
        wiktionary_probe_words[:probe_cap] if remaining_after_top > 0 else []
    )

    top_freq_set = set(top_freq_rank.keys())
    tail_words = [w for w in by_word if w not in top_freq_set]
    tail_words.sort(
        key=lambda w: (
            -ranker.score(w),
            -len(by_word[w]),
            w,
        )
    )
    tail_targets = [_pick_candidates(w) for w in tail_words[:remaining_after_top]]

    return StudioGapPlan(
        lang=canon,
        wikipa_covered_words=len(wikipa_covered),
        total_scanned_titles=len(titles),
        total_parsed_single_words=len(all_parsed_words),
        total_missing_from_titles=len(by_word),
        max_new_words=max_new_words,
        top_freq_targets=top_freq_targets,
        wiktionary_probe_words=wiktionary_probe_words,
        tail_targets=tail_targets,
    )
