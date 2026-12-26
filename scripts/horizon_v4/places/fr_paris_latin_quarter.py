"""#105 Latin Quarter, Paris — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Panthéon, Shakespeare & Co. & Sorbonne (shard-03):
  - Warm Parisian apricot-rose-to-indigo dusk sky with cirrus streaks,
    cumulus banks, crescent moon & 32 twinkling stars
  - Hero landmark: Monumental neoclassical PANTHÉON rising at center with
    tiered colonnaded Corinthian drum dome, soaring lantern cupola, grand
    pediment & backlit interior lanterns!
  - Left flank: Iconic emerald-forest-green Shakespeare & Co.-inspired
    bookshop with timber framing, stacked outdoor wooden book crates,
    warm glowing reading windows & dormer mansard!
  - Right flank: Cream-limestone Sorbonne corner café with slate mansard,
    terracotta chimneys, continuous iron balconies, crimson awning &
    sidewalk bistro table!
  - Foreground: Granite Left Bank pavés, sculpted chestnut trees, vintage
    wooden park bench & glowing Parisian lampadaires!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_pantheon(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1D2A5C", "#FFB07A", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 140, grad=lin_grad(0, 52, 0, 196, "#D46E6E", "#FFE6AC", 0.0, 0.42))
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
        sx = 20 + ((i * 257 + (i % 5) * 41 + 19) % 920)
        sy = 7 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Low enclosing Rue Soufflot & Sorbonne pastel limestone rowhouses
    for bx_r, bw_r, bh_r, wall_c in [
        (232, 78, 86, "#EAE0CE"),
        (310, 74, 94, "#DFD4C2"),
        (576, 74, 92, "#EFE2CA"),
        (650, 78, 84, "#DCD4C6"),
    ]:
        top_r = gy - bh_r
        c.rect("far_horizon", bx_r, top_r, bw_r, bh_r, wall_c)
        c.poly("far_horizon", [(bx_r, top_r), (bx_r + 8, top_r - 12), (bx_r + bw_r - 8, top_r - 12), (bx_r + bw_r, top_r)], "#566476")
        c.rect("far_horizon", bx_r + 14, top_r - 18, 8, 7, "#C8BEB0")
        for ry in range(int(top_r) + 12, int(gy) - 24, 22):
            for wx_r in range(bx_r + 12, bx_r + bw_r - 14, 19):
                c.rect("far_horizon", wx_r, ry, 9, 13, "#2A3846")
                c.rect("far_horizon", wx_r - 1.2, ry + 9.5, 11.4, 1.2, "#242C30")
                if ((wx_r // 19) + (ry // 22)) % 2 == 0 and not (242 <= wx_r <= 278 or 682 <= wx_r <= 718):
                    c.rect("lit_night", wx_r + 1.0, ry + 1.0, 7.0, 11.0, "#FFE29C", a=0.72)
        for fi_r in range(12):
            c.rect("far_horizon", bx_r + 6 + ((fi_r * 19) % (bw_r - 14)), top_r + 6 + ((fi_r * 13) % (bh_r - 20)), 4.0, 1.4, "#F8F2E4" if fi_r % 2 else "#8C7E6C", a=0.25)

    # HERO LANDMARK: THE PANTHÉON (cx=480)
    cx = 480.0
    # Grand stone podium steps & wide nave wall
    c.rect("mid_landmark", cx - 104, 146, 208, gy - 146, grad=lin_grad(cx - 104, 146, cx + 104, 146, "#ECE2D0", "#B8AA96"))
    for ay in range(152, int(gy) - 10, 9):
        c.rect("mid_landmark", cx - 102, ay, 204, 0.8, "#8A7C6A", a=0.22)
    for fi_p in range(64):
        c.rect("mid_landmark", cx - 98 + ((fi_p * 29) % 190), 150 + ((fi_p * 17) % 66), 4.6, 1.8, "#F8F2E4" if fi_p % 2 else "#8C7E6A", a=0.28)
    for st in range(4):
        c.rect("mid_landmark", cx - 92 - st * 4, gy - 12 + st * 3, 184 + st * 8, 3.0, "#DED2BE" if st % 2 else "#C8BAA6")
    # Classical pediment relief flecks & corner urn pedestals
    for px_u in (cx - 88, cx + 88):
        c.rect("mid_landmark", px_u - 4, gy - 26, 8, 14, "#E6DAC6")
        c.ellipse("mid_landmark", px_u, gy - 29, 4.5, 3.5, "#F2E8D6")
    # Classical Corinthian portico & triangular pediment
    c.rect("mid_landmark", cx - 72, 138, 144, 6.0, "#F6EEE0")
    c.poly("mid_landmark", [(cx - 76, 138), (cx, 114), (cx + 76, 138)], grad=lin_grad(cx - 76, 114, cx + 76, 138, "#F2E8D6", "#BEB09C"))
    c.poly("mid_landmark", [(cx - 64, 136), (cx, 119), (cx + 64, 136)], "#CBBCA6")
    # 8 classical fluted columns framing warm shadowed portico
    c.rect("mid_landmark", cx - 64, 144, 128, gy - 156, "#4A3E36", a=0.68)
    for col_i in range(8):
        clx = cx - 60 + col_i * 17.1
        c.rect("mid_landmark", clx - 2.8, 144, 5.6, gy - 156, "#EFE6D6")
        c.rect("mid_landmark", clx + 1.0, 144, 1.8, gy - 156, "#A69884", a=0.45)
    # Recessed grand portal bronze doors + warm glow
    c.path("mid_landmark", f"M{cx - 12},{gy - 12}L{cx - 12},{gy - 40}Q{cx},{gy - 50},{cx + 12},{gy - 40}L{cx + 12},{gy - 12}Z", "#2E241E")
    c.path("lit_night", f"M{cx - 8},{gy - 12}L{cx - 8},{gy - 38}Q{cx},{gy - 45},{cx + 8},{gy - 38}L{cx + 8},{gy - 12}Z", "#FFE096", a=0.72)

    # Tiered colonnaded drum supporting the iconic Panthéon dome!
    c.rect("mid_landmark", cx - 44, 108, 88, 18, "#E6DAC8")
    c.rect("mid_landmark", cx - 46, 106, 92, 4.0, "#F6EFE0")
    c.rect("mid_landmark", cx - 40, 82, 80, 26, grad=lin_grad(cx - 40, 82, cx + 40, 82, "#F2E8D8", "#B4A692"))
    # Upper cornice dentils & drum colonnade bays with glowing interior gallery
    for dx_c in range(int(cx - 42), int(cx + 42), 6):
        c.rect("mid_landmark", dx_c, 108.5, 3.2, 2.2, "#4A3E36", a=0.42)
    for dx_p in range(int(cx - 34), int(cx + 35), 9):
        c.rect("mid_landmark", dx_p, 85, 4.8, 20, "#383A44", a=0.80)
        if dx_p % 18 == int(cx - 34) % 18:
            c.rect("lit_night", dx_p + 0.8, 87, 3.2, 16, "#FFE29A", a=0.78)
    c.rect("mid_landmark", cx - 43, 79, 86, 4.0, "#F6EFE0")
    # Graceful ribbed slate-and-stone neoclassical triple dome + golden lantern cupola!
    c.path("mid_landmark", f"M{cx - 38},80Q{cx - 36},36,{cx},30Q{cx + 36},36,{cx + 38},80Z", grad=lin_grad(cx - 38, 30, cx + 38, 80, "#DFD8CC", "#8A92A0"))
    for rib_o in (-24, -12, 0, 12, 24):
        c.path("mid_landmark", f"M{cx + rib_o},80Q{cx + rib_o * 0.72},44,{cx + rib_o * 0.16},31L{cx + rib_o * 0.16 + 1.4},31Q{cx + rib_o * 0.72 + 1.8},44,{cx + rib_o + 2.0},80Z", "#F8F2E8", a=0.45)
    c.rect("mid_landmark", cx - 8.5, 22, 17, 11, "#EAE0D0")
    c.poly("mid_landmark", [(cx - 10, 22), (cx, 13), (cx + 10, 22)], "#D4BE9E")
    c.rect("mid_landmark", cx - 0.9, 6, 1.8, 8, "#E8C46A")
    c.ellipse("lit_night", cx, 26, 2.8, 3.4, "#FFF4C4", a=0.92)
    c.glow_halo(cx, 26, 14, "#FFE498", "#F2A258", 0.28)


def _draw_left_bank_buildings(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Iconic emerald-forest-green Shakespeare & Co. Bookshop (x=6..230)
    lx, lw, ltop = 6.0, 224.0, 78.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#F0E2CA", "#CCB89C"))
    for fi in range(60):
        c.rect("mid_architecture", lx + 6 + ((fi * 29) % 210), ltop + 10 + ((fi * 17) % 128), 4.0, 1.3, "#FFF8EA" if fi % 2 else "#8C7860", a=0.25)
    # Slate mansard roof, gabled dormers & terracotta chimneys
    c.poly("mid_architecture", [(lx - 2, ltop), (lx + 12, ltop - 22), (lx + lw - 12, ltop - 22), (lx + lw + 2, ltop)], grad=lin_grad(lx, ltop - 22, lx, ltop, "#5A6C80", "#3A4858"))
    c.rect("mid_architecture", lx + 11, ltop - 23.5, lw - 22, 2.5, "#C8D0D8", a=0.80)
    for ch_x in (lx + 20, lx + lw - 34):
        c.rect("mid_architecture", ch_x, ltop - 32, 14, 10, "#D8CCB8")
        c.rect("mid_architecture", ch_x + 2, ltop - 37, 3.6, 5.5, "#B6644A")
        c.rect("mid_architecture", ch_x + 8.4, ltop - 37, 3.6, 5.5, "#B6644A")
    for dx_m in (lx + 36, lx + 100, lx + 164):
        c.path("mid_architecture", f"M{dx_m},{ltop - 11}Q{dx_m + 12},{ltop - 22},{dx_m + 24},{ltop - 11}L{dx_m + 24},{ltop}L{dx_m},{ltop}Z", "#EAE0CC")
        c.rect("mid_architecture", dx_m + 4.5, ltop - 11, 15, 10, "#2A3846")
        c.rect("lit_night", dx_m + 5.5, ltop - 10, 13, 8.2, "#FFE29C", a=0.76)
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#FAF4E8", "#FFFDF6", "#9A8E80")
    for wx in (lx + 22, lx + 92, lx + 162):
        c.rect("mid_architecture", wx - 5.5, ltop + 18, 5.0, 30, "#1F4D3A")
        c.rect("mid_architecture", wx + 36.5, ltop + 18, 5.0, 30, "#1F4D3A")
        c.rect("mid_architecture", wx - 2, ltop + 16, 40, 34, "#FAF4E8")
        c.rect("mid_architecture", wx, ltop + 18, 36, 30, "#243442")
        c.rect("mid_architecture", wx + 17.4, ltop + 18, 1.2, 30, "#4A5C68", a=0.78)
        c.rect("lit_night", wx + 1.4, ltop + 19.4, 33.2, 27.2, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.4, ltop + 19.0, 1.2, 28, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 3, ltop + 43, 42, 1.5, "#243030")
        c.rect("mid_architecture", wx - 3, ltop + 49, 42, 2.0, "#243030")
        for bi in range(0, 38, 6):
            c.rect("mid_architecture", wx - 1 + bi, ltop + 43, 1.1, 6.0, "#243030")
    # Classic painted wood Shakespeare & Co. dormer window row (lower upper-level attic)
    for fi_w in range(60):
        c.rect("mid_architecture", lx + 10 + ((fi_w * 29) % 204), ltop + 54 + ((fi_w * 11) % 30), 3.6, 1.2, "#FFF8EA" if fi_w % 2 else "#8C7860", a=0.25)
    # Classic forest-green bookshop storefront + yellow fascia band!
    c.rect("mid_architecture", lx + 8, gy - 68, lw - 16, 68, "#1F4D3A")
    c.rect("mid_architecture", lx + 14, gy - 64, lw - 28, 9, "#E8BA4C")
    c.rect("mid_architecture", lx + 14, gy - 52, lw - 28, 38, "#5A4432")
    c.rect("lit_night", lx + 14, gy - 52, lw - 28, 38, "#FFD888", a=0.78)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#1F4D3A" if ln == "mid_architecture" else "#163628")
        for bi in range(12):
            c.rect(ln, lx + 20 + bi * 10, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C84B3E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
        c.rect(ln, lx + 150, gy - 48, 28, 34, "#1F4D3A")
        c.rect(ln, lx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (lx + 44, lx + 88, lx + 132):
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    # Outdoor wooden sidewalk book crates overflowing with colorful vintage books
    for cx_b in (lx + 24, lx + 64, lx + 104):
        c.rect("near_street", cx_b, gy - 11, 30, 11, "#7E5636")
        for bi in range(5):
            c.rect("near_street", cx_b + 3 + bi * 5.2, gy - 16 - (bi % 2) * 2, 4.0, 6.0, ["#C84B3E", "#2F6B8E", "#E8C454", "#4A8258", "#E2845A"][bi])

    # 2. Right: Sorbonne Cream Haussmann Corner Café (x=730..954)
    rx, rw, rtop = 730.0, 224.0, 76.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#F2E6D2", "#CCC0AA"))
    for fi in range(60):
        c.rect("mid_architecture", rx + 6 + ((fi * 29) % 210), rtop + 10 + ((fi * 17) % 128), 4.0, 1.3, "#FFF9EE" if fi % 2 else "#9A8E7E", a=0.25)
    c.poly("mid_architecture", [(rx - 2, rtop), (rx + 12, rtop - 22), (rx + rw - 12, rtop - 22), (rx + rw + 2, rtop)], grad=lin_grad(rx, rtop - 22, rx, rtop, "#5A6C80", "#3A4858"))
    c.rect("mid_architecture", rx + 11, rtop - 23.5, rw - 22, 2.5, "#C8D0D8", a=0.80)
    for ch_x in (rx + 20, rx + rw - 34):
        c.rect("mid_architecture", ch_x, rtop - 32, 14, 10, "#D8CCB8")
        c.rect("mid_architecture", ch_x + 2, rtop - 37, 3.6, 5.5, "#B6644A")
        c.rect("mid_architecture", ch_x + 8.4, rtop - 37, 3.6, 5.5, "#B6644A")
    for dx_m in (rx + 36, rx + 100, rx + 164):
        c.path("mid_architecture", f"M{dx_m},{rtop - 11}Q{dx_m + 12},{rtop - 22},{dx_m + 24},{rtop - 11}L{dx_m + 24},{rtop}L{dx_m},{rtop}Z", "#EAE0CC")
        c.rect("mid_architecture", dx_m + 4.5, rtop - 11, 15, 10, "#2A3846")
        c.rect("lit_night", dx_m + 5.5, rtop - 10, 13, 8.2, "#FFE29C", a=0.76)
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#FAF4E8", "#FFFDF6", "#9A8E80")
    for row_i, wy in enumerate((rtop + 16, rtop + 56)):
        for wx in (rx + 22, rx + 92, rx + 162):
            c.rect("mid_architecture", wx - 2, wy - 2, 40, 34, "#FAF4E8")
            c.rect("mid_architecture", wx, wy, 36, 30, "#243442")
            c.rect("mid_architecture", wx + 17.4, wy, 1.2, 30, "#4A5C68", a=0.78)
            c.rect("lit_night", wx + 1.4, wy + 1.4, 33.2, 27.2, "#FFE29C", a=0.80)
            c.rect("lit_night", wx + 17.4, wy + 1.0, 1.2, 28, "#362820", a=0.88)
        c.rect("mid_architecture", rx + 6, wy + 22, rw - 12, 1.5, "#222A30")
        c.rect("mid_architecture", rx + 6, wy + 31, rw - 12, 2.2, "#222A30")
        for b_i in range(0, int(rw - 14), 8):
            c.rect("mid_architecture", rx + 8 + b_i, wy + 22, 1.2, 9.5, "#222A30")
    c.rect("mid_architecture", rx + 12, gy - 54, rw - 24, 54, "#241D1B")
    c.rect("mid_architecture", rx + 14, gy - 52, rw - 28, 38, "#624834")
    c.rect("lit_night", rx + 14, gy - 52, rw - 28, 38, "#FFD888", a=0.74)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#8E2834" if ln == "mid_architecture" else "#5E1A22")
        for pi, pcol in enumerate(["#E8A64E", "#D68240", "#F2CE74", "#C86832"]):
            c.ellipse(ln, rx + 32 + pi * 22, gy - 22, 6.2, 3.8, pcol)
        c.rect(ln, rx + 150, gy - 48, 28, 34, "#8E2834")
        c.rect(ln, rx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (rx + 44, rx + 88, rx + 132):
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 6, gy - 68, rw - 12, 14, 10, "#8E2834", "#FAF4E4", "#321016")


def _draw_latin_quarter_street(c: PlaceSceneCanvas) -> None:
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

    # Slatted park bench & café bistro table
    c.rect("near_street", 316, gy - 11, 38, 2.8, "#2F6652", rx=0.8)
    c.rect("near_street", 316, gy - 16, 38, 2.8, "#387860", rx=0.8)
    c.rect("near_street", 319, gy - 16, 2.4, 16, "#243030")
    c.rect("near_street", 348, gy - 16, 2.4, 16, "#243030")
    c.rect("near_street", 756, gy - 14, 22, 2.2, "#FAF2E4")
    c.rect("near_street", 766, gy - 12, 2.2, 12, "#243030")
    c.rect("near_street", 761, gy - 0.8, 12, 1.5, "#243030")
    c.ellipse("lit_night", 767, gy - 15.5, 1.6, 1.8, "#FFF2BA", a=0.92)

    c.botanical_tree(258, gy, 118, 29, 21, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=11)
    c.botanical_tree(702, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=29)

    for lx in (232, 384, 576, 728):
        c.rect("near_street", lx - 1.7, 152, 3.4, gy - 152, "#243430")
        c.poly("near_street", [(lx - 5.2, 152), (lx + 5.2, 152), (lx + 3.8, 156), (lx - 3.8, 156)], "#243430")
        c.poly("near_street", [(lx - 4.2, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.2, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#243430")
        c.ellipse("lit_night", lx, 148, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 8, 154), (lx + 8, 154), (lx + 30, gy + 28), (lx - 30, gy + 28)], "#FFD888", a=0.14)


def build_latin_quarter() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "fr/paris/latin_quarter",
        "Latin Quarter",
        "Panthéon · Shakespeare & Co. · Sorbonne · Book Crates",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_pantheon(c)
    _draw_left_bank_buildings(c)
    _draw_latin_quarter_street(c)
    return c.to_scene_dict()
