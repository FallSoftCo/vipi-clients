"""#002 NYC · Manhattan · Midtown — v6.2 Museum-Grade Lineless Gouache Scene.

Elevated to full #001 Williamsburg v6.1 parity (New Yorker Cover x Monument Valley x Studio Ghibli):
  - Painterly Manhattanhenge sky strata: double sunset shafts, peach/lavender cumulus banks,
    high-altitude cirrus streaks, soaring city birds & layered horizon mist veil
  - 3-plane rim-lit Midtown skyline: Billionaires' Row slender needles w/ beacons, Art-Deco
    stepped setbacks, rooftop penthouses & hooped cedar water tanks, west golden bevels &
    staggered amber/cyan lit office grids
  - Hero landmarks:
    * Empire State Building (recessed vertical pilasters, bronze-brass illuminated crown,
      observation deck parapet, mooring mast floodlight cones & dense 3-col window grid)
    * Rockefeller-style stepped limestone slab w/ Art-Deco fins & rooftop terrace crest
    * Chrysler Building (corner eagle-gargoyle shoulder fins, 4 flat-tiered stainless sunburst
      arches w/ shadow undersides & glowing triangular lancet windows + needle spire)
  - Tactile canyon walls w/ lived-in backlit interiors:
    * Beaux-Arts Broadway Theater (ashlar masonry, corner quoins, copper cresting, pedimented
      windows w/ keystones, Juliet flower boxes, pleated curtains & pendant globes, gilded
      BROADWAY blade sign, double-row chase-bulb marquee, Playbill art vitrines & brass doors)
    * Pre-War brick walk-up (weathered brick courses, copper downspout, hooped water tank,
      chimney w/ smoke wisp, window AC unit, flower boxes & crisp night-safe fire escape)
    * Teal Mid-Century glass curtain-wall tower (vertical mullions, louver band, penthouse,
      sky reflection & visible interior office ceiling lights, desks & plants)
    * Pre-War corner diner (ashlar masonry, curtains, stainless-steel trim, espresso machine,
      menu board, hanging pendants & cast-shadow scalloped forest-green awning)
  - Living streetscape & rain-slick boulevard: green-globe MTA Subway w/ overhead arch & tiled
    stairs, flower/newsstand cart, ConEd steam stack, sculpted botanical trees w/ fallen leaves,
    detailed yellow Checker cab (driver, checkerboard, chrome, headlight/taillight beams),
    double-globe lamps w/ bokeh & broken vertical wet-asphalt wave_glint reflections!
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


def _draw_water_tank(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, w: float, h: float) -> None:
    """Iconic hooped cedar NYC rooftop water tower on steel trestle legs w/ sunlit rim."""
    c.beam(layer, x + 1, base_y, x + 3, base_y - 10, 1.4, "#3A3138")
    c.beam(layer, x + w - 1, base_y, x + w - 3, base_y - 10, 1.4, "#3A3138")
    c.beam(layer, x + 2.5, base_y - 4, x + w - 2.5, base_y - 4, 1.0, "#3A3138")
    ty = base_y - 10 - h
    c.rect(layer, x, ty, w, h, grad=lin_grad(x, ty, x + w, ty, "#C8986E", "#6E4A36"))
    c.rect(layer, x, ty, 1.4, h, "#F6C898", a=0.45)  # golden sunset west stave rim
    for frac in (0.28, 0.56, 0.82):
        c.rect(layer, x, ty + h * frac, w, 1.1, "#44363C", a=0.75)
    c.poly(layer, [(x - 2.4, ty), (x + w * 0.5, ty - h * 0.64), (x + w + 2.4, ty)], "#4E4552")
    c.poly(layer, [(x - 2.4, ty), (x + w * 0.5, ty - h * 0.64), (x + w * 0.32, ty)], "#7C7282", a=0.45)
    c.rect(layer, x + w * 0.5 - 0.6, ty - h * 0.78, 1.2, h * 0.16, "#887E8C")


def _draw_sky_and_atmosphere(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 88, PLACE_VB_W, 140, grad=lin_grad(0, 88, 0, 224, "#F8B28E", "#FCE0B8", 0.0, 0.56))
    c.ellipse("sky_haze", 304, 158, 300, 96, grad=rad_grad(304, 158, 300, "#FFEAC2", "#EC9480", 0.42, 0.0))
    # Double Manhattanhenge sunset light shafts
    c.poly("sky_haze", [(204, 0), (364, 0), (542, 232), (264, 232)], grad=lin_grad(270, 0, 420, 232, "#FFE8B8", "#FFE8B8", 0.18, 0.0))
    c.poly("sky_haze", [(432, 0), (510, 0), (680, 232), (568, 232)], grad=lin_grad(460, 0, 620, 232, "#FFDCA8", "#FFDCA8", 0.10, 0.0))
    c.cirrus_streak(182, 26, 164, 5.2, "#FDE4C8", 0.30)
    c.cirrus_streak(584, 22, 192, 5.0, "#FCDCC0", 0.28)
    c.cirrus_streak(824, 34, 144, 4.4, "#F8D2B8", 0.24)
    c.cirrus_streak(402, 78, 126, 3.6, "#FFE6CA", 0.20)
    c.cumulus_bank(152, 66, 224, 34, "#B69EC2", "#D6B2C4", "#FEE0B8", a=0.58, seed=3)
    c.cumulus_bank(470, 50, 268, 36, "#AC96BE", "#CEACC2", "#FCD6AE", a=0.54, seed=7)
    c.cumulus_bank(784, 72, 238, 32, "#B49CC0", "#D4B2C2", "#FAD0AA", a=0.50, seed=11)
    for gx, gy, gs in [(386, 54, 0.85), (402, 46, 0.70), (612, 64, 0.76), (738, 52, 0.65), (254, 44, 0.62), (528, 38, 0.58)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy}Q{gx - 3 * gs},{gy - 3.5 * gs},{gx},{gy - 0.5 * gs}"
            f"Q{gx + 3 * gs},{gy - 3.5 * gs},{gx + 6 * gs},{gy}"
            f"Q{gx + 2.5 * gs},{gy - 1.8 * gs},{gx},{gy + 1.1 * gs}"
            f"Q{gx - 2.5 * gs},{gy - 1.8 * gs},{gx - 6 * gs},{gy}Z",
            fill="#4F445C",
            a=0.56,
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
        c.rect("far_horizon", tx, gy - th, tw + 1.5, th, grad=lin_grad(tx, gy - th, tx + tw, gy, "#74739A", "#4C4A70"), a=0.74)
        if tw <= 18:
            c.rect("far_horizon", tx, gy - th, 2.0, th, "#FDE0BA", a=0.48)
            c.rect("far_horizon", tx + tw * 0.5 - 0.8, gy - th - 14, 1.6, 14, "#DCE4F0")
            c.ellipse("far_horizon", tx + tw * 0.5, gy - th - 14.5, 1.5, 1.5, "#FF584A")
            c.glow_halo(tx + tw * 0.5, gy - th - 14.5, 8, "#FF7868", "#FF3024", 0.85)
        for wy in range(int(gy - th + 14), int(gy - 18), 12):
            c.rect("far_horizon", tx + 4, wy, tw - 8, 1.2, "#9298BE", a=0.22)
            if tw > 24 and (wy // 12 + int(tx)) % 3 == 0:
                c.rect("lit_night", tx + 6, wy + 2.8, tw - 12, 1.6, "#FFE0A4" if (int(tx) % 2 == 0) else "#9ED4EE", a=0.38)

    plane2 = [
        (142, 36, 124, True), (184, 42, 144, False), (230, 34, 116, True),
        (348, 38, 134, False), (392, 36, 118, True), (434, 34, 146, False),
        (542, 40, 126, True), (586, 38, 142, False), (718, 42, 130, True),
        (766, 38, 118, False),
    ]
    for idx, (tx, tw, th, stepped) in enumerate(plane2):
        c.rect("far_horizon", tx, gy - th, tw, th, grad=lin_grad(tx, gy - th, tx + tw, gy, "#50537C", "#323456"))
        c.rect("far_horizon", tx, gy - th, 2.4, th, "#F8C290", a=0.50)
        c.rect("far_horizon", tx + 4, gy - th + 2, 1.4, th - 14, "#6C6E98", a=0.30)
        if stepped:
            c.rect("far_horizon", tx + 5, gy - th - 10, tw - 10, 11, "#484B74")
            c.rect("far_horizon", tx + 5, gy - th - 10, 2.0, 11, "#F6BE8E", a=0.42)
            c.rect("far_horizon", tx + 9, gy - th - 16, tw - 18, 7, "#545580")
        if idx in (1, 5, 8):
            c.rect("far_horizon", tx + 6, gy - th - 7, tw - 16, 7.5, "#3E4062")  # mechanical bulkhead
        if idx in (2, 4, 6, 9):
            _draw_water_tank(c, "far_horizon", tx + tw * 0.48, gy - th, 8.0, 7.5)
        rows = int((th - 22) // 9.5)
        for r in range(rows):
            if (r + idx) % 4 == 0:
                continue
            wy = gy - th + 9 + r * 9.5
            for col in range(max(1, int((tw - 10) // 6.2))):
                if (r + col * 2 + idx) % 3 == 1:
                    continue
                wcol = "#FFD88E" if (r + col + idx) % 4 != 0 else "#9ED4EE"
                c.rect("lit_night", tx + 5 + col * 6.2, wy, 3.6, 2.8, wcol, a=0.78)

    # Atmospheric horizon mist veil separating skyline & landmarks w/ soft city base glow
    c.rect("far_horizon", 0, gy - 98, PLACE_VB_W, 98, grad=lin_grad(0, gy - 98, 0, gy, "#F2BA94", "#F2BA94", 0.0, 0.28))
    c.rect("lit_night", 0, gy - 54, PLACE_VB_W, 54, grad=lin_grad(0, gy - 54, 0, gy, "#FFCC84", "#FFCC84", 0.0, 0.16))


def _draw_midtown_landmarks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. EMPIRE STATE BUILDING (Art-Deco setbacks, fluted pilasters, brass crown & floodlight cones!)
    esb = 298.0
    tiers = [(66, 94), (50, 126), (36, 152), (26, 168), (18, 180), (11, 188)]
    for tw, th in tiers:
        c.rect("mid_landmark", esb - tw * 0.5, gy - th, tw, th, "#3B365A")
        c.rect("mid_landmark", esb - tw * 0.5, gy - th, tw * 0.36, th, "#6C5B84")
        c.rect("mid_landmark", esb - tw * 0.5, gy - th, 2.4, th, "#FCD4AA", a=0.64)
        c.rect("mid_landmark", esb - tw * 0.5 - 1, gy - th, tw + 2, 1.8, "#C4B4D6", a=0.42)
    for dx in (-18, -12, -5, 5, 12, 18):
        c.rect("mid_landmark", esb + dx - 0.9, gy - 148, 1.8, 134, "#D2C4E4", a=0.34)
    # Tiered illuminated brass crown & observation deck railing
    c.rect("mid_landmark", esb - 13, gy - 170, 26, 3.0, "#F2C66E")
    c.rect("mid_landmark", esb - 9, gy - 181, 18, 2.6, "#FFE08C")
    c.poly("lit_night", [(esb - 6, gy - 188), (esb + 6, gy - 188), (esb + 18, gy - 214), (esb - 18, gy - 214)], grad=lin_grad(esb, gy - 188, esb, gy - 214, "#FFE6A2", "#FFE6A2", 0.24, 0.0))
    c.glow_halo(esb, gy - 178, 36, "#FFE49E", "#F09E4E", 0.82)
    c.rect("mid_landmark", esb - 2.2, gy - 200, 4.4, 14, "#ECE0C8")
    c.rect("mid_landmark", esb - 1.1, gy - 210, 2.2, 12, "#F8ECDA")
    c.ellipse("mid_landmark", esb, gy - 211, 2.5, 2.5, "#FF584A")
    c.glow_halo(esb, gy - 211, 15, "#FF7868", "#FF3024", 0.94)
    for r in range(13):
        wy = gy - 146 + r * 9.8
        for dx in (-15, -7, 1, 9):
            if (r * 3 + dx) % 5 == 0:
                continue
            wcol = "#FFE09E" if (r + dx) % 4 != 0 else "#A8DCF0"
            c.rect("lit_night", esb + dx, wy, 3.4, 2.8, wcol, a=0.86)

    # 2. ROCKEFELLER-STYLE STEPPED LIMESTONE SLAB (x=496)
    rk = 496.0
    c.rect("mid_landmark", rk - 30, gy - 146, 60, 146, grad=lin_grad(rk - 30, gy - 146, rk + 30, gy, "#928894", "#544E68"))
    c.rect("mid_landmark", rk - 22, gy - 162, 44, 18, "#7E7686")
    c.rect("mid_landmark", rk - 13, gy - 172, 26, 12, "#98909E")
    c.rect("mid_landmark", rk - 14, gy - 164, 28, 2.2, "#E8D2A4")  # bronze crest rail
    c.rect("mid_landmark", rk - 30, gy - 146, 2.8, 146, "#FAD4AA", a=0.56)
    for dx in (-22, -14, -6, 6, 14, 22):
        c.rect("mid_landmark", rk + dx - 0.8, gy - 142, 1.6, 126, "#463E52", a=0.45)
    for r in range(12):
        wy = gy - 138 + r * 10.2
        for col in range(5):
            if (r + col) % 3 == 1:
                continue
            c.rect("lit_night", rk - 23 + col * 9.8, wy, 5.8, 2.6, "#FFE2A2" if (r + col) % 4 != 0 else "#A4D8EE", a=0.76)

    # 3. CHRYSLER BUILDING — stainless Art-Deco sunburst arch vaults + eagle shoulder fins!
    ch = 672.0
    c.rect("mid_landmark", ch - 25, gy - 130, 50, 130, "#3E3A5E")
    c.rect("mid_landmark", ch - 25, gy - 130, 17, 130, "#6E6890")
    c.rect("mid_landmark", ch - 25, gy - 130, 2.6, 130, "#FDE0B8", a=0.64)
    # Corner stainless Art-Deco eagle-gargoyle shoulder fins!
    c.poly("mid_landmark", [(ch - 25, gy - 130), (ch - 33, gy - 132), (ch - 25, gy - 125)], "#E8ECF2")
    c.poly("mid_landmark", [(ch + 25, gy - 130), (ch + 33, gy - 132), (ch + 25, gy - 125)], "#B0B8C8")
    c.rect("mid_landmark", ch - 20, gy - 142, 40, 13, "#565278")
    arches = [
        (gy - 142, 21.5, 16.0, 5),
        (gy - 154, 16.8, 13.0, 5),
        (gy - 165, 12.4, 10.5, 3),
        (gy - 174, 8.4, 8.2, 3),
    ]
    for base_y, rx, ah, nw in arches:
        c.rect("mid_landmark", ch - rx - 0.5, base_y - 1.2, rx * 2 + 1.0, 2.2, "#3E445C")
        c.path("mid_landmark", _semi_arch_path(ch, base_y, rx, ah), grad=lin_grad(ch - rx, base_y - ah, ch + rx, base_y, "#F6F4EE", "#9AA4B8"))
        # Subtle inner sunburst sheen band
        c.path("mid_landmark", _semi_arch_path(ch, base_y - 1, rx * 0.88, ah * 0.84), fill="#FAF8F2", a=0.32)
        for k in range(nw):
            frac = 0.5 if nw == 1 else k / (nw - 1)
            wx = ch - rx * 0.62 + frac * (rx * 1.24)
            wh = ah * 0.48
            c.poly("mid_landmark", [(wx - 1.7, base_y - 2.0), (wx, base_y - 2.0 - wh), (wx + 1.7, base_y - 2.0)], "#343E52")
            c.poly("lit_night", [(wx - 1.3, base_y - 2.3), (wx, base_y - 2.4 - wh * 0.85), (wx + 1.3, base_y - 2.3)], "#FFF2B8")
    c.poly("mid_landmark", [(ch - 2.8, gy - 181), (ch, gy - 216), (ch + 2.8, gy - 181)], "#F0F2F6")
    c.glow_halo(ch, gy - 166, 28, "#FFE8A8", "#8AB2D8", 0.54)
    for r in range(11):
        wy = gy - 122 + r * 9.8
        for dx in (-15, -7, 1, 9):
            if (r + dx) % 4 == 0:
                continue
            c.rect("lit_night", ch + dx, wy, 3.6, 2.9, "#FFE0A0" if (r + dx) % 3 != 0 else "#A8D8EE", a=0.84)


def _draw_fire_escape_midtown(c: PlaceSceneCanvas, x: float, top_y: float, floors: int, w: float, step_h: float) -> None:
    iron = "#2A2430"
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.90)]:
        for f in range(floors):
            fy = top_y + f * step_h
            if lay == "mid_architecture":
                c.rect(lay, x + 2, fy + 2.5, w, 3.8, "#3B1E22", a=0.30)
            c.rect(lay, x, fy, w, 2.6, iron, a=al)
            c.rect(lay, x, fy - 6.5, w, 1.4, iron, a=al)
            px = x + 3
            while px < x + w - 2:
                c.rect(lay, px, fy - 6.5, 1.1, 6.8, iron, a=al)
                px += 6.0
            if f < floors - 1:
                if f % 2 == 0:
                    c.beam(lay, x + w - 6, fy + 2, x + 8, fy + step_h - 3, 1.5, iron, a=al)
                else:
                    c.beam(lay, x + 8, fy + 2, x + w - 6, fy + step_h - 3, 1.5, iron, a=al)


def _draw_lived_in_window(c: PlaceSceneCanvas, wx: float, wy: float, w: float, h: float, lit: bool, seed: int, sill_col: str) -> None:
    """Recessed architectural window w/ keystone hood, glass sheen & lived-in night interior!"""
    # Pediment lintel w/ keystone & deep stone sill
    c.rect("mid_architecture", wx - 2.0, wy - 3.6, w + 4.0, 3.4, sill_col)
    c.rect("mid_architecture", wx + w * 0.5 - 2.4, wy - 4.8, 4.8, 4.6, "#EFE2CC")
    c.rect("mid_architecture", wx - 1.0, wy - 1.0, w + 2.0, h + 1.5, "#685A56")
    c.rect("mid_architecture", wx, wy, w, h, "#2E2B3B", rx=1.2)
    if lit:
        c.rect("lit_night", wx + 1.4, wy + 1.4, w - 2.8, h - 2.8, "#FFDC94" if seed % 4 != 0 else "#FFE8B8", rx=0.8, a=0.88)
        # Cream pleated curtain drapes framing edges + hanging Edison pendant globe!
        c.poly("lit_night", [(wx + 1.4, wy + 1.4), (wx + 5.6, wy + 1.4), (wx + 3.4, wy + h - 1.4), (wx + 1.4, wy + h - 1.4)], "#6A4236", a=0.45)
        c.poly("lit_night", [(wx + w - 1.4, wy + 1.4), (wx + w - 5.6, wy + 1.4), (wx + w - 3.4, wy + h - 1.4), (wx + w - 1.4, wy + h - 1.4)], "#6A4236", a=0.45)
        if seed % 2 == 0:
            c.rect("lit_night", wx + w * 0.5 - 0.5, wy + 1.4, 1.0, 6.0, "#3D2E30", a=0.86)
            c.ellipse("lit_night", wx + w * 0.5, wy + 8.0, 2.6, 1.6, "#FFF8DE", a=0.92)
        c.rect("lit_night", wx + 1.0, wy + h * 0.48, w - 2.0, 1.3, "#3D2E30", a=0.90)
        c.rect("lit_night", wx + w * 0.5 - 0.6, wy + 1.0, 1.2, h - 2.0, "#3D2E30", a=0.88)
    else:
        c.poly("mid_architecture", [(wx + 2, wy + h - 4), (wx + w * 0.62, wy + 3), (wx + w * 0.84, wy + 3), (wx + w * 0.34, wy + h - 4)], "#A8C6DC", a=0.28)
    c.rect("mid_architecture", wx - 1.8, wy + h - 0.2, w + 3.6, 2.6, sill_col)
    # Occasional Juliet window flower box w/ autumn mums!
    if seed % 3 == 0:
        c.rect("mid_architecture", wx + 1.0, wy + h - 2.2, w - 2.0, 3.2, "#3E3236")
        for fx_m, col_m in [(wx + 5, "#4E7848"), (wx + 9.5, "#D8603C"), (wx + 14.5, "#E8A63C")]:
            c.ellipse("mid_architecture", fx_m, wy + h - 2.8, 2.8, 2.0, col_m)


def _draw_canyon_architecture(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== LEFT: BEAUX-ARTS LIMESTONE + GRAND BROADWAY THEATER =====
    c.rect("mid_architecture", -4, gy - 128, 154, 128, grad=lin_grad(0, gy - 128, 150, gy, "#C9B8A4", "#8A7872"))
    # Patinated copper roof cresting + ornate cornice dentils
    c.rect("mid_architecture", 6, gy - 142, 134, 6.0, "#4E7C74", rx=1.4)
    c.cornice_dentils("mid_architecture", -4, gy - 136, 158, 8.5, "#786868", "#EADAC6", "#3E323C")
    # Corner limestone quoins along right corner edge
    for qy in range(int(gy - 124), int(gy - 48), 12):
        c.rect("mid_architecture", 142, qy, 8.0, 7.5, "#DFCEB8", a=0.58)
    for r_i in range(14):
        by = gy - 126 + r_i * 8.6
        for k_i in range(6):
            bx = ((r_i * 37 + k_i * 41) % 136) + 2
            c.rect("mid_architecture", bx, by, 16, 3.4, "#E2D2BE" if (r_i + k_i) % 2 == 0 else "#98867C", a=0.32)
    for r in range(3):
        for col in range(4):
            wx = 12 + col * 34
            wy = gy - 116 + r * 28
            _draw_lived_in_window(c, wx, wy, 20, 19, (r + col) % 3 != 1, r * 4 + col, "#DFCCB6")

    # Vertical BROADWAY theater blade sign w/ gilded rim & ruby end-caps
    c.rect("near_street", 135, gy - 118, 18, 76, "#C89E4C", rx=2.4)
    c.rect("near_street", 136.5, gy - 116, 15, 72, "#46222C", rx=1.8)
    c.rect("lit_night", 139, gy - 112, 10, 64, "#F8C864", rx=1.5, a=0.92)
    for by in range(int(gy - 108), int(gy - 48), 9):
        c.rect("lit_night", 141.5, by, 5.0, 3.2, "#5E2A26", rx=0.8, a=0.85)
    c.glow_halo(144, gy - 80, 34, "#FFD878", "#E06842", 0.56)

    # Grand Broadway Theater marquee canopy + double-row chase bulbs + glowing Playbill vitrines
    c.rect("near_street", 8, gy - 46, 138, 18, "#4A222C", rx=2.8)
    c.rect("near_street", 8, gy - 46, 138, 3.0, "#D8AA54")
    c.rect("near_street", 16, gy - 40, 122, 8.5, "#F8ECCE", rx=1.2)
    c.rect("lit_night", 16, gy - 40, 122, 8.5, "#FFF4C8", rx=1.2, a=0.94)
    for gx, gw in [(24, 10), (38, 14), (56, 8), (68, 18), (92, 12), (108, 16)]:
        c.rect("near_street", gx, gy - 37.8, gw, 4.2, "#7C2D36", rx=0.8)
    for bx in range(12, 144, 7):
        c.ellipse("lit_night", bx, gy - 29.0, 1.5, 1.5, "#FFE280")
        c.ellipse("lit_night", bx, gy - 44.2, 1.4, 1.4, "#FFE280")
    c.glow_halo(77, gy - 36, 48, "#FFE092", "#E8823A", 0.54)
    # Grand Broadway Theater marquee cast drop shadow + stone frieze molding + lobby doors & vitrines
    c.rect("mid_architecture", -2, gy - 50, 152, 3.6, "#887670")
    c.rect("near_street", 10, gy - 28, 134, 5.5, "#1E1218", a=0.44)
    for vx in (18, 46, 106):
        c.rect("near_street", vx, gy - 24, 18, 22, "#2C242C", rx=1.0)
        c.rect("lit_night", vx + 2, gy - 22, 14, 18, "#E88C68" if vx == 46 else "#5892B0", rx=0.8, a=0.90)
        c.poly("lit_night", [(vx + 4, gy - 8), (vx + 9, gy - 19), (vx + 14, gy - 8)], "#FFE6A4", a=0.72)
        c.ellipse("lit_night", vx + 9, gy - 23.0, 2.2, 1.2, "#FFF4CE", a=0.85)  # vitrine spotlight!
    c.rect("near_street", 72, gy - 24, 28, 24, "#5C3C28")
    c.rect("lit_night", 75, gy - 21, 22, 19, "#FFE296", a=0.88)
    c.rect("lit_night", 85.2, gy - 21, 1.6, 19, "#4C3022", a=0.90)

    # Neighboring weathered terracotta brick mid-rise (x=150..216) + copper downspout + water tank!
    c.rect("mid_architecture", 150, gy - 104, 66, 104, grad=lin_grad(150, gy - 104, 216, gy, "#B6644E", "#7E3F38"))
    for r_i in range(11):
        ry_b = gy - 100 + r_i * 8.6
        for k_i in range(4):
            bx_b = 154 + ((r_i * 23 + k_i * 19) % 52)
            c.rect("mid_architecture", bx_b, ry_b, 8.0, 2.4, "#CA7860" if (r_i + k_i) % 2 == 0 else "#86423A", a=0.42)
    c.rect("mid_architecture", 211.5, gy - 104, 2.4, 104, "#56786E")  # weathered copper downspout
    c.cornice_dentils("mid_architecture", 148, gy - 110, 70, 6.5, "#683430", "#DA9276", "#381E22")
    _draw_water_tank(c, "mid_architecture", 184, gy - 110, 14, 14)
    c.rect("mid_architecture", 158, gy - 119, 8.0, 9.5, "#6E3A32")  # brick chimney stack
    c.cirrus_streak(164, gy - 126, 16, 3.6, "#F6EAE0", 0.44)
    for r in range(3):
        for col in range(2):
            wx = 160 + col * 26
            wy = gy - 94 + r * 28
            _draw_lived_in_window(c, wx, wy, 16, 18, (r + col) % 2 == 0, r * 3 + col + 2, "#D2BFA6")
            if r == 1 and col == 1:
                c.rect("mid_architecture", wx + 3, wy + 11, 10, 7.0, "#C8C6BE", rx=0.8)  # NYC window AC unit!
    _draw_fire_escape_midtown(c, 156, gy - 76, 3, 28, 28)

    # ===== RIGHT: MID-CENTURY TEAL GLASS TOWER (Seagram/Lever-inspired!) =====
    c.rect("mid_architecture", 764, gy - 148, 92, 148, grad=lin_grad(764, gy - 148, 856, gy, "#46708A", "#2C485E"))
    # Rooftop mechanical penthouse bulkhead & ruby beacon
    c.rect("mid_architecture", 784, gy - 160, 52, 12, "#2A3E4E")
    c.rect("mid_architecture", 784, gy - 160, 2.0, 12, "#9CD2EC", a=0.45)
    c.ellipse("lit_night", 810, gy - 163, 1.8, 1.8, "#FF5244")
    for mx in range(772, 856, 10):
        c.rect("mid_architecture", mx, gy - 148, 1.3, 148, "#263C4E", a=0.72)
    for r_i in range(10):
        wy = gy - 140 + r_i * 13
        c.rect("mid_architecture", 764, wy, 92, 2.2, "#243848")
        if r_i == 4:
            # Recessed dark-bronze mechanical louver band
            c.rect("mid_architecture", 764, wy + 2.2, 92, 10.8, "#1E2D3A")
            continue
        if r_i % 3 != 1:
            c.rect("lit_night", 768, wy + 3.2, 84, 6.8, "#9CD8F2" if r_i % 2 == 0 else "#FFE0A0", a=0.62)
            # Subtle interior ceiling light strip + office desks inside lit curtain wall!
            c.rect("lit_night", 772, wy + 3.6, 76, 1.3, "#F2FAFF", a=0.42)
            c.rect("lit_night", 778, wy + 7.2, 14, 2.8, "#2D3C4A", a=0.48)
            c.rect("lit_night", 814, wy + 7.2, 18, 2.8, "#2D3C4A", a=0.44)
    c.poly("mid_architecture", [(766, gy - 68), (824, gy - 146), (848, gy - 146), (788, gy - 68)], "#D8F0FA", a=0.16)

    # Corner granite pre-war building above Midtown Diner
    c.rect("mid_architecture", 854, gy - 114, 112, 114, grad=lin_grad(854, gy - 114, 964, gy, "#C99870", "#8F644A"))
    c.cornice_dentils("mid_architecture", 852, gy - 120, 114, 6.5, "#6C4A3A", "#E6C098", "#3A2622")
    for r_i in range(10):
        by = gy - 110 + r_i * 9.8
        for k_i in range(4):
            bx = 858 + ((r_i * 31 + k_i * 23) % 92)
            c.rect("mid_architecture", bx, by, 14, 3.2, "#DBAE84" if (r_i + k_i) % 2 == 0 else "#9A6E52", a=0.34)
    for r in range(2):
        for col in range(3):
            wx = 868 + col * 30
            wy = gy - 102 + r * 28
            _draw_lived_in_window(c, wx, wy, 18, 19, (r + col) % 2 == 0, r * 3 + col + 1, "#D6C4AE")

    # Vintage neon-warm corner diner blade sign
    c.rect("mid_architecture", 848, gy - 72, 10, 26, "#2E5448", rx=1.4)
    c.rect("lit_night", 850, gy - 69, 6, 20, "#FFE28C", rx=0.8, a=0.92)


def _draw_mid_water_reflections(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("mid_water", 0, gy - 2, PLACE_VB_W, 10, grad=lin_grad(0, gy - 2, 0, gy + 8, "#4A4E6E", "#2C2942", 0.55, 0.0))
    for gx, gw in [(78, 86), (300, 62), (496, 56), (672, 68), (898, 72)]:
        c.wave_glint("mid_water", gx, gy + 2.5, gw, 1.8, "#FFE2A6", 0.24)


def _draw_sidewalk_and_street(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#343048", "#181524"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 15.0, grad=lin_grad(0, gy, 0, gy + 15, "#8E848A", "#68606E"))
    c.rect("ground_surface", 0, gy + 14.5, PLACE_VB_W, 2.2, "#C8C2CC", a=0.60)
    c.rect("ground_surface", 0, gy + 16.7, PLACE_VB_W, 2.5, "#161220", a=0.52)
    for idx in range(5):
        cy = gy + 24.0 + idx * 12.2
        c.poly("ground_surface", [(466, cy), (534, cy), (538, cy + 5.8), (462, cy + 5.8)], "#EAE6DA", a=0.72)
    c.rect("ground_surface", 0, gy + 58, PLACE_VB_W, 1.6, "#C4D0E4", a=0.34)
    c.rect("ground_surface", 0, gy + 66, PLACE_VB_W, 1.6, "#C4D0E4", a=0.22)
    for cx in range(18, 954, 48):
        c.rect("ground_surface", cx, gy + 1, 1.2, 13.5, "#5A5462", a=0.44)
    for i in range(60):
        fx = (i * 53 + 29) % 948 + 6
        fy = gy + 22 + ((i * 19 + 11) % 62)
        c.ellipse("ground_surface", fx, fy, 2.0 + (i % 3) * 0.8, 0.8, "#B8C4DC" if i % 2 == 0 else "#100E18", a=0.24)
    c.ellipse("ground_surface", 344, gy + 44, 14, 4.2, "#4B485A")
    c.ellipse("ground_surface", 344, gy + 44, 10, 2.8, "#343242")

    # Sidewalk Midtown Diner storefront (stainless trim, espresso bar, red menu board, pendants!)
    c.rect("near_street", 854, gy - 42, 108, 42, "#243832")
    c.rect("near_street", 858, gy - 35, 68, 28, "#C4CBD0", rx=2.2)  # gleaming stainless steel frame
    c.rect("near_street", 862, gy - 33, 60, 24, "#3A4E48", rx=1.8)
    c.rect("lit_night", 864, gy - 31, 56, 20, "#FFE09E", rx=1.4, a=0.92)
    c.rect("lit_night", 866, gy - 30.2, 52, 1.4, "#FFF8DC", a=0.72)  # warm interior ceiling strip
    c.rect("lit_night", 866, gy - 29, 14, 6.0, "#B83A32", a=0.78)  # retro red diner menu board
    # Small glowing crimson corner diner window neon plaque framed cleanly day & night!
    c.rect("near_street", 927, gy - 29, 16, 9.5, "#2C2228", rx=1.4)
    c.rect("near_street", 928, gy - 28, 14, 7.5, "#7A2026", rx=1.0)
    c.rect("lit_night", 928, gy - 28, 14, 7.5, "#C83238", rx=1.0, a=0.90)
    c.rect("lit_night", 930.5, gy - 25.5, 9.0, 2.5, "#FFF2C8", rx=0.6, a=0.95)
    c.glow_halo(935, gy - 24, 12, "#FF7868", "#C82228", 0.44)
    for plx in (878, 894, 910):
        c.rect("lit_night", plx - 0.5, gy - 31, 1.0, 8, "#3B2822", a=0.85)
        c.ellipse("lit_night", plx, gy - 23, 3.0, 1.8, "#6E3A26", a=0.88)
        c.ellipse("lit_night", plx, gy - 21.5, 1.7, 1.2, "#FFF8DE", a=0.96)
    c.rect("lit_night", 864, gy - 15, 56, 4.0, "#5C3A28", a=0.88)
    c.rect("lit_night", 904, gy - 21, 9.0, 6.5, "#6C7278", a=0.86)  # espresso machine silhouette!
    for stx in (874, 888, 900):
        c.rect("lit_night", stx - 2.2, gy - 19, 4.4, 2.2, "#4A2C22", a=0.88)
    c.scalloped_awning("near_street", 850, gy - 44, 114, 8.0, 7, "#2E6A4E", "#F6ECDA")

    # Green-Globe NYC Subway Entrance w/ overhead iron arch & tiled stairs!
    sx = 566.0
    c.rect("ground_surface", sx - 28, gy - 12, 56, 20, "#1E543E", rx=1.2)
    c.rect("ground_surface", sx - 24, gy - 8, 48, 12, "#123426")
    # Visible white ceramic-tiled descending stair treads!
    for st_i in range(4):
        c.rect("ground_surface", sx - 18, gy - 6 + st_i * 2.5, 36, 1.6, "#DCE6E2", a=0.72 - st_i * 0.14)
    for px in range(int(sx - 22), int(sx + 24), 6):
        c.rect("ground_surface", px, gy - 12, 1.2, 12, "#2A6B50")
    # Overhead curved wrought-iron SUBWAY header arch
    c.rect("ground_surface", sx - 27, gy - 32, 54, 4.5, "#1A4834", rx=1.0)
    c.rect("ground_surface", sx - 14, gy - 31.2, 28, 2.6, "#F6F0E0", rx=0.6)
    for px in (sx - 27, sx + 23):
        c.rect("ground_surface", px, gy - 34, 3.8, 34, "#1A4834")
        c.ellipse("ground_surface", px + 1.9, gy - 37.5, 5.2, 5.2, "#5CE094")
        c.glow_halo(px + 1.9, gy - 37.5, 21, "#88F6B8", "#2EC874", 0.88)
        c.ellipse("lit_night", px + 1.9, gy - 36, 4.0, 2.2, "#FFFFFF", a=0.72)
    # Soft emerald green-globe bounce glow spilling onto sidewalk directly below subway entrance
    c.ellipse("lit_night", sx, gy + 12, 36, 9.5, grad=rad_grad(sx, gy + 12, 36, "#5CE094", "#184834", 0.30, 0.0))

    # Blue & Gold NYC Street Flower & Newsstand Cart Umbrella (x=236)
    vx = 236.0
    c.rect("ground_surface", vx - 14, gy - 11, 28, 13, "#9BA4AE", rx=1.2)
    for fx_c, fcol in [(vx - 9, "#E86C4A"), (vx - 3, "#F2C43C"), (vx + 3, "#FAF4EC"), (vx + 9, "#D85872")]:
        c.ellipse("ground_surface", fx_c, gy - 12.5, 3.0, 2.6, fcol)
    c.rect("ground_surface", vx - 1, gy - 30, 2.0, 20, "#38343E")
    c.poly("ground_surface", [(vx - 20, gy - 26), (vx, gy - 35), (vx + 20, gy - 26)], "#2B5E9E")
    c.poly("ground_surface", [(vx - 6, gy - 26), (vx, gy - 35), (vx + 6, gy - 26)], "#F6C428")

    # Rising ConEd Orange-and-White Steam Pipe (x=416)
    cx = 416.0
    c.rect("ground_surface", cx - 2.6, gy - 18, 5.2, 22, "#E87A3E", rx=0.8)
    c.rect("ground_surface", cx - 2.6, gy - 12, 5.2, 3.2, "#F6F0E8")
    for ox, oy, w, h, al in [(2, -26, 22, 9, 0.58), (-4, -38, 32, 12, 0.44), (6, -54, 40, 14, 0.30), (-2, -70, 46, 15, 0.18)]:
        c.cirrus_streak(cx + ox, gy + oy, w, h, "#FAF2E8", al)

    # Sculpted botanical Bryant Park honey-locust trees + scattered autumn leaves!
    c.botanical_tree(214, gy, 76, 26, 20, "#3A4E36", "#5D804B", "#94B66A", "#CED884", seed=21, bounce_glow=True, layer="ground_surface")
    c.botanical_tree(732, gy, 78, 25, 20, "#5C3A24", "#B26A32", "#E8AA50", "#FBE08C", seed=27, bounce_glow=True, layer="ground_surface")
    for i in range(18):
        center = 214 if i % 2 == 0 else 732
        lx_f = center + ((i * 29) % 68) - 34
        ly_f = gy + 2 + ((i * 11) % 12)
        c.ellipse("ground_surface", lx_f, ly_f, 2.2, 0.9, "#E4A438" if i % 2 == 0 else "#C85A2E", a=0.80)

    # Tall Dark-Iron Double-Globe Manhattan Streetlamps w/ bokeh motes!
    for lx in (188, 372, 622, 826):
        c.rect("near_street", lx - 2.0, gy - 72, 4.0, 74, "#24222E")
        c.rect("near_street", lx - 12, gy - 68, 24, 2.6, "#24222E")
        for gx in (lx - 11, lx + 11):
            c.ellipse("near_street", gx, gy - 71.5, 3.8, 3.8, "#FFF6D8")
            c.glow_halo(gx, gy - 71.5, 22, "#FFE69C", "#E89238", 0.80)
        c.poly("lit_night", [(lx - 14, gy - 68), (lx + 14, gy - 68), (lx + 52, gy + 24), (lx - 52, gy + 24)], grad=lin_grad(lx, gy - 68, lx, gy + 24, "#FFE096", "#FFE096", 0.18, 0.0))
        c.ellipse("lit_night", lx, gy + 24, 66, 11, grad=rad_grad(lx, gy + 24, 66, "#FFDC8C", "#E88E38", 0.28, 0.0))
        for bx, by, br in [(lx - 8, gy - 44, 1.4), (lx + 10, gy - 30, 1.2), (lx - 4, gy - 14, 1.3), (lx + 6, gy - 52, 1.0)]:
            c.ellipse("lit_night", bx, by, br, br, "#FFF4CE", a=0.54)

    for px in (154.0, 686.0):
        c.rect("ground_surface", px - 12, gy - 9, 24, 10, "#46424E", rx=1.2)
        c.path("ground_surface", f"M{px - 11},{gy - 9}Q{px - 6},{gy - 22},{px},{gy - 18}Q{px + 7},{gy - 23},{px + 12},{gy - 9}Z", fill="#4E7848")
    # Classic Broadway brass stanchions linked by draped velvet entrance cords!
    stanchions = (26, 66, 102, 138)
    for idx_s, bx in enumerate(stanchions):
        c.rect("near_street", bx, gy - 11, 2.6, 12, "#C89B54", rx=0.8)
        c.ellipse("near_street", bx + 1.3, gy - 11.2, 2.0, 1.2, "#E8C678")
        if idx_s < len(stanchions) - 1:
            nx = stanchions[idx_s + 1]
            c.cable_quad("near_street", bx + 2.0, gy - 8.5, (bx + nx) * 0.5, gy - 4.0, nx + 0.6, gy - 8.5, 1.4, "#9A2832", steps=10)
    c.rect("ground_surface", 602, gy - 13, 10, 14, "#2A3634", rx=1.4)
    c.rect("ground_surface", 601, gy - 14.5, 12, 2.4, "#3E4C4A", rx=0.8)

    # Cruising Yellow Checker Cab (chrome pillars, driver silhouette, medallion, checkerboard!)
    tx, ty = 668.0, gy + 26.0
    c.poly("lit_night", [(tx + 74, ty + 8), (tx + 178, ty - 6), (tx + 178, ty + 28), (tx + 74, ty + 18)], grad=lin_grad(tx + 74, ty + 12, tx + 178, ty + 12, "#FFEFA8", "#FFEFA8", 0.64, 0.0))
    c.ellipse("ground_surface", tx + 38, ty + 22, 42, 6.0, "#0A0812", a=0.72)
    c.rect("ground_surface", tx, ty + 2, 74, 17, "#F6C428", rx=5.5)
    c.poly("ground_surface", [(tx + 12, ty + 4), (tx + 22, ty - 10), (tx + 52, ty - 10), (tx + 60, ty + 4)], "#F6C428")
    c.rect("ground_surface", tx + 22, ty - 7.5, 13, 8.2, "#3E4658")
    c.rect("ground_surface", tx + 38, ty - 7.5, 13, 8.2, "#3E4658")
    c.ellipse("ground_surface", tx + 44, ty - 3.6, 2.6, 2.8, "#1E222A")  # driver silhouette!
    c.rect("ground_surface", tx + 31, ty - 14.5, 11, 4.6, "#FFF0BE", rx=1.4)
    c.glow_halo(tx + 36.5, ty - 12.2, 11, "#FFF2BE", "#E8B038", 0.68)
    for k in range(6):
        c.rect("ground_surface", tx + 10 + k * 8.2, ty + 9.0, 4.2, 2.8, "#26222E")
        c.rect("ground_surface", tx + 14.1 + k * 8.2, ty + 11.4, 4.0, 2.2, "#26222E")
    c.rect("ground_surface", tx - 1, ty + 6.5, 4.0, 6.2, "#FF564A", rx=1.4)
    c.glow_halo(tx, ty + 9.5, 12, "#FF6E5E", "#FF2E22", 0.72)
    c.ellipse("ground_surface", tx + 71.5, ty + 9.5, 3.2, 3.2, "#FFF8D0")
    c.rect("ground_surface", tx - 1, ty + 14.2, 6.0, 2.2, "#C8CDD6", rx=0.6)
    c.rect("ground_surface", tx + 69, ty + 14.2, 6.0, 2.2, "#C8CDD6", rx=0.6)
    c.rect("ground_surface", tx + 72.5, ty + 6.5, 1.6, 5.5, "#ECEEF2", rx=0.4)  # chrome headlight bezel
    c.ellipse("ground_surface", tx + 71.5, ty + 12.6, 1.5, 1.1, "#FF9E38")  # amber turn signal
    c.wave_glint("lit_night", tx - 14, ty + 24, 34, 2.2, "#FF5E4E", 0.38)
    c.wave_glint("lit_night", tx + 106, ty + 24, 64, 2.6, "#FFE89E", 0.32)
    # Extra wet curb specular glints right beneath Broadway marquee & Diner window
    c.wave_glint("lit_night", 78, gy + 18.5, 84, 1.4, "#FFE6A0", 0.42)
    c.wave_glint("lit_night", 894, gy + 18.5, 58, 1.4, "#FFE6A0", 0.38)
    for wx in (tx + 16, tx + 56):
        c.ellipse("ground_surface", wx, ty + 18, 7.2, 7.2, "#1C1A24")
        c.ellipse("ground_surface", wx, ty + 18, 3.4, 3.4, "#D6D8DE")

    # Sidewalk warm spills & broken vertical wet-asphalt wave_glint reflections (ZERO oval blobs!)
    c.poly("lit_night", [(12, gy + 1), (144, gy + 1), (168, gy + 32), (-8, gy + 32)], grad=lin_grad(78, gy + 1, 78, gy + 32, "#FFE094", "#E88E38", 0.36, 0.0))
    c.poly("lit_night", [(858, gy + 2), (938, gy + 2), (958, gy + 30), (842, gy + 30)], grad=lin_grad(898, gy + 2, 898, gy + 30, "#FFE094", "#E88E38", 0.34, 0.0))
    for r_i in range(32):
        rx_w = (r_i * 71 + 19) % 920 + 20
        ry_w = gy + 20 + ((r_i * 17) % 62)
        c.wave_glint("ground_surface", rx_w, ry_w, 18 + (r_i % 4) * 8, 0.9, "#C8D6EE", 0.16)
    for rx, rcol, rw in [(78, "#FFD888", 74), (298, "#98C8EA", 44), (566, "#5CE094", 46), (672, "#FFD888", 48), (898, "#FFD888", 62)]:
        for row in range(6):
            sy = gy + 24 + row * 9.5
            jitter = ((row * 13 + rx) % 9) - 4
            c.wave_glint("lit_night", rx + jitter, sy, rw * (1.0 - row * 0.08), 2.2, rcol, 0.34 * (1.0 - row * 0.13))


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
