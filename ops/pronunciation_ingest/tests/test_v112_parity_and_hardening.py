"""Comprehensive tests for v1.1.2 3-way normalizer parity, native-script gate, CDN versioning, DOM hardening, and protocol vectors."""

from __future__ import annotations

import base64
import hashlib
import json
import re
from pathlib import Path

import pytest

from ops.pronunciation_ingest.bunny_upload import (
    CACHE_CONTROL_CATALOG,
    CACHE_CONTROL_IMMUTABLE_ASSET,
    CACHE_CONTROL_MUTABLE_ASSET,
    BunnyVoicesConfig,
    cache_control_for_cdn_path,
    collect_cdn_upload_files,
    is_immutable_cdn_path,
    upload_cdn_tree,
)
from ops.pronunciation_ingest.catalog import (
    CatalogValidationError,
    merge_catalog,
    validate_catalog_manifest_parity,
)
from ops.pronunciation_ingest.downloader import is_language_pack_complete
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import (
    AudioCandidate,
    ConditionedClip,
    PackFlags,
    TermEntry,
)
from ops.pronunciation_ingest.normalizer import (
    canonical_lang_code,
    canonicalize_language,
    normalize_term,
    split_compound_fallback,
)
from ops.pronunciation_ingest.preselector import preselect_candidates
from ops.pronunciation_ingest.script_filter import (
    NON_LATIN_SCRIPT_LANGUAGES,
    is_native_script_term,
)
from ops.pronunciation_ingest.selector import select_pack_terms
from ops.pronunciation_ingest.sources.commons_studio import (
    load_commons_studio_candidates,
)
from ops.pronunciation_ingest.sources.commons_studio_catalog import (
    build_wiktionary_probe_titles,
    parse_studio_single_word_titles,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav
from ops.pronunciation_ingest.vpack_writer import (
    VpackErrorCode,
    VpackFormatError,
    build_core_pack,
    build_privacy_buckets,
    serialize_vpack,
)
from ops.pronunciation_ingest.zipf_metrics import compute_cdn_zipf_report

REPO_ROOT = Path(__file__).resolve().parents[3]
_VALID_OPUS = (
    b"OggS" + b"\x00" * 24 + b"OpusHead" + b"\x00" * 32 + b"OpusTags" + b"\x00" * 64
)


def _make_clip(lang: str, key: str, *, speaker: str = "NativeSpk") -> ConditionedClip:
    return ConditionedClip(
        lang=lang,
        canonical_key=key,
        display_text=key,
        speaker_name=speaker,
        source_id="lingualibre",
        license_id=int(LicenseId.CC_BY_SA_4_0),
        source_url=f"https://commons.wikimedia.org/wiki/File:{lang}-{key}.ogg",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug=f"{lang}-{key}.ogg",
        region_tag=lang,
        opus_bytes=_VALID_OPUS,
        duration_ms=480,
        speech_start_ms=40,
        speech_end_ms=440,
        lufs=-16.0,
        f0_median_hz=150.0,
        rms_dbfs=-18.0,
        snr_db=28.0,
        quality_score=0.92,
    )


def test_normalizer_language_aliases_and_turkic_case_folding() -> None:
    alias_pairs = {
        "iw": "he",
        "iw-IL": "he",
        "in": "id",
        "in-ID": "id",
        "nb": "no",
        "nb-NO": "no",
        "nn": "no",
        "nn-NO": "no",
        "fil": "tl",
        "fil-PH": "tl",
        "mo": "ro",
        "cmn": "zh",
        "cmn-Hans-CN": "zh",
        "yue": "zh",
        "wuu": "zh",
    }
    for raw, expected in alias_pairs.items():
        assert canonical_lang_code(raw) == expected
        assert canonicalize_language(raw) == expected

    for lang in ("tr", "az"):
        assert normalize_term("İçin", lang) == "için"
        assert normalize_term("Işık", lang) == "ışık"
        assert normalize_term("Ilık", lang) == "ılık"
        assert normalize_term("İSTANBUL", lang) == "istanbul"
        assert normalize_term("İNGİLİZCE", lang) == "ingilizce"
        assert normalize_term("I\u0307çin", lang) == "için"
        assert normalize_term("i\u0307çin", lang) == "için"

    # Non-Turkic languages keep standard ASCII 'I' -> 'i'.
    assert normalize_term("ISLAND", "en") == "island"


def test_normalizer_greek_hebrew_cyrillic_persian_urdu_and_indic_rules() -> None:
    # Greek final sigma (including lunate sigma U+03F9 and pre-hyphen position).
    assert normalize_term("ΚΟΣΜΟΣ", "el") == "κοσμος"
    assert normalize_term("ΟΔΟΣ-Α", "el") == "οδος-α"
    assert normalize_term("ΣΕΙΣΜΟΣ", "el") == "σεισμος"
    assert normalize_term("ϹΟϹ", "el") == "σος"
    assert normalize_term("Σ", "el") == "σ"
    assert normalize_term("Α-Σ", "el") == "α-σ"
    assert normalize_term("ΦΏΣ", "el") == "φώς"
    assert split_compound_fallback("ΟΔΟΣ-Α", "el") == ["οδος", "α"]

    # Hebrew niqqud/cantillation strip + word-internal geresh/gershayim.
    assert normalize_term("שָׁלוֹם", "he") == "שלום"
    assert normalize_term("שָׁלוֹם", "iw") == "שלום"
    assert normalize_term("\ufb2a", "he") == "ש"
    assert normalize_term("צ׳יפס", "he") == "צ׳יפס"
    assert normalize_term("צה״ל", "he") == "צה״ל"
    assert normalize_term("׳צה״ל״", "he") == "צה״ל"
    assert normalize_term("שָׁלוֹם׳", "he") == "שלום"

    # Russian & Cyrillic Slavic combining acute stress stripping.
    for lang in ("ru", "uk", "be", "bg", "sr", "mk"):
        assert normalize_term("молоко\u0301", lang) == "молоко"
        assert normalize_term("приве\u0301т", lang) == "привет"
        assert normalize_term("О\u0301блако", lang) == "облако"
        assert normalize_term("Ёжик", lang) == "ёжик"
    assert normalize_term("Ѓорѓи", "mk") == "ѓорѓи"
    assert normalize_term("café", "ru") == "café"

    # Persian & Urdu diacritics/tatweel strip, Arabic ي/ك -> ی/ک folding, ZWNJ handling.
    for lang in ("fa", "ur"):
        assert normalize_term("می\u200cروم", lang) == "می\u200cروم"
        assert normalize_term("آن\u200cها", lang) == "آن\u200cها"
        assert normalize_term("يك", lang) == "یک"
        assert normalize_term("می\u200c\u200cروم", lang) == "می\u200cروم"
        assert normalize_term("\u200cمی\u200cروم\u200c", lang) == "می\u200cروم"
        assert normalize_term("مِـی\u200cرَوَم", lang) == "می\u200cروم"
        assert normalize_term("\u0640\u200cمی", lang) == "می"

    # Malayalam & Indic ZWJ/ZWNJ preservation (including trailing virama + ZWJ chillu).
    assert normalize_term("അവന്\u200d", "ml") == "അവന്\u200d"
    assert normalize_term("അവന്\u200d!", "ml") == "അവന്\u200d"
    assert normalize_term("അവന്\u200dറെ", "ml") == "അവന്\u200dറെ"
    assert normalize_term("അവന്\u200d\u200d", "ml") == "അവന്\u200d"
    assert normalize_term("\u200dഅവന്\u200dറെ\u200c", "ml") == "അവന്\u200dറെ"
    assert normalize_term("അവൻ\u200d", "ml") == "അവൻ"
    assert normalize_term("क्\u200dष", "hi") == "क्\u200dष"
    assert normalize_term("क्\u200cष", "hi") == "क्\u200cष"
    assert normalize_term("क्\u200d", "hi") == "क्\u200d"
    assert normalize_term("कम\u200d", "hi") == "कम"


def test_strict_native_script_filter_predicate_and_all_pipeline_layers(
    tmp_path: Path,
) -> None:
    required_non_latin = {
        "th",
        "ja",
        "zh",
        "ar",
        "ko",
        "he",
        "ru",
        "uk",
        "be",
        "bg",
        "el",
        "fa",
        "ur",
        "hi",
        "bn",
        "ta",
        "te",
        "kn",
        "ml",
        "mr",
        "ka",
        "hy",
        "am",
        "my",
        "km",
        "lo",
    }
    assert required_non_latin.issubset(NON_LATIN_SCRIPT_LANGUAGES)

    sample_native = {
        "th": "สวัสดี",
        "ja": "食べる",
        "zh": "你好",
        "ar": "مرحبا",
        "ko": "감사합니다",
        "he": "שלום",
        "ru": "привет",
        "uk": "привіт",
        "be": "прывітанне",
        "bg": "здравей",
        "el": "κοσμος",
        "fa": "می\u200cروم",
        "ur": "کتاب",
        "hi": "नमस्ते",
        "bn": "বাংলা",
        "ta": "வணக்கம்",
        "te": "నమస్కారం",
        "kn": "ನಮಸ್ಕಾರ",
        "ml": "അവന്\u200d",
        "mr": "नमस्कार",
        "ka": "გამარჯობა",
        "hy": "բարև",
        "am": "ሰላም",
        "my": "မင်္ဂလာပါ",
        "km": "សួស្តី",
        "lo": "ສະບາຍດີ",
    }
    for lang, native_word in sample_native.items():
        assert is_native_script_term(native_word, lang) is True, lang
        assert is_native_script_term("faa4laep3", lang) is False, lang
        assert is_native_script_term("english", lang) is False, lang
        assert is_native_script_term("tokyo", lang) is False, lang
        assert is_native_script_term("12345", lang) is False, lang

    # Mixed native + ASCII loanwords remain allowed; bare punctuation/tatweel rejected.
    assert is_native_script_term("Tシャツ", "ja") is True
    assert is_native_script_term("؟", "ar") is False
    assert is_native_script_term("\u0640", "ar") is False
    # Latin & digraphic Serbian accept Latin script.
    assert is_native_script_term("hello", "en") is True
    assert is_native_script_term("beograd", "sr") is True
    assert is_native_script_term("београд", "sr") is True

    # 1. Commons Studio title parser & Wiktionary probe builder reject ASCII junk for Thai!
    parsed = parse_studio_single_word_titles(
        [
            "File:Th-faa4laep3.ogg",
            "File:Th-english.ogg",
            "File:Th-tokyo.ogg",
            "File:Th-สวัสดี.ogg",
            "File:LL-Q9217 (tha)-Spk1-ขอบคุณ.wav",
            "File:LL-Q9217 (tha)-Spk1-bangkok.wav",
        ],
        "th",
    )
    assert {e.canonical_key for e in parsed} == {"สวัสดี", "ขอบคุณ"}
    probes = build_wiktionary_probe_titles("th", ["faa4laep3", "tokyo", "สวัสดี"])
    assert [w for w, _ in probes] == ["สวัสดี"]

    # 2. Commons Studio local manifest loader rejects ASCII junk for Thai!
    th_dir = tmp_path / "studio" / "th"
    audio_dir = th_dir / "04_audio"
    audio_dir.mkdir(parents=True)
    wav_good = write_speech_like_wav(audio_dir / "good.wav")
    wav_junk = write_speech_like_wav(audio_dir / "junk.wav")
    manifest_rows = [
        {
            "lang": "th",
            "canonical_key": "faa4laep3",
            "display_text": "faa4laep3",
            "speaker_name": "ThSpk",
            "raw_license": "CC-BY-SA-4.0",
            "local_audio_path": f"04_audio/{wav_junk.name}",
            "slug": "Th-faa4laep3.ogg",
        },
        {
            "lang": "th",
            "canonical_key": "สวัสดี",
            "display_text": "สวัสดี",
            "speaker_name": "ThSpk",
            "raw_license": "CC-BY-SA-4.0",
            "local_audio_path": f"04_audio/{wav_good.name}",
            "slug": "Th-สวัสดี.ogg",
        },
    ]
    (th_dir / "04_manifest.jsonl").write_text(
        "\n".join(json.dumps(r, ensure_ascii=False) for r in manifest_rows) + "\n",
        encoding="utf-8",
    )
    loaded = load_commons_studio_candidates("th", tmp_path / "studio")
    assert [c.canonical_key for c in loaded] == ["สวัสดี"]

    # 3. Preselector rejects ASCII junk for ja/zh/ar/th!
    cand_junk = AudioCandidate(
        lang="ja",
        display_text="tokyo",
        canonical_key="tokyo",
        speaker_name="JaSpk",
        source_id="lingualibre",
        raw_license="CC-BY-4.0",
        source_url="https://commons.wikimedia.org/wiki/File:Ja-tokyo.ogg",
        slug="Ja-tokyo.ogg",
    )
    cand_good = AudioCandidate(
        lang="ja",
        display_text="東京",
        canonical_key="東京",
        speaker_name="JaSpk",
        source_id="lingualibre",
        raw_license="CC-BY-4.0",
        source_url="https://commons.wikimedia.org/wiki/File:Ja-東京.ogg",
        slug="Ja-東京.ogg",
    )
    presel = preselect_candidates(
        "ja",
        [(cand_junk, LicenseId.CC_BY_4_0), (cand_good, LicenseId.CC_BY_4_0)],
    )
    assert [c.canonical_key for c in presel.selected_candidates] == ["東京"]

    # 4. Selector, vpack_writer, and fail-closed vpack_serializer enforce native script!
    clip_good = _make_clip("th", "สวัสดี")
    clip_junk = _make_clip("th", "faa4laep3")
    ranker = SurfaceFrequencyRanker("th", use_wordfreq=False)
    sel = select_pack_terms("th", [clip_junk, clip_good], ranker)
    assert [t.canonical_key for t in sel.core_terms] == ["สวัสดี"]

    term_good = TermEntry(
        lang="th", canonical_key="สวัสดี", display_text="สวัสดี", clips=[clip_good]
    )
    term_junk = TermEntry(
        lang="th",
        canonical_key="faa4laep3",
        display_text="faa4laep3",
        clips=[clip_junk],
    )
    with pytest.raises(VpackFormatError) as exc_info:
        serialize_vpack(lang="th", terms=[term_junk], flags=PackFlags.CORE)
    assert exc_info.value.code == VpackErrorCode.INVALID_TERM_RECORD

    pack_out = tmp_path / "pack_th"
    _core_p, _not_p, verifier = build_core_pack(
        pack_out / "v1" / "th", lang="th", terms=[term_junk, term_good]
    )
    assert [t.canonical_key for t in verifier.all_terms()] == ["สวัสดี"]
    b_rep = build_privacy_buckets(pack_out, lang="th", terms=[term_junk, term_good])
    assert b_rep.total_terms == 1


def test_versioned_cdn_filenames_monotonic_pack_rev_and_safe_cache_control(
    tmp_path: Path,
) -> None:
    # 1. Exact Cache-Control policy: NEVER `immutable` on unversioned mutable paths!
    assert is_immutable_cdn_path("v1/es/es-core-v1-a1b2c3d4.vpack") is True
    assert is_immutable_cdn_path("v1/es/bloom-v1-01234567.bin") is True
    assert is_immutable_cdn_path("v1/es/es-core-v1.vpack") is False
    assert is_immutable_cdn_path("v1/es/bloom-v1.bin") is False
    assert is_immutable_cdn_path("v1/es/b/0a.vpack") is False
    assert is_immutable_cdn_path("v1/catalog-v1.json") is False

    assert (
        cache_control_for_cdn_path("v1/es/es-core-v1-a1b2c3d4.vpack")
        == CACHE_CONTROL_IMMUTABLE_ASSET
    )
    assert (
        cache_control_for_cdn_path("v1/es/bloom-v1-01234567.bin")
        == CACHE_CONTROL_IMMUTABLE_ASSET
    )
    assert (
        cache_control_for_cdn_path("v1/es/es-core-v1.vpack")
        == CACHE_CONTROL_MUTABLE_ASSET
    )
    assert (
        cache_control_for_cdn_path("v1/es/bloom-v1.bin") == CACHE_CONTROL_MUTABLE_ASSET
    )
    assert cache_control_for_cdn_path("v1/es/b/0a.vpack") == CACHE_CONTROL_MUTABLE_ASSET
    assert cache_control_for_cdn_path("v1/catalog-v1.json") == CACHE_CONTROL_CATALOG

    # 2. Build shard v1 -> merge -> rebuild shard with new term -> re-merge into same unified dir.
    def _write_es_shard(root: Path, words: list[str]) -> None:
        entries = [
            TermEntry(
                lang="es",
                canonical_key=w,
                display_text=w,
                clips=[_make_clip("es", w)],
            )
            for w in words
        ]
        build_core_pack(root / "v1" / "es", lang="es", terms=entries[:1])
        build_privacy_buckets(
            root,
            lang="es",
            terms=entries[1:],
            extra_notice_clips=[c for e in entries[:1] for c in e.clips],
        )

    shard_v1 = tmp_path / "shard_v1"
    _write_es_shard(shard_v1, ["hola", "gracias"])
    unified = tmp_path / "unified"
    merge_catalog([shard_v1], unified, copy_assets=True)

    cat1 = json.loads((unified / "v1" / "catalog-v1.json").read_text(encoding="utf-8"))
    es1 = cat1["languages"][0]
    assert es1["pack_rev"] == 1
    core1_rel = es1["core_pack"]["path"]
    bloom1_rel = es1["bloom"]["path"]
    assert core1_rel == f"v1/es/es-core-v1-{es1['core_pack']['sha256'][:8]}.vpack"
    assert bloom1_rel == f"v1/es/bloom-v1-{es1['bloom']['sha256'][:8]}.bin"
    assert es1["buckets"]["url_template"] == "v1/es/b/{bucket_hex}.vpack"

    # Versioned tree passes `is_language_pack_complete` and `compute_cdn_zipf_report`!
    ok, term_cnt, _bytes = is_language_pack_complete(unified, "es")
    assert ok is True and term_cnt == 1
    zrep = compute_cdn_zipf_report(unified)
    assert zrep["summary"]["languages_evaluated"] == 1  # type: ignore[index]

    # Tampered versioned filename hash MUST fail parity validation!
    bad_hash_name = json.loads(json.dumps(cat1))
    bad_hash_name["languages"][0]["core_pack"]["path"] = (
        "v1/es/es-core-v1-deadbeef.vpack"
    )
    with pytest.raises(CatalogValidationError, match="hash mismatch"):
        validate_catalog_manifest_parity(bad_hash_name)

    # Re-merging identical content preserves pack_rev == 1.
    merge_catalog([shard_v1], unified, copy_assets=True)
    cat_same = json.loads(
        (unified / "v1" / "catalog-v1.json").read_text(encoding="utf-8")
    )
    assert cat_same["languages"][0]["pack_rev"] == 1

    # Re-merging UPDATED content emits NEW sha8 filenames, cleans old ones, and bumps pack_rev -> 2!
    shard_v2 = tmp_path / "shard_v2"
    _write_es_shard(shard_v2, ["buenos", "gracias", "amigo"])
    merge_catalog([shard_v2], unified, copy_assets=True)

    cat2 = json.loads((unified / "v1" / "catalog-v1.json").read_text(encoding="utf-8"))
    es2 = cat2["languages"][0]
    assert es2["pack_rev"] == 2
    assert es2["core_pack"]["path"] != core1_rel
    assert es2["bloom"]["path"] != bloom1_rel
    assert not (unified / core1_rel).exists()
    assert not (unified / bloom1_rel).exists()
    assert (unified / es2["core_pack"]["path"]).is_file()
    assert (unified / es2["bloom"]["path"]).is_file()

    # Orphaned unreferenced core pack in v1/es/ is skipped by collect_cdn_upload_files!
    orphan = unified / "v1" / "es" / "es-core-v1.vpack"
    orphan.write_bytes(b"stale-orphan")
    collected, _cat_p = collect_cdn_upload_files(unified)
    collected_rels = {rel for rel, _ in collected}
    assert "v1/es/es-core-v1.vpack" not in collected_rels
    assert es2["core_pack"]["path"] in collected_rels
    orphan.unlink()

    # Unversioned in-place upload (`copy_assets=False`) NEVER sends `immutable`!
    merge_catalog([shard_v1], shard_v1, copy_assets=False)
    cfg = BunnyVoicesConfig(
        storage_zone="vipi-voices",
        storage_password="secret",
        account_api_key="acct",
        pull_zone_id="999",
    )
    seen_headers: dict[str, str] = {}

    def _tx(
        method: str,
        url: str,
        headers: dict[str, str],
        _body: bytes | None,
        _timeout: float,
    ) -> tuple[int, bytes]:
        if method == "GET":
            return 200, b"[]"
        if method == "PUT":
            seen_headers[url] = headers["Cache-Control"]
            return 201, b"{}"
        return 200, b""

    upload_cdn_tree(shard_v1, cfg, concurrency=2, transport=_tx)
    for url, cc in seen_headers.items():
        assert "immutable" not in cc, (url, cc)
        if url.endswith("/v1/catalog-v1.json"):
            assert cc == CACHE_CONTROL_CATALOG
        else:
            assert cc == CACHE_CONTROL_MUTABLE_ASSET


def test_browser_dom_hardening_and_groups_v2_a_p0_1_vectors() -> None:
    dom_js = (REPO_ROOT / "data" / "browser" / "vipi-immersion-dom.js").read_text(
        encoding="utf-8"
    )
    assert "nodeValue" in dom_js
    for forbidden in (
        "innerHTML",
        "outerHTML",
        "insertAdjacentHTML",
        "document.write",
        "useBlockSlotsForInlineLinks",
        "applyBlockSlotTranslation",
        "enqueueBlockWithInlineSlots",
    ):
        assert not re.search(rf"\b{re.escape(forbidden)}\b", dom_js), forbidden

    # Verify Groups v2 A-P0-1 adversarial vectors and cryptographic roster hashes.
    g_data = json.loads(
        (REPO_ROOT / "qa" / "protocol" / "groups-v2-vectors-v1.json").read_text(
            encoding="utf-8"
        )
    )
    by_name = {v["name"]: v for v in g_data["compact_control_invalid_vectors"]}
    for expected_name, expected_err in (
        ("non_admin_remove_carrying_title_key", "invalid_title_key"),
        ("admin_remove_carrying_title_key", "invalid_title_key"),
        ("admin_role_changed_carrying_title_key", "invalid_title_key"),
        ("control_epoch_exceeds_envelope_epoch", "invalid_epoch"),
    ):
        assert expected_name in by_name, expected_name
        vec = by_name[expected_name]
        assert vec["expected_error"] == expected_err
        roster = vec["current_roster"]
        ctrl = vec["control"]
        assert ctrl["prev_roster_hash"] == _compute_roster_hash_b64(
            roster["group_id"], roster["revision"], roster["members"]
        )
        if expected_name == "control_epoch_exceeds_envelope_epoch":
            assert vec["envelope_epoch"] == 5
            assert ctrl["epoch"] > vec["envelope_epoch"]
        else:
            assert ctrl["title_key_b64"] is not None
            assert len(base64.b64decode(ctrl["title_key_b64"])) == 32

    # Verify wire-vectors-v1.json E-P0-2 invite-link tolerance & schema integrity.
    w_data = json.loads(
        (REPO_ROOT / "qa" / "protocol" / "wire-vectors-v1.json").read_text(
            encoding="utf-8"
        )
    )
    inv = w_data["friend_invitation_link"]
    assert (
        "https://api.mambovipi.app/invite/maya_chen?ref=evil"
        not in inv["rejected_links"]
    )
    valid_urls = [entry["url"] for entry in inv["valid_links"]]
    assert any("?fbclid=" in u for u in valid_urls)
    assert any("?igsh=" in u for u in valid_urls)
    assert any("?utm_source=instagram" in u for u in valid_urls)
    assert any("#" in u for u in valid_urls)
    assert any(u.endswith("/maya_chen/") for u in valid_urls)
    assert any(u.startswith("HTTPS://API.MAMBOVIPI.APP/") for u in valid_urls)
    token_entries = inv["valid_token_links"]
    assert any(
        e["url"].startswith("co.fallsoft.vipi://invite/join/") for e in token_entries
    )
    for e in token_entries:
        assert re.fullmatch(r"[A-Za-z0-9_-]{43}", e["expected_token"])


def _compute_roster_hash_b64(
    group_id: str, revision: int, members: list[dict[str, str]]
) -> str:
    gid = group_id.strip().lower()
    rows = sorted((m["user_id"].strip().lower(), m["role"]) for m in members)
    payload = f"vipi-group-roster-v2\n{gid}\n{revision}\n" + "".join(
        f"{uid}:{role}\n" for uid, role in rows
    )
    return base64.b64encode(hashlib.sha256(payload.encode("utf-8")).digest()).decode(
        "ascii"
    )
