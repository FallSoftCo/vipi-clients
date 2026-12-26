"""#011 Montreal, Canada — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Montreal Plateau editorial plate matching #001-#010 v6.2:
  - Crisp St. Lawrence sunset w/ double twilight-amber light shafts, 4-bank cumulus clouds,
    wispy cirrus, migrating geese & evening Quebec stars
  - Wooded Mount Royal (Mont-Royal) ridge w/ autumn canopy tapestry, mist veil, steel
    lattice Illuminated Mount Royal Cross, Saint Joseph's Oratory verdigris-copper dome
    (ribbed cupola, limestone drum & clerestory glow) & downtown skyline (1000 de La
    Gauchetiere, Place Ville Marie cruciform tower + beacon, Tour de la Bourse) +
    Biosphere geodesic lattice dome on Parc Jean-Drapeau
  - Plateau-Mont-Royal polychrome brick & greystone triplexes: staggered ashlar courses,
    stamped-tin corniches, fine slate mansard shingles, lived-in pendant/curtain windows,
    arched fanlight doors, Boulangerie/Cafe pastry shopfronts & scalloped awnings
  - Signature exterior black wrought-iron spiral staircases (escaliers exterieurs),
    terrasse bistro tables, red-and-silver BIXI bike dock w/ parked bicycles, slatted green
    park bench, vintage cast-iron lamps & botanical Bezier autumn sugar maples
  - Limestone sidewalk w/ expansion joints & tree grates, granite curb & rain-kissed
    avenue w/ crosswalk, hash-scattered fallen maple leaves & vertical lamp reflections
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _spiral_stair(c: PlaceSceneCanvas, layer: str, sx: float, top_y: float, bot_y: float) -> None:
    """Signature Montreal exterior black wrought-iron spiral staircase & sweeping balustrade."""
    c.rect(layer, sx - 1.5, top_y, 3.0, bot_y - top_y, "#222026")
    c.rect(layer, sx - 4.0, bot_y - 3.0, 8.0, 3.0, "#38343E", rx=0.6)
    steps = 12
    pts = []
    for i in range(steps):
        t = i / (steps - 1)
        sy = top_y + 4 + t * (bot_y - top_y - 7)
        swing = math.sin(t * math.pi * 1.5) * 11.0
        c.rect(layer, min(sx, sx + swing), sy, abs(swing) + 4.5, 2.2, "#32303A", rx=0.5)
        bx_bal = sx + swing + (3.2 if swing >= 0 else -1.0)
        c.rect(layer, bx_bal, sy - 8.8, 1.1, 9.2, "#2A2830")
        pts.append((sx + swing, sy - 8.5))
    d_top = "M" + "L".join(f"{_r(x)},{_r(y)}" for x, y in pts)
    d_bot = "L".join(f"{_r(x)},{_r(y + 1.8)}" for x, y in reversed(pts))
    c.path(layer, f"{d_top}L{d_bot}Z", fill="#26242C")


def _maple_tree(c: PlaceSceneCanvas, bx: float, by: float, h: float, rx: float, col_set: tuple[str, str, str, str], seed: int) -> None:
    deep, mid, hi, rim = col_set
    c.ellipse("ground_surface", bx + 6, by + 2, rx * 0.88, 5.2, "#28222C", a=0.22)
    c.rect("near_street", bx - 2.6, by - h * 0.62, 5.2, h * 0.64, grad=lin_grad(bx - 2.6, by, bx + 2.6, by, "#5A4236", "#362720"))
    cy = by - h * 0.66
    c.beam("near_street", bx, cy + 8, bx - rx * 0.45, cy - 8, 2.4, "#4A362C")
    c.beam("near_street", bx, cy + 6, bx + rx * 0.42, cy - 6, 2.2, "#382820")
    for ox, oy, sx_c, sy_c, col in [
        (0, 6, rx * 1.85, rx * 1.18, deep), (-rx * 0.28, -2, rx * 1.44, rx * 0.98, mid),
        (rx * 0.30, 0, rx * 1.28, rx * 0.90, mix(deep, mid, 0.55)),
        (-rx * 0.16, -12, rx * 1.10, rx * 0.74, hi), (-rx * 0.30, -16, rx * 0.72, rx * 0.48, rim),
    ]:
        pts = []
        for i in range(7):
            ang = (i / 7.0) * math.tau
            px = bx + ox + math.cos(ang) * sx_c * 0.5 * (0.86 + 0.16 * math.sin(i * 2.1 + seed))
            py = cy + oy + math.sin(ang) * sy_c * 0.5 * (0.84 + 0.16 * math.cos(i * 1.9 + seed))
            pts.append((px, py))
        parts = [f"M{_r(pts[0][0])},{_r(pts[0][1])}"]
        for i in range(7):
            p0, p1 = pts[i], pts[(i + 1) % 7]
            mx, my = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5
            dx, dy = mx - (bx + ox), my - (cy + oy)
            dist = max(1.0, math.hypot(dx, dy))
            parts.append(f"Q{_r(mx + dx / dist * 5.8)},{_r(my + dy / dist * 5.8)},{_r(p1[0])},{_r(p1[1])}")
        c.path("near_street", "".join(parts) + "Z", fill=col)
    for i in range(9):
        c.ellipse("near_street", bx - rx * 0.65 + _pseudo(i + seed * 7, 2.1) * rx * 1.3, cy - rx * 0.55 + _pseudo(i + seed * 5, 4.9) * rx * 0.9, 2.0, 1.2, rim, a=0.84)


def _draw_sky_and_mount_royal(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#F29D8C", "#FEE4BC", 0.0, 0.56))
    # Double warm St. Lawrence sunset shafts over Mount Royal Cross & skyline
    c.poly("sky_haze", [(256, 0), (416, 0), (496, 188), (318, 188)], grad=lin_grad(336, 0, 408, 188, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(504, 0), (624, 0), (684, 188), (572, 188)], grad=lin_grad(564, 0, 626, 188, "#FFD8B8", "#FFD8B8", 0.10, 0.0))
    for cx, cy, cw, ch, col, al in [(168, 24, 182, 4.4, "#FFE6D0", 0.30), (404, 40, 134, 3.2, "#FFF2DE", 0.24), (638, 22, 174, 4.0, "#FCDED0", 0.28), (824, 34, 134, 3.4, "#FCD8C6", 0.24)]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(166, 58, 220, 28, "#9E94B6", "#D29AA6", "#FDE4C8", a=0.46, seed=4)
    c.cumulus_bank(776, 54, 226, 28, "#948AAE", "#C894A2", "#FCDEC4", a=0.44, seed=9)
    c.cumulus_bank(396, 70, 144, 18, "#ACA0BE", "#E2B2B0", "#FFE9CE", a=0.26, seed=12)
    c.cumulus_bank(620, 66, 134, 16, "#A496B8", "#DCAAA8", "#FFE4C8", a=0.24, seed=15)
    for gx, gy_b, gs in [(336, 54, 0.85), (358, 44, 0.72), (598, 50, 0.80), (620, 60, 0.66), (470, 40, 0.58)]:
        c.path("sky_haze", f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z", fill="#483A4E", a=0.52)
    for st_x, st_y in [(106, 18), (268, 14), (432, 22), (592, 16), (748, 24), (882, 14), (352, 30), (522, 10), (674, 28), (192, 34), (482, 20), (818, 22)]:
        c.ellipse("lit_night", st_x, st_y, 1.2, 1.2, "#FFF8E4", a=0.72)

    # ===== WOODED MOUNT ROYAL RIDGE w/ sculpted woodland canopy & mist veil =====
    c.path("far_horizon", f"M0,{gy}Q200,126,386,108Q548,96,688,124Q840,136,964,154L964,{gy}Z", grad=lin_grad(480, 96, 480, gy, "#5D6C78", "#34444E"))
    for i in range(44):
        fx = 200.0 + _pseudo(i, 1.7) * 560.0
        fy = 114.0 + _pseudo(i, 4.3) * 30.0 + abs(fx - 480.0) * 0.04
        fc = ["#46644E", "#8E4638", "#C27E38", "#3B5648", "#A64E32"][i % 5]
        c.ellipse("far_horizon", fx, fy, 8.8, 5.0, fc, a=0.82)
        c.ellipse("far_horizon", fx - 4.2, fy - 2.2, 6.2, 3.8, mix(fc, "#FFE4C4", 0.16), a=0.76)
        c.ellipse("far_horizon", fx + 4.4, fy - 1.4, 5.8, 3.6, mix(fc, "#262834", 0.16), a=0.74)
    c.rect("far_horizon", 0, 148, PLACE_VB_W, 20, grad=lin_grad(0, 148, 0, 168, "#FFE6C4", "#FFE6C4", 0.0, 0.22))
    # Subtle St. Lawrence River sliver & Parc Jean-Drapeau shoreline trees behind Biosphere!
    c.rect("mid_water", 574, gy - 20, 108, 20, grad=lin_grad(574, gy - 20, 574, gy, "#4C8FA6", "#265A72"))
    for wi_r in range(5):
        c.wave_glint("mid_water", 588 + _pseudo(wi_r, 3.3) * 80.0, gy - 14 + wi_r * 3.0, 18 + (wi_r % 2) * 8, 1.0, "#DCF6FA", 0.44)
    c.wave_glint("lit_night", 622, gy - 10, 42, 1.5, "#B8E8EE", 0.36)
    for tx_pd, tc_pd in [(584, "#4C6A50"), (650, "#B86A36"), (662, "#8A3E32")]:
        c.ellipse("mid_water", tx_pd, gy - 22, 6.2, 4.4, tc_pd, a=0.88)
        c.rect("mid_water", tx_pd - 1.0, gy - 19, 2.0, 5.0, "#46362E")

    # Iconic ILLUMINATED MOUNT ROYAL CROSS w/ steel lattice bracing (x=478!)
    cx_m, cy_m = 478.0, 98.0
    c.rect("mid_landmark", cx_m - 2.0, cy_m - 44, 4.0, 48, "#ECEAE4")
    c.rect("mid_landmark", cx_m - 12.8, cy_m - 31, 25.6, 3.4, "#ECEAE4")
    for ly_c in range(int(cy_m - 40), int(cy_m - 2), 6):
        c.beam("mid_landmark", cx_m - 1.8, ly_c, cx_m + 1.8, ly_c + 4, 0.7, "#9CA4AC", a=0.72)
    c.glow_halo(cx_m, cy_m - 29, 26, "#FFF8DE", "#FFE6A8", 0.72)
    c.rect("lit_night", cx_m - 1.8, cy_m - 44, 3.6, 48, "#FFFCE8", a=0.98)
    c.rect("lit_night", cx_m - 12.6, cy_m - 31, 25.2, 3.2, "#FFFCE8", a=0.98)

    # Saint Joseph's Oratory ribbed verdigris-copper dome, lantern & limestone drum!
    ox_j, oy_j = 362.0, 128.0
    c.ellipse("mid_landmark", ox_j, oy_j, 15.5, 16.5, grad=lin_grad(ox_j - 15, oy_j - 16, ox_j + 15, oy_j, "#5DA09A", "#2F6664"))
    for rib_x in (-8, 0, 8):
        c.rect("mid_landmark", ox_j + rib_x - 0.5, oy_j - 15 + abs(rib_x) * 0.35, 1.0, 15 - abs(rib_x) * 0.35, "#3E7A76", a=0.58)
    c.rect("mid_landmark", ox_j - 3.4, oy_j - 21, 6.8, 6.2, "#DFDBD2")
    c.rect("mid_landmark", ox_j - 0.7, oy_j - 27, 1.4, 7.0, "#DFB452")
    c.rect("mid_landmark", ox_j - 16.5, oy_j - 2, 33.0, 22, "#E2DDD2")
    c.rect("mid_landmark", ox_j - 18.5, oy_j - 4, 37.0, 3.2, "#F2EDE4")
    for rx_o in (-10.5, -2.0, 6.5):
        c.arch_win("mid_landmark", ox_j + rx_o, oy_j + 3, 4.4, 9.2, "#4A5662")
        c.arch_win("lit_night", ox_j + rx_o + 0.4, oy_j + 3.4, 3.6, 8.2, "#EE9C36", a=0.92)
        c.rect("lit_night", ox_j + rx_o + 1.2, oy_j + 5.2, 2.0, 4.6, "#FFF4C4", a=0.84, rx=0.6)
    c.rect("mid_landmark", ox_j - 20.0, oy_j + 14.0, 40.0, 2.6, "#CFC8BC")  # colonnade base
    c.glow_halo(ox_j, oy_j - 24, 10, "#FFE8A8", "#E89638", 0.52)


def _draw_skyline_and_biosphere(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("mid_landmark", 278, gy - 26, 304, 26, "#3C4452")
    towers = [
        (292, 26, 66, "#5E6A7A", False), (316, 30, 88, "#4C5868", False), (344, 26, 60, "#687484", False),
        (368, 28, 76, "#526070", True), (414, 36, 98, "#4A586B", False),
        (450, 26, 72, "#5E6C7E", False), (476, 28, 62, "#525E70", False),
        (506, 26, 74, "#5C6878", False), (530, 28, 90, "#4E5C6E", False), (556, 26, 60, "#6A7686", False),
    ]
    for tx, tw, th, col, has_crown in towers:
        c.rect("mid_landmark", tx, gy - th, tw, th, grad=lin_grad(tx, gy - th, tx + tw, gy, mix(col, "#F6C8A8", 0.16), mix(col, "#1E2430", 0.32)))
        c.rect("mid_landmark", tx, gy - th, 2.2, th, mix(col, "#FFE2BA", 0.28), a=0.52)
        if th >= 85:
            c.rect("mid_landmark", tx + 4, gy - th - 4.5, tw - 8, 4.5, mix(col, "#28303E", 0.25))
            c.ellipse("lit_night", tx + tw * 0.5, gy - th - 6.0, 1.3, 1.3, "#FF7868", a=0.92)
        if has_crown:
            c.poly("mid_landmark", [(tx, gy - th), (tx + tw * 0.5, gy - th - 14), (tx + tw, gy - th)], "#4B8682")
            c.rect("mid_landmark", tx + tw * 0.5 - 0.6, gy - th - 20, 1.2, 6.2, "#9AB0BC")
        for wy in range(int(gy - th + 8), int(gy - 18), 9):
            for wx in range(int(tx + 4), int(tx + tw - 5), 6):
                if (wx + wy) % 3 != 0:
                    c.rect("lit_night", wx, wy, 3.2, 4.2, "#FFE2A2", a=0.78)
    # Place Ville Marie cruciform fins & iconic rotating rooftop beacon!
    c.rect("mid_landmark", 422, gy - 98, 2.4, 72, "#748698", a=0.52)
    c.rect("mid_landmark", 440, gy - 98, 2.4, 72, "#323C4C", a=0.58)
    c.glow_halo(432, gy - 100, 16, "#FFF4CE", "#F2A842", 0.66)
    c.poly("lit_night", [(432, gy - 100), (546, gy - 122), (542, gy - 106), (432, gy - 99)], grad=lin_grad(432, gy - 100, 544, gy - 114, "#FFF4C4", "#FFF4C4", 0.24, 0.0))

    # Montreal BIOSPHERE geodesic sphere w/ crisp full triangular diagrid!
    bx, by, br = 618.0, gy - 26.0, 28.0
    c.ellipse("mid_landmark", bx, by, br, br, "#96B2BE", a=0.40)
    for dy_g in (-18, -9, 0, 9, 18):
        hw = math.sqrt(max(1.0, br * br - dy_g * dy_g))
        c.rect("mid_landmark", bx - hw, by + dy_g - 0.5, hw * 2, 1.0, "#466070", a=0.74)
    for dx_g in (-18, -9, 0, 9, 18):
        hh = math.sqrt(max(1.0, br * br - dx_g * dx_g))
        c.rect("mid_landmark", bx + dx_g - 0.5, by - hh, 1.0, hh * 2, "#466070", a=0.64)
    for d0, d1 in [(-20, -2), (-10, 8), (0, 18), (-16, 2), (-6, 12)]:
        c.beam("mid_landmark", bx + d0, by - 18, bx + d1, by + 18, 0.85, "#3B5464", a=0.60)
        c.beam("mid_landmark", bx + d1, by - 18, bx + d0, by + 18, 0.85, "#3B5464", a=0.60)
    c.ellipse("lit_night", bx, by, br * 0.72, br * 0.72, grad=rad_grad(bx, by, br * 0.72, "#B8E6EE", "#4C889E", 0.46, 0.0))


def _draw_plateau_triplexes(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    left_row = [(-4, 98, 122, "#B6624E", "#2F584A"), (92, 98, 134, "#D2CBC0", "#9E3E34"), (188, 96, 118, "#C67458", "#3B5E86")]
    right_row = [(676, 96, 120, "#CCC5B8", "#9E3E34"), (770, 98, 134, "#B8604C", "#345C4E"), (866, 98, 122, "#D8D0C4", "#3B5E86")]
    for idx, (hx, hw, hh, wall, door_col) in enumerate(left_row + right_row):
        hy = gy - hh
        sh = mix(wall, "#3E2E36", 0.30)
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, wall, sh))
        for r_i in range(12):
            by_m = hy + 16 + r_i * 9.0
            for k_i in range(4):
                px_m = hx + 5 + _pseudo(idx * 41 + r_i * 7 + k_i, 3.1) * max(8.0, hw - 20.0)
                c.rect("mid_architecture", px_m, by_m, 10.5, 3.2, mix(wall, "#FFF4E4", 0.16) if (r_i + k_i) % 2 == 0 else mix(wall, "#3E2826", 0.16), a=0.28, rx=0.4)
        # Ornate stamped-tin cornice & mansard slate roof w/ fine shingle courses!
        c.cornice_dentils("mid_architecture", hx - 1, hy - 2, hw + 2, 7.5, "#3E383C", "#686066", "#221E24")
        c.poly("mid_architecture", [(hx - 2, hy - 2), (hx + 8, hy - 18), (hx + hw - 8, hy - 18), (hx + hw + 2, hy - 2)], "#38404A")
        for sr in range(3):
            sy_r = hy - 14 + sr * 4.5
            c.rect("mid_architecture", hx + 6 - sr * 2.2, sy_r, hw - 12 + sr * 4.4, 1.0, "#5C6874", a=0.38)
        for dx_d in (hx + 20, hx + hw - 36):
            c.rect("mid_architecture", dx_d, hy - 15, 16, 13, "#EAE2D4")
            c.poly("mid_architecture", [(dx_d - 2.0, hy - 15), (dx_d + 8, hy - 21), (dx_d + 18.0, hy - 15)], "#2E353E")
            c.rect("mid_architecture", dx_d - 1.0, hy - 15.6, 18.0, 1.4, "#F2EAE0")
            c.rect("mid_architecture", dx_d + 3, hy - 12, 10, 9, "#46505C")
            c.rect("lit_night", dx_d + 3, hy - 12, 10, 9, grad=rad_grad(dx_d + 8, hy - 7.5, 7, "#FFF4C4", "#E69238", 0.94, 0.76))
        # Tall recessed windows w/ carved limestone lintels, sills & lived-in Edison interiors
        for wy in (hy + 22, hy + 56):
            for wx in (hx + 14, hx + hw - 34):
                c.rect("mid_architecture", wx - 2, wy - 4, 24, 4.0, "#E4DDD2")
                c.rect("mid_architecture", wx - 1.5, wy + 24, 23, 2.5, "#CFC7BC")
                c.rect("mid_architecture", wx, wy, 20, 24, "#424A56", rx=0.6)
                c.poly("mid_architecture", [(wx + 2, wy + 22), (wx + 12, wy + 2), (wx + 15, wy + 2), (wx + 5, wy + 22)], "#C4E2F0", a=0.22)
                c.rect("lit_night", wx + 1, wy + 1, 18, 22, grad=rad_grad(wx + 10, wy + 12, 14, "#FFF4C4", "#E69238", 0.96, 0.78))
                c.rect("lit_night", wx + 9.6, wy + 1, 0.8, 5.2, "#342824", a=0.72)
                c.ellipse("lit_night", wx + 10, wy + 7.0, 1.8, 1.2, "#FFFCE4", a=0.96)
                c.rect("mid_architecture", wx + 9.4, wy, 1.2, 24, "#FAF4EC", a=0.72)
                c.rect("lit_night", wx + 9.4, wy, 1.2, 24, "#342824", a=0.76)
                c.rect("lit_night", wx + 1, wy + 11.5, 18, 1.0, "#342824", a=0.70)
        # 2nd-floor wrought-iron balcony railing, fanlight door, brass mailbox & spiral stair
        c.rect("mid_architecture", hx + 18, hy + 46, hw - 36, 2.2, "#24222A")
        c.rect("mid_architecture", hx + 18, hy + 38, hw - 36, 1.4, "#24222A")
        for bi in range(int(hx + 22), int(hx + hw - 18), 6):
            c.rect("mid_architecture", bi, hy + 38, 1.0, 9.0, "#24222A")
        for fl_x in (hx + 26, hx + hw - 32):
            c.ellipse("mid_architecture", fl_x, hy + 38.0, 3.8, 2.2, "#467048")
            c.ellipse("mid_architecture", fl_x, hy + 36.2, 2.0, 1.5, "#DF4C46")
        dcx = hx + hw * 0.5
        c.rect("mid_architecture", dcx - 10, gy - 34, 20, 34, door_col, rx=2.0)
        c.rect("mid_architecture", dcx - 12, gy - 3, 24, 3.0, "#B8B0A4")
        c.rect("mid_architecture", dcx + 12.5, gy - 22, 4.2, 5.2, "#DFB452", rx=0.6)
        if idx in (0, 2, 4):
            c.rect("mid_architecture", hx + hw * 0.12, hy - 28, 9.0, 12.0, "#9E5242")
            c.rect("mid_architecture", hx + hw * 0.12 - 1.0, hy - 30, 11.0, 2.4, "#4A3A36")
        if idx in (2, 3):
            c.scalloped_awning("mid_architecture", dcx - 22, gy - 37, 44, 6.2, 5, "#9E3E34" if idx == 2 else "#345C4E", "#FAF4E8")
            # Hanging French Boulangerie/Cafe sign bracket & warm display pastry glow!
            c.rect("mid_architecture", dcx + 22, gy - 48, 9.5, 1.4, "#2E282A")
            c.rect("mid_architecture", dcx + 23.5, gy - 46.5, 10.5, 7.2, "#FAF2DE", rx=0.8)
            c.rect("mid_architecture", dcx + 25.0, gy - 44.5, 7.5, 1.4, "#9E3E34")
        c.rect("mid_architecture", dcx - 7, gy - 30, 14, 12, "#46505C")
        c.rect("lit_night", dcx - 6, gy - 29, 12, 10, grad=rad_grad(dcx, gy - 24, 8, "#FFF4C4", "#E69238", 0.92, 0.72))
        _spiral_stair(c, "near_street", dcx + (18 if idx % 2 == 0 else -18), hy + 46, gy)


def _draw_street_and_ground(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Weathered Montreal limestone sidewalk w/ expansion joints, stone grain & granite curb
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 30, grad=lin_grad(0, gy, 0, gy + 30, "#CEC6BA", "#9A9288"))
    for fx_s in range(0, 960, 56):
        c.rect("ground_surface", fx_s, gy, 1.2, 30, "#6E665E", a=0.36)
    for i in range(64):
        c.ellipse("ground_surface", 8 + _pseudo(i, 6.1) * 944.0, gy + 3 + _pseudo(i, 8.7) * 24.0, 2.2, 1.0, "#EFE6DA" if i % 2 == 0 else "#7E766C", a=0.28)
    c.rect("ground_surface", 0, gy + 29, PLACE_VB_W, 4.0, "#625C58")
    for cj_x in range(0, 960, 42):
        c.rect("ground_surface", cj_x, gy + 29, 1.2, 4.0, "#3E3834", a=0.52)
    c.rect("ground_surface", 0, gy + 33, PLACE_VB_W, gh - 33, grad=lin_grad(0, gy + 33, 0, 320, "#464854", "#282A36"))
    # Subtle rain-kissed asphalt grain & curb specular sheen
    for i in range(92):
        ax_g = 6.0 + _pseudo(i, 4.1) * 948.0
        ay_g = gy + 35.0 + _pseudo(i, 7.9) * 48.0
        c.ellipse("ground_surface", ax_g, ay_g, 2.4, 0.9, "#6E768A" if i % 2 == 0 else "#1E202C", a=0.28)
    c.rect("ground_surface", 0, gy + 33, PLACE_VB_W, 1.2, "#7C88A0", a=0.34)
    c.rect("ground_surface", 0, gy, 286, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#261E24", "#3A3038", 0.30, 0.0))
    c.rect("ground_surface", 674, gy, 290, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#261E24", "#3A3038", 0.30, 0.0))
    # Painted white crosswalk bars, dashed divider & rain-kissed avenue reflections!
    for ci in range(4):
        c.poly("ground_surface", [(442 + ci * 22, gy + 38), (456 + ci * 22, gy + 38), (464 + ci * 22, gy + 74), (446 + ci * 22, gy + 74)], "#E8E2D8", a=0.58)
    for dx in (84, 214, 344, 624, 754, 884):
        c.rect("ground_surface", dx, gy + 56, 36, 3.0, "#E4CA78", a=0.46)
    for rx_l in (154, 326, 392, 636, 814):
        col_r = "#FF8E7A" if rx_l == 392 else "#FFE09E"
        c.rect("lit_night", rx_l - 6, gy + 36, 12, 34, grad=lin_grad(rx_l, gy + 36, rx_l, gy + 70, col_r, "#E88E38", 0.22, 0.0))
        c.wave_glint("lit_night", rx_l, gy + 44, 24, 1.4, col_r, 0.34)
        c.wave_glint("lit_night", rx_l, gy + 54, 16, 1.2, col_r, 0.24)

    # Inlaid cast-iron sidewalk tree grates & botanical autumn sugar maples!
    for tx_g in (286, 672):
        c.rect("ground_surface", tx_g - 14, gy + 2, 28, 8.0, "#3A3840", rx=0.8)
        for gx_s in range(tx_g - 11, tx_g + 12, 5):
            c.rect("ground_surface", gx_s, gy + 3, 1.2, 6.0, "#6E6A66", a=0.62)
    _maple_tree(c, 286, gy + 2, 118, 30, ("#7C2824", "#BA4232", "#E6723A", "#F8A45C"), 2)
    _maple_tree(c, 672, gy + 2, 122, 32, ("#8C521C", "#CA7E28", "#EEAC3E", "#FCD66C"), 6)
    for tx_b, bc_b in [(286, "#E88A46"), (672, "#F2BA54")]:
        c.ellipse("lit_night", tx_b, gy - 68, 28, 12, grad=rad_grad(tx_b, gy - 68, 28, bc_b, bc_b, 0.22, 0.0))

    # Ornate cast-iron Montreal globe streetlamps w/ fluted bases
    for lx in (326, 636):
        c.rect("near_street", lx - 3.6, gy - 12, 7.2, 14, "#2A2E34", rx=1.2)
        c.rect("near_street", lx - 2.0, gy - 68, 4.0, 58, "#2E3438")
        c.ellipse("near_street", lx, gy - 72, 6.2, 6.2, "#FAF4DE")
        c.glow_halo(lx, gy - 72, 26, "#FFE8A8", "#E89638", 0.66)
        c.ellipse("lit_night", lx, gy - 72, 5.8, 5.8, "#FFF8DC", a=0.98)
        c.ellipse("lit_night", lx, gy + 12, 34, 7.5, grad=rad_grad(lx, gy + 12, 34, "#FFE09E", "#E88E38", 0.24, 0.0))

    # Iconic red-and-silver BIXI bike dock w/ terminal kiosk & parked bicycles!
    c.rect("near_street", 362, gy - 22, 6.5, 22, "#2A2830", rx=1.0)
    c.rect("near_street", 363.2, gy - 19, 4.2, 6.5, "#C84238", rx=0.6)
    c.rect("near_street", 370, gy - 3, 56, 3.0, "#464852")
    for bx_d in (378, 394, 410):
        c.rect("near_street", bx_d, gy - 12, 2.2, 12, "#2A2830")
        c.ellipse("near_street", bx_d + 4.5, gy - 6.0, 4.6, 4.6, "#28282E")
        c.ellipse("near_street", bx_d + 4.5, gy - 6.0, 2.8, 2.8, "#B4B0A8")
        c.beam("near_street", bx_d + 4.5, gy - 6.0, bx_d + 9.0, gy - 15.0, 1.5, "#C84238")
        c.rect("near_street", bx_d + 8.5, gy - 15.2, 3.8, 2.8, "#D4D2CC", rx=0.5)  # BIXI front basket
        c.rect("near_street", bx_d + 7.2, gy - 16.5, 4.2, 1.6, "#2A2830")
    # Slatted forest-green Montreal park bench + sidewalk cafe bistro table!
    c.rect("near_street", 502, gy - 16, 44, 3.2, "#3B644A", rx=0.6)
    c.rect("near_street", 500, gy - 10, 48, 2.8, "#4A7858", rx=0.6)
    c.rect("near_street", 504, gy - 15, 2.6, 15, "#26242A")
    c.rect("near_street", 540, gy - 15, 2.6, 15, "#26242A")
    for tx_b in (212, 742):
        c.ellipse("ground_surface", tx_b, gy + 10, 13, 2.4, "#2A2228", a=0.26)
        c.rect("ground_surface", tx_b - 1.0, gy - 2, 2.0, 12, "#3A3432")
        c.ellipse("ground_surface", tx_b, gy - 2.6, 9.2, 2.4, "#F2E8D8")
        c.rect("ground_surface", tx_b - 3.2, gy - 5.4, 2.4, 2.4, "#C84238", rx=0.4)
        for dx_c in (-11, 11):
            c.rect("ground_surface", tx_b + dx_c - 2.8, gy + 2.0, 5.6, 1.6, "#6E4A36")
            c.rect("ground_surface", tx_b + dx_c - 2.2, gy + 2.0, 1.1, 7.6, "#3A2C26")
            c.rect("ground_surface", tx_b + dx_c + 1.1, gy + 2.0, 1.1, 7.6, "#3A2C26")

    # Deterministic hash-scattered fallen crimson & gold maple leaves (zero modulo lines!)
    for i in range(68):
        lx_l = 10.0 + _pseudo(i, 11.3) * 940.0
        ly_l = gy + 3.0 + _pseudo(i, 19.7) * 24.0
        c.ellipse("ground_surface", lx_l, ly_l, 2.4, 1.2, ["#C84232", "#E68A32", "#F2BE46", "#9E3426"][i % 4], a=0.82)


def build_montreal() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/montreal",
        name="Montreal",
        subtitle="Mount Royal Cross, Saint Joseph's Oratory, Biosphère, Greystone Triplexes & Spiral Stairs",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_mount_royal(c)
    _draw_skyline_and_biosphere(c)
    _draw_plateau_triplexes(c)
    _draw_street_and_ground(c)
    return c.to_scene_dict()
