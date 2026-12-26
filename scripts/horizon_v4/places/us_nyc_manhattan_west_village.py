"""#055 West Village, Manhattan, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Grove St. & Bleecker St. Federalist Village plate (shard-02!):
  - Luminous amber-peach-violet October dusk w/ sun shafts, cirrus wisps,
    layered cumulus banks, crescent moon, dispersed Blue Hour stars & songbirds
  - Overhead warm Edison festoon string lights draped gracefully across the
    intimate tree-lined Village street
  - Staggered 19th-century Federalist red-brick, cream-stucco & sage townhouses
    w/ sloped slate mansards, white dormers, brick chimneys w/ woodsmoke, black
    louvered shutters, marble lintels, glossy painted doors w/ elliptical
    fanlights, climbing Boston ivy (clear of glowing windows!) & brass lamps:
    - Left (x=0..256): Federal brick townhouse + corner French Bakery w/
      burgundy scalloped awning, golden pastries on ceramic stands & pendants
    - Center (x=256..680): Crooked Village corner rowhouses w/ carved brownstone
      stoop, sunken glowing Jazz Cellar doorway under dark-green awning & warm
      parlor bay windows w/ drapery edges
    - Right (x=680..960): Ochre-stucco & brick Village Bookshop & Café w/
      teal/cream awning, angled colored book spines, pendants & copper downspout
  - Irregular hand-laid slate/granite Village cobblestone lane (580 flecks!),
    sidewalk bistro table w/ espresso cups, spoked coral bike w/ wicker basket,
    terracotta mum planters, copper-topped lamps strictly in open seams &
    scattered golden-angle autumn maple leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_festoons(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy + 4, grad=lin_grad(0, 0, 0, gy + 4, "#4C447C", "#FFD2A4", 0.0, 0.88))
    c.rect("sky_haze", 0, 32, PLACE_VB_W, 92, grad=lin_grad(0, 32, 0, 124, "#E48272", "#FFD69C", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 92, 134, 96, grad=rad_grad(480, 92, 134, "#FFF4CE", "#F29064", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(380, 44, -22, 0.12), (480, 72, 12, 0.12), (610, 48, 36, 0.09)]:
        c.poly("sky_haze", [(sx - sw * 0.5, gy), (sx + sw * 0.5, gy), (sx + sw * 0.5 + tilt + 30, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE4BE", a=a0)
    c.cirrus_streak(224, 20, 206, 3.4, "#FFE6CA", 0.30)
    c.cumulus_bank(396, 38, 174, 16, "#766898", "#D4868E", "#FFE0B6", a=0.36, seed=19)
    mx, my = 876.0, 22.0
    c.path("sky_haze", f"M{_r(mx - 3.4)},{_r(my - 6.0)}Q{_r(mx + 5.2)},{_r(my)},{_r(mx - 3.4)},{_r(my + 6.0)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.4)},{_r(my - 6.0)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2C088", 0.28)
    for i in range(28):
        sx = 34 + ((i * 223 + (i % 5) * 61 + 19) % 892)
        sy = 6 + ((i * 29 + (i // 3) * 11) % 44)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # Intimate overhead Village Edison festoon lights crisscrossing gently across lane
    for y0, ym, y1, count in [(74, 102, 68, 9), (60, 86, 62, 8)]:
        c.cable_quad("near_street", 0, y0, 480, ym, PLACE_VB_W, y1, 1.0, "#2C242E", steps=20, a=0.78)
        for i in range(count):
            t = (i + 0.5) / float(count)
            fx = (1 - t) ** 2 * 0 + 2 * (1 - t) * t * 480 + t**2 * PLACE_VB_W
            fy = (1 - t) ** 2 * y0 + 2 * (1 - t) * t * ym + t**2 * y1
            c.ellipse("near_street", fx, fy + 2.0, 1.9, 2.2, "#FFF0BA")
            c.ellipse("lit_night", fx, fy + 2.0, 2.4, 2.7, "#FFE89A", a=0.92)
            c.glow_halo(fx, fy + 2.0, 10, "#FFE496", "#F0A050", 0.22)


def _draw_federalist_window(c: PlaceSceneCanvas, wx: float, wy: float, ww: float, wh: float, shutter: bool = True) -> None:
    if shutter:
        c.rect("mid_architecture", wx - 6.5, wy, 5.2, wh, "#262C36")
        c.rect("mid_architecture", wx + ww + 1.3, wy, 5.2, wh, "#262C36")
    c.rect("mid_architecture", wx - 2, wy - 4.0, ww + 4, 4.0, "#EFE6D4")
    c.rect("mid_architecture", wx - 1, wy + wh, ww + 2, 2.8, "#DFD4C0")
    c.rect("mid_architecture", wx, wy, ww, wh, "#2E3644")
    c.rect("lit_night", wx + 1, wy + 1, ww - 2, wh - 2, "#FFD082", a=0.80)
    c.rect("lit_night", wx + 1, wy + 1, 4.6, wh - 2, "#9A5E42", a=0.42)
    c.rect("lit_night", wx + ww - 5.6, wy + 1, 4.6, wh - 2, "#9A5E42", a=0.42)
    c.rect("mid_architecture", wx + ww * 0.5 - 0.8, wy, 1.6, wh, "#EFE6D4")
    c.rect("mid_architecture", wx, wy + wh * 0.48, ww, 1.3, "#EFE6D4")
    c.rect("lit_night", wx + ww * 0.5 - 0.8, wy, 1.6, wh, "#3E2C24", a=0.68)
    c.rect("lit_night", wx, wy + wh * 0.48, ww, 1.3, "#3E2C24", a=0.64)


def _draw_rowhouses(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 5 staggered 19th-century West Village rowhouses spanning 0..960
    blocks = [
        (0, 134, 96, "#A64E3E", "#7C362C", "#423C4A"),
        (134, 122, 104, "#C68868", "#9E664C", "#3A3E4C"),
        (256, 146, 92, "#D8C8AE", "#B0A088", "#424654"),
        (402, 140, 100, "#9E4638", "#743026", "#3E3A46"),
        (542, 136, 94, "#687E72", "#4C6056", "#384048"),
        (678, 140, 102, "#D4AE74", "#AC8652", "#443A3C"),
        (818, 142, 96, "#A85240", "#7E3A2E", "#3C3644"),
    ]
    for bx, bw, top, c1, c2, roof_col in blocks:
        c.rect("mid_architecture", bx, top, bw, gy - top, grad=lin_grad(bx, top, bx + bw, top, c1, c2))
        c.rect("mid_architecture", bx - 2, top - 6, bw + 4, 6.8, "#EFE4D0")
        c.poly("mid_architecture", [(bx - 2, top - 6), (bx + 12, top - 28), (bx + bw - 12, top - 28), (bx + bw + 2, top - 6)], roof_col)
        # Brick chimney w/ soft watercolor smoke curl on select houses
        if bx in (0, 402, 678):
            c.rect("mid_architecture", bx + 18, top - 44, 12, 20, "#8E4438")
            c.ellipse("sky_haze", bx + 28, top - 50, 5.5, 3.6, "#F6EAE2", a=0.34)
        # White gabled roof dormer
        dm = bx + bw * 0.5 - 12
        c.rect("mid_architecture", dm, top - 24, 24, 18, "#EFE6D4")
        c.poly("mid_architecture", [(dm - 2, top - 24), (dm + 12, top - 34), (dm + 26, top - 24)], roof_col)
        c.rect("mid_architecture", dm + 5, top - 20, 14, 12, "#2E3644")
        c.rect("lit_night", dm + 6, top - 19, 12, 10, "#FFD484", a=0.80)
    # 210 weathered brick/stucco flecks across staggered townhouses
    for si in range(210):
        bx = 4 + ((si * 43 + (si // 11) * 19) % 950)
        by = 108 + ((si * 17 + (si // 9) * 7) % 68)
        c.rect("mid_architecture", bx, by, 6.4, 2.2, "#F6EAD4" if si % 4 == 0 else "#5A3028" if si % 3 == 0 else "#B8907A", a=0.36)
    # Copper downspouts dividing facades
    for dx_p in (134, 256, 402, 542, 678, 818):
        c.rect("mid_architecture", dx_p - 1.5, 100, 3.0, gy - 100, "#5C7C74")
    # Shuttered Federalist upper windows
    for bx, bw, top, *_ in blocks:
        for wx_o in (bw * 0.24 - 11, bw * 0.72 - 11):
            _draw_federalist_window(c, bx + wx_o, top + 18, 22, 26, shutter=True)
            if top <= 96:
                _draw_federalist_window(c, bx + wx_o, top + 54, 22, 26, shutter=False)
    # Left corner French Bakery (x=14..234)
    c.poly("mid_architecture", [(14, 180), (120, 180), (122, 192), (12, 192)], "#7A2E38")
    for sx in range(12, 120, 12):
        c.ellipse("mid_architecture", sx + 6, 192, 6.2, 4.0, "#F6EBD8" if (sx // 12) % 2 else "#7A2E38")
    c.rect("mid_architecture", 18, 194, 98, gy - 194, "#262224")
    c.rect("lit_night", 20, 196, 94, gy - 198, "#FFD488", a=0.84)
    c.rect("mid_architecture", 20, gy - 8, 94, 8, "#6E4A36")
    c.rect("lit_night", 20, gy - 8, 94, 8, "#523626", a=0.76)
    for px in (38, 67, 96):
        c.rect("mid_architecture", px - 8, gy - 10, 16, 2.2, "#F6F0E6")
        c.ellipse("mid_architecture", px, gy - 13, 6.8, 3.4, "#DC9248")
        c.ellipse("lit_night", px, gy - 13, 6.8, 3.4, "#A6602A", a=0.58)
        c.rect("mid_architecture", px - 0.5, 195, 1.0, 10, "#463022")
        c.ellipse("mid_architecture", px, 206, 2.6, 1.9, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 196, 1.0, 9, "#463022", a=0.72)
        c.ellipse("lit_night", px, 206, 2.8, 2.0, "#FFF2BA", a=0.92)
    # Glossy painted Federalist stoop doors w/ fanlights & carved steps (x=176, 308, 590)
    for dx_d, dcol in [(176, "#2C5E48"), (308, "#283E62"), (590, "#7A2E38")]:
        c.arch_win("mid_architecture", dx_d, 182, 34, gy - 182, dcol)
        c.arch_win("lit_night", dx_d + 6, 188, 22, 9, "#FFD888", a=0.82)
        c.ellipse("mid_architecture", dx_d + 26, 210, 1.6, 1.6, "#E8BA54")
        for si in range(3):
            c.rect("mid_architecture", dx_d - 4 - si * 3, gy - 10 + si * 3.4, 42 + si * 6, 3.4, "#B8AE9E" if si % 2 else "#CFC6B6")
    # Center sunken glowing Jazz Cellar doorway w/ descending steps, rail, brass horn & pendants!
    c.poly("mid_architecture", [(418, 182), (528, 182), (530, 194), (416, 194)], "#244A3C")
    for sx in range(416, 528, 12):
        c.ellipse("mid_architecture", sx + 6, 194, 6.2, 4.0, "#F6ECDC" if (sx // 12) % 2 else "#244A3C")
    c.rect("mid_architecture", 424, 196, 98, gy - 196, "#221E20")
    c.rect("lit_night", 426, 198, 94, gy - 200, "#FFC972", a=0.84)
    for si in range(3):
        c.rect("mid_architecture", 434, gy - 12 + si * 4, 78, 3.8, "#5A524C" if si % 2 else "#766E68")
        c.rect("lit_night", 434, gy - 12 + si * 4, 78, 3.8, "#4A3C32", a=0.68)
    for px in (448, 473, 498):
        c.rect("mid_architecture", px - 0.5, 197, 1.0, 9, "#463022")
        c.ellipse("mid_architecture", px, 207, 2.6, 1.9, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 198, 1.0, 8, "#463022", a=0.72)
        c.ellipse("lit_night", px, 207, 2.8, 2.0, "#FFF2BA", a=0.92)
    c.rect("mid_architecture", 412, 152, 12, 22, "#244A3C", rx=1.6)
    c.ellipse("mid_architecture", 418, 165, 3.0, 2.4, "#E8BA54")
    c.rect("mid_architecture", 417.5, 156, 1.8, 9.0, "#E8BA54")
    c.glow_halo(418, 163, 12, "#FFE69C", "#54A488", 0.22)
    # Right Village Bookshop & Café (x=696..944)
    c.poly("mid_architecture", [(696, 180), (944, 180), (946, 192), (694, 192)], "#2C5E64")
    for sx in range(694, 944, 12):
        c.ellipse("mid_architecture", sx + 6, 192, 6.2, 4.0, "#F6ECDC" if (sx // 12) % 2 else "#2C5E64")
    c.rect("mid_architecture", 700, 194, 240, gy - 194, "#262224")
    c.rect("lit_night", 702, 196, 236, gy - 198, "#FFD082", a=0.82)
    for bi in range(28):
        bx = 710 + bi * 7.8
        bh = 10 + (bi % 3) * 3
        bcol = "#A64638" if bi % 4 == 0 else "#466E88" if bi % 3 == 0 else "#C89A46" if bi % 2 else "#426C50"
        c.rect("mid_architecture", bx, gy - bh - 4, 5.2, bh, bcol)
        c.rect("lit_night", bx, gy - bh - 4, 5.2, bh, bcol, a=0.68)
    for px in (742, 820, 898):
        c.rect("mid_architecture", px - 0.5, 195, 1.0, 9, "#463022")
        c.ellipse("mid_architecture", px, 205, 2.6, 1.9, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 196, 1.0, 8, "#463022", a=0.72)
        c.ellipse("lit_night", px, 205, 2.8, 2.0, "#FFF2BA", a=0.92)
    # Organic climbing Boston ivy strictly on blank masonry seams (ZERO window overlap!)
    for ivx in (132, 540, 676):
        c.cable_quad("mid_architecture", ivx, gy - 8, ivx - 5, 174, ivx + 4, 126, 1.4, "#3E2E26", steps=9)
        for bi in range(18):
            ang = bi * 2.39996
            c.ellipse("mid_architecture", ivx + math.cos(ang) * 5.2, 130 + bi * 5.2, 2.6, 2.0, "#AC3630" if bi % 4 == 0 else "#CE8438" if bi % 3 == 0 else "#34643E", a=0.90)


def _draw_cobblestones_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Irregular hand-laid slate/granite Village cobblestones (y=232..320 — zero brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C6BEB4", "#686876"))
    c.rect("ground_surface", 0, gy + 44, PLACE_VB_W, 44, "#747482", a=0.72)
    for row in range(3):
        ry = gy + 46 + row * 13.5
        rx = 6 + (row % 2) * 14
        while rx < 944:
            cw = 20 + ((rx * 13 + row * 19) % 18)
            col = "#848290" if (rx + row) % 3 == 0 else "#AAA4A4" if (rx + row) % 2 else "#727282"
            c.rect("ground_surface", rx, ry, cw, 10.2, col, rx=2.4, a=0.72)
            rx += cw + 3.6
    for i in range(700):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, "#F6F0E6" if i % 3 else "#4A4852", a=0.30 if i % 2 else 0.20)
    for rx in (252, 480, 676):
        c.wave_glint("lit_night", rx, gy + 60, 62, 2.4, "#FFD88A", 0.34)
    # Sidewalk café bistro table w/ espresso cups & chairs (x=88), planters, spoked coral bike & fallen leaves!
    c.ellipse("ground_surface", 88, gy + 24, 18, 3.0, "#6E6A66", a=0.28)
    c.rect("ground_surface", 87, gy + 10, 2.2, 14, "#2A2C34")
    c.ellipse("ground_surface", 88, gy + 9, 13, 3.2, "#F2EAE0")
    c.rect("ground_surface", 82, gy + 5.5, 4.0, 2.6, "#C45E4C")
    c.rect("ground_surface", 91, gy + 5.5, 4.0, 2.6, "#FAF4EC")
    c.rect("ground_surface", 70, gy + 14, 9, 2.2, "#3C5E58")
    c.rect("ground_surface", 70, gy + 3, 2.0, 21, "#2A2C34")
    c.rect("ground_surface", 97, gy + 14, 9, 2.2, "#3C5E58")
    c.rect("ground_surface", 104, gy + 3, 2.0, 21, "#2A2C34")
    for px in (392, 534):
        c.poly("ground_surface", [(px - 8, gy - 10), (px + 8, gy - 10), (px + 6, gy + 5), (px - 6, gy + 5)], "#C46A52")
        c.ellipse("ground_surface", px, gy - 15, 7.2, 5.2, "#D8823A")
        c.ellipse("ground_surface", px, gy - 17, 3.8, 2.8, "#F2BA54")
    cx, cy = 776.0, gy + 16
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#C6BEB4")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#D66454")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#D66454")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#D66454")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    # 2 copper-topped Village lamps w/ wrought-iron crossbars strictly in open seams!
    for lx in (254, 676):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.rect("near_street", lx - 6.5, 170, 13, 1.8, "#2A2E38")
        c.poly("near_street", [(lx - 5.5, 160), (lx + 5.5, 160), (lx, 152)], "#4A7C70")
        c.ellipse("near_street", lx, 162, 4.4, 4.8, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.0, 5.4, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)
    for li in range(72):
        ang = li * 2.39996
        base = 248 if li < 36 else 676
        c.ellipse("ground_surface", base + math.cos(ang) * (10 + (li % 10) * 5.2), gy + 20 + math.sin(ang) * 10.5, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.80)


def build_west_village() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/manhattan/west_village",
        "West Village",
        "Grove & Bleecker · Federalist Rowhouses · Jazz Cellar · Festoons",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_festoons(c)
    _draw_rowhouses(c)
    _draw_cobblestones_and_props(c)
    return c.to_scene_dict()
