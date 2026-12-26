"""Deterministic compiler for Horizon v6 sharded place-scene packs & manifest.

Keeps core `data/horizon/place-scenes-v1.json.gz` (#001..#044) 100% backward-compatible
while compiling additional scenes into regional shards (`place-scenes-shard-02.json.gz`, ...)
capped at `MAX_SHARD_GZIP_BYTES = 819_200` (800 KiB gz) and writing a verified
`place-scenes-manifest-v1.json` synced byte-identically between Android and iOS.
"""

from __future__ import annotations

import gzip
import hashlib
import json
import sys
from collections.abc import Callable
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_H, PLACE_VB_W, SCENE_LAYERS  # noqa: E402
from horizon_v4.places import (  # noqa: E402
    PLACE_BUILDERS,
    SHARD_02_BUILDERS,
    SHARD_03_BUILDERS,
    SHARD_04_BUILDERS,
    SHARD_05_BUILDERS,
)

MAX_CORE_GZIP_BYTES = 1_048_576
MAX_SHARD_GZIP_BYTES = 819_200


def _compile_pack(
    builders: list[Callable[[], dict[str, Any]]],
    resource_name: str,
    max_gz_bytes: int,
    out_dir: Path,
    ios_res: Path,
) -> tuple[dict[str, Any], list[dict[str, Any]], bytes, str]:
    scenes = [builder() for builder in builders]
    assert scenes, f"No scenes registered for {resource_name}"
    pack = {
        "format": "vipi-horizon-place-scenes-v1",
        "version": 1,
        "viewBoxW": PLACE_VB_W,
        "viewBoxH": PLACE_VB_H,
        "groundY": PLACE_GROUND_Y,
        "layerOrder": list(SCENE_LAYERS),
        "scenes": scenes,
    }
    raw_json = json.dumps(pack, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    raw_bytes = raw_json.encode("utf-8")
    sha256_hex = hashlib.sha256(raw_bytes).hexdigest()
    gz_bytes = gzip.compress(raw_bytes, compresslevel=9, mtime=0)
    assert len(gz_bytes) <= max_gz_bytes, (
        f"{resource_name}: {len(gz_bytes)}B gz exceeds cap {max_gz_bytes}B"
    )
    (out_dir / resource_name).write_bytes(gz_bytes)
    (ios_res / resource_name).write_bytes(gz_bytes)

    audits = []
    for s in scenes:
        prim_counts = {k: len(v) for k, v in s["layers"].items()}
        audits.append({
            "id": s["id"],
            "name": s["name"],
            "total_primitives": sum(prim_counts.values()),
            "layer_counts": prim_counts,
        })
    return pack, audits, gz_bytes, sha256_hex


def main() -> int:
    out_dir = ROOT / "data" / "horizon"
    out_dir.mkdir(parents=True, exist_ok=True)
    ios_res = ROOT / "ios" / "VipiCore" / "Sources" / "VipiCore" / "Resources"
    ios_res.mkdir(parents=True, exist_ok=True)

    shard_defs: list[tuple[str, str, list[Callable[[], dict[str, Any]]], int]] = [
        ("core", "place-scenes-v1.json.gz", PLACE_BUILDERS, MAX_CORE_GZIP_BYTES),
    ]
    if SHARD_02_BUILDERS:
        shard_defs.append(
            ("shard-02", "place-scenes-shard-02.json.gz", SHARD_02_BUILDERS, MAX_SHARD_GZIP_BYTES)
        )
    if SHARD_03_BUILDERS:
        shard_defs.append(
            ("shard-03", "place-scenes-shard-03.json.gz", SHARD_03_BUILDERS, MAX_SHARD_GZIP_BYTES)
        )
    if SHARD_04_BUILDERS:
        shard_defs.append(
            ("shard-04", "place-scenes-shard-04.json.gz", SHARD_04_BUILDERS, MAX_SHARD_GZIP_BYTES)
        )
    if SHARD_05_BUILDERS:
        shard_defs.append(
            ("shard-05", "place-scenes-shard-05.json.gz", SHARD_05_BUILDERS, MAX_SHARD_GZIP_BYTES)
        )

    shards_meta: dict[str, dict[str, Any]] = {}
    places_map: dict[str, str] = {}
    all_audits: list[dict[str, Any]] = []
    core_meta: tuple[int, int, str, list[dict[str, Any]]] | None = None

    for shard_id, resource_name, builders, cap in shard_defs:
        pack, audits, gz_bytes, sha256_hex = _compile_pack(
            builders, resource_name, cap, out_dir, ios_res
        )
        raw_len = len(
            json.dumps(pack, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode(
                "utf-8"
            )
        )
        shards_meta[shard_id] = {
            "resource": resource_name,
            "sha256": sha256_hex,
            "gzipBytes": len(gz_bytes),
            "maxGzipBytes": cap,
            "sceneCount": len(audits),
        }
        for sa in audits:
            assert sa["id"] not in places_map, f"Duplicate place id {sa['id']}"
            places_map[sa["id"]] = shard_id
            all_audits.append(sa)
        if shard_id == "core":
            core_meta = (len(audits), raw_len, sha256_hex, audits)
        print(
            f"SHARD {shard_id} ({resource_name}): {len(audits)} scenes, "
            f"raw={raw_len}B gz={len(gz_bytes)}B/{cap}B sha256={sha256_hex}"
        )

    assert core_meta is not None
    c_count, c_raw, c_sha, c_audits = core_meta
    c_gz = shards_meta["core"]["gzipBytes"]
    vectors = {
        "format": "vipi-horizon-place-scenes-v1-vectors",
        "pack_audit": {
            "scene_count": c_count,
            "raw_json_bytes": c_raw,
            "gzip_bytes": c_gz,
            "max_gzip_bytes": MAX_CORE_GZIP_BYTES,
            "avg_bytes_per_scene_gz": round(c_gz / c_count, 1),
            "canonical_json_sha256": c_sha,
            "layer_order": list(SCENE_LAYERS),
        },
        "scenes": c_audits,
    }
    vec_path = ROOT / "qa" / "protocol" / "horizon" / "place-scenes-v1-vectors.json"
    vec_path.write_text(json.dumps(vectors, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    manifest = {
        "format": "vipi-horizon-place-scenes-manifest-v1",
        "version": 1,
        "maxShardGzipBytes": MAX_SHARD_GZIP_BYTES,
        "shards": shards_meta,
        "places": dict(sorted(places_map.items())),
    }
    manifest_bytes = (
        json.dumps(manifest, indent=2, sort_keys=True, ensure_ascii=False) + "\n"
    ).encode("utf-8")
    manifest_sha = hashlib.sha256(manifest_bytes).hexdigest()
    (out_dir / "place-scenes-manifest-v1.json").write_bytes(manifest_bytes)
    (ios_res / "place-scenes-manifest-v1.json").write_bytes(manifest_bytes)

    manifest_vec = {
        "format": "vipi-horizon-place-scenes-manifest-v1-vectors",
        "manifest_sha256": manifest_sha,
        "total_scenes": len(all_audits),
        "shard_count": len(shards_meta),
        "shards": shards_meta,
        "scenes": all_audits,
    }
    mvec_path = ROOT / "qa" / "protocol" / "horizon" / "place-scenes-manifest-v1-vectors.json"
    mvec_path.write_text(json.dumps(manifest_vec, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(
        f"MANIFEST place-scenes-manifest-v1.json: {len(all_audits)} total scene(s) "
        f"across {len(shards_meta)} shard(s), sha256={manifest_sha}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
