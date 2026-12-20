#!/usr/bin/env python3
"""Build offline MSA vocalization lexicon (data/readings/arabic-vocalized.tsv.gz).

Sources (zero GPL/LGPL):
- Camel Morph MSA v1.0 (CC BY 4.0, NYU Abu Dhabi, LREC-COLING 2024)
- HermitDave FrequencyWords 2018 ar_50k.txt (MIT License)
"""

from __future__ import annotations

import argparse
import gzip
import hashlib
import io
import json
import re
from pathlib import Path

HARAKAT_RE = re.compile(r"[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u0640#]")
ARABIC_WORD_RE = re.compile(r"^[\u0621-\u064A\u0671\u064B-\u065F\u0670\u0640]+$")
SUN_LETTERS = frozenset("تثدذرزسشصضطظلن")
FATHA = "\u064e"
DAMMA = "\u064f"
KASRA = "\u0650"
SHADDA = "\u0651"
SUKUN = "\u0652"
FATHATAN = "\u064b"
DAMMATAN = "\u064c"
KASRATAN = "\u064d"
DAGGER_ALEF = "\u0670"
TRAILING_CASE_MARKS = frozenset((FATHA, DAMMA, KASRA, DAMMATAN, KASRATAN))

# Unambiguous everyday conversational MSA forms where Penn Arabic Treebank
# newswire priors (used in ALMOR logprobs) favor rare/literary parses over
# standard conversational MSA (e.g., أَنَّا "that we" over أَنَا "I", or
# مُرَحِّبًا "welcoming" over مَرْحَبًا "hello!").
CURATED_MSA_FORMS: dict[str, str] = {
    "أنا": "أَنَا",
    "انا": "أَنَا",
    "أنت": "أَنْتَ",
    "انت": "أَنْتَ",
    "هو": "هُوَ",
    "هي": "هِيَ",
    "نحن": "نَحْنُ",
    "أن": "أَنْ",
    "ان": "أَنْ",
    "إن": "إِنَّ",
    "فى": "فِي",
    "الى": "إِلَى",
    "إلى": "إِلَى",
    "على": "عَلَى",
    "علي": "عَلِيّ",
    "لكن": "لَٰكِنْ",
    "الآن": "الْآنَ",
    "الان": "الْآنَ",
    "مع": "مَعَ",
    "بعد": "بَعْدَ",
    "قبل": "قَبْلَ",
    "عند": "عِنْدَ",
    "بين": "بَيْنَ",
    "فوق": "فَوْقَ",
    "تحت": "تَحْتَ",
    "خلف": "خَلْفَ",
    "أمام": "أَمَامَ",
    "حول": "حَوْلَ",
    "خلال": "خِلَالَ",
    "أجل": "أَجَلْ",
    "نعم": "نَعَمْ",
    "لا": "لَا",
    "من": "مِنْ",
    "كيف": "كَيْفَ",
    "حالك": "حَالُك",
    "أين": "أَيْنَ",
    "اين": "أَيْنَ",
    "مرحبا": "مَرْحَبًا",
    "شكرا": "شُكْرًا",
    "جزيلا": "جَزِيلًا",
    "غدا": "غَدًا",
    "صباحا": "صَبَاحًا",
    "مساء": "مَسَاء",
    "حسنا": "حَسَنًا",
    "أهلا": "أَهْلًا",
    "اهلا": "أَهْلًا",
    "وسهلا": "وَسَهْلًا",
    "سهلا": "سَهْلًا",
    "أيضا": "أَيْضًا",
    "ايضا": "أَيْضًا",
    "طبعا": "طَبْعًا",
    "جدا": "جِدًّا",
    "أبدا": "أَبَدًا",
    "ابدا": "أَبَدًا",
    "دائما": "دَائِمًا",
    "أحيانا": "أَحْيَانًا",
    "احيانا": "أَحْيَانًا",
    "أخيرا": "أَخِيرًا",
    "اخيرا": "أَخِيرًا",
    "قليلا": "قَلِيلًا",
    "كثيرا": "كَثِيرًا",
    "تقريبا": "تَقْرِيبًا",
    "فورا": "فَوْرًا",
    "سريعا": "سَرِيعًا",
    "معا": "مَعًا",
    "حقا": "حَقًّا",
    "تماما": "تَمَامًا",
    "مباشرة": "مُبَاشَرَةً",
    "عادة": "عَادَةً",
    "بصراحة": "بِصَرَاحَة",
    "محطة": "مَحَطَّة",
    "القطار": "الْقِطَار",
    "الجديدة": "الْجَدِيدَة",
    "قهوة": "قَهْوَة",
    "القهوة": "الْقَهْوَة",
    "بالقهوة": "بِالْقَهْوَة",
    "الماء": "الْمَاء",
    "الخبز": "الْخُبْز",
    "والخبز": "وَالْخُبْز",
    "السلام": "السَّلَام",
    "عليكم": "عَلَيْكُمْ",
    "أريد": "أُرِيد",
    "اريد": "أُرِيد",
    "نذهب": "نَذْهَب",
    "أعرف": "أَعْرِف",
    "اعرف": "أَعْرِف",
    "يومك": "يَوْمُك",
    "جيدة": "جَيِّدَة",
    "بيتي": "بَيْتِي",
    "سيارة": "سَيَّارَة",
    "بالسيارة": "بِالسَّيَّارَة",
    "للعمل": "لِلْعَمَل",
    "العمل": "الْعَمَل",
    "فضلك": "فَضْلِك",
    "آسف": "آسِف",
    "اسف": "آسِف",
    "ممتاز": "مُمْتَاز",
    "رائع": "رَائِع",
    "صديقي": "صَدِيقِي",
    "ذاهب": "ذَاهِب",
    "عربي": "عَرَبِيّ",
    "الله": "اللّٰه",
    "والله": "وَاللّٰه",
    "بالله": "بِاللّٰه",
    "لله": "لِلّٰه",
    "الساعة": "السَّاعَة",
    "قابلني": "قَابِلْنِي",
    "الشمس": "الشَّمْس",
    "النهر": "النَّهْر",
    "صباح": "صَبَاح",
    "الخير": "الْخَيْر",
}


def strip_diac(word: str) -> str:
    return HARAKAT_RE.sub("", word).replace("ٱ", "ا")


def norm_almor(word: str) -> str:
    return strip_diac(word).translate(
        str.maketrans({"أ": "ا", "إ": "ا", "آ": "ا", "ى": "ي", "ة": "ه"})
    )


def parse_feats(raw: str) -> dict[str, str]:
    result: dict[str, str] = {}
    for token in raw.split(" "):
        if ":" in token:
            k, v = token.split(":", 1)
            result[k] = v
    return result


def load_camel_db(db_path: Path):
    prefixes: dict[str, list[tuple[str, str, str, str, str, str]]] = {}
    stems: dict[str, list[tuple[str, str, str, str, float, str, str]]] = {}
    suffixes: dict[str, list[tuple[str, str, str, str, str, str, str, str]]] = {}
    ab: set[tuple[str, str]] = set()
    bc: set[tuple[str, str]] = set()
    ac: set[tuple[str, str]] = set()

    section: str | None = None
    with db_path.open("r", encoding="utf-8") as handle:
        for line in handle:
            s = line.rstrip("\n")
            if not s:
                continue
            if s.startswith("###"):
                section = s
                continue
            if section == "###PREFIXES###":
                surf, cat, feats = s.split("\t")
                fd = parse_feats(feats)
                prefixes.setdefault(surf, []).append(
                    (
                        cat,
                        fd.get("diac", ""),
                        fd.get("prc0", "0"),
                        fd.get("prc1", "0"),
                        fd.get("prc2", "0"),
                        fd.get("prc3", "0"),
                    )
                )
            elif section == "###SUFFIXES###":
                surf, cat, feats = s.split("\t")
                fd = parse_feats(feats)
                suffixes.setdefault(surf, []).append(
                    (
                        cat,
                        fd.get("diac", ""),
                        fd.get("cas", "na"),
                        fd.get("enc0", "0"),
                        fd.get("num", "na"),
                        fd.get("gen", "na"),
                        fd.get("bw", ""),
                        fd.get("mod", "na"),
                    )
                )
            elif section == "###STEMS###":
                surf, cat, feats = s.split("\t")
                if surf == "NOAN":
                    continue
                fd = parse_feats(feats)
                lp = float(fd.get("pos_lex_logprob", fd.get("lex_logprob", "-99.0")))
                stems.setdefault(surf, []).append(
                    (
                        cat,
                        fd.get("diac", ""),
                        fd.get("pos", ""),
                        fd.get("vox", "na"),
                        lp,
                        fd.get("asp", "na"),
                        fd.get("num", "na"),
                    )
                )
            elif section == "###TABLE AB###":
                a, b = s.split(" ")
                ab.add((a, b))
            elif section == "###TABLE BC###":
                b, c = s.split(" ")
                bc.add((b, c))
            elif section == "###TABLE AC###":
                a, c = s.split(" ")
                ac.add((a, c))
    return prefixes, stems, suffixes, ab, bc, ac


def ortho_penalty(surface_clean: str, cand_clean: str) -> float:
    if len(surface_clean) != len(cand_clean):
        return 10.0
    pen = 0.0
    for idx, (sc, cc) in enumerate(zip(surface_clean, cand_clean)):
        if sc == cc:
            continue
        if sc in ("أ", "إ", "آ"):
            pen += 6.0
        elif sc == "ة":
            pen += 8.0
        elif sc == "ه" and cc == "ة":
            pen += 4.0
        elif sc == "ى":
            pen += 6.0
        elif sc == "ي" and cc == "ى":
            pen += 5.0
        elif sc == "ا" and cc in ("أ", "إ", "آ"):
            pen += 1.5 if idx == 0 else 5.5
        else:
            pen += 6.0
    return pen


def normalize_tanween_alef(text: str) -> str:
    """Canonicalize trailing fathatan + alef as `ًا` (e.g. `غَدًا`, `شُكْرًا`)."""
    if text.endswith("ا" + FATHATAN):
        base = text[:-2]
        if base.endswith(FATHA):
            base = base[:-1]
        return base + FATHATAN + "ا"
    return text


def format_definite_prefix(p_diac: str, st_diac: str, prc0: str) -> tuple[str, str]:
    """Normalize ALMOR `ٱل#` / `لِل#` definite article with canonical sukun or sun shadda."""
    clean_p = p_diac.replace("#", "").replace("ٱ", "ا")
    clean_st = st_diac.replace("#", "").replace("ٱ", "ا")
    if prc0 != "Al_det" or not clean_st:
        return clean_p, clean_st
    first_letter = clean_st[0]
    if first_letter in SUN_LETTERS:
        if len(clean_st) == 1 or clean_st[1] != SHADDA:
            clean_st = first_letter + SHADDA + clean_st[1:]
    else:
        if clean_p.endswith("ل") and not clean_p.endswith("ل" + SUKUN):
            clean_p = clean_p + SUKUN
    return clean_p, clean_st


def apply_pausal_msa(
    p_diac: str,
    st_diac: str,
    su_diac: str,
    prc0: str,
    su_bw: str,
    enc0: str,
) -> str:
    p_norm, st_norm = format_definite_prefix(p_diac, st_diac, prc0)
    su_norm = su_diac.replace("#", "").replace("ٱ", "ا")

    # Strip grammatical case vowels & non-adverbial case tanween on nouns/adjectives,
    # and mood vowels on imperfective verbs, while preserving genuine `-an` (`اً`) adverbs.
    has_alef_tanween = su_norm.endswith("ا" + FATHATAN) or su_norm.endswith(
        FATHATAN + "ا"
    )
    if (
        "CASE_" in su_bw
        and enc0 == "0"
        and not has_alef_tanween
        and ("NSUFF_" not in su_bw or "NSUFF_FEM_SG" in su_bw)
    ):
        while su_norm and (
            su_norm[-1] in TRAILING_CASE_MARKS or su_norm[-1] == FATHATAN
        ):
            su_norm = su_norm[:-1]
    elif "IVSUFF_MOOD:" in su_bw and enc0 == "0":
        while su_norm and su_norm[-1] in (FATHA, DAMMA, KASRA, SUKUN):
            su_norm = su_norm[:-1]
    elif (
        enc0 in ("2ms_poss", "2fs_poss")
        and su_norm.endswith(("كَ", "كِ"))
        and "POSS_PRON_2" in su_bw
    ):
        su_norm = su_norm[:-1]

    combined = p_norm + st_norm + su_norm
    combined = normalize_tanween_alef(combined)
    # Normalize initial hamzat-wasl kasra (Form VII-X verbs/masdars) to regular alef + kasra.
    return combined.replace("ٱ", "ا")


def best_analysis(word: str, prefixes, stems, suffixes, ab, bc, ac) -> str | None:
    sc = strip_diac(word)
    nw = norm_almor(word)
    length = len(nw)
    best: tuple[float, str, str, str, str, str, str] | None = None

    for i in range(0, min(length, 6) + 1):
        p_list = prefixes.get(nw[:i])
        if not p_list:
            continue
        for j in range(max(i + 1, length - 7), length + 1):
            st_list = stems.get(nw[i:j])
            if not st_list:
                continue
            su_list = suffixes.get(nw[j:])
            if not su_list:
                continue
            for p_cat, p_diac, prc0, prc1, _prc2, prc3 in p_list:
                for st_cat, st_diac, pos, vox, lp, asp, st_num in st_list:
                    if (p_cat, st_cat) not in ab:
                        continue
                    for (
                        su_cat,
                        su_diac,
                        cas,
                        enc0,
                        su_num,
                        su_gen,
                        su_bw,
                        su_mod,
                    ) in su_list:
                        if (st_cat, su_cat) not in bc or (p_cat, su_cat) not in ac:
                            continue
                        raw_diac = (p_diac + st_diac + su_diac).replace("#", "")
                        cc = strip_diac(raw_diac)
                        score = lp - ortho_penalty(sc, cc)
                        if vox == "p":
                            score -= 5.0
                        if prc3 != "0":
                            score -= 8.0
                        if prc1 in ("la_emph", "la_rc", "wa_prep"):
                            score -= 2.5
                        if asp == "c":
                            score -= 3.5
                        if su_mod == "e":
                            score -= 4.5
                        if st_num == "d" or su_num == "d" or "DU" in su_bw:
                            score -= 4.5
                        if "3FP" in su_bw or "2FP" in su_bw or "fp" in enc0:
                            score -= 4.0
                        if "2FS" in su_bw or "2fs" in enc0:
                            score -= 0.5
                        if pos == "abbrev":
                            score -= 6.0
                        elif pos == "noun_prop":
                            score -= 2.0
                        if prc0 == "Al_det":
                            score += 1.5
                        if enc0 == "0":
                            score += 0.4
                        elif su_gen == "f":
                            score -= 0.3
                        if cas == "n":
                            score += 0.1
                        elif cas == "a" and raw_diac.endswith("ا" + FATHATAN):
                            score += 0.25
                        if prc1 != "0" and prc0 == "0":
                            score -= 0.3
                        if best is None or score > best[0]:
                            best = (score, p_diac, st_diac, su_diac, prc0, su_bw, enc0)

    if best is None:
        return None
    _, p_diac, st_diac, su_diac, prc0, su_bw, enc0 = best
    return apply_pausal_msa(p_diac, st_diac, su_diac, prc0, su_bw, enc0)


def build_lexicon(
    camel_db: Path,
    freq_file: Path,
    output_path: Path,
    provenance_path: Path,
    limit: int,
) -> dict[str, object]:
    prefixes, stems, suffixes, ab, bc, ac = load_camel_db(camel_db)

    seen: dict[str, str] = {}
    ordered_entries: list[tuple[str, str]] = []

    with freq_file.open("r", encoding="utf-8") as handle:
        for line in handle:
            if len(ordered_entries) >= limit:
                break
            parts = line.strip().split()
            if not parts:
                continue
            raw_word = parts[0]
            if not ARABIC_WORD_RE.match(raw_word):
                continue
            key = strip_diac(raw_word)
            if not key or key in seen:
                continue
            if key in CURATED_MSA_FORMS:
                vocalized = CURATED_MSA_FORMS[key]
            else:
                vocalized = best_analysis(key, prefixes, stems, suffixes, ab, bc, ac)
            if not vocalized:
                continue
            seen[key] = vocalized
            ordered_entries.append((key, vocalized))

    # Ensure every curated everyday conversational MSA word is included.
    for key, vocalized in CURATED_MSA_FORMS.items():
        if key not in seen:
            seen[key] = vocalized
            ordered_entries.append((key, vocalized))

    tsv_bytes = ("\n".join(f"{k}\t{v}" for k, v in ordered_entries) + "\n").encode(
        "utf-8"
    )
    buf = io.BytesIO()
    with gzip.GzipFile(
        filename="", mode="wb", fileobj=buf, compresslevel=9, mtime=0
    ) as gz:
        gz.write(tsv_bytes)
    gz_bytes = buf.getvalue()

    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_bytes(gz_bytes)
    sha256 = hashlib.sha256(gz_bytes).hexdigest()

    provenance = {
        "schema": "vipi-reading-data-provenance-1",
        "language": "ar",
        "policy": "ar-readings-2",
        "runtime_data": output_path.name,
        "entries": len(ordered_entries),
        "bytes": len(gz_bytes),
        "uncompressed_bytes": len(tsv_bytes),
        "sha256": sha256,
        "source_export": "scripts/build-arabic-reading-lexicon.py",
        "license": "CC BY 4.0 + MIT",
        "upstreams": [
            {
                "name": "Camel Morph MSA v1.0",
                "license": "CC BY 4.0",
                "attribution": "Camel Morph MSA v1.0 © 2024 by New York University Abu Dhabi is licensed under CC BY 4.0 (LREC-COLING 2024).",
                "url": "https://github.com/CAMeL-Lab/camel_morph",
            },
            {
                "name": "HermitDave FrequencyWords 2018 (ar_50k.txt)",
                "license": "MIT",
                "attribution": "Copyright (c) 2016 Hermit Dave (MIT License).",
                "url": "https://github.com/hermitdave/FrequencyWords",
            },
        ],
        "reproduce": (
            "python3 scripts/build-arabic-reading-lexicon.py "
            "--camel-db <path/to/camel_morph_msa_v1.0.db> "
            "--freq-file <path/to/ar_50k.txt>"
        ),
        "semantics": (
            "Frequency-ordered pausal Modern Standard Arabic (MSA) vocalization lexicon "
            "built from Camel Morph MSA v1.0 (CC BY 4.0) and FrequencyWords ar_50k (MIT) "
            "with curated conversational MSA overrides. Preserves lexical tanween adverbs "
            "and canonical sun/moon definite-article tashkeel; zero GPL/LGPL sources."
        ),
    }
    provenance_path.write_text(
        json.dumps(provenance, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return provenance


def main() -> None:
    root = Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--camel-db", type=Path, required=True)
    parser.add_argument("--freq-file", type=Path, required=True)
    parser.add_argument(
        "--output",
        type=Path,
        default=root / "data/readings/arabic-vocalized.tsv.gz",
    )
    parser.add_argument(
        "--provenance",
        type=Path,
        default=root / "data/readings/arabic-vocalized.provenance.json",
    )
    parser.add_argument("--limit", type=int, default=24000)
    args = parser.parse_args()
    result = build_lexicon(
        args.camel_db, args.freq_file, args.output, args.provenance, args.limit
    )
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
