#!/usr/bin/env python3
"""Publish and verify Vipi's universal clean-room v3 pronunciation pack on BunnyCDN.

Uploads strictly additively under `pron-v3/` on Bunny Storage (`voices.mambovipi.app`),
never touching `/v1/`, `/studio-v1/`, `/slang-v1/`, `/grammar-v1/`, or `/models/`:
  - `pron-v3/vipi-pron-dualhead-v3.int8.onnx` (`43,702,819 B`)
  - `pron-v3/vipi-pron-scorer-headc-v3.int8.onnx` (`2,013,196 B`)
  - `pron-v3/tokens_v3.txt` (`555 B`)

Verifies exact byte sizes and SHA-256 digests pinned in `PronunciationV3Core` before
uploading, purges edge URLs if an account API key is configured, and performs a live
HTTPS GET byte + SHA-256 verification against `https://voices.mambovipi.app/pron-v3/`.
"""

from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import sys
import time
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from ops.pronunciation_ingest.bunny_upload import (  # noqa: E402
    CACHE_CONTROL_IMMUTABLE_ASSET,
    DEFAULT_BUNNY_ENV_PATH,
    BunnyTransportFn,
    BunnyVoicesConfig,
    _default_bunny_transport,
    _list_remote_dir_checksums,
    _purge_cdn_url,
)

CDN_PREFIX = "pron-v3"

# Pinned clean-room v3 assets matching PronunciationV3Core + PronunciationPackStore.
PINNED_ASSETS: tuple[tuple[str, int, str, str], ...] = (
    (
        "tokens_v3.txt",
        555,
        "1942e5d4fcf24df6e817d21c68a049f2eba343fdea827f796dc90e793d55a98c",
        "text/plain; charset=utf-8",
    ),
    (
        "vipi-pron-scorer-headc-v3.int8.onnx",
        2_013_196,
        "7fa0feb1519db9232d9c48ed94444ddda3a5cdb891cc8e57101ef47d69272877",
        "application/octet-stream",
    ),
    (
        "vipi-pron-dualhead-v3.int8.onnx",
        43_702_819,
        "7959c75a9e983c9f83b8c39586bcd6b0cca17c709e76a03fe2eff11039784462",
        "application/octet-stream",
    ),
)


def _sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def _assert_pron_prefix(rel_path: str) -> None:
    clean = rel_path.lstrip("/")
    if not clean.startswith(f"{CDN_PREFIX}/") or ".." in clean.split("/"):
        raise ValueError(f"Refusing path outside {CDN_PREFIX}/: {rel_path!r}")


def verify_local_assets(models_dir: Path) -> list[tuple[str, Path, int, str, str]]:
    verified: list[tuple[str, Path, int, str, str]] = []
    for name, expected_bytes, expected_sha, content_type in PINNED_ASSETS:
        src = models_dir / name
        if not src.is_file():
            raise FileNotFoundError(f"Missing pinned v3 asset: {src}")
        actual_bytes = src.stat().st_size
        actual_sha = _sha256_file(src)
        if actual_bytes != expected_bytes or actual_sha != expected_sha:
            raise RuntimeError(
                f"Asset mismatch for {name}: bytes {actual_bytes}!={expected_bytes} "
                f"sha {actual_sha}!={expected_sha}"
            )
        verified.append((f"{CDN_PREFIX}/{name}", src, actual_bytes, actual_sha, content_type))
    return verified


def upload_asset_bunny(
    config: BunnyVoicesConfig,
    rel_path: str,
    local_path: Path,
    local_sha: str,
    content_type: str,
    *,
    transport: BunnyTransportFn = _default_bunny_transport,
    max_retries: int = 3,
) -> tuple[str, int]:
    _assert_pron_prefix(rel_path)
    data = local_path.read_bytes()
    url = f"https://{config.storage_host}/{config.storage_zone}/{rel_path.lstrip('/')}"
    headers = {
        "AccessKey": config.storage_password,
        "Content-Type": content_type,
        "Cache-Control": CACHE_CONTROL_IMMUTABLE_ASSET,
        "Checksum": local_sha.upper(),
    }
    last_status = 0
    for attempt in range(max_retries + 1):
        try:
            status, _ = transport("PUT", url, headers, data, 240.0)
            if 200 <= status < 300:
                return rel_path, len(data)
            last_status = status
        except Exception:
            last_status = 0
        if attempt < max_retries:
            time.sleep(min(8.0, 1.5 * (2**attempt)))
    raise RuntimeError(f"Bunny PUT failed for {rel_path}: HTTP {last_status}")


def verify_live_cdn(cdn_base_url: str) -> dict[str, dict[str, object]]:
    receipts: dict[str, dict[str, object]] = {}
    base = cdn_base_url.rstrip("/")
    for name, expected_bytes, expected_sha, _ in PINNED_ASSETS:
        url = f"{base}/{CDN_PREFIX}/{name}"
        req = urllib.request.Request(url, headers={"Accept": "application/octet-stream"})
        h = hashlib.sha256()
        total = 0
        with urllib.request.urlopen(req, timeout=120.0) as resp:
            status = int(getattr(resp, "status", 200))
            if status != 200:
                raise RuntimeError(f"Live CDN GET {url} returned HTTP {status}")
            while True:
                chunk = resp.read(1024 * 1024)
                if not chunk:
                    break
                h.update(chunk)
                total += len(chunk)
        actual_sha = h.hexdigest()
        if total != expected_bytes or actual_sha != expected_sha:
            raise RuntimeError(
                f"Live CDN mismatch for {url}: bytes {total}!={expected_bytes} "
                f"sha {actual_sha}!={expected_sha}"
            )
        receipts[name] = {"url": url, "status": 200, "bytes": total, "sha256": actual_sha}
    return receipts


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--models-dir",
        type=Path,
        required=True,
        help="Directory containing the 3 pinned v3 pronunciation pack files",
    )
    parser.add_argument(
        "--env-file",
        type=Path,
        default=DEFAULT_BUNNY_ENV_PATH,
        help="Path to bunny-voices.env credentials",
    )
    parser.add_argument("--dry-run", action="store_true", help="Verify local files only")
    args = parser.parse_args(argv)

    assets = verify_local_assets(args.models_dir)
    if args.dry_run:
        print(
            json.dumps(
                {"dry_run": True, "verified": [{"path": r, "bytes": b, "sha256": s} for r, _, b, s, _ in assets]},
                indent=2,
            )
        )
        return 0

    config = BunnyVoicesConfig.from_env_file(args.env_file)
    remote = _list_remote_dir_checksums(config, CDN_PREFIX, _default_bunny_transport)

    uploaded: list[str] = []
    skipped: list[str] = []
    for rel_path, local_path, size_bytes, sha_hex, content_type in assets:
        filename = local_path.name
        existing = remote.get(filename)
        if existing == (size_bytes, sha_hex):
            skipped.append(rel_path)
            continue
        upload_asset_bunny(config, rel_path, local_path, sha_hex, content_type)
        uploaded.append(rel_path)
        if config.account_api_key:
            _purge_cdn_url(
                config,
                f"{config.cdn_base_url.rstrip('/')}/{rel_path}",
                _default_bunny_transport,
            )

    live = verify_live_cdn(config.cdn_base_url)
    print(json.dumps({"ok": True, "uploaded": uploaded, "skipped": skipped, "live": live}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
