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


def _toro_lantern(b: BuildingCanvas, cx: float, base_y: float) -> None:
    """Sculpted Japanese granite toro shrine lantern glowing warmly at Blue Hour."""
    b.rect(cx - 5.2, base_y - 3.6, 10.4, 3.6, "#7A7270", rx=0.6)
    b.rect(cx - 2.6, base_y - 16.0, 5.2, 12.6, "#968E8A", rx=0.5)
    b.rect(cx - 4.8, base_y - 18.0, 9.6, 2.4, "#867E7B", rx=0.5)
    # Pierced firebox (hibukuro) glowing amber + warm light pool on shrine stone ground
    b.rect(cx - 3.4, base_y - 24.4, 6.8, 6.6, "#4A4244")
    b.glow_halo(cx, base_y - 21.0, 14.0, "#FFE498", "#E87A3A", 0.56)
    b.ellipse(cx, base_y - 0.8, 12.0, 2.8, grad=rad_grad(cx, base_y - 0.8, 12.0, "#FFD882", "#E87A3A", 0.34, 0.0), is_lit=True)
    b.rect(cx - 2.2, base_y - 23.4, 4.4, 4.6, "#FFF2C0", a=0.92, is_lit=True)
    b.rect(cx - 2.0, base_y - 23.2, 4.0, 4.2, "#F2C678", a=0.55)
    # Upturned carved stone pyramidal cap (kasa) & lotus jewel finial (hoju)
    b.path(
        f"M{cx - 7.8:.1f},{base_y - 24.0:.1f}Q{cx - 2.6:.1f},{base_y - 27.6:.1f},{cx:.1f},{base_y - 29.8:.1f}"
        f"Q{cx + 2.6:.1f},{base_y - 27.6:.1f},{cx + 7.8:.1f},{base_y - 24.0:.1f}Z",
        grad=lin_grad(cx - 7.8, base_y - 29.8, cx + 7.8, base_y - 24.0, "#B0A8A2", "#6A6262"),
    )
    b.ellipse(cx, base_y - 30.8, 1.8, 2.0, "#9E9690")


def _vermilion_torii_gate() -> dict[str, Any]:
    b = BuildingCanvas("vermilion_torii_gate", "Torii Gate", "landmark", ["rural", "suburban"], "JP", "park")
    # Layered misty cedar grove & warm crimson autumn maple clusters behind gate
    for tx in (38, 162):
        b.rect(tx - 2.8, 108, 5.6, 64, "#3F2F2C")
    b.foliage(40, 124, 24, 22, "#243E34", "#3C5E4E", "#648872", seed=26)
    b.foliage(56, 102, 19, 17, "#2C483E", "#486C58", "#769C80", seed=29)
    b.foliage(160, 124, 24, 22, "#243E34", "#3C5E4E", "#648872", seed=31)
    b.foliage(146, 106, 18, 16, "#7A3032", "#AE4640", "#DC7862", seed=34)
    b.foliage(52, 146, 16, 12, "#8A3636", "#BC5244", "#E28466", seed=37)
    # Subtle stone stepping-stone sando shrine path leading under the gate
    b.ellipse(100, 170.5, 22, 3.0, "#A69D94", a=0.65)
    b.ellipse(100, 166.5, 16, 2.4, "#B8AFA4", a=0.58)
    b.ellipse(100, 163.2, 12, 1.8, "#C6BDB2", a=0.48)
    # Slightly inward-canted tapered vermilion-lacquer pillars (hashira)
    for side, x_top, x_bot in ((-1.0, 62.0, 56.0), (1.0, 138.0, 144.0)):
        b.poly(
            [(x_top - 6.0, 54), (x_top + 6.0, 54), (x_bot + 7.2, 152), (x_bot - 7.2, 152)],
            grad=lin_grad(x_bot - 7.2, 54, x_bot + 7.2, 54, "#E25A42", "#9A3026"),
        )
        # Sunlit left vermilion cylinder highlight edge
        b.beam(x_top - 3.6, 56, x_bot - 4.2, 150, 2.2, "#F68A6E", a=0.38)
        # Charcoal protective nemaki base collar + bronze ring band + granite plinth
        b.poly([(x_bot - 8.2, 144), (x_bot + 8.2, 144), (x_bot + 9.0, 164), (x_bot - 9.0, 164)], "#2D2832")
        b.rect(x_bot - 8.6, 143.0, 17.2, 2.2, "#8A6A4A", rx=0.6)
        b.rect(x_bot - 11.2, 163.0, 22.4, 9.0, "#7D7674", rx=1.2)
        b.rect(x_bot - 11.2, 163.0, 22.4, 1.8, "#A8A09A", rx=0.5)
    # Cast shadow beneath nuki tie-beam onto pillars
    b.rect(54, 83.4, 12, 3.6, "#2A181A", a=0.34)
    b.rect(134, 83.4, 12, 3.6, "#2A181A", a=0.34)
    # Lower horizontal nuki tie-beam with black locking wedge pins (kusabi)
    b.rect(34, 74.0, 132, 9.6, grad=lin_grad(34, 74, 34, 83.6, "#DA503A", "#A63428"), rx=1.4)
    b.rect(34, 74.0, 132, 1.8, "#F28468", a=0.45, rx=0.8)
    for kx in (52, 66, 132, 146):
        b.rect(kx, 72.2, 2.4, 13.0, "#26222B", rx=0.5)
    # Braided hemp shimenawa sacred rope & 3 crisp white zig-zag shide paper streamers
    b.path("M65,83.4Q100,91.0,135,83.4L135,86.2Q100,94.6,65,86.2Z", "#C8A670")
    b.path("M65,83.4Q100,90.6,135,83.4L135,84.8Q100,92.0,65,84.8Z", "#E8CB94", a=0.65)
    for sx in (80, 100, 120):
        sy = 88.2 if sx == 100 else 86.2
        b.poly([(sx - 2.0, sy), (sx + 2.0, sy), (sx + 0.4, sy + 5.2), (sx + 2.4, sy + 5.6), (sx + 0.6, sy + 11.4), (sx - 2.6, sy + 11.0), (sx - 0.8, sy + 6.0), (sx - 2.6, sy + 5.4)], "#FAF5EC")
    # Graceful sweeping Myojin lower shimaki & upper kasagi lintels with black-slate cap
    b.path("M20,46.0Q100,59.0,180,46.0L174,58.0Q100,69.0,26,58.0Z", grad=lin_grad(20, 46, 20, 65, "#DE543E", "#A03026"))
    b.path("M14,39.5Q100,53.0,186,39.5L182,47.5Q100,60.0,18,47.5Z", "#27242E")
    b.path("M14,39.5Q100,52.2,186,39.5L185.4,41.6Q100,54.0,14.6,41.6Z", "#525866", a=0.65)
    # Ornate center lacquer name plaque (gakuzuka) with gold trim & brush strokes
    b.rect(91.0, 56.0, 18.0, 22.0, "#24202A", rx=1.8)
    b.rect(92.8, 57.8, 14.4, 18.4, "#D9B258", rx=1.0)
    b.rect(94.4, 59.4, 11.2, 15.2, "#1E1B24", rx=0.6)
    # Subtle stylized gold calligraphy glyphs on plaque
    for gy, gw in ((62.2, 6.2), (66.4, 4.8), (70.4, 6.6)):
        b.rect(100.0 - gw * 0.5, gy, gw, 1.3, "#EED082", rx=0.4)
    b.rect(99.3, 61.2, 1.4, 11.2, "#EED082", rx=0.4)
    # Flanking sculpted granite toro shrine lanterns glowing warmly at Blue Hour
    _toro_lantern(b, 28, GROUND_Y)
    _toro_lantern(b, 172, GROUND_Y)
    return b.to_dict()


def _opera_shell(
    b: BuildingCanvas,
    base_x: float,
    tip_x: float,
    tip_y: float,
    back_x: float,
    glass_w: float,
    base_y: float = 138.0,
    sun_c0: str = "#FFFDF8",
    sun_c1: str = "#DBD0C4",
    rib_col: str = "#C6BBAE",
    shade_col: str = "#5D596C",
) -> None:
    """Single sculptural spherical-ribbed Sydney Opera shell with cleanly clipped glass throat."""
    cx1 = base_x + (tip_x - base_x) * 0.22
    cy1 = base_y - (base_y - tip_y) * 0.62
    cx2 = base_x + (tip_x - base_x) * 0.66
    cy2 = tip_y + (base_y - tip_y) * 0.16
    bx_mid = back_x + (tip_x - back_x) * 0.18
    by_mid = base_y - (base_y - tip_y) * 0.34
    d_shell = f"M{base_x:.1f},{base_y:.1f}C{cx1:.1f},{cy1:.1f},{cx2:.1f},{cy2:.1f},{tip_x:.1f},{tip_y:.1f}Q{bx_mid:.1f},{by_mid:.1f},{back_x:.1f},{base_y:.1f}Z"
    b.path(d_shell, grad=lin_grad(base_x, tip_y, back_x, base_y, sun_c0, sun_c1))
    # Subtle sculptural ceramic tile shell rib curve for authentic Utzon geometry
    b.path(
        f"M{base_x + (back_x - base_x) * 0.32:.1f},{base_y:.1f}"
        f"Q{base_x + (tip_x - base_x) * 0.56:.1f},{base_y - (base_y - tip_y) * 0.42:.1f},{tip_x:.1f},{tip_y:.1f}"
        f"Q{base_x + (tip_x - base_x) * 0.64:.1f},{base_y - (base_y - tip_y) * 0.38:.1f},{base_x + (back_x - base_x) * 0.42:.1f},{base_y:.1f}Z",
        rib_col, a=0.45,
    )
    # Curved concave bronze glass curtain wall strictly clipped inside shell arch
    if glass_w > 2.0:
        gx0 = back_x - glass_w
        gh = min(28.0, (base_y - tip_y) * 0.32)
        d_glass = f"M{gx0:.1f},{base_y:.1f}Q{gx0 + glass_w * 0.50:.1f},{base_y - gh * 1.48:.1f},{back_x - 2.0:.1f},{base_y:.1f}Z"
        b.path(d_glass, shade_col, a=0.92)
        b.path(d_glass, grad=lin_grad(gx0, base_y - gh, gx0, base_y, "#465B70", "#2C3848"), a=0.90)
        b.path(d_glass, grad=lin_grad(gx0, base_y - gh, gx0, base_y, "#FFF0B8", "#E68E3E"), a=0.88, is_lit=True)
        # Radiating bronze mullions computed cleanly along exact quadratic parabola
        for is_l in (False, True):
            for k in (0.28, 0.50, 0.72):
                mx = gx0 + (glass_w - 2.0) * k
                mh = gh * 1.48 * (2.0 * k * (1.0 - k)) * 0.90
                b.rect(mx - 0.45, base_y - mh, 0.9, mh, "#3A2C2A", a=0.88, is_lit=is_l)


def _sydney_sail_opera() -> dict[str, Any]:
    b = BuildingCanvas("sydney_sail_opera", "Sail Opera", "landmark", ["urban"], "AU", "library")
    # Shimmering Sydney Harbour turquoise-sapphire water pool
    b.water_pool(100, 164, 88, 10, "#3A82A4")
    # Golden harbor reflections dancing beneath podium & lit shells at Blue Hour
    for rx, rw in ((38, 18), (68, 22), (104, 24), (140, 16)):
        b.rect(rx, 161.2, rw, 1.6, "#FFE096", a=0.40, rx=0.8, is_lit=True)
        b.rect(rx + 3, 165.4, rw * 0.68, 1.4, "#FFC86E", a=0.28, rx=0.7, is_lit=True)
    # Recessed shaded far-back sails for authentic 3D depth silhouette
    _opera_shell(b, 26, 56, 78, 68, 0.0, base_y=138, sun_c0="#DDD3C8", sun_c1="#B2A69E", rib_col="#9C928E")
    # Primary interlocking Concert Hall vaulted sails (iconic sweeping silhouette)
    _opera_shell(b, 30, 86, 58, 92, 0.0, base_y=138, sun_c0="#FAF4EB", sun_c1="#D8CEC2", rib_col="#C2B6AA")
    _opera_shell(b, 58, 124, 34, 124, 22.0, base_y=138, sun_c0="#FFFDF8", sun_c1="#DFD4C8", rib_col="#C4B8AC")
    # Front-right Joan Sutherland Theatre & Bennelong sail shells (glass mouths cleanly unclipped!)
    _opera_shell(b, 104, 156, 62, 152, 18.0, base_y=138, sun_c0="#F8F2E9", sun_c1="#D2C6BA", rib_col="#BDB0A4")
    _opera_shell(b, 134, 178, 86, 172, 14.0, base_y=138, sun_c0="#F0E8DE", sun_c1="#C6BAAE", rib_col="#B0A49A")
    # Warm bronze-pink Bennelong Point stepped granite harbor podium
    b.rect(18, 138, 164, 20, "#B8A498", rx=1.2)
    b.rect(18, 138, 164, 3.0, "#EFE4D6")
    b.rect(18, 141, 164, 2.2, "#3C2E32", a=0.28)
    # Recessed lower waterfront restaurant glass colonnade along podium wall
    for cx in (28, 52, 76, 100, 124, 148):
        b.rect(cx, 144.6, 16, 8.6, "#344656", rx=0.6)
        b.rect(cx + 0.8, 145.4, 14.4, 7.0, grad=lin_grad(cx, 145, cx, 152, "#FFEEA8", "#E68E3E"), a=0.86, is_lit=True)
        for is_l in (False, True):
            b.rect(cx + 5.2, 144.6, 0.9, 8.6, "#3B2D2A", is_lit=is_l)
            b.rect(cx + 10.4, 144.6, 0.9, 8.6, "#3B2D2A", is_lit=is_l)
    # Monumental harbour promenade terrace lip & warm bollard beacons
    b.rect(16, 154, 168, 4.4, "#8E7C72")
    b.rect(16, 153.2, 168, 1.4, "#E2D6C8", a=0.72)
    for px in range(26, 176, 24):
        b.ellipse(px, 137.4, 1.3, 1.3, "#FFF0B8", is_lit=True)
    return b.to_dict()


def _big_ben_clock_spire() -> dict[str, Any]:
    b = BuildingCanvas("big_ben_clock_spire", "Big Ben", "landmark", ["urban"], "GB", "train_subway")
    # Adjacent Palace of Westminster riverfront wing with steep slate roof & cresting
    b.poly([(22, 128), (32, 114), (78, 114), (78, 128)], grad=lin_grad(32, 114, 78, 128, "#4A5666", "#2E3642"))
    b.rect(31, 112.8, 47, 2.0, "#C9A85E", rx=0.5)
    b.two_plane_wall(24, 128, 54, 0, GROUND_Y - 128, "#D4BC94", texture="stone", plinth=False, seed=8)
    # Westminster parapet crenellations & cast eaves shadow
    for mx in range(25, 76, 8):
        b.rect(mx, 124.4, 4.8, 4.2, "#DFC89E", rx=0.4)
    b.eaves_shadow(24, 128, 54, 5)
    # Lower limestone Thames embankment plinth
    b.rect(22, 162, 112, 10, "#9E8C78")
    b.rect(22, 161.2, 112, 1.8, "#EDE2CE", a=0.72)
    # Tall pointed Gothic Parliament wing lancet windows glowing warm amber
    for wx in (30, 46, 62):
        b.cutout_window(
            wx, 136, 9.5, 22, arched=True, mullions=False, day_tint="#3C4E60",
            lintel_col="#E4CEAA", sill_col="#DFC89E",
            interior=lambda c, x, y, w, h, l: [
                c.rect(x + w * 0.5 - 0.5, y + 1.0, 1.0, h - 1.6, "#3B2D24", a=0.88, is_lit=l),
                c.rect(x + 0.6, y + h * 0.52, w - 1.2, 1.0, "#3B2D24", a=0.85, is_lit=l),
            ],
        )
    # Honey-limestone Elizabeth Tower main shaft + shaded return wall
    b.two_plane_wall(76, 86, 38, 16, GROUND_Y - 86, "#DFC89E", texture="stone", plinth=False, seed=4)
    # Carved vertical Gothic panel ribs & horizontal stringcourses
    for rx in (80, 89, 98, 107, 111):
        b.rect(rx, 88, 1.8, 72, "#C2A678", a=0.72)
    for rx in (118, 124):
        b.rect(rx, 88, 1.6, 72, "#8C7458", a=0.55)
    for sy in (108, 132, 152):
        b.rect(75, sy, 39, 2.2, "#EFE0C2")
        b.rect(114, sy, 16, 2.2, "#B49C7A")
    # Tiny glowing slit Gothic tower windows recessed between ribs
    for wy in (96, 118, 140):
        for wx in (83.6, 92.6, 101.6):
            b.rect(wx, wy, 3.0, 7.6, "#3C322A", rx=0.6)
            b.rect(wx + 0.5, wy + 0.6, 2.0, 6.4, "#FFE498", a=0.80, is_lit=True)
    # Projecting gilded Gothic clock stage housing + ornate cornice bands
    b.rect(72, 56, 46, 31, lit("#D4B684"), rx=1.0)
    b.rect(118, 56, 14, 31, shade("#B89C70", 0.30), rx=0.6)
    b.rect(71, 55, 62, 3.0, "#C69F4E", rx=0.6)
    b.rect(71, 86, 62, 3.4, "#B89046", rx=0.6)
    b.eaves_shadow(74, 89.2, 56, 5)
    # Subtle sculpted gilt shield niches along clock stage upper & lower frieze
    for gx in range(76, 114, 7):
        b.rect(gx, 58.6, 3.6, 2.4, "#E6C66A", a=0.85, rx=0.4)
        b.rect(gx, 83.2, 3.6, 2.4, "#E6C66A", a=0.85, rx=0.4)
    # Luminous oversized clock dial + warm Blue-Hour glow + razor-sharp night hands & ticks!
    b.glow_halo(95, 71.5, 22, "#FFF0BA", "#E8A242", 0.44)
    b.clock_dial(95, 71.5, 11.4)
    for i in range(12):
        ang = i * (math.pi / 6.0)
        tr = 1.0 if i % 3 == 0 else 0.55
        b.ellipse(95 + math.cos(ang) * 8.9, 71.5 + math.sin(ang) * 8.9, tr, tr, "#322422", is_lit=True)
    b.poly([(94.2, 72.3), (95.8, 70.7), (90.0, 68.1), (89.5, 69.2)], "#322422", is_lit=True)
    b.poly([(94.2, 70.7), (95.8, 72.3), (102.1, 67.9), (101.4, 66.9)], "#322422", is_lit=True)
    # Foreshortened glowing side-return clock dial on shaded right face for true 3D depth!
    b.ellipse(125, 71.5, 4.0, 10.6, "#B48E48")
    b.ellipse(125, 71.5, 3.2, 9.2, "#DFD2B8")
    b.ellipse(125, 71.5, 3.2, 9.2, "#FFE6A0", a=0.66, is_lit=True)
    for is_l in (False, True):
        b.rect(124.5, 66.2, 1.0, 5.4, "#322422", a=0.72, is_lit=is_l)
    # Narrow Gothic belfry arcade lantern stage (glowing warm amber Ayrton Light!)
    b.rect(78, 46, 34, 10, "#C8AB7C")
    b.rect(112, 46, 12, 10, shade("#A68C64", 0.30))
    for bx in (81, 88, 95, 102):
        b.arch(bx, 47.6, 4.6, 7.6, "#362B28")
        b.arch(bx + 0.7, 48.4, 3.2, 6.2, "#FFE6A0", a=0.82, is_lit=True)
    # Corner gilded spirelet pinnacles framing belfry & slate roof
    for px, col in ((73.5, "#C8A052"), (116.5, "#B08A42"), (130.0, "#8C6E38")):
        b.rect(px - 2.0, 44, 4.0, 12, "#D2B888" if px < 118 else "#A68E68")
        b.poly([(px - 2.8, 44), (px, 34), (px + 2.8, 44)], col)
    # Steeply-pitched Welsh-slate Gothic spire + gilded dormer lucarnes & crown finial
    b.poly([(75, 46), (95, 14), (115, 46)], grad=lin_grad(75, 14, 115, 46, "#546272", "#343E4C"))
    b.poly([(95, 14), (126, 46), (115, 46)], shade("#2C3442", 0.34))
    # Subtle slate spire ribs & tiered dormer vents
    for dy, dw in ((36, 4.0), (26, 2.8)):
        b.poly([(95 - dw, dy + 4), (95, dy - 1.5), (95 + dw, dy + 4)], "#2A303B")
        b.ellipse(95, dy + 2.6, dw * 0.45, 1.4, "#E2BE66")
    # Glowing amber Ayrton Light lantern crown perched below gilded fleur-de-lis finial
    b.glow_halo(95, 14, 11, "#FFF2C0", "#E89C42", 0.56)
    b.rect(93.6, 11.4, 2.8, 4.0, "#FFF2C0", is_lit=True)
    b.rect(94.2, 6.4, 1.6, 6.2, "#E4B852")
    b.ellipse(95.0, 11.2, 2.6, 2.0, "#E4B852")
    # Victorian Westminster Bridge globe lamp on left foreground embankment
    b.rect(17.2, 152, 1.6, 20, "#24242A")
    b.glow_halo(18, 149.8, 11, "#FFE6A0", "#E88E38", 0.48)
    b.ellipse(18, 149.8, 2.6, 2.6, "#FFF2C4")
    return b.to_dict()


def _gg_cable_y(x: float) -> float:
    """True parabolic catenary cable y-coordinate matching Golden Gate towers (58, 142)."""
    if x <= 58.0:
        t = (58.0 - x) / 46.0
        return 34.0 + 89.0 * (t ** 1.48)
    if x >= 142.0:
        t = (x - 142.0) / 46.0
        return 34.0 + 89.0 * (t ** 1.48)
    # Center span parabola from saddles (58,34) & (142,34) to lowest point (100,118)
    u = (x - 100.0) / 42.0
    return 118.0 - 84.0 * (u * u)


def _golden_gate_arch() -> dict[str, Any]:
    b = BuildingCanvas("golden_gate_arch", "Suspension Bridge", "landmark", ["urban", "rural"], "US", "travel_tower")
    # Distant Marin Headlands coastal hills framing right shore (smooth organic slopes)
    b.path("M122,158Q140,136,156,130Q172,124,192,148L192,158Z", grad=lin_grad(122, 124, 192, 158, "#5A6E82", "#3A495A"))
    # Smaller Fort Point rocky shore abutment far left
    b.path("M8,158Q18,140,34,143Q42,145,48,158Z", "#4B5B6E")
    # Feathered pastel Karl-the-Fog wisps drifting softly across channel (zero hard edges!)
    b.ellipse(100, 145, 58, 9.0, grad=rad_grad(100, 145, 58, "#F4E2DC", "#F4E2DC", 0.36, 0.0))
    b.ellipse(142, 142, 34, 6.5, grad=rad_grad(142, 142, 34, "#F6E8E2", "#F6E8E2", 0.28, 0.0))
    # Rippling San Francisco Bay cerulean-slate water + tower reflection shimmer
    b.water_pool(100, 165, 92, 9.5, "#3E6F8A")
    for tx in (58, 142):
        b.rect(tx - 5.0, 160.2, 10.0, 6.2, "#B84834", a=0.28, rx=1.2)
    for rx, rw in ((26, 14), (72, 18), (96, 16), (118, 14), (160, 12)):
        b.rect(rx, 161.6, rw, 1.4, "#FFE096", a=0.34, rx=0.7, is_lit=True)
    # Concrete sea-level pier fenders anchored firmly in bay water
    for tx in (58, 142):
        b.ellipse(tx, 157.8, 12.5, 4.0, "#8B847E")
        b.rect(tx - 10.5, 151.0, 21.0, 7.0, "#B4ACA2", rx=1.2)
        b.rect(tx - 10.5, 151.0, 21.0, 1.8, "#DED6CC", rx=0.6)
    # Dense vertical steel suspender cables computed along EXACT catenary parabola
    for sx in (22, 30, 38, 46, 68, 76, 84, 92, 100, 108, 116, 124, 132, 154, 162, 170, 178):
        top_y = _gg_cable_y(float(sx))
        if 124.0 - top_y > 2.5:
            b.rect(sx - 0.45, top_y, 0.9, 124.0 - top_y, "#C64E38", a=0.78)
    # Sweeping main catenary suspension cables (drawn smoothly over suspenders)
    pts_top: list[tuple[float, float]] = []
    pts_bot: list[tuple[float, float]] = []
    for k in range(37):
        px = 12.0 + k * (176.0 / 36.0)
        py = _gg_cable_y(px)
        pts_top.append((px, py - 1.8))
        pts_bot.append((px, py + 1.8))
    b.poly(pts_top + list(reversed(pts_bot)), "#DC5A3E")
    # Twin stepped Art Deco International Orange towers (4 tapering setback tiers!)
    for tx in (58, 142):
        for tw, y0, y1 in ((15.0, 124, 152), (12.6, 86, 124), (10.4, 54, 86), (8.2, 31, 54)):
            b.rect(tx - tw * 0.5, y0, tw * 0.68, y1 - y0, "#D95238", rx=0.6)
            b.rect(tx + tw * 0.18, y0, tw * 0.32, y1 - y0, "#9E3326", rx=0.4)
        # Art Deco stepped horizontal cross-portal struts + subtle underside shadows
        for sy, sw in ((46, 11.4), (68, 13.0), (92, 14.6), (118, 16.4)):
            b.rect(tx - sw * 0.5, sy + 3.6, sw, 1.8, "#5A1E1A", a=0.32)
            b.rect(tx - sw * 0.5, sy, sw, 4.0, "#E05A3E", rx=0.6)
        # Summit aviation warning beacon (blinking warm coral-red at Blue Hour)
        b.glow_halo(tx, 29.0, 10.0, "#FF8A68", "#D94430", 0.58)
        b.ellipse(tx, 29.0, 2.2, 2.2, "#FF6E58", is_lit=True)
        b.rect(tx - 0.8, 29.4, 1.6, 2.8, "#8C2C22")
    # Cantilevered International Orange steel-truss road deck
    b.rect(10, 124.0, 180, 6.4, "#B8402C", rx=0.8)
    b.rect(10, 124.0, 180, 1.6, "#EB7858", a=0.72)
    b.rect(10, 129.0, 180, 1.6, "#5C201B", a=0.55)
    # Subtle open steel truss diagonal bracing inside deck band
    for dx in range(14, 182, 12):
        b.beam(dx, 129.4, dx + 6, 125.0, 0.8, "#8E2E22", a=0.65)
        b.beam(dx + 6, 125.0, dx + 12, 129.4, 0.8, "#8E2E22", a=0.65)
    # Golden string-of-pearls roadway lamps & warm Blue-Hour glow across the span
    for lx in range(18, 184, 12):
        b.glow_halo(lx, 122.4, 5.5, "#FFE8A2", "#E88E38", 0.42)
        b.ellipse(lx, 122.6, 1.4, 1.4, "#FFF4C8", is_lit=True)
    return b.to_dict()


def _taj_minaret(b: BuildingCanvas, cx: float, base_y: float, h: float, w_bot: float, shade_side: bool = False) -> None:
    """Graceful tapered Mughal marble minaret with balconies & lotus chhatri cupola."""
    top_y = base_y - h
    w_top = w_bot * 0.68
    c0 = "#F6EFE6" if not shade_side else "#E2D7CD"
    c1 = "#D8CCC4" if not shade_side else "#B8AAA6"
    b.poly([(cx - w_bot * 0.5, base_y), (cx + w_bot * 0.5, base_y), (cx + w_top * 0.5, top_y), (cx - w_top * 0.5, top_y)], grad=lin_grad(cx - w_bot * 0.5, top_y, cx + w_bot * 0.5, base_y, c0, c1))
    # Subtle horizontal marble drum seams & 2 projecting balcony rings
    for bf in (0.34, 0.68):
        by = base_y - h * bf
        bw = w_bot * (1.0 - bf * 0.30) + 3.2
        b.rect(cx - bw * 0.5, by, bw, 2.0, "#EFE6DA", rx=0.6)
        b.rect(cx - bw * 0.48, by + 2.0, bw * 0.96, 1.2, "#8C7876", a=0.32)
    # Top chhatri lantern arcade, mini-dome & gilded finial
    b.rect(cx - w_top * 0.58, top_y - 2.0, w_top * 1.16, 2.0, "#EFE6DA", rx=0.5)
    b.rect(cx - w_top * 0.42, top_y - 7.0, w_top * 0.84, 5.2, "#6E5A5C")
    b.dome(cx, top_y - 7.0, w_top * 0.72, 5.4, "#F8F2EA" if not shade_side else "#E2D6CE", ribs=False)
    b.rect(cx - 0.5, top_y - 15.2, 1.0, 3.2, "#D9B258")


def _taj_marble_dome() -> dict[str, Any]:
    b = BuildingCanvas("taj_marble_dome", "Marble Dome", "landmark", ["urban", "rural"], "IN", "library")
    # Reflecting Charbagh turquoise pool with shimmering pearly marble dome reflection
    b.water_pool(100, 165, 80, 9.0, "#509FB2")
    b.ellipse(100, 164.0, 18, 4.2, "#FFF4E4", a=0.28)
    for rx, rw in ((64, 14), (88, 24), (120, 12)):
        b.rect(rx, 162.8, rw, 1.3, "#FFE6A4", a=0.38, rx=0.6, is_lit=True)
    # Tiered raised Makrana marble terrace plinth w/ carved blind-arcade niches
    b.rect(18, 144, 164, 14, "#EFE6DC", rx=1.2)
    b.rect(18, 144, 164, 2.2, "#FFFBF4")
    b.rect(18, 155, 164, 3.0, "#C4B4A8")
    for nx in range(26, 174, 12):
        b.arch(nx, 148.2, 6.2, 6.8, "#C8B8AE", a=0.62)
    # Rear outer perspective pair of tapered marble minarets (drawn behind front corners)
    _taj_minaret(b, 47, 144, 58, 6.0, shade_side=True)
    _taj_minaret(b, 153, 144, 58, 6.0, shade_side=True)
    # Flanking domed rooftop chhatri pavilions
    for cx in (69, 131):
        b.rect(cx - 6.8, 86, 13.6, 8.0, "#F0E8DE")
        b.rect(cx - 4.4, 87.6, 3.2, 5.4, "#6B5658")
        b.rect(cx + 1.2, 87.6, 3.2, 5.4, "#6B5658")
        b.rect(cx - 7.8, 84.4, 15.6, 2.0, "#DCD0C4", rx=0.5)
        b.dome(cx, 84.4, 7.6, 8.6, "#FAF4EC", ribs=False)
        b.rect(cx - 0.6, 72.2, 1.2, 4.0, "#D9B258")
    # Iconic bulbous Makrana marble lotus-neck main dome & crescent gilded brass finial
    b.rect(81, 82, 38, 12, "#F2EAE0")
    b.path(
        "M79,82C71,62,80,44,100,32C120,44,129,62,121,82Z",
        grad=lin_grad(75, 32, 125, 82, "#FFFFFF", "#D8C9C4"),
    )
    # Soft luminous crescent gouache highlight & cool rose-lavender rim shadow
    b.ellipse(91, 61, 5.2, 14.5, "#FFFFFF", a=0.22)
    b.ellipse(111, 62, 4.8, 14.0, "#B8A6AC", a=0.14)
    # Gilded brass kalasha finial spire
    b.rect(99.0, 17.6, 2.0, 15.0, "#D9B258")
    b.ellipse(100.0, 26.2, 2.4, 2.0, "#E8C66E")
    b.ellipse(100.0, 21.8, 1.8, 1.6, "#E8C66E")
    # Chamfered symmetric Makrana marble mausoleum facade
    b.rect(56, 94, 88, 50, grad=lin_grad(56, 94, 144, 144, "#FAF4EC", "#DDD0C6"))
    # Cool shaded chamfered left/right corner wings
    b.rect(56, 94, 7.5, 50, "#E6DAD2")
    b.rect(136.5, 94, 7.5, 50, "#C9BAB4")
    # Tall central projecting pishtaq rectangular gateway frame + inlaid calligraphy border
    b.rect(80, 84, 40, 60, "#FFFBF4")
    b.rect(82, 86, 36, 58, "#EFE4DA")
    b.rect(82.4, 86.4, 35.2, 1.6, "#8E7A74", a=0.65)
    b.rect(82.4, 86.4, 1.6, 57.6, "#8E7A74", a=0.65)
    b.rect(116.0, 86.4, 1.6, 57.6, "#8E7A74", a=0.65)
    # Twin slender guldasta pinnacle spires framing the central pishtaq
    for gx in (80.0, 120.0):
        b.rect(gx - 1.2, 74, 2.4, 70, "#F6EFE6")
        b.ellipse(gx, 72.4, 2.0, 2.4, "#F2EAE0")
        b.rect(gx - 0.5, 68.0, 1.0, 3.0, "#D9B258")
    # Deep recessed pointed Mughal iwan vault glowing warmly with oil-lamp radiance at Blue Hour
    b.arch(87, 96, 26, 48, "#7D666A")
    b.arch(90, 100, 20, 44, grad=lin_grad(90, 100, 90, 144, "#4C3A42", "#745A5A"))
    b.glow_halo(100, 126, 20, "#FFE6A4", "#E88E38", 0.44)
    b.arch(94, 118, 12, 26, grad=lin_grad(94, 118, 94, 144, "#FFF0B8", "#D98A3E"), a=0.72, is_lit=True)
    # Inner arched doorway mullions visible softly in Blue Hour
    for is_l in (False, True):
        b.rect(99.5, 118.4, 1.0, 25.6, "#4C3A3C", a=0.68, is_lit=is_l)
    # Flanking stacked pairs of arched side-bay niches
    for wx in (64.5, 123.5):
        for wy, wh in ((100, 17), (123, 19)):
            b.arch(wx, wy, 12, wh, "#8E7878")
            b.arch(wx + 1.8, wy + 2.0, 8.4, wh - 2.0, "#5C484C")
            b.arch(wx + 2.4, wy + 3.0, 7.2, wh - 3.6, "#FFD888", a=0.45, is_lit=True)
    # Foreground outer pair of tapered marble minarets framing the terrace
    _taj_minaret(b, 27, 152, 72, 7.6, shade_side=False)
    _taj_minaret(b, 173, 152, 72, 7.6, shade_side=True)
    # Slender dark-emerald Mughal cypress trees anchored into stone garden planters
    for tx in (39, 161):
        b.ellipse(tx, 167.2, 6.2, 2.0, "#3C463B", a=0.65)
        b.rect(tx - 1.2, 156, 2.4, 11.4, "#3A2D26")
        b.path(f"M{tx:.1f},128.0Q{tx - 6.6:.1f},146.0,{tx - 4.2:.1f},158.0L{tx + 4.2:.1f},158.0Q{tx + 6.6:.1f},146.0,{tx:.1f},128.0Z", "#2E523A")
        b.path(f"M{tx:.1f},130.0Q{tx - 4.2:.1f},145.0,{tx - 2.6:.1f},156.0L{tx + 0.6:.1f},156.0Q{tx + 0.4:.1f},145.0,{tx:.1f},130.0Z", "#4D7C52", a=0.72)
    return b.to_dict()
