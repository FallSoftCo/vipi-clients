"""#192 Japan · Tokyo · Shinjuku — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Twin Tocho Towers, Neon Alley & Rain-Slick Canyon:
  - Electric deep-cobalt-crimson-magenta Shinjuku twilight sky with drifting
    cumulus banks, crescent moon & Random(19202) starfield
  - Unmistakable central hero landmark: Tange-designed twin-spired TOKYO
    METROPOLITAN GOVERNMENT BUILDING (Tochō) rising dramatically between
    slanted glass Nishi-Shinjuku skyscrapers (Mode Gakuen Cocoon-inspired!)
  - Contrasting iconic Kabukichō / Omoide Yokocho canyon:
      • Luminous crimson arched neon gate spanning foreground street axis
      • Flanking stacked vertical neon signboard canyons (zero gibberish!)
      • Glowing red paper chōchin lanterns beneath izakaya awnings
  - Glossy rain-drenched Shinjuku dark granite promenade reflecting crimson,
    cyan & warm gold light pools down to the horizon!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _tocho_twin_towers(c: PlaceSceneCanvas, gy: float) -> None:
    # Iconic Kenzo Tange twin-tower Gothic-modern Tokyo Metropolitan Government Building!
    cx = 480.0
    # Wide monumental granite podium rising to split twin towers
    c.rect("mid_landmark", cx - 46, gy - 114, 92, 114, grad=lin_grad(cx - 46, gy - 114, cx + 46, gy, "#8A8C9C", "#54566A"))
    # Twin cantilevered upper observation towers flanking central sky gap
    for sgn in (-1, 1):
        tx = cx + sgn * 24 - 16
        c.rect("mid_landmark", tx, gy - 182, 32, 70, grad=lin_grad(tx, gy - 182, tx + 32, gy - 112, "#989AAE", "#5E6074"))
        # Stepped sloped Gothic crown & antenna mast
        c.poly("mid_landmark", [(tx, gy - 182), (tx + 8, gy - 192), (tx + 24, gy - 192), (tx + 32, gy - 182)], "#76788C")
        c.rect("mid_landmark", tx + 15, gy - 208, 2.0, 16, "#B4B6C6")
        c.ellipse("lit_night", tx + 16, gy - 209, 1.8, 1.8, "#FF6454", a=0.95)
        # Signature dense granite grid windows up both twin shafts
        for fl in range(10):
            wy = gy - 178 + fl * 6.5
            for wi in range(4):
                c.rect("mid_landmark", tx + 3.5 + wi * 6.8, wy, 4.6, 3.8, "#262C3C")
                if (fl + wi + sgn) % 3 != 0:
                    c.rect("lit_night", tx + 4.0 + wi * 6.8, wy + 0.6, 3.6, 2.6, "#FFE6A8" if (fl + wi) % 2 == 0 else "#C4E4F8", a=0.68)
    # Podium vertical stone fins & recessed illuminated plaza grid
    for fl in range(8):
        wy = gy - 108 + fl * 9.5
        for wi in range(9):
            wx = cx - 40 + wi * 9.2
            c.rect("mid_landmark", wx, wy, 6.4, 5.2, "#242A3A")
            if (fl * 3 + wi) % 3 != 0:
                c.rect("lit_night", wx + 0.8, wy + 0.8, 4.8, 3.6, "#CBE8FA" if (fl + wi) % 2 else "#FFE29C", a=0.62)
    # Warm upward monument wash
    c.glow_halo(cx, gy - 140, 74, "#FFE6B8", "#946CA8", 0.16)


def _shinjuku_neon_tower(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#3B364C", "#201E2C"))
    c.rect("mid_architecture", x - 2, top_y - 4, w + 4, 4.5, "#262232")
    # Rooftop safety rail, steel beacon mast & glowing horizontal fascia tube
    c.rect("mid_architecture", x + 6, top_y - 10, w - 12, 1.4, "#686278")
    for rx in range(int(x + 8), int(x + w - 6), 14):
        c.rect("mid_architecture", rx, top_y - 10, 1.2, 6.0, "#686278")
    c.rect("mid_architecture", x + 12, top_y + 3, w - 24, 3.4, "#FF5E7E" if is_left else "#4CE2F0")
    c.rect("lit_night", x + 12, top_y + 3, w - 24, 3.4, "#FF7894" if is_left else "#6CF0FA", a=0.92)
    # Stacked glowing abstract Tokyo izakaya & arcade floor bands!
    band_cols = ["#FF6478", "#FFE278", "#5CE4F0", "#C878F2"] if is_left else ["#5CE4F0", "#FF9A5C", "#FF6888", "#88F0B4"]
    for bi in range(4):
        by = top_y + 16 + bi * 22
        c.rect("mid_architecture", x + 12, by, w - 24, 15, "#1A1824")
        c.rect("mid_architecture", x + 14, by + 2, w - 28, 11, band_cols[bi], a=0.35)
        c.rect("lit_night", x + 14, by + 2, w - 28, 11, band_cols[bi], a=0.72)
        for mi in range(3):
            mx = x + 14 + (mi + 1) * ((w - 28) / 4.0)
            c.rect("mid_architecture", mx, by, 1.5, 15, "#282434")
            c.rect("lit_night", mx, by, 1.5, 15, "#201C2A", a=0.84)
    # Towering stacked vertical neon blade signs crowding the Shinjuku alley canyon!
    b_x_list = [x + w - 4, x + w + 14] if is_left else [x - 12, x - 30]
    b_specs = [
        [(top_y + 14, 42, "#FF5868"), (top_y + 62, 46, "#4AE2F2"), (top_y + 114, 38, "#FFE272")],
        [(top_y + 34, 46, "#C878F4"), (top_y + 88, 42, "#FF9A54")],
    ]
    for b_idx, sbx in enumerate(b_x_list):
        for by_o, bh_o, bcol in b_specs[b_idx]:
            c.rect("mid_architecture", sbx, by_o, 14, bh_o, "#1E1A26")
            c.rect("mid_architecture", sbx + 2, by_o + 2, 10, bh_o - 4, bcol)
            c.rect("lit_night", sbx + 2, by_o + 2, 10, bh_o - 4, bcol, a=0.90)
            for gi in range(3):
                c.rect("mid_architecture", sbx + 4.0, by_o + 7 + gi * 10, 6.0, 4.0, "#241A26", a=0.72)
                c.rect("lit_night", sbx + 4.0, by_o + 7 + gi * 10, 6.0, 4.0, "#241A26", a=0.80)
            c.glow_halo(sbx + 7, by_o + bh_o * 0.5, 15, bcol, bcol, 0.25)
    # Ground-floor warm izakaya / ramen nook with glowing red chōchin lanterns & noren!
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#1E1820")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#FFBE6E", a=0.62)
    c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 7.5, 6, "#A8322C" if is_left else "#244A68", "#FAF2E4", "#1E1820")
    for ni in range(4):
        nw = (w - 40) / 4.0
        c.rect("mid_architecture", x + 20 + ni * nw + 1, gy - 38, nw - 2, 13, "#243C5E" if is_left else "#8C2C26")
        c.rect("lit_night", x + 20 + ni * nw + 1, gy - 38, nw - 2, 13, "#1C304C" if is_left else "#6E221E", a=0.82)
    for lx_c in (x + 28, x + w * 0.5, x + w - 28):
        c.ellipse("lit_night", lx_c, gy - 30, 3.8, 5.2, "#FF6444", a=0.94)
        c.rect("mid_architecture", lx_c - 2.4, gy - 35.5, 4.8, 1.4, "#241C1E")
        c.rect("mid_architecture", lx_c - 2.4, gy - 25.0, 4.8, 1.4, "#241C1E")
        c.glow_halo(lx_c, gy - 30, 14, "#FF9A68", "#D8422C", 0.30)


def _kabukicho_arch(c: PlaceSceneCanvas, gy: float) -> None:
    # Iconic glowing crimson arched gate spanning midground alley axis!
    c.rect("mid_landmark", 326, gy - 78, 9.0, 78, "#C8342C")
    c.rect("mid_landmark", 625, gy - 78, 9.0, 78, "#C8342C")
    c.path("mid_landmark", f"M322,{gy - 78}Q480,{gy - 104},638,{gy - 78}L638,{gy - 66}Q480,{gy - 90},322,{gy - 66}Z", "#D83830")
    c.path("mid_landmark", f"M324,{gy - 76}Q480,{gy - 100},636,{gy - 76}L636,{gy - 68}Q480,{gy - 90},324,{gy - 68}Z", "#FF5444")
    # Glowing geometric ruby-and-gold neon bars across arch lintel (zero gibberish!)
    for bi in range(9):
        t = (bi + 0.5) / 9.0
        bx = 336 + (624 - 336) * t
        by = (gy - 72) - 4.0 * 24.0 * t * (1.0 - t)
        c.ellipse("lit_night", bx, by, 4.2, 4.2, "#FFF2B2" if bi % 2 == 0 else "#FF6858", a=0.95)
        c.glow_halo(bx, by, 14, "#FFAA78", "#E2382C", 0.28)
    for gx_p in (330.5, 629.5):
        for ri in range(4):
            c.rect("lit_night", gx_p - 2.2, gy - 62 + ri * 14, 4.4, 8.0, "#FFE6A0", a=0.82)


def _draw_sky_and_shinjuku(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Deep cobalt-crimson-magenta Shinjuku twilight rain sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#101432", "#C65A76", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#5A3674", "#FFCCA8", 0.0, 0.40))
    c.ellipse("sky_haze", 480, 122, 146, 146, grad=rad_grad(480, 122, 146, "#FFE6C8", "#B85284", 0.30, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#E4B8CE", 0.24)
    c.cirrus_streak(760, 22, 190, 3.0, "#C4C6E6", 0.24)
    c.cumulus_bank(240, 52, 162, 13, "#3C2C5C", "#8E4E80", "#E8C4BE", a=0.38, seed=47)
    c.cumulus_bank(728, 48, 166, 13, "#342454", "#824476", "#E0B8B6", a=0.38, seed=91)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19202)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Flanking Nishi-Shinjuku glass skyscrapers & Cocoon-inspired diagonal lattice tower!
    for tx_t, tw_t, th_t in [(226, 36, 146), (268, 34, 118), (308, 38, 96), (614, 38, 102), (656, 34, 128), (696, 38, 152)]:
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t, th_t, "#363A56", a=0.94)
        c.rect("mid_landmark", tx_t, gy - 2 - th_t, tw_t * 0.28, th_t, "#5A5E7E", a=0.45)
        c.rect("mid_landmark", tx_t + 2, gy - 6 - th_t, tw_t - 4, 4.0, "#26283E")
        if th_t >= 120:
            c.rect("mid_landmark", tx_t + tw_t * 0.5 - 0.8, gy - 20 - th_t, 1.6, 14, "#888AA0")
            c.ellipse("lit_night", tx_t + tw_t * 0.5, gy - 21 - th_t, 1.5, 1.5, "#FF6454", a=0.92)
        for wr in range(3, int(th_t // 10)):
            c.rect("mid_landmark", tx_t + 2, gy - 4 - wr * 9.5, tw_t - 4, 1.0, "#26283E", a=0.40)
            for wc in range(3):
                if ((tx_t + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", tx_t + 3.5 + wc * ((tw_t - 7) / 3.0), gy - 2 - wr * 9.5, (tw_t - 12) / 3.0, 2.2, "#FFD880" if (wr + wc) % 2 else "#9CE6F8", a=0.62)

    # Central Hero: Twin-Tower Kenzo Tange TOCHŌ (Tokyo Metropolitan Govt Building)
    _tocho_twin_towers(c, gy)
    # Iconic glowing crimson Kabukichō arch framing axis
    _kabukicho_arch(c, gy)
    # Dense neon alley towers & izakaya chōchin lanes flanking left & right!
    _shinjuku_neon_tower(c, 6, 178, 66, True)
    _shinjuku_neon_tower(c, 776, 178, 66, False)

    # Sleek modern Shinjuku street lamps & overhead glowing cross-alley garlands
    for lx_p in (270, 386, 574, 690):
        c.rect("near_street", lx_p - 1.6, gy - 46, 3.2, 46, "#2E3240")
        c.rect("near_street", lx_p - 7.0, gy - 47.5, 14.0, 2.4, "#2E3240")
        c.ellipse("lit_night", lx_p, gy - 44.5, 4.0, 2.2, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 44.5, 16, "#FFE69C", "#E89834", 0.34)
    # Glowing red/gold paper lantern rows tucked inside narrow side alley gaps
    for gx_l in (210, 750):
        for li in range(4):
            c.ellipse("lit_night", gx_l, gy - 62 + li * 13, 3.0, 3.8, "#FF7458" if li % 2 == 0 else "#FFE498", a=0.92)
            c.glow_halo(gx_l, gy - 62 + li * 13, 10, "#FFA878", "#E24834", 0.24)

    # Glossy rain-drenched Shinjuku dark granite promenade reflecting neon crimson/cyan/gold!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#464454", "#282834"))
    for ry in (gy + 16, gy + 36, gy + 58, gy + 78):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#1E1E28", a=0.58)
    for ci in range(13):
        cx_g = 40 + ci * 76
        c.poly("ground_surface", [(cx_g, gy), (cx_g + 1.4, gy), (cx_g + (cx_g - 480) * 0.14 + 1.4, 320), (cx_g + (cx_g - 480) * 0.14, 320)], "#1E1E28", a=0.50)
    # Vivid wet neon reflection pools
    for rx_s, rw_s, col_s in [(140, 76, "#FF6478"), (330, 52, "#FF5E4E"), (480, 62, "#FFE096"), (630, 52, "#FF5E4E"), (820, 76, "#5CE4F0")]:
        c.ellipse("ground_surface", rx_s, gy + 34, rw_s, 18, grad=rad_grad(rx_s, gy + 34, rw_s, col_s, "#282834", 0.28, 0.0))
    rng = random.Random(192)
    for _ in range(36):
        rx_l = rng.uniform(32, 928)
        ry_l = rng.uniform(gy + 8, gy + 76)
        col_r = "#FF7888" if rx_l < 300 else ("#64F0FA" if rx_l > 660 else "#FFE8A8")
        c.rect("lit_night", rx_l, ry_l, rng.uniform(22, 56), 1.6, col_r, a=0.22)
    for gi in range(820):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFEAEF" if gi % 2 else "#1A1A24", a=0.26)
    # Classic yellow tenji tactile sidewalk strip along near edges
    for curb_x in (0, 770):
        c.rect("ground_surface", curb_x, gy + 4.0, 190, 4.4, "#E2B63C", a=0.82)


def build_shinjuku() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/shinjuku",
        "Shinjuku",
        "Twin Tocho Towers · Neon Canyon · Kabukichō Arch",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_shinjuku(c)
    return c.to_scene_dict()
