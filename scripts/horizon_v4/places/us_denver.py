"""#031 Denver, Colorado, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Mile High City editorial craft:
  - High-altitude Colorado golden-amber sunset glowing over edge-to-edge snow-capped
    Rocky Mountain Front Range peaks (2-plane sunlit apricot / cool-indigo alpine facets)
  - Iconic downtown Denver skyline: curved-crown Cash Register Building (Wells Fargo
    Center), gleaming 24k gold Colorado State Capitol dome & lit glass high-rises
  - Hero historic Beaux-Arts DENVER UNION STATION: soaring triple arched Palladian
    Great Hall windows, cream-sandstone pilasters, flanking red-brick wings, modern
    sculpted white PTFE Train Hall wing canopy & iconic glowing crimson rooftop sign
  - Wynkoop Plaza with dancing turquoise fountain jets, golden autumn cottonwoods,
    LoDo brick roastery corner w/ Edison festoons, warm globe lamps & sandstone pavers!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_rockies(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#DE8D6E", "#FFE4BA", 0.0, 0.72),
    )
    c.cirrus_streak(188, 22, 212, 3.8, "#FFE6CA", 0.30)
    c.cirrus_streak(714, 24, 200, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(166, 56, 186, 20, "#9482A8", "#D0929C", "#FDE2BA", a=0.38, seed=4)
    c.cumulus_bank(776, 50, 196, 22, "#8C7CA2", "#CC8E9A", "#FCDAB4", a=0.36, seed=8)

    # ===== Snow-Capped Rocky Mountain Front Range (2-plane faceted alpine silhouettes!) =====
    base_y = 228.0
    # Far misty lavender-blue alpine ridge
    c.poly(
        "far_horizon",
        [
            (0, base_y), (0, 128), (64, 96), (124, 118), (192, 84), (256, 116),
            (324, 92), (398, 122), (476, 86), (558, 114), (636, 94), (712, 118),
            (796, 82), (878, 112), (960, 96), (960, base_y),
        ],
        grad=lin_grad(0, 82, 0, base_y, "#848EA8", "#5E6884"),
        a=0.72,
    )
    # Nearer crisp craggy asymmetrical Rocky Mountain massifs (Longs Peak & Front Range couloirs!)
    # Left massif (asymmetrical flat-top Longs Peak diamond + shoulder ridge)
    c.poly("far_horizon", [(0, 174), (42, 118), (68, 92), (92, 96), (118, 126), (156, 134), (178, 174)], "#8D96B2")
    c.poly("far_horizon", [(68, 92), (92, 96), (118, 126), (156, 134), (178, 174), (82, 174), (74, 128)], "#4B5674")
    c.poly("far_horizon", [(68, 92), (48, 114), (62, 116), (72, 128), (78, 108)], "#FCECE0", a=0.88)
    c.poly("far_horizon", [(84, 96), (92, 96), (108, 120), (94, 116)], "#B8CBE0", a=0.76)

    # Center-left jagged alpine massif (behind Union Station left shoulder)
    c.poly("far_horizon", [(128, 176), (186, 108), (218, 82), (242, 102), (266, 94), (318, 162)], "#929BB6")
    c.poly("far_horizon", [(218, 82), (242, 102), (266, 94), (318, 162), (234, 176), (222, 120)], "#485472")
    c.poly("far_horizon", [(218, 82), (192, 110), (208, 112), (216, 126), (224, 104)], "#FDEEE2", a=0.86)
    c.poly("far_horizon", [(248, 100), (266, 94), (288, 122), (262, 118)], "#B6CADF", a=0.74)

    # Right Front Range sweeping ridge (behind Cash Register & Capitol)
    c.poly("far_horizon", [(536, 180), (588, 116), (624, 92), (656, 108), (702, 100), (748, 76), (776, 86), (824, 134), (864, 116), (906, 90), (960, 126), (960, 180)], "#8D96B2")
    c.poly("far_horizon", [(624, 92), (656, 108), (674, 180), (626, 180)], "#4A5674")
    c.poly("far_horizon", [(748, 76), (776, 86), (824, 134), (824, 180), (754, 180), (748, 118)], "#485472")
    c.poly("far_horizon", [(906, 90), (960, 126), (960, 180), (904, 180)], "#4C5876")
    # Crisp snow couloirs
    c.poly("far_horizon", [(624, 92), (602, 114), (618, 116), (626, 130)], "#FCECE0", a=0.86)
    c.poly("far_horizon", [(748, 76), (718, 106), (736, 110), (744, 128), (752, 100)], "#FDEEE2", a=0.90)
    c.poly("far_horizon", [(752, 82), (776, 86), (796, 112), (766, 108)], "#B6CADF", a=0.76)
    c.poly("far_horizon", [(906, 90), (882, 114), (898, 116), (906, 128)], "#FCECE0", a=0.84)

    # ===== Downtown Denver Skyline: Cash Register Building + Golden Capitol Dome =====
    # Stepped Denver office towers framing right side (x=616..816)
    for tx, tw, th, col in [
        (614, 34, 88, "#586882"),
        (652, 28, 102, "#627490"),
        (736, 36, 114, "#4C5E78"),
        (776, 32, 92, "#5E6E8A"),
    ]:
        c.rect("far_horizon", tx, base_y - th, tw, th, col, a=0.90)
        c.rect("far_horizon", tx, base_y - th, 2.2, th, "#FCD8B6", a=0.38)
        for wy in range(int(base_y - th + 10), int(base_y - 26), 10):
            cols = max(2, int((tw - 6) // 8))
            cw = (tw - 8) / cols
            for ci in range(cols):
                if (tx + wy + ci * 7) % 3 == 0:
                    continue
                c.rect(
                    "lit_night",
                    tx + 4 + ci * cw,
                    wy,
                    cw - 2.0,
                    2.6,
                    "#FFE094" if (ci + wy) % 2 == 0 else "#A8DCE8",
                    a=0.66,
                )

    # Iconic Wells Fargo Center ("Cash Register Building" curved crown!)
    cx_r, cy_top = 706.0, base_y - 134.0
    c.rect("far_horizon", cx_r - 20, cy_top + 16, 40, 118, "#C6BEB2")
    c.rect("far_horizon", cx_r + 6, cy_top + 16, 14, 118, "#948C82")
    # Signature sweeping curved stepped crown roof!
    c.path(
        "far_horizon",
        f"M{_r(cx_r - 20)},{_r(cy_top + 16)}L{_r(cx_r - 20)},{_r(cy_top)}Q{_r(cx_r)},{_r(cy_top - 4)},{_r(cx_r + 20)},{_r(cy_top + 16)}Z",
        fill="#DDD4C6",
    )
    for wy in range(int(cy_top + 24), int(base_y - 30), 9):
        c.rect("lit_night", cx_r - 15, wy, 28, 2.4, "#FFE098" if wy % 18 == 0 else "#B0E0EE", a=0.62)

    # Gleaming 24k Gold Colorado State Capitol Dome crowning right-center skyline!
    dx_c, dy_c = 842.0, base_y - 98.0
    c.rect("far_horizon", dx_c - 30, dy_c + 26, 60, 72, "#E4DCC8")
    c.rect("far_horizon", dx_c - 18, dy_c + 12, 36, 16, "#EFE8D6")
    for col_o in (-12, -6, 0, 6, 12):
        c.rect("far_horizon", dx_c + col_o - 1.2, dy_c + 14, 2.4, 12, "#C6BCAA")
    c.path(
        "far_horizon",
        f"M{_r(dx_c - 15)},{_r(dy_c + 12)}Q{_r(dx_c - 14)},{_r(dy_c - 12)},{_r(dx_c)},{_r(dy_c - 14)}Q{_r(dx_c + 14)},{_r(dy_c - 12)},{_r(dx_c + 15)},{_r(dy_c + 12)}Z",
        grad=lin_grad(dx_c - 15, dy_c - 14, dx_c + 15, dy_c + 12, "#FFE074", "#C88E24"),
    )
    c.rect("far_horizon", dx_c - 2.6, dy_c - 20, 5.2, 6.5, "#F2C64C")
    c.rect("far_horizon", dx_c - 0.9, dy_c - 27, 1.8, 8.0, "#FFE48A")
    c.glow_halo(dx_c, dy_c - 4, 28, "#FFE284", "#E69A2C", 0.34)


def _draw_neon_word_bar(c: PlaceSceneCanvas, word: str, cx: float, y: float, col: str) -> None:
    """Crisp lineless geometric block letters for Union Station's rooftop neon sign."""
    lw, lh, t, gap = 7.5, 9.0, 1.8, 3.0
    total_w = len(word) * lw + (len(word) - 1) * gap
    sx = cx - total_w * 0.5
    for idx, ch in enumerate(word):
        x = sx + idx * (lw + gap)
        if ch == "U":
            c.rect("mid_landmark", x, y, t, lh, col)
            c.rect("mid_landmark", x + lw - t, y, t, lh, col)
            c.rect("mid_landmark", x, y + lh - t, lw, t, col)
        elif ch == "N":
            c.rect("mid_landmark", x, y, t, lh, col)
            c.rect("mid_landmark", x + lw - t, y, t, lh, col)
            c.poly("mid_landmark", [(x, y), (x + t, y), (x + lw, y + lh), (x + lw - t, y + lh)], col)
        elif ch == "I":
            c.rect("mid_landmark", x + lw * 0.5 - t * 0.6, y, t * 1.2, lh, col)
            c.rect("mid_landmark", x + 1.0, y, lw - 2.0, 1.4, col)
            c.rect("mid_landmark", x + 1.0, y + lh - 1.4, lw - 2.0, 1.4, col)
        elif ch == "O":
            c.rect("mid_landmark", x, y, lw, t, col)
            c.rect("mid_landmark", x, y + lh - t, lw, t, col)
            c.rect("mid_landmark", x, y, t, lh, col)
            c.rect("mid_landmark", x + lw - t, y, t, lh, col)
        elif ch == "T":
            c.rect("mid_landmark", x, y, lw, t, col)
            c.rect("mid_landmark", x + lw * 0.5 - t * 0.55, y, t * 1.1, lh, col)
        elif ch == "R":
            c.rect("mid_landmark", x, y, t, lh, col)
            c.rect("mid_landmark", x, y, lw, t, col)
            c.rect("mid_landmark", x, y + lh * 0.44, lw, t, col)
            c.rect("mid_landmark", x + lw - t, y, t, lh * 0.52, col)
            c.poly("mid_landmark", [(x + lw * 0.42, y + lh * 0.5), (x + lw * 0.66, y + lh * 0.5), (x + lw, y + lh), (x + lw - t, y + lh)], col)
        elif ch == "A":
            c.poly("mid_landmark", [(x + lw * 0.5 - 1.0, y), (x + lw * 0.5 + 1.0, y), (x + lw, y + lh), (x + lw - t, y + lh)], col)
            c.poly("mid_landmark", [(x + lw * 0.5 - 1.0, y), (x + lw * 0.5 + 1.0, y), (x + t, y + lh), (x, y + lh)], col)
            c.rect("mid_landmark", x + 1.4, y + lh * 0.56, lw - 2.8, 1.6, col)


def _draw_union_station(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sculpted modern SOM white PTFE Train Hall sail wing peeking gracefully left behind station!
    c.path(
        "mid_landmark",
        "M20,168Q108,118,214,150L214,226L20,226Z",
        grad=lin_grad(20, 124, 214, 226, "#FAF6F0", "#CFCBC4"),
    )
    for rx in range(52, 206, 26):
        c.beam("mid_landmark", rx, 138 + abs(rx - 110) * 0.14, rx - 8, 224, 1.4, "#B8B6B4", a=0.62)

    # ===== Hero Beaux-Arts DENVER UNION STATION (1914) =====
    sx, sw, top = 166.0, 396.0, 102.0
    # Left & Right Crawford Hotel wings w/ warm travertine pilasters & ground awnings
    for wx in (sx, sx + sw - 92):
        c.rect("mid_landmark", wx, top + 28, 92, gy - (top + 28), grad=lin_grad(wx, top, wx + 92, top, "#EFE5D4", "#D0C0A6"))
        c.cornice_dentils("mid_landmark", wx - 2, top + 26, 96, 10, "#DFCFB6", "#FFF4DF", "#4A3A34")
        for px_w in (wx + 4, wx + 82):
            c.rect("mid_landmark", px_w, top + 36, 6, gy - (top + 36), "#DFD2BA")
        for row in range(2):
            wy = top + 46 + row * 34
            for ci in range(3):
                wwx = wx + 13 + ci * 24
                c.rect("mid_landmark", wwx - 1.5, wy - 3, 19, 3.2, "#C8B89C")
                c.rect("mid_landmark", wwx, wy, 16, 20, "#2C3640")
                c.rect("lit_night", wwx + 1, wy + 1, 14, 18, "#FFD684", a=0.72)
                c.rect("mid_landmark", wwx + 7.4, wy, 1.2, 20, "#2C3640")
                c.rect("lit_night", wwx + 7.4, wy, 1.2, 20, "#2C3640", a=0.88)
        c.scalloped_awning("mid_landmark", wx + 10, 196, 72, 9, 8, "#3C6254", "#F4ECE0", "#1E1618")

    # Central elevated sandstone Great Hall
    gx0, gw = sx + 92, sw - 184
    c.rect("mid_landmark", gx0, top, gw, gy - top, grad=lin_grad(gx0, top, gx0 + gw, top, "#F4ECDC", "#D4C5AA"))
    c.cornice_dentils("mid_landmark", gx0 - 4, top, gw + 8, 14, "#E2D2B8", "#FFF7E8", "#4A3C34")
    # Classic Beaux-Arts balustrade parapet above cornice
    c.rect("mid_landmark", gx0 + 4, top - 8, gw - 8, 8, "#E8DAC2")
    for bx in range(int(gx0 + 10), int(gx0 + gw - 10), 10):
        c.rect("mid_landmark", bx, top - 6, 4.5, 5.5, "#B6A48A")

    # Signature glowing rooftop crimson neon sign: "UNION"
    c.rect("mid_landmark", gx0 + gw * 0.5 - 38, top - 28, 76, 20, "#9E2428", rx=2.4)
    c.rect("mid_landmark", gx0 + gw * 0.5 - 35, top - 25, 70, 14, "#7C1820", rx=1.4)
    c.rect("mid_landmark", gx0 + gw * 0.5 - 24, top - 9, 2.5, 9, "#3E3436")
    c.rect("mid_landmark", gx0 + gw * 0.5 + 22, top - 9, 2.5, 9, "#3E3436")
    _draw_neon_word_bar(c, "UNION", gx0 + gw * 0.5, top - 22.5, "#FFF4CE")
    c.glow_halo(gx0 + gw * 0.5, top - 18, 44, "#FF6C50", "#B82228", 0.34)

    # Soaring Triple Arched Palladian Great Hall Windows ending cleanly ABOVE colonnade awning!
    for ai in range(3):
        ax = gx0 + 16 + ai * 62
        c.arch_win("mid_landmark", ax, top + 24, 52, 72, "#322A2A")
        c.arch_win("lit_night", ax + 3, top + 27, 46, 66, "#FFCE76", a=0.82)
        # Re-draw crisp Beaux-Arts arched muntins & chandelier glow inside lit_night
        c.rect("mid_landmark", ax + 25, top + 28, 2.0, 66, "#3A302E")
        c.rect("lit_night", ax + 25, top + 28, 2.0, 66, "#3A302E", a=0.88)
        c.rect("mid_landmark", ax + 3, top + 64, 46, 2.2, "#3A302E")
        c.rect("lit_night", ax + 3, top + 64, 46, 2.2, "#3A302E", a=0.88)
        c.ellipse("lit_night", ax + 26, top + 52, 6.0, 3.2, "#FFF8D8", a=0.92)
    # Stone projecting colonnade awning & bronze station double-doors cleanly BELOW!
    c.rect("mid_landmark", gx0 + 6, 198, gw - 12, 6.5, "#C8B89C")
    c.rect("mid_landmark", gx0 + 6, 204.5, gw - 12, 2.5, "#9E8E76")
    for di in range(3):
        dx = gx0 + 28 + di * 62
        c.rect("mid_landmark", dx, 206, 28, 26, "#3C2B24")
        c.rect("lit_night", dx + 2, 208, 24, 22, "#FFE090", a=0.86)
        c.rect("mid_landmark", dx + 13.2, 208, 1.6, 22, "#4E382C")
        c.rect("lit_night", dx + 13.2, 208, 1.6, 22, "#4E382C", a=0.88)


def _draw_lodo_and_wynkoop_plaza(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Right Edge: Warm Red-Brick LoDo Coffee Roastery Corner =====
    rx, rw, top = 862.0, 102.0, 118.0
    c.rect("mid_architecture", rx, top, rw, gy - top, grad=lin_grad(rx, top, rx + rw, top, "#A85640", "#7E3A2A"))
    c.cornice_dentils("mid_architecture", rx - 2, top, rw + 4, 10, "#5C2C24", "#D89A72", "#2C1814")
    for ci in range(2):
        wx = rx + 18 + ci * 40
        c.rect("mid_architecture", wx, top + 24, 24, 26, "#2C3640")
        c.rect("lit_night", wx + 1, top + 25, 22, 24, "#FFD684", a=0.76)
    c.scalloped_awning("mid_architecture", rx + 10, 180, 78, 10, 8, "#345A4E", "#F4ECE0", "#1E1618")
    c.rect("mid_architecture", rx + 14, 194, 70, 38, "#2A2C30")
    c.rect("lit_night", rx + 17, 197, 64, 32, "#FFDC88", a=0.80)

    # ===== Wynkoop Sandstone Flagstone Plaza (ZERO brick grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy - 2, 0, gy + 90, "#CEC3B0", "#A69B88"))
    # Subtle large sandstone diagonal plaza paving bands & bronze inlay
    for px in range(-40, 1000, 76):
        c.poly("ground_surface", [(px, gy), (px + 42, gy), (px + 88, gy + 90), (px + 46, gy + 90)], "#DCD2C0", a=0.22)
    c.rect("ground_surface", 0, gy + 26, PLACE_VB_W, 2.0, "#8B7A62", a=0.38)

    # Dancing Wynkoop Plaza Splash Fountain Jets (softer misty arcs + glowing splash basin!)
    fx0, fw = 278.0, 174.0
    c.rect("ground_surface", fx0, gy + 38, fw, 14, "#367A86", rx=4.0)
    c.rect("ground_surface", fx0 + 6, gy + 41, fw - 12, 8, "#58AAB8", rx=3.0)
    for jx in range(int(fx0 + 18), int(fx0 + fw - 12), 26):
        jh = 15 + ((jx * 7) % 10)
        # Soft outer translucent mist plume
        c.ellipse("ground_surface", jx, gy + 44 - jh * 0.48, 4.4, jh * 0.56, "#D8F6FC", a=0.34)
        # Tapered bright water column
        c.poly("ground_surface", [(jx - 1.8, gy + 44), (jx, gy + 44 - jh), (jx + 1.8, gy + 44)], "#F2FCFF", a=0.82)
        c.ellipse("ground_surface", jx, gy + 44, 7.2, 2.2, "#D8F4FA", a=0.58)
        c.glow_halo(jx, gy + 42, 16, "#7AE6F4", "#28849C", 0.34)

    # Soft feathered radial warm light spills from Great Hall & LoDo onto sandstone plaza
    for sx, r_s, col, a0 in [(364, 98, "#FFDA82", 0.28), (904, 48, "#FFD278", 0.24)]:
        c.ellipse("lit_night", sx, gy + 12, r_s, 18, grad=rad_grad(sx, gy + 12, r_s, col, "#E88232", a0, 0.0))

    # Fiery golden Colorado Autumn Cottonwoods framing Union Station
    c.botanical_tree(
        tx=68,
        gy=gy + 2,
        height=144,
        crown_rx=48,
        crown_ry=36,
        deep_col="#7C4E22",
        mid_col="#C88B2E",
        hi_col="#EEBE44",
        rim_col="#FDE68A",
        bark_dark="#463A32",
        bark_lit="#847466",
        seed=3,
        bounce_glow=True,
    )
    c.botanical_tree(
        tx=604,
        gy=gy + 2,
        height=136,
        crown_rx=44,
        crown_ry=34,
        deep_col="#6E4420",
        mid_col="#B87E2A",
        hi_col="#E8B642",
        rim_col="#FCE082",
        bark_dark="#463A32",
        bark_lit="#847466",
        seed=7,
        bounce_glow=True,
    )
    # Fallen golden cottonwood leaves across sandstone pavers
    for i in range(26):
        lx = 30 + ((i * 89 + i * i * 7) % 900)
        ly = gy + 2 + ((i * 23 + i * i * 5) % 62)
        if fx0 - 4 <= lx <= fx0 + fw + 4 and gy + 34 <= ly <= gy + 56:
            continue
        c.ellipse("ground_surface", lx, ly, 2.4 + (i % 2), 1.0, "#E4B238" if i % 2 == 0 else "#C87A28", a=0.76)

    # Sleek modern dark-bronze Wynkoop Plaza globe streetlamps (clear of Capitol Dome!)
    for lx in (150.0, 566.0, 856.0):
        c.rect("near_street", lx - 2.0, gy - 84, 4.0, 92, "#32343A")
        c.ellipse("near_street", lx, gy - 88, 5.4, 6.2, "#FFF4D2")
        c.glow_halo(lx, gy - 88, 24, "#FFE498", "#E88232", 0.44)


def build_denver() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/denver",
        name="Denver",
        subtitle="Union Station · Front Range · Mile High City",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_rockies(c)
    _draw_union_station(c)
    _draw_lodo_and_wynkoop_plaza(c)
    return c.to_scene_dict()
