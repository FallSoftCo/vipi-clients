"""#178 Japan · Hokkaido · Furano — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Farm Tomita Lavender Hills & Daisetsuzan Peaks (shard-04):
  - Luminous summer Hokkaido golden-lavender-indigo dusk sky with soaring swallows,
    soft layered cumulus banks, crescent moon & 56 twinkling stars
  - Far horizon: Snow-streaked Tokachidake & Daisetsuzan volcanic mountain range
    rising softly above sunlit patchwork Biei agricultural valley hills
  - Iconic mid landmark: Sweeping rainbow-striped undulating lavender hills of
    FARM TOMITA — deep royal violet, lilac-purple, marigold-gold, poppy-crimson
    & sage-green curving bloom rows carpeted with individual lavender flower tufts!
  - Heritage rural Hokkaido buildings: Red-roofed cedar-plank Farm Tomita
    wooden barn & lavender soft-serve garden kiosk with striped awning, warm
    glowing windows, hanging flower baskets, Shirakaba birches & gravel trail!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _birch_tree(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(
        layer,
        f"M{_r(x - 2.8)},{_r(base_y)}Q{_r(x + lean * 0.42 - 1.6)},{_r(base_y - h * 0.55)},{_r(tx - 1.2)},{_r(ty)}"
        f"L{_r(tx + 1.2)},{_r(ty)}Q{_r(x + lean * 0.42 + 1.6)},{_r(base_y - h * 0.55)},{_r(x + 2.8)},{_r(base_y)}Z",
        "#F4EFE6",
    )
    for li in range(8):
        lx = x + lean * (li / 8.0)
        ly = base_y - (li + 0.8) * (h / 9.2)
        c.rect(layer, lx - 1.6 if li % 2 == 0 else lx - 0.5, ly, 2.6, 1.2, "#3C3634", a=0.72)
    for ox, oy, rx, ry, col in [
        (-15, 3, 14, 8, "#3B6C44"),
        (15, 5, 14, 7.5, "#32603C"),
        (-5, -12, 17, 9, "#52884E"),
        (8, -4, 15, 8, "#467A48"),
        (0, -21, 13, 7, "#6CA25A"),
    ]:
        cx_l, cy_l = tx + ox, ty + oy
        c.poly(
            layer,
            [
                (cx_l - rx, cy_l + 2), (cx_l - rx * 0.6, cy_l - ry * 0.78), (cx_l, cy_l - ry),
                (cx_l + rx * 0.58, cy_l - ry * 0.72), (cx_l + rx, cy_l + 1),
                (cx_l + rx * 0.5, cy_l + ry * 0.5), (cx_l - rx * 0.5, cy_l + ry * 0.48),
            ],
            col,
        )


def _farm_barn_or_kiosk(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_barn: bool) -> None:
    gy = c.ground_y
    # Warm honey-cedar Furano farmhouse barn or lavender-cream garden kiosk
    if is_barn:
        c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, "#A87B54", "#724E34"))
        for bi in range(int((gy - top_y - 26) // 8)):
            c.rect("mid_architecture", x + 2, top_y + 22 + bi * 8, w - 4, 1.0, "#503522", a=0.45)
        roof_a, roof_b = "#6B4E8A", "#463062"
    else:
        c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, "#F4ECF6", "#D2C4DC"))
        roof_a, roof_b = "#88443C", "#582824"
    c.rect("mid_architecture", x - 2, gy - 11, w + 4, 11, "#7E7470")
    c.poly(
        "mid_architecture",
        [(x - 12, top_y + 22), (x + 14, top_y - 12), (x + w - 14, top_y - 12), (x + w + 12, top_y + 22)],
        grad=lin_grad(x, top_y - 12, x, top_y + 22, roof_a, roof_b),
    )
    for rt in range(4):
        ins = 12 - rt * 5.8
        c.rect("mid_architecture", x + ins, top_y - 5 + rt * 6.5, w - ins * 2, 1.4, "#2A1E34", a=0.32)
    c.rect("mid_architecture", x + 12, top_y - 14, w - 24, 3.0, "#E4D4EC")
    # Crisp attic gable dormer window peeking from pitched roof
    dx_d = x + w * 0.5
    c.poly("mid_architecture", [(dx_d - 12, top_y + 7), (dx_d, top_y - 5), (dx_d + 12, top_y + 7)], roof_b)
    c.rect("mid_architecture", dx_d - 8, top_y + 5, 16, 11, "#F4ECF6")
    c.rect("mid_architecture", dx_d - 5, top_y + 7, 10, 7, "#2E2430")
    c.rect("lit_night", dx_d - 4, top_y + 8, 8, 5, "#FFD678", a=0.82)
    if is_barn:
        # Warm glowing barn windows & cross-braced double wooden barn doors
        for wi, wx_o in enumerate((20, w * 0.5 - 16, w - 42)):
            ww_w = 32 if wi == 1 else 22
            wh_w = 38 if wi == 1 else 20
            wy_w = gy - 11 - wh_w if wi == 1 else top_y + 34
            c.rect("mid_architecture", x + wx_o - 2, wy_w - 2, ww_w + 4, wh_w + 4, "#F6F0F8")
            c.rect("mid_architecture", x + wx_o, wy_w, ww_w, wh_w, "#2C1E28")
            c.rect("lit_night", x + wx_o + 2, wy_w + 2, ww_w - 4, wh_w - 4, "#FFD478", a=0.82)
            c.rect("mid_architecture", x + wx_o + ww_w * 0.5 - 0.8, wy_w, 1.6, wh_w, "#F4ECF6")
            c.rect("lit_night", x + wx_o + ww_w * 0.5 - 0.8, wy_w, 1.6, wh_w, "#4A2E20", a=0.82)
    else:
        # Lavender ice-cream kiosk serving counter w/ lilac awning, mullions & hanging pendant lamps!
        c.rect("mid_architecture", x + 18, top_y + 36, w - 36, 28, "#2A2028")
        c.rect("lit_night", x + 22, top_y + 40, w - 44, 24, "#EAB254", a=0.52)
        for mi_k in (x + 56, x + w - 56):
            c.rect("mid_architecture", mi_k - 1.2, top_y + 36, 2.4, 28, "#6E5A78")
            c.rect("lit_night", mi_k - 1.2, top_y + 36, 2.4, 28, "#4A3A52", a=0.84)
        # Cute little purple-and-white lavender soft-serve cone sign beside window!
        c.poly("mid_architecture", [(x + 34, gy - 30), (x + 42, gy - 30), (x + 38, gy - 20)], "#D89E54")
        c.ellipse("mid_architecture", x + 38, gy - 33, 4.2, 4.5, "#B48AE8")
        c.ellipse("mid_architecture", x + 38, gy - 36.5, 2.6, 2.5, "#F6E8FF")
        # Twin glowing pendant lights under serving eaves
        for lx_k in (x + w * 0.38, x + w * 0.62):
            c.ellipse("lit_night", lx_k, top_y + 45, 2.2, 2.6, "#FFF4C4", a=0.92)
            c.glow_halo(lx_k, top_y + 45, 11, "#FFE498", "#E89830", 0.30)
        c.scalloped_awning("mid_architecture", x + 12, top_y + 32, w - 24, 9.5, 7, "#7B5BA6", "#FAF4FC", "#2A1E30")
        c.rect("mid_architecture", x + 16, gy - 28, w - 32, 3.2, "#F6F0FA")
        # Hanging lavender flower baskets flanking serving window
        for bx_b in (x + 12, x + w - 12):
            c.rect("mid_architecture", bx_b - 4.0, top_y + 48, 8.0, 5.0, "#A87048")
            c.ellipse("mid_architecture", bx_b, top_y + 46, 6.2, 3.2, "#5E8E52")
            for fi in range(3):
                c.ellipse("mid_architecture", bx_b - 3 + fi * 3, top_y + 44, 1.6, 2.2, "#9B74D0")
    lx_v = x + w * 0.5
    c.ellipse("lit_night", lx_v, gy - 50, 2.5, 2.8, "#FFF4C2", a=0.94)
    c.glow_halo(lx_v, gy - 50, 16, "#FFE290", "#E8862C", 0.34)


def _draw_sky_and_lavender_hills(c: PlaceSceneCanvas) -> None:
    # Luminous Furano summer golden-lavender-indigo twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#22245C", "#F6AA82", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#946CA8", "#FFE8C6", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 142, 142, grad=rad_grad(480, 118, 142, "#FFF8E4", "#E698B8", 0.36, 0.0))
    c.ellipse("sky_haze", 480, 118, 24, 24, grad=rad_grad(480, 118, 24, "#FFFDE8", "#FFD880", 0.92, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8E0E8", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E2D8F2", 0.26)
    c.cumulus_bank(244, 52, 162, 13, "#584878", "#BA88AC", "#FFEAD0", a=0.38, seed=11)
    c.cumulus_bank(724, 48, 166, 13, "#504272", "#AE7CA2", "#FCE2C8", a=0.38, seed=59)
    for bx, by, sc in [(342, 68, 0.92), (364, 60, 0.78), (618, 64, 0.90), (640, 70, 0.74)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#3B3252", a=0.66)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant snow-streaked Tokachidake / Daisetsuzan mountain range
    c.path("far_horizon", "M0,188L0,130L120,104L240,126L376,94L492,118L618,90L744,116L864,98L960,118L960,188Z", "#5D6286", a=0.78)
    for px_m, py_m, w_m in [(120, 104, 34), (376, 94, 42), (618, 90, 44), (864, 98, 36)]:
        c.poly("far_horizon", [(px_m - w_m * 0.55, py_m + 18), (px_m, py_m), (px_m + w_m * 0.55, py_m + 18), (px_m + w_m * 0.16, py_m + 12), (px_m, py_m + 18), (px_m - w_m * 0.18, py_m + 12)], "#F8EEF2", a=0.58)
    c.path("far_horizon", "M0,188L0,148Q240,128,480,142Q720,152,960,134L960,188Z", "#506E58", a=0.84)

    # Iconic FARM TOMITA RAINBOW & LAVENDER sweeping agricultural hills!
    c.path("mid_landmark", "M0,236L0,162Q220,134,480,152Q740,166,960,140L960,236Z", grad=lin_grad(0, 140, 0, 236, "#5C4488", "#3E2C62"))
    # Sweeping perspective diagonal/curved flower stripes (lavender, lilac, marigold, crimson, sage!)
    band_cols = [
        ("#7C56B4", "#A482DC"),
        ("#66429E", "#8F6CCB"),
        ("#8B62C2", "#BCA0EC"),
        ("#D89E36", "#F4CC58"),
        ("#CC4E48", "#EC7C6E"),
        ("#5A924C", "#88BC6C"),
    ]
    rows = 12
    for ri in range(rows):
        t = ri / (rows - 1)
        y_left = 152 + t * 80
        y_mid = 148 + t * 82
        y_right = 150 + t * 80
        col_dark, col_lit = band_cols[ri % 3] if ri < 6 else band_cols[(ri - 3) % len(band_cols)]
        c.path(
            "mid_landmark",
            f"M-10,{_r(y_left)}Q240,{_r(y_mid - 10)},480,{_r(y_mid)}T970,{_r(y_right)}"
            f"L970,{_r(y_right + 8.5)}T480,{_r(y_mid + 8.5)}Q240,{_r(y_mid - 1.5)},-10,{_r(y_left + 8.5)}Z",
            col_dark,
            a=0.92,
        )
        # Organic staggered windswept lavender / flower blossom tufts (ZERO vertical grid columns!)
        n_tufts = 32
        for ti in range(n_tufts):
            seed_t = (ri * 53 + ti * 31 + 11)
            jit = (((seed_t * 2654435761) >> 14) % 18) - 9
            u = (ti + 0.5 + (ri % 2) * 0.48) / n_tufts
            tx_f = (u * PLACE_VB_W + jit) % PLACE_VB_W
            ty_f = y_left + (y_mid - y_left) * (1.0 - abs(u - 0.5) * 2.0) + (((seed_t * 2246822519) >> 14) % 5) - 1
            rx_t = 6.2 + (seed_t % 3) * 1.4
            c.ellipse("mid_landmark", tx_f, ty_f + 1.8, rx_t, 2.6, col_lit, a=0.68)
            c.ellipse("mid_landmark", tx_f - 1.2, ty_f + 0.5, 2.4, 1.4, "#F8ECFF" if col_dark in ("#7C56B4", "#66429E", "#8B62C2") else "#FFF4C8", a=0.40)

    # Cozy white wooden wind-turned Furano farm windmill anchored solidly on grassy mound!
    wx_m, wy_m = 480, 144
    c.ellipse("mid_landmark", wx_m, wy_m + 18, 22, 5.5, "#3E6A44")
    c.poly("mid_landmark", [(wx_m - 6, wy_m + 18), (wx_m - 3, wy_m - 2), (wx_m + 3, wy_m - 2), (wx_m + 6, wy_m + 18)], "#F4ECF6")
    for ang in (0, 90, 180, 270):
        import math
        rad = math.radians(ang + 32)
        c.poly(
            "mid_landmark",
            [(wx_m, wy_m), (wx_m + math.cos(rad) * 14 - math.sin(rad) * 1.8, wy_m + math.sin(rad) * 14 + math.cos(rad) * 1.8), (wx_m + math.cos(rad) * 14 + math.sin(rad) * 1.8, wy_m + math.sin(rad) * 14 - math.cos(rad) * 1.8)],
            "#FAF6FC",
            a=0.88,
        )


def _draw_farm_and_path(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Low weathered whitewashed wooden garden fence along lavender edge
    for fx_p in range(214, 748, 36):
        c.rect("mid_architecture", fx_p - 1.6, gy - 16, 3.2, 16, "#EFE8F2")
    for ry_f in (gy - 12, gy - 6):
        c.rect("mid_architecture", 214, ry_f, 534, 1.8, "#F8F2FA", a=0.85)

    # Heritage wooden Farm Tomita barn & lavender soft-serve garden kiosk
    _farm_barn_or_kiosk(c, 8, 198, 134, True)
    _farm_barn_or_kiosk(c, 756, 196, 138, False)

    # Ivory-bark Hokkaido Shirakaba birch trees framing the lavender rainbow hills
    _birch_tree(c, "near_street", 232, gy - 2, 108, 10)
    _birch_tree(c, "near_street", 726, gy - 2, 112, -10)

    # Cozy warm wooden garden lamp posts + glowing lavender fireflies!
    for lx_p in (312, 424, 536, 648):
        c.rect("near_street", lx_p - 1.8, gy - 42, 3.6, 42, "#544038")
        c.rect("near_street", lx_p - 4.4, gy - 44, 8.8, 2.2, "#3C2D26")
        c.ellipse("lit_night", lx_p, gy - 40, 2.4, 3.0, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 40, 15, "#FFE290", "#E8862C", 0.34)
    # Lush foreground lavender flower planters hugging the fence edge
    for lx_b in range(248, 720, 32):
        c.ellipse("near_street", lx_b, gy - 4, 12, 4.5, "#3E6B42")
        for fi in range(4):
            c.ellipse("near_street", lx_b - 6 + fi * 4, gy - 8 - (fi % 2) * 2.5, 2.2, 3.2, "#8D62C8" if fi % 2 else "#B48AE8")
    for fi_l in range(18):
        s1, s2 = (fi_l + 5) * 89, (fi_l + 13) * 151
        hx = ((s1 * 2654435761) >> 14) & 0xFFFF
        hy = ((s2 * 2246822519) >> 14) & 0xFFFF
        c.ellipse("lit_night", 210 + (hx % 540), 156 + (hy % 64), 1.3, 1.3, "#FFF6B0", a=0.82)
        c.glow_halo(210 + (hx % 540), 156 + (hy % 64), 5.5, "#FFE890", "#E8A236", 0.22)

    # Warm sandy gravel garden walkway foreground bordered by pale slate curbs!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B4A28E", "#7E6E5E"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 4.2, "#D2C4B4", a=0.80)
    for ri in range(6):
        ry_d = gy + 12 + ri * 12.5
        c.path("ground_surface", f"M-10,{ry_d}Q240,{ry_d - 2},480,{ry_d + 1.5}T970,{ry_d - 1.5}L970,{ry_d + 2.0}T480,{ry_d + 3.5}Q240,{ry_d}, -10,{ry_d + 2.0}Z", "#948270", a=0.35)
    # Fine crushed quartz-and-lavender gravel flecks via Knuth hash
    for gi in range(720):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 241) * 2246822519) >> 14) & 0xFFFF
        col_g = "#EFE6DC" if gi % 3 == 0 else ("#5E4E42" if gi % 3 == 1 else "#A890C4")
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, col_g, a=0.30)
    for lx_p in (106, 312, 424, 536, 648, 854):
        c.ellipse("ground_surface", lx_p, gy + 18, 44, 10, grad=rad_grad(lx_p, gy + 18, 44, "#F6C06C", "#7E6E5E", 0.22, 0.0))


def build_furano() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/hokkaido/furano",
        "Furano",
        "Farm Tomita · Lavender Hills · Daisetsuzan Peaks · Birch Barn",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_lavender_hills(c)
    _draw_farm_and_path(c)
    return c.to_scene_dict()
