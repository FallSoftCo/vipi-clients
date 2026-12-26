"""#193 Japan · Tokyo · Taito — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Ueno Park Shinobazu Pond, Benten-dō & Sakura Walk:
  - Soft warm sakura-apricot-indigo Tokyo dusk sky with drifting cumulus clouds,
    crescent moon & Random(19302) starfield
  - Iconic Taito / Ueno landmark vista:
      • Vermilion hexagonal SHINOBAZU BENTEN-DŌ temple hall with upturned dark
        kawara eaves & golden spire rising on its tiny lake island
      • Shimmering calm Shinobazu Pond dotted with emerald lotus pads, pink
        lotus blooms & gentle golden swan-boat / ripples
      • Low distant Tokyo Skytree needle silhouette rising in soft eastern haze!
  - Intimate historic downtown foreground:
      • Flanking wooden Ueno / Ameyoko lantern-lit tea & sweet shops
      • Full sakura cherry blossom trees, stone tōrō lanterns, dark iron pond
        railing & flagstone lakeside promenade dotted with fallen pink petals!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _bentendo_hall(c: PlaceSceneCanvas, cx: float, wy: float) -> None:
    # Low stone islet foundation seated in Shinobazu Pond
    c.poly("mid_landmark", [(cx - 72, wy + 4), (cx - 64, wy - 10), (cx + 64, wy - 10), (cx + 72, wy + 4)], "#7A7478")
    for sx in range(int(cx - 56), int(cx + 56), 18):
        c.rect("mid_landmark", sx, wy - 6, 14, 1.4, "#4E4A50", a=0.55)
    # Iconic vermilion hexagonal Benten-dō temple hall & glowing shōji doors
    c.rect("mid_landmark", cx - 42, wy - 44, 84, 34, "#C23B2E")
    for px in range(int(cx - 38), int(cx + 42), 14):
        c.rect("mid_landmark", px, wy - 44, 3.6, 34, "#8E261C")
    c.rect("mid_landmark", cx - 14, wy - 36, 28, 26, "#2E1C1A")
    c.rect("lit_night", cx - 11, wy - 33, 22, 20, "#FFE296", a=0.80)
    # Curved cantilevered lower eaves with white bracket ribs & bronze wind-bells
    c.path("mid_landmark", f"M{cx - 64},{wy - 42}Q{cx - 36},{wy - 56},{cx - 24},{wy - 62}L{cx + 24},{wy - 62}Q{cx + 36},{wy - 56},{cx + 64},{wy - 42}Z", "#3B3942")
    for ri in range(11):
        rx_b = cx - 50 + ri * 10.0
        c.rect("mid_landmark", rx_b, wy - 44, 1.4, 3.0, "#D8C6A2", a=0.72)
    for bx_w in (cx - 60, cx + 60):
        c.rect("mid_landmark", bx_w - 0.5, wy - 42, 1.0, 4.0, "#E8C458")
        c.ellipse("mid_landmark", bx_w, wy - 37.5, 2.0, 2.0, "#E8C458")
    # Small arched stone drum bridge connecting islet to left lotus bank
    c.path("mid_landmark", f"M{cx - 108},{wy + 2}Q{cx - 86},{wy - 16},{cx - 64},{wy - 8}L{cx - 64},{wy - 3}Q{cx - 86},{wy - 11},{cx - 108},{wy + 2}Z", "#9E948C")
    # Upper hexagonal clerestory drum & steep curved kawara hip roof
    c.rect("mid_landmark", cx - 26, wy - 72, 52, 12, "#C23B2E")
    for ui in range(5):
        c.rect("mid_landmark", cx - 22 + ui * 10.2, wy - 68, 3.2, 6.0, "#2A1816")
    c.path("mid_landmark", f"M{cx - 46},{wy - 68}Q{cx - 20},{wy - 84},{cx},{wy - 98}Q{cx + 20},{wy - 84},{cx + 46},{wy - 68}Z", "#35333C")
    c.rect("mid_landmark", cx - 12, wy - 90, 24, 2.2, "#5E5A68")
    # Golden lotus finial (hōju) crowning Benten-dō apex
    c.rect("mid_landmark", cx - 1.5, wy - 108, 3.0, 11, "#E8C458")
    c.ellipse("mid_landmark", cx, wy - 109, 3.6, 4.4, "#F2D268")
    # Warm reflection of vermilion temple hall down across Shinobazu Pond
    c.glow_halo(cx, wy - 24, 58, "#FFAE78", "#C84230", 0.22)
    c.rect("mid_water", cx - 34, wy + 5, 68, 26, "#D86A54", a=0.22)


def _sakura_tree(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float) -> None:
    tx, ty = x + lean, gy - h
    c.rect("near_street", x - 12, gy - 3, 24, 3.6, "#5C5862")
    c.path("near_street", f"M{x - 4.0},{gy}Q{x + lean * 0.4 - 2.0},{gy - h * 0.55},{tx - 1.6},{ty + 8}L{tx + 1.6},{ty + 8}Q{x + lean * 0.4 + 2.0},{gy - h * 0.55},{x + 4.0},{gy}Z", "#4D3834")
    c.path("near_street", f"M{tx},{ty + 22}Q{tx - 16},{ty + 8},{tx - 26},{ty + 2}L{tx - 24},{ty - 1}Q{tx - 14},{ty + 5},{tx},{ty + 17}Z", "#4D3834")
    c.path("near_street", f"M{tx},{ty + 18}Q{tx + 14},{ty + 4},{tx + 24},{ty - 2}L{tx + 26},{ty + 1}Q{tx + 16},{ty + 7},{tx},{ty + 22}Z", "#4D3834")
    for ox, oy, rx, ry, col in [
        (-24, 2, 18, 9.0, "#CE829A"), (24, 0, 18, 8.8, "#D88CA4"),
        (-16, -10, 20, 9.5, "#E4A0B6"), (16, -10, 20, 9.2, "#EBAEC2"),
        (-2, -18, 25, 11.0, "#F6C8D6"), (8, -6, 18, 8.8, "#E8A6BA"),
        (-12, 9, 16, 7.0, "#BA7088"), (12, 9, 16, 7.0, "#BA7088"),
    ]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng_s = random.Random(int(x) * 19 + 3)
    for _ in range(74):
        c.ellipse("near_street", tx + rng_s.uniform(-42, 42), ty + rng_s.uniform(-28, 12), rng_s.uniform(1.8, 3.4), rng_s.uniform(1.1, 2.0), "#FCE6EE" if rng_s.random() < 0.6 else "#F6BCD0", a=0.88)


def _taito_tea_shop(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#5C483A", "#3A2C24"))
    # Vertical cedar shitami-ita timber siding
    for sx in range(int(x + 8), int(x + w - 4), 10):
        c.rect("mid_architecture", sx, top_y + 18, 1.2, gy - top_y - 62, "#2E221C", a=0.45)
    # Dark curved kawara tiled overhanging roof
    c.poly("mid_architecture", [(x - 10, top_y + 20), (x + 12, top_y - 6), (x + w - 12, top_y - 6), (x + w + 10, top_y + 20)], "#383640")
    for ti in range(int((w + 16) // 9)):
        c.rect("mid_architecture", x - 5 + ti * 9, top_y + 17, 3.2, 3.8, "#54505E" if ti % 2 else "#24222A")
    c.rect("mid_architecture", x + 10, top_y - 9, w - 20, 3.2, "#6E6A78")
    # Upper-floor lattice shōji screen windows
    for ci in range(2):
        wx = x + 18 + ci * (w - 36 - 46)
        wy = top_y + 30
        c.rect("mid_architecture", wx, wy, 46, 28, "#2A201A")
        c.rect("lit_night", wx + 2, wy + 2, 42, 24, "#FFD888", a=0.76)
        for mx_s in range(1, 4):
            c.rect("mid_architecture", wx + mx_s * 11.5, wy, 1.2, 28, "#4A3628")
            c.rect("lit_night", wx + mx_s * 11.5, wy, 1.2, 28, "#3E2E22", a=0.84)
        c.rect("mid_architecture", wx, wy + 13.5, 46, 1.2, "#4A3628")
        c.rect("lit_night", wx, wy + 13.5, 46, 1.2, "#3E2E22", a=0.84)
    # Ground-floor tea/wagashi shop with hanging noren & glowing red/cream chōchin
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#241A16")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#F8C87A", a=0.64)
    c.rect("mid_architecture", x + 4, gy - 47, w - 8, 4.5, "#6E523C")
    for ni in range(4):
        nw = (w - 36) / 4.0
        ncol = "#8C3028" if is_left else "#244A68"
        c.rect("mid_architecture", x + 18 + ni * nw + 1, gy - 40, nw - 2, 16, ncol)
        c.rect("lit_night", x + 18 + ni * nw + 1, gy - 40, nw - 2, 16, ncol, a=0.84)
        c.ellipse("mid_architecture", x + 18 + ni * nw + nw * 0.5, gy - 32, 2.4, 2.4, "#FAF0DA", a=0.72)
    for lx_c in (x + 28, x + w - 28):
        c.ellipse("lit_night", lx_c, gy - 30, 3.8, 5.2, "#FF6C4A" if is_left else "#FFF2BE", a=0.94)
        c.rect("mid_architecture", lx_c - 2.4, gy - 35.5, 4.8, 1.4, "#281C18")
        c.rect("mid_architecture", lx_c - 2.4, gy - 25, 4.8, 1.4, "#281C18")
        c.glow_halo(lx_c, gy - 30, 14, "#FFA872", "#D8482C", 0.30)
    # Traditional red-cloth tea bench (koshikake) & ceramic bamboo planter outside shop
    bx_t = x + (w - 46 if is_left else 16)
    c.rect("near_street", bx_t, gy - 11, 30, 3.6, "#C23A2E")
    c.rect("near_street", bx_t + 2, gy - 8, 2.4, 8.0, "#463428")
    c.rect("near_street", bx_t + 25.6, gy - 8, 2.4, 8.0, "#463428")
    px_t = x + (16 if is_left else w - 20)
    c.rect("near_street", px_t - 5, gy - 9, 10, 9, "#5E5650")
    for s_i in (-2.5, 0.5, 3.0):
        c.rect("near_street", px_t + s_i, gy - 28, 1.6, 19, "#3E6E46")
        c.ellipse("near_street", px_t + s_i + 1.5, gy - 27, 4.0, 1.8, "#5A8E58")


def _draw_sky_and_taito(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wy = gy - 40.0
    # Warm sakura-apricot-indigo Ueno twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A224E", "#F6A07C", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#A46284", "#FFE8C8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF8E4", "#F09470", 0.36, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#FCE2D0", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E4CCE0", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#54406E", "#C07E96", "#FFE8CA", a=0.38, seed=27)
    c.cumulus_bank(728, 48, 166, 13, "#4A3666", "#B6748E", "#FCE2C4", a=0.38, seed=69)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19302)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Distant eastern Tokyo Skytree lattice needle silhouette rising beyond Ueno Park!
    c.poly("far_horizon", [(612, wy), (620, 48), (624, 48), (632, wy)], "#686280", a=0.80)
    for dy_s in range(96, int(wy - 6), 14):
        frac = (dy_s - 48) / (wy - 48)
        hw = 2.0 + frac * 8.0
        c.rect("far_horizon", 622 - hw, dy_s, hw * 2, 1.2, "#8E88A6", a=0.55)
    c.rect("far_horizon", 617, 86, 10.0, 4.8, "#7C7494", a=0.90)
    c.rect("lit_night", 618, 87.2, 8.0, 2.4, "#92ECFA", a=0.80)
    c.rect("far_horizon", 619.5, 62, 5.0, 3.5, "#8A82A2", a=0.90)
    c.rect("lit_night", 620.2, 62.8, 3.6, 1.8, "#A8F2FA", a=0.84)
    c.ellipse("lit_night", 622, 46, 1.6, 1.6, "#88E8F8", a=0.92)
    # Soft rounded far Ueno park trees & detailed distant Asakusa/Ueno skyline
    for bx_f, bw_f, bh_f in [(194, 34, 58), (236, 32, 44), (274, 38, 66), (648, 36, 54), (692, 34, 62), (732, 30, 48)]:
        c.rect("far_horizon", bx_f, wy - bh_f, bw_f, bh_f, "#54526A", a=0.90)
        c.rect("far_horizon", bx_f - 1.5, wy - 3 - bh_f, bw_f + 3, 3.0, "#3E3C52")
        for wr in range(1, int(bh_f // 10)):
            c.rect("far_horizon", bx_f + 3, wy - 5 - wr * 9.5, bw_f - 6, 1.0, "#3E3C52", a=0.55)
            for wc in range(3):
                if ((bx_f + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", bx_f + 4 + wc * ((bw_f - 8) / 3.0), wy - 3 - wr * 9.5, (bw_f - 14) / 3.0, 2.8, "#FFD880", a=0.60)
    # Soft distant shoreline evergreens framing pond bank
    for tx_e in (182, 224, 266, 312, 356, 594, 640, 686, 736, 772):
        c.ellipse("far_horizon", tx_e, wy - 8, 22, 13, "#365646", a=1.0)

    # Shimmering Shinobazu Pond water band richly dotted with lotus pads & blossoms!
    c.rect("mid_water", 170, wy, 620, 40, grad=lin_grad(0, wy, 0, gy, "#547488", "#344A5C"))
    rng_w = random.Random(19305)
    for _ in range(76):
        c.rect("mid_water", rng_w.uniform(180, 770), rng_w.uniform(wy + 3, gy - 4), rng_w.uniform(14, 42), 1.4, "#F8DEC8", a=0.22)
    for _ in range(88):
        lx_p = rng_w.uniform(186, 774)
        ly_p = rng_w.uniform(wy + 6, gy - 5)
        c.ellipse("mid_water", lx_p, ly_p, rng_w.uniform(4.8, 9.6), rng_w.uniform(2.0, 3.6), "#3C6E48" if rng_w.random() < 0.6 else "#2E5838", a=0.92)
        if rng_w.random() < 0.38:
            c.ellipse("mid_water", lx_p + rng_w.uniform(-2, 2), ly_p - 1.5, 3.0, 2.2, "#F6C2D2" if rng_w.random() < 0.7 else "#FCEEF2", a=0.95)
    # Charming white swan paddle boat gliding softly
    c.ellipse("mid_water", 362, gy - 14, 11, 4.5, "#FAF8F4")
    c.path("mid_water", f"M354,{gy - 15}Q352,{gy - 24},356,{gy - 25}Q358,{gy - 25},357,{gy - 22}L356,{gy - 15}Z", "#FAF8F4")

    # Iconic vermilion hexagonal Benten-dō hall on Shinobazu islet!
    _bentendo_hall(c, 480, wy)
    # Low traditional dark-bronze pondside railing spanning promenade edge
    c.rect("near_street", 174, gy - 14, 612, 2.0, "#38343A")
    c.rect("near_street", 174, gy - 7.5, 612, 1.5, "#38343A")
    for px_r in range(180, 786, 26):
        c.rect("near_street", px_r, gy - 15.5, 2.2, 15.5, "#2E2A30")
    # Flanking historic wooden Ueno tea & sweet shops
    _taito_tea_shop(c, 6, 174, 108, True)
    _taito_tea_shop(c, 780, 174, 108, False)
    # Lush sakura cherry blossom trees framing Benten-dō across the pond!
    _sakura_tree(c, 224, gy - 1, 108, 12)
    _sakura_tree(c, 736, gy - 1, 110, -12)
    # Stone tōrō lanterns flanking lakeside walk
    for tx_l in (314, 408, 552, 646):
        c.rect("near_street", tx_l - 4.2, gy - 5, 8.4, 5, "#8E8A90")
        c.rect("near_street", tx_l - 2.4, gy - 20, 4.8, 15, "#A6A2A8")
        c.rect("near_street", tx_l - 4.8, gy - 23, 9.6, 3.0, "#7E7A82")
        c.rect("near_street", tx_l - 3.6, gy - 30, 7.2, 7.0, "#5C5860")
        c.rect("lit_night", tx_l - 2.2, gy - 28.5, 4.4, 4.0, "#FFE298", a=0.92)
        c.path("near_street", f"M{tx_l - 7.2},{gy - 29.5}Q{tx_l},{gy - 36},{tx_l + 7.2},{gy - 29.5}Z", "#6E6A72")
        c.glow_halo(tx_l, gy - 26, 13, "#FFE6A0", "#E89834", 0.30)

    # Warm flagstone lakeside Ueno promenade scattered with sakura petals!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E948C", "#6E6660"))
    row_ys = [gy, gy + 14, gy + 32, gy + 54, gy + 76, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 17 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 17 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#A89E96", "#968C84", "#B2A89F", "#8A8078", "#9F958D"][hx % 5]
            c.poly("ground_surface", [(sx0 + 1.1, y0 + 1.0), (sx0 + step - 1.1, y0 + 1.0), (sx0 + step + 1.6, y1 - 1.0), (sx0 - 1.1, y1 - 1.0)], tone, a=0.80)
    rng = random.Random(193)
    for gi in range(720):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F4ECE4" if gi % 2 else "#423B36", a=0.28)
    for _ in range(56):
        px_p = rng.uniform(170, 320) if rng.random() < 0.5 else rng.uniform(640, 790)
        c.ellipse("ground_surface", px_p, rng.uniform(gy + 3, gy + 44), 2.2, 1.2, "#F6C2D2", a=0.80)
    for lx_p in (92, 314, 408, 552, 646, 868):
        c.ellipse("ground_surface", lx_p, gy + 20, 46, 11, grad=rad_grad(lx_p, gy + 20, 46, "#FFD888", "#6E6660", 0.24, 0.0))


def build_taito() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/taito",
        "Taito",
        "Shinobazu Pond · Benten-dō Hall · Sakura · Skytree",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_taito(c)
    return c.to_scene_dict()
