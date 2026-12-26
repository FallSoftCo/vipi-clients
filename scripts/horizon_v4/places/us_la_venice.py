"""#038 Venice Beach, Los Angeles, California, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Venice Beach Ocean Front Walk museum-plate craft:
  - Electric California apricot-coral-lavender sunset melting over the Pacific
    Ocean + distant Palos Verdes headland, sunbeams, coastal pelicans & moon
  - Shimmering turquoise Pacific surf swells (wave_glint sun reflection path,
    4 frothy curling surf ribbons, two surfers & neon marquee water shimmer)
  - Iconic hanging VENICE illuminated marquee sign suspended between stepped
    Windward Ave cream-and-terracotta Mission/Art Deco colonnade towers (crisp
    geometric block letters w/ marquee bulbs strictly clear of glyphs + Edison
    festoon lights & vivid Blue Hour re-stamp!)
  - Iconic Venice Beach Skatepark sunken concrete bowl (curved transition walls,
    steel coping lip, pastel mural stripes, berm steps, pipe rail & skateboard)
  - Muscle Beach outdoor timber gymnastics rig (rings, parallel & pull-up bars)
  - Ocean Front Walk turquoise/coral Surf & Skate Shop (upright surfboards,
    wall-mounted skate decks, scalloped awning & fin blade sign) + ochre/
    terracotta Bohemian Vinyl & Acai Cafe (Mission parapet, sunburst mural,
    bougainvillea cascade, warm Edison interior & chalkboard easel)
  - Golden sandy beach drifting organically across painted boardwalk concrete w/
    bike-path stripe, aggregate quartz flecks, striped umbrellas, beach blanket,
    upright surfboard, 5 soaring Mexican fan palms, globe lamps, bench, agave
    planters, seashells, driftwood & spoked seafoam beach cruiser bike!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas
from horizon_v4.places.us_la import _draw_la_fan_palm

_VN_FONT: dict[str, str] = {
    "V": "#...#|#...#|#...#|.#.#.|..#..",
    "E": "#####|#....|####.|#....|#####",
    "N": "#...#|##..#|#.#.#|#..##|#...#",
    "I": ".###.|..#..|..#..|..#..|.###.",
    "C": ".####|#....|#....|#....|.####",
}


def _block_text(c: PlaceSceneCanvas, layer: str, text: str, cx: float, y: float, px: float, gap: float, col: str, a: float = 1.0) -> None:
    cw = 5.0 * px
    x0 = cx - (len(text) * cw + max(0, len(text) - 1) * gap) * 0.5
    for idx, ch in enumerate(text):
        packed = _VN_FONT.get(ch)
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
                    c.rect(layer, bx + rx * px, y + ry * px, (end - rx) * px, px * 1.08, col, a=a)
                    rx = end
                else:
                    rx += 1


def _draw_sky_and_headland(c: PlaceSceneCanvas) -> None:
    wl = 166.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#9A5E8C", "#FFE0AE", 0.0, 0.86))
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 92, grad=lin_grad(0, 68, 0, 160, "#F0846C", "#FFD69E", 0.0, 0.34))
    # Low Pacific sun orb + golden atmospheric sunbeams
    c.ellipse("sky_haze", 118, 148, 96, 96, grad=rad_grad(118, 148, 96, "#FFF7D6", "#FF8B5E", 0.68, 0.0))
    c.ellipse("sky_haze", 118, 148, 28, 28, "#FFF5D2", a=0.72)
    for sx, sw, tilt, a0 in [(62, 42, -26, 0.14), (118, 70, 16, 0.18), (226, 56, 48, 0.11)]:
        c.poly("sky_haze", [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 36, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(196, 24, 210, 3.6, "#FFE6CC", 0.34)
    c.cirrus_streak(614, 20, 236, 3.8, "#F8C8D2", 0.30)
    c.cumulus_bank(330, 50, 184, 18, "#906C9E", "#DF8A92", "#FDE0B4", a=0.40, seed=3)
    c.cumulus_bank(748, 46, 198, 19, "#826498", "#CC8296", "#FCD6B0", a=0.34, seed=11)
    # Quadratic-Bezier crescent moon (no SVG arc command)
    mx, my = 862.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(248, 48, 0.95), (274, 40, 0.72), (512, 42, 0.85), (536, 52, 0.65), (684, 34, 0.80)]:
        c.path("sky_haze", f"M{_r(bx - 7.5 * s)},{_r(by)}Q{_r(bx - 3.2 * s)},{_r(by - 4.2 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3.2 * s)},{_r(by - 4.2 * s)},{_r(bx + 7.5 * s)},{_r(by)}Q{_r(bx + 3.2 * s)},{_r(by - 2.0 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3.2 * s)},{_r(by - 2.0 * s)},{_r(bx - 7.5 * s)},{_r(by)}Z", "#4A3446", a=0.70)
    for i in range(26):
        c.ellipse("lit_night", 36 + ((i * 181 + 23) % 890), 8 + ((i * 53 + 11) % 62), 1.0 if i % 3 else 1.5, 1.0 if i % 3 else 1.5, "#FFF7DE", a=0.76 if i % 2 else 0.48)

    # Distant Palos Verdes / South Bay headland + hazy coastal ridge behind skatepark
    c.path("far_horizon", f"M0,{wl}L0,142Q54,132,102,138Q146,144,192,{wl}Z", grad=lin_grad(0, 130, 0, wl, "#7E6484", "#46425A"), a=0.82)
    c.path("far_horizon", f"M180,{wl}Q310,152,462,150Q608,148,742,156Q852,154,960,144L960,{wl}Z", grad=lin_grad(0, 144, 0, wl, "#8C7092", "#4E4660"), a=0.72)
    # Soft Venice Canals distant tree silhouettes on right horizon
    for tx, tr in [(694, 14), (712, 18), (728, 12), (944, 16)]:
        c.ellipse("far_horizon", tx, wl - tr * 0.42, tr, tr * 0.72, "#4B485A", a=0.68)
    for lx, ly in [(24, 155), (58, 156), (92, 152), (126, 158), (272, 160), (492, 158), (546, 161), (618, 159)]:
        c.ellipse("lit_night", lx, ly, 1.2, 1.2, "#FFE6A0", a=0.74)
    # Offshore sailboat silhouettes
    for sx, sh in [(204, 14.0), (528, 10.5)]:
        c.poly("far_horizon", [(sx - sh * 0.48, wl), (sx + sh * 0.48, wl), (sx + sh * 0.36, wl + 2.6), (sx - sh * 0.36, wl + 2.6)], "#FAF4EC", a=0.84)
        c.poly("far_horizon", [(sx, wl - 0.3), (sx, wl - sh), (sx + sh * 0.56, wl - 0.3)], "#FFF2E2", a=0.82)


def _draw_pacific_and_surf(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#1B688C", "#46B2B8"))
    # Sunset coral-gold broken reflection shimmer under Pacific sun
    for i in range(13):
        c.wave_glint("mid_water", 118 + ((i * 11) % 19) - 9, wl + 3 + i * 4.5, 92 - i * 4.4, 1.9, "#FFE2A6", 0.56 - i * 0.036)
    for i in range(44):
        c.wave_glint("mid_water", 10 + ((i * 79) % 450), wl + 6 + ((i * 17) % 50), 9 + (i % 4) * 5, 1.1, "#CCF6F8", 0.28 + (i % 3) * 0.08)
    # Curving turquoise swell faces & frothy curling whitewash ribbons
    for sy, sx0, sx1, al in [(178, 0, 340, 0.46), (190, 0, 420, 0.58), (202, 0, 380, 0.64), (214, 0, 320, 0.52)]:
        c.path("mid_water", f"M{sx0},{sy}Q{(sx0 + sx1) * 0.48},{sy - 4.4},{sx1},{sy + 2.0}Q{(sx0 + sx1) * 0.48},{sy + 2.8},{sx0},{sy + 2.2}Z", "#F4FCFC", a=al)
    # Two surfers: one riding a golden-tipped swell, one paddling out on a coral longboard
    c.ellipse("mid_water", 184, 196, 10.5, 2.2, "#F6CA52")
    c.poly("mid_water", [(181, 194.5), (183.5, 187.0), (186.5, 188.0), (186.5, 194.5)], "#382830")
    c.ellipse("mid_water", 184.5, 185.0, 2.1, 2.1, "#382830")
    c.ellipse("mid_water", 132, 184, 9.5, 1.9, "#F07A68")
    c.ellipse("mid_water", 132, 181.8, 3.0, 1.9, "#342830")
    # Shimmering VENICE neon glow reflected over twilight water
    for i, col in enumerate(["#FF6E8E", "#FFD670", "#58E4DE", "#FF9A68", "#F4789C"]):
        c.wave_glint("lit_night", 216 + i * 24, 196 + (i % 2) * 9, 20 + (i % 3) * 5, 1.7, col, 0.44)


def _draw_venice_sign_and_colonnade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left & Right stepped Windward Ave Mission/Art Deco colonnade towers (x=222..256, x=410..444)
    for tx, flip in [(222.0, False), (410.0, True)]:
        c.rect("mid_landmark", tx, 130, 34, gy - 130, grad=lin_grad(tx, 130, tx + 34, 130, "#F6E8D0", "#D6BCA0"))
        c.rect("mid_landmark", tx + (26 if not flip else 0), 130, 8, gy - 130, "#BE9E84", a=0.58)
        # Stepped terracotta-coral Art Deco crown parapet + cornice drop shadow + tile frieze
        c.rect("mid_landmark", tx - 3, 124, 40, 8, "#E0785E")
        c.rect("mid_landmark", tx - 1, 132, 36, 3.0, "#8E6E58", a=0.46)
        c.rect("mid_landmark", tx + 3, 117, 28, 7, "#F2C694")
        c.rect("mid_landmark", tx + 9, 112, 16, 5, "#D96650")
        c.rect("mid_landmark", tx + 15, 106, 4, 6, "#F4CE6A")
        c.rect("mid_landmark", tx + 2, 135, 30, 4.5, "#3E9CA4")
        for gx in range(int(tx) + 4, int(tx) + 32, 6):
            c.rect("mid_landmark", gx, 136, 3.0, 2.5, "#F6E6BA")
        for si in range(18):
            c.rect("mid_landmark", tx + 4 + ((si * 13) % 24), 144 + ((si * 17) % 72), 2.2, 1.1, "#B8987E", a=0.34)
        # Recessed arched portal w/ hanging pendant lantern + warm brass sconce
        c.arch_win("mid_landmark", tx + 8, 174, 18, 52, "#383044")
        c.arch_win("lit_night", tx + 9.5, 176, 15, 48, "#FFB864", a=0.78)
        c.arch_win("lit_night", tx + 11.5, 180, 11, 44, "#4B3A42", a=0.22)
        c.rect("mid_landmark", tx + 16.5, 176, 1.0, 10, "#2E2634")
        c.ellipse("lit_night", tx + 17, 187.5, 2.4, 2.8, "#FFF2BA", a=0.95)
        c.ellipse("mid_landmark", tx + 17, 158, 3.2, 3.8, "#F8D286")
        c.ellipse("lit_night", tx + 17, 158, 4.2, 4.8, "#FFE6A2", a=0.88)
        c.glow_halo(tx + 17, 158, 18, "#FFE498", "#F2A258", 0.30)

    # Arched low coral-white Windward corridor w/ subtle terracotta arch voussoirs
    c.rect("mid_landmark", 256, 186, 154, gy - 186, grad=lin_grad(0, 186, 0, gy, "#E8BA94", "#98746E"), a=0.74)
    c.rect("mid_landmark", 256, 186, 154, 4.0, "#C86854", a=0.78)
    for ax in (272, 308, 344, 380):
        c.arch_win("mid_landmark", ax - 2, 195, 26, 37, "#C86A54", a=0.76)
        c.arch_win("mid_landmark", ax, 198, 22, 34, "#4E3C4C", a=0.68)
        c.arch_win("lit_night", ax + 2, 200, 18, 30, "#FFC270", a=0.58)
        for vi in range(5):
            ang = math.pi * (0.14 + vi * 0.18)
            c.ellipse("mid_landmark", ax + 11 - math.cos(ang) * 12.2, 209 - math.sin(ang) * 11.8, 1.8, 1.5, "#F6DEC2", a=0.66)

    # Overhead steel suspension cables & angled diagonal brackets for the VENICE sign
    c.beam("mid_landmark", 252, 134, 414, 134, 2.8, "#3C3848")
    c.cable_quad("mid_landmark", 252, 130, 333, 146, 414, 130, 1.5, "#3C3848", steps=14)
    for bx in (276, 390):
        c.rect("mid_landmark", bx, 134, 2.6, 14, "#3C3848")
    # Iconic hanging VENICE illuminated banner — crisp block glyphs w/ bulbs STRICTLY clear of text!
    sx, sy, sw, sh = 266.0, 145.0, 134.0, 32.0
    c.rect("mid_landmark", sx - 2, sy - 2, sw + 4, sh + 4, "#F2C458", rx=4.0)
    c.rect("mid_landmark", sx, sy, sw, sh, "#9E2E42", rx=3.0)
    c.rect("mid_landmark", sx + 3, sy + 3, sw - 6, sh - 6, "#2A243C", rx=2.0)
    _block_text(c, "mid_landmark", "VENICE", 333.0, sy + 8.5, 2.8, 4.2, "#FFF6DA")
    # Marquee bulbs strictly along outer top (sy+1.4) & bottom (sy+sh-1.4) rails, NEVER touching glyphs
    for bx in range(int(sx) + 8, int(sx + sw) - 6, 9):
        for by in (sy + 1.4, sy + sh - 1.4):
            c.ellipse("mid_landmark", bx, by, 1.35, 1.35, "#FFE89E")
            c.ellipse("lit_night", bx, by, 1.85, 1.85, "#FFF4BC", a=0.92)
    # Nighttime luminous re-stamp of VENICE banner + halo glow
    c.rect("lit_night", sx + 3, sy + 3, sw - 6, sh - 6, "#2E2440", rx=2.0, a=0.92)
    _block_text(c, "lit_night", "VENICE", 333.0, sy + 8.5, 2.8, 4.2, "#FFF2B2")
    c.glow_halo(333.0, sy + 16, 48, "#FF9A80", "#E85872", 0.24)
    # Edison festoon string light drooping gently between tower & surf shop
    c.cable_quad("near_street", 442, 136, 574, 166, 702, 148, 1.0, "#383040", steps=18, a=0.82)
    for fi in range(11):
        t = (fi + 0.5) / 11.0
        fx = (1 - t) ** 2 * 442 + 2 * (1 - t) * t * 574 + t**2 * 702
        fy = (1 - t) ** 2 * 136 + 2 * (1 - t) * t * 166 + t**2 * 148
        c.ellipse("near_street", fx, fy + 2.0, 1.9, 2.2, "#FFF0BA")
        c.ellipse("lit_night", fx, fy + 2.0, 2.4, 2.7, "#FFE89A", a=0.92)
        c.glow_halo(fx, fy + 2.0, 10, "#FFE496", "#F0A050", 0.22)


def _draw_skatepark_bowl(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Monumental grounded Venice Beach Skatepark sunken concrete berm (x=456..686, solid to gy!)
    c.path("mid_landmark", f"M456,{gy}L456,196Q492,184,548,186Q602,188,654,180L686,188L686,{gy}Z", grad=lin_grad(0, 180, 0, gy, "#E8D8C2", "#A8988E"))
    # Sunken recessed bowl interior visible slightly from low 3/4 sightline
    c.path("mid_landmark", "M486,196Q530,204,580,202Q624,200,664,190Q634,186,580,187Q526,188,486,196Z", grad=lin_grad(0, 186, 0, 203, "#7A7284", "#544E60"))
    # Vertical concrete front berm wall w/ continuous painted coastal-wave mural band (zero floating gap!)
    c.rect("mid_landmark", 464, 204, 214, gy - 204, grad=lin_grad(0, 204, 0, gy, "#DDD0BC", "#B6A69A"))
    c.rect("mid_landmark", 462, 201, 218, 4.2, "#F4E8D4")  # crisp concrete coping overhang
    c.rect("mid_landmark", 462, 205.2, 218, 2.4, "#8E7E78", a=0.45)  # cast shadow under overhang
    for i, col in enumerate(["#E86F62", "#F2BA54", "#48AEAE", "#9676BA", "#E87A96"]):
        x0 = 468 + i * 41.0
        c.path("mid_landmark", f"M{x0},224Q{x0 + 20},210,{x0 + 41},224L{x0 + 41},231L{x0},231Z", col, a=0.80)
        c.path("mid_landmark", f"M{x0},214Q{x0 + 20},207,{x0 + 41},215L{x0 + 41},219Q{x0 + 20},212,{x0},218Z", "#FFF2DA", a=0.46)
    # Brushed-steel coping lip hugging curved upper bowl edge
    c.cable_quad("mid_landmark", 482, 195, 578, 185, 666, 189, 2.0, "#7C8694", steps=20)
    c.cable_quad("mid_landmark", 482, 194.2, 578, 184.2, 666, 188.2, 0.9, "#F4F6FA", steps=20)
    # Subtle poured-concrete seam lines & 84 fine aggregate flecks
    for sx in (514, 572, 630):
        c.rect("mid_landmark", sx, 205, 1.2, gy - 205, "#8E7E78", a=0.38)
    for si in range(84):
        sx = 464 + ((si * 37) % 214)
        sy = 207 + ((si * 19) % 22)
        c.rect("mid_landmark", sx, sy, 2.2 if si % 3 else 3.6, 1.0, "#8C7D76" if si % 2 else "#FAF0DE", a=0.34)
    # Outer steel safety rail & corner access steps on left edge of berm
    c.beam("mid_landmark", 458, 179, 514, 174, 1.8, "#5A6270")
    for px in (460, 478, 496, 514):
        c.rect("mid_landmark", px, 175, 2.0, 21, "#4A5260")
    for st in range(4):
        c.rect("mid_landmark", 454 + st * 3, 212 + st * 5.0, 14, 2.8, "#D4C2AE")
    # Classic wooden cruiser skateboard resting horizontally on its wheels along the berm lip
    c.rect("mid_landmark", 616, 194.5, 22, 2.4, "#D6684E", rx=1.2)
    c.rect("mid_landmark", 618, 193.6, 18, 1.1, "#F4CA60", rx=0.5)
    for wx in (620.5, 633.5):
        c.ellipse("mid_landmark", wx, 198.2, 1.7, 1.7, "#F4F6F8")
        c.ellipse("mid_landmark", wx, 198.2, 0.8, 0.8, "#383444")
    # Concrete berm low bollard lights illuminating the mural wall gently at Blue Hour
    for lx in (514, 574, 636):
        c.rect("mid_landmark", lx - 1.5, 194, 3.0, 8, "#4A4656")
        c.ellipse("lit_night", lx, 194, 2.2, 1.8, "#FFE8A4", a=0.90)
        c.glow_halo(lx, 198, 20, "#FFE096", "#F2A058", 0.28)


def _draw_boardwalk_shops_and_mural(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Turquoise & Coral Surf / Skate Shop (x=698..820)
    sx, sy, sw = 698.0, 128.0, 122.0
    c.rect("mid_architecture", sx, sy, sw, gy - sy, grad=lin_grad(sx, sy, sx + sw, sy, "#74C8C6", "#4298A0"))
    c.rect("mid_architecture", sx + sw - 12, sy, 12, gy - sy, "#2E7480", a=0.52)
    c.cornice_dentils("mid_architecture", sx - 3, sy - 6, sw + 6, 8, "#F8E8D2", "#FFF8EA", "#32707A")
    # Stucco grain flecks across surf shop wall
    for gi in range(64):
        c.rect("mid_architecture", sx + 6 + ((gi * 29) % 104), sy + 12 + ((gi * 17) % 52), 2.4, 1.1, "#A6E2DF" if gi % 2 else "#347E88", a=0.34)
    # Recessed surf shop display window with 3 upright painted surfboards & 4 skate decks
    wx, wy, ww, wh = sx + 12, 174.0, 74.0, 48.0
    c.rect("mid_architecture", wx - 2, wy - 2, ww + 4, wh + 4, "#F8ECD6", rx=1.5)
    c.rect("mid_architecture", wx, wy, ww, wh, "#342C42")
    c.rect("lit_night", wx, wy, ww, wh, "#FFB864", a=0.80)
    for bi, (bx, col) in enumerate([(wx + 12, "#F07060"), (wx + 24, "#F6C654"), (wx + 36, "#58D0CC")]):
        c.ellipse("mid_architecture", bx, wy + 26, 4.4, 18.0, col)
        c.rect("mid_architecture", bx - 0.7, wy + 10, 1.4, 32, "#FFF6DE", a=0.76)
        c.ellipse("lit_night", bx, wy + 26, 4.4, 18.0, col, a=0.86)
    for di, (dx, col) in enumerate([(wx + 51, "#E86E5E"), (wx + 60, "#7C64C4"), (wx + 68, "#F2BA4E")]):
        c.rect("mid_architecture", dx - 2.6, wy + 12, 5.2, 22, col, rx=2.6)
        c.rect("lit_night", dx - 2.6, wy + 12, 5.2, 22, col, rx=2.6, a=0.84)
    # Warm Edison window pendant bulbs + crisp mullion bars & low display rack shelf
    for px in (wx + 20, wx + 54):
        c.rect("mid_architecture", px - 0.6, wy, 1.2, 9, "#342A36")
        c.ellipse("lit_night", px, wy + 10, 2.2, 2.2, "#FFF4C2", a=0.95)
    c.rect("mid_architecture", wx + ww * 0.52, wy, 2.0, wh, "#F8ECD6")
    c.rect("lit_night", wx + ww * 0.52, wy, 2.0, wh, "#3E2E36", a=0.58)
    c.rect("lit_night", wx, wy + wh - 9, ww, 2.4, "#3A2C34", a=0.54)
    # Recessed wooden surf-shop door + hanging scalloped coral-cream awning
    c.rect("mid_architecture", sx + 92, 178, 22, gy - 178, "#5A3C32")
    c.rect("mid_architecture", sx + 96, 184, 14, 24, "#403044")
    c.rect("lit_night", sx + 96, 184, 14, 24, "#FFBE6C", a=0.78)
    c.scalloped_awning("mid_architecture", sx + 6, 160, sw - 12, 14, 12, "#E86E5C", "#FFF2DA", "#2A5860")
    # Upper twin arch windows w/ cream frames & crisp surfboard-fin blade sign clear of palms
    for ax in (sx + 20, sx + 74):
        c.arch_win("mid_architecture", ax, 134, 24, 22, "#F6E8D0")
        c.arch_win("mid_architecture", ax + 3, 137, 18, 17, "#3A4458")
        c.arch_win("lit_night", ax + 3, 137, 18, 17, "#FFBC6C", a=0.76)
        c.rect("mid_architecture", ax + 11.2, 137, 1.6, 17, "#F6E8D0")
    c.beam("near_street", sx + 2, 146, sx - 22, 146, 2.0, "#383244")
    c.path("near_street", f"M{sx - 21},147Q{sx - 30},160,{sx - 20},171Q{sx - 16},160,{sx - 18},147Z", "#F8C858")
    c.path("near_street", f"M{sx - 21},147Q{sx - 25},159,{sx - 20},168", "#E66A54", a=0.80)
    c.glow_halo(sx - 21, 159, 17, "#FFE28E", "#E87058", 0.28)

    # 2. Ochre & Terracotta Bohemian Acai & Vinyl Cafe (x=820..960)
    cx, cy, cw = 820.0, 114.0, 140.0
    c.rect("mid_architecture", cx, cy, cw, gy - cy, grad=lin_grad(cx, cy, cx + cw, cy, "#F2C482", "#D89A58"))
    # Stepped Spanish-Mission curved parapet + terracotta barrel-tile cap
    c.path("mid_architecture", f"M{cx},{cy}Q{cx + 28},{cy - 4},{cx + 42},{cy - 18}Q{cx + 70},{cy - 34},{cx + 98},{cy - 18}Q{cx + 112},{cy - 4},{cx + cw},{cy}Z", "#F2C482")
    c.path("mid_architecture", f"M{cx - 2},{cy + 1}Q{cx + 28},{cy - 5},{cx + 42},{cy - 19}Q{cx + 70},{cy - 36},{cx + 98},{cy - 19}Q{cx + 112},{cy - 5},{cx + cw + 2},{cy + 1}L{cx + cw + 2},{cy + 5}Q{cx + 112},{cy - 1},{cx + 98},{cy - 14}Q{cx + 70},{cy - 29},{cx + 42},{cy - 14}Q{cx + 28},{cy - 1},{cx - 2},{cy + 5}Z", "#C85C46")
    # Decorative rose/terracotta Mission medallion + stucco flecks
    c.ellipse("mid_architecture", cx + 70, cy - 8, 9.0, 9.0, "#3E9CA4")
    c.ellipse("mid_architecture", cx + 70, cy - 8, 5.2, 5.2, "#FFF2D4")
    for gi in range(74):
        c.rect("mid_architecture", cx + 6 + ((gi * 31) % 126), cy + 6 + ((gi * 19) % 52), 2.4, 1.1, "#B87A3C" if gi % 2 else "#FCE2B2", a=0.38)
    # Iconic Venice sunset-sunburst & palm-leaf mural painted on upper stucco panel
    mx, my, mw, mh = cx + 14, cy + 12, 62.0, 44.0
    c.rect("mid_architecture", mx, my, mw, mh, "#FFF2D8", rx=1.5)
    c.rect("mid_architecture", mx + 2, my + 2, mw - 4, mh - 4, "#3A8EA4")
    for si, col in enumerate(["#E8665E", "#F6A84C", "#F8DC78", "#E87A88"]):
        c.poly("mid_architecture", [(mx + 31, my + 40), (mx + 2 + si * 15, my + 2), (mx + 14 + si * 15, my + 2)], col, a=0.82)
    c.ellipse("mid_architecture", mx + 31, my + 30, 12, 12, "#FFE89C")
    c.path("mid_architecture", f"M{mx + 4},{my + 42}Q{mx + 31},{my + 26},{mx + 58},{my + 42}Z", "#2E6A6E")
    # Recessed Mission arched glass double door + cafe interior glow
    for dx in (cx + 22, cx + 84):
        c.arch_win("mid_architecture", dx, 174, 34, 58, "#4A2E2E")
        c.arch_win("mid_architecture", dx + 3, 177, 28, 53, "#362B42")
        c.arch_win("lit_night", dx + 3, 177, 28, 53, "#FFB660", a=0.80)
        c.rect("mid_architecture", dx + 16, 177, 2.0, 53, "#5A3832")
        c.ellipse("lit_night", dx + 10, 188, 2.0, 2.0, "#FFF2BA", a=0.92)
        c.ellipse("lit_night", dx + 24, 188, 2.0, 2.0, "#FFF2BA", a=0.92)
    c.scalloped_awning("mid_architecture", cx + 10, 164, 120, 11, 12, "#2E8A88", "#FFF2DA", "#8E5A2C")
    # Organic cascading magenta bougainvillea vine w/ dark leaves & scattered blossoms
    c.cable_quad("mid_architecture", cx + 108, cy + 4, cx + 126, cy + 42, cx + 118, cy + 78, 1.8, "#2C5E44", steps=10)
    c.cable_quad("mid_architecture", cx + 118, cy + 16, cx + 138, cy + 36, cx + 134, cy + 68, 1.4, "#367050", steps=10)
    for bi in range(40):
        ang = bi * 2.39996
        rad = (bi % 9) * 2.4
        bx = cx + 122 + math.cos(ang) * rad + ((bi % 5) - 2) * 3.0
        by = cy + 10 + bi * 1.6 + math.sin(ang) * 3.6
        if bi % 4 == 0:
            c.ellipse("mid_architecture", bx, by, 4.0, 2.5, "#2F6C4E", a=0.88)
        else:
            col = "#CE346A" if bi % 3 == 0 else "#EC5A8A" if bi % 3 == 1 else "#F686AC"
            c.ellipse("mid_architecture", bx, by, 2.6 + (bi % 3) * 0.7, 2.2 + (bi % 2) * 0.7, col, a=0.92)
    # Cafe chalkboard A-frame easel shifted cleanly clear of left Mission arch & cruiser
    c.poly("near_street", [(cx + 60, gy), (cx + 65, gy - 22), (cx + 72, gy - 22), (cx + 77, gy)], "#5E3E2E")
    c.poly("near_street", [(cx + 62, gy - 4), (cx + 66, gy - 19), (cx + 71, gy - 19), (cx + 75, gy - 4)], "#2A3238")
    c.rect("near_street", cx + 66, gy - 15, 5, 1.0, "#FFE4A6", a=0.80)
    c.rect("near_street", cx + 65, gy - 11, 7, 1.0, "#F6C8B0", a=0.72)


def _draw_muscle_beach_and_beach_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Muscle Beach outdoor timber gymnastics canopy rig anchored firmly on sand (ground_surface!)
    for px in (54, 124):
        c.rect("ground_surface", px, gy - 54, 5.2, 60, "#8E6444")
        c.rect("ground_surface", px + 3.2, gy - 54, 2.0, 60, "#5E3E2A")
    c.rect("ground_surface", 48, gy - 56, 84, 5.0, "#6E4C34")
    c.beam("ground_surface", 62, gy - 32, 118, gy - 32, 2.2, "#424654")  # pull-up bar
    for rx in (78, 98):
        c.rect("ground_surface", rx - 0.8, gy - 51, 1.6, 17, "#4A4854")
        c.ellipse("ground_surface", rx, gy - 32, 3.6, 3.6, "#C89852")
        c.ellipse("ground_surface", rx, gy - 32, 2.2, 2.2, "#F2C88E")
    # Parallel dip bars
    for bx in (138, 158):
        c.rect("ground_surface", bx, gy - 18, 2.2, 24, "#4A4E5E")
    c.beam("ground_surface", 136, gy - 18, 162, gy - 18, 2.2, "#E86E58")

    # 3 colorful striped Venice beach umbrellas on sandy foreground
    for ux, uy, rad, tilt, col_a, col_b in [
        (36, 256, 22, -4, "#E86A5C", "#FFF4DC"),
        (172, 248, 20, 3, "#36A8A6", "#FFE89C"),
        (248, 266, 18, -2, "#F0B642", "#FFF4DC"),
    ]:
        c.ellipse("ground_surface", ux + 6, uy + 24, rad * 0.82, 4.6, "#B48E68", a=0.38)
        c.beam("ground_surface", ux, uy + 22, ux + tilt, uy - 8, 2.4, "#D2B28E")
        for si in range(5):
            x0 = ux + tilt - rad + si * (rad * 2.0 / 5.0)
            x1 = x0 + (rad * 2.0 / 5.0)
            c.poly("ground_surface", [(ux + tilt, uy - 12), (x0, uy - 1), (x1, uy - 1)], col_a if si % 2 == 0 else col_b)
        c.ellipse("ground_surface", ux + tilt, uy - 12, 2.0, 2.0, "#F6CA58")

    # Woven boho beach blanket + upright surfboard + cooler planted on golden sand
    c.poly("ground_surface", [(124, 276), (174, 272), (186, 290), (132, 294)], "#F2D2A4")
    for bi, col in enumerate(["#E6685C", "#389FA0", "#F0B848"]):
        c.poly("ground_surface", [(128 + bi * 16, 276 - bi * 1.1), (134 + bi * 16, 275.5 - bi * 1.1), (144 + bi * 16, 293 - bi * 1.1), (138 + bi * 16, 293.5 - bi * 1.1)], col, a=0.84)
    # Upright turquoise surfboard planted cleanly in sand clear of teal umbrella
    c.ellipse("ground_surface", 206, 238, 5.8, 21.0, "#38B2AC")
    c.rect("ground_surface", 205.2, 219, 1.6, 37, "#FFF4DC", a=0.82)
    c.rect("ground_surface", 200.6, 234, 10.8, 4.2, "#F07060", a=0.90)


def _draw_sand_boardwalk_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sun-bleached painted Ocean Front Walk concrete promenade (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#E4D4BE", "#BCA892"))
    # Muted sage-teal Venice boardwalk coastal bike-path lane stripe
    c.rect("ground_surface", 268, 282, 692, 22, "#78AEAA", a=0.46)
    c.rect("ground_surface", 268, 282, 692, 1.8, "#F8F2E6", a=0.72)
    c.rect("ground_surface", 268, 304, 692, 1.8, "#F8F2E6", a=0.72)
    for dx in range(288, 954, 42):
        c.rect("ground_surface", dx, 292.2, 18, 1.8, "#F8F2E6", a=0.78)
    # Subtle concrete expansion joints
    for jx in range(304, 960, 74):
        c.beam("ground_surface", jx, gy, jx - 18, 282, 1.1, "#9A8672", a=0.38)
    # 380 fine quartz / aggregate concrete flecks
    for i in range(380):
        fx = 250 + ((i * 53 + (i // 11) * 19) % 706)
        fy = gy + 3 + ((i * 29 + (i // 17) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, "#F8EEDC" if i % 3 else "#8E7B6A", a=0.34 if i % 2 else 0.24)

    # Golden sandy beach drifting organically across left promenade edge
    c.path("ground_surface", f"M0,{gy}L298,{gy}Q272,256,312,276Q282,296,332,320L0,320Z", grad=lin_grad(0, gy, 0, 320, "#F6DFB0", "#D6AF7C"))
    c.path("ground_surface", "M284,232Q262,256,300,276Q272,296,318,320L334,320Q284,296,314,276Q274,256,302,232Z", "#B89268", a=0.28)
    for i in range(180):
        sx = 4 + ((i * 41 + (i // 9) * 17) % 288)
        sy = gy + 3 + ((i * 31) % 82)
        c.rect("ground_surface", sx, sy, 2.0, 1.0, "#FFF4DC" if i % 2 else "#B88A56", a=0.38)
    # Tiny seashells & sun-bleached driftwood
    for sx, sy, col in [(62, 294, "#F8E4DC"), (96, 304, "#FFE6D2"), (208, 308, "#F2DDD8"), (238, 286, "#FFF2E2")]:
        c.ellipse("ground_surface", sx, sy, 3.0, 2.1, col)
    c.path("ground_surface", "M44,306Q66,301,88,308Q66,306,44,309Z", "#B89874")

    _draw_muscle_beach_and_beach_props(c)

    # Terracotta agave planters & fallen bougainvillea petals along storefront curb
    for px in (694, 818):
        c.poly("ground_surface", [(px - 9, gy - 12), (px + 9, gy - 12), (px + 6.5, gy + 4), (px - 6.5, gy + 4)], "#C46648")
        c.rect("ground_surface", px - 10, gy - 14, 20, 3.0, "#D87A5A")
        for ang in (-0.8, -0.4, 0.0, 0.4, 0.8):
            c.poly("ground_surface", [(px, gy - 13), (px + math.sin(ang) * 12, gy - 25 + abs(ang) * 5), (px + math.sin(ang) * 5, gy - 13)], "#4C948A")
    for pi in range(28):
        c.ellipse("ground_surface", 814 + ((pi * 23) % 140), gy + 4 + ((pi * 17) % 36), 1.8, 1.2, "#DC4278" if pi % 2 else "#F47EA2", a=0.80)

    # Wooden boardwalk bench positioned cleanly on foreground concrete apron (clear of mural!)
    bx, by = 526.0, gy + 24
    c.ellipse("ground_surface", bx + 24, by + 6, 26, 3.2, "#7C6E66", a=0.30)
    c.rect("ground_surface", bx, by - 14, 48, 3.2, "#9E6E4A")
    c.rect("ground_surface", bx, by - 9, 48, 3.2, "#B07E56")
    c.rect("ground_surface", bx - 1, by - 3, 50, 3.4, "#8E603E")
    for lx in (bx + 4, bx + 42):
        c.rect("ground_surface", lx, by - 15, 2.8, 21, "#443E4C")

    # Spoked seafoam beach cruiser bike parked near Cafe (x=896, gy=244)
    cx, cy = 898.0, gy + 10
    for wx in (cx - 14, cx + 14):
        c.ellipse("ground_surface", wx, cy, 9.2, 9.2, "#2A3038")
        c.ellipse("ground_surface", wx, cy, 7.6, 7.6, "#E2D4C0")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.4, cy + math.sin(ang) * 7.4, 0.7, "#8A8C96", a=0.72)
        c.ellipse("ground_surface", wx, cy, 1.8, 1.8, "#565A66")
    c.beam("ground_surface", cx - 14, cy, cx - 2, cy - 10, 1.9, "#36A8A6")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 11, cy - 12, 1.9, "#36A8A6")
    c.beam("ground_surface", cx - 14, cy, cx + 1, cy - 1, 1.8, "#36A8A6")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 1, cy - 1, 1.8, "#36A8A6")
    c.beam("ground_surface", cx + 14, cy, cx + 10, cy - 18, 1.9, "#36A8A6")
    c.beam("ground_surface", cx + 10, cy - 18, cx + 5, cy - 20, 1.7, "#6E4C36")
    c.ellipse("ground_surface", cx - 3, cy - 12, 4.4, 1.8, "#7E4E34")  # cruiser saddle
    c.rect("ground_surface", cx + 12, cy - 18, 8, 6.5, "#D6A868", rx=1.2)  # wicker basket

    # Classic Venice globe promenade lamps + warm conical light pools at Blue Hour
    for lx in (212, 452, 690):
        c.rect("near_street", lx - 2.2, 168, 4.4, gy - 166, "#3C3C4C")
        c.rect("near_street", lx - 4.8, gy - 6, 9.6, 8, "#32303E")
        c.ellipse("near_street", lx, 164, 5.2, 5.8, "#FFF4CE")
        c.ellipse("lit_night", lx, 164, 5.8, 6.4, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 164, 24, "#FFE498", "#F2A258", 0.34)
        c.poly("lit_night", [(lx - 6, 170), (lx + 6, 170), (lx + 38, gy + 28), (lx - 38, gy + 28)], "#FFD888", a=0.14)

    # 5 soaring slender Mexican fan palms reusing shared v6.2 LA palm helper (palm #4 shifted clear of fin sign!)
    for bx, tx, ty, sc in [
        (196, 184, 54, 1.04),
        (256, 268, 66, 0.90),
        (446, 464, 48, 1.08),
        (698, 710, 56, 0.96),
        (934, 922, 64, 0.94),
    ]:
        _draw_la_fan_palm(c, bx, gy + 2, tx, ty, scale=sc)


def build_venice() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/la/venice",
        "Venice Beach",
        "Ocean Front Walk · VENICE Sign · Skatepark · Muscle Beach",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_headland(c)
    _draw_pacific_and_surf(c)
    _draw_venice_sign_and_colonnade(c)
    _draw_skatepark_bowl(c)
    _draw_boardwalk_shops_and_mural(c)
    _draw_sand_boardwalk_and_props(c)
    return c.to_scene_dict()
