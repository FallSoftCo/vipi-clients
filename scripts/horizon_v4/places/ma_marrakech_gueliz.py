"""#160 Morocco · Marrakech · Guéliz — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Jardin Majorelle Cobalt & Art Deco Guéliz (shard-04):
  - Luminous Moroccan golden-rose twilight sky, snow-dusted High Atlas echo,
    layered cumulus, crescent moon & 42 twinkling stars
  - Hero landmark: Iconic electric MAJORELLE BLUE (cobalt-ultramarine!) Art Deco
    villa studio framed by lemon-yellow window shutters, sculpted teal-green
    prickly pear cacti, slender bamboo culms, bougainvillea & cobalt reflecting
    water-lily pool!
  - Flanking 1930s rosy-terracotta & cream Guéliz Art Deco boulevard blocks along
    Avenue Mohammed V with stepped geometric ziggurat cornices, curved corner
    balconies, emerald striped café parasols & glowing bistro awnings
  - Bitter orange trees heavy with bright fruit, tall giant terracotta-and-saffron
    Majorelle urn pots & warm pale limestone boulevard pavers!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _citrus_tree(c: PlaceSceneCanvas, x: float, base_y: float) -> None:
    """Marrakech Guéliz boulevard bitter orange tree in carved stone tree grate."""
    c.rect("near_street", x - 9, base_y - 2.6, 18, 2.6, "#887A68", rx=0.8)
    c.rect("near_street", x - 2.2, base_y - 32, 4.4, 30, "#5B3E2B")
    for ox, oy, rx, ry, col in [
        (-8, -36, 12, 10, "#2C5636"), (8, -37, 12, 10, "#34643E"),
        (0, -45, 14, 11, "#487E4A"), (-5, -42, 9, 7, "#649854"),
    ]:
        c.ellipse("near_street", x + ox, base_y + oy, rx, ry, col)
    for fx, fy in [(-9, -35), (-3, -44), (5, -42), (9, -33), (0, -32), (-1, -49)]:
        c.ellipse("near_street", x + fx, base_y + fy, 2.1, 2.1, "#F48426")


def _prickly_pear(c: PlaceSceneCanvas, x: float, base_y: float, sc: float = 1.0) -> None:
    c.ellipse("near_street", x, base_y - 10 * sc, 5.4 * sc, 8.2 * sc, "#3C7654")
    c.ellipse("near_street", x - 6.4 * sc, base_y - 18 * sc, 4.4 * sc, 6.2 * sc, "#4A8862")
    c.ellipse("near_street", x + 6.0 * sc, base_y - 19 * sc, 4.6 * sc, 6.4 * sc, "#366B4C")
    c.ellipse("near_street", x - 6.4 * sc, base_y - 24 * sc, 1.8 * sc, 1.8 * sc, "#F2C838")
    c.ellipse("near_street", x + 6.0 * sc, base_y - 25 * sc, 1.8 * sc, 1.8 * sc, "#E6526A")


def _draw_sky_and_majorelle(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1C2452", "#F8A26A", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#B85C72", "#FFE6B4", 0.0, 0.46))
    c.ellipse("sky_haze", 480, 130, 290, 114, grad=rad_grad(480, 130, 290, "#FFF6DA", "#E07250", 0.52, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C8", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#644472", "#CC7480", "#FFE4B0", a=0.40, seed=61)
    c.cumulus_bank(678, 38, 166, 14, "#563C68", "#BE6874", "#FCD6A4", a=0.40, seed=81)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(42):
        sx = 18 + ((i * 233 + (i % 7) * 39 + 15) % 924)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        r = 1.35 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant snow-dusted High Atlas ridge + rosy Guéliz garden rooftops behind cobalt wall
    c.path("far_horizon", "M0,180L140,140L290,156L480,126L670,154L820,136L960,162L960,234L0,234Z", grad=lin_grad(0, 126, 0, 210, "#9B6D7E", "#6E4A5C"))
    c.poly("far_horizon", [(442, 146), (480, 126), (492, 144)], "#FFE8DC", a=0.72)
    for gx_h, gw_h, gy_h, col_h in [
        (194, 52, 162, "#C88270"), (248, 48, 156, "#D89A80"), (298, 44, 166, "#BE7466"),
        (618, 46, 164, "#D6947A"), (666, 52, 158, "#C27C6C"), (720, 48, 166, "#DDA286"),
    ]:
        c.rect("far_horizon", gx_h, gy_h, gw_h, 70, col_h)
        c.rect("far_horizon", gx_h - 1, gy_h - 2.4, gw_h + 2, 2.8, "#F4E6D6", a=0.68)
        for wx_g in (gx_h + 10, gx_h + gw_h - 16):
            c.rect("far_horizon", wx_g, gy_h + 8, 6.2, 8.6, "#362E30", a=0.70)
            c.rect("lit_night", wx_g + 0.8, gy_h + 9, 4.6, 6.6, "#FFE29C", a=0.76)

    # HERO LANDMARK: Electric MAJORELLE BLUE Cubist/Art Deco Garden Villa (cx=480!)
    gy = c.ground_y
    cx = 480.0
    # Lush segmented Jardin Majorelle bamboo grove with feathery angled leaf sprays!
    for bi in range(20):
        bx_b = 330 + bi * 15.8 + (bi % 3) * 2
        top_b = 84 + (bi % 4) * 11
        bcol = "#2C5E3E" if bi % 2 else "#3F784E"
        c.rect("mid_landmark", bx_b, top_b, 2.8, gy - top_b, bcol)
        for ni in range(int(top_b + 8), int(gy - 12), 14):
            c.rect("mid_landmark", bx_b - 0.8, ni, 4.4, 1.3, "#6CA868", a=0.62)
        for ly_o, ldx in [(0, -10), (6, 10), (14, -8)]:
            c.poly("mid_landmark", [(bx_b + 1.4, top_b + ly_o), (bx_b + 1.4 + ldx, top_b + ly_o - 5.2), (bx_b + 1.4 + ldx * 1.15, top_b + ly_o - 1.0)], "#4E8E56", a=0.84)
    # Main electric cobalt-blue Majorelle garden wall & central Art Deco cube!
    c.rect("mid_landmark", cx - 122, 152, 244, gy - 152, grad=lin_grad(cx - 122, 152, cx + 122, 152, "#1E4BC8", "#103298"))
    c.rect("mid_landmark", cx - 124, 148, 248, 4.6, "#F4C834")
    # Carved yellow-and-turquoise zellij frieze band under garden wall coping
    for zi in range(22):
        c.rect("mid_landmark", cx - 118 + zi * 10.8, 155.2, 5.8, 4.4, "#F6CC38" if zi % 2 else "#32B0B6", a=0.72)
    # Lush magenta bougainvillea blossoms cascading over both cobalt side walls!
    for bgx, bgy, br in [
        (370, 152, 10), (384, 155, 8.5), (398, 153, 9), (376, 162, 7.5),
        (562, 152, 9.5), (576, 156, 8.5), (590, 152, 10), (582, 162, 7.5),
    ]:
        c.ellipse("mid_landmark", bgx, bgy, br, br * 0.72, "#2E5E3C")
        c.ellipse("mid_landmark", bgx - 2.0, bgy - 1.8, br * 0.68, br * 0.56, "#D83878", a=0.92)
        c.ellipse("mid_landmark", bgx + 2.6, bgy + 1.2, br * 0.45, br * 0.40, "#F468A2", a=0.90)
    c.rect("mid_landmark", cx - 64, 96, 128, gy - 96, grad=lin_grad(cx - 64, 96, cx + 64, 96, "#2658DE", "#143AA6"))
    # Stepped yellow-and-mint Art Deco parapet crowning Majorelle pavilion
    c.rect("mid_landmark", cx - 66, 91, 132, 5.4, "#F6CC38")
    c.rect("mid_landmark", cx - 42, 82, 84, 9.4, "#1C48C2")
    c.rect("mid_landmark", cx - 44, 78, 88, 4.4, "#F6CC38")
    # Crisp cobalt plaster texture specks
    for fi in range(44):
        c.rect("mid_landmark", cx - 58 + ((fi * 29) % 112), 102 + ((fi * 17) % 108), 5.6, 1.8, "#5C8AFF" if fi % 2 else "#0B2474", a=0.34)
    # Lemon-yellow framed keyhole arched studio windows & wooden door!
    for wx_m in (cx - 42, cx + 42):
        c.rect("mid_landmark", wx_m - 12, 114, 24, 34, "#F6CC38", rx=6.0)
        c.rect("mid_landmark", wx_m - 9.0, 117, 18, 28, "#183882", rx=4.2)
        c.rect("lit_night", wx_m - 7.6, 118.4, 15.2, 25.2, "#FFE69C", a=0.82, rx=3.2)
        for ln in ("mid_landmark", "lit_night"):
            c.rect(ln, wx_m - 0.8, 117, 1.6, 28, "#F6CC38")
            c.rect(ln, wx_m - 9.0, 130.2, 18, 1.6, "#F6CC38")
    # Iconic central emerald-and-lemon Majorelle doorway
    c.path("mid_landmark", f"M{cx - 18},{gy}L{cx - 18},154Q{cx},134,{cx + 18},154L{cx + 18},{gy}Z", "#F6CC38")
    c.path("mid_landmark", f"M{cx - 14},{gy}L{cx - 14},156Q{cx},140,{cx + 14},156L{cx + 14},{gy}Z", "#1B4C42")
    c.rect("lit_night", cx - 10, 160, 20, gy - 160, "#FFD880", a=0.72)
    # Vibrant turquoise-cobalt Majorelle reflecting basin & crimson water lilies!
    c.rect("near_street", cx - 58, gy - 12, 116, 12, "#F6CC38", rx=1.8)
    c.rect("near_street", cx - 54, gy - 10.6, 108, 4.4, "#248EA6")
    for lix in (cx - 32, cx - 8, cx + 22, cx + 42):
        c.ellipse("near_street", lix, gy - 9.2, 4.0, 1.4, "#3A8856")
        c.ellipse("near_street", lix, gy - 10.2, 2.0, 1.3, "#F28BA8")


def _art_deco_gueliz_block(c: PlaceSceneCanvas, x: float, w: float, top_y: float, hi: str, lo: str, awc: str, seed: int) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    # Stepped 1930s French-Moroccan Art Deco ziggurat parapet!
    c.rect("mid_architecture", x - 2, top_y - 3.6, w + 4, 5.2, "#FAF2E4")
    c.rect("mid_architecture", x + w * 0.24, top_y - 12, w * 0.52, 9.0, hi)
    c.rect("mid_architecture", x + w * 0.24 - 2, top_y - 14.5, w * 0.52 + 4, 3.0, "#FAF2E4")
    # Vertical Art Deco fluted pilaster relief stripes
    for px_p in (x + 8, x + w - 12):
        c.rect("mid_architecture", px_p, top_y + 4, 4.2, gy - top_y - 68, "#FFF6E8", a=0.42)
    for fi in range(48):
        c.rect("mid_architecture", x + 10 + ((fi * 29 + seed * 11) % max(8, int(w - 22))), top_y + 8 + ((fi * 17) % 116), 5.8, 1.8, "#FFF6EC" if fi % 2 else "#7A4638", a=0.28)
    cols = 3
    ww = 22.0
    gap = (w - cols * ww) / (cols + 1)
    for row_y in (top_y + 18, top_y + 56):
        for ci in range(cols):
            wx = x + gap + ci * (ww + gap)
            c.rect("mid_architecture", wx - 1.8, row_y - 1.8, ww + 3.6, 28.6, "#FAF4E8", rx=1.4)
            c.rect("mid_architecture", wx, row_y, ww, 25, "#26323C")
            if (ci + seed + int(row_y)) % 4 != 0:
                c.rect("lit_night", wx + 1.2, row_y + 1.2, ww - 2.4, 22.6, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + ww * 0.5 - 0.6, row_y, 1.2, 25, "#FAF4E8")
                    c.rect(ln, wx, row_y + 11.8, ww, 1.2, "#FAF4E8")
            # Curved mint-green 1930s Art Deco wrought-iron balcony
            c.rect("mid_architecture", wx - 3.6, row_y + 23.2, ww + 7.2, 2.2, "#245C54")
            for pk in range(5):
                c.rect("mid_architecture", wx - 2.4 + pk * 6.0, row_y + 18.2, 1.1, 5.2, "#245C54")
    c.scalloped_awning("mid_architecture", x + 4, gy - 60, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 47, w - 16, 47, "#2A201E")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 30, "#FFD888", a=0.84)
    for li, lcol in enumerate(["#F6CC38", "#38A89A", "#E65242"]):
        lx_l = x + 32 + li * ((w - 64) / 2.0)
        c.rect("mid_architecture", lx_l - 0.5, gy - 48, 1.0, 6.0, "#2A201E")
        c.ellipse("mid_architecture", lx_l, gy - 39.5, 3.6, 4.4, lcol)
        c.ellipse("lit_night", lx_l, gy - 39.5, 2.4, 3.0, "#FFF4C4", a=0.86)
        c.glow_halo(lx_l, gy - 39.5, 10, "#FFE498", lcol, 0.28)


def _draw_garden_boulevard_and_pavers(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _art_deco_gueliz_block(c, 6, 184, 80, "#E49A84", "#AD6858", "#1C5A52", 1)
    _art_deco_gueliz_block(c, 770, 184, 82, "#EFE0C6", "#BAAB8E", "#C43E32", 2)

    # Terracotta Majorelle café planters & spiky blue-agave rosettes flanking the urns!
    for agx in (290, 670):
        for blade in range(7):
            ang = (blade - 3) * 7.5
            c.poly("near_street", [(agx - 2.0, gy - 2), (agx + ang, gy - 24 + abs(blade - 3) * 2.2), (agx + 2.0, gy - 2)], "#3C7E76" if blade % 2 else "#569A90")
    # Classic emerald-green striped Guéliz boulevard café parasols flanking Majorelle!
    for px_u in (250, 710):
        c.rect("near_street", px_u - 1.2, gy - 38, 2.4, 38, "#3B2B20")
        c.poly("near_street", [(px_u - 22, gy - 34), (px_u, gy - 46), (px_u + 22, gy - 34)], "#1C5A52")
        c.poly("near_street", [(px_u - 10, gy - 34), (px_u, gy - 46), (px_u + 10, gy - 34)], "#FAF4E8", a=0.88)
        c.rect("near_street", px_u - 10, gy - 15, 20, 2.2, "#FAF4E8")
        c.rect("near_street", px_u - 1.0, gy - 13, 2.0, 13, "#2A2E30")

    # Iconic giant saffron-yellow & vermilion Majorelle ceramic urn pots!
    for ux, ucol in [(356, "#F6C832"), (402, "#E45238"), (558, "#E45238"), (604, "#F6C832")]:
        c.ellipse("near_street", ux, gy - 12, 8.6, 12.0, ucol)
        c.rect("near_street", ux - 6.0, gy - 25, 12.0, 3.2, ucol)
        c.rect("near_street", ux - 7.0, gy - 26, 14.0, 1.8, "#FAF4E4")
        c.ellipse("near_street", ux, gy - 28, 5.2, 4.2, "#326846")

    # Prickly pear cacti, citrus bitter-orange trees & boulevard globe lamps
    _prickly_pear(c, 314, gy - 2, 1.05)
    _prickly_pear(c, 646, gy - 2, 1.05)
    _citrus_tree(c, 224, gy - 2)
    _citrus_tree(c, 736, gy - 2)
    for lx_a in (268, 692):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 68, "#243038")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.ellipse("lit_night", lx_a, gy + 10, 36, 14, grad=rad_grad(lx_a, gy + 10, 36, "#FFC26A", "#DE7632", 0.22, 0.0))

    # Sun-warmed pale rose-sandstone Avenue Mohammed V pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D8BEA8", "#9B806C"))
    stone_cols = ["#E4CAB4", "#C2A892", "#EED6C2", "#B29884"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF8EC", a=0.22)
            x_cur += w
            idx += 1
    for i in range(560):
        hx = ((i * 2654435761) >> 14) & 0xFFFF
        hy = (((i + 83) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 3 + (hy % 82), 1.6, 1.0, "#FFF8EC" if i % 2 else "#5E463A", a=0.20)


def build_gueliz() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ma/marrakech/gueliz",
        "Guéliz",
        "Jardin Majorelle · Cobalt Villa · Art Deco Avenue · Citrus Trees",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_majorelle(c)
    _draw_garden_boulevard_and_pavers(c)
    return c.to_scene_dict()
