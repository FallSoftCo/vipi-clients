"""#062 Portland, Oregon, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Rose City / Mount Hood / Willamette River plate (shard-02!):
  - Luminous Pacific Northwest rose-amber-evergreen sunset w/ gradient sun shafts,
    valley mist clouds, cirrus wisps, crescent moon, river gulls & Blue Hour stars
  - Far Horizon: Iconic snow-capped volcanic cone MOUNT HOOD (cx=358, rose-gold
    alpenglow left, cool glacier shadow right, summit snow plume!) above layered
    Douglas-fir forested foothills & KOIN Center terracotta pyramid tower
  - Mid Water: Shimmering WILLAMETTE RIVER (160 calligraphic wave glints!) w/
    alpenglow reflection, green bridge shimmer & peaceful wooden river kayak
  - Mid Landmark: Iconic verdigris-green Gothic-arched ST. JOHNS SUSPENSION BRIDGE
    (x=472..704, twin Gothic steel towers, open cable_quad catenary cables,
    vertical suspenders & glowing deck necklace lights!)
  - Left Streetscape: Cedar & brick Craft Coffee Roastery (rafter tails, espresso
    bar, pour-over kettle & Edison pendants) + Rose City Independent Bookshop
    (terracotta brick, angled colored book spines & climbing ivy!)
  - Right Streetscape: Authentic Portland Food-Cart Pod (mint & mustard vintage
    trailers beneath warm Edison festoon string lights w/ bar stools!) + Douglas-fir
    Brewery Taproom (river-stone plinth, steep cedar gable & glowing taproom!)
  - Riverwalk granite promenade (580+ flecks!), steel railing, wooden benches,
    spoked mint bike, blooming red/blush PORTLAND ROSE planters, sculpted Douglas
    firs & autumn maple, green double-globe lamps & 88 golden-angle fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_hood_and_bridge(c: PlaceSceneCanvas) -> None:
    wl = 172.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#2F446E", "#FFD0A8", 0.0, 0.90))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 116, grad=lin_grad(0, 56, 0, wl, "#D87E74", "#FFDFAC", 0.0, 0.34))
    c.ellipse("sky_haze", 358, 124, 168, 120, grad=rad_grad(358, 124, 168, "#FFF6D8", "#EE8E6A", 0.54, 0.0))
    for sx, sw, tilt, a0 in [(266, 52, -26, 0.08), (358, 92, 0, 0.10), (452, 50, 26, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE6BA", "#FFE6BA", a0, 0.0),
        )
    c.cirrus_streak(194, 22, 200, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(730, 20, 204, 3.4, "#F6C8D4", 0.28)
    c.cumulus_bank(270, 44, 160, 15, "#6C689A", "#D28A94", "#FFE0B8", a=0.38, seed=17)
    c.cumulus_bank(748, 38, 168, 15, "#626092", "#C68292", "#FCD6B4", a=0.32, seed=31)
    mx, my = 886.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(248, 48, 0.72), (274, 40, 0.58), (586, 44, 0.66)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(30):
        sx = 22 + ((i * 217 + (i % 5) * 53 + 17) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 50)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # HERO FAR HORIZON: Sculpted volcanic cone of MOUNT HOOD w/ jagged arêtes, glacial ridges & alpenglow!
    hx = 358.0
    c.poly("far_horizon", [(hx - 148, wl), (hx - 62, 108), (hx - 28, 70), (hx - 12, 42), (hx + 4, 38), (hx + 16, 48), (hx + 34, 74), (hx + 68, 108), (hx + 158, wl)], "#5A6082")
    # Sunlit rose-gold alpenglow left snow face + volcanic rock ribs + cool glacier right face!
    c.poly("far_horizon", [(hx - 88, 126), (hx - 54, 102), (hx - 28, 70), (hx - 12, 42), (hx + 4, 38), (hx - 2, 76), (hx - 16, 106), (hx - 36, 98), (hx - 56, 122)], "#FAEBE4")
    c.poly("far_horizon", [(hx - 4, 96), (hx + 4, 38), (hx + 16, 48), (hx + 34, 74), (hx + 58, 104), (hx + 36, 114), (hx + 18, 96), (hx + 6, 108)], "#B8BCD8")
    # Dramatic dark volcanic rock ridges peeking through Hood's snowfields
    c.poly("far_horizon", [(hx - 14, 72), (hx - 6, 56), (hx - 2, 76), (hx - 12, 92)], "#7A7696", a=0.76)
    c.poly("far_horizon", [(hx + 14, 70), (hx + 24, 62), (hx + 34, 92), (hx + 20, 84)], "#686A8A", a=0.78)
    c.poly("far_horizon", [(hx - 46, 98), (hx - 30, 80), (hx - 24, 104), (hx - 42, 112)], "#8E84A2", a=0.66)
    # Soft summit snow plume drifting east
    c.cirrus_streak(hx + 26, 40, 52, 3.2, "#F6E8E8", 0.38)
    # Three staggered atmospheric tiers of organic Pacific Northwest Douglas-fir Forest Park ridges!
    c.path("far_horizon", f"M180,{wl}Q290,136,410,148Q540,132,740,{wl}Z", "#4B686A", a=0.84)
    c.path("far_horizon", f"M190,{wl}Q310,144,440,154Q580,142,740,{wl}Z", "#395652", a=0.90)
    for fi in range(52):
        fx = 216 + fi * 9.8 + (fi % 3) * 1.8
        if 476 < fx < 702:
            continue
        fh = 10 + ((fi * 17) % 16) + (fi % 4) * 2.5
        fw = 4.2 + (fi % 3) * 1.4
        col = "#243E3A" if fi % 3 == 0 else "#2E4C44" if fi % 3 == 1 else "#385A4E"
        c.poly("far_horizon", [(fx - fw, wl), (fx, wl - fh), (fx + fw, wl)], col, a=0.92)
        c.poly("far_horizon", [(fx - fw * 0.72, wl - fh * 0.42), (fx, wl - fh * 0.94), (fx + fw * 0.72, wl - fh * 0.42)], col, a=0.92)
    # Distant downtown Portland terracotta KOIN Center silhouette tucked modestly left-of-center!
    c.rect("far_horizon", 252, 128, 20, wl - 128, "#8A6C72")
    c.rect("far_horizon", 265, 128, 7, wl - 128, "#5A444A", a=0.58)
    c.rect("far_horizon", 256, 116, 12, 12, "#BE8470")
    c.poly("far_horizon", [(256, 116), (262, 102), (268, 116)], "#5E7C84")
    c.rect("far_horizon", 278, 136, 18, wl - 136, "#5C6882")
    for wx in (257, 263, 282, 289):
        for wy in range(134, int(wl) - 8, 8):
            c.rect("lit_night", wx, wy, 2.2, 2.4, "#FFE6A6", a=0.68)

    # HERO MID LANDMARK: Verdigris-green Gothic-arched ST. JOHNS SUSPENSION BRIDGE (x=470..712)!
    t1, t2 = 528.0, 654.0
    deck_y = 148.0
    for ox in (-1.2, 1.2):
        col = "#90B8AA" if ox < 0 else "#3D625A"
        c.cable_quad("mid_landmark", 472, deck_y, 500, 140, t1, 78, 1.8 if ox < 0 else 1.2, col, steps=12)
        c.cable_quad("mid_landmark", t1, 78, (t1 + t2) * 0.5, 148, t2, 78, 2.0 if ox < 0 else 1.4, col, steps=20)
        c.cable_quad("mid_landmark", t2, 78, 682, 140, 710, deck_y, 1.8 if ox < 0 else 1.2, col, steps=12)
    for sx in range(482, 704, 12):
        if abs(sx - t1) < 8 or abs(sx - t2) < 8:
            continue
        if sx < t1:
            t = (sx - 472.0) / (t1 - 472.0)
            cy = (1 - t) ** 2 * deck_y + 2 * (1 - t) * t * 140 + t * t * 78
        elif sx < t2:
            t = (sx - t1) / (t2 - t1)
            cy = (1 - t) ** 2 * 78 + 2 * (1 - t) * t * 148 + t * t * 78
        else:
            t = (sx - t2) / (710.0 - t2)
            cy = (1 - t) ** 2 * 78 + 2 * (1 - t) * t * 140 + t * t * deck_y
        if cy < deck_y - 2:
            c.rect("mid_landmark", sx - 0.5, cy, 1.0, deck_y - cy, "#6C9486", a=0.76)
    c.rect("mid_landmark", 470, deck_y - 1.5, 244, 5.2, "#385E54")
    c.rect("mid_landmark", 470, deck_y - 2.2, 244, 1.5, "#92BAAA")
    for dl in range(478, 706, 16):
        c.ellipse("lit_night", dl, deck_y - 1.0, 1.4, 1.4, "#FFE6A2", a=0.88)
    for sx in range(536, 648, 16):
        t = (sx - t1) / (t2 - t1)
        cy = (1 - t) ** 2 * 78 + 2 * (1 - t) * t * 148 + t * t * 78
        c.ellipse("lit_night", sx, cy, 1.3, 1.3, "#FFF0BE", a=0.80)
    for tcx in (t1, t2):
        c.rect("mid_landmark", tcx - 9, 78, 4.4, wl - 78, "#568276")
        c.rect("mid_landmark", tcx + 4.6, 78, 4.4, wl - 78, "#365A50")
        c.beam("mid_landmark", tcx - 5, 86, tcx + 5, 108, 1.1, "#2A4C44", a=0.72)
        c.beam("mid_landmark", tcx + 5, 86, tcx - 5, 108, 1.1, "#2A4C44", a=0.72)
        c.poly("mid_landmark", [(tcx - 10, 78), (tcx, 64), (tcx + 10, 78)], "#4A7468")
        c.arch_win("mid_landmark", tcx - 4.6, 86, 9.2, 20, "#24403A", a=0.42)
        c.arch_win("mid_landmark", tcx - 4.6, 114, 9.2, 26, "#24403A", a=0.42)
        c.rect("mid_landmark", tcx - 10, 108, 20, 3.4, "#689486")
        c.ellipse("lit_night", tcx, 63, 1.6, 1.6, "#FFE69C", a=0.92)


def _draw_willamette_and_kayak(c: PlaceSceneCanvas) -> None:
    wl, gy = 172.0, c.ground_y
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#245A72", "#143446"))
    for i in range(13):
        c.wave_glint("mid_water", 358 + ((i * 9) % 15) - 7, wl + 6 + i * 3.8, 128 - i * 5.8, 1.8, "#FFE2BA", 0.48 - i * 0.032)
    for i in range(160):
        c.wave_glint("mid_water", 220 + ((i * 83) % 500), wl + 5 + ((i * 19) % 48), 8 + (i % 4) * 5, 1.0, "#9ED2DC", 0.22 + (i % 3) * 0.06)
    for rx in (358, 528, 654):
        c.wave_glint("lit_night", rx, wl + 20, 26, 2.0, "#FFE09E", 0.34)
    # Peaceful wooden cedar river kayak gliding cleanly in open water west of the maple!
    kx, ky = 382.0, wl + 32.0
    c.wave_glint("mid_water", kx - 14, ky + 3.8, 28, 1.5, "#E8F6F8", 0.46)
    c.poly("mid_water", [(kx - 20, ky), (kx + 20, ky), (kx + 12, ky + 3.2), (kx - 12, ky + 3.2)], "#C8783A")
    c.ellipse("mid_water", kx, ky - 2.0, 2.8, 2.8, "#384452")
    c.rect("mid_water", kx - 3.2, ky - 8.2, 6.4, 6.2, "#D64E44", rx=1.2)
    c.beam("mid_water", kx - 11, ky - 6, kx + 11, ky + 1, 1.0, "#E8C480")


def _draw_left_roastery_and_bookshop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left Hero: Cedar & Brick Craft COFFEE ROASTERY (x=8..136)
    x0, w0 = 8.0, 128.0
    c.rect("mid_architecture", x0, 108, w0, gy - 108, grad=lin_grad(x0, 108, x0 + w0, 108, "#9E6E46", "#744C30"))
    for fi in range(64):
        fx = x0 + 4 + ((fi * 31 + (fi // 7) * 13) % int(w0 - 10))
        fy = 114 + ((fi * 17 + (fi // 6) * 11) % 50)
        c.rect("mid_architecture", fx, fy, 4.2, 1.4, "#B8865C" if fi % 2 else "#5E3C22", a=0.28)
    for cy_s in range(114, 166, 6):
        c.rect("mid_architecture", x0, cy_s, w0, 1.0, "#56341E", a=0.35)
    c.rect("mid_architecture", x0 - 4, 102, w0 + 8, 7.6, "#3C3028")
    for rx_t in range(int(x0) + 4, int(x0 + w0), 12):
        c.rect("mid_architecture", rx_t, 108, 2.4, 4.4, "#4E3A2E")
    for wx in (22, 68):
        c.rect("mid_architecture", wx, 122, 34, 28, "#262834")
        c.rect("lit_night", wx + 1.5, 123.5, 31, 25, "#FFDE90", a=0.80)
        c.rect("lit_night", wx + 16.2, 122, 1.6, 28, "#342828", a=0.90)
        c.rect("lit_night", wx, 136, 34, 1.6, "#342828", a=0.90)
    # Warm backlit espresso bar & pour-over gooseneck kettle!
    c.rect("mid_architecture", x0 + 8, 178, w0 - 16, gy - 178, "#241E1C")
    c.rect("lit_night", x0 + 10, 180, w0 - 38, gy - 202, "#FFD27A", a=0.78)
    c.rect("mid_architecture", x0 + 18, 198, 24, 13, "#B86E3E", rx=1.2)
    c.rect("lit_night", x0 + 18, 198, 24, 13, "#9A562E", a=0.88)
    c.rect("mid_architecture", x0 + 22, 193, 16, 5, "#DCD6CC")
    c.ellipse("mid_architecture", x0 + 62, 206, 5.2, 4.6, "#C89858")
    c.ellipse("lit_night", x0 + 62, 206, 5.2, 4.6, "#B48040", a=0.88)
    c.rect("mid_architecture", x0 + 10, 211, w0 - 38, gy - 211, "#5C3C26")
    c.rect("lit_night", x0 + 10, 211, w0 - 38, gy - 211, "#442B1C", a=0.90)
    for lp_x in (x0 + 30, x0 + 66):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189.5, 3.4, 3.4, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189.5, 11, "#FFE498", "#E89646", 0.34)
    c.rect("mid_architecture", x0 + 96, 180, 22, gy - 180, "#2C4C3C")
    c.rect("lit_night", x0 + 100, 186, 14, 22, "#FFE296", a=0.90)
    c.scalloped_awning("mid_architecture", x0 + 2, 165, w0 - 4, 15, 9, "#2E5C46", "#F4ECE0", "#182820")

    # Red-brick Rose City INDEPENDENT BOOKSHOP (x=136..244)
    bx, bw = 136.0, 108.0
    c.rect("mid_architecture", bx, 116, bw, gy - 116, grad=lin_grad(bx, 116, bx + bw, 116, "#B45640", "#82382A"))
    for bi in range(86):
        px = bx + 4 + ((bi * 31 + (bi // 7) * 13) % int(bw - 10))
        py = 124 + ((bi * 19 + (bi // 6) * 11) % 100)
        c.rect("mid_architecture", px, py, 4.8, 2.0, "#CC6E56" if bi % 3 == 0 else "#62241B", a=0.28)
    c.cornice_dentils("mid_architecture", bx, 110, bw, 7.6, "#E6DCCA", "#F6EFE4", "#4E241C")
    for wx in (bx + 16, bx + 62):
        c.arch_win("mid_architecture", wx, 128, 26, 30, "#2A2E3A")
        c.arch_win("lit_night", wx + 1.5, 129.5, 23, 27, "#FFDE92", a=0.80)
        c.rect("lit_night", wx + 12.2, 129.5, 1.4, 27, "#34282E", a=0.90)
    # Recessed bookstore window bursting w/ angled colored book spines + Edison pendants!
    c.rect("mid_architecture", bx + 8, 178, bw - 16, gy - 178, "#261E1C")
    c.rect("lit_night", bx + 10, 180, bw - 20, gy - 202, "#FFDC94", a=0.76)
    for si, col in enumerate(["#C84638", "#3B7AA0", "#E8B648", "#4A8054", "#8A4A7C", "#D66E3A", "#568E92", "#B84C5E"]):
        sx_b = bx + 14 + si * 9.5
        bh = 13 + (si % 3) * 3.0
        c.rect("mid_architecture", sx_b, 211 - bh, 6.2, bh, col)
        c.rect("lit_night", sx_b, 211 - bh, 6.2, bh, col, a=0.88)
    c.rect("mid_architecture", bx + 10, 211, bw - 20, gy - 211, "#5C3A26")
    c.rect("lit_night", bx + 10, 211, bw - 20, gy - 211, "#44281C", a=0.90)
    for lp_x in (bx + 34, bx + 72):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189.5, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189.5, 11, "#FFE498", "#E89646", 0.34)
    c.scalloped_awning("mid_architecture", bx + 2, 165, bw - 4, 15, 8, "#7C2D38", "#F4ECE0", "#221218")
    # Climbing Portland English ivy sprigs hugging the Roastery-Bookshop brick seam!
    for ii in range(12):
        iy = 118 + ii * 8.2
        ix = bx + (ii % 3) * 2.8 - 2.0
        c.ellipse("mid_architecture", ix, iy, 3.6, 2.4, "#3A643E" if ii % 2 else "#4E7E4C", a=0.90)


def _draw_right_food_carts_and_taproom(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Authentic Portland FOOD-CART POD under warm Edison festoon string lights (x=714..832)!
    # Overhead festoon wire cleanly spanning between St. Johns bank lamp & taproom gable
    c.cable_quad("near_street", 710, 146, 774, 158, 836, 142, 1.1, "#2A2224", steps=12, a=0.86)
    for i in range(7):
        t = (i + 0.5) / 7.0
        mt = 1.0 - t
        lx = mt * mt * 710 + 2 * mt * t * 774 + t * t * 836
        ly = mt * mt * 146 + 2 * mt * t * 158 + t * t * 142
        c.ellipse("near_street", lx, ly + 3.0, 2.2, 2.6, "#FFF2C4")
        c.ellipse("lit_night", lx, ly + 3.0, 2.6, 3.0, "#FFE694", a=0.95)
        c.glow_halo(lx, ly + 3.0, 9.0, "#FFD882", "#E89242", 0.30)

    # Grounded gravel-and-cedar Food-Cart Pod terrace pad (so carts NEVER float over water!)
    c.rect("mid_architecture", 706, 200, 134, gy - 200, grad=lin_grad(706, 200, 706, gy, "#8A8276", "#645E56"))
    c.rect("mid_architecture", 706, 198, 134, 3.0, "#B8B0A2")
    for gi in range(42):
        c.rect("mid_architecture", 710 + ((gi * 29) % 122), 204 + ((gi * 13) % 24), 2.4, 1.2, "#D2CABE" if gi % 2 else "#4A443E", a=0.45)
    # Cart 1: Mint-green & cream Taco / Noodle trailer + roof steam & striped awning!
    c.rect("mid_architecture", 716, 178, 54, 46, "#78BCA8", rx=4.0)
    c.rect("mid_architecture", 716, 178, 54, 12, "#F6F0E4", rx=3.0)
    c.rect("mid_architecture", 726, 172, 6.0, 6.5, "#6E767E")
    for sx_s, sy_s, sr, sa in [(729, 168, 3.6, 0.44), (733, 163, 4.4, 0.28)]:
        c.ellipse("mid_architecture", sx_s, sy_s, sr, sr * 0.65, "#F6F2EC", a=sa)
    c.rect("mid_architecture", 722, 194, 42, 16, "#2A2422")
    c.rect("lit_night", 724, 196, 38, 12, "#FFE092", a=0.88)
    c.scalloped_awning("mid_architecture", 720, 189, 46, 6.5, 6, "#D65E46", "#F8F2E6", "#22181A")
    c.rect("mid_architecture", 719, 210, 48, 3.0, "#8E623C")
    c.ellipse("mid_architecture", 730, 226, 6.2, 6.2, "#242830")
    c.ellipse("mid_architecture", 730, 226, 2.8, 2.8, "#C8C2B8")
    c.ellipse("mid_architecture", 756, 226, 6.2, 6.2, "#242830")
    c.ellipse("mid_architecture", 756, 226, 2.8, 2.8, "#C8C2B8")
    # Cart 2: Mustard-yellow Pie / Espresso trailer + striped awning!
    c.rect("mid_architecture", 776, 182, 52, 42, "#E4AE46", rx=3.5)
    c.rect("mid_architecture", 776, 182, 52, 10, "#FAF4E8", rx=2.5)
    c.rect("mid_architecture", 782, 196, 40, 14, "#2A2422")
    c.rect("lit_night", 784, 198, 36, 10, "#FFE296", a=0.88)
    c.scalloped_awning("mid_architecture", 780, 191, 44, 6.2, 5, "#2E6A58", "#F8F2E6", "#182820")
    c.rect("mid_architecture", 779, 210, 46, 3.0, "#7C5230")
    c.ellipse("mid_architecture", 790, 226, 6.0, 6.0, "#242830")
    c.ellipse("mid_architecture", 790, 226, 2.6, 2.6, "#C8C2B8")
    c.ellipse("mid_architecture", 814, 226, 6.0, 6.0, "#242830")
    c.ellipse("mid_architecture", 814, 226, 2.6, 2.6, "#C8C2B8")

    # Right Hero: Pacific Northwest Douglas-fir BREWERY TAPROOM (x=834..954)
    rx, rw = 834.0, 120.0
    c.rect("mid_architecture", rx, 118, rw, gy - 118, grad=lin_grad(rx, 118, rx + rw, 118, "#4A443C", "#302C26"))
    for py_s in range(124, 200, 6):
        c.rect("mid_architecture", rx, py_s, rw, 1.0, "#24201C", a=0.40)
    c.poly("mid_architecture", [(rx - 6, 120), (rx + 60, 84), (rx + rw + 6, 120)], "#3A2C24")
    c.rect("mid_architecture", rx + 18, 86, 10, 22, "#7C5E48")
    # River-stone wainscot plinth w/ coprime cobblestone flecks!
    c.rect("mid_architecture", rx, 204, rw, gy - 204, "#7C766E")
    for si in range(36):
        c.ellipse("mid_architecture", rx + 5 + ((si * 29) % 108), 208 + ((si * 11) % 18), 4.4, 2.6, "#969088" if si % 2 else "#5E5A54", a=0.65)
    # Hanging wooden barrel taproom blade sign (clean emblem, zero gibberish!)
    c.rect("mid_architecture", rx - 10, 152, 12, 2.0, "#282220")
    c.ellipse("mid_architecture", rx - 12, 160, 6.2, 7.6, "#8C5832")
    c.rect("mid_architecture", rx - 18, 157, 12, 1.3, "#2E2826")
    c.rect("mid_architecture", rx - 18, 162, 12, 1.3, "#2E2826")
    for wx in (rx + 18, rx + 68):
        c.rect("mid_architecture", wx, 134, 30, 32, "#24262E")
        c.rect("lit_night", wx + 1.5, 135.5, 27, 29, "#FFDC8E", a=0.82)
        c.rect("lit_night", wx + 14.2, 134, 1.6, 32, "#342826", a=0.90)
        c.rect("lit_night", wx, 150, 30, 1.6, "#342826", a=0.90)
    c.rect("mid_architecture", rx + 12, 180, rw - 24, 30, "#24201C")
    c.rect("lit_night", rx + 14, 182, rw - 28, 26, "#FFD47E", a=0.80)
    for mx in (rx + 42, rx + 76):
        c.rect("mid_architecture", mx, 180, 2.2, 30, "#42342C")
        c.rect("lit_night", mx, 180, 2.2, 30, "#2E241E", a=0.90)
    for lp_x in (rx + 28, rx + 58, rx + 90):
        c.ellipse("lit_night", lp_x, 189, 3.0, 3.0, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189, 10, "#FFE498", "#E89242", 0.30)


def _draw_riverwalk_roses_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid Tom McCall Waterfront granite promenade (580 flecks — zero uniform brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#BCB8AE", "#80807A"))
    for jx in range(42, int(PLACE_VB_W), 70):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#64625E", a=0.34)
    for jy in (gy + 18, gy + 42, gy + 66):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.28)
    for i in range(700):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 19) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#585A56" if i % 2 else "#788C64"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)

    # Low cast-iron riverfront railing across open Willamette gap (x=244..712)
    for rx in range(250, 710, 24):
        c.rect("near_street", rx - 0.9, gy - 15, 1.8, 16, "#2A3632")
    c.rect("near_street", 244, gy - 16, 470, 2.2, "#2A3632")

    # Iconic Portland wooden barrel planters bursting w/ crimson & blush ROSES!
    for px_o in (136, 244, 712, 834):
        c.poly("ground_surface", [(px_o - 7.5, gy + 1), (px_o + 7.5, gy + 1), (px_o + 6, gy + 12), (px_o - 6, gy + 12)], "#7C5234")
        c.rect("ground_surface", px_o - 7.5, gy + 3.5, 15, 1.3, "#362C28")
        c.rect("ground_surface", px_o - 7.0, gy + 8.5, 14, 1.3, "#362C28")
        c.ellipse("ground_surface", px_o, gy - 4.5, 9.2, 5.8, "#3B663E")
        for bi in range(4):
            c.ellipse("ground_surface", px_o - 5 + bi * 3.3, gy - 6.8 + (bi % 2) * 1.4, 2.6, 2.4, "#D6384E" if bi % 2 == 0 else "#F494A6")

    # Cedar park benches + spoked mint commuter bike + green double-globe lamps!
    for bx in (312, 578):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#54524C", a=0.28)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#7C5032")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#9A6640")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#684228")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#262832")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#262832")
    cx, cy = 418.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#BCB8AE")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#7C807E", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#4AA692")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#4AA692")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#4AA692")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)

    for lx in (282, 466, 688):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#243A32")
        c.rect("near_street", lx - 5.6, 160, 11.2, 2.0, "#243A32")
        for ox in (-5.0, 5.0):
            c.ellipse("near_street", lx + ox, 155.5, 3.6, 4.0, "#FFF4CE")
            c.ellipse("lit_night", lx + ox, 155.5, 4.2, 4.6, "#FFEAA8", a=0.95)
            c.glow_halo(lx + ox, 155.5, 14, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 8, 160), (lx + 8, 160), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)

    # Iconic evergreen Douglas firs flanking river + fiery autumn maple!
    for tx, h, w in [(248, 128, 22), (702, 122, 20)]:
        c.rect("near_street", tx - 2.6, gy - 24, 5.2, 26, "#4A342A")
        for ti in range(4):
            ty_b = gy - 20 - ti * 22
            tw_b = w - ti * 3.8
            c.poly("near_street", [(tx - tw_b, ty_b), (tx, ty_b - 34), (tx + tw_b, ty_b)], "#2A4A3A" if ti % 2 else "#385E46")
    c.botanical_tree(444, gy + 2, 92, 20, 17, "#642824", "#B63A32", "#DE663E", "#F49E52", "#44342E", "#6E5248", seed=37, bounce_glow=True)
    for li in range(88):
        ang = li * 2.39996
        base = 444 if li < 44 else 248
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.4),
            gy + 16 + math.sin(ang) * 10.0,
            2.2,
            1.3,
            "#C43A32" if li % 3 == 0 else "#DC8236" if li % 3 == 1 else "#E6B44C",
            a=0.82,
        )


def build_portland() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/portland",
        "Portland",
        "Mount Hood · St. Johns Bridge · Food Carts · Rose City Riverwalk",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_hood_and_bridge(c)
    _draw_willamette_and_kayak(c)
    _draw_left_roastery_and_bookshop(c)
    _draw_right_food_carts_and_taproom(c)
    _draw_riverwalk_roses_and_props(c)
    return c.to_scene_dict()
