"""Tests for bigger Core/Stage 2 budgets, surgical Zipf head-gap fill, cv_extracted,
merge-catalog `--min-terms` quality gate, and exact Zipf token-mass coverage metrics."""

from __future__ import annotations

import json
import urllib.parse
from pathlib import Path

import pytest

from ops.pronunciation_ingest.bunny_upload import collect_cdn_upload_files
from ops.pronunciation_ingest.catalog import (
    DEFAULT_MAX_CORE_BYTES,
    MAX_ALLOWED_CORE_BYTES,
    MAX_CORE_PACK_BYTES,
    CatalogValidationError,
    merge_catalog,
    validate_catalog_manifest_parity,
)
from ops.pronunciation_ingest.catalog_merge import _infer_num_buckets
from ops.pronunciation_ingest.cli import (
    build_parser,
    main as cli_main,
    run_build_pipeline,
)
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import (
    AudioCandidate,
    ClipFlags,
    ConditionedClip,
    TermEntry,
)
from ops.pronunciation_ingest.normalizer import bucket_count_for_catalog
from ops.pronunciation_ingest.orchestrator import (
    DEFAULT_INGEST_SOURCES,
    collect_and_preselect_language,
    run_multi_language_ingest,
)
from ops.pronunciation_ingest.preselector import _SOURCE_PRIORITY, preselect_candidates
from ops.pronunciation_ingest.sources import (
    PoliteHttpClient,
    load_cv_extracted_candidates,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav
from ops.pronunciation_ingest.vpack_reader import VpackVerifier
from ops.pronunciation_ingest.vpack_writer import build_privacy_buckets
from ops.pronunciation_ingest.zipf_metrics import compute_language_zipf_coverage

_FAKE_OPUS = (
    b"OggS" + b"\x00" * 24 + b"OpusHead" + b"\x00" * 32 + b"OpusTags" + b"\x00" * 64
)


def _write_wikipa_arrow_shard(path: Path, rows: list[dict[str, object]]) -> None:
    pa, pa_ipc = pytest.importorskip("pyarrow"), pytest.importorskip("pyarrow.ipc")
    str_t, list_str = pa.string(), pa.list_(pa.string())
    schema = pa.schema(
        [
            ("audio", pa.struct([("bytes", pa.binary()), ("path", str_t)])),
            ("lexical_item", str_t),
            ("IPA_transcription_broad", list_str),
            ("IPA_transcription_narrow", list_str),
            ("dialects_broad", list_str),
            ("dialects_narrow", list_str),
            ("speaker_username", str_t),
            ("speaker_id", str_t),
            ("speaker_residence", list_str),
            ("language", str_t),
        ]
    )
    with pa.OSFile(str(path), "wb") as sink, pa_ipc.new_stream(sink, schema) as writer:
        cols = {f.name: [r.get(f.name) for r in rows] for f in schema}
        writer.write_batch(pa.RecordBatch.from_pydict(cols, schema=schema))


def _wikipa_row(
    item: str, lang: str, audio_bytes: bytes, speaker: str
) -> dict[str, object]:
    return {
        "audio": {"bytes": audio_bytes, "path": f"{item}.wav"},
        "lexical_item": item,
        "IPA_transcription_broad": None,
        "IPA_transcription_narrow": None,
        "dialects_broad": None,
        "dialects_narrow": None,
        "speaker_username": speaker,
        "speaker_id": "https://lingualibre.org/entity/Q101",
        "speaker_residence": [],
        "language": lang,
    }


def _make_stage2_term(lang: str, key: str, opus_size: int = 160) -> TermEntry:
    payload = _FAKE_OPUS + b"\x01" * max(0, opus_size - len(_FAKE_OPUS))
    clip = ConditionedClip(
        lang=lang,
        canonical_key=key,
        display_text=key,
        speaker_name="Marreromarco",
        source_id="lingualibre",
        license_id=int(LicenseId.CC_BY_SA_4_0),
        source_url=f"https://commons.wikimedia.org/wiki/File:{key}.wav",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug=f"{key}.wav",
        region_tag=f"{lang}-MX",
        opus_bytes=payload,
        duration_ms=420,
        speech_start_ms=20,
        speech_end_ms=380,
        lufs=-16.0,
        f0_median_hz=135.0,
        rms_dbfs=-18.0,
        snr_db=28.0,
    )
    return TermEntry(lang=lang, canonical_key=key, display_text=key, clips=[clip])


def test_bigger_core_pack_budget_defaults_and_validation(tmp_path: Path) -> None:
    assert DEFAULT_MAX_CORE_BYTES == 23_500_000
    assert MAX_ALLOWED_CORE_BYTES == 24_000_000
    assert MAX_CORE_PACK_BYTES == 25_000_000

    parser = build_parser()
    build_args = parser.parse_args(
        ["build", "--lang", "es", "--output-dir", str(tmp_path / "b")]
    )
    assert build_args.max_core_bytes == 23_500_000
    assert build_args.max_core_terms == 10_000
    assert build_args.target_k == 80

    ing_args = parser.parse_args(
        ["ingest", "--langs", "es", "--output-dir", str(tmp_path / "i")]
    )
    assert ing_args.max_core_bytes == 23_500_000
    assert ing_args.max_core_terms == 10_000
    assert ing_args.max_stage2_terms == 40_000
    assert ing_args.zipf_head_fill_top == 2000
    assert "cv_extracted" in DEFAULT_INGEST_SOURCES

    # Values > 24_000_000 or <= 64 are rejected cleanly before doing any work.
    with pytest.raises(ValueError, match="max_core_bytes"):
        run_build_pipeline(
            lang="es",
            candidates=[],
            output_dir=tmp_path / "bad_hi",
            max_core_bytes=24_000_001,
            workers=1,
        )
    with pytest.raises(ValueError, match="max_core_bytes"):
        run_multi_language_ingest(
            langs=["es"],
            output_dir=tmp_path / "bad_ing",
            cache_dir=tmp_path / "cache",
            build_fn=run_build_pipeline,
            max_core_bytes=24_500_000,
        )

    # Manifest parity accepts Core Packs up to 24 MB (inside 25 MB Android+iOS parser cap)
    # and rejects > 25_000_000.
    valid_manifest: dict[str, object] = {
        "schema_version": 1,
        "cdn_base_url": "https://voices.mambovipi.app",
        "languages": [
            {
                "lang": "es",
                "pack_rev": 1,
                "core_pack": {
                    "path": "v1/es/es-core-v1.vpack",
                    "bytes": 24_000_000,
                    "sha256": "a" * 64,
                    "terms": 9500,
                    "clips": 10000,
                    "speakers": 12,
                },
                "buckets": {
                    "num_buckets": 512,
                    "total_bytes": 12_000_000,
                    "url_template": "v1/es/b/{bucket_hex}.vpack",
                },
                "bloom": {
                    "path": "v1/es/bloom-v1.bin",
                    "bytes": 48_000,
                    "sha256": "b" * 64,
                },
            }
        ],
    }
    parity = validate_catalog_manifest_parity(valid_manifest)
    assert parity["total_core_bytes"] == 24_000_000

    oversized = json.loads(json.dumps(valid_manifest))
    oversized["languages"][0]["core_pack"]["bytes"] = 25_000_001
    with pytest.raises(CatalogValidationError, match="core_pack bytes"):
        validate_catalog_manifest_parity(oversized)


def test_stage2_bucket_scaling_256_and_512_for_35k_catalog_and_inferred_merge(
    tmp_path: Path,
) -> None:
    # Smooth power-of-2 bucket scaling with target_k=80 (pipeline default).
    assert bucket_count_for_catalog(4_000, target_k=80) == 64
    assert bucket_count_for_catalog(12_000, target_k=80) == 128
    assert bucket_count_for_catalog(30_000, target_k=80) == 256
    assert bucket_count_for_catalog(35_000, target_k=80) == 512
    assert bucket_count_for_catalog(40_000, target_k=80) == 512

    # Real 35,000-term Stage 2 build: scales cleanly to 512 power-of-2 buckets with 3-hex names,
    # zero Bloom false negatives, and every bucket well under 600 KB (<< 2 MiB client cap).
    terms_35k = [
        _make_stage2_term("es", f"w{i:05d}", opus_size=140) for i in range(35_000)
    ]
    report_512 = build_privacy_buckets(
        tmp_path / "cdn_35k", lang="es", terms=terms_35k, target_k=80, min_buckets=64
    )
    assert report_512.num_buckets == 512
    assert report_512.emitted_buckets == 512
    assert report_512.total_terms == 35_000
    assert all(len(bhex) == 3 for bhex in report_512.bucket_paths)
    max_bkt_bytes = max(p.stat().st_size for p in report_512.bucket_paths.values())
    assert max_bkt_bytes < 600_000

    # _infer_num_buckets infers 512 accurately WITHOUT catalog hint (even with 000.vpack first!).
    bfiles_512 = sorted((tmp_path / "cdn_35k" / "v1" / "es" / "b").glob("*.vpack"))
    assert (
        _infer_num_buckets("es", bfiles_512, hinted=None, total_bucket_terms=35_000)
        == 512
    )

    # Tight max_bucket_bytes auto-doubles buckets (64 -> 128 -> 256) and clears stale files!
    terms_small = [
        _make_stage2_term("es", f"big{i:04d}", opus_size=2400) for i in range(400)
    ]
    out_auto = tmp_path / "cdn_auto"
    r1 = build_privacy_buckets(out_auto, lang="es", terms=terms_small, target_k=80)
    assert r1.num_buckets == 64

    r2 = build_privacy_buckets(
        out_auto,
        lang="es",
        terms=terms_small,
        target_k=80,
        max_bucket_bytes=16_000,
    )
    assert r2.num_buckets in (128, 256, 512)
    assert r2.num_buckets > 64
    assert all(p.stat().st_size <= 16_000 for p in r2.bucket_paths.values())
    # Verify _infer_num_buckets also infers 128/256 accurately with NO catalog hint!
    bfiles_auto = sorted((out_auto / "v1" / "es" / "b").glob("*.vpack"))
    assert len(bfiles_auto) == r2.emitted_buckets
    assert (
        _infer_num_buckets("es", bfiles_auto, hinted=None, total_bucket_terms=400)
        == r2.num_buckets
    )


def test_surgical_top_n_zipf_head_gap_fill_queries_only_missing_head_words(
    tmp_path: Path,
) -> None:
    pytest.importorskip("pyarrow")
    wav_bytes = write_speech_like_wav(
        tmp_path / "s.wav", f0_hz=135.0, speech_ms=500
    ).read_bytes()

    # WikIPA shard satisfies max_core_terms=5 (6 covered words), but drops Zipf head words
    # `de`, `tengo`, `estoy`, `puedo`!
    wikipa_dir = tmp_path / "wikipa"
    wikipa_dir.mkdir()
    _write_wikipa_arrow_shard(
        wikipa_dir / "es-00000.arrow",
        [
            _wikipa_row(w, "spa", wav_bytes, "Marreromarco")
            for w in ("hola", "gracias", "agua", "casa", "perro", "gato")
        ],
    )

    freq_file = tmp_path / "es_50k.txt"
    freq_file.write_text(
        "\n".join(
            [
                "de 900000",  # Rank 1: MISSING from WikIPA, present in LL!
                "tengo 800000",  # Rank 2: MISSING from WikIPA, present in LL (2 speakers)!
                "hola 700000",  # Rank 3: ALREADY in WikIPA -> MUST NOT be queried!
                "estoy 600000",  # Rank 4: MISSING from WikIPA + LL, present in Commons!
                "gracias 500000",  # Rank 5: ALREADY in WikIPA -> MUST NOT be queried!
                "puedo 400000",  # Rank 6: MISSING everywhere -> graceful miss
                "raro 100",  # Rank 7: Outside top=6 -> MUST NOT be queried!
            ]
        )
        + "\n",
        encoding="utf-8",
    )

    ll_titles = [
        "File:LL-Q1321 (spa)-Marreromarco-de.wav",
        "File:LL-Q1321 (spa)-Marreromarco-tengo.flac",
        "File:LL-Q1321 (spa)-RandomSpk-tengo.mp3",
        "File:LL-Q1321 (spa)-Marreromarco-hola.wav",
        "File:LL-Q1321 (spa)-Marreromarco-gracias.wav",
        "File:LL-Q1321 (spa)-Marreromarco-raro.wav",
    ]
    commons_titles = [
        "File:Es-estoy.ogg",
        "File:Es-hola.ogg",
        "File:Es-raro.ogg",
    ]
    imageinfo_requested: list[str] = []
    http_calls = 0

    def _transport(
        url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        nonlocal http_calls
        http_calls += 1
        qs = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
        if qs.get("prop") == ["categoryinfo"]:
            return 200, {}, json.dumps({"query": {"pages": {}}}).encode()
        if qs.get("list") == ["categorymembers"]:
            cmtitle = qs.get("cmtitle", [""])[0]
            items = ll_titles if "Lingua Libre" in cmtitle else commons_titles
            return (
                200,
                {},
                json.dumps(
                    {
                        "query": {
                            "categorymembers": [{"ns": 6, "title": t} for t in items]
                        }
                    }
                ).encode(),
            )
        if qs.get("list") == ["allpages"]:
            return 200, {}, json.dumps({"query": {"allpages": []}}).encode()
        if qs.get("prop") == ["imageinfo"]:
            titles = qs["titles"][0].split("|")
            imageinfo_requested.extend(titles)
            pages = {}
            for idx, title in enumerate(titles, start=1):
                pages[str(idx)] = {
                    "title": title,
                    "imageinfo": [
                        {
                            "url": f"https://upload.wikimedia.org/{idx}.wav",
                            "user": "Marreromarco"
                            if "Marreromarco" in title
                            else "Spk",
                            "extmetadata": {
                                "LicenseShortName": {"value": "CC BY-SA 4.0"}
                            },
                        }
                    ],
                }
            return 200, {}, json.dumps({"query": {"pages": pages}}).encode()
        return 404, {}, b""

    client = PoliteHttpClient(min_interval_sec=0.0, transport=_transport)
    cache_dir = tmp_path / "cache"

    plan = collect_and_preselect_language(
        "es",
        cache_dir=cache_dir,
        sources=("wikipa", "lingualibre", "commons"),
        frequency_files=[freq_file],
        fetch_freq_words=False,
        max_core_terms=5,
        max_stage2_terms=10,
        wikipa_dir=wikipa_dir,
        wikimedia_fallback_only=True,
        zipf_head_fill_top=6,
        http_client=client,
    )

    # STRICT surgical check: ONLY missing Top-6 head words (`de`, `tengo`, `estoy`) hit imageinfo!
    # Already-covered (`hola`, `gracias`) and out-of-window (`raro`) were NEVER queried!
    assert any("de.wav" in t for t in imageinfo_requested)
    assert any("tengo.flac" in t for t in imageinfo_requested)
    assert any("Es-estoy.ogg" in t for t in imageinfo_requested)
    assert not any("hola" in t for t in imageinfo_requested)
    assert not any("gracias" in t for t in imageinfo_requested)
    assert not any("raro" in t for t in imageinfo_requested)

    assert plan.source_counts["wikipa"] == 6
    assert plan.source_counts["zipf_head_fill"] >= 3
    selected_keys = {c.canonical_key for c in plan.candidates}
    assert {"de", "tengo", "estoy", "hola", "gracias"}.issubset(selected_keys)

    # Warm re-run uses cached head-fill metadata with ZERO extra Wikimedia HTTP calls!
    calls_before_warm = http_calls
    plan_warm = collect_and_preselect_language(
        "es",
        cache_dir=cache_dir,
        sources=("wikipa", "lingualibre", "commons"),
        frequency_files=[freq_file],
        fetch_freq_words=False,
        max_core_terms=5,
        max_stage2_terms=10,
        wikipa_dir=wikipa_dir,
        wikimedia_fallback_only=True,
        zipf_head_fill_top=6,
        http_client=client,
    )
    assert http_calls == calls_before_warm
    assert {"de", "tengo", "estoy"}.issubset(
        {c.canonical_key for c in plan_warm.candidates}
    )

    # `--zipf-head-fill-top 0` disables surgical head-gap fill completely!
    calls_before_off = http_calls
    plan_off = collect_and_preselect_language(
        "es",
        cache_dir=tmp_path / "cache_off",
        sources=("wikipa", "lingualibre", "commons"),
        frequency_files=[freq_file],
        fetch_freq_words=False,
        max_core_terms=5,
        max_stage2_terms=10,
        wikipa_dir=wikipa_dir,
        wikimedia_fallback_only=True,
        zipf_head_fill_top=0,
        http_client=client,
    )
    assert http_calls == calls_before_off
    assert "zipf_head_fill" not in plan_off.source_counts
    assert "de" not in {c.canonical_key for c in plan_off.candidates}


def test_cv_extracted_connector_license_gate_priority_flags_and_notices(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    assert _SOURCE_PRIORITY["cv_extracted"] == 2
    assert (
        _SOURCE_PRIORITY["cv_extracted"]
        < _SOURCE_PRIORITY["lingualibre_wikipa"]
        < _SOURCE_PRIORITY["lingualibre"]
        < _SOURCE_PRIORITY["wiktionary_commons"]
        < _SOURCE_PRIORITY["shtooka_swac"]
    )

    cv_root = tmp_path / "cv_extracted"
    es_dir = cv_root / "es"
    clips_dir = es_dir / "clips"
    clips_dir.mkdir(parents=True)

    w_tengo = write_speech_like_wav(clips_dir / "tengo.wav", f0_hz=140.0, speech_ms=520)
    w_estoy = write_speech_like_wav(clips_dir / "estoy.wav", f0_hz=205.0, speech_ms=540)
    w_hola_cv = write_speech_like_wav(
        clips_dir / "hola_cv.wav", f0_hz=138.0, speech_ms=510
    )
    w_hola_ll = write_speech_like_wav(
        tmp_path / "hola_ll.wav", f0_hz=130.0, speech_ms=520
    )
    (clips_dir / "empty.wav").write_bytes(b"")
    escape_wav = write_speech_like_wav(
        tmp_path / "escape.wav", f0_hz=140.0, speech_ms=500
    )
    assert (
        w_tengo.exists()
        and w_estoy.exists()
        and w_hola_cv.exists()
        and escape_wav.exists()
    )

    manifest_rows = [
        {
            "lang": "es",
            "display_text": "tengo",
            "canonical_key": "tengo",
            "speaker_name": "cv_spk_01",
            "source_id": "cv_extracted",
            "raw_license": "CC0-1.0",
            "source_url": "https://commonvoice.mozilla.org/datasets",
            "base_url": "https://commonvoice.mozilla.org/",
            "slug": "cv_ext_tengo.wav",
            "local_audio_path": "clips/tengo.wav",
            "region_tag": "es-MX",
            "quality_score": 0.78,
            "confidence": 0.94,
            "snr_db": 22.5,
            "duration_ms": 520,
        },
        {
            "lang": "es",
            "display_text": "estoy",
            "canonical_key": "estoy",
            "speaker_name": "Google FLEURS (es_419)",
            "source_id": "cv_extracted",
            "raw_license": "CC-BY-4.0",
            "source_url": "https://huggingface.co/datasets/google/fleurs#es_419/42",
            "base_url": "https://huggingface.co/datasets/google/fleurs",
            "slug": "fleurs_ext_estoy.wav",
            "local_audio_path": "clips/estoy.wav",
            "region_tag": "es-419",
            "quality_score": 0.80,
            "confidence": 0.96,
            "snr_db": 25.0,
            "duration_ms": 540,
        },
        {
            "lang": "es",
            "display_text": "hola",
            "canonical_key": "hola",
            "speaker_name": "cv_spk_02",
            "source_id": "cv_extracted",
            "raw_license": "CC0-1.0",
            "source_url": "https://commonvoice.mozilla.org/datasets",
            "base_url": "https://commonvoice.mozilla.org/",
            "slug": "cv_ext_hola.wav",
            "local_audio_path": "clips/hola_cv.wav",
            "region_tag": "es-ES",
            "quality_score": 0.92,
            "confidence": 0.98,
        },
        # MUST be rejected by strict license gate:
        {
            "lang": "es",
            "display_text": "prohibido",
            "canonical_key": "prohibido",
            "speaker_name": "bad_spk",
            "source_id": "cv_extracted",
            "raw_license": "CC BY-NC 4.0",
            "source_url": "https://example.org/bad",
            "base_url": "https://example.org/",
            "slug": "bad_nc.wav",
            "local_audio_path": "clips/tengo.wav",
        },
        # Missing file -> skipped:
        {
            "lang": "es",
            "display_text": "faltante",
            "canonical_key": "faltante",
            "raw_license": "CC0-1.0",
            "local_audio_path": "clips/does_not_exist.wav",
        },
        # Empty 0-byte file -> skipped:
        {
            "lang": "es",
            "display_text": "vacio",
            "canonical_key": "vacio",
            "raw_license": "CC0-1.0",
            "local_audio_path": "clips/empty.wav",
        },
        # Relative path traversal -> blocked:
        {
            "lang": "es",
            "display_text": "escape",
            "canonical_key": "escape",
            "raw_license": "CC0-1.0",
            "local_audio_path": "../../escape.wav",
        },
        # Multi-word phrase -> skipped (cv_extracted is single-word only):
        {
            "lang": "es",
            "display_text": "buenos días",
            "canonical_key": "buenos días",
            "raw_license": "CC0-1.0",
            "local_audio_path": "clips/tengo.wav",
        },
    ]
    (es_dir / "manifest.jsonl").write_text(
        "\n".join(json.dumps(r) for r in manifest_rows) + "\n", encoding="utf-8"
    )

    loaded = load_cv_extracted_candidates("es", cv_root)
    assert [c.canonical_key for c in loaded] == ["tengo", "estoy", "hola"]
    assert all(
        c.is_cv_extracted
        and not c.is_studio
        and not c.is_phrase
        and c.source_id == "cv_extracted"
        for c in loaded
    )
    assert loaded[0].local_audio_path == w_tengo.resolve()
    assert loaded[0].snr_db_hint == 22.5
    assert loaded[0].duration_hint_ms == 520

    # Combine with isolated `lingualibre_wikipa` recording for `hola`:
    # `lingualibre_wikipa` MUST win on collision, while `cv_extracted` fills missing `tengo` & `estoy`!
    wikipa_hola = AudioCandidate(
        lang="es",
        display_text="hola",
        canonical_key="hola",
        speaker_name="Marreromarco",
        source_id="lingualibre_wikipa",
        raw_license="CC-BY-SA-4.0",
        source_url="https://lingualibre.org/entity/Q101",
        base_url="https://lingualibre.org/",
        slug="wikipa/es/hola.wav",
        local_audio_path=w_hola_ll,
        region_tag="es-MX",
        quality_score=0.90,
    )

    pre = preselect_candidates(
        "es",
        [
            (wikipa_hola, LicenseId.CC_BY_SA_4_0),
            *[
                (
                    c,
                    LicenseId.CC_BY_4_0
                    if c.raw_license == "CC-BY-4.0"
                    else LicenseId.CC0_1_0,
                )
                for c in loaded
            ],
        ],
        max_core_terms=10,
        max_stage2_terms=10,
    )
    # `hola` picked ONLY `lingualibre_wikipa` (cv_extracted loser dropped!).
    hola_pre = [c for c in pre.selected_candidates if c.canonical_key == "hola"]
    assert len(hola_pre) == 1 and hola_pre[0].source_id == "lingualibre_wikipa"
    assert pre.provisional_anchor_key and "marreromarco" in pre.provisional_anchor_key

    # Full build pipeline (real ffmpeg DSP -> .vpack -> VpackVerifier + THIRD_PARTY_AUDIO_NOTICES.json):
    out_dir = tmp_path / "build_cv"
    run_build_pipeline(
        lang="es",
        candidates=[wikipa_hola, *loaded],
        output_dir=out_dir,
        max_core_terms=10,
        workers=1,
    )
    v = VpackVerifier.from_file(out_dir / "v1" / "es" / "es-core-v1.vpack")
    assert v.header.term_cnt == 3

    t_hola = v.lookup("hola")
    assert t_hola is not None and len(t_hola.clips) == 1
    assert t_hola.clips[0].speaker.source_id == "lingualibre_wikipa"
    assert ClipFlags.CV_EXTRACTED not in t_hola.clips[0].clip_flags
    assert ClipFlags.ANCHOR in t_hola.clips[0].clip_flags

    t_tengo = v.lookup("tengo")
    assert t_tengo is not None and len(t_tengo.clips) == 1
    assert ClipFlags.CV_EXTRACTED in t_tengo.clips[0].clip_flags
    assert t_tengo.clips[0].speaker.spdx_id == "CC0-1.0"

    t_estoy = v.lookup("estoy")
    assert t_estoy is not None and len(t_estoy.clips) == 1
    assert ClipFlags.CV_EXTRACTED in t_estoy.clips[0].clip_flags
    assert t_estoy.clips[0].speaker.spdx_id == "CC-BY-4.0"

    notices = json.loads(
        (out_dir / "v1" / "es" / "THIRD_PARTY_AUDIO_NOTICES.json").read_text(
            encoding="utf-8"
        )
    )
    corpora = {row["corpus"]: row for row in notices["corpus_attributions"]}
    assert "Mozilla Common Voice 22.0 (CC0-1.0)" in corpora
    assert "Google FLEURS (CC-BY-4.0)" in corpora
    assert corpora["Mozilla Common Voice 22.0 (CC0-1.0)"]["clip_count"] == 1
    assert corpora["Google FLEURS (CC-BY-4.0)"]["clip_count"] == 1

    # Also verify CLI `ingest` honors `VIPI_CV_EXTRACTED_DIR` env fallback!
    monkeypatch.setenv("VIPI_CV_EXTRACTED_DIR", str(cv_root))
    rc = cli_main(
        [
            "ingest",
            "--langs",
            "es",
            "--output-dir",
            str(tmp_path / "env_cv_out"),
            "--cache-dir",
            str(tmp_path / "env_cv_cache"),
            "--sources",
            "cv_extracted",
            "--no-freq-words",
            "--workers",
            "1",
        ]
    )
    assert rc == 0
    v_env = VpackVerifier.from_file(
        tmp_path / "env_cv_out" / "v1" / "es" / "es-core-v1.vpack"
    )
    assert v_env.header.term_cnt == 3


def test_merge_catalog_min_terms_quality_gate_and_zipf_metrics_exact_mass(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    def _build_lang(root: Path, lang: str, words: list[str], max_core: int) -> None:
        cands: list[AudioCandidate] = []
        for idx, word in enumerate(words):
            wav = write_speech_like_wav(
                tmp_path / "wavs" / f"{lang}_{idx}.wav", f0_hz=135.0, speech_ms=520
            )
            cands.append(
                AudioCandidate(
                    lang=lang,
                    display_text=word,
                    canonical_key=word,
                    speaker_name=f"Anchor_{lang}",
                    source_id="lingualibre",
                    raw_license="CC BY-SA 4.0",
                    source_url=f"https://commons.wikimedia.org/wiki/File:{lang}_{word}.wav",
                    base_url="https://commons.wikimedia.org/wiki/File:",
                    slug=f"{lang}_{word}.wav",
                    local_audio_path=wav,
                    region_tag=lang,
                )
            )
        run_build_pipeline(
            lang=lang,
            candidates=cands,
            output_dir=root,
            frequency_files=[fw_dir / f"{lang}_50k.txt"]
            if (fw_dir / f"{lang}_50k.txt").is_file()
            else None,
            max_core_terms=max_core,
            workers=1,
        )

    # Hand-calculable exact Zipf token-mass table for `es` (total mass = 2000):
    #   Rank 1: de     (1000) -> IN CORE
    #   Rank 2: la      (500) -> MISSED
    #   Rank 3: que     (300) -> IN CORE
    #   Rank 4: tengo   (100) -> IN CORE (top 3 available ranked by frequency)
    #   Rank 5: hola     (50) -> IN STAGE 2 BLOOM
    #   Rank 6: agua     (30) -> IN STAGE 2 BLOOM
    #   Rank 7: estoy    (20) -> MISSED
    # Core mass = 1000 + 300 + 100 = 1400 / 2000 = 70.00%
    # Core + Stage 2 mass = 1400 + 50 + 30 = 1480 / 2000 = 74.00%
    fw_dir = tmp_path / "freqwords"
    fw_dir.mkdir()
    (fw_dir / "es_50k.txt").write_text(
        "de 1000\nla 500\nque 300\ntengo 100\nhola 50\nagua 30\nestoy 20\n",
        encoding="utf-8",
    )

    shard = tmp_path / "shard"
    _build_lang(shard, "es", ["de", "que", "hola", "tengo", "agua"], max_core=3)
    _build_lang(shard, "fr", ["bonjour", "merci", "eau", "maison"], max_core=4)
    # Tiny stub pack `mt` (only 2 terms) MUST be skipped cleanly when `--min-terms 4`!
    _build_lang(shard, "mt", ["bonġu", "grazzi"], max_core=2)

    # 1. Exact token-mass verification on `es`:
    es_metrics = compute_language_zipf_coverage(
        "es", shard / "v1" / "es", freqwords_dir=fw_dir
    )
    assert es_metrics["has_freqwords"] is True
    assert es_metrics["core_terms"] == 3
    assert es_metrics["stage2_terms"] == 2
    t100 = es_metrics["tiers"]["top_100"]  # type: ignore[index]
    assert t100["core_token_mass_pct"] == 70.0
    assert t100["core_plus_stage2_token_mass_pct"] == 74.0
    assert [m["word"] for m in es_metrics["missed_head_words"]] == ["la", "estoy"]  # type: ignore[index]
    assert [m["rank"] for m in es_metrics["missed_head_words"]] == [2, 7]  # type: ignore[index]
    assert [m["word"] for m in es_metrics["missed_core_head_words"]] == [  # type: ignore[index]
        "la",
        "hola",
        "agua",
        "estoy",
    ]

    # 2. `merge-catalog --min-terms 4 --freqwords-dir ...`:
    merged_out = tmp_path / "merged_prod"
    rc = cli_main(
        [
            "merge-catalog",
            "--input-dir",
            str(shard),
            "--output-dir",
            str(merged_out),
            "--min-terms",
            "4",
            "--freqwords-dir",
            str(fw_dir),
        ]
    )
    assert rc == 0
    merge_json = json.loads(capsys.readouterr().out)
    assert merge_json["languages"] == ["es", "fr"]
    assert len(merge_json["skipped_languages"]) == 1
    assert merge_json["skipped_languages"][0]["lang"] == "mt"
    assert merge_json["skipped_languages"][0]["total_terms"] == 2
    assert not (merged_out / "v1" / "mt").exists()

    # Zipf coverage report MUST be emitted OUTSIDE `v1/` so Bunny CDN only sees production assets!
    zipf_path = merged_out / "zipf-coverage-report.json"
    assert zipf_path.is_file()
    assert not (merged_out / "v1" / "zipf-coverage-report.json").exists()
    cdn_assets, _cat = collect_cdn_upload_files(merged_out)
    assert all("zipf-coverage-report" not in rel for rel, _ in cdn_assets)

    # All-below-threshold raises clean CatalogValidationError.
    with pytest.raises(CatalogValidationError, match="--min-terms"):
        merge_catalog([shard], tmp_path / "merged_none", min_terms=999)

    # 3. `zipf-report` CLI subcommand benchmarks CDN tree directly!
    report_out = tmp_path / "bench.json"
    rc_rep = cli_main(
        [
            "zipf-report",
            "--cdn-root",
            str(merged_out),
            "--freqwords-dir",
            str(fw_dir),
            "--output",
            str(report_out),
        ]
    )
    assert rc_rep == 0
    cli_rep = json.loads(capsys.readouterr().out)
    assert cli_rep["summary"]["languages_evaluated"] == 2
    assert cli_rep["summary"]["languages_with_freqwords"] == 1
    assert (
        cli_rep["languages"]["es"]["tiers"]["full_50k"]["core_token_mass_pct"] == 70.0
    )
    assert (
        cli_rep["languages"]["es"]["tiers"]["full_50k"][
            "core_plus_stage2_token_mass_pct"
        ]
        == 74.0
    )
    assert report_out.is_file()
