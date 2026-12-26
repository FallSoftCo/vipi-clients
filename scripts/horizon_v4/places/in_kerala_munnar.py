"""#173 India · Kerala · Munnar — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Munnar Western Ghats Tea Estates (shard-04):
  - Cool misty highland gold-peach-lavender-indigo dusk sky with soaring
    mountain swifts, soft layered cumulus, crescent moon & 56 stars
  - Far horizon: Dramatic blue-slate Anamudi & Eravikulam peaks of the Western
    Ghats threaded with delicate translucent drifting valley mist ribbons!
  - Signature Munnar hills: Sweeping layered emerald-chartreuse rolling hills
    covered in curved contour-trimmed TEA PLANTATION hedge rows catching dusk light
  - Heritage bungalow & estate village: Cozy stone-and-whitewash colonial tea
    estate bungalow & timber drying shed with sloped crimson-terracotta roofs,
    glowing veranda windows, chimney & slender silver-oak shade trees
  - Foreground highland path: Mossy basalt & terracotta-earth estate trail,
    woven bamboo tea-plucking baskets, blooming blue-violet Neelakurinji hill
    wildflowers, stone marker post & warm cast-iron estate lanterns!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _silver_oak_tree(
    c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float
) -> None:
    tx = x + lean
    ty = base_y - h
    # Tall slender silver-grey Western Ghats shade tree trunk
    c.path(
        layer,
        f"M{_r(x - 3.2)},{_r(base_y)}L{_r(tx - 1.5)},{_r(ty)}L{_r(tx + 1.5)},{_r(ty)}L{_r(x + 3.2)},{_r(base_y)}Z",
        "#686058",
    )
    c.path(
        layer,
        f"M{_r(x - 3.2)},{_r(base_y)}L{_r(tx - 1.5)},{_r(ty)}L{_r(tx - 0.1)},{_r(ty)}L{_r(x - 0.8)},{_r(base_y)}Z",
        "#9A9086",
        a=0.45,
    )
    for bx_o, by_o in [(-12, 10), (13, 14), (-10, 26), (11, 30)]:
        c.path(layer, f"M{_r(tx)},{_r(ty + by_o)}L{_r(tx + bx_o)},{_r(ty + by_o - 8)}L{_r(tx + bx_o + 1.5)},{_r(ty + by_o - 6.5)}L{_r(tx)},{_r(ty + by_o + 2)}Z", "#4D4640")
    # Sculpted wispy layered olive-sage canopy polygons (no lollipop blobs!)
    for ox, oy, rx, ry, col in [
        (-16, 4, 16, 8, "#2C5840"),
        (16, 8, 15, 7.5, "#264D38"),
        (-6, -12, 18, 9, "#3E704A"),
        (8, -4, 16, 8, "#346444"),
        (0, -22, 14, 7.5, "#568A56"),
        (-12, 18, 12, 6, "#1E4230"),
        (10, 22, 12, 6, "#1C3C2C"),
    ]:
        cx_l, cy_l = tx + ox, ty + oy
        c.poly(
            layer,
            [
                (cx_l - rx, cy_l + 2),
                (cx_l - rx * 0.6, cy_l - ry * 0.78),
                (cx_l, cy_l - ry),
                (cx_l + rx * 0.58, cy_l - ry * 0.72),
                (cx_l + rx, cy_l + 1),
                (cx_l + rx * 0.52, cy_l + ry * 0.5),
                (cx_l - rx * 0.52, cy_l + ry * 0.48),
            ],
            col,
        )
    # Soft dusk rim highlights on sunlit left foliage crowns
    for hx_l, hy_l in [(tx - 8, ty - 24), (tx - 18, ty - 4)]:
        c.poly(layer, [(hx_l - 6, hy_l), (hx_l + 1, hy_l - 4.5), (hx_l + 8, hy_l + 1)], "#88B46C", a=0.40)


def _tea_bungalow(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    # Warm stone-and-limewash colonial Munnar tea planter bungalow!
    c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, "#F2EAE0", "#CFC2B2"))
    # Dressed grey-slate granite foundation plinth
    c.rect("mid_architecture", x - 2, gy - 14, w + 4, 14, "#6A6460")
    for gi_s in range(int(w // 12)):
        c.rect("mid_architecture", x + 2 + gi_s * 12, gy - 12, 9, 4.5, "#847C76", a=0.65)
        c.rect("mid_architecture", x + 6 + gi_s * 12, gy - 6.5, 8, 4.5, "#544E4C", a=0.65)
    # Chimney stack emitting soft curling highland hearth smoke
    c.rect("mid_architecture", x + 28, top_y - 26, 12, 22, "#7C726C")
    c.rect("mid_architecture", x + 26, top_y - 28, 16, 3.0, "#5E5652")
    # Soft fading wisps of highland wood-hearth smoke
    for si, (dx_s, dy_s, rx_s) in enumerate([(34, -36, 6.5), (41, -44, 8.5), (50, -52, 10.5), (61, -60, 12.0)]):
        c.ellipse("mid_architecture", x + dx_s, top_y + dy_s, rx_s, 3.6 + si * 0.6, "#F6EFE6", a=0.16 - si * 0.03)
    # Steep pitched terracotta-red/crimson hipped tin-and-tile roof
    c.poly(
        "mid_architecture",
        [(x - 14, top_y + 24), (x + 18, top_y - 12), (x + w - 18, top_y - 12), (x + w + 14, top_y + 24)],
        grad=lin_grad(x, top_y - 12, x, top_y + 24, "#A64438", "#682622"),
    )
    for ri in range(18):
        rx_c = x - 8 + ri * ((w + 16) / 18.0)
        c.rect("mid_architecture", rx_c, top_y + 20, 2.0, 5.0, "#541E1C", a=0.65)
    c.rect("mid_architecture", x + 16, top_y - 14, w - 32, 3.2, "#C86852")
    # Twin pitched attic dormer windows peeking out of roof
    for dx_d in (x + w * 0.34, x + w * 0.66):
        c.poly("mid_architecture", [(dx_d - 12, top_y + 8), (dx_d, top_y - 4), (dx_d + 12, top_y + 8)], "#5E221E")
        c.rect("mid_architecture", dx_d - 8, top_y + 6, 16, 11, "#EDE2D4")
        c.rect("mid_architecture", dx_d - 5, top_y + 8, 10, 7, "#2E2420")
        c.rect("lit_night", dx_d - 4, top_y + 9, 8, 5, "#FFD678", a=0.82)
        c.rect("mid_architecture", dx_d - 0.5, top_y + 8, 1.0, 7, "#EDE2D4")
        c.rect("lit_night", dx_d - 0.5, top_y + 8, 1.0, 7, "#4E3224", a=0.82)
    # Teak veranda pillars, cross-rail balustrade & warm glowing plantation windows
    for px_c in (x + 12, x + w * 0.33, x + w * 0.67, x + w - 16):
        c.rect("mid_architecture", px_c, top_y + 24, 3.8, gy - 14 - (top_y + 24), "#4E3426")
        c.rect("lit_night", px_c, top_y + 24, 3.8, gy - 14 - (top_y + 24), "#3A261C", a=0.80)
    c.rect("mid_architecture", x + 12, gy - 26, w - 24, 2.2, "#FAF4EC")
    for rx_r in (x + 14, x + w - 58):
        for bi_r in range(6):
            c.rect("mid_architecture", rx_r + bi_r * 7.8, gy - 26, 1.4, 12, "#F2EAE0", a=0.72)
    for wi, wx_o in enumerate((22, w * 0.5 - 12, w - 42)):
        ww_w = 24 if wi == 1 else 20
        wh_w = 36 if wi == 1 else 22
        wy_w = gy - 14 - wh_w if wi == 1 else top_y + 34
        c.rect("mid_architecture", x + wx_o, wy_w, ww_w, wh_w, "#2C201B")
        c.rect("lit_night", x + wx_o + 2, wy_w + 2, ww_w - 4, wh_w - 4, "#FFD476", a=0.82)
        c.rect("mid_architecture", x + wx_o + ww_w * 0.5 - 0.7, wy_w, 1.4, wh_w, "#F4EBE0")
        c.rect("lit_night", x + wx_o + ww_w * 0.5 - 0.7, wy_w, 1.4, wh_w, "#4E3224", a=0.84)
        c.rect("mid_architecture", x + wx_o, wy_w + wh_w * 0.5, ww_w, 1.4, "#F4EBE0")
        c.rect("lit_night", x + wx_o, wy_w + wh_w * 0.5, ww_w, 1.4, "#4E3224", a=0.84)
        # Heritage forest-green shutters flanking side windows
        if wi != 1:
            c.rect("mid_architecture", x + wx_o - 5.2, wy_w + 1, 4.4, wh_w - 1, "#2A5842")
            c.rect("mid_architecture", x + wx_o + ww_w + 0.8, wy_w + 1, 4.4, wh_w - 1, "#2A5842")
            c.rect("mid_architecture", x + wx_o - 2.5, wy_w + wh_w, ww_w + 5.0, 2.6, "#72665E")
    # Corrugated roof-tile layering bands for crisp craft texture
    for rt in range(4):
        ins = 16 - rt * 6.5
        c.rect("mid_architecture", x + ins, top_y - 5 + rt * 6.8, w - ins * 2, 1.3, "#541A18", a=0.35)
    # Glowing brass veranda lantern
    lx_v = x + w * 0.5
    c.ellipse("lit_night", lx_v, top_y + 32, 2.8, 3.0, "#FFF4C2", a=0.95)
    c.glow_halo(lx_v, top_y + 32, 18, "#FFE290", "#E8862C", 0.36)


def _tea_hill_contours(
    c: PlaceSceneCanvas, layer: str, x0: float, x1: float, peak_x: float, peak_y: float, base_y: float,
    col_a: str, col_b: str, row_col: str, rim_col: str, rows: int,
) -> None:
    c.path(
        layer,
        f"M{_r(x0)},{_r(base_y)}Q{_r((x0 + peak_x) * 0.5)},{_r(peak_y + 18)},{_r(peak_x)},{_r(peak_y)}"
        f"Q{_r((x1 + peak_x) * 0.5)},{_r(peak_y + 18)},{_r(x1)},{_r(base_y)}Z",
        grad=lin_grad(peak_x, peak_y, peak_x, base_y, col_a, col_b),
    )
    # Rhythmic curved sculpted Munnar tea-hedge contour rows!
    for ri in range(rows):
        t = (ri + 1) / (rows + 1)
        ry = peak_y + (base_y - peak_y) * t
        half_w = (x1 - x0) * 0.5 * (0.28 + t * 0.70)
        sag = 6.0 + t * 8.0
        c.path(
            layer,
            f"M{_r(peak_x - half_w)},{_r(ry + sag)}Q{_r(peak_x)},{_r(ry - sag * 0.6)},{_r(peak_x + half_w)},{_r(ry + sag)}"
            f"L{_r(peak_x + half_w)},{_r(ry + sag + 3.2)}Q{_r(peak_x)},{_r(ry - sag * 0.6 + 3.2)},{_r(peak_x - half_w)},{_r(ry + sag + 3.2)}Z",
            row_col,
            a=0.72,
        )
        c.path(
            layer,
            f"M{_r(peak_x - half_w * 0.94)},{_r(ry + sag - 1.0)}Q{_r(peak_x)},{_r(ry - sag * 0.6 - 1.2)},{_r(peak_x + half_w * 0.94)},{_r(ry + sag - 1.0)}"
            f"L{_r(peak_x + half_w * 0.94)},{_r(ry + sag + 0.5)}Q{_r(peak_x)},{_r(ry - sag * 0.6 + 0.3)},{_r(peak_x - half_w * 0.94)},{_r(ry + sag + 0.5)}Z",
            rim_col,
            a=0.45,
        )
        # Organic scalloped velvety tea-leaf hedge tufts along every contour row!
        tufts = max(6, int(half_w // 12))
        for ti in range(tufts):
            u = (ti + 0.5) / tufts
            tx_t = (peak_x - half_w * 0.92) + u * (half_w * 1.84)
            # Quadratic Bezier point along contour curve
            p0 = ry + sag
            p1 = ry - sag * 0.6
            ty_t = (1 - u) ** 2 * p0 + 2 * (1 - u) * u * p1 + u ** 2 * p0
            c.ellipse(layer, tx_t, ty_t - 0.6, 5.2, 2.2, rim_col if (ti + ri) % 2 == 0 else col_a, a=0.58)


def _draw_sky_and_tea_hills(c: PlaceSceneCanvas) -> None:
    # Luminous misty Western Ghats highland twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1F2C52", "#F4AC74", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#7D6B8E", "#FFE8BC", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 118, 144, 144, grad=rad_grad(480, 118, 144, "#FFF8DE", "#EC9A68", 0.38, 0.0))
    c.ellipse("sky_haze", 480, 118, 25, 25, grad=rad_grad(480, 118, 25, "#FFFDE8", "#FFD47A", 0.92, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F6E2CE", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#D8CADC", 0.26)
    c.cumulus_bank(264, 52, 166, 13, "#544E70", "#B4869A", "#FFEAC4", a=0.38, seed=19)
    c.cumulus_bank(712, 48, 170, 13, "#4E4A6A", "#A87E92", "#FCDDB8", a=0.38, seed=73)
    for bx, by, sc in [(378, 66, 0.94), (398, 60, 0.78), (416, 70, 0.70), (574, 62, 0.88), (594, 68, 0.74)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#38344C", a=0.66)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Far jagged Western Ghats blue-slate massif (Anamudi Peak silhouette!)
    c.path("far_horizon", "M0,200L0,126L86,98L182,118L298,86L412,116L524,78L648,112L774,94L876,118L960,104L960,200Z", "#566378", a=0.76)
    c.path("far_horizon", "M0,200L0,140L140,118L280,136L430,108L560,134L710,116L860,136L960,122L960,200Z", "#425264", a=0.82)
    # Soft drifting valley mist ribbons winding cleanly across Western Ghats ridges!
    for mx_c, my_c, mw_c, mh_c, ma_c in [
        (180, 128, 360, 12, 0.22),
        (580, 122, 420, 14, 0.24),
        (360, 148, 460, 12, 0.20),
        (760, 146, 320, 10, 0.22),
    ]:
        c.path(
            "far_horizon",
            f"M{mx_c - mw_c * 0.5},{my_c}Q{mx_c},{my_c - mh_c},{mx_c + mw_c * 0.5},{my_c}"
            f"Q{mx_c},{my_c + mh_c * 0.6},{mx_c - mw_c * 0.5},{my_c}Z",
            "#F6EFE8",
            a=ma_c,
        )

    # Iconic sweeping contour-lined emerald-chartreuse MUNNAR TEA PLANTATION hills!
    _tea_hill_contours(c, "mid_landmark", -60, 460, 198, 124, 236, "#4A884C", "#245436", "#1D462E", "#86BC64", 10)
    _tea_hill_contours(c, "mid_landmark", 500, 1020, 760, 120, 236, "#448248", "#204D32", "#1A402A", "#7EB460", 11)
    _tea_hill_contours(c, "mid_landmark", 210, 750, 482, 138, 238, "#5A9852", "#2B603C", "#224E32", "#9CCE70", 10)
    # Soft sunlit valley mist nestling between tea ridge folds
    c.path("mid_landmark", "M230,174Q480,158,730,174Q480,188,230,174Z", "#F6EFE6", a=0.22)
    # Tiny curving red-earth dirt tea-picker trail winding up the central emerald hill!
    c.path("mid_landmark", "M424,234Q462,202,482,172Q498,150,486,138L493,138Q508,152,492,176Q472,206,442,234Z", "#B87E58", a=0.72)
    # Distant heritage stone tea-factory perched on misty ridge saddle
    c.rect("far_horizon", 336, 128, 34, 14, "#DFD6CC", a=0.76)
    c.poly("far_horizon", [(332, 128), (353, 118), (374, 128)], "#7E342E", a=0.80)
    c.rect("far_horizon", 362, 110, 4.5, 18, "#6E6866", a=0.78)
    for wf in range(3):
        c.rect("lit_night", 340 + wf * 9, 132, 4.5, 5.0, "#FFD880", a=0.72)
    # Misty highland shola forest cypress/tree silhouettes along distant ridge
    for tx_s, ty_s, th_s in [(262, 132, 14), (274, 134, 18), (288, 136, 13), (622, 126, 16), (636, 124, 20), (650, 128, 15)]:
        c.poly("far_horizon", [(tx_s - 4.5, ty_s), (tx_s, ty_s - th_s), (tx_s + 4.5, ty_s)], "#2B4842", a=0.76)
    # Delicate glowing dusk fireflies hovering over Munnar's emerald tea hills
    for fi_m in range(18):
        h1 = ((fi_m * 2654435761) >> 14) & 0xFFFF
        h2 = (((fi_m + 61) * 2246822519) >> 14) & 0xFFFF
        fx_m = 210 + (h1 % 540)
        fy_m = 148 + (h2 % 68)
        c.ellipse("lit_night", fx_m, fy_m, 1.3, 1.3, "#FFF6B0", a=0.82)
        c.glow_halo(fx_m, fy_m, 5.5, "#FFE890", "#E8A236", 0.22)


def _draw_estate_and_foreground(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Colonial stone-and-whitewash Munnar tea estate bungalows framing the emerald valley!
    _tea_bungalow(c, 12, 192, 132)
    _tea_bungalow(c, 758, 188, 136)

    # Tall slender silver-oak Western Ghats shade trees
    _silver_oak_tree(c, "near_street", 232, gy - 2, 114, 10)
    _silver_oak_tree(c, "near_street", 726, gy - 2, 118, -10)
    _silver_oak_tree(c, "near_street", 306, gy - 2, 84, -8)

    # Low sculpted foreground trimmed tea-bush border wall framing mountain vista
    for bx_t in range(214, 742, 34):
        c.path("near_street", f"M{bx_t - 18},{gy - 2}Q{bx_t - 14},{gy - 19},{bx_t},{gy - 20}Q{bx_t + 14},{gy - 19},{bx_t + 18},{gy - 2}Z", "#265838")
        c.path("near_street", f"M{bx_t - 14},{gy - 8}Q{bx_t},{gy - 21},{bx_t + 14},{gy - 8}Q{bx_t},{gy - 12},{bx_t - 14},{gy - 8}Z", "#5C9854")
        # Occasional blue-violet Neelakurinji hill blossoms!
        if (bx_t // 34) % 2 == 0:
            for ni in range(5):
                c.ellipse("near_street", bx_t - 10 + ni * 5.0, gy - 14 + (ni % 2) * 3.0, 2.0, 2.2, "#6E64C8" if ni % 2 else "#9A8CE4")

    # Woven bamboo tea-plucking baskets brimming with fresh bright-green leaves!
    for bk_x in (348, 616):
        c.poly("near_street", [(bk_x - 10, gy - 14), (bk_x + 10, gy - 14), (bk_x + 7, gy - 1), (bk_x - 7, gy - 1)], "#B08048")
        for ri_b in range(3):
            c.rect("near_street", bk_x - 9 + ri_b * 1.0, gy - 11 + ri_b * 3.4, 18 - ri_b * 2.0, 1.3, "#724E28", a=0.65)
        c.ellipse("near_street", bk_x, gy - 15, 9.5, 4.0, "#68AC56")
        c.ellipse("near_street", bk_x - 2, gy - 16, 6.0, 2.6, "#96CC6E", a=0.72)

    # Warm vintage cast-iron tea estate path lanterns
    for lx_p in (272, 412, 548, 686):
        c.rect("near_street", lx_p - 1.8, gy - 44, 3.6, 44, "#2F3236")
        c.rect("near_street", lx_p - 4.8, gy - 6, 9.6, 6, "#4A4E52")
        c.rect("near_street", lx_p - 5.2, gy - 45, 10.4, 2.0, "#2F3236")
        c.ellipse("lit_night", lx_p, gy - 40.5, 2.6, 3.4, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 40.5, 16, "#FFE290", "#E8862C", 0.34)

    # Mossy basalt-slate & warm terracotta-earth highland tea-estate trail foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#7E6454", "#4E3E36"))
    # Subtle soft grassy mossy shoulder along upper path edge
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 6.0, "#4E7848", a=0.72)
    row_ys = [gy + 6, gy + 19, gy + 36, gy + 55, gy + 76, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 14 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 23 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#8A6E5C", "#785E4E", "#7E7872", "#947864", "#6B5A50"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.5, y0 + 1.3), (sx0 + step - 1.5, y0 + 1.3), (sx0 + step + 2.2, y1 - 1.3), (sx0 - 1.6, y1 - 1.3)],
                tone,
                a=0.78,
            )
            if hx % 4 == 0:
                c.ellipse("ground_surface", sx0 + 2.5, y1 - 1.2, 6.0, 1.6, "#467042", a=0.55)
    # Fine highland red-earth & quartz flecks via Knuth hash
    for gi in range(560):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 191) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#D8C6B2" if gi % 2 else "#382C26", a=0.28)
    for lx_p in (108, 272, 412, 548, 686, 852):
        c.ellipse("ground_surface", lx_p, gy + 18, 44, 10, grad=rad_grad(lx_p, gy + 18, 44, "#F6C06C", "#4E3E36", 0.24, 0.0))


def build_munnar() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "in/kerala/munnar",
        "Munnar",
        "Western Ghats · Tea Plantations · Colonial Bungalow · Neelakurinji",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_tea_hills(c)
    _draw_estate_and_foreground(c)
    return c.to_scene_dict()
