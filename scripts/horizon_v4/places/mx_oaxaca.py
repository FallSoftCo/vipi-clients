"""#020 Oaxaca, Mexico — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x sunlit Sierra Madre & cantera verde editorial craft:
  - Luminous terracotta-apricot & rose sunset drifting over the layered Sierra Madre del Sur
    mountain ridges behind the Valley of Oaxaca
  - Star hero landmark centered on the broad Andador plaza:
    * TEMPLO DE SANTO DOMINGO DE GUZMÁN in unmistakable pale sage-green CANTERA VERDE stone!
      Twin carved Baroque belltowers w/ arched belfries, bronze bells, cobalt-and-gold glazed
      tile domes & gilded crosses, sculpted 3-tier retablo facade w/ pilasters & glowing arch!
  - Left: Marigold-ochre & cobalt artisan gallery with scalloped terracotta barrel-tile eaves,
    woven Zapotec tapete wall textile, and Oaxacan barro negro + terracotta pottery display!
  - Right: Terracotta-coral mezcaleria & café with colonial portal arches, pendant lamps,
    striped awning, hanging brass lantern & scalloped cascading bougainvillea!
  - Ethnobotanical Garden nod: tall sculpted organ-pipe cacti & blue-green agave rosettes
    framing the green-cantera flagstone Andador Turístico + festive papel picado garlands!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _organ_cactus(c: PlaceSceneCanvas, bx: float, by: float, h: float, layer: str = "near_street") -> None:
    """Iconic Oaxacan Ethnobotanical Garden organ-pipe cactus cluster."""
    cols = [(-7, h * 0.72, 2.8, "#3B6B46"), (0, h, 3.2, "#4A8052"), (7, h * 0.84, 2.8, "#356240")]
    for ox, ch, cw, col in cols:
        cx = bx + ox
        c.rect(layer, cx - cw, by - ch, cw * 2.0, ch + 1, col, rx=cw)
        c.rect(layer, cx - cw * 0.6, by - ch + 2, cw * 0.65, ch - 4, mix(col, "#D8E8A8", 0.30), rx=cw * 0.35, a=0.72)


def _agave_rosette(c: PlaceSceneCanvas, bx: float, by: float, scale: float, layer: str = "near_street") -> None:
    """Sculpted Oaxacan blue-green mezcal agave rosette."""
    blades = [
        (-20, -14, -7, -2, "#2F6668"), (20, -14, 7, -2, "#28585A"),
        (-13, -24, -4, -2, "#428486"), (13, -24, 4, -2, "#326B6E"),
        (-6, -32, -2, -2, "#52989A"), (6, -32, 2, -2, "#3E7E80"),
        (0, -35, 0, -2, "#66AEAE"),
    ]
    for tx, ty, bw, by_off, col in blades:
        c.path(
            layer,
            f"M{_r(bx + (bw - 3.2) * scale)},{_r(by + by_off * scale)}"
            f"Q{_r(bx + tx * 0.52 * scale)},{_r(by + ty * 0.62 * scale)},{_r(bx + tx * scale)},{_r(by + ty * scale)}"
            f"Q{_r(bx + tx * 0.42 * scale)},{_r(by + ty * 0.48 * scale)},{_r(bx + (bw + 3.2) * scale)},{_r(by + by_off * scale)}Z",
            fill=col,
        )


def _papel_picado_garland(c: PlaceSceneCanvas, x0: float, y0: float, cx: float, cy: float, x1: float, y1: float, flags: int = 10) -> None:
    c.cable_quad("near_street", x0, y0, cx, cy, x1, y1, 0.9, "#3A2C30", steps=18)
    palette = ["#E84874", "#F4A628", "#2EA8B4", "#EC643E", "#8A56B2", "#4EB474"]
    for i in range(flags):
        t = (i + 0.5) / flags
        mt = 1.0 - t
        fx = mt * mt * x0 + 2 * mt * t * cx + t * t * x1
        fy = mt * mt * y0 + 2 * mt * t * cy + t * t * y1 + 1.0
        col = palette[i % len(palette)]
        fw, fh = 14.0, 11.4
        c.path(
            "near_street",
            f"M{_r(fx - fw * 0.5)},{_r(fy)}L{_r(fx + fw * 0.5)},{_r(fy)}"
            f"L{_r(fx + fw * 0.5)},{_r(fy + fh)}L{_r(fx + fw * 0.25)},{_r(fy + fh - 2.2)}"
            f"L{_r(fx)},{_r(fy + fh)}L{_r(fx - fw * 0.25)},{_r(fy + fh - 2.2)}"
            f"L{_r(fx - fw * 0.5)},{_r(fy + fh)}Z",
            fill=col,
            a=0.94,
        )
        c.poly("near_street", [(fx, fy + 2.6), (fx + 3.0, fy + 5.4), (fx, fy + 8.2), (fx - 3.0, fy + 5.4)], "#FFF4DE", a=0.72)


def _draw_sky_and_sierra_madre(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 18, PLACE_VB_W, 186, grad=lin_grad(0, 18, 0, 204, "#EE9B78", "#FFE5B4", 0.0, 0.72))
    c.cirrus_streak(196, 26, 198, 4.0, "#FFE4CA", 0.30)
    c.cirrus_streak(712, 22, 188, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(156, 56, 208, 22, "#A086A8", "#D8949A", "#FDE0BA", a=0.40, seed=3)
    c.cumulus_bank(794, 50, 228, 24, "#947CA2", "#CE8E98", "#FCD8B2", a=0.40, seed=7)

    # ===== Layered Sierra Madre del Sur Mountain Ridges =====
    c.path(
        "far_horizon",
        "M0,180Q90,136,184,148Q278,118,376,138Q468,110,564,132Q666,104,768,128Q870,114,964,138L964,234L0,234Z",
        grad=lin_grad(480, 104, 480, 234, "#8E7A94", "#5A5068", 0.78, 0.92),
    )
    # Nearer sunlit dusty-terracotta/sage foothill valleys
    c.path(
        "far_horizon",
        "M0,196Q118,164,244,178Q368,152,482,172Q608,148,738,170Q864,158,964,178L964,234L0,234Z",
        grad=lin_grad(480, 148, 480, 234, "#7A6E74", "#4A4848"),
    )
    # Organic valley shadow folds
    for f_d in [
        "M244,178Q292,162,334,158Q352,188,360,224L256,224Q264,196,244,178Z",
        "M608,148Q648,156,678,168Q692,194,700,224L616,224Q622,182,608,148Z",
    ]:
        c.path("far_horizon", f_d, fill="#3B3A42", a=0.28)
    # Soft golden valley haze behind Santo Domingo
    c.rect("far_horizon", 0, 154, PLACE_VB_W, 80, grad=lin_grad(0, 154, 0, 234, "#FCE4CC", "#FCE4CC", 0.0, 0.28))


def _draw_santo_domingo(c: PlaceSceneCanvas) -> None:
    """HERO LANDMARK: Templo de Santo Domingo de Guzmán in Oaxaca's signature CANTERA VERDE!"""
    gy = c.ground_y
    cx = 480.0
    # ===== Grand Stepped Atrio Base =====
    c.rect("mid_landmark", cx - 122, gy - 8, 244, 10, "#B8BEAA")
    # ===== Twin Baroque Belltowers (pale sage-green volcanic stone!) =====
    for sgn in (-1, 1):
        tx = cx + sgn * 82.0
        tw = 48.0
        c.rect("mid_landmark", tx - tw * 0.5, 96, tw, gy - 102, grad=lin_grad(tx - tw * 0.5, 96, tx + tw * 0.5, 96, "#C8D0B8", "#8F9A82"))
        # Subtle stone ashlar tonal patches
        for sy_b in (118, 152, 186):
            c.rect("mid_landmark", tx - tw * 0.4, sy_b, tw * 0.35, 9, "#DCE0CE", a=0.45, rx=0.8)
            c.rect("mid_landmark", tx + tw * 0.05, sy_b + 8, tw * 0.32, 8, "#7D8870", a=0.35, rx=0.8)
        # Carved Baroque belt cornices
        c.cornice_dentils("mid_landmark", tx - tw * 0.5, 134, tw, 4.5, "#DCE0CE", "#F2F4E8", "#505A48")
        c.cornice_dentils("mid_landmark", tx - tw * 0.5, 96, tw, 4.8, "#DCE0CE", "#F2F4E8", "#505A48")
        # Arched belfry opening + golden bronze bell
        c.arch_win("mid_landmark", tx - 9, 106, 18, 24, "#3A3C38")
        c.path("mid_landmark", f"M{_r(tx - 5.2)},{_r(124)}Q{_r(tx)},{_r(110)},{_r(tx + 5.2)},{_r(124)}Z", fill="#D6A84E")
        # Upper lantern drum & iconic cobalt-blue/gold glazed talavera belltower dome!
        c.rect("mid_landmark", tx - 16, 76, 32, 20, grad=lin_grad(tx - 16, 76, tx + 16, 76, "#D2DAC2", "#97A28A"))
        c.arch_win("mid_landmark", tx - 4.5, 81, 9, 12, "#383C38")
        c.arch_win("lit_night", tx - 3.6, 82, 7.2, 10, "#FFCE70", a=0.88)
        c.path(
            "mid_landmark",
            f"M{_r(tx - 17)},{_r(77)}Q{_r(tx)},{_r(46)},{_r(tx + 17)},{_r(77)}Z",
            grad=lin_grad(tx - 16, 46, tx + 16, 77, "#2E78A8", "#184A74"),
        )
        # Signature golden tile ribs on domes
        for rib in (-7, 0, 7):
            c.beam("mid_landmark", tx + rib, 76, tx + rib * 0.16, 52, 1.3, "#F2C854", a=0.85)
        # Golden cross finial
        c.rect("mid_landmark", tx - 1.0, 40, 2.0, 12, "#F2CF68")
        c.rect("mid_landmark", tx - 4.2, 44, 8.4, 1.8, "#F2CF68")

    # ===== Central 3-Tier Sculpted Baroque Retablo Facade =====
    c.rect("mid_landmark", cx - 58, 106, 116, gy - 112, grad=lin_grad(cx - 58, 106, cx + 58, 106, "#CFD6BE", "#98A48A"))
    # Scalloped Baroque gable pediment crown
    c.path(
        "mid_landmark",
        f"M{_r(cx - 58)},{_r(108)}Q{_r(cx - 32)},{_r(78)},{_r(cx)},{_r(72)}Q{_r(cx + 32)},{_r(78)},{_r(cx + 58)},{_r(108)}Z",
        grad=lin_grad(cx - 56, 72, cx + 56, 108, "#DCE2CA", "#9FA890"),
    )
    c.rect("mid_landmark", cx - 1.2, 60, 2.4, 14, "#F2CF68")
    c.rect("mid_landmark", cx - 4.6, 65, 9.2, 2.0, "#F2CF68")
    # Carved pilaster pairs dividing the retablo into 3 harmonious vertical bays
    for px_p in (cx - 46, cx - 24, cx + 24, cx + 46):
        c.rect("mid_landmark", px_p - 2.6, 110, 5.2, gy - 118, "#E0E4D2")
    c.cornice_dentils("mid_landmark", cx - 58, 146, 116, 4.6, "#E2E6D4", "#F6F8EE", "#58604E")
    c.cornice_dentils("mid_landmark", cx - 58, 106, 116, 4.8, "#E2E6D4", "#F6F8EE", "#58604E")
    # Glowing upper stained-glass arched choir window & central side Baroque niches!
    c.arch_win("mid_landmark", cx - 13, 116, 26, 26, "#3A3C38")
    c.arch_win("lit_night", cx - 11, 118, 22, 22, "#FFD278", a=0.90)
    c.rect("lit_night", cx - 0.6, 118, 1.2, 22, "#46423A")
    for nx in (cx - 35, cx + 35):
        c.arch_win("mid_landmark", nx - 5.2, 122, 10.4, 18, "#8A967E")
        c.arch_win("mid_landmark", nx - 3.6, 124, 7.2, 15, "#BFC6B0")
        c.arch_win("mid_landmark", nx - 5.2, 168, 10.4, 20, "#8A967E")
        c.arch_win("mid_landmark", nx - 3.6, 170, 7.2, 17, "#BFC6B0")
    # Carved mahogany arched main entry portal (soft warm interior glow + flanking sconces!)
    c.arch_win("mid_landmark", cx - 20, gy - 58, 40, 52, "#4C342A")
    c.arch_win("lit_night", cx - 16, gy - 54, 32, 46, "#FFC868", a=0.38)
    c.rect("mid_landmark", cx - 1.0, gy - 54, 2.0, 48, "#2F1E18")
    for sx_p in (cx - 26, cx + 26):
        c.rect("mid_landmark", sx_p - 2.4, gy - 44, 4.8, 7.2, "#302C2A", rx=0.8)
        c.rect("lit_night", sx_p - 1.5, gy - 42.5, 3.0, 4.4, "#FFF0B4")
        c.glow_halo(sx_p, gy - 40, 14, "#FFD680", "#E88E38", 0.44)
    # Low stone atrio parapet walls flanking Santo Domingo behind the cacti
    for ax_p in (cx - 178, cx + 122):
        c.rect("mid_landmark", ax_p, gy - 16, 56, 16, "#BFC4B0")
        c.rect("mid_landmark", ax_p - 2, gy - 19, 60, 3.4, "#D6DAC6")
    # Warm architectural uplights on Santo Domingo at Blue Hour!
    c.glow_halo(cx, 128, 44, "#FFE094", "#E8983E", 0.28)
    c.glow_halo(cx - 82, 86, 26, "#FFE296", "#E8983E", 0.28)
    c.glow_halo(cx + 82, 86, 26, "#FFE296", "#E8983E", 0.28)


def _draw_oaxaca_streets_and_market(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Left: Marigold-Ochre & Cobalt Artisan Pottery Gallery =====
    lx, ly, lw, lh = 10.0, 128.0, 226.0, gy - 128.0
    c.rect("mid_architecture", lx, ly, lw, lh, grad=lin_grad(lx, ly, lx + lw, ly, "#EBC066", "#C8923E"))
    # Terracotta scalloped barrel-tile overhanging eaves + subtle roof tile courses!
    c.poly("mid_architecture", [(lx - 6, ly + 4), (lx + 10, ly - 16), (lx + lw + 6, ly - 16), (lx + lw + 12, ly + 4)], "#B8523A")
    for ry_t in (ly - 10, ly - 4):
        c.rect("mid_architecture", lx + 6, ry_t, lw - 2, 1.4, "#8E3A28", a=0.35)
    for tx_t in range(int(lx - 4), int(lx + lw + 8), 10):
        c.ellipse("mid_architecture", tx_t + 5, ly + 4, 5.2, 3.0, "#C85E44")
    c.rect("mid_architecture", lx, ly + 6, lw, 4.5, "#3E2620", a=0.36)
    # Cobalt-blue dado band along bottom wall
    c.rect("mid_architecture", lx, gy - 20, lw, 20, "#2458A2")
    # Arched wooden gallery windows + glowing evening pottery interior
    for wx in (lx + 24, lx + 92, lx + 162):
        c.arch_win("mid_architecture", wx, gy - 62, 42, 62, "#2E2624")
        c.arch_win("lit_night", wx + 2, gy - 60, 38, 60, "#FFD27A", a=0.90)
        c.rect("lit_night", wx + 20.4, gy - 60, 1.2, 60, "#4E3428", a=0.78)
    # Two hanging woven Zapotec tapete geometric wall textiles!
    for tx_w, bg_c, acc_c in [(lx + 68, "#C83E4C", "#2A7C88"), (lx + 138, "#285E9C", "#EC8A32")]:
        ty_w = ly + 18
        c.rect("mid_architecture", tx_w, ty_w, 18, 28, bg_c, rx=0.6)
        c.poly("mid_architecture", [(tx_w + 9, ty_w + 4), (tx_w + 15, ty_w + 14), (tx_w + 9, ty_w + 24), (tx_w + 3, ty_w + 14)], "#F4ECE0")
        c.poly("mid_architecture", [(tx_w + 9, ty_w + 9), (tx_w + 12, ty_w + 14), (tx_w + 9, ty_w + 19), (tx_w + 6, ty_w + 14)], acc_c)
    # Warm brass colonial wall lanterns flanking middle gallery arch
    for lxg in (lx + 77, lx + 147):
        c.rect("mid_architecture", lxg - 2.6, gy - 54, 5.2, 7.6, "#2C2626", rx=0.8)
        c.rect("lit_night", lxg - 1.6, gy - 52.5, 3.2, 4.6, "#FFF2B8")
        c.glow_halo(lxg, gy - 50, 18, "#FFD680", "#EA8838", 0.48)
    # Barro negro & warm terracotta pottery vessels displayed outside gallery!
    for vx, vr, vh, col_v in [
        (lx + 16, 6.2, 12, "#2C2E34"), (lx + 32, 5.0, 9.5, "#C46242"),
        (lx + 46, 5.8, 13.5, "#34363C"), (lx + 148, 6.0, 11.5, "#C86846"),
        (lx + 164, 5.0, 10.0, "#2E3036"), (lx + 178, 6.4, 13.0, "#D4784E"),
    ]:
        c.ellipse("near_street", vx, gy - vh * 0.45, vr, vh * 0.48, col_v)
        c.rect("near_street", vx - vr * 0.45, gy - vh, vr * 0.9, vh * 0.35, col_v, rx=0.6)
        c.ellipse("near_street", vx - vr * 0.3, gy - vh * 0.55, vr * 0.25, vh * 0.22, "#F6ECDC", a=0.22)

    # ===== Right: Terracotta-Coral Mezcaleria & Café =====
    rx, ry, rw, rh = 716.0, 124.0, 236.0, gy - 124.0
    c.rect("mid_architecture", rx, ry, rw, rh, grad=lin_grad(rx, ry, rx + rw, ry, "#DA7660", "#B45646"))
    # Terracotta barrel-tile eaves
    c.poly("mid_architecture", [(rx - 10, ry + 4), (rx - 2, ry - 16), (rx + rw + 6, ry - 16), (rx + rw + 6, ry + 4)], "#9E4636")
    for tx_t in range(int(rx - 8), int(rx + rw + 2), 10):
        c.ellipse("mid_architecture", tx_t + 5, ry + 4, 5.2, 3.0, "#B85642")
    # Lush scalloped bougainvillea cascading over left edge of Mezcaleria!
    for cx_l, cy_l, w_l, h_l, sd, col in [
        (rx + 28, ry - 2, 54, 24, 3, "#2A5638"),
        (rx + 12, ry + 14, 38, 22, 7, "#244A30"),
        (rx + 36, ry - 6, 26, 15, 11, "#C83E76"),
        (rx + 18, ry + 6, 24, 15, 15, "#E4548C"),
        (rx + 46, ry + 4, 18, 12, 19, "#EE6A9C"),
        (rx + 10, ry + 20, 18, 12, 23, "#D2447E"),
    ]:
        c.path("mid_architecture", _scallop_cloud_path(cx_l, cy_l, w_l, h_l, lobes=5, seed=sd), fill=col)
    # Upper arched balcony windows
    for wx in (rx + 42, rx + 114, rx + 178):
        c.arch_win("mid_architecture", wx, ry + 18, 22, 30, "#344450")
        c.arch_win("lit_night", wx + 1.5, ry + 19.5, 19, 27, "#FFD47E", a=0.90)
        c.rect("lit_night", wx + 10.5, ry + 19.5, 1.0, 27, "#4C322A")
        c.rect("mid_architecture", wx - 3, ry + 44, 28, 2.0, "#2A2428")
        for rx_i in range(int(wx - 1), int(wx + 24), 4):
            c.rect("mid_architecture", rx_i, ry + 44, 1.0, 5.5, "#2A2428")
    # Cream-and-teal striped Mezcaleria awning + warm arched portals!
    c.scalloped_awning("mid_architecture", rx + 14, gy - 46, 206, 12, 14, "#2A787E", "#FAF2E2", "#261E24")
    for ax_r in (rx + 26, rx + 104, rx + 168):
        aw_r = 62 if ax_r < rx + 160 else 44
        c.arch_win("mid_architecture", ax_r, gy - 34, aw_r, 34, "#2E2626")
        c.arch_win("lit_night", ax_r + 2, gy - 32, aw_r - 4, 32, "#FFD278", a=0.92)
        c.rect("lit_night", ax_r + aw_r * 0.5 - 0.6, gy - 32, 1.2, 32, "#4C342A", a=0.80)
        c.rect("lit_night", ax_r + aw_r * 0.5 - 0.5, gy - 32, 1.0, 9.0, "#3E2C26")
        c.poly("lit_night", [(ax_r + aw_r * 0.5 - 3.6, gy - 21), (ax_r + aw_r * 0.5 + 3.6, gy - 21), (ax_r + aw_r * 0.5 + 1.8, gy - 24), (ax_r + aw_r * 0.5 - 1.8, gy - 24)], "#8C422E")
    # Small oak mezcal barrel & ceramic jug beside Mezcaleria door
    c.rect("near_street", rx + 90, gy - 15, 11, 16, "#7A4C32", rx=2.2)
    c.rect("near_street", rx + 90, gy - 12, 11, 1.6, "#3A3634")
    c.rect("near_street", rx + 90, gy - 5, 11, 1.6, "#3A3634")
    # Hanging brass lantern on Mezcaleria corner
    c.rect("mid_architecture", rx + 18, gy - 62, 7.0, 9.0, "#2A2426", rx=0.8)
    c.rect("lit_night", rx + 19.2, gy - 60, 4.6, 5.6, "#FFF2B8")
    c.glow_halo(rx + 21.5, gy - 57, 22, "#FFD680", "#EA8838", 0.52)


def _draw_cantera_plaza_and_cacti(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Hand-Laid Pale Green Cantera Verde & Warm Ochre Flagstones (ZERO uniform brick grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#BFC4B0", "#8A907E"))
    flag_palette = ["#CFD2C0", "#B4B9A6", "#A4AB98", "#C8BEAA", "#B0B4A0", "#C0C6B2"]
    for row in range(6):
        ry = gy + 2 + row * 14.0
        rh = 11.4 + row * 0.45
        rx = -14.0 + ((row * 31) % 36)
        idx = row * 13
        while rx < PLACE_VB_W + 20:
            rw = 26.0 + ((idx * 19) % 28) + row * 3.2
            skew = ((idx % 5) - 2) * 2.0
            col = flag_palette[idx % len(flag_palette)]
            c.poly(
                "ground_surface",
                [(rx + skew, ry), (rx + rw - 2.4, ry + 0.5), (rx + rw - 1.2 - skew, ry + rh), (rx + 1.2, ry + rh - 0.5)],
                col,
                a=0.72,
            )
            rx += rw + 2.2
            idx += 1

    # ===== Ethnobotanical Organ-Pipe Cacti & Mezcal Agaves Framing Santo Domingo! =====
    _organ_cactus(c, 274, gy + 2, 58, layer="near_street")
    _agave_rosette(c, 316, gy + 2, 0.92, layer="near_street")
    _organ_cactus(c, 682, gy + 2, 54, layer="near_street")
    _agave_rosette(c, 646, gy + 2, 0.88, layer="near_street")

    # Festive perforated PAPEL PICADO garlands draped BELOW the Santo Domingo domes!
    _papel_picado_garland(c, 232, 134, 344, 152, 424, 138, flags=7)
    _papel_picado_garland(c, 536, 138, 624, 152, 718, 132, flags=7)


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
