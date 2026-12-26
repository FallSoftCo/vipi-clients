"""#100 Eixample, Barcelona — v6.2 Master-Craft Lineless Gouache Scene.

100TH STUDIO SCENE MILESTONE (shard-03):
Monument Valley x Studio Ghibli x Passeig de Gràcia, Casa Batlló & Xamfrà:
  - Luminous Catalan apricot-rose-to-cobalt dusk sky with cirrus streaks,
    pastel cumulus, crescent moon & 32 stars
  - Hero centerpiece: Iconic CASA BATLLÓ with undulating dragon-back
    iridescent trencadís scale roof, white cylindrical turret & golden
    four-armed cross finial, shimmering mosaic facade, bone-carved tribuna
    gallery window with stained-glass glow & mask-shaped balconies!
  - Left flank: Casa Amatller-inspired chocolate-and-cream stepped gable
    facade with geometric sgraffito, arched terrace & café awning!
  - Right flank: Chamfered Eixample xamfrà corner apartment block with
    warm ochre plaster, green shutters, wrought-iron balconies, bookshop
    & glowing Edison pendants!
  - Foreground: Iconic Passeig de Gràcia hexagonal paving, Pere Falqués
    white trencadís Banc-Fanal bench-lamps, sculpted London plane trees
    & warm Blue-Hour streetlamp pools!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_casa_batllo(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1E2C60", "#FFB278", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 140, grad=lin_grad(0, 52, 0, 198, "#DA706A", "#FFE6AC", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 250, 114, grad=rad_grad(480, 126, 250, "#FFF7DC", "#EC865C", 0.52, 0.0))
    c.cirrus_streak(204, 22, 186, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(730, 20, 196, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(310, 42, 146, 13, "#6A6098", "#D48496", "#FFE2B8", a=0.36, seed=17)
    c.cumulus_bank(686, 38, 158, 14, "#5E5890", "#C68296", "#FAD6B2", a=0.34, seed=43)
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
        sx = 20 + ((i * 229 + (i % 5) * 41 + 19) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Background Eixample chamfered courtyard rooflines with cornice, chimneys & rooftop greenery
    for bx_r, bw_r, bh_r, col_r in [(248, 126, 118, "#D4AE92"), (586, 126, 122, "#CEAA8E")]:
        top_r = gy - bh_r
        c.rect("far_horizon", bx_r, top_r, bw_r, bh_r, col_r, a=0.90)
        c.rect("far_horizon", bx_r - 2, top_r - 3, bw_r + 4, 4.5, "#F4E8D8")
        c.rect("far_horizon", bx_r + 18, top_r - 12, 10, 10, "#9E6A58")
        c.rect("far_horizon", bx_r + bw_r - 32, top_r - 14, 12, 12, "#926252")
        for gx_h in range(bx_r + 38, bx_r + bw_r - 40, 14):
            c.ellipse("far_horizon", gx_h, top_r - 5, 8.5, 5.0, "#46764A" if gx_h % 28 else "#5C8E56")
        for ry in range(int(top_r) + 12, int(gy) - 24, 24):
            for wx_r in range(bx_r + 14, bx_r + bw_r - 16, 26):
                c.rect("far_horizon", wx_r - 1.5, ry - 1.5, 17, 2.0, "#F4E8D8", a=0.72)
                c.rect("far_horizon", wx_r, ry, 14, 16, "#2D3C4A")
                if ((wx_r // 26) + (ry // 24)) % 2 == 0:
                    c.rect("lit_night", wx_r + 1.4, ry + 1.4, 11.2, 13.2, "#FFE29C", a=0.72)
                c.rect("far_horizon", wx_r - 2, ry + 15.5, 18, 2.2, "#323840")

    # HERO CENTERPIECE: CASA BATLLÓ (x=378..582, cx=480)
    bx, bw, btop = 378.0, 204.0, 66.0
    # Warm sunlit mosaic limestone body
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F2ECDF", "#CED8D8"))
    # Shimmering iridescent trencadís disc mosaic across the facade!
    disc_cols = ["#4AA8A6", "#E8B64C", "#5E86C2", "#92C8A8", "#DF846E", "#76B4CE", "#F2CE74"]
    for i in range(196):
        dx_m = bx + 6 + ((i * 31 + (i // 9) * 13) % int(bw - 14))
        dy_m = btop + 6 + ((i * 19 + (i // 11) * 7) % 108)
        c.ellipse("mid_architecture", dx_m, dy_m, 2.2 + (i % 3) * 0.7, 2.2 + (i % 2) * 0.6, disc_cols[i % len(disc_cols)], a=0.76)

    # Undulating dragon-back ceramic tile roof field (3 overlapping scale courses!)
    c.path(
        "mid_architecture",
        f"M{bx - 4},{btop + 4}Q{bx + 44},{btop - 26},{bx + 98},{btop - 10}"
        f"Q{bx + 152},{btop - 28},{bx + bw + 4},{btop + 4}L{bx + bw + 4},{btop + 16}L{bx - 4},{btop + 16}Z",
        grad=lin_grad(bx, btop - 24, bx + bw, btop + 12, "#286E8E", "#42A27A"),
    )
    scale_cols = ["#E85C48", "#F2BA42", "#4AA88C", "#3A88B4", "#32589C", "#56BA86", "#EA8A3C"]
    for row_s, y_off in [(0, 1.0), (1, 6.2), (2, 11.2)]:
        for si in range(24):
            sx_r = bx + 4 + si * 8.4 + (row_s % 2) * 3.5
            t_s = si / 23.0
            arch_y = btop - 4 + y_off - (13.0 if t_s < 0.45 else 15.0) * abs(1.0 - abs((t_s - 0.5) * 2.0))
            c.ellipse("mid_architecture", sx_r, arch_y, 4.6, 4.4, scale_cols[(si + row_s * 3) % len(scale_cols)], a=0.95)
    # Iconic left cylindrical onion turret & 4-armed golden Gaudí cross (clear of top margin!)
    tx_b = bx + 28.0
    c.rect("mid_architecture", tx_b - 9, btop - 24, 18, 28, grad=lin_grad(tx_b - 9, btop - 24, tx_b + 9, btop - 24, "#F8F4EC", "#B8C6C8"))
    c.ellipse("mid_architecture", tx_b, btop - 24, 11.5, 8.2, "#F2EAE0")
    c.poly("mid_architecture", [(tx_b - 7.5, btop - 26), (tx_b, btop - 38), (tx_b + 7.5, btop - 26)], "#E8BE54")
    c.rect("mid_architecture", tx_b - 1.5, btop - 49, 3.0, 12, "#F2CE62")
    c.rect("mid_architecture", tx_b - 5.6, btop - 44.5, 11.2, 2.6, "#F2CE62")
    c.ellipse("lit_night", tx_b, btop - 43.2, 3.0, 3.0, "#FFF6C4", a=0.95)
    c.glow_halo(tx_b, btop - 43.2, 12, "#FFE498", "#F2A258", 0.30)

    # 3 upper rows of sculpted mask-shaped iron balconies & arched windows (masks stay crisp on lit_night!)
    for ry_b in (btop + 20, btop + 52, btop + 84):
        for wx_b in (bx + 18, bx + 68, bx + 118, bx + 162):
            c.path("mid_architecture", f"M{wx_b},{ry_b + 18}L{wx_b},{ry_b + 5}Q{wx_b + 12},{ry_b - 3},{wx_b + 24},{ry_b + 5}L{wx_b + 24},{ry_b + 18}Z", "#263646")
            c.path("lit_night", f"M{wx_b + 1.8},{ry_b + 14}L{wx_b + 1.8},{ry_b + 6}Q{wx_b + 12},{ry_b - 1},{wx_b + 22.2},{ry_b + 6}L{wx_b + 22.2},{ry_b + 14}Z", "#FFE49E", a=0.84)
            c.path(
                "mid_architecture",
                f"M{wx_b - 5},{ry_b + 14}Q{wx_b + 12},{ry_b + 11},{wx_b + 29},{ry_b + 14}"
                f"Q{wx_b + 28},{ry_b + 24},{wx_b + 12},{ry_b + 26}Q{wx_b - 4},{ry_b + 24},{wx_b - 5},{ry_b + 14}Z",
                "#F6EFE2",
            )
            c.ellipse("mid_architecture", wx_b + 6.5, ry_b + 18.5, 3.2, 2.4, "#2A3038")
            c.ellipse("mid_architecture", wx_b + 17.5, ry_b + 18.5, 3.2, 2.4, "#2A3038")
            c.path(
                "lit_night",
                f"M{wx_b - 5},{ry_b + 14}Q{wx_b + 12},{ry_b + 11},{wx_b + 29},{ry_b + 14}"
                f"Q{wx_b + 28},{ry_b + 24},{wx_b + 12},{ry_b + 26}Q{wx_b - 4},{ry_b + 24},{wx_b - 5},{ry_b + 14}Z",
                "#E8DFD2",
                a=0.92,
            )
            c.ellipse("lit_night", wx_b + 6.5, ry_b + 18.5, 3.0, 2.2, "#242A32", a=0.95)
            c.ellipse("lit_night", wx_b + 17.5, ry_b + 18.5, 3.0, 2.2, "#242A32", a=0.95)

    # Sculpted bone-pillar Noble Floor Tribuna bay window with luminous stained glass!
    c.rect("mid_architecture", bx + 8, gy - 54, bw - 16, 54, "#EFE6D6")
    c.rect("mid_architecture", bx + 14, gy - 48, bw - 28, 36, "#263A4C")
    for gi in range(5):
        gx_t = bx + 20 + gi * 34
        gcol = ["#4AA8A6", "#E8BA4C", "#DF6C58", "#5E88C6", "#54A874"][gi]
        c.path("mid_architecture", f"M{gx_t},{gy - 14}L{gx_t},{gy - 38}Q{gx_t + 14},{gy - 48},{gx_t + 28},{gy - 38}L{gx_t + 28},{gy - 14}Z", gcol, a=0.72)
        c.path("lit_night", f"M{gx_t},{gy - 14}L{gx_t},{gy - 38}Q{gx_t + 14},{gy - 48},{gx_t + 28},{gy - 38}L{gx_t + 28},{gy - 14}Z", "#FFE292", a=0.80)
        c.ellipse("lit_night", gx_t + 14, gy - 36, 6.5, 6.5, gcol, a=0.86)
        # Organic bone mullion pillars between arches
        c.path("mid_architecture", f"M{gx_t - 4},{gy - 10}Q{gx_t - 1},{gy - 28},{gx_t - 4},{gy - 48}L{gx_t + 1},{gy - 48}Q{gx_t - 1},{gy - 28},{gx_t + 1},{gy - 10}Z", "#F6EFE2")
    c.rect("mid_architecture", bx + 8, gy - 12, bw - 16, 12, "#D8CCB8")
    # Ground-floor arched oak doorway
    c.path("mid_architecture", f"M{bx + bw * 0.5 - 16},{gy}L{bx + bw * 0.5 - 16},{gy - 24}Q{bx + bw * 0.5},{gy - 34},{bx + bw * 0.5 + 16},{gy - 24}L{bx + bw * 0.5 + 16},{gy}Z", "#4A2E20")
    c.glow_halo(bx + bw * 0.5, gy - 20, 16, "#FFE296", "#E89242", 0.24)


def _draw_flanking_eixample_blocks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Casa Amatller-inspired chocolate & cream stepped gable with diamond sgraffito (x=6..238)
    lx, lw, ltop = 6.0, 232.0, 74.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#E8D4BC", "#C6AE94"))
    for di in range(44):
        dx_a = lx + 12 + (di % 11) * 20
        dy_a = ltop + 6 + (di // 11) * 22
        c.poly("mid_architecture", [(dx_a, dy_a - 4.2), (dx_a + 4.2, dy_a), (dx_a, dy_a + 4.2), (dx_a - 4.2, dy_a)], "#B27A62", a=0.32)
    for st in range(5):
        ins = st * 18
        c.rect("mid_architecture", lx + ins, ltop - 6 - st * 5.5, lw - ins * 2, 6.0, "#7E4838" if st % 2 else "#FAF2E2")
    for wx in (lx + 22, lx + 92, lx + 162):
        for wy in (ltop + 16, ltop + 56):
            c.rect("mid_architecture", wx - 2, wy - 2, 40, 32, "#FAF4E6")
            c.rect("mid_architecture", wx, wy, 36, 28, "#263646")
            c.rect("mid_architecture", wx + 17.4, wy, 1.2, 28, "#4A5C68", a=0.75)
            c.rect("lit_night", wx + 1.4, wy + 1.4, 33.2, 25.2, "#FFE29C", a=0.80)
            c.rect("lit_night", wx + 17.4, wy + 1.0, 1.2, 26, "#362820", a=0.88)
            c.rect("mid_architecture", wx - 3, wy + 29, 42, 2.2, "#7E4838")
    for lp_x in (lx + 46, lx + 92, lx + 138):
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", lx + 12, gy - 54, lw - 24, 54, "#241D1B")
    c.rect("mid_architecture", lx + 14, gy - 52, lw - 28, 38, "#624834")
    c.rect("lit_night", lx + 14, gy - 52, lw - 28, 38, "#FFD888", a=0.74)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#6A3028" if ln == "mid_architecture" else "#481E1A")
        for pi, pcol in enumerate(["#E8A64E", "#D68240", "#F2CE74", "#C86832"]):
            c.ellipse(ln, lx + 30 + pi * 20, gy - 22, 6.2, 3.8, pcol)
        c.rect(ln, lx + 150, gy - 48, 28, 34, "#6A3028")
        c.rect(ln, lx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    c.scalloped_awning("mid_architecture", lx + 6, gy - 68, lw - 12, 14, 10, "#8E2E2C", "#FAF4E4", "#321414")

    # 2. Right: Chamfered Eixample Xamfrà ochre block with green shutters (x=722..954)
    rx, rw, rtop = 722.0, 232.0, 78.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#EAC092", "#C49468"))
    for fi in range(60):
        c.rect("mid_architecture", rx + 6 + ((fi * 29) % 216), rtop + 8 + ((fi * 17) % 130), 4.0, 1.3, "#FDE8D2" if fi % 2 else "#8C6242", a=0.24)
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#FAF2E4", "#FFFBF2", "#8C6848")
    for wx in (rx + 26, rx + 98, rx + 170):
        for wy in (rtop + 16, rtop + 56):
            c.rect("mid_architecture", wx - 5.5, wy, 5.0, 28, "#3E6E52")
            c.rect("mid_architecture", wx + 34.5, wy, 5.0, 28, "#3E6E52")
            c.rect("mid_architecture", wx, wy, 34, 28, "#263646")
            c.rect("mid_architecture", wx + 16.4, wy, 1.2, 28, "#4A5C68", a=0.75)
            c.rect("lit_night", wx + 1.4, wy + 1.4, 31.2, 25.2, "#FFE29C", a=0.80)
            c.rect("lit_night", wx + 16.4, wy + 1.0, 1.2, 26, "#362820", a=0.88)
            c.rect("mid_architecture", wx - 4, wy + 22, 42, 1.5, "#243030")
            c.rect("mid_architecture", wx - 4, wy + 28, 42, 2.0, "#243030")
    c.rect("mid_architecture", rx + 12, gy - 54, rw - 24, 54, "#241D1B")
    c.rect("mid_architecture", rx + 14, gy - 52, rw - 28, 38, "#5A4432")
    c.rect("lit_night", rx + 14, gy - 52, rw - 28, 38, "#FFD888", a=0.74)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#2B5650" if ln == "mid_architecture" else "#1B3A36")
        for bi in range(11):
            c.rect(ln, rx + 22 + bi * 10, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C84B3E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
        c.rect(ln, rx + 150, gy - 48, 28, 34, "#2B5650")
        c.rect(ln, rx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (rx + 46, rx + 90, rx + 134):
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 6, gy - 68, rw - 12, 14, 10, "#2B5650", "#FAF4E4", "#152B28")


def _draw_passeig_de_gracia(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic Gaudí blue-grey hexagonal Passeig de Gràcia pavement tiles!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B2B8BE", "#7A828C"))
    hex_cols = ["#C2C8CE", "#9EA6AE", "#D0D6DC", "#8C949E"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 6) - 2
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 11.0, hex_cols[idx % len(hex_cols)], rx=3.6, a=0.84)
            c.ellipse("ground_surface", x_cur + w * 0.5, ry + 6.5, 2.2, 1.4, "#5E6872", a=0.22)
            x_cur += w
            idx += 1
    for i in range(420):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F0F4F8" if i % 2 else "#424850", a=0.20)

    # Sculpted London plane trees framing Casa Batlló
    c.botanical_tree(266, gy, 118, 29, 21, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=19)
    c.botanical_tree(696, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=37)

    # Iconic Pere Falqués white trencadís Banc-Fanal bench-lamps!
    for lx in (330, 630):
        # Curved white mosaic bench pedestal
        c.path("near_street", f"M{lx - 22},{gy}Q{lx - 20},{gy - 16},{lx},{gy - 18}Q{lx + 20},{gy - 16},{lx + 22},{gy}Z", "#F2ECE0")
        for mi, mcol in enumerate(["#E05248", "#3894A4", "#F2BA42", "#4A9E74", "#3C6EA8"]):
            c.ellipse("near_street", lx - 12 + mi * 6, gy - 7 - (mi % 2) * 2.5, 2.2, 2.0, mcol)
        # Ornate wrought-iron curved lamppost rising from bench center
        c.rect("near_street", lx - 2.0, 148, 4.0, gy - 166, "#242C30")
        c.poly("near_street", [(lx - 9, 148), (lx + 9, 148), (lx + 6, 152), (lx - 6, 152)], "#242C30")
        c.ellipse("near_street", lx, 142, 4.2, 4.8, "#FFF4CE")
        c.ellipse("lit_night", lx, 142, 4.8, 5.4, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 142, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 8, 150), (lx + 8, 150), (lx + 32, gy + 28), (lx - 32, gy + 28)], "#FFD888", a=0.14)


def build_eixample() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "es/barcelona/eixample",
        "Eixample",
        "Casa Batlló · Dragon Roof · Banc-Fanal · Passeig de Gràcia",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_casa_batllo(c)
    _draw_flanking_eixample_blocks(c)
    _draw_passeig_de_gracia(c)
    return c.to_scene_dict()
