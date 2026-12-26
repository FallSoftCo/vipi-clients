"""#191 Japan · Tokyo · Shibuya · Harajuku — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Takeshita Street & Meiji Jingu Cedar Approach:
  - Soft candy-peach-lavender-indigo twilight sky with drifting cumulus clouds,
    crescent moon & Random(19102) starfield
  - Iconic playful Harajuku foreground + serene Meiji contrast:
      • Towering natural cypress HINOKI TORII gate of Meiji Jingu peeking above
        dark cedar grove behind the lively lane
      • Playful pastel TAKESHITA-style steel entrance arch festooned with glowing
        pastel bunting bulbs (zero gibberish text!)
      • Eclectic Harajuku boutiques: mint-and-strawberry crepe kiosk w/ striped
        awning & glowing cone display, lilac fashion storefront w/ mannequin
        window, butter-yellow stationery shop & coral footwear boutique!
  - Warm checkered pastel-terrazzo pedestrian promenade dotted with confetti
    petals, potted succulents & glowing lollipop street lamps!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _harajuku_shop(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, wa: str, wb: str, awc: str, mode: str
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wa, wb))
    # Subtle horizontal clapboard / pastel tile bands
    for sy_s in range(int(top_y + 12), int(gy - 50), 11):
        c.rect("mid_architecture", x + 2, sy_s, w - 4, 0.9, "#483644", a=0.14)
    c.rect("mid_architecture", x - 2, top_y - 4, w + 4, 4.8, "#FAF4EE")
    # Playful pastel roof cornice dentils & scallop cresting
    for di_r in range(int((w - 8) // 10)):
        c.rect("mid_architecture", x + 4 + di_r * 10, top_y + 1.0, 5.0, 2.8, awc, a=0.72)
        c.ellipse("mid_architecture", x + 6.5 + di_r * 10, top_y - 4.0, 3.8, 2.0, "#FAF4EE")
    c.rect("mid_architecture", x + 2, top_y - 9, w - 4, 1.4, "#86768A", a=0.65)
    for rx in range(int(x + 6), int(x + w - 4), 14):
        c.rect("mid_architecture", rx, top_y - 9, 1.2, 5.0, "#86768A", a=0.65)
    # Upper arched playful boutique windows with pastel shutters
    for ci in range(2):
        wx = x + 20 + ci * (w - 40 - 30)
        wy = top_y + 16
        c.rect("mid_architecture", wx - 1.5, wy - 1.5, 33, 27, "#FAF4F0")
        c.rect("mid_architecture", wx, wy, 30, 24, "#2A2434")
        c.rect("lit_night", wx + 2, wy + 2, 26, 20, "#FFE6A8" if (ci + int(x)) % 2 == 0 else "#FFD4E8", a=0.76)
        c.rect("mid_architecture", wx + 14.3, wy, 1.4, 24, "#5A4858")
        c.rect("lit_night", wx + 14.3, wy, 1.4, 24, "#4A3A48", a=0.80)
        c.rect("mid_architecture", wx - 4, wy + 24, 38, 2.8, awc)
        # Cute flower boxes
        for fi in range(4):
            c.ellipse("mid_architecture", wx + 4 + fi * 7.2, wy + 22, 2.8, 2.4, ["#FF8EA8", "#FFE278", "#88D8D2", "#FFFFFF"][fi % 4])
    # Ground-floor boutique glass showcase & scalloped pastel awning
    c.rect("mid_architecture", x + 10, gy - 48, w - 20, 48, "#282028")
    c.rect("lit_night", x + 14, gy - 44, w - 28, 40, "#FFF0D0", a=0.68)
    c.scalloped_awning("mid_architecture", x + 6, gy - 50, w - 12, 9.0, 6, awc, "#FAF8F6", "#2A2028")
    # Crisp painted round emblem plaque centered above awning + festive pennant bunting
    c.ellipse("mid_architecture", x + w * 0.5, gy - 58, 8.5, 8.5, "#FAF8F6")
    c.ellipse("mid_architecture", x + w * 0.5, gy - 58, 5.8, 5.8, awc)
    c.ellipse("lit_night", x + w * 0.5, gy - 58, 5.2, 5.2, awc, a=0.86)
    c.ellipse("mid_architecture", x + w * 0.5, gy - 58, 2.2, 2.2, "#FAF8F6")
    for bi_p in range(6):
        bx_p = x + 16 + bi_p * ((w - 32) / 6.0)
        c.poly("mid_architecture", [(bx_p, gy - 41), (bx_p + 12, gy - 41), (bx_p + 6, gy - 34)], ["#FF9CB8", "#FFE074", "#82D8C8", "#B4A8F0"][bi_p % 4], a=0.88)
    for mi in (x + w * 0.35, x + w * 0.65):
        c.rect("mid_architecture", mi - 1.0, gy - 44, 2.0, 40, "#463848")
        c.rect("lit_night", mi - 1.0, gy - 44, 2.0, 40, "#382C3A", a=0.82)
    # Cozy glowing pastel paper lantern beneath each awning
    c.ellipse("lit_night", x + w * 0.5, gy - 37, 3.0, 3.5, "#FFF4CE", a=0.92)
    c.glow_halo(x + w * 0.5, gy - 37, 13, "#FFE6A8", awc, 0.28)
    # Bespoke Harajuku window storytelling!
    if mode == "crepe":
        # Pastel waffle-cone crepe counter + giant pink strawberry-cream cone sign!
        c.rect("mid_architecture", x + 18, gy - 18, w - 36, 14, "#F8D2DC")
        cx_c = x + w * 0.5
        c.poly("mid_architecture", [(cx_c - 6, gy - 26), (cx_c + 6, gy - 26), (cx_c, gy - 12)], "#D9A462")
        c.ellipse("mid_architecture", cx_c, gy - 28, 6.8, 5.2, "#FAF6EE")
        c.ellipse("mid_architecture", cx_c + 1.5, gy - 32, 2.6, 2.8, "#E84C68")
        c.ellipse("lit_night", cx_c, gy - 28, 5.8, 4.4, "#FFF4EC", a=0.84)
    elif mode == "fashion":
        # Two stylized pastel outfits displayed in boutique window
        for dx_o, ocol in [(-18, "#E87AA4"), (18, "#66B4C8")]:
            ox = x + w * 0.5 + dx_o
            c.poly("mid_architecture", [(ox - 7, gy - 12), (ox - 4, gy - 30), (ox + 4, gy - 30), (ox + 7, gy - 12)], ocol)
            c.rect("mid_architecture", ox - 1.0, gy - 34, 2.0, 4.0, "#D6CECE")
            c.rect("mid_architecture", ox - 8, gy - 10, 16, 4.0, "#EAE2DC")
    elif mode == "stationery":
        # Cute rainbow notebook & pastel pen display tiers
        for si, scol in enumerate(["#F08CA8", "#8AD4D0", "#F8CE6E", "#A898E0"]):
            sx_n = x + 22 + si * ((w - 44) / 4.0)
            c.rect("mid_architecture", sx_n, gy - 26 + (si % 2) * 5, 11.0, 14.0, scol)
            c.rect("mid_architecture", sx_n + 2, gy - 23 + (si % 2) * 5, 7.0, 2.0, "#FAF8F6", a=0.82)
    else:
        # Pastel sneaker shelves inside footwear showcase
        for r_y in (gy - 30, gy - 18):
            c.rect("mid_architecture", x + 18, r_y, w - 36, 1.8, "#5A4E58")
            for bi in range(3):
                bx = x + 24 + bi * ((w - 58) / 2.0)
                c.rect("mid_architecture", bx, r_y - 5.5, 11, 5.2, ["#E87A92", "#78B8D8", "#F4C668"][(bi + int(r_y)) % 3])
    # Potted pastel succulents / flowers flanking doorway
    for px_f in (x + 11, x + w - 11):
        c.rect("near_street", px_f - 4.5, gy - 8, 9.0, 8, "#FAF4EE")
        c.ellipse("near_street", px_f, gy - 11, 6.4, 4.5, "#4E8E64")
        c.ellipse("near_street", px_f + 2, gy - 13, 2.8, 2.4, "#FF8EA8")


def _meiji_torii_and_cedars(c: PlaceSceneCanvas, gy: float) -> None:
    # Lush soft rounded Meiji Jingu cedar-and-camphor forest canopy (zero spiky triangles!)
    c.rect("far_horizon", 316, gy - 82, 328, 82, "#243E36", a=1.0)
    rng_c = random.Random(19105)
    for cx_f, cy_f, rx_f, ry_f, fcol in [
        (338, gy - 84, 34, 28, "#2C4E42"), (392, gy - 96, 40, 32, "#32584A"),
        (456, gy - 102, 46, 36, "#2A4A3E"), (520, gy - 98, 42, 34, "#345C4C"),
        (578, gy - 90, 38, 30, "#2C4E42"), (624, gy - 80, 32, 26, "#365E4E"),
    ]:
        c.ellipse("far_horizon", cx_f, cy_f, rx_f, ry_f, fcol, a=1.0)
        for _ in range(28):
            c.ellipse("far_horizon", cx_f + rng_c.uniform(-rx_f * 0.78, rx_f * 0.78), cy_f + rng_c.uniform(-ry_f * 0.72, ry_f * 0.50), rng_c.uniform(3.2, 6.4), rng_c.uniform(2.2, 4.6), "#4C7E62" if rng_c.random() < 0.55 else "#1E382E", a=1.0)
    # Soft pale-gravel shrine approach path receding beneath torii
    c.poly("far_horizon", [(442, gy), (518, gy), (502, gy - 38), (458, gy - 38)], "#A89E90", a=0.72)
    # Low sculpted forest undergrowth bushes lining base with tiny camellia buds
    for ux_f in range(334, 630, 26):
        c.ellipse("far_horizon", ux_f, gy - 8, 18, 11, "#3A664E" if ux_f % 52 == 0 else "#2D523E", a=1.0)
        c.ellipse("far_horizon", ux_f - 4, gy - 11, 2.6, 2.2, "#F28EA4" if ux_f % 52 == 0 else "#6A9E74", a=0.90)
    # Towering serene unpainted hinoki cypress MEIJI JINGU MYŌJIN TORII rising cleanly above the arch!
    cx = 480.0
    c.rect("mid_landmark", cx - 50, gy - 134, 9.5, 134, "#8C6848")
    c.rect("mid_landmark", cx + 40.5, gy - 134, 9.5, 134, "#76563A")
    # Graceful curved kasagi upper lintel beam & nuki tie beam elevated clearly above Takeshita arch
    c.path("mid_landmark", f"M{cx - 72},{gy - 140}Q{cx},{gy - 130},{cx + 72},{gy - 140}L{cx + 74},{gy - 132}Q{cx},{gy - 122},{cx - 74},{gy - 132}Z", "#9E7854")
    c.path("mid_landmark", f"M{cx - 74},{gy - 142}Q{cx},{gy - 132},{cx + 74},{gy - 142}L{cx + 72},{gy - 139}Q{cx},{gy - 129},{cx - 72},{gy - 139}Z", "#4A3C34")
    c.rect("mid_landmark", cx - 64, gy - 116, 128, 7.0, "#8C6848")
    # Central Imperial gilded crest plaque (gakuzuka)
    c.rect("mid_landmark", cx - 8, gy - 129, 16, 15, "#5A4230")
    c.ellipse("mid_landmark", cx, gy - 121.5, 4.0, 4.0, "#E8C458")
    # Pair of classic stone shrine lanterns flanking torii path
    for lx_t in (410, 550):
        c.rect("mid_landmark", lx_t - 4, gy - 5, 8, 5, "#8E8A84")
        c.rect("mid_landmark", lx_t - 2.2, gy - 19, 4.4, 14, "#A6A29A")
        c.rect("mid_landmark", lx_t - 3.6, gy - 26, 7.2, 7.0, "#5C5854")
        c.rect("lit_night", lx_t - 2.2, gy - 24.5, 4.4, 4.0, "#FFE298", a=0.92)
        c.path("mid_landmark", f"M{lx_t - 6.8},{gy - 25.5}Q{lx_t},{gy - 31},{lx_t + 6.8},{gy - 25.5}Z", "#78746E")


def _takeshita_arch(c: PlaceSceneCanvas, gy: float) -> None:
    # Playful pastel rainbow arched steel entrance gate spanning central lane!
    c.rect("mid_landmark", 346, gy - 84, 7.5, 84, "#FAF6F4")
    c.rect("mid_landmark", 606.5, gy - 84, 7.5, 84, "#FAF6F4")
    c.path("mid_landmark", f"M344,{gy - 80}Q480,{gy - 122},616,{gy - 80}L616,{gy - 70}Q480,{gy - 110},344,{gy - 70}Z", "#FAF6F4")
    # Rainbow pastel scalloped bunting medallions along the arch (zero text!)
    b_cols = ["#FF8AA4", "#FFE074", "#82D8C8", "#9CA8EE", "#FFA872", "#FF8AA4", "#FFE074", "#82D8C8", "#9CA8EE"]
    for bi, bcol in enumerate(b_cols):
        t = (bi + 0.5) / len(b_cols)
        bx = 352 + (608 - 352) * t
        by = (gy - 74) - 4.0 * 38.0 * t * (1.0 - t)
        c.ellipse("mid_landmark", bx, by, 7.0, 7.0, bcol)
        c.ellipse("lit_night", bx, by, 6.2, 6.2, bcol, a=0.92)
        c.glow_halo(bx, by, 14, bcol, bcol, 0.24)
    # Side garland posts
    for gx_p in (349.7, 610.2):
        for ri in range(4):
            c.rect("mid_landmark", gx_p - 3.8, gy - 72 + ri * 16, 7.6, 4.0, b_cols[ri])


def _draw_sky_and_harajuku(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Soft candy-peach-lavender-indigo Harajuku twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#26285C", "#F6A8B4", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#A676A6", "#FFEAD8", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF8EA", "#F2A8B6", 0.36, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#FCE2EC", 0.30)
    c.cirrus_streak(760, 22, 190, 3.0, "#DDE0F6", 0.28)
    c.cumulus_bank(240, 52, 162, 13, "#5A4478", "#C888A8", "#FFECF2", a=0.40, seed=31)
    c.cumulus_bank(728, 48, 166, 13, "#503C70", "#BC7C9C", "#FCE6EE", a=0.40, seed=73)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19102)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Serene Meiji Jingu cedar forest & hinoki torii behind lively pastel arch!
    _meiji_torii_and_cedars(c, gy)
    _takeshita_arch(c, gy)

    # Playful eclectic Harajuku fashion, crepe & stationery storefronts!
    _harajuku_shop(c, 6, 164, 114, "#F8DCE4", "#E6B8C6", "#E26A8A", "crepe")
    _harajuku_shop(c, 176, 162, 124, "#DDD4EE", "#BEB2D8", "#6C60B2", "fashion")
    _harajuku_shop(c, 622, 162, 124, "#F8EED2", "#DFD0A8", "#E6983C", "stationery")
    _harajuku_shop(c, 790, 164, 114, "#D2ECE8", "#A8D0CA", "#2E8A84", "sneaker")

    # Cute wooden A-frame crepe menu stand & pastel mint scooter parked outside crepe kiosk
    c.poly("near_street", [(124, gy - 18), (140, gy - 18), (142, gy - 1), (122, gy - 1)], "#F2D4DC")
    c.rect("near_street", 126, gy - 16, 12, 11, "#FAF6F0")
    c.ellipse("near_street", 132, gy - 11, 3.0, 3.0, "#E26A8A")
    # Playful pastel crepe garlands + vertical hanging lanterns inside side gaps
    for sx_g in (170, 783):
        for gi in range(3):
            c.ellipse("lit_night", sx_g, gy - 54 + gi * 16, 3.4, 4.2, ["#FF9CB8", "#FFE688", "#88E4DC"][gi], a=0.90)
            c.glow_halo(sx_g, gy - 54 + gi * 16, 9, "#FFE6A8", "#EE9EB8", 0.22)
    # Cute glowing pastel lollipop boulevard lamps!
    for lx_p in (312, 396, 564, 648):
        c.rect("near_street", lx_p - 1.6, gy - 44, 3.2, 44, "#4A4052")
        c.ellipse("near_street", lx_p, gy - 47, 6.2, 6.2, "#FAF6F4")
        c.ellipse("lit_night", lx_p, gy - 47, 4.8, 4.8, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 47, 16, "#FFE6A8", "#EE9EB8", 0.34)
    # Floating pastel festoon strings linking side shops to the central arch
    for x0_f, x1_f, yf in [(170, 348, 126), (612, 790, 126)]:
        c.path("near_street", f"M{x0_f},{yf}Q{(x0_f + x1_f) * 0.5},{yf + 16},{x1_f},{yf}", "#544858", a=0.58)
        for bi in range(6):
            t = (bi + 1) / 7.0
            bx = x0_f + (x1_f - x0_f) * t
            by = yf + 16 * 4.0 * t * (1.0 - t)
            bcol = ["#FF9CB8", "#FFE688", "#88E4DC", "#B6AEF4"][bi % 4]
            c.ellipse("lit_night", bx, by + 2.0, 2.4, 2.4, bcol, a=0.94)
            c.glow_halo(bx, by + 2.0, 9, bcol, bcol, 0.24)

    # Playful pastel-terrazzo checkered Harajuku pedestrian lane!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D4C6CE", "#A898A4"))
    row_ys = [gy, gy + 14, gy + 32, gy + 54, gy + 76, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 18 - ri
        step = PLACE_VB_W / cols
        for ci in range(cols):
            sx0 = ci * step
            col_t = "#F2E6EC" if (ri + ci) % 2 == 0 else "#C8B6C4"
            c.poly("ground_surface", [(sx0 + 1.0, y0 + 1.0), (sx0 + step - 1.0, y0 + 1.0), (sx0 + step + 1.0, y1 - 1.0), (sx0 - 1.0, y1 - 1.0)], col_t, a=0.72)
    rng = random.Random(191)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#FAF4F6" if gi % 2 else "#726470", a=0.28)
    for _ in range(36):
        c.ellipse("ground_surface", rng.uniform(16, 944), rng.uniform(gy + 4, gy + 44), 2.1, 1.2, ["#FF9CB8", "#FFE278", "#88E0D6"][rng.randint(0, 2)], a=0.68)
    for lx_p in (88, 257, 396, 480, 564, 703, 872):
        c.ellipse("ground_surface", lx_p, gy + 20, 48, 12, grad=rad_grad(lx_p, gy + 20, 48, "#FFE2C0", "#A898A4", 0.24, 0.0))


def build_harajuku() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/shibuya/harajuku",
        "Harajuku",
        "Takeshita Pastel Arch · Crepe Kiosk · Meiji Torii",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_harajuku(c)
    return c.to_scene_dict()
