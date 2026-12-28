#!/usr/bin/env python3
"""Stage, publish, and verify Vipi VSL1 Slang/Idiom packs on BunnyCDN.

Publishes strictly additively under `slang-v1/` on Bunny Storage (`voices.mambovipi.app`),
never touching `/v1/`, `/studio-v1/`, `/models/`, or `/grammar-v1/`.

Each `.vsl1.gz` pack is uploaded to an immutable content-hashed path:
  `slang-v1/{lang}/slang-{lang}-v1-{gzip_sha8}.vsl1.gz`
  (`Cache-Control: public, max-age=31536000, immutable`)
and `slang-v1/catalog-v1.json` is uploaded LAST with `Cache-Control: public, max-age=300`
and edge-purged.
"""

from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
import gzip
import hashlib
import json
from pathlib import Path
import shutil
import sys
import time
from typing import Any
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from ops.pronunciation_ingest.bunny_upload import (  # noqa: E402
    CACHE_CONTROL_CATALOG,
    CACHE_CONTROL_IMMUTABLE_ASSET,
    DEFAULT_BUNNY_ENV_PATH,
    BunnyTransportFn,
    BunnyVoicesConfig,
    _default_bunny_transport,
    _list_remote_dir_checksums,
    _purge_cdn_url,
)
from scripts.slang_normalizer import Vsl1Pack  # noqa: E402

CDN_PREFIX = "slang-v1"
CATALOG_SCHEMA = "vipi-slang-cdn-catalog-1"
DEFAULT_DIST_DIR = Path("/home/ai/.gemini/antigravity-cli/scratch/vipi-slang-packs/dist")
DEFAULT_CATALOG_PATH = ROOT / "data/slang/slang-catalog-v1.json"


def _sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def _assert_slang_prefix(rel_path: str) -> None:
    clean = rel_path.lstrip("/")
    if not clean.startswith(f"{CDN_PREFIX}/") or ".." in clean.split("/"):
        raise ValueError(f"Refusing path outside {CDN_PREFIX}/: {rel_path!r}")


def stage_slang_packs(dist_dir: Path, catalog_path: Path, stage_root: Path) -> dict[str, Any]:
    """Verify every compiled `.vsl1.gz` pack against `catalog_path` and stage under `slang-v1/`."""
    catalog = json.loads(catalog_path.read_text(encoding="utf-8"))
    if catalog.get("schema") != CATALOG_SCHEMA:
        raise ValueError(f"Unexpected catalog schema: {catalog.get('schema')!r}")

    packs = catalog.get("packs")
    if not isinstance(packs, list) or not packs:
        raise ValueError("Catalog contains no packs")

    for pack in packs:
        lang = str(pack["lang"]).strip().lower()
        rel_path = str(pack.get("remote_path") or pack.get("path") or "").lstrip("/")
        _assert_slang_prefix(rel_path)
        gz_src = dist_dir / f"slang-{lang}-v1.vsl1.gz"
        if not gz_src.is_file():
            raise FileNotFoundError(f"Missing gzip pack: {gz_src}")

        expected_gz_bytes = int(pack["gzip_bytes"])
        expected_gz_sha = str(pack["gzip_sha256"]).lower()
        expected_raw_bytes = int(pack["raw_bytes"])
        expected_raw_sha = str(pack["raw_sha256"]).lower()

        actual_gz_bytes = gz_src.stat().st_size
        actual_gz_sha = _sha256_file(gz_src)
        if actual_gz_bytes != expected_gz_bytes or actual_gz_sha != expected_gz_sha:
            raise RuntimeError(
                f"Gzip mismatch for {gz_src}: bytes {actual_gz_bytes}!={expected_gz_bytes} "
                f"sha {actual_gz_sha}!={expected_gz_sha}"
            )
        raw = gzip.decompress(gz_src.read_bytes())
        actual_raw_sha = hashlib.sha256(raw).hexdigest()
        if len(raw) != expected_raw_bytes or actual_raw_sha != expected_raw_sha:
            raise RuntimeError(
                f"Decompressed mismatch for {gz_src}: bytes {len(raw)}!={expected_raw_bytes} "
                f"sha {actual_raw_sha}!={expected_raw_sha}"
            )
        parsed = Vsl1Pack(raw)
        if parsed.lang != lang:
            raise RuntimeError(f"Pack lang mismatch for {gz_src}: {parsed.lang!r} != {lang!r}")

        dst = stage_root / rel_path
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(gz_src, dst)

    cat_dst = stage_root / CDN_PREFIX / "catalog-v1.json"
    cat_dst.parent.mkdir(parents=True, exist_ok=True)
    cat_dst.write_text(json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return catalog


def upload_file_bunny(
    config: BunnyVoicesConfig,
    rel_path: str,
    local_path: Path,
    local_sha: str,
    cache_control: str,
    *,
    transport: BunnyTransportFn = _default_bunny_transport,
    max_retries: int = 3,
) -> tuple[str, int]:
    _assert_slang_prefix(rel_path)
    data = local_path.read_bytes()
    url = f"https://{config.storage_host}/{config.storage_zone}/{rel_path.lstrip('/')}"
    content_type = "application/json" if rel_path.endswith(".json") else "application/gzip"
    headers = {
        "AccessKey": config.storage_password,
        "Content-Type": content_type,
        "Cache-Control": cache_control,
        "Checksum": local_sha.upper(),
    }
    last_status = 0
    for attempt in range(max_retries + 1):
        try:
            status, _ = transport("PUT", url, headers, data, 120.0)
            if 200 <= status < 300:
                return rel_path, len(data)
            last_status = status
            if status in (429, 500, 502, 503, 504) and attempt < max_retries:
                time.sleep(min(10.0, 1.0 * (2**attempt)))
                continue
            raise RuntimeError(f"Bunny PUT HTTP {status} for {rel_path}")
        except OSError as exc:
            if attempt >= max_retries:
                raise RuntimeError(f"Bunny PUT network error for {rel_path}: {exc}") from exc
            time.sleep(min(10.0, 1.0 * (2**attempt)))
    raise RuntimeError(f"Bunny PUT failed (HTTP {last_status}) for {rel_path}")


def upload_slang_cdn(
    stage_root: Path,
    catalog: dict[str, Any],
    config: BunnyVoicesConfig,
    *,
    dry_run: bool = True,
    transport: BunnyTransportFn = _default_bunny_transport,
) -> dict[str, Any]:
    catalog_rel = f"{CDN_PREFIX}/catalog-v1.json"
    catalog_path = stage_root / catalog_rel
    remote_dirs = {CDN_PREFIX} | {f"{CDN_PREFIX}/{p['lang']}" for p in catalog["packs"]}

    remote_index: dict[str, tuple[int, str]] = {}
    with ThreadPoolExecutor(max_workers=min(8, max(1, len(remote_dirs)))) as pool:
        futs = {
            pool.submit(_list_remote_dir_checksums, config, rdir, transport): rdir
            for rdir in sorted(remote_dirs)
        }
        for fut in as_completed(futs):
            rdir = futs[fut]
            for fname, info in fut.result().items():
                remote_index[f"{rdir}/{fname}"] = info

    to_upload: list[tuple[str, Path, str]] = []
    skipped = 0
    for pack in catalog["packs"]:
        rel = str(pack.get("remote_path") or pack["path"]).lstrip("/")
        _assert_slang_prefix(rel)
        p = stage_root / rel
        expected_len = int(pack["gzip_bytes"])
        expected_sha = str(pack["gzip_sha256"]).lower()
        remote = remote_index.get(rel)
        if remote is not None and remote[0] == expected_len and remote[1] == expected_sha:
            skipped += 1
        else:
            to_upload.append((rel, p, expected_sha))

    catalog_sha = _sha256_file(catalog_path)
    catalog_len = catalog_path.stat().st_size
    remote_cat = remote_index.get(catalog_rel)
    catalog_changed = not (
        remote_cat is not None and remote_cat[0] == catalog_len and remote_cat[1] == catalog_sha
    )

    if dry_run:
        return {
            "dry_run": True,
            "pack_count": len(catalog["packs"]),
            "to_upload": len(to_upload),
            "skipped_unchanged": skipped,
            "catalog_changed": catalog_changed,
            "planned_paths": [rel for rel, _, _ in to_upload] + ([catalog_rel] if catalog_changed else []),
        }

    uploaded = 0
    uploaded_bytes = 0
    if to_upload:
        with ThreadPoolExecutor(max_workers=min(4, len(to_upload))) as pool:
            futs = [
                pool.submit(
                    upload_file_bunny,
                    config,
                    rel,
                    p,
                    sha,
                    CACHE_CONTROL_IMMUTABLE_ASSET,
                    transport=transport,
                )
                for rel, p, sha in to_upload
            ]
            for fut in as_completed(futs):
                rel, nbytes = fut.result()
                uploaded += 1
                uploaded_bytes += nbytes
                print(f"[upload] {uploaded}/{len(to_upload)} {rel} ({nbytes} B)", flush=True)

    catalog_uploaded = False
    if catalog_changed or uploaded > 0:
        upload_file_bunny(
            config, catalog_rel, catalog_path, catalog_sha, CACHE_CONTROL_CATALOG, transport=transport
        )
        uploaded_bytes += catalog_len
        catalog_uploaded = True

    catalog_url = f"{config.cdn_base_url}/{catalog_rel}"
    purged = _purge_cdn_url(config, catalog_url, transport)
    return {
        "dry_run": False,
        "pack_count": len(catalog["packs"]),
        "uploaded_packs": uploaded,
        "skipped_unchanged": skipped,
        "uploaded_bytes": uploaded_bytes,
        "catalog_uploaded_last": catalog_uploaded,
        "catalog_url": catalog_url,
        "catalog_purged": purged,
    }


def verify_live_cdn(cdn_base_url: str, expected_catalog: dict[str, Any]) -> dict[str, Any]:
    catalog_url = f"{cdn_base_url.rstrip('/')}/{CDN_PREFIX}/catalog-v1.json"
    req = urllib.request.Request(catalog_url, headers={"User-Agent": "vipi-slang-verify/1"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        raw = resp.read()
        status = int(resp.status)
    if status != 200:
        raise RuntimeError(f"Live slang catalog HTTP {status}")
    live = json.loads(raw.decode("utf-8"))
    if live.get("schema") != CATALOG_SCHEMA or live.get("pack_count") != expected_catalog["pack_count"]:
        raise RuntimeError("Live slang catalog schema/pack_count mismatch")

    head_checks = []
    for pack in live["packs"]:
        rel = str(pack.get("remote_path") or pack["path"]).lstrip("/")
        url = f"{cdn_base_url.rstrip('/')}/{rel}"
        hreq = urllib.request.Request(url, method="HEAD", headers={"User-Agent": "vipi-slang-verify/1"})
        with urllib.request.urlopen(hreq, timeout=30) as hresp:
            clen = int(hresp.headers.get("Content-Length", "0"))
            if int(hresp.status) != 200 or clen != int(pack["gzip_bytes"]):
                raise RuntimeError(f"HEAD mismatch for {url}: status={hresp.status} len={clen}")
            head_checks.append({"lang": pack["lang"], "status": 200, "bytes": clen})

    smallest = min(live["packs"], key=lambda p: int(p["gzip_bytes"]))
    s_rel = str(smallest.get("remote_path") or smallest["path"]).lstrip("/")
    s_url = f"{cdn_base_url.rstrip('/')}/{s_rel}"
    with urllib.request.urlopen(
        urllib.request.Request(s_url, headers={"User-Agent": "vipi-slang-verify/1"}), timeout=60
    ) as dresp:
        gz_bytes = dresp.read()
    if hashlib.sha256(gz_bytes).hexdigest() != smallest["gzip_sha256"]:
        raise RuntimeError(f"Live HTTPS {smallest['lang']} gzip_sha256 mismatch")
    raw_vsl = gzip.decompress(gz_bytes)
    if len(raw_vsl) != int(smallest["raw_bytes"]) or hashlib.sha256(raw_vsl).hexdigest() != smallest["raw_sha256"]:
        raise RuntimeError(f"Live HTTPS {smallest['lang']} raw sha256 mismatch")
    Vsl1Pack(raw_vsl)

    return {
        "catalog_url": catalog_url,
        "catalog_status": status,
        "pack_count": len(head_checks),
        "head_checks": head_checks,
        "full_https_verified_lang": smallest["lang"],
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Stage, publish, and verify Vipi VSL1 packs on BunnyCDN.")
    parser.add_argument("--dist-dir", type=Path, default=DEFAULT_DIST_DIR)
    parser.add_argument("--catalog", type=Path, default=DEFAULT_CATALOG_PATH)
    parser.add_argument("--stage-dir", type=Path, default=Path("/tmp/vipi-slang-cdn-stage"))
    parser.add_argument("--env-file", type=Path, default=DEFAULT_BUNNY_ENV_PATH)
    parser.add_argument("--dry-run", action="store_true", help="Check remote diff without uploading (default).")
    parser.add_argument("--publish", action="store_true", help="Upload staged packs under slang-v1/.")
    parser.add_argument("--verify-live", action="store_true", help="Verify live HTTPS CDN HEAD/GET SHA-256.")
    args = parser.parse_args()

    do_publish = bool(args.publish)
    do_dry_run = not do_publish

    if args.stage_dir.exists():
        shutil.rmtree(args.stage_dir)
    try:
        catalog = stage_slang_packs(args.dist_dir, args.catalog, args.stage_dir)
        config = BunnyVoicesConfig.from_env_file(args.env_file)
        result: dict[str, Any] = {
            "staged_packs": catalog["pack_count"],
            "upload": upload_slang_cdn(args.stage_dir, catalog, config, dry_run=do_dry_run),
        }
        if args.verify_live:
            result["live_verify"] = verify_live_cdn(config.cdn_base_url, catalog)
        print(json.dumps(result, indent=2))
    finally:
        shutil.rmtree(args.stage_dir, ignore_errors=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
