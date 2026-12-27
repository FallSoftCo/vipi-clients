"""#212 Vietnam · Hanoi — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Hoàn Kiếm Lake, Thê Húc Bridge & Old Quarter:
  - Warm Indochine amber-rose-violet twilight sky w/ crescent moon, cirrus,
    drifting cumulus & Random(21202) starfield
  - Iconic HOÀN KIẾM LAKE emerald-jade waters:
      • Central grassy islet crowned with historic weathered ochre
        TURTLE TOWER (Tháp Rùa) with arched Gothic-Vietnamese openings
        & soft reflection shimmering in the lake
      • Sweeping arched vermilion-crimson THÊ HÚC BRIDGE ("Bridge of the
        Rising Sun") glowing warm coral-red along timber handrails & lanterns
  - Flanking Hanoi Old Quarter French-colonial mustard-yellow tube houses:
      • Warm ochre lime-plaster facades, terracotta barrel-tile pitched
        roofs, forest-green louvered French shutters & wrought-iron balconies
      • Glowing ground-floor cà phê & phở shopfronts, hanging silk lanterns
        & tiny iconic low blue/red sidewalk plastic café stools!
  - Graceful drooping lakeside weeping willows & weathered granite curbstone
    promenade sprinkled with yellow foliage
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_turtle_tower(c: PlaceSceneCanvas, cx: float, water_top: float) -> None:
    # Small mossy stone-edged green islet rising softly from emerald lake
    c.path("mid_landmark", f"M{cx - 46},{water_top + 6}Q{cx},{water_top - 8},{cx + 46},{water_top + 6}Z", "#2E6A44")
    c.path("mid_landmark", f"M{cx - 38},{water_top + 6}Q{cx},{water_top - 4},{cx + 38},{water_top + 6}Z", "#448A58", a=0.72)
    base_y = water_top - 1
    # 3-tiered aged ochre-stone Vietnamese Tháp Rùa (Turtle Tower)
    tiers = [(36, 20, 3), (26, 16, 3), (17, 13, 1)]
    cur_y = base_y
    for tw, th, arches in tiers:
        c.rect("mid_landmark", cx - tw * 0.5, cur_y - th, tw, th, grad=lin_grad(cx - tw * 0.5, cur_y - th, cx + tw * 0.5, cur_y, "#DFCC9F", "#9E8B64"))
        c.rect("mid_landmark", cx - tw * 0.5 - 2.5, cur_y - th - 2.2, tw + 5.0, 2.5, "#6E5E4A")
        for ai in range(arches):
            ax = cx if arches == 1 else cx - tw * 0.28 + ai * (tw * 0.28)
            c.rect("mid_landmark", ax - 2.4, cur_y - th + 6, 4.8, th - 6, "#2A2422")
            c.ellipse("mid_landmark", ax, cur_y - th + 6, 2.4, 2.2, "#2A2422")
            c.rect("lit_night", ax - 1.6, cur_y - th + 7, 3.2, th - 8, "#FFD884", a=0.68)
        cur_y -= th + 2.2
    # Curved pagoda hip roof cap
    c.poly("mid_landmark", [(cx - 12, cur_y + 1), (cx, cur_y - 9), (cx + 12, cur_y + 1)], "#6B4E38")
    c.ellipse("mid_landmark", cx, cur_y - 9.5, 2.0, 2.4, "#DFC27A")
    # Soft warm tower glow reflected across Hoàn Kiếm water
    c.glow_halo(cx, base_y - 24, 34, "#FFE498", "#2B6B56", 0.24)
    c.ellipse("mid_water", cx, water_top + 18, 22, 10, grad=rad_grad(cx, water_top + 18, 22, "#FFE2A2", "#1B524C", 0.30, 0.0))


def _draw_the_huc_bridge(c: PlaceSceneCanvas, x0: float, x1: float, water_top: float) -> None:
    span = x1 - x0
    mx = (x0 + x1) * 0.5
    arch_y = water_top - 16
    # Dark timber pilings anchored into emerald lake
    for frac in (0.14, 0.36, 0.64, 0.86):
        px = x0 + span * frac
        c.rect("mid_landmark", px - 2.2, water_top - 7, 4.4, 15, "#5A1F1C")
    # Signature glowing vermilion-crimson curved Thê Húc Bridge deck & handrails!
    c.path(
        "mid_landmark",
        f"M{x0},{water_top + 1}Q{mx},{arch_y},{x1},{water_top + 1}L{x1},{water_top - 4.5}Q{mx},{arch_y - 5.5},{x0},{water_top - 4.5}Z",
        "#C8342A",
    )
    c.path(
        "mid_landmark",
        f"M{x0},{water_top - 10}Q{mx},{arch_y - 11},{x1},{water_top - 10}L{x1},{water_top - 12.2}Q{mx},{arch_y - 13.2},{x0},{water_top - 12.2}Z",
        "#E04A3A",
    )
    for bi in range(13):
        t = (bi + 0.5) / 13.0
        px = x0 + t * span
        py_bot = (1 - t) ** 2 * (water_top - 4) + 2 * (1 - t) * t * (arch_y - 5) + t ** 2 * (water_top - 4)
        c.rect("mid_landmark", px - 0.9, py_bot - 6.8, 1.8, 7.2, "#9E241E")
        if bi % 3 == 0:
            c.ellipse("lit_night", px, py_bot - 8.5, 2.4, 2.4, "#FFF4BC", a=0.92)
            c.glow_halo(px, py_bot - 8.5, 9, "#FFDA80", "#E24A34", 0.30)
    # Soft coral-crimson bridge reflection rippling on Hoàn Kiếm Lake
    c.path("mid_water", f"M{x0 + 8},{water_top + 8}Q{mx},{water_top + 22},{x1 - 8},{water_top + 8}L{x1 - 12},{water_top + 13}Q{mx},{water_top + 26},{x0 + 12},{water_top + 13}Z", "#C84A3A", a=0.34)


def _draw_tube_house(c: PlaceSceneCanvas, x: float, w: float, top_y: float, wall_top: str, wall_bot: str, is_left: bool) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y + 12, w, gy - top_y - 12, grad=lin_grad(x, top_y + 12, x, gy, wall_top, wall_bot))
    # Subtle weathered colonial stucco washes & horizontal cornice belts
    for ry in range(int(top_y + 20), int(gy - 48), 9):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.85, "#8E6F36", a=0.20)
    # Pitched terracotta barrel-tile roof & molded gable parapet
    c.poly("mid_architecture", [(x - 6, top_y + 14), (x + 14, top_y - 6), (x + w - 14, top_y - 6), (x + w + 6, top_y + 14)], "#9A432E")
    for tx_r in range(int(x + 8), int(x + w - 6), 8):
        c.rect("mid_architecture", tx_r, top_y - 4, 1.2, 16, "#5E261A", a=0.38)
    c.rect("mid_architecture", x - 2, top_y + 12, w + 4, 4.5, "#C9A55A")
    # Upper French-colonial arched windows with emerald louvered shutters!
    for ci in range(3):
        wx = x + 16 + ci * ((w - 32 - 28) / 2.0)
        wy = top_y + 28
        c.path("mid_architecture", f"M{wx - 2},{wy + 6}C{wx - 2},{wy - 6},{wx + 30},{wy - 6},{wx + 30},{wy + 6}Z", "#F5ECD8")
        c.rect("mid_architecture", wx - 6.5, wy + 4, 6.5, 28, "#2C6B4E")
        c.rect("mid_architecture", wx + 28, wy + 4, 6.5, 28, "#2C6B4E")
        for lv in range(6):
            c.rect("mid_architecture", wx - 5.5, wy + 7 + lv * 4.0, 4.5, 0.9, "#1A4230", a=0.55)
            c.rect("mid_architecture", wx + 29, wy + 7 + lv * 4.0, 4.5, 0.9, "#1A4230", a=0.55)
        c.rect("mid_architecture", wx, wy + 4, 28, 28, "#26201C")
        c.rect("lit_night", wx + 2, wy + 6, 24, 24, "#FFE09A" if (ci + int(x)) % 2 == 0 else "#FFCC74", a=0.78)
        c.rect("mid_architecture", wx + 13.3, wy + 4, 1.4, 28, "#4A3222")
        c.rect("lit_night", wx + 13.3, wy + 4, 1.4, 28, "#38241A", a=0.82)
        c.rect("mid_architecture", wx - 4, wy + 31.5, 36, 2.8, "#F0E6CE")
        # Colonial window flower box & marigold/bougainvillea blooms
        for mf in range(4):
            c.ellipse("mid_architecture", wx + 4 + mf * 6.5, wy + 30.8, 2.1, 1.7, "#D85874" if mf % 2 == 0 else "#3D7E4E")
    # Painted Old Quarter hanging café blade sign (crisp Day & Night!)
    bsx_h = x + (w - 4 if is_left else -11)
    c.rect("mid_architecture", bsx_h, top_y + 28, 15, 26, "#2A2220")
    c.rect("mid_architecture", bsx_h + 2, top_y + 30, 11, 22, "#F6E7C8")
    c.ellipse("mid_architecture", bsx_h + 7.5, top_y + 41, 3.2, 3.2, "#B8352B" if is_left else "#2B6E52")
    c.rect("lit_night", bsx_h + 2, top_y + 30, 11, 22, "#FFE6A8", a=0.84)
    c.ellipse("lit_night", bsx_h + 7.5, top_y + 41, 3.2, 3.2, "#B8352B" if is_left else "#2B6E52", a=0.90)
    # Decorative wrought-iron French balcony rail across upper waist
    c.rect("mid_architecture", x + 8, top_y + 72, w - 16, 1.8, "#2A2426")
    c.rect("mid_architecture", x + 8, top_y + 62, w - 16, 1.4, "#2A2426")
    for rx_i in range(int(x + 12), int(x + w - 10), 9):
        c.rect("mid_architecture", rx_i, top_y + 62, 1.1, 10.5, "#2A2426")
    # Ground-floor Old Quarter cà phê & phở shophouse opening
    c.rect("mid_architecture", x + 12, gy - 46, w - 24, 46, "#241B19")
    c.rect("lit_night", x + 16, gy - 42, w - 32, 38, "#F8C872", a=0.70)
    for pi_l in (x + w * 0.28, x + w * 0.50, x + w * 0.72):
        c.rect("lit_night", pi_l - 0.5, gy - 42, 1.0, 9.0, "#3E261E", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 32, 2.6, 2.2, "#FFF6D4", a=0.92)
    c.rect("mid_architecture", x + 8, gy - 40, w - 16, 3.0, "#241816", a=0.30)
    c.scalloped_awning("mid_architecture", x + 6, gy - 48, w - 12, 8.2, 6, "#B63228" if is_left else "#2B6E52", "#FAF2DE", "#241816")
    # Iconic hanging Hanoi Hoi An-style silk lanterns!
    for lx_l, lcol in [(x + 28, "#D83C34"), (x + w * 0.5, "#F2B63E"), (x + w - 28, "#2E8A7C")]:
        c.ellipse("mid_architecture", lx_l, gy - 26, 4.4, 5.2, lcol)
        c.ellipse("lit_night", lx_l, gy - 26, 3.8, 4.4, "#FFE498", a=0.80)
        c.glow_halo(lx_l, gy - 26, 11, "#FFE28C", lcol, 0.26)
    # Charming tiny blue & red Hanoi sidewalk plastic café stools + low tin table!
    tx_s = x + (w - 50 if is_left else 44)
    c.rect("near_street", tx_s - 8, gy - 10, 16, 2.0, "#C8CFD6")
    c.rect("near_street", tx_s - 6.5, gy - 8, 1.4, 8, "#4A4E52")
    c.rect("near_street", tx_s + 5.1, gy - 8, 1.4, 8, "#4A4E52")
    c.rect("near_street", tx_s - 2.0, gy - 12.6, 3.8, 2.6, "#FAF2E4")
    for so, scol in [(-14, "#2B6CB0"), (14, "#C93B36")]:
        c.rect("near_street", tx_s + so - 3.6, gy - 6.6, 7.2, 1.8, scol)
        c.rect("near_street", tx_s + so - 2.6, gy - 4.8, 1.3, 4.8, scol)
        c.rect("near_street", tx_s + so + 1.3, gy - 4.8, 1.3, 4.8, scol)
    # Potted terracotta fern urn & parked vintage Hanoi bicycle
    ux_h = x + (16 if is_left else w - 18)
    c.rect("near_street", ux_h - 4.8, gy - 8.5, 9.6, 8.5, "#B0563A")
    c.ellipse("near_street", ux_h, gy - 12.6, 7.2, 4.8, "#2F6C42")
    for fl_h in (-2.5, 0.5, 3.0):
        c.ellipse("near_street", ux_h + fl_h, gy - 14.0, 2.0, 1.8, "#E25C8E")
    cbx = x + (48 if is_left else w - 58)
    for woff in (-6.5, 6.5):
        c.ellipse("near_street", cbx + woff, gy - 5.2, 5.2, 5.2, "#2A2426")
        c.ellipse("near_street", cbx + woff, gy - 5.2, 3.8, 3.8, "#9E948A", a=0.72)
    c.poly("near_street", [(cbx - 6.5, gy - 5.2), (cbx - 1.5, gy - 10.5), (cbx + 4.5, gy - 10.5), (cbx - 1.0, gy - 5.2)], "#2E7866" if is_left else "#D47244")


def _draw_weeping_willow(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    c.path("near_street", f"M{x - 3.8},{gy}Q{x + lean * 0.4 - 2},{gy - h * 0.55},{tx - 1.5},{ty + 8}L{tx + 1.5},{ty + 8}Q{x + lean * 0.4 + 2},{gy - h * 0.55},{x + 3.8},{gy}Z", "#524136")
    for ox, oy, rx, ry, col in [(-16, 2, 15, 7.8, "#285C42"), (16, 2, 15, 7.8, "#34724E"), (0, -10, 20, 9.0, "#468959")]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng = random.Random(seed)
    # Soft dappled leaf clusters crowning the weeping willow before hanging fronds
    for _ in range(38):
        c.ellipse("near_street", tx + rng.uniform(-24, 24), ty + rng.uniform(-16, 6), rng.uniform(2.0, 3.6), rng.uniform(1.2, 2.2), "#62A66A" if rng.random() < 0.55 else "#26583E", a=0.86)
    # Iconic graceful hanging weeping-willow green frond curtains!
    for wi in range(14):
        wx = tx - 26 + wi * 4.0 + rng.uniform(-1, 1)
        wlen = rng.uniform(24, 48)
        c.path(
            "near_street",
            f"M{_r(wx)},{_r(ty - 4)}Q{_r(wx + rng.uniform(-3, 3))},{_r(ty + wlen * 0.5)},{_r(wx + rng.uniform(-2, 2))},{_r(ty + wlen)}"
            f"L{_r(wx + 1.5 + rng.uniform(-2, 2))},{_r(ty + wlen)}Q{_r(wx + 1.6 + rng.uniform(-3, 3))},{_r(ty + wlen * 0.5)},{_r(wx + 1.5)},{_r(ty - 4)}Z",
            "#3F8456" if wi % 2 == 0 else "#62A66A",
            a=0.80,
        )


def _draw_sky_and_hanoi(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 38
    # Warm Indochine amber-rose-violet twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#1B2858", "#F3A87E", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, water_top - 38, grad=lin_grad(0, 42, 0, water_top + 6, "#886490", "#FFE6C4", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 158, 158, grad=rad_grad(480, 120, 158, "#FFF6DE", "#EC8A6A", 0.36, 0.0))
    c.cirrus_streak(186, 22, 208, 2.8, "#FCE2D0", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E0D6EE", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#423B6C", "#B27694", "#FFE6C6", a=0.36, seed=212)
    c.cumulus_bank(748, 46, 156, 12, "#3C3564", "#A86C8E", "#FADDC2", a=0.36, seed=94)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21202)
    for i in range(60):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Distant leafy Hoàn Kiếm Lake far-bank trees & soft misty rooftops
    c.path("far_horizon", f"M180,{water_top + 2}Q290,{water_top - 32},410,{water_top - 22}Q520,{water_top - 36},640,{water_top - 24}Q730,{water_top - 34},780,{water_top + 2}Z", "#2B5644")
    rng_t = random.Random(21255)
    for ti in range(44):
        tx_f = 192 + ti * 13.4 + rng_t.uniform(-3, 3)
        c.ellipse("far_horizon", tx_f, water_top - rng_t.uniform(4, 22), rng_t.uniform(7, 12), rng_t.uniform(4.5, 7.5), "#204436" if ti % 2 else "#386F50", a=0.84)

    # Shimmering emerald-jade Hoàn Kiếm Lake waters!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 42, grad=lin_grad(0, water_top, 0, gy + 2, "#19524C", "#2B7A6C"))
    rng_w = random.Random(21299)
    for _ in range(30):
        wx_g = rng_w.uniform(180, 780)
        wy_g = water_top + rng_w.uniform(3, 33)
        c.wave_glint("mid_water", wx_g, wy_g, rng_w.uniform(18, 46), 1.3, "#FFE6A8" if abs(wx_g - 480) < 120 else "#98E0CE", 0.36)

    # Centerpiece Turtle Tower (Tháp Rùa) + sweeping vermilion Thê Húc Bridge!
    _draw_turtle_tower(c, 368.0, water_top)
    _draw_the_huc_bridge(c, 476.0, 668.0, water_top + 8.0)

    # Flanking mustard-yellow & marigold Hanoi Old Quarter tube houses!
    _draw_tube_house(c, 8, 194, 86, "#E4BE5E", "#BC943E", True)
    _draw_tube_house(c, 758, 194, 86, "#D89A58", "#B2763A", False)

    # Graceful drooping lakeside weeping willows & colonial lakefront railing!
    _draw_weeping_willow(c, 226, gy, 92, 12, 21211)
    _draw_weeping_willow(c, 734, gy, 94, -12, 21212)
    c.rect("near_street", 202, gy - 14, 556, 2.0, "#384644")
    for rx_p in range(218, 754, 28):
        c.rect("near_street", rx_p, gy - 14, 2.0, 14, "#2B3836")
    for lx_p in (296, 442, 594, 694):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#263230")
        c.rect("near_street", lx_p - 1.5, gy - 40, 3.0, 36, "#2E3D3A")
        c.ellipse("lit_night", lx_p, gy - 42, 4.0, 4.0, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 42, 14, "#FFE69C", "#E89834", 0.32)

    # Weathered granite lakeside curbstone promenade!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E968A", "#6E665E"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 6.5, "#B8B0A0", a=0.92)
    for ry in (gy + 22, gy + 42, gy + 64):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#4A443E", a=0.38)
    for sx_p in range(0, int(PLACE_VB_W), 62):
        c.rect("ground_surface", sx_p, gy + 6.5, 1.0, 81.5, "#4A443E", a=0.24)
    rng = random.Random(212)
    for gi in range(790):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 8, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6EFE2" if gi % 2 else "#3A342E", a=0.24)
    for _ in range(44):
        c.ellipse("ground_surface", rng.uniform(28, 932), rng.uniform(gy + 6, gy + 54), 2.0, 1.2, "#E8BA44" if rng.random() < 0.65 else "#528E58", a=0.78)
    for lx_p in (106, 296, 442, 594, 694, 854):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE096", "#6E665E", 0.24, 0.0))


def build_hanoi() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "vn/hanoi",
        "Hanoi",
        "Hoàn Kiếm Lake · Turtle Tower · Thê Húc Bridge · Old Quarter",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_hanoi(c)
    return c.to_scene_dict()
