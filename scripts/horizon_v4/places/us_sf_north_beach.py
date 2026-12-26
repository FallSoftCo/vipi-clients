"""#074 San Francisco · North Beach — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Coit Tower, Sts. Peter & Paul & Italian Cafés (shard-02!):
  - Luminous California golden-rose-indigo twilight w/ sun shafts, wispy fog,
    crescent moon, drifting gulls & 32 Blue Hour stars
  - DUAL HERO LANDMARKS:
      1) Fluted white Art Deco COIT TOWER atop wooded Telegraph Hill cypress
         slopes (recessed observation loggia arches & warm amber uplight!)
      2) Gleaming white twin-spire SAINTS PETER AND PAUL CHURCH overlooking
         Washington Square Park (conical spires, rose window, glowing portals!)
  - Left Row: Warm parchment-cream & charcoal HISTORIC CORNER BOOKSHOP (City
    Lights spirit w/ bookshelf rows day & night!) + terracotta Italian CAFFÈ
    (red-white-green awning, brass espresso bar & marble bistro table!)
  - Right Row: Ochre-cream TRATTORIA (Juliet balconies, Edison festoons, wine
    bottles & artisan hearth loaves!) + burnt-sienna brick PASTICCERIA!
  - Foreground: Washington Square cypress trees, cast-iron SF acorn lamps,
    marble bistro tables, A-frame & hand-laid granite promenade (780 flecks!)
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_coit_and_church(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 182, grad=lin_grad(0, 0, 0, 182, "#283164", "#FFB88A", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 120, grad=lin_grad(0, 62, 0, 182, "#DC7170", "#FFE0A4", 0.0, 0.34))
    c.ellipse("sky_haze", 476, 124, 194, 124, grad=rad_grad(476, 124, 194, "#FFF5D6", "#EC8260", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(380, 48, -22, 0.08), (476, 94, 0, 0.11), (574, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 178, sx + tilt, 0, "#FFE4B6", "#FFE4B6", a0, 0.0),
        )
    c.cirrus_streak(188, 22, 188, 3.0, "#FFE6CC", 0.30)
    c.cirrus_streak(732, 20, 196, 3.2, "#F5C6D4", 0.28)
    c.cumulus_bank(326, 46, 152, 14, "#686296", "#D08494", "#FFE0B8", a=0.38, seed=11)
    c.cumulus_bank(668, 42, 158, 14, "#605A8E", "#C27E92", "#FAD4B0", a=0.34, seed=43)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(362, 50, 0.64), (386, 42, 0.52), (596, 46, 0.62)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 213 + (i % 5) * 47 + 19) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Wooded TELEGRAPH HILL cypress ridge + Filbert Steps cottages + wispy fog ribbon!
    c.path("far_horizon", "M290,234Q356,142,410,148Q466,154,518,234Z", "#436150", a=0.96)
    for tx_c, ty_c, tr_c in [(348, 174, 10), (368, 162, 12), (446, 164, 11), (464, 176, 10), (382, 152, 9), (430, 152, 9)]:
        c.ellipse("far_horizon", tx_c, ty_c, tr_c, tr_c * 0.78, "#334F40", a=0.92)
    for hx_t, hy_t, hcol, rcol in [
        (360, 188, "#EFE4D2", "#8C5A48"), (436, 184, "#DFB2A2", "#5A4E5C"), (386, 198, "#C6D0CE", "#465864"),
    ]:
        c.rect("far_horizon", hx_t, hy_t, 16, 18, hcol, a=0.92)
        c.poly("far_horizon", [(hx_t - 1.5, hy_t), (hx_t + 8, hy_t - 6), (hx_t + 17.5, hy_t)], rcol, a=0.92)
        c.rect("far_horizon", hx_t + 4, hy_t + 4, 3.2, 4.0, "#3E4A56", a=0.80)
        c.rect("lit_night", hx_t + 4.3, hy_t + 4.3, 2.6, 3.4, "#FFE4A2", a=0.78)
        c.rect("far_horizon", hx_t + 10, hy_t + 4, 3.2, 4.0, "#3E4A56", a=0.80)
        c.rect("lit_night", hx_t + 10.3, hy_t + 4.3, 2.6, 3.4, "#FFE4A2", a=0.78)
    c.cirrus_streak(448, 154, 198, 5.4, "#F6F0EC", 0.22)

    # HERO LANDMARK 1 (cx=404): Fluted White Art Deco COIT TOWER atop Telegraph Hill!
    cx_t, base_t = 404.0, 154.0
    c.rect("mid_landmark", cx_t - 18, base_t - 10, 36, 12, "#DCD4C4")
    c.rect("mid_landmark", cx_t - 12.5, base_t - 90, 25, 82, grad=lin_grad(cx_t - 12.5, base_t - 90, cx_t + 12.5, base_t - 90, "#FAF4E8", "#CBC3B4"))
    for fx_o in (-8.5, -4.0, 0.5, 5.0):
        c.rect("mid_landmark", cx_t + fx_o, base_t - 88, 1.5, 76, "#B8B0A0", a=0.58)
    for fi in range(28):
        c.rect("mid_landmark", cx_t - 10 + ((fi * 7) % 19), base_t - 84 + ((fi * 17) % 68), 2.4, 1.2, "#FFFFFF" if fi % 2 else "#A49B8C", a=0.30)
    # Recessed top Art Deco observation loggia arches + warm amber uplight!
    c.rect("mid_landmark", cx_t - 13.5, base_t - 92, 27, 3.0, "#EFE8DA")
    for ox in (-8.0, -2.5, 3.0):
        c.rect("mid_landmark", cx_t + ox, base_t - 104, 4.0, 11.5, "#3E4A56", rx=1.8)
        c.rect("lit_night", cx_t + ox + 0.6, base_t - 102.8, 2.8, 9.4, "#FFE8A8", a=0.88)
    c.rect("mid_landmark", cx_t - 11.5, base_t - 107, 23, 3.4, "#FAF4E8")
    c.rect("mid_landmark", cx_t - 8.5, base_t - 112, 17, 5.2, "#EFE8DA")
    c.glow_halo(cx_t, base_t - 100, 22, "#FFEAB0", "#F0A858", 0.30)

    # HERO LANDMARK 2 (cx=548): Gleaming White Twin-Spire SAINTS PETER & PAUL CHURCH!
    cx_p, base_p = 548.0, gy - 4.0
    # Central nave body + Gothic rose wheel window w/ radial mullions + triple portals!
    c.rect("mid_landmark", cx_p - 46, base_p - 68, 92, 68, grad=lin_grad(cx_p - 46, base_p - 68, cx_p + 46, base_p - 68, "#FAF6EE", "#D4CEC2"))
    for fi in range(36):
        c.rect("mid_landmark", cx_p - 42 + ((fi * 23) % 82), base_p - 64 + ((fi * 13) % 54), 3.4, 1.2, "#FFFFFF" if fi % 2 else "#B4ACA0", a=0.28)
    c.poly("mid_landmark", [(cx_p - 26, base_p - 68), (cx_p, base_p - 90), (cx_p + 26, base_p - 68)], "#EFEAE0")
    c.ellipse("mid_landmark", cx_p, base_p - 52, 9.5, 9.5, "#364454")
    c.ellipse("lit_night", cx_p, base_p - 52, 7.6, 7.6, "#FFE29C", a=0.86)
    for layer_name in ("mid_landmark", "lit_night"):
        c.beam(layer_name, cx_p - 7.6, base_p - 52, cx_p + 7.6, base_p - 52, 1.0, "#EFEAE0")
        c.beam(layer_name, cx_p, base_p - 59.6, cx_p, base_p - 44.4, 1.0, "#EFEAE0")
        c.beam(layer_name, cx_p - 5.4, base_p - 57.4, cx_p + 5.4, base_p - 46.6, 0.9, "#EFEAE0")
        c.beam(layer_name, cx_p + 5.4, base_p - 57.4, cx_p - 5.4, base_p - 46.6, 0.9, "#EFEAE0")
    for ox in (-13, 0, 13):
        h_a = 24 if ox == 0 else 18
        w_a = 10 if ox == 0 else 7.6
        c.rect("mid_landmark", cx_p + ox - w_a * 0.5, base_p - h_a, w_a, h_a, "#3D322E", rx=w_a * 0.45)
        c.rect("lit_night", cx_p + ox - w_a * 0.36, base_p - h_a + 2.4, w_a * 0.72, h_a - 4, "#FFE4A2", rx=w_a * 0.36, a=0.84)
    # Twin tall slender white Romanesque-Gothic bell towers + conical spires!
    for side in (-1, 1):
        tx_p = cx_p + side * 34
        c.rect("mid_landmark", tx_p - 12, base_p - 118, 24, 118, grad=lin_grad(tx_p - 12, base_p - 118, tx_p + 12, base_p - 118, "#FAF6EE", "#C9C2B6"))
        for gy_b in (base_p - 96, base_p - 68):
            c.rect("mid_landmark", tx_p - 13.5, gy_b, 27, 3.0, "#EFEAE0")
        for wx_b in (tx_p - 6.5, tx_p + 1.5):
            c.rect("mid_landmark", wx_b, base_p - 112, 4.8, 13, "#364454", rx=2.2)
            c.rect("lit_night", wx_b + 0.6, base_p - 110.8, 3.6, 10.6, "#FFE4A2", a=0.86)
        c.poly("mid_landmark", [(tx_p - 12.5, base_p - 118), (tx_p, base_p - 156), (tx_p + 12.5, base_p - 118)], "#8E99A2")
        c.poly("mid_landmark", [(tx_p - 12.5, base_p - 118), (tx_p, base_p - 156), (tx_p, base_p - 118)], "#B6C0C8")
        c.rect("mid_landmark", tx_p - 0.8, base_p - 164, 1.6, 8.5, "#DFB858")
        c.rect("mid_landmark", tx_p - 3.2, base_p - 160, 6.4, 1.3, "#DFB858")
    # Washington Square Park green lawn apron fronting church & hill!
    c.rect("mid_landmark", 320, gy - 6, 316, 6.5, "#446D48")


def _draw_left_bookshop_and_caffe(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Historic Corner INDIE BOOKSHOP (City Lights spirit, x=8..162)
    bx, bw, btop = 8.0, 154.0, 96.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#EFE7D6", "#CEC5B2"))
    for fi in range(66):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 144), btop + 6 + ((fi * 17) % 130), 3.8, 1.3, "#FFFFFF" if fi % 2 else "#A49B8A", a=0.28)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 4, bw + 4, 7.2, "#323A42", "#DCD6C8", "#1E2228")
    c.rect("mid_architecture", bx - 2, btop - 10, bw + 4, 6.2, "#242A30")
    for fl_y in (btop + 16, btop + 56):
        for wx in (bx + 18, bx + 68, bx + 114):
            c.rect("mid_architecture", wx, fl_y, 26, 28, "#323A42")
            c.rect("lit_night", wx + 2.0, fl_y + 2.2, 22, 23.6, "#FFE29C", a=0.82)
            c.rect("lit_night", wx + 12.5, fl_y + 2.0, 1.0, 24, "#362820", a=0.88)
    # Wide bookshop display packed w/ colorful spines visible day & night!
    c.rect("mid_architecture", bx + 10, gy - 54, bw - 20, 54, "#222426")
    c.rect("mid_architecture", bx + 12, gy - 52, bw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", bx + 12, gy - 52, bw - 24, 38, "#FFD888", a=0.82)
    for sh_y in (gy - 39, gy - 28):
        c.rect("mid_architecture", bx + 16, sh_y, 72, 1.8, "#3C261A")
        c.rect("lit_night", bx + 16, sh_y, 72, 1.8, "#5A3828", a=0.92)
        for bi in range(9):
            bcol = ["#3B7A8C", "#B84448", "#4A7C50", "#D89A3C", "#6E4A7E"][(bi + int(sh_y)) % 5]
            bh = 7.4 + (bi % 2) * 2.0
            c.rect("mid_architecture", bx + 18 + bi * 7.6, sh_y - bh, 5.4, bh, bcol)
            c.rect("lit_night", bx + 18 + bi * 7.6, sh_y - bh, 5.4, bh, bcol, a=0.90)
    c.rect("mid_architecture", bx + 104, gy - 50, 26, 50, "#38444C")
    c.rect("lit_night", bx + 107, gy - 46, 20, 26, "#FFE6A4", a=0.90)
    c.rect("mid_architecture", bx + 12, gy - 14, bw - 24, 14, "#323A42")
    c.rect("lit_night", bx + 12, gy - 14, bw - 24, 14, "#242A30", a=0.92)
    for lp_x in (bx + 42, bx + 80):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 4, gy - 68, bw - 8, 15, 10, "#C44E40", "#F8F0E0", "#221414")

    # 2. Classic Italian CAFFÈ & GELATERIA (x=168..318) w/ red-white-green striped awning!
    cx, cw, ctop = 168.0, 150.0, 114.0
    c.rect("mid_architecture", cx, ctop, cw, gy - ctop, grad=lin_grad(cx, ctop, cx + cw, ctop, "#C86F50", "#9C4E38"))
    for fi in range(56):
        c.rect("mid_architecture", cx + 4 + ((fi * 29) % 140), ctop + 6 + ((fi * 17) % 108), 3.8, 1.3, "#E8A286" if fi % 2 else "#723222", a=0.26)
    c.cornice_dentils("mid_architecture", cx - 2, ctop - 3, cw + 4, 6.0, "#F6EADA", "#FFFFFF", "#6E3022")
    for wx in (cx + 18, cx + 84):
        c.rect("mid_architecture", wx - 5, ctop + 14, 4.5, 28, "#3B6B48")
        c.rect("mid_architecture", wx + 44.5, ctop + 14, 4.5, 28, "#3B6B48")
        c.rect("mid_architecture", wx, ctop + 14, 44, 28, "#F6EADA")
        c.rect("mid_architecture", wx + 2.4, ctop + 16.5, 39.2, 23, "#262830")
        c.rect("lit_night", wx + 3.0, ctop + 17.2, 38, 21.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 21.5, ctop + 16.5, 1.0, 23, "#3A2820", a=0.88)
    c.rect("mid_architecture", cx + 10, gy - 54, cw - 20, 54, "#241E1C")
    c.rect("mid_architecture", cx + 12, gy - 52, cw - 24, 38, "#5A4234", a=0.72)
    c.rect("lit_night", cx + 12, gy - 52, cw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, cx + 24, gy - 35, 26, 15, "#B86F3E", rx=1.6)
        for gi, gcol in enumerate(["#F2D8A6", "#88BC92", "#DF7E88", "#E8B64C"]):
            c.rect(layer_name, cx + 62 + gi * 10, gy - 26, 8.0, 6.0, gcol, rx=1.4)
    for lp_x in (cx + 42, cx + 104):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", cx + 12, gy - 14, cw - 24, 14, "#3B6B48")
    c.rect("lit_night", cx + 12, gy - 14, cw - 24, 14, "#2B4F36", a=0.92)
    # Tri-color Italian scalloped awning (red / cream / forest green!)
    c.rect("mid_architecture", cx + 4, gy - 68, cw - 8, 13, "#262220")
    it_cols = ["#B83A36", "#F8F0E0", "#2F6B46"]
    sw = (cw - 8) / 9.0
    for si in range(9):
        sx_a = cx + 4 + si * sw
        col_a = it_cols[si % 3]
        c.rect("mid_architecture", sx_a, gy - 68, sw + 0.4, 11.5, col_a)
        c.ellipse("mid_architecture", sx_a + sw * 0.5, gy - 56.5, sw * 0.52, 3.8, col_a)
    # Marble bistro table & espresso cups cleanly centered at x=242 (clear of 173 & 470!)
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, 232, gy - 16, 20, 2.4, "#F4EEE2")
        c.rect(layer_name, 241, gy - 14, 2.0, 14, "#2A2E34")
        c.rect(layer_name, 236, gy - 1.5, 12, 1.8, "#2A2E34")
        c.rect(layer_name, 236, gy - 19.2, 3.6, 3.2, "#FAF6EE")
        c.rect(layer_name, 245, gy - 19.2, 3.6, 3.2, "#FAF6EE")


def _draw_right_trattoria_and_pasticceria(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Ochre-Cream Historic TRATTORIA (x=638..804)
    tx, tw, ttop = 638.0, 166.0, 108.0
    c.rect("mid_architecture", tx, ttop, tw, gy - ttop, grad=lin_grad(tx, ttop, tx + tw, ttop, "#E8D2A4", "#C6AE7E"))
    for fi in range(60):
        c.rect("mid_architecture", tx + 4 + ((fi * 29) % 156), ttop + 6 + ((fi * 17) % 116), 3.8, 1.3, "#FFF6DE" if fi % 2 else "#9A8254", a=0.26)
    c.cornice_dentils("mid_architecture", tx - 2, ttop - 3, tw + 4, 6.2, "#8C3C34", "#F6E8CC", "#5A2420")
    for wx in (tx + 20, tx + 72, tx + 122):
        c.rect("mid_architecture", wx, ttop + 14, 28, 30, "#F8F0DC")
        c.rect("mid_architecture", wx + 2.2, ttop + 16.5, 23.6, 25, "#242A2E")
        c.rect("lit_night", wx + 2.8, ttop + 17.2, 22.4, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 13.5, ttop + 16.5, 1.0, 25, "#362820", a=0.88)
        c.rect("mid_architecture", wx + 1.0, ttop + 38, 26, 1.4, "#242428")
        c.rect("lit_night", wx + 1.0, ttop + 38, 26, 1.4, "#242428", a=0.92)
    # Overhead Italian trattoria Edison festoons!
    c.cable_quad("mid_architecture", tx + 6, ttop + 48, tx + tw * 0.5, ttop + 56, tx + tw - 6, ttop + 48, 1.0, "#2A2422", steps=12)
    for fi in range(6):
        t = (fi + 1) / 7.0
        fx_e = tx + 6 + (tw - 12) * t
        fy_e = (1 - t) ** 2 * (ttop + 48) + 2 * (1 - t) * t * (ttop + 56) + t * t * (ttop + 48)
        c.ellipse("mid_architecture", fx_e, fy_e + 2.0, 1.8, 2.0, "#FFF4C4")
        c.ellipse("lit_night", fx_e, fy_e + 2.0, 2.2, 2.4, "#FFE89C", a=0.96)
    c.rect("mid_architecture", tx + 10, gy - 54, tw - 20, 54, "#241E1C")
    c.rect("mid_architecture", tx + 12, gy - 52, tw - 24, 38, "#5A4234", a=0.72)
    c.rect("lit_night", tx + 12, gy - 52, tw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for wx_b in (tx + 28, tx + 38, tx + 48, tx + 58):
            c.rect(layer_name, wx_b, gy - 32, 3.6, 12, "#345C3E")
            c.rect(layer_name, wx_b + 0.8, gy - 35, 2.0, 3.2, "#345C3E")
        for lx_b in (tx + 96, tx + 114):
            c.ellipse(layer_name, lx_b, gy - 21, 7.2, 4.0, "#C98B48")
    for lp_x in (tx + 46, tx + 114):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", tx + 12, gy - 14, tw - 24, 14, "#6E302C")
    c.rect("lit_night", tx + 12, gy - 14, tw - 24, 14, "#522220", a=0.92)
    c.scalloped_awning("mid_architecture", tx + 4, gy - 68, tw - 8, 15, 11, "#A83630", "#F8F0E0", "#281414")
    # Second marble bistro table centered cleanly at x=720 (clear of 470 & 806!)
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, 710, gy - 16, 20, 2.4, "#F4EEE2")
        c.rect(layer_name, 719, gy - 14, 2.0, 14, "#2A2E34")
        c.rect(layer_name, 714, gy - 1.5, 12, 1.8, "#2A2E34")

    # 2. Burnt-Sienna Brick PASTICCERIA Corner Flat (x=810..954)
    px, pw, ptop = 810.0, 144.0, 102.0
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#A65340", "#7C392C"))
    for fi in range(62):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 134), ptop + 6 + ((fi * 17) % 124), 4.2, 1.6, "#C87860" if fi % 2 else "#5A241A", a=0.28)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.2, "#EFE6D4", "#FFFFFF", "#58241C")
    for wx in (px + 18, px + 84):
        c.rect("mid_architecture", wx - 5, ptop + 14, 4.5, 30, "#385E48")
        c.rect("mid_architecture", wx + 36.5, ptop + 14, 4.5, 30, "#385E48")
        c.rect("mid_architecture", wx, ptop + 14, 36, 30, "#EFE6D4")
        c.rect("mid_architecture", wx + 2.4, ptop + 16.5, 31.2, 25, "#242A2E")
        c.rect("lit_night", wx + 3.0, ptop + 17.2, 30, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, ptop + 16.5, 1.0, 25, "#362820", a=0.88)
    c.rect("mid_architecture", px + 10, gy - 54, pw - 20, 54, "#241E1C")
    c.rect("mid_architecture", px + 12, gy - 52, pw - 24, 38, "#5A4234", a=0.72)
    c.rect("lit_night", px + 12, gy - 52, pw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for ci, ccol in enumerate(["#E2B262", "#D8824C", "#F6E2B6", "#9A6244"]):
            c.rect(layer_name, px + 24 + ci * 18, gy - 24, 11, 5.2, ccol, rx=1.8)
    for lp_x in (px + 42, px + 96):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", px + 12, gy - 14, pw - 24, 14, "#385E48")
    c.rect("lit_night", px + 12, gy - 14, pw - 24, 14, "#284434", a=0.92)
    c.scalloped_awning("mid_architecture", px + 4, gy - 68, pw - 8, 15, 9, "#3B6B54", "#F8F0E0", "#1E221E")
    # Sidewalk wooden A-frame cleanly positioned right of tuxedo cat (x=806 -> 878!)
    ax = 878.0
    c.poly("near_street", [(ax, gy + 2), (ax + 4, gy - 22), (ax + 19, gy - 22), (ax + 23, gy + 2)], "#5C3A28")
    c.rect("near_street", ax + 5.5, gy - 19, 12, 13, "#2A3236")
    c.rect("near_street", ax + 7.5, gy - 15.5, 8, 1.4, "#F2E6C8")
    c.rect("near_street", ax + 7.5, gy - 12, 6, 1.2, "#E8BA54")


def _draw_washington_square_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid SF granite sidewalk + scattered golden olive leaves (790 flecks!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C2BCB2", "#82807A"))
    for jx in range(44, int(PLACE_VB_W), 76):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#64625E", a=0.34)
    for jy in (gy + 19, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.26)
    for i in range(790):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#565856" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    for li in range(24):
        lx_f = 22 + ((li * 107) % 916)
        ly_f = gy + 2 + ((li * 15) % 10)
        c.ellipse("ground_surface", lx_f, ly_f, 2.0, 1.0, "#C49A48" if li % 2 else "#5A7E52", a=0.58)
    # Sculpted Washington Square cypress & olive framing trees (clear of Coit Tower & Church!)
    c.botanical_tree(326, gy + 2, 114, 27, 18, "#2C483C", "#42684E", "#648E62", "#8AB278", "#544036", "#826A58", seed=19, bounce_glow=True)
    c.botanical_tree(628, gy + 2, 112, 27, 18, "#2E4A3E", "#466E50", "#689464", "#8CB67C", "#544036", "#826A58", seed=47, bounce_glow=True)
    # Vintage SF acorn globe streetlamps
    for lx in (164, 344, 616):
        c.rect("near_street", lx - 1.8, 158, 3.6, gy - 156, "#243638")
        c.rect("near_street", lx - 5.2, 156, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 151, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 151, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 151, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_north_beach() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/sf/north_beach",
        "North Beach",
        "Coit Tower · Sts. Peter & Paul · Corner Bookshop · Italian Caffè",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_coit_and_church(c)
    _draw_left_bookshop_and_caffe(c)
    _draw_right_trattoria_and_pasticceria(c)
    _draw_washington_square_promenade(c)
    return c.to_scene_dict()
