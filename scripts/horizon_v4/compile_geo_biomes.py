"""Deterministic compiler for Horizon v5.0 hierarchical offline world-geo-biomes-v1.json.gz."""

from __future__ import annotations

import gzip
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

from horizon_v4.geo_americas import build_americas_nodes  # noqa: E402
from horizon_v4.geo_asia_oceania import build_asia_oceania_nodes  # noqa: E402
from horizon_v4.geo_europe_africa import build_europe_africa_nodes  # noqa: E402

VALID_BIOMES = {
    "alpine_mountain",
    "coastal_harbor",
    "desert_oasis",
    "rural_countryside",
    "suburban_neighborhood",
    "historic_old_town",
    "dense_metropolis",
    "tropical_rainforest_village",
}


def _canonical_json(obj: object) -> str:
    return json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def main() -> int:
    nodes = build_americas_nodes() + build_europe_africa_nodes() + build_asia_oceania_nodes()
    by_id: dict[str, dict] = {}
    for node in nodes:
        nid = node["id"]
        assert nid not in by_id, f"Duplicate geo-biome node id: {nid}"
        by_id[nid] = node

    # Load real building IDs from buildings-pack-v1.json.gz so EVERY reference is valid!
    bpack_path = ROOT / "data" / "horizon" / "buildings-pack-v1.json.gz"
    bpack = json.loads(gzip.decompress(bpack_path.read_bytes()).decode("utf-8"))
    valid_buildings = {b["id"] for b in bpack["buildings"]}

    for node in nodes:
        pid = node.get("parentId")
        if pid is not None:
            assert pid in by_id, f"Missing parentId '{pid}' for '{node['id']}'"
            assert by_id[pid]["tier"] < node["tier"], f"Invalid tier hierarchy for '{node['id']}'"
        else:
            assert node["tier"] == 1, f"Root node '{node['id']}' must be tier 1"
            assert "baseBiome" in node and node["baseBiome"] in VALID_BIOMES, (
                f"Root node '{node['id']}' missing valid baseBiome"
            )
            assert "utcOffsetMin" in node, f"Root node '{node['id']}' missing utcOffsetMin"
        if "baseBiome" in node:
            assert node["baseBiome"] in VALID_BIOMES, f"Unknown biome {node['baseBiome']}"
        for bid in node.get("signatureBuildings", []):
            assert bid in valid_buildings, f"Unknown building '{bid}' in node '{node['id']}'"

    assert len(nodes) >= 200, f"Expected >= 200 geo-biome nodes, got {len(nodes)}"

    pack = {
        "format": "vipi-horizon-world-geo-biomes-v1",
        "version": 1,
        "nodes": sorted(nodes, key=lambda n: (n["tier"], n["id"])),
    }
    raw_json = _canonical_json(pack)
    raw_bytes = raw_json.encode("utf-8")
    sha256_hex = hashlib.sha256(raw_bytes).hexdigest()
    gz_bytes = gzip.compress(raw_bytes, compresslevel=9, mtime=0)

    out_dir = ROOT / "data" / "horizon"
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "world-geo-biomes-v1.json.gz").write_bytes(gz_bytes)

    ios_res = ROOT / "ios" / "VipiCore" / "Sources" / "VipiCore" / "Resources"
    ios_res.mkdir(parents=True, exist_ok=True)
    (ios_res / "world-geo-biomes-v1.json.gz").write_bytes(gz_bytes)

    tier_counts = {str(t): sum(1 for n in nodes if n["tier"] == t) for t in (1, 2, 3)}
    vectors = {
        "format": "vipi-horizon-world-geo-biomes-v1-vectors",
        "atlas_audit": {
            "node_count": len(nodes),
            "tier_counts": tier_counts,
            "raw_json_bytes": len(raw_bytes),
            "gzip_bytes": len(gz_bytes),
            "max_gzip_bytes": 32_768,
            "canonical_json_sha256": sha256_hex,
            "avg_bytes_per_node_gz": round(len(gz_bytes) / len(nodes), 1),
        },
        "resolve_vectors": [
            {"lat": 40.7081, "lon": -73.9571, "expectedId": "us/nyc/brooklyn/williamsburg", "expectedBreadcrumb": ["New York City", "Brooklyn", "Williamsburg"]},
            {"lat": 40.6600, "lon": -73.9200, "expectedId": "us/nyc/brooklyn", "expectedBreadcrumb": ["New York City", "Brooklyn"]},
            {"lat": 40.7357, "lon": -74.1724, "expectedId": "us/nyc", "expectedBreadcrumb": ["New York City"]},
            {"lat": 40.7549, "lon": -73.9840, "expectedId": "us/nyc/manhattan/midtown", "expectedBreadcrumb": ["New York City", "Manhattan", "Midtown"]},
            {"lat": 40.6710, "lon": -73.9778, "expectedId": "us/nyc/brooklyn/park_slope", "expectedBreadcrumb": ["New York City", "Brooklyn", "Park Slope"]},
            {"lat": 35.6491, "lon": 139.7031, "expectedId": "jp/tokyo/shibuya/daikanyama", "expectedBreadcrumb": ["Tokyo", "Shibuya", "Daikanyama"]},
            {"lat": 35.0037, "lon": 135.7751, "expectedId": "jp/kyoto/higashiyama/gion", "expectedBreadcrumb": ["Kyoto", "Higashiyama", "Gion"]},
            {"lat": 51.5245, "lon": -0.0786, "expectedId": "gb/london/hackney/shoreditch", "expectedBreadcrumb": ["London", "Hackney", "Shoreditch"]},
            {"lat": 48.8842, "lon": 2.3385, "expectedId": "fr/paris/montmartre/abbesses", "expectedBreadcrumb": ["Paris", "Montmartre", "Abbesses"]},
            {"lat": 31.6258, "lon": -7.9891, "expectedId": "ma/marrakech/medina/jemaa", "expectedBreadcrumb": ["Marrakech", "Medina", "Jemaa el-Fnaa"]},
            {"lat": 46.5935, "lon": 7.9091, "expectedId": "ch/bernese_oberland/lauterbrunnen", "expectedBreadcrumb": ["Bernese Oberland", "Lauterbrunnen"]},
            {"lat": 43.0630, "lon": 11.6170, "expectedId": "it/tuscany/val_dorcia", "expectedBreadcrumb": ["Tuscany", "Val d'Orcia"]},
            {"lat": 44.4654, "lon": -72.6874, "expectedId": "us/vermont/stowe", "expectedBreadcrumb": ["Vermont", "Stowe"]},
            {"lat": -8.5069, "lon": 115.2625, "expectedId": "id/bali/ubud", "expectedBreadcrumb": ["Bali", "Ubud"]},
            {"lat": -33.7975, "lon": 151.2886, "expectedId": "au/sydney/manly/beachfront", "expectedBreadcrumb": ["Sydney", "Manly", "Manly Beachfront"]},
        ],
    }
    vec_path = ROOT / "qa" / "protocol" / "horizon" / "world-geo-biomes-v1-vectors.json"
    vec_path.write_text(json.dumps(vectors, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    print(f"BUILT {len(nodes)} geo-biome nodes (tiers {tier_counts}): raw={len(raw_bytes)}B "
          f"gz={len(gz_bytes)}B ({len(gz_bytes)/len(nodes):.1f} B/node gz) sha256={sha256_hex}")
    assert len(gz_bytes) <= 32_768, f"Geo atlas exceeded 32 KiB cap: {len(gz_bytes)}"
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
