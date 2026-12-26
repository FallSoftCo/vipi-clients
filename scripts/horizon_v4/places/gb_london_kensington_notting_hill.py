"""#120 London · Kensington · Notting Hill — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Portobello Road Pastel Terraces (shard-03):
  - Luminous West London golden-to-indigo dusk sky, soft cumulus banks,
    cirrus streaks, crescent moon & 30 stars at Blue Hour
  - Full-width iconic Notting Hill rainbow row of 8 Victorian stucco
    townhouses: blush rose, duck-egg blue, butter yellow, wisteria lavender,
    sage mint, apricot coral, powder blue & warm cream — each topped with
    crisp white cornice dentils, slate mansard, chimneys & sash windows
  - Classical white columned portico doorways, glossy contrasting timber
    doors, black wrought-iron Juliette balconies, potted boxwood topiaries
    & cascading magenta climbing wisteria / bougainvillea
  - Foreground: Iconic Portobello Road striped antique market stalls under
    glowing festoon lights, overflowing florist flower buckets, classic
    blue travel-bookshop bay & hand-laid Yorkstone promenade with warm puddles
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1E2E4E", "#F6BE92", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        54,
        PLACE_VB_W,
        142,
        grad=lin_grad(0, 54, 0, 196, "#C27E92", "#FFE8BC", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        120,
        248,
        104,
        grad=rad_grad(480, 120, 248, "#FFF6DA", "#E69676", 0.44, 0.0),
    )
    c.cirrus_streak(192, 20, 178, 2.8, "#FFE8D0", 0.25)
    c.cirrus_streak(736, 22, 184, 3.0, "#F0C8D8", 0.26)
    c.cumulus_bank(312, 40, 146, 13, "#646894", "#CC929E", "#FCE0BC", a=0.38, seed=27)
    c.cumulus_bank(674, 36, 160, 14, "#585C88", "#BE8694", "#F8D4B0", a=0.38, seed=53)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 16, "#FFF2C8", "#E6B478", 0.26)
    for i in range(30):
        sx = 22 + ((i * 233 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 21 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)


def _draw_pastel_rainbow_terrace(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 8 iconic Portobello Road pastel Victorian stucco townhouses spanning full width!
    houses = [
        ("#E89AA8", "#C87886", "#2A4E64", 82.0),   # Blush rose pink
        ("#8EC6D2", "#689EAE", "#8A2E3A", 74.0),   # Duck-egg blue
        ("#F0D67C", "#CEB054", "#284E44", 78.0),   # Buttercream yellow
        ("#B6A0D0", "#8E78AC", "#243654", 72.0),   # Wisteria lavender
        ("#92C2A4", "#6A9A7E", "#8A3442", 80.0),   # Sage mint
        ("#EC9C80", "#C8765C", "#244A58", 74.0),   # Apricot coral
        ("#9AB8E0", "#7290BA", "#944234", 78.0),   # Powder periwinkle
        ("#F4E4CE", "#D4C2AA", "#2E5448", 82.0),   # Warm cream stucco
    ]
    hw = 118.5
    for idx, (col_hi, col_lo, door_col, top_y) in enumerate(houses):
        bx = 6.0 + idx * hw
        # Main pastel stucco facade with subtle sunlit-left -> cool-right plane gradient
        c.rect("mid_architecture", bx, top_y, hw, gy - top_y, grad=lin_grad(bx, top_y, bx + hw, top_y, col_hi, col_lo))
        # Subtle plaster patina flecks
        for fi in range(28):
            c.rect("mid_architecture", bx + 5 + ((fi * 23) % 106), top_y + 10 + ((fi * 17) % 126), 4.0, 1.2, "#FFFFFF" if fi % 2 else "#4A3A3A", a=0.22)
        # Slate mansard roof, crisp white cornice dentils & terracotta chimney pots
        c.poly("mid_architecture", [(bx - 1, top_y), (bx + 8, top_y - 18), (bx + hw - 8, top_y - 18), (bx + hw + 1, top_y)], grad=lin_grad(bx, top_y - 18, bx, top_y, "#546070", "#343E4A"))
        c.rect("mid_architecture", bx + 18, top_y - 28, 13, 12, "#B86652")
        c.rect("mid_architecture", bx + 20, top_y - 33, 3.2, 5.2, "#C87458")
        c.rect("mid_architecture", bx + 26, top_y - 33, 3.2, 5.2, "#C87458")
        # White attic dormer window
        dx_m = bx + hw * 0.5 - 10
        c.rect("mid_architecture", dx_m, top_y - 12, 20, 12, "#FAF6EE")
        c.rect("mid_architecture", dx_m + 3, top_y - 10, 14, 9, "#243240")
        if idx % 2 == 0:
            c.rect("lit_night", dx_m + 4, top_y - 9, 12, 7, "#FFE29C", a=0.76)
        c.cornice_dentils("mid_architecture", bx - 1, top_y - 3, hw + 2, 5.5, "#FFFFFF", "#FFFDF8", "#9E9288")

        # Two crisp Victorian upper sash window rows with white architraves & mullions
        for row_i, wy in enumerate((top_y + 16, top_y + 52)):
            for wx_o in (bx + 18, bx + 68):
                c.rect("mid_architecture", wx_o - 2.5, wy - 2.5, 37, 29, "#FFFFFF")
                c.rect("mid_architecture", wx_o, wy, 32, 24, "#243240")
                c.rect("mid_architecture", wx_o - 3, wy + 25, 38, 2.4, "#F2EAE0")
                if (idx + row_i) % 3 != 1:
                    c.rect("lit_night", wx_o + 1.2, wy + 1.2, 29.6, 21.6, "#FFE29C", a=0.78)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx_o + 15.2, wy, 1.5, 24, "#F8F2E8")
                    c.rect(ln, wx_o, wy + 11.4, 32, 1.3, "#F8F2E8")
            # Ornate black wrought-iron Juliette balcony rail on first floor
            if row_i == 1:
                c.rect("mid_architecture", bx + 10, wy + 17, hw - 20, 1.5, "#1E2428")
                c.rect("mid_architecture", bx + 10, wy + 25, hw - 20, 1.8, "#1E2428")
                for bi_r in range(0, int(hw - 22), 7):
                    c.rect("mid_architecture", bx + 12 + bi_r, wy + 17, 1.1, 8.2, "#1E2428")

        # Ground floor: classic white columned portico doorway OR iconic Notting Hill bookshop bay!
        if idx in (1, 6):
            # Cozy blue/emerald bookshop frontage inside the pastel terrace
            c.rect("mid_architecture", bx + 6, gy - 50, hw - 12, 50, "#1F3C62" if idx == 1 else "#285848")
            c.rect("mid_architecture", bx + 12, gy - 42, hw - 24, 30, "#4E3C2E")
            c.rect("lit_night", bx + 12, gy - 42, hw - 24, 30, "#FFD888", a=0.80)
            for ln in ("mid_architecture", "lit_night"):
                for bi_b in range(7):
                    c.rect(ln, bx + 18 + bi_b * 10.6, gy - 28 + (bi_b % 2) * 2, 6.8, 15 - (bi_b % 2) * 2, ["#D84E44", "#367498", "#E8B442", "#4C8860"][bi_b % 4])
            c.scalloped_awning("mid_architecture", bx + 4, gy - 58, hw - 8, 11, 6, "#1F3C62" if idx == 1 else "#285848", "#FAF4EA", "#141A24")
        else:
            # Iconic pure-white Notting Hill columned entrance portico & contrasting glossy door
            px_d = bx + hw * 0.5 - 20
            c.rect("mid_architecture", px_d - 4, gy - 48, 48, 4.5, "#FFFFFF")
            c.rect("mid_architecture", px_d - 2, gy - 44, 6.0, 44, "#F8F4EC")
            c.rect("mid_architecture", px_d + 36, gy - 44, 6.0, 44, "#F8F4EC")
            c.rect("mid_architecture", px_d + 6, gy - 42, 28, 42, door_col)
            c.path("mid_architecture", f"M{px_d + 6},{gy - 32}Q{px_d + 20},{gy - 42},{px_d + 34},{gy - 32}L{px_d + 34},{gy - 30}L{px_d + 6},{gy - 30}Z", "#26323E")
            c.path("lit_night", f"M{px_d + 8},{gy - 32}Q{px_d + 20},{gy - 40},{px_d + 32},{gy - 32}Z", "#FFE6A4", a=0.88)
            c.ellipse("mid_architecture", px_d + 28, gy - 18, 1.8, 1.8, "#E8C468")
            # Twin glossy ground-floor parlor window & boxwood topiary planters
            c.rect("mid_architecture", bx + 8, gy - 42, 22, 28, "#FFFFFF")
            c.rect("mid_architecture", bx + 10.5, gy - 39.5, 17, 23, "#243240")
            c.rect("lit_night", bx + 11.5, gy - 38.5, 15, 21, "#FFE29C", a=0.78)
            # Potted green boxwood topiaries flanking portico
            for plx in (px_d - 6, px_d + 46):
                c.rect("near_street", plx - 4.0, gy - 10, 8.0, 10, "#2A2E32")
                c.ellipse("near_street", plx, gy - 16, 5.4, 5.8, "#2F5E3E")
                c.ellipse("near_street", plx - 1.5, gy - 18, 2.8, 3.0, "#629C60", a=0.70)

        # Cascading magenta climbing wisteria / bougainvillea strictly along the masonry spandrel band (zero window bleed!)
        if idx in (0, 3, 5, 7):
            for wi_f in range(10):
                fx_w = bx + 10 + ((wi_f * 11) % 98)
                fy_w = top_y + 43.0 + (wi_f % 3) * 2.8
                c.ellipse("mid_architecture", fx_w, fy_w, 4.8, 3.2, "#386842", a=0.86)
                c.ellipse("mid_architecture", fx_w + 1.2, fy_w + 1.8, 3.0, 2.4, "#C45496" if wi_f % 2 else "#9C6CC2", a=0.88)


def _draw_portobello_market_and_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Striped Portobello Road antique market stalls
    for sx_m, c_a, c_b in [(248, "#8E323C", "#F8F2E2"), (442, "#245C52", "#F8EED8"), (638, "#1F3C62", "#F8F2E2")]:
        c.rect("near_street", sx_m, gy - 34, 2.8, 34, "#4A3628")
        c.rect("near_street", sx_m + 66, gy - 34, 2.8, 34, "#4A3628")
        c.rect("near_street", sx_m + 3, gy - 18, 63, 18, "#724C34")
        c.rect("near_street", sx_m + 3, gy - 20, 63, 2.6, "#CAA87A")
        for gi in range(5):
            c.rect("near_street", sx_m + 8 + gi * 11, gy - 26, 7.0, 6.0, ["#E8B648", "#3B7A8C", "#D45848", "#588C54", "#C87CA4"][gi])
        c.scalloped_awning("near_street", sx_m - 3, gy - 44, 75, 11, 6, c_a, c_b, "#1E1618")

    # Overflowing zinc flower buckets bursting with Notting Hill tulips
    for fx_b, fl_col in [(148, "#F2C848"), (166, "#E05A6E"), (800, "#C89CE2"), (818, "#F2C848")]:
        c.poly("near_street", [(fx_b - 5.2, gy - 12), (fx_b + 5.2, gy - 12), (fx_b + 4.0, gy), (fx_b - 4.0, gy)], "#8A949A")
        c.ellipse("near_street", fx_b, gy - 15, 6.2, 4.2, "#386A42")
        for bi_f in (-3, 0, 3):
            c.ellipse("near_street", fx_b + bi_f, gy - 18 + abs(bi_f) * 0.4, 2.6, 2.4, fl_col)

    # Warm festoon string lights arcing across Portobello Road stalls
    for bi in range(19):
        t = bi / 18.0
        bx_f = 228 + t * 504
        by_f = gy - 54 + math.sin(t * math.pi) * 9.0
        c.ellipse("near_street", bx_f, by_f, 1.8, 1.8, "#FFF2C4")
        c.ellipse("lit_night", bx_f, by_f, 2.2, 2.2, "#FFE498", a=0.94)
        c.glow_halo(bx_f, by_f, 7, "#FFD884", "#E68E40", 0.22)

    # Ornate wrought-iron Kensington street lamps casting warm Blue-Hour pools
    for lx in (210, 480, 750):
        c.rect("near_street", lx - 1.6, 152, 3.2, gy - 152, "#1E262A")
        c.poly("near_street", [(lx - 4.4, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.4, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#1E262A")
        c.ellipse("lit_night", lx, 148, 4.2, 4.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 154), (lx + 7, 154), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)

    # Hand-laid Yorkstone Portobello Road slabs & warm pastel puddle reflections
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#AEA89E", "#726C64"))
    stone_cols = ["#BCB6AC", "#98928A", "#CAC4B8", "#868078"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 26 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F6F0E4", a=0.24)
            x_cur += w
            idx += 1
    for px_w, pw_w, py_w, col_w in [
        (210, 48, gy + 28, "#FFD888"),
        (480, 56, gy + 38, "#F2C8E4"),
        (750, 48, gy + 30, "#A8E0E8"),
    ]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.0, col_w, a=0.18)
    for i in range(440):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6F0E6" if i % 2 else "#3E3A36", a=0.20)


def build_notting_hill() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/london/kensington/notting_hill",
        "Notting Hill",
        "Portobello Road · Pastel Terraces · Market Stalls · Bookshop",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky(c)
    _draw_pastel_rainbow_terrace(c)
    _draw_portobello_market_and_lane(c)
    return c.to_scene_dict()
