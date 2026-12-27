"""#215 Australia · Sydney · Circular Quay — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Circular Quay Ferry Wharves & The Rocks:
  - Luminous Tasman harbour dusk sky w/ cirrus, cumulus, crescent moon &
    Random(21502) starfield
  - Distinct waterfront station composition from #213 au/sydney:
      • Centerpiece CIRCULAR QUAY WHARF 3–5 ferry terminal with sleek curved
        green-glass canopy roofs, golden arrival boards, timber ferry piers
        & moored green-and-gold Sydney Ferry
      • Elevated CAHILL EXPRESSWAY concrete viaduct carrying a silver-and-
        orange Sydney Trains Waratah double-deck commuter train!
      • Left: Warm heritage ochre-sandstone THE ROCKS Victorian terrace pubs
        with wrought-iron lace balconies & festoon café umbrellas
      • Right: Gleaming glass Circular Quay / AMP / Gateway CBD towers &
        blooming purple JACARANDA canopy!
  - Weathered pale granite & bluestone harbour quay promenade with bollards,
    streetlamps & sapphire ferry reflections
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_rocks_terrace(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#C9AB84", "#987C58"))
    for ry in range(int(top_y + 10), int(gy - 46), 8):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.85, "#6E583A", a=0.28)
    c.rect("mid_architecture", x - 3, top_y - 4.0, w + 6, 4.8, "#8A6F4E")
    for dx in range(int(x + 4), int(x + w - 4), 10):
        c.rect("mid_architecture", dx, top_y + 1.0, 4.2, 2.2, "#5E4A34", a=0.65)
    for ci in range(3):
        wx = x + 14 + ci * ((w - 28 - 30) / 2.0)
        wy = top_y + 18
        c.rect("mid_architecture", wx, wy, 30, 26, "#242022")
        c.rect("lit_night", wx + 2, wy + 2, 26, 22, "#FFE29C" if ci % 2 == 0 else "#FFD278", a=0.78)
        c.rect("mid_architecture", wx + 14.3, wy, 1.4, 26, "#4A3A30")
        c.rect("lit_night", wx + 14.3, wy, 1.4, 26, "#3A2E26", a=0.82)
    # Ornate dark-green Sydney wrought-iron lacework veranda balcony!
    by = top_y + 52
    c.rect("mid_architecture", x - 2, by, w + 4, 2.6, "#21463A")
    c.rect("mid_architecture", x - 2, by + 13, w + 4, 2.2, "#21463A")
    for rx in range(int(x + 4), int(x + w - 2), 9):
        c.rect("mid_architecture", rx, by, 1.2, 13.5, "#21463A")
        c.ellipse("mid_architecture", rx + 4.0, by + 6.5, 2.2, 2.2, "#21463A", a=0.72)
    # Ground-floor heritage Rocks pub & espresso bar
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#241C1A")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#F8C87A", a=0.68)
    for pi_l in (x + w * 0.30, x + w * 0.50, x + w * 0.70):
        c.rect("lit_night", pi_l - 0.5, gy - 40, 1.0, 9.0, "#3E2C22", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 30, 2.6, 2.2, "#FFF6D4", a=0.92)
    c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 8.0, 6, "#1E5642", "#FAF2DE", "#231B19")
    # Painted heritage Rocks pub blade sign (crisp Day & Night!)
    bsx_r = x + w - 4 if x < 400 else x - 11
    c.rect("mid_architecture", bsx_r, top_y + 22, 15, 24, "#1E4238")
    c.rect("mid_architecture", bsx_r + 2, top_y + 24, 11, 20, "#F4E8CA")
    c.ellipse("mid_architecture", bsx_r + 7.5, top_y + 34, 3.0, 3.0, "#B83B32")
    c.rect("lit_night", bsx_r + 2, top_y + 24, 11, 20, "#FFE4A2", a=0.86)
    c.ellipse("lit_night", bsx_r + 7.5, top_y + 34, 3.0, 3.0, "#B83B32", a=0.92)
    # Pub chalkboard easel & sandstone corner planter
    ex = x + w - 34
    c.poly("near_street", [(ex - 5, gy), (ex, gy - 13), (ex + 5, gy)], "#2E2B2A")
    c.rect("near_street", ex - 3.6, gy - 10.5, 7.2, 6.2, "#38443C")
    c.rect("near_street", ex - 2.4, gy - 9.0, 4.8, 0.9, "#F6EEDB", a=0.82)


def _draw_jacaranda(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    c.path("near_street", f"M{x - 3.8},{gy}Q{x + lean * 0.4 - 1.8},{gy - h * 0.54},{tx - 1.6},{ty + 8}L{tx + 1.6},{ty + 8}Q{x + lean * 0.4 + 1.8},{gy - h * 0.54},{x + 3.8},{gy}Z", "#524136")
    cols = ["#5C448C", "#785EA8", "#967EC8", "#B49CE0"]
    for ox, oy, rx, ry, col in [(-18, 2, 16, 8.2, cols[0]), (18, 2, 16, 8.2, cols[1]), (-4, -12, 20, 9.4, cols[2]), (8, -4, 17, 8.4, cols[1]), (0, -20, 14, 7.4, cols[3])]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng = random.Random(seed)
    for _ in range(52):
        c.ellipse("near_street", tx + rng.uniform(-30, 30), ty + rng.uniform(-26, 8), rng.uniform(1.8, 3.2), rng.uniform(1.2, 2.0), cols[3] if rng.random() < 0.55 else cols[1], a=0.88)


def _draw_sky_and_circular_quay(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 38
    # Luminous Tasman harbour dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#162656", "#F2A282", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, water_top - 38, grad=lin_grad(0, 42, 0, water_top + 6, "#7A6294", "#FFE8C8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 164, 164, grad=rad_grad(480, 120, 164, "#FFF8E4", "#EC8A6E", 0.36, 0.0))
    c.cirrus_streak(186, 22, 210, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E0D6F0", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#423B6E", "#B47896", "#FFE8C8", a=0.36, seed=215)
    c.cumulus_bank(748, 46, 156, 12, "#3C3566", "#AA7090", "#FADDC2", a=0.36, seed=53)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21502)
    for i in range(60):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Gleaming Circular Quay CBD glass towers & AMP stepped silhouette on east bank!
    for tx, tw, th, col in [
        (214, 34, 96, "#344A6C"), (254, 30, 114, "#2A3E60"), (292, 36, 82, "#405678"),
        (634, 38, 122, "#2D4266"), (678, 34, 108, "#3B5276"), (718, 36, 94, "#263858"),
    ]:
        c.rect("far_horizon", tx, water_top - th, tw, th, col, a=0.92)
        c.rect("far_horizon", tx + 4, water_top - th - 6, tw - 8, 6, "#20304C")
        for wr in range(2, int(th // 9)):
            for wc in range(3):
                if (tx + wr * 7 + wc * 13) % 3 != 0:
                    c.rect("lit_night", tx + 4 + wc * ((tw - 8) / 3.0), water_top - wr * 8.5, 5.2, 3.0, "#FFE2A2" if (wr + wc) % 2 else "#B8EEFF", a=0.60)

    # Shimmering Circular Quay harbour water
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 42, grad=lin_grad(0, water_top, 0, gy + 2, "#133C60", "#1E6086"))
    rng_w = random.Random(21599)
    for _ in range(32):
        c.wave_glint("mid_water", rng_w.uniform(180, 780), water_top + rng_w.uniform(3, 33), rng_w.uniform(18, 46), 1.3, "#FFF0D0" if abs(_ - 16) < 8 else "#A2DCF2", 0.36)

    # Elevated Cahill Expressway concrete viaduct & silver/orange double-deck Waratah train!
    vy = water_top - 48
    c.rect("mid_landmark", 184, vy, 592, 10, "#9E9B94")
    c.rect("mid_landmark", 184, vy + 7.5, 592, 2.5, "#6E6A64")
    for px_v in (240, 356, 480, 604, 720):
        c.rect("mid_landmark", px_v - 4.5, vy + 10, 9.0, 42, "#7C7972")
    # Silver & orange Sydney Trains Waratah double-deck commuter train!
    tx_tr = 412.0
    for ci in range(3):
        cx_c = tx_tr + ci * 56
        c.rect("mid_landmark", cx_c, vy - 13.5, 52, 13.5, "#CFD6DE")
        c.rect("mid_landmark", cx_c, vy - 4.0, 52, 2.4, "#E86E2C")
        for wr_t in (vy - 11.4, vy - 7.0):
            for wi_t in range(5):
                c.rect("mid_landmark", cx_c + 4 + wi_t * 9.0, wr_t, 6.4, 2.8, "#283442")
                c.rect("lit_night", cx_c + 4.4 + wi_t * 9.0, wr_t + 0.3, 5.6, 2.2, "#FFE8A8", a=0.80)

    # Centerpiece Circular Quay Wharf 3–5 ferry canopies & amber arrival boards!
    for wcx, label_col in [(336, "#F2B638"), (480, "#2E8A94"), (624, "#E86E2C")]:
        c.rect("mid_landmark", wcx - 48, water_top - 22, 96, 26, "#2A3642")
        c.rect("lit_night", wcx - 42, water_top - 18, 84, 18, "#FFE2A2", a=0.62)
        c.path("mid_landmark", f"M{wcx - 56},{water_top - 22}Q{wcx},{water_top - 34},{wcx + 56},{water_top - 22}Z", "#26685C")
        c.rect("mid_landmark", wcx - 18, water_top - 21, 36, 4.2, label_col)
    # Moored green-and-gold Sydney Ferry tucked along Wharf 4
    fx, fy = 480.0, water_top + 18.0
    c.ellipse("mid_water", fx, fy + 6.5, 44, 3.8, "#0E2844", a=0.52)
    c.path("mid_water", f"M{fx - 38},{fy - 5}Q{fx},{fy + 5},{fx + 38},{fy - 5}L{fx + 32},{fy + 2.5}Q{fx},{fy + 5},{fx - 32},{fy + 2.5}Z", "#1D5E44")
    c.rect("mid_water", fx - 32, fy - 4, 64, 2.2, "#F0BA38")
    c.rect("mid_water", fx - 26, fy - 12.5, 52, 8.2, "#F4F0E4")
    for wi in range(7):
        c.rect("mid_water", fx - 22 + wi * 6.8, fy - 10.5, 4.2, 3.6, "#283644")
        c.rect("lit_night", fx - 21.6 + wi * 6.8, fy - 10.1, 3.4, 2.8, "#FFE29A", a=0.88)

    # Flanking sandstone Rocks heritage pub (left) & blooming purple Jacaranda corner (right)!
    _draw_rocks_terrace(c, 8, 178, 92)
    _draw_rocks_terrace(c, 774, 178, 92)
    _draw_jacaranda(c, 212, gy, 92, 12, 21511)
    _draw_jacaranda(c, 748, gy, 94, -12, 21512)

    # Quay promenade balustrade, heritage green globe lamps & benches
    c.rect("near_street", 186, gy - 14, 588, 2.0, "#2E3A42")
    for rx_p in range(202, 770, 26):
        c.rect("near_street", rx_p, gy - 14, 1.8, 14, "#263138")
    for lx_p in (276, 412, 548, 684):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#263230")
        c.rect("near_street", lx_p - 1.5, gy - 40, 3.0, 36, "#2E3D3A")
        c.ellipse("lit_night", lx_p, gy - 42, 4.0, 4.0, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 42, 14, "#FFE69C", "#E89834", 0.32)

    # Pale granite & bluestone Circular Quay harbourfront promenade dusted w/ jacaranda petals!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B4A898", "#84786A"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 7.0, "#C4B8A4", a=0.92)
    for ry in (gy + 22, gy + 42, gy + 64):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#52483E", a=0.38)
    for sx_p in range(0, int(PLACE_VB_W), 62):
        c.rect("ground_surface", sx_p, gy + 7.0, 1.0, 81.0, "#52483E", a=0.25)
    rng = random.Random(215)
    for gi in range(790):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 8, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F8F0E2" if gi % 2 else "#423A30", a=0.24)
    # Fallen purple jacaranda blossom scatter beside left & right trees!
    for _ in range(52):
        px_j = rng.uniform(160, 290) if rng.random() < 0.5 else rng.uniform(670, 800)
        c.ellipse("ground_surface", px_j, rng.uniform(gy + 8, gy + 54), 2.2, 1.25, "#9C84D4", a=0.80)
    for lx_p in (98, 276, 412, 548, 684, 862):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE2A2", "#84786A", 0.24, 0.0))


def build_circular_quay() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "au/sydney/circular_quay",
        "Circular Quay",
        "Ferry Wharves · Cahill Viaduct · The Rocks · Jacaranda",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_circular_quay(c)
    return c.to_scene_dict()
