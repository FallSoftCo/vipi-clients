"""#101 Gothic Quarter, Barcelona — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Pont del Bisbe & Barcelona Cathedral (shard-03):
  - Intimate Catalan amber-to-deep-indigo dusk sky peeking over towering
    medieval honey-limestone Barri Gòtic walls, cirrus streaks, crescent
    moon & 32 stars
  - Hero landmark behind the bridge: Iconic BARCELONA CATHEDRAL with
    flamboyant Gothic central octagonal spire, twin slender bell towers,
    stepped buttresses, crocketed pinnacles & glowing lancet rose window!
  - Iconic skybridge framing the alley: Carved stone PONT DEL BISBE
    (Bishop's Bridge) arching high across Carrer del Bisbe with trefoil
    gallery arcades, Gothic stone cornice & warm lamp glow beneath the arch!
  - Flanking honey-limestone medieval buildings with ashlar block coursing,
    pointed arched doorways, wooden louvered shutters, bougainvillea-draped
    Juliette balconies, artisan bookshop & warm chocolatería interiors!
  - Foreground: Worn pale limestone Barri Gòtic flagstones, glowing
    wall-mounted wrought-iron alley lanterns & warm Blue-Hour ground pools!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_cathedral(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A2454", "#F4A46A", 0.0, 0.96))
    c.rect("sky_haze", 0, 54, PLACE_VB_W, 140, grad=lin_grad(0, 54, 0, 198, "#C66466", "#FFE0A4", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 134, 210, 118, grad=rad_grad(480, 134, 210, "#FFF6DA", "#DE7A54", 0.50, 0.0))
    c.cirrus_streak(286, 20, 160, 2.8, "#FFE6CC", 0.28)
    c.cirrus_streak(678, 22, 168, 3.0, "#F2C0D4", 0.28)
    c.cumulus_bank(396, 38, 128, 11, "#5C548E", "#BE7A90", "#FAD8B2", a=0.34, seed=13)
    c.cumulus_bank(612, 36, 134, 12, "#524C88", "#B4768C", "#F6D0AC", a=0.32, seed=29)
    mx, my = 606.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 233 + (i % 5) * 37 + 17) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Distant Gothic roofs & warm alley mist behind the bridge
    c.rect("far_horizon", 220, 146, 520, gy - 146, grad=lin_grad(220, 146, 220, gy, "#846A62", "#4E3E3A"))
    for fi in range(60):
        c.rect("far_horizon", 230 + ((fi * 41) % 496), 152 + ((fi * 17) % 72), 6.0, 2.2, "#A88A78" if fi % 2 else "#3E302C", a=0.28)

    # HERO LANDMARK: BARCELONA CATHEDRAL rising majestically behind Pont del Bisbe (cx=480)
    cx = 480.0
    c.rect("mid_landmark", cx - 96, 126, 192, gy - 126, grad=lin_grad(cx - 96, 126, cx + 96, 126, "#D6BEA0", "#9E8468"))
    for ay in range(134, int(gy) - 8, 9):
        c.rect("mid_landmark", cx - 94, ay, 188, 0.8, "#6E5844", a=0.24)
    # Central Gothic gable & glowing stained-glass rosette
    c.poly("mid_landmark", [(cx - 46, 126), (cx, 88), (cx + 46, 126)], "#DEC6A6")
    c.ellipse("mid_landmark", cx, 148, 13.5, 13.5, "#2A3242")
    for p_i in range(10):
        ang = math.radians(p_i * 36)
        pcol = ["#E86E54", "#F4CE5C", "#3D8EA6", "#B6526A"][p_i % 4]
        c.ellipse("mid_landmark", cx + math.cos(ang) * 7.6, 148 + math.sin(ang) * 7.6, 2.6, 2.6, pcol, a=0.88)
        c.ellipse("lit_night", cx + math.cos(ang) * 7.6, 148 + math.sin(ang) * 7.6, 2.6, 2.6, pcol, a=0.95)
    c.ellipse("mid_landmark", cx, 148, 4.4, 4.4, "#F8DC70")
    c.ellipse("lit_night", cx, 148, 4.8, 4.8, "#FFF4C0", a=0.96)
    c.glow_halo(cx, 148, 22, "#FFE096", "#E89242", 0.30)

    # Central soaring octagonal Gothic lantern spire
    c.rect("mid_landmark", cx - 18, 66, 36, 62, grad=lin_grad(cx - 18, 66, cx + 18, 66, "#E2CAAA", "#A68A6E"))
    for lx_s in (cx - 10, cx - 2, cx + 6):
        c.path("mid_landmark", f"M{lx_s},90L{lx_s},74Q{lx_s + 2.5},69,{lx_s + 5},74L{lx_s + 5},90Z", "#2E3038")
        c.path("lit_night", f"M{lx_s + 0.8},88.5L{lx_s + 0.8},75Q{lx_s + 2.5},71,{lx_s + 4.2},75L{lx_s + 4.2},88.5Z", "#FFE498", a=0.72)
    c.poly("mid_landmark", [(cx - 20, 66), (cx, 16), (cx + 20, 66)], grad=lin_grad(cx - 18, 16, cx + 18, 66, "#D8BEA0", "#94785E"))
    for py_c in (56, 46, 36, 27):
        w_c = 18 * (py_c - 16) / 50.0
        c.ellipse("mid_landmark", cx - w_c - 1, py_c, 1.8, 1.8, "#F2DEC0")
        c.ellipse("mid_landmark", cx + w_c + 1, py_c, 1.8, 1.8, "#F2DEC0")
    c.rect("mid_landmark", cx - 0.9, 9, 1.8, 8, "#E8C46A")

    # Twin slender Gothic flanking bell towers & flying buttress pinnacles
    for tx_g in (cx - 72, cx + 72):
        c.rect("mid_landmark", tx_g - 15, 58, 30, gy - 58, grad=lin_grad(tx_g - 15, 58, tx_g + 15, 58, "#D8BEA0", "#987E62"))
        c.poly("mid_landmark", [(tx_g - 17, 58), (tx_g, 28), (tx_g + 17, 58)], "#C6AC8E")
        for wx_t in (tx_g - 8, tx_g + 2):
            c.path("mid_landmark", f"M{wx_t},89L{wx_t},69Q{wx_t + 3},64,{wx_t + 6},69L{wx_t + 6},89Z", "#2E2E36")
            c.path("lit_night", f"M{wx_t + 0.8},87.5L{wx_t + 0.8},70Q{wx_t + 3},66,{wx_t + 5.2},70L{wx_t + 5.2},87.5Z", "#FFE296", a=0.70)
        c.rect("mid_landmark", tx_g - 0.8, 22, 1.6, 7, "#E8C46A")

    # Pointed Cathedral main portal at alley level
    c.path("mid_landmark", f"M{cx - 22},{gy}L{cx - 22},{gy - 36}Q{cx},{gy - 58},{cx + 22},{gy - 36}L{cx + 22},{gy}Z", "#3C2D24")
    c.path("lit_night", f"M{cx - 14},{gy}L{cx - 14},{gy - 34}Q{cx},{gy - 48},{cx + 14},{gy - 34}L{cx + 14},{gy}Z", "#FFD888", a=0.68)


def _draw_medieval_buildings_and_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left & Right towering honey-limestone Barri Gòtic ashlar facades!
    for side, bx, bw, btop, w_hi, w_lo, shutter_c, awning_c, is_left in [
        ("L", 0.0, 266.0, 34.0, "#DFC4A0", "#B49674", "#4A6E56", "#8E2E2C", True),
        ("R", 694.0, 266.0, 38.0, "#D6B896", "#AA8C6A", "#3B5A70", "#2B5650", False),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        # Rich ashlar stone block coursing & subtle weathering flecks
        for ay in range(int(btop) + 12, int(gy) - 54, 14):
            c.rect("mid_architecture", bx + 2, ay, bw - 4, 0.9, "#6A543E", a=0.22)
        for fi in range(74):
            fx = bx + 6 + ((fi * 31 + (fi // 7) * 11) % int(bw - 18))
            fy = btop + 10 + ((fi * 19) % 138)
            c.rect("mid_architecture", fx, fy, 7.0, 3.0, "#F0D8B8" if fi % 3 == 0 else "#7E644C", a=0.24)
        c.cornice_dentils("mid_architecture", bx, btop - 3, bw, 6.5, "#EDE0CC", "#FAF2E4", "#6E5640")
        # 2 tall stories of Gothic arched windows cleanly clear of awnings + stone string course
        c.rect("mid_architecture", bx, gy - 78, bw, 3.2, "#EFE2CE", a=0.85)
        for row_i, ry in enumerate((btop + 22, btop + 74)):
            for wx in (bx + 28, bx + 104, bx + 180):
                c.rect("mid_architecture", wx - 6, ry + 6, 5.5, 28, shutter_c)
                c.rect("mid_architecture", wx + 36.5, ry + 6, 5.5, 28, shutter_c)
                c.path("mid_architecture", f"M{wx},{ry + 34}L{wx},{ry + 10}Q{wx + 18},{ry - 2},{wx + 36},{ry + 10}L{wx + 36},{ry + 34}Z", "#F2E6D2")
                c.path("mid_architecture", f"M{wx + 2.2},{ry + 33}L{wx + 2.2},{ry + 11}Q{wx + 18},{ry + 1},{wx + 33.8},{ry + 11}L{wx + 33.8},{ry + 33}Z", "#263442")
                c.rect("mid_architecture", wx + 17.4, ry + 5, 1.2, 28, "#4A5C68", a=0.72)
                if (row_i + int(wx // 40)) % 2 == 0:
                    c.path("lit_night", f"M{wx + 2.8},{ry + 32}L{wx + 2.8},{ry + 12}Q{wx + 18},{ry + 3},{wx + 33.2},{ry + 12}L{wx + 33.2},{ry + 32}Z", "#FFE29C", a=0.78)
                    c.rect("lit_night", wx + 17.4, ry + 5.5, 1.2, 26.5, "#362820", a=0.88)
                # Wrought-iron Juliette balcony & trailing bougainvillea
                c.rect("mid_architecture", wx - 5, ry + 24, 46, 1.5, "#222A2E")
                c.rect("mid_architecture", wx - 5, ry + 34, 46, 1.8, "#222A2E")
                for b_i in range(0, 44, 6):
                    c.rect("mid_architecture", wx - 3 + b_i, ry + 24, 1.2, 10, "#222A2E")
                if row_i == 1 and wx in (bx + 104, bx + 180):
                    for bi, bcol in enumerate(["#D44272", "#E86488", "#3E7246", "#D44272"]):
                        c.ellipse("mid_architecture", wx + 4 + bi * 9.5, ry + 23 + (bi % 2) * 3, 3.8, 3.0, bcol)
        # Ground-floor medieval stone arcade shopfront
        c.rect("mid_architecture", bx + 14, gy - 54, bw - 28, 54, "#241D1B")
        c.rect("mid_architecture", bx + 16, gy - 52, bw - 32, 38, "#5A4432")
        c.rect("lit_night", bx + 16, gy - 52, bw - 32, 38, "#FFD888", a=0.74)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 16, gy - 14, bw - 32, 14, awning_c if ln == "mid_architecture" else "#201818")
            if is_left:
                for pi, pcol in enumerate(["#E8A64E", "#D68240", "#F2CE74", "#C86832", "#E8A64E"]):
                    c.ellipse(ln, bx + 38 + pi * 22, gy - 22, 6.2, 3.8, pcol)
            else:
                for bi in range(12):
                    c.rect(ln, bx + 28 + bi * 11, gy - 32 + (bi % 2) * 2, 7.0, 16 - (bi % 2) * 2, ["#C84B3E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
            c.rect(ln, bx + 184, gy - 48, 30, 34, awning_c)
            c.rect(ln, bx + 188, gy - 44, 22, 20, "#FFE8A8", a=0.86)
        for lp_x in (bx + 54, bx + 104, bx + 154):
            c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
            c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 8, gy - 68, bw - 16, 14, 11, awning_c, "#FAF4E4", "#1E1616")

    # ICONIC SKYBRIDGE: PONT DEL BISBE spanning between the two medieval walls (x=256..704, y=94..136)!
    # Drawn on near_street so it gracefully arches IN FRONT of Barcelona Cathedral!
    c.path(
        "near_street",
        "M256,118L256,164Q360,118,480,118Q600,118,704,164L704,118Z",
        grad=lin_grad(256, 118, 704, 164, "#DFC8A6", "#A68E6E"),
    )
    # Dark shadowed soffit arch curve beneath the bridge
    c.path("near_street", "M256,164Q360,118,480,118Q600,118,704,164L704,168Q600,124,480,124Q360,124,256,168Z", "#4A3A2E")
    # Carved covered gallery box with pointed neo-Gothic trifoil arcades
    c.rect("near_street", 256, 94, 448, 28, grad=lin_grad(256, 94, 256, 122, "#EAD6B6", "#BE9E7C"))
    c.rect("near_street", 256, 91, 448, 4.0, "#FAF2E4")
    c.rect("near_street", 256, 121, 448, 3.2, "#8A7056")
    for wx_p in range(280, 672, 28):
        c.path("near_street", f"M{wx_p},116L{wx_p},102Q{wx_p + 8},95,{wx_p + 16},102L{wx_p + 16},116Z", "#263038")
        c.path("lit_night", f"M{wx_p + 1.4},114.5L{wx_p + 1.4},103Q{wx_p + 8},97,{wx_p + 14.6},103L{wx_p + 14.6},114.5Z", "#FFE49E", a=0.80)
        c.rect("near_street", wx_p + 7.4, 98, 1.2, 17, "#DFC8A6")
    # Sculpted hanging bridge finial medallion & Gothic crenellations + hanging lantern
    for cx_m in range(264, 700, 18):
        c.rect("near_street", cx_m, 88, 9, 4.2, "#EAD6B6")
    c.ellipse("near_street", 480, 126, 6.5, 4.5, "#F2DEC0")
    c.ellipse("near_street", 480, 126, 2.8, 2.2, "#6E5640")
    c.rect("near_street", 479.2, 129, 1.6, 5.5, "#222A2E")
    c.ellipse("near_street", 480, 136, 3.2, 3.6, "#FFF4CE")
    c.ellipse("lit_night", 480, 136, 3.8, 4.2, "#FFEAA8", a=0.96)
    c.glow_halo(480, 136, 16, "#FFE498", "#F2A258", 0.28)
    # Climbing Mediterranean ivy tendrils framing bridge piers
    for ix_b, dir_i in [(262, 1), (698, -1)]:
        for k_i in range(18):
            c.ellipse("near_street", ix_b + dir_i * (3 + (k_i % 4) * 3.5), 118 + k_i * 6.0, 3.8, 2.8, "#38683E" if k_i % 2 else "#4E824E", a=0.88)


def _draw_gothic_flagstones_and_lanterns(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B8AE9E", "#7C746A"))
    stone_cols = ["#C8BCAE", "#A49B8E", "#D4C9BA", "#92897E"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 11.0, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.6, "#F4EDE2", a=0.26)
            x_cur += w
            idx += 1
    for i in range(420):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6EFE4" if i % 2 else "#423E38", a=0.20)

    # Wall-mounted wrought-iron Barri Gòtic alley lanterns with dramatic Blue-Hour pools
    for lx, arm_dir in [(266, 1), (694, -1)]:
        gx_l = lx + arm_dir * 18
        c.rect("near_street", min(lx, gx_l), 156, 18, 2.2, "#222A2E")
        c.poly("near_street", [(gx_l - 5, 158), (gx_l + 5, 158), (gx_l + 4, 168), (gx_l - 4, 168)], "#FFF4CE")
        c.poly("near_street", [(gx_l - 6, 158), (gx_l, 152), (gx_l + 6, 158)], "#222A2E")
        c.ellipse("lit_night", gx_l, 163, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(gx_l, 163, 20, "#FFE498", "#F2A258", 0.34)
        c.poly("lit_night", [(gx_l - 8, 170), (gx_l + 8, 170), (gx_l + 36, gy + 32), (gx_l - 36, gy + 32)], "#FFD888", a=0.16)

    # Potted terracotta olive trees flanking the alley doorway edges
    for ptx in (292, 668):
        c.poly("near_street", [(ptx - 7, gy), (ptx + 7, gy), (ptx + 9, gy - 12), (ptx - 9, gy - 12)], "#B85E42")
        c.rect("near_street", ptx - 1.4, gy - 26, 2.8, 15, "#6E4C34")
        c.ellipse("near_street", ptx, gy - 29, 9.5, 6.8, "#5A7E56")
        c.ellipse("near_street", ptx - 4, gy - 31, 4.5, 3.6, "#7A9E70")


def build_gothic() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "es/barcelona/gothic",
        "Gothic Quarter",
        "Pont del Bisbe · Barcelona Cathedral · Barri Gòtic",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_cathedral(c)
    _draw_medieval_buildings_and_bridge(c)
    _draw_gothic_flagstones_and_lanterns(c)
    return c.to_scene_dict()
