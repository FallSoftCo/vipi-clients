"""#103 Paris, France — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Eiffel Tower, Seine & Bouquinistes (shard-03):
  - Luminous Parisian champagne-rose-to-indigo dusk sky with cirrus streaks,
    cumulus banks, crescent moon & 32 twinkling stars
  - Hero landmark: Iconic LA TOUR EIFFEL soaring at center with sweeping
    parabolic wrought-iron legs, grand base arch, open lattice cross-bracing
    revealing dusk sky behind, 1st & 2nd observation decks, sparkling
    champagne lights & rotating summit beacon at Blue Hour!
  - Shimmering Seine river with arched limestone bridge reflections &
    calligraphic water glints reflecting the Eiffel glow!
  - Flanking cream-limestone Haussmann apartments with slate-blue zinc
    mansard roofs, gabled dormers, terracotta chimney pots, continuous
    wrought-iron balconies, cozy Boulangerie & Librairie storefronts!
  - Foreground: Seine quay stone parapet crowned by classic forest-green
    open bouquiniste bookstalls with vintage prints, Parisian chestnut
    trees, granite pavés & ornate glowing lampadaires!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_eiffel(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 194, grad=lin_grad(0, 0, 0, 194, "#1C295A", "#FFB47C", 0.0, 0.96))
    c.rect("sky_haze", 0, 54, PLACE_VB_W, 136, grad=lin_grad(0, 54, 0, 194, "#D66E6E", "#FFE8B2", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 124, 246, 114, grad=rad_grad(480, 124, 246, "#FFF7DE", "#E88260", 0.52, 0.0))
    c.cirrus_streak(196, 22, 188, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(732, 20, 196, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(304, 42, 148, 13, "#665E96", "#D28294", "#FFE2BA", a=0.38, seed=19)
    c.cumulus_bank(686, 38, 160, 14, "#5A548E", "#C47E92", "#FAD6B2", a=0.36, seed=37)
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
        sx = 20 + ((i * 241 + (i % 5) * 41 + 17) % 920)
        sy = 7 + ((i * 37 + (i // 3) * 21 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Distant Parisian Haussmann rooftops & soft Left Bank tree canopy lining the Seine
    for bx_r, bw_r, bh_r in [(230, 62, 62), (294, 58, 68), (354, 54, 60), (552, 54, 62), (608, 60, 68), (670, 62, 60)]:
        c.rect("far_horizon", bx_r, 188 - bh_r, bw_r, bh_r, "#B8A69E", a=0.80)
        c.poly("far_horizon", [(bx_r, 188 - bh_r), (bx_r + 6, 180 - bh_r), (bx_r + bw_r - 6, 180 - bh_r), (bx_r + bw_r, 188 - bh_r)], "#5A6678", a=0.85)
        for wx_r in range(bx_r + 8, bx_r + bw_r - 10, 14):
            c.rect("far_horizon", wx_r, 198 - bh_r, 6.5, 10, "#384252", a=0.72)
            if (wx_r // 14) % 2 == 0:
                c.rect("lit_night", wx_r + 0.8, 199 - bh_r, 4.9, 8.0, "#FFE29C", a=0.70)

    # Soft riverside trees along distant Seine bank behind Eiffel base
    c.path("mid_water", "M220,192Q360,168,480,170Q600,168,740,192Z", "#3B6644", a=0.88)
    for i in range(44):
        c.ellipse("mid_water", 236 + ((i * 37) % 488), 178 + ((i * 9) % 14), 10.5, 6.0, "#2E563A" if i % 2 else "#4B7A4E", a=0.90)

    # Shimmering Seine River & arched limestone Pont d'Iéna bridge
    c.rect("mid_water", 0, 190, PLACE_VB_W, 42, grad=lin_grad(0, 190, 0, 232, "#2D5270", "#1A3248"))
    # Distant multi-arch bridge spanning the Seine
    c.rect("mid_water", 220, 191, 520, 6.5, "#C8B8A2")
    for ax_b in (284, 382, 480, 578, 676):
        c.path("mid_water", f"M{ax_b - 38},206Q{ax_b},192,{ax_b + 38},206L{ax_b + 38},197L{ax_b - 38},197Z", "#C8B8A2")
        c.path("mid_water", f"M{ax_b - 34},206Q{ax_b},195,{ax_b + 34},206Z", "#1D384F")
    for gi in range(52):
        gx_w = 230 + ((gi * 53) % 500)
        gy_w = 199 + ((gi * 5) % 12)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.2, "#D6E8F2" if gi % 2 else "#FFE2A2", a=0.34)
        c.rect("lit_night", gx_w + 2, gy_w, 10 + (gi % 3) * 5, 1.1, "#FFD882", a=0.36)
    # Warm Eiffel reflection shimmering cleanly on the visible Seine strip (above parapet!)
    for ry_e, rw_e in [(200, 40), (203, 32), (206, 26), (209, 20), (211.5, 14)]:
        c.rect("lit_night", 480 - rw_e * 0.5, ry_e, rw_e, 1.6, "#FFE096", a=0.38)

    # HERO LANDMARK: LA TOUR EIFFEL (cx=480, open parabolic iron silhouette!)
    cx = 480.0
    iron_hi, iron_lo = "#9E785E", "#5A4236"
    # Outer parabolic sweeping tower body (left & right tapering legs leaving sky visible through center!)
    c.path(
        "mid_landmark",
        f"M{cx - 46},192Q{cx - 32},144,{cx - 22},120L{cx - 10},120Q{cx - 16},144,{cx - 26},192Z",
        grad=lin_grad(cx - 46, 120, cx - 10, 192, iron_hi, iron_lo),
    )
    c.path(
        "mid_landmark",
        f"M{cx + 46},192Q{cx + 32},144,{cx + 22},120L{cx + 10},120Q{cx + 16},144,{cx + 26},192Z",
        grad=lin_grad(cx + 10, 120, cx + 46, 192, iron_hi, iron_lo),
    )
    # Iconic grand base arch spanning between the legs
    c.path(
        "mid_landmark",
        f"M{cx - 30},192Q{cx},146,{cx + 30},192L{cx + 25},192Q{cx},154,{cx - 25},192Z",
        "#6C5040",
    )
    # Middle tier legs (1st deck -> 2nd deck)
    c.path(
        "mid_landmark",
        f"M{cx - 22},116Q{cx - 14},90,{cx - 10},78L{cx - 4},78Q{cx - 7},90,{cx - 12},116Z",
        iron_hi,
    )
    c.path(
        "mid_landmark",
        f"M{cx + 22},116Q{cx + 14},90,{cx + 10},78L{cx + 4},78Q{cx + 7},90,{cx + 12},116Z",
        iron_lo,
    )
    # Upper slender tapering spire & observation deck (2nd deck -> top)
    c.poly("mid_landmark", [(cx - 9, 75), (cx - 3.6, 28), (cx + 3.6, 28), (cx + 9, 75)], grad=lin_grad(cx - 9, 28, cx + 9, 75, iron_hi, iron_lo))
    # Subtle lattice cross-bars between legs
    for ly, lw_b in [(142, 34), (132, 30), (104, 22), (92, 18), (62, 12), (48, 8.5)]:
        c.rect("mid_landmark", cx - lw_b * 0.5, ly, lw_b, 1.5, "#6E5242", a=0.85)
    # 1st, 2nd & summit horizontal gallery platforms
    for dy, dw, dh in [(115, 52, 5.2), (74, 28, 4.6), (25, 10, 4.0)]:
        c.rect("mid_landmark", cx - dw * 0.5, dy, dw, dh, "#86644E")
        c.rect("mid_landmark", cx - dw * 0.5 - 1, dy, dw + 2, 1.4, "#D6B08A")
        c.rect("lit_night", cx - dw * 0.44, dy + 1.2, dw * 0.88, dh - 2.0, "#FFE498", a=0.86)
    # Antenna spire & glowing rotating summit beacon!
    c.rect("mid_landmark", cx - 0.9, 10, 1.8, 16, "#7A5A48")
    c.ellipse("lit_night", cx, 23, 3.0, 3.0, "#FFF8D4", a=0.98)
    c.glow_halo(cx, 23, 18, "#FFE6A2", "#F4A456", 0.34)
    c.poly("lit_night", [(cx, 22), (cx + 128, 6), (cx + 128, 28)], "#FFF2C0", a=0.14)
    # Sparkling champagne-gold tower lights at Blue Hour (strictly above parapet!)
    for si in range(42):
        frac = si / 41.0
        sy_e = 30 + frac * 154
        half_w = 3.2 + (frac ** 1.45) * 34.0
        side_s = -1 if si % 2 else 1
        c.ellipse("lit_night", cx + side_s * half_w * (0.45 if si % 3 else 0.9), sy_e, 1.15, 1.15, "#FFF4C4", a=0.90)


def _draw_haussmann_blocks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for side, bx, bw, btop, awc, is_left in [
        ("L", 6.0, 224.0, 76.0, "#8E2834", True),
        ("R", 730.0, 224.0, 78.0, "#2B5650", False),
    ]:
        # Iconic cream-limestone Lutetian Haussmann facade
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F2E8D6", "#CEC2AE"))
        for fi in range(62):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 210), btop + 10 + ((fi * 17) % 128), 4.0, 1.3, "#FFF9EE" if fi % 2 else "#9A8E7E", a=0.26)
        # Signature slate-blue zinc Parisian mansard roof, gabled dormers & terracotta chimneys!
        c.poly("mid_architecture", [(bx - 2, btop), (bx + 12, btop - 24), (bx + bw - 12, btop - 24), (bx + bw + 2, btop)], grad=lin_grad(bx, btop - 24, bx, btop, "#607084", "#3E4A5A"))
        c.rect("mid_architecture", bx + 11, btop - 25.5, bw - 22, 2.5, "#C8D0D8", a=0.80)
        for ch_x in (bx + 20, bx + bw - 34):
            c.rect("mid_architecture", ch_x, btop - 34, 14, 11, "#D8CCB8")
            c.rect("mid_architecture", ch_x + 2, btop - 39, 3.6, 5.5, "#B6644A")
            c.rect("mid_architecture", ch_x + 8.4, btop - 39, 3.6, 5.5, "#B6644A")
        for dx_m in (bx + 36, bx + 100, bx + 164):
            c.path("mid_architecture", f"M{dx_m},{btop - 12}Q{dx_m + 12},{btop - 24},{dx_m + 24},{btop - 12}L{dx_m + 24},{btop}L{dx_m},{btop}Z", "#E8DEC8")
            c.rect("mid_architecture", dx_m + 4.5, btop - 12, 15, 11, "#2A3846")
            c.rect("lit_night", dx_m + 5.5, btop - 11, 13, 9, "#FFE29C", a=0.76)

        # Tall French windows + continuous wrought-iron Haussmann balconies (2nd & 5th floor style)
        c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#FAF4E8", "#FFFDF6", "#9E9282")
        for row_i, wy in enumerate((btop + 16, btop + 56)):
            for wx in (bx + 22, bx + 92, bx + 162):
                c.rect("mid_architecture", wx - 2, wy - 2, 40, 34, "#FAF4E8")
                c.rect("mid_architecture", wx, wy, 36, 30, "#243442")
                c.rect("mid_architecture", wx + 17.4, wy, 1.2, 30, "#4A5C68", a=0.78)
                c.rect("mid_architecture", wx, wy + 13, 36, 1.1, "#4A5C68", a=0.72)
                if (row_i + int(wx // 40)) % 2 == 0 or True:
                    c.rect("lit_night", wx + 1.4, wy + 1.4, 33.2, 27.2, "#FFE29C", a=0.80)
                    c.rect("lit_night", wx + 17.4, wy + 1.0, 1.2, 28, "#362820", a=0.88)
                    c.rect("lit_night", wx + 1.4, wy + 13, 33.2, 1.1, "#362820", a=0.84)
            # Continuous ornate black wrought-iron Parisian balcony rail!
            c.rect("mid_architecture", bx + 6, wy + 22, bw - 12, 1.5, "#222A30")
            c.rect("mid_architecture", bx + 6, wy + 31, bw - 12, 2.2, "#222A30")
            for b_i in range(0, int(bw - 14), 8):
                c.rect("mid_architecture", bx + 8 + b_i, wy + 22, 1.2, 9.5, "#222A30")

        # Ground-floor Parisian Boulangerie (left) & Librairie (right)
        c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
        c.rect("mid_architecture", bx + 14, gy - 52, bw - 28, 38, "#624834")
        c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.74)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, awc if ln == "mid_architecture" else "#201818")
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
        c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 14, 10, awc, "#FAF4E4", "#1F1616")


def _draw_seine_quay_and_bouquinistes(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm limestone Seine quay parapet wall framing the foreground promenade
    c.rect("near_street", 232, gy - 16, 496, 16, grad=lin_grad(232, gy - 16, 232, gy, "#D6CEBE", "#A89E8E"))
    c.rect("near_street", 230, gy - 19, 500, 4.0, "#EFE8D8")

    # Iconic forest-green Parisian BOUQUINISTE bookstalls along the quay!
    for bqx in (306, 566):
        c.rect("near_street", bqx, gy - 30, 62, 13, "#26523E")
        c.rect("near_street", bqx - 1, gy - 32, 64, 3.0, "#386E56")
        # Raised open lid revealing vintage art prints & book spines
        c.poly("near_street", [(bqx + 2, gy - 32), (bqx + 8, gy - 46), (bqx + 54, gy - 46), (bqx + 60, gy - 32)], "#1D4030")
        for bi in range(6):
            c.rect("near_street", bqx + 8 + bi * 7.8, gy - 43, 6.2, 10, ["#E8CE9C", "#D46A52", "#4E82A4", "#E2B24C", "#FAF2E2", "#8E4A56"][bi])

    # Granite Parisian quay pavés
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

    # Sculpted Parisian chestnut trees flanking the Eiffel vista
    c.botanical_tree(258, gy, 118, 29, 21, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=17)
    c.botanical_tree(702, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=31)

    # Ornate Parisian green-iron lampadaires casting golden Blue-Hour pools
    for lx in (232, 392, 568, 728):
        c.rect("near_street", lx - 1.7, 152, 3.4, gy - 152, "#243430")
        c.poly("near_street", [(lx - 5.2, 152), (lx + 5.2, 152), (lx + 3.8, 156), (lx - 3.8, 156)], "#243430")
        c.poly("near_street", [(lx - 4.2, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.2, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#243430")
        c.ellipse("lit_night", lx, 148, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 8, 154), (lx + 8, 154), (lx + 30, gy + 28), (lx - 30, gy + 28)], "#FFD888", a=0.14)


def build_paris() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "fr/paris",
        "Paris",
        "Eiffel Tower · Seine · Haussmann Mansards · Bouquinistes",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_eiffel(c)
    _draw_haussmann_blocks(c)
    _draw_seine_quay_and_bouquinistes(c)
    return c.to_scene_dict()
