"""#220 New Zealand · Queenstown · Arrowtown — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Historic Buckingham Street & Otago Autumn Hills:
  - Crisp Southern Lakes autumn twilight shifting slate-cerulean -> plum-rose
    -> warm apricot alpenglow w/ drifting cirrus & Random(22003) starfield
  - Iconic Arrowtown hillside tapestry ablaze in layered crimson, burnt orange,
    ochre, and golden autumn poplars, larches, and olive Otago tussock ridges
  - Low-slung 1860s Buckingham Street gold-rush heritage cottages: weathered
    timber weatherboard & stacked schist-stone walls, corrugated iron pitched
    roofs (sage green, barn red, slate), chimneys w/ woodsmoke, painted shop
    fascia plaques, glowing multipane windows w/ warm interiors, veranda brackets
  - Stone miners' hut by the stony Arrow River creek & timber split-rail
    footbridge framed by spreading autumn oaks, weeping willow & Lombardy poplars
  - Gravel/flagstone street edge, vintage miners' wheelbarrow & gold pan, white
    picket fence, heritage streetlamps & carpet of crimson/gold autumn leaves
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_schist_wall_detail(
    c: PlaceSceneCanvas, x: float, y: float, w: float, h: float, seed: int
) -> None:
    rng = random.Random(seed)
    palette = ["#8B8378", "#6F685F", "#9B9387", "#5F5952", "#7C756B"]
    ry = y + 2.0
    row = 0
    while ry < y + h - 2.0:
        sh = min(rng.uniform(4.2, 5.8), y + h - ry - 1.0)
        rx = x + (0.0 if row % 2 == 0 else 4.5)
        while rx < x + w - 2.0:
            sw = min(rng.uniform(7.5, 13.5), x + w - rx - 1.5)
            c.rect("mid_architecture", rx, ry, sw, sh, rng.choice(palette), a=0.82)
            rx += sw + 1.4
        ry += sh + 1.4
        row += 1


def _draw_gold_rush_cottage(
    c: PlaceSceneCanvas,
    x: float,
    w: float,
    top_y: float,
    wall_col: str,
    wall_shade: str,
    roof_col: str,
    roof_shade: str,
    trim_col: str,
    is_stone: bool,
    sign_accent: str,
    seed: int,
) -> None:
    gy = c.ground_y
    cx = x + w * 0.5
    body_y = top_y + 26
    body_h = gy - body_y
    # Cottage body: either stacked Otago schist stone or horizontal painted weatherboard
    c.rect(
        "mid_architecture",
        x,
        body_y,
        w,
        body_h,
        grad=lin_grad(x, body_y, x + w, gy, wall_col, wall_shade),
    )
    if is_stone:
        _draw_schist_wall_detail(c, x + 2, body_y + 2, w - 4, body_h - 4, seed)
    else:
        for wy_b in range(int(body_y + 5), int(gy - 4), 5):
            c.rect("mid_architecture", x + 1, wy_b, w - 2, 0.9, "#3A281E", a=0.22)
            if wy_b % 10 == 0:
                c.rect("mid_architecture", x + 1, wy_b + 1.0, w - 2, 0.6, "#FFF2DF", a=0.14)
    # Stone chimney rising cleanly above corrugated iron gable + terracotta pot
    ch_x = x + (14 if seed % 2 == 0 else w - 29)
    c.rect("mid_architecture", ch_x, top_y - 16, 15, 44, "#7B746B")
    c.rect("mid_architecture", ch_x + 7.5, top_y - 16, 7.5, 44, "#5A544D", a=0.58)
    _draw_schist_wall_detail(c, ch_x, top_y - 15, 15, 28, seed + 19)
    c.rect("mid_architecture", ch_x - 1.8, top_y - 19, 18.6, 3.2, "#4B4640")
    c.rect("mid_architecture", ch_x + 4.0, top_y - 24, 7.0, 5.2, "#9B4F38")
    for sm in range(4):
        c.ellipse(
            "mid_architecture",
            ch_x + 7.5 + sm * 4.2,
            top_y - 28 - sm * 4.8,
            3.2 + sm * 1.3,
            1.8 + sm * 0.6,
            "#F5EEE6",
            a=0.22 - sm * 0.04,
        )
    # Corrugated iron pitched roof with shaded lee plane & standing-seam ribs
    c.poly("mid_architecture", [(x - 10, body_y + 4), (cx, top_y - 6), (x + w + 10, body_y + 4)], "#241C18", a=0.52)
    c.poly("mid_architecture", [(x - 10, body_y + 1), (cx, top_y - 8), (x + w + 10, body_y + 1)], roof_col)
    c.poly("mid_architecture", [(cx, top_y - 8), (x + w + 10, body_y + 1), (cx, body_y + 1)], roof_shade, a=0.62)
    for ri in range(1, 10):
        t = ri / 10.0
        rx_l = x - 8 + t * (cx - (x - 8))
        ry_l = (body_y + 1) + t * ((top_y - 8) - (body_y + 1))
        c.path(
            "mid_architecture",
            f"M{_r(rx_l)},{_r(ry_l)}L{_r(rx_l)},{_r(ry_l + 4.5)}L{_r(rx_l + 1.0)},{_r(ry_l + 4.5)}L{_r(rx_l + 1.0)},{_r(ry_l)}Z",
            "#FFFFFF",
            a=0.18,
        )
    # Painted gable bargeboard & detailed attic timber loft window w/ flanking louvers
    c.path(
        "mid_architecture",
        f"M{_r(x - 10)},{_r(body_y)}L{_r(cx)},{_r(top_y - 8)}L{_r(x + w + 10)},{_r(body_y)}L{_r(x + w + 8)},{_r(body_y + 3)}L{_r(cx)},{_r(top_y - 4.5)}L{_r(x - 8)},{_r(body_y + 3)}Z",
        trim_col,
    )
    # Finial spire & carved gable king-post truss collar
    c.rect("mid_architecture", cx - 1.4, top_y - 14, 2.8, 7, trim_col)
    c.ellipse("mid_architecture", cx, top_y - 14.5, 2.2, 2.2, trim_col)
    c.rect("mid_architecture", cx - 1.8, top_y - 3, 3.6, 29, trim_col, a=0.72)
    c.path("mid_architecture", f"M{_r(cx - 26)},{_r(body_y)}L{_r(cx - 2)},{_r(top_y + 10)}L{_r(cx - 2)},{_r(top_y + 13.5)}L{_r(cx - 22)},{_r(body_y)}Z", trim_col, a=0.58)
    c.path("mid_architecture", f"M{_r(cx + 26)},{_r(body_y)}L{_r(cx + 2)},{_r(top_y + 10)}L{_r(cx + 2)},{_r(top_y + 13.5)}L{_r(cx + 22)},{_r(body_y)}Z", trim_col, a=0.58)
    # Diamond attic louver vent
    c.poly("mid_architecture", [(cx - 8, top_y + 11), (cx, top_y + 2), (cx + 8, top_y + 11), (cx, top_y + 20)], "#2F2622")
    c.poly("lit_night", [(cx - 5.6, top_y + 11), (cx, top_y + 5.0), (cx + 5.6, top_y + 11), (cx, top_y + 17.0)], "#FFE39C", a=0.74)
    # Upper-wall heritage cottage sash windows w/ flanking wooden shutters!
    uw_y = body_y + 11
    for ux in (x + 19, x + w - 45):
        c.rect("mid_architecture", ux - 5.5, uw_y, 4.8, 22, sign_accent)
        c.rect("mid_architecture", ux + 26.7, uw_y, 4.8, 22, sign_accent)
        c.rect("mid_architecture", ux - 1.5, uw_y - 1.5, 29, 25, trim_col)
        c.rect("mid_architecture", ux, uw_y, 26, 22, "#241F20")
        c.rect("lit_night", ux + 1.5, uw_y + 1.5, 23, 19, "#FFD580", a=0.76)
        c.rect("mid_architecture", ux + 12.2, uw_y, 1.6, 22, trim_col)
        c.rect("mid_architecture", ux, uw_y + 10.2, 26, 1.6, trim_col)
        c.rect("lit_night", ux + 12.2, uw_y, 1.6, 22, "#3A281D", a=0.84)
        c.rect("lit_night", ux, uw_y + 10.2, 26, 1.6, "#3A281D", a=0.84)
        # Small wooden window sill w/ autumn ivy accent
        c.rect("mid_architecture", ux - 2.5, uw_y + 21.5, 31, 3.0, "#5B3B26")
    # Small timber heritage year plaque centered between upper windows
    c.rect("mid_architecture", cx - 12, uw_y + 6, 24, 9.5, "#26211F")
    c.rect("mid_architecture", cx - 10, uw_y + 8, 20, 5.5, sign_accent)
    c.rect("lit_night", cx - 7, uw_y + 10.0, 14, 1.5, "#FFE6A8", a=0.72)
    # Heritage timber veranda awning + decorative corner brackets + posts
    aw_y = gy - 50
    c.path(
        "mid_architecture",
        f"M{x - 3},{aw_y}L{x + w + 3},{aw_y}L{x + w + 6},{aw_y + 10}L{x - 6},{aw_y + 10}Z",
        roof_col,
    )
    c.rect("mid_architecture", x - 6, aw_y + 9, w + 12, 2.2, roof_shade, a=0.80)
    # Painted gold-rush wooden fascia signboard centered on veranda parapet
    sg_w = min(w - 28, 76.0)
    sg_x = cx - sg_w * 0.5
    c.rect("mid_architecture", sg_x, aw_y - 10.5, sg_w, 10.5, sign_accent)
    c.rect("mid_architecture", sg_x + 2, aw_y - 8.5, sg_w - 4, 6.5, "#231E1B", a=0.78)
    c.rect("lit_night", sg_x + 8, aw_y - 6.0, sg_w - 16, 1.8, "#FFE6A8", a=0.72)
    # Veranda posts & filigree knee brackets
    for px_p in (x + 5, x + w - 8.5):
        c.rect("mid_architecture", px_p, aw_y + 10, 3.6, gy - aw_y - 10, trim_col)
        c.path("mid_architecture", f"M{px_p + 3.6},{aw_y + 11}L{px_p + 11},{aw_y + 11}L{px_p + 3.6},{aw_y + 19}Z", trim_col, a=0.82)
        c.path("mid_architecture", f"M{px_p},{aw_y + 11}L{px_p - 7.5},{aw_y + 11}L{px_p},{aw_y + 19}Z", trim_col, a=0.82)
    # Central heritage plank door + glowing transom
    dx = cx - 10.5
    c.rect("mid_architecture", dx - 1.5, gy - 36, 24, 36, trim_col)
    c.rect("mid_architecture", dx, gy - 30, 21, 30, sign_accent)
    c.rect("mid_architecture", dx + 3, gy - 26, 6.5, 9, "#36251A")
    c.rect("lit_night", dx + 3.8, gy - 25.2, 4.9, 7.4, "#FFD98A", a=0.72)
    c.rect("mid_architecture", dx + 11.5, gy - 26, 6.5, 9, "#36251A")
    c.rect("lit_night", dx + 12.3, gy - 25.2, 4.9, 7.4, "#FFD98A", a=0.72)
    c.ellipse("mid_architecture", dx + 17.5, gy - 14, 1.3, 1.3, "#E8BA56")
    c.rect("mid_architecture", dx, gy - 35, 21, 4.2, "#241E1B")
    c.rect("lit_night", dx + 1.5, gy - 34, 18, 2.5, "#FFE8A8", a=0.78)
    # Flanking multipane sash windows w/ glowing interiors, shelves & flower boxes
    win_w = max(24.0, (w - 58) * 0.44)
    for w_side, wx in [(0, x + 13), (1, x + w - 13 - win_w)]:
        wy_w = gy - 33
        c.rect("mid_architecture", wx - 2, wy_w - 2, win_w + 4, 24, trim_col)
        c.rect("mid_architecture", wx, wy_w, win_w, 20, "#241F20")
        c.rect("lit_night", wx + 1.5, wy_w + 1.5, win_w - 3, 17, "#FFD27A", a=0.78)
        # Interior shelf / bakery silhouette
        c.rect("lit_night", wx + 3, wy_w + 12, win_w - 6, 2.0, "#4A2E1B", a=0.68)
        c.ellipse("lit_night", wx + win_w * 0.5, wy_w + 6.5, 3.0, 1.8, "#FFF2C4", a=0.88)
        # Sash mullions
        c.rect("mid_architecture", wx + win_w * 0.5 - 0.8, wy_w, 1.6, 20, trim_col)
        c.rect("mid_architecture", wx, wy_w + 9.5, win_w, 1.6, trim_col)
        c.rect("lit_night", wx + win_w * 0.5 - 0.8, wy_w, 1.6, 20, "#3A281D", a=0.84)
        c.rect("lit_night", wx, wy_w + 9.5, win_w, 1.6, "#3A281D", a=0.84)
        # Flower box brimming w/ crimson/gold marigolds
        c.rect("mid_architecture", wx - 2, wy_w + 19.5, win_w + 4, 4.8, "#5D3B26")
        for fi in range(5):
            fx = wx + 2.5 + fi * (win_w - 5) / 4.0
            c.ellipse("mid_architecture", fx, wy_w + 18.4, 3.0, 2.3, "#3D5B34")
            c.ellipse("mid_architecture", fx + 0.4, wy_w + 17.8, 1.7, 1.4, "#E05A38" if (fi + w_side) % 2 == 0 else "#F4C244")
    # Hanging brass veranda lantern casting warm pool
    lx_h = cx + 22
    c.rect("mid_architecture", lx_h - 0.6, aw_y + 10, 1.2, 4.5, "#231E1C")
    c.ellipse("lit_night", lx_h, aw_y + 16.8, 2.6, 3.2, "#FFF4C4", a=0.95)
    c.glow_halo(lx_h, aw_y + 16.8, 14, "#FFE69C", "#E0882C", 0.34)
    # Crisp schist foundation skirting
    c.rect("mid_architecture", x - 1, gy - 4.5, w + 2, 4.5, "#5C564E")


def _draw_autumn_tree(
    c: PlaceSceneCanvas, x: float, gy: float, h: float, w: float, palette: list[str], seed: int, is_poplar: bool = False
) -> None:
    rng = random.Random(seed)
    c.ellipse("near_street", x, gy + 1, 10 if is_poplar else 16, 2.8, "#2C2018", a=0.30)
    if is_poplar:
        c.rect("near_street", x - 2.2, gy - h * 0.36, 4.4, h * 0.36, "#584638")
        for i in range(26):
            t = i / 25.0
            py = gy - h * (0.18 + t * 0.80)
            rw = (w * 0.52) * (math.sin(t * math.pi) ** 0.78) + 3.0
            ox = rng.uniform(-rw * 0.28, rw * 0.28)
            c.ellipse("near_street", x + ox + 1.6, py + 1.0, rw * 0.62, 5.6, palette[0], a=0.90)
            c.ellipse("near_street", x + ox - 1.4, py - 0.8, rw * 0.56, 4.8, palette[(i % (len(palette) - 1)) + 1], a=0.92)
    else:
        # Spreading Otago autumn oak / willow w/ forked boughs
        c.path("near_street", f"M{x - 4},{gy}Q{x - 2},{gy - h * 0.30},{x - 10},{gy - h * 0.56}L{x - 6},{gy - h * 0.56}Q{x},{gy - h * 0.34},{x + 2},{gy - h * 0.42}Q{x + 6},{gy - h * 0.30},{x + 12},{gy - h * 0.52}L{x + 15},{gy - h * 0.50}Q{x + 4},{gy - h * 0.28},{x + 4},{gy}Z", "#4E3A2C")
        for i in range(28):
            ang = rng.uniform(0, math.tau)
            dist = rng.uniform(0.0, 1.0) ** 0.65
            px = x + math.cos(ang) * w * 0.46 * dist
            py = gy - h * 0.64 + math.sin(ang) * h * 0.34 * dist
            c.ellipse("near_street", px + 1.5, py + 1.2, rng.uniform(7, 13), rng.uniform(5.5, 9.5), palette[i % 2], a=0.88)
            c.ellipse("near_street", px - 1.2, py - 0.8, rng.uniform(5.5, 10), rng.uniform(4.2, 7.6), palette[(i % (len(palette) - 1)) + 1], a=0.92)
    for _ in range(5):
        c.ellipse("near_street", x + rng.uniform(-w * 0.55, w * 0.55), gy - rng.uniform(6, h * 0.55), 2.1, 1.1, palette[-1], a=0.82)


def _draw_sky_and_arrowtown(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    hill_base = gy - 26
    # Crisp Southern Lakes autumn alpenglow sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, hill_base + 12, grad=lin_grad(0, 0, 0, hill_base + 12, "#1F3562", "#F2A87C", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, hill_base - 36, grad=lin_grad(0, 44, 0, hill_base + 12, "#8A6284", "#FFE9C6", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 118, 174, 152, grad=rad_grad(480, 118, 174, "#FFF6DE", "#E88A62", 0.36, 0.0))
    c.cirrus_streak(196, 20, 210, 2.8, "#FDE4D4", 0.30)
    c.cirrus_streak(762, 24, 198, 2.8, "#E8D2DC", 0.28)
    c.cumulus_bank(240, 44, 150, 11, "#4C4068", "#BC7878", "#FFE8C4", a=0.34, seed=220)
    c.cumulus_bank(728, 42, 154, 11, "#463C64", "#B27074", "#FADCC0", a=0.34, seed=71)
    mx, my = 868.0, 22.0
    c.path("sky_haze", f"M{_r(mx - 3.4)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.4)},{_r(my + 6.4)}Q{_r(mx + 1.2)},{_r(my)},{_r(mx - 3.4)},{_r(my - 6.4)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 15, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(22003)
    for i in range(58):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 52)
        rad = rng_s.uniform(1.05, 1.45) if i % 4 == 0 else rng_s.uniform(0.68, 0.95)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Distant Otago mountain crestline behind Arrow Hills (soft atmospheric haze)
    c.path(
        "far_horizon",
        f"M0,{hill_base + 4}L110,{hill_base - 92}L228,{hill_base - 118}L346,{hill_base - 88}L468,{hill_base - 126}L592,{hill_base - 96}L718,{hill_base - 120}L848,{hill_base - 86}L960,{hill_base - 68}L960,{hill_base + 8}L0,{hill_base + 8}Z",
        "#6D6A8A",
        a=0.72,
    )
    c.poly("far_horizon", [(468, hill_base - 126), (346, hill_base - 88), (456, hill_base - 52)], "#D4B8BC", a=0.45)
    c.poly("far_horizon", [(718, hill_base - 120), (592, hill_base - 96), (702, hill_base - 54)], "#CCB0B6", a=0.42)
    # World-famous ARROWTOWN autumn hills ablaze in layered crimson, copper, gold & olive tussock!
    c.path(
        "far_horizon",
        f"M0,{hill_base + 8}Q140,{hill_base - 92},294,{hill_base - 54}Q458,{hill_base - 102},618,{hill_base - 60}Q788,{hill_base - 100},960,{hill_base - 48}L960,{gy + 4}L0,{gy + 4}Z",
        grad=lin_grad(0, hill_base - 98, 0, gy, "#846238", "#4D462E"),
    )
    # Soft autumn mist band separating distant hills from village grove
    c.rect("far_horizon", 0, hill_base - 30, PLACE_VB_W, 28, grad=lin_grad(0, hill_base - 30, 0, hill_base - 2, "#F6D4B8", "#F6D4B8", 0.0, 0.22))
    # Rich dense tapestry of overlapping gouache autumn hillside forest (zero floating polka dots!)
    rng_h = random.Random(22055)
    # Continuous layered hillside foliage ridges from back crest down to river valley
    ridge_bands = [
        (0.76, ["#8D3A28", "#B4502A", "#9E4626", "#74482A"]),
        (0.54, ["#C25B28", "#D97C2E", "#AA3D24", "#6E5A30"]),
        (0.32, ["#D8822A", "#E6A834", "#BE4E28", "#5B6432"]),
        (0.12, ["#9C4E26", "#C8782C", "#DFB238", "#4A562C"]),
    ]
    for band_idx, (t_y, b_cols) in enumerate(ridge_bands):
        for hx in range(298, 660, 14):
            jitter_x = rng_h.uniform(-6, 6)
            cx_h = hx + jitter_x
            crest_y = hill_base - 52 - 36 * abs(math.sin(cx_h * 0.0085))
            hy = gy - 28 - (gy - 28 - crest_y) * t_y + rng_h.uniform(-4.5, 4.5)
            # Pointed larch / spruce silhouette mixed with soft autumn deciduous crown
            if (hx + band_idx * 7) % 42 == 0:
                sh_t = rng_h.uniform(14, 22)
                c.poly("far_horizon", [(cx_h - 6.5, hy + 8), (cx_h, hy - sh_t), (cx_h + 6.5, hy + 8)], rng_h.choice(["#3A4C32", "#4B5630", "#7E3E22"]), a=0.92)
            else:
                rw_h = rng_h.uniform(12, 20)
                rh_h = rng_h.uniform(8, 13)
                c.ellipse("far_horizon", cx_h + 1.5, hy + 1.5, rw_h, rh_h, b_cols[0], a=0.90)
                c.ellipse("far_horizon", cx_h - 1.5, hy - 1.0, rw_h * 0.84, rh_h * 0.80, rng_h.choice(b_cols), a=0.92)
    # Soft warm golden valley mist nestled above Arrow River
    c.rect("far_horizon", 310, gy - 50, 340, 22, grad=lin_grad(0, gy - 50, 0, gy - 28, "#F5D0B2", "#F5D0B2", 0.0, 0.24))

    # Clear stony Arrow River creek winding toward the foreground under split-rail timber bridge!
    c.path(
        "mid_water",
        f"M384,{gy + 2}Q444,{gy - 22},472,{gy - 38}L504,{gy - 38}Q518,{gy - 20},594,{gy + 2}Z",
        grad=lin_grad(480, gy - 38, 480, gy + 2, "#356684", "#1B4460"),
    )
    for gi_w in range(16):
        wy_g = gy - 34 + gi_w * 2.1
        c.wave_glint("mid_water", 472 + (gi_w % 3 - 1) * 18, wy_g, 18 + (gi_w % 4) * 5, 1.0, "#D8EFFA" if gi_w % 2 == 0 else "#FFE4BE", 0.38)
    # Mossy schist riverbank boulders & golden tussock grass clumps anchoring bridge abutments
    for bx_r, by_r, rw_r, rh_r in [(414, gy - 12, 13, 7), (426, gy - 9, 9, 5), (550, gy - 10, 12, 6.5), (564, gy - 8, 8, 4.5)]:
        c.ellipse("mid_water", bx_r, by_r, rw_r, rh_r, "#7A746A")
        c.ellipse("mid_water", bx_r - 1.5, by_r - 1.5, rw_r * 0.72, rh_r * 0.56, "#9A9386", a=0.72)
    for tx_g in (406, 434, 544, 572):
        for blade in (-4, 0, 4):
            c.path("mid_water", f"M{tx_g + blade * 0.5},{gy - 6}Q{tx_g + blade * 1.4},{gy - 16},{tx_g + blade * 2.0},{gy - 19}Q{tx_g + blade * 0.8},{gy - 13},{tx_g + blade * 0.5 + 1.4},{gy - 6}Z", "#C89B48")
    # Quaint Arrowtown rustic timber creek footbridge w/ solid deck, stone piers & arched rail!
    c.rect("mid_water", 418, gy - 20, 12, 18, "#6E685F")
    c.rect("mid_water", 548, gy - 20, 12, 18, "#6E685F")
    c.path("mid_water", f"M420,{gy - 21}Q488,{gy - 30},556,{gy - 21}L556,{gy - 14}Q488,{gy - 23},420,{gy - 14}Z", "#6E4D34")
    c.path("mid_water", f"M420,{gy - 21}Q488,{gy - 30},556,{gy - 21}L556,{gy - 19}Q488,{gy - 28},420,{gy - 19}Z", "#9E7452")
    c.path("mid_water", f"M420,{gy - 30}Q488,{gy - 39},556,{gy - 30}L556,{gy - 27.6}Q488,{gy - 36.6},420,{gy - 27.6}Z", "#8C6648")
    for bxp in range(424, 556, 15):
        arch_o = -8.6 * math.sin(((bxp - 420) / 136.0) * math.pi)
        c.rect("mid_water", bxp, gy - 30 + arch_o, 2.4, 15, "#4A3322")

    # Flanking Buckingham Street 1860s gold-rush cottages!
    _draw_gold_rush_cottage(c, 12, 152, 108, "#EAE0CC", "#C4B49A", "#3F6452", "#294436", "#F4EFE2", False, "#8E3428", 2201)
    _draw_gold_rush_cottage(c, 180, 144, 114, "#D6664C", "#A04432", "#3E4A56", "#2A323C", "#F2EAD8", False, "#2F4E3E", 2202)
    _draw_gold_rush_cottage(c, 626, 150, 114, "#E2C088", "#B5925E", "#7B3A32", "#522420", "#F6EFE2", False, "#324F58", 2203)
    # Iconic historic Otago stacked-schist Miners' Stone Hut on far right!
    _draw_gold_rush_cottage(c, 792, 154, 112, "#8A8276", "#645E54", "#46505A", "#2E363E", "#C8C0B2", True, "#A63228", 2204)

    # White heritage picket fence framing creek approach & gold-rush props!
    for f_start, f_end in [(328, 412), (562, 622)]:
        c.rect("near_street", f_start, gy - 11, f_end - f_start, 1.8, "#EDE6D8")
        c.rect("near_street", f_start, gy - 5.5, f_end - f_start, 1.6, "#DFD6C6")
        for px_f in range(f_start + 3, f_end, 7):
            c.path("near_street", f"M{px_f},{gy}L{px_f},{gy - 13}L{px_f + 1.8},{gy - 15.6}L{px_f + 3.6},{gy - 13}L{px_f + 3.6},{gy}Z", "#F5EFE2")
    # Iconic blazing Arrowtown autumn poplars & spreading oaks!
    _draw_autumn_tree(c, 172, gy, 102, 30, ["#B8741E", "#DF9C28", "#F2C440", "#F9DB68"], 22011, is_poplar=True)
    _draw_autumn_tree(c, 336, gy, 88, 48, ["#8C2D22", "#C4462A", "#E26C32", "#F2A83A"], 22012, is_poplar=False)
    _draw_autumn_tree(c, 608, gy, 92, 50, ["#946218", "#C88A24", "#E6B438", "#F6D458"], 22013, is_poplar=False)
    _draw_autumn_tree(c, 782, gy, 108, 32, ["#A83A22", "#D4582A", "#E88C30", "#F4BE42"], 22014, is_poplar=True)
    # Vintage wooden miners' wheelbarrow & golden panning dish placed cleanly IN FRONT of fence!
    wx_b = 368.0
    c.ellipse("near_street", wx_b + 2, gy + 1.5, 17, 2.6, "#2A1F18", a=0.34)
    c.ellipse("near_street", wx_b - 11, gy - 4.0, 4.8, 4.8, "#34261E")
    c.ellipse("near_street", wx_b - 11, gy - 4.0, 2.0, 2.0, "#8E7864")
    c.poly("near_street", [(wx_b - 11, gy - 6.5), (wx_b + 10, gy - 13.5), (wx_b + 13, gy - 6.5), (wx_b - 7, gy - 4.0)], "#7E5638")
    c.rect("near_street", wx_b + 6, gy - 6.5, 2.4, 6.5, "#4E3422")
    c.path("near_street", f"M{wx_b + 10},{gy - 11.5}L{wx_b + 22},{gy - 15.0}L{wx_b + 22},{gy - 12.8}L{wx_b + 10},{gy - 9.3}Z", "#5A3C26")
    c.ellipse("near_street", wx_b + 2, gy - 14.0, 5.8, 2.0, "#D4A030")
    c.ellipse("near_street", wx_b + 2, gy - 14.6, 4.4, 1.1, "#F6D464")

    # Heritage Victorian brass-capped Arrowtown streetlamps along Buckingham Street
    for lx_p in (158, 392, 578, 796):
        c.rect("near_street", lx_p - 2.8, gy - 5, 5.6, 5, "#2C2624")
        c.rect("near_street", lx_p - 1.5, gy - 42, 3.0, 38, "#352F2C")
        c.rect("near_street", lx_p - 4.4, gy - 48, 8.8, 2.0, "#24201E")
        c.ellipse("lit_night", lx_p, gy - 43.8, 3.8, 3.8, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 43.8, 16, "#FFE69C", "#E89834", 0.36)

    # Buckingham Street warm Otago gravel, schist flagstones & drifting autumn leaf carpet!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B09678", "#7B644D"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 6.5, "#8E7C69", a=0.92)
    rng = random.Random(220)
    # Schist sidewalk flagstones along upper curb band
    fx_s = 4.0
    while fx_s < PLACE_VB_W - 10:
        fw = rng.uniform(22, 42)
        c.rect("ground_surface", fx_s, gy + 7.5, fw, 14.0, rng.choice(["#9E8E7C", "#8C7D6C", "#AD9C88", "#837565"]), a=0.72)
        fx_s += fw + 2.2
    # River-gravel flecks across street plane
    for gi in range(620):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 23, 318), 2.1 if gi % 4 == 0 else 1.3, 1.0, "#F4E8D4" if gi % 2 else "#3E2E22", a=0.22)
    # Rich carpet of fallen crimson, burnt-orange & golden Arrowtown autumn leaves
    leaf_cols = ["#D8462A", "#E87A2E", "#F2BA3E", "#F8D862", "#B83424"]
    for _ in range(112):
        lx_l = rng.uniform(20, 940)
        ly_l = rng.uniform(gy + 8, gy + 64)
        c.ellipse("ground_surface", lx_l, ly_l, rng.uniform(1.8, 3.1), rng.uniform(1.0, 1.7), rng.choice(leaf_cols), a=0.86)
    for lx_p in (88, 158, 252, 392, 578, 700, 796, 872):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE2A2", "#7B644D", 0.24, 0.0))


def build_arrowtown() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "nz/queenstown/arrowtown",
        "Arrowtown",
        "Buckingham Street · Autumn Hills · Gold-Rush Cottages · Arrow River",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_arrowtown(c)
    return c.to_scene_dict()
