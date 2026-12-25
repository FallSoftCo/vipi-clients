"""Common Places Wave 2 (#07–#12) — lineless gouache buildings."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, scallop_path, shade

def _cozy_cinema() -> dict[str, Any]:
    b = BuildingCanvas("cozy_cinema", "Cinema", "common", ["urban", "suburban"], "global", "cafe_bakery")
    # Art Deco stepped coral-cream crown
    b.rect(72, 30, 56, 20, lit("#C85E54"), rx=3.0)
    b.rect(58, 46, 84, 16, lit("#EEDCC4"), rx=2.0)
    b.two_plane_wall(36, 62, 94, 36, GROUND_Y - 62, "#F0DFC8", texture="stone", seed=18)
    for fx in (46, 62, 106, 122):
        b.rect(fx, 62, 3.2, 34, "#D6B89C")
    b.rect(74, 68, 20, 26, "#C85E54", rx=10.0)
    b.rect(78, 72, 12, 18, "#FFF2C8", rx=6.0, is_lit=True)
    # Sculpted marquee canopy with warm bulb row
    b.poly([(24, 100), (140, 100), (134, 118), (30, 118)], "#C85E54")
    b.rect(28, 104, 108, 10, "#FFF4D8", rx=2.0)
    b.rect(28, 104, 108, 10, "#FFF0B8", a=0.85, rx=2.0, is_lit=True)
    for bx in range(34, 134, 12):
        b.ellipse(bx, 117, 2.2, 2.2, "#FFE596", is_lit=True)
    b.eaves_shadow(34, 118, 98, 7)
    # Velvet poster vitrines & rounded ticket booth
    for vx, vc in ((42, "#5E728E"), (106, "#8C4E5A")):
        b.rect(vx, 128, 18, 28, deep("#3E2E36"), rx=2.0)
        b.rect(vx + 2.5, 131, 13, 22, vc, rx=1.2)
    b.arch(70, 128, 26, 44, "#9E4644")
    b.cutout_window(74, 134, 18, 18, arched=True, mullions=False)
    b.cutout_window(138, 122, 18, 28, arched=True)
    return b.to_dict()


def _bicycle_workshop() -> dict[str, Any]:
    b = BuildingCanvas("bicycle_workshop", "Bike Shop", "common", ["suburban", "urban"], "global", "office")
    b.poly([(36, 72), (82, 48), (128, 72)], lit("#4F6E62"))
    b.poly([(82, 48), (154, 48), (168, 72), (128, 72)], shade("#385048"))
    b.two_plane_wall(40, 72, 92, 34, GROUND_Y - 72, "#92B29C", texture="brick", seed=20)
    b.eaves_shadow(40, 72, 126, 8)
    b.arch(48, 108, 50, 64, "#3A4E48")
    b.cutout_window(52, 114, 42, 42, arched=True, day_tint="#E6F2EC")
    b.arch(106, 124, 20, 48, "#6E4A3A")
    # Hanging wheel sign
    b.rect(128, 86, 18, 2.2, "#384440")
    b.ellipse(144, 98, 9, 9, "#323E3A")
    b.ellipse(144, 98, 6.2, 6.2, "#F2EAE0")
    b.ellipse(144, 98, 2.0, 2.0, "#C85C46")
    # Parked full bicycle silhouette leaning by the shop wall
    for wx in (22, 40):
        b.ellipse(wx, 163, 7.8, 7.8, "#323E3A")
        b.ellipse(wx, 163, 5.5, 5.5, "#E8E2D8")
        b.ellipse(wx, 163, 1.4, 1.4, "#C85C46")
    b.poly([(22, 163), (30, 152), (38, 152), (40, 163), (38, 163), (36, 154), (31, 154), (24, 163)], "#C85C46")
    b.rect(28, 149, 6, 2.0, "#384440", rx=1.0)
    b.rect(36, 146, 5, 2.0, "#384440", rx=1.0)
    b.brass_sconce(103, 118, 3.5)
    return b.to_dict()


def _community_dojo() -> dict[str, Any]:
    b = BuildingCanvas("community_dojo", "Dojo", "common", ["rural", "suburban"], "JP", "gym_pool")
    b.poly([(24, 82), (100, 40), (176, 82)], lit("#465060"))
    b.poly([(100, 40), (176, 82), (156, 82), (100, 52)], shade("#303846"))
    b.two_plane_wall(36, 82, 96, 32, GROUND_Y - 82, "#C99F6E", texture="wood", seed=24)
    b.eaves_shadow(36, 82, 128, 8)
    # Warm backlit shoji sliding screens
    for sx in (44, 68, 92):
        b.rect(sx, 112, 22, 48, "#FBF2DC", rx=1.0)
        b.rect(sx, 112, 22, 48, "#FFE69E", a=0.88, rx=1.0, is_lit=True)
        for lx in (sx + 7, sx + 14):
            b.rect(lx, 112, 1.4, 48, "#6E4A32", a=0.75)
        for ly in (128, 144):
            b.rect(sx, ly, 22, 1.4, "#6E4A32", a=0.75)
    # River-stone base steps
    for rx, rw in ((40, 24), (70, 28), (104, 22)):
        b.ellipse(rx + rw * 0.5, GROUND_Y - 4, rw * 0.5, 4.5, "#B0A49A")
    b.chochin_lantern(126, 108, 9.0, 14.0)
    b.foliage(26, 152, 15, 20, "#385642", "#588058", "#8EB07A")
    return b.to_dict()


def _rooftop_observatory() -> dict[str, Any]:
    b = BuildingCanvas("rooftop_observatory", "Observatory", "common", ["rural", "urban"], "global", "library")
    b.dome(100, 86, 42, 40, "#C49E62", ribs=True)
    # Telescope dome aperture slit
    b.path("M96,47L108,47L112,86L92,86Z", deep("#3E323A"))
    b.rect(100, 38, 14, 5, "#6E5E68", rx=1.5)
    b.two_plane_wall(52, 86, 70, 28, GROUND_Y - 86, "#EAE4D8", texture="stone", seed=27)
    b.rect(48, 84, 104, 6, lit("#D4CEC2"), rx=1.5)
    b.eaves_shadow(52, 90, 98, 6)
    b.cutout_window(62, 104, 18, 22, arched=True)
    b.cutout_window(94, 104, 18, 22, arched=True)
    b.arch(78, 138, 18, 34, "#4C5E68")
    b.ellipse(100, 42, 4.0, 4.0, "#FFE598", is_lit=True)
    b.foliage(40, 156, 14, 15, "#3E5C48", "#628860", "#98B682")
    b.foliage(160, 158, 12, 12, "#3E5C48", "#628860", "#98B682")
    return b.to_dict()


def _flower_florist() -> dict[str, Any]:
    b = BuildingCanvas("flower_florist", "Florist", "common", ["suburban", "rural"], "global", "market_bazaar")
    b.poly([(36, 72), (82, 44), (128, 72)], lit("#88A690"))
    b.poly([(82, 44), (154, 44), (168, 72), (128, 72)], shade("#5D7C66"))
    b.two_plane_wall(40, 72, 90, 34, GROUND_Y - 72, "#F6E2DA", texture="plaster", seed=31)
    b.eaves_shadow(40, 72, 124, 8)
    b.cutout_window(48, 118, 38, 32, flowerbox=True)
    b.arch(96, 122, 22, 50, "#6E8E76")
    b.striped_awning(34, 132, 92, 110, "#7C9E84", "#FFF8F0", stripes=6)
    # Cascading hydrangea & sunflower buckets
    buckets = [(32, "#7C9ECC"), (46, "#E6A8C2"), (134, "#F2C448"), (148, "#C688C4")]
    for bx, bc in buckets:
        b.poly([(bx - 5, GROUND_Y), (bx + 5, GROUND_Y), (bx + 6.5, 156), (bx - 6.5, 156)], "#B67C5E")
        b.ellipse(bx, 152, 7.5, 6.2, bc)
        b.ellipse(bx - 2, 150, 2.8, 2.4, "#FFF8EC", a=0.55)
    b.brass_sconce(122, 120, 3.6)
    b.foliage(164, 158, 12, 11, blossom="#F4B2C2")
    return b.to_dict()


def _night_diner() -> dict[str, Any]:
    b = BuildingCanvas("night_diner", "Diner", "common", ["urban", "suburban"], "global", "cafe_bakery")
    # Mid-century curved teal & coral diner roofline
    b.rect(24, 82, 152, 14, grad=lin_grad(24, 82, 176, 96, "#E67262", "#B84C42"), rx=7.0)
    b.rect(28, 94, 144, 5.5, "#EAE8E0", rx=2.5)
    b.rect(28, 96, 144, 3.0, "#FFE9A2", a=0.75, is_lit=True)
    b.two_plane_wall(28, 98, 110, 34, GROUND_Y - 98, "#6EA6AA", texture="plaster", seed=35)
    # Mid-century glowing rooftop diner emblem (retro horizontal chrome fins)
    b.rect(48, 56, 52, 22, "#2F4A56", rx=5.0)
    b.rect(52, 60, 44, 14, "#E67262", rx=3.0)
    b.rect(52, 60, 44, 14, "#FFD684", a=0.72, rx=3.0, is_lit=True)
    b.rect(56, 65.5, 36, 3.0, "#FFF6DA", rx=1.5)
    b.rect(68, 78, 3.5, 5.0, "#4C5E68")
    b.rect(79, 78, 3.5, 5.0, "#4C5E68")
    # Stainless fluted lower waist trim
    b.rect(28, 150, 110, 3.5, "#DCE2E0", a=0.75)
    b.rect(28, 156, 110, 2.2, "#BDC6C4", a=0.65)
    # Wide counter window with warm stools silhouette
    b.rect(36, 112, 68, 34, "#2A3E46", rx=4.0)
    b.rect(38, 114, 64, 30, grad=lin_grad(38, 114, 38, 144, "#FFF2C4", "#F2A84E"), rx=3.0)
    b.rect(38, 114, 64, 30, grad=lin_grad(38, 114, 38, 144, "#FFF6D0", "#F0983A"), rx=3.0, is_lit=True)
    for sx in (48, 62, 76, 90):
        b.ellipse(sx, 134, 4.5, 2.8, "#C85648")
        b.rect(sx - 1.2, 136, 2.4, 8, "#384A52")
    b.rect(112, 114, 20, 58, "#E67262", rx=2.0)
    b.cutout_window(115, 120, 14, 22, mullions=False, night_halo=False)
    b.cutout_window(146, 118, 18, 24, mullions=False)
    b.ellipse(70, 129, 44, 24, grad=rad_grad(70, 129, 44, "#FFE8A8", "#FFE8A8", 0.44, 0.0), is_lit=True)
    return b.to_dict()


def build_common_places_b() -> list[dict[str, Any]]:
    return [
        _cozy_cinema(),
        _bicycle_workshop(),
        _community_dojo(),
        _rooftop_observatory(),
        _flower_florist(),
        _night_diner(),
    ]
