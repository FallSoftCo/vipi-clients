"""#198 South Korea · Seoul · Gangnam — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x COEX Starfield Library, Teheran-ro & Modern Boulevard:
  - Electric violet-cyan-peach Seoul glass-canyon twilight sky with drifting
    cumulus clouds, crescent moon & Random(19802) starfield
  - Unmistakable upscale Gangnam landmarks:
      • Iconic sculptural glass STARFIELD LIBRARY (COEX) atrium pavilion center
        revealing towering golden backlit curved wooden bookshelf tiers!
      • Sweeping tapered glass Trade Tower & Teheran-ro steel-and-glass towers
      • Sculptural twin waving hand-like bronze plaza emblem ("Gangnam Style"
        nod — purely abstract golden monument silhouette, zero text!)
  - Sleek broad granite Teheran-ro boulevard:
      • Golden autumn Korean ginkgo trees, glowing architectural bollards,
        glass flagship cafés, diagonal crosswalk bars & wet neon reflections!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _starfield_atrium(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    # Sleek steel-and-glass COEX atrium pavilion revealing soaring golden bookshelves!
    c.rect("mid_landmark", x, top_y, w, gy - top_y, "#283244")
    c.rect("mid_landmark", x + 8, top_y + 10, w - 16, gy - top_y - 10, "#241D1B")
    c.rect("lit_night", x + 10, top_y + 12, w - 20, gy - top_y - 14, "#FFE09E", a=0.72)
    # Three towering luminous curved Starfield Library bookshelf amphitheater stacks!
    for stack_x in (x + 28, x + w * 0.5 - 24, x + w - 76):
        c.rect("mid_landmark", stack_x, top_y + 18, 48, gy - top_y - 18, "#4A3628")
        c.rect("lit_night", stack_x, top_y + 18, 48, gy - top_y - 18, "#3C2B20", a=0.58)
        for shelf_y in range(int(top_y + 24), int(gy - 8), 11):
            c.rect("mid_landmark", stack_x + 2, shelf_y, 44, 1.8, "#C89854")
            for bi in range(6):
                bcol = ["#B84A3C", "#427084", "#E2B24E", "#5A8258", "#8C5874", "#E8DCC8"][(bi + shelf_y) % 6]
                c.rect("mid_landmark", stack_x + 3 + bi * 7.0, shelf_y - 6.8, 4.8, 6.8, bcol, a=0.86)
    # Sleek sweeping steel glass-curtain diagonal diagrid outer frame preserved on lit_night!
    for mx in range(int(x + 12), int(x + w - 8), 36):
        c.rect("mid_landmark", mx, top_y + 10, 2.6, gy - top_y - 10, "#46566E")
        c.rect("lit_night", mx, top_y + 10, 2.4, gy - top_y - 10, "#38465C", a=0.80)
    # Cantilevered illuminated steel canopy roof
    c.rect("mid_landmark", x - 12, top_y - 6, w + 24, 8.0, "#3A4860")
    c.rect("mid_landmark", x - 14, top_y - 9, w + 28, 3.5, "#C8D6E6")
    for di in range(7):
        dx = x + 16 + di * ((w - 32) / 6.0)
        c.ellipse("lit_night", dx, top_y + 2.8, 2.8, 1.3, "#FFF8D8", a=0.92)
    c.glow_halo(x + w * 0.5, gy - 44, 86, "#FFE6A8", "#D8984C", 0.24)


def _gangnam_glass_tower(c: PlaceSceneCanvas, x: float, w: float, top_y: float, tint_a: str, tint_b: str) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, gy, tint_a, tint_b))
    c.rect("mid_architecture", x - 2, top_y - 4, w + 4, 4.5, "#323C4E")
    c.rect("mid_architecture", x + 8, top_y - 12, w - 16, 8.0, "#4A5A74")
    # Crisp glass spandrel bands & vertical curtain-wall mullions
    cols = 4
    cw = (w - 16) / cols
    for r_y in range(int(top_y + 12), int(gy - 48), 18):
        c.rect("mid_architecture", x + 2, r_y - 1.8, w - 4, 2.0, "#2E384A", a=0.82)
        for ci in range(cols):
            wx = x + 8 + ci * cw
            c.rect("mid_architecture", wx, r_y, cw - 3.0, 14.0, "#1E2A3C")
            if ((r_y + ci * 11 + int(x)) % 3) != 0:
                c.rect("lit_night", wx + 1.5, r_y + 1.5, cw - 6.0, 11.0, "#A8EAFA" if (ci + r_y) % 2 == 0 else "#FFE4A6", a=0.72)
            c.rect("mid_architecture", wx + cw * 0.5 - 2.0, r_y, 1.2, 14.0, "#3A4860")
            c.rect("lit_night", wx + cw * 0.5 - 2.0, r_y, 1.2, 14.0, "#303E52", a=0.82)
    # Sleek glowing cyan/gold architectural corner LED edge accent
    ex_l = x + (w - 5 if x < 480 else 2)
    c.rect("lit_night", ex_l, top_y + 8, 3.0, gy - top_y - 58, "#72F0FA" if x < 480 else "#FF9A82", a=0.86)
    # Double-height luxury flagship store base with cantilevered glass awning
    c.rect("mid_architecture", x + 6, gy - 46, w - 12, 46, "#201E26")
    c.rect("lit_night", x + 10, gy - 42, w - 20, 38, "#FCE2A2" if x < 480 else "#C8ECF8", a=0.66)
    c.rect("mid_architecture", x + 2, gy - 48, w - 4, 4.2, "#9AA8BE")
    for mi in range(4):
        mx = x + 14 + mi * ((w - 28) / 3.0)
        c.rect("mid_architecture", mx - 1.2, gy - 42, 2.4, 38, "#303642")
        c.rect("lit_night", mx - 1.2, gy - 42, 2.4, 38, "#282E38", a=0.84)


def _ginkgo_tree(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float) -> None:
    tx, ty = x + lean, gy - h
    c.rect("near_street", x - 11, gy - 3, 22, 3.5, "#5A5A66")
    c.path("near_street", f"M{x - 3.4},{gy}Q{x + lean * 0.4 - 1.8},{gy - h * 0.55},{tx - 1.5},{ty + 8}L{tx + 1.5},{ty + 8}Q{x + lean * 0.4 + 1.8},{gy - h * 0.55},{x + 3.4},{gy}Z", "#4D443C")
    for ox, oy, rx, ry, col in [
        (-16, 4, 15, 8.5, "#C89428"), (16, 4, 15, 8.5, "#B88424"),
        (-4, -12, 19, 9.5, "#E4B83A"), (8, -4, 16, 8.5, "#D8AA32"), (0, -22, 13, 7.5, "#F2CA4E"),
    ]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng_g = random.Random(int(x) * 29 + 19)
    for _ in range(42):
        c.ellipse("near_street", tx + rng_g.uniform(-30, 30), ty + rng_g.uniform(-26, 10), rng_g.uniform(1.8, 3.1), rng_g.uniform(1.1, 1.9), "#F6D86A" if rng_g.random() < 0.6 else "#C89020", a=0.86)


def _draw_sky_and_gangnam(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sleek modern Gangnam violet-cyan-peach dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#162048", "#E6988C", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#6E568E", "#FFE4CE", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF8E4", "#DF8EA0", 0.34, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F6DCE2", 0.26)
    c.cirrus_streak(760, 22, 190, 3.0, "#CCE4F4", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#46406E", "#A4789C", "#F8E0D4", a=0.38, seed=29)
    c.cumulus_bank(728, 48, 166, 13, "#3E3866", "#9A6E92", "#F4D8CC", a=0.38, seed=71)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19802)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Soaring Teheran-ro & tapered Trade Tower glass skyline behind COEX pavilion!
    atrium_top_y = 114
    for tx_t, tw_t, th_t in [(206, 38, 148), (248, 34, 122), (288, 36, 162), (332, 34, 132), (594, 34, 138), (634, 36, 158), (676, 34, 126), (714, 38, 144)]:
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t, th_t, "#3B4A66", a=0.94)
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t * 0.28, th_t, "#647A9A", a=0.45)
        if th_t >= 140:
            c.rect("mid_landmark", tx_t + tw_t * 0.5 - 0.9, gy - 16 - th_t, 1.8, 14, "#92A4C0")
            c.ellipse("lit_night", tx_t + tw_t * 0.5, gy - 17 - th_t, 1.5, 1.5, "#FF6E58", a=0.92)
        for wr in range(3, int(th_t // 9.5)):
            wy_w = gy - 2 - wr * 9.5
            if 344 <= tx_t + tw_t * 0.5 <= 616 and wy_w >= atrium_top_y - 10:
                continue
            for wc in range(3):
                if ((tx_t + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", tx_t + 3.5 + wc * ((tw_t - 7) / 3.0), wy_w, (tw_t - 12) / 3.0, 2.2, "#A8EAFA" if (wr + wc) % 2 else "#FFE29C", a=0.62)

    # Centerpiece: Glass COEX Starfield Library soaring golden bookshelves!
    _starfield_atrium(c, 348, 264, atrium_top_y)
    # Flanking luxury Teheran-ro curtain-wall glass towers & flagship cafés!
    _gangnam_glass_tower(c, 6, 188, 70, "#465872", "#28344A")
    _gangnam_glass_tower(c, 766, 188, 70, "#4A5A76", "#2A364C")
    # Golden autumn Korean ginkgo trees flanking COEX plaza
    _ginkgo_tree(c, 238, gy - 1, 102, 8)
    _ginkgo_tree(c, 306, gy - 1, 84, -6)
    _ginkgo_tree(c, 654, gy - 1, 86, 6)
    _ginkgo_tree(c, 722, gy - 1, 104, -8)
    # Sleek modern glowing bollards & boulevard lamps
    for bx_p in (276, 396, 480, 564, 684):
        c.rect("near_street", bx_p - 2.2, gy - 15, 4.4, 15, "#2C3240")
        c.rect("lit_night", bx_p - 1.6, gy - 13, 3.2, 2.6, "#FFE8A8", a=0.92)
        c.glow_halo(bx_p, gy - 11.5, 9, "#FFE69C", "#E89834", 0.24)
    # Glossy dark-granite Teheran-ro plaza & wet neon reflections!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#6E707E", "#444654"))
    for ry in (gy + 16, gy + 36, gy + 58, gy + 78):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#323442", a=0.52)
    for ci in range(13):
        cx_g = 40 + ci * 76
        c.poly("ground_surface", [(cx_g, gy), (cx_g + 1.4, gy), (cx_g + (cx_g - 480) * 0.14 + 1.4, 320), (cx_g + (cx_g - 480) * 0.14, 320)], "#323442", a=0.45)
    for rx_s, rw_s, col_s in [(184, 58, "#72F0FA"), (480, 88, "#FFE29C"), (776, 58, "#FF9A82")]:
        c.ellipse("ground_surface", rx_s, gy + 28, rw_s, 16, grad=rad_grad(rx_s, gy + 28, rw_s, col_s, "#444654", 0.25, 0.0))
    rng = random.Random(198)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFEAEF" if gi % 2 else "#262834", a=0.28)
    for _ in range(44):
        gx_l = rng.uniform(190, 340) if rng.random() < 0.5 else rng.uniform(620, 770)
        c.ellipse("ground_surface", gx_l, rng.uniform(gy + 3, gy + 40), 2.2, 1.2, "#EAB83C", a=0.78)


def build_gangnam() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "kr/seoul/gangnam",
        "Gangnam",
        "COEX Starfield Library · Teheran-ro · Ginkgo Plaza",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_gangnam(c)
    return c.to_scene_dict()
