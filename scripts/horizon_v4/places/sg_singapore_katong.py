"""#205 Singapore · Katong — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Joo Chiat Road Peranakan Shophouses:
  - Warm equatorial twilight sky shifting indigo-violet -> coral-peach ->
    pale golden dusk with cirrus, cumulus, crescent moon & Random(20502) stars
  - Continuous row of FIVE unmistakable jewel-pastel Straits-Chinese
    Peranakan shophouses along Joo Chiat Road:
      • Alternating mint-jade, coral-blush, buttercup-ochre, periwinkle-sky
        & bougainvillea-rose lime-plaster facades
      • Ornate scalloped cornice pediments, pilasters, glazed majolica
        floral dado tiles & pitched terracotta barrel-tile roofs
      • Contrasting louvered French timber shutters, shaded five-foot way
        (kaki lima) arcade arches & crimson pintu pagar swinging half-doors
      • Glowing kopi-tiam & Nonya kueh shopfronts with red silk lanterns &
        hanging brass pendants
  - Crooked pale-bark frangipani trees, cascading bougainvillea, sidewalk
    marble kopi tables, heritage green streetlamps & checkered five-foot
    way ceramic floor tiles
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_peranakan_shophouse(
    c: PlaceSceneCanvas,
    x: float,
    w: float,
    top_y: float,
    wall_top_col: str,
    wall_bot_col: str,
    shutter_col: str,
    trim_col: str,
    tile_col: str,
    has_lantern: bool,
    idx: int,
) -> None:
    gy = c.ground_y
    arcade_top = gy - 48
    # Main two-story pastel lime-plaster shophouse wall
    c.rect(
        "mid_architecture",
        x,
        top_y,
        w,
        gy - top_y,
        grad=lin_grad(x, top_y, x, gy, wall_top_col, wall_bot_col),
    )
    # Pitched terracotta barrel-tile hip roof peaking slightly above parapet
    c.poly(
        "mid_architecture",
        [(x - 2, top_y + 1), (x + 12, top_y - 16), (x + w - 12, top_y - 16), (x + w + 2, top_y + 1)],
        "#A3523B",
    )
    for rx_t in range(int(x + 8), int(x + w - 6), 8):
        c.rect("mid_architecture", rx_t, top_y - 14, 1.3, 14, "#6B3022", a=0.45)
    # Ornate scalloped Straits-Chinese plaster cornice pediment crest!
    cx_p = x + w * 0.5
    c.rect("mid_architecture", x - 1.5, top_y - 3, w + 3, 5.2, trim_col)
    c.path(
        "mid_architecture",
        f"M{_r(cx_p - 26)},{_r(top_y - 2)}Q{_r(cx_p - 18)},{_r(top_y - 11)},{_r(cx_p - 10)},{_r(top_y - 9)}Q{_r(cx_p)},{_r(top_y - 22)},{_r(cx_p + 10)},{_r(top_y - 9)}Q{_r(cx_p + 18)},{_r(top_y - 11)},{_r(cx_p + 26)},{_r(top_y - 2)}Z",
        trim_col,
    )
    c.ellipse("mid_architecture", cx_p, top_y - 9.5, 4.2, 4.2, tile_col)
    c.ellipse("mid_architecture", cx_p, top_y - 9.5, 1.8, 1.8, "#FAF4E4")
    # Decorative frieze dentils under cornice
    for dx in range(int(x + 4), int(x + w - 4), 9):
        c.rect("mid_architecture", dx, top_y + 2.4, 4.2, 2.2, trim_col, a=0.80)
    # Fluted pastel plaster pilasters framing shophouse bays
    for px_p in (x + 2.5, x + w - 9.5):
        c.rect("mid_architecture", px_p, top_y + 3, 7.0, arcade_top - top_y - 3, trim_col, a=0.90)
        c.rect("mid_architecture", px_p - 1.2, top_y + 3, 9.4, 3.6, trim_col)
        c.rect("mid_architecture", px_p + 2.2, top_y + 8, 1.0, arcade_top - top_y - 12, wall_bot_col, a=0.35)
        c.rect("mid_architecture", px_p + 4.2, top_y + 8, 1.0, arcade_top - top_y - 12, wall_bot_col, a=0.35)
    # Upper paired arched louvered French windows + glazed majolica floral tile panels!
    win_cols = 2
    win_w = 28.0
    gap = (w - 34.0 - win_cols * win_w)
    for wi in range(win_cols):
        wx = x + 17.0 + wi * (win_w + gap)
        wy = top_y + 19.0
        # Glazed Peranakan majolica ceramic tile panel below sill (all 4 contrasting jewel tiles!)
        c.rect("mid_architecture", wx - 2.0, wy + 34.0, win_w + 4.0, 14.0, "#F7F3E8")
        for ti in range(4):
            tx_m = wx + 1.0 + ti * 6.8
            c.rect("mid_architecture", tx_m, wy + 36.2, 5.2, 9.6, tile_col if ti % 2 == 0 else shutter_col, a=0.88)
            c.ellipse("mid_architecture", tx_m + 2.6, wy + 41.0, 1.5, 1.5, "#FAF5E6")
        # Arched plaster keystone molding & fanlight
        c.path(
            "mid_architecture",
            f"M{_r(wx - 2.5)},{_r(wy + 6)}C{_r(wx - 2.5)},{_r(wy - 6)},{_r(wx + win_w + 2.5)},{_r(wy - 6)},{_r(wx + win_w + 2.5)},{_r(wy + 6)}Z",
            trim_col,
        )
        c.path(
            "mid_architecture",
            f"M{_r(wx + 1)},{_r(wy + 7)}C{_r(wx + 1)},{_r(wy - 2)},{_r(wx + win_w - 1)},{_r(wy - 2)},{_r(wx + win_w - 1)},{_r(wy + 7)}Z",
            "#2A2322",
        )
        c.path(
            "lit_night",
            f"M{_r(wx + 2)},{_r(wy + 7)}C{_r(wx + 2)},{_r(wy - 1)},{_r(wx + win_w - 2)},{_r(wy - 1)},{_r(wx + win_w - 2)},{_r(wy + 7)}Z",
            "#FFE094",
            a=0.76,
        )
        # Glowing interior window panes behind slightly parted shutters
        c.rect("mid_architecture", wx, wy + 6, win_w, 26, "#241D1D")
        c.rect("lit_night", wx + 2, wy + 8, win_w - 4, 22, "#FFE3A0" if (idx + wi) % 2 == 0 else "#FFD078", a=0.78)
        # Left & right louvered timber shutters!
        for sx_l in (wx - 8.0, wx + win_w):
            c.rect("mid_architecture", sx_l, wy + 6, 8.0, 26, shutter_col)
            for lv_y in range(int(wy + 9), int(wy + 30), 3):
                c.rect("mid_architecture", sx_l + 1.0, lv_y, 6.0, 1.0, "#1E191A", a=0.45)
        c.rect("mid_architecture", wx + win_w * 0.5 - 0.7, wy + 6, 1.4, 26, trim_col)
        c.rect("lit_night", wx + win_w * 0.5 - 0.7, wy + 6, 1.4, 26, "#3A2C26", a=0.82)
        c.rect("mid_architecture", wx - 3.5, wy + 31.5, win_w + 7.0, 3.0, trim_col)
    # Ornate centered Peranakan floral stucco medallion & air-vent frieze between upper windows
    mcx = x + w * 0.5
    mcy = top_y + 39.0
    c.ellipse("mid_architecture", mcx, mcy, 11.5, 11.5, trim_col, a=0.90)
    c.ellipse("mid_architecture", mcx, mcy, 8.2, 8.2, tile_col, a=0.86)
    c.ellipse("mid_architecture", mcx, mcy, 3.6, 3.6, "#FAF5E6")
    # Small glazed terracotta bat/diamond ventilation louver below medallion
    c.rect("mid_architecture", mcx - 9.0, top_y + 56.0, 18.0, 8.0, trim_col)
    c.rect("mid_architecture", mcx - 7.0, top_y + 57.6, 14.0, 4.8, "#3B2828")
    for vx_l in (-4.0, 0.0, 4.0):
        c.ellipse("mid_architecture", mcx + vx_l, top_y + 60.0, 1.4, 1.8, wall_top_col, a=0.80)
    # Horizontal decorative cornice belt dividing upper story from five-foot way arcade
    c.rect("mid_architecture", x - 1, arcade_top - 4.5, w + 2, 5.2, trim_col)
    c.rect("mid_architecture", x, arcade_top + 0.8, w, 2.2, "#462A26", a=0.35)
    # Shaded five-foot way (kaki lima) covered arcade opening + glowing interior kopi-tiam!
    c.rect("mid_architecture", x + 12, arcade_top + 3, w - 24, gy - arcade_top - 3, "#2A1F20")
    c.rect("lit_night", x + 16, arcade_top + 6, w - 32, gy - arcade_top - 6, "#F8C470", a=0.68)
    # Tiny glowing kopi-tiam pendants & heritage display counter silhouette
    c.rect("lit_night", x + w * 0.5 - 0.6, arcade_top + 6, 1.2, 9.5, "#3E261E", a=0.72)
    c.ellipse("lit_night", x + w * 0.5, arcade_top + 16.5, 3.0, 2.4, "#FFF6D4", a=0.92)
    c.rect("lit_night", x + 22, gy - 15, w - 44, 11, "#6C422B", a=0.55)
    # Twin swinging Peranakan pintu pagar carved wooden half-doors!
    door_x = x + w * 0.5 - 15
    c.rect("mid_architecture", door_x, gy - 32, 13.5, 22, shutter_col, a=0.95)
    c.rect("mid_architecture", door_x + 16.5, gy - 32, 13.5, 22, shutter_col, a=0.95)
    for dy_g in (gy - 28, gy - 20):
        c.rect("mid_architecture", door_x + 2, dy_g, 9.5, 4.5, "#E8C062", a=0.78)
        c.rect("mid_architecture", door_x + 18.5, dy_g, 9.5, 4.5, "#E8C062", a=0.78)
    # Ground-floor arcade pillars with porcelain tile dado skirts!
    for px_a in (x + 2.5, x + w - 12.5):
        c.rect("mid_architecture", px_a, arcade_top + 2, 10.0, gy - arcade_top - 2, trim_col)
        c.rect("mid_architecture", px_a + 1.0, gy - 22, 8.0, 22, tile_col, a=0.88)
        c.rect("mid_architecture", px_a + 1.0, gy - 16, 8.0, 1.4, "#FAF4E4", a=0.75)
    # Small heritage hanging round sign or glowing crimson silk lantern in arcade!
    if has_lantern:
        lx_s = x + w * 0.5
        c.rect("mid_architecture", lx_s - 0.5, arcade_top + 2, 1.0, 8.0, "#3A2218")
        c.ellipse("mid_architecture", lx_s, arcade_top + 14.5, 5.2, 6.2, "#CC342E")
        c.ellipse("lit_night", lx_s, arcade_top + 14.5, 4.6, 5.4, "#FF7A52", a=0.82)
        c.rect("mid_architecture", lx_s - 2.6, arcade_top + 8.0, 5.2, 1.8, "#E8C054")
        c.rect("mid_architecture", lx_s - 2.6, arcade_top + 19.8, 5.2, 1.8, "#E8C054")
        c.rect("mid_architecture", lx_s - 0.6, arcade_top + 21.6, 1.2, 4.5, "#E8C054")
        c.glow_halo(lx_s, arcade_top + 14.5, 16, "#FFA868", "#D93A2E", 0.30)


def _draw_frangipani(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    # Pale sculptural crooked frangipani bark trunk & forks
    c.path("near_street", f"M{x - 3.6},{gy}Q{x + lean * 0.35 - 1.8},{gy - h * 0.54},{tx - 1.6},{ty + 8}L{tx + 1.6},{ty + 8}Q{x + lean * 0.35 + 1.8},{gy - h * 0.54},{x + 3.6},{gy}Z", "#8C7D6F")
    c.path("near_street", f"M{tx},{ty + 18}Q{tx - 14},{ty + 6},{tx - 22},{ty + 1}L{tx - 20},{ty - 1.5}Q{tx - 11},{ty + 4},{tx},{ty + 14}Z", "#8C7D6F")
    c.path("near_street", f"M{tx},{ty + 16}Q{tx + 14},{ty + 4},{tx + 22},{ty - 2}L{tx + 24},{ty + 0.5}Q{tx + 15},{ty + 7},{tx},{ty + 20}Z", "#8C7D6F")
    # Glossy dark-emerald foliage rosettes + white-gold frangipani blooms
    cols = ["#265A3E", "#34724B", "#4B8E5B", "#66AC6A"]
    for ox, oy, rx, ry, col in [(-18, 2, 14, 7.5, cols[0]), (18, 2, 14, 7.5, cols[1]), (-4, -11, 18, 8.8, cols[2]), (8, -4, 15, 7.8, cols[1]), (0, -18, 12, 6.8, cols[3])]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng_f = random.Random(seed)
    for _ in range(36):
        c.ellipse("near_street", tx + rng_f.uniform(-28, 28), ty + rng_f.uniform(-22, 8), rng_f.uniform(1.8, 3.0), rng_f.uniform(1.1, 1.9), cols[3] if rng_f.random() < 0.5 else cols[1], a=0.86)
    for _ in range(14):
        fx = tx + rng_f.uniform(-24, 24)
        fy = ty + rng_f.uniform(-20, 7)
        c.ellipse("near_street", fx, fy, 2.2, 2.0, "#FFF9EE")
        c.ellipse("near_street", fx, fy, 0.9, 0.9, "#F6C844")


def _draw_sky_and_katong(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm tropical pastel-lavender -> peach -> pale gold Singapore dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#263164", "#F4AC8A", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 154, grad=lin_grad(0, 44, 0, 198, "#94749E", "#FFEAC8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 156, 156, grad=rad_grad(480, 118, 156, "#FFF9E4", "#EC8E78", 0.36, 0.0))
    c.cirrus_streak(186, 22, 206, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(768, 20, 198, 2.8, "#E2DCEB", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#4B4474", "#B8809A", "#FFE8C8", a=0.38, seed=205)
    c.cumulus_bank(746, 46, 154, 12, "#443C6E", "#AC7692", "#FADDC4", a=0.38, seed=64)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(20502)
    for i in range(60):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Subtle distant Katong heritage palms & warm glow behind shophouse rooflines
    for tx_d in (160, 480, 790):
        c.ellipse("far_horizon", tx_d, 108, 28, 16, "#2E5E4A", a=0.55)

    # Continuous row of FIVE jewel-pastel Joo Chiat Road Peranakan shophouses!
    shophouses = [
        (10, 186, 98, "#88CFC2", "#5DA69A", "#B83B3A", "#FBF5E8", "#3E8B8A", True),
        (196, 188, 90, "#EE9F96", "#C9756D", "#276C68", "#FFF7EC", "#C94E52", False),
        (384, 192, 96, "#F4D17A", "#CEA44C", "#2B568A", "#FAF5E8", "#D88928", True),
        (576, 188, 90, "#94BBE2", "#678FBA", "#B44442", "#FBF6EC", "#3970A0", False),
        (764, 186, 98, "#DF94B0", "#B56A88", "#2B725B", "#FFF6EC", "#A8426B", True),
    ]
    for i, (sx, sw, ty, wt, wb, sh, tr, tl, lan) in enumerate(shophouses):
        _draw_peranakan_shophouse(c, sx, sw, ty, wt, wb, sh, tr, tl, lan, i)

    # Cascading magenta bougainvillea vine trailing over central-left balcony!
    rng_bg = random.Random(20577)
    for _ in range(38):
        bx_v = rng_bg.uniform(184, 214)
        by_v = rng_bg.uniform(122, 166)
        c.ellipse("near_street", bx_v, by_v, rng_bg.uniform(2.6, 4.4), rng_bg.uniform(1.8, 3.0), "#2E6A42" if rng_bg.random() < 0.45 else "#D43F7E", a=0.90)

    # Framing pale-bark frangipani trees & sidewalk marble kopi-tiam tables!
    _draw_frangipani(c, 52, gy + 1, 74, 10, 20511)
    _draw_frangipani(c, 908, gy + 1, 76, -10, 20512)
    # Sidewalk round marble kopi-tiam tables, wooden stools & porcelain kopi cups!
    for tx_k in (254, 480, 706):
        c.rect("near_street", tx_k - 10, gy - 12.5, 20, 2.4, "#F6F1E6")
        c.rect("near_street", tx_k - 1.2, gy - 10.2, 2.4, 10.2, "#382C26")
        c.rect("near_street", tx_k - 5.2, gy - 1.8, 10.4, 1.8, "#382C26")
        # Tiny porcelain kopi cup & saucer
        c.rect("near_street", tx_k - 3.0, gy - 14.8, 4.2, 2.3, "#F8F4EC")
        c.rect("near_street", tx_k - 3.8, gy - 12.9, 5.8, 0.7, "#3B7A58")
        for st_o in (-14, 14):
            c.rect("near_street", tx_k + st_o - 3.8, gy - 8.2, 7.6, 1.8, "#8E5E3B")
            c.rect("near_street", tx_k + st_o - 2.6, gy - 6.6, 1.4, 6.6, "#5C3C24")
            c.rect("near_street", tx_k + st_o + 1.2, gy - 6.6, 1.4, 6.6, "#5C3C24")
    # Classic vintage Singapore crimson postbox along east arcade edge
    c.rect("near_street", 602, gy - 24, 10.5, 24, "#B82E2B")
    c.ellipse("near_street", 607.25, gy - 24, 5.6, 3.8, "#CC3A36")
    c.rect("near_street", 604.2, gy - 18.5, 6.0, 1.6, "#2A1816")
    c.rect("near_street", 600.5, gy - 2.4, 13.5, 2.4, "#4A1816")
    # Heritage forest-green cast-iron streetlamps
    for lx_p in (196, 384, 576, 764):
        c.rect("near_street", lx_p - 2.8, gy - 5, 5.6, 5, "#22463A")
        c.rect("near_street", lx_p - 1.5, gy - 44, 3.0, 39, "#2A5446")
        c.rect("near_street", lx_p - 4.4, gy - 47.5, 8.8, 2.0, "#1C3B31")
        c.ellipse("lit_night", lx_p, gy - 49.5, 3.8, 4.4, "#FFF5C8", a=0.95)
        c.glow_halo(lx_p, gy - 49.5, 16, "#FFE69C", "#E89834", 0.34)

    # Checkered heritage five-foot way ceramic tiles + warm Joo Chiat lane!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E9286", "#6D645E"))
    # Iconic checkerboard terracotta-rose & ivory five-foot way border ribbon
    for row_i in range(2):
        ty_c = gy + row_i * 6.5
        for col_i in range(int(PLACE_VB_W // 16)):
            is_dark = (row_i + col_i) % 2 == 0
            c.rect("ground_surface", col_i * 16, ty_c, 16, 6.5, "#B0584E" if is_dark else "#EFE6D6", a=0.88)
    # Stone curb & subtle pavement expansion joints
    c.rect("ground_surface", 0, gy + 13.0, PLACE_VB_W, 2.2, "#544842", a=0.65)
    for ry in (gy + 32, gy + 54, gy + 74):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#4A423E", a=0.34)
    for sx_j in range(0, int(PLACE_VB_W), 80):
        c.rect("ground_surface", sx_j, gy + 15.2, 1.0, 72.8, "#4A423E", a=0.22)
    rng = random.Random(205)
    for gi in range(620):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 16, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6E8D8" if gi % 2 else "#38302C", a=0.24)
    # Fallen white-gold frangipani petals near left/right trees
    for _ in range(36):
        fx_p = rng.uniform(12, 180) if rng.random() < 0.5 else rng.uniform(780, 948)
        fy_p = rng.uniform(gy + 16, gy + 56)
        c.ellipse("ground_surface", fx_p, fy_p, 2.2, 1.2, "#FFF8EC", a=0.86)
        c.ellipse("ground_surface", fx_p, fy_p, 0.9, 0.6, "#F4C244", a=0.78)
    for lx_p in (100, 196, 384, 480, 576, 764, 860):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE096", "#6D645E", 0.24, 0.0))


def build_katong() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "sg/singapore/katong",
        "Katong",
        "Peranakan Shophouses · Majolica Tiles · Five-Foot Way · Kopi-Tiam",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_katong(c)
    return c.to_scene_dict()
