"""#057 Astoria, Queens, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Hell Gate Bridge & Astoria Park / Ditmars plate (shard-02!):
  - Luminous Aegean-amber-lavender East River sunset w/ sun shafts, cirrus wisps,
    layered cumulus banks, crescent moon, soaring river gulls & dispersed Blue Hour stars
  - Hero monumental HELL GATE BRIDGE spanning the open center vista (x=216..682):
    twin grand neoclassical beige-granite approach towers w/ stepped portals &
    cornices, double-chord parabolic terracotta-rust steel arch built strictly w/
    open cable_quad + beam web bracing & vertical hangers (ZERO filled path!),
    far Manhattan skyline peeking beneath the arch
  - Shimmering East River / Hell Gate Strait (mid_water) w/ sunset reflections,
    150 calligraphic wave glints, mirrored arch glow & red-and-white harbor tugboat
  - Left bank (x=8..240): authentic Aegean whitewashed Greek Taverna w/ geometric
    cobalt meander frieze, cobalt/cream scalloped awning casting shadow, recessed
    timber storefront (copper briki pots, amber bottles, hanging Edison pendants),
    sidewalk bistro terrace w/ marble tables, cobalt chairs & olive planters +
    sky-cobalt ribbed Greek Orthodox Byzantine dome & golden cross finial behind
  - Right bank (x=706..952): Queens 2-family weathered red-brick rowhouse w/
    cornice dentils, angled bay window, stoop railings & paneled cobalt door +
    Mediterranean corner bakery w/ phyllo/baklava pastry case & blue/cream awning
  - Broad granite & bluestone Astoria Park promenade (720+ flecks!), seawall railing
    & bollards across center bay, white/cobalt benches, spoked seafoam bike,
    terracotta olive/lemon planters, framing autumn plane trees, curved park lamps
    & 88 golden-angle fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_hell_gate(c: PlaceSceneCanvas) -> None:
    wl = 178.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#3E4C88", "#FFD2A4", 0.0, 0.90))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 116, grad=lin_grad(0, 62, 0, wl, "#E07E72", "#FFDC9E", 0.0, 0.34))
    c.ellipse("sky_haze", 458, 134, 158, 120, grad=rad_grad(458, 134, 158, "#FFF6D6", "#F08C64", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(356, 52, -28, 0.08), (458, 92, 0, 0.10), (560, 52, 28, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 40, 0), (sx - sw * 0.5 + tilt - 40, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE8C4", "#FFE8C4", a0, 0.0),
        )
    c.cirrus_streak(204, 24, 198, 3.2, "#FFE6CC", 0.32)
    c.cirrus_streak(738, 22, 196, 3.2, "#F6C8D6", 0.28)
    c.cumulus_bank(330, 44, 174, 16, "#7A70A2", "#D88E96", "#FFE0B6", a=0.40, seed=13)
    c.cumulus_bank(740, 40, 162, 15, "#6E6898", "#CA8692", "#FCD6B4", a=0.34, seed=29)
    mx, my = 884.0, 24.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(302, 52, 0.72), (326, 44, 0.58), (586, 46, 0.68), (612, 58, 0.52)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#42324A",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 211 + (i % 5) * 53 + 19) % 916)
        sy = 7 + ((i * 41 + (i // 3) * 17 + (i % 7) * 5) % 54)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # Distant Manhattan Upper East Side / Randall's Island shoreline silhouette beneath the arch
    for tx, ty, tw, col in [
        (292, 146, 22, "#7C769C"), (318, 134, 24, "#706E96"), (346, 142, 20, "#847EA2"),
        (370, 128, 26, "#6C6E94"), (400, 140, 22, "#7E789E"), (426, 136, 24, "#727098"),
        (456, 126, 28, "#6A6C92"), (488, 138, 22, "#7C769C"), (514, 132, 26, "#70729A"),
        (544, 144, 20, "#827CA0"), (568, 136, 24, "#747298"), (596, 148, 22, "#807A9E"),
    ]:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.82)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, wl - ty, "#48486A", a=0.40)
        for wy in range(ty + 6, int(wl) - 18, 7):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx * 7 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.2, 2.4, "#FFE6A8" if (wx + wy) % 3 else "#F8CAA0", a=0.66)

    # Soft rolling green Wards / Astoria Park bank line
    c.path("far_horizon", f"M236,{wl}Q360,{wl - 10},470,{wl - 6}Q590,{wl - 12},706,{wl}Z", "#4D6846", a=0.88)

    # HERO LANDMARK: Monumental HELL GATE BRIDGE (open parabolic terracotta-red steel arch, zero filled path!)
    lx, rx = 258.0, 668.0
    span = rx - lx
    mid_x = (lx + rx) * 0.5
    deck_y = 140.0
    arch_bot_apex = 80.0
    arch_top_apex = 66.0

    # Viaduct approaches outside towers
    c.rect("mid_landmark", 198, deck_y, 64, 5.2, "#8C362B")
    c.rect("mid_landmark", 666, deck_y, 58, 5.2, "#8C362B")
    for apx in (212, 234, 690, 712):
        c.rect("mid_landmark", apx - 3.5, deck_y + 4, 7.0, wl - deck_y - 4, "#C2B8AA")
        c.rect("mid_landmark", apx, deck_y + 4, 3.5, wl - deck_y - 4, "#8E8478", a=0.55)

    # Two parabolic steel ribs (lower arch chord + upper spandrel chord) + diagonal web truss!
    def lower_y(x: float) -> float:
        u = (x - mid_x) / (span * 0.5)
        return arch_bot_apex + (wl - 12.0 - arch_bot_apex) * (u * u)

    def upper_y(x: float) -> float:
        u = (x - mid_x) / (span * 0.5)
        # Upper chord flares steeply upward near the towers (classic Hell Gate silhouette!)
        return arch_top_apex + (102.0 - arch_top_apex) * (u * u)

    # Outer & inner arch chords using pure segmented beams (warm sunlit left, deeper rust right!)
    segs = 28
    for i in range(segs):
        x0 = lx + (i / segs) * span
        x1 = lx + ((i + 1) / segs) * span
        lit = x0 < mid_x + 30
        c_low = "#B8493A" if lit else "#7F2F25"
        c_up = "#CC5A48" if lit else "#8F382C"
        c.beam("mid_landmark", x0, lower_y(x0), x1, lower_y(x1), 4.6, c_low)
        c.beam("mid_landmark", x0, lower_y(x0) - 1.5, x1, lower_y(x1) - 1.5, 1.3, "#E4806A", a=0.58)
        c.beam("mid_landmark", x0, upper_y(x0), x1, upper_y(x1), 3.6, c_up)
        # Vertical & diagonal web bracing between upper & lower chords
        if i % 2 == 0 and 1 <= i <= segs - 1:
            ly0, uy0 = lower_y(x0), upper_y(x0)
            c.beam("mid_landmark", x0, uy0, x0, ly0, 1.8, "#94362A", a=0.88)
            x_n = lx + ((i + 2) / segs) * span
            if i + 2 <= segs:
                c.beam("mid_landmark", x0, uy0, x_n, lower_y(x_n), 1.3, "#7E2C22", a=0.76)
                c.beam("mid_landmark", x0, ly0, x_n, upper_y(x_n), 1.3, "#A84234", a=0.72)
        # Vertical suspenders hanging the deck from the lower arch
        if i % 2 == 0 and lower_y(x0) < deck_y:
            c.beam("mid_landmark", x0, lower_y(x0), x0, deck_y, 1.7, "#8A3228", a=0.88)
        # Subtle deck-to-arch piers outside deck intersection
        if i % 2 == 0 and lower_y(x0) > deck_y:
            c.beam("mid_landmark", x0, deck_y, x0, lower_y(x0), 2.1, "#8A3228", a=0.88)

    # Solid steel railway deck + shadowed underside + lit train passing across!
    c.rect("mid_landmark", lx - 2, deck_y - 1.6, span + 4, 6.2, "#7C2D24")
    c.rect("mid_landmark", lx - 2, deck_y - 2.4, span + 4, 1.8, "#CF6250")
    for dl in range(int(lx) + 12, int(rx) - 8, 22):
        c.ellipse("lit_night", dl, deck_y - 1.0, 1.6, 1.6, "#FFE6A2", a=0.88)
        c.glow_halo(dl, deck_y - 1.0, 5.8, "#FFD888", "#F0904C", 0.24)
    # Regional Amtrak-style silver train silhouette gliding left-to-right across Hell Gate!
    for tc in range(3):
        tx = 376 + tc * 44.0
        c.rect("mid_landmark", tx, deck_y - 9.0, 41.0, 7.6, "#CFD8E0", rx=1.2)
        c.rect("mid_landmark", tx, deck_y - 4.0, 41.0, 1.4, "#2F669A")
        for wx in range(int(tx) + 4, int(tx) + 37, 6):
            c.rect("lit_night", wx, deck_y - 7.4, 3.8, 2.8, "#FFE69E", a=0.92)

    # Twin grand neoclassical beige-granite approach towers (x=258 & x=668)!
    for side, tcx in [("L", lx), ("R", rx)]:
        tw = 34.0
        x0 = tcx - tw * 0.5
        c.rect("mid_landmark", x0, 62, tw, wl - 62, grad=lin_grad(x0, 62, x0 + tw, 62, "#E4D8C6", "#9E9488"))
        # Base battered masonry plinth
        c.poly("mid_landmark", [(x0 - 4, wl), (x0 + tw + 4, wl), (x0 + tw + 1, 146), (x0 - 1, 146)], "#ACA092")
        # Horizontal rustication courses
        for ry in range(74, int(wl) - 8, 12):
            c.rect("mid_landmark", x0, ry, tw, 1.1, "#7E7468", a=0.34)
        # Crown cornice + stepped parapet cap
        c.rect("mid_landmark", x0 - 3, 62, tw + 6, 4.8, "#C6BAAA")
        c.rect("mid_landmark", x0 - 4, 59, tw + 8, 3.4, "#F0E6D6")
        c.rect("mid_landmark", x0 + 4, 52, tw - 8, 7.6, "#D6C9B8")
        c.rect("mid_landmark", x0 + 2, 50, tw - 4, 2.4, "#F2E8D8")
        # Tall monumental central Roman arch portal + upper recessed twin arches
        c.arch_win("mid_landmark", tcx - 8.5, 114, 17.0, 28.0, "#3D3236", a=0.88)
        c.arch_win("mid_landmark", tcx - 6.0, 74, 12.0, 18.0, "#463A3E", a=0.82)
        c.rect("lit_night", tcx - 2.2, 82, 4.4, 8.0, "#FFE2A2", a=0.68)
        c.rect("lit_night", tcx - 3.0, 120, 6.0, 14.0, "#FFD88E", a=0.48)
        # Twin upper balcony beacon orbs
        c.ellipse("lit_night", tcx, 48, 2.2, 2.2, "#FF6468", a=0.92)
        c.glow_halo(tcx, 48, 7.5, "#FF7A68", "#F09858", 0.30)


def _draw_east_river_and_tugboat(c: PlaceSceneCanvas) -> None:
    wl, gy = 178.0, c.ground_y
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#2C6282", "#173852"))
    # Sunset golden reflection column + mirrored terracotta arch warmth
    for i in range(13):
        c.wave_glint("mid_water", 458 + ((i * 11) % 17) - 8, wl + 5 + i * 3.1, 124 - i * 5.8, 1.8, "#FFE0B0", 0.50 - i * 0.032)
    for rx_o in (296, 368, 548, 622):
        c.wave_glint("mid_water", rx_o, wl + 16, 42, 2.2, "#C45A46", 0.24)
    for i in range(150):
        c.wave_glint("mid_water", 220 + ((i * 83) % 500), wl + 4 + ((i * 17) % 36), 8 + (i % 4) * 5, 1.0, "#A4D6E8", 0.22 + (i % 3) * 0.06)
    for lx in (258, 458, 668):
        c.wave_glint("lit_night", lx, wl + 18, 28, 2.0, "#FFD88E", 0.38)

    # Classic red-and-white New York harbor tugboat gliding east past Hell Gate!
    bx, by = 526.0, wl + 21.0
    c.wave_glint("mid_water", bx - 26, by + 4.5, 42, 2.2, "#EAF6FA", 0.48)
    c.wave_glint("mid_water", bx + 8, by + 6.0, 28, 1.4, "#FFE0B4", 0.36)
    # Hull w/ rubber bow fender & white sheer stripe
    c.poly("mid_water", [(bx - 22, by - 4), (bx + 20, by - 4), (bx + 26, by + 1), (bx + 18, by + 4), (bx - 20, by + 4)], "#B0342C")
    c.rect("mid_water", bx - 19, by - 3.6, 38, 1.6, "#F4EEE4")
    c.rect("mid_water", bx + 20, by - 3.6, 3.6, 6.2, "#242228", rx=1.2)
    # White wheelhouse + red smokestack + amber cabin glow
    c.rect("mid_water", bx - 10, by - 14, 18, 10, "#F2ECE2", rx=1.0)
    c.rect("mid_water", bx - 11, by - 15.2, 20, 2.0, "#384A5E")
    c.rect("mid_water", bx - 6, by - 22, 6.2, 8.2, "#B0342C")
    c.rect("mid_water", bx - 6, by - 19.6, 6.2, 2.0, "#F2ECE2")
    for wx in (bx - 7.5, bx - 2.0, bx + 3.0):
        c.rect("mid_water", wx, by - 11.4, 3.6, 3.6, "#2A3642")
        c.rect("lit_night", wx, by - 11.4, 3.6, 3.6, "#FFE296", a=0.92)
    # Soft exhaust steam curls drifting from tugboat smokestack
    for cx_s, cy_s, rx_s, ry_s, sa in [(bx - 6, by - 25, 4.0, 2.2, 0.42), (bx - 12, by - 29, 5.2, 2.8, 0.30), (bx - 19, by - 32, 6.2, 3.0, 0.18)]:
        c.ellipse("mid_water", cx_s, cy_s, rx_s, ry_s, "#F4F0EC", a=sa)
    c.ellipse("mid_water", bx + 5, by - 17, 1.4, 1.4, "#44D87C")
    c.ellipse("lit_night", bx + 5, by - 17, 1.6, 1.6, "#6AF09A", a=0.95)
    c.ellipse("lit_night", bx - 10, by - 17, 1.6, 1.6, "#FF6468", a=0.90)


def _draw_left_greek_taverna_and_dome(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Distant Greek Orthodox Byzantine Church drum dome & golden cross (x=156..234, y=92..232)
    cx_d = 194.0
    c.rect("mid_architecture", 156, 134, 76, gy - 134, grad=lin_grad(156, 134, 232, 134, "#EFE6D6", "#B8AEA0"))
    for fi in range(64):
        fx = 160 + ((fi * 37 + (fi // 7) * 13) % 68)
        fy = 140 + ((fi * 19 + (fi // 5) * 11) % 86)
        c.rect("mid_architecture", fx, fy, 3.2, 1.4, "#9A8F80", a=0.28)
    # Octagonal drum + arched clerestory windows
    c.rect("mid_architecture", cx_d - 24, 114, 48, 22, grad=lin_grad(cx_d - 24, 114, cx_d + 24, 114, "#F2E8D8", "#AEA498"))
    for wx in (cx_d - 16, cx_d - 4, cx_d + 8):
        c.arch_win("mid_architecture", wx, 119, 8.0, 12.0, "#383848")
        c.arch_win("lit_night", wx + 1, 120, 6.0, 10.0, "#FFE096", a=0.88)
        c.rect("lit_night", wx + 3.6, 120, 0.8, 10.0, "#383848", a=0.85)
    # Sky-cobalt ribbed Byzantine dome + golden lantern finial + Orthodox cross
    c.path(
        "mid_architecture",
        f"M{_r(cx_d - 26)},116Q{_r(cx_d - 24)},84,{_r(cx_d)},82Q{_r(cx_d + 24)},84,{_r(cx_d + 26)},116Z",
        grad=lin_grad(cx_d - 24, 84, cx_d + 24, 116, "#4A8AD4", "#1F4B88"),
    )
    for ox in (-12, 0, 12):
        c.cable_quad("mid_architecture", cx_d, 82, cx_d + ox * 1.4, 98, cx_d + ox * 1.7, 116, 1.0, "#7CB4EE", steps=8, a=0.45)
    c.rect("mid_architecture", cx_d - 27, 113, 54, 3.6, "#F4EDE0")
    c.rect("mid_architecture", cx_d - 1.2, 68, 2.4, 15, "#E8BA54")
    c.rect("mid_architecture", cx_d - 5.5, 72, 11.0, 2.0, "#E8BA54")
    c.rect("mid_architecture", cx_d - 3.6, 76, 7.2, 1.5, "#E8BA54")
    c.ellipse("lit_night", cx_d, 72, 3.2, 3.2, "#FFF0B4", a=0.55)
    # Lower arched church portal w/ limestone surround & warm iron carriage sconces
    c.arch_win("mid_architecture", cx_d - 14.5, 182.5, 29, 49.5, "#DDD2C0")
    c.arch_win("mid_architecture", cx_d - 11, 186, 22, 46, "#5C3D2E")
    c.rect("mid_architecture", cx_d - 1, 194, 2, 38, "#382218")
    c.ellipse("mid_architecture", cx_d - 3.5, 212, 1.2, 1.2, "#E8BA54")
    c.ellipse("mid_architecture", cx_d + 3.5, 212, 1.2, 1.2, "#E8BA54")
    for sx_c in (cx_d - 20, cx_d + 20):
        c.rect("mid_architecture", sx_c - 1.5, 196, 3.0, 5.2, "#2C2830", rx=0.6)
        c.ellipse("lit_night", sx_c, 198, 2.4, 2.8, "#FFE6A0", a=0.92)
        c.glow_halo(sx_c, 198, 10, "#FFD882", "#E88E3C", 0.34)

    # Hero Left: Aegean Whitewashed Greek TAVERNA / KAFENEIO (x=8..154, y=104..232)
    tx, tw = 8.0, 146.0
    c.rect("mid_architecture", tx, 106, tw, gy - 106, grad=lin_grad(tx, 106, tx + tw, 106, "#F5EFE4", "#D0C6B8"))
    for fi in range(110):
        fx = tx + 4 + ((fi * 41 + (fi // 9) * 17) % int(tw - 10))
        fy = 112 + ((fi * 23 + (fi // 7) * 13) % 112)
        c.rect("mid_architecture", fx, fy, 3.8, 1.5, "#B0A494", a=0.22)
    # Crisp cobalt-blue cornice + geometric Greek meander frieze band (zero fake gibberish text!)
    c.cornice_dentils("mid_architecture", tx, 102, tw, 8.0, "#245CA6", "#4A86CC", "#182E4E")
    c.rect("mid_architecture", tx, 112, tw, 7.6, "#245CA6")
    for gx in range(int(tx) + 6, int(tx + tw) - 8, 14):
        c.rect("mid_architecture", gx, 113.5, 9, 1.5, "#F6F0E4")
        c.rect("mid_architecture", gx, 113.5, 1.5, 4.8, "#F6F0E4")
        c.rect("mid_architecture", gx, 116.8, 6.2, 1.5, "#F6F0E4")
        c.rect("mid_architecture", gx + 7.5, 115.0, 1.5, 3.3, "#F6F0E4")
    # Upper apartment windows w/ cobalt louvered shutters & terracotta flower boxes!
    for wx in (22, 66, 110):
        c.rect("mid_architecture", wx - 7, 130, 6.2, 28, "#2A68B6")
        c.rect("mid_architecture", wx + 22.8, 130, 6.2, 28, "#2A68B6")
        c.rect("mid_architecture", wx, 130, 22, 28, "#2E3444")
        c.rect("lit_night", wx + 1.5, 131.5, 19, 25, "#FFDC8E", a=0.80)
        # Re-assert drapery edges & crisp cross mullions on lit_night!
        c.poly("mid_architecture", [(wx + 1.5, 131.5), (wx + 6, 131.5), (wx + 3, 156.5), (wx + 1.5, 156.5)], "#485E7A", a=0.65)
        c.poly("lit_night", [(wx + 1.5, 131.5), (wx + 5.5, 131.5), (wx + 2.8, 156.5), (wx + 1.5, 156.5)], "#485E7A", a=0.58)
        c.rect("mid_architecture", wx + 10.2, 130, 1.6, 28, "#F4EEE2")
        c.rect("mid_architecture", wx, 143, 22, 1.6, "#F4EEE2")
        c.rect("lit_night", wx + 10.2, 130, 1.6, 28, "#3B3238", a=0.88)
        c.rect("lit_night", wx, 143, 22, 1.6, "#3B3238", a=0.88)
        # Terracotta window box with magenta bougainvillea blossoms
        c.rect("mid_architecture", wx - 2, 157, 26, 4.6, "#B85C40", rx=0.8)
        for bi in range(4):
            c.ellipse("mid_architecture", wx + 3 + bi * 5.6, 155.8, 3.0, 2.2, "#467042")
            c.ellipse("mid_architecture", wx + 4 + bi * 5.4, 154.6, 1.8, 1.6, "#D64E7C" if bi % 2 else "#F07094")

    # Ground-floor Taverna storefront + cobalt/cream scalloped cloth awning + warm backlit interior!
    c.rect("mid_architecture", tx + 8, 178, tw - 16, gy - 178, "#2A2426")
    c.rect("lit_night", tx + 10, 180, tw - 20, gy - 180, "#FFCC74", a=0.78)
    # Recessed interior: copper briki pots, amber ouzo/olive-oil bottles & hanging Edison pendants
    for px_i in range(4):
        bx_p = tx + 18 + px_i * 15
        c.rect("mid_architecture", bx_p, 198, 7, 11, "#C8763C" if px_i % 2 else "#4E8654", rx=1.4)
        c.rect("lit_night", bx_p, 198, 7, 11, "#C8763C" if px_i % 2 else "#386842", a=0.82)
        c.rect("mid_architecture", bx_p + 2, 193, 3, 5, "#D69E54")
    c.rect("mid_architecture", tx + 12, 209, 76, 2.6, "#6B452E")
    c.rect("lit_night", tx + 12, 209, 76, 2.6, "#5B3822", a=0.90)
    # Hanging brass Edison pendants + cords re-asserted cleanly on lit_night!
    for lp_x in (tx + 28, tx + 62, tx + 98, tx + 124):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 10, "#2A2426")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 10, "#382820", a=0.88)
        c.poly("mid_architecture", [(lp_x - 4.5, 190), (lp_x + 4.5, 190), (lp_x + 2.5, 187), (lp_x - 2.5, 187)], "#382C26")
        c.poly("lit_night", [(lp_x - 4.5, 190), (lp_x + 4.5, 190), (lp_x + 2.5, 187), (lp_x - 2.5, 187)], "#38241C", a=0.90)
        c.ellipse("lit_night", lp_x, 191, 3.6, 3.6, "#FFF4C2", a=0.96)
        c.glow_halo(lp_x, 191, 13, "#FFE28E", "#E89242", 0.34)
    # Paneled timber doorway right + warm night glass pane + transom mullions re-asserted on lit_night!
    c.rect("mid_architecture", tx + 104, 180, 26, gy - 180, "#245CA6")
    c.rect("mid_architecture", tx + 108, 186, 18, 22, "#FFE09A", a=0.82)
    c.rect("lit_night", tx + 108, 186, 18, 22, "#FFE296", a=0.90)
    c.rect("lit_night", tx + 116.2, 180, 1.6, 48, "#1E4884", a=0.92)
    c.rect("mid_architecture", tx + 104, 180, 2.0, gy - 180, "#1E4884")
    c.rect("lit_night", tx + 104, 180, 2.0, gy - 180, "#183662", a=0.92)
    c.rect("mid_architecture", tx + 52, 180, 2.4, gy - 180, "#F2ECE0")
    c.rect("lit_night", tx + 52, 180, 2.4, gy - 180, "#382C2E", a=0.90)
    c.rect("lit_night", tx + 10, 210, 94, gy - 210, "#5B3E2E", a=0.58)
    c.scalloped_awning("mid_architecture", tx + 2, 166, tw - 4, 15, 11, "#245CA6", "#F6F0E4", "#182840")


def _draw_right_queens_rowhouse_and_bakery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Queens 2-family weathered red-brick rowhouse (x=706..836, y=104..232)
    rx, rw = 706.0, 130.0
    c.rect("mid_architecture", rx, 104, rw, gy - 104, grad=lin_grad(rx, 104, rx + rw, 104, "#B85C46", "#8A4032"))
    for bi in range(150):
        bx = rx + 3 + ((bi * 37 + (bi // 7) * 13) % int(rw - 9))
        by = 110 + ((bi * 19 + (bi // 9) * 11) % 116)
        c.rect("mid_architecture", bx, by, 5.2, 2.2, "#CE745A" if bi % 3 == 0 else "#6E2E24", a=0.28)
    c.cornice_dentils("mid_architecture", rx, 98, rw, 8.2, "#E4D8C6", "#F6EEE2", "#4E241E")
    # Classic Queens angled bay window + upper flat windows w/ limestone lintels
    for wx in (rx + 14, rx + 54, rx + 94):
        c.rect("mid_architecture", wx - 2, 118, 24, 3.6, "#E8DECE")
        c.rect("mid_architecture", wx + 7.5, 116.4, 5.0, 4.4, "#F4ECE0")
        c.rect("mid_architecture", wx, 121, 20, 30, "#2C303E")
        c.rect("lit_night", wx + 1.5, 122.5, 17, 27, "#FFDC8E", a=0.80)
        c.poly("lit_night", [(wx + 1.5, 122.5), (wx + 5.2, 122.5), (wx + 2.8, 149.5), (wx + 1.5, 149.5)], "#485E7A", a=0.52)
        c.rect("mid_architecture", wx + 9.2, 121, 1.6, 30, "#EFE6D8")
        c.rect("mid_architecture", wx, 135, 20, 1.6, "#EFE6D8")
        c.rect("lit_night", wx + 9.2, 121, 1.6, 30, "#382E34", a=0.90)
        c.rect("lit_night", wx, 135, 20, 1.6, "#382E34", a=0.90)
        c.rect("mid_architecture", wx - 2, 151, 24, 3.2, "#D8CEBE")
    # Ground-floor parlor bay + brownstone stoop w/ black iron handrail + cobalt paneled door
    c.rect("mid_architecture", rx + 10, 168, 52, 40, grad=lin_grad(rx + 10, 168, rx + 62, 168, "#EFE4D4", "#C2B6A4"))
    for bw in (rx + 16, rx + 38):
        c.rect("mid_architecture", bw, 173, 18, 28, "#2A2E3A")
        c.rect("lit_night", bw + 1.4, 174.4, 15.2, 25.2, "#FFD888", a=0.84)
        c.rect("lit_night", bw + 8.4, 174, 1.2, 26, "#362C30", a=0.90)
        c.rect("lit_night", bw, 186, 18, 1.2, "#362C30", a=0.90)
    # Stone stoop steps & doorway
    c.rect("mid_architecture", rx + 78, 170, 32, 44, "#1F4F8C")
    c.arch_win("mid_architecture", rx + 82, 173, 24, 10, "#FFE2A2")
    c.rect("lit_night", rx + 83, 174, 22, 8.5, "#FFE096", a=0.90)
    c.rect("mid_architecture", rx + 93.2, 182, 1.6, 30, "#143866")
    for si in range(4):
        c.rect("mid_architecture", rx + 74 - si * 2, 210 + si * 5.4, 40 + si * 4, 5.2, "#B8AA98" if si % 2 else "#9C9080")
    c.beam("mid_architecture", rx + 75, 200, rx + 68, 226, 1.8, "#24242C")
    c.beam("mid_architecture", rx + 112, 200, rx + 119, 226, 1.8, "#24242C")
    c.rect("mid_architecture", rx + 67, 224, 2.0, 9, "#24242C")
    c.rect("mid_architecture", rx + 118, 224, 2.0, 9, "#24242C")

    # Right Corner: Mediterranean Pastry Bakery (x=836..952, y=114..232)
    bx0, bw0 = 836.0, 116.0
    c.rect("mid_architecture", bx0, 116, bw0, gy - 116, grad=lin_grad(bx0, 116, bx0 + bw0, 116, "#EFE0C4", "#C8B89A"))
    for fi in range(70):
        fx = bx0 + 4 + ((fi * 31 + (fi // 8) * 13) % int(bw0 - 10))
        fy = 122 + ((fi * 17 + (fi // 6) * 11) % 104)
        c.rect("mid_architecture", fx, fy, 3.6, 1.4, "#A69476", a=0.25)
    c.cornice_dentils("mid_architecture", bx0, 110, bw0, 7.6, "#32648E", "#568CB8", "#1E364A")
    for wx in (bx0 + 18, bx0 + 68):
        c.rect("mid_architecture", wx, 130, 26, 28, "#2C3240")
        c.rect("lit_night", wx + 1.5, 131.5, 23, 25, "#FFE092", a=0.78)
        c.rect("lit_night", wx + 12.2, 130, 1.6, 28, "#383034", a=0.90)
        c.rect("lit_night", wx, 143, 26, 1.6, "#383034", a=0.90)
        c.rect("mid_architecture", wx + 12.2, 130, 1.6, 28, "#F4ECE0")
        c.rect("mid_architecture", wx, 143, 26, 1.6, "#F4ECE0")
    # Bakery warm backlit display case w/ crisp door, mullions, baklava trays & pendants!
    c.rect("mid_architecture", bx0 + 8, 178, bw0 - 16, gy - 178, "#2E2420")
    c.rect("lit_night", bx0 + 10, 180, bw0 - 38, gy - 200, "#FFD078", a=0.76)
    for pi in range(4):
        px = bx0 + 19 + pi * 16.5
        c.rect("mid_architecture", px - 7.0, 211.5, 14.0, 2.2, "#B0966C")
        c.ellipse("mid_architecture", px, 209.5, 6.8, 3.6, "#E8A646")
        c.ellipse("mid_architecture", px, 208.0, 4.8, 2.0, "#F6CA70")
        c.ellipse("lit_night", px, 209.5, 6.8, 3.6, "#D88E34", a=0.90)
        c.ellipse("lit_night", px, 208.0, 4.6, 1.8, "#FFE088", a=0.88)
    c.rect("mid_architecture", bx0 + 10, 213.5, bw0 - 38, gy - 213.5, "#6E4A30")
    c.rect("lit_night", bx0 + 10, 213.5, bw0 - 38, gy - 213.5, "#4E3220", a=0.88)
    # Crisp wood storefront vertical mullions & bakery entrance door right!
    c.rect("mid_architecture", bx0 + 42, 180, 2.0, 34, "#EFE6D8")
    c.rect("lit_night", bx0 + 42, 180, 2.0, 34, "#3A2C26", a=0.90)
    c.rect("mid_architecture", bx0 + 82, 180, 24, gy - 180, "#2E70B0")
    c.rect("mid_architecture", bx0 + 86, 186, 16, 24, "#FFE09A", a=0.84)
    c.rect("lit_night", bx0 + 86, 186, 16, 24, "#FFE296", a=0.90)
    c.rect("lit_night", bx0 + 93.2, 180, 1.6, 48, "#1E4C7A", a=0.90)
    for lp_x in (bx0 + 26, bx0 + 58):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 9, "#2A2422")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 9, "#36261E", a=0.90)
        c.poly("mid_architecture", [(lp_x - 4.2, 189), (lp_x + 4.2, 189), (lp_x + 2.4, 186), (lp_x - 2.4, 186)], "#3A2C26")
        c.poly("lit_night", [(lp_x - 4.2, 189), (lp_x + 4.2, 189), (lp_x + 2.4, 186), (lp_x - 2.4, 186)], "#3A261E", a=0.92)
        c.ellipse("lit_night", lp_x, 190, 3.4, 3.4, "#FFF4C2", a=0.95)
        c.glow_halo(lp_x, 190, 12, "#FFE28E", "#E89242", 0.34)
    c.scalloped_awning("mid_architecture", bx0 + 2, 166, bw0 - 4, 15, 9, "#2E70B0", "#F6F0E4", "#182840")


def _draw_promenade_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Granite & bluestone Astoria Park promenade (y=232..320 — zero uniform brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C4BDB2", "#88847E"))
    for jx in range(36, int(PLACE_VB_W), 68):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#6E6A64", a=0.34)
    for jy in (gy + 18, gy + 42, gy + 66):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#74706A", a=0.28)
    for i in range(720):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 19) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#625E5C" if i % 2 else "#B69C82"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.32 if i % 2 else 0.22)

    # Low Astoria Park seawall parapet & wrought-iron railing across the open river bay!
    c.rect("near_street", 236, gy - 12, 468, 13, grad=lin_grad(236, gy - 12, 236, gy + 1, "#D8D0C2", "#9A9288"))
    c.rect("near_street", 234, gy - 14.5, 472, 3.0, "#EFE6D8")
    for rx in range(244, 704, 18):
        c.rect("near_street", rx - 0.8, gy - 25, 1.6, 12, "#242830")
    c.rect("near_street", 236, gy - 26, 468, 2.2, "#242830")
    for bx in (238, 392, 546, 698):
        c.rect("near_street", bx - 4, gy - 28, 8, 15, "#C8C0B2")
        c.rect("near_street", bx - 5, gy - 30, 10, 2.6, "#EFE8DC")

    # Left sidewalk Greek Taverna bistro terrace (tables + cobalt chairs + olive planters!)
    for tx_b in (38, 102):
        c.ellipse("ground_surface", tx_b, gy + 24, 18, 3.0, "#4E4842", a=0.30)
        c.rect("ground_surface", tx_b - 1.2, gy + 10, 2.4, 14, "#242830")
        c.ellipse("ground_surface", tx_b, gy + 10, 13, 3.6, "#F6F2EA")
        c.ellipse("ground_surface", tx_b - 4, gy + 8.6, 2.2, 1.4, "#FFFFFF")
        c.ellipse("ground_surface", tx_b + 4, gy + 8.2, 1.4, 2.2, "#D66040")
        for s_o in (-17, 17):
            cx_c = tx_b + s_o
            c.rect("ground_surface", cx_c - 4.2, gy + 13, 8.4, 2.0, "#245CA6")
            c.rect("ground_surface", cx_c - 3.6, gy + 15, 1.4, 9.0, "#242830")
            c.rect("ground_surface", cx_c + 2.2, gy + 15, 1.4, 9.0, "#242830")
            bx_c = cx_c - 4.0 if s_o < 0 else cx_c + 2.6
            c.rect("ground_surface", bx_c, gy + 4, 1.6, 10.5, "#245CA6")
    # Terracotta olive planters framing the Taverna doorway
    for px_o in (148, 834):
        c.poly("ground_surface", [(px_o - 7, gy + 1), (px_o + 7, gy + 1), (px_o + 5, gy + 12), (px_o - 5, gy + 12)], "#C46240")
        c.rect("ground_surface", px_o - 8, gy - 1, 16, 2.8, "#DC7852")
        c.rect("ground_surface", px_o - 1.2, gy - 14, 2.4, 14, "#5E4636")
        c.ellipse("ground_surface", px_o, gy - 17, 8.8, 6.2, "#5E7C4E")
        c.ellipse("ground_surface", px_o - 2.5, gy - 19, 5.2, 3.6, "#88A86C")

    # Classic Astoria Park white-and-cobalt wooden benches + spoked seafoam bike
    for bx in (312, 578):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#5E5852", a=0.28)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#245CA6")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#F0ECE2")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#1E4C8C")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#262832")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#262832")
    cx, cy = 418.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#C4BDB2")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#82848E", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#4A9E94")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#4A9E94")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#4A9E94")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)

    # Warm curved-neck Astoria Park streetlamps strictly clear of windows & Hell Gate towers!
    for lx in (238, 392, 546, 698):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#242832")
        c.rect("near_street", lx - 5.2, 160, 10.4, 2.2, "#242832")
        c.ellipse("near_street", lx, 155, 4.2, 4.6, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.8, 5.2, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 17, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)

    # Two sculpted olive-gold autumn London plane trees strictly flanking the open vista!
    c.botanical_tree(240, gy + 2, 100, 23, 19, "#464E34", "#7E843C", "#C29C46", "#E2C058", "#44342E", "#6E584A", seed=27, bounce_glow=True)
    c.botanical_tree(694, gy + 2, 106, 26, 21, "#54362C", "#9E4E38", "#D67A44", "#F0AA56", "#44342E", "#6E5448", seed=43, bounce_glow=True)
    for li in range(88):
        ang = li * 2.39996
        base = 244 if li < 44 else 694
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.8),
            gy + 16 + math.sin(ang) * 10.0,
            2.2,
            1.3,
            "#C44A36" if li % 3 == 0 else "#DC923A" if li % 3 == 1 else "#E4B650",
            a=0.82,
        )


def build_astoria() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/queens/astoria",
        "Astoria",
        "Hell Gate Bridge · East River · Greek Taverna · Astoria Park",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_hell_gate(c)
    _draw_east_river_and_tugboat(c)
    _draw_left_greek_taverna_and_dome(c)
    _draw_right_queens_rowhouse_and_bakery(c)
    _draw_promenade_and_props(c)
    return c.to_scene_dict()
