"""#037 Silver Lake, Los Angeles, California, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Sunset Junction museum-plate craft:
  - Warm apricot-lavender SoCal sunset behind layered Silver Lake hillsides
    dotted w/ cantilevered Mid-Century Modern cliffside bungalows & twinkling
    picture windows above the shimmering Silver Lake Reservoir
  - Iconic painted public stairway (Micheltorena / Sunset Junction rainbow-heart
    risers climbing between wrought-iron rails, agave/prickly-pear planters,
    cascading bougainvillea & twin Mediterranean Italian cypress spires!)
  - Left hero: Sunset Junction Indie Coffee Roastery & Creative Studio (cream
    stucco, cedar soffit, classic SoCal concrete breeze-block screen, brass
    espresso machine, hanging pothos & glowing pendants)
  - Right hero: Dusty-terracotta Vinyl Record Shop & Botanical Florist (mission
    barrel tiles, colorful LP sleeves, flower buckets & Edison string lights)
  - Twin blooming PURPLE JACARANDA trees carpeting the sunlit sidewalk &
    terracotta café patio w/ fallen lavender blossoms, agave planters, wooden
    bench, bistro table/candle, chalkboard easel & spoked commuter bicycle!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _cypress(c: PlaceSceneCanvas, tx: float, gy: float, h: float, w: float, layer: str = "mid_landmark") -> None:
    """Slender sculpted Mediterranean Italian cypress spire (zero raw triangles!)."""
    c.rect(layer, tx - 1.8, gy - 12, 3.6, 14, "#4A3A32")
    pts = [
        (tx, gy - h), (tx + w * 0.36, gy - h * 0.72), (tx + w * 0.50, gy - h * 0.38),
        (tx + w * 0.34, gy - 10), (tx - w * 0.34, gy - 10), (tx - w * 0.50, gy - h * 0.38),
        (tx - w * 0.36, gy - h * 0.72),
    ]
    c.poly(layer, pts, "#2A463A")
    pts_hi = [
        (tx - 0.6, gy - h), (tx + w * 0.08, gy - h * 0.55), (tx - w * 0.14, gy - 11),
        (tx - w * 0.34, gy - 10), (tx - w * 0.50, gy - h * 0.38), (tx - w * 0.36, gy - h * 0.72),
    ]
    c.poly(layer, pts_hi, "#486E58", a=0.78)


def _agave(c: PlaceSceneCanvas, cx: float, gy: float, s: float = 1.0, layer: str = "mid_landmark") -> None:
    for ang, ln, col in [(-1.0, 14, "#50787A"), (-0.52, 17, "#649092"), (0.0, 18, "#7AA6A6"), (0.52, 17, "#5C8688"), (1.0, 14, "#486E70")]:
        ex, ey = cx + math.sin(ang) * ln * s, gy - math.cos(ang) * ln * s
        c.poly(layer, [(cx - 2.2 * s, gy), (ex, ey), (cx + 2.2 * s, gy)], col)


def _draw_sky_hills_and_reservoir(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 182, grad=lin_grad(0, 0, 0, 182, "#B86E82", "#FFE2B6", 0.0, 0.82))
    c.rect("sky_haze", 0, 72, PLACE_VB_W, 84, grad=lin_grad(0, 72, 0, 156, "#E49482", "#FFDCAC", 0.0, 0.30))
    for sx, sw, tilt, a0 in [(336, 54, -22, 0.14), (484, 72, 18, 0.16), (628, 48, 36, 0.12)]:
        c.poly("sky_haze", [(sx - sw * 0.5, 168), (sx + sw * 0.5, 168), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C6", a=a0)
    c.cirrus_streak(242, 24, 214, 3.6, "#FFE6CC", 0.30)
    c.cirrus_streak(668, 28, 206, 3.6, "#FCCCD2", 0.28)
    c.cumulus_bank(474, 46, 198, 19, "#9C7EA8", "#D892A2", "#FDE0B8", a=0.38, seed=7)
    mx, my = 868.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.4)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.4)}Z", "#FFF5D8", a=0.88)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2C088", 0.26)
    for i in range(20):
        c.ellipse("lit_night", 46 + ((i * 193 + 31) % 868), 8 + ((i * 47 + 13) % 58), 1.0 if i % 3 else 1.5, 1.0 if i % 3 else 1.5, "#FFF7DE", a=0.72 if i % 2 else 0.48)

    # Layered Silver Lake hills w/ cantilevered Mid-Century cliffside bungalows!
    c.path("far_horizon", "M0,210L0,126Q136,98,274,118Q412,92,548,108Q684,90,822,118Q906,112,960,124L960,210Z", grad=lin_grad(0, 92, 0, 210, "#766A80", "#4A4858"))
    c.path("far_horizon", "M220,206Q352,130,486,136Q618,124,748,206Z", "#5E5868", a=0.82)
    for hx, hy, hw, bcol in [
        (294, 128, 30, "#EAE2D4"), (342, 118, 28, "#C69478"), (414, 112, 32, "#DFD6C6"),
        (518, 114, 30, "#E4DDD0"), (574, 122, 26, "#D6C4B0"), (632, 118, 32, "#E8DFD2"),
    ]:
        # Stilt columns under cantilevered hillside box
        c.rect("far_horizon", hx + 3, hy + 10, 1.6, 12, "#3E3840")
        c.rect("far_horizon", hx + hw - 4.6, hy + 10, 1.6, 12, "#3E3840")
        c.rect("far_horizon", hx, hy, hw, 10.5, bcol)
        c.rect("far_horizon", hx - 2.4, hy - 1.8, hw + 4.8, 2.4, "#4A4448")
        c.rect("far_horizon", hx + 4, hy + 2.8, hw - 8, 5.2, "#2F3842")
        c.rect("lit_night", hx + 4.8, hy + 3.4, hw - 9.6, 4.0, "#FFE090", a=0.82)
    for tx_c in (284, 330, 382, 558, 616, 672):
        _cypress(c, tx_c, 134 + (tx_c % 3) * 4, 24 + (tx_c % 4) * 3, 7.2, layer="far_horizon")

    # Glimmering Silver Lake Reservoir nestled behind foreground hillside!
    c.rect("mid_water", 268, 174, 434, 36, grad=lin_grad(0, 174, 0, 210, "#3A6E8C", "#6EA4B6"))
    for i in range(18):
        c.wave_glint("mid_water", 300 + ((i * 61) % 368), 179 + (i % 5) * 5.2, 22 + (i % 4) * 10, 1.4, "#FFE0AE", 0.44)
    for i in range(10):
        c.wave_glint("lit_night", 312 + i * 36, 184 + (i % 3) * 6.5, 20 + (i % 3) * 8, 1.4, "#FFE6A0", 0.42)
    # Soft shoreline green bank edge
    c.path("mid_water", "M264,210Q382,196,492,204Q602,196,708,210Z", "#3B5842")


def _draw_rainbow_stairs_and_hillside(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Landscaped terracotta-and-sage hillside flanking the painted stairs
    c.path("mid_landmark", "M282,232L326,158Q398,136,474,142Q556,138,622,162L668,232Z", grad=lin_grad(0, 140, 0, 232, "#4B6E52", "#2F4A38"))
    # Stone hillside retaining terrace wall w/ hand-laid masonry flecks & trailing bougainvillea!
    c.poly("mid_landmark", [(288, 232), (318, 202), (394, 202), (394, 232)], "#C4B4A0")
    c.poly("mid_landmark", [(546, 232), (546, 202), (628, 202), (660, 232)], "#B8A692")
    for mi in range(72):
        mx_w = (318 + (mi * 17) % 72) if mi % 2 == 0 else (550 + (mi * 19) % 76)
        my_w = 205 + ((mi * 11) % 24)
        c.rect("mid_landmark", mx_w, my_w, 8.2 + (mi % 3) * 1.4, 3.2, ("#D8C8B4", "#9E8E7A", "#B8A892")[mi % 3], a=0.58)
    for bx_v, by_v, col_v in [(394, 200, "#C8426E"), (398, 206, "#DF5E84"), (392, 212, "#9E2E52"), (544, 198, "#C8426E"), (548, 204, "#F2789A"), (542, 210, "#B83862")]:
        c.ellipse("mid_landmark", bx_v, by_v, 4.6, 3.6, col_v)
    for i in range(44):
        bx_s = 304 + ((i * 23) % 82) if i % 2 == 0 else 554 + ((i * 29) % 82)
        by_s = 172 + ((i * 17) % 32)
        c.ellipse("mid_landmark", bx_s, by_s, 7.6 + (i % 3) * 1.8, 4.4 + (i % 2) * 1.2, ("#32523E", "#527858", "#3E6248")[i % 3])
        if i % 5 == 0:
            c.ellipse("mid_landmark", bx_s + 1, by_s - 2, 1.8, 1.6, "#DF86A2")
    # Sculpted blue-agave rosettes along retaining wall!
    for ax_p, ay_p, sc in [(328, 202, 0.9), (368, 202, 1.05), (576, 202, 1.0), (618, 202, 0.9)]:
        _agave(c, ax_p, ay_p, sc)
    # Twin tall Mediterranean Italian Cypress spires framing the top stair landing
    _cypress(c, 376, 152, 46, 11.5)
    _cypress(c, 566, 152, 42, 10.5)

    # ===== ICONIC PAINTED SILVER LAKE STAIRS (Micheltorena rainbow-heart risers!) =====
    sx0, sw, n_steps = 402.0, 136.0, 16
    top_y, bot_y = 148.0, gy
    step_h = (bot_y - top_y) / n_steps
    riser_cols = ("#E45C5C", "#F0944C", "#F2C84B", "#6EB87E", "#48A2B2", "#7C74B8", "#D86E9E", "#F4EAE0")
    for i in range(n_steps):
        t = i / (n_steps - 1)
        ry = top_y + i * step_h
        rw = sw - (1.0 - t) * 42.0
        rx = sx0 + (sw - rw) * 0.5
        col = riser_cols[i % len(riser_cols)]
        # Tread top (warm sunlit concrete) + vibrant painted riser!
        c.rect("mid_landmark", rx, ry, rw, step_h * 0.40, "#EAE0D2")
        c.rect("mid_landmark", rx, ry + step_h * 0.40, rw, step_h * 0.62, col)
        # Signature cream/coral geometric heart chevron motif centered on every 2nd riser!
        if i % 2 == 1:
            mx_h = rx + rw * 0.5
            c.poly("mid_landmark", [(mx_h, ry + step_h * 0.90), (mx_h - 4.2, ry + step_h * 0.50), (mx_h + 4.2, ry + step_h * 0.50)], "#FFF6EA", a=0.72)
    # Wrought-iron stair handrails flanking both edges + center rail
    for x_t, x_b in [(sx0 + 21, sx0), (sx0 + sw - 21, sx0 + sw), (sx0 + sw * 0.5, sx0 + sw * 0.5)]:
        c.beam("mid_landmark", x_t, top_y - 6, x_b, bot_y - 6, 1.8, "#2C2E34")
        for pi in range(5):
            pt = pi / 4.0
            px_r = x_t + (x_b - x_t) * pt
            py_r = top_y + (bot_y - top_y) * pt
            c.rect("mid_landmark", px_r - 0.8, py_r - 6, 1.6, 8, "#2C2E34")
    # Soft warm stair uplight glow along painted risers at Blue Hour
    c.ellipse("lit_night", 470, 194, 72, 42, grad=rad_grad(470, 194, 72, "#FFDCA0", "#E88232", 0.24, 0.0))


def _draw_roastery_and_vinyl_florist(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Left Hero: Sunset Junction Indie Coffee Roastery & Creative Studio (x=0..274) =====
    lx, lw, lt = 0.0, 274.0, 96.0
    c.rect("mid_architecture", lx, lt, lw, gy - lt, grad=lin_grad(lx, lt, lx + lw, lt, "#F2EAE0", "#D4C6B4"))
    c.rect("mid_architecture", lx, gy - 14, lw, 14, "#B8A896")
    # Cedar overhanging Mid-Century fascia roof & chimney
    c.rect("mid_architecture", lx, lt - 6, lw + 12, 8.0, "#7C5236")
    c.rect("mid_architecture", lx, lt + 2, lw + 10, 4.5, "#3E5E52")
    c.rect("mid_architecture", 38, lt - 26, 18, 22, "#9C4E3C")
    c.rect("mid_architecture", 35, lt - 29, 24, 3.6, "#DFD2BE")
    # Subtle cream stucco texture flecks + wrought-iron steaming-cup blade sign
    for si in range(64):
        c.rect("mid_architecture", 8 + ((si * 43) % 256), lt + 10 + ((si * 17) % 64), 8.2 + (si % 3) * 1.8, 2.4, "#FFF8EE" if si % 2 else "#C8B8A4", a=0.34)
    c.rect("near_street", 272, 156, 16, 2.0, "#2C282E")
    c.rect("near_street", 276, 159, 9.0, 8.2, "#F4ECE0", rx=1.6)
    c.rect("near_street", 275, 167.0, 11.0, 1.6, "#3C3230")
    # Classic SoCal Mid-Century concrete BREEZE-BLOCK screen (left wing x=16..84)!
    c.rect("mid_architecture", 14, 114, 70, 62, "#C6BEB2", rx=1.4)
    for row in range(5):
        for col_i in range(5):
            bx, by = 18 + col_i * 12.8, 118 + row * 11.4
            c.rect("mid_architecture", bx, by, 9.6, 8.8, "#F2EAE0")
            c.ellipse("mid_architecture", bx + 4.8, by + 4.4, 3.0, 3.0, "#464852")
            c.rect("lit_night", bx + 3.0, by + 2.6, 3.6, 3.6, "#FFD888", a=0.45)
    # Sage-green board-and-batten upper studio bay (x=104..260)
    c.rect("mid_architecture", 104, 108, 156, 68, "#5D7A6C")
    for sx_b in range(112, 256, 12):
        c.rect("mid_architecture", sx_b, 108, 1.4, 68, "#4A6456", a=0.65)
    for wx in (122, 194):
        c.rect("mid_architecture", wx, 120, 48, 34, "#2A343E")
        c.rect("lit_night", wx + 2, 122, 44, 30, "#FFD888", a=0.78)
        c.rect("mid_architecture", wx + 23, 120, 2.0, 34, "#2A343E")
        c.rect("lit_night", wx + 23, 120, 2.0, 34, "#2A343E", a=0.88)
    # Glowing Roastery ground-floor window w/ espresso machine, hanging pothos & pendants!
    c.rect("mid_architecture", 14, 184, 244, 48, "#26282E")
    c.rect("lit_night", 18, 188, 236, 42, "#FFD888", a=0.82)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.88)]:
        c.rect(lay, 28, 216, 156, 12, "#6E4830", a=al)
        c.rect(lay, 46, 204, 20, 12, "#8A949E", rx=1.4, a=al)  # espresso machine
        c.rect(lay, 50, 206, 12, 2.4, "#2A2E34", a=al)
        for mx_c in (84, 102, 122, 146):
            c.rect(lay, mx_c, 211.5, 5.0, 4.5, "#F6EEE2", rx=0.8, a=al)
        for p_x in (62, 126, 196):
            c.rect(lay, p_x - 0.6, 188, 1.2, 10, "#2A1F1D", a=al)
            c.ellipse(lay, p_x, 200, 3.6, 2.6, "#FFF6D2", a=al)
        # Hanging pothos vines silhouetted in sunlit window
        for vx in (212, 234):
            c.ellipse(lay, vx, 196, 5.4, 4.2, "#3C6E4A", a=al)
            c.ellipse(lay, vx + 2, 204, 3.6, 5.2, "#4C8256", a=al)
        c.rect(lay, 134, 186, 2.2, 44, "#2A2424", a=al)
        c.rect(lay, 16, 196, 240, 1.8, "#2A2424", a=al)
    c.scalloped_awning("mid_architecture", 10, 176, 252, 11, 14, "#2F584A", "#F6EEE2", "#1E1618")

    # ===== Right Hero: Silver Lake Vinyl Record Shop & Botanical Florist (x=698..960) =====
    rx, rw, rt = 698.0, 264.0, 108.0
    c.rect("mid_architecture", rx, rt, rw, gy - rt, grad=lin_grad(rx, rt, rx + rw, rt, "#E4B29C", "#BE8672"))
    # Arched Spanish-Modern parapet gable + terracotta barrel-tile eaves
    c.path("mid_architecture", f"M{_r(rx + 66)},{_r(rt)}Q{_r(rx + 132)},{_r(rt - 22)},{_r(rx + 198)},{_r(rt)}Z", "#D8A28C")
    c.rect("mid_architecture", rx - 3, rt - 3, rw + 6, 5.5, "#A84E3C")
    for tr in range(int(rx), 960, 8):
        c.ellipse("mid_architecture", tr + 3, rt + 3.0, 4.2, 2.6, "#8C3C2E")
    for bi in range(148):
        c.rect("mid_architecture", rx + 8 + ((bi * 37) % 244), rt + 12 + ((bi * 19) % 60), 8.6 + (bi % 3) * 1.8, 2.6, ("#F4CCB8", "#A87462", "#CC9480")[bi % 3], a=0.36)
    # Upper studio apartment windows w/ voussoirs, full balusters & geranium flower boxes!
    for wx in (rx + 28, rx + 112, rx + 194):
        for vi in range(5):
            c.ellipse("mid_architecture", wx + 4 + vi * 7.0, rt + 20 + abs(vi - 2) * 3.0, 2.6, 2.6, "#EFE0CC")
        c.arch_win("mid_architecture", wx, rt + 18, 36, 36, "#2C343E")
        c.arch_win("lit_night", wx + 1.5, rt + 19.5, 33, 33, "#FFD680", a=0.78)
        c.rect("mid_architecture", wx + 1.8, rt + 24, 4.4, 28, "#744A3A", a=0.45)
        c.rect("lit_night", wx + 1.8, rt + 24, 4.4, 28, "#744A3A", a=0.52)
        c.rect("mid_architecture", wx + 17.2, rt + 22, 1.6, 30, "#2C343E")
        c.rect("lit_night", wx + 17.2, rt + 22, 1.6, 30, "#2C343E", a=0.88)
        c.rect("mid_architecture", wx - 3, rt + 52, 42, 2.2, "#2C2830")
        c.rect("mid_architecture", wx - 3, rt + 44, 42, 1.6, "#2C2830")
        for bi_r in range(0, 42, 6):
            c.rect("mid_architecture", wx - 2 + bi_r, rt + 44, 1.1, 8.2, "#2C2830")
        for fl_i in range(4):
            c.ellipse("mid_architecture", wx + 6 + fl_i * 7.6, rt + 51.0, 3.0, 2.4, "#3C6E48")
            c.ellipse("mid_architecture", wx + 6 + fl_i * 7.6, rt + 49.5, 2.0, 1.8, "#E24C58" if fl_i % 2 else "#F4B844")
    # Ground bays: Vinyl Record Shop (left) + Botanical Florist (right)
    c.rect("mid_architecture", rx + 12, 184, 240, 48, "#28262C")
    c.rect("lit_night", rx + 16, 188, 232, 42, "#FFDC8C", a=0.82)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.88)]:
        # Colorful vinyl LP sleeves displayed on slanted wooden rack
        for li, lcol in enumerate(["#E25A4C", "#3A8896", "#EAB838", "#6E5290", "#4A7C58", "#DC788E"]):
            lx_s = rx + 24 + li * 16.5
            c.rect(lay, lx_s, 200, 13.0, 13.0, lcol, rx=0.6, a=al)
            c.ellipse(lay, lx_s + 11.0, 206.5, 4.0, 4.0, "#1C1A20", a=al * 0.90)  # vinyl LP disc peeking!
        # Florist potted monstera & flower buckets
        for fi, fcol in enumerate(["#E85C72", "#F2C038", "#9272C8", "#F6EFE4"]):
            fx_b = rx + 150 + fi * 22
            c.rect(lay, fx_b, 214, 12, 14, "#B86E4E", a=al)
            c.ellipse(lay, fx_b + 6, 210, 6.2, 4.8, "#3C6E48", a=al)
            c.ellipse(lay, fx_b + 6, 206, 3.6, 2.6, fcol, a=al)
        c.rect(lay, rx + 132, 186, 2.2, 44, "#2A2424", a=al)
        c.rect(lay, rx + 14, 196, 236, 1.8, "#2A2424", a=al)
    c.scalloped_awning("mid_architecture", rx + 8, 176, 122, 11, 8, "#345464", "#F6EEE2", "#1E1618")
    c.scalloped_awning("mid_architecture", rx + 134, 176, 122, 11, 8, "#C45E4A", "#F6EEE2", "#1E1618")


def _draw_jacarandas_and_sidewalk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sunlit Silver Lake Sidewalk + Terracotta Café Patio Apron!
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy - 2, 0, gy + 90, "#D4C8BA", "#AC9E90"))
    # Warm terracotta patio tiles outside Indie Roastery (x=0..274)
    t_cols = ("#C47A5E", "#B26A50", "#D0886A", "#A86048")
    for row in range(4):
        py = gy + 2 + row * 12.2
        off = 12 if row % 2 else 0
        for ci in range(12):
            c.rect("ground_surface", -4 + off + ci * 23.6, py, 21.8, 10.2, t_cols[(ci + row * 3) % 4], a=0.72, rx=0.8)
    for jx in range(280, 960, 68):
        c.rect("ground_surface", jx, gy - 2, 1.4, 90, "#8E8274", a=0.34)
    for i in range(420):
        fx, fy = (i * 59 + (i % 7) * 17) % 956, gy + 2 + ((i * 23) % 82)
        if not (fx < 274 and fy < gy + 50):
            c.rect("ground_surface", fx, fy, 3.6 + (i % 3) * 1.2, 1.3, ("#EFE6D8", "#84786C", "#BAAEA0")[i % 3], a=0.36)

    # Overhead Sunset Junction warm Edison string lights draped beside Roastery patio!
    c.cable_quad("near_street", 272, 128, 330, 146, 386, 134, 1.2, "#362E34", steps=14)
    for i in range(1, 8):
        t = i / 8.0
        mt = 1.0 - t
        bx = mt * mt * 272 + 2 * mt * t * 330 + t * t * 386
        by = mt * mt * 128 + 2 * mt * t * 146 + t * t * 134 + 2.4
        c.ellipse("near_street", bx, by, 1.9, 2.2, "#FFF4C8")
        c.glow_halo(bx, by, 10, "#FFE48E", "#E88232", 0.42)

    # Twin Lush Blooming PURPLE JACARANDA Trees (signature Silver Lake spring icon!)
    for tx, h, rx_c, sd in [(306, 138, 42, 4), (664, 134, 42, 10)]:
        c.botanical_tree(tx=tx, gy=gy + 2, height=h, crown_rx=rx_c, crown_ry=33, deep_col="#4C386A", mid_col="#8668B4", hi_col="#B494DE", rim_col="#DFCAF6", bark_dark="#4E4246", bark_lit="#8E7E7C", seed=sd, bounce_glow=True)

    # Carpet of Fallen Lavender Jacaranda Blossoms framing BOTH trees!
    for i in range(210):
        side = 0 if i % 2 == 0 else 1
        cx_j = 306 if side == 0 else 664
        lx = cx_j - 78 + ((i * 53 + i * i * 7) % 156)
        ly = gy + 2 + ((i * 19 + i * 5) % 68)
        c.ellipse("ground_surface", lx, ly, 2.1 + (i % 2) * 0.7, 1.1, ("#B696DE", "#8C6EB8", "#DFCCF6", "#9E7EC8")[i % 4], a=0.80)

    # Vintage Silver Lake Park Globe Streetlamps + downward Blue-Hour cones
    for lx in (386.0, 566.0, 686.0):
        c.poly("ground_surface", [(lx - 8, gy + 2), (lx + 8, gy + 2), (lx + 24, gy + 15), (lx + 6, gy + 17)], "#241926", a=0.22)
        c.rect("near_street", lx - 2.0, gy - 82, 4.0, 86, "#323A36")
        c.ellipse("near_street", lx, gy - 86, 5.2, 6.0, "#FFF4D0")
        c.ellipse("lit_night", lx, gy - 86, 3.6, 4.2, "#FFFFFF", a=0.88)
        c.glow_halo(lx, gy - 86, 24, "#FFE498", "#E88232", 0.44)
        c.poly("lit_night", [(lx - 8, gy - 80), (lx + 8, gy - 80), (lx + 34, gy + 24), (lx - 34, gy + 24)], grad=lin_grad(lx, gy - 80, lx, gy + 24, "#FFD880", "#E88232", 0.12, 0.0))

    # Patio Bistro Table + Chairs + Candle & Chalkboard Easel (outside Roastery)
    tx_c, ty_c = 176.0, gy + 16.0
    c.ellipse("ground_surface", tx_c + 16, ty_c + 10, 25, 3.8, "#241926", a=0.26)
    c.rect("ground_surface", tx_c + 14.5, ty_c - 6, 3.0, 15.5, "#2E2C34")
    c.ellipse("ground_surface", tx_c + 16, ty_c - 6, 12.5, 3.5, "#F6EEE2")
    c.rect("ground_surface", tx_c + 14.6, ty_c - 10.8, 2.8, 4.0, "#FFF2C8")
    c.glow_halo(tx_c + 16, ty_c - 12, 11, "#FFE48A", "#E88232", 0.40)
    for cx_ch in (tx_c + 1.0, tx_c + 31.0):
        c.rect("ground_surface", cx_ch - 4.0, ty_c - 11.5, 8.0, 2.0, "#423C3E")
        c.rect("ground_surface", cx_ch - 4.0, ty_c - 4, 8.0, 2.2, "#5C463A")
        c.rect("ground_surface", cx_ch - 3.8, ty_c - 11.5, 1.6, 20.5, "#2E2C34")
        c.rect("ground_surface", cx_ch + 2.2, ty_c - 4, 1.6, 13.0, "#2E2C34")
    c.poly("ground_surface", [(228, gy + 18), (232, gy + 1), (241, gy + 1), (245, gy + 18)], "#383236")
    c.rect("ground_surface", 231.5, gy + 3, 10, 10.5, "#23252A")
    for cy_l in (gy + 6, gy + 9.0, gy + 11.8):
        c.rect("ground_surface", 233.0, cy_l, 7.0, 1.0, "#EDE4D0", a=0.72)

    # Concrete Agave & Succulent Planters + Wooden Park Bench + Spoked Terracotta Commuter Bike!
    for px in (254.0, 696.0):
        c.ellipse("ground_surface", px + 13, gy + 15, 15, 3.0, "#241926", a=0.26)
        c.rect("ground_surface", px, gy + 1, 26, 13, "#DFD4C6", rx=2.2)
        c.rect("ground_surface", px - 1.5, gy - 1.2, 29, 2.8, "#F2EAE0")
        _agave(c, px + 13, gy - 1.2, 0.86, layer="ground_surface")
    bx_b, by_b = 588.0, gy + 10.0
    c.ellipse("ground_surface", bx_b + 24, by_b + 12, 26, 3.2, "#241926", a=0.26)
    for dy_s, col_s in [(-5, "#A47248"), (-0.5, "#8E5E38"), (4.0, "#B48054")]:
        c.rect("ground_surface", bx_b, by_b + dy_s, 48, 3.4, col_s)
    for leg in (bx_b + 5, bx_b + 41):
        c.rect("ground_surface", leg, by_b - 6, 3.0, 17, "#2C2E32")
    bk_x, bk_y = 876.0, gy + 16.0
    for wx_b in (bk_x - 8, bk_x + 12):
        c.ellipse("ground_surface", wx_b, bk_y - 4.0, 6.8, 6.8, "#282C32")
        c.ellipse("ground_surface", wx_b, bk_y - 4.0, 4.8, 4.8, "#C6B8A8")
        c.beam("ground_surface", wx_b - 4.4, bk_y - 4.0, wx_b + 4.4, bk_y - 4.0, 0.7, "#565C64")
        c.beam("ground_surface", wx_b, bk_y - 8.4, wx_b, bk_y + 0.4, 0.7, "#565C64")
    for x0, y0, x1, y1 in [(bk_x - 8, bk_y - 4.0, bk_x + 2, bk_y - 12.0), (bk_x + 2, bk_y - 12.0, bk_x + 12, bk_y - 4.0), (bk_x - 8, bk_y - 4.0, bk_x + 5, bk_y - 4.0), (bk_x + 12, bk_y - 4.0, bk_x + 10, bk_y - 17.0)]:
        c.beam("ground_surface", x0, y0, x1, y1, 2.0, "#C84E3C")
    c.rect("ground_surface", bk_x - 0.5, bk_y - 14.5, 6.2, 2.0, "#4E3426")
    c.rect("ground_surface", bk_x + 6.5, bk_y - 18.2, 6.0, 1.8, "#343840")
    c.rect("ground_surface", bk_x + 12.6, bk_y - 16.5, 5.8, 4.6, "#C49A64", rx=0.6)
    c.ellipse("lit_night", bk_x + 13.0, bk_y - 18.2, 1.4, 1.4, "#FFF4CE", a=0.90)

    for sx_p, r_s, col, a0 in [(140, 102, "#FFD882", 0.26), (824, 108, "#FFD882", 0.26)]:
        c.ellipse("lit_night", sx_p, gy + 18, r_s, 18, grad=rad_grad(sx_p, gy + 18, r_s, col, "#E88232", a0, 0.0))


def build_silver_lake() -> dict[str, Any]:
    c = PlaceSceneCanvas(place_id="us/la/silver_lake", name="Silver Lake", subtitle="Sunset Junction · Painted Stairs · Jacarandas", ground_y=PLACE_GROUND_Y)
    _draw_sky_hills_and_reservoir(c)
    _draw_rainbow_stairs_and_hillside(c)
    _draw_roastery_and_vinyl_florist(c)
    _draw_jacarandas_and_sidewalk(c)
    return c.to_scene_dict()
