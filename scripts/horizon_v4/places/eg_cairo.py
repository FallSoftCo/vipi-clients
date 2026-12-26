"""#152 Egypt · Cairo — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Great Pyramids of Giza, Sphinx & Nile Feluccas (shard-04):
  - Molten Egyptian desert sunset sky (deep indigo -> rose-amber -> saffron
    gold horizon glow), soaring desert swifts, cumulus, crescent moon & stars
  - Hero landmarks: Unmistakable terraced GREAT PYRAMIDS OF GIZA (Khufu, Khafre
    with smooth limestone casing cap & Menkaure!) sculpted in warm sunlit-gold
    & cool violet-sienna shadow facets!
  - Iconic seated GREAT SPHINX silhouette silhouetted across the golden Giza
    plateau + faint Islamic Cairo Citadel dome & minarets on left horizon!
  - Wide shimmering NILE RIVER gliding beneath lush Nile date palms with
    graceful white-sailed traditional wooden FELUCCA lateen boats!
  - Foreground: Sun-warmed sandstone Nile Corniche balustrade, brass lanterns,
    terracotta amphorae & Egyptian limestone promenade pavers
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


def _draw_sky_and_pyramids(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E224A", "#F8A45C", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#C45E52", "#FFE6A8", 0.0, 0.48))
    c.ellipse("sky_haze", 480, 128, 300, 118, grad=rad_grad(480, 128, 300, "#FFF6D8", "#E67E44", 0.56, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.30)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C0", 0.28)
    c.cumulus_bank(304, 42, 152, 13, "#6E4A68", "#D47872", "#FFE4A6", a=0.40, seed=59)
    c.cumulus_bank(678, 38, 166, 14, "#5E4062", "#C46C6A", "#FCD89E", a=0.40, seed=79)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for bx_s, by_s, sc in [(378, 66, 1.0), (402, 58, 0.82), (562, 62, 0.90), (586, 72, 0.78)]:
        c.path("sky_haze", f"M{bx_s - 6 * sc},{by_s}Q{bx_s - 2 * sc},{by_s - 4 * sc},{bx_s},{by_s - 1 * sc}Q{bx_s + 2 * sc},{by_s - 4 * sc},{bx_s + 6 * sc},{by_s}Q{bx_s + 2 * sc},{by_s - 1.5 * sc},{bx_s},{by_s + 1 * sc}Q{bx_s - 2 * sc},{by_s - 1.5 * sc},{bx_s - 6 * sc},{by_s}Z", "#2E2634", a=0.68)
    for i in range(38):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Sweeping distant Saharan Giza desert dune plateau
    c.path("far_horizon", "M0,182Q220,152,480,162Q740,148,960,168L960,182Z", grad=lin_grad(0, 148, 0, 182, "#D29B6A", "#A6724C"))

    # Distant Islamic Cairo Muhammad Ali Mosque dome & twin minarets echo on far left ridge
    c.rect("far_horizon", 62, 134, 86, 36, "#C49E7C", a=0.78)
    c.path("far_horizon", "M82,134Q105,108,128,134Z", "#B28A6A", a=0.82)
    for mn_x in (68, 142):
        c.rect("far_horizon", mn_x, 86, 4.0, 52, "#B89070", a=0.80)
        c.poly("far_horizon", [(mn_x - 0.5, 86), (mn_x + 2.0, 74), (mn_x + 4.5, 86)], "#9A745A", a=0.80)

    # HERO LANDMARKS: GREAT PYRAMIDS OF GIZA (Khufu, Khafre w/ limestone cap, Menkaure!)
    # Two-plane sunlit gold vs cool rose-sienna shadow facets + limestone course texture!
    for px_c, base_w, top_y, cap in [
        (336.0, 214.0, 62.0, False),   # Khufu (Great Pyramid)
        (524.0, 238.0, 50.0, True),    # Khafre (with smooth original limestone casing cap!)
        (706.0, 132.0, 112.0, False),  # Menkaure
    ]:
        base_y = 180.0
        hw = base_w * 0.5
        # Sunlit left triangular face
        c.poly("mid_landmark", [(px_c - hw, base_y), (px_c, top_y), (px_c + hw * 0.14, base_y)], grad=lin_grad(px_c - hw, top_y, px_c, base_y, "#F4CA86", "#C88E54"))
        # Cool shaded right triangular face
        c.poly("mid_landmark", [(px_c, top_y), (px_c + hw, base_y), (px_c + hw * 0.14, base_y)], grad=lin_grad(px_c, top_y, px_c + hw, base_y, "#A86C4E", "#6E4438"))
        # Horizontal ancient limestone block courses & weathered sun flecks across pyramid faces
        for cy_p in range(int(top_y + 10), int(base_y), 7):
            frac = (cy_p - top_y) / (base_y - top_y)
            c.rect("mid_landmark", px_c - hw * frac + 2, cy_p, hw * frac * 1.12 - 2, 1.2, "#FFF2CE", a=0.26)
            c.rect("mid_landmark", px_c + hw * frac * 0.14, cy_p, hw * frac * 0.86 - 2, 1.2, "#4E2E26", a=0.28)
        for bi in range(44):
            yf = 0.25 + ((bi * 17) % 72) / 100.0
            cy_b = top_y + (base_y - top_y) * yf
            xf = -hw * yf + ((bi * 29) % max(4, int(hw * yf * 1.8)))
            c.rect("mid_landmark", px_c + xf, cy_b, 5.2, 1.8, "#FFF2CC" if xf < 0 else "#5A3428", a=0.26)
        # Iconic smooth pale limestone casing cap atop Khafre!
        if cap:
            f_cap = 0.24
            cy_cap = top_y + (base_y - top_y) * f_cap
            c.poly("mid_landmark", [(px_c - hw * f_cap, cy_cap), (px_c, top_y), (px_c + hw * f_cap * 0.14, cy_cap)], "#FAF0D8")
            c.poly("mid_landmark", [(px_c, top_y), (px_c + hw * f_cap, cy_cap), (px_c + hw * f_cap * 0.14, cy_cap)], "#CBB290")

    # Iconic seated GREAT SPHINX silhouette overlooking Giza plateau (right-center!)
    sx_p, sy_p = 638.0, 178.0
    c.poly("mid_landmark", [(sx_p - 28, sy_p), (sx_p - 24, sy_p - 12), (sx_p + 18, sy_p - 12), (sx_p + 24, sy_p)], "#C8925C")
    c.rect("mid_landmark", sx_p - 26, sy_p - 4.5, 22, 4.5, "#B27E4E")
    c.ellipse("mid_landmark", sx_p - 18, sy_p - 20, 7.6, 8.2, "#D4A068")
    c.poly("mid_landmark", [(sx_p - 26, sy_p - 12), (sx_p - 22, sy_p - 26), (sx_p - 12, sy_p - 26), (sx_p - 9, sy_p - 12)], "#9E6C42")

    # Grounded Nile river shoreline sand bank framing the Giza plateau & Sphinx
    c.rect("mid_water", 0, 177, PLACE_VB_W, 5.2, "#C8A674")
    c.rect("mid_water", 0, 176.2, PLACE_VB_W, 1.2, "#F2DCAC", a=0.72)

    # Wide shimmering NILE RIVER reflecting the golden desert sky!
    c.rect("mid_water", 0, 182, PLACE_VB_W, 50, grad=lin_grad(0, 182, 0, 232, "#245A72", "#113042"))
    # Inverted soft golden pyramid reflections in calm Nile water
    c.poly("mid_water", [(240, 180), (336, 220), (432, 180)], "#E8B676", a=0.18)
    c.poly("mid_water", [(420, 180), (524, 226), (628, 180)], "#E8B676", a=0.18)
    for gi in range(132):
        gx_w = 14 + ((gi * 53 + (gi // 7) * 19) % 932)
        gy_w = 182 + ((gi * 7) % 46)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#F6D298" if gi % 2 else "#CBE4EE", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFB866", a=0.30)


def _draw_feluccas_and_corniche(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Graceful traditional white-sailed wooden Nile FELUCCA lateen boats on near_street
    # so sweeping triangular sails rise cleanly IN FRONT of the pyramids!
    for fx_b, sc in [(262, 0.92), (468, 1.02), (712, 0.86)]:
        c.poly("near_street", [(fx_b - 24 * sc, 200), (fx_b + 26 * sc, 200), (fx_b + 18 * sc, 206), (fx_b - 18 * sc, 206)], "#6E4226")
        c.rect("near_street", fx_b - 22 * sc, 198.8, 46 * sc, 1.8, "#C89864")
        # Iconic sweeping triangular lateen sail curving aloft!
        c.path("near_street", f"M{fx_b - 10 * sc},198Q{fx_b + 2 * sc},{170 - 18 * sc},{fx_b + 18 * sc},{154 - 12 * sc}Q{fx_b + 11 * sc},{182 - 2 * sc},{fx_b + 16 * sc},198Z", "#FAF4E6")
        c.path("near_street", f"M{fx_b - 10 * sc},198Q{fx_b + 2 * sc},{170 - 18 * sc},{fx_b + 18 * sc},{154 - 12 * sc}L{fx_b + 16 * sc},{155 - 12 * sc}Q{fx_b},{170 - 18 * sc},{fx_b - 12 * sc},198Z", "#5E3C26")
        c.rect("near_street", fx_b - 34 * sc, 204.2, 16 * sc, 1.1, "#E4F4FA", a=0.58)
        c.ellipse("lit_night", fx_b - 16 * sc, 196, 1.8, 1.8, "#FFE6A2")

    # Warm honey-limestone Cairo Nile Corniche promenade & lush date palms flanking villas!
    _palm_tree(c, "near_street", 122, gy - 8, 120, 12)
    _palm_tree(c, "near_street", 174, gy - 8, 98, -10)
    _palm_tree(c, "near_street", 788, gy - 8, 102, 10)
    _palm_tree(c, "near_street", 842, gy - 8, 122, -12)
    # Flanking heritage Zamalek sandstone villa wing arches on far left & right
    for bx_v in (6, 854):
        c.rect("mid_architecture", bx_v, 118, 98, gy - 118, grad=lin_grad(bx_v, 118, bx_v + 98, 118, "#E8CEAA", "#B8986E"))
        for bi in range(28):
            c.rect("mid_architecture", bx_v + 6 + ((bi * 19) % 82), 124 + ((bi * 11) % 88), 5.2, 1.6, "#FFF8EC" if bi % 2 else "#846846", a=0.32)
        for wx_v in (bx_v + 16, bx_v + 58):
            c.rect("mid_architecture", wx_v, 134, 22, 26, "#2E3038", rx=3.0)
            c.rect("lit_night", wx_v + 1.4, 135.4, 19.2, 23.2, "#FFE29C", a=0.80, rx=2.2)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_v + 10.4, 134, 1.2, 26, "#5C4430")
                c.rect(ln, wx_v, 146.4, 22, 1.2, "#5C4430")
        c.rect("mid_architecture", bx_v - 2, 112, 102, 6.5, "#DEC298")
    # Classic Nile Corniche carved sandstone balustrade & vintage brass globe lamps!
    c.rect("near_street", 104, gy - 22, 750, 22, "#DCC8AA")
    for bl in range(58):
        c.rect("near_street", 110 + bl * 12.8, gy - 20, 8.2, 17, "#ECDAC0" if bl % 2 else "#C4AE8E", a=0.58)
    c.rect("near_street", 102, gy - 25, 754, 3.6, "#FAF2E4")
    # Terracotta Egyptian amphorae planters along the Nile parapet
    for ptx in (212, 368, 592, 748):
        c.ellipse("near_street", ptx, gy - 11, 6.8, 9.2, "#BE6440")
        c.rect("near_street", ptx - 5.0, gy - 21, 10.0, 2.8, "#CE744C")
        c.ellipse("near_street", ptx - 2.4, gy - 23.5, 4.0, 3.0, "#466E44")
        c.ellipse("near_street", ptx + 2.6, gy - 24.0, 4.0, 3.2, "#5A844E")
    for lx_a in (188, 412, 548, 772):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 44, "#243038")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_a - 5, gy - 68), (lx_a + 5, gy - 68), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Warm sun-bleached Egyptian limestone & sand Corniche promenade pavers!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#DEC69E", "#A48A64"))
    stone_cols = ["#E8D2AA", "#C8AE86", "#F2DEC0", "#B89E78"]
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
    # Extra carved Nile sandstone masonry texture & distant desert camel caravan silhouette!
    for bi_c in range(36):
        c.rect("near_street", 110 + ((bi_c * 37) % 720), gy - 18 + ((bi_c * 7) % 14), 8.2, 2.0, "#F6E8CE" if bi_c % 2 else "#9C8464", a=0.35)
    for cm_x in (202, 218, 232):
        c.ellipse("far_horizon", cm_x, 174, 4.4, 2.8, "#6E4A36", a=0.82)
        c.ellipse("far_horizon", cm_x, 171.6, 2.2, 2.0, "#6E4A36", a=0.82)
        c.rect("far_horizon", cm_x - 3.0, 174, 1.0, 4.2, "#6E4A36", a=0.82)
        c.rect("far_horizon", cm_x + 2.0, 174, 1.0, 4.2, "#6E4A36", a=0.82)
    for i in range(580):
        fx_g = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy_g = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx_g, fy_g, 1.6, 1.0, "#FFF8EC" if i % 2 else "#645038", a=0.20)


def build_cairo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "eg/cairo",
        "Cairo",
        "Great Pyramids of Giza · Great Sphinx · Nile Feluccas · Date Palms",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_pyramids(c)
    _draw_feluccas_and_corniche(c)
    return c.to_scene_dict()
