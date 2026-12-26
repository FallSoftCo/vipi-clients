"""#151 UAE · Dubai — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Burj Khalifa, Burj Al Arab & Bastakiya (shard-04):
  - Electric Arabian desert twilight sky (deep indigo -> rose-copper ->
    molten peach-gold horizon haze), layered cumulus, crescent moon & stars
  - Hero landmarks:
      • Soaring stepped-silver needle spire of BURJ KHALIFA rising past
        glinting glass towers & glowing sunset rim bands!
      • Iconic billowing white-sail BURJ AL ARAB standing over turquoise
        Arabian Gulf water with diagrid cross-brace & glowing helipad!
  - Foreground heritage contrast: Warm coral-sandstone AL FAHIDI / BASTAKIYA
    wind-towers (*barjeel*) with wooden poles, carved mashrabiya lattices,
    gliding wooden Dubai Creek *abra* boat, lush date palms & desert sandstone quay
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _palm_tree(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(layer, f"M{x - 3.6},{base_y}Q{x + lean * 0.4 - 2.4},{base_y - h * 0.55},{tx - 2.0},{ty}L{tx + 2.0},{ty}Q{x + lean * 0.4 + 2.4},{base_y - h * 0.55},{x + 3.6},{base_y}Z", "#6E523C")
    for fi in range(6):
        c.rect(layer, x + lean * (fi / 6.0) - 2.6, base_y - (fi + 1) * (h / 7.0), 5.2, 1.4, "#4A3424", a=0.55)
    for dx, dy, cx_off, cy_off, col in [
        (-28, 12, -16, -12, "#2D5A3E"), (-22, -12, -12, -20, "#447850"),
        (-4, -22, -2, -26, "#5C8E58"), (18, -16, 12, -22, "#447850"),
        (28, 8, 16, -12, "#2B563C"), (16, 20, 12, -2, "#1E422E"),
        (-16, 20, -10, -2, "#1E422E"),
    ]:
        c.path(layer, f"M{tx},{ty}Q{tx + cx_off},{ty + cy_off},{tx + dx},{ty + dy}Q{tx + cx_off * 0.6},{ty + cy_off * 0.3},{tx},{ty + 2.0}Z", col)


def _draw_sky_and_gulf(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#18244E", "#F8A26A", 0.0, 0.96))
    c.rect("sky_haze", 0, 48, PLACE_VB_W, 148, grad=lin_grad(0, 48, 0, 196, "#B65C74", "#FFE6B4", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 130, 286, 114, grad=rad_grad(480, 130, 286, "#FFF6DE", "#E67C4E", 0.52, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C8", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#624678", "#CE7882", "#FFE2B2", a=0.40, seed=53)
    c.cumulus_bank(678, 38, 166, 14, "#543E6E", "#C06C7A", "#FCD6A8", a=0.40, seed=71)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(38):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Distant golden-peach Arabian desert dune horizon & sleek glass skyline silhouette
    c.path("far_horizon", "M0,186Q180,152,360,162Q580,148,760,164Q880,154,960,170L960,186Z", "#B88472", a=0.68)
    for tx_s, tw_s, th_s in [
        (218, 22, 62), (244, 18, 84), (266, 26, 56), (296, 20, 74),
        (320, 24, 92), (348, 18, 66), (370, 22, 108), (396, 20, 76),
        (534, 24, 88), (562, 18, 64), (584, 22, 96), (610, 20, 72),
    ]:
        c.rect("far_horizon", tx_s, 184 - th_s, tw_s, th_s, grad=lin_grad(tx_s, 184 - th_s, tx_s + tw_s, 184 - th_s, "#5A7696", "#2E425C"))
        for wy_s in range(184 - th_s + 8, 178, 10):
            for wx_s in range(tx_s + 3, tx_s + tw_s - 4, 5):
                if (wx_s + wy_s) % 3 == 0:
                    c.rect("lit_night", wx_s, wy_s, 2.8, 3.6, "#FFE6A8", a=0.68)

    # Grounded pale limestone/sand embankment plinth anchoring the Dubai Creek skyline
    c.rect("far_horizon", 198, 179, 564, 6.0, "#D4C4A8")
    c.rect("far_horizon", 198, 178.2, 564, 1.4, "#FAF4E6", a=0.72)

    # Shimmering turquoise Arabian Gulf / Dubai Creek water
    c.rect("mid_water", 0, 184, PLACE_VB_W, 48, grad=lin_grad(0, 184, 0, 232, "#1F6E82", "#103A4A"))
    for gi in range(126):
        gx_w = 18 + ((gi * 53 + (gi // 7) * 19) % 924)
        gy_w = 182 + ((gi * 7) % 46)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#C8EEF2" if gi % 2 else "#FFE2A2", a=0.36)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFD47E", a=0.30)


def _draw_dubai_icons_and_bastakiya(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO LANDMARK 1: Soaring stepped-silver needle spire of BURJ KHALIFA (cx=462!)
    bx = 462.0
    tiers = [
        (56, 184, 34), (44, 150, 30), (34, 120, 26), (25, 94, 24),
        (17, 70, 22), (11, 48, 20), (6.4, 28, 16), (3.2, 12, 10),
    ]
    for tw_t, base_t, h_t in tiers:
        top_t = base_t - h_t
        c.rect("mid_landmark", bx - tw_t * 0.5, top_t, tw_t, h_t, grad=lin_grad(bx - tw_t * 0.5, top_t, bx + tw_t * 0.5, top_t, "#DDE8F2", "#728EA8"))
        # Sunlit left glass fin highlight & recessed horizontal spandrel stripes
        c.rect("mid_landmark", bx - tw_t * 0.5, top_t, max(1.2, tw_t * 0.24), h_t, "#F8FBFF", a=0.68)
        for sy_t in range(int(top_t + 4), int(base_t), 6):
            c.rect("mid_landmark", bx - tw_t * 0.45, sy_t, tw_t * 0.9, 1.0, "#4A6680", a=0.42)
            if tw_t >= 14 and sy_t % 12 == 0:
                c.rect("lit_night", bx - tw_t * 0.35, sy_t + 1.4, tw_t * 0.7, 1.8, "#B8E8FF", a=0.66)
    # Iconic summit spire beacon glowing into the Arabian twilight
    c.rect("mid_landmark", bx - 0.8, 2, 1.6, 12, "#F2F6FA")
    c.ellipse("lit_night", bx, 2.5, 2.0, 2.0, "#FFFFFF")
    c.glow_halo(bx, 2.5, 10, "#B8F0FF", "#5AA8E8", 0.46)

    # HERO LANDMARK 2: Iconic billowing sail of BURJ AL ARAB rising from Gulf (cx=686!)
    ax = 686.0
    c.rect("mid_landmark", ax - 36, 184, 72, 16, "#E2D6BE", rx=2.0)
    # Sweeping billowing white Teflon sail curve + cobalt-blue diagrid spine!
    c.path("mid_landmark", f"M{ax - 22},184L{ax - 22},66Q{ax + 38},{108},{ax + 24},184Z", grad=lin_grad(ax - 22, 66, ax + 34, 184, "#FFFFFF", "#C8D8E6"))
    c.rect("mid_landmark", ax - 24, 52, 4.6, 134, "#4A6886")
    # Crisp structural blue diagrid V-braces across sail face
    for dy_g in (94, 126, 158):
        c.rect("mid_landmark", ax - 20, dy_g, 38 - (184 - dy_g) * 0.08, 2.0, "#5C7C98", a=0.58)
    # Iconic cantilevered circular Skyview helipad near top!
    c.rect("mid_landmark", ax - 34, 82, 14, 4.2, "#FAF6EE")
    c.rect("mid_landmark", ax - 32, 86, 10, 4.0, "#546E84")
    c.ellipse("lit_night", ax - 22, 86, 2.4, 2.4, "#8EE8FF", a=0.80)
    c.rect("lit_night", ax - 18, 98, 26, 2.0, "#9AE8FF", a=0.72)
    c.rect("lit_night", ax - 18, 130, 32, 2.0, "#FFD888", a=0.72)
    c.rect("lit_night", ax - 18, 162, 34, 2.0, "#9AE8FF", a=0.72)

    # Flanking coral-sandstone Heritage BASTAKIYA wind-tower houses (barjeel)!
    for bx_h, bw_h, btop, has_tower in [
        (6, 192, 106, True),
        (762, 192, 108, True),
    ]:
        c.rect("mid_architecture", bx_h, btop, bw_h, gy - btop, grad=lin_grad(bx_h, btop, bx_h + bw_h, btop, "#E8D2AC", "#B89A70"))
        for bi in range(48):
            c.rect("mid_architecture", bx_h + 6 + ((bi * 29) % 176), btop + 8 + ((bi * 13) % 102), 5.6, 1.8, "#FAF0DC" if bi % 2 else "#846A46", a=0.34)
        # Coral crenellated rooftop parapet merlons
        for mx_b in range(int(bx_h + 4), int(bx_h + bw_h - 6), 14):
            c.rect("mid_architecture", mx_b, btop - 6.0, 8.2, 6.0, "#DEC69C")
            c.rect("mid_architecture", mx_b, btop - 6.0, 8.2, 1.2, "#FAF4E6", a=0.58)
        # Iconic square Arabian wind-tower (barjeel) with protruding teak poles!
        if has_tower:
            tx_w = bx_h + (120 if bx_h < 400 else 32)
            c.rect("mid_architecture", tx_w, btop - 48, 38, 48, grad=lin_grad(tx_w, btop - 48, tx_w + 38, btop - 48, "#ECDAAC", "#BE9E72"))
            for po in range(4):
                c.rect("mid_architecture", tx_w - 4.5, btop - 42 + po * 6.5, 47, 1.6, "#6E4A2E")
            for lx_v in (tx_w + 7, tx_w + 17, tx_w + 27):
                c.rect("mid_architecture", lx_v, btop - 40, 4.6, 28, "#3B2E24")
        # Glowing carved mashrabiya lattice windows (keep wood mullions crisp on lit_night!)
        for wx in (bx_h + 24, bx_h + 86, bx_h + 148):
            c.rect("mid_architecture", wx, btop + 18, 22, 26, "#3A2C22", rx=3.0)
            c.rect("lit_night", wx + 1.5, btop + 19.5, 19, 23, "#FFE29C", a=0.80, rx=2.2)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx + 10.4, btop + 18, 1.2, 26, "#6E4E34")
                c.rect(ln, wx, btop + 30.4, 22, 1.2, "#6E4E34")
            c.rect("mid_architecture", wx - 3.6, btop + 42, 29.2, 2.0, "#5E3E26")
            for pk in range(5):
                c.rect("mid_architecture", wx - 2.4 + pk * 6.4, btop + 37, 1.2, 5.2, "#5E3E26")
        c.scalloped_awning("mid_architecture", bx_h + 4, gy - 60, bw_h - 8, 13, 9, "#9E362E", "#FAF4EA", "#1E1416")
        c.rect("mid_architecture", bx_h + 10, gy - 47, bw_h - 20, 47, "#2E221E")
        c.rect("lit_night", bx_h + 16, gy - 40, bw_h - 32, 30, "#FFD888", a=0.82)

    # Classic wooden Dubai Creek ABRA ferry boat gliding across foreground water!
    ax_b = 358.0
    c.rect("near_street", 204, 186, 552, 24, "#1B6478", a=0.88)
    for gi in range(38):
        c.rect("near_street", 214 + ((gi * 49) % 532), 189 + ((gi * 5) % 16), 14 + (gi % 3) * 5, 1.2, "#D2F2F6" if gi % 2 else "#FFE09E", a=0.34)
    c.poly("near_street", [(ax_b - 34, 197), (ax_b + 36, 197), (ax_b + 28, 205), (ax_b - 26, 205)], "#7A4826")
    c.rect("near_street", ax_b - 30, 196.2, 62, 1.6, "#DFB67E")
    c.rect("near_street", ax_b - 20, 186, 40, 3.0, "#1E5648")
    c.rect("near_street", ax_b - 20, 188.6, 40, 1.2, "#FAF4E6", a=0.85)
    c.rect("near_street", ax_b - 18, 189, 2.0, 8.0, "#5A3620")
    c.rect("near_street", ax_b + 16, 189, 2.0, 8.0, "#5A3620")
    c.rect("near_street", ax_b - 48, 204.2, 20, 1.2, "#E4F6FA", a=0.62)
    c.ellipse("lit_night", ax_b, 192.0, 2.0, 2.0, "#FFF2C0")

    # Lush date palms & limestone Arabian waterfront promenade parapet
    _palm_tree(c, "near_street", 232, gy - 8, 108, -14)
    _palm_tree(c, "near_street", 734, gy - 8, 104, 14)
    c.rect("near_street", 204, gy - 22, 552, 22, "#D8C8AE")
    for bl in range(44):
        c.rect("near_street", 210 + bl * 12.4, gy - 20, 8.2, 17, "#E8DAC2" if bl % 2 else "#C2B296", a=0.58)
    c.rect("near_street", 202, gy - 25, 556, 3.6, "#FAF4E8")
    for lx_a in (292, 588):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 44, "#243038")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_a - 5, gy - 68), (lx_a + 5, gy - 68), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Sun-warmed golden desert sandstone Dubai Creek promenade pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D8C29C", "#9E8664"))
    stone_cols = ["#E4CEAA", "#C4AE88", "#EEDAB8", "#B49E7A"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF8EC", a=0.24)
            x_cur += w
            idx += 1
    for i in range(580):
        fx_g = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy_g = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx_g, fy_g, 1.6, 1.0, "#FFF8EC" if i % 2 else "#645038", a=0.20)


def build_dubai() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ae/dubai",
        "Dubai",
        "Burj Khalifa · Burj Al Arab · Bastakiya Wind-Towers · Creek Abra",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_gulf(c)
    _draw_dubai_icons_and_bastakiya(c)
    return c.to_scene_dict()
