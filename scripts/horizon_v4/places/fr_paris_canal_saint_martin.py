"""#104 Canal Saint-Martin, Paris — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Passerelle Footbridge & Quai de Valmy (shard-03):
  - Romantic Parisian peach-rose-to-cobalt dusk sky with cirrus streaks,
    pastel cumulus, crescent moon & 32 twinkling stars
  - Hero centerpiece: Iconic mint-green cast-iron Venetian footbridge
    (Passerelle) arching over the calm emerald Canal Saint-Martin with
    curved railings, granite abutment steps, lock-gate wall & shimmering
    water reflections!
  - Moored vintage red-and-cream péniche barge with glowing cabin portholes
    floating beneath arching chestnut canopies!
  - Flanking 10e arrondissement Parisian buildings: slate-zinc mansards,
    gabled dormers, terracotta chimneys, continuous wrought-iron balconies,
    cozy Bistrot & Librairie/Fromagerie storefronts with scalloped awnings!
  - Foreground: Granite quay pavés, sculpted chestnut trees, classic green
    Parisian park bench, bistro terrace tables & glowing lampadaires!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_canal_and_footbridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 194, grad=lin_grad(0, 0, 0, 194, "#1C2B5C", "#FFB07A", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 138, grad=lin_grad(0, 52, 0, 194, "#D27072", "#FFE6B0", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 240, 114, grad=rad_grad(480, 126, 240, "#FFF7DC", "#E88462", 0.50, 0.0))
    c.cirrus_streak(204, 22, 184, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(732, 20, 196, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(312, 40, 144, 13, "#645E96", "#CE8294", "#FFE2BA", a=0.38, seed=17)
    c.cumulus_bank(686, 38, 156, 14, "#5A548E", "#C27E92", "#FAD6B2", a=0.36, seed=31)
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
        sx = 20 + ((i * 251 + (i % 5) * 39 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Background Quai de Jemmapes 10e arrondissement pastel facades behind the canal!
    for bx_r, bw_r, bh_r, wall_c in [
        (232, 74, 88, "#EED8C2"),
        (306, 70, 96, "#DCE0D2"),
        (376, 68, 84, "#F2E2CC"),
        (444, 72, 92, "#E4C8BC"),
        (516, 68, 86, "#D6DEE4"),
        (584, 70, 94, "#F0D8B8"),
        (654, 74, 88, "#E2D2C8"),
    ]:
        top_r = 186 - bh_r
        c.rect("far_horizon", bx_r, top_r, bw_r, bh_r, wall_c)
        c.poly("far_horizon", [(bx_r, top_r), (bx_r + 8, top_r - 12), (bx_r + bw_r - 8, top_r - 12), (bx_r + bw_r, top_r)], "#546274")
        c.rect("far_horizon", bx_r + 12, top_r - 19, 8, 8, "#C8BEB2")
        for ry in range(int(top_r) + 12, 166, 22):
            for wx_r in range(bx_r + 10, bx_r + bw_r - 12, 18):
                c.rect("far_horizon", wx_r, ry, 9, 13, "#2A3846")
                t_b = max(0.0, min(1.0, (wx_r + 4.5 - 310.0) / 340.0))
                mt_b = 1.0 - t_b
                arch_top = mt_b * mt_b * 144 + 2 * mt_b * t_b * 86 + t_b * t_b * 144
                arch_bot = mt_b * mt_b * 170 + 2 * mt_b * t_b * 114 + t_b * t_b * 170
                hits_bridge = 306 <= wx_r + 9 and wx_r <= 654 and ry + 13 >= arch_top - 2 and ry <= arch_bot + 2
                if ((wx_r // 18) + (ry // 22)) % 2 == 0 and not hits_bridge and not (242 <= wx_r <= 278 or 682 <= wx_r <= 718):
                    c.rect("lit_night", wx_r + 1.0, ry + 1.0, 7.0, 11.0, "#FFE29C", a=0.72)

    # Shimmering emerald-teal Canal Saint-Martin basin & stone quay embankments
    c.rect("mid_water", 220, 180, 520, 52, grad=lin_grad(220, 180, 220, 232, "#245864", "#153642"))
    # Opposite stone canal coping wall & iron rail
    c.rect("mid_water", 220, 174, 520, 9, "#C8BFA8")
    c.rect("mid_water", 220, 171, 520, 1.8, "#26463D")
    # Ripples, reflected bridge arch & pastel facade reflections
    for gi in range(60):
        gx_w = 232 + ((gi * 49 + (gi % 5) * 13) % 496)
        gy_w = 186 + ((gi * 7) % 38)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.3, "#B8DCD8" if gi % 2 else "#FFE2A2", a=0.34)
        c.rect("lit_night", gx_w + 2, gy_w, 10 + (gi % 3) * 5, 1.1, "#FFD882", a=0.28)
    # Mirrored mint-green arch reflection on the water
    c.path("mid_water", "M340,192Q480,224,620,192L616,192Q480,218,344,192Z", "#70A892", a=0.32)

    # Moored vintage red-and-cream Parisian péniche barge (left of bridge)
    c.poly("mid_landmark", [(278, 194), (392, 194), (384, 210), (286, 210)], "#8C2E32")
    c.rect("mid_landmark", 282, 196, 106, 2.5, "#F2E6D4")
    c.rect("mid_landmark", 302, 184, 58, 11, "#F4ECDC")
    for px_p in (310, 326, 342):
        c.rect("mid_landmark", px_p, 187.5, 9, 5.2, "#243646")
        c.rect("lit_night", px_p + 0.9, 188.3, 7.2, 3.6, "#FFE6A2", a=0.92)
    c.glow_halo(326, 190, 12, "#FFE498", "#E89242", 0.24)
    # Small potted red geraniums along barge roof
    for gx_b in (306, 320, 334, 348):
        c.ellipse("mid_landmark", gx_b, 183, 2.8, 2.2, "#D84862")

    # Canal lock stone weir & timber lock gate right of bridge
    c.rect("mid_landmark", 594, 182, 10, 44, "#9A9284")
    c.rect("mid_landmark", 604, 184, 48, 8, "#3F3026")
    c.rect("mid_landmark", 606, 182, 44, 2.4, "#7E5E44")

    # HERO CENTERPIECE: Iconic Mint-Green Cast-Iron Venetian FOOTBRIDGE (Passerelle, cx=480)!
    # Drawn on near_street so it gracefully arches over the canal basin & barge!
    # Left & right granite abutment stairways
    for ax_s, dir_a in [(296, 1), (664, -1)]:
        c.rect("near_street", ax_s - 18, 162, 36, gy - 162, "#C8C0B2")
        for st in range(5):
            sx_r = ax_s + dir_a * (st * 6) - (0 if dir_a > 0 else 6)
            c.rect("near_street", sx_r, 150 + st * 4, 8, 4.0, "#DED6C8")
    # Graceful sweeping mint-green arched steel deck girder
    c.path(
        "near_street",
        "M310,162Q480,104,650,162L650,170Q480,114,310,170Z",
        grad=lin_grad(310, 114, 650, 166, "#78AE9A", "#4C7E6C"),
    )
    # Dark underside arch rib shadow
    c.path("near_street", "M314,170Q480,114,646,170L646,173Q480,118,314,173Z", "#2B4D42")
    # Top arched safety handrail & delicate vertical cast-iron balusters!
    c.path("near_street", "M310,144Q480,86,650,144L650,147Q480,90,310,147Z", "#629682")
    c.path("near_street", "M310,152Q480,94,650,152L650,153.6Q480,96,310,153.6Z", "#4D7C6A")
    for bi in range(29):
        t = bi / 28.0
        mt = 1.0 - t
        bx_f = 310 + t * 340
        by_top = mt * mt * 144 + 2 * mt * t * 86 + t * t * 144
        by_bot = mt * mt * 163 + 2 * mt * t * 105 + t * t * 163
        c.rect("near_street", bx_f - 0.9, by_top, 1.8, by_bot - by_top, "#4D7C6A")
    # Brass lantern solidly anchored to the bridge arch apex (y=115)!
    c.rect("near_street", 479.0, 100, 2.0, 17, "#243430")
    c.ellipse("near_street", 480, 98, 3.8, 4.2, "#FFF4CE")
    c.ellipse("lit_night", 480, 98, 4.4, 4.8, "#FFEAA8", a=0.96)
    c.glow_halo(480, 98, 18, "#FFE498", "#F2A258", 0.30)


def _draw_10e_townhouses(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for bx, bw, btop, w_hi, w_lo, awc, is_left in [
        (6.0, 224.0, 78.0, "#F2DEC8", "#CCB49C", "#A8383C", True),
        (730.0, 224.0, 80.0, "#D8E2E4", "#AABAC0", "#2F6652", False),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        for fi in range(60):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 210), btop + 10 + ((fi * 17) % 128), 4.0, 1.3, "#FFF9EE" if fi % 2 else "#8A7E74", a=0.25)
        # Slate-zinc Parisian mansard roof, gabled dormers & terracotta chimney pots
        c.poly("mid_architecture", [(bx - 2, btop), (bx + 12, btop - 22), (bx + bw - 12, btop - 22), (bx + bw + 2, btop)], grad=lin_grad(bx, btop - 22, bx, btop, "#5A6C80", "#3A4858"))
        c.rect("mid_architecture", bx + 11, btop - 23.5, bw - 22, 2.5, "#C8D0D8", a=0.80)
        for ch_x in (bx + 20, bx + bw - 34):
            c.rect("mid_architecture", ch_x, btop - 32, 14, 10, "#D8CCB8")
            c.rect("mid_architecture", ch_x + 2, btop - 37, 3.6, 5.5, "#B6644A")
            c.rect("mid_architecture", ch_x + 8.4, btop - 37, 3.6, 5.5, "#B6644A")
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
                for bi in range(11):
                    c.rect(ln, bx + 22 + bi * 10, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C84B3E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
            c.rect(ln, bx + 150, gy - 48, 28, 34, awc)
            c.rect(ln, bx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        for lp_x in (bx + 44, bx + 88, bx + 132):
            c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 14, 10, awc, "#FAF4E4", "#1F1616")


def _draw_canal_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#ABA69C", "#706A64"))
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

    # Cast-iron canal mooring bollards on the granite abutments + sidewalk bistro tables
    for blx in (296, 664):
        c.rect("near_street", blx - 3.8, gy - 11, 7.6, 11, "#2A3432", rx=1.2)
        c.rect("near_street", blx - 5.2, gy - 13, 10.4, 2.8, "#3B4A46", rx=1.0)
        c.ellipse("near_street", blx, gy - 6.5, 5.2, 2.2, "#C69E68")
    for tx_c in (202, 756):
        c.rect("near_street", tx_c - 10, gy - 14, 20, 2.2, "#FAF2E4")
        c.rect("near_street", tx_c - 1.1, gy - 12, 2.2, 12, "#243030")
        c.rect("near_street", tx_c - 5.5, gy - 0.8, 11, 1.5, "#243030")
        c.ellipse("lit_night", tx_c, gy - 15.5, 1.6, 1.8, "#FFF2BA", a=0.92)

    # Sculpted Parisian chestnut trees flanking the mint-green footbridge
    c.botanical_tree(258, gy, 118, 29, 21, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=19)
    c.botanical_tree(702, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=37)

    # Classic green-iron Parisian lampadaires casting golden Blue-Hour pools
    for lx in (232, 388, 572, 728):
        c.rect("near_street", lx - 1.7, 152, 3.4, gy - 152, "#243430")
        c.poly("near_street", [(lx - 5.2, 152), (lx + 5.2, 152), (lx + 3.8, 156), (lx - 3.8, 156)], "#243430")
        c.poly("near_street", [(lx - 4.2, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.2, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#243430")
        c.ellipse("lit_night", lx, 148, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 8, 154), (lx + 8, 154), (lx + 30, gy + 28), (lx - 30, gy + 28)], "#FFD888", a=0.14)


def build_canal_saint_martin() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "fr/paris/canal_saint_martin",
        "Canal Saint-Martin",
        "Mint Footbridge · Péniche Barge · Lock Basin · Quai de Valmy",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_canal_and_footbridge(c)
    _draw_10e_townhouses(c)
    _draw_canal_promenade(c)
    return c.to_scene_dict()
