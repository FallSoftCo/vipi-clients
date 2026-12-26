"""#145 Portugal · Lisbon · Belém — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Torre de Belém & Padrão dos Descobrimentos (shard-04):
  - Luminous Atlantic golden-apricot & cobalt sunset sky, cirrus, cumulus & stars
  - Hero landmark: Iconic cream-limestone Manueline TORRE DE BELÉM fortress
    rising from shimmering Tagus water — bastion deck, carved Moorish domed
    corner bartizan watch-turrets, shield merlons, arched Venetian loggia &
    tall crenellated keep tower with warm glowing bastion lights!
  - Sculptural white-limestone PADRÃO DOS DESCOBRIMENTOS sail-prow monument
    rising on the right waterfront + distant Ponte 25 de Abril span
  - Graceful white Atlantic caravel sailboat gliding on the Tagus, lush date
    palms, cobalt-and-white Pastéis de Belém bakery awning & Calçada waves
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _palm_tree(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(layer, f"M{x - 3.6},{base_y}Q{x + lean * 0.4 - 2.4},{base_y - h * 0.55},{tx - 2.0},{ty}L{tx + 2.0},{ty}Q{x + lean * 0.4 + 2.4},{base_y - h * 0.55},{x + 3.6},{base_y}Z", "#6E523C")
    for fi in range(6):
        c.rect(layer, x + lean * (fi / 6.0) - 2.6, base_y - (fi + 1) * (h / 7.0), 5.2, 1.4, "#4A3424", a=0.55)
    for dx, dy, cx_off, cy_off, col in [
        (-28, 12, -16, -12, "#2D5A3E"), (-22, -12, -12, -20, "#447850"),
        (-4, -22, -2, -26, "#5C8E58"), (18, -16, 12, -22, "#447850"),
        (28, 8, 16, -12, "#2B563C"), (16, 20, 12, -2, "#1E422E"),
        (-16, 20, -10, -2, "#1E422E"),
    ]:
        c.path(layer, f"M{tx},{ty}Q{tx + cx_off},{ty + cy_off},{tx + dx},{ty + dy}Q{tx + cx_off * 0.6},{ty + cy_off * 0.3},{tx},{ty + 2.0}Z", col)


def _draw_sky_and_tagus(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1C3266", "#F8B27A", 0.0, 0.96))
    c.rect("sky_haze", 0, 48, PLACE_VB_W, 148, grad=lin_grad(0, 48, 0, 196, "#D47C6E", "#FFECB8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 280, 112, grad=rad_grad(480, 126, 280, "#FFF8E0", "#E88E58", 0.52, 0.0))
    c.cirrus_streak(180, 22, 188, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(736, 18, 186, 3.0, "#F6C2CE", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#6E5A88", "#D68A8E", "#FFE4B6", a=0.40, seed=67)
    c.cumulus_bank(678, 38, 166, 14, "#605080", "#C87E86", "#FCDAB0", a=0.40, seed=83)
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

    # Distant Almada south-bank ridge & faint soaring Ponte 25 de Abril bridge span
    c.path("far_horizon", "M0,188Q220,160,480,168Q740,154,960,174L960,188Z", "#7A7490", a=0.68)
    c.rect("far_horizon", 620, 152, 340, 2.2, "#B8443A", a=0.64)
    c.rect("far_horizon", 760, 114, 3.8, 56, "#A83A32", a=0.72)
    c.path("far_horizon", "M620,152Q690,140,762,115Q860,148,960,126L960,128Q860,150,762,117.5Q690,142,620,154Z", "#B8443A", a=0.48)

    # Wide shimmering Atlantic Tagus estuary
    c.rect("mid_water", 0, 178, PLACE_VB_W, 54, grad=lin_grad(0, 178, 0, 232, "#24607E", "#123446"))
    for gi in range(126):
        gx_w = 18 + ((gi * 53 + (gi // 7) * 19) % 924)
        gy_w = 182 + ((gi * 7) % 46)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#E4F2F6" if gi % 2 else "#FFE2A2", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFD47E", a=0.30)


def _draw_torre_de_belem_and_padrao(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO LANDMARK: Cream-limestone Manueline TORRE DE BELÉM rising from Tagus!
    tx = 412.0
    # Soft sunlit water reflection apron around fortress foundation
    c.ellipse("mid_water", tx, 200, 96, 8.0, "#F6E8CC", a=0.22)
    # Wide polygonal stone bastion bulwark emerging straight from water
    c.poly("mid_landmark", [(tx - 84, 202), (tx - 78, 158), (tx + 78, 158), (tx + 84, 202)], grad=lin_grad(tx - 84, 158, tx + 84, 158, "#F2E4C8", "#BEA884"))
    for bi in range(48):
        c.rect("mid_landmark", tx - 74 + ((bi * 29) % 144), 162 + ((bi * 11) % 34), 6.2, 2.0, "#FFF8EA" if bi % 2 else "#8E7A5C", a=0.34)
    # Carved limestone balustrade, Manueline rope-twist trim & twin waterfront stone bollards
    for rope_i in range(28):
        c.ellipse("mid_landmark", tx - 78 + rope_i * 5.8, 158, 2.8, 1.8, "#C6B08A" if rope_i % 2 else "#FAF2E0")
    for fi in range(60):
        c.rect("mid_landmark", tx - 32 + ((fi * 17) % 60), 68 + ((fi * 13) % 82), 5.2, 1.6, "#FFF8EA" if fi % 2 else "#887252", a=0.34)
    # Iconic Order-of-Christ crenellated shield merlons crowning bastion parapet!
    for mx_b in range(int(tx - 74), int(tx + 74), 14):
        c.rect("mid_landmark", mx_b, 150, 9.0, 9.0, "#FAF2E0", rx=2.0)
        c.rect("mid_landmark", mx_b + 3.8, 152, 1.4, 5.0, "#9E382E", a=0.72)
        c.rect("mid_landmark", mx_b + 2.0, 153.6, 5.0, 1.4, "#9E382E", a=0.72)
    # Flanking Moorish-Manueline melon-domed corner bartizan watch-turrets!
    for bx_t in (tx - 74, tx + 74):
        c.rect("mid_landmark", bx_t - 8.5, 134, 17, 28, "#EADCC0")
        c.path("mid_landmark", f"M{bx_t - 9.5},134Q{bx_t - 10},{122},{bx_t},{118}Q{bx_t + 10},{122},{bx_t + 9.5},134Z", "#DCCAA8")
        c.rect("mid_landmark", bx_t - 2.6, 138, 5.2, 8.0, "#2E343C")
        c.rect("lit_night", bx_t - 1.8, 138.8, 3.6, 6.4, "#FFE29C", a=0.84)
    # Tall square limestone keep tower rising behind bastion deck!
    c.rect("mid_landmark", tx - 36, 64, 72, 94, grad=lin_grad(tx - 36, 64, tx + 36, 64, "#F8ECDA", "#C4B08C"))
    for bi in range(44):
        c.rect("mid_landmark", tx - 32 + ((bi * 19) % 60), 70 + ((bi * 11) % 78), 5.6, 1.8, "#FFF8EA" if bi % 2 else "#8A7658", a=0.32)
    # Famous carved Venetian loggia arched gallery balcony across keep mid-level!
    c.rect("mid_landmark", tx - 40, 108, 80, 4.2, "#FAF6EE")
    for ax_l in range(int(tx - 32), int(tx + 32), 11):
        c.path("mid_landmark", f"M{ax_l},108L{ax_l},95Q{ax_l + 4.5},{90},{ax_l + 9},{95}L{ax_l + 9},108Z", "#2E2622")
        c.rect("lit_night", ax_l + 1.4, 95, 6.2, 12, "#FFE29C", a=0.80)
    # Tower crown shield merlons, upper corner bartizans & glowing lantern finial
    for mx_k in range(int(tx - 34), int(tx + 34), 11):
        c.rect("mid_landmark", mx_k, 56, 7.6, 8.5, "#FAF2E0", rx=1.8)
    for bx_k in (tx - 37, tx + 37):
        c.rect("mid_landmark", bx_k - 6.0, 48, 12, 18, "#E8D8BA")
        c.path("mid_landmark", f"M{bx_k - 7.0},48Q{bx_k},{36},{bx_k + 7.0},48Z", "#D8C6A2")
    # Glowing bastion warm lighthouse-like arched embrasure lamp!
    c.rect("mid_landmark", tx - 7, 170, 14, 14, "#2A2422", rx=2.2)
    c.rect("lit_night", tx - 5.2, 171.8, 10.4, 10.4, "#FFE6A4", a=0.90)
    c.glow_halo(tx, 177, 18, "#FFE6A2", "#E89242", 0.36)

    # Secondary monument: Sculptural white-limestone PADRÃO DOS DESCOBRIMENTOS prow!
    px_d = 668.0
    c.poly("mid_landmark", [(px_d - 28, 198), (px_d - 8, 92), (px_d + 16, 92), (px_d + 28, 198)], grad=lin_grad(px_d - 28, 92, px_d + 28, 198, "#FAF6EE", "#CEC4B4"))
    c.poly("mid_landmark", [(px_d + 16, 92), (px_d + 44, 118), (px_d + 18, 198)], "#E2D8C8")
    c.rect("mid_landmark", px_d - 2, 108, 4.0, 74, "#B8AE9E", a=0.58)
    c.rect("mid_landmark", px_d - 10, 134, 20, 3.6, "#B8AE9E", a=0.58)
    # Graceful white Atlantic sailboat gliding between Belém Tower & Padrão
    sb_x = 566.0
    c.poly("mid_water", [(sb_x - 16, 200), (sb_x + 18, 200), (sb_x + 12, 205), (sb_x - 12, 205)], "#FAF6EE")
    c.poly("mid_water", [(sb_x - 1, 199), (sb_x - 1, 174), (sb_x + 13, 199)], "#FFFBF2")
    c.poly("mid_water", [(sb_x - 3, 199), (sb_x - 3, 182), (sb_x - 12, 199)], "#F2ECE0")

    # Left Pastéis de Belém historic blue-and-white bakery awning + right date palms!
    bx_p, bw_p, btop = 8.0, 186.0, 96.0
    c.rect("mid_architecture", bx_p, btop, bw_p, gy - btop, grad=lin_grad(bx_p, btop, bx_p + bw_p, btop, "#F4EEE2", "#CFC4B4"))
    for az in range(int(bw_p // 10)):
        c.rect("mid_architecture", bx_p + 2 + az * 10, btop + 38, 8.2, 6.2, "#245494" if az % 2 == 0 else "#FAF6EE", a=0.80)
    for ti in range(int(bw_p // 12)):
        c.ellipse("mid_architecture", bx_p + 6 + ti * 12, btop - 4.0, 6.2, 3.6, "#B8563A" if ti % 2 else "#96402C")
    # Classic cobalt-and-white tiled side wall & wrought-iron balconies on Pastéis de Belém bakery
    for bi_a in range(36):
        c.rect("mid_architecture", bx_p + 6 + ((bi_a * 29) % 172), btop + 48 + ((bi_a * 11) % 36), 4.6, 4.6, "#245494" if bi_a % 2 else "#F4F0E8", a=0.32)
    for wx in (bx_p + 24, bx_p + 84, bx_p + 144):
        c.rect("mid_architecture", wx - 1.6, btop + 12, 23.2, 22.0, "#245494")
        c.rect("mid_architecture", wx, btop + 13.6, 20, 18.8, "#24303C")
        c.rect("lit_night", wx + 1.0, btop + 14.6, 18, 16.8, "#FFE29C", a=0.82)
        c.rect("mid_architecture", wx - 3.0, btop + 32.0, 26.0, 2.0, "#24282E")
        for pk in range(5):
            c.rect("mid_architecture", wx - 2.0 + pk * 5.8, btop + 27.0, 1.1, 5.2, "#24282E")
    c.scalloped_awning("mid_architecture", bx_p + 4, gy - 62, bw_p - 8, 13, 9, "#1E4B88", "#FAF6EE", "#1E1416")
    c.rect("mid_architecture", bx_p + 10, gy - 49, bw_p - 20, 49, "#2C2420")
    c.rect("lit_night", bx_p + 16, gy - 42, bw_p - 32, 32, "#FFD888", a=0.84)

    # Right pastel-ochre waterfront kiosk pavilion + classic terracotta amphora planters
    c.rect("mid_architecture", 886, gy - 54, 62, 54, grad=lin_grad(886, gy - 54, 948, gy - 54, "#E6BE68", "#B48E42"))
    c.poly("mid_architecture", [(880, gy - 54), (917, gy - 72), (954, gy - 54)], "#1E4B68")
    c.rect("mid_architecture", 896, gy - 40, 42, 26, "#2C2420")
    c.rect("lit_night", 898, gy - 38, 38, 22, "#FFE29C", a=0.82)
    for ptx in (254, 342, 622, 708, 822):
        c.rect("near_street", ptx - 6.0, gy - 14, 12, 14, "#B85C3A", rx=2.0)
        c.rect("near_street", ptx - 7.2, gy - 16.5, 14.4, 3.0, "#CE704A", rx=1.0)
        c.ellipse("near_street", ptx - 2.2, gy - 20, 4.8, 4.0, "#3E6242")
        c.ellipse("near_street", ptx + 2.4, gy - 22, 4.4, 4.4, "#5C8454")
    # Lush Atlantic date palms framing waterfront promenade
    _palm_tree(c, "near_street", 232, gy - 8, 108, -14)
    _palm_tree(c, "near_street", 784, gy - 8, 114, 16)
    _palm_tree(c, "near_street", 862, gy - 8, 96, -10)
    # Waterfront limestone balustrade with balusters & Lisbon globe lamps
    c.rect("near_street", 202, gy - 22, 558, 22, "#DCD4C4")
    for bl in range(44):
        c.rect("near_street", 208 + bl * 12.6, gy - 20, 7.6, 17, "#C8BEB0", a=0.52)
    c.rect("near_street", 200, gy - 25, 562, 3.6, "#FAF6EE")
    for lx_l in (296, 544, 734):
        c.rect("near_street", lx_l - 2.0, gy - 66, 4.0, 44, "#243038")
        c.ellipse("near_street", lx_l, gy - 71, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_l, gy - 71, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_l, gy - 71, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_l - 5, gy - 66), (lx_l + 5, gy - 66), (lx_l + 28, gy + 24), (lx_l - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Smooth undulating Calçada Portuguesa mar largo wave mosaic promenade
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
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.8, 1.2, "#FFFFFF" if i % 2 else "#22242A", a=0.22)


def build_belem() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "pt/lisbon/belem",
        "Belém",
        "Torre de Belém · Padrão dos Descobrimentos · Pastéis · Calçada",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_tagus(c)
    _draw_torre_de_belem_and_padrao(c)
    return c.to_scene_dict()
