"""Hermetic scale & Wikimedia resilience tests for HTTP politeness, caching, and parallel DSP."""

from __future__ import annotations

import email.utils
import hashlib
import json
import os
from concurrent.futures import ProcessPoolExecutor
from datetime import datetime, timedelta, timezone
from pathlib import Path

import pytest

from ops.pronunciation_ingest import audio_dsp, cli
from ops.pronunciation_ingest.cli import (
    build_parser,
    main as cli_main,
    run_build_pipeline,
)
from ops.pronunciation_ingest.dsp_cache import (
    compute_audio_cache_key,
    raw_download_filename,
)
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.sources.http_client import (
    HttpCircuitBreakerOpenError,
    PoliteHttpClient,
    parse_retry_after,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav
from ops.pronunciation_ingest.vpack_writer import VpackVerifier


def _make_remote_candidate(
    term: str,
    *,
    slug: str,
    audio_url: str,
    source_id: str = "lingualibre",
    speaker: str = "Marreromarco",
) -> AudioCandidate:
    return AudioCandidate(
        lang="es",
        display_text=term,
        canonical_key=term,
        speaker_name=speaker,
        source_id=source_id,
        raw_license="CC BY-SA 4.0",
        source_url=f"https://commons.wikimedia.org/wiki/File:{slug}",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug=slug,
        audio_url=audio_url,
        region_tag="es-MX",
    )


def test_retry_after_parsing_numeric_and_http_date_respects_300s_cap() -> None:
    fixed_now = datetime(2026, 12, 15, 10, 0, 0, tzinfo=timezone.utc)

    # Numeric Retry-After up to 300s (never clamped to 15s!).
    assert parse_retry_after("45", now=fixed_now) == 45.0
    assert parse_retry_after("240", now=fixed_now) == 240.0
    assert parse_retry_after("300", now=fixed_now) == 300.0
    assert parse_retry_after("900", now=fixed_now) == 300.0
    assert parse_retry_after("-5", now=fixed_now) == 0.0

    # HTTP-date Retry-After via RFC 9110 / IMF-fixdate (up to 300s).
    future_180 = email.utils.format_datetime(
        fixed_now + timedelta(seconds=180), usegmt=True
    )
    future_600 = email.utils.format_datetime(
        fixed_now + timedelta(seconds=600), usegmt=True
    )
    past_30 = email.utils.format_datetime(
        fixed_now - timedelta(seconds=30), usegmt=True
    )
    assert parse_retry_after(future_180, now=fixed_now) == pytest.approx(180.0)
    assert parse_retry_after(future_600, now=fixed_now) == 300.0
    assert parse_retry_after(past_30, now=fixed_now) == 0.0

    # Unparseable or missing headers return None.
    assert parse_retry_after(None, now=fixed_now) is None
    assert parse_retry_after("   ", now=fixed_now) is None
    assert parse_retry_after("garbage-date-value", now=fixed_now) is None


def test_polite_http_client_honors_numeric_and_http_date_retry_after() -> None:
    fixed_now = datetime(2026, 12, 15, 10, 0, 0, tzinfo=timezone.utc)
    http_date_185 = email.utils.format_datetime(
        fixed_now + timedelta(seconds=185), usegmt=True
    )
    sleeps: list[float] = []
    responses = [
        (429, {"Retry-After": "120"}, b"rate limited"),
        (200, {}, b"payload-1"),
        (503, {"retry-after": http_date_185}, b"unavailable"),
        (200, {}, b"payload-2"),
    ]
    idx = 0

    def _transport(
        _url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        nonlocal idx
        resp = responses[idx]
        idx += 1
        return resp

    client = PoliteHttpClient(
        min_interval_sec=0.0,
        max_retries=2,
        transport=_transport,
        sleep_fn=sleeps.append,
        monotonic_fn=lambda: 1000.0,
        now_fn=lambda: fixed_now,
    )

    assert client.get_bytes("https://commons.wikimedia.org/a") == b"payload-1"
    assert client.get_bytes("https://commons.wikimedia.org/b") == b"payload-2"
    assert sleeps == [pytest.approx(120.0), pytest.approx(185.0)]
    assert client.consecutive_rate_limits == 0
    assert client.circuit_open is False


def test_429_exponential_global_cooldown_and_circuit_breaker_tripping() -> None:
    sleeps: list[float] = []
    transport_calls = 0

    def _always_429(
        _url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        nonlocal transport_calls
        transport_calls += 1
        return 429, {}, b"Too Many Requests"

    client = PoliteHttpClient(
        min_interval_sec=0.0,
        max_retries=1,
        base_cooldown_sec=2.0,
        circuit_breaker_threshold=5,
        transport=_always_429,
        sleep_fn=sleeps.append,
        monotonic_fn=lambda: 500.0,
    )

    # URL 1: attempt 0 -> 429 (cooldown 2s), attempt 1 -> sleeps 2s, 429 (cooldown 4s), fails.
    with pytest.raises(RuntimeError, match="HTTP 429"):
        client.get_bytes("https://commons.wikimedia.org/clip1.wav")
    assert transport_calls == 2
    assert client.consecutive_rate_limits == 2
    assert client.circuit_open is False

    # URL 2: global cooldown carries across URLs! Sleeps 4s -> 429 (8s) -> sleeps 8s -> 429 (16s).
    with pytest.raises(RuntimeError, match="HTTP 429"):
        client.get_bytes("https://commons.wikimedia.org/clip2.wav")
    assert transport_calls == 4
    assert client.consecutive_rate_limits == 4
    assert client.circuit_open is False

    # URL 3: sleeps 16s -> 5th consecutive 429 trips circuit breaker cleanly!
    with pytest.raises(HttpCircuitBreakerOpenError, match="circuit breaker tripped"):
        client.get_bytes("https://commons.wikimedia.org/clip3.wav")
    assert transport_calls == 5
    assert client.circuit_open is True
    assert sleeps == [2.0, 4.0, 8.0, 16.0]

    # URL 4: immediately refused with ZERO network call and ZERO extra sleep!
    with pytest.raises(HttpCircuitBreakerOpenError, match="circuit breaker is open"):
        client.get_bytes("https://commons.wikimedia.org/clip4.wav")
    assert transport_calls == 5
    assert sleeps == [2.0, 4.0, 8.0, 16.0]


def test_pipeline_aborts_cleanly_when_circuit_breaker_trips(tmp_path: Path) -> None:
    calls: list[str] = []

    def _transport(
        url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        calls.append(url)
        return 429, {}, b"rate limited"

    client = PoliteHttpClient(
        min_interval_sec=0.0,
        max_retries=0,
        base_cooldown_sec=1.0,
        circuit_breaker_threshold=5,
        transport=_transport,
        sleep_fn=lambda _s: None,
        monotonic_fn=lambda: 100.0,
    )
    candidates = [
        _make_remote_candidate(
            f"palabra{i}",
            slug=f"LL-es-{i}.wav",
            audio_url=f"https://upload.wikimedia.org/clip_{i}.wav",
        )
        for i in range(20)
    ]

    with pytest.raises(HttpCircuitBreakerOpenError):
        run_build_pipeline(
            lang="es",
            candidates=candidates,
            output_dir=tmp_path / "out",
            http_client=client,
            workers=1,
        )
    # Stopped strictly at 5 consecutive 429s instead of hammering all 20 URLs!
    assert len(calls) == 5
    assert client.circuit_open is True


def test_raw_download_hash_filenames_and_atomic_download_write(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    # 1. Hash-keyed raw download filenames eliminate slash/underscore & cross-source collisions.
    f_slash = raw_download_filename("lingualibre", "sub/hola.wav")
    f_under = raw_download_filename("lingualibre", "sub_hola.wav")
    f_other_src = raw_download_filename("wiktionary_commons", "sub_hola.wav")
    assert f_slash != f_under
    assert f_under != f_other_src
    expected_prefix = hashlib.sha256(b"lingualibre:sub/hola.wav").hexdigest()[:24]
    assert f_slash == f"{expected_prefix}.wav"

    # 2. Successful download writes via `.tmp.<pid>.<rand>` + `os.replace()` leaving no temp files.
    replace_calls: list[tuple[Path, Path]] = []
    real_replace = os.replace

    def _spy_replace(src: os.PathLike[str] | str, dst: os.PathLike[str] | str) -> None:
        replace_calls.append((Path(src), Path(dst)))
        real_replace(src, dst)

    monkeypatch.setattr(os, "replace", _spy_replace)
    client = PoliteHttpClient(
        min_interval_sec=0.0,
        transport=lambda _u, _h, _t: (200, {}, b"RIFF_ATOMIC_WAV_BYTES"),
    )
    dest = tmp_path / "downloads" / f_slash
    client.download_to_file("https://upload.wikimedia.org/hola.wav", dest)

    assert dest.read_bytes() == b"RIFF_ATOMIC_WAV_BYTES"
    assert len(replace_calls) == 1
    src_tmp, dst_final = replace_calls[0]
    assert f".tmp.{os.getpid()}." in src_tmp.name
    assert dst_final == dest
    assert [p.name for p in dest.parent.iterdir()] == [dest.name]

    # 3. Simulated crash mid-replace preserves existing file & cleans up temp file!
    def _failing_replace(
        _src: os.PathLike[str] | str, _dst: os.PathLike[str] | str
    ) -> None:
        raise OSError("simulated power loss during os.replace")

    monkeypatch.setattr(os, "replace", _failing_replace)
    with pytest.raises(OSError, match="simulated power loss"):
        client.download_to_file("https://upload.wikimedia.org/hola.wav", dest)
    assert dest.read_bytes() == b"RIFF_ATOMIC_WAV_BYTES"
    assert [p.name for p in dest.parent.iterdir()] == [dest.name]


def test_conditioned_cache_hit_skips_ffmpeg_and_repairs_corrupt_cache(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    wav = write_speech_like_wav(tmp_path / "hola.wav", f0_hz=135.0, speech_ms=580)
    cache_dir = tmp_path / "_conditioned_cache"

    # Cold run invokes real ffmpeg and populates `{sha256}.opus` + `{sha256}.meta.json`.
    cold = audio_dsp.condition_audio_file(wav, cache_dir=cache_dir)
    cache_key = compute_audio_cache_key(
        wav,
        bitrate="20k",
        min_duration_ms=audio_dsp.MIN_DURATION_MS,
        max_duration_ms=audio_dsp.MAX_DURATION_MS,
        min_rms_dbfs=audio_dsp.MIN_SPEECH_RMS_DBFS,
        min_snr_db=audio_dsp.MIN_SNR_DB,
    )
    opus_cache_path = cache_dir / f"{cache_key}.opus"
    meta_cache_path = cache_dir / f"{cache_key}.meta.json"
    assert opus_cache_path.is_file()
    assert meta_cache_path.is_file()
    assert not any(".tmp." in p.name for p in cache_dir.iterdir())
    meta = json.loads(meta_cache_path.read_text(encoding="utf-8"))
    assert meta["opus_sha256"] == hashlib.sha256(cold.opus_bytes).hexdigest()

    # Warm run MUST skip ffmpeg completely!
    real_run_ffmpeg = audio_dsp._run_ffmpeg

    def _forbid_ffmpeg(*_args: object, **_kwargs: object) -> object:
        raise AssertionError("ffmpeg must NOT be invoked on conditioned cache hit!")

    monkeypatch.setattr(audio_dsp, "_run_ffmpeg", _forbid_ffmpeg)
    warm = audio_dsp.condition_audio_file(wav, cache_dir=cache_dir)
    assert warm == cold

    # Corrupted cached `.opus` (bit flip) is rejected by checksum and transparently repaired!
    ffmpeg_calls = 0

    def _counting_ffmpeg(args: list[str], *, timeout_sec: float = 30.0) -> object:
        nonlocal ffmpeg_calls
        ffmpeg_calls += 1
        return real_run_ffmpeg(args, timeout_sec=timeout_sec)

    monkeypatch.setattr(audio_dsp, "_run_ffmpeg", _counting_ffmpeg)
    corrupted = bytearray(opus_cache_path.read_bytes())
    corrupted[-1] ^= 0xFF
    opus_cache_path.write_bytes(bytes(corrupted))

    repaired = audio_dsp.condition_audio_file(wav, cache_dir=cache_dir)
    assert ffmpeg_calls > 0
    assert repaired.opus_bytes == cold.opus_bytes
    assert opus_cache_path.read_bytes() == cold.opus_bytes


def test_crash_safe_resume_and_process_pool_multi_worker_conditioning(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    terms = [("hola", 125.0), ("gracias", 132.0), ("agua", 210.0), ("casa", 220.0)]
    wav_payloads: dict[str, bytes] = {}
    candidates: list[AudioCandidate] = []
    for term, f0 in terms:
        wav_path = write_speech_like_wav(
            tmp_path / "src_wavs" / f"{term}.wav", f0_hz=f0, speech_ms=560
        )
        url = f"https://upload.wikimedia.org/es/{term}.wav"
        wav_payloads[url] = wav_path.read_bytes()
        candidates.append(
            _make_remote_candidate(
                term,
                slug=f"sub/{term}.wav",
                audio_url=url,
            )
        )

    download_counts: dict[str, int] = {}

    def _transport(
        url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        download_counts[url] = download_counts.get(url, 0) + 1
        return 200, {}, wav_payloads[url]

    client = PoliteHttpClient(min_interval_sec=0.0, transport=_transport)
    out_dir = tmp_path / "build_resume"

    # Spy wrapper around REAL ProcessPoolExecutor to verify multi-worker pool execution.
    pool_worker_counts: list[int] = []

    class _TrackingProcessPoolExecutor(ProcessPoolExecutor):
        def __init__(self, *args: object, **kwargs: object) -> None:
            mw = kwargs.get("max_workers")
            if isinstance(mw, int):
                pool_worker_counts.append(mw)
            super().__init__(*args, **kwargs)

    monkeypatch.setattr(cli, "ProcessPoolExecutor", _TrackingProcessPoolExecutor)

    # Run 1: partial run with first 2 clips using ProcessPoolExecutor (workers=2).
    report_partial = run_build_pipeline(
        lang="es",
        candidates=candidates[:2],
        output_dir=out_dir,
        http_client=client,
        workers=2,
    )
    assert report_partial["workers"] == 2
    assert report_partial["dsp_conditioned"] == 2
    assert pool_worker_counts == [2]
    assert sum(download_counts.values()) == 2
    # Verify raw downloads use SHA-256[:24] + ext naming (no slash-collision fallback).
    dl_dir = out_dir / "_raw_downloads"
    expected_first_two = {
        raw_download_filename(c.source_id, c.slug) for c in candidates[:2]
    }
    assert {p.name for p in dl_dir.iterdir()} == expected_first_two

    # Run 2: resume with all 4 clips using ProcessPoolExecutor (workers=2)!
    report_resumed = run_build_pipeline(
        lang="es",
        candidates=candidates,
        output_dir=out_dir,
        http_client=client,
        workers=2,
    )
    assert report_resumed["dsp_conditioned"] == 4
    assert pool_worker_counts == [2, 2]
    # First 2 URLs were NOT re-downloaded; each of the 4 URLs was downloaded exactly once!
    assert all(count == 1 for count in download_counts.values())
    assert len(download_counts) == 4
    cache_dir = out_dir / "_conditioned_cache"
    assert len(list(cache_dir.glob("*.opus"))) == 4
    assert len(list(cache_dir.glob("*.meta.json"))) == 4

    core_v = VpackVerifier.from_file(Path(str(report_resumed["core_pack_path"])))
    assert core_v.header.term_cnt == 4
    for term, _ in terms:
        assert core_v.lookup(term) is not None

    # Run 3: full warm resume with workers=1 MUST perform 0 HTTP requests AND 0 ffmpeg calls!
    def _forbid_ffmpeg(*_args: object, **_kwargs: object) -> object:
        raise AssertionError("Warm resume must skip ffmpeg via _conditioned_cache!")

    monkeypatch.setattr(audio_dsp, "_run_ffmpeg", _forbid_ffmpeg)
    report_warm = run_build_pipeline(
        lang="es",
        candidates=candidates,
        output_dir=out_dir,
        http_client=client,
        workers=1,
    )
    assert report_warm["dsp_conditioned"] == 4
    assert sum(download_counts.values()) == 4

    # Verify CLI parser accepts `--workers N` cleanly and runs multi-worker build!
    parser = build_parser()
    parsed = parser.parse_args(
        ["build", "--lang", "es", "--output-dir", str(out_dir), "--workers", "2"]
    )
    assert parsed.workers == 2

    # Run end-to-end CLI with --workers 2 on cached local files (0 ffmpeg calls!).
    ll_jsonl = tmp_path / "ll.jsonl"
    ll_jsonl.write_text(
        "\n".join(
            json.dumps(
                {
                    "filename": f"File:LL-Q1321 (spa)-Marreromarco-{term}.wav",
                    "license": "CC BY-SA 4.0",
                    "region": "es-MX",
                    "local_path": str(tmp_path / "src_wavs" / f"{term}.wav"),
                }
            )
            for term, _ in terms
        )
        + "\n",
        encoding="utf-8",
    )
    cli_out = tmp_path / "cli_mp"
    rc = cli_main(
        [
            "build",
            "--lang",
            "es",
            "--lingualibre-jsonl",
            str(ll_jsonl),
            "--output-dir",
            str(cli_out),
            "--cache-dir",
            str(cache_dir),
            "--workers",
            "2",
        ]
    )
    assert rc == 0
    cli_v = VpackVerifier.from_file(cli_out / "es-core-v1.vpack")
    assert cli_v.header.term_cnt == 4
