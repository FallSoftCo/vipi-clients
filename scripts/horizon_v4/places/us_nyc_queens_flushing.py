"""#058 Flushing, Queens, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Main Street & Roosevelt Ave / Flushing Town Hall plate (shard-02!):
  - Luminous plum-apricot-jade Queens twilight sky w/ soft sun shafts, cirrus wisps,
    layered cumulus banks, crescent moon, soaring dusk swallows & Blue Hour stars
  - Far skyline & elevated 7-TRAIN steel viaduct cutting cleanly across the open
    central vista w/ 2-car stainless-steel MTA train & signature purple route stripe
  - Hero Center-Left: 1862 Romanesque Revival FLUSHING TOWN HALL (terracotta brick,
    limestone banding, tall square clock/bell tower w/ hipped slate roof, copper
    finial & razor-sharp backlit clock hands, triple arched portal, warm arched windows)
  - Center-Right: Jade-tiled ceremonial plaza archway framing the bustling twilight
    corridor + overhead festoon string of glowing ruby, tangerine & gold silk lanterns
  - Shimmering civic reflecting fountain basin across center (mid_water) mirroring
    red lantern glow & 7-Train twilight lights w/ 130 calligraphic wave glints
  - Left storefronts: Jade-tiled Dim-Sum & Bakery (tiered bamboo steamers w/ curling
    steam, golden buns, Edison pendants & red silk lanterns) + Saffron-brick Tea
    Apothecary (drawer wall, jade emblem blade sign & striped awning)
  - Right storefronts: Contemporary cedar-and-indigo Matcha/Boba Cafe (pastel cups,
    moon emblem & glass balcony apartments) + Vermilion Lantern Shophouse (porcelain
    bowls, citrus produce crates crisp below clipped night glow, emerald tile eaves)
  - Broad granite & porphyry Main St. plaza (720+ flecks!), wooden benches, spoked
    coral delivery bike, bamboo/chrysanthemum planters, ginkgo-gold framing trees,
    twin-globe lamps & 92 golden-angle fallen ginkgo leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_viaduct(c: PlaceSceneCanvas) -> None:
    wl = 186.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#343266", "#FFC08E", 0.0, 0.90))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 124, grad=lin_grad(0, 62, 0, wl, "#D86E68", "#FFD89E", 0.0, 0.34))
    c.ellipse("sky_haze", 482, 136, 152, 118, grad=rad_grad(482, 136, 152, "#FFF4CE", "#EC8262", 0.54, 0.0))
    for sx, sw, tilt, a0 in [(380, 50, -24, 0.08), (482, 86, 0, 0.10), (584, 48, 24, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE4B8", "#FFE4B8", a0, 0.0),
        )
    c.cirrus_streak(214, 22, 198, 3.2, "#FFE4C8", 0.30)
    c.cirrus_streak(742, 20, 196, 3.4, "#F6C2CC", 0.28)
    c.cumulus_bank(338, 42, 168, 16, "#6C5D94", "#CC808C", "#FFDAAE", a=0.38, seed=17)
    c.cumulus_bank(736, 40, 162, 15, "#64588E", "#C27886", "#FAD0AC", a=0.34, seed=37)
    mx, my = 886.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(390, 48, 0.66), (412, 40, 0.54), (586, 46, 0.62)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3E2C46",
            a=0.66,
        )
    for i in range(30):
        sx = 24 + ((i * 217 + (i % 5) * 59 + 13) % 912)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 52)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # Distant Flushing contemporary mid-rise towers behind the 7-Train corridor
    for tx, ty, tw, col in [
        (264, 108, 30, "#6E6892"), (300, 120, 26, "#7E749A"), (436, 98, 32, "#62668E"),
        (472, 114, 28, "#747096"), (504, 102, 30, "#686C92"), (538, 116, 26, "#7A749A"),
        (568, 94, 32, "#60648C"), (606, 112, 28, "#726E94"), (638, 122, 28, "#7E789C"),
    ]:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.84)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, wl - ty, "#404264", a=0.42)
        for wy in range(ty + 6, int(wl) - 22, 7):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx * 7 + wy * 5) % 4:
                    c.rect("lit_night", wx, wy, 2.4, 2.5, "#FFE4A2" if (wx + wy) % 3 else "#F6C89E", a=0.70)

    # Elevated MTA 7-TRAIN steel viaduct + 2-car purple-stripe stainless train!
    for vx in (296, 360, 424, 488, 552, 616):
        c.rect("far_horizon", vx - 3.2, 162, 6.4, wl - 162, "#424652")
        c.rect("far_horizon", vx - 5.2, 174, 10.4, 4.0, "#303440")
    c.rect("far_horizon", 252, 154, 434, 8.8, "#464C58")
    c.rect("far_horizon", 252, 154, 434, 1.8, "#6E7482")
    for tx in (430.0, 528.0):
        c.rect("far_horizon", tx, 136, 92, 18, "#D4DCE4", rx=2.0)
        c.rect("far_horizon", tx, 148, 92, 2.4, "#924C9E")  # iconic 7-Train purple stripe!
        c.ellipse("far_horizon", tx + 46, 149.2, 3.2, 3.2, "#924C9E")
        for wx in range(int(tx) + 6, int(tx) + 84, 12):
            c.rect("far_horizon", wx, 140, 8.2, 5.8, "#28303C", rx=0.8)
            c.rect("lit_night", wx + 0.8, 140.8, 6.6, 4.2, "#FFE096", a=0.92)


def _draw_reflecting_basin_and_landmarks(c: PlaceSceneCanvas) -> None:
    wl, gy = 186.0, c.ground_y
    # Serene granite-rimmed civic reflecting lotus basin across open center (mid_water)
    c.rect("mid_water", 250, wl, 444, gy - wl, grad=lin_grad(250, wl, 250, gy, "#264F6C", "#163046"))
    c.rect("mid_water", 250, wl, 444, 4.0, "#DCD4C4", a=0.82)
    for i in range(130):
        c.wave_glint("mid_water", 262 + ((i * 83) % 416), wl + 5 + ((i * 19) % 36), 8 + (i % 4) * 5, 1.0, "#9ED0E2", 0.22 + (i % 3) * 0.06)
    for i in range(10):
        c.wave_glint("mid_water", 482 + ((i * 7) % 13) - 6, wl + 6 + i * 3.6, 98 - i * 5.2, 1.8, "#FFE0AA", 0.44 - i * 0.032)
    # Floating lotus lily pads & coral blossoms on the calm basin
    for lx_p, ly_p in [(458, 206), (480, 214), (506, 208), (586, 210), (618, 204)]:
        c.ellipse("mid_water", lx_p, ly_p, 8.2, 2.8, "#3B6C4E", a=0.88)
        c.ellipse("mid_water", lx_p - 1.5, ly_p - 0.8, 3.0, 2.0, "#F098A4", a=0.92)
    for rx in (348, 420, 492, 560, 628):
        c.wave_glint("lit_night", rx, wl + 18, 26, 2.2, "#FF8A68" if rx % 2 else "#FFE096", 0.36)

    # HERO CENTER-LEFT: 1862 Romanesque Revival FLUSHING TOWN HALL (x=276..436)!
    hx, hw = 276.0, 148.0
    c.rect("mid_landmark", hx, 128, hw, gy - 128, grad=lin_grad(hx, 128, hx + hw, 128, "#C26046", "#8F3E2E"))
    for bi in range(120):
        bx = hx + 4 + ((bi * 37 + (bi // 7) * 13) % int(hw - 10))
        by = 136 + ((bi * 19 + (bi // 9) * 11) % 88)
        c.rect("mid_landmark", bx, by, 5.0, 2.1, "#D67658" if bi % 3 == 0 else "#702C20", a=0.28)
    # Crisp limestone stringcourses & projecting slate hip roof
    for ly in (148, 178, 216):
        c.rect("mid_landmark", hx - 1, ly, hw + 2, 3.4, "#E6DCCA")
    c.poly("mid_landmark", [(hx - 6, 129), (hx + hw + 6, 129), (hx + hw - 12, 108), (hx + 12, 108)], "#3C4658")
    c.rect("mid_landmark", hx - 6, 127, hw + 12, 3.6, "#E6DCCA")
    # Tall square corner clock/bell tower (cx=306)!
    tcx, tw = 306.0, 38.0
    c.rect("mid_landmark", tcx - tw * 0.5, 68, tw, gy - 68, grad=lin_grad(tcx - tw * 0.5, 68, tcx + tw * 0.5, 68, "#CC684E", "#8A3C2C"))
    c.rect("mid_landmark", tcx - tw * 0.5 - 2, 68, tw + 4, 3.8, "#E8DECC")
    c.poly("mid_landmark", [(tcx - tw * 0.5 - 4, 69), (tcx + tw * 0.5 + 4, 69), (tcx, 38)], "#343E50")
    c.rect("mid_landmark", tcx - 1.2, 26, 2.4, 14, "#D6A856")
    c.ellipse("mid_landmark", tcx, 26, 2.6, 2.6, "#E8C46A")
    # Backlit clockface w/ razor-sharp hands!
    c.ellipse("mid_landmark", tcx, 84, 9.6, 9.6, "#E8DECC")
    c.ellipse("mid_landmark", tcx, 84, 7.6, 7.6, "#FFF6DA")
    c.ellipse("lit_night", tcx, 84, 8.0, 8.0, "#FFEAA8", a=0.92)
    c.glow_halo(tcx, 84, 18, "#FFE6A2", "#E89A46", 0.30)
    c.beam("mid_landmark", tcx, 84, tcx, 78.2, 1.3, "#2A2428")
    c.beam("mid_landmark", tcx, 84, tcx + 4.4, 86.2, 1.2, "#2A2428")
    c.beam("lit_night", tcx, 84, tcx, 78.2, 1.3, "#2A2428")
    c.beam("lit_night", tcx, 84, tcx + 4.4, 86.2, 1.2, "#2A2428")
    # Tower belfry arch louvers & hall Romanesque arched windows
    c.arch_win("mid_landmark", tcx - 6, 102, 12, 16, "#322E38")
    c.arch_win("mid_landmark", tcx - 8, 134, 16, 22, "#2A2834")
    c.arch_win("lit_night", tcx - 6.5, 135.5, 13, 19, "#FFE096", a=0.84)
    c.rect("lit_night", tcx - 0.6, 135.5, 1.2, 19, "#34282E", a=0.88)
    for wx in (340, 368, 396):
        c.arch_win("mid_landmark", wx, 136, 18, 28, "#2A2834")
        c.arch_win("lit_night", wx + 1.5, 137.5, 15, 25, "#FFDE92", a=0.82)
        c.rect("lit_night", wx + 8.4, 137.5, 1.2, 25, "#34282E", a=0.88)
        c.rect("lit_night", wx + 1.5, 152, 15, 1.2, "#34282E", a=0.88)
    # Grand triple-arch limestone entrance portal!
    for ax in (338, 366, 394):
        c.arch_win("mid_landmark", ax - 2, 184, 24, 48, "#E6DCCA")
        c.arch_win("mid_landmark", ax + 1.5, 188, 17, 44, "#3A2824")
        c.arch_win("lit_night", ax + 2.5, 190, 15, 28, "#FFD684", a=0.78)
        c.rect("lit_night", ax + 9.4, 190, 1.2, 28, "#382420", a=0.90)

    # CENTER-RIGHT: Iconic Jade-Tiled Ceremonial Flushing Plaza Archway (Paifang, x=496..648)!
    px0, px1 = 498.0, 646.0
    pmid = (px0 + px1) * 0.5
    for cx_p in (px0 + 14, px0 + 38, px1 - 38, px1 - 14):
        c.rect("mid_landmark", cx_p - 4.0, 146, 8.0, gy - 146, grad=lin_grad(cx_p - 4, 146, cx_p + 4, 146, "#C83B32", "#86201C"))
        c.rect("mid_landmark", cx_p - 6.0, gy - 10, 12.0, 10, "#DCD2C2")
    # Crossbeam frieze w/ geometric gold lattice + upturned jade-glazed ceramic tile eaves!
    c.rect("mid_landmark", px0 + 10, 152, px1 - px0 - 20, 12, "#245C50")
    for gx in range(int(px0) + 18, int(px1) - 18, 14):
        c.rect("mid_landmark", gx, 154, 8, 8, "#E6BC58", a=0.72)
        c.rect("mid_landmark", gx + 2, 156, 4, 4, "#C83B32", a=0.80)
    # Side lower eaves
    for ex0, ew in [(px0 - 2, 46), (px1 - 44, 46)]:
        c.poly("mid_landmark", [(ex0, 152), (ex0 + ew, 152), (ex0 + ew - 6, 143), (ex0 + 6, 143)], "#287664")
        c.rect("mid_landmark", ex0 + 4, 141.5, ew - 8, 2.4, "#E6BC58")
    # Elevated central hipped jade roof w/ sweeping dragon-upturned corners
    c.poly("mid_landmark", [(px0 + 20, 144), (pmid, 120), (px1 - 20, 144)], "#287664")
    c.poly("mid_landmark", [(px0 + 16, 144), (px0 + 30, 138), (px1 - 30, 138), (px1 - 16, 144)], "#1F5E50")
    c.rect("mid_landmark", px0 + 36, 135, px1 - px0 - 72, 2.8, "#E6BC58")
    c.ellipse("mid_landmark", pmid, 118, 4.4, 4.4, "#E8BA54")
    c.ellipse("lit_night", pmid, 118, 4.8, 4.8, "#FFE694", a=0.90)
    c.glow_halo(pmid, 136, 42, "#FFD278", "#E66844", 0.24)
    # Pair of hanging ruby silk lanterns suspended inside the archway span
    for lx_a in (px0 + 56, px1 - 56):
        c.rect("mid_landmark", lx_a - 0.6, 164, 1.2, 10, "#2A1E1E")
        c.ellipse("mid_landmark", lx_a, 178, 5.2, 6.2, "#D6362E")
        c.ellipse("lit_night", lx_a, 178, 5.6, 6.6, "#FF6E48", a=0.88)
        c.rect("mid_landmark", lx_a - 3.0, 171.6, 6.0, 1.6, "#E8BA54")
        c.rect("mid_landmark", lx_a - 3.0, 183.4, 6.0, 1.6, "#E8BA54")
        c.rect("mid_landmark", lx_a - 0.6, 172.8, 1.2, 10.6, "#9A1E18", a=0.45)
        c.rect("mid_landmark", lx_a - 0.8, 184.8, 1.6, 4.8, "#E8BA54")
        c.glow_halo(lx_a, 178, 14, "#FF8A52", "#E64030", 0.34)


def _draw_left_dimsum_and_apothecary(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left Hero: Jade-Tiled DIM-SUM & BAKERY (x=8..146)
    x0, w0 = 8.0, 138.0
    c.rect("mid_architecture", x0, 104, w0, gy - 104, grad=lin_grad(x0, 104, x0 + w0, 104, "#F2E6D2", "#CCC0A8"))
    for fi in range(90):
        fx = x0 + 4 + ((fi * 37 + (fi // 8) * 13) % int(w0 - 10))
        fy = 112 + ((fi * 23 + (fi // 6) * 11) % 112)
        c.rect("mid_architecture", fx, fy, 4.0, 1.5, "#B09E82", a=0.22)
    # Upturned jade ceramic tile parapet roof
    c.poly("mid_architecture", [(x0 - 4, 104), (x0 + w0 + 4, 104), (x0 + w0 - 6, 92), (x0 + 6, 92)], "#287664")
    c.rect("mid_architecture", x0 + 4, 90, w0 - 8, 2.8, "#E8BA54")
    for wx in (22, 62, 102):
        c.rect("mid_architecture", wx, 118, 26, 30, "#2C303C")
        c.rect("lit_night", wx + 1.5, 119.5, 23, 27, "#FFDE90", a=0.80)
        c.rect("mid_architecture", wx + 12.2, 118, 1.6, 30, "#E6DCCA")
        c.rect("lit_night", wx + 12.2, 118, 1.6, 30, "#382C2E", a=0.90)
        c.rect("lit_night", wx, 132, 26, 1.6, "#382C2E", a=0.90)
        # Bamboo slat valance across top third of upper window
        c.rect("mid_architecture", wx + 1.5, 119.5, 23, 7, "#B88C52", a=0.72)
        c.rect("lit_night", wx + 1.5, 119.5, 23, 7, "#7A582C", a=0.65)
    # Warm backlit storefront displaying tiered bamboo dim-sum steamers + golden sesame buns!
    c.rect("mid_architecture", x0 + 8, 178, w0 - 16, gy - 178, "#2A2220")
    c.rect("lit_night", x0 + 10, 180, w0 - 40, gy - 202, "#FFD27A", a=0.76)
    for si in range(3):
        sx = x0 + 24 + si * 24
        for tier in range(3):
            ty = 207 - tier * 5.2
            c.rect("mid_architecture", sx - 8, ty, 16, 4.6, "#D6AE68" if tier % 2 else "#BE924E", rx=1.0)
            c.rect("lit_night", sx - 8, ty, 16, 4.6, "#B6823C", a=0.84)
        c.ellipse("mid_architecture", sx, 192, 6.2, 2.2, "#F6F0E6", a=0.58)
        c.ellipse("mid_architecture", sx + 2, 188, 5.0, 2.0, "#F6F0E6", a=0.40)
    c.rect("mid_architecture", x0 + 10, 212, w0 - 40, gy - 212, "#6E3A2A")
    c.rect("lit_night", x0 + 10, 212, w0 - 40, gy - 212, "#4E261C", a=0.90)
    c.rect("mid_architecture", x0 + 102, 180, 26, gy - 180, "#9E2B24")
    c.rect("lit_night", x0 + 106, 186, 18, 22, "#FFE296", a=0.90)
    c.rect("lit_night", x0 + 114.2, 180, 1.6, 48, "#6E1C18", a=0.92)
    c.scalloped_awning("mid_architecture", x0 + 2, 165, w0 - 4, 15, 10, "#B8322A", "#E8BA54", "#241418")
    # Pair of hanging ruby silk lanterns beneath the awning eaves!
    for lx_s in (x0 + 16, x0 + w0 - 16):
        c.ellipse("mid_architecture", lx_s, 186, 4.6, 5.8, "#D8342A")
        c.ellipse("lit_night", lx_s, 186, 5.0, 6.2, "#FF6E44", a=0.90)
        c.rect("mid_architecture", lx_s - 0.8, 192, 1.6, 4.5, "#E8BA54")
        c.glow_halo(lx_s, 186, 12, "#FF8A50", "#D6362A", 0.34)

    # Saffron-brick Corner TEA APOTHECARY (x=146..264)
    ax, aw = 146.0, 118.0
    c.rect("mid_architecture", ax, 116, aw, gy - 116, grad=lin_grad(ax, 116, ax + aw, 116, "#D68248", "#A85E32"))
    for bi in range(86):
        bx = ax + 4 + ((bi * 31 + (bi // 7) * 13) % int(aw - 10))
        by = 124 + ((bi * 19 + (bi // 6) * 11) % 100)
        c.rect("mid_architecture", bx, by, 4.8, 2.0, "#E89A60" if bi % 3 == 0 else "#824220", a=0.28)
    c.cornice_dentils("mid_architecture", ax, 110, aw, 7.6, "#245C50", "#3D8878", "#183832")
    for wx in (ax + 18, ax + 68):
        c.rect("mid_architecture", wx, 130, 26, 28, "#2C303C")
        c.rect("lit_night", wx + 1.5, 131.5, 23, 25, "#FFDE90", a=0.80)
        c.rect("lit_night", wx + 12.2, 130, 1.6, 28, "#382C2E", a=0.90)
        c.rect("lit_night", wx, 143, 26, 1.6, "#382C2E", a=0.90)
        c.rect("mid_architecture", wx + 12.2, 130, 1.6, 28, "#F2E6D2")
        c.rect("mid_architecture", wx, 143, 26, 1.6, "#F2E6D2")
    # Glowing apothecary tea-drawer wall & hanging jade circle emblem blade sign
    c.rect("mid_architecture", ax + 8, 178, aw - 16, gy - 178, "#2B201E")
    c.rect("lit_night", ax + 10, 180, aw - 20, gy - 202, "#FFCC74", a=0.74)
    for dy_r in range(3):
        for dx_c in range(5):
            rx_d = ax + 14 + dx_c * 14
            ry_d = 186 + dy_r * 7.8
            c.rect("mid_architecture", rx_d, ry_d, 11.5, 6.2, "#7C4A2C")
            c.rect("lit_night", rx_d, ry_d, 11.5, 6.2, "#6E3E22", a=0.76)
            c.ellipse("mid_architecture", rx_d + 5.7, ry_d + 3.1, 1.0, 1.0, "#E8BA54")
    c.rect("mid_architecture", ax + 10, 212, aw - 20, gy - 212, "#5E3824")
    c.rect("lit_night", ax + 10, 212, aw - 20, gy - 212, "#46281A", a=0.90)
    c.scalloped_awning("mid_architecture", ax + 2, 166, aw - 4, 15, 9, "#245C50", "#F4ECE0", "#182C26")
    # Clean graphic jade medallion blade sign (zero fake gibberish text!)
    c.rect("mid_architecture", ax + aw - 2, 146, 8, 2.2, "#242830")
    c.ellipse("mid_architecture", ax + aw + 8, 154, 7.6, 7.6, "#287664")
    c.ellipse("lit_night", ax + aw + 8, 154, 8.0, 8.0, "#50B89E", a=0.86)
    c.ellipse("mid_architecture", ax + aw + 8, 154, 3.6, 3.6, "#E8BA54")


def _draw_right_boba_and_lantern_shop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Contemporary slate-indigo & cedar-slatted MATCHA / BOBA CAFE (x=678..812)
    bx, bw = 678.0, 134.0
    c.rect("mid_architecture", bx, 96, bw, gy - 96, grad=lin_grad(bx, 96, bx + bw, 96, "#3C4C66", "#2A364C"))
    # Upper modern glass curtain wall balconies w/ railings re-asserted on lit_night!
    for fl_y in (110, 140):
        for wx in (bx + 12, bx + 52, bx + 92):
            c.rect("mid_architecture", wx, fl_y, 28, 22, "#202A38")
            c.rect("lit_night", wx + 1.5, fl_y + 1.5, 25, 19, "#FFDC92" if (wx + fl_y) % 2 else "#B8E4D2", a=0.78)
            c.rect("mid_architecture", wx + 13.2, fl_y, 1.6, 22, "#465872")
            c.rect("lit_night", wx + 13.2, fl_y, 1.6, 22, "#263242", a=0.90)
        c.rect("mid_architecture", bx + 6, fl_y + 20, bw - 12, 2.2, "#8896A8")
        c.rect("lit_night", bx + 6, fl_y + 20, bw - 12, 2.2, "#323C4C", a=0.88)
    # Warm cedar-slat lower storefront fascia & pastel boba cups display!
    c.rect("mid_architecture", bx, 168, bw, 12, "#B87E4E")
    for sx in range(int(bx) + 6, int(bx + bw) - 4, 8):
        c.rect("mid_architecture", sx, 168, 2.0, 12, "#7C4E2C", a=0.62)
    c.rect("mid_architecture", bx + 8, 180, bw - 16, gy - 180, "#242228")
    c.rect("lit_night", bx + 10, 182, bw - 40, gy - 204, "#FFE0A4", a=0.78)
    for ci, col in enumerate(["#A8D69E", "#F0A8B6", "#E8BA68", "#C898C4"]):
        cx_cup = bx + 20 + ci * 18
        c.poly("mid_architecture", [(cx_cup - 4, 211), (cx_cup + 4, 211), (cx_cup + 5, 198), (cx_cup - 5, 198)], col)
        c.poly("lit_night", [(cx_cup - 4, 211), (cx_cup + 4, 211), (cx_cup + 5, 198), (cx_cup - 5, 198)], col, a=0.88)
        c.ellipse("mid_architecture", cx_cup, 198, 5.0, 2.2, "#EAF4F8", a=0.72)
        c.ellipse("lit_night", cx_cup, 198, 5.0, 2.2, "#FFF2D8", a=0.65)
        for pi in (-2.0, 0.0, 2.0):
            c.ellipse("mid_architecture", cx_cup + pi, 209.6, 1.0, 1.0, "#2B1E24")
            c.ellipse("lit_night", cx_cup + pi, 209.6, 1.0, 1.0, "#2B1E24", a=0.90)
        c.rect("mid_architecture", cx_cup - 0.8, 191, 1.6, 8, "#2A2428")
        c.rect("lit_night", cx_cup - 0.8, 191, 1.6, 8, "#2A2428", a=0.88)
    for lp_x in (bx + 36, bx + 72):
        c.rect("mid_architecture", lp_x - 0.6, 182, 1.2, 7.5, "#262228")
        c.rect("lit_night", lp_x - 0.6, 182, 1.2, 7.5, "#2E2620", a=0.90)
        c.ellipse("lit_night", lp_x, 190, 3.0, 3.0, "#FFF4C8", a=0.95)
        c.glow_halo(lp_x, 190, 10, "#FFE498", "#E8A24A", 0.30)
    c.rect("mid_architecture", bx + 54, 182, 1.8, 30, "#465872")
    c.rect("lit_night", bx + 54, 182, 1.8, 30, "#263242", a=0.90)
    c.rect("mid_architecture", bx + 10, 212, bw - 40, gy - 212, "#5E3C28")
    c.rect("lit_night", bx + 10, 212, bw - 40, gy - 212, "#462C1E", a=0.90)
    c.rect("mid_architecture", bx + 102, 182, 22, gy - 182, "#245C50")
    c.rect("lit_night", bx + 105, 188, 16, 22, "#FFE498", a=0.90)
    c.rect("lit_night", bx + 112.2, 182, 1.6, 46, "#183C34", a=0.90)
    # Glowing circular moon graphic neon disc!
    c.ellipse("mid_architecture", bx + bw - 22, 173, 5.2, 5.2, "#FFE8A8")
    c.glow_halo(bx + bw - 22, 173, 12, "#FFF0BE", "#E8A64C", 0.34)

    # Vermilion Night Market LANTERN SHOPHOUSE (x=812..952)
    rx, rw = 812.0, 140.0
    c.rect("mid_architecture", rx, 108, rw, gy - 108, grad=lin_grad(rx, 108, rx + rw, 108, "#EFE0CC", "#C4B49C"))
    c.poly("mid_architecture", [(rx - 3, 108), (rx + rw + 4, 108), (rx + rw - 6, 96), (rx + 6, 96)], "#287664")
    c.rect("mid_architecture", rx + 4, 94, rw - 8, 2.8, "#E8BA54")
    for wx in (rx + 18, rx + 62, rx + 104):
        c.rect("mid_architecture", wx, 122, 24, 28, "#2C2E3A")
        c.rect("lit_night", wx + 1.5, 123.5, 21, 25, "#FFD88A", a=0.78)
        c.rect("lit_night", wx + 11.2, 122, 1.6, 28, "#382C2E", a=0.90)
        c.rect("lit_night", wx, 136, 24, 1.6, "#382C2E", a=0.90)
        c.rect("mid_architecture", wx + 11.2, 122, 1.6, 28, "#EFE6D8")
        c.rect("mid_architecture", wx, 136, 24, 1.6, "#EFE6D8")
    # Vermilion lacquer framing & produce crates strictly crisp below clipped night glow!
    c.rect("mid_architecture", rx + 8, 178, rw - 16, gy - 178, "#2C201E")
    c.rect("lit_night", rx + 10, 180, rw - 20, 22, "#FFD27A", a=0.78)
    for lp_x in (rx + 36, rx + 72, rx + 106):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8, "#2A1E1E")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8, "#36201C", a=0.90)
        c.ellipse("mid_architecture", lp_x, 192, 4.4, 5.4, "#D6362E")
        c.ellipse("lit_night", lp_x, 192, 4.8, 5.8, "#FF7248", a=0.90)
        c.glow_halo(lp_x, 192, 11, "#FF8852", "#D6362A", 0.32)
    # Outdoor stepped slatted wooden produce crates (mandarins, bok choy & dragonfruit!)
    for ci, col in enumerate(["#E87E2E", "#5E9646", "#D64470", "#F0A834"]):
        cx_c = rx + 14 + ci * 28
        c.rect("ground_surface", cx_c, 210, 24, 22, "#7C5234", rx=1.0)
        c.rect("ground_surface", cx_c, 216, 24, 1.2, "#4C2E1A", a=0.65)
        c.rect("ground_surface", cx_c, 223, 24, 1.2, "#4C2E1A", a=0.65)
        for fi in range(4):
            c.ellipse("ground_surface", cx_c + 5 + fi * 4.6, 209.5, 3.0, 2.8, col)
    c.scalloped_awning("mid_architecture", rx + 2, 165, rw - 4, 15, 10, "#9E2B24", "#F4ECE0", "#221216")


def _draw_lantern_festoon_plaza_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid granite & porphyry Flushing civic plaza (720+ coprime flecks, zero brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C4BAB0", "#867E78"))
    for jx in range(42, int(PLACE_VB_W), 72):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#6A6460", a=0.34)
    for jy in (gy + 18, gy + 42, gy + 66):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#706A64", a=0.28)
    for i in range(700):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 19) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#5E5856" if i % 2 else "#B4967E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.32 if i % 2 else 0.22)

    # Twin graceful overhead silk-lantern festoons strictly clear of Town Hall windows!
    for x0, y0, cx_f, cy_f, x1, y1, count in [
        (424, 108, 498, 120, 572, 114, 5),
        (572, 114, 625, 116, 678, 98, 4),
    ]:
        c.cable_quad("near_street", x0, y0, cx_f, cy_f, x1, y1, 1.3, "#2A2024", steps=12, a=0.88)
        for i in range(count):
            t = (i + 0.5) / count
            mt = 1.0 - t
            lx = mt * mt * x0 + 2 * mt * t * cx_f + t * t * x1
            ly = mt * mt * y0 + 2 * mt * t * cy_f + t * t * y1
            col = "#D8342A" if i % 3 == 0 else "#EC7A2C" if i % 3 == 1 else "#E8BA46"
            gcol = "#FF6E46" if i % 3 == 0 else "#FFA652" if i % 3 == 1 else "#FFE282"
            c.rect("near_street", lx - 0.5, ly, 1.0, 4.2, "#2A1E1E")
            c.ellipse("near_street", lx, ly + 8.2, 4.2, 5.0, col)
            c.rect("near_street", lx - 2.4, ly + 3.2, 4.8, 1.3, "#E8BA54")
            c.rect("near_street", lx - 2.4, ly + 12.2, 4.8, 1.3, "#E8BA54")
            c.rect("near_street", lx - 0.7, ly + 13.4, 1.4, 3.8, "#E8BA54")
            c.ellipse("lit_night", lx, ly + 8.2, 4.6, 5.4, gcol, a=0.90)
            c.glow_halo(lx, ly + 8.2, 11, gcol, "#E64A32", 0.30)

    # Subtle crimson-capped granite bollards bordering reflecting pool edge
    for bx in (268, 354, 440, 526, 612, 668):
        c.rect("near_street", bx - 2.6, gy - 12, 5.2, 13, "#B8B0A4")
        c.rect("near_street", bx - 3.0, gy - 13.8, 6.0, 2.2, "#B8322A")

    # Wooden plaza benches + spoked coral delivery bike + terracotta chrysanthemum planters
    for bx in (312, 578):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#5A524E", a=0.28)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#8B4E32")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#A8623E")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#743E26")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#262832")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#262832")
    cx, cy = 432.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#C4BAB0")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#82848E", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#D45848")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#D45848")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#D45848")
    c.rect("ground_surface", cx - 18, cy - 16, 10.5, 8.5, "#C84A38", rx=1.4)
    for px_o in (148, 812):
        c.poly("ground_surface", [(px_o - 7, gy + 1), (px_o + 7, gy + 1), (px_o + 5, gy + 12), (px_o - 5, gy + 12)], "#9E4632")
        c.rect("ground_surface", px_o - 8, gy - 1, 16, 2.8, "#B85C42")
        c.ellipse("ground_surface", px_o, gy - 4, 8.4, 5.2, "#467042")
        for fi in range(3):
            c.ellipse("ground_surface", px_o - 4 + fi * 4, gy - 6.2, 2.4, 2.0, "#E8B63E" if fi % 2 else "#D64E5A")

    # Double-globe Flushing streetlamps placed cleanly in open plaza seams!
    for lx in (264, 462, 658):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#242832")
        c.rect("near_street", lx - 5.6, 160, 11.2, 2.0, "#242832")
        for ox in (-5.0, 5.0):
            c.ellipse("near_street", lx + ox, 155.5, 3.6, 4.0, "#FFF4CE")
            c.ellipse("lit_night", lx + ox, 155.5, 4.2, 4.6, "#FFEAA8", a=0.95)
            c.glow_halo(lx + ox, 155.5, 14, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 8, 160), (lx + 8, 160), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)

    # Twin sculpted golden-ginkgo autumn trees strictly framing the open plaza seam!
    c.botanical_tree(266, gy + 2, 102, 22, 18, "#6E5A22", "#B8942E", "#E6C046", "#F8DA66", "#44342E", "#6E5A4C", seed=33, bounce_glow=True)
    c.botanical_tree(670, gy + 2, 106, 24, 20, "#6E5822", "#C09630", "#EAC448", "#FCE06C", "#44342E", "#6E5A4C", seed=51, bounce_glow=True)
    for li in range(92):
        ang = li * 2.39996
        base = 266 if li < 46 else 670
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.8),
            gy + 16 + math.sin(ang) * 10.0,
            2.4,
            1.4,
            "#E6BE42" if li % 3 else "#D4962E",
            a=0.84,
        )


def build_flushing() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/queens/flushing",
        "Flushing",
        "Main Street · Flushing Town Hall · 7-Train · Lantern Plaza",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_viaduct(c)
    _draw_reflecting_basin_and_landmarks(c)
    _draw_left_dimsum_and_apothecary(c)
    _draw_right_boba_and_lantern_shop(c)
    _draw_lantern_festoon_plaza_and_props(c)
    return c.to_scene_dict()
