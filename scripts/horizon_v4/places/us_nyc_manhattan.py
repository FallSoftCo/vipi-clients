"""#050 Manhattan, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Central Park Bow Bridge & The Plaza plate (shard-02!):
  - Luminous amber-coral-indigo Manhattan autumn dusk w/ sun shafts sweeping
    behind Billionaires' Row, cirrus wisps, cumulus banks, crescent moon,
    well-dispersed Blue Hour stars & migrating autumn birds
  - Iconic CENTRAL PARK SOUTH & MIDTOWN SKYLINE rising behind golden canopy:
    - THE PLAZA HOTEL white marble chateau facade w/ verdigris-copper mansard
      roof, arched dormers & warm Blue Hour glowing suites
    - Slender 111 West 57th (Steinway) tapering bronze needle, Central Park
      Tower glass crown, One57 blue-glass stepped tower, 432 Park cream grid,
      Chrysler sunburst hint & Empire State stepped spire + 10+ lit towers
  - Mirror-calm CENTRAL PARK LAKE (mid_water) reflecting golden skyline windows
    & Bow Bridge arch, w/ calligraphic wave glints, wooden rowboat & white swans
  - Hero 1862 pale-cream & sage cast-iron BOW BRIDGE spanning the lake w/
    graceful elliptical arch, granite abutment piers, classical urn finials,
    open-spandrel diamond railing & warm mirrored water reflection
  - Winding granite lakeside promenade (580 flecks, zero brick grid!), low
    black post-and-chain fence, Central Park curved-neck acorn lamps, slatted
    wooden park benches, spoked cruiser bike, 5 sculpted autumn botanical trees
    (crimson maple, golden elm, russet oak) & golden-angle fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_skyline(c: PlaceSceneCanvas) -> None:
    wl, gy = 176.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#4C4B86", "#FFD8AA", 0.0, 0.88))
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 108, grad=lin_grad(0, 68, 0, 176, "#E68874", "#FFDC9E", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 146, 132, 108, grad=rad_grad(480, 146, 132, "#FFF6D4", "#F49468", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(396, 46, -24, 0.13), (480, 74, 14, 0.13), (620, 52, 42, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(224, 22, 212, 3.4, "#FFE8CE", 0.32)
    c.cirrus_streak(696, 20, 212, 3.6, "#F8C8D4", 0.28)
    c.cumulus_bank(356, 44, 180, 17, "#7C70A0", "#DA9094", "#FFE0B6", a=0.38, seed=19)
    c.cumulus_bank(748, 42, 172, 16, "#706896", "#CC8892", "#FCD6B4", a=0.32, seed=31)
    mx, my = 886.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(216, 46, 0.78), (242, 38, 0.62), (594, 42, 0.70)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#423448", a=0.66)
    for i in range(30):
        sx = 28 + ((i * 223 + (i % 5) * 61 + 17) % 904)
        sy = 8 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 54)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # Central Park South background skyline towers (flanking park horizon)
    towers = [
        (162, 118, 28, "#7C769A"), (194, 96, 32, "#6C7296"), (230, 108, 26, "#827A9E"),
        (262, 92, 30, "#70789C"), (342, 104, 28, "#7E789C"), (422, 112, 28, "#767294"),
        (456, 98, 28, "#6E7498"), (528, 102, 28, "#827A9E"), (560, 88, 30, "#6E7294"),
        (596, 108, 28, "#7C769A"), (760, 98, 30, "#6E7496"), (796, 112, 28, "#827A9E"),
    ]
    for tx, ty, tw, col in towers:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.84)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, wl - ty, "#484A6A", a=0.44)
        for wy in range(ty + 6, int(wl) - 18, 7):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx * 5 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.5, 2.7, "#FFE6A6" if (wx + wy) % 3 else "#F8CCA0", a=0.70)

    # HERO 1: CENTRAL PARK TOWER & ONE57 (left-center Billionaires' Row glass spires)
    c.poly("far_horizon", [(296, wl), (296, 36), (324, 30), (324, wl)], grad=lin_grad(296, 30, 324, wl, "#B8D6EC", "#54769A"))
    c.rect("far_horizon", 310, 14, 1.8, 20, "#E4EEF8")
    c.ellipse("lit_night", 310.9, 14, 1.8, 1.8, "#FF6470", a=0.94)
    for wy in range(42, int(wl) - 24, 8):
        c.rect("lit_night", 300, wy, 20, 1.8, "#FFE6A4" if wy % 16 else "#C8F0FA", a=0.58)
    # HERO 2: 111 WEST 57th (Steinway ultra-slender tapering bronze/terra-cotta needle!)
    c.poly("far_horizon", [(376, wl), (376, 56), (384, 26), (392, 56), (392, wl)], "#B48E68")
    c.rect("far_horizon", 383.2, 16, 1.6, 16, "#E0C498")
    for wy in range(60, int(wl) - 24, 7):
        c.rect("lit_night", 379, wy, 10, 2.0, "#FFE4A0", a=0.66)
    # HERO 3: 432 PARK AVENUE slender pale-limestone grid supertall!
    c.rect("far_horizon", 492, 42, 24, wl - 42, "#EDE6DC")
    c.rect("far_horizon", 509, 42, 7, wl - 42, "#BDB4A8", a=0.62)
    for wy in range(48, int(wl) - 24, 9):
        for wx in (495, 502, 509):
            c.rect("far_horizon", wx, wy, 4.2, 4.8, "#4A5268", a=0.72)
            if (wx + wy) % 3:
                c.rect("lit_night", wx, wy, 4.2, 4.8, "#FFE49C", a=0.70)
    # HERO 4: THE PLAZA HOTEL white marble chateau & verdigris-copper mansard roof (x=626..752)!
    px, pw, pt = 626.0, 126.0, 96.0
    c.rect("far_horizon", px, pt, pw, wl - pt, "#F4EDE2")
    c.rect("far_horizon", px + pw * 0.72, pt, pw * 0.28, wl - pt, "#C6BCB0", a=0.58)
    for si in range(96):
        sx = px + 4 + ((si * 31 + (si // 9) * 13) % 116)
        sy = pt + 4 + ((si * 17 + (si // 7) * 7) % 52)
        c.rect("far_horizon", sx, sy, 5.2, 1.8, "#FFFBF2" if si % 3 else "#CEC4B6", a=0.44)
    c.rect("far_horizon", px - 2, pt, pw + 4, 3.8, "#E4DCD0")
    c.rect("far_horizon", px, pt + 2, pw, 1.8, "#7C746C", a=0.36)
    c.poly("far_horizon", [(px - 3, pt), (px + 10, pt - 24), (px + pw - 10, pt - 24), (px + pw + 3, pt)], "#4D8A7E")
    for rx in range(int(px) + 16, int(px + pw) - 14, 14):
        c.rect("far_horizon", rx, pt - 22, 1.2, 22, "#34645C", a=0.46)
    c.poly("far_horizon", [(px + 6, pt), (px + 18, pt - 32), (px + 30, pt)], "#427A70")
    c.poly("far_horizon", [(px + pw - 30, pt), (px + pw - 18, pt - 32), (px + pw - 6, pt)], "#35665E")
    c.rect("far_horizon", px + 17.2, pt - 44, 1.6, 12, "#D8AE58")
    c.rect("far_horizon", px + pw - 18.8, pt - 44, 1.6, 12, "#D8AE58")
    for wx in range(int(px) + 12, int(px + pw) - 10, 16):
        c.rect("far_horizon", wx, pt - 16, 8, 12, "#F4EDE2")
        c.rect("lit_night", wx + 1.5, pt - 14, 5, 8, "#FFE296", a=0.80)
        for wy in range(int(pt) + 10, int(wl) - 22, 16):
            c.rect("far_horizon", wx, wy, 8, 10, "#384252")
            c.rect("lit_night", wx + 1, wy + 1, 6, 8, "#FFD684", a=0.78)
            c.rect("far_horizon", wx, wy + 4.5, 8, 1.0, "#EFE6DA")
            c.rect("lit_night", wx, wy + 4.5, 8, 1.0, "#4E3E34", a=0.58)
    # HERO 5: EMPIRE STATE BUILDING stepped spire w/ lit window strips & rim highlights (x=826..854)
    ex = 840.0
    c.rect("far_horizon", ex - 13, 98, 26, wl - 98, "#C2B8CA")
    c.rect("far_horizon", ex - 13, 98, 2.2, wl - 98, "#EAE0EC", a=0.66)
    c.rect("far_horizon", ex - 9, 76, 18, 22, "#D2C8D6")
    c.rect("far_horizon", ex - 9, 76, 1.8, 22, "#F2EAF2", a=0.70)
    c.rect("far_horizon", ex - 5.5, 62, 11, 14, "#E2D8E2")
    c.rect("far_horizon", ex - 1.2, 40, 2.4, 22, "#F2EAEF")
    c.ellipse("lit_night", ex, 40, 1.8, 1.8, "#FF6470", a=0.96)
    c.rect("lit_night", ex - 4.5, 64, 9, 10, "#FFE69C", a=0.76)
    for wy in range(82, int(wl) - 22, 7):
        c.rect("lit_night", ex - 6.5, wy, 2.4, 2.6, "#FFE6A0", a=0.72)
        c.rect("lit_night", ex + 4.0, wy, 2.4, 2.6, "#FFD892", a=0.62)

    # Distant autumn tree line banking far shore of Central Park Lake
    for ti in range(42):
        tx = 8 + ti * 23.0
        col = "#B64A36" if ti % 4 == 0 else "#D88E38" if ti % 3 == 0 else "#C89E42" if ti % 2 else "#4E6A42"
        c.ellipse("far_horizon", tx, wl - 4 + (ti % 3) * 2.5, 16, 10, col, a=0.90)


def _draw_lake_and_bow_bridge(c: PlaceSceneCanvas) -> None:
    wl, gy = 176.0, c.ground_y
    # Mirror-calm Central Park Lake (y=176..232)
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#2C627E", "#1A3E56"))
    for i in range(12):
        c.wave_glint("mid_water", 480 + ((i * 9) % 15) - 7, wl + 4 + i * 4.2, 94 - i * 5.2, 1.8, "#FFE2B2", 0.50 - i * 0.036)
    for i in range(56):
        c.wave_glint("mid_water", 14 + ((i * 89) % 928), wl + 5 + ((i * 19) % 44), 10 + (i % 4) * 5, 1.1, "#A8D6E6", 0.24 + (i % 3) * 0.07)
    for rx in (310, 384, 504, 656, 720, 840):
        c.wave_glint("lit_night", rx, wl + 16, 26, 2.0, "#FFD88E", 0.40)

    # Wooden Central Park rowboat w/ oars in open center-left lake (clear of fox!) + graceful S-curved swans!
    bx, by = 376.0, 206.0
    c.poly("mid_water", [(bx - 22, by), (bx + 22, by), (bx + 15, by + 7), (bx - 15, by + 7)], "#6C4A36")
    c.rect("mid_water", bx - 16, by - 1, 32, 1.8, "#B4865E")
    c.beam("mid_water", bx - 6, by, bx - 16, by - 6, 1.2, "#D6B07E")
    c.beam("mid_water", bx + 6, by, bx + 16, by - 6, 1.2, "#D6B07E")
    c.wave_glint("mid_water", bx, by + 9, 44, 1.6, "#FFE6C4", 0.44)
    for sx, flip in [(712.0, 1.0), (742.0, -1.0)]:
        c.ellipse("mid_water", sx, 209, 6.4, 3.0, "#FAF6EE")
        c.path("mid_water", f"M{sx + 3.6 * flip},208Q{sx + 9.2 * flip},204,{sx + 6.4 * flip},198Q{sx + 4.4 * flip},200,{sx + 5.8 * flip},204Q{sx + 6.2 * flip},206,{sx + 1.8 * flip},208Z", "#FAF6EE")
        c.ellipse("mid_water", sx + 7.2 * flip, 198.8, 1.5, 0.9, "#E8823A")
        c.wave_glint("mid_water", sx, 213, 14, 1.2, "#E8F4FA", 0.42)

    # Hero 1862 pale-cream & sage cast-iron BOW BRIDGE spanning Central Park Lake (x=286..674)!
    x0, x1, cx = 286.0, 674.0, 480.0
    # Granite abutment piers & classical stone urn finials
    for px in (x0, x1):
        c.rect("mid_landmark", px - 12, gy - 26, 24, 28, "#C8BEB0")
        c.rect("mid_landmark", px - 14, gy - 29, 28, 4.0, "#E4DCD0")
        c.rect("mid_landmark", px - 5.5, gy - 36, 11, 7.0, "#EAE2D4")
        c.ellipse("mid_landmark", px, gy - 38, 6.0, 3.4, "#F6EFE4")
    # Graceful elliptical cast-iron arch ribbon & open-spandrel railing!
    c.path("mid_landmark", f"M{x0},204Q{cx},156,{x1},204L{x1},212Q{cx},166,{x0},212Z", "#EFEAE0")
    c.path("mid_landmark", f"M{x0},196Q{cx},148,{x1},196L{x1},204Q{cx},156,{x0},204Z", "#9AB0A6", a=0.72)
    c.path("mid_landmark", f"M{x0},184Q{cx},138,{x1},184L{x1},188Q{cx},142,{x0},188Z", "#FAF6EE")
    # Delicate cast-iron balusters + diamond lattice X-braces along sweeping walkway
    for bi in range(28):
        t = (bi + 0.5) / 28.0
        bx_i = x0 + t * (x1 - x0)
        y_top = (1 - t) ** 2 * 186 + 2 * (1 - t) * t * 140 + t**2 * 186
        y_bot = (1 - t) ** 2 * 204 + 2 * (1 - t) * t * 156 + t**2 * 204
        c.rect("mid_landmark", bx_i - 0.9, y_top, 1.8, y_bot - y_top, "#4E6860", a=0.80)
        if bi < 27:
            t2 = (bi + 1.5) / 28.0
            bx_n = x0 + t2 * (x1 - x0)
            y_top_n = (1 - t2) ** 2 * 186 + 2 * (1 - t2) * t2 * 140 + t2**2 * 186
            y_bot_n = (1 - t2) ** 2 * 204 + 2 * (1 - t2) * t2 * 156 + t2**2 * 204
            c.beam("mid_landmark", bx_i, y_top + 2, bx_n, y_bot_n - 2, 0.7, "#6C887E", a=0.62)
            c.beam("mid_landmark", bx_i, y_bot - 2, bx_n, y_top_n + 2, 0.7, "#6C887E", a=0.62)
    # Mirrored arch reflection shimmer dancing across water beneath Bow Bridge
    c.path("mid_water", f"M{x0 + 28},218Q{cx},232,{x1 - 28},218", "#DCECE8", a=0.22)
    for lx_b in (356, 480, 604):
        c.ellipse("lit_night", lx_b, 174 if lx_b != 480 else 160, 2.2, 2.2, "#FFEAA0", a=0.90)
        c.glow_halo(lx_b, 174 if lx_b != 480 else 160, 9, "#FFE496", "#F0A050", 0.24)


def _draw_promenade_trees_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Lakeside granite promenade & mossy park edge (y=232..320 — zero brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CCC4B8", "#928C86"))
    c.path("ground_surface", f"M0,{gy + 60}Q260,{gy + 46},520,{gy + 62}Q780,{gy + 72},960,{gy + 52}L960,{gy + 88}L0,{gy + 88}Z", "#5C744A", a=0.72)
    for jx in range(44, int(PLACE_VB_W), 72):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 16, gy + 56), (jx - 19, gy + 56)], "#7E7870", a=0.32)
    # 720 fine granite mica & grass-blade flecks + low black post-and-chain park fence
    for i in range(720):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#7EA064" if fy > gy + 62 and i % 3 else "#F6F0E6" if i % 3 else "#6E6A66"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.34 if i % 2 else 0.22)
    for start_x, end_x in [(12, 268), (692, 948)]:
        for fpx in range(start_x, end_x, 36):
            c.rect("near_street", fpx - 1.4, gy - 11, 2.8, 13, "#262A30")
            c.ellipse("near_street", fpx, gy - 11.5, 2.0, 2.0, "#3C424C")
            if fpx + 36 <= end_x:
                c.cable_quad("near_street", fpx, gy - 8, fpx + 18, gy - 3, fpx + 36, gy - 8, 1.0, "#262A30", steps=5, a=0.82)
    # Classic Central Park green wooden & iron slatted benches
    for bx in (176, 718):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#6E6A66", a=0.28)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#2F5842")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#3E6E52")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#2A4C38")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#2A2C36")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#2A2C36")
    # Spoked sage park cruiser bike parked beside left bench
    cx, cy = 248.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#CCC4B8")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#4A7C62")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#4A7C62")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#4A7C62")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    # Central Park cast-iron acorn globe lampposts
    for lx in (134, 272, 688, 824):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.ellipse("near_street", lx, 162, 4.6, 5.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.2, 5.8, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)
    # 3 sculpted autumn framing trees strictly clear of Bow Bridge & Plaza Hotel facade!
    c.botanical_tree(66, gy + 2, 146, 46, 38, "#58342A", "#9E4C36", "#DC7844", "#F2A856", "#44342E", "#6E5248", seed=19, bounce_glow="#FFE09C")
    c.botanical_tree(128, gy + 2, 118, 34, 28, "#464C34", "#84783A", "#C89844", "#E6BE58", "#44342E", "#6E564C", seed=33, bounce_glow="#FFE09C")
    c.botanical_tree(898, gy + 2, 142, 44, 36, "#58342A", "#A84436", "#D86A42", "#F2A650", "#44342E", "#6E5248", seed=51, bounce_glow="#FFE09C")
    # 96 golden-angle scattered autumn crimson & gold maple leaves
    for li in range(96):
        ang = li * 2.39996
        base = 88 if li < 48 else 886
        fx = base + math.cos(ang) * (12 + (li % 11) * 5.8)
        fy = gy + 16 + math.sin(ang) * 11.0
        c.ellipse("ground_surface", fx, fy, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.82)


def build_manhattan() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/manhattan",
        "Manhattan",
        "Central Park Bow Bridge · The Plaza Hotel · Billionaires' Row · Autumn Lake",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_skyline(c)
    _draw_lake_and_bow_bridge(c)
    _draw_promenade_trees_and_props(c)
    return c.to_scene_dict()
