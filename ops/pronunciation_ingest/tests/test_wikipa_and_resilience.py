"""Unit & integration tests for WikIPA Arrow/Parquet connector, fallback routing & resilience."""

from __future__ import annotations

import json
import subprocess
import sys
import urllib.parse
from pathlib import Path

import pytest

from ops.pronunciation_ingest.audio_dsp import condition_candidate
from ops.pronunciation_ingest.cli import build_parser, main, run_build_pipeline
from ops.pronunciation_ingest.downloader import download_candidates_concurrent
from ops.pronunciation_ingest.license_policy import (
    LicenseId,
    LicenseVerifier,
    build_third_party_audio_notices,
)
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.orchestrator import (
    DEFAULT_INGEST_SOURCES,
    _load_or_crawl_cached_meta,
    collect_and_preselect_language,
    run_multi_language_ingest,
)
from ops.pronunciation_ingest.sources import (
    PoliteHttpClient,
    WIKIPA_BASE_URL,
    WIKIPA_DATASET_URL,
    WIKIPA_LICENSE,
    WIKIPA_SOURCE_ID,
    build_or_load_wikipa_index,
    discover_wikipa_shards,
    format_wikipa_ipa,
    load_or_scan_titles_cache,
    load_wikipa_candidates,
    map_wikipa_lang,
    materialize_wikipa_audio,
)
from ops.pronunciation_ingest.sources.wikipa import (
    WIKIPA_FALLBACK_SPEAKER,
    WORD_RETRIEVAL_DATASET_URL,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav
from ops.pronunciation_ingest.vpack_reader import VpackVerifier


def _wikipa_row(
    item: str,
    lang: str,
    audio_bytes: bytes,
    *,
    audio_path: str = "clip.ogg",
    speaker: str | None = "Lyokoï",
    speaker_id: str | None = None,
    ipa_broad: list[str] | None = None,
    ipa_narrow: list[str] | None = None,
) -> dict[str, object]:
    return {
        "audio": {"bytes": audio_bytes, "path": audio_path},
        "lexical_item": item,
        "IPA_transcription_broad": ipa_broad,
        "IPA_transcription_narrow": ipa_narrow,
        "dialects_broad": [None] * len(ipa_broad) if ipa_broad else None,
        "dialects_narrow": [None] * len(ipa_narrow) if ipa_narrow else None,
        "speaker_username": speaker,
        "speaker_id": speaker_id,
        "speaker_residence": [],
        "language": lang,
    }


def _write_wikipa_arrow_stream(
    path: Path, batches_rows: list[list[dict[str, object]]]
) -> None:
    """Write a real multi-batch Arrow IPC stream matching `pierluigic/WikIPA` schema."""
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
        for rows in batches_rows:
            cols = {f.name: [r.get(f.name) for r in rows] for f in schema}
            writer.write_batch(pa.RecordBatch.from_pydict(cols, schema=schema))


def _write_word_retrieval_parquet(
    path: Path, row_groups: list[list[dict[str, object]]]
) -> None:
    """Write a real multi-row-group Parquet file (`vnahata/LinguaLibre-word-retrieval`)."""
    pa, pq = pytest.importorskip("pyarrow"), pytest.importorskip("pyarrow.parquet")
    schema = pa.schema(
        [
            ("id", pa.string()),
            ("audio", pa.struct([("bytes", pa.binary()), ("path", pa.string())])),
            ("text", pa.string()),
        ]
    )
    with pq.ParquetWriter(str(path), schema) as writer:
        for rows in row_groups:
            cols = {f.name: [r.get(f.name) for r in rows] for f in schema}
            writer.write_table(pa.Table.from_pydict(cols, schema=schema))


def test_wikipa_arrow_parquet_index_materialize_license_and_attribution(
    tmp_path: Path,
) -> None:
    pytest.importorskip("pyarrow")
    wav_a = write_speech_like_wav(
        tmp_path / "a.wav", f0_hz=175.0, speech_ms=500
    ).read_bytes()
    wav_b = write_speech_like_wav(
        tmp_path / "b.wav", f0_hz=145.0, speech_ms=520
    ).read_bytes()
    ogg_fake = b"OggS" + b"\x00" * 32 + b"OpusHead"

    wikipa_dir = tmp_path / "wikipa"
    cache_dir = tmp_path / "cache"
    wikipa_dir.mkdir()

    # In-progress / temp / hidden / empty files MUST be ignored cleanly!
    (wikipa_dir / "test-00001.arrow.part").write_bytes(b"partial-download")
    (wikipa_dir / "train-00000.parquet.part").write_bytes(b"partial-parquet")
    (wikipa_dir / ".hidden.arrow").write_bytes(b"hidden")
    (wikipa_dir / "empty.arrow").write_bytes(b"")

    batch0 = [
        _wikipa_row(
            "petit",
            "fra",
            wav_a,
            audio_path="petit.wav",
            speaker="Lyokoï",
            speaker_id="https://lingualibre.org/entity/Q85316",
            ipa_broad=["p ə t i", "p t i"],
        ),
        # Cantonese `yue` MUST be excluded from Mandarin `zh`!
        _wikipa_row("你好", "yue", ogg_fake, speaker="CantonSpeaker"),
        _wikipa_row("你好", "cmn", ogg_fake, speaker="MandarinSpeaker"),
        # Armenian `hye` is not in Vipi's 65 languages -> skipped.
        _wikipa_row("բարև", "hye", ogg_fake, speaker="ArmSpk"),
    ]
    batch1 = [
        _wikipa_row(
            "maison",
            "fra",
            wav_b,
            audio_path="maison.wav",
            speaker="Nantaise1",
            ipa_narrow=["m ɛ z ɔ̃"],
        ),
        _wikipa_row(
            "سَلَام",
            "ara",
            ogg_fake,
            speaker="Zinou2go",
            speaker_id="https://lingualibre.org/entity/Q100",
            ipa_broad=["s a l aː m"],
        ),
        _wikipa_row("دار", "ary", ogg_fake, speaker="MoroccoSpk"),
        _wikipa_row("مرحبا", "ajp", ogg_fake, speaker="LevantSpk"),
    ]
    _write_wikipa_arrow_stream(wikipa_dir / "test-00000.arrow", [batch0, batch1])
    _write_word_retrieval_parquet(
        wikipa_dir / "hat.parquet",
        [
            [
                {
                    "id": "hat-0",
                    "audio": {"bytes": wav_a, "path": "a.wav"},
                    "text": "reyinyon",
                }
            ],
            [
                {
                    "id": "hat-1",
                    "audio": {"bytes": ogg_fake, "path": "b.ogg"},
                    "text": "bonjou zanmi",
                }
            ],
        ],
    )

    assert map_wikipa_lang("yue") is None and map_wikipa_lang("wuu") is None
    assert map_wikipa_lang("cmn") == ("zh", "zh-CN")
    assert map_wikipa_lang("ara") == ("ar", "ar")
    assert map_wikipa_lang("ary") == ("ar", "ar-MA")
    assert map_wikipa_lang("ajp") == ("ar", "ar-JO")
    assert map_wikipa_lang("hat") == ("ht", "ht")
    assert format_wikipa_ipa(["p ə t i"], None) == "/pəti/"
    assert format_wikipa_ipa(None, ["m ɛ z ɔ̃"]) == "[mɛzɔ̃]"
    assert [p.name for p in discover_wikipa_shards(wikipa_dir)] == [
        "hat.parquet",
        "test-00000.arrow",
    ]

    # Phase 1: build metadata index (no audio extracted yet!).
    manifest = build_or_load_wikipa_index(wikipa_dir, cache_dir)
    assert manifest["lang_counts"] == {"ar": 3, "fr": 2, "ht": 2, "zh": 1}
    assert not (cache_dir / "wikipa_audio").exists()

    fr_cands = load_wikipa_candidates("fr", wikipa_dir, cache_dir)
    assert [c.canonical_key for c in fr_cands] == ["petit", "maison"]
    c0, c1 = fr_cands
    assert (
        c0.ipa,
        c0.speaker_name,
        c0.source_url,
        c0.base_url,
        c0.source_id,
        c0.raw_license,
    ) == (
        "/pəti/",
        "Lyokoï",
        "https://lingualibre.org/entity/Q85316",
        WIKIPA_BASE_URL,
        WIKIPA_SOURCE_ID,
        WIKIPA_LICENSE,
    )
    assert c0.extra == {
        "wikipa_shard": "test-00000.arrow",
        "wikipa_row": "0",
        "wikipa_format": "arrow",
    }
    assert (c1.ipa, c1.source_url, c1.extra["wikipa_row"]) == (
        "[mɛzɔ̃]",
        WIKIPA_DATASET_URL,
        "4",
    )

    ar_cands = load_wikipa_candidates("ar", wikipa_dir, cache_dir)
    assert {(c.canonical_key, c.region_tag) for c in ar_cands} == {
        ("سلام", "ar"),
        ("دار", "ar-MA"),
        ("مرحبا", "ar-JO"),
    }
    zh_cands = load_wikipa_candidates("zh", wikipa_dir, cache_dir)
    assert len(zh_cands) == 1 and zh_cands[0].speaker_name == "MandarinSpeaker"

    ht_cands = load_wikipa_candidates("ht", wikipa_dir, cache_dir)
    assert [
        (c.canonical_key, c.is_phrase, c.extra["wikipa_row"]) for c in ht_cands
    ] == [
        ("reyinyon", False, "0"),
        ("bonjou zanmi", True, "1"),
    ]
    assert ht_cands[0].speaker_name == WIKIPA_FALLBACK_SPEAKER
    assert ht_cands[0].source_url == WORD_RETRIEVAL_DATASET_URL

    # Phase 2: materialize ONLY selected subset (fr[0] + ht[1]); unselected stay untouched!
    assert materialize_wikipa_audio([c0, ht_cands[1]], wikipa_dir, cache_dir) == {
        "already_cached": 0,
        "extracted": 2,
        "missing": 0,
        "shards_read": 2,
    }
    assert c0.local_audio_path and c0.local_audio_path.read_bytes() == wav_a
    assert (
        ht_cands[1].local_audio_path
        and ht_cands[1].local_audio_path.suffix == ".ogg"
        and ht_cands[1].local_audio_path.read_bytes() == ogg_fake
    )
    assert c1.local_audio_path is None

    # Repeat materialization hits disk cache with 0 shard reads!
    fr_reloaded = load_wikipa_candidates("fr", wikipa_dir, cache_dir)
    assert materialize_wikipa_audio([fr_reloaded[0]], wikipa_dir, cache_dir) == {
        "already_cached": 1,
        "extracted": 0,
        "missing": 0,
        "shards_read": 0,
    }
    assert fr_reloaded[0].local_audio_path == c0.local_audio_path

    # Newly finished shard automatically refreshes manifest & index!
    _write_wikipa_arrow_stream(
        wikipa_dir / "test-00001.arrow",
        [
            [
                _wikipa_row(
                    "bonjour", "fra", wav_b, audio_path="b.wav", ipa_broad=["b ɔ̃ ʒ u ʁ"]
                )
            ]
        ],
    )
    assert {
        c.canonical_key for c in load_wikipa_candidates("fr", wikipa_dir, cache_dir)
    } == {
        "petit",
        "maison",
        "bonjour",
    }

    # Strict commercial license gate + THIRD_PARTY_AUDIO_NOTICES attribution!
    gate = LicenseVerifier()
    accepted = gate.filter_candidates([*fr_cands, *ar_cands, *ht_cands])
    assert gate.rejected_count == 0
    assert all(lic == LicenseId.CC_BY_SA_4_0 for _, lic in accepted)

    clip = condition_candidate(
        fr_cands[0],
        license_id=int(LicenseId.CC_BY_SA_4_0),
        audio_path=fr_cands[0].local_audio_path,
    )
    notices = build_third_party_audio_notices(
        pack_id="fr-core-v1", lang="fr", clips=[clip]
    )
    assert notices["total_clips"] == 1
    assert notices["license_summary"][0]["spdx_id"] == "CC-BY-SA-4.0"  # type: ignore[index]
    assert notices["contributors"][0]["source_id"] == WIKIPA_SOURCE_ID  # type: ignore[index]
    assert notices["contributors"][0]["base_url"] == WIKIPA_BASE_URL  # type: ignore[index]
    assert notices["clips"][0]["source_url"] == "https://lingualibre.org/entity/Q85316"  # type: ignore[index]


def test_wikipa_lazy_pyarrow_import_and_clear_error_when_missing(
    tmp_path: Path,
) -> None:
    """Importing wikipa without pyarrow succeeds; invoking index raises actionable error."""
    repo_root = Path(__file__).resolve().parents[3]
    script = (
        "import sys, pathlib\n"
        "class _BlockPyArrow:\n"
        "    def find_spec(self, name, path, target=None):\n"
        "        if name == 'pyarrow' or name.startswith('pyarrow.'):\n"
        "            raise ImportError('blocked pyarrow for test')\n"
        "sys.meta_path.insert(0, _BlockPyArrow())\n"
        "from ops.pronunciation_ingest.sources import wikipa\n"
        "assert 'pyarrow' not in sys.modules\n"
        "try:\n"
        f"    wikipa.build_or_load_wikipa_index(pathlib.Path({str(tmp_path)!r}), pathlib.Path({str(tmp_path / 'c')!r}))\n"
        "except RuntimeError as exc:\n"
        "    assert 'pyarrow is required' in str(exc), str(exc)\n"
        "else:\n"
        "    raise AssertionError('Expected RuntimeError when pyarrow is unavailable')\n"
    )
    proc = subprocess.run(
        [sys.executable, "-c", script],
        cwd=str(repo_root),
        capture_output=True,
        text=True,
        check=False,
    )
    assert proc.returncode == 0, proc.stderr


def test_orchestrator_skips_wikimedia_when_wikipa_sufficient_and_falls_back_when_sparse(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    pytest.importorskip("pyarrow")
    assert DEFAULT_INGEST_SOURCES[0] == "wikipa"
    wav_bytes = write_speech_like_wav(
        tmp_path / "speech.wav", f0_hz=185.0, speech_ms=520
    ).read_bytes()

    wikipa_dir = tmp_path / "wikipa"
    wikipa_dir.mkdir()
    fr_words = ["bonjour", "merci", "eau", "maison", "ami", "demain"]
    rows = [
        _wikipa_row(
            w,
            "fra",
            wav_bytes,
            audio_path=f"{w}.wav",
            speaker="Lyokoï",
            speaker_id="https://lingualibre.org/entity/Q85316",
            ipa_broad=[f"{w[0]} a"],
        )
        for w in fr_words
    ]
    rows.append(
        _wikipa_row(
            "ありがとう",
            "jpn",
            wav_bytes,
            audio_path="arigato.wav",
            speaker="Fukujinzuke",
            speaker_id="https://lingualibre.org/entity/Q999",
        )
    )
    _write_wikipa_arrow_stream(wikipa_dir / "test-00000.arrow", [rows])

    wikimedia_calls: list[str] = []

    def _transport(
        url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        if "wikimedia.org" not in url:
            return 404, {}, b"not found"
        wikimedia_calls.append(url)
        qs = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
        if qs.get("prop") == ["categoryinfo"]:
            return 200, {}, json.dumps({"query": {"pages": {}}}).encode()
        if qs.get("list") == ["categorymembers"]:
            title = "File:LL-Q5287 (jpn)-Ckali-こんにちは.wav"
            return (
                200,
                {},
                json.dumps(
                    {"query": {"categorymembers": [{"ns": 6, "title": title}]}}
                ).encode(),
            )
        if qs.get("prop") == ["imageinfo"]:
            page = {
                "title": "File:LL-Q5287 (jpn)-Ckali-こんにちは.wav",
                "imageinfo": [
                    {
                        "url": "https://upload.wikimedia.org/jp.wav",
                        "user": "Ckali",
                        "extmetadata": {"LicenseShortName": {"value": "CC BY-SA 4.0"}},
                    }
                ],
            }
            return 200, {}, json.dumps({"query": {"pages": {"1": page}}}).encode()
        return 404, {}, b"not found"

    client = PoliteHttpClient(min_interval_sec=0.0, transport=_transport)

    # 1. Well-covered `fr` (6 words >= max_core_terms=5): ZERO Wikimedia calls!
    fr_plan = collect_and_preselect_language(
        "fr",
        cache_dir=tmp_path / "cache_fr",
        sources=("wikipa", "lingualibre", "commons"),
        fetch_freq_words=False,
        max_core_terms=5,
        max_stage2_terms=2,
        wikipa_dir=wikipa_dir,
        wikimedia_fallback_only=True,
        http_client=client,
    )
    assert wikimedia_calls == []
    assert fr_plan.source_counts == {"wikipa": 6}
    assert len(fr_plan.candidates) == 6

    ready, rejected, dl_stats = download_candidates_concurrent(
        [(fr_plan.candidates[0], LicenseId.CC_BY_SA_4_0)],
        dl_dir=tmp_path / "dl",
        conditioned_cache_dir=tmp_path / "cond",
        client=client,
        download_workers=1,
        wikipa_dir=wikipa_dir,
        wikipa_cache_dir=tmp_path / "cache_fr",
    )
    assert len(ready) == 1 and rejected == []
    assert dl_stats["to_download"] == 0 and dl_stats["cached"] == 1

    out_dir = tmp_path / "out_fr"
    report = run_multi_language_ingest(
        langs=["fr"],
        output_dir=out_dir,
        cache_dir=tmp_path / "cache_run",
        build_fn=run_build_pipeline,
        sources=("wikipa", "lingualibre", "commons"),
        fetch_freq_words=False,
        max_core_terms=5,
        max_stage2_terms=1,
        wikipa_dir=wikipa_dir,
        wikimedia_fallback_only=True,
        workers=1,
        download_workers=1,
    )
    assert report["built_langs"] == ["fr"] and report["errors"] == {}
    fr_rep = report["languages"]["fr"]  # type: ignore[index]
    assert fr_rep["build"]["download_stats"]["to_download"] == 0  # type: ignore[index]
    assert fr_rep["wikipa_materialized"]["extracted"] == 6  # type: ignore[index]
    verified = VpackVerifier.from_file(out_dir / "v1" / "fr" / "fr-core-v1.vpack")
    assert verified.header.term_cnt == 5

    # 2. Sparse `ja` (1 word < max_core_terms=5): falls back to Wikimedia!
    ja_plan = collect_and_preselect_language(
        "ja",
        cache_dir=tmp_path / "cache_ja",
        sources=("wikipa", "lingualibre", "commons"),
        fetch_freq_words=False,
        max_core_terms=5,
        max_stage2_terms=0,
        wikipa_dir=wikipa_dir,
        wikimedia_fallback_only=True,
        http_client=client,
    )
    assert len(wikimedia_calls) > 0
    assert ja_plan.source_counts["wikipa"] == 1
    assert ja_plan.source_counts["lingualibre"] == 1
    assert {c.canonical_key for c in ja_plan.candidates} == {"ありがとう", "こんにちは"}

    # 3. `--wikimedia-always` (`wikimedia_fallback_only=False`) supplements even well-covered `fr`!
    calls_before = len(wikimedia_calls)
    collect_and_preselect_language(
        "fr",
        cache_dir=tmp_path / "cache_always",
        sources=("wikipa", "lingualibre"),
        fetch_freq_words=False,
        max_core_terms=5,
        max_stage2_terms=0,
        wikipa_dir=wikipa_dir,
        wikimedia_fallback_only=False,
        http_client=client,
    )
    assert len(wikimedia_calls) > calls_before

    # 4. CLI flags & VIPI_WIKIPA_DIR env fallback!
    parsed = build_parser().parse_args(
        [
            "ingest",
            "--langs",
            "fr",
            "--output-dir",
            str(tmp_path / "cli_out"),
            "--wikipa-dir",
            str(wikipa_dir),
            "--wikimedia-always",
        ]
    )
    assert parsed.wikipa_dir == str(wikipa_dir)
    assert parsed.wikimedia_always is True and parsed.wikimedia_fallback_only is True

    monkeypatch.setenv("VIPI_WIKIPA_DIR", str(wikipa_dir))
    assert (
        main(
            [
                "ingest",
                "--langs",
                "fr",
                "--output-dir",
                str(tmp_path / "env_out"),
                "--cache-dir",
                str(tmp_path / "env_cache"),
                "--sources",
                "wikipa",
                "--no-freq-words",
                "--max-core-terms",
                "4",
                "--max-stage2-terms",
                "2",
                "--workers",
                "1",
            ]
        )
        == 0
    )
    assert (tmp_path / "env_out" / "v1" / "fr" / "fr-core-v1.vpack").is_file()


def test_http_client_aimd_backoff_and_additive_decay() -> None:
    """Verify AIMD raises `min_interval_sec` on 429 and decays -0.05 every 10 successes."""
    responses: list[int] = [429, 200, 429, *([200] * 180)]
    idx = 0

    def _transport(
        _url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        nonlocal idx
        status = responses[idx]
        idx += 1
        return status, {}, b"ok" if status == 200 else b"slow down"

    client = PoliteHttpClient(
        min_interval_sec=0.20,
        max_retries=2,
        base_cooldown_sec=0.0,
        circuit_breaker_threshold=5,
        transport=_transport,
        sleep_fn=lambda _s: None,
    )
    assert client.get_bytes("https://example.test/1") == b"ok"
    assert client.min_interval_sec == pytest.approx(0.75)

    assert client.get_bytes("https://example.test/2") == b"ok"
    assert client.min_interval_sec == pytest.approx(1.0125)

    after_first_decay: float | None = None
    for i in range(12):
        client.get_bytes(f"https://example.test/ok/{i}")
        if client.min_interval_sec < 1.0125:
            after_first_decay = client.min_interval_sec
            break
    assert after_first_decay == pytest.approx(1.0125 - 0.05)

    for i in range(160):
        client.get_bytes(f"https://example.test/decay/{i}")
    assert client.min_interval_sec == pytest.approx(0.20)


def test_empty_cache_poison_prevention_in_commons_az_scan_and_orchestrator(
    tmp_path: Path,
) -> None:
    """Rate-limit / circuit-breaker failures MUST NOT poison title or metadata caches."""
    fail_mode = True

    def _scan_transport(
        url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        qs = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
        if fail_mode:
            return 500, {}, b"transient error"
        if qs.get("prop") == ["categoryinfo"]:
            info = {"1": {"title": "Category:Test", "categoryinfo": {"files": 1}}}
            return 200, {}, json.dumps({"query": {"pages": info}}).encode()
        members = [{"ns": 6, "title": "File:LL-Q1 (fra)-Spk-bonjour.wav"}]
        return 200, {}, json.dumps({"query": {"categorymembers": members}}).encode()

    scan_client = PoliteHttpClient(
        min_interval_sec=0.0,
        max_retries=0,
        transport=_scan_transport,
        sleep_fn=lambda _s: None,
    )
    titles_path = tmp_path / "fr-titles.txt"
    assert (
        load_or_scan_titles_cache(
            titles_path, categories=["Category:Test"], client=scan_client
        )
        == []
    )
    assert not titles_path.exists()
    assert not titles_path.with_suffix(".state.json").exists()

    fail_mode = False
    recovered = load_or_scan_titles_cache(
        titles_path, categories=["Category:Test"], client=scan_client
    )
    assert recovered == ["File:LL-Q1 (fra)-Spk-bonjour.wav"]
    assert titles_path.is_file() and titles_path.with_suffix(".state.json").is_file()

    # orchestrator._load_or_crawl_cached_meta refuses to cache [] when circuit_open!
    trip_client = PoliteHttpClient(
        min_interval_sec=0.0,
        max_retries=0,
        circuit_breaker_threshold=1,
        base_cooldown_sec=0.0,
        transport=lambda _u, _h, _t: (429, {}, b"limited"),
        sleep_fn=lambda _s: None,
    )
    with pytest.raises(RuntimeError):
        trip_client.get_bytes("https://commons.wikimedia.org/w/api.php")
    assert trip_client.circuit_open is True

    meta_path = tmp_path / "fr-ll.jsonl"
    assert (
        _load_or_crawl_cached_meta(
            meta_path,
            lang="fr",
            requested_limit=100,
            refresh=False,
            crawl_fn=lambda: [],
            client=trip_client,
        )
        == []
    )
    assert not meta_path.exists()
    assert not meta_path.with_suffix(".state.json").exists()

    trip_client.reset_circuit_breaker()
    sample = AudioCandidate(
        lang="fr",
        display_text="bonjour",
        canonical_key="bonjour",
        speaker_name="Lyokoï",
        source_id="lingualibre",
        raw_license="CC-BY-SA-4.0",
        source_url="https://commons.wikimedia.org/wiki/File:bonjour.wav",
        slug="bonjour.wav",
    )
    res_ok = _load_or_crawl_cached_meta(
        meta_path,
        lang="fr",
        requested_limit=100,
        refresh=False,
        crawl_fn=lambda: [sample],
        client=trip_client,
    )
    assert [c.canonical_key for c in res_ok] == ["bonjour"]
    assert meta_path.is_file() and meta_path.with_suffix(".state.json").is_file()
