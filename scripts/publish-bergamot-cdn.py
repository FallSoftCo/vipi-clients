#!/usr/bin/env python3
"""Package, SHA-256-verify, and publish all 64 Vipi Bergamot translation languages to Bunny CDN.

Combines:
- 56 bidirectional Mozilla Firefox Translations v3.0 packs (MPL-2.0) from
  `data/translation/bergamot-v3-manifest.json` + verified local `android/assetpacks/`.
- 7 bidirectional Helsinki-NLP OPUS-MT packs (CC-BY-4.0: cy, eo, ga, ht, mk, mt, sw) from
  an OPUS bridge manifest (`--opus-manifest`).
- Plus English (`en`) as the bidirectional pivot = 64 verified Bergamot languages.

Publishes strictly additively under `models/bergamot/v1/` on Bunny Storage (never touches
existing `/v1/` pronunciation files). Content-hashed `.zst` files receive immutable caching;
`models/bergamot/v1/catalog-v1.json` is uploaded last with `max-age=300` and edge-purged.
"""

from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from ops.pronunciation_ingest.bunny_upload import (  # noqa: E402
    CACHE_CONTROL_CATALOG,
    CACHE_CONTROL_IMMUTABLE_ASSET,
    BunnyVoicesConfig,
    _default_bunny_transport,
    _list_remote_dir_checksums,
    _purge_cdn_url,
)

CDN_PREFIX = "models/bergamot/v1"
CATALOG_SCHEMA = "vipi-bergamot-cdn-catalog-1"
DEFAULT_MOZILLA_MANIFEST = ROOT / "data/translation/bergamot-v3-manifest.json"
DEFAULT_ASSET_PACKS_DIR = ROOT / "android/assetpacks"
DEFAULT_REPO_CATALOG = ROOT / "data/translation/bergamot-ios-catalog-v1.json"


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def verify_zst_decompressed(
    zst_path: Path, expected_bytes: int, expected_sha: str
) -> None:
    proc = subprocess.Popen(
        ["zstd", "-dc", "--quiet", str(zst_path)],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
    )
    assert proc.stdout is not None and proc.stderr is not None
    h = hashlib.sha256()
    total = 0
    while True:
        chunk = proc.stdout.read(1024 * 1024)
        if not chunk:
            break
        total += len(chunk)
        h.update(chunk)
    stderr_bytes = proc.stderr.read()
    rc = proc.wait()
    if rc != 0:
        raise RuntimeError(
            f"zstd decompression verification failed for {zst_path}: {stderr_bytes.decode(errors='replace')}"
        )
    actual_sha = h.hexdigest()
    if total != expected_bytes or actual_sha != expected_sha.lower():
        raise RuntimeError(
            f"Decompressed mismatch for {zst_path}: bytes {total}!={expected_bytes} sha {actual_sha}!={expected_sha}"
        )


def stage_mozilla_file(
    code: str,
    direction_key: str,
    spec: dict,
    src_raw: Path,
    stage_root: Path,
    zstd_level: int,
) -> dict:
    if not src_raw.is_file():
        raise FileNotFoundError(f"Missing Mozilla asset file: {src_raw}")
    raw_bytes = src_raw.stat().st_size
    exp_raw_bytes = int(spec["decompressed_bytes"])
    exp_raw_sha = str(spec["decompressed_sha256"]).lower()
    if raw_bytes != exp_raw_bytes:
        raise RuntimeError(
            f"Size mismatch for {src_raw}: {raw_bytes} != {exp_raw_bytes}"
        )
    raw_sha = sha256_file(src_raw)
    if raw_sha != exp_raw_sha:
        raise RuntimeError(
            f"SHA-256 mismatch for {src_raw}: {raw_sha} != {exp_raw_sha}"
        )

    name = str(spec["name"])
    out_dir = stage_root / CDN_PREFIX / code / direction_key
    out_dir.mkdir(parents=True, exist_ok=True)
    tmp_zst = out_dir / f".{name}.tmp.zst"
    subprocess.run(
        [
            "zstd",
            f"-{zstd_level}",
            "--force",
            "--quiet",
            "-o",
            str(tmp_zst),
            str(src_raw),
        ],
        check=True,
    )
    comp_bytes = tmp_zst.stat().st_size
    comp_sha = sha256_file(tmp_zst)
    hashed_name = f"{name}-{comp_sha[:12]}.zst"
    final_path = out_dir / hashed_name
    tmp_zst.replace(final_path)

    return {
        "file_type": str(spec["file_type"]),
        "name": name,
        "path": f"{CDN_PREFIX}/{code}/{direction_key}/{hashed_name}",
        "compressed_bytes": comp_bytes,
        "compressed_sha256": comp_sha,
        "decompressed_bytes": exp_raw_bytes,
        "decompressed_sha256": exp_raw_sha,
    }


def stage_opus_file(
    code: str,
    direction_key: str,
    spec: dict,
    opus_staged_root: Path,
    stage_root: Path,
) -> dict:
    name = str(spec["name"])
    src_zst = (
        Path(spec["staged_path"])
        if "staged_path" in spec
        else (opus_staged_root / code / direction_key / f"{name}.zst")
    )
    if not src_zst.is_file():
        src_zst = opus_staged_root / code / direction_key / f"{name}.zst"
    if not src_zst.is_file():
        raise FileNotFoundError(f"Missing OPUS staged zst file: {src_zst}")

    comp_bytes = src_zst.stat().st_size
    exp_comp_bytes = int(spec["compressed_bytes"])
    exp_comp_sha = str(spec["compressed_sha256"]).lower()
    if comp_bytes != exp_comp_bytes:
        raise RuntimeError(
            f"OPUS zst size mismatch for {src_zst}: {comp_bytes} != {exp_comp_bytes}"
        )
    comp_sha = sha256_file(src_zst)
    if comp_sha != exp_comp_sha:
        raise RuntimeError(
            f"OPUS zst SHA-256 mismatch for {src_zst}: {comp_sha} != {exp_comp_sha}"
        )

    exp_raw_bytes = int(spec["decompressed_bytes"])
    exp_raw_sha = str(spec["decompressed_sha256"]).lower()
    verify_zst_decompressed(src_zst, exp_raw_bytes, exp_raw_sha)

    out_dir = stage_root / CDN_PREFIX / code / direction_key
    out_dir.mkdir(parents=True, exist_ok=True)
    hashed_name = f"{name}-{comp_sha[:12]}.zst"
    final_path = out_dir / hashed_name
    if not final_path.is_file() or final_path.stat().st_size != comp_bytes:
        shutil.copy2(src_zst, final_path)

    return {
        "file_type": str(spec["file_type"]),
        "name": name,
        "path": f"{CDN_PREFIX}/{code}/{direction_key}/{hashed_name}",
        "compressed_bytes": comp_bytes,
        "compressed_sha256": comp_sha,
        "decompressed_bytes": exp_raw_bytes,
        "decompressed_sha256": exp_raw_sha,
    }


def build_staged_catalog(
    mozilla_manifest_path: Path,
    assetpacks_dir: Path,
    opus_manifest_path: Path,
    stage_root: Path,
    cdn_base_url: str,
    zstd_level: int,
    workers: int,
) -> dict:
    moz = json.loads(mozilla_manifest_path.read_text(encoding="utf-8"))
    opus = json.loads(opus_manifest_path.read_text(encoding="utf-8"))
    opus_staged_root = opus_manifest_path.parent / "staged"

    tasks: list[tuple[str, str, str, dict, str]] = []
    lang_meta: dict[str, dict] = {}

    for lang in moz["languages"]:
        code = str(lang["vipi_code"])
        lang_meta[code] = {
            "vipi_code": code,
            "name_en": str(lang["name_en"]),
            "pack_name": str(lang["pack_name"]),
            "license": "MPL-2.0",
            "source_provider": "Mozilla Firefox Translations v3.0 (Bergamot)",
            "directions": {},
        }
        for dkey in ("en_to_xx", "xx_to_en"):
            d = lang["directions"][dkey]
            lang_meta[code]["directions"][dkey] = {
                "source": str(d["source"]),
                "target": str(d["target"]),
                "version": str(d["version"]),
                "architecture": str(d["architecture"]),
                "license": "MPL-2.0",
                "files": [],
            }
            for fspec in d["files"]:
                tasks.append(("mozilla", code, dkey, fspec, str(lang["pack_name"])))

    for lang in opus["languages"]:
        code = str(lang["vipi_code"])
        if code in lang_meta:
            raise RuntimeError(
                f"Duplicate language code across Mozilla and OPUS manifests: {code}"
            )
        lang_meta[code] = {
            "vipi_code": code,
            "name_en": str(lang["name_en"]),
            "pack_name": str(lang["pack_name"]),
            "license": str(lang.get("license", "CC-BY-4.0")),
            "source_provider": "Helsinki-NLP OPUS-MT (Bergamot intgemm8)",
            "directions": {},
        }
        for dkey in ("en_to_xx", "xx_to_en"):
            d = lang["directions"][dkey]
            lang_meta[code]["directions"][dkey] = {
                "source": str(d["source"]),
                "target": str(d["target"]),
                "version": str(d["version"]),
                "architecture": str(d["architecture"]),
                "license": str(d.get("license", "CC-BY-4.0")),
                "files": [],
            }
            for fspec in d["files"]:
                tasks.append(("opus", code, dkey, fspec, str(lang["pack_name"])))

    staged_results: dict[tuple[str, str, str], dict] = {}
    t0 = time.monotonic()

    def _run_one(item: tuple[str, str, str, dict, str]) -> tuple[str, str, str, dict]:
        kind, code, dkey, fspec, pack_name = item
        if kind == "mozilla":
            src = (
                assetpacks_dir
                / pack_name
                / "src/main/assets/bergamot"
                / code
                / dkey
                / str(fspec["name"])
            )
            entry = stage_mozilla_file(code, dkey, fspec, src, stage_root, zstd_level)
        else:
            entry = stage_opus_file(code, dkey, fspec, opus_staged_root, stage_root)
        return code, dkey, str(fspec["name"]), entry

    with ThreadPoolExecutor(max_workers=workers) as pool:
        futs = [pool.submit(_run_one, item) for item in tasks]
        done = 0
        for fut in as_completed(futs):
            code, dkey, fname, entry = fut.result()
            staged_results[(code, dkey, fname)] = entry
            done += 1
            if done % 64 == 0 or done == len(tasks):
                print(
                    f"[stage] {done}/{len(tasks)} files verified & zstd-staged ({time.monotonic() - t0:.1f}s)",
                    flush=True,
                )

    languages_out: list[dict] = []
    total_comp = 0
    total_raw = 0
    for code in sorted(lang_meta.keys()):
        meta = lang_meta[code]
        lang_comp = 0
        lang_raw = 0
        for dkey in ("en_to_xx", "xx_to_en"):
            files_list = [
                staged_results[(code, dkey, fname)]
                for (c, dk, fname) in sorted(staged_results.keys())
                if c == code and dk == dkey
            ]
            meta["directions"][dkey]["files"] = files_list
            for f in files_list:
                lang_comp += int(f["compressed_bytes"])
                lang_raw += int(f["decompressed_bytes"])
        meta["compressed_bytes"] = lang_comp
        meta["decompressed_bytes"] = lang_raw
        total_comp += lang_comp
        total_raw += lang_raw
        languages_out.append(meta)

    return {
        "schema": CATALOG_SCHEMA,
        "generated_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "cdn_base_url": cdn_base_url.rstrip("/"),
        "cdn_prefix": CDN_PREFIX,
        "pivot_language": "en",
        "language_count": len(languages_out) + 1,
        "pack_count": len(languages_out),
        "total_compressed_bytes": total_comp,
        "total_decompressed_bytes": total_raw,
        "languages": languages_out,
    }


def upload_file_bunny(
    config: BunnyVoicesConfig,
    rel_path: str,
    local_path: Path,
    local_sha: str,
    cache_control: str,
    max_retries: int = 4,
) -> tuple[str, int]:
    if not rel_path.startswith(CDN_PREFIX + "/"):
        raise RuntimeError(f"Refusing to upload outside {CDN_PREFIX}/: {rel_path}")
    url = f"https://{config.storage_host}/{config.storage_zone}/{rel_path}"
    data = local_path.read_bytes()
    content_type = (
        "application/json; charset=utf-8"
        if rel_path.endswith(".json")
        else "application/octet-stream"
    )
    headers = {
        "AccessKey": config.storage_password,
        "Content-Type": content_type,
        "Cache-Control": cache_control,
        "Checksum": local_sha.upper(),
    }
    last_status = 0
    for attempt in range(max_retries + 1):
        try:
            status, _ = _default_bunny_transport("PUT", url, headers, data, 180.0)
            if 200 <= status < 300:
                return rel_path, len(data)
            last_status = status
            if status in (429, 500, 502, 503, 504) and attempt < max_retries:
                time.sleep(min(10.0, 1.0 * (2**attempt)))
                continue
            raise RuntimeError(f"Bunny PUT HTTP {status} for {rel_path}")
        except OSError as exc:
            if attempt >= max_retries:
                raise RuntimeError(
                    f"Bunny PUT network error for {rel_path}: {exc}"
                ) from exc
            time.sleep(min(10.0, 1.0 * (2**attempt)))
    raise RuntimeError(f"Bunny PUT failed (HTTP {last_status}) for {rel_path}")


def upload_bergamot_cdn(
    stage_root: Path,
    catalog: dict,
    config: BunnyVoicesConfig,
    concurrency: int = 12,
    dry_run: bool = False,
) -> dict:
    catalog_rel = f"{CDN_PREFIX}/catalog-v1.json"
    catalog_path = stage_root / catalog_rel
    asset_specs: list[tuple[str, Path, int, str]] = []
    remote_dirs: set[str] = {CDN_PREFIX}

    for lang in catalog["languages"]:
        for dkey in ("en_to_xx", "xx_to_en"):
            for f in lang["directions"][dkey]["files"]:
                rel = str(f["path"])
                p = stage_root / rel
                if not p.is_file():
                    raise FileNotFoundError(f"Missing staged asset: {p}")
                asset_specs.append(
                    (
                        rel,
                        p,
                        int(f["compressed_bytes"]),
                        str(f["compressed_sha256"]).lower(),
                    )
                )
                remote_dirs.add(str(Path(rel).parent.as_posix()))

    # Query existing remote checksums in parallel so re-runs skip already uploaded immutable files.
    remote_index: dict[str, tuple[int, str]] = {}
    with ThreadPoolExecutor(max_workers=min(16, len(remote_dirs))) as pool:
        futs = {
            pool.submit(
                _list_remote_dir_checksums, config, rdir, _default_bunny_transport
            ): rdir
            for rdir in sorted(remote_dirs)
        }
        for fut in as_completed(futs):
            rdir = futs[fut]
            listing = fut.result()
            for fname, info in listing.items():
                remote_index[f"{rdir}/{fname}"] = info

    to_upload: list[tuple[str, Path, str]] = []
    skipped = 0
    for rel, p, expected_len, expected_sha in asset_specs:
        remote = remote_index.get(rel)
        if (
            remote is not None
            and remote[0] == expected_len
            and remote[1] == expected_sha
        ):
            skipped += 1
        else:
            to_upload.append((rel, p, expected_sha))

    catalog_sha = sha256_file(catalog_path)
    catalog_len = catalog_path.stat().st_size
    remote_cat = remote_index.get(catalog_rel)
    catalog_changed = not (
        remote_cat is not None
        and remote_cat[0] == catalog_len
        and remote_cat[1] == catalog_sha
    )

    if dry_run:
        return {
            "dry_run": True,
            "total_assets": len(asset_specs),
            "to_upload": len(to_upload),
            "skipped_unchanged": skipped,
            "catalog_changed": catalog_changed,
        }

    uploaded = 0
    uploaded_bytes = 0
    t0 = time.monotonic()
    if to_upload:
        with ThreadPoolExecutor(max_workers=min(concurrency, len(to_upload))) as pool:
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
                _rel, nbytes = fut.result()
                uploaded += 1
                uploaded_bytes += nbytes
                if uploaded % 25 == 0 or uploaded == len(to_upload):
                    mb = uploaded_bytes / (1024 * 1024)
                    print(
                        f"[upload] {uploaded}/{len(to_upload)} assets ({mb:.1f} MiB, {time.monotonic() - t0:.1f}s)",
                        flush=True,
                    )

    # Publish catalog-v1.json LAST after every single asset has landed.
    catalog_uploaded = False
    if catalog_changed or uploaded > 0:
        upload_file_bunny(
            config, catalog_rel, catalog_path, catalog_sha, CACHE_CONTROL_CATALOG
        )
        uploaded_bytes += catalog_len
        catalog_uploaded = True

    catalog_url = f"{config.cdn_base_url}/{catalog_rel}"
    purged = _purge_cdn_url(config, catalog_url, _default_bunny_transport)
    return {
        "dry_run": False,
        "total_assets": len(asset_specs),
        "uploaded_assets": uploaded,
        "skipped_unchanged": skipped,
        "uploaded_bytes": uploaded_bytes,
        "catalog_uploaded_last": catalog_uploaded,
        "catalog_url": catalog_url,
        "catalog_purged": purged,
    }


def verify_live_cdn(cdn_base_url: str, spot_langs: list[str]) -> dict:
    catalog_url = f"{cdn_base_url.rstrip('/')}/{CDN_PREFIX}/catalog-v1.json"
    req = urllib.request.Request(
        catalog_url, headers={"User-Agent": "vipi-bergamot-verify/1"}
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        status = int(resp.status)
        raw = resp.read()
        cache_ctl = resp.headers.get("Cache-Control", "")
    if status != 200:
        raise RuntimeError(f"Live catalog HTTP {status}")
    catalog = json.loads(raw.decode("utf-8"))
    if catalog.get("schema") != CATALOG_SCHEMA:
        raise RuntimeError(f"Unexpected live catalog schema: {catalog.get('schema')}")
    by_code = {entry["vipi_code"]: entry for entry in catalog["languages"]}
    if len(by_code) != 63 or catalog.get("language_count") != 64:
        raise RuntimeError(
            f"Expected 63 packs / 64 languages, got {len(by_code)} / {catalog.get('language_count')}"
        )

    spot_results: dict[str, list[dict]] = {}
    for code in spot_langs:
        entry = by_code[code]
        checks = []
        for dkey in ("en_to_xx", "xx_to_en"):
            for f in entry["directions"][dkey]["files"]:
                url = f"{cdn_base_url.rstrip('/')}/{f['path']}"
                head_req = urllib.request.Request(
                    url, method="HEAD", headers={"User-Agent": "vipi-bergamot-verify/1"}
                )
                with urllib.request.urlopen(head_req, timeout=30) as hresp:
                    clen = int(hresp.headers.get("Content-Length", "0"))
                    cc = hresp.headers.get("Cache-Control", "")
                    if int(hresp.status) != 200 or clen != int(f["compressed_bytes"]):
                        raise RuntimeError(
                            f"HEAD mismatch for {url}: status={hresp.status} len={clen}!={f['compressed_bytes']}"
                        )
                    checks.append(
                        {
                            "file": f["name"],
                            "status": int(hresp.status),
                            "bytes": clen,
                            "cache_control": cc,
                        }
                    )
        spot_results[code] = checks

    # Also prove full byte-for-byte SHA-256 download of Swahili sw->en + en->sw vocabulary files
    full_downloads = []
    for code in ("sw", "es"):
        entry = by_code[code]
        vocab_file = next(
            f
            for f in entry["directions"]["en_to_xx"]["files"]
            if f["file_type"] in ("vocab", "srcvocab")
        )
        url = f"{cdn_base_url.rstrip('/')}/{vocab_file['path']}"
        with urllib.request.urlopen(url, timeout=60) as dresp:
            body = dresp.read()
        actual_sha = hashlib.sha256(body).hexdigest()
        if (
            len(body) != int(vocab_file["compressed_bytes"])
            or actual_sha != vocab_file["compressed_sha256"]
        ):
            raise RuntimeError(f"Downloaded SHA-256 mismatch for {url}")
        full_downloads.append(
            {
                "code": code,
                "file": vocab_file["name"],
                "bytes": len(body),
                "sha256_match": True,
            }
        )

    return {
        "catalog_url": catalog_url,
        "catalog_status": status,
        "catalog_bytes": len(raw),
        "catalog_cache_control": cache_ctl,
        "language_count": catalog["language_count"],
        "pack_count": catalog["pack_count"],
        "spot_head_verified": spot_results,
        "full_sha256_verified": full_downloads,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--mozilla-manifest", type=Path, default=DEFAULT_MOZILLA_MANIFEST
    )
    parser.add_argument("--assetpacks-dir", type=Path, default=DEFAULT_ASSET_PACKS_DIR)
    parser.add_argument("--opus-manifest", type=Path, required=True)
    parser.add_argument("--stage-dir", type=Path, required=True)
    parser.add_argument("--repo-catalog-out", type=Path, default=DEFAULT_REPO_CATALOG)
    parser.add_argument("--bunny-env", type=Path, default=None)
    parser.add_argument("--zstd-level", type=int, default=9)
    parser.add_argument("--workers", type=int, default=min(12, os.cpu_count() or 4))
    parser.add_argument("--concurrency", type=int, default=12)
    parser.add_argument("--upload", action="store_true")
    parser.add_argument("--dry-run", action="store_true")
    parser.add_argument("--verify-live", action="store_true")
    args = parser.parse_args()

    config = (
        BunnyVoicesConfig.from_env_file(args.bunny_env)
        if args.bunny_env is not None
        else BunnyVoicesConfig.from_env_file()
    )

    stage_root = args.stage_dir.resolve()
    stage_root.mkdir(parents=True, exist_ok=True)
    catalog = build_staged_catalog(
        mozilla_manifest_path=args.mozilla_manifest.resolve(),
        assetpacks_dir=args.assetpacks_dir.resolve(),
        opus_manifest_path=args.opus_manifest.resolve(),
        stage_root=stage_root,
        cdn_base_url=config.cdn_base_url,
        zstd_level=args.zstd_level,
        workers=args.workers,
    )

    catalog_json = json.dumps(catalog, indent=2, sort_keys=False) + "\n"
    staged_catalog = stage_root / CDN_PREFIX / "catalog-v1.json"
    staged_catalog.parent.mkdir(parents=True, exist_ok=True)
    staged_catalog.write_text(catalog_json, encoding="utf-8")
    if args.repo_catalog_out is not None:
        args.repo_catalog_out.parent.mkdir(parents=True, exist_ok=True)
        args.repo_catalog_out.write_text(catalog_json, encoding="utf-8")

    summary: dict = {
        "staged_languages": catalog["language_count"],
        "staged_packs": catalog["pack_count"],
        "total_compressed_bytes": catalog["total_compressed_bytes"],
        "total_decompressed_bytes": catalog["total_decompressed_bytes"],
        "repo_catalog": str(args.repo_catalog_out) if args.repo_catalog_out else None,
    }
    if args.upload or args.dry_run:
        summary["upload"] = upload_bergamot_cdn(
            stage_root=stage_root,
            catalog=catalog,
            config=config,
            concurrency=args.concurrency,
            dry_run=args.dry_run,
        )
    if args.verify_live:
        summary["live_verify"] = verify_live_cdn(
            config.cdn_base_url,
            spot_langs=[
                "sw",
                "es",
                "fr",
                "eo",
                "mt",
                "cy",
                "ga",
                "ht",
                "mk",
                "ja",
                "ar",
            ],
        )
    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
