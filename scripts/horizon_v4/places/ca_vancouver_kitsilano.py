"""#016 Vancouver · Kitsilano Beach & Kits Pool, Canada — v6.2 Master-Craft Sunset Plate.

Monument Valley x Studio Ghibli x Westside Pacific Northwest beach-park editorial craft:
  - Luminous golden-coral English Bay sunset w/ double sun shafts, seamless radial sun halo,
    4-bank cumulus, cirrus streaks, gulls, quadratic-Bezier crescent moon & 16 twilight stars
  - 2-plane North Shore & West Vancouver headlands w/ Point Atkinson Lighthouse beam,
    serrated evergreen shoreline, twinkling hillside lights & distant West End skyline
  - Shimmering English Bay w/ golden sun-path column, anchored container freighter, orange
    False Creek Aquabus ferry, cruising sailboats, SUP paddleboarder & foaming surf laps
  - Star landmarks:
    * Saltwater Kitsilano Pool (aquamarine lane-marked basin, buoys, swimmer, stainless
      ladders, starting blocks, deck slab joints, towel bench & coastal riprap boulders)
    * Heritage Kitsilano Bathhouse pavilion (limewash plaster, standing-seam sea-green roof,
      porthole dormer, breezeway arch, hanging towels, brass lanterns & teal beach cruiser)
    * Kits Beach volleyball net, striped umbrella & towel, elevated coral Lifeguard Stand
    * West 4th Beach Coffee & Juice Shack (cedar siding, espresso bar, pendants, chalkboard,
      barstools, fern, surfboard rack & draped Edison festoon lights)
  - Hash-textured golden Kits Beach sand w/ shells, ripples, weathered silver-cedar driftwood
    logs, dune marram grass, concrete seawall promenade w/ granite flecks & coral-rose bike
    lane w/ hollow-wheel cyclist icons, coastal Douglas firs & blooming arbutus/cherry canopy
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _douglas_fir(c: PlaceSceneCanvas, bx: float, by: float, h: float, w: float, seed: int) -> None:
    c.ellipse("ground_surface", bx + 4, by + 2, w * 0.68, 3.8, "#243036", a=0.22)
    c.rect("near_street", bx - 2.6, by - h * 0.36, 5.2, h * 0.38, "#4E382E")
    for i in range(9):
        t = i / 8.0
        ty = by - h * (0.20 + t * 0.78)
        hw = (1.0 - t * 0.72) * w + ((i * 7 + seed * 5) % 4)
        skew = ((i + seed) % 3 - 1) * 2.2
        col = ["#1B3A34", "#244A40", "#325F4E", "#48785E"][min(3, i // 2)]
        c.path("near_street", f"M{_r(bx)},{_r(ty - 14)}L{_r(bx + hw + skew)},{_r(ty + 6)}Q{_r(bx + hw * 0.4)},{_r(ty + 3)},{_r(bx)},{_r(ty + 7)}Q{_r(bx - hw * 0.4)},{_r(ty + 3)},{_r(bx - hw + skew)},{_r(ty + 6)}Z", fill=col)
        c.path("near_street", f"M{_r(bx)},{_r(ty - 14)}L{_r(bx - hw + skew)},{_r(ty + 6)}L{_r(bx - hw * 0.14)},{_r(ty + 2)}Z", fill=mix(col, "#FFD8A8", 0.28), a=0.45)


def _dune_grass_clump(c: PlaceSceneCanvas, gx: float, gy: float, scale: float, seed: int) -> None:
    c.ellipse("ground_surface", gx + 2, gy + 1, 9.0 * scale, 2.2 * scale, "#4E4234", a=0.20)
    for i, (ox, h, bend, col) in enumerate([(-5.5, -9.0, -2.5, "#4E6A44"), (-3.2, -13.5, 1.0, "#6E8854"), (-1.0, -16.0, 4.2, "#9AA868"), (1.6, -12.8, 6.2, "#7C9456"), (3.8, -9.8, 7.6, "#58764A"), (5.2, -7.2, 8.8, "#B4B472")]):
        wob = ((i * 11 + seed * 7) % 5) - 2.0
        bx = gx + ox * scale
        tip_x, tip_y = bx + (bend + wob * 0.45) * scale, gy + (h - wob * 0.35) * scale
        mid_x, mid_y = bx + bend * 0.35 * scale, gy + h * 0.56 * scale
        c.path("ground_surface", f"M{_r(bx - 1.1 * scale)},{_r(gy)}Q{_r(mid_x - 0.8 * scale)},{_r(mid_y)},{_r(tip_x)},{_r(tip_y)}Q{_r(mid_x + 1.0 * scale)},{_r(mid_y)},{_r(bx + 1.1 * scale)},{_r(gy)}Z", fill=col, a=0.92)


def _draw_sky_and_bay(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 24, PLACE_VB_W, 148, grad=lin_grad(0, 24, 0, 172, "#F29C78", "#FFE6B2", 0.0, 0.72))
    c.rect("sky_haze", 0, 86, PLACE_VB_W, 86, grad=lin_grad(0, 86, 0, 172, "#FFD29E", "#FFEAC4", 0.0, 0.32))
    c.poly("sky_haze", [(432, 0), (522, 0), (618, 172), (344, 172)], grad=lin_grad(476, 0, 476, 172, "#FFF2CE", "#FFF2CE", 0.12, 0.0))
    c.ellipse("sky_haze", 476, 134, 152, 152, grad=rad_grad(476, 134, 152, "#FFF6D6", "#F8A06E", 0.48, 0.0))
    c.ellipse("sky_haze", 476, 135, 22, 22, grad=rad_grad(476, 135, 22, "#FFFCE8", "#FFBA70", 0.96, 0.0))
    for cx, cy, cw, ch, col, al in [(140, 26, 210, 4.2, "#FFE6CC", 0.30), (430, 42, 142, 3.0, "#FFEBD2", 0.24), (688, 22, 198, 3.8, "#FCDCC6", 0.28), (824, 34, 140, 3.2, "#FCD8C4", 0.24)]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(156, 56, 232, 24, "#9A8AAE", "#D6989E", "#FDE0B6", a=0.44, seed=3)
    c.cumulus_bank(794, 52, 244, 24, "#9082A8", "#CE929A", "#FCD8AE", a=0.42, seed=7)
    c.cumulus_bank(356, 68, 140, 16, "#ACA0BE", "#E4B2AC", "#FFE8C8", a=0.24, seed=11)
    for gx, gy_b, gs in [(274, 62, 0.86), (298, 52, 0.70), (620, 48, 0.82), (646, 58, 0.68), (528, 68, 0.60)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#4A4256", a=0.52)
    # Quadratic-Bezier crescent moon (zero disc cutout!) & 16 twilight stars
    c.path("lit_night", "M642.5,18.5Q633.0,25.5,643.5,32.5Q651.5,33.0,653.0,29.0Q642.0,30.0,642.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(642, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (108, 18), (264, 14), (424, 22), (546, 14), (748, 24), (882, 14), (352, 30), (506, 10),
        (678, 28), (192, 34), (468, 20), (818, 22), (308, 24), (602, 34), (446, 12), (710, 14),
    ]):
        c.ellipse("lit_night", sx, sy, 1.4 if i % 3 == 0 else 1.05, 1.4 if i % 3 == 0 else 1.05, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # 2-plane North Shore & West Vancouver headlands + Point Atkinson Lighthouse + West End skyline!
    c.path("far_horizon", "M0,156Q68,128,132,122Q196,104,264,116Q328,92,396,114Q452,130,502,136Q564,106,626,96Q694,112,756,94Q826,110,898,98Q936,108,964,116L964,162L0,162Z", grad=lin_grad(480, 92, 480, 162, "#8C8CA8", "#626C86", 0.72, 0.90))
    c.path("far_horizon", "M0,160Q44,142,96,136Q154,126,216,120Q278,108,332,124Q384,118,432,138Q476,144,518,138Q574,116,634,112Q698,124,764,110Q834,122,906,112Q942,118,964,124L964,162L0,162Z", grad=lin_grad(480, 108, 480, 162, "#5E6E8A", "#3A4E64"))
    for f_d in ["M216,120Q254,112,282,110Q296,134,306,158L226,158Q240,136,216,120Z", "M332,124Q364,120,388,122Q398,140,406,158L340,158Q346,138,332,124Z", "M574,116Q610,112,638,116Q650,136,660,158L586,158Q590,138,574,116Z", "M764,110Q806,118,840,124Q848,140,852,158L774,158Q778,136,764,110Z"]:
        c.path("far_horizon", f_d, fill="#2D3E52", a=0.28)
    # Distant West End / English Bay skyline silhouettes on far eastern flank (x=688..812)!
    for idx_w, (tx, tw, th) in enumerate([(694, 12, 26), (710, 14, 38), (728, 12, 24), (744, 16, 46), (764, 12, 30), (780, 14, 40), (798, 12, 26)]):
        c.rect("far_horizon", tx, 156 - th, tw, th, "#4D637A", a=0.78)
        if idx_w in (1, 3, 5):
            c.rect("far_horizon", tx + 3, 156 - th - 4, tw - 6, 4, "#5E768E", a=0.80)
            c.rect("far_horizon", tx + tw * 0.5 - 0.5, 156 - th - 10, 1.0, 6, "#8AA2B4", a=0.72)
        for wy_w in range(int(160 - th), 152, 6):
            for wx_w in range(tx + 2, tx + tw - 2, 4):
                if (wx_w + wy_w) % 2 == 0:
                    c.rect("lit_night", wx_w, wy_w, 1.8, 2.2, "#FFE4A6", a=0.78)
    lhx, lhy = 128.0, 134.0
    c.poly("far_horizon", [(lhx - 2.8, lhy + 17), (lhx - 1.5, lhy), (lhx + 1.5, lhy), (lhx + 2.8, lhy + 17)], "#F2EAE0")
    c.rect("far_horizon", lhx - 2.0, lhy - 2.8, 4.0, 2.8, "#C84B3C")
    c.poly("lit_night", [(lhx + 1, lhy - 1.5), (lhx + 86, lhy - 14), (lhx + 86, lhy + 7)], grad=lin_grad(lhx + 1, lhy, lhx + 86, lhy, "#FFF2BA", "#FFF2BA", 0.24, 0.0))
    c.ellipse("lit_night", lhx, lhy - 1.4, 2.6, 2.6, "#FFF4C4", a=0.96)
    c.glow_halo(lhx, lhy - 1.4, 14, "#FFE8A8", "#E88E38", 0.42)
    for hx in range(40, 680, 34):
        if 426 < hx < 524 or abs(hx - lhx) < 20:
            continue
        c.ellipse("lit_night", hx, 146 + ((hx * 7) % 10), 1.2, 1.0, "#FFE4A6", a=0.72)
    c.rect("far_horizon", 0, 142, PLACE_VB_W, 22, grad=lin_grad(0, 142, 0, 164, "#FDE4CC", "#FDE4CC", 0.0, 0.34))
    c.path("far_horizon", "M0,160Q120,148,296,156Q420,152,516,158Q700,148,964,154L964,162L0,162Z", fill="#2A4844", a=0.88)
    for ti in range(42):
        tx = ti * 23.0 + _pseudo(ti, 2.9) * 5.0
        th = 6.0 + _pseudo(ti, 5.1) * 5.5
        c.poly("far_horizon", [(tx, 158 - th), (tx + 5.2, 159), (tx - 5.2, 159)], "#203B38", a=0.82)

    # ===== English Bay Shimmering Water + Freighter + Orange Aquabus + Sailboats + SUP =====
    c.rect("mid_water", 0, 158, PLACE_VB_W, 56, grad=lin_grad(0, 158, 0, 214, "#4A8FA6", "#1C5872"))
    for i in range(13):
        c.wave_glint("mid_water", 476 + (((i * 13) % 7) - 3.0), 160.2 + i * 3.4, 24.0 + i * 5.4, 1.8 - i * 0.04, "#FFE4A8", 0.72 - i * 0.04)
    for i in range(56):
        c.wave_glint("mid_water", 24 + _pseudo(i, 3.1) * 912.0, 164 + _pseudo(i, 6.3) * 32.0, 20 + (i % 4) * 12, 1.25, "#DCF4FA", 0.30 + _pseudo(i, 9.2) * 0.18)

    # Classic anchored English Bay cargo freighter w/ stacked colorful containers (x=330!)
    fx, fy = 330.0, 166.5
    c.poly("mid_water", [(fx - 26, fy), (fx + 26, fy), (fx + 22, fy + 4.4), (fx - 22, fy + 4.4)], "#2A3E4A")
    c.rect("mid_water", fx - 22, fy + 3.0, 44, 1.4, "#B84C42")
    for ci, ccol in enumerate(["#D86E4A", "#3A868E", "#E6B44C", "#4E6A82", "#C85648"]):
        c.rect("mid_water", fx - 18 + ci * 7.2, fy - 4.0, 6.4, 4.0, ccol)
    c.rect("mid_water", fx + 15, fy - 8.2, 6.4, 8.2, "#FAF4EC")
    c.ellipse("lit_night", fx + 18, fy - 6.0, 1.4, 1.2, "#FFE4A2", a=0.90)
    c.wave_glint("mid_water", fx, fy + 5.6, 44, 1.1, "#E4FAFC", 0.42)

    # Iconic orange-and-cream False Creek Aquabus mini-ferry (x=562!)
    aqx, aqy = 562.0, 177.0
    c.poly("mid_water", [(aqx - 10, aqy), (aqx + 10, aqy), (aqx + 8, aqy + 3.2), (aqx - 8, aqy + 3.2)], "#E87038")
    c.rect("mid_water", aqx - 7.5, aqy - 5.2, 15, 5.2, "#FAF4EC", rx=0.8)
    c.rect("mid_water", aqx - 6, aqy - 4.0, 12, 2.4, "#3A5464")
    c.rect("lit_night", aqx - 5.5, aqy - 3.6, 11, 1.8, "#FFE2A2", a=0.92)
    c.wave_glint("mid_water", aqx, aqy + 4.4, 18, 1.0, "#EAF8FC", 0.48)

    for bx, by, sc, tilt in [(248, 169, 0.88, -1), (416, 165, 0.72, 1), (602, 166, 0.94, 1), (758, 172, 0.82, -1)]:
        c.poly("mid_water", [(bx - 12 * sc, by), (bx + 12 * sc, by), (bx + 9 * sc, by + 3.4 * sc), (bx - 9 * sc, by + 3.4 * sc)], "#FBF4EC")
        c.rect("mid_water", bx - 10 * sc, by + 2.4 * sc, 20 * sc, 1.2 * sc, "#2E5468")
        c.poly("mid_water", [(bx, by - 1.5 * sc), (bx, by - 22 * sc), (bx + 9.5 * sc * tilt, by - 2 * sc)], "#FFF8EE")
        c.poly("mid_water", [(bx - 1.5 * sc * tilt, by - 1.5 * sc), (bx - 1.0 * sc * tilt, by - 17 * sc), (bx - 8.5 * sc * tilt, by - 2 * sc)], "#E6DDD0")
        c.wave_glint("mid_water", bx, by + 4.8 * sc, 18 * sc, 1.1, "#FFF2D6", 0.42)
        c.ellipse("lit_night", bx, by - 22.2 * sc, 1.2, 1.2, "#FFE6A0", a=0.88)

    # Stand-up paddleboarder in OPEN English Bay channel (x=512, clear of Lifeguard Stand!)
    px, py = 512.0, 184.5
    c.ellipse("mid_water", px, py + 2.0, 14.5, 2.2, "#F6E4CE", a=0.94)
    c.rect("mid_water", px - 11.0, py + 1.4, 22.0, 1.1, "#E86A54")
    c.ellipse("mid_water", px - 1.0, py - 9.8, 1.6, 1.8, "#344654")
    c.rect("mid_water", px - 2.6, py - 7.8, 3.2, 5.4, "#E26A58", rx=0.8)
    c.beam("mid_water", px - 1.6, py - 2.4, px - 1.8, py + 1.4, 1.2, "#2E3E4C")
    c.beam("mid_water", px + 0.6, py - 2.4, px + 0.8, py + 1.4, 1.2, "#2E3E4C")
    c.beam("mid_water", px - 2.0, py - 6.0, px + 4.5, py + 3.0, 0.9, "#46382E")
    c.wave_glint("mid_water", px - 14.0, py + 3.6, 20.0, 1.0, "#EAF8FC", 0.54)
    c.path("mid_water", f"M0,204Q180,192,350,200Q520,206,680,196Q840,190,964,202L964,{gy}L0,{gy}Z", fill="#EEDCB8")
    c.path("mid_water", "M0,202Q180,190,350,198Q520,204,680,194Q840,188,964,200Q840,192,680,198Q520,208,350,202Q180,195,0,207Z", fill="#FFF8EC", a=0.78)
    c.path("mid_water", "M32,205Q200,196,380,203Q560,209,730,199Q860,194,940,203Q860,197,730,202Q560,212,380,206Q200,199,32,208Z", fill="#B6DDE4", a=0.46)


def _draw_kits_pool_and_bathhouse(c: PlaceSceneCanvas) -> None:
    # Riprap granite boulders protecting Kits Pool along ocean edge
    for bx, bw, bh in [(264, 22, 11), (286, 26, 13), (314, 20, 10), (336, 24, 12), (362, 22, 10), (386, 26, 13), (416, 24, 11), (444, 26, 13), (472, 22, 10), (496, 26, 12), (522, 24, 11), (546, 26, 12)]:
        by, col = 197.0, ("#666468" if bx % 3 == 0 else "#7A7678")
        c.path("mid_landmark", f"M{_r(bx - bw * 0.5)},{_r(by + bh * 0.4)}L{_r(bx - bw * 0.36)},{_r(by - bh * 0.55)}L{_r(bx + bw * 0.14)},{_r(by - bh * 0.65)}L{_r(bx + bw * 0.52)},{_r(by - bh * 0.15)}L{_r(bx + bw * 0.46)},{_r(by + bh * 0.45)}Z", fill=col)
        c.poly("mid_landmark", [(bx - bw * 0.36, by - bh * 0.55), (bx + bw * 0.14, by - bh * 0.65), (bx + bw * 0.20, by - bh * 0.10), (bx - bw * 0.24, by - bh * 0.10)], mix(col, "#FFE2BA", 0.32), a=0.74)

    # Saltwater Kitsilano Pool Deck w/ expansion slab joints & Aquamarine Basin!
    c.poly("mid_landmark", [(258, 198), (566, 198), (602, 232), (232, 232)], fill="#EDE6D8")
    c.poly("mid_landmark", [(258, 198), (566, 198), (570, 203), (254, 203)], "#D2C9B6")
    for sj in range(280, 560, 32):
        c.beam("mid_landmark", sj, 198, sj + (sj - 412) * 0.12, 232, 0.7, "#BEB4A0", a=0.45)
    c.rect("mid_landmark", 262, 193.5, 300, 1.4, "#F6F0E4")
    for px in range(266, 564, 24):
        c.rect("mid_landmark", px, 193.5, 1.6, 6.2, "#DFD6C6")
    c.poly("mid_landmark", [(272, 204), (552, 204), (578, 224), (250, 224)], grad=lin_grad(412, 204, 412, 224, "#36C2CE", "#1892A8"))
    for frac in (0.18, 0.34, 0.50, 0.66, 0.82):
        y_ln, xl, xr = 204.0 + frac * 20.0, 272.0 - frac * 22.0, 552.0 + frac * 26.0
        c.rect("mid_landmark", xl + 4, y_ln - 0.5, xr - xl - 8, 1.0, "#E6FBFF", a=0.70)
        for bi in range(11):
            c.ellipse("mid_landmark", xl + 16 + bi * ((xr - xl - 32) / 10.0), y_ln, 1.5, 0.85, "#E86858" if bi % 3 == 0 else "#FFF4DE", a=0.88)
    for wx, wy, wl in [(318, 209, 28), (424, 213, 38), (474, 217, 46), (366, 219, 32), (512, 210, 26)]:
        c.wave_glint("mid_landmark", wx, wy, wl, 1.1, "#E2FCFF", 0.58)
    c.ellipse("mid_landmark", 406.0, 212.5, 2.2, 1.8, "#F2B892")
    c.ellipse("mid_landmark", 405.4, 211.8, 2.0, 1.0, "#E86858")
    c.wave_glint("mid_landmark", 392.0, 213.1, 20, 1.2, "#E8FCFF", 0.72)
    for sb_y in (206, 211, 216, 221):
        sb_x = 554 + (sb_y - 204) * 1.18
        c.rect("mid_landmark", sb_x, sb_y - 3.6, 6.2, 4.0, "#F8F2E8", rx=0.6)
        c.rect("mid_landmark", sb_x, sb_y - 4.0, 6.2, 1.2, "#367E8C")
    for lx_l in (312, 492):
        c.beam("mid_landmark", lx_l, 222.5, lx_l + 1, 218.0, 1.1, "#DAE4E8")
        c.beam("mid_landmark", lx_l + 4.5, 222.5, lx_l + 5.5, 218.0, 1.1, "#DAE4E8")
    c.rect("mid_landmark", 342, 226.5, 28, 3.0, "#8E6444", rx=0.5)
    c.rect("mid_landmark", 346, 226.0, 9, 2.2, "#E86A54", rx=0.4)
    c.rect("mid_landmark", 345, 229.5, 2.0, 2.6, "#5C402E")
    c.rect("mid_landmark", 365, 229.5, 2.0, 2.6, "#5C402E")
    # Subtle horizontal glowing deck rim lights along Kits Pool north edge at Blue Hour!
    for pl_x in range(282, 554, 45):
        c.ellipse("lit_night", pl_x, 201.5, 1.6, 1.2, "#FFF6CE", a=0.92)
        c.glow_halo(pl_x, 201.5, 9, "#FFE4A2", "#18A8C0", 0.34)
    c.poly("lit_night", [(272, 204), (552, 204), (578, 224), (250, 224)], grad=lin_grad(412, 204, 412, 224, "#5CEEF2", "#18A8C0", 0.44, 0.28))

    # Classic Heritage Kitsilano Bathhouse Pavilion
    bx, by, bw, bh = 148.0, 174.0, 126.0, 44.0
    c.poly("mid_architecture", [(bx + bw, by), (bx + bw + 8, by + 4), (bx + bw + 8, by + bh), (bx + bw, by + bh)], "#B6A28A")
    c.rect("mid_architecture", bx, by, bw, bh, grad=lin_grad(bx, by, bx, by + bh, "#F6ECDC", "#DCCAB0"))
    for i in range(42):
        c.rect("mid_architecture", bx + 4 + _pseudo(i, 2.4) * (bw - 24), by + 4 + _pseudo(i, 5.7) * 19, 12 + (i % 3) * 6, 4.2, "#E4D4BA" if i % 2 == 0 else "#EFE4D0", a=0.46, rx=1.0)
    c.rect("mid_architecture", bx, by + 26, bw, 18, "#8F6042")
    for px in range(int(bx) + 4, int(bx + bw), 6):
        c.rect("mid_architecture", px, by + 26, 5.0, 18, "#9C6B4A" if (px // 6) % 2 == 0 else "#7D5236", a=0.40)
        c.rect("mid_architecture", px, by + 26, 0.9, 18, "#603B26", a=0.45)
    c.poly("mid_architecture", [(bx - 12, by + 2), (bx + 18, by - 22), (bx + bw - 18, by - 22), (bx + bw + 12, by + 2)], grad=lin_grad(bx, by - 22, bx, by + 2, "#46786E", "#284E4A"))
    c.rect("mid_architecture", bx - 12, by + 2, bw + 24, 4.2, "#243436", a=0.38)
    for rx in range(int(bx + 12), int(bx + bw - 10), 9):
        c.beam("mid_architecture", rx, by - 21, rx + (rx - (bx + bw * 0.5)) * 0.16, by + 1, 0.9, "#6A9E90", a=0.48)
    gcx = bx + bw * 0.5
    c.poly("mid_architecture", [(gcx - 20, by - 2), (gcx, by - 25), (gcx + 20, by - 2)], "#EFE6D4")
    c.poly("mid_architecture", [(gcx - 23, by - 1), (gcx, by - 28), (gcx + 23, by - 1), (gcx + 19, by), (gcx, by - 22), (gcx - 19, by)], "#2E5650")
    c.ellipse("mid_architecture", gcx, by - 11.5, 5.2, 5.2, "#344C56")
    c.ellipse("lit_night", gcx, by - 11.5, 4.2, 4.2, "#FFD278", a=0.92)
    c.rect("lit_night", gcx - 0.5, by - 15.7, 1.0, 8.4, "#4E3A30")
    c.rect("lit_night", gcx - 4.2, by - 12.0, 8.4, 1.0, "#4E3A30")
    c.cornice_dentils("mid_architecture", bx, by - 1, bw, 4.2, "#EDE2CE", "#FFF8EC", "#5A4638")
    c.arch_win("mid_architecture", bx + 48, by + 14, 30, 30, "#2E3A42")
    c.arch_win("lit_night", bx + 49.5, by + 15.5, 27, 28, "#FFCF7A", a=0.88)
    c.rect("lit_night", bx + 53, by + 28, 20, 14, "#6A482A", a=0.22)
    for wx in (bx + 12, bx + 28, bx + 86, bx + 102):
        c.rect("mid_architecture", wx - 1, by + 23.5, 13, 2.0, "#E8DCC8")
        c.rect("mid_architecture", wx, by + 11, 11, 13, "#364C54", rx=1.0)
        c.rect("mid_architecture", wx + 1, by + 12, 9, 11, "#FFDC94", a=0.72)
        c.rect("lit_night", wx + 1, by + 12, 9, 11, "#FFD072", a=0.92)
        c.rect("lit_night", wx + 5.0, by + 12, 1.0, 11, "#5A4436")
        c.rect("lit_night", wx + 1, by + 17, 9, 1.0, "#5A4436")
    c.rect("mid_architecture", bx + 38, by + 3.8, 50, 7.6, "#285862", rx=1.0)
    for sx in range(int(bx + 43), int(bx + 83), 4):
        c.rect("mid_architecture", sx, by + 6.4, 2.4, 2.4, "#F8F2E6", a=0.90)
    c.rect("mid_architecture", bx + 7, by + 27, 27, 1.8, "#5A3C28")
    for ti, col_t in enumerate(("#E86A54", "#3BA6B2", "#F4C458")):
        c.rect("mid_architecture", bx + 10 + ti * 8, by + 28, 5.2, 10.5, col_t, rx=1.0)
    # Vintage teal beach cruiser bike left of Bathhouse
    bkx, bky = 120.0, PLACE_GROUND_Y - 2.0
    for wx_b in (bkx - 10, bkx + 10):
        c.ellipse("near_street", wx_b, bky - 6.0, 6.2, 6.2, "#323438")
        c.ellipse("near_street", wx_b, bky - 6.0, 4.4, 4.4, "#EADAC0")
        c.ellipse("near_street", wx_b, bky - 6.0, 1.2, 1.2, "#46484C")
    for x0, y0, x1, y1, col_k in [(bkx - 10, bky - 6, bkx - 2, bky - 13, "#3E949A"), (bkx - 2, bky - 13, bkx + 7, bky - 14, "#3E949A"), (bkx - 10, bky - 6, bkx - 1, bky - 5.5, "#3E949A"), (bkx - 2, bky - 13, bkx - 1, bky - 5.5, "#3E949A"), (bkx + 7, bky - 14, bkx + 10, bky - 6, "#3E949A"), (bkx + 7, bky - 14, bkx + 6, bky - 18.5, "#4C4E52")]:
        c.beam("near_street", x0, y0, x1, y1, 1.5, col_k)
    c.rect("near_street", bkx - 5.2, bky - 15.2, 5.4, 2.0, "#7E5236", rx=0.8)
    c.rect("near_street", bkx + 7.5, bky - 17.5, 6.0, 4.8, "#C49A62", rx=0.8)
    for lx in (bx + 42, bx + 84):
        c.rect("mid_architecture", lx - 2.0, by + 20, 4.0, 5.2, "#46382E", rx=0.8)
        c.rect("lit_night", lx - 1.3, by + 21, 2.6, 3.2, "#FFF2C0")
        c.glow_halo(lx, by + 22.5, 14, "#FFD680", "#E88A38", 0.50)


def _draw_lifeguard_volleyball_and_cafe(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Kits Beach Volleyball Net (x=592..634, cedar posts, crisp mesh, court tape & sunlit ball!)
    vx0, vx1 = 592.0, 634.0
    c.rect("ground_surface", vx0 - 4, gy + 1.0, vx1 - vx0 + 10, 1.3, "#FAF4EC", a=0.66)
    c.rect("near_street", vx0, gy - 34, 2.2, 36, "#7A583E")
    c.rect("near_street", vx1, gy - 34, 2.2, 36, "#7A583E")
    c.rect("near_street", vx0, gy - 32, vx1 - vx0 + 2, 1.6, "#FAF4EC")
    c.rect("near_street", vx0, gy - 20, vx1 - vx0 + 2, 1.3, "#FAF4EC")
    for nx_v in range(int(vx0 + 4), int(vx1), 4):
        c.rect("near_street", nx_v, gy - 31, 0.85, 11, "#6C6058", a=0.58)
    for ny_v in range(int(gy - 29), int(gy - 20), 3):
        c.rect("near_street", vx0 + 1, ny_v, vx1 - vx0, 0.75, "#6C6058", a=0.52)
    c.ellipse("ground_surface", 614, gy + 1.5, 2.8, 2.8, "#FAF4EC")
    c.ellipse("ground_surface", 613.4, gy + 0.9, 1.2, 1.2, "#3A88B4", a=0.82)

    # Angled beach umbrella & striped towel tucked cleanly right of Kits Pool!
    ux, uy = 576.0, gy + 4.0
    c.ellipse("ground_surface", ux + 8, uy + 5.0, 18, 4.0, "#5A4638", a=0.20)
    c.poly("ground_surface", [(ux - 16, uy + 6), (ux + 6, uy + 4), (ux + 11, uy + 11), (ux - 12, uy + 13)], "#F6ECE0")
    for st in range(3):
        c.poly("ground_surface", [(ux - 13 + st * 7, uy + 6), (ux - 9 + st * 7, uy + 5.6), (ux - 5 + st * 7, uy + 12.2), (ux - 9 + st * 7, uy + 12.5)], "#3894A4" if st % 2 == 0 else "#E86852", a=0.88)
    c.beam("near_street", ux - 2, uy + 5, ux + 2, uy - 24, 1.8, "#D4C4A8")
    c.path("near_street", f"M{_r(ux - 20)},{_r(uy - 18)}Q{_r(ux + 2)},{_r(uy - 34)},{_r(ux + 24)},{_r(uy - 20)}Z", fill="#E86A54")
    c.path("near_street", f"M{_r(ux - 8)},{_r(uy - 20)}Q{_r(ux + 2)},{_r(uy - 32)},{_r(ux + 12)},{_r(uy - 21)}Z", fill="#FFF2E0")
    c.path("near_street", f"M{_r(ux - 1.5)},{_r(uy - 20.5)}Q{_r(ux + 2)},{_r(uy - 32)},{_r(ux + 5.5)},{_r(uy - 21)}Z", fill="#348E9E")

    # Elevated Coral-and-Cream Cedar Lifeguard Lookout Stand
    lx, ly = 668.0, 166.0
    c.poly("ground_surface", [(lx - 14, gy + 2), (lx + 18, gy + 2), (lx + 64, gy + 16), (lx + 24, gy + 20)], "#5A4638", a=0.20)
    for x0, y0, x1, y1, th_l, col_l in [(lx - 16, gy + 2, lx - 10, ly + 28, 3.6, "#866248"), (lx + 16, gy + 2, lx + 10, ly + 28, 3.6, "#664632"), (lx - 13, gy - 6, lx + 13, ly + 28, 1.8, "#74523A"), (lx + 13, gy - 6, lx - 13, ly + 28, 1.8, "#74523A"), (lx + 30, gy + 2, lx + 12, ly + 26, 2.8, "#7A583E")]:
        c.beam("near_street", x0, y0, x1, y1, th_l, col_l)
    for st in range(6):
        t = st / 5.0
        c.rect("near_street", lx + 26 - t * 14, gy - 2 - t * (gy - ly - 30), 8, 1.8, "#A68262")
    c.rect("near_street", lx - 22, ly + 24, 44, 4.2, "#E8DAC2", rx=0.6)
    c.rect("near_street", lx - 20, ly + 15, 40, 2.0, "#F8F2EA")
    for rx in (-18, -9, 0, 9, 18):
        c.rect("near_street", lx + rx - 1.0, ly + 15, 2.0, 10, "#F2EAE0")
    c.rect("near_street", lx - 13, ly - 2, 26, 26, grad=lin_grad(lx - 13, ly, lx + 13, ly, "#FFF8EE", "#DDD2BE"))
    c.rect("near_street", lx - 13, ly + 13, 26, 5.2, "#E26652")
    c.poly("near_street", [(lx - 21, ly - 2), (lx + 21, ly - 7), (lx + 19, ly - 1), (lx - 19, ly + 2)], "#D45240")
    c.rect("near_street", lx - 19, ly + 1, 38, 2.4, "#2C1E22", a=0.34)
    c.rect("near_street", lx - 9.5, ly + 1, 19, 9.5, "#3E6272")
    c.rect("near_street", lx - 8.5, ly + 2, 8, 7.5, "#A8D4DE", a=0.42)
    c.rect("lit_night", lx - 8.5, ly + 2, 17, 7.5, "#FFD278", a=0.92)
    c.rect("lit_night", lx - 0.5, ly + 2, 1.2, 7.5, "#5A4038")
    c.ellipse("near_street", lx - 21, ly + 19, 2.6, 6.2, "#F2563C")
    c.rect("near_street", lx - 21.6, ly + 10, 1.2, 4.0, "#F8F2E8")
    c.rect("near_street", lx + 15, ly - 19, 1.4, 14, "#4E4238")
    c.poly("near_street", [(lx + 16.4, ly - 19), (lx + 27, ly - 15.5), (lx + 16.4, ly - 12)], "#E85642")
    c.glow_halo(lx + 14, ly - 8, 12, "#FFE498", "#F09438", 0.54)

    # West 4th Beachfront Coffee & Juice Shack (cedar siding, espresso bar, chalkboard, surfboards!)
    sx, sy, sw, sh = 742.0, 160.0, 134.0, 72.0
    c.poly("mid_architecture", [(sx + sw, sy - 6), (sx + sw + 9, sy - 1), (sx + sw + 9, sy + sh), (sx + sw, sy + sh)], "#BCA890")
    c.rect("mid_architecture", sx, sy, sw, sh, grad=lin_grad(sx, sy, sx + sw, sy, "#F6ECDC", "#DCCAB4"))
    for py in range(int(sy) + 5, int(sy + 44), 5):
        c.rect("mid_architecture", sx, py, sw, 0.9, "#B69C80", a=0.30)
        if (py // 5) % 3 == 0:
            c.rect("mid_architecture", sx + ((py * 7) % 72), py, 32, 4.2, "#EADCC4", a=0.42)
    c.rect("mid_architecture", sx, sy + 44, sw, 28, "#4A848A")
    for px in range(int(sx) + 4, int(sx + sw), 8):
        c.rect("mid_architecture", px, sy + 44, 1.0, 28, "#35666E", a=0.42)
    c.rect("mid_architecture", sx, sy + 66, sw, 6, "#666260")
    c.poly("mid_architecture", [(sx - 10, sy), (sx + sw + 10, sy - 9), (sx + sw + 10, sy + 1), (sx - 10, sy + 6)], "#344A52")
    for sh_x in range(int(sx - 4), int(sx + sw + 6), 12):
        c.rect("mid_architecture", sh_x, sy - 2 - (sh_x - sx) * 0.06, 6.0, 1.4, "#5A7278", a=0.52)
    c.rect("mid_architecture", sx - 6, sy + 5, sw + 12, 4.2, "#2A1E24", a=0.36)
    c.rect("mid_architecture", sx + 10, sy + 32, 3.0, 19, "#2C565E")
    c.rect("mid_architecture", sx + 97, sy + 32, 3.0, 19, "#2C565E")
    c.rect("mid_architecture", sx + 14, sy + 8, 84, 10, "#2C565E", rx=1.2)
    for ch in range(9):
        c.rect("mid_architecture", sx + 22 + ch * 7.4, sy + 11.4, 4.2, 3.0, "#FBF2E0", a=0.90)
    c.scalloped_awning("mid_architecture", sx + 10, sy + 20, 92, 13, 8, "#4E8E76", "#FAF2E2", "#282226")
    c.rect("mid_architecture", sx + 18, sy + 33, 76, 17, "#2E2626")
    c.rect("lit_night", sx + 20, sy + 35, 72, 15, "#FFD280", a=0.92)
    for plx in (sx + 34, sx + 56, sx + 78):
        c.rect("mid_architecture", plx - 0.5, sy + 33, 1.0, 5.2, "#3E322E")
        c.poly("mid_architecture", [(plx - 3.6, sy + 40), (plx + 3.6, sy + 40), (plx + 1.8, sy + 37.5), (plx - 1.8, sy + 37.5)], "#C86844")
        c.rect("lit_night", plx - 0.5, sy + 34, 1.0, 4.0, "#46362E", a=0.85)
        c.poly("lit_night", [(plx - 3.6, sy + 40), (plx + 3.6, sy + 40), (plx + 1.8, sy + 37.5), (plx - 1.8, sy + 37.5)], "#7A3A28", a=0.82)
        c.glow_halo(plx, sy + 41, 9, "#FFF0B0", "#E88E38", 0.44)
    c.rect("mid_architecture", sx + 26, sy + 43, 12, 7.0, "#5C686E", rx=0.8)
    c.rect("mid_architecture", sx + 50, sy + 44, 6, 5.8, "#D49664", rx=1.0)
    c.rect("lit_night", sx + 26, sy + 43, 12, 6.2, "#464C52", a=0.68, rx=0.8)
    c.rect("lit_night", sx + 50, sy + 44, 6, 5.2, "#9E643A", a=0.62, rx=1.0)
    c.rect("mid_architecture", sx + 16, sy + 49, 80, 3.8, "#B48658")
    for cx_p in (sx + 44, sx + 66, sx + 74, sx + 82):
        c.rect("mid_architecture", cx_p, sy + 44.8, 3.4, 4.4, "#FAF2E6", rx=0.6)
        c.rect("lit_night", cx_p, sy + 44.8, 3.4, 4.4, "#D6C4A6", a=0.72, rx=0.6)
    for bsx in (sx + 34, sx + 72):
        c.rect("near_street", bsx - 5, gy - 14, 10, 2.4, "#9A6C44", rx=0.6)
        c.beam("near_street", bsx - 3.5, gy - 12, bsx - 5.2, gy + 1, 1.6, "#5C402C")
        c.beam("near_street", bsx + 3.5, gy - 12, bsx + 5.2, gy + 1, 1.6, "#5C402C")
    c.rect("mid_architecture", sx + 106, sy + 32, 1.0, 8, "#48382E")
    c.ellipse("mid_architecture", sx + 106.5, sy + 42, 4.4, 3.2, "#C46E4E")
    c.ellipse("mid_architecture", sx + 106.5, sy + 39, 6.6, 3.8, "#4A7E56")
    ax = sx + 2.0
    c.poly("near_street", [(ax - 4, gy + 1), (ax + 2, gy - 15), (ax + 8, gy + 1)], "#363638")
    c.poly("near_street", [(ax - 2, gy - 1), (ax + 2, gy - 13), (ax + 6, gy - 1)], "#282A2E")
    c.rect("near_street", ax, gy - 9.5, 4.2, 1.0, "#F6E8CA")
    c.rect("near_street", ax - 0.5, gy - 6.5, 5.2, 1.0, "#E8986E")
    rx_s = sx + 114.0
    c.rect("near_street", rx_s - 4, gy - 4, 24, 3.6, "#7A583E")
    for off, h_b, col_b, stripe in [(0, 44, "#F6C258", "#FAF2E2"), (6, 48, "#E86E58", "#FFF0DC"), (12, 42, "#389BA6", "#F8F2E4"), (18, 46, "#5C8A6E", "#FFE4A6")]:
        bx_f = rx_s + off
        c.path("near_street", f"M{_r(bx_f - 2.6)},{_r(gy - 3)}Q{_r(bx_f - 3.6)},{_r(gy - h_b * 0.55)},{_r(bx_f)},{_r(gy - h_b)}Q{_r(bx_f + 3.6)},{_r(gy - h_b * 0.55)},{_r(bx_f + 2.6)},{_r(gy - 3)}Z", fill=col_b)
        c.rect("near_street", bx_f - 0.6, gy - h_b + 5, 1.2, h_b - 9, stripe, a=0.88)
    c.cable_quad("near_street", sx + 4, sy + 2, 706, sy + 22, lx + 16, ly - 4, 0.9, "#362C2E")
    for i in range(6):
        t = (i + 1) / 7.0
        mt = 1.0 - t
        fx_e = mt * mt * (sx + 4) + 2 * mt * t * 706 + t * t * (lx + 16)
        fy_e = mt * mt * (sy + 2) + 2 * mt * t * (sy + 22) + t * t * (ly - 4) + 1.4
        c.ellipse("lit_night", fx_e, fy_e, 2.0, 2.2, "#FFF2BA")
        c.glow_halo(fx_e, fy_e, 11, "#FFD67E", "#EA8838", 0.52)


def _draw_beach_foreground_and_trees(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#ECDCBA", "#C6AE8A"))
    c.path("ground_surface", f"M0,{gy + 4}Q180,{gy - 2},360,{gy + 8}Q560,{gy + 16},740,{gy + 4}Q880,{gy - 2},964,{gy + 6}L964,{gy + 28}L0,{gy + 28}Z", fill="#E0C9A4", a=0.72)
    # Hash-scattered sand ripple grains, tiny coastal shells & beach pebbles (zero flat beige!)
    for i in range(440):
        sx_r = 2.0 + _pseudo(i, 2.3) * 956.0
        sy_r = gy + _pseudo(i, 5.9) * 24.0
        col_r = ["#F4E8CE", "#B8A080", "#D6C09C", "#9C8A74", "#E6D4B2", "#FBF0DC"][i % 6]
        c.rect("ground_surface", sx_r, sy_r, 3.8 + (i % 5) * 2.2, 1.4, col_r, a=0.40, rx=0.6)
    # Tiny coastal pink/ivory shells tucked organically near driftwood line
    for i in range(28):
        c.ellipse("ground_surface", 14.0 + _pseudo(i, 15.1) * 932.0, gy + 4.0 + _pseudo(i, 18.7) * 18.0, 1.5, 1.0, "#F8ECE2" if i % 2 == 0 else "#E8C0B4", a=0.62)
    c.path("ground_surface", f"M0,{gy + 24}Q240,{gy + 16},500,{gy + 22}Q760,{gy + 26},964,{gy + 18}L964,{gy + 24}Q760,{gy + 32},500,{gy + 28}Q240,{gy + 22},0,{gy + 30}Z", fill="#9A8064", a=0.78)
    c.path("ground_surface", f"M0,{gy + 28}Q240,{gy + 20},500,{gy + 26}Q760,{gy + 30},964,{gy + 22}L964,320L0,320Z", grad=lin_grad(0, gy + 22, 0, 320, "#D6CEC2", "#AFA69A"))
    # Concrete seawall slab expansion joints + granite flecks!
    for sx in range(84, 920, 96):
        c.beam("ground_surface", sx, gy + 25, sx - 28, 320, 1.1, "#8A847B", a=0.34)
    for i in range(300):
        c.rect("ground_surface", 2.0 + _pseudo(i, 4.1) * 956.0, gy + 26 + _pseudo(i, 7.7) * 34.0, 6.0 + (i % 4) * 2.8, 1.8, ["#E4DDD2", "#8E8880", "#C8C0B4"][i % 3], a=0.34, rx=0.5)
    # Coral-rose Kits Beach seawall bike lane w/ hollow-wheel cyclist icons & dashed dividers!
    c.path("ground_surface", "M0,294Q260,288,520,292Q780,296,964,288L964,312L0,312Z", fill="#A45448", a=0.84)
    for dx in range(42, 920, 92):
        c.rect("ground_surface", dx, 300, 26, 2.0, "#F4ECE0", a=0.48, rx=0.8)
    for bx_ic in (240, 560, 820):
        for wox in (-5.0, 5.0):
            c.ellipse("ground_surface", bx_ic + wox, 302.5, 2.8, 2.2, "#FAF4EC", a=0.82)
            c.ellipse("ground_surface", bx_ic + wox, 302.5, 1.5, 1.2, "#A45448", a=0.90)
        c.beam("ground_surface", bx_ic - 5.0, 302.5, bx_ic + 0.2, 298.8, 1.0, "#FAF4EC", a=0.84)
        c.beam("ground_surface", bx_ic + 5.0, 302.5, bx_ic + 1.8, 298.6, 1.0, "#FAF4EC", a=0.84)
        c.beam("ground_surface", bx_ic - 1.6, 299.0, bx_ic + 2.2, 299.0, 1.0, "#FAF4EC", a=0.84)
    # Massive weathered silver-cedar driftwood logs w/ grain lines & shadows
    for dx, dy, dl, dr in [(106, gy + 12, 48, 4.0), (336, gy + 15, 62, 4.4), (598, gy + 19, 46, 3.6), (712, gy + 17, 42, 3.5)]:
        c.ellipse("ground_surface", dx + 3, dy + 3.2, dl * 0.52, 2.2, "#46382E", a=0.22)
        c.rect("ground_surface", dx - dl * 0.5, dy - dr * 0.5, dl, dr, grad=lin_grad(dx, dy - dr, dx, dy + dr, "#D2C8B8", "#8C8276"), rx=dr * 0.45)
        c.rect("ground_surface", dx - dl * 0.36, dy - 0.6, dl * 0.68, 0.8, "#6A5E54", a=0.35)
        c.ellipse("ground_surface", dx + dl * 0.5 - 1.5, dy, 1.8, dr * 0.48, "#6A5E54")
    for idx, (gx_t, sc_g) in enumerate([(44, 1.0), (88, 0.85), (138, 0.92), (218, 0.82), (304, 0.78), (576, 0.86), (722, 0.90), (892, 0.94), (936, 0.82)]):
        _dune_grass_clump(c, gx_t, gy + 23, sc_g, seed=idx + 1)

    # Framing Douglas firs, blooming arbutus canopy, stacked kayaks & vintage green park lamps!
    _douglas_fir(c, 32, gy + 4, 158, 44, seed=1)
    _douglas_fir(c, 82, gy + 2, 122, 34, seed=4)
    # Colorful stacked sea kayaks resting neatly on cedar sand rack near left park edge (x=88..112)
    for ky_k, k_col, k_y in [(98, "#F2B844", gy + 5.5), (98, "#2C8E98", gy + 1.0)]:
        c.path("near_street", f"M{_r(ky_k - 14)},{_r(k_y)}Q{_r(ky_k)},{_r(k_y - 3.6)},{_r(ky_k + 16)},{_r(k_y)}Q{_r(ky_k)},{_r(k_y + 2.8)},{_r(ky_k - 14)},{_r(k_y)}Z", fill=k_col)
    # Timber boardwalk transition slats stepping off the seawall down onto sand (x=420..464)
    for bp_i in range(7):
        c.rect("ground_surface", 422 + bp_i * 6.5, gy + 22, 5.2, 7.5, "#A48060" if bp_i % 2 == 0 else "#926E50", rx=0.6, a=0.82)
    c.botanical_tree(tx=926, gy=gy + 2, height=144, crown_rx=42, crown_ry=36, deep_col="#22443A", mid_col="#3C6B4E", hi_col="#78985A", rim_col="#F2C87E", bark_dark="#784434", bark_lit="#C27452", seed=6, bounce_glow=True)
    # Two vintage green-iron Kits Beach park globe lamps framing pool/shack transitions
    for gx_l in (138, 728):
        c.rect("near_street", gx_l - 3.2, gy - 10, 6.4, 12, "#2F4F46", rx=1.0)
        c.rect("near_street", gx_l - 1.8, gy - 48, 3.6, 40, "#3B6256")
        c.ellipse("near_street", gx_l, gy - 50.5, 4.2, 4.6, "#FAF4DE")
        c.glow_halo(gx_l, gy - 50.5, 18, "#FFE8A8", "#E89638", 0.52)
        c.ellipse("lit_night", gx_l, gy - 50.5, 3.8, 4.2, "#FFF8DC", a=0.96)
    for lx in (176, 302, 576, 718, 858):
        c.rect("near_street", lx - 2.0, gy + 6, 4.0, 16, "#36424A", rx=0.8)
        c.rect("near_street", lx - 1.6, gy + 8, 3.2, 3.6, "#FFF2C8")
        c.glow_halo(lx, gy + 9.5, 13, "#FFE088", "#EA8838", 0.42)
        c.ellipse("lit_night", lx, gy + 26, 28, 7, grad=rad_grad(lx, gy + 26, 28, "#FFDC94", "#E88E38", 0.22, 0.0))


def build_kitsilano() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/vancouver/kitsilano",
        name="Kitsilano",
        subtitle="Kits Pool · English Bay · Vancouver",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_bay(c)
    _draw_kits_pool_and_bathhouse(c)
    _draw_lifeguard_volleyball_and_cafe(c)
    _draw_beach_foreground_and_trees(c)
    return c.to_scene_dict()
