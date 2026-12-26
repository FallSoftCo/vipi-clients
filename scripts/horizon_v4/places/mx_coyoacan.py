"""#018 Coyoacán, Mexico City, Mexico — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x intimate colonial courtyard editorial craft:
  - Warm golden-apricot & coral highland sky over wooded Ajusco hills and the clearly visible
    ochre belltower & talavera-glazed cupola of San Juan Bautista parish church
  - Star hero landmark on the left: the iconic cobalt-blue CASA AZUL courtyard wall
    (#1F4E9E / #16397A) with brick-red window trims, wooden double doors, Talavera plaque,
    asymmetrical courtyard nopal/cypress/agave, and lush scalloped cascading magenta
    bougainvillea spilling organically over the parapet!
  - Jardín Hidalgo cobblestone plaza with a fully grounded tiered turquoise stone fountain &
    sparkling arc jets, striped-awning elote/churro cart with hanging lantern, and shade tree
  - Right saffron-ochre & terracotta-rose colonial arcades with wrought-iron balconies, flower
    boxes, pendant-lit café portals, bistro table, brass wall lanterns & terracotta pots
  - Festive perforated PAPEL PICADO cut-paper garlands framing the open sky ABOVE the church
    bell arch & irregular volcanic adoquín cobblestones (ZERO uniform brick grid!).
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _nopal_cactus(c: PlaceSceneCanvas, bx: float, by: float, scale: float, layer: str = "near_street") -> None:
    """Sculpted Mexican prickly-pear nopal cactus with subtle warm sun-lit pads & red tunas."""
    pads = [
        (0, -10, 7.2, 10.5, "#3E7048", "#5A9260"),
        (-8, -22, 6.2, 9.0, "#386842", "#528858"),
        (8, -24, 6.0, 8.8, "#3A6B44", "#558C5B"),
        (-1, -30, 5.4, 7.8, "#467A50", "#649C6A"),
        (-13, -34, 4.8, 6.8, "#42744C", "#609666"),
        (13, -36, 4.6, 6.5, "#42744C", "#609666"),
    ]
    for ox, oy, rx, ry, col_d, col_l in pads:
        px = bx + ox * scale
        py = by + oy * scale
        c.ellipse(layer, px, py, rx * scale, ry * scale, col_d)
        c.ellipse(layer, px - rx * 0.24 * scale, py - ry * 0.16 * scale, rx * 0.56 * scale, ry * 0.62 * scale, col_l, a=0.72)
    for tx, ty in [(-13, -41.5), (-1, -38.5), (13, -43.2)]:
        c.ellipse(layer, bx + tx * scale, by + ty * scale, 1.8 * scale, 2.4 * scale, "#DC4852")


def _agave_rosette(c: PlaceSceneCanvas, bx: float, by: float, scale: float, layer: str = "near_street") -> None:
    """Architectural blue-green Mexican agave rosette (two-tone sculpted sword blades!)."""
    blades = [
        (-22, -16, -8, -4, "#2F6668"),
        (22, -16, 8, -4, "#28585A"),
        (-15, -27, -5, -4, "#428486"),
        (15, -27, 5, -4, "#326B6E"),
        (-7, -34, -2, -4, "#52989A"),
        (7, -34, 2, -4, "#3E7E80"),
        (0, -38, 0, -4, "#66AEAE"),
    ]
    for tx, ty, bw, by_off, col in blades:
        c.path(
            layer,
            f"M{_r(bx + (bw - 3.6) * scale)},{_r(by + by_off * scale)}"
            f"Q{_r(bx + tx * 0.52 * scale)},{_r(by + ty * 0.62 * scale)},{_r(bx + tx * scale)},{_r(by + ty * scale)}"
            f"Q{_r(bx + tx * 0.42 * scale)},{_r(by + ty * 0.48 * scale)},{_r(bx + (bw + 3.6) * scale)},{_r(by + by_off * scale)}Z",
            fill=col,
        )


def _papel_picado_garland(c: PlaceSceneCanvas, x0: float, y0: float, cx: float, cy: float, x1: float, y1: float, flags: int = 10) -> None:
    """Festive perforated Mexican cut-paper papel picado banner string."""
    c.cable_quad("near_street", x0, y0, cx, cy, x1, y1, 0.9, "#3A2C30", steps=18)
    palette = ["#E84874", "#F4A628", "#2EA8B4", "#EC643E", "#8A56B2", "#4EB474"]
    for i in range(flags):
        t = (i + 0.5) / flags
        mt = 1.0 - t
        fx = mt * mt * x0 + 2 * mt * t * cx + t * t * x1
        fy = mt * mt * y0 + 2 * mt * t * cy + t * t * y1 + 1.0
        col = palette[i % len(palette)]
        fw, fh = 15.0, 12.2
        c.path(
            "near_street",
            f"M{_r(fx - fw * 0.5)},{_r(fy)}L{_r(fx + fw * 0.5)},{_r(fy)}"
            f"L{_r(fx + fw * 0.5)},{_r(fy + fh)}"
            f"L{_r(fx + fw * 0.25)},{_r(fy + fh - 2.4)}"
            f"L{_r(fx)},{_r(fy + fh)}"
            f"L{_r(fx - fw * 0.25)},{_r(fy + fh - 2.4)}"
            f"L{_r(fx - fw * 0.5)},{_r(fy + fh)}Z",
            fill=col,
            a=0.94,
        )
        c.poly(
            "near_street",
            [(fx, fy + 2.8), (fx + 3.2, fy + 5.8), (fx, fy + 8.8), (fx - 3.2, fy + 5.8)],
            "#FFF4DE",
            a=0.72,
        )


def _draw_sky_and_church(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 20, PLACE_VB_W, 180, grad=lin_grad(0, 20, 0, 200, "#EFA07C", "#FFE4B6", 0.0, 0.72))
    c.poly("sky_haze", [(262, 0), (424, 0), (518, 198), (326, 198)], grad=lin_grad(340, 0, 420, 198, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(538, 0), (656, 0), (724, 198), (596, 198)], grad=lin_grad(598, 0, 662, 198, "#FFD8B6", "#FFD8B6", 0.10, 0.0))
    c.cirrus_streak(224, 28, 194, 4.0, "#FFE4CA", 0.30)
    c.cirrus_streak(448, 42, 146, 3.0, "#FFF2DE", 0.24)
    c.cirrus_streak(688, 22, 182, 3.8, "#FCD8CA", 0.28)
    c.cirrus_streak(832, 34, 134, 3.2, "#FCD6C4", 0.24)
    c.cumulus_bank(164, 56, 214, 24, "#A088AA", "#DA989E", "#FDE0BA", a=0.42, seed=5)
    c.cumulus_bank(780, 50, 232, 26, "#967EA4", "#D09098", "#FCD8B2", a=0.42, seed=8)
    c.cumulus_bank(418, 66, 144, 18, "#ACA0BE", "#E4B2AC", "#FFE8C8", a=0.22, seed=13)
    for gx, gy_b, gs in [(364, 52, 0.72), (592, 44, 0.68), (642, 58, 0.56)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#4A3E52", a=0.52)
    # Quadratic-Bezier crescent moon (zero disc cutout!) & 16 stars
    c.path("lit_night", "M624.5,18.5Q615.0,25.5,625.5,32.5Q633.5,33.0,635.0,29.0Q624.0,30.0,624.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(624, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (108, 18), (264, 14), (424, 22), (546, 14), (748, 24), (882, 14), (352, 30), (506, 10),
        (678, 28), (192, 34), (468, 20), (818, 22), (308, 24), (582, 34), (446, 12), (710, 14),
    ]):
        c.ellipse("lit_night", sx, sy, 1.4 if i % 3 == 0 else 1.05, 1.4 if i % 3 == 0 else 1.05, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    c.path(
        "far_horizon",
        "M0,192Q120,164,268,176Q408,158,546,172Q710,152,856,166Q920,162,964,174L964,234L0,234Z",
        grad=lin_grad(480, 152, 480, 234, "#7C7894", "#504C66", 0.72, 0.90),
    )
    # ===== Raised San Juan Bautista Colonial Belltower & Glazed-Tile Cupola (clear above Papel Picado!) =====
    bx, by = 528.0, 128.0
    c.rect("mid_landmark", bx - 17, by - 36, 34, 142, grad=lin_grad(bx - 17, by, bx + 17, by, "#E8C086", "#B68854"))
    for bi_s in range(18):
        c.rect("mid_landmark", bx - 14 + _pseudo(bi_s, 3.3) * 20, by - 30 + _pseudo(bi_s, 7.1) * 90, 8.0, 3.2, "#F6D69E" if bi_s % 2 == 0 else "#9E7242", a=0.34, rx=0.4)
    for px_c in (bx - 15.5, bx + 12.5):
        c.rect("mid_landmark", px_c, by - 34, 3.0, 108, "#F8DEC0", a=0.30 if px_c < bx else 0.0)
    c.rect("mid_landmark", bx - 20, by - 39, 40, 4.8, "#C89862")
    c.arch_win("mid_landmark", bx - 6.5, by - 28, 13, 17, "#3C322E")
    c.arch_win("lit_night", bx - 5.2, by - 26.5, 10.4, 14.5, "#F2B24E", a=0.68)
    c.path("mid_landmark", f"M{_r(bx - 4.0)},{_r(by - 14)}Q{_r(bx)},{_r(by - 24)},{_r(bx + 4.0)},{_r(by - 14)}Z", fill="#D6A84E")
    c.ellipse("mid_landmark", bx, by + 2, 5.2, 5.2, "#3C322E")
    c.ellipse("lit_night", bx, by + 2, 4.0, 4.0, "#FFCA6A", a=0.88)
    c.path("mid_landmark", f"M{_r(bx - 13)},{_r(by - 39)}Q{_r(bx)},{_r(by - 64)},{_r(bx + 13)},{_r(by - 39)}Z", fill="#C65C42")
    for rib_b in (-5, 0, 5):
        c.beam("mid_landmark", bx + rib_b, by - 40, bx, by - 60, 0.7, "#E8866A" if rib_b < 0 else "#8A3624", a=0.52)
    c.rect("mid_landmark", bx - 1.0, by - 73, 2.0, 11, "#F0CE6E")
    c.rect("mid_landmark", bx - 4.2, by - 68, 8.4, 2.0, "#F0CE6E")
    # Adjacent glazed talavera dome raised CLEANLY above upper Papel Picado garland!
    dx, dy = bx - 46.0, 142.0
    c.rect("mid_landmark", dx - 22, dy - 8, 44, 98, "#E4C89E")
    for ar_d in (dx - 13, dx + 5):
        c.arch_win("mid_landmark", ar_d, dy - 2, 8.0, 12.0, "#46423E", a=0.68)
        c.arch_win("lit_night", ar_d + 1, dy - 1, 6.0, 10.0, "#F2AE44", a=0.78)
    c.path("mid_landmark", f"M{_r(dx - 20)},{_r(dy - 8)}Q{_r(dx)},{_r(dy - 36)},{_r(dx + 20)},{_r(dy - 8)}Z", fill="#E09E38")
    for rx_d in (-10, 0, 10):
        c.beam("mid_landmark", dx + rx_d, dy - 8, dx + rx_d * 0.16, dy - 30, 1.3, "#2C6E9E", a=0.78)
    c.ellipse("mid_landmark", dx, dy - 31, 2.4, 2.4, "#F0CE6A")

    # Distant garden greenery ridge behind the plaza
    c.path("far_horizon", "M0,234L0,196Q180,178,360,192Q540,176,740,190Q880,180,964,192L964,234Z", fill="#345640", a=0.88)

    # ===== Jardín Hidalgo Ornate Wrought-Iron Kiosco Bandstand (x=408, emerald dome!) =====
    kx, ky = 408.0, 230.0
    c.rect("mid_landmark", kx - 30, ky - 14, 60, 14, "#D2C6B4")
    c.rect("mid_landmark", kx - 32, ky - 17, 64, 3.4, "#ECE2D0")
    for ox_k in (-26, -15, -5, 5, 15, 26):
        c.rect("mid_landmark", kx + ox_k - 1.2, ky - 46, 2.4, 30, "#243430")
    c.rect("mid_landmark", kx - 28, ky - 24, 56, 1.8, "#2A3E38")
    c.rect("mid_landmark", kx - 32, ky - 48, 64, 3.4, "#243430")
    c.path("mid_landmark", f"M{_r(kx - 34)},{_r(ky - 48)}Q{_r(kx)},{_r(ky - 74)},{_r(kx + 34)},{_r(ky - 48)}Z", grad=lin_grad(kx - 34, ky - 74, kx + 34, ky - 48, "#3B7E6C", "#1F4B40"))
    for rib_k in (-16, 0, 16):
        c.beam("mid_landmark", kx + rib_k, ky - 48, kx, ky - 70, 0.8, "#6BB09E" if rib_k < 0 else "#1B3E36", a=0.58)
    c.rect("mid_landmark", kx - 1.0, ky - 78, 2.0, 8.0, "#E6BE58")
    c.ellipse("mid_landmark", kx, ky - 79, 2.2, 2.2, "#F6D474")
    c.ellipse("lit_night", kx, ky - 36, 3.2, 3.6, "#FFF4CE", a=0.96)
    c.glow_halo(kx, ky - 36, 22, "#FFE69E", "#E88E38", 0.52)


def _draw_casa_azul(c: PlaceSceneCanvas) -> None:
    """ICONIC HERO: Cobalt-blue Casa Azul (Frida Kahlo Museum) courtyard wall!"""
    gy = c.ground_y
    ax, ay, aw, ah = 14.0, 120.0, 294.0, gy - 120.0
    # Tapered organic Italian cypress trees peeking behind Casa Azul's courtyard wall!
    for cpx, cph, cpw in [(ax + 36, 58, 9.5), (ax + 54, 42, 7.5)]:
        c.path(
            "far_horizon",
            f"M{_r(cpx)},{_r(ay - cph)}Q{_r(cpx + cpw * 0.65)},{_r(ay - cph * 0.65)},{_r(cpx + cpw)},{_r(ay - cph * 0.25)}"
            f"Q{_r(cpx + cpw * 0.9)},{_r(ay + 2)},{_r(cpx)},{_r(ay + 2)}"
            f"Q{_r(cpx - cpw * 0.9)},{_r(ay + 2)},{_r(cpx - cpw)},{_r(ay - cph * 0.25)}"
            f"Q{_r(cpx - cpw * 0.65)},{_r(ay - cph * 0.65)},{_r(cpx)},{_r(ay - cph)}Z",
            fill="#244834",
        )
        c.path(
            "far_horizon",
            f"M{_r(cpx)},{_r(ay - cph)}Q{_r(cpx - cpw * 0.65)},{_r(ay - cph * 0.65)},{_r(cpx - cpw * 0.85)},{_r(ay - cph * 0.25)}"
            f"Q{_r(cpx - cpw * 0.3)},{_r(ay)},{_r(cpx - 1)},{_r(ay - cph * 0.12)}Z",
            fill="#3D6B4A",
            a=0.78,
        )
    # Slight shaded return wall
    c.poly("mid_architecture", [(ax + aw, ay), (ax + aw + 12, ay + 6), (ax + aw + 12, gy), (ax + aw, gy)], "#122C62")
    # Luminous rich cobalt-blue stucco w/ 120+ hash-scattered handmade limewash flecks!
    c.rect("mid_architecture", ax, ay, aw, ah, grad=lin_grad(ax, ay, ax + aw, ay, "#2258B0", "#163F88"))
    for i in range(120):
        px_m = ax + 4 + _pseudo(i, 2.3) * (aw - 22)
        py_m = ay + 8 + _pseudo(i, 5.9) * (ah - 30)
        c.rect("mid_architecture", px_m, py_m, 10 + (i % 5) * 4, 4.2, "#2E68C4" if i % 2 == 0 else "#153A7E", a=0.38, rx=1.0)
    # Iconic weathered brick-red base dado w/ subtle mortar flecks & terracotta coping cap!
    c.rect("mid_architecture", ax, gy - 18, aw, 18, "#9A342C")
    for i in range(36):
        c.rect("mid_architecture", ax + 4 + _pseudo(i, 7.1) * (aw - 14), gy - 16 + _pseudo(i, 9.4) * 12, 8.0, 2.8, "#B4463C" if i % 2 == 0 else "#7E2620", a=0.40, rx=0.4)
    c.rect("mid_architecture", ax - 3, ay - 4, aw + 6, 6.2, "#B24034")
    c.rect("mid_architecture", ax, ay + 2.2, aw, 4.5, "#0D2452", a=0.38)
    # Carved warm cedar double entry doors framed in brick-red trim
    dx, dw, dh = ax + 114, 52, 68
    c.rect("mid_architecture", dx - 5, gy - dh - 5, dw + 10, dh + 5, "#A83A30")
    c.rect("mid_architecture", dx, gy - dh, dw, dh, "#523226")
    c.rect("mid_architecture", dx + dw * 0.5 - 1.0, gy - dh, 2.0, dh, "#361E16")
    for panel_x in (dx + 5, dx + 29):
        c.rect("mid_architecture", panel_x, gy - dh + 8, 18, 22, "#643E2E", rx=0.8)
        c.rect("mid_architecture", panel_x, gy - dh + 36, 18, 24, "#643E2E", rx=0.8)
    c.ellipse("mid_architecture", dx + 22, gy - 32, 1.8, 1.8, "#E8C458")
    c.ellipse("mid_architecture", dx + 30, gy - 32, 1.8, 1.8, "#E8C458")
    # Emerald-green shuttered windows w/ brick-red trim, iron bars & warm interior glow
    for wx in (ax + 24, ax + 68, ax + 194, ax + 240):
        c.rect("mid_architecture", wx - 8.5, ay + 37, 4.8, 32, "#28664E", rx=0.6)
        c.rect("mid_architecture", wx + 25.6, ay + 37, 4.8, 32, "#28664E", rx=0.6)
        c.rect("mid_architecture", wx - 4, ay + 34, 30, 38, "#A83A30")
        c.rect("mid_architecture", wx, ay + 38, 22, 30, "#243648")
        c.rect("lit_night", wx + 1, ay + 39, 20, 28, "#FFD078", a=0.88)
        for bx_w in (wx + 6, wx + 11, wx + 16):
            c.rect("mid_architecture", bx_w, ay + 38, 1.1, 30, "#1D2832")
            c.rect("lit_night", bx_w, ay + 38, 1.1, 30, "#2C282C", a=0.85)
        c.rect("lit_night", wx + 1, ay + 52, 20, 1.2, "#2C282C", a=0.85)
    # Talavera ceramic blue-and-yellow tile border above door + plaque beside doors
    for ti in range(9):
        c.rect("mid_architecture", dx - 2 + ti * 6.2, gy - dh - 10.5, 5.4, 4.2, "#265EA8" if ti % 2 == 0 else "#F4C442", a=0.88, rx=0.4)
    c.rect("mid_architecture", dx - 28, ay + 46, 18, 12, "#F6F0E4", rx=1.2)
    c.rect("mid_architecture", dx - 26, ay + 48, 14, 8, "#265EA8", rx=0.6)
    c.rect("mid_architecture", dx - 23, ay + 50.5, 8, 3.0, "#F4C442")
    # Brass colonial lantern mounted above Casa Azul door
    c.rect("mid_architecture", dx + dw * 0.5 - 3.6, gy - dh - 18, 7.2, 9.0, "#2B2626", rx=0.8)
    c.rect("lit_night", dx + dw * 0.5 - 2.4, gy - dh - 16, 4.8, 5.6, "#FFF2B8")
    c.glow_halo(dx + dw * 0.5, gy - dh - 13, 20, "#FFD680", "#EA8838", 0.50)

    # ===== Asymmetrical Courtyard Nopal Cactus, Maguey Agave & SCALLOPED Bougainvillea =====
    _nopal_cactus(c, ax + 242, ay + 2, 0.94, layer="mid_architecture")
    _agave_rosette(c, ax + 92, ay + 2, 0.72, layer="mid_architecture")
    # Multi-cluster scalloped leafy vine tumbling naturally over Casa Azul's parapet!
    leaf_clusters = [
        (ax + 150, ay - 6, 56, 28, 6, 2, "#244A2F"),
        (ax + 188, ay + 2, 48, 28, 5, 6, "#2E5B39"),
        (ax + 206, ay + 20, 32, 26, 5, 9, "#366842"),
        (ax + 132, ay + 6, 34, 22, 5, 13, "#2A5435"),
    ]
    for cx_l, cy_l, w_l, h_l, lobes, seed, col in leaf_clusters:
        c.path("mid_architecture", _scallop_cloud_path(cx_l, cy_l, w_l, h_l, lobes=lobes, seed=seed), fill=col)
    # Organic scalloped magenta bougainvillea blossom clusters layered over the leaves!
    blossom_clusters = [
        (ax + 146, ay - 10, 26, 16, 5, 3, "#C63B74"),
        (ax + 178, ay - 6, 28, 18, 5, 7, "#E24E8A"),
        (ax + 196, ay + 8, 22, 16, 4, 11, "#D0407C"),
        (ax + 162, ay + 6, 20, 14, 4, 15, "#EE689A"),
        (ax + 208, ay + 24, 18, 14, 4, 19, "#E4548C"),
        (ax + 136, ay + 2, 16, 12, 4, 23, "#C83E76"),
        (ax + 184, ay - 12, 16, 10, 4, 27, "#F688B2"),
        (ax + 204, ay + 18, 12, 10, 3, 31, "#F480AE"),
    ]
    for cx_b, cy_b, w_b, h_b, lobes, seed, col in blossom_clusters:
        c.path("mid_architecture", _scallop_cloud_path(cx_b, cy_b, w_b, h_b, lobes=lobes, seed=seed), fill=col)


def _draw_colonial_right_and_fountain(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Right: Warm Saffron-Ochre & Terracotta-Rose Colonial Arcade =====
    sx, sy, sw, sh = 634.0, 124.0, 152.0, gy - 124.0
    c.rect("mid_architecture", sx, sy, sw, sh, grad=lin_grad(sx, sy, sx + sw, sy, "#ECC470", "#C89844"))
    for i in range(60):
        c.rect("mid_architecture", sx + 4 + _pseudo(i, 4.1) * (sw - 18), sy + 8 + _pseudo(i, 8.7) * (sh - 50), 10 + (i % 4) * 4, 3.8, "#F8D88A" if i % 2 == 0 else "#B88436", a=0.34, rx=0.8)
    c.cornice_dentils("mid_architecture", sx, sy - 2, sw, 5.2, "#F6ECDC", "#FFF8EE", "#5A3C22")
    # Talavera blue-and-gold Café El Jarocho geometric sign strip!
    c.rect("mid_architecture", sx + 22, gy - 54, 108, 7.6, "#24589E", rx=0.8)
    for ti in range(12):
        c.rect("mid_architecture", sx + 26 + ti * 8.4, gy - 51.6, 5.2, 2.8, "#F8E4A8" if ti % 2 == 0 else "#F2AE44", a=0.88, rx=0.4)
    for wx in (sx + 20, sx + 66, sx + 112):
        c.rect("mid_architecture", wx - 2.0, sy + 14.5, 26, 3.0, "#F4EAD8")
        c.rect("mid_architecture", wx + 8.5, sy + 12.8, 5.0, 4.0, "#FAF4EC")
        c.arch_win("mid_architecture", wx, sy + 18, 22, 30, "#2F424C")
        c.poly("mid_architecture", [(wx + 2, sy + 46), (wx + 11, sy + 20), (wx + 15, sy + 20), (wx + 6, sy + 46)], "#C4E2F0", a=0.22)
        c.rect("mid_architecture", wx + 10.5, sy + 18, 1.0, 30, "#EAE2D4", a=0.68)
        c.rect("mid_architecture", wx, sy + 32, 22, 1.0, "#EAE2D4", a=0.64)
        c.arch_win("lit_night", wx + 1.5, sy + 19.5, 19, 27, "#FFD278", a=0.90)
        c.rect("lit_night", wx + 10.5, sy + 19.5, 1.0, 27, "#4A3628")
        c.rect("lit_night", wx + 1.5, sy + 32, 19, 1.0, "#4A3628")
        # Wrought-iron balcony + geranium flower box
        c.rect("mid_architecture", wx - 3, sy + 42, 28, 2.0, "#2A2428")
        for rx_i in range(int(wx - 1), int(wx + 24), 4):
            c.rect("mid_architecture", rx_i, sy + 42, 1.0, 5.5, "#2A2428")
        c.rect("mid_architecture", wx, sy + 46, 22, 3.6, "#B85C42")
        c.ellipse("mid_architecture", wx + 11, sy + 44, 9.0, 2.6, "#3C6C44")
        c.ellipse("mid_architecture", wx + 7, sy + 43.2, 2.2, 1.8, "#E24E58")
        c.ellipse("mid_architecture", wx + 15, sy + 43.2, 2.2, 1.8, "#EE6A74")
    # Ground-floor shaded colonial portal arches w/ dark café mullions & hanging pendants!
    for px_a in (sx + 16, sx + 64, sx + 112):
        c.arch_win("mid_architecture", px_a, gy - 44, 34, 44, "#3A2C26")
        c.arch_win("lit_night", px_a + 2, gy - 42, 30, 42, "#FFD280", a=0.88)
        c.rect("lit_night", px_a + 16.4, gy - 42, 1.2, 42, "#4C362A", a=0.82)
        c.rect("lit_night", px_a + 2, gy - 22, 30, 1.2, "#4C362A", a=0.82)
        c.rect("lit_night", px_a + 16.4, gy - 42, 1.0, 9.0, "#3E2E26")
        c.poly("lit_night", [(px_a + 13, gy - 31), (px_a + 21, gy - 31), (px_a + 19, gy - 34), (px_a + 15, gy - 34)], "#8C422E")
        c.rect("mid_architecture", px_a - 2, gy - 44, 3.6, 44, "#F2E6D2")
        c.rect("mid_architecture", px_a + 32, gy - 44, 3.6, 44, "#F2E6D2")

    # Terracotta-rose neighbor corner shop w/ limewash patina & wrought-iron balconies
    rx, ry, rw, rh = 786.0, 114.0, 162.0, gy - 114.0
    c.rect("mid_architecture", rx, ry, rw, rh, grad=lin_grad(rx, ry, rx + rw, ry, "#D87868", "#B4564C"))
    for i in range(60):
        c.rect("mid_architecture", rx + 4 + _pseudo(i, 6.3) * (rw - 18), ry + 8 + _pseudo(i, 11.2) * (rh - 54), 10 + (i % 4) * 4, 3.8, "#E89282" if i % 2 == 0 else "#9E443C", a=0.34, rx=0.8)
    c.cornice_dentils("mid_architecture", rx, ry - 2, rw, 5.2, "#EFE2D0", "#FFF8EE", "#4C2828")
    for wx in (rx + 20, rx + 68, rx + 116):
        c.rect("mid_architecture", wx - 2, ry + 18, 24, 32, "#F2E6D4", rx=1.0)
        c.rect("mid_architecture", wx + 7.5, ry + 15.2, 5.0, 3.2, "#FAF4EC")
        c.rect("mid_architecture", wx, ry + 20, 20, 28, "#344450")
        c.poly("mid_architecture", [(wx + 2, ry + 46), (wx + 10, ry + 22), (wx + 14, ry + 22), (wx + 6, ry + 46)], "#C4E2F0", a=0.22)
        c.rect("mid_architecture", wx + 9.5, ry + 20, 1.0, 28, "#EAE2D4", a=0.68)
        c.rect("mid_architecture", wx, ry + 33, 20, 1.0, "#EAE2D4", a=0.64)
        c.rect("lit_night", wx + 1, ry + 21, 18, 26, "#FFD47E", a=0.90)
        c.rect("lit_night", wx + 9.5, ry + 21, 1.0, 26, "#4C322A")
        c.rect("lit_night", wx + 1, ry + 33, 18, 1.0, "#4C322A")
        c.rect("mid_architecture", wx - 4, ry + 45, 28, 2.0, "#2A2428")
        for rx_i in range(int(wx - 2), int(wx + 24), 4):
            c.rect("mid_architecture", rx_i, ry + 45, 1.0, 5.5, "#2A2428")
    c.scalloped_awning("mid_architecture", rx + 12, gy - 46, 138, 12, 10, "#2A848A", "#FAF2E2", "#282226")
    for ax_r in (rx + 18, rx + 82):
        c.arch_win("mid_architecture", ax_r, gy - 34, 52, 34, "#2F2626")
        c.arch_win("lit_night", ax_r + 2, gy - 32, 48, 32, "#FFD278", a=0.90)
        c.rect("lit_night", ax_r + 25.4, gy - 32, 1.2, 32, "#4C342A", a=0.80)
    # Warm brass lantern between the two colonial facades
    c.rect("mid_architecture", sx + sw - 3.5, gy - 58, 7.0, 8.8, "#2B2626", rx=0.8)
    c.rect("lit_night", sx + sw - 2.3, gy - 56, 4.6, 5.4, "#FFF2BA")
    c.glow_halo(sx + sw, gy - 53, 22, "#FFD680", "#EA8838", 0.52)

    # ===== Charming Striped-Awning Wooden Elote / Churro Cart =====
    cx, cy = 566.0, gy + 1.0
    c.rect("near_street", cx - 18, cy - 22, 36, 16, "#9C6440", rx=1.2)
    c.rect("near_street", cx - 18, cy - 22, 36, 4.2, "#C8945C")
    for wx_c in (cx - 10, cx + 10):
        c.ellipse("near_street", wx_c, cy - 4.0, 5.2, 5.2, "#46342A")
        c.ellipse("near_street", wx_c, cy - 4.0, 2.2, 2.2, "#C8A476")
    # Glass jar & golden elotes resting on cart top!
    c.rect("near_street", cx - 10, cy - 28, 6.0, 6.0, "#F2DC84", rx=1.0)
    c.rect("near_street", cx + 4, cy - 29, 7.0, 7.0, "#E4864A", rx=1.0)
    c.beam("near_street", cx - 16, cy - 22, cx - 16, cy - 42, 1.8, "#5A3C28")
    c.beam("near_street", cx + 16, cy - 22, cx + 16, cy - 42, 1.8, "#5A3C28")
    c.scalloped_awning("near_street", cx - 22, cy - 46, 44, 8.5, 6, "#E05A48", "#FAF2E2", "#2C2026")
    c.ellipse("lit_night", cx, cy - 36, 2.2, 2.2, "#FFF2B8")
    c.glow_halo(cx, cy - 36, 13, "#FFD882", "#EA8838", 0.50)


def _draw_fountain_grounded(c: PlaceSceneCanvas) -> None:
    """Sculpted tiered Coyoacán stone fountain drawn cleanly ABOVE cobblestones!"""
    fx, fy = 446.0, c.ground_y + 1.0
    c.ellipse("ground_surface", fx + 6, fy + 4, 56, 8.5, "#3A3034", a=0.22)  # soft cast shadow
    c.ellipse("ground_surface", fx, fy + 2, 54, 9.0, "#A89E94")
    c.ellipse("ground_surface", fx, fy - 2, 50, 7.2, "#C8BEB2")
    # Shimmering turquoise fountain pool!
    c.ellipse("ground_surface", fx, fy - 3, 44, 5.2, "#289CAE")
    c.wave_glint("ground_surface", fx - 12, fy - 3, 22, 1.0, "#D8FAFF", 0.68)
    c.wave_glint("ground_surface", fx + 14, fy - 2.5, 18, 0.9, "#E8FCFF", 0.60)
    # Carved pedestal & upper tiered basin
    c.rect("ground_surface", fx - 6.2, fy - 26, 12.4, 24, grad=lin_grad(fx - 6, fy, fx + 6, fy, "#E6DCD0", "#ABA094"))
    c.ellipse("ground_surface", fx, fy - 26, 20, 4.6, "#C4B9AC")
    c.ellipse("ground_surface", fx, fy - 27, 16, 2.8, "#34B2C2")
    c.rect("ground_surface", fx - 3.4, fy - 42, 6.8, 16, "#DFD5C8")
    c.ellipse("ground_surface", fx, fy - 43, 8.8, 2.6, "#B8ADA0")
    for sgn in (-1, 1):
        # Sculpted bronze Coyote silhouettes perched facing fountain crest!
        c.poly("ground_surface", [(fx + sgn * 18, fy - 4), (fx + sgn * 22, fy - 14), (fx + sgn * 17, fy - 20), (fx + sgn * 13, fy - 16), (fx + sgn * 14, fy - 4)], "#5C4A3A")
        c.ellipse("ground_surface", fx + sgn * 16.5, fy - 21, 2.6, 2.0, "#6E5846")
        c.path("ground_surface", f"M{_r(fx)},{_r(fy - 44)}Q{_r(fx + sgn * 10)},{_r(fy - 54)},{_r(fx + sgn * 15)},{_r(fy - 27)}Q{_r(fx + sgn * 9)},{_r(fy - 49)},{_r(fx)},{_r(fy - 42)}Z", fill="#E2FCFF", a=0.76)
        c.path("ground_surface", f"M{_r(fx + sgn * 15)},{_r(fy - 26)}Q{_r(fx + sgn * 28)},{_r(fy - 24)},{_r(fx + sgn * 32)},{_r(fy - 4)}Q{_r(fx + sgn * 24)},{_r(fy - 20)},{_r(fx + sgn * 13)},{_r(fy - 25)}Z", fill="#D8FAFF", a=0.68)
    c.ellipse("lit_night", fx, fy - 3, 38, 4.6, "#5CEEF2", a=0.38)


def _draw_cobbles_plants_and_banners(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== True Irregular Rounded Coyoacán River-Stone Cobblestones (EMPEDRADO — zero grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#B4A69E", "#726668"))
    cobble_palette = ["#C9BDB4", "#A49894", "#8E8280", "#C4AE9A", "#9B9092", "#B8A49A", "#7E7476"]
    for i in range(340):
        t = _pseudo(i, 7.9)
        cy_c = gy + 2.0 + (t ** 1.15) * 84.0
        scale = 0.56 + (cy_c - gy) / 86.0 * 0.94
        cx_c = 2.0 + _pseudo(i, 3.1) * 954.0
        rx_c = (4.6 + _pseudo(i, 11.3) * 4.4) * scale
        ry_c = (2.2 + _pseudo(i, 13.7) * 1.8) * scale
        col = cobble_palette[i % len(cobble_palette)]
        c.ellipse("ground_surface", cx_c, cy_c + ry_c * 0.35, rx_c, ry_c, "#382E30", a=0.16)
        c.ellipse("ground_surface", cx_c, cy_c, rx_c, ry_c, col, a=0.58)
        if i % 3 == 0:
            c.ellipse("ground_surface", cx_c - rx_c * 0.15, cy_c - ry_c * 0.25, rx_c * 0.55, ry_c * 0.36, "#F0E6DA", a=0.26)
    # Fallen magenta bougainvillea petals drifting beneath Casa Azul & arcade!
    for i in range(64):
        px_p = (24 + _pseudo(i, 2.7) * 280.0) if i < 40 else (640 + _pseudo(i, 5.3) * 280.0)
        py_p = gy + 1.0 + _pseudo(i, 9.1) * 26.0
        c.ellipse("ground_surface", px_p, py_p, 2.2, 1.1, "#D84884" if i % 2 == 0 else "#F07AA4", a=0.72)

    # Grounded stone fountain painted right on top of the cobblestones!
    _draw_fountain_grounded(c)

    # Vintage Coyoacán dark-iron colonial park globe lamps flanking Plaza Hidalgo
    for lx in (316, 614):
        c.rect("near_street", lx - 3.6, gy - 11, 7.2, 13, "#243430", rx=1.2)
        c.rect("near_street", lx - 1.9, gy - 54, 3.8, 44, "#2A3E38")
        c.ellipse("near_street", lx, gy - 56.5, 4.4, 5.0, "#FAF4DE")
        c.glow_halo(lx, gy - 56.5, 22, "#FFE8A8", "#E89638", 0.56)
        c.ellipse("lit_night", lx, gy - 56.5, 4.0, 4.6, "#FFF8DC", a=0.98)
        c.ellipse("lit_night", lx, gy + 16, 42, 9.0, grad=rad_grad(lx, gy + 16, 42, "#FFDC94", "#E88E38", 0.24, 0.0))

    # Terracotta potted AGAVE & NOPAL right in front of Casa Azul & arcade!
    for px_p, kind in [(56.0, "agave"), (274.0, "nopal"), (892.0, "agave")]:
        c.poly("near_street", [(px_p - 12, gy - 14), (px_p + 12, gy - 14), (px_p + 8.5, gy + 1), (px_p - 8.5, gy + 1)], "#C46244")
        c.rect("near_street", px_p - 13.5, gy - 16.5, 27, 3.6, "#D87454", rx=0.8)
        if kind == "agave":
            _agave_rosette(c, px_p, gy - 15, 0.92, layer="near_street")
        else:
            _nopal_cactus(c, px_p, gy - 15, 0.65, layer="near_street")

    # Terracotta-sidewalk bistro table w/ espresso cups + subtle colonial plaza bench
    c.rect("near_street", 834, gy - 13, 18, 2.2, "#EFE6D8", rx=0.6)
    c.rect("near_street", 842, gy - 11, 2.0, 11, "#2F2A30")
    c.rect("near_street", 838, gy - 1, 10, 2.0, "#2F2A30")
    c.rect("near_street", 839, gy - 15.8, 3.0, 2.8, "#FAF2E6", rx=0.4)
    c.rect("near_street", 845, gy - 15.4, 2.8, 2.4, "#FAF2E6", rx=0.4)

    # Warm lush courtyard shade tree shifted slightly right so left globe lamp breathes!
    c.botanical_tree(
        tx=354,
        gy=gy + 2,
        height=152,
        crown_rx=48,
        crown_ry=38,
        deep_col="#2A4C38",
        mid_col="#467248",
        hi_col="#7E9E56",
        rim_col="#F2C87A",
        bark_dark="#4A3830",
        bark_lit="#866C5A",
        seed=4,
        bounce_glow=True,
    )
    # Soft warm evening firefly sparkles twinkling around Kiosco & fountain rim at Blue Hour
    for fx_s, fy_s in [(386, gy - 32), (424, gy - 28), (470, gy - 36), (414, gy - 54), (484, gy - 24), (506, gy - 34), (376, gy - 44), (456, gy - 18)]:
        c.ellipse("lit_night", fx_s, fy_s, 1.35, 1.35, "#FFF4C0", a=0.86)
    # Festive perforated PAPEL PICADO garlands draped gracefully below belltower arch!
    _papel_picado_garland(c, 294, 134, 464, 152, 636, 132, flags=11)
    _papel_picado_garland(c, 304, 160, 464, 174, 636, 156, flags=9)


def build_coyoacan() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="mx/cdmx/coyoacan",
        name="Coyoacán",
        subtitle="Casa Azul · Jardín Hidalgo · CDMX",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_church(c)
    _draw_casa_azul(c)
    _draw_colonial_right_and_fountain(c)
    _draw_cobbles_plants_and_banners(c)
    return c.to_scene_dict()
