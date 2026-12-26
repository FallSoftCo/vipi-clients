"""#162 South Africa · Cape Town — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Table Mountain, V&A Waterfront & Clock Tower (shard-04):
  - Crisp Atlantic golden-peach & cobalt-violet sunset sky, soaring Cape gulls,
    cumulus banks, crescent moon & 44 stars
  - Hero geology: Unmistakable monolithic flat-topped TABLE MOUNTAIN rising straight
    behind the city bowl with Devil's Peak (left) & Lion's Head (right) + tumbling
    white orographic "TABLECLOTH" cloud spilling gently over the cliff edge!
  - Iconic Victoria & Alfred Waterfront skyline:
      • Victorian crimson-brick CLOCK TOWER (1882) with white corner quoins & spire!
      • Towering illuminated white CAPE WHEEL Ferris wheel with delicate radiating
        spokes & glass passenger gondolas!
  - Gleaming Table Bay / Victoria Basin water with white sailing yacht & fishing
    trawler, harbour seawall bollards, rope coils & warm granite quay pavers!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_table_mountain(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1B2854", "#F8A66C", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#B25E74", "#FFE6B8", 0.0, 0.46))
    c.ellipse("sky_haze", 480, 130, 300, 118, grad=rad_grad(480, 130, 300, "#FFF6DA", "#DE7854", 0.52, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C8", 0.26)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for bx_s, by_s, sc in [(342, 48, 1.0), (362, 42, 0.82), (618, 46, 0.90), (640, 54, 0.78)]:
        c.path("sky_haze", f"M{bx_s - 6 * sc},{by_s}Q{bx_s - 2 * sc},{by_s - 4 * sc},{bx_s},{by_s - 1 * sc}Q{bx_s + 2 * sc},{by_s - 4 * sc},{bx_s + 6 * sc},{by_s}Q{bx_s + 2 * sc},{by_s - 1.5 * sc},{bx_s},{by_s + 1 * sc}Q{bx_s - 2 * sc},{by_s - 1.5 * sc},{bx_s - 6 * sc},{by_s}Z", "#2E2634", a=0.70)
    for i in range(44):
        sx = 18 + ((i * 233 + (i % 7) * 39 + 15) % 924)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        r = 1.35 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # HERO GEOLOGY: Devil's Peak (left), flat-topped TABLE MOUNTAIN (center), Lion's Head (right)!
    c.path(
        "far_horizon",
        "M0,180L106,136L164,74L214,82L262,102L308,68L644,68L694,108L762,118L808,66L846,84L908,136L960,154L960,210L0,210Z",
        grad=lin_grad(0, 66, 0, 198, "#6E6A82", "#3F465E"),
    )
    # Sunlit vertical granite buttresses & shadowed couloirs across Table Mountain cliff face!
    for gx_m, gw_m, col_m in [
        (316, 44, "#9A7E86"), (374, 38, "#4E4E68"), (424, 52, "#927A84"),
        (488, 36, "#4A4A64"), (538, 48, "#8C7680"), (598, 38, "#444660"),
    ]:
        c.poly("far_horizon", [(gx_m, 70), (gx_m + gw_m, 70), (gx_m + gw_m + 14, 178), (gx_m - 12, 178)], col_m, a=0.52)
    # Sunlit left slopes of Devil's Peak & Lion's Head
    c.poly("far_horizon", [(106, 136), (164, 74), (178, 128), (112, 180)], "#C8988C", a=0.38)
    c.poly("far_horizon", [(762, 118), (808, 66), (814, 122), (766, 176)], "#C8988C", a=0.38)
    # Fine geological sandstone cliff ledges across Table Mountain face
    for fi in range(74):
        fx_m = 296 + ((fi * 47) % 356)
        fy_m = 74 + ((fi * 17) % 92)
        c.rect("far_horizon", fx_m, fy_m, 14.0 + (fi % 3) * 4, 1.8, "#E8C6BA" if fi % 2 else "#34364C", a=0.28)
    # Cohesive sculpted "TABLECLOTH" orographic cloud draping off Table Mountain plateau (zero ellipse overlap!)
    c.path(
        "far_horizon",
        "M290,68Q310,56,348,58Q388,50,432,57Q484,48,536,56Q582,50,624,59Q652,58,668,68"
        "Q652,78,616,74Q582,82,542,76Q502,86,458,77Q412,86,370,76Q328,82,290,68Z",
        "#FFF6EE",
        a=0.90,
    )
    c.path(
        "far_horizon",
        "M308,68Q336,78,370,72Q412,82,458,73Q502,82,542,72Q582,78,616,71Q642,74,656,68"
        "Q646,79,614,76Q578,86,538,79Q496,90,454,81Q408,90,366,79Q328,85,308,68Z",
        "#C8B8C8",
        a=0.58,
    )

    # Low Cape Town City Bowl harbor buildings & waterfront embankment!
    for bx_s, bw_s, bh_s, bcol in [
        (206, 28, 38, "#D4BAA0"), (238, 22, 46, "#C4A892"), (264, 30, 34, "#B89A8A"),
        (602, 26, 40, "#CEB49A"), (632, 28, 48, "#BE9E8C"), (664, 24, 36, "#D8BEA2"),
        (692, 30, 42, "#BA9C88"), (726, 26, 34, "#C8AE98"),
    ]:
        c.rect("mid_landmark", bx_s, 180 - bh_s, bw_s, bh_s, bcol)
        for wy_s in range(180 - bh_s + 6, 174, 9):
            for wx_s in range(bx_s + 4, bx_s + bw_s - 6, 6):
                if (wx_s + wy_s) % 3 == 0:
                    c.rect("lit_night", wx_s, wy_s, 3.0, 3.8, "#FFE6A8", a=0.74)
    # Continuous timber/stone V&A Waterfront harbor quay plinth
    c.rect("mid_landmark", 180, 178, 600, 6.5, "#C8BCA8")
    c.rect("mid_landmark", 180, 177.2, 600, 1.5, "#FAF4EA", a=0.76)

    # HERO LANDMARK 1: Iconic Victorian crimson-brick V&A CLOCK TOWER (1882, cx=398!)
    tx = 398.0
    c.rect("mid_landmark", tx - 14, 108, 28, 70, grad=lin_grad(tx - 14, 108, tx + 14, 108, "#B8423A", "#7C2A26"))
    # White Victorian stone corner quoins & decorative stringcourses
    for qy in range(110, 176, 8):
        c.rect("mid_landmark", tx - 14, qy, 3.6, 4.2, "#F6F0E4")
        c.rect("mid_landmark", tx + 10.4, qy, 3.6, 4.2, "#F6F0E4")
    c.rect("mid_landmark", tx - 16, 106, 32, 3.6, "#FAF4E8")
    # Glowing round Victorian clock face (day & night hands crisp!)
    c.ellipse("mid_landmark", tx, 122, 6.8, 6.8, "#FAF6EE")
    c.ellipse("lit_night", tx, 122, 5.8, 5.8, "#FFF2C0")
    for ln in ("mid_landmark", "lit_night"):
        c.rect(ln, tx - 0.6, 117.5, 1.2, 5.0, "#242428")
        c.rect(ln, tx, 121.4, 4.2, 1.2, "#242428")
    # Tall Gothic crimson-slate spire & gilded weathervane
    c.poly("mid_landmark", [(tx - 15, 106), (tx, 76), (tx + 15, 106)], "#3A4654")
    c.rect("mid_landmark", tx - 0.8, 64, 1.6, 12, "#E8BA46")

    # HERO LANDMARK 2: Towering white CAPE WHEEL Ferris wheel (cx=536!)
    wx_f, wy_f, wr = 536.0, 124.0, 46.0
    # Steel A-frame support legs grounded on waterfront quay
    c.poly("mid_landmark", [(wx_f - 28, 178), (wx_f - 4, wy_f), (wx_f, wy_f), (wx_f - 22, 178)], "#E2E6EC")
    c.poly("mid_landmark", [(wx_f + 28, 178), (wx_f + 4, wy_f), (wx_f, wy_f), (wx_f + 22, 178)], "#BAC4D0")
    # Crisp radiating spokes & 16 circular passenger gondolas!
    for si in range(16):
        ang = (si / 16.0) * math.tau
        gx = wx_f + math.cos(ang) * wr
        gy_g = wy_f + math.sin(ang) * wr
        c.poly("mid_landmark", [(wx_f, wy_f), (gx, gy_g), (gx + 1.0, gy_g + 1.0), (wx_f + 1.0, wy_f + 1.0)], "#DCE4EC", a=0.72)
        c.ellipse("mid_landmark", gx, gy_g, 3.4, 3.8, "#FAF6EE")
        c.ellipse("lit_night", gx, gy_g, 2.2, 2.4, "#FFE6A2" if si % 2 else "#A6E8FF", a=0.88)
    # Crisp outer white rim ring (2.4px solid thickness!) + inner stabilizer ring
    for si in range(28):
        a0 = (si / 28.0) * math.tau
        a1 = ((si + 1) / 28.0) * math.tau
        for rr, rw in [(wr, 2.4), (wr * 0.64, 1.4)]:
            x0, y0 = wx_f + math.cos(a0) * rr, wy_f + math.sin(a0) * rr
            x1, y1 = wx_f + math.cos(a1) * rr, wy_f + math.sin(a1) * rr
            ix0, iy0 = wx_f + math.cos(a0) * (rr - rw), wy_f + math.sin(a0) * (rr - rw)
            ix1, iy1 = wx_f + math.cos(a1) * (rr - rw), wy_f + math.sin(a1) * (rr - rw)
            c.poly("mid_landmark", [(x0, y0), (x1, y1), (ix1, iy1), (ix0, iy0)], "#FAF6EE")
    c.ellipse("mid_landmark", wx_f, wy_f, 4.6, 4.6, "#C43E34")
    c.ellipse("lit_night", wx_f, wy_f, 3.4, 3.4, "#FFE6A2")

    # Shimmering Table Bay / Victoria Basin water
    c.rect("mid_water", 0, 184, PLACE_VB_W, 48, grad=lin_grad(0, 184, 0, 232, "#1E5E7A", "#0E3246"))
    for gi in range(132):
        gx_w = 14 + ((gi * 53 + (gi // 7) * 19) % 932)
        gy_w = 187 + ((gi * 7) % 42)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#CAEBF2" if gi % 2 else "#FFE2A2", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFB866", a=0.28)


def _waterfront_warehouse(c: PlaceSceneCanvas, x: float, w: float, top_y: float, hi: str, lo: str, awc: str, seed: int) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    c.cornice_dentils("mid_architecture", x - 2, top_y - 3.6, w + 4, 6.0, "#FAF4EA", "#FFFFFF", "#7A6454")
    for fi in range(44):
        c.rect("mid_architecture", x + 6 + ((fi * 29 + seed * 11) % max(8, int(w - 14))), top_y + 10 + ((fi * 17) % 108), 5.6, 1.6, "#FFF8EC" if fi % 2 else "#5E382C", a=0.28)
    cols = 3
    ww = 22.0
    gap = (w - cols * ww) / (cols + 1)
    for row_y in (top_y + 16, top_y + 56):
        if row_y + 28 > gy - 64:
            continue
        for ci in range(cols):
            wx = x + gap + ci * (ww + gap)
            c.rect("mid_architecture", wx - 1.8, row_y - 1.8, ww + 3.6, 28.6, "#FAF6EE", rx=1.4)
            c.rect("mid_architecture", wx, row_y, ww, 25, "#26323C")
            if (ci + seed + int(row_y)) % 4 != 0:
                c.rect("lit_night", wx + 1.2, row_y + 1.2, ww - 2.4, 22.6, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + ww * 0.5 - 0.6, row_y, 1.2, 25, "#FAF6EE")
                    c.rect(ln, wx, row_y + 11.8, ww, 1.2, "#FAF6EE")
    c.scalloped_awning("mid_architecture", x + 4, gy - 60, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 47, w - 16, 47, "#2A201E")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 30, "#FFD888", a=0.84)


def _draw_harbor_and_quay(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _waterfront_warehouse(c, 6, 178, 84, "#DFC8A6", "#AC926E", "#1D4E6E", 1)
    _waterfront_warehouse(c, 776, 178, 84, "#D88E72", "#A25E48", "#1E6650", 2)

    # White sailing yacht & bright red harbour boat gliding across Victoria Basin!
    yx = 304.0
    c.poly("near_street", [(yx - 24, 198), (yx + 28, 198), (yx + 20, 205), (yx - 18, 205)], "#FAF6EE")
    c.rect("near_street", yx - 21, 200.5, 42, 1.6, "#1E4C78")
    c.rect("near_street", yx - 0.8, 154, 1.6, 44, "#4A5662")
    c.poly("near_street", [(yx + 1, 158), (yx + 1, 194), (yx + 22, 194)], "#FAF4E8")
    c.poly("near_street", [(yx - 1, 164), (yx - 1, 194), (yx - 16, 194)], "#E8EFF6")
    # Classic harbour quay steel guardrail, coiled-rope bollards & brass harbor lamps
    c.rect("near_street", 188, gy - 20, 584, 20, "#4B5E68")
    for bl in range(46):
        c.rect("near_street", 194 + bl * 12.6, gy - 18, 8.6, 15, "#5C727C" if bl % 2 else "#3D4E58", a=0.58)
    c.rect("near_street", 186, gy - 23, 588, 3.4, "#E6E8E4")
    c.rect("near_street", 188, gy - 36, 584, 1.8, "#223038")
    for rx_i in range(194, 766, 18):
        c.rect("near_street", rx_i, gy - 36, 1.6, 13, "#223038")
    for bx_b in (246, 456, 678):
        c.rect("near_street", bx_b - 4.0, gy - 10, 8.0, 10, "#2C3034", rx=1.2)
        c.ellipse("near_street", bx_b, gy - 10.6, 5.2, 2.0, "#3E4448")
    for lx_a in (264, 696):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 48, "#243038")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.ellipse("lit_night", lx_a, gy + 10, 36, 14, grad=rad_grad(lx_a, gy + 10, 36, "#FFC26A", "#DE7632", 0.22, 0.0))

    # Warm Cape granite & harbour sandstone waterfront quay pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E9890", "#625C56"))
    stone_cols = ["#ABA69E", "#8A847C", "#B8B2AA", "#7A746C"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF8EC", a=0.20)
            x_cur += w
            idx += 1
    for i in range(560):
        hx = ((i * 2654435761) >> 14) & 0xFFFF
        hy = (((i + 41) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 3 + (hy % 82), 1.6, 1.0, "#FFF8EC" if i % 2 else "#38342E", a=0.20)


def build_cape_town() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "za/cape_town",
        "Cape Town",
        "Table Mountain · V&A Clock Tower · Cape Wheel · Victoria Basin",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_table_mountain(c)
    _draw_harbor_and_quay(c)
    return c.to_scene_dict()
