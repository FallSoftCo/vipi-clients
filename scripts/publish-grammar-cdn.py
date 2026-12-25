#!/usr/bin/env python3
"""Package, verify, and publish all 65 Vipi Offline Grammar SQLite packs to BunnyCDN.

Publishes strictly additively under `grammar-v1/` on Bunny Storage (`voices.mambovipi.app`),
never touching existing `/v1/`, `/studio-v1/`, or `/models/bergamot/v1/` files.

Each `.sqlite.gz` pack is uploaded to an immutable content-hashed path:
  `grammar-v1/{lang}/{runtime_stem}-{gzip_sha8}.sqlite.gz` (`Cache-Control: public, max-age=31536000, immutable`)
and `grammar-v1/catalog-v1.json` is uploaded LAST with `Cache-Control: public, max-age=300`
and edge-purged.
"""

from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
import gzip
import hashlib
import json
from pathlib import Path
import shutil
import sys
import time
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from ops.pronunciation_ingest.bunny_upload import (  # noqa: E402
    CACHE_CONTROL_CATALOG,
    CACHE_CONTROL_IMMUTABLE_ASSET,
    DEFAULT_BUNNY_ENV_PATH,
    BunnyVoicesConfig,
    _default_bunny_transport,
    _list_remote_dir_checksums,
    _purge_cdn_url,
)

CDN_PREFIX = "grammar-v1"
CATALOG_SCHEMA = "vipi-grammar-cdn-catalog-1"
DEFAULT_DIST_DIR = Path("/home/ai/.gemini/antigravity-cli/scratch/vipi-grammar-lab/dist")
DEFAULT_REPO_CATALOG = ROOT / "data/grammar/grammar-catalog-v1.json"

PACK_PROVENANCES = [
    "afrikaans-grammar-v1.provenance.json",
    "albanian-grammar-v1.provenance.json",
    "arabic-grammar-msa-v1.provenance.json",
    "azerbaijani-grammar-v1.provenance.json",
    "basque-grammar-v1.provenance.json",
    "belarusian-grammar-v1.provenance.json",
    "bengali-grammar-v1.provenance.json",
    "bosnian-grammar-v1.provenance.json",
    "bulgarian-grammar-v1.provenance.json",
    "catalan-grammar-v1.provenance.json",
    "chinese-grammar-v1.provenance.json",
    "croatian-grammar-v1.provenance.json",
    "czech-grammar-v1.provenance.json",
    "danish-grammar-v1.provenance.json",
    "dutch-grammar-v1.provenance.json",
    "english-grammar-v1.provenance.json",
    "esperanto-grammar-v1.provenance.json",
    "estonian-grammar-v1.provenance.json",
    "finnish-grammar-v1.provenance.json",
    "french-grammar-v1.provenance.json",
    "galician-grammar-v1.provenance.json",
    "georgian-grammar-v1.provenance.json",
    "german-grammar-v1.provenance.json",
    "greek-grammar-v1.provenance.json",
    "gujarati-grammar-v1.provenance.json",
    "haitian-creole-grammar-v1.provenance.json",
    "hebrew-grammar-v1.provenance.json",
    "hindi-grammar-v1.provenance.json",
    "hungarian-grammar-v1.provenance.json",
    "icelandic-grammar-v1.provenance.json",
    "indonesian-grammar-v1.provenance.json",
    "irish-grammar-v1.provenance.json",
    "italian-grammar-v1.provenance.json",
    "japanese-grammar-v1.provenance.json",
    "kannada-grammar-v1.provenance.json",
    "korean-grammar-v1.provenance.json",
    "latvian-grammar-v1.provenance.json",
    "lithuanian-grammar-v1.provenance.json",
    "macedonian-grammar-v1.provenance.json",
    "malay-grammar-v1.provenance.json",
    "malayalam-grammar-v1.provenance.json",
    "maltese-grammar-v1.provenance.json",
    "marathi-grammar-v1.provenance.json",
    "norwegian-grammar-v1.provenance.json",
    "persian-grammar-v1.provenance.json",
    "polish-grammar-v1.provenance.json",
    "portuguese-grammar-v1.provenance.json",
    "romanian-grammar-v1.provenance.json",
    "russian-grammar-v1.provenance.json",
    "serbian-grammar-v1.provenance.json",
    "slovak-grammar-v1.provenance.json",
    "slovenian-grammar-v1.provenance.json",
    "spanish-grammar-v1.provenance.json",
    "swahili-grammar-v1.provenance.json",
    "swedish-grammar-v1.provenance.json",
    "tagalog-grammar-v1.provenance.json",
    "tamil-grammar-v1.provenance.json",
    "telugu-grammar-v1.provenance.json",
    "thai-grammar-v1.provenance.json",
    "turkish-grammar-v1.provenance.json",
    "ukrainian-grammar-v1.provenance.json",
    "urdu-grammar-v1.provenance.json",
    "uyghur-grammar-v1.provenance.json",
    "vietnamese-grammar-v1.provenance.json",
    "welsh-grammar-v1.provenance.json",
]


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def verify_gzip_decompressed(gz_path: Path, expected_bytes: int, expected_sha: str) -> None:
    h = hashlib.sha256()
    total = 0
    with gzip.open(gz_path, "rb") as gzf:
        while True:
            chunk = gzf.read(1024 * 1024)
            if not chunk:
                break
            total += len(chunk)
            h.update(chunk)
    actual_sha = h.hexdigest()
    if total != expected_bytes or actual_sha != expected_sha.lower():
        raise RuntimeError(
            f"Decompressed mismatch for {gz_path}: bytes {total}!={expected_bytes} sha {actual_sha}!={expected_sha}"
        )


def stage_grammar_packs(dist_dir: Path, stage_root: Path) -> dict:
    packs_out = []
    for prov_name in PACK_PROVENANCES:
        prov_path = dist_dir / prov_name
        if not prov_path.is_file():
            raise FileNotFoundError(f"Missing provenance file: {prov_path}")
        prov = json.loads(prov_path.read_text(encoding="utf-8"))
        if not prov.get("zero_gpl_lgpl_nc", False):
            raise RuntimeError(f"Refusing non-compliant pack {prov_name}: zero_gpl_lgpl_nc != true")

        lang = str(prov["language"]).strip().lower()
        runtime_data = str(prov["runtime_data"]).strip()
        gz_src = dist_dir / f"{runtime_data}.gz"
        if not gz_src.is_file():
            raise FileNotFoundError(f"Missing gzip pack: {gz_src}")

        raw_bytes = int(prov["bytes"])
        raw_sha = str(prov["sha256"]).lower()
        gzip_bytes = int(prov["gzip_bytes"])
        gzip_sha = str(prov["gzip_sha256"]).lower()

        actual_gz_bytes = gz_src.stat().st_size
        actual_gz_sha = sha256_file(gz_src)
        if actual_gz_bytes != gzip_bytes or actual_gz_sha != gzip_sha:
            raise RuntimeError(
                f"Gzip mismatch for {gz_src}: bytes {actual_gz_bytes}!={gzip_bytes} sha {actual_gz_sha}!={gzip_sha}"
            )
        verify_gzip_decompressed(gz_src, raw_bytes, raw_sha)

        stem = runtime_data.removesuffix(".sqlite")
        immutable_name = f"{stem}-{gzip_sha[:8]}.sqlite.gz"
        rel_path = f"{CDN_PREFIX}/{lang}/{immutable_name}"
        dst = stage_root / rel_path
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(gz_src, dst)

        packs_out.append(
            {
                "language": lang,
                "variety": prov.get("variety"),
                "db_schema": str(prov["db_schema"]),
                "runtime_data": runtime_data,
                "path": rel_path,
                "bytes": raw_bytes,
                "sha256": raw_sha,
                "gzip_bytes": gzip_bytes,
                "gzip_sha256": gzip_sha,
                "license": str(prov["license"]),
                "zero_gpl_lgpl_nc": True,
                "upstreams": prov.get("upstreams", []),
            }
        )

    packs_out.sort(key=lambda item: item["language"])
    catalog = {
        "schema": CATALOG_SCHEMA,
        "generated_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "pack_count": len(packs_out),
        "total_gzip_bytes": sum(p["gzip_bytes"] for p in packs_out),
        "total_raw_bytes": sum(p["bytes"] for p in packs_out),
        "packs": packs_out,
    }
    catalog_path = stage_root / CDN_PREFIX / "catalog-v1.json"
    catalog_path.parent.mkdir(parents=True, exist_ok=True)
    catalog_text = json.dumps(catalog, indent=2, sort_keys=False) + "\n"
    catalog_path.write_text(catalog_text, encoding="utf-8")
    return catalog


def upload_file_bunny(
    config: BunnyVoicesConfig,
    rel_path: str,
    local_path: Path,
    local_sha: str,
    cache_control: str,
    max_retries: int = 3,
) -> tuple[str, int]:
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
            status, _ = _default_bunny_transport("PUT", url, headers, data, 300.0)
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


def upload_grammar_cdn(
    stage_root: Path,
    catalog: dict,
    config: BunnyVoicesConfig,
    dry_run: bool = False,
) -> dict:
    catalog_rel = f"{CDN_PREFIX}/catalog-v1.json"
    catalog_path = stage_root / catalog_rel
    remote_dirs = {CDN_PREFIX} | {f"{CDN_PREFIX}/{p['language']}" for p in catalog["packs"]}

    remote_index: dict[str, tuple[int, str]] = {}
    with ThreadPoolExecutor(max_workers=min(8, len(remote_dirs))) as pool:
        futs = {
            pool.submit(_list_remote_dir_checksums, config, rdir, _default_bunny_transport): rdir
            for rdir in sorted(remote_dirs)
        }
        for fut in as_completed(futs):
            rdir = futs[fut]
            for fname, info in fut.result().items():
                remote_index[f"{rdir}/{fname}"] = info

    to_upload: list[tuple[str, Path, str]] = []
    skipped = 0
    for pack in catalog["packs"]:
        rel = str(pack["path"])
        p = stage_root / rel
        expected_len = int(pack["gzip_bytes"])
        expected_sha = str(pack["gzip_sha256"]).lower()
        remote = remote_index.get(rel)
        if remote is not None and remote[0] == expected_len and remote[1] == expected_sha:
            skipped += 1
        else:
            to_upload.append((rel, p, expected_sha))

    catalog_sha = sha256_file(catalog_path)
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
                )
                for rel, p, sha in to_upload
            ]
            for fut in as_completed(futs):
                rel, nbytes = fut.result()
                uploaded += 1
                uploaded_bytes += nbytes
                print(f"[upload] {uploaded}/{len(to_upload)} {rel} ({nbytes / (1024*1024):.2f} MiB)", flush=True)

    catalog_uploaded = False
    if catalog_changed or uploaded > 0:
        upload_file_bunny(config, catalog_rel, catalog_path, catalog_sha, CACHE_CONTROL_CATALOG)
        uploaded_bytes += catalog_len
        catalog_uploaded = True

    catalog_url = f"{config.cdn_base_url}/{catalog_rel}"
    purged = _purge_cdn_url(config, catalog_url, _default_bunny_transport)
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


def verify_live_cdn(cdn_base_url: str, expected_catalog: dict) -> dict:
    catalog_url = f"{cdn_base_url.rstrip('/')}/{CDN_PREFIX}/catalog-v1.json"
    req = urllib.request.Request(catalog_url, headers={"User-Agent": "vipi-grammar-verify/1"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        raw = resp.read()
        status = int(resp.status)
    if status != 200:
        raise RuntimeError(f"Live grammar catalog HTTP {status}")
    live = json.loads(raw.decode("utf-8"))
    if live.get("schema") != CATALOG_SCHEMA or live.get("pack_count") != expected_catalog["pack_count"]:
        raise RuntimeError("Live grammar catalog schema/pack_count mismatch")

    head_checks = []
    for pack in live["packs"]:
        url = f"{cdn_base_url.rstrip('/')}/{pack['path']}"
        hreq = urllib.request.Request(url, method="HEAD", headers={"User-Agent": "vipi-grammar-verify/1"})
        with urllib.request.urlopen(hreq, timeout=30) as hresp:
            clen = int(hresp.headers.get("Content-Length", "0"))
            if int(hresp.status) != 200 or clen != int(pack["gzip_bytes"]):
                raise RuntimeError(f"HEAD mismatch for {url}: status={hresp.status} len={clen}")
            head_checks.append({"lang": pack["language"], "status": 200, "bytes": clen})

    # Full SHA-256 + gunzip verification on smallest pack (ja) to prove end-to-end integrity over HTTPS.
    ja = next(p for p in live["packs"] if p["language"] == "ja")
    ja_url = f"{cdn_base_url.rstrip('/')}/{ja['path']}"
    with urllib.request.urlopen(urllib.request.Request(ja_url, headers={"User-Agent": "vipi-grammar-verify/1"}), timeout=120) as dresp:
        gz_bytes = dresp.read()
    if hashlib.sha256(gz_bytes).hexdigest() != ja["gzip_sha256"]:
        raise RuntimeError("Live HTTPS ja gzip_sha256 mismatch")
    raw_sqlite = gzip.decompress(gz_bytes)
    if len(raw_sqlite) != int(ja["bytes"]) or hashlib.sha256(raw_sqlite).hexdigest() != ja["sha256"]:
        raise RuntimeError("Live HTTPS ja raw sqlite sha256 mismatch")

    return {
        "catalog_url": catalog_url,
        "catalog_status": status,
        "pack_count": len(head_checks),
        "head_checks": head_checks,
        "ja_full_https_verified": True,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Stage, publish, and verify Vipi Grammar v1 packs on BunnyCDN.")
    parser.add_argument("--dist-dir", type=Path, default=DEFAULT_DIST_DIR)
    parser.add_argument("--stage-dir", type=Path, default=Path("/tmp/vipi-grammar-cdn-stage"))
    parser.add_argument("--repo-catalog", type=Path, default=DEFAULT_REPO_CATALOG)
    parser.add_argument("--env-file", type=Path, default=DEFAULT_BUNNY_ENV_PATH)
    parser.add_argument("--upload", action="store_true", help="Upload staged packs to BunnyCDN.")
    parser.add_argument("--dry-run", action="store_true", help="Check remote diff without uploading.")
    parser.add_argument("--verify-live", action="store_true", help="Verify live HTTPS CDN after upload.")
    args = parser.parse_args()

    if args.stage_dir.exists():
        shutil.rmtree(args.stage_dir)
    catalog = stage_grammar_packs(args.dist_dir, args.stage_dir)

    args.repo_catalog.parent.mkdir(parents=True, exist_ok=True)
    args.repo_catalog.write_text(json.dumps(catalog, indent=2, sort_keys=False) + "\n", encoding="utf-8")
    print(f"[stage] verified {catalog['pack_count']} packs -> {args.repo_catalog}", flush=True)

    result: dict = {"staged": catalog["pack_count"], "repo_catalog": str(args.repo_catalog)}
    if args.upload or args.dry_run:
        config = BunnyVoicesConfig.from_env_file(args.env_file)
        result["upload"] = upload_grammar_cdn(args.stage_dir, catalog, config, dry_run=args.dry_run)
        if args.verify_live and not args.dry_run:
            result["live_verify"] = verify_live_cdn(config.cdn_base_url, catalog)

    print(json.dumps(result, indent=2))
    shutil.rmtree(args.stage_dir, ignore_errors=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
