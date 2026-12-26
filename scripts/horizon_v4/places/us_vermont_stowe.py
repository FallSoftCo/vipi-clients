"""#008 Vermont · Stowe, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x New England autumn cover poster matching #001-#007 v6.2:
  - Crisp autumn New England sky w/ double amber-gold afternoon light shafts, 4-bank cumulus
    clouds, wispy cirrus, migrating Canada geese & evening Vermont stars
  - Iconic Mt. Mansfield ("The Chin" & "The Nose") ridge profile w/ sunlit rose-gold west
    facets, indigo couloirs, mist veil & multi-plane autumn foliage tapestry + farm windmill
  - Star landmarks: Stowe Community Church (clapboards, Doric portico, louvered shutters,
    backlit clock dial w/ razor-sharp hands, louvered belfry & soaring octagonal spire) and
    Gold Brook-style Red Timber Covered Bridge (shake shingles, slatted side windows, stone
    abutments & hanging lantern over sparkling mountain brook)
  - Country General Store & Maple Sugarhouse (porch columns, hanging sign, apple/pumpkin
    crates, firewood) & White Clapboard Farmhouse (dormers, stone chimney smoke, red door)
  - Sculpted botanical Bezier sugar maples w/ tin sap buckets & white-bark paper birches,
    split-rail cedar fences on mossy dry-stone walls, village lamp-posts & red mailbox
  - Packed-earth gravel lane w/ Vermont fieldstone curbing, hay bales, grass tufts, clear
    brook reflections & wind-scattered crimson/gold fallen maple leaves
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _botanical_cloud(
    c: PlaceSceneCanvas, layer: str, cx: float, cy: float, w: float, h: float, col: str, sd: int, a: float = 1.0
) -> None:
    """Organic 7-lobe scalloped Bezier leaf cluster (zero flat oval blobs!)."""
    pts = []
    for i in range(7):
        ang = (i / 7.0) * math.tau
        rx_i = w * 0.5 * (0.86 + 0.16 * math.sin(i * 2.2 + sd))
        ry_i = h * 0.5 * (0.84 + 0.16 * math.cos(i * 1.9 + sd))
        pts.append((cx + math.cos(ang) * rx_i, cy + math.sin(ang) * ry_i))
    parts = [f"M{_r(pts[0][0])},{_r(pts[0][1])}"]
    for i in range(7):
        p0, p1 = pts[i], pts[(i + 1) % 7]
        mx, my = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5
        dx, dy = mx - cx, my - cy
        dist = max(1.0, math.hypot(dx, dy))
        bump = 5.6 + ((i * 7 + sd * 3) % 5)
        parts.append(f"Q{_r(mx + dx / dist * bump)},{_r(my + dy / dist * bump)},{_r(p1[0])},{_r(p1[1])}")
    parts.append("Z")
    c.path(layer, "".join(parts), fill=col, a=a)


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
    sap_bucket: bool = False,
) -> None:
    """Sculpted botanical Bezier autumn sugar maple or white-bark paper birch."""
    deep, mid, hi, rim = palette
    c.ellipse("ground_surface", bx + 8, by + 3, crown_rx * 0.88, 5.8, "#38281E", a=0.22)
    t_col, t_sh = ("#ECE6DC", "#BEB5A8") if birch else ("#523A2E", "#33221C")
    tw = 4.2 if birch else 5.8
    c.rect("near_street", bx - tw * 0.5, by - h * 0.65, tw, h * 0.67, grad=lin_grad(bx - tw * 0.5, by, bx + tw * 0.5, by, t_col, t_sh))
    if birch:
        for ly in range(int(by - h * 0.56), int(by - 8), 9):
            c.rect("near_street", bx - tw * 0.42, ly, tw * 0.72, 1.3, "#4A423C", a=0.68)
    cy = by - h * 0.66
    c.beam("near_street", bx, cy + 8, bx - crown_rx * 0.44, cy - 8, 2.8, t_col)
    c.beam("near_street", bx, cy + 6, bx + crown_rx * 0.42, cy - 6, 2.4, t_sh)
    _botanical_cloud(c, "near_street", bx, cy + 6, crown_rx * 1.9, crown_ry * 1.4, deep, seed)
    _botanical_cloud(c, "near_street", bx - crown_rx * 0.24, cy - 2, crown_rx * 1.5, crown_ry * 1.2, mid, seed + 2)
    _botanical_cloud(c, "near_street", bx + crown_rx * 0.30, cy + 1, crown_rx * 1.3, crown_ry * 1.1, mix(deep, mid, 0.52), seed + 3)
    _botanical_cloud(c, "near_street", bx - crown_rx * 0.20, cy - 11, crown_rx * 1.2, crown_ry * 0.9, hi, seed + 5)
    _botanical_cloud(c, "near_street", bx - crown_rx * 0.36, cy - 15, crown_rx * 0.85, crown_ry * 0.65, rim, seed + 7)
    for i in range(10):
        fx = bx - crown_rx * 0.72 + ((i * 19 + seed * 11) % max(6, int(crown_rx * 1.4)))
        fy = cy - crown_ry * 0.75 + ((i * 13 + seed * 7) % max(6, int(crown_ry * 1.2)))
        c.ellipse("near_street", fx, fy, 2.2, 1.3, rim, a=0.84)
    if sap_bucket:
        c.rect("near_street", bx + 2.0, by - 27, 2.4, 1.2, "#6E7880")
        c.rect("near_street", bx + 2.6, by - 25.8, 5.4, 6.8, grad=lin_grad(bx + 2.6, by - 25.8, bx + 8.0, by - 19, "#DCE4EA", "#8E9AA4"), rx=0.6)
        c.rect("near_street", bx + 2.1, by - 26.8, 6.4, 1.4, "#8E9AA4")


def _balsam_fir(c: PlaceSceneCanvas, layer: str, bx: float, by: float, h: float, w: float) -> None:
    """Layered scalloped balsam fir silhouette for Green Mountain ridges & edges."""
    c.rect(layer, bx - 1.2, by - h * 0.3, 2.4, h * 0.32, "#3B2C24")
    for t_i in range(4):
        frac = t_i / 3.0
        ty = by - h * (0.24 + frac * 0.62)
        tw = w * (1.0 - frac * 0.62)
        col = mix("#1F3F36", "#386452", frac * 0.55)
        c.path(layer, f"M{_r(bx)},{_r(ty - h * 0.32)}L{_r(bx + tw)},{_r(ty)}Q{_r(bx)},{_r(ty + 4)},{_r(bx - tw)},{_r(ty)}Z", fill=col, a=0.92)


def _rolled_hay_bale(c: PlaceSceneCanvas, cx: float, cy: float, s: float = 1.0) -> None:
    c.ellipse("ground_surface", cx + 4 * s, cy + 8 * s, 14 * s, 4.0 * s, "#483222", a=0.28)
    c.rect("ground_surface", cx - 10 * s, cy - 8 * s, 18 * s, 16 * s, grad=lin_grad(cx - 10 * s, cy - 8 * s, cx + 8 * s, cy + 8 * s, "#DFB256", "#9E722C"), rx=2.5 * s)
    for col, r_f in [("#C9983E", 7.5), ("#E6BE64", 5.2), ("#A67A2C", 3.0), ("#E6BE64", 1.2)]:
        c.ellipse("ground_surface", cx - 9 * s, cy, r_f * s, r_f * 1.06 * s, col)


def _pseudo(n: int, seed: float = 1.0) -> float:
    """Deterministic [0, 1) hash scatter — zero diagonal modulo line artifacts!"""
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _shingle_roof_courses(c: PlaceSceneCanvas, layer: str, x_mid: float, y_top: float, w_bot: float, h: float, rows: int, col_a: str, col_b: str) -> None:
    """Fine overlapping horizontal slate/shake shingle courses (subtle tonal variation, zero checkerboard!)."""
    rh = h / rows
    for sr in range(rows):
        t = (sr + 0.5) / rows
        sy = y_top + sr * rh
        hw = w_bot * 0.5 * t
        # Subtle full-course shadow line for crisp layered shingle depth
        c.rect(layer, x_mid - hw, sy + rh - 1.0, hw * 2.0, 0.9, "#242B32", a=0.28)
        xc = x_mid - hw
        k = 0
        while xc < x_mid + hw - 2.5:
            sw = min(x_mid + hw - xc, 5.2 + _pseudo(sr * 31 + k, 2.3) * 3.8)
            shade = _pseudo(sr * 47 + k, 7.1)
            col = col_a if shade > 0.52 else (col_b if shade < 0.25 else mix(col_a, col_b, 0.5))
            c.rect(layer, xc + 0.35, sy + 0.2, max(1.0, sw - 0.7), max(1.2, rh - 1.1), col, a=0.28, rx=0.25)
            xc += sw
            k += 1


def _lived_in_win(c: PlaceSceneCanvas, layer: str, wx: float, wy: float, ww: float, wh: float, shutter_col: str, frame_col: str = "#FAF4EC", pendant: bool = True) -> None:
    c.rect(layer, wx - 3.2, wy, 3.0, wh, shutter_col)
    c.rect(layer, wx + ww + 0.2, wy, 3.0, wh, shutter_col)
    for ly in range(int(wy + 3), int(wy + wh - 1), 3):
        c.rect(layer, wx - 2.8, ly, 2.2, 0.8, "#1E382E", a=0.45)
        c.rect(layer, wx + ww + 0.6, ly, 2.2, 0.8, "#1E382E", a=0.45)
    c.rect(layer, wx - 0.8, wy - 0.8, ww + 1.6, wh + 1.6, frame_col, rx=0.6)
    c.rect(layer, wx, wy, ww, wh, "#445460")
    c.poly(layer, [(wx + 1.5, wy + wh - 1), (wx + ww * 0.55, wy + 1), (wx + ww * 0.72, wy + 1), (wx + ww * 0.25, wy + wh - 1)], "#C2E2F0", a=0.22)
    c.rect("lit_night", wx + 0.8, wy + 0.8, ww - 1.6, wh - 1.6, grad=rad_grad(wx + ww * 0.5, wy + wh * 0.5, max(ww, wh) * 0.72, "#FFF6CC", "#E69236", 0.96, 0.80))
    if pendant:
        c.rect("lit_night", wx + ww * 0.5 - 0.4, wy + 0.8, 0.8, 4.4, "#3A2820", a=0.72)
        c.ellipse("lit_night", wx + ww * 0.5, wy + 5.6, 1.8, 1.2, "#FFFCE6", a=0.96)
    c.rect(layer, wx + ww * 0.5 - 0.5, wy, 1.0, wh, frame_col, a=0.80)
    c.rect(layer, wx, wy + wh * 0.5 - 0.5, ww, 1.0, frame_col, a=0.80)
    c.rect("lit_night", wx + ww * 0.5 - 0.5, wy, 1.0, wh, "#3A2C24", a=0.78)
    c.rect("lit_night", wx, wy + wh * 0.5 - 0.5, ww, 1.0, "#3A2C24", a=0.78)


def _draw_sky_and_mt_mansfield(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#F6B484", "#FEE8C2", 0.0, 0.58))
    # Double warm amber-gold afternoon light shafts fanning over Mt. Mansfield & Stowe Church!
    c.poly("sky_haze", [(160, 0), (318, 0), (410, 190), (222, 190)], grad=lin_grad(240, 0, 316, 190, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(432, 0), (546, 0), (618, 190), (492, 190)], grad=lin_grad(490, 0, 555, 190, "#FFDAB6", "#FFDAB6", 0.10, 0.0))
    for cx, cy, cw, ch, col, al in [(178, 22, 184, 4.4, "#FFE6CC", 0.30), (420, 38, 132, 3.2, "#FFF2DE", 0.24), (642, 22, 174, 4.0, "#FCDCC2", 0.28), (826, 36, 136, 3.4, "#FCD6BE", 0.24)]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(158, 58, 224, 30, "#A69AB6", "#DCA298", "#FDE4C4", a=0.46, seed=3)
    c.cumulus_bank(778, 54, 230, 30, "#9E90AC", "#D29A94", "#FCDEC0", a=0.44, seed=7)
    c.cumulus_bank(392, 72, 146, 18, "#B4A2BC", "#E4B2A4", "#FFE8CA", a=0.26, seed=11)
    c.cumulus_bank(620, 66, 134, 16, "#AE9EB8", "#DFAC9E", "#FFE4C6", a=0.24, seed=14)
    # V-formation migrating Canada geese
    for gx, gy_b, gs in [(344, 52, 0.85), (360, 44, 0.72), (376, 56, 0.68), (586, 50, 0.80), (602, 42, 0.66), (618, 54, 0.60)]:
        c.path("sky_haze", f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z", fill="#483A44", a=0.54)
    for st_x, st_y in [(96, 20), (242, 14), (374, 24), (546, 16), (682, 22), (836, 14), (168, 36), (484, 28), (748, 32)]:
        c.ellipse("lit_night", st_x, st_y, 1.2, 1.2, "#FFF8E4", a=0.72)

    # Iconic Mt. Mansfield silhouette ("The Chin" high peak + saddle + "The Nose" crag!)
    c.path(
        "far_horizon",
        f"M0,{gy}L0,152Q88,128,154,114Q198,96,246,104Q290,118,342,100Q382,78,430,88"
        f"Q472,96,522,126Q580,104,648,118Q728,84,812,110Q892,98,964,126L964,{gy}Z",
        grad=lin_grad(0, 78, 0, gy, "#8D84A4", "#5F5A78"),
    )
    # Sunlit west-facing rose-gold mountain facets & indigo east couloirs w/ smooth atmospheric gradients!
    c.poly("far_horizon", [(342, 100), (382, 78), (414, 86), (392, 158), (330, 158)], grad=lin_grad(372, 78, 372, 158, "#D6A89E", "#D6A89E", 0.34, 0.0))
    c.poly("far_horizon", [(414, 86), (430, 88), (472, 96), (512, 158), (418, 158)], grad=lin_grad(454, 86, 454, 158, "#4C4B6C", "#4C4B6C", 0.40, 0.0))
    c.poly("far_horizon", [(198, 96), (246, 104), (232, 158), (156, 158)], grad=lin_grad(208, 96, 208, 158, "#D2A298", "#D2A298", 0.28, 0.0))
    c.poly("far_horizon", [(728, 84), (776, 98), (766, 158), (684, 158)], grad=lin_grad(736, 84, 736, 158, "#CEA098", "#CEA098", 0.26, 0.0))
    # Soft drifting autumn valley mist veil smoothly dissolving peaks into rolling hillsides
    c.rect("far_horizon", 0, 128, PLACE_VB_W, 34, grad=lin_grad(0, 128, 0, 162, "#FFE8CA", "#FFE8CA", 0.0, 0.30))
    # Subtle evening stars peeking cleanly over Green Mountain twilight sky
    for st_x, st_y in [(136, 42), (308, 32), (456, 18), (612, 30), (796, 40), (888, 22)]:
        c.ellipse("lit_night", st_x, st_y, 1.1, 1.1, "#FFF8E4", a=0.68)

    # Mid Green Mountain slopes ablaze w/ multi-plane quilted autumn foliage tapestry!
    c.path("far_horizon", f"M0,{gy}Q210,124,434,158Q676,118,964,154L964,{gy}Z", fill="#8E6866", a=0.86)
    c.path("far_horizon", f"M0,{gy}Q260,152,554,186Q780,148,964,176L964,{gy}Z", fill="#C89B4C")
    c.path("far_horizon", f"M0,{gy}Q188,160,398,194L398,{gy}L0,{gy}Z", fill="#7A8C4E", a=0.88)
    c.path("far_horizon", f"M422,{gy}Q628,166,842,196L842,{gy}L422,{gy}Z", fill="#D6AA56", a=0.86)
    for fy in range(186, 224, 9):
        c.path("far_horizon", f"M436,{fy}Q612,{fy - 6},820,{fy + 4}L820,{fy + 2.2}Q612,{fy - 4},436,{fy + 2.0}Z", fill="#A47A34", a=0.30)
    # Sculpted botanical autumn foliage tapestry across slopes (zero flat ovals, dense New England color!)
    tap_pals = ["#8E2E26", "#C45E2A", "#DCA234", "#4D683C", "#AA3E2C", "#D4782E", "#B24C28", "#6A7C3A"]
    for i in range(62):
        tx_f = 8 + _pseudo(i, 1.4) * 944.0
        ty_f = 158 + _pseudo(i, 3.7) * 28.0 - (10 if 300 < tx_f < 650 else 0)
        if i % 4 == 0:
            _balsam_fir(c, "far_horizon", tx_f, ty_f + 12, 18 + (i % 3) * 5, 7.8)
        else:
            _botanical_cloud(c, "far_horizon", tx_f, ty_f, 18 + (i % 3) * 6, 12 + (i % 2) * 4, tap_pals[(i * 3) % len(tap_pals)], i, a=0.88)
    for sx_d, sy_d in [(578, 198), (596, 202), (618, 196), (258, 196)]:
        c.rect("far_horizon", sx_d - 2.6, sy_d + 1.2, 1.0, 2.8, "#4A3C32")
        c.rect("far_horizon", sx_d + 1.6, sy_d + 1.2, 1.0, 2.8, "#4A3C32")
        c.ellipse("far_horizon", sx_d, sy_d, 4.4, 2.6, "#FAF4EC", a=0.92)
        c.ellipse("far_horizon", sx_d + 3.8, sy_d + 0.8, 1.7, 1.5, "#3E342E", a=0.90)

    # Classic slender Vermont slatted farm windmill silhouetted on left knoll
    wx, wy = 204.0, 178.0
    c.beam("far_horizon", wx - 7, wy, wx - 1, wy - 52, 1.7, "#5A4840")
    c.beam("far_horizon", wx + 7, wy, wx + 1, wy - 52, 1.7, "#4A3A34")
    for ry in (-15, -30, -43):
        hw = 6.2 - abs(ry) * 0.09
        c.rect("far_horizon", wx - hw, wy + ry, hw * 2, 1.3, "#5A4840")
    for bi in range(8):
        ang = (bi / 8.0) * math.tau + 0.25
        c.beam("far_horizon", wx, wy - 54, wx + math.cos(ang) * 11, wy - 54 + math.sin(ang) * 11, 1.5, "#FAF2E2")
    c.ellipse("far_horizon", wx, wy - 54, 2.2, 2.2, "#6E5A4C")


def _draw_church_and_covered_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR LANDMARK 1: STOWE COMMUNITY CHURCH (cx=472!) =====
    cx = 472.0
    c.rect("mid_landmark", cx - 36, gy - 60, 72, 60, grad=lin_grad(cx - 36, gy - 60, cx + 36, gy, "#FAF6F0", "#D6CEC2"))
    for cy_s in range(int(gy - 56), int(gy - 2), 5):
        c.rect("mid_landmark", cx - 36, cy_s, 72, 0.85, "#C2B9AC", a=0.34)
    c.rect("mid_landmark", cx - 36, gy - 60, 4.0, 60, "#EFE8DC")
    c.rect("mid_landmark", cx + 32, gy - 60, 4.0, 60, "#CEC5B8")
    c.rect("mid_landmark", cx - 20, gy - 4.5, 40, 4.5, "#9A948A", rx=0.6)
    c.rect("mid_landmark", cx - 24, gy - 2.2, 48, 2.5, "#78726A", rx=0.4)
    c.poly("mid_landmark", [(cx - 40, gy - 60), (cx, gy - 90), (cx + 40, gy - 60)], grad=lin_grad(cx - 40, gy - 90, cx + 40, gy - 60, "#4E5A68", "#2B343E"))
    _shingle_roof_courses(c, "mid_landmark", cx, gy - 88, 76, 26, 7, "#6C7A88", "#3B444E")
    c.poly("mid_landmark", [(cx - 28, gy - 58), (cx, gy - 78), (cx + 28, gy - 58)], "#FAF6F0")
    for pcol_x in (cx - 15, cx + 11.8):
        c.rect("mid_landmark", pcol_x, gy - 56, 3.2, 52, "#F6F0E6")
        c.rect("mid_landmark", pcol_x - 0.8, gy - 57.5, 4.8, 2.2, "#DFD6C8")
    c.arch_win("mid_landmark", cx - 9, gy - 32, 18, 28, "#2F5044")
    c.arch_win("lit_night", cx - 6.5, gy - 28, 13, 24, "#FFE8A6", a=0.88)
    for wx in (cx - 26, cx + 16):
        _lived_in_win(c, "mid_landmark", wx, gy - 45, 10, 22, "#2F5446", pendant=True)
    # Multi-tier white Stowe steeple w/ balustrade, clock dial, louvered belfry & soaring spire!
    c.rect("mid_landmark", cx - 16, gy - 118, 32, 44, grad=lin_grad(cx - 16, gy - 118, cx + 16, gy - 74, "#FAF6F0", "#CFC6B8"))
    c.rect("mid_landmark", cx - 18.5, gy - 120, 37, 3.4, "#EAE2D6")
    for bl_x in range(int(cx - 15.5), int(cx + 16.5), 4):
        c.rect("mid_landmark", bl_x, gy - 124, 1.3, 4.5, "#FAF4EC")
    c.rect("mid_landmark", cx - 17.5, gy - 125, 35, 1.6, "#DCD3C5")
    # Razor-sharp backlit steeple clock dial preserved day & night!
    c.ellipse("mid_landmark", cx, gy - 99, 7.6, 7.6, "#464E56")
    c.ellipse("mid_landmark", cx, gy - 99, 6.4, 6.4, "#FAF4EC")
    c.ellipse("lit_night", cx, gy - 99, 6.4, 6.4, grad=rad_grad(cx, gy - 99, 6.8, "#FFF8D4", "#F2B658", 0.98, 0.88))
    for tm in (0, 3, 6, 9):
        ang = tm * (math.tau / 12.0)
        c.ellipse("mid_landmark", cx + math.sin(ang) * 4.8, gy - 99 - math.cos(ang) * 4.8, 0.7, 0.7, "#2C2424")
    c.rect("mid_landmark", cx - 0.6, gy - 103.5, 1.2, 5.2, "#2C2424")
    c.rect("mid_landmark", cx - 0.6, gy - 99.6, 4.6, 1.2, "#2C2424")
    c.rect("lit_night", cx - 0.6, gy - 103.5, 1.2, 5.2, "#2C2424", a=0.95)
    c.rect("lit_night", cx - 0.6, gy - 99.6, 4.6, 1.2, "#2C2424", a=0.95)
    # Louvered octagonal belfry + bronze bell silhouette + slender spire
    c.rect("mid_landmark", cx - 11.5, gy - 144, 23, 25, grad=lin_grad(cx - 11.5, gy - 144, cx + 11.5, gy - 119, "#FAF6F0", "#CBC2B4"))
    c.arch_win("mid_landmark", cx - 6, gy - 138, 12, 16, "#36404A")
    c.arch_win("lit_night", cx - 5, gy - 136, 10, 14, "#FFD88A", a=0.72)
    c.poly("mid_landmark", [(cx - 3.2, gy - 127), (cx, gy - 133), (cx + 3.2, gy - 127)], "#9E7840", a=0.88)
    c.poly("mid_landmark", [(cx - 12, gy - 144), (cx, gy - 208), (cx + 12, gy - 144)], grad=lin_grad(cx - 10, gy - 208, cx + 10, gy - 144, "#FAF8F4", "#C6BEB2"))
    c.rect("mid_landmark", cx - 0.6, gy - 216, 1.2, 8.5, "#DFB452")
    # Tiny gilded weathervane cross-arrow atop spire finial
    c.beam("mid_landmark", cx - 5.5, gy - 214.0, cx + 5.5, gy - 214.0, 1.1, "#DFB452")
    c.poly("mid_landmark", [(cx + 4.5, gy - 215.5), (cx + 7.2, gy - 214.0), (cx + 4.5, gy - 212.5)], "#DFB452")
    c.ellipse("mid_landmark", cx, gy - 208, 2.3, 2.3, "#DFB452")
    c.glow_halo(cx, gy - 128, 26, "#FFE6A4", "#E88E38", 0.44)

    # ===== STAR LANDMARK 2: VERMONT RED COVERED BRIDGE (x=250..366!) =====
    bx0, bw_c = 250.0, 116.0
    # Rugged Vermont granite fieldstone abutments anchoring bridge cleanly
    for ax_b in (bx0 - 8, bx0 + bw_c - 18):
        c.rect("mid_landmark", ax_b, gy - 10, 26, 18, "#8A8276", rx=1.4)
        for sr_i in range(3):
            for sc_i in range(3):
                c.ellipse("mid_landmark", ax_b + 4 + sc_i * 8 + (sr_i % 2) * 2.5, gy - 7 + sr_i * 5.2, 4.2, 2.4, "#A69E92" if (sr_i + sc_i) % 2 == 0 else "#6E675E")
    # Weathered barn-red timber bridge housing w/ vertical board-and-batten siding
    c.rect("mid_landmark", bx0, gy - 44, bw_c, 36, grad=lin_grad(bx0, gy - 44, bx0 + bw_c, gy - 8, "#A83E34", "#6E2522"))
    for px_cb in range(int(bx0 + 4), int(bx0 + bw_c - 2), 6):
        c.rect("mid_landmark", px_cb, gy - 43, 2.4, 34, "#C24E42" if (px_cb // 6) % 2 == 0 else "#5A1E1B", a=0.38)
    # Dark cedar-shake pitched gable roof w/ fine overlapping shake courses
    c.poly("mid_landmark", [(bx0 - 8, gy - 44), (bx0 + bw_c * 0.5, gy - 68), (bx0 + bw_c + 8, gy - 44)], grad=lin_grad(bx0, gy - 68, bx0 + bw_c, gy - 44, "#5A4A40", "#302622"))
    _shingle_roof_courses(c, "mid_landmark", bx0 + bw_c * 0.5, gy - 66, bw_c + 12, 21, 7, "#6E5B4E", "#46382E")
    # Slatted horizontal ventilation windows along covered bridge side wall
    for wx_sl in range(int(bx0 + 14), int(bx0 + bw_c - 42), 20):
        c.rect("mid_landmark", wx_sl, gy - 36, 13, 10, "#2C1D1A")
        c.rect("lit_night", wx_sl + 1, gy - 35, 11, 8, "#FFCF7E", a=0.66)
    # Recessed portal opening at right end showing timber truss & warm brass lantern!
    px_o = bx0 + bw_c - 30
    c.poly("mid_landmark", [(px_o, gy - 8), (px_o, gy - 34), (px_o + 13, gy - 41), (px_o + 26, gy - 34), (px_o + 26, gy - 8)], "#241816")
    c.beam("mid_landmark", px_o + 2, gy - 12, px_o + 24, gy - 33, 1.5, "#6E4E38", a=0.72)
    c.beam("mid_landmark", px_o + 24, gy - 12, px_o + 2, gy - 33, 1.5, "#5C402C", a=0.72)
    c.rect("mid_landmark", px_o - 2, gy - 36, 30, 2.2, "#FAF2E4")
    c.ellipse("lit_night", px_o + 13, gy - 32, 2.6, 3.0, "#FFF8D4", a=0.98)
    c.glow_halo(px_o + 13, gy - 32, 20, "#FFE4A2", "#E88E38", 0.62)


def _draw_general_store_and_farmhouse(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== LEFT: VERMONT COUNTRY GENERAL STORE & MAPLE SUGARHOUSE (x=14..184!) =====
    sx, sw = 14.0, 170.0
    c.rect("mid_architecture", sx, gy - 72, sw, 72, grad=lin_grad(sx, gy - 72, sx + sw, gy, "#A83E34", "#722724"))
    for px_s in range(int(sx + 6), int(sx + sw - 2), 8):
        c.rect("mid_architecture", px_s, gy - 70, 3.0, 70, "#BE4E42" if (px_s // 8) % 2 == 0 else "#5E1F1E", a=0.34)
    c.rect("mid_architecture", sx, gy - 72, 4.5, 72, "#FAF2E4")
    c.rect("mid_architecture", sx + sw - 4.5, gy - 72, 4.5, 72, "#E4DAC8")
    # Slate gable roof w/ fine overlapping courses & classic sugarhouse steam cupola!
    c.poly("mid_architecture", [(sx - 8, gy - 72), (sx + sw * 0.5, gy - 114), (sx + sw + 8, gy - 72)], grad=lin_grad(sx, gy - 114, sx + sw, gy - 72, "#545C66", "#2C323A"))
    _shingle_roof_courses(c, "mid_architecture", sx + sw * 0.5, gy - 112, sw + 12, 38, 10, "#68727E", "#3B434C")
    # Classic painted Vermont barn-star medallion on gable peak!
    bcx_s, bcy_s = sx + sw * 0.5, gy - 79
    c.ellipse("mid_architecture", bcx_s, bcy_s, 7.6, 7.6, "#FAF2E4")
    c.poly("mid_architecture", [(bcx_s, bcy_s - 6.5), (bcx_s + 2, bcy_s - 2), (bcx_s + 6.5, bcy_s - 2), (bcx_s + 2.6, bcy_s + 1.2), (bcx_s + 4.2, bcy_s + 5.8), (bcx_s, bcy_s + 2.8), (bcx_s - 4.2, bcy_s + 5.8), (bcx_s - 2.6, bcy_s + 1.2), (bcx_s - 6.5, bcy_s - 2), (bcx_s - 2, bcy_s - 2)], "#E09A34")
    c.rect("mid_architecture", sx + sw * 0.5 - 12, gy - 126, 24, 16, "#FAF2E4")
    c.poly("mid_architecture", [(sx + sw * 0.5 - 16, gy - 126), (sx + sw * 0.5, gy - 137), (sx + sw * 0.5 + 16, gy - 126)], "#3A444E")
    c.rect("mid_architecture", sx + sw * 0.5 - 6, gy - 121, 12, 7, "#3E2C28")
    c.rect("lit_night", sx + sw * 0.5 - 5, gy - 120, 10, 5, "#FFD27E", a=0.72)
    for sy_s, ox_s, sr_s, sa_s in [(gy - 144, 6, 8, 0.42), (gy - 154, 18, 12, 0.32), (gy - 166, 34, 16, 0.22)]:
        c.ellipse("mid_architecture", sx + sw * 0.5 + ox_s, sy_s, sr_s, sr_s * 0.52, "#F6EEE6", a=sa_s)
    # Covered wooden porch overhang, turned white columns & hanging shingle sign!
    c.rect("mid_architecture", sx + 10, gy - 34, sw - 20, 4.2, "#464E56")
    c.rect("mid_architecture", sx + 12, gy - 30, sw - 24, 1.8, "#FAF2E4")
    for pc_x in (sx + 16, sx + 56, sx + 114, sx + sw - 18):
        c.rect("mid_architecture", pc_x, gy - 30, 3.0, 30, "#FAF4EC")
    c.rect("mid_architecture", sx + sw - 1, gy - 54, 16, 1.8, "#3A3028")
    c.rect("mid_architecture", sx + sw + 2, gy - 52, 16, 11, "#F2E6CE", rx=1.2)
    c.rect("mid_architecture", sx + sw + 4, gy - 50, 12, 2.0, "#A83E34")
    c.rect("mid_architecture", sx + sw + 4, gy - 46, 8, 1.4, "#4A362C")
    # Cozy red-white bunting pennant trim beneath General Store porch eaves!
    for bi_p in range(10):
        px_bt = sx + 20 + bi_p * 13.0
        c.poly("mid_architecture", [(px_bt, gy - 28.2), (px_bt + 10.5, gy - 28.2), (px_bt + 5.2, gy - 23.8)], "#C84232" if bi_p % 2 == 0 else "#F2E6CE", a=0.84)
    # Paneled double store door, upper/lower windows w/ green shutters & apple/pumpkin crates!
    c.rect("mid_architecture", sx + 72, gy - 28, 26, 28, "#2F5446", rx=0.8)
    c.rect("lit_night", sx + 75, gy - 24, 20, 12, grad=rad_grad(sx + 85, gy - 18, 11, "#FFF4C4", "#E69238", 0.94, 0.72))
    c.rect("mid_architecture", sx + 84.5, gy - 28, 1.0, 28, "#FAF2E4", a=0.72)
    for wx in (sx + 28, sx + 122):
        _lived_in_win(c, "mid_architecture", wx, gy - 56, 20, 16, "#2F5446", pendant=True)
    for wx in (sx + 28, sx + 122):
        _lived_in_win(c, "mid_architecture", wx, gy - 25, 22, 16, "#2F5446", pendant=False)
    # Wooden crates overflowing w/ ruby Honeycrisp apples, heirloom pumpkins & cider barrel!
    for cr_x, is_apple in [(sx + 22, True), (sx + 136, False)]:
        c.rect("mid_architecture", cr_x, gy - 8, 18, 8, "#8A6242", rx=0.6)
        c.rect("mid_architecture", cr_x, gy - 4.5, 18, 0.9, "#5E402A")
        for ai in range(4):
            c.ellipse("mid_architecture", cr_x + 3.2 + ai * 3.8, gy - 9.2, 2.4, 2.0, "#C83E34" if is_apple else "#DF782C")
    c.rect("mid_architecture", sx + 119, gy - 11, 10, 11, "#7E5636", rx=2.2)
    for by_h in (gy - 8.5, gy - 3.5):
        c.rect("mid_architecture", sx + 118.6, by_h, 10.8, 1.3, "#4A4846")
    c.rect("mid_architecture", sx + 47, gy - 10, 5.2, 10, "#B8C4CC", rx=1.4)  # milk churn
    c.rect("mid_architecture", sx + 48, gy - 12, 3.2, 2.5, "#8E9CA6")
    for lx_p in (sx + 56, sx + 114):
        c.rect("mid_architecture", lx_p + 0.9, gy - 30, 1.2, 3.0, "#3A3028")
        c.glow_halo(lx_p + 1.5, gy - 26, 15, "#FFE6A4", "#E88E38", 0.56)
        c.ellipse("lit_night", lx_p + 1.5, gy - 26, 2.0, 2.4, "#FFF8D8", a=0.98)

    # ===== RIGHT: COZY WHITE CLAPBOARD NEW ENGLAND FARMHOUSE (x=736..920!) =====
    fx, fw = 736.0, 184.0
    c.rect("mid_architecture", fx, gy - 70, fw, 70, grad=lin_grad(fx, gy - 70, fx + fw, gy, "#F6EEE2", "#CEC2B0"))
    for fy_s in range(int(gy - 66), int(gy - 2), 5):
        c.rect("mid_architecture", fx, fy_s, fw, 0.85, "#BEB2A0", a=0.34)
    c.poly("mid_architecture", [(fx - 8, gy - 70), (fx + fw * 0.5, gy - 114), (fx + fw + 8, gy - 70)], grad=lin_grad(fx - 8, gy - 114, fx + fw + 8, gy - 70, "#4E5860", "#2A3238"))
    _shingle_roof_courses(c, "mid_architecture", fx + fw * 0.5, gy - 112, fw + 12, 40, 10, "#68727E", "#3B434C")
    # Twin gabled dormers w/ rake trim & lived-in warm muntin windows!
    for dx_d in (fx + 46, fx + 108):
        c.rect("mid_architecture", dx_d, gy - 90, 24, 18, "#F4ECE0")
        c.poly("mid_architecture", [(dx_d - 4, gy - 90), (dx_d + 12, gy - 102), (dx_d + 28, gy - 90)], "#343E46")
        c.poly("mid_architecture", [(dx_d - 1, gy - 90), (dx_d + 12, gy - 98.5), (dx_d + 25, gy - 90)], "#FAF4EC")
        _lived_in_win(c, "mid_architecture", dx_d + 5, gy - 86, 14, 12, "#2F5446", pendant=True)
    # Fieldstone chimney w/ rising hearth smoke wisps
    c.rect("mid_architecture", fx + 132, gy - 120, 20, 32, "#8A827A")
    for sr_i in range(4):
        c.ellipse("mid_architecture", fx + 137 + (sr_i % 2) * 8, gy - 114 + sr_i * 6.5, 4.2, 2.2, "#A8A094" if sr_i % 2 == 0 else "#6E675E")
    for sy_w, ox_w, sr_w, sa_w in [(gy - 128, 6, 8, 0.42), (gy - 138, 18, 12, 0.34), (gy - 150, 32, 16, 0.22)]:
        c.ellipse("mid_architecture", fx + 142 + ox_w, sy_w, sr_w, sr_w * 0.52, "#F6EEE6", a=sa_w)
    # Covered wrap porch w/ white fascia trim, eaves shadow, paneled red door, wreath & lantern
    c.rect("mid_architecture", fx + 18, gy - 32, 148, 4.0, "#464E56")
    c.rect("mid_architecture", fx + 18, gy - 28, 148, 1.8, "#FAF2E4")
    c.rect("mid_architecture", fx + 18, gy - 26.2, 148, 3.0, "#4A4038", a=0.22)
    c.rect("mid_architecture", fx, gy - 4.0, fw, 4.0, "#8E877C", a=0.45)  # stone foundation plinth
    for rx_p in list(range(int(fx + 26), int(fx + 70), 8)) + list(range(int(fx + 112), int(fx + 158), 8)):
        c.rect("mid_architecture", rx_p, gy - 12, 1.4, 12, "#E8E0D4")
    c.rect("mid_architecture", fx + 20, gy - 13, 52, 1.8, "#E8E0D4")
    c.rect("mid_architecture", fx + 110, gy - 13, 52, 1.8, "#E8E0D4")
    c.rect("mid_architecture", fx + 80, gy - 28, 22, 28, "#A23E32", rx=0.8)
    c.ellipse("mid_architecture", fx + 91, gy - 19, 4.2, 4.2, "#3E6B48")  # harvest wreath
    c.ellipse("mid_architecture", fx + 91, gy - 19, 2.0, 2.0, "#A23E32")
    c.ellipse("mid_architecture", fx + 98, gy - 13, 1.4, 1.4, "#DFB452")
    c.rect("mid_architecture", fx + 76, gy - 3, 30, 3.0, "#9A948A")
    c.glow_halo(fx + 91, gy - 27, 16, "#FFE6A4", "#E88E38", 0.56)
    c.ellipse("lit_night", fx + 91, gy - 27, 2.2, 2.6, "#FFF8D8", a=0.98)
    for px_p in (fx + 22, fx + 76, fx + 104, fx + 160):
        c.rect("mid_architecture", px_p, gy - 28, 3.0, 28, "#FAF4EC")
    for wx in (fx + 32, fx + 82, fx + 128):
        _lived_in_win(c, "mid_architecture", wx, gy - 54, 22, 18, "#325846", pendant=True)
    for px_o, pr_o in [(fx + 28, 4.4), (fx + 37, 3.5), (fx + 148, 4.8)]:
        c.ellipse("mid_architecture", px_o, gy - pr_o * 0.8, pr_o, pr_o * 0.8, "#E07A2C")
    # Stacked split birch firewood rack tucked neatly beside farmhouse!
    for f_r in range(3):
        for f_c in range(5):
            c.ellipse("mid_architecture", fx - 18.0 + f_c * 3.6, gy - 2.2 - f_r * 3.2, 1.9, 1.6, "#E2C8A8" if (f_r + f_c) % 2 == 0 else "#C4A480")


def _draw_village_lane_fences_and_maples(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Lush autumn meadow grass base + grounding contact shadow bands
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#9CA658", "#5E6E36"))
    for sx_sh, sw_sh in [(12, 174), (244, 128), (432, 82), (732, 190)]:
        c.rect("ground_surface", sx_sh, gy, sw_sh, 7.0, grad=lin_grad(sx_sh, gy, sx_sh, gy + 7.0, "#34281E", "#483828", 0.30, 0.0))

    # Subtle mossy lichen spots along dry-stone wall & winding organic Gold Brook!
    c.path(
        "ground_surface",
        f"M252,{gy - 6}Q298,{gy - 4},348,{gy - 6}"
        f"Q358,{gy + 2},366,{gy + 8}Q356,{gy + 16},322,{gy + 18}"
        f"Q284,{gy + 21},252,{gy + 16}Q240,{gy + 10},246,{gy + 2}Q250,{gy - 2},252,{gy - 6}Z",
        grad=lin_grad(244, gy - 6, 366, gy + 20, "#4B97AE", "#22586E"),
    )
    # Deep submerged creek bed channel & sandy shallow edge rim
    c.path("ground_surface", f"M264,{gy - 2}Q306,{gy + 2},344,{gy - 1}Q354,{gy + 8},326,{gy + 13}Q286,{gy + 15},258,{gy + 9}Z", fill="#1B485B", a=0.45)
    c.path("ground_surface", f"M242,{gy + 12}Q282,{gy + 20},322,{gy + 18}Q358,{gy + 16},368,{gy + 9}L366,{gy + 14}Q322,{gy + 23},246,{gy + 19}Z", fill="#6A724C", a=0.72)
    # Stone culvert lip under covered bridge & mossy river boulders framing curved banks
    for bx_r, by_r, br_x in [(248, gy + 11, 6.0), (259, gy + 15, 4.4), (272, gy + 17, 3.6), (344, gy + 16, 4.2), (356, gy + 12, 6.2), (366, gy + 7, 4.6), (256, gy - 4, 4.8), (348, gy - 4, 5.0)]:
        c.ellipse("ground_surface", bx_r, by_r, br_x, br_x * 0.56, "#78736B")
        c.ellipse("ground_surface", bx_r - 0.9, by_r - 0.8, br_x * 0.58, br_x * 0.30, "#A9A397", a=0.72)
    # Sparkling riffle arcs, drifting crimson leaves on water & warm lantern brook reflection!
    for bi in range(18):
        rx_b = 258 + _pseudo(bi, 5.1) * 94.0
        ry_b = gy - 1 + _pseudo(bi, 9.4) * 15.0
        c.wave_glint("ground_surface", rx_b, ry_b, 12 + (bi % 3) * 5, 1.1, "#E4FAFC", 0.58)
    for lx_w, ly_w, lc_w in [(284, gy + 6, "#C84232"), (328, gy + 11, "#E89234"), (306, gy + 3, "#F2BE46")]:
        c.ellipse("ground_surface", lx_w, ly_w, 2.2, 1.1, lc_w, a=0.88)
    c.wave_glint("lit_night", 316, gy + 8, 40, 2.0, "#FFE09A", 0.56)
    c.wave_glint("lit_night", 294, gy + 12, 24, 1.4, "#FFD280", 0.38)
    # Fern tufts & goldenrod stalks along curving brook banks
    for fx_b, fy_b in [(242, gy + 10), (368, gy + 11), (266, gy + 17), (338, gy + 17)]:
        for ang_f in (-5, -2, 2, 5):
            c.poly("ground_surface", [(fx_b, fy_b), (fx_b + ang_f, fy_b - 6.5 + abs(ang_f) * 0.3), (fx_b + ang_f * 0.35 + 1.0, fy_b)], "#4E6D3C")
    # Stone stepping pads leading up to Stowe Community Church granite steps!
    for sp_i in range(4):
        c.ellipse("ground_surface", 472 + ((sp_i % 2) * 2 - 1) * 1.5, gy + 3.5 + sp_i * 3.8, 10.5 - sp_i * 0.5, 2.2, "#B4ACA0" if sp_i % 2 == 0 else "#9A9288")

    # Crisp packed-earth gravel village lane bordered by weathered Vermont fieldstone curbing!
    c.path("ground_surface", f"M0,{gy + 16}Q260,{gy + 12},510,{gy + 18}Q760,{gy + 22},960,{gy + 14}L960,{gy + 68}Q760,{gy + 76},510,{gy + 68}Q260,{gy + 60},0,{gy + 68}Z", grad=lin_grad(0, gy + 14, 0, gy + 70, "#CAA376", "#8E6842"))
    # Central wildflower grass median splitting subtle wagon wheel ruts
    c.path("ground_surface", f"M0,{gy + 36}Q260,{gy + 30},510,{gy + 38}Q760,{gy + 42},960,{gy + 34}L960,{gy + 46}Q760,{gy + 54},510,{gy + 48}Q260,{gy + 42},0,{gy + 48}Z", fill="#7D8C48", a=0.80)
    # Irregular hand-laid Vermont fieldstone curbing along north edge of village lane
    for cx_s in range(6, 956, 22):
        sw_c = 14.0 + ((cx_s * 7) % 6)
        c.ellipse("ground_surface", cx_s + 7, gy + 15.0 + ((cx_s // 22) % 3) * 0.8, sw_c * 0.5, 2.8, "#948D82" if (cx_s // 22) % 2 == 0 else "#787268", a=0.78)
    # Deterministic hash-scattered gravel flecks & wildflowers (zero diagonal modulo stripes!)
    for i in range(96):
        gx_f = 8.0 + _pseudo(i, 2.7) * 944.0
        gy_f = gy + 18.0 + _pseudo(i, 6.3) * 48.0
        c.ellipse("ground_surface", gx_f, gy_f, 1.5 + (i % 2) * 0.5, 0.9, "#EFE0C6" if i % 3 == 0 else "#6E5238", a=0.38)
    for i in range(38):
        fx_w = 10.0 + _pseudo(i, 8.1) * 940.0
        fy_w = gy + 36.0 + _pseudo(i, 4.9) * 10.0
        c.ellipse("ground_surface", fx_w, fy_w, 1.7, 1.2, "#F8E8A2" if i % 2 == 0 else "#FAF6EC", a=0.84)

    # Rustic cedar split-rail pasture fences on mossy dry-stone wall base w/ lichen tufts!
    for side_x0, side_x1 in [(524, 718), (190, 240)]:
        posts = list(range(side_x0, side_x1 + 1, 32))
        for ry in (gy - 16, gy - 8):
            c.rect("near_street", side_x0, ry, posts[-1] - side_x0, 2.4, "#8A6B4E")
            c.rect("near_street", side_x0, ry + 0.3, posts[-1] - side_x0, 0.7, "#A88A6A", a=0.45)
        for px in posts:
            c.rect("near_street", px - 2.2, gy - 22, 4.4, 24, "#684F3A", rx=0.6)
            c.rect("near_street", px - 1.9, gy - 21, 1.2, 22, "#92745A", a=0.42)
        for sx_w in range(side_x0 - 4, posts[-1] + 6, 12):
            c.ellipse("ground_surface", sx_w + 5, gy - 2.5, 5.8, 3.4, "#8E877C" if (sx_w // 12) % 2 == 0 else "#756F66")
            c.ellipse("ground_surface", sx_w + 7, gy - 6.0, 4.6, 2.4, "#9E978C")
            if (sx_w // 12) % 3 == 0:
                c.ellipse("ground_surface", sx_w + 4, gy - 5.2, 2.2, 1.1, "#6C824C", a=0.72)  # mossy lichen

    # Golden cylindrical rolled hay bales resting cleanly in pasture corners
    _rolled_hay_bale(c, 582, gy + 12, 0.88)
    _rolled_hay_bale(c, 616, gy + 14, 0.78)
    _rolled_hay_bale(c, 692, gy + 12, 0.86)

    # Sculpted botanical Bezier Vermont sugar maples (w/ sap buckets!) & white-bark birches
    _autumn_tree(c, 12, gy + 2, 130, 34, 30, ("#6E2422", "#A83A2E", "#D65A38", "#F4944E"), 2)
    _autumn_tree(c, 226, gy + 2, 118, 32, 28, ("#7C441A", "#C46E26", "#E89A34", "#FCD264"), 5, sap_bucket=True)
    _autumn_tree(c, 396, gy + 2, 110, 22, 26, ("#8C621E", "#C89828", "#EAC042", "#FDE078"), 9, birch=True)
    _autumn_tree(c, 548, gy + 2, 112, 22, 28, ("#7A2622", "#B83C30", "#DE643A", "#F69E54"), 4, birch=True)
    _autumn_tree(c, 656, gy + 2, 122, 34, 30, ("#6E2422", "#A8382E", "#D65838", "#F4924A"), 8, sap_bucket=True)
    _autumn_tree(c, 944, gy + 2, 132, 34, 32, ("#7C441A", "#C46E26", "#E89A34", "#FCD264"), 11)

    # Brass New England village lamp-posts w/ glowing conical ground pools + red mailbox!
    for lx_v in (418, 518, 722):
        c.rect("near_street", lx_v - 1.5, gy - 44, 3.0, 46, "#2E3A36")
        c.ellipse("near_street", lx_v, gy - 46, 4.0, 4.6, "#FFF4CE")
        c.glow_halo(lx_v, gy - 46, 22, "#FFE6A0", "#E88E38", 0.68)
        c.ellipse("lit_night", lx_v, gy - 46, 3.2, 3.8, "#FFFCE6", a=0.98)
        c.ellipse("lit_night", lx_v, gy + 12, 34, 7.5, grad=rad_grad(lx_v, gy + 12, 34, "#FFDC94", "#E88E38", 0.24, 0.0))
    c.rect("near_street", 704, gy - 22, 2.2, 24, "#6E523C")
    c.rect("near_street", 701, gy - 28, 10.2, 6.4, "#C23B32", rx=2.2)
    c.rect("near_street", 708.2, gy - 30.5, 1.2, 3.8, "#FAF2E4")

    # Classic Adirondack chair resting cleanly on farmhouse side lawn!
    acx = 754.0
    c.poly("near_street", [(acx - 6, gy - 12), (acx - 1, gy - 13), (acx + 2, gy - 3), (acx - 4, gy - 2)], "#B44636")
    c.rect("near_street", acx - 4, gy - 5, 11, 2.4, "#9A3A2C")
    c.rect("near_street", acx + 5, gy - 5, 2.0, 5.5, "#7E2E22")
    c.rect("near_street", acx - 5, gy - 2, 2.0, 2.5, "#7E2E22")
    # Meadow grass tufts, drifting autumn leaves in air & natural hash-scattered fallen maple leaves!
    for gx_t, gy_t in [(236, gy + 10), (562, gy + 13), (636, gy + 12), (676, gy + 14), (728, gy + 11), (376, gy + 12)]:
        for ang_t in (-4, 0, 4):
            c.poly("ground_surface", [(gx_t, gy_t), (gx_t + ang_t, gy_t - 7.5), (gx_t + ang_t * 0.4 + 1.4, gy_t)], "#5E7238")
    for i in range(18):
        fx_a = 120.0 + _pseudo(i, 11.3) * 760.0
        fy_a = 94.0 + _pseudo(i, 13.7) * 116.0
        c.ellipse("near_street", fx_a, fy_a, 2.1, 1.0, ["#C84232", "#E88A30", "#F2BE46"][i % 3], a=0.72)
    for i in range(118):
        lx_l = 12.0 + _pseudo(i, 17.9) * 936.0
        ly_l = gy + 9.0 + _pseudo(i, 23.1) * 68.0
        c.ellipse("ground_surface", lx_l, ly_l, 2.5, 1.3, ["#C84232", "#E68A32", "#F2BE46", "#A63228"][i % 4], a=0.82)
    # Warm grass blade tufts tucked along the stone curbing edge & goldenrod blooms
    for ci_g in range(36):
        gx_c = 18.0 + _pseudo(ci_g, 19.3) * 924.0
        c.poly("ground_surface", [(gx_c - 1.5, gy + 15), (gx_c, gy + 9.5), (gx_c + 1.5, gy + 15)], "#5E7238", a=0.78)
        if ci_g % 4 == 0:
            c.ellipse("ground_surface", gx_c, gy + 9.0, 1.6, 1.8, "#E8BA3E", a=0.86)
    for lx_g in (98, 472, 826):
        c.ellipse("lit_night", lx_g, gy + 10, 58, 10, grad=rad_grad(lx_g, gy + 10, 58, "#FFDC94", "#E88E38", 0.24, 0.0))
    for px_sp in (54, 148, 780, 874):
        c.ellipse("lit_night", px_sp, gy + 18, 22, 4.5, grad=rad_grad(px_sp, gy + 18, 22, "#FFE4A6", "#E88E38", 0.20, 0.0))


def build_stowe() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/vermont/stowe",
        name="Stowe",
        subtitle="Vermont Green Mountains · Mt. Mansfield, Stowe Church, Red Covered Bridge & Sugar Maples",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_mt_mansfield(c)
    _draw_church_and_covered_bridge(c)
    _draw_general_store_and_farmhouse(c)
    _draw_village_lane_fences_and_maples(c)
    return c.to_scene_dict()
