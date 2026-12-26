"""#172 India · Kerala · Alleppey — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Alappuzha "Venice of the East" Canal (shard-04):
  - Intimate palm-framed Kerala sunset sky peeking behind verdant canal groves,
    soft layered cumulus, flying white egrets, crescent moon & 54 stars
  - Distinct from #171 Kerala's wide lagoon: a cozy emerald-jade urban CANAL
    corridor lined on both sides with pastel ochre, coral, mint & cream Malabar
    tiled-roof canal villas with stepped stone boat landings & wooden docks!
  - Mid-canal hero: Graceful arched timber canal footbridge adorned with warm
    festoon lanterns, moored twin kettuvallam houseboats, drifting dugout
    vallam canoe & floating pink lotus/water-lily pads!
  - Foreground towpath: Damp weathered teak boardwalk & mossy laterite kerb,
    coiled coir mooring rope bollards, clay spice/flower pots & hanging lamps!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _canal_palm(
    c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float
) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(
        layer,
        f"M{_r(x - 3.4)},{_r(base_y)}Q{_r(x + lean * 0.45 - 2.0)},{_r(base_y - h * 0.55)},{_r(tx - 1.7)},{_r(ty)}"
        f"L{_r(tx + 1.7)},{_r(ty)}Q{_r(x + lean * 0.45 + 2.0)},{_r(base_y - h * 0.55)},{_r(x + 3.4)},{_r(base_y)}Z",
        "#684B38",
    )
    for fi in range(8):
        c.rect(layer, x + lean * (fi / 8.0) - 2.5, base_y - (fi + 1) * (h / 9.0), 5.0, 1.3, "#443022", a=0.56)
    for dx, dy, cx_o, cy_o, col in [
        (-34, 14, -18, -13, "#215036"),
        (-26, -14, -15, -24, "#356E44"),
        (-6, -26, -3, -30, "#4F8850"),
        (22, -20, 14, -26, "#356E44"),
        (34, 12, 18, -13, "#1F4B34"),
        (19, 23, 14, -2, "#183B28"),
        (-19, 23, -14, -2, "#183B28"),
    ]:
        c.path(
            layer,
            f"M{_r(tx)},{_r(ty)}Q{_r(tx + cx_o)},{_r(ty + cy_o)},{_r(tx + dx)},{_r(ty + dy)}"
            f"Q{_r(tx + cx_o * 0.58)},{_r(ty + cy_o * 0.28)},{_r(tx)},{_r(ty + 2.1)}Z",
            col,
        )


def _canal_villa(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, wall_a: str, wall_b: str, roof_a: str, roof_b: str
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y + 16, w, gy - (top_y + 16), grad=lin_grad(x, top_y + 16, x, gy, wall_a, wall_b))
    c.rect("mid_architecture", x - 2, gy - 10, w + 4, 10, "#6E5042")
    # Mangalore clay-tile gabled/hip roof with layered tile rows & ridge finials
    c.poly(
        "mid_architecture",
        [(x - 10, top_y + 22), (x + 12, top_y - 12), (x + w - 12, top_y - 12), (x + w + 10, top_y + 22)],
        grad=lin_grad(x, top_y - 12, x, top_y + 22, roof_a, roof_b),
    )
    for rt in range(4):
        ins = 10 - rt * 5.0
        c.rect("mid_architecture", x + ins, top_y - 5 + rt * 6.5, w - ins * 2, 1.4, "#541E14", a=0.35)
    for ti in range(int((w + 12) // 8)):
        c.rect("mid_architecture", x - 5 + ti * 8, top_y + 19, 3.0, 4.0, "#7E2E20" if ti % 2 else "#4C1C14")
    c.rect("mid_architecture", x + 10, top_y - 14, w - 20, 3.0, "#D48862")
    for fx_r in (x + 12, x + w - 16):
        c.poly("mid_architecture", [(fx_r, top_y - 13), (fx_r + 2, top_y - 19), (fx_r + 4, top_y - 13)], "#D48862")
    # Crisp plaster corner quoins & floor band trim
    c.rect("mid_architecture", x, top_y + 22, 3.6, gy - top_y - 32, "#F6EFE4", a=0.45)
    c.rect("mid_architecture", x + w - 3.6, top_y + 22, 3.6, gy - top_y - 32, "#F6EFE4", a=0.45)
    c.rect("mid_architecture", x - 1, top_y + 58, w + 2, 2.2, "#F6EFE4", a=0.48)
    # Ornate wooden gable fascia & upper twin louvered windows
    for wi in range(2):
        wx = x + 18 + wi * (w - 58)
        c.rect("mid_architecture", wx, top_y + 28, 22, 24, "#2F201A")
        c.rect("lit_night", wx + 2, top_y + 30, 18, 20, "#FFD476", a=0.80)
        c.rect("mid_architecture", wx + 10.2, top_y + 28, 1.6, 24, "#5C3A28")
        c.rect("lit_night", wx + 10.2, top_y + 28, 1.6, 24, "#4A2C1E", a=0.84)
        c.rect("mid_architecture", wx - 3.0, top_y + 25, 28, 2.6, "#88563A")
        # Open wooden shutters flanking window
        c.rect("mid_architecture", wx - 6.0, top_y + 29, 5.2, 22, "#24645C")
        c.rect("mid_architecture", wx + 22.8, top_y + 29, 5.2, 22, "#24645C")
    # Lower arched doorway, scalloped awning trim & cozy flowering pots
    dx = x + w * 0.5 - 12
    c.rect("mid_architecture", dx, gy - 34, 24, 24, "#2E1C16")
    c.path("mid_architecture", f"M{dx},{gy - 33}Q{dx + 12},{gy - 42},{dx + 24},{gy - 33}Z", "#2E1C16")
    c.rect("lit_night", dx + 3, gy - 31, 18, 20, "#FFD274", a=0.78)
    c.rect("mid_architecture", dx + 11.2, gy - 33, 1.6, 22, "#4C2E20")
    c.rect("lit_night", dx + 11.2, gy - 33, 1.6, 22, "#4C2E20", a=0.82)
    c.scalloped_awning("mid_architecture", dx - 10, gy - 44, 44, 6.5, 5, "#246A62", "#FAF4EA", "#241818")
    c.ellipse("lit_night", dx + 12, gy - 37, 2.6, 2.8, "#FFF4C2", a=0.94)
    c.glow_halo(dx + 12, gy - 37, 15, "#FFE290", "#E8862C", 0.32)
    # Flower pots flanking veranda doorway
    for fp_x in (dx - 16, dx + 30):
        c.rect("mid_architecture", fp_x, gy - 17, 7, 7, "#B45638")
        c.ellipse("mid_architecture", fp_x + 3.5, gy - 20, 5.5, 4.0, "#2E6A3E")
        c.ellipse("mid_architecture", fp_x + 4.5, gy - 21.5, 1.8, 1.5, "#E04868")


def _mini_kettuvallam(c: PlaceSceneCanvas, x: float, y: float, sc: float) -> None:
    c.path(
        "mid_water",
        f"M{_r(x - 44 * sc)},{_r(y - 5 * sc)}Q{_r(x - 32 * sc)},{_r(y + 5 * sc)},{_r(x - 18 * sc)},{_r(y + 5 * sc)}"
        f"L{_r(x + 22 * sc)},{_r(y + 5 * sc)}Q{_r(x + 36 * sc)},{_r(y + 5 * sc)},{_r(x + 48 * sc)},{_r(y - 7 * sc)}"
        f"L{_r(x + 42 * sc)},{_r(y - 8 * sc)}Q{_r(x + 28 * sc)},{_r(y + 1 * sc)},{_r(x + 20 * sc)},{_r(y + 1 * sc)}"
        f"L{_r(x - 18 * sc)},{_r(y + 1 * sc)}Q{_r(x - 30 * sc)},{_r(y + 1 * sc)},{_r(x - 40 * sc)},{_r(y - 7 * sc)}Z",
        "#4E301E",
    )
    c.path(
        "mid_water",
        f"M{_r(x - 28 * sc)},{_r(y + 1 * sc)}Q{_r(x - 18 * sc)},{_r(y - 22 * sc)},{_r(x + 2 * sc)},{_r(y - 22 * sc)}"
        f"L{_r(x + 18 * sc)},{_r(y - 22 * sc)}Q{_r(x + 30 * sc)},{_r(y - 20 * sc)},{_r(x + 34 * sc)},{_r(y + 1 * sc)}Z",
        "#B08650",
    )
    for ri in range(4):
        rx = x - 18 * sc + ri * 12 * sc
        c.rect("mid_water", rx, y - 19 * sc, 1.5, 19 * sc, "#4A3218", a=0.56)
    for wi in range(2):
        wx = x - 14 * sc + wi * 18 * sc
        c.rect("mid_water", wx, y - 11 * sc, 11 * sc, 8 * sc, "#281910")
        c.rect("lit_night", wx + 1.2, y - 10 * sc, 8.6 * sc, 6 * sc, "#FFD676", a=0.86)
        c.rect("lit_night", wx + 1.5, y + 6.5 * sc, 8 * sc, 10 * sc, "#FFD676", a=0.22)
    c.ellipse("lit_night", x + 42 * sc, y - 9 * sc, 2.0, 2.4, "#FFF4C4", a=0.94)
    c.glow_halo(x + 42 * sc, y - 9 * sc, 11, "#FFE290", "#E8862C", 0.30)


def _draw_sky_and_canal(c: PlaceSceneCanvas) -> None:
    # Golden-rose-jade Alappuzha twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1F2A54", "#F49E62", 0.0, 0.96))
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 140, grad=lin_grad(0, 58, 0, 198, "#94627A", "#FFE4A8", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 118, 142, 142, grad=rad_grad(480, 118, 142, "#FFF6D8", "#F08A58", 0.38, 0.0))
    c.ellipse("sky_haze", 480, 118, 24, 24, grad=rad_grad(480, 118, 24, "#FFFDE8", "#FFD078", 0.92, 0.0))
    c.cirrus_streak(210, 26, 196, 3.0, "#F8DEC0", 0.28)
    c.cirrus_streak(754, 22, 190, 3.0, "#E4C0C8", 0.26)
    c.cumulus_bank(260, 50, 160, 13, "#58466C", "#BC7A86", "#FFE4B4", a=0.38, seed=41)
    c.cumulus_bank(716, 48, 166, 13, "#4E4066", "#B07280", "#FCD6A8", a=0.38, seed=67)
    for bx, by, sc in [(378, 66, 0.92), (398, 60, 0.78), (416, 70, 0.70), (574, 62, 0.88), (594, 68, 0.74)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#F8F2E6", a=0.78)
    mx, my = 862.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(54):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Lush distant Alappuzha palm-canopy canal corridor horizon
    c.path("far_horizon", "M0,180L0,152Q130,136,280,150Q480,166,680,148Q820,136,960,150L960,180Z", "#26543C", a=0.90)
    # Lush organic tropical canopy & varied leaning coconut palms along far canal shore!
    for ti_g in range(34):
        gx_g = ti_g * 29.0
        c.ellipse("far_horizon", gx_g, 166 - (ti_g % 3) * 2.5, 19 + (ti_g % 4) * 4.5, 9 + (ti_g % 3) * 3.5, "#1F4832" if ti_g % 2 else "#2B5B3E")
    for px_f, ph_f, lean_f in [
        (320, 24, 5), (368, 28, -4), (424, 22, 4), (476, 26, -5),
        (536, 28, 4), (588, 22, -4), (636, 26, 5),
    ]:
        tx_f, ty_f = px_f + lean_f, 164 - ph_f
        c.path("far_horizon", f"M{_r(px_f - 1.1)},166Q{_r(px_f + lean_f * 0.4)},{_r(166 - ph_f * 0.5)},{_r(tx_f - 0.7)},{_r(ty_f)}L{_r(tx_f + 0.7)},{_r(ty_f)}Q{_r(px_f + lean_f * 0.4 + 1.2)},{_r(166 - ph_f * 0.5)},{_r(px_f + 1.1)},166Z", "#1B3626")
        for dx_f, dy_f in [(-11, 2), (-8, -5), (0, -7), (8, -5), (11, 2), (6, 6), (-6, 6)]:
            c.path("far_horizon", f"M{_r(tx_f)},{_r(ty_f)}Q{_r(tx_f + dx_f * 0.55)},{_r(ty_f + dy_f - 4)},{_r(tx_f + dx_f)},{_r(ty_f + dy_f)}L{_r(tx_f)},{_r(ty_f + 1.2)}Z", "#26543A")

    # Iconic Alappuzha arched wooden canal footbridge spanning center horizon!
    bx0, bx1, by_b = 342, 618, 174
    c.path("mid_landmark", f"M{bx0},{by_b + 10}Q480,{by_b - 28},{bx1},{by_b + 10}L{bx1},{by_b + 18}Q480,{by_b - 16},{bx0},{by_b + 18}Z", "#5C3A26")
    c.path("mid_landmark", f"M{bx0},{by_b + 10}Q480,{by_b - 28},{bx1},{by_b + 10}L{bx1},{by_b + 12.5}Q480,{by_b - 24},{bx0},{by_b + 12.5}Z", "#9E7048")
    # Vertical timber balustrade pickets & glowing festoon bridge lanterns
    for pi_b in range(21):
        t = pi_b / 20.0
        px_b = bx0 + (bx1 - bx0) * t
        py_arch = by_b + 10 - 19 * 4.0 * t * (1.0 - t)
        c.rect("mid_landmark", px_b - 1.0, py_arch - 10, 2.0, 10, "#462A1B")
        if pi_b % 4 == 2:
            c.rect("mid_landmark", px_b - 1.4, py_arch - 16, 2.8, 6, "#3A2418")
            c.ellipse("lit_night", px_b, py_arch - 17.5, 2.4, 2.8, "#FFF4C2", a=0.95)
            c.glow_halo(px_b, py_arch - 17.5, 13, "#FFE290", "#E8862C", 0.34)
    c.path("mid_landmark", f"M{bx0},{by_b}Q480,{by_b - 38},{bx1},{by_b}L{bx1},{by_b + 2.2}Q480,{by_b - 35},{bx0},{by_b + 2.2}Z", "#784C32")

    # Glassy emerald-jade Alappuzha canal water & warm dusk reflections!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#1C6A60", "#0C3236"))
    # Inverted dark-amber reflection of arched bridge beneath water
    c.path("mid_water", f"M{bx0},{by_b + 18}Q480,{by_b + 46},{bx1},{by_b + 18}L{bx1},{by_b + 26}Q480,{by_b + 54},{bx0},{by_b + 26}Z", "#2E2828", a=0.40)
    for si in range(28):
        sy_r = 181 + si * 1.85
        spread = 28 + si * 3.0
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.55 + (si % 3) * 0.22)
        c.rect("mid_water", 480 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#FFE6AC" if si % 2 == 0 else "#F2AE72", a=0.38 - si * 0.008)
    for gi in range(220):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 83) * 2246822519) >> 14) & 0xFFFF
        c.rect("mid_water", 10 + (hx % 940), 182 + (hy % 46), 12 + (gi % 4) * 6, 1.1, "#CBEAE0" if gi % 2 else "#FFE2A2", a=0.32)

    # Twin gliding kettuvallam houseboats on the winding canal!
    _mini_kettuvallam(c, 398, 206, 1.05)
    _mini_kettuvallam(c, 588, 198, 0.86)

    # Floating green lotus pads & pink lotus blossoms along foreground canal edge!
    for lx_p, ly_p, has_fl in [(284, 224, True), (308, 227, False), (484, 226, True), (512, 223, False), (656, 225, True), (678, 228, False)]:
        c.ellipse("mid_water", lx_p, ly_p, 11.5, 3.0, "#2C6B3C", a=0.90)
        c.ellipse("mid_water", lx_p - 2, ly_p - 0.6, 7.2, 1.8, "#4D8E4A", a=0.72)
        if has_fl:
            c.poly("mid_water", [(lx_p - 4.2, ly_p - 1.2), (lx_p, ly_p - 7.5), (lx_p + 4.2, ly_p - 1.2)], "#F284A6")
            c.poly("mid_water", [(lx_p - 2.4, ly_p - 1.2), (lx_p, ly_p - 6.0), (lx_p + 2.4, ly_p - 1.2)], "#FDE0EA")


def _draw_villas_and_boardwalk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Vibrant pastel Malabar heritage canal villas lining BOTH banks!
    _canal_villa(c, 6, 146, 134, "#F0C878", "#C89A4E", "#B84C36", "#782E20")
    _canal_villa(c, 158, 128, 144, "#9CC8BA", "#6D9B8D", "#9E4634", "#66281E")
    _canal_villa(c, 676, 128, 144, "#ECAE98", "#C4806C", "#B44A36", "#742C20")
    _canal_villa(c, 810, 146, 134, "#F2E6D0", "#D0BFA4", "#A44632", "#6A281E")

    # Overhanging arching coconut palms framing the Venice-of-the-East canal vista
    _canal_palm(c, "near_street", 306, gy - 2, 114, 18)
    _canal_palm(c, "near_street", 654, gy - 2, 118, -18)

    # Overhead warm festoon string lights draped across canal promenade posts
    for lx_p in (326, 476, 634):
        c.rect("near_street", lx_p - 2.0, gy - 44, 4.0, 44, "#4C3424")
        c.ellipse("lit_night", lx_p, gy - 46.5, 2.6, 3.2, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 46.5, 16, "#FFE290", "#E8862C", 0.34)
    for x0_f, x1_f in [(326, 476), (476, 634)]:
        c.path("near_street", f"M{x0_f},{gy - 44}Q{(x0_f + x1_f) * 0.5},{gy - 30},{x1_f},{gy - 44}", "#2E2018", a=0.58)
        for bi_f in range(6):
            t = (bi_f + 1) / 7.0
            fx_s = x0_f + (x1_f - x0_f) * t
            fy_s = gy - 44 + 14 * 4.0 * t * (1.0 - t)
            c.ellipse("lit_night", fx_s, fy_s + 1.5, 1.8, 2.0, "#FFF4C2", a=0.90)
            c.glow_halo(fx_s, fy_s + 1.5, 7.0, "#FFE290", "#E89830", 0.24)
    # Soft dusk fireflies twinkling across lotus pads & canal banks
    for fi_a in range(16):
        h1 = ((fi_a * 2654435761) >> 14) & 0xFFFF
        h2 = (((fi_a + 47) * 2246822519) >> 14) & 0xFFFF
        fx_a = 280 + (h1 % 400)
        fy_a = 172 + (h2 % 54)
        c.ellipse("lit_night", fx_a, fy_a, 1.3, 1.3, "#FFF6B0", a=0.82)
        c.glow_halo(fx_a, fy_a, 5.5, "#FFE890", "#E8A236", 0.22)
    # Coiled coir mooring rope bollards & terracotta spice/flower pots along towpath
    for bx_m in (244, 404, 558, 718):
        c.rect("near_street", bx_m - 3.6, gy - 12, 7.2, 12, "#5E422C")
        c.rect("near_street", bx_m - 4.8, gy - 14, 9.6, 2.6, "#886446")
        for ri_c in range(2):
            c.rect("near_street", bx_m - 4.0, gy - 8 + ri_c * 2.6, 8.0, 1.8, "#C29C62")
    for px_f in (290, 668):
        c.rect("near_street", px_f - 4.8, gy - 9, 9.6, 9, "#B6583A")
        c.ellipse("near_street", px_f, gy - 12, 7.5, 4.5, "#2E6A3E")
        c.ellipse("near_street", px_f + 2, gy - 13, 2.0, 1.6, "#F49A24")
        c.ellipse("near_street", px_f - 2.5, gy - 13.5, 1.8, 1.5, "#E04868")

    # Damp weathered teakwood plank canal boardwalk & mossy laterite kerb foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#7E5B42", "#4E3626"))
    # Stone kerb coping along canal edge
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 4.6, "#8E7A6A")
    # Perspective weathered horizontal timber planks + staggered nail pairs
    plank_ys = [gy + 6, gy + 15, gy + 26, gy + 38, gy + 52, gy + 68, gy + 86]
    for ri in range(len(plank_ys) - 1):
        y0, y1 = plank_ys[ri], plank_ys[ri + 1]
        tone = ["#8A6448", "#7A573E", "#946C4E", "#725038"][ri % 4]
        c.rect("ground_surface", 0, y0, PLACE_VB_W, y1 - y0 - 1.2, tone, a=0.88)
        cols = 8 - ri // 2
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.42)
        for ci in range(cols + 1):
            jx = ci * step + off
            c.rect("ground_surface", jx, y0, 1.6, y1 - y0 - 1.2, "#3C281C", a=0.55)
            c.ellipse("ground_surface", jx - 4.0, (y0 + y1) * 0.5 - 2.0, 1.0, 0.9, "#2E2018", a=0.65)
            c.ellipse("ground_surface", jx + 5.0, (y0 + y1) * 0.5 + 1.5, 1.0, 0.9, "#2E2018", a=0.65)
    # Fine weathered wood grain flecks via Knuth hash
    for gi in range(680):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 181) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 7 + (hy % 79), 5.0 if gi % 3 == 0 else 2.6, 0.9, "#C8A682" if gi % 2 else "#382418", a=0.22)
    for lx_p in (80, 222, 326, 476, 634, 740, 876):
        c.ellipse("ground_surface", lx_p, gy + 18, 42, 10, grad=rad_grad(lx_p, gy + 18, 42, "#F6C06C", "#4E3626", 0.22, 0.0))


def build_alleppey() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "in/kerala/alleppey",
        "Alleppey",
        "Alappuzha Canals · Malabar Villas · Arched Bridge · Kettuvallam",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_canal(c)
    _draw_villas_and_boardwalk(c)
    return c.to_scene_dict()
