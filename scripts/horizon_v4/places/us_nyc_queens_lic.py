"""#059 Long Island City, Queens, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Gantry Plaza State Park facing Midtown East (shard-02!):
  - Luminous rose-amber-cobalt East River sunset backlighting Midtown Manhattan w/
    sun shafts, cirrus wisps, cumulus banks, crescent moon, gulls & Blue Hour stars
  - Unmistakable Midtown East skyline across the river: Empire State Building,
    One Vanderbilt, UN Secretariat green-glass slab & General Assembly dome,
    CHRYSLER BUILDING scalloped sunburst crown, 601 Lexington 45-degree slanted
    roof, plus the double-cantilever QUEENSBORO (59TH ST.) BRIDGE right!
  - Wide shimmering East River (mid_water) w/ skyscraper reflections, 180
    calligraphic wave glints, crimson sign water reflection & NYC Ferry w/ wake
  - Hero Left-Center: Historic riveted-steel GANTRY TRANSFER BRIDGES w/ cross-braced
    portal trusses, overhead lifting beams & ballast counterweights
  - Hero Right-Center: Retro rooftop crimson neon waterfront sign structure w/
    glowing stylized geometric wave emblem & red disc (zero trademark/gibberish text!)
  - Far Edges: Sculpted glass LIC tower plinth left + converted brick LIC loft
    gallery/brewery right (rooftop water tower, steel loft mullions & Edison pendants)
  - Iconic Gantry Plaza slatted-cedar boardwalk + granite & coastal-grass riverwalk
    (720+ flecks!), cable river railing, reclining cedar lounge chairs, spoked
    mustard bike, modern angular park lamps, framing autumn trees & 88 fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_midtown_skyline(c: PlaceSceneCanvas) -> None:
    wl = 166.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#2C3870", "#FFC290", 0.0, 0.90))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 110, grad=lin_grad(0, 56, 0, wl, "#DE746E", "#FFDCA0", 0.0, 0.34))
    c.ellipse("sky_haze", 422, 128, 174, 122, grad=rad_grad(422, 128, 174, "#FFF6D6", "#F08460", 0.54, 0.0))
    for sx, sw, tilt, a0 in [(314, 52, -26, 0.08), (422, 92, 0, 0.10), (532, 50, 26, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE6BA", "#FFE6BA", a0, 0.0),
        )
    c.cirrus_streak(200, 20, 204, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(712, 22, 200, 3.4, "#F6C4D4", 0.28)
    c.cumulus_bank(312, 40, 170, 16, "#6C669E", "#D28694", "#FFDEB4", a=0.38, seed=11)
    c.cumulus_bank(748, 38, 164, 15, "#645E96", "#C67E8E", "#FAD4B2", a=0.32, seed=29)
    mx, my = 888.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(268, 46, 0.72), (294, 38, 0.58), (586, 44, 0.68)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3C2E48",
            a=0.68,
        )
    for i in range(32):
        sx = 20 + ((i * 223 + (i % 5) * 53 + 17) % 920)
        sy = 7 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 50)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # Background filler Midtown East towers (deep plum-indigo silhouettes)
    for tx, ty, tw, col in [
        (106, 114, 24, "#5E6288"), (134, 102, 26, "#54587E"), (218, 108, 28, "#60648C"),
        (298, 112, 24, "#5C6086"), (354, 100, 24, "#545880"), (414, 106, 28, "#5A5E86"),
        (506, 98, 26, "#565A82"), (536, 114, 26, "#62668E"), (568, 104, 28, "#585C84"),
        (648, 112, 26, "#60648C"), (680, 106, 24, "#585C84"), (710, 118, 24, "#646890"),
    ]:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.90)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, wl - ty, "#363858", a=0.45)
        for wy in range(ty + 6, int(wl) - 10, 6):
            for wx in range(tx + 3, tx + tw - 4, 5):
                if (wx * 7 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.0, 2.2, "#FFE6A6" if (wx + wy) % 3 else "#F8CAA0", a=0.68)

    # Iconic Midtown East Landmarks:
    # 1. Distant Empire State Building (x=180)
    esx = 180.0
    c.rect("far_horizon", esx - 14, 88, 28, wl - 88, "#68648A")
    c.rect("far_horizon", esx - 9, 68, 18, 22, "#746E94")
    c.rect("far_horizon", esx - 5, 52, 10, 17, "#7C769C")
    c.rect("far_horizon", esx - 1.2, 30, 2.4, 23, "#D2C8D8")
    c.rect("lit_night", esx - 4.2, 54, 8.4, 10, "#FFBC74", a=0.82)
    c.ellipse("lit_night", esx, 30, 1.8, 1.8, "#FF6468", a=0.94)

    # 2. UN Secretariat Building green-glass slab + curved General Assembly dome (x=256..294)
    c.rect("far_horizon", 254, 78, 22, wl - 78, "#4A787C")
    c.rect("far_horizon", 254, 78, 4, wl - 78, "#7AA8AC")
    for vy in range(84, int(wl) - 4, 7):
        c.rect("far_horizon", 257, vy, 17, 1.0, "#86B8BC", a=0.45)
        if vy % 14 == 0:
            c.rect("lit_night", 258, vy + 1.5, 14, 2.4, "#D8F4E8", a=0.52)
    c.path("far_horizon", f"M278,{wl}L278,150Q292,140,308,150L308,{wl}Z", "#C8D0D8")
    c.ellipse("far_horizon", 293, 144, 8.2, 3.6, "#DCE4EC")

    # 3. One Vanderbilt tapering faceted spire (x=324)
    c.poly("far_horizon", [(320, wl), (320, 56), (336, 46), (344, 56), (344, wl)], "#5D7A96")
    c.poly("far_horizon", [(332, wl), (332, 49), (336, 46), (344, 56), (344, wl)], "#3A5068")
    c.rect("far_horizon", 334.8, 26, 2.0, 22, "#DCE4EE")
    c.ellipse("lit_night", 335.8, 26, 1.6, 1.6, "#FFE6A2", a=0.92)

    # 4. HERO SKYLINE ICON: CHRYSLER BUILDING scalloped sunburst Art Deco crown (x=384)!
    chx = 384.0
    c.rect("far_horizon", chx - 14, 92, 28, wl - 92, "#6E6C8C")
    c.rect("far_horizon", chx - 11, 74, 22, 18, "#82809E")
    c.rect("far_horizon", chx - 14, 92, 5, wl - 92, "#B4B2C8", a=0.60)
    # Terraced metallic Art Deco arch crown!
    for tier, (tr, ty) in enumerate([(13.0, 74), (10.5, 65), (8.0, 57), (5.5, 49)]):
        c.path(
            "far_horizon",
            f"M{_r(chx - tr)},{_r(ty)}Q{_r(chx)},{_r(ty - tr * 1.15)},{_r(chx + tr)},{_r(ty)}Z",
            "#DCE4EC" if tier % 2 == 0 else "#C4CED8",
        )
        # Signature radiating glowing triangular Art Deco windows!
        for wi in range(-tier, tier + 1):
            wx = chx + wi * 3.0
            c.rect("far_horizon", wx - 0.8, ty - tr * 0.52, 1.6, 2.4, "#2A3042")
            c.rect("lit_night", wx - 0.8, ty - tr * 0.52, 1.6, 2.4, "#FFF0BE", a=0.95)
    c.poly("far_horizon", [(chx - 1.6, 46), (chx + 1.6, 46), (chx, 18)], "#E8EEF4")
    c.glow_halo(chx, 58, 20, "#FFEEC0", "#8CC4EA", 0.22)

    # 5. 601 Lexington / Citicorp Center (iconic 45-degree slanted white aluminum roof, x=466)!
    c.poly("far_horizon", [(454, wl), (454, 62), (484, 38), (484, wl)], "#DCE2E8")
    c.poly("far_horizon", [(470, wl), (470, 50), (484, 38), (484, wl)], "#A2AEBC")
    for sy in range(68, int(wl) - 8, 8):
        c.rect("far_horizon", 456, sy, 26, 1.4, "#4C586C", a=0.55)
        if sy % 16 == 0:
            c.rect("lit_night", 457, sy + 2.0, 12, 2.8, "#FFE6A8", a=0.68)

    # 6. Double-Cantilever QUEENSBORO (59TH STREET) BRIDGE right (x=518..696, both towers clear of trees!)
    deck_y = 148.0
    c.rect("far_horizon", 514, deck_y, 188, 4.4, "#464C5A")
    for px in (560.0, 652.0):
        c.rect("far_horizon", px - 3.6, 104, 7.2, wl - 104, "#5A606E")
        c.rect("far_horizon", px - 5.2, 102, 10.4, 3.0, "#7C8292")
        c.ellipse("lit_night", px, 100, 1.8, 1.8, "#FFE498", a=0.90)
    # Sweeping cantilever truss chords using pure open beams (zero filled blob!)
    pts_top = [(518, 146), (540, 128), (560, 106), (586, 126), (606, 134), (626, 126), (652, 106), (674, 128), (696, 146)]
    for i in range(len(pts_top) - 1):
        x0, y0 = pts_top[i]
        x1, y1 = pts_top[i + 1]
        c.beam("far_horizon", x0, y0, x1, y1, 2.0, "#505664")
        c.beam("far_horizon", x0, y0, x0, deck_y, 1.2, "#464C58", a=0.82)
        c.beam("far_horizon", x0, y0, x1, deck_y, 1.0, "#3E4450", a=0.72)
    for dl in range(520, 698, 16):
        c.ellipse("lit_night", dl, deck_y - 1.0, 1.5, 1.5, "#FFE49A", a=0.86)


def _draw_east_river_and_ferry(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#285878", "#132E44"))
    for i in range(14):
        c.wave_glint("mid_water", 422 + ((i * 9) % 15) - 7, wl + 6 + i * 3.8, 136 - i * 6.0, 1.8, "#FFE0B2", 0.48 - i * 0.030)
    # Soft crimson water reflection from the retro rooftop neon sign (x=786)
    for i in range(7):
        c.wave_glint("lit_night", 784 + ((i * 7) % 11) - 5, wl + 8 + i * 5.2, 56 - i * 4.5, 2.2, "#FF5E6A", 0.36 - i * 0.04)
    for i in range(180):
        c.wave_glint("mid_water", 18 + ((i * 89) % 920), wl + 5 + ((i * 19) % 54), 8 + (i % 4) * 5, 1.0, "#9ED2E6", 0.22 + (i % 3) * 0.06)
    for rx in (180, 265, 336, 384, 466, 560, 652):
        c.wave_glint("lit_night", rx, wl + 22, 26, 2.0, "#FFE09E", 0.34)
    # Subtle painterly pastel tower reflections in the East River
    for rx_t, rw_t, col_t in [(265, 16, "#5C989C"), (384, 22, "#FFE6BA"), (466, 20, "#DCE6F0")]:
        for ri in range(5):
            c.wave_glint("mid_water", rx_t, wl + 8 + ri * 5.6, rw_t - ri * 1.8, 1.6, col_t, 0.22 - ri * 0.03)

    # Iconic teal-and-white NYC FERRY gliding cleanly in open river gap (clear of lamp 488)!
    fx, fy = 434.0, wl + 32.0
    c.wave_glint("mid_water", fx - 28, fy + 4.8, 46, 2.4, "#EAF6FA", 0.46)
    c.poly("mid_water", [(fx - 26, fy - 4), (fx + 22, fy - 4), (fx + 30, fy + 1), (fx + 24, fy + 4), (fx - 24, fy + 4)], "#F2EEE6")
    c.rect("mid_water", fx - 24, fy + 0.2, 48, 2.6, "#1E88A6")  # signature NYC Ferry teal stripe!
    c.rect("mid_water", fx - 18, fy - 11.5, 34, 7.6, "#F6F2EA", rx=1.0)
    c.rect("mid_water", fx - 14, fy - 17.0, 24, 5.6, "#EAF0F4", rx=0.8)
    for wx in range(int(fx) - 15, int(fx) + 12, 6):
        c.rect("mid_water", wx, fy - 9.6, 4.2, 3.2, "#24303C")
        c.rect("lit_night", wx, fy - 9.6, 4.2, 3.2, "#FFE498", a=0.92)
    for wx in range(int(fx) - 11, int(fx) + 7, 6):
        c.rect("lit_night", wx, fy - 15.2, 4.0, 2.6, "#FFE6A0", a=0.90)
    c.ellipse("lit_night", fx + 22, fy - 3, 1.5, 1.5, "#6CF09C", a=0.94)


def _draw_gantry_and_neon_sign(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO LEFT-CENTER: Historic riveted-steel GANTRY TRANSFER BRIDGES (x=84..216)
    for gx in (100.0, 146.0, 198.0):
        # Twin vertical steel gantry legs seated on timber pier pilings
        c.rect("mid_landmark", gx - 4.0, 86, 8.0, gy - 86, "#3C4646")
        c.rect("mid_landmark", gx - 4.0, 86, 2.4, gy - 86, "#627272")
        # Horizontal strut bands
        for sy in (110, 138, 166, 194):
            c.rect("mid_landmark", gx - 4.5, sy, 9.0, 2.4, "#2C3434")
    # Overhead steel gantry cross-beams & X-bracing trusses
    c.rect("mid_landmark", 90, 82, 118, 8.2, "#323C3C")
    c.rect("mid_landmark", 90, 82, 118, 2.2, "#627070")
    c.rect("mid_landmark", 92, 126, 114, 5.2, "#3A4444")
    for x0, x1 in [(100, 146), (146, 198)]:
        c.beam("mid_landmark", x0, 88, x1, 128, 1.8, "#2C3434", a=0.88)
        c.beam("mid_landmark", x1, 88, x0, 128, 1.8, "#4A5656", a=0.84)
        # Hanging lifting cables & industrial counterweight box
        mid = (x0 + x1) * 0.5
        c.rect("mid_landmark", mid - 12, 90, 1.4, 72, "#242A2C")
        c.rect("mid_landmark", mid + 11, 90, 1.4, 72, "#242A2C")
        c.rect("mid_landmark", mid - 15, 162, 30, 8.5, "#6C665E")
    # Subtle warm sunset / Blue Hour rivet uplight on the gantry portals
    for gx in (100, 146, 198):
        c.ellipse("lit_night", gx, 85, 2.4, 2.4, "#FFE6A0", a=0.88)
        c.glow_halo(gx, 85, 12, "#FFD888", "#E88E40", 0.26)

    # HERO RIGHT-CENTER: Retro Crimson Neon Waterfront Sign Scaffold (x=726..842 — mid-century wave + starburst, zero logo!)
    sx0, sx1 = 728.0, 842.0
    smid = (sx0 + sx1) * 0.5
    c.rect("mid_landmark", sx0 + 4, 174, sx1 - sx0 - 8, gy - 174, grad=lin_grad(sx0, 174, sx0, gy, "#5C403A", "#3A2824"))
    for lx in (sx0 + 12, smid, sx1 - 12):
        c.rect("mid_landmark", lx - 3.0, 112, 6.0, 66, "#2F343E")
    for ry in (122, 142, 162):
        c.rect("mid_landmark", sx0 + 6, ry, sx1 - sx0 - 12, 2.4, "#3C424E")
    c.beam("mid_landmark", sx0 + 12, 122, smid, 162, 1.3, "#2A2E38", a=0.80)
    c.beam("mid_landmark", smid, 122, sx0 + 12, 162, 1.3, "#2A2E38", a=0.80)
    c.beam("mid_landmark", smid, 122, sx1 - 12, 162, 1.3, "#2A2E38", a=0.80)
    c.beam("mid_landmark", sx1 - 12, 122, smid, 162, 1.3, "#2A2E38", a=0.80)
    # Sculptural vintage double neon wave ribbon + golden-white diamond starburst finial!
    c.cable_quad("mid_landmark", sx0 + 8, 134, smid - 24, 112, smid, 130, 5.2, "#D63638", steps=14)
    c.cable_quad("mid_landmark", smid, 130, smid + 26, 148, sx1 - 8, 124, 5.2, "#D63638", steps=14)
    c.cable_quad("mid_landmark", sx0 + 10, 144, smid - 24, 126, smid, 142, 2.8, "#F2C8A0", steps=14)
    c.cable_quad("mid_landmark", smid, 142, smid + 26, 158, sx1 - 10, 136, 2.8, "#F2C8A0", steps=14)
    # Mid-century neon 4-point starburst crown above the wave (no bullseye!)
    sy_star = 109.0
    c.poly("mid_landmark", [(smid, sy_star - 13), (smid + 3.6, sy_star - 3.6), (smid + 13, sy_star), (smid + 3.6, sy_star + 3.6), (smid, sy_star + 13), (smid - 3.6, sy_star + 3.6), (smid - 13, sy_star), (smid - 3.6, sy_star - 3.6)], "#E64648")
    c.poly("mid_landmark", [(smid, sy_star - 8), (smid + 2.2, sy_star - 2.2), (smid + 8, sy_star), (smid + 2.2, sy_star + 2.2), (smid, sy_star + 8), (smid - 2.2, sy_star + 2.2), (smid - 8, sy_star), (smid - 2.2, sy_star - 2.2)], "#FFF4DC")
    c.cable_quad("lit_night", sx0 + 8, 134, smid - 24, 112, smid, 130, 4.4, "#FF6E76", steps=14, a=0.92)
    c.cable_quad("lit_night", smid, 130, smid + 26, 148, sx1 - 8, 124, 4.4, "#FF6E76", steps=14, a=0.92)
    c.poly("lit_night", [(smid, sy_star - 12), (smid + 3.2, sy_star - 3.2), (smid + 12, sy_star), (smid + 3.2, sy_star + 3.2), (smid, sy_star + 12), (smid - 3.2, sy_star + 3.2), (smid - 12, sy_star), (smid - 3.2, sy_star - 3.2)], "#FF6C72", a=0.92)
    c.poly("lit_night", [(smid, sy_star - 7), (smid + 1.8, sy_star - 1.8), (smid + 7, sy_star), (smid + 1.8, sy_star + 1.8), (smid, sy_star + 7), (smid - 1.8, sy_star + 1.8), (smid - 7, sy_star), (smid - 1.8, sy_star - 1.8)], "#FFF6E2", a=0.96)
    c.glow_halo(smid, 122, 52, "#FF5864", "#E63042", 0.34)


def _draw_edge_architecture(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Far Left Edge: Sculpted modern LIC glass waterfront tower base (x=4..76)
    c.rect("mid_architecture", 4, 82, 70, gy - 82, grad=lin_grad(4, 82, 74, 82, "#5E7C94", "#3B5268"))
    for fy in range(92, int(gy) - 24, 18):
        for fx in (12, 34, 54):
            c.rect("mid_architecture", fx, fy, 14, 12, "#243444")
            c.rect("lit_night", fx + 1, fy + 1, 12, 10, "#FFE09E" if (fx + fy) % 3 else "#A8DCE8", a=0.72)
        c.rect("mid_architecture", 4, fy + 14, 70, 2.0, "#7C9AB2", a=0.60)
    # Ground-floor lobby colonnade
    c.rect("mid_architecture", 8, 188, 62, gy - 188, "#202A34")
    c.rect("lit_night", 10, 190, 58, gy - 190, "#FFD892", a=0.76)
    for mx in (28, 48):
        c.rect("lit_night", mx, 188, 2.0, gy - 188, "#26323E", a=0.92)

    # Far Right Edge: Converted brick LIC art gallery & craft loft (x=862..956)
    rx, rw = 862.0, 94.0
    c.rect("mid_architecture", rx, 102, rw, gy - 102, grad=lin_grad(rx, 102, rx + rw, 102, "#A84E3C", "#783428"))
    for bi in range(96):
        bx = rx + 3 + ((bi * 31 + (bi // 7) * 13) % int(rw - 9))
        by = 108 + ((bi * 19 + (bi // 6) * 11) % 116)
        c.rect("mid_architecture", bx, by, 4.8, 2.0, "#C46650" if bi % 3 == 0 else "#5E241C", a=0.28)
    c.cornice_dentils("mid_architecture", rx, 96, rw, 7.6, "#3C404C", "#666C7E", "#3E1814")
    # Cedar rooftop water tower w/ horizontal iron hoops peeking atop loft
    c.rect("mid_architecture", rx + 42, 74, 3.0, 24, "#2A2426")
    c.rect("mid_architecture", rx + 62, 74, 3.0, 24, "#2A2426")
    c.rect("mid_architecture", rx + 38, 56, 30, 20, "#9E7652")
    for hy in (60, 66, 72):
        c.rect("mid_architecture", rx + 37.5, hy, 31, 1.3, "#362C28", a=0.80)
    c.poly("mid_architecture", [(rx + 36, 56), (rx + 53, 44), (rx + 70, 56)], "#5C4C44")
    # Industrial steel-mullion loft windows
    for wx in (rx + 12, rx + 52):
        c.rect("mid_architecture", wx, 118, 28, 32, "#242834")
        c.rect("lit_night", wx + 1.5, 119.5, 25, 29, "#FFE096", a=0.78)
        for mx in (wx + 9.5, wx + 18.5):
            c.rect("mid_architecture", mx, 118, 1.2, 32, "#464C5A")
            c.rect("lit_night", mx, 118, 1.2, 32, "#2E323C", a=0.90)
        c.rect("mid_architecture", wx, 134, 28, 1.2, "#464C5A")
        c.rect("lit_night", wx, 134, 28, 1.2, "#2E323C", a=0.90)
    # Warm ground-floor gallery showcasing abstract framed canvases + Edison pendants!
    c.rect("mid_architecture", rx + 8, 178, rw - 16, gy - 178, "#262020")
    c.rect("lit_night", rx + 10, 180, rw - 20, gy - 180, "#FFE0A4", a=0.78)
    for fi, col in enumerate(["#D65848", "#3B7AA0", "#E8B648"]):
        fx = rx + 16 + fi * 22
        c.rect("mid_architecture", fx, 192, 16, 18, "#EFE8DC")
        c.rect("mid_architecture", fx + 2, 194, 12, 14, col)
        c.rect("lit_night", fx, 192, 16, 18, "#F2E8D8", a=0.92)
        c.rect("lit_night", fx + 2, 194, 12, 14, col, a=0.94)
        c.poly("lit_night", [(fx + 6, 182), (fx + 10, 182), (fx + 16, 194), (fx, 194)], "#FFEAA8", a=0.22)
    for lp_x in (rx + 28, rx + 64):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8, "#2A2422")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189, 11, "#FFE498", "#E89646", 0.32)
    c.rect("mid_architecture", rx + 10, 214, rw - 20, gy - 214, "#5E4638")
    c.rect("lit_night", rx + 10, 214, rw - 20, gy - 214, "#463226", a=0.90)
    c.scalloped_awning("mid_architecture", rx + 2, 165, rw - 4, 14, 7, "#2E465E", "#F4ECE0", "#182230")


def _draw_boardwalk_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic Gantry Plaza slatted-cedar timber pier boardwalk (y=232..276) + granite riverwalk (y=276..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 44, grad=lin_grad(0, gy, 0, gy + 44, "#B88C64", "#8E6848"))
    for py in range(int(gy) + 6, int(gy) + 44, 7):
        c.rect("ground_surface", 0, py, PLACE_VB_W, 1.2, "#5E422C", a=0.45)
    c.rect("ground_surface", 0, gy + 44, PLACE_VB_W, 44, grad=lin_grad(0, gy + 44, 0, 320, "#BCB6AC", "#86827C"))
    for jx in range(44, int(PLACE_VB_W), 72):
        c.poly("ground_surface", [(jx, gy + 44), (jx + 3, gy + 44), (jx - 16, 320), (jx - 19, 320)], "#6A6662", a=0.32)
    for i in range(680):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#D4A87E" if fy < gy + 44 and i % 3 else "#F4EEE2" if i % 3 else "#5E5A58"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)

    # Stainless-steel cable riverfront railing spanning the open boardwalk!
    for rx in range(84, 856, 38):
        c.rect("near_street", rx - 1.2, gy - 16, 2.4, 17, "#4A525E")
    for ry in (gy - 16, gy - 12, gy - 8, gy - 4):
        c.rect("near_street", 78, ry, 782, 1.2 if ry < gy - 15 else 0.8, "#B8C2CC" if ry < gy - 15 else "#7A8692")
    # Weathered timber pier mooring bollards
    for bx in (122, 224, 712, 836):
        c.rect("near_street", bx - 4.5, gy - 12, 9.0, 14, "#5E4836", rx=1.2)
        c.rect("near_street", bx - 4.5, gy - 12, 9.0, 3.0, "#8E7056")

    # Iconic Gantry Plaza reclining cedar lounge deck chairs facing the Manhattan skyline!
    for cx_l in (312, 356, 566, 610):
        c.ellipse("ground_surface", cx_l, gy + 24, 16, 2.8, "#4A3628", a=0.28)
        c.poly("ground_surface", [(cx_l - 12, gy + 18), (cx_l + 6, gy + 18), (cx_l + 14, gy + 6), (cx_l + 10, gy + 5)], "#9E6E44")
        c.rect("ground_surface", cx_l - 14, gy + 16, 22, 2.8, "#C29264")
        c.rect("ground_surface", cx_l - 10, gy + 18, 2.2, 6.2, "#4E3626")
        c.rect("ground_surface", cx_l + 6, gy + 18, 2.2, 6.2, "#4E3626")

    # Spoked mustard commuter bike + modern angular black LIC park lamps!
    cx, cy = 414.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#B88C64")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#766454", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#D4A236")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#D4A236")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#D4A236")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#C49A5C", rx=1.2)

    for lx in (254, 488, 682):
        c.rect("near_street", lx - 1.8, 166, 3.6, gy - 164, "#242A34")
        c.rect("near_street", lx - 1.8, 164, 14, 2.8, "#242A34")
        c.rect("near_street", lx + 6, 166.5, 6.2, 2.2, "#FFF4CE")
        c.ellipse("lit_night", lx + 9, 168, 4.4, 2.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx + 9, 168, 15, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx + 2, 168), (lx + 16, 168), (lx + 42, gy + 26), (lx - 26, gy + 26)], "#FFD888", a=0.14)

    # Framing shoreline coastal-grass tufts & twin sculpted autumn trees clear of cranes/neon!
    for gx_s in range(24, 944, 42):
        c.ellipse("near_street", gx_s, 315, 6.2, 3.2, "#466444", a=0.66)
        c.ellipse("near_street", gx_s + 2.0, 313, 3.4, 2.0, "#729458", a=0.58)
    c.botanical_tree(242, gy + 2, 98, 22, 18, "#4A4E34", "#86843C", "#C69E46", "#E4C058", "#44342E", "#6E584A", seed=19, bounce_glow=True)
    c.botanical_tree(706, gy + 2, 98, 20, 17, "#54362C", "#A04E38", "#D67A44", "#F0AA56", "#44342E", "#6E5448", seed=41, bounce_glow=True)
    for li in range(88):
        ang = li * 2.39996
        base = 242 if li < 44 else 696
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.8),
            gy + 16 + math.sin(ang) * 10.0,
            2.2,
            1.3,
            "#C84E38" if li % 3 == 0 else "#E0963C" if li % 3 == 1 else "#E6B852",
            a=0.82,
        )


def build_lic() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/queens/lic",
        "Long Island City",
        "Gantry Plaza · Chrysler & UN Skyline · Queensboro Bridge · East River",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_midtown_skyline(c)
    _draw_east_river_and_ferry(c)
    _draw_gantry_and_neon_sign(c)
    _draw_edge_architecture(c)
    _draw_boardwalk_and_props(c)
    return c.to_scene_dict()
