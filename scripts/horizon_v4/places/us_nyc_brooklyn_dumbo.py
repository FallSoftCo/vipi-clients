"""#048 DUMBO, Brooklyn, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Washington Street Iconic Manhattan Bridge Arch plate (shard-02!):
  - Luminous peach-amber-periwinkle Brooklyn dusk w/ warm sunset shafts pouring
    straight through the Manhattan Bridge arch, cumulus banks, cirrus wisps,
    crescent moon, dispersed Blue Hour stars & drifting harbor gulls
  - World-famous WASHINGTON STREET VISTA framed cleanly down the center canyon
    (x=296..664): massive blue-steel MANHATTAN BRIDGE twin-legged arch tower w/
    curved lower chord, cross-braced lattice trusswork, sweeping cables,
    diagonal suspenders & glowing deck lamps framing the sunlit/lit EMPIRE STATE
    BUILDING spire dead-center between the steel legs over shimmering East River!
  - Flanking Civil War-era terracotta-red & ochre-brick DUMBO loft warehouses
    (strictly clear of lamps & fire-escape redrawn over lit_night!):
    - Left (x=0..296): Empire Stores brick loft w/ 170 brick flecks, stepped
      cast-iron cornice, tall arched factory windows w/ Edison loft interiors,
      wrought-iron fire escape, cedar water tower, corner coffee roastery w/
      slate-blue scalloped awning, pendants, espresso counter & chalk A-frame
    - Right (x=664..960): Iconic DUMBO Clocktower Loft w/ backlit roofline
      clock dial & crisp hands day/night, ochre brick flecks, steel factory
      windows, day/night fire escape, sage-awning bookshop/gallery w/ colored
      book spines & copper gooseneck wall lamps
  - Hand-laid Belgian-block granite cobblestone Washington St. w/ embedded
    historic iron streetcar rails, flanking stone sidewalks, 600 granite flecks,
    Blue Hour puddle reflections of the glowing arch & sky, riverside bollards,
    bistro table & chairs, spoked bike, terracotta planters & plane tree edge!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_framed_vista(c: PlaceSceneCanvas) -> None:
    wl, gy = 186.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy + 4, grad=lin_grad(0, 0, 0, gy + 4, "#4C4E86", "#FFD8AC", 0.0, 0.88))
    c.rect("sky_haze", 0, 74, PLACE_VB_W, 128, grad=lin_grad(0, 74, 0, 202, "#E48674", "#FFDC9E", 0.0, 0.36))
    c.ellipse("sky_haze", 480, 162, 134, 118, grad=rad_grad(480, 162, 134, "#FFF7D6", "#F49468", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(420, 46, -24, 0.14), (480, 76, 0, 0.14), (540, 46, 24, 0.12)]:
        c.poly("sky_haze", [(sx - sw * 0.5, wl + 12), (sx + sw * 0.5, wl + 12), (sx + sw * 0.5 + tilt + 28, 0), (sx - sw * 0.5 + tilt - 28, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(480, 22, 220, 3.6, "#FFE8CC", 0.32)
    c.cumulus_bank(396, 48, 152, 16, "#7C72A0", "#DA9296", "#FFE0B6", a=0.36, seed=13)
    c.cumulus_bank(592, 44, 144, 15, "#746A9A", "#CE8892", "#FCD8B4", a=0.32, seed=23)
    mx, my = 578.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(422, 48, 0.72), (446, 40, 0.58), (528, 46, 0.68)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#423448", a=0.66)
    for i in range(28):
        sx = 310 + ((i * 197 + (i % 5) * 43 + 11) % 340)
        sy = 8 + ((i * 37 + (i // 3) * 19) % 58)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # Distant Lower Manhattan / Midtown low silhouette + EMPIRE STATE BUILDING dead-center through the arch!
    for tx, ty, tw, col in [(302, 162, 34, "#7A7898"), (342, 152, 38, "#6E7294"), (386, 166, 30, "#867CA0"), (544, 160, 32, "#7C789A"), (580, 148, 40, "#6E7092"), (626, 164, 34, "#847C9E")]:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.80)
        for wy in range(ty + 6, int(wl) - 4, 7):
            for wx in range(tx + 4, tx + tw - 5, 6):
                if (wx + wy) % 3:
                    c.rect("lit_night", wx, wy, 2.4, 2.6, "#FFE6A6", a=0.68)
    # Iconic EMPIRE STATE BUILDING peeking straight through the Manhattan Bridge arch legs!
    ex = 480.0
    c.rect("far_horizon", ex - 16, 134, 32, wl - 134, "#B8B0C2")
    c.rect("far_horizon", ex - 12, 112, 24, 22, "#CAC0CE")
    c.rect("far_horizon", ex - 8, 96, 16, 16, "#DCD2DC")
    c.rect("far_horizon", ex - 4.5, 86, 9, 10, "#EAE0E6")
    c.rect("far_horizon", ex - 1.2, 68, 2.4, 18, "#F2EAEF")
    c.ellipse("lit_night", ex, 68, 1.8, 1.8, "#FF6470", a=0.96)
    c.rect("lit_night", ex - 6, 98, 12, 12, "#FFE69C", a=0.72)
    c.rect("far_horizon", ex - 12, 112, 2.0, 22, "#EAE2EC", a=0.62)
    c.rect("far_horizon", ex - 8, 96, 1.6, 16, "#F4ECF2", a=0.68)
    for wy in range(118, int(wl) - 6, 7):
        c.rect("lit_night", ex - 10, wy, 3.0, 2.6, "#FFE4A0", a=0.68)
        c.rect("lit_night", ex + 7, wy, 3.0, 2.6, "#FFD892", a=0.58)

    # Shimmering East River strip glimpsed beneath Washington St. bridge approach
    c.rect("mid_water", 294, wl, 372, gy - wl, grad=lin_grad(0, wl, 0, gy, "#285E80", "#1A3E5A"))
    for i in range(10):
        c.wave_glint("mid_water", 480 + ((i * 9) % 13) - 6, wl + 4 + i * 4.2, 82 - i * 4.8, 1.8, "#FFE2B2", 0.50 - i * 0.036)
    for i in range(34):
        c.wave_glint("mid_water", 306 + ((i * 53) % 344), wl + 5 + ((i * 17) % 38), 10 + (i % 4) * 5, 1.1, "#A8D6E6", 0.26 + (i % 3) * 0.07)
    for rx in (428, 480, 532):
        c.wave_glint("lit_night", rx, wl + 18, 26, 2.0, "#FFD88E", 0.40)


def _draw_manhattan_bridge_arch(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Monumental blue-steel MANHATTAN BRIDGE tower spanning Washington Street canyon!
    lx, rx = 382.0, 578.0
    # Granite & concrete riverside anchor piers
    for px in (lx - 14, rx - 14):
        c.rect("mid_landmark", px, gy - 26, 28, 26, "#C4BBB0")
        c.rect("mid_landmark", px, gy - 26, 28, 3.6, "#E2DAD0")
        c.rect("mid_landmark", px + 18, gy - 26, 10, 26, "#968E84", a=0.68)
    # Twin towering Beaux-Arts blue-steel legs w/ cross-braced lattice X-struts
    for px in (lx, rx):
        c.rect("mid_landmark", px - 11, 24, 22, gy - 50, grad=lin_grad(px - 11, 24, px + 11, 24, "#5A86B6", "#35587E"))
        c.rect("mid_landmark", px - 14, 20, 28, 6.0, "#6E98C6")
        c.ellipse("mid_landmark", px, 15, 6.5, 6.5, "#7CA6D4")
        c.ellipse("lit_night", px, 12, 2.0, 2.0, "#FF6670", a=0.95)
        for ry in range(36, 148, 20):
            c.beam("mid_landmark", px - 8, ry, px + 8, ry + 14, 1.4, "#2B4A6C")
            c.beam("mid_landmark", px + 8, ry, px - 8, ry + 14, 1.4, "#2B4A6C")
    # Iconic high ornate blue-steel cross-girder & sculpted lower arch truss
    c.rect("mid_landmark", lx - 14, 48, (rx - lx) + 28, 12, "#46709C")
    c.rect("mid_landmark", lx - 10, 44, (rx - lx) + 20, 4.5, "#6E9ACA")
    c.rect("mid_landmark", lx - 10, 58, (rx - lx) + 20, 3.0, "#2C4A6C")
    # Graceful arched portal opening clearly framing the Empire State Building!
    c.path("mid_landmark", f"M{lx + 11},156L{lx + 11},118Q480,58,{rx - 11},118L{rx - 11},156L{rx - 11},128Q480,72,{lx + 11},128Z", "#3C6490")
    c.rect("mid_landmark", 292, 144, 376, 12, "#385A80")
    c.rect("mid_landmark", 292, 142, 376, 3.0, "#6A94C2")
    # Vertical truss ribs + glowing warm amber deck lights across bridge span
    for gx in range(298, 662, 16):
        c.rect("mid_landmark", gx, 144, 2.0, 12, "#243C58")
        if gx % 32 == 10:
            c.ellipse("lit_night", gx + 1, 143, 2.0, 2.0, "#FFE89A", a=0.92)
            c.glow_halo(gx + 1, 143, 8, "#FFE496", "#F0A050", 0.24)
    # Sweeping catenary suspension cables + cleanly terminated diagonal suspenders
    c.cable_quad("mid_landmark", 292, 118, 336, 78, lx - 6, 30, 2.4, "#4A74A2", steps=12)
    c.cable_quad("mid_landmark", rx + 6, 30, 624, 78, 668, 118, 2.4, "#4A74A2", steps=12)
    for si in range(4):
        sx_l = 304 + si * 18
        sx_r = 594 + si * 18
        t_l = (sx_l - 292) / (lx - 298)
        y_top_l = (1 - t_l) ** 2 * 118 + 2 * (1 - t_l) * t_l * 78 + t_l**2 * 30
        c.rect("mid_landmark", sx_l, y_top_l, 1.2, 144 - y_top_l, "#5E88B6", a=0.72)
        t_r = (sx_r - (rx + 6)) / (668 - (rx + 6))
        y_top_r = (1 - t_r) ** 2 * 30 + 2 * (1 - t_r) * t_r * 78 + t_r**2 * 118
        c.rect("mid_landmark", sx_r, y_top_r, 1.2, 144 - y_top_r, "#5E88B6", a=0.72)


def _draw_left_empire_stores_loft(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Massive terracotta-red Civil War-era brick warehouse (x=0..294, y=28..232)
    c.rect("mid_architecture", 0, 28, 294, gy - 28, grad=lin_grad(0, 28, 294, 28, "#A64E3E", "#7A342A"))
    c.rect("mid_architecture", 0, 22, 298, 7.5, "#3E2C2C")
    for dx in range(8, 292, 14):
        c.rect("mid_architecture", dx, 29.5, 4.5, 3.6, "#5C403A")
    # 170 weathered terracotta brick flecks
    for bi in range(170):
        bx = 4 + ((bi * 37 + (bi // 11) * 17) % 282)
        by = 36 + ((bi * 19 + (bi // 13) * 7) % 140)
        c.rect("mid_architecture", bx, by, 7.2, 2.5, "#C46854" if bi % 4 == 0 else "#622822" if bi % 3 == 0 else "#924436", a=0.48)
    # Cedar rooftop water tower peeking left corner
    c.rect("mid_architecture", 42, -2, 24, 18, "#8A6244")
    c.rect("mid_architecture", 42, 6, 24, 1.2, "#3E2C24")
    c.rect("mid_architecture", 45, 16, 2.2, 6, "#3E2C24")
    c.rect("mid_architecture", 61, 16, 2.2, 6, "#3E2C24")
    # Tall arched industrial factory windows across 3 loft floors (x columns: 26, 98, 170, 232)
    for row_y in (46, 94, 142):
        for wx in (24, 96, 168, 230):
            c.arch_win("mid_architecture", wx - 2, row_y - 2, 42, 34, "#4A302C")
            c.arch_win("mid_architecture", wx, row_y, 38, 30, "#2E3644")
            if (wx + row_y) % 2 == 0 or row_y == 142:
                c.arch_win("lit_night", wx + 1, row_y + 1, 36, 28, "#FFCE82", a=0.76)
            for mx in (wx + 12, wx + 25):
                c.rect("mid_architecture", mx, row_y + 4, 1.4, 26, "#4A302C")
                c.rect("lit_night", mx, row_y + 4, 1.4, 26, "#3A2A26", a=0.66)
            c.rect("mid_architecture", wx, row_y + 16, 38, 1.3, "#4A302C")
            c.rect("lit_night", wx, row_y + 16, 38, 1.3, "#3A2A26", a=0.66)
    # Black wrought-iron fire escape (crisp BOTH day & night!)
    for ry in (80, 128, 176):
        for layer in ("mid_architecture", "lit_night"):
            c.rect(layer, 162, ry, 114, 2.4, "#242830")
            c.rect(layer, 162, ry - 9, 114, 1.4, "#242830")
            for rx_o in range(166, 274, 10):
                c.rect(layer, rx_o, ry - 9, 1.2, 10, "#242830")
    # Ground-floor DUMBO Corner Coffee Roastery w/ slate-blue scalloped awning!
    c.poly("mid_architecture", [(16, 182), (144, 182), (146, 194), (14, 194)], "#36566A")
    for sx in range(14, 144, 12):
        c.ellipse("mid_architecture", sx + 6, 194, 6.2, 4.0, "#F4ECE0" if (sx // 12) % 2 else "#36566A")
    c.rect("mid_architecture", 20, 196, 120, gy - 196, "#262226")
    c.rect("lit_night", 22, 198, 116, gy - 200, "#FFD488", a=0.84)
    c.rect("mid_architecture", 22, gy - 10, 116, 10, "#6A4632")
    c.rect("lit_night", 22, gy - 10, 116, 10, "#4E3224", a=0.76)
    # Brass espresso machine & stacked ceramic cups on Roastery counter
    c.rect("mid_architecture", 38, gy - 19, 15, 9, "#C49A52", rx=1.2)
    c.rect("mid_architecture", 60, gy - 14, 6, 4.2, "#FAF4EC")
    c.rect("mid_architecture", 68, gy - 14, 6, 4.2, "#FAF4EC")
    c.rect("lit_night", 38, gy - 19, 15, 9, "#8A6232", a=0.70)
    for px in (44, 80, 116):
        c.rect("mid_architecture", px - 0.5, 197, 1.0, 11, "#463022")
        c.ellipse("mid_architecture", px, 209, 3.0, 2.2, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 198, 1.0, 10, "#463022", a=0.72)
        c.ellipse("lit_night", px, 209, 3.0, 2.2, "#FFF2BA", a=0.92)
    # Recessed warehouse iron loading doorway w/ wood double-door seam
    c.arch_win("mid_architecture", 180, 184, 72, gy - 184, "#3A363A")
    c.arch_win("mid_architecture", 188, 190, 56, gy - 190, "#4A322A")
    c.rect("mid_architecture", 215, 194, 2.0, gy - 194, "#2A1E1B")
    c.arch_win("lit_night", 198, 198, 36, 12, "#FFC26E", a=0.72)


def _draw_right_clocktower_loft(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm ochre-brick DUMBO Clocktower Loft (x=666..960, y=38..232)
    c.rect("mid_architecture", 666, 38, 294, gy - 38, grad=lin_grad(666, 38, 960, 38, "#C89862", "#9A6E44"))
    c.rect("mid_architecture", 662, 32, 298, 7.5, "#4E3A2E")
    # 160 weathered ochre brick flecks
    for bi in range(160):
        bx = 672 + ((bi * 37 + (bi // 11) * 17) % 280)
        by = 44 + ((bi * 19 + (bi // 13) * 7) % 134)
        c.rect("mid_architecture", bx, by, 7.0, 2.4, "#E2B680" if bi % 4 == 0 else "#7E5636" if bi % 3 == 0 else "#B48652", a=0.46)
    # Iconic illuminated DUMBO Clocktower roofline dial!
    cx_c, cy_c = 720.0, 18.0
    c.rect("mid_architecture", cx_c - 22, 4, 44, 30, "#D6AE78")
    c.rect("mid_architecture", cx_c - 25, 0, 50, 5.0, "#523E30")
    c.ellipse("mid_architecture", cx_c, cy_c, 10.5, 10.5, "#3E3028")
    c.ellipse("mid_architecture", cx_c, cy_c, 8.8, 8.8, "#FFF6DE")
    c.ellipse("lit_night", cx_c, cy_c, 9.0, 9.0, "#FFEAA0", a=0.92)
    for layer in ("mid_architecture", "lit_night"):
        c.beam(layer, cx_c, cy_c, cx_c, cy_c - 6.2, 1.2, "#322624")
        c.beam(layer, cx_c, cy_c, cx_c + 4.4, cy_c + 1.6, 1.1, "#322624")
    # Tall arched steel factory loft windows
    for row_y in (54, 100, 144):
        for wx in (694, 756, 824, 886):
            c.arch_win("mid_architecture", wx - 2, row_y - 2, 40, 32, "#3E302C")
            c.arch_win("mid_architecture", wx, row_y, 36, 28, "#2C3442")
            if (wx + row_y) % 2 == 0 or row_y == 144:
                c.arch_win("lit_night", wx + 1, row_y + 1, 34, 26, "#FFCE82", a=0.76)
            for mx in (wx + 11, wx + 24):
                c.rect("mid_architecture", mx, row_y + 4, 1.4, 24, "#3E302C")
                c.rect("lit_night", mx, row_y + 4, 1.4, 24, "#362824", a=0.66)
            c.rect("mid_architecture", wx, row_y + 15, 36, 1.3, "#3E302C")
            c.rect("lit_night", wx, row_y + 15, 36, 1.3, "#362824", a=0.66)
    # Wrought-iron fire escape (crisp BOTH day & night!)
    for ry in (86, 132):
        for layer in ("mid_architecture", "lit_night"):
            c.rect(layer, 686, ry, 118, 2.4, "#242830")
            c.rect(layer, 686, ry - 9, 118, 1.4, "#242830")
            for rx_o in range(690, 800, 10):
                c.rect(layer, rx_o, ry - 9, 1.2, 10, "#242830")
    # Sage-green scalloped gallery & bookshop awning w/ glowing angled spines + gooseneck lamps!
    for gx_l in (742, 846):
        c.rect("near_street", gx_l - 1, 174, 2.0, 6.0, "#242830")
        c.ellipse("near_street", gx_l, 180, 4.6, 2.4, "#3A424E")
        c.ellipse("lit_night", gx_l, 181.5, 3.6, 1.8, "#FFE89A", a=0.92)
        c.glow_halo(gx_l, 181.5, 11, "#FFE496", "#F0A050", 0.24)
    c.poly("mid_architecture", [(716, 184), (880, 184), (882, 196), (714, 196)], "#2E5E4E")
    for sx in range(714, 880, 12):
        c.ellipse("mid_architecture", sx + 6, 196, 6.2, 4.0, "#F6ECDC" if (sx // 12) % 2 else "#2E5E4E")
    c.rect("mid_architecture", 720, 198, 156, gy - 198, "#262224")
    c.rect("lit_night", 722, 200, 152, gy - 202, "#FFD286", a=0.82)
    for bi in range(18):
        bx = 730 + bi * 7.8
        bh = 10 + (bi % 3) * 3
        bcol = "#A64638" if bi % 4 == 0 else "#466E88" if bi % 3 == 0 else "#C89A46" if bi % 2 else "#426C50"
        c.rect("mid_architecture", bx, gy - bh - 4, 5.2, bh, bcol)
        c.rect("lit_night", bx, gy - bh - 4, 5.2, bh, bcol, a=0.68)


def _draw_belgian_block_street_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid irregular Belgian-block granite cobblestone Washington Street (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9A969C", "#666674"))
    # Flanking granite sidewalks (x=0..280, x=680..960)
    c.rect("ground_surface", 0, gy, 280, 44, "#C6BEB4", a=0.84)
    c.rect("ground_surface", 680, gy, 280, 44, "#C6BEB4", a=0.84)
    c.rect("ground_surface", 0, gy + 42, 280, 3.0, "#E6E0D6", a=0.72)
    c.rect("ground_surface", 680, gy + 42, 280, 3.0, "#E6E0D6", a=0.72)
    # Irregular hand-laid Belgian-block granite cobblestones in center street!
    for row in range(6):
        ry = gy + 4 + row * 13.5
        rx = 282 + (row % 2) * 10
        while rx < 672:
            cw = 16 + ((rx * 13 + row * 19) % 14)
            col = "#848490" if (rx + row) % 3 == 0 else "#AAA4A2" if (rx + row) % 2 else "#727484"
            c.rect("ground_surface", rx, ry, cw, 10.2, col, rx=2.2, a=0.74)
            rx += cw + 3.2
    # Embedded historic iron streetcar rails converging gently toward Manhattan Bridge arch!
    c.poly("ground_surface", [(444, gy), (448, gy), (420, 320), (414, 320)], "#3E424E", a=0.76)
    c.poly("ground_surface", [(512, gy), (516, gy), (546, 320), (540, 320)], "#3E424E", a=0.76)
    # 520 fine granite & mica flecks across sidewalks & Belgian blocks
    for i in range(520):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.6, 1.0, "#F6F0E6" if i % 3 else "#4A4A54", a=0.30 if i % 2 else 0.20)
    # Shimmering Blue Hour puddle reflection glints of arch lights
    for rx, rw in [(430, 56), (482, 74), (534, 52)]:
        c.wave_glint("lit_night", rx, gy + 54, rw, 2.4, "#FFD88A", 0.36)
    # Café bistro table w/ espresso cups & angled backs on chairs (left sidewalk x=96)
    c.ellipse("ground_surface", 96, gy + 24, 18, 3.0, "#6E6A66", a=0.28)
    c.rect("ground_surface", 95, gy + 10, 2.2, 14, "#2A2C34")
    c.ellipse("ground_surface", 96, gy + 9, 13, 3.2, "#F2EAE0")
    c.rect("ground_surface", 90, gy + 5.5, 4.0, 2.6, "#C45E4C")
    c.rect("ground_surface", 99, gy + 5.5, 4.0, 2.6, "#FAF4EC")
    c.rect("ground_surface", 78, gy + 14, 9, 2.2, "#3C5E58")
    c.rect("ground_surface", 78, gy + 3, 2.0, 21, "#2A2C34")
    c.rect("ground_surface", 85, gy + 15, 1.8, 9, "#2A2C34")
    c.rect("ground_surface", 105, gy + 14, 9, 2.2, "#3C5E58")
    c.rect("ground_surface", 112, gy + 3, 2.0, 21, "#2A2C34")
    c.rect("ground_surface", 105, gy + 15, 1.8, 9, "#2A2C34")
    c.poly("ground_surface", [(150, gy + 20), (158, gy), (164, gy + 20)], "#3C322C")
    c.rect("ground_surface", 153, gy + 3, 7.5, 11, "#2A3236")
    # Spoked sage touring bicycle (x=218) + terracotta planters flanking gallery (x=706, x=892)
    cx, cy = 218.0, gy + 18
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#C6BEB4")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#4A7C62")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#4A7C62")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#4A7C62")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    for px in (704, 896):
        c.poly("ground_surface", [(px - 8, gy - 10), (px + 8, gy - 10), (px + 6, gy + 5), (px - 6, gy + 5)], "#C46A52")
        c.ellipse("ground_surface", px, gy - 16, 7.2, 7.0, "#467048")
    # Cast-iron streetlamps strictly on open warehouse piers (ZERO window collisions!)
    for lx in (282, 678):
        c.rect("near_street", lx - 2.0, 162, 4.0, gy - 160, "#2A2E38")
        c.ellipse("near_street", lx, 158, 4.8, 5.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 158, 5.4, 6.0, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 158, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 164), (lx + 6, 164), (lx + 36, gy + 28), (lx - 36, gy + 28)], "#FFD888", a=0.14)
    # Sculpted autumn London plane tree tucked cleanly far right edge (zero window overlap!)
    c.botanical_tree(954, gy + 2, 92, 24, 22, "#464C34", "#84783A", "#C89844", "#E6BE58", "#44342E", "#6E564C", seed=61, bounce_glow="#FFE09C")
    for li in range(36):
        ang = li * 2.39996
        fx = 936 + math.cos(ang) * (8 + (li % 7) * 5.0)
        fy = gy + 18 + math.sin(ang) * 9.0
        c.ellipse("ground_surface", fx, fy, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.80)


def build_dumbo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/brooklyn/dumbo",
        "DUMBO",
        "Washington St. · Manhattan Bridge Arch · Empire State · Belgian Blocks",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_framed_vista(c)
    _draw_manhattan_bridge_arch(c)
    _draw_left_empire_stores_loft(c)
    _draw_right_clocktower_loft(c)
    _draw_belgian_block_street_and_props(c)
    return c.to_scene_dict()
