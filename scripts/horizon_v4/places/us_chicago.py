"""#027 Chicago (Riverwalk, DuSable Bridge & Cloud Gate), IL — v6.2 Master-Craft Scene.

Monument Valley x Studio Ghibli x iconic Chicago architectural editorial gouache:
  - Copper-violet Lake Michigan twilight sky with double sunset shafts, billowing cumulus,
    cirrus streaks, gulls, quadratic-Bezier crescent moon (zero cutout disc) & 16 stars.
  - Edge-to-edge Chicago skyline across the emerald Chicago River:
      * 16 varied steel-and-glass mid-rises w/ mullions, setbacks & hundreds of lit windows
      * Gleaming cream-terracotta Wrigley Building clocktower (hands crisp day & night!)
      * Neo-Gothic Tribune Tower w/ limestone flying buttresses & pinnacles
      * Black bundled-tube Willis (Sears) Tower w/ Skydeck glow & twin ruby-tipped spires
      * Twin Marina City "Corncob" towers w/ scalloped concrete balconies
      * Wavy-balcony Aqua Tower glass sheen & tapered X-braced John Hancock Center
  - Shore-to-shore terracotta-red DuSable / Michigan Avenue double-deck bascule drawbridge
    w/ Pratt steel trusses, parabolic underside arch, twin carved Beaux-Arts limestone
    bridgehouses (ashlar flecks, hipped roofs & glowing control windows) & lamp necklace.
  - Emerald-jade Chicago River w/ broken skyline reflections, 75+ ripples & glints,
    Chicago Architecture Foundation river cruise boat (glowing cabin & wake) & yellow
    Chicago Water Taxi.
  - Riverwalk promenade w/ sculptural mirrored Cloud Gate ("The Bean") reflecting twilight
    sky & skyline, lakeside café parasols & Edison festoons, prairie-grass planters,
    3 vintage twin-globe Chicago green-iron streetlamps w/ conical Blue-Hour pools,
    weathered limestone promenade (460+ aggregate flecks) & cedar boardwalk deck!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _pseudo(n: int, seed: float = 1.0) -> float:
    return (math.sin(n * 12.9898 + seed * 78.233) * 43758.5453) % 1.0


def _draw_sky_and_chicago_skyline(c: PlaceSceneCanvas) -> None:
    wl = 188.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 2, grad=lin_grad(0, 0, 0, 176, "#4D5584", "#DF8A72", 1.0, 1.0))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 146, grad=lin_grad(0, 44, 0, wl, "#E89274", "#FFE4B0", 0.0, 0.88))
    # Double Lake Michigan golden-copper sunset shafts sweeping across skyline
    for sx0, sw, a_s in ((68, 118, 0.19), (264, 76, 0.12)):
        c.poly("sky_haze", [(sx0, 0), (sx0 + sw, 0), (sx0 + sw + 220, wl), (sx0 + 185, wl)], grad=lin_grad(sx0, 0, sx0 + 210, wl, "#FFEAB8", "#FFE2A6", a_s, 0.0))
    c.cirrus_streak(186, 22, 212, 3.8, "#FFE6CC", 0.32)
    c.cirrus_streak(538, 18, 206, 3.4, "#FCD8C6", 0.28)
    c.cirrus_streak(796, 22, 188, 3.6, "#F8C8BE", 0.28)
    c.cumulus_bank(154, 52, 214, 22, "#9A7EA4", "#DA9294", "#FFE2B2", a=0.44, seed=4)
    c.cumulus_bank(518, 42, 238, 20, "#907AA0", "#CE8E92", "#FDDAA8", a=0.38, seed=7)
    c.cumulus_bank(806, 48, 228, 24, "#86729C", "#C88890", "#FCD2A4", a=0.40, seed=9)

    # Quadratic-Bezier crescent moon (zero cutout disc!), stars & Lake Michigan gulls
    mx, my = 122.0, 30.0
    c.path("sky_haze", f"M{_r(mx - 2)},{_r(my - 9.0)}Q{_r(mx + 10.0)},{_r(my - 2)},{_r(mx - 1.5)},{_r(my + 9.0)}Q{_r(mx + 3.8)},{_r(my + 0.4)},{_r(mx - 2)},{_r(my - 9.0)}Z", fill="#FFF4D8", a=0.88)
    c.glow_halo(mx + 1.5, my, 20, "#FFF2C8", "#D4A87E", 0.24)
    for si in range(16):
        c.ellipse("lit_night", 24 + _pseudo(si, 4.3) * 912, 8 + _pseudo(si, 8.9) * 44, 0.8 + _pseudo(si, 2.1) * 0.7, 0.8 + _pseudo(si, 2.1) * 0.7, "#FFF6DC", a=0.48 + _pseudo(si, 6.2) * 0.36)
    for bx, by, sc in ((408, 38, 0.90), (434, 30, 0.78), (602, 40, 0.84), (624, 48, 0.72)):
        c.path("sky_haze", f"M{_r(bx - 5.5 * sc)},{_r(by)}Q{_r(bx - 2.2 * sc)},{_r(by - 3.4 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 2.2 * sc)},{_r(by - 3.4 * sc)},{_r(bx + 5.5 * sc)},{_r(by)}Q{_r(bx + 2.2 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 0.7 * sc)}Q{_r(bx - 2.2 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 5.5 * sc)},{_r(by)}Z", fill="#4D3E52", a=0.72)

    # ===== 16 Varied Edge-to-Edge Loop & Mag Mile Mid-Rises =====
    towers = [
        (0, 34, 62, "#516178"), (34, 34, 78, "#4A5870"), (68, 32, 92, "#5A6A82"),
        (100, 34, 74, "#4E5C72"), (134, 38, 96, "#5D6E88"), (264, 36, 86, "#4C5A72"),
        (368, 32, 74, "#54647C"), (400, 30, 88, "#4B5870"), (514, 32, 72, "#586882"),
        (586, 36, 84, "#4D5C74"), (622, 32, 102, "#56667E"), (710, 34, 78, "#4C5B73"),
        (744, 36, 94, "#586A82"), (780, 34, 76, "#4E5E76"), (814, 38, 88, "#5A6C86"),
        (852, 108, 66, "#4D5B72"),
    ]
    for idx, (tx, tw, th, col) in enumerate(towers):
        c.rect("far_horizon", tx, wl - th, tw, th, col, a=0.92)
        c.rect("far_horizon", tx, wl - th, 2.4, th, "#FAD6B4", a=0.40)  # west sunset rim
        # Subtle diagonal sunlit curtain-wall sheen on glass towers
        if idx % 3 == 1:
            c.poly("far_horizon", [(tx + 2, wl - th + 2), (tx + tw - 2, wl - th + 2), (tx + 2, wl - th + th * 0.45)], "#B6D2EC", a=0.14)
        # Varied Art-Deco crown setbacks, mechanical penthouses & rooftop spires
        if tw >= 32 and idx % 2 == 0:
            c.rect("far_horizon", tx + 5, wl - th - 6, tw - 10, 6, "#3C485C", a=0.92)
            c.rect("far_horizon", tx + 9, wl - th - 10, tw - 18, 4, "#313C4E", a=0.92)
        if idx in (2, 4, 7, 10, 12):
            c.rect("far_horizon", tx + tw * 0.5 - 0.8, wl - th - 20, 1.6, 14, "#D6D8E0", a=0.82)
            c.ellipse("lit_night", tx + tw * 0.5, wl - th - 20.5, 1.4, 1.4, "#FF6050", a=0.86)
        # Fine vertical glass curtain mullions
        for mx_m in range(int(tx + 7), int(tx + tw - 3), 8):
            c.rect("far_horizon", mx_m, wl - th + 3, 0.8, th - 6, "#94B0CE", a=0.22)
        # Dense varied amber/cyan/warm-cream lit office-window grid
        cols = max(2, min(7, int((tw - 4) // 8)))
        cw = (tw - 6) / cols
        for wy in range(int(wl - th + 6), int(wl - 10), 8):
            for ci in range(cols):
                r_v = _pseudo(idx * 97 + wy + ci * 13, 3.1)
                if r_v < 0.42:
                    continue
                wcol = "#FFE096" if r_v < 0.72 else ("#A8E8F4" if r_v < 0.90 else "#FFF4D4")
                c.rect("lit_night", tx + 3 + ci * cw, wy, cw - 1.8, 2.2, wcol, a=0.68)

    # ===== Iconic Gleaming Cream-Terracotta WRIGLEY BUILDING Clocktower (hands preserved!) =====
    wx, ww, wy_t = 176.0, 38.0, wl - 116.0
    c.rect("far_horizon", wx, wy_t + 28, ww, 88, grad=lin_grad(wx, wy_t, wx + ww, wy_t, "#FAF4EA", "#CFC4B4"))
    c.rect("far_horizon", wx + 7, wy_t + 8, ww - 14, 20, "#F2EAE0")
    for wx_rib in range(int(wx + 6), int(wx + ww - 4), 7):
        c.rect("far_horizon", wx_rib, wy_t + 30, 1.0, 72, "#C4B9AA", a=0.45)
    for ln in ("far_horizon", "lit_night"):
        c.ellipse(ln, wx + ww * 0.5, wy_t + 18, 4.8 if ln == "far_horizon" else 4.0, 4.8 if ln == "far_horizon" else 4.0, "#FAF2DE" if ln == "far_horizon" else "#FFF2C0")
        c.rect(ln, wx + ww * 0.5 - 0.5, wy_t + 14.6, 1.0, 3.6, "#2E2A2A")
        c.rect(ln, wx + ww * 0.5, wy_t + 17.6, 3.0, 1.0, "#2E2A2A")
    c.poly("far_horizon", [(wx + 10, wy_t + 8), (wx + ww * 0.5, wy_t - 14), (wx + ww - 10, wy_t + 8)], "#E8DFCE")
    c.rect("far_horizon", wx + ww * 0.5 - 0.9, wy_t - 24, 1.8, 12, "#F2D274")
    c.glow_halo(wx + ww * 0.5, wy_t + 10, 22, "#FFF0C0", "#E8B058", 0.30)

    # ===== Neo-Gothic TRIBUNE TOWER (flying buttresses & limestone pinnacles!) =====
    tr_x, tr_w, tr_h = 222.0, 34.0, 114.0
    c.rect("far_horizon", tr_x, wl - tr_h, tr_w, tr_h, grad=lin_grad(tr_x, wl, tr_x + tr_w, wl, "#E6DFD2", "#ABA396"))
    for fx in (tr_x + 5, tr_x + 12, tr_x + 20, tr_x + 27):
        c.rect("far_horizon", fx, wl - tr_h + 6, 1.4, tr_h - 10, "#8A827A", a=0.45)
    # Crown setbacks & iconic Gothic flying buttresses + corner pinnacles
    c.rect("far_horizon", tr_x + 6, wl - tr_h - 20, tr_w - 12, 20, "#DDD5C6")
    for side in (-1, 1):
        bx_b = tr_x + (3 if side < 0 else tr_w - 3)
        c.beam("far_horizon", bx_b, wl - tr_h + 2, bx_b - side * 5.0, wl - tr_h - 15, 2.0, "#EFE8DA")
        c.poly("far_horizon", [(bx_b - 2, wl - tr_h), (bx_b, wl - tr_h - 18), (bx_b + 2, wl - tr_h)], "#FAF2E4")
    for wy in range(int(wl - tr_h + 12), int(wl - 18), 14):
        c.rect("lit_night", tr_x + 8, wy, 4.5, 4.0, "#FFE09A", a=0.62)
        c.rect("lit_night", tr_x + 21, wy, 4.5, 4.0, "#FFE09A", a=0.62)

    # ===== Iconic WILLIS (SEARS) TOWER (bundled dark-steel tubes + twin ruby-tipped spires!) =====
    sx = 304.0
    c.rect("far_horizon", sx, wl - 118, 17, 118, "#2A323C")
    c.rect("far_horizon", sx + 17, wl - 144, 22, 144, "#212832")
    c.rect("far_horizon", sx + 39, wl - 106, 17, 106, "#323B48")
    c.rect("far_horizon", sx, wl - 118, 2.0, 118, "#E8B692", a=0.32)
    for bx_s, bw_s, bh_s in ((sx, 17, 118), (sx + 17, 22, 144), (sx + 39, 17, 106)):
        c.rect("far_horizon", bx_s, wl - bh_s, bw_s, 2.2, "#808E9E", a=0.62)
    # Glowing Skydeck ledge band!
    c.rect("lit_night", sx + 19, wl - 129, 18, 3.6, "#C4F2FC", a=0.88)
    for wy in range(int(wl - 120), int(wl - 12), 11):
        c.rect("lit_night", sx + 21, wy, 14, 2.2, "#FFE096" if wy % 22 == 0 else "#B4E8F6", a=0.70)
        if wy > wl - 114:
            c.rect("lit_night", sx + 3, wy, 11, 2.2, "#FFE096", a=0.58)
        if wy > wl - 100:
            c.rect("lit_night", sx + 42, wy, 11, 2.2, "#B4E8F6", a=0.58)
    for ax in (sx + 23.0, sx + 33.0):
        c.rect("far_horizon", ax - 1.2, wl - 172, 2.4, 30, "#EAE4DE")
        c.ellipse("lit_night", ax, wl - 173, 2.2, 2.2, "#FF4E42")
        c.glow_halo(ax, wl - 173, 12, "#FF6E58", "#E84434", 0.50)

    # ===== Twin MARINA CITY "CORNCOB" TOWERS (warm glowing balconies!) =====
    for mcx in (438.0, 488.0):
        c.rect("far_horizon", mcx - 11, wl - 100, 22, 100, grad=lin_grad(mcx - 11, wl, mcx + 11, wl, "#E6DEC8", "#ABA294"))
        for by_d in range(int(wl - 98), int(wl - 14), 5):
            c.rect("far_horizon", mcx - 12.6, by_d, 25.2, 2.2, "#C8BEB0")
            if by_d % 10 == 0:
                c.rect("lit_night", mcx - 9.5, by_d + 2.2, 19.0, 2.2, "#FFE096", a=0.78)
        c.rect("far_horizon", mcx - 8, wl - 106, 16, 6.5, "#B4ABA0")

    # ===== Aqua Tower wavy glass-balcony accent skyscraper! =====
    aqx, aqh = 548.0, 108.0
    c.rect("far_horizon", aqx, wl - aqh, 32, aqh, grad=lin_grad(aqx, wl - aqh, aqx + 32, wl, "#5C8EA0", "#2F586C"))
    for wy in range(int(wl - aqh + 6), int(wl - 10), 8):
        wave_w = 24.0 + math.sin(wy * 0.25) * 6.0
        c.rect("far_horizon", aqx + (32 - wave_w) * 0.5, wy, wave_w, 2.0, "#D6EDF2", a=0.66)
        if wy % 16 == 0:
            c.rect("lit_night", aqx + 6, wy + 2.0, 20, 2.2, "#B4F0F8", a=0.58)

    # ===== Iconic JOHN HANCOCK CENTER (875 N. Michigan — tapered X-braced + twin spires!) =====
    hx, hy_top = 678.0, wl - 134.0
    c.poly("far_horizon", [(hx - 24, wl), (hx - 14, hy_top), (hx + 14, hy_top), (hx + 24, wl)], "#272E36")
    for tier in range(5):
        t0, t1 = tier / 5.0, (tier + 1) / 5.0
        y0, y1 = hy_top + t0 * (wl - hy_top), hy_top + t1 * (wl - hy_top)
        w0, w1 = 14.0 + t0 * 10.0, 14.0 + t1 * 10.0
        c.beam("far_horizon", hx - w0, y0, hx + w1, y1, 1.5, "#606B78")
        c.beam("far_horizon", hx + w0, y0, hx - w1, y1, 1.5, "#606B78")
        if tier < 4:
            c.rect("lit_night", hx - w0 + 4, y0 + 10, (w0 - 4) * 2.0, 2.8, "#FFE296" if tier % 2 == 0 else "#A8E0EE", a=0.72)
    for ax in (hx - 7.0, hx + 7.0):
        c.rect("far_horizon", ax - 1.2, hy_top - 26, 2.4, 28, "#EAE4DE")
        c.ellipse("lit_night", ax, hy_top - 27, 2.2, 2.2, "#FF4E42")
        c.glow_halo(ax, hy_top - 27, 10, "#FF6E58", "#E84434", 0.45)


def _draw_chicago_river_and_bascule_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wl = 188.0
    # ===== Iconic Emerald-Jade CHICAGO RIVER + vertical skyline reflections + 75+ ripples! =====
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl + 4, grad=lin_grad(0, wl, 0, gy, "#2C9880", "#14544E"))
    for rx, rw, rcol in (
        (195, 22, "#FAF0D6"), (238, 16, "#E2DAC8"), (332, 24, "#8CE0CA"),
        (463, 28, "#E8D8BE"), (564, 18, "#8AE2EA"), (678, 22, "#FFE298"),
    ):
        for i in range(6):
            c.wave_glint("mid_water", rx + math.sin(i * 1.7) * 3.0, wl + 4 + i * 6.5, rw - i * 1.6, 1.3, rcol, 0.36 - i * 0.04)
    for i in range(44):
        rx_g = 18 + _pseudo(i, 2.3) * 924
        ry_g = wl + 4 + _pseudo(i, 7.1) * (gy - wl - 6)
        c.wave_glint("mid_water", rx_g, ry_g, 16 + _pseudo(i, 4.9) * 28, 1.0, "#C4F8EE", 0.24 + _pseudo(i, 1.8) * 0.22)
    for i in range(28):
        rx_n = 28 + _pseudo(i, 5.7) * 904
        ry_n = wl + 6 + _pseudo(i, 9.3) * (gy - wl - 8)
        c.wave_glint("lit_night", rx_n, ry_n, 10 + _pseudo(i, 3.1) * 18, 0.9, "#FFE49A" if i % 2 == 0 else "#98F0F6", 0.34)

    # ===== Hero Landmark: Terracotta-Red DuSable BASCULE DRAWBRIDGE + Limestone Bridgehouses! =====
    by = 188.0
    c.rect("mid_landmark", 0, by - 4.0, PLACE_VB_W + 4, 6.2, "#A84838")
    c.rect("mid_landmark", 0, by + 2.2, PLACE_VB_W + 4, 2.4, "#6C2E26")
    for tx_b in range(248, 712, 24):
        c.beam("mid_landmark", tx_b, by - 3.5, tx_b + 12, by - 12.0, 1.3, "#8C3A2E")
        c.beam("mid_landmark", tx_b + 12, by - 12.0, tx_b + 24, by - 3.5, 1.3, "#8C3A2E")
    c.rect("mid_landmark", 242, by - 12.5, 476, 1.8, "#9E4234")
    c.path("mid_landmark", f"M232,{by + 16}Q480,{by},728,{by + 16}L728,{by + 2}L232,{by + 2}Z", fill="#7E342A", a=0.84)
    c.path("mid_landmark", f"M244,{by + 16}Q480,{by + 4},716,{by + 16}Q480,{by + 8},244,{by + 16}Z", fill="#1B5A52", a=0.92)
    # Twin carved Beaux-Arts limestone bridgehouses w/ ashlar flecks, cornices & hipped slate roofs
    for bhx in (228.0, 732.0):
        c.rect("mid_landmark", bhx - 19, by - 30, 38, gy - by + 32, grad=lin_grad(bhx - 19, by, bhx + 19, by, "#EFE6D4", "#B8AE9E"))
        c.rect("mid_landmark", bhx - 21, by - 31, 42, 3.2, "#FAF2E4")
        for af in range(14):
            c.rect("mid_landmark", bhx - 15 + _pseudo(af + int(bhx), 2.1) * 26, by - 26 + _pseudo(af + int(bhx), 5.3) * 44, 6.0, 2.2, "#FAF2E4" if af % 2 == 0 else "#988E82", a=0.42)
        c.poly("mid_landmark", [(bhx - 22, by - 31), (bhx - 12, by - 44), (bhx + 12, by - 44), (bhx + 22, by - 31)], "#46505A")
        c.rect("mid_landmark", bhx - 12, by - 46.0, 24, 2.0, "#5A8E80")  # verdigris ridge cresting!
        c.ellipse("mid_landmark", bhx - 11, by - 46.5, 1.8, 1.8, "#6CA696")
        c.ellipse("mid_landmark", bhx + 11, by - 46.5, 1.8, 1.8, "#6CA696")
        c.rect("mid_landmark", bhx - 11, by - 24, 22, 12, "#2E3A46")
        c.rect("mid_landmark", bhx - 13, by - 12, 26, 2.2, "#DED4C2")  # balcony balustrade lip
        c.rect("lit_night", bhx - 9.5, by - 22.5, 19, 9, "#FFD47E", a=0.92)
        for ln in ("mid_landmark", "lit_night"):
            c.rect(ln, bhx - 0.5, by - 22.5, 1.0, 9, "#3C322C")
            c.rect(ln, bhx - 5.5, by - 22.5, 0.9, 9, "#3C322C", a=0.72)
            c.rect(ln, bhx + 4.5, by - 22.5, 0.9, 9, "#3C322C", a=0.72)
        c.glow_halo(bhx, by - 17, 22, "#FFD882", "#EA8838", 0.42)
    for lx in range(72, 920, 96):
        if abs(lx - 228) < 34 or abs(lx - 732) < 34:
            continue
        c.rect("mid_landmark", lx - 0.9, by - 19, 1.8, 15, "#2C343A")
        c.ellipse("lit_night", lx, by - 20.5, 2.4, 2.4, "#FFF2BA")
        c.glow_halo(lx, by - 20.5, 13, "#FFD882", "#EA8838", 0.48)

    # ===== Chicago Architecture Foundation River Cruise Boat =====
    bx, by_b = 532.0, 207.0
    c.poly("mid_water", [(bx - 44, by_b), (bx + 44, by_b), (bx + 36, by_b + 6.5), (bx - 38, by_b + 6.5)], "#F8F2E8")
    c.rect("mid_water", bx - 32, by_b - 7.0, 64, 7.0, "#2C3C4A", rx=1.0)
    for wx_b in range(int(bx - 28), int(bx + 28), 8):
        c.rect("lit_night", wx_b, by_b - 5.4, 5.4, 3.8, "#FFF0B4")
    c.rect("mid_water", bx - 22, by_b - 11.2, 44, 4.2, "#C84838", rx=0.6)
    c.rect("mid_water", bx - 20, by_b - 14.0, 40, 2.2, "#EFE6D8", a=0.82)
    c.rect("mid_water", bx + 35, by_b - 7.0, 1.0, 7.0, "#4E4644")  # bow mast
    c.poly("mid_water", [(bx + 36, by_b - 7.0), (bx + 43, by_b - 5.0), (bx + 36, by_b - 3.2)], "#C84838")
    c.wave_glint("mid_water", bx - 52, by_b + 6.8, 42, 1.5, "#E2FCF4", 0.68)
    c.wave_glint("lit_night", bx, by_b + 9.2, 46, 1.8, "#FFE296", 0.30)
    # ===== Yellow Chicago Water Taxi gliding cleanly in open emerald channel! =====
    tx_w, ty_w = 374.0, 211.0
    c.poly("mid_water", [(tx_w - 23, ty_w), (tx_w + 23, ty_w), (tx_w + 18, ty_w + 5.2), (tx_w - 19, ty_w + 5.2)], "#F2C042")
    c.rect("mid_water", tx_w - 15, ty_w - 5.0, 30, 5.0, "#2C343A", rx=0.8)
    for wx_t in (tx_w - 12, tx_w - 4, tx_w + 4):
        c.rect("lit_night", wx_t, ty_w - 3.8, 5.2, 2.8, "#FFF2B8")
    c.rect("mid_water", tx_w - 14, ty_w - 6.6, 28, 1.8, "#D44834")  # water taxi trim stripe
    c.wave_glint("mid_water", tx_w + 29, ty_w + 5.4, 26, 1.2, "#E2FCF4", 0.60)


def _draw_cloud_gate(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    """Sculptural mirrored Cloud Gate ('The Bean') reflecting twilight sky, skyline & plaza arch."""
    c.ellipse("ground_surface", cx, gy + 2.0, 40, 4.6, "#241E28", a=0.34)
    # Soft recessed dark limestone interior floor inside the arch throat (blocks emerald water bleed!)
    c.path("near_street", f"M{_r(cx - 24)},{_r(gy + 1)}Q{_r(cx)},{_r(gy - 19)},{_r(cx + 24)},{_r(gy + 1)}Z", fill="#3A3844", a=0.85)
    bean = (
        f"M{_r(cx - 39)},{_r(gy - 12)}"
        f"Q{_r(cx - 39)},{_r(gy - 42)},{_r(cx)},{_r(gy - 42)}"
        f"Q{_r(cx + 39)},{_r(gy - 42)},{_r(cx + 39)},{_r(gy - 12)}"
        f"Q{_r(cx + 39)},{_r(gy + 1)},{_r(cx + 22)},{_r(gy + 1)}"
        f"Q{_r(cx + 12)},{_r(gy - 15)},{_r(cx)},{_r(gy - 15)}"
        f"Q{_r(cx - 12)},{_r(gy - 15)},{_r(cx - 22)},{_r(gy + 1)}"
        f"Q{_r(cx - 39)},{_r(gy + 1)},{_r(cx - 39)},{_r(gy - 12)}Z"
    )
    c.path("near_street", bean, grad=lin_grad(cx - 36, gy - 42, cx + 36, gy + 1, "#C8CAE0", "#32384E"))
    # Distorted sunset sky arc + dark mirrored skyline band inside stainless steel shell
    c.path("near_street", f"M{_r(cx - 32)},{_r(gy - 22)}Q{_r(cx)},{_r(gy - 39)},{_r(cx + 32)},{_r(gy - 22)}Q{_r(cx)},{_r(gy - 17)},{_r(cx - 32)},{_r(gy - 22)}Z", grad=lin_grad(cx, gy - 39, cx, gy - 17, "#FFD8B0", "#8A92B4", 0.78, 0.25))
    for rx_s, rw_s, rh_s in ((-24, 5, 6), (-17, 6, 9), (-9, 5, 11), (-2, 7, 8), (7, 5, 10), (14, 6, 7), (22, 4, 5)):
        c.rect("near_street", cx + rx_s, gy - 23.0 - rh_s * 0.4, rw_s, rh_s, "#2B3246", a=0.62)
    c.path("near_street", f"M{_r(cx - 22)},{_r(gy - 36)}Q{_r(cx - 6)},{_r(gy - 41)},{_r(cx + 11)},{_r(gy - 34)}Q{_r(cx - 6)},{_r(gy - 34)},{_r(cx - 22)},{_r(gy - 36)}Z", fill="#FFFFFF", a=0.72)
    c.ellipse("lit_night", cx - 8, gy - 28, 17, 5.2, grad=rad_grad(cx - 8, gy - 28, 17, "#FFE2A6", "#8A92C8", 0.44, 0.0))


def _draw_riverwalk_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Sleek Warm Limestone Chicago Riverwalk Promenade + Cedar Boardwalk Deck =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#D6CEC2", "#AEA498"))
    c.rect("ground_surface", 0, gy - 4, PLACE_VB_W, 4.6, "#9A9084")
    for sx in range(44, 960, 72):
        c.beam("ground_surface", sx, gy, sx - 16, 294, 1.0, "#7E7770", a=0.32)
    # 620+ weathered limestone & granite aggregate flecks (lineless!)
    for i in range(620):
        px = 4 + _pseudo(i, 1.7) * 952
        py = gy + 1 + _pseudo(i, 5.9) * 58
        col = "#EAE2D4" if i % 3 == 0 else ("#8E847A" if i % 3 == 1 else "#BEB4A6")
        c.rect("ground_surface", px, py, 3.6 + (i % 3) * 1.4, 1.6, col, a=0.34)
    # Warm cedar/teak Riverwalk boardwalk deck w/ plank joints & brass nail pairs
    c.rect("ground_surface", 0, 292, PLACE_VB_W, 28, grad=lin_grad(0, 292, 0, 320, "#A87C50", "#765334"))
    for py_d in (299, 306, 313):
        c.rect("ground_surface", 0, py_d, PLACE_VB_W, 1.0, "#5B3E26", a=0.45)
    for jx in range(28, 960, 62):
        c.rect("ground_surface", jx, 292, 1.0, 28, "#5B3E26", a=0.35)
        for py_n in (295.5, 302.5, 309.5, 316.5):
            c.ellipse("ground_surface", jx - 3.0, py_n, 0.7, 0.7, "#3E2A1A", a=0.55)
            c.ellipse("ground_surface", jx + 3.0, py_n, 0.7, 0.7, "#3E2A1A", a=0.55)

    # Riverwalk dark-steel safety railing (parted gently behind Cloud Gate!)
    for x0, x1 in ((0, 70), (154, PLACE_VB_W)):
        c.rect("near_street", x0, gy - 14, x1 - x0, 1.6, "#283038")
        for px in range(int(x0) + 12, int(x1), 22):
            c.rect("near_street", px, gy - 14, 1.4, 12, "#283038")

    # Sculptural Cloud Gate ("The Bean") perched cleanly on left overlook plaza!
    _draw_cloud_gate(c, 112.0, gy + 1.0)

    # Riverwalk café terrace right: crisp sloped navy/cream umbrellas, bistro tables & Edison festoons!
    for px_p in (796.0, 862.0, 924.0):
        c.rect("near_street", px_p - 1.1, gy - 32, 2.2, 33, "#362C28")
        # Sloped alternating navy & cream café umbrella facets (no flat rectangle bar!)
        for fi, (x0_o, x1_o, ucol) in enumerate(((-25, -15, "#22466A"), (-15, -5, "#F6EEE0"), (-5, 5, "#22466A"), (5, 15, "#F6EEE0"), (15, 25, "#22466A"))):
            c.poly("near_street", [(px_p, gy - 41.5), (px_p + x0_o, gy - 29.0), (px_p + x1_o, gy - 29.0)], ucol)
        c.rect("near_street", px_p - 25, gy - 29.0, 50, 1.6, "#182E46", a=0.45)
        c.ellipse("near_street", px_p, gy - 42.0, 1.8, 1.4, "#DFB858")
        c.rect("near_street", px_p - 11, gy - 12, 22, 2.4, "#4A3A30")
        c.rect("near_street", px_p - 1.2, gy - 10, 2.4, 10, "#2E3034")
        c.ellipse("lit_night", px_p, gy - 13.0, 1.6, 1.8, "#FFF2B8")
    # Overhead Riverwalk Edison café string-lights suspended cleanly ABOVE umbrellas
    for p_x in (764, 954):
        c.rect("near_street", p_x - 1.5, gy - 58, 3.0, 58, "#262E36")
    c.cable_quad("near_street", 764, gy - 56, 860, gy - 46, 954, gy - 56, 1.0, "#2E2A2A", steps=14)
    for fi in range(7):
        t = (fi + 0.5) / 7.0
        mt = 1.0 - t
        fx = mt * mt * 764 + 2 * mt * t * 860 + t * t * 954
        fy = mt * mt * (gy - 56) + 2 * mt * t * (gy - 46) + t * t * (gy - 56) + 2.0
        c.ellipse("lit_night", fx, fy, 1.8, 2.2, "#FFF2B8")
        c.glow_halo(fx, fy, 10, "#FFD880", "#E88E30", 0.44)

    # Lush concrete Riverwalk planters w/ ornamental autumn prairie grasses
    for plx in (202, 578, 744):
        c.rect("near_street", plx - 16, gy - 10, 32, 11, "#C4BBB0", rx=1.2)
        c.path("near_street", _scallop_cloud_path(plx, gy - 15, 28, 12, lobes=5, seed=int(plx)), fill="#386642")
        for gr_o in (-8, -2, 4, 10):
            c.poly("near_street", [(plx + gr_o - 1.6, gy - 12), (plx + gr_o, gy - 24), (plx + gr_o + 1.6, gy - 12)], "#C89A48" if gr_o % 4 == 0 else "#4E7E48")

    # Three vintage twin-globe Chicago dark-green cast-iron lamps w/ conical Blue-Hour pools!
    for lx in (312, 646, 944):
        c.poly("ground_surface", [(lx - 4, gy + 2), (lx + 6, gy + 2), (lx + 38, gy + 18), (lx + 22, gy + 20)], grad=lin_grad(lx, gy + 2, lx + 34, gy + 19, "#241926", "#241926", 0.26, 0.04))
        c.rect("near_street", lx - 3.6, gy - 9, 7.2, 11, "#1C3028", rx=1.2)
        c.rect("near_street", lx - 1.9, gy - 60, 3.8, 53, "#223A30")
        c.rect("near_street", lx - 8.5, gy - 60, 17.0, 2.2, "#223A30")
        for gx_o in (-7.2, 7.2):
            c.ellipse("near_street", lx + gx_o, gy - 64.5, 3.8, 4.4, "#FAF0D4", a=0.90)
            c.ellipse("lit_night", lx + gx_o, gy - 64.5, 4.0, 4.6, "#FFF4C4", a=0.96)
        c.glow_halo(lx, gy - 64.5, 32, "#FFE08A", "#E8862E", 0.50)
        c.poly("lit_night", [(lx - 8.0, gy - 60), (lx + 8.0, gy - 60), (lx + 48, gy + 36), (lx - 48, gy + 36)], grad=lin_grad(lx, gy - 60, lx, gy + 36, "#FFD882", "#E88A30", 0.20, 0.0))

    # Subtle scattered autumn leaves along limestone promenade edge
    for i in range(42):
        c.ellipse("ground_surface", 14 + _pseudo(i, 3.3) * 932, gy + 2 + _pseudo(i, 7.7) * 56, 2.2, 1.0, "#D86A34" if i % 2 == 0 else "#E8A83A", a=0.72)


def build_chicago() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/chicago",
        name="Chicago",
        subtitle="Riverwalk · Michigan Ave · IL",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_chicago_skyline(c)
    _draw_chicago_river_and_bascule_bridge(c)
    _draw_riverwalk_promenade(c)
    return c.to_scene_dict()
