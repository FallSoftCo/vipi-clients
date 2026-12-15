"""Polite HTTP client with Wikimedia-compliant User-Agent, throttling, cooldowns, and retries."""

from __future__ import annotations

import email.utils
import json
import math
import time
import urllib.error
import urllib.parse
import urllib.request
from collections.abc import Callable
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.dsp_cache import atomic_write_bytes

DEFAULT_USER_AGENT = (
    "VipiPronunciationIngest/1.0 "
    "(https://vipi.app; pronunciation-ingest@vipi.app) python-urllib"
)
DEFAULT_MAX_RETRY_AFTER_SEC = 300.0
DEFAULT_CIRCUIT_BREAKER_THRESHOLD = 5
DEFAULT_BASE_COOLDOWN_SEC = 2.0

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


def _default_transport(
    url: str, headers: dict[str, str], timeout_sec: float
) -> tuple[int, dict[str, str], bytes]:
    req = urllib.request.Request(url, headers=headers, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=timeout_sec) as resp:
            status = getattr(resp, "status", 200)
            resp_headers = {k.lower(): v for k, v in resp.headers.items()}
            return int(status), resp_headers, resp.read()
    except urllib.error.HTTPError as exc:
        resp_headers = (
            {k.lower(): v for k, v in exc.headers.items()} if exc.headers else {}
        )
        body = exc.read() if exc.fp is not None else b""
        return int(exc.code), resp_headers, body


@dataclass
class PoliteHttpClient:
    """Rate-throttled, Retry-After + global-cooldown + circuit-breaker HTTP client."""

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
    _circuit_open: bool = False

    def __post_init__(self) -> None:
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
        return self._circuit_open

    @property
    def consecutive_rate_limits(self) -> int:
        """Current count of consecutive 429/503 responses across all URLs."""
        return self._consecutive_rate_limits

    def reset_circuit_breaker(self) -> None:
        """Manually reset the circuit breaker and global cooldown state."""
        self._circuit_open = False
        self._consecutive_rate_limits = 0
        self._cooldown_until = 0.0

    def _throttle(self) -> None:
        now = self.monotonic_fn()
        interval_wait = 0.0
        if self.min_interval_sec > 0 and self._last_request_ts > 0:
            elapsed = now - self._last_request_ts
            if elapsed < self.min_interval_sec:
                interval_wait = self.min_interval_sec - elapsed

        cooldown_wait = 0.0
        if self._cooldown_until > 0:
            remaining = self._cooldown_until - now
            if remaining > 0:
                cooldown_wait = remaining
            self._cooldown_until = 0.0

        wait = max(interval_wait, cooldown_wait)
        if wait > 0:
            self.sleep_fn(wait)
        self._last_request_ts = self.monotonic_fn()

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

        if self._circuit_open:
            raise HttpCircuitBreakerOpenError(
                f"HTTP circuit breaker is open after {self._consecutive_rate_limits} "
                f"consecutive rate-limit/unavailable responses; refusing {full_url}"
            )

        headers = {"User-Agent": self.user_agent, "Accept": "*/*"}
        if extra_headers:
            headers.update(extra_headers)

        last_err: Exception | None = None
        for attempt in range(self.max_retries + 1):
            self._throttle()
            try:
                status, resp_headers, body = self.transport(
                    full_url, headers, self.timeout_sec
                )
            except (urllib.error.URLError, TimeoutError, OSError) as exc:
                last_err = exc
                if attempt >= self.max_retries:
                    raise RuntimeError(
                        f"HTTP request failed for {full_url}: {exc}"
                    ) from exc
                self.sleep_fn(min(4.0, 0.5 * (2**attempt)))
                continue

            if 200 <= status < 300:
                self._consecutive_rate_limits = 0
                self._cooldown_until = 0.0
                return body

            lower_headers = {k.lower(): v for k, v in resp_headers.items()}
            if status in (429, 503):
                self._consecutive_rate_limits += 1
                if self._consecutive_rate_limits >= self.circuit_breaker_threshold:
                    self._circuit_open = True
                    raise HttpCircuitBreakerOpenError(
                        f"HTTP circuit breaker tripped after "
                        f"{self._consecutive_rate_limits} consecutive {status} "
                        f"responses fetching {full_url}"
                    )
                retry_after_sec = parse_retry_after(
                    lower_headers.get("retry-after"),
                    now=self.now_fn(),
                    max_seconds=self.max_retry_after_sec,
                )
                exp_cooldown = min(
                    self.max_retry_after_sec,
                    self.base_cooldown_sec * (2 ** (self._consecutive_rate_limits - 1)),
                )
                delay = (
                    min(self.max_retry_after_sec, max(retry_after_sec, exp_cooldown))
                    if retry_after_sec is not None
                    else exp_cooldown
                )
                self._cooldown_until = max(
                    self._cooldown_until, self.monotonic_fn() + delay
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
