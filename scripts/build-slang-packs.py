#!/usr/bin/env python3
"""Compile, safety-gate, round-trip verify, and catalog VSL1 Slang/Idiom binary packs.

Also generates the shared cross-platform golden vector suite at
`qa/protocol/slang-norm-vectors-v1.json` asserted by both Kotlin `:core` and Swift `VipiCore`.
"""

from __future__ import annotations

import argparse
import base64
from datetime import datetime, timezone
import gzip
import hashlib
import io
import json
from pathlib import Path
import re
import sys
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.slang_normalizer import (  # noqa: E402
    FLAG_ACCENT_FOLD_SAFE,
    FLAG_IS_FOLDED_ALIAS,
    REGISTER_NAME_TO_CODE,
    Vsl1EntryInput,
    Vsl1Pack,
    elongation_candidates,
    encode_vsl1,
    fnv1a_64_str,
    fold_accents,
    make_entry_flags,
    normalize_for_lookup,
    reattach_envelope,
)

CATALOG_SCHEMA = "vipi-slang-cdn-catalog-1"
VECTORS_SCHEMA = "vipi-slang-norm-vectors-1"
CDN_PREFIX = "slang-v1"

DEFAULT_SOURCES_DIR = ROOT / "data/slang/sources"
DEFAULT_OUT_DIR = Path("/home/ai/.gemini/antigravity-cli/scratch/vipi-slang-packs/dist")
DEFAULT_CATALOG_OUT = ROOT / "data/slang/slang-catalog-v1.json"
DEFAULT_VECTORS_OUT = ROOT / "qa/protocol/slang-norm-vectors-v1.json"
DEFAULT_CANONICAL_INTENTS = ROOT / "data/slang/canonical_en_intents_v1.json"

# Polysemous single words & cross-dialect homographs strictly BANNED from Section 2 rewriting.
BANNED_SEC2_WORDS: frozenset[str] = frozenset(
    {
        "cap", "bet", "fire", "dead", "cool", "sick", "lit", "mid", "tea", "sus",
        "padre", "vale", "grave", "chaud", "lourd", "lourds", "krass", "geil",
        "maga", "mal", "bien", "bueno", "bon", "gut", "bene", "bom",
        "coger", "ahorita", "أبي", "dnd", "sa",
        "slay", "goat", "drip", "flex", "mood", "vibe", "salt", "ate", "fam",
        "stan", "ghost", "ratio", "based", "wild", "bro", "man", "fine", "bad",
        "good", "real", "true", "facts", "low", "high", "mad", "cold", "hot",
        "soft", "hard", "dry", "wet", "hit", "miss", "key", "fr", "no", "si",
        "ya", "ok", "okay", "nice", "word", "period", "say",
        # Units & measurement abbreviations
        "kb", "mb", "gb", "tb", "pb", "hz", "khz", "mhz", "ghz", "cm", "mm",
        "km", "ml", "kg", "mg", "ms", "ns", "ft", "mt", "kv", "am", "pm",
        "oz", "lb", "sq",
        # Tech / UI / org / common 2-3 letter acronyms
        "lg", "cc", "pr", "tt", "org", "cv", "app", "abs", "qr", "ga", "dc",
        "fx", "wc", "gm", "gn", "hb", "hg", "ib", "cmt", "stt", "avt", "cp",
        "nb", "lp", "bp", "st", "sh", "nt", "tel", "inf", "kd", "kp", "wv",
        "sm", "kl", "tp", "ws", "kt", "bn", "pt", "mn", "tn", "ko", "nx",
        "ck", "bt", "mk", "ae", "cx", "cf", "cn", "vb", "ca", "pl", "sk",
        "nr", "nz",
        # Common English words that must never rewrite mid-sentence in non-English Sec 2
        "toy", "map", "nap", "lap", "pat", "tap", "wap", "pap", "fab", "mst",
        "rep", "ace", "emo", "dis",
    }
)

# Formal single-word ASCII stopwords banned from Section 2 substring/token rewriting.
FORMAL_ASCII_STOPWORDS: frozenset[str] = frozenset(
    {
        "the", "and", "for", "you", "are", "not", "but", "with", "have", "from",
        "this", "that", "was", "were", "been", "can", "will", "all", "one", "two",
        "see", "get", "got", "go", "do", "did", "yes", "me", "my", "be", "to",
        "in", "it", "is", "of", "on", "at", "or", "if", "so", "up", "we", "he",
        "as", "by", "an", "am", "us", "el", "la", "los", "las", "un", "una",
        "de", "en", "que", "por", "con", "para", "es", "son", "se", "su", "mi",
        "tu", "le", "les", "des", "est", "qui", "pas", "une", "der", "die",
        "das", "und", "ist", "ein", "ich", "zu", "nicht", "il", "di", "che",
        "non", "per", "uma", "nao", "com", "em", "os", "als", "wat", "het",
        "een", "van", "tot", "hij", "zij", "czy", "jak", "nie", "tak", "ten",
    }
)

# Adversarial negative corpus: formal / literal-sense sentences across 12+ languages.
# Every single sentence MUST produce 0 false positives in Sec 1 AND Sec 2 (0% FP gate!).
NEGATIVE_CORPUS: list[tuple[str, str]] = [
    # English literal / formal
    ("en", "I bet five dollars on the race."),
    ("en", "nice cap"),
    ("en", "The house is on fire."),
    ("en", "My battery is dead."),
    ("en", "The weather is cool today."),
    ("en", "He stayed home because he felt sick."),
    ("en", "We lit the candles before dinner."),
    ("en", "The exam was right in the mid section."),
    ("en", "Would you like green tea or black tea?"),
    ("en", "The committee reviewed the quarterly financial report."),
    ("en", "Please submit your application before Friday afternoon."),
    ("en", "The train arrives at platform seven at noon."),
    # Spanish literal / formal
    ("es", "mi padre está aquí"),
    ("es", "mi padre llegó"),
    ("es", "¿cuánto vale esto?"),
    ("es", "el paciente está grave"),
    ("es", "La reunión comenzará mañana a las nueve de la mañana."),
    ("es", "Necesito comprar un boleto de regreso para el lunes."),
    ("es", "El doctor recomendó descansar durante tres días."),
    ("es", "Esta oficina permanece cerrada los domingos."),
    ("es", "¿Podría enviarme la factura por correo electrónico?"),
    ("es", "Mi madre preparó una sopa de verduras muy rica."),
    # French literal / formal
    ("fr", "Le café est encore chaud."),
    ("fr", "Ce sac est trop lourd pour moi."),
    ("fr", "La réunion aura lieu mardi prochain à dix heures."),
    ("fr", "Le médecin a prescrit un traitement de cinq jours."),
    ("fr", "Merci de confirmer votre présence avant demain soir."),
    ("fr", "Le musée est ouvert du mardi au dimanche."),
    ("fr", "Il fait très froid ce matin à Lyon."),
    ("fr", "Pouvez-vous vérifier l'adresse de livraison?"),
    # German literal / formal
    ("de", "Der Kontrast auf diesem Bild ist zu krass."),
    ("de", "Die Sitzung beginnt morgen früh um neun Uhr."),
    ("de", "Bitte senden Sie die Unterlagen bis Freitag."),
    ("de", "Der Zug nach München hat zehn Minuten Verspätung."),
    ("de", "Das Wetter bleibt diese Woche sonnig und mild."),
    ("de", "Meine Schwester arbeitet in einem Krankenhaus."),
    # Italian literal / formal
    ("it", "La riunione è fissata per lunedì alle dieci."),
    ("it", "Il medico ha consigliato qualche giorno di riposo."),
    ("it", "Questa strada è chiusa per lavori in corso."),
    ("it", "Potrebbe inviare il documento entro stasera?"),
    ("it", "Il treno parte dal binario tre."),
    ("it", "La biblioteca chiude alle venti."),
    # Portuguese literal / formal
    ("pt", "A reunião será realizada amanhã às dez horas."),
    ("pt", "O médico recomendou repouso absoluto por dois dias."),
    ("pt", "O voo para Lisboa parte no terminal dois."),
    ("pt", "Por favor, confirme o seu endereço de entrega."),
    ("pt", "O restaurante abre todos os dias ao meio-dia."),
    ("pt", "Preciso renovar o meu passaporte este mês."),
    # Arabic formal / literal
    ("ar", "يبدأ الاجتماع غداً في تمام الساعة التاسعة صباحاً."),
    ("ar", "يرجى إرسال التقرير قبل نهاية الأسبوع."),
    ("ar", "وصل القطار إلى المحطة في الوقت المحدد."),
    ("ar", "هذا الكتاب متوفر في المكتبة الوطنية."),
    ("ar", "أحتاج إلى حجز موعد مع الطبيب."),
    # Chinese formal / literal
    ("zh", "会议将于明天上午九点开始。"),
    ("zh", "请在本周五之前提交您的报告。"),
    ("zh", "火车将于中午十二点到达北京站。"),
    ("zh", "今天天气晴朗，适合出门散步。"),
    # Japanese formal / literal
    ("ja", "会議は明日の午前九時に始まります。"),
    ("ja", "金曜日までに書類を提出してください。"),
    ("ja", "電車は五番線に到着します。"),
    ("ja", "今日はとても良い天気ですね。"),
    # Korean formal / literal
    ("ko", "회의는 내일 오전 아홉 시에 시작합니다."),
    ("ko", "금요일까지 보고서를 제출해 주세요."),
    ("ko", "기차가 정시에 역에 도착했습니다."),
    ("ko", "오늘 날씨가 맑고 따뜻합니다."),
    # Russian formal / literal
    ("ru", "Совещание начнётся завтра в девять часов утра."),
    ("ru", "Пожалуйста, отправьте документы до пятницы."),
    ("ru", "Поезд прибывает на третий путь."),
    ("ru", "Сегодня в городе солнечная погода."),
    # Swahili & Turkish formal
    ("sw", "Mkutano utaanza kesho saa tatu asubuhi."),
    ("sw", "Tafadhali tuma ripoti kabla ya Ijumaa."),
    ("tr", "Toplantı yarın sabah saat dokuzda başlayacak."),
    ("tr", "Lütfen belgeleri Cuma gününe kadar gönderiniz."),
    # URL / hostname / email boundary protection (Sec 2 must NOT corrupt identifiers)
    ("es", "Revisa pool.ntp.org por favor"),
    ("fr", "Regarde www.mdr.de merci"),
    ("en", "Visit www.idk.com or www.tbh.org"),
    ("en", "Check https://app.brb.io/status"),
    ("de", "Schau auf www.mfg.de vorbei"),
    ("fr", "Écris à info@tkt.fr merci"),
    # Units, measurements, tech/UI acronyms, bare numbers, and mixed English words
    ("de", "Die Datei ist 500 kb groß."),
    ("de", "Ich habe einen neuen lg Fernseher gekauft."),
    ("tr", "Bu dosya 500 kb boyutunda."),
    ("id", "Tinggi badannya 175 cm."),
    ("id", "Kunjungi situs org dan beli tv lg baru."),
    ("it", "Il tavolo è lungo 175 cm."),
    ("pl", "Kupiłem dysk 2 tb dzisiaj."),
    ("nl", "Dit scherm draait op 144 hz."),
    ("ms", "Mesyuarat bermula pada 3 pm nanti."),
    ("ms", "Lawati laman org itu sekarang."),
    ("ro", "Camera are 6 ft lățime."),
    ("ro", "Am trimis cv prin app azi."),
    ("pt", "O prédio tem 10 mt de altura."),
    ("pt", "O carro tem freio abs novo."),
    ("fr", "Envoie le pr en cc demain, sans pb ni tt."),
    ("sq", "Skano kodin qr te dera."),
    ("vi", "Đi đến dc vào thứ hai tới."),
    ("es", "El niño quiere su toy nuevo."),
    ("ht", "I need a map for the nap on my lap."),
    ("ga", "The fab team met at mst today."),
    ("zh", "我有 99 个苹果。"),
    ("zh", "价格 88 元。"),
    ("zh", "房间号 520 在五楼。"),
    ("zh", "公交车 666 路来了。"),
    ("th", "ราคา 555 บาทครับ"),
    ("fi", "Ruuvin halkaisija on 10 mm tänään."),
    ("hu", "A fájl mérete 500 kb lett."),
    ("lt", "Failo dydis yra 50 mb dabar."),
    ("is", "Spennan er 11 kv í dag."),
    ("ta", "நாளை காலை ஒன்பது மணிக்கு கூட்டம் தொடங்கும்."),
    ("ta", "வெள்ளிக்கிழமைக்குள் அறிக்கையை சமர்ப்பிக்கவும்."),
    ("hi", "बैठक कल सुबह नौ बजे शुरू होगी।"),
    ("hi", "कृपया शुक्रवार से पहले रिपोर्ट भेज दें।"),
]

_SLASH_SEP_RE = re.compile(r"\s+/\s+")
_CACHED_CANONICAL_EN_INTENTS: frozenset[str] | None = None


def load_canonical_en_intents(path: Path = DEFAULT_CANONICAL_INTENTS) -> frozenset[str]:
    """Load the canonical English chat intents (lowercased, with and without trailing punctuation)."""
    data = json.loads(path.read_text(encoding="utf-8"))
    intents: set[str] = set()
    for item in data.get("intents", []):
        en = str(item.get("en") or "").strip().lower()
        if en:
            intents.add(en)
            stripped = en.rstrip("?!.,;:").strip()
            if stripped:
                intents.add(stripped)
    return frozenset(intents)


def _get_default_canonical_en_intents() -> frozenset[str]:
    global _CACHED_CANONICAL_EN_INTENTS
    if _CACHED_CANONICAL_EN_INTENTS is None:
        _CACHED_CANONICAL_EN_INTENTS = load_canonical_en_intents(DEFAULT_CANONICAL_INTENTS)
    return _CACHED_CANONICAL_EN_INTENTS


def _clean_slash_primary_and_gloss(
    primary: str,
    gloss: str,
    canonical_intents: frozenset[str],
) -> tuple[str, str]:
    """Pick the best clean primary (preferring a canonical EN intent) and preserve alternates in gloss."""
    if not _SLASH_SEP_RE.search(primary):
        return primary, gloss
    alts = [alt.strip() for alt in _SLASH_SEP_RE.split(primary) if alt.strip()]
    if not alts:
        return primary, gloss
    chosen_idx = 0
    for i, alt in enumerate(alts):
        if alt.lower() in canonical_intents:
            chosen_idx = i
            break
    else:
        for i, alt in enumerate(alts):
            if alt.lower().rstrip("?!.,;:") in canonical_intents:
                chosen_idx = i
                break
    chosen = alts[chosen_idx]
    remaining = [a for i, a in enumerate(alts) if i != chosen_idx]
    gloss_out = gloss
    if remaining:
        low_gloss = gloss_out.lower()
        additions = [r for r in remaining if r.lower() not in low_gloss]
        if additions:
            extra = "also: " + "; ".join(additions)
            gloss_out = f"{gloss_out} ({extra})" if gloss_out else extra
    return chosen, gloss_out


def _clean_slash_canon(canon: str) -> str:
    """Take the first clean standard form before a spaced slash so NMT never sees 'a / b'."""
    if not _SLASH_SEP_RE.search(canon):
        return canon
    alts = [alt.strip() for alt in _SLASH_SEP_RE.split(canon) if alt.strip()]
    return alts[0] if alts else canon


def _sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _gzip_deterministic(data: bytes) -> bytes:
    buf = io.BytesIO()
    with gzip.GzipFile(filename="", mode="wb", fileobj=buf, mtime=0, compresslevel=9) as gzf:
        gzf.write(data)
    return buf.getvalue()


def _normalize_entry_key(raw_key: str, lang: str) -> tuple[str, str]:
    """Normalize a source entry key, preserving explicit trailing `?`/`!` polarity."""
    env = normalize_for_lookup(raw_key, lang)
    if not env.core_norm:
        raise ValueError(f"Entry key normalizes to empty string: {raw_key!r}")
    if env.polarity == "question":
        return env.core_norm + "?", "question"
    if env.polarity == "exclamation":
        return env.core_norm + "!", "exclamation"
    return env.core_norm, "neutral"


def _parse_section_entries(
    raw_items: list[dict[str, Any]],
    *,
    section_name: str,
    key_lang: str,
    strict: bool,
    errors: list[str],
    canonical_intents: frozenset[str] | None = None,
) -> list[Vsl1EntryInput]:
    seen: dict[str, Vsl1EntryInput] = {}
    out: list[Vsl1EntryInput] = []
    intents = (
        canonical_intents
        if canonical_intents is not None
        else _get_default_canonical_en_intents()
    )

    for idx, item in enumerate(raw_items):
        if not isinstance(item, dict):
            errors.append(f"{section_name}[{idx}]: expected object")
            continue
        if section_name == "en_to_local":
            raw_key = str(item.get("en") or item.get("key") or "").strip()
            primary = str(item.get("local") or item.get("primary") or item.get("target") or "").strip()
            canon = str(item.get("canonical") or item.get("canon") or "").strip()
        elif section_name == "shorthand_rewrites":
            raw_key = str(item.get("key") or "").strip()
            primary = str(
                item.get("canonical") or item.get("primary") or item.get("target") or item.get("canon") or ""
            ).strip()
            canon = str(item.get("canonical") or item.get("canon") or primary).strip()
        else:
            raw_key = str(item.get("key") or "").strip()
            primary = str(item.get("primary") or item.get("target") or item.get("en") or "").strip()
            canon = str(item.get("canonical") or item.get("canon") or "").strip()
        gloss = str(item.get("gloss") or item.get("note") or "").strip()
        register = str(item.get("register") or "casual").strip().lower()
        register = {
            "colloquial": "casual",
            "informal": "casual",
            "neutral": "casual",
            "warm": "casual",
            "affectionate": "casual",
            "proverb": "idiom",
            "polite-idiom": "polite",
            "formal": "polite",
        }.get(register, register)
        accent_fold_safe = bool(item.get("accent_fold_safe", False))
        clause_opener_only = bool(item.get("clause_opener_only", False))

        if not raw_key or not primary:
            errors.append(f"{section_name}[{idx}]: missing key or primary text")
            continue
        if register not in REGISTER_NAME_TO_CODE:
            errors.append(f"{section_name}[{idx}] ({raw_key!r}): invalid register {register!r}")
            continue

        if section_name == "whole_utterances":
            primary, gloss = _clean_slash_primary_and_gloss(primary, gloss, intents)
            canon = _clean_slash_canon(canon)

        norm_key, polarity = _normalize_entry_key(raw_key, key_lang)
        # Allow explicit polarity override if specified in JSON
        explicit_pol = str(item.get("polarity") or "").strip().lower()
        if explicit_pol in ("question", "exclamation", "neutral"):
            bare_key = norm_key.rstrip("?!")
            if explicit_pol == "question":
                norm_key = bare_key + "?"
                polarity = "question"
            elif explicit_pol == "exclamation":
                norm_key = bare_key + "!"
                polarity = "exclamation"
            elif explicit_pol == "neutral":
                norm_key = bare_key
                polarity = "neutral"

        if section_name == "whole_utterances" and strict:
            tok_count = len(norm_key.split())
            if tok_count > 6 or len(norm_key) > 72:
                errors.append(
                    f"{section_name}[{idx}] ({raw_key!r}): exceeds <=6 tokens / <=72 chars cap"
                )
                continue

        if section_name == "shorthand_rewrites":
            bare = norm_key.rstrip("?!")
            if len(bare) < 2:
                errors.append(f"{section_name}[{idx}] ({raw_key!r}): Sec 2 key length < 2")
                continue
            if bare.isdigit():
                errors.append(
                    f"{section_name}[{idx}] ({raw_key!r}): bare numeric key banned in Sec 2 (use Sec 1)"
                )
                continue
            if bare in BANNED_SEC2_WORDS:
                errors.append(
                    f"{section_name}[{idx}] ({raw_key!r}): banned polysemous/homograph word in Sec 2"
                )
                continue
            if bare.isascii() and " " not in bare and bare in FORMAL_ASCII_STOPWORDS:
                errors.append(
                    f"{section_name}[{idx}] ({raw_key!r}): formal ASCII stopword banned in Sec 2"
                )
                continue
            if _SLASH_SEP_RE.search(primary) or _SLASH_SEP_RE.search(canon):
                if strict:
                    errors.append(
                        f"{section_name}[{idx}] ({raw_key!r}): slash alternative ' / ' banned in Sec 2"
                    )
                    continue
                primary = _clean_slash_canon(primary)
                canon = _clean_slash_canon(canon)
            if not canon:
                canon = primary

        flags = make_entry_flags(
            accent_fold_safe=accent_fold_safe,
            polarity=polarity,
            clause_opener_only=clause_opener_only,
            register=register,
        )
        entry = Vsl1EntryInput(
            key=norm_key,
            primary=primary,
            canon=canon,
            gloss=gloss,
            entry_flags=flags,
        )
        if norm_key in seen:
            existing = seen[norm_key]
            if existing.primary != entry.primary or existing.canon != entry.canon:
                errors.append(f"{section_name}[{idx}]: conflicting duplicate key {norm_key!r}")
            continue
        seen[norm_key] = entry
        out.append(entry)
    return out


def validate_negative_corpus(pack: Vsl1Pack, lang: str) -> list[str]:
    """Verify 0% false positives across the adversarial negative corpus."""
    violations: list[str] = []
    for sent_lang, sentence in NEGATIVE_CORPUS:
        if sent_lang != lang:
            continue
        hit = pack.lookup_utterance(sentence, section=1, lang=lang)
        if hit is not None:
            violations.append(
                f"[{lang}] Sec 1 FP on negative sentence {sentence!r} -> matched key {hit[0].key!r}"
            )
        rewritten, matches = pack.apply_shorthand_rewrites(sentence, lang=lang)
        if matches:
            keys = [m.key for m in matches]
            violations.append(
                f"[{lang}] Sec 2 FP on negative sentence {sentence!r} -> {rewritten!r} (keys={keys})"
            )
    return violations


def compile_source_dict(
    source: dict[str, Any],
    *,
    strict: bool = True,
    canonical_intents: frozenset[str] | None = None,
) -> tuple[bytes, Vsl1Pack, dict[str, Any]]:
    """Validate, compile, safety-gate, and round-trip verify a single language source dict."""
    errors: list[str] = []
    intents = (
        canonical_intents
        if canonical_intents is not None
        else _get_default_canonical_en_intents()
    )
    lang = str(source.get("lang") or "").strip().lower()
    language_name = str(source.get("language_name") or "").strip()
    sources_checked = source.get("sources_checked")

    if not lang or len(lang.encode("utf-8")) > 8:
        errors.append(f"Invalid lang code: {lang!r}")
    if not language_name:
        errors.append("Missing language_name")
    if not isinstance(sources_checked, list) or not sources_checked or not all(
        isinstance(s, str) and s.strip() for s in sources_checked
    ):
        errors.append("sources_checked must be a non-empty list of citations/URLs")

    for req_sec in ("whole_utterances", "shorthand_rewrites", "en_to_local"):
        if not isinstance(source.get(req_sec), list):
            errors.append(f"Missing or non-list section: {req_sec}")

    if errors:
        raise ValueError(f"[{lang or '?'}] Source schema errors:\n  - " + "\n  - ".join(errors))

    sec1 = _parse_section_entries(
        source["whole_utterances"],
        section_name="whole_utterances",
        key_lang=lang,
        strict=strict,
        errors=errors,
        canonical_intents=intents,
    )
    sec2 = _parse_section_entries(
        source["shorthand_rewrites"],
        section_name="shorthand_rewrites",
        key_lang=lang,
        strict=strict,
        errors=errors,
        canonical_intents=intents,
    )
    sec3 = _parse_section_entries(
        source["en_to_local"],
        section_name="en_to_local",
        key_lang="en",
        strict=strict,
        errors=errors,
        canonical_intents=intents,
    )
    if errors:
        raise ValueError(f"[{lang}] Entry validation errors:\n  - " + "\n  - ".join(errors))

    raw = encode_vsl1(lang, sec1, sec2, sec3)
    gz = _gzip_deterministic(raw)
    roundtrip_raw = gzip.decompress(gz)
    if roundtrip_raw != raw:
        raise RuntimeError(f"[{lang}] Gzip round-trip byte mismatch")

    pack = Vsl1Pack(roundtrip_raw)
    if pack.lang != lang:
        raise RuntimeError(f"[{lang}] Header lang mismatch: {pack.lang!r}")

    # Full binary-search round-trip verification for every record (including folded aliases).
    for sec_num in (1, 2, 3):
        for rec in pack.iter_section(sec_num):
            found = pack.lookup_exact(sec_num, rec.key)
            if found is None or found != rec:
                raise RuntimeError(f"[{lang}] Sec {sec_num} lookup round-trip failed for {rec.key!r}")

    fp_errors = validate_negative_corpus(pack, lang)
    if fp_errors:
        raise ValueError(f"[{lang}] Negative-corpus FP gate failed:\n  - " + "\n  - ".join(fp_errors))

    gz_sha = _sha256_bytes(gz)
    raw_sha = _sha256_bytes(raw)
    remote_path = f"{CDN_PREFIX}/{lang}/slang-{lang}-v1-{gz_sha[:8]}.vsl1.gz"
    meta = {
        "lang": lang,
        "language_name": language_name,
        "path": remote_path,
        "remote_path": remote_path,
        "raw_bytes": len(raw),
        "raw_sha256": raw_sha,
        "gzip_bytes": len(gz),
        "gzip_sha256": gz_sha,
        "sec1_count": pack.sec1_count,
        "sec2_count": pack.sec2_count,
        "sec3_count": pack.sec3_count,
        "payload_crc32": f"0x{pack.payload_crc32:08x}",
        "sources_checked": sources_checked,
    }
    return raw, pack, meta


def _build_norm_vectors() -> list[dict[str, Any]]:
    """Build >= 40 deterministic 6-stage normalization test vectors."""
    cases: list[tuple[str, str, str, str]] = [
        ("ws_trim", "en", "  hello  ", "hello"),
        ("ws_collapse", "en", "no   way\t\tbro", "no way bro"),
        ("ws_newlines", "en", "\nmy\nbad\r\n", "my bad"),
        ("emoji_single", "en", "no way 😂", "no way"),
        ("emoji_multi", "en", "for real 😂🔥💯", "for real"),
        ("emoji_zwj_family", "en", "so sweet 👨‍👩‍👧‍👦", "so sweet"),
        ("emoji_skin_tone", "en", "sounds good 👍🏽", "sounds good"),
        ("emoji_heart_vs16", "en", "love you ❤️", "love you"),
        ("emoji_keycap", "en", "number one 1️⃣", "number one"),
        ("emoji_only_preserved", "en", "😂", "😂"),
        ("laugh_haha", "en", "haha, no way", "no way"),
        ("laugh_hahaha_bang", "en", "hahaha! my bad", "my bad"),
        ("laugh_hehe", "en", "hehe. sounds good", "sounds good"),
        ("laugh_lol", "en", "lol no cap", "no cap"),
        ("laugh_lmao", "en", "lmao, for real?", "for real?"),
        ("laugh_jajaja", "es", "jajaja, ¿qué onda?", "¿qué onda?"),
        ("laugh_kkkk", "pt", "kkkk mano", "mano"),
        ("laugh_mdr", "fr", "mdr, t'es sérieux?", "t'es sérieux?"),
        ("laugh_www", "ja", "www まじで", "まじで"),
        ("laugh_ko_kk", "ko", "ㅋㅋ 진짜?", "진짜?"),
        ("laugh_ko_hh", "ko", "ㅎㅎ 고마워", "고마워"),
        ("laugh_th_555", "th", "555 จริงเหรอ", "จริงเหรอ"),
        ("laugh_ru_haha", "ru", "хаха, да ладно", "да ладно"),
        ("laugh_he_hhh", "he", "חחח באמת?", "באמת?"),
        ("laugh_ar_hhh", "ar", "ههه عن جد؟", "عن جد؟"),
        ("laugh_standalone_haha", "en", "haha", "haha"),
        ("laugh_standalone_lol", "en", "LOL", "LOL"),
        ("pol_question_ascii", "en", "for real?", "for real?"),
        ("pol_question_arabic", "ar", "عن جد؟", "عن جد؟"),
        ("pol_question_fullwidth", "zh", "真的吗？", "真的吗？"),
        ("pol_exclamation_ascii", "en", "no way!", "no way!"),
        ("pol_exclamation_fullwidth", "ja", "まじで！", "まじで！"),
        ("pol_ellipsis_ascii", "en", "okay...", "okay..."),
        ("pol_ellipsis_unicode", "en", "well…", "well…"),
        ("pol_period_neutral", "en", "my bad.", "my bad."),
        ("pol_spanish_inverted_q", "es", "¿qué onda?", "¿qué onda?"),
        ("pol_spanish_inverted_e", "es", "¡no mames!", "¡no mames!"),
        ("nfkc_fullwidth", "en", "ＮＯ　ＷＡＹ", "no way"),
        ("nfkc_ligature", "en", "ﬁne print", "fine print"),
        ("quotes_curly_apostrophe", "en", "what’s up?", "what's up?"),
        ("quotes_variants", "en", "‘donʼt’ “stop”", "'don't' \"stop\""),
        ("locale_tr_dotted_i", "tr", "İYİ GÜNLER", "iyi günler"),
        ("locale_tr_dotless_i", "tr", "IŞIK", "ışık"),
        ("locale_az_dotted_i", "az", "İSTANBUL", "istanbul"),
        ("locale_en_capital_i", "en", "I AM DOWN", "i am down"),
        ("script_ar_tashkeel", "ar", "مَرْحَبًا", "مرحبا"),
        ("script_ar_alef_tatweel", "ar", "أإآـــلى", "ااالي"),
        ("script_el_final_sigma", "el", "γεια σας", "γεια σασ"),
        ("script_he_niqqud", "he", "שָׁלוֹם", "שלום"),
        ("elongation_noooo", "en", "noooo!", "noooo!"),
        ("elongation_soooo", "en", "soooo good", "soooo good"),
        ("elongation_goooood", "en", "goooood", "goooood"),
        ("accent_es_que_onda", "es", "Qué onda", "qué onda"),
        ("reattach_cap_es_en", "es", "  Haha, ¿Qué onda? 😂  ", "  Haha, What's up? 😂  "),
    ]

    vectors: list[dict[str, Any]] = []
    for vid, lang, inp, target_sample in cases:
        env = normalize_for_lookup(inp, lang)
        reattached = None
        if vid == "reattach_cap_es_en":
            reattached = reattach_envelope(env, "what's up?", target_lang="en")
        else:
            reattached = reattach_envelope(env, env.core_norm, target_lang=lang)
        vectors.append(
            {
                "id": vid,
                "lang": lang,
                "input": inp,
                "leading_ws": env.leading_ws,
                "trailing_ws": env.trailing_ws,
                "leading_laughter": env.leading_laughter,
                "leading_punct": env.leading_punct,
                "core_raw": env.core_raw,
                "core_norm": env.core_norm,
                "core_accent_folded": fold_accents(env.core_norm),
                "elongation_candidates": elongation_candidates(env.core_norm),
                "trailing_punct": env.trailing_punct,
                "trailing_emoji": env.trailing_emoji,
                "polarity": env.polarity,
                "was_capitalized": env.was_capitalized,
                "fnv1a_64_core_hex": f"0x{fnv1a_64_str(env.core_norm):016x}",
                "sample_reattached": reattached if vid == "reattach_cap_es_en" else None,
                "target_note": target_sample,
            }
        )
    return vectors


def generate_golden_vectors_file(vectors_out: Path) -> dict[str, Any]:
    """Generate `qa/protocol/slang-norm-vectors-v1.json` with golden ES+FR VSL1 packs."""
    mini_es_src = {
        "lang": "es",
        "language_name": "Spanish (golden test fixture)",
        "sources_checked": ["https://www.rae.es/", "vipi-golden-fixture-v1"],
        "whole_utterances": [
            {"key": "no mames", "primary": "no way", "canon": "no puede ser", "gloss": "disbelief", "register": "slang", "accent_fold_safe": True},
            {"key": "no", "primary": "no", "canon": "no", "register": "casual"},
            {"key": "qué onda", "primary": "what's up", "canon": "cómo estás", "gloss": "lit. what wave", "register": "slang", "accent_fold_safe": True},
            {"key": "qué onda?", "primary": "what's up?", "canon": "¿cómo estás?", "gloss": "lit. what wave?", "register": "slang", "accent_fold_safe": True},
            {"key": "en serio", "primary": "for real", "canon": "en serio", "register": "casual"},
            {"key": "en serio?", "primary": "for real?", "canon": "¿en serio?", "register": "casual"},
            {"key": "en serio!", "primary": "no cap", "canon": "hablo en serio", "register": "slang"},
            {"key": "está", "primary": "it is", "canon": "está", "register": "casual", "accent_fold_safe": False},
        ],
        "shorthand_rewrites": [
            {"key": "ntp", "primary": "no te preocupes", "canon": "no te preocupes", "register": "internet"},
            {"key": "tkm", "primary": "te quiero mucho", "canon": "te quiero mucho", "register": "internet"},
        ],
        "en_to_local": [
            {"key": "my bad", "primary": "mala mía", "register": "casual"},
            {"key": "sounds good", "primary": "me parece bien", "register": "casual"},
            {"key": "no way", "primary": "no puede ser", "register": "casual"},
            {"key": "for real?", "primary": "¿en serio?", "register": "slang"},
        ],
    }
    mini_fr_src = {
        "lang": "fr",
        "language_name": "French (golden test fixture)",
        "sources_checked": ["https://www.larousse.fr/", "vipi-golden-fixture-v1"],
        "whole_utterances": [
            {"key": "c'est pas vrai", "primary": "no way", "canon": "ce n'est pas vrai", "register": "casual", "accent_fold_safe": True},
        ],
        "shorthand_rewrites": [
            {"key": "tkt", "primary": "ne t'inquiète pas", "canon": "ne t'inquiète pas", "register": "internet"},
            {"key": "mdr", "primary": "mort de rire", "canon": "mort de rire", "register": "internet"},
        ],
        "en_to_local": [
            {"key": "no way", "primary": "pas question", "register": "casual"},
            {"key": "my bad", "primary": "ma faute", "register": "casual"},
            {"key": "sounds good", "primary": "ça me va", "register": "casual"},
        ],
    }

    es_raw, es_pack, es_meta = compile_source_dict(mini_es_src, strict=True)
    fr_raw, fr_pack, fr_meta = compile_source_dict(mini_fr_src, strict=True)

    # Sanity-assert expected lookups before writing golden vectors.
    es_s1_case = es_pack.lookup_utterance("haha, ¿qué onda? 😂", section=1, lang="es")
    assert es_s1_case is not None
    assert reattach_envelope(es_s1_case[1], es_s1_case[0].primary, target_lang="en") == "haha, what's up? 😂"
    assert es_pack.lookup_utterance("esta", section=1, lang="es") is None

    fnv_vectors = [
        {"input": s, "fnv1a_64_hex": f"0x{fnv1a_64_str(s):016x}"}
        for s in ["", "no way", "ntp", "qué onda", "ㅇㅈ", "yyds", "for real?"]
    ]

    pipeline_cases: list[dict[str, Any]] = [
        {"id": "es_en_direct", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "no mames", "expected": "no way"},
        {"id": "es_en_envelope_laughter_emoji", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "haha, ¿qué onda? 😂", "expected": "haha, what's up? 😂"},
        {"id": "es_en_accent_fold_safe", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "que onda", "expected": "what's up"},
        {"id": "es_en_capitalized_excl", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "No mames!", "expected": "No way!"},
        {"id": "es_en_polarity_question", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "en serio?", "expected": "for real?"},
        {"id": "es_en_polarity_neutral", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "en serio", "expected": "for real"},
        {"id": "es_en_polarity_excl", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "en serio!", "expected": "no cap!"},
        {"id": "es_en_elongation_noooo", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "noooo", "expected": "no"},
        {"id": "es_en_accent_non_collision", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "esta", "expected": None},
        {"id": "es_en_fr_two_hop", "kind": "two_hop_sec1_sec3", "source_lang": "es", "target_lang": "fr", "input": "no mames", "expected": "pas question"},
        {"id": "en_es_sec3_direct", "kind": "sec3_direct", "source_lang": "en", "target_lang": "es", "input": "My bad", "expected": "Mala mía"},
        {"id": "en_es_sec3_sounds_good", "kind": "sec3_direct", "source_lang": "en", "target_lang": "es", "input": "sounds good", "expected": "me parece bien"},
        {"id": "es_sec2_ntp", "kind": "sec2_rewrite", "source_lang": "es", "target_lang": "es", "input": "ntp, nos vemos mañana", "expected": "no te preocupes, nos vemos mañana"},
        {"id": "es_sec2_tkm_cap", "kind": "sec2_rewrite", "source_lang": "es", "target_lang": "es", "input": "Tkm", "expected": "Te quiero mucho"},
        {"id": "fr_sec2_tkt", "kind": "sec2_rewrite", "source_lang": "fr", "target_lang": "fr", "input": "tkt, j'arrive", "expected": "ne t'inquiète pas, j'arrive"},
        {"id": "fr_sec2_tkt_sentence_end", "kind": "sec2_rewrite", "source_lang": "fr", "target_lang": "fr", "input": "tkt. j'arrive", "expected": "ne t'inquiète pas. j'arrive"},
        {"id": "fr_sec2_mdr", "kind": "sec2_rewrite", "source_lang": "fr", "target_lang": "fr", "input": "mdr c'est faux", "expected": "mort de rire c'est faux"},
        {"id": "es_sec2_url_ntp_passthrough", "kind": "sec2_rewrite", "source_lang": "es", "target_lang": "es", "input": "Revisa pool.ntp.org por favor", "expected": None},
        {"id": "fr_sec2_url_mdr_passthrough", "kind": "sec2_rewrite", "source_lang": "fr", "target_lang": "fr", "input": "Regarde www.mdr.de merci", "expected": None},
        {"id": "fr_sec2_email_tkt_passthrough", "kind": "sec2_rewrite", "source_lang": "fr", "target_lang": "fr", "input": "Écris à info@tkt.fr merci", "expected": None},
        {"id": "neg_es_mi_padre", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "mi padre llegó", "expected": None},
        {"id": "neg_es_cuanto_vale", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "¿cuánto vale esto?", "expected": None},
        {"id": "neg_es_paciente_grave", "kind": "sec1_direct", "source_lang": "es", "target_lang": "en", "input": "el paciente está grave", "expected": None},
    ]

    doc: dict[str, Any] = {
        "schema": VECTORS_SCHEMA,
        "version": 1,
        "vsl1_spec": {
            "endian": "little",
            "header_bytes": 64,
            "record_bytes": 36,
            "header_struct": "<4sHH8sIIIIIIIII12s",
            "record_struct": "<QIHHIHHIIHH",
            "crc_range": "data[64:]",
            "flags": {
                "ACCENT_FOLD_SAFE": FLAG_ACCENT_FOLD_SAFE,
                "POLARITY_QUESTION": 1 << 1,
                "POLARITY_EXCLAMATION": 1 << 2,
                "CLAUSE_OPENER_ONLY": 1 << 3,
                "REGISTER_SHIFT": 4,
                "IS_FOLDED_ALIAS": FLAG_IS_FOLDED_ALIAS,
            },
            "fnv1a_64_offset": "0xcbf29ce484222325",
            "fnv1a_64_prime": "0x00000100000001b3",
        },
        "fnv1a_64_vectors": fnv_vectors,
        "normalization_vectors": _build_norm_vectors(),
        "packs": {
            "es": {
                "lang": "es",
                "base64": base64.b64encode(es_raw).decode("ascii"),
                "raw_bytes": len(es_raw),
                "raw_sha256": es_meta["raw_sha256"],
                "payload_crc32": es_meta["payload_crc32"],
                "sec1_count": es_pack.sec1_count,
                "sec2_count": es_pack.sec2_count,
                "sec3_count": es_pack.sec3_count,
            },
            "fr": {
                "lang": "fr",
                "base64": base64.b64encode(fr_raw).decode("ascii"),
                "raw_bytes": len(fr_raw),
                "raw_sha256": fr_meta["raw_sha256"],
                "payload_crc32": fr_meta["payload_crc32"],
                "sec1_count": fr_pack.sec1_count,
                "sec2_count": fr_pack.sec2_count,
                "sec3_count": fr_pack.sec3_count,
            },
        },
        "pipeline_cases": pipeline_cases,
    }
    vectors_out.parent.mkdir(parents=True, exist_ok=True)
    vectors_out.write_text(json.dumps(doc, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return doc


def main() -> int:
    parser = argparse.ArgumentParser(description="Build & verify VSL1 slang/idiom binary packs.")
    parser.add_argument("--sources-dir", type=Path, default=DEFAULT_SOURCES_DIR)
    parser.add_argument("--out-dir", type=Path, default=DEFAULT_OUT_DIR)
    parser.add_argument("--catalog-out", type=Path, default=DEFAULT_CATALOG_OUT)
    parser.add_argument("--vectors-out", type=Path, default=DEFAULT_VECTORS_OUT)
    parser.add_argument("--langs", default="all", help="Comma-separated language codes or 'all'.")
    parser.add_argument("--strict", action="store_true", help="Enforce strict Sec 1 length/token caps.")
    parser.add_argument("--vectors-only", action="store_true", help="Only regenerate qa/protocol golden vectors.")
    args = parser.parse_args()

    vectors = generate_golden_vectors_file(args.vectors_out)
    print(
        f"[vectors] wrote {len(vectors['normalization_vectors'])} norm vectors & "
        f"{len(vectors['pipeline_cases'])} pipeline cases -> {args.vectors_out}",
        flush=True,
    )
    if args.vectors_only:
        return 0

    if not args.sources_dir.is_dir():
        print(f"[error] sources dir not found: {args.sources_dir}", file=sys.stderr)
        return 2

    if args.langs.strip().lower() == "all":
        source_files = sorted(args.sources_dir.glob("*.json"))
    else:
        wanted = [code.strip().lower() for code in args.langs.split(",") if code.strip()]
        source_files = [args.sources_dir / f"{code}.json" for code in wanted]

    if not source_files:
        print(f"[error] no source JSON files found in {args.sources_dir}", file=sys.stderr)
        return 2

    args.out_dir.mkdir(parents=True, exist_ok=True)
    packs_meta: list[dict[str, Any]] = []
    for path in source_files:
        if not path.is_file():
            raise FileNotFoundError(f"Missing slang source file: {path}")
        src = json.loads(path.read_text(encoding="utf-8"))
        raw, _pack, meta = compile_source_dict(src, strict=args.strict)
        gz = _gzip_deterministic(raw)
        lang = meta["lang"]
        (args.out_dir / f"slang-{lang}-v1.vsl1").write_bytes(raw)
        (args.out_dir / f"slang-{lang}-v1.vsl1.gz").write_bytes(gz)
        packs_meta.append(meta)
        print(
            f"[build] {lang}: sec1={meta['sec1_count']} sec2={meta['sec2_count']} "
            f"sec3={meta['sec3_count']} raw={meta['raw_bytes']}B gz={meta['gzip_bytes']}B",
            flush=True,
        )

    packs_meta.sort(key=lambda m: m["lang"])
    catalog = {
        "schema": CATALOG_SCHEMA,
        "generated_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "pack_count": len(packs_meta),
        "total_gzip_bytes": sum(m["gzip_bytes"] for m in packs_meta),
        "total_raw_bytes": sum(m["raw_bytes"] for m in packs_meta),
        "packs": packs_meta,
    }
    args.catalog_out.parent.mkdir(parents=True, exist_ok=True)
    args.catalog_out.write_text(json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[catalog] wrote {catalog['pack_count']} packs -> {args.catalog_out}", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
