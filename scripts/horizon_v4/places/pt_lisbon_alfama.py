"""#009 Lisbon · Alfama, Portugal — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Portuguese azulejo editorial plate matching #001-#008 v6.2:
  - Luminous Atlantic apricot-amber sunset w/ double light shafts, 4-bank cumulus clouds,
    wispy cirrus, gliding seabirds & evening Lisbon stars
  - Far Tagus River (Rio Tejo) w/ 25 de Abril crimson suspension bridge, tiny Cristo Rei
    silhouette, Lisbon sailboat & cascading stepped terracotta Alfama rooftops
  - Star landmarks: White-limestone National Pantheon (Panteão Nacional) ribbed dome w/
    fluted pilasters, clerestory glow & uplights + São Vicente de Fora twin bell-towers +
    iconic canary-yellow Elétrico 28 (Remodelado) gliding under overhead catenary wire
  - Tight terraced pastel townhouses (ochre, dusty coral, seafoam, cobalt-and-cream azulejo
    diamond tiles), scalloped terracotta barrel-tile roofs, Julieta wrought-iron balconies w/
    geraniums & cascading bougainvillea, laundry lines, Fado tavern & Pastelaria shopfronts
  - Miradouro stone balustrade w/ climbing bougainvillea, São João colorful festoon strings,
    cast-iron Lisbon lamps, striped parasol w/ espresso & pastel de nata, sculpted olive pots
  - Iconic black-and-cream Calçada Portuguesa mar largo wave mosaic paving w/ embedded
    gleaming steel tramway rails & Blue-Hour wet-cobble reflections (zero uniform brick grid!)
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _draw_sky_tagus_and_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#F8AC88", "#FFE6BC", 0.0, 0.58))
    # Double warm Atlantic apricot-amber sunset shafts over Tagus & Pantheon dome
    c.poly("sky_haze", [(246, 0), (412, 0), (492, 188), (308, 188)], grad=lin_grad(330, 0, 400, 188, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(500, 0), (618, 0), (676, 188), (566, 188)], grad=lin_grad(560, 0, 620, 188, "#FFD8B6", "#FFD8B6", 0.10, 0.0))
    for cx, cy, cw, ch, col, al in [(172, 24, 182, 4.4, "#FFE6CC", 0.30), (410, 40, 136, 3.2, "#FFF2DE", 0.24), (642, 22, 174, 4.0, "#FCDCC2", 0.28), (824, 34, 134, 3.4, "#FCD8C4", 0.24)]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(164, 58, 224, 28, "#A698BA", "#D8A2AA", "#FDE4C8", a=0.46, seed=5)
    c.cumulus_bank(778, 54, 226, 28, "#9E90B4", "#CE9AA6", "#FCDEC4", a=0.44, seed=9)
    c.cumulus_bank(392, 70, 146, 18, "#B4A2C2", "#E4B2AE", "#FFE9CE", a=0.26, seed=13)
    c.cumulus_bank(612, 66, 134, 16, "#AE9DC0", "#DFACAE", "#FFE4C8", a=0.24, seed=17)
    for gx, gy_b, gs in [(330, 56, 0.85), (354, 46, 0.72), (596, 52, 0.80), (618, 62, 0.66), (470, 42, 0.58)]:
        c.path("sky_haze", f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z", fill="#483A4C", a=0.52)
    for st_x, st_y in [(120, 20), (288, 14), (446, 22), (604, 16), (762, 24), (886, 14), (368, 30), (534, 12), (204, 34), (496, 8), (682, 28), (824, 18)]:
        c.ellipse("lit_night", st_x, st_y, 1.2, 1.2, "#FFF8E4", a=0.72)

    # Distant South Bank (Almada) hills w/ iconic tiny Cristo Rei silhouette!
    c.path("far_horizon", "M0,174Q180,148,390,158Q630,136,964,158L964,196L0,196Z", fill="#9490B0", a=0.74)
    crx, cry = 342.0, 154.0
    c.poly("far_horizon", [(crx - 3.8, cry), (crx - 2.2, cry - 13), (crx + 2.2, cry - 13), (crx + 3.8, cry)], "#BEB6BA", a=0.86)
    c.rect("far_horizon", crx - 0.9, cry - 19, 1.8, 6.2, "#E4DDD8")
    c.rect("far_horizon", crx - 3.6, cry - 17.5, 7.2, 1.2, "#E4DDD8")
    # Atmospheric mist veil separating South Bank & 25 de Abril Bridge from foreground roofs
    c.rect("far_horizon", 0, 162, PLACE_VB_W, 18, grad=lin_grad(0, 162, 0, 180, "#FFE8C8", "#FFE8C8", 0.0, 0.24))

    # Sparkling Tagus River (Rio Tejo) w/ swells & golden sunset sun-path shimmer!
    c.rect("mid_water", 304, 174, 354, 34, grad=lin_grad(304, 174, 304, 208, "#52A2B8", "#226882"))
    for i in range(14):
        c.wave_glint("mid_water", 318 + _pseudo(i, 2.1) * 324.0, 179 + _pseudo(i, 4.7) * 24.0, 20 + (i % 3) * 14, 1.3, "#E4F8FC", 0.48)
    for si in range(6):
        c.wave_glint("mid_water", 436 + (si % 3 - 1) * 16, 178 + si * 4.2, 18 + si * 3, 1.1, "#FFECC4", 0.30 - si * 0.03)
    # 25 de Abril crimson suspension bridge peeking across left-center Tagus gap!
    b0, b1, t0, t1, dy_b = 308.0, 444.0, 344.0, 412.0, 165.0
    for tx_b in (t0, t1):
        c.rect("mid_water", tx_b - 1.6, dy_b - 20, 3.2, 32, "#B84438", a=0.88)
        c.rect("mid_water", tx_b - 1.6, dy_b - 13, 3.2, 1.2, "#923228", a=0.88)
        c.ellipse("lit_night", tx_b, dy_b - 21, 1.2, 1.2, "#FF7868", a=0.92)
    c.rect("mid_water", b0, dy_b, b1 - b0, 2.2, "#A83E34", a=0.88)
    c.cable_quad("mid_water", b0, dy_b - 2, (b0 + t0) * 0.5, dy_b - 11, t0, dy_b - 19, 1.0, "#B84438", steps=8, a=0.82)
    c.cable_quad("mid_water", t0, dy_b - 19, (t0 + t1) * 0.5, dy_b - 3, t1, dy_b - 19, 1.0, "#B84438", steps=10, a=0.82)
    c.cable_quad("mid_water", t1, dy_b - 19, (t1 + b1) * 0.5, dy_b - 11, b1, dy_b - 2, 1.0, "#B84438", steps=8, a=0.82)
    for hx_b in range(int(t0 + 6), int(t1), 8):
        c.rect("mid_water", hx_b, dy_b - 14, 0.7, 14, "#B84438", a=0.42)
    for li_b in range(8):
        c.ellipse("lit_night", b0 + 8 + li_b * 17.5, dy_b - 0.8, 1.1, 1.1, "#FFE4A2", a=0.80)
    # Classic wooden Tagus sailboat (left) + orange-and-white Cacilheiro ferry (unobstructed right of Tram 28!)
    c.poly("mid_water", [(384, 190), (398, 190), (396, 193), (386, 193)], "#42505E")
    c.poly("mid_water", [(391, 177), (398, 189), (391, 189)], "#FAF4EC")
    c.poly("mid_water", [(556, 190), (584, 190), (581, 193.5), (559, 193.5)], "#D86E34")
    c.rect("mid_water", 560, 184.5, 20, 5.5, "#FAF4EC", rx=0.8)
    for fx_w in (562, 567, 572, 576):
        c.rect("mid_water", fx_w, 186, 2.8, 2.0, "#384A58")
        c.rect("lit_night", fx_w, 186, 2.8, 2.0, "#FFE29A", a=0.92)
    c.wave_glint("mid_water", 548, 193.2, 18, 1.2, "#E8FAFC", 0.52)
    c.wave_glint("lit_night", 460, 192, 64, 1.6, "#FFE0A2", 0.34)
    c.wave_glint("lit_night", 570, 196, 28, 1.4, "#FFE0A2", 0.42)

    # São Vicente de Fora twin limestone bell-towers rising cleanly right of Pantheon!
    for tx_sv in (574.0, 610.0):
        c.rect("far_horizon", tx_sv, gy - 112, 18, 56, grad=lin_grad(tx_sv, gy - 112, tx_sv + 18, gy - 56, "#F4ECE0", "#C8C0B4"))
        c.arch_win("far_horizon", tx_sv + 5.2, gy - 102, 7.6, 13, "#444E5C")
        c.arch_win("lit_night", tx_sv + 5.8, gy - 101, 6.4, 11.4, "#F09E38", a=0.92)
        c.rect("lit_night", tx_sv + 7.2, gy - 97, 3.6, 6.0, "#FFF4C4", a=0.84, rx=1.2)
        c.rect("far_horizon", tx_sv - 1.5, gy - 114, 21, 2.8, "#DED6CA")
        c.poly("far_horizon", [(tx_sv - 1, gy - 114), (tx_sv + 9, gy - 128), (tx_sv + 19, gy - 114)], "#C46248")
        c.rect("far_horizon", tx_sv + 8.5, gy - 134, 1.0, 6.2, "#DFB452")
    # Cascading layered distant Alfama terracotta rooftops grounding the hillside!
    hill_blocks = [
        (308, 54, 46, "#EAD0B8"), (358, 58, 54, "#E2B2A2"), (414, 54, 60, "#F0DCA8"),
        (514, 56, 56, "#DCBEA8"), (566, 56, 52, "#E6B4A4"), (612, 46, 46, "#D4DCE8"),
    ]
    for hx, hw, hh, hcol in hill_blocks:
        hy = gy - hh
        c.rect("far_horizon", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, hcol, mix(hcol, "#6E525E", 0.28)))
        c.poly("far_horizon", [(hx - 3, hy), (hx + hw * 0.5, hy - 12), (hx + hw + 3, hy)], "#C26046")
        for wx in (hx + 10, hx + hw - 19):
            c.rect("far_horizon", wx, hy + 10, 9, 12, "#4A5260", a=0.76)
            c.rect("lit_night", wx + 1, hy + 11, 7, 10, grad=rad_grad(wx + 4.5, hy + 16, 6, "#FFF2C0", "#E69238", 0.90, 0.72))


def _draw_pantheon_and_townhouses(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR LANDMARK 1: NATIONAL PANTHEON DOME (Santa Engrácia, x=480!) =====
    px = 480.0
    c.rect("mid_landmark", px - 54, gy - 58, 108, 18, "#DFB6A0")
    c.poly("mid_landmark", [(px - 58, gy - 58), (px - 36, gy - 66), (px + 36, gy - 66), (px + 58, gy - 58)], "#C26046")
    # Ribbed ivory dome w/ lantern cupola & gilded cross finial
    c.ellipse("mid_landmark", px, gy - 116, 35, 32, grad=lin_grad(px - 35, gy - 148, px + 35, gy - 84, "#FAF6F0", "#BFC0CA"))
    for rib_x in (-24, -12, 0, 12, 24):
        c.rect("mid_landmark", px + rib_x - 0.65, gy - 144 + abs(rib_x) * 0.45, 1.3, 28 - abs(rib_x) * 0.45, "#B0AEBA", a=0.56)
    c.rect("mid_landmark", px - 38, gy - 116, 76, 56, grad=lin_grad(px - 38, gy - 116, px + 38, gy - 60, "#F8F4EC", "#C8C2BA"))
    # Stone balustrade parapet & molded cornice
    c.rect("mid_landmark", px - 41, gy - 118.5, 82, 3.6, "#EAE4DA")
    for bx_p in range(int(px - 36), int(px + 38), 6):
        c.rect("mid_landmark", bx_p, gy - 122.5, 2.2, 4.2, "#F2ECE2")
    c.rect("mid_landmark", px - 39, gy - 123.5, 78, 1.6, "#DED6CA")
    for ox in (-26, -13, 0, 13, 26):
        c.rect("mid_landmark", px + ox - 2.2, gy - 114, 4.4, 50, "#E2DBD0")
        c.rect("mid_landmark", px + ox - 2.8, gy - 115, 5.6, 2.2, "#D2C9BC")
    for ox in (-19.5, -6.5, 6.5, 19.5):
        c.rect("mid_landmark", px + ox - 4.4, gy - 108.5, 8.8, 1.8, "#CEC5B8")
        c.arch_win("mid_landmark", px + ox - 3.8, gy - 106, 7.6, 17, "#424D5C")
        c.arch_win("lit_night", px + ox - 3.2, gy - 105.2, 6.4, 15.6, "#EE9C36", a=0.96)
        c.rect("lit_night", px + ox - 1.8, gy - 100.5, 3.6, 9.0, "#FFF4C4", a=0.86, rx=1.2)
        c.rect("lit_night", px + ox - 0.4, gy - 105, 0.8, 15.2, "#4A3224", a=0.72)
    c.rect("mid_landmark", px - 9, gy - 156, 18, 13, "#F6F2EA")
    for lx_c in (-5, 0, 5):
        c.rect("mid_landmark", px + lx_c - 1.1, gy - 152, 2.2, 6.2, "#485260", rx=0.8)
        c.rect("lit_night", px + lx_c - 0.9, gy - 151.5, 1.8, 5.2, "#F2AE44", a=0.88, rx=0.6)
    c.ellipse("mid_landmark", px, gy - 156, 9.2, 8.0, "#FAF6F0")
    # Carved stone plinth balustrade along terracotta Pantheon terrace base
    for bp_x in range(int(px - 48), int(px + 50), 9):
        c.rect("mid_landmark", bp_x, gy - 58, 2.6, 4.5, "#ECE4D8", a=0.72)
    c.rect("mid_landmark", px - 0.8, gy - 170, 1.6, 8.8, "#DFB452")
    c.rect("mid_landmark", px - 3.2, gy - 166.5, 6.4, 1.2, "#DFB452")
    c.glow_halo(px, gy - 134, 36, "#FFE6A8", "#E8923C", 0.38)
    for up_x in (px - 26, px, px + 26):
        c.ellipse("lit_night", up_x, gy - 68, 10, 4.2, grad=rad_grad(up_x, gy - 68, 10, "#FFE8A8", "#E8923C", 0.42, 0.0))

    # ===== Left & Right Tight Terraced Lisbon Pastel Townhouses =====
    left_houses = [
        (-4, 108, 118, "#E8D286", "#C84E42", "plaster"),
        (100, 106, 134, "#F0EFEA", "#3868A8", "azulejo"),
        (202, 110, 112, "#E8ABA0", "#3D7A72", "plaster"),
    ]
    right_houses = [
        (652, 108, 116, "#EEDBA8", "#3868A8", "azulejo"),
        (756, 108, 132, "#E49E8E", "#466E5E", "plaster"),
        (860, 106, 112, "#C8D8E6", "#C45440", "plaster"),
    ]
    for idx, (hx, hw, hh, wall, accent, style) in enumerate(left_houses + right_houses):
        hy = gy - hh
        sh = mix(wall, "#5A3F4A", 0.28)
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, wall, sh))
        if style == "azulejo":
            for ty in range(int(hy + 12), int(gy - 40), 14):
                for tx in range(int(hx + 6), int(hx + hw - 8), 14):
                    c.poly("mid_architecture", [(tx + 5, ty), (tx + 10, ty + 5), (tx + 5, ty + 10), (tx, ty + 5)], "#3868A8", a=0.38)
                    c.ellipse("mid_architecture", tx + 5, ty + 5, 1.8, 1.8, "#FAF6EE", a=0.72)
        else:
            for st_i in range(10):
                px_st = hx + 4 + _pseudo(idx * 17 + st_i, 1.8) * max(10.0, hw - 22.0)
                py_st = hy + 10 + _pseudo(idx * 23 + st_i, 4.1) * max(10.0, hh - 48.0)
                c.rect("mid_architecture", px_st, py_st, 12, 3.0, mix(wall, "#FFF4E0", 0.24) if st_i % 2 == 0 else mix(wall, "#563E3A", 0.16), a=0.28)
        # Terracotta barrel-tile pitched roof + overlapping telha portuguesa rows!
        c.rect("mid_architecture", hx, hy, hw, 4.0, "#462A26", a=0.34)
        c.poly("mid_architecture", [(hx - 4, hy), (hx + hw * 0.5, hy - 20), (hx + hw + 4, hy)], grad=lin_grad(hx, hy - 20, hx + hw, hy, "#CF6848", "#8A3C2C"))
        for rr_i in range(3):
            ry_t = hy - 14 + rr_i * 5.2
            hw_t = hw * (0.18 + rr_i * 0.14)
            cx_t = hx + hw * 0.5
            for rx_t in range(int(cx_t - hw_t), int(cx_t + hw_t), 8):
                c.ellipse("mid_architecture", rx_t + 3, ry_t, 3.6, 1.8, "#E07A58" if (rx_t // 8 + rr_i) % 2 == 0 else "#98422E", a=0.58)
        for ex in range(int(hx), int(hx + hw + 2), 9):
            c.ellipse("mid_architecture", ex, hy + 0.5, 3.8, 2.2, "#B24E36")
        # Multi-story lived-in windows w/ shutters, wrought-iron Julieta balconies & geraniums!
        for row_i, wy in enumerate((hy + 22, hy + 58)):
            if wy > gy - 46:
                continue
            for wx in (hx + 18, hx + hw - 42):
                c.rect("mid_architecture", wx - 3, wy, 3.0, 24, accent)
                c.rect("mid_architecture", wx + 22, wy, 3.0, 24, accent)
                c.rect("mid_architecture", wx, wy, 22, 24, "#46505E", rx=0.8)
                c.poly("mid_architecture", [(wx + 2, wy + 22), (wx + 12, wy + 2), (wx + 16, wy + 2), (wx + 6, wy + 22)], "#C4E2F0", a=0.22)
                c.rect("lit_night", wx + 1, wy + 1, 20, 22, grad=rad_grad(wx + 11, wy + 12, 15, "#FFF4C4", "#E69238", 0.96, 0.78))
                c.rect("lit_night", wx + 10.6, wy + 1, 0.8, 5.5, "#3A2824", a=0.72)
                c.ellipse("lit_night", wx + 11, wy + 7.2, 1.8, 1.3, "#FFFCE4", a=0.96)
                c.rect("mid_architecture", wx + 10.4, wy, 1.2, 24, "#FAF4EC", a=0.80)
                c.rect("lit_night", wx + 10.4, wy, 1.2, 24, "#3A2C28", a=0.76)
                c.rect("lit_night", wx + 1, wy + 11.5, 20, 1.0, "#3A2C28", a=0.70)
                if row_i == 0:
                    c.rect("mid_architecture", wx - 4, wy + 18, 30, 1.8, "#2A2428")
                    c.rect("mid_architecture", wx - 4, wy + 25, 30, 2.0, "#2A2428")
                    for bi in range(wx - 2, wx + 26, 5):
                        c.rect("mid_architecture", bi, wy + 18, 1.0, 7.5, "#2A2428")
                    for fx_g, fc_g in [(6, "#DF4C46"), (15, "#E86458")]:
                        c.ellipse("mid_architecture", wx + fx_g, wy + 18.5, 3.2, 2.2, "#467048")
                        c.ellipse("mid_architecture", wx + fx_g, wy + 16.5, 2.0, 1.6, fc_g)
        # Ground-level scalloped awning + wrought-iron wall lantern + arched Fado/Pastelaria door!
        c.scalloped_awning("mid_architecture", hx + 14, gy - 42, hw - 28, 7.6, 6, accent, "#FAF4E8")
        dcx = hx + hw * 0.5
        c.rect("mid_architecture", dcx - 14, gy - 36, 28, 36, "#DFD6C8", rx=11.0)
        c.rect("mid_architecture", dcx - 11, gy - 33, 22, 33, "#4A3226", rx=9.0)
        c.rect("mid_architecture", dcx - 0.6, gy - 32, 1.2, 32, "#2A1B14", a=0.72)
        c.rect("mid_architecture", dcx - 2.4, gy - 38.5, 4.8, 3.8, "#C8BEB0", rx=0.6)
        c.rect("lit_night", dcx - 8, gy - 29, 16, 27, grad=rad_grad(dcx, gy - 16, 15, "#FFEEC0", "#D87A34", 0.90, 0.70), rx=6.8)
        c.rect("lit_night", dcx - 0.6, gy - 29, 1.2, 27, "#38241A", a=0.65)
        # Tiny wrought-iron wall scroll lantern beside doorway
        c.rect("mid_architecture", dcx + 15, gy - 34, 4.2, 1.2, "#2C262A")
        c.ellipse("mid_architecture", dcx + 19, gy - 31.2, 2.0, 2.4, "#FFF4CE")
        c.glow_halo(dcx + 19, gy - 31.2, 10, "#FFE6A4", "#E88E38", 0.52)
        # Terracotta chimneys & clay pots on alternating roofs
        if idx in (0, 2, 4):
            c.rect("mid_architecture", hx + hw * 0.72, hy - 22, 9.5, 16, "#E8D8C8")
            c.rect("mid_architecture", hx + hw * 0.72 - 1.2, hy - 24, 12.0, 2.8, "#C26046")
            c.rect("mid_architecture", hx + hw * 0.72 + 2.0, hy - 27, 5.2, 3.0, "#B8563E")

    # Cascading magenta bougainvillea vine & colorful fluttering laundry lines!
    for bx_v, by_v in [(296, gy - 92), (656, gy - 94)]:
        for bi in range(6):
            c.ellipse("mid_architecture", bx_v + (bi % 3 - 1) * 4.2, by_v + bi * 5.0, 4.2, 3.2, "#C43E6E" if bi % 2 == 0 else "#DF5E8A", a=0.88)
            c.ellipse("mid_architecture", bx_v + (bi % 2) * 3.0 - 1.5, by_v + bi * 5.0 + 1.5, 2.6, 1.8, "#3E6A44", a=0.72)
    for lx0, lx1, ly in [(194, 224, gy - 98), (748, 778, gy - 96)]:
        c.rect("mid_architecture", lx0, ly, lx1 - lx0, 1.0, "#382C2A", a=0.72)
        for ci, ccol in enumerate(["#FAF4EC", "#E86C58", "#5E98B8"]):
            c.rect("mid_architecture", lx0 + 4 + ci * 8.5, ly + 1, 6.8, 9.0, ccol, rx=0.6)


def _draw_tram_28(c: PlaceSceneCanvas) -> None:
    """Museum-detailed canary-yellow LISBON TRAM 28 (Remodelado) gliding over calçada rails!"""
    gy = c.ground_y
    tx, ty, tw, th = 408.0, gy - 42.0, 142.0, 39.0
    c.ellipse("ground_surface", tx + tw * 0.5, gy + 5, tw * 0.52, 4.5, "#28222C", a=0.36)
    for wx in (tx + 28, tx + 44, tx + tw - 44, tx + tw - 28):
        c.ellipse("ground_surface", wx, gy + 1.5, 4.5, 4.5, "#2A2830")
    c.rect("ground_surface", tx, ty, tw, th, grad=lin_grad(tx, ty, tx, ty + th, "#F6C846", "#D69E28"), rx=4.5)
    c.rect("ground_surface", tx + 1, ty + 2, tw - 2, 16, "#FAF2DE", rx=3.5)
    c.rect("ground_surface", tx + 1, ty + 18, tw - 2, 3.0, "#9E3E32")
    c.rect("ground_surface", tx + 1, ty + 21, tw - 2, 0.9, "#6E2820", a=0.45)
    # Subtle riveted panel seam dividers along yellow tram skirt
    for sx_t in range(int(tx + 18), int(tx + tw - 12), 22):
        c.rect("ground_surface", sx_t, ty + 22, 0.9, 13, "#9C721A", a=0.38)
    # Curved roof clerestory, louvered vent slats & angled brass pantograph
    c.rect("ground_surface", tx + 8, ty - 4.5, tw - 16, 5.2, "#464852", rx=2.0)
    c.rect("ground_surface", tx + 34, ty - 7.5, tw - 68, 3.5, "#6E727C", rx=1.2)
    for vx_t in range(int(tx + 40), int(tx + tw - 38), 10):
        c.rect("ground_surface", vx_t, ty - 6.6, 4.8, 1.4, "#2F323A", a=0.72)
    pcx = tx + tw * 0.5
    c.rect("ground_surface", 260, ty - 27, 440, 1.0, "#2E2A30", a=0.72)
    c.beam("ground_surface", pcx - 10, ty - 7, pcx, ty - 26, 1.5, "#3E3630")
    c.beam("ground_surface", pcx + 10, ty - 7, pcx, ty - 26, 1.5, "#3E3630")
    c.rect("ground_surface", pcx - 11, ty - 27, 22, 1.8, "#DFB452")
    # Curved bumper skirt, cowcatcher fenders & brass boarding steps
    c.rect("ground_surface", tx - 2, ty + th - 6, tw + 4, 4.0, "#38343A", rx=1.2)
    for stx in (tx + 10, tx + tw - 26):
        c.rect("ground_surface", stx, ty + th - 2, 16, 1.8, "#C8A44E")
    # Destination board "28" + glowing passenger windows w/ head-and-shoulder seated silhouettes!
    c.rect("ground_surface", tx + tw * 0.5 - 11, ty - 3.5, 22, 5.0, "#2A2628", rx=0.8)
    c.rect("ground_surface", tx + tw * 0.5 - 6, ty - 2.2, 12, 2.2, "#FAF2CE", a=0.88)
    for wi in range(5):
        wx = tx + 12 + wi * 24.5
        c.rect("ground_surface", wx, ty + 5, 19, 11.5, "#42525E", rx=1.4)
        c.rect("lit_night", wx + 1, ty + 6, 17, 9.5, grad=rad_grad(wx + 9.5, ty + 10.5, 11, "#FFF6CC", "#F09E38", 0.96, 0.80), rx=1.0)
        c.rect("lit_night", wx + 9.0, ty + 6, 1.0, 9.5, "#4A3224", a=0.62)
        if wi in (1, 3):
            c.ellipse("lit_night", wx + 6.4, ty + 10.8, 1.6, 1.8, "#4A3224", a=0.52)
            c.rect("lit_night", wx + 4.0, ty + 12.6, 4.8, 2.9, "#4A3224", a=0.52, rx=1.2)
    # Warm brass headlamps on both ends, beam cone & damp-cobble amber reflections!
    for hx_l in (tx + 2, tx + tw - 2):
        c.ellipse("ground_surface", hx_l, ty + 28, 3.0, 3.0, "#FFF2C4")
        c.glow_halo(hx_l, ty + 28, 13, "#FFF4C4", "#E89A38", 0.64)
    c.poly("lit_night", [(tx + tw, ty + 26), (tx + tw + 74, ty + 14), (tx + tw + 74, ty + 48), (tx + tw, ty + 31)], grad=lin_grad(tx + tw, ty + 28, tx + tw + 74, ty + 28, "#FFF2BA", "#FFF2BA", 0.28, 0.0))
    for rx_gl in (tx + 24, tx + 62, tx + 100, tx + 134):
        c.wave_glint("lit_night", rx_gl, gy + 22, 26, 1.8, "#FFE09A", 0.44)
        c.wave_glint("lit_night", rx_gl + 4, gy + 30, 18, 1.4, "#F2B656", 0.28)
    for ry_hl in (gy + 4.6, gy + 11.6):
        c.wave_glint("lit_night", tx + tw + 46, ry_hl, 76, 1.1, "#FFEEC0", 0.62)


def _draw_calcada_terrace_and_festoons(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#DCD4C6", "#A49A8C"))
    c.rect("ground_surface", 0, gy, 314, 7.0, grad=lin_grad(0, gy, 0, gy + 7.0, "#322428", "#48343A", 0.30, 0.0))
    c.rect("ground_surface", 650, gy, 314, 7.0, grad=lin_grad(0, gy, 0, gy + 7.0, "#322428", "#48343A", 0.30, 0.0))

    # True mar largo Calçada Portuguesa wave bands made of organic hand-laid basalt/limestone stones!
    for w_i in range(3):
        wy = gy + 24 + w_i * 19
        pts_d = [(s_i * 40.0, wy + math.sin(s_i * 0.9 + w_i * 0.8) * 4.5) for s_i in range(25)]
        wave_top = "M" + "L".join(f"{_r(x)},{_r(y)}" for x, y in pts_d)
        wave_bot = "L".join(f"{_r(x)},{_r(y + 5.8)}" for x, y in reversed(pts_d))
        c.path("ground_surface", f"{wave_top}L{wave_bot}Z", fill="#4C4A50", a=0.34)
        # Individual sun-worn basalt-and-cream tesserae riding along the wave crest!
        for k_s in range(0, 960, 12):
            sy_w = wy + math.sin((k_s / 40.0) * 0.9 + w_i * 0.8) * 4.5
            col_t = "#47444C" if (k_s // 12 + w_i) % 2 == 0 else "#5A5660"
            c.rect("ground_surface", k_s + 0.6, sy_w + 0.5, 9.4, 4.6, col_t, a=0.38, rx=1.2)
            c.rect("ground_surface", k_s + 2.0, sy_w + 6.4, 8.0, 2.9, "#F6F0E4", a=0.26, rx=1.0)
    # Deterministic hash-scattered limestone & basalt mosaic flecks between wave bands
    for i in range(120):
        cx_c = 6.0 + _pseudo(i, 3.1) * 948.0
        cy_c = gy + 15.0 + _pseudo(i, 7.7) * 70.0
        col_c = "#4B4850" if i % 3 == 0 else ("#F6F0E4" if i % 2 == 0 else "#C8BFB2")
        c.rect("ground_surface", cx_c, cy_c, 4.4, 3.0, col_c, a=0.28, rx=0.5)
    # Gleaming curved steel tramway rails embedded cleanly across calçada street
    for ry in (gy + 4, gy + 11):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.8, "#5A5A64")
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 0.7, "#E8EAEF", a=0.70)

    # Central miradouro stone balustrade parapet w/ urn finials framing Tagus River!
    c.rect("near_street", 312, gy - 22, 340, 3.6, "#EAE2D4")
    c.rect("near_street", 312, gy - 4, 340, 4.0, "#9A9084")
    for bx in range(320, 646, 16):
        c.rect("near_street", bx, gy - 19, 3.2, 16, "#C8C0B4")
    for ux_p in (312, 650):
        c.rect("near_street", ux_p - 4.0, gy - 25, 8.0, 25, "#CFC7BA")
        c.ellipse("near_street", ux_p, gy - 27.5, 4.2, 3.0, "#B8B0A2")
    # Ornate cast-iron Lisbon double-globe street lamps w/ iron scroll arms flanking miradouro!
    for lx_l in (306, 654):
        c.rect("near_street", lx_l - 1.5, gy - 68, 3.0, 68, "#28282E")
        c.rect("near_street", lx_l - 3.6, gy - 12, 7.2, 12, "#28282E", rx=1.4)
        c.rect("near_street", lx_l - 7.5, gy - 68, 15.0, 1.6, "#28282E")
        c.ellipse("near_street", lx_l - 4.0, gy - 65.5, 2.2, 1.8, "#28282E")
        c.ellipse("near_street", lx_l + 4.0, gy - 65.5, 2.2, 1.8, "#28282E")
        for dx_g in (-6.8, 6.8):
            c.ellipse("near_street", lx_l + dx_g, gy - 71.5, 3.4, 3.8, "#FFF6D8")
            c.glow_halo(lx_l + dx_g, gy - 71.5, 16, "#FFE6A4", "#E88E38", 0.64)
            c.ellipse("lit_night", lx_l + dx_g, gy - 71.5, 3.0, 3.4, "#FFFCE6", a=0.98)
    # Climbing magenta bougainvillea draping miradouro corner stone urns!
    for bx_m, sgn_m in [(312, 1), (650, -1)]:
        for bi_m in range(7):
            c.ellipse("near_street", bx_m + sgn_m * (bi_m * 2.2), gy - 28 + (bi_m % 3) * 3.4, 3.6, 2.8, "#C43E6E" if bi_m % 2 == 0 else "#DF5E8A", a=0.88)
            if bi_m % 2 == 0:
                c.ellipse("near_street", bx_m + sgn_m * (bi_m * 2.2 - 1), gy - 26 + (bi_m % 3) * 3.2, 2.4, 1.6, "#3E6A44", a=0.72)

    # Festive São João catenary lantern strings crisscrossing street!
    for sx0, sx1, sy, sag in [(280, 680, gy - 102, 24), (200, 360, gy - 84, 16), (600, 760, gy - 84, 16)]:
        c.path("near_street", f"M{_r(sx0)},{_r(sy)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag)},{_r(sx1)},{_r(sy)}L{_r(sx1)},{_r(sy + 1.4)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag + 1.4)},{_r(sx0)},{_r(sy + 1.4)}Z", fill="#2E262A", a=0.78)
        for bi in range(1, 8):
            t = bi / 8.0
            bx_f, by_f = sx0 + (sx1 - sx0) * t, sy + sag * 0.5 * (4.0 * t * (1.0 - t))
            bcol = ["#E85446", "#F2BE46", "#4A9E7E", "#FAF2DE"][bi % 4]
            c.ellipse("near_street", bx_f, by_f + 3.0, 2.8, 3.2, bcol)
            c.glow_halo(bx_f, by_f + 3.0, 10, "#FFE8A8", bcol, 0.52)
            c.ellipse("lit_night", bx_f, by_f + 3.0, 2.4, 2.8, bcol, a=0.92)

    # Striped terracotta café parasol, bistro table (espresso & pastel de nata), menu & olive pots!
    px_u = 342.0
    c.rect("near_street", px_u - 1.0, gy - 44, 2.0, 44, "#4A3A32")
    c.path("near_street", f"M{_r(px_u - 22)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 52)},{_r(px_u + 22)},{_r(gy - 38)}Z", fill="#C85242")
    c.path("near_street", f"M{_r(px_u - 9)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 50)},{_r(px_u + 9)},{_r(gy - 38)}Z", fill="#FAF4E8")
    c.rect("near_street", px_u - 12, gy - 16, 24, 2.8, "#FAF4E8", rx=0.8)
    c.rect("near_street", px_u - 1.0, gy - 14, 2.0, 14, "#3A3230")
    c.rect("near_street", px_u - 6.5, gy - 18.6, 3.6, 2.6, "#FAF4EC", rx=0.5)
    c.ellipse("near_street", px_u + 5.0, gy - 17.0, 3.6, 1.2, "#DFB452")
    c.poly("near_street", [(px_u + 26, gy), (px_u + 30, gy - 16), (px_u + 34, gy - 16), (px_u + 38, gy)], "#5A4234")
    c.rect("near_street", px_u + 29, gy - 14, 6.2, 8.8, "#2A2C34", rx=0.4)
    for cx_b, sgn in [(px_u - 18, -1), (px_u + 18, 1)]:
        c.rect("near_street", cx_b - 4, gy - 10, 8, 1.8, "#3A3230")
        c.rect("near_street", cx_b + sgn * 3.5, gy - 20, 1.4, 20, "#3A3230")
        c.rect("near_street", cx_b - sgn * 3.5, gy - 10, 1.4, 10, "#3A3230")
    # Forest-green slatted Lisbon miradouro park bench w/ contact shadow overlooking Tagus River!
    bx_l = 574.0
    c.ellipse("near_street", bx_l + 21, gy + 1.0, 22, 2.2, "#2A2428", a=0.28)
    c.rect("near_street", bx_l, gy - 14.5, 42, 2.4, "#2F584A", rx=0.5)
    c.rect("near_street", bx_l, gy - 11.2, 42, 2.4, "#3A6B5A", rx=0.5)
    c.rect("near_street", bx_l, gy - 7.8, 42, 2.2, "#284B3F", rx=0.5)
    for leg_x in (bx_l + 4, bx_l + 36):
        c.rect("near_street", leg_x, gy - 15.0, 2.2, 15.0, "#242428")
        c.rect("near_street", leg_x - 1.0, gy - 10.2, 4.2, 1.4, "#242428")
    # Sculpted terracotta pots w/ layered Mediterranean olive tufts
    for ox_p in (316, 636, 98, 204, 758, 862):
        c.rect("near_street", ox_p - 4.8, gy - 9.5, 9.6, 9.5, "#C46242", rx=1.2)
        c.rect("near_street", ox_p - 5.6, gy - 10.5, 11.2, 2.0, "#A64E32", rx=0.5)
        for dx_o, dy_o, rr_o, oc_o in [(0, -14.5, 6.2, "#466842"), (-3.0, -16.5, 4.2, "#62865A"), (2.8, -15.5, 3.8, "#54764E")]:
            c.ellipse("near_street", ox_p + dx_o, gy + dy_o, rr_o, rr_o * 0.78, oc_o)

    _draw_tram_28(c)

    for lx_g in (148, 306, 480, 654, 812):
        c.ellipse("lit_night", lx_g, gy + 10, 44, 8.5, grad=rad_grad(lx_g, gy + 10, 44, "#FFDC94", "#E88E38", 0.22, 0.0))


def build_alfama() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="pt/lisbon/alfama",
        name="Alfama",
        subtitle="Lisbon Miradouro · Tram 28, Azulejo Townhouses, Pantheon Dome, Tagus & Calçada",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_tagus_and_bridge(c)
    _draw_pantheon_and_townhouses(c)
    _draw_calcada_terrace_and_festoons(c)
    return c.to_scene_dict()
