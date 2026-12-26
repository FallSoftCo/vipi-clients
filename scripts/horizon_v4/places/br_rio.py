"""#081 Rio de Janeiro, Brazil — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Sugarloaf, Corcovado & Selarón Steps (shard-02!):
  - Electric tropical coral-mango-violet dusk w/ sun shafts, Atlantic cloud
    bands, crescent moon, drifting frigatebirds & 32 Blue Hour stars
  - DUAL HERO LANDMARKS over Guanabara Bay (240 wave glints!):
      1) Sculpted granite PÃO DE AÇÚCAR (Sugarloaf) & Morro da Urca connected
         by aerial cable car (bondinho) gliding along a steel cable_quad wire!
      2) Mist-wreathed Tijuca rainforest peak of CORCOVADO crowned by the
         iconic outstretched silhouette of CRISTO REDENTOR!
  - Left Icons: Vibrant ESCADARIA SELARÓN glazed ceramic mosaic steps (crimson,
    ochre, cobalt, emerald tile risers!) + butter-ochre Santa Teresa villa!
  - Right Icons: Classic yellow BONDINHO DE SANTA TERESA tram (re-asserted on
    lit_night!) + turquoise-and-coral tropical BOTECO & SUCO juice bar!
  - Foreground: Swaying Brazilian coqueiro coconut palms & sinuous black-and-
    white Copacabana wave calçadão mosaic promenade!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _curved_trunk_poly(
    c: PlaceSceneCanvas,
    x0: float,
    y0: float,
    cx: float,
    cy: float,
    x1: float,
    y1: float,
    w_base: float,
    w_top: float,
    fill: str,
    x_shift: float = 0.0,
    steps: int = 14,
) -> None:
    left_pts: list[tuple[float, float]] = []
    right_pts: list[tuple[float, float]] = []
    for i in range(steps + 1):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * x0 + 2 * mt * t * cx + t * t * x1 + x_shift
        py = mt * mt * y0 + 2 * mt * t * cy + t * t * y1
        half = (w_base + (w_top - w_base) * t) * 0.5
        left_pts.append((px - half, py))
        right_pts.append((px + half, py))
    c.poly("near_street", left_pts + list(reversed(right_pts)), fill)


def _coconut_palm(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    cx_t, cy_t = x + lean * 0.30, gy - h * 0.54
    _curved_trunk_poly(c, x, gy + 2, cx_t, cy_t, tx, ty, 8.6, 5.2, "#6E523E")
    _curved_trunk_poly(c, x, gy + 2, cx_t, cy_t, tx, ty, 3.6, 2.2, "#9A7A5E", x_shift=-1.6)
    for ri in range(1, 11):
        t = ri / 11.0
        mt = 1.0 - t
        rx = mt * mt * x + 2 * mt * t * cx_t + t * t * tx
        ry = mt * mt * (gy + 2) + 2 * mt * t * cy_t + t * t * ty
        rw = (8.6 + (5.2 - 8.6) * t) * 0.92
        c.rect("near_street", rx - rw * 0.5, ry, rw, 1.3, "#4A3426", a=0.58)
    cols = ["#2F5C3F", "#3F764D", "#57925E", "#78B272"]
    for i in range(10):
        ang = math.radians(-172 + i * 35.0 + (seed % 5) * 4)
        flen = 29.0 + (i % 3) * 5.2
        fx = tx + math.cos(ang) * flen
        fy = ty + math.sin(ang) * flen + abs(math.cos(ang)) * 10.0
        col = cols[(i + seed) % len(cols)]
        c.path("near_street", f"M{_r(tx)},{_r(ty)}Q{_r((tx + fx) * 0.5)},{_r(min(ty, fy) - 6.8)},{_r(fx)},{_r(fy)}Q{_r((tx + fx) * 0.5)},{_r(min(ty, fy) + 3.5)},{_r(tx)},{_r(ty)}Z", col)
    c.ellipse("near_street", tx - 2.6, ty + 2.8, 2.6, 2.6, "#5A3C28")
    c.ellipse("near_street", tx + 2.6, ty + 3.0, 2.6, 2.6, "#5A3C28")


def _draw_sky_guanabara_and_peaks(c: PlaceSceneCanvas) -> None:
    wl, gy = 172.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#24346C", "#FFAE78", 0.0, 0.94))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 116, grad=lin_grad(0, 56, 0, wl, "#E26C62", "#FFE09E", 0.0, 0.36))
    c.ellipse("sky_haze", 456, 134, 186, 116, grad=rad_grad(456, 134, 186, "#FFF6D4", "#F28056", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(360, 48, -24, 0.08), (456, 92, 0, 0.11), (552, 48, 24, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 36, 0), (sx - sw * 0.5 + tilt - 36, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE6BA", "#FFE6BA", a0, 0.0),
        )
    c.cirrus_streak(192, 22, 194, 3.0, "#FFE6CC", 0.30)
    c.cirrus_streak(732, 20, 198, 3.2, "#F6C4D4", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#686296", "#D28294", "#FFE0B8", a=0.38, seed=13)
    c.cumulus_bank(742, 40, 158, 14, "#605A8E", "#C47E92", "#FAD4B0", a=0.34, seed=41)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(384, 52, 0.70), (410, 44, 0.54), (506, 48, 0.64)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 213 + (i % 5) * 47 + 19) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Distant Guanabara Bay rainforest mountain silhouette + CORCOVADO & CRISTO REDENTOR!
    c.path("far_horizon", f"M260,{wl}Q340,140,420,152Q480,158,522,{wl}Z", "#4D6960", a=0.86)
    cx_cr = 562.0
    c.path("far_horizon", f"M484,{wl}Q524,132,548,96Q562,78,576,96Q604,134,668,{wl}Z", "#456358", a=0.96)
    c.path("far_horizon", f"M562,78Q576,96,604,134Q634,154,668,{wl}L562,{wl}Z", "#314B42", a=0.92)
    # Subtle iconic outstretched CRISTO REDENTOR silhouette crowning Corcovado peak!
    c.rect("mid_landmark", cx_cr - 4.2, 74, 8.4, 5.2, "#E8E2D8")
    c.rect("mid_landmark", cx_cr - 1.5, 58, 3.0, 16.5, "#F6F0E6")
    c.rect("mid_landmark", cx_cr - 9.2, 62.2, 18.4, 2.2, "#F6F0E6")
    c.ellipse("mid_landmark", cx_cr, 57.0, 1.5, 1.7, "#FAF6EE")
    c.glow_halo(cx_cr, 62, 16, "#FFEAB2", "#F2A868", 0.30)

    # HERO LANDMARK (cx=368): Granite PÃO DE AÇÚCAR (Sugarloaf) & Morro da Urca + cable car!
    c.path("mid_landmark", f"M262,{wl}Q286,120,312,116Q336,120,352,{wl}Z", "#556E62")
    c.path("mid_landmark", f"M328,{wl}Q342,96,368,68Q396,62,412,92Q428,128,448,{wl}Z", grad=lin_grad(330, 66, 444, wl, "#867A74", "#4D4D54"))
    # Sunlit left granite monolith ridge + tropical shoulder vegetation
    c.path("mid_landmark", f"M328,{wl}Q342,96,368,68Q376,66,380,104L370,{wl}Z", "#A99686", a=0.68)
    for vx, vy, vr in [(290, 148, 12), (312, 134, 14), (350, 152, 11), (424, 150, 11), (534, 136, 12), (590, 138, 14)]:
        c.ellipse("mid_landmark", vx, vy, vr, vr * 0.72, "#396146", a=0.88)
    # Dense Tijuca Atlantic rainforest canopy tufts + twinkling Santa Teresa hillside lights!
    for i in range(96):
        fx = 270 + ((i * 47 + (i // 7) * 19) % 382)
        fy = 148 + ((i * 13) % 24)
        c.ellipse("far_horizon", fx, fy, 8.5 + (i % 3) * 3.0, 4.8 + (i % 2) * 2.0, "#2F5842" if i % 3 else "#427050" if i % 2 else "#264736", a=0.88)
    for fi in range(38):
        c.rect("mid_landmark", 336 + ((fi * 19) % 72), 88 + ((fi * 13) % 76), 3.6, 1.4, "#B8A696" if fi % 2 else "#383B44", a=0.34)
    for hi in range(18):
        hx = 498 + ((hi * 23) % 136)
        hy = 152 + ((hi * 7) % 18)
        c.rect("far_horizon", hx, hy, 5.2, 4.0, ["#F2E2CE", "#E8B098", "#D8C688"][hi % 3], a=0.85)
        c.rect("lit_night", hx + 1.2, hy + 1.0, 2.4, 1.8, "#FFE6A2", a=0.82)
    # Iconic aerial bondinho cable line between Morro da Urca & Sugarloaf + glowing cabin!
    c.cable_quad("mid_landmark", 312, 116, 344, 102, 376, 76, 1.0, "#2F3438", steps=14)
    c.rect("mid_landmark", 342, 99, 8.2, 5.4, "#E8BA46", rx=1.2)
    c.rect("lit_night", 343, 100, 6.2, 3.2, "#FFF4C4", a=0.92)
    c.cirrus_streak(482, 126, 224, 5.4, "#F6EFEA", 0.24)

    # Shimmering Guanabara Bay (240 wave glints + sailboat!)
    c.rect("mid_water", 260, wl, 430, gy - wl, grad=lin_grad(260, wl, 260, gy, "#1E6284", "#10344A"))
    for i in range(14):
        c.wave_glint("mid_water", 456 + ((i * 7) % 15) - 7, wl + 5 + i * 3.6, 124 - i * 5.2, 1.8, "#FFE2AE", 0.50 - i * 0.028)
    for i in range(310):
        c.wave_glint("mid_water", 268 + ((i * 79) % 412), wl + 4 + ((i * 17) % 52), 7 + (i % 4) * 5, 1.0, "#9ED8EC", 0.24 + (i % 3) * 0.06)
    c.poly("mid_water", [(428, wl + 22), (442, wl + 22), (439, wl + 25), (431, wl + 25)], "#F6F0E4")
    c.poly("mid_water", [(435, wl + 7), (435, wl + 21.5), (443, wl + 21.5)], "#FAF6EE")


def _draw_selaron_and_santa_teresa(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Vibrant ESCADARIA SELARÓN Ceramic Mosaic Steps (x=8..134!)
    sx, sw, stop = 8.0, 126.0, 108.0
    c.rect("mid_architecture", sx, stop, sw, gy - stop, "#A84238")
    tile_cols = ["#D83A36", "#E8B03C", "#2D6EA0", "#3D8E62", "#F4EFE0", "#E86C42", "#6A4C94"]
    steps = 10
    sh = (gy - stop - 16) / steps
    for si in range(steps):
        sy = gy - (si + 1) * sh
        inset = si * 4.5
        tw = sw - inset
        c.rect("mid_architecture", sx + inset * 0.5, sy, tw, sh - 1.2, "#EFEAE0")
        for ti in range(int(tw // 10)):
            c.rect("mid_architecture", sx + inset * 0.5 + ti * 10 + 1, sy + 1.0, 8.6, sh - 3.0, tile_cols[(si * 3 + ti) % len(tile_cols)])
    # Lush red-tiled side balustrades w/ tropical greenery tufts!
    c.rect("mid_architecture", sx, stop + 10, 10, gy - stop - 10, "#9E322C")
    c.rect("mid_architecture", sx + sw - 10, stop + 10, 10, gy - stop - 10, "#9E322C")
    for ly in (stop + 14, stop + 42, stop + 72):
        c.ellipse("mid_architecture", sx + 12, ly, 8.0, 5.0, "#3D704C")
        c.ellipse("mid_architecture", sx + sw - 12, ly + 8, 8.0, 5.0, "#4E8658")

    # 2. Butter-Ochre SANTA TERESA Hillside Villa (x=140..264)
    vx, vw, vtop = 140.0, 124.0, 110.0
    c.rect("mid_architecture", vx, vtop, vw, gy - vtop, grad=lin_grad(vx, vtop, vx + vw, vtop, "#E8C66E", "#C29E48"))
    for fi in range(44):
        c.rect("mid_architecture", vx + 4 + ((fi * 23) % 114), vtop + 6 + ((fi * 17) % 114), 3.6, 1.3, "#F8E29E" if fi % 2 else "#8E6C24", a=0.26)
    c.poly("mid_architecture", [(vx - 4, vtop), (vx + 12, vtop - 16), (vx + vw - 12, vtop - 16), (vx + vw + 4, vtop)], "#B8543C")
    for wx in (vx + 16, vx + 68):
        c.rect("mid_architecture", wx - 5, vtop + 14, 4.5, 30, "#2F6B6E")
        c.rect("mid_architecture", wx + 36.5, vtop + 14, 4.5, 30, "#2F6B6E")
        c.rect("mid_architecture", wx, vtop + 14, 36, 30, "#F6F0E4", rx=8.0)
        c.rect("lit_night", wx + 2.2, vtop + 16.5, 31.6, 25, "#FFE29C", rx=6.5, a=0.82)
        c.rect("lit_night", wx + 17.5, vtop + 16, 1.0, 26, "#362820", a=0.88)
    c.rect("mid_architecture", vx + 10, gy - 54, vw - 20, 54, "#241E1C")
    c.rect("mid_architecture", vx + 12, gy - 52, vw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", vx + 12, gy - 52, vw - 24, 38, "#FFD888", a=0.82)
    for lp_x in (vx + 42, vx + 82):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", vx + 12, gy - 14, vw - 24, 14, "#2F6B6E")
    c.rect("lit_night", vx + 12, gy - 14, vw - 24, 14, "#214E50", a=0.92)
    c.scalloped_awning("mid_architecture", vx + 4, gy - 68, vw - 8, 15, 8, "#C84B3E", "#F8F0E0", "#241414")


def _draw_bondinho_boteco_and_calcadao(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid iconic BLACK-AND-WHITE wavy Copacabana CALÇADÃO mosaic promenade!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#EFECE4", "#C8C2B8"))
    for band in range(3):
        by_w = gy + 12 + band * 24
        for wx_s in range(0, int(PLACE_VB_W) + 40, 80):
            c.path("ground_surface", f"M{wx_s},{by_w}Q{wx_s + 20},{by_w - 8},{wx_s + 40},{by_w}Q{wx_s + 60},{by_w + 8},{wx_s + 80},{by_w}L{wx_s + 80},{by_w + 9}Q{wx_s + 60},{by_w + 17},{wx_s + 40},{by_w + 9}Q{wx_s + 20},{by_w + 1},{wx_s},{by_w + 9}Z", "#26282E", a=0.72)
    for i in range(790):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.6, 1.0, "#FAF6EE" if i % 2 else "#383B42", a=0.22)

    # Right Edge: Turquoise & Coral TROPICAL BOTECO & SUCO Juice Bar (x=810..954)
    bx, bw, btop = 810.0, 144.0, 108.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#389496", "#256A6E"))
    for fi in range(50):
        c.rect("mid_architecture", bx + 4 + ((fi * 23) % 134), btop + 6 + ((fi * 17) % 114), 3.6, 1.3, "#6AC0C2" if fi % 2 else "#1A4A4E", a=0.26)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#F29C54", "#FFF0D6", "#1C4E52")
    for wx in (bx + 18, bx + 84):
        c.rect("mid_architecture", wx, btop + 14, 38, 30, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, btop + 16.5, 33.6, 25, "#242A2E")
        c.rect("lit_night", wx + 2.8, btop + 17.2, 32.4, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 18.5, btop + 16.5, 1.0, 25, "#362820", a=0.88)
    c.rect("mid_architecture", bx + 10, gy - 54, bw - 20, 54, "#241E1C")
    c.rect("mid_architecture", bx + 12, gy - 52, bw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", bx + 12, gy - 52, bw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for fi, fcol in enumerate(["#E89238", "#E8B638", "#5D9248", "#D84E4E"]):
            c.ellipse(layer_name, bx + 26 + fi * 16, gy - 21, 5.2, 4.0, fcol, a=0.92)
        c.rect(layer_name, bx + 98, gy - 50, 24, 36, "#256A6E")
        c.rect(layer_name, bx + 101, gy - 46, 18, 22, "#FFE6A4", a=0.84)
    for lp_x in (bx + 44, bx + 98):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", bx + 12, gy - 14, bw - 24, 14, "#D86A4C")
    c.rect("lit_night", bx + 12, gy - 14, bw - 24, 14, "#A64B34", a=0.92)
    c.scalloped_awning("mid_architecture", bx + 4, gy - 68, bw - 8, 15, 9, "#E8B238", "#FAF4E4", "#282014")

    # Classic Yellow BONDINHO DE SANTA TERESA open-air tram (x=686..804, re-asserted on lit_night!)
    tx, ty = 686.0, gy - 42.0
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, tx + 8, gy - 6, 102, 6.2, "#282A30")
        for wx_w in (tx + 22, tx + 44, tx + 74, tx + 96):
            c.ellipse(layer_name, wx_w, gy - 1.5, 4.4, 4.4, "#3C424C")
        c.rect(layer_name, tx, ty + 20, 118, 14, "#E8B638", rx=2.2)
        c.rect(layer_name, tx + 2, ty + 23, 114, 2.2, "#FAF4E4")
        for px_g in (tx + 6, tx + 34, tx + 62, tx + 90, tx + 112):
            c.rect(layer_name, px_g, ty + 2, 2.2, 20, "#6E4A24")
        c.rect(layer_name, tx - 3, ty, 124, 4.8, "#E8B638", rx=2.0)
        c.rect(layer_name, tx + 14, ty - 4.2, 90, 4.5, "#C8962C", rx=1.8)
        c.ellipse(layer_name, tx - 1.5, ty + 26, 3.2, 3.2, "#FFF4C4")
    c.poly("lit_night", [(tx - 2, ty + 24), (tx - 54, gy + 12), (tx - 54, gy - 5), (tx - 2, ty + 28)], grad=lin_grad(tx - 2, ty + 26, tx - 54, gy + 4, "#FFEAA0", "#FFEAA0", 0.30, 0.0))

    # Tall swaying Brazilian COQUEIRO coconut palms framing Guanabara Bay & peaks!
    _coconut_palm(c, 276, gy, 142, 14, 5)
    _coconut_palm(c, 668, gy, 138, -12, 11)
    for lx in (266, 678):
        c.rect("near_street", lx - 1.8, 160, 3.6, gy - 158, "#243638")
        c.rect("near_street", lx - 5.2, 158, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 153, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 153, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 153, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 158), (lx + 7, 158), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_rio() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "br/rio",
        "Rio de Janeiro",
        "Sugarloaf · Corcovado · Selarón Steps · Bondinho Tram",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_guanabara_and_peaks(c)
    _draw_selaron_and_santa_teresa(c)
    _draw_bondinho_boteco_and_calcadao(c)
    return c.to_scene_dict()
