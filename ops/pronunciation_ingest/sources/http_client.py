"""Thread-safe polite HTTP client with persistent keep-alive connections & rate limiting."""

from __future__ import annotations

import email.utils
import gzip
import http.client
import json
import math
import os
import secrets
import ssl
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import zlib
from collections.abc import Callable
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.dsp_cache import atomic_write_bytes

DEFAULT_USER_AGENT = (
    "VipiPronunciationIngest/1.0 "
    "(https://mambovipi.app; hello@mambovipi.app) python-http"
)
DEFAULT_MAX_RETRY_AFTER_SEC = 300.0
DEFAULT_CIRCUIT_BREAKER_THRESHOLD = 5
DEFAULT_BASE_COOLDOWN_SEC = 2.0
MAX_REDIRECTS = 5
_MAX_POOLED_HOSTS_PER_THREAD = 32
_REDIRECT_STATUSES = frozenset({301, 302, 303, 307, 308})
_DEFAULT_SSL_CONTEXT = ssl.create_default_context()
_THREAD_LOCAL_POOL = threading.local()

TransportFn = Callable[[str, dict[str, str], float], tuple[int, dict[str, str], bytes]]


class HttpCircuitBreakerOpenError(RuntimeError):
    """Raised when consecutive 429/503 responses trip the global politeness circuit breaker."""


def _utc_now() -> datetime:
    return datetime.now(timezone.utc)


def parse_retry_after(
    value: str | None,
    *,
    now: datetime | None = None,
    max_seconds: float = DEFAULT_MAX_RETRY_AFTER_SEC,
) -> float | None:
    """Parse RFC 9110 `Retry-After` (delay-seconds OR HTTP-date), clamped to `[0, max_seconds]`."""
    if value is None:
        return None
    cleaned = value.strip()
    if not cleaned:
        return None

    try:
        numeric = float(cleaned)
    except ValueError:
        numeric = math.nan
    if math.isfinite(numeric):
        return max(0.0, min(max_seconds, numeric))

    try:
        dt = email.utils.parsedate_to_datetime(cleaned)
    except (TypeError, ValueError, IndexError, OverflowError):
        return None
    if dt is None:
        return None
    if dt.tzinfo is None:
        dt = dt.replace(tzinfo=timezone.utc)

    ref_now = now if now is not None else _utc_now()
    if ref_now.tzinfo is None:
        ref_now = ref_now.replace(tzinfo=timezone.utc)
    delta = (dt - ref_now).total_seconds()
    return max(0.0, min(max_seconds, delta))


def _thread_conns() -> dict[tuple[str, str, int], http.client.HTTPConnection]:
    conns: dict[tuple[str, str, int], http.client.HTTPConnection] | None = getattr(
        _THREAD_LOCAL_POOL, "conns", None
    )
    if conns is None:
        conns = {}
        _THREAD_LOCAL_POOL.conns = conns
    return conns


def close_thread_connections() -> None:
    """Close and clear all thread-local keep-alive HTTP(S) connections."""
    conns = _thread_conns()
    for conn in list(conns.values()):
        try:
            conn.close()
        except OSError:
            pass
    conns.clear()


def _open_connection(
    scheme: str, host: str, port: int, timeout_sec: float
) -> http.client.HTTPConnection:
    if scheme == "https":
        return http.client.HTTPSConnection(
            host, port, timeout=timeout_sec, context=_DEFAULT_SSL_CONTEXT
        )
    if scheme == "http":
        return http.client.HTTPConnection(host, port, timeout=timeout_sec)
    raise ValueError(f"Unsupported URL scheme: {scheme!r}")


def _decode_body(body: bytes, encoding: str) -> bytes:
    if not body or not encoding:
        return body
    enc = encoding.strip().lower()
    if enc == "gzip":
        return gzip.decompress(body)
    if enc == "deflate":
        try:
            return zlib.decompress(body)
        except zlib.error:
            return zlib.decompress(body, -zlib.MAX_WBITS)
    return body


def _safe_request_target(parsed: urllib.parse.SplitResult) -> str:
    raw_path = parsed.path or "/"
    safe_path = urllib.parse.quote(raw_path, safe="/:@!$&'()*+,;=-._~%")
    if not parsed.query:
        return safe_path
    safe_query = urllib.parse.quote(parsed.query, safe="=&/:@!$'()*+,;-._~%?")
    return f"{safe_path}?{safe_query}"


def _keepalive_get_once(
    url: str, headers: dict[str, str], timeout_sec: float
) -> tuple[int, dict[str, str], bytes]:
    parsed = urllib.parse.urlsplit(url)
    scheme = parsed.scheme.lower()
    host = parsed.hostname
    if not host or scheme not in ("http", "https"):
        raise ValueError(f"Invalid HTTP(S) URL: {url!r}")
    port = parsed.port or (443 if scheme == "https" else 80)
    key = (scheme, host.lower(), port)
    target = _safe_request_target(parsed)

    req_headers = dict(headers)
    req_headers.setdefault("Connection", "keep-alive")
    req_headers.setdefault("Accept-Encoding", "gzip, deflate")

    conns = _thread_conns()
    for retry_stale in (True, False):
        conn = conns.get(key)
        reused = conn is not None
        if conn is None:
            if len(conns) >= _MAX_POOLED_HOSTS_PER_THREAD:
                oldest_key = next(iter(conns))
                old_conn = conns.pop(oldest_key)
                try:
                    old_conn.close()
                except OSError:
                    pass
            conn = _open_connection(scheme, host, port, timeout_sec)
            conns[key] = conn
        else:
            conn.timeout = timeout_sec
            if conn.sock is not None:
                try:
                    conn.sock.settimeout(timeout_sec)
                except OSError:
                    pass

        try:
            conn.request("GET", target, headers=req_headers)
            resp = conn.getresponse()
            body = resp.read()
            status = int(resp.status)
            resp_headers = {k.lower(): v for k, v in resp.getheaders()}
            if resp.will_close or resp_headers.get("connection", "").lower() == "close":
                conns.pop(key, None)
                try:
                    conn.close()
                except OSError:
                    pass
            decoded = _decode_body(body, resp_headers.get("content-encoding", ""))
            return status, resp_headers, decoded
        except (
            http.client.HTTPException,
            BrokenPipeError,
            ConnectionResetError,
            ConnectionAbortedError,
            TimeoutError,
            OSError,
        ):
            conns.pop(key, None)
            try:
                conn.close()
            except OSError:
                pass
            if reused and retry_stale:
                continue
            raise

    raise RuntimeError(f"Keep-alive request failed unexpectedly for {url}")


def _default_transport(
    url: str, headers: dict[str, str], timeout_sec: float
) -> tuple[int, dict[str, str], bytes]:
    """Thread-local keep-alive HTTP(S) transport with automatic redirect & gzip handling."""
    current_url = url
    req_headers = dict(headers)
    for _ in range(MAX_REDIRECTS + 1):
        status, resp_headers, body = _keepalive_get_once(
            current_url, req_headers, timeout_sec
        )
        if status in _REDIRECT_STATUSES and resp_headers.get("location"):
            next_url = urllib.parse.urljoin(current_url, resp_headers["location"])
            old_host = (urllib.parse.urlsplit(current_url).hostname or "").lower()
            new_host = (urllib.parse.urlsplit(next_url).hostname or "").lower()
            if new_host != old_host:
                req_headers = {
                    k: v
                    for k, v in req_headers.items()
                    if k.lower() not in ("authorization", "cookie")
                }
            current_url = next_url
            continue
        return status, resp_headers, body
    raise RuntimeError(f"Exceeded {MAX_REDIRECTS} HTTP redirects fetching {url}")


@dataclass
class PoliteHttpClient:
    """Thread-safe rate-throttled, Retry-After + global-cooldown + circuit-breaker client."""

    user_agent: str = DEFAULT_USER_AGENT
    min_interval_sec: float = 0.20
    timeout_sec: float = 20.0
    max_retries: int = 3
    max_retry_after_sec: float = DEFAULT_MAX_RETRY_AFTER_SEC
    circuit_breaker_threshold: int = DEFAULT_CIRCUIT_BREAKER_THRESHOLD
    base_cooldown_sec: float = DEFAULT_BASE_COOLDOWN_SEC
    transport: TransportFn = _default_transport
    sleep_fn: Callable[[float], None] = time.sleep
    monotonic_fn: Callable[[], float] = time.monotonic
    now_fn: Callable[[], datetime] = _utc_now
    _last_request_ts: float = 0.0
    _cooldown_until: float = 0.0
    _consecutive_rate_limits: int = 0
    _consecutive_successes: int = 0
    _base_min_interval_sec: float = field(default=0.0, init=False, repr=False)
    _rate_limit_wave_id: int = 0
    _circuit_open: bool = False
    _lock: threading.Lock = field(
        default_factory=threading.Lock, init=False, repr=False, compare=False
    )

    def __post_init__(self) -> None:
        self._base_min_interval_sec = self.min_interval_sec
        if self.circuit_breaker_threshold < 1:
            raise ValueError(
                f"circuit_breaker_threshold must be >= 1, got {self.circuit_breaker_threshold}"
            )
        if self.max_retry_after_sec < 0:
            raise ValueError(
                f"max_retry_after_sec must be >= 0, got {self.max_retry_after_sec}"
            )
        if self.base_cooldown_sec < 0:
            raise ValueError(
                f"base_cooldown_sec must be >= 0, got {self.base_cooldown_sec}"
            )

    @property
    def circuit_open(self) -> bool:
        """Whether consecutive 429/503 responses have tripped the circuit breaker."""
        with self._lock:
            return self._circuit_open

    @property
    def consecutive_rate_limits(self) -> int:
        """Current count of consecutive 429/503 responses across all URLs."""
        with self._lock:
            return self._consecutive_rate_limits

    def reset_circuit_breaker(self) -> None:
        """Manually reset the circuit breaker and global cooldown state."""
        with self._lock:
            self._circuit_open = False
            self._consecutive_rate_limits = 0
            self._cooldown_until = 0.0

    def _assert_circuit_closed(self, url: str) -> None:
        with self._lock:
            if self._circuit_open:
                raise HttpCircuitBreakerOpenError(
                    f"HTTP circuit breaker is open after {self._consecutive_rate_limits} "
                    f"consecutive rate-limit/unavailable responses; refusing {url}"
                )

    def _throttle(self, url: str = "") -> int:
        real_clock = self.monotonic_fn is time.monotonic
        while True:
            with self._lock:
                if self._circuit_open:
                    raise HttpCircuitBreakerOpenError(
                        f"HTTP circuit breaker is open after {self._consecutive_rate_limits} "
                        f"consecutive rate-limit/unavailable responses; refusing {url}"
                    )
                now = self.monotonic_fn()
                target_ts = now
                if self.min_interval_sec > 0 and self._last_request_ts > 0:
                    target_ts = max(
                        target_ts, self._last_request_ts + self.min_interval_sec
                    )
                if self._cooldown_until > 0:
                    target_ts = max(target_ts, self._cooldown_until)
                    if now >= self._cooldown_until or not real_clock:
                        self._cooldown_until = 0.0
                wait = max(0.0, target_ts - now)
                self._last_request_ts = target_ts
                wave_id = self._rate_limit_wave_id

            if wait <= 0:
                return wave_id
            self.sleep_fn(wait)
            with self._lock:
                if self._circuit_open:
                    raise HttpCircuitBreakerOpenError(
                        f"HTTP circuit breaker is open after {self._consecutive_rate_limits} "
                        f"consecutive rate-limit/unavailable responses; refusing {url}"
                    )
                if not real_clock or self._cooldown_until <= self.monotonic_fn():
                    return max(wave_id, self._rate_limit_wave_id)

    def _record_success(self) -> None:
        with self._lock:
            self._consecutive_rate_limits = 0
            self._consecutive_successes += 1
            if (
                self.monotonic_fn is time.monotonic
                and self._consecutive_successes >= 10
                and self.min_interval_sec > self._base_min_interval_sec
            ):
                self.min_interval_sec = max(
                    self._base_min_interval_sec, self.min_interval_sec - 0.05
                )
                self._consecutive_successes = 0
            now = self.monotonic_fn()
            if now >= self._cooldown_until or self.monotonic_fn is not time.monotonic:
                self._cooldown_until = 0.0

    def _record_rate_limit(
        self,
        status: int,
        lower_headers: dict[str, str],
        url: str,
        *,
        req_wave_id: int,
    ) -> None:
        with self._lock:
            if self._circuit_open:
                raise HttpCircuitBreakerOpenError(
                    f"HTTP circuit breaker is open after {self._consecutive_rate_limits} "
                    f"consecutive rate-limit/unavailable responses; refusing {url}"
                )
            # Coalesce simultaneous in-flight 429s from the same concurrent burst wave so
            # one transient burst across N workers counts as 1 wave, not N!
            if req_wave_id >= self._rate_limit_wave_id:
                self._rate_limit_wave_id += 1
                self._consecutive_rate_limits += 1
                if self.monotonic_fn is time.monotonic:
                    self.min_interval_sec = min(
                        2.0, max(self.min_interval_sec * 1.35, 0.75)
                    )
            count = self._consecutive_rate_limits
            if count >= self.circuit_breaker_threshold:
                self._circuit_open = True
                raise HttpCircuitBreakerOpenError(
                    f"HTTP circuit breaker tripped after "
                    f"{count} consecutive {status} responses fetching {url}"
                )
            retry_after_sec = parse_retry_after(
                lower_headers.get("retry-after"),
                now=self.now_fn(),
                max_seconds=self.max_retry_after_sec,
            )
            exp_cooldown = min(
                self.max_retry_after_sec,
                self.base_cooldown_sec * (2 ** (max(1, count) - 1)),
            )
            delay = (
                min(self.max_retry_after_sec, max(retry_after_sec, exp_cooldown))
                if retry_after_sec is not None
                else exp_cooldown
            )
            self._cooldown_until = max(
                self._cooldown_until, self.monotonic_fn() + delay
            )

    def get_bytes(
        self,
        url: str,
        *,
        params: dict[str, str | int] | None = None,
        extra_headers: dict[str, str] | None = None,
    ) -> bytes:
        full_url = url
        if params:
            encoded = urllib.parse.urlencode(params)
            sep = "&" if "?" in url else "?"
            full_url = f"{url}{sep}{encoded}"

        self._assert_circuit_closed(full_url)
        headers = {"User-Agent": self.user_agent, "Accept": "*/*"}
        if extra_headers:
            headers.update(extra_headers)

        last_err: Exception | None = None
        for attempt in range(self.max_retries + 1):
            wave_id = self._throttle(full_url)
            try:
                status, resp_headers, body = self.transport(
                    full_url, headers, self.timeout_sec
                )
            except (
                urllib.error.URLError,
                http.client.HTTPException,
                TimeoutError,
                OSError,
            ) as exc:
                last_err = exc
                if attempt >= self.max_retries:
                    raise RuntimeError(
                        f"HTTP request failed for {full_url}: {exc}"
                    ) from exc
                self.sleep_fn(min(4.0, 0.5 * (2**attempt)))
                continue

            if 200 <= status < 300:
                self._record_success()
                return body

            lower_headers = {k.lower(): v for k, v in resp_headers.items()}
            if status in (429, 503):
                self._record_rate_limit(
                    status, lower_headers, full_url, req_wave_id=wave_id
                )
                if attempt < self.max_retries:
                    continue
                raise RuntimeError(f"HTTP {status} fetching {full_url}: {body[:200]!r}")

            if status in (500, 502, 504) and attempt < self.max_retries:
                self.sleep_fn(min(10.0, 0.75 * (2**attempt)))
                continue

            raise RuntimeError(f"HTTP {status} fetching {full_url}: {body[:200]!r}")

        raise RuntimeError(f"HTTP retries exhausted for {full_url}: {last_err}")

    def get_json(
        self,
        url: str,
        *,
        params: dict[str, str | int] | None = None,
        extra_headers: dict[str, str] | None = None,
    ) -> dict[str, object]:
        headers = {"Accept": "application/json"}
        if extra_headers:
            headers.update(extra_headers)
        raw = self.get_bytes(url, params=params, extra_headers=headers)
        parsed = json.loads(raw.decode("utf-8"))
        if not isinstance(parsed, dict):
            raise ValueError(
                f"Expected JSON object from {url}, got {type(parsed).__name__}"
            )
        return parsed

    def download_to_file(self, url: str, dest: Path) -> Path:
        """Download `url` and commit atomically via `.tmp.<pid>.<rand>` + `os.replace()`."""
        data = self.get_bytes(url)
        return atomic_write_bytes(dest, data)

    def download_to_file_streaming(
        self,
        url: str,
        dest: Path,
        *,
        chunk_size: int = 262_144,
        timeout_sec: float | None = None,
    ) -> Path:
        """Stream a large archive (`tar.gz`, `tar.bz2`, `jsonl.gz`) crash-safely to `dest`."""
        if self.transport is not _default_transport:
            return self.download_to_file(url, dest)

        self._assert_circuit_closed(url)
        headers = {"User-Agent": self.user_agent, "Accept": "*/*"}
        eff_timeout = max(self.timeout_sec, timeout_sec or 60.0)
        dest.parent.mkdir(parents=True, exist_ok=True)
        last_err: Exception | None = None

        for attempt in range(self.max_retries + 1):
            wave_id = self._throttle(url)
            tmp_path = (
                dest.parent / f".{dest.name}.tmp.{os.getpid()}.{secrets.token_hex(6)}"
            )
            req = urllib.request.Request(url, headers=headers, method="GET")
            try:
                with urllib.request.urlopen(req, timeout=eff_timeout) as resp:
                    status = int(getattr(resp, "status", 200))
                    if 200 <= status < 300:
                        with tmp_path.open("wb") as fh:
                            while chunk := resp.read(chunk_size):
                                fh.write(chunk)
                            fh.flush()
                            os.fsync(fh.fileno())
                        os.replace(tmp_path, dest)
                        self._record_success()
                        return dest
                    tmp_path.unlink(missing_ok=True)
                    raise RuntimeError(f"HTTP {status} streaming {url}")
            except urllib.error.HTTPError as exc:
                tmp_path.unlink(missing_ok=True)
                status = int(exc.code)
                lower_headers = (
                    {k.lower(): v for k, v in exc.headers.items()}
                    if exc.headers
                    else {}
                )
                if status in (429, 503):
                    self._record_rate_limit(
                        status, lower_headers, url, req_wave_id=wave_id
                    )
                    if attempt < self.max_retries:
                        continue
                elif status in (500, 502, 504) and attempt < self.max_retries:
                    self.sleep_fn(min(10.0, 0.75 * (2**attempt)))
                    continue
                raise RuntimeError(f"HTTP {status} streaming {url}") from exc
            except (
                urllib.error.URLError,
                http.client.HTTPException,
                TimeoutError,
                OSError,
            ) as exc:
                tmp_path.unlink(missing_ok=True)
                last_err = exc
                if attempt >= self.max_retries:
                    raise RuntimeError(f"HTTP stream failed for {url}: {exc}") from exc
                self.sleep_fn(min(4.0, 0.5 * (2**attempt)))

        raise RuntimeError(f"HTTP stream retries exhausted for {url}: {last_err}")
