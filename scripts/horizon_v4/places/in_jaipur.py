"""#169 India · Jaipur — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Jal Mahal, Man Sagar Lake & Aravalli Amber Fort (shard-04):
  - Royal Rajasthani marigold-saffron-rose-indigo twilight sky with soaring
    swifts, soft cumulus banks, crescent moon & 56 twinkling stars
  - Far horizon: Undulating arid ochre-plum Aravalli Hills crowned by the winding
    crenellated sandstone ramparts & watchtower bastions of Amber Fort (Amer)!
  - Hero mid landmark: Symmetrical terracotta-pink Jal Mahal (Water Palace)
    rising serenely out of calm Man Sagar Lake with cusped Mughal arches, corner
    chhatri onion domes, central curved bangla roof & shimmering reflection!
  - Flanking foreground: Ornate Jaipur sandstone lakefront colonnade pavilions
    with multifoil arches, jharokha eaves, marigold torans, brass hanging lamps,
    date palms, wooden lakefront railing & hand-laid red-sandstone/cream pavers!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _chhatri_dome(
    c: PlaceSceneCanvas, layer: str, cx: float, base_y: float, w: float, h: float, dome_col: str, stone_col: str
) -> None:
    # Slender pillared sandstone kiosk supporting an onion dome & lotus finial
    c.rect(layer, cx - w * 0.52, base_y - 3.0, w * 1.04, 3.0, stone_col)
    for px_f in (-0.42, -0.14, 0.14, 0.42):
        c.rect(layer, cx + w * px_f - 1.0, base_y - h * 0.56, 2.0, h * 0.56, stone_col)
    c.rect(layer, cx - w * 0.58, base_y - h * 0.62, w * 1.16, 2.8, "#C87A62")
    # Sloped chhajja eave overhanging columns
    c.poly(
        layer,
        [(cx - w * 0.66, base_y - h * 0.54), (cx - w * 0.52, base_y - h * 0.62), (cx + w * 0.52, base_y - h * 0.62), (cx + w * 0.66, base_y - h * 0.54)],
        "#9A4F44",
    )
    # Fluted lotus onion dome
    dy = base_y - h * 0.62
    c.path(
        layer,
        f"M{_r(cx - w * 0.46)},{_r(dy)}Q{_r(cx - w * 0.56)},{_r(dy - h * 0.34)},{_r(cx)},{_r(dy - h * 0.56)}"
        f"Q{_r(cx + w * 0.56)},{_r(dy - h * 0.34)},{_r(cx + w * 0.46)},{_r(dy)}Z",
        dome_col,
    )
    c.path(
        layer,
        f"M{_r(cx - w * 0.28)},{_r(dy)}Q{_r(cx - w * 0.32)},{_r(dy - h * 0.30)},{_r(cx)},{_r(dy - h * 0.56)}"
        f"Q{_r(cx - w * 0.10)},{_r(dy - h * 0.26)},{_r(cx - w * 0.12)},{_r(dy)}Z",
        "#F6D4BE",
        a=0.35,
    )
    c.rect(layer, cx - 0.8, dy - h * 0.56 - 6.0, 1.6, 6.2, "#E0B24C")
    c.ellipse(layer, cx, dy - h * 0.56 - 6.2, 1.7, 1.7, "#F2CC68")


def _date_palm(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(
        layer,
        f"M{_r(x - 3.6)},{_r(base_y)}Q{_r(x + lean * 0.4 - 2.2)},{_r(base_y - h * 0.55)},{_r(tx - 1.9)},{_r(ty)}"
        f"L{_r(tx + 1.9)},{_r(ty)}Q{_r(x + lean * 0.4 + 2.2)},{_r(base_y - h * 0.55)},{_r(x + 3.6)},{_r(base_y)}Z",
        "#73503A",
    )
    for fi in range(9):
        fx = x + lean * (fi / 9.0)
        fy = base_y - (fi + 1) * (h / 10.0)
        c.rect(layer, fx - 2.8, fy, 5.6, 1.4, "#4C3222", a=0.58)
    for dx, dy, cx_o, cy_o, col in [
        (-34, 14, -19, -12, "#2A583E"),
        (-26, -14, -15, -24, "#40764E"),
        (-6, -26, -3, -30, "#5C8F56"),
        (22, -20, 14, -26, "#40764E"),
        (34, 12, 19, -12, "#28523A"),
        (19, 22, 14, -2, "#1C3E2C"),
        (-19, 22, -14, -2, "#1C3E2C"),
        (10, -24, 8, -28, "#346644"),
    ]:
        c.path(
            layer,
            f"M{_r(tx)},{_r(ty)}Q{_r(tx + cx_o)},{_r(ty + cy_o)},{_r(tx + dx)},{_r(ty + dy)}"
            f"Q{_r(tx + cx_o * 0.58)},{_r(ty + cy_o * 0.28)},{_r(tx)},{_r(ty + 2.2)}Z",
            col,
        )


def _rajasthani_pavilion(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    # Deep pink-terracotta Jaipur sandstone facade framing glowing amber arches
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#D97F6E", "#A85648"))
    # White lime-plaster filigree cornice frieze & scalloped battlements
    c.rect("mid_architecture", x - 4, top_y - 4, w + 8, 5.2, "#F6E8D8")
    c.rect("mid_architecture", x - 2, top_y + 1, w + 4, 2.2, "#8E4036")
    for mi in range(int(w // 12)):
        mx_b = x + 2 + mi * 12
        c.poly("mid_architecture", [(mx_b, top_y - 4), (mx_b + 4, top_y - 9.5), (mx_b + 8, top_y - 4)], "#E4917E")
        c.rect("mid_architecture", mx_b + 1, top_y + 4.5, 6, 3.0, "#F6E8D8", a=0.72)
    # Three deep cusped Mughal colonnade archways with glowing interior brass lamps!
    arch_w = (w - 36) / 3.0
    for ai in range(3):
        ax = x + 12 + ai * (arch_w + 6)
        ay_top = top_y + 24
        ah = gy - ay_top - 4
        c.rect("mid_architecture", ax, ay_top + 10, arch_w, ah - 10, "#2C1818")
        c.path(
            "mid_architecture",
            f"M{_r(ax)},{_r(ay_top + 11)}Q{_r(ax + arch_w * 0.2)},{_r(ay_top)},{_r(ax + arch_w * 0.5)},{_r(ay_top - 6)}"
            f"Q{_r(ax + arch_w * 0.8)},{_r(ay_top)},{_r(ax + arch_w)},{_r(ay_top + 11)}Z",
            "#2C1818",
        )
        # Glowing lantern chamber at Blue Hour
        c.rect("lit_night", ax + 4, ay_top + 14, arch_w - 8, ah - 16, "#EBA44E", a=0.46)
        c.path(
            "lit_night",
            f"M{_r(ax + 4)},{_r(ay_top + 14)}Q{_r(ax + arch_w * 0.5)},{_r(ay_top - 2)},{_r(ax + arch_w - 4)},{_r(ay_top + 14)}Z",
            "#EBA44E",
            a=0.46,
        )
        # Hanging pierced brass Rajasthani lantern inside each arch
        lx_a = ax + arch_w * 0.5
        c.rect("mid_architecture", lx_a - 0.5, ay_top, 1.0, 14, "#2A1614")
        c.rect("lit_night", lx_a - 0.5, ay_top, 1.0, 14, "#2A1614", a=0.80)
        c.ellipse("mid_architecture", lx_a, ay_top + 17, 3.6, 5.2, "#C89438")
        c.ellipse("lit_night", lx_a, ay_top + 17, 2.4, 3.6, "#FFF2BE", a=0.95)
        c.glow_halo(lx_a, ay_top + 17, 15, "#FFE494", "#E88A2C", 0.34)
        # Decorative white arch molding border + marigold toran garland!
        c.path(
            "mid_architecture",
            f"M{_r(ax - 1.5)},{_r(ay_top + 11)}Q{_r(ax + arch_w * 0.5)},{_r(ay_top - 8.5)},{_r(ax + arch_w + 1.5)},{_r(ay_top + 11)}"
            f"L{_r(ax + arch_w - 0.5)},{_r(ay_top + 12)}Q{_r(ax + arch_w * 0.5)},{_r(ay_top - 5.5)},{_r(ax + 0.5)},{_r(ay_top + 12)}Z",
            "#F8EDE0",
            a=0.86,
        )
        c.path(
            "lit_night",
            f"M{_r(ax - 1.5)},{_r(ay_top + 11)}Q{_r(ax + arch_w * 0.5)},{_r(ay_top - 8.5)},{_r(ax + arch_w + 1.5)},{_r(ay_top + 11)}"
            f"L{_r(ax + arch_w - 0.5)},{_r(ay_top + 12)}Q{_r(ax + arch_w * 0.5)},{_r(ay_top - 5.5)},{_r(ax + 0.5)},{_r(ay_top + 12)}Z",
            "#8A4E46",
            a=0.72,
        )
        for gi_m in range(7):
            t = gi_m / 6.0
            mx_f = ax + 3 + t * (arch_w - 6)
            my_f = ay_top + 13 + 5.5 * (1.0 - abs(t - 0.5) * 2.0)
            c.ellipse("mid_architecture", mx_f, my_f, 2.2, 2.2, "#F49A24" if gi_m % 2 == 0 else "#F8C832")
            c.ellipse("lit_night", mx_f, my_f, 1.8, 1.8, "#D47A20" if gi_m % 2 == 0 else "#E6A62A", a=0.68)
    # Sandstone base plinth & subtle white stencil band
    c.rect("mid_architecture", x - 2, gy - 8, w + 4, 8, "#8E4A3E")
    c.rect("mid_architecture", x, gy - 10, w, 2.2, "#F2E2D0")
    # Twin roof-top chhatri dome kiosks crowning each pavilion!
    _chhatri_dome(c, "mid_architecture", x + 36, top_y - 4, 24, 34, "#F2E0CE", "#B86654")
    _chhatri_dome(c, "mid_architecture", x + w - 36, top_y - 4, 24, 34, "#F2E0CE", "#B86654")


def _draw_sky_hills_and_lake(c: PlaceSceneCanvas) -> None:
    # Royal Rajasthani saffron-marigold-rose-indigo twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#22255A", "#F6985C", 0.0, 0.96))
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 140, grad=lin_grad(0, 58, 0, 198, "#BE5A72", "#FFE2A2", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 118, 148, 148, grad=rad_grad(480, 118, 148, "#FFF6D8", "#F48A56", 0.40, 0.0))
    c.ellipse("sky_haze", 480, 118, 26, 26, grad=rad_grad(480, 118, 26, "#FFFDE8", "#FFCE70", 0.94, 0.0))
    c.cirrus_streak(190, 26, 195, 3.0, "#F8D6BC", 0.28)
    c.cirrus_streak(760, 22, 185, 3.0, "#F0B8C8", 0.26)
    c.cumulus_bank(274, 52, 162, 13, "#624070", "#C87286", "#FFE4B2", a=0.38, seed=17)
    c.cumulus_bank(704, 48, 168, 13, "#563868", "#BA6678", "#FCD6A4", a=0.38, seed=61)
    # Soaring Rajasthani swifts & pigeons around the lakefront
    for bx, by, sc in [(362, 68, 0.96), (382, 62, 0.78), (398, 72, 0.70), (574, 64, 0.90), (594, 70, 0.76), (610, 60, 0.66)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#362844", a=0.66)
    mx, my = 864.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        r = 1.35 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Undulating ochre-violet Aravalli Hills sweeping behind Man Sagar Lake
    c.path("far_horizon", "M0,180L0,138Q98,108,214,126Q336,144,442,118Q564,96,690,126Q818,150,960,118L960,180Z", "#7D5858", a=0.84)
    c.path("far_horizon", "M0,180L0,152Q138,128,284,148Q452,162,612,138Q786,118,960,142L960,180Z", "#5C4048", a=0.90)
    # Winding crenellated Amber Fort (Jaigarh/Amer) rampart wall & watchtower bastions along Aravalli ridge!
    wall_pts = [(196, 128), (242, 134), (296, 140), (358, 134), (416, 126), (482, 114), (546, 108), (618, 118), (682, 128)]
    for i in range(len(wall_pts) - 1):
        x0, y0 = wall_pts[i]
        x1, y1 = wall_pts[i + 1]
        c.poly("far_horizon", [(x0, y0), (x1, y1), (x1, y1 + 5.5), (x0, y0 + 5.5)], "#C89B74", a=0.72)
        c.poly("far_horizon", [(x0, y0 + 5.5), (x1, y1 + 5.5), (x1, y1 + 8.0), (x0, y0 + 8.0)], "#6A4842", a=0.58)
    for bx_w, by_w in [(242, 134), (358, 134), (482, 114), (546, 108), (618, 118)]:
        c.rect("far_horizon", bx_w - 4.2, by_w - 6.0, 8.4, 13.0, "#D4A478", a=0.80)
        c.poly("far_horizon", [(bx_w - 5.2, by_w - 6.0), (bx_w, by_w - 11.0), (bx_w + 5.2, by_w - 6.0)], "#A67658", a=0.80)
    # Tiny crenellated merlons along the winding Amber Fort ridge wall
    for i in range(len(wall_pts) - 1):
        x0, y0 = wall_pts[i]
        x1, y1 = wall_pts[i + 1]
        for mi in range(5):
            t = (mi + 0.5) / 5.0
            mx_w = x0 + (x1 - x0) * t
            my_w = y0 + (y1 - y0) * t
            c.rect("far_horizon", mx_w - 1.5, my_w - 2.2, 3.0, 2.4, "#DEC098", a=0.72)

    # Calm mirror-like Man Sagar Lake reflecting sky, hills & Jal Mahal!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#6A566E", "#243248"))
    # Inverted glowing golden-pink sunset wash beneath Jal Mahal
    for si in range(28):
        sy_r = 181 + si * 1.85
        spread = 32 + si * 3.8
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.58 + (si % 3) * 0.20)
        c.rect("mid_water", 480 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#F8C88C" if si % 2 == 0 else "#E28E74", a=0.40 - si * 0.008)
    for gi in range(240):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 71) * 2246822519) >> 14) & 0xFFFF
        gx_w = 18 + (hx % 924)
        gy_w = 182 + (hy % 46)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.1, "#FFE4BA" if gi % 2 else "#B494AC", a=0.34)

    # Soft inverted golden silhouette reflection of Jal Mahal mirrored right below palace!
    c.rect("mid_water", 364, 182, 232, 34, "#C67E66", a=0.34)
    for ri_p in range(10):
        ry_p = 184 + ri_p * 3.2
        c.rect("mid_water", 374 + (ri_p % 3) * 6, ry_p, 212 - (ri_p % 3) * 12, 1.3, "#F6D4A2" if ri_p % 2 else "#6A4252", a=0.38)
    # Inverted glowing lit-window reflections in Man Sagar Lake at Blue Hour!
    for wi_r in range(9):
        wx_r = 382 + wi_r * 24
        c.rect("lit_night", wx_r, 186, 6, 18, "#FFD47E", a=0.22)
        c.rect("lit_night", wx_r - 1, 192, 8, 2.0, "#FFF2C0", a=0.32)

    # HERO ICON: JAL MAHAL (Water Palace) serenely centered on Man Sagar Lake!
    px, pw, py_base, py_top = 356, 248, 184, 146
    # Reddish-ochre submerged plinth base with faint water-line stone foam
    c.rect("mid_landmark", px - 4, py_base - 6, pw + 8, 6, "#8C4842")
    c.rect("mid_landmark", px - 6, py_base - 1.5, pw + 12, 2.0, "#F6E8D8", a=0.58)
    # Main pink-terracotta Rajput palace facade
    c.rect("mid_landmark", px, py_top, pw, py_base - py_top - 6, grad=lin_grad(px, py_top, px, py_base - 6, "#E29078", "#B66052"))
    # Cream limestone cornice line, projecting chhajja eaves & rooftop balustrade
    c.rect("mid_landmark", px - 5, py_top - 3.5, pw + 10, 4.0, "#F6E6D4")
    c.rect("mid_landmark", px - 2, py_top + 0.5, pw + 4, 2.2, "#8E4036")
    # Nine graceful Mughal cusped arches glowing warm amber inside!
    for ai_j in range(9):
        ax_j = px + 14 + ai_j * 24.5
        c.rect("mid_landmark", ax_j, py_top + 13, 13, 19, "#362020")
        c.path("mid_landmark", f"M{_r(ax_j)},{_r(py_top + 14)}Q{_r(ax_j + 6.5)},{_r(py_top + 4)},{_r(ax_j + 13)},{_r(py_top + 14)}Z", "#362020")
        c.rect("lit_night", ax_j + 2, py_top + 15, 9, 15, "#FFCF72", a=0.80)
        c.path("lit_night", f"M{_r(ax_j + 2)},{_r(py_top + 15)}Q{_r(ax_j + 6.5)},{_r(py_top + 7)},{_r(ax_j + 11)},{_r(py_top + 15)}Z", "#FFCF72", a=0.80)
        # Subtle white arch frame trim + delicate sandstone jali cross-mullions
        c.rect("mid_landmark", ax_j - 1.5, py_top + 11, 1.5, 21, "#F6E6D4", a=0.65)
        c.rect("mid_landmark", ax_j + 13, py_top + 11, 1.5, 21, "#F6E6D4", a=0.65)
        c.rect("mid_landmark", ax_j + 6.0, py_top + 12, 1.0, 19, "#6E3A34", a=0.55)
        c.rect("mid_landmark", ax_j + 1.5, py_top + 21, 10, 1.0, "#6E3A34", a=0.55)
        c.rect("lit_night", ax_j + 6.0, py_top + 12, 1.0, 19, "#5E302C", a=0.82)
        c.rect("lit_night", ax_j + 1.5, py_top + 21, 10, 1.0, "#5E302C", a=0.82)
    # Delicate scalloped sandstone rooftop frieze & tiny white diamond inlays
    for di_j in range(18):
        dx_j = px + 10 + di_j * 13.2
        c.poly("mid_landmark", [(dx_j, py_top + 4), (dx_j + 2.5, py_top + 6.5), (dx_j, py_top + 9), (dx_j - 2.5, py_top + 6.5)], "#F8ECDE", a=0.72)
    # Tiny crimson-and-gold wooden Rajasthani boat drifting peacefully left of Jal Mahal
    bx_s, by_s = 316, 206
    c.path("mid_water", f"M{bx_s - 18},{by_s}Q{bx_s},{by_s + 7},{bx_s + 18},{by_s}L{bx_s + 14},{by_s + 4.5}Q{bx_s},{by_s + 8},{bx_s - 14},{by_s + 4.5}Z", "#5C2A22")
    c.rect("mid_water", bx_s - 10, by_s - 7, 20, 7, "#A83A32", a=0.88)
    c.path("mid_water", f"M{bx_s - 12},{by_s - 7}Q{bx_s},{by_s - 12},{bx_s + 12},{by_s - 7}Z", "#E8B44C")
    c.ellipse("lit_night", bx_s, by_s - 3.5, 2.0, 1.8, "#FFE694", a=0.90)
    c.rect("mid_water", bx_s - 14, by_s + 5.8, 28, 1.2, "#F6E2C4", a=0.45)
    # Four corner octagonal sandstone chhatri onion-dome pavilions!
    for cx_ch, ch_w, ch_h in [(px + 20, 22, 30), (px + 68, 18, 24), (px + pw - 68, 18, 24), (px + pw - 20, 22, 30)]:
        _chhatri_dome(c, "mid_landmark", cx_ch, py_top - 3.5, ch_w, ch_h, "#F4E2D0", "#C06C5A")
    # Central raised curved Bengali-style (bangla) royal pavilion roof!
    c.rect("mid_landmark", px + 92, py_top - 22, 64, 19, "#D8826E")
    c.path("mid_landmark", f"M{_r(px + 84)},{_r(py_top - 18)}Q{_r(px + 124)},{_r(py_top - 34)},{_r(px + 164)},{_r(py_top - 18)}L{_r(px + 158)},{_r(py_top - 14)}Q{_r(px + 124)},{_r(py_top - 26)},{_r(px + 90)},{_r(py_top - 14)}Z", "#F4DFCA")
    for ci_b in range(3):
        bx_c = px + 102 + ci_b * 16
        c.rect("mid_landmark", bx_c, py_top - 15, 10, 10, "#362020")
        c.rect("lit_night", bx_c + 1.5, py_top - 13.5, 7, 7, "#FFD67E", a=0.84)
    c.rect("mid_landmark", px + 123.2, py_top - 35, 1.6, 8.0, "#E0B24C")
    # Soft warm palace ambient halo at Blue Hour
    c.glow_halo(px + pw * 0.5, py_top + 16, 80, "#FFE096", "#E07A3A", 0.16)


def _draw_ghat_promenade_and_details(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Low sandstone lakefront parapet balustrade with scalloped coping spanning open water vista
    c.rect("mid_architecture", 0, gy - 17, PLACE_VB_W, 17, "#C27060")
    c.rect("mid_architecture", 0, gy - 20, PLACE_VB_W, 3.6, "#F6E8D8")
    for pi in range(38):
        px_p = 8 + pi * 25.0
        c.rect("mid_architecture", px_p, gy - 14, 14, 10, "#8E4438", a=0.68)
        c.rect("mid_architecture", px_p + 2, gy - 12, 10, 6, "#F2DFCC", a=0.45)

    # Flanking pink-sandstone Jaipur colonnade pavilions!
    _rajasthani_pavilion(c, 12, 206, 130)
    _rajasthani_pavilion(c, 742, 206, 130)

    # Royal date palms framing the Jal Mahal vista (clear of pavilions!)
    _date_palm(c, "near_street", 244, gy - 2, 104, 12)
    _date_palm(c, "near_street", 716, gy - 2, 108, -12)

    # Ornate sandstone lamp posts with twin hanging glass-and-brass lanterns
    for lx_p in (286, 408, 552, 674):
        c.rect("near_street", lx_p - 2.0, gy - 48, 4.0, 48, "#6E3A32")
        c.rect("near_street", lx_p - 5.2, gy - 6, 10.4, 6, "#9A5244")
        c.rect("near_street", lx_p - 10, gy - 45, 20, 2.2, "#4E2A26")
        for dx_l in (-8.5, 8.5):
            c.rect("near_street", lx_p + dx_l - 2.5, gy - 43, 5.0, 7.5, "#C8963A")
            c.ellipse("lit_night", lx_p + dx_l, gy - 39.2, 2.1, 3.0, "#FFF4C2", a=0.95)
            c.glow_halo(lx_p + dx_l, gy - 39.2, 14, "#FFE290", "#E8842C", 0.32)

    # Draped marigold flower garlands, flickering brass diyas & terracotta matkas along ghat!
    for gx_m in (264, 342, 618, 696):
        c.path("near_street", f"M{gx_m - 12},{gy - 20}Q{gx_m},{gy - 11},{gx_m + 12},{gy - 20}L{gx_m + 11},{gy - 18}Q{gx_m},{gy - 9},{gx_m - 11},{gy - 18}Z", "#E88A1E")
        for mi in range(5):
            t = mi / 4.0
            c.ellipse("near_street", gx_m - 9 + t * 18, gy - 17 + 4.5 * (1.0 - abs(t - 0.5) * 2.0), 2.1, 2.1, "#F6B826" if mi % 2 else "#E26C1C")
    # Flickering clay diya oil lamps arrayed along the sandstone lakefront parapet coping!
    for di_x in range(240, 725, 44):
        if any(abs(di_x - lp) < 16 for lp in (286, 408, 552, 674)):
            continue
        c.poly("near_street", [(di_x - 3.6, gy - 20), (di_x + 3.6, gy - 20), (di_x + 2.2, gy - 22.8), (di_x - 2.2, gy - 22.8)], "#A84A2C")
        c.ellipse("lit_night", di_x, gy - 24.4, 1.6, 2.2, "#FFE68C", a=0.94)
        c.glow_halo(di_x, gy - 24.4, 8.5, "#FFD87A", "#E8822A", 0.28)
    for pot_x in (228, 732):
        c.ellipse("near_street", pot_x, gy - 6.5, 7.2, 6.5, "#B8563A")
        c.rect("near_street", pot_x - 3.6, gy - 13.5, 7.2, 2.8, "#944028")
        c.ellipse("near_street", pot_x - 2.0, gy - 8.0, 2.4, 1.8, "#DE8264", a=0.52)

    # Hand-laid red-sandstone promenade with intentional cream Jaipur inlay border runner!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B86E5C", "#7C483E"))
    # Crisp inlaid cream-marble architectural trim runner band along lakefront edge
    c.rect("ground_surface", 0, gy + 1.5, PLACE_VB_W, 3.2, "#F2E2CE", a=0.72)
    c.rect("ground_surface", 0, gy + 5.2, PLACE_VB_W, 1.8, "#8A4438", a=0.58)
    row_ys = [gy + 8, gy + 21, gy + 36, gy + 54, gy + 75, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 16 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.5)
        for ci in range(-1, cols + 1):
            hx = (((ri * 23 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#C97C68", "#B66858", "#D18571", "#AE6252", "#BC705E"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.2, y0 + 1.1), (sx0 + step - 1.2, y0 + 1.1), (sx0 + step + 2.0, y1 - 1.1), (sx0 - 1.4, y1 - 1.1)],
                tone,
                a=0.80,
            )
    # Fine subtle inlaid cream diamonds centered along foreground walk axis
    for di_f in range(15):
        dx_f = 32 + di_f * 64.0
        c.poly("ground_surface", [(dx_f, gy + 28), (dx_f + 7, gy + 32), (dx_f, gy + 36), (dx_f - 7, gy + 32)], "#F2E0CC", a=0.42)
    # Fine red-sandstone quartz grit flecks via Knuth hash
    for gi in range(560):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 157) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6E2CE" if gi % 2 else "#5E322A", a=0.28)
    # Warm conical dusk glow pools thrown by lanterns onto sandstone promenade
    for lx_p in (115, 286, 408, 552, 674, 845):
        c.ellipse("ground_surface", lx_p, gy + 18, 44, 10, grad=rad_grad(lx_p, gy + 18, 44, "#F6C06C", "#7C483E", 0.24, 0.0))


def build_jaipur() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "in/jaipur",
        "Jaipur",
        "Jal Mahal · Man Sagar Lake · Amber Fort Ramparts · Pink Sandstone",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_hills_and_lake(c)
    _draw_ghat_promenade_and_details(c)
    return c.to_scene_dict()
