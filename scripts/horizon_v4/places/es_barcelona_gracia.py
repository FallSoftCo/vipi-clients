"""#102 Gràcia, Barcelona — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Plaça de la Vila de Gràcia & Festes (shard-03):
  - Warm Mediterranean golden-peach-to-indigo dusk sky with cirrus streaks,
    pastel cumulus, crescent moon & 32 stars
  - Hero centerpiece: Iconic TORRE DEL RELLOTGE octagonal stone & brick
    clock tower rising from the center of Plaça de la Vila de Gràcia with
    luminous four-sided clock (crisp dark hands day & night!), wrought-iron
    bell-cage cupola & brass bell!
  - Signature bohemian spirit: Colorful Catalan FESTES DE GRÀCIA pennant
    garlands & glowing paper fairy bulbs swooping across the square!
  - Flanking bohemian townhouses: butter-yellow Vermutería with crimson
    scalloped awning & sage-and-peach Llibreria/Ceramics shop with terrace
    umbrella, café bistro tables, potted geraniums & overflowing balconies!
  - Foreground: Warm sandy-limestone plaza pavers, sculpted London plane
    trees, wooden park bench & vintage twin-globe streetlamps!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_clock_tower(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1F2B60", "#FFB278", 0.0, 0.96))
    c.rect("sky_haze", 0, 54, PLACE_VB_W, 138, grad=lin_grad(0, 54, 0, 198, "#DC746A", "#FFE6AA", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 244, 114, grad=rad_grad(480, 128, 244, "#FFF7DC", "#EC865C", 0.52, 0.0))
    c.cirrus_streak(204, 22, 184, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(734, 20, 192, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(310, 42, 144, 13, "#6A6098", "#D48496", "#FFE2B8", a=0.36, seed=11)
    c.cumulus_bank(684, 38, 156, 14, "#5E5890", "#C68296", "#FAD6B2", a=0.34, seed=31)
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
        sx = 20 + ((i * 239 + (i % 5) * 41 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Continuous enclosing Gràcia plaza townhouses (including behind the Clock Tower!)
    for bx_r, bw_r, bh_r, wall_c, sh_c in [
        (234, 82, 92, "#F2D4B0", "#3B6652"),
        (316, 78, 102, "#E4B8A4", "#325670"),
        (394, 62, 86, "#E8D0A8", "#8A4638"),
        (504, 64, 88, "#D4C4D8", "#3B6652"),
        (568, 76, 98, "#D4DEC6", "#8E4438"),
        (644, 84, 90, "#EFE0C4", "#3D6270"),
    ]:
        top_r = gy - bh_r
        c.rect("far_horizon", bx_r, top_r, bw_r, bh_r, wall_c)
        c.rect("far_horizon", bx_r - 2, top_r - 2, bw_r + 4, 4.0, "#FAF2E4")
        c.poly("far_horizon", [(bx_r - 1, top_r - 2), (bx_r + 8, top_r - 10), (bx_r + bw_r - 8, top_r - 10), (bx_r + bw_r + 1, top_r - 2)], "#A45A46", a=0.82)
        c.rect("far_horizon", bx_r + 12, top_r - 16, 7, 8, "#8A5444")
        for ry in range(int(top_r) + 12, int(gy) - 22, 24):
            for wx_r in range(bx_r + 12, bx_r + bw_r - 16, 22):
                c.rect("far_horizon", wx_r - 3.5, ry, 3.2, 16, sh_c)
                c.rect("far_horizon", wx_r + 11.3, ry, 3.2, 16, sh_c)
                c.rect("far_horizon", wx_r, ry, 11, 16, "#2A3846")
                c.rect("far_horizon", wx_r - 1.5, ry + 11.5, 14, 1.3, "#262C30")
                c.rect("far_horizon", wx_r - 1.5, ry + 15.2, 14, 1.4, "#262C30")
                if ((wx_r // 22) + (ry // 24)) % 2 == 0 and not (242 <= wx_r <= 278 or 682 <= wx_r <= 718):
                    c.rect("lit_night", wx_r + 1.2, ry + 1.2, 8.6, 13.6, "#FFE29C", a=0.72)

    # HERO CENTERPIECE: TORRE DEL RELLOTGE (Gràcia Octagonal Clock Tower, cx=480)
    cx = 480.0
    # Warm stone & brick octagonal base & shaft
    c.rect("mid_landmark", cx - 28, 128, 56, gy - 128, grad=lin_grad(cx - 28, 128, cx + 28, 128, "#E2BE96", "#A68262"))
    c.rect("mid_landmark", cx - 24, 72, 48, 58, grad=lin_grad(cx - 24, 72, cx + 24, 72, "#E8C8A0", "#AE8866"))
    # Subtle side facets suggesting the iconic octagonal silhouette
    c.rect("mid_landmark", cx - 24, 72, 9, 58, "#F2D4B0", a=0.52)
    c.rect("mid_landmark", cx + 15, 72, 9, 58, "#7D5E44", a=0.40)
    # Stone string courses & weathering flecks
    for sy_t in (128, 168, 72):
        c.rect("mid_landmark", cx - 30 if sy_t >= 128 else cx - 26, sy_t, 60 if sy_t >= 128 else 52, 4.0, "#FAF2E2")
    for fi in range(44):
        rx_t = cx - 20 + ((fi * 17) % 38)
        ry_t = 132 + ((fi * 13) % 86)
        c.rect("mid_landmark", rx_t, ry_t, 4.2, 1.8, "#F2D8B8" if fi % 2 else "#7A5A42", a=0.30)
    # Recessed lower arched plaza doorway
    c.path("mid_landmark", f"M{cx - 10},{gy}L{cx - 10},{gy - 26}Q{cx},{gy - 35},{cx + 10},{gy - 26}L{cx + 10},{gy}Z", "#3B2820")
    c.ellipse("lit_night", cx, gy - 20, 2.8, 3.0, "#FFE498", a=0.90)
    c.glow_halo(cx, gy - 20, 12, "#FFE296", "#E89242", 0.24)
    # Glowing circular Clock Face (dark hands re-asserted on lit_night!)
    for ln_c in ("mid_landmark", "lit_night"):
        c.ellipse(ln_c, cx, 94, 11.5, 11.5, "#4E3A2E" if ln_c == "mid_landmark" else "#382820")
        c.ellipse(ln_c, cx, 94, 9.6, 9.6, "#FFF7E2" if ln_c == "mid_landmark" else "#FFEAA6")
        c.poly(ln_c, [(cx - 0.8, 94), (cx - 0.8, 87), (cx + 0.8, 87), (cx + 0.8, 94)], "#242428")
        c.poly(ln_c, [(cx, 93.2), (cx + 6.0, 93.2), (cx + 6.0, 94.8), (cx, 94.8)], "#242428")
        c.ellipse(ln_c, cx, 94, 1.4, 1.4, "#242428")
    c.glow_halo(cx, 94, 18, "#FFE8A8", "#F2A258", 0.28)
    # Iconic upper wrought-iron bell-cage cupola & brass bell
    c.rect("mid_landmark", cx - 18, 66, 36, 6, "#FAF2E2")
    for px_c in (cx - 14, cx - 5, cx + 5, cx + 14):
        c.rect("mid_landmark", px_c - 1.1, 44, 2.2, 23, "#262C30")
    c.path("mid_landmark", f"M{cx - 6.5},60Q{cx - 6},49,{cx},49Q{cx + 6},49,{cx + 6.5},60Z", "#D4A648")
    c.path("mid_landmark", f"M{cx - 16},44Q{cx},26,{cx + 16},44Z", "#262C30", a=0.88)
    c.rect("mid_landmark", cx - 0.9, 19, 1.8, 12, "#262C30")
    c.ellipse("mid_landmark", cx, 19, 2.2, 2.2, "#E8C05A")


def _draw_gracia_townhouses(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Butter-yellow Bohemian Vermutería & Café (x=6..234)
    lx, lw, ltop = 6.0, 228.0, 82.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#F4DDA4", "#D0B278"))
    for fi in range(68):
        c.rect("mid_architecture", lx + 6 + ((fi * 29) % 212), ltop + 8 + ((fi * 17) % 130), 4.0, 1.3, "#FFF4CE" if fi % 2 else "#967448", a=0.25)
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#FAF4E6", "#FFFBF2", "#9A7C52")
    for wx in (lx + 24, lx + 96, lx + 168):
        c.rect("mid_architecture", wx - 5.5, ltop + 18, 5.0, 32, "#386852")
        c.rect("mid_architecture", wx + 36.5, ltop + 18, 5.0, 32, "#386852")
        c.rect("mid_architecture", wx, ltop + 18, 36, 32, "#263646")
        c.rect("mid_architecture", wx + 17.4, ltop + 18, 1.2, 32, "#4A5C68", a=0.75)
        c.rect("lit_night", wx + 1.4, ltop + 19.4, 33.2, 29.2, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.4, ltop + 19.0, 1.2, 30, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 4, ltop + 40, 44, 1.5, "#243030")
        c.rect("mid_architecture", wx - 4, ltop + 49, 44, 2.2, "#243030")
        for bi, bcol in enumerate(["#E04E6E", "#F2CE42", "#E87A48", "#3E764A"]):
            c.ellipse("mid_architecture", wx + 5 + bi * 8.5, ltop + 47, 3.2, 2.6, bcol)
    c.rect("mid_architecture", lx + 12, gy - 54, lw - 24, 54, "#241D1B")
    c.rect("mid_architecture", lx + 14, gy - 52, lw - 28, 38, "#624834")
    c.rect("lit_night", lx + 14, gy - 52, lw - 28, 38, "#FFD888", a=0.74)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#8E2E2C" if ln == "mid_architecture" else "#5E1E1E")
        for pi, pcol in enumerate(["#E8A64E", "#D68240", "#F2CE74", "#C86832"]):
            c.ellipse(ln, lx + 30 + pi * 20, gy - 22, 6.2, 3.8, pcol)
        c.rect(ln, lx + 150, gy - 48, 28, 34, "#8E2E2C")
        c.rect(ln, lx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (lx + 44, lx + 88, lx + 132):
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 6, gy - 68, lw - 12, 14, 10, "#B83A36", "#FAF4E4", "#3E1414")

    # 2. Right: Sage-mint & cream Llibreria / Artisan Ceramics (x=726..954)
    rx, rw, rtop = 726.0, 228.0, 84.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#C8DCC8", "#9AB69C"))
    for fi in range(68):
        c.rect("mid_architecture", rx + 6 + ((fi * 29) % 212), rtop + 8 + ((fi * 17) % 130), 4.0, 1.3, "#E8F6E8" if fi % 2 else "#5E7C64", a=0.25)
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#FAF4E6", "#FFFBF2", "#627A66")
    for wx in (rx + 24, rx + 96, rx + 168):
        c.rect("mid_architecture", wx - 5.5, rtop + 18, 5.0, 32, "#B25842")
        c.rect("mid_architecture", wx + 36.5, rtop + 18, 5.0, 32, "#B25842")
        c.rect("mid_architecture", wx, rtop + 18, 36, 32, "#263646")
        c.rect("mid_architecture", wx + 17.4, rtop + 18, 1.2, 32, "#4A5C68", a=0.75)
        c.rect("lit_night", wx + 1.4, rtop + 19.4, 33.2, 29.2, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.4, rtop + 19.0, 1.2, 30, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 4, rtop + 40, 44, 1.5, "#243030")
        c.rect("mid_architecture", wx - 4, rtop + 49, 44, 2.2, "#243030")
    c.rect("mid_architecture", rx + 12, gy - 54, rw - 24, 54, "#241D1B")
    c.rect("mid_architecture", rx + 14, gy - 52, rw - 28, 38, "#5A4432")
    c.rect("lit_night", rx + 14, gy - 52, rw - 28, 38, "#FFD888", a=0.74)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#2B5E58" if ln == "mid_architecture" else "#1A3C38")
        for bi in range(11):
            c.rect(ln, rx + 22 + bi * 10, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C84B3E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
        c.rect(ln, rx + 150, gy - 48, 28, 34, "#2B5E58")
        c.rect(ln, rx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (rx + 44, rx + 88, rx + 132):
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 6, gy - 68, rw - 12, 14, 10, "#2B5E58", "#FAF4E4", "#152B28")

    # Terracotta mansard & dormer roof caps on flanking bohemian townhouses
    for mx_r, mw_r, mtop_r, rc_lo, rc_hi in [(6.0, 228.0, 82.0, "#8E4434", "#BC644C"), (726.0, 228.0, 84.0, "#46585A", "#687E80")]:
        c.poly("mid_architecture", [(mx_r - 2, mtop_r - 3), (mx_r + 14, mtop_r - 19), (mx_r + mw_r - 14, mtop_r - 19), (mx_r + mw_r + 2, mtop_r - 3)], grad=lin_grad(mx_r, mtop_r - 19, mx_r, mtop_r - 3, rc_hi, rc_lo))
        c.rect("mid_architecture", mx_r + 12, mtop_r - 20.5, mw_r - 24, 2.2, "#FAF2E4", a=0.72)
        for dx_m in (mx_r + 48, mx_r + mw_r - 74):
            c.rect("mid_architecture", dx_m, mtop_r - 13, 24, 11, "#F2E6D2")
            c.rect("mid_architecture", dx_m + 4, mtop_r - 11, 16, 8, "#2A3846")
            c.rect("lit_night", dx_m + 4.8, mtop_r - 10.2, 14.4, 6.4, "#FFE29C", a=0.76)

    # Swooping colorful FESTES DE GRÀCIA pennant garlands & glowing paper lanterns!
    garland_cols = ["#E85248", "#F4C244", "#3E9CA8", "#4EA874", "#E8823C", "#D65A8E", "#3E6EA8"]
    for x0, x1, y_sag in [(226, 456, 134), (504, 734, 134)]:
        c.path("near_street", f"M{x0},114Q{(x0 + x1) * 0.5},{y_sag},{x1},114L{x1},115.6Q{(x0 + x1) * 0.5},{y_sag + 1.6},{x0},115.6Z", "#382E2C", a=0.72)
        for fi in range(13):
            t = (fi + 0.5) / 13.0
            mt = 1.0 - t
            px = mt * mt * x0 + 2 * mt * t * ((x0 + x1) * 0.5) + t * t * x1
            py = mt * mt * 114 + 2 * mt * t * y_sag + t * t * 114
            c.poly("near_street", [(px - 5.2, py + 0.5), (px + 5.2, py + 0.5), (px, py + 11.5)], garland_cols[fi % len(garland_cols)], a=0.92)
            if fi % 2 == 0:
                c.ellipse("lit_night", px, py + 2.5, 2.4, 2.4, "#FFF5C4", a=0.96)
                c.glow_halo(px, py + 2.5, 7, "#FFE498", "#E89242", 0.24)


def _draw_gracia_plaza(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C2B29C", "#887A68"))
    stone_cols = ["#CFC0AA", "#B4A490", "#DACBB6", "#A49480"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 11.0, stone_cols[idx % len(stone_cols)], rx=2.0, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.6, "#F6EFE2", a=0.26)
            x_cur += w
            idx += 1
    for i in range(420):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F8F0E4" if i % 2 else "#4A423A", a=0.20)

    # Slatted wooden plaza bench & sunny café terrace umbrella + table
    for bx_s in (330, 594):
        c.rect("near_street", bx_s, gy - 11, 36, 2.8, "#7E5636", rx=0.8)
        c.rect("near_street", bx_s, gy - 16, 36, 2.8, "#946842", rx=0.8)
        c.rect("near_street", bx_s + 3, gy - 16, 2.4, 16, "#383632")
        c.rect("near_street", bx_s + 30.5, gy - 16, 2.4, 16, "#383632")
    # Terracotta café parasol, grounded bistro table, chairs & Clock Tower planters
    ux = 658.0
    c.rect("near_street", ux - 1.2, gy - 36, 2.4, 36, "#3A3634")
    c.path("near_street", f"M{ux - 24},{gy - 34}Q{ux},{gy - 48},{ux + 24},{gy - 34}Z", "#D45C42")
    c.rect("near_street", ux - 12, gy - 14, 24, 2.4, "#FAF2E4")
    c.rect("near_street", ux - 6.5, gy - 1.2, 13, 1.5, "#3A3634")
    for ch_x in (ux - 18, ux + 13):
        c.rect("near_street", ch_x, gy - 10, 5.2, 1.8, "#2B5E58")
        c.rect("near_street", ch_x + (0 if ch_x < ux else 3.8), gy - 17, 1.4, 17, "#2A3032")
    for ptx in (442, 518):
        c.poly("near_street", [(ptx - 5.5, gy), (ptx + 5.5, gy), (ptx + 7.5, gy - 10), (ptx - 7.5, gy - 10)], "#B85E42")
        c.ellipse("near_street", ptx, gy - 13, 6.5, 4.6, "#3E7648")
        c.ellipse("near_street", ptx - 2.5, gy - 15.5, 2.2, 2.0, "#E04E72")
        c.ellipse("near_street", ptx + 2.5, gy - 14.5, 2.0, 1.8, "#F2CE42")

    # Sculpted London plane trees framing the Clock Tower
    c.botanical_tree(260, gy, 118, 29, 21, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=23)
    c.botanical_tree(702, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=41)

    # Twin-globe Gràcia plaza streetlamps with warm Blue-Hour conical pools
    for lx in (232, 384, 576, 728):
        c.rect("near_street", lx - 1.7, 152, 3.4, gy - 152, "#242C30")
        c.poly("near_street", [(lx - 9, 152), (lx + 9, 152), (lx + 7, 155), (lx - 7, 155)], "#242C30")
        for dx_g in (-7.5, 7.5):
            c.ellipse("near_street", lx + dx_g, 148, 3.5, 3.8, "#FFF4CE")
            c.ellipse("lit_night", lx + dx_g, 148, 4.0, 4.3, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 17, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 10, 154), (lx + 10, 154), (lx + 32, gy + 26), (lx - 32, gy + 26)], "#FFD888", a=0.14)


def build_gracia() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "es/barcelona/gracia",
        "Gràcia",
        "Plaça de la Vila · Clock Tower · Festes Garlands · Vermutería",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_clock_tower(c)
    _draw_gracia_townhouses(c)
    _draw_gracia_plaza(c)
    return c.to_scene_dict()
