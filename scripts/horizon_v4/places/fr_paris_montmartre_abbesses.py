"""#108 Abbesses, Montmartre, Paris — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Guimard Métro, Carousel & Rue des Abbesses:
  - Romantic Parisian peach-rose-to-indigo dusk sky with cirrus streaks,
    pastel cumulus, crescent moon & 32 twinkling stars
  - Hero centerpiece: Iconic Hector Guimard Art Nouveau ABBESSES MÉTRO
    canopy with sweeping forest-green cast-iron dragonfly ribs, glowing
    amber-cream fan glass roof, whiplash-curved twin globe stems & tiled
    descend stairway!
  - Background landmark: Red-brick Art Nouveau Église Saint-Jean de
    Montmartre rising beside the Square Jehan-Rictus chestnut trees &
    vintage crimson-and-cream striped Montmartre carousel roof!
  - Flanking Rue des Abbesses facades: Cobalt-trimmed Boulangerie with
    mansard dormers & dusty terracotta Fleuriste with overflowing flower
    buckets outside!
  - Foreground: Granite Montmartre pavés, sculpted chestnut trees, green
    Parisian park bench & glowing lampadaires!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_abbesses_square(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1C295A", "#FFB27A", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 140, grad=lin_grad(0, 52, 0, 198, "#D66E6E", "#FFE6AC", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 240, 114, grad=rad_grad(480, 128, 240, "#FFF7DE", "#E88260", 0.52, 0.0))
    c.cirrus_streak(196, 22, 186, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(732, 20, 194, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(304, 42, 148, 13, "#665E96", "#D28294", "#FFE2BA", a=0.38, seed=19)
    c.cumulus_bank(686, 38, 158, 14, "#5A548E", "#C47E92", "#FAD6B2", a=0.36, seed=37)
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
        sx = 20 + ((i * 271 + (i % 5) * 41 + 17) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Background Place des Abbesses pastel rowhouses + Église Saint-Jean red-brick belltower!
    for bx_r, bw_r, bh_r, wall_c in [
        (232, 76, 94, "#F0DEC6"),
        (308, 72, 102, "#E4D8CC"),
        (580, 74, 98, "#EED8C8"),
        (654, 74, 92, "#DCE0D4"),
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

    # Red-brick Art Nouveau Église Saint-Jean de Montmartre rising behind the Métro canopy!
    ex = 480.0
    c.rect("mid_landmark", ex - 54, 96, 108, gy - 96, grad=lin_grad(ex - 54, 96, ex + 54, 96, "#C05A46", "#82362B"))
    # Stepped Art Nouveau gable & turquoise glazed ceramic mosaic frieze
    c.poly("mid_landmark", [(ex - 54, 96), (ex - 26, 80), (ex + 26, 80), (ex + 54, 96)], "#B45240")
    c.rect("mid_landmark", ex - 55, 96, 110, 4.0, "#468C84")
    for ti_s in range(9):
        c.poly("mid_landmark", [(ex - 44 + ti_s * 11, 106), (ex - 39 + ti_s * 11, 102), (ex - 34 + ti_s * 11, 106), (ex - 39 + ti_s * 11, 110)], "#4EA096" if ti_s % 2 else "#E8C466")
    # Flanking slender Art Nouveau corner brick turrets w/ copper caps
    for tx_s in (ex - 50, ex + 50):
        c.rect("mid_landmark", tx_s - 6.5, 76, 13, gy - 76, "#A44638")
        c.poly("mid_landmark", [(tx_s - 8, 76), (tx_s, 60), (tx_s + 8, 76)], "#4C887E")
    # Tall pointed Art Nouveau arched stained-glass lancets flanking center
    for lx_j in (ex - 34, ex + 20):
        c.path("mid_landmark", f"M{lx_j},150L{lx_j},122Q{lx_j + 7},112,{lx_j + 14},122L{lx_j + 14},150Z", "#26323C")
        c.path("lit_night", f"M{lx_j + 1.5},148L{lx_j + 1.5},123Q{lx_j + 7},115,{lx_j + 12.5},123L{lx_j + 12.5},148Z", "#FFD888", a=0.72)
    for fi_c in range(48):
        c.rect("mid_landmark", ex - 44 + ((fi_c * 23) % 88), 112 + ((fi_c * 13) % 68), 4.6, 1.8, "#D4725E" if fi_c % 2 else "#662820", a=0.32)
    # Central belltower with turquoise ceramic rose medallion & copper spire
    c.rect("mid_landmark", ex - 22, 54, 44, 44, grad=lin_grad(ex - 22, 54, ex + 22, 54, "#C6624C", "#8A3C30"))
    c.rect("mid_landmark", ex - 23, 54, 46, 3.2, "#4EA096")
    c.poly("mid_landmark", [(ex - 26, 54), (ex, 30), (ex + 26, 54)], "#4A7E76")
    c.rect("mid_landmark", ex - 0.9, 20, 1.8, 12, "#D8B664")
    c.ellipse("mid_landmark", ex, 76, 11, 11, "#3E7A78")
    c.ellipse("mid_landmark", ex, 76, 7.2, 7.2, "#F2CE62")
    c.ellipse("lit_night", ex, 76, 7.6, 7.6, "#FFE6A0", a=0.88)

    # Vintage crimson-and-cream striped Montmartre Carousel canopy peeking right of Métro (x=598)!
    cx_k = 598.0
    c.rect("mid_landmark", cx_k - 32, gy - 26, 64, 26, "#4A2E26")
    for ci_k in range(5):
        c.rect("mid_landmark", cx_k - 26 + ci_k * 12, gy - 24, 2.0, 22, "#E8C66A")
    for si_k in range(8):
        x0 = cx_k - 36 + si_k * 9.0
        c.poly("mid_landmark", [(x0, gy - 26), (cx_k, gy - 48), (x0 + 9.0, gy - 26)], "#C83E40" if si_k % 2 else "#FAF2E2")
    for li_k in range(7):
        c.ellipse("lit_night", cx_k - 30 + li_k * 10, gy - 26, 1.8, 1.8, "#FFF4C4", a=0.95)
    c.glow_halo(cx_k, gy - 24, 18, "#FFE296", "#E89242", 0.24)

    # Lush emerald Square Jehan-Rictus garden backdrop
    c.path("mid_water", f"M224,{gy}Q356,168,480,170Q604,168,736,{gy}Z", "#3B6644", a=0.88)
    for i in range(60):
        c.ellipse("mid_water", 236 + ((i * 39) % 488), 178 + ((i * 9) % 28), 10.0, 5.8, "#2C5638" if i % 2 else "#4E8250", a=0.90)

    # HERO CENTERPIECE: Hector Guimard Art Nouveau ABBESSES MÉTRO CANOPY (cx=480)!
    mx_c = 480.0
    # Tiled green-iron descending stairwell enclosure
    c.rect("near_street", mx_c - 64, gy - 28, 128, 28, "#2F5E48", rx=2.0)
    c.rect("near_street", mx_c - 58, gy - 22, 116, 22, "#1D322B")
    # Inner white-tile stairwell glow at Blue Hour
    c.rect("lit_night", mx_c - 54, gy - 20, 108, 18, "#FFE49E", a=0.58)
    for px_m in (mx_c - 62, mx_c - 22, mx_c + 22, mx_c + 62):
        c.rect("near_street", px_m - 2.4, gy - 58, 4.8, 58, "#2F6650")
    # Sweeping translucent amber-cream dragonfly fan glass canopy!
    c.path(
        "near_street",
        f"M{mx_c - 78},{gy - 52}Q{mx_c},{gy - 84},{mx_c + 78},{gy - 52}L{mx_c + 68},{gy - 46}Q{mx_c},{gy - 70},{mx_c - 68},{gy - 46}Z",
        grad=lin_grad(mx_c - 76, gy - 82, mx_c + 76, gy - 46, "#F6E2A8", "#C8D6B4"),
        a=0.92,
    )
    c.path(
        "lit_night",
        f"M{mx_c - 74},{gy - 51}Q{mx_c},{gy - 80},{mx_c + 74},{gy - 51}L{mx_c + 66},{gy - 47}Q{mx_c},{gy - 68},{mx_c - 66},{gy - 47}Z",
        "#FFE69E",
        a=0.72,
    )
    # Sculpted Guimard green iron roof ribs, radial dragonfly mullions & Métropolitain plaque
    c.path("near_street", f"M{mx_c - 80},{gy - 51}Q{mx_c},{gy - 86},{mx_c + 80},{gy - 51}L{mx_c + 78},{gy - 48}Q{mx_c},{gy - 82},{mx_c - 78},{gy - 48}Z", "#2B5E48")
    for rib_o in (-52, -32, -14, 0, 14, 32, 52):
        t_r = (rib_o + 74) / 148.0
        mt_r = 1.0 - t_r
        y_top_r = mt_r * mt_r * (gy - 51) + 2 * mt_r * t_r * (gy - 84) + t_r * t_r * (gy - 51)
        y_bot_r = mt_r * mt_r * (gy - 46) + 2 * mt_r * t_r * (gy - 70) + t_r * t_r * (gy - 46)
        c.rect("near_street", mx_c + rib_o - 0.8, y_top_r, 1.6, y_bot_r - y_top_r + 1, "#2B5E48", a=0.88)
    c.rect("near_street", mx_c - 34, gy - 48, 68, 9.5, "#E8BA54", rx=1.4)
    c.rect("near_street", mx_c - 32, gy - 46, 64, 5.5, "#24302C")
    # Whiplash twin Art Nouveau red-amber globe stems!
    for sx_g, dir_s in [(mx_c - 58, -1), (mx_c + 58, 1)]:
        c.path("near_street", f"M{sx_g},{gy - 28}Q{sx_g + dir_s * 10},{gy - 66},{sx_g + dir_s * 2},{gy - 86}L{sx_g + dir_s * 5},{gy - 86}Q{sx_g + dir_s * 14},{gy - 66},{sx_g + 4},{gy - 28}Z", "#2B5E48")
        c.ellipse("near_street", sx_g + dir_s * 4, gy - 88, 5.2, 5.8, "#E86C4A")
        c.ellipse("lit_night", sx_g + dir_s * 4, gy - 88, 5.8, 6.4, "#FFAE72", a=0.96)
        c.glow_halo(sx_g + dir_s * 4, gy - 88, 18, "#FFB878", "#E85E42", 0.34)


def _draw_rue_des_abbesses(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for bx, bw, btop, w_hi, w_lo, awc, is_left in [
        (6.0, 224.0, 78.0, "#F2E6D4", "#CCBFA8", "#2B4C74", True),
        (730.0, 224.0, 80.0, "#EABEA8", "#C49680", "#3B6C52", False),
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
            c.rect("mid_architecture", bx + 6, wy + 22, bw - 12, 1.5, "#222A30")
            c.rect("mid_architecture", bx + 6, wy + 31, bw - 12, 2.2, "#222A30")
            for b_i in range(0, int(bw - 14), 8):
                c.rect("mid_architecture", bx + 8 + b_i, wy + 22, 1.2, 9.5, "#222A30")
        c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
        c.rect("mid_architecture", bx + 14, gy - 52, bw - 28, 38, "#624834")
        c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.74)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, awc if ln == "mid_architecture" else "#201818")
            if is_left:
                for pi, pcol in enumerate(["#E8A64E", "#D68240", "#F2CE74", "#C86832"]):
                    c.ellipse(ln, bx + 32 + pi * 22, gy - 22, 6.2, 3.8, pcol)
            else:
                for fi_b, fcol in enumerate(["#E04E72", "#F2CE42", "#F47E4E", "#8A5EC2", "#E04E72"]):
                    c.ellipse(ln, bx + 28 + fi_b * 20, gy - 22, 5.2, 4.5, fcol)
            c.rect(ln, bx + 150, gy - 48, 28, 34, awc)
            c.rect(ln, bx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        for lp_x in (bx + 44, bx + 88, bx + 132):
            c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 14, 10, awc, "#FAF4E4", "#1A1818")

    # Overflowing sidewalk flower buckets outside Fleuriste (right!)
    for fx_b, bcol in [(746, "#E04E72"), (764, "#F2CE42"), (782, "#B258A4")]:
        c.poly("near_street", [(fx_b - 6, gy), (fx_b + 6, gy), (fx_b + 7.5, gy - 11), (fx_b - 7.5, gy - 11)], "#8A6242")
        c.ellipse("near_street", fx_b, gy - 14, 7.2, 4.8, "#3E764A")
        c.ellipse("near_street", fx_b - 2, gy - 17, 2.6, 2.2, bcol)
        c.ellipse("near_street", fx_b + 3, gy - 16, 2.4, 2.0, bcol)


def _draw_abbesses_square(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#ADA69C", "#706A64"))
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

    c.rect("near_street", 306, gy - 11, 38, 2.8, "#2F6652", rx=0.8)
    c.rect("near_street", 306, gy - 16, 38, 2.8, "#387860", rx=0.8)
    c.rect("near_street", 309, gy - 16, 2.4, 16, "#243030")
    c.rect("near_street", 338, gy - 16, 2.4, 16, "#243030")

    c.botanical_tree(258, gy, 118, 29, 21, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=17)
    c.botanical_tree(702, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=29)

    for lx in (232, 384, 576, 728):
        c.rect("near_street", lx - 1.7, 152, 3.4, gy - 152, "#243430")
        c.poly("near_street", [(lx - 5.2, 152), (lx + 5.2, 152), (lx + 3.8, 156), (lx - 3.8, 156)], "#243430")
        c.poly("near_street", [(lx - 4.2, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.2, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#243430")
        c.ellipse("lit_night", lx, 148, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 8, 154), (lx + 8, 154), (lx + 30, gy + 28), (lx - 30, gy + 28)], "#FFD888", a=0.14)


def build_abbesses() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "fr/paris/montmartre/abbesses",
        "Abbesses",
        "Guimard Métro · Carousel · St-Jean Church · Fleuriste",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_abbesses_square(c)
    _draw_rue_des_abbesses(c)
    _draw_abbesses_square(c)
    return c.to_scene_dict()
