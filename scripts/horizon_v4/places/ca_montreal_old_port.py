"""#013 Montreal · Old Port (Vieux-Port de Montreal), Canada — v6.2 Master-Craft Scene.

Monument Valley x Studio Ghibli x St. Lawrence riverfront editorial plate matching #001-#012 v6.2:
  - Luminous St. Lawrence rose-amber sunset w/ triple light shafts, 4-bank cumulus clouds,
    wispy cirrus, gliding river gulls, evening crescent moon & Quebec stars
  - Wooded South Shore / Ile Sainte-Helene, distant Jacques-Cartier Bridge truss silhouette
    & 3D two-plane Habitat 67 stacked concrete cubes reflected across the St. Lawrence
  - Star waterfront landmarks (zero overlap with lamps or boats):
    * Towering white La Grande Roue de Montreal (double steel truss rim, lattice struts,
      16 radial spokes, teardrop glass cabins, rim-light bulbs & ticket pavilion)
    * Silver-tin Marche Bonsecours (ashlar limestone, ribbed dome w/ specular highlights,
      pediment tympanum medallion, fluted Doric columns, hanging Montreal banners & steps)
    * Tour de l'Horloge Clock Tower (weathered stone pier jetty, timber pilings, rusticated
      base, pilasters, 12-tick backlit clock dial w/ 5:45 hands, belvedere & beacon)
  - 4 unique 18th-century Rue Saint-Paul / Rue de la Commune cut-greystone facades (stepped
    fire-walls, chimneys, varied heights, wrought-iron balconies, 6-over-6 sashes, interior
    silhouettes, scalloped awnings w/ wall shadows, hanging shop signs & sidewalk planters)
  - Perspective-scaled irregular granite paves, cut-limestone quay coping, ornate railing,
    coiled-rope bollards, twin-globe heritage lamps, red quay bench & tucked cafe terraces
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _draw_sky_and_atmosphere(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 136, grad=lin_grad(0, 52, 0, 188, "#EE9B7E", "#FEE8C4", 0.0, 0.58))
    c.rect("sky_haze", 0, 118, PLACE_VB_W, 68, grad=lin_grad(0, 118, 0, 186, "#FFE2BC", "#FFF0D6", 0.0, 0.34))
    c.poly("sky_haze", [(222, 0), (392, 0), (492, 188), (288, 188)], grad=lin_grad(312, 0, 396, 188, "#FFE7BC", "#FFE7BC", 0.16, 0.0))
    c.poly("sky_haze", [(496, 0), (620, 0), (696, 188), (566, 188)], grad=lin_grad(560, 0, 634, 188, "#FFD8B6", "#FFD8B6", 0.11, 0.0))
    c.poly("sky_haze", [(250, 16), (318, 16), (356, 186), (272, 186)], grad=lin_grad(286, 16, 314, 186, "#FFF2D4", "#FFF2D4", 0.09, 0.0))
    for cx, cy, cw, ch, col, al in [
        (162, 22, 192, 4.4, "#FFE8D2", 0.32), (398, 36, 146, 3.4, "#FFF2DE", 0.26),
        (560, 20, 136, 3.0, "#FDE4D0", 0.24), (664, 30, 168, 4.0, "#FCDED0", 0.28),
        (830, 26, 138, 3.6, "#FCD6C4", 0.26),
    ]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(156, 56, 228, 30, "#9E90B4", "#D89FA8", "#FDE6CA", a=0.48, seed=4)
    c.cumulus_bank(784, 52, 232, 30, "#9688AA", "#D099A4", "#FCE0C6", a=0.46, seed=9)
    c.cumulus_bank(394, 68, 152, 20, "#A89CBA", "#E4B4B2", "#FFEBD0", a=0.28, seed=14)
    c.cumulus_bank(592, 74, 128, 16, "#ACA2C0", "#E2B6B0", "#FFEAD0", a=0.22, seed=21)
    for gx, gy_b, gs in [(336, 52, 0.88), (362, 42, 0.72), (596, 48, 0.82), (472, 38, 0.60), (618, 60, 0.56)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#46384C", a=0.54)
    # True quadratic-Bezier evening crescent moon (no SVG arc cmd; zero cutout disc!) & stars
    c.path("lit_night", "M563.5,19.0Q554.0,26.0,564.5,33.0Q572.5,33.5,574.0,29.5Q563.0,30.5,563.5,19.0Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(563, 27, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (st_x, st_y) in enumerate([
        (106, 18), (268, 14), (432, 22), (596, 15), (748, 24), (882, 14), (352, 30), (522, 10),
        (674, 28), (192, 34), (482, 20), (818, 22), (308, 24), (626, 36), (446, 12), (710, 14),
    ]):
        sr = 1.4 if i % 3 == 0 else (0.95 if i % 2 == 0 else 1.15)
        c.ellipse("lit_night", st_x, st_y, sr, sr, "#FFF8E4", a=0.56 + (i % 4) * 0.11)


def _draw_far_shore_habitat_and_river(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Far South Shore / Ile Sainte-Helene wooded profile + mist veil
    c.path("far_horizon", "M0,180Q260,152,480,164Q720,148,964,166L964,196L0,196Z", fill="#7B849E", a=0.68)
    c.path("far_horizon", "M246,180Q336,164,424,172Q540,160,644,171Q688,164,724,174L724,186L246,186Z", fill="#5E6E7C", a=0.66)
    for ti in range(28):
        tx = 252 + ti * 16.5 + _pseudo(ti, 4.2) * 5.0
        ty = 176 - _pseudo(ti, 9.1) * 5.5
        c.ellipse("far_horizon", tx, ty, 8.5, 5.2, "#4B5D6C" if ti % 2 == 0 else "#5A6C7A", a=0.72)
    c.rect("far_horizon", 244, 168, 480, 16, grad=lin_grad(0, 168, 0, 184, "#FFE6C4", "#FFE6C4", 0.0, 0.24))

    # Faint Jacques-Cartier Bridge steel truss silhouette in far right harbor haze (x=652..724)
    c.rect("far_horizon", 652, 162, 72, 1.8, "#6E788E", a=0.56)
    c.path("far_horizon", "M654,162Q688,144,722,162L722,164Q688,148,654,164Z", fill="#6E788E", a=0.48)
    for bp in (664, 678, 692, 706):
        c.rect("far_horizon", bp, 152 if bp in (678, 692) else 157, 1.2, 24, "#6E788E", a=0.46)
    for dl in (272, 294, 434, 448, 526, 542, 668, 686, 702):
        c.ellipse("lit_night", dl, 177.5, 1.0, 1.0, "#FFE4A4", a=0.72)

    # Shimmering St. Lawrence River surface w/ reflections & bow ripples!
    c.rect("mid_water", 244, 180, 480, 56, grad=lin_grad(480, 180, 480, 236, "#4D8EA4", "#1C4860"))
    c.rect("mid_water", 244, 180, 480, 7, grad=lin_grad(0, 180, 0, 187, "#E8BA9C", "#4D8EA4", 0.26, 0.0))
    # Inverted shimmering water reflections of Grande Roue, Habitat 67 & Bonsecours dome
    c.ellipse("mid_water", 312, 204, 24, 14, grad=rad_grad(312, 204, 24, "#F2EAE0", "#3D788C", 0.14, 0.0))
    c.rect("mid_water", 358, 182, 54, 14, grad=lin_grad(0, 182, 0, 196, "#DDD4C6", "#2B6074", 0.18, 0.0))
    c.ellipse("mid_water", 480, 198, 30, 14, grad=rad_grad(480, 198, 30, "#F0ECE4", "#2F667C", 0.16, 0.0))
    for i in range(28):
        c.wave_glint("mid_water", 256 + _pseudo(i, 2.3) * 452.0, 184 + _pseudo(i, 5.1) * 42.0, 18 + (i % 4) * 11, 1.25, "#DCF6FA", 0.34 + _pseudo(i, 8.7) * 0.20)
    for si in range(8):
        c.wave_glint("mid_water", 384 + (si % 3 - 1) * 18, 184 + si * 4.4, 22 + si * 3.5, 1.1, "#FFECC4", 0.28 - si * 0.022)
    c.rect("mid_water", 244, gy - 8, 480, 8, grad=lin_grad(0, gy - 8, 0, gy, "#143040", "#143040", 0.0, 0.42))

    # Iconic 3D two-plane HABITAT 67 stacked concrete cubes silhouette (x=358..414, unobstructed!)
    cubes = [
        (358, 0), (368, 0), (378, 0), (388, 0), (398, 0), (406, 0),
        (363, 7.6), (373, 7.6), (383, 7.6), (393, 7.6), (402, 7.6),
        (369, 15.2), (379, 15.2), (389, 15.2), (397, 15.2),
        (374, 22.8), (384, 22.8), (392, 22.8), (379, 30.4), (387, 30.4),
    ]
    for idx_h, (cx_h, cy_h) in enumerate(cubes):
        top_y = 172.0 - cy_h
        c.rect("far_horizon", cx_h, top_y, 7.2, 7.4, grad=lin_grad(cx_h, top_y, cx_h + 7.2, top_y + 7.4, "#EAE2D4", "#C8C0B2"))
        c.rect("far_horizon", cx_h + 7.2, top_y, 2.8, 7.4, "#8E8A86")
        c.rect("far_horizon", cx_h + 1.8, top_y + 1.8, 3.6, 2.8, "#3C4854", a=0.78)
        c.rect("lit_night", cx_h + 1.8, top_y + 1.8, 3.6, 2.8, "#F2AE44", a=0.84)
        if idx_h % 3 == 0:
            c.ellipse("far_horizon", cx_h + 4.8, top_y - 0.8, 2.4, 1.4, "#5E7C5C", a=0.82)

    # Multi-deck Bateau-Mouche sightseeing river boat (x=578, clear of Bonsecours & Clock Tower!)
    bx_s, wy_s = 578.0, 204.0
    c.poly("mid_water", [(bx_s - 25, wy_s - 0.8), (bx_s + 26, wy_s - 0.4), (bx_s + 20, wy_s + 5.2), (bx_s - 20, wy_s + 5.2)], "#2C4456")
    c.rect("mid_water", bx_s - 18, wy_s - 1.4, 36, 1.6, "#C84A44")
    c.rect("mid_water", bx_s - 17, wy_s - 6.8, 34, 5.4, "#FAF4EC", rx=0.8)
    c.rect("mid_water", bx_s - 11, wy_s - 10.6, 22, 4.0, "#FAF4EC", rx=0.6)
    c.rect("mid_water", bx_s - 12, wy_s - 11.4, 24, 1.2, "#C84A44")
    c.rect("mid_water", bx_s - 10, wy_s - 15.6, 0.9, 4.4, "#4A5866")
    c.poly("mid_water", [(bx_s - 9.1, wy_s - 15.6), (bx_s - 4.2, wy_s - 14.3), (bx_s - 9.1, wy_s - 13.0)], "#2F5C94")
    for wx_f in range(int(bx_s - 14), int(bx_s + 14), 5):
        c.rect("mid_water", wx_f, wy_s - 5.2, 3.4, 2.4, "#405262")
        c.rect("lit_night", wx_f, wy_s - 5.2, 3.4, 2.4, "#F6BE54", a=0.94)
    c.ellipse("lit_night", bx_s - 18.5, wy_s - 3.6, 1.1, 1.1, "#F45C50", a=0.92)
    c.ellipse("lit_night", bx_s + 18.5, wy_s - 3.6, 1.1, 1.1, "#54E096", a=0.92)
    c.wave_glint("mid_water", bx_s - 25, wy_s + 4.8, 22, 1.3, "#EAF8FC", 0.52)
    c.wave_glint("lit_night", bx_s, wy_s + 8.5, 42, 1.9, "#FFE0A2", 0.44)

    # Graceful moored cruising sailboat right of Clock Tower (x=688)
    yx, yy, ys = 686.0, 204.0, 0.90
    c.poly("mid_water", [(yx - 13 * ys, yy), (yx + 13 * ys, yy), (yx + 10 * ys, yy + 4.0 * ys), (yx - 10 * ys, yy + 4.0 * ys)], "#FAF6F0")
    c.rect("mid_water", yx - 10 * ys, yy + 2.4 * ys, 20 * ys, 1.0 * ys, "#2F586E")
    c.rect("mid_water", yx - 0.5, yy - 24 * ys, 1.1, 24 * ys, "#42505E")
    c.poly("mid_water", [(yx + 0.6, yy - 23 * ys), (yx + 10.5 * ys, yy - 3 * ys), (yx + 0.6, yy - 3 * ys)], "#FAF4EC")
    c.poly("mid_water", [(yx - 0.6, yy - 19 * ys), (yx - 8.2 * ys, yy - 4 * ys), (yx - 0.6, yy - 4 * ys)], "#F0E6D8")
    c.wave_glint("mid_water", yx, yy + 5.2, 24 * ys, 1.2, "#E4FAFC", 0.46)


def _draw_grande_roue(c: PlaceSceneCanvas, fx: float, fy: float, fr: float, gy: float) -> None:
    # Concrete pier deck & small white ticket pavilion peeking cleanly above the quay railing!
    c.rect("mid_landmark", fx - 32, gy - 8, 64, 8, "#C6BEB2")
    c.rect("mid_landmark", fx - 14, gy - 25, 28, 17, "#F4EEE4", rx=0.8)
    c.poly("mid_landmark", [(fx - 17, gy - 24), (fx, gy - 31), (fx + 17, gy - 24)], "#4B8682")
    c.rect("mid_landmark", fx - 16, gy - 24.4, 32, 1.8, "#FAF4EC")
    c.rect("mid_landmark", fx - 8, gy - 22.5, 16, 4.8, "#3B4B58")
    c.rect("lit_night", fx - 7, gy - 21.8, 14, 3.6, "#F6BE54", a=0.92)
    # Sturdy white A-frame truss legs & cross-braces
    c.beam("mid_landmark", fx - 21, gy - 6, fx, fy, 2.8, "#F2EDE6")
    c.beam("mid_landmark", fx + 21, gy - 6, fx, fy, 2.8, "#C8C2BA")
    c.beam("mid_landmark", fx - 13, gy - 26, fx + 13, gy - 26, 1.5, "#B6B0A8")
    c.beam("mid_landmark", fx - 8, gy - 44, fx + 8, gy - 44, 1.2, "#B6B0A8")
    # Double concentric steel truss rims + diagonal lattice struts + 16 radial spokes!
    n_seg = 24
    pts_o = [(fx + math.cos((i / n_seg) * math.tau) * fr, fy + math.sin((i / n_seg) * math.tau) * fr) for i in range(n_seg)]
    pts_m = [(fx + math.cos((i / n_seg) * math.tau) * (fr - 2.6), fy + math.sin((i / n_seg) * math.tau) * (fr - 2.6)) for i in range(n_seg)]
    pts_i = [(fx + math.cos((i / n_seg) * math.tau) * (fr - 5.2), fy + math.sin((i / n_seg) * math.tau) * (fr - 5.2)) for i in range(n_seg)]
    for i in range(n_seg):
        j = (i + 1) % n_seg
        c.poly("mid_landmark", [pts_o[i], pts_o[j], pts_m[j], pts_m[i]], "#F4F0EA")
        c.beam("mid_landmark", pts_m[i][0], pts_m[i][1], pts_i[j][0], pts_i[j][1], 0.7, "#D4CEC6", a=0.78)
        c.ellipse("lit_night", pts_o[i][0], pts_o[i][1], 1.35, 1.35, "#FFF6CC", a=0.94)
    for i in range(16):
        ang = (i / 16.0) * math.tau
        c.beam("mid_landmark", fx, fy, fx + math.cos(ang) * (fr - 1.5), fy + math.sin(ang) * (fr - 1.5), 0.78, "#D4CEC6", a=0.76)
        gx_w, gy_w = fx + math.cos(ang) * fr, fy + math.sin(ang) * fr
        c.rect("mid_landmark", gx_w - 2.5, gy_w - 2.0, 5.0, 4.8, "#FAF6F0", rx=1.6)
        c.rect("mid_landmark", gx_w - 2.2, gy_w - 2.8, 4.4, 1.4, "#4B8682", rx=0.6)
        c.rect("lit_night", gx_w - 1.8, gy_w - 1.4, 3.6, 3.4, "#F8C864", a=0.94, rx=1.0)
    c.ellipse("mid_landmark", fx, fy, 4.8, 4.8, "#4B8682")
    c.ellipse("mid_landmark", fx, fy, 2.4, 2.4, "#FAF4EC")
    c.glow_halo(fx, fy, 48, "#FFF2CA", "#4C88B4", 0.24)
    c.wave_glint("lit_night", fx, gy - 14, 52, 2.2, "#FFE0A4", 0.36)


def _draw_marche_bonsecours(c: PlaceSceneCanvas, mx: float, gy: float) -> None:
    # Ashlar limestone body w/ sunlit-left / cool-right tonal wash & recessed plinth
    c.rect("mid_landmark", mx - 76, gy - 46, 152, 46, grad=lin_grad(mx - 76, gy - 46, mx + 76, gy, "#EAE2D6", "#BEB6A8"))
    for sr_i in range(5):
        c.rect("mid_landmark", mx - 76, gy - 41 + sr_i * 8.2, 152, 0.9, "#A8A094", a=0.34)
    c.rect("mid_landmark", mx - 78, gy - 50, 156, 4.2, "#F6F0E6")
    c.rect("mid_landmark", mx - 76, gy - 46, 152, 2.2, "#8C8478", a=0.34)
    # Silver-tin ribbed cupola dome w/ specular highlight rib panels & gilded lantern finial!
    c.ellipse("mid_landmark", mx, gy - 82, 29, 29, grad=lin_grad(mx - 29, gy - 111, mx + 29, gy - 53, "#E4EAEE", "#7A8490"))
    for rib_x in (-20, -12, -4, 4, 12, 20):
        col_rib = "#F8FCFE" if rib_x < 0 else "#8C96A2"
        c.rect("mid_landmark", mx + rib_x - 0.6, gy - 109 + abs(rib_x) * 0.44, 1.2, 26 - abs(rib_x) * 0.44, col_rib, a=0.62)
    c.rect("mid_landmark", mx - 7.5, gy - 117, 15, 10, "#E4E8EC")
    c.rect("mid_landmark", mx - 3.5, gy - 114, 2.4, 5.0, "#465260")
    c.rect("mid_landmark", mx + 1.1, gy - 114, 2.4, 5.0, "#465260")
    c.rect("lit_night", mx - 3.2, gy - 113.5, 1.8, 4.2, "#F4B44C", a=0.88)
    c.rect("lit_night", mx + 1.4, gy - 113.5, 1.8, 4.2, "#F4B44C", a=0.88)
    c.ellipse("mid_landmark", mx, gy - 117, 7.6, 6.4, "#CCD4DC")
    c.rect("mid_landmark", mx - 0.8, gy - 130, 1.6, 8.0, "#DFB452")
    c.ellipse("mid_landmark", mx, gy - 129, 2.0, 2.0, "#F4CA68")
    # Drum cornice dentils, arched clerestory gallery & carved tympanum pediment
    c.rect("mid_landmark", mx - 31, gy - 83, 62, 35, grad=lin_grad(mx - 31, gy - 83, mx + 31, gy - 48, "#F4EEE4", "#C4BCB0"))
    c.rect("mid_landmark", mx - 33, gy - 84, 66, 3.0, "#F8F2E8")
    for di in range(-28, 30, 6):
        c.rect("mid_landmark", mx + di, gy - 81, 2.6, 1.8, "#B4ACA0", a=0.65)
    c.poly("mid_landmark", [(mx - 38, gy - 48), (mx, gy - 69), (mx + 38, gy - 48)], "#F2ECE2")
    c.poly("mid_landmark", [(mx - 30, gy - 50), (mx, gy - 64), (mx + 30, gy - 50)], "#D8D0C4")
    c.ellipse("mid_landmark", mx, gy - 55.5, 4.2, 4.2, "#B8B0A4")
    c.ellipse("mid_landmark", mx, gy - 55.5, 2.4, 2.4, "#EFE8DC")
    # Portico shadow + 6 fluted Doric columns w/ capitals & plinths + stone front steps
    c.rect("mid_landmark", mx - 28, gy - 46, 56, 42, "#9A9288", a=0.45)
    for ox in (-24, -14.4, -4.8, 4.8, 14.4, 24):
        c.rect("mid_landmark", mx + ox - 2.6, gy - 46.5, 5.2, 2.2, "#FAF6EE")
        c.rect("mid_landmark", mx + ox - 1.9, gy - 44.5, 3.8, 38.5, "#FAF6EE")
        c.rect("mid_landmark", mx + ox + 0.4, gy - 44.5, 1.5, 38.5, "#C8C0B4", a=0.62)
        c.rect("mid_landmark", mx + ox - 2.6, gy - 6.0, 5.2, 2.2, "#EAE2D6")
    c.rect("mid_landmark", mx - 32, gy - 4, 64, 4, "#DED6CA")
    c.rect("mid_landmark", mx - 36, gy - 1.5, 72, 2.2, "#C6BEB2")
    # Arched ground & clerestory windows w/ mullions & rich amber glow!
    for wx_b in (mx - 65, mx - 46, mx + 36, mx + 55):
        c.arch_win("mid_landmark", wx_b, gy - 36, 10.0, 20, "#384452")
        c.arch_win("lit_night", wx_b + 0.9, gy - 35, 8.2, 18, "#EE9C36", a=0.92)
        c.rect("mid_landmark", wx_b + 4.5, gy - 36, 1.0, 20, "#EAE2D6", a=0.72)
        c.rect("lit_night", wx_b + 4.5, gy - 35, 1.0, 18, "#4A3624", a=0.72)
    for ox in (-17, 0, 17):
        c.arch_win("mid_landmark", mx + ox - 3.8, gy - 77, 7.6, 14, "#384452")
        c.arch_win("lit_night", mx + ox - 2.9, gy - 76, 5.8, 12.2, "#F2AE44", a=0.92)
        c.rect("lit_night", mx + ox - 0.5, gy - 76, 1.0, 12.2, "#4A3624", a=0.68)
    # Heritage blue-and-white vertical hanging Montreal banners on wings!
    for bx_fl in (mx - 54, mx + 50):
        c.rect("mid_landmark", bx_fl, gy - 44, 4.2, 18, "#2F5C94")
        c.rect("mid_landmark", bx_fl + 1.5, gy - 44, 1.2, 18, "#FAF4EC")
        c.rect("mid_landmark", bx_fl, gy - 36, 4.2, 1.2, "#FAF4EC")
    c.glow_halo(mx, gy - 92, 38, "#FFE6A8", "#E8923C", 0.34)


def _draw_clock_tower(c: PlaceSceneCanvas, kx: float, gy: float) -> None:
    # Weathered stone pier jetty w/ tidal moss waterline stain & timber pilings
    c.rect("mid_landmark", kx - 30, gy - 13, 60, 13, "#8A847A")
    c.rect("mid_landmark", kx - 32, gy - 4.5, 64, 4.5, "#4E5C54", a=0.72)
    for sr_i in range(4):
        c.rect("mid_landmark", kx - 26 + sr_i * 14, gy - 10, 11, 3.8, "#AAA296", a=0.56)
    for px_t in (kx - 28, kx + 25):
        c.rect("mid_landmark", px_t, gy - 16, 3.4, 16, "#584436")
    # Beaux-Arts white tower w/ rusticated base, corner pilasters, belt cornices & arched entry
    c.rect("mid_landmark", kx - 13, gy - 116, 26, 104, grad=lin_grad(kx - 13, gy - 116, kx + 13, gy - 12, "#FAF6EE", "#C2BCB2"))
    c.rect("mid_landmark", kx - 14.5, gy - 30, 29, 18, grad=lin_grad(kx - 14.5, gy - 30, kx + 14.5, gy - 12, "#EAE4DA", "#B6B0A6"))
    c.arch_win("mid_landmark", kx - 4.2, gy - 26, 8.4, 14, "#3A4450")
    c.arch_win("lit_night", kx - 3.2, gy - 25, 6.4, 12.2, "#F2AE44", a=0.88)
    for px_c in (kx - 12, kx + 9.2):
        c.rect("mid_landmark", px_c, gy - 114, 2.8, 84, "#FFFFFF", a=0.32 if px_c < kx else 0.0)
    for by_c in (gy - 116, gy - 84, gy - 54):
        c.rect("mid_landmark", kx - 15, by_c, 30, 3.0, "#EFE9DE")
        c.rect("mid_landmark", kx - 14, by_c + 2.8, 28, 1.4, "#8E8880", a=0.38)
    # Standing-seam verdigris copper pyramid roof + gleaming brass harbor beacon
    c.poly("mid_landmark", [(kx - 15, gy - 116), (kx, gy - 146), (kx + 15, gy - 116)], grad=lin_grad(kx - 15, gy - 146, kx + 15, gy - 116, "#5C9C94", "#2B5A58"))
    for sr_k in (-6, 0, 6):
        c.beam("mid_landmark", kx + sr_k, gy - 116, kx, gy - 146, 0.7, "#8EC4BC" if sr_k < 0 else "#244846", a=0.45)
    c.rect("mid_landmark", kx - 0.9, gy - 153, 1.8, 7.0, "#DFB452")
    c.ellipse("lit_night", kx, gy - 153.5, 2.4, 2.4, "#FFF8D4", a=0.96)
    c.glow_halo(kx, gy - 153.5, 14, "#FFE8A8", "#E88E38", 0.56)
    # Ornate backlit clock face w/ 12 tick marks & sharp 5:45 sunset hands!
    c.ellipse("mid_landmark", kx, gy - 98, 7.4, 7.4, "#3A424E")
    c.ellipse("mid_landmark", kx, gy - 98, 6.0, 6.0, "#FAF4EC")
    c.ellipse("lit_night", kx, gy - 98, 6.0, 6.0, grad=rad_grad(kx, gy - 98, 6.2, "#FFF8D4", "#F2B658", 0.98, 0.86))
    for h_i in range(12):
        ang = (h_i / 12.0) * math.tau
        tx_d, ty_d = kx + math.cos(ang) * 4.8, gy - 98 + math.sin(ang) * 4.8
        c.ellipse("mid_landmark", tx_d, ty_d, 0.55, 0.55, "#2C2424")
        c.ellipse("lit_night", tx_d, ty_d, 0.55, 0.55, "#2C2424", a=0.88)
    c.beam("mid_landmark", kx, gy - 98, kx + 1.0, gy - 94.2, 1.0, "#2C2424")
    c.beam("mid_landmark", kx, gy - 98, kx - 4.4, gy - 98.0, 0.85, "#2C2424")
    c.beam("lit_night", kx, gy - 98, kx + 1.0, gy - 94.2, 1.0, "#2C2424", a=0.92)
    c.beam("lit_night", kx, gy - 98, kx - 4.4, gy - 98.0, 0.85, "#2C2424", a=0.92)
    for wy_t in (gy - 74, gy - 46):
        c.arch_win("mid_landmark", kx - 3.2, wy_t, 6.4, 11, "#3E4A58")
        c.arch_win("lit_night", kx - 2.3, wy_t + 0.7, 4.6, 9.4, "#F0A23A", a=0.88)
    c.glow_halo(kx, gy - 98, 24, "#FFE6A4", "#E88E38", 0.52)


def _draw_rue_saint_paul(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 4 unique French-colonial cut-greystone facades w/ varied heights, shops, signs & roofs!
    blocks = [
        (-4, 126, 136, "#D6CEC2", "#7E2E36", "#425460", "#2A4A42", True),
        (120, 126, 118, "#E2D5C0", "#2F584A", "#4A8480", "#6B3034", False),
        (718, 124, 120, "#D0C8BA", "#2F584A", "#425460", "#384E64", False),
        (840, 124, 138, "#DEC8BC", "#7E2E36", "#4A8480", "#5C3A2E", True),
    ]
    for idx, (hx, hw, hh, stone, awning_col, roof_col, door_col, has_balc) in enumerate(blocks):
        hy = gy - hh
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, stone, mix(stone, "#4A4244", 0.28)))
        # Stone plinth base & subtle hash-scattered ashlar masonry courses
        c.rect("mid_architecture", hx, gy - 12, hw, 12, mix(stone, "#68625C", 0.26))
        for r_i in range(11):
            for k_i in range(4):
                px_s = hx + 6 + _pseudo(idx * 37 + r_i * 11 + k_i, 2.1) * max(10.0, hw - 24.0)
                c.rect("mid_architecture", px_s, hy + 12 + r_i * 9.5, 13.0, 3.6, mix(stone, "#FAF4EC", 0.22) if (r_i + k_i) % 2 == 0 else mix(stone, "#4E4644", 0.16), a=0.28, rx=0.4)
        # Stepped stone fire-wall (mur coupe-feu) & masonry chimney w/ clay pots
        fw_x = hx + hw - 7.0 if idx < 2 else hx + 1.0
        c.rect("mid_architecture", fw_x, hy - 34, 6.2, 34, mix(stone, "#4E4644", 0.16))
        c.rect("mid_architecture", fw_x + 0.5, hy - 44, 5.0, 10, "#9E6A58")
        c.rect("mid_architecture", fw_x + 1.5, hy - 48, 3.0, 4.0, "#B87254")
        c.ellipse("sky_haze", fw_x + 3.5, hy - 54, 4.6, 2.6, "#FAF2EA", a=0.24)
        # Dentil cornice & scalloped fish-scale slate mansard roof + dormers
        c.cornice_dentils("mid_architecture", hx - 1, hy - 2, hw + 2, 7.2, "#464246", "#787274", "#221E24")
        c.poly("mid_architecture", [(hx - 2, hy - 2), (hx + 14, hy - 26), (hx + hw - 14, hy - 26), (hx + hw + 2, hy - 2)], grad=lin_grad(hx, hy - 26, hx, hy - 2, mix(roof_col, "#D8E4E4", 0.16), mix(roof_col, "#1E242C", 0.34)))
        for sr in range(4):
            c.rect("mid_architecture", hx + 12 - sr * 3.0, hy - 22 + sr * 5.2, hw - 24 + sr * 6.0, 1.0, "#1E242C", a=0.28)
        for d_idx, dx_d in enumerate((hx + 22, hx + hw - 42)):
            c.rect("mid_architecture", dx_d, hy - 20, 20, 18, "#EAE2D4")
            if (idx + d_idx) % 2 == 0:
                c.ellipse("mid_architecture", dx_d + 10, hy - 20, 11.5, 8.5, "#323A44")
            else:
                c.poly("mid_architecture", [(dx_d - 3, hy - 20), (dx_d + 10, hy - 29), (dx_d + 23, hy - 20)], "#323A44")
            c.rect("mid_architecture", dx_d + 4, hy - 16, 12, 12, "#3E4854")
            c.rect("lit_night", dx_d + 5, hy - 15, 10, 10, grad=rad_grad(dx_d + 10, hy - 10, 8, "#FFF4C4", "#E69238", 0.94, 0.76))
        # Corner quoins & downspout
        for q_y in range(int(hy + 12), int(gy - 10), 16):
            c.rect("mid_architecture", hx + 1, q_y, 5.5, 7.2, mix(stone, "#FAF4EC", 0.24), a=0.52)
            c.rect("mid_architecture", hx + hw - 6.5, q_y, 5.5, 7.2, mix(stone, "#4E4644", 0.20), a=0.45)
        c.rect("mid_architecture", hx + 6.5 if idx % 2 == 0 else hx + hw - 8.5, hy + 4, 2.0, hh - 4, "#3A3E44", a=0.72)
        # 6-over-6 French casement windows w/ keystones, glass glints, interiors & geraniums
        for wy in (hy + 22, hy + 56):
            for wx in (hx + 18, hx + hw - 44):
                c.rect("mid_architecture", wx - 2.5, wy - 4.5, 29, 4.5, "#EAE2D4")
                c.rect("mid_architecture", wx + 9.5, wy - 6.2, 5.0, 6.2, "#FAF4EC")
                c.rect("mid_architecture", wx, wy, 24, 24, "#3A4654", rx=0.8)
                # Subtle interior curtain fold silhouette + angled glass sky reflection in Golden Hour
                c.poly("mid_architecture", [(wx + 1, wy + 1), (wx + 6.5, wy + 1), (wx + 4.5, wy + 23), (wx + 1, wy + 23)], "#5C4E48", a=0.42)
                c.poly("mid_architecture", [(wx + 23, wy + 1), (wx + 17.5, wy + 1), (wx + 19.5, wy + 23), (wx + 23, wy + 23)], "#5C4E48", a=0.42)
                c.poly("mid_architecture", [(wx + 3, wy + 22), (wx + 12, wy + 2), (wx + 16, wy + 2), (wx + 7, wy + 22)], "#C4E2F0", a=0.26)
                c.rect("lit_night", wx + 1, wy + 1, 22, 22, grad=rad_grad(wx + 12, wy + 12, 15, "#FFF2C0", "#E48C32", 0.96, 0.78))
                # Subtle interior silhouettes (pendant lamps, framed art/books!)
                c.ellipse("lit_night", wx + 12, wy + 5.5, 2.2, 1.8, "#FFFCE4", a=0.92)
                c.rect("lit_night", wx + 4, wy + 16, 16, 5.0, "#4E3426", a=0.38)
                c.rect("mid_architecture", wx + 11.4, wy, 1.2, 24, "#FAF4EC", a=0.72)
                c.rect("mid_architecture", wx, wy + 11.4, 24, 1.1, "#FAF4EC", a=0.68)
                c.rect("lit_night", wx + 11.4, wy, 1.2, 24, "#342824", a=0.78)
                c.rect("lit_night", wx + 1, wy + 11.4, 22, 1.1, "#342824", a=0.72)
                if wy == hy + 22:
                    c.rect("mid_architecture", wx, wy + 22, 24, 4.0, "#5C4030", rx=0.6)
                    bloom_col = "#DF4C46" if idx in (0, 3) else "#F4B4B8"
                    for gx_f in (wx + 5, wx + 12, wx + 19):
                        c.ellipse("mid_architecture", gx_f, wy + 21, 2.8, 2.2, "#467048")
                        c.ellipse("mid_architecture", gx_f, wy + 19.2, 1.8, 1.5, bloom_col)
                    if idx in (1, 2):
                        c.ellipse("mid_architecture", wx + 3.5, wy + 26.2, 1.4, 2.6, "#3E6642", a=0.86)
                        c.ellipse("mid_architecture", wx + 20.5, wy + 26.0, 1.4, 2.4, "#4C7A4E", a=0.86)
        if has_balc:
            by_b = hy + 80
            c.rect("mid_architecture", hx + 14, by_b, hw - 28, 2.2, "#2A262C")
            c.rect("mid_architecture", hx + 14, by_b - 10, hw - 28, 1.8, "#2A262C")
            for bx_p in range(int(hx + 18), int(hx + hw - 16), 9):
                c.rect("mid_architecture", bx_p, by_b - 9.5, 1.2, 9.5, "#36323A")
        # Painted shopfront fascia, scalloped awning w/ soft wall shadow & paneled wood door!
        c.rect("mid_architecture", hx + 12, gy - 52, hw - 24, 9.5, awning_col, rx=0.6)
        c.rect("mid_architecture", hx + 20, gy - 48.2, hw - 40, 2.0, "#FAF4E8", a=0.82)
        c.scalloped_awning("mid_architecture", hx + 13, gy - 42.5, hw - 26, 8.0, 7, awning_col, "#FAF4E8")
        c.rect("mid_architecture", hx + 14, gy - 34.5, hw - 28, 5.5, grad=lin_grad(0, gy - 34.5, 0, gy - 29, "#241E24", "#241E24", 0.34, 0.0))
        dcx = hx + hw * 0.5
        # Classic Rue Saint-Paul mullioned shopfront display windows flanking the arched entry!
        for sw_x in (dcx - 42.0, dcx + 18.0):
            c.rect("mid_architecture", sw_x, gy - 29, 24, 18, "#384452", rx=0.8)
            c.rect("mid_architecture", sw_x - 1, gy - 11.5, 26, 2.2, "#FAF4EC", rx=0.4)
            c.poly("mid_architecture", [(sw_x + 2, gy - 12), (sw_x + 10, gy - 28), (sw_x + 14, gy - 28), (sw_x + 6, gy - 12)], "#C4E2F0", a=0.22)
            c.rect("lit_night", sw_x + 1, gy - 28, 22, 16, grad=rad_grad(sw_x + 12, gy - 20, 14, "#FFF2C0", "#E48C32", 0.94, 0.72))
            c.rect("lit_night", sw_x + 3, gy - 16, 18, 4.0, "#4E3426", a=0.42)
            c.ellipse("lit_night", sw_x + 8, gy - 18.0, 2.0, 2.0, "#FFF6CC", a=0.85)
            c.ellipse("lit_night", sw_x + 16, gy - 18.2, 1.8, 2.2, "#E48C56", a=0.82)
            c.rect("mid_architecture", sw_x + 11.5, gy - 29, 1.0, 18, "#FAF4EC", a=0.68)
            c.rect("lit_night", sw_x + 11.5, gy - 28, 1.0, 16, "#342824", a=0.72)
        c.rect("mid_architecture", dcx - 12.5, gy - 34, 25, 34, door_col, rx=10.5)
        c.rect("mid_architecture", dcx - 9.0, gy - 15, 7.6, 12.5, mix(door_col, "#1E1A18", 0.28), rx=0.6)
        c.rect("mid_architecture", dcx + 1.4, gy - 15, 7.6, 12.5, mix(door_col, "#1E1A18", 0.28), rx=0.6)
        c.ellipse("mid_architecture", dcx, gy - 25.5, 7.8, 5.6, "#3A4452")
        c.ellipse("lit_night", dcx, gy - 25.5, 6.8, 4.6, grad=rad_grad(dcx, gy - 25.5, 7.2, "#FFF4C4", "#E68E32", 0.94, 0.72))
        c.ellipse("lit_night", dcx, gy + 2, 20, 4.8, grad=rad_grad(dcx, gy + 2, 20, "#FFD892", "#E68E32", 0.18, 0.0))
        # Wrought-iron hanging lantern bracket & sidewalk boxwood cafe planters!
        c.rect("mid_architecture", dcx + 16, gy - 35, 5.5, 1.3, "#2A262A")
        c.ellipse("mid_architecture", dcx + 21.5, gy - 32.0, 2.2, 2.6, "#FFF4CE")
        c.glow_halo(dcx + 21.5, gy - 32.0, 12, "#FFE6A4", "#E88E38", 0.54)
        for pl_x in (hx + 18, hx + hw - 18):
            c.rect("near_street", pl_x - 6, gy - 10, 12, 10, "#5C4030", rx=0.8)
            c.rect("near_street", pl_x - 7, gy - 11.5, 14, 2.2, "#7A5842", rx=0.5)
            c.ellipse("near_street", pl_x, gy - 16.5, 6.8, 6.2, "#3E6642")
            c.ellipse("near_street", pl_x - 2.0, gy - 18.2, 3.8, 3.4, "#5E8C54", a=0.78)


def _draw_paves_quay_and_streetcraft(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#A49E96", "#625E5A"))
    c.rect("ground_surface", 0, gy, 248, 8.5, grad=lin_grad(0, gy, 0, gy + 8.5, "#241E24", "#383038", 0.36, 0.0))
    c.rect("ground_surface", 718, gy, 246, 8.5, grad=lin_grad(718, gy, 718, gy + 8.5, "#241E24", "#383038", 0.36, 0.0))
    # Perspective-scaled irregular Old-Montreal granite cobblestones (paves — zero rigid grid!)
    for i in range(360):
        t = _pseudo(i, 7.9)
        cy_c = gy + 3.0 + (t ** 1.18) * 82.0
        scale = 0.58 + (cy_c - gy) / 84.0 * 0.92
        cx_c = 2.0 + _pseudo(i, 3.1) * 954.0
        w_c = (7.2 + _pseudo(i, 11.3) * 6.8) * scale
        h_c = (2.8 + _pseudo(i, 13.7) * 2.2) * scale
        col_c = ["#BEB8AE", "#847E78", "#C8C1B6", "#726E6A", "#A8A298", "#948C84"][i % 6]
        c.rect("ground_surface", cx_c, cy_c + h_c * 0.28, w_c, h_c, "#3E3A3C", rx=1.4 * scale, a=0.16)
        c.rect("ground_surface", cx_c, cy_c, w_c, h_c, col_c, rx=1.4 * scale, a=0.52)
        if i % 3 == 0:
            c.rect("ground_surface", cx_c + 0.6, cy_c, max(2.0, w_c - 1.2), max(0.8, h_c * 0.30), "#EAE4DA", rx=0.8 * scale, a=0.28)

    # Raised cut-limestone quay coping wall & delicate wrought-iron promenade railing!
    c.rect("ground_surface", 246, gy - 3, 472, 4.2, "#C8C0B4")
    c.rect("ground_surface", 246, gy + 1.0, 472, 3.6, "#8E8880")
    for rx0, rx1 in [(248, 404), (556, 714)]:
        c.rect("near_street", rx0, gy - 20, rx1 - rx0, 2.4, "#2A262C")
        c.rect("near_street", rx0, gy - 11.2, rx1 - rx0, 1.0, "#343038", a=0.82)
        c.rect("near_street", rx0, gy - 4, rx1 - rx0, 3.2, "#2A262C")
        for rx_r in range(rx0 + 7, rx1 - 2, 11):
            c.rect("near_street", rx_r, gy - 19.5, 1.5, 16, "#36323A")
            c.poly("near_street", [(rx_r + 0.75, gy - 22.2), (rx_r + 2.0, gy - 20.0), (rx_r - 0.5, gy - 20.0)], "#36323A")

    # Heavy cast-iron mooring bollards w/ coiled braided hemp ropes & drop shadows!
    for bx_m in (266, 394, 566, 694):
        c.ellipse("ground_surface", bx_m, gy + 13.5, 8.5, 2.4, "#221E24", a=0.34)
        c.rect("ground_surface", bx_m - 4.2, gy + 4.0, 8.4, 9.6, "#36343C", rx=1.2)
        c.rect("ground_surface", bx_m - 5.6, gy + 2.8, 11.2, 2.6, "#58565E", rx=0.8)
        c.rect("ground_surface", bx_m - 4.8, gy + 6.8, 9.6, 2.0, "#C8A670", rx=0.6)
        c.rect("ground_surface", bx_m - 4.8, gy + 9.2, 9.6, 1.8, "#B08E5C", rx=0.6)

    # Classic red Old-Montreal wooden quay bench + flanking terracotta geranium urn at Bonsecours steps
    bn_x = 432.0
    c.ellipse("ground_surface", bn_x, gy + 3.0, 18.0, 2.5, "#221E24", a=0.28)
    c.rect("near_street", bn_x - 15, gy - 13, 30, 3.0, "#9E3C38", rx=0.6)
    c.rect("near_street", bn_x - 15, gy - 9.0, 30, 2.8, "#8A322E", rx=0.6)
    c.rect("near_street", bn_x - 16, gy - 5.2, 32, 2.2, "#9E3C38", rx=0.6)
    for lx_b in (bn_x - 13, bn_x + 11):
        c.rect("near_street", lx_b, gy - 14, 2.2, 16, "#2A262C")
    # Classic stone pedestal urn w/ red geraniums balancing right Bonsecours step flank
    ux = 528.0
    c.ellipse("ground_surface", ux, gy + 2.4, 7.5, 1.8, "#221E24", a=0.24)
    c.rect("near_street", ux - 4.2, gy - 8, 8.4, 8, "#C6BEB2", rx=0.6)
    c.poly("near_street", [(ux - 6.8, gy - 16), (ux + 6.8, gy - 16), (ux + 4.4, gy - 8), (ux - 4.4, gy - 8)], "#D8D0C4")
    c.ellipse("near_street", ux, gy - 19.5, 6.2, 4.2, "#467048")
    c.ellipse("near_street", ux - 2.6, gy - 21.0, 2.2, 1.8, "#DF4C46")
    c.ellipse("near_street", ux + 2.2, gy - 21.6, 2.0, 1.7, "#E8645E")

    # Fluted twin-globe heritage cast-iron lamps (shifted clear of Habitat 67 & Bonsecours!)
    for lx in (254, 404, 558, 706):
        c.rect("near_street", lx - 4.0, gy - 13, 8.0, 15, "#26242A", rx=1.4)
        c.rect("near_street", lx - 2.2, gy - 68, 4.4, 56, "#2A282E")
        c.rect("near_street", lx - 3.6, gy - 44, 7.2, 2.4, "#3A3640", rx=0.6)
        c.rect("near_street", lx - 10.5, gy - 62, 21, 2.2, "#2A282E")
        for ox in (-9.5, 9.5):
            c.ellipse("near_street", lx + ox, gy - 65.5, 4.6, 5.2, "#FAF4DE")
            c.glow_halo(lx + ox, gy - 65.5, 20, "#FFE8A8", "#E89638", 0.56)
            c.ellipse("lit_night", lx + ox, gy - 65.5, 4.2, 4.8, "#FFF8DC", a=0.98)
        c.ellipse("lit_night", lx, gy + 18, 52, 11, grad=rad_grad(lx, gy + 18, 52, "#FFDC94", "#E88E38", 0.24, 0.0))

    # Tucked striped creperie & bistro parasols cleanly framing outer Rue Saint-Paul storefronts!
    for px_u, p_col in [(218.0, "#7E2E36"), (742.0, "#2F584A")]:
        c.ellipse("ground_surface", px_u, gy + 2.0, 13.0, 2.0, "#221E24", a=0.22)
        c.rect("near_street", px_u - 1.0, gy - 42, 2.0, 42, "#4A3A32")
        c.path("near_street", f"M{_r(px_u - 21)},{_r(gy - 36)}Q{_r(px_u)},{_r(gy - 50)},{_r(px_u + 21)},{_r(gy - 36)}Z", fill=p_col)
        c.path("near_street", f"M{_r(px_u - 7.5)},{_r(gy - 36)}Q{_r(px_u)},{_r(gy - 48)},{_r(px_u + 7.5)},{_r(gy - 36)}Z", fill="#FAF4E8")
        c.rect("near_street", px_u - 11.5, gy - 16, 23, 2.6, "#FAF4E8", rx=0.8)
        c.rect("near_street", px_u - 1.0, gy - 14, 2.0, 14, "#3A3230")
        c.rect("near_street", px_u - 5.2, gy - 18.6, 3.0, 2.4, "#FAF4EC", rx=0.4)
        for cx_b, sgn in [(px_u - 17, -1), (px_u + 17, 1)]:
            c.rect("near_street", cx_b - 3.8, gy - 10, 7.6, 1.8, "#3A3230")
            c.rect("near_street", cx_b + sgn * 3.4, gy - 19, 1.4, 19, "#3A3230")
            c.rect("near_street", cx_b - sgn * 3.4, gy - 10, 1.4, 10, "#3A3230")


def build_old_port() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/montreal/old_port",
        name="Old Montreal",
        subtitle="Vieux-Port · La Grande Roue, Marché Bonsecours, Clock Tower, Habitat 67 & Granite Pavés",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_atmosphere(c)
    _draw_far_shore_habitat_and_river(c)
    _draw_grande_roue(c, 312.0, PLACE_GROUND_Y - 66.0, 38.0, PLACE_GROUND_Y)
    _draw_marche_bonsecours(c, 480.0, PLACE_GROUND_Y)
    _draw_clock_tower(c, 638.0, PLACE_GROUND_Y)
    _draw_rue_saint_paul(c)
    _draw_paves_quay_and_streetcraft(c)
    return c.to_scene_dict()
