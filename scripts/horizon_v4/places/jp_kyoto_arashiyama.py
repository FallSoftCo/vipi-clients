"""#182 Japan · Kyoto · Arashiyama — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Arashiyama Bamboo Grove & Togetsukyō Bridge (shard-04):
  - Serene Kyoto emerald-jade-peach-indigo twilight sky with soaring river herons,
    soft layered cumulus banks, crescent moon & 56 twinkling stars
  - Far horizon: Mist-draped forested Arashiyama / Mount Atago slopes blushed
    with crimson/amber autumn Japanese maple canopies above Katsura River
  - Dual iconic Arashiyama landmarks:
      • Center: Sweeping pale-cypress TIMBER TOGETSUKYŌ BRIDGE ("Moon Crossing
        Bridge") spanning the glassy emerald Katsura River with rhythmic wooden
        balustrades, stone piers & shimmering water reflections!
      • Flanking wings: Towering cathedral walls of segmented jade-and-celadon
        ARASHIYAMA BAMBOO GROVE culms swaying gently above woven bamboo fences!
  - Traditional wooden yakatabune pleasure boat with glowing paper lanterns,
    crimson momiji maples, carved tōrō stone lamps & mossy granite flagstones!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _bamboo_grove_wing(c: PlaceSceneCanvas, x0: float, x1: float, gy: float, seed: int) -> None:
    # Layered lush emerald shadow backdrop for deep misty bamboo forest atmosphere
    c.rect("mid_architecture", x0, 14, x1 - x0, gy - 14, grad=lin_grad(x0, 14, x0, gy, "#1D3B2B", "#142920"), a=0.88)
    # Back row: soft hazy celadon-jade distant culms
    import random
    rng = random.Random(seed)
    n_back = 18
    for i in range(n_back):
        bx = x0 + 6 + i * ((x1 - x0 - 12) / (n_back - 1)) + rng.uniform(-3, 3)
        bw = rng.uniform(3.2, 5.2)
        c.rect("mid_architecture", bx, 0, bw, gy, "#3E6B4B", a=0.68)
        for ni in range(6):
            c.rect("mid_architecture", bx - 0.5, 22 + ni * 34 + rng.uniform(-4, 4), bw + 1.0, 1.4, "#244632", a=0.58)
    # Front row: bold segmented luminous bamboo stalks with crisp horizontal nodes!
    n_front = 12
    for i in range(n_front):
        bx = x0 + 8 + i * ((x1 - x0 - 16) / (n_front - 1)) + rng.uniform(-2.5, 2.5)
        bw = rng.uniform(5.2, 7.8)
        tilt = rng.uniform(-4.5, 4.5)
        col_a = "#5B8E56" if i % 2 == 0 else "#4A7A4C"
        col_hi = "#88B86A"
        c.poly("mid_architecture", [(bx, gy), (bx + bw, gy), (bx + bw + tilt, 0), (bx + tilt, 0)], col_a)
        c.poly("mid_architecture", [(bx, gy), (bx + bw * 0.34, gy), (bx + bw * 0.34 + tilt, 0), (bx + tilt, 0)], col_hi, a=0.45)
        for ni in range(7):
            frac = (ni + 0.6) / 7.2
            ny = gy * (1.0 - frac)
            nx = bx + tilt * frac
            c.rect("mid_architecture", nx - 0.8, ny, bw + 1.6, 1.8, "#2A4D34", a=0.80)
            c.rect("mid_architecture", nx - 0.4, ny - 1.2, bw + 0.8, 1.0, "#A4CC78", a=0.55)
        # Feathery bamboo leaf sprays framing upper corners
        for ly in (26, 56, 86):
            if rng.random() < 0.72:
                lx = bx + tilt * (1.0 - ly / gy)
                for dx_l, dy_l in [(-18, 6), (18, 8), (-12, -4), (14, -2)]:
                    c.path("mid_architecture", f"M{lx},{ly}Q{lx + dx_l * 0.5},{ly + dy_l - 4},{lx + dx_l},{ly + dy_l}L{lx},{ly + 2}Z", "#2E5E3C", a=0.82)
    # Traditional woven split-bamboo Arashiyama torii/kurobe brushwood fence at base!
    c.rect("near_street", x0, gy - 26, x1 - x0, 26, "#4A3A28")
    for fi in range(int((x1 - x0) // 10)):
        c.rect("near_street", x0 + 2 + fi * 10, gy - 25, 3.0, 24, "#8C7046" if fi % 2 else "#6E5634")
    for ry_f in (gy - 22, gy - 14, gy - 6):
        c.rect("near_street", x0, ry_f, x1 - x0, 2.0, "#B89860")


def _togetsukyo_bridge(c: PlaceSceneCanvas) -> None:
    # Iconic pale-cypress timber TOGETSUKYŌ BRIDGE ("Moon Crossing Bridge")!
    x0, x1, by = 186, 774, 174
    # Tapered stone-and-concrete river piers anchored cleanly in Katsura River
    for px_p in (248, 344, 440, 520, 616, 712):
        c.rect("mid_landmark", px_p - 6.0, by + 4, 12.0, 24, "#6E6A64")
        c.rect("mid_landmark", px_p - 8.0, by + 26, 16.0, 2.0, "#DCECE8", a=0.58)
    # Gently arched main timber deck girder
    c.path("mid_landmark", f"M{x0},{by + 6}Q480,{by - 12},{x1},{by + 6}L{x1},{by + 12}Q480,{by - 6},{x0},{by + 12}Z", "#A6845E")
    c.path("mid_landmark", f"M{x0},{by + 3}Q480,{by - 15},{x1},{by + 3}L{x1},{by + 6}Q480,{by - 12},{x0},{by + 6}Z", "#D8BE94")
    # Rhythmic hinoki cypress vertical balustrade posts & lower rail!
    n_posts = 27
    for pi in range(n_posts):
        t = pi / (n_posts - 1)
        px_b = x0 + (x1 - x0) * t
        py_d = by + 3 - 9.0 * 4.0 * t * (1.0 - t)
        c.rect("mid_landmark", px_b - 1.4, py_d - 11, 2.8, 11, "#7A5A3A")
        if pi % 6 == 3:
            c.rect("mid_landmark", px_b - 1.8, py_d - 16, 3.6, 5, "#5A4028")
            c.ellipse("lit_night", px_b, py_d - 17.5, 2.2, 2.6, "#FFF4C2", a=0.92)
            c.glow_halo(px_b, py_d - 17.5, 11, "#FFE290", "#E8862C", 0.30)
    c.path("mid_landmark", f"M{x0},{by - 8}Q480,{by - 26},{x1},{by - 8}L{x1},{by - 5.8}Q480,{by - 23.8},{x0},{by - 5.8}Z", "#8C6A46")


def _yakatabune_boat(c: PlaceSceneCanvas, x: float, y: float) -> None:
    # Traditional wooden Arashiyama river pleasure boat with glowing paper lanterns!
    c.path("mid_water", f"M{x - 42},{y - 4}Q{x},{y + 8},{x + 42},{y - 4}L{x + 38},{y + 3}Q{x},{y + 11},{x - 38},{y + 3}Z", "#4E3422")
    for px_b in (-22, -4, 14, 30):
        c.rect("mid_water", x + px_b, y - 16, 2.0, 14, "#6A482C")
    c.poly("mid_water", [(x - 30, y - 16), (x + 38, y - 16), (x + 32, y - 24), (x - 24, y - 24)], "#6E5238")
    # Hanging warm crimson/ivory paper lanterns along boat eaves
    for lx_b in (x - 20, x + 4, x + 28):
        c.ellipse("mid_water", lx_b, y - 12, 2.6, 3.6, "#D84234")
        c.ellipse("lit_night", lx_b, y - 12, 2.2, 3.0, "#FFE290", a=0.92)
        c.glow_halo(lx_b, y - 12, 12, "#FFD880", "#E8802C", 0.30)
        c.rect("lit_night", lx_b - 2, y + 6, 4, 16, "#FFD880", a=0.22)


def _draw_sky_and_river(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Luminous misty jade-apricot-indigo Kyoto Arashiyama dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A294C", "#F2A26E", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#6A7A86", "#FFE6BA", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 142, 142, grad=rad_grad(480, 118, 142, "#FFF8DE", "#EE9464", 0.36, 0.0))
    c.cirrus_streak(220, 26, 200, 3.0, "#F8E0C8", 0.26)
    c.cirrus_streak(740, 22, 190, 3.0, "#D8D6D8", 0.26)
    c.cumulus_bank(332, 52, 150, 13, "#4A5068", "#A88490", "#FFE6C0", a=0.38, seed=29)
    c.cumulus_bank(642, 48, 154, 13, "#444B64", "#9E7C88", "#FCE0B8", a=0.38, seed=73)
    mx, my = 480.0, 34.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 186 + ((i * 233 + (i % 7) * 39 + 15) % 588)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Autumn-blushed Mount Arashiyama hills rising gently behind Katsura River
    c.path("far_horizon", "M160,188Q310,108,480,126Q650,104,800,188Z", "#3B4A4A", a=0.88)
    for ci_t in range(28):
        tx_t = 190 + ci_t * 21.5
        col_t = ["#284E3A", "#8E3428", "#BA622C", "#345C42", "#C88A34"][ci_t % 5]
        c.ellipse("far_horizon", tx_t, 152 - (ci_t % 4) * 5, 19, 10, col_t)
    c.path("far_horizon", "M210,156Q480,140,750,156Q480,170,210,156Z", "#F6EFE6", a=0.20)

    # Glassy emerald-teal Katsura River!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#1E5E5E", "#0C2D34"))
    for si in range(28):
        sy_r = 181 + si * 1.85
        spread = 28 + si * 3.0
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.55 + (si % 3) * 0.22)
        c.rect("mid_water", 480 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#FFE6AC" if si % 2 == 0 else "#F2AE72", a=0.38 - si * 0.008)
    for gi in range(280):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 139) * 2246822519) >> 14) & 0xFFFF
        c.rect("mid_water", 180 + (hx % 600), 182 + (hy % 46), 12 + (gi % 4) * 6, 1.1, "#CBEAE0" if gi % 2 else "#FFE2A2", a=0.34)
    # Traditional lantern-lit yakatabune wooden pleasure boat drifting on Katsura River!
    _yakatabune_boat(c, 398, 208)

    # Sweeping pale-cypress TIMBER TOGETSUKYŌ BRIDGE!
    _togetsukyo_bridge(c)

    # Towering cathedral wings of emerald-and-jade ARASHIYAMA BAMBOO GROVE!
    _bamboo_grove_wing(c, 0, 198, gy, 1821)
    _bamboo_grove_wing(c, 762, 960, gy, 1822)


def _draw_lanterns_and_path(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Glowing carved granite tōrō stone lanterns & soft dusk fireflies!
    for lx_t in (216, 332, 628, 744):
        c.rect("near_street", lx_t - 6.4, gy - 5, 12.8, 5, "#6E6E68")
        c.rect("near_street", lx_t - 3.4, gy - 19, 6.8, 14, "#84827A")
        c.rect("near_street", lx_t - 6.8, gy - 22, 13.6, 3.0, "#6E6E68")
        c.rect("near_street", lx_t - 4.5, gy - 29, 9.0, 7.0, "#7C7A72")
        c.ellipse("lit_night", lx_t, gy - 25.5, 2.6, 2.8, "#FFF4C2", a=0.95)
        c.glow_halo(lx_t, gy - 25.5, 17, "#FFE290", "#E8862C", 0.34)
        c.path("near_street", f"M{lx_t - 10.5},{gy - 29}Q{lx_t},{gy - 38},{lx_t + 10.5},{gy - 29}Z", "#6A6A64")
        c.ellipse("near_street", lx_t - 3.5, gy - 33, 3.8, 1.4, "#4E7244", a=0.72)

    for fi_a in range(22):
        s1, s2 = (fi_a + 5) * 97, (fi_a + 13) * 163
        hx = ((s1 * 2654435761) >> 14) & 0xFFFF
        hy = ((s2 * 2246822519) >> 14) & 0xFFFF
        fx_a = 120 + (hx % 720)
        fy_a = 136 + (hy % 88)
        c.ellipse("lit_night", fx_a, fy_a, 1.4, 1.4, "#FFF6B0", a=0.84)
        c.glow_halo(fx_a, fy_a, 6.0, "#FFE890", "#E8A236", 0.24)

    # Mossy Kyoto granite stepping flagstones & woven-bamboo edging foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#76756D", "#4A4A44"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 4.8, "#466B3E", a=0.74)
    row_ys = [gy + 5, gy + 18, gy + 34, gy + 54, gy + 75, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 14 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#848278", "#727068", "#8E8B82", "#68665F", "#7B7970"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.4, y0 + 1.2), (sx0 + step - 1.4, y0 + 1.2), (sx0 + step + 2.0, y1 - 1.2), (sx0 - 1.5, y1 - 1.2)],
                tone,
                a=0.80,
            )
            if hx % 3 == 0:
                c.ellipse("ground_surface", sx0 + 2.5, y1 - 1.1, 6.5, 1.8, "#446A3E", a=0.58)
    for gi in range(660):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 281) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EAE4DA" if gi % 2 else "#30302C", a=0.28)
    for lx_t in (216, 332, 480, 628, 744):
        c.ellipse("ground_surface", lx_t, gy + 18, 46, 11, grad=rad_grad(lx_t, gy + 18, 46, "#FFD078", "#4A4A44", 0.24, 0.0))


def build_arashiyama() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/kyoto/arashiyama",
        "Arashiyama",
        "Bamboo Grove · Togetsukyō Bridge · Katsura River · Yakatabune",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_river(c)
    _draw_lanterns_and_path(c)
    return c.to_scene_dict()
