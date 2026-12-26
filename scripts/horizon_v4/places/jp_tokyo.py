"""#185 Japan · Tokyo — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Tokyo Tower, Zōjō-ji Temple & Sakura Dusk (shard-04):
  - Electric Tokyo sakura-coral-plum-indigo twilight sky with drifting cumulus
    banks, glowing crescent moon & 56 twinkling stars
  - Iconic central hero monument: Soaring vermilion-orange & ivory steel-lattice
    TOKYO TOWER rising gracefully with Eiffel-inspired parabolic legs, twin
    observation decks, glowing amber aviation beacons & crisp antenna spire!
  - Historic foreground contrast: Curved dark kawara-tiled ZŌJŌ-JI temple gate
    roof & glowing vermilion torii peeking beneath soft pastel-pink SAKURA
    cherry blossom trees!
  - Modern Tokyo skyline & street life: Layered gleaming dusk skyscrapers with
    glowing grid windows, elevated Yurikamome/Monorail viaduct, crisp tiled
    Tokyo sidewalk with tactile yellow paving strips, glowing konbini/café
    corner storefronts & vintage glowing vending machine!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _tokyo_tower(c: PlaceSceneCanvas, gy: float) -> None:
    cx = 480.0
    base_y = gy - 12.0
    # Lower cream-and-glass FootTown base pedestal with arcade bays & roof cornice
    c.rect("mid_landmark", cx - 44, base_y - 18, 88, 18, grad=lin_grad(cx - 44, base_y - 18, cx + 44, base_y, "#8E8492", "#5A5462"))
    c.rect("mid_landmark", cx - 46, base_y - 20, 92, 3.0, "#F2ECE6")
    for fi in range(7):
        bx = cx - 38 + fi * 11.4
        c.rect("mid_landmark", bx, base_y - 13, 8.2, 13, "#362C38")
        c.rect("lit_night", bx + 1.2, base_y - 11.2, 5.8, 9.0, "#FFD888", a=0.72)
    # Classic sweeping parabolic Eiffel-inspired international-orange legs!
    c.path("mid_landmark", f"M{cx - 42},{base_y - 18}Q{cx - 24},{base_y - 54},{cx - 14},{base_y - 84}L{cx - 6},{base_y - 84}Q{cx - 14},{base_y - 52},{cx - 28},{base_y - 18}Z", "#E24E32")
    c.path("mid_landmark", f"M{cx + 42},{base_y - 18}Q{cx + 24},{base_y - 54},{cx + 14},{base_y - 84}L{cx + 6},{base_y - 84}Q{cx + 14},{base_y - 52},{cx + 28},{base_y - 18}Z", "#C83E26")
    # Graceful inner leg arch spanning beneath lower observation deck
    c.path("mid_landmark", f"M{cx - 28},{base_y - 18}Q{cx},{base_y - 54},{cx + 28},{base_y - 18}L{cx + 22},{base_y - 18}Q{cx},{base_y - 44},{cx - 22},{base_y - 18}Z", "#BA3822")
    # Alternating International-Orange & Pure-White aviation bands + full steel X-lattice!
    bands = [
        (base_y - 30, 34, "#E24E32"),
        (base_y - 40, 29, "#F6F2EE"),
        (base_y - 52, 24, "#E24E32"),
        (base_y - 62, 20, "#F6F2EE"),
        (base_y - 74, 16, "#E24E32"),
        (base_y - 82, 13.5, "#F6F2EE"),
    ]
    for by, bw, col in bands:
        c.rect("mid_landmark", cx - bw, by, bw * 2, 2.8, col)
    # Tiered X-truss cross-bracing between horizontal girders
    tiers = [(base_y - 20, 36, base_y - 40, 27), (base_y - 40, 27, base_y - 62, 19), (base_y - 62, 19, base_y - 82, 12)]
    for y0, w0, y1, w1 in tiers:
        for sgn in (-1, 1):
            c.poly("mid_landmark", [(cx + sgn * w0, y0), (cx + sgn * (w0 - 2.4), y0), (cx + sgn * (w1 - 4.0), y1), (cx + sgn * (w1 - 1.6), y1)], "#F6F2EE", a=0.78)
            c.poly("mid_landmark", [(cx + sgn * (w0 - 9.0), y0), (cx + sgn * (w0 - 6.6), y0), (cx + sgn * w1, y1), (cx + sgn * (w1 - 2.4), y1)], "#D9442A", a=0.80)
    # Inner lattice cross-bars visible through the tower waist
    for yi, wi in [(base_y - 48, 12), (base_y - 56, 10), (base_y - 68, 8.5)]:
        c.rect("mid_landmark", cx - wi, yi, wi * 2, 1.5, "#F6F2EE", a=0.72)
    # Main Deck (150m) cantilevered glowing double-story glass box!
    c.rect("mid_landmark", cx - 28, base_y - 102, 56, 19, "#E24E32")
    c.rect("mid_landmark", cx - 30, base_y - 104, 60, 3.2, "#F6F2EE")
    c.rect("mid_landmark", cx - 29, base_y - 85, 58, 2.4, "#F6F2EE")
    for wi in range(8):
        c.rect("lit_night", cx - 24.5 + wi * 6.3, base_y - 99, 4.6, 5.2, "#FFE69C", a=0.92)
        c.rect("lit_night", cx - 24.5 + wi * 6.3, base_y - 92, 4.6, 5.2, "#FFD87E", a=0.88)
        c.rect("mid_landmark", cx - 20.1 + wi * 6.3, base_y - 100, 1.2, 14, "#B8341E")
    c.glow_halo(cx, base_y - 93, 46, "#FFE4A2", "#E87A34", 0.36)
    # Upper slender white-and-orange shaft climbing to Top Deck (250m) with X-braces
    c.poly("mid_landmark", [(cx - 13, base_y - 104), (cx + 13, base_y - 104), (cx + 7.5, base_y - 150), (cx - 7.5, base_y - 150)], "#E24E32")
    for by_u, bw_u in [(base_y - 114, 11.4), (base_y - 125, 10.2), (base_y - 136, 9.0), (base_y - 146, 7.9)]:
        c.rect("mid_landmark", cx - bw_u, by_u, bw_u * 2, 4.4, "#F6F2EE")
    for dy_u in (base_y - 114, base_y - 136):
        c.poly("mid_landmark", [(cx - 9, dy_u + 10), (cx - 7, dy_u + 10), (cx + 7, dy_u - 8), (cx + 5, dy_u - 8)], "#F6F2EE", a=0.72)
        c.poly("mid_landmark", [(cx + 9, dy_u + 10), (cx + 7, dy_u + 10), (cx - 7, dy_u - 8), (cx - 5, dy_u - 8)], "#F6F2EE", a=0.72)
    # Top Deck (250m) glowing jewel band
    c.rect("mid_landmark", cx - 10.5, base_y - 160, 21, 11, "#F6F2EE")
    c.rect("mid_landmark", cx - 12, base_y - 162, 24, 2.2, "#E24E32")
    for ti in range(4):
        c.rect("lit_night", cx - 8.2 + ti * 4.2, base_y - 157, 3.0, 5.5, "#FFE8A8", a=0.95)
    c.glow_halo(cx, base_y - 154, 28, "#FFE6A2", "#E87434", 0.36)
    # Iconic upper striped antenna mast & crimson aviation warning beacons!
    c.rect("mid_landmark", cx - 2.4, base_y - 192, 4.8, 32, "#E24E32")
    c.rect("mid_landmark", cx - 2.4, base_y - 180, 4.8, 7.0, "#F6F2EE")
    c.rect("mid_landmark", cx - 2.4, base_y - 168, 4.8, 5.0, "#F6F2EE")
    c.rect("mid_landmark", cx - 1.2, base_y - 206, 2.4, 16, "#F6F2EE")
    c.ellipse("lit_night", cx, base_y - 207, 2.6, 2.6, "#FF6E58", a=0.96)
    c.ellipse("lit_night", cx - 10.5, base_y - 161, 1.4, 1.4, "#FF6E58", a=0.90)
    c.ellipse("lit_night", cx + 10.5, base_y - 161, 1.4, 1.4, "#FF6E58", a=0.90)
    c.glow_halo(cx, base_y - 207, 18, "#FF9A80", "#E84838", 0.40)
    # Warm iconic Tokyo Tower upward orange floodlight wash
    c.glow_halo(cx, base_y - 58, 76, "#FFA868", "#E25032", 0.22)


def _sakura_tree(c: PlaceSceneCanvas, layer: str, x: float, gy: float, h: float, lean: float) -> None:
    tx, ty = x + lean, gy - h
    # Grounded stone tree-well border & root flare
    c.rect(layer, x - 14, gy - 3, 28, 3.6, "#5C5862")
    c.path(layer, f"M{x - 4.4},{gy}Q{x + lean * 0.4 - 2.2},{gy - h * 0.55},{tx - 1.6},{ty + 8}L{tx + 1.6},{ty + 8}Q{x + lean * 0.4 + 2.2},{gy - h * 0.55},{x + 4.4},{gy}Z", "#4D3834")
    # Forked secondary branches tucked inside sakura canopy
    c.path(layer, f"M{tx},{ty + 22}Q{tx - 16},{ty + 8},{tx - 28},{ty + 2}L{tx - 26},{ty - 1}Q{tx - 14},{ty + 5},{tx},{ty + 17}Z", "#4D3834")
    c.path(layer, f"M{tx},{ty + 18}Q{tx + 14},{ty + 4},{tx + 26},{ty - 2}L{tx + 28},{ty + 1}Q{tx + 16},{ty + 7},{tx},{ty + 22}Z", "#4D3834")
    for ox, oy, rx, ry, col in [
        (-28, 2, 20, 9.0, "#CE829A"), (28, 0, 19, 8.8, "#D88CA4"),
        (-18, -10, 22, 10.0, "#E4A0B6"), (18, -10, 22, 9.6, "#EBAEC2"),
        (-4, -20, 27, 11.5, "#F6C8D6"), (8, -6, 20, 9.0, "#E8A6BA"),
        (-14, 9, 17, 7.2, "#BA7088"), (14, 9, 17, 7.2, "#BA7088"),
    ]:
        cx_l, cy_l = tx + ox, ty + oy
        c.poly(
            layer,
            [(cx_l - rx, cy_l + 2), (cx_l - rx * 0.6, cy_l - ry * 0.72), (cx_l, cy_l - ry), (cx_l + rx * 0.58, cy_l - ry * 0.68), (cx_l + rx, cy_l + 1), (cx_l + rx * 0.5, cy_l + ry * 0.5), (cx_l - rx * 0.5, cy_l + ry * 0.48)],
            col,
        )
    rng_s = random.Random(int(x) * 19 + 5)
    for _ in range(52):
        col_b = "#FCE6EE" if rng_s.random() < 0.6 else "#F6BCD0"
        c.ellipse(layer, tx + rng_s.uniform(-44, 44), ty + rng_s.uniform(-28, 12), rng_s.uniform(1.9, 3.6), rng_s.uniform(1.2, 2.2), col_b, a=0.86)


def _tokyo_corner_block(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#E8DFD6", "#B6ACA6") if is_left else lin_grad(x, top_y, x, gy, "#5B6072", "#3A3E50"))
    # Tile-course horizontal relief bands for authentic Tokyo mid-rise texture
    for row_y in range(int(top_y + 12), int(gy - 46), 11):
        c.rect("mid_architecture", x + 2, row_y, w - 4, 1.0, "#CFC5BC" if is_left else "#464B5E", a=0.45)
    # Parapet cornice, railing & rooftop AC/water tank silhouette
    c.rect("mid_architecture", x - 3, top_y - 4, w + 6, 4.8, "#8E8A94" if is_left else "#2E3240")
    c.rect("mid_architecture", x + 2, top_y - 10, w - 4, 1.4, "#6A6674" if is_left else "#44485A")
    for rx_p in range(int(x + 8), int(x + w - 4), 14):
        c.rect("mid_architecture", rx_p, top_y - 10, 1.4, 6.0, "#6A6674" if is_left else "#44485A")
    # Rooftop water tank & AC condenser boxes
    tx_r = x + (26 if is_left else w - 58)
    c.rect("mid_architecture", tx_r, top_y - 22, 26, 14, "#B8B4C0" if is_left else "#4D5264")
    c.rect("mid_architecture", tx_r - 1, top_y - 24, 28, 3.0, "#7E7A88")
    c.rect("mid_architecture", tx_r + 36, top_y - 16, 16, 12, "#8A8692" if is_left else "#3E4254")
    for vi in range(3):
        c.rect("mid_architecture", tx_r + 38, top_y - 14 + vi * 3.2, 12, 1.4, "#504C58")
    # Projecting vertical glowing Japanese izakaya / café blade sign!
    sbx = x + (w - 4 if is_left else -10)
    c.rect("mid_architecture", sbx, top_y + 18, 14, 46, "#2C2430")
    c.rect("mid_architecture", sbx + 2, top_y + 20, 10, 42, "#FFD27C" if is_left else "#8CE0EC")
    c.rect("lit_night", sbx + 2, top_y + 20, 10, 42, "#FFD27C" if is_left else "#8CE0EC", a=0.88)
    for gi in range(4):
        c.rect("mid_architecture", sbx + 4.0, top_y + 24 + gi * 9.5, 6.0, 5.2, "#B83424" if is_left else "#1C4A5E", a=0.82)
        c.rect("lit_night", sbx + 4.0, top_y + 24 + gi * 9.5, 6.0, 5.2, "#9E2A1E" if is_left else "#173C4E", a=0.88)
    c.glow_halo(sbx + 7, top_y + 41, 18, "#FFE09A" if is_left else "#8FE8F6", "#D97434" if is_left else "#2884A4", 0.28)
    # Upper apartment/office windows with vertical mullions & balcony rails preserved on lit_night
    for fl in range(3):
        for ci in range(3):
            wx = x + 18 + ci * ((w - 36 - 26) / 2.0)
            wy = top_y + 14 + fl * 22
            if wy + 16 > gy - 44:
                break
            c.rect("mid_architecture", wx - 1, wy - 1.5, 28, 2.0, "#7E7884" if is_left else "#323646")
            c.rect("mid_architecture", wx, wy, 26, 15, "#282634")
            if ((fl + ci + int(x)) % 4) != 0:
                c.rect("lit_night", wx + 2, wy + 2, 22, 11, "#FFD880" if is_left else "#D4E8F8", a=0.74)
            c.rect("mid_architecture", wx + 12.2, wy, 1.4, 15, "#5A5866")
            c.rect("lit_night", wx + 12.2, wy, 1.4, 15, "#4A4856", a=0.80)
            c.rect("mid_architecture", wx, wy + 14.5, 26, 2.0, "#8E8A96" if is_left else "#464B5E")
    # Ground-floor glowing Tokyo café / konbini glass storefront with hanging noren / pendant glow
    c.rect("mid_architecture", x + 12, gy - 42, w - 24, 42, "#28222C")
    c.rect("lit_night", x + 16, gy - 38, w - 32, 34, "#F6C874" if is_left else "#C8E6F2", a=0.58)
    # Warm interior ceiling pendants
    for pi in range(3):
        px_i = x + 40 + pi * ((w - 80) / 2.0)
        c.rect("mid_architecture", px_i - 0.6, gy - 38, 1.2, 8.0, "#2A2430")
        c.ellipse("lit_night", px_i, gy - 29, 3.6, 2.2, "#FFF4C8", a=0.92)
    # Konbini tricolor horizontal fascia band right above the awning
    if not is_left:
        c.rect("mid_architecture", x + 10, gy - 50.5, w - 20, 2.3, "#1A7A58")
        c.rect("mid_architecture", x + 10, gy - 48.2, w - 20, 1.8, "#F2ECE6")
        c.rect("mid_architecture", x + 10, gy - 46.4, w - 20, 2.2, "#E86C2A")
        c.rect("lit_night", x + 10, gy - 50.5, w - 20, 2.0, "#3CD092", a=0.55)
        c.rect("lit_night", x + 10, gy - 46.4, w - 20, 2.0, "#FF9A4E", a=0.55)
    for mi_g in (x + 56, x + w * 0.5, x + w - 56):
        c.rect("mid_architecture", mi_g - 1.2, gy - 38, 2.4, 34, "#4A424E")
        c.rect("lit_night", mi_g - 1.2, gy - 38, 2.4, 34, "#3A323E", a=0.82)
    c.scalloped_awning("mid_architecture", x + 8, gy - 44, w - 16, 7.5, 7, "#C84234" if is_left else "#246A78", "#FAF6F0", "#241E28")
    # Classic glowing Japanese street vending machine with rows of colorful cans!
    vx = x + (w - 22 if is_left else 8)
    c.rect("mid_architecture", vx, gy - 28, 15, 28, "#DCE4EE" if is_left else "#D84238")
    c.rect("lit_night", vx + 2, gy - 25, 11, 13, "#FFF4CE", a=0.92)
    can_cols = ["#D84238", "#3888C8", "#4AA868", "#F0A834"]
    for cr in range(2):
        for cc in range(4):
            c.rect("mid_architecture", vx + 2.6 + cc * 2.5, gy - 23.5 + cr * 5.2, 1.8, 3.6, can_cols[(cr + cc) % 4])
    c.rect("mid_architecture", vx + 2, gy - 9, 11, 5.5, "#26242C")
    c.glow_halo(vx + 7.5, gy - 18, 15, "#FFE69C", "#F0A842", 0.32)


def _draw_sky_and_tokyo(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Electric Tokyo sakura-coral-plum-indigo dusk sky with subtle sunset shafts
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#18204A", "#F69A72", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#A85678", "#FFE4BC", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF6DA", "#EE8E66", 0.36, 0.0))
    for sx0, sx1, sa in [(280, 420, 0.07), (430, 530, 0.09), (560, 690, 0.06)]:
        c.poly("sky_haze", [(480, 120), (sx0, 0), (sx1, 0)], "#FFE8C4", a=sa)
    c.cirrus_streak(190, 26, 200, 3.0, "#F8D8C8", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E4C2D4", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#563E6C", "#BE7690", "#FFE6C2", a=0.38, seed=37)
    c.cumulus_bank(728, 48, 166, 13, "#4E3866", "#B26C86", "#FCE0B8", a=0.38, seed=89)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(18502)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Distant background mid-haze Tokyo high-rise silhouette layer
    for bx_d, bw_d, bh_d in [(196, 22, 62), (252, 30, 88), (332, 26, 74), (366, 24, 96), (570, 22, 84), (602, 28, 102), (682, 24, 94), (736, 26, 68)]:
        c.rect("mid_landmark", bx_d, gy - 2 - bh_d, bw_d, bh_d, "#322E46", a=0.72)

    # Layered Minato / Roppongi / Hamamatsucho dusk skyline flanking Tokyo Tower!
    towers = [
        (206, 26, 86), (234, 24, 108), (260, 28, 76), (290, 24, 118), (316, 28, 92), (346, 24, 72),
        (590, 24, 78), (616, 28, 98), (646, 24, 122), (672, 26, 88), (700, 24, 106), (726, 28, 78),
    ]
    for tx_t, tw_t, th_t in towers:
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t, th_t, "#484462", a=0.94)
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t * 0.34, th_t, "#6C5C7E", a=0.45)
        c.rect("mid_landmark", tx_t + 2, gy - 5 - th_t, tw_t - 4, 3.0, "#38344E")
        if th_t >= 98:
            c.rect("mid_landmark", tx_t + tw_t * 0.48, gy - 16 - th_t, 1.4, 14, "#887A98")
            c.ellipse("lit_night", tx_t + tw_t * 0.48 + 0.7, gy - 17 - th_t, 1.3, 1.3, "#FF7862", a=0.90)
        for wr in range(2, int(th_t // 9.5)):
            for wc in range(2):
                if ((tx_t + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", tx_t + 3.5 + wc * (tw_t * 0.46), gy - 2 - wr * 9.2, tw_t * 0.30, 2.4, "#FFD880" if (wr + wc) % 2 else "#CBE6F8", a=0.64)

    # Classic curved Zōjō-ji Sangedatsumon temple gate silhouette sitting at foot of Tokyo Tower!
    c.rect("mid_landmark", 376, gy - 26, 208, 26, "#A63A2E")
    c.rect("mid_landmark", 376, gy - 26, 208, 3.5, "#6E241C")
    # Timber vertical columns & projecting curved kawara-tiled roof with tile ribs
    for pi in range(6):
        c.rect("mid_landmark", 386 + pi * 36.8, gy - 26, 4.0, 26, "#7A2820")
    c.path("mid_landmark", f"M356,{gy - 24}Q418,{gy - 40},444,{gy - 44}L516,{gy - 44}Q542,{gy - 40},604,{gy - 24}Z", "#3B3942")
    c.rect("mid_landmark", 442, gy - 46, 76, 3.2, "#5E5A68")
    for ri in range(17):
        rx_t = 382 + ri * 12.2
        c.rect("mid_landmark", rx_t, gy - 32 if 410 <= rx_t <= 550 else gy - 28, 1.4, 8, "#2A2832", a=0.65)
    for wi in range(5):
        c.rect("mid_landmark", 404 + wi * 34, gy - 19, 18, 19, "#2A1818")
        c.rect("lit_night", 407 + wi * 34, gy - 16, 12, 13, "#FFD880", a=0.72)

    # Hero Monument: Soaring crimson-and-ivory TOKYO TOWER!
    _tokyo_tower(c, gy)

    # Flanking glowing Tokyo corner storefronts & konbini / vending machines
    _tokyo_corner_block(c, 8, 192, 118, True)
    _tokyo_corner_block(c, 760, 192, 118, False)

    # Flanking classic stone tōrō temple lanterns framing Zōjō-ji approach
    for tx_l in (368, 592):
        c.rect("near_street", tx_l - 4.5, gy - 5, 9, 5, "#8E8A90")
        c.rect("near_street", tx_l - 2.6, gy - 21, 5.2, 16, "#A6A2A8")
        c.rect("near_street", tx_l - 5.2, gy - 24, 10.4, 3.0, "#7E7A82")
        c.rect("near_street", tx_l - 3.8, gy - 31, 7.6, 7.0, "#5C5860")
        c.rect("lit_night", tx_l - 2.4, gy - 29.5, 4.8, 4.0, "#FFE298", a=0.92)
        c.path("near_street", f"M{tx_l - 7.5},{gy - 30.5}Q{tx_l},{gy - 37},{tx_l + 7.5},{gy - 30.5}Z", "#6E6A72")
        c.glow_halo(tx_l, gy - 27, 13, "#FFE6A0", "#E89834", 0.30)

    # Soft pastel-pink SAKURA cherry blossom trees framing Tokyo Tower!
    _sakura_tree(c, "near_street", 238, gy - 2, 108, 10)
    _sakura_tree(c, "near_street", 722, gy - 2, 112, -10)

    # Classic Tokyo white steel pedestrian guardrails lining boulevard edge
    for gx0, gx1 in [(208, 304), (324, 404), (556, 636), (656, 752)]:
        c.rect("near_street", gx0, gy - 11, gx1 - gx0, 1.8, "#E6E4E8")
        c.rect("near_street", gx0, gy - 5.5, gx1 - gx0, 1.5, "#C8C6CC")
        for gp in range(gx0, gx1 + 1, 24):
            c.rect("near_street", gp - 1.0, gy - 12, 2.0, 12, "#D2D0D6")

    # Sleek glowing modern Tokyo pedestrian boulevard lamps
    for lx_p in (312, 412, 548, 648):
        c.rect("near_street", lx_p - 1.6, gy - 46, 3.2, 46, "#363A46")
        c.rect("near_street", lx_p - 7.5, gy - 47.5, 15.0, 2.4, "#363A46")
        c.ellipse("lit_night", lx_p, gy - 44.5, 4.2, 2.3, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 44.5, 18, "#FFE69C", "#E89834", 0.36)

    # Drifting soft pastel-pink sakura blossom petals floating across Tokyo twilight!
    rng = random.Random(185)
    for _ in range(72):
        c.ellipse("lit_night", rng.uniform(24, 936), rng.uniform(52, 226), rng.uniform(1.8, 2.6), rng.uniform(1.1, 1.6), "#FAD6E2", a=0.76)

    # Clean Tokyo granite-tile sidewalk with iconic yellow tactile paving strip!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9A969C", "#68646C"))
    # Iconic Japanese yellow Braille tactile sidewalk guidance strip (tenji block!)
    c.rect("ground_surface", 0, gy + 12, PLACE_VB_W, 5.4, "#E2B63C", a=0.88)
    for ti in range(48):
        c.rect("ground_surface", ti * 20 + 2, gy + 13.6, 14, 1.3, "#B88E24", a=0.58)
    # Subtle distant zebra crosswalk edge marker bands along curb
    for cw in range(7):
        c.rect("ground_surface", 418 + cw * 19, gy + 2.2, 11.0, 6.2, "#EAE6EC", a=0.54)
    row_ys = [gy + 20, gy + 38, gy + 58, gy + 78]
    for ry in row_ys:
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#4D4A52", a=0.45)
    for ci in range(13):
        cx_g = 40 + ci * 76
        c.poly("ground_surface", [(cx_g, gy + 18), (cx_g + 1.4, gy + 18), (cx_g + (cx_g - 480) * 0.14 + 1.4, 320), (cx_g + (cx_g - 480) * 0.14, 320)], "#4D4A52", a=0.38)
    for gi in range(720):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFEAEF" if gi % 2 else "#38343E", a=0.28)
    for _ in range(54):
        px_p = rng.uniform(180, 340) if rng.random() < 0.5 else rng.uniform(620, 780)
        c.ellipse("ground_surface", px_p, rng.uniform(gy + 3, gy + 44), 2.2, 1.2, "#F6C2D2", a=0.78)
    for lx_p in (104, 312, 412, 480, 548, 648, 856):
        c.ellipse("ground_surface", lx_p, gy + 20, 46, 11, grad=rad_grad(lx_p, gy + 20, 46, "#FFD078", "#68646C", 0.24, 0.0))


def build_tokyo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo",
        "Tokyo",
        "Tokyo Tower · Zōjō-ji · Sakura Dusk · Tenji Sidewalk",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_tokyo(c)
    return c.to_scene_dict()
