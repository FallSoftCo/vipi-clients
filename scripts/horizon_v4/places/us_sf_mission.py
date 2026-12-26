"""#072 San Francisco · Mission District — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Mission Dolores, Clarion Mural & Fan Palms (shard-02!):
  - Luminous California apricot-magenta-plum dusk w/ sun shafts, wispy fog,
    crescent moon, drifting gulls & 32 Blue Hour stars
  - Far Horizon: Dolores Park green terrace slope & soft distant Downtown SF
    skyline (Transamerica Pyramid & Salesforce silhouette in evening haze!)
  - HERO Landmark (cx=480): Historic whitewashed-adobe MISSION DOLORES
    (lime-wash flecks, 4 engaged terracotta-ochre columns, 3 arched bell niches
    w/ hanging bronze bells, curved Baroque gable & warm candlelit portal!)
  - Left Row: Vivid CLARION/BALMY ALLEY MURAL WALL (layered lineless gouache
    sunburst, blue sierra ridges, stylized agave & calla lilies!) + coral
    PANADERÍA w/ colorful scalloped papel picado & golden conchas display!
  - Right Row: Marigold & turquoise TAQUERÍA (barrel-tile eave, festoon bulbs,
    tiled counter & stools!) + indigo-slate Edwardian flat & corner bookshop!
  - Foreground: Tall slender Mexican FAN PALMS (curved ringed trunks + radiating
    fronds!), spoked bicycle, A-frame & hand-laid granite pavement (740 flecks!)
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _fan_palm(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    c.cable_quad("near_street", x, gy + 2, x + lean * 0.25, gy - h * 0.52, tx, ty, 5.2, "#6E523E", steps=10)
    c.cable_quad("near_street", x - 1.2, gy + 2, x + lean * 0.25 - 1.2, gy - h * 0.52, tx - 1.0, ty, 2.2, "#96765C", steps=10)
    for ri in range(1, 9):
        t = ri / 9.0
        rx = (1 - t) ** 2 * x + 2 * (1 - t) * t * (x + lean * 0.25) + t * t * tx
        ry = (1 - t) ** 2 * (gy + 2) + 2 * (1 - t) * t * (gy - h * 0.52) + t * t * ty
        c.rect("near_street", rx - 3.2, ry, 6.4, 1.4, "#4A3426", a=0.58)
    cols = ["#2F5940", "#3D704C", "#548A5E", "#76A872"]
    for i in range(11):
        ang = math.radians(-168 + i * 33.6 + (seed % 5) * 3)
        flen = 22.0 + (i % 3) * 4.5
        fx = tx + math.cos(ang) * flen
        fy = ty + math.sin(ang) * flen + abs(math.cos(ang)) * 5.2
        col = cols[(i + seed) % len(cols)]
        c.path("near_street", f"M{_r(tx)},{_r(ty)}Q{_r((tx + fx) * 0.5)},{_r(min(ty, fy) - 5)},{_r(fx)},{_r(fy)}Q{_r((tx + fx) * 0.5)},{_r(min(ty, fy) + 2.5)},{_r(tx)},{_r(ty)}Z", col)
    c.ellipse("near_street", tx, ty + 2, 4.4, 3.8, "#5A3C28")


def _draw_sky_dolores_and_mission(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 182, grad=lin_grad(0, 0, 0, 182, "#2E2B5E", "#FFA97E", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 120, grad=lin_grad(0, 62, 0, 182, "#DC6572", "#FFDC9C", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 128, 190, 122, grad=rad_grad(480, 128, 190, "#FFF4CE", "#EC7A62", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(384, 48, -22, 0.08), (480, 92, 0, 0.11), (576, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 178, sx + tilt, 0, "#FFE4B6", "#FFE4B6", a0, 0.0),
        )
    c.cirrus_streak(192, 22, 188, 3.0, "#FFE6CC", 0.30)
    c.cirrus_streak(730, 20, 196, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#6C568C", "#D47C90", "#FFE0B8", a=0.38, seed=19)
    c.cumulus_bank(664, 42, 158, 14, "#624E84", "#C6748C", "#FAD4B0", a=0.34, seed=43)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(414, 48, 0.66), (438, 40, 0.52), (538, 44, 0.62)]:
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

    # Distant Downtown SF skyline w/ soft dusk window twinkles peeking behind Dolores Park!
    c.path("far_horizon", "M320,186Q420,148,500,158Q570,150,640,186L640,234L320,234Z", "#4D7052", a=0.90)
    for tx, ty, tw, col in [(384, 118, 18, "#7D7696"), (554, 116, 20, "#746D8D"), (578, 128, 16, "#837B9B")]:
        c.rect("far_horizon", tx, ty, tw, 174 - ty, col, a=0.72)
        for wy in range(ty + 6, 166, 8):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx + wy) % 3:
                    c.rect("lit_night", wx, wy, 2.0, 2.4, "#FFE6A8", a=0.45)
    c.poly("far_horizon", [(404, 166), (412, 92), (415, 92), (423, 166)], "#C8C2CC", a=0.70)
    c.poly("far_horizon", [(526, 166), (528, 98), (534, 84), (542, 84), (548, 98), (550, 166)], "#889EB2", a=0.70)
    for ly in range(100, 162, 10):
        c.rect("lit_night", 532, ly, 12, 2.0, "#D8F0FA", a=0.38)
    c.rect("lit_night", 533, 86, 10, 7, "#FFE8A8", a=0.68)
    c.cirrus_streak(480, 152, 232, 5.5, "#F6EDE6", 0.22)

    # HERO LANDMARK (cx=480): Historic whitewashed adobe MISSION DOLORES (1776!)
    cx, base_y = 480.0, gy - 4.0
    # Terracotta barrel-tile side cloister wing roof behind adobe facade
    c.rect("mid_landmark", cx - 82, base_y - 44, 164, 44, "#EDE0CE")
    c.poly("mid_landmark", [(cx - 86, base_y - 44), (cx - 72, base_y - 60), (cx + 72, base_y - 60), (cx + 86, base_y - 44)], "#B95D42")
    for tx_b in range(int(cx) - 80, int(cx) + 80, 8):
        c.rect("mid_landmark", tx_b, base_y - 54, 3.2, 11, "#8C3B28", a=0.38)
    # Iconic central sunlit cream-adobe Mission facade w/ lime-wash texture flecks!
    c.rect("mid_landmark", cx - 42, base_y - 84, 84, 84, grad=lin_grad(cx - 42, base_y - 84, cx + 42, base_y - 84, "#FAF1E2", "#DDD0BC"))
    for fi in range(60):
        c.rect("mid_landmark", cx - 38 + ((fi * 29) % 74), base_y - 80 + ((fi * 17) % 72), 3.6, 1.3, "#FFFFFF" if fi % 2 else "#B9A894", a=0.28)
    # Curved Mission Baroque espadaña bell gable + modest timber finial!
    c.path("mid_landmark", f"M{_r(cx - 44)},{_r(base_y - 84)}Q{_r(cx - 32)},{_r(base_y - 102)},{_r(cx - 18)},{_r(base_y - 104)}Q{_r(cx)},{_r(base_y - 134)},{_r(cx + 18)},{_r(base_y - 104)}Q{_r(cx + 32)},{_r(base_y - 102)},{_r(cx + 44)},{_r(base_y - 84)}Z", "#F6ECDC")
    c.path("mid_landmark", f"M{_r(cx - 44)},{_r(base_y - 84)}Q{_r(cx - 32)},{_r(base_y - 102)},{_r(cx - 18)},{_r(base_y - 104)}Q{_r(cx)},{_r(base_y - 134)},{_r(cx)},{_r(base_y - 84)}Z", "#FFF7EA")
    c.rect("mid_landmark", cx - 1.2, base_y - 138, 2.4, 14, "#6A422E")
    c.rect("mid_landmark", cx - 5.2, base_y - 132, 10.4, 2.0, "#6A422E")
    # 3 Arched bell niches w/ hanging bronze mission bells (top 1 + pair below)!
    for bx_n, by_n, br in [(cx, base_y - 106, 6.2), (cx - 16, base_y - 80, 6.0), (cx + 16, base_y - 80, 6.0)]:
        c.rect("mid_landmark", bx_n - br, by_n - br * 1.4, br * 2, br * 2.2, "#463832", rx=br)
        c.poly("mid_landmark", [(bx_n - br * 0.52, by_n + br * 0.4), (bx_n - br * 0.30, by_n - br * 0.5), (bx_n + br * 0.30, by_n - br * 0.5), (bx_n + br * 0.52, by_n + br * 0.4)], "#C69A4A")
        c.ellipse("mid_landmark", bx_n, by_n + br * 0.42, 1.4, 1.4, "#6E5228")
    # 4 Paired engaged terracotta-ochre Mission columns framing central plank doorway!
    for ox in (-32, -16, 16, 32):
        c.rect("mid_landmark", cx + ox - 3.0, base_y - 58, 6.0, 56, "#D8A678")
        c.rect("mid_landmark", cx + ox + 1.0, base_y - 58, 2.0, 56, "#A67650")
        c.rect("mid_landmark", cx + ox - 3.8, base_y - 60, 7.6, 2.8, "#F2DFC6")
    c.rect("mid_landmark", cx - 44, base_y - 61, 88, 3.2, "#C9966A")
    # Arched heavy timber plank doorway + glowing warm candlelit portal!
    c.rect("mid_landmark", cx - 10.5, base_y - 36, 21, 36, "#5C3622", rx=9.5)
    c.rect("lit_night", cx - 7.5, base_y - 32, 15, 30, "#FFE096", rx=7.0, a=0.82)
    c.rect("lit_night", cx - 0.8, base_y - 32, 1.6, 30, "#4E2A1A", a=0.90)
    # Flanking courtyard agave & mission geranium beds
    for ax_c in (cx - 64, cx + 64):
        c.rect("mid_landmark", ax_c - 10, base_y - 5, 20, 5.2, "#8C543A")
        for ai in range(-2, 3):
            c.poly("mid_landmark", [(ax_c, base_y - 5), (ax_c + ai * 4.5 - 1.5, base_y - 16 + abs(ai) * 2.5), (ax_c + ai * 4.5 + 1.5, base_y - 16 + abs(ai) * 2.5)], "#487B6C")


def _draw_left_mural_and_panaderia(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Iconic CLARION / BALMY ALLEY MURAL WALL (x=8..194 — pure lineless gouache folk art!)
    mx, mw, mtop = 8.0, 186.0, 108.0
    c.rect("mid_architecture", mx, mtop, mw, gy - mtop, grad=lin_grad(mx, mtop, mx + mw, mtop, "#C95E46", "#9E4638"))
    c.rect("mid_architecture", mx - 2, mtop - 5, mw + 4, 5.5, "#6E382E")
    # Recessed vivid framed Mission mural canvas (zero gibberish text!)
    cx0, cy0, cw, ch = mx + 8, mtop + 10, mw - 16, gy - mtop - 22
    c.rect("mid_architecture", cx0, cy0, cw, ch, "#28587A")
    # Radiant golden sunburst disc + radiating sunbeams + coral/ochre/teal sierra horizon waves!
    scx, scy = cx0 + cw * 0.50, cy0 + ch * 0.52
    for ai in range(9):
        ang = math.radians(190 + ai * 20)
        c.beam("mid_architecture", scx, scy - 6, scx + math.cos(ang) * 62, scy + math.sin(ang) * 52, 1.8, "#F8D878", a=0.38)
    for mr, mcol in [(48, "#E86C52"), (38, "#F2A842"), (28, "#F8D062"), (16, "#FFF0B8")]:
        c.path("mid_architecture", f"M{_r(scx - mr)},{_r(scy)}Q{_r(scx)},{_r(scy - mr * 1.12)},{_r(scx + mr)},{_r(scy)}Z", mcol)
    # Soaring stylized quetzal birds in mural sky + hanging festive overhead papel picado!
    for qx_b, qy_b in [(cx0 + 36, cy0 + 26), (cx0 + 132, cy0 + 24)]:
        c.path("mid_architecture", f"M{_r(qx_b - 9)},{_r(qy_b)}Q{_r(qx_b - 4)},{_r(qy_b - 7)},{_r(qx_b)},{_r(qy_b)}Q{_r(qx_b + 4)},{_r(qy_b - 7)},{_r(qx_b + 9)},{_r(qy_b)}Q{_r(qx_b + 4)},{_r(qy_b - 2)},{_r(qx_b)},{_r(qy_b + 3)}Q{_r(qx_b - 4)},{_r(qy_b - 2)},{_r(qx_b - 9)},{_r(qy_b)}Z", "#82D8C4")
    c.path("mid_architecture", f"M{_r(cx0)},{_r(cy0 + ch)}L{_r(cx0)},{_r(cy0 + ch * 0.56)}Q{_r(cx0 + cw * 0.25)},{_r(cy0 + ch * 0.36)},{_r(cx0 + cw * 0.50)},{_r(cy0 + ch * 0.58)}Q{_r(cx0 + cw * 0.78)},{_r(cy0 + ch * 0.32)},{_r(cx0 + cw)},{_r(cy0 + ch * 0.54)}L{_r(cx0 + cw)},{_r(cy0 + ch)}Z", "#3B7E74")
    c.path("mid_architecture", f"M{_r(cx0)},{_r(cy0 + ch)}L{_r(cx0)},{_r(cy0 + ch * 0.74)}Q{_r(cx0 + cw * 0.35)},{_r(cy0 + ch * 0.58)},{_r(cx0 + cw * 0.65)},{_r(cy0 + ch * 0.78)}Q{_r(cx0 + cw * 0.85)},{_r(cy0 + ch * 0.64)},{_r(cx0 + cw)},{_r(cy0 + ch * 0.72)}L{_r(cx0 + cw)},{_r(cy0 + ch)}Z", "#E07450")
    # Decorative painted diamond border across top & bottom mural bands
    for bx_d in range(int(cx0) + 10, int(cx0 + cw) - 8, 12):
        c.ellipse("mid_architecture", bx_d, cy0 + 5, 2.2, 2.2, "#F6E8CC", a=0.72)
        c.ellipse("mid_architecture", bx_d, cy0 + ch - 4, 2.0, 2.0, "#F2C854", a=0.75)
    # Stylized agave blades & golden calla lily blossoms flanking mural corners
    for gx_m in (cx0 + 24, cx0 + cw - 24):
        for ai in range(-2, 3):
            c.poly("mid_architecture", [(gx_m, cy0 + ch - 4), (gx_m + ai * 6 - 2, cy0 + ch - 28 + abs(ai) * 4), (gx_m + ai * 6 + 2, cy0 + ch - 28 + abs(ai) * 4)], "#78B89A")
    for fx_m, fcol in [(cx0 + 48, "#F8F2E2"), (cx0 + 124, "#F2C854"), (cx0 + 84, "#DF5C78")]:
        c.ellipse("mid_architecture", fx_m, cy0 + ch - 18, 5.2, 6.2, fcol)
        c.ellipse("mid_architecture", fx_m, cy0 + ch - 18, 2.0, 2.0, "#E0843A")
    # Subtle weathered plaster mural wall texture + glowing street uplights
    for fi in range(38):
        c.rect("mid_architecture", cx0 + 4 + ((fi * 29) % 162), cy0 + 6 + ((fi * 17) % 94), 3.4, 1.2, "#FFFFFF" if fi % 2 else "#1C3448", a=0.14)
    for ulx in (cx0 + 42, cx0 + cw - 42):
        c.ellipse("lit_night", ulx, gy - 8, 3.0, 2.4, "#FFE6A2", a=0.92)
        c.glow_halo(ulx, gy - 26, 28, "#FFE4A0", "#F09858", 0.20)

    # 2. Coral-Terracotta Corner PANADERÍA & Espresso Café (x=200..350)
    px, pw, ptop = 200.0, 150.0, 114.0
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#DF8B68", "#B4644A"))
    for fi in range(56):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 140), ptop + 6 + ((fi * 17) % 108), 3.8, 1.3, "#F6B89A" if fi % 2 else "#884230", a=0.26)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#F6EADA", "#FFFFFF", "#824030")
    for wx in (px + 18, px + 84):
        c.rect("mid_architecture", wx, ptop + 14, 44, 28, "#F6EADA")
        c.rect("mid_architecture", wx + 2.4, ptop + 16.5, 39.2, 23, "#262830")
        c.rect("lit_night", wx + 3.0, ptop + 17.2, 38, 21.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 21.5, ptop + 16.5, 1.0, 23, "#3A2820", a=0.88)
    # Festive colorful PAPEL PICADO triangular banner draped visibly across upper cornice fascia!
    c.cable_quad("mid_architecture", px + 4, ptop + 6, px + pw * 0.5, ptop + 13, px + pw - 4, ptop + 6, 0.9, "#362824", steps=12)
    pp_cols = ["#E85458", "#F2B63C", "#429E92", "#D86A9C", "#F68E42", "#4E7EC0", "#76B05A"]
    for i in range(7):
        t = (i + 1) / 8.0
        bx_p = px + 4 + (pw - 8) * t
        by_p = (1 - t) ** 2 * (ptop + 6) + 2 * (1 - t) * t * (ptop + 13) + t * t * (ptop + 6)
        c.poly("mid_architecture", [(bx_p - 5.4, by_p), (bx_p + 5.4, by_p), (bx_p, by_p + 8.6)], pp_cols[i])
    # Panadería glowing pastry display w/ colorful golden & pink CONCHAS visible day & night!
    c.rect("mid_architecture", px + 10, gy - 54, pw - 20, 54, "#241E1C")
    c.rect("mid_architecture", px + 12, gy - 52, pw - 24, 38, "#5A4234", a=0.72)
    c.rect("lit_night", px + 12, gy - 52, pw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for ci, ccol in enumerate(["#E29852", "#E88296", "#F2C672", "#9A6244", "#D89A58"]):
            c.ellipse(layer_name, px + 26 + ci * 13.5, gy - 23, 4.4, 3.0, ccol, a=0.90)
            c.rect(layer_name, px + 23 + ci * 13.5, gy - 23.6, 6.0, 0.8, "#FAF0DC", a=0.65)
    c.rect("mid_architecture", px + 12, gy - 14, pw - 24, 14, "#4A6E5C")
    c.rect("lit_night", px + 12, gy - 14, pw - 24, 14, "#365446", a=0.92)
    c.rect("mid_architecture", px + 104, gy - 50, 24, 50, "#385648")
    c.rect("lit_night", px + 107, gy - 46, 18, 26, "#FFE6A4", a=0.90)
    for lp_x in (px + 42, px + 82):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 4, gy - 68, pw - 8, 15, 10, "#467660", "#F8F0E0", "#1E2620")


def _draw_right_taqueria_and_apartment(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Vibrant Marigold & Turquoise TAQUERÍA (x=608..784)
    tx, tw, ttop = 608.0, 176.0, 114.0
    c.rect("mid_architecture", tx, ttop, tw, gy - ttop, grad=lin_grad(tx, ttop, tx + tw, ttop, "#E5AE44", "#BA8428"))
    for fi in range(60):
        c.rect("mid_architecture", tx + 4 + ((fi * 31) % 166), ttop + 6 + ((fi * 17) % 108), 3.8, 1.3, "#F8CE70" if fi % 2 else "#8C5E1A", a=0.26)
    # Terracotta barrel-tile eave parapet crown
    c.poly("mid_architecture", [(tx - 4, ttop + 2), (tx + 12, ttop - 12), (tx + tw - 12, ttop - 12), (tx + tw + 4, ttop + 2)], "#B8543C")
    for rx in range(int(tx) + 6, int(tx + tw) - 4, 8):
        c.rect("mid_architecture", rx, ttop - 7, 3.2, 8.5, "#823222", a=0.40)
    # Upper apartment bays w/ bright turquoise shutters
    for wx in (tx + 22, tx + 98):
        c.rect("mid_architecture", wx - 6, ttop + 16, 5.2, 26, "#2D8A8C")
        c.rect("mid_architecture", wx + 46.8, ttop + 16, 5.2, 26, "#2D8A8C")
        c.rect("mid_architecture", wx, ttop + 14, 46, 30, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.4, ttop + 16.5, 41.2, 25, "#262830")
        c.rect("lit_night", wx + 3.0, ttop + 17.2, 40, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 22.5, ttop + 16.5, 1.0, 25, "#3A2820", a=0.88)
    # Glowing Taquería counter window w/ turquoise dado tile band & wooden stools!
    c.rect("mid_architecture", tx + 10, gy - 54, tw - 20, 54, "#241E1C")
    c.rect("mid_architecture", tx + 12, gy - 52, tw - 24, 38, "#5A4234", a=0.72)
    c.rect("lit_night", tx + 12, gy - 52, tw - 24, 38, "#FFD888", a=0.84)
    c.rect("mid_architecture", tx + 12, gy - 14, tw - 24, 14, "#2D8A8C")
    c.rect("lit_night", tx + 12, gy - 14, tw - 24, 14, "#226B6E", a=0.92)
    for tlx in range(int(tx) + 14, int(tx + tw) - 16, 8):
        c.rect("lit_night", tlx, gy - 12, 4.0, 4.0, "#F6EFE0", a=0.45)
    for sx_t in (tx + 34, tx + 62, tx + 90):
        c.rect("mid_architecture", sx_t - 4.0, gy - 20, 8.0, 2.8, "#B86E3E")
        c.rect("lit_night", sx_t - 4.0, gy - 20, 8.0, 2.8, "#9A562C", a=0.92)
    # Glowing menu board + hanging crimson chili ristra cluster inside Taquería window!
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, tx + 110, gy - 44, 30, 14, "#2A3236")
        c.rect(layer_name, tx + 113, gy - 40, 24, 1.4, "#F2E6C8")
        c.rect(layer_name, tx + 113, gy - 36.5, 18, 1.2, "#E8BA54")
        c.rect(layer_name, tx + 124, gy - 25, 12, 11, "#9E9484", rx=1.2)
        for ri in range(4):
            c.ellipse(layer_name, tx + 24, gy - 46 + ri * 4.2, 2.0, 3.0, "#C83C34", a=0.92)
    for lp_x in (tx + 44, tx + 88, tx + 132):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", tx + 4, gy - 68, tw - 8, 15, 11, "#C84B3E", "#F8F0E0", "#261614")

    # 2. Indigo-Slate & Dusty-Terracotta Edwardian BOOKSHOP Flat (x=790..954)
    bx, bw, btop = 790.0, 164.0, 102.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#4E5B78", "#35405A"))
    for fi in range(58):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 154), btop + 6 + ((fi * 17) % 124), 4.0, 1.3, "#7886A4" if fi % 2 else "#262F44", a=0.26)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.2, "#EFE6D4", "#FFFFFF", "#2A3348")
    for wx in (bx + 18, bx + 68, bx + 118):
        c.rect("mid_architecture", wx, btop + 16, 28, 32, "#EFE6D4")
        c.rect("mid_architecture", wx + 2.2, btop + 18.2, 23.6, 27.6, "#242A32")
        c.rect("lit_night", wx + 2.8, btop + 18.8, 22.4, 26.4, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 13.5, btop + 18.2, 1.0, 27.6, "#362824", a=0.88)
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#24221E")
    c.rect("mid_architecture", bx + 14, gy - 52, bw - 28, 38, "#5A4434", a=0.72)
    c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.82)
    for sh_y in (gy - 39, gy - 28):
        c.rect("mid_architecture", bx + 18, sh_y, 70, 1.8, "#3C261A")
        c.rect("lit_night", bx + 18, sh_y, 70, 1.8, "#5A3828", a=0.92)
        for bi in range(9):
            bcol = ["#3B7A8C", "#B84448", "#4A7C50", "#D89A3C", "#6E4A7E"][(bi + int(sh_y)) % 5]
            bh = 7.4 + (bi % 2) * 2.0
            c.rect("mid_architecture", bx + 20 + bi * 7.2, sh_y - bh, 5.2, bh, bcol)
            c.rect("lit_night", bx + 20 + bi * 7.2, sh_y - bh, 5.2, bh, bcol, a=0.90)
    for lp_x in (bx + 44, bx + 112):
        c.rect("mid_architecture", lp_x - 0.6, gy - 52, 1.2, 8.0, "#2A2018")
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", bx + 14, gy - 14, bw - 28, 14, "#6E3A36")
    c.rect("lit_night", bx + 14, gy - 14, bw - 28, 14, "#542B28", a=0.92)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#B85C46", "#F8F0E0", "#241614")
    # Sidewalk wooden taco A-frame cleanly positioned right of tuxedo cat (x=806 -> 878!)
    ax = 878.0
    c.poly("near_street", [(ax, gy + 2), (ax + 4, gy - 22), (ax + 19, gy - 22), (ax + 23, gy + 2)], "#5C3A28")
    c.rect("near_street", ax + 5.5, gy - 19, 12, 13, "#2A3236")
    c.rect("near_street", ax + 7.5, gy - 15.5, 8, 1.4, "#F2E6C8")
    c.rect("near_street", ax + 7.5, gy - 12, 6, 1.2, "#E8BA54")


def _draw_palms_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid SF granite sidewalk w/ scattered fallen magenta bougainvillea petals (760 flecks!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C2BCB2", "#82807A"))
    for jx in range(44, int(PLACE_VB_W), 76):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#64625E", a=0.34)
    for jy in (gy + 19, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.26)
    for i in range(760):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#565856" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    for pi in range(28):
        px_f = 18 + ((pi * 97) % 924)
        py_f = gy + 1.5 + ((pi * 13) % 10)
        c.ellipse("ground_surface", px_f, py_f, 2.0, 1.0, "#D85A82" if pi % 2 else "#E8B054", a=0.62)

    # Tall curved iconic Mission / Dolores Park California FAN PALMS framing Mission Dolores!
    _fan_palm(c, 366, gy, 152, -10, 7)
    _fan_palm(c, 596, gy, 146, 11, 13)
    # Spoked cruiser bicycle parked neatly near Panadería (x=326!)
    bx_k = 326.0
    for wx in (bx_k - 11, bx_k + 11):
        c.ellipse("near_street", wx, gy - 7.0, 7.0, 7.0, "#2A2E34")
        c.ellipse("near_street", wx, gy - 7.0, 5.2, 5.2, "#7C7264")
        c.beam("near_street", wx - 5, gy - 7, wx + 5, gy - 7, 0.7, "#D8D2C6")
        c.beam("near_street", wx, gy - 12, wx, gy - 2, 0.7, "#D8D2C6")
    c.beam("near_street", bx_k - 11, gy - 7, bx_k, gy - 7, 1.5, "#C84B3E")
    c.beam("near_street", bx_k - 11, gy - 7, bx_k - 4, gy - 17, 1.5, "#C84B3E")
    c.beam("near_street", bx_k, gy - 7, bx_k + 8, gy - 17, 1.5, "#C84B3E")
    c.beam("near_street", bx_k - 4, gy - 17, bx_k + 8, gy - 17, 1.5, "#C84B3E")
    c.beam("near_street", bx_k + 8, gy - 17, bx_k + 11, gy - 7, 1.5, "#C84B3E")
    c.rect("near_street", bx_k - 7.5, gy - 19, 6.2, 1.8, "#5A3826")
    # Vintage SF acorn globe streetlamps
    for lx in (196, 392, 588):
        c.rect("near_street", lx - 1.8, 158, 3.6, gy - 156, "#243638")
        c.rect("near_street", lx - 5.2, 156, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 151, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 151, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 151, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_mission() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/sf/mission",
        "Mission District",
        "Mission Dolores · Clarion Mural · Dolores Palms · Panadería & Taquería",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_dolores_and_mission(c)
    _draw_left_mural_and_panaderia(c)
    _draw_right_taqueria_and_apartment(c)
    _draw_palms_and_promenade(c)
    return c.to_scene_dict()
