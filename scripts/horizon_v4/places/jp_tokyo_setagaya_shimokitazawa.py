"""#188 Japan · Tokyo · Setagaya · Shimokitazawa — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Shimokitazawa Indie Alley, Vinyl & Vintage (shard-05/04):
  - Warm golden-amber-violet bohemian Tokyo twilight sky criss-crossed by
    overhead utility wires & twinkling string-light festoon bulbs!
  - Intimate low-rise indie pedestrian alley lined edge-to-edge with eclectic
    Japanese storefronts:
      • Vintage denim & kimono clothing boutique w/ hanging rack & patterned awning
      • Cozy indie vinyl record shop displaying colorful LP album sleeves in window
      • Tiny third-wave pour-over coffee window w/ glowing counter & wooden stool
      • Narrow standing-ramen / curry bar w/ glowing paper lanterns & indigo noren!
  - Street-level charm: Parked classic commuter bicycles (mamachari), potted
    monstera/ferns, chalkboard sandwich signs & damp patterned alley flagstones!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _indie_shop(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float,
    wall_a: str, wall_b: str, awc: str, mode: str,
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wall_a, wall_b))
    # Subtle horizontal wood/plaster siding courses for tactile indie alleyway feel
    for sy_i in range(int(top_y + 12), int(gy - 50), 10):
        c.rect("mid_architecture", x + 2, sy_i, w - 4, 0.9, "#463834", a=0.14)
    c.rect("mid_architecture", x - 2, top_y - 3, w + 4, 4.0, "#463E3C")
    # Rooftop railing & Japanese wall-mounted AC condenser box with fan grille
    c.rect("mid_architecture", x + 6, top_y - 8, w - 12, 1.3, "#584E4C", a=0.72)
    for rx_s in range(int(x + 8), int(x + w - 6), 14):
        c.rect("mid_architecture", rx_s, top_y - 8, 1.2, 5.0, "#584E4C", a=0.72)
    ac_x = x + (w - 20 if int(x) % 2 == 0 else 6)
    c.rect("mid_architecture", ac_x, top_y + 44, 14, 10, "#DCD6CC")
    c.ellipse("mid_architecture", ac_x + 4.8, top_y + 49, 3.2, 3.2, "#5A5652")
    for vi in range(3):
        c.rect("mid_architecture", ac_x + 9.0, top_y + 46 + vi * 2.5, 3.6, 1.1, "#6C6862")
    # Upper cozy wooden apartment windows + flower boxes & curtains
    n_u = 2 if w < 140 else 3
    uw = 26.0
    step = (w - 28 - uw) / max(n_u - 1, 1)
    for ui in range(n_u):
        wx = x + 14 + ui * step
        wy = top_y + 16
        c.rect("mid_architecture", wx, wy, uw, 24, "#2A2426")
        c.rect("lit_night", wx + 2, wy + 2, uw - 4, 20, "#FFD880" if (ui + int(x)) % 2 == 0 else "#FFE8AE", a=0.76)
        c.rect("mid_architecture", wx + uw * 0.5 - 0.7, wy, 1.4, 24, "#4A3A34")
        c.rect("lit_night", wx + uw * 0.5 - 0.7, wy, 1.4, 24, "#3E302C", a=0.82)
        c.rect("mid_architecture", wx - 3, wy + 24, uw + 6, 2.6, "#6A5E56")
        # Tiny terracotta window herb box
        c.rect("mid_architecture", wx + 4, wy + 21, uw - 8, 3.2, "#A65A3C")
        c.ellipse("mid_architecture", wx + uw * 0.5, wy + 20, 6.5, 2.4, "#3B7042")
    # Ground-floor glass storefront recess + warm amber interior
    c.rect("mid_architecture", x + 10, gy - 48, w - 20, 48, "#261E1D")
    c.rect("lit_night", x + 14, gy - 44, w - 28, 40, "#F0B458", a=0.58)
    # Crisp painted fascia signboard band above awning
    c.rect("mid_architecture", x + 10, gy - 58, w - 20, 8.0, "#2E2628")
    c.rect("mid_architecture", x + 18, gy - 55, w - 36, 2.4, "#FAF0DA", a=0.78)
    c.scalloped_awning("mid_architecture", x + 6, gy - 50, w - 12, 8.5, 6, awc, "#FAF4EA", "#241C1A")
    # Vertical mullions preserved cleanly on lit_night!
    for mi_s in (x + w * 0.36, x + w * 0.68):
        c.rect("mid_architecture", mi_s - 1.0, gy - 44, 2.0, 40, "#463630")
        c.rect("lit_night", mi_s - 1.0, gy - 44, 2.0, 40, "#382A24", a=0.84)
    # Bespoke storytelling window displays for each Shimokitazawa shop type!
    if mode == "vinyl":
        # Colorful square LP album sleeves lined across display window + vinyl disc icon!
        for li in range(6):
            lx = x + 18 + (li % 3) * ((w - 40) / 3.0)
            ly = gy - 36 + (li // 3) * 14
            col_lp = ["#D84838", "#2E7896", "#E8A832", "#6A4C94", "#3E8E64", "#D86A88"][li]
            c.rect("mid_architecture", lx, ly, 11.5, 11.5, col_lp)
            c.rect("lit_night", lx, ly, 11.5, 11.5, col_lp, a=0.72)
            c.ellipse("mid_architecture", lx + 5.7, ly + 5.7, 2.7, 2.7, "#FAF2E4", a=0.76)
            c.ellipse("mid_architecture", lx + 5.7, ly + 5.7, 0.9, 0.9, "#2A2426")
        # Projecting small vinyl-disc sign cleanly above awning on building corner
        c.rect("mid_architecture", x + w - 18, top_y + 10, 12, 1.8, "#2E282A")
        c.ellipse("mid_architecture", x + w - 12, top_y + 6, 6.2, 6.2, "#1E1C22")
        c.ellipse("lit_night", x + w - 12, top_y + 6, 2.6, 2.6, "#F4B452", a=0.92)
    elif mode == "vintage":
        # Hanging retro denim jackets & patterned shirts on outdoor wooden rack + collar tags!
        rx0 = x + 18
        c.rect("mid_architecture", rx0, gy - 26, w - 36, 1.8, "#6E523A")
        c.rect("mid_architecture", rx0, gy - 26, 2.0, 25, "#5C422E")
        c.rect("mid_architecture", x + w - 20, gy - 26, 2.0, 25, "#5C422E")
        for ji, jcol in enumerate(["#3E6A94", "#D85842", "#5C8E58", "#E4A838"]):
            jx = rx0 + 6 + ji * ((w - 52) / 4.0)
            c.rect("mid_architecture", jx, gy - 25, 11.5, 16.5, jcol)
            c.rect("lit_night", jx, gy - 25, 11.5, 16.5, jcol, a=0.68)
            c.rect("mid_architecture", jx + 3.8, gy - 25, 4.0, 2.4, "#2A2426", a=0.45)
            c.rect("mid_architecture", jx + 5.2, gy - 27, 1.2, 2.4, "#8E847A")
        # Cute vintage triangular pennant bunting strung under awning
        for bi_v in range(5):
            bx_v = x + 18 + bi_v * ((w - 36) / 5.0)
            c.poly("mid_architecture", [(bx_v, gy - 43), (bx_v + 9, gy - 43), (bx_v + 4.5, gy - 36)], ["#E8A832", "#C84E3A", "#3B7A8C"][bi_v % 3], a=0.85)
    elif mode == "coffee":
        # Tiny wood-framed pour-over window, carafe, steaming cup & twin counter stools!
        c.rect("mid_architecture", x + 22, gy - 22, w - 44, 3.2, "#A87C4C")
        c.ellipse("mid_architecture", x + w * 0.44, gy - 26.5, 4.2, 4.0, "#FAF4EC")
        c.ellipse("lit_night", x + w * 0.44, gy - 26.5, 3.0, 2.8, "#FAF4EC", a=0.88)
        c.rect("mid_architecture", x + w * 0.56, gy - 30, 6.0, 8.0, "#6E4A36")
        c.rect("lit_night", x + w * 0.56 + 1, gy - 29, 4.0, 6.0, "#FFE4B0", a=0.72)
        for dx_st in (-14, 14):
            c.rect("mid_architecture", x + w * 0.5 + dx_st - 4, gy - 12, 8.0, 2.4, "#8E643E")
            c.rect("mid_architecture", x + w * 0.5 + dx_st - 1, gy - 10, 2.0, 10, "#4A3224")
        c.rect("mid_architecture", x + 6, top_y + 10, 10, 1.8, "#2E282A")
        c.ellipse("mid_architecture", x + 11, top_y + 6, 5.2, 5.2, "#2E2420")
        c.ellipse("lit_night", x + 11, top_y + 6, 3.8, 3.8, "#FFF2C8", a=0.90)
    else:
        # Indie curry / standing-bar with hanging noren curtains, bar stools & red chochin!
        for ni in range(4):
            nw = (w - 36) / 4.0
            c.rect("mid_architecture", x + 18 + ni * nw + 0.8, gy - 44, nw - 1.6, 16, "#244468")
            c.rect("lit_night", x + 18 + ni * nw + 0.8, gy - 44, nw - 1.6, 16, "#1E3654", a=0.84)
            c.ellipse("mid_architecture", x + 18 + ni * nw + nw * 0.5, gy - 36, 2.6, 2.6, "#F4ECE0", a=0.72)
        # Flanking red paper chochin lanterns!
        for lx_r in (x + 14, x + w - 14):
            c.ellipse("lit_night", lx_r, gy - 34, 4.2, 6.0, "#E85438", a=0.92)
            c.rect("mid_architecture", lx_r - 2.6, gy - 40, 5.2, 1.5, "#261E1E")
            c.rect("mid_architecture", lx_r - 2.6, gy - 28.5, 5.2, 1.5, "#261E1E")
            c.glow_halo(lx_r, gy - 34, 15, "#FF9A68", "#D8422A", 0.30)
    # Cozy hanging paper globe lantern under storefront awning
    lx_s = x + w * 0.5
    c.ellipse("lit_night", lx_s, gy - 36, 3.0, 3.4, "#FFF4C2", a=0.94)
    c.glow_halo(lx_s, gy - 36, 16, "#FFE290", "#E8862C", 0.34)
    # Potted monstera/ferns framing shop doorway with terracotta rim bands
    for px_f in (x + 10, x + w - 10):
        c.rect("near_street", px_f - 4.4, gy - 8, 8.8, 8, "#B45638")
        c.rect("near_street", px_f - 5.0, gy - 9.2, 10.0, 1.8, "#C86846")
        c.ellipse("near_street", px_f, gy - 12.5, 6.8, 4.8, "#2F663C")
        c.ellipse("near_street", px_f - 2.5, gy - 14, 3.2, 2.4, "#4F8E52", a=0.84)
        c.ellipse("near_street", px_f + 2.4, gy - 13, 3.0, 2.2, "#6AA862", a=0.78)


def _bicycle(c: PlaceSceneCanvas, x: float, gy: float, col: str) -> None:
    # Classic parked Tokyo mamachari indie commuter bicycle!
    for wx in (x, x + 26):
        c.ellipse("near_street", wx, gy - 7.5, 7.2, 7.2, "#28262C")
        c.ellipse("near_street", wx, gy - 7.5, 5.2, 5.2, "#8E8A86", a=0.35)
        c.rect("near_street", wx - 0.5, gy - 12.5, 1.0, 10.0, "#B6B0AA", a=0.55)
        c.rect("near_street", wx - 5.0, gy - 8.0, 10.0, 1.0, "#B6B0AA", a=0.55)
        c.ellipse("near_street", wx, gy - 7.5, 1.4, 1.4, "#D8D4CC")
    c.poly("near_street", [(x, gy - 7.5), (x + 12, gy - 17), (x + 22, gy - 17), (x + 26, gy - 7.5), (x + 24, gy - 7.5), (x + 20, gy - 15.5), (x + 13, gy - 15.5), (x + 2, gy - 7.5)], col)
    c.rect("near_street", x + 10, gy - 20, 6.0, 2.0, "#3A2E2A")
    c.rect("near_street", x + 20, gy - 22, 6.0, 2.0, "#3A2E2A")
    c.rect("near_street", x + 24, gy - 20, 6.0, 5.2, "#8A6A42")


def _draw_sky_and_alley(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm golden-rose-plum Tokyo indie dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A224E", "#F6A274", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#A65A7C", "#FFE4B6", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 142, 142, grad=rad_grad(480, 118, 142, "#FFF8DE", "#EE8E62", 0.36, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8D8C8", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E4C2D4", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#563E6C", "#BE7690", "#FFE6C2", a=0.38, seed=23)
    c.cumulus_bank(728, 48, 166, 13, "#4E3866", "#B26C86", "#FCE0B8", a=0.38, seed=79)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(18802)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Cozy far-alley Tokyo rooftops receding down the open central yokocho gap (zero night bleed!)
    c.rect("far_horizon", 456, 136, 48, gy - 136, "#4A4352", a=0.94)
    c.poly("far_horizon", [(454, 136), (480, 120), (506, 136)], "#3A3442")
    c.rect("far_horizon", 470, 148, 20, 12, "#322C3A")
    c.rect("lit_night", 472, 150, 16, 8, "#FFD880", a=0.68)
    # Tiny glowing paper lantern hanging deep inside central alley vista!
    c.ellipse("lit_night", 480, 186, 3.4, 4.4, "#FF8A58", a=0.90)
    c.glow_halo(480, 186, 12, "#FFB878", "#E05832", 0.28)
    # Overhead Tokyo utility wires & criss-crossing alley festoon bulbs!
    for wy_u in (78, 92):
        c.path("mid_landmark", f"M0,{wy_u}Q240,{wy_u + 16},480,{wy_u + 8}T960,{wy_u + 2}L960,{wy_u + 3.2}T480,{wy_u + 9.2}Q240,{wy_u + 17.2},0,{wy_u + 1.2}Z", "#2E2A32", a=0.58)
    for x0_f, x1_f, yf in [(176, 404, 118), (404, 556, 126), (556, 784, 118), (6, 184, 104), (776, 954, 104)]:
        c.path("near_street", f"M{x0_f},{yf}Q{(x0_f + x1_f) * 0.5},{yf + 16},{x1_f},{yf}", "#2C2426", a=0.62)
        for bi in range(7):
            t = (bi + 1) / 8.0
            bx = x0_f + (x1_f - x0_f) * t
            by = yf + 16 * 4.0 * t * (1.0 - t)
            c.ellipse("lit_night", bx, by + 2.0, 2.2, 2.6, "#FFF4C2", a=0.94)
            c.glow_halo(bx, by + 2.0, 10, "#FFE290", "#E89830", 0.28)

    # Eclectic Shimokitazawa bohemian indie alley storefronts with open central yokocho vista!
    _indie_shop(c, 6, 178, 108, "#EDE2D0", "#C8B8A2", "#C84A32", "vintage")
    _indie_shop(c, 190, 144, 124, "#9EB4B8", "#6E848A", "#245A68", "vinyl")
    _indie_shop(c, 342, 122, 126, "#D9A878", "#AE7C52", "#5C3A28", "coffee")
    _indie_shop(c, 496, 122, 126, "#5E545A", "#3D363C", "#A83B2E", "curry")
    _indie_shop(c, 626, 144, 124, "#E6CEB6", "#BE9F86", "#466E4E", "vinyl")
    _indie_shop(c, 776, 178, 108, "#D49B8C", "#A87062", "#2C4E6C", "vintage")

    # Parked vintage Tokyo mamachari bicycles & wooden A-frame café chalkboard!
    _bicycle(c, 170, gy - 1, "#2A7868")
    _bicycle(c, 742, gy - 1, "#C84E3A")
    # Cute standing wooden chalkboard sign outside coffee shop (clear of yokocho gap)
    c.poly("near_street", [(454, gy - 18), (470, gy - 18), (472, gy - 1), (452, gy - 1)], "#5C402C")
    c.rect("near_street", 456, gy - 16, 12, 11, "#24282A")
    for li in range(3):
        c.rect("near_street", 458, gy - 14 + li * 3.0, 8 - (li % 2) * 2.0, 1.0, "#F6EED8", a=0.72)

    # Cozy warm patterned brick-and-stone Shimokitazawa pedestrian alley foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#887C78", "#544C4A"))
    row_ys = [gy, gy + 13, gy + 29, gy + 49, gy + 72, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 17 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#948882", "#827772", "#9C908A", "#766D69", "#8B807B"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.2, y0 + 1.1), (sx0 + step - 1.2, y0 + 1.1), (sx0 + step + 1.8, y1 - 1.1), (sx0 - 1.2, y1 - 1.1)],
                tone,
                a=0.80,
            )
    rng = random.Random(188)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFE6E0" if gi % 2 else "#342E2C", a=0.28)
    for _ in range(30):
        c.ellipse("ground_surface", rng.uniform(16, 944), rng.uniform(gy + 4, gy + 44), 2.1, 1.1, "#D89A58" if rng.random() < 0.6 else "#8A6A46", a=0.64)
    for lx_p in (95, 264, 407, 553, 696, 865):
        c.ellipse("ground_surface", lx_p, gy + 18, 46, 11, grad=rad_grad(lx_p, gy + 18, 46, "#FFD078", "#544C4A", 0.24, 0.0))


def build_shimokitazawa() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/setagaya/shimokitazawa",
        "Shimokitazawa",
        "Vintage Boutiques · Vinyl Shops · Coffee Window · Bicycles",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_alley(c)
    return c.to_scene_dict()
