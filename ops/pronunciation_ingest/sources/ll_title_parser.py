"""Lingua Libre & `(iso)-Speaker-term` Wikimedia Commons filename parser.

Handles standard `LL-Q<id> (<iso>)-<speaker>-<term>.<ext>` titles as well as:
- Bare `(iso)-Speaker-term.ext` uploads (e.g., `File:(spa)-Saviourofthe-palabra.flac`)
- Nested ISO parentheticals (`LL-Q9129 (other (Q9129))-Speaker-term.wav`)
- Parenthetical dialect prefixes after ISO or before the term (`(spa) (MX)`, `(UK) word`)
- Hyphenated speaker usernames via `speaker_hint`, batch `infer_hyphenated_speakers()`,
  parenthetical speaker handles (`Marie-Louise (Le Commissaire)-mot`), `--` affix splits,
  and em-dash (`—`) Lingua Libre uploads.
"""

from __future__ import annotations

import re
from collections import Counter

_AUDIO_EXT_PAT = r"(?:wav|ogg|oga|flac|opus|mp3)"

# Matches `LL-Q<digits> (<iso>) [optional (dialect)]-<rest>.<ext>`
# OR bare `(<iso>) [optional (dialect)]-<rest>.<ext>`.
_LL_OR_ISO_HEADER_RE = re.compile(
    r"^(?:File:)?"
    r"(?:LL-Q(?P<qid>\d+)\s*)?"
    r"\((?P<iso>[^()]+(?:\([^()]*\))?)\)"
    r"(?:\s*\((?P<dialect>[^()]+)\))?"
    r"-(?P<rest>.+?)"
    r"\.(?P<ext>" + _AUDIO_EXT_PAT + r")$",
    re.IGNORECASE,
)

# Em-dash Lingua Libre uploads: `File:LL-Q1860—Pushkar7077—hello.wav`
_LL_EMDASH_RE = re.compile(
    r"^(?:File:)?LL-Q(?P<qid>\d+)—(?P<speaker>[^—]+)—(?P<term>.+?)"
    r"\.(?P<ext>" + _AUDIO_EXT_PAT + r")$",
    re.IGNORECASE,
)

_DIALECT_TERM_PREFIX_RE = re.compile(
    r"^\((?P<tag>[A-Za-z]{2,3}(?:-[A-Za-z]{2,4})?)\)(?:\s+|-)(?P<term>.+)$"
)

_KNOWN_DIALECT_CODES: frozenset[str] = frozenset(
    {
        "uk",
        "us",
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
        "nl",
        "qc",
        "latam",
        "rp",
        "ga",
    }
)

# High-frequency Wikidata language QIDs seen in em-dash LL uploads.
_QID_TO_ISO3: dict[str, str] = {
    "1860": "eng",
    "150": "fra",
    "1321": "spa",
    "188": "deu",
    "652": "ita",
    "5146": "por",
    "7737": "rus",
    "5287": "jpn",
    "9176": "kor",
    "9192": "cmn",
    "13955": "ara",
    "9129": "ell",
    "33491": "hat",
    "7411": "nld",
    "809": "pol",
    "9027": "swe",
}

# Known prolific hyphenated Lingua Libre speaker handles from live Commons audit.
_KNOWN_HYPHENATED_SPEAKERS: tuple[str, ...] = (
    "Jérémy-Günther-Heinz Jähnick",
    "Ashby-de-la-Zouch",
    "Cantons-de-l'Est",
    "Wikipedian-walker",
    "Assorted-Interests",
    "X-Javier",
    "Roll-Morton",
    "PJLC-Wiki",
)


def is_lingualibre_style_title(title: str) -> bool:
    """Return True for `LL-Q...` and bare `(iso)-Speaker-term.ext` Commons titles."""
    cleaned = title.strip()
    if cleaned.lower().startswith("file:"):
        cleaned = cleaned[5:].strip()
    if cleaned.upper().startswith("LL-Q"):
        return True
    return cleaned.startswith("(") and ")-" in cleaned


def _extract_iso_and_rest(filename: str) -> tuple[str, str] | None:
    cleaned = filename.strip().replace("_", " ")
    m = _LL_OR_ISO_HEADER_RE.match(cleaned)
    if not m:
        return None
    raw_iso = m.group("iso").strip()
    # Strip nested QID suffix like `other (Q9129)` -> `other`.
    iso = re.sub(r"\s*\([^)]*\)\s*", "", raw_iso).strip().lower()
    if not iso:
        return None
    return iso, m.group("rest").strip()


def infer_hyphenated_speakers(titles: list[str]) -> set[str]:
    """Infer hyphenated speaker handles across a title batch with zero false positives.

    A multi-segment prefix `p0-p1[...]` (2..4 hyphen segments) is recognized as a speaker
    iff it accounts for `>= 80%` of all titles sharing `p0` and spans `>= 2` distinct terms.
    """
    p0_counts: Counter[str] = Counter()
    seg_counts: dict[int, Counter[str]] = {k: Counter() for k in (2, 3, 4)}
    seg_terms: dict[int, dict[str, set[str]]] = {k: {} for k in (2, 3, 4)}

    for title in titles:
        if not is_lingualibre_style_title(title):
            continue
        extracted = _extract_iso_and_rest(title)
        if extracted is None:
            continue
        _iso, rest = extracted
        parts = rest.split("-")
        if len(parts) < 2:
            continue
        p0 = parts[0].strip()
        if not p0:
            continue
        p0_counts[p0] += 1
        for k in (2, 3, 4):
            if len(parts) >= k + 1 and all(parts[j].strip() for j in range(1, k)):
                cand = "-".join(parts[:k])
                tail = "-".join(parts[k:]).strip()
                if tail:
                    seg_counts[k][cand] += 1
                    seg_terms[k].setdefault(cand, set()).add(tail.lower())

    inferred: set[str] = set()
    covered_p0: set[str] = set()
    for k in (4, 3, 2):
        for cand, cnt in seg_counts[k].items():
            p0 = cand.split("-", 1)[0].strip()
            if p0 in covered_p0:
                continue
            total = p0_counts[p0]
            if (
                cnt >= 2
                and total >= 2
                and (cnt / total) >= 0.80
                and len(seg_terms[k].get(cand, ())) >= 2
            ):
                inferred.add(cand.strip())
                covered_p0.add(p0)
    return inferred


def _strip_leading_dialect_prefix(term: str) -> str:
    m = _DIALECT_TERM_PREFIX_RE.match(term)
    if not m:
        return term
    tag = m.group("tag").strip().lower()
    if "-" in tag or tag in _KNOWN_DIALECT_CODES:
        stripped = m.group("term").strip()
        if stripped:
            return stripped
    return term


def _split_speaker_and_term(
    rest: str,
    *,
    speaker_hint: str | None = None,
    known_speakers: set[str] | None = None,
) -> tuple[str, str] | None:
    if "-" not in rest:
        return None
    rest_low = rest.lower()

    # 1. Exact match against authoritative `user` / `Artist` hint from Commons imageinfo.
    if speaker_hint:
        hint = speaker_hint.strip().replace("_", " ")
        if hint and rest_low.startswith(f"{hint.lower()}-"):
            term = rest[len(hint) + 1 :].strip()
            if term:
                return rest[: len(hint)].strip(), term

    # 2. Match longest batch-inferred hyphenated speaker handle (O(1) p0 prefix check).
    if known_speakers:
        first_seg_low = rest_low.split("-", 1)[0]
        best_match: str | None = None
        for spk in known_speakers:
            spk_low = spk.lower()
            if spk_low.startswith(first_seg_low) and rest_low.startswith(f"{spk_low}-"):
                if best_match is None or len(spk) > len(best_match):
                    best_match = spk
        if best_match is not None:
            term = rest[len(best_match) + 1 :].strip()
            if term:
                return rest[: len(best_match)].strip(), term

    # 3. Parenthetical speaker suffix: e.g. `JEP2024-MH-11 (Madehub)-palabra` or `Vealhurl (UK)-hello`.
    paren_split = rest.find(")-")
    if paren_split > 0:
        left_with_paren = rest[: paren_split + 1]
        open_idx = left_with_paren.find("(")
        # Ensure `(` belongs to the speaker handle (not a leading `(dialect)` right after `-`).
        if open_idx > 0 and left_with_paren[open_idx - 1] != "-":
            term = rest[paren_split + 2 :].strip()
            if term:
                return left_with_paren.strip(), term

    # 4. Double-hyphen affix separator: `Jérémy-Günther-Heinz Jähnick--able` -> term `-able`.
    dbl = rest.find("--")
    if dbl > 0:
        speaker = rest[:dbl].strip()
        term = rest[dbl + 1 :].strip()
        if speaker and term:
            return speaker, term

    # 5. Built-in prolific hyphenated Lingua Libre speaker handles.
    for spk in _KNOWN_HYPHENATED_SPEAKERS:
        if rest_low.startswith(f"{spk.lower()}-"):
            term = rest[len(spk) + 1 :].strip()
            if term:
                return rest[: len(spk)].strip(), term

    # 6. Standard single-segment speaker split.
    speaker, term = rest.split("-", 1)
    speaker = speaker.strip()
    term = term.strip()
    if not speaker or not term:
        return None
    return speaker, term


def parse_lingualibre_filename(
    filename: str,
    *,
    speaker_hint: str | None = None,
    known_speakers: set[str] | None = None,
) -> tuple[str, str, str] | None:
    """Extract `(iso_code, speaker_name, display_term)` from a Lingua Libre / `(iso)-` filename."""
    cleaned = filename.strip().replace("_", " ")
    em = _LL_EMDASH_RE.match(cleaned)
    if em:
        iso = _QID_TO_ISO3.get(em.group("qid"), "other")
        speaker = em.group("speaker").strip()
        term = _strip_leading_dialect_prefix(em.group("term").strip())
        return (iso, speaker, term) if speaker and term else None

    extracted = _extract_iso_and_rest(cleaned)
    if extracted is None:
        return None
    iso, rest = extracted
    split = _split_speaker_and_term(
        rest, speaker_hint=speaker_hint, known_speakers=known_speakers
    )
    if split is None:
        return None
    speaker, term = split
    term = _strip_leading_dialect_prefix(term)
    if not term:
        return None
    return iso, speaker, term
