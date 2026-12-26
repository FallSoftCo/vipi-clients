"""#125 Greece · Cyclades — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Aegean Windmill, Whitewash & Cobalt (shard-03):
  - Luminous Aegean sunset sky (sapphire zenith -> warm peach-rose & honey
    horizon glow), cumulus banks, cirrus streaks, crescent moon & 32 stars
  - Far horizon: Layered Aegean volcanic island silhouettes & sparkling
    cobalt-azure sea studded with calligraphic sun glints & sailing boat
  - Hero landmark: Iconic whitewashed cylindrical Cycladic WINDMILL crowning
    the cliffside terrace with conical thatched roof & delicate radiating
    wooden spars carrying taut white triangular canvas sails!
  - Cascading sugar-cube whitewashed Cycladic houses with crisp cobalt-blue
    shutters, doors, arched courtyard wall & miniature blue-domed chapel
  - Cascading vivid magenta bougainvillea vines, terracotta amphora planters
    with olive sprigs & blue-painted taverna chairs
  - Foreground: Iconic white-grouted Cycladic slate-flagstone lane glowing
    warmly beneath brass wall lanterns at Blue Hour
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_aegean(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1E427C", "#FFB88C", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        54,
        PLACE_VB_W,
        142,
        grad=lin_grad(0, 54, 0, 196, "#C47E96", "#FFECD0", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        252,
        104,
        grad=rad_grad(480, 126, 252, "#FFF8E2", "#F09472", 0.44, 0.0),
    )
    c.cirrus_streak(190, 22, 184, 2.8, "#FFF0DC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6C8DC", 0.26)
    c.cumulus_bank(312, 42, 148, 13, "#6E78AE", "#D89CAA", "#FFECD2", a=0.36, seed=33)
    c.cumulus_bank(674, 38, 162, 14, "#626EA4", "#CC92A2", "#FCE2C4", a=0.36, seed=59)
    mx, my = 862.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(32):
        sx = 20 + ((i * 239 + (i % 5) * 41 + 17) % 920)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF8E2", a=0.80 if i % 2 else 0.46)

    # Distant volcanic Aegean island headlands in warm violet-blue haze
    c.poly("far_horizon", [(190, 174), (274, 142), (378, 152), (468, 174)], "#7884AE", a=0.62)
    c.poly("far_horizon", [(526, 174), (626, 138), (748, 148), (824, 174)], "#6E7AA4", a=0.58)

    # Sparkling deep Aegean cobalt-azure sea with calligraphic sun glints & distant twin sailboats
    c.rect("mid_water", 0, 168, PLACE_VB_W, 64, grad=lin_grad(0, 168, 0, 232, "#24669E", "#143A68"))
    for gi in range(118):
        gx_w = 18 + ((gi * 53) % 924)
        gy_w = 172 + ((gi * 5) % 42)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.3, "#DCEFF8" if gi % 2 else "#FFE6B4", a=0.38)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 9 + (gi % 3) * 5, 1.1, "#FFE0A2", a=0.22)
    for sbx, sby in [(254.0, 182.0), (684.0, 180.0)]:
        c.poly("mid_water", [(sbx - 10, sby), (sbx + 12, sby), (sbx + 8, sby + 4.5), (sbx - 7, sby + 4.5)], "#FAF6EE")
        c.poly("mid_water", [(sbx - 1, sby - 1), (sbx - 1, sby - 18), (sbx + 9, sby - 2)], "#FFFFFF", a=0.92)


def _draw_windmill_and_chapel(c: PlaceSceneCanvas) -> None:
    # Rocky limestone headland promontory holding Cycladic windmill & chapel — leaving sparkling Aegean Sea visible on both flanks!
    c.path("mid_landmark", "M288,214L312,174Q396,154,480,148Q558,154,606,174L632,214Z", grad=lin_grad(480, 148, 480, 214, "#E4D4C0", "#A68C74"))
    for bi in range(36):
        c.rect("mid_landmark", 318 + ((bi * 29) % 282), 166 + ((bi * 9) % 38), 7.6, 2.2, "#FAF2E4" if bi % 2 else "#8E7660", a=0.32)

    # HERO LANDMARK: Iconic MYKONOS-STYLE WHITEWASHED CYCLADIC WINDMILL (cx=480!)
    wx, wy = 480.0, 154.0
    # Cylindrical whitewashed lime plaster tower with gentle warm sunlit-left shading
    c.poly("mid_landmark", [(wx - 28, wy + 12), (wx - 23, wy - 56), (wx + 23, wy - 56), (wx + 28, wy + 12)], grad=lin_grad(wx - 28, wy - 56, wx + 28, wy + 12, "#FFFFFF", "#DDD6CE"))
    for fi in range(28):
        c.rect("mid_landmark", wx - 20 + ((fi * 19) % 38), wy - 48 + ((fi * 11) % 54), 3.6, 1.4, "#C6BEB4", a=0.28)
    # Conical golden thatched straw roof
    c.poly("mid_landmark", [(wx - 27, wy - 54), (wx, wy - 86), (wx + 27, wy - 54)], grad=lin_grad(wx - 27, wy - 86, wx + 27, wy - 54, "#C8A464", "#866838"))
    for th in range(6):
        tx_r = wx - 20 + th * 8
        c.poly("mid_landmark", [(wx, wy - 84), (tx_r, wy - 54), (tx_r + 2.4, wy - 54)], "#E4C688", a=0.25)
    # Small blue wooden windmill door & square lookout window
    c.rect("mid_landmark", wx - 8, wy - 12, 16, 24, "#2458A2", rx=2.5)
    c.rect("mid_landmark", wx - 5, wy - 36, 10, 10, "#2458A2")
    c.rect("lit_night", wx - 3.6, wy - 34.6, 7.2, 7.2, "#FFE49C", a=0.84)
    # Iconic 8 radiating wooden spars carrying crisp triangular white canvas sails!
    hub_x, hub_y = wx, wy - 50.0
    for si in range(8):
        ang = si * math.pi / 4.0 + 0.25
        ex = hub_x + 48.0 * math.cos(ang)
        ey = hub_y + 48.0 * math.sin(ang)
        # Wooden spar
        c.poly("near_street", [(hub_x, hub_y), (ex, ey), (ex + 1.8 * math.sin(ang), ey - 1.8 * math.cos(ang)), (hub_x + 1.8 * math.sin(ang), hub_y - 1.8 * math.cos(ang))], "#6E4C32")
        # Billowing white triangular jib canvas sail
        mx_s = hub_x + 16.0 * math.cos(ang)
        my_s = hub_y + 16.0 * math.sin(ang)
        cx_s = ex + 10.5 * math.sin(ang + 0.22)
        cy_s = ey - 10.5 * math.cos(ang + 0.22)
        c.poly("near_street", [(mx_s, my_s), (ex, ey), (cx_s, cy_s)], "#FAF6EE", a=0.92)
    c.ellipse("near_street", hub_x, hub_y, 4.4, 4.4, "#5A3C26")

    # Miniature whitewashed blue-domed Cycladic chapel nestled beside windmill (x=356)
    chx, chy = 356.0, 174.0
    c.rect("mid_landmark", chx - 24, chy - 26, 48, 28, grad=lin_grad(chx - 24, chy - 26, chx + 24, chy - 26, "#FFFFFF", "#DDD6CC"))
    c.path("mid_landmark", f"M{chx - 18},{chy - 26}Q{chx},{chy - 52},{chx + 18},{chy - 26}Z", grad=lin_grad(chx - 18, chy - 52, chx + 18, chy - 26, "#3278CC", "#1A488C"))
    # White rooftop cross atop cobalt dome
    c.rect("mid_landmark", chx - 1.0, chy - 58, 2.0, 9.0, "#FFFFFF")
    c.rect("mid_landmark", chx - 3.6, chy - 55, 7.2, 1.8, "#FFFFFF")
    c.rect("mid_landmark", chx - 5.5, chy - 18, 11, 18, "#1E52A0", rx=2.5)
    c.rect("lit_night", chx - 3.8, chy - 16, 7.6, 8, "#FFE29C", a=0.78)


def _draw_whitewashed_houses_and_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT & RIGHT cascading whitewashed Cycladic sugar-cube houses with vibrant cobalt shutters!
    for side, bx, bw, btop, door_col in [
        ("L", 6.0, 214.0, 86.0, "#2464B8"),
        ("R", 740.0, 214.0, 90.0, "#2464B8"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#FFFFFF", "#E0D8CE"))
        # Soft hand-troweled limewash texture flecks
        for fi in range(44):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 200), btop + 8 + ((fi * 17) % 120), 4.6, 1.4, "#FFFFFF" if fi % 2 else "#C8BEB4", a=0.35)
        # Signature Cycladic softly rounded white parapet & upper terrace step
        c.rect("mid_architecture", bx - 2, btop - 3, bw + 4, 5.2, "#FAF6EE", rx=2.6)
        c.rect("mid_architecture", bx + (20 if side == "L" else 90), btop - 36, 98, 36, grad=lin_grad(bx, btop - 36, bx + 98, btop - 36, "#FFFFFF", "#E2DCD2"))
        c.rect("mid_architecture", bx + (18 if side == "L" else 88), btop - 39, 102, 5.0, "#FAF6EE", rx=2.4)
        # Cobalt-blue louvered wooden shutters flanking glowing warm windows
        for wy in (btop + 18, btop + 56):
            for wx in (bx + 26, bx + 92, bx + 158):
                # Left & right open cobalt shutters with carved horizontal louver slats
                c.rect("mid_architecture", wx - 11, wy, 9.5, 24, "#2464B8")
                c.rect("mid_architecture", wx + 25.5, wy, 9.5, 24, "#2464B8")
                for lv in range(4, 21, 5):
                    c.rect("mid_architecture", wx - 10, wy + lv, 7.5, 1.3, "#143E80", a=0.58)
                    c.rect("mid_architecture", wx + 26.5, wy + lv, 7.5, 1.3, "#143E80", a=0.58)
                c.rect("mid_architecture", wx, wy, 24, 24, "#263644")
                c.rect("lit_night", wx + 1.2, wy + 1.2, 21.6, 21.6, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 11.4, wy, 1.2, 24, "#FAF6EE")
                    c.rect(ln, wx, wy + 11.4, 24, 1.2, "#FAF6EE")
        # Cobalt arched doorway & warm brass lantern sconce
        dx_c = bx + bw * 0.5 - 16
        c.path("mid_architecture", f"M{dx_c},{gy}L{dx_c},{gy - 36}Q{dx_c + 16},{gy - 50},{dx_c + 32},{gy - 36}L{dx_c + 32},{gy}Z", door_col)
        c.ellipse("mid_architecture", dx_c + 24, gy - 20, 1.8, 1.8, "#E8C468")
        # Brass wall sconce casting warm golden evening glow
        c.ellipse("lit_night", dx_c - 10, gy - 32, 3.0, 3.4, "#FFF4C4", a=0.96)
        c.glow_halo(dx_c - 10, gy - 32, 13, "#FFE498", "#F09C4C", 0.30)

        # Vivid cascading magenta BOUGAINVILLEA vines spilling across whitewash walls (clear of windows!)
        for vi in range(18):
            vx_b = bx + 8 + ((vi * 13) % 198)
            vy_b = btop + 2 + (vi % 4) * 3.0
            c.ellipse("mid_architecture", vx_b, vy_b, 5.2, 3.8, "#2F643E", a=0.88)
            c.ellipse("mid_architecture", vx_b + 1.4, vy_b + 2.0, 3.6, 3.0, "#D83B86" if vi % 2 else "#B82A6E", a=0.92)

    # Low whitewashed courtyard wall with cobalt coping cap lining terrace overlooking Aegean
    c.rect("near_street", 220, gy - 18, 520, 18, grad=lin_grad(220, gy - 18, 220, gy, "#FFFFFF", "#DDD6CE"))
    c.rect("near_street", 218, gy - 21, 524, 3.8, "#2B6EC2", rx=1.4)

    # Terracotta amphora planters with olive sprigs + blue wooden Cycladic bistro chairs & white marble table
    for px_a in (244, 412, 548, 716):
        c.ellipse("near_street", px_a, gy - 10, 7.6, 9.8, "#C66E4E")
        c.rect("near_street", px_a - 4.6, gy - 21, 9.2, 3.2, "#D8805E")
        for oi in (-4, 0, 4):
            c.ellipse("near_street", px_a + oi, gy - 25 + abs(oi) * 0.4, 3.8, 2.2, "#5E7C52")
    for tx_b in (314, 646):
        c.rect("near_street", tx_b - 1.2, gy - 18, 2.4, 18, "#2A445E")
        c.rect("near_street", tx_b - 12, gy - 20, 24, 3.2, "#FAF6EE", rx=1.4)
        for sd in (-1, 1):
            cx_ch = tx_b + sd * 18
            c.rect("near_street", cx_ch - 5, gy - 11, 10, 2.4, "#2464B8")
            c.rect("near_street", cx_ch + (3 if sd > 0 else -5), gy - 22, 2.2, 22, "#2464B8")
            c.rect("near_street", cx_ch + (-5 if sd > 0 else 3), gy - 11, 2.0, 11, "#1A4A8A")

    # Iconic white-grouted Cycladic slate-flagstone street lane!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#F6F2EA", "#DFD8CC"))
    stone_cols = ["#9C9892", "#84807C", "#ACA8A0", "#76726E"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 28 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 9) - 4
            # Wide crisp white painted mortar joints surrounding rounded polygonal slate stones!
            c.rect("ground_surface", x_cur + 2.2, ry + 2.0, w - 4.4, 9.6, stone_cols[idx % len(stone_cols)], rx=3.2, a=0.88)
            c.rect("ground_surface", x_cur + 3.4, ry + 2.6, w - 6.8, 1.4, "#F8F4EC", a=0.28)
            x_cur += w
            idx += 1
    for i in range(640):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#FFFFFF" if i % 2 else "#5A5652", a=0.22)


def build_cyclades() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gr/cyclades",
        "Cyclades",
        "Aegean Windmill · Blue-Domed Chapel · Whitewash · Bougainvillea",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_aegean(c)
    _draw_windmill_and_chapel(c)
    _draw_whitewashed_houses_and_lane(c)
    return c.to_scene_dict()
