"""#002 NYC · Manhattan · Midtown — v6.1 Master-Craft Lineless Gouache Scene.

Museum-grade New Yorker Cover x Monument Valley x Studio Ghibli editorial craft:
  - Volumetric sky strata: Manhattanhenge sunset shaft, peach/lavender cumulus banks,
    high-altitude cirrus streaks & soaring city birds
  - 3-plane Midtown skyline: Billionaires' Row slender glass needles, stepped Art-Deco limestone
    & glass towers, rooftop water tanks, sunset west bevels & amber/cyan lit office grids
  - Star landmarks (all safely inside frame w/ crisp sky breathing room!):
    * Empire State Building (Art-Deco setbacks, pilasters, illuminated crown, mast & ruby beacon)
    * Chrysler Building (true flat-tiered semi-circular stainless Art-Deco arch vaults w/ sunburst
      lancet windows & gleaming needle spire — zero swirl blob!)
    * Rockefeller-inspired stepped limestone tower
  - Dense canyon walls: Beaux-Arts limestone corner tower with weathered ashlar blocks, vertical
    Broadway blade sign, glowing marquee canopy & poster vitrines, terracotta brick mid-rise with
    weathered brick courses, fire escape & cedar water tank, teal mid-century glass curtain wall,
    and corner diner w/ backlit pendant counter stools & scalloped forest-green awning
  - Iconic street life: green-globe NYC Subway entrance w/ iron stairwell pickets, cruising yellow
    NYC taxi cab (drawn cleanly ABOVE asphalt!) w/ headlight cone, checkerboard strip & rims,
    rising ConEd steam puffs, double-globe Manhattan streetlamps w/ bokeh, vendor umbrella cart,
    sculpted botanical Bryant Park honey-locust trees & boxwood planters
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _semi_arch_path(cx: float, base_y: float, rx: float, h: float) -> str:
    """Crisp flat-bottomed semi-elliptical Art-Deco arch vault path."""
    return (
        f"M{_r(cx - rx)},{_r(base_y)}"
        f"C{_r(cx - rx)},{_r(base_y - h * 0.72)},{_r(cx - rx * 0.48)},{_r(base_y - h)},{_r(cx)},{_r(base_y - h)}"
        f"C{_r(cx + rx * 0.48)},{_r(base_y - h)},{_r(cx + rx)},{_r(base_y - h * 0.72)},{_r(cx + rx)},{_r(base_y)}Z"
    )


def _draw_sky_and_atmosphere(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 92, PLACE_VB_W, 136, grad=lin_grad(0, 92, 0, 224, "#F8B28E", "#FCE0B8", 0.0, 0.54))
    c.ellipse("sky_haze", 304, 158, 290, 94, grad=rad_grad(304, 158, 290, "#FFEAC2", "#EC9480", 0.40, 0.0))
    c.poly("sky_haze", [(214, 0), (376, 0), (546, 232), (272, 232)], grad=lin_grad(280, 0, 420, 232, "#FFE6B6", "#FFE6B6", 0.16, 0.0))
    c.cirrus_streak(182, 26, 156, 5.2, "#FDE4C8", 0.28)
    c.cirrus_streak(584, 22, 184, 5.0, "#FCDCC0", 0.26)
    c.cirrus_streak(824, 34, 134, 4.4, "#F8D2B8", 0.22)
    c.cumulus_bank(152, 66, 220, 34, "#B69EC2", "#D6B2C4", "#FEE0B8", a=0.56, seed=3)
    c.cumulus_bank(470, 50, 260, 36, "#AC96BE", "#CEACC2", "#FCD6AE", a=0.52, seed=7)
    c.cumulus_bank(784, 72, 234, 32, "#B49CC0", "#D4B2C2", "#FAD0AA", a=0.48, seed=11)
    for gx, gy, gs in [(386, 54, 0.85), (402, 46, 0.70), (612, 64, 0.76), (738, 52, 0.65), (254, 44, 0.62)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy}Q{gx - 3 * gs},{gy - 3.5 * gs},{gx},{gy - 0.5 * gs}"
            f"Q{gx + 3 * gs},{gy - 3.5 * gs},{gx + 6 * gs},{gy}"
            f"Q{gx + 2.5 * gs},{gy - 1.8 * gs},{gx},{gy + 1.1 * gs}"
            f"Q{gx - 2.5 * gs},{gy - 1.8 * gs},{gx - 6 * gs},{gy}Z",
            fill="#4F445C",
            a=0.54,
        )


def _draw_far_skyline(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    plane1 = [
        (0, 42, 118), (40, 38, 148), (78, 36, 126), (114, 44, 158), (156, 36, 134),
        (194, 42, 142), (236, 15, 186), (256, 36, 128), (350, 40, 152), (390, 34, 132),
        (424, 14, 182), (442, 38, 144), (546, 40, 156), (586, 38, 136), (722, 40, 152),
        (762, 36, 128), (800, 42, 162), (842, 38, 140), (882, 44, 154), (924, 40, 132),
    ]
    for tx, tw, th in plane1:
        c.rect("far_horizon", tx, gy - th, tw + 1.5, th, grad=lin_grad(tx, gy - th, tx + tw, gy, "#74739A", "#4C4A70"), a=0.72)
        if tw <= 18:
            c.rect("far_horizon", tx, gy - th, 2.0, th, "#FDE0BA", a=0.45)
            # Slender Billionaires' Row needle spire & tiny ruby beacon!
            c.rect("far_horizon", tx + tw * 0.5 - 0.8, gy - th - 14, 1.6, 14, "#DCE4F0")
            c.ellipse("far_horizon", tx + tw * 0.5, gy - th - 14.5, 1.5, 1.5, "#FF584A")
            c.glow_halo(tx + tw * 0.5, gy - th - 14.5, 8, "#FF7868", "#FF3024", 0.85)
        # Subtle glass spandrel bands + delicate distant twilight window shimmer
        for wy in range(int(gy - th + 14), int(gy - 18), 14):
            c.rect("far_horizon", tx + 4, wy, tw - 8, 1.4, "#9298BE", a=0.22)
            if tw > 24 and (wy // 14 + int(tx)) % 4 == 0:
                c.rect("lit_night", tx + 6, wy + 3.0, tw - 12, 1.6, "#FFE0A4" if (int(tx) % 2 == 0) else "#9ED4EE", a=0.34)

    plane2 = [
        (142, 36, 124, True), (184, 42, 144, False), (230, 34, 116, True),
        (348, 38, 134, False), (392, 36, 118, True), (434, 34, 146, False),
        (542, 40, 126, True), (586, 38, 142, False), (718, 42, 130, True),
        (766, 38, 118, False),
    ]
    for idx, (tx, tw, th, stepped) in enumerate(plane2):
        c.rect("far_horizon", tx, gy - th, tw, th, grad=lin_grad(tx, gy - th, tx + tw, gy, "#50537C", "#323456"))
        c.rect("far_horizon", tx, gy - th, 2.4, th, "#F8C290", a=0.48)
        if stepped:
            c.rect("far_horizon", tx + 5, gy - th - 10, tw - 10, 11, "#484B74")
            c.rect("far_horizon", tx + 5, gy - th - 10, 2.0, 11, "#F6BE8E", a=0.40)
            c.rect("far_horizon", tx + 9, gy - th - 16, tw - 18, 7, "#545580")
        if idx in (2, 6, 9):
            c.rect("far_horizon", tx + tw * 0.52, gy - th - 7, 5.5, 5.5, "#6E5854")
            c.poly("far_horizon", [(tx + tw * 0.52 - 1, gy - th - 7), (tx + tw * 0.52 + 2.75, gy - th - 11), (tx + tw * 0.52 + 6.5, gy - th - 7)], "#4A4352")
        rows = int((th - 24) // 10)
        for r in range(rows):
            if (r + idx) % 3 == 0:
                continue
            wy = gy - th + 10 + r * 10
            if idx % 3 == 0:
                c.rect("lit_night", tx + 5, wy, tw - 10, 2.4, "#FFE0A0", a=0.70)
            elif idx % 3 == 1:
                c.rect("lit_night", tx + 5, wy, tw - 10, 2.2, "#9AD2EC", a=0.44)
            else:
                for col in range(max(1, int((tw - 10) // 6.5))):
                    if (r + col + idx) % 3 == 1:
                        continue
                    wcol = "#FFD88E" if (r + col) % 4 != 0 else "#9ED4EE"
                    c.rect("lit_night", tx + 5 + col * 6.5, wy, 3.8, 2.9, wcol, a=0.80)

    c.rect("far_horizon", 0, gy - 96, PLACE_VB_W, 96, grad=lin_grad(0, gy - 96, 0, gy, "#F2BA94", "#F2BA94", 0.0, 0.24))


def _draw_midtown_landmarks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. EMPIRE STATE BUILDING (safely inside frame: spire top at y=22, 22px sky headroom!)
    esb = 298.0
    tiers = [(64, 92), (48, 124), (34, 152), (24, 168), (16, 180), (10, 188)]
    for tw, th in tiers:
        c.rect("mid_landmark", esb - tw * 0.5, gy - th, tw, th, "#3B365A")
        c.rect("mid_landmark", esb - tw * 0.5, gy - th, tw * 0.36, th, "#6C5B84")
        c.rect("mid_landmark", esb - tw * 0.5, gy - th, 2.4, th, "#FCD4AA", a=0.60)
    for dx in (-13, -5, 5, 13):
        c.rect("mid_landmark", esb + dx - 1.0, gy - 150, 2.0, 136, "#C8BCE0", a=0.34)
    c.glow_halo(esb, gy - 178, 34, "#FFE49E", "#F09E4E", 0.80)
    c.rect("mid_landmark", esb - 2.0, gy - 200, 4.0, 14, "#E8DEC8")
    c.rect("mid_landmark", esb - 1.0, gy - 210, 2.0, 12, "#F8ECDA")
    c.ellipse("mid_landmark", esb, gy - 211, 2.5, 2.5, "#FF584A")
    c.glow_halo(esb, gy - 211, 14, "#FF7868", "#FF3024", 0.92)
    for r in range(12):
        wy = gy - 146 + r * 10.5
        for dx in (-14, -6, 2, 10):
            if (r * 3 + dx) % 5 == 0:
                continue
            c.rect("lit_night", esb + dx, wy, 3.6, 3.0, "#FFE09E", a=0.84)

    # 2. ROCKEFELLER-STYLE STEPPED LIMESTONE SLAB (x=496)
    rk = 496.0
    c.rect("mid_landmark", rk - 28, gy - 144, 56, 144, grad=lin_grad(rk - 28, gy - 144, rk + 28, gy, "#8E8490", "#544E68"))
    c.rect("mid_landmark", rk - 20, gy - 162, 40, 20, "#7C7484")
    c.rect("mid_landmark", rk - 12, gy - 172, 24, 12, "#928A98")
    c.rect("mid_landmark", rk - 28, gy - 144, 2.6, 144, "#FAD4AA", a=0.52)
    for dx in (-20, -10, 0, 10, 20):
        c.rect("mid_landmark", rk + dx - 0.8, gy - 140, 1.6, 124, "#463E52", a=0.45)
    for r in range(11):
        wy = gy - 136 + r * 11.0
        if r % 3 == 1:
            continue
        c.rect("lit_night", rk - 22, wy, 44, 2.6, "#FFE2A2", a=0.72)

    # 3. CHRYSLER BUILDING — true crisp flat-tiered semi-circular stainless Art-Deco arch vaults!
    ch = 672.0
    c.rect("mid_landmark", ch - 24, gy - 130, 48, 130, "#3E3A5E")
    c.rect("mid_landmark", ch - 24, gy - 130, 16, 130, "#6E6890")
    c.rect("mid_landmark", ch - 24, gy - 130, 2.4, 130, "#FDE0B8", a=0.60)
    c.rect("mid_landmark", ch - 20, gy - 142, 40, 13, "#565278")
    # 4 crisp terraced semi-circular Art-Deco arches (flat horizontal ledge per tier!)
    arches = [
        (gy - 142, 21.0, 16.0, 5),
        (gy - 154, 16.5, 13.0, 5),
        (gy - 165, 12.2, 10.5, 3),
        (gy - 174, 8.2, 8.2, 3),
    ]
    for base_y, rx, ah, nw in arches:
        c.rect("mid_landmark", ch - rx - 0.5, base_y - 1.2, rx * 2 + 1.0, 2.0, "#464C64")  # dark ledge shadow
        c.path("mid_landmark", _semi_arch_path(ch, base_y, rx, ah), grad=lin_grad(ch - rx, base_y - ah, ch + rx, base_y, "#F4F2EC", "#9EA8BA"))
        # Crisp radiating triangular sunburst lancet windows!
        for k in range(nw):
            frac = 0.5 if nw == 1 else k / (nw - 1)
            wx = ch - rx * 0.62 + frac * (rx * 1.24)
            wh = ah * 0.48
            c.poly("mid_landmark", [(wx - 1.7, base_y - 2.0), (wx, base_y - 2.0 - wh), (wx + 1.7, base_y - 2.0)], "#343E52")
            c.poly("lit_night", [(wx - 1.3, base_y - 2.3), (wx, base_y - 2.4 - wh * 0.85), (wx + 1.3, base_y - 2.3)], "#FFF2B8")
    # Gleaming Chrysler stainless needle spire
    c.poly("mid_landmark", [(ch - 2.8, gy - 181), (ch, gy - 216), (ch + 2.8, gy - 181)], "#ECEEF4")
    c.glow_halo(ch, gy - 166, 26, "#FFE8A8", "#8AB2D8", 0.50)
    for r in range(10):
        wy = gy - 122 + r * 10.8
        for dx in (-14, -6, 2, 10):
            if (r + dx) % 4 == 0:
                continue
            c.rect("lit_night", ch + dx, wy, 3.6, 3.0, "#FFE0A0", a=0.80)


def _draw_fire_escape_midtown(c: PlaceSceneCanvas, x: float, top_y: float, floors: int, w: float, step_h: float) -> None:
    iron = "#2A2430"
    for f in range(floors):
        fy = top_y + f * step_h
        c.rect("mid_architecture", x + 2, fy + 2.5, w, 3.8, "#3B1E22", a=0.30)
        c.rect("mid_architecture", x, fy, w, 2.6, iron)
        c.rect("mid_architecture", x, fy - 6.5, w, 1.4, iron)
        px = x + 3
        while px < x + w - 2:
            c.rect("mid_architecture", px, fy - 6.5, 1.1, 6.8, iron)
            px += 6.0
        if f < floors - 1:
            if f % 2 == 0:
                c.beam("mid_architecture", x + w - 6, fy + 2, x + 8, fy + step_h - 3, 1.5, iron)
            else:
                c.beam("mid_architecture", x + 8, fy + 2, x + w - 6, fy + step_h - 3, 1.5, iron)


def _draw_canyon_architecture(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== LEFT: BEAUX-ARTS LIMESTONE + GRAND BROADWAY THEATER =====
    c.rect("mid_architecture", -4, gy - 128, 154, 128, grad=lin_grad(0, gy - 128, 150, gy, "#C9B8A4", "#8A7872"))
    c.cornice_dentils("mid_architecture", -4, gy - 136, 158, 8.5, "#786868", "#EADAC6", "#3E323C")
    for r_i in range(14):
        by = gy - 126 + r_i * 8.6
        for k_i in range(6):
            bx = ((r_i * 37 + k_i * 41) % 136) + 2
            c.rect("mid_architecture", bx, by, 16, 3.4, "#E2D2BE" if (r_i + k_i) % 2 == 0 else "#98867C", a=0.30)
    for r in range(3):
        for col in range(4):
            wx = 12 + col * 34
            wy = gy - 116 + r * 28
            c.rect("mid_architecture", wx - 1.2, wy - 1.8, 22.4, 21.6, "#7A6A66")
            c.rect("mid_architecture", wx, wy, 20, 19, "#2E2B3B", rx=1.2)
            if (r + col) % 3 != 1:
                c.rect("lit_night", wx + 1.5, wy + 1.5, 17, 16, "#FFDC94", rx=0.8, a=0.88)
                c.rect("lit_night", wx + 1.0, wy + 9.2, 18, 1.3, "#3D2E30", a=0.90)
                c.rect("lit_night", wx + 9.5, wy + 1.0, 1.2, 17, "#3D2E30", a=0.88)
            else:
                c.poly("mid_architecture", [(wx + 2, wy + 15), (wx + 12, wy + 3), (wx + 16, wy + 3), (wx + 6, wy + 15)], "#A8C6DC", a=0.24)
            c.rect("mid_architecture", wx - 1.8, wy + 18.8, 23.6, 2.6, "#DFCCB6")

    # Vertical BROADWAY theater blade sign
    c.rect("near_street", 136, gy - 116, 16, 72, "#46222C", rx=2.0)
    c.rect("lit_night", 139, gy - 112, 10, 64, "#F8C864", rx=1.5, a=0.90)
    for by in range(int(gy - 108), int(gy - 48), 9):
        c.rect("lit_night", 141.5, by, 5.0, 3.2, "#5E2A26", rx=0.8, a=0.85)
    c.glow_halo(144, gy - 80, 32, "#FFD878", "#E06842", 0.54)

    # Grand Broadway Theater marquee canopy + glowing bulbs + poster vitrines
    c.rect("near_street", 10, gy - 44, 134, 16, "#4A222C", rx=2.5)
    c.rect("near_street", 16, gy - 40, 122, 8.5, "#F8ECCE", rx=1.2)
    c.rect("lit_night", 16, gy - 40, 122, 8.5, "#FFF4C8", rx=1.2, a=0.94)
    for gx, gw in [(24, 10), (38, 14), (56, 8), (68, 18), (92, 12), (108, 16)]:
        c.rect("near_street", gx, gy - 37.8, gw, 4.2, "#7C2D36", rx=0.8)
    for bx in range(14, 142, 8):
        c.ellipse("lit_night", bx, gy - 29.5, 1.5, 1.5, "#FFE280")
        c.ellipse("lit_night", bx, gy - 42.5, 1.5, 1.5, "#FFE280")
    c.glow_halo(77, gy - 36, 44, "#FFE092", "#E8823A", 0.52)
    for vx in (20, 48, 106):
        c.rect("near_street", vx, gy - 24, 18, 22, "#2C242C", rx=1.0)
        c.rect("lit_night", vx + 2, gy - 22, 14, 18, "#E88C68" if vx == 48 else "#5892B0", rx=0.8, a=0.88)
        c.ellipse("lit_night", vx + 9, gy - 14, 3.8, 3.8, "#F8E8CE", a=0.72)

    # Neighboring weathered terracotta brick mid-rise (x=150..216) + fire escape + water tank!
    c.rect("mid_architecture", 150, gy - 104, 66, 104, grad=lin_grad(150, gy - 104, 216, gy, "#B6644E", "#7E3F38"))
    for r_i in range(11):
        ry_b = gy - 100 + r_i * 8.6
        for k_i in range(4):
            bx_b = 154 + ((r_i * 23 + k_i * 19) % 52)
            c.rect("mid_architecture", bx_b, ry_b, 8.0, 2.4, "#CA7860" if (r_i + k_i) % 2 == 0 else "#86423A", a=0.40)
    c.cornice_dentils("mid_architecture", 148, gy - 110, 70, 6.5, "#683430", "#DA9276", "#381E22")
    # Mini rooftop cedar water tank
    c.beam("mid_architecture", 184, gy - 110, 186, gy - 120, 1.4, "#3A3138")
    c.beam("mid_architecture", 198, gy - 110, 196, gy - 120, 1.4, "#3A3138")
    c.rect("mid_architecture", 184, gy - 134, 14, 14, grad=lin_grad(184, gy - 134, 198, gy - 134, "#C29268", "#6F4B36"))
    c.poly("mid_architecture", [(182, gy - 134), (191, gy - 143), (200, gy - 134)], "#4E4550")
    c.cirrus_streak(168, gy - 122, 14, 3.2, "#F6EAE0", 0.42)  # rooftop vent steam wisp
    for r in range(3):
        for col in range(2):
            wx = 160 + col * 26
            wy = gy - 94 + r * 28
            c.rect("mid_architecture", wx, wy, 16, 18, "#2C2838", rx=1.0)
            if (r + col) % 2 == 0:
                c.rect("lit_night", wx + 1.4, wy + 1.4, 13.2, 15.2, "#FFDC94", rx=0.8, a=0.86)
                c.rect("lit_night", wx + 1.0, wy + 9.0, 14.0, 1.2, "#3C2E30", a=0.88)
            c.rect("mid_architecture", wx - 1.2, wy + 17.8, 18.4, 2.2, "#D2BFA6")
    _draw_fire_escape_midtown(c, 156, gy - 76, 3, 28, 28)

    # ===== RIGHT: MID-CENTURY TEAL GLASS TOWER + CORNER DINER =====
    c.rect("mid_architecture", 764, gy - 148, 92, 148, grad=lin_grad(764, gy - 148, 856, gy, "#46708A", "#2C485E"))
    for mx in range(772, 856, 12):
        c.rect("mid_architecture", mx, gy - 148, 1.4, 148, "#263C4E", a=0.72)
    for r_i in range(10):
        wy = gy - 140 + r_i * 13
        c.rect("mid_architecture", 764, wy, 92, 2.2, "#243848")
        if r_i % 3 != 1:
            c.rect("lit_night", 768, wy + 3.2, 84, 6.2, "#9CD8F2" if r_i % 2 == 0 else "#FFE0A0", a=0.58)
    c.poly("mid_architecture", [(766, gy - 68), (824, gy - 146), (848, gy - 146), (788, gy - 68)], "#D8F0FA", a=0.14)

    c.rect("mid_architecture", 854, gy - 114, 112, 114, grad=lin_grad(854, gy - 114, 964, gy, "#C99870", "#8F644A"))
    c.cornice_dentils("mid_architecture", 852, gy - 120, 114, 6.5, "#6C4A3A", "#E6C098", "#3A2622")
    for r_i in range(10):
        by = gy - 110 + r_i * 9.8
        for k_i in range(4):
            bx = 858 + ((r_i * 31 + k_i * 23) % 92)
            c.rect("mid_architecture", bx, by, 14, 3.2, "#DBAE84" if (r_i + k_i) % 2 == 0 else "#9A6E52", a=0.32)
    for r in range(2):
        for col in range(3):
            wx = 868 + col * 30
            wy = gy - 102 + r * 28
            c.rect("mid_architecture", wx, wy, 18, 19, "#2E2B3B", rx=1.2)
            if (r + col) % 2 == 0:
                c.rect("lit_night", wx + 1.5, wy + 1.5, 15, 16, "#FFE09E", rx=0.8, a=0.88)
                c.rect("lit_night", wx + 1.0, wy + 9.2, 16, 1.2, "#3D2E30", a=0.90)
            c.rect("mid_architecture", wx - 1.5, wy + 18.8, 21, 2.4, "#D6C4AE")

    # Vintage neon-warm corner diner blade sign
    c.rect("mid_architecture", 848, gy - 72, 10, 26, "#2E5448", rx=1.4)
    c.rect("lit_night", 850, gy - 69, 6, 20, "#FFE28C", rx=0.8, a=0.90)


def _draw_mid_water_reflections(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("mid_water", 0, gy - 2, PLACE_VB_W, 10, grad=lin_grad(0, gy - 2, 0, gy + 8, "#4A4E6E", "#2C2942", 0.55, 0.0))
    for gx, gw in [(78, 86), (300, 62), (496, 56), (672, 68), (898, 72)]:
        c.wave_glint("mid_water", gx, gy + 2.5, gw, 1.8, "#FFE2A6", 0.24)


def _draw_sidewalk_and_street(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Rain-kissed charcoal-slate Midtown granite boulevard
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#343048", "#181524"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 15.0, grad=lin_grad(0, gy, 0, gy + 15, "#8E848A", "#68606E"))
    c.rect("ground_surface", 0, gy + 14.5, PLACE_VB_W, 2.2, "#C8C2CC", a=0.58)
    c.rect("ground_surface", 0, gy + 16.7, PLACE_VB_W, 2.5, "#161220", a=0.52)
    # Perspectival white painted crosswalk zebra bars
    for idx in range(5):
        cy = gy + 24.0 + idx * 12.2
        c.poly("ground_surface", [(466, cy), (534, cy), (538, cy + 5.8), (462, cy + 5.8)], "#EAE6DA", a=0.72)
    # Gleaming dual steel lane highlights & stone curb joints
    c.rect("ground_surface", 0, gy + 58, PLACE_VB_W, 1.6, "#C4D0E4", a=0.32)
    c.rect("ground_surface", 0, gy + 66, PLACE_VB_W, 1.6, "#C4D0E4", a=0.22)
    for cx in range(18, 954, 48):
        c.rect("ground_surface", cx, gy + 1, 1.2, 13.5, "#5A5462", a=0.42)
    for i in range(52):
        fx = (i * 53 + 29) % 948 + 6
        fy = gy + 22 + ((i * 19 + 11) % 62)
        c.ellipse("ground_surface", fx, fy, 2.0 + (i % 3) * 0.8, 0.8, "#B8C4DC" if i % 2 == 0 else "#100E18", a=0.22)
    # Manhole cover accent
    c.ellipse("ground_surface", 344, gy + 44, 14, 4.2, "#4B485A")
    c.ellipse("ground_surface", 344, gy + 44, 10, 2.8, "#343242")

    # Sidewalk storefronts & props drawn cleanly ON TOP of ground_surface!
    # Diner storefront (right)
    c.rect("near_street", 854, gy - 42, 108, 42, "#243832")
    c.rect("near_street", 862, gy - 33, 62, 24, "#3A4E48", rx=2.0)
    c.rect("lit_night", 864, gy - 31, 58, 20, "#FFE09E", rx=1.4, a=0.92)
    for plx in (878, 894, 910):
        c.rect("lit_night", plx - 0.5, gy - 31, 1.0, 8, "#3B2822", a=0.85)
        c.ellipse("lit_night", plx, gy - 23, 3.0, 1.8, "#6E3A26", a=0.88)
        c.ellipse("lit_night", plx, gy - 21.5, 1.7, 1.2, "#FFF8DE", a=0.96)
    c.rect("lit_night", 864, gy - 15, 58, 4.0, "#5C3A28", a=0.88)
    for stx in (874, 888, 904):
        c.rect("lit_night", stx - 2.2, gy - 19, 4.4, 2.2, "#4A2C22", a=0.88)
    c.rect("lit_night", 892, gy - 31, 1.4, 20, "#3E2C26", a=0.80)
    c.scalloped_awning("near_street", 850, gy - 44, 114, 8.0, 7, "#2E6A4E", "#F6ECDA")

    # Green-Globe NYC Subway Entrance (x=540..592)
    sx = 566.0
    c.rect("ground_surface", sx - 28, gy - 12, 56, 20, "#1E543E", rx=1.2)
    c.rect("ground_surface", sx - 24, gy - 8, 48, 12, "#123426")
    for px in range(int(sx - 22), int(sx + 24), 6):
        c.rect("ground_surface", px, gy - 12, 1.2, 12, "#2A6B50")
    for px in (sx - 27, sx + 23):
        c.rect("ground_surface", px, gy - 34, 3.8, 34, "#1A4834")
        c.ellipse("ground_surface", px + 1.9, gy - 37.5, 5.2, 5.2, "#5CE094")
        c.glow_halo(px + 1.9, gy - 37.5, 19, "#88F6B8", "#2EC874", 0.86)
        c.ellipse("lit_night", px + 1.9, gy - 36, 4.0, 2.2, "#FFFFFF", a=0.72)

    # Blue & Gold NYC Street Vendor Cart Umbrella (x=236)
    vx = 236.0
    c.rect("ground_surface", vx - 13, gy - 11, 26, 13, "#9BA4AE", rx=1.2)
    c.rect("ground_surface", vx - 1, gy - 30, 2.0, 20, "#38343E")
    c.poly("ground_surface", [(vx - 19, gy - 26), (vx, gy - 35), (vx + 19, gy - 26)], "#2B5E9E")
    c.poly("ground_surface", [(vx - 6, gy - 26), (vx, gy - 35), (vx + 6, gy - 26)], "#F6C428")

    # Rising ConEd Orange-and-White Steam Pipe (x=416)
    cx = 416.0
    c.rect("ground_surface", cx - 2.6, gy - 18, 5.2, 22, "#E87A3E", rx=0.8)
    c.rect("ground_surface", cx - 2.6, gy - 12, 5.2, 3.2, "#F6F0E8")
    for ox, oy, w, h, al in [(2, -26, 22, 9, 0.56), (-4, -38, 30, 12, 0.42), (6, -54, 38, 14, 0.28), (-2, -70, 44, 15, 0.16)]:
        c.cirrus_streak(cx + ox, gy + oy, w, h, "#FAF2E8", al)

    # Two sculpted botanical Bryant Park honey-locust trees flanking Midtown canyon!
    c.botanical_tree(214, gy, 76, 26, 20, "#3A4E36", "#5D804B", "#94B66A", "#CED884", seed=21, bounce_glow=True, layer="ground_surface")
    c.botanical_tree(732, gy, 78, 25, 20, "#5C3A24", "#B26A32", "#E8AA50", "#FBE08C", seed=27, bounce_glow=True, layer="ground_surface")

    # Tall Dark-Iron Double-Globe Manhattan Streetlamps
    for lx in (188, 372, 622, 826):
        c.rect("near_street", lx - 2.0, gy - 72, 4.0, 74, "#24222E")
        c.rect("near_street", lx - 12, gy - 68, 24, 2.6, "#24222E")
        for gx in (lx - 11, lx + 11):
            c.ellipse("near_street", gx, gy - 71.5, 3.8, 3.8, "#FFF6D8")
            c.glow_halo(gx, gy - 71.5, 22, "#FFE69C", "#E89238", 0.78)
        c.poly("lit_night", [(lx - 14, gy - 68), (lx + 14, gy - 68), (lx + 46, gy + 24), (lx - 46, gy + 24)], grad=lin_grad(lx, gy - 68, lx, gy + 24, "#FFE096", "#FFE096", 0.20, 0.0))
        c.ellipse("lit_night", lx, gy + 24, 52, 12, grad=rad_grad(lx, gy + 24, 52, "#FFDC8C", "#E88E38", 0.34, 0.0))
        for bx, by, br in [(lx - 8, gy - 44, 1.3), (lx + 10, gy - 30, 1.1), (lx - 4, gy - 14, 1.2)]:
            c.ellipse("lit_night", bx, by, br, br, "#FFF4CE", a=0.50)

    # Boxwood street planters
    for px in (154.0, 686.0):
        c.rect("ground_surface", px - 12, gy - 9, 24, 10, "#46424E", rx=1.2)
        c.path("ground_surface", f"M{px - 11},{gy - 9}Q{px - 6},{gy - 22},{px},{gy - 18}Q{px + 7},{gy - 23},{px + 12},{gy - 9}Z", fill="#4E7848")

    # Vintage glowing sidewalk brass stanchion bollards outside Broadway Theater
    for bx in (26, 66, 102, 138):
        c.rect("near_street", bx, gy - 11, 2.6, 12, "#C89B54", rx=0.8)
        c.ellipse("near_street", bx + 1.3, gy - 11.2, 2.0, 1.2, "#E8C678")
    # Classic street-side cast-iron trash bin near subway entrance
    c.rect("ground_surface", 602, gy - 13, 10, 14, "#2A3634", rx=1.4)
    c.rect("ground_surface", 601, gy - 14.5, 12, 2.4, "#3E4C4A", rx=0.8)
    # CRUSING YELLOW NYC TAXI CAB (clean lane, clear of sidewalk Tuxedo Cat!)
    tx, ty = 668.0, gy + 26.0
    c.poly("lit_night", [(tx + 74, ty + 8), (tx + 172, ty - 6), (tx + 172, ty + 28), (tx + 74, ty + 18)], grad=lin_grad(tx + 74, ty + 12, tx + 172, ty + 12, "#FFEFA8", "#FFEFA8", 0.62, 0.0))
    c.ellipse("ground_surface", tx + 38, ty + 22, 42, 6.0, "#0A0812", a=0.72)
    c.rect("ground_surface", tx, ty + 2, 74, 17, "#F6C428", rx=5.5)
    c.poly("ground_surface", [(tx + 12, ty + 4), (tx + 22, ty - 10), (tx + 52, ty - 10), (tx + 60, ty + 4)], "#F6C428")
    c.rect("ground_surface", tx + 22, ty - 7.5, 13, 8.2, "#3E4658")
    c.rect("ground_surface", tx + 38, ty - 7.5, 13, 8.2, "#3E4658")
    c.rect("ground_surface", tx + 31, ty - 14.5, 11, 4.6, "#FFF0BE", rx=1.4)
    c.glow_halo(tx + 36.5, ty - 12.2, 10, "#FFF2BE", "#E8B038", 0.65)
    for k in range(5):
        c.rect("ground_surface", tx + 14 + k * 8.2, ty + 9.0, 4.2, 2.8, "#26222E")
    c.rect("ground_surface", tx - 1, ty + 6.5, 4.0, 6.2, "#FF564A", rx=1.4)
    c.glow_halo(tx, ty + 9.5, 12, "#FF6E5E", "#FF2E22", 0.72)
    c.ellipse("ground_surface", tx + 71.5, ty + 9.5, 3.2, 3.2, "#FFF8D0")
    c.rect("ground_surface", tx - 1, ty + 14.2, 6.0, 2.2, "#C8CDD6", rx=0.6)  # chrome rear bumper
    c.rect("ground_surface", tx + 69, ty + 14.2, 6.0, 2.2, "#C8CDD6", rx=0.6)  # chrome front bumper
    # Wet-asphalt red taillight & yellow headlight reflection smear
    c.wave_glint("lit_night", tx - 14, ty + 24, 34, 2.2, "#FF5E4E", 0.36)
    c.wave_glint("lit_night", tx + 106, ty + 24, 62, 2.6, "#FFE89E", 0.30)
    for wx in (tx + 16, tx + 56):
        c.ellipse("ground_surface", wx, ty + 18, 7.2, 7.2, "#1C1A24")
        c.ellipse("ground_surface", wx, ty + 18, 3.4, 3.4, "#A6A2B0")

    # Sidewalk warm light spills & wet-asphalt reflections (drawn in lit_night!)
    c.poly("lit_night", [(12, gy + 1), (144, gy + 1), (168, gy + 32), (-8, gy + 32)], grad=lin_grad(78, gy + 1, 78, gy + 32, "#FFE094", "#E88E38", 0.36, 0.0))
    c.poly("lit_night", [(858, gy + 2), (938, gy + 2), (958, gy + 30), (842, gy + 30)], grad=lin_grad(898, gy + 2, 898, gy + 30, "#FFE094", "#E88E38", 0.34, 0.0))
    # Wet-asphalt horizontal rain-sheen reflections & crosswalk curb specular glints
    for r_i in range(28):
        rx_w = (r_i * 71 + 19) % 920 + 20
        ry_w = gy + 20 + ((r_i * 17) % 62)
        c.wave_glint("ground_surface", rx_w, ry_w, 18 + (r_i % 4) * 8, 0.9, "#C8D6EE", 0.16)
    for rx, rcol, rad in [
        (78, "#FFD888", 58), (298, "#98C8EA", 54), (496, "#FFE0A0", 52),
        (560, "#5CE094", 46), (672, "#FFD888", 56), (784, "#FF8A68", 48), (898, "#FFD888", 54),
    ]:
        c.ellipse("lit_night", rx, gy + 54, rad, 13, grad=rad_grad(rx, gy + 54, rad, rcol, "#181524", 0.28, 0.0))


def build_midtown() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/nyc/manhattan/midtown",
        name="Midtown",
        subtitle="Manhattan Canyon · Empire State, Chrysler, Broadway & Subway Green-Globe",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_atmosphere(c)
    _draw_far_skyline(c)
    _draw_midtown_landmarks(c)
    _draw_canyon_architecture(c)
    _draw_mid_water_reflections(c)
    _draw_sidewalk_and_street(c)
    return c.to_scene_dict()
