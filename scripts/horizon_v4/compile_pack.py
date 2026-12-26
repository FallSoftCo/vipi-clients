"""Deterministic compiler for Horizon v4.0 buildings-pack-v1.json.gz & golden vectors."""

from __future__ import annotations

import gzip
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

from horizon_v4.civic_and_workplaces import build_civic_and_workplaces  # noqa: E402
from horizon_v4.common_places import build_common_places  # noqa: E402
from horizon_v4.home_styles import build_home_styles  # noqa: E402
from horizon_v4.landmarks import build_landmarks  # noqa: E402
from horizon_v4.regional_places import build_regional_places  # noqa: E402


def _canonical_json(obj: object) -> str:
    return json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def _local_minute(utc_minutes: int, offset_minutes: int) -> int:
    return (utc_minutes + offset_minutes) % 1440


def _local_night_glow(local_minute: int) -> float:
    h = local_minute / 60.0
    if 8.0 <= h <= 16.5:
        return 0.0
    if 16.5 < h < 20.5:
        return round((h - 16.5) / 4.0, 4)
    if 4.5 < h < 8.0:
        return round(1.0 - (h - 4.5) / 3.5, 4)
    return 1.0


def main() -> int:
    buildings = (
        build_common_places()
        + build_regional_places()
        + build_landmarks()
        + build_civic_and_workplaces()
        + build_home_styles()
    )
    ids = [b["id"] for b in buildings]
    assert len(ids) == len(set(ids)), "Duplicate building id detected!"

    pack = {
        "format": "vipi-horizon-buildings-pack-v1",
        "version": 1,
        "viewBoxW": 200.0,
        "viewBoxH": 180.0,
        "groundY": 172.0,
        "buildings": buildings,
    }
    raw_json = _canonical_json(pack)
    raw_bytes = raw_json.encode("utf-8")
    sha256_hex = hashlib.sha256(raw_bytes).hexdigest()
    gz_bytes = gzip.compress(raw_bytes, compresslevel=9, mtime=0)

    out_dir = ROOT / "data" / "horizon"
    out_dir.mkdir(parents=True, exist_ok=True)
    out_gz = out_dir / "buildings-pack-v1.json.gz"
    out_gz.write_bytes(gz_bytes)

    ios_res = ROOT / "ios" / "VipiCore" / "Sources" / "VipiCore" / "Resources"
    ios_res.mkdir(parents=True, exist_ok=True)
    (ios_res / "buildings-pack-v1.json.gz").write_bytes(gz_bytes)

    cat_counts = {
        c: sum(1 for b in buildings if b["category"] == c)
        for c in ("common", "regional", "landmark", "civic", "sacred", "workplace", "home")
    }
    biome_counts = {
        bm: sum(1 for b in buildings if bm in b["biomes"])
        for bm in ("rural", "suburban", "urban")
    }

    tz_samples = [
        {"city": "San Francisco", "utcMinutes": 100, "offsetMinutes": -420},  # 18:40 Golden
        {"city": "New York", "utcMinutes": 100, "offsetMinutes": -240},       # 21:40 Night
        {"city": "London", "utcMinutes": 100, "offsetMinutes": 0},            # 01:40 Night
        {"city": "Tokyo", "utcMinutes": 100, "offsetMinutes": 540},           # 10:40 Morning
        {"city": "Sydney", "utcMinutes": 100, "offsetMinutes": 600},          # 11:40 Day
    ]
    for s in tz_samples:
        lm = _local_minute(s["utcMinutes"], s["offsetMinutes"])
        s["expectedLocalMinute"] = lm
        s["expectedNightGlow"] = _local_night_glow(lm)

    vectors = {
        "format": "vipi-horizon-buildings-pack-v1-vectors",
        "pack_audit": {
            "building_count": len(buildings),
            "building_ids": sorted(ids),
            "category_counts": cat_counts,
            "biome_counts": biome_counts,
            "raw_json_bytes": len(raw_bytes),
            "gzip_bytes": len(gz_bytes),
            "max_gzip_bytes": 262_144,
            "canonical_json_sha256": sha256_hex,
            "min_avg_bytes_per_building_gz": round(len(gz_bytes) / len(buildings), 1),
        },
        "timezone_vectors": tz_samples,
    }
    vec_path = ROOT / "qa" / "protocol" / "horizon" / "buildings-pack-v1-vectors.json"
    vec_path.parent.mkdir(parents=True, exist_ok=True)
    vec_path.write_text(json.dumps(vectors, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    print(f"BUILT {len(buildings)} buildings: raw={len(raw_bytes)}B gz={len(gz_bytes)}B "
          f"({len(gz_bytes)/len(buildings):.1f} B/bldg gz) sha256={sha256_hex}")
    assert len(gz_bytes) <= 262_144, f"Pack exceeded 256 KiB cap: {len(gz_bytes)}"
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
