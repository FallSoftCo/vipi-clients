"""#195 Japan · Tokyo · Taito · Yanaka — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Yanaka Ginza Showa Old Town & Yuyake Dandan:
  - Nostalgic glowing tangerine-persimmon-lavender Tokyo sunset sky with soft
    cumulus clouds, crescent moon & Random(19502) starfield
  - Authentic old-Tokyo Showa neighborhood charm:
      • Rising stepped stone terrace YŪYAKE DANDAN ("Sunset Stairs") with warm
        central handrail receding toward the glowing horizon!
      • Classic wooden Showa merchant shophouses (tea, ceramics & cat-shaped
        taiyaki bakery) with tiled hip roofs, sliding lattice doors & noren
      • Adorable perched silhouette CATS lounging along eaves & stone steps!
  - Atmospheric finishing craft:
      • Crimson autumn momiji maple canopy & slender bamboo planters
      • Warm wooden denchu utility poles with sagging ribbon wires
      • Hand-laid narrow Yanaka flagstone alley glowing with amber lanterns!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _showa_shop(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, wa: str, wb: str, awc: str, mode: str
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wa, wb))
    # Horizontal aged cedar clapboard siding courses
    for sy_s in range(int(top_y + 18), int(gy - 48), 9):
        c.rect("mid_architecture", x + 2, sy_s, w - 4, 1.0, "#382820", a=0.26)
    # Overhanging sloped dark kawara clay-tile roof with scalloped eave tiles
    c.poly("mid_architecture", [(x - 9, top_y + 20), (x + 12, top_y - 8), (x + w - 12, top_y - 8), (x + w + 9, top_y + 20)], "#38353E")
    for rr_y in (top_y + 1, top_y + 10):
        c.rect("mid_architecture", x + 6, rr_y, w - 12, 1.2, "#24222A", a=0.52)
    for ti in range(int((w + 14) // 9)):
        c.rect("mid_architecture", x - 5 + ti * 9, top_y + 17, 3.2, 3.8, "#565260" if ti % 2 else "#24222A")
    c.rect("mid_architecture", x + 10, top_y - 11, w - 20, 3.2, "#6E6A78")
    # Upper-floor lattice shōji windows with subtle wooden balcony rail
    for ci in range(2):
        wx = x + 18 + ci * (w - 36 - 44)
        wy = top_y + 28
        c.rect("mid_architecture", wx, wy, 44, 28, "#2A201B")
        c.rect("lit_night", wx + 2, wy + 2, 40, 24, "#FFD888", a=0.76)
        for mx in range(1, 4):
            c.rect("mid_architecture", wx + mx * 11, wy, 1.2, 28, "#4A3628")
            c.rect("lit_night", wx + mx * 11, wy, 1.2, 28, "#3C2C20", a=0.84)
        c.rect("mid_architecture", wx, wy + 13.5, 44, 1.2, "#4A3628")
        c.rect("lit_night", wx, wy + 13.5, 44, 1.2, "#3C2C20", a=0.84)
        # Wooden flower-pot rail
        c.rect("mid_architecture", wx - 3, wy + 26, 50, 2.0, "#5E4634")
    # Ground-floor warm retro Showa storefront with glowing shōji & hanging noren
    c.rect("mid_architecture", x + 10, gy - 46, w - 20, 46, "#241A16")
    c.rect("lit_night", x + 14, gy - 42, w - 28, 38, "#F8C87A", a=0.66)
    c.scalloped_awning("mid_architecture", x + 6, gy - 48, w - 12, 8.0, 6, awc, "#FAF2E4", "#241816")
    for ni in range(4):
        nw = (w - 36) / 4.0
        c.rect("mid_architecture", x + 18 + ni * nw + 1, gy - 40, nw - 2, 16, awc)
        c.rect("lit_night", x + 18 + ni * nw + 1, gy - 40, nw - 2, 16, awc, a=0.86)
        c.ellipse("mid_architecture", x + 18 + ni * nw + nw * 0.5, gy - 32, 2.4, 2.4, "#FAF0DA", a=0.76)
    # Bespoke Yanaka goods: ceramic pottery bowls OR glowing warm taiyaki display
    if mode == "ceramics":
        c.rect("mid_architecture", x + 18, gy - 14, w - 36, 9.0, "#7C5A3E")
        for bi in range(4):
            bx = x + 28 + bi * ((w - 56) / 3.0)
            c.ellipse("mid_architecture", fx := bx, gy - 17, 4.8, 3.0, ["#3B647A", "#D4B68C", "#8E4A3A", "#567A5A"][bi])
            c.rect("mid_architecture", fx - 3.6, gy - 17, 7.2, 2.2, "#FAF4E8", a=0.45)
    else:
        c.rect("mid_architecture", x + 18, gy - 14, w - 36, 9.0, "#8E643C")
        for ti in range(3):
            tx = x + 36 + ti * ((w - 72) / 2.0)
            c.ellipse("mid_architecture", tx, gy - 17.5, 5.2, 3.2, "#E49A4A")
    # Warm glowing paper lantern under storefront eave
    lx_c = x + w * 0.5
    c.ellipse("lit_night", lx_c, gy - 32, 3.8, 5.0, "#FFF2BE" if mode == "ceramics" else "#FF7450", a=0.94)
    c.glow_halo(lx_c, gy - 32, 14, "#FFE49C", "#E07834", 0.30)
    # Charming sleeping cat silhouette perched right on roof eave!
    cx_cat = x + (w - 30 if mode == "ceramics" else 30)
    c.ellipse("mid_architecture", cx_cat, top_y - 12, 6.2, 3.8, "#282224")
    c.ellipse("mid_architecture", cx_cat + 4.8, top_y - 14.5, 3.2, 3.0, "#282224")
    c.poly("mid_architecture", [(cx_cat + 3, top_y - 16), (cx_cat + 4, top_y - 19.5), (cx_cat + 6, top_y - 16.5)], "#282224")
    c.poly("mid_architecture", [(cx_cat + 5, top_y - 16.5), (cx_cat + 7, top_y - 19.5), (cx_cat + 8, top_y - 16)], "#282224")


def _momiji_maple(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float) -> None:
    tx, ty = x + lean, gy - h
    c.rect("near_street", x - 11, gy - 3, 22, 3.5, "#6E6866")
    c.path("near_street", f"M{x - 3.4},{gy}Q{x + lean * 0.4 - 1.8},{gy - h * 0.55},{tx - 1.5},{ty + 8}L{tx + 1.5},{ty + 8}Q{x + lean * 0.4 + 1.8},{gy - h * 0.55},{x + 3.4},{gy}Z", "#4D3832")
    for ox, oy, rx, ry, col in [
        (-18, 2, 16, 8.5, "#A83A2C"), (18, 2, 15, 8.0, "#BA4432"),
        (-4, -12, 20, 9.5, "#D65A3C"), (8, -4, 16, 8.0, "#E47244"), (0, -20, 14, 7.2, "#EC8E4E"),
    ]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng_m = random.Random(int(x) * 23 + 11)
    for _ in range(74):
        c.ellipse("near_street", tx + rng_m.uniform(-34, 34), ty + rng_m.uniform(-28, 12), rng_m.uniform(1.8, 3.3), rng_m.uniform(1.1, 2.0), "#F4A456" if rng_m.random() < 0.55 else "#9A2E24", a=0.88)


def _draw_sky_and_yanaka(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic nostalgic Yanaka tangerine-persimmon-lavender sunset sky!
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#26285A", "#F6945C", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#B45E78", "#FFE6B8", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 122, 148, 148, grad=rad_grad(480, 122, 148, "#FFF8DE", "#F48A54", 0.40, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#FCE2C8", 0.30)
    c.cirrus_streak(760, 22, 190, 3.0, "#E8C8D4", 0.28)
    c.cumulus_bank(240, 52, 162, 13, "#5C4068", "#CA7A84", "#FFE8C4", a=0.40, seed=39)
    c.cumulus_bank(728, 48, 166, 13, "#523860", "#BE707C", "#FCE2BA", a=0.40, seed=81)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19502)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Distant quiet tiled rooftops flanking Yūyake Dandan sunset crest!
    c.path("far_horizon", "M0,224L0,156L180,148L360,154L590,152L770,148L960,156L960,224Z", "#5E4A56", a=0.88)
    for gx_r, gw_r, gh_r in [(200, 54, 48), (260, 48, 56), (652, 48, 54), (706, 54, 46)]:
        c.rect("far_horizon", gx_r, gy - 4 - gh_r, gw_r, gh_r, "#6C565E", a=0.94)
        c.poly("far_horizon", [(gx_r - 4, gy - 4 - gh_r), (gx_r + gw_r * 0.5, gy - 18 - gh_r), (gx_r + gw_r + 4, gy - 4 - gh_r)], "#463842")
        c.rect("lit_night", gx_r + 12, gy - 26, gw_r - 24, 6.0, "#FFD880", a=0.66)

    # Iconic YŪYAKE DANDAN ("Sunset Stairs") receding softly toward golden horizon!
    # Distant silhouette temple gate & glowing top-landing street lanterns framing stairs crest
    c.rect("far_horizon", 422, gy - 84, 116, 16, "#5C4448")
    c.path("far_horizon", f"M414,{gy - 82}Q480,{gy - 98},{546},{gy - 82}Z", "#3B323A")
    for lx_top in (436, 524):
        c.rect("mid_landmark", lx_top - 1.2, gy - 86, 2.4, 20, "#3E3432")
        c.ellipse("lit_night", lx_top, gy - 86, 2.6, 3.2, "#FFE6A0", a=0.92)
        c.glow_halo(lx_top, gy - 86, 11, "#FFE296", "#E89234", 0.28)
    for si in range(10):
        sw = 244 - si * 12
        sy = gy - 4 - si * 6.5
        c.rect("mid_landmark", 480 - sw * 0.5, sy, sw, 6.6, "#8C827E" if si % 2 == 0 else "#786E6A")
        c.rect("mid_landmark", 480 - sw * 0.5, sy, sw, 1.4, "#B8ADA6", a=0.62)
        for jx in range(4):
            cx_j = 480 - sw * 0.36 + jx * (sw * 0.24)
            c.rect("mid_landmark", cx_j, sy + 1.4, 1.1, 5.2, "#5E5652", a=0.45)
    # Stone stair side walls & slender bronze central handrail + top landing stone bollards
    c.poly("mid_landmark", [(354, gy), (382, gy), (416, gy - 68), (402, gy - 68)], "#685E5C")
    c.poly("mid_landmark", [(606, gy), (578, gy), (544, gy - 68), (558, gy - 68)], "#685E5C")
    c.rect("mid_landmark", 478.6, gy - 68, 2.8, 68, "#4A4444")
    # Classic wooden cat perched on stair railing edge!
    c.ellipse("mid_landmark", 392, gy - 38, 5.2, 3.6, "#D88644")
    c.ellipse("mid_landmark", 395.5, gy - 41.5, 2.8, 2.6, "#D88644")

    # Wooden utility poles with ceramic pin insulators & thin closed sagging wire ribbons!
    for px_u in (330, 630):
        c.rect("mid_landmark", px_u - 2.4, 68, 4.8, gy - 68, "#4A403E")
        c.rect("mid_landmark", px_u - 14, 82, 28, 2.6, "#3A3230")
        for ix_u in (-11, -5, 5, 11):
            c.rect("mid_landmark", px_u + ix_u - 0.9, 78.8, 1.8, 3.6, "#D8DFE6")
        c.rect("mid_landmark", px_u + (5 if px_u < 480 else -12), 98, 7.0, 11.0, "#5C585C")
    for wy_u in (83, 96):
        c.path("mid_landmark", f"M0,{wy_u}Q330,{wy_u + 14},480,{wy_u + 8}T960,{wy_u + 2}L960,{wy_u + 3.2}T480,{wy_u + 9.2}Q330,{wy_u + 15.2},0,{wy_u + 1.2}Z", "#2E2426", a=0.56)
    # Tiny silhouetted evening sparrows perched gracefully on central wire
    for bx_s, by_s in [(458, 91.0), (470, 91.4), (506, 90.2)]:
        c.ellipse("mid_landmark", bx_s, by_s, 2.6, 1.9, "#241E22")
        c.ellipse("mid_landmark", bx_s + 1.8, by_s - 1.1, 1.5, 1.4, "#241E22")

    # Cozy flanking Showa wooden merchant shophouses (ceramics & taiyaki!)
    _showa_shop(c, 8, 178, 108, "#6E5848", "#48382E", "#2C546E", "ceramics")
    _showa_shop(c, 194, 152, 122, "#D8C6AC", "#B4A084", "#B84232", "taiyaki")
    _showa_shop(c, 614, 152, 122, "#C8B8A2", "#A4927C", "#3A644A", "ceramics")
    _showa_shop(c, 774, 178, 108, "#5C483E", "#3A2C26", "#9E3B2E", "taiyaki")

    # Crimson autumn momiji maples framing Yūyake Dandan stairs
    _momiji_maple(c, 366, gy - 1, 92, 6)
    _momiji_maple(c, 594, gy - 1, 94, -6)
    # Warm vintage Yanaka lantern street posts flanking stairs
    for lx_p in (312, 412, 548, 648):
        c.rect("near_street", lx_p - 1.8, gy - 42, 3.6, 42, "#3E3432")
        c.rect("near_street", lx_p - 6.0, gy - 43, 12.0, 2.2, "#3E3432")
        c.ellipse("lit_night", lx_p, gy - 36, 3.8, 4.8, "#FFF0B8", a=0.95)
        c.glow_halo(lx_p, gy - 36, 15, "#FFE296", "#E89234", 0.34)
    # Potted terracotta ferns framing narrow alley
    for px_f in (188, 768):
        c.rect("near_street", px_f - 4.5, gy - 8, 9.0, 8, "#A6563C")
        c.ellipse("near_street", px_f, gy - 12, 6.8, 4.6, "#32623C")
        c.ellipse("near_street", px_f + 2, gy - 13.5, 3.2, 2.2, "#548C54", a=0.82)

    # Hand-laid narrow Yanaka granite flagstone alley scattered with crimson maple leaves!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9A8E86", "#6A605A"))
    row_ys = [gy, gy + 14, gy + 32, gy + 54, gy + 76, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 17 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#A49890", "#92867E", "#AEA298", "#867A72", "#9B8F86"][hx % 5]
            c.poly("ground_surface", [(sx0 + 1.1, y0 + 1.0), (sx0 + step - 1.1, y0 + 1.0), (sx0 + step + 1.6, y1 - 1.0), (sx0 - 1.1, y1 - 1.0)], tone, a=0.80)
    rng = random.Random(195)
    for gi in range(780):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6ECE4" if gi % 2 else "#423A36", a=0.28)
    for _ in range(52):
        lx_m = rng.uniform(280, 680)
        c.ellipse("ground_surface", lx_m, rng.uniform(gy + 3, gy + 44), 2.3, 1.3, "#D65A3C" if rng.random() < 0.65 else "#E88E4A", a=0.80)
    for lx_p in (97, 270, 412, 548, 690, 863):
        c.ellipse("ground_surface", lx_p, gy + 20, 46, 11, grad=rad_grad(lx_p, gy + 20, 46, "#FFD484", "#6A605A", 0.24, 0.0))


def build_yanaka() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/taito/yanaka",
        "Yanaka",
        "Yūyake Dandan Stairs · Showa Machiya · Cats · Maples",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_yanaka(c)
    return c.to_scene_dict()
