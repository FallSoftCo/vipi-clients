"""#012 Montreal · Mile End, Canada — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Rue St-Viateur indie creative village matching #001-#011 v6.2:
  - Warm rosy-amber sunset w/ double light shafts, 4-bank cumulus clouds, wispy cirrus,
    soaring swallows & evening Quebec stars
  - Misty Mount Royal shoulder w/ multi-lobe autumn canopy & mist veil, iconic terracotta
    Eglise Saint-Michel Byzantine dome & bell tower + Van Horne brick industrial loft w/
    hooped cedar water tower & factory muntin windows
  - Hero 24h Wood-Fired Bagel Shop (staggered brick courses, steaming oven chimney, vertical
    BAGEL sign, hanging bagel emblem, glowing wood-fired oven arch & stacked sesame bagels)
  - Vibrant painted Mile End triplexes (sage, mustard, coral, slate-blue, ochre, terracotta)
    w/ arched parapets, ruelle verte climbing ivy, wrought-iron balconies w/ geraniums,
    indie French-English bookshop & vinyl record store (stacked spines, LP sign & book cart)
  - Crisscrossed hydro/alley string-lights w/ indie festival pennants, 6 exterior spiral
    staircases, terrace umbrella & bistro tables, chalkboard A-frame, ring-and-post bike
    racks w/ vintage cruiser bikes & botanical autumn sugar maples
  - Weathered concrete sidewalk w/ expansion joints & tree grates, green painted bike lane
    w/ chevrons, asphalt grain, hash-scattered fallen maple leaves & wet evening reflections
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
    c.rect(layer, sx - 1.4, top_y, 2.8, bot_y - top_y, "#222026")
    c.rect(layer, sx - 3.6, bot_y - 2.8, 7.2, 2.8, "#38343E", rx=0.5)
    steps = 11
    pts = []
    for i in range(steps):
        t = i / (steps - 1)
        sy = top_y + 4 + t * (bot_y - top_y - 6)
        swing = math.sin(t * math.pi * 1.45) * 9.5
        c.rect(layer, min(sx, sx + swing), sy, abs(swing) + 4.2, 2.1, "#32303A", rx=0.5)
        c.rect(layer, sx + swing + (3.0 if swing >= 0 else -1.0), sy - 8.2, 1.0, 8.6, "#2A2830")
        pts.append((sx + swing, sy - 8.0))
    c.path(layer, "M" + "L".join(f"{_r(x)},{_r(y)}" for x, y in pts) + "L" + "L".join(f"{_r(x)},{_r(y + 1.8)}" for x, y in reversed(pts)) + "Z", fill="#26242C")


def _autumn_tree(c: PlaceSceneCanvas, bx: float, by: float, h: float, rx: float, col_set: tuple[str, str, str, str], seed: int) -> None:
    deep, mid, hi, rim = col_set
    c.ellipse("ground_surface", bx + 5, by + 2, rx * 0.85, 5.2, "#28222C", a=0.22)
    c.rect("near_street", bx - 2.4, by - h * 0.62, 4.8, h * 0.64, grad=lin_grad(bx - 2.4, by, bx + 2.4, by, "#5A4236", "#362720"))
    cy = by - h * 0.66
    c.beam("near_street", bx, cy + 7, bx - rx * 0.42, cy - 8, 2.2, "#4A362C")
    c.beam("near_street", bx, cy + 5, bx + rx * 0.40, cy - 6, 2.0, "#382820")
    for ox, oy, sx_c, sy_c, col in [
        (0, 6, rx * 1.82, rx * 1.15, deep), (-rx * 0.28, -2, rx * 1.42, rx * 0.96, mid),
        (rx * 0.28, 0, rx * 1.24, rx * 0.86, mix(deep, mid, 0.52)),
        (-rx * 0.14, -12, rx * 1.06, rx * 0.72, hi), (-rx * 0.28, -16, rx * 0.68, rx * 0.46, rim),
    ]:
        pts = [(bx + ox + math.cos((i / 7.0) * math.tau) * sx_c * 0.5 * (0.86 + 0.16 * math.sin(i * 2.1 + seed)), cy + oy + math.sin((i / 7.0) * math.tau) * sy_c * 0.5 * (0.84 + 0.16 * math.cos(i * 1.9 + seed))) for i in range(7)]
        parts = [f"M{_r(pts[0][0])},{_r(pts[0][1])}"]
        for i in range(7):
            p0, p1 = pts[i], pts[(i + 1) % 7]
            mx, my = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5
            dist = max(1.0, math.hypot(mx - (bx + ox), my - (cy + oy)))
            parts.append(f"Q{_r(mx + (mx - bx - ox) / dist * 5.6)},{_r(my + (my - cy - oy) / dist * 5.6)},{_r(p1[0])},{_r(p1[1])}")
        c.path("near_street", "".join(parts) + "Z", fill=col)
    for i in range(8):
        c.ellipse("near_street", bx - rx * 0.6 + _pseudo(i + seed * 7, 2.3) * rx * 1.2, cy - rx * 0.5 + _pseudo(i + seed * 5, 5.1) * rx * 0.85, 2.0, 1.2, rim, a=0.84)


def _draw_sky_and_landmarks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#F6A888", "#FEE6BE", 0.0, 0.56))
    c.poly("sky_haze", [(250, 0), (410, 0), (492, 188), (312, 188)], grad=lin_grad(330, 0, 402, 188, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(500, 0), (620, 0), (682, 188), (566, 188)], grad=lin_grad(560, 0, 624, 188, "#FFD8B8", "#FFD8B8", 0.10, 0.0))
    for cx, cy, cw, ch, col, al in [(174, 24, 182, 4.2, "#FFE6D0", 0.30), (404, 40, 132, 3.2, "#FFF2DE", 0.24), (636, 22, 172, 4.0, "#FCDED0", 0.28), (824, 34, 134, 3.4, "#FCD8C6", 0.24)]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(166, 58, 222, 28, "#A294B6", "#D69EA6", "#FDE4C8", a=0.46, seed=6)
    c.cumulus_bank(776, 54, 226, 28, "#9A8CAE", "#CE98A2", "#FCDEC4", a=0.44, seed=2)
    c.cumulus_bank(396, 70, 144, 18, "#ACA0BE", "#E2B2B0", "#FFE9CE", a=0.26, seed=11)
    for gx, gy_b, gs in [(336, 54, 0.85), (360, 44, 0.72), (598, 50, 0.80), (470, 40, 0.58)]:
        c.path("sky_haze", f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z", fill="#483A4E", a=0.52)
    for st_x, st_y in [(106, 18), (268, 14), (432, 22), (592, 16), (748, 24), (882, 14), (352, 30), (522, 10), (674, 28), (192, 34), (482, 20), (818, 22)]:
        c.ellipse("lit_night", st_x, st_y, 1.2, 1.2, "#FFF8E4", a=0.72)

    # Misty Mount Royal shoulder dusted w/ multi-lobe autumn foliage!
    c.path("far_horizon", f"M0,{gy}Q280,124,520,148Q780,120,964,152L964,{gy}Z", fill="#6C7284", a=0.58)
    for i in range(36):
        fx = 290.0 + _pseudo(i, 2.1) * 390.0
        fy = 136.0 + _pseudo(i, 5.7) * 26.0
        fc = ["#486650", "#8E4638", "#C27E38", "#3B5648"][i % 4]
        c.ellipse("far_horizon", fx, fy, 8.2, 4.6, fc, a=0.74)
    c.rect("far_horizon", 0, 146, PLACE_VB_W, 20, grad=lin_grad(0, 146, 0, 166, "#FFE6C4", "#FFE6C4", 0.0, 0.22))

    # ===== Eglise Saint-Michel-et-Saint-Antoine Byzantine Dome & Minaret Bell Tower (x=316..378)! =====
    dx_c, dy_c = 342.0, gy - 82.0
    c.rect("mid_landmark", dx_c - 22, dy_c, 44, 52, grad=lin_grad(dx_c - 22, dy_c, dx_c + 22, gy - 30, "#BC6650", "#7E3E34"))
    c.ellipse("mid_landmark", dx_c, dy_c, 22, 19, grad=lin_grad(dx_c - 22, dy_c - 19, dx_c + 22, dy_c, "#C47258", "#7C3E34"))
    for rib_x in (-11, 0, 11):
        c.rect("mid_landmark", dx_c + rib_x - 0.5, dy_c - 17 + abs(rib_x) * 0.35, 1.0, 17 - abs(rib_x) * 0.35, "#8E4A3C", a=0.58)
    c.rect("mid_landmark", dx_c - 0.8, dy_c - 26, 1.6, 8.0, "#DFB452")
    c.rect("mid_landmark", dx_c - 3.0, dy_c - 23.2, 6.0, 1.3, "#DFB452")
    for rx_m in (-13, -3, 7):
        c.arch_win("mid_landmark", dx_c + rx_m, dy_c + 6, 5.8, 12, "#3A4452")
        c.arch_win("lit_night", dx_c + rx_m + 0.5, dy_c + 6.5, 4.8, 10.6, "#EE9C36", a=0.90)
    # Slender Polish-Byzantine minaret-like bell tower beside dome
    c.rect("mid_landmark", 312, gy - 118, 12, 82, grad=lin_grad(312, gy - 118, 324, gy - 36, "#C67258", "#804236"))
    c.rect("mid_landmark", 310, gy - 118, 16, 2.8, "#E2B492")
    c.arch_win("mid_landmark", 315, gy - 111, 6, 11, "#3A4452")
    c.arch_win("lit_night", 315.6, gy - 110.2, 4.8, 9.5, "#F2AE44", a=0.88)
    c.poly("mid_landmark", [(311, gy - 118), (318, gy - 140), (325, gy - 118)], "#5C8E8A")
    c.rect("mid_landmark", 317.4, gy - 146, 1.2, 6.5, "#DFB452")

    # ===== VAN HORNE BRICK LOFT & HOOPED CEDAR WATER TOWER (x=548..662)! =====
    vx, vw, vh = 548.0, 114.0, 92.0
    c.rect("mid_landmark", vx, gy - vh, vw, vh, grad=lin_grad(vx, gy - vh, vx + vw, gy, "#A8624E", "#6E3A32"))
    c.cornice_dentils("mid_landmark", vx - 2, gy - vh - 4, vw + 4, 6.5, "#4E2E26", "#8C5242", "#2C1814")
    for r_v in range(9):
        for k_v in range(4):
            c.rect("mid_landmark", vx + 5 + _pseudo(r_v * 19 + k_v, 1.4) * 92.0, gy - vh + 10 + r_v * 9.0, 10.5, 3.0, "#C47862" if (r_v + k_v) % 2 == 0 else "#5A2E26", a=0.30)
    for wy in (gy - 78, gy - 54, gy - 30):
        for wx in range(int(vx + 10), int(vx + vw - 14), 22):
            c.rect("mid_landmark", wx, wy, 13, 15, "#3A4452", rx=0.6)
            c.rect("lit_night", wx + 1, wy + 1, 11, 13, grad=rad_grad(wx + 6.5, wy + 7.5, 8, "#FFEEC0", "#E68E34", 0.88, 0.62))
            c.rect("mid_landmark", wx + 6.0, wy, 1.0, 15, "#2B3440", a=0.72)
            c.rect("mid_landmark", wx, wy + 7.0, 13, 1.0, "#2B3440", a=0.72)
    wtx, wty = vx + 78, gy - vh
    c.beam("mid_landmark", wtx - 10, wty, wtx - 7, wty - 20, 1.6, "#343238")
    c.beam("mid_landmark", wtx + 10, wty, wtx + 7, wty - 20, 1.6, "#343238")
    c.beam("mid_landmark", wtx - 9, wty - 3, wtx + 8, wty - 17, 1.0, "#343238")
    c.beam("mid_landmark", wtx + 9, wty - 3, wtx - 8, wty - 17, 1.0, "#343238")
    c.rect("mid_landmark", wtx - 12, wty - 44, 24, 24, grad=lin_grad(wtx - 12, wty - 44, wtx + 12, wty - 20, "#C49062", "#6A462E"))
    for hy_b in (wty - 39, wty - 34, wty - 29, wty - 24):
        c.rect("mid_landmark", wtx - 12, hy_b, 24, 1.2, "#342E30", a=0.76)
    c.poly("mid_landmark", [(wtx - 14, wty - 44), (wtx, wty - 58), (wtx + 14, wty - 44)], grad=lin_grad(wtx - 14, wty - 58, wtx + 14, wty - 44, "#767272", "#423E40"))
    c.ellipse("lit_night", wtx, wty - 60, 1.2, 1.2, "#FF7868", a=0.92)


def _draw_bagel_shop_and_triplexes(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR CENTERPIECE: 24H WOOD-FIRED BAGEL SHOP (x=392..544!) =====
    bx, bw, bh = 392.0, 152.0, 92.0
    c.rect("mid_architecture", bx + 114, gy - bh - 34, 16, 38, "#9E503E")
    c.rect("mid_architecture", bx + 112, gy - bh - 37, 20, 3.6, "#6E3228")
    for sy_w, ox_w, sr_w, sa_w in [(gy - bh - 44, 6, 8.5, 0.42), (gy - bh - 55, 18, 12.5, 0.32), (gy - bh - 68, 32, 16, 0.22)]:
        c.ellipse("mid_architecture", bx + 122 + ox_w, sy_w, sr_w, sr_w * 0.56, "#F6EFE6", a=sa_w)
    c.rect("mid_architecture", bx, gy - bh, bw, bh, grad=lin_grad(bx, gy - bh, bx + bw, gy, "#C66E54", "#884236"))
    for r_i in range(9):
        for k_i in range(5):
            c.rect("mid_architecture", bx + 5 + _pseudo(r_i * 31 + k_i, 2.7) * 130.0, gy - bh + 12 + r_i * 8.6, 11.5, 3.2, "#DA8266" if (r_i + k_i) % 2 == 0 else "#6E342A", a=0.34, rx=0.4)
    c.cornice_dentils("mid_architecture", bx - 2, gy - bh - 3, bw + 4, 8.0, "#2E4C46", "#58867A", "#1E322E")
    # Vintage enamel signboard + vertical BAGEL blade sign + hanging circular sesame bagel!
    c.rect("mid_architecture", bx + 20, gy - 54, bw - 40, 12, "#FAF2DE", rx=1.4)
    c.rect("mid_architecture", bx + 22, gy - 52, bw - 44, 8.0, "#B84236", rx=1.0)
    for si in (-30, -15, 0, 15, 30):
        c.ellipse("mid_architecture", bx + bw * 0.5 + si, gy - 48, 2.4, 2.4, "#FAF2DE", a=0.86)
        c.ellipse("mid_architecture", bx + bw * 0.5 + si, gy - 48, 0.9, 0.9, "#B84236")
    c.rect("mid_architecture", bx - 18, gy - 68, 18, 2.0, "#2A2428")
    c.ellipse("mid_architecture", bx - 14, gy - 58, 8.5, 8.5, "#DF9E46")
    c.ellipse("mid_architecture", bx - 14, gy - 58, 3.4, 3.4, "#F6A888")
    # Glowing vertical vintage enamel blade sign on right edge of Bagel Shop
    c.rect("mid_architecture", bx + bw, gy - 82, 11.0, 34.0, "#B84236", rx=1.6)
    c.rect("lit_night", bx + bw + 1.2, gy - 80, 8.6, 30.0, "#FFE2A2", a=0.72, rx=1.0)
    for bi_s in range(5):
        c.rect("mid_architecture", bx + bw + 3.0, gy - 77 + bi_s * 5.6, 5.0, 3.0, "#FAF4EC", a=0.88)
    # Glowing brick wood-fired oven arch + stacked golden sesame bagels!
    c.scalloped_awning("mid_architecture", bx + 10, gy - 41, bw - 20, 8.0, 8, "#C84E3E", "#FAF4E8")
    c.rect("mid_architecture", bx + 18, gy - 33, 76, 26, "#3C2822")
    c.rect("lit_night", bx + 20, gy - 31, 72, 22, grad=rad_grad(bx + 56, gy - 20, 42, "#FFF4C4", "#E6822E", 0.96, 0.78))
    c.rect("lit_night", bx + 44, gy - 26, 24, 16, "#A64228", rx=10.0, a=0.42)
    for bg_i in range(5):
        bgx = bx + 28 + bg_i * 13
        c.ellipse("mid_architecture", bgx, gy - 14, 4.6, 4.6, "#E2A248")
        c.ellipse("mid_architecture", bgx, gy - 14, 1.8, 1.8, "#3C2822")
        c.ellipse("lit_night", bgx, gy - 14, 4.5, 4.5, "#B46A22", a=0.88)
        c.ellipse("lit_night", bgx, gy - 14, 1.8, 1.8, "#3E1E14", a=0.92)
    c.rect("mid_architecture", bx + 108, gy - 33, 24, 33, "#2E4C46", rx=1.4)
    c.rect("lit_night", bx + 111, gy - 29, 18, 18, grad=rad_grad(bx + 120, gy - 20, 14, "#FFF4C4", "#E69238", 0.94, 0.76))
    c.ellipse("mid_architecture", bx + 137, gy - 30, 2.2, 2.6, "#FFF4CE")
    c.glow_halo(bx + 137, gy - 30, 10, "#FFE6A4", "#E88E38", 0.56)
    for wx in (bx + 22, bx + 66, bx + 108):
        c.rect("mid_architecture", wx - 2, gy - 83, 26, 3.2, "#EAE2D4")
        c.rect("mid_architecture", wx, gy - 80, 22, 20, "#424A56", rx=0.8)
        c.rect("lit_night", wx + 1, gy - 79, 20, 18, grad=rad_grad(wx + 11, gy - 70, 13, "#FFF4C4", "#E69238", 0.96, 0.78))
        c.rect("lit_night", wx + 10.4, gy - 79, 1.2, 18, "#382822", a=0.76)

    # ===== Vibrant Mile End Painted Triplexes + Ruelle Verte Climbing Ivy + Indie Book/Vinyl Shops =====
    houses = [
        (-4, 102, 126, "#6C8E7A", "#C84E42"), (96, 104, 138, "#DFB462", "#3B5E86"),
        (198, 106, 118, "#CE7A6E", "#2F584A"), (666, 102, 122, "#7C96AE", "#C85A42"),
        (766, 102, 136, "#DFBA76", "#3E6254"), (866, 100, 120, "#C86E5C", "#385A7C"),
    ]
    for idx, (hx, hw, hh, wall, accent) in enumerate(houses):
        hy = gy - hh
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, wall, mix(wall, "#382A36", 0.30)))
        for r_c in range(10):
            c.rect("mid_architecture", hx, hy + 12 + r_c * 10.5, hw, 0.9, mix(wall, "#282028", 0.22), a=0.22)
            for k_c in range(3):
                c.rect("mid_architecture", hx + 6 + _pseudo(idx * 37 + r_c * 11 + k_c, 3.7) * max(8.0, hw - 20.0), hy + 14 + r_c * 10.5, 11.0, 3.0, mix(wall, "#FFF4E0", 0.16) if (r_c + k_c) % 2 == 0 else mix(wall, "#382828", 0.14), a=0.26, rx=0.4)
        c.cornice_dentils("mid_architecture", hx - 1, hy - 2, hw + 2, 7.2, accent, mix(accent, "#FAF4EC", 0.36), "#221E24")
        c.path("mid_architecture", f"M{_r(hx + hw * 0.25)},{_r(hy - 2)}Q{_r(hx + hw * 0.5)},{_r(hy - 18)},{_r(hx + hw * 0.75)},{_r(hy - 2)}Z", fill=accent)
        # Connected ruelle verte climbing ivy vine draping house seams organically!
        if idx in (1, 3, 4):
            ix_v = hx + (7 if idx != 3 else hw - 9)
            c.cable_quad("mid_architecture", ix_v, gy - 4, ix_v + 4.0, (gy + hy) * 0.5, ix_v - 2.0, hy + 16, 1.8, "#2C4E30", steps=10)
            for iv_i in range(11):
                iy_v = hy + 18 + iv_i * ((gy - hy - 26) / 10.0)
                ox_v = math.sin(iv_i * 1.1) * 3.8
                c.ellipse("mid_architecture", ix_v + ox_v, iy_v, 3.6 + (iv_i % 2) * 1.1, 2.3, "#38683C" if iv_i % 2 == 0 else "#548A50", a=0.88)
        for wy in (hy + 22, hy + 56):
            for wx in (hx + 16, hx + hw - 36):
                c.rect("mid_architecture", wx - 2, wy - 3, 24, 3.2, "#EAE2D4")
                c.rect("mid_architecture", wx, wy, 20, 24, "#424A56", rx=0.6)
                c.poly("mid_architecture", [(wx + 2, wy + 22), (wx + 12, wy + 2), (wx + 15, wy + 2), (wx + 5, wy + 22)], "#C4E2F0", a=0.20)
                c.rect("lit_night", wx + 1, wy + 1, 18, 22, grad=rad_grad(wx + 10, wy + 12, 14, "#FFF4C4", "#E69238", 0.96, 0.78))
                c.rect("lit_night", wx + 9.6, wy + 1, 0.8, 5.2, "#342824", a=0.72)
                c.ellipse("lit_night", wx + 10, wy + 7.0, 1.8, 1.2, "#FFFCE4", a=0.96)
                c.rect("mid_architecture", wx + 9.4, wy, 1.2, 24, "#FAF4EC", a=0.72)
                c.rect("lit_night", wx + 9.4, wy, 1.2, 24, "#342824", a=0.76)
                c.rect("lit_night", wx + 1, wy + 11.5, 18, 1.0, "#342824", a=0.70)
        c.rect("mid_architecture", hx + 16, hy + 46, hw - 32, 2.2, "#24222A")
        c.rect("mid_architecture", hx + 16, hy + 38, hw - 32, 1.4, "#24222A")
        for bi in range(int(hx + 20), int(hx + hw - 18), 6):
            c.rect("mid_architecture", bi, hy + 38, 1.0, 9.0, "#24222A")
        c.scalloped_awning("mid_architecture", hx + 12, gy - 40, hw - 24, 7.2, 6, accent, "#FAF4E8")
        dcx = hx + hw * 0.5
        c.rect("mid_architecture", dcx - 11, gy - 32, 22, 32, mix(accent, "#1E1A1E", 0.28), rx=2.0)
        c.rect("lit_night", dcx - 8, gy - 28, 16, 18, grad=rad_grad(dcx, gy - 19, 12, "#FFF4C4", "#E69238", 0.92, 0.72))
        # Indie book spines & vinyl sleeves inside storefront windows!
        if idx in (2, 3):
            for bk_i, bk_col in enumerate(["#E85C48", "#3B6E8C", "#F2BE46", "#5E8E64"]):
                c.rect("mid_architecture", dcx - 6.5 + bk_i * 3.4, gy - 17, 2.6, 6.2, bk_col, a=0.88)
        if idx == 2:  # Unobstructed hanging LP vinyl record sign on coral vinyl/bookshop facade!
            c.rect("mid_architecture", hx + 18, gy - 54, 1.8, 7.0, "#28242A")
            c.ellipse("mid_architecture", hx + 18.9, gy - 45.5, 7.0, 7.0, "#242228")
            c.ellipse("mid_architecture", hx + 18.9, gy - 45.5, 2.6, 2.6, "#E86C4A")
            c.ellipse("mid_architecture", hx + 18.9, gy - 45.5, 0.9, 0.9, "#FAF4EC")
        _spiral_stair(c, "near_street", dcx + (20 if idx % 2 == 0 else -20), hy + 46, gy)

    # Hand-painted Mile End crescent-moon & hills mural (clear of BAGEL vertical blade sign!)
    mx_m, my_m = 588.0, gy - 52.0
    c.rect("mid_architecture", mx_m - 14, my_m - 16, 28, 32, "#3B5E86", rx=1.4)
    c.ellipse("mid_architecture", mx_m, my_m - 2, 7.8, 7.8, "#F2BE46")
    c.ellipse("mid_architecture", mx_m + 3.2, my_m - 3.6, 6.8, 6.8, "#3B5E86")
    c.poly("mid_architecture", [(mx_m - 14, my_m + 16), (mx_m - 4, my_m + 5), (mx_m + 6, my_m + 11), (mx_m + 14, my_m + 4), (mx_m + 14, my_m + 16)], "#E86C52")


def _draw_sidewalk_terrace_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Weathered warm sidewalk slabs + stone flecks + green painted bike lane!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 30, grad=lin_grad(0, gy, 0, gy + 30, "#D2C8BA", "#9C9286"))
    for fx_s in range(0, 960, 56):
        c.rect("ground_surface", fx_s, gy, 1.2, 30, "#70665E", a=0.34)
    for i in range(60):
        c.ellipse("ground_surface", 8 + _pseudo(i, 6.1) * 944.0, gy + 3 + _pseudo(i, 8.7) * 24.0, 2.2, 1.0, "#EFE6DA" if i % 2 == 0 else "#7E766C", a=0.28)
    c.rect("ground_surface", 0, gy + 29, PLACE_VB_W, 3.8, "#605A54")
    for cj_x in range(0, 960, 42):
        c.rect("ground_surface", cj_x, gy + 29, 1.2, 3.8, "#3E3834", a=0.52)
    c.rect("ground_surface", 0, gy + 32.8, PLACE_VB_W, 13.0, "#46765C", a=0.84)
    c.rect("ground_surface", 0, gy + 45.8, PLACE_VB_W, 1.6, "#FAF4EC", a=0.70)
    for ax_c in (148, 480, 812):
        c.poly("ground_surface", [(ax_c, gy + 36.2), (ax_c + 10, gy + 39.2), (ax_c, gy + 42.2), (ax_c + 3, gy + 39.2)], "#FAF4EC", a=0.76)
        c.ellipse("ground_surface", ax_c - 18, gy + 39.5, 2.8, 2.8, "#FAF4EC", a=0.68)
        c.ellipse("ground_surface", ax_c - 18, gy + 39.5, 1.6, 1.6, "#46765C", a=0.90)
        c.ellipse("ground_surface", ax_c - 9, gy + 39.5, 2.8, 2.8, "#FAF4EC", a=0.68)
        c.ellipse("ground_surface", ax_c - 9, gy + 39.5, 1.6, 1.6, "#46765C", a=0.90)
        c.beam("ground_surface", ax_c - 18, gy + 39.5, ax_c - 11, gy + 36.2, 1.1, "#FAF4EC", a=0.68)
    c.rect("ground_surface", 0, gy + 47.4, PLACE_VB_W, gh - 47.4, grad=lin_grad(0, gy + 47.4, 0, 320, "#464854", "#282A36"))
    for i in range(88):
        c.ellipse("ground_surface", 6 + _pseudo(i, 4.3) * 948.0, gy + 49 + _pseudo(i, 8.1) * 36.0, 2.4, 0.9, "#6E768A" if i % 2 == 0 else "#1E202C", a=0.28)
    for dx_r in (72, 206, 340, 474, 608, 742, 876):
        c.rect("ground_surface", dx_r, gy + 66, 38, 2.8, "#E4CA78", a=0.46)
    for rx_a in (152, 468, 816):
        c.rect("lit_night", rx_a - 14, gy + 48, 28, 30, grad=lin_grad(rx_a, gy + 48, rx_a, gy + 78, "#FFE09E", "#E88E38", 0.24, 0.0))
        c.wave_glint("lit_night", rx_a, gy + 56, 28, 1.4, "#FFE09E", 0.34)
        c.wave_glint("lit_night", rx_a, gy + 39, 32, 1.4, "#FFEEC0", 0.22)
    c.rect("ground_surface", 0, gy, 304, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#261E24", "#3A3038", 0.30, 0.0))
    c.rect("ground_surface", 392, gy, 152, 6.5, grad=lin_grad(392, gy, 392, gy + 6.5, "#261E24", "#3A3038", 0.32, 0.0))
    c.rect("ground_surface", 666, gy, 298, 6.5, grad=lin_grad(666, gy, 666, gy + 6.5, "#261E24", "#3A3038", 0.30, 0.0))

    # Crisscrossed alley string-lights + colorful indie festival pennants!
    for sx0, sx1, sy, sag in [(302, 396, gy - 84, 18), (542, 668, gy - 84, 20)]:
        c.path("near_street", f"M{_r(sx0)},{_r(sy)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag)},{_r(sx1)},{_r(sy)}L{_r(sx1)},{_r(sy + 1.4)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag + 1.4)},{_r(sx0)},{_r(sy + 1.4)}Z", fill="#2A2428", a=0.78)
        for bi in range(1, 7):
            t = bi / 7.0
            bx_f, by_f = sx0 + (sx1 - sx0) * t, sy + sag * 0.5 * (4.0 * t * (1.0 - t))
            c.poly("near_street", [(bx_f - 4.0, by_f + 1.0), (bx_f + 4.0, by_f + 1.0), (bx_f, by_f + 8.5)], ["#E85C48", "#F2BE46", "#3B7E72", "#FAF2DE"][bi % 4], a=0.88)
            c.ellipse("near_street", bx_f, by_f + 2.4, 2.2, 2.6, "#FAF2D6")
            c.glow_halo(bx_f, by_f + 2.4, 10, "#FFE8A8", "#E89638", 0.54)
            c.ellipse("lit_night", bx_f, by_f + 2.4, 2.2, 2.6, "#FFF8DC", a=0.98)

    # Sidewalk wooden book-sale cart + subtle warm night reading lamp!
    bcx = 278.0
    c.rect("near_street", bcx - 14, gy - 11, 28, 11, "#7E5636", rx=0.8)
    c.rect("near_street", bcx - 14, gy - 6, 28, 1.2, "#543822")
    for bk_i, bk_col in enumerate(["#E85C48", "#3B6E8C", "#F2BE46", "#5E8E64", "#D88296", "#FAF2DE"]):
        c.rect("near_street", bcx - 12 + bk_i * 4.2, gy - 16.5, 3.2, 5.8, bk_col)
    c.glow_halo(bcx, gy - 18, 16, "#FFE6A4", "#E89638", 0.44)
    # Extra sidewalk espresso bistro table w/ bentwood chairs beside right triplexes (x=728)
    c.ellipse("ground_surface", 728, gy + 10, 14, 2.6, "#2A2228", a=0.26)
    c.rect("ground_surface", 727, gy - 2, 2.0, 12, "#3A3432")
    c.ellipse("ground_surface", 728, gy - 2.6, 9.2, 2.4, "#F2E8D8")
    c.rect("ground_surface", 724.8, gy - 5.4, 2.4, 2.4, "#3E6254", rx=0.4)
    for dx_ch in (-11.0, 11.0):
        c.rect("ground_surface", 728 + dx_ch - 2.8, gy + 2.0, 5.6, 1.6, "#6E4A36")
        c.rect("ground_surface", 728 + dx_ch - 2.2, gy + 2.0, 1.1, 7.6, "#3A2C26")
        c.rect("ground_surface", 728 + dx_ch + 1.1, gy + 2.0, 1.1, 7.6, "#3A2C26")
    px_u = 348.0
    c.rect("near_street", px_u - 1.0, gy - 44, 2.0, 44, "#4A3A32")
    c.path("near_street", f"M{_r(px_u - 22)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 52)},{_r(px_u + 22)},{_r(gy - 38)}Z", fill="#3B6E5C")
    c.path("near_street", f"M{_r(px_u - 8)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 50)},{_r(px_u + 8)},{_r(gy - 38)}Z", fill="#FAF4E8")
    c.rect("near_street", px_u - 12, gy - 16, 24, 2.8, "#FAF4E8", rx=0.8)
    c.rect("near_street", px_u - 1.0, gy - 14, 2.0, 14, "#3A3230")
    c.rect("near_street", px_u - 6.0, gy - 18.6, 3.6, 2.6, "#FAF4EC", rx=0.5)
    for cx_b, sgn in [(px_u - 18, -1), (px_u + 18, 1)]:
        c.rect("near_street", cx_b - 4, gy - 10, 8, 1.8, "#3A3230")
        c.rect("near_street", cx_b + sgn * 3.5, gy - 20, 1.4, 20, "#3A3230")
        c.rect("near_street", cx_b - sgn * 3.5, gy - 10, 1.4, 10, "#3A3230")
    c.poly("near_street", [(556, gy), (560, gy - 16), (564, gy - 16), (568, gy)], "#5A4234")
    c.rect("near_street", 559, gy - 14, 6.2, 8.8, "#2A2C34", rx=0.4)
    # Ring-and-post bike rack + vintage cruiser bike w/ white basket!
    c.rect("near_street", 600, gy - 18, 2.4, 18, "#2E323A")
    c.ellipse("near_street", 601.2, gy - 12, 5.2, 5.2, "#2E323A")
    c.ellipse("near_street", 601.2, gy - 12, 3.2, 3.2, "#9C9286")
    bkx = 602.0
    for wx_b in (bkx - 10, bkx + 10):
        c.ellipse("near_street", wx_b, gy - 6.8, 6.4, 6.4, "#2A2830")
        c.ellipse("near_street", wx_b, gy - 6.8, 4.6, 4.6, "#9C9286")
    c.beam("near_street", bkx - 10, gy - 7, bkx, gy - 15, 1.8, "#C84E42")
    c.beam("near_street", bkx, gy - 15, bkx + 8, gy - 14, 1.8, "#C84E42")
    c.beam("near_street", bkx + 10, gy - 7, bkx + 8, gy - 18, 1.6, "#C84E42")
    c.rect("near_street", bkx + 9.2, gy - 16.5, 4.4, 3.0, "#FAF4EC", rx=0.5)
    c.rect("near_street", bkx - 2.5, gy - 17, 5.2, 2.0, "#4A3224", rx=0.8)

    # Inlaid cast-iron sidewalk tree grates & botanical autumn sugar maples!
    for tx_g in (304, 656):
        c.rect("ground_surface", tx_g - 13, gy + 2, 26, 7.6, "#3A3840", rx=0.8)
        for gx_s in range(tx_g - 10, tx_g + 11, 5):
            c.rect("ground_surface", gx_s, gy + 3, 1.2, 5.6, "#6E6A66", a=0.62)
    _autumn_tree(c, 304, gy + 2, 118, 28, ("#7C2824", "#BA4232", "#E6723A", "#F8A45C"), 3)
    _autumn_tree(c, 656, gy + 2, 122, 30, ("#8C521C", "#CA7E28", "#EEAC3E", "#FCD66C"), 7)
    for tx_b, bc_b in [(304, "#E88A46"), (656, "#F2BA54")]:
        c.ellipse("lit_night", tx_b, gy - 68, 26, 11, grad=rad_grad(tx_b, gy - 68, 26, bc_b, bc_b, 0.22, 0.0))

    # Deterministic hash-scattered fallen crimson & gold maple leaves (zero modulo striping!)
    for i in range(68):
        lx_l = 10.0 + _pseudo(i, 11.3) * 940.0
        ly_l = gy + 3.0 + _pseudo(i, 19.7) * 24.0
        c.ellipse("ground_surface", lx_l, ly_l, 2.4, 1.2, ["#C84232", "#E68A32", "#F2BE46", "#9E3426"][i % 4], a=0.82)
    for rx_l in (152, 468, 816):
        c.ellipse("lit_night", rx_l, gy + 12, 48, 9.0, grad=rad_grad(rx_l, gy + 12, 48, "#FFDC94", "#E88E38", 0.24, 0.0))


def build_mile_end() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/montreal/mile_end",
        name="Mile End",
        subtitle="Rue St-Viateur · Wood-Fired Bagel Shop, Saint-Michel Dome, Van Horne Loft & Ruelle Verte",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_landmarks(c)
    _draw_bagel_shop_and_triplexes(c)
    _draw_sidewalk_terrace_and_props(c)
    return c.to_scene_dict()
