"""#067 Capitol Hill, Seattle, Washington, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Volunteer Park Conservatory & Pike/Pine plate (shard-02!):
  - Luminous Seattle plum-apricot-indigo dusk w/ gradient sun shafts, cirrus wisps,
    billowing clouds, crescent moon, swallows & dispersed Blue Hour stars
  - Far Horizon: Lush Volunteer Park hilltop evergreens crowned by the iconic 1907
    red-brick VOLUNTEER PARK WATER TOWER (cylindrical drum, arched arcade & slate cap!)
  - HERO Center: Iconic 1912 Victorian glass-and-iron VOLUNTEER PARK CONSERVATORY
    (glowing stepped white-ribbed glass palm dome, flanking barrel wings, emerald
    tropical palms & glowing golden interior lamps at Blue Hour!)
  - Calm lily reflecting pool across center (110 wave glints) mirroring glass dome glow
  - Left Streetscape: Pike/Pine auto-row terracotta brick Roastery (steel-mullion
    factory windows, copper espresso bar & Edison pendants) + Historic bay-window
    Apartment & Indie Book/Vinyl Bar (colorful LP sleeves & teal awning!)
  - Right Streetscape: Community Arts & Cafe (overhead string lights, monstera &
    pour-over mugs) + Ochre-brick Bakery & Flower Shop (artisan loaves & tulips!)
  - Basalt promenade w/ iconic muted-editorial Capitol Hill RAINBOW crosswalk band
    (640+ granite flecks!), bench, spoked coral bike, green globe lamps, autumn
    maples clear of dome & 88 golden-angle fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_water_tower(c: PlaceSceneCanvas) -> None:
    wl = 186.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#2B3266", "#FFC89E", 0.0, 0.90))
    c.rect("sky_haze", 0, 60, PLACE_VB_W, 126, grad=lin_grad(0, 60, 0, wl, "#D67A78", "#FFDCAA", 0.0, 0.34))
    c.ellipse("sky_haze", 494, 128, 168, 118, grad=rad_grad(494, 128, 168, "#FFF6D8", "#EC8A6E", 0.52, 0.0))
    for sx, sw, tilt, a0 in [(394, 50, -24, 0.08), (494, 88, 0, 0.10), (594, 50, 24, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE6BA", "#FFE6BA", a0, 0.0),
        )
    c.cirrus_streak(196, 22, 200, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(730, 20, 204, 3.4, "#F6C8D4", 0.28)
    c.cumulus_bank(312, 42, 164, 15, "#686296", "#CE8494", "#FFE0B8", a=0.38, seed=19)
    c.cumulus_bank(748, 38, 168, 15, "#605A90", "#C47E90", "#FCD6B4", a=0.32, seed=31)
    mx, my = 886.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(248, 46, 0.72), (274, 38, 0.58), (586, 44, 0.66)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(30):
        sx = 22 + ((i * 217 + (i % 5) * 53 + 17) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 50)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # Lush Volunteer Park evergreen hill + 1907 red-brick VOLUNTEER PARK WATER TOWER (x=344)!
    c.path("far_horizon", "M220,232Q380,148,540,158Q710,140,860,232Z", "#36504A", a=0.90)
    for fi in range(28):
        fx = 278 + fi * 14.5
        fh = 12 + ((fi * 11) % 14)
        c.poly("far_horizon", [(fx - 4.5, 174), (fx, 174 - fh), (fx + 4.5, 174)], "#26403A" if fi % 2 else "#345448", a=0.88)
    tx = 344.0
    c.poly("far_horizon", [(tx - 16, 174), (tx - 13, 98), (tx + 13, 98), (tx + 16, 174)], grad=lin_grad(tx - 16, 98, tx + 16, 98, "#B45640", "#7E3628"))
    for wy_b in (118, 138, 158):
        c.rect("far_horizon", tx - 14.5, wy_b, 29, 1.8, "#6E2E22", a=0.55)
    for fi in range(24):
        c.rect("far_horizon", tx - 10 + ((fi * 7) % 20), 106 + ((fi * 13) % 62), 3.2, 1.3, "#CE6E56" if fi % 2 else "#64241B", a=0.32)
    c.rect("far_horizon", tx - 14.5, 96, 29, 3.6, "#E6DCCA")
    c.poly("far_horizon", [(tx - 16, 96), (tx, 76), (tx + 16, 96)], "#3A4454")
    c.rect("far_horizon", tx - 0.9, 68, 1.8, 9.0, "#D6A854")
    for wx in (tx - 8, tx - 2, tx + 4):
        c.arch_win("far_horizon", wx, 104, 4.4, 10, "#2A2426")
        c.arch_win("lit_night", wx + 0.6, 105, 3.2, 8, "#FFE296", a=0.88)


def _draw_conservatory_and_pool(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Serene Volunteer Park lily reflecting pool (mid_water, y=196..232)
    c.rect("mid_water", 360, 196, 286, gy - 196, grad=lin_grad(360, 196, 360, gy, "#24546E", "#122E42"))
    c.rect("mid_water", 360, 196, 286, 3.6, "#DCD4C4", a=0.82)
    for i in range(110):
        c.wave_glint("mid_water", 370 + ((i * 79) % 264), 201 + ((i * 13) % 26), 8 + (i % 4) * 5, 1.0, "#A0D2E4", 0.24 + (i % 3) * 0.06)
    for lx_p, ly_p in [(434, 214), (478, 220), (546, 216), (590, 212)]:
        c.ellipse("mid_water", lx_p, ly_p, 7.6, 2.6, "#3B6C4E", a=0.88)
        c.ellipse("mid_water", lx_p - 1.2, ly_p - 0.8, 2.6, 1.8, "#F29EA8", a=0.90)
    for rx_c in (440, 502, 566):
        c.wave_glint("lit_night", rx_c, 214, 30, 2.2, "#FFE29C", 0.36)

    # HERO CENTER: 1912 Victorian glass-and-iron VOLUNTEER PARK CONSERVATORY (x=384..622)!
    cmid = 503.0
    # Warm translucent glass base wall & flanking barrel-vaulted palm house wings!
    c.rect("mid_landmark", 384, 158, 238, 40, grad=lin_grad(384, 158, 384, 198, "#9CC2C8", "#5A848E"), a=0.82)
    c.rect("lit_night", 388, 160, 230, 36, "#FFD888", a=0.62)
    # Visible lush emerald tropical palm fronds inside the glowing glasshouse!
    for px_f in (414, 456, 503, 550, 592):
        c.rect("mid_landmark", px_f - 1.2, 174, 2.4, 24, "#3A5A3E", a=0.82)
        for ang in (-0.9, -0.45, 0.0, 0.45, 0.9):
            c.poly("mid_landmark", [(px_f, 178), (px_f + math.sin(ang) * 18, 164 + abs(ang) * 6), (px_f + math.sin(ang) * 6, 178)], "#3E7A4E", a=0.86)
            c.poly("lit_night", [(px_f, 178), (px_f + math.sin(ang) * 16, 166 + abs(ang) * 5), (px_f + math.sin(ang) * 5, 178)], "#2E643E", a=0.68)
    # Delicate white steel vertical mullions re-asserted cleanly on lit_night!
    for mx in range(392, 618, 18):
        c.rect("mid_landmark", mx, 156, 1.8, 42, "#F4F6F6")
        c.rect("lit_night", mx, 156, 1.6, 42, "#DCE4E6", a=0.86)
    c.rect("mid_landmark", 382, 156, 242, 3.2, "#F8FAF8")
    c.rect("mid_landmark", 382, 176, 242, 2.0, "#F8FAF8")
    # Flanking barrel-vaulted glass wing roofs
    for x0, x1 in [(384, 458), (548, 622)]:
        c.path("mid_landmark", f"M{x0},156Q{(x0 + x1) * 0.5},138,{x1},156Z", "#B4D4D8", a=0.72)
        c.path("lit_night", f"M{x0 + 3},156Q{(x0 + x1) * 0.5},141,{x1 - 3},156Z", "#FFE2A2", a=0.45)
        for rx_w in range(x0 + 12, x1 - 4, 16):
            c.rect("mid_landmark", rx_w, 145, 1.4, 12, "#F6F8F8")
    # Monumental central stepped Victorian glass palm-house dome w/ white iron ribs!
    c.path("mid_landmark", f"M458,156Q462,108,{cmid},102Q544,108,548,156Z", "#BCDCE0", a=0.78)
    c.path("lit_night", f"M462,156Q466,112,{cmid},106Q540,112,544,156Z", "#FFE6A6", a=0.52)
    for rx_o in (-30, -15, 0, 15, 30):
        c.cable_quad("mid_landmark", cmid, 102, cmid + rx_o * 1.15, 126, cmid + rx_o * 1.45, 156, 1.6, "#F8FAFA", steps=10)
    c.rect("mid_landmark", cmid - 14, 96, 28, 8.0, "#F4F8F8", rx=1.0)
    c.path("mid_landmark", f"M{cmid - 14},96Q{cmid},84,{cmid + 14},96Z", "#DCE8EA")
    c.rect("mid_landmark", cmid - 1.0, 74, 2.0, 14, "#F6F8F8")
    c.glow_halo(cmid, 144, 62, "#FFE6A8", "#8AD2DC", 0.28)


def _draw_left_pike_pine_and_apartments(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Pike/Pine Auto-Row Terracotta Brick ROASTERY (x=8..146)
    px, pw = 8.0, 138.0
    c.rect("mid_architecture", px, 106, pw, gy - 106, grad=lin_grad(px, 106, px + pw, 106, "#BC5C46", "#8A3C2E"))
    for bi in range(96):
        bx = px + 4 + ((bi * 31 + (bi // 7) * 13) % int(pw - 10))
        by = 114 + ((bi * 19 + (bi // 6) * 11) % 108)
        c.rect("mid_architecture", bx, by, 4.8, 2.0, "#D4745C" if bi % 3 == 0 else "#66281E", a=0.28)
    c.cornice_dentils("mid_architecture", px, 100, pw, 7.6, "#2E3642", "#586274", "#3E1814")
    # Industrial steel-mullion factory windows!
    for wx in (px + 18, px + 76):
        c.rect("mid_architecture", wx, 120, 42, 34, "#242834")
        c.rect("lit_night", wx + 1.5, 121.5, 39, 31, "#FFE096", a=0.78)
        for mx in (wx + 14, wx + 28):
            c.rect("mid_architecture", mx, 120, 1.2, 34, "#464C5A")
            c.rect("lit_night", mx, 120, 1.2, 34, "#2E323C", a=0.90)
        c.rect("mid_architecture", wx, 137, 42, 1.2, "#464C5A")
        c.rect("lit_night", wx, 137, 42, 1.2, "#2E323C", a=0.90)
    # Ground-floor roastery espresso bar w/ siphon glass brewer & copper machine!
    c.rect("mid_architecture", px + 8, 178, pw - 16, gy - 178, "#241E1C")
    c.rect("lit_night", px + 10, 180, pw - 42, gy - 202, "#FFD27A", a=0.78)
    c.rect("mid_architecture", px + 20, 198, 26, 13, "#B86E3E", rx=1.2)
    c.rect("lit_night", px + 20, 198, 26, 13, "#9A562E", a=0.88)
    c.ellipse("mid_architecture", px + 66, 206, 4.6, 5.2, "#C8D8DC")
    c.rect("mid_architecture", px + 10, 211, pw - 42, gy - 211, "#5C3A26")
    c.rect("lit_night", px + 10, 211, pw - 42, gy - 211, "#44281C", a=0.90)
    c.rect("mid_architecture", px + 104, 180, 24, gy - 180, "#2E4A56")
    c.rect("lit_night", px + 108, 186, 16, 22, "#FFE296", a=0.90)
    for lp_x in (px + 34, px + 72):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189.5, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189.5, 11, "#FFE498", "#E89646", 0.34)
    c.scalloped_awning("mid_architecture", px + 2, 165, pw - 4, 15, 9, "#2E4A56", "#F4ECE0", "#18242C")

    # Historic Capitol Hill Bay-Window Apartment & Indie Book/Vinyl Bar (x=150..286)
    ax, aw = 150.0, 136.0
    c.rect("mid_architecture", ax, 112, aw, gy - 112, grad=lin_grad(ax, 112, ax + aw, 112, "#8EA292", "#6A7C6E"))
    for fi in range(64):
        c.rect("mid_architecture", ax + 5 + ((fi * 31) % 124), 120 + ((fi * 17) % 102), 3.8, 1.4, "#546658" if fi % 2 else "#B2C6B6", a=0.25)
    c.cornice_dentils("mid_architecture", ax, 106, aw, 7.6, "#F0E8DA", "#FFFFFF", "#3E4C42")
    for wx in (ax + 18, ax + 68):
        c.rect("mid_architecture", wx - 3, 126, 42, 30, "#EFE6D8")
        c.rect("mid_architecture", wx, 128, 36, 26, "#2A2E3A")
        c.rect("lit_night", wx + 1.5, 129.5, 33, 23, "#FFDE92", a=0.80)
        c.rect("lit_night", wx + 17.2, 128, 1.6, 26, "#34282E", a=0.90)
    c.rect("mid_architecture", ax + 8, 178, aw - 16, gy - 178, "#261E1C")
    c.rect("lit_night", ax + 10, 180, aw - 20, gy - 202, "#FFD27A", a=0.76)
    for si, col in enumerate(["#D64A3E", "#38789C", "#E8BA48", "#508A64", "#98528C", "#D67E3A"]):
        sx_r = ax + 15 + si * 16.5
        c.rect("mid_architecture", sx_r, 196, 12, 12, col)
        c.ellipse("mid_architecture", sx_r + 6, 202, 3.6, 3.6, "#1E1C20")
        c.rect("lit_night", sx_r, 196, 12, 12, col, a=0.88)
        c.ellipse("lit_night", sx_r + 6, 202, 3.4, 3.4, "#1E1C20", a=0.92)
    c.rect("mid_architecture", ax + 10, 211, aw - 20, gy - 211, "#5C3A26")
    c.rect("lit_night", ax + 10, 211, aw - 20, gy - 211, "#44281C", a=0.90)
    for lp_x in (ax + 40, ax + 94):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189.5, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189.5, 11, "#FFE498", "#E89646", 0.34)
    c.scalloped_awning("mid_architecture", ax + 2, 165, aw - 4, 15, 9, "#2E6E6A", "#F6F0E4", "#182828")


def _draw_right_arts_cafe_and_bakery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Community Arts & Cafe (x=676..816) w/ overhead string lights & monstera plants!
    cx0, cw0 = 676.0, 140.0
    c.rect("mid_architecture", cx0, 114, cw0, gy - 114, grad=lin_grad(cx0, 114, cx0 + cw0, 114, "#CE7868", "#A2584A"))
    for bi in range(84):
        c.rect("mid_architecture", cx0 + 4 + ((bi * 31) % 130), 122 + ((bi * 19) % 100), 4.6, 1.9, "#E49282" if bi % 3 == 0 else "#783A30", a=0.28)
    c.cornice_dentils("mid_architecture", cx0, 108, cw0, 7.6, "#F0E8DA", "#FFFFFF", "#4E241E")
    for wx in (cx0 + 18, cx0 + 78):
        c.rect("mid_architecture", wx, 128, 38, 28, "#2A2E3A")
        c.rect("lit_night", wx + 1.5, 129.5, 35, 25, "#FFDE92", a=0.80)
        c.rect("lit_night", wx + 18.2, 128, 1.6, 28, "#34282E", a=0.90)
    # Festive muted-editorial bunting pennant string across café upper facade!
    pcols = ["#C84E46", "#E07E3E", "#E6B848", "#4E8E64", "#4676A4", "#865496"]
    for i in range(6):
        px_f = cx0 + 10 + i * 20
        c.poly("mid_architecture", [(px_f, 162), (px_f + 16, 162), (px_f + 8, 173)], pcols[i])
        c.poly("lit_night", [(px_f, 162), (px_f + 16, 162), (px_f + 8, 173)], pcols[i], a=0.84)
    c.rect("mid_architecture", cx0 + 8, 178, cw0 - 16, gy - 178, "#241E1C")
    c.rect("lit_night", cx0 + 10, 180, cw0 - 20, gy - 202, "#FFD27A", a=0.78)
    for mi in range(3):
        mx_m = cx0 + 28 + mi * 34
        c.ellipse("mid_architecture", mx_m, 206, 6.2, 5.2, "#467A48")
        c.ellipse("lit_night", mx_m, 206, 6.2, 5.2, "#3A6A3C", a=0.86)
        c.rect("mid_architecture", mx_m - 4, 208, 8, 4.0, "#C46240")
    c.rect("mid_architecture", cx0 + 10, 211, cw0 - 20, gy - 211, "#5C3A26")
    c.rect("lit_night", cx0 + 10, 211, cw0 - 20, gy - 211, "#44281C", a=0.90)
    for lp_x in (cx0 + 42, cx0 + 96):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189.5, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189.5, 11, "#FFE498", "#E89646", 0.34)

    # Ochre-brick Bakery & Flower Shop (x=820..954)
    bx, bw = 820.0, 134.0
    c.rect("mid_architecture", bx, 118, bw, gy - 118, grad=lin_grad(bx, 118, bx + bw, 118, "#D4A45C", "#AA7E3E"))
    for bi in range(84):
        c.rect("mid_architecture", bx + 4 + ((bi * 31) % 124), 124 + ((bi * 19) % 100), 4.6, 1.9, "#E6BE78" if bi % 3 == 0 else "#825C28", a=0.28)
    c.cornice_dentils("mid_architecture", bx, 112, bw, 7.6, "#3C4658", "#64728A", "#4A3620")
    for wx in (bx + 18, bx + 72):
        c.rect("mid_architecture", wx, 130, 34, 28, "#2A2E3A")
        c.rect("lit_night", wx + 1.5, 131.5, 31, 25, "#FFDE90", a=0.80)
        c.rect("lit_night", wx + 16.2, 130, 1.6, 28, "#34282E", a=0.90)
    c.rect("mid_architecture", bx + 8, 178, bw - 16, gy - 178, "#241E1C")
    c.rect("lit_night", bx + 10, 180, bw - 42, gy - 202, "#FFD27A", a=0.78)
    for pi in range(4):
        px_b = bx + 20 + pi * 17
        c.ellipse("mid_architecture", px_b, 207, 6.0, 4.0, "#C87A38")
        c.ellipse("lit_night", px_b, 207, 6.0, 4.0, "#B86A28", a=0.88)
    c.rect("mid_architecture", bx + 10, 211, bw - 42, gy - 211, "#5C3A26")
    c.rect("lit_night", bx + 10, 211, bw - 42, gy - 211, "#44281C", a=0.90)
    c.rect("mid_architecture", bx + 52, 180, 1.8, 31, "#42342C")
    c.rect("lit_night", bx + 52, 180, 1.8, 31, "#2E241E", a=0.90)
    for lp_x in (bx + 32, bx + 72):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189.5, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189.5, 11, "#FFE498", "#E89646", 0.34)
    c.rect("mid_architecture", bx + 98, 180, 24, gy - 180, "#3C4658")
    c.rect("lit_night", bx + 102, 186, 16, 22, "#FFE296", a=0.90)
    c.scalloped_awning("mid_architecture", bx + 2, 165, bw - 4, 15, 9, "#3C4658", "#F6F0E4", "#1E242E")


def _draw_rainbow_crosswalk_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid basalt Capitol Hill promenade (640 flecks!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#BEB9B0", "#84807C"))
    for jx in range(42, int(PLACE_VB_W), 70):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#64625E", a=0.34)
    for jy in (gy + 18, gy + 42, gy + 66):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.28)
    for i in range(640):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 19) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#585A56" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)

    # Iconic Capitol Hill muted-editorial RAINBOW-striped crosswalk accent band!
    rcols = ["#C84E46", "#E07E3E", "#E6B848", "#4E8E64", "#4676A4", "#865496"]
    for i, col in enumerate(rcols):
        c.rect("ground_surface", 412 + i * 28, gy + 2, 24, 14, col, rx=1.2, a=0.88)

    # Wooden park bench + spoked coral commuter bike + vintage Seattle green globe lamps!
    bx = 304.0
    c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#54524C", a=0.28)
    c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#2F5842")
    c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#3E6E52")
    c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#2A4C38")
    c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#262832")
    c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#262832")
    cx, cy = 626.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#BEB9B0")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#7C807E", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#D45C4E")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#D45C4E")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#D45C4E")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)

    for lx in (294, 378, 636, 672):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#243A32")
        c.rect("near_street", lx - 5.2, 160, 10.4, 2.2, "#243A32")
        c.ellipse("near_street", lx, 155, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 32, gy + 26), (lx - 32, gy + 26)], "#FFD888", a=0.14)

    # Framing fiery crimson & gold autumn maples strictly clear of Conservatory glass dome!
    c.botanical_tree(294, gy + 2, 100, 21, 18, "#642824", "#B63A32", "#DE663E", "#F49E52", "#44342E", "#6E5248", seed=23, bounce_glow=True)
    c.botanical_tree(668, gy + 2, 102, 22, 18, "#5C3C2A", "#B26438", "#DE9244", "#F4BA58", "#44342E", "#6E5448", seed=43, bounce_glow=True)
    for li in range(88):
        ang = li * 2.39996
        base = 294 if li < 44 else 668
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.6),
            gy + 16 + math.sin(ang) * 10.0,
            2.2,
            1.3,
            "#C43A32" if li % 3 == 0 else "#DC8236" if li % 3 == 1 else "#E6B44C",
            a=0.82,
        )


def build_capitol_hill() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/seattle/capitol_hill",
        "Capitol Hill",
        "Volunteer Park Conservatory · Water Tower · Pike/Pine · Rainbow Walk",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_water_tower(c)
    _draw_conservatory_and_pool(c)
    _draw_left_pike_pine_and_apartments(c)
    _draw_right_arts_cafe_and_bakery(c)
    _draw_rainbow_crosswalk_and_props(c)
    return c.to_scene_dict()
