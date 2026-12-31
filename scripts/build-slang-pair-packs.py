#!/usr/bin/env python3
"""Compile, QA-gate, round-trip verify, and catalog VSL2 bidirectional direct-pair packs.

Also generates the cross-platform golden vector suite at
`qa/protocol/slang-pair-vectors-v2.json` asserted by Python, Kotlin `:core`, and Swift `VipiCore`.
"""

from __future__ import annotations

import argparse
import base64
from datetime import datetime, timezone
import gzip
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import re
import sys
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.slang_lang_profiles import PROFILES, SCRIPT_CHAR_REGEX  # noqa: E402
from scripts.slang_normalizer import (  # noqa: E402
    FLAG_ACCENT_FOLD_SAFE,
    FLAG_IS_FOLDED_ALIAS,
    normalize_for_lookup,
    reattach_envelope,
)
from scripts.slang_pair_codec import (  # noqa: E402
    FLAG_DIRECT_REFINED,
    FLAG_IS_CULTURAL_IDIOM,
    PACK_FLAG_DIRECT_REFINED,
    VSL2_HEADER_SIZE,
    VSL2_RECORD_SIZE,
    VSL2_REGISTER_NAME_TO_CODE,
    Vsl2EntryInput,
    Vsl2PairPack,
    canonical_pair_langs,
    encode_vsl2,
    make_vsl2_entry_flags,
)

PAIR_CATALOG_SCHEMA = "vipi-slang-pair-cdn-catalog-2"
PAIR_OVERLAY_SCHEMA = "vipi-slang-pair-overlay-2"
PAIR_VECTORS_SCHEMA = "vipi-slang-pair-vectors-2"
PAIR_CDN_PREFIX = "pairs"
MAX_RAW_PAIR_BYTES = 1_572_864  # Strict < 1.5 MiB raw cap (covers dual 3-byte Indic scripts; typical < 900 KB)

DEFAULT_SOURCES_DIR = ROOT / "data/slang/sources"
DEFAULT_CANONICAL_EN = ROOT / "data/slang/canonical_en_phrases_5000_v2.json"
DEFAULT_OVERLAYS_DIR = ROOT / "data/slang/pair_overlays"
DEFAULT_CATALOG_OUT = ROOT / "data/slang/pairs-catalog-v2.json"
DEFAULT_VECTORS_OUT = ROOT / "qa/protocol/slang-pair-vectors-v2.json"

# Canonical Milestone 1 flagship Tier-1 bidirectional pairs (30 pairs = 60 ordered directions).
FLAGSHIP_TIER1_PAIRS: tuple[tuple[str, str, str], ...] = (
    # East Asian (3)
    ("ja", "ko", "east_asian"),
    ("ja", "zh", "east_asian"),
    ("ko", "zh", "east_asian"),
    # South Asian (8)
    ("hi", "ta", "south_asian"),
    ("ml", "ta", "south_asian"),
    ("ta", "te", "south_asian"),
    ("kn", "ta", "south_asian"),
    ("hi", "ur", "south_asian"),
    ("bn", "hi", "south_asian"),
    ("hi", "mr", "south_asian"),
    ("gu", "hi", "south_asian"),
    # Romance (6)
    ("es", "pt", "romance"),
    ("es", "fr", "romance"),
    ("es", "it", "romance"),
    ("fr", "it", "romance"),
    ("fr", "pt", "romance"),
    ("ca", "es", "romance"),
    # Middle East / SE Asia (7)
    ("ar", "tr", "me_se_asia"),
    ("ar", "fa", "me_se_asia"),
    ("ar", "ur", "me_se_asia"),
    ("ar", "fr", "me_se_asia"),
    ("id", "ms", "me_se_asia"),
    ("th", "zh", "me_se_asia"),
    ("vi", "zh", "me_se_asia"),
    # European / Slavic (6)
    ("de", "fr", "euro_slavic"),
    ("de", "nl", "euro_slavic"),
    ("de", "tr", "euro_slavic"),
    ("ru", "uk", "euro_slavic"),
    ("de", "es", "euro_slavic"),
    ("de", "it", "euro_slavic"),
)

# Canonical Milestone 2 Tier-2 high-impact bidirectional pairs (70 new pairs -> 100 total = 200 directions).
TIER2_PAIRS: tuple[tuple[str, str, str], ...] = (
    # South Asian (9)
    ("bn", "ta", "south_asian"),
    ("ml", "te", "south_asian"),
    ("kn", "ml", "south_asian"),
    ("kn", "te", "south_asian"),
    ("mr", "ta", "south_asian"),
    ("bn", "ur", "south_asian"),
    ("mr", "ur", "south_asian"),
    ("gu", "mr", "south_asian"),
    ("gu", "ur", "south_asian"),
    # SE Asian & East Asian cross-regional (13)
    ("id", "tl", "se_east_asian"),
    ("ms", "tl", "se_east_asian"),
    ("th", "vi", "se_east_asian"),
    ("id", "th", "se_east_asian"),
    ("id", "vi", "se_east_asian"),
    ("id", "zh", "se_east_asian"),
    ("ms", "zh", "se_east_asian"),
    ("ja", "th", "se_east_asian"),
    ("ja", "vi", "se_east_asian"),
    ("ko", "vi", "se_east_asian"),
    ("ko", "th", "se_east_asian"),
    ("id", "ja", "se_east_asian"),
    ("id", "ko", "se_east_asian"),
    # Romance & European (24)
    ("es", "nl", "romance_euro"),
    ("fr", "nl", "romance_euro"),
    ("it", "pt", "romance_euro"),
    ("ca", "fr", "romance_euro"),
    ("ca", "it", "romance_euro"),
    ("es", "gl", "romance_euro"),
    ("gl", "pt", "romance_euro"),
    ("es", "eu", "romance_euro"),
    ("fr", "ro", "romance_euro"),
    ("it", "ro", "romance_euro"),
    ("es", "ro", "romance_euro"),
    ("de", "pl", "romance_euro"),
    ("cs", "de", "romance_euro"),
    ("de", "hu", "romance_euro"),
    ("de", "sv", "romance_euro"),
    ("da", "de", "romance_euro"),
    ("de", "nb", "romance_euro"),
    ("de", "ru", "romance_euro"),
    ("fr", "ru", "romance_euro"),
    ("es", "ru", "romance_euro"),
    ("it", "ru", "romance_euro"),
    ("de", "el", "romance_euro"),
    ("de", "hr", "romance_euro"),
    ("de", "sk", "romance_euro"),
    # Middle East, Turkic, Slavic, Nordic & African (24)
    ("ar", "de", "me_turkic_slavic_nordic"),
    ("ar", "es", "me_turkic_slavic_nordic"),
    ("ar", "he", "me_turkic_slavic_nordic"),
    ("ar", "id", "me_turkic_slavic_nordic"),
    ("ar", "it", "me_turkic_slavic_nordic"),
    ("ar", "ms", "me_turkic_slavic_nordic"),
    ("ar", "ru", "me_turkic_slavic_nordic"),
    ("ar", "sw", "me_turkic_slavic_nordic"),
    ("fa", "tr", "me_turkic_slavic_nordic"),
    ("fa", "ur", "me_turkic_slavic_nordic"),
    ("az", "tr", "me_turkic_slavic_nordic"),
    ("az", "ru", "me_turkic_slavic_nordic"),
    ("ru", "tr", "me_turkic_slavic_nordic"),
    ("pl", "uk", "me_turkic_slavic_nordic"),
    ("pl", "ru", "me_turkic_slavic_nordic"),
    ("cs", "sk", "me_turkic_slavic_nordic"),
    ("hr", "sr", "me_turkic_slavic_nordic"),
    ("bs", "hr", "me_turkic_slavic_nordic"),
    ("bs", "sr", "me_turkic_slavic_nordic"),
    ("da", "nb", "me_turkic_slavic_nordic"),
    ("da", "sv", "me_turkic_slavic_nordic"),
    ("nb", "sv", "me_turkic_slavic_nordic"),
    ("et", "fi", "me_turkic_slavic_nordic"),
    ("fi", "sv", "me_turkic_slavic_nordic"),
)

# Canonical Milestone 3 Tier-3 global direct pairs (200 new pairs -> 300 total = 600 directions).
TIER3_PAIRS: tuple[tuple[str, str, str], ...] = (
    # South Asian complete clique (19) + India <-> Gulf / Global Diaspora (15) = 34
    ("hi", "te", "south_asian_global"),
    ("hi", "kn", "south_asian_global"),
    ("hi", "ml", "south_asian_global"),
    ("mr", "te", "south_asian_global"),
    ("kn", "mr", "south_asian_global"),
    ("ml", "mr", "south_asian_global"),
    ("bn", "mr", "south_asian_global"),
    ("bn", "gu", "south_asian_global"),
    ("bn", "te", "south_asian_global"),
    ("bn", "kn", "south_asian_global"),
    ("bn", "ml", "south_asian_global"),
    ("gu", "ta", "south_asian_global"),
    ("gu", "te", "south_asian_global"),
    ("gu", "kn", "south_asian_global"),
    ("gu", "ml", "south_asian_global"),
    ("ta", "ur", "south_asian_global"),
    ("te", "ur", "south_asian_global"),
    ("kn", "ur", "south_asian_global"),
    ("ml", "ur", "south_asian_global"),
    ("ar", "hi", "south_asian_global"),
    ("ar", "ml", "south_asian_global"),
    ("ar", "ta", "south_asian_global"),
    ("ar", "bn", "south_asian_global"),
    ("ar", "te", "south_asian_global"),
    ("ar", "gu", "south_asian_global"),
    ("ms", "ta", "south_asian_global"),
    ("hi", "id", "south_asian_global"),
    ("hi", "ja", "south_asian_global"),
    ("hi", "ko", "south_asian_global"),
    ("hi", "zh", "south_asian_global"),
    ("de", "hi", "south_asian_global"),
    ("fr", "hi", "south_asian_global"),
    ("hi", "ru", "south_asian_global"),
    ("es", "hi", "south_asian_global"),
    # East & SE Asian internal + global diaspora corridors = 39
    ("ja", "ms", "east_se_asian_global"),
    ("ja", "tl", "east_se_asian_global"),
    ("ko", "ms", "east_se_asian_global"),
    ("ko", "tl", "east_se_asian_global"),
    ("th", "tl", "east_se_asian_global"),
    ("tl", "vi", "east_se_asian_global"),
    ("tl", "zh", "east_se_asian_global"),
    ("ms", "th", "east_se_asian_global"),
    ("ms", "vi", "east_se_asian_global"),
    ("ar", "tl", "east_se_asian_global"),
    ("ar", "zh", "east_se_asian_global"),
    ("de", "ja", "east_se_asian_global"),
    ("es", "ja", "east_se_asian_global"),
    ("fr", "ja", "east_se_asian_global"),
    ("it", "ja", "east_se_asian_global"),
    ("ja", "pt", "east_se_asian_global"),
    ("ja", "ru", "east_se_asian_global"),
    ("de", "ko", "east_se_asian_global"),
    ("es", "ko", "east_se_asian_global"),
    ("fr", "ko", "east_se_asian_global"),
    ("ko", "pt", "east_se_asian_global"),
    ("ko", "ru", "east_se_asian_global"),
    ("de", "zh", "east_se_asian_global"),
    ("es", "zh", "east_se_asian_global"),
    ("fr", "zh", "east_se_asian_global"),
    ("it", "zh", "east_se_asian_global"),
    ("pt", "zh", "east_se_asian_global"),
    ("ru", "zh", "east_se_asian_global"),
    ("tr", "zh", "east_se_asian_global"),
    ("ug", "zh", "east_se_asian_global"),
    ("fr", "vi", "east_se_asian_global"),
    ("de", "vi", "east_se_asian_global"),
    ("cs", "vi", "east_se_asian_global"),
    ("ru", "vi", "east_se_asian_global"),
    ("de", "th", "east_se_asian_global"),
    ("fr", "th", "east_se_asian_global"),
    ("ru", "th", "east_se_asian_global"),
    ("id", "nl", "east_se_asian_global"),
    ("es", "tl", "east_se_asian_global"),
    # European, Nordic, Baltic, Celtic, Creole & African corridors = 58
    ("de", "pt", "euro_nordic_baltic"),
    ("nl", "pt", "euro_nordic_baltic"),
    ("it", "nl", "euro_nordic_baltic"),
    ("de", "ro", "euro_nordic_baltic"),
    ("pt", "ro", "euro_nordic_baltic"),
    ("ca", "pt", "euro_nordic_baltic"),
    ("ca", "gl", "euro_nordic_baltic"),
    ("ca", "de", "euro_nordic_baltic"),
    ("eu", "fr", "euro_nordic_baltic"),
    ("fr", "ht", "euro_nordic_baltic"),
    ("es", "ht", "euro_nordic_baltic"),
    ("ht", "pt", "euro_nordic_baltic"),
    ("af", "nl", "euro_nordic_baltic"),
    ("af", "de", "euro_nordic_baltic"),
    ("af", "sw", "euro_nordic_baltic"),
    ("it", "mt", "euro_nordic_baltic"),
    ("ar", "mt", "euro_nordic_baltic"),
    ("cy", "ga", "euro_nordic_baltic"),
    ("cy", "es", "euro_nordic_baltic"),
    ("fr", "ga", "euro_nordic_baltic"),
    ("eo", "pl", "euro_nordic_baltic"),
    ("eo", "fr", "euro_nordic_baltic"),
    ("eo", "zh", "euro_nordic_baltic"),
    ("de", "fi", "euro_nordic_baltic"),
    ("de", "sl", "euro_nordic_baltic"),
    ("de", "sr", "euro_nordic_baltic"),
    ("bs", "de", "euro_nordic_baltic"),
    ("de", "sq", "euro_nordic_baltic"),
    ("bg", "de", "euro_nordic_baltic"),
    ("de", "uk", "euro_nordic_baltic"),
    ("de", "lt", "euro_nordic_baltic"),
    ("de", "lv", "euro_nordic_baltic"),
    ("de", "et", "euro_nordic_baltic"),
    ("de", "is", "euro_nordic_baltic"),
    ("da", "is", "euro_nordic_baltic"),
    ("is", "nb", "euro_nordic_baltic"),
    ("is", "sv", "euro_nordic_baltic"),
    ("da", "fi", "euro_nordic_baltic"),
    ("fi", "nb", "euro_nordic_baltic"),
    ("et", "sv", "euro_nordic_baltic"),
    ("et", "ru", "euro_nordic_baltic"),
    ("et", "lv", "euro_nordic_baltic"),
    ("lt", "lv", "euro_nordic_baltic"),
    ("lt", "pl", "euro_nordic_baltic"),
    ("lt", "ru", "euro_nordic_baltic"),
    ("lv", "ru", "euro_nordic_baltic"),
    ("da", "nl", "euro_nordic_baltic"),
    ("nl", "sv", "euro_nordic_baltic"),
    ("nb", "nl", "euro_nordic_baltic"),
    ("nl", "pl", "euro_nordic_baltic"),
    ("nl", "tr", "euro_nordic_baltic"),
    ("ar", "nl", "euro_nordic_baltic"),
    ("nl", "ro", "euro_nordic_baltic"),
    ("nl", "ru", "euro_nordic_baltic"),
    ("nl", "uk", "euro_nordic_baltic"),
    ("pl", "sv", "euro_nordic_baltic"),
    ("nb", "pl", "euro_nordic_baltic"),
    ("es", "pl", "euro_nordic_baltic"),
    # Slavic, Balkan, Hungarian, Greek, Turkic & Caucasus corridors = 50
    ("be", "ru", "slavic_balkan_caucasus"),
    ("be", "uk", "slavic_balkan_caucasus"),
    ("be", "pl", "slavic_balkan_caucasus"),
    ("be", "lt", "slavic_balkan_caucasus"),
    ("bg", "ru", "slavic_balkan_caucasus"),
    ("bg", "mk", "slavic_balkan_caucasus"),
    ("bg", "sr", "slavic_balkan_caucasus"),
    ("bg", "el", "slavic_balkan_caucasus"),
    ("bg", "tr", "slavic_balkan_caucasus"),
    ("bg", "ro", "slavic_balkan_caucasus"),
    ("bg", "uk", "slavic_balkan_caucasus"),
    ("mk", "sr", "slavic_balkan_caucasus"),
    ("mk", "sq", "slavic_balkan_caucasus"),
    ("el", "mk", "slavic_balkan_caucasus"),
    ("hr", "sl", "slavic_balkan_caucasus"),
    ("sl", "sr", "slavic_balkan_caucasus"),
    ("bs", "sl", "slavic_balkan_caucasus"),
    ("it", "sl", "slavic_balkan_caucasus"),
    ("hr", "it", "slavic_balkan_caucasus"),
    ("it", "sq", "slavic_balkan_caucasus"),
    ("el", "sq", "slavic_balkan_caucasus"),
    ("sq", "sr", "slavic_balkan_caucasus"),
    ("sq", "tr", "slavic_balkan_caucasus"),
    ("bs", "tr", "slavic_balkan_caucasus"),
    ("el", "tr", "slavic_balkan_caucasus"),
    ("el", "fr", "slavic_balkan_caucasus"),
    ("el", "it", "slavic_balkan_caucasus"),
    ("el", "ru", "slavic_balkan_caucasus"),
    ("hu", "ro", "slavic_balkan_caucasus"),
    ("hu", "sk", "slavic_balkan_caucasus"),
    ("hu", "sr", "slavic_balkan_caucasus"),
    ("hr", "hu", "slavic_balkan_caucasus"),
    ("hu", "uk", "slavic_balkan_caucasus"),
    ("hu", "pl", "slavic_balkan_caucasus"),
    ("cs", "pl", "slavic_balkan_caucasus"),
    ("pl", "sk", "slavic_balkan_caucasus"),
    ("cs", "ru", "slavic_balkan_caucasus"),
    ("cs", "uk", "slavic_balkan_caucasus"),
    ("sk", "uk", "slavic_balkan_caucasus"),
    ("ro", "ru", "slavic_balkan_caucasus"),
    ("ro", "uk", "slavic_balkan_caucasus"),
    ("ru", "sr", "slavic_balkan_caucasus"),
    ("ka", "ru", "slavic_balkan_caucasus"),
    ("ka", "tr", "slavic_balkan_caucasus"),
    ("az", "ka", "slavic_balkan_caucasus"),
    ("az", "fa", "slavic_balkan_caucasus"),
    ("ka", "uk", "slavic_balkan_caucasus"),
    ("tr", "ug", "slavic_balkan_caucasus"),
    ("az", "ug", "slavic_balkan_caucasus"),
    ("ru", "ug", "slavic_balkan_caucasus"),
    # Middle East, Mediterranean, Diaspora & Cross-Regional High-Traffic = 19
    ("fr", "tr", "me_diaspora_global"),
    ("fr", "pl", "me_diaspora_global"),
    ("fr", "sw", "me_diaspora_global"),
    ("es", "tr", "me_diaspora_global"),
    ("it", "tr", "me_diaspora_global"),
    ("it", "pl", "me_diaspora_global"),
    ("fr", "he", "me_diaspora_global"),
    ("he", "ru", "me_diaspora_global"),
    ("de", "he", "me_diaspora_global"),
    ("es", "he", "me_diaspora_global"),
    ("ar", "pt", "me_diaspora_global"),
    ("ar", "sv", "me_diaspora_global"),
    ("de", "fa", "me_diaspora_global"),
    ("fa", "fr", "me_diaspora_global"),
    ("it", "uk", "me_diaspora_global"),
    ("es", "uk", "me_diaspora_global"),
    ("fr", "uk", "me_diaspora_global"),
    ("pt", "ru", "me_diaspora_global"),
    ("sw", "zh", "me_diaspora_global"),
)

# Extended formal/literal negative corpus ensuring every Tier-1 language has strict 0% FP gating.
EXTRA_NEGATIVE_CORPUS: tuple[tuple[str, str], ...] = (
    ("ml", "നാളെ രാവിലെ ഒൻപത് മണിക്ക് യോഗം ആരംഭിക്കും."),
    ("ml", "വെള്ളിയാഴ്ചയ്ക്ക് മുമ്പ് റിപ്പോർട്ട് സമർപ്പിക്കുക."),
    ("te", "రేపు ఉదయం తొమ్మిది గంటలకు సమావేశం ప్రారంభమవుతుంది."),
    ("te", "దయచేసి శుక్రవారం లోపు నివేదిక పంపండి."),
    ("kn", "ನಾಳೆ ಬೆಳಿಗ್ಗೆ ಒಂಬತ್ತು ಗಂಟೆಗೆ ಸಭೆ ಪ್ರಾರಂಭವಾಗುತ್ತದೆ."),
    ("kn", "ದಯವಿಟ್ಟು ಶುಕ್ರವಾರದೊಳಗೆ ವರದಿ ಸಲ್ಲಿಸಿ."),
    ("bn", "আগামীকাল সকাল নয়টায় সভা শুরু হবে।"),
    ("bn", "অনুগ্রহ করে শুক্রবারের মধ্যে প্রতিবেদন জমা দিন।"),
    ("mr", "उद्या सकाळी नऊ वाजता बैठक सुरू होईल."),
    ("mr", "कृपया शुक्रवारपूर्वी अहवाल सादर करा."),
    ("gu", "આવતીકાલે સવારે નવ વાગ્યે બેઠક શરૂ થશે."),
    ("gu", "કૃપા કરીને શુક્રવાર પહેલાં અહેવાલ મોકલો."),
    ("ur", "اجلاس کل صبح نو بجے شروع ہوگا۔"),
    ("ur", "براہ کرم جمعہ سے پہلے رپورٹ جمع کرائیں۔"),
    ("fa", "جلسه فردا ساعت نه صبح آغاز می‌شود."),
    ("fa", "لطفاً گزارش را تا روز جمعه ارسال کنید."),
    ("ca", "La reunió començarà demà a les nou del matí."),
    ("ca", "Si us plau, envieu l'informe abans de divendres."),
    ("nl", "De vergadering begint morgenochtend om negen uur."),
    ("nl", "Gelieve het rapport vóór vrijdag in te dienen."),
    ("uk", "Нарада розпочнеться завтра о дев'ятій годині ранку."),
    ("uk", "Будь ласка, надішліть звіт до п'ятниці."),
    ("vi", "Cuộc họp sẽ bắt đầu lúc chín giờ sáng mai."),
    ("vi", "Vui lòng gửi báo cáo trước thứ Sáu."),
    ("th", "การประชุมจะเริ่มพรุ่งนี้เวลาเก้านาฬิกา"),
    ("th", "กรุณาส่งรายงานภายในวันศุกร์นี้"),
    ("id", "Rapat akan dimulai besok pagi pukul sembilan."),
    ("id", "Mohon kirimkan laporan sebelum hari Jumat."),
    ("ms", "Mesyuarat akan bermula esok pagi pukul sembilan."),
    ("ms", "Sila hantarkan laporan sebelum hari Jumaat."),
    # Tier-2 formal/literal negative coverage (all 15 additional Tier-2 languages)
    ("az", "İclas sabah səhər saat doqquzda başlayacaq."),
    ("az", "Zəhmət olmasa hesabatı cümə gününə qədər göndərin."),
    ("bs", "Sastanak će početi sutra ujutro u devet sati."),
    ("bs", "Molimo vas da dostavite izvještaj prije petka."),
    ("cs", "Schůzka začne zítra ráno v devět hodin."),
    ("cs", "Prosím odešlete zprávu do pátku odpoledne."),
    ("da", "Mødet begynder i morgen tidlig klokken ni."),
    ("da", "Venligst indsend rapporten inden fredag."),
    ("el", "Η συνάντηση θα ξεκινήσει αύριο το πρωί στις εννέα."),
    ("el", "Παρακαλώ υποβάλετε την αναφορά πριν την Παρασκευή."),
    ("et", "Koosolek algab homme hommikul kell üheksa."),
    ("et", "Palun esitage aruanne enne reedet."),
    ("eu", "Bilera bihar goizeko bederatzietan hasiko da."),
    ("eu", "Mesedez, bidali txostena ostirala baino lehen."),
    ("gl", "A reunión comezará mañá pola mañá ás nove."),
    ("gl", "Por favor, envíe o informe antes do venres."),
    ("he", "הפגישה תתחיל מחר בבוקר בשעה תשע."),
    ("he", "אנא הגש את הדוח לפני יום שישי."),
    ("hr", "Sastanak će započeti sutra ujutro u devet sati."),
    ("hr", "Molimo pošaljite izvješće prije petka."),
    ("nb", "Møtet begynner i morgen tidlig klokken ni."),
    ("nb", "Vennligst send inn rapporten før fredag."),
    ("sk", "Stretnutie sa začne zajtra ráno o deviatej hodine."),
    ("sk", "Prosím odošlite správu do piatka popoludní."),
    ("sr", "Састанак ће почети сутра ујутру у девет сати."),
    ("sr", "Молимо вас да пошаљете извештај пре петка."),
    ("sv", "Mötet börjar imorgon bitti klockan nio."),
    ("sv", "Vänligen skicka in rapporten före fredag."),
    ("tl", "Magsisimula ang pulong bukas ng umaga sa alas-nuwebe."),
    ("tl", "Mangyaring isumite ang ulat bago mag-Biyernes."),
    # Tier-3 formal/literal negative coverage (completes 65/65 full-language 0% FP gating)
    ("af", "Die vergadering begin môreoggend om nege-uur."),
    ("af", "Dien asseblief die verslag voor Vrydag in."),
    ("be", "Нарада пачнецца заўтра раніцай а дзявятай гадзіне."),
    ("be", "Калі ласка, адпраўце справаздачу да пятніцы."),
    ("bg", "Срещата ще започне утре сутрин в девет часа."),
    ("bg", "Моля, изпратете доклада преди петък."),
    ("cy", "Bydd y cyfarfod yn dechrau am naw o'r gloch bore yfory."),
    ("cy", "Cyflwynwch yr adroddiad cyn dydd Gwener os gwelwch yn dda."),
    ("eo", "La kunveno komenciĝos morgaŭ matene je la naŭa horo."),
    ("eo", "Bonvolu sendi la raporton antaŭ vendredo."),
    ("ka", "შეხვედრა ხვალ დილით ცხრა საათზე დაიწყება."),
    ("ka", "გთხოვთ, წარადგინოთ ანგარიში პარასკევამდე."),
    ("lv", "Sanāksme sāksies rīt no rīta pulksten deviņos."),
    ("lv", "Lūdzu, iesniedziet ziņojumu līdz piektdienai."),
    ("mk", "Состанокот ќе започне утре наутро во девет часот."),
    ("mk", "Ве молиме испратете го извештајот пред петок."),
    ("mt", "Il-laqgħa tibda għada filgħodu fid-disgħa."),
    ("mt", "Jekk jogħġbok ibgħat ir-rapport qabel il-Ġimgħa."),
    ("sl", "Sestanek se bo začel jutri zjutraj ob devetih."),
    ("sl", "Prosimo, pošljite poročilo do petka."),
    ("ug", "يىغىن ئەتە ئەتىگەن سائەت توققۇزدا باشلىنىدۇ."),
    ("ug", "دوكلاتنى جۈمە كۈنىدىن بۇرۇن تاپشۇرۇپ بېرىڭ."),
)

_SLASH_SEP_RE = re.compile(r"(?:\s+/\s+|／)")
_CONTROL_RE = re.compile(r"[\x00-\x1f\x7f\ufffd]")
_PLACEHOLDER_RE = re.compile(
    r"(?:\{[^{}]*\}|%[0-9$]*[sdif]|<[a-zA-Z_]{2,}>|\[[A-Z_ ]{2,}\]|\b(?:TODO|TBD|FIXME|N/A)\b)"
)
_NUMBER_PREFIX_RE = re.compile(r"^\d+[\.\):\-]\s+")
_ASCII_WORD_RE = re.compile(r"[A-Za-z]{4,}")

_REGISTER_ALIASES: dict[str, str] = {
    "colloquial": "casual",
    "informal": "casual",
    "neutral": "casual",
    "warm": "casual",
    "affectionate": "casual",
    "proverb": "idiom",
    "cultural": "idiom",
    "polite-idiom": "polite",
    "formal": "polite",
    "family": "kinship",
}

_CACHED_VSL1_NEG_CORPUS: tuple[tuple[str, str], ...] | None = None


def _get_negative_corpus() -> tuple[tuple[str, str], ...]:
    global _CACHED_VSL1_NEG_CORPUS
    if _CACHED_VSL1_NEG_CORPUS is None:
        spec = importlib.util.spec_from_file_location(
            "vsl1_build", ROOT / "scripts/build-slang-packs.py"
        )
        assert spec is not None and spec.loader is not None
        mod = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(mod)
        _CACHED_VSL1_NEG_CORPUS = tuple(mod.NEGATIVE_CORPUS) + EXTRA_NEGATIVE_CORPUS
    return _CACHED_VSL1_NEG_CORPUS


def _sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _gzip_deterministic(data: bytes) -> bytes:
    buf = io.BytesIO()
    with gzip.GzipFile(
        filename="", mode="wb", fileobj=buf, mtime=0, compresslevel=9
    ) as gzf:
        gzf.write(data)
    return buf.getvalue()


def _normalize_pair_key(
    raw_key: str, lang: str, explicit_polarity: str = ""
) -> tuple[str, str]:
    env = normalize_for_lookup(raw_key, lang)
    if not env.core_norm:
        raise ValueError(f"Entry key normalizes to empty string: {raw_key!r}")
    pol = explicit_polarity.strip().lower()
    if pol not in ("question", "exclamation", "neutral"):
        pol = env.polarity if env.polarity in ("question", "exclamation") else "neutral"
    if pol == "question":
        return env.core_norm + "?", "question"
    if pol == "exclamation":
        return env.core_norm + "!", "exclamation"
    return env.core_norm, "neutral"


def _normalize_register(raw: str | None) -> str:
    reg = str(raw or "casual").strip().lower()
    return _REGISTER_ALIASES.get(reg, reg)


def _clean_base_slash(text: str) -> str:
    """Clean legacy slash alternatives from base VSL1 sources so zero slashes ever reach VSL2."""
    if not _SLASH_SEP_RE.search(text):
        return text.strip()
    parts = [p.strip() for p in _SLASH_SEP_RE.split(text) if p.strip()]
    return parts[0] if parts else text.strip()


def validate_phrase_hygiene(
    text: str,
    lang: str,
    *,
    role: str,
    check_formal: bool = True,
) -> list[str]:
    """Validate script, register, mojibake, slash, and placeholder hygiene for a single phrase."""
    errs: list[str] = []
    if not text or not text.strip():
        return [f"{role} is empty"]
    if _SLASH_SEP_RE.search(text):
        errs.append(f"{role} contains banned slash separator: {text!r}")
    if _CONTROL_RE.search(text):
        errs.append(f"{role} contains control char or mojibake: {text!r}")
    if _PLACEHOLDER_RE.search(text):
        errs.append(f"{role} contains placeholder token: {text!r}")
    if _NUMBER_PREFIX_RE.match(text):
        errs.append(f"{role} contains leaked numbering prefix: {text!r}")
    if len(text) > 120:
        errs.append(f"{role} exceeds 120 chars ({len(text)})")

    profile = PROFILES.get(lang)
    if profile is not None:
        if profile.script != "latin":
            script_re = SCRIPT_CHAR_REGEX[profile.script]
            if not script_re.search(text):
                errs.append(
                    f"{role} missing {profile.script} script chars for {lang}: {text!r}"
                )
            ascii_words = _ASCII_WORD_RE.findall(text)
            if ascii_words:
                errs.append(
                    f"{role} has raw ASCII word leak {ascii_words[:2]} in {lang}: {text!r}"
                )
        if check_formal and profile.banned_formal_patterns:
            for pat in profile.banned_formal_patterns:
                if re.search(pat, text, re.IGNORECASE):
                    errs.append(
                        f"{role} formal register leak ({pat}) in {lang}: {text!r}"
                    )
                    break
    return errs


def validate_pair_negative_corpus(pack: Vsl2PairPack) -> list[str]:
    """Verify 0% false positives across formal/literal negative sentences in both lang_a and lang_b."""
    violations: list[str] = []
    for sent_lang, sentence in _get_negative_corpus():
        if sent_lang == pack.lang_a:
            hit = pack.lookup_direct(
                sentence, source_lang=pack.lang_a, target_lang=pack.lang_b
            )
            if hit is not None:
                violations.append(
                    f"[{pack.pair_id}] {pack.lang_a}->{pack.lang_b} FP on {sentence!r} -> {hit[0].key!r}"
                )
        elif sent_lang == pack.lang_b:
            hit = pack.lookup_direct(
                sentence, source_lang=pack.lang_b, target_lang=pack.lang_a
            )
            if hit is not None:
                violations.append(
                    f"[{pack.pair_id}] {pack.lang_b}->{pack.lang_a} FP on {sentence!r} -> {hit[0].key!r}"
                )
    return violations


def _build_neg_key_set(lang: str) -> set[str]:
    return {
        normalize_for_lookup(sent, lang).core_norm
        for sent_lang, sent in _get_negative_corpus()
        if sent_lang == lang
    }


def _safe_fold_flag(lang: str, norm_key: str, requested: bool | None = None) -> bool:
    """Strictly enforce profile accent_fold_safe (never True on Indic/CJK/Thai/Semitic/Cyrillic/vi)."""
    profile = PROFILES[lang]
    if not profile.accent_fold_safe:
        return False
    bare = norm_key.rstrip("?!")
    if requested is not None:
        return bool(requested)
    return len(bare.split()) >= 2


def _append_checked_entry(
    out_by_key: dict[str, Vsl2EntryInput],
    *,
    raw_key: str,
    raw_target: str,
    src_lang: str,
    dst_lang: str,
    polarity: str = "",
    register: str = "casual",
    gloss: str = "",
    concept_id: int = 0,
    is_cultural: bool = False,
    direct_refined: bool = False,
    accent_fold_safe: bool | None = None,
    neg_keys: set[str],
    errors: list[str],
    label: str,
    strict: bool = True,
    allow_overwrite: bool = False,
) -> bool:
    key_clean = " ".join(str(raw_key).strip().split())
    target_clean = " ".join(str(raw_target).strip().split())
    gloss_clean = " ".join(str(gloss).strip().split())
    reg = _normalize_register(register)
    if reg not in VSL2_REGISTER_NAME_TO_CODE:
        errors.append(f"{label}: invalid register {register!r}")
        return False

    if not strict:
        key_clean = _clean_base_slash(key_clean)
        target_clean = _clean_base_slash(target_clean)

    # Check key & target hygiene (formal-pattern check on target; skip formal check on polite/honorific keys)
    key_errs = validate_phrase_hygiene(
        key_clean,
        src_lang,
        role="key",
        check_formal=(reg not in ("polite", "honorific")),
    )
    tgt_errs = validate_phrase_hygiene(
        target_clean,
        dst_lang,
        role="target",
        check_formal=(reg not in ("polite", "honorific")),
    )
    if key_errs or tgt_errs:
        if strict:
            for e in key_errs + tgt_errs:
                errors.append(f"{label}: {e}")
        return False

    try:
        norm_key, pol = _normalize_pair_key(key_clean, src_lang, polarity)
    except ValueError as exc:
        if strict:
            errors.append(f"{label}: {exc}")
        return False

    bare = norm_key.rstrip("?!")
    if bare in neg_keys:
        return False
    if len(bare.split()) > 8 or len(norm_key) > 72:
        if strict and (is_cultural or direct_refined):
            errors.append(
                f"{label}: key {norm_key!r} exceeds <=8 tokens / <=72 chars cap"
            )
        return False
    if norm_key in out_by_key and not allow_overwrite:
        return False

    fold_safe = _safe_fold_flag(src_lang, norm_key, accent_fold_safe)
    flags = make_vsl2_entry_flags(
        accent_fold_safe=fold_safe,
        polarity=pol,
        is_cultural_idiom=is_cultural,
        register=reg,
        direct_refined=direct_refined,
    )
    out_by_key[norm_key] = Vsl2EntryInput(
        key=norm_key,
        target=target_clean,
        gloss=gloss_clean,
        entry_flags=flags,
        concept_id=concept_id,
    )
    return True


def _load_source_5k_map(sources_dir: Path, lang: str) -> dict[str, str]:
    src = json.loads((sources_dir / f"{lang}.json").read_text(encoding="utf-8"))
    out: dict[str, str] = {}
    for item in src.get("en_to_local", []):
        en = str(item.get("en") or item.get("key") or "").strip()
        loc = str(item.get("local") or item.get("primary") or "").strip()
        if en and loc:
            out[en] = _clean_base_slash(loc)
    return out


def compile_pair_from_overlay(
    overlay: dict[str, Any],
    *,
    sources_dir: Path = DEFAULT_SOURCES_DIR,
    canonical_en_path: Path = DEFAULT_CANONICAL_EN,
    strict: bool = True,
) -> tuple[bytes, bytes, Vsl2PairPack, dict[str, Any]]:
    """Merge 5,000-concept scaffold + direct A<->B overlay, QA-gate, and compile VSL2 binary."""
    if overlay.get("schema") != PAIR_OVERLAY_SCHEMA:
        raise ValueError(f"Unsupported pair overlay schema: {overlay.get('schema')!r}")

    lang_a, lang_b = canonical_pair_langs(
        str(overlay["lang_a"]), str(overlay["lang_b"])
    )
    pair_id = f"{lang_a}-{lang_b}"
    if str(overlay.get("pair") or "").strip().lower() != pair_id:
        raise ValueError(f"Overlay pair field {overlay.get('pair')!r} != {pair_id!r}")

    sources_checked = overlay.get("sources_checked")
    if not isinstance(sources_checked, list) or not sources_checked:
        raise ValueError(f"[{pair_id}] Missing non-empty sources_checked")

    en_doc = json.loads(canonical_en_path.read_text(encoding="utf-8"))
    en_phrases: list[dict[str, Any]] = en_doc["phrases"]
    map_a = _load_source_5k_map(sources_dir, lang_a)
    map_b = _load_source_5k_map(sources_dir, lang_b)

    neg_a = _build_neg_key_set(lang_a)
    neg_b = _build_neg_key_set(lang_b)
    errors: list[str] = []

    ab_by_key: dict[str, Vsl2EntryInput] = {}
    ba_by_key: dict[str, Vsl2EntryInput] = {}

    # Index concept-level direct refinements (concept_id -> item)
    ref_ab_by_id: dict[int, dict[str, Any]] = {}
    for item in overlay.get("refinements_ab", []):
        cid = int(item["concept_id"])
        ref_ab_by_id[cid] = item
    ref_ba_by_id: dict[int, dict[str, Any]] = {}
    for item in overlay.get("refinements_ba", []):
        cid = int(item["concept_id"])
        ref_ba_by_id[cid] = item

    # 1. Bespoke cultural/kinship/honorific/regional idioms (HIGHEST PRIORITY!)
    cultural_ab_added = 0
    for idx, item in enumerate(overlay.get("cultural_pairs_ab", [])):
        cid = int(item.get("concept_id") or (5001 + idx))
        ok = _append_checked_entry(
            ab_by_key,
            raw_key=item["source"],
            raw_target=item["target"],
            src_lang=lang_a,
            dst_lang=lang_b,
            polarity=str(item.get("polarity") or ""),
            register=str(item.get("register") or "idiom"),
            gloss=str(item.get("gloss") or ""),
            concept_id=cid,
            is_cultural=True,
            direct_refined=True,
            accent_fold_safe=item.get("accent_fold_safe"),
            neg_keys=neg_a,
            errors=errors,
            label=f"[{pair_id}] cultural_ab[{idx}]",
            strict=strict,
            allow_overwrite=False,
        )
        if ok:
            cultural_ab_added += 1

    cultural_ba_added = 0
    for idx, item in enumerate(overlay.get("cultural_pairs_ba", [])):
        cid = int(item.get("concept_id") or (5001 + idx))
        ok = _append_checked_entry(
            ba_by_key,
            raw_key=item["source"],
            raw_target=item["target"],
            src_lang=lang_b,
            dst_lang=lang_a,
            polarity=str(item.get("polarity") or ""),
            register=str(item.get("register") or "idiom"),
            gloss=str(item.get("gloss") or ""),
            concept_id=cid,
            is_cultural=True,
            direct_refined=True,
            accent_fold_safe=item.get("accent_fold_safe"),
            neg_keys=neg_b,
            errors=errors,
            label=f"[{pair_id}] cultural_ba[{idx}]",
            strict=strict,
            allow_overwrite=False,
        )
        if ok:
            cultural_ba_added += 1

    # 2. Directly translated curated native Sec 1 slang/idioms
    for idx, item in enumerate(overlay.get("curated_idioms_ab", [])):
        _append_checked_entry(
            ab_by_key,
            raw_key=item["source"],
            raw_target=item["target"],
            src_lang=lang_a,
            dst_lang=lang_b,
            polarity=str(item.get("polarity") or ""),
            register=str(item.get("register") or "slang"),
            gloss=str(item.get("gloss") or ""),
            concept_id=0,
            is_cultural=False,
            direct_refined=True,
            accent_fold_safe=item.get("accent_fold_safe"),
            neg_keys=neg_a,
            errors=errors,
            label=f"[{pair_id}] curated_ab[{idx}]",
            strict=strict,
            allow_overwrite=False,
        )

    for idx, item in enumerate(overlay.get("curated_idioms_ba", [])):
        _append_checked_entry(
            ba_by_key,
            raw_key=item["source"],
            raw_target=item["target"],
            src_lang=lang_b,
            dst_lang=lang_a,
            polarity=str(item.get("polarity") or ""),
            register=str(item.get("register") or "slang"),
            gloss=str(item.get("gloss") or ""),
            concept_id=0,
            is_cultural=False,
            direct_refined=True,
            accent_fold_safe=item.get("accent_fold_safe"),
            neg_keys=neg_b,
            errors=errors,
            label=f"[{pair_id}] curated_ba[{idx}]",
            strict=strict,
            allow_overwrite=False,
        )

    # 3. 5,000 aligned core phrases with direct refinements applied first, then remaining scaffold
    refined_ab_count = 0
    refined_ba_count = 0

    for pass_refined in (True, False):
        for p in en_phrases:
            cid = int(p["id"])
            en = str(p["en"])
            pol = str(p.get("polarity") or "neutral")
            reg = str(p.get("register") or "casual")
            base_a = map_a.get(en)
            base_b = map_b.get(en)
            if not base_a or not base_b:
                continue

            # Direction A -> B
            ref_ab = ref_ab_by_id.get(cid)
            if (ref_ab is not None) == pass_refined:
                src_txt = str(ref_ab.get("source") or base_a) if ref_ab else base_a
                tgt_txt = str(ref_ab["target"]) if ref_ab else base_b
                ok = _append_checked_entry(
                    ab_by_key,
                    raw_key=src_txt,
                    raw_target=tgt_txt,
                    src_lang=lang_a,
                    dst_lang=lang_b,
                    polarity=str(ref_ab.get("polarity") or pol) if ref_ab else pol,
                    register=str(ref_ab.get("register") or reg) if ref_ab else reg,
                    gloss=str(ref_ab.get("gloss") or "") if ref_ab else "",
                    concept_id=cid,
                    is_cultural=False,
                    direct_refined=bool(ref_ab),
                    neg_keys=neg_a,
                    errors=errors,
                    label=f"[{pair_id}] ab concept={cid}",
                    strict=(strict and bool(ref_ab)),
                    allow_overwrite=False,
                )
                if ok and ref_ab:
                    refined_ab_count += 1

            # Direction B -> A
            ref_ba = ref_ba_by_id.get(cid)
            if (ref_ba is not None) == pass_refined:
                src_txt = str(ref_ba.get("source") or base_b) if ref_ba else base_b
                tgt_txt = str(ref_ba["target"]) if ref_ba else base_a
                ok = _append_checked_entry(
                    ba_by_key,
                    raw_key=src_txt,
                    raw_target=tgt_txt,
                    src_lang=lang_b,
                    dst_lang=lang_a,
                    polarity=str(ref_ba.get("polarity") or pol) if ref_ba else pol,
                    register=str(ref_ba.get("register") or reg) if ref_ba else reg,
                    gloss=str(ref_ba.get("gloss") or "") if ref_ba else "",
                    concept_id=cid,
                    is_cultural=False,
                    direct_refined=bool(ref_ba),
                    neg_keys=neg_b,
                    errors=errors,
                    label=f"[{pair_id}] ba concept={cid}",
                    strict=(strict and bool(ref_ba)),
                    allow_overwrite=False,
                )
                if ok and ref_ba:
                    refined_ba_count += 1

    if errors:
        raise ValueError(
            f"[{pair_id}] QA validation errors ({len(errors)}):\n  - "
            + "\n  - ".join(errors[:40])
        )

    raw, gz, pack = compile_pair_entries(
        lang_a,
        lang_b,
        list(ab_by_key.values()),
        list(ba_by_key.values()),
        pack_flags=PACK_FLAG_DIRECT_REFINED,
    )

    gz_sha = _sha256_bytes(gz)
    raw_sha = _sha256_bytes(raw)
    remote_path = f"{PAIR_CDN_PREFIX}/{pair_id}/pair-{pair_id}-v2-{gz_sha[:8]}.vsl2.gz"
    meta: dict[str, Any] = {
        "pair": pair_id,
        "lang_a": lang_a,
        "lang_b": lang_b,
        "lang_a_name": PROFILES[lang_a].name,
        "lang_b_name": PROFILES[lang_b].name,
        "tier": int(overlay.get("tier") or 1),
        "path": remote_path,
        "remote_path": remote_path,
        "raw_bytes": len(raw),
        "raw_sha256": raw_sha,
        "gzip_bytes": len(gz),
        "gzip_sha256": gz_sha,
        "ab_count": pack.ab_count,
        "ba_count": pack.ba_count,
        "cultural_ab_count": cultural_ab_added,
        "cultural_ba_count": cultural_ba_added,
        "refined_ab_count": refined_ab_count,
        "refined_ba_count": refined_ba_count,
        "payload_crc32": f"0x{pack.payload_crc32:08x}",
        "sources_checked": sources_checked,
    }
    return raw, gz, pack, meta


def compile_pair_entries(
    lang_a: str,
    lang_b: str,
    ab_entries: list[Vsl2EntryInput],
    ba_entries: list[Vsl2EntryInput],
    *,
    pack_flags: int = PACK_FLAG_DIRECT_REFINED,
) -> tuple[bytes, bytes, Vsl2PairPack]:
    """Encode, size-gate, gzip round-trip, full binary-search verify, and 0% FP gate a VSL2 pair."""
    a, b = canonical_pair_langs(lang_a, lang_b)
    pair_id = f"{a}-{b}"

    # Hard guard: zero slash leaks and strict accent_fold_safe profile compliance before encode.
    for direction_label, src_lang, entries in (
        ("ab", a, ab_entries),
        ("ba", b, ba_entries),
    ):
        allow_fold = PROFILES[src_lang].accent_fold_safe
        for e in entries:
            if _SLASH_SEP_RE.search(e.key) or _SLASH_SEP_RE.search(e.target):
                raise ValueError(
                    f"[{pair_id}] {direction_label} slash leak: {e.key!r} -> {e.target!r}"
                )
            if not allow_fold and (e.entry_flags & FLAG_ACCENT_FOLD_SAFE):
                raise ValueError(
                    f"[{pair_id}] {direction_label} illegal ACCENT_FOLD_SAFE on {src_lang}: {e.key!r}"
                )

    raw = encode_vsl2(a, b, ab_entries, ba_entries, flags=pack_flags)
    if len(raw) >= MAX_RAW_PAIR_BYTES:
        raise ValueError(
            f"[{pair_id}] Raw VSL2 size {len(raw)} >= {MAX_RAW_PAIR_BYTES} (1 MB cap)"
        )

    gz = _gzip_deterministic(raw)
    if gzip.decompress(gz) != raw:
        raise RuntimeError(f"[{pair_id}] Gzip round-trip mismatch")

    pack = Vsl2PairPack(raw)
    if pack.lang_a != a or pack.lang_b != b:
        raise RuntimeError(f"[{pair_id}] Header language pair mismatch: {pack.pair_id}")

    for direction, src_lang in ((0, a), (1, b)):
        allow_fold = PROFILES[src_lang].accent_fold_safe
        for rec in pack.iter_direction(direction):
            if not allow_fold and rec.is_folded_alias:
                raise RuntimeError(
                    f"[{pair_id}] Unexpected folded alias on {src_lang}: {rec.key!r}"
                )
            found = pack.lookup_exact(direction, rec.key)
            if found != rec:
                raise RuntimeError(
                    f"[{pair_id}] Binary search round-trip failed for dir={direction} {rec.key!r}"
                )

    fp_errors = validate_pair_negative_corpus(pack)
    if fp_errors:
        raise ValueError(
            f"[{pair_id}] Negative-corpus FP gate failed:\n  - "
            + "\n  - ".join(fp_errors)
        )

    return raw, gz, pack


def generate_pair_golden_vectors(vectors_out: Path) -> dict[str, Any]:
    """Generate `qa/protocol/slang-pair-vectors-v2.json` asserted by Python, Kotlin, and Swift."""

    def mk(
        key: str,
        target: str,
        src_lang: str,
        *,
        gloss: str = "",
        pol: str = "",
        reg: str = "casual",
        cultural: bool = False,
        cid: int = 0,
        fold_safe: bool | None = None,
    ) -> Vsl2EntryInput:
        nk, norm_pol = _normalize_pair_key(key, src_lang, pol)
        fs = _safe_fold_flag(src_lang, nk, fold_safe)
        flags = make_vsl2_entry_flags(
            accent_fold_safe=fs,
            polarity=norm_pol,
            is_cultural_idiom=cultural,
            register=reg,
            direct_refined=True,
        )
        return Vsl2EntryInput(
            key=nk, target=target, gloss=gloss, entry_flags=flags, concept_id=cid
        )

    golden_specs: dict[
        str, tuple[str, str, list[Vsl2EntryInput], list[Vsl2EntryInput]]
    ] = {
        "ja-ko": (
            "ja",
            "ko",
            [
                mk(
                    "お疲れ様",
                    "수고했어",
                    "ja",
                    gloss="shared work-acknowledgment ritual",
                    reg="honorific",
                    cultural=True,
                    cid=5001,
                ),
                mk(
                    "いただきます",
                    "잘 먹을게",
                    "ja",
                    gloss="pre-meal gratitude",
                    reg="polite",
                    cultural=True,
                    cid=5002,
                ),
                mk(
                    "ただいま",
                    "다녀왔어",
                    "ja",
                    gloss="returning home greeting",
                    reg="casual",
                    cultural=True,
                    cid=5003,
                ),
                mk(
                    "お姉ちゃん",
                    "언니",
                    "ja",
                    gloss="older sister (female speaker)",
                    reg="kinship",
                    cultural=True,
                    cid=5004,
                ),
                mk("マジで？", "진짜?", "ja", pol="question", reg="slang", cid=12),
            ],
            [
                mk(
                    "수고했어",
                    "お疲れ様",
                    "ko",
                    gloss="shared work-acknowledgment ritual",
                    reg="honorific",
                    cultural=True,
                    cid=5001,
                ),
                mk(
                    "잘 먹겠습니다",
                    "いただきます",
                    "ko",
                    gloss="pre-meal gratitude",
                    reg="polite",
                    cultural=True,
                    cid=5002,
                ),
                mk(
                    "다녀왔어",
                    "ただいま",
                    "ko",
                    gloss="returning home greeting",
                    reg="casual",
                    cultural=True,
                    cid=5003,
                ),
                mk(
                    "언니",
                    "お姉ちゃん",
                    "ko",
                    gloss="older sister (female speaker)",
                    reg="kinship",
                    cultural=True,
                    cid=5004,
                ),
                mk(
                    "누나",
                    "お姉ちゃん",
                    "ko",
                    gloss="older sister (male speaker)",
                    reg="kinship",
                    cultural=True,
                    cid=5005,
                ),
                mk("진짜?", "マジで？", "ko", pol="question", reg="slang", cid=12),
            ],
        ),
        "hi-ta": (
            "hi",
            "ta",
            [
                mk(
                    "दीदी",
                    "அக்கா",
                    "hi",
                    gloss="older sister",
                    reg="kinship",
                    cultural=True,
                    cid=5001,
                ),
                mk(
                    "भैया",
                    "அண்ணா",
                    "hi",
                    gloss="older brother",
                    reg="kinship",
                    cultural=True,
                    cid=5002,
                ),
                mk(
                    "हम सब",
                    "நாம",
                    "hi",
                    gloss="inclusive we",
                    reg="casual",
                    cultural=True,
                    cid=5003,
                ),
                mk(
                    "खाना खाया?",
                    "சாப்பிட்டியா?",
                    "hi",
                    pol="question",
                    reg="casual",
                    cid=45,
                ),
            ],
            [
                mk(
                    "அக்கா",
                    "दीदी",
                    "ta",
                    gloss="older sister",
                    reg="kinship",
                    cultural=True,
                    cid=5001,
                ),
                mk(
                    "அண்ணா",
                    "भैया",
                    "ta",
                    gloss="older brother",
                    reg="kinship",
                    cultural=True,
                    cid=5002,
                ),
                mk(
                    "நாம",
                    "हम सब",
                    "ta",
                    gloss="inclusive we",
                    reg="casual",
                    cultural=True,
                    cid=5003,
                ),
                mk(
                    "சும்மா",
                    "बस यूं ही",
                    "ta",
                    gloss="just like that / casually",
                    reg="slang",
                    cultural=True,
                    cid=5004,
                ),
                mk(
                    "சாப்பிட்டியா?",
                    "खाना खाया?",
                    "ta",
                    pol="question",
                    reg="casual",
                    cid=45,
                ),
            ],
        ),
        "es-pt": (
            "es",
            "pt",
            [
                mk(
                    "¿qué onda?",
                    "e aí?",
                    "es",
                    pol="question",
                    reg="slang",
                    cid=10,
                    fold_safe=True,
                ),
                mk(
                    "no puede ser",
                    "não pode ser",
                    "es",
                    reg="casual",
                    cid=1,
                    fold_safe=True,
                ),
                mk("está", "está", "es", reg="casual", cid=99, fold_safe=False),
                mk(
                    "te extraño mucho",
                    "tô com muita saudade",
                    "es",
                    gloss="deep longing",
                    reg="idiom",
                    cultural=True,
                    cid=5001,
                    fold_safe=True,
                ),
            ],
            [
                mk(
                    "saudade",
                    "te extraño mucho",
                    "pt",
                    gloss="untranslatable fond longing",
                    reg="idiom",
                    cultural=True,
                    cid=5001,
                    fold_safe=True,
                ),
                mk(
                    "e aí?",
                    "¿qué onda?",
                    "pt",
                    pol="question",
                    reg="slang",
                    cid=10,
                    fold_safe=True,
                ),
                mk(
                    "não pode ser",
                    "no puede ser",
                    "pt",
                    reg="casual",
                    cid=1,
                    fold_safe=True,
                ),
                mk("foi mal", "mala mía", "pt", reg="casual", cid=2, fold_safe=True),
            ],
        ),
        "ar-tr": (
            "ar",
            "tr",
            [
                mk(
                    "إن شاء الله",
                    "inşallah",
                    "ar",
                    gloss="God willing",
                    reg="idiom",
                    cultural=True,
                    cid=5001,
                ),
                mk(
                    "يعطيك العافية",
                    "kolay gelsin",
                    "ar",
                    gloss="blessing for someone working",
                    reg="polite",
                    cultural=True,
                    cid=5002,
                ),
                mk(
                    "نعيماً",
                    "sıhhatler olsun",
                    "ar",
                    gloss="after haircut or bath",
                    reg="idiom",
                    cultural=True,
                    cid=5003,
                ),
                mk(
                    "سلامتك",
                    "geçmiş olsun",
                    "ar",
                    gloss="get well / after mishap",
                    reg="polite",
                    cultural=True,
                    cid=5004,
                ),
            ],
            [
                mk(
                    "inşallah",
                    "إن شاء الله",
                    "tr",
                    gloss="God willing",
                    reg="idiom",
                    cultural=True,
                    cid=5001,
                    fold_safe=True,
                ),
                mk(
                    "kolay gelsin",
                    "يعطيك العافية",
                    "tr",
                    gloss="blessing for someone working",
                    reg="polite",
                    cultural=True,
                    cid=5002,
                    fold_safe=True,
                ),
                mk(
                    "sıhhatler olsun",
                    "نعيماً",
                    "tr",
                    gloss="after haircut or bath",
                    reg="idiom",
                    cultural=True,
                    cid=5003,
                    fold_safe=True,
                ),
                mk(
                    "geçmiş olsun",
                    "سلامتك",
                    "tr",
                    gloss="get well / after mishap",
                    reg="polite",
                    cultural=True,
                    cid=5004,
                    fold_safe=True,
                ),
            ],
        ),
    }

    encoded_packs: dict[str, dict[str, Any]] = {}
    loaded_packs: dict[str, Vsl2PairPack] = {}
    for pair_id, (a, b, ab, ba) in golden_specs.items():
        raw, gz, pack = compile_pair_entries(a, b, ab, ba)
        loaded_packs[pair_id] = pack
        encoded_packs[pair_id] = {
            "pair": pair_id,
            "lang_a": a,
            "lang_b": b,
            "base64": base64.b64encode(raw).decode("ascii"),
            "raw_bytes": len(raw),
            "raw_sha256": _sha256_bytes(raw),
            "gzip_bytes": len(gz),
            "gzip_sha256": _sha256_bytes(gz),
            "payload_crc32": f"0x{pack.payload_crc32:08x}",
            "ab_count": pack.ab_count,
            "ba_count": pack.ba_count,
        }

    direct_cases: list[dict[str, Any]] = [
        {
            "id": "ja_ko_otsukare",
            "pair": "ja-ko",
            "source_lang": "ja",
            "target_lang": "ko",
            "input": "お疲れ様",
            "expected": "수고했어",
            "expected_cultural": True,
        },
        {
            "id": "ko_ja_sugo",
            "pair": "ja-ko",
            "source_lang": "ko",
            "target_lang": "ja",
            "input": "수고했어!",
            "expected": "お疲れ様!",
            "expected_cultural": True,
        },
        {
            "id": "ja_ko_tadaima",
            "pair": "ja-ko",
            "source_lang": "ja",
            "target_lang": "ko",
            "input": "ただいま",
            "expected": "다녀왔어",
            "expected_cultural": True,
        },
        {
            "id": "ko_ja_nuna_kinship",
            "pair": "ja-ko",
            "source_lang": "ko",
            "target_lang": "ja",
            "input": "누나",
            "expected": "お姉ちゃん",
            "expected_cultural": True,
        },
        {
            "id": "ja_ko_laughter_emoji",
            "pair": "ja-ko",
            "source_lang": "ja",
            "target_lang": "ko",
            "input": "www マジで？ 😂",
            "expected": "www 진짜? 😂",
            "expected_cultural": False,
        },
        {
            "id": "ta_hi_akka_didi",
            "pair": "hi-ta",
            "source_lang": "ta",
            "target_lang": "hi",
            "input": "அக்கா",
            "expected": "दीदी",
            "expected_cultural": True,
        },
        {
            "id": "hi_ta_didi_akka",
            "pair": "hi-ta",
            "source_lang": "hi",
            "target_lang": "ta",
            "input": "दीदी",
            "expected": "அக்கா",
            "expected_cultural": True,
        },
        {
            "id": "ta_hi_inclusive_we",
            "pair": "hi-ta",
            "source_lang": "ta",
            "target_lang": "hi",
            "input": "நாம",
            "expected": "हम सब",
            "expected_cultural": True,
        },
        {
            "id": "ta_hi_question",
            "pair": "hi-ta",
            "source_lang": "ta",
            "target_lang": "hi",
            "input": "சாப்பிட்டியா?",
            "expected": "खाना खाया?",
            "expected_cultural": False,
        },
        {
            "id": "es_pt_folded_alias",
            "pair": "es-pt",
            "source_lang": "es",
            "target_lang": "pt",
            "input": "Que onda? 😂",
            "expected": "E aí? 😂",
            "expected_cultural": False,
        },
        {
            "id": "pt_es_saudade_cap",
            "pair": "es-pt",
            "source_lang": "pt",
            "target_lang": "es",
            "input": "Saudade",
            "expected": "Te extraño mucho",
            "expected_cultural": True,
        },
        {
            "id": "pt_es_question_inverted",
            "pair": "es-pt",
            "source_lang": "pt",
            "target_lang": "es",
            "input": "E aí?",
            "expected": "¿Qué onda?",
            "expected_cultural": False,
        },
        {
            "id": "es_pt_non_fold_esta",
            "pair": "es-pt",
            "source_lang": "es",
            "target_lang": "pt",
            "input": "esta",
            "expected": None,
            "expected_cultural": False,
        },
        {
            "id": "ar_tr_inshallah_alef_fold",
            "pair": "ar-tr",
            "source_lang": "ar",
            "target_lang": "tr",
            "input": "ان شاء الله",
            "expected": "inşallah",
            "expected_cultural": True,
        },
        {
            "id": "tr_ar_kolay_gelsin",
            "pair": "ar-tr",
            "source_lang": "tr",
            "target_lang": "ar",
            "input": "Kolay gelsin!",
            "expected": "يعطيك العافية!",
            "expected_cultural": True,
        },
        {
            "id": "ar_tr_naiman",
            "pair": "ar-tr",
            "source_lang": "ar",
            "target_lang": "tr",
            "input": "نعيماً",
            "expected": "sıhhatler olsun",
            "expected_cultural": True,
        },
        {
            "id": "tr_ar_folded_gecmis",
            "pair": "ar-tr",
            "source_lang": "tr",
            "target_lang": "ar",
            "input": "gecmis olsun",
            "expected": "سلامتك",
            "expected_cultural": True,
        },
        {
            "id": "neg_ja_formal_miss",
            "pair": "ja-ko",
            "source_lang": "ja",
            "target_lang": "ko",
            "input": "会議は明日の午前九時に始まります。",
            "expected": None,
            "expected_cultural": False,
        },
        {
            "id": "neg_ta_formal_miss",
            "pair": "hi-ta",
            "source_lang": "ta",
            "target_lang": "hi",
            "input": "நாளை காலை ஒன்பது மணிக்கு கூட்டம் தொடங்கும்.",
            "expected": None,
            "expected_cultural": False,
        },
    ]

    # Verify every single direct vector against Python reference codec before writing!
    for tc in direct_cases:
        pack = loaded_packs[tc["pair"]]
        hit = pack.lookup_direct(
            tc["input"], source_lang=tc["source_lang"], target_lang=tc["target_lang"]
        )
        if tc["expected"] is None:
            assert hit is None, f"Expected miss for {tc['id']}, got {hit}"
        else:
            assert hit is not None, f"Expected hit for {tc['id']}"
            rec, env = hit
            out = reattach_envelope(env, rec.target, target_lang=tc["target_lang"])
            assert out == tc["expected"], (
                f"{tc['id']}: expected {tc['expected']!r}, got {out!r}"
            )
            assert rec.is_cultural_idiom == tc["expected_cultural"], (
                f"{tc['id']}: cultural flag mismatch"
            )

    doc: dict[str, Any] = {
        "schema": PAIR_VECTORS_SCHEMA,
        "version": 2,
        "vsl2_spec": {
            "endian": "little",
            "magic": "VSL2",
            "header_bytes": VSL2_HEADER_SIZE,
            "record_bytes": VSL2_RECORD_SIZE,
            "header_struct": "<4sHH8s8sIIIIIII12s",
            "record_struct": "<QIHHIHHIHH",
            "crc_range": "data[64:]",
            "flags": {
                "ACCENT_FOLD_SAFE": FLAG_ACCENT_FOLD_SAFE,
                "POLARITY_QUESTION": 1 << 1,
                "POLARITY_EXCLAMATION": 1 << 2,
                "IS_CULTURAL_IDIOM": FLAG_IS_CULTURAL_IDIOM,
                "REGISTER_SHIFT": 4,
                "IS_FOLDED_ALIAS": FLAG_IS_FOLDED_ALIAS,
                "DIRECT_REFINED": FLAG_DIRECT_REFINED,
            },
        },
        "packs": encoded_packs,
        "direct_lookup_cases": direct_cases,
    }
    vectors_out.parent.mkdir(parents=True, exist_ok=True)
    vectors_out.write_text(
        json.dumps(doc, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
    )
    return doc


def build_all_overlays(
    *,
    overlays_dir: Path,
    sources_dir: Path,
    canonical_en_path: Path,
    out_dir: Path,
    catalog_out: Path,
    only_pairs: set[str] | None = None,
    strict: bool = True,
) -> dict[str, Any]:
    """Compile all overlay JSON files in `overlays_dir`, stage `.vsl2`/`.vsl2.gz`, and write catalog."""
    overlay_files = sorted(overlays_dir.glob("*.json")) if overlays_dir.is_dir() else []
    metas: list[dict[str, Any]] = []
    out_dir.mkdir(parents=True, exist_ok=True)

    for path in overlay_files:
        pair_name = path.stem.lower()
        if only_pairs is not None and pair_name not in only_pairs:
            continue
        overlay = json.loads(path.read_text(encoding="utf-8"))
        raw, gz, _pack, meta = compile_pair_from_overlay(
            overlay,
            sources_dir=sources_dir,
            canonical_en_path=canonical_en_path,
            strict=strict,
        )
        pair_dir = out_dir / PAIR_CDN_PREFIX / meta["pair"]
        pair_dir.mkdir(parents=True, exist_ok=True)
        gz_name = Path(meta["remote_path"]).name
        raw_name = gz_name.removesuffix(".gz")
        for stale in pair_dir.glob(f"pair-{meta['pair']}-v2-*.vsl2*"):
            if stale.name not in (raw_name, gz_name):
                stale.unlink()
        (pair_dir / raw_name).write_bytes(raw)
        (pair_dir / gz_name).write_bytes(gz)
        metas.append(meta)

    metas.sort(key=lambda m: m["pair"])
    catalog = {
        "schema": PAIR_CATALOG_SCHEMA,
        "version": 2,
        "generated_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "pair_count": len(metas),
        "direction_count": len(metas) * 2,
        "total_gzip_bytes": sum(m["gzip_bytes"] for m in metas),
        "total_raw_bytes": sum(m["raw_bytes"] for m in metas),
        "pairs": metas,
    }
    catalog_out.parent.mkdir(parents=True, exist_ok=True)
    catalog_out.write_text(
        json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
    )
    return catalog


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Compile and verify VSL2 direct-pair casual packs."
    )
    parser.add_argument("--overlays-dir", type=Path, default=DEFAULT_OVERLAYS_DIR)
    parser.add_argument("--sources-dir", type=Path, default=DEFAULT_SOURCES_DIR)
    parser.add_argument("--canonical-en", type=Path, default=DEFAULT_CANONICAL_EN)
    parser.add_argument("--out-dir", type=Path, required=False)
    parser.add_argument("--catalog-out", type=Path, default=DEFAULT_CATALOG_OUT)
    parser.add_argument("--vectors-out", type=Path, default=DEFAULT_VECTORS_OUT)
    parser.add_argument(
        "--pairs",
        type=str,
        default="",
        help="Comma-separated canonical pair IDs to build.",
    )
    parser.add_argument("--write-vectors", action="store_true")
    parser.add_argument("--no-strict", action="store_true")
    args = parser.parse_args()

    if args.write_vectors:
        vdoc = generate_pair_golden_vectors(args.vectors_out)
        print(
            f"Wrote {len(vdoc['packs'])} golden VSL2 packs and "
            f"{len(vdoc['direct_lookup_cases'])} direct lookup vectors to {args.vectors_out}"
        )

    if args.out_dir is not None:
        only = {p.strip().lower() for p in args.pairs.split(",") if p.strip()} or None
        catalog = build_all_overlays(
            overlays_dir=args.overlays_dir,
            sources_dir=args.sources_dir,
            canonical_en_path=args.canonical_en,
            out_dir=args.out_dir,
            catalog_out=args.catalog_out,
            only_pairs=only,
            strict=not args.no_strict,
        )
        print(
            f"Compiled {catalog['pair_count']} VSL2 bidirectional pairs "
            f"({catalog['direction_count']} directions): "
            f"raw={catalog['total_raw_bytes']:,} B, gzip={catalog['total_gzip_bytes']:,} B"
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
