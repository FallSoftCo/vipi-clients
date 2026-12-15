"""Real-socket tests for HTTP keep-alive reuse, thread-safe rate limiting, concurrent downloads & skip-existing."""

from __future__ import annotations

import gzip
import http.server
import threading
import time
from pathlib import Path

import pytest

from ops.pronunciation_ingest.cli import build_parser, run_build_pipeline
from ops.pronunciation_ingest.downloader import (
    clamp_download_workers,
    download_candidates_concurrent,
    is_language_pack_complete,
)
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.orchestrator import run_multi_language_ingest
from ops.pronunciation_ingest.sources.http_client import (
    DEFAULT_USER_AGENT,
    HttpCircuitBreakerOpenError,
    PoliteHttpClient,
    close_thread_connections,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav


class _KeepAliveTestServer(http.server.ThreadingHTTPServer):
    """Real HTTP/1.1 keep-alive server counting accepted TCP connections."""

    allow_reuse_address = True

    def __init__(self, payload_map: dict[str, bytes]) -> None:
        self.payload_map = payload_map
        self.connection_count = 0
        self.request_count = 0
        self.seen_user_agents: list[str] = []
        self.drop_next_once = False
        self.mode_429 = False
        self._state_lock = threading.Lock()
        super().__init__(("127.0.0.1", 0), _KeepAliveHandler)

    def get_request(self):
        sock, addr = super().get_request()
        with self._state_lock:
            self.connection_count += 1
        return sock, addr


class _KeepAliveHandler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, _format: str, *_args: object) -> None:
        return

    def do_GET(self) -> None:
        srv: _KeepAliveTestServer = self.server  # type: ignore[assignment]
        with srv._state_lock:
            srv.request_count += 1
            srv.seen_user_agents.append(str(self.headers.get("User-Agent") or ""))
            if srv.drop_next_once:
                srv.drop_next_once = False
                # Simulate abrupt idle-socket close by peer before sending headers!
                self.close_connection = True
                return
            mode_429 = srv.mode_429

        if mode_429:
            body = b"rate limited"
            self.send_response(429)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Connection", "keep-alive")
            self.end_headers()
            self.wfile.write(body)
            return

        if self.path == "/redirect-target":
            self.send_response(302)
            self.send_header("Location", "/gzip-hello")
            self.send_header("Content-Length", "0")
            self.send_header("Connection", "keep-alive")
            self.end_headers()
            return

        if self.path == "/gzip-hello":
            raw = gzip.compress(b"hello-from-keepalive-gzip")
            self.send_response(200)
            self.send_header("Content-Encoding", "gzip")
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Connection", "keep-alive")
            self.end_headers()
            self.wfile.write(raw)
            return

        payload = srv.payload_map.get(self.path)
        if payload is None:
            body = b"not found"
            self.send_response(404)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Connection", "keep-alive")
            self.end_headers()
            self.wfile.write(body)
            return

        self.send_response(200)
        self.send_header("Content-Length", str(len(payload)))
        self.send_header("Connection", "keep-alive")
        self.end_headers()
        self.wfile.write(payload)


def test_user_agent_and_keepalive_socket_reuse_redirect_gzip_and_stale_recovery() -> (
    None
):
    assert "https://mambovipi.app" in DEFAULT_USER_AGENT
    assert "hello@mambovipi.app" in DEFAULT_USER_AGENT

    srv = _KeepAliveTestServer({f"/clip/{i}": f"audio-{i}".encode() for i in range(8)})
    thread = threading.Thread(target=srv.serve_forever, daemon=True)
    thread.start()
    port = srv.server_address[1]
    base = f"http://127.0.0.1:{port}"
    close_thread_connections()

    try:
        client = PoliteHttpClient(min_interval_sec=0.0, max_retries=1)
        # 8 sequential GETs on the same thread MUST reuse a SINGLE TCP connection!
        for i in range(8):
            assert client.get_bytes(f"{base}/clip/{i}") == f"audio-{i}".encode()
        assert srv.request_count == 8
        assert srv.connection_count == 1
        assert all("hello@mambovipi.app" in ua for ua in srv.seen_user_agents)

        # Redirect + gzip transparently decoded on the SAME keep-alive connection!
        assert (
            client.get_bytes(f"{base}/redirect-target") == b"hello-from-keepalive-gzip"
        )
        assert srv.connection_count == 1

        # Simulate peer abruptly closing the idle keep-alive socket -> auto-reconnect succeeds!
        srv.drop_next_once = True
        assert client.get_bytes(f"{base}/clip/0") == b"audio-0"
        assert srv.connection_count == 2
    finally:
        close_thread_connections()
        srv.shutdown()
        srv.server_close()


def test_concurrent_keepalive_downloader_circuit_breaker_and_stderr_progress(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    assert clamp_download_workers(0) == 1
    assert clamp_download_workers(6) == 6
    assert clamp_download_workers(99) == 12

    wav_bytes = write_speech_like_wav(
        tmp_path / "src.wav", f0_hz=145.0, speech_ms=520
    ).read_bytes()
    payloads = {f"/audio/{i}.wav": wav_bytes for i in range(24)}
    srv = _KeepAliveTestServer(payloads)
    thread = threading.Thread(target=srv.serve_forever, daemon=True)
    thread.start()
    base = f"http://127.0.0.1:{srv.server_address[1]}"

    try:
        accepted = [
            (
                AudioCandidate(
                    lang="es",
                    display_text=f"palabra{i}",
                    canonical_key=f"palabra{i}",
                    speaker_name="SpeakerA",
                    source_id="lingualibre",
                    raw_license="CC BY-SA 4.0",
                    source_url=f"https://commons.wikimedia.org/wiki/File:p{i}.wav",
                    slug=f"p{i}.wav",
                    audio_url=f"{base}/audio/{i}.wav",
                    region_tag="es-MX",
                ),
                LicenseId.CC_BY_SA_4_0,
            )
            for i in range(24)
        ]

        # Global rate limiter across 6 worker threads: 24 requests at 0.01s min_interval -> >= 0.18s.
        client = PoliteHttpClient(min_interval_sec=0.01, max_retries=1)
        t0 = time.monotonic()
        ready, rejected, stats = download_candidates_concurrent(
            accepted,
            dl_dir=tmp_path / "dl",
            conditioned_cache_dir=tmp_path / "cache",
            client=client,
            download_workers=6,
            progress_prefix="[1/34 es]",
            progress_every=12,
        )
        elapsed = time.monotonic() - t0
        assert len(ready) == 24
        assert rejected == []
        assert stats["downloaded"] == 24
        assert stats["download_workers"] == 6
        # Keep-alive reused sockets across 6 workers instead of opening 24 fresh TCP handshakes!
        assert srv.connection_count <= 6
        assert elapsed >= 0.18

        captured = capsys.readouterr()
        assert captured.out == ""
        assert (
            "[1/34 es] preselected 24 clips (0 cached, 24 to download)" in captured.err
        )
        assert "[1/34 es] downloaded 12/24" in captured.err
        assert "[1/34 es] downloaded 24/24" in captured.err

        # One simultaneous burst of 6 in-flight 429s coalesces into 1 wave (no false trip!),
        # while 5 persistent 429 waves DO trip the circuit breaker cleanly!
        barrier = threading.Barrier(6)
        wave_calls = 0
        wave_lock = threading.Lock()

        def _one_wave_429(
            _url: str, _h: dict[str, str], _t: float
        ) -> tuple[int, dict[str, str], bytes]:
            nonlocal wave_calls
            with wave_lock:
                idx = wave_calls
                wave_calls += 1
            if idx < 6:
                barrier.wait(timeout=5.0)
                return 429, {}, b"burst"
            return 200, {}, b"recovered"

        burst_client = PoliteHttpClient(
            min_interval_sec=0.0,
            max_retries=2,
            circuit_breaker_threshold=5,
            base_cooldown_sec=0.0,
            transport=_one_wave_429,
            sleep_fn=lambda _s: None,
        )
        burst_accepted = accepted[:6]
        b_ready, b_rej, _ = download_candidates_concurrent(
            burst_accepted,
            dl_dir=tmp_path / "dl_burst",
            conditioned_cache_dir=tmp_path / "cache",
            client=burst_client,
            download_workers=6,
        )
        assert len(b_ready) == 6
        assert b_rej == []
        assert burst_client.circuit_open is False

        # Persistent 429s across >=3 waves trip the circuit breaker & cancel pending futures!
        srv.mode_429 = True
        cb_client = PoliteHttpClient(
            min_interval_sec=0.0,
            max_retries=0,
            circuit_breaker_threshold=3,
            base_cooldown_sec=0.0,
            sleep_fn=lambda _s: None,
        )
        with pytest.raises(HttpCircuitBreakerOpenError):
            download_candidates_concurrent(
                accepted,
                dl_dir=tmp_path / "dl_429",
                conditioned_cache_dir=tmp_path / "cache",
                client=cb_client,
                download_workers=6,
            )
        assert cb_client.circuit_open is True
    finally:
        close_thread_connections()
        srv.shutdown()
        srv.server_close()


def test_skip_existing_verified_language_and_rebuild_if_corrupt(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    wav = write_speech_like_wav(tmp_path / "hola.wav", f0_hz=140.0, speech_ms=520)
    cand = AudioCandidate(
        lang="es",
        display_text="hola",
        canonical_key="hola",
        speaker_name="SpeakerA",
        source_id="lingualibre",
        raw_license="CC BY-SA 4.0",
        source_url="https://commons.wikimedia.org/wiki/File:hola.wav",
        slug="hola.wav",
        local_audio_path=wav,
        region_tag="es-MX",
    )
    out_dir = tmp_path / "out"
    run_build_pipeline(lang="es", candidates=[cand], output_dir=out_dir, workers=1)

    ok, terms, size = is_language_pack_complete(out_dir, "es")
    assert ok is True and terms == 1 and size >= 64

    # Re-running ingest with skip_existing=True MUST skip `es` without calling build_fn!
    def _forbid_build(**_kwargs: object) -> dict[str, object]:
        raise AssertionError("build_fn must NOT run when language is already verified!")

    report = run_multi_language_ingest(
        langs=["es"],
        output_dir=out_dir,
        cache_dir=tmp_path / "cache",
        build_fn=_forbid_build,
        skip_existing=True,
    )
    assert report["skipped_langs"] == ["es"]
    assert report["built_langs"] == ["es"]
    stderr = capsys.readouterr().err
    assert "[1/1 es] SKIP already built & verified" in stderr

    # Bit-flipping core pack MUST fail verification so corrupt packs are rebuilt, never skipped!
    core_path = out_dir / "v1" / "es" / "es-core-v1.vpack"
    corrupted = bytearray(core_path.read_bytes())
    corrupted[-1] ^= 0xFF
    core_path.write_bytes(bytes(corrupted))
    assert is_language_pack_complete(out_dir, "es") == (False, 0, 0)

    # Verify CLI parser exposes --download-workers and --skip-existing / --no-skip-existing!
    parser = build_parser()
    p_ing = parser.parse_args(
        [
            "ingest",
            "--langs",
            "es",
            "--output-dir",
            str(out_dir),
            "--download-workers",
            "8",
            "--no-skip-existing",
        ]
    )
    assert p_ing.download_workers == 8
    assert p_ing.skip_existing is False
    p_bld = parser.parse_args(
        [
            "build",
            "--lang",
            "es",
            "--output-dir",
            str(out_dir),
            "--download-workers",
            "4",
        ]
    )
    assert p_bld.download_workers == 4
