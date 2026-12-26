"""#017 Mexico City (CDMX), Mexico — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x high-altitude Paseo de la Reforma editorial craft:
  - Crisp Valley of Mexico golden-apricot & rose-coral sunset fading into deep twilight indigo
  - Unmistakable twin snow-capped volcanoes on the eastern horizon: POPOCATÉPETL (with delicate
    curling volcanic plume!) & IZTACCÍHUATL (the sleeping mountain ridge!)
  - Multi-plane Mexico City skyline: unmistakable teal-glass stepped TORRE LATINOAMERICANA w/
    antenna spire, faceted modern Reforma glass towers w/ sunset rim-light, and the glowing
    orange-gold ceramic dome of PALACIO DE BELLAS ARTES!
  - Star hero landmark centered on Paseo de la Reforma:
    * EL ÁNGEL DE LA INDEPENDENCIA (grand stepped granite plinth, corner bronze pedestals,
      fluted Corinthian marble column w/ gilded capital, gleaming winged golden Victory statue
      raising her laurel wreath, dramatic twilight uplights & marigold glorieta ring!)
  - Iconic spring JACARANDA trees in luminous violet-lilac billowing Bezier canopies flanking
    the boulevard, carpeting the volcanic-stone sidewalk & asphalt in fallen purple petals!
  - Porfirian cream-cantera Belle Époque mansion (left) & terracotta-rose CDMX bookshop loft
    (right), classic CDMX pink-and-white taxi cruising past the glorieta, ornate Reforma
    double-globe lamps, and crisp crosswalk bars (ZERO uniform brick grid!).
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _draw_sky_and_volcanoes(c: PlaceSceneCanvas) -> None:
    # Crisp high-altitude rose-apricot Valley of Mexico sunset w/ double shafts, moon & stars
    c.rect("sky_haze", 0, 22, PLACE_VB_W, 178, grad=lin_grad(0, 22, 0, 200, "#E48D88", "#FFE2B2", 0.0, 0.72))
    c.poly("sky_haze", [(248, 0), (412, 0), (508, 198), (312, 198)], grad=lin_grad(330, 0, 412, 198, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(526, 0), (642, 0), (708, 198), (582, 198)], grad=lin_grad(584, 0, 646, 198, "#FFD8B6", "#FFD8B6", 0.10, 0.0))
    c.ellipse("sky_haze", 290, 146, 150, 150, grad=rad_grad(290, 146, 150, "#FFF2C8", "#F4A276", 0.38, 0.0))
    for cx, cy, cw, ch, col, al in [(180, 26, 198, 3.8, "#FFE4CE", 0.30), (430, 40, 142, 3.0, "#FFF2DE", 0.24), (642, 22, 186, 3.6, "#FCD4CC", 0.28), (824, 34, 136, 3.2, "#FCD8C4", 0.24)]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(166, 54, 224, 24, "#9A84AA", "#D6949C", "#FDE0BA", a=0.44, seed=2)
    c.cumulus_bank(776, 50, 242, 26, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.42, seed=9)
    c.cumulus_bank(412, 68, 138, 16, "#ACA0BE", "#E4B2AC", "#FFE8C8", a=0.22, seed=13)
    for gx, gy_b, gs in [(344, 54, 0.72), (558, 44, 0.68), (620, 58, 0.58)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#4A3E52", a=0.52)
    # Quadratic-Bezier crescent moon (zero disc cutout!) & 16 high-altitude CDMX stars
    c.path("lit_night", "M612.5,18.5Q603.0,25.5,613.5,32.5Q621.5,33.0,623.0,29.0Q612.0,30.0,612.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(612, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (108, 18), (264, 14), (424, 22), (546, 14), (748, 24), (882, 14), (352, 30), (506, 10),
        (678, 28), (192, 34), (468, 20), (818, 22), (308, 24), (582, 34), (446, 12), (710, 14),
    ]):
        c.ellipse("lit_night", sx, sy, 1.4 if i % 3 == 0 else 1.05, 1.4 if i % 3 == 0 else 1.05, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # ===== Twin Iconic Volcanoes: IZTACCÍHUATL & POPOCATÉPETL =====
    # Distant misty Sierra Ajusco base ridge
    c.path(
        "far_horizon",
        "M0,188Q110,162,226,170Q360,152,482,166Q640,148,790,158Q896,150,964,166L964,200L0,200Z",
        fill="#7E7E9C",
        a=0.62,
    )
    # IZTACCÍHUATL (left-center behind skyline — recumbent undulating silhouette)
    c.path(
        "far_horizon",
        "M218,186Q256,152,292,138Q316,130,336,142Q362,126,386,126Q408,128,430,144Q456,154,484,186Z",
        grad=lin_grad(350, 124, 350, 186, "#828AA8", "#58607C"),
    )
    c.path(
        "far_horizon",
        "M292,138Q316,130,336,142Q362,126,386,126Q402,128,412,138Q392,136,374,142Q354,136,336,148Q314,142,292,146Z",
        fill="#FAF4F8",
        a=0.86,
    )
    # POPOCATÉPETL (right-center iconic symmetrical stratovolcano + curling steam plume!)
    px, py = 678.0, 96.0
    # Gentle curling volcanic plume drifting northeast
    c.path(
        "sky_haze",
        f"M{_r(px + 2)},{_r(py - 1)}Q{_r(px + 18)},{_r(py - 14)},{_r(px + 38)},{_r(py - 18)}"
        f"Q{_r(px + 60)},{_r(py - 22)},{_r(px + 78)},{_r(py - 14)}"
        f"Q{_r(px + 54)},{_r(py - 12)},{_r(px + 34)},{_r(py - 8)}"
        f"Q{_r(px + 16)},{_r(py - 2)},{_r(px + 2)},{_r(py - 1)}Z",
        fill="#FFF6EE",
        a=0.56,
    )
    c.poly("far_horizon", [(px - 118, 224), (px - 12, py), (px + 12, py), (px + 124, 224)], "#646C8C")
    # Sunward warm left cone facet + cool indigo right shadow facet
    c.poly("far_horizon", [(px - 118, 224), (px - 12, py), (px + 2, py), (px - 16, 224)], "#8E8EA8", a=0.72)
    c.poly("far_horizon", [(px + 2, py), (px + 12, py), (px + 124, 224), (px - 16, 224)], "#4A5270", a=0.68)
    # Snow-cap couloirs on Popocatépetl!
    c.path(
        "far_horizon",
        f"M{_r(px - 36)},{_r(py + 30)}L{_r(px - 12)},{_r(py)}L{_r(px + 12)},{_r(py)}L{_r(px + 38)},{_r(py + 30)}"
        f"L{_r(px + 18)},{_r(py + 22)}L{_r(px + 4)},{_r(py + 34)}L{_r(px - 10)},{_r(py + 20)}L{_r(px - 22)},{_r(py + 28)}Z",
        fill="#FCF6F4",
        a=0.90,
    )
    c.path(
        "far_horizon",
        f"M{_r(px + 2)},{_r(py)}L{_r(px + 12)},{_r(py)}L{_r(px + 38)},{_r(py + 30)}L{_r(px + 18)},{_r(py + 22)}L{_r(px + 4)},{_r(py + 34)}Z",
        fill="#C6C6DE",
        a=0.58,
    )
    # Soft warm valley atmospheric haze veiling the base of the volcanoes down to ground line
    c.rect("far_horizon", 0, 148, PLACE_VB_W, 86, grad=lin_grad(0, 148, 0, 234, "#FCE2CC", "#F6C8AC", 0.0, 0.44))


def _in_jacaranda(x: float, y: float) -> bool:
    # Exact crown ellipse centers: gy+2 - height + crown_ry*0.75 (218, 118) & (734, 116)
    for jx, jy, rx, ry in ((218.0, 120.0, 62.0, 52.0), (734.0, 118.0, 64.0, 54.0)):
        if ((x - jx) / rx) ** 2 + ((y - jy) / ry) ** 2 <= 1.08:
            return True
    return False


def _draw_cdmx_skyline(c: PlaceSceneCanvas) -> None:
    """Multi-plane Paseo de la Reforma & Centro skyline grounded solidly at gy = 232!"""
    base_y = c.ground_y + 2.0
    # ===== Plane 1: Far misty indigo-slate towers (grounded all the way behind boulevard!) =====
    far_towers = [
        (132, 34, 94), (170, 26, 106), (200, 32, 90), (236, 28, 118), (272, 38, 100),
        (398, 28, 72), (430, 26, 62), (506, 26, 68), (534, 24, 82),
        (554, 30, 106), (590, 28, 124), (626, 36, 98), (694, 34, 110), (734, 28, 96), (766, 36, 114),
    ]
    for tx, tw, th in far_towers:
        c.rect("far_horizon", tx, base_y - th, tw, th, "#58607E", a=0.74)
        c.rect("far_horizon", tx, base_y - th, 2.0, th, "#FAD2B2", a=0.35)
        for wy in range(int(base_y - th + 8), int(base_y - 10), 10):
            for wx_t in range(int(tx + 4), int(tx + tw - 5), 6):
                if (wx_t + wy) % 3 != 0 and not _in_jacaranda(wx_t + 1.5, wy + 1.3):
                    c.rect("lit_night", wx_t, wy, 3.0, 2.6, "#FFD988" if (wx_t % 4 != 0) else "#A8DCE8", a=0.52)

    # Soft tree-lined Reforma mid-distance parkway belt grounding the skyline!
    c.path(
        "far_horizon",
        f"M0,{base_y}L0,{base_y - 20}Q70,{base_y - 30},140,{base_y - 20}Q240,{base_y - 28},320,{base_y - 18}"
        f"Q420,{base_y - 26},520,{base_y - 18}Q630,{base_y - 28},740,{base_y - 20}Q860,{base_y - 26},964,{base_y - 18}L964,{base_y}Z",
        fill="#3B5650",
        a=0.88,
    )
    # Distant smaller blooming jacaranda accents along Paseo de la Reforma behind the Ángel
    for jx, jy, jr in [(262, base_y - 22, 16), (412, base_y - 20, 14), (546, base_y - 20, 15), (696, base_y - 22, 17)]:
        c.ellipse("far_horizon", jx, jy, jr, jr * 0.65, "#8E68B6", a=0.72)
        c.ellipse("far_horizon", jx - jr * 0.25, jy - jr * 0.2, jr * 0.65, jr * 0.42, "#B894DE", a=0.62)

    # ===== Plane 2: Iconic TORRE LATINOAMERICANA (left-center hero skyscraper!) =====
    tlx, tlw, tly = 294.0, 32.0, 86.0
    c.rect("far_horizon", tlx, tly + 36, tlw, base_y - (tly + 36), grad=lin_grad(tlx, tly, tlx + tlw, tly, "#6AA0A8", "#3B6472"))
    # First mid-century setback
    c.rect("far_horizon", tlx + 3.5, tly + 14, tlw - 7.0, 22, "#548692")
    # Upper observation terrace setback & spire base
    c.rect("far_horizon", tlx + 7.5, tly + 2, tlw - 15.0, 12, "#78ABB2")
    # Signature silver-and-red broadcast antenna spire!
    c.rect("far_horizon", tlx + tlw * 0.5 - 1.4, tly - 24, 2.8, 26, "#DAE2E6")
    c.rect("far_horizon", tlx + tlw * 0.5 - 1.2, tly - 24, 2.4, 7, "#DC564A")
    c.ellipse("lit_night", tlx + tlw * 0.5, tly - 25.5, 2.4, 2.4, "#FF5244", a=0.92)
    c.glow_halo(tlx + tlw * 0.5, tly - 25.5, 11, "#FF6E58", "#E84434", 0.50)
    # Crisp horizontal teal ribbon bands across Torre Latino
    for wy in range(int(tly + 40), int(base_y - 4), 6):
        c.rect("far_horizon", tlx + 2, wy, tlw - 4, 2.6, "#9CC8CC", a=0.45)
        if wy % 12 == 4:
            c.rect("lit_night", tlx + 3, wy + 0.3, tlw - 6, 2.0, "#FFE096", a=0.72)

    # ===== Plane 2: Modern Faceted Reforma Glass Skyscrapers (Torre Mayor / Torre BBVA!) =====
    # Torre Reforma / BBVA (right of Ángel)
    rx, rw, ry = 562.0, 34.0, 82.0
    c.rect("far_horizon", rx, ry, rw, base_y - ry, grad=lin_grad(rx, ry, rx + rw, ry, "#7892AA", "#3E546E"))
    c.poly("far_horizon", [(rx, ry), (rx + rw, ry - 12), (rx + rw, ry), (rx, ry)], "#8FA8BE")  # slanted crown
    for dy in range(int(ry + 6), int(base_y - 8), 10):
        c.beam("far_horizon", rx + 1, dy, rx + rw - 1, dy + 10, 0.9, "#A8C6D8", a=0.32)
        c.beam("far_horizon", rx + rw - 1, dy, rx + 1, dy + 10, 0.9, "#A8C6D8", a=0.32)
        if dy % 20 == 8 and not _in_jacaranda(rx + 14, dy + 4):
            c.rect("lit_night", rx + 4, dy + 2, 10, 3.0, "#FFE49C", a=0.78)
            c.rect("lit_night", rx + 18, dy + 5, 11, 3.0, "#B8E8F4", a=0.62)
    # Taller sunlit glass neighbor slightly right
    r2x, r2w, r2y = 602.0, 28.0, 96.0
    c.rect("far_horizon", r2x, r2y, r2w, base_y - r2y, grad=lin_grad(r2x, r2y, r2x + r2w, r2y, "#8498B0", "#465872"))
    c.rect("far_horizon", r2x, r2y, 2.0, base_y - r2y, "#FFE0BC", a=0.45)
    for dy in range(int(r2y + 8), int(base_y - 6), 8):
        if not _in_jacaranda(r2x + r2w * 0.5, dy + 1.1):
            c.rect("lit_night", r2x + 4, dy, r2w - 8, 2.2, "#FFD888" if (dy % 16 == 0) else "#A8D8EA", a=0.58)

    # ===== PALACIO DE BELLAS ARTES glowing ceramic dome & white marble wings (grounded!) =====
    bx, by = 362.0, 180.0
    c.rect("far_horizon", bx - 36, by + 26, 72, base_y - (by + 26), "#ECE4D8")
    for cx_p in range(int(bx - 30), int(bx + 32), 10):
        c.rect("far_horizon", cx_p, by + 30, 4.0, base_y - (by + 30), "#CFC4B4")
    c.rect("far_horizon", bx - 22, by + 12, 44, 18, "#F4EEE4")
    c.path(
        "far_horizon",
        f"M{_r(bx - 18)},{_r(by + 12)}Q{_r(bx - 16)},{_r(by - 8)},{_r(bx)},{_r(by - 12)}"
        f"Q{_r(bx + 16)},{_r(by - 8)},{_r(bx + 18)},{_r(by + 12)}Z",
        grad=lin_grad(bx - 16, by, bx + 16, by, "#F29C38", "#C85A26"),
    )
    # Ribs & golden crest finial
    for rox in (-8, 0, 8):
        c.beam("far_horizon", bx + rox, by + 11, bx + rox * 0.2, by - 10, 1.0, "#FCE29E", a=0.65)
    c.rect("far_horizon", bx - 1.2, by - 18, 2.4, 7, "#F4C44E")
    c.ellipse("far_horizon", bx, by - 19, 2.6, 2.6, "#FFE688")
    c.glow_halo(bx, by - 2, 22, "#FFD078", "#E87A30", 0.34)


def _draw_angel_monument(c: PlaceSceneCanvas) -> None:
    """HERO LANDMARK: El Ángel de la Independencia centered on Paseo de la Reforma!"""
    gy = c.ground_y
    cx = 480.0
    # ===== Landscaped Glorieta Roundabout Base with Marigold (Cempasúchil) Border =====
    c.ellipse("mid_landmark", cx, gy - 2, 108, 7.5, "#8A8482")  # stone curb ring
    c.ellipse("mid_landmark", cx, gy - 3, 100, 6.2, "#3E6B48")  # lush roundabout lawn
    # Vibrant golden-orange cempasúchil marigold garland drawn ABOVE sidewalk in ground_surface!
    for i in range(21):
        ox = -90 + i * 9.0
        oy = (1.0 - (ox / 96.0) ** 2) * 3.8
        col = "#F4A42E" if (i % 2 == 0) else "#EC7826"
        c.ellipse("near_street", cx + ox, gy - 4.0 + oy * 0.4, 4.2, 2.5, col)

    # ===== Grand Stepped Granite Pedestal & Corner Allegorical Plinths =====
    c.rect("mid_landmark", cx - 44, gy - 6, 88, 6.5, grad=lin_grad(cx - 44, gy, cx + 44, gy, "#D8CFC0", "#9E968E"))
    c.rect("mid_landmark", cx - 34, gy - 14, 68, 8, grad=lin_grad(cx - 34, gy, cx + 34, gy, "#E4DCCE", "#A89E94"))
    # Main carved travertine pedestal block
    c.rect("mid_landmark", cx - 23, gy - 50, 46, 36, grad=lin_grad(cx - 23, gy - 50, cx + 23, gy - 50, "#F2EAE0", "#BDB2A6"))
    c.cornice_dentils("mid_landmark", cx - 23, gy - 50, 46, 5.2, "#E4DACB", "#FFF8EE", "#6E645C")
    # Dark bronze arched mausoleum door & carved frieze
    c.arch_win("mid_landmark", cx - 6, gy - 29, 12, 15, "#3E3632")
    c.rect("mid_landmark", cx - 18, gy - 41, 36, 5.2, "#D2C8B8")
    # Four seated bronze statue silhouettes framing the pedestal corners
    for sx_b in (cx - 28, cx + 28):
        c.rect("mid_landmark", sx_b - 5.5, gy - 20, 11, 6.2, "#C8BEB0")
        c.poly("mid_landmark", [(sx_b - 3.6, gy - 20), (sx_b - 2.4, gy - 29), (sx_b + 2.4, gy - 29), (sx_b + 3.6, gy - 20)], "#5A4A3A")
        c.ellipse("mid_landmark", sx_b, gy - 30.8, 2.2, 2.4, "#6A5642")

    # ===== Tall Fluted Corinthian Marble Column (3D Sunlit Left / Plum Right!) =====
    col_bot = gy - 50
    col_top = 64.0
    c.poly(
        "mid_landmark",
        [(cx - 9.2, col_bot), (cx - 7.0, col_top), (cx + 7.0, col_top), (cx + 9.2, col_bot)],
        grad=lin_grad(cx - 9.2, col_top, cx + 9.2, col_top, "#FAF2E6", "#B6A89E"),
    )
    # Subtle vertical Corinthian fluting ribs
    for fx in (-5.0, -1.6, 1.8, 5.0):
        c.beam("mid_landmark", cx + fx, col_bot - 2, cx + fx * 0.76, col_top + 4, 0.9, "#8C7E76", a=0.28)
    # Decorative bronze victory bands wrapping lower & mid column
    for by_band in (col_bot - 26, col_bot - 64):
        c.rect("mid_landmark", cx - 8.6, by_band, 17.2, 2.8, "#B89242")
    # Gilded Corinthian Capital & Observation Balcony
    c.poly("mid_landmark", [(cx - 12.2, col_top - 4), (cx + 12.2, col_top - 4), (cx + 9.4, col_top + 5), (cx - 9.4, col_top + 5)], "#E8C054")
    c.rect("mid_landmark", cx - 13.4, col_top - 8.5, 26.8, 4.5, "#F2ECE0")
    c.rect("mid_landmark", cx - 6.8, col_top - 15.5, 13.6, 7.2, "#D8CEBC")  # upper drum plinth

    # ===== THE GLEAMING GOLDEN WINGED VICTORY ("EL ÁNGEL"!) =====
    ax, ay = cx, col_top - 15.5
    # Flowing sunlit gold wings sweeping gracefully left & right!
    c.path(
        "mid_landmark",
        f"M{_r(ax - 1.5)},{_r(ay - 15)}Q{_r(ax - 14)},{_r(ay - 26)},{_r(ax - 22)},{_r(ay - 18)}"
        f"Q{_r(ax - 14)},{_r(ay - 14)},{_r(ax - 2)},{_r(ay - 8)}Z",
        grad=lin_grad(ax - 22, ay - 26, ax - 2, ay - 8, "#FFE884", "#C68C22"),
    )
    c.path(
        "mid_landmark",
        f"M{_r(ax + 1.5)},{_r(ay - 15)}Q{_r(ax + 14)},{_r(ay - 26)},{_r(ax + 22)},{_r(ay - 18)}"
        f"Q{_r(ax + 14)},{_r(ay - 14)},{_r(ax + 2)},{_r(ay - 8)}Z",
        grad=lin_grad(ax + 2, ay - 26, ax + 22, ay - 8, "#F8D258", "#B27A1E"),
    )
    # Draped golden figure, raised right arm holding laurel wreath!
    c.poly("mid_landmark", [(ax - 4.2, ay), (ax - 2.6, ay - 16), (ax + 2.6, ay - 16), (ax + 4.2, ay)], "#F8CA48")
    c.ellipse("mid_landmark", ax, ay - 19.2, 2.4, 2.8, "#FFE47C")
    c.beam("mid_landmark", ax + 1.6, ay - 15, ax + 7.2, ay - 24.5, 1.8, "#F8D458")  # raised arm
    c.ellipse("mid_landmark", ax + 8.0, ay - 26.2, 2.6, 2.6, "#FFE88A")  # golden laurel wreath!
    c.ellipse("mid_landmark", ax + 8.0, ay - 26.2, 1.2, 1.2, "#9C7828")
    # Warm golden architectural uplight halo glowing softly at Blue Hour!
    c.glow_halo(cx, ay - 14, 34, "#FFE894", "#EA9E32", 0.52)
    c.poly("lit_night", [(cx - 20, gy - 50), (cx - 10, col_top + 4), (cx + 10, col_top + 4), (cx + 20, gy - 50)], "#FFE296", a=0.22)
    c.glow_halo(cx, gy - 32, 32, "#FFD882", "#E88E34", 0.34)


def _draw_reforma_facades(c: PlaceSceneCanvas) -> None:
    """Left Porfirian Belle Époque cream-cantera mansion + right terracotta CDMX bookshop loft."""
    gy = c.ground_y
    # ===== Left: Porfirian Cream-Cantera Mansion & Café =====
    lx, ly, lw, lh = 16.0, 128.0, 174.0, gy - 128.0
    c.poly("mid_architecture", [(lx + lw, ly), (lx + lw + 10, ly + 5), (lx + lw + 10, gy), (lx + lw, gy)], "#B4A08E")
    c.rect("mid_architecture", lx, ly, lw, lh, grad=lin_grad(lx, ly, lx + lw, ly, "#F4EAD8", "#DACAB2"))
    # Hash-scattered weathered cantera ashlar stone texture patches!
    for i in range(64):
        c.rect("mid_architecture", lx + 4 + _pseudo(i, 2.1) * (lw - 18), ly + 8 + _pseudo(i, 5.7) * (lh - 54), 10 + (i % 4) * 4, 3.6, "#E6D8C0" if i % 2 == 0 else "#CAB8A0", a=0.36, rx=0.5)
    # Subtle warm stone tonal courses
    for py in range(int(ly) + 12, int(gy), 14):
        c.rect("mid_architecture", lx, py, lw, 1.0, "#B8A48C", a=0.28)
    # Mansard slate-charcoal crown + ornate oval dormers!
    c.poly("mid_architecture", [(lx - 4, ly + 2), (lx + 10, ly - 18), (lx + lw - 10, ly - 18), (lx + lw + 4, ly + 2)], "#3E4A56")
    for dx in (lx + 36, lx + 86, lx + 136):
        c.arch_win("mid_architecture", dx - 7, ly - 14, 14, 14, "#ECE0CC")
        c.arch_win("mid_architecture", dx - 5, ly - 12, 10, 10, "#384A54")
        c.arch_win("lit_night", dx - 4, ly - 11, 8, 8, "#FFD278", a=0.88)
    c.cornice_dentils("mid_architecture", lx, ly - 1, lw, 5.2, "#E8DCC8", "#FFF8EC", "#5A4A3E")
    # Tall shuttered Belle Époque French balcony windows w/ wrought-iron rails
    for wx in (lx + 16, lx + 56, lx + 96, lx + 136):
        c.rect("mid_architecture", wx - 3, ly + 18, 22, 30, "#EAE0CE", rx=1.0)
        c.rect("mid_architecture", wx - 1, ly + 20, 18, 26, "#364652")
        c.rect("mid_architecture", wx, ly + 21, 16, 24, "#FCD894", a=0.45)
        c.rect("lit_night", wx, ly + 21, 16, 24, "#FFCA6A", a=0.90)
        c.rect("lit_night", wx + 7.5, ly + 21, 1.2, 24, "#4C3A32")
        c.rect("lit_night", wx, ly + 32, 16, 1.2, "#4C3A32")
        # Wrought-iron balcony railing & terracotta geranium box
        c.rect("mid_architecture", wx - 4, ly + 42, 24, 2.0, "#2C282E")
        for rx in range(int(wx - 2), int(wx + 20), 4):
            c.rect("mid_architecture", rx, ly + 42, 1.0, 6.5, "#2C282E")
        c.rect("mid_architecture", wx - 2, ly + 46, 20, 4.0, "#B85C42")
        c.ellipse("mid_architecture", wx + 8, ly + 44, 9.5, 3.0, "#3E6E46")
        c.ellipse("mid_architecture", wx + 4, ly + 43, 2.4, 2.0, "#E24E58")
        c.ellipse("mid_architecture", wx + 12, ly + 43.2, 2.4, 2.0, "#EC6872")
    # Ground-floor coral-and-cream striped café awning & glowing shopfront arches!
    c.scalloped_awning("mid_architecture", lx + 10, gy - 44, 152, 12, 12, "#D85E48", "#FAF2E2", "#2C2026")
    for ax in (lx + 18, lx + 64, lx + 114):
        c.arch_win("mid_architecture", ax, gy - 32, 34, 32, "#2E2628")
        c.arch_win("lit_night", ax + 2, gy - 30, 30, 30, "#FFD27A", a=0.92)
        c.ellipse("lit_night", ax + 17, gy - 24, 2.4, 2.0, "#FFFCE4", a=0.92)
        c.rect("lit_night", ax + 6, gy - 12, 22, 6, "#5C3A2C", a=0.38)
        c.rect("lit_night", ax + 16.5, gy - 30, 1.2, 30, "#4C362E")
        c.rect("lit_night", ax + 2, gy - 16, 30, 1.2, "#4C362E")
    # ===== Right: Terracotta-Rose CDMX Corner Bookshop & Studio Loft =====
    rx, ry, rw, rh = 768.0, 122.0, 178.0, gy - 122.0
    c.poly("mid_architecture", [(rx - 10, ry + 5), (rx, ry), (rx, gy), (rx - 10, gy)], "#9E5246")
    c.rect("mid_architecture", rx, ry, rw, rh, grad=lin_grad(rx, ry, rx + rw, ry, "#D47864", "#B25C4A"))
    # Hash-scattered terracotta limewash patina patches
    for i in range(56):
        c.rect("mid_architecture", rx + 4 + _pseudo(i, 3.7) * (rw - 24), ry + 8 + _pseudo(i, 8.2) * (rh - 54), 12 + (i % 4) * 5, 4.0, "#E28E76" if i % 2 == 0 else "#9E4C3E", a=0.32, rx=1.0)
    c.cornice_dentils("mid_architecture", rx, ry - 1, rw, 5.0, "#EFE4D2", "#FFF8EE", "#4C2E2E")
    # Upper-floor arched loft windows & sunlit hanging bougainvillea!
    for wx in (rx + 18, rx + 60, rx + 102, rx + 140):
        c.arch_win("mid_architecture", wx, ry + 16, 22, 28, "#344450")
        c.arch_win("lit_night", wx + 1.5, ry + 17.5, 19, 25, "#FFD47E", a=0.90)
        c.rect("mid_architecture", wx + 10.5, ry + 16, 1.0, 28, "#EAE2D4", a=0.68)
        c.rect("mid_architecture", wx, ry + 30, 22, 1.0, "#EAE2D4", a=0.62)
        c.rect("lit_night", wx + 10.5, ry + 17.5, 1.0, 25, "#4A322C")
        c.rect("lit_night", wx + 1.5, ry + 30, 19, 1.0, "#4A322C")
    # Lush magenta bougainvillea tucked gracefully on upper bookshop wall (clear of Puesto de Flores!)
    c.path("mid_architecture", f"M{_r(rx + 6)},{_r(ry + 12)}Q{_r(rx + 28)},{_r(ry + 8)},{_r(rx + 26)},{_r(ry + 36)}Q{_r(rx + 16)},{_r(ry + 48)},{_r(rx + 4)},{_r(ry + 40)}Z", fill="#2E5838")
    for bx_v, by_v, r_v, col_v in [
        (rx + 12, ry + 16, 5.4, "#C63E74"), (rx + 22, ry + 20, 4.8, "#E45A8E"),
        (rx + 8, ry + 26, 5.0, "#E86694"), (rx + 18, ry + 32, 4.6, "#D2467E"), (rx + 12, ry + 40, 4.0, "#F07AA4"),
    ]:
        c.ellipse("mid_architecture", bx_v, by_v, r_v, r_v * 0.72, col_v)
    # Deep teal-and-cream striped bookshop awning & warm glowing display window
    c.scalloped_awning("mid_architecture", rx + 12, gy - 44, 152, 12, 12, "#2F6E76", "#FAF2E2", "#282226")
    c.rect("mid_architecture", rx + 18, gy - 32, 86, 32, "#2E2628")
    c.rect("lit_night", rx + 20, gy - 30, 82, 30, "#FFD47E", a=0.90)
    # Colorful book spine silhouettes visible inside warm bookshop window!
    for bi in range(11):
        bh_b = 11 + ((bi * 5) % 6)
        bcol = ["#C84B3E", "#387E8C", "#E8B63E", "#5A8454", "#8A568C"][bi % 5]
        c.rect("mid_architecture", rx + 24 + bi * 6.8, gy - 6 - bh_b, 5.2, bh_b, bcol, a=0.88)
        c.rect("lit_night", rx + 24 + bi * 6.8, gy - 6 - bh_b, 5.2, bh_b, bcol, a=0.55)
    # Cedar bookshop entrance door
    c.rect("mid_architecture", rx + 116, gy - 32, 26, 32, "#4E342A")
    c.rect("mid_architecture", rx + 120, gy - 28, 18, 16, "#3C4C56")
    c.rect("lit_night", rx + 120, gy - 28, 18, 16, "#FFD480", a=0.90)
    c.ellipse("mid_architecture", rx + 137, gy - 14, 1.4, 1.4, "#F2C858")
    # ===== Puesto de Flores (unobstructed marigold & rose corner flower stand at x=734..766!) =====
    fx_s = 734.0
    c.rect("near_street", fx_s, gy - 26, 28, 26, "#4A6654")
    c.rect("near_street", fx_s - 1, gy - 12, 30, 2.2, "#8C6244")
    c.scalloped_awning("near_street", fx_s - 3, gy - 32, 34, 6.2, 5, "#E04882", "#FAF4EC")
    for ox_b, f_col in [(4, "#F4A42E"), (10, "#EC7826"), (16, "#E85684"), (22, "#F6BE44")]:
        c.rect("near_street", fx_s + ox_b - 2, gy - 11, 5.2, 11, "#707880", rx=0.6)
        c.ellipse("near_street", fx_s + ox_b + 0.6, gy - 13.5, 3.8, 3.2, "#3E6B42")
        c.ellipse("near_street", fx_s + ox_b + 0.6, gy - 15.2, 2.8, 2.4, f_col)
        c.ellipse("near_street", fx_s + ox_b - 0.6, gy - 16.0, 1.0, 1.0, "#FFF4CE", a=0.72)


def _draw_jacarandas_taxi_and_avenue(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Organic Volcanic-Stone Sidewalk & Paseo de la Reforma Asphalt =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#C8BEB4", "#46424C"))
    # Pale basalt/cantera promenade sidewalk edge + hash-scattered volcanic recinto stones!
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 30, grad=lin_grad(0, gy, 0, gy + 28, "#DBD2C6", "#BFB4A8"))
    for i in range(280):
        c.rect("ground_surface", 2.0 + _pseudo(i, 3.1) * 954.0, gy + _pseudo(i, 7.3) * 26.0, 6.0 + (i % 5) * 3.0, 2.2, ["#ECE4D6", "#9E948A", "#C4B8AC", "#867E78"][i % 4], a=0.38, rx=0.6)
    for sx in range(48, 940, 64):
        c.beam("ground_surface", sx, gy - 2, sx - 10, gy + 28, 1.0, "#9E948A", a=0.32)
    # Raised granite curb shadow
    c.rect("ground_surface", 0, gy + 27, PLACE_VB_W, 4.5, "#6E6868")
    c.rect("ground_surface", 0, gy + 31.5, PLACE_VB_W, 56, grad=lin_grad(0, gy + 31, 0, 320, "#4B4854", "#34323E"))
    for i in range(260):
        c.rect("ground_surface", 2.0 + _pseudo(i, 5.1) * 954.0, gy + 33 + _pseudo(i, 9.7) * 52.0, 6.0 + (i % 4) * 3.2, 1.8, ["#64606E", "#2C2A34", "#565260"][i % 3], a=0.36, rx=0.5)
    # Crisp perspective painted crosswalk bars along Reforma!
    for cx_w in range(280, 690, 44):
        dx = (cx_w - 480.0) * 0.22
        c.poly("ground_surface", [(cx_w, gy + 38), (cx_w + 22, gy + 38), (cx_w + 26 + dx, gy + 66), (cx_w - 2 + dx, gy + 66)], "#EFE8DC", a=0.72)

    # ===== Classic CDMX Pink-and-White Taxi cruising gracefully past the Ángel! =====
    tx, ty = 634.0, gy + 36.0
    c.ellipse("ground_surface", tx, ty + 2.5, 29, 3.6, "#1E1A22", a=0.45)
    # Lower white body + signature CDMX Pantone magenta-pink hood & trunk!
    c.path(
        "ground_surface",
        f"M{_r(tx - 28)},{_r(ty - 2)}L{_r(tx - 26)},{_r(ty - 10)}Q{_r(tx - 22)},{_r(ty - 13)},{_r(tx - 14)},{_r(ty - 13)}"
        f"L{_r(tx - 8)},{_r(ty - 21)}L{_r(tx + 12)},{_r(ty - 21)}L{_r(tx + 18)},{_r(ty - 13)}"
        f"Q{_r(tx + 25)},{_r(ty - 13)},{_r(tx + 28)},{_r(ty - 8)}L{_r(tx + 28)},{_r(ty - 2)}Z",
        fill="#E03888",
    )
    c.rect("ground_surface", tx - 22, ty - 11.5, 44, 5.2, "#FAF4F0", rx=1.0)
    # Tinted cabin windows
    c.poly("ground_surface", [(tx - 12, ty - 13.5), (tx - 7, ty - 19.5), (tx + 1.5, ty - 19.5), (tx + 1.5, ty - 13.5)], "#384452")
    c.poly("ground_surface", [(tx + 3.2, ty - 13.5), (tx + 3.2, ty - 19.5), (tx + 11, ty - 19.5), (tx + 16, ty - 13.5)], "#384452")
    # Taxi roof beacon sign ("LIBRE")
    c.rect("ground_surface", tx - 2.6, ty - 23.8, 7.6, 3.0, "#FFF4CE", rx=0.6)
    # Wheels & alloys
    for wx_c in (tx - 16, tx + 16):
        c.ellipse("ground_surface", wx_c, ty - 1.6, 5.2, 5.2, "#242228")
        c.ellipse("ground_surface", wx_c, ty - 1.6, 2.4, 2.4, "#D6D2CC")
    # Headlight beam sweeping left across damp dusk asphalt + ruby taillight!
    c.poly("lit_night", [(tx - 28, ty - 7), (tx - 92, ty - 16), (tx - 92, ty + 6)], "#FFF2BA", a=0.22)
    c.ellipse("lit_night", tx - 27, ty - 7, 2.2, 2.0, "#FFF8D2")
    c.ellipse("lit_night", tx + 27, ty - 7, 2.0, 2.0, "#FF4E42")
    c.glow_halo(tx + 28, ty - 7, 10, "#FF6454", "#C82820", 0.45)

    # ===== Towering Spring JACARANDA Trees in Luminous Lilac-Violet! =====
    c.botanical_tree(
        tx=218,
        gy=gy + 2,
        height=148,
        crown_rx=52,
        crown_ry=40,
        deep_col="#4E3878",
        mid_col="#7E5CAE",
        hi_col="#B08ED6",
        rim_col="#F2C8EC",
        bark_dark="#44322E",
        bark_lit="#7C6458",
        seed=5,
        bounce_glow=True,
    )
    c.botanical_tree(
        tx=734,
        gy=gy + 2,
        height=152,
        crown_rx=54,
        crown_ry=42,
        deep_col="#4A3474",
        mid_col="#7A58A8",
        hi_col="#AC8AD4",
        rim_col="#F0C4EA",
        bark_dark="#44322E",
        bark_lit="#7C6458",
        seed=11,
        bounce_glow=True,
    )
    # Vibrant cempasúchil marigold edge tucked organically right in front of El Ángel curb!
    for i in range(21):
        ox = -90 + i * 9.0
        oy = (1.0 - (ox / 96.0) ** 2) * 3.0
        col = "#F4A42E" if (i % 2 == 0) else "#EC7826"
        c.ellipse("ground_surface", 480.0 + ox, gy - 1.5 + oy * 0.5, 4.0, 2.2, col)
    # Iconic carpets of fallen violet JACARANDA petals scattered organically on stone & road!
    for i in range(128):
        if i < 64:
            px = 128 + _pseudo(i, 2.9) * 188.0
        else:
            px = 648 + _pseudo(i, 6.1) * 204.0
        py = gy + 1.0 + _pseudo(i, 11.4) * 44.0
        pcol = "#B68EE0" if (i % 3 == 0) else ("#8C66BE" if i % 3 == 1 else "#D8B4EE")
        c.ellipse("ground_surface", px, py, 2.5 + (i % 2) * 0.9, 1.1, pcol, a=0.80)

    # Sidewalk café bistro table outside Porfirian mansion
    btx, bty = 132.0, gy + 1.0
    c.rect("near_street", btx - 9, bty - 14, 18, 2.2, "#EFE6D8", rx=0.6)
    c.rect("near_street", btx - 1, bty - 12, 2.0, 12, "#2F2A30")
    c.rect("near_street", btx - 5, bty - 1, 10, 2.0, "#2F2A30")
    c.rect("near_street", btx - 3, bty - 17, 3.0, 3.0, "#FAF2E6", rx=0.5)
    c.rect("near_street", btx + 2, bty - 16.5, 2.8, 2.6, "#FAF2E6", rx=0.5)

    # Ornate dark-green Paseo de la Reforma double-globe cast-iron streetlamps (clear of fox!)
    for lx in (322, 668):
        c.rect("near_street", lx - 2.0, gy - 68, 4.0, 70, "#2A3C38")
        c.rect("near_street", lx - 4.0, gy - 6, 8.0, 8, "#22322E", rx=1.2)
        c.rect("near_street", lx - 10, gy - 68, 20, 2.2, "#2A3C38")
        for gx_l in (lx - 8, lx + 8):
            c.ellipse("near_street", gx_l, gy - 72, 4.2, 4.8, "#FAF0D4")
            c.ellipse("lit_night", gx_l, gy - 72, 4.6, 5.2, "#FFF2C0")
            c.glow_halo(gx_l, gy - 72, 22, "#FFD882", "#E88E34", 0.56)
        c.ellipse("lit_night", lx, gy + 16, 26, 7.5, grad=rad_grad(lx, gy + 16, 26, "#FFD888", "#E89238", 0.24, 0.0))

    # Vibrant UNOBSTRUCTED Papel Picado banners strung BELOW the Jacaranda crowns!
    pp_cols = ["#E63C7E", "#F4A42E", "#28A6A4", "#E85842", "#52A868", "#8A56C6"]
    for sx0, sx1, sy, sag in [(188, 320, gy - 58, 12), (670, 766, gy - 58, 10)]:
        c.path("near_street", f"M{_r(sx0)},{_r(sy)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag)},{_r(sx1)},{_r(sy)}L{_r(sx1)},{_r(sy + 1.0)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag + 1.0)},{_r(sx0)},{_r(sy + 1.0)}Z", fill="#3A2830", a=0.72)
        n_f = 9
        for fi in range(n_f):
            t = (fi + 0.5) / n_f
            fx_p = sx0 + (sx1 - sx0) * t
            fy_p = sy + sag * 0.5 * (4.0 * t * (1.0 - t))
            c.poly("near_street", [(fx_p - 4.8, fy_p), (fx_p + 4.8, fy_p), (fx_p + 4.0, fy_p + 8.6), (fx_p, fy_p + 6.0), (fx_p - 4.0, fy_p + 8.6)], pp_cols[fi % len(pp_cols)], a=0.94)
            c.ellipse("near_street", fx_p, fy_p + 3.4, 1.0, 1.0, "#FAF4EC", a=0.70)
    # Carved cantera stone park bench outside mansion corner (x=66..96)
    c.rect("near_street", 66, gy - 8, 30, 2.8, "#E6DCC8", rx=0.6)
    c.rect("near_street", 69, gy - 5.2, 4.2, 5.2, "#BDB2A2")
    c.rect("near_street", 88, gy - 5.2, 4.2, 5.2, "#BDB2A2")


def build_cdmx() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="mx/cdmx",
        name="Mexico City",
        subtitle="El Ángel · Paseo de la Reforma · CDMX",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_volcanoes(c)
    _draw_cdmx_skyline(c)
    _draw_angel_monument(c)
    _draw_reforma_facades(c)
    _draw_jacarandas_taxi_and_avenue(c)
    return c.to_scene_dict()
