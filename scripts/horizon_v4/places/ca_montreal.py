"""#011 Montreal, Canada — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Montreal Plateau editorial craft:
  - Crisp St. Lawrence sunset fading into indigo-slate twilight, cirrus wisps, cumulus banks
  - Far wooded MOUNT ROYAL ridge crowned w/ the iconic illuminated MOUNT ROYAL CROSS + green
    copper dome of Saint Joseph's Oratory on the west slope
  - Mid-far skyline silhouette: Place Ville Marie cruciform tower, downtown towers w/ lit
    window grids & the unmistakable Montreal BIOSPHERE geodesic sphere on Parc Jean-Drapeau!
  - Classic Montreal greystone & red-brick triplex townhouses w/ projecting ornate cornices,
    mansard slate roofs, dormer windows, colorful arched doors, and ICONIC EXTERIOR
    WROUGHT-IRON SPIRAL STAIRCASES sweeping from 2nd-floor balconies to the sidewalk!
  - Botanical autumn crimson/amber maple trees, globe Montreal streetlamps, BIXI bike dock,
    sidewalk bistro terrace & café awning!
  - Organic ground plane (ZERO uniform brick grid!): irregular weathered limestone flagstones,
    granite curb, rain-kissed avenue lane w/ soft twilight reflections & fallen maple leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _spiral_stair(c: PlaceSceneCanvas, layer: str, sx: float, top_y: float, bot_y: float) -> None:
    """Signature Montreal exterior black wrought-iron spiral staircase & sweeping balustrade."""
    c.rect(layer, sx - 1.5, top_y, 3.0, bot_y - top_y, "#222026")  # center cast-iron pole
    steps = 11
    for i in range(steps):
        t = i / (steps - 1)
        sy = top_y + 4 + t * (bot_y - top_y - 6)
        swing = math.sin(t * math.pi * 1.45) * 10.5
        c.rect(layer, min(sx, sx + swing), sy, abs(swing) + 4.5, 2.2, "#32303A", rx=0.5)
        c.rect(layer, sx + swing + (3.2 if swing >= 0 else -1.0), sy - 8.5, 1.1, 9.0, "#2A2830")
    # Sweeping curved outer wrought-iron handrail ribbon
    pts = []
    for i in range(steps):
        t = i / (steps - 1)
        sy = top_y - 4 + t * (bot_y - top_y - 6)
        swing = math.sin(t * math.pi * 1.45) * 12.0
        pts.append((sx + swing, sy))
    d_top = "M" + "L".join(f"{_r(x)},{_r(y)}" for x, y in pts)
    d_bot = "L".join(f"{_r(x)},{_r(y + 1.8)}" for x, y in reversed(pts))
    c.path(layer, f"{d_top}L{d_bot}Z", fill="#26242C")


def _maple_tree(c: PlaceSceneCanvas, bx: float, by: float, h: float, rx: float, col_set: tuple[str, str, str], seed: int) -> None:
    """Botanical autumn sugar maple framing Montreal sidewalk (zero circle blobs!)."""
    deep, mid, hi = col_set
    c.ellipse("ground_surface", bx + 6, by + 2, rx * 0.88, 5.5, "#28222C", a=0.22)
    c.rect("near_street", bx - 2.6, by - h * 0.62, 5.2, h * 0.64, "#4A362C")
    cy = by - h * 0.66
    c.beam("near_street", bx, cy + 8, bx - rx * 0.45, cy - 8, 2.4, "#4A362C")
    c.beam("near_street", bx, cy + 6, bx + rx * 0.42, cy - 6, 2.2, "#382820")
    for ox, oy, sx_c, sy_c, col in [
        (0, 6, rx * 1.8, rx * 1.15, deep),
        (-rx * 0.28, -2, rx * 1.4, rx * 0.96, mid),
        (rx * 0.30, 0, rx * 1.25, rx * 0.88, mix(deep, mid, 0.55)),
        (-rx * 0.16, -12, rx * 1.08, rx * 0.72, hi),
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


def _draw_sky_and_mount_royal(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#F29D8C", "#FEE4BC", 0.0, 0.56))
    c.cirrus_streak(168, 24, 178, 4.2, "#FFE6D0", 0.30)
    c.cirrus_streak(638, 22, 172, 4.0, "#FCDED0", 0.26)
    c.cumulus_bank(166, 58, 218, 26, "#9E94B6", "#D29AA6", "#FDE4C8", a=0.44, seed=4)
    c.cumulus_bank(776, 54, 224, 28, "#948AAE", "#C894A2", "#FCDEC4", a=0.42, seed=9)
    for gx, gy_b, gs in [(342, 54, 0.85), (362, 46, 0.72), (598, 52, 0.80)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}"
            f"Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}"
            f"Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}"
            f"Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z",
            fill="#483A4E",
            a=0.52,
        )

    # ===== WOODED MOUNT ROYAL RIDGE (x=180..790) =====
    c.path("far_horizon", f"M0,{gy}Q200,126,386,108Q548,96,688,124Q840,136,964,154L964,{gy}Z", grad=lin_grad(480, 96, 480, gy, "#5D6C78", "#34444E"))
    # Subtle autumn woodland canopy dusting Mount Royal
    for i in range(44):
        fx = 210 + i * 13.5
        fy = 124 + int(math.sin(i * 0.42) * 14) + (i % 3) * 5
        c.ellipse("far_horizon", fx, fy, 11.5, 6.2, ["#4C6854", "#8A4A3E", "#B67638", "#3B5648"][i % 4], a=0.72)

    # Iconic ILLUMINATED MOUNT ROYAL CROSS w/ slender steel lattice truss (x=478!)
    cx_m, cy_m = 478.0, 98.0
    c.rect("mid_landmark", cx_m - 1.6, cy_m - 44, 3.2, 48, "#ECEAE4")
    c.rect("mid_landmark", cx_m - 12.5, cy_m - 31, 25.0, 3.0, "#ECEAE4")
    c.glow_halo(cx_m, cy_m - 29, 24, "#FFF8DE", "#FFE6A8", 0.68)
    c.rect("lit_night", cx_m - 1.6, cy_m - 44, 3.2, 48, "#FFFCE8", a=0.98)
    c.rect("lit_night", cx_m - 12.5, cy_m - 31, 25.0, 3.0, "#FFFCE8", a=0.98)

    # Saint Joseph's Oratory verdigris-copper dome (drawn BEFORE drum front so only upper dome shows!)
    ox_j, oy_j = 362.0, 128.0
    c.ellipse("mid_landmark", ox_j, oy_j, 15.0, 16.0, grad=lin_grad(ox_j - 15, oy_j - 16, ox_j + 15, oy_j, "#5DA09A", "#2F6664"))
    c.rect("mid_landmark", ox_j - 3.2, oy_j - 21, 6.4, 6.0, "#DFDBD2")
    c.rect("mid_landmark", ox_j - 0.7, oy_j - 27, 1.4, 7.0, "#DFB452")
    # White limestone octagonal drum & arched clerestory row grounding dome onto Mount Royal!
    c.rect("mid_landmark", ox_j - 16.0, oy_j - 2, 32.0, 22, "#E2DDD2")
    c.rect("mid_landmark", ox_j - 18.0, oy_j - 4, 36.0, 3.2, "#F2EDE4")
    for rx_o in (-10, -2, 6):
        c.rect("mid_landmark", ox_j + rx_o, oy_j + 3, 4.0, 9.0, "#4A5662", rx=1.6)


def _draw_skyline_and_biosphere(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Continuous dense downtown podium & low-rise brick skyline base (zero floating gaps!)
    c.rect("mid_landmark", 278, gy - 26, 404, 26, "#3C4452")
    # Downtown skyline (1000 de La Gauchetière copper crown + Place Ville Marie cruciform slab!)
    towers = [
        (292, 26, 66, "#5E6A7A", False), (316, 30, 88, "#4C5868", False), (344, 26, 60, "#687484", False),
        (368, 28, 76, "#526070", True),  # 1000 de La Gauchetière pitched copper crown!
        (414, 36, 98, "#4A586B", False),  # Place Ville Marie cruciform slab
        (450, 26, 72, "#5E6C7E", False), (476, 28, 62, "#525E70", False),
        (506, 26, 74, "#5C6878", False), (530, 28, 90, "#4E5C6E", False), (556, 26, 60, "#6A7686", False),
    ]
    for tx, tw, th, col, has_crown in towers:
        c.rect("mid_landmark", tx, gy - th, tw, th, grad=lin_grad(tx, gy - th, tx + tw, gy, mix(col, "#F6C8A8", 0.16), mix(col, "#1E2430", 0.32)))
        c.rect("mid_landmark", tx, gy - th, 2.2, th, mix(col, "#FFE2BA", 0.28), a=0.52)
        if has_crown:
            c.poly("mid_landmark", [(tx, gy - th), (tx + tw * 0.5, gy - th - 14), (tx + tw, gy - th)], "#4B8682")
        for wy in range(int(gy - th + 8), int(gy - 18), 9):
            for wx in range(int(tx + 4), int(tx + tw - 5), 6):
                if (wx + wy) % 3 != 0:
                    c.rect("lit_night", wx, wy, 3.2, 4.2, "#FFE2A2", a=0.78)
    # Place Ville Marie rooftop beacon light
    c.glow_halo(432, gy - 100, 14, "#FFF4CE", "#F2A842", 0.62)

    # ===== MONTREAL BIOSPHERE GEODESIC DOME w/ diagonal triangulation! (x=618) =====
    bx, by, br = 618.0, gy - 26.0, 28.0
    c.ellipse("mid_landmark", bx, by, br, br, "#96B2BE", a=0.38)
    for dy_g in (-16, -8, 0, 8, 16):
        hw = math.sqrt(max(1.0, br * br - dy_g * dy_g))
        c.rect("mid_landmark", bx - hw, by + dy_g - 0.5, hw * 2, 1.0, "#466070", a=0.72)
    for dx_g in (-18, -9, 0, 9, 18):
        hh = math.sqrt(max(1.0, br * br - dx_g * dx_g))
        c.rect("mid_landmark", bx + dx_g - 0.5, by - hh, 1.0, hh * 2, "#466070", a=0.62)
    for d0, d1 in [(-18, 0), (-9, 9), (0, 18)]:
        c.beam("mid_landmark", bx + d0, by - 16, bx + d1, by + 16, 0.8, "#3B5464", a=0.58)
        c.beam("mid_landmark", bx + d1, by - 16, bx + d0, by + 16, 0.8, "#3B5464", a=0.58)
    c.ellipse("lit_night", bx, by, br * 0.72, br * 0.72, grad=rad_grad(bx, by, br * 0.72, "#B8E6EE", "#4C889E", 0.44, 0.0))


def _draw_plateau_triplexes(c: PlaceSceneCanvas) -> None:
    """Signature Montreal greystone & red-brick triplex row w/ mansard roofs & spiral stairs!"""
    gy = c.ground_y
    left_row = [
        (-4, 98, 122, "#B6624E", "#2F584A"),
        (92, 98, 134, "#D2CBC0", "#9E3E34"),
        (188, 96, 118, "#C67458", "#3B5E86"),
    ]
    right_row = [
        (676, 96, 120, "#CCC5B8", "#9E3E34"),
        (770, 98, 134, "#B8604C", "#345C4E"),
        (866, 98, 122, "#D8D0C4", "#3B5E86"),
    ]
    for idx, (hx, hw, hh, wall, door_col) in enumerate(left_row + right_row):
        hy = gy - hh
        sh = mix(wall, "#3E2E36", 0.30)
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, wall, sh))
        # Subtle stone / brick tonal masonry courses
        for r_i in range(11):
            by_m = hy + 18 + r_i * 9.5
            for k_i in range(3):
                c.rect("mid_architecture", hx + 6 + ((r_i * 19 + k_i * 23) % max(8, hw - 20)), by_m, 11, 3.2, mix(wall, "#FFF4E4", 0.16) if (r_i + k_i) % 2 == 0 else mix(wall, "#3E2826", 0.16), a=0.28, rx=0.4)
        # Ornate projecting Montreal cornice & mansard slate roof + dormers
        c.cornice_dentils("mid_architecture", hx - 1, hy - 2, hw + 2, 7.5, "#3E383C", "#686066", "#221E24")
        c.poly("mid_architecture", [(hx - 2, hy - 2), (hx + 8, hy - 18), (hx + hw - 8, hy - 18), (hx + hw + 2, hy - 2)], "#38404A")
        for dx_d in (hx + 20, hx + hw - 36):
            c.rect("mid_architecture", dx_d, hy - 15, 16, 13, "#EAE2D4")
            c.rect("mid_architecture", dx_d + 3, hy - 12, 10, 9, "#46505C")
            c.rect("lit_night", dx_d + 3, hy - 12, 10, 9, grad=rad_grad(dx_d + 8, hy - 7.5, 7, "#FFF4C4", "#E69238", 0.94, 0.76))
        # Tall recessed windows w/ carved limestone lintels & glowing amber interiors
        for wy in (hy + 22, hy + 56):
            for wx in (hx + 14, hx + hw - 34):
                c.rect("mid_architecture", wx - 2, wy - 4, 24, 4.0, "#E4DDD2")  # lintel
                c.rect("mid_architecture", wx, wy, 20, 24, "#424A56", rx=0.6)
                c.rect("lit_night", wx + 1, wy + 1, 18, 22, grad=rad_grad(wx + 10, wy + 12, 14, "#FFF4C4", "#E69238", 0.96, 0.78))
                c.rect("mid_architecture", wx + 9.4, wy, 1.2, 24, "#FAF4EC", a=0.72)
                c.rect("lit_night", wx + 9.4, wy, 1.2, 24, "#342824", a=0.76)
                c.rect("lit_night", wx + 1, wy + 11.5, 18, 1.0, "#342824", a=0.70)
        # 2nd-floor wrought-iron balcony railing + colorful front door + SIGNATURE SPIRAL STAIRCASE!
        c.rect("mid_architecture", hx + 18, hy + 46, hw - 36, 2.2, "#24222A")
        c.rect("mid_architecture", hx + 18, hy + 38, hw - 36, 1.4, "#24222A")
        for bi in range(int(hx + 22), int(hx + hw - 18), 6):
            c.rect("mid_architecture", bi, hy + 38, 1.0, 9.0, "#24222A")
        dcx = hx + hw * 0.5
        c.rect("mid_architecture", dcx - 10, gy - 34, 20, 34, door_col, rx=2.0)
        c.rect("mid_architecture", dcx - 12, gy - 3, 24, 3.0, "#B8B0A4")  # granite stoop step
        c.rect("mid_architecture", dcx + 12.5, gy - 22, 4.2, 5.2, "#DFB452", rx=0.6)  # brass mailbox
        if idx in (0, 2, 4):
            c.rect("mid_architecture", hx + hw * 0.12, hy - 28, 9.0, 12.0, "#9E5242")
            c.rect("mid_architecture", hx + hw * 0.12 - 1.0, hy - 30, 11.0, 2.4, "#4A3A36")
        if idx in (2, 3):
            c.scalloped_awning("mid_architecture", dcx - 22, gy - 37, 44, 6.2, 5, "#9E3E34" if idx == 2 else "#345C4E", "#FAF4E8")
        c.rect("mid_architecture", dcx - 7, gy - 30, 14, 12, "#46505C")
        c.rect("lit_night", dcx - 6, gy - 29, 12, 10, grad=rad_grad(dcx, gy - 24, 8, "#FFF4C4", "#E69238", 0.92, 0.72))
        _spiral_stair(c, "near_street", dcx + (18 if idx % 2 == 0 else -18), hy + 46, gy)


def _draw_street_and_ground(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Weathered Montreal limestone sidewalk + rain-kissed avenue lane (ZERO uniform brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 30, grad=lin_grad(0, gy, 0, gy + 30, "#CEC6BA", "#9A9288"))
    for fx_s in range(0, 960, 56):
        c.rect("ground_surface", fx_s, gy, 1.2, 30, "#6E665E", a=0.36)
    c.rect("ground_surface", 0, gy + 29, PLACE_VB_W, 4.0, "#625C58")  # granite curb
    # Rain-kissed asphalt avenue reflecting twilight lights softly
    c.rect("ground_surface", 0, gy + 33, PLACE_VB_W, gh - 33, grad=lin_grad(0, gy + 33, 0, 320, "#464854", "#282A36"))
    # Grounding contact shadow bands under left & right triplexes
    c.rect("ground_surface", 0, gy, 286, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#261E24", "#3A3038", 0.30, 0.0))
    c.rect("ground_surface", 674, gy, 290, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#261E24", "#3A3038", 0.30, 0.0))
    # Painted white avenue crosswalk bars & dashed center divider
    for ci in range(4):
        c.poly("ground_surface", [(442 + ci * 22, gy + 38), (456 + ci * 22, gy + 38), (464 + ci * 22, gy + 74), (446 + ci * 22, gy + 74)], "#E8E2D8", a=0.58)
    for dx in (84, 214, 344, 624, 754, 884):
        c.rect("ground_surface", dx, gy + 56, 36, 3.0, "#E4CA78", a=0.46)
    # Soft vertical twilight lamp reflections shimmering on rain-kissed avenue!
    for rx_l in (154, 336, 628, 814):
        c.rect("lit_night", rx_l - 6, gy + 36, 12, 34, grad=lin_grad(rx_l, gy + 36, rx_l, gy + 70, "#FFE09E", "#E88E38", 0.22, 0.0))

    # Botanical autumn Montreal sugar maples framing streetscape
    _maple_tree(c, 286, gy + 2, 118, 30, ("#7C2824", "#BA4232", "#E6723A"), 2)
    _maple_tree(c, 672, gy + 2, 122, 32, ("#8C521C", "#CA7E28", "#EEAC3E"), 6)

    # Classic globe Montreal streetlamps
    for lx in (326, 636):
        c.rect("near_street", lx - 2.0, gy - 68, 4.0, 70, "#2E3438")
        c.ellipse("near_street", lx, gy - 72, 6.2, 6.2, "#FAF4DE")
        c.glow_halo(lx, gy - 72, 24, "#FFE8A8", "#E89638", 0.62)
        c.ellipse("lit_night", lx, gy - 72, 5.8, 5.8, "#FFF8DC", a=0.98)

    # BIXI-style bike dock rack + green cast-iron Montreal park bench!
    for bx_d in range(384, 424, 12):
        c.rect("near_street", bx_d, gy - 12, 2.2, 12, "#2A2830")
        c.ellipse("near_street", bx_d + 4, gy - 6, 4.6, 4.6, "#C84238")
        c.ellipse("near_street", bx_d + 4, gy - 6, 2.8, 2.8, "#9A9288")
    c.rect("near_street", 502, gy - 16, 44, 3.2, "#3B644A", rx=0.6)
    c.rect("near_street", 500, gy - 10, 48, 2.8, "#4A7858", rx=0.6)
    c.rect("near_street", 504, gy - 15, 2.6, 15, "#26242A")
    c.rect("near_street", 540, gy - 15, 2.6, 15, "#26242A")

    # Wind-scattered fallen crimson & gold maple leaves (coprime stride — zero pairs!)
    for i in range(36):
        lx_l = (i * 197 + 23) % 940 + 10
        ly_l = gy + 4 + ((i * 13 + 5) % 23)
        c.ellipse("ground_surface", lx_l, ly_l, 2.4, 1.2, ["#C84232", "#E68A32", "#F2BE46", "#9E3426"][i % 4], a=0.80)


def build_montreal() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/montreal",
        name="Montreal",
        subtitle="Mount Royal Cross, Biosphère, Place Ville Marie, Greystone Triplexes & Spiral Stairs",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_mount_royal(c)
    _draw_skyline_and_biosphere(c)
    _draw_plateau_triplexes(c)
    _draw_street_and_ground(c)
    return c.to_scene_dict()
