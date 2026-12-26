"""#143 Portugal · Lisbon · Bairro Alto — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Elevador da Bica, Fado Taverns & Miradouro (shard-04):
  - Luminous Atlantic tangerine-rose & indigo evening sky, cumulus & 34 stars
  - Sweeping steep hilltop canyon framing the shimmering Tagus estuary far below
  - Iconic vintage mustard-yellow & ivory ELEVADOR DA BICA funicular streetcar
    with brass headlamp, pantograph wire & warm glowing wooden cabin interior
  - Narrow azulejo-clad & pastel terracotta/lavender/ochre Bairro Alto facades
    draped in festive catenary São João bunting, cascading bougainvillea,
    wrought-iron balconies & glowing cozy fado tavern doorways
  - Foreground: Wrought-iron Miradouro vista railing, sidewalk café bistro
    tables with candles & warm black-and-white basalt Calçada pavers
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_vista(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E2D5E", "#F8A476", 0.0, 0.96))
    c.rect("sky_haze", 0, 48, PLACE_VB_W, 148, grad=lin_grad(0, 48, 0, 196, "#CA7474", "#FFE4B4", 0.0, 0.40))
    c.ellipse("sky_haze", 480, 134, 258, 108, grad=rad_grad(480, 134, 258, "#FFF4DA", "#E0845C", 0.50, 0.0))
    c.cirrus_streak(186, 22, 188, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(738, 18, 186, 3.0, "#F6C2CE", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#685684", "#D0848E", "#FFE4B6", a=0.40, seed=61)
    c.cumulus_bank(678, 38, 166, 14, "#5A4C7C", "#C27A86", "#FCDAB0", a=0.40, seed=79)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(34):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.82 if i % 2 else 0.46)

    # Distant terracotta rooftops tumbling down toward the shimmering Tagus estuary + sailboat
    c.rect("mid_water", 290, 174, 380, 58, grad=lin_grad(0, 174, 0, 232, "#245472", "#122E40"))
    c.poly("mid_water", [(466, 186), (484, 186), (480, 190), (470, 190)], "#FAF6EE")
    c.poly("mid_water", [(474, 185), (474, 170), (483, 185)], "#FFFBF2")
    for gi in range(68):
        gx_w = 304 + ((gi * 49) % 352)
        gy_w = 178 + ((gi * 5) % 48)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 3) * 5, 1.2, "#E4F2F6" if gi % 2 else "#FFE2A2", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1, gy_w, 10, 1.1, "#FFD47E", a=0.30)
    # Cascading far hillside rooftops flanking the narrow Bica canyon gap
    for bx_r, bw_r, by_r, col_r in [
        (292, 62, 138, "#E0A482"), (356, 54, 150, "#D88276"),
        (552, 56, 148, "#C6B0D2"), (610, 62, 134, "#E2B66E"),
    ]:
        c.rect("far_horizon", bx_r, by_r, bw_r, 42, col_r)
        c.poly("far_horizon", [(bx_r - 2, by_r), (bx_r + 6, by_r - 8), (bx_r + bw_r - 6, by_r - 8), (bx_r + bw_r + 2, by_r)], "#A84E36")
        c.ellipse("lit_night", bx_r + bw_r * 0.5, by_r + 12, 2.2, 2.8, "#FFE29C", a=0.78)


def _bairro_facade(
    c: PlaceSceneCanvas,
    x: float,
    w: float,
    top_y: float,
    hi: str,
    lo: str,
    tile_col: str,
    awc: str,
    seed: int,
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    for ti in range(int(w // 12)):
        c.ellipse("mid_architecture", x + 6 + ti * 12, top_y - 4.2, 6.2, 3.6, "#B8563A" if ti % 2 else "#96402C")
    # Decorative Portuguese azulejo tile dado band across mid-facade
    for az in range(int(w // 10)):
        c.rect("mid_architecture", x + 2 + az * 10, top_y + 44, 8.2, 6.0, tile_col if (az + seed) % 2 == 0 else "#FAF6EE", a=0.74)
    for fi in range(36):
        c.rect("mid_architecture", x + 6 + ((fi * 23 + seed * 7) % max(6, int(w - 14))), top_y + 8 + ((fi * 17) % 108), 4.2, 1.4, "#FFF6EC" if fi % 2 else "#5A302C", a=0.26)
    cols = 2 if w >= 120 else 1
    win_w = 22.0
    gap = (w - cols * win_w) / (cols + 1)
    for row_y in (top_y + 12, top_y + 56):
        if row_y + 30 > gy - 68:
            continue
        for ci in range(cols):
            wx = x + gap + ci * (win_w + gap)
            c.rect("mid_architecture", wx - 1.8, row_y - 1.8, win_w + 3.6, 29.6, "#FAF6EE")
            c.rect("mid_architecture", wx, row_y, win_w, 26, "#24303C")
            if (ci + seed + row_y) % 4 != 0:
                c.rect("lit_night", wx + 1.0, row_y + 1.0, win_w - 2.0, 24, "#FFE29C", a=0.82)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + win_w * 0.5 - 0.6, row_y, 1.2, 26, "#FAF6EE")
                    c.rect(ln, wx, row_y + 12.4, win_w, 1.2, "#FAF6EE")
            c.rect("mid_architecture", wx + win_w * 0.5 - 0.6, row_y, 1.2, 26, "#FAF6EE")
            c.rect("mid_architecture", wx, row_y + 12.4, win_w, 1.2, "#FAF6EE")
            # Wrought-iron Juliet balcony with vertical pickets + magenta bougainvillea cascade!
            c.rect("mid_architecture", wx - 4, row_y + 24, win_w + 8, 2.2, "#24282E")
            for pk in range(5):
                c.rect("mid_architecture", wx - 3 + pk * 6.5, row_y + 18, 1.2, 6.4, "#24282E")
            if (ci + seed) % 2 == 0:
                for bi in range(4):
                    c.ellipse("mid_architecture", wx - 2 + bi * 7.2, row_y + 23.0 + (bi % 2) * 3.0, 3.6, 2.8, "#C83E6A" if bi % 2 == 0 else "#4A7844")
    # Ground-floor cozy Fado tavern doorway & scalloped awning
    c.scalloped_awning("mid_architecture", x + 4, gy - 62, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 49, w - 16, 49, "#2E2220")
    c.rect("lit_night", x + 14, gy - 42, w - 28, 32, "#FFD888", a=0.84)
    c.rect("mid_architecture", x + 12, gy - 12, w - 24, 12, awc)


def _draw_bairro_and_bica(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Steep colorful terraced Bairro Alto facades framing the narrow Bica canyon!
    _bairro_facade(c, 6, 146, 62, "#DE9288", "#A8625A", "#245494", "#8A2E34", 1)
    _bairro_facade(c, 154, 136, 74, "#EAB856", "#B68834", "#2E6A5C", "#1E4B78", 2)
    _bairro_facade(c, 670, 136, 72, "#B49AC6", "#806896", "#245494", "#28564A", 3)
    _bairro_facade(c, 808, 146, 64, "#DA8460", "#A4583C", "#245494", "#8E4A24", 4)

    # Overhead catenary São João festive bunting & warm twilight string bulbs!
    bunt_cols = ["#E24852", "#F4C23A", "#2A8876", "#3E6AA8", "#FAF4EA"]
    for y_start, y_sag in [(96, 20), (132, 16)]:
        x0, x1 = 286.0, 674.0
        mx_b, my_b = (x0 + x1) * 0.5, y_start + y_sag
        c.path("near_street", f"M{x0},{y_start}Q{mx_b},{my_b},{x1},{y_start}L{x1},{y_start + 1.2}Q{mx_b},{my_b + 1.2},{x0},{y_start + 1.2}Z", "#26201E", a=0.82)
        for pi in range(11):
            t = (pi + 0.5) / 11.0
            px = (1 - t) ** 2 * x0 + 2 * (1 - t) * t * mx_b + t ** 2 * x1
            py = (1 - t) ** 2 * y_start + 2 * (1 - t) * t * my_b + t ** 2 * y_start
            if y_start < 110:
                c.poly("near_street", [(px - 5.2, py + 0.6), (px + 5.2, py + 0.6), (px, py + 11.2)], bunt_cols[pi % len(bunt_cols)])
            else:
                c.ellipse("lit_night", px, py + 2.6, 2.3, 2.6, "#FFF2C0")
                c.glow_halo(px, py + 2.6, 10, "#FFE498", "#E89242", 0.30)

    # Twin steel tram rails & overhead catenary line down central Bica canyon
    c.rect("near_street", 288, gy - 20, 384, 20, "#C8C0B2")
    c.rect("near_street", 286, gy - 22.5, 388, 3.0, "#ECE4D4")
    c.rect("near_street", 288, gy - 36, 384, 2.0, "#242A32")
    for rx_i in range(294, 672, 16):
        c.rect("near_street", rx_i, gy - 36, 1.6, 14, "#242A32")
    # HERO ICON: Vintage mustard-yellow & ivory ELEVADOR DA BICA streetcar!
    fx = 480.0
    c.rect("near_street", fx - 54, gy - 68, 108, 44, grad=lin_grad(fx - 54, gy - 68, fx + 54, gy - 68, "#F2C038", "#C89422"), rx=5.2)
    c.rect("near_street", fx - 54, gy - 72, 108, 6.2, "#FAF6EE", rx=3.0)
    c.rect("near_street", fx - 56, gy - 44, 112, 3.0, "#8E342C")
    # Red diamond Lisbon Carris crest & brass headlamp
    c.ellipse("near_street", fx, gy - 34, 4.6, 4.6, "#C83E32")
    c.ellipse("lit_night", fx + 46, gy - 32, 3.2, 3.2, "#FFF8D4")
    c.glow_halo(fx + 46, gy - 32, 16, "#FFF2BE", "#E8B058", 0.40)
    # 4 arched vintage wooden cabin windows glowing warmly at Blue Hour!
    for wi in range(4):
        wx_t = fx - 44 + wi * 23.0
        c.rect("near_street", wx_t, gy - 62, 18, 16, "#2A323C", rx=2.2)
        c.rect("lit_night", wx_t + 1.0, gy - 61, 16, 14, "#FFE49C", a=0.88, rx=1.6)
    # Steel pantograph arm & trolley wheel poles
    c.poly("near_street", [(fx - 14, gy - 72), (fx, gy - 88), (fx + 14, gy - 72)], "#34383E")
    c.rect("near_street", fx - 54, gy - 24, 108, 4.0, "#2E3236")
    for wh_x in (fx - 34, fx + 34):
        c.ellipse("near_street", wh_x, gy - 21, 5.2, 5.2, "#24262A")

    # Sidewalk fado tavern bistro tables & glowing iron wall lamps
    for bx_t in (78, 224, 738, 882):
        c.rect("near_street", bx_t - 11, gy - 16, 22, 2.4, "#FAF6EE")
        c.rect("near_street", bx_t - 1.2, gy - 14, 2.4, 14, "#2B2B30")
        c.rect("near_street", bx_t - 7.5, gy - 1.8, 15, 2.0, "#2B2B30")
        c.ellipse("lit_night", bx_t + 5, gy - 19, 1.5, 2.0, "#FFE69C")
        c.glow_halo(bx_t + 5, gy - 19, 8, "#FFE296", "#E89242", 0.28)
    for lx_l in (312, 648):
        c.rect("near_street", lx_l - 2.0, gy - 64, 4.0, 44, "#243038")
        c.ellipse("near_street", lx_l, gy - 69, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_l, gy - 69, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_l, gy - 69, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_l - 5, gy - 64), (lx_l + 5, gy - 64), (lx_l + 28, gy + 24), (lx_l - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Iconic smooth undulating Calçada Portuguesa mar largo cobblestone lane
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#EAE4D8", "#C8C0B2"))
    for wi_m in range(7):
        wy_m = gy + 6 + wi_m * 12.5
        amp = 3.2 + wi_m * 0.45
        d_wave = f"M0,{_r(wy_m)}"
        for seg in range(16):
            sx0 = seg * 60.0
            d_wave += f"Q{_r(sx0 + 15)},{_r(wy_m - amp)},{_r(sx0 + 30)},{_r(wy_m)}Q{_r(sx0 + 45)},{_r(wy_m + amp)},{_r(sx0 + 60)},{_r(wy_m)}"
        for seg in range(15, -1, -1):
            sx0 = seg * 60.0
            d_wave += f"Q{_r(sx0 + 45)},{_r(wy_m + amp + 4.4)},{_r(sx0 + 30)},{_r(wy_m + 4.4)}Q{_r(sx0 + 15)},{_r(wy_m - amp + 4.4)},{_r(sx0)},{_r(wy_m + 4.4)}"
        d_wave += "Z"
        c.path("ground_surface", d_wave, "#34363C", a=0.78)
    for i in range(900):
        fx_g = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy_g = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx_g, fy_g, 1.8, 1.2, "#FFFFFF" if i % 2 else "#22242A", a=0.22)


def build_bairro_alto() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "pt/lisbon/bairro_alto",
        "Bairro Alto",
        "Elevador da Bica · Azulejo Lanes · São João Bunting · Fado Taverns",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_vista(c)
    _draw_bairro_and_bica(c)
    return c.to_scene_dict()
