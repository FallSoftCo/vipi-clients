"""#036 Santa Monica, Los Angeles, California, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Santa Monica Pier museum-plate craft:
  - Flamingo-apricot-lavender Pacific sunset melting behind misty Malibu /
    Santa Monica Mountains coastline + glowing ocean horizon sun & shafts
  - Shimmering turquoise Pacific surf swells (wave_glint sun reflection path,
    4 frothy curling surf ribbons, offshore sailboats & surfer)
  - Hero SANTA MONICA PIER riding barnacle-flecked timber pilings over surf:
    - Iconic royal-blue & gold arched SANTA MONICA YACHT HARBOR entrance sign
    - Towering 18-spoke PACIFIC WHEEL Ferris wheel w/ colorful gondolas &
      twinkling solar LED ring glowing vividly at Blue Hour
    - Historic wooden West Coaster curve & Looff Hippodrome Carousel Pavilion
      (mint/cream striped conical turret, stained-glass clerestory & finial)
    - Colorful beachside arcade/concession stand & carnival pennant festoons
  - Baby-blue Santa Monica lifeguard tower w/ orange buoy & ladder on sand,
    4 soaring Mexican fan palms, vintage pier globe lamps, Route 66 End-of-
    Trail signpost, coin binoculars, bench, cruiser bike, lemonade cart &
    sun-bleached weathered coastal plank promenade!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas
from horizon_v4.places.us_la import _draw_la_fan_palm

_SM_FONT: dict[str, str] = {
    "S": ".####|#....|.###.|....#|####.", "A": ".###.|#...#|#####|#...#|#...#", "N": "#...#|##..#|#.#.#|#..##|#...#",
    "T": "#####|..#..|..#..|..#..|..#..", "M": "#...#|##.##|#.#.#|#...#|#...#", "O": ".###.|#...#|#...#|#...#|.###.",
    "I": ".###.|..#..|..#..|..#..|.###.", "C": ".####|#....|#....|#....|.####", " ": ".....|.....|.....|.....|.....",
}


def _block_text(c: PlaceSceneCanvas, layer: str, text: str, cx: float, y: float, px: float, gap: float, col: str, a: float = 1.0) -> None:
    cw = 5.0 * px
    x0 = cx - (len(text) * cw + max(0, len(text) - 1) * gap) * 0.5
    for idx, ch in enumerate(text):
        packed = _SM_FONT.get(ch)
        if not packed:
            continue
        bx = x0 + idx * (cw + gap)
        for ry, row in enumerate(packed.split("|")):
            rx = 0
            while rx < 5:
                if row[rx] == "#":
                    end = rx + 1
                    while end < 5 and row[end] == "#":
                        end += 1
                    c.rect(layer, bx + rx * px, y + ry * px, (end - rx) * px, px * 1.06, col, a=a)
                    rx = end
                else:
                    rx += 1


def _draw_sky_and_malibu(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 170, grad=lin_grad(0, 0, 0, 170, "#BD6E84", "#FFE2B2", 0.0, 0.84))
    c.rect("sky_haze", 0, 70, PLACE_VB_W, 84, grad=lin_grad(0, 70, 0, 154, "#E68A7E", "#FFD8A8", 0.0, 0.30))
    # Pacific sunset orb hovering softly right over Malibu-bay water horizon
    c.ellipse("sky_haze", 292, 146, 92, 92, grad=rad_grad(292, 146, 92, "#FFF4CE", "#FF9266", 0.60, 0.0))
    for sx, sw, tilt, a0 in [(210, 48, -28, 0.14), (292, 74, 14, 0.16), (424, 54, 42, 0.12)]:
        c.poly("sky_haze", [(sx - sw * 0.5, 166), (sx + sw * 0.5, 166), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(186, 26, 214, 3.6, "#FFE6CC", 0.30)
    c.cirrus_streak(678, 22, 220, 3.6, "#FCCCD0", 0.28)
    c.cumulus_bank(372, 48, 192, 19, "#9E7CA6", "#DC8E9A", "#FDE0B6", a=0.40, seed=4)
    c.cumulus_bank(806, 46, 178, 17, "#90729E", "#D28898", "#FCDAB4", a=0.34, seed=9)
    mx, my = 868.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.4)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.4)}Z", "#FFF5D8", a=0.88)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2C088", 0.26)
    for bx, by, s in [(420, 52, 0.9), (442, 44, 0.7), (648, 48, 0.9), (668, 56, 0.7)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.5 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#4A3A48", a=0.68)
    for i in range(22):
        c.ellipse("lit_night", 46 + ((i * 193 + 31) % 868), 8 + ((i * 47 + 13) % 58), 1.0 if i % 3 else 1.5, 1.0 if i % 3 else 1.5, "#FFF7DE", a=0.72 if i % 2 else 0.48)

    # Misty Santa Monica Mountains / Malibu headland curving across far left horizon
    wl = 166.0
    c.path("far_horizon", f"M0,{wl}L0,136Q68,120,148,130Q244,116,326,142Q376,154,434,{wl}Z", grad=lin_grad(0, 118, 0, wl, "#86708A", "#4A4860"), a=0.88)
    c.path("far_horizon", f"M0,{wl}L0,150Q110,138,214,148Q302,154,380,{wl}Z", "#544C64", a=0.70)
    for lx, ly in [(54, 154), (88, 156), (132, 152), (174, 158), (222, 154), (256, 160), (328, 161)]:
        c.ellipse("lit_night", lx, ly, 1.3, 1.3, "#FFE6A0", a=0.78)
    # Distant bay sailboat silhouette right of sun
    c.poly("far_horizon", [(384, wl), (398, wl), (396, wl + 2.8), (386, wl + 2.8)], "#FAF4EC", a=0.84)
    c.poly("far_horizon", [(391, wl - 0.4), (391, wl - 14), (399, wl - 0.4)], "#FFF2E2", a=0.84)


def _draw_pacific_surf(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#1D6888", "#42AEB6"))
    # Sunset coral-gold broken reflection shimmer right under ocean sun
    for i in range(11):
        c.wave_glint("mid_water", 292 + ((i * 9) % 17) - 8, wl + 4 + i * 4.6, 82 - i * 4.2, 1.9, "#FFE0A8", 0.54 - i * 0.04)
    for i in range(52):
        c.wave_glint("mid_water", 20 + ((i * 83) % 910), wl + 6 + ((i * 19) % 46), 10 + (i % 4) * 5, 1.1, "#C8F4F6", 0.26 + (i % 3) * 0.08)
    for sy, sx0, sx1, al in [(180, 0, 560, 0.42), (192, 60, 880, 0.56), (204, 140, 960, 0.62), (214, 0, 960, 0.46)]:
        c.path("mid_water", f"M{sx0},{sy}Q{(sx0 + sx1) * 0.5},{sy - 4.0},{sx1},{sy}Q{(sx0 + sx1) * 0.5},{sy + 2.2},{sx0},{sy}Z", "#F4FCFC", a=al)
    # Lone distant surfer riding turquoise swell
    c.ellipse("mid_water", 408, 198, 9.0, 2.0, "#F2C454")
    c.ellipse("mid_water", 408, 194, 2.4, 2.8, "#38282C")
    # Colorful reflected Ferris Wheel LED shimmer dancing on Pacific water at Blue Hour!
    for i, col in enumerate(["#FF7896", "#FFD876", "#66E6DE", "#FF9A68", "#B688F2", "#7CE696"]):
        c.wave_glint("lit_night", 516 + i * 13, 200 + (i % 2) * 8, 18 + (i % 3) * 5, 1.8, col, 0.48)


def _draw_santa_monica_pier_and_wheel(c: PlaceSceneCanvas) -> None:
    # Continuous dark-cedar pier pilings planted firmly in surf + cross-bracing!
    for px in range(288, 948, 36):
        c.rect("mid_landmark", px - 3.6, 186, 7.2, 46, "#4A3A32")
        c.rect("mid_landmark", px + 1.0, 186, 2.6, 46, "#322620")
        c.rect("mid_landmark", px - 4.2, 210, 8.4, 4.0, "#5C6862", a=0.72)  # barnacle waterline band
        if px < 910:
            c.beam("mid_landmark", px, 190, px + 36, 210, 1.8, "#3D2F28", a=0.68)
            c.beam("mid_landmark", px, 210, px + 36, 190, 1.8, "#3D2F28", a=0.52)
    # Continuous weathered timber pier deck + rail cap
    c.rect("mid_landmark", 276, 180, 684, 10, grad=lin_grad(0, 180, 0, 190, "#9E7858", "#624634"))
    c.rect("mid_landmark", 276, 174, 684, 2.4, "#B89472")
    for rx in range(286, 956, 20):
        c.rect("mid_landmark", rx, 174, 2.4, 8, "#6E4E38")

    # Iconic West Coaster curved white wooden roller-coaster track behind pier
    c.path("mid_landmark", "M604,180Q636,118,668,144Q694,164,716,134Q738,108,766,180Z", "#4A5260", a=0.22)
    c.cable_quad("mid_landmark", 604, 180, 636, 118, 668, 144, 3.0, "#F6EFE4", steps=14)
    c.cable_quad("mid_landmark", 668, 144, 694, 164, 716, 134, 3.0, "#F6EFE4", steps=12)
    c.cable_quad("mid_landmark", 716, 134, 738, 108, 766, 180, 3.0, "#F6EFE4", steps=14)
    for tx_c in range(616, 760, 14):
        top_c = 132 + abs(tx_c - 664) * 0.42
        c.rect("mid_landmark", tx_c, top_c, 1.8, 180 - top_c, "#DFD4C4", a=0.72)

    # ===== THE ICONIC PACIFIC WHEEL (18 spokes, colorful gondolas & solar LEDs!) =====
    cx, cy, r = 548.0, 112.0, 56.0
    # Steel A-frame support legs grounded firmly on pier deck
    c.beam("mid_landmark", cx - 34, 180, cx, cy, 4.6, "#EAE4DC")
    c.beam("mid_landmark", cx + 34, 180, cx, cy, 4.6, "#CFC6BC")
    c.beam("mid_landmark", cx - 20, 152, cx + 20, 152, 2.6, "#DDD4CA")
    # 18 radiating spokes + outer/inner rim chords (ZERO strokes!)
    n = 18
    g_cols = ("#E85C54", "#F2C038", "#3AA8AE", "#5C7EC8", "#EE8242", "#C462A8")
    for i in range(n):
        a0 = i * math.tau / n
        a1 = (i + 1) * math.tau / n
        x0, y0 = cx + math.cos(a0) * r, cy + math.sin(a0) * r
        x1, y1 = cx + math.cos(a1) * r, cy + math.sin(a1) * r
        ix0, iy0 = cx + math.cos(a0) * (r * 0.72), cy + math.sin(a0) * (r * 0.72)
        ix1, iy1 = cx + math.cos(a1) * (r * 0.72), cy + math.sin(a1) * (r * 0.72)
        c.beam("mid_landmark", cx, cy, x0, y0, 1.5, "#ECE6DC")
        c.beam("mid_landmark", x0, y0, x1, y1, 3.0, "#F6F0E6")
        c.beam("mid_landmark", ix0, iy0, ix1, iy1, 2.0, "#DDD4C6")
        # Suspended colorful passenger gondolas
        gc = g_cols[i % len(g_cols)]
        c.rect("mid_landmark", x0 - 4.2, y0 - 2.0, 8.4, 7.2, gc, rx=1.8)
        c.rect("mid_landmark", x0 - 3.6, y0 - 1.2, 7.2, 2.6, "#FFF4DC", a=0.72)
        # Signature solar-powered twinkling LED ring + inner starburst nodes!
        led = ("#FF6E8E", "#FFE066", "#64F0E4", "#FF9A5C")[i % 4]
        c.ellipse("lit_night", x0, y0, 2.4, 2.4, led, a=0.95)
        c.glow_halo(x0, y0, 10.5, led, "#2C1838", 0.42)
        c.ellipse("lit_night", ix0, iy0, 1.5, 1.5, "#FFF4C8", a=0.88)
        if i % 2 == 0:
            sx_l, sy_l = cx + math.cos(a0) * (r * 0.42), cy + math.sin(a0) * (r * 0.42)
            c.ellipse("lit_night", sx_l, sy_l, 1.6, 1.6, led, a=0.86)
    # Hub starburst medallion
    c.ellipse("mid_landmark", cx, cy, 8.8, 8.8, "#E85C4E")
    c.ellipse("mid_landmark", cx, cy, 4.6, 4.6, "#FFF2C8")
    c.glow_halo(cx, cy, 32, "#FFE498", "#E86E5C", 0.46)
    # Cute 2-car West Coaster train cresting the white wooden hill!
    for ct_x, ct_y in [(634, 129), (645, 131)]:
        c.rect("mid_landmark", ct_x, ct_y, 9.0, 5.2, "#E85A4A", rx=1.2)
        c.rect("lit_night", ct_x + 1.5, ct_y + 1.0, 6.0, 2.2, "#FFF2C8", a=0.86)

    # ===== Historic Looff Hippodrome Carousel Pavilion (x=668..792) =====
    hx, hw, htop = 668.0, 124.0, 126.0
    c.rect("mid_landmark", hx + 8, htop + 14, hw - 16, 180 - (htop + 14), grad=lin_grad(hx, htop, hx + hw, htop, "#FAF4EA", "#DFD4C2"))
    for ai in range(4):
        ax = hx + 16 + ai * 24
        c.arch_win("mid_landmark", ax, htop + 22, 18, 28, "#30323A")
        c.arch_win("lit_night", ax + 1.5, htop + 23.5, 15, 25, "#FFD888", a=0.84)
        c.rect("mid_landmark", ax + 8.4, htop + 24, 1.2, 24, "#30323A")
        c.rect("lit_night", ax + 8.4, htop + 24, 1.2, 24, "#30323A", a=0.84)
    # Striped mint-and-cream conical turret roof + golden finial
    for si in range(8):
        x_l = hx + si * (hw / 8.0)
        x_r = hx + (si + 1) * (hw / 8.0)
        c.poly("mid_landmark", [(hx + hw * 0.5, htop - 22), (x_l - 2, htop + 14), (x_r + 2, htop + 14)], "#4A948A" if si % 2 == 0 else "#FAF4E8")
    c.rect("mid_landmark", hx + hw * 0.5 - 1.2, htop - 32, 2.4, 12, "#E8BE54")
    c.ellipse("mid_landmark", hx + hw * 0.5, htop - 33, 2.8, 2.8, "#F8DC88")
    # Colorful carnival pennant festoons connecting Arch → Wheel → Carousel!
    p_cols = ("#E85C54", "#F2C038", "#3AA8AE", "#FAF2E4")
    for x0, y0, cx_q, cy_q, x1, y1 in [(284, 134, 386, 152, 488, 136), (608, 138, 638, 154, 670, 138)]:
        c.cable_quad("mid_landmark", x0, y0, cx_q, cy_q, x1, y1, 1.1, "#3A3238", steps=12)
        for i in range(1, 9):
            t = i / 9.0
            mt = 1.0 - t
            bx = mt * mt * x0 + 2 * mt * t * cx_q + t * t * x1
            by = mt * mt * y0 + 2 * mt * t * cy_q + t * t * y1 + 1.8
            c.poly("mid_landmark", [(bx - 3.6, by - 1.2), (bx + 3.6, by - 1.2), (bx, by + 6.4)], p_cols[i % 4])
            c.ellipse("mid_landmark", bx, by, 1.8, 2.2, "#FFF4C8")
            c.glow_halo(bx, by, 7.5, "#FFE48E", "#E88232", 0.38)

    # ===== Iconic Blue-and-Gold `SANTA MONICA` Yacht Harbor Entrance Arch =====
    ax0, aw = 148.0, 138.0
    acx = ax0 + aw * 0.5
    c.rect("mid_landmark", ax0, 146, 10, 86, "#1E5288")
    c.rect("mid_landmark", ax0 + aw - 10, 146, 10, 86, "#1E5288")
    c.path("mid_landmark", f"M{_r(ax0 - 4)},150Q{_r(acx)},112,{_r(ax0 + aw + 4)},150L{_r(ax0 + aw - 6)},156Q{_r(acx)},124,{_r(ax0 + 6)},156Z", "#1B4B7E")
    c.path("mid_landmark", f"M{_r(ax0 - 2)},148Q{_r(acx)},114,{_r(ax0 + aw + 2)},148L{_r(ax0 + aw + 2)},151Q{_r(acx)},117,{_r(ax0 - 2)},151Z", "#F2C654")
    c.rect("mid_landmark", acx - 52, 128, 104, 15, "#173F6E", rx=3.0)
    _block_text(c, "mid_landmark", "SANTA MONICA", acx, 132.2, 1.15, 2.0, "#FFF2C8")
    _block_text(c, "lit_night", "SANTA MONICA", acx, 132.2, 1.15, 2.0, "#FFFFFF", a=0.92)
    c.glow_halo(acx, 135.5, 42, "#FFE694", "#388CE0", 0.34)
    # Framing golden sign bulbs cleanly BELOW/BESIDE lettering (never crossing text!)
    for bi in range(9):
        bx_a = ax0 + 18 + bi * 12.6
        c.ellipse("lit_night", bx_a, 146.5, 1.4, 1.4, "#FFF6CE", a=0.92)
    for px_s in (ax0 + 5, ax0 + aw - 5):
        for py_s in (158, 174, 190):
            c.ellipse("lit_night", px_s, py_s, 1.4, 1.4, "#FFE694", a=0.86)


def _draw_pier_arcade_and_lifeguard(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Beachside Pier Arcade & Seafood Diner (x=800..958)
    ax, aw, atop = 800.0, 158.0, 140.0
    c.rect("mid_architecture", ax, atop, aw, gy - atop, grad=lin_grad(ax, atop, ax + aw, atop, "#4A9CA0", "#2E6D76"))
    for wy in range(int(atop + 8), int(gy - 12), 8):
        c.rect("mid_architecture", ax + 2, wy, aw - 4, 1.2, "#245860", a=0.38)
    c.cornice_dentils("mid_architecture", ax - 3, atop, aw + 6, 10, "#E47058", "#FAD6C6", "#2A1818")
    c.rect("mid_architecture", ax + 14, 174, aw - 28, 56, "#262830")
    c.rect("lit_night", ax + 18, 178, aw - 36, 48, "#FFD888", a=0.82)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.90)]:
        # Cute retro arcade cabinet silhouettes + hanging pendants
        for ci, ccol in enumerate(["#E85C54", "#3AA8AE", "#F2BE3E"]):
            cx_a = ax + 32 + ci * 36
            c.rect(lay, cx_a, 198, 16, 26, ccol, rx=1.4, a=al)
            c.rect(lay, cx_a + 3, 202, 10, 8, "#82E8F2", a=al * 0.85)
        for px_l in (ax + 42, ax + 82, ax + 122):
            c.rect(lay, px_l - 0.6, 178, 1.2, 11, "#2A1F1D", a=al)
            c.ellipse(lay, px_l, 190, 3.2, 2.2, "#FFF6D2", a=al)
    c.scalloped_awning("mid_architecture", ax + 10, 166, aw - 20, 10, 10, "#E46250", "#FAF2E4", "#1E1618")
    for bi in range(9):
        c.ellipse("lit_night", ax + 18 + bi * 15.0, 164.0, 1.4, 1.4, "#FFF4C8", a=0.92)


def _draw_promenade_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Golden Santa Monica Beach Sand w/ curved wet-sand swash line
    c.path("ground_surface", f"M0,{gy - 22}Q280,{gy - 30},560,{gy - 18}Q800,{gy - 12},960,{gy - 22}L960,{gy + 4}L0,{gy + 4}Z", grad=lin_grad(0, gy - 28, 0, gy + 4, "#F4D9A6", "#DFBC84"))
    for i in range(44):
        c.ellipse("ground_surface", 20 + ((i * 67) % 910), gy - 16 + ((i * 7) % 14), 2.2, 1.0, "#FFF4DA" if i % 2 else "#C89C6A", a=0.55)
    # Sun-bleached Coastal Redwood/Cedar Pier Boardwalk Promenade (y=gy..gy+90!)
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy - 2, 0, gy + 90, "#C9AA88", "#9B7E62"))
    # Individual weathered plank strips + nail pairs (zero uniform dark brick grid!)
    pl_cols = ("#C4A27E", "#B2906C", "#CCA986", "#A68462", "#BD9A76")
    for row in range(9):
        py = gy + 2 + row * 9.8
        off = 22 if row % 2 else 0
        for ci in range(26):
            px = -16 + off + ci * 39.2
            c.rect("ground_surface", px, py, 37.2, 8.0, pl_cols[(ci * 3 + row * 5) % 5], a=0.72, rx=0.6)
            if ci % 2 == 0:
                c.ellipse("ground_surface", px + 3.0, py + 4.0, 0.8, 0.8, "#4A3628", a=0.45)
    # Low weathered pier curb bollards along seawall lip + fine wood grain flecks
    for bx_p in range(28, 952, 64):
        c.rect("ground_surface", bx_p, gy - 5, 5.2, 8.0, "#6E5038", rx=0.8)
    for i in range(260):
        c.rect("ground_surface", (i * 59 + (i % 7) * 13) % 956, gy + 3 + ((i * 19) % 83), 4.4 + (i % 4) * 1.4, 1.2, ("#EAD6BA", "#785E46", "#9E7E60")[i % 3], a=0.34)
    # Pastel seashells scattered gently along wet golden sand edge
    for i in range(18):
        c.ellipse("ground_surface", 36 + ((i * 53) % 880), gy - 9 + (i % 3) * 2.5, 2.0, 1.3, ("#FFF4E6", "#F2A8AE", "#E8C894")[i % 3], a=0.82)

    # Baby-Blue Santa Monica Lifeguard Tower rendered cleanly ON ground_surface!
    lx, ly = 86.0, gy - 32.0
    c.ellipse("ground_surface", lx + 21, gy + 1, 24, 3.6, "#241926", a=0.26)
    for st_x in (lx + 6, lx + 33):
        c.rect("ground_surface", st_x, ly + 10, 3.2, 24, "#8A6A4E")
    c.beam("ground_surface", lx + 6, ly + 16, lx + 33, ly + 32, 1.8, "#745840")
    c.rect("ground_surface", lx, ly - 10, 42, 22, "#7AC2D8", rx=1.2)
    c.rect("ground_surface", lx + 4, ly - 5, 34, 9.0, "#243844")
    c.rect("lit_night", lx + 5.5, ly - 3.5, 31, 6.0, "#FFE090", a=0.72)
    c.poly("ground_surface", [(lx - 6, ly - 9), (lx + 21, ly - 18), (lx + 48, ly - 9)], "#FAF6EE")
    c.rect("ground_surface", lx + 34, ly + 1, 7.0, 2.6, "#E8523A", rx=1.0)
    c.rect("ground_surface", lx + 36, ly - 24, 1.4, 15, "#5A5C62")
    c.poly("ground_surface", [(lx + 37.4, ly - 24), (lx + 48, ly - 20.5), (lx + 37.4, ly - 17)], "#E8483E")

    # 4 Soaring v6.2 Mexican Fan Palms framing Arch & Pacific Wheel cleanly!
    for bx, tx, ty, sc in [(26, 36, 48, 0.96), (66, 76, 72, 0.84), (308, 298, 44, 1.02), (924, 910, 56, 0.94)]:
        _draw_la_fan_palm(c, bx, gy, tx, ty, scale=sc)

    # Vintage Santa Monica Pier Globe Lamp Posts + downward Blue-Hour pools
    for lx in (344.0, 456.0, 646.0, 788.0):
        c.poly("ground_surface", [(lx - 8, gy + 2), (lx + 8, gy + 2), (lx + 24, gy + 15), (lx + 6, gy + 17)], "#241926", a=0.22)
        c.rect("near_street", lx - 2.0, gy - 78, 4.0, 82, "#363A42")
        c.ellipse("near_street", lx, gy - 82, 5.2, 6.0, "#FFF4D0")
        c.ellipse("lit_night", lx, gy - 82, 3.6, 4.2, "#FFFFFF", a=0.88)
        c.glow_halo(lx, gy - 82, 24, "#FFE498", "#E88232", 0.44)
        c.poly("lit_night", [(lx - 8, gy - 76), (lx + 8, gy - 76), (lx + 34, gy + 22), (lx - 34, gy + 22)], grad=lin_grad(lx, gy - 76, lx, gy + 22, "#FFD880", "#E88232", 0.12, 0.0))

    # Striped Beach Umbrellas on sand right of lifeguard tower
    for ux, c_a, c_b in [(216.0, "#E86654", "#FFF4E0"), (386.0, "#2E92A0", "#FFF4E0")]:
        c.rect("ground_surface", ux - 1.2, gy - 32, 2.4, 24, "#6A4E36")
        c.path("ground_surface", f"M{_r(ux - 22)},{_r(gy - 28)}Q{_r(ux)},{_r(gy - 46)},{_r(ux + 22)},{_r(gy - 28)}Z", c_a)
        c.path("ground_surface", f"M{_r(ux - 8)},{_r(gy - 28)}Q{_r(ux)},{_r(gy - 46)},{_r(ux + 8)},{_r(gy - 28)}Z", c_b)

    # Classic Route 66 "END OF THE TRAIL" Signpost (x=296)
    c.rect("ground_surface", 295, gy - 20, 2.4, 34, "#4A484C")
    c.poly("ground_surface", [(288, gy - 22), (304, gy - 22), (302, gy - 10), (296, gy - 6), (290, gy - 10)], "#FAF4E8")
    c.rect("ground_surface", 291.5, gy - 18, 9.0, 2.0, "#3A3434")
    c.rect("ground_surface", 292.5, gy - 14, 7.0, 2.0, "#3A3434")

    # Coin-Operated Pier Binoculars (x=422) & Wooden Bench (x=512)
    c.rect("ground_surface", 420.5, gy - 4, 3.0, 20, "#4A5258")
    c.rect("ground_surface", 415, gy - 9, 14, 5.2, "#9AA6B0", rx=1.6)
    bx_b, by_b = 512.0, gy + 10.0
    c.ellipse("ground_surface", bx_b + 24, by_b + 12, 26, 3.2, "#241926", a=0.26)
    for dy_s, col_s in [(-5, "#A47248"), (-0.5, "#8E5E38"), (4.0, "#B48054")]:
        c.rect("ground_surface", bx_b, by_b + dy_s, 48, 3.4, col_s)
    for leg in (bx_b + 5, bx_b + 41):
        c.rect("ground_surface", leg, by_b - 6, 3.0, 17, "#2C2E32")

    # Classic Spoked Beach Cruiser Bike (x=186) & Lemonade Cart + Bistro (x=824)
    bk_x, bk_y = 186.0, gy + 14.0
    for wx_b in (bk_x - 8, bk_x + 12):
        c.ellipse("ground_surface", wx_b, bk_y - 4.0, 6.8, 6.8, "#282C32")
        c.ellipse("ground_surface", wx_b, bk_y - 4.0, 4.8, 4.8, "#C2A07E")
        c.beam("ground_surface", wx_b - 4.4, bk_y - 4.0, wx_b + 4.4, bk_y - 4.0, 0.7, "#565C64")
        c.beam("ground_surface", wx_b, bk_y - 8.4, wx_b, bk_y + 0.4, 0.7, "#565C64")
    for x0, y0, x1, y1 in [(bk_x - 8, bk_y - 4.0, bk_x + 2, bk_y - 11.5), (bk_x + 2, bk_y - 11.5, bk_x + 12, bk_y - 4.0), (bk_x + 12, bk_y - 4.0, bk_x + 10, bk_y - 16.5)]:
        c.beam("ground_surface", x0, y0, x1, y1, 1.7, "#3FA4AE")
    c.rect("ground_surface", bk_x + 7.5, bk_y - 18.0, 6.4, 2.0, "#343840")
    c.ellipse("lit_night", bk_x + 13.5, bk_y - 14.8, 1.4, 1.4, "#FFF4CE", a=0.90)

    cx_l, cy_l = 824.0, gy + 12.0
    c.rect("ground_surface", cx_l, cy_l - 12, 36, 16, "#E86452", rx=1.4)
    c.rect("ground_surface", cx_l - 1, cy_l - 14, 38, 3.0, "#FFF4E0")
    c.rect("ground_surface", cx_l + 4, cy_l - 28, 1.6, 15, "#5A4436")
    c.rect("ground_surface", cx_l + 30, cy_l - 28, 1.6, 15, "#5A4436")
    c.poly("ground_surface", [(cx_l - 4, cy_l - 28), (cx_l + 40, cy_l - 28), (cx_l + 36, cy_l - 34), (cx_l, cy_l - 34)], "#F2C038")
    for wx_c in (cx_l + 7, cx_l + 29):
        c.ellipse("ground_surface", wx_c, cy_l + 5.0, 4.0, 4.0, "#2A2C32")

    for sx_p, r_s, col, a0 in [(548, 86, "#FFE0A0", 0.18), (878, 88, "#FFD882", 0.24)]:
        c.ellipse("lit_night", sx_p, gy + 16, r_s, 18, grad=rad_grad(sx_p, gy + 16, r_s, col, "#E88232", a0, 0.0))


def build_santa_monica() -> dict[str, Any]:
    c = PlaceSceneCanvas(place_id="us/la/santa_monica", name="Santa Monica", subtitle="Santa Monica Pier · Pacific Wheel · Sunset Surf", ground_y=PLACE_GROUND_Y)
    _draw_sky_and_malibu(c)
    _draw_pacific_surf(c)
    _draw_santa_monica_pier_and_wheel(c)
    _draw_pier_arcade_and_lifeguard(c)
    _draw_promenade_and_props(c)
    return c.to_scene_dict()
