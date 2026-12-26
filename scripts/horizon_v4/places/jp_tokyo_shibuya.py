"""#189 Japan · Tokyo · Shibuya — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Shibuya Scramble Crossing, Shibuya 109 & Hachikō:
  - Electric violet-indigo-coral Shibuya twilight sky with drifting cumulus
    banks, glowing crescent moon & Random(18902) starfield
  - Iconic central hero landmarks:
      • Cylindrical SHIBUYA 109-inspired gleaming glass drum tower with tiered
        illuminated crown bands & rooftop mast
      • Elevated steel JR viaduct with lime-green & silver Yamanote Line train
      • Curved corner QFRONT glass media facade with luminous abstract geometric
        editorial poster panels (zero gibberish text!)
  - Ground-level storytelling:
      • Faithful bronze HACHIKŌ statue seated on its granite plinth beneath a
        soft blossoming sakura planter
      • Crisp multi-way Shibuya SCRAMBLE zebra crosswalk radiating across wet
        asphalt streaked with cyan, magenta & amber neon reflections!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _media_tower(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    base_col_a = "#404862" if is_left else "#4A4460"
    base_col_b = "#262A3C" if is_left else "#2C283E"
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, base_col_a, base_col_b))
    c.rect("mid_architecture", x - 2, top_y - 4, w + 4, 4.5, "#2C3042")
    # Rooftop railing, truss gantry & glowing aviation beacons
    c.rect("mid_architecture", x + 6, top_y - 11, w - 12, 1.5, "#687088")
    for rx_t in range(int(x + 8), int(x + w - 6), 14):
        c.rect("mid_architecture", rx_t, top_y - 11, 1.3, 7.0, "#687088")
    c.rect("mid_architecture", x + w * 0.5 - 1.2, top_y - 26, 2.4, 22, "#7C8298")
    c.ellipse("lit_night", x + w * 0.5, top_y - 27, 2.2, 2.2, "#FF6858", a=0.95)
    c.glow_halo(x + w * 0.5, top_y - 27, 14, "#FF9A80", "#E84838", 0.36)
    # Recessed curtain-wall office windows on upper section
    for fl in range(2):
        wy = top_y + 10 + fl * 18
        for ci in range(4):
            wx = x + 12 + ci * ((w - 24 - 28) / 3.0)
            c.rect("mid_architecture", wx, wy, 28, 13, "#1C2232")
            if (fl + ci + int(x)) % 3 != 0:
                c.rect("lit_night", wx + 1.5, wy + 1.5, 25, 10, "#C6E8F8" if (ci + fl) % 2 == 0 else "#FFE4A6", a=0.70)
            c.rect("mid_architecture", wx + 13.4, wy, 1.2, 13, "#364054")
            c.rect("lit_night", wx + 13.4, wy, 1.2, 13, "#2E3648", a=0.80)
    # Giant luminous Shibuya abstract geometric media screens (visible BOTH day & night, zero gibberish!)
    sx, sy, sw, sh = x + 10, top_y + 50, w - 20, 48
    c.rect("mid_architecture", sx - 2, sy - 2, sw + 4, sh + 4, "#1E1C28")
    if is_left:
        c.rect("mid_architecture", sx, sy, sw, sh, grad=lin_grad(sx, sy, sx + sw, sy + sh, "#3CC2D4", "#3258A8"))
        c.ellipse("mid_architecture", sx + sw * 0.32, sy + sh * 0.52, 14, 14, "#F6D874")
        c.poly("mid_architecture", [(sx + sw * 0.54, sy + sh - 4), (sx + sw * 0.72, sy + 8), (sx + sw * 0.90, sy + sh - 4)], "#EE6A88")
        c.rect("lit_night", sx, sy, sw, sh, grad=lin_grad(sx, sy, sx + sw, sy + sh, "#5CE4F0", "#4A78DC"), a=0.82)
        c.ellipse("lit_night", sx + sw * 0.32, sy + sh * 0.52, 14, 14, "#FFE688", a=0.90)
        c.poly("lit_night", [(sx + sw * 0.54, sy + sh - 4), (sx + sw * 0.72, sy + 8), (sx + sw * 0.90, sy + sh - 4)], "#FF7894", a=0.88)
        for dy_m in (16, 32):
            c.rect("mid_architecture", sx, sy + dy_m, sw, 1.4, "#1E3048", a=0.45)
            c.rect("lit_night", sx, sy + dy_m, sw, 1.4, "#1E3048", a=0.45)
    else:
        c.rect("mid_architecture", sx, sy, sw, sh, grad=lin_grad(sx, sy, sx + sw, sy + sh, "#F06A7E", "#8A4498"))
        c.rect("mid_architecture", sx + 10, sy + 10, sw * 0.42, 28, "#F8D88A")
        c.ellipse("mid_architecture", sx + sw * 0.74, sy + sh * 0.50, 14, 14, "#5CE0DA")
        c.rect("lit_night", sx, sy, sw, sh, grad=lin_grad(sx, sy, sx + sw, sy + sh, "#FF8A9A", "#A85CC0"), a=0.82)
        c.rect("lit_night", sx + 10, sy + 10, sw * 0.42, 28, "#FFE69C", a=0.84)
        c.ellipse("lit_night", sx + sw * 0.74, sy + sh * 0.50, 14, 14, "#6CF0E8", a=0.88)
        for dx_m in (sw * 0.33, sw * 0.66):
            c.rect("mid_architecture", sx + dx_m, sy, 1.4, sh, "#381C3E", a=0.35)
            c.rect("lit_night", sx + dx_m, sy, 1.4, sh, "#381C3E", a=0.35)
    c.glow_halo(sx + sw * 0.5, sy + sh * 0.5, 54, "#74EAF6" if is_left else "#FF9AB4", "#4270C8" if is_left else "#A04CA8", 0.24)
    # Projecting vertical Shibuya neon blade signs on plaza-facing edge
    sbx = x + (w - 4 if is_left else -12)
    for bi, (by_o, bh_o, bcol) in enumerate([(top_y + 16, 38, "#FF7868"), (top_y + 62, 44, "#5CE4F0"), (top_y + 114, 34, "#FFE278")]):
        c.rect("mid_architecture", sbx, by_o, 16, bh_o, "#24202C")
        c.rect("mid_architecture", sbx + 2, by_o + 2, 12, bh_o - 4, bcol)
        c.rect("lit_night", sbx + 2, by_o + 2, 12, bh_o - 4, bcol, a=0.88)
        for gi in range(3):
            c.rect("mid_architecture", sbx + 4.2, by_o + 6 + gi * 9.5, 7.6, 4.5, "#281C28", a=0.65)
            c.rect("lit_night", sbx + 4.2, by_o + 6 + gi * 9.5, 7.6, 4.5, "#281C28", a=0.75)
        c.glow_halo(sbx + 8, by_o + bh_o * 0.5, 16, bcol, bcol, 0.26)
    # Ground-floor flagship café / bookstore glass frontage with interior pendants
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#1E1C24")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#FFE2A2" if is_left else "#C6E8F6", a=0.64)
    c.rect("mid_architecture", x + 6, gy - 46, w - 12, 4.0, "#8C8494")
    for mi_g in (x + 56, x + w * 0.5, x + w - 56):
        c.rect("mid_architecture", mi_g - 1.2, gy - 40, 2.4, 36, "#32303C")
        c.rect("lit_night", mi_g - 1.2, gy - 40, 2.4, 36, "#282632", a=0.84)
    for pi in range(3):
        px_i = x + 38 + pi * ((w - 76) / 2.0)
        c.rect("mid_architecture", px_i - 0.6, gy - 40, 1.2, 8.0, "#24222C")
        c.ellipse("lit_night", px_i, gy - 30.5, 3.0, 2.2, "#FFF8D8", a=0.94)


def _shibuya_109_cylinder(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    # Iconic gleaming silver-white cylindrical SHIBUYA 109 tower drum!
    c.rect("mid_landmark", cx - 32, gy - 156, 64, 156, grad=lin_grad(cx - 32, gy - 156, cx + 32, gy, "#D8D6E0", "#767A92"))
    # Cylindrical rounded upper drum cap & illuminated crimson/pink halo crown
    c.rect("mid_landmark", cx - 34, gy - 158, 68, 6.0, "#EFEBF4")
    c.rect("mid_landmark", cx - 28, gy - 170, 56, 12, "#464B62")
    c.rect("mid_landmark", cx - 26, gy - 166, 52, 6.0, "#F0587A")
    c.rect("lit_night", cx - 26, gy - 166, 52, 6.0, "#FF6E92", a=0.92)
    c.glow_halo(cx, gy - 163, 28, "#FF8CA8", "#C83C68", 0.34)
    c.rect("mid_landmark", cx - 1.5, gy - 196, 3.0, 26, "#A6A8BA")
    c.ellipse("lit_night", cx, gy - 197, 2.2, 2.2, "#FF6E58", a=0.96)
    # Tiered curved horizontal window bands wrapping cylinder with vertical steel flutes
    for fl in range(9):
        wy = gy - 144 + fl * 13.5
        c.rect("mid_landmark", cx - 28, wy, 56, 6.2, "#2A3244")
        if fl % 2 == 0:
            c.rect("lit_night", cx - 24, wy + 1.2, 48, 3.8, "#FFE6A8" if fl % 4 == 0 else "#A8E6F4", a=0.72)
        else:
            c.rect("lit_night", cx - 18, wy + 1.2, 36, 3.8, "#CBE6F8", a=0.58)
        for mx_c in (-18, -6, 6, 18):
            c.rect("mid_landmark", cx + mx_c, wy, 1.2, 6.2, "#3E485E")
    # Vertical cylindrical specular sheen rib along sunlit left side
    c.rect("mid_landmark", cx - 22, gy - 152, 4.0, 124, "#FAF8FE", a=0.22)
    # Lower podium canopy wrapping corner base
    c.rect("mid_landmark", cx - 36, gy - 28, 72, 28, "#4A4E62")
    c.rect("lit_night", cx - 30, gy - 22, 60, 14, "#FFD892", a=0.74)


def _yamanote_viaduct(c: PlaceSceneCanvas, gy: float) -> None:
    vy = gy - 54
    # Concrete elevated JR Yamanote rail viaduct spanning background plaza
    c.rect("mid_landmark", 196, vy, 568, 12, "#5E5A6A")
    c.rect("mid_landmark", 196, vy + 10, 568, 2.8, "#3B3846")
    # Viaduct acoustic noise barrier railing & subtle underside accent lights
    c.rect("mid_landmark", 196, vy - 3.5, 568, 1.4, "#8E8A9A")
    for rp in range(204, 760, 18):
        c.rect("mid_landmark", rp, vy - 3.5, 1.2, 3.5, "#7C7888")
    for px_v in (236, 326, 416, 544, 634, 724):
        c.rect("mid_landmark", px_v - 4.5, vy + 12, 9.0, gy - (vy + 12), "#4A4656")
        c.rect("mid_landmark", px_v - 6.0, vy + 12, 12.0, 3.5, "#6E6A7C")
        c.rect("mid_landmark", px_v - 2.0, vy + 16, 4.0, 2.0, "#7C788A")
    # Overhead steel catenary gantries & wire
    for gx_c in (270, 480, 690):
        c.rect("mid_landmark", gx_c - 1.5, vy - 28, 3.0, 28, "#3A3846")
    c.rect("mid_landmark", 200, vy - 24, 560, 1.4, "#2A2834", a=0.60)
    # Iconic silver-and-lime-green JR Yamanote Line commuter train!
    tx, tw = 278, 198
    c.rect("mid_landmark", tx, vy - 22, tw, 22, "#E8ECF0")
    c.rect("mid_landmark", tx, vy - 7, tw, 4.2, "#7AC043")
    c.rect("mid_landmark", tx, vy - 20.5, tw, 2.2, "#7AC043")
    c.rect("mid_landmark", tx - 1, vy - 24, tw + 2, 3.0, "#9CA2AC")
    for ci in range(3):
        cx_t = tx + 6 + ci * 64
        if ci > 0:
            c.rect("mid_landmark", cx_t - 4, vy - 22, 3.0, 22, "#323640")
        for wi in range(4):
            c.rect("mid_landmark", cx_t + wi * 14.5, vy - 17, 11.5, 8.2, "#28323E")
            c.rect("lit_night", cx_t + wi * 14.5 + 1.0, vy - 16, 9.5, 6.2, "#FFE6A2", a=0.86)


def _hachiko_statue(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    # Faithful bronze Akita dog HACHIKŌ statue seated on a granite plinth!
    c.rect("near_street", x - 14, gy - 12, 28, 12, "#8A848E")
    c.rect("near_street", x - 16, gy - 14, 32, 2.6, "#ABA4AE")
    c.rect("near_street", x - 10, gy - 8, 20, 4.0, "#5C5660")
    # Seated Akita bronze silhouette: curled tail, stout chest, pointed ears
    c.path(
        "near_street",
        f"M{x - 7},{gy - 14}L{x - 9},{gy - 22}Q{x - 8},{gy - 29},{x - 3},{gy - 30}L{x + 2},{gy - 34}L{x + 4},{gy - 38}L{x + 6},{gy - 34}L{x + 9},{gy - 36}L{x + 9},{gy - 31}Q{x + 11},{gy - 28},{x + 6},{gy - 26}L{x + 6},{gy - 14}Z",
        "#6E5840",
    )
    c.path("near_street", f"M{x - 7},{gy - 20}Q{x - 13},{gy - 22},{x - 10},{gy - 28}Q{x - 7},{gy - 26},{x - 6},{gy - 20}Z", "#5A4632")
    # Soft golden warm highlight along bronze shoulder
    c.ellipse("near_street", x + 3.0, gy - 26, 2.6, 3.8, "#9B7E58", a=0.65)
    c.glow_halo(x, gy - 26, 18, "#FFE6A8", "#C89242", 0.22)


def _sakura_planter(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    c.rect("near_street", x - 20, gy - 8, 40, 8, "#6A6470")
    c.rect("near_street", x - 22, gy - 10, 44, 2.4, "#8E8894")
    c.path("near_street", f"M{x - 3.0},{gy - 9}Q{x - 6},{gy - 42},{x - 14},{gy - 66}L{x - 11},{gy - 66}Q{x - 3},{gy - 42},{x + 3.0},{gy - 9}Z", "#4D3834")
    c.path("near_street", f"M{x - 4},{gy - 36}Q{x + 8},{gy - 52},{x + 16},{gy - 62}L{x + 18},{gy - 60}Q{x + 10},{gy - 48},{x - 1},{gy - 34}Z", "#4D3834")
    for ox, oy, rx, ry, col in [
        (-16, -66, 16, 8.5, "#D98EA6"), (16, -62, 15, 8.0, "#E4A0B6"),
        (0, -76, 20, 9.5, "#F6C8D6"), (-6, -60, 14, 7.0, "#BA7088"),
    ]:
        c.ellipse("near_street", x + ox, gy + oy, rx, ry, col)
    rng_s = random.Random(int(x) * 17 + 9)
    for _ in range(56):
        c.ellipse("near_street", x + rng_s.uniform(-34, 34), gy - 70 + rng_s.uniform(-18, 16), rng_s.uniform(1.6, 3.2), rng_s.uniform(1.0, 1.9), "#FCE6EE" if rng_s.random() < 0.6 else "#F6BCD0", a=0.88)


def _draw_sky_and_shibuya(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Electric Shibuya rain-wash violet-indigo-coral dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#14183C", "#E27E80", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#72447C", "#FFD6B8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 122, 146, 146, grad=rad_grad(480, 122, 146, "#FFEED2", "#D87684", 0.32, 0.0))
    c.cirrus_streak(190, 24, 200, 3.0, "#F2C8CE", 0.26)
    c.cirrus_streak(760, 22, 190, 3.0, "#D4C6E6", 0.26)
    c.cumulus_bank(250, 50, 164, 13, "#463664", "#9E648E", "#F8D8C2", a=0.38, seed=41)
    c.cumulus_bank(718, 46, 166, 13, "#3E2E5C", "#945A84", "#F4D0BC", a=0.38, seed=83)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(18902)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Background Shibuya high-rises framing Shibuya 109!
    sky_towers = [
        (206, 36, 118), (246, 32, 92), (284, 38, 136), (326, 30, 108), (362, 42, 84),
        (556, 38, 122), (598, 30, 94), (634, 42, 140), (680, 32, 106), (716, 38, 128),
    ]
    for tx_t, tw_t, th_t in sky_towers:
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t, th_t, "#3A3C58", a=0.94)
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t * 0.28, th_t, "#5A5C7E", a=0.45)
        c.rect("mid_landmark", tx_t + 2, gy - 6 - th_t, tw_t - 4, 4.0, "#2E3046")
        if th_t >= 118:
            c.rect("mid_landmark", tx_t + tw_t * 0.5 - 0.8, gy - 18 - th_t, 1.6, 12, "#7C7E98")
            c.ellipse("lit_night", tx_t + tw_t * 0.5, gy - 19 - th_t, 1.5, 1.5, "#FF6E58", a=0.90)
        for wr in range(3, int(th_t // 10)):
            c.rect("mid_landmark", tx_t + 2, gy - 4 - wr * 9.5, tw_t - 4, 1.0, "#2C2E44", a=0.42)
            for wc in range(3):
                if ((tx_t + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", tx_t + 3.5 + wc * ((tw_t - 7) / 3.0), gy - 2 - wr * 9.5, (tw_t - 12) / 3.0, 2.2, "#FFD880" if (wr + wc) % 2 else "#AEE8F8", a=0.62)

    # Hero Landmark: Cylindrical SHIBUYA 109 tower drum!
    _shibuya_109_cylinder(c, 504, gy)
    # Elevated JR Yamanote Line viaduct & iconic lime-green train!
    _yamanote_viaduct(c, gy)
    # Flanking luminous Shibuya QFRONT media towers & vertical neon blades!
    _media_tower(c, 6, 198, 76, True)
    _media_tower(c, 756, 198, 76, False)

    # Plaza details: Hachikō statue, sakura planter, pedestrian signal poles & guardrails!
    _sakura_planter(c, 250, gy - 1)
    _hachiko_statue(c, 320, gy - 1)
    # White pedestrian steel guardrails lining Hachikō plaza edge
    for gx0, gx1 in [(352, 424), (586, 658)]:
        c.rect("near_street", gx0, gy - 11, gx1 - gx0, 1.8, "#E6E4E8")
        c.rect("near_street", gx0, gy - 5.5, gx1 - gx0, 1.5, "#C8C6CC")
        for gp in range(gx0, gx1 + 1, 24):
            c.rect("near_street", gp - 1.0, gy - 12, 2.0, 12, "#D2D0D6")
    # Iconic glowing green/blue Japanese pedestrian walk-signal poles framing scramble!
    for sx_p in (224, 344, 672, 736):
        c.rect("near_street", sx_p - 1.8, gy - 48, 3.6, 48, "#343844")
        c.rect("near_street", sx_p - 5.0, gy - 48, 10.0, 16.0, "#242830")
        c.rect("lit_night", sx_p - 3.0, gy - 45, 6.0, 5.0, "#FF6458", a=0.40)
        c.rect("lit_night", sx_p - 3.0, gy - 38.5, 6.0, 5.0, "#4AE8B8", a=0.95)
        c.glow_halo(sx_p, gy - 36, 13, "#6EF8CE", "#28B894", 0.34)
    # Modern boulevard lamps
    for lx_p in (436, 574):
        c.rect("near_street", lx_p - 1.6, gy - 46, 3.2, 46, "#323846")
        c.rect("near_street", lx_p - 7.5, gy - 47.5, 15.0, 2.4, "#323846")
        c.ellipse("lit_night", lx_p, gy - 44.5, 4.0, 2.2, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 44.5, 16, "#FFE69C", "#E89834", 0.34)

    # Rain-slick Shibuya SCRAMBLE crossing asphalt & multi-directional zebra stripes!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#4D4E5E", "#2C2E3C"))
    # Central wide horizontal scramble stripes receding cleanly
    for zi in range(11):
        zx = 228 + zi * 48
        c.poly("ground_surface", [(zx, gy + 10), (zx + 28, gy + 10), (zx + 34 + (zx - 480) * 0.14, 314), (zx + (zx - 480) * 0.14, 314)], "#ECEAE6", a=0.72)
    # Cross-axis diagonal scramble bars hinting at iconic X-crossing!
    for di in range(6):
        dx_d = 260 + di * 68
        c.poly("ground_surface", [(dx_d, gy + 4), (dx_d + 22, gy + 4), (dx_d + 72, gy + 18), (dx_d + 50, gy + 18)], "#DCDAD6", a=0.32)
    # Vivid wet-asphalt neon reflection pools mirroring QFRONT cyan, 109 pink & amber!
    for rx_s, rw_s, col_s in [(136, 78, "#54E0EE"), (504, 64, "#FF6E92"), (824, 78, "#FF8CA8"), (320, 44, "#FFE096")]:
        c.ellipse("ground_surface", rx_s, gy + 36, rw_s, 20, grad=rad_grad(rx_s, gy + 36, rw_s, col_s, "#2C2E3C", 0.28, 0.0))
    rng = random.Random(189)
    for _ in range(28):
        rx_l = rng.uniform(40, 920)
        ry_l = rng.uniform(gy + 12, gy + 74)
        col_r = "#64F0FA" if rx_l < 300 else ("#FF88A4" if rx_l > 640 else "#FFE8A8")
        c.rect("lit_night", rx_l, ry_l, rng.uniform(24, 56), 1.6, col_r, a=0.22)
    for gi in range(860):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFEAEF" if gi % 2 else "#1C1E26", a=0.26)
    for _ in range(32):
        c.ellipse("ground_surface", rng.uniform(200, 320), rng.uniform(gy + 3, gy + 28), 2.2, 1.2, "#F6C2D2", a=0.72)
    # Subtle yellow tenji tactile edge dots along left & right sidewalk curbs
    for curb_x in (0, 760):
        c.rect("ground_surface", curb_x, gy + 1.5, 200, 4.2, "#E2B63C", a=0.82)


def build_shibuya() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/shibuya",
        "Shibuya",
        "Shibuya Scramble · 109 Drum · Yamanote Line · Hachikō",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_shibuya(c)
    return c.to_scene_dict()
