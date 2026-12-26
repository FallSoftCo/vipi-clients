"""#043 New York City, New York, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Brooklyn Bridge & Lower Manhattan plate:
  - Dramatic golden-copper-violet NYC dusk w/ glowing harbor sun shafts,
    layered cumulus, crescent moon, well-dispersed Blue Hour stars & gulls
  - Distant misty Statue of Liberty silhouette on far left harbor holding a
    glowing golden torch + iconic orange NYC/Staten Island Ferry on East River
  - Unmistakable Lower Manhattan skyline reflected in shimmering East River:
    - One World Trade Center (tapered faceted glass + gleaming spire beacon!)
    - Woolworth Building neo-Gothic stepped white crown + 40 Wall copper spire
    - 18+ varied sunlit/shaded FiDi towers w/ crisp lit office windows
  - Hero BROOKLYN BRIDGE (twin neo-Gothic granite masonry towers w/ pointed
    twin arches, stepped cornices, sweeping catenary suspension cables, fine
    diagonal radiating stay-cables & sparkling Blue Hour amber cable lights!)
  - Brooklyn Bridge Park / DUMBO granite waterfront promenade w/ wrought-iron
    railing, 520 mica/granite flecks, NYC wood-and-iron park benches, vintage
    twin-globe park lamps, classic pretzel cart, autumn plane trees & bikes!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_river(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#5E5486", "#FFD6A6", 0.0, 0.86))
    c.rect("sky_haze", 0, 66, PLACE_VB_W, 94, grad=lin_grad(0, 66, 0, 160, "#E2846E", "#FFD09C", 0.0, 0.34))
    c.ellipse("sky_haze", 184, 148, 96, 96, grad=rad_grad(184, 148, 96, "#FFF4CE", "#F28B5E", 0.62, 0.0))
    for sx, sw, tilt, a0 in [(120, 42, -24, 0.14), (184, 68, 16, 0.16), (318, 52, 42, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(224, 24, 220, 3.6, "#FFE6CC", 0.30)
    c.cirrus_streak(642, 22, 224, 3.6, "#F8C8D4", 0.28)
    c.cumulus_bank(392, 46, 188, 18, "#7C6E9C", "#D48894", "#FDE0B6", a=0.38, seed=4)
    c.cumulus_bank(806, 44, 178, 17, "#726492", "#C67E8E", "#FCD6B2", a=0.32, seed=10)
    mx, my = 876.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(238, 48, 0.80), (260, 40, 0.62), (558, 44, 0.72)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#423448", a=0.66)
    for i in range(28):
        sx = 34 + ((i * 223 + (i % 5) * 67 + 19) % 892)
        sy = 8 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 58)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.76 if i % 2 else 0.46)

    # Shimmering indigo-teal East River
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#245478", "#183856"))
    for i in range(12):
        c.wave_glint("mid_water", 184 + ((i * 9) % 15) - 7, wl + 3 + i * 4.4, 78 - i * 4.0, 1.8, "#FFE0B0", 0.50 - i * 0.036)
    for i in range(60):
        c.wave_glint("mid_water", 14 + ((i * 89) % 928), wl + 6 + ((i * 19) % 48), 10 + (i % 4) * 5, 1.1, "#A8D6E6", 0.24 + (i % 3) * 0.07)
    # Iconic bright-orange NYC / Staten Island Ferry gliding cleanly in open river gap!
    fx, fy = 186.0, 186.0
    c.poly("mid_water", [(fx, fy), (fx + 62, fy), (fx + 56, fy + 6), (fx + 6, fy + 6)], "#E66E34")
    c.rect("mid_water", fx + 8, fy - 7, 46, 7.2, "#F27E42", rx=1.2)
    c.rect("mid_water", fx + 16, fy - 12, 30, 5.2, "#FFF2E2", rx=1.0)
    c.rect("mid_water", fx + 27, fy - 17, 6.0, 5.0, "#3A3A48")
    for wx in range(int(fx) + 12, int(fx) + 50, 7):
        c.rect("lit_night", wx, fy - 5, 4.0, 2.8, "#FFE89A", a=0.90)
    c.wave_glint("mid_water", fx + 31, fy + 8, 56, 1.8, "#E8F4FA", 0.44)
    c.wave_glint("lit_night", fx + 31, fy + 14, 48, 2.2, "#FFA05C", 0.42)


def _draw_manhattan_skyline(c: PlaceSceneCanvas) -> None:
    wl = 166.0
    # Distant Statue of Liberty perched cleanly in open sunlit harbor gap (clear of plane tree!)
    lx = 136.0
    c.rect("far_horizon", lx - 14, wl - 4, 28, 4, "#5C586E", a=0.80)
    c.rect("far_horizon", lx - 6, wl - 22, 12, 18, "#6E6E80", a=0.84)
    c.poly("far_horizon", [(lx - 4, wl - 22), (lx - 3, wl - 38), (lx + 3, wl - 38), (lx + 4, wl - 22)], "#5C7E7C", a=0.90)
    c.beam("far_horizon", lx + 1.5, wl - 34, lx + 7, wl - 44, 1.8, "#5C7E7C")
    c.ellipse("lit_night", lx + 7.5, wl - 45.5, 1.8, 2.4, "#FFE898", a=0.94)
    c.glow_halo(lx + 7.5, wl - 45.5, 12, "#FFE498", "#F2A058", 0.30)

    # Background Lower Manhattan / Financial District towers
    back = [
        (164, 112, 24, "#8880A4"), (192, 92, 26, "#7A7EA2"), (224, 104, 22, "#9282A4"),
        (250, 86, 28, "#7682A6"), (358, 96, 24, "#8C84A6"), (388, 78, 28, "#7884A6"),
        (422, 98, 26, "#8A82A4"), (454, 82, 28, "#7A82A4"), (488, 68, 30, "#8684A6"),
        (524, 92, 26, "#7680A2"), (556, 76, 30, "#8882A4"), (594, 98, 26, "#7A80A0"),
        (712, 94, 26, "#8A82A4"), (744, 108, 24, "#7C7E9E"), (774, 88, 28, "#8882A6"),
        (810, 104, 24, "#787CA0"), (842, 116, 26, "#8E80A2"),
    ]
    for tx, ty, tw, col in back:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.84)
        c.rect("far_horizon", tx + tw * 0.70, ty, tw * 0.30, wl - ty, "#4E5072", a=0.46)
        for wy in range(ty + 6, int(wl) - 6, 7):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx * 7 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.8, 3.0, "#FFE6A6" if (wx + wy) % 3 else "#F8CFA0", a=0.72)

    # HERO 1: One World Trade Center (faceted triangular glass spire, x=242..282)
    wx, ww = 240.0, 38.0
    c.poly("far_horizon", [(wx, wl), (wx + 5, 58), (wx + ww - 5, 58), (wx + ww, wl)], grad=lin_grad(wx, 58, wx + ww, wl, "#C8E0F0", "#5A80A4"))
    c.poly("far_horizon", [(wx + 5, 58), (wx + ww * 0.5, wl), (wx, wl)], "#94B8D8", a=0.68)
    c.poly("far_horizon", [(wx + ww - 5, 58), (wx + ww * 0.5, wl), (wx + ww, wl)], "#3A5A80", a=0.68)
    c.rect("far_horizon", wx + 10, 52, 18, 6, "#DCE8F4")
    c.rect("far_horizon", wx + 17.8, 22, 2.4, 30, "#E4EEF8")
    c.ellipse("lit_night", wx + 19, 22, 2.0, 2.0, "#FF5266", a=0.95)
    for wy in range(66, int(wl) - 8, 8):
        c.rect("lit_night", wx + 10, wy, 18, 1.8, "#C6F0FA", a=0.52)

    # HERO 2: Woolworth Building (white neo-Gothic stepped crown, x=418..446)
    cx, cw = 418.0, 28.0
    c.rect("far_horizon", cx, 88, cw, wl - 88, "#EDE6DC")
    c.rect("far_horizon", cx + 4, 68, cw - 8, 20, "#F6F0E6")
    c.poly("far_horizon", [(cx + 6, 68), (cx + 14, 48), (cx + 22, 68)], "#5E8E88")
    c.rect("lit_night", cx + 8, 72, 12, 12, "#FFE6A0", a=0.66)

    # HERO 3: 40 Wall Street (copper-verdigris pyramidal spire, x=520..548)
    c.rect("far_horizon", 522, 82, 26, wl - 82, "#D8CEBE")
    c.poly("far_horizon", [(525, 82), (535, 52), (545, 82)], "#4A8A80")
    c.rect("far_horizon", 534.2, 42, 1.6, 10, "#4A8A80")
    # Warm skyline reflection glints dancing on East River BELOW bridge deck at Blue Hour
    for rx in (259, 432, 498, 535, 570, 726, 788):
        c.wave_glint("lit_night", rx, 194, 24, 2.0, "#FFE0A4", 0.38)
        c.wave_glint("lit_night", rx + 3, 204, 18, 1.6, "#F8B888", 0.28)


def _draw_brooklyn_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Continuous suspended bridge steel truss roadway deck spanning full width!
    dy = 178.0
    c.rect("mid_landmark", 0, dy, PLACE_VB_W, 9.0, grad=lin_grad(0, dy, 0, dy + 9, "#6E666C", "#3E3840"))
    c.rect("mid_landmark", 0, dy - 2, PLACE_VB_W, 2.2, "#A69B94")
    for tx in range(0, int(PLACE_VB_W), 16):
        c.rect("mid_landmark", tx, dy + 2, 2.0, 5.5, "#8E8482", a=0.58)
    # Subtle glowing moving car headlights/taillights crossing bridge deck at Blue Hour
    for hx, col in [(164, "#FFF4CE"), (396, "#FF6E62"), (472, "#FFF4CE"), (584, "#FF6E62"), (778, "#FFF4CE")]:
        c.ellipse("lit_night", hx, dy - 3.0, 2.8, 1.6, col, a=0.92)

    # Twin Monumental Neo-Gothic Granite Masonry Towers (x=294..352, x=646..704)
    towers = [294.0, 646.0]
    for tx in towers:
        tw = 58.0
        # Stone river pier plinth
        c.rect("mid_landmark", tx - 6, gy - 32, tw + 12, 34, "#8E8680")
        c.rect("mid_landmark", tx - 6, gy - 34, tw + 12, 3.0, "#B8AEA6")
        # Stepped neo-Gothic limestone-granite body
        c.rect("mid_landmark", tx, 56, tw, gy - 88, grad=lin_grad(tx, 56, tx + tw, 56, "#E2D6C6", "#9E948C"))
        c.rect("mid_landmark", tx + tw - 12, 56, 12, gy - 88, "#766E68", a=0.46)
        # 64 weathered granite ashlar block flecks per tower
        for si in range(64):
            sx = tx + 3 + ((si * 23) % 50)
            sy = 62 + ((si * 17) % 128)
            c.rect("mid_landmark", sx, sy, 6.2, 2.8, "#F2E8D8" if si % 2 else "#7A7068", a=0.34)
        # Twin unmistakable tall pointed Gothic lancet arches cut through tower!
        for ax in (tx + 9, tx + 32):
            c.path("mid_landmark", f"M{ax - 1.5},174L{ax - 1.5},92Q{ax + 8.5},66,{ax + 18.5},92L{ax + 18.5},174Z", "#7E746C", a=0.80)
            c.path("mid_landmark", f"M{ax},173L{ax},94Q{ax + 8.5},71,{ax + 17},94L{ax + 17},173Z", "#4A5874")
            c.path("lit_night", f"M{ax},173L{ax},94Q{ax + 8.5},71,{ax + 17},94L{ax + 17},173Z", "#2A2844", a=0.78)
        # Iconic stepped cornice crown + flagpole finial w/ tiny waving pennant
        c.rect("mid_landmark", tx - 4, 52, tw + 8, 6.5, "#C8BEB2")
        c.rect("mid_landmark", tx - 2, 58.5, tw + 4, 2.8, "#6E6660", a=0.52)
        c.rect("mid_landmark", tx + 1, 46, tw - 2, 6, "#EAE0D2")
        c.rect("mid_landmark", tx + tw * 0.5 - 1.0, 32, 2.0, 15, "#8E847E")
        fx0 = tx + tw * 0.5 + 1.0
        c.poly("mid_landmark", [(fx0, 32), (fx0 + 10, 33.5), (fx0 + 10, 38.5), (fx0, 38)], "#C84A46")
        c.rect("mid_landmark", fx0, 32, 4.5, 3.0, "#2E4C80")

    # Sweeping catenary main suspension cables (left span, center span, right span)
    spans = [(0, 174, 156, 148, 302, 56), (344, 56, 499, 176, 654, 56), (696, 56, 824, 148, 960, 174)]
    for x0, y0, cx, cy, x1, y1 in spans:
        c.cable_quad("mid_landmark", x0, y0, cx, cy, x1, y1, 2.8, "#3C3842", steps=22)
        # Sparkling amber necklace LEDs tracing Brooklyn Bridge cables at Blue Hour!
        for li in range(13):
            t = (li + 0.5) / 13.0
            lx = (1 - t) ** 2 * x0 + 2 * (1 - t) * t * cx + t**2 * x1
            ly = (1 - t) ** 2 * y0 + 2 * (1 - t) * t * cy + t**2 * y1
            c.ellipse("lit_night", lx, ly, 1.8, 1.8, "#FFEBA8", a=0.94)
            # Vertical suspender cables dropping straight to deck
            if ly < dy - 4:
                c.rect("mid_landmark", lx - 0.45, ly, 0.9, dy - ly, "#46424C", a=0.60)
    # Signature diagonal radiating Brooklyn Bridge steel stay-cables fanning from each tower!
    for tx in (302.0, 344.0, 654.0, 696.0):
        sign = -1 if tx in (302.0, 654.0) else 1
        for di in range(6):
            dx = tx + sign * (26 + di * 22)
            if 0 <= dx <= PLACE_VB_W:
                c.beam("mid_landmark", tx, 60, dx, dy, 0.85, "#4E4A56", a=0.58)


def _draw_waterfront_promenade_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Brooklyn Bridge Park / DUMBO waterfront wrought-iron balustrade overlooking East River
    c.rect("near_street", 0, gy - 6, PLACE_VB_W, 8, "#BDB2A8")
    c.rect("near_street", 0, gy - 28, PLACE_VB_W, 2.6, "#2E303A")
    for rx in range(12, int(PLACE_VB_W), 16):
        c.rect("near_street", rx, gy - 28, 1.8, 22, "#323440")
    for px in range(44, int(PLACE_VB_W), 128):
        c.rect("near_street", px - 3, gy - 32, 6, 26, "#282A34")
        c.ellipse("near_street", px, gy - 33, 3.6, 2.6, "#3C3E4A")

    # Hand-laid NYC granite waterfront promenade deck (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CEC5BA", "#A49B94"))
    for jy in (254, 282):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.4, "#8C847E", a=0.45)
    for jx in range(42, int(PLACE_VB_W), 76):
        c.rect("ground_surface", jx, gy, 1.2, 88, "#8C847E", a=0.36)
    # 520 fine granite mica & quartz flecks (ZERO uniform brick grid!)
    for i in range(520):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#F4EFE6" if i % 4 == 0 else "#6E6866" if i % 3 == 0 else "#B2AAA2"
        c.rect("ground_surface", fx, fy, 1.8 if i % 5 else 2.8, 1.0, col, a=0.36 if i % 2 else 0.24)

    # Classic NYC green-wood & cast-iron park benches overlooking Manhattan
    for bx in (208.0, 526.0):
        by = gy + 12
        c.ellipse("ground_surface", bx + 28, by + 6, 30, 3.2, "#6E6866", a=0.30)
        c.rect("ground_surface", bx, by - 14, 56, 3.2, "#2F5842")
        c.rect("ground_surface", bx, by - 9, 56, 3.2, "#3E6E52")
        c.rect("ground_surface", bx - 1, by - 3, 58, 3.4, "#2A4C38")
        for lx in (bx + 5, bx + 49):
            c.rect("ground_surface", lx, by - 15, 3.0, 21, "#2A2C36")

    # Iconic NYC striped-umbrella pretzel / hot-dog cart w/ handlebar, steamer & warm lamp!
    kx, ky = 842.0, gy + 10
    c.ellipse("ground_surface", kx + 20, ky + 11, 24, 3.4, "#6E6866", a=0.32)
    c.beam("ground_surface", kx - 6, ky - 8, kx + 1, ky - 11, 2.0, "#5C626E")
    c.rect("ground_surface", kx, ky - 14, 38, 22, "#D8DDE2", rx=1.2)
    c.rect("ground_surface", kx + 2, ky - 11, 34, 8, "#2A5E9E")
    c.rect("ground_surface", kx + 2, ky - 3, 34, 4, "#E24E42")
    c.rect("ground_surface", kx + 6, ky - 20, 14, 6, "#C4CCD6", rx=1.0)
    c.rect("ground_surface", kx + 24, ky - 19, 8, 5, "#E8BA64", rx=0.8)
    for wx in (kx + 10, kx + 28):
        c.ellipse("ground_surface", wx, ky + 8, 5.2, 5.2, "#262A34")
        c.ellipse("ground_surface", wx, ky + 8, 2.6, 2.6, "#B4BCC6")
    c.rect("ground_surface", kx + 18, ky - 34, 2.0, 20, "#6A707C")
    for si in range(5):
        x0 = kx - 1 + si * 8.0
        c.poly("ground_surface", [(kx + 19, ky - 42), (x0, ky - 32), (x0 + 8.0, ky - 32)], "#2A5E9E" if si % 2 == 0 else "#F4C446")
    c.ellipse("lit_night", kx + 19, ky - 28, 2.0, 2.0, "#FFF2B2", a=0.95)
    c.glow_halo(kx + 19, ky - 28, 12, "#FFE498", "#F2A058", 0.26)
    # Scattered warm autumn London plane leaves near both trees
    for li in range(36):
        base = 24 if li < 18 else 880
        lx = base + ((li * 23) % 86)
        ly = gy + 4 + ((li * 13) % 24)
        c.ellipse("ground_surface", lx, ly, 2.2, 1.3, "#C88C3C" if li % 2 else "#B4643A", a=0.78)

    # Vintage NYC twin-globe cast-iron park lamps + conical warm light pools
    for lx in (152, 412, 612, 774):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A3038")
        c.rect("near_street", lx - 4.6, gy - 6, 9.2, 8, "#1E222A")
        c.ellipse("near_street", lx, 162, 4.8, 5.6, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.4, 6.2, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)

    # Classic NYC autumn London plane trees framing far left & right corners
    c.botanical_tree(58, gy + 2, 134, 42, 34, "#4E5834", "#847C3E", "#C89844", "#E6B856", "#423632", "#6A564C", seed=17, bounce_glow="#FFE09C")
    c.botanical_tree(918, gy + 2, 128, 38, 32, "#464C34", "#7C6E3A", "#C07E42", "#E2A652", "#423632", "#6A564C", seed=23, bounce_glow="#FFE09C")


def build_nyc() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc",
        "New York City",
        "Brooklyn Bridge · Lower Manhattan · East River · Ferry",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_river(c)
    _draw_manhattan_skyline(c)
    _draw_brooklyn_bridge(c)
    _draw_waterfront_promenade_and_props(c)
    return c.to_scene_dict()
