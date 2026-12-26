"""#183 Japan · Kyoto · Higashiyama — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Yasaka Pagoda (Hōkan-ji) & Ninenzaka Lane (shard-04):
  - Distinct from #006 Gion's Shirakawa canal: the iconic elevated Sannenzaka /
    Ninenzaka stone-paved historic lane framing the soaring 5-TIER YASAKA PAGODA
    (Hōkan-ji) silhouette directly against the rose-amber Kyoto twilight sky!
  - Layered traditional wooden machiya townhouses with curved kawara grey-tile
    eaves, warm glowing shōji lattice screens, split indigo/vermilion noren
    curtains, bamboo rain pipes & hanging red/ivory paper lanterns!
  - Seasonal charm: Branching crimson MOMIJI maples & soft cherry-blossom dusk
    accent branches, carved stone jizō-inspired lantern pedestals, wooden
    tea-shop benches & hand-laid sloped granite stone lane flagstones!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _yasaka_pagoda(c: PlaceSceneCanvas, gy: float) -> None:
    cx = 480.0
    base_y = gy - 26.0
    # Elevated hillside stone terrace plinth supporting Hōkan-ji pagoda
    c.rect("mid_landmark", cx - 54, base_y - 12, 108, 22, "#6E6A64")
    c.rect("mid_landmark", cx - 58, base_y - 14, 116, 3.0, "#948E86")
    # Classic 5-tier tapering dark-cedar & plaster Kyoto pagoda (Yasaka-no-Tō!)
    for t in range(5):
        frac = t / 4.0
        w = 78.0 * (1.0 - frac * 0.44)
        h = 26.0 - t * 2.0
        ty = base_y - 14 - sum(26.0 - k * 2.0 for k in range(t)) - h
        # Recessed white shikkui plaster & dark keyaki cedar pillar core
        c.rect("mid_landmark", cx - w * 0.44, ty + 6, w * 0.88, h - 4, "#EDE4D4")
        for px_o in (-0.42, -0.14, 0.14, 0.42):
            c.rect("mid_landmark", cx + w * px_o - 1.2, ty + 6, 2.4, h - 4, "#4A3628")
        # Warm glowing balcony doors on bottom & top tiers
        if t in (0, 2, 4):
            c.rect("lit_night", cx - 6.0, ty + 10, 12.0, h - 10, "#FFD880", a=0.72)
            c.rect("mid_landmark", cx - 0.6, ty + 10, 1.2, h - 10, "#4A3628")
            c.rect("lit_night", cx - 0.6, ty + 10, 1.2, h - 10, "#4A3628", a=0.84)
        # Bracketed carved timber balcony rail under each roof tier
        c.rect("mid_landmark", cx - w * 0.50, ty + h - 2.0, w, 2.2, "#5E3B28")
        # Wide sweeping upturned kawara grey-slate pagoda roof eaves!
        rw = w * 1.26
        c.path(
            "mid_landmark",
            f"M{_r(cx - rw * 0.5)},{_r(ty + 9)}Q{_r(cx - rw * 0.28)},{_r(ty + 2)},{_r(cx - w * 0.34)},{_r(ty - 3)}"
            f"L{_r(cx + w * 0.34)},{_r(ty - 3)}Q{_r(cx + rw * 0.28)},{_r(ty + 2)},{_r(cx + rw * 0.5)},{_r(ty + 9)}"
            f"Q{_r(cx + rw * 0.28)},{_r(ty + 11)},{_r(cx)},{_r(ty + 10)}Q{_r(cx - rw * 0.28)},{_r(ty + 11)},{_r(cx - rw * 0.5)},{_r(ty + 9)}Z",
            grad=lin_grad(cx - rw * 0.5, ty - 3, cx + rw * 0.5, ty + 11, "#4D4A4C", "#24242A"),
        )
        # Subtle warm vermilion eaves trim peeking under dark tiles
        c.rect("mid_landmark", cx - rw * 0.44, ty + 8.5, rw * 0.88, 1.6, "#A84232", a=0.72)
    # Tall ornate bronze sōrin spire crowned with 9 sacred rings!
    top_roof_y = base_y - 14 - sum(26.0 - k * 2.0 for k in range(5)) - 3
    c.rect("mid_landmark", cx - 5.5, top_roof_y - 4.0, 11.0, 5.0, "#6E5A38")
    c.rect("mid_landmark", cx - 1.2, top_roof_y - 32.0, 2.4, 30.0, "#C6A454")
    for ri in range(6):
        c.rect("mid_landmark", cx - 3.6, top_roof_y - 10 - ri * 3.0, 7.2, 1.1, "#E4C46A")
    c.ellipse("mid_landmark", cx, top_roof_y - 32.5, 2.2, 2.2, "#F2D87C")
    # Warm evening temple floodlight aura framing Yasaka Pagoda
    c.glow_halo(cx, base_y - 84, 86, "#FFE296", "#E88A34", 0.16)


def _machiya_house(c: PlaceSceneCanvas, x: float, w: float, top_y: float, noren_col: str, warm_plaster: bool) -> None:
    gy = c.ground_y
    # Traditional Higashiyama 2-story dark-cedar machiya townhouse!
    c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, "#5C4030" if not warm_plaster else "#D8C8AE", "#38261E" if not warm_plaster else "#A8967E"))
    # Upper overhanging curved kawara grey-tile roof + middle pent-roof eave (hisashi)
    c.poly("mid_architecture", [(x - 10, top_y + 22), (x + 12, top_y - 8), (x + w - 12, top_y - 8), (x + w + 10, top_y + 22)], grad=lin_grad(x, top_y - 8, x, top_y + 22, "#545258", "#2B2B32"))
    for ti in range(int((w + 14) // 8)):
        c.rect("mid_architecture", x - 5 + ti * 8, top_y + 19, 3.0, 3.8, "#6E6B72" if ti % 2 else "#38363C")
    c.rect("mid_architecture", x + 10, top_y - 10, w - 20, 3.0, "#7E7A82")
    # Upper glowing shōji lattice window behind vertical wooden kōshi slats!
    wx, ww = x + 16, w - 32
    wy, wh = top_y + 28, 28
    c.rect("mid_architecture", wx, wy, ww, wh, "#2A1E1A")
    c.rect("lit_night", wx + 2, wy + 2, ww - 4, wh - 4, "#FFD678", a=0.72)
    for si in range(int(ww // 6.5)):
        c.rect("mid_architecture", wx + 2 + si * 6.5, wy, 1.4, wh, "#4A3224")
        c.rect("lit_night", wx + 2 + si * 6.5, wy, 1.4, wh, "#3E2A1E", a=0.80)
    # Lower projecting pent-roof tiled eave (hisashi)
    c.poly("mid_architecture", [(x - 6, gy - 44), (x + 6, gy - 56), (x + w - 6, gy - 56), (x + w + 6, gy - 44)], "#3B3940")
    for ti in range(int((w + 10) // 7.5)):
        c.rect("mid_architecture", x - 3 + ti * 7.5, gy - 46, 2.8, 3.2, "#5E5B62" if ti % 2 else "#2A282E")
    # Warm ground-floor matcha/pottery shopfront with glowing shōji & hanging noren curtain!
    c.rect("mid_architecture", x + 12, gy - 44, w - 24, 44, "#2A1D18")
    c.rect("lit_night", x + 16, gy - 40, w - 32, 36, "#F4B456", a=0.58)
    for si in range(int((w - 30) // 9)):
        c.rect("mid_architecture", x + 16 + si * 9, gy - 40, 1.4, 36, "#4A3224")
        c.rect("lit_night", x + 16 + si * 9, gy - 40, 1.4, 36, "#3D281D", a=0.78)
    # Split Kyoto textile noren curtain hanging cleanly over entrance
    door_w = min(58.0, w - 36)
    dx = x + w * 0.5 - door_w * 0.5
    for ni in range(4):
        nw = door_w / 4.0
        c.rect("mid_architecture", dx + ni * nw + 0.8, gy - 44, nw - 1.6, 16, noren_col)
        c.rect("lit_night", dx + ni * nw + 0.8, gy - 44, nw - 1.6, 16, noren_col, a=0.80)
        c.rect("mid_architecture", dx + ni * nw + nw * 0.35, gy - 38, 4.5, 2.0, "#FAF2E4", a=0.75)
    # Hanging bamboo/paper Kyoto chōchin lantern beside shop door
    lx_c = dx - 8 if dx - 8 > x + 6 else x + w - 12
    c.ellipse("mid_architecture", lx_c, gy - 30, 4.5, 6.5, "#F6E8CC")
    c.rect("mid_architecture", lx_c - 3.0, gy - 36.5, 6.0, 1.5, "#2A1C1A")
    c.rect("mid_architecture", lx_c - 3.0, gy - 23.5, 6.0, 1.5, "#2A1C1A")
    c.ellipse("lit_night", lx_c, gy - 30, 3.6, 5.2, "#FFE694", a=0.88)
    c.glow_halo(lx_c, gy - 30, 15, "#FFE498", "#E88E2E", 0.34)


def _momiji_branch(c: PlaceSceneCanvas, x: float, base_y: float, h: float, lean: float, col_a: str, col_b: str) -> None:
    tx, ty = x + lean, base_y - h
    c.path("near_street", f"M{x - 3.0},{base_y}Q{x + lean * 0.4},{base_y - h * 0.55},{tx - 1.2},{ty}L{tx + 1.2},{ty}Q{x + lean * 0.4 + 2.0},{base_y - h * 0.55},{x + 3.0},{base_y}Z", "#48342E")
    for ox, oy, rx, ry, col in [
        (-16, 4, 15, 7.5, col_a), (16, 6, 14, 7.0, col_b), (-5, -10, 18, 8.5, col_b),
        (8, -2, 15, 7.5, col_a), (0, -18, 13, 6.5, col_b),
    ]:
        cx_l, cy_l = tx + ox, ty + oy
        c.poly(
            "near_street",
            [(cx_l - rx, cy_l + 2), (cx_l - rx * 0.6, cy_l - ry * 0.72), (cx_l, cy_l - ry), (cx_l + rx * 0.58, cy_l - ry * 0.68), (cx_l + rx, cy_l + 1), (cx_l + rx * 0.5, cy_l + ry * 0.5), (cx_l - rx * 0.5, cy_l + ry * 0.48)],
            col,
        )


def _draw_sky_and_higashiyama(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Classic Kyoto rose-amber-plum-indigo dusk sky behind Yasaka Pagoda
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1B214E", "#F49E66", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#B25874", "#FFE4B0", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 118, 146, 146, grad=rad_grad(480, 118, 146, "#FFF6D8", "#EE8E58", 0.38, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8D8C2", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E4BECA", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#5E3E6E", "#C27488", "#FFE6BA", a=0.38, seed=17)
    c.cumulus_bank(728, 48, 166, 13, "#543866", "#B66A7E", "#FCE0B0", a=0.38, seed=61)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Soft forested Higashiyama ridge cradling Yasaka Pagoda!
    c.path("far_horizon", "M0,224L0,158Q240,124,480,148Q720,124,960,156L960,224Z", "#3A4848", a=0.88)
    for ci_t in range(42):
        tx_t = ci_t * 23.0
        col_t = ["#284E3A", "#8E3428", "#BA622C", "#345C42", "#C88A34"][ci_t % 5]
        c.ellipse("far_horizon", tx_t, 168 - (ci_t % 4) * 5, 19, 10, col_t, a=0.84)

    # Iconic rising stone staircase / terrace steps behind lane leading up toward pagoda
    for st in range(5):
        sy = gy - 4 - st * 4.5
        c.rect("mid_landmark", 374, sy, 212, 4.2, "#928B80" if st % 2 == 0 else "#7E786E")
        c.rect("mid_landmark", 374, sy, 212, 1.0, "#B8B0A4", a=0.55)

    # Hero Monument: 5-tier YASAKA PAGODA (Hōkan-ji)!
    _yasaka_pagoda(c, gy)

    # Stepped historic Higashiyama machiya townhouses framing BOTH sides of the lane!
    _machiya_house(c, 8, 146, 118, "#223E66", False)
    _machiya_house(c, 158, 128, 132, "#A83B2E", True)
    _machiya_house(c, 290, 92, 146, "#325848", False)
    _machiya_house(c, 578, 92, 146, "#8E3A32", True)
    _machiya_house(c, 674, 128, 132, "#223E66", False)
    _machiya_house(c, 810, 146, 118, "#B45628", True)

    # Autumn momiji maple branches & subtle carved granite lane lanterns
    _momiji_branch(c, 390, gy - 2, 74, 12, "#9E2A24", "#D85834")
    _momiji_branch(c, 570, gy - 2, 76, -12, "#B45E26", "#E89C3C")
    for lx_p in (224, 342, 424, 536, 618, 736):
        c.rect("near_street", lx_p - 2.0, gy - 28, 4.0, 28, "#6E6A64")
        c.rect("near_street", lx_p - 5.2, gy - 30, 10.4, 2.8, "#54524E")
        c.rect("near_street", lx_p - 4.0, gy - 37, 8.0, 7.0, "#7C7872")
        c.ellipse("lit_night", lx_p, gy - 33.5, 2.4, 2.8, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 33.5, 16, "#FFE290", "#E8862C", 0.34)
        c.path("near_street", f"M{lx_p - 7.5},{gy - 37}Q{lx_p},{gy - 44},{lx_p + 7.5},{gy - 37}Z", "#5C5A56")

    # Warm wooden red-cloth-draped tea-shop bench (koshikake!) along lane edge
    for bx_b in (264, 656):
        c.rect("near_street", bx_b, gy - 10, 38, 3.0, "#6E4A32")
        c.rect("near_street", bx_b + 1, gy - 12, 36, 2.6, "#B8362C")
        c.rect("near_street", bx_b + 4, gy - 7, 2.4, 7, "#4A3020")
        c.rect("near_street", bx_b + 31.6, gy - 7, 2.4, 7, "#4A3020")

    # Hand-laid historic sloped Higashiyama granite stone lane flagstones!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#847D74", "#544F4A"))
    row_ys = [gy, gy + 13, gy + 29, gy + 49, gy + 72, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 15 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#90897F", "#7E776F", "#9A9288", "#726C65", "#867F76"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.4, y0 + 1.2), (sx0 + step - 1.4, y0 + 1.2), (sx0 + step + 2.0, y1 - 1.2), (sx0 - 1.5, y1 - 1.2)],
                tone,
                a=0.80,
            )
    import random
    rng = random.Random(183)
    for gi in range(720):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFE6DA" if gi % 2 else "#34302C", a=0.28)
    for mi_f in range(36):
        mx_f = rng.uniform(340, 440) if mi_f % 2 == 0 else rng.uniform(520, 620)
        c.ellipse("ground_surface", mx_f, rng.uniform(gy + 4, gy + 38), 2.2, 1.2, "#D6402C" if mi_f % 2 else "#E8A236", a=0.72)
    for lx_p in (81, 224, 342, 480, 618, 736, 883):
        c.ellipse("ground_surface", lx_p, gy + 18, 44, 11, grad=rad_grad(lx_p, gy + 18, 44, "#FFD078", "#544F4A", 0.24, 0.0))


def build_higashiyama() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/kyoto/higashiyama",
        "Higashiyama",
        "Yasaka Pagoda · Ninenzaka Lane · Machiya · Autumn Maples",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_higashiyama(c)
    return c.to_scene_dict()
