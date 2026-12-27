"""#213 Australia · Sydney — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Sydney Harbour Bridge & Opera House:
  - Luminous Tasman twilight sky shifting cerulean-indigo -> coral-rose ->
    golden peach with cumulus, crescent moon & Random(21302) starfield
  - Iconic centerpiece SYDNEY HARBOUR BRIDGE ("The Coathanger"):
      • Twin monumental pale-granite Art Deco stone pylons w/ arched
        openings & subtle horizontal masonry courses
      • Sweeping parabolic upper & lower steel arch chords connected by
        crisp riveted X-braced truss diagonals & vertical hanger cables
      • Horizontal deck span carrying subtle glowing commuter lights
  - Right: Unmistakable overlapping ivory sail shells of SYDNEY OPERA HOUSE
    on Bennelong Point pink-granite podium reflecting warmly in the bay!
  - Classic green-and-gold double-decker SYDNEY FERRY cruising past
    Kirribilli & sandstone waterfront balustrade with fig trees & bollards
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_harbour_bridge(c: PlaceSceneCanvas, x0: float, x1: float, water_top: float) -> None:
    span = x1 - x0
    mx = (x0 + x1) * 0.5
    deck_y = water_top - 34
    # Twin monumental pale-granite Art Deco harbour pylons
    for px in (x0, x1):
        c.rect("mid_landmark", px - 18, deck_y - 46, 36, 82, grad=lin_grad(px - 18, deck_y - 46, px + 18, water_top + 2, "#D2CBC0", "#9A948A"))
        c.rect("mid_landmark", px - 20, deck_y - 48, 40, 4.0, "#E4DDD2")
        for ry in range(int(deck_y - 38), int(water_top), 10):
            c.rect("mid_landmark", px - 17, ry, 34, 0.85, "#6E6860", a=0.25)
        for ay_p in (deck_y - 34, deck_y - 16):
            c.rect("mid_landmark", px - 6, ay_p, 12, 14, "#3A4456")
            c.ellipse("mid_landmark", px, ay_p, 6, 4.5, "#3A4456")
        # Subtle pylon aviation beacon
        c.ellipse("lit_night", px, deck_y - 51, 1.8, 1.8, "#FF7E7E", a=0.92)
    # Horizontal steel bridge roadway deck + anchored approach spans past pylons!
    c.rect("mid_landmark", 0, deck_y, x0 - 18, 4.4, "#3A4756")
    c.rect("mid_landmark", x1 + 18, deck_y, 26, 4.4, "#3A4756")
    for ax_v in range(28, int(x0 - 24), 38):
        c.rect("mid_landmark", ax_v - 3.0, deck_y + 4.4, 6.0, water_top - deck_y, "#4B5868", a=0.72)
    c.rect("mid_landmark", x0 - 18, deck_y, span + 36, 5.2, "#465464")
    c.rect("mid_landmark", x0 - 18, deck_y, span + 36, 1.6, "#889AAA")
    for lx in range(int(x0 + 18), int(x1 - 12), 24):
        c.ellipse("lit_night", lx, deck_y - 1.2, 1.4, 1.2, "#FFE8A8", a=0.86)
    # Parabolic upper & lower steel arch chords + riveted web verticals & diagonals!
    steps = 22
    def _upper_y(t: float) -> float:
        return deck_y - 14 - 72.0 * (4.0 * t * (1.0 - t))
    def _lower_y(t: float) -> float:
        return deck_y + 10 - 80.0 * (4.0 * t * (1.0 - t))
    for i in range(steps):
        t0, t1 = i / float(steps), (i + 1) / float(steps)
        ax0, ax1 = x0 + 18 + t0 * (span - 36), x0 + 18 + t1 * (span - 36)
        u0, u1 = _upper_y(t0), _upper_y(t1)
        l0, l1 = _lower_y(t0), _lower_y(t1)
        c.poly("mid_landmark", [(ax0, u0 - 1.8), (ax1, u1 - 1.8), (ax1, u1 + 1.8), (ax0, u0 + 1.8)], "#687A8E")
        c.poly("mid_landmark", [(ax0, l0 - 2.2), (ax1, l1 - 2.2), (ax1, l1 + 2.2), (ax0, l0 + 2.2)], "#4C5E72")
        # Vertical steel truss strut & diagonal web bracing
        c.rect("mid_landmark", ax0 - 0.7, min(u0, l0), 1.4, abs(l0 - u0), "#5A6D80")
        c.poly("mid_landmark", [(ax0, u0), (ax0 + 1.4, u0), (ax1, l1), (ax1 - 1.4, l1)], "#5A6D80", a=0.82)
        c.poly("mid_landmark", [(ax0, l0), (ax0 + 1.4, l0), (ax1, u1), (ax1 - 1.4, u1)], "#4D6072", a=0.72)
        # Vertical hanger suspenders supporting deck beneath lower arch
        if l0 < deck_y:
            c.rect("mid_landmark", ax0 - 0.55, l0, 1.1, deck_y - l0, "#6E8094", a=0.82)
    # Soft arched shadow reflection rippling in Sydney Harbour
    c.ellipse("mid_water", mx, water_top + 16, span * 0.38, 12, grad=rad_grad(mx, water_top + 16, span * 0.38, "#30587A", "#143858", 0.36, 0.0))


def _draw_opera_house(c: PlaceSceneCanvas, x: float, base_y: float) -> None:
    # Warm pink-granite Bennelong Point podium terrace + waterfront glass foyer
    c.rect("mid_architecture", x - 12, base_y - 10, 198, 12, "#C8B8AA")
    c.rect("mid_architecture", x - 14, base_y - 12, 202, 2.8, "#E4D8CC")
    for gi in range(6):
        c.rect("lit_night", x + 16 + gi * 26, base_y - 8, 16, 6.0, "#FFE2A0", a=0.68)
    # Unmistakable overlapping ivory curved sail shells of Sydney Opera House!
    sails = [
        (x + 2, 46, 30, "#DDE2E8"),
        (x + 26, 70, 44, "#F4F5F6"),
        (x + 56, 86, 52, "#FFFFFF"),
        (x + 92, 66, 40, "#EAECEF"),
        (x + 120, 52, 34, "#FAFBFB"),
        (x + 148, 38, 28, "#D8DEE6"),
    ]
    for sx, sh, sw, col in sails:
        c.path(
            "mid_architecture",
            f"M{_r(sx)},{_r(base_y - 11)}Q{_r(sx + sw * 0.25)},{_r(base_y - 11 - sh * 0.72)},{_r(sx + sw)},{_r(base_y - 11 - sh)}"
            f"Q{_r(sx + sw * 0.78)},{_r(base_y - 11 - sh * 0.34)},{_r(sx + sw * 0.88)},{_r(base_y - 11)}Z",
            col,
        )
        # Fine Opera House ceramic rib fan seams along sunlit sail shells
        for rf in (0.28, 0.50):
            c.path(
                "mid_architecture",
                f"M{_r(sx + sw * rf * 0.45)},{_r(base_y - 11)}Q{_r(sx + sw * (0.25 + rf * 0.35))},{_r(base_y - 11 - sh * 0.62)},{_r(sx + sw)},{_r(base_y - 11 - sh)}"
                f"Q{_r(sx + sw * (0.28 + rf * 0.35))},{_r(base_y - 11 - sh * 0.60)},{_r(sx + sw * rf * 0.45 + 1.1)},{_r(base_y - 11)}Z",
                "#CBD3DC",
                a=0.45,
            )
        # Subtle shadowed concave glass curtain-wall mouth facing harbour
        c.path(
            "mid_architecture",
            f"M{_r(sx + sw * 0.62)},{_r(base_y - 11)}Q{_r(sx + sw * 0.72)},{_r(base_y - 11 - sh * 0.38)},{_r(sx + sw)},{_r(base_y - 11 - sh)}"
            f"Q{_r(sx + sw * 0.84)},{_r(base_y - 11 - sh * 0.28)},{_r(sx + sw * 0.90)},{_r(base_y - 11)}Z",
            "#3B4B5C",
            a=0.58,
        )
        c.path(
            "lit_night",
            f"M{_r(sx + sw * 0.66)},{_r(base_y - 11)}Q{_r(sx + sw * 0.74)},{_r(base_y - 11 - sh * 0.28)},{_r(sx + sw * 0.90)},{_r(base_y - 11 - sh * 0.56)}"
            f"L{_r(sx + sw * 0.86)},{_r(base_y - 11)}Z",
            "#FFE09A",
            a=0.56,
        )
    # Soft warm golden reflection beneath Opera House sails
    c.ellipse("mid_water", x + 88, base_y + 16, 76, 12, grad=rad_grad(x + 88, base_y + 16, 76, "#FFF2CE", "#163E62", 0.32, 0.0))


def _draw_sydney_ferry(c: PlaceSceneCanvas, cx: float, wy: float) -> None:
    # Classic iconic green-and-gold double-decker Sydney Harbour Ferry!
    c.ellipse("mid_water", cx, wy + 7.5, 48, 4.2, "#0E2844", a=0.52)
    c.path("mid_water", f"M{cx - 42},{wy - 6}Q{cx},{wy + 6},{cx + 42},{wy - 6}L{cx + 36},{wy + 3}Q{cx},{wy + 6},{cx - 36},{wy + 3}Z", "#1D5E44")
    c.rect("mid_water", cx - 34, wy - 4.5, 68, 2.4, "#F0BA38")
    # Cream lower & upper passenger decks w/ glowing warm window ribbon
    c.rect("mid_water", cx - 30, wy - 14.5, 60, 8.8, "#F4F0E4")
    c.rect("mid_water", cx - 24, wy - 22.0, 48, 7.2, "#FAF7EE")
    c.rect("mid_water", cx - 26, wy - 23.2, 52, 2.0, "#1D5E44")
    for wy_f, ww_f, n_w in [(wy - 12.5, 50, 8), (wy - 20.0, 40, 6)]:
        for wi in range(n_w):
            wx_f = cx - ww_f * 0.5 + wi * (ww_f / n_w) + 1.0
            c.rect("mid_water", wx_f, wy_f, 4.4, 3.8, "#283644")
            c.rect("lit_night", wx_f + 0.4, wy_f + 0.4, 3.6, 3.0, "#FFE29A", a=0.88)
    c.wave_glint("mid_water", cx - 50, wy + 4, 22, 1.4, "#E8F6FF", 0.42)


def _draw_sky_and_sydney(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 44
    # Luminous Tasman twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#142654", "#F2A282", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, water_top - 38, grad=lin_grad(0, 42, 0, water_top + 6, "#7A6294", "#FFE8C8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 166, 166, grad=rad_grad(480, 120, 166, "#FFF8E4", "#EC8A6E", 0.36, 0.0))
    c.cirrus_streak(186, 22, 212, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E0D6F0", 0.26)
    c.cumulus_bank(216, 48, 152, 12, "#423B6E", "#B47896", "#FFE8C8", a=0.36, seed=213)
    c.cumulus_bank(748, 46, 156, 12, "#3C3566", "#AA7090", "#FADDC2", a=0.36, seed=41)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21302)
    for i in range(62):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Distant North Shore & Kirribilli sandstone headlands + subtle skyline
    c.path("far_horizon", f"M0,{water_top + 2}Q120,{water_top - 24},240,{water_top - 14}Q360,{water_top - 28},460,{water_top - 12}L460,{water_top + 2}Z", "#3B4C6A")
    for tx, tw, th in [(28, 30, 62), (66, 26, 78), (98, 32, 54), (866, 32, 92), (904, 34, 72)]:
        c.rect("far_horizon", tx, water_top - th, tw, th, "#344666", a=0.90)
        for wr in range(2, int(th // 10)):
            for wc in range(2):
                if (tx + wr * 7 + wc * 11) % 3 != 0:
                    c.rect("lit_night", tx + 5 + wc * (tw - 16), water_top - wr * 9, 5.4, 3.2, "#FFE2A2", a=0.60)

    # Shimmering sapphire-teal Sydney Harbour waters!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 48, grad=lin_grad(0, water_top, 0, gy + 2, "#133C60", "#1E6086"))
    rng_w = random.Random(21399)
    for _ in range(36):
        wx_g = rng_w.uniform(24, 936)
        wy_g = water_top + rng_w.uniform(4, 38)
        c.wave_glint("mid_water", wx_g, wy_g, rng_w.uniform(18, 48), 1.3, "#FFF0D0" if 420 < wx_g < 760 else "#A2DCF2", 0.36)

    # Centerpiece Sydney Harbour Bridge + Opera House sails!
    _draw_harbour_bridge(c, 168.0, 560.0, water_top + 2.0)
    _draw_opera_house(c, 646.0, water_top + 3.0)

    # Classic green-and-gold Sydney Harbour Ferry + distant white harbour sailboat!
    _draw_sydney_ferry(c, 396.0, water_top + 24.0)
    sbx, sby = 594.0, water_top + 18.0
    c.path("mid_water", f"M{sbx - 10},{sby}Q{sbx},{sby + 4},{sbx + 12},{sby}Z", "#F4F6F8")
    c.poly("mid_water", [(sbx, sby - 2), (sbx, sby - 26), (sbx + 10, sby - 3)], "#FAFBFD")
    c.poly("mid_water", [(sbx - 1.2, sby - 2), (sbx - 1.2, sby - 20), (sbx - 8, sby - 2)], "#E6EDF4")
    c.wave_glint("mid_water", sbx - 12, sby + 3, 12, 1.1, "#FFF0D0", 0.36)
    # Framing sculptural coastal Moreton Bay fig trees flanking sandstone edge
    for fx_t, lean_f, seed_f in [(34, 14, 21311), (926, -14, 21312)]:
        tx_f, ty_f = fx_t + lean_f, gy - 76
        c.path("near_street", f"M{fx_t - 4.2},{gy}Q{fx_t + lean_f * 0.4 - 2},{gy - 40},{tx_f - 1.8},{ty_f + 8}L{tx_f + 1.8},{ty_f + 8}Q{fx_t + lean_f * 0.4 + 2},{gy - 40},{fx_t + 4.2},{gy}Z", "#4D3E34")
        for ox, oy, rx, ry, col in [(-18, 2, 16, 8.2, "#24583D"), (18, 2, 16, 8.2, "#2F6B46"), (-4, -12, 20, 9.2, "#3E7E52"), (8, -4, 16, 8.2, "#2F6B46"), (0, -20, 14, 7.2, "#599A62")]:
            c.ellipse("near_street", tx_f + ox, ty_f + oy, rx, ry, col)
        rng_f = random.Random(seed_f)
        for _ in range(44):
            c.ellipse("near_street", tx_f + rng_f.uniform(-30, 30), ty_f + rng_f.uniform(-24, 8), rng_f.uniform(1.8, 3.2), rng_f.uniform(1.2, 2.0), "#599A62" if rng_f.random() < 0.55 else "#26583E", a=0.86)

    # Cast-iron harbourfront balustrade, sandstone coping & warm heritage pier lamps!
    c.rect("near_street", 0, gy - 16, PLACE_VB_W, 2.2, "#323C46")
    c.rect("near_street", 0, gy - 9.0, PLACE_VB_W, 1.4, "#323C46")
    for rx_p in range(14, int(PLACE_VB_W), 26):
        c.rect("near_street", rx_p, gy - 16, 2.0, 16, "#2A333C")
    for lx_p in (98, 286, 480, 674, 862):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#283038")
        c.rect("near_street", lx_p - 1.6, gy - 42, 3.2, 38, "#313B44")
        c.ellipse("lit_night", lx_p, gy - 44, 4.2, 4.2, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 44, 15, "#FFE69C", "#E89834", 0.32)
    # Charming waterfront timber benches & coastal planters
    for bx_s in (192, 384, 578, 768):
        c.rect("near_street", bx_s - 15, gy - 7.5, 30, 2.4, "#8E6440")
        c.rect("near_street", bx_s - 12, gy - 5.1, 2.2, 5.1, "#32383E")
        c.rect("near_street", bx_s + 9.8, gy - 5.1, 2.2, 5.1, "#32383E")
    for px_s in (148, 236, 338, 428, 532, 622, 722, 814):
        c.rect("near_street", px_s - 4.8, gy - 8.2, 9.6, 8.2, "#C4B4A0")
        c.rect("near_street", px_s - 5.6, gy - 9.4, 11.2, 1.8, "#DDD0BE")
        c.ellipse("near_street", px_s, gy - 12.6, 7.2, 4.8, "#2C6B4B")
        for bl_s in (-2.6, 0.2, 2.8):
            c.ellipse("near_street", px_s + bl_s, gy - 14.5 + abs(bl_s) * 0.2, 1.9, 1.8, "#8A94D8")

    # Warm Sydney sandstone-and-granite harbourside boardwalk!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B8AA96", "#887A68"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 7.5, "#C8B8A2", a=0.92)
    for ry in (gy + 22, gy + 42, gy + 64):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#544A3E", a=0.38)
    for r_i, (ry0, ry1) in enumerate([(gy + 7.5, gy + 22), (gy + 22, gy + 42), (gy + 42, gy + 64), (gy + 64, gy + 88)]):
        off_s = (r_i % 2) * 32
        for sx_p in range(off_s, int(PLACE_VB_W), 64):
            c.rect("ground_surface", sx_p, ry0, 1.1, ry1 - ry0, "#544A3E", a=0.25)
    rng = random.Random(213)
    for gi in range(790):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 8, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F8F0E2" if gi % 2 else "#423A30", a=0.24)
    for lx_p in (98, 286, 480, 674, 862):
        c.ellipse("ground_surface", lx_p, gy + 22, 50, 12, grad=rad_grad(lx_p, gy + 22, 50, "#FFE2A2", "#887A68", 0.24, 0.0))


def build_sydney() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "au/sydney",
        "Sydney",
        "Harbour Bridge · Opera House · Green-Gold Ferry · Sandstone",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_sydney(c)
    return c.to_scene_dict()
