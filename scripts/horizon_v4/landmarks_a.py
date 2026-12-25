"""World Landmarks Wave 5 (#25–#30) — lineless Monument Valley x Ghibli icons."""

from __future__ import annotations

import math
from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_landmarks_a() -> list[dict[str, Any]]:
    return [
        _eiffel_lattice_tower(),
        _vermilion_torii_gate(),
        _sydney_sail_opera(),
        _big_ben_clock_spire(),
        _golden_gate_arch(),
        _taj_marble_dome(),
    ]


def _eiffel_x(y: float, edge: str = "outer") -> float:
    """True Eiffel sweeping exponential catenary half-width at viewBox y (26..172)."""
    t = max(0.0, min(1.0, (y - 26.0) / 146.0))
    outer = 4.2 + 44.0 * (t ** 1.72)
    if edge == "outer":
        return outer
    # Inner leg cavity curves cleanly into the iconic lower semicircular Champ-de-Mars arch
    return 1.8 + 20.0 * (t ** 1.85)


def _eiffel_lattice_tower() -> dict[str, Any]:
    b = BuildingCanvas("eiffel_lattice_tower", "Eiffel Tower", "landmark", ["urban"], "FR", "travel_tower")
    cx = 100.0
    # Soft warm golden floodlight uplight glow behind lattice at Blue Hour
    b.ellipse(cx, 128, 34, 28, grad=rad_grad(cx, 128, 34, "#FFE296", "#E88842", 0.36, 0.0), is_lit=True)
    b.ellipse(cx, 88, 22, 22, grad=rad_grad(cx, 88, 22, "#FFE6A0", "#E88E42", 0.34, 0.0), is_lit=True)
    # Stone Champs-de-Mars masonry pier pedestals
    for side in (-1.0, 1.0):
        px = cx + side * 34.5
        b.rect(px - 15.5, 165.0, 31.0, 7.0, "#B8A896" if side < 0 else "#8F8076", rx=1.0)
        b.rect(px - 16.5, 164.0, 33.0, 2.2, "#DED0BE" if side < 0 else "#B8A89A", rx=0.6)
    # True open wrought-iron leg trusses (outer & inner beams -> ZERO fake sky patches!)
    leg_ys = [28, 42, 56, 70, 84, 98, 112, 126, 140, 154, 166]
    for i in range(len(leg_ys) - 1):
        y0, y1 = float(leg_ys[i]), float(leg_ys[i + 1])
        for side in (-1.0, 1.0):
            col_main = "#BA845C" if side < 0 else "#7F5444"
            col_brace = "#9C6B4A" if side < 0 else "#6B453C"
            ox0, ox1 = cx + side * _eiffel_x(y0, "outer"), cx + side * _eiffel_x(y1, "outer")
            ix0, ix1 = cx + side * _eiffel_x(y0, "inner"), cx + side * _eiffel_x(y1, "inner")
            # Solid tapering outer/inner wrought-iron leg segments
            b.beam(ox0, y0, ox1, y1, 3.0 if y0 > 84 else 2.2, col_main)
            if y0 >= 84:
                b.beam(ix0, y0, ix1, y1, 2.4, col_brace)
            # Horizontal girder & crisp X-brace lattice cross-bars inside every leg bay
            b.beam(ox0, y0, ix0, y0, 1.4, "#5E3D34")
            b.beam(ox0, y0, ix1, y1, 1.15, col_brace, a=0.92)
            b.beam(ix0, y0, ox1, y1, 1.15, col_main, a=0.92)
    # Center spine lattice connecting upper legs (y=28..84)
    for y0, y1 in ((30, 44), (44, 58), (58, 72), (72, 84)):
        l0, r0 = cx - _eiffel_x(y0, "outer") + 1.0, cx + _eiffel_x(y0, "outer") - 1.0
        l1, r1 = cx - _eiffel_x(y1, "outer") + 1.0, cx + _eiffel_x(y1, "outer") - 1.0
        b.beam(l0, y0, r1, y1, 1.15, "#8E5E48")
        b.beam(r0, y0, l1, y1, 1.15, "#6E463C")
    # Iconic decorative lower semicircular skirt arch spanning cleanly between inner piers
    arch_pts_outer: list[tuple[float, float]] = []
    arch_pts_inner: list[tuple[float, float]] = []
    for k in range(13):
        ang = math.pi * (k / 12.0)
        arch_pts_outer.append((cx - math.cos(ang) * 23.8, 165.0 - math.sin(ang) * 32.0))
        arch_pts_inner.append((cx - math.cos(ang) * 19.6, 165.0 - math.sin(ang) * 27.0))
    b.poly(arch_pts_outer + list(reversed(arch_pts_inner)), "#8A5B46")
    # Delicate iron radial spandrel struts above decorative arch
    for sx, sy in ((80, 143), (88, 136), (100, 134), (112, 136), (120, 143)):
        b.rect(sx - 0.6, 129.0, 1.2, sy - 129.0, "#6E473B")
    # First observation deck (y=124..131) with recessed glowing glass restaurant gallery
    b.rect(cx - 32.5, 125.0, 65.0, 5.4, "#6D463A", rx=0.8)
    b.rect(cx - 33.8, 123.6, 67.6, 2.0, "#C9966E", rx=0.6)
    b.rect(cx - 28.0, 120.2, 56.0, 3.6, "#4E332C")
    for wx in range(-24, 24, 6):
        b.rect(cx + wx, 121.0, 4.2, 2.2, "#FFEEA8", a=0.84, is_lit=True)
    # Second observation deck (y=83..89)
    b.rect(cx - 20.5, 84.0, 41.0, 4.6, "#664137", rx=0.8)
    b.rect(cx - 21.6, 82.8, 43.2, 1.8, "#C9966E", rx=0.5)
    for wx in range(-15, 15, 6):
        b.rect(cx + wx, 85.0, 3.6, 1.8, "#FFEEA8", a=0.80, is_lit=True)
    # Third summit deck, glass lantern cupola & antenna spire beacon
    b.rect(cx - 8.2, 33.4, 16.4, 4.0, "#5E3C34", rx=0.7)
    b.rect(cx - 9.0, 32.2, 18.0, 1.6, "#CFA076", rx=0.4)
    b.rect(cx - 5.0, 26.8, 10.0, 5.6, "#4C312C")
    b.rect(cx - 3.6, 27.6, 7.2, 3.8, "#FFEAA0", a=0.90, is_lit=True)
    b.dome(cx, 26.8, 5.2, 4.6, "#7A5042", ribs=False)
    b.rect(cx - 1.0, 12.0, 2.0, 11.0, "#5A3B34")
    # Summit rotating Paris lighthouse beacon & iconic golden hourly sparkles!
    b.glow_halo(cx, 12.6, 18.0, "#FFF0BA", "#E89242", 0.72)
    b.poly([(cx, 12.6), (cx - 46, 2.0), (cx - 42, 18.0)], grad=lin_grad(cx, 12.6, cx - 44, 10.0, "#FFF4C4", "#FFF4C4", 0.24, 0.0), is_lit=True)
    b.poly([(cx, 12.6), (cx + 46, 2.0), (cx + 42, 18.0)], grad=lin_grad(cx, 12.6, cx + 44, 10.0, "#FFF4C4", "#FFF4C4", 0.24, 0.0), is_lit=True)
    b.ellipse(cx, 12.6, 2.4, 2.4, "#FFF8DE", is_lit=True)
    for sx, sy in ((78, 146), (122, 148), (85, 112), (114, 106), (92, 68), (108, 72), (98, 48)):
        b.poly([(sx, sy - 2.2), (sx + 0.7, sy - 0.7), (sx + 2.2, sy), (sx + 0.7, sy + 0.7), (sx, sy + 2.2), (sx - 0.7, sy + 0.7), (sx - 2.2, sy), (sx - 0.7, sy - 0.7)], "#FFF8DC", is_lit=True)
        b.ellipse(sx, sy, 2.8, 2.8, grad=rad_grad(sx, sy, 2.8, "#FFE6A2", "#E88E38", 0.45, 0.0), is_lit=True)
    # Flanking trimmed Parisian chestnut trees & wrought-iron Champs-de-Mars lamp posts
    for side in (-1.0, 1.0):
        tx = cx + side * 66.0
        b.rect(tx - 1.8, 152, 3.6, 20, "#4F362B")
        b.foliage(tx, 149, 17, 13, "#304F3C", "#527B52", "#8AB276", seed=25 if side < 0 else 28)
        lx = cx + side * 52.0
        b.rect(lx - 0.8, 154, 1.6, 18, "#2A2830")
        b.glow_halo(lx, 152.5, 11, "#FFE8A4", "#E89238", 0.45)
        b.ellipse(lx, 152.5, 2.4, 2.4, "#FFF4C4")
    return b.to_dict()


def _vermilion_torii_gate() -> dict[str, Any]:
    b = BuildingCanvas("vermilion_torii_gate", "Torii Gate", "landmark", ["rural", "suburban"], "JP", "park")
    # Misty distant cedars behind gate
    b.foliage(48, 122, 28, 48, "#38524A", "#527264", "#7C9C88")
    b.foliage(152, 126, 26, 44, "#38524A", "#527264", "#7C9C88")
    # Dark stone base plinths
    b.rect(50, 152, 20, 20, "#3A343E", rx=2.0)
    b.rect(130, 152, 20, 20, "#3A343E", rx=2.0)
    # Iconic curved vermilion-lacquer pillars & beams
    b.rect(53, 52, 14, 102, grad=lin_grad(53, 52, 67, 52, "#DF5642", "#9E342C"))
    b.rect(133, 52, 14, 102, grad=lin_grad(133, 52, 147, 52, "#DF5642", "#9E342C"))
    b.rect(36, 74, 128, 10, "#CC4A38", rx=2.0)
    b.path("M20,44Q100,56,180,44L174,56Q100,66,26,56Z", "#D84E3C")
    b.path("M18,40Q100,52,182,40L180,46Q100,57,20,46Z", "#2C2832")
    # Center tablet
    b.rect(92, 54, 16, 22, "#2C2832", rx=2.0)
    b.rect(96, 58, 8, 14, "#E4C06E", rx=1.0)
    # Stone lantern glow at foot
    b.ellipse(32, 150, 10, 10, grad=rad_grad(32, 150, 10, "#FFE296", "#E8823E", 0.72, 0.0), is_lit=True)
    b.rect(28, 152, 8, 18, "#8C827E")
    return b.to_dict()


def _sydney_sail_opera() -> dict[str, Any]:
    b = BuildingCanvas("sydney_sail_opera", "Sail Opera", "landmark", ["urban"], "AU", "library")
    b.water_pool(100, 162, 86, 11, "#488BA8")
    # Stepped granite harbor podium
    b.rect(20, 140, 160, 18, "#C6BCB0", rx=2.0)
    # Layered sunlit cream vaulted shells
    shells = [
        ("M32,140C40,94,64,76,84,66C78,100,76,120,78,140Z", "#FAF5EC", "#DCD2C6"),
        ("M62,140C72,82,102,52,126,38C118,86,118,118,122,140Z", "#FFFDF8", "#E0D6CA"),
        ("M106,140C114,96,138,74,158,64C150,98,150,120,152,140Z", "#F5EFE6", "#D2C6BA"),
        ("M134,140C142,110,160,96,174,88C168,112,168,128,170,140Z", "#EFE8DE", "#C6BAB0"),
    ]
    for d, c0, c1 in shells:
        b.path(d, grad=lin_grad(40, 40, 160, 140, c0, c1))
    # Warm golden interior window glow along shell bases
    for gx in (58, 96, 136):
        b.ellipse(gx, 134, 14, 7, "#FFE6A0", a=0.72, is_lit=True)
    return b.to_dict()


def _big_ben_clock_spire() -> dict[str, Any]:
    b = BuildingCanvas("big_ben_clock_spire", "Big Ben", "landmark", ["urban"], "GB", "train_subway")
    # Honey-limestone Gothic clock tower
    b.two_plane_wall(76, 56, 32, 16, GROUND_Y - 56, "#DFC89E", texture="stone", plinth=False, seed=4)
    # Steep slate Gothic spire + golden finial
    b.poly([(72, 56), (92, 14), (108, 56)], lit("#4A5866"))
    b.poly([(92, 14), (124, 56), (108, 56)], shade("#323D4A"))
    b.ellipse(92, 14, 3.0, 3.0, "#E4B852")
    # Ornate belfry band + clock housing
    b.rect(72, 56, 52, 28, lit("#D4B88A"), rx=1.5)
    b.clock_dial(92, 70, 11.0)
    # Gothic vertical ribs
    for rx in (80, 92, 104):
        b.rect(rx, 88, 2.5, 80, "#C6AD82", a=0.65)
    # Adjacent Parliament wing
    b.two_plane_wall(28, 128, 48, 0, GROUND_Y - 128, "#D4BC94", texture="stone", seed=8)
    for wx in (34, 48, 62):
        b.cutout_window(wx, 138, 8, 18, arched=True)
    return b.to_dict()


def _golden_gate_arch() -> dict[str, Any]:
    b = BuildingCanvas("golden_gate_arch", "Suspension Bridge", "landmark", ["urban", "rural"], "US", "travel_tower")
    # Harbor water + peach-lavender fog bank
    b.water_pool(100, 162, 92, 10, "#4F7D96")
    b.ellipse(100, 138, 92, 16, "#F0D8D0", a=0.45)
    # Twin Art Deco International Orange towers
    for tx in (56, 136):
        b.rect(tx, 34, 8, 130, "#C84B36")
        b.rect(tx + 8, 34, 4, 130, "#9E3426")
        for by in (44, 68, 94, 120):
            b.rect(tx - 1, by, 14, 4.5, "#C84B36")
    # Smooth parabolic catenary cable arcs + vertical suspender rods down to deck
    b.path("M12,120Q36,104,62,38Q102,158,142,38Q168,104,188,120L188,124Q168,109,142,45Q102,165,62,45Q36,109,12,124Z", "#D4563E")
    for sx, top_y in ((74, 72), (86, 94), (98, 102), (106, 102), (118, 94), (130, 72), (42, 98), (160, 98)):
        b.rect(sx, top_y, 1.4, max(2, 124 - top_y), "#D4563E", a=0.72)
    # Soft peach-lavender harbor fog ribbon drifting beneath deck
    b.ellipse(100, 144, 88, 12, "#F6E2DA", a=0.46)
    # Road deck + twinkling warm car lights
    b.rect(12, 124, 176, 6, "#B64230")
    for lx in (32, 64, 96, 128, 160):
        b.ellipse(lx, 122, 3.0, 2.2, "#FFEEA8", is_lit=True)
    for tx in (62, 142):
        b.ellipse(tx, 32, 3.0, 3.0, "#FF6E58", is_lit=True)
    return b.to_dict()


def _taj_marble_dome() -> dict[str, Any]:
    b = BuildingCanvas("taj_marble_dome", "Marble Dome", "landmark", ["urban", "rural"], "IN", "library")
    b.water_pool(100, 164, 72, 9, "#6AAEC0")
    # Slender corner minarets
    for mx in (32, 48, 152, 168):
        b.rect(mx - 3, 76, 6, 78, "#F2EAE2")
        b.dome(mx, 76, 4.2, 5.5, "#E8DFD6", ribs=False)
    # Marble terrace & symmetric main facade
    b.rect(24, 144, 152, 12, "#EFE6DE", rx=1.5)
    b.two_plane_wall(58, 92, 64, 20, 52, "#F6F0E8", texture="plaster", plinth=False, seed=10)
    # Luminous onion dome
    b.path("M72,92C68,72,82,56,100,40C118,56,132,72,128,92Z", grad=lin_grad(70, 40, 130, 92, "#FFFFFF", "#DFD2C8"))
    b.rect(98.5, 28, 3, 14, "#D9B266")
    # Central recessed iwan arch + flanking arches
    b.arch(84, 102, 32, 42, "#8C7674")
    b.arch(88, 108, 24, 36, "#5C484C")
    b.ellipse(100, 124, 10, 12, "#FFE5A2", a=0.58, is_lit=True)
    for ax in (64, 120):
        b.arch(ax, 108, 14, 28, "#8C7674")
    return b.to_dict()
