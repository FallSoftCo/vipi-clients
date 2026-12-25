"""Deterministic compiler for Horizon v5.2 data/horizon/connectors-pack-v1.json.gz.

Compiles ALL 36 unordered terrain-to-terrain physical connector pairs (9 * 8 / 2 = 36 unique
lineless gouache structures; horizontally mirrored on reverse lookup to cover all 72 / 72
directed transitions with zero fallbacks!).

Canonical connector viewBox: 140 x 120, groundY = 72.0 (y < 72 rises above horizon line:
gates, arches, lanterns, railings, trees; y >= 72 spans the terrain/water plane: seawall stairs,
bridge piers, culverts, timber pilings, cobblestone aprons).
"""

from __future__ import annotations

import gzip
import hashlib
import json
import sys
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

from horizon_v4.builder import BuildingCanvas, deep, lin_grad, lit, mix, rad_grad, shade  # noqa: E402

VB_W = 140.0
VB_H = 120.0
GROUND_Y = 72.0

TERRAINS = [
    "rain_boulevard",
    "irregular_cobbles",
    "flagstone_tree_walk",
    "alpine_meadow_stream",
    "desert_sand_oasis",
    "tobi_ishi_garden",
    "timber_pier_water",
    "country_dirt_median",
    "bamboo_lotus_terrace",
]

TERRAIN_COLORS: dict[str, tuple[str, str, str]] = {
    "rain_boulevard": ("#2E2A40", "#1B1828", "#6C7890"),
    "irregular_cobbles": ("#8C6A5C", "#5E463E", "#C2B09E"),
    "flagstone_tree_walk": ("#C8B9A6", "#9E9080", "#6B865A"),
    "alpine_meadow_stream": ("#5E7E58", "#3E5C42", "#529EB8"),
    "desert_sand_oasis": ("#DCAA78", "#B67C52", "#4AA4A8"),
    "tobi_ishi_garden": ("#A49E94", "#767066", "#54724A"),
    "timber_pier_water": ("#AC845B", "#78583A", "#3D7E9A"),
    "country_dirt_median": ("#C8AE82", "#8E704C", "#6E8E58"),
    "bamboo_lotus_terrace": ("#8A6440", "#1D3E34", "#3E7C50"),
}


class ConnectorCanvas(BuildingCanvas):
    """Lineless gouache 140x120 physical biome connector builder."""

    def __init__(self, left_t: str, right_t: str, name: str, kind: str) -> None:
        self.left_t = left_t
        self.right_t = right_t
        self.kind = kind
        self.cid = f"{left_t}__{right_t}"
        self.name = name
        self.prims: list[dict[str, Any]] = []
        self.lit_prims: list[dict[str, Any]] = []

    def side_aprons(self) -> None:
        lc, lsh, _ = TERRAIN_COLORS[self.left_t]
        rc, rsh, _ = TERRAIN_COLORS[self.right_t]
        self.path(
            "M0,72L70,72L66,120L0,120Z",
            grad=lin_grad(0, 72, 0, 120, lc, lsh),
        )
        self.path(
            "M70,72L140,72L140,120L66,120Z",
            grad=lin_grad(70, 72, 70, 120, rc, rsh),
        )

    def lantern_glow(self, cx: float, cy: float, r: float = 16.0) -> None:
        self.ellipse(cx, cy, r, r, grad=rad_grad(cx, cy, r, "#FFE8A4", "#E88E3E", 0.72, 0.0), is_lit=True)
        self.ellipse(cx, cy, 3.2, 3.6, "#FFF6DC")
        self.ellipse(cx, cy, 3.2, 3.6, "#FFF8E4", is_lit=True)

    def to_connector_dict(self) -> dict[str, Any]:
        return {
            "id": self.cid,
            "name": self.name,
            "leftTerrain": self.left_t,
            "rightTerrain": self.right_t,
            "kind": self.kind,
            "viewBoxW": VB_W,
            "viewBoxH": VB_H,
            "groundY": GROUND_Y,
            "primitives": self.prims,
            "litPrimitives": self.lit_prims,
        }


def _hero_cobbles_alpine() -> dict[str, Any]:
    c = ConnectorCanvas("irregular_cobbles", "alpine_meadow_stream", "Town-Edge Stone Arch", "retaining_arch")
    c.side_aprons()
    # Weathered stone retaining wall rising left of alpine boulders
    c.path("M20,120L20,56L72,56L76,120Z", grad=lin_grad(20, 56, 76, 120, "#AFA094", "#6E625C"))
    c.rect(18, 52, 58, 6, lit("#C6B8AA"), rx=1.5)
    # Recessed arch portal opening into misty mountain trail
    c.arch(32, 62, 26, 26, "#4A4046")
    c.arch(35, 65, 20, 22, "#7C9AB2", a=0.62)
    # Mossy terraced stone steps stepping down right onto alpine meadow
    for i in range(4):
        sx = 70 + i * 11
        sy = 72 + i * 6
        c.rect(sx, sy, 14, 7, "#B8B0A4" if i % 2 == 0 else "#989088", rx=1.4)
    # Moss tufts & alpine granite boulder
    c.foliage(68, 54, 14, 9, "#3E5E44", "#628B5A", "#9EBC82")
    c.ellipse(112, 92, 16, 10, "#88847E")
    c.ellipse(108, 89, 10, 5, "#B6B2AA", a=0.55)
    c.lantern_glow(58, 50, 15.0)
    c.rect(56.5, 52, 3.0, 10, "#3E3438")
    return c.to_connector_dict()


def _hero_alpine_desert() -> dict[str, Any]:
    c = ConnectorCanvas("alpine_meadow_stream", "desert_sand_oasis", "Canyon Sandstone Viaduct", "viaduct")
    c.side_aprons()
    # Cool alpine slate abutment curving into warm terracotta viaduct arch!
    c.path("M14,118L14,66L72,62L72,118Z", grad=lin_grad(14, 62, 72, 118, "#8C929C", "#565A66"))
    c.path("M70,118L70,62L126,68L126,118Z", grad=lin_grad(70, 62, 126, 118, "#D48E62", "#9A5A42"))
    # Central sunlit dry-stone arch viaduct
    c.arch(48, 78, 44, 42, "#38303E", a=0.72)
    c.arch(52, 82, 36, 38, "#568AA0", a=0.42)
    # Warm stone parapet lip across crest
    c.path("M10,64Q70,54,130,66L130,72Q70,60,10,70Z", lit("#C8A88A"))
    # Pine tuft left, desert scrub & sandstone boulder right
    c.poly([(14, 64), (24, 38), (34, 64)], "#365A48")
    c.poly([(17, 52), (24, 32), (31, 52)], "#4A7656")
    c.ellipse(116, 86, 12, 7, "#C87A54")
    c.foliage(118, 66, 9, 7, "#6E7E48", "#94A25E", "#C4C684")
    c.lantern_glow(70, 52, 14.0)
    return c.to_connector_dict()


def _hero_desert_kyoto() -> dict[str, Any]:
    c = ConnectorCanvas("desert_sand_oasis", "tobi_ishi_garden", "Cedar & Sandstone Mon Gate", "threshold_gate")
    c.side_aprons()
    # Warm desert sandstone plinth on left stepping into dark cedar Japanese mon gate
    c.rect(28, 36, 14, 52, "#D2A072", rx=1.5)
    c.rect(98, 36, 14, 52, "#5E4032", rx=1.5)
    # Sweeping upturned charcoal-slate tiled roof eaves crowning the gate
    c.path("M14,38Q70,12,126,38Q96,33,70,33Q44,33,14,38Z", grad=lin_grad(14, 14, 126, 38, "#565F72", "#303646"))
    c.rect(24, 36, 92, 6, "#6E4A36", rx=1.2)
    # Stone threshold stepping onto raked gravel & mossy verge
    for i, sx in enumerate((38, 60, 84, 106)):
        c.ellipse(sx, 86 + (i % 2) * 8, 12, 6, "#9C988E")
    c.foliage(118, 68, 14, 10, "#426246", "#648C5E", "#9ABA82", blossom="#F6C2D2")
    c.ellipse(26, 86, 11, 8, "#C26646")  # clay amphora
    c.chochin_lantern(70, 50, 10.0, 15.0)
    return c.to_connector_dict()


def _hero_kyoto_sydney() -> dict[str, Any]:
    c = ConnectorCanvas("tobi_ishi_garden", "timber_pier_water", "Granite Seawall & Pier Ramp", "seawall_stairs")
    c.side_aprons()
    # Right side shimmering ocean water drop-off beneath timber ramp
    c.rect(68, 86, 72, 34, grad=lin_grad(68, 86, 68, 120, "#4892AE", "#26546E"))
    c.rect(78, 96, 26, 2.5, "#DCF6FA", a=0.65, rx=1.0)
    c.rect(108, 106, 22, 2.0, "#DCF6FA", a=0.55, rx=1.0)
    # Cut-granite seawall + mossy top stone steps
    c.path("M0,72L68,72L76,120L0,120Z", grad=lin_grad(0, 72, 76, 120, "#B0A89E", "#6E6660"))
    for i in range(4):
        c.rect(52 + i * 7, 72 + i * 4, 16, 5.5, "#C8C0B4", rx=1.0)
    # Wooden pier ramp & pilings descending onto harbor boardwalk
    for px in (82, 106, 128):
        c.rect(px, 78, 7.0, 42, "#4C3628")
    c.path("M62,72L140,78L140,86L62,80Z", "#AD845B")
    # Brass mooring bollard & stone toro lantern
    c.rect(76, 64, 7.0, 10, "#4A464C", rx=2.0)
    c.ellipse(79.5, 64, 5.0, 2.4, "#7C767A")
    c.rect(28, 52, 8, 22, "#928C82")
    c.poly([(21, 52), (32, 42), (43, 52)], "#706C64")
    c.lantern_glow(32, 50, 13.0)
    return c.to_connector_dict()


def _hero_rural_cobbles() -> dict[str, Any]:
    c = ConnectorCanvas("country_dirt_median", "irregular_cobbles", "Hillside Stone Viaduct", "viaduct")
    c.side_aprons()
    # Arched honey-stone bridge carrying rural lane into old-town cobbles
    c.path("M12,118L12,68Q70,56,128,68L128,118Z", grad=lin_grad(12, 58, 128, 118, "#C8B092", "#88705C"))
    c.arch(48, 80, 44, 40, "#42343A", a=0.72)
    c.path("M10,66Q70,52,130,66L130,72Q70,58,10,72Z", lit("#DFC8A8"))
    # Rustic split-rail fence transitioning into wrought-iron town bollard
    c.rect(4, 54, 34, 3.5, "#886442")
    for px in (8, 26):
        c.rect(px, 48, 5.0, 22, "#745236")
    c.rect(112, 52, 6.0, 22, "#3C3238", rx=2.0)
    c.lantern_glow(115, 50, 14.0)
    c.foliage(22, 74, 12, 9, "#7C4A2C", "#CE7E3A", "#F2BE64")  # autumn maple tuft
    return c.to_connector_dict()


def _hero_cobbles_boulevard() -> dict[str, Any]:
    c = ConnectorCanvas("irregular_cobbles", "rain_boulevard", "Transit Gate & Curb Apron", "transit_gate")
    c.side_aprons()
    # Beveled granite curb apron stepping down onto rain-slick avenue
    c.path("M56,72L82,72L78,120L52,120Z", grad=lin_grad(56, 72, 82, 120, "#BCB0A6", "#646070"))
    # Cast-iron vintage-to-modern transit portal arch
    c.rect(34, 36, 6.5, 42, "#343244", rx=1.5)
    c.rect(99.5, 36, 6.5, 42, "#343244", rx=1.5)
    c.path("M32,38Q70,18,108,38L108,44Q70,26,32,44Z", "#42465C")
    # Glowing amber-teal crosswalk bars on right boulevard side
    for sy in (80, 92, 104):
        c.rect(86, sy, 40, 5.0, "#EAE6DA", a=0.72, rx=1.0)
    c.lantern_glow(37, 34, 14.0)
    c.lantern_glow(103, 34, 14.0)
    return c.to_connector_dict()


def _hero_boulevard_bamboo() -> dict[str, Any]:
    c = ConnectorCanvas("rain_boulevard", "bamboo_lotus_terrace", "Bamboo Canal Footbridge", "canal_bridge")
    c.side_aprons()
    # Dark mirror lotus canal cutting beneath arched bamboo bridge
    c.rect(34, 82, 72, 38, "#1B3A34")
    c.ellipse(62, 102, 14, 6, "#3C7C50")
    c.ellipse(64, 99, 6, 4.5, "#F6B8CA")
    c.ellipse(86, 106, 12, 5, "#3C7C50")
    # Mossy stone urban canal parapet on left
    c.rect(6, 60, 34, 58, "#6E6A74", rx=2.0)
    c.foliage(32, 62, 11, 7, "#3A6044", "#629058", "#9EC486")
    # Sweeping arched golden-bamboo footbridge
    c.path("M28,74Q70,48,112,74L112,84Q70,60,28,84Z", grad=lin_grad(28, 52, 112, 84, "#C8A064", "#7C5834"))
    c.path("M28,60Q70,34,112,60L112,64Q70,39,28,64Z", "#9E7842")
    for bx in (42, 70, 98):
        c.rect(bx - 1.5, 48 if bx == 70 else 58, 3.0, 22, "#7C5834")
    c.lantern_glow(36, 56, 14.0)
    c.lantern_glow(104, 56, 14.0)
    return c.to_connector_dict()


HERO_BUILDERS = {
    frozenset(("irregular_cobbles", "alpine_meadow_stream")): _hero_cobbles_alpine,
    frozenset(("alpine_meadow_stream", "desert_sand_oasis")): _hero_alpine_desert,
    frozenset(("desert_sand_oasis", "tobi_ishi_garden")): _hero_desert_kyoto,
    frozenset(("tobi_ishi_garden", "timber_pier_water")): _hero_kyoto_sydney,
    frozenset(("country_dirt_median", "irregular_cobbles")): _hero_rural_cobbles,
    frozenset(("irregular_cobbles", "rain_boulevard")): _hero_cobbles_boulevard,
    frozenset(("rain_boulevard", "bamboo_lotus_terrace")): _hero_boulevard_bamboo,
}


def _generic_crafted_connector(left_t: str, right_t: str, idx: int) -> dict[str, Any]:
    water_pair = "timber_pier_water" in (left_t, right_t) or "bamboo_lotus_terrace" in (left_t, right_t)
    garden_pair = "tobi_ishi_garden" in (left_t, right_t)
    desert_pair = "desert_sand_oasis" in (left_t, right_t)
    rural_pair = "country_dirt_median" in (left_t, right_t) or "alpine_meadow_stream" in (left_t, right_t)

    lc, _, lacc = TERRAIN_COLORS[left_t]
    rc, _, racc = TERRAIN_COLORS[right_t]
    stone_lit = mix(lit(lc), lit(rc), 0.5)
    stone_sh = mix(shade(lc), shade(rc), 0.5)

    if water_pair:
        kind, title = "seawall_ramp", "Harbor Seawall & Ramp"
    elif garden_pair:
        kind, title = "moon_gate", "Stone Moon-Gate Threshold"
    elif desert_pair:
        kind, title = "oasis_arch", "Sun-Baked Oasis Arch"
    elif rural_pair:
        kind, title = "stile_bridge", "Fieldstone Footbridge"
    else:
        kind, title = "curb_arch", "Terraced Plaza Threshold"

    c = ConnectorCanvas(left_t, right_t, title, kind)
    c.side_aprons()

    if kind == "seawall_ramp":
        c.rect(58, 86, 82, 34, grad=lin_grad(58, 86, 58, 120, racc, "#1E445A"))
        c.path("M0,72L64,72L72,120L0,120Z", grad=lin_grad(0, 72, 72, 120, stone_lit, stone_sh))
        for px in (78, 104, 128):
            c.rect(px, 78, 6.5, 42, "#4A3428")
        c.path("M56,72L136,78L136,86L56,80Z", "#AD865C")
        c.rect(68, 62, 7.0, 11, "#3E3840", rx=2.0)
        c.lantern_glow(62, 54, 13.0)
    elif kind == "moon_gate":
        c.rect(30, 32, 80, 44, grad=lin_grad(30, 32, 110, 76, stone_lit, stone_sh), rx=4.0)
        c.ellipse(70, 56, 22, 22, "#48404A")
        c.ellipse(70, 56, 18, 18, mix(lacc, racc, 0.5), a=0.58)
        c.path("M20,34Q70,18,120,34L118,40Q70,25,22,40Z", "#4A5260")
        c.foliage(26, 68, 11, 9, "#3D5E46", "#648C5E", "#9ABA82")
        c.lantern_glow(70, 44, 13.0)
    elif kind == "oasis_arch":
        c.path("M20,118L20,66Q70,54,120,66L120,118Z", grad=lin_grad(20, 58, 120, 118, "#DFAA76", "#9E6444"))
        c.arch(48, 76, 44, 44, "#4A3238", a=0.72)
        c.arch(52, 80, 36, 40, racc, a=0.45)
        c.ellipse(26, 86, 10, 7, "#B86042")
        c.lantern_glow(70, 52, 13.0)
    elif kind == "stile_bridge":
        c.path("M14,74Q70,54,126,74L126,84Q70,64,14,84Z", grad=lin_grad(14, 56, 126, 84, stone_lit, stone_sh))
        c.rect(24, 56, 4.5, 22, "#7C5838")
        c.rect(112, 56, 4.5, 22, "#7C5838")
        c.path("M24,58Q70,44,116,58L116,62Q70,48,24,62Z", "#8E6844")
        c.foliage(18, 72, 10, 8, "#3F5E44", "#66905A", "#9EBC84")
        c.lantern_glow(70, 48, 12.0)
    else:
        c.path("M28,72L112,72L108,120L32,120Z", grad=lin_grad(28, 72, 112, 120, stone_lit, stone_sh))
        for px in (36, 98):
            c.rect(px, 46, 9.0, 30, deep(stone_sh), rx=2.0)
            c.lantern_glow(px + 4.5, 42, 13.0)
        c.path("M36,48Q70,34,104,48L104,53Q70,40,36,53Z", lit(stone_lit))
    return c.to_connector_dict()


def main() -> int:
    connectors: list[dict[str, Any]] = []
    idx = 0
    for i in range(len(TERRAINS)):
        for j in range(i + 1, len(TERRAINS)):
            lt, rt = TERRAINS[i], TERRAINS[j]
            key = frozenset((lt, rt))
            if key in HERO_BUILDERS:
                conn = HERO_BUILDERS[key]()
            else:
                conn = _generic_crafted_connector(lt, rt, idx)
            connectors.append(conn)
            idx += 1

    assert len(connectors) == 36, f"Expected 36 unique unordered connectors, got {len(connectors)}"

    pack = {
        "format": "vipi-horizon-connectors-pack-v1",
        "version": 1,
        "viewBoxW": VB_W,
        "viewBoxH": VB_H,
        "groundY": GROUND_Y,
        "terrains": TERRAINS,
        "connectors": connectors,
    }
    raw_json = json.dumps(pack, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    raw_bytes = raw_json.encode("utf-8")
    sha256_hex = hashlib.sha256(raw_bytes).hexdigest()
    gz_bytes = gzip.compress(raw_bytes, compresslevel=9, mtime=0)

    out_dir = ROOT / "data" / "horizon"
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "connectors-pack-v1.json.gz").write_bytes(gz_bytes)

    ios_res = ROOT / "ios" / "VipiCore" / "Sources" / "VipiCore" / "Resources"
    ios_res.mkdir(parents=True, exist_ok=True)
    (ios_res / "connectors-pack-v1.json.gz").write_bytes(gz_bytes)

    vectors = {
        "format": "vipi-horizon-connectors-pack-v1-vectors",
        "pack_audit": {
            "connector_count": len(connectors),
            "directed_pairs_covered": len(TERRAINS) * (len(TERRAINS) - 1),
            "terrain_count": len(TERRAINS),
            "raw_json_bytes": len(raw_bytes),
            "gzip_bytes": len(gz_bytes),
            "max_gzip_bytes": 36_864,
            "avg_bytes_per_connector_gz": round(len(gz_bytes) / len(connectors), 1),
            "canonical_json_sha256": sha256_hex,
        },
        "hero_lookup_vectors": [
            {"left": "irregular_cobbles", "right": "alpine_meadow_stream", "expectedId": "irregular_cobbles__alpine_meadow_stream", "expectedMirrored": False},
            {"left": "alpine_meadow_stream", "right": "irregular_cobbles", "expectedId": "irregular_cobbles__alpine_meadow_stream", "expectedMirrored": True},
            {"left": "desert_sand_oasis", "right": "tobi_ishi_garden", "expectedId": "desert_sand_oasis__tobi_ishi_garden", "expectedMirrored": False},
            {"left": "tobi_ishi_garden", "right": "desert_sand_oasis", "expectedId": "desert_sand_oasis__tobi_ishi_garden", "expectedMirrored": True},
            {"left": "tobi_ishi_garden", "right": "timber_pier_water", "expectedId": "tobi_ishi_garden__timber_pier_water", "expectedMirrored": False},
            {"left": "country_dirt_median", "right": "irregular_cobbles", "expectedId": "country_dirt_median__irregular_cobbles", "expectedMirrored": False},
            {"left": "irregular_cobbles", "right": "country_dirt_median", "expectedId": "country_dirt_median__irregular_cobbles", "expectedMirrored": True},
            {"left": "irregular_cobbles", "right": "rain_boulevard", "expectedId": "irregular_cobbles__rain_boulevard", "expectedMirrored": False},
            {"left": "rain_boulevard", "right": "bamboo_lotus_terrace", "expectedId": "rain_boulevard__bamboo_lotus_terrace", "expectedMirrored": False},
        ],
    }
    vec_path = ROOT / "qa" / "protocol" / "horizon" / "connectors-pack-v1-vectors.json"
    vec_path.write_text(json.dumps(vectors, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    print(f"BUILT {len(connectors)} connectors ({len(TERRAINS)*(len(TERRAINS)-1)} directed pairs): "
          f"raw={len(raw_bytes)}B gz={len(gz_bytes)}B ({len(gz_bytes)/len(connectors):.1f} B/conn gz) sha256={sha256_hex}")
    assert len(gz_bytes) <= 36_864, f"Connector pack exceeded 36 KiB cap: {len(gz_bytes)}"
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
