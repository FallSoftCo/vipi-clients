"""#005 Marrakech · Medina · Jemaa el-Fnaa, Morocco — v6.2 Master-Craft Lineless Gouache Scene.

Museum-grade Arabian Nights x Monument Valley x Studio Ghibli desert editorial craft
matching #001 Williamsburg, #002 Midtown, #003 Park Slope & #004 Lauterbrunnen:
  - Saharan apricot-rose sunset shafts, atmospheric dust mist veil, cumulus banks, cirrus
    wisps, soaring swifts & iconic Marrakech white rooftop storks (w/ chimney nest!)
  - Faceted snow-capped High Atlas range (Toubkal massif) w/ deep purple couloirs &
    2-plane ochre desert dunes
  - Monumental Koutoubia Minaret: sunlit/shaded rose-sandstone masonry, sebka diamond
    relief arches, turquoise zellige diamond crown frieze, merlons, fluted ivory cupola,
    3-orb gilded jamour finial & warm Blue-Hour architectural uplights
  - Lived-in Marrakech Medina souks: stepped terracotta tadelakt walls, ribbed ivory &
    turquoise riad domes, cedar rooftop pergolas w/ festoon lights & cascading magenta
    bougainvillea, razor-sharp mashrabiya lattice windows, unobstructed scalloped keyhole
    arches w/ pierced-brass star lanterns, Berber kilim rugs w/ fringe (shifted clear of
    arches!), conical saffron/paprika/turmeric/sumac spice pyramids, cobalt/emerald Fez
    tagines, carved cedar mint-tea table w/ brass berrad teapot & leather poufs, and a
    fresh-pressed orange-juice wooden cart!
  - Central zellige mosaic oasis pool w/ marble fountain jet & concentric ripples, broken
    Koutoubia reflection, drifting orange-blossom petals, feathered date palms w/ warm
    under-frond bounce glow, hand-laid rose-sandstone courtyard flagstones & bokeh pools
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _date_palm(c: PlaceSceneCanvas, layer: str, bx: float, by: float, h: float, lean: float = 16.0) -> None:
    """Arching feathered date palm w/ scaly trunk, shadow, date clusters, fronds & bounce glow."""
    tx = bx + lean
    ty = by - h
    c.poly("ground_surface", [(bx - 3, by + 2), (bx + 3, by + 2), (bx + lean + 48, by + 18), (bx + lean + 42, by + 18)], "#7E4832", a=0.16)
    c.ellipse("ground_surface", bx + lean + 46, by + 18, 22, 5.5, "#7E4832", a=0.14)
    for i in range(10):
        t0, t1 = i / 10.0, (i + 1) / 10.0
        mt0, mt1 = 1.0 - t0, 1.0 - t1
        cx_q, cy_q = bx - lean * 0.45, by - h * 0.55
        x0 = mt0 * mt0 * bx + 2 * mt0 * t0 * cx_q + t0 * t0 * tx
        y0 = mt0 * mt0 * by + 2 * mt0 * t0 * cy_q + t0 * t0 * ty
        x1 = mt1 * mt1 * bx + 2 * mt1 * t1 * cx_q + t1 * t1 * tx
        y1 = mt1 * mt1 * by + 2 * mt1 * t1 * cy_q + t1 * t1 * ty
        w = 7.6 - t0 * 3.1
        c.beam(layer, x0, y0, x1, y1, w, "#6C4832" if i % 2 == 0 else "#8C6044")
        c.beam(layer, x0 - w * 0.22, y0, x1 - w * 0.22, y1, w * 0.28, "#AC7A56", a=0.45)
    c.ellipse(layer, tx - 3.2, ty + 6.5, 3.2, 4.2, "#C97E2E")
    c.ellipse(layer, tx + 3.2, ty + 6.0, 2.9, 3.8, "#B46A24")
    fronds = [
        (-42, 10, -22, -12, "#284B30"), (42, 12, 22, -10, "#284B30"),
        (-40, -6, -20, -22, "#35623D"), (40, -5, 20, -22, "#35623D"),
        (-34, 22, -16, 0, "#3D6C44"), (34, 20, 16, -2, "#3D6C44"),
        (-28, -22, -12, -29, "#548850"), (28, -21, 12, -28, "#5C9254"),
        (-14, -30, -5, -35, "#74A862"), (15, -28, 6, -33, "#6CA05A"),
        (0, -34, 0, -22, "#86B86C"),
    ]
    for ex, ey, mx, my, col in fronds:
        c.path(layer, f"M{_r(tx)},{_r(ty)}Q{_r(tx + mx)},{_r(ty + my)},{_r(tx + ex)},{_r(ty + ey)}Q{_r(tx + mx * 0.88)},{_r(ty + my + 8.5)},{_r(tx)},{_r(ty)}Z", fill=col)
    # Warm Blue-Hour lantern bounce glow kissing underside of palm fronds!
    c.ellipse("lit_night", tx, ty + 14, 34, 14, grad=rad_grad(tx, ty + 14, 34, "#FFD888", "#E88A38", 0.30, 0.0))


def _keyhole_arch(c: PlaceSceneCanvas, layer: str, cx: float, base_y: float, r: float, h: float, fill: str | dict[str, Any], a: float = 1.0) -> None:
    neck_y = base_y - h * 0.56
    d = (
        f"M{_r(cx - r * 0.72)},{_r(base_y)}L{_r(cx - r * 0.72)},{_r(neck_y)}"
        f"Q{_r(cx - r * 1.15)},{_r(neck_y - r * 0.6)},{_r(cx)},{_r(base_y - h)}"
        f"Q{_r(cx + r * 1.15)},{_r(neck_y - r * 0.6)},{_r(cx + r * 0.72)},{_r(neck_y)}"
        f"L{_r(cx + r * 0.72)},{_r(base_y)}Z"
    )
    if isinstance(fill, dict):
        c.path(layer, d, grad=fill, a=a)
    else:
        c.path(layer, d, fill=fill, a=a)


def _bougainvillea_cascade(c: PlaceSceneCanvas, layer: str, x: float, y: float, w: float, drop: float, seed: int) -> None:
    for i in range(6):
        fx = x + (i / 5.0) * w
        fy = y + ((i * 11 + seed * 7) % max(6, int(drop)))
        c.ellipse(layer, fx, fy, 6.2, 4.4, "#2F5838" if i % 2 == 0 else "#427046", a=0.92)
    for i in range(9):
        fx = x - 2 + ((i * 13 + seed * 5) % max(6, int(w + 4)))
        fy = y - 1 + ((i * 9 + seed * 3) % max(6, int(drop - 1)))
        col = ["#C83E68", "#DE5682", "#A82C54", "#EC7096"][(i + seed) % 4]
        c.ellipse(layer, fx, fy, 3.2 + (i % 2) * 1.0, 2.5, col, a=0.94)


def _brass_lantern(c: PlaceSceneCanvas, cx: float, cy: float, s: float = 1.0) -> None:
    c.rect("near_street", cx - 0.5, cy - 17 * s, 1.0, 13 * s, "#4A3226")
    c.poly("near_street", [(cx - 3.6 * s, cy - 2 * s), (cx, cy - 6.2 * s), (cx + 3.6 * s, cy - 2 * s)], "#B8843E")
    c.rect("near_street", cx - 3.6 * s, cy - 2 * s, 7.2 * s, 7.2 * s, "#C99646", rx=1.1 * s)
    c.poly("near_street", [(cx - 3.1 * s, cy + 5.2 * s), (cx, cy + 9.2 * s), (cx + 3.1 * s, cy + 5.2 * s)], "#9C6E32")
    c.rect("near_street", cx - 0.45, cy - 2 * s, 0.9, 7.2 * s, "#7A5226", a=0.65)
    c.glow_halo(cx, cy + 1.8 * s, 18 * s, "#FFE090", "#E88234", 0.70)
    c.rect("lit_night", cx - 0.45, cy - 16 * s, 0.9, 10.5 * s, "#3A2218", a=0.88)
    c.poly("lit_night", [(cx - 3.6 * s, cy - 2 * s), (cx, cy - 6.2 * s), (cx + 3.6 * s, cy - 2 * s)], "#6E4424", a=0.92)
    c.rect("lit_night", cx - 3.6 * s, cy - 2 * s, 7.2 * s, 7.2 * s, "#8A5A2C", rx=1.1 * s, a=0.92)
    c.rect("lit_night", cx - 2.3 * s, cy - 0.8 * s, 4.6 * s, 5.0 * s, "#FFEFA8", rx=0.7 * s, a=0.98)
    c.rect("lit_night", cx - 0.4, cy - 0.8 * s, 0.8, 5.0 * s, "#6E4424", a=0.78)
    c.poly("lit_night", [(cx - 3.1 * s, cy + 5.2 * s), (cx, cy + 9.2 * s), (cx + 3.1 * s, cy + 5.2 * s)], "#6E4424", a=0.92)


def _draw_sky_and_atlas(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 72, PLACE_VB_W, 160, grad=lin_grad(0, 72, 0, 224, "#F8A274", "#FEE2B2", 0.0, 0.60))
    c.ellipse("sky_haze", 476, 152, 344, 104, grad=rad_grad(476, 152, 344, "#FFF0C6", "#E88A66", 0.48, 0.0))
    # Warm Saharan sunset shafts fanning across the High Atlas & Koutoubia Minaret
    c.poly("sky_haze", [(346, 0), (508, 0), (566, 232), (400, 232)], grad=lin_grad(428, 0, 480, 232, "#FFE6B4", "#FFE6B4", 0.14, 0.0))
    c.poly("sky_haze", [(556, 0), (674, 0), (748, 232), (618, 232)], grad=lin_grad(616, 0, 680, 232, "#FFDCA4", "#FFDCA4", 0.09, 0.0))
    c.cirrus_streak(188, 28, 174, 4.6, "#FFE2BA", 0.30)
    c.cirrus_streak(614, 24, 184, 4.4, "#FCD8B0", 0.26)
    c.cirrus_streak(410, 42, 118, 3.2, "#FFEBD0", 0.22)
    c.cumulus_bank(172, 62, 224, 30, "#C294A8", "#DE9E98", "#FDE0AE", a=0.48, seed=3)
    c.cumulus_bank(748, 56, 238, 30, "#BC90A6", "#D89A96", "#FCDAA8", a=0.46, seed=8)
    # Soaring desert swifts & graceful white Marrakech storks
    for gx, gy_b, gs in [(384, 62, 0.85), (402, 54, 0.70), (596, 56, 0.78), (618, 66, 0.65), (272, 46, 0.88), (712, 44, 0.82)]:
        c.path("sky_haze", f"M{gx - 7 * gs},{gy_b}Q{gx - 3.5 * gs},{gy_b - 3.5 * gs},{gx},{gy_b - 0.5 * gs}Q{gx + 3.5 * gs},{gy_b - 3.5 * gs},{gx + 7 * gs},{gy_b}Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.1 * gs}Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 7 * gs},{gy_b}Z", fill="#563C44", a=0.52)

    # High Atlas Mountains (Toubkal massif) w/ faceted leeward couloirs & rose-gold snow ridges
    c.poly("far_horizon", [(0, gy), (56, 108), (132, 134), (222, 92), (318, 128), (392, 102), (484, 136), (576, 98), (664, 126), (762, 88), (854, 122), (924, 104), (964, 120), (964, gy)], grad=lin_grad(0, 88, 0, gy, "#C68C84", "#86545C"))
    for px, py, w in [(222, 92, 48), (392, 102, 40), (576, 98, 46), (762, 88, 56), (924, 104, 38)]:
        c.poly("far_horizon", [(px, py), (px + w * 0.9, py + 34), (px + w * 0.35, py + 42), (px + 2, py + 18)], "#7E4B56", a=0.44)
        c.poly("far_horizon", [(px - w * 0.44, py + 16), (px, py), (px + w * 0.36, py + 14), (px + 8, py + 10), (px - 6, py + 14)], "#F8EBE2", a=0.80)
        c.poly("far_horizon", [(px, py), (px + w * 0.36, py + 14), (px + 6, py + 11)], "#DFC8C8", a=0.56)
    # Soft atmospheric golden desert dust veil separating peaks from dunes
    c.rect("far_horizon", 0, 146, PLACE_VB_W, 46, grad=lin_grad(0, 146, 0, 192, "#F6C89E", "#F6C89E", 0.0, 0.24))

    # Faceted 2-plane desert sand dunes behind Koutoubia & palms
    c.path("far_horizon", f"M0,{gy}Q180,142,402,182Q624,136,960,174L960,{gy}Z", fill="#DC9462")
    c.path("far_horizon", f"M402,182Q624,136,960,174L960,{gy}L402,{gy}Z", fill="#AA644A", a=0.58)
    c.path("far_horizon", f"M0,{gy}Q268,162,542,196Q768,162,960,192L960,{gy}Z", fill="#E8A470", a=0.82)
    c.path("far_horizon", f"M0,{gy}Q268,162,542,196L542,{gy}L0,{gy}Z", fill="#F2B480", a=0.36)


def _draw_koutoubia_and_medina(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR LANDMARK: MONUMENTAL KOUTOUBIA MINARET (x=478) =====
    mx = 478.0
    c.rect("mid_landmark", mx - 28, gy - 8, 56, 8, "#A67658", rx=0.8)
    c.rect("mid_landmark", mx - 24, gy - 166, 48, 160, grad=lin_grad(mx - 24, gy - 166, mx + 24, gy, "#DC865C", "#984E38"))
    c.rect("mid_landmark", mx - 24, gy - 166, 5.5, 160, "#F6BA8E", a=0.48)
    c.rect("mid_landmark", mx + 17.5, gy - 166, 6.5, 160, "#6A342A", a=0.38)
    c.poly("lit_night", [(mx - 22, gy), (mx - 6, gy), (mx - 12, gy - 96), (mx - 26, gy - 96)], grad=lin_grad(mx - 16, gy, mx - 16, gy - 96, "#FFDC8C", "#E88234", 0.40, 0.0))
    c.poly("lit_night", [(mx + 6, gy), (mx + 22, gy), (mx + 26, gy - 96), (mx + 12, gy - 96)], grad=lin_grad(mx + 16, gy, mx + 16, gy - 96, "#FFDC8C", "#E88234", 0.36, 0.0))
    # Weathered rose-terracotta tadelakt masonry courses
    for r_i in range(18):
        by = gy - 154 + r_i * 8.4
        for k_i in range(3):
            c.rect("mid_landmark", mx - 21 + ((r_i * 19 + k_i * 17) % 28), by, 10, 2.6, "#EE9F76" if (r_i + k_i) % 2 == 0 else "#864230", a=0.36, rx=0.4)
    # Iconic Marrakech mudbrick/tadelakt projecting cedar scaffold putlogs!
    for py_l in (gy - 134, gy - 104, gy - 72, gy - 42):
        for px_l in (-25.5, 23.0):
            c.rect("mid_landmark", mx + px_l, py_l, 2.8, 1.8, "#5A3628")
    # Recessed sebka diamond blind-arch alfiz panels
    for r_i, wy in enumerate([gy - 146, gy - 116, gy - 86]):
        c.rect("mid_landmark", mx - 15.5, wy - 1.5, 13, 21, "#A85840", rx=0.6)
        c.rect("mid_landmark", mx + 2.5, wy - 1.5, 13, 21, "#9E503A", rx=0.6)
        _keyhole_arch(c, "mid_landmark", mx - 9, wy + 18, 4.8, 16, "#562C28")
        _keyhole_arch(c, "mid_landmark", mx + 9, wy + 18, 4.8, 16, "#562C28")
        if r_i == 0:
            _keyhole_arch(c, "lit_night", mx - 9, wy + 17, 3.6, 13, rad_grad(mx - 9, wy + 11, 8, "#FFF4C4", "#F4A442", 0.96, 0.88))
            _keyhole_arch(c, "lit_night", mx + 9, wy + 17, 3.6, 13, rad_grad(mx + 9, wy + 11, 8, "#FFF4C4", "#F4A442", 0.96, 0.88))
        # Subtle sebka diamond motif relief above arches
        for sx in (mx - 9, mx + 9):
            c.poly("mid_landmark", [(sx, wy - 6), (sx + 2.5, wy - 3.5), (sx, wy - 1), (sx - 2.5, wy - 3.5)], "#F2B892", a=0.38)
            c.poly("mid_landmark", [(sx, wy - 10), (sx + 1.8, wy - 8), (sx, wy - 6), (sx - 1.8, wy - 8)], "#F2B892", a=0.28)
    # Turquoise zellige diamond mosaic crown frieze + cast shadow
    c.rect("mid_landmark", mx - 24, gy - 156, 48, 3.0, "#6E342A", a=0.38)
    c.rect("mid_landmark", mx - 24, gy - 162, 48, 6.2, "#358A8E")
    c.rect("mid_landmark", mx - 24, gy - 162, 4.5, 6.2, "#5EB6BA", a=0.68)
    for tx in range(int(mx - 22), int(mx + 22), 6):
        c.poly("mid_landmark", [(tx + 2, gy - 161.2), (tx + 4.4, gy - 159), (tx + 2, gy - 156.8), (tx - 0.4, gy - 159)], "#F6E8D2", a=0.78)
    for crx in range(int(mx - 24), int(mx + 24), 8):
        c.poly("mid_landmark", [(crx, gy - 166), (crx + 3.5, gy - 172.5), (crx + 7, gy - 166)], "#C8724C")
    # Lantern turret, fluted ivory cupola & 3-orb gilded jamour finial
    c.rect("mid_landmark", mx - 12, gy - 168, 24, 2.5, "#6E342A", a=0.34)
    c.rect("mid_landmark", mx - 12, gy - 190, 24, 24, grad=lin_grad(mx - 12, gy - 190, mx + 12, gy - 166, "#E6A678", "#A66044"))
    c.rect("mid_landmark", mx - 12, gy - 188, 24, 3.2, "#358A8E", a=0.86)
    _keyhole_arch(c, "mid_landmark", mx, gy - 172, 4.2, 12, "#462A26")
    _keyhole_arch(c, "lit_night", mx, gy - 173, 3.0, 9.5, rad_grad(mx, gy - 177, 6, "#FFF6CC", "#F6AA48", 0.96, 0.88))
    c.ellipse("mid_landmark", mx, gy - 192, 10.5, 9.5, grad=lin_grad(mx - 10, gy - 200, mx + 10, gy - 184, "#FAF0DC", "#D4B692"))
    for rib in (-4.5, 0.0, 4.5):
        c.rect("mid_landmark", mx + rib - 0.5, gy - 200, 1.0, 14, "#C2A686", a=0.42)
    c.rect("mid_landmark", mx - 0.8, gy - 216, 1.6, 18, "#DFB452")
    for oy, r in [(-203, 3.8), (-209, 2.8), (-214, 2.0)]:
        c.ellipse("mid_landmark", mx, gy + oy, r, r, "#F8CA5C")
    c.glow_halo(mx, gy - 182, 34, "#FFE49E", "#E88238", 0.56)
    c.glow_halo(mx, gy - 208, 18, "#FFE69C", "#E89238", 0.62)

    # Background ribbed riad domes & cedar rooftop pergolas w/ Edison string lights!
    c.ellipse("mid_architecture", 206, gy - 94, 22, 18, grad=lin_grad(184, gy - 112, 228, gy - 76, "#F4DCC4", "#B87A62"))
    for rdx in (-8, 0, 8):
        c.rect("mid_architecture", 206 + rdx - 0.6, gy - 111, 1.2, 22, "#A87460", a=0.32)
    c.rect("mid_architecture", 205.2, gy - 119, 1.6, 9, "#DFB452")
    c.ellipse("mid_architecture", 206, gy - 116, 2.4, 2.4, "#F4C254")
    c.ellipse("mid_architecture", 752, gy - 96, 19, 15, grad=lin_grad(733, gy - 111, 771, gy - 81, "#3D8E92", "#245860"))
    c.rect("mid_architecture", 751.2, gy - 116, 1.6, 7, "#DFB452")
    for px_p, py_p in [(106, gy - 134), (696, gy - 136)]:
        c.rect("near_street", px_p, py_p, 3.0, 16, "#644230")
        c.rect("near_street", px_p + 52, py_p, 3.0, 16, "#644230")
        c.rect("near_street", px_p - 4, py_p - 2, 63, 3.2, "#7C543A")
        c.cable_quad("near_street", px_p + 2, py_p + 2, px_p + 27, py_p + 8, px_p + 53, py_p + 2, 0.7, "#3E2A22", steps=10)
        for bi in range(4):
            bx_l = px_p + 10 + bi * 11.5
            by_l = py_p + 5.2 + (0.8 if bi in (1, 2) else -0.6)
            c.ellipse("lit_night", bx_l, by_l, 1.8, 1.8, "#FFF2C0", a=0.95)
            c.glow_halo(bx_l, by_l, 7.5, "#FFE090", "#E88234", 0.42)
    # Iconic Marrakech white stork standing beside its twig nest on left riad parapet!
    c.ellipse("near_street", 112, gy - 125.5, 9.5, 3.2, "#6E4A32")
    c.ellipse("near_street", 112, gy - 126.5, 7.8, 1.8, "#8E6444")
    c.rect("near_street", 110.5, gy - 134, 1.1, 7.0, "#D46444")
    c.rect("near_street", 113.0, gy - 134, 1.1, 7.0, "#D46444")
    c.ellipse("near_street", 112.2, gy - 136.5, 4.6, 2.8, "#F8F4EC")
    c.ellipse("near_street", 115.0, gy - 136.0, 2.0, 1.6, "#2E2A34")
    c.rect("near_street", 107.6, gy - 142.5, 1.8, 6.2, "#F8F4EC")
    c.ellipse("near_street", 108.0, gy - 143.2, 1.8, 1.4, "#F8F4EC")
    c.poly("near_street", [(106.5, gy - 143.5), (103.0, gy - 142.8), (106.5, gy - 142.0)], "#D46444")

    # Left & Right Medina souk arcades & flat terracotta rooftops (compact layers <= 960!)
    medina_left = [(-4, 96, 98, "#C87654"), (90, 86, 118, "#DC9268"), (174, 92, 86, "#B66448"), (264, 88, 104, "#D0845C")]
    medina_right = [(596, 94, 102, "#D4845C"), (688, 86, 120, "#C07050"), (772, 96, 90, "#DE966C"), (866, 98, 108, "#BE6E4E")]
    for idx, (mx_b, mw, mh, col) in enumerate(medina_left + medina_right):
        sh = mix(col, "#5C2E2E", 0.34)
        c.rect("mid_architecture", mx_b, gy - mh, mw, mh, grad=lin_grad(mx_b, gy - mh, mx_b + mw, gy, col, sh))
        c.rect("mid_architecture", mx_b, gy - mh, 3.0, mh, mix(col, "#FFE6CC", 0.32), a=0.52)
        for r_i in range(11):
            by = gy - mh + 10 + r_i * 8.6
            for k_i in range(4):
                ax_b = mx_b + 4 + ((r_i * 23 + k_i * 19 + idx * 11) % max(10, int(mw - 20)))
                c.rect("mid_architecture", ax_b, by, 11.0, 2.8, mix(col, "#FFE6CC", 0.18) if (r_i + k_i) % 2 == 0 else mix(col, "#5E2E2A", 0.18), a=0.32, rx=0.5)
        c.rect("mid_architecture", mx_b, gy - mh + 1, mw, 3.0, "#5E2E26", a=0.28)
        c.rect("mid_architecture", mx_b - 1, gy - mh - 4, mw + 2, 5.0, mix(col, "#FFF0DE", 0.22))
        for cx_m in range(int(mx_b + 2), int(mx_b + mw - 4), 14):
            c.rect("mid_architecture", cx_m, gy - mh - 8, 6.0, 4.5, mix(col, "#FFF0DE", 0.16))
        if idx in (1, 4, 6):
            c.rect("near_street", mx_b + mw * 0.72, gy - mh - 11, 7.5, 7.0, "#B85C3E", rx=1.0)
            c.ellipse("near_street", mx_b + mw * 0.72 + 3.8, gy - mh - 13, 5.2, 3.6, "#4E7848")
        if idx == 0:
            _bougainvillea_cascade(c, "near_street", mx_b + 54, gy - mh - 2, 30, 22, 1)
        elif idx == 5:
            _bougainvillea_cascade(c, "near_street", mx_b + 12, gy - mh - 2, 28, 20, 4)
        elif idx == 3:
            _bougainvillea_cascade(c, "near_street", mx_b + 48, gy - mh - 2, 26, 18, 7)
        elif idx == 7:
            _bougainvillea_cascade(c, "near_street", mx_b + 20, gy - mh - 2, 28, 20, 11)
        # Subtle turquoise/cobalt/ochre zellige ceramic waist-band beneath mashrabiya windows
        c.rect("mid_architecture", mx_b + 1, gy - mh + 48, mw - 2, 3.4, "#2F7A7E", a=0.62)
        for zx in range(int(mx_b + 4), int(mx_b + mw - 6), 8):
            c.poly("mid_architecture", [(zx + 2.2, gy - mh + 48.3), (zx + 4.2, gy - mh + 49.7), (zx + 2.2, gy - mh + 51.1), (zx + 0.2, gy - mh + 49.7)], "#F4E6CE", a=0.68)
        # Projecting cedar eaves corbel brackets along top parapet
        for cbx in range(int(mx_b + 6), int(mx_b + mw - 4), 12):
            c.rect("mid_architecture", cbx, gy - mh - 0.5, 2.2, 3.0, "#6E422E", a=0.72)
        # Carved cedar mashrabiya lattice window w/ flanking shutters preserved crisply at Blue Hour
        wx, wy = mx_b + mw * 0.30, gy - mh + 22
        c.rect("mid_architecture", wx - 5.2, wy - 1, 3.0, 20, "#2E6A6E", rx=0.6)
        c.rect("mid_architecture", wx + 22.2, wy - 1, 3.0, 20, "#2E6A6E", rx=0.6)
        c.rect("mid_architecture", wx - 2, wy - 2, 24, 22, "#5E3C2C", rx=1.2)
        c.rect("lit_night", wx + 1, wy + 1, 18, 16, grad=rad_grad(wx + 10, wy + 9, 13, "#FFF0B4", "#E6983C", 0.94, 0.80), rx=0.6)
        for lx in range(int(wx + 4), int(wx + 19), 4):
            c.rect("mid_architecture", lx, wy + 1, 1.0, 16, "#4A2E22")
            c.rect("lit_night", lx, wy + 1, 1.1, 16, "#4A2E22", a=0.88)
        for ly in range(int(wy + 4), int(wy + 17), 4):
            c.rect("mid_architecture", wx + 1, ly, 18, 1.0, "#4A2E22")
            c.rect("lit_night", wx + 1, ly, 18, 1.1, "#4A2E22", a=0.88)
        # Open scalloped keyhole souk arch w/ radial warm interior & pottery counter
        acx = mx_b + mw * 0.5
        _keyhole_arch(c, "mid_architecture", acx, gy, 22, 46, "#3C2428")
        glow_core = "#FFEBAC" if idx % 2 == 0 else "#FFE09A"
        glow_edge = "#D87A34" if idx % 2 == 0 else "#C8682C"
        _keyhole_arch(c, "lit_night", acx, gy - 1, 16, 38, rad_grad(acx, gy - 20, 26, glow_core, glow_edge, 0.96, 0.72))
        c.rect("lit_night", acx - 10, gy - 12, 20, 2.2, "#5C3222", a=0.68)
        c.ellipse("lit_night", acx - 5, gy - 15.5, 2.6, 3.6, "#7A3E24", a=0.68)
        c.ellipse("lit_night", acx + 5, gy - 15.0, 2.4, 3.0, "#6E3820", a=0.68)
        if idx in (1, 3, 4, 6):
            acol = "#C44E3E" if idx % 2 == 0 else "#3A6E8C"
            c.scalloped_awning("near_street", acx - 26, gy - 48, 52, 7.5, 5, acol, "#F6E8CE")
        # Berber kilim rugs placed cleanly clear on pier wall (zero keyhole arch overlap!)
        if idx in (0, 2, 5, 7):
            for ri, rcol in enumerate(["#C8463E", "#386B8E", "#DEA83C"]):
                rx_r = mx_b + 2 + ri * 7.6
                c.rect("near_street", rx_r, gy - 36, 6.8, 22, rcol, rx=0.6)
                c.poly("near_street", [(rx_r + 3.4, gy - 30), (rx_r + 5.6, gy - 25), (rx_r + 3.4, gy - 20), (rx_r + 1.2, gy - 25)], "#F6E8D0", a=0.78)
                for fr in range(2):
                    c.rect("near_street", rx_r + 1.2 + fr * 3.0, gy - 14, 1.2, 3.0, "#F6E8CE", a=0.82)


def _draw_oasis_pool_and_plaza(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Warm sun-baked terracotta courtyard w/ subtle hand-laid rose-sandstone flagstones
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#DFAA76", "#A46A48"))
    c.rect("ground_surface", 0, gy, 354, 7.5, grad=lin_grad(0, gy, 0, gy + 7.5, "#643424", "#844834", 0.30, 0.0))
    c.rect("ground_surface", 596, gy, 364, 7.5, grad=lin_grad(0, gy, 0, gy + 7.5, "#643424", "#844834", 0.30, 0.0))
    for dy, col, al in [(10, "#F0C28E", 0.36), (30, "#9E6042", 0.22), (56, "#EBB884", 0.24)]:
        c.path("ground_surface", f"M0,{gy + dy}Q260,{gy + dy - 5},510,{gy + dy + 4}Q760,{gy + dy + 10},960,{gy + dy - 3}L960,{gy + dy + 14}L0,{gy + dy + 14}Z", fill=col, a=al)
    # Subtle rose-sandstone border plinth edge grounding the bottom frame (y=302..320)
    c.rect("ground_surface", 0, 300, PLACE_VB_W, 20, grad=lin_grad(0, 300, 0, 320, "#7C4A34", "#563226"))
    c.rect("ground_surface", 0, 298.5, PLACE_VB_W, 2.8, "#D49B6E", a=0.68)
    for gx_c in range(0, 960, 26):
        c.rect("ground_surface", gx_c + 1, 303, 23, 14, "#925A40" if (gx_c // 26) % 2 == 0 else "#6E402E", a=0.45, rx=1.6)
    # Perspectival rose-sandstone plaza flagstones flanking pool (zero uniform brick grid!)
    for r_i, (dy, sh, avg_w, al) in enumerate([(14, 12, 56, 0.16), (32, 16, 74, 0.18), (54, 18, 92, 0.16), (74, 14, 108, 0.14)]):
        sx = -12.0 + (r_i * 29) % 44
        k = 0
        while sx < PLACE_VB_W + 10:
            sw = avg_w + ((k * 17 + r_i * 23) % 24) - 10
            if not (316 < sx < 632 and dy < 60):
                tone = "#F4CFA0" if (k + r_i) % 3 == 0 else ("#9E6244" if (k + r_i) % 3 == 1 else "#D8A070")
                c.poly("ground_surface", [(sx + 2, gy + dy), (sx + sw, gy + dy + 1), (sx + sw + 5, gy + dy + sh), (sx - 2, gy + dy + sh)], fill=tone, a=al)
            sx += sw + 6.0
            k += 1

    # ===== CENTRAL ZELLIGE MOSAIC OASIS POOL (x=312..648) w/ marble fountain jet! =====
    pcx, pcy, prx, pry = 480.0, gy + 36.0, 156.0, 26.0
    c.ellipse("ground_surface", pcx, pcy + 2.2, prx + 12.5, pry + 6.8, "#8A5E42", a=0.48)
    c.ellipse("ground_surface", pcx, pcy, prx + 10.5, pry + 5.6, "#EAD2B0")
    for ang_i in range(36):
        ang = (ang_i / 36.0) * math.tau
        tx = pcx + math.cos(ang) * (prx + 5.8)
        ty = pcy + math.sin(ang) * (pry + 2.9)
        c.poly("ground_surface", [(tx, ty - 1.6), (tx + 3.0, ty), (tx, ty + 1.6), (tx - 3.0, ty)], "#2F8690" if ang_i % 2 == 0 else "#C45E42", a=0.80)
    c.ellipse("mid_water", pcx, pcy, prx, pry, grad=lin_grad(pcx, pcy - pry, pcx, pcy + pry, "#56B2B8", "#2B7886"))
    c.ellipse("ground_surface", pcx, pcy, prx, pry, grad=lin_grad(pcx, pcy - pry, pcx, pcy + pry, "#56B2B8", "#256C7A"))
    c.path("ground_surface", f"M{_r(pcx - prx + 2)},{_r(pcy)}A{_r(prx - 2)},{_r(pry - 1)},0,0,1,{_r(pcx + prx - 2)},{_r(pcy)}A{_r(prx - 4)},{_r(pry - 4)},0,0,0,{_r(pcx - prx + 2)},{_r(pcy)}Z", fill="#1B4D59", a=0.38)
    # Inverted shimmering reflection of Koutoubia Minaret
    c.rect("ground_surface", pcx - 16, pcy - 20, 32, 22, "#D8865E", a=0.28)
    c.rect("ground_surface", pcx - 15, pcy + 2, 30, 3.2, "#389296", a=0.40)
    c.rect("ground_surface", pcx - 10, pcy + 5.5, 20, 7.5, "#E4A476", a=0.30)
    c.ellipse("ground_surface", pcx, pcy + 14.5, 7.5, 3.4, "#F8E8C8", a=0.38)
    c.ellipse("ground_surface", pcx, pcy + 19.5, 3.2, 2.2, "#F6CA5E", a=0.46)
    # Delicate low scalloped marble lotus fountain tucked at NORTH rim (keeps Koutoubia reflection clear!)
    # Delicate concentric ripple rings radiating around fountain droplets
    for rrx, rry, ra in [(18.0, 4.4, 0.30), (26.0, 6.2, 0.18)]:
        c.ellipse("ground_surface", pcx, pcy - 18, rrx, rry, "#E8FAFC", a=ra)
    c.ellipse("ground_surface", pcx, pcy - 18, 12, 3.0, "#E8FAFC", a=0.40)
    c.ellipse("ground_surface", pcx, pcy - 20.5, 5.2, 2.2, "#EFE4D2")
    c.rect("ground_surface", pcx - 1.6, pcy - 24.5, 3.2, 4.5, "#F6EFE0")
    c.cable_quad("ground_surface", pcx, pcy - 24.5, pcx - 9, pcy - 32, pcx - 16, pcy - 18, 0.7, "#E8FAFC", steps=10, a=0.72)
    c.cable_quad("ground_surface", pcx, pcy - 24.5, pcx + 9, pcy - 32, pcx + 16, pcy - 18, 0.7, "#E8FAFC", steps=10, a=0.72)
    c.ellipse("ground_surface", pcx, pcy - 24.8, 2.2, 1.4, "#FFFFFF", a=0.82)
    # Standing pierced-brass fanous floor lanterns flanking pool east & west rims!
    for fx_b in (330.0, 630.0):
        c.ellipse("ground_surface", fx_b, pcy + 22, 7.5, 2.2, "#5E3224", a=0.38)
        c.rect("ground_surface", fx_b - 3.6, pcy + 8, 7.2, 13, "#9C6E32", rx=1.0)
        c.poly("ground_surface", [(fx_b - 4.2, pcy + 8), (fx_b, pcy + 2), (fx_b + 4.2, pcy + 8)], "#C99646")
        c.rect("lit_night", fx_b - 2.2, pcy + 10, 4.4, 8.8, "#FFEFA8", rx=0.6, a=0.96)
        c.glow_halo(fx_b, pcy + 14, 22, "#FFE090", "#E88234", 0.62)
        c.wave_glint("lit_night", fx_b + (22 if fx_b < 480 else -22), pcy + 12, 26, 2.0, "#FFE09E", 0.34)
        c.wave_glint("lit_night", fx_b, 300.8, 34, 1.8, "#FFE2A2", 0.30)
    # Orange-blossom / rose petals & wave glints
    for px_b, py_b, pc_b in [(pcx - 98, pcy + 4, "#F6B8C4"), (pcx - 78, pcy - 10, "#FAF0E0"), (pcx + 68, pcy + 9, "#F6B8C4"), (pcx + 102, pcy - 6, "#FAF0E0"), (pcx - 46, pcy + 12, "#FAF0E0")]:
        c.ellipse("ground_surface", px_b, py_b, 2.4, 1.2, pc_b, a=0.78)
    for rwy, rww, rwa in [(-14, 48, 0.45), (-6, 54, 0.56), (1, 38, 0.48), (9, 44, 0.52), (16, 28, 0.40)]:
        c.wave_glint("ground_surface", pcx, pcy + rwy, rww, 1.5, "#E8FAFC", rwa)
    c.wave_glint("ground_surface", pcx - 74, pcy + 5, 48, 1.6, "#E8FAFC", 0.42)
    c.wave_glint("ground_surface", pcx + 76, pcy + 3, 44, 1.6, "#E8FAFC", 0.44)
    c.wave_glint("lit_night", pcx, pcy + 8, 42, 2.2, "#FFE09E", 0.58)
    c.ellipse("lit_night", pcx, pcy + 18, 9.0, 3.4, grad=rad_grad(pcx, pcy + 18, 9.0, "#FFF0BA", "#E88E38", 0.54, 0.0))
    for sx_p, sy_p in [(pcx - 86, pcy - 7), (pcx - 42, pcy + 11), (pcx + 48, pcy - 9), (pcx + 92, pcy + 8), (pcx - 110, pcy + 3)]:
        c.ellipse("lit_night", sx_p, sy_p, 1.4, 1.0, "#FFF6DE", a=0.82)
    # Lakeside reeds / papyrus tufts
    for rx_r, ry_r in [(314, pcy + 2), (322, pcy + 8), (638, pcy + 2), (646, pcy + 8)]:
        for ox, rh in [(-4, 18), (0, 24), (4, 16)]:
            c.rect("ground_surface", rx_r + ox, ry_r - rh, 1.6, rh, "#3B6842")
            c.ellipse("ground_surface", rx_r + ox + 0.8, ry_r - rh, 2.2, 4.2, "#7C5638")

    # Arching feathered date-palm oasis grove w/ warm bounce glow
    _date_palm(c, "near_street", 342, gy + 2, 118, lean=-18)
    _date_palm(c, "near_street", 392, gy + 2, 102, lean=14)
    _date_palm(c, "near_street", 568, gy + 2, 112, lean=-16)
    _date_palm(c, "near_street", 614, gy + 2, 124, lean=18)

    # Iconic fresh-pressed orange-juice wooden cart w/ twin spoked wheels & canopy lantern (x=296, y=gy+4)!
    ojx, ojy = 296.0, gy + 4.0
    c.ellipse("ground_surface", ojx, ojy + 5.5, 24, 4.2, "#5E3224", a=0.34)
    c.rect("ground_surface", ojx - 16, ojy - 14, 32, 14, "#7C4E32", rx=1.0)
    c.rect("ground_surface", ojx - 16, ojy - 14, 32, 3.0, "#C49664")
    for wx_o in (ojx - 10.5, ojx + 10.5):
        c.ellipse("ground_surface", wx_o, ojy + 1.5, 5.6, 5.6, "#3E261C")
        c.ellipse("ground_surface", wx_o, ojy + 1.5, 3.6, 3.6, "#A8744A")
        c.beam("ground_surface", wx_o - 3.2, ojy + 1.5, wx_o + 3.2, ojy + 1.5, 0.7, "#3E261C", 0.75)
        c.beam("ground_surface", wx_o, ojy - 1.7, wx_o, ojy + 4.7, 0.7, "#3E261C", 0.75)
    # Glowing pyramids of Valencia oranges + stacked juice glasses on counter
    for ox, oy in [(-10, -16), (-5, -16), (0, -16), (-7.5, -20), (-2.5, -20), (-5, -24), (8, -16), (12, -16), (10, -20)]:
        c.ellipse("ground_surface", ojx + ox, ojy + oy, 2.5, 2.3, "#F28A28")
        c.ellipse("ground_surface", ojx + ox - 0.6, ojy + oy - 0.6, 0.9, 0.7, "#FFD280", a=0.72)
    c.rect("ground_surface", ojx + 3.0, ojy - 18.2, 2.4, 4.0, "#F8E8C8", a=0.82)
    c.rect("ground_surface", ojx + 6.0, ojy - 17.5, 2.0, 3.3, "#F29C38", a=0.86)
    c.rect("ground_surface", ojx - 13.0, ojy - 21.0, 1.8, 7.0, "#D4A448", a=0.88)  # brass press!
    c.rect("ground_surface", ojx - 15, ojy - 34, 1.8, 22, "#5C3A26")
    c.rect("ground_surface", ojx + 13.2, ojy - 34, 1.8, 22, "#5C3A26")
    c.scalloped_awning("ground_surface", ojx - 19, ojy - 38, 38, 6.2, 5, "#C84638", "#F8ECDC")
    c.ellipse("ground_surface", ojx, ojy - 29.5, 2.0, 2.4, "#FFF4CE")
    c.glow_halo(ojx, ojy - 29.5, 18, "#FFE296", "#E88234", 0.64)

    # Woven kilim carpet mat tucked under carved cedar mint-tea table (x=662)
    tbx, tby = 662.0, gy + 12.0
    c.poly("ground_surface", [(tbx - 24, tby + 4), (tbx + 22, tby + 4), (tbx + 28, tby - 4), (tbx - 20, tby - 4)], "#B84438", a=0.72)
    c.poly("ground_surface", [(tbx - 16, tby + 2), (tbx + 14, tby + 2), (tbx + 18, tby - 2), (tbx - 12, tby - 2)], "#DEA83C", a=0.52)
    c.ellipse("ground_surface", tbx, tby + 3, 14, 3.0, "#5E3224", a=0.32)
    c.rect("ground_surface", tbx - 9, tby - 8, 2.0, 10, "#5E3C26")
    c.rect("ground_surface", tbx + 7, tby - 8, 2.0, 10, "#5E3C26")
    c.ellipse("ground_surface", tbx, tby - 8.5, 13, 3.2, "#A8744A")
    c.ellipse("ground_surface", tbx - 2.5, tby - 12.2, 3.0, 3.2, "#E4BA58")  # brass teapot!
    c.poly("ground_surface", [(tbx - 4.0, tby - 15), (tbx - 2.5, tby - 18), (tbx - 1.0, tby - 15)], "#F4CA68")
    c.wave_glint("ground_surface", tbx - 2.5, tby - 21, 5.5, 1.6, "#FFF8EE", 0.42)
    c.wave_glint("ground_surface", tbx - 1.2, tby - 25, 7.0, 1.8, "#FFF8EE", 0.28)
    c.rect("ground_surface", tbx + 3.2, tby - 12.5, 2.2, 3.4, "#44A498")
    c.rect("ground_surface", tbx + 6.4, tby - 12.0, 2.2, 2.9, "#C84E44")

    # Amphora jars, Fez ceramic tagines, floor poufs & woven spice pyramids
    for ax, sc in [(148, 1.0), (168, 0.82), (762, 1.0), (784, 0.84)]:
        c.ellipse("ground_surface", ax, gy + 6, 9 * sc, 3.0, "#6E3E2A", a=0.45)
        c.ellipse("ground_surface", ax, gy - 6 * sc, 7.5 * sc, 10.5 * sc, grad=lin_grad(ax - 7 * sc, gy - 16 * sc, ax + 7 * sc, gy + 4 * sc, "#DC7854", "#98442C"))
        c.rect("ground_surface", ax - 3.6 * sc, gy - 18 * sc, 7.2 * sc, 5 * sc, "#A84E34", rx=1.0)
        c.ellipse("ground_surface", ax, gy - 18 * sc, 4.6 * sc, 1.8 * sc, "#DF8460")
    for tx_g, tcol in [(82, "#2E6A96"), (96, "#358A72"), (802, "#2E6A96"), (816, "#C4543E")]:
        c.ellipse("ground_surface", tx_g, gy + 9.0, 6.2, 2.4, "#5E3224", a=0.38)
        c.ellipse("ground_surface", tx_g, gy + 6.2, 5.6, 2.4, "#EAE0CC")
        c.poly("ground_surface", [(tx_g - 5.2, gy + 6.0), (tx_g, gy - 2.4), (tx_g + 5.2, gy + 6.0)], tcol)
        c.ellipse("ground_surface", tx_g, gy - 2.4, 1.4, 1.0, "#F4CA5E")
    for sx, scol in [(214, "#E6A634"), (236, "#C94836"), (258, "#E8C63E"), (688, "#C94836"), (710, "#E8C63E"), (732, "#D87E34")]:
        c.ellipse("ground_surface", sx, gy + 8.5, 9.8, 4.2, "#8A603C")
        c.ellipse("ground_surface", sx, gy + 7.2, 8.8, 3.0, "#BA8C5A")
        c.poly("ground_surface", [(sx - 8, gy + 7), (sx, gy - 5.5), (sx + 8, gy + 7)], grad=lin_grad(sx - 6, gy - 5.5, sx + 6, gy + 7, mix(scol, "#FFF4CE", 0.30), mix(scol, "#582C1E", 0.28)))
        c.ellipse("ground_surface", sx - 1.8, gy + 1.2, 1.1, 0.9, mix(scol, "#FFF8DE", 0.55), a=0.72)
    for px_f, pcol in [(106, "#A64438"), (640, "#2F7278")]:
        c.ellipse("ground_surface", px_f, gy + 12.5, 8.5, 2.5, "#5E3224", a=0.38)
        c.ellipse("ground_surface", px_f, gy + 8.5, 7.6, 5.0, pcol)
        c.ellipse("ground_surface", px_f, gy + 5.5, 5.0, 2.0, mix(pcol, "#FFEAD2", 0.32))

    # Pierced brass Moroccan hanging lanterns suspended inside open souk arch keystones
    for lx, ly in [(44, gy - 28), (129, gy - 28), (216, gy - 28), (640, gy - 28), (727, gy - 28), (816, gy - 28), (916, gy - 28)]:
        _brass_lantern(c, lx, ly, 0.92)
    for lxp in (129, 216, 727, 816):
        c.ellipse("lit_night", lxp, gy + 24, 58, 13, grad=rad_grad(lxp, gy + 24, 58, "#FFDC8C", "#E88E38", 0.36, 0.0))
        for bxp, byp in [(lxp - 16, gy - 14), (lxp + 14, gy - 8)]:
            c.ellipse("lit_night", bxp, byp, 1.3, 1.3, "#FFF4CE", a=0.48)

    # Terracotta/sandstone courtyard micro-flecks
    for i in range(56):
        fx = (i * 53 + 19) % 948 + 6
        fy = gy + 14 + ((i * 21 + 11) % 68)
        if 316 < fx < 644 and gy + 10 < fy < gy + 62:
            continue
        c.ellipse("ground_surface", fx, fy, 1.8 + (i % 3) * 0.6, 0.9, "#7C4C36" if i % 2 == 0 else "#F4CFA0", a=0.28)


def build_marrakech() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ma/marrakech/medina/jemaa",
        name="Jemaa el-Fnaa",
        subtitle="Marrakech Medina · Koutoubia Minaret, Atlas Peaks, Oasis Pool & Spice Souk",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_atlas(c)
    _draw_koutoubia_and_medina(c)
    _draw_oasis_pool_and_plaza(c)
    return c.to_scene_dict()
