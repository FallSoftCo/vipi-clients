"""#106 Le Marais, Paris — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Place des Vosges Red Brick & Arcades (shard-03):
  - Luminous Parisian peach-rose-to-indigo dusk sky with cirrus streaks,
    pastel cumulus, crescent moon & 32 twinkling stars
  - Hero centerpiece: Iconic symmetrical Henri IV PLACE DES VOSGES Pavillon
    du Roi rising at center in rose-terracotta brick with crisp cream
    limestone quoining, steep blue-slate mansard roof, gilded ridge cresting,
    gabled lucarne dormers & triple royal limestone arcades!
  - Flanking red-brick & cream-stone Marais townhouse galleries with
    vaulted ground-floor arcades sheltering a cozy Boulangerie & Art Gallery
    plus hanging lanterns & warm Edison pendants!
  - Shimmering central Place des Vosges fountain basin with arched water
    jets & trimmed emerald parterre boxwood hedges!
  - Foreground: Granite Marais square pavés, sculpted linden trees, green
    Parisian park benches & glowing wrought-iron lampadaires!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_pavillon(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1C295A", "#FFB27A", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 140, grad=lin_grad(0, 52, 0, 196, "#D66E6E", "#FFE6AC", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 240, 114, grad=rad_grad(480, 126, 240, "#FFF7DE", "#E88260", 0.52, 0.0))
    c.cirrus_streak(196, 22, 186, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(732, 20, 194, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(304, 42, 148, 13, "#665E96", "#D28294", "#FFE2BA", a=0.38, seed=17)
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
        sx = 20 + ((i * 263 + (i % 5) * 41 + 11) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Continuous Place des Vosges rose-brick back gallery flanking Pavillon du Roi
    for bx_r, bw_r in [(230, 144), (586, 144)]:
        top_r = 104.0
        c.rect("far_horizon", bx_r, top_r, bw_r, gy - top_r, grad=lin_grad(bx_r, top_r, bx_r + bw_r, top_r, "#C26252", "#9A483C"))
        c.poly("far_horizon", [(bx_r, top_r), (bx_r + 10, top_r - 24), (bx_r + bw_r - 10, top_r - 24), (bx_r + bw_r, top_r)], grad=lin_grad(bx_r, top_r - 24, bx_r, top_r, "#4F627A", "#334254"))
        c.rect("far_horizon", bx_r + 9, top_r - 25.5, bw_r - 18, 2.2, "#D8C6A2")
        # Vertical cream limestone quoin strips
        for qx in (bx_r, bx_r + 48, bx_r + 96, bx_r + bw_r - 8):
            for qy in range(int(top_r), int(gy) - 44, 10):
                c.rect("far_horizon", qx, qy, 8.0, 5.2, "#EFE4D0", a=0.86)
        # Tall white French casements + gabled lucarne dormers
        for wx_r in (bx_r + 16, bx_r + 64, bx_r + 112):
            c.path("far_horizon", f"M{wx_r - 2},{top_r - 8}Q{wx_r + 9},{top_r - 20},{wx_r + 20},{top_r - 8}L{wx_r + 20},{top_r}L{wx_r - 2},{top_r}Z", "#EFE4D0")
            c.rect("far_horizon", wx_r + 2, top_r - 9, 14, 8, "#2A3846")
            for ry_r in (top_r + 10, top_r + 42):
                c.rect("far_horizon", wx_r - 1.5, ry_r - 1.5, 21, 27, "#FAF2E4")
                c.rect("far_horizon", wx_r, ry_r, 18, 24, "#243442")
                if ((wx_r // 48) + (ry_r // 32)) % 2 == 0 and not (242 <= wx_r <= 278 or 682 <= wx_r <= 718):
                    c.rect("lit_night", wx_r + 1.4, ry_r + 1.4, 15.2, 21.2, "#FFE29C", a=0.72)
        # Ground-floor limestone vaulted arcades
        c.rect("far_horizon", bx_r, gy - 44, bw_r, 44, "#E6D8C2")
        for ax_i in (bx_r + 24, bx_r + 72, bx_r + 120):
            c.path("far_horizon", f"M{ax_i - 14},{gy}L{ax_i - 14},{gy - 26}Q{ax_i},{gy - 40},{ax_i + 14},{gy - 26}L{ax_i + 14},{gy}Z", "#2E2422")
            c.path("lit_night", f"M{ax_i - 10},{gy}L{ax_i - 10},{gy - 25}Q{ax_i},{gy - 35},{ax_i + 10},{gy - 25}L{ax_i + 10},{gy}Z", "#FFD888", a=0.62)

    # HERO CENTERPIECE: PAVILLON DU ROI (tall royal pavilion rising dead-center cx=480!)
    cx, pw, ptop = 480.0, 216.0, 74.0
    left_p = cx - pw * 0.5
    c.rect("mid_landmark", left_p, ptop, pw, gy - ptop, grad=lin_grad(left_p, ptop, left_p + pw, ptop, "#CC6654", "#984438"))
    # Steep royal blue-slate mansard roof with golden cresting & finials!
    c.poly("mid_landmark", [(left_p - 4, ptop), (left_p + 18, 34), (left_p + pw - 18, 34), (left_p + pw + 4, ptop)], grad=lin_grad(left_p, 34, left_p, ptop, "#526882", "#2F3E50"))
    c.rect("mid_landmark", left_p + 16, 32, pw - 32, 3.2, "#E8C66A")
    for fx_r in (left_p + 18, cx, left_p + pw - 18):
        c.rect("mid_landmark", fx_r - 1.0, 20, 2.0, 14, "#E8C66A")
        c.ellipse("mid_landmark", fx_r, 20, 2.4, 2.4, "#F6D87A")
    # Classic cream limestone quoins & weathered brick courses
    for qx in (left_p, left_p + 52, left_p + 156, left_p + pw - 10):
        for qy in range(int(ptop), int(gy) - 46, 10):
            c.rect("mid_landmark", qx, qy, 10.0, 5.4, "#F2E8D6", a=0.88)
    for bi in range(64):
        c.rect("mid_landmark", left_p + 12 + ((bi * 29) % 192), ptop + 8 + ((bi * 17) % 102), 5.0, 1.8, "#DE8270" if bi % 2 else "#6E2E26", a=0.28)
    # 3 Lucarne dormers & 2 stories of crisp tall French casements
    for dx_l in (cx - 64, cx, cx + 64):
        c.path("mid_landmark", f"M{dx_l - 12},{ptop - 12}Q{dx_l},{ptop - 28},{dx_l + 12},{ptop - 12}L{dx_l + 12},{ptop}L{dx_l - 12},{ptop}Z", "#F2E8D6")
        c.rect("mid_landmark", dx_l - 7.5, ptop - 14, 15, 13, "#263644")
        c.rect("lit_night", dx_l - 6.2, ptop - 12.6, 12.4, 10.2, "#FFE29C", a=0.76)
        for ry_l in (ptop + 12, ptop + 48):
            c.rect("mid_landmark", dx_l - 14, ry_l - 2, 28, 32, "#FAF2E4")
            c.rect("mid_landmark", dx_l - 12, ry_l, 24, 28, "#243442")
            c.rect("mid_landmark", dx_l - 0.6, ry_l, 1.2, 28, "#5A6A74", a=0.78)
            c.rect("lit_night", dx_l - 10.6, ry_l + 1.4, 21.2, 25.2, "#FFE29C", a=0.80)
            c.rect("lit_night", dx_l - 0.6, ry_l + 1.0, 1.2, 26, "#362820", a=0.88)
    # Ground-floor grand limestone triple royal arcade!
    c.rect("mid_landmark", left_p, gy - 50, pw, 50, "#EAE0CC")
    for ax_p, aw_p in [(cx - 64, 22), (cx, 32), (cx + 64, 22)]:
        c.path("mid_landmark", f"M{ax_p - aw_p * 0.5},{gy}L{ax_p - aw_p * 0.5},{gy - 30}Q{ax_p},{gy - 46},{ax_p + aw_p * 0.5},{gy - 30}L{ax_p + aw_p * 0.5},{gy}Z", "#2E2422")
        c.path("lit_night", f"M{ax_p - aw_p * 0.36},{gy}L{ax_p - aw_p * 0.36},{gy - 29}Q{ax_p},{gy - 40},{ax_p + aw_p * 0.36},{gy - 29}L{ax_p + aw_p * 0.36},{gy}Z", "#FFE096", a=0.72)

    # Central Square Louis XIII trimmed parterre hedges & limestone fountain!
    for hx_g in (294, 594):
        c.rect("mid_water", hx_g, gy - 12, 72, 12, "#2F6644", rx=3.0)
        c.rect("mid_water", hx_g + 4, gy - 14, 64, 4.0, "#4A8856", rx=2.0)
    # Classic stone fountain basin centered below Pavillon du Roi
    c.rect("near_street", cx - 34, gy - 10, 68, 10, "#DFD5C4", rx=2.0)
    c.rect("near_street", cx - 30, gy - 11, 60, 3.0, "#48849C")
    c.rect("near_street", cx - 4.0, gy - 26, 8.0, 16, "#E6DEC8")
    c.ellipse("near_street", cx, gy - 26, 12, 3.2, "#EFE8D6")
    for dx_j in (-8, 8):
        c.path("near_street", f"M{cx},{gy - 28}Q{cx + dx_j},{gy - 38},{cx + dx_j * 1.8},{gy - 12}", "#D6F0F8", a=0.58)


def _draw_marais_arcades(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for bx, bw, btop, awc, is_left in [
        (6.0, 224.0, 78.0, "#2F6652", True),
        (730.0, 224.0, 80.0, "#8E2834", False),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#C86252", "#9A4438"))
        c.poly("mid_architecture", [(bx - 2, btop), (bx + 12, btop - 22), (bx + bw - 12, btop - 22), (bx + bw + 2, btop)], grad=lin_grad(bx, btop - 22, bx, btop, "#50647C", "#324052"))
        c.rect("mid_architecture", bx + 11, btop - 23.5, bw - 22, 2.5, "#E8C66A", a=0.80)
        for qx in (bx, bx + bw - 9):
            for qy in range(int(btop), int(gy) - 54, 10):
                c.rect("mid_architecture", qx, qy, 9.0, 5.2, "#F2E8D6", a=0.86)
        for fi in range(60):
            c.rect("mid_architecture", bx + 10 + ((fi * 29) % 204), btop + 10 + ((fi * 17) % 128), 4.6, 1.6, "#DE8270" if fi % 2 else "#6E2E26", a=0.28)
        for dx_m in (bx + 36, bx + 100, bx + 164):
            c.path("mid_architecture", f"M{dx_m},{btop - 11}Q{dx_m + 12},{btop - 22},{dx_m + 24},{btop - 11}L{dx_m + 24},{btop}L{dx_m},{btop}Z", "#F0E6D2")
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

        # Ground-floor limestone arcade gallery storefront
        c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
        c.rect("mid_architecture", bx + 14, gy - 52, bw - 28, 38, "#624834")
        c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.74)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, awc if ln == "mid_architecture" else "#201818")
            if is_left:
                for pi, pcol in enumerate(["#E8A64E", "#D68240", "#F2CE74", "#C86832"]):
                    c.ellipse(ln, bx + 32 + pi * 22, gy - 22, 6.2, 3.8, pcol)
            else:
                for ai in range(4):
                    c.rect(ln, bx + 26 + ai * 26, gy - 40, 18, 22, "#FAF2E4")
                    c.rect(ln, bx + 29 + ai * 26, gy - 37, 12, 16, ["#C84B3E", "#3D7294", "#E0A83C", "#4A8258"][ai])
            c.rect(ln, bx + 150, gy - 48, 28, 34, awc)
            c.rect(ln, bx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        for lp_x in (bx + 44, bx + 88, bx + 132):
            c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 14, 10, awc, "#FAF4E4", "#1E1616")


def _draw_marais_square(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B8B0A2", "#787066"))
    stone_cols = ["#C8C0B2", "#A49C90", "#D6CEBE", "#928A7E"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.0, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.6, "#F6EFE2", a=0.25)
            x_cur += w
            idx += 1
    for i in range(420):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6EFE4" if i % 2 else "#423E38", a=0.20)

    for bx_s in (322, 600):
        c.rect("near_street", bx_s, gy - 11, 38, 2.8, "#2F6652", rx=0.8)
        c.rect("near_street", bx_s, gy - 16, 38, 2.8, "#387860", rx=0.8)
        c.rect("near_street", bx_s + 3, gy - 16, 2.4, 16, "#243030")
        c.rect("near_street", bx_s + 32, gy - 16, 2.4, 16, "#243030")

    c.botanical_tree(258, gy, 118, 29, 21, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=23)
    c.botanical_tree(702, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=41)

    for lx in (232, 388, 572, 728):
        c.rect("near_street", lx - 1.7, 152, 3.4, gy - 152, "#243430")
        c.poly("near_street", [(lx - 5.2, 152), (lx + 5.2, 152), (lx + 3.8, 156), (lx - 3.8, 156)], "#243430")
        c.poly("near_street", [(lx - 4.2, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.2, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#243430")
        c.ellipse("lit_night", lx, 148, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 8, 154), (lx + 8, 154), (lx + 30, gy + 28), (lx - 30, gy + 28)], "#FFD888", a=0.14)


def build_le_marais() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "fr/paris/le_marais",
        "Le Marais",
        "Place des Vosges · Rose Brick Arcades · Pavillon du Roi",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_pavillon(c)
    _draw_marais_arcades(c)
    _draw_marais_square(c)
    return c.to_scene_dict()
