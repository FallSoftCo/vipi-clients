"""#005 Marrakech · Medina · Jemaa el-Fnaa, Morocco — v6.1 Master-Craft Lineless Gouache Scene.

Museum-grade Monument Valley x Alto's Odyssey x Studio Ghibli desert editorial craft:
  - Warm apricot/saffron sky strata: blazing golden sunset glow, sculpted cumulus banks, cirrus
    streaks & soaring desert swifts
  - Distant High Atlas Mountains: snow-dusted terracotta/plum ridges fading into warm desert haze
  - Faceted 2-plane desert sand dunes (sunlit apricot west faces vs cool plum-terracotta leeward!)
  - Star landmark: iconic KOUTOUBIA MINARET (square rose-ochre tadelakt shaft, horseshoe arched
    alfiz windows, scalloped Moorish crenellations, lantern turret, gilded 3-orb jamour finial &
    warm Blue-Hour uplights!)
  - Authentic Marrakech Medina architecture: clustered rose-terracotta flat rooftops, scalloped
    keyhole souk arcade arches, carved cedar mashrabiya lattice balconies, woven Berber rugs &
    dyed saffron/indigo/crimson textiles draped over stalls, brass lantern stall glowing warmly!
  - Lush Oasis Courtyard & Palms: arched feathered date palms (carved tapering fronds, zero circle
    blobs!), shimmering stone-rimmed turquoise oasis pool with upside-down vertical reflection of
    Koutoubia Minaret & glowing brass lanterns, lakeside reeds & terracotta amphora jars!
  - Wind-rippled packed-earth terracotta plaza (ZERO uniform brick grids!): sculpted sand ripples,
    warm amber lantern spills, woven spice baskets (saffron, paprika, turmeric mounds!) & glowing
    pierced-brass Moroccan lanterns!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _date_palm(c: PlaceSceneCanvas, layer: str, bx: float, by: float, h: float, lean: float = 16.0) -> None:
    """Arching feathered date palm with segmented trunk, shadow, date bunches & full carved fronds."""
    tx = bx + lean
    ty = by - h
    # Soft diagonal cast palm trunk shadow on the ground behind
    c.poly("ground_surface", [(bx - 3, by + 2), (bx + 3, by + 2), (bx + lean + 48, by + 18), (bx + lean + 42, by + 18)], "#7E4832", a=0.16)
    c.ellipse("ground_surface", bx + lean + 46, by + 18, 22, 5.5, "#7E4832", a=0.14)
    # Segmented curved bark trunk with subtle sunlit-left highlight
    for i in range(10):
        t0 = i / 10.0
        t1 = (i + 1) / 10.0
        mt0, mt1 = 1.0 - t0, 1.0 - t1
        cx_q = bx - lean * 0.45
        cy_q = by - h * 0.55
        x0 = mt0 * mt0 * bx + 2 * mt0 * t0 * cx_q + t0 * t0 * tx
        y0 = mt0 * mt0 * by + 2 * mt0 * t0 * cy_q + t0 * t0 * ty
        x1 = mt1 * mt1 * bx + 2 * mt1 * t1 * cx_q + t1 * t1 * tx
        y1 = mt1 * mt1 * by + 2 * mt1 * t1 * cy_q + t1 * t1 * ty
        w = 7.6 - t0 * 3.1
        c.beam(layer, x0, y0, x1, y1, w, "#6C4832" if i % 2 == 0 else "#8C6044")
        c.beam(layer, x0 - w * 0.22, y0, x1 - w * 0.22, y1, w * 0.28, "#AC7A56", a=0.45)
    # Hanging amber date clusters
    c.ellipse(layer, tx - 3.2, ty + 6.5, 3.2, 4.2, "#C97E2E")
    c.ellipse(layer, tx + 3.2, ty + 6.0, 2.9, 3.8, "#B46A24")
    # Lush layered carved palm fronds (shadow lower tier + mid + sunlit upper crown)
    fronds = [
        (-42, 10, -22, -12, "#284B30"),
        (42, 12, 22, -10, "#284B30"),
        (-40, -6, -20, -22, "#35623D"),
        (40, -5, 20, -22, "#35623D"),
        (-34, 22, -16, 0, "#3D6C44"),
        (34, 20, 16, -2, "#3D6C44"),
        (-28, -22, -12, -29, "#548850"),
        (28, -21, 12, -28, "#5C9254"),
        (-14, -30, -5, -35, "#74A862"),
        (15, -28, 6, -33, "#6CA05A"),
        (0, -34, 0, -22, "#86B86C"),
    ]
    for ex, ey, mx, my, col in fronds:
        c.path(
            layer,
            f"M{_r(tx)},{_r(ty)}Q{_r(tx + mx)},{_r(ty + my)},{_r(tx + ex)},{_r(ty + ey)}"
            f"Q{_r(tx + mx * 0.88)},{_r(ty + my + 8.5)},{_r(tx)},{_r(ty)}Z",
            fill=col,
        )


def _keyhole_arch(c: PlaceSceneCanvas, layer: str, cx: float, base_y: float, r: float, h: float, fill: str | dict[str, Any], a: float = 1.0) -> None:
    """Authentic Moroccan horseshoe / keyhole arch opening."""
    neck_y = base_y - h * 0.56
    d = (
        f"M{_r(cx - r * 0.72)},{_r(base_y)}"
        f"L{_r(cx - r * 0.72)},{_r(neck_y)}"
        f"Q{_r(cx - r * 1.15)},{_r(neck_y - r * 0.6)},{_r(cx)},{_r(base_y - h)}"
        f"Q{_r(cx + r * 1.15)},{_r(neck_y - r * 0.6)},{_r(cx + r * 0.72)},{_r(neck_y)}"
        f"L{_r(cx + r * 0.72)},{_r(base_y)}Z"
    )
    if isinstance(fill, dict):
        c.path(layer, d, grad=fill, a=a)
    else:
        c.path(layer, d, fill=fill, a=a)


def _bougainvillea_cascade(c: PlaceSceneCanvas, layer: str, x: float, y: float, w: float, drop: float, seed: int) -> None:
    """Iconic Marrakech magenta-crimson bougainvillea draping over a parapet edge."""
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
    # Pierced brass Moroccan hanging lantern anchored cleanly from the keyhole arch keystone
    c.rect("near_street", cx - 0.5, cy - 17 * s, 1.0, 13 * s, "#4A3226")
    c.poly("near_street", [(cx - 3.6 * s, cy - 2 * s), (cx, cy - 6.2 * s), (cx + 3.6 * s, cy - 2 * s)], "#B8843E")
    c.rect("near_street", cx - 3.6 * s, cy - 2 * s, 7.2 * s, 7.2 * s, "#C99646", rx=1.1 * s)
    c.poly("near_street", [(cx - 3.1 * s, cy + 5.2 * s), (cx, cy + 9.2 * s), (cx + 3.1 * s, cy + 5.2 * s)], "#9C6E32")
    # Small filigree ribs
    c.rect("near_street", cx - 0.45, cy - 2 * s, 0.9, 7.2 * s, "#7A5226", a=0.65)
    c.glow_halo(cx, cy + 1.8 * s, 16 * s, "#FFE090", "#E88234", 0.66)
    c.rect("lit_night", cx - 0.45, cy - 16 * s, 0.9, 10.5 * s, "#3A2218", a=0.88)
    c.poly("lit_night", [(cx - 3.6 * s, cy - 2 * s), (cx, cy - 6.2 * s), (cx + 3.6 * s, cy - 2 * s)], "#6E4424", a=0.92)
    c.rect("lit_night", cx - 3.6 * s, cy - 2 * s, 7.2 * s, 7.2 * s, "#8A5A2C", rx=1.1 * s, a=0.92)
    c.rect("lit_night", cx - 2.3 * s, cy - 0.8 * s, 4.6 * s, 5.0 * s, "#FFEFA8", rx=0.7 * s, a=0.98)
    c.rect("lit_night", cx - 0.4, cy - 0.8 * s, 0.8, 5.0 * s, "#6E4424", a=0.78)
    c.poly("lit_night", [(cx - 3.1 * s, cy + 5.2 * s), (cx, cy + 9.2 * s), (cx + 3.1 * s, cy + 5.2 * s)], "#6E4424", a=0.92)


def _draw_sky_and_atlas(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 72, PLACE_VB_W, 160, grad=lin_grad(0, 72, 0, 224, "#F8A678", "#FEE2B2", 0.0, 0.58))
    c.ellipse("sky_haze", 476, 152, 340, 102, grad=rad_grad(476, 152, 340, "#FFF0C6", "#E88A66", 0.46, 0.0))
    c.cirrus_streak(188, 28, 174, 4.6, "#FFE2BA", 0.30)
    c.cirrus_streak(614, 24, 184, 4.4, "#FCD8B0", 0.26)
    c.cirrus_streak(410, 42, 118, 3.2, "#FFEBD0", 0.22)
    c.cumulus_bank(172, 62, 224, 30, "#C294A8", "#DE9E98", "#FDE0AE", a=0.46, seed=3)
    c.cumulus_bank(748, 56, 238, 30, "#BC90A6", "#D89A96", "#FCDAA8", a=0.44, seed=8)
    for gx, gy_b, gs in [(384, 62, 0.85), (402, 54, 0.70), (596, 56, 0.78), (618, 66, 0.65)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.5 * gs},{gx},{gy_b - 0.5 * gs}"
            f"Q{gx + 3 * gs},{gy_b - 3.5 * gs},{gx + 6 * gs},{gy_b}"
            f"Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.1 * gs}"
            f"Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z",
            fill="#563C44",
            a=0.52,
        )

    # High Atlas Mountains — raised sunlit/shaded faceted ridges clearly visible above medina roofs!
    c.poly(
        "far_horizon",
        [(0, gy), (56, 108), (132, 134), (222, 92), (318, 128), (392, 102), (484, 136), (576, 98), (664, 126), (762, 88), (854, 122), (924, 104), (964, 120), (964, gy)],
        grad=lin_grad(0, 88, 0, gy, "#C68C84", "#86545C"),
    )
    # Faceted leeward shadow planes + sunlit snow ridges
    for px, py, w in [(222, 92, 48), (392, 102, 40), (576, 98, 46), (762, 88, 56), (924, 104, 38)]:
        c.poly("far_horizon", [(px, py), (px + w * 0.9, py + 34), (px + w * 0.35, py + 42), (px + 2, py + 18)], "#7E4B56", a=0.42)
        c.poly("far_horizon", [(px - w * 0.44, py + 16), (px, py), (px + w * 0.36, py + 14), (px + 8, py + 10), (px - 6, py + 14)], "#F8EBE2", a=0.78)
        c.poly("far_horizon", [(px, py), (px + w * 0.36, py + 14), (px + 6, py + 11)], "#DFC8C8", a=0.55)

    # Alto's Odyssey-style faceted 2-plane desert sand dunes behind Koutoubia & palms!
    c.path("far_horizon", f"M0,{gy}Q180,142,402,182Q624,136,960,174L960,{gy}Z", fill="#DC9462")
    c.path("far_horizon", f"M402,182Q624,136,960,174L960,{gy}L402,{gy}Z", fill="#AA644A", a=0.58)
    c.path("far_horizon", f"M0,{gy}Q268,162,542,196Q768,162,960,192L960,{gy}Z", fill="#E8A470", a=0.82)
    c.path("far_horizon", f"M0,{gy}Q268,162,542,196L542,{gy}L0,{gy}Z", fill="#F2B480", a=0.35)


def _draw_koutoubia_and_medina(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR LANDMARK: ICONIC KOUTOUBIA MINARET (x=478)! =====
    mx = 478.0
    c.rect("mid_landmark", mx - 24, gy - 166, 48, 166, grad=lin_grad(mx - 24, gy - 166, mx + 24, gy, "#DC865C", "#984E38"))
    # Sunlit west edge highlight & cool shaded east bevel for Monument Valley 3D mass
    c.rect("mid_landmark", mx - 24, gy - 166, 5.5, 166, "#F4B488", a=0.45)
    c.rect("mid_landmark", mx + 17.5, gy - 166, 6.5, 166, "#6A342A", a=0.36)
    # Soft warm Blue-Hour ground uplights washing up the Koutoubia base
    c.poly("lit_night", [(mx - 22, gy), (mx - 6, gy), (mx - 12, gy - 92), (mx - 26, gy - 92)], grad=lin_grad(mx - 16, gy, mx - 16, gy - 92, "#FFDC8C", "#E88234", 0.38, 0.0))
    c.poly("lit_night", [(mx + 6, gy), (mx + 22, gy), (mx + 26, gy - 92), (mx + 12, gy - 92)], grad=lin_grad(mx + 16, gy, mx + 16, gy - 92, "#FFDC8C", "#E88234", 0.34, 0.0))
    # Rich rose-terracotta tadelakt masonry courses up the Koutoubia shaft
    for r_i in range(18):
        by = gy - 154 + r_i * 8.4
        for k_i in range(3):
            c.rect("mid_landmark", mx - 21 + ((r_i * 19 + k_i * 17) % 28), by, 10, 2.6, "#EE9F76" if (r_i + k_i) % 2 == 0 else "#864230", a=0.38, rx=0.4)
    # Recessed alfiz rectangular panels + decorative blind horseshoe arches rising up shaft
    for r_i, wy in enumerate([gy - 146, gy - 116, gy - 86]):
        c.rect("mid_landmark", mx - 15.5, wy - 1.5, 13, 21, "#A85840", rx=0.6)
        c.rect("mid_landmark", mx + 2.5, wy - 1.5, 13, 21, "#9E503A", rx=0.6)
        _keyhole_arch(c, "mid_landmark", mx - 9, wy + 18, 4.8, 16, "#562C28")
        _keyhole_arch(c, "mid_landmark", mx + 9, wy + 18, 4.8, 16, "#562C28")
        if r_i == 0:
            _keyhole_arch(c, "lit_night", mx - 9, wy + 17, 3.6, 13, rad_grad(mx - 9, wy + 11, 8, "#FFF4C4", "#F4A442", 0.96, 0.88))
            _keyhole_arch(c, "lit_night", mx + 9, wy + 17, 3.6, 13, rad_grad(mx + 9, wy + 11, 8, "#FFF4C4", "#F4A442", 0.96, 0.88))
    # Turquoise ceramic tile frieze band + cast shadow below
    c.rect("mid_landmark", mx - 24, gy - 156, 48, 3.0, "#6E342A", a=0.35)
    c.rect("mid_landmark", mx - 24, gy - 162, 48, 6.0, "#3D8E92")
    for tx in range(int(mx - 22), int(mx + 22), 6):
        c.rect("mid_landmark", tx, gy - 161, 3.2, 4.0, "#F6E8D2", a=0.68)
    # Scalloped Moorish crenellations (merlons)
    for crx in range(int(mx - 24), int(mx + 24), 8):
        c.poly("mid_landmark", [(crx, gy - 166), (crx + 3.5, gy - 172), (crx + 7, gy - 166)], "#C8724C")
    # Lantern turret + cast shadow + turquoise diamond tiles + ivory ribbed cupola + 3-orb jamour finial!
    c.rect("mid_landmark", mx - 12, gy - 168, 24, 2.5, "#6E342A", a=0.32)
    c.rect("mid_landmark", mx - 12, gy - 190, 24, 24, grad=lin_grad(mx - 12, gy - 190, mx + 12, gy - 166, "#E6A678", "#A66044"))
    c.rect("mid_landmark", mx - 12, gy - 188, 24, 3.2, "#3D8E92", a=0.82)
    _keyhole_arch(c, "mid_landmark", mx, gy - 172, 4.2, 12, "#462A26")
    _keyhole_arch(c, "lit_night", mx, gy - 173, 3.0, 9.5, rad_grad(mx, gy - 177, 6, "#FFF6CC", "#F6AA48", 0.96, 0.88))
    c.ellipse("mid_landmark", mx, gy - 192, 10.5, 9.5, grad=lin_grad(mx - 10, gy - 200, mx + 10, gy - 184, "#FAF0DC", "#D4B692"))
    c.rect("mid_landmark", mx - 0.8, gy - 216, 1.6, 18, "#DFB452")
    for oy, r in [(-203, 3.8), (-209, 2.8), (-214, 2.0)]:
        c.ellipse("mid_landmark", mx, gy + oy, r, r, "#F8CA5C")
    c.glow_halo(mx, gy - 182, 34, "#FFE49E", "#E88238", 0.54)
    c.glow_halo(mx, gy - 208, 16, "#FFE69C", "#E89238", 0.60)

    # ===== Subtle background riad dome & rooftop cedar pergola silhouettes to vary skyline! =====
    c.ellipse("mid_architecture", 206, gy - 94, 22, 18, grad=lin_grad(184, gy - 112, 228, gy - 76, "#F4DCC4", "#B87A62"))
    c.rect("mid_architecture", 205.2, gy - 119, 1.6, 9, "#DFB452")
    c.ellipse("mid_architecture", 206, gy - 116, 2.4, 2.4, "#F4C254")
    c.ellipse("mid_architecture", 752, gy - 96, 19, 15, grad=lin_grad(733, gy - 111, 771, gy - 81, "#3D8E92", "#245860"))
    c.rect("mid_architecture", 751.2, gy - 116, 1.6, 7, "#DFB452")
    # Cedar rooftop pergola over buildings 1 & 5
    for px_p, py_p in [(106, gy - 134), (696, gy - 136)]:
        c.rect("mid_architecture", px_p, py_p, 3.0, 16, "#644230")
        c.rect("mid_architecture", px_p + 52, py_p, 3.0, 16, "#644230")
        c.rect("mid_architecture", px_p - 4, py_p - 2, 63, 3.2, "#7C543A")

    # ===== LEFT & RIGHT MEDINA SOUK ARCADES & FLAT TERRACOTTA ROOFTOPS =====
    medina_left = [(-4, 96, 98, "#C87654"), (90, 86, 118, "#DC9268"), (174, 92, 86, "#B66448"), (264, 88, 104, "#D0845C")]
    medina_right = [(596, 94, 102, "#D4845C"), (688, 86, 120, "#C07050"), (772, 96, 90, "#DE966C"), (866, 98, 108, "#BE6E4E")]
    for idx, (mx_b, mw, mh, col) in enumerate(medina_left + medina_right):
        sh = mix(col, "#5C2E2E", 0.34)
        c.rect("mid_architecture", mx_b, gy - mh, mw, mh, grad=lin_grad(mx_b, gy - mh, mx_b + mw, gy, col, sh))
        # Rich sunlit left highlight edge on each riad block
        c.rect("mid_architecture", mx_b, gy - mh, 3.0, mh, mix(col, "#FFE6CC", 0.32), a=0.52)
        # Weathered rose-ochre tadelakt masonry courses (zero lines!)
        for r_i in range(11):
            by = gy - mh + 10 + r_i * 8.6
            for k_i in range(4):
                ax_b = mx_b + 4 + ((r_i * 23 + k_i * 19 + idx * 11) % max(10, int(mw - 20)))
                c.rect("mid_architecture", ax_b, by, 11.0, 2.8, mix(col, "#FFE6CC", 0.18) if (r_i + k_i) % 2 == 0 else mix(col, "#5E2E2A", 0.18), a=0.32, rx=0.5)
        # Parapet crenellations + soft eaves shadow + terracotta rooftop pots
        c.rect("mid_architecture", mx_b, gy - mh + 1, mw, 3.0, "#5E2E26", a=0.28)
        c.rect("mid_architecture", mx_b - 1, gy - mh - 4, mw + 2, 5.0, mix(col, "#FFF0DE", 0.22))
        for cx_m in range(int(mx_b + 2), int(mx_b + mw - 4), 14):
            c.rect("mid_architecture", cx_m, gy - mh - 8, 6.0, 4.5, mix(col, "#FFF0DE", 0.16))
        if idx in (1, 4, 6):
            c.rect("mid_architecture", mx_b + mw * 0.72, gy - mh - 11, 7.5, 7.0, "#B85C3E", rx=1.0)
            c.ellipse("mid_architecture", mx_b + mw * 0.72 + 3.8, gy - mh - 13, 5.2, 3.6, "#4E7848")
        # Cascading Marrakech magenta bougainvillea vines on two parapets!
        if idx == 0:
            _bougainvillea_cascade(c, "mid_architecture", mx_b + 54, gy - mh - 2, 30, 22, 1)
        elif idx == 5:
            _bougainvillea_cascade(c, "mid_architecture", mx_b + 12, gy - mh - 2, 28, 20, 4)
        # Carved cedar mashrabiya lattice window (PRESERVED CRISPLY AT BLUE HOUR!)
        wx = mx_b + mw * 0.30
        wy = gy - mh + 22
        c.rect("mid_architecture", wx - 2, wy - 2, 24, 22, "#5E3C2C", rx=1.2)
        c.rect("lit_night", wx + 1, wy + 1, 18, 16, grad=rad_grad(wx + 10, wy + 9, 13, "#FFF0B4", "#E6983C", 0.94, 0.80), rx=0.6)
        for lx in range(int(wx + 4), int(wx + 19), 4):
            c.rect("mid_architecture", lx, wy + 1, 1.0, 16, "#4A2E22")
            c.rect("lit_night", lx, wy + 1, 1.1, 16, "#4A2E22", a=0.88)
        for ly in range(int(wy + 4), int(wy + 17), 4):
            c.rect("mid_architecture", wx + 1, ly, 18, 1.0, "#4A2E22")
            c.rect("lit_night", wx + 1, ly, 18, 1.1, "#4A2E22", a=0.88)
        # Ground-level scalloped keyhole souk arch with warm radial depth & interior pottery/pendant!
        acx = mx_b + mw * 0.5
        _keyhole_arch(c, "mid_architecture", acx, gy, 22, 46, "#3C2428")
        glow_core = "#FFEBAC" if idx % 2 == 0 else "#FFE09A"
        glow_edge = "#D87A34" if idx % 2 == 0 else "#C8682C"
        _keyhole_arch(
            c,
            "lit_night",
            acx,
            gy - 1,
            16,
            38,
            rad_grad(acx, gy - 20, 26, glow_core, glow_edge, 0.96, 0.72),
        )
        # Interior counter + hanging vessel silhouettes so open arches feel lived-in at Blue Hour
        c.rect("lit_night", acx - 10, gy - 12, 20, 2.2, "#5C3222", a=0.68)
        c.ellipse("lit_night", acx - 5, gy - 15.5, 2.6, 3.6, "#7A3E24", a=0.68)
        c.ellipse("lit_night", acx + 5, gy - 15.0, 2.4, 3.0, "#6E3820", a=0.68)
        if idx in (1, 3, 4, 6):
            acol = "#C44E3E" if idx % 2 == 0 else "#3A6E8C"
            c.scalloped_awning("mid_architecture", acx - 26, gy - 48, 52, 7.5, 5, acol, "#F6E8CE")
        # Colorful Berber kilim rugs placed cleanly clear of the keyhole arch on all 4 rug stalls!
        if idx in (0, 2, 5, 7):
            for ri, rcol in enumerate(["#C8463E", "#386B8E", "#DEA83C"]):
                rx_r = mx_b + 3 + ri * 10.2
                c.rect("mid_architecture", rx_r, gy - 36, 9.2, 22, rcol, rx=0.6)
                c.poly("mid_architecture", [(rx_r + 4.6, gy - 31), (rx_r + 7.6, gy - 25), (rx_r + 4.6, gy - 19), (rx_r + 1.6, gy - 25)], "#F6E8D0", a=0.76)
                c.poly("mid_architecture", [(rx_r + 4.6, gy - 28), (rx_r + 6.0, gy - 25), (rx_r + 4.6, gy - 22), (rx_r + 3.2, gy - 25)], "#3A2624", a=0.62)
                for fr in range(3):
                    c.rect("mid_architecture", rx_r + 1.2 + fr * 2.8, gy - 14, 1.2, 3.0, "#F6E8CE", a=0.82)


def _draw_oasis_pool_and_plaza(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Warm sun-baked packed-earth terracotta Jemaa plaza (ZERO brick grids!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#DFAA76", "#A46A48"))
    # Grounding contact shadow bands seating the left & right medina blocks cleanly on the plaza
    c.rect("ground_surface", 0, gy, 354, 7.5, grad=lin_grad(0, gy, 0, gy + 7.5, "#643424", "#844834", 0.30, 0.0))
    c.rect("ground_surface", 596, gy, 364, 7.5, grad=lin_grad(0, gy, 0, gy + 7.5, "#643424", "#844834", 0.30, 0.0))
    # Organic wind-rippled desert sand contour ribbons
    for dy, col, al in [(10, "#F0C28E", 0.36), (30, "#9E6042", 0.22), (56, "#EBB884", 0.24)]:
        c.path("ground_surface", f"M0,{gy + dy}Q260,{gy + dy - 5},510,{gy + dy + 4}Q760,{gy + dy + 10},960,{gy + dy - 3}L960,{gy + dy + 14}L0,{gy + dy + 14}Z", fill=col, a=al)

    # ===== SHIMMERING STONE-RIMMED TURQUOISE OASIS POOL (x=312..648)! =====
    pcx, pcy, prx, pry = 480.0, gy + 36.0, 156.0, 26.0
    # Carved pale sandstone pool coping rim w/ zellige tile flecks!
    c.ellipse("ground_surface", pcx, pcy + 2.2, prx + 12.5, pry + 6.8, "#8A5E42", a=0.48)
    c.ellipse("ground_surface", pcx, pcy, prx + 10.5, pry + 5.6, "#EAD2B0")
    for ang_i in range(32):
        ang = (ang_i / 32.0) * math.tau
        tx = pcx + math.cos(ang) * (prx + 5.8)
        ty = pcy + math.sin(ang) * (pry + 2.9)
        c.ellipse("ground_surface", tx, ty, 2.7, 1.4, "#2F8690" if ang_i % 2 == 0 else "#C45E42", a=0.76)
    # Turquoise pool water surface + soft north coping inner water-line shadow!
    c.ellipse("mid_water", pcx, pcy, prx, pry, grad=lin_grad(pcx, pcy - pry, pcx, pcy + pry, "#56B2B8", "#2B7886"))
    c.ellipse("ground_surface", pcx, pcy, prx, pry, grad=lin_grad(pcx, pcy - pry, pcx, pcy + pry, "#56B2B8", "#256C7A"))
    c.path(
        "ground_surface",
        f"M{_r(pcx - prx + 2)},{_r(pcy)}A{_r(prx - 2)},{_r(pry - 1)},0,0,1,{_r(pcx + prx - 2)},{_r(pcy)}"
        f"A{_r(prx - 4)},{_r(pry - 4)},0,0,0,{_r(pcx - prx + 2)},{_r(pcy)}Z",
        fill="#1B4D59",
        a=0.38,
    )
    # Layered shimmering inverted reflection of Koutoubia Minaret (shaft + turquoise band + glowing cupola + finial!)
    c.rect("ground_surface", pcx - 16, pcy - 20, 32, 22, "#D8865E", a=0.28)
    c.rect("ground_surface", pcx - 15, pcy + 2, 30, 3.2, "#389296", a=0.40)
    c.rect("ground_surface", pcx - 10, pcy + 5.5, 20, 7.5, "#E4A476", a=0.30)
    c.ellipse("ground_surface", pcx, pcy + 14.5, 7.5, 3.4, "#F8E8C8", a=0.38)
    c.ellipse("ground_surface", pcx, pcy + 19.5, 3.2, 2.2, "#F6CA5E", a=0.46)
    # Floating tiny orange-blossom / rose petals drifting on the oasis water
    for px_b, py_b, pc_b in [(pcx - 98, pcy + 4, "#F6B8C4"), (pcx - 78, pcy - 10, "#FAF0E0"), (pcx + 68, pcy + 9, "#F6B8C4"), (pcx + 102, pcy - 6, "#FAF0E0")]:
        c.ellipse("ground_surface", px_b, py_b, 2.2, 1.1, pc_b, a=0.72)
    # Soft horizontal ripple slices breaking the reflection naturally
    for rwy, rww, rwa in [(-14, 48, 0.45), (-6, 54, 0.56), (1, 38, 0.48), (9, 44, 0.52), (16, 28, 0.40)]:
        c.wave_glint("ground_surface", pcx, pcy + rwy, rww, 1.5, "#E8FAFC", rwa)
    c.wave_glint("ground_surface", pcx - 74, pcy + 5, 48, 1.6, "#E8FAFC", 0.42)
    c.wave_glint("ground_surface", pcx + 76, pcy + 3, 44, 1.6, "#E8FAFC", 0.44)
    # Subtle star & golden minaret reflection at Blue Hour
    c.wave_glint("lit_night", pcx, pcy + 8, 42, 2.2, "#FFE09E", 0.56)
    c.ellipse("lit_night", pcx, pcy + 18, 8.5, 3.2, grad=rad_grad(pcx, pcy + 18, 8.5, "#FFF0BA", "#E88E38", 0.52, 0.0))
    for sx_p, sy_p in [(pcx - 86, pcy - 7), (pcx - 42, pcy + 11), (pcx + 48, pcy - 9), (pcx + 92, pcy + 8), (pcx - 110, pcy + 3)]:
        c.ellipse("lit_night", sx_p, sy_p, 1.4, 1.0, "#FFF6DE", a=0.82)
    # Lakeside oasis reeds / papyrus tufts flanking east & west pool edges
    for rx_r, ry_r in [(314, pcy + 2), (322, pcy + 8), (638, pcy + 2), (646, pcy + 8)]:
        for ox, rh in [(-4, 18), (0, 24), (4, 16)]:
            c.rect("ground_surface", rx_r + ox, ry_r - rh, 1.6, rh, "#3B6842")
            c.ellipse("ground_surface", rx_r + ox + 0.8, ry_r - rh, 2.2, 4.2, "#7C5638")

    # Arching feathered date-palm oasis grove framing the minaret & pool!
    _date_palm(c, "near_street", 342, gy + 2, 118, lean=-18)
    _date_palm(c, "near_street", 392, gy + 2, 102, lean=14)
    _date_palm(c, "near_street", 568, gy + 2, 112, lean=-16)
    _date_palm(c, "near_street", 614, gy + 2, 124, lean=18)

    # Terracotta amphora jars, floor poufs & woven spice baskets (saffron, paprika, turmeric!)
    for ax, sc in [(148, 1.0), (168, 0.82), (762, 1.0), (784, 0.84)]:
        c.ellipse("ground_surface", ax, gy + 6, 9 * sc, 3.0, "#6E3E2A", a=0.45)
        c.ellipse("ground_surface", ax, gy - 6 * sc, 7.5 * sc, 10.5 * sc, grad=lin_grad(ax - 7 * sc, gy - 16 * sc, ax + 7 * sc, gy + 4 * sc, "#DC7854", "#98442C"))
        c.rect("ground_surface", ax - 3.6 * sc, gy - 18 * sc, 7.2 * sc, 5 * sc, "#A84E34", rx=1.0)
        c.ellipse("ground_surface", ax, gy - 18 * sc, 4.6 * sc, 1.8 * sc, "#DF8460")
    for sx, scol in [(214, "#E6A634"), (236, "#C94836"), (258, "#E8C63E"), (688, "#C94836"), (710, "#E8C63E"), (732, "#D87E34")]:
        c.ellipse("ground_surface", sx, gy + 8.5, 9.8, 4.2, "#8A603C")
        c.ellipse("ground_surface", sx, gy + 7.2, 8.8, 3.0, "#BA8C5A")
        c.poly("ground_surface", [(sx - 8, gy + 7), (sx, gy - 5), (sx + 8, gy + 7)], grad=lin_grad(sx - 6, gy - 5, sx + 6, gy + 7, mix(scol, "#FFF4CE", 0.30), mix(scol, "#582C1E", 0.28)))
    # Woven leather floor poufs beside souk stalls
    for px_f, pcol in [(106, "#A64438"), (658, "#2F7278")]:
        c.ellipse("ground_surface", px_f, gy + 8.5, 8.5, 2.5, "#5E3224", a=0.38)
        c.ellipse("ground_surface", px_f, gy + 4.5, 7.6, 5.0, pcol)
        c.ellipse("ground_surface", px_f, gy + 1.5, 5.0, 2.0, mix(pcol, "#FFEAD2", 0.32))

    # Pierced brass Moroccan hanging lanterns suspended cleanly INSIDE open souk arch keystones!
    for lx, ly in [(44, gy - 28), (129, gy - 28), (216, gy - 28), (640, gy - 28), (727, gy - 28), (816, gy - 28), (916, gy - 28)]:
        _brass_lantern(c, lx, ly, 0.92)
    for lxp in (129, 216, 727, 816):
        c.ellipse("lit_night", lxp, gy + 24, 52, 13, grad=rad_grad(lxp, gy + 24, 52, "#FFDC8C", "#E88E38", 0.36, 0.0))

    # Subtle packed-earth pebble flecks across plaza foreground
    for i in range(44):
        fx = (i * 59 + 19) % 948 + 6
        fy = gy + 14 + ((i * 23 + 11) % 68)
        if 320 < fx < 640 and gy + 10 < fy < gy + 62:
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
