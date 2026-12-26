"""#110 Provence, France — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Valensole Lavender, Mas & Cypress (shard-03):
  - Sun-drenched golden-lavender Provençal sunset sky over Mont Ventoux
    and Luberon ridges with cirrus streaks, cumulus, crescent moon & stars
  - Sweeping converging perspective rows of luminous purple, royal-lavender,
    lilac & deep-plum blossoming lavender fields filling the valley!
  - Hero centerpiece: Golden-limestone MAS PROVENÇAL farmhouse & stone
    chapel crowned with curved Roman terracotta barrel-tile roofs, iconic
    Provençal sky-blue wooden shutters, arched timber doorway & towering
    sentinel Mediterranean cypresses!
  - Left flank: Dry-stone vaulted borie hut, silvery-green olive trees &
    wicker harvest baskets brimming with lavender sheaves!
  - Foreground: Warm ochre Provençal gravel country lane (ZERO brick grid!),
    dry-stone edging, wooden lavender cart & warm courtyard lanterns!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_cypress(c: PlaceSceneCanvas, x: float, base_y: float, h: float, w: float, layer: str = "mid_landmark") -> None:
    c.rect(layer, x - 1.6, base_y - 12, 3.2, 12, "#5E402E")
    c.path(
        layer,
        f"M{_r(x)},{_r(base_y - h)}Q{_r(x - w * 0.72)},{_r(base_y - h * 0.56)},{_r(x - w * 0.52)},{_r(base_y - 10)}"
        f"Q{_r(x)},{_r(base_y - 5)},{_r(x + w * 0.52)},{_r(base_y - 10)}"
        f"Q{_r(x + w * 0.72)},{_r(base_y - h * 0.56)},{_r(x)},{_r(base_y - h)}Z",
        grad=lin_grad(x - w * 0.5, base_y - h, x + w * 0.5, base_y - 10, "#467048", "#1E3A26"),
    )
    c.path(
        layer,
        f"M{_r(x)},{_r(base_y - h + 4)}Q{_r(x - w * 0.55)},{_r(base_y - h * 0.58)},{_r(x - w * 0.36)},{_r(base_y - 14)}"
        f"L{_r(x - w * 0.08)},{_r(base_y - 14)}Z",
        "#64925A",
        a=0.35,
    )


def _draw_sky_and_lavender_valley(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 194, grad=lin_grad(0, 0, 0, 194, "#24306C", "#FFBA7E", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 138, grad=lin_grad(0, 52, 0, 194, "#DE7A80", "#FFE8B4", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 250, 114, grad=rad_grad(480, 126, 250, "#FFF8DE", "#EE8E66", 0.52, 0.0))
    c.cirrus_streak(186, 22, 192, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(742, 20, 196, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(278, 42, 152, 13, "#6E64A2", "#DA8A9E", "#FFE4BE", a=0.38, seed=17)
    c.cumulus_bank(704, 38, 160, 14, "#605896", "#CA8298", "#FAD8B4", a=0.36, seed=31)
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
        sx = 20 + ((i * 281 + (i % 5) * 41 + 19) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Layered Mont Ventoux & Luberon warm violet-gold mountain ridges
    c.path("far_horizon", "M0,162Q156,112,334,142Q480,108,658,138Q820,106,960,148L960,192L0,192Z", "#82749E", a=0.72)
    c.path("far_horizon", "M0,174Q180,136,374,158Q548,128,742,156Q860,136,960,166L960,200L0,200Z", "#76648E", a=0.85)
    # Distant sunlit hilltop Provençal stone village specks & olive ridges on Luberon slopes
    for hx_v, hy_v, hw_v, hh_v in [(126, 134, 18, 12), (146, 130, 14, 16), (262, 138, 16, 12), (684, 132, 20, 14), (706, 128, 14, 16), (824, 126, 22, 14)]:
        c.rect("far_horizon", hx_v, hy_v, hw_v, hh_v, "#DFC49C", a=0.72)
        c.poly("far_horizon", [(hx_v - 2, hy_v), (hx_v + hw_v * 0.5, hy_v - 6), (hx_v + hw_v + 2, hy_v)], "#A8563E", a=0.78)
        c.rect("lit_night", hx_v + 4, hy_v + 4, 3.2, 4.0, "#FFE29A", a=0.75)
    # Sun-drenched golden hillside base beneath the purple lavender rows
    c.rect("mid_water", 0, 166, PLACE_VB_W, gy - 166, grad=lin_grad(0, 166, 0, gy, "#846A9A", "#563E7A"))

    # SWEEPING CONVERGING PERSPECTIVE LAVENDER ROWS (all vanishing toward cx=480, y=156!)
    vp_x, vp_y = 480.0, 152.0
    lav_cols = ["#8C5EB2", "#6E4098", "#A678CC", "#583082", "#9A6AC2", "#7848A2"]
    for row_i in range(28):
        t_x = (row_i - 13.5) / 13.5
        bx_bot = vp_x + t_x * 620.0
        bx_top = vp_x + t_x * 168.0
        hw_b = 11.0
        hw_t = 2.6
        # Earth furrow gap behind blossom ridge
        c.poly("mid_water", [(bx_top - hw_t * 1.15, 166), (bx_top + hw_t * 1.15, 166), (bx_bot + hw_b * 1.25, gy), (bx_bot - hw_b * 1.25, gy)], "#7B6A52", a=0.55)
        c.poly("mid_water", [(bx_top - hw_t, 166), (bx_top + hw_t, 166), (bx_bot + hw_b, gy), (bx_bot - hw_b, gy)], lav_cols[row_i % len(lav_cols)])
        # Individual dappled sunlit blossom tufts marching down each row!
        for k in range(18):
            tk = (k + 0.3) / 18.0
            tk2 = tk ** 1.35
            fx = bx_top + (bx_bot - bx_top) * tk2
            fy = 167 + (gy - 168) * tk2
            if -12 <= fx <= PLACE_VB_W + 12:
                rx_f = 2.0 + tk2 * 8.0
                ry_f = 1.2 + tk2 * 3.8
                c.ellipse("mid_water", fx, fy, rx_f, ry_f, "#C296E4" if (k + row_i) % 3 == 0 else "#4C2870", a=0.55)


def _draw_mas_provencal_and_flanks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO CENTERPIECE: Golden-limestone MAS PROVENÇAL farmhouse & sentinel cypresses (cx=480)
    cx = 480.0
    mx_l, mw, mtop = cx - 94, 188.0, 114.0
    c.rect("mid_landmark", mx_l, mtop, mw, gy - mtop - 52, grad=lin_grad(mx_l, mtop, mx_l + mw, mtop, "#F0CFA0", "#C49E72"))
    # Reached all the way to ground behind lavender rows
    c.rect("mid_landmark", mx_l, mtop, mw, gy - mtop, grad=lin_grad(mx_l, mtop, mx_l + mw, mtop, "#F0CFA0", "#C49E72"))
    for fi in range(68):
        c.rect("mid_landmark", mx_l + 6 + ((fi * 29) % 176), mtop + 8 + ((fi * 17) % 100), 5.2, 2.0, "#FFF0CE" if fi % 2 else "#96744E", a=0.28)
    # Roman terracotta barrel-tile pitched roof & scalloped tile ridge!
    c.poly("mid_landmark", [(mx_l - 8, mtop), (cx, mtop - 30), (mx_l + mw + 8, mtop)], grad=lin_grad(cx - 96, mtop - 30, cx + 96, mtop, "#C86A48", "#8A3E2A"))
    for tx_r in range(int(mx_l - 4), int(mx_l + mw + 4), 10):
        c.ellipse("mid_landmark", tx_r + 3, mtop + 1.5, 4.4, 2.4, "#D87A56" if (tx_r // 10) % 2 else "#A44E36")
    # Classic Provençal stone chimney & small arched stone bell-gable chapel wing
    c.rect("mid_landmark", cx + 44, mtop - 38, 13, 24, "#DFBC90")
    c.rect("mid_landmark", cx + 42, mtop - 40, 17, 3.0, "#B85C40")
    c.poly("mid_landmark", [(mx_l - 34, mtop + 28), (mx_l - 12, mtop + 8), (mx_l + 2, mtop + 28)], "#C06444")
    c.rect("mid_landmark", mx_l - 32, mtop + 28, 34, gy - mtop - 28, "#E8C698")
    # Iconic Provençal lavender-blue wooden louvered shutters & arched barn door!
    for wx in (mx_l + 22, mx_l + 78, mx_l + 134):
        c.rect("mid_landmark", wx - 5.5, mtop + 18, 5.0, 26, "#628EA8")
        c.rect("mid_landmark", wx + 22.5, mtop + 18, 5.0, 26, "#628EA8")
        c.rect("mid_landmark", wx, mtop + 18, 22, 26, "#2A3644")
        c.rect("lit_night", wx + 1.4, mtop + 19.4, 19.2, 23.2, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 10.5, mtop + 19.0, 1.0, 24, "#362820", a=0.88)
    c.path("mid_landmark", f"M{cx - 16},{gy}L{cx - 16},{gy - 34}Q{cx},{gy - 48},{cx + 16},{gy - 34}L{cx + 16},{gy}Z", "#3B2820")
    c.path("lit_night", f"M{cx - 11},{gy}L{cx - 11},{gy - 32}Q{cx},{gy - 42},{cx + 11},{gy - 32}L{cx + 11},{gy}Z", "#FFD888", a=0.72)

    # Sentinel dark-emerald Provençal cypresses framing the Mas!
    for cy_x, cy_h, cy_w in [(302, 128, 17), (326, 108, 14), (350, 136, 18), (602, 132, 18), (628, 110, 14), (654, 124, 16)]:
        _draw_cypress(c, cy_x, gy, cy_h, cy_w, "mid_landmark")

    # Left flank: Dry-stone vaulted Provençal BORIE hut & wicker lavender harvest baskets!
    bx_h = 114.0
    c.path("mid_architecture", f"M{bx_h - 48},{gy}Q{bx_h - 42},{gy - 72},{bx_h},{gy - 84}Q{bx_h + 42},{gy - 72},{bx_h + 48},{gy}Z", grad=lin_grad(bx_h - 46, gy - 84, bx_h + 46, gy, "#DFCEB4", "#A4927A"))
    for fi_b in range(62):
        tx_b = ((fi_b * 23) % 78) - 39
        ty_b = ((fi_b * 13) % 62) + 8
        c.rect("mid_architecture", bx_h + tx_b, gy - ty_b, 8.0, 2.8, "#F2E6D2" if fi_b % 2 else "#847460", a=0.35)
    c.path("mid_architecture", f"M{bx_h - 14},{gy}L{bx_h - 14},{gy - 34}Q{bx_h},{gy - 48},{bx_h + 14},{gy - 34}L{bx_h + 14},{gy}Z", "#2E241E")
    c.ellipse("lit_night", bx_h, gy - 26, 3.0, 3.4, "#FFE498", a=0.88)
    c.glow_halo(bx_h, gy - 26, 14, "#FFE296", "#E89242", 0.26)
    # Wicker lavender harvest baskets
    for bk_x in (194, 224):
        c.poly("near_street", [(bk_x - 9, gy), (bk_x + 9, gy), (bk_x + 12, gy - 12), (bk_x - 12, gy - 12)], "#B4864E")
        c.ellipse("near_street", bk_x, gy - 13, 12.0, 5.2, "#8E5CB8")
        c.ellipse("near_street", bk_x - 3, gy - 15, 5.5, 3.2, "#BA8EE2")

    # Right flank: Warm stone Savonnerie / Lavender Atelier cottage
    rx, rw, rtop = 744.0, 198.0, 108.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#EED0A2", "#BE986A"))
    for fi_r in range(52):
        c.rect("mid_architecture", rx + 6 + ((fi_r * 29) % 184), rtop + 8 + ((fi_r * 17) % 102), 5.0, 2.0, "#FFF0CE" if fi_r % 2 else "#8E6E4A", a=0.28)
    c.poly("mid_architecture", [(rx - 8, rtop), (rx + rw * 0.5, rtop - 26), (rx + rw + 8, rtop)], grad=lin_grad(rx, rtop - 26, rx + rw, rtop, "#C86A48", "#8A3E2A"))
    for wx in (rx + 28, rx + 92, rx + 148):
        c.rect("mid_architecture", wx - 5.0, rtop + 22, 4.5, 28, "#628EA8")
        c.rect("mid_architecture", wx + 22.5, rtop + 22, 4.5, 28, "#628EA8")
        c.rect("mid_architecture", wx, rtop + 22, 22, 28, "#2A3644")
        c.rect("lit_night", wx + 1.4, rtop + 23.4, 19.2, 25.2, "#FFE29C", a=0.80)
    c.scalloped_awning("mid_architecture", rx + 10, gy - 54, rw - 20, 12, 9, "#7B50A2", "#FAF4E4", "#362248")
    c.rect("mid_architecture", rx + 18, gy - 42, rw - 36, 42, "#5E4632")
    c.rect("lit_night", rx + 18, gy - 42, rw - 36, 42, "#FFD888", a=0.72)


def _draw_provence_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm golden-ochre Provençal limestone gravel lane (ZERO brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D2B88E", "#987E5A"))
    # Soft organic earth ruts & warm sunlit sand sweep
    c.path("ground_surface", f"M0,{gy + 22}Q240,{gy + 16},480,{gy + 24}Q720,{gy + 32},960,{gy + 20}L960,{gy + 46}Q720,{gy + 58},480,{gy + 48}Q240,{gy + 40},0,{gy + 46}Z", "#C0A478", a=0.58)
    c.path("ground_surface", f"M0,{gy + 62}Q280,{gy + 54},540,{gy + 66}Q760,{gy + 74},960,{gy + 62}L960,320L0,320Z", "#8C724E", a=0.52)
    # Low rustic dry-stone restanque edging along top of lane
    for sx_d in range(0, int(PLACE_VB_W), 18):
        sw_d = 12 + ((sx_d * 7) % 8)
        c.rect("ground_surface", sx_d + 1, gy - 2.5, sw_d, 7.0, "#DED0B8" if (sx_d // 18) % 2 else "#BEAE92", rx=2.6, a=0.90)
    # Natural ochre gravel pebbles, dappled limestone flecks & lavender verge sprigs
    for i in range(620):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 6 + ((i * 31 + (i // 17) * 11) % 78)
        c.ellipse("ground_surface", fx, fy, 1.4 + (i % 3) * 0.7, 0.9 + (i % 2) * 0.4, "#F6E8CC" if i % 3 == 0 else "#6A543C" if i % 2 else "#AE9268", a=0.38)
    for si_v in range(44):
        sx_v = 10 + ((si_v * 73) % 940)
        c.ellipse("ground_surface", sx_v, gy + 1.5, 4.2, 2.6, "#8C5EB2" if si_v % 3 else "#4E7848", a=0.82)
        c.ellipse("ground_surface", sx_v + 1.8, gy - 0.5, 2.0, 2.0, "#BA8EE2" if si_v % 3 else "#749E66", a=0.80)

    # Silvery-green Provençal olive trees framing the lane
    c.botanical_tree(256, gy, 108, 28, 20, "#4E684E", "#6E8E6A", "#9AB892", "#C8DCBE", seed=23)
    c.botanical_tree(708, gy, 110, 29, 21, "#4E684E", "#6E8E6A", "#9AB892", "#C8DCBE", seed=41)

    # Vintage Provençal wrought-iron courtyard lanterns casting warm Blue-Hour pools
    for lx in (176, 378, 582, 742):
        c.rect("near_street", lx - 1.6, 158, 3.2, gy - 158, "#2A3032")
        c.poly("near_street", [(lx - 4.8, 158), (lx + 4.8, 158), (lx + 3.4, 162), (lx - 3.4, 162)], "#2A3032")
        c.ellipse("near_street", lx, 153, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 153, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 153, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 158), (lx + 7, 158), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)


def build_provence() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "fr/provence",
        "Provence",
        "Lavender Fields · Mas Provençal · Cypresses · Borie",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_lavender_valley(c)
    _draw_mas_provencal_and_flanks(c)
    _draw_provence_lane(c)
    return c.to_scene_dict()
