"""Concurrent, resumable Bunny Storage uploader & Pull Zone purger for Vipi voice packs.

Reads credentials from `/home/ai/.config/vipi/bunny-voices.env` (never logs secrets),
verifies the entire CDN tree before upload, skips unchanged remote files via Bunny
Storage SHA-256 checksums, uploads all `v1/{lang}/...` assets BEFORE atomically
uploading `v1/catalog-v1.json` last, and invalidates changed edge-cached URLs (or the
entire Pull Zone cache when > 10 assets change and `BUNNY_VOICES_PULL_ZONE_ID` is set).
"""

from __future__ import annotations

import json
import re
import time
import urllib.error
import urllib.parse
import urllib.request
from collections.abc import Callable
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import dataclass
from pathlib import Path

from ops.pronunciation_ingest.catalog import (
    DEFAULT_CDN_BASE_URL,
    validate_catalog_manifest_parity,
)
from ops.pronunciation_ingest.vpack_writer import sha256_file

DEFAULT_BUNNY_ENV_PATH = Path("/home/ai/.config/vipi/bunny-voices.env")
DEFAULT_BUNNY_STORAGE_HOST = "storage.bunnycdn.com"
BUNNY_PURGE_URL = "https://api.bunny.net/purge"
BUNNY_PULLZONE_API_BASE = "https://api.bunny.net/pullzone"
PULLZONE_PURGE_ASSET_THRESHOLD = 10

# Safe CDN Cache-Control policy: `immutable` is ONLY permitted on content-hashed paths!
CACHE_CONTROL_CATALOG = "public, max-age=300"
CACHE_CONTROL_MUTABLE_ASSET = "public, max-age=3600"
CACHE_CONTROL_IMMUTABLE_ASSET = "public, max-age=31536000, immutable"

_IMMUTABLE_CDN_PATH_RE = re.compile(
    r"^v1/[a-z]{2,8}/(?:[a-z]{2,8}-core-v1-[0-9a-f]{8,64}\.vpack|bloom-v1-[0-9a-f]{8,64}\.bin)$"
)
_CORE_OR_BLOOM_PATH_RE = re.compile(
    r"^v1/[a-z]{2,8}/(?:[a-z]{2,8}-core-v1(?:-[0-9a-f]{8,64})?\.vpack|bloom-v1(?:-[0-9a-f]{8,64})?\.bin)$"
)


def is_immutable_cdn_path(rel_path: str) -> bool:
    """Return True ONLY for content-hashed immutable CDN asset paths."""
    return bool(_IMMUTABLE_CDN_PATH_RE.fullmatch(rel_path.strip("/")))


def cache_control_for_cdn_path(rel_path: str) -> str:
    """Return safe Cache-Control header: never `immutable` on unversioned mutable paths."""
    clean = rel_path.strip("/")
    if clean == "v1/catalog-v1.json":
        return CACHE_CONTROL_CATALOG
    if is_immutable_cdn_path(clean):
        return CACHE_CONTROL_IMMUTABLE_ASSET
    return CACHE_CONTROL_MUTABLE_ASSET


# Transport signature: (method, url, headers, body, timeout_sec) -> (status, response_bytes)
BunnyTransportFn = Callable[
    [str, str, dict[str, str], bytes | None, float], tuple[int, bytes]
]


def _default_bunny_transport(
    method: str,
    url: str,
    headers: dict[str, str],
    body: bytes | None,
    timeout_sec: float,
) -> tuple[int, bytes]:
    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout_sec) as resp:
            return int(getattr(resp, "status", 200)), resp.read()
    except urllib.error.HTTPError as exc:
        err_body = exc.read() if exc.fp is not None else b""
        return int(exc.code), err_body


def _parse_env_file(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    if not path.is_file():
        raise FileNotFoundError(f"Bunny env file not found: {path}")
    for raw_line in path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        if line.startswith("export "):
            line = line[7:].strip()
        key, val = line.split("=", 1)
        key = key.strip()
        val = val.strip()
        if len(val) >= 2 and val[0] == val[-1] and val[0] in ("'", '"'):
            val = val[1:-1]
        if key:
            values[key] = val
    return values


@dataclass(frozen=True, slots=True)
class BunnyVoicesConfig:
    """Credentials & endpoints for Bunny Storage + Pull Zone cache invalidation."""

    storage_zone: str
    storage_password: str
    storage_host: str = DEFAULT_BUNNY_STORAGE_HOST
    account_api_key: str = ""
    cdn_base_url: str = DEFAULT_CDN_BASE_URL
    pull_zone_id: str = ""

    @classmethod
    def from_env_file(cls, path: Path = DEFAULT_BUNNY_ENV_PATH) -> BunnyVoicesConfig:
        env = _parse_env_file(path)
        zone = (
            env.get("BUNNY_VOICES_STORAGE_ZONE") or env.get("BUNNY_STORAGE_ZONE") or ""
        ).strip()
        password = (
            env.get("BUNNY_VOICES_STORAGE_PASSWORD")
            or env.get("BUNNY_VOICES_STORAGE_API_KEY")
            or env.get("BUNNY_STORAGE_PASSWORD")
            or env.get("BUNNY_STORAGE_ACCESS_KEY")
            or ""
        ).strip()
        host = (
            env.get("BUNNY_VOICES_STORAGE_HOST")
            or env.get("BUNNY_STORAGE_HOST")
            or DEFAULT_BUNNY_STORAGE_HOST
        ).strip()
        account_key = (
            env.get("BUNNY_VOICES_ACCOUNT_API_KEY")
            or env.get("BUNNY_VOICES_API_KEY")
            or env.get("BUNNY_ACCOUNT_API_KEY")
            or env.get("BUNNY_API_KEY")
            or ""
        ).strip()
        cdn_base = (
            (
                env.get("BUNNY_VOICES_CDN_BASE_URL")
                or env.get("BUNNY_CDN_BASE_URL")
                or DEFAULT_CDN_BASE_URL
            )
            .strip()
            .rstrip("/")
        )
        pull_zone_id = (
            env.get("BUNNY_VOICES_PULL_ZONE_ID") or env.get("BUNNY_PULL_ZONE_ID") or ""
        ).strip()
        if not zone or not password:
            raise ValueError(
                f"Missing BUNNY_VOICES_STORAGE_ZONE / BUNNY_VOICES_STORAGE_PASSWORD in {path}"
            )
        return cls(
            storage_zone=zone,
            storage_password=password,
            storage_host=host,
            account_api_key=account_key,
            cdn_base_url=cdn_base,
            pull_zone_id=pull_zone_id,
        )


def _content_type_for(rel_path: str) -> str:
    if rel_path.endswith(".json"):
        return "application/json; charset=utf-8"
    return "application/octet-stream"


def _list_remote_dir_checksums(
    config: BunnyVoicesConfig,
    remote_dir: str,
    transport: BunnyTransportFn,
    timeout_sec: float = 30.0,
) -> dict[str, tuple[int, str]]:
    """Query Bunny Storage directory listing returning `{filename: (bytes, sha256_lower)}`."""
    dir_clean = remote_dir.strip("/")
    url = f"https://{config.storage_host}/{config.storage_zone}/{dir_clean}/"
    headers = {
        "AccessKey": config.storage_password,
        "Accept": "application/json",
    }
    try:
        status, raw = transport("GET", url, headers, None, timeout_sec)
    except OSError as exc:
        raise RuntimeError(
            f"Bunny Storage list network error for {dir_clean}/: {exc}"
        ) from exc
    if status == 404:
        return {}
    if status != 200:
        raise RuntimeError(
            f"Bunny Storage list failed (HTTP {status}) for {dir_clean}/"
        )
    if not raw:
        return {}
    try:
        items = json.loads(raw.decode("utf-8"))
    except ValueError as exc:
        raise RuntimeError(
            f"Bunny Storage list returned invalid JSON for {dir_clean}/"
        ) from exc
    result: dict[str, tuple[int, str]] = {}
    if isinstance(items, list):
        for obj in items:
            if not isinstance(obj, dict) or obj.get("IsDirectory"):
                continue
            name = str(obj.get("ObjectName") or "").strip()
            length = int(obj.get("Length") or 0)
            checksum = str(obj.get("Checksum") or "").strip().lower()
            if name:
                result[name] = (length, checksum)
    return result


def _upload_single_file(
    config: BunnyVoicesConfig,
    rel_path: str,
    local_path: Path,
    local_sha256: str,
    transport: BunnyTransportFn,
    *,
    max_retries: int = 3,
    timeout_sec: float = 120.0,
) -> tuple[str, int]:
    """Upload one file to Bunny Storage with SHA-256 `Checksum` header & retries."""
    url = f"https://{config.storage_host}/{config.storage_zone}/{rel_path}"
    data = local_path.read_bytes()
    headers = {
        "AccessKey": config.storage_password,
        "Content-Type": _content_type_for(rel_path),
        "Cache-Control": cache_control_for_cdn_path(rel_path),
        "Checksum": local_sha256.upper(),
    }
    last_status = 0
    for attempt in range(max_retries + 1):
        try:
            status, _body = transport("PUT", url, headers, data, timeout_sec)
            if 200 <= status < 300:
                return rel_path, len(data)
            last_status = status
            if status in (429, 500, 502, 503, 504) and attempt < max_retries:
                time.sleep(min(8.0, 0.75 * (2**attempt)))
                continue
            raise RuntimeError(f"Bunny PUT HTTP {status} uploading {rel_path}")
        except OSError as exc:
            if attempt >= max_retries:
                raise RuntimeError(
                    f"Bunny PUT network error for {rel_path}: {exc}"
                ) from exc
            time.sleep(min(8.0, 0.75 * (2**attempt)))
    raise RuntimeError(f"Bunny PUT failed (HTTP {last_status}) for {rel_path}")


def _post_purge_with_retry(
    endpoint: str,
    headers: dict[str, str],
    transport: BunnyTransportFn,
    *,
    label: str,
    max_attempts: int = 3,
    timeout_sec: float = 30.0,
    sleep_fn: Callable[[float], None] = time.sleep,
) -> None:
    """POST to Bunny edge purge API with exponential backoff retry (default 3 attempts)."""
    last_status = 0
    for attempt in range(max_attempts):
        try:
            status, _body = transport("POST", endpoint, headers, b"", timeout_sec)
            if 200 <= status < 300:
                return
            last_status = status
            if status in (429, 500, 502, 503, 504) and attempt + 1 < max_attempts:
                sleep_fn(min(8.0, 0.75 * (2**attempt)))
                continue
            raise RuntimeError(f"{label} failed (HTTP {status})")
        except OSError as exc:
            if attempt + 1 >= max_attempts:
                raise RuntimeError(f"{label} network error: {exc}") from exc
            sleep_fn(min(8.0, 0.75 * (2**attempt)))
    raise RuntimeError(f"{label} failed (HTTP {last_status})")


def _purge_cdn_url(
    config: BunnyVoicesConfig,
    url_to_purge: str,
    transport: BunnyTransportFn,
    *,
    max_attempts: int = 3,
    timeout_sec: float = 30.0,
    sleep_fn: Callable[[float], None] = time.sleep,
) -> bool:
    if not config.account_api_key:
        return False
    encoded = urllib.parse.urlencode({"url": url_to_purge})
    purge_endpoint = f"{BUNNY_PURGE_URL}?{encoded}"
    headers = {
        "AccessKey": config.account_api_key,
        "Accept": "application/json",
    }
    _post_purge_with_retry(
        purge_endpoint,
        headers,
        transport,
        label=f"Bunny Pull Zone purge for {url_to_purge}",
        max_attempts=max_attempts,
        timeout_sec=timeout_sec,
        sleep_fn=sleep_fn,
    )
    return True


def _purge_pull_zone_cache(
    config: BunnyVoicesConfig,
    transport: BunnyTransportFn,
    *,
    max_attempts: int = 3,
    timeout_sec: float = 30.0,
    sleep_fn: Callable[[float], None] = time.sleep,
) -> bool:
    if not config.account_api_key or not config.pull_zone_id:
        return False
    zone_id = urllib.parse.quote(config.pull_zone_id, safe="")
    endpoint = f"{BUNNY_PULLZONE_API_BASE}/{zone_id}/purgeCache"
    headers = {
        "AccessKey": config.account_api_key,
        "Accept": "application/json",
    }
    _post_purge_with_retry(
        endpoint,
        headers,
        transport,
        label=f"Bunny Pull Zone {config.pull_zone_id} purgeCache",
        max_attempts=max_attempts,
        timeout_sec=timeout_sec,
        sleep_fn=sleep_fn,
    )
    return True


def _plan_edge_purge(
    updated_rels: list[str],
    *,
    config: BunnyVoicesConfig,
    purge_catalog: bool,
    purge_pullzone: bool,
) -> tuple[bool, list[str]]:
    """Decide between full Pull Zone cache purge (>10 assets) vs per-URL purges."""
    if not purge_catalog:
        return False, []
    unique_assets = sorted({rel for rel in updated_rels if rel != "v1/catalog-v1.json"})
    if len(unique_assets) > PULLZONE_PURGE_ASSET_THRESHOLD and not config.pull_zone_id:
        raise ValueError(
            f"Refusing to purge {len(unique_assets)} (> {PULLZONE_PURGE_ASSET_THRESHOLD}) "
            "changed assets with BUNNY_VOICES_PULL_ZONE_ID unset; configure "
            "BUNNY_VOICES_PULL_ZONE_ID or pass --no-purge"
        )
    if not config.account_api_key:
        return False, []
    if (
        purge_pullzone
        and config.pull_zone_id
        and len(unique_assets) > PULLZONE_PURGE_ASSET_THRESHOLD
    ):
        return True, []
    rels_to_purge = [*unique_assets, "v1/catalog-v1.json"]
    return False, [f"{config.cdn_base_url}/{rel}" for rel in rels_to_purge]


def collect_cdn_upload_files(cdn_root: Path) -> tuple[list[tuple[str, Path]], Path]:
    """Collect all asset files under `v1/` separating `v1/catalog-v1.json` to upload last."""
    v1_dir = cdn_root / "v1"
    catalog_path = v1_dir / "catalog-v1.json"
    if not catalog_path.is_file():
        raise FileNotFoundError(f"Missing catalog manifest: {catalog_path}")

    manifest = json.loads(catalog_path.read_text(encoding="utf-8"))
    validate_catalog_manifest_parity(manifest, cdn_root=cdn_root, verify_buckets=True)

    referenced_core_bloom: set[str] = set()
    for entry in manifest.get("languages", []):
        if isinstance(entry, dict):
            c_path = str((entry.get("core_pack") or {}).get("path") or "").strip("/")
            b_path = str((entry.get("bloom") or {}).get("path") or "").strip("/")
            if c_path:
                referenced_core_bloom.add(c_path)
            if b_path:
                referenced_core_bloom.add(b_path)

    asset_files: list[tuple[str, Path]] = []
    for path in sorted(v1_dir.rglob("*")):
        if not path.is_file():
            continue
        rel = path.relative_to(cdn_root).as_posix()
        if rel == "v1/catalog-v1.json":
            continue
        if path.name.startswith(".") or path.name.endswith("-quality-report.json"):
            continue
        if _CORE_OR_BLOOM_PATH_RE.fullmatch(rel) and rel not in referenced_core_bloom:
            continue
        asset_files.append((rel, path))
    return asset_files, catalog_path


def upload_cdn_tree(
    cdn_root: Path,
    config: BunnyVoicesConfig,
    *,
    concurrency: int = 8,
    dry_run: bool = False,
    skip_remote_check: bool = False,
    purge_catalog: bool = True,
    purge_pullzone: bool = True,
    transport: BunnyTransportFn = _default_bunny_transport,
    sleep_fn: Callable[[float], None] = time.sleep,
) -> dict[str, object]:
    """Verify & upload `v1/` to Bunny Storage, publishing `v1/catalog-v1.json` atomically last."""
    if concurrency < 1:
        raise ValueError(f"concurrency must be >= 1, got {concurrency}")

    asset_files, catalog_path = collect_cdn_upload_files(cdn_root)

    # Check remote checksums grouped by parent directory so unchanged files are skipped cleanly.
    remote_index: dict[str, tuple[int, str]] = {}
    if not skip_remote_check:
        unique_dirs = sorted(
            {str(Path(rel).parent.as_posix()) for rel, _ in asset_files} | {"v1"}
        )
        for remote_dir in unique_dirs:
            listing = _list_remote_dir_checksums(config, remote_dir, transport)
            for fname, info in listing.items():
                remote_index[f"{remote_dir}/{fname}"] = info

    to_upload: list[tuple[str, Path, str]] = []
    skipped_files: list[str] = []
    for rel, local_path in asset_files:
        local_sha = sha256_file(local_path)
        local_len = local_path.stat().st_size
        remote = remote_index.get(rel)
        if remote is not None and remote[0] == local_len and remote[1] == local_sha:
            skipped_files.append(rel)
            continue
        to_upload.append((rel, local_path, local_sha))

    catalog_rel = "v1/catalog-v1.json"
    catalog_sha = sha256_file(catalog_path)
    catalog_len = catalog_path.stat().st_size
    remote_cat = remote_index.get(catalog_rel)
    catalog_changed = not (
        remote_cat is not None
        and remote_cat[0] == catalog_len
        and remote_cat[1] == catalog_sha
    )

    # Validate purge configuration BEFORE uploading anything so >10 changed assets without
    # BUNNY_VOICES_PULL_ZONE_ID fails fast instead of leaving unpurged files on Bunny Storage.
    will_purge_pz, planned_urls = _plan_edge_purge(
        [rel for rel, _, _ in to_upload],
        config=config,
        purge_catalog=purge_catalog,
        purge_pullzone=purge_pullzone,
    )

    if dry_run:
        return {
            "dry_run": True,
            "cdn_base_url": config.cdn_base_url,
            "total_assets": len(asset_files) + 1,
            "to_upload_assets": len(to_upload),
            "skipped_unchanged": len(skipped_files) + (0 if catalog_changed else 1),
            "catalog_will_upload_last": catalog_changed,
            "pullzone_will_purge": will_purge_pz,
            "purge_urls": planned_urls,
        }

    # Phase 1: Upload all language assets concurrently BEFORE touching catalog-v1.json!
    uploaded_assets: list[str] = []
    uploaded_bytes = 0
    if to_upload:
        workers = min(concurrency, len(to_upload))
        with ThreadPoolExecutor(max_workers=workers) as pool:
            futures = {
                pool.submit(
                    _upload_single_file,
                    config,
                    rel,
                    local_path,
                    local_sha,
                    transport,
                ): rel
                for rel, local_path, local_sha in to_upload
            }
            for fut in as_completed(futures):
                rel, nbytes = fut.result()
                uploaded_assets.append(rel)
                uploaded_bytes += nbytes

    # Phase 2: Atomically publish v1/catalog-v1.json LAST (only if Phase 1 had 0 errors).
    catalog_uploaded = False
    if catalog_changed or uploaded_assets:
        _upload_single_file(config, catalog_rel, catalog_path, catalog_sha, transport)
        uploaded_bytes += catalog_len
        catalog_uploaded = True

    # Phase 3: Purge overwritten `v1/` assets + `catalog-v1.json` on the Pull Zone!
    will_purge_pz, planned_urls = _plan_edge_purge(
        uploaded_assets,
        config=config,
        purge_catalog=purge_catalog,
        purge_pullzone=purge_pullzone,
    )
    pullzone_purged = False
    purged_urls: list[str] = []
    if will_purge_pz:
        pullzone_purged = _purge_pull_zone_cache(config, transport, sleep_fn=sleep_fn)
    else:
        for full_url in planned_urls:
            if _purge_cdn_url(config, full_url, transport, sleep_fn=sleep_fn):
                purged_urls.append(full_url)

    return {
        "dry_run": False,
        "cdn_base_url": config.cdn_base_url,
        "uploaded_assets": len(uploaded_assets),
        "skipped_unchanged": len(skipped_files),
        "catalog_uploaded_last": catalog_uploaded,
        "uploaded_bytes": uploaded_bytes,
        "pullzone_purged": pullzone_purged,
        "purged_urls": purged_urls,
    }
