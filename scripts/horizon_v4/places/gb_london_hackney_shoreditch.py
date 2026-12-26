"""#118 London · Hackney · Shoreditch — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Brick Lane, Overground & Murals (shard-03):
  - Electric East London dusk sky (indigo zenith -> warm plum-magenta &
    amber glow), cumulus banks, cirrus streaks, crescent moon & 30 stars
  - Far horizon: Modern Shoreditch/City glass towers & soaring Truman Brewery
    inspired brick chimney stack with glowing terracotta rim
  - Hero centerpiece: Riveted dark-slate London Overground steel viaduct arch
    spanning Brick Lane with a sleek orange-and-white Overground train gliding
    above glowing street-level market arches
  - Iconic flanking Shoreditch warehouse loft blocks: vibrant multi-layered
    geometric street-art mural wall (coral, teal, mustard & cobalt ribbons!),
    industrial steel-grid loft windows, warm glowing specialty espresso bar,
    vintage denim/vinyl shopfront & brick pilasters
  - Foreground: Classic glowing black-and-amber neon sign bar, striped Brick
    Lane food-truck / pop-up stalls, festoon string bulbs, black iron bollard
    posts & rain-slick Victorian cobble lane reflecting neon & amber pools
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_truman_skyline(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#182240", "#EC987C", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        56,
        PLACE_VB_W,
        140,
        grad=lin_grad(0, 56, 0, 196, "#9C4E74", "#FFD29E", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        244,
        104,
        grad=rad_grad(480, 126, 244, "#FFF0CC", "#D27062", 0.44, 0.0),
    )
    c.cirrus_streak(188, 22, 178, 2.8, "#FFE2CC", 0.24)
    c.cirrus_streak(736, 18, 184, 3.0, "#EAC0D8", 0.26)
    c.cumulus_bank(312, 42, 146, 13, "#565082", "#BC7490", "#F6CCA8", a=0.38, seed=31)
    c.cumulus_bank(674, 38, 160, 14, "#4C4678", "#AE6A86", "#F2C0A0", a=0.38, seed=55)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 16, "#FFF2C8", "#E6B478", 0.26)
    for i in range(30):
        sx = 22 + ((i * 233 + (i % 5) * 41 + 19) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 21 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Distant Shoreditch & Liverpool Street modern skyline silhouettes with glowing office bands
    for bx_s, bw_s, bh_s in [(248, 28, 72), (280, 22, 92), (306, 26, 58), (628, 24, 66), (656, 30, 84), (690, 26, 54)]:
        c.rect("far_horizon", bx_s, 186 - bh_s, bw_s, bh_s, "#464C64", a=0.72)
        c.rect("far_horizon", bx_s, 186 - bh_s, bw_s, 2.2, "#8896AE", a=0.55)
        for wy_s in range(194 - bh_s, 152, 8):
            c.rect("far_horizon", bx_s + 2.5, wy_s, bw_s - 5, 1.4, "#2C3448", a=0.50)
            for wx_s in range(int(bx_s + 4), int(bx_s + bw_s - 4), 7):
                if (wx_s + wy_s) % 2 == 0:
                    c.rect("lit_night", wx_s, wy_s, 3.0, 3.6, "#FFE2A2", a=0.45)

    # Iconic Truman Brewery tall tapered brick chimney stack rising at x=468..492
    cx_ch = 480.0
    c.poly("far_horizon", [(cx_ch - 14, 152), (cx_ch - 8, 42), (cx_ch + 8, 42), (cx_ch + 14, 152)], grad=lin_grad(cx_ch - 14, 42, cx_ch + 14, 42, "#A85240", "#6C322A"))
    c.rect("far_horizon", cx_ch - 10, 38, 20, 5.2, "#C26A54")
    c.rect("far_horizon", cx_ch - 11.5, 34, 23, 3.6, "#7A3A30")
    c.rect("far_horizon", cx_ch - 9.5, 48, 19, 2.2, "#F2E2CC", a=0.72)
    c.rect("far_horizon", cx_ch - 11.2, 68, 22.4, 2.0, "#F2E2CC", a=0.65)
    # Brick Truman Brewery gabled warehouse shoulder behind Overground
    c.rect("far_horizon", 374, 108, 192, 48, "#7C3E36", a=0.88)
    for gi in range(4):
        gx_w = 392 + gi * 44
        c.rect("far_horizon", gx_w, 118, 26, 20, "#2C3440")
        c.rect("lit_night", gx_w + 1.5, 119.5, 23, 17, "#FFD888", a=0.62)


def _draw_overground_viaduct_and_train(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Deep East London shadowed roadway/arch backdrop beneath viaduct
    c.rect("mid_water", 224, 184, 512, 48, grad=lin_grad(224, 184, 224, 232, "#2B2D36", "#1A1C22"))

    # Riveted Victorian brick viaduct piers & arches supporting Overground tracks
    c.rect("mid_landmark", 224, 152, 512, 80, grad=lin_grad(224, 152, 224, 232, "#6E3A34", "#3E2220"))
    # Weathered Victorian viaduct brickwork courses & pier relief flecks
    for bi_v in range(96):
        c.rect("mid_landmark", 230 + ((bi_v * 31) % 496), 156 + ((bi_v * 11) % 68), 7.2, 2.4, "#8E4F46" if bi_v % 2 else "#4A2422", a=0.38)
    for ai, ax_v in enumerate((296, 418, 540, 662)):
        # Sculpted radial voussoir arch ring & stone keystone
        for vi in range(11):
            ang = math.pi * (0.06 + vi * 0.88 / 10.0)
            vx_r = ax_v + 44.5 * math.cos(ang)
            vy_r = gy - (gy - 163) * math.sin(ang)
            c.ellipse("mid_landmark", vx_r, vy_r, 4.4, 3.4, "#C27E66" if vi % 2 else "#9E5C4A", a=0.78)
        c.rect("mid_landmark", ax_v - 4.0, 159.5, 8.0, 6.2, "#E0D2BE", a=0.86)
        c.path("mid_landmark", f"M{ax_v - 44},{gy}Q{ax_v},164,{ax_v + 44},{gy}Z", "#26242C")
        # Illuminated indie popup shop / espresso arches glowing warmly inside viaduct!
        c.rect("mid_landmark", ax_v - 28, gy - 32, 56, 32, "#382E2A")
        c.rect("lit_night", ax_v - 24, gy - 28, 48, 24, ["#FFD888", "#9AE2DE", "#F6B4C8", "#FFE2A2"][ai], a=0.72)
        for ln in ("mid_landmark", "lit_night"):
            c.rect(ln, ax_v - 1.2, gy - 28, 2.4, 28, "#28242A")
            c.rect(ln, ax_v - 24, gy - 16, 48, 1.5, "#28242A")
    # Riveted dark-slate steel girder deck spanning Brick Lane
    c.rect("near_street", 224, 144, 512, 16, "#2E363E")
    c.rect("near_street", 224, 142, 512, 2.8, "#6E7A86")
    c.rect("near_street", 224, 158, 512, 2.4, "#1C2228")
    for rv in range(236, 730, 18):
        c.ellipse("near_street", rv, 151, 1.4, 1.4, "#54606C")

    # Iconic London Overground train (white body + vivid tangerine-orange stripe & blue doors!)
    tx_t, ty_t = 342.0, 120.0
    for ci in range(3):
        cx_c = tx_t + ci * 92
        c.rect("near_street", cx_c, ty_t, 88, 22, "#F2F0EC", rx=3.0)
        c.rect("near_street", cx_c + 1, ty_t + 13.5, 86, 4.8, "#EA6A22")
        c.rect("near_street", cx_c, ty_t + 19.5, 88, 2.5, "#283038")
        # Crisp glowing carriage windows + blue Overground double doors
        for wi in (8, 36, 62):
            c.rect("near_street", cx_c + wi, ty_t + 4.2, 16, 7.6, "#263440", rx=1.0)
            c.rect("lit_night", cx_c + wi + 1.0, ty_t + 5.0, 14, 6.0, "#FFE6A8", a=0.88)
        for dx_d in (26, 52):
            c.rect("near_street", cx_c + dx_d, ty_t + 4.2, 8.2, 14.0, "#1D4D88", rx=0.8)
            c.rect("near_street", cx_c + dx_d + 1.4, ty_t + 5.6, 5.4, 5.0, "#263440")
            c.rect("lit_night", cx_c + dx_d + 2.0, ty_t + 6.2, 4.2, 3.8, "#FFE6A8", a=0.84)
        if ci < 2:
            c.rect("near_street", cx_c + 88, ty_t + 3, 4.0, 17, "#24262A")
    # Glowing headlight cone facing right along elevated tracks
    c.ellipse("lit_night", tx_t + 271, ty_t + 14.5, 2.2, 2.2, "#FFF6C8", a=0.96)
    c.poly("lit_night", [(tx_t + 272, ty_t + 13), (tx_t + 318, ty_t + 8), (tx_t + 318, ty_t + 22), (tx_t + 272, ty_t + 17)], "#FFE8A8", a=0.22)


def _draw_warehouse_lofts_and_murals(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT: Shoreditch Red-Brick Warehouse Loft + Giant Vibrant Geometric Mural & Espresso Bar
    lx, lw, ltop = 6.0, 218.0, 68.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#8C4236", "#582824"))
    for bi in range(68):
        c.rect("mid_architecture", lx + 6 + ((bi * 29) % 204), ltop + 8 + ((bi * 13) % 86), 6.2, 2.2, "#A65A48" if bi % 2 else "#421D1A", a=0.34)
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#38363A", "#56545A", "#1E1C20")
    # Industrial steel-grid Crittall loft windows (left 2 columns)
    for wy_l in (ltop + 16, ltop + 56):
        for wx_l in (lx + 16, lx + 82):
            c.rect("mid_architecture", wx_l - 2, wy_l - 2, 46, 30, "#242A30")
            c.rect("mid_architecture", wx_l, wy_l, 42, 26, "#1E2A34")
            c.rect("lit_night", wx_l + 1.2, wy_l + 1.2, 39.6, 23.6, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                for dv_x in (wx_l + 13.5, wx_l + 27.5):
                    c.rect(ln, dv_x, wy_l, 1.3, 26, "#242A30")
                c.rect(ln, wx_l, wy_l + 12.5, 42, 1.2, "#242A30")
    # Iconic vibrant Shoreditch street-art mural painted across right flank (x=144..220)
    mx_0, my_0, mw_0, mh_0 = lx + 138, ltop + 14, 74.0, 82.0
    c.rect("mid_architecture", mx_0, my_0, mw_0, mh_0, "#1E3248")
    c.ellipse("mid_architecture", mx_0 + 36, my_0 + 28, 28, 24, "#F0644E")
    c.poly("mid_architecture", [(mx_0, my_0 + 58), (mx_0 + 44, my_0 + 22), (mx_0 + mw_0, my_0 + 48), (mx_0 + mw_0, my_0 + mh_0), (mx_0, my_0 + mh_0)], "#289C9E")
    c.poly("mid_architecture", [(mx_0 + 18, my_0 + mh_0), (mx_0 + 54, my_0 + 36), (mx_0 + mw_0, my_0 + 62), (mx_0 + mw_0, my_0 + mh_0)], "#F2C448")
    c.ellipse("mid_architecture", mx_0 + 22, my_0 + 24, 10, 10, "#FAF2E2")
    c.ellipse("mid_architecture", mx_0 + 52, my_0 + 60, 11, 11, "#D84268")
    # Playful halftone spray dots & micro triangles across Shoreditch mural
    for di in range(18):
        c.ellipse("mid_architecture", mx_0 + 8 + ((di * 19) % 58), my_0 + 8 + ((di * 13) % 68), 2.1, 2.1, "#FFF6DE" if di % 2 else "#1C2E42", a=0.55)
    # Ground-floor dark-steel Coffee Roastery & neon accent strip
    c.rect("mid_architecture", lx + 8, gy - 58, lw - 16, 58, "#1E2228")
    c.rect("mid_architecture", lx + 14, gy - 50, lw - 28, 36, "#4A3628")
    c.rect("lit_night", lx + 14, gy - 50, lw - 28, 36, "#FFD888", a=0.82)
    c.rect("mid_architecture", lx + 16, gy - 56, 86, 3.2, "#46E0DC")
    c.rect("lit_night", lx + 16, gy - 56, 86, 3.2, "#8CF8F4", a=0.92)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#181C20")
        for ci_m in range(4):
            c.rect(ln, lx + 26 + ci_m * 22, gy - 26, 8.2, 9.6, ["#F2ECE2", "#E85C4E", "#2C6E76", "#F0BE48"][ci_m], rx=1.2)
        c.rect(ln, lx + 146, gy - 46, 30, 32, "#24282E")
        c.rect(ln, lx + 152, gy - 42, 18, 16, "#FFE6A4", a=0.88)
    for lp_x in (lx + 42, lx + 88, lx + 128):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 4, gy - 72, lw - 8, 14, 10, "#242A32", "#F2E6D2", "#121418")

    # RIGHT: Brick Lane Warehouse Gallery, Bold Mural & Vintage Shop (x=736..954)
    rx, rw, rtop = 736.0, 218.0, 70.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#384654", "#222C36"))
    for fi in range(60):
        c.rect("mid_architecture", rx + 6 + ((fi * 29) % 204), rtop + 8 + ((fi * 17) % 92), 5.2, 1.8, "#586A7A" if fi % 2 else "#1A222A", a=0.34)
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#A85642", "#C47058", "#201818")
    # Colorful geometric diagonal street-art mural on left bay
    rmx, rmy, rmw, rmh = rx + 8, rtop + 14, 72.0, 82.0
    c.rect("mid_architecture", rmx, rmy, rmw, rmh, "#2C1E3E")
    c.poly("mid_architecture", [(rmx, rmy + 22), (rmx + rmw, rmy), (rmx + rmw, rmy + 36), (rmx, rmy + 58)], "#E85478")
    c.poly("mid_architecture", [(rmx, rmy + 54), (rmx + rmw, rmy + 30), (rmx + rmw, rmy + 66), (rmx, rmy + rmh)], "#F2A842")
    c.ellipse("mid_architecture", rmx + 38, rmy + 42, 16, 16, "#46D6D2")
    c.ellipse("mid_architecture", rmx + 38, rmy + 42, 7.5, 7.5, "#FFF4DE")
    for di in range(16):
        c.ellipse("mid_architecture", rmx + 8 + ((di * 17) % 56), rmy + 8 + ((di * 13) % 68), 2.0, 2.0, "#FFF6DE" if di % 2 else "#221632", a=0.55)
    # Right steel-grid loft studio windows
    for wy_r in (rtop + 16, rtop + 56):
        for wx_r in (rx + 92, rx + 154):
            c.rect("mid_architecture", wx_r - 2, wy_r - 2, 46, 30, "#1E2228")
            c.rect("mid_architecture", wx_r, wy_r, 42, 26, "#1E2A34")
            c.rect("lit_night", wx_r + 1.2, wy_r + 1.2, 39.6, 23.6, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                for dv_x in (wx_r + 13.5, wx_r + 27.5):
                    c.rect(ln, dv_x, wy_r, 1.3, 26, "#1E2228")
                c.rect(ln, wx_r, wy_r + 12.5, 42, 1.2, "#1E2228")
    # Ground-floor vintage gallery & warm neon bar
    c.rect("mid_architecture", rx + 8, gy - 58, rw - 16, 58, "#7C2A3E")
    c.rect("mid_architecture", rx + 14, gy - 50, rw - 28, 36, "#4A362C")
    c.rect("lit_night", rx + 14, gy - 50, rw - 28, 36, "#FFD888", a=0.80)
    c.rect("mid_architecture", rx + 114, gy - 56, 86, 3.2, "#FF8EA6")
    c.rect("lit_night", rx + 114, gy - 56, 86, 3.2, "#FFB8C8", a=0.92)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#4C1A26")
        for bi in range(9):
            c.rect(ln, rx + 22 + bi * 11.5, gy - 32 + (bi % 2) * 2, 7.2, 16 - (bi % 2) * 2, ["#E85478", "#46C4C2", "#F2C448", "#8C6CC2"][bi % 4])
        c.rect(ln, rx + 148, gy - 46, 30, 32, "#4C1A26")
        c.rect(ln, rx + 154, gy - 42, 18, 16, "#FFE6A4", a=0.88)
    for lp_x in (rx + 42, rx + 88, rx + 128):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 4, gy - 72, rw - 8, 14, 10, "#7C2A3E", "#F8F2E4", "#1A1216")


def _draw_brick_lane_street(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Striped Brick Lane pop-up stalls + warm festoon string bulbs
    for sx_m, c_a, c_b in [(248, "#C43E46", "#F8F2E2"), (640, "#1C7A82", "#F8EED8")]:
        c.rect("near_street", sx_m, gy - 34, 2.8, 34, "#3A2C26")
        c.rect("near_street", sx_m + 66, gy - 34, 2.8, 34, "#3A2C26")
        c.rect("near_street", sx_m + 3, gy - 18, 63, 18, "#6A4632")
        c.rect("near_street", sx_m + 3, gy - 20, 63, 2.6, "#CAA87A")
        for gi in range(5):
            c.rect("near_street", sx_m + 8 + gi * 11, gy - 26, 7.2, 6.0, ["#F2A842", "#46C4C2", "#E85478", "#588C54", "#98588E"][gi])
        c.scalloped_awning("near_street", sx_m - 3, gy - 44, 75, 11, 6, c_a, c_b, "#1E1618")

    # Warm festoon bulbs arching cleanly across Brick Lane
    for bi in range(17):
        t = bi / 16.0
        bx_f = 232 + t * 496
        by_f = gy - 54 + math.sin(t * math.pi) * 10.0
        c.ellipse("near_street", bx_f, by_f, 1.8, 1.8, "#FFF2C4")
        c.ellipse("lit_night", bx_f, by_f, 2.2, 2.2, "#FFE498", a=0.94)
        c.glow_halo(bx_f, by_f, 7, "#FFD884", "#E68E40", 0.22)

    # Black cast-iron bollards & street lamps
    for blx in (346, 480, 614):
        c.rect("near_street", blx - 2.8, gy - 18, 5.6, 18, "#202428")
        c.ellipse("near_street", blx, gy - 18, 3.6, 2.6, "#2E3238")
    for lx in (346, 614):
        c.rect("near_street", lx - 1.6, 158, 3.2, gy - 158, "#1E262A")
        c.poly("near_street", [(lx - 4.4, 158), (lx - 2.8, 149), (lx + 2.8, 149), (lx + 4.4, 158)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 149), (lx, 144), (lx + 5.2, 149)], "#1E262A")
        c.ellipse("lit_night", lx, 154, 4.2, 4.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 154, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)

    # Rain-slick Victorian Brick Lane dark cobbles reflecting teal, coral & gold neon!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#6E6A70", "#424048"))
    stone_cols = ["#7E7A82", "#5E5A62", "#8E8A90", "#524E56"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 22 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 9
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#EAE6EA", a=0.22)
            x_cur += w
            idx += 1
    for px_w, pw_w, py_w, col_w in [
        (168, 54, gy + 28, "#46E0DC"),
        (360, 50, gy + 36, "#FFD888"),
        (600, 52, gy + 30, "#9AE2DE"),
        (788, 54, gy + 38, "#FF8EA6"),
    ]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.2, col_w, a=0.20)
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F0EAEE" if i % 2 else "#2A2830", a=0.22)


def build_shoreditch() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/london/hackney/shoreditch",
        "Shoreditch",
        "Overground Viaduct · Truman Chimney · Street Art · Brick Lane",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_truman_skyline(c)
    _draw_overground_viaduct_and_train(c)
    _draw_warehouse_lofts_and_murals(c)
    _draw_brick_lane_street(c)
    return c.to_scene_dict()
