"""#008 Vermont · Stowe, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x New England autumn cover editorial craft:
  - Crisp autumn golden-hour sky wash (zero clipped oval edges!), wispy cirrus, rosy-amber
    cumulus banks & V-formation migrating geese
  - Rolling Green Mountains in 3 misty autumn-foliage ridge planes + quilted patchwork golden
    wheat / sage pasture / russet hillside fields + classic timber slatted farm WINDMILL!
  - Star landmark: iconic STOWE COMMUNITY CHURCH (crisp white clapboard New England meetinghouse,
    green shuttered arched windows, tall multi-tier white steeple, clock dial & glowing spire!)
  - Authentic Vermont farmstead: weathered red gambrel-roof barn w/ white X-braced hayloft
    doors, cupola vent, attached cylindrical stone silo w/ domed steel cap, golden hay bales,
    and cozy white clapboard maple sugarhouse / farmhouse w/ glowing porch lantern & chimney smoke!
  - Sculpted botanical Bezier autumn maple & white-bark birch trees (crimson, burnt orange,
    amber-gold — zero lollipop circles!), zigzag wooden split-rail fence & fieldstone posts!
  - Organic ground plane (ZERO uniform brick grid!): winding warm country dirt/gravel lane w/
    lush wildflower grass median, wheel ruts, golden rolled hay bales, scattered crimson maple
    leaves & warm Blue-Hour window spills!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _autumn_tree(
    c: PlaceSceneCanvas,
    bx: float,
    by: float,
    h: float,
    crown_rx: float,
    crown_ry: float,
    palette: tuple[str, str, str, str],
    seed: int,
    birch: bool = False,
) -> None:
    """Botanical Bezier autumn maple or white-bark paper birch (4 tonal depth planes, zero ovals!)."""
    deep, mid, hi, rim = palette
    c.ellipse("ground_surface", bx + 10, by + 3, crown_rx * 0.92, 6.5, "#3E2E24", a=0.22)
    trunk_col = "#E8E2D8" if birch else "#4A362C"
    trunk_sh = "#C4BCB0" if birch else "#32231D"
    tw = 5.4 if not birch else 4.2
    c.rect("near_street", bx - tw * 0.5, by - h * 0.65, tw, h * 0.67, grad=lin_grad(bx - tw * 0.5, by, bx + tw * 0.5, by, trunk_col, trunk_sh))
    if birch:
        for ly in range(int(by - h * 0.58), int(by - 8), 10):
            c.rect("near_street", bx - tw * 0.4, ly, tw * 0.72, 1.3, "#4A423C", a=0.68)
    cy = by - h * 0.66
    c.beam("near_street", bx, cy + 8, bx - crown_rx * 0.44, cy - 8, 2.8, trunk_col)
    c.beam("near_street", bx, cy + 6, bx + crown_rx * 0.42, cy - 6, 2.4, trunk_sh)

    def _cloud(cx: float, cy_c: float, w: float, hc: float, col: str, sd: int) -> None:
        pts = []
        for i in range(7):
            ang = (i / 7.0) * math.tau
            rx_i = w * 0.5 * (0.86 + 0.16 * math.sin(i * 2.2 + sd))
            ry_i = hc * 0.5 * (0.84 + 0.16 * math.cos(i * 1.9 + sd))
            pts.append((cx + math.cos(ang) * rx_i, cy_c + math.sin(ang) * ry_i))
        parts = [f"M{_r(pts[0][0])},{_r(pts[0][1])}"]
        for i in range(7):
            p0, p1 = pts[i], pts[(i + 1) % 7]
            mx, my = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5
            dx, dy = mx - cx, my - cy_c
            dist = max(1.0, math.hypot(dx, dy))
            bump = 6.5 + ((i * 7 + sd * 3) % 5)
            parts.append(f"Q{_r(mx + dx / dist * bump)},{_r(my + dy / dist * bump)},{_r(p1[0])},{_r(p1[1])}")
        parts.append("Z")
        c.path("near_street", "".join(parts), fill=col)

    _cloud(bx, cy + 6, crown_rx * 1.9, crown_ry * 1.4, deep, seed)
    _cloud(bx - crown_rx * 0.25, cy - 2, crown_rx * 1.5, crown_ry * 1.2, mid, seed + 2)
    _cloud(bx + crown_rx * 0.30, cy + 1, crown_rx * 1.3, crown_ry * 1.1, mix(deep, mid, 0.52), seed + 3)
    _cloud(bx - crown_rx * 0.20, cy - 11, crown_rx * 1.2, crown_ry * 0.9, hi, seed + 5)
    _cloud(bx - crown_rx * 0.36, cy - 15, crown_rx * 0.85, crown_ry * 0.65, rim, seed + 7)
    for i in range(10):
        fx = bx - crown_rx * 0.72 + ((i * 19 + seed * 11) % max(6, int(crown_rx * 1.4)))
        fy = cy - crown_ry * 0.75 + ((i * 13 + seed * 7) % max(6, int(crown_ry * 1.2)))
        c.ellipse("near_street", fx, fy, 2.3, 1.4, rim, a=0.82)


def _rolled_hay_bale(c: PlaceSceneCanvas, cx: float, cy: float, s: float = 1.0) -> None:
    """Golden cylindrical Vermont hay bale with spiral wind motif & contact shadow."""
    c.ellipse("ground_surface", cx + 4 * s, cy + 8 * s, 14 * s, 4.0 * s, "#483222", a=0.28)
    c.rect("ground_surface", cx - 10 * s, cy - 8 * s, 18 * s, 16 * s, grad=lin_grad(cx - 10 * s, cy - 8 * s, cx + 8 * s, cy + 8 * s, "#DFB256", "#9E722C"), rx=2.5 * s)
    c.ellipse("ground_surface", cx - 9 * s, cy, 7.5 * s, 8.0 * s, "#C9983E")
    c.ellipse("ground_surface", cx - 9 * s, cy, 5.2 * s, 5.6 * s, "#E6BE64")
    c.ellipse("ground_surface", cx - 9 * s, cy, 3.0 * s, 3.2 * s, "#A67A2C")
    c.ellipse("ground_surface", cx - 9 * s, cy, 1.2 * s, 1.3 * s, "#E6BE64")


def _draw_sky_and_green_mountains(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 134, grad=lin_grad(0, 58, 0, 192, "#F6B484", "#FEE6BC", 0.0, 0.56))
    c.cirrus_streak(182, 24, 178, 4.2, "#FFE6CC", 0.30)
    c.cirrus_streak(634, 22, 168, 4.0, "#FCDCC2", 0.28)
    c.cumulus_bank(164, 58, 224, 28, "#A69AB6", "#DCA298", "#FDE4C4", a=0.46, seed=3)
    c.cumulus_bank(774, 54, 228, 28, "#9E90AC", "#D29A94", "#FCDEC0", a=0.44, seed=7)
    # V-formation migrating geese in autumn sky
    for gx, gy_b, gs in [(352, 54, 0.85), (368, 46, 0.72), (384, 58, 0.68), (586, 52, 0.80), (602, 44, 0.66)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}"
            f"Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}"
            f"Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}"
            f"Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z",
            fill="#483A44",
            a=0.54,
        )

    # 3 misty autumn-foliage Green Mountain ridge planes
    c.path("far_horizon", f"M0,{gy}Q142,102,312,138Q488,106,676,142Q836,104,964,132L964,{gy}Z", fill="#8884A2", a=0.72)
    c.path("far_horizon", f"M0,{gy}Q210,126,422,162Q656,120,964,158L964,{gy}Z", fill="#8E6C6E", a=0.80)
    # Interlocking quilted farmland & golden-wheat rolling hills!
    c.path("far_horizon", f"M0,{gy}Q260,154,548,186Q780,150,964,178L964,{gy}Z", fill="#C89B4C")
    c.path("far_horizon", f"M0,{gy}Q192,162,404,194L404,{gy}L0,{gy}Z", fill="#7E8E52", a=0.86)
    c.path("far_horizon", f"M420,{gy}Q620,168,840,196L840,{gy}L420,{gy}Z", fill="#D6AA56", a=0.86)
    # Subtle plowed golden furrow ribbons + distant undulating miniature autumn treeline!
    for fy in range(186, 224, 9):
        c.path("far_horizon", f"M436,{fy}Q610,{fy - 6},820,{fy + 4}L820,{fy + 2.2}Q610,{fy - 4},436,{fy + 2.0}Z", fill="#A67E36", a=0.30)
    # Dense distant New England foliage band hugging hillside ridge (breaks smooth hill lines!)
    for i in range(48):
        tx_f = 10 + i * 20.0 + ((i * 13) % 7)
        ty_f = 176 + ((i * 19) % 16) - (8 if 280 < tx_f < 680 else 0)
        fcol = ["#8A3228", "#C8682C", "#D9A436", "#566C3E", "#A6462E", "#745E34"][(i * 3) % 6]
        c.ellipse("far_horizon", tx_f, ty_f, 9.0 + (i % 3) * 3.0, 6.0 + (i % 2) * 2.5, fcol, a=0.82)
    # Subtle grazing sheep silhouettes resting naturally on left/right sunlit pastures
    for sx_d, sy_d in [(254, 200), (272, 204), (694, 198), (712, 202)]:
        c.rect("far_horizon", sx_d - 2.6, sy_d + 1.2, 1.0, 2.8, "#4A3C32")
        c.rect("far_horizon", sx_d + 1.6, sy_d + 1.2, 1.0, 2.8, "#4A3C32")
        c.ellipse("far_horizon", sx_d, sy_d, 4.4, 2.6, "#FAF4EC", a=0.92)
        c.ellipse("far_horizon", sx_d + 3.8, sy_d + 0.8, 1.7, 1.5, "#3E342E", a=0.90)

    # Classic slender Vermont slatted farm windmill silhouetted on distant ridge (x=344)!
    wx, wy = 344.0, 178.0
    c.beam("far_horizon", wx - 8, wy, wx - 1, wy - 56, 1.8, "#5A4840")
    c.beam("far_horizon", wx + 8, wy, wx + 1, wy - 56, 1.8, "#4A3A34")
    for ry in (-16, -32, -46):
        hw = 7.0 - abs(ry) * 0.1
        c.rect("far_horizon", wx - hw, wy + ry, hw * 2, 1.4, "#5A4840")
    c.ellipse("far_horizon", wx, wy - 58, 12, 12, "#8C7868", a=0.34)
    for bi in range(8):
        ang = (bi / 8.0) * math.tau + 0.2
        c.beam("far_horizon", wx, wy - 58, wx + math.cos(ang) * 12, wy - 58 + math.sin(ang) * 12, 1.6, "#FAF2E2")
    c.ellipse("far_horizon", wx, wy - 58, 2.5, 2.5, "#6E5A4C")


def _draw_stowe_church_and_farmstead(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR LANDMARK: ICONIC STOWE COMMUNITY CHURCH (x=478!) =====
    cx = 478.0
    # Soft white clapboard meetinghouse body w/ corner pilasters & granite foundation steps!
    c.rect("mid_landmark", cx - 34, gy - 58, 68, 58, grad=lin_grad(cx - 34, gy - 58, cx + 34, gy, "#FAF6F0", "#DCD4C8"))
    for cy_s in range(int(gy - 54), int(gy - 2), 6):
        c.rect("mid_landmark", cx - 34, cy_s, 68, 0.9, "#C6BEB2", a=0.34)
    c.rect("mid_landmark", cx - 34, gy - 58, 3.8, 58, "#EFE8DC")
    c.rect("mid_landmark", cx + 30.2, gy - 58, 3.8, 58, "#D4CCC0")
    c.rect("mid_landmark", cx - 18, gy - 4, 36, 4.0, "#9A948A", rx=0.6)
    c.rect("mid_landmark", cx - 22, gy - 2, 44, 2.5, "#7E7870", rx=0.4)
    # Steep slate gable roof + triangular pediment portico + flanking fluted Doric columns
    c.poly("mid_landmark", [(cx - 38, gy - 58), (cx, gy - 88), (cx + 38, gy - 58)], grad=lin_grad(cx - 38, gy - 88, cx + 38, gy - 58, "#4C5866", "#2B343E"))
    c.poly("mid_landmark", [(cx - 28, gy - 56), (cx, gy - 76), (cx + 28, gy - 56)], "#FAF6F0")
    for pcol_x in (cx - 14.5, cx + 11.5):
        c.rect("mid_landmark", pcol_x, gy - 54, 3.2, 50, "#F6F0E6")
        c.rect("mid_landmark", pcol_x - 0.8, gy - 55.5, 4.8, 2.2, "#DFD6C8")
    # Classic arched meetinghouse portal & flanking green-shuttered windows
    c.rect("mid_landmark", cx - 10, gy - 32, 20, 32, "#345446", rx=8.0)
    c.rect("lit_night", cx - 7, gy - 28, 14, 26, grad=rad_grad(cx, gy - 16, 14, "#FFF4C4", "#E69438", 0.94, 0.72), rx=5.5)
    for wx in (cx - 25, cx + 15):
        c.rect("mid_landmark", wx - 3, gy - 44, 3.0, 22, "#2F5446")
        c.rect("mid_landmark", wx + 10, gy - 44, 3.0, 22, "#2F5446")
        c.rect("mid_landmark", wx, gy - 44, 10, 22, "#46525E", rx=3.5)
        c.rect("lit_night", wx + 1, gy - 43, 8, 20, grad=rad_grad(wx + 5, gy - 33, 9, "#FFF6CC", "#E6963A", 0.96, 0.80), rx=3.0)
        c.rect("lit_night", wx + 4.5, gy - 43, 1.0, 20, "#3A3028", a=0.72)
    # Multi-tier tall white Stowe steeple + balustrade + clock dial + belfry louvers + spire!
    c.rect("mid_landmark", cx - 16, gy - 116, 32, 42, grad=lin_grad(cx - 16, gy - 116, cx + 16, gy - 74, "#FAF6F0", "#D4CCC0"))
    c.rect("mid_landmark", cx - 18, gy - 118, 36, 3.4, "#ECE4D8")
    for bl_x in range(int(cx - 15), int(cx + 16), 5):
        c.rect("mid_landmark", bl_x, gy - 122, 1.4, 4.5, "#FAF4EC")
    c.rect("mid_landmark", cx - 17, gy - 123, 34, 1.6, "#DFD6C8")
    # Illuminated steeple clock dial w/ crisp dark rim & hands
    c.ellipse("mid_landmark", cx, gy - 98, 7.2, 7.2, "#464E56")
    c.ellipse("mid_landmark", cx, gy - 98, 6.2, 6.2, "#FAF4EC")
    c.ellipse("lit_night", cx, gy - 98, 6.2, 6.2, grad=rad_grad(cx, gy - 98, 6.5, "#FFF8D4", "#F2B658", 0.98, 0.86))
    c.rect("mid_landmark", cx - 0.6, gy - 102.5, 1.2, 5.0, "#2C2424")
    c.rect("mid_landmark", cx - 0.6, gy - 98.6, 4.5, 1.2, "#2C2424")
    c.rect("lit_night", cx - 0.6, gy - 102.5, 1.2, 5.0, "#2C2424", a=0.92)
    c.rect("lit_night", cx - 0.6, gy - 98.6, 4.5, 1.2, "#2C2424", a=0.92)
    # Belfry open arch stage + slender pointed white steeple spire (y ≈ gy - 208 -> 24!)
    c.rect("mid_landmark", cx - 11, gy - 140, 22, 24, grad=lin_grad(cx - 11, gy - 140, cx + 11, gy - 116, "#FAF6F0", "#CEC6BA"))
    c.rect("mid_landmark", cx - 6, gy - 134, 12, 14, "#3A4450", rx=5.0)
    c.rect("lit_night", cx - 5, gy - 133, 10, 12, grad=rad_grad(cx, gy - 127, 7, "#FFE8A8", "#E68E36", 0.78, 0.45), rx=4.0)
    c.poly("mid_landmark", [(cx - 12, gy - 140), (cx, gy - 204), (cx + 12, gy - 140)], grad=lin_grad(cx - 10, gy - 204, cx + 10, gy - 140, "#FAF8F4", "#C8C0B4"))
    c.ellipse("mid_landmark", cx, gy - 205, 2.2, 2.2, "#DFB452")
    c.glow_halo(cx, gy - 126, 26, "#FFE6A4", "#E88E38", 0.46)

    # ===== LEFT: CLASSIC VERMONT RED GAMBREL BARN & STONE SILO (x=42..224!) =====
    bx, bw = 82.0, 134.0
    # Attached cylindrical stone silo w/ staggered river-stone courses, chute & ribbed domed cap
    c.rect("mid_architecture", 38, gy - 112, 46, 112, grad=lin_grad(38, gy - 112, 84, gy, "#A8A094", "#6E6860"))
    for r_i in range(12):
        by_s = gy - 106 + r_i * 8.6
        for k_i in range(3):
            c.rect("mid_architecture", 40 + ((r_i * 19 + k_i * 13) % 30), by_s, 9.5, 3.8, "#C2BAB0" if (r_i + k_i) % 2 == 0 else "#5E5852", a=0.38, rx=0.5)
    for sy_r in range(int(gy - 104), int(gy - 6), 14):
        c.rect("mid_architecture", 38, sy_r, 46, 1.3, "#504A44", a=0.52)
    c.rect("mid_architecture", 79, gy - 110, 6.0, 110, "#5E5852")  # silo unloading chute
    c.ellipse("mid_architecture", 61, gy - 112, 23, 18, grad=lin_grad(38, gy - 130, 84, gy - 94, "#D6DCE0", "#7E8890"))
    for rib_x in (-11, 0, 11):
        c.rect("mid_architecture", 61 + rib_x - 0.5, gy - 128 + abs(rib_x) * 0.4, 1.0, 17 - abs(rib_x) * 0.4, "#6A747C", a=0.45)
    c.rect("mid_architecture", 59, gy - 132, 4.0, 4.0, "#9CA6AE")
    # Barn weathered red vertical board-and-batten siding
    c.rect("mid_architecture", bx, gy - 72, bw, 72, grad=lin_grad(bx, gy - 72, bx + bw, gy, "#A83E34", "#722724"))
    for px_b in range(int(bx + 6), int(bx + bw - 2), 9):
        c.rect("mid_architecture", px_b, gy - 70, 3.8, 70, "#BE4C40" if (px_b // 9) % 2 == 0 else "#5E1F1E", a=0.32)
    # Iconic gambrel barn roof w/ slate shingle courses, peak hay hood & ventilated cupola!
    c.poly("mid_architecture", [(bx - 6, gy - 72), (bx + 20, gy - 108), (bx + bw * 0.5, gy - 122), (bx + bw - 20, gy - 108), (bx + bw + 6, gy - 72)], grad=lin_grad(bx, gy - 122, bx + bw, gy - 72, "#565E66", "#2E343A"))
    for sr in range(5):
        sy = gy - 114 + sr * 8.2
        shw = 24 + sr * 9.5
        c.rect("mid_architecture", bx + bw * 0.5 - shw, sy, shw * 2, 1.2, "#747E88" if sr % 2 == 0 else "#282E34", a=0.42)
    c.poly("mid_architecture", [(bx + bw * 0.5 - 10, gy - 120), (bx + bw * 0.5, gy - 128), (bx + bw * 0.5 + 10, gy - 120)], "#3E464E")
    c.rect("mid_architecture", bx + bw * 0.5 - 11, gy - 134, 22, 16, "#A83E34")
    c.rect("mid_architecture", bx + bw * 0.5 - 6, gy - 129, 12, 7, "#3E2C28")
    c.poly("mid_architecture", [(bx + bw * 0.5 - 14, gy - 134), (bx + bw * 0.5, gy - 146), (bx + bw * 0.5 + 14, gy - 134)], "#3E464E")
    # Classic white X-braced hayloft & main barn double doors!
    dx, dy, dw, dh = bx + 38, gy - 46, 58, 46
    c.rect("mid_architecture", dx, dy, dw, dh, "#8E3028")
    c.rect("mid_architecture", dx - 2, dy - 2, dw + 4, 3.0, "#FAF2E4")
    c.rect("mid_architecture", dx - 2, dy, 3.0, dh, "#FAF2E4")
    c.rect("mid_architecture", dx + dw - 1, dy, 3.0, dh, "#FAF2E4")
    c.rect("mid_architecture", dx + dw * 0.5 - 1.5, dy, 3.0, dh, "#FAF2E4")
    for half_x in (dx + 1, dx + dw * 0.5 + 1):
        c.beam("mid_architecture", half_x, dy + 2, half_x + 26, dy + dh - 2, 2.2, "#FAF2E4")
        c.beam("mid_architecture", half_x + 26, dy + 2, half_x, dy + dh - 2, 2.2, "#FAF2E4")
    # Hayloft glowing upper window w/ muntins + pumpkins & firewood stack beside barn!
    c.rect("mid_architecture", bx + bw * 0.5 - 14, gy - 98, 28, 18, "#FAF2E4", rx=1.0)
    c.rect("mid_architecture", bx + bw * 0.5 - 11, gy - 95, 22, 12, "#46362E")
    c.rect("lit_night", bx + bw * 0.5 - 11, gy - 95, 22, 12, grad=rad_grad(bx + bw * 0.5, gy - 89, 13, "#FFF2B8", "#E69034", 0.96, 0.78))
    c.rect("lit_night", bx + bw * 0.5 - 0.6, gy - 95, 1.2, 12, "#46362E", a=0.72)
    c.glow_halo(bx + bw * 0.5, dy - 5, 22, "#FFE4A2", "#E88636", 0.62)
    c.ellipse("lit_night", bx + bw * 0.5, dy - 5, 2.6, 3.0, "#FFF8D4", a=0.98)
    for px_o, py_o, pr_o in [(bx + 14, gy - 4, 4.8), (bx + 22, gy - 3, 3.6), (bx + 112, gy - 4, 4.6)]:
        c.ellipse("mid_architecture", px_o, py_o, pr_o, pr_o * 0.80, "#E07A2C")
        c.rect("mid_architecture", px_o - 0.6, py_o - pr_o * 0.95, 1.2, 2.2, "#4A6634")

    # ===== RIGHT: COZY VERMONT MAPLE SUGARHOUSE & CLAPBOARD FARMHOUSE (x=736..910!) =====
    fx, fw = 736.0, 174.0
    c.rect("mid_architecture", fx, gy - 68, fw, 68, grad=lin_grad(fx, gy - 68, fx + fw, gy, "#F4ECDF", "#CEC2B0"))
    for fy_s in range(int(gy - 64), int(gy - 2), 6):
        c.rect("mid_architecture", fx, fy_s, fw, 0.9, "#BEB2A0", a=0.34)
    c.poly("mid_architecture", [(fx - 8, gy - 68), (fx + fw * 0.5, gy - 110), (fx + fw + 8, gy - 68)], grad=lin_grad(fx - 8, gy - 110, fx + fw + 8, gy - 68, "#4E5860", "#2A3238"))
    # Two cozy gabled dormer windows w/ white rake trim & muntin crossbars!
    for dx_d in (fx + 44, fx + 104):
        c.rect("mid_architecture", dx_d, gy - 88, 22, 18, "#F2EAE0")
        c.poly("mid_architecture", [(dx_d - 4, gy - 88), (dx_d + 11, gy - 100), (dx_d + 26, gy - 88)], "#343E46")
        c.poly("mid_architecture", [(dx_d - 1, gy - 88), (dx_d + 11, gy - 96.5), (dx_d + 23, gy - 88)], "#F8F2E8")
        c.rect("mid_architecture", dx_d + 4, gy - 84, 14, 12, "#4A5864")
        c.rect("lit_night", dx_d + 4, gy - 84, 14, 12, grad=rad_grad(dx_d + 11, gy - 78, 9, "#FFF4C4", "#E69238", 0.96, 0.78))
        c.rect("mid_architecture", dx_d + 10.5, gy - 84, 1.0, 12, "#FAF4EC", a=0.72)
        c.rect("lit_night", dx_d + 10.5, gy - 84, 1.0, 12, "#3C2E28", a=0.78)
        c.rect("lit_night", dx_d + 4, gy - 78.5, 14, 0.9, "#3C2E28", a=0.72)
    # Stone chimney w/ curling hearth smoke wisps!
    c.rect("mid_architecture", fx + 122, gy - 116, 18, 28, "#8A827A")
    for sy_w, ox_w, sr_w, sa_w in [(gy - 124, 6, 8, 0.42), (gy - 134, 18, 12, 0.34), (gy - 146, 32, 16, 0.22)]:
        c.ellipse("mid_architecture", fx + 131 + ox_w, sy_w, sr_w, sr_w * 0.55, "#F6EEE6", a=sa_w)
    # Cozy front porch overhang + railing + paneled red front door + porch lantern + pumpkins!
    c.rect("mid_architecture", fx + 18, gy - 32, 138, 4.0, "#464E56")
    c.rect("mid_architecture", fx + 20, gy - 13, 52, 1.8, "#E8E0D4")
    c.rect("mid_architecture", fx + 102, gy - 13, 52, 1.8, "#E8E0D4")
    for rx_p in list(range(int(fx + 26), int(fx + 70), 8)) + list(range(int(fx + 106), int(fx + 150), 8)):
        c.rect("mid_architecture", rx_p, gy - 12, 1.4, 12, "#E8E0D4")
    # Classic red-ochre paneled front door w/ brass knob + stone steps
    c.rect("mid_architecture", fx + 76, gy - 28, 22, 28, "#9E3E32", rx=0.8)
    c.rect("mid_architecture", fx + 79, gy - 25, 16, 10, "#FAF2E4", a=0.72)
    c.rect("lit_night", fx + 80, gy - 24, 14, 8.5, grad=rad_grad(fx + 87, gy - 20, 8, "#FFF4C4", "#E69238", 0.92, 0.72))
    c.ellipse("mid_architecture", fx + 94, gy - 13, 1.4, 1.4, "#DFB452")
    c.rect("mid_architecture", fx + 72, gy - 3, 30, 3.0, "#9A948A")
    # Hanging warm porch lantern
    c.glow_halo(fx + 87, gy - 27, 16, "#FFE6A4", "#E88E38", 0.56)
    c.ellipse("lit_night", fx + 87, gy - 27, 2.2, 2.6, "#FFF8D8", a=0.98)
    # Harvest pumpkins along porch edge
    for px_o, pr_o in [(fx + 26, 4.4), (fx + 35, 3.5), (fx + 144, 4.8)]:
        c.ellipse("mid_architecture", px_o, gy - pr_o * 0.8, pr_o, pr_o * 0.8, "#E07A2C")
    for px_p in (fx + 22, fx + 72, fx + 100, fx + 152):
        c.rect("mid_architecture", px_p, gy - 28, 3.0, 28, "#FAF4EC")
    for wx in (fx + 32, fx + 82, fx + 124):
        c.rect("mid_architecture", wx - 3, gy - 54, 3.0, 18, "#325846")
        c.rect("mid_architecture", wx + 22, gy - 54, 3.0, 18, "#325846")
        c.rect("mid_architecture", wx, gy - 54, 22, 18, "#46525C", rx=0.8)
        c.rect("lit_night", wx + 1, gy - 53, 20, 16, grad=rad_grad(wx + 11, gy - 45, 13, "#FFF4C4", "#E69238", 0.96, 0.80))
        c.rect("mid_architecture", wx + 10.5, gy - 53, 1.0, 16, "#FAF4EC", a=0.72)
        c.rect("lit_night", wx + 10.5, gy - 53, 1.0, 16, "#3C2E28", a=0.78)
        c.rect("lit_night", wx + 1, gy - 45.5, 20, 0.9, "#3C2E28", a=0.72)


def _draw_lane_fences_and_autumn_maples(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Lush autumn meadow grass base
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#9CA658", "#5E6E36"))
    # Grounding contact shadow bands under barn & farmhouse
    c.rect("ground_surface", 36, gy, 184, 7.0, grad=lin_grad(36, gy, 36, gy + 7.0, "#34281E", "#483828", 0.30, 0.0))
    c.rect("ground_surface", 734, gy, 178, 7.0, grad=lin_grad(734, gy, 734, gy + 7.0, "#34281E", "#483828", 0.30, 0.0))

    # Winding warm country dirt track w/ lush wildflower grass median (ZERO uniform brick grid!)
    c.path("ground_surface", f"M0,{gy + 16}Q260,{gy + 10},510,{gy + 18}Q760,{gy + 24},960,{gy + 14}L960,{gy + 66}Q760,{gy + 76},510,{gy + 68}Q260,{gy + 60},0,{gy + 66}Z", grad=lin_grad(0, gy + 14, 0, gy + 70, "#C99F6E", "#8A623E"))
    # Lush central grassy wildflower median splitting wagon tire tracks!
    c.path("ground_surface", f"M0,{gy + 36}Q260,{gy + 30},510,{gy + 38}Q760,{gy + 44},960,{gy + 34}L960,{gy + 46}Q760,{gy + 56},510,{gy + 50}Q260,{gy + 42},0,{gy + 48}Z", fill="#7D8C48", a=0.82)
    # Wildflower gold/white speckles along the median
    for i in range(28):
        fx_w = (i * 41 + 17) % 940 + 10
        fy_w = gy + 38 + ((i * 13) % 10)
        c.ellipse("ground_surface", fx_w, fy_w, 1.8, 1.4, "#F8E8A2" if i % 2 == 0 else "#FAF6EC", a=0.82)

    # Classic rustic wooden split-rail farm fence w/ weathered stone wall posts
    for side_x0, side_x1 in [(226, 396), (558, 728)]:
        posts = list(range(side_x0, side_x1, 34))
        for ry in (gy - 16, gy - 8):
            c.rect("near_street", side_x0, ry, posts[-1] - side_x0, 2.4, "#8A6B4E")
        for px in posts:
            c.rect("near_street", px - 2.2, gy - 22, 4.4, 24, "#684F3A", rx=0.6)
        c.rect("ground_surface", side_x0 - 4, gy - 4, 10, 10, "#8A8276", rx=2.0)
        c.rect("ground_surface", posts[-1] - 4, gy - 4, 10, 10, "#7C766C", rx=2.0)

    # Golden cylindrical rolled hay bales resting naturally in pasture corners!
    _rolled_hay_bale(c, 256, gy + 10, 0.92)
    _rolled_hay_bale(c, 286, gy + 14, 0.80)
    _rolled_hay_bale(c, 668, gy + 12, 0.90)

    # Sculpted botanical Bezier Vermont autumn sugar maples & white-bark paper birches!
    _autumn_tree(c, 22, gy + 2, 128, 36, 32, ("#6E2422", "#A83A2E", "#D65A38", "#F4944E"), 2)
    _autumn_tree(c, 294, gy + 2, 118, 34, 30, ("#7C441A", "#C46E26", "#E89A34", "#FCD264"), 5)
    _autumn_tree(c, 376, gy + 2, 106, 22, 26, ("#8C621E", "#C89828", "#EAC042", "#FDE078"), 9, birch=True)
    _autumn_tree(c, 580, gy + 2, 112, 24, 28, ("#7A2622", "#B83C30", "#DE643A", "#F69E54"), 4, birch=True)
    _autumn_tree(c, 646, gy + 2, 122, 36, 30, ("#6E2422", "#A8382E", "#D65838", "#F4924A"), 8)
    _autumn_tree(c, 942, gy + 2, 132, 34, 32, ("#7C441A", "#C46E26", "#E89A34", "#FCD264"), 11)

    # Classic New England mossy dry-stone wall corner segments & meadow grass tufts!
    for wx_s in (218, 396, 550, 720):
        for si in range(3):
            c.ellipse("ground_surface", wx_s + si * 7.5, gy - 2, 5.2, 3.6, "#8E877C" if si % 2 == 0 else "#756F66")
            c.ellipse("ground_surface", wx_s + si * 7.5 + 2, gy - 6.2, 4.2, 2.8, "#9E978C")
    for gx_t, gy_t in [(240, gy + 12), (274, gy + 14), (308, gy + 11), (652, gy + 14), (684, gy + 12)]:
        for ang_t in (-4, 0, 4):
            c.poly("ground_surface", [(gx_t, gy_t), (gx_t + ang_t, gy_t - 7.5), (gx_t + ang_t * 0.4 + 1.5, gy_t)], "#5E7238")
    # Stacked split birch firewood rack beside barn & classic red Vermont roadside mailbox!
    for f_r in range(3):
        for f_c in range(4):
            c.ellipse("mid_architecture", 221.0 + f_c * 3.8, gy - 2.2 - f_r * 3.2, 2.0, 1.7, "#D8BEA0" if (f_r + f_c) % 2 == 0 else "#C4A480")
    c.rect("near_street", 718, gy - 24, 2.2, 26, "#6E523C")
    c.rect("near_street", 715, gy - 30, 10.5, 6.8, "#C23B32", rx=2.2)
    c.rect("near_street", 722.5, gy - 32.5, 1.2, 4.0, "#FAF2E4")
    # Classic tin maple-sap buckets strapped to both autumn maples flanking the road!
    for mbx in (297, 643):
        c.rect("near_street", mbx, gy - 28, 5.2, 6.4, "#C8D0D6", rx=0.6)
        c.rect("near_street", mbx - 0.5, gy - 29, 6.2, 1.4, "#8E9AA2")
    # Natural wind-scattered fallen crimson & gold maple leaves (coprime prime stride — zero lines!)
    for i in range(48):
        lx_l = (i * 173 + 29) % 936 + 12
        ly_l = gy + 9 + ((i * 47 + 11) % 68)
        c.ellipse("ground_surface", lx_l, ly_l, 2.5, 1.3, ["#C84232", "#E68A32", "#F2BE46", "#A63228"][i % 4], a=0.78)
    # Soft warm Blue-Hour glow pools kissing church/barn/farmhouse steps gently
    for lx_g in (148, 478, 822):
        c.ellipse("lit_night", lx_g, gy + 10, 56, 10, grad=rad_grad(lx_g, gy + 10, 56, "#FFDC94", "#E88E38", 0.22, 0.0))


def build_stowe() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/vermont/stowe",
        name="Stowe",
        subtitle="Vermont Green Mountains · Stowe Church, Red Gambrel Barn, Windmill, Hay Bales & Autumn Maples",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_green_mountains(c)
    _draw_stowe_church_and_farmstead(c)
    _draw_lane_fences_and_autumn_maples(c)
    return c.to_scene_dict()
