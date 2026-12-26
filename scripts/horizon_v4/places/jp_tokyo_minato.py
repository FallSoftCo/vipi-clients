"""#186 Japan · Tokyo · Minato — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Roppongi Hills, Keyakizaka & Glowing Tokyo Tower (shard-04):
  - Distinct from #185 Tokyo: an upscale dramatic night-boulevard canyon view
    down Keyakizaka / Minato framed by gleaming glass skyscrapers (Roppongi
    Mori Tower crown!), glowing golden autumn GINKGO trees wrapped in fairy
    lights, sleek double-height glass-atrium cafés & illuminated Tokyo Tower!
  - Modern architectural craft: Curtain-wall teal/slate glass mullions, brushed
    bronze canopies, lit minimalist cafe interiors, floating glass balustrades,
    wet-rain granite boulevard reflections & warm golden autumn ginkgo leaves!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _ginkgo_tree(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float) -> None:
    tx, ty = x + lean, gy - h
    # Grounded charcoal stone tree-well curb border
    c.rect("near_street", x - 12, gy - 3, 24, 3.6, "#4A4854")
    c.path("near_street", f"M{x - 3.6},{gy}Q{x + lean * 0.4 - 1.9},{gy - h * 0.55},{tx - 1.5},{ty + 8}L{tx + 1.5},{ty + 8}Q{x + lean * 0.4 + 1.9},{gy - h * 0.55},{x + 3.6},{gy}Z", "#4D443C")
    c.path("near_street", f"M{tx},{ty + 22}Q{tx - 12},{ty + 10},{tx - 20},{ty + 4}L{tx - 18},{ty + 1}Q{tx - 10},{ty + 7},{tx},{ty + 18}Z", "#4D443C")
    c.path("near_street", f"M{tx},{ty + 20}Q{tx + 12},{ty + 8},{tx + 20},{ty + 2}L{tx + 22},{ty + 5}Q{tx + 14},{ty + 11},{tx},{ty + 23}Z", "#4D443C")
    for ox, oy, rx, ry, col in [
        (-16, 4, 15, 9, "#C89428"), (16, 6, 15, 8.5, "#B88424"),
        (-5, -14, 18, 10, "#E4B83A"), (8, -4, 16, 9, "#D8AA32"), (0, -24, 13, 8, "#F2CA4E"),
    ]:
        cx_l, cy_l = tx + ox, ty + oy
        c.poly(
            "near_street",
            [(cx_l - rx, cy_l + 2), (cx_l - rx * 0.6, cy_l - ry * 0.72), (cx_l, cy_l - ry), (cx_l + rx * 0.58, cy_l - ry * 0.68), (cx_l + rx, cy_l + 1), (cx_l + rx * 0.5, cy_l + ry * 0.5), (cx_l - rx * 0.5, cy_l + ry * 0.48)],
            col,
        )
    # Dappled golden ginkgo leaf clusters & Keyakizaka illumination white-gold fairy LEDs!
    rng_g = random.Random(int(x) * 29 + 11)
    for _ in range(34):
        c.ellipse("near_street", tx + rng_g.uniform(-28, 28), ty + rng_g.uniform(-28, 10), rng_g.uniform(1.8, 3.2), rng_g.uniform(1.2, 2.0), "#F6D86A" if rng_g.random() < 0.6 else "#C89020", a=0.84)
    for _ in range(28):
        fx_g = tx + rng_g.uniform(-26, 26)
        fy_g = ty + rng_g.uniform(-28, 10)
        c.ellipse("lit_night", fx_g, fy_g, 1.4, 1.4, "#FFF8D8", a=0.92)
        c.glow_halo(fx_g, fy_g, 6.0, "#FFE8A8", "#E8B854", 0.24)
    # Trunk fairy-light wrap spiraling cleanly upward
    for ti in range(6):
        c.ellipse("lit_night", x + lean * (ti / 6.0) + (-2.0 if ti % 2 == 0 else 2.0), gy - 12 - ti * (h * 0.11), 1.3, 1.3, "#FFF6D2", a=0.90)


def _glass_atrium_tower(c: PlaceSceneCanvas, x: float, w: float, top_y: float, tint_a: str, tint_b: str) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, gy, tint_a, tint_b))
    c.rect("mid_architecture", x - 2, top_y - 3, w + 4, 4.0, "#3A4456")
    # Rooftop mechanical crown & glass sky-terrace parapet
    c.rect("mid_architecture", x + 10, top_y - 12, w - 20, 9.0, "#4A5870")
    c.rect("mid_architecture", x + 12, top_y - 10, w - 24, 3.0, "#7C92B0", a=0.55)
    c.rect("mid_architecture", x + 2, top_y - 7, w - 4, 1.4, "#94A8C0", a=0.60)
    # Crisp horizontal spandrel bands & vertical curtain-wall mullions
    cols = 4
    cw = (w - 16) / cols
    for r_y in range(int(top_y + 12), int(gy - 48), 20):
        c.rect("mid_architecture", x + 2, r_y - 2.0, w - 4, 2.2, "#323C4C", a=0.80)
        for ci in range(cols):
            wx = x + 8 + ci * cw
            c.rect("mid_architecture", wx, r_y, cw - 3.0, 15.0, "#202A3A")
            if ((r_y + ci * 13 + int(x)) % 3) != 0:
                c.rect("lit_night", wx + 1.5, r_y + 1.5, cw - 6.0, 12.0, "#FFE4A4" if (ci + r_y) % 2 == 0 else "#C4E4F8", a=0.68)
                # Subtle interior floor-plate horizon / desk line for glass-office realism
                c.rect("mid_architecture", wx + 2.0, r_y + 9.5, cw - 7.0, 1.2, "#303A4A", a=0.50)
            c.rect("mid_architecture", wx + cw * 0.5 - 2.0, r_y, 1.2, 15.0, "#3D4A5E")
            c.rect("lit_night", wx + cw * 0.5 - 2.0, r_y, 1.2, 15.0, "#344052", a=0.82)
    # Brushed-bronze luxury double-height Minato glass atrium café storefront!
    c.rect("mid_architecture", x + 6, gy - 46, w - 12, 46, "#221E24")
    c.rect("lit_night", x + 10, gy - 42, w - 20, 38, "#F4C272", a=0.62)
    # Minimalist interior espresso counter & café tables inside warm atrium glow
    c.rect("mid_architecture", x + 18, gy - 12, w - 36, 8, "#4A3628")
    for mi in range(5):
        mx_g = x + 12 + mi * ((w - 24) / 4.0)
        c.rect("mid_architecture", mx_g - 1.2, gy - 42, 2.4, 38, "#3B3432")
        c.rect("lit_night", mx_g - 1.2, gy - 42, 2.4, 38, "#322A28", a=0.85)
    # Cantilevered brushed-bronze entrance canopy with recessed downlights
    c.rect("mid_architecture", x + 2, gy - 48, w - 4, 4.2, "#B89458")
    c.rect("mid_architecture", x + 2, gy - 44.6, w - 4, 1.4, "#6C5430")
    for di in range(4):
        c.ellipse("lit_night", x + 26 + di * ((w - 52) / 3.0), gy - 43.2, 2.2, 1.2, "#FFF4CE", a=0.88)
    # Vertical luxury glass-lobby light fin on inner boulevard corner
    fx_b = x + (w - 8 if x < 480 else 2)
    c.rect("mid_architecture", fx_b, top_y + 18, 6.0, gy - top_y - 68, "#2A3242")
    c.rect("lit_night", fx_b + 1.5, top_y + 20, 3.0, gy - top_y - 72, "#FCE2A2", a=0.72)
    # Minimalist glowing pendant globes inside atrium café window
    for lx_c in (x + w * 0.30, x + w * 0.50, x + w * 0.70):
        c.rect("mid_architecture", lx_c - 0.6, gy - 42, 1.2, 8.5, "#322A24")
        c.ellipse("lit_night", lx_c, gy - 32, 2.8, 2.8, "#FFF6CE", a=0.94)
        c.glow_halo(lx_c, gy - 32, 14, "#FFE69C", "#E89834", 0.30)


def _minato_tokyo_tower(c: PlaceSceneCanvas, gy: float) -> None:
    cx = 480.0
    base_y = gy - 2.0
    # Close-up soaring vermilion-orange & ivory Minato TOKYO TOWER!
    c.path("mid_landmark", f"M{cx - 46},{base_y}Q{cx - 26},{base_y - 46},{cx - 16},{base_y - 84}L{cx - 7},{base_y - 84}Q{cx - 16},{base_y - 44},{cx - 32},{base_y}Z", "#E24E32")
    c.path("mid_landmark", f"M{cx + 46},{base_y}Q{cx + 26},{base_y - 46},{cx + 16},{base_y - 84}L{cx + 7},{base_y - 84}Q{cx + 16},{base_y - 44},{cx + 32},{base_y}Z", "#C83E26")
    c.path("mid_landmark", f"M{cx - 30},{base_y}Q{cx},{base_y - 46},{cx + 30},{base_y}L{cx + 25},{base_y}Q{cx},{base_y - 38},{cx - 25},{base_y}Z", "#BA3822")
    for by, bw, col in [
        (base_y - 16, 38, "#E24E32"),
        (base_y - 28, 34, "#F6F2EE"),
        (base_y - 42, 28, "#E24E32"),
        (base_y - 54, 23, "#F6F2EE"),
        (base_y - 68, 19, "#E24E32"),
        (base_y - 78, 15.5, "#F6F2EE"),
    ]:
        c.rect("mid_landmark", cx - bw, by, bw * 2, 2.8, col)
    # Tiered steel X-truss cross-bracing
    for y0, w0, y1, w1 in [(base_y - 2, 42, base_y - 28, 31), (base_y - 28, 31, base_y - 54, 21), (base_y - 54, 21, base_y - 78, 14)]:
        for sgn in (-1, 1):
            c.poly("mid_landmark", [(cx + sgn * w0, y0), (cx + sgn * (w0 - 2.6), y0), (cx + sgn * (w1 - 4.0), y1), (cx + sgn * (w1 - 1.4), y1)], "#F6F2EE", a=0.76)
            c.poly("mid_landmark", [(cx + sgn * (w0 - 9.0), y0), (cx + sgn * (w0 - 6.4), y0), (cx + sgn * w1, y1), (cx + sgn * (w1 - 2.6), y1)], "#D9442A", a=0.80)
    c.rect("mid_landmark", cx - 28, base_y - 100, 56, 18, "#E24E32")
    c.rect("mid_landmark", cx - 30, base_y - 102, 60, 3.2, "#F6F2EE")
    c.rect("mid_landmark", cx - 29, base_y - 84, 58, 2.4, "#F6F2EE")
    for wi in range(8):
        c.rect("lit_night", cx - 24.5 + wi * 6.3, base_y - 97, 4.6, 5.2, "#FFE69C", a=0.92)
        c.rect("lit_night", cx - 24.5 + wi * 6.3, base_y - 90, 4.6, 5.0, "#FFD87E", a=0.88)
        c.rect("mid_landmark", cx - 20.1 + wi * 6.3, base_y - 98, 1.2, 13, "#B8341E")
    c.glow_halo(cx, base_y - 91, 46, "#FFE4A2", "#E87A34", 0.36)
    c.poly("mid_landmark", [(cx - 14, base_y - 102), (cx + 14, base_y - 102), (cx + 8, base_y - 150), (cx - 8, base_y - 150)], "#E24E32")
    for by_u, bw_u in [(base_y - 114, 12.2), (base_y - 126, 10.9), (base_y - 138, 9.6)]:
        c.rect("mid_landmark", cx - bw_u, by_u, bw_u * 2, 4.8, "#F6F2EE")
    c.poly("mid_landmark", [(cx - 10, base_y - 104), (cx - 8, base_y - 104), (cx + 8, base_y - 146), (cx + 6, base_y - 146)], "#F6F2EE", a=0.72)
    c.poly("mid_landmark", [(cx + 10, base_y - 104), (cx + 8, base_y - 104), (cx - 8, base_y - 146), (cx - 6, base_y - 146)], "#F6F2EE", a=0.72)
    c.rect("mid_landmark", cx - 10.5, base_y - 160, 21, 11, "#F6F2EE")
    c.rect("mid_landmark", cx - 12, base_y - 162, 24, 2.2, "#E24E32")
    for ti in range(4):
        c.rect("lit_night", cx - 8.2 + ti * 4.2, base_y - 157, 3.0, 5.5, "#FFE8A8", a=0.94)
    c.glow_halo(cx, base_y - 154, 28, "#FFE6A2", "#E87434", 0.36)
    c.rect("mid_landmark", cx - 2.4, base_y - 190, 4.8, 30, "#E24E32")
    c.rect("mid_landmark", cx - 2.4, base_y - 178, 4.8, 7.8, "#F6F2EE")
    c.rect("mid_landmark", cx - 1.2, base_y - 204, 2.4, 15, "#F6F2EE")
    c.ellipse("lit_night", cx, base_y - 205, 2.5, 2.5, "#FF6E58", a=0.96)
    c.glow_halo(cx, base_y - 205, 16, "#FF9A80", "#E84838", 0.38)
    c.glow_halo(cx, base_y - 60, 82, "#FFA868", "#E25032", 0.22)


def _draw_sky_and_minato(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#141D42", "#EE926A", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#884E78", "#FFE0B4", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF6DA", "#EA885E", 0.34, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8D8C8", 0.26)
    c.cirrus_streak(760, 22, 190, 3.0, "#DCE0EE", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#4A3C66", "#B06E88", "#FCE0BC", a=0.38, seed=29)
    c.cumulus_bank(728, 48, 166, 13, "#443660", "#A66480", "#F8D8B2", a=0.38, seed=71)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(18602)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Flanking sleek Roppongi Mori Tower silhouette & Minato skyline!
    towers = [
        (210, 38, 138), (252, 30, 108), (286, 36, 92), (326, 26, 76), (356, 24, 62),
        (580, 24, 66), (608, 28, 82), (640, 34, 104), (678, 30, 124), (712, 38, 144),
    ]
    for tx_t, tw_t, th_t in towers:
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t, th_t, "#3E4A64", a=0.94)
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t * 0.30, th_t, "#647692", a=0.45)
        # Slanted Mori-inspired glass crown & aviation beacons on tallest towers
        if th_t >= 120:
            c.rect("mid_landmark", tx_t + 3, gy - 14 - th_t, tw_t - 6, 12, "#546480")
            c.rect("lit_night", tx_t + 6, gy - 10 - th_t, tw_t - 12, 4.0, "#CBE6F8", a=0.72)
            c.rect("mid_landmark", tx_t + tw_t * 0.5 - 0.8, gy - 26 - th_t, 1.6, 12, "#7C90B0")
            c.ellipse("lit_night", tx_t + tw_t * 0.5, gy - 27 - th_t, 1.4, 1.4, "#FF7862", a=0.92)
        for wr in range(2, int(th_t // 10)):
            for wc in range(3):
                if ((tx_t + wr * 7 + wc * 11) % 3) != 0:
                    c.rect("lit_night", tx_t + 3.5 + wc * ((tw_t - 7) / 3.0), gy - 2 - wr * 9.5, (tw_t - 12) / 3.0, 2.2, "#FFD880" if (wr + wc) % 2 else "#CBE6F8", a=0.62)

    # Illuminated close-up Tokyo Tower rising dramatically down Keyakizaka axis!
    _minato_tokyo_tower(c, gy)

    # Double-height Minato luxury glass atrium towers & cafés!
    _glass_atrium_tower(c, 6, 198, 72, "#465872", "#2C384E")
    _glass_atrium_tower(c, 756, 198, 72, "#4A5A74", "#2E3A50")

    # Keyakizaka golden autumn GINKGO trees shimmering with white-gold fairy LEDs!
    _ginkgo_tree(c, 240, gy - 2, 102, 8)
    _ginkgo_tree(c, 314, gy - 2, 84, -6)
    _ginkgo_tree(c, 646, gy - 2, 86, 6)
    _ginkgo_tree(c, 720, gy - 2, 106, -8)

    # Sleek modern architectural glowing bollards along Keyakizaka boulevard curb
    for bx_p in (276, 392, 444, 516, 568, 684):
        c.rect("near_street", bx_p - 2.2, gy - 14, 4.4, 14, "#2E3440")
        c.rect("lit_night", bx_p - 1.6, gy - 12, 3.2, 2.4, "#FFE8A8", a=0.92)
        c.glow_halo(bx_p, gy - 11, 8, "#FFE69C", "#E89834", 0.24)

    # Sleek modern dark-steel Minato boulevard lamps
    for lx_p in (362, 424, 536, 598):
        c.rect("near_street", lx_p - 1.6, gy - 46, 3.2, 46, "#323846")
        c.rect("near_street", lx_p - 7.0, gy - 47, 14.0, 2.2, "#323846")
        c.ellipse("lit_night", lx_p, gy - 44.5, 4.0, 2.2, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 44.5, 16, "#FFE69C", "#E89834", 0.34)

    # Glossy rain-sheen Keyakizaka dark-granite boulevard & fallen golden ginkgo leaves!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#6E6E7A", "#464854"))
    for ry in (gy + 16, gy + 34, gy + 56, gy + 76):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#363844", a=0.52)
    for ci in range(13):
        cx_g = 40 + ci * 76
        c.poly("ground_surface", [(cx_g, gy), (cx_g + 1.4, gy), (cx_g + (cx_g - 480) * 0.14 + 1.4, 320), (cx_g + (cx_g - 480) * 0.14, 320)], "#363844", a=0.45)
    # Soft wet reflection streaks mirroring Tokyo Tower crimson-orange & ginkgo gold!
    for rx_s, rw_s, col_s in [(446, 68, "#FF9A60"), (236, 38, "#FFE296"), (716, 38, "#FFE296")]:
        c.ellipse("ground_surface", rx_s + rw_s * 0.5, gy + 26, rw_s, 18, grad=rad_grad(rx_s + rw_s * 0.5, gy + 26, rw_s, col_s, "#464854", 0.24, 0.0))
    rng = random.Random(186)
    for _ in range(16):
        rx_l = rng.uniform(220, 740)
        ry_l = rng.uniform(gy + 8, gy + 64)
        c.rect("lit_night", rx_l, ry_l, rng.uniform(22, 54), 1.6, "#FF9E6E" if 430 <= rx_l <= 530 else "#FFE8A8", a=0.22)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFEAEF" if gi % 2 else "#2A2C36", a=0.28)
    for _ in range(60):
        gx_l = rng.uniform(180, 355) if rng.random() < 0.5 else rng.uniform(605, 780)
        c.ellipse("ground_surface", gx_l, rng.uniform(gy + 4, gy + 44), 2.3, 1.3, "#EAB83C", a=0.78)


def build_minato() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/minato",
        "Minato",
        "Keyakizaka · Tokyo Tower · Glass Atriums · Ginkgo LEDs",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_minato(c)
    return c.to_scene_dict()
