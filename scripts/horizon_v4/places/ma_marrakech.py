"""#159 Morocco · Marrakech — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Koutoubia Minaret, High Atlas & Rose Ramparts (shard-04):
  - Molten Moroccan terracotta-rose & indigo sunset sky with glowing sun haze,
    soaring storks/swifts, layered cumulus, crescent moon & 44 stars
  - Far horizon: Sweeping snow-dusted HIGH ATLAS MOUNTAINS gleaming pink-gold
    in alpenglow behind Marrakech's iconic lush Palmeraie date-palm grove!
  - Hero landmark: Soaring salmon-pink sandstone KOUTOUBIA MOSQUE square minaret
    with turquoise glazed ceramic tile band, arched horseshoe windows, merlon
    battlements & iconic triple burnished-gold jamour orbs!
  - Foreground: Iconic stepped ochre-rose Marrakech city ramparts, arched Bab
    Agnaou-style horseshoe gate, glowing brass Moroccan lanterns, green-striped
    horse-drawn calèche carriage, orange-tree planters & worn terracotta flagstones!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _palm_tree(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(layer, f"M{x - 3.4},{base_y}Q{x + lean * 0.4 - 2.2},{base_y - h * 0.55},{tx - 1.8},{ty}L{tx + 1.8},{ty}Q{x + lean * 0.4 + 2.2},{base_y - h * 0.55},{x + 3.4},{base_y}Z", "#6A4B38")
    for fi in range(6):
        c.rect(layer, x + lean * (fi / 6.0) - 2.4, base_y - (fi + 1) * (h / 7.0), 4.8, 1.3, "#483222", a=0.52)
    for dx, dy, cx_off, cy_off, col in [
        (-28, 10, -16, -12, "#2D5A3E"), (-22, -12, -12, -20, "#447850"),
        (-4, -22, -2, -26, "#5C8E58"), (18, -16, 12, -22, "#447850"),
        (28, 8, 16, -12, "#2B563C"), (16, 18, 12, -2, "#1E422E"),
        (-16, 18, -10, -2, "#1E422E"),
    ]:
        c.path(layer, f"M{tx},{ty}Q{tx + cx_off},{ty + cy_off},{tx + dx},{ty + dy}Q{tx + cx_off * 0.6},{ty + cy_off * 0.3},{tx},{ty + 2.0}Z", col)


def _draw_sky_atlas_and_koutoubia(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E224A", "#F6945C", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#BA505C", "#FFE4AA", 0.0, 0.48))
    c.ellipse("sky_haze", 480, 132, 300, 118, grad=rad_grad(480, 132, 300, "#FFF4CE", "#E06844", 0.56, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE2BA", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B4C0", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#6A466E", "#CE7274", "#FFE2A8", a=0.40, seed=53)
    c.cumulus_bank(678, 38, 166, 14, "#5A3C66", "#C0666C", "#FCD4A0", a=0.40, seed=79)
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
    for i in range(44):
        sx = 18 + ((i * 233 + (i % 7) * 39 + 15) % 924)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        r = 1.35 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant snow-dusted HIGH ATLAS MOUNTAINS gleaming pink-gold in alpenglow!
    c.path("far_horizon", "M0,180L92,134L174,148L268,118L348,142L432,126L524,144L616,112L708,138L796,122L888,146L960,132L960,210L0,210Z", grad=lin_grad(0, 112, 0, 200, "#9E6E7C", "#6E4A5C"))
    # Crisp rose-ivory snow caps along High Atlas summits!
    for px_s, py_s, lw, rw in [(92, 134, 24, 28), (268, 118, 30, 32), (432, 126, 26, 26), (616, 112, 34, 34), (796, 122, 28, 30)]:
        c.poly("far_horizon", [(px_s - lw, py_s + 20), (px_s, py_s), (px_s + rw * 0.25, py_s + 16), (px_s - lw * 0.25, py_s + 15)], "#FFE8D8", a=0.78)
        c.poly("far_horizon", [(px_s, py_s), (px_s + rw, py_s + 20), (px_s + rw * 0.25, py_s + 16)], "#C8A0AC", a=0.68)

    # Iconic lush Marrakech Palmeraie grove tucked beneath the Atlas foothills
    for px_g in range(18, 954, 24):
        if 442 < px_g < 518:
            continue
        c.ellipse("far_horizon", px_g, 174 + (px_g % 5), 14.0, 7.5, "#3E583E" if px_g % 2 else "#2E4632", a=0.80)
        if px_g % 48 == 18:
            c.rect("far_horizon", px_g - 0.8, 158, 1.6, 16, "#5C3E2A")
            c.ellipse("far_horizon", px_g, 157, 6.2, 3.0, "#385E3E")

    # HERO LANDMARK: Towering salmon-rose sandstone KOUTOUBIA MINARET (cx=480!)
    kx = 480.0
    c.rect("mid_landmark", kx - 22, 46, 44, 152, grad=lin_grad(kx - 22, 46, kx + 22, 46, "#DA846A", "#9E5244"))
    # Weathered red-sandstone ashlar courses across minaret tower
    for bi in range(68):
        c.rect("mid_landmark", kx - 19 + ((bi * 17) % 34), 52 + ((bi * 11) % 136), 6.2, 1.8, "#F8CCA8" if bi % 2 else "#72362E", a=0.34)
    # Iconic turquoise-emerald glazed ceramic tile band wrapping upper Koutoubia!
    c.rect("mid_landmark", kx - 22, 54, 44, 6.8, "#1F6E76")
    for ti in range(7):
        c.rect("mid_landmark", kx - 20 + ti * 6.0, 55.6, 3.6, 3.6, "#58B8B8" if ti % 2 else "#F2CE74", a=0.78)
    # Horseshoe blind arches & lit minaret gallery windows
    for wy_k in (78, 108, 138):
        for dx_w in (-10, 10):
            c.rect("mid_landmark", kx + dx_w - 4.0, wy_k, 8.0, 14.0, "#38221E", rx=3.6)
            c.rect("lit_night", kx + dx_w - 2.8, wy_k + 1.2, 5.6, 11.6, "#FFE29C", a=0.80, rx=2.6)
    # Stepped Moroccan saw-tooth merlon battlements crowning main shaft
    for mx_k in range(int(kx - 22), int(kx + 22), 9):
        c.path("mid_landmark", f"M{mx_k},46L{mx_k},40L{mx_k + 4},36L{mx_k + 8},40L{mx_k + 8},46Z", "#DF8D72")
    # Upper lantern turret, scalloped cupola & iconic TRIPLE GOLDEN ORBS (jamour!)
    c.rect("mid_landmark", kx - 10, 26, 20, 18, grad=lin_grad(kx - 10, 26, kx + 10, 26, "#E29478", "#A45848"))
    c.rect("mid_landmark", kx - 2.6, 30, 5.2, 8.0, "#2E201C", rx=2.0)
    c.rect("lit_night", kx - 1.8, 31, 3.6, 6.0, "#FFE29C", a=0.84)
    c.path("mid_landmark", f"M{kx - 9.5},26Q{kx},{14},{kx + 9.5},26Z", "#D47C62")
    c.rect("mid_landmark", kx - 0.8, 6, 1.6, 10, "#E8B63E")
    for oy, orad in [(13.5, 3.4), (9.2, 2.4), (5.8, 1.6)]:
        c.ellipse("mid_landmark", kx, oy, orad, orad, "#F6CC52")
        c.ellipse("lit_night", kx, oy, orad * 0.85, orad * 0.85, "#FFE88E", a=0.80)


def _draw_ramparts_riad_and_caleche(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Continuous rose-terracotta Marrakech city rampart wall (Ochre City!)
    c.rect("mid_landmark", 164, 178, 632, gy - 178, grad=lin_grad(164, 178, 164, gy, "#D68266", "#9E5644"))
    for bi in range(118):
        c.rect("mid_landmark", 170 + ((bi * 37) % 616), 184 + ((bi * 11) % 42), 11.4, 3.2, "#F6CAA8" if bi % 2 else "#72362C", a=0.34)
    # Stepped Moroccan rampart merlons
    for mx_r in range(168, 792, 16):
        c.path("mid_landmark", f"M{mx_r},178L{mx_r},170L{mx_r + 5},165L{mx_r + 10},170L{mx_r + 10},178Z", "#DC896C")
        c.rect("mid_landmark", mx_r + 3.8, 171, 2.2, 4.0, "#5E2B24", a=0.45)
    # Grand Bab Agnaou horseshoe arch portal centered beneath Koutoubia
    gx_p = 480.0
    c.path("mid_landmark", f"M{gx_p - 26},{gy}L{gx_p - 26},196Q{gx_p},176,{gx_p + 26},196L{gx_p + 26},{gy}Z", "#2E1C18")
    c.rect("lit_night", gx_p - 20, 198, 40, gy - 198, "#FFD47A", a=0.70)
    # Decorative turquoise-emerald tile frame outlining Bab gate spandrels
    c.rect("mid_landmark", gx_p - 31, 184, 62, 3.2, "#1F6E76")
    c.rect("mid_landmark", gx_p - 31, 184, 3.2, gy - 184, "#1F6E76")
    c.rect("mid_landmark", gx_p + 27.8, 184, 3.2, gy - 184, "#1F6E76")

    # Flanking salmon-rose Marrakech riads with wrought-iron grilles & emerald tile canopies
    for bx, bw, btop, hi, lo, awc, seed in [
        (6, 158, 86, "#DC866A", "#A25846", "#1D5E52", 1),
        (796, 158, 88, "#E09A70", "#A66A4A", "#1E4C78", 2),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, hi, lo))
        for fi in range(56):
            c.rect("mid_architecture", bx + 6 + ((fi * 29 + seed * 11) % max(8, int(bw - 14))), btop + 8 + ((fi * 17) % 120), 6.2, 2.0, "#F8CCA8" if fi % 2 else "#6A362C", a=0.30)
        for mx_b in range(int(bx + 4), int(bx + bw - 8), 14):
            c.path("mid_architecture", f"M{mx_b},{btop}L{mx_b},{btop - 6}L{mx_b + 4.5},{btop - 10}L{mx_b + 9},{btop - 6}L{mx_b + 9},{btop}Z", "#E29274")
        for row_y in (btop + 18, btop + 56):
            for ci, wx in enumerate((bx + 26, bx + 98)):
                c.rect("mid_architecture", wx - 1.8, row_y - 1.8, 29.6, 29.6, "#FAF2E4", rx=6.0)
                c.rect("mid_architecture", wx, row_y, 26, 26, "#2A2422", rx=4.8)
                c.rect("lit_night", wx + 1.4, row_y + 1.4, 23.2, 23.2, "#FFE29C", a=0.80, rx=3.6)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 12.4, row_y, 1.2, 26, "#242A2E")
                    c.rect(ln, wx, row_y + 12.4, 26, 1.2, "#242A2E")
        c.scalloped_awning("mid_architecture", bx + 4, gy - 60, bw - 8, 13, 7, awc, "#FAF4EA", "#1E1416")
        c.rect("mid_architecture", bx + 8, gy - 47, bw - 16, 47, "#2A1E1A")
        c.rect("lit_night", bx + 14, gy - 40, bw - 28, 30, "#FFD47E", a=0.84)
        for li, lcol in enumerate(["#E8A638", "#38A89A", "#E65242"]):
            lx_l = bx + 28 + li * 50
            c.rect("mid_architecture", lx_l - 0.5, gy - 48, 1.0, 6, "#2A201C")
            c.poly("mid_architecture", [(lx_l, gy - 42), (lx_l + 3.8, gy - 36.5), (lx_l, gy - 31), (lx_l - 3.8, gy - 36.5)], lcol)
            c.ellipse("lit_night", lx_l, gy - 36.5, 2.4, 3.4, "#FFF4C4", a=0.86)
            c.glow_halo(lx_l, gy - 36.5, 10, "#FFE498", lcol, 0.28)

    # Tall Marrakech palms framing Koutoubia & iconic emerald-green horse-drawn calèche!
    _palm_tree(c, "near_street", 214, gy - 2, 118, -14)
    _palm_tree(c, "near_street", 746, gy - 2, 116, 14)

    # Iconic emerald-green Marrakech tourist calèche carriage parked beside palm!
    cx_c = 326.0
    c.rect("near_street", cx_c - 28, gy - 24, 56, 14, "#1C5A46", rx=3.0)
    c.rect("near_street", cx_c - 28, gy - 24, 56, 2.8, "#E8BA46")
    # Sloped folding cream carriage hood with brass side ribs & driver seat box
    c.poly("near_street", [(cx_c - 26, gy - 24), (cx_c - 22, gy - 38), (cx_c - 4, gy - 36), (cx_c - 4, gy - 24)], "#FAF4E8")
    c.poly("near_street", [(cx_c - 26, gy - 24), (cx_c - 15, gy - 37), (cx_c - 13.8, gy - 37), (cx_c - 24.8, gy - 24)], "#C6A254")
    c.rect("near_street", cx_c + 12, gy - 31, 14, 7.5, "#174A3A", rx=1.4)
    c.rect("near_street", cx_c + 26, gy - 17, 10, 2.0, "#4E3422")
    for wx_c, wr_c in [(cx_c - 18, 9.5), (cx_c + 20, 7.6)]:
        c.ellipse("near_street", wx_c, gy - wr_c, wr_c, wr_c, "#36241B")
        c.ellipse("near_street", wx_c, gy - wr_c, wr_c - 2.2, wr_c - 2.2, "#D69668")
        c.ellipse("near_street", wx_c, gy - wr_c, 2.2, 2.2, "#E8BA46")
        c.rect("near_street", wx_c - 0.8, gy - wr_c * 2 + 2.2, 1.6, wr_c * 2 - 4.4, "#4E3422")
        c.rect("near_street", wx_c - wr_c + 2.2, gy - wr_c - 0.8, wr_c * 2 - 4.4, 1.6, "#4E3422")
    c.ellipse("near_street", cx_c + 34, gy - 17, 2.2, 2.2, "#FFF2C0")
    c.glow_halo(cx_c + 34, gy - 17, 10, "#FFE498", "#E88C34", 0.36)

    # Terracotta orange-tree planters & ornate Moroccan brass lanterns along ramparts
    for ptx in (184, 418, 542, 776):
        c.ellipse("near_street", ptx, gy - 10, 6.8, 9.0, "#BE603E")
        c.rect("near_street", ptx - 5.0, gy - 20, 10.0, 2.6, "#D2724A")
        c.ellipse("near_street", ptx, gy - 24, 6.8, 5.4, "#3A6440")
        for ox, oy in [(-3, -25), (2.5, -26), (0, -21.5)]:
            c.ellipse("near_street", ptx + ox, gy + oy, 1.8, 1.8, "#F2862E")
    for lx_a in (264, 696):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 68, "#262C32")
        c.poly("near_street", [(lx_a, gy - 79), (lx_a + 5.4, gy - 72), (lx_a, gy - 65), (lx_a - 5.4, gy - 72)], "#D8AA46")
        c.ellipse("lit_night", lx_a, gy - 72, 3.8, 4.8, "#FFF4C6")
        c.glow_halo(lx_a, gy - 72, 22, "#FFE6A2", "#E89242", 0.36)
        c.ellipse("lit_night", lx_a, gy + 10, 36, 14, grad=rad_grad(lx_a, gy + 10, 36, "#FFC26A", "#DE7632", 0.22, 0.0))

    # Warm rose-ochre Marrakech sandstone courtyard flagstones
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CE9A7E", "#8E5E4A"))
    stone_cols = ["#DCA88C", "#B88468", "#E6B69A", "#A8745A"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF2E2", a=0.22)
            x_cur += w
            idx += 1
    for i in range(580):
        hx = ((i * 2654435761) >> 14) & 0xFFFF
        hy = (((i + 71) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 3 + (hy % 82), 1.6, 1.0, "#FFF2E2" if i % 2 else "#5A3428", a=0.20)


def build_marrakech() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ma/marrakech",
        "Marrakech",
        "Koutoubia Minaret · High Atlas · Rose Ramparts · Calèche",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_atlas_and_koutoubia(c)
    _draw_ramparts_riad_and_caleche(c)
    return c.to_scene_dict()
