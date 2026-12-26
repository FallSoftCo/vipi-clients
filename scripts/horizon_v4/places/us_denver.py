"""#031 Denver, Colorado, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Mile High City museum-plate craft:
  - Rose-gold Colorado alpenglow behind Longs Peak (Diamond) & Mount Blue Sky
    snow-streaked Rocky Mountain Front Range ridges + forested foothills
  - Unobstructed Downtown Denver skyline: Republic Plaza & 1144 Fifteenth glass
    towers, Wells Fargo "Cash Register Building" curved crown, angular Denver Art
    Museum titanium shards, and gleaming 24k gold Colorado State Capitol dome
    atop a detailed neoclassical colonnade & glowing arched portico
  - Hero Beaux-Arts DENVER UNION STATION (1914): travertine ashlar courses,
    dentil cornices, balustrade parapet, Crawford Hotel wings w/ striped awnings
    & lived-in interiors, triple Palladian arched windows w/ radial voussoirs,
    fanlight spokes & chandeliers, backlit "UNION STATION" & "TRAVEL BY TRAIN"
    neon signs, plus sculpted butterfly SOM PTFE canopy & RTD A-Line train
  - LoDo red-brick brewery loft + Larimer Square roastery & bookshop +
    overhead fairy-light swags, Wynkoop sandstone & red-brick inlay plaza,
    dancing turquoise fountain, golden quaking aspen, blue spruces & bike rack!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas

# Compact 5x7 glyphs packed as pipe-delimited rows (pure filled rects, zero strokes!)
_FONT: dict[str, str] = {
    "A": ".###.|#...#|#...#|#####|#...#|#...#|#...#",
    "B": "####.|#...#|#...#|####.|#...#|#...#|####.",
    "E": "#####|#....|#....|####.|#....|#....|#####",
    "I": ".###.|..#..|..#..|..#..|..#..|..#..|.###.",
    "L": "#....|#....|#....|#....|#....|#....|#####",
    "N": "#...#|##..#|#.#.#|#..##|#...#|#...#|#...#",
    "O": ".###.|#...#|#...#|#...#|#...#|#...#|.###.",
    "R": "####.|#...#|#...#|####.|#.#..|#..#.|#...#",
    "S": ".####|#....|#....|.###.|....#|....#|####.",
    "T": "#####|..#..|..#..|..#..|..#..|..#..|..#..",
    "U": "#...#|#...#|#...#|#...#|#...#|#...#|.###.",
    "V": "#...#|#...#|#...#|#...#|#...#|.#.#.|..#..",
    "Y": "#...#|#...#|.#.#.|..#..|..#..|..#..|..#..",
    " ": ".....|.....|.....|.....|.....|.....|.....",
}


def _neon_text(c: PlaceSceneCanvas, layer: str, text: str, cx: float, y: float, px: float, gap: float, col: str, a: float = 1.0) -> None:
    char_w = 5.0 * px
    x0 = cx - (len(text) * char_w + max(0, len(text) - 1) * gap) * 0.5
    for idx, ch in enumerate(text):
        packed = _FONT.get(ch)
        if not packed:
            continue
        bx = x0 + idx * (char_w + gap)
        for ry, row in enumerate(packed.split("|")):
            rx = 0
            while rx < 5:
                if row[rx] == "#":
                    end = rx + 1
                    while end < 5 and row[end] == "#":
                        end += 1
                    c.rect(layer, bx + rx * px, y + ry * px, (end - rx) * px, px * 1.05, col, a=a)
                    rx = end
                else:
                    rx += 1


def _blue_spruce(c: PlaceSceneCanvas, tx: float, gy: float, h: float, w: float, seed: int) -> None:
    """Sculpted Colorado blue spruce from layered drooping scalloped needle boughs."""
    c.poly("ground_surface", [(tx - 5, gy + 1), (tx + 9, gy + 1), (tx + w * 0.9, gy + 12), (tx + 6, gy + 14)], "#241A2A", a=0.26)
    c.poly("near_street", [(tx - 3.0, gy + 2), (tx - 1.5, gy - h * 0.55), (tx + 1.7, gy - h * 0.55), (tx + 3.4, gy + 2)], "#4A3A34")
    for i in range(6):
        t = i / 5.0
        ty = gy - 14 - t * (h - 22)
        tw, th = w * (1.0 - t * 0.72), 11.2 - t * 2.4
        col_d, col_m, col_h = mix("#1E3C42", "#2D5258", t * 0.35), mix("#3B6A72", "#4F838C", t * 0.45), mix("#6EA0A8", "#9AC4CA", t * 0.4)
        pts = [(tx, ty - th * 0.85)] + [(tx + (-1.0 + 0.4 * s) * tw * 0.52, ty + abs(-1.0 + 0.4 * s) * 5.0 + ((i + s + seed) % 2) * 1.6) for s in range(6)]
        pts_m = [(tx - 1.1, ty - th * 0.92)] + [(tx + (-1.0 + 0.4 * s) * tw * 0.46 - 1.0, ty + abs(-1.0 + 0.4 * s) * 3.6 + ((i + s + seed) % 2) * 1.3 - 1.6) for s in range(6)]
        c.poly("near_street", pts, col_d)
        c.poly("near_street", pts_m, col_m)
        c.poly("near_street", [(tx - 1.1, ty - th * 0.88), (tx - tw * 0.42, ty + 1.4), (tx - tw * 0.12, ty - 0.6)], col_h, a=0.78)


def _draw_sky_and_rockies(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#B86E6C", "#FFE2B2", 0.0, 0.72))
    c.rect("sky_haze", 0, 74, PLACE_VB_W, 96, grad=lin_grad(0, 74, 0, 170, "#E48D7A", "#FFDAAC", 0.0, 0.34))
    for sx, sw, tilt, a0 in [(142, 46, 26, 0.16), (340, 74, 42, 0.14), (668, 62, 34, 0.15)]:
        c.poly("sky_haze", [(sx - sw * 0.5, 166), (sx + sw * 0.5, 166), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(196, 22, 232, 3.6, "#FFE8CC", 0.30)
    c.cirrus_streak(518, 18, 188, 3.0, "#FCD6CA", 0.24)
    c.cirrus_streak(768, 28, 210, 3.5, "#FFDCC8", 0.28)
    c.cumulus_bank(172, 54, 198, 20, "#8B7BA2", "#CE8E96", "#FDE0B6", a=0.40, seed=4)
    c.cumulus_bank(476, 42, 164, 15, "#9282A6", "#D2949C", "#FFE4BA", a=0.32, seed=11)
    c.cumulus_bank(784, 52, 204, 21, "#84769E", "#C88C98", "#FCD8B2", a=0.38, seed=8)
    # Quadratic-Bezier crescent moon (zero SVG arc A command!)
    mx, my = 868.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 4)},{_r(my - 7)}Q{_r(mx + 6)},{_r(my)},{_r(mx - 4)},{_r(my + 7)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 4)},{_r(my - 7)}Z", "#FFF5D8", a=0.88)
    c.glow_halo(mx, my, 18, "#FFF4CE", "#F2C088", 0.26)
    for i in range(18):
        c.ellipse("lit_night", 44 + ((i * 197 + 31) % 876), 8 + ((i * 53 + 13) % 62), 1.0 if i % 3 else 1.5, 1.0 if i % 3 else 1.5, "#FFF7DE", a=0.72 if i % 2 else 0.48)

    # Edge-to-edge Rocky Mountain Front Range (3-plane Colorado alpenglow!)
    base_y = 228.0
    c.poly("far_horizon", [(0, base_y), (0, 126), (58, 92), (118, 114), (178, 82), (242, 112), (318, 90), (392, 118), (474, 84), (546, 112), (618, 90), (696, 114), (766, 78), (836, 108), (904, 86), (960, 116), (960, base_y)], grad=lin_grad(0, 78, 0, base_y, "#8C92B0", "#5C6884"), a=0.74)
    # Massifs: Longs Peak (Diamond), central shoulder peak, Mount Blue Sky
    for pts, col, alpha in [
        ([(0, 178), (38, 118), (64, 92), (88, 90), (108, 114), (138, 124), (176, 178)], "#959CB8", 1.0),
        ([(64, 92), (88, 90), (108, 114), (138, 124), (176, 178), (82, 178), (74, 126)], "#4A5674", 1.0),
        ([(64, 92), (44, 116), (60, 118), (70, 132), (76, 108)], "#FFEAE0", 0.90),
        ([(78, 92), (88, 90), (104, 116), (90, 114)], "#FCCEB8", 0.78),
        ([(32, 128), (52, 116), (62, 136), (44, 146)], "#D8C8D2", 0.58),
        ([(124, 178), (182, 106), (214, 80), (238, 98), (264, 90), (316, 162)], "#969DB8", 1.0),
        ([(214, 80), (238, 98), (264, 90), (316, 162), (232, 178), (220, 116)], "#465270", 1.0),
        ([(214, 80), (188, 110), (206, 112), (214, 128), (220, 100)], "#FFECE0", 0.88),
        ([(244, 96), (264, 90), (284, 118), (258, 114)], "#B6CAE0", 0.78),
        ([(526, 184), (576, 116), (618, 90), (652, 106), (694, 96), (746, 72), (778, 84), (824, 128), (866, 112), (912, 86), (960, 122), (960, 184)], "#929AB6", 1.0),
        ([(618, 90), (652, 106), (670, 184), (620, 184)], "#4A5674", 1.0),
        ([(746, 72), (778, 84), (824, 128), (824, 184), (754, 184), (748, 116)], "#455270", 1.0),
        ([(912, 86), (960, 122), (960, 184), (908, 184)], "#4A5674", 1.0),
        ([(618, 90), (596, 114), (612, 116), (620, 132)], "#FFEBE0", 0.88),
        ([(746, 72), (714, 104), (734, 108), (742, 128), (750, 98)], "#FFEFE4", 0.92),
        ([(750, 78), (778, 84), (798, 112), (766, 108)], "#F8C8B8", 0.78),
        ([(716, 118), (730, 114), (738, 138), (722, 140)], "#C8D6E8", 0.62),
        ([(912, 86), (886, 114), (902, 116), (910, 130)], "#FFEAE0", 0.86),
    ]:
        c.poly("far_horizon", pts, col, a=alpha)
    c.poly("far_horizon", [(0, 228), (0, 166), (92, 154), (176, 168), (274, 158), (368, 170), (476, 156), (576, 166), (682, 152), (786, 164), (886, 150), (960, 162), (960, 228)], "#3E4A60", a=0.72)


def _draw_denver_skyline(c: PlaceSceneCanvas) -> None:
    base_y = 228.0
    for tx, tw, th, dark, lit in [
        (586, 26, 76, "#50607A", "#687B98"),
        (614, 30, 108, "#5A6C88", "#7488A6"),
        (646, 26, 116, "#4A5C76", "#647A98"),
        (722, 28, 102, "#4C607A", "#667E9A"),
        (752, 24, 86, "#5C6E88", "#7488A2"),
        (824, 24, 72, "#52627C", "#687A96"),
    ]:
        c.rect("far_horizon", tx, base_y - th, tw, th, grad=lin_grad(tx, base_y - th, tx + tw, base_y - th, lit, dark))
        c.rect("far_horizon", tx, base_y - th, 2.0, th, "#FCD9B6", a=0.42)
        c.rect("far_horizon", tx + tw * 0.52, base_y - th, tw * 0.48, th, "#344258", a=0.28)
        c.rect("far_horizon", tx + 4, base_y - th - 5, tw - 8, 5, mix(dark, "#262C3C", 0.4))
        for wy in range(int(base_y - th + 8), int(base_y - 26), 8):
            cols = max(2, int((tw - 6) // 7))
            cw = (tw - 6) / cols
            for ci in range(cols):
                if (tx + wy * 3 + ci * 5) % 4 != 0:
                    c.rect("lit_night", tx + 3 + ci * cw, wy, cw - 1.8, 2.4, "#FFE096" if (ci + wy // 8 + tx) % 2 == 0 else "#A8DAE8", a=0.68)

    # Diagonal-faceted 1144 Fifteenth glass curtain notch accent
    c.poly("far_horizon", [(614, base_y - 108), (644, base_y - 108), (644, base_y - 96)], "#B2D2E6", a=0.58)
    # Iconic Wells Fargo Center ("Cash Register Building" curved crown!)
    cx_r, cy_top = 696.0, base_y - 140.0
    c.rect("far_horizon", cx_r - 22, cy_top + 18, 44, 122, "#CFC6B8")
    c.rect("far_horizon", cx_r + 6, cy_top + 18, 16, 122, "#928A7E")
    c.path("far_horizon", f"M{_r(cx_r - 22)},{_r(cy_top + 18)}L{_r(cx_r - 22)},{_r(cy_top)}Q{_r(cx_r)},{_r(cy_top - 5)},{_r(cx_r + 22)},{_r(cy_top + 18)}Z", "#E8DFD0")
    c.path("far_horizon", f"M{_r(cx_r + 6)},{_r(cy_top + 5)}Q{_r(cx_r + 14)},{_r(cy_top + 10)},{_r(cx_r + 22)},{_r(cy_top + 18)}L{_r(cx_r + 22)},{_r(cy_top + 22)}L{_r(cx_r + 6)},{_r(cy_top + 22)}Z", "#B0A698")
    for mx_r in (-16, -8, 0, 8, 16):
        c.rect("far_horizon", cx_r + mx_r - 0.8, cy_top + 20, 1.6, 98, "#9E968A", a=0.45)
    for wy in range(int(cy_top + 24), int(base_y - 26), 8):
        c.rect("lit_night", cx_r - 17, wy, 32, 2.2, "#FFE09A" if wy % 16 == 0 else "#B2DFEE", a=0.66)

    # Intersecting Libeskind Denver Art Museum titanium prow shards (low right!)
    c.poly("far_horizon", [(710, base_y), (728, 184), (762, 174), (748, 206), (766, base_y)], "#B4BCC8")
    c.poly("far_horizon", [(728, 184), (748, 206), (766, base_y), (710, base_y)], "#7C8696")
    c.poly("far_horizon", [(728, 184), (762, 174), (754, 181), (732, 190)], "#F4F6FA", a=0.82)
    c.poly("far_horizon", [(724, 210), (748, 192), (756, 200), (730, 218)], "#2E3A4C", a=0.55)
    c.poly("lit_night", [(726, 210), (747, 194), (752, 199), (731, 215)], "#FFE4A4", a=0.42)

    # Detailed Neoclassical Colorado State Capitol + 24k Gold Dome (unobstructed!)
    dx_c, dy_c = 796.0, base_y - 102.0
    c.rect("far_horizon", dx_c - 32, dy_c + 26, 64, 76, grad=lin_grad(dx_c - 32, dy_c, dx_c + 32, dy_c, "#EFE8D6", "#C8BEA8"))
    c.rect("far_horizon", dx_c + 12, dy_c + 26, 20, 76, "#B8AE98", a=0.72)
    # Stone stringcourse bands, pediment portico, Corinthian columns & glowing arched windows
    for sy_b in (dy_c + 26, dy_c + 52, dy_c + 78, dy_c + 94):
        c.rect("far_horizon", dx_c - 34, sy_b - 1.5, 68, 3.0, "#DFD4BC")
    c.poly("far_horizon", [(dx_c - 21, dy_c + 38), (dx_c, dy_c + 28), (dx_c + 21, dy_c + 38)], "#F4ECDA")
    c.poly("far_horizon", [(dx_c - 17, dy_c + 38), (dx_c, dy_c + 31), (dx_c + 17, dy_c + 38)], "#CFC4AC")
    for ci_x in (-16, -10, -4, 2, 8, 14):
        c.rect("far_horizon", dx_c + ci_x, dy_c + 38, 2.6, 38, "#F2ECDC")
        c.rect("far_horizon", dx_c + ci_x + 1.8, dy_c + 38, 1.0, 38, "#B8AD98")
    for row_y in (dy_c + 44, dy_c + 64, dy_c + 82):
        for w_off in (-26, -18, -11, -3, 5, 13, 21):
            c.rect("far_horizon", dx_c + w_off, row_y, 4.4, 9.2, "#323842", rx=0.6)
            c.rect("lit_night", dx_c + w_off + 0.6, row_y + 0.8, 3.2, 7.6, "#FFE092", a=0.72)
    # Stepped granite Capitol entrance terrace
    c.rect("far_horizon", dx_c - 28, base_y - 8, 56, 8, "#CEC2AC")
    c.rect("far_horizon", dx_c - 24, base_y - 12, 48, 4, "#E2D6BE")
    # Rotunda colonnade drum + ribbed 24k gold dome + lantern cupola
    c.rect("far_horizon", dx_c - 18, dy_c + 10, 36, 16, "#F2ECDA")
    for col_o in (-14, -9, -4, 1, 6, 11):
        c.rect("far_horizon", dx_c + col_o, dy_c + 12, 2.2, 12, "#C2B6A0")
        c.rect("lit_night", dx_c + col_o + 2.2, dy_c + 13, 2.4, 10, "#FFE090", a=0.60)
    c.path("far_horizon", f"M{_r(dx_c - 16)},{_r(dy_c + 10)}Q{_r(dx_c - 15)},{_r(dy_c - 14)},{_r(dx_c)},{_r(dy_c - 16)}Q{_r(dx_c + 15)},{_r(dy_c - 14)},{_r(dx_c + 16)},{_r(dy_c + 10)}Z", grad=lin_grad(dx_c - 16, dy_c - 16, dx_c + 16, dy_c + 10, "#FFE680", "#C0841E"))
    for rib in (-9, -4, 2, 7):
        c.path("far_horizon", f"M{_r(dx_c + rib * 0.1)},{_r(dy_c - 15)}Q{_r(dx_c + rib * 1.15)},{_r(dy_c - 4)},{_r(dx_c + rib)},{_r(dy_c + 10)}", "#A66E18", a=0.34)
    c.ellipse("far_horizon", dx_c - 6, dy_c - 4, 3.8, 7.2, "#FFF4C0", a=0.56)
    c.rect("far_horizon", dx_c - 3.2, dy_c - 22, 6.4, 7.2, "#F6CA4E")
    c.ellipse("far_horizon", dx_c, dy_c - 23, 3.4, 2.2, "#FFE684")
    c.rect("far_horizon", dx_c - 0.8, dy_c - 31, 1.6, 8.8, "#FFE68C")
    c.glow_halo(dx_c, dy_c - 4, 34, "#FFE48A", "#E69A2C", 0.38)


def _draw_ptfe_and_rtd_train(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sculpted SOM butterfly-swoop white PTFE Train Hall wing canopy (x=86..220)
    c.path("mid_landmark", "M84,174Q118,128,150,140Q184,120,222,146L222,228L84,228Z", grad=lin_grad(84, 120, 222, 228, "#FCF9F4", "#C8C5C0"))
    c.path("mid_landmark", "M94,228L94,182Q146,144,210,168L210,228Z", "#425064")
    for rx in range(98, 214, 18):
        c.beam("mid_landmark", rx, 134 + abs(rx - 150) * 0.24, rx - 6, 178 + abs(rx - 150) * 0.14, 1.4, "#B0B4BC", a=0.72)
    c.rect("mid_landmark", 92, 186, 114, 1.0, "#7E8C9E", a=0.72)

    # Sleek silver-white RTD A-Line commuter rail car w/ bogie wheels & glowing LED marker!
    tx, ty, tw, th = 104.0, 193.0, 86.0, 31.0
    c.rect("mid_landmark", tx, ty, tw, th, grad=lin_grad(tx, ty, tx, ty + th, "#F2F4F8", "#C8CFD8"), rx=4.0)
    c.rect("mid_landmark", tx + 2, ty + 1, tw - 4, 4.0, "#3A4656", rx=1.4)
    c.rect("mid_landmark", tx, ty + 17.5, tw, 4.2, "#1E4D8C")
    c.rect("mid_landmark", tx, ty + 21.7, tw, 1.8, "#5DA4D6")
    c.beam("mid_landmark", tx + 34, ty + 1, tx + 42, ty - 7, 1.2, "#5E6876")
    c.beam("mid_landmark", tx + 42, ty - 7, tx + 30, ty - 7, 1.2, "#5E6876")
    for wi in range(4):
        wx = tx + 10 + wi * 15
        c.rect("mid_landmark", wx, ty + 7.2, 11.5, 8.6, "#22303C", rx=1.0)
        c.rect("lit_night", wx + 0.8, ty + 8.0, 9.9, 7.0, "#FFD888", a=0.80)
    c.poly("mid_landmark", [(tx + tw - 16, ty + 6), (tx + tw - 2, ty + 8), (tx + tw - 1, ty + 17.5), (tx + tw - 16, ty + 17.5)], "#1E2A36")
    c.rect("lit_night", tx + tw - 14, ty + 8.0, 9.0, 1.8, "#FFAE42", a=0.88)
    c.rect("lit_night", tx + tw - 4, ty + 23.5, 3.2, 2.4, "#FFF4CE", a=0.92)
    c.glow_halo(tx + tw - 2, ty + 24.5, 14, "#FFE8A8", "#F4A448", 0.34)
    c.rect("mid_landmark", 94, gy - 6, 112, 6, "#3C404A")
    for bx_w in (tx + 14, tx + 24, tx + 62, tx + 72):
        c.ellipse("mid_landmark", bx_w, ty + th + 1.0, 3.0, 3.0, "#2A2E36")
    for tie in range(98, 200, 10):
        c.rect("mid_landmark", tie, gy - 5, 5, 2.5, "#605A56")


def _draw_union_station(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    sx, sw, top, wing_w = 196.0, 360.0, 96.0, 84.0
    gx0, gw = sx + wing_w, sw - wing_w * 2.0

    # Left & Right Crawford Hotel Travertine Wings w/ ashlar flecks, quoins & lived-in interiors
    for w_idx, wx in enumerate((sx, sx + sw - wing_w)):
        c.rect("mid_landmark", wx, top + 28, wing_w, gy - (top + 28), grad=lin_grad(wx, top, wx + wing_w, top, "#F2E9D8", "#CEC0A6"))
        for bi in range(28):
            c.rect("mid_landmark", wx + 4 + ((bi * 31 + w_idx * 17) % int(wing_w - 16)), top + 36 + ((bi * 19 + w_idx * 13) % 94), 10 + (bi % 4) * 2.2, 4.2, "#DFD2BC" if bi % 2 == 0 else "#C8B89C", a=0.42)
        c.cornice_dentils("mid_landmark", wx - 2, top + 26, wing_w + 4, 10, "#DFCFB6", "#FFF5E2", "#4A3A34")
        for qi in range(10):
            qy, qw = top + 40 + qi * 10.5, 8.0 if qi % 2 == 0 else 5.2
            c.rect("mid_landmark", wx + 1, qy, qw, 6.2, "#DED0B8", a=0.72)
            c.rect("mid_landmark", wx + wing_w - qw - 1, qy, qw, 6.2, "#C4B49A", a=0.72)
        for px_w in (wx + 6, wx + wing_w - 11):
            c.rect("mid_landmark", px_w, top + 36, 5.2, gy - (top + 36), "#DDD0B8")
            c.rect("mid_landmark", px_w + 3.6, top + 36, 1.6, gy - (top + 36), "#B8A88E")
        for row in range(2):
            wy = top + 44 + row * 33
            for ci in range(3):
                wwx = wx + 13 + ci * 21.5
                c.rect("mid_landmark", wwx - 1.5, wy - 3.6, 18.0, 3.0, "#C6B69A")
                c.rect("mid_landmark", wwx - 0.8, wy + 20, 16.6, 2.4, "#F5ECD8")
                c.rect("mid_landmark", wwx, wy, 15.0, 20.0, "#2A343E")
                c.rect("lit_night", wwx + 1, wy + 1, 13.0, 18.0, "#FFD888" if (ci + row + w_idx) % 3 else "#FFC674", a=0.76)
                c.rect("mid_landmark", wwx + 1, wy + 1, 3.0, 18.0, "#6E5448", a=0.45)
                for mx_l, my_l, mw_l, mh_l in [(wwx + 6.9, wy, 1.2, 20.0), (wwx, wy + 9.4, 15.0, 1.2)]:
                    c.rect("mid_landmark", mx_l, my_l, mw_l, mh_l, "#2A343E")
                    c.rect("lit_night", mx_l, my_l, mw_l, mh_l, "#2A343E", a=0.90)
        # Forest-green striped awnings & lived-in Crawford shopfront displays (pendants + shelves!)
        c.scalloped_awning("mid_landmark", wx + 10, 192, wing_w - 20, 9.5, 8, "#335B4D", "#F4ECE0", "#1E1618")
        c.rect("mid_landmark", wx + 13, 204, wing_w - 26, 26, "#2C282C")
        c.rect("lit_night", wx + 15, 206, wing_w - 30, 22, "#FFD98A", a=0.80)
        # Subtle silhouetted shelves / café counter + warm pendant bulbs inside Crawford ground bays
        c.rect("mid_landmark", wx + 16, 220, wing_w - 32, 9, "#4D382E", a=0.68)
        for pd_x in (wx + 24, wx + wing_w * 0.5, wx + wing_w - 24):
            c.rect("mid_landmark", pd_x - 0.5, 204, 1.0, 7.5, "#322624")
            c.ellipse("lit_night", pd_x, 212.5, 2.2, 2.6, "#FFF8D8", a=0.92)
        for mull in range(1, 3):
            mx_w = wx + 13 + mull * (wing_w - 26) / 3.0
            c.rect("mid_landmark", mx_w, 204, 1.6, 26, "#3C302E")
            c.rect("lit_night", mx_w, 204, 1.6, 26, "#3C302E", a=0.88)

    # Central Elevated Travertine Great Hall
    c.rect("mid_landmark", gx0, top, gw, gy - top, grad=lin_grad(gx0, top, gx0 + gw, top, "#F6EEE0", "#D0C0A4"))
    for bi in range(44):
        c.rect("mid_landmark", gx0 + 6 + ((bi * 37) % int(gw - 18)), top + 16 + ((bi * 23) % 76), 12 + (bi % 4) * 2.5, 4.4, "#E2D5BE" if bi % 2 == 0 else "#C8B89C", a=0.38)
    c.cornice_dentils("mid_landmark", gx0 - 4, top, gw + 8, 13, "#E4D4BA", "#FFF8EA", "#4A3C34")
    c.rect("mid_landmark", gx0 + 4, top - 9, gw - 8, 9, "#EADCBC")
    c.rect("mid_landmark", gx0 + 2, top - 11, gw - 4, 2.5, "#FFF4DF")
    for bx in range(int(gx0 + 9), int(gx0 + gw - 9), 9):
        c.rect("mid_landmark", bx, top - 7, 4.2, 5.8, "#B4A288")
    for ux in (gx0 + 5, gx0 + gw - 5):
        c.rect("mid_landmark", ux - 3.6, top - 16, 7.2, 5.5, "#D8C8AE")
        c.ellipse("mid_landmark", ux, top - 18, 4.2, 3.0, "#EFE2CA")

    # Iconic Rooftop Crimson Neon Sign: "UNION STATION" (bright neon re-stamp on lit_night!)
    sc_cx = gx0 + gw * 0.5
    for lx_s in (-56, -24, 24, 56):
        c.rect("mid_landmark", sc_cx + lx_s - 1.2, top - 34, 2.4, 25, "#3E3438")
    c.rect("mid_landmark", sc_cx - 64, top - 37, 128, 25, "#8E2026", rx=2.6)
    c.rect("mid_landmark", sc_cx - 61, top - 34, 122, 19, "#6A161C", rx=1.8)
    c.rect("mid_landmark", sc_cx - 61, top - 34, 122, 1.8, "#FF9A86", a=0.52)
    _neon_text(c, "mid_landmark", "UNION", sc_cx, top - 31.8, 1.35, 3.2, "#FFF2C8")
    _neon_text(c, "mid_landmark", "STATION", sc_cx, top - 21.6, 0.78, 2.2, "#FFE6B4")
    _neon_text(c, "lit_night", "UNION", sc_cx, top - 31.8, 1.35, 3.2, "#FFFFFF", a=0.90)
    _neon_text(c, "lit_night", "STATION", sc_cx, top - 21.6, 0.78, 2.2, "#FFF4CE", a=0.88)
    c.glow_halo(sc_cx, top - 25, 58, "#FF6E52", "#B82228", 0.36)

    # Secondary arched bronze transom marquee: "TRAVEL BY TRAIN" (also glowing on lit_night!)
    c.rect("mid_landmark", gx0 + 18, top + 14.5, gw - 36, 8.0, "#3A2C2A", rx=1.2)
    _neon_text(c, "mid_landmark", "TRAVEL BY TRAIN", sc_cx, top + 16.0, 0.66, 1.8, "#FFE6A4", a=0.92)
    _neon_text(c, "lit_night", "TRAVEL BY TRAIN", sc_cx, top + 16.0, 0.66, 1.8, "#FFF8D4", a=0.94)
    c.glow_halo(sc_cx, top + 18.5, 36, "#FFD880", "#E88232", 0.24)

    # Soaring Triple Arched Palladian Great Hall Windows w/ radial voussoirs, fanlight spokes & chandeliers!
    for ai in range(3):
        ax, aw, ah = gx0 + 13 + ai * 58, 50.0, 70.0
        acx, acy = ax + aw * 0.5, top + 27 + aw * 0.5
        for vi in range(11):
            ang = math.pi + (vi / 10.0) * math.pi
            c.ellipse("mid_landmark", acx + math.cos(ang) * (aw * 0.5 + 2.4), acy + math.sin(ang) * (aw * 0.5 + 2.4), 3.4 if vi != 5 else 4.2, 3.4 if vi != 5 else 5.2, "#DFD0B6" if vi % 2 == 0 else "#C8B69A")
        c.arch_win("mid_landmark", ax, top + 27, aw, ah, "#2F2626")
        c.arch_win("lit_night", ax + 2.8, top + 29.8, aw - 5.6, ah - 5.6, "#FFCE72", a=0.84)
        # Interior golden oak Great Hall ticket-bar arch glow in lower third
        c.rect("mid_landmark", ax + 4, top + 80, aw - 8, 16, "#5C3C2A", a=0.58)
        # Radial fanlight spokes in arch lunette
        for sang in (math.pi * 1.25, math.pi * 1.5, math.pi * 1.75):
            fx_e, fy_e = acx + math.cos(sang) * (aw * 0.44), acy + math.sin(sang) * (aw * 0.44)
            c.beam("mid_landmark", acx, acy, fx_e, fy_e, 1.3, "#3A2F2D")
            c.beam("lit_night", acx, acy, fx_e, fy_e, 1.3, "#3A2F2D", a=0.86)
        # Hanging brass chandelier
        c.rect("mid_landmark", acx - 0.7, top + 30, 1.4, 24, "#4A3628")
        c.ellipse("lit_night", acx, top + 53, 8.2, 2.8, "#FFF6D2", a=0.94)
        for bulb_dx in (-6, -2.5, 2.5, 6):
            c.ellipse("lit_night", acx + bulb_dx, top + 51.5, 1.5, 1.5, "#FFFFFF", a=0.95)
        for bar_x in (ax + 16, ax + 34):
            c.rect("mid_landmark", bar_x, top + 30, 1.6, ah - 4, "#3A2F2D")
            c.rect("lit_night", bar_x, top + 30, 1.6, ah - 4, "#3A2F2D", a=0.88)
        for bar_y in (top + 58, top + 76):
            c.rect("mid_landmark", ax + 2.6, bar_y, aw - 5.2, 1.8, "#3A2F2D")
            c.rect("lit_night", ax + 2.6, bar_y, aw - 5.2, 1.8, "#3A2F2D", a=0.88)

    # Projecting stone colonnade awning & bronze station double-doors
    c.rect("mid_landmark", gx0 + 4, 198, gw - 8, 6.2, "#C8B69A")
    c.rect("mid_landmark", gx0 + 4, 204.2, gw - 8, 2.8, "#94846E")
    for dent in range(int(gx0 + 10), int(gx0 + gw - 10), 10):
        c.rect("mid_landmark", dent, 203.2, 3.6, 1.8, "#F2E6D0", a=0.72)
    for di in range(3):
        dx = gx0 + 25 + di * 58
        c.rect("mid_landmark", dx, 207, 26, 25, "#3B2B24")
        c.rect("lit_night", dx + 2, 209, 22, 21, "#FFE296", a=0.88)
        c.rect("mid_landmark", dx + 12.2, 209, 1.6, 21, "#4E382C")
        c.rect("lit_night", dx + 12.2, 209, 1.6, 21, "#4E382C", a=0.88)
        for hx in (dx + 9.4, dx + 14.8):
            c.rect("mid_landmark", hx, 219, 1.8, 3.2, "#D8B464")


def _draw_lodo_buildings(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left: LoDo Victorian Red-Brick Brewery Loft (x=0..92)
    lx, lw, ltop = -2.0, 94.0, 108.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#A6543E", "#7C3828"))
    c.rect("mid_architecture", lx, gy - 14, lw, 14, "#BEB09A")
    for bi in range(88):
        c.rect("mid_architecture", 2 + ((bi * 29 + (bi // 5) * 11) % 80), ltop + 14 + ((bi * 17) % 94), 7.2 + (bi % 3) * 1.4, 2.8, ("#BC6A4E", "#6C2E22", "#944834")[bi % 3], a=0.48)
    c.rect("mid_architecture", 22, ltop - 18, 16, 18, "#8A4030")
    c.rect("mid_architecture", 20, ltop - 20, 20, 3.2, "#BEB09A")
    for px_c in (25.5, 32.5):
        c.rect("mid_architecture", px_c, ltop - 25, 3.8, 5.2, "#B86E4E")
    c.cornice_dentils("mid_architecture", lx, ltop, lw + 2, 10, "#5B2C22", "#DE9E78", "#2E1614")
    for ci in range(2):
        wx = 14 + ci * 38
        c.arch_win("mid_architecture", wx, ltop + 22, 24, 30, "#2A2E36")
        c.rect("mid_architecture", wx - 1.5, ltop + 52, 27, 2.8, "#CFC2AC")
        c.arch_win("lit_night", wx + 2, ltop + 24, 20, 26, "#FFD480", a=0.76)
        for mx_l, my_l, mw_l, mh_l in [(wx + 11.2, ltop + 24, 1.6, 28), (wx + 2, ltop + 38, 20, 1.4)]:
            c.rect("mid_architecture", mx_l, my_l, mw_l, mh_l, "#2A2E36")
            c.rect("lit_night", mx_l, my_l, mw_l, mh_l, "#2A2E36", a=0.88)
    c.rect("mid_architecture", 8, ltop + 52, 74, 2.2, "#2C2830")
    c.rect("mid_architecture", 8, ltop + 43, 74, 1.6, "#2C2830")
    for rx_i in range(12, 82, 6):
        c.rect("mid_architecture", rx_i, ltop + 44, 1.2, 8.5, "#2C2830")
    c.scalloped_awning("mid_architecture", 6, 176, 80, 10, 8, "#2E5448", "#F4ECE0", "#1E1418")
    c.rect("mid_architecture", 10, 190, 72, 42, "#282224")
    c.rect("lit_night", 13, 193, 66, 36, "#FFD98A", a=0.82)
    c.ellipse("mid_architecture", 34, 218, 11, 9, "#B86634")
    c.ellipse("mid_architecture", 34, 210, 6.5, 4.5, "#DE8E50")
    c.ellipse("lit_night", 31, 214, 3.2, 5.2, "#FFE09E", a=0.48)
    for ex_p in (24, 48, 66):
        c.rect("mid_architecture", ex_p, 193, 0.9, 9, "#2E2424")
        c.ellipse("lit_night", ex_p, 203, 2.6, 3.2, "#FFF6D2", a=0.92)
    # Hanging brewery barrel blade sign clear of spruce!
    c.rect("mid_architecture", 90, 146, 14, 2.0, "#2E282C")
    c.ellipse("mid_architecture", 99, 156, 5.8, 7.2, "#7C462A")
    for hy_s in (152.5, 158.0):
        c.rect("mid_architecture", 93.4, hy_s, 11.2, 1.4, "#2E282C")

    # Right: Larimer Square Red-Brick Coffee Roastery & Bookshop (x=848..962)
    rx, rw, rtop = 848.0, 114.0, 112.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#B46446", "#843E2C"))
    c.rect("mid_architecture", rx, gy - 14, rw, 14, "#C2B29A")
    for bi in range(96):
        c.rect("mid_architecture", rx + 6 + ((bi * 31 + (bi // 5) * 13) % 98), rtop + 14 + ((bi * 19) % 92), 7.4 + (bi % 3) * 1.4, 2.8, ("#C87A56", "#6E3224", "#9C4E36")[bi % 3], a=0.46)
    c.poly("mid_architecture", [(rx + 18, rtop), (rx + 28, rtop - 12), (rx + 84, rtop - 12), (rx + 94, rtop)], "#9E5038")
    c.rect("mid_architecture", rx + 36, rtop - 9, 40, 7.5, "#E0D4BE", rx=1.2)
    c.rect("mid_architecture", rx + 82, rtop - 22, 14, 14, "#883E2C")
    c.rect("mid_architecture", rx + 80, rtop - 24, 18, 3.0, "#C4B49C")
    c.cornice_dentils("mid_architecture", rx - 2, rtop, rw + 2, 10, "#5C2C22", "#E2A67E", "#2C1614")
    for qi in range(10):
        c.rect("mid_architecture", rx, rtop + 16 + qi * 10, 7.2 if qi % 2 == 0 else 4.8, 6.0, "#DDD0B8", a=0.72)
    for ci in range(2):
        wx = rx + 18 + ci * 44
        c.arch_win("mid_architecture", wx, rtop + 22, 26, 30, "#2A3038")
        c.rect("mid_architecture", wx - 1.5, rtop + 52, 29, 2.8, "#D4C6AE")
        c.arch_win("lit_night", wx + 2, rtop + 24, 22, 26, "#FFD888", a=0.78)
        c.rect("mid_architecture", wx + 2, rtop + 24, 4.2, 26, "#7A4838", a=0.45)
        c.rect("mid_architecture", wx + 12.2, rtop + 24, 1.6, 28, "#2A3038")
        c.rect("lit_night", wx + 12.2, rtop + 24, 1.6, 28, "#2A3038", a=0.88)
    c.scalloped_awning("mid_architecture", rx + 8, 178, 92, 10, 8, "#344C5C", "#F6EEE2", "#1E1618")
    c.rect("mid_architecture", rx + 12, 192, 84, 40, "#2A2428")
    c.rect("lit_night", rx + 15, 195, 78, 34, "#FFDC8C", a=0.82)
    # Espresso machine bar counter + steaming ceramic cup inside left half of window!
    c.rect("mid_architecture", rx + 16, 217, 30, 12, "#5E3E2A")
    c.rect("mid_architecture", rx + 19, 208, 14, 9.2, "#9AA4AE", rx=1.2)
    c.rect("mid_architecture", rx + 21, 210, 10, 2.4, "#2C3038")
    c.rect("mid_architecture", rx + 36, 212.5, 5.5, 4.5, "#F6EEE2", rx=1.0)
    c.ellipse("lit_night", rx + 38.7, 209.5, 1.4, 2.4, "#FFF8EC", a=0.55)
    for s_row in (208, 219):
        c.rect("mid_architecture", rx + 50, s_row, 38, 1.6, "#5C3E2A")
        for bk in range(8):
            c.rect("mid_architecture", rx + 52 + bk * 4.4, s_row - 7.5 - (bk % 2) * 1.4, 3.6, 7.5 + (bk % 2) * 1.4, ("#B8443A", "#386878", "#D49B38", "#4A6E4E")[bk % 4], a=0.86)
    for ex_p in (rx + 28, rx + 46, rx + 70):
        c.rect("mid_architecture", ex_p, 195, 0.9, 8.5, "#2E2424")
        c.ellipse("lit_night", ex_p, 204.5, 2.5, 3.0, "#FFF6D2", a=0.92)
    c.rect("mid_architecture", rx - 14, 152, 15, 2.0, "#2C282E")
    c.rect("mid_architecture", rx - 12, 155, 9, 8.5, "#EFE6D6", rx=1.8)
    c.rect("mid_architecture", rx - 13, 163.2, 11, 1.6, "#3C3230")


def _draw_trees_and_festoons(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.botanical_tree(tx=582, gy=gy + 2, height=138, crown_rx=36, crown_ry=33, deep_col="#825420", mid_col="#CF9228", hi_col="#F2C646", rim_col="#FEF098", bark_dark="#786F66", bark_lit="#EAE2D6", seed=9, bounce_glow=True)
    for ey in range(int(gy - 46), int(gy - 12), 9):
        c.ellipse("near_street", 582 + (ey % 3 - 1) * 1.4, ey, 2.6, 0.9, "#3A322E", a=0.68)
    _blue_spruce(c, 92, gy + 2, 66, 30, seed=2)
    _blue_spruce(c, 836, gy + 2, 82, 36, seed=5)

    # Overhead Larimer Square warm-white fairy-light swags framing BOTH sides cleanly (Capitol unobstructed!)
    for x0, y0, cx_q, cy_q, x1, y1 in [(92, 134, 134, 148, 176, 142), (812, 152, 830, 160, 848, 138)]:
        c.cable_quad("near_street", x0, y0, cx_q, cy_q, x1, y1, 1.0, "#2C242A", steps=14, a=0.78)
        for i in range(1, 8):
            t = i / 8.0
            mt = 1.0 - t
            bx = mt * mt * x0 + 2 * mt * t * cx_q + t * t * x1
            by = mt * mt * y0 + 2 * mt * t * cy_q + t * t * y1 + 1.8
            c.ellipse("near_street", bx, by, 1.6, 2.0, "#FFF6D2")
            c.glow_halo(bx, by, 7.5, "#FFE69C", "#E88A38", 0.42)

    # Bronze Victorian globe streetlamps cleanly framing vista (ZERO overlap on Capitol Dome!)
    for lx in (176.0, 566.0, 846.0):
        c.poly("ground_surface", [(lx - 12, gy + 2), (lx + 12, gy + 2), (lx + 30, gy + 16), (lx + 6, gy + 18)], "#241926", a=0.22)
        c.rect("near_street", lx - 2.6, gy - 12, 5.2, 14, "#2A2B32", rx=1.2)
        c.rect("near_street", lx - 1.8, gy - 84, 3.6, 74, "#34363E")
        c.ellipse("near_street", lx, gy - 88, 5.8, 6.6, "#FFF4D2")
        c.rect("near_street", lx - 6.6, gy - 83, 13.2, 1.8, "#2A2B32")
        c.ellipse("lit_night", lx, gy - 88, 4.0, 4.6, "#FFFFFF", a=0.88)
        c.glow_halo(lx, gy - 88, 28, "#FFE69E", "#E88832", 0.46)
        c.poly("lit_night", [(lx - 8, gy - 82), (lx + 8, gy - 82), (lx + 42, gy + 26), (lx - 42, gy + 26)], grad=lin_grad(lx, gy - 82, lx, gy + 26, "#FFD880", "#E88232", 0.14, 0.0))


def _draw_wynkoop_plaza_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy - 2, 0, gy + 90, "#CFC3B0", "#A69884"))
    for px in range(-40, 1000, 74):
        c.poly("ground_surface", [(px, gy), (px + 40, gy), (px + 86, gy + 90), (px + 46, gy + 90)], "#DED4C2", a=0.22)
    # Recessed weathered red-brick Wynkoop promenade inlay strip
    c.rect("ground_surface", 0, gy + 18, PLACE_VB_W, 13.5, "#8E5A48", a=0.52)
    c.rect("ground_surface", 0, gy + 17.5, PLACE_VB_W, 1.4, "#B8A68E", a=0.72)
    c.rect("ground_surface", 0, gy + 31.0, PLACE_VB_W, 1.4, "#746250", a=0.62)
    for row in range(2):
        for bx in range(-2 + row * 8, 962, 16):
            c.rect("ground_surface", bx, gy + 19.2 + row * 6.0, 14.4, 4.8, ("#A66650", "#8C5240", "#B4745C", "#7C4838")[(bx + row * 5) % 4], a=0.68)
    for i in range(180):
        fx, fy = (i * 53 + (i % 7) * 19) % 956, gy + 2 + ((i * 29 + (i % 5) * 11) % 82)
        if not (gy + 17 <= fy <= gy + 32):
            c.rect("ground_surface", fx, fy, 4.0 + (i % 4) * 1.4, 1.6, ("#EDE2CE", "#8C7F6C", "#BAA992")[i % 3], a=0.38)
    c.rect("ground_surface", 0, gy + 64, PLACE_VB_W, 1.6, "#867056", a=0.36)

    # Wynkoop Plaza Dancing Turquoise Splash Fountain
    fx0, fw = 286.0, 180.0
    c.rect("ground_surface", fx0 - 3, gy + 36, fw + 6, 19, "#B6A894", rx=4.8)
    c.rect("ground_surface", fx0, gy + 38, fw, 15, "#2C6E7C", rx=4.0)
    c.rect("ground_surface", fx0 + 5, gy + 41, fw - 10, 9, "#4EA0B2", rx=3.0)
    for jx in range(int(fx0 + 18), int(fx0 + fw - 10), 24):
        jh = 15 + ((jx * 7) % 10)
        c.ellipse("ground_surface", jx, gy + 44 - jh * 0.48, 4.2, jh * 0.56, "#D8F6FC", a=0.34)
        c.poly("ground_surface", [(jx - 1.8, gy + 44), (jx, gy + 44 - jh), (jx + 1.8, gy + 44)], "#F2FCFF", a=0.86)
        c.ellipse("ground_surface", jx, gy + 44, 7.6, 2.2, "#D8F4FA", a=0.62)
        c.wave_glint("ground_surface", jx, gy + 47.5, 11.0, 1.5, "#C8F2FA", a=0.52)
        c.glow_halo(jx, gy + 42, 18, "#7CE8F6", "#26849E", 0.36)

    # Fallen golden aspen & cottonwood leaves
    for i in range(64):
        lx, ly = 16 + ((i * 83 + i * i * 7) % 928), gy + 3 + ((i * 23 + i * i * 5) % 78)
        if not (fx0 - 8 <= lx <= fx0 + fw + 8 and gy + 33 <= ly <= gy + 58):
            c.ellipse("ground_surface", lx, ly, 2.2 + (i % 2) * 0.9, 1.0, ("#EBB938", "#D48828", "#F4D45C", "#B86624")[i % 4], a=0.82)

    # Oak barrels & chalkboard easel outside brewery loft
    for bx in (20.0, 40.0):
        c.ellipse("ground_surface", bx + 9, gy + 18, 10, 3.0, "#241926", a=0.32)
        c.rect("ground_surface", bx, gy - 2, 15.5, 20.0, grad=lin_grad(bx, gy, bx + 15.5, gy, "#A86E42", "#6A4024"), rx=3.2)
        for hy in (gy + 2.5, gy + 13.5):
            c.rect("ground_surface", bx + 0.2, hy, 15.1, 2.0, "#343238")
    c.poly("ground_surface", [(62, gy + 20), (66, gy + 2), (76, gy + 2), (80, gy + 20)], "#383236")
    c.rect("ground_surface", 65.5, gy + 4, 11, 11.5, "#23252A")
    for cy_l in (gy + 7, gy + 10.2, gy + 13):
        c.rect("ground_surface", 67.2, cy_l, 7.6 - (cy_l % 2), 1.0, "#EDE4D0", a=0.72)

    # Sandstone planters w/ rabbitbrush & purple sage (right planter shifted clear of alpaca!)
    for px in (254.0, 518.0):
        c.ellipse("ground_surface", px + 14, gy + 15, 16, 3.4, "#241926", a=0.28)
        c.rect("ground_surface", px, gy + 1, 28, 13, grad=lin_grad(px, gy, px + 28, gy, "#DFCEB4", "#B2A086"), rx=1.4)
        c.rect("ground_surface", px - 1.5, gy - 1.2, 31, 3.0, "#EFE4CE")
        for dx, col in [(-2, "#4F6B54"), (6, "#668068"), (14, "#4A6650"), (20, "#6E866E")]:
            c.ellipse("ground_surface", px + 4 + dx, gy - 4.5, 6.2, 4.8, col)
        for fx_p, col in [(6, "#E8B83C"), (12, "#9268A2"), (19, "#F0C84C"), (23, "#7E5890")]:
            c.ellipse("ground_surface", px + fx_p, gy - 8.2, 2.6, 2.2, col)

    # Wooden plaza bench
    bx_b, by_b = 588.0, gy + 10.0
    c.ellipse("ground_surface", bx_b + 24, by_b + 12, 26, 3.2, "#241926", a=0.26)
    for dy_s, col_s, ex_s in [(-6, "#9A6842", 0), (-1.4, "#825434", 0), (3.2, "#AD7A50", 1)]:
        c.rect("ground_surface", bx_b - ex_s, by_b + dy_s, 48 + ex_s * 2, 3.5, col_s)
    for leg in (bx_b + 5, bx_b + 41):
        c.rect("ground_surface", leg, by_b - 7, 3.0, 18.0, "#34323A")

    # Bistro café table & chairs + warm candle outside Roastery
    tx_c, ty_c = 876.0, gy + 15.0
    c.ellipse("ground_surface", tx_c + 18, ty_c + 11, 28, 4.2, "#241926", a=0.26)
    c.rect("ground_surface", tx_c + 16.5, ty_c - 6, 3.0, 16.0, "#2E2C34")
    c.ellipse("ground_surface", tx_c + 18, ty_c - 6, 13.5, 3.8, "#F2EAE0")
    c.ellipse("ground_surface", tx_c + 18, ty_c - 6.8, 13.5, 3.2, "#FFF8EC")
    c.rect("ground_surface", tx_c + 16.5, ty_c - 11.2, 3.0, 4.2, "#FFF2C8")
    c.glow_halo(tx_c + 18, ty_c - 12, 12, "#FFE48A", "#E88232", 0.42)
    for cx_ch in (tx_c + 2.0, tx_c + 34.0):
        c.rect("ground_surface", cx_ch - 4.5, ty_c - 12, 9.0, 2.2, "#423C3E")
        c.rect("ground_surface", cx_ch - 4.5, ty_c - 4, 9.0, 2.4, "#5C463A")
        c.rect("ground_surface", cx_ch - 4.2, ty_c - 12, 1.8, 22, "#2E2C34")
        c.rect("ground_surface", cx_ch + 2.4, ty_c - 4, 1.8, 14, "#2E2C34")

    # Commuter bicycle w/ spoked rims, headlamp & rear reflector beside Denver rack
    rx_k, ry_k = 786.0, gy + 18.0
    c.path("ground_surface", f"M{_r(rx_k)},{_r(ry_k)}L{_r(rx_k)},{_r(ry_k - 16)}Q{_r(rx_k + 8)},{_r(ry_k - 22)},{_r(rx_k + 16)},{_r(ry_k - 16)}L{_r(rx_k + 16)},{_r(ry_k)}", "#B4BCC4", a=0.78)
    for wx_b in (rx_k - 8, rx_k + 20):
        c.ellipse("ground_surface", wx_b, ry_k - 7.5, 7.6, 7.6, "#2C3038")
        c.ellipse("ground_surface", wx_b, ry_k - 7.5, 5.4, 5.4, "#C2BEB4")
        c.beam("ground_surface", wx_b - 5.0, ry_k - 7.5, wx_b + 5.0, ry_k - 7.5, 0.7, "#565C66")
        c.beam("ground_surface", wx_b, ry_k - 12.5, wx_b, ry_k - 2.5, 0.7, "#565C66")
    for x0, y0, x1, y1, col in [(rx_k - 8, ry_k - 7.5, rx_k + 6, ry_k - 15.5, "#C84A3A"), (rx_k + 6, ry_k - 15.5, rx_k + 20, ry_k - 7.5, "#C84A3A"), (rx_k - 8, ry_k - 7.5, rx_k + 8, ry_k - 7.5, "#C84A3A"), (rx_k + 20, ry_k - 7.5, rx_k + 18, ry_k - 20.5, "#3A3C42")]:
        c.beam("ground_surface", x0, y0, x1, y1, 1.7, col)
    c.rect("ground_surface", rx_k + 14.5, ry_k - 21.8, 7.2, 2.0, "#3A3C42")
    c.rect("ground_surface", rx_k + 1.2, ry_k - 19.2, 6.2, 2.0, "#5C3C2A")
    c.ellipse("lit_night", rx_k + 21.5, ry_k - 19.2, 1.6, 1.6, "#FFF4CE", a=0.92)
    c.ellipse("lit_night", rx_k - 13.5, ry_k - 10.5, 1.4, 1.4, "#FF5244", a=0.88)

    for sx, r_s, col, a0 in [(376, 102, "#FFDA82", 0.30), (48, 52, "#FFD278", 0.24), (898, 58, "#FFD47E", 0.26)]:
        c.ellipse("lit_night", sx, gy + 12, r_s, 18, grad=rad_grad(sx, gy + 12, r_s, col, "#E88232", a0, 0.0))


def build_denver() -> dict[str, Any]:
    c = PlaceSceneCanvas(place_id="us/denver", name="Denver", subtitle="Union Station · Front Range · Mile High City", ground_y=PLACE_GROUND_Y)
    _draw_sky_and_rockies(c)
    _draw_denver_skyline(c)
    _draw_ptfe_and_rtd_train(c)
    _draw_union_station(c)
    _draw_lodo_buildings(c)
    _draw_trees_and_festoons(c)
    _draw_wynkoop_plaza_and_props(c)
    return c.to_scene_dict()
