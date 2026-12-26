"""#184 Japan · Kyoto · Nakagyo — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Kamo River Yuka Decks & Pontocho Alley (shard-04):
  - Luminous Kyoto rose-gold-indigo river dusk sky with drifting twilight clouds,
    soaring river egrets, crescent moon & 56 twinkling stars
  - Far horizon: Soft misty Higashiyama forested hills glowing faintly above the
    wide reflective KAMO RIVER (Kamogawa)
  - Iconic Nakagyo / Pontocho waterfront architecture: Elevated cedar-stilt
    KAWADOKO / YUKA summer dining decks overhanging the river bank with glowing
    shōji sliding screens, rows of crimson-and-ivory chōchin paper lanterns,
    low bamboo blinds (sudare) & curved dark kawara tiled roofs!
  - Mid-river icon: Arched timber-and-stone SANJŌ ŌHASHI bridge with bronze giboshi
    finial posts, stone stepping turtles (tobi-ishi) across river shallows,
    weeping willow fronds & riverside wooden promenade flagstones!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _yuka_dining_house(c: PlaceSceneCanvas, x: float, w: float, top_y: float, lan_col: str) -> None:
    gy = c.ground_y
    # Elevated dark-cedar wooden stilt pilings standing over Kamo River bank!
    for px_s in range(int(x + 12), int(x + w - 8), 22):
        c.rect("mid_architecture", px_s, gy - 26, 3.2, 26, "#4A3224")
        c.rect("mid_architecture", px_s - 2.0, gy - 4, 7.2, 4.0, "#6E6862")
    # Cantilevered cedar YUKA riverside terrace deck & bamboo balustrade
    c.rect("mid_architecture", x - 4, gy - 28, w + 8, 4.0, "#7C5638")
    c.rect("mid_architecture", x - 4, gy - 38, w + 8, 1.8, "#9E744C")
    for bi in range(int(w // 12)):
        c.rect("mid_architecture", x + 2 + bi * 12, gy - 38, 1.6, 10, "#5E3F28")
    # 2-story dark timber Pontocho machiya tea-house body above deck
    c.rect("mid_architecture", x, top_y + 18, w, gy - 28 - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy - 28, "#5A3F30", "#38261E"))
    # Curved grey kawara clay-tile upper roof & lower eave overhang
    c.poly("mid_architecture", [(x - 10, top_y + 22), (x + 14, top_y - 10), (x + w - 14, top_y - 10), (x + w + 10, top_y + 22)], grad=lin_grad(x, top_y - 10, x, top_y + 22, "#54525A", "#2B2B32"))
    for ti in range(int((w + 16) // 8)):
        c.rect("mid_architecture", x - 5 + ti * 8, top_y + 19, 3.0, 3.8, "#6E6B74" if ti % 2 else "#36343C")
    c.rect("mid_architecture", x + 12, top_y - 12, w - 24, 3.0, "#86828C")
    # Subtle projecting wooden pent-roof eave (hisashi) separating upper & lower Pontocho stories!
    c.poly("mid_architecture", [(x - 6, gy - 68), (x + 6, gy - 76), (x + w - 6, gy - 76), (x + w + 6, gy - 68)], "#34323A")
    # Warm glowing shōji lattice screens facing Kamo River
    for fl, wy_o, wh in [(0, top_y + 28, 28), (1, gy - 66, 28)]:
        wx, ww = x + 16, w - 32
        c.rect("mid_architecture", wx, wy_o, ww, wh, "#2A1D18")
        c.rect("lit_night", wx + 2, wy_o + 2, ww - 4, wh - 4, "#FFD678" if fl == 0 else "#F4B456", a=0.76)
        for si in range(int(ww // 8)):
            c.rect("mid_architecture", wx + 2 + si * 8, wy_o, 1.4, wh, "#4A3224")
            c.rect("lit_night", wx + 2 + si * 8, wy_o, 1.4, wh, "#3E291D", a=0.82)
    # Row of glowing crimson/ivory Pontocho chōchin lanterns dangling along deck rail!
    for li in range(4):
        lx_l = x + 22 + li * ((w - 44) / 3.0)
        c.rect("mid_architecture", lx_l - 0.5, gy - 50, 1.0, 8.0, "#2A1C1A")
        c.ellipse("mid_architecture", lx_l, gy - 38, 4.4, 6.2, lan_col)
        c.ellipse("lit_night", lx_l, gy - 38, 3.5, 4.8, "#FFE694" if lan_col == "#F6E8CC" else "#FF8A5C", a=0.90)
        c.glow_halo(lx_l, gy - 38, 16, "#FFE290", "#E87232", 0.34)
        # Shimmering reflection streak on Kamo River below lantern!
        c.rect("lit_night", lx_l - 2.0, gy - 12, 4.0, 10, "#FFD880", a=0.22)


def _weeping_willow(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float) -> None:
    tx, ty = x + lean, gy - h
    c.path("near_street", f"M{x - 3.6},{gy}Q{x + lean * 0.45 - 2.0},{gy - h * 0.55},{tx - 1.6},{ty}L{tx + 1.6},{ty}Q{x + lean * 0.45 + 2.0},{gy - h * 0.55},{x + 3.6},{gy}Z", "#544032")
    # Sculpted overarching canopy crown + gracefully curving tapered willow boughs!
    c.poly("near_street", [(tx - 26, ty + 6), (tx - 18, ty - 14), (tx + 2, ty - 18), (tx + 22, ty - 12), (tx + 28, ty + 6)], "#2B563A")
    c.poly("near_street", [(tx - 18, ty - 2), (tx - 6, ty - 15), (tx + 14, ty - 10), (tx + 20, ty + 2)], "#4A7E4E", a=0.82)
    for fi in range(11):
        ox = -24 + fi * 4.8
        sway = (ox * 0.28)
        f_len = 28 + ((fi * 17) % 20)
        c.path(
            "near_street",
            f"M{_r(tx + ox)},{_r(ty + 2)}Q{_r(tx + ox + sway)},{_r(ty + f_len * 0.45)},{_r(tx + ox + sway * 1.15)},{_r(ty + f_len)}"
            f"Q{_r(tx + ox + sway - 1.8)},{_r(ty + f_len * 0.48)},{_r(tx + ox + 1.8)},{_r(ty + 2)}Z",
            "#3F7448" if fi % 2 == 0 else "#5E9056",
            a=0.85,
        )


def _sanjo_bridge(c: PlaceSceneCanvas) -> None:
    x0, x1, by = 228, 732, 174
    for px_p in (274, 356, 438, 522, 604, 686):
        c.rect("mid_landmark", px_p - 5.5, by + 4, 11.0, 24, "#6E6A64")
        c.rect("mid_landmark", px_p - 7.5, by + 26, 15.0, 2.0, "#DCECE8", a=0.58)
    c.path("mid_landmark", f"M{x0},{by + 6}Q480,{by - 10},{x1},{by + 6}L{x1},{by + 12}Q480,{by - 4},{x0},{by + 12}Z", "#8C6848")
    c.path("mid_landmark", f"M{x0},{by + 3}Q480,{by - 13},{x1},{by + 3}L{x1},{by + 6}Q480,{by - 10},{x0},{by + 6}Z", "#BA9468")
    # Classic Sanjō Bridge posts topped with iconic bronze GIBOSHI onion finials!
    for pi in range(21):
        t = pi / 20.0
        px_b = x0 + (x1 - x0) * t
        py_d = by + 3 - 8.0 * 4.0 * t * (1.0 - t)
        c.rect("mid_landmark", px_b - 1.4, py_d - 11, 2.8, 11, "#6E4E34")
        if pi % 5 == 0:
            c.rect("mid_landmark", px_b - 2.2, py_d - 14, 4.4, 3.6, "#886E42")
            c.path("mid_landmark", f"M{px_b - 2.6},{py_d - 14}Q{px_b},{py_d - 20},{px_b + 2.6},{py_d - 14}Z", "#B89A54")
            c.ellipse("lit_night", px_b, py_d - 17, 1.8, 1.8, "#FFF2B6", a=0.88)
    c.path("mid_landmark", f"M{x0},{by - 8}Q480,{by - 24},{x1},{by - 8}L{x1},{by - 5.8}Q480,{by - 21.8},{x0},{by - 5.8}Z", "#7A583C")


def _draw_sky_and_river(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A2250", "#F49E6A", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#A65A76", "#FFE4B0", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 142, 142, grad=rad_grad(480, 118, 142, "#FFF6D8", "#EE8E58", 0.36, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8D8C2", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E4BECA", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#5E3E6E", "#C27488", "#FFE6BA", a=0.38, seed=31)
    c.cumulus_bank(728, 48, 166, 13, "#543866", "#B66A7E", "#FCE0B0", a=0.38, seed=83)
    for bx, by, sc in [(342, 68, 0.94), (364, 60, 0.78), (618, 64, 0.90)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#FAF4EC", a=0.80)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant forested Higashiyama ridge & warm Kyoto riverbank lights
    c.path("far_horizon", "M0,188L0,136Q220,108,480,134Q740,106,960,132L960,188Z", "#3B4854", a=0.84)
    for ci_t in range(42):
        tx_t = ci_t * 23.0
        col_t = ["#284E3A", "#8E3428", "#BA622C", "#345C42", "#C88A34"][ci_t % 5]
        c.ellipse("far_horizon", tx_t, 162 - (ci_t % 3) * 6, 19, 10, col_t)

    # Reflective wide Kamo River (Kamogawa) with warm yuka lantern shimmers!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#1E5266", "#0D2736"))
    for si in range(28):
        sy_r = 181 + si * 1.85
        spread = 28 + si * 3.0
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.55 + (si % 3) * 0.22)
        c.rect("mid_water", 480 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#FFE6AC" if si % 2 == 0 else "#F2AE72", a=0.38 - si * 0.008)
    rng = random.Random(184)
    for _ in range(300):
        c.rect("mid_water", rng.uniform(10, 950), rng.uniform(182, 228), rng.uniform(12, 30), 1.1, "#CBE8F2" if rng.random() < 0.5 else "#FFE2A2", a=0.34)
    # Iconic playful Kamo River stepping turtles (tobi-ishi!)
    for tx_k in range(320, 640, 38):
        c.ellipse("mid_water", tx_k, 218 + (tx_k % 3) * 2.0, 11.0, 3.6, "#88847C")
        c.ellipse("mid_water", tx_k - 2, 216.8 + (tx_k % 3) * 2.0, 7.2, 1.8, "#B4AFA6", a=0.65)
        c.ellipse("mid_water", tx_k, 221.5 + (tx_k % 3) * 2.0, 13.0, 1.2, "#E4F0F4", a=0.45)

    # Arched Sanjō Bridge spanning Kamo River!
    _sanjo_bridge(c)

    # Twin glowing Pontocho elevated cedar YUKA dining houses!
    _yuka_dining_house(c, 8, 214, 114, "#C8382E")
    _yuka_dining_house(c, 738, 214, 114, "#F6E8CC")

    # Graceful weeping willow trees draping along the Kamo River embankment!
    _weeping_willow(c, 256, gy - 2, 108, 10)
    _weeping_willow(c, 704, gy - 2, 112, -10)

    # Carved riverside granite bollards & warm low paper walkway lanterns
    for lx_p in (312, 424, 536, 648):
        c.rect("near_street", lx_p - 2.0, gy - 26, 4.0, 26, "#5C5852")
        c.rect("near_street", lx_p - 4.4, gy - 33, 8.8, 7.0, "#F6E8CC")
        c.ellipse("lit_night", lx_p, gy - 29.5, 2.8, 3.0, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 29.5, 16, "#FFE290", "#E8862C", 0.34)
        c.path("near_street", f"M{lx_p - 6.8},{gy - 33}Q{lx_p},{gy - 39},{lx_p + 6.8},{gy - 33}Z", "#4A4642")

    # Riverside dressed granite embankment promenade foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#827E76", "#524F4A"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 4.2, "#A8A298", a=0.78)
    row_ys = [gy + 5, gy + 18, gy + 34, gy + 54, gy + 75, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 14 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#8E8A82", "#7C7871", "#98938A", "#706D67", "#858179"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.4, y0 + 1.2), (sx0 + step - 1.4, y0 + 1.2), (sx0 + step + 2.0, y1 - 1.2), (sx0 - 1.5, y1 - 1.2)],
                tone,
                a=0.80,
            )
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFEAE2" if gi % 2 else "#343230", a=0.28)
    for lx_p in (115, 312, 424, 536, 648, 845):
        c.ellipse("ground_surface", lx_p, gy + 18, 46, 11, grad=rad_grad(lx_p, gy + 18, 46, "#FFD078", "#524F4A", 0.24, 0.0))


def build_nakagyo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/kyoto/nakagyo",
        "Nakagyo",
        "Kamo River · Pontocho Yuka Decks · Sanjō Bridge · Willows",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_river(c)
    return c.to_scene_dict()
