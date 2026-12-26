"""#109 Saint-Germain-des-Prés, Paris — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Romanesque Belltower & Literary Cafés:
  - Warm Parisian champagne-rose-to-indigo dusk sky with cirrus streaks,
    pastel cumulus, crescent moon & 32 twinkling stars
  - Hero centerpiece: Iconic ABBAYE DE SAINT-GERMAIN-DES-PRÉS Romanesque
    limestone belltower rising at center with tiered double-belfry arches,
    luminous clock face (crisp dark hands day & night!), steep blue-slate
    conical spire, flanking abbey nave & warm side clerestory windows!
  - Left flank: Classic Café de Flore-inspired Haussmann corner café with
    emerald awning, brass fascia trim, glowing interior pendants, geranium
    balconies & sidewalk rattan bistro terrace!
  - Right flank: Les Deux Magots-inspired literary café & bookshop with
    burgundy awning, cream-limestone mansard dormers & vintage book spines!
  - Foreground: Granite Boulevard Saint-Germain pavés, emerald Parisian
    kiosque/fountain accent, chestnut trees & glowing lampadaires!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_abbey(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1C2A5C", "#FFB27A", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 140, grad=lin_grad(0, 52, 0, 198, "#D46E6E", "#FFE6AC", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 240, 114, grad=rad_grad(480, 126, 240, "#FFF7DE", "#E88260", 0.52, 0.0))
    c.cirrus_streak(196, 22, 186, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(732, 20, 194, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(304, 42, 148, 13, "#665E96", "#D28294", "#FFE2BA", a=0.38, seed=13)
    c.cumulus_bank(686, 38, 158, 14, "#5A548E", "#C47E92", "#FAD6B2", a=0.36, seed=31)
    mx, my = 868.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 277 + (i % 5) * 41 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Enclosing cream Boulevard Saint-Germain pastel buildings flanking the Abbey square
    for bx_r, bw_r, bh_r, wall_c in [
        (232, 82, 88, "#EEE2CC"),
        (314, 72, 96, "#E2D6C4"),
        (574, 72, 94, "#EDE0CA"),
        (646, 82, 86, "#DCD2C2"),
    ]:
        top_r = gy - bh_r
        c.rect("far_horizon", bx_r, top_r, bw_r, bh_r, wall_c)
        c.poly("far_horizon", [(bx_r, top_r), (bx_r + 8, top_r - 14), (bx_r + bw_r - 8, top_r - 14), (bx_r + bw_r, top_r)], "#566476")
        c.rect("far_horizon", bx_r + 14, top_r - 20, 8, 7, "#C8BEB0")
        for ry in range(int(top_r) + 12, int(gy) - 24, 22):
            for wx_r in range(bx_r + 12, bx_r + bw_r - 14, 19):
                c.rect("far_horizon", wx_r, ry, 9, 13, "#2A3846")
                c.rect("far_horizon", wx_r - 1.2, ry + 9.5, 11.4, 1.2, "#242C30")
                if ((wx_r // 19) + (ry // 22)) % 2 == 0 and not (242 <= wx_r <= 278 or 682 <= wx_r <= 718):
                    c.rect("lit_night", wx_r + 1.0, ry + 1.0, 7.0, 11.0, "#FFE29C", a=0.72)

    # HERO LANDMARK: ABBAYE DE SAINT-GERMAIN-DES-PRÉS (cx=480)!
    cx = 480.0
    # Wide Romanesque stone nave wings flanking the belltower
    c.rect("mid_landmark", cx - 96, 146, 192, gy - 146, grad=lin_grad(cx - 96, 146, cx + 96, 146, "#E8DAC2", "#B6A68E"))
    c.poly("mid_landmark", [(cx - 98, 146), (cx - 72, 130), (cx + 72, 130), (cx + 98, 146)], "#4C5E74")
    for wx_n in (cx - 76, cx - 54, cx + 42, cx + 64):
        c.path("mid_landmark", f"M{wx_n},{gy - 28}L{wx_n},{gy - 58}Q{wx_n + 6},{gy - 66},{wx_n + 12},{gy - 58}L{wx_n + 12},{gy - 28}Z", "#2E303A")
        c.path("lit_night", f"M{wx_n + 1.4},{gy - 30}L{wx_n + 1.4},{gy - 56}Q{wx_n + 6},{gy - 62},{wx_n + 10.6},{gy - 56}L{wx_n + 10.6},{gy - 30}Z", "#FFE29A", a=0.76)

    # Towering central Romanesque limestone belltower!
    c.rect("mid_landmark", cx - 32, 68, 64, gy - 68, grad=lin_grad(cx - 32, 68, cx + 32, 68, "#EFE2CA", "#BAAB92"))
    for ay in range(76, int(gy) - 8, 9):
        c.rect("mid_landmark", cx - 30, ay, 60, 0.8, "#8C7D68", a=0.22)
    for fi_n in range(60):
        c.rect("mid_landmark", cx - 92 + ((fi_n * 31) % 180), 150 + ((fi_n * 17) % 66), 4.6, 1.8, "#FAF4E6" if fi_n % 2 else "#8C7C66", a=0.28)
    for bx_s in (cx - 94, cx - 34, cx + 32, cx + 92):
        c.rect("mid_landmark", bx_s, 146, 2.4, gy - 146, "#8C7D68", a=0.45)
    for fi_t in range(44):
        c.rect("mid_landmark", cx - 28 + ((fi_t * 17) % 52), 74 + ((fi_t * 13) % 136), 4.2, 1.8, "#FAF4E6" if fi_t % 2 else "#8C7C66", a=0.28)
    for sy_t in (68, 108, 146):
        c.rect("mid_landmark", cx - 34, sy_t, 68, 3.8, "#FAF2E2")
    # Upper double-belfry Romanesque arches
    for bx_a in (cx - 18, cx + 4):
        c.path("mid_landmark", f"M{bx_a},102L{bx_a},79Q{bx_a + 7},72,{bx_a + 14},79L{bx_a + 14},102Z", "#2B2D36")
        c.path("lit_night", f"M{bx_a + 1.6},100L{bx_a + 1.6},80Q{bx_a + 7},75,{bx_a + 12.4},80L{bx_a + 12.4},100Z", "#FFE298", a=0.68)
    # Recessed abbey portal archway
    c.path("mid_landmark", f"M{cx - 14},{gy}L{cx - 14},{gy - 30}Q{cx},{gy - 42},{cx + 14},{gy - 30}L{cx + 14},{gy}Z", "#382822")
    c.path("lit_night", f"M{cx - 10},{gy}L{cx - 10},{gy - 28}Q{cx},{gy - 37},{cx + 10},{gy - 28}L{cx + 10},{gy}Z", "#FFD888", a=0.72)
    # Glowing belltower clock face (dark hands re-asserted on lit_night!)
    for ln_c in ("mid_landmark", "lit_night"):
        c.ellipse(ln_c, cx, 127, 9.5, 9.5, "#4A3A2E" if ln_c == "mid_landmark" else "#362820")
        c.ellipse(ln_c, cx, 127, 7.8, 7.8, "#FFF8E4" if ln_c == "mid_landmark" else "#FFEAA6")
        c.poly(ln_c, [(cx - 0.8, 127), (cx - 0.8, 121.2), (cx + 0.8, 121.2), (cx + 0.8, 127)], "#242428")
        c.poly(ln_c, [(cx, 126.2), (cx + 5.0, 126.2), (cx + 5.0, 127.8), (cx, 127.8)], "#242428")
        c.ellipse(ln_c, cx, 127, 1.3, 1.3, "#242428")
    # Steep blue-slate conical spire & cross finial
    c.poly("mid_landmark", [(cx - 35, 68), (cx, 18), (cx + 35, 68)], grad=lin_grad(cx - 32, 18, cx + 32, 68, "#566C84", "#2E3C4E"))
    c.rect("mid_landmark", cx - 0.9, 8, 1.8, 12, "#E8C46A")
    c.rect("mid_landmark", cx - 4.0, 11.5, 8.0, 1.6, "#E8C46A")


def _draw_literary_cafes(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for bx, bw, btop, w_hi, w_lo, awc, is_left in [
        (6.0, 224.0, 76.0, "#F4E8D4", "#CEC0A8", "#2B5E48", True),
        (730.0, 224.0, 78.0, "#EFE0CA", "#C9B8A0", "#8E2834", False),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        for fi in range(60):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 210), btop + 10 + ((fi * 17) % 128), 4.0, 1.3, "#FFF9EE" if fi % 2 else "#8A7E74", a=0.25)
        c.poly("mid_architecture", [(bx - 2, btop), (bx + 12, btop - 22), (bx + bw - 12, btop - 22), (bx + bw + 2, btop)], grad=lin_grad(bx, btop - 22, bx, btop, "#5A6C80", "#3A4858"))
        for dx_m in (bx + 36, bx + 100, bx + 164):
            c.path("mid_architecture", f"M{dx_m},{btop - 11}Q{dx_m + 12},{btop - 22},{dx_m + 24},{btop - 11}L{dx_m + 24},{btop}L{dx_m},{btop}Z", "#EAE0CC")
            c.rect("mid_architecture", dx_m + 4.5, btop - 11, 15, 10, "#2A3846")
            c.rect("lit_night", dx_m + 5.5, btop - 10, 13, 8.2, "#FFE29C", a=0.76)
        c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#FAF4E8", "#FFFDF6", "#9A8E80")
        for wy in (btop + 16, btop + 56):
            for wx in (bx + 22, bx + 92, bx + 162):
                c.rect("mid_architecture", wx - 2, wy - 2, 40, 34, "#FAF4E8")
                c.rect("mid_architecture", wx, wy, 36, 30, "#243442")
                c.rect("mid_architecture", wx + 17.4, wy, 1.2, 30, "#4A5C68", a=0.78)
                c.rect("lit_night", wx + 1.4, wy + 1.4, 33.2, 27.2, "#FFE29C", a=0.80)
                c.rect("lit_night", wx + 17.4, wy + 1.0, 1.2, 28, "#362820", a=0.88)
                if wy == btop + 16:
                    for fi_g, fcol in enumerate(["#E04E72", "#F2CE42", "#E87A48", "#3E764A"]):
                        c.ellipse("mid_architecture", wx + 5 + fi_g * 8.5, wy + 29, 3.0, 2.4, fcol)
            c.rect("mid_architecture", bx + 6, wy + 22, bw - 12, 1.5, "#222A30")
            c.rect("mid_architecture", bx + 6, wy + 31, bw - 12, 2.2, "#222A30")
            for b_i in range(0, int(bw - 14), 8):
                c.rect("mid_architecture", bx + 8 + b_i, wy + 22, 1.2, 9.5, "#222A30")
        # Brass fascia bar & iconic Café de Flore / Les Deux Magots storefronts
        c.rect("mid_architecture", bx + 10, gy - 72, bw - 20, 4.0, "#E4BE5E")
        c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
        c.rect("mid_architecture", bx + 14, gy - 52, bw - 28, 38, "#624834")
        c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.74)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, awc if ln == "mid_architecture" else "#1E1818")
            if is_left:
                for pi, pcol in enumerate(["#E8A64E", "#D68240", "#F2CE74", "#C86832"]):
                    c.ellipse(ln, bx + 32 + pi * 22, gy - 22, 6.2, 3.8, pcol)
            else:
                for bi in range(11):
                    c.rect(ln, bx + 22 + bi * 10, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C84B3E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
            c.rect(ln, bx + 150, gy - 48, 28, 34, awc)
            c.rect(ln, bx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        for lp_x in (bx + 44, bx + 88, bx + 132):
            c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 14, 10, awc, "#FAF4E4", "#1B1818")


def _draw_boulevard_street(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#ADA69C", "#726C66"))
    stone_cols = ["#BCB6AC", "#9A948C", "#CAC4B8", "#868078"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.0, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.6, "#F4EFE4", a=0.25)
            x_cur += w
            idx += 1
    for i in range(420):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6EFE4" if i % 2 else "#423E38", a=0.20)

    # Classic outdoor rattan bistro terrace tables, chairs & Square Laurent-Prache hedge
    c.rect("mid_water", 306, gy - 12, 84, 12, "#2F6644", rx=3.0)
    c.rect("mid_water", 570, gy - 12, 84, 12, "#2F6644", rx=3.0)
    for tx_c in (202, 328, 632, 756):
        c.rect("near_street", tx_c - 10, gy - 14, 20, 2.2, "#FAF2E4")
        c.rect("near_street", tx_c - 1.1, gy - 12, 2.2, 12, "#243030")
        c.rect("near_street", tx_c - 5.5, gy - 0.8, 11, 1.5, "#243030")
        c.ellipse("lit_night", tx_c, gy - 15.5, 1.6, 1.8, "#FFF2BA", a=0.92)
        for ch_d in (-15, 11):
            c.rect("near_street", tx_c + ch_d, gy - 9.5, 4.8, 1.6, "#9A6642")
            c.rect("near_street", tx_c + ch_d + (0 if ch_d < 0 else 3.4), gy - 16, 1.4, 16, "#243030")

    c.botanical_tree(258, gy, 118, 29, 21, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=17)
    c.botanical_tree(702, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=31)

    for lx in (232, 384, 576, 728):
        c.rect("near_street", lx - 1.7, 152, 3.4, gy - 152, "#243430")
        c.poly("near_street", [(lx - 5.2, 152), (lx + 5.2, 152), (lx + 3.8, 156), (lx - 3.8, 156)], "#243430")
        c.poly("near_street", [(lx - 4.2, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.2, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#243430")
        c.ellipse("lit_night", lx, 148, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 8, 154), (lx + 8, 154), (lx + 30, gy + 28), (lx - 30, gy + 28)], "#FFD888", a=0.14)


def build_saint_germain() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "fr/paris/saint_germain",
        "Saint-Germain",
        "Romanesque Abbey · Literary Cafés · Boulevard Terrace",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_abbey(c)
    _draw_literary_cafes(c)
    _draw_boulevard_street(c)
    return c.to_scene_dict()
