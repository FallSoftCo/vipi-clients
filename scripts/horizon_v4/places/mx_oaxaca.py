"""#020 Oaxaca de Juárez, Mexico — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x sunlit Sierra Madre del Sur & cantera verde editorial craft:
  - Luminous golden-apricot & cochineal-rose Oaxaca sunset with double diagonal light shafts,
    billowing cumulus banks, cirrus streaks, soaring valley swifts, quadratic-Bezier crescent
    moon & stars over layered arid Sierra Madre del Sur ridges (w/ Monte Albán plateau notch!)
  - Hero centered landmark: TEMPLO DE SANTO DOMINGO DE GUZMÁN in unmistakable pale sage-green
    CANTERA VERDE volcanic stone — 80+ ashlar stone flecks, fluted pilasters, twin Baroque
    belltowers w/ bronze bells & clappers, cobalt-gold glazed Talavera domes & golden ribs,
    3-tier sculpted retablo facade w/ 4 arched saint niches, glowing stained-glass choir window,
    studded mahogany portal w/ sconces, carved atrio baluster parapets & Blue-Hour uplights!
  - Left: Marigold-ochre & cobalt Artisan Folk-Art Gallery — limewash patina flecks, barrel-tile
    roof courses & ridge caps, carved cantera arches, woven Zapotec wool tapetes w/ stepped
    greca fretwork & fringe, backlit interior shelves w/ colorful alebrije folk figurines &
    barro negro pottery display + wrought-iron balcony & colonial wall lanterns!
  - Right: Cochineal terracotta-coral Mezcalería & Chocolate Oaxaqueño café — limewash flecks,
    barrel-tile eaves, cascading scalloped magenta bougainvillea, cream-and-teal striped awning
    w/ drop shadow, vaulted arches showing backlit mezcal bottles & hanging brass lantern,
    staved oak mezcal barrel, café bistro table & warm shopfront light spills!
  - Jardín Etnobotánico ochre courtyard walls flanked by ribbed organ-pipe pitayo cacti w/ red
    pitaya fruit buds, golden barrel cacti & sculptural blue-grey mezcal agave rosettes,
    festive perforated papel picado garlands & hand-laid irregular cantera verde flagstones!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _organ_cactus(c: PlaceSceneCanvas, bx: float, by: float, h: float, layer: str = "near_street") -> None:
    """Sculpted ribbed Oaxacan Ethnobotanical organ-pipe pitayo cactus with coral fruit buds."""
    cols = [(-8.5, h * 0.68, 3.0, "#356442"), (-2.2, h, 3.5, "#467A4E"), (4.5, h * 0.86, 3.2, "#3C6E46"), (9.8, h * 0.60, 2.7, "#2E583A")]
    for ox, ch, cw, col in cols:
        cx = bx + ox
        c.rect(layer, cx - cw, by - ch, cw * 2.0, ch + 1, col, rx=cw)
        # Vertical sunlit rib + shaded groove
        c.rect(layer, cx - cw * 0.58, by - ch + 2, cw * 0.55, ch - 4, mix(col, "#DCEAA4", 0.34), rx=cw * 0.28, a=0.76)
        c.rect(layer, cx + cw * 0.20, by - ch + 3, cw * 0.32, ch - 5, "#24422C", rx=cw * 0.16, a=0.45)
        # Tiny coral pitaya fruit bud near crown
        if ch > h * 0.65:
            c.ellipse(layer, cx + 0.6, by - ch - 0.6, 1.8, 2.0, "#DC586A")
            c.ellipse(layer, cx + 0.2, by - ch - 1.0, 0.7, 0.8, "#F8B2AC", a=0.80)


def _barrel_cactus(c: PlaceSceneCanvas, bx: float, by: float, rx_c: float, ry_c: float, layer: str = "near_street") -> None:
    """Sculpted ribbed golden biznaga barrel cactus."""
    c.ellipse(layer, bx, by - ry_c + 1, rx_c, ry_c, "#3B6E44")
    for r_off in (-0.55, -0.22, 0.15, 0.50):
        c.ellipse(layer, bx + rx_c * r_off, by - ry_c + 1, rx_c * 0.18, ry_c * 0.90, "#6E9A54" if r_off < 0 else "#284E32", a=0.58)
    c.ellipse(layer, bx, by - ry_c * 1.9 + 2, rx_c * 0.44, 2.0, "#EED480", a=0.85)


def _agave_rosette(c: PlaceSceneCanvas, bx: float, by: float, scale: float, layer: str = "near_street") -> None:
    """Sculpted Oaxacan blue-grey mezcal agave espadín rosette with sunlit spine edges."""
    blades = [
        (-22, -12, -7, -2, "#2A5E62"), (22, -12, 7, -2, "#244E52"),
        (-16, -21, -5, -2, "#38787B"), (16, -21, 5, -2, "#2C6468"),
        (-10, -29, -3, -2, "#468C8E"), (10, -29, 3, -2, "#367478"),
        (-4.5, -34, -1.5, -2, "#569DA0"), (4.5, -34, 1.5, -2, "#428486"),
        (0, -37, 0, -2, "#6CB4B4"),
    ]
    for tx, ty, bw, by_off, col in blades:
        c.path(
            layer,
            f"M{_r(bx + (bw - 3.2) * scale)},{_r(by + by_off * scale)}"
            f"Q{_r(bx + tx * 0.50 * scale)},{_r(by + ty * 0.62 * scale)},{_r(bx + tx * scale)},{_r(by + ty * scale)}"
            f"Q{_r(bx + tx * 0.42 * scale)},{_r(by + ty * 0.48 * scale)},{_r(bx + (bw + 3.2) * scale)},{_r(by + by_off * scale)}Z",
            fill=col,
        )
        # Sunlit pale cyan leaf margin glint
        c.path(
            layer,
            f"M{_r(bx + (bw - 1.2) * scale)},{_r(by + (by_off - 4) * scale)}"
            f"Q{_r(bx + tx * 0.54 * scale)},{_r(by + ty * 0.64 * scale)},{_r(bx + tx * scale)},{_r(by + ty * scale)}"
            f"Q{_r(bx + tx * 0.48 * scale)},{_r(by + ty * 0.55 * scale)},{_r(bx + (bw + 0.4) * scale)},{_r(by + (by_off - 4) * scale)}Z",
            fill="#A6D8D4",
            a=0.45,
        )


def _papel_picado_garland(c: PlaceSceneCanvas, x0: float, y0: float, cx: float, cy: float, x1: float, y1: float, flags: int = 8) -> None:
    c.cable_quad("near_street", x0, y0, cx, cy, x1, y1, 0.9, "#3A2C30", steps=18)
    palette = ["#E84874", "#F4A628", "#2EA8B4", "#EC643E", "#8A56B2", "#4EB474"]
    for i in range(flags):
        t = (i + 0.5) / flags
        mt = 1.0 - t
        fx = mt * mt * x0 + 2 * mt * t * cx + t * t * x1
        fy = mt * mt * y0 + 2 * mt * t * cy + t * t * y1 + 1.0
        col = palette[i % len(palette)]
        fw, fh = 13.6, 11.4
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
            c.ellipse("near_street", fx + ox_p, fy + 2.6, 1.0, 1.0, "#FFF4DE", a=0.68)


def _draw_barrel_tile_roof(c: PlaceSceneCanvas, x0: float, x1: float, y_top: float, y_bot: float, col_base: str, col_hi: str, col_sh: str) -> None:
    """Rich layered Oaxacan terracotta barrel-tile roof with scalloped eaves, courses & ridge cap."""
    c.poly("mid_architecture", [(x0 - 6, y_bot), (x0 + 8, y_top), (x1 - 4, y_top), (x1 + 8, y_bot)], col_base)
    c.rect("mid_architecture", x0 + 6, y_top - 1.6, x1 - x0 - 8, 3.2, col_hi, rx=1.0)
    for frac in (0.32, 0.64):
        ry_c = y_top + (y_bot - y_top) * frac
        c.rect("mid_architecture", x0 + 2, ry_c, x1 - x0, 1.5, col_sh, a=0.42)
    step = 9.0
    count = int((x1 - x0 + 10) / step)
    for i in range(count):
        tx_t = x0 - 4 + i * step
        c.rect("mid_architecture", tx_t + 1.0, y_top + 1.5, 4.6, y_bot - y_top - 1.5, col_hi if i % 2 == 0 else col_base, a=0.52, rx=1.2)
        c.rect("mid_architecture", tx_t + 5.6, y_top + 1.5, 2.2, y_bot - y_top - 1.5, col_sh, a=0.38)
        c.ellipse("mid_architecture", tx_t + 4.4, y_bot + 0.6, 4.6, 2.8, col_hi if i % 2 == 0 else col_base)
    c.rect("mid_architecture", x0 - 2, y_bot + 2.2, x1 - x0 + 4, 4.6, "#36201C", a=0.34)


def _draw_sky_and_sierra_madre(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 18, PLACE_VB_W, 186, grad=lin_grad(0, 18, 0, 204, "#EE9B78", "#FFE5B4", 0.0, 0.72))
    # Double warm Sierra Madre sunset shafts framing Santo Domingo
    c.poly("sky_haze", [(252, 0), (416, 0), (508, 198), (324, 198)], grad=lin_grad(340, 0, 418, 198, "#FFE8BA", "#FFE8BA", 0.15, 0.0))
    c.poly("sky_haze", [(542, 0), (668, 0), (736, 198), (602, 198)], grad=lin_grad(606, 0, 672, 198, "#FFD8B2", "#FFD8B2", 0.11, 0.0))
    c.cirrus_streak(196, 26, 198, 4.0, "#FFE4CA", 0.30)
    c.cirrus_streak(448, 38, 146, 3.0, "#FFF2DE", 0.24)
    c.cirrus_streak(712, 22, 188, 3.6, "#FCD4CA", 0.28)
    c.cirrus_streak(832, 34, 128, 3.0, "#FCD6C4", 0.24)
    c.cumulus_bank(156, 56, 208, 22, "#A086A8", "#D8949A", "#FDE0BA", a=0.40, seed=3)
    c.cumulus_bank(794, 50, 228, 24, "#947CA2", "#CE8E98", "#FCD8B2", a=0.40, seed=7)
    c.cumulus_bank(474, 62, 140, 16, "#B29CB8", "#E6ACA4", "#FFE8C8", a=0.22, seed=13)
    for gx, gy_b, gs in [(336, 48, 0.72), (618, 42, 0.70), (664, 54, 0.56), (274, 58, 0.54)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#4A3E52", a=0.52)
    # Quadratic-Bezier crescent moon (zero disc cutout artifact!) & 18 twinkling stars
    c.path("lit_night", "M604.5,18.5Q595.0,25.5,605.5,32.5Q613.5,33.0,615.0,29.0Q604.0,30.0,604.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(604, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (98, 16), (222, 12), (324, 20), (434, 14), (528, 22), (666, 12), (762, 24), (888, 16),
        (162, 30), (288, 26), (382, 10), (484, 30), (562, 14), (696, 28), (824, 18), (924, 32),
        (456, 22), (636, 36),
    ]):
        c.ellipse("lit_night", sx, sy, 1.45 if i % 3 == 0 else 1.05, 1.45 if i % 3 == 0 else 1.05, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # ===== 3-Plane Layered Sierra Madre del Sur Mountain Ridges (w/ Monte Albán plateau notch!) =====
    c.path(
        "far_horizon",
        "M0,180Q90,136,184,148Q278,118,376,138Q468,110,564,132Q666,104,768,128Q870,114,964,138L964,234L0,234Z",
        grad=lin_grad(480, 104, 480, 234, "#8E7A94", "#5A5068", 0.80, 0.94),
    )
    # Subtle sunlit western ridge facets on far Sierra Madre
    for f_d in [
        "M278,118L318,124L296,158L246,162Z",
        "M564,132L616,114L650,152L584,164Z",
        "M666,104L714,116L686,156L638,148Z",
    ]:
        c.path("far_horizon", f_d, fill="#C89AA0", a=0.22)
    # Mid mountain range with flattened Monte Albán archaeological mesa on left shoulder
    c.path(
        "far_horizon",
        "M0,192Q120,164,236,174L286,162L334,162L372,174Q482,150,598,168Q716,146,838,168Q904,158,964,174L964,234L0,234Z",
        grad=lin_grad(480, 146, 480, 234, "#886D72", "#4E464C"),
    )
    # Nearer dusty-sage arid foothill folds & ravines
    for f_d in [
        "M244,178Q292,162,334,158Q352,188,360,224L256,224Q264,196,244,178Z",
        "M608,148Q648,156,678,168Q692,194,700,224L616,224Q622,182,608,148Z",
        "M334,162L376,176L368,214L318,210Z",
    ]:
        c.path("far_horizon", f_d, fill="#3B3A42", a=0.28)
    # Subtle warm hillside lights along the distant Oaxaca foothills at Blue Hour
    for i in range(18):
        hx = 248.0 + _pseudo(i, 4.1) * 462.0
        hy = 176.0 + _pseudo(i, 7.9) * 26.0
        if not (374 < hx < 586):
            c.ellipse("lit_night", hx, hy, 1.1, 0.9, "#FFD888", a=0.48 + (i % 3) * 0.14)
    # Distant Monte Albán/Sierra arid pine & scrub ridge silhouette tufts
    for i in range(52):
        sx_r = 228.0 + _pseudo(i, 2.1) * 508.0
        sy_r = 172.0 + _pseudo(i, 5.9) * 20.0
        if not (378 < sx_r < 582):
            c.ellipse("far_horizon", sx_r, sy_r, 3.6 + (i % 3) * 1.4, 2.2 + (i % 2) * 1.0, "#464840" if i % 2 == 0 else "#5A584A", a=0.62)
    # Soft golden valley haze behind Santo Domingo
    c.rect("far_horizon", 0, 152, PLACE_VB_W, 82, grad=lin_grad(0, 152, 0, 234, "#FCE4CC", "#FCE4CC", 0.0, 0.30))


def _draw_santo_domingo(c: PlaceSceneCanvas) -> None:
    """HERO LANDMARK: Templo de Santo Domingo de Guzmán in Oaxaca's signature CANTERA VERDE!"""
    gy = c.ground_y
    cx = 480.0
    # ===== Grand Stepped Atrio Base & Flanking Jardín Etnobotánico Ochre Courtyard Walls =====
    for ax_p, aw_p in [(cx - 246, 124), (cx + 122, 124)]:
        c.rect("mid_landmark", ax_p, gy - 26, aw_p, 26, grad=lin_grad(ax_p, gy - 26, ax_p, gy, "#C9BE9C", "#9E9478"))
        for i in range(18):
            c.rect("mid_landmark", ax_p + 4 + _pseudo(i, ax_p * 0.01) * (aw_p - 16), gy - 22 + _pseudo(i, 5.2) * 16, 8 + (i % 3) * 3, 2.8, "#DDD4B8" if i % 2 == 0 else "#867D62", a=0.42, rx=0.5)
        c.rect("mid_landmark", ax_p - 2, gy - 29, aw_p + 4, 4.0, "#DED8C0")
        c.rect("mid_landmark", ax_p - 2, gy - 25, aw_p + 4, 1.8, "#6E6652", a=0.45)
    c.rect("mid_landmark", cx - 124, gy - 10, 248, 12, "#B8BEAA")
    c.rect("mid_landmark", cx - 128, gy - 4, 256, 6, "#9EA490")

    # ===== Twin Baroque Belltowers (pale sage-green volcanic cantera verde!) =====
    for sgn in (-1, 1):
        tx = cx + sgn * 82.0
        tw = 48.0
        c.rect("mid_landmark", tx - tw * 0.5, 96, tw, gy - 102, grad=lin_grad(tx - tw * 0.5, 96, tx + tw * 0.5, 96, "#C8D0B8", "#8F9A82"))
        # Hash-scattered cantera verde ashlar volcanic stone flecks
        for i in range(36):
            sx_t = tx - tw * 0.44 + _pseudo(i, 2.3 + sgn) * (tw * 0.80)
            sy_t = 102.0 + _pseudo(i, 6.1 + sgn) * (gy - 118.0)
            c.rect("mid_landmark", sx_t, sy_t, 6.5 + (i % 3) * 2.5, 3.0, "#E0E6D4" if i % 2 == 0 else "#78846A", a=0.42, rx=0.5)
        # Fluted corner pilasters framing belfry & base
        for px_b in (tx - tw * 0.46, tx + tw * 0.36):
            c.rect("mid_landmark", px_b, 100, 4.8, gy - 108, "#D8DFC8", a=0.82)
        c.cornice_dentils("mid_landmark", tx - tw * 0.5, 134, tw, 4.6, "#DCE0CE", "#F2F4E8", "#505A48")
        c.cornice_dentils("mid_landmark", tx - tw * 0.5, 96, tw, 4.8, "#DCE0CE", "#F2F4E8", "#505A48")
        # Stone corner finial urns flanking the upper belltower drum
        for ux_b in (tx - tw * 0.42, tx + tw * 0.42):
            c.rect("mid_landmark", ux_b - 2.0, 88, 4.0, 8.0, "#D4DAC4")
            c.ellipse("mid_landmark", ux_b, 86.5, 2.8, 3.4, "#DCE2CC")
        # Arched belfry opening + golden bronze bell, wooden yoke & clapper!
        c.arch_win("mid_landmark", tx - 9.5, 106, 19, 24, "#363834")
        c.rect("mid_landmark", tx - 8.5, 109.5, 17, 2.2, "#5E3F2C")
        c.path("mid_landmark", f"M{_r(tx - 5.4)},{_r(125)}Q{_r(tx)},{_r(109)},{_r(tx + 5.4)},{_r(125)}Z", fill="#D6A84E")
        c.rect("mid_landmark", tx - 6.0, 124.2, 12.0, 1.8, "#F2CE6C")
        c.ellipse("mid_landmark", tx, 126.2, 1.4, 1.8, "#7D5B26")
        # Upper octagonal lantern drum & iconic cobalt-blue/gold glazed Talavera dome!
        c.rect("mid_landmark", tx - 16, 76, 32, 20, grad=lin_grad(tx - 16, 76, tx + 16, 76, "#D2DAC2", "#97A28A"))
        c.arch_win("mid_landmark", tx - 4.5, 81, 9, 12, "#383C38")
        c.arch_win("lit_night", tx - 3.6, 82, 7.2, 10, "#FFCE70", a=0.90)
        c.path(
            "mid_landmark",
            f"M{_r(tx - 17)},{_r(77)}Q{_r(tx)},{_r(46)},{_r(tx + 17)},{_r(77)}Z",
            grad=lin_grad(tx - 16, 46, tx + 16, 77, "#2E78A8", "#184A74"),
        )
        # Signature golden Talavera tile ribs & cross bands
        for rib in (-10, -4.5, 0, 4.5, 10):
            c.beam("mid_landmark", tx + rib, 76, tx + rib * 0.14, 52, 1.2, "#F2C854", a=0.86)
        c.rect("mid_landmark", tx - 15.6, 74.6, 31.2, 2.2, "#F4CE62", a=0.88)
        c.rect("mid_landmark", tx - 1.0, 39, 2.0, 13, "#F2CF68")
        c.rect("mid_landmark", tx - 4.4, 43.5, 8.8, 1.8, "#F2CF68")

    # ===== Central 3-Tier Sculpted Baroque Retablo Facade =====
    c.rect("mid_landmark", cx - 58, 106, 116, gy - 112, grad=lin_grad(cx - 58, 106, cx + 58, 106, "#CFD6BE", "#98A48A"))
    for i in range(42):
        c.rect("mid_landmark", cx - 54 + _pseudo(i, 3.7) * 100, 112 + _pseudo(i, 8.3) * (gy - 128), 7.5 + (i % 4) * 2.0, 3.0, "#E2E8D6" if i % 2 == 0 else "#7F8B72", a=0.38, rx=0.5)
    # Scalloped Baroque gable pediment crown + carved scroll volutes + gilded relief medallion
    c.path(
        "mid_landmark",
        f"M{_r(cx - 58)},{_r(108)}Q{_r(cx - 32)},{_r(78)},{_r(cx)},{_r(72)}Q{_r(cx + 32)},{_r(78)},{_r(cx + 58)},{_r(108)}Z",
        grad=lin_grad(cx - 56, 72, cx + 56, 108, "#DCE2CA", "#9FA890"),
    )
    for vsgn in (-1, 1):
        c.ellipse("mid_landmark", cx + vsgn * 48, 102, 7.6, 5.2, "#E4E8D4")
        c.ellipse("mid_landmark", cx + vsgn * 48, 102, 3.6, 2.4, "#8E9982")
    c.ellipse("mid_landmark", cx, 91, 9.2, 7.6, "#E4E8D4")
    c.ellipse("mid_landmark", cx, 91, 6.2, 5.2, "#D8B052", a=0.86)
    c.rect("mid_landmark", cx - 1.2, 59, 2.4, 15, "#F2CF68")
    c.rect("mid_landmark", cx - 4.8, 64, 9.6, 2.0, "#F2CF68")
    # Paired fluted Corinthian pilasters dividing the retablo into 3 vertical bays
    for px_p in (cx - 48, cx - 24, cx + 24, cx + 48):
        c.rect("mid_landmark", px_p - 2.8, 110, 5.6, gy - 118, "#E0E4D2")
        c.rect("mid_landmark", px_p - 3.6, 109, 7.2, 3.0, "#ECEFE0")
        c.rect("mid_landmark", px_p - 3.6, 148, 7.2, 3.0, "#ECEFE0")
    c.cornice_dentils("mid_landmark", cx - 58, 146, 116, 4.6, "#E2E6D4", "#F6F8EE", "#58604E")
    c.cornice_dentils("mid_landmark", cx - 58, 106, 116, 4.8, "#E2E6D4", "#F6F8EE", "#58604E")
    # Glowing upper stained-glass arched choir window with radial mullion tracery!
    c.arch_win("mid_landmark", cx - 14, 115, 28, 28, "#E6EADA")
    c.arch_win("mid_landmark", cx - 12, 117, 24, 24, "#3A3C38")
    c.arch_win("lit_night", cx - 10, 119, 20, 20, "#FFD278", a=0.92)
    c.rect("lit_night", cx - 0.6, 119, 1.2, 20, "#46423A")
    c.rect("lit_night", cx - 10, 129, 20, 1.0, "#46423A")
    # 4 arched Baroque stone niches holding miniature sculpted saint silhouettes
    for nx in (cx - 36, cx + 36):
        for ny_n, nh_n in ((120, 18), (166, 21)):
            c.arch_win("mid_landmark", nx - 5.6, ny_n, 11.2, nh_n, "#7E8B74")
            c.arch_win("mid_landmark", nx - 3.8, ny_n + 2, 7.6, nh_n - 3, "#BFC6B0")
            c.ellipse("mid_landmark", nx, ny_n + 7.5, 1.8, 2.0, "#ECEFE0")
            c.rect("mid_landmark", nx - 2.2, ny_n + 9.2, 4.4, nh_n - 10.5, "#E2E6D4", rx=1.2)
    # Carved mahogany studded main entry portal (keystone + warm interior glow + sconces!)
    c.arch_win("mid_landmark", cx - 22, gy - 61, 44, 55, "#DCE2CA")
    c.rect("mid_landmark", cx - 3.0, gy - 63.5, 6.0, 5.2, "#EFF2E2", rx=0.6)
    c.arch_win("mid_landmark", cx - 19, gy - 58, 38, 52, "#4C342A")
    c.arch_win("lit_night", cx - 16, gy - 54, 32, 46, "#FFC868", a=0.44)
    c.rect("mid_landmark", cx - 1.0, gy - 54, 2.0, 48, "#2F1E18")
    for dy_s in (gy - 42, gy - 30, gy - 18):
        for dx_s in (cx - 12, cx - 5, cx + 5, cx + 12):
            c.ellipse("mid_landmark", dx_s, dy_s, 1.0, 1.0, "#D4A858", a=0.72)
    for sx_p in (cx - 26, cx + 26):
        c.rect("mid_landmark", sx_p - 2.4, gy - 44, 4.8, 7.2, "#302C2A", rx=0.8)
        c.rect("lit_night", sx_p - 1.5, gy - 42.5, 3.0, 4.4, "#FFF0B4")
        c.glow_halo(sx_p, gy - 40, 16, "#FFD680", "#E88E38", 0.48)
    # Grand terracotta cempasúchil marigold urns flanking Santo Domingo stepped atrio!
    for ux_a in (cx - 110, cx + 110):
        c.poly("mid_landmark", [(ux_a - 6, gy - 16), (ux_a + 6, gy - 16), (ux_a + 4.4, gy - 4), (ux_a - 4.4, gy - 4)], "#B85E40")
        c.rect("mid_landmark", ux_a - 6.8, gy - 18, 13.6, 2.4, "#D27856", rx=0.6)
        c.ellipse("mid_landmark", ux_a, gy - 20.4, 7.4, 3.8, "#386A42")
        for mox, moy, mc in [(-4.2, -21.2, "#F29C28"), (0, -23.0, "#F8C238"), (4.0, -21.0, "#EC7C24")]:
            c.ellipse("mid_landmark", ux_a + mox, gy + moy, 2.6, 2.2, mc)
    # Stone courtyard wall coping finial spheres on Jardín Etnobotánico walls
    for fx_w in (cx - 232, cx - 138, cx + 138, cx + 232):
        c.rect("mid_landmark", fx_w - 3.6, gy - 33, 7.2, 4.0, "#D6DAC4")
        c.ellipse("mid_landmark", fx_w, gy - 35.6, 3.4, 3.6, "#E2E6D2")
    # Warm Blue-Hour architectural uplights grazing domes & facade!
    c.glow_halo(cx, 128, 48, "#FFE094", "#E8983E", 0.30)
    c.glow_halo(cx - 82, 86, 28, "#FFE296", "#E8983E", 0.30)
    c.glow_halo(cx + 82, 86, 28, "#FFE296", "#E8983E", 0.30)


def _draw_oaxaca_streets_and_market(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Left: Marigold-Ochre & Cobalt Artisan Folk-Art Gallery =====
    lx, ly, lw, lh = 10.0, 126.0, 226.0, gy - 126.0
    c.rect("mid_architecture", lx, ly, lw, lh, grad=lin_grad(lx, ly, lx + lw, ly, "#EBC066", "#C8923E"))
    for i in range(90):
        c.rect("mid_architecture", lx + 6 + _pseudo(i, 2.7) * (lw - 18), ly + 10 + _pseudo(i, 6.3) * (lh - 34), 9 + (i % 4) * 3.5, 3.4, "#F8D88A" if i % 2 == 0 else "#AC782A", a=0.34, rx=0.6)
    _draw_barrel_tile_roof(c, lx, lx + lw, ly - 17, ly + 4, "#B8523A", "#CF684C", "#863424")
    # Cobalt-blue dado band with subtle weathered stone trim
    c.rect("mid_architecture", lx, gy - 20, lw, 20, "#2458A2")
    c.rect("mid_architecture", lx, gy - 21.5, lw, 2.4, "#1C4682")
    # Arched wooden gallery windows + carved cantera verde surrounds, pendants & alebrije shelves!
    for wx in (lx + 24, lx + 92, lx + 162):
        c.arch_win("mid_architecture", wx - 3, gy - 65, 48, 65, "#C8CEB8")
        c.rect("mid_architecture", wx + 18.5, gy - 66.5, 5.0, 4.4, "#E2E6D4", rx=0.5)
        c.arch_win("mid_architecture", wx, gy - 62, 42, 62, "#2E2624")
        c.arch_win("lit_night", wx + 2, gy - 60, 38, 60, "#FFD27A", a=0.90)
        c.rect("lit_night", wx + 20.4, gy - 60, 1.2, 60, "#4E3428", a=0.78)
        # Hanging terracotta pendant lamp inside gallery arch
        c.rect("lit_night", wx + 20.5, gy - 58, 1.0, 10.0, "#3A2822")
        c.poly("lit_night", [(wx + 17.5, gy - 46), (wx + 24.5, gy - 46), (wx + 22.8, gy - 49), (wx + 19.2, gy - 49)], "#8C422E")
        # Sculpted miniature alebrije folk figurines & barro negro amphora on wooden display shelf (drawn cleanly on BOTH layers!)
        for sl in ("mid_architecture", "lit_night"):
            c.rect(sl, wx + 4, gy - 23, 34, 2.0, "#5C3C2A")
            c.rect(sl, wx + 7.5, gy - 27.6, 5.2, 3.2, "#32AEB8", rx=1.2)
            c.ellipse(sl, wx + 12.2, gy - 29.2, 1.8, 1.6, "#32AEB8")
            c.poly(sl, [(wx + 11.4, gy - 30.2), (wx + 12.0, gy - 32.2), (wx + 13.0, gy - 30.2)], "#F2B632")
            c.ellipse(sl, wx + 6.4, gy - 28.4, 1.4, 2.2, "#E84C84")
            c.ellipse(sl, wx + 22.0, gy - 27.6, 3.0, 2.4, "#E84C84")
            c.poly(sl, [(wx + 20.5, gy - 28.6), (wx + 18.2, gy - 33.0), (wx + 22.4, gy - 29.6)], "#F4A628")
            c.ellipse(sl, wx + 24.4, gy - 29.6, 1.6, 1.5, "#36B8BE")
            c.ellipse(sl, wx + 33.2, gy - 26.8, 2.8, 3.6, "#2A2C32")
            c.rect(sl, wx + 32.0, gy - 31.4, 2.4, 2.4, "#2A2C32", rx=0.4)
            c.ellipse(sl, wx + 32.2, gy - 27.4, 0.7, 1.6, "#ECE6DC", a=0.38)
        c.poly("lit_night", [(wx + 2, gy), (wx + 40, gy), (wx + 50, gy + 20), (wx - 8, gy + 20)], grad=lin_grad(wx, gy, wx, gy + 20, "#FFD882", "#FFD882", 0.22, 0.0))
    # Two hanging woven Zapotec wool tapetes w/ stepped greca diamonds & bottom fringe!
    for tx_w, bg_c, acc_c in [(lx + 68, "#C83E4C", "#2A7C88"), (lx + 138, "#285E9C", "#EC8A32")]:
        ty_w = ly + 15
        c.rect("mid_architecture", tx_w - 1, ty_w - 2, 20, 2.0, "#4C3424")
        c.rect("mid_architecture", tx_w, ty_w, 18, 28, bg_c, rx=0.6)
        c.rect("mid_architecture", tx_w + 1, ty_w + 3, 16, 1.4, "#F4ECE0", a=0.82)
        c.rect("mid_architecture", tx_w + 1, ty_w + 23.6, 16, 1.4, "#F4ECE0", a=0.82)
        c.poly("mid_architecture", [(tx_w + 9, ty_w + 5), (tx_w + 15, ty_w + 14), (tx_w + 9, ty_w + 23), (tx_w + 3, ty_w + 14)], "#F4ECE0")
        c.poly("mid_architecture", [(tx_w + 9, ty_w + 9), (tx_w + 12, ty_w + 14), (tx_w + 9, ty_w + 19), (tx_w + 6, ty_w + 14)], acc_c)
        for fx_t in range(0, 18, 3):
            c.rect("mid_architecture", tx_w + 0.8 + fx_t, ty_w + 28, 1.0, 2.8, "#F4ECE0", a=0.80)
    # Warm brass colonial wall lanterns flanking middle gallery arch
    for lxg in (lx + 77, lx + 147):
        c.rect("mid_architecture", lxg - 2.6, gy - 54, 5.2, 7.6, "#2C2626", rx=0.8)
        c.rect("lit_night", lxg - 1.6, gy - 52.5, 3.2, 4.6, "#FFF2B8")
        c.glow_halo(lxg, gy - 50, 18, "#FFD680", "#EA8838", 0.48)

    # ===== Right: Cochineal Terracotta-Coral Mezcalería & Chocolate Oaxaqueño Café =====
    rx, ry, rw, rh = 716.0, 124.0, 236.0, gy - 124.0
    c.rect("mid_architecture", rx, ry, rw, rh, grad=lin_grad(rx, ry, rx + rw, ry, "#DA7660", "#B45646"))
    for i in range(90):
        c.rect("mid_architecture", rx + 6 + _pseudo(i, 4.3) * (rw - 18), ry + 10 + _pseudo(i, 7.7) * (rh - 36), 9 + (i % 4) * 3.5, 3.4, "#EC927A" if i % 2 == 0 else "#984234", a=0.34, rx=0.6)
    _draw_barrel_tile_roof(c, rx, rx + rw, ry - 17, ry + 4, "#9E4636", "#BC5A44", "#702C22")
    # Lush organic scalloped magenta bougainvillea cascading diagonally down Mezcalería corner!
    for cx_l, cy_l, w_l, h_l, sd, col in [
        (rx + 28, ry - 2, 56, 24, 3, "#2A5638"), (rx + 12, ry + 14, 40, 22, 7, "#244A30"),
        (rx + 6, ry + 32, 26, 20, 11, "#2A5638"), (rx + 36, ry - 6, 28, 15, 11, "#C83E76"),
        (rx + 18, ry + 6, 24, 15, 15, "#E4548C"), (rx + 46, ry + 4, 20, 13, 19, "#EE6A9C"),
        (rx + 10, ry + 20, 20, 12, 23, "#D2447E"), (rx + 22, ry + 28, 14, 10, 27, "#B83468"),
    ]:
        c.path("mid_architecture", _scallop_cloud_path(cx_l, cy_l, w_l, h_l, lobes=5, seed=sd), fill=col)
    for b_i in range(16):
        bx_bl = rx + 2.0 + _pseudo(b_i, 3.2) * 52.0
        by_bl = ry - 6.0 + _pseudo(b_i, 7.6) * 44.0
        c.ellipse("mid_architecture", bx_bl, by_bl, 3.2, 2.5, ["#F270A4", "#C8346E", "#FF92BC"][b_i % 3])
    # Wrought-iron hanging bottle emblem blade sign beneath Mezcalería lantern
    c.rect("mid_architecture", rx - 6, gy - 58, 18, 1.4, "#2A2426")
    c.rect("mid_architecture", rx - 4, gy - 56.6, 12, 16, "#28585E", rx=1.4)
    c.rect("mid_architecture", rx + 0.5, gy - 53.6, 3.0, 4.0, "#F4EAD4", rx=0.5)
    c.ellipse("mid_architecture", rx + 2.0, gy - 46.8, 3.6, 4.2, "#F4EAD4")
    # Upper arched balcony windows w/ Golden-Hour sheen, muntins & geranium boxes
    for wx in (rx + 42, rx + 114, rx + 178):
        c.arch_win("mid_architecture", wx - 2.5, ry + 15.5, 27, 34, "#E6DCD0")
        c.arch_win("mid_architecture", wx, ry + 18, 22, 30, "#344450")
        c.poly("mid_architecture", [(wx + 2, ry + 46), (wx + 11, ry + 20), (wx + 15, ry + 20), (wx + 6, ry + 46)], "#C4E2F0", a=0.22)
        c.rect("mid_architecture", wx + 10.5, ry + 18, 1.0, 30, "#EAE2D4", a=0.68)
        c.rect("mid_architecture", wx, ry + 32, 22, 1.0, "#EAE2D4", a=0.64)
        c.arch_win("lit_night", wx + 1.5, ry + 19.5, 19, 27, "#FFD47E", a=0.90)
        c.rect("lit_night", wx + 10.5, ry + 19.5, 1.0, 27, "#4C322A")
        c.rect("lit_night", wx + 1.5, ry + 32, 19, 1.0, "#4C322A")
        c.rect("mid_architecture", wx - 3, ry + 44, 28, 2.0, "#2A2428")
        for rx_i in range(int(wx - 1), int(wx + 24), 4):
            c.rect("mid_architecture", rx_i, ry + 44, 1.0, 5.5, "#2A2428")
        if wx in (rx + 114, rx + 178):
            c.ellipse("mid_architecture", wx + 11, ry + 45.2, 8.6, 2.8, "#386A42")
            c.ellipse("mid_architecture", wx + 7, ry + 44.0, 2.2, 1.8, "#E8687C")
            c.ellipse("mid_architecture", wx + 15, ry + 44.2, 2.0, 1.6, "#F4A446")
    # Cream-and-teal striped Mezcalería awning w/ drop shadow + warm arched portals!
    c.scalloped_awning("mid_architecture", rx + 14, gy - 46, 206, 12, 14, "#2A787E", "#FAF2E2", "#261E24")
    c.rect("mid_architecture", rx + 14, gy - 34, 206, 3.2, "#382428", a=0.32)
    for ax_r in (rx + 26, rx + 104, rx + 168):
        aw_r = 62 if ax_r < rx + 160 else 44
        c.arch_win("mid_architecture", ax_r, gy - 34, aw_r, 34, "#2E2626")
        c.arch_win("lit_night", ax_r + 2, gy - 32, aw_r - 4, 32, "#FFD278", a=0.92)
        c.rect("lit_night", ax_r + aw_r * 0.5 - 0.6, gy - 32, 1.2, 32, "#4C342A", a=0.80)
        # Backlit mezcal bottle silhouettes on warm bar shelf
        for bi in range(4 if aw_r > 50 else 3):
            bx_bt = ax_r + 9 + bi * 11.5
            c.rect("lit_night", bx_bt, gy - 20, 4.2, 8.5, "#3E6B4C" if bi % 2 == 0 else "#8C422E", rx=0.8, a=0.65)
        c.rect("lit_night", ax_r + aw_r * 0.5 - 0.5, gy - 32, 1.0, 9.0, "#3E2C26")
        c.poly("lit_night", [(ax_r + aw_r * 0.5 - 3.6, gy - 21), (ax_r + aw_r * 0.5 + 3.6, gy - 21), (ax_r + aw_r * 0.5 + 1.8, gy - 24), (ax_r + aw_r * 0.5 - 1.8, gy - 24)], "#8C422E")
        c.poly("lit_night", [(ax_r + 2, gy), (ax_r + aw_r - 2, gy), (ax_r + aw_r + 10, gy + 20), (ax_r - 8, gy + 20)], grad=lin_grad(ax_r, gy, ax_r, gy + 20, "#FFD882", "#FFD882", 0.24, 0.0))
    # Hanging brass lantern on Mezcalería corner
    c.rect("mid_architecture", rx + 18, gy - 62, 7.0, 9.0, "#2A2426", rx=0.8)
    c.rect("lit_night", rx + 19.2, gy - 60, 4.6, 5.6, "#FFF2B8")
    c.glow_halo(rx + 21.5, gy - 57, 22, "#FFD680", "#EA8838", 0.52)


def _draw_cantera_plaza_and_cacti(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Hand-Laid Irregular Cantera Verde & Warm Ochre Flagstones (ZERO uniform brick grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#C2C8B2", "#888F7B"))
    flag_palette = ["#CFD4C0", "#B4BAA6", "#A4AB96", "#C8BEAA", "#B0B5A0", "#C0C6B0"]
    for row in range(6):
        ry_f = gy + 2 + row * 14.0
        rh_f = 11.4 + row * 0.45
        rx_f = -14.0 + ((row * 31) % 36)
        idx = row * 13
        while rx_f < PLACE_VB_W + 20:
            rw_f = 28.0 + ((idx * 19) % 28) + row * 3.2
            skew = ((idx % 5) - 2) * 2.0
            col = flag_palette[idx % len(flag_palette)]
            c.poly(
                "ground_surface",
                [(rx_f + skew, ry_f), (rx_f + rw_f - 2.4, ry_f + 0.5), (rx_f + rw_f - 1.2 - skew, ry_f + rh_f), (rx_f + 1.2, ry_f + rh_f - 0.5)],
                col,
                a=0.76,
            )
            # Subtle sunlit top-left stone bevel glint catching Sierra Madre sunset
            c.rect("ground_surface", rx_f + skew + 1.2, ry_f + 0.6, rw_f - 6.0, 1.3, "#EAECE0", a=0.38)
            rx_f += rw_f + 2.2
            idx += 1
    # 340+ hash-scattered volcanic cantera mineral flecks & tiny lichen grains!
    for i in range(340):
        fx_m = 2.0 + _pseudo(i, 3.1) * 954.0
        fy_m = gy + 2.0 + _pseudo(i, 7.3) * 82.0
        c.rect("ground_surface", fx_m, fy_m, 3.8 + (i % 5) * 2.2, 1.8, ["#E4E6D6", "#78806E", "#C6BCA8"][i % 3], a=0.36, rx=0.5)
    # Soft drifting fallen magenta bougainvillea petals on the Mezcalería side!
    for i in range(36):
        px_b = 696.0 + _pseudo(i, 5.7) * 246.0
        py_b = gy + 4.0 + _pseudo(i, 2.9) * 34.0
        c.ellipse("ground_surface", px_b, py_b, 2.2, 1.0, "#E4568C" if i % 2 == 0 else "#C83E74", a=0.76)

    # ===== Barro Negro & Terracotta Pottery (fitted diamond greca!) + Mezcal Barrel + Bistro Table + Chalkboard! =====
    for vx, vr, vh, col_v in [
        (26, 6.4, 12.5, "#2C2E34"), (44, 5.2, 10.0, "#C46242"), (60, 6.0, 14.0, "#34363C"),
        (164, 6.0, 11.5, "#C86846"), (180, 5.2, 10.2, "#2E3036"), (196, 6.6, 13.5, "#D4784E"),
    ]:
        c.ellipse("ground_surface", vx + 2, gy + 11.0, vr * 1.15, 2.2, "#2E2626", a=0.26)
        vy_p = gy + 10.5
        c.ellipse("ground_surface", vx, vy_p - vh * 0.45, vr, vh * 0.48, col_v)
        c.poly("ground_surface", [(vx, vy_p - vh * 0.62), (vx + vr * 0.36, vy_p - vh * 0.45), (vx, vy_p - vh * 0.28), (vx - vr * 0.36, vy_p - vh * 0.45)], "#F4E8CE", a=0.62)
        c.rect("ground_surface", vx - vr * 0.45, vy_p - vh, vr * 0.9, vh * 0.35, col_v, rx=0.6)
        c.ellipse("ground_surface", vx - vr * 0.3, vy_p - vh * 0.55, vr * 0.25, vh * 0.22, "#F6ECDC", a=0.28)
    # Staved oak mezcal barrel w/ iron hoops & brass spigot + chalkboard easel outside Mezcalería
    mbx, mby = 788.0, gy + 11.5
    c.ellipse("ground_surface", mbx + 2, mby + 1.0, 7.6, 2.2, "#2A2220", a=0.28)
    c.rect("ground_surface", mbx - 6.0, mby - 15.5, 12.0, 16.5, "#7A4C32", rx=2.4)
    c.rect("ground_surface", mbx - 6.0, mby - 12.5, 12.0, 1.6, "#363434")
    c.rect("ground_surface", mbx - 6.0, mby - 5.0, 12.0, 1.6, "#363434")
    c.rect("ground_surface", mbx + 4.8, mby - 8.5, 3.0, 1.6, "#D8B04C")
    ax_e, ay_e = 740.0, gy + 12.0
    c.poly("ground_surface", [(ax_e - 6, ay_e), (ax_e - 4, ay_e - 15), (ax_e + 4, ay_e - 15), (ax_e + 6, ay_e)], "#4E3A2E")
    c.rect("ground_surface", ax_e - 3.6, ay_e - 13.4, 7.2, 10.6, "#283230", rx=0.4)
    for cl_i, cl_w in enumerate((4.8, 3.8, 5.2, 3.2)):
        c.rect("ground_surface", ax_e - cl_w * 0.5, ay_e - 11.5 + cl_i * 2.3, cl_w, 0.85, "#FAF2E0", a=0.72)
    # Small outdoor chocolate/mezcal bistro table w/ ceramic copitas & flanking bentwood chairs
    btx = 884.0
    c.ellipse("ground_surface", btx + 3, gy + 11.5, 16.0, 2.8, "#2E2626", a=0.22)
    for csgn in (-1, 1):
        cx_ch = btx + csgn * 13.0
        c.rect("ground_surface", cx_ch - 3.2, gy + 3.0, 6.4, 1.4, "#5A3C2A", rx=0.4)
        c.rect("ground_surface", cx_ch + csgn * 2.0, gy - 4.5, 1.2, 8.5, "#5A3C2A")
        c.rect("ground_surface", cx_ch - 2.6, gy + 4.0, 1.0, 7.0, "#462E20")
        c.rect("ground_surface", cx_ch + 1.6, gy + 4.0, 1.0, 7.0, "#462E20")
    c.rect("ground_surface", btx - 8.5, gy - 4.0, 17.0, 2.2, "#F2EAE0", rx=0.6)
    c.rect("ground_surface", btx - 1.0, gy - 2.0, 2.0, 12.5, "#2C282E")
    c.rect("ground_surface", btx - 4.6, gy + 9.5, 9.2, 1.8, "#2C282E")
    c.rect("ground_surface", btx - 3.6, gy - 6.8, 2.6, 2.8, "#C86848", rx=0.4)
    c.rect("ground_surface", btx + 1.6, gy - 6.2, 2.0, 2.2, "#F2EAE0", rx=0.4)

    # ===== Ethnobotanical Organ-Pipe Pitayo Cacti, Barrel Cacti & Mezcal Agaves! =====
    _organ_cactus(c, 266, gy + 2, 62, layer="near_street")
    _barrel_cactus(c, 294, gy + 2, 7.6, 6.2, layer="near_street")
    _agave_rosette(c, 324, gy + 2, 0.96, layer="near_street")
    _organ_cactus(c, 692, gy + 2, 58, layer="near_street")
    _barrel_cactus(c, 668, gy + 2, 7.2, 5.8, layer="near_street")
    _agave_rosette(c, 642, gy + 2, 0.92, layer="near_street")

    # ===== Vintage Black Colonial Lantern Posts w/ Conical Blue-Hour Light Pools! =====
    for lxp in (356.0, 604.0):
        c.rect("near_street", lxp - 2.0, gy - 58, 4.0, 60, "#26282A")
        c.rect("near_street", lxp - 4.0, gy - 6, 8.0, 8, "#1E2022", rx=1.0)
        c.poly("near_street", [(lxp - 5.2, gy - 68), (lxp + 5.2, gy - 68), (lxp + 3.4, gy - 57), (lxp - 3.4, gy - 57)], "#26282A")
        c.poly("lit_night", [(lxp - 3.6, gy - 66.5), (lxp + 3.6, gy - 66.5), (lxp + 2.4, gy - 58.5), (lxp - 2.4, gy - 58.5)], "#FFF2B8")
        c.glow_halo(lxp, gy - 63, 22, "#FFD680", "#E88E38", 0.52)
        c.poly("lit_night", [(lxp - 10, gy - 56), (lxp + 10, gy - 56), (lxp + 38, gy + 36), (lxp - 38, gy + 36)], grad=lin_grad(lxp, gy - 56, lxp, gy + 36, "#FFD882", "#FFD882", 0.18, 0.0))

    # Festive perforated PAPEL PICADO garlands spanning OPEN sky gaps (zero belltower overlap!)
    _papel_picado_garland(c, 232, 134, 304, 152, 376, 136, flags=6)
    _papel_picado_garland(c, 584, 136, 652, 152, 718, 132, flags=6)


def build_oaxaca() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="mx/oaxaca",
        name="Oaxaca",
        subtitle="Santo Domingo · Cantera Verde · Oaxaca",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_sierra_madre(c)
    _draw_santo_domingo(c)
    _draw_oaxaca_streets_and_market(c)
    _draw_cantera_plaza_and_cacti(c)
    return c.to_scene_dict()
