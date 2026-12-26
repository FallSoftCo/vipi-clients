"""#190 Japan · Tokyo · Shibuya · Daikanyama — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Daikanyama T-Site, Leafy Terrace & Design Boutiques:
  - Soft golden-sage-apricot Tokyo twilight sky with drifting cumulus clouds,
    crescent moon & Random(19002) starfield
  - Iconic central architectural centerpiece: Kengo Kuma / Klein Dytham-inspired
    DAIKANYAMA T-SITE white interlocking "T" lattice bookstore pavilion glowing
    warmly with double-height bookshelves behind floor-to-ceiling glass!
  - Intimate leafy hillside elegance: Sculpted Tokyo zelkova & autumn gingko
    trees shading minimalist cedar-and-concrete design boutiques, specialty
    coffee terrace tables, low timber planters, parked cargo bike & clean
    travertine-and-timber courtyard boardwalk!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _t_site_pavilion(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    # Iconic bright-ivory interlocking "T"-motif screen facade!
    c.rect("mid_landmark", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#F2EFE8", "#D6D0C6"))
    # Deep recessed warm oak-and-glass interior bookshop glow
    c.rect("mid_landmark", x + 10, top_y + 10, w - 20, gy - top_y - 10, "#2E241E")
    c.rect("lit_night", x + 14, top_y + 14, w - 28, gy - top_y - 18, "#FFD892", a=0.68)
    # Multi-tier wooden bookshelf rows visible inside warm glass
    for sy_b in range(int(top_y + 24), int(gy - 16), 16):
        c.rect("mid_landmark", x + 16, sy_b, w - 32, 2.2, "#5E4432", a=0.72)
        c.rect("lit_night", x + 16, sy_b, w - 32, 2.0, "#503828", a=0.78)
        for bi in range(int((w - 40) // 9)):
            bx = x + 18 + bi * 9.0
            bcol = ["#B84C3C", "#427084", "#D8A444", "#5A7A56", "#885874"][(bi + sy_b) % 5]
            c.rect("mid_landmark", bx, sy_b - 9.0, 5.5, 9.0, bcol, a=0.80)
    # Signature white woven interlocking T-lattice outer sunscreen screen (crisp BOTH day & night!)
    for tx_l in range(int(x + 8), int(x + w - 12), 24):
        for ty_l in range(int(top_y + 12), int(gy - 46), 24):
            c.rect("mid_landmark", tx_l, ty_l, 16, 3.8, "#F8F6F0")
            c.rect("mid_landmark", tx_l + 6.1, ty_l, 3.8, 16, "#F8F6F0")
            c.rect("lit_night", tx_l, ty_l, 16, 3.8, "#EFEAE0", a=0.90)
            c.rect("lit_night", tx_l + 6.1, ty_l, 3.8, 16, "#EFEAE0", a=0.90)
    # Recessed lower sliding glass entry doors & subtle interior desk lamps
    for dx_e in (x + w * 0.5 - 32, x + w * 0.5 + 4):
        c.rect("mid_landmark", dx_e, gy - 32, 28, 28, "#4A3A30", a=0.55)
        c.rect("lit_night", dx_e + 12, gy - 32, 1.8, 28, "#3C2E26", a=0.80)
    # Sleek overhanging flat timber-soffit roof canopy & recessed downlights
    c.rect("mid_landmark", x - 12, top_y - 6, w + 24, 7.5, "#6E5642")
    c.rect("mid_landmark", x - 14, top_y - 9, w + 28, 3.5, "#EAE6DE")
    for di in range(6):
        dx = x + 18 + di * ((w - 36) / 5.0)
        c.ellipse("lit_night", dx, top_y + 2.2, 2.6, 1.3, "#FFF6D2", a=0.90)
    # Warm ground-level terrace steps, low courtyard planters & cedar reading bench
    c.rect("mid_landmark", x - 4, gy - 4, w + 8, 4.0, "#B8B0A4")
    for px_p in (x + 12, x + w - 42):
        c.rect("near_street", px_p, gy - 11, 30, 11, "#7E644B")
        c.ellipse("near_street", px_p + 15, gy - 13, 14, 5.0, "#38683E")
        for ox_p in (-7, 0, 7):
            c.ellipse("near_street", px_p + 15 + ox_p, gy - 15, 4.2, 3.2, "#54884E")
    c.rect("near_street", x + 132, gy - 12, 68, 3.0, "#9E744E")
    c.rect("near_street", x + 140, gy - 9, 3.0, 9.0, "#3A3634")
    c.rect("near_street", x + 190, gy - 9, 3.0, 9.0, "#3A3634")
    c.glow_halo(x + w * 0.5, gy - 40, 88, "#FFE6A8", "#D8984C", 0.22)


def _daikanyama_boutique(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    wa, wb = ("#EAE4DA", "#C8C0B4") if is_left else ("#D4C8BA", "#AFA294")
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wa, wb))
    # Architectural board-formed concrete panel seams & tie holes
    for r_y in range(int(top_y + 18), int(gy - 48), 22):
        c.rect("mid_architecture", x + 2, r_y, w - 4, 1.0, "#8E867C", a=0.35)
        for tx_h in range(int(x + 16), int(x + w - 12), 28):
            c.ellipse("mid_architecture", tx_h, r_y + 6, 1.2, 1.2, "#7C746C", a=0.38)
    c.rect("mid_architecture", x - 3, top_y - 4, w + 6, 4.5, "#6E6862")
    # Upper gallery windows with cedar privacy louvers
    for ci in range(3):
        wx = x + 16 + ci * ((w - 32 - 34) / 2.0)
        wy = top_y + 16
        c.rect("mid_architecture", wx, wy, 34, 24, "#2A2422")
        c.rect("lit_night", wx + 2, wy + 2, 30, 20, "#FFE4A6", a=0.72)
        for lv in range(4):
            c.rect("mid_architecture", wx + 2, wy + 4 + lv * 5.2, 30, 1.2, "#78583E", a=0.70)
            c.rect("lit_night", wx + 2, wy + 4 + lv * 5.2, 30, 1.2, "#5E442E", a=0.72)
    # Double-height minimalist café / boutique storefront with vertical cedar slat fins
    c.rect("mid_architecture", x + 10, gy - 46, w - 20, 46, "#24201E")
    c.rect("lit_night", x + 14, gy - 42, w - 28, 38, "#F8D292", a=0.64)
    # Warm minimalist interior counter & display shelves
    c.rect("mid_architecture", x + 22, gy - 14, w - 44, 10, "#5E4634")
    for sh_i in range(3):
        c.rect("mid_architecture", x + 26 + sh_i * 48, gy - 32, 32, 2.0, "#6E523C")
    for cf_x in range(int(x + 12), int(x + 34), 5):
        c.rect("mid_architecture", cf_x, gy - 46, 2.2, 46, "#7C5A40")
    c.rect("mid_architecture", x + 4, gy - 49, w - 8, 4.5, "#785842")
    # Minimalist wooden signboard plaque right above soffit
    c.rect("mid_architecture", x + 16, gy - 58, 52, 7.0, "#2E2824")
    c.rect("mid_architecture", x + 22, gy - 55.5, 40, 2.0, "#F2EAE0", a=0.80)
    # Potted olive tree framing boutique doorway
    ox_t = x + (w - 16 if is_left else 16)
    c.rect("near_street", ox_t - 5.5, gy - 10, 11.0, 10, "#B46444")
    c.rect("near_street", ox_t - 1.2, gy - 28, 2.4, 18, "#5A4434")
    c.ellipse("near_street", ox_t, gy - 30, 8.5, 6.8, "#52704C")
    c.ellipse("near_street", ox_t - 2.5, gy - 32, 4.2, 3.2, "#749468", a=0.82)
    for mi in (x + w * 0.35, x + w * 0.65):
        c.rect("mid_architecture", mi - 1.2, gy - 42, 2.4, 38, "#3C322C")
        c.rect("lit_night", mi - 1.2, gy - 42, 2.4, 38, "#302822", a=0.84)
    # Pendant globes inside boutique
    for px_p in (x + w * 0.25, x + w * 0.50, x + w * 0.75):
        c.rect("mid_architecture", px_p - 0.6, gy - 42, 1.2, 9.0, "#2A2420")
        c.ellipse("lit_night", px_p, gy - 32, 3.0, 2.4, "#FFF6D2", a=0.94)
    # Cozy outdoor terrace bistro table & chairs
    tx_b = x + (w - 42 if is_left else 42)
    c.rect("near_street", tx_b - 10, gy - 14, 20, 2.2, "#A87C52")
    c.rect("near_street", tx_b - 1.2, gy - 12, 2.4, 12, "#322E2C")
    for dx_c in (-14, 14):
        c.rect("near_street", tx_b + dx_c - 4.0, gy - 9, 8.0, 2.0, "#7E5C40")
        c.rect("near_street", tx_b + dx_c - 3.5, gy - 9, 1.6, 9.0, "#322E2C")
        c.rect("near_street", tx_b + dx_c + 2.0, gy - 9, 1.6, 9.0, "#322E2C")
    # Tiny glowing glass candle on terrace table
    c.ellipse("lit_night", tx_b, gy - 16, 1.8, 2.2, "#FFF4C2", a=0.95)


def _zelkova_tree(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, autumn: bool) -> None:
    tx, ty = x + lean, gy - h
    c.rect("near_street", x - 16, gy - 5, 32, 5.0, "#8E867C")
    c.rect("near_street", x - 14, gy - 7, 28, 2.4, "#3A683E")
    c.path("near_street", f"M{x - 3.6},{gy - 4}Q{x + lean * 0.4 - 1.8},{gy - h * 0.52},{tx - 1.6},{ty + 10}L{tx + 1.6},{ty + 10}Q{x + lean * 0.4 + 1.8},{gy - h * 0.52},{x + 3.6},{gy - 4}Z", "#52443A")
    c.path("near_street", f"M{tx},{ty + 24}Q{tx - 16},{ty + 8},{tx - 24},{ty + 2}L{tx - 22},{ty - 1}Q{tx - 14},{ty + 5},{tx},{ty + 19}Z", "#52443A")
    c.path("near_street", f"M{tx},{ty + 20}Q{tx + 16},{ty + 6},{tx + 24},{ty}L{tx + 26},{ty + 3}Q{tx + 18},{ty + 9},{tx},{ty + 24}Z", "#52443A")
    cols = ["#C8842E", "#B67228", "#E4AC3E", "#D69C34", "#F2C452"] if autumn else ["#38663C", "#2C5632", "#4E8248", "#427440", "#689B56"]
    specs = [(-22, 2, 18, 9, cols[0]), (22, 2, 17, 8.5, cols[1]), (-6, -14, 22, 10, cols[2]), (10, -6, 18, 9, cols[3]), (0, -24, 15, 8, cols[4])]
    for ox, oy, rx, ry, col in specs:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng_l = random.Random(int(x) * 23 + 7)
    for _ in range(44):
        c.ellipse("near_street", tx + rng_l.uniform(-34, 34), ty + rng_l.uniform(-30, 10), rng_l.uniform(1.8, 3.3), rng_l.uniform(1.1, 2.0), cols[4] if rng_l.random() < 0.6 else cols[1], a=0.86)


def _draw_sky_and_daikanyama(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Calm golden-sage-apricot Tokyo hillside twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1E2D52", "#F2AE7E", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#7C7488", "#FFE8C6", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 122, 146, 146, grad=rad_grad(480, 122, 146, "#FFF8E4", "#EAA072", 0.34, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8E0CC", 0.26)
    c.cirrus_streak(760, 22, 190, 3.0, "#D8DFEC", 0.24)
    c.cumulus_bank(240, 52, 162, 13, "#4C4866", "#AA8294", "#FCE6C8", a=0.38, seed=17)
    c.cumulus_bank(728, 48, 166, 13, "#44405E", "#A0788A", "#F8DEC0", a=0.38, seed=61)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19002)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Distant quiet Shibuya/Meguro low leafy ridge & soft rooftops
    c.path("far_horizon", "M0,224L0,156Q180,144,360,156T720,152T960,158L960,224Z", "#56625A", a=0.86)
    for tx_d, tw_d, th_d in [(216, 28, 62), (252, 34, 48), (674, 30, 56), (710, 32, 66)]:
        c.rect("far_horizon", tx_d, gy - 4 - th_d, tw_d, th_d, "#62606C", a=0.92)
        c.rect("far_horizon", tx_d - 2, gy - 7 - th_d, tw_d + 4, 3.0, "#464450")
        for wr in range(3):
            c.rect("far_horizon", tx_d + 5, gy - 20 - wr * 14, tw_d - 10, 5.2, "#3C3A46")
            c.rect("lit_night", tx_d + 6, gy - 19 - wr * 14, tw_d - 12, 3.4, "#FFE0A0", a=0.62)
    # Soft garden greenery tucked beneath distant Daikanyama ridge
    for gx_h in (202, 240, 294, 666, 704, 750):
        c.ellipse("far_horizon", gx_h, gy - 14, 18, 12, "#3A5842", a=1.0)

    # Centerpiece: Daikanyama T-Site interlocking white lattice bookstore pavilion!
    _t_site_pavilion(c, 314, 332, 112)
    # Flanking board-formed concrete & cedar Daikanyama design boutiques!
    _daikanyama_boutique(c, 6, 184, 118, True)
    _daikanyama_boutique(c, 770, 184, 118, False)

    # Leafy architectural zelkova & golden ginkgo trees framing T-Site courtyard
    _zelkova_tree(c, 224, gy - 1, 108, 10, False)
    _zelkova_tree(c, 276, gy - 1, 86, -4, True)
    _zelkova_tree(c, 684, gy - 1, 88, 6, True)
    _zelkova_tree(c, 736, gy - 1, 110, -10, False)

    # Warm minimalist cedar garden bollards along courtyard path
    for bx_p in (250, 348, 480, 612, 710):
        c.rect("near_street", bx_p - 2.4, gy - 16, 4.8, 16, "#5C4634")
        c.rect("lit_night", bx_p - 1.8, gy - 14, 3.6, 2.8, "#FFE6A0", a=0.92)
        c.glow_halo(bx_p, gy - 12.5, 11, "#FFE6A0", "#E89834", 0.28)
    # Parked minimalist white cargo bicycle near T-Site
    bx_c = 636
    for wx_b in (bx_c, bx_c + 24):
        c.ellipse("near_street", wx_b, gy - 7.0, 6.8, 6.8, "#282628")
        c.ellipse("near_street", wx_b, gy - 7.0, 4.8, 4.8, "#D4CEC4", a=0.32)
    c.poly("near_street", [(bx_c, gy - 7.0), (bx_c + 10, gy - 16), (bx_c + 20, gy - 16), (bx_c + 24, gy - 7.0), (bx_c + 22, gy - 7.0), (bx_c + 18, gy - 14.5), (bx_c + 11, gy - 14.5), (bx_c + 2, gy - 7.0)], "#E8E2D8")
    c.rect("near_street", bx_c + 20, gy - 19, 8.0, 5.5, "#8E6842")

    # Warm travertine stone & cedar boardwalk Daikanyama courtyard ground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B8AE9E", "#8A8072"))
    # Central warm oak timber deck apron framing T-Site entrance
    c.rect("ground_surface", 268, gy, 424, 16, "#9C7854", a=0.82)
    for tx_w in range(274, 690, 14):
        c.rect("ground_surface", tx_w, gy, 1.2, 16, "#6E5238", a=0.50)
    for ry in (gy + 16, gy + 36, gy + 58, gy + 78):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#6E6658", a=0.45)
    for ci in range(13):
        cx_g = 40 + ci * 76
        c.poly("ground_surface", [(cx_g, gy + 16), (cx_g + 1.4, gy + 16), (cx_g + (cx_g - 480) * 0.14 + 1.4, 320), (cx_g + (cx_g - 480) * 0.14, 320)], "#6E6658", a=0.38)
    rng = random.Random(190)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6F0E6" if gi % 2 else "#5A5248", a=0.28)
    for _ in range(42):
        lx_l = rng.uniform(190, 320) if rng.random() < 0.5 else rng.uniform(640, 770)
        c.ellipse("ground_surface", lx_l, rng.uniform(gy + 3, gy + 40), 2.2, 1.2, "#E4AC3E" if rng.random() < 0.6 else "#588248", a=0.76)
    for lx_p in (98, 250, 348, 480, 612, 710, 862):
        c.ellipse("ground_surface", lx_p, gy + 20, 48, 12, grad=rad_grad(lx_p, gy + 20, 48, "#FFD888", "#8A8072", 0.24, 0.0))


def build_daikanyama() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/shibuya/daikanyama",
        "Daikanyama",
        "T-Site White Lattice · Zelkova Terrace · Oak Boardwalk",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_daikanyama(c)
    return c.to_scene_dict()
