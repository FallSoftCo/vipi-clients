"""Deterministic compiler for Horizon v6 data/horizon/place-scenes-v1.json.gz.

Compiles each individually hand-crafted per-place Python vector scene module in
`scripts/horizon_v4/places/` into a compact, shared, SHA-256 pinned gzipped resource bundled
byte-identically on Android (`data/horizon/place-scenes-v1.json.gz`) and iOS
(`ios/VipiCore/Sources/VipiCore/Resources/place-scenes-v1.json.gz`).
"""

from __future__ import annotations

import gzip
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_H, PLACE_VB_W, SCENE_LAYERS  # noqa: E402
from horizon_v4.places import PLACE_BUILDERS  # noqa: E402

MAX_PACK_GZIP_BYTES = 1_048_576


def main() -> int:
    scenes = [builder() for builder in PLACE_BUILDERS]
    assert scenes, "No place scenes registered"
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

    out_dir = ROOT / "data" / "horizon"
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "place-scenes-v1.json.gz").write_bytes(gz_bytes)

    ios_res = ROOT / "ios" / "VipiCore" / "Sources" / "VipiCore" / "Resources"
    ios_res.mkdir(parents=True, exist_ok=True)
    (ios_res / "place-scenes-v1.json.gz").write_bytes(gz_bytes)

    scene_audits = []
    for s in scenes:
        prim_counts = {k: len(v) for k, v in s["layers"].items()}
        scene_audits.append({
            "id": s["id"],
            "name": s["name"],
            "total_primitives": sum(prim_counts.values()),
            "layer_counts": prim_counts,
        })

    vectors = {
        "format": "vipi-horizon-place-scenes-v1-vectors",
        "pack_audit": {
            "scene_count": len(scenes),
            "raw_json_bytes": len(raw_bytes),
            "gzip_bytes": len(gz_bytes),
            "max_gzip_bytes": MAX_PACK_GZIP_BYTES,
            "avg_bytes_per_scene_gz": round(len(gz_bytes) / len(scenes), 1),
            "canonical_json_sha256": sha256_hex,
            "layer_order": list(SCENE_LAYERS),
        },
        "scenes": scene_audits,
    }
    vec_path = ROOT / "qa" / "protocol" / "horizon" / "place-scenes-v1-vectors.json"
    vec_path.write_text(json.dumps(vectors, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    print(
        f"BUILT {len(scenes)} place scene(s): raw={len(raw_bytes)}B gz={len(gz_bytes)}B "
        f"({len(gz_bytes)/len(scenes):.1f} B/scene gz) sha256={sha256_hex}"
    )
    for sa in scene_audits:
        print(f"  - {sa['id']}: {sa['total_primitives']} primitives -> {sa['layer_counts']}")
    assert len(gz_bytes) <= MAX_PACK_GZIP_BYTES
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
