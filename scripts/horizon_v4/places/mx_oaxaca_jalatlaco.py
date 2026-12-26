"""#021 Barrio de Jalatlaco, Oaxaca, Mexico — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x intimate muraled colonial barrio editorial craft:
  - Double warm golden-amber Sierra Madre sunset shafts, 3-bank cumulus, cirrus streaks,
    swallows, quadratic-Bezier crescent moon & 18 stars over layered arid ridges w/ scrub tufts
  - Hero end-of-alley landmark: TEMPLO DE SAN MATÍAS JALATLACO — stepped ochre-and-terracotta
    atrium archway walls w/ stone finial spheres, limewash patina flecks, fluted pilasters,
    scalloped Baroque gable w/ scroll volutes & gilded medallion, ochre belltower w/ bronze bell,
    yoke & clapper, cobalt-gold Talavera dome, glowing rose choir window & studded mahogany portal
  - Left lane: Deep indigo-blue & terracotta-coral weathered adobe barrio cottages w/ barrel-tile
    roof courses & ridge caps, rustic timber lintels, barred windows w/ muntins & curtains,
    hanging geranium wall pots, and a vibrant hand-painted Jalatlaco STREET MURAL (golden
    sunburst, Sierra Madre hills, anchored turquoise agave, soaring magenta-teal hummingbird,
    folkloric marigold wreath & stylized painted calavera crest!)
  - Right lane: Marigold-mustard specialty coffee roaster & mezcal patio + deep sage colonial
    workshop w/ diagonal cascading magenta bougainvillea, striped teal-cream awning, hanging
    cup blade sign, backlit pour-over/mezcal shelves crisp day & night, wooden patio stools,
    chalkboard easel, terracotta parasol & geranium balconies!
  - Overhead crisscrossing perforated PAPEL PICADO garlands + double Edison/farolito festoons
    above potted blooming cempasúchil marigolds, prickly-pear nopal cacti w/ tuna fruits,
    wrought-iron sconces w/ conical Blue-Hour glow pools & rounded PIEDRA BOLA cobblestones!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _papel_picado_garland(c: PlaceSceneCanvas, x0: float, y0: float, cx: float, cy: float, x1: float, y1: float, flags: int = 6) -> None:
    c.cable_quad("near_street", x0, y0, cx, cy, x1, y1, 0.9, "#3A2C30", steps=18)
    palette = ["#E84874", "#F4A628", "#2EA8B4", "#EC643E", "#8A56B2", "#4EB474"]
    for i in range(flags):
        t = (i + 0.5) / flags
        mt = 1.0 - t
        fx = mt * mt * x0 + 2 * mt * t * cx + t * t * x1
        fy = mt * mt * y0 + 2 * mt * t * cy + t * t * y1 + 1.0
        col = palette[i % len(palette)]
        fw, fh = 13.8, 11.4
        c.path(
            "near_street",
            f"M{_r(fx - fw * 0.5)},{_r(fy)}L{_r(fx + fw * 0.5)},{_r(fy)}"
            f"L{_r(fx + fw * 0.5)},{_r(fy + fh)}L{_r(fx + fw * 0.25)},{_r(fy + fh - 2.2)}"
            f"L{_r(fx)},{_r(fy + fh)}L{_r(fx - fw * 0.25)},{_r(fy + fh - 2.2)}"
            f"L{_r(fx - fw * 0.5)},{_r(fy + fh)}Z",
            fill=col,
            a=0.95,
        )
        c.poly("near_street", [(fx, fy + 2.2), (fx + 3.0, fy + 5.2), (fx, fy + 8.0), (fx - 3.0, fy + 5.2)], "#FFF4DE", a=0.78)
        for ox_p in (-4.0, 4.0):
            c.ellipse("near_street", fx + ox_p, fy + 2.6, 0.95, 0.95, "#FFF4DE", a=0.68)


def _draw_barrel_tile_roof(c: PlaceSceneCanvas, x0: float, x1: float, y_top: float, y_bot: float, col_base: str, col_hi: str, col_sh: str) -> None:
    """Rich layered Oaxacan terracotta barrel-tile roof with scalloped eaves, courses & ridge cap."""
    c.poly("mid_architecture", [(x0 - 6, y_bot), (x0 + 6, y_top), (x1 - 4, y_top), (x1 + 6, y_bot)], col_base)
    c.rect("mid_architecture", x0 + 4, y_top - 1.5, x1 - x0 - 6, 3.0, col_hi, rx=1.0)
    for frac in (0.34, 0.66):
        ry_c = y_top + (y_bot - y_top) * frac
        c.rect("mid_architecture", x0 + 1, ry_c, x1 - x0, 1.4, col_sh, a=0.40)
    step = 9.0
    for i in range(int((x1 - x0 + 10) / step)):
        tx_t = x0 - 4 + i * step
        c.rect("mid_architecture", tx_t + 1.0, y_top + 1.5, 4.4, y_bot - y_top - 1.5, col_hi if i % 2 == 0 else col_base, a=0.52, rx=1.2)
        c.rect("mid_architecture", tx_t + 5.4, y_top + 1.5, 2.0, y_bot - y_top - 1.5, col_sh, a=0.38)
        c.ellipse("mid_architecture", tx_t + 4.3, y_bot + 0.5, 4.5, 2.8, col_hi if i % 2 == 0 else col_base)
    c.rect("mid_architecture", x0 - 2, y_bot + 2.2, x1 - x0 + 4, 4.2, "#36201C", a=0.34)


def _draw_potted_marigold(c: PlaceSceneCanvas, px: float, gy: float, layer: str = "ground_surface") -> None:
    """Terracotta pot overflowing with bright orange cempasúchil marigolds."""
    c.ellipse(layer, px + 2, gy + 1.4, 9.6, 2.2, "#2A2020", a=0.28)
    c.poly(layer, [(px - 7.4, gy - 11), (px + 7.4, gy - 11), (px + 5.6, gy + 1), (px - 5.6, gy + 1)], "#C46244")
    c.rect(layer, px - 8.4, gy - 13.0, 16.8, 2.4, "#DC7A58", rx=0.6)
    c.ellipse(layer, px, gy - 15.2, 8.6, 4.2, "#386A42")
    for ox, oy, col in [(-4.8, -16.4, "#F29C26"), (-1.4, -18.8, "#F9C438"), (2.6, -18.2, "#EC7C22"), (5.0, -15.6, "#F4A628"), (0.4, -15.4, "#F08C20")]:
        c.ellipse(layer, px + ox, gy + oy, 2.8, 2.4, col)


def _draw_potted_nopal(c: PlaceSceneCanvas, px: float, gy: float, layer: str = "ground_surface") -> None:
    """Sculpted terracotta pot with prickly-pear nopal cactus pads & red tuna fruits."""
    c.ellipse(layer, px + 2, gy + 1.4, 9.2, 2.2, "#2A2020", a=0.28)
    c.poly(layer, [(px - 7.0, gy - 10), (px + 7.0, gy - 10), (px + 5.2, gy + 1), (px - 5.2, gy + 1)], "#B85C40")
    c.rect(layer, px - 8.0, gy - 12.2, 16.0, 2.4, "#D27252", rx=0.6)
    for ox, oy, rx_p, ry_p, col in [
        (0, -18, 5.2, 7.2, "#3B6E46"), (-6.2, -26, 4.4, 5.8, "#4A8052"),
        (6.0, -25, 4.2, 5.6, "#325F3D"), (-1.2, -32, 3.6, 4.8, "#568E5A"),
    ]:
        c.ellipse(layer, px + ox, gy + oy, rx_p, ry_p, col)
        c.ellipse(layer, px + ox - rx_p * 0.3, gy + oy - ry_p * 0.2, rx_p * 0.35, ry_p * 0.50, "#86B46E", a=0.35)
    for fx, fy in [(-6.2, -32.2), (6.0, -31.0), (-1.2, -37.2)]:
        c.ellipse(layer, px + fx, gy + fy, 1.8, 2.0, "#D84862")


def _draw_sky_and_san_matias(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 18, PLACE_VB_W, 188, grad=lin_grad(0, 18, 0, 206, "#EB9678", "#FFE6B8", 0.0, 0.72))
    # Double warm Sierra Madre sunset shafts framing the narrow Jalatlaco lane
    c.poly("sky_haze", [(278, 0), (424, 0), (508, 198), (344, 198)], grad=lin_grad(350, 0, 424, 198, "#FFE8BC", "#FFE8BC", 0.14, 0.0))
    c.poly("sky_haze", [(536, 0), (656, 0), (722, 198), (596, 198)], grad=lin_grad(600, 0, 660, 198, "#FFD8B2", "#FFD8B2", 0.10, 0.0))
    c.cirrus_streak(224, 28, 186, 3.8, "#FFE4CC", 0.28)
    c.cirrus_streak(468, 36, 148, 3.0, "#FFF2DE", 0.24)
    c.cirrus_streak(688, 22, 176, 3.6, "#FCD4CA", 0.28)
    c.cirrus_streak(824, 34, 126, 3.0, "#FCD6C4", 0.24)
    c.cumulus_bank(162, 54, 196, 20, "#9E84A8", "#D8949A", "#FDE0BA", a=0.38, seed=2)
    c.cumulus_bank(480, 52, 238, 22, "#9A82A6", "#D6949C", "#FDE0B8", a=0.40, seed=4)
    c.cumulus_bank(792, 48, 212, 22, "#947CA2", "#CE8E98", "#FCD8B2", a=0.38, seed=8)
    for gx, gy_b, gs in [(364, 48, 0.72), (598, 42, 0.68), (644, 54, 0.56), (318, 56, 0.54)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#4A3E52", a=0.52)
    # Quadratic-Bezier crescent moon (zero cutout disc!) & 18 stars
    c.path("lit_night", "M424.5,18.5Q415.0,25.5,425.5,32.5Q433.5,33.0,435.0,29.0Q424.0,30.0,424.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(424, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (106, 16), (228, 12), (336, 20), (476, 14), (568, 22), (664, 12), (762, 24), (886, 16),
        (164, 30), (294, 26), (382, 10), (508, 30), (602, 14), (702, 28), (824, 18), (924, 32),
        (456, 22), (636, 36),
    ]):
        c.ellipse("lit_night", sx, sy, 1.45 if i % 3 == 0 else 1.05, 1.45 if i % 3 == 0 else 1.05, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # Distant Sierra Madre crest w/ sunlit ridge facets & arid pine/scrub tufts
    c.path(
        "far_horizon",
        "M0,186Q180,148,340,164Q480,138,620,162Q790,144,964,174L964,234L0,234Z",
        grad=lin_grad(480, 138, 480, 234, "#8E7A94", "#584E68", 0.78, 0.92),
    )
    c.path("far_horizon", "M340,164L424,148L468,168L364,186Z", fill="#C89AA0", a=0.22)
    c.path("far_horizon", "M542,150L620,162L596,184L516,174Z", fill="#3B3A42", a=0.26)
    for i in range(28):
        sx_r = 326.0 + _pseudo(i, 2.5) * 308.0
        sy_r = 166.0 + _pseudo(i, 6.3) * 18.0
        if not (418 < sx_r < 562):
            c.ellipse("far_horizon", sx_r, sy_r, 3.4 + (i % 3) * 1.2, 2.0 + (i % 2) * 1.0, "#4A4842", a=0.58)

    # ===== Hero End-of-Alley Landmark: TEMPLO DE SAN MATÍAS JALATLACO =====
    cx = 480.0
    # Stepped ochre & terracotta atrium archway flanking walls w/ stone finial spheres
    for ax_a, aw_a in [(cx - 148, 92), (cx + 98, 56)]:
        c.rect("mid_landmark", ax_a, gy - 32, aw_a, 32, "#E4CCAA")
        c.rect("mid_landmark", ax_a, gy - 14, aw_a, 14, "#B85C46")
        c.rect("mid_landmark", ax_a - 2, gy - 35, aw_a + 4, 4.0, "#F2E2CC")
        c.ellipse("mid_landmark", ax_a + 8, gy - 38.6, 3.2, 3.6, "#F6EADE")
    # Charming pastel blush-pink Jalatlaco atrium gateway wall tucked left of San Matías!
    c.rect("mid_landmark", 334, 168, 90, gy - 168, "#DC9E96")
    for i in range(28):
        c.rect("mid_landmark", 338 + _pseudo(i, 6.4) * 76, 174 + _pseudo(i, 3.1) * 50, 7.0 + (i % 3) * 2.0, 2.4, "#EAAFA8" if i % 2 == 0 else "#C4827A", a=0.40, rx=0.5)
    c.rect("mid_landmark", 332, 164, 94, 5.2, "#A84E38")
    for tx_g in range(334, 424, 9):
        c.ellipse("mid_landmark", tx_g + 4.5, 169, 4.6, 2.4, "#C25E44")
    # Recessed colonial arched atrium portal revealing dark shadowed courtyard garden & glowing lantern!
    c.arch_win("mid_landmark", 358, gy - 46, 36, 46, "#F4E8D4")
    c.arch_win("mid_landmark", 361, gy - 43, 30, 43, "#2E3632")
    c.ellipse("mid_landmark", 376, gy - 20, 12.0, 10.0, "#3A6444", a=0.80)
    c.arch_win("lit_night", 363, gy - 41, 26, 41, "#F4BE6A", a=0.32)
    c.ellipse("lit_night", 376, gy - 34, 2.2, 2.6, "#FFF2BA", a=0.90)
    # Tiny wrought-iron barred window w/ warm glow & hanging geranium pot
    c.rect("mid_landmark", 339, 184, 14, 18, "#283640")
    c.rect("lit_night", 340.5, 185.5, 11, 15, "#FFD278", a=0.88)
    for bxg in (344, 348):
        c.rect("mid_landmark", bxg, 185.5, 0.9, 15, "#1E262E")
        c.rect("lit_night", bxg, 185.5, 0.9, 15, "#2E262A", a=0.85)
    c.ellipse("mid_landmark", 346, 178, 6.2, 3.6, "#3C7046")
    c.ellipse("mid_landmark", 344, 176.5, 2.0, 1.6, "#E84E78")
    # Ochre-cream & warm terracotta colonial body w/ 42 limewash patina flecks
    c.rect("mid_landmark", cx - 56, 128, 112, gy - 130, grad=lin_grad(cx - 56, 128, cx + 56, 128, "#F2DEC0", "#C8AC86"))
    for i in range(42):
        c.rect("mid_landmark", cx - 52 + _pseudo(i, 3.3) * 96, 134 + _pseudo(i, 7.1) * (gy - 160), 7.5 + (i % 3) * 2.5, 2.8, "#FAF0E0" if i % 2 == 0 else "#B89A74", a=0.38, rx=0.5)
    c.rect("mid_landmark", cx - 56, gy - 20, 112, 20, "#B85C46")
    for px_p in (cx - 48, cx - 22, cx + 22, cx + 48):
        c.rect("mid_landmark", px_p - 2.6, 130, 5.2, gy - 150, "#F8ECE0")
        c.rect("mid_landmark", px_p - 3.6, 129, 7.2, 3.0, "#FFF6EC")
    # Scalloped Baroque gable pediment w/ scroll volutes & gilded medallion
    c.path(
        "mid_landmark",
        f"M{_r(cx - 56)},{_r(130)}Q{_r(cx - 28)},{_r(102)},{_r(cx)},{_r(98)}Q{_r(cx + 28)},{_r(102)},{_r(cx + 56)},{_r(130)}Z",
        fill="#EED4B0",
    )
    for vsgn in (-1, 1):
        c.ellipse("mid_landmark", cx + vsgn * 44, 123, 6.8, 4.6, "#F8ECE0")
        c.ellipse("mid_landmark", cx + vsgn * 44, 123, 3.2, 2.0, "#B89872")
    c.ellipse("mid_landmark", cx, 115, 6.8, 5.8, "#F8ECE0")
    c.ellipse("mid_landmark", cx, 115, 4.4, 3.8, "#D8AE52")
    c.rect("mid_landmark", cx - 1.2, 85, 2.4, 15, "#F2CE66")
    c.rect("mid_landmark", cx - 4.8, 90, 9.6, 2.0, "#F2CE66")
    # Slender right-side belltower + yoke + bronze bell + cobalt-gold dome!
    tx = cx + 62.0
    c.rect("mid_landmark", tx - 18, 96, 36, gy - 98, grad=lin_grad(tx - 18, 96, tx + 18, 96, "#F4E2C4", "#C4A680"))
    for i in range(18):
        c.rect("mid_landmark", tx - 15 + _pseudo(i, 4.9) * 24, 104 + _pseudo(i, 8.7) * 110, 6.0, 2.6, "#FAF0E0" if i % 2 == 0 else "#B49470", a=0.40, rx=0.5)
    c.cornice_dentils("mid_landmark", tx - 18, 96, 36, 4.4, "#F8EEE0", "#FFF8EE", "#5A4434")
    c.arch_win("mid_landmark", tx - 7, 106, 14, 20, "#383432")
    c.rect("mid_landmark", tx - 6.2, 109.2, 12.4, 2.0, "#5E3F2C")
    c.path("mid_landmark", f"M{_r(tx - 4.2)},{_r(121)}Q{_r(tx)},{_r(109)},{_r(tx + 4.2)},{_r(121)}Z", fill="#D6A84E")
    c.ellipse("mid_landmark", tx, 122.4, 1.3, 1.5, "#7A5826")
    c.path("mid_landmark", f"M{_r(tx - 15)},{_r(96)}Q{_r(tx)},{_r(66)},{_r(tx + 15)},{_r(96)}Z", grad=lin_grad(tx - 15, 66, tx + 15, 96, "#2E78A8", "#184A74"))
    for rib in (-8, -3, 3, 8):
        c.beam("mid_landmark", tx + rib, 95, tx + rib * 0.16, 72, 1.15, "#F2C854", a=0.86)
    c.rect("mid_landmark", tx - 14.0, 93.8, 28.0, 2.0, "#F4CE62", a=0.88)
    c.rect("mid_landmark", tx - 0.9, 59, 1.8, 13, "#F2CE66")
    c.rect("mid_landmark", tx - 3.8, 63.5, 7.6, 1.8, "#F2CE66")
    # Warm rose choir window w/ radial spokes & studded carved mahogany portal w/ sconces
    c.ellipse("mid_landmark", cx, 146, 12.0, 12.0, "#F8ECE0")
    c.ellipse("mid_landmark", cx, 146, 10.2, 10.2, "#3A3432")
    c.ellipse("lit_night", cx, 146, 8.6, 8.6, "#FFD278", a=0.92)
    c.rect("lit_night", cx - 0.6, 137.4, 1.2, 17.2, "#46362E")
    c.rect("lit_night", cx - 8.6, 145.4, 17.2, 1.2, "#46362E")
    c.arch_win("mid_landmark", cx - 19, gy - 53, 38, 51, "#F8ECE0")
    c.arch_win("mid_landmark", cx - 16, gy - 50, 32, 48, "#4A322A")
    c.arch_win("lit_night", cx - 13, gy - 47, 26, 44, "#FFC868", a=0.45)
    c.rect("mid_landmark", cx - 0.9, gy - 47, 1.8, 44, "#2F1E18")
    for sx_p in (cx - 24, cx + 24):
        c.rect("mid_landmark", sx_p - 2.2, gy - 38, 4.4, 6.4, "#2E2828", rx=0.6)
        c.rect("lit_night", sx_p - 1.4, gy - 36.6, 2.8, 3.8, "#FFF0B4")
        c.glow_halo(sx_p, gy - 35, 14, "#FFD680", "#E88E38", 0.44)
    # Pair of low-slung cempasúchil marigold urns flanking San Matías doorway!
    for ux_s in (cx - 32, cx + 32):
        c.poly("mid_landmark", [(ux_s - 4.8, gy - 11), (ux_s + 4.8, gy - 11), (ux_s + 3.6, gy - 1), (ux_s - 3.6, gy - 1)], "#B85C40")
        c.rect("mid_landmark", ux_s - 5.4, gy - 12.6, 10.8, 1.8, "#D47452", rx=0.4)
        c.ellipse("mid_landmark", ux_s, gy - 14.6, 5.8, 2.8, "#386A42")
        for mox, moy, mc in [(-3.0, -15.4, "#F29C26"), (0, -17.0, "#F9C438"), (3.0, -15.2, "#EC7C22")]:
            c.ellipse("mid_landmark", ux_s + mox, gy + moy, 2.0, 1.8, mc)
    c.glow_halo(cx, 146, 40, "#FFE094", "#EA9238", 0.30)
    c.glow_halo(tx, 86, 24, "#FFE296", "#E8983E", 0.28)


def _draw_muraled_left_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Far-Left: Deep Indigo-Blue Adobe Townhome =====
    ix, iy, iw = 10.0, 118.0, 142.0
    c.rect("mid_architecture", ix, iy, iw, gy - iy, grad=lin_grad(ix, iy, ix + iw, iy, "#2E5494", "#1D3B72"))
    for i in range(60):
        c.rect("mid_architecture", ix + 5 + _pseudo(i, 2.7) * (iw - 16), iy + 10 + _pseudo(i, 6.1) * (gy - iy - 34), 8 + (i % 4) * 3, 3.0, "#4670B4" if i % 2 == 0 else "#18305E", a=0.38, rx=0.6)
    _draw_barrel_tile_roof(c, ix, ix + iw, iy - 16, iy + 4, "#B64E38", "#CD644C", "#823222")
    # Carved cedar door w/ rustic timber lintel & wrought-iron barred window
    c.rect("mid_architecture", ix + 18, gy - 64, 46, 4.4, "#5A3B28")
    c.rect("mid_architecture", ix + 22, gy - 60, 38, 60, "#4C3226")
    c.rect("mid_architecture", ix + 26, gy - 56, 30, 22, "#624032", rx=0.8)
    for sy_d in (gy - 22, gy - 12):
        c.ellipse("mid_architecture", ix + 34, sy_d, 1.0, 1.0, "#D4A854")
        c.ellipse("mid_architecture", ix + 48, sy_d, 1.0, 1.0, "#D4A854")
    c.rect("mid_architecture", ix + 78, iy + 28, 46, 4.0, "#5A3B28")
    c.rect("mid_architecture", ix + 82, iy + 32, 38, 44, "#243646")
    c.poly("mid_architecture", [(ix + 84, iy + 74), (ix + 96, iy + 34), (ix + 102, iy + 34), (ix + 90, iy + 74)], "#C4E2F0", a=0.22)
    c.rect("lit_night", ix + 84, iy + 34, 34, 40, "#FFD278", a=0.90)
    for bx_w in (ix + 94, ix + 101, ix + 108):
        c.rect("mid_architecture", bx_w, iy + 34, 1.1, 40, "#1E262E")
        c.rect("lit_night", bx_w, iy + 34, 1.1, 40, "#2E262A", a=0.88)
    for hx_p in (ix + 68, ix + 130):
        c.rect("mid_architecture", hx_p - 4.4, iy + 52, 8.8, 6.4, "#C65E42", rx=1.0)
        c.ellipse("mid_architecture", hx_p, iy + 50, 6.4, 3.8, "#3C7046")
        c.ellipse("mid_architecture", hx_p - 2.2, iy + 48.2, 2.2, 1.8, "#E84E78")
        c.ellipse("mid_architecture", hx_p + 2.4, iy + 48.6, 2.0, 1.6, "#F4A438")
    c.rect("mid_architecture", ix + 8, gy - 62, 5.4, 7.6, "#282428", rx=0.6)
    c.rect("lit_night", ix + 9.2, gy - 60.4, 3.0, 4.6, "#FFF2B8")
    c.glow_halo(ix + 10.7, gy - 58, 18, "#FFD680", "#E88E38", 0.48)

    # ===== Mid-Left: Terracotta-Coral Adobe Wall Featuring Hand-Painted JALATLACO FOLK MURAL! =====
    mx, my, mw = 152.0, 112.0, 174.0
    c.poly("mid_architecture", [(mx + mw, my), (mx + mw + 10, my + 5), (mx + mw + 10, gy), (mx + mw, gy)], "#9C463A")
    c.rect("mid_architecture", mx, my, mw, gy - my, grad=lin_grad(mx, my, mx + mw, my, "#DF785C", "#BE5A44"))
    for i in range(44):
        c.rect("mid_architecture", mx + 4 + _pseudo(i, 3.9) * (mw - 16), my + 8 + _pseudo(i, 7.3) * (gy - my - 26), 8 + (i % 3) * 3, 2.8, "#F29C7E" if i % 2 == 0 else "#984230", a=0.34, rx=0.5)
    _draw_barrel_tile_roof(c, mx, mx + mw, my - 15, my + 4, "#9E4432", "#B85640", "#6C2A1E")
    # Cream painted mural panel w/ rustic ochre border!
    c.rect("mid_architecture", mx + 18, my + 16, 134, 78, "#C89844", rx=2.6)
    c.rect("mid_architecture", mx + 21, my + 19, 128, 72, "#F8ECE0", rx=1.8)
    # Folk-art terracotta hills
    c.path(
        "mid_architecture",
        f"M{_r(mx + 21)},{_r(my + 89)}Q{_r(mx + 56)},{_r(my + 66)},{_r(mx + 92)},{_r(my + 76)}"
        f"Q{_r(mx + 124)},{_r(my + 62)},{_r(mx + 149)},{_r(my + 78)}L{_r(mx + 149)},{_r(my + 91)}L{_r(mx + 21)},{_r(my + 91)}Z",
        fill="#D6684E",
        a=0.86,
    )
    # Sunburst rays + marigold core ringed by painted petals!
    scx, scy = mx + 86, my + 48
    for ang_i in range(9):
        ox = (ang_i - 4) * 14.0
        c.poly("mid_architecture", [(scx, scy), (scx + ox - 5, my + 20), (scx + ox + 5, my + 20)], "#F4B438" if ang_i % 2 == 0 else "#EC8436", a=0.84)
    for pi_s in range(12):
        ang = pi_s * (math.pi * 2.0 / 12.0)
        c.ellipse("mid_architecture", scx + math.cos(ang) * 15.2, scy + math.sin(ang) * 15.2, 3.0, 2.4, "#F8C244" if pi_s % 2 == 0 else "#EC7C2C")
    c.ellipse("mid_architecture", scx, scy, 14.5, 14.5, "#E8A22C")
    c.ellipse("mid_architecture", scx - 3.5, scy - 3.5, 6.2, 6.2, "#FFE282", a=0.76)
    # Dotted Zapotec folk-art teal/ochre diamond border strip along bottom mural edge
    for di_m in range(10):
        dx_m = mx + 28 + di_m * 12.2
        c.poly("mid_architecture", [(dx_m, my + 87.6), (dx_m + 3.0, my + 89.2), (dx_m, my + 90.8), (dx_m - 3.0, my + 89.2)], "#2EA8B4" if di_m % 2 == 0 else "#F4C244", a=0.85)
    # Anchored turquoise-teal agave rosette rising from mural base!
    agx, agy = mx + 58.0, my + 90.5
    for tx_a, ty_a, col in [
        (-26, -15, "#246B72"), (26, -15, "#246B72"), (-18, -26, "#2E848C"), (18, -26, "#2E848C"),
        (-8, -33, "#3A9EA4"), (8, -33, "#3A9EA4"), (0, -36, "#52B4B8"),
    ]:
        c.path("mid_architecture", f"M{_r(agx - 4.0)},{_r(agy)}Q{_r(agx + tx_a * 0.55)},{_r(agy + ty_a * 0.72)},{_r(agx + tx_a)},{_r(agy + ty_a)}Q{_r(agx + tx_a * 0.35)},{_r(agy + ty_a * 0.45)},{_r(agx + 4.0)},{_r(agy)}Z", fill=col)
    # Stylized painted magenta-teal hummingbird soaring beside sunburst
    hx, hy = mx + 120, my + 42
    c.ellipse("mid_architecture", hx, hy, 8.6, 4.6, "#28848E")
    c.poly("mid_architecture", [(hx - 2, hy - 2), (hx - 12, hy - 14), (hx + 4, hy - 6)], "#D83C74")
    c.poly("mid_architecture", [(hx - 4, hy - 4), (hx - 10, hy - 11), (hx + 1, hy - 6)], "#F284AA")
    c.poly("mid_architecture", [(hx - 8, hy + 1), (hx - 18, hy + 7), (hx - 5, hy + 4)], "#245C78")
    c.beam("mid_architecture", hx + 8, hy - 1, hx + 18, hy - 5, 1.4, "#342828")
    # Stylized folkloric painted calavera crest w/ teeth lines & marigold halo!
    skx, sky = mx + 126.0, my + 74.0
    c.ellipse("mid_architecture", skx, sky, 7.2, 6.4, "#FFF8EE")
    c.rect("mid_architecture", skx - 4.2, sky + 4.0, 8.4, 4.4, "#FFF8EE", rx=1.4)
    for tx_sk in (-2.0, 0.0, 2.0):
        c.rect("mid_architecture", skx + tx_sk - 0.35, sky + 4.6, 0.7, 3.0, "#3A2C30", a=0.72)
    for esx in (-2.6, 2.6):
        c.ellipse("mid_architecture", skx + esx, sky - 0.6, 2.0, 2.2, "#D83C74")
        c.ellipse("mid_architecture", skx + esx, sky - 0.6, 0.9, 1.0, "#2A2428")
    c.ellipse("mid_architecture", skx, sky - 4.6, 1.8, 1.4, "#2EA8B4")
    c.ellipse("mid_architecture", skx - 4.2, sky - 4.0, 1.2, 1.0, "#F4B438")
    c.ellipse("mid_architecture", skx + 4.2, sky - 4.0, 1.2, 1.0, "#F4B438")
    for p_i in range(4):
        c.ellipse("mid_architecture", mx + 92 + p_i * 10.0, my + 84.5, 3.6, 2.8, "#E44A72" if p_i % 2 == 0 else "#F4B438")
    # Brass colonial lantern mounted right beside the mural
    c.rect("mid_architecture", mx + 156, gy - 62, 6.2, 8.6, "#2B2626", rx=0.8)
    c.rect("lit_night", mx + 157.2, gy - 60, 3.8, 5.2, "#FFF2B8")
    c.glow_halo(mx + 159, gy - 57, 22, "#FFD680", "#EA8838", 0.54)


def _draw_artisan_right_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Mid-Right: Warm Mustard-Ochre Specialty Coffee Roaster & Mezcal Patio =====
    sx, sy, sw = 634.0, 114.0, 168.0
    c.poly("mid_architecture", [(sx - 10, sy + 5), (sx, sy), (sx, gy), (sx - 10, gy)], "#B48636")
    c.rect("mid_architecture", sx, sy, sw, gy - sy, grad=lin_grad(sx, sy, sx + sw, sy, "#EFC668", "#C8963E"))
    for i in range(68):
        c.rect("mid_architecture", sx + 5 + _pseudo(i, 4.1) * (sw - 16), sy + 10 + _pseudo(i, 8.1) * (gy - sy - 30), 8 + (i % 4) * 3, 3.0, "#FBE08C" if i % 2 == 0 else "#AC7A2A", a=0.34, rx=0.5)
    _draw_barrel_tile_roof(c, sx, sx + sw, sy - 15, sy + 4, "#B64E38", "#CD644C", "#823222")
    # Lush diagonal cascading magenta bougainvillea blossom clusters over mustard corner!
    for cx_l, cy_l, w_l, h_l, sd, col in [
        (sx + 26, sy - 2, 50, 22, 2, "#2A5638"), (sx + 10, sy + 14, 34, 20, 6, "#244A30"),
        (sx + 32, sy - 6, 24, 14, 10, "#C83E76"), (sx + 16, sy + 6, 22, 14, 14, "#E65890"),
        (sx + 40, sy + 4, 16, 12, 18, "#F27AA8"),
    ]:
        c.path("mid_architecture", _scallop_cloud_path(cx_l, cy_l, w_l, h_l, lobes=5, seed=sd), fill=col)
    for b_i in range(14):
        c.ellipse("mid_architecture", sx + 4 + _pseudo(b_i, 3.6) * 44, sy - 5 + _pseudo(b_i, 7.2) * 38, 3.0, 2.3, ["#F270A4", "#C8346E", "#FF92BC"][b_i % 3])
    # Hanging wrought-iron coffee-cup emblem blade sign
    c.rect("mid_architecture", sx - 6, gy - 60, 16, 1.4, "#2A2426")
    c.rect("mid_architecture", sx - 4, gy - 58.6, 12, 14, "#2A6B6E", rx=1.4)
    c.rect("mid_architecture", sx - 1.2, gy - 53.6, 6.4, 5.2, "#FAF2E4", rx=0.8)
    # Striped teal-and-cream café awning w/ drop shadow & glowing pendant arches
    c.scalloped_awning("mid_architecture", sx + 14, gy - 46, 140, 12, 10, "#2A7E84", "#FAF2E2", "#261E24")
    c.rect("mid_architecture", sx + 14, gy - 34, 140, 3.0, "#382428", a=0.30)
    for ax in (sx + 24, sx + 96):
        c.arch_win("mid_architecture", ax, gy - 34, 52, 34, "#2E2626")
        c.arch_win("lit_night", ax + 2, gy - 32, 48, 32, "#FFD278", a=0.92)
        c.rect("lit_night", ax + 25.4, gy - 32, 1.2, 32, "#4C342A", a=0.82)
        for bi in range(3):
            c.rect("lit_night", ax + 9 + bi * 11.5, gy - 20, 4.0, 8.2, "#3E6B4C" if bi % 2 == 0 else "#8C422E", rx=0.8, a=0.68)
        c.rect("lit_night", ax + 25.4, gy - 32, 1.0, 8.5, "#3A2A24")
        c.poly("lit_night", [(ax + 22, gy - 21), (ax + 30, gy - 21), (ax + 28, gy - 24), (ax + 24, gy - 24)], "#8C422E")
        c.poly("lit_night", [(ax + 2, gy), (ax + 50, gy), (ax + 58, gy + 18), (ax - 6, gy + 18)], grad=lin_grad(ax, gy, ax, gy + 18, "#FFD882", "#FFD882", 0.22, 0.0))
    # Upper arched wrought-iron balcony w/ Golden-Hour sheen & geranium box
    for wx in (sx + 32, sx + 106):
        c.arch_win("mid_architecture", wx - 2, sy + 18, 26, 32, "#F4E8D4")
        c.arch_win("mid_architecture", wx, sy + 20, 22, 28, "#344450")
        c.poly("mid_architecture", [(wx + 2, sy + 46), (wx + 11, sy + 22), (wx + 15, sy + 22), (wx + 6, sy + 46)], "#C4E2F0", a=0.22)
        c.arch_win("lit_night", wx + 1.5, sy + 21.5, 19, 25, "#FFD47E", a=0.90)
        c.rect("lit_night", wx + 10.5, sy + 21.5, 1.0, 25, "#463628")
        c.rect("mid_architecture", wx - 3, sy + 44, 28, 2.0, "#2A2428")
        c.rect("lit_night", wx - 3, sy + 44, 28, 2.0, "#2A2428", a=0.88)
        c.rect("mid_architecture", wx, sy + 46, 22, 3.6, "#B85C42")
        c.ellipse("mid_architecture", wx + 11, sy + 44, 9.0, 2.6, "#3C6C44")
        c.ellipse("mid_architecture", wx + 7, sy + 43.2, 2.0, 1.6, "#E24E58")

    # ===== Far-Right: Deep Sage-Green Colonial Workshop =====
    rx, ry, rw = 802.0, 122.0, 148.0
    c.rect("mid_architecture", rx, ry, rw, gy - ry, grad=lin_grad(rx, ry, rx + rw, ry, "#56826C", "#3D6250"))
    for i in range(56):
        c.rect("mid_architecture", rx + 5 + _pseudo(i, 5.1) * (rw - 16), ry + 10 + _pseudo(i, 9.3) * (gy - ry - 32), 8 + (i % 4) * 3, 3.0, "#70A088" if i % 2 == 0 else "#2E4E3E", a=0.36, rx=0.6)
    _draw_barrel_tile_roof(c, rx, rx + rw, ry - 14, ry + 4, "#A84C36", "#C05A42", "#722C1E")
    c.rect("mid_architecture", rx + 22, gy - 62, 44, 4.2, "#5A3B28")
    c.rect("mid_architecture", rx + 26, gy - 58, 36, 58, "#52362A")
    c.rect("mid_architecture", rx + 30, gy - 54, 28, 22, "#6A4636", rx=0.8)
    c.rect("mid_architecture", rx + 78, ry + 22, 46, 4.0, "#5A3B28")
    c.rect("mid_architecture", rx + 82, ry + 26, 38, 42, "#2E3E44")
    c.poly("mid_architecture", [(rx + 84, ry + 66), (rx + 96, ry + 28), (rx + 102, ry + 28), (rx + 90, ry + 66)], "#C4E2F0", a=0.22)
    c.rect("lit_night", rx + 84, ry + 28, 34, 38, "#FFD278", a=0.90)
    c.rect("lit_night", rx + 100.5, ry + 28, 1.2, 38, "#46382E")
    # Hanging terracotta geranium wall pot & colonial doorway sconce on sage workshop
    c.rect("mid_architecture", rx + 126, ry + 48, 8.8, 6.4, "#C65E42", rx=1.0)
    c.ellipse("mid_architecture", rx + 130.4, ry + 46, 6.4, 3.6, "#3C7046")
    c.ellipse("mid_architecture", rx + 128.4, ry + 44.5, 2.2, 1.8, "#E84E78")
    c.rect("mid_architecture", rx + 14, gy - 62, 5.4, 7.6, "#282428", rx=0.6)
    c.rect("lit_night", rx + 15.2, gy - 60.4, 3.0, 4.6, "#FFF2B8")
    c.glow_halo(rx + 16.7, gy - 58, 18, "#FFD680", "#E88E38", 0.48)


def _draw_piedra_bola_cobbles_and_banners(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Rounded River-Stone PIEDRA BOLA Cobblestones w/ Mortar Shadows & Flecks =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#AEA49E", "#766E6E"))
    stone_palette = ["#C4B8AE", "#9D928E", "#B2A69E", "#8E8482", "#C9B6A2", "#A69B99"]
    for row in range(6):
        ry_s = gy + 4 + row * 14.0
        rx_s = -10.0 + ((row * 23) % 28)
        idx = row * 17
        while rx_s < PLACE_VB_W + 24:
            rw_s = 14.0 + ((idx * 13) % 10) + row * 1.4
            rh_s = 5.4 + ((idx * 7) % 3) * 0.6 + row * 0.4
            col = stone_palette[idx % len(stone_palette)]
            c.ellipse("ground_surface", rx_s + rw_s * 0.5, ry_s, rw_s * 0.52, rh_s, col, a=0.76)
            c.ellipse("ground_surface", rx_s + rw_s * 0.42, ry_s - rh_s * 0.25, rw_s * 0.28, rh_s * 0.30, "#F4EBE0", a=0.26)
            rx_s += rw_s + 2.4
            idx += 1
    # Scattered mineral stone flecks & mortar grain across piedra bola cobbles!
    for i in range(180):
        fx_g = 4.0 + _pseudo(i, 4.9) * 950.0
        fy_g = gy + 2.0 + _pseudo(i, 9.1) * 82.0
        c.rect("ground_surface", fx_g, fy_g, 3.2 + (i % 4) * 1.4, 1.4, ["#DFD6CE", "#645C5C", "#B4A698"][i % 3], a=0.34, rx=0.5)
    # Scattered bright orange cempasúchil marigold & magenta bougainvillea petals across cobbles!
    for i in range(64):
        px_f = 18.0 + _pseudo(i, 3.7) * 924.0
        py_f = gy + 4.0 + _pseudo(i, 8.3) * 76.0
        pcol = "#F4A226" if i % 3 == 0 else ("#E4548C" if i % 3 == 1 else "#EC7C22")
        c.ellipse("ground_surface", px_f, py_f, 2.2, 1.0, pcol, a=0.78)

    # ===== Potted Blooming Cempasúchil Marigolds & Prickly-Pear Nopal Cacti (ON ground_surface -> 100% VISIBLE!) =====
    _draw_potted_marigold(c, 58.0, gy + 11.0)
    _draw_potted_nopal(c, 184.0, gy + 11.0)
    _draw_potted_marigold(c, 316.0, gy + 10.5)
    _draw_potted_marigold(c, 646.0, gy + 10.5)
    _draw_potted_nopal(c, 832.0, gy + 11.0)
    _draw_potted_marigold(c, 922.0, gy + 11.0)

    # Cozy specialty coffee patio outside mustard café: chalkboard easel, bistro table, wooden stools & parasol!
    ax_e, ay_e = 678.0, gy + 12.0
    c.poly("ground_surface", [(ax_e - 6, ay_e), (ax_e - 4, ay_e - 15), (ax_e + 4, ay_e - 15), (ax_e + 6, ay_e)], "#4E3A2E")
    c.rect("ground_surface", ax_e - 3.6, ay_e - 13.4, 7.2, 10.6, "#283230", rx=0.4)
    for cl_i, cl_w in enumerate((4.8, 3.8, 5.2, 3.2)):
        c.rect("ground_surface", ax_e - cl_w * 0.5, ay_e - 11.5 + cl_i * 2.3, cl_w, 0.85, "#FAF2E0", a=0.72)

    btx = 720.0
    c.ellipse("ground_surface", btx + 4, gy + 11.5, 16, 3.2, "#3A3034", a=0.22)
    for ssgn in (-1, 1):
        stx = btx + ssgn * 12.5
        c.rect("ground_surface", stx - 3.2, gy + 2.5, 6.4, 1.8, "#7C5234", rx=0.5)
        c.rect("ground_surface", stx - 2.6, gy + 4.0, 1.2, 7.2, "#5A3A24")
        c.rect("ground_surface", stx + 1.4, gy + 4.0, 1.2, 7.2, "#5A3A24")
    c.rect("ground_surface", btx - 9, gy - 4.0, 18, 2.2, "#F2EAE0", rx=0.6)
    c.rect("ground_surface", btx - 1, gy - 2.0, 2.0, 12.5, "#2C282E")
    c.rect("ground_surface", btx - 5, gy + 9.5, 10, 2.0, "#2C282E")
    c.rect("ground_surface", btx - 3.6, gy - 6.8, 2.6, 2.8, "#FAF2E6", rx=0.4)
    c.rect("near_street", btx - 0.8, gy - 34, 1.6, 29, "#46382E")
    c.path("near_street", f"M{_r(btx - 20)},{_r(gy - 28)}Q{_r(btx)},{_r(gy - 44)},{_r(btx + 20)},{_r(gy - 28)}Z", fill="#E05A44")

    # Warm conical Blue-Hour glow pools beneath all 4 colonial wall sconces!
    for lxp in (20.7, 311.0, 634.0, 818.7):
        c.poly("lit_night", [(lxp - 8, gy - 54), (lxp + 8, gy - 54), (lxp + 34, gy + 32), (lxp - 34, gy + 32)], grad=lin_grad(lxp, gy - 54, lxp, gy + 32, "#FFD882", "#FFD882", 0.18, 0.0))

    # Overhead crisscrossing PAPEL PICADO framing San Matías rose window unobstructed + double Edison festoons!
    _papel_picado_garland(c, 326, 126, 376, 140, 424, 130, flags=5)
    _papel_picado_garland(c, 560, 128, 598, 140, 634, 124, flags=4)
    for y0, cy_f, y1 in ((158, 172, 156), (176, 188, 174)):
        c.cable_quad("near_street", 326, y0, 480, cy_f, 634, y1, 0.9, "#362C30")
        for i in range(7):
            t = (i + 1) / 8.0
            mt = 1.0 - t
            fx_l = mt * mt * 326 + 2 * mt * t * 480 + t * t * 634
            fy_l = mt * mt * y0 + 2 * mt * t * cy_f + t * t * y1 + 1.4
            c.ellipse("lit_night", fx_l, fy_l, 2.2, 2.4, "#FFF2BA")
            c.glow_halo(fx_l, fy_l, 12, "#FFD67E", "#EA8838", 0.48)


def build_jalatlaco() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="mx/oaxaca/jalatlaco",
        name="Jalatlaco",
        subtitle="San Matías · Muraled Alley · Oaxaca",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_san_matias(c)
    _draw_muraled_left_lane(c)
    _draw_artisan_right_lane(c)
    _draw_piedra_bola_cobbles_and_banners(c)
    return c.to_scene_dict()
