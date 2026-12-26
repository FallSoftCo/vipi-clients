"""#121 London · Southwark — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x The Shard, Borough Market & Globe (shard-03):
  - Luminous London Bridge twilight sky (slate-indigo -> warm amber-rose
    horizon glow), cumulus banks, cirrus streaks, crescent moon & 30 stars
  - Hero landmark: Soaring faceted glass-shard pyramid of THE SHARD piercing
    into the dusk sky with diagonal sunset/slate facets & jagged open crown
  - Flanking Southwark landmarks: Southwark Cathedral limestone Gothic spire
    & Shakespeare's Globe inspired curved timber-and-thatch playhouse
  - Street-level Borough Market: iconic forest-green Victorian cast-iron &
    glass canopy arching over glowing artisan food-hall stalls
  - Flanking Victorian Southwark brick warehouse & cozy bakery/pub facades
  - Foreground: Heirloom produce crates (tomatoes, lemons, greens, bread),
    striped market awnings, festoon bulbs, bollards & cobbled lane
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_shard(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1B2948", "#EEAA80", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        56,
        PLACE_VB_W,
        140,
        grad=lin_grad(0, 56, 0, 196, "#A86678", "#FFE0A8", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        124,
        244,
        104,
        grad=rad_grad(480, 124, 244, "#FFF2CE", "#D88062", 0.44, 0.0),
    )
    c.cirrus_streak(188, 22, 178, 2.8, "#FFE4C8", 0.24)
    c.cirrus_streak(736, 18, 184, 3.0, "#ECC2D4", 0.26)
    c.cumulus_bank(312, 42, 146, 13, "#5C608A", "#C28694", "#F8D6B2", a=0.38, seed=34)
    c.cumulus_bank(674, 38, 160, 14, "#50567E", "#B67C8C", "#F4CAA6", a=0.38, seed=58)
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
        sx = 22 + ((i * 229 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Distant Southwark Cathedral Gothic stone tower & spire (left mid)
    cx_cat = 318.0
    c.rect("far_horizon", cx_cat - 16, 118, 32, 68, "#C6B89E", a=0.86)
    c.poly("far_horizon", [(cx_cat - 12, 118), (cx_cat, 68), (cx_cat + 12, 118)], "#8E8476", a=0.88)
    for px_c in (cx_cat - 17, cx_cat + 11):
        c.poly("far_horizon", [(px_c, 118), (px_c + 3, 102), (px_c + 6, 118)], "#EAE0CC", a=0.88)
    for wy_c in (128, 146):
        c.rect("far_horizon", cx_cat - 8, wy_c, 5.2, 12, "#2E3642")
        c.rect("far_horizon", cx_cat + 2.8, wy_c, 5.2, 12, "#2E3642")

    # Shakespeare's Globe inspired curved timber-and-thatch playhouse (right mid)
    gx_gl = 646.0
    c.rect("far_horizon", gx_gl - 40, 140, 80, 46, "#ECE6D8", a=0.90)
    c.poly("far_horizon", [(gx_gl - 44, 140), (gx_gl - 28, 124), (gx_gl + 28, 124), (gx_gl + 44, 140)], "#9A7E56", a=0.92)
    # Dark oak half-timber vertical & horizontal grid + thatch reed ribs framing white lime plaster
    for rx_t in range(int(gx_gl - 36), int(gx_gl + 40), 8):
        c.poly("far_horizon", [(rx_t, 140), (rx_t + (gx_gl - rx_t) * 0.25, 124), (rx_t + (gx_gl - rx_t) * 0.25 + 1.8, 124), (rx_t + 1.8, 140)], "#B89A6C", a=0.45)
    for tx_g in range(int(gx_gl - 34), int(gx_gl + 38), 11):
        c.rect("far_horizon", tx_g, 140, 2.2, 46, "#342820", a=0.82)
    for ty_g in (154, 168):
        c.rect("far_horizon", gx_gl - 40, ty_g, 80, 2.0, "#342820", a=0.82)
    for wy_gl in range(int(gx_gl - 28), int(gx_gl + 28), 22):
        c.rect("far_horizon", wy_gl, 146, 5.2, 6.2, "#2C2420")
        c.rect("lit_night", wy_gl + 0.8, 146.8, 3.6, 4.6, "#FFE29C", a=0.72)

    # HERO LANDMARK: THE SHARD soaring high into the twilight sky (cx=480, y=6..186!)
    sx = 480.0
    # Left sunlit glass shard facet
    c.poly("mid_landmark", [(sx - 34, 186), (sx - 6, 12), (sx - 1, 14), (sx - 1, 186)], grad=lin_grad(sx - 34, 12, sx, 186, "#E0EEF4", "#6086A2"))
    # Right cool shaded glass shard facet
    c.poly("mid_landmark", [(sx - 1, 186), (sx - 1, 18), (sx + 6, 8), (sx + 34, 186)], grad=lin_grad(sx, 8, sx + 34, 186, "#8EB2C6", "#2C4C6A"))
    # Signature stepped diagonal outer glass shard wing plates catching sunset rose/gold!
    c.poly("mid_landmark", [(sx - 34, 186), (sx - 20, 92), (sx - 16, 98), (sx - 26, 186)], "#F6CEA8", a=0.55)
    c.poly("mid_landmark", [(sx + 34, 186), (sx + 18, 86), (sx + 14, 94), (sx + 26, 186)], "#4C7696", a=0.65)
    c.poly("mid_landmark", [(sx - 2, 16), (sx + 2, 6), (sx + 4, 22), (sx - 2, 24)], "#F4E8DC", a=0.80)
    # Subtle horizontal glass curtain-wall floor bands & glittering twilight office lights
    for fy_s in range(24, 180, 6):
        half_w = 2.0 + ((fy_s - 8) / 178.0) * 31.0
        c.rect("mid_landmark", sx - half_w, fy_s, half_w * 2, 0.9, "#1E3852", a=0.35)
        for col_f in range(-3, 4):
            # Stop glowing office windows cleanly above the curved Borough Market green canopy roof!
            if fy_s <= 138 and (fy_s + col_f * 7) % 2 == 0:
                wx_s = sx + col_f * (half_w * 0.25)
                c.rect("lit_night", wx_s, fy_s + 1.2, 3.0, 3.6, "#FFE6A8", a=0.56)
    # Summit aviation beacon glow at Blue Hour
    c.ellipse("lit_night", sx, 8, 2.2, 2.2, "#FF6C76", a=0.92)
    c.glow_halo(sx, 8, 12, "#FF8892", "#C84254", 0.30)


def _draw_borough_market_canopy(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Deep shadowed interior food hall beneath Borough Market Victorian iron-and-glass shed
    c.rect("mid_water", 222, 168, 516, 64, grad=lin_grad(222, 168, 222, 232, "#2B3238", "#181C22"))
    # Iconic forest-green Borough Market Art Deco/Victorian curved iron truss canopy!
    c.path("mid_landmark", "M222,172Q480,126,738,172L738,184L222,184Z", "#264E44")
    # Glowing frosted glass arched roof lights underneath the green truss
    for ai, ax_b in enumerate((296, 418, 540, 662)):
        c.path("mid_landmark", f"M{ax_b - 52},184Q{ax_b},148,{ax_b + 52},184Z", "#1D3B34")
        c.path("mid_landmark", f"M{ax_b - 44},184Q{ax_b},156,{ax_b + 44},184Z", "#8AA8A0", a=0.42)
        c.path("lit_night", f"M{ax_b - 42},184Q{ax_b},158,{ax_b + 42},184Z", "#FFE2A2", a=0.42)
        # Cast-iron market columns anchoring to ground
        c.rect("near_street", ax_b - 56, 174, 5.2, gy - 174, "#1F4038")
        c.rect("near_street", ax_b - 58, 172, 9.2, 3.0, "#3E6B5E")
    c.rect("near_street", 714, 174, 5.2, gy - 174, "#1F4038")
    # Horizontal green fascia frieze with delicate gold trim & Borough Market iron truss ribs
    for rib_x in range(236, 728, 22):
        c.rect("near_street", rib_x, 152, 2.0, 26, "#3A6B5E", a=0.55)
    c.rect("near_street", 220, 176, 520, 9.5, "#1E4239")
    c.rect("near_street", 220, 175, 520, 1.8, "#D8B45E")
    c.rect("near_street", 220, 184.5, 520, 1.6, "#D8B45E")
    # Decorative wrought-iron truss rosettes & glowing market hall pendant lamps
    for lx_m in (268, 356, 444, 532, 620, 700):
        c.ellipse("near_street", lx_m, 180.2, 2.6, 2.6, "#D8B45E")
        c.ellipse("near_street", lx_m, 190, 2.8, 2.8, "#FFF4C4")
        c.ellipse("lit_night", lx_m, 190, 3.2, 3.2, "#FFE6A2", a=0.92)
        c.glow_halo(lx_m, 190, 11, "#FFE090", "#E89642", 0.26)


def _draw_southwark_bricks_and_stalls(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT: Victorian Southwark Red-Brick Warehouse & Artisan Bakery (x=6..218)
    lx, lw, ltop = 6.0, 212.0, 74.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#9E4C3E", "#6E322A"))
    for bi in range(68):
        c.rect("mid_architecture", lx + 6 + ((bi * 29) % 198), ltop + 8 + ((bi * 13) % 80), 6.2, 2.2, "#BA6652" if bi % 2 else "#52241E", a=0.34)
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#EFE6D4", "#FFFDF4", "#7C6E60")
    for wy_l in (ltop + 16, ltop + 56):
        for wx_l in (lx + 20, lx + 86, lx + 150):
            c.rect("mid_architecture", wx_l - 2, wy_l - 2, 40, 32, "#EFE6D4")
            c.rect("mid_architecture", wx_l, wy_l, 36, 28, "#22303C")
            c.rect("lit_night", wx_l + 1.4, wy_l + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_l + 17.2, wy_l, 1.5, 28, "#362822")
                c.rect(ln, wx_l, wy_l + 13, 36, 1.3, "#362822")
    c.rect("mid_architecture", lx + 8, gy - 58, lw - 16, 58, "#285046")
    c.rect("mid_architecture", lx + 14, gy - 50, lw - 28, 36, "#543E2E")
    c.rect("lit_night", lx + 14, gy - 50, lw - 28, 36, "#FFD888", a=0.80)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#1C3A32")
        for li_b, lc in enumerate(["#E2A44C", "#CE8438", "#F0C86E", "#BA7030", "#E8AE52"]):
            c.ellipse(ln, lx + 30 + li_b * 21, gy - 22, 6.8, 4.2, lc)
        c.rect(ln, lx + 142, gy - 46, 30, 32, "#1C3A32")
        c.rect(ln, lx + 148, gy - 42, 18, 16, "#FFE6A4", a=0.88)
    for lp_x in (lx + 40, lx + 86, lx + 124):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 4, gy - 72, lw - 8, 14, 10, "#285046", "#F8F2E4", "#142420")

    # RIGHT: Cream-brick Southwark Hop Exchange & Pub / Cheese Shop (x=742..954)
    rx, rw, rtop = 742.0, 212.0, 76.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#C8AE86", "#967C58"))
    for bi in range(64):
        c.rect("mid_architecture", rx + 6 + ((bi * 29) % 198), rtop + 8 + ((bi * 13) % 80), 6.2, 2.2, "#E0C69E" if bi % 2 else "#786042", a=0.34)
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#F4E8D2", "#FFFDF4", "#7C624A")
    for wy_r in (rtop + 16, rtop + 56):
        for wx_r in (rx + 20, rx + 86, rx + 150):
            c.rect("mid_architecture", wx_r - 2, wy_r - 2, 40, 32, "#F4E8D2")
            c.rect("mid_architecture", wx_r, wy_r, 36, 28, "#22303C")
            c.rect("lit_night", wx_r + 1.4, wy_r + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_r + 17.2, wy_r, 1.5, 28, "#362822")
                c.rect(ln, wx_r, wy_r + 13, 36, 1.3, "#362822")
    c.rect("mid_architecture", rx + 8, gy - 58, rw - 16, 58, "#7C2A32")
    c.rect("mid_architecture", rx + 14, gy - 50, rw - 28, 36, "#544032")
    c.rect("lit_night", rx + 14, gy - 50, rw - 28, 36, "#FFD888", a=0.80)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#541A20")
        for ci_w in range(4):
            c.ellipse(ln, rx + 34 + ci_w * 24, gy - 23, 8.2, 4.4, "#F2CE6C" if ci_w % 2 else "#E2A648")
        c.rect(ln, rx + 142, gy - 46, 30, 32, "#541A20")
        c.rect(ln, rx + 148, gy - 42, 18, 16, "#FFE6A4", a=0.88)
    for lp_x in (rx + 40, rx + 86, rx + 124):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 4, gy - 72, rw - 8, 14, 10, "#7C2A32", "#FAF4EA", "#1E1214")

    # Overflowing Borough Market produce stalls with tomatoes, lemons, greens & bread!
    for sx_m, c_a, c_b, prod_cols in [
        (254, "#245C52", "#F8F2E2", ["#D83E38", "#F2C438", "#4A8848", "#E87A38", "#D83E38"]),
        (442, "#8E323C", "#F8F2E2", ["#E8AE52", "#D68A40", "#F2CE74", "#C87234", "#E8AE52"]),
        (626, "#1F3C62", "#F8F2E2", ["#4A8848", "#F2C438", "#D83E38", "#9C5496", "#4A8848"]),
    ]:
        c.rect("near_street", sx_m, gy - 34, 2.8, 34, "#4A3628")
        c.rect("near_street", sx_m + 68, gy - 34, 2.8, 34, "#4A3628")
        c.rect("near_street", sx_m + 3, gy - 18, 65, 18, "#724C34")
        c.rect("near_street", sx_m + 3, gy - 20, 65, 2.6, "#CAA87A")
        for gi, pc in enumerate(prod_cols):
            cx_p = sx_m + 10 + gi * 11.5
            c.rect("near_street", cx_p - 4.2, gy - 24, 8.4, 4.5, "#9E7048")
            c.ellipse("near_street", cx_p - 1.5, gy - 25.5, 2.8, 2.6, pc)
            c.ellipse("near_street", cx_p + 1.8, gy - 25.5, 2.6, 2.4, pc)
        c.scalloped_awning("near_street", sx_m - 3, gy - 44, 77, 11, 6, c_a, c_b, "#1E1618")

    # Warm festoon string lights arcing across Borough Market
    for bi in range(17):
        t = bi / 16.0
        bx_f = 236 + t * 488
        by_f = gy - 50 + math.sin(t * math.pi) * 8.0
        c.ellipse("near_street", bx_f, by_f, 1.8, 1.8, "#FFF2C4")
        c.ellipse("lit_night", bx_f, by_f, 2.2, 2.2, "#FFE498", a=0.94)
        c.glow_halo(bx_f, by_f, 7, "#FFD884", "#E68E40", 0.22)

    # Cobblestone Borough Market lane & warm puddle glow
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#948C86", "#5E5854"))
    stone_cols = ["#A49C96", "#827A74", "#B2AAA2", "#726A64"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 22 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 9
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F0EAE2", a=0.22)
            x_cur += w
            idx += 1
    for px_w, pw_w, py_w in [(352, 48, gy + 28), (598, 52, gy + 36)]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.0, "#FFD888", a=0.18)
    for i in range(480):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F4EEE6" if i % 2 else "#383430", a=0.20)


def build_southwark() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/london/southwark",
        "Southwark",
        "The Shard · Borough Market · Cathedral · Globe",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_shard(c)
    _draw_borough_market_canopy(c)
    _draw_southwark_bricks_and_stalls(c)
    return c.to_scene_dict()
