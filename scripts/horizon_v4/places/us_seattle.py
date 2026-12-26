"""#065 Seattle, Washington, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Emerald City Waterfront & Space Needle plate (shard-02!):
  - Luminous Puget Sound misty rose-amber-slate sunset w/ gradient sun shafts,
    cirrus wisps, layered cumulus banks, crescent moon, gulls & Blue Hour stars
  - Far Horizon: Towering broad snow-capped volcanic dome of MOUNT RAINIER (cx=572,
    lenticular summit cap, basalt rock ribs & rose-gold alpenglow!) + Downtown
    Seattle skyline (dark stepped Columbia Center & cream-pyramid Smith Tower!)
  - HERO Left-Center: Iconic SPACE NEEDLE (sweeping hourglass white tripod legs,
    elevator core, cantilevered saucer observation deck, tapered spire & beacon!)
  - HERO Right-Center: Open-rim SEATTLE GREAT WHEEL Ferris wheel on Pier 57 (36-seg
    open beam rim, radiating spokes, glowing colorful glass gondolas & A-frame legs!)
  - Mid Water: Wide shimmering Elliott Bay (180 wave glints!) w/ iconic green-and-
    white WASHINGTON STATE FERRY plowing across Puget Sound w/ foaming wake!
  - Left Foreground: Brick PIKE PLACE MARKET corner (clock disc, green steel awning,
    fresh cut-flower bouquets, produce crates & hanging Edison pendants — zero text!)
  - Right Edge: Historic timber waterfront pier shed w/ warm seafood/espresso glow
  - Cedar boardwalk pier + granite esplanade (620+ flecks!), cable railing, coiled
    rope bollards, park benches, spoked emerald bike, Douglas firs & globe lamps!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_rainier_and_skyline(c: PlaceSceneCanvas) -> None:
    wl = 168.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#263C6B", "#FFCEAA", 0.0, 0.90))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 112, grad=lin_grad(0, 56, 0, wl, "#D87C78", "#FFDFAC", 0.0, 0.34))
    c.ellipse("sky_haze", 456, 128, 174, 120, grad=rad_grad(456, 128, 174, "#FFF6D8", "#EC8A6A", 0.52, 0.0))
    for sx, sw, tilt, a0 in [(356, 52, -26, 0.08), (456, 92, 0, 0.10), (558, 50, 26, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE6BA", "#FFE6BA", a0, 0.0),
        )
    c.cirrus_streak(194, 22, 200, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(730, 20, 204, 3.4, "#F6C8D4", 0.28)
    c.cumulus_bank(298, 42, 162, 15, "#6A6898", "#D08A96", "#FFE0B8", a=0.38, seed=13)
    c.cumulus_bank(748, 38, 168, 15, "#626092", "#C68292", "#FCD6B4", a=0.32, seed=31)
    mx, my = 886.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(178, 48, 0.72), (204, 40, 0.58), (508, 46, 0.68), (534, 56, 0.52)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 217 + (i % 5) * 53 + 17) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 50)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # Towering massive snow-capped volcanic dome of MOUNT RAINIER (cx=568, peak y=42)!
    rx = 568.0
    c.poly("far_horizon", [(rx - 196, wl), (rx - 104, 108), (rx - 44, 58), (rx - 18, 44), (rx + 18, 42), (rx + 46, 56), (rx + 108, 106), (rx + 196, wl)], "#5A6286")
    c.poly("far_horizon", [(rx - 118, 118), (rx - 44, 58), (rx - 18, 44), (rx + 8, 42), (rx - 4, 88), (rx - 44, 106)], "#F8EBE4")
    c.poly("far_horizon", [(rx - 4, 88), (rx + 8, 42), (rx + 18, 42), (rx + 46, 56), (rx + 96, 106), (rx + 46, 108), (rx + 12, 92)], "#BCC2DC")
    c.poly("far_horizon", [(rx - 26, 70), (rx - 14, 54), (rx - 4, 88), (rx - 22, 96)], "#7A7A9A", a=0.72)
    c.poly("far_horizon", [(rx + 16, 68), (rx + 32, 60), (rx + 46, 92), (rx + 26, 86)], "#686C8E", a=0.74)
    # Soft feathery lenticular cloud wisps drifting gently off Rainier's crown (no UFO halo!)
    c.cirrus_streak(rx + 6, 33, 86, 4.2, "#F8ECE6", 0.30)
    c.cirrus_streak(rx + 18, 29, 58, 2.8, "#FFE6D8", 0.22)
    c.path("far_horizon", f"M180,{wl}Q360,148,540,158Q710,144,860,{wl}Z", "#385252", a=0.88)

    # Downtown Seattle skyline (Columbia Center black stepped tower + Smith Tower cream pyramid!)
    for tx, ty, tw, col in [
        (288, 126, 22, "#5E6488"), (314, 108, 26, "#545A80"), (344, 120, 22, "#62688C"),
        (408, 114, 24, "#5A6086"), (436, 122, 24, "#64688E"), (466, 106, 26, "#585E84"),
    ]:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.90)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, wl - ty, "#363858", a=0.45)
        for wy in range(ty + 6, int(wl) - 8, 6):
            for wx in range(tx + 3, tx + tw - 4, 5):
                if (wx * 7 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.0, 2.2, "#FFE6A6" if (wx + wy) % 3 else "#F8CAA0", a=0.68)
    # Columbia Center (sleek dark curved stepped skyscraper, cx=386)
    c.rect("far_horizon", 370, 86, 32, wl - 86, "#3C465C")
    c.rect("far_horizon", 374, 70, 24, 18, "#4A5670")
    c.rect("far_horizon", 378, 56, 16, 16, "#566482")
    for wy in range(62, int(wl) - 8, 7):
        c.rect("lit_night", 380, wy, 12, 2.0, "#FFE4A2", a=0.68)
    # Smith Tower (historic cream-white pyramid crown, cx=450)
    c.rect("far_horizon", 442, 102, 16, wl - 102, "#E4DCD0")
    c.poly("far_horizon", [(442, 102), (450, 84), (458, 102)], "#F4EEE2")
    c.ellipse("lit_night", 450, 86, 2.6, 2.6, "#FFE69C", a=0.92)


def _draw_elliott_bay_and_ferry(c: PlaceSceneCanvas) -> None:
    wl, gy = 168.0, c.ground_y
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#22587A", "#12324A"))
    for i in range(14):
        c.wave_glint("mid_water", 456 + ((i * 9) % 17) - 8, wl + 6 + i * 3.8, 142 - i * 6.0, 1.8, "#FFE2B4", 0.48 - i * 0.030)
    for i in range(180):
        c.wave_glint("mid_water", 18 + ((i * 89) % 920), wl + 5 + ((i * 19) % 52), 8 + (i % 4) * 5, 1.0, "#9ED2E6", 0.22 + (i % 3) * 0.06)
    for rx in (224, 386, 548, 728):
        c.wave_glint("lit_night", rx, wl + 20, 26, 2.0, "#FFE09E", 0.34)
    # Soft pastel reflections from Great Wheel gondolas & Smith Tower in Elliott Bay
    for gx_r, col_r in [(706, "#FF8A90"), (726, "#FFE69C"), (746, "#6ED8CC"), (450, "#F2EAE0")]:
        for ri in range(4):
            c.wave_glint("mid_water", gx_r, wl + 10 + ri * 7.0, 18 - ri * 2.2, 1.8, col_r, 0.24 - ri * 0.04)

    # Iconic evergreen-green & white WASHINGTON STATE FERRY gliding across Puget Sound!
    fx, fy = 548.0, wl + 36.0
    c.wave_glint("mid_water", fx - 64, fy + 8.0, 56, 2.6, "#ECF8FC", 0.54)
    c.wave_glint("mid_water", fx + 20, fy + 9.0, 82, 2.4, "#FFE2B4", 0.40)
    c.poly("mid_water", [(fx - 54, fy - 4), (fx + 54, fy - 4), (fx + 60, fy + 4), (fx + 48, fy + 8), (fx - 48, fy + 8), (fx - 60, fy + 4)], "#2A343E")
    c.rect("mid_water", fx - 50, fy + 1.4, 100, 3.8, "#28744A")  # signature WSF green hull band!
    c.rect("mid_water", fx - 48, fy - 13.5, 96, 9.6, "#F6F2EA", rx=1.0)
    c.rect("mid_water", fx - 48, fy - 5.2, 96, 2.0, "#28744A")
    c.rect("mid_water", fx - 40, fy - 22.8, 80, 9.0, "#F6F2EA", rx=1.0)
    c.rect("mid_water", fx - 24, fy - 29.8, 48, 7.2, "#F6F2EA", rx=1.2)
    c.rect("mid_water", fx - 12, fy - 36.8, 12, 7.4, "#28744A")
    c.rect("mid_water", fx - 12, fy - 35.0, 12, 2.2, "#F6F2EA")
    for y_w, x0, x1 in [(fy - 11.4, -42, 40), (fy - 20.6, -34, 32)]:
        for wx in range(x0, x1, 8):
            c.rect("mid_water", fx + wx, y_w, 5.2, 4.0, "#24303C")
            c.rect("lit_night", fx + wx, y_w, 5.2, 4.0, "#FFE69C", a=0.92)
    for wx in (-16, -6, 4, 14):
        c.rect("lit_night", fx + wx, fy - 27.6, 5.6, 3.4, "#FFF0B8", a=0.96)
    c.ellipse("lit_night", fx + 46, fy - 14, 1.8, 1.8, "#6AF09A", a=0.95)
    c.ellipse("lit_night", fx - 46, fy - 14, 1.8, 1.8, "#FF6468", a=0.95)


def _draw_space_needle_and_great_wheel(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO LEFT-CENTER: Iconic futuristic SPACE NEEDLE (cx=224)!
    nx = 224.0
    # Sweeping hourglass 3-legged tripod steel structure (open cable_quad legs!)
    c.cable_quad("mid_landmark", nx - 26, gy, nx - 6, 134, nx - 16, 76, 4.2, "#F4EFE6", steps=18)
    c.cable_quad("mid_landmark", nx + 26, gy, nx + 6, 134, nx + 16, 76, 4.2, "#CCD2DA", steps=18)
    c.rect("mid_landmark", nx - 3.6, 76, 7.2, gy - 76, "#D8DEE6")
    c.rect("mid_landmark", nx - 1.2, 76, 2.4, gy - 76, "#6E7886", a=0.55)
    # Cross-braced core rings & diagonal tripod struts
    for ry in (104, 132, 160, 188):
        c.rect("mid_landmark", nx - 10, ry, 20, 2.2, "#F0EAE0")
        c.beam("mid_landmark", nx - 9, ry, nx + 9, ry + 26, 1.0, "#BAC4D0", a=0.72)
        c.beam("mid_landmark", nx + 9, ry, nx - 9, ry + 26, 1.0, "#BAC4D0", a=0.72)
    # Wide cantilevered saucer observation deck & angled glowing glass ring!
    c.ellipse("mid_landmark", nx, 75, 29, 6.2, "#DCE2EA")
    c.ellipse("mid_landmark", nx, 71, 34, 6.0, "#F6F2EA")
    c.rect("mid_landmark", nx - 28, 66, 56, 4.2, "#54829A")
    c.rect("lit_night", nx - 26, 66.8, 52, 2.8, "#FFE6A2", a=0.94)
    c.ellipse("mid_landmark", nx, 66, 30, 5.2, "#F2EAE0")
    c.ellipse("mid_landmark", nx, 62, 18, 4.8, "#E86E3C")  # classic Galaxy Gold/orange cap accent!
    c.poly("mid_landmark", [(nx - 3.2, 62), (nx + 3.2, 62), (nx + 1.0, 24), (nx - 1.0, 24)], "#F4EFE6")
    c.ellipse("lit_night", nx, 23, 2.2, 2.2, "#FF6468", a=0.96)
    c.glow_halo(nx, 68, 36, "#FFE8A8", "#80D2DC", 0.30)

    # HERO RIGHT-CENTER: Open-rim SEATTLE GREAT WHEEL Ferris wheel on Pier 57 (cx=726, cy=136, r=48)!
    wx, wy, wr = 726.0, 134.0, 48.0
    # A-frame steel support legs seated on pier!
    c.beam("mid_landmark", wx - 28, gy, wx, wy, 4.2, "#C8D0D8")
    c.beam("mid_landmark", wx + 28, gy, wx, wy, 4.2, "#8C98A6")
    c.beam("mid_landmark", wx - 22, 198, wx + 22, 198, 2.6, "#9AA6B4")
    # 16 crisp radiating spokes + 36-segment open outer rim (zero filled blob!)
    for i in range(16):
        ang = (i / 16.0) * math.tau
        gx = wx + math.cos(ang) * wr
        gy_w = wy + math.sin(ang) * wr
        c.beam("mid_landmark", wx, wy, gx, gy_w, 1.0, "#DDE4EC", a=0.80)
        # Glass passenger gondola hanging vertically at spoke tip
        c.rect("mid_landmark", gx - 3.2, gy_w - 1.0, 6.4, 5.4, "#F6F2EA", rx=1.2)
        gcol = "#FF7E84" if i % 3 == 0 else "#6AD8CA" if i % 3 == 1 else "#FFE28E"
        c.rect("lit_night", gx - 2.4, gy_w, 4.8, 3.6, gcol, a=0.94)
    seg_n = 36
    for i in range(seg_n):
        a0 = (i / seg_n) * math.tau
        a1 = ((i + 1) / seg_n) * math.tau
        c.beam("mid_landmark", wx + math.cos(a0) * wr, wy + math.sin(a0) * wr, wx + math.cos(a1) * wr, wy + math.sin(a1) * wr, 2.8, "#F4F6FA", a=0.94)
        c.beam("mid_landmark", wx + math.cos(a0) * (wr - 5), wy + math.sin(a0) * (wr - 5), wx + math.cos(a1) * (wr - 5), wy + math.sin(a1) * (wr - 5), 1.4, "#9BA8B8", a=0.78)
    c.ellipse("mid_landmark", wx, wy, 5.8, 5.8, "#F6F2EA")
    c.glow_halo(wx, wy, 56, "#FFE6A8", "#74D4DA", 0.24)


def _draw_pike_place_and_pier_shed(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left Foreground: Iconic Brick PIKE PLACE MARKET Corner (x=8..166 — clean graphic icons, zero text!)
    px, pw = 8.0, 158.0
    c.rect("mid_architecture", px, 114, pw, gy - 114, grad=lin_grad(px, 114, px + pw, 114, "#B85240", "#863428"))
    for bi in range(110):
        bx = px + 4 + ((bi * 37 + (bi // 7) * 13) % int(pw - 10))
        by = 122 + ((bi * 19 + (bi // 9) * 11) % 102)
        c.rect("mid_architecture", bx, by, 4.8, 2.0, "#CE6E56" if bi % 3 == 0 else "#62221A", a=0.28)
    c.cornice_dentils("mid_architecture", px, 108, pw, 7.6, "#2E5E4A", "#4A886E", "#1A382C")
    # Rooftop iconic crimson glowing clock disc framing the market roofline!
    c.rect("mid_architecture", px + 56, 86, 48, 22, "#B8342A", rx=2.0)
    c.ellipse("mid_architecture", px + 80, 97, 8.8, 8.8, "#F8F2E6")
    c.ellipse("lit_night", px + 80, 97, 9.2, 9.2, "#FFEAA0", a=0.92)
    c.beam("mid_architecture", px + 80, 97, px + 80, 91.2, 1.3, "#2A2224")
    c.beam("mid_architecture", px + 80, 97, px + 84.5, 99.0, 1.2, "#2A2224")
    c.beam("lit_night", px + 80, 97, px + 80, 91.2, 1.3, "#2A2224")
    c.beam("lit_night", px + 80, 97, px + 84.5, 99.0, 1.2, "#2A2224")
    c.glow_halo(px + 80, 97, 20, "#FF7A68", "#E64030", 0.34)
    # Upper arched market loft windows
    for wx in (px + 18, px + 68, px + 118):
        c.arch_win("mid_architecture", wx, 126, 22, 28, "#2A2E3A")
        c.arch_win("lit_night", wx + 1.5, 127.5, 19, 25, "#FFDE92", a=0.80)
        c.rect("lit_night", wx + 10.2, 127.5, 1.4, 25, "#34282E", a=0.90)
    # Ground-floor market arcade w/ cut-flower buckets & produce crates crisp below clipped night glow!
    c.rect("mid_architecture", px + 8, 178, pw - 16, gy - 178, "#241E1C")
    c.rect("lit_night", px + 10, 180, pw - 20, 22, "#FFD47E", a=0.78)
    for lp_x in (px + 38, px + 80, px + 122):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.0, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.0, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189, 11, "#FFE498", "#E89646", 0.32)
    # Fresh Pike Place cut-flower buckets (sunflowers, tulips, dahlias!) & wooden crates
    for ci, cols in enumerate([("#E8BA38", "#F494A6"), ("#D64454", "#8E64AC"), ("#E87E2E", "#5E9646"), ("#F4A842", "#D64E7C")]):
        cx_c = px + 16 + ci * 33
        c.rect("ground_surface", cx_c, 210, 24, 22, "#7C5234", rx=1.0)
        c.rect("ground_surface", cx_c, 216, 24, 1.2, "#4C2E1A", a=0.65)
        for fi in range(4):
            c.ellipse("ground_surface", cx_c + 5 + fi * 4.6, 209.0, 3.2, 2.8, cols[fi % 2])
    c.scalloped_awning("mid_architecture", px + 2, 165, pw - 4, 15, 11, "#2E5E4A", "#F6F0E4", "#182820")

    # Right Edge: Historic Timber SEATTLE WATERFRONT PIER SHED (x=822..954)
    rx, rw = 822.0, 132.0
    c.rect("mid_architecture", rx, 126, rw, gy - 126, grad=lin_grad(rx, 126, rx + rw, 126, "#7A5238", "#563826"))
    for fi in range(64):
        fx = rx + 5 + ((fi * 31 + (fi // 7) * 13) % int(rw - 10))
        fy = 132 + ((fi * 19 + (fi // 6) * 11) % 44)
        c.rect("mid_architecture", fx, fy, 4.4, 1.4, "#9A6C4A" if fi % 2 else "#422A1A", a=0.28)
    for py_s in range(132, 224, 6):
        c.rect("mid_architecture", rx, py_s, rw, 1.0, "#3E2618", a=0.38)
    c.poly("mid_architecture", [(rx - 6, 126), (rx + rw * 0.5, 94), (rx + rw + 6, 126)], "#3A3432")
    for wx in (rx + 18, rx + 72):
        c.rect("mid_architecture", wx, 140, 32, 28, "#262834")
        c.rect("lit_night", wx + 1.5, 141.5, 29, 25, "#FFDE90", a=0.82)
        c.rect("lit_night", wx + 15.2, 140, 1.6, 28, "#342828", a=0.90)
    c.rect("mid_architecture", rx + 12, 180, rw - 24, gy - 180, "#241E1C")
    c.rect("lit_night", rx + 14, 182, rw - 48, gy - 204, "#FFD47E", a=0.78)
    # Interior counter espresso machine, cups, vertical mullion & pier-shed door!
    c.rect("mid_architecture", rx + 22, 198, 22, 13, "#B86E3E", rx=1.2)
    c.rect("lit_night", rx + 22, 198, 22, 13, "#9A562E", a=0.88)
    c.rect("mid_architecture", rx + 26, 193, 14, 5, "#EAE4DC")
    for ci_s in range(3):
        c.rect("mid_architecture", rx + 54 + ci_s * 8, 204, 5.2, 6.2, "#F6F0E4", rx=0.8)
        c.rect("lit_night", rx + 54 + ci_s * 8, 204, 5.2, 6.2, "#F6F0E4", a=0.88)
    c.rect("mid_architecture", rx + 14, 211, rw - 48, gy - 211, "#5C3A26")
    c.rect("lit_night", rx + 14, 211, rw - 48, gy - 211, "#44281C", a=0.90)
    c.rect("mid_architecture", rx + 50, 182, 2.0, 29, "#42342C")
    c.rect("lit_night", rx + 50, 182, 2.0, 29, "#2E241E", a=0.90)
    c.rect("mid_architecture", rx + 96, 182, 24, gy - 182, "#2E5E4A")
    c.rect("lit_night", rx + 100, 188, 16, 22, "#FFE296", a=0.90)
    c.rect("lit_night", rx + 107.2, 182, 1.6, 48, "#1A382C", a=0.92)
    for lp_x in (rx + 36, rx + 72):
        c.rect("mid_architecture", lp_x - 0.6, 182, 1.2, 7.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 182, 1.2, 7.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 190, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 190, 11, "#FFE498", "#E89646", 0.32)


def _draw_boardwalk_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Slatted cedar waterfront pier (y=232..268) + hand-laid granite esplanade (y=268..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 36, grad=lin_grad(0, gy, 0, gy + 36, "#B68E68", "#886648"))
    for py in range(int(gy) + 6, int(gy) + 36, 6):
        c.rect("ground_surface", 0, py, PLACE_VB_W, 1.2, "#5A402A", a=0.45)
    c.rect("ground_surface", 0, gy + 36, PLACE_VB_W, 52, grad=lin_grad(0, gy + 36, 0, 320, "#BCB8B0", "#82827E"))
    for jx in range(44, int(PLACE_VB_W), 72):
        c.poly("ground_surface", [(jx, gy + 36), (jx + 3, gy + 36), (jx - 16, 320), (jx - 19, 320)], "#686662", a=0.32)
    for i in range(740):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#D4A87E" if fy < gy + 36 and i % 3 else "#F4EEE2" if i % 3 else "#5E5A58"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)

    # Cable waterfront railing & timber mooring bollards w/ coiled rope
    for rx in range(174, 818, 28):
        c.rect("near_street", rx - 1.0, gy - 16, 2.0, 17, "#2E3642")
    c.rect("near_street", 168, gy - 17, 654, 2.2, "#2E3642")
    c.rect("near_street", 168, gy - 9, 654, 1.0, "#7C8896")
    for bx in (264, 594):
        c.rect("near_street", bx - 4.5, gy - 12, 9.0, 14, "#4C3A2E", rx=1.2)
        for ry in (gy - 8.5, gy - 6.0, gy - 3.5):
            c.rect("near_street", bx - 5.2, ry, 10.4, 1.6, "#C8AA7A")

    # Green park benches + spoked emerald commuter bike + waterfront globe lamps!
    for bx in (312, 622):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#54524C", a=0.28)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#2F5842")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#3E6E52")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#2A4C38")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#262832")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#262832")
    cx, cy = 418.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#B68E68")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#746252", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#2E8A6E")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#2E8A6E")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#2E8A6E")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#C49A5C", rx=1.2)

    for lx in (294, 488, 668):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#243A32")
        c.rect("near_street", lx - 5.2, 160, 10.4, 2.2, "#243A32")
        c.ellipse("near_street", lx, 155, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)

    # Framing Pacific Northwest Douglas firs flanking outer bay edges!
    for tx, h, w in [(176, 118, 20), (804, 116, 20)]:
        c.rect("near_street", tx - 2.6, gy - 22, 5.2, 24, "#4A342A")
        for ti in range(4):
            ty_b = gy - 18 - ti * 20
            tw_b = w - ti * 3.6
            c.poly("near_street", [(tx - tw_b, ty_b), (tx, ty_b - 32), (tx + tw_b, ty_b)], "#2A4A3A" if ti % 2 else "#385E46")


def build_seattle() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/seattle",
        "Seattle",
        "Space Needle · Mount Rainier · Great Wheel · Pike Place Market",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_rainier_and_skyline(c)
    _draw_elliott_bay_and_ferry(c)
    _draw_space_needle_and_great_wheel(c)
    _draw_pike_place_and_pier_shed(c)
    _draw_boardwalk_and_props(c)
    return c.to_scene_dict()
