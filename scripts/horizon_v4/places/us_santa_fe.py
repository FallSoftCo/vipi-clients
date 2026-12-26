"""#064 Santa Fe, New Mexico, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Georgia O'Keeffe x Pueblo Revival Canyon Road plate (shard-02!):
  - High-desert New Mexico turquoise-tangerine-magenta sunset w/ radiant sun shafts,
    desert cirrus ribbons, crescent moon, soaring hawks & crisp high-altitude stars
  - Far Horizon: Dramatic SANGRE DE CRISTO MOUNTAINS bathed in rose-terracotta
    alpenglow (sunlit copper slopes left, deep violet shadows right!) above stepped
    red-rock mesas & piñon-dotted sagebrush ridges
  - HERO Center-Left: Sculpted stepped adobe PUEBLO CHAPEL (battered rounded ochre
    walls, protruding dark cedar vigas, stepped bell-gable w/ bronze bell, wooden
    cross, carved turquoise double doors & parapet lined w/ glowing farolitos!)
  - Left Streetscape: Canyon Road Adobe Gallery Portal (timber arcade w/ carved
    corbels, pottery vessels, crimson ristra chili strings & turquoise shutters) +
    Two-story Pueblo Revival Studio w/ leaning wooden ladder & courtyard gate
  - Center-Right Vista: Curved adobe courtyard wall w/ archway framing the peaks,
    terracotta ollas, prickly pear cacti w/ magenta blossoms & glowing farolitos!
  - Right Streetscape: Turquoise Cafe (shaded portal, ceramic mugs, woven chili
    baskets & Edison pendants) + Stepped Peach-Adobe Artist Casita w/ buttresses
  - Irregular red-ochre flagstone & adobe plaza (640+ flecks!), paper-bag farolitos,
    agave rosettes, wooden plaza bench, glowing golden cottonwoods & wrought-iron lamps!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_ristra(c: PlaceSceneCanvas, x: float, y: float, length: float = 20.0) -> None:
    """Hanging crimson New Mexico ristra chili pepper string."""
    n = max(4, int(length // 3.5))
    for i in range(n):
        cy = y + i * 3.4
        ox = -1.6 if i % 2 else 1.6
        col = "#C82E26" if i % 3 else "#9E1E1A" if i % 2 else "#E24834"
        c.ellipse("mid_architecture", x + ox, cy, 2.2, 3.0, col)
        c.ellipse("lit_night", x + ox, cy, 2.2, 3.0, col, a=0.72)


def _draw_sky_and_sangre_de_cristo(c: PlaceSceneCanvas) -> None:
    wl = 188.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#24447A", "#FF9A66", 0.0, 0.90))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 126, grad=lin_grad(0, 62, 0, wl, "#E0686E", "#FFD490", 0.0, 0.36))
    c.ellipse("sky_haze", 476, 134, 174, 120, grad=rad_grad(476, 134, 174, "#FFF6D4", "#F27A54", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(378, 52, -26, 0.08), (476, 92, 0, 0.10), (576, 50, 26, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE4B6", "#FFE4B6", a0, 0.0),
        )
    c.cirrus_streak(204, 24, 214, 3.2, "#FFE2C0", 0.34)
    c.cirrus_streak(722, 22, 210, 3.4, "#F8B8C8", 0.30)
    c.cumulus_bank(332, 42, 168, 15, "#6E528E", "#D87686", "#FFD8A4", a=0.40, seed=19)
    c.cumulus_bank(742, 40, 168, 15, "#644C88", "#CC6E82", "#FACCA4", a=0.34, seed=37)
    mx, my = 886.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(248, 46, 0.76), (278, 38, 0.58), (586, 44, 0.70)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2434",
            a=0.72,
        )
    for i in range(40):
        sx = 18 + ((i * 211 + (i % 5) * 53 + 17) % 924)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 52)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.5, 1.0 if i % 3 else 1.5, "#FFF7DE", a=0.84 if i % 2 else 0.52)

    # Dramatic SANGRE DE CRISTO MOUNTAINS w/ natural jagged ridges, sunlit copper spurs & mesa cliffs!
    c.poly("far_horizon", [(0, wl), (64, 148), (112, 134), (156, 114), (190, 92), (228, 110), (268, 120), (318, 96), (364, 72), (408, 94), (452, 112), (498, 90), (546, 66), (594, 88), (638, 102), (682, 88), (724, 78), (776, 104), (836, 122), (904, 112), (960, 104), (960, 232), (0, 232)], "#764A6C")
    for pts in [
        [(130, 140), (156, 114), (190, 92), (198, 118), (182, 142)],
        [(286, 132), (318, 96), (364, 72), (374, 106), (356, 142)],
        [(472, 126), (498, 90), (546, 66), (558, 100), (540, 144)],
        [(652, 122), (682, 88), (724, 78), (734, 108), (718, 140)],
    ]:
        c.poly("far_horizon", pts, "#E6866A", a=0.68)
    # Soft sunlit upper rock highlight rims along the high crests
    for x0, y0, x1, y1 in [(156, 114, 190, 92), (318, 96, 364, 72), (498, 90, 546, 66), (682, 88, 724, 78)]:
        c.beam("far_horizon", x0, y0, x1, y1, 2.2, "#F8C294", a=0.52)
    # Stepped lower red-rock desert mesas & piñon-dotted sagebrush ridges
    c.poly("far_horizon", [(0, 200), (140, 168), (260, 168), (304, 184), (508, 178), (548, 152), (696, 152), (736, 178), (960, 168), (960, 232), (0, 232)], "#B4644E")
    c.poly("far_horizon", [(0, 208), (280, 192), (540, 198), (780, 186), (960, 196), (960, 232), (0, 232)], "#7E5642")
    for pi in range(28):
        px = 280 + pi * 14.2
        py = 192 + ((pi * 7) % 14)
        c.ellipse("far_horizon", px, py, 6.2, 4.2, "#4B6244", a=0.82)


def _draw_pueblo_chapel_and_courtyard(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO CENTER-LEFT: Iconic stepped adobe SAN MIGUEL MISSION CHAPEL (x=288..452)!
    cx0, cw = 288.0, 164.0
    cmid = cx0 + cw * 0.5
    # Battered rounded terracotta-ochre adobe walls!
    c.poly("mid_landmark", [(cx0, gy), (cx0 + 6, 108), (cx0 + cw - 6, 108), (cx0 + cw, gy)], grad=lin_grad(cx0, 108, cx0 + cw, 108, "#DFA678", "#BA7E52"))
    for fi in range(110):
        fx = cx0 + 10 + ((fi * 37 + (fi // 8) * 13) % int(cw - 20))
        fy = 114 + ((fi * 23 + (fi // 6) * 11) % 110)
        c.rect("mid_landmark", fx, fy, 4.2, 1.5, "#9E663C" if fi % 2 else "#F0C49A", a=0.25)
    # Iconic protruding dark cedar VIGAS roof beams!
    for vx in range(int(cx0) + 18, int(cx0 + cw) - 14, 18):
        c.ellipse("mid_landmark", vx, 120, 3.2, 3.2, "#4A3224")
        c.ellipse("mid_landmark", vx - 0.8, 119.2, 1.4, 1.4, "#74543E")
    # Stepped Pueblo Revival bell-gable belfry + hanging bronze bell + cross!
    c.rect("mid_landmark", cmid - 30, 82, 60, 28, "#DFA678", rx=4.0)
    c.rect("mid_landmark", cmid - 18, 62, 36, 24, "#E6B284", rx=3.5)
    c.arch_win("mid_landmark", cmid - 9, 70, 18, 22, "#4C3028")
    c.poly("mid_landmark", [(cmid - 5, 86), (cmid + 5, 86), (cmid + 3.4, 77), (cmid - 3.4, 77)], "#B88438")
    c.ellipse("mid_landmark", cmid, 87, 2.2, 2.2, "#8A5E22")
    c.rect("mid_landmark", cmid - 1.4, 46, 2.8, 17, "#4A3022")
    c.rect("mid_landmark", cmid - 6.0, 51, 12.0, 2.4, "#4A3022")
    # Heavy carved turquoise double wooden chapel doors beneath a rough-hewn timber portal lintel!
    c.rect("mid_landmark", cmid - 26, 172, 52, 6.2, "#4E3426")
    c.rect("mid_landmark", cmid - 22, 178, 44, gy - 178, "#2C8E94")
    c.rect("mid_landmark", cmid - 1, 178, 2.0, gy - 178, "#1A5A5E")
    for ox in (-11, 11):
        c.rect("mid_landmark", cmid + ox - 6, 186, 12, 16, "#227278", rx=1.0)
        c.rect("mid_landmark", cmid + ox - 6, 208, 12, 16, "#227278", rx=1.0)
    # Flanking deep-set glowing adobe arched niches
    for wx in (cx0 + 22, cx0 + cw - 42):
        c.arch_win("mid_landmark", wx, 140, 20, 26, "#4C322A")
        c.arch_win("lit_night", wx + 2, 142, 16, 22, "#FFE096", a=0.84)
        c.rect("lit_night", wx + 9.2, 142, 1.4, 22, "#4A2E26", a=0.88)
    # Paper-bag FAROLITOS glowing along the stepped adobe parapet wall!
    for fx_l in range(int(cx0) + 16, int(cx0 + cw) - 10, 22):
        c.rect("mid_landmark", fx_l - 3, 102, 6.0, 6.8, "#F2E0B6", rx=0.8)
        c.rect("lit_night", fx_l - 3, 102, 6.0, 6.8, "#FFD880", a=0.94)
        c.glow_halo(fx_l, 105, 10, "#FFDC84", "#F08C40", 0.34)

    # CENTER-RIGHT: Curved adobe courtyard wall & open vista archway framing Sangre de Cristo peaks!
    c.rect("mid_landmark", 464, 186, 184, gy - 186, grad=lin_grad(464, 186, 648, 186, "#DC9E72", "#BE7E54"))
    c.rect("mid_landmark", 462, 183, 188, 4.2, "#ECC098", rx=2.0)
    # Farolitos along courtyard wall
    for fx_l in range(478, 642, 24):
        c.rect("mid_landmark", fx_l - 3, 177, 6.0, 6.8, "#F2E0B6", rx=0.8)
        c.rect("lit_night", fx_l - 3, 177, 6.0, 6.8, "#FFD880", a=0.94)
        c.glow_halo(fx_l, 180, 10, "#FFDC84", "#F08C40", 0.34)
    # Draped hand-woven Chimayó geometric tapestry rug hanging over the adobe courtyard wall!
    c.rect("mid_landmark", 548, 184, 30, 28, "#B4362E")
    c.rect("mid_landmark", 548, 189, 30, 3.0, "#F4EEE2")
    c.rect("mid_landmark", 548, 203, 30, 3.0, "#F4EEE2")
    c.rect("mid_landmark", 548, 195, 30, 4.4, "#2B8A92")
    c.poly("mid_landmark", [(563, 190), (571, 197.2), (563, 204.4), (555, 197.2)], "#E8BA48")
    c.poly("mid_landmark", [(563, 194), (567, 197.2), (563, 200.4), (559, 197.2)], "#B4362E")
    # Terracotta painted ollas & prickly pear cactus w/ magenta blossoms!
    for ox, oy, r_x, r_y, col in [(506, 224, 9.5, 11.0, "#B8523A"), (528, 226, 7.2, 8.6, "#D68248")]:
        c.ellipse("near_street", ox, oy, r_x, r_y, col)
        c.rect("near_street", ox - r_x * 0.55, oy - r_y - 2, r_x * 1.1, 3.6, "#9A402E")
    # Sculpted prickly pear cactus cluster
    cx_p, cy_p = 594.0, gy - 12
    for ox, oy, rx_c, ry_c in [(0, 0, 7.2, 9.5), (-9, -10, 6.2, 7.8), (8, -12, 6.0, 7.6), (-4, -20, 4.8, 6.0)]:
        c.ellipse("near_street", cx_p + ox, cy_p + oy, rx_c, ry_c, "#4E7852")
        c.ellipse("near_street", cx_p + ox - 1.5, cy_p + oy - 1.5, rx_c * 0.55, ry_c * 0.55, "#6E9A6E", a=0.65)
    for fx_b, fy_b in [(cx_p - 9, cy_p - 17), (cx_p + 9, cy_p - 19), (cx_p - 4, cy_p - 26)]:
        c.ellipse("near_street", fx_b, fy_b, 2.6, 2.4, "#E24E7C")


def _draw_left_gallery_and_studio(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left Hero: Canyon Road ADOBE GALLERY PORTAL (x=8..146)
    gx0, gw = 8.0, 138.0
    c.rect("mid_architecture", gx0, 120, gw, gy - 120, grad=lin_grad(gx0, 120, gx0 + gw, 120, "#DF9E74", "#B87850"), rx=3.5)
    for fi in range(86):
        fx = gx0 + 5 + ((fi * 37 + (fi // 7) * 13) % int(gw - 10))
        fy = 128 + ((fi * 23 + (fi // 6) * 11) % 96)
        c.rect("mid_architecture", fx, fy, 4.0, 1.4, "#9A5E38" if fi % 2 else "#F2C09A", a=0.25)
    for vx in range(int(gx0) + 14, int(gx0 + gw) - 8, 16):
        c.ellipse("mid_architecture", vx, 129, 2.8, 2.8, "#4A3224")
    # Projecting dark-cedar portal arcade & carved corbel brackets
    c.rect("mid_architecture", gx0 - 2, 162, gw + 4, 6.2, "#4E3426")
    for px_p in (gx0 + 12, gx0 + 52, gx0 + 92, gx0 + 126):
        c.rect("mid_architecture", px_p, 168, 4.6, gy - 168, "#5A3C2C")
        c.rect("mid_architecture", px_p - 4, 168, 12.6, 4.0, "#4E3426")
    # Turquoise wooden gallery door & glowing pottery display windows!
    c.rect("mid_architecture", gx0 + 18, 178, 28, 54, "#2B8A92")
    c.rect("lit_night", gx0 + 23, 184, 18, 18, "#FFE296", a=0.88)
    for wx in (gx0 + 60, gx0 + 98):
        c.rect("mid_architecture", wx, 182, 24, 30, "#2A2426")
        c.rect("lit_night", wx + 1.5, 183.5, 21, 27, "#FFD884", a=0.80)
        c.ellipse("mid_architecture", wx + 12, 202, 5.2, 6.2, "#C8623E")
        c.ellipse("lit_night", wx + 12, 202, 5.2, 6.2, "#B85232", a=0.88)
        c.rect("lit_night", wx + 11.2, 182, 1.4, 30, "#382C28", a=0.90)
    # Upper turquoise-shuttered gallery windows + crimson ristra chili strings!
    for wx in (gx0 + 24, gx0 + 82):
        c.rect("mid_architecture", wx - 6, 136, 5.2, 20, "#2B8A92")
        c.rect("mid_architecture", wx + 22.8, 136, 5.2, 20, "#2B8A92")
        c.rect("mid_architecture", wx, 136, 22, 20, "#2A2830")
        c.rect("lit_night", wx + 1.5, 137.5, 19, 17, "#FFDE92", a=0.82)
        c.rect("lit_night", wx + 10.2, 136, 1.4, 20, "#342828", a=0.90)
    _draw_ristra(c, gx0 + 50, 174, 22)
    _draw_ristra(c, gx0 + 122, 174, 20)

    # Two-story Pueblo Revival STUDIO (x=152..276) w/ adobe plaster flecks & leaning cedar ladder!
    sx, sw = 152.0, 124.0
    c.rect("mid_architecture", sx, 136, sw, gy - 136, grad=lin_grad(sx, 136, sx + sw, 136, "#E6BA86", "#C29260"), rx=3.0)
    for fi in range(72):
        fx = sx + 5 + ((fi * 31 + (fi // 7) * 13) % int(sw - 10))
        fy = 142 + ((fi * 19 + (fi // 6) * 11) % 82)
        c.rect("mid_architecture", fx, fy, 4.0, 1.4, "#A67646" if fi % 2 else "#F4D0A2", a=0.25)
    c.rect("mid_architecture", sx + 18, 98, 86, 42, grad=lin_grad(sx + 18, 98, sx + 104, 98, "#ECC492", "#C69864"), rx=3.0)
    for vx in range(int(sx) + 28, int(sx) + 98, 16):
        c.ellipse("mid_architecture", vx, 108, 2.6, 2.6, "#4A3224")
    # Classic wooden Pueblo ladder leaning to the upper terrace!
    c.beam("mid_architecture", sx + 94, 152, sx + 102, 86, 2.0, "#6E4A30")
    c.beam("mid_architecture", sx + 104, 152, sx + 112, 86, 2.0, "#6E4A30")
    for ri in range(6):
        ry = 94 + ri * 9.5
        rx_l = sx + 101 - ri * 1.1
        c.rect("mid_architecture", rx_l, ry, 10, 1.6, "#5C3C26")
    for wx, wy in [(sx + 38, 114), (sx + 68, 114), (sx + 20, 156), (sx + 64, 156)]:
        c.rect("mid_architecture", wx, wy, 20, 22, "#2C282E")
        c.rect("lit_night", wx + 1.5, wy + 1.5, 17, 19, "#FFDC8E", a=0.82)
        c.rect("lit_night", wx + 9.2, wy, 1.4, 22, "#342828", a=0.90)
    c.rect("mid_architecture", sx + 34, 188, 26, 44, "#2B8A92")
    _draw_ristra(c, sx + 14, 160, 20)


def _draw_right_cafe_and_casita(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Santa Fe Turquoise CAFE & CHILI ROASTERY (x=654..806)
    tx, tw = 654.0, 152.0
    c.rect("mid_architecture", tx, 118, tw, gy - 118, grad=lin_grad(tx, 118, tx + tw, 118, "#D4845C", "#AA6242"), rx=3.5)
    for fi in range(86):
        fx = tx + 5 + ((fi * 31 + (fi // 7) * 13) % int(tw - 10))
        fy = 126 + ((fi * 19 + (fi // 6) * 11) % 98)
        c.rect("mid_architecture", fx, fy, 4.0, 1.4, "#86462E" if fi % 2 else "#E8A47C", a=0.25)
    for vx in range(int(tx) + 14, int(tx + tw) - 10, 18):
        c.ellipse("mid_architecture", vx, 128, 2.8, 2.8, "#4A3224")
    c.rect("mid_architecture", tx - 2, 164, tw + 4, 6.2, "#4E3426")
    for wx in (tx + 22, tx + 68, tx + 114):
        c.rect("mid_architecture", wx - 5, 136, 4.6, 20, "#2B8A92")
        c.rect("mid_architecture", wx + 20.4, 136, 4.6, 20, "#2B8A92")
        c.rect("mid_architecture", wx, 136, 20, 20, "#2A2830")
        c.rect("lit_night", wx + 1.5, 137.5, 17, 17, "#FFDE92", a=0.80)
        c.rect("lit_night", wx + 9.2, 136, 1.4, 20, "#342828", a=0.90)
    # Warm backlit cafe window w/ ceramic mugs, woven chili baskets & Edison pendants
    c.rect("mid_architecture", tx + 10, 180, tw - 44, gy - 180, "#241E1C")
    c.rect("lit_night", tx + 12, 182, tw - 48, gy - 204, "#FFD47E", a=0.78)
    for mi, col in enumerate(["#2B8A92", "#E8BA48", "#C84638", "#F6F0E4"]):
        mx_c = tx + 22 + mi * 20
        c.ellipse("mid_architecture", mx_c, 206, 5.2, 5.0, col)
        c.ellipse("mid_architecture", mx_c + 4.8, 206, 2.2, 2.8, col)
        c.ellipse("mid_architecture", mx_c + 4.8, 206, 1.0, 1.6, "#241E1C")
        c.ellipse("lit_night", mx_c, 206, 5.2, 5.0, col, a=0.88)
        c.ellipse("lit_night", mx_c + 4.8, 206, 2.0, 2.4, col, a=0.82)
    c.rect("mid_architecture", tx + 12, 210.4, tw - 48, 1.8, "#8E6440")
    c.rect("lit_night", tx + 12, 210.4, tw - 48, 1.8, "#7C5230", a=0.90)
    c.rect("mid_architecture", tx + 12, 211, tw - 48, gy - 211, "#5C3A26")
    c.rect("lit_night", tx + 12, 211, tw - 48, gy - 211, "#44281C", a=0.90)
    for lp_x in (tx + 34, tx + 76):
        c.rect("mid_architecture", lp_x - 0.6, 182, 1.2, 8.0, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 182, 1.2, 8.0, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 191, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 191, 11, "#FFE498", "#E89646", 0.34)
    c.rect("mid_architecture", tx + 114, 180, 26, gy - 180, "#2B8A92")
    c.rect("lit_night", tx + 118, 186, 18, 22, "#FFE296", a=0.90)
    _draw_ristra(c, tx + 6, 174, 22)

    # Stepped Peach-Adobe Artist CASITA (x=812..954) w/ rounded buttresses & plaster flecks!
    kx, kw = 812.0, 142.0
    c.rect("mid_architecture", kx, 126, kw, gy - 126, grad=lin_grad(kx, 126, kx + kw, 126, "#EAB892", "#C48E68"), rx=4.0)
    for fi in range(84):
        fx = kx + 6 + ((fi * 31 + (fi // 7) * 13) % int(kw - 12))
        fy = 132 + ((fi * 19 + (fi // 6) * 11) % 92)
        c.rect("mid_architecture", fx, fy, 4.0, 1.4, "#A6704C" if fi % 2 else "#F6D4B4", a=0.25)
    c.poly("mid_architecture", [(kx - 4, gy), (kx + 2, 176), (kx + 12, 176), (kx + 12, gy)], "#DFA87E")
    for vx in range(int(kx) + 18, int(kx + kw) - 10, 18):
        c.ellipse("mid_architecture", vx, 136, 2.8, 2.8, "#4A3224")
    c.arch_win("mid_architecture", kx + 26, 178, 28, 54, "#2B8A92")
    c.rect("lit_night", kx + 34, 188, 12, 14, "#FFE296", a=0.88)
    for wx in (kx + 74, kx + 108):
        c.rect("mid_architecture", wx, 148, 22, 24, "#2C282E")
        c.rect("lit_night", wx + 1.5, 149.5, 19, 21, "#FFDC8E", a=0.82)
        c.rect("lit_night", wx + 10.2, 148, 1.4, 24, "#342828", a=0.90)
    _draw_ristra(c, kx + 60, 174, 20)


def _draw_plaza_and_cottonwoods(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Irregular red-ochre Santa Fe flagstone & adobe plaza (640 flecks — zero uniform brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D2A884", "#A47858"))
    for jx in range(46, int(PLACE_VB_W), 78):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#886042", a=0.30)
    for jy in (gy + 20, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#886042", a=0.26)
    for i in range(740):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 19) * 13) % 82)
        col = "#F6DFC2" if i % 3 else "#7A5038" if i % 2 else "#C88C62"
        c.rect("ground_surface", fx, fy, 2.0 if i % 4 else 3.0, 1.1, col, a=0.30 if i % 2 else 0.22)

    # Curbside glowing paper-bag FAROLITOS lining the open Santa Fe plaza!
    for fx_l in (152, 276, 466, 560, 648, 808):
        c.rect("ground_surface", fx_l - 3.2, gy + 1.5, 6.4, 7.2, "#F2DFB4", rx=0.8)
        c.rect("lit_night", fx_l - 3.2, gy + 1.5, 6.4, 7.2, "#FFD87E", a=0.95)
        c.glow_halo(fx_l, gy + 5, 11, "#FFDC84", "#F08A3C", 0.36)

    # Hand-crafted wooden plaza bench + blue-green desert agave rosettes!
    bx = 532.0
    c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#6E4C36", a=0.28)
    c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#7C4E32")
    c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#9E643E")
    c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#6A3E26")
    c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#2E282A")
    c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#2E282A")
    for ax_r in (494, 808):
        for ang in (-0.9, -0.45, 0.0, 0.45, 0.9):
            c.poly(
                "near_street",
                [(ax_r - 2.5, gy + 2), (ax_r + math.sin(ang) * 16, gy - 14 + abs(ang) * 5), (ax_r + 2.5, gy + 2)],
                "#4E7E74",
            )

    # Vintage black wrought-iron Santa Fe plaza lamps strictly in open seams!
    for lx in (278, 464, 650):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#242228")
        c.rect("near_street", lx - 5.2, 160, 10.4, 2.2, "#242228")
        c.ellipse("near_street", lx, 155, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)

    # Twin glowing golden-autumn desert cottonwood trees flanking the courtyard wall!
    c.botanical_tree(278, gy + 2, 98, 22, 18, "#6E5422", "#BA8C2A", "#E8BC44", "#FCD868", "#5A4434", "#8A6E56", seed=29, bounce_glow=True)
    c.botanical_tree(650, gy + 2, 102, 23, 19, "#6E5222", "#C0922C", "#ECC246", "#FEE06E", "#5A4434", "#8A6E56", seed=47, bounce_glow=True)
    for li in range(76):
        ang = li * 2.39996
        base = 278 if li < 38 else 650
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.6),
            gy + 16 + math.sin(ang) * 10.0,
            2.2,
            1.3,
            "#E6BC42" if li % 2 else "#D4922E",
            a=0.82,
        )


def build_santa_fe() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/santa_fe",
        "Santa Fe",
        "Sangre de Cristo · Adobe Chapel · Ristras · Farolito Plaza",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_sangre_de_cristo(c)
    _draw_pueblo_chapel_and_courtyard(c)
    _draw_left_gallery_and_studio(c)
    _draw_right_cafe_and_casita(c)
    _draw_plaza_and_cottonwoods(c)
    return c.to_scene_dict()
