"""Conversational surface-form frequency ranker for Stage 1 Core Pack selection.

Supports (in priority / blending order):
1. Custom TSV / `hermitdave/FrequencyWords` OpenSubtitles surface-form tables
2. Optional `wordfreq` package (`zipf_frequency`) when installed
3. Corpus frequency counts (e.g., Common Voice / Tatoeba surface-form occurrences)
4. Built-in high-priority conversational surface-form seeds across Vipi's 11 core
   languages (ensuring everyday inflected verbs & chat phrases rank ahead of
   rare dictionary lemmas even with zero external frequency files).

Note: Raw frequency counts are NEVER shipped inside `.vpack`; only sorted
membership and an 8-bit rank bucket (`0..255`, 0 = most frequent) are emitted.
"""

from __future__ import annotations

import math
from collections import Counter
from pathlib import Path

from ops.pronunciation_ingest.normalizer import canonical_lang_code, normalize_term

try:
    import wordfreq as _wordfreq  # type: ignore[import-not-found]
except ImportError:
    _wordfreq = None

# High-frequency everyday chat surface forms (including conjugated verbs, pronouns,
# greetings, and common nouns) used as deterministic conversational priors.
_CONVERSATIONAL_SEEDS: dict[str, tuple[str, ...]] = {
    "es": (
        "hola",
        "gracias",
        "sí",
        "no",
        "por favor",
        "buenos",
        "días",
        "buenas",
        "noches",
        "estoy",
        "soy",
        "tengo",
        "quiero",
        "puedo",
        "voy",
        "vamos",
        "fui",
        "hablo",
        "hablas",
        "dijo",
        "hace",
        "mañana",
        "hoy",
        "aquí",
        "ahora",
        "bien",
        "mucho",
        "tiempo",
        "casa",
        "café",
        "cafetería",
        "agua",
        "amigo",
        "comida",
    ),
    "fr": (
        "bonjour",
        "merci",
        "oui",
        "non",
        "salut",
        "suis",
        "es",
        "est",
        "sommes",
        "vais",
        "veux",
        "peux",
        "parle",
        "parlais",
        "fais",
        "faisons",
        "mangé",
        "c'est",
        "l'eau",
        "demain",
        "aujourd'hui",
        "bien",
        "café",
        "maison",
        "ami",
    ),
    "de": (
        "hallo",
        "danke",
        "ja",
        "nein",
        "bitte",
        "bin",
        "bist",
        "ist",
        "sind",
        "habe",
        "ging",
        "gehe",
        "gesprochen",
        "sprechen",
        "gemacht",
        "häuser",
        "haus",
        "heute",
        "morgen",
        "gut",
        "wasser",
        "kaffee",
        "freund",
    ),
    "en": (
        "hello",
        "thanks",
        "yes",
        "no",
        "please",
        "good",
        "morning",
        "water",
        "house",
        "friend",
        "coffee",
        "today",
        "tomorrow",
        "went",
        "going",
        "want",
        "have",
        "don't",
        "talking",
        "bought",
        "children",
    ),
    "pt": (
        "olá",
        "obrigado",
        "obrigada",
        "sim",
        "não",
        "sou",
        "estou",
        "vamos",
        "fiz",
        "falando",
        "quero",
        "tenho",
        "casas",
        "café",
        "amanhã",
        "hoje",
        "água",
    ),
    "it": (
        "ciao",
        "grazie",
        "sì",
        "no",
        "sono",
        "abbiamo",
        "voglio",
        "detto",
        "parlo",
        "andato",
        "mangiato",
        "case",
        "caffè",
        "oggi",
        "domani",
        "acqua",
    ),
    "sw": (
        "habari",
        "asante",
        "ndiyo",
        "hapana",
        "karibu",
        "pole",
        "tafadhali",
        "jambo",
        "sawa",
        "nzuri",
        "vizuri",
        "kitabu",
        "vitabu",
        "kula",
        "kwenda",
        "kuja",
        "kusema",
        "kufanya",
        "kusoma",
        "kuona",
        "kujua",
        "kupenda",
        "rafiki",
        "maji",
        "nyumba",
        "chakula",
        "kahawa",
        "chai",
        "mtu",
        "watu",
        "mtoto",
        "mama",
        "baba",
        "siku",
        "leo",
        "kesho",
        "jana",
        "sasa",
        "hapa",
        "pale",
        "mimi",
        "wewe",
        "yeye",
        "sisi",
        "ninyi",
        "wao",
    ),
    "ar": (
        "مرحبا",
        "شكرا",
        "نعم",
        "لا",
        "أهلا",
        "اليوم",
        "غدا",
        "ماء",
        "قهوة",
        "كتاب",
        "صديق",
        "بيت",
    ),
    "ja": (
        "ありがとう",
        "こんにちは",
        "はい",
        "いいえ",
        "食べる",
        "行く",
        "です",
        "した",
        "今日",
        "明日",
        "水",
        "コーヒー",
    ),
    "ko": (
        "안녕하세요",
        "감사합니다",
        "네",
        "아니요",
        "먹다",
        "가다",
        "물",
        "커피",
        "오늘",
        "내일",
    ),
    "zh": (
        "你好",
        "谢谢",
        "吃饭",
        "喜欢",
        "咖啡",
        "明天",
        "今天",
        "我们",
        "没有",
        "水",
    ),
    # Conversational single-word seeds for languages absent from hermitdave/FrequencyWords.
    "az": (
        "salam",
        "sağ",
        "bəli",
        "xeyr",
        "su",
        "ev",
        "dost",
        "yaxşı",
        "bu",
        "gün",
        "sabah",
    ),
    "be": (
        "прывітанне",
        "дзякуй",
        "так",
        "не",
        "вада",
        "дом",
        "сябар",
        "добра",
        "сёння",
        "заўтра",
    ),
    "cy": (
        "helo",
        "diolch",
        "ie",
        "na",
        "dŵr",
        "tŷ",
        "ffrind",
        "da",
        "heddiw",
        "yfory",
    ),
    "ga": (
        "dia",
        "go",
        "tá",
        "níl",
        "uisce",
        "teach",
        "cara",
        "maith",
        "inniu",
        "amárach",
    ),
    "gu": ("નમસ્તે", "આભાર", "હા", "ના", "પાણી", "ઘર", "મિત્ર", "સારું", "આજે", "કાલે"),
    "ht": (
        "bonjou",
        "mèsi",
        "wi",
        "non",
        "dlo",
        "kay",
        "zanmi",
        "bon",
        "jodi",
        "demen",
    ),
    "kn": (
        "ನಮಸ್ಕಾರ",
        "ಧನ್ಯವಾದ",
        "ಹೌದು",
        "ಇಲ್ಲ",
        "ನೀರು",
        "ಮನೆ",
        "ಸ್ನೇಹಿತ",
        "ಒಳ್ಳೆಯ",
        "ಇಂದು",
        "ನಾಳೆ",
    ),
    "mr": (
        "नमस्कार",
        "धन्यवाद",
        "हो",
        "नाही",
        "पाणी",
        "घर",
        "मित्र",
        "चांगले",
        "आज",
        "उद्या",
    ),
    "mt": (
        "bonġu",
        "grazzi",
        "iva",
        "le",
        "ilma",
        "dar",
        "ħabib",
        "tajjeb",
        "illum",
        "għada",
    ),
    "ug": (
        "ياخشىمۇسىز",
        "رەھمەت",
        "ھەئە",
        "ياق",
        "سۇ",
        "ئۆي",
        "دوست",
        "ياخشى",
        "بۈگۈن",
        "ئەتە",
    ),
}


def load_frequency_file(path: Path, lang: str) -> dict[str, float]:
    """Load a `FrequencyWords` (space-separated) or custom TSV frequency file.

    Returns normalized `{canonical_key: zipf_like_score}` in `[0.0, 8.0]`.
    """
    canon_lang = canonical_lang_code(lang)
    raw_counts: dict[str, float] = {}
    with path.open("r", encoding="utf-8") as fh:
        for line_no, raw_line in enumerate(fh):
            line = raw_line.strip()
            if not line or line.startswith("#"):
                continue
            if "\t" in line:
                parts = line.split("\t")
            else:
                parts = line.rsplit(" ", 1)
            if len(parts) < 2:
                continue
            token_raw, val_raw = parts[0].strip(), parts[1].strip()
            if line_no == 0 and token_raw.lower() in ("word", "term", "token"):
                continue
            try:
                val = float(val_raw)
            except ValueError:
                continue
            if val <= 0:
                continue
            key = normalize_term(token_raw, canon_lang)
            if not key:
                continue
            raw_counts[key] = max(raw_counts.get(key, 0.0), val)

    if not raw_counts:
        return {}

    total = sum(raw_counts.values())
    scores: dict[str, float] = {}
    for key, count in raw_counts.items():
        # Convert corpus frequency to Zipf scale: log10(per_billion) in [0..9].
        per_billion = max(1.0, (count / total) * 1e9)
        scores[key] = min(8.5, math.log10(per_billion))
    return scores


class SurfaceFrequencyRanker:
    """Computes Zipf-scale conversational surface-form frequency scores & rank buckets."""

    def __init__(
        self,
        lang: str,
        *,
        frequency_files: list[Path] | None = None,
        corpus_terms: list[str] | None = None,
        use_wordfreq: bool = True,
    ) -> None:
        self.lang = canonical_lang_code(lang)
        self.use_wordfreq = use_wordfreq and (_wordfreq is not None)
        self._table: dict[str, float] = {}
        self._freq_file_scores: dict[str, float] = {}
        self._corpus_boost: dict[str, float] = {}

        # Load conversational seeds with decaying Zipf priors (7.2 down to 5.4).
        seeds = _CONVERSATIONAL_SEEDS.get(self.lang, ())
        for idx, raw_seed in enumerate(seeds):
            key = normalize_term(raw_seed, self.lang)
            if key:
                self._table[key] = max(5.4, 7.2 - idx * 0.04)

        # Overlay explicit TSV / FrequencyWords lists (takes precedence if higher).
        for freq_path in frequency_files or []:
            loaded = load_frequency_file(freq_path, self.lang)
            for key, score in loaded.items():
                self._freq_file_scores[key] = max(
                    self._freq_file_scores.get(key, 0.0), score
                )
                self._table[key] = max(self._table.get(key, 0.0), score)

        # Mild single-word multi-speaker consensus tie-breaker ONLY (<= 0.35).
        # Never boost multi-word phrases so repeated Common Voice / FLEURS sentences
        # can NEVER outscore real single words (audit P0-6).
        if corpus_terms:
            counts: Counter[str] = Counter()
            for term in corpus_terms:
                key = normalize_term(term, self.lang)
                if key and len(key.split()) == 1:
                    counts[key] += 1
            if counts:
                max_c = max(counts.values())
                denom = max(1.0, math.log1p(max_c))
                for key, cnt in counts.items():
                    if cnt >= 2:
                        self._corpus_boost[key] = 0.35 * (math.log1p(cnt) / denom)

    def score(self, canonical_key: str) -> float:
        """Return positive conversational importance weight (higher = more frequent)."""
        key = normalize_term(canonical_key, self.lang)
        if not key:
            return 0.0

        word_count = len(key.split())
        zipf = self._table.get(key, 0.0)
        if self.use_wordfreq and _wordfreq is not None:
            try:
                wf_zipf = float(_wordfreq.zipf_frequency(key, self.lang))
                zipf = max(zipf, wf_zipf)
            except (LookupError, ValueError):
                pass

        # Fallback heuristic for unranked terms: EVERY single word (>= 2.20) strictly
        # outscores unranked multi-word phrases (<= 1.45), even on languages missing
        # hermitdave/FrequencyWords (sw, az, ga, gu, ht, kn, mr, mt, ug, etc.).
        if zipf <= 0.0:
            char_len = len(key)
            if word_count == 1:
                zipf = max(2.20, 3.60 - 0.06 * max(0, char_len - 4))
            else:
                zipf = max(0.40, 1.80 - 0.35 * (word_count - 1))

        if word_count == 1:
            return zipf + self._corpus_boost.get(key, 0.0)
        return zipf

    def rank_terms(self, canonical_keys: list[str]) -> list[tuple[str, float, int]]:
        """Sort unique canonical keys by descending frequency and assign 8-bit rank buckets.

        Returns list of `(canonical_key, score, freq_rank_bucket)` where
        `freq_rank_bucket` is in `[0, 255]` (`0` = highest frequency tier).
        """
        unique = list(dict.fromkeys(canonical_keys))
        scored = [(k, self.score(k)) for k in unique]
        scored.sort(key=lambda item: (-item[1], item[0]))
        total = max(1, len(scored))
        ranked: list[tuple[str, float, int]] = []
        for idx, (key, sc) in enumerate(scored):
            bucket = min(255, int((idx * 255) // max(1, total - 1))) if total > 1 else 0
            ranked.append((key, sc, bucket))
        return ranked

    @property
    def has_frequency_files(self) -> bool:
        """True when at least one explicit FrequencyWords/TSV list was loaded."""
        return bool(self._freq_file_scores)

    def top_single_words(
        self,
        top_n: int,
        *,
        from_frequency_files_only: bool = True,
    ) -> list[str]:
        """Return up to `top_n` highest-frequency single words from loaded frequency tables."""
        if top_n <= 0:
            return []
        source = (
            self._freq_file_scores
            if (from_frequency_files_only or self._freq_file_scores)
            else self._table
        )
        singles = [
            (key, sc)
            for key, sc in source.items()
            if key and len(key.split()) == 1 and sc > 0.0
        ]
        singles.sort(key=lambda item: (-item[1], item[0]))
        return [key for key, _ in singles[:top_n]]
