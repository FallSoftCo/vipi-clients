"""#015 Vancouver · Gastown, Canada — v6.2 Master-Craft Rain-Slick Twilight Plate.

Monument Valley x Studio Ghibli x Water Street Victorian heritage editorial craft:
  - Moody copper-apricot Pacific twilight w/ double sunset shafts, 4-bank cumulus, 5 cirrus
    streaks, gulls, quadratic-Bezier crescent moon (zero cutout disc!) & 16 twilight stars
  - Mist-veiled North Shore peaks, Harbour Centre UFO lookout saucer & downtown glass towers
    framing the iconic narrow flatiron Hotel Europe wedge & copper turret at Maple Tree Square
  - Hero centerpiece: whistling Gastown Steam Clock (beveled granite curb island, brass corner
    pilasters, glass cabinet w/ hanging weights & boiler pipes, 12-tick backlit clock dial w/
    5:45 hands, copper cupola, 5 brass whistle pipes & billowing backlit white steam plumes)
  - 6 unique late-Victorian Water Street terracotta/oxblood brick & sandstone warehouse lofts
    (varied heights, hash-scattered brick courses, corbeled dentil cornices, chimneys, iron
    fire escapes, Romanesque arched windows w/ curtains & interiors, mullioned shopfront
    display windows, scalloped awnings w/ shadows, blade signs, planters & festoon bulbs)
  - Ornate black five-globe cast-iron Gastown streetlamps, 2 sculpted autumn maple/elm trees
    draped in sparkling warm-white fairy-light canopies, and rain-slick herringbone red-brick
    & granite cobblestone paving reflecting amber lamps & subtle emerald/crimson shop neon
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _draw_sky_and_backdrop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 136, grad=lin_grad(0, 52, 0, 188, "#EA967A", "#FEE4BC", 0.0, 0.56))
    c.rect("sky_haze", 0, 118, PLACE_VB_W, 64, grad=lin_grad(0, 118, 0, 182, "#FFE0B8", "#FFF0D4", 0.0, 0.28))
    c.poly("sky_haze", [(262, 0), (420, 0), (508, 188), (324, 188)], grad=lin_grad(340, 0, 416, 188, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(526, 0), (636, 0), (698, 188), (582, 188)], grad=lin_grad(584, 0, 640, 188, "#FFD8B6", "#FFD8B6", 0.10, 0.0))
    for cx, cy, cw, ch, col, al in [
        (168, 22, 184, 4.2, "#FFE8D2", 0.30), (392, 34, 148, 3.2, "#FFF2DE", 0.26),
        (548, 18, 132, 3.0, "#FDE4D0", 0.24), (664, 28, 170, 4.0, "#FCDED0", 0.28),
        (828, 24, 136, 3.4, "#FCD6C4", 0.24),
    ]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(156, 56, 222, 28, "#968AB0", "#CE98A4", "#FDE4C8", a=0.46, seed=4)
    c.cumulus_bank(784, 52, 226, 28, "#9084AA", "#C894A0", "#FCDEC4", a=0.44, seed=9)
    c.cumulus_bank(402, 68, 144, 18, "#ACA0BE", "#E4B4B2", "#FFEBD0", a=0.26, seed=14)
    c.cumulus_bank(592, 74, 126, 16, "#ACA2C0", "#E2B6B0", "#FFEAD0", a=0.22, seed=21)
    for gx, gy_b, gs in [(352, 50, 0.80), (496, 40, 0.65), (618, 48, 0.72)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#463E56", a=0.52)
    # True quadratic-Bezier crescent moon (zero disc cutout artifact!) & 16 stars
    c.path("lit_night", "M586.5,18.5Q577.0,25.5,587.5,32.5Q595.5,33.0,597.0,29.0Q586.0,30.0,586.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(586, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (108, 18), (264, 14), (424, 22), (546, 14), (748, 24), (882, 14), (352, 30), (506, 10),
        (674, 28), (192, 34), (468, 20), (818, 22), (308, 24), (640, 36), (446, 12), (710, 14),
    ]):
        sr = 1.4 if i % 3 == 0 else (0.95 if i % 2 == 0 else 1.15)
        c.ellipse("lit_night", sx, sy, sr, sr, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # Mist-veiled North Shore peaks + downtown Vancouver glass podium backdrop
    c.path("far_horizon", f"M0,{gy}L140,128L264,138L364,114L448,136L524,108L618,132L748,118L896,136L964,126L964,{gy}Z", grad=lin_grad(480, 108, 480, gy, "#64768C", "#3A4858"))
    for px, py in [(364, 114), (524, 108), (748, 118)]:
        c.poly("far_horizon", [(px - 18, py + 16), (px, py), (px + 16, py + 15), (px + 2, py + 11)], "#F2ECEC", a=0.62)
    c.rect("far_horizon", 0, 142, PLACE_VB_W, 44, grad=lin_grad(0, 142, 0, 186, "#FCE8D8", "#FCE8D8", 0.0, 0.28))

    # Distant teal glass towers & dark heritage podium closing Water Street vista
    for tx, tw, th, col in [(330, 22, 86, "#4A7280"), (402, 24, 96, "#547E8C"), (430, 26, 72, "#466C7A"), (498, 22, 84, "#5A8490")]:
        c.rect("mid_landmark", tx, gy - th, tw, th, grad=lin_grad(tx, gy - th, tx + tw, gy, mix(col, "#FFE8D4", 0.18), mix(col, "#22303C", 0.30)))
        for wy_g in range(int(gy - th + 8), int(gy - 34), 8):
            for wx_g in range(int(tx + 3), int(tx + tw - 4), 6):
                if (wx_g + wy_g) % 3 != 0:
                    c.rect("lit_night", wx_g, wy_g, 2.8, 3.6, "#FFE2A2" if wx_g % 4 != 0 else "#98DCE8", a=0.72)
    c.rect("mid_landmark", 322, gy - 42, 232, 42, "#383F4C")
    for wx_p in range(334, 544, 18):
        if 448 < wx_p < 496:
            continue
        c.rect("mid_landmark", wx_p, gy - 30, 8.5, 11, "#4B5666")
        c.rect("lit_night", wx_p + 1, gy - 29, 6.5, 9, "#F2B656", a=0.76)

    # Harbour Centre UFO Lookout tower peeking behind Water Street roofs (x=372!)
    hcx = 372.0
    c.rect("mid_landmark", hcx - 12, gy - 156, 24, 116, grad=lin_grad(hcx - 12, gy - 156, hcx + 12, gy - 40, "#5C7886", "#3E5260"))
    for wy_h in range(int(gy - 146), int(gy - 46), 10):
        c.rect("mid_landmark", hcx - 7, wy_h, 4.0, 5.0, "#7AA4B2", a=0.38)
        c.rect("mid_landmark", hcx + 3, wy_h, 4.0, 5.0, "#7AA4B2", a=0.28)
        if wy_h % 20 == 0:
            c.rect("lit_night", hcx - 7, wy_h, 4.0, 5.0, "#FFE2A2", a=0.76)
    c.ellipse("mid_landmark", hcx, gy - 158, 21, 7.0, "#FAF6EE")
    c.rect("mid_landmark", hcx - 17, gy - 161, 34, 3.6, "#364A58")
    c.rect("lit_night", hcx - 16, gy - 160.5, 32, 2.4, "#FFE8A8", a=0.94)
    c.rect("mid_landmark", hcx - 1.1, gy - 182, 2.2, 22, "#D8D4CC")
    c.glow_halo(hcx, gy - 182, 6, "#FF8A7A", "#C84238", 0.72)
    c.glow_halo(hcx, gy - 158, 20, "#FFE6A8", "#508EB4", 0.44)


def _draw_steam_clock_and_hotel_europe(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR LANDMARK 1: FLATIRON HOTEL EUROPE WEDGE & TURRET (x=548..624!) =====
    ex, ew, eh = 548.0, 74.0, 128.0
    hy = gy - eh
    c.rect("mid_landmark", ex, hy, ew, eh, grad=lin_grad(ex, hy, ex + ew, gy, "#EFE8DC", "#BFB6A8"))
    for sr_e in range(10):
        c.rect("mid_landmark", ex + 4, hy + 16 + sr_e * 9.5, ew - 8, 1.0, "#9E9486", a=0.28)
    # Curved flatiron prow turret & sculpted ribbed verdigris copper dome!
    c.rect("mid_landmark", ex - 6, hy - 4, 24, eh + 4, grad=lin_grad(ex - 6, hy, ex + 18, gy, "#FAF4EA", "#C6BDB0"))
    c.path("mid_landmark", f"M{_r(ex - 9)},{_r(hy - 2)}Q{_r(ex + 6)},{_r(hy - 24)},{_r(ex + 21)},{_r(hy - 2)}Z", grad=lin_grad(ex - 9, hy - 24, ex + 21, hy - 2, "#6AA89E", "#2D5C56"))
    for rib_x in (-1, 6, 13):
        c.beam("mid_landmark", ex + rib_x, hy - 2, ex + 6, hy - 20, 0.85, "#92CAC2" if rib_x < 6 else "#224642", a=0.52)
    c.rect("mid_landmark", ex + 5.2, hy - 28, 1.6, 8.0, "#DFB452")
    c.ellipse("mid_landmark", ex + 6.0, hy - 28.5, 1.8, 1.8, "#F4CA68")
    c.cornice_dentils("mid_landmark", ex - 9, hy - 3, ew + 11, 6.2, "#DFD6C6", "#F6EFE2", "#2B1E1E")
    for wy_e in (hy + 14, hy + 42, hy + 70):
        for wx_e in (ex + 2, ex + 26, ex + 48):
            c.rect("mid_landmark", wx_e - 1.5, wy_e - 2.6, 17, 2.6, "#FAF4EC")
            c.rect("mid_landmark", wx_e, wy_e, 14, 18, "#38424E", rx=3.2)
            c.poly("mid_landmark", [(wx_e + 1.5, wy_e + 17), (wx_e + 7, wy_e + 1.5), (wx_e + 9.5, wy_e + 1.5), (wx_e + 4, wy_e + 17)], "#C4E2F0", a=0.22)
            c.rect("lit_night", wx_e + 1, wy_e + 1, 12, 16, grad=rad_grad(wx_e + 7, wy_e + 9, 10, "#FFF4C4", "#E69238", 0.94, 0.74), rx=2.6)
            c.rect("mid_architecture", wx_e + 6.5, wy_e, 1.0, 18, "#FAF4EC", a=0.68)
            c.rect("lit_night", wx_e + 6.5, wy_e + 1, 1.0, 16, "#342824", a=0.72)
            c.rect("lit_night", wx_e + 1, wy_e + 8.5, 12, 0.9, "#342824", a=0.68)
            c.rect("mid_landmark", wx_e - 1, wy_e + 18, 16, 1.8, "#C6BEB0")
    c.scalloped_awning("mid_landmark", ex - 6, gy - 36, ew + 4, 6.8, 6, "#2F584A", "#FAF4E8")
    c.rect("mid_landmark", ex - 2, gy - 29, ew - 4, 29, "#242228")
    c.rect("lit_night", ex + 2, gy - 27, ew - 12, 23, grad=rad_grad(ex + ew * 0.5, gy - 15, 28, "#FFEEC0", "#D87A34", 0.88, 0.62))
    for mx_e in (ex + 22, ex + 44):
        c.rect("mid_landmark", mx_e, gy - 29, 1.6, 29, "#3A3638")
    # Iconic hanging Hotel Europe blade sign!
    c.rect("mid_landmark", ex - 16, gy - 88, 12, 2.0, "#242228")
    c.rect("mid_landmark", ex - 15, gy - 86, 10, 32, "#2F584A", rx=1.4)
    c.rect("mid_landmark", ex - 13, gy - 83, 6, 26, "#DFB452", a=0.82, rx=0.8)
    c.rect("lit_night", ex - 12, gy - 81, 4, 22, "#FFE8A8", a=0.90, rx=0.6)

    # ===== STAR LANDMARK 2: ICONIC GASTOWN STEAM CLOCK (x=472!) =====
    cx = 472.0
    # Granite curb island & beveled cast-iron pedestal
    c.rect("mid_landmark", cx - 28, gy - 4, 56, 4, "#B8B0A4", rx=1.2)
    c.rect("mid_landmark", cx - 20, gy - 15, 40, 11, "#2A2C30", rx=1.2)
    c.rect("mid_landmark", cx - 15, gy - 80, 30, 65, grad=lin_grad(cx - 15, gy - 80, cx + 15, gy - 15, "#3B3F46", "#1E2024"))
    for ox in (-14.5, 11.8):
        c.rect("mid_landmark", cx + ox, gy - 80, 2.7, 65, "#C89B4C")
    for ry_r in (gy - 74, gy - 22):
        c.rect("mid_landmark", cx - 15, ry_r, 30, 2.0, "#D4A852")
    # Illuminated glass weights cabinet revealing hanging brass weights & copper boiler pipes!
    c.rect("mid_landmark", cx - 9.0, gy - 58, 18, 30, "#202224", rx=0.8)
    c.rect("lit_night", cx - 8.0, gy - 57, 16, 28, grad=rad_grad(cx, gy - 43, 16, "#FFE8A4", "#C87828", 0.90, 0.60))
    for wx_p in (-4.4, 0.0, 4.4):
        c.rect("mid_landmark", cx + wx_p - 0.9, gy - 55, 1.8, 24, "#DFB452")
        c.rect("lit_night", cx + wx_p - 0.9, gy - 55, 1.8, 24, "#8A5E26", a=0.72)
    c.rect("mid_landmark", cx - 6.0, gy - 34, 12, 3.0, "#B86E42")
    # Brass collar, backlit 12-tick clock face & razor-sharp 5:45 hands!
    c.rect("mid_landmark", cx - 18, gy - 83, 36, 4.4, "#D4A852")
    c.rect("mid_landmark", cx - 15, gy - 115, 30, 32, "#2A2C30")
    c.ellipse("mid_landmark", cx, gy - 99, 11.2, 11.2, "#C89B4C")
    c.ellipse("mid_landmark", cx, gy - 99, 9.2, 9.2, "#FAF4E4")
    c.ellipse("lit_night", cx, gy - 99, 9.2, 9.2, grad=rad_grad(cx, gy - 99, 9.5, "#FFF8D4", "#F2B658", 0.98, 0.86))
    for h_i in range(12):
        ang = (h_i / 12.0) * math.tau
        tx_d, ty_d = cx + math.cos(ang) * 7.2, gy - 99 + math.sin(ang) * 7.2
        c.ellipse("mid_landmark", tx_d, ty_d, 0.7, 0.7, "#262220")
        c.ellipse("lit_night", tx_d, ty_d, 0.7, 0.7, "#262220", a=0.90)
    c.beam("mid_landmark", cx, gy - 99, cx + 1.5, gy - 93.5, 1.3, "#262220")
    c.beam("mid_landmark", cx, gy - 99, cx - 6.2, gy - 99.0, 1.1, "#262220")
    c.beam("lit_night", cx, gy - 99, cx + 1.5, gy - 93.5, 1.3, "#262220", a=0.94)
    c.beam("lit_night", cx, gy - 99, cx - 6.2, gy - 99.0, 1.1, "#262220", a=0.94)
    # Verdigris copper dome cupola, 5 brass whistle pipes w/ flared rims & curling steam plumes!
    c.poly("mid_landmark", [(cx - 18, gy - 115), (cx + 18, gy - 115), (cx + 11.5, gy - 126), (cx - 11.5, gy - 126)], "#3D6E6A")
    for wi, wh in [(-8.6, 13), (-4.3, 16), (0, 20), (4.3, 16), (8.6, 13)]:
        c.rect("mid_landmark", cx + wi - 1.35, gy - 126 - wh, 2.7, wh, "#DFB452", rx=0.6)
        c.rect("mid_landmark", cx + wi - 1.9, gy - 126 - wh, 3.8, 1.8, "#F4CA68", rx=0.4)
    # Organic multi-lobe billowing white steam plumes curling gently & dispersing into twilight!
    for sx_s, sy_s, rx_s, ry_s, sa_s in [
        (cx - 5, gy - 148, 8.5, 6.2, 0.44), (cx + 3, gy - 152, 12.0, 8.0, 0.40),
        (cx + 12, gy - 158, 9.5, 7.2, 0.36), (cx + 21, gy - 166, 15.5, 9.2, 0.28),
        (cx + 13, gy - 168, 10.0, 6.8, 0.24), (cx + 34, gy - 175, 19.0, 9.6, 0.19),
        (cx + 46, gy - 183, 22.0, 8.4, 0.13), (cx + 62, gy - 191, 24.0, 7.2, 0.08),
    ]:
        c.ellipse("mid_landmark", sx_s, sy_s, rx_s, ry_s, "#F6F0EC", a=sa_s)
        c.ellipse("lit_night", sx_s, sy_s, rx_s * 0.9, ry_s * 0.85, "#FFE8C2", a=sa_s * 0.50)
    c.rect("mid_landmark", cx - 10, gy - 11, 20, 4.0, "#464C54", rx=0.6)
    for g_x in range(int(cx - 8), int(cx + 9), 4):
        c.rect("mid_landmark", g_x, gy - 10.5, 1.4, 3.0, "#1E2024")
    c.glow_halo(cx, gy - 108, 38, "#FFE6A8", "#E88E38", 0.48)


def _draw_victorian_warehouses(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    blocks = [
        (-4, 114, 142, "#9F4C3E", "#2F584A", True, "#4AE8B6"),
        (108, 116, 124, "#B8664C", "#7E2E36", False, "#FF9A76"),
        (222, 108, 114, "#C47858", "#2B4E58", False, "#FFE2A2"),
        (626, 112, 118, "#BA684E", "#7E2E36", False, "#FF9A76"),
        (736, 116, 138, "#A24E40", "#2F584A", True, "#4AE8B6"),
        (850, 114, 124, "#C27256", "#345C4E", False, "#FFE2A2"),
    ]
    for idx, (hx, hw, hh, brick, awning_col, has_escape, neon_col) in enumerate(blocks):
        hy = gy - hh
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, brick, mix(brick, "#381E20", 0.34)))
        # Hash-scattered aged brick tonal courses (zero modulo stripes!)
        for r_i in range(11):
            for k_i in range(4):
                px_b = hx + 5 + _pseudo(idx * 41 + r_i * 13 + k_i, 2.7) * max(10.0, hw - 20.0)
                c.rect("mid_architecture", px_b, hy + 15 + r_i * 9.5, 11.5, 3.2, mix(brick, "#FFE2C8", 0.20) if (r_i + k_i) % 2 == 0 else mix(brick, "#3E1B1A", 0.20), a=0.34, rx=0.4)
        # Carved sandstone dentil cornice & chimney pots
        c.cornice_dentils("mid_architecture", hx - 2, hy - 3, hw + 4, 8.4, "#DFD6C6", "#F6EFE2", "#2B1E1E")
        if idx in (0, 2, 4):
            cx_c = hx + 16 if idx != 2 else hx + hw - 26
            c.rect("mid_architecture", cx_c, hy - 18, 12, 16, "#8A4236")
            c.rect("mid_architecture", cx_c - 2, hy - 20, 16, 2.8, "#DFD6C6")
            c.rect("mid_architecture", cx_c + 2.5, hy - 24, 3.0, 4.0, "#B86E4A")
            c.rect("mid_architecture", cx_c + 6.8, hy - 24, 3.0, 4.0, "#B86E4A")
        # Romanesque Revival arched sandstone-trimmed windows w/ curtains, sky glints & interiors!
        for wy in (hy + 22, hy + 56):
            for wx in (hx + 16, hx + hw - 40):
                c.rect("mid_architecture", wx - 2.5, wy - 4, 29, 28, "#E4DBD0", rx=6.0)
                c.rect("mid_architecture", wx + 9.5, wy - 5.6, 5.0, 3.2, "#FAF4EC")
                c.rect("mid_architecture", wx, wy, 24, 24, "#38404A", rx=4.5)
                c.poly("mid_architecture", [(wx + 1, wy + 2), (wx + 6, wy + 2), (wx + 4.5, wy + 23), (wx + 1, wy + 23)], "#5E4C46", a=0.38)
                c.poly("mid_architecture", [(wx + 3, wy + 22), (wx + 12, wy + 2), (wx + 16, wy + 2), (wx + 7, wy + 22)], "#C4E2F0", a=0.22)
                c.rect("lit_night", wx + 1, wy + 1, 22, 22, grad=rad_grad(wx + 12, wy + 12, 15, "#FFF4C4", "#E69238", 0.96, 0.78), rx=4.0)
                c.ellipse("lit_night", wx + 12, wy + 5.5, 2.2, 1.8, "#FFFCE4", a=0.92)
                c.rect("lit_night", wx + 4, wy + 16, 16, 5.0, "#4E3426", a=0.38)
                c.rect("mid_architecture", wx + 11.4, wy, 1.2, 24, "#EAE2D4", a=0.72)
                c.rect("lit_night", wx + 11.4, wy, 1.2, 24, "#342824", a=0.78)
                c.rect("lit_night", wx + 1, wy + 11.5, 22, 1.0, "#342824", a=0.70)
        # Cast-iron diagonal fire escape on taller corner warehouses!
        if has_escape:
            fex = hx + hw - 26 if idx == 0 else hx + 6
            for fe_y in (hy + 44, hy + 78):
                c.rect("mid_architecture", fex, fe_y, 20, 2.0, "#242228")
                c.rect("mid_architecture", fex, fe_y - 8, 20, 1.4, "#242228")
                for b_i in range(0, 20, 5):
                    c.rect("mid_architecture", fex + b_i, fe_y - 8, 1.0, 8, "#2C2A30")
            c.beam("mid_architecture", fex + 18, hy + 44, fex + 2, hy + 78, 1.6, "#242228")
        # Painted shopfront fascia, scalloped awning w/ shadow, mullioned display windows & blade sign
        c.rect("mid_architecture", hx + 11, gy - 50, hw - 22, 8.5, awning_col, rx=0.6)
        c.rect("mid_architecture", hx + 20, gy - 46.8, hw - 40, 1.8, "#FAF4E8", a=0.80)
        c.scalloped_awning("mid_architecture", hx + 12, gy - 42, hw - 24, 7.6, 6, awning_col, "#FAF4E8")
        c.rect("mid_architecture", hx + 14, gy - 34.4, hw - 28, 5.2, grad=lin_grad(0, gy - 34.4, 0, gy - 29.2, "#20181C", "#20181C", 0.34, 0.0))
        c.rect("mid_architecture", hx + 16, gy - 34, hw - 32, 34, "#242228")
        # Authentic Victorian storefront bays: dark-iron pilasters, centered paneled door & display bays!
        dcx = hx + hw * 0.5
        c.rect("mid_architecture", dcx - 10, gy - 29, 20, 29, "#3A2820", rx=2.0)
        c.rect("mid_architecture", dcx - 7.5, gy - 12, 6.2, 10, "#241814", rx=0.5)
        c.rect("mid_architecture", dcx + 1.3, gy - 12, 6.2, 10, "#241814", rx=0.5)
        c.rect("mid_architecture", dcx - 7, gy - 26, 14, 10, "#384452", rx=0.6)
        c.rect("lit_night", dcx - 6, gy - 25, 12, 8.2, grad=rad_grad(dcx, gy - 21, 9, "#FFF4C4", "#E68E32", 0.92, 0.70), rx=0.5)
        for bx_d in (hx + 18, dcx + 12):
            bw_d = max(14.0, (dcx - 12) - (hx + 18))
            c.rect("mid_architecture", bx_d, gy - 29, bw_d, 19, "#38424E", rx=0.6)
            c.poly("mid_architecture", [(bx_d + 2, gy - 11), (bx_d + 9, gy - 28), (bx_d + 13, gy - 28), (bx_d + 6, gy - 11)], "#C4E2F0", a=0.20)
            c.rect("lit_night", bx_d + 1, gy - 28, bw_d - 2, 17, grad=rad_grad(bx_d + bw_d * 0.5, gy - 20, bw_d * 0.6, "#FFF2C0", "#E48C32", 0.94, 0.70))
            c.rect("lit_night", bx_d + 2.5, gy - 15.5, bw_d - 5, 3.6, "#4E3426", a=0.42)
            c.ellipse("lit_night", bx_d + bw_d * 0.5, gy - 23.5, 1.8, 1.8, "#FFFCE4", a=0.90)
        c.rect("lit_night", hx + 22, gy - 26, 10, 1.8, neon_col, a=0.84, rx=0.9)
        if idx in (1, 2, 3, 4):
            sx_b = hx + hw - 2 if idx in (1, 2) else hx - 12
            c.rect("mid_architecture", sx_b, gy - 58, 14, 1.8, "#2A2428")
            c.rect("mid_architecture", sx_b + 2, gy - 56, 10, 12.0, "#384A44" if idx % 2 == 0 else "#7E2E36", rx=1.2)
            c.ellipse("lit_night", sx_b + 7, gy - 50, 2.4, 3.0, neon_col, a=0.84)
        # Sidewalk boxwood café planter flanking each warehouse edge
        pl_x = hx + 14 if idx < 3 else hx + hw - 14
        c.rect("near_street", pl_x - 5.5, gy - 9, 11, 9, "#543B2E", rx=0.8)
        c.ellipse("near_street", pl_x, gy - 14.5, 6.2, 5.4, "#3C6240")
        c.ellipse("near_street", pl_x - 1.8, gy - 16.0, 3.4, 3.0, "#5C8A52", a=0.78)

    # Overhead crisscrossed festoon café bulbs framing Steam Clock plaza!
    for sx0, sx1, sy, sag in [(328, 456, gy - 84, 18), (488, 550, gy - 80, 12)]:
        c.path("near_street", f"M{_r(sx0)},{_r(sy)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag)},{_r(sx1)},{_r(sy)}L{_r(sx1)},{_r(sy + 1.4)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag + 1.4)},{_r(sx0)},{_r(sy + 1.4)}Z", fill="#2A2428", a=0.78)
        for bi in range(1, 7):
            t = bi / 7.0
            bx_f, by_f = sx0 + (sx1 - sx0) * t, sy + sag * 0.5 * (4.0 * t * (1.0 - t))
            c.ellipse("near_street", bx_f, by_f + 2.6, 2.2, 2.6, "#FAF2D6")
            c.glow_halo(bx_f, by_f + 2.6, 10, "#FFE8A8", "#E89638", 0.54)
            c.ellipse("lit_night", bx_f, by_f + 2.6, 2.2, 2.6, "#FFF8DC", a=0.98)


def _draw_maple_fairy_tree(c: PlaceSceneCanvas, bx: float, by: float, h: float, seed: int) -> None:
    """Sculpted autumn maple/elm w/ flared bark trunk, cast-iron ring & fairy-light canopy!"""
    c.ellipse("ground_surface", bx, by + 2.0, 24, 3.8, "#241E22", a=0.28)
    c.ellipse("ground_surface", bx, by + 0.5, 11, 2.8, "#2E2C30", a=0.88)
    c.poly("near_street", [(bx - 5.2, by + 1), (bx - 2.6, by - h), (bx + 2.6, by - h), (bx + 5.2, by + 1)], "#48342A")
    c.beam("near_street", bx, by - h * 0.62, bx - 14, by - h - 10, 2.6, "#48342A")
    c.beam("near_street", bx, by - h * 0.66, bx + 13, by - h - 8, 2.4, "#3E2D24")
    lobes = [(0, -h, 58, 36, "#6E2822"), (-16, -h - 8, 44, 28, "#B4442E"), (15, -h - 10, 40, 26, "#E28034"), (-4, -h - 18, 34, 20, "#F0AC46")]
    for ox, oy, sx_c, sy_c, col in lobes:
        pts = [(bx + ox + math.cos((i / 7.0) * math.tau) * sx_c * 0.5 * (0.86 + 0.16 * math.sin(i * 2.1 + seed)), by + oy + math.sin((i / 7.0) * math.tau) * sy_c * 0.5 * (0.84 + 0.16 * math.cos(i * 1.9 + seed))) for i in range(7)]
        parts = [f"M{_r(pts[0][0])},{_r(pts[0][1])}"]
        for i in range(7):
            p0, p1 = pts[i], pts[(i + 1) % 7]
            mx, my = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5
            dist = max(1.0, math.hypot(mx - (bx + ox), my - (by + oy)))
            parts.append(f"Q{_r(mx + (mx - bx - ox) / dist * 5.6)},{_r(my + (my - by - oy) / dist * 5.6)},{_r(p1[0])},{_r(p1[1])}")
        c.path("near_street", "".join(parts) + "Z", fill=col)
    # Twinkling warm-white Gastown fairy-light droplets w/ soft halos on hero bulbs!
    for fi in range(18):
        fx = bx - 24 + _pseudo(seed * 23 + fi, 3.3) * 48.0
        fy = by - h - 22 + _pseudo(seed * 23 + fi, 6.7) * 32.0
        c.ellipse("lit_night", fx, fy, 1.35, 1.35, "#FFF8DC", a=0.92)
        if fi % 3 == 0:
            c.glow_halo(fx, fy, 6.5, "#FFE8A8", "#E89638", 0.36)


def _draw_herringbone_cobbles_and_lamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 24, grad=lin_grad(0, gy, 0, gy + 24, "#C6BEB2", "#8E867C"))
    for sj_x in range(36, 960, 56):
        c.beam("ground_surface", sj_x, gy, sj_x - 10, gy + 23, 0.9, "#6E665E", a=0.38)
    for dg_x in (148, 412, 536, 804):
        c.rect("ground_surface", dg_x - 10, gy + 16.5, 20, 4.5, "#3E3C40", rx=0.6, a=0.72)
    c.rect("ground_surface", 0, gy + 23, PLACE_VB_W, 3.8, "#58524E")
    c.rect("ground_surface", 0, gy + 26.8, PLACE_VB_W, gh - 26.8, grad=lin_grad(0, gy + 26.8, 0, 320, "#6E6464", "#3B363C"))
    c.rect("ground_surface", 0, gy, 330, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#241C1E", "#382C30", 0.34, 0.0))
    c.rect("ground_surface", 626, gy, 338, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#241C1E", "#382C30", 0.34, 0.0))
    # Hash-scattered perspective-scaled herringbone red-brick & wet granite cobbles (zero grid/stripes!)
    for i in range(340):
        t = _pseudo(i, 7.9)
        cy_c = gy + 28.0 + (t ** 1.15) * 58.0
        scale = 0.62 + (cy_c - gy - 26.0) / 60.0 * 0.85
        cx_c = 2.0 + _pseudo(i, 3.1) * 954.0
        w_c = (8.4 + _pseudo(i, 11.3) * 5.6) * scale
        h_c = (3.2 + _pseudo(i, 13.7) * 1.8) * scale
        col_c = ["#94685E", "#7C7476", "#A47264", "#5A5458", "#8A625A", "#6A646A"][i % 6]
        c.rect("ground_surface", cx_c, cy_c + h_c * 0.25, w_c, h_c, "#2E282E", rx=1.1 * scale, a=0.18)
        c.rect("ground_surface", cx_c, cy_c, w_c, h_c, col_c, rx=1.1 * scale, a=0.52)
    # Rain-slick vertical amber & subtle emerald neon reflections shimmering on damp cobbles!
    for rx_l, r_col in [(152, "#FFE09E"), (338, "#FFE09E"), (472, "#FFD892"), (620, "#FFE09E"), (804, "#4AE8B6")]:
        c.rect("lit_night", rx_l - 9, gy + 30, 18, 46, grad=lin_grad(rx_l, gy + 30, rx_l, gy + 76, r_col, r_col, 0.22 if r_col == "#4AE8B6" else 0.26, 0.0))
    for i in range(60):
        c.ellipse("ground_surface", _pseudo(i, 12.1) * 952.0, gy + 3 + _pseudo(i, 5.7) * 19.0, 2.3, 1.2, ["#C84232", "#E68A32", "#F2BE46"][i % 3], a=0.78)

    # Ornate black cast-iron FIVE-GLOBE Gastown streetlamps w/ curved scroll arms & finials!
    for lx in (338, 622):
        c.rect("near_street", lx - 4.4, gy - 13, 8.8, 15, "#1E2024", rx=1.4)
        c.rect("near_street", lx - 2.3, gy - 76, 4.6, 64, "#222428")
        c.rect("near_street", lx - 4.0, gy - 48, 8.0, 2.4, "#36383E", rx=0.6)
        c.path("near_street", f"M{_r(lx - 14)},{_r(gy - 66)}Q{_r(lx)},{_r(gy - 58)},{_r(lx + 14)},{_r(gy - 66)}L{_r(lx + 14)},{_r(gy - 64)}Q{_r(lx)},{_r(gy - 56)},{_r(lx - 14)},{_r(gy - 64)}Z", fill="#222428")
        c.rect("near_street", lx - 8.5, gy - 73, 17, 1.8, "#222428")
        for ox, oy, gr in [(-13, -68, 3.6), (-7.5, -75, 3.2), (0, -82, 4.5), (7.5, -75, 3.2), (13, -68, 3.6)]:
            c.ellipse("near_street", lx + ox, gy + oy, gr, gr * 1.1, "#FAF4DE")
            c.rect("near_street", lx + ox - 1.2, gy + oy - gr * 1.2, 2.4, 1.4, "#1E2024")
            c.glow_halo(lx + ox, gy + oy, 16, "#FFE8A8", "#E89638", 0.54)
            c.ellipse("lit_night", lx + ox, gy + oy, gr * 0.9, gr * 1.0, "#FFF8DC", a=0.98)
        c.ellipse("lit_night", lx, gy + 14, 52, 10, grad=rad_grad(lx, gy + 14, 52, "#FFDC94", "#E88E38", 0.24, 0.0))

    # 2 sculpted autumn maple/elm trees draped in sparkling fairy-light canopies!
    _draw_maple_fairy_tree(c, 286.0, gy + 2.0, 68.0, 3)
    _draw_maple_fairy_tree(c, 678.0, gy + 2.0, 72.0, 7)


def build_gastown() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/vancouver/gastown",
        name="Gastown",
        subtitle="Water Street · Steam Clock, Hotel Europe Flatiron, Victorian Bricks & Rain-Slick Cobbles",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_backdrop(c)
    _draw_steam_clock_and_hotel_europe(c)
    _draw_victorian_warehouses(c)
    _draw_herringbone_cobbles_and_lamps(c)
    return c.to_scene_dict()
