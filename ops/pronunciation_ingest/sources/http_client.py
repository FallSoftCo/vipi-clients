"""Polite HTTP client with Wikimedia-compliant User-Agent, throttling, and retries."""

from __future__ import annotations

import json
import time
import urllib.error
import urllib.parse
import urllib.request
from collections.abc import Callable
from dataclasses import dataclass
from pathlib import Path

DEFAULT_USER_AGENT = (
    "VipiPronunciationIngest/1.0 "
    "(https://vipi.app; pronunciation-ingest@vipi.app) python-urllib"
)

TransportFn = Callable[[str, dict[str, str], float], tuple[int, dict[str, str], bytes]]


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
    """Rate-throttled, retry-aware HTTP client for open-corpus ingestion."""

    user_agent: str = DEFAULT_USER_AGENT
    min_interval_sec: float = 0.20
    timeout_sec: float = 20.0
    max_retries: int = 3
    transport: TransportFn = _default_transport
    _last_request_ts: float = 0.0

    def _throttle(self) -> None:
        if self.min_interval_sec <= 0:
            return
        now = time.monotonic()
        elapsed = now - self._last_request_ts
        if self._last_request_ts > 0 and elapsed < self.min_interval_sec:
            time.sleep(self.min_interval_sec - elapsed)
        self._last_request_ts = time.monotonic()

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
                time.sleep(min(4.0, 0.5 * (2**attempt)))
                continue

            if 200 <= status < 300:
                return body

            if status in (429, 500, 502, 503, 504) and attempt < self.max_retries:
                retry_after = resp_headers.get("retry-after")
                delay = min(10.0, 0.75 * (2**attempt))
                if retry_after and retry_after.isdigit():
                    delay = min(15.0, float(retry_after))
                time.sleep(delay)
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
        data = self.get_bytes(url)
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)
        return dest
