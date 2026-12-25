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

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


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
    c.cirrus_streak(224, 30, 194, 4.0, "#FFE4CA", 0.30)
    c.cirrus_streak(688, 24, 182, 3.8, "#FCD8CA", 0.28)
    c.cumulus_bank(164, 58, 214, 24, "#A088AA", "#DA989E", "#FDE0BA", a=0.40, seed=5)
    c.cumulus_bank(780, 52, 232, 26, "#967EA4", "#D09098", "#FCD8B2", a=0.40, seed=8)

    c.path(
        "far_horizon",
        "M0,192Q120,164,268,176Q408,158,546,172Q710,152,856,166Q920,162,964,174L964,234L0,234Z",
        grad=lin_grad(480, 152, 480, 234, "#7C7894", "#504C66", 0.72, 0.90),
    )
    # ===== Raised San Juan Bautista Colonial Belltower & Glazed-Tile Cupola (mid_landmark!) =====
    bx, by = 528.0, 146.0
    c.rect("mid_landmark", bx - 17, by - 36, 34, 124, grad=lin_grad(bx - 17, by, bx + 17, by, "#E8C086", "#B68854"))
    c.rect("mid_landmark", bx - 20, by - 39, 40, 4.8, "#C89862")
    # Belfry arched bell opening & bronze bell
    c.arch_win("mid_landmark", bx - 6.5, by - 28, 13, 17, "#3C322E")
    c.path("mid_landmark", f"M{_r(bx - 4.0)},{_r(by - 14)}Q{_r(bx)},{_r(by - 24)},{_r(bx + 4.0)},{_r(by - 14)}Z", fill="#D6A84E")
    # Subtle rose window below belfry
    c.ellipse("mid_landmark", bx, by + 2, 5.2, 5.2, "#3C322E")
    c.ellipse("lit_night", bx, by + 2, 4.0, 4.0, "#FFCA6A", a=0.88)
    # Terracotta lantern cupola + golden cross finial
    c.path("mid_landmark", f"M{_r(bx - 13)},{_r(by - 39)}Q{_r(bx)},{_r(by - 64)},{_r(bx + 13)},{_r(by - 39)}Z", fill="#C65C42")
    c.rect("mid_landmark", bx - 1.0, by - 73, 2.0, 11, "#F0CE6E")
    c.rect("mid_landmark", bx - 4.2, by - 68, 8.4, 2.0, "#F0CE6E")
    # Adjacent glazed talavera dome
    dx, dy = bx - 46.0, 166.0
    c.rect("mid_landmark", dx - 22, dy - 8, 44, 76, "#E4C89E")
    c.path("mid_landmark", f"M{_r(dx - 20)},{_r(dy - 8)}Q{_r(dx)},{_r(dy - 36)},{_r(dx + 20)},{_r(dy - 8)}Z", fill="#E09E38")
    for rx_d in (-10, 0, 10):
        c.beam("mid_landmark", dx + rx_d, dy - 8, dx + rx_d * 0.16, dy - 30, 1.3, "#2C6E9E", a=0.76)
    c.ellipse("mid_landmark", dx, dy - 31, 2.4, 2.4, "#F0CE6A")

    # Distant garden greenery ridge behind the plaza
    c.path("far_horizon", "M0,234L0,196Q180,178,360,192Q540,176,740,190Q880,180,964,192L964,234Z", fill="#345640", a=0.88)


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
    # Luminous rich cobalt-blue stucco!
    c.rect("mid_architecture", ax, ay, aw, ah, grad=lin_grad(ax, ay, ax + aw, ay, "#2258B0", "#163F88"))
    for px_m, py_m, pw_m, ph_m, col_m in [
        (ax + 18, ay + 24, 42, 16, "#2E68C4"),
        (ax + 148, ay + 18, 52, 14, "#1C4B9A"),
        (ax + 228, ay + 36, 44, 18, "#2960BA"),
        (ax + 68, ay + 64, 38, 12, "#1A448E"),
    ]:
        c.rect("mid_architecture", px_m, py_m, pw_m, ph_m, col_m, a=0.45, rx=2.0)
    # Iconic weathered brick-red base dado & terracotta coping cap!
    c.rect("mid_architecture", ax, gy - 18, aw, 18, "#9A342C")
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
    # Blue-and-brick-red barred garden windows with warm golden evening glow
    for wx in (ax + 24, ax + 68, ax + 194, ax + 240):
        c.rect("mid_architecture", wx - 4, ay + 34, 30, 38, "#A83A30")
        c.rect("mid_architecture", wx, ay + 38, 22, 30, "#243648")
        c.rect("lit_night", wx + 1, ay + 39, 20, 28, "#FFD078", a=0.88)
        for bx_w in (wx + 6, wx + 11, wx + 16):
            c.rect("mid_architecture", bx_w, ay + 38, 1.1, 30, "#1D2832")
            c.rect("lit_night", bx_w, ay + 38, 1.1, 30, "#2C282C", a=0.85)
        c.rect("lit_night", wx + 1, ay + 52, 20, 1.2, "#2C282C", a=0.85)
    # Talavera ceramic blue-and-yellow street plaque beside doors
    c.rect("mid_architecture", dx - 28, ay + 46, 18, 12, "#F6F0E4", rx=1.2)
    c.rect("mid_architecture", dx - 26, ay + 48, 14, 8, "#265EA8", rx=0.6)
    c.rect("mid_architecture", dx - 23, ay + 50.5, 8, 3.0, "#F4C442")
    # Brass colonial lantern mounted above Casa Azul door
    c.rect("mid_architecture", dx + dw * 0.5 - 3.6, gy - dh - 18, 7.2, 9.0, "#2B2626", rx=0.8)
    c.rect("lit_night", dx + dw * 0.5 - 2.4, gy - dh - 16, 4.8, 5.6, "#FFF2B8")
    c.glow_halo(dx + dw * 0.5, gy - dh - 13, 20, "#FFD680", "#EA8838", 0.50)

    # ===== Asymmetrical Courtyard Nopal Cactus & SCALLOPED Cascading Bougainvillea (ZERO polka dots!) =====
    _nopal_cactus(c, ax + 242, ay + 2, 0.94, layer="mid_architecture")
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
    c.cornice_dentils("mid_architecture", sx, sy - 2, sw, 5.2, "#F6ECDC", "#FFF8EE", "#5A3C22")
    for wx in (sx + 20, sx + 66, sx + 112):
        c.arch_win("mid_architecture", wx, sy + 18, 22, 30, "#2F424C")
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

    # Terracotta-rose neighbor corner shop w/ wrought-iron balconies
    rx, ry, rw, rh = 786.0, 114.0, 162.0, gy - 114.0
    c.rect("mid_architecture", rx, ry, rw, rh, grad=lin_grad(rx, ry, rx + rw, ry, "#D87868", "#B4564C"))
    c.cornice_dentils("mid_architecture", rx, ry - 2, rw, 5.2, "#EFE2D0", "#FFF8EE", "#4C2828")
    for wx in (rx + 20, rx + 68, rx + 116):
        c.rect("mid_architecture", wx - 2, ry + 18, 24, 32, "#F2E6D4", rx=1.0)
        c.rect("mid_architecture", wx, ry + 20, 20, 28, "#344450")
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
        c.path(
            "ground_surface",
            f"M{_r(fx)},{_r(fy - 44)}Q{_r(fx + sgn * 10)},{_r(fy - 54)},{_r(fx + sgn * 15)},{_r(fy - 27)}"
            f"Q{_r(fx + sgn * 9)},{_r(fy - 49)},{_r(fx)},{_r(fy - 42)}Z",
            fill="#E2FCFF",
            a=0.74,
        )
        c.path(
            "ground_surface",
            f"M{_r(fx + sgn * 15)},{_r(fy - 26)}Q{_r(fx + sgn * 28)},{_r(fy - 24)},{_r(fx + sgn * 32)},{_r(fy - 4)}"
            f"Q{_r(fx + sgn * 24)},{_r(fy - 20)},{_r(fx + sgn * 13)},{_r(fy - 25)}Z",
            fill="#D8FAFF",
            a=0.66,
        )
    c.ellipse("lit_night", fx, fy - 3, 38, 4.6, "#5CEEF2", a=0.38)


def _draw_cobbles_plants_and_banners(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Hand-Laid Irregular Volcanic Adoquín Cobblestone Plaza (ZERO uniform brick grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#B8ACA6", "#7E7274"))
    cobble_palette = ["#C9BDB4", "#AFA29D", "#9B8F8E", "#C1AE9E", "#A4999B", "#B9A9A2"]
    for row in range(6):
        ry = gy + 2 + row * 14.0
        rh = 11.2 + (row * 0.45)
        rx = -18.0 + ((row * 29) % 34)
        idx = row * 11
        while rx < PLACE_VB_W + 20:
            rw = 24.0 + ((idx * 17) % 24) + row * 3.0
            skew = ((idx % 5) - 2) * 2.2
            col = cobble_palette[idx % len(cobble_palette)]
            c.poly(
                "ground_surface",
                [(rx + skew, ry), (rx + rw - 2.4, ry + 0.6), (rx + rw - 1.0 - skew, ry + rh), (rx + 1.4, ry + rh - 0.5)],
                col,
                a=0.68,
            )
            rx += rw + 2.2
            idx += 1

    # Grounded stone fountain painted right on top of the cobblestones!
    _draw_fountain_grounded(c)

    # Terracotta potted AGAVE & NOPAL right in front of Casa Azul & arcade!
    for px_p, kind in [(56.0, "agave"), (274.0, "nopal"), (892.0, "agave")]:
        c.poly("near_street", [(px_p - 12, gy - 14), (px_p + 12, gy - 14), (px_p + 8.5, gy + 1), (px_p - 8.5, gy + 1)], "#C46244")
        c.rect("near_street", px_p - 13.5, gy - 16.5, 27, 3.6, "#D87454", rx=0.8)
        if kind == "agave":
            _agave_rosette(c, px_p, gy - 15, 0.92, layer="near_street")
        else:
            _nopal_cactus(c, px_p, gy - 15, 0.65, layer="near_street")

    # Warm lush courtyard shade tree left of plaza
    c.botanical_tree(
        tx=344,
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
