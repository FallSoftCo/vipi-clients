"""#046 Brooklyn, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Brooklyn Borough Hall & Cadman Plaza plate (shard-02!):
  - Luminous golden-peach-indigo Brooklyn dusk w/ sun shafts, cirrus wisps,
    layered cumulus banks, crescent moon, dispersed Blue Hour stars & gulls
  - Far-horizon Brooklyn icons: blue-steel MANHATTAN BRIDGE arch & suspension
    tower (left), ONE HANSON PLACE stepped clocktower w/ backlit dials, dark
    bronze-and-gold THE BROOKLYN TOWER neo-Gothic crown & Downtown Brooklyn
    skyline w/ warm Blue Hour window grids
  - Hero BROOKLYN BOROUGH HALL (1848 Greek-Revival Tuckahoe-marble civic temple):
    broad granite staircase, 6 fluted Corinthian portico columns, classical
    pediment & relief crest, 180 marble ashlar flecks, mullioned backlit civic
    windows & iconic verdigris-copper octagonal cupola w/ gilded lantern finial
  - Distinct flanking Brooklyn corner avenues (strictly clear of trees & lamps!):
    - Left (x=0..228): Red-brick Brooklyn Heights Bakery & Bookshop w/ scalloped
      forest-green/burgundy awnings, tiered pastry & book-spine window displays,
      copper downspout, cornice dentils & rooftop cedar water tower
    - Right (x=706..960): Cream-limestone & terracotta Vinyl & Espresso corner w/
      striped awning, glowing LP sleeve vitrine, hanging pendants, teal vertical
      blade sign & upper apartment windows w/ wrought-iron fire escape
  - Civic plaza & street life: green-globe Borough Hall subway stair kiosk, NYC
    park benches, red fire hydrant, blue USPS mailbox, spoked commuter bike on
    hoop rack, twin-globe park lamps in open piers, 2 sculpted autumn London
    plane trees in open plaza pockets, 680 granite/mica sidewalk flecks, wet
    Blue Hour reflection glints & golden-angle fallen autumn leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_backdrop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy + 4, grad=lin_grad(0, 0, 0, gy + 4, "#54528A", "#FFD6AA", 0.0, 0.88))
    c.rect("sky_haze", 0, 74, PLACE_VB_W, 128, grad=lin_grad(0, 74, 0, 202, "#E48676", "#FFDBA4", 0.0, 0.34))
    c.ellipse("sky_haze", 322, 168, 120, 108, grad=rad_grad(322, 168, 120, "#FFF6D2", "#F49468", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(248, 46, -24, 0.13), (324, 72, 16, 0.13), (496, 56, 40, 0.09)]:
        c.poly("sky_haze", [(sx - sw * 0.5, gy), (sx + sw * 0.5, gy), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE6C0", a=a0)
    c.cirrus_streak(196, 22, 204, 3.4, "#FFE8CE", 0.32)
    c.cirrus_streak(688, 24, 212, 3.6, "#F8CAD2", 0.28)
    c.cumulus_bank(334, 46, 174, 18, "#7C72A0", "#DA9094", "#FFE0B6", a=0.38, seed=19)
    c.cumulus_bank(748, 44, 170, 17, "#706896", "#CC8890", "#FCD8B4", a=0.32, seed=29)
    mx, my = 886.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(244, 52, 0.80), (266, 44, 0.62), (618, 40, 0.72)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#423448", a=0.66)
    for i in range(30):
        sx = 28 + ((i * 227 + (i % 5) * 61 + 13) % 904)
        sy = 8 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 58)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # Distant blue-steel MANHATTAN BRIDGE tower & sweeping suspension cable (left gap x=228..356)
    bx = 278.0
    c.rect("far_horizon", bx - 10, 86, 4.2, gy - 86, "#4E78A4", a=0.80)
    c.rect("far_horizon", bx + 5.8, 86, 4.2, gy - 86, "#3C6288", a=0.82)
    c.rect("far_horizon", bx - 12, 84, 24, 3.8, "#5A86B4", a=0.86)
    c.rect("far_horizon", bx - 10, 114, 20, 3.4, "#4E78A4", a=0.84)
    c.rect("far_horizon", bx - 10, 148, 20, 3.4, "#4E78A4", a=0.84)
    c.ellipse("far_horizon", bx, 80, 4.2, 4.2, "#6E98C6", a=0.86)
    c.ellipse("lit_night", bx, 78, 1.8, 1.8, "#FF6670", a=0.92)
    c.cable_quad("far_horizon", 222, 162, 250, 126, bx - 8, 87, 1.4, "#5A84B2", steps=10, a=0.76)
    c.cable_quad("far_horizon", bx + 8, 87, 326, 134, 376, 160, 1.4, "#5A84B2", steps=10, a=0.76)
    for si in range(6):
        sx = 232 + si * 24
        if abs(sx - bx) > 8:
            top_y = 148 - (1.0 - abs(sx - bx) / 68.0) * 58
            c.rect("far_horizon", sx, max(92.0, top_y), 1.0, 162 - max(92.0, top_y), "#6E94BA", a=0.58)
    c.rect("far_horizon", 222, 162, 152, 4.0, "#4A6E94", a=0.84)
    c.rect("far_horizon", 222, 166, 152, 1.4, "#2F4A6A", a=0.55)

    # Downtown Brooklyn far skyline (tucked gracefully behind Borough Hall & plaza pockets)
    towers = [
        (338, 116, 26, "#7A7498"), (368, 96, 30, "#6C7296"), (402, 108, 24, "#807A9E"),
        (536, 106, 28, "#787296"), (568, 88, 26, "#666C90"), (662, 102, 28, "#767092"),
        (692, 122, 24, "#827A9E"),
    ]
    for tx, ty, tw, col in towers:
        c.rect("far_horizon", tx, ty, tw, gy - ty, col, a=0.84)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, gy - ty, "#484A6A", a=0.44)
        for wy in range(ty + 6, int(gy) - 48, 8):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx * 5 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.6, 2.8, "#FFE6A6" if (wx + wy) % 3 else "#F8CCA0", a=0.68)

    # Iconic dark bronze & black neo-Gothic THE BROOKLYN TOWER w/ stepped Gothic crown!
    bt, bw = 598.0, 26.0
    c.rect("far_horizon", bt, 44, bw, gy - 44, grad=lin_grad(bt, 44, bt + bw, 44, "#4C4454", "#242230"))
    for fx in (bt + 4, bt + 10, bt + 16, bt + 22):
        c.rect("far_horizon", fx, 44, 1.4, gy - 44, "#B89460", a=0.68)
    c.poly("far_horizon", [(bt - 1, 44), (bt + 4, 30), (bt + bw - 4, 30), (bt + bw + 1, 44)], "#302A3A")
    # Crisp neo-Gothic pointed crown pinnacles catching warm gold sunset rim
    for px, ph in [(bt + 5, 19), (bt + 11, 14), (bt + 17, 19)]:
        c.poly("far_horizon", [(px - 1.6, 30), (px + 1.6, 30), (px + 0.4, ph), (px - 0.4, ph)], "#C8A064", a=0.90)
    c.rect("far_horizon", bt + 6, 26, bw - 12, 4.5, "#C8A064", a=0.84)
    for wy in range(52, int(gy) - 62, 7):
        c.rect("lit_night", bt + 6, wy, 3.0, 2.8, "#FFE0A0", a=0.72)
        c.rect("lit_night", bt + 17, wy, 3.0, 2.8, "#FFD690", a=0.60)
    c.rect("lit_night", bt + 9, 32, 8, 9, "#FFE8A8", a=0.62)

    # Iconic ONE HANSON PLACE (Williamsburgh Savings Bank Clocktower, x=628..658)
    hx, hw = 630.0, 26.0
    c.rect("far_horizon", hx, 82, hw, gy - 82, "#DFD2BE")
    c.rect("far_horizon", hx + hw * 0.68, 82, hw * 0.32, gy - 82, "#A89A8A", a=0.62)
    c.rect("far_horizon", hx + 3, 62, hw - 6, 20, "#EDE2CE")
    c.poly("far_horizon", [(hx + 5, 62), (hx + 13, 44), (hx + 21, 62)], "#C8A25C")
    c.ellipse("far_horizon", hx + 13, 72, 5.2, 5.2, "#FFF6DE")
    c.ellipse("lit_night", hx + 13, 72, 5.2, 5.2, "#FFEAA0", a=0.90)
    c.beam("far_horizon", hx + 13, 72, hx + 13, 68.2, 1.0, "#382C2E")
    c.beam("far_horizon", hx + 13, 72, hx + 15.8, 72.8, 0.9, "#382C2E")
    c.beam("lit_night", hx + 13, 72, hx + 13, 68.2, 1.0, "#382C2E")
    c.beam("lit_night", hx + 13, 72, hx + 15.8, 72.8, 0.9, "#382C2E")


def _draw_borough_hall(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    bx, bw, cx = 368.0, 224.0, 480.0
    top = 132.0
    # Base marble plinth & grand front granite staircase
    c.rect("mid_landmark", bx, gy - 26, bw, 26, "#D6CDBD")
    for sy_i in range(4):
        sw = 176 - sy_i * 6
        c.rect("mid_landmark", cx - sw * 0.5, gy - 4 - sy_i * 4.5, sw, 4.6, "#E6DED0" if sy_i % 2 else "#CAC2B4")
        c.rect("mid_landmark", cx - sw * 0.5, gy - 0.5 - sy_i * 4.5, sw, 1.0, "#7C746C", a=0.38)
    # Main Tuckahoe marble facade + shaded right pilaster wall
    c.rect("mid_landmark", bx + 6, top, bw - 12, gy - 26 - top, grad=lin_grad(bx + 6, top, bx + bw - 6, top, "#F4ECE0", "#C8BCAE"))
    # 160 weathered marble ashlar flecks
    for si in range(160):
        sx = bx + 10 + ((si * 31 + (si // 9) * 17) % 204)
        sy = top + 6 + ((si * 13 + (si // 7) * 9) % 68)
        c.rect("mid_landmark", sx, sy, 6.2, 2.2, "#FFFBF2" if si % 3 else "#A89E92", a=0.38)
    # Recessed civic hall windows visible between flanking marble wings (warm backlit Blue Hour!)
    for wx in (bx + 20, bx + 186):
        for wy, wh in [(top + 16, 22), (top + 48, 22)]:
            c.rect("mid_landmark", wx - 1.5, wy - 1.5, 19, wh + 3, "#8A8278")
            c.rect("mid_landmark", wx, wy, 16, wh, "#364050")
            c.rect("lit_night", wx + 1, wy + 1, 14, wh - 2, "#FFD284", a=0.82)
            c.rect("mid_landmark", wx + 7.4, wy, 1.2, wh, "#E8E0D4")
            c.rect("mid_landmark", wx, wy + wh * 0.48, 16, 1.2, "#E8E0D4")
            c.rect("lit_night", wx + 7.4, wy, 1.2, wh, "#4A3C36", a=0.68)
            c.rect("lit_night", wx, wy + wh * 0.48, 16, 1.2, "#4A3C36", a=0.64)
    # Shadowed inner portico recess + grand arched wooden civic doors
    c.rect("mid_landmark", cx - 64, top + 6, 128, gy - 26 - (top + 6), "#767070", a=0.72)
    for dx in (cx - 40, cx - 10, cx + 20):
        c.arch_win("mid_landmark", dx, gy - 54, 20, 28, "#5A3C2E")
        c.arch_win("lit_night", dx + 3, gy - 50, 14, 24, "#FFC672", a=0.78)
        c.rect("lit_night", dx + 9.2, gy - 50, 1.4, 24, "#3E2C24", a=0.72)
    # 6 monumental fluted Corinthian marble portico columns
    for i in range(6):
        col_x = cx - 66 + i * 26.4
        c.rect("mid_landmark", col_x - 4.5, top + 6, 9.0, gy - 26 - (top + 6), "#FAF4EA")
        c.rect("mid_landmark", col_x + 1.2, top + 6, 3.3, gy - 26 - (top + 6), "#C4B8AA")
        c.rect("mid_landmark", col_x - 6.0, top + 3, 12.0, 4.4, "#ECE4D6")
        c.rect("mid_landmark", col_x - 5.6, gy - 29, 11.2, 3.6, "#DDD4C6")
    # Classical entablature, cornice dentils & grand triangular pediment
    c.rect("mid_landmark", bx, top - 6, bw, 9.0, "#F2EAE0")
    c.rect("mid_landmark", bx, top + 2.8, bw, 2.2, "#7C746C", a=0.40)
    for dx in range(int(bx) + 6, int(bx + bw) - 4, 10):
        c.rect("mid_landmark", dx, top - 1.5, 4.0, 2.8, "#D4C8B8")
    c.poly("mid_landmark", [(cx - 86, top - 6), (cx, top - 34), (cx + 86, top - 6)], "#FAF4EA")
    c.poly("mid_landmark", [(cx - 72, top - 9), (cx, top - 28), (cx + 72, top - 9)], "#D8CEC0")
    # Subtle sculpted classical shield emblem inside tympanum
    c.ellipse("mid_landmark", cx, top - 17, 10, 6.2, "#C8A45E", a=0.86)
    c.ellipse("mid_landmark", cx, top - 17, 5.5, 3.6, "#F4ECE0", a=0.84)
    # Iconic Brooklyn Borough Hall VERDIGRIS-COPPER OCTAGONAL CUPOLA & gilded finial!
    c.rect("mid_landmark", cx - 32, top - 44, 64, 16, "#EFE8DC")
    c.rect("mid_landmark", cx - 22, top - 66, 44, 24, "#FAF4EA")
    c.rect("mid_landmark", cx + 6, top - 66, 16, 24, "#CEC4B6")
    for wx in (cx - 16, cx - 4, cx + 8):
        c.arch_win("mid_landmark", wx, top - 60, 7.6, 14, "#3A4452")
        c.arch_win("lit_night", wx + 1, top - 58, 5.6, 11, "#FFE498", a=0.84)
    c.rect("mid_landmark", cx - 26, top - 69, 52, 4.0, "#DDD4C6")
    c.path("mid_landmark", f"M{cx - 21},{top - 69}Q{cx},{top - 96},{cx + 21},{top - 69}Z", "#528E82")
    c.path("mid_landmark", f"M{cx + 2},{top - 69}Q{cx + 12},{top - 86},{cx + 21},{top - 69}Z", "#386860", a=0.68)
    c.rect("mid_landmark", cx - 3.6, top - 102, 7.2, 10, "#E4B85E")
    c.ellipse("lit_night", cx, top - 101, 2.8, 3.8, "#FFF0A8", a=0.92)
    c.glow_halo(cx, top - 101, 14, "#FFE89A", "#F0A850", 0.28)
    c.beam("mid_landmark", cx, top - 102, cx, top - 114, 1.8, "#E8BA5C")


def _draw_left_bakery_and_bookshop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Red-brick Brooklyn Heights corner Bakery (x=0..112) & Bookshop (x=112..228)
    c.rect("mid_architecture", 0, 108, 112, gy - 108, grad=lin_grad(0, 108, 112, 108, "#A64E3E", "#7C362C"))
    c.rect("mid_architecture", 112, 98, 116, gy - 98, grad=lin_grad(112, 98, 228, 98, "#4E6A60", "#384E46"))
    # 160 weathered brick courses + plaster flecks
    for bi in range(110):
        bx = 4 + ((bi * 31 + (bi // 7) * 13) % 102)
        by = 116 + ((bi * 11 + (bi // 9) * 5) % 62)
        c.rect("mid_architecture", bx, by, 7.2, 2.6, "#C46854" if bi % 4 == 0 else "#6A2B24" if bi % 3 == 0 else "#964638", a=0.52)
    for bi in range(50):
        bx = 116 + ((bi * 37) % 106)
        by = 108 + ((bi * 13) % 68)
        c.rect("mid_architecture", bx, by, 5.2, 2.2, "#6E8E80" if bi % 2 else "#2A3E36", a=0.42)
    # Bracketed cornices + dentils + rooftop cedar water tower peeking above left brick corner!
    c.rect("mid_architecture", 0, 102, 114, 7.0, "#3E2D2C")
    c.rect("mid_architecture", 110, 92, 120, 7.0, "#2B3238")
    for dx in range(6, 224, 12):
        c.rect("mid_architecture", dx, 109 if dx < 112 else 99, 4.0, 3.0, "#5C443C" if dx < 112 else "#424E54")
    # Cedar water tower on left roof
    c.rect("mid_architecture", 22, 68, 24, 24, "#9A7452")
    c.poly("mid_architecture", [(19, 68), (34, 54), (49, 68)], "#5E4634")
    for hy in (74, 80, 86):
        c.rect("mid_architecture", 22, hy, 24, 1.2, "#46382C")
    c.rect("mid_architecture", 25, 92, 2.2, 10, "#46382C")
    c.rect("mid_architecture", 41, 92, 2.2, 10, "#46382C")
    # Copper downspout dividing facades
    c.rect("mid_architecture", 110, 106, 3.4, gy - 106, "#5C7C74")
    # Upper apartment windows w/ subtle drapery edges
    for wx, wy in [(20, 124), (66, 124), (128, 116), (176, 116)]:
        c.rect("mid_architecture", wx - 2, wy - 2, 30, 34, "#EFE4D0")
        c.rect("mid_architecture", wx, wy, 26, 30, "#2E3644")
        c.rect("lit_night", wx + 1, wy + 1, 24, 28, "#FFC978", a=0.78)
        c.rect("lit_night", wx + 1, wy + 1, 5, 28, "#945A42", a=0.44)
        c.rect("lit_night", wx + 20, wy + 1, 5, 28, "#945A42", a=0.44)
        c.rect("mid_architecture", wx + 12.2, wy, 1.6, 30, "#EFE4D0")
        c.rect("mid_architecture", wx, wy + 14.5, 26, 1.4, "#EFE4D0")
        c.rect("lit_night", wx + 12.2, wy, 1.6, 30, "#3E2C24", a=0.68)
        c.rect("lit_night", wx, wy + 14.5, 26, 1.4, "#3E2C24", a=0.64)
    # Bakery scalloped forest-green awning + backlit pastry display!
    c.poly("mid_architecture", [(10, 180), (104, 180), (106, 192), (8, 192)], "#2C5E48")
    for sx in range(8, 104, 12):
        c.ellipse("mid_architecture", sx + 6, 192, 6.2, 4.0, "#F6EBD8" if (sx // 12) % 2 else "#2C5E48")
    c.rect("mid_architecture", 14, 194, 84, gy - 194, "#2A2426")
    c.rect("lit_night", 16, 196, 80, gy - 198, "#FFD68A", a=0.84)
    # Wooden display counter shelf, white ceramic cake stands & tiered pastries!
    c.rect("mid_architecture", 16, gy - 8, 80, 8, "#6E4A36")
    c.rect("lit_night", 16, gy - 8, 80, 8, "#5A3828", a=0.76)
    for px in (30, 54, 78):
        c.rect("mid_architecture", px - 9, gy - 10, 18, 2.2, "#F6F0E6")
        c.rect("mid_architecture", px - 2, gy - 10, 4, 2.5, "#DDD4C6")
        c.ellipse("mid_architecture", px, gy - 12.8, 7.6, 3.6, "#DC9248")
        c.ellipse("mid_architecture", px, gy - 16.0, 4.6, 2.4, "#F2BA68")
        c.ellipse("lit_night", px, gy - 13.0, 7.6, 3.6, "#A6602A", a=0.58)
        c.rect("mid_architecture", px - 0.5, 195, 1.0, 11, "#463022")
        c.ellipse("mid_architecture", px, 207, 3.0, 2.2, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 196, 1.0, 10, "#463022", a=0.72)
        c.ellipse("lit_night", px, 207, 3.0, 2.2, "#FFF2BA", a=0.92)
    # Bookshop burgundy awning + angled colored book spines inside bay window!
    c.poly("mid_architecture", [(120, 180), (220, 180), (222, 192), (118, 192)], "#7A2E38")
    for sx in range(118, 220, 12):
        c.ellipse("mid_architecture", sx + 6, 192, 6.2, 4.0, "#F6EBD8" if (sx // 12) % 2 else "#7A2E38")
    c.rect("mid_architecture", 124, 194, 88, gy - 194, "#282226")
    c.rect("lit_night", 126, 196, 84, gy - 198, "#FFCE82", a=0.80)
    for bi in range(14):
        bx = 130 + bi * 5.6
        bh = 10 + (bi % 3) * 3
        bcol = "#A64638" if bi % 4 == 0 else "#466E88" if bi % 3 == 0 else "#C89A46" if bi % 2 else "#426C50"
        c.rect("mid_architecture", bx, gy - bh - 4, 4.2, bh, bcol)
        c.rect("lit_night", bx, gy - bh - 4, 4.2, bh, bcol, a=0.68)


def _draw_right_vinyl_and_espresso(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Cream-limestone & ochre-terracotta Brooklyn Espresso & Vinyl corner (x=706..960)
    c.rect("mid_architecture", 706, 102, 126, gy - 102, grad=lin_grad(706, 102, 832, 102, "#E8D8BC", "#C6B296"))
    c.rect("mid_architecture", 832, 110, 128, gy - 110, grad=lin_grad(832, 110, 960, 110, "#C46E4E", "#984E3A"))
    for bi in range(120):
        bx = 710 + ((bi * 37) % 116)
        by = 110 + ((bi * 13) % 66)
        c.rect("mid_architecture", bx, by, 5.8, 2.2, "#FAF0DE" if bi % 3 else "#9A8A78", a=0.42)
    for bi in range(100):
        bx = 836 + ((bi * 31) % 118)
        by = 118 + ((bi * 11) % 58)
        c.rect("mid_architecture", bx, by, 7.0, 2.6, "#DA8464" if bi % 3 else "#7A3A2C", a=0.46)
    c.rect("mid_architecture", 704, 96, 130, 7.0, "#5C4E44")
    c.rect("mid_architecture", 830, 104, 130, 7.0, "#3E2C28")
    # Vertical teal-and-gold RECORDS blade sign w/ wall mounting brackets & night halo
    c.rect("mid_architecture", 820, 136, 7, 2.0, "#2A2C34")
    c.rect("mid_architecture", 820, 164, 7, 2.0, "#2A2C34")
    c.rect("mid_architecture", 826, 130, 12, 42, "#2A5864", rx=1.8)
    c.rect("mid_architecture", 828, 134, 8, 34, "#D6A856", rx=1.0, a=0.36)
    c.glow_halo(832, 151, 18, "#FFE69C", "#E8A050", 0.18)
    for ry in range(136, 166, 6):
        c.rect("lit_night", 829.5, ry, 5.0, 2.2, "#FFE6A0", a=0.90)
    # Upper apartment windows + wrought-iron fire escape (redrawn over lit_night!)
    for wx, wy in [(726, 120), (776, 120), (854, 128), (906, 128)]:
        c.rect("mid_architecture", wx - 2, wy - 2, 30, 34, "#EFE4D0")
        c.rect("mid_architecture", wx, wy, 26, 30, "#2E3644")
        c.rect("lit_night", wx + 1, wy + 1, 24, 28, "#FFC978", a=0.78)
        c.rect("mid_architecture", wx + 12.2, wy, 1.6, 30, "#EFE4D0")
        c.rect("mid_architecture", wx, wy + 14.5, 26, 1.4, "#EFE4D0")
        c.rect("lit_night", wx + 12.2, wy, 1.6, 30, "#3E2C24", a=0.68)
        c.rect("lit_night", wx, wy + 14.5, 26, 1.4, "#3E2C24", a=0.64)
    # Fire escape balcony crisp BOTH day and night (re-asserted on lit_night)
    for layer in ("mid_architecture", "lit_night"):
        c.rect(layer, 850, 158, 86, 2.4, "#2A2C34")
        c.rect(layer, 850, 149, 86, 1.4, "#2A2C34")
        for rx in range(854, 936, 8):
            c.rect(layer, rx, 149, 1.2, 10, "#2A2C34")
    # Espresso bar striped terracotta/cream awning & lived-in brass espresso interior!
    c.poly("mid_architecture", [(716, 180), (822, 180), (824, 192), (714, 192)], "#C46244")
    for sx in range(714, 822, 12):
        c.ellipse("mid_architecture", sx + 6, 192, 6.2, 4.0, "#F8ECE0" if (sx // 12) % 2 else "#C46244")
    c.rect("mid_architecture", 720, 194, 96, gy - 194, "#282224")
    c.rect("lit_night", 722, 196, 92, gy - 198, "#FFD488", a=0.84)
    c.rect("mid_architecture", 722, gy - 10, 92, 10, "#6E4A36")
    c.rect("lit_night", 722, gy - 10, 92, 10, "#523626", a=0.78)
    # Brass espresso machine & stacked ceramic cups visible day & night
    c.rect("mid_architecture", 736, gy - 20, 16, 10, "#C49A52", rx=1.4)
    c.rect("mid_architecture", 738, gy - 22, 12, 2.2, "#F2EAE0")
    c.rect("mid_architecture", 760, gy - 14, 6, 4.2, "#FAF4EC")
    c.rect("mid_architecture", 768, gy - 14, 6, 4.2, "#FAF4EC")
    c.rect("lit_night", 736, gy - 20, 16, 10, "#8A6232", a=0.72)
    for px in (742, 768, 794):
        c.rect("mid_architecture", px - 0.5, 195, 1.0, 11, "#463022")
        c.ellipse("mid_architecture", px, 207, 3.0, 2.2, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 196, 1.0, 10, "#463022", a=0.72)
        c.ellipse("lit_night", px, 207, 3.0, 2.2, "#FFF2BA", a=0.92)
    # Vinyl shop slate awning & backlit LP discs peeking from colored sleeves!
    c.poly("mid_architecture", [(844, 180), (946, 180), (948, 192), (842, 192)], "#2C4C5A")
    for sx in range(842, 946, 12):
        c.ellipse("mid_architecture", sx + 6, 192, 6.2, 4.0, "#EEDEB8" if (sx // 12) % 2 else "#2C4C5A")
    c.rect("mid_architecture", 848, 194, 92, gy - 194, "#242228")
    c.rect("lit_night", 850, 196, 88, gy - 198, "#FFCA7A", a=0.80)
    for vi in range(5):
        vx = 856 + vi * 16.5
        vcol = "#D45A4A" if vi % 3 == 0 else "#3E7A8C" if vi % 2 else "#D8A644"
        c.ellipse("mid_architecture", vx + 9, gy - 13, 5.2, 5.2, "#24242C")
        c.ellipse("mid_architecture", vx + 9, gy - 13, 1.4, 1.4, "#F2C864")
        c.rect("mid_architecture", vx, gy - 19, 12, 12, vcol)
        c.ellipse("lit_night", vx + 9, gy - 13, 5.2, 5.2, "#1E1E26", a=0.78)
        c.rect("lit_night", vx, gy - 19, 12, 12, vcol, a=0.72)


def _draw_plaza_trees_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Cadman Plaza granite-and-bluestone sidewalk promenade (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CCC6BC", "#9A9692"))
    c.rect("ground_surface", 0, gy + 54, PLACE_VB_W, 34, "#74727A", a=0.58)
    c.rect("ground_surface", 0, gy + 52, PLACE_VB_W, 3.0, "#E6E0D6", a=0.66)
    for jx in range(36, int(PLACE_VB_W), 64):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 16, gy + 52), (jx - 19, gy + 52)], "#807C76", a=0.34)
    # 680 fine granite & mica sidewalk flecks
    for i in range(680):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, "#F6F0E6" if i % 3 else "#6E6A66", a=0.32 if i % 2 else 0.22)
    # Subtle Blue Hour wet reflection glints across plaza asphalt
    for rx in (238, 358, 602, 694):
        c.wave_glint("lit_night", rx, gy + 64, 48, 2.2, "#FFD88A", 0.34)
    # Borough Hall green-globe subway stair kiosk (x=248..294) w/ crisp cream header bar
    kx = 248.0
    c.rect("near_street", kx, gy - 20, 44, 22, "#243E32")
    c.rect("near_street", kx + 2, gy - 18, 40, 2.2, "#46705A")
    for rx in range(int(kx) + 4, int(kx) + 42, 6):
        c.rect("near_street", rx, gy - 18, 1.4, 18, "#3B624E")
    c.rect("near_street", kx + 2, gy - 32, 40, 5.2, "#22342C")
    c.rect("near_street", kx + 6, gy - 30.2, 32, 1.4, "#ECE6DA", a=0.82)
    for gx in (kx + 2, kx + 42):
        c.rect("near_street", gx - 1.5, gy - 34, 3.0, 14, "#243E32")
        c.ellipse("near_street", gx, gy - 37, 4.4, 4.4, "#58C884")
        c.ellipse("lit_night", gx, gy - 37, 4.8, 4.8, "#6EF09E", a=0.92)
        c.glow_halo(gx, gy - 37, 14, "#6CF09C", "#2A9A5A", 0.26)
    # Red hydrant (x=114), blue USPS mailbox (x=834), grounded shadows, benches & spoked bike!
    c.ellipse("ground_surface", 114, gy + 2, 7.5, 2.0, "#6E6A66", a=0.28)
    c.rect("ground_surface", 110, gy - 13, 8, 15, "#C8423A", rx=1.8)
    c.ellipse("ground_surface", 114, gy - 14, 5.2, 2.4, "#E05A4C")
    c.ellipse("ground_surface", 836, gy + 2, 9.0, 2.2, "#6E6A66", a=0.28)
    c.rect("ground_surface", 830, gy - 20, 12, 22, "#2B568A", rx=2.2)
    c.ellipse("ground_surface", 836, gy - 20, 6.0, 4.2, "#386BA6")
    for bx in (402, 506):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#6E6A66", a=0.26)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#2F5842")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#3E6E52")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#2A4C38")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#2A2C36")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#2A2C36")
    # Spoked teal commuter bike w/ wicker basket parked right of Bookshop
    cx, cy = 186.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#CCC6BC")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#3C7A82")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#3C7A82")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#3C7A82")
    c.ellipse("ground_surface", cx - 3, cy - 12, 4.2, 1.8, "#7E4E34")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    # 4 vintage cast-iron park lamps strictly in open piers (ZERO window collisions!)
    for lx in (238, 358, 602, 694):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.ellipse("near_street", lx, 162, 4.6, 5.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.2, 5.8, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)
    # 2 sculpted autumn London plane trees strictly inside open plaza pockets!
    c.botanical_tree(326, gy + 2, 122, 34, 30, "#464C34", "#84783A", "#C89844", "#E6BE58", "#44342E", "#6E564C", seed=31, bounce_glow="#FFE09C")
    c.botanical_tree(642, gy + 2, 124, 34, 30, "#58342A", "#9E4C36", "#DC7844", "#F2A856", "#44342E", "#6E5248", seed=47, bounce_glow="#FFE09C")
    for li in range(72):
        ang = li * 2.39996
        base = 326 if li < 36 else 642
        fx = base + math.cos(ang) * (10 + (li % 9) * 4.8)
        fy = gy + 16 + math.sin(ang) * 10.0
        c.ellipse("ground_surface", fx, fy, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.80)


def build_brooklyn() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/brooklyn",
        "Brooklyn",
        "Borough Hall · Manhattan Bridge · Brooklyn Tower · Heights Shops",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_backdrop(c)
    _draw_borough_hall(c)
    _draw_left_bakery_and_bookshop(c)
    _draw_right_vinyl_and_espresso(c)
    _draw_plaza_trees_and_props(c)
    return c.to_scene_dict()
