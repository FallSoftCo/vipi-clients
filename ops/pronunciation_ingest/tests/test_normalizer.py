"""Tests for 11-language canonical normalization, hashing, and k~=100 bucket routing."""

from __future__ import annotations

import hashlib
import unicodedata

import pytest

from ops.pronunciation_ingest.normalizer import (
    arabic_hamza_folded,
    bucket_count_for_catalog,
    bucket_hex,
    bucket_id_for_hash,
    canonical_lang_code,
    compute_key_hash64,
    normalize_region_tag,
    normalize_term,
)


@pytest.mark.parametrize(
    ("raw", "expected"),
    [
        ("spa", "es"),
        ("ES-MX", "es"),
        ("fra", "fr"),
        ("deu", "de"),
        ("cmn", "zh"),
        ("ara", "ar"),
        ("arz", "ar"),
        ("arq", "ar"),
        ("swa", "sw"),
        ("swh", "sw"),
        ("jpn", "ja"),
        ("kor", "ko"),
        ("por", "pt"),
        ("ita", "it"),
        ("eng", "en"),
    ],
)
def test_canonical_lang_code_mapping(raw: str, expected: str) -> None:
    assert canonical_lang_code(raw) == expected


def test_arabic_tashkeel_tatweel_and_alef_normalization() -> None:
    # Voweled Lingua Libre entries match unvoweled chat text (aligned with VipiCore/:core)!
    assert normalize_term("نَعَم", "ar") == "نعم"
    assert normalize_term("شُكْرًا", "ar") == "شكرا"
    assert normalize_term("كِتَـابٌ", "ar") == "كتاب"
    assert normalize_term("أَهْلًا", "ar") == "اهلا"
    assert normalize_term("إِنْشَاء", "ar") == "انشاء"
    assert normalize_term("آخِر", "ar") == "اخر"
    assert normalize_term("مَرْحَبًا!", "ar") == "مرحبا"
    assert arabic_hamza_folded("مـَـدْرَسَـة") == "مدرسه"


def test_latin_contractions_diacritics_and_german_eszett() -> None:
    assert normalize_term("  Cafetería! ", "es") == "cafetería"
    assert normalize_term("L’eau", "fr") == "l'eau"
    assert normalize_term("C'est", "fr") == "c'est"
    assert normalize_term("don’t", "en") == "don't"
    assert normalize_term("Über", "de") == "über"
    assert normalize_term("Straße", "de") == "straße"
    assert normalize_term("¿Cómo   estás?", "es") == "cómo estás"


def test_korean_hangul_nfc_and_cjk_preservation() -> None:
    nfd_hangul = unicodedata.normalize("NFD", "감사합니다")
    assert nfd_hangul != "감사합니다"
    norm = normalize_term(nfd_hangul, "ko")
    assert norm == "감사합니다"
    assert unicodedata.is_normalized("NFC", norm)
    assert normalize_term("  食べます。 ", "ja") == "食べます"
    assert normalize_term("吃饭", "zh") == "吃饭"


def test_region_normalization() -> None:
    assert normalize_region_tag("en_uk", "en") == "en-GB"
    assert normalize_region_tag("es_mx", "es") == "es-MX"
    assert normalize_region_tag("Sw-ke", "sw") == "sw-KE"
    assert normalize_region_tag(None, "arz") == "ar-EG"
    assert normalize_region_tag("CA", "fr") == "fr-CA"


def test_key_hash64_and_bucket_routing_exact_spec() -> None:
    h = compute_key_hash64("es", "cafetería")
    expected_digest = hashlib.sha256("es:cafetería".encode("utf-8")).digest()
    assert h == int.from_bytes(expected_digest[:8], "big")

    assert bucket_count_for_catalog(50_000, target_k=100) == 512
    assert bucket_count_for_catalog(25_000, target_k=100) == 256
    assert bucket_count_for_catalog(10_000, target_k=100) == 128
    assert bucket_count_for_catalog(500, target_k=100, min_buckets=64) == 64

    bid_256 = bucket_id_for_hash(h, 256)
    assert bid_256 == expected_digest[0]
    assert bucket_hex(bid_256, 256) == f"{expected_digest[0]:02x}"

    bid_512 = bucket_id_for_hash(h, 512)
    assert 0 <= bid_512 < 512
    assert len(bucket_hex(bid_512, 512)) == 3
