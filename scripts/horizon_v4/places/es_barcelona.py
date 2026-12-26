"""#099 Barcelona, Spain — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Sagrada Família, Trencadís & Panot (shard-03):
  - Warm Mediterranean apricot-coral-to-indigo dusk sky with cirrus streaks,
    pastel cumulus, crescent moon & 32 stars
  - Hero landmark: Iconic SAGRADA FAMÍLIA rising majestically at center with
    stepped parabolic sandstone bell towers, perforated louver slots,
    jewel-toned trencadís mosaic pinnacles, Tower of the Virgin Mary star,
    central Jesus Christ spire & slender silhouetted construction cranes!
  - Distant shimmering Mediterranean horizon & Montjuïc ridge slice
  - Flanking Modernisme Barcelona facades: undulating sandstone balconies,
    stained-glass transom glows, terracotta shutters, scalloped awnings,
    Gaudí trencadís tiled café bench, warm bakery & vermutería interiors!
  - Foreground: Iconic Barcelona panot limestone sidewalk tiles with inset
    floral rosettes, curved-trunk Mediterranean date palms, vintage
    Modernista twin-globe streetlamps & warm Blue-Hour ground pools!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _curved_trunk_poly(
    x0: float, y0: float, x1: float, y1: float, cx: float, cy: float, w0: float, w1: float, steps: int = 8
) -> list[tuple[float, float]]:
    left: list[tuple[float, float]] = []
    right: list[tuple[float, float]] = []
    for i in range(steps + 1):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * x0 + 2 * mt * t * cx + t * t * x1
        py = mt * mt * y0 + 2 * mt * t * cy + t * t * y1
        dx = 2 * mt * (cx - x0) + 2 * t * (x1 - cx)
        dy = 2 * mt * (cy - y0) + 2 * t * (y1 - cy)
        ln = math.hypot(dx, dy) or 1.0
        nx, ny = -dy / ln, dx / ln
        hw = (w0 * mt + w1 * t) * 0.5
        left.append((px + nx * hw, py + ny * hw))
        right.append((px - nx * hw, py - ny * hw))
    return left + list(reversed(right))


def _draw_date_palm(c: PlaceSceneCanvas, bx: float, by: float, top_x: float, top_y: float, seed: int) -> None:
    cx = (bx + top_x) * 0.5 + (14 if seed % 2 else -12)
    cy = (by + top_y) * 0.5
    c.poly("near_street", _curved_trunk_poly(bx, by, top_x, top_y, cx, cy, 8.0, 3.6), "#7E563B")
    for k in range(1, 7):
        t = k / 7.5
        mt = 1.0 - t
        px = mt * mt * bx + 2 * mt * t * cx + t * t * top_x
        py = mt * mt * by + 2 * mt * t * cy + t * t * top_y
        c.ellipse("near_street", px, py, 3.2 - t * 1.1, 1.3, "#5E3C28", a=0.58)
    for ang_deg, flen, col in [
        (-168, 34, "#2F6644"),
        (-142, 38, "#3E7A4E"),
        (-112, 32, "#569658"),
        (-78, 30, "#468650"),
        (-46, 36, "#3E7A4E"),
        (-18, 34, "#2C6040"),
        (14, 28, "#28543A"),
        (164, 26, "#28543A"),
    ]:
        ang = math.radians(ang_deg)
        mx_f = top_x + math.cos(ang) * flen * 0.55
        my_f = top_y + math.sin(ang) * flen * 0.45 - 6
        ex_f = top_x + math.cos(ang) * flen
        ey_f = top_y + math.sin(ang) * flen * 0.65 + 10
        c.path(
            "near_street",
            f"M{_r(top_x)},{_r(top_y)}Q{_r(mx_f)},{_r(my_f)},{_r(ex_f)},{_r(ey_f)}"
            f"Q{_r(mx_f)},{_r(my_f + 7)},{_r(top_x)},{_r(top_y + 2)}Z",
            col,
        )
    c.ellipse("near_street", top_x, top_y + 3, 4.0, 2.8, "#6A4224")


def _draw_sky_and_sagrada(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E2D62", "#FFB076", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 140, grad=lin_grad(0, 52, 0, 196, "#DF766A", "#FFE6AA", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 250, 114, grad=rad_grad(480, 128, 250, "#FFF7DC", "#EC865C", 0.52, 0.0))
    c.cirrus_streak(214, 20, 188, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(736, 22, 192, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(312, 42, 146, 13, "#6A6098", "#D48496", "#FFE2B8", a=0.36, seed=13)
    c.cumulus_bank(684, 38, 158, 14, "#5E5890", "#C68296", "#FAD6B2", a=0.34, seed=37)
    mx, my = 868.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 227 + (i % 5) * 39 + 11) % 920)
        sy = 7 + ((i * 37 + (i // 3) * 21 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Distant Montjuïc ridge, castle silhouette, Torre Glòries & Mediterranean Barcelona skyline!
    c.path("far_horizon", f"M0,188Q140,144,296,174Q480,142,664,174Q820,146,960,182L960,{gy}L0,{gy}Z", "#6E5A7E", a=0.78)
    c.rect("far_horizon", 282, 162, 28, 16, "#5A4A6E")
    c.rect("far_horizon", 290, 155, 12, 8, "#6A5A7E")
    # Torre Glòries iconic Mediterranean bullet spire (x=668)
    c.path("far_horizon", "M658,184L658,136Q668,108,678,136L678,184Z", grad=lin_grad(658, 114, 678, 184, "#8E5E7C", "#485E82"))
    for ty_g in range(132, 178, 6):
        c.rect("far_horizon", 660, ty_g, 16, 1.4, "#F29C84" if ty_g % 12 else "#72C4DE", a=0.45)
        c.rect("lit_night", 661, ty_g, 14, 1.4, "#FF7A72" if ty_g % 12 else "#52B8E8", a=0.72)
    # Distant Eixample pastel terracotta rooftops & blocks flanking the basilica
    for bx_e, bw_e, bh_e, col_e in [
        (228, 36, 46, "#A67C74"),
        (266, 32, 52, "#B88C78"),
        (300, 38, 44, "#9A7478"),
        (340, 30, 50, "#A88472"),
        (592, 34, 48, "#B48676"),
        (628, 28, 44, "#96747A"),
        (682, 36, 52, "#A67E72"),
        (720, 32, 46, "#9E7878"),
    ]:
        c.rect("far_horizon", bx_e, gy - bh_e, bw_e, bh_e, col_e, a=0.78)
        for wy_e in range(int(gy - bh_e) + 8, int(gy) - 22, 10):
            for wx_e in range(bx_e + 5, bx_e + bw_e - 8, 9):
                c.rect("far_horizon", wx_e, wy_e, 4.5, 6.0, "#3A3648", a=0.65)
                if (wx_e + wy_e) % 3 == 0:
                    c.rect("lit_night", wx_e + 0.6, wy_e + 0.6, 3.3, 4.8, "#FFE29A", a=0.68)
    c.rect("mid_water", 220, 198, 520, 34, grad=lin_grad(220, 198, 220, 232, "#2E6282", "#1B3F58"))
    for gi in range(36):
        c.rect("mid_water", 240 + ((gi * 43) % 470), 202 + ((gi * 9) % 24), 14 + (gi % 3) * 6, 1.2, "#CFE8F4", a=0.34)
    # Soft leafy green park wall framing the Sagrada base plaza
    c.path("mid_water", f"M236,{gy}Q360,178,480,176Q600,178,724,{gy}Z", grad=lin_grad(236, 176, 236, gy, "#507F4C", "#2A4F35"))
    for i in range(96):
        c.ellipse("mid_water", 244 + ((i * 39 + (i // 5) * 13) % 472), 184 + ((i * 11) % 38), 9.5 + (i % 3) * 2.2, 5.5, "#38683E" if i % 2 else "#52864E", a=0.92)

    # HERO LANDMARK: SAGRADA FAMÍLIA (cx=480)
    cx = 480.0
    # Warm stone basilica base nave, buttress ribs & ashlar weathering flecks
    c.rect("mid_landmark", cx - 96, 134, 192, gy - 134, grad=lin_grad(cx - 96, 134, cx + 96, 134, "#D8B48A", "#9E7858"))
    for rib_x in (-86, -68, -40, -18, 18, 40, 68, 86):
        c.rect("mid_landmark", cx + rib_x - 2.4, 132, 4.8, gy - 132, "#E4C29A", a=0.45)
        c.rect("mid_landmark", cx + rib_x + 2.4, 134, 2.0, gy - 134, "#7A583E", a=0.35)
    for ay in range(140, int(gy) - 8, 9):
        c.rect("mid_landmark", cx - 94, ay, 188, 0.8, "#7D5B42", a=0.22)
    for si in range(92):
        sx_s = cx - 92 + ((si * 29 + (si // 7) * 11) % 180)
        sy_s = 136 + ((si * 13) % 86)
        c.rect("mid_landmark", sx_s, sy_s, 4.5, 2.0, "#F0CFA4" if si % 2 else "#7A583E", a=0.30)
    c.poly("mid_landmark", [(cx - 96, 134), (cx - 48, 118), (cx + 48, 118), (cx + 96, 134)], "#C8A078")
    # Parabolic stone Nativity gables crowned with sculpted finials over triple portals
    for px_p, pw_p, ph_p, gcol in [(-54, 24, 34, "#4A9E74"), (0, 32, 46, "#F2B642"), (54, 24, 34, "#3C6EA8")]:
        c.poly("mid_landmark", [(cx + px_p - pw_p * 0.72, gy - ph_p + 2), (cx + px_p, gy - ph_p - 28), (cx + px_p + pw_p * 0.72, gy - ph_p + 2)], "#E0BA8E")
        c.poly("mid_landmark", [(cx + px_p - 2.6, gy - ph_p - 26), (cx + px_p, gy - ph_p - 36), (cx + px_p + 2.6, gy - ph_p - 26)], gcol)
        c.path(
            "mid_landmark",
            f"M{_r(cx + px_p - pw_p * 0.5)},{_r(gy - 8)}L{_r(cx + px_p - pw_p * 0.5)},{_r(gy - ph_p)}"
            f"Q{_r(cx + px_p)},{_r(gy - ph_p - 16)},{_r(cx + px_p + pw_p * 0.5)},{_r(gy - ph_p)}"
            f"L{_r(cx + px_p + pw_p * 0.5)},{_r(gy - 8)}Z",
            "#4A3228",
        )
        c.path(
            "lit_night",
            f"M{_r(cx + px_p - pw_p * 0.36)},{_r(gy - 10)}L{_r(cx + px_p - pw_p * 0.36)},{_r(gy - ph_p + 4)}"
            f"Q{_r(cx + px_p)},{_r(gy - ph_p - 8)},{_r(cx + px_p + pw_p * 0.36)},{_r(gy - ph_p + 4)}"
            f"L{_r(cx + px_p + pw_p * 0.36)},{_r(gy - 10)}Z",
            "#FFD88A",
            a=0.72,
        )
    # 12-petal radial stained-glass rosette above central portal
    c.ellipse("mid_landmark", cx, 148, 12.2, 12.2, "#2A3648")
    for p_i in range(12):
        ang = math.radians(p_i * 30)
        pcol = ["#E86C52", "#F4CE5C", "#3894A4", "#4A9E74"][p_i % 4]
        c.ellipse("mid_landmark", cx + math.cos(ang) * 6.8, 148 + math.sin(ang) * 6.8, 2.5, 2.5, pcol, a=0.88)
        c.ellipse("lit_night", cx + math.cos(ang) * 6.8, 148 + math.sin(ang) * 6.8, 2.5, 2.5, pcol, a=0.95)
    c.ellipse("mid_landmark", cx, 148, 4.4, 4.4, "#F8DC70", a=0.92)
    c.ellipse("lit_night", cx, 148, 4.8, 4.8, "#FFF6C4", a=0.98)
    c.glow_halo(cx, 148, 24, "#FFCC7A", "#E87A48", 0.32)

    # 6 Tapered Parabolic Bell Towers with louver slots & trencadís mosaic finials!
    towers = [
        (cx - 72, 66, 22, "#E04E48"),
        (cx - 46, 48, 24, "#F2B642"),
        (cx - 22, 60, 20, "#3894A4"),
        (cx + 22, 60, 20, "#E8823C"),
        (cx + 46, 48, 24, "#4A9E74"),
        (cx + 72, 66, 22, "#3C6EA8"),
    ]
    for tx, ty_top, tw, fin_c in towers:
        c.path(
            "mid_landmark",
            f"M{_r(tx - tw * 0.56)},142Q{_r(tx - tw * 0.38)},{_r(ty_top + 28)},{_r(tx - tw * 0.22)},{_r(ty_top)}"
            f"L{_r(tx + tw * 0.22)},{_r(ty_top)}Q{_r(tx + tw * 0.38)},{_r(ty_top + 28)},{_r(tx + tw * 0.56)},142Z",
            grad=lin_grad(tx - tw * 0.5, ty_top, tx + tw * 0.5, ty_top, "#E8C496", "#A47B58"),
        )
        # Perforated Gothic-Modernista horizontal louver slots
        for ly in range(ty_top + 10, 134, 8):
            frac = (ly - ty_top) / max(1, 142 - ty_top)
            lw = 2.6 + frac * 3.0
            c.rect("mid_landmark", tx - lw - 0.8, ly, lw * 0.72, 4.4, "#5A3E2E", a=0.72)
            c.rect("mid_landmark", tx + 0.8, ly, lw * 0.72, 4.4, "#5A3E2E", a=0.72)
            if ly % 16 == (ty_top + 10) % 16:
                c.rect("lit_night", tx - lw * 0.65, ly + 0.6, lw * 0.55, 3.2, "#FFE498", a=0.70)
        # Colorful Gaudí trencadís mosaic pinnacle tip
        c.poly("mid_landmark", [(tx - tw * 0.26, ty_top + 1), (tx, ty_top - 14), (tx + tw * 0.26, ty_top + 1)], fin_c)
        c.ellipse("mid_landmark", tx, ty_top - 14.5, 2.8, 2.8, "#F8D86A")

    # Central soaring Tower of Jesus Christ & illuminated Morning Star of Mary!
    c.path("mid_landmark", f"M{_r(cx - 18)},136Q{_r(cx - 11)},64,{cx - 6},28L{cx + 6},28Q{_r(cx + 11)},64,{_r(cx + 18)},136Z", grad=lin_grad(cx - 18, 28, cx + 18, 28, "#F0CCA0", "#A67C5A"))
    for ly in range(38, 126, 8):
        c.rect("mid_landmark", cx - 2.6, ly, 5.2, 4.4, "#543A2C", a=0.74)
    c.poly("mid_landmark", [(cx - 7, 29), (cx, 12), (cx + 7, 29)], "#F4CA58")
    c.ellipse("mid_landmark", cx, 11, 3.8, 3.8, "#FFF2B2")
    c.ellipse("lit_night", cx, 11, 4.5, 4.5, "#FFF9D6", a=0.98)
    c.glow_halo(cx, 11, 18, "#FFE8A4", "#F4A456", 0.36)

    # Pair of slender lattice-truss Sagrada construction cranes silhouetted against dusk sky
    for cr_x, dir_s, cr_y in [(cx - 108, -1, 56), (cx + 106, 1, 44)]:
        c.rect("mid_landmark", cr_x - 2.6, cr_y, 1.1, gy - cr_y, "#4E5468", a=0.82)
        c.rect("mid_landmark", cr_x + 1.5, cr_y, 1.1, gy - cr_y, "#4E5468", a=0.82)
        for ry_c in range(cr_y + 4, int(gy) - 8, 9):
            c.rect("mid_landmark", cr_x - 2.2, ry_c, 4.4, 0.9, "#4E5468", a=0.74)
        c.poly("mid_landmark", [(cr_x, cr_y - 1.5), (cr_x + dir_s * 54, cr_y - 10), (cr_x + dir_s * 54, cr_y - 8.2), (cr_x, cr_y + 0.5)], "#4E5468", a=0.84)
        c.poly("mid_landmark", [(cr_x, cr_y + 2.2), (cr_x + dir_s * 54, cr_y - 6.8), (cr_x + dir_s * 54, cr_y - 5.4), (cr_x, cr_y + 3.6)], "#4E5468", a=0.80)
        c.poly("mid_landmark", [(cr_x, cr_y - 1.0), (cr_x - dir_s * 22, cr_y + 4), (cr_x - dir_s * 22, cr_y + 6.8), (cr_x, cr_y + 3.0)], "#4E5468", a=0.78)
        c.rect("mid_landmark", cr_x + dir_s * 34 - 0.5, cr_y - 4.0, 1.0, 26.0, "#3A4052", a=0.72)
        c.ellipse("lit_night", cr_x, cr_y - 1.5, 1.6, 1.6, "#FF5E54", a=0.92)


def _draw_modernisme_window(c: PlaceSceneCanvas, wx: float, wy: float, balcony: bool = True) -> None:
    c.path("mid_architecture", f"M{wx},{wy + 34}L{wx},{wy + 10}Q{wx + 17},{wy - 2},{wx + 34},{wy + 10}L{wx + 34},{wy + 34}Z", "#F6ECDC")
    c.path("mid_architecture", f"M{wx + 2.2},{wy + 33}L{wx + 2.2},{wy + 11}Q{wx + 17},{wy + 1},{wx + 31.8},{wy + 11}L{wx + 31.8},{wy + 33}Z", "#263848")
    c.rect("mid_architecture", wx + 16.4, wy + 5, 1.2, 28, "#4A6070", a=0.78)
    c.path("lit_night", f"M{wx + 2.8},{wy + 32}L{wx + 2.8},{wy + 12}Q{wx + 17},{wy + 3},{wx + 31.2},{wy + 12}L{wx + 31.2},{wy + 32}Z", "#FFE29C", a=0.80)
    c.rect("lit_night", wx + 16.4, wy + 5.5, 1.2, 26.5, "#382820", a=0.88)
    # Iconic terracotta Barcelona wooden shutters
    c.rect("mid_architecture", wx - 6, wy + 9, 5.5, 25, "#B6523E")
    c.rect("mid_architecture", wx + 34.5, wy + 9, 5.5, 25, "#B6523E")
    if balcony:
        c.path("mid_architecture", f"M{wx - 5},{wy + 25}Q{wx + 17},{wy + 21},{wx + 39},{wy + 25}L{wx + 39},{wy + 36}L{wx - 5},{wy + 36}Z", "#242C30", a=0.88)
        for bx_i in range(0, 38, 6):
            c.rect("mid_architecture", wx - 2 + bx_i, wy + 25, 1.8, 10.5, "#F6ECDC", a=0.22)


def _draw_flanking_modernisme(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left: Warm ochre-and-sandstone Modernisme Bakery & Trencadís Café (x=6..230)
    lx, lw, ltop = 6.0, 224.0, 82.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#F0CCA4", "#C89872"))
    for fi in range(62):
        c.rect("mid_architecture", lx + 6 + ((fi * 29) % 210), ltop + 10 + ((fi * 17) % 126), 4.0, 1.3, "#FDE8D4" if fi % 2 else "#9A6C4C", a=0.25)
    for px_p in (lx + 4, lx + 78, lx + 148, lx + lw - 12):
        c.rect("mid_architecture", px_p, ltop + 8, 7.0, gy - ltop - 72, "#F6ECE0", a=0.45)
    # Undulating Gaudí wave parapet crest accented with colorful trencadís tiles
    c.path(
        "mid_architecture",
        f"M{lx - 2},{ltop}Q{lx + 56},{ltop - 16},{lx + 112},{ltop - 4}Q{lx + 168},{ltop - 16},{lx + lw + 2},{ltop}L{lx + lw + 2},{ltop + 8}L{lx - 2},{ltop + 8}Z",
        "#F6ECE0",
    )
    for ti, tcol in enumerate(["#E05248", "#3894A4", "#F2BA42", "#4A9E74", "#E8823C", "#3C6EA8", "#E05248", "#F2BA42", "#3894A4"]):
        c.ellipse("mid_architecture", lx + 18 + ti * 23, ltop - 3 - (ti % 2) * 3.5, 4.4, 3.0, tcol)
    for wx in (lx + 24, lx + 94, lx + 164):
        _draw_modernisme_window(c, wx, ltop + 22, balcony=True)
    # Bakery / Forn storefront
    c.rect("mid_architecture", lx + 12, gy - 54, lw - 24, 54, "#241D1B")
    c.rect("mid_architecture", lx + 14, gy - 52, lw - 28, 38, "#624834")
    c.rect("lit_night", lx + 14, gy - 52, lw - 28, 38, "#FFD888", a=0.74)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#2E6A68" if ln == "mid_architecture" else "#1D4644")
        for mx_d in (lx + 64, lx + 114):
            c.rect(ln, mx_d, gy - 52, 2.2, 38, "#2E6A68")
        for pi, pcol in enumerate(["#E8A64E", "#D68240", "#F2CE74", "#C86832"]):
            c.ellipse(ln, lx + 30 + pi * 20, gy - 22, 6.2, 3.8, pcol)
        c.rect(ln, lx + 148, gy - 48, 28, 34, "#2E6A68")
        c.rect(ln, lx + 152, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (lx + 44, lx + 88, lx + 132):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 6, gy - 68, lw - 12, 14, 10, "#D4583E", "#FAF4E4", "#3E1B16")

    # Right: Terracotta-coral Modernisme Bookshop & Vermutería (x=730..954)
    rx, rw, rtop = 730.0, 224.0, 86.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#E8A68C", "#BE7E68"))
    for fi in range(62):
        c.rect("mid_architecture", rx + 6 + ((fi * 29) % 210), rtop + 10 + ((fi * 17) % 126), 4.0, 1.3, "#FCE2D4" if fi % 2 else "#8C5242", a=0.25)
    for px_p in (rx + 4, rx + 76, rx + 146, rx + rw - 12):
        c.rect("mid_architecture", px_p, rtop + 8, 7.0, gy - rtop - 72, "#F6ECE0", a=0.45)
    c.path(
        "mid_architecture",
        f"M{rx - 2},{rtop}Q{rx + 56},{rtop - 14},{rx + 112},{rtop - 4}Q{rx + 168},{rtop - 14},{rx + rw + 2},{rtop}L{rx + rw + 2},{rtop + 8}L{rx - 2},{rtop + 8}Z",
        "#F6ECE0",
    )
    for ti, tcol in enumerate(["#3894A4", "#F2BA42", "#E05248", "#3C6EA8", "#4A9E74", "#E8823C", "#3894A4", "#F2BA42", "#E05248"]):
        c.ellipse("mid_architecture", rx + 18 + ti * 23, rtop - 3 - (ti % 2) * 3.5, 4.4, 3.0, tcol)
    for wx in (rx + 24, rx + 94, rx + 164):
        _draw_modernisme_window(c, wx, rtop + 22, balcony=True)
    c.rect("mid_architecture", rx + 12, gy - 54, rw - 24, 54, "#241D1B")
    c.rect("mid_architecture", rx + 14, gy - 52, rw - 28, 38, "#5A4432")
    c.rect("lit_night", rx + 14, gy - 52, rw - 28, 38, "#FFD888", a=0.74)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#2B4C74" if ln == "mid_architecture" else "#1B324E")
        for bi in range(11):
            c.rect(ln, rx + 22 + bi * 10, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C84B3E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
        c.rect(ln, rx + 150, gy - 48, 28, 34, "#2B4C74")
        c.rect(ln, rx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (rx + 44, rx + 88, rx + 132):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 6, gy - 68, rw - 12, 14, 10, "#2B4C74", "#FAF4E4", "#16243A")


def _draw_panot_promenade_and_palms(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic Barcelona Panot warm limestone square paving with subtle inset floral dots!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C2B8AA", "#8C8276"))
    tile_cols = ["#CFC5B8", "#B4AAA0", "#DAD0C2", "#A49B90"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 6) - 2
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 11.0, tile_cols[idx % len(tile_cols)], rx=1.4, a=0.84)
            c.ellipse("ground_surface", x_cur + w * 0.5, ry + 6.5, 2.0, 1.3, "#6E655C", a=0.28)
            x_cur += w
            idx += 1
    for i in range(420):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6EFE4" if i % 2 else "#4C443C", a=0.20)

    # Undulating Gaudí trencadís mosaic park bench along Sagrada plaza
    bx_m = 294.0
    c.path("near_street", f"M{bx_m},{gy}Q{bx_m + 28},{gy - 18},{bx_m + 56},{gy - 8}L{bx_m + 56},{gy}Z", "#F2E8D8")
    for mi, mcol in enumerate(["#3894A4", "#E05248", "#F2BA42", "#4A9E74", "#3C6EA8", "#E8823C", "#E05248", "#3894A4"]):
        c.ellipse("near_street", bx_m + 6 + mi * 6.5, gy - 7 - (mi % 2) * 3.0, 2.8, 2.4, mcol)
    # Potted terracotta planters & Mediterranean sidewalk bistro table
    for ptx in (218, 742):
        c.poly("near_street", [(ptx - 6, gy), (ptx + 6, gy), (ptx + 8, gy - 11), (ptx - 8, gy - 11)], "#B85E42")
        c.ellipse("near_street", ptx, gy - 15, 7.5, 5.5, "#3E7648")
        c.ellipse("near_street", ptx - 3, gy - 18, 2.5, 2.2, "#D8486E")
        c.ellipse("near_street", ptx + 3, gy - 17, 2.2, 2.0, "#E46484")
    c.rect("near_street", 648, gy - 13, 22, 2.4, "#F4ECDC")
    c.rect("near_street", 658, gy - 11, 2.0, 11, "#2A3236")
    c.ellipse("lit_night", 659, gy - 14.5, 1.8, 2.0, "#FFF2BA", a=0.92)

    # Mediterranean curved-trunk date palms flanking the basilica vista
    _draw_date_palm(c, 256, gy, 244, 114, seed=1)
    _draw_date_palm(c, 704, gy, 718, 112, seed=2)

    # Iconic Modernista twin-globe Barcelona streetlamps (faroles)
    for lx in (232, 368, 592, 728):
        c.rect("near_street", lx - 1.8, 152, 3.6, gy - 152, "#242C30")
        c.poly("near_street", [(lx - 10, 152), (lx + 10, 152), (lx + 8, 155), (lx - 8, 155)], "#242C30")
        for dx_g in (-8.5, 8.5):
            c.ellipse("near_street", lx + dx_g, 148, 3.8, 4.0, "#FFF4CE")
            c.ellipse("lit_night", lx + dx_g, 148, 4.3, 4.5, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 12, 154), (lx + 12, 154), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)


def build_barcelona() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "es/barcelona",
        "Barcelona",
        "Sagrada Família · Trencadís · Modernisme · Panot & Palms",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_sagrada(c)
    _draw_flanking_modernisme(c)
    _draw_panot_promenade_and_palms(c)
    return c.to_scene_dict()
