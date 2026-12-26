"""#119 London · Kensington — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Royal Albert Hall & White Stucco (shard-03):
  - Luminous West London golden-to-indigo dusk sky, cumulus banks, cirrus
    streaks, crescent moon & 30 stars at Blue Hour
  - Far horizon: Lush emerald Hyde Park / Kensington Gardens canopy flanking
    a soft silhouette of the ornate golden Albert Memorial spire
  - Hero landmark: Iconic Royal Albert Hall rotunda — curved Venetian red-brick
    & cream-terracotta classical drum, decorative frieze band, arched gallery
    window arcades, ribbed elliptical iron-and-glass dome glowing warmly at
    Blue Hour & gilded roof cupola
  - Flanking South Kensington architecture: immaculate white-stucco Victorian
    mansions with black wrought-iron balconies, portico columns & patisserie
    plus terracotta Albertopolis museum-inspired terrace & navy bookshop
  - Foreground: Classic black London cab with glowing amber TAXI roof sign,
    gilded-tip wrought-iron garden railings & clipped boxwood hedges, Hyde Park
    elms (zero window bleed!), ornate Victorian lamps & Yorkstone promenade
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_hyde_park(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1E2D4C", "#F4B888", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        56,
        PLACE_VB_W,
        140,
        grad=lin_grad(0, 56, 0, 196, "#AE7082", "#FFE6B4", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        122,
        248,
        104,
        grad=rad_grad(480, 122, 248, "#FFF4D2", "#DE8866", 0.44, 0.0),
    )
    c.cirrus_streak(188, 20, 178, 2.8, "#FFE6CC", 0.25)
    c.cirrus_streak(736, 22, 184, 3.0, "#ECC4D4", 0.26)
    c.cumulus_bank(312, 42, 146, 13, "#5E628A", "#C48C94", "#FADAB4", a=0.38, seed=24)
    c.cumulus_bank(674, 38, 160, 14, "#525880", "#B8828E", "#F6D0AC", a=0.38, seed=47)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 16, "#FFF2C8", "#E6B478", 0.26)
    for i in range(30):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Soft Albert Memorial Gothic spire peeking above Hyde Park canopy (left-mid far horizon)
    ax_m = 278.0
    c.poly("far_horizon", [(ax_m - 12, 168), (ax_m - 6, 128), (ax_m + 6, 128), (ax_m + 12, 168)], "#686274", a=0.72)
    c.poly("far_horizon", [(ax_m - 7, 128), (ax_m, 92), (ax_m + 7, 128)], "#C6A254", a=0.76)
    c.rect("far_horizon", ax_m - 0.8, 84, 1.6, 10, "#E8C874", a=0.85)

    # Lush emerald Hyde Park / Kensington Gardens tree canopy
    c.path("far_horizon", "M210,196Q350,152,480,154Q610,152,750,196Z", "#386244", a=0.88)
    for i in range(44):
        tx_p = 224 + ((i * 29 + (i // 4) * 11) % 512)
        ty_p = 166 + ((i * 11) % 24)
        c.ellipse(
            "far_horizon",
            tx_p,
            ty_p,
            12 + (i % 3) * 3,
            8.0,
            "#2A5236" if i % 3 == 0 else ("#3D6E48" if i % 2 else "#588C5A"),
            a=0.88,
        )
    c.rect("mid_water", 220, 194, 520, 38, grad=lin_grad(220, 194, 220, 232, "#385E3E", "#243E2C"))


def _draw_royal_albert_hall(c: PlaceSceneCanvas) -> None:
    # Hero Landmark: Iconic ROYAL ALBERT HALL Venetian red-brick & terracotta rotunda!
    cx = 480.0
    rw = 196.0
    rx0 = cx - rw * 0.5
    top_y = 104.0
    bot_y = 204.0

    # Curved red-brick cylindrical rotunda wall with directional sunlit-left -> plum-shaded-right gradient
    c.rect("mid_landmark", rx0, top_y, rw, bot_y - top_y, grad=lin_grad(rx0, top_y, rx0 + rw, top_y, "#B85240", "#682C26"))
    # Subtle brick weathering texture
    for bi in range(68):
        c.rect("mid_landmark", rx0 + 6 + ((bi * 31) % 182), top_y + 18 + ((bi * 13) % 72), 6.0, 2.0, "#D46E58" if bi % 2 else "#4E1E1A", a=0.34)
    # Iconic cream-terracotta classical mosaic FRIEZE BAND wrapping the upper drum
    c.rect("mid_landmark", rx0 - 3, top_y - 2, rw + 6, 18, grad=lin_grad(rx0, top_y, rx0 + rw, top_y, "#F4E8CE", "#C6B494"))
    c.rect("mid_landmark", rx0 - 4, top_y - 5, rw + 8, 3.8, "#FAF4E6")
    c.rect("mid_landmark", rx0 - 3, top_y + 15.5, rw + 6, 3.2, "#E8D8B8")
    # Decorative classical gold-and-terracotta relief panels along frieze
    for fi in range(13):
        fx_r = rx0 + 6 + fi * 14.5
        c.rect("mid_landmark", fx_r, top_y + 3, 9.5, 9.5, "#B88450" if fi % 2 else "#8E5242", a=0.72)
        c.ellipse("mid_landmark", fx_r + 4.75, top_y + 7.5, 2.4, 2.8, "#FAF2DC", a=0.78)
    # Terracotta upper parapet balustrade
    for bi_p in range(28):
        c.rect("mid_landmark", rx0 + 2 + bi_p * 7.0, top_y - 9.5, 3.0, 4.8, "#EAE0CC")

    # Stacked arched classical window tiers across the rotunda curve
    for row_i, wy_a in enumerate((top_y + 26, top_y + 52)):
        for wi in range(11):
            wx_a = rx0 + 8 + wi * 17.0
            c.rect("mid_landmark", wx_a, wy_a, 10.2, 18.0, "#2A2E38", rx=3.2)
            c.rect("mid_landmark", wx_a - 1.2, wy_a + 16.5, 12.6, 2.2, "#EFE2C8")
            if (wi + row_i) % 2 == 0 or wi in (4, 5, 6):
                c.rect("lit_night", wx_a + 1.1, wy_a + 1.4, 8.0, 15.2, "#FFE29C", a=0.76, rx=2.4)
            c.rect("mid_landmark", wx_a + 4.6, wy_a + 1, 1.0, 16, "#C8B89A", a=0.72)

    # Grand curved entrance portico pavilion protruding at center-base
    c.rect("mid_landmark", cx - 32, bot_y - 34, 64, 34, grad=lin_grad(cx - 32, bot_y - 34, cx + 32, bot_y - 34, "#EFE2C8", "#BFAEA0"))
    c.rect("mid_landmark", cx - 34, bot_y - 37, 68, 3.5, "#FAF5EA")
    for ci in range(4):
        ax_p = cx - 26 + ci * 14.5
        c.path("mid_landmark", f"M{ax_p},{bot_y}L{ax_p},{bot_y - 20}Q{ax_p + 5.2},{bot_y - 28},{ax_p + 10.4},{bot_y - 20}L{ax_p + 10.4},{bot_y}Z", "#2C2422")
        c.rect("lit_night", ax_p + 1.4, bot_y - 20, 7.6, 18, "#FFD888", a=0.80)

    # Iconic soaring ribbed iron-and-glass elliptical DOME glowing softly at Blue Hour!
    dome_top = 48.0
    c.path(
        "mid_landmark",
        f"M{rx0 + 4},{top_y - 8}Q{rx0 + 8},{dome_top + 6},{cx},{dome_top}Q{rx0 + rw - 8},{dome_top + 6},{rx0 + rw - 4},{top_y - 8}Z",
        grad=lin_grad(rx0, dome_top, rx0 + rw, top_y - 8, "#C6D2D8", "#5E7280"),
    )
    # Warm golden interior concert-hall glow radiating softly through glass dome at night
    c.path(
        "lit_night",
        f"M{rx0 + 18},{top_y - 10}Q{rx0 + 22},{dome_top + 12},{cx},{dome_top + 6}Q{rx0 + rw - 22},{dome_top + 12},{rx0 + rw - 18},{top_y - 10}Z",
        "#FFE4A2",
        a=0.38,
    )
    # Sculpted curved iron dome ribs
    for rib_f in (-0.75, -0.50, -0.25, 0.0, 0.25, 0.50, 0.75):
        bx_r = cx + rib_f * (rw * 0.44)
        mx_r = cx + rib_f * (rw * 0.24)
        c.path("mid_landmark", f"M{_r(bx_r)},{top_y - 8}Q{_r(mx_r)},{dome_top + 14},{cx},{dome_top}L{cx + 1.5},{dome_top}Q{_r(mx_r + 1.6)},{dome_top + 14},{_r(bx_r + 1.8)},{top_y - 8}Z", "#42505A", a=0.68)
    # Gilded cupola lantern perched at apex of Royal Albert Hall dome
    c.rect("mid_landmark", cx - 10, dome_top - 10, 20, 11, "#EFE2C8")
    c.rect("lit_night", cx - 6.8, dome_top - 8, 13.6, 7.5, "#FFF2C0", a=0.90)
    c.glow_halo(cx, dome_top - 4, 18, "#FFE6A2", "#E89A50", 0.30)
    c.poly("mid_landmark", [(cx - 11.5, dome_top - 10), (cx, dome_top - 22), (cx + 11.5, dome_top - 10)], "#B89452")
    c.rect("mid_landmark", cx - 0.8, dome_top - 30, 1.6, 9, "#E8C468")


def _draw_kensington_terraces(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT: South Kensington Immaculate White-Stucco Mansion + French Patisserie (x=6..218)
    lx, lw, ltop = 6.0, 212.0, 74.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#FAF5EC", "#DDD4C4"))
    for fi in range(52):
        c.rect("mid_architecture", lx + 6 + ((fi * 29) % 198), ltop + 10 + ((fi * 17) % 124), 4.0, 1.3, "#FFFFFF" if fi % 2 else "#B4AA98", a=0.28)
    c.poly("mid_architecture", [(lx - 2, ltop), (lx + 12, ltop - 22), (lx + lw - 12, ltop - 22), (lx + lw + 2, ltop)], grad=lin_grad(lx, ltop - 22, lx, ltop, "#505C6C", "#303844"))
    for dx_m in (lx + 38, lx + 100, lx + 162):
        c.rect("mid_architecture", dx_m + 2, ltop - 12, 16, 12, "#24303C")
        c.rect("lit_night", dx_m + 3.2, ltop - 11, 13.6, 10, "#FFE29C", a=0.76)
        c.poly("mid_architecture", [(dx_m, ltop - 12), (dx_m + 10, ltop - 20), (dx_m + 20, ltop - 12)], "#F6F0E4")
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#FFFFFF", "#FFFDF8", "#B4AA98")
    for wy_l in (ltop + 16, ltop + 56):
        for wx_l in (lx + 20, lx + 86, lx + 150):
            c.rect("mid_architecture", wx_l - 2, wy_l - 2, 40, 32, "#FFFFFF")
            c.rect("mid_architecture", wx_l, wy_l, 36, 28, "#22303C")
            c.rect("lit_night", wx_l + 1.4, wy_l + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_l + 17.2, wy_l, 1.5, 28, "#362822")
                c.rect(ln, wx_l, wy_l + 13, 36, 1.3, "#362822")
        # Ornate black wrought-iron Kensington balcony railing
        c.rect("mid_architecture", lx + 12, wy_l + 22, lw - 24, 1.6, "#1E2428")
        c.rect("mid_architecture", lx + 12, wy_l + 30, lw - 24, 2.0, "#1E2428")
        for bi_r in range(0, int(lw - 26), 8):
            c.rect("mid_architecture", lx + 14 + bi_r, wy_l + 22, 1.2, 8.5, "#1E2428")
    # Street-level Patisserie frontage with classic cream-and-plum striped awning
    c.rect("mid_architecture", lx + 8, gy - 58, lw - 16, 58, "#4A2A3E")
    c.rect("mid_architecture", lx + 14, gy - 50, lw - 28, 36, "#584234")
    c.rect("lit_night", lx + 14, gy - 50, lw - 28, 36, "#FFD888", a=0.80)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#361E2C" if ln == "mid_architecture" else "#1E1618")
        for pi_c, pcol in enumerate(["#E898A8", "#F4D498", "#D66878", "#FAF2E2"]):
            c.ellipse(ln, lx + 32 + pi_c * 22, gy - 22, 6.2, 3.8, pcol)
        c.rect(ln, lx + 142, gy - 46, 30, 32, "#361E2C")
        c.rect(ln, lx + 148, gy - 42, 18, 16, "#FFE6A4", a=0.88)
    for lp_x in (lx + 40, lx + 86, lx + 124):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 4, gy - 72, lw - 8, 14, 10, "#5E324C", "#FAF4EA", "#1C141A")

    # RIGHT: Warm Terracotta Albertopolis Mansion & Navy Bookshop (x=742..954)
    rx, rw, rtop = 742.0, 212.0, 76.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#C48E62", "#8E6042"))
    for bi in range(64):
        c.rect("mid_architecture", rx + 6 + ((bi * 29) % 198), rtop + 8 + ((bi * 13) % 74), 6.2, 2.2, "#DCA67A" if bi % 2 else "#724A32", a=0.34)
    c.poly("mid_architecture", [(rx - 2, rtop), (rx + 12, rtop - 22), (rx + rw - 12, rtop - 22), (rx + rw + 2, rtop)], grad=lin_grad(rx, rtop - 22, rx, rtop, "#4E5E6C", "#2E3A46"))
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#F4E8D2", "#FFFDF4", "#7C624A")
    for wy_r in (rtop + 16, rtop + 56):
        for wx_r in (rx + 20, rx + 86, rx + 150):
            c.rect("mid_architecture", wx_r - 2, wy_r - 2, 40, 32, "#F4E8D2")
            c.rect("mid_architecture", wx_r, wy_r, 36, 28, "#22303C")
            c.rect("lit_night", wx_r + 1.4, wy_r + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_r + 17.2, wy_r, 1.5, 28, "#362822")
                c.rect(ln, wx_r, wy_r + 13, 36, 1.3, "#362822")
    # Classic navy Bookshop bay
    c.rect("mid_architecture", rx + 8, gy - 58, rw - 16, 58, "#1F3654")
    c.rect("mid_architecture", rx + 14, gy - 50, rw - 28, 36, "#544032")
    c.rect("lit_night", rx + 14, gy - 50, rw - 28, 36, "#FFD888", a=0.80)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#162840" if ln == "mid_architecture" else "#1E1818")
        for bi in range(10):
            c.rect(ln, rx + 22 + bi * 10.6, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C8483E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
        c.rect(ln, rx + 142, gy - 46, 30, 32, "#162840")
        c.rect(ln, rx + 148, gy - 42, 18, 16, "#FFE6A4", a=0.88)
    for lp_x in (rx + 40, rx + 86, rx + 124):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 4, gy - 72, rw - 8, 14, 10, "#1F3654", "#FAF4EA", "#141B26")


def _draw_railings_cab_and_walk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Clipped Kensington Gardens boxwood hedges behind gilded-tip wrought-iron railings
    c.rect("near_street", 218, gy - 20, 524, 20, "#2E5838")
    c.rect("near_street", 218, gy - 22, 524, 3.5, "#4E8254")
    # Black wrought-iron spear-tip garden railings framing the Royal Albert Hall entrance
    for gx_r in range(224, 738, 10):
        if 442 <= gx_r <= 518:
            continue
        c.rect("near_street", gx_r, gy - 28, 1.6, 28, "#1E2226")
        c.poly("near_street", [(gx_r - 1.4, gy - 28), (gx_r + 0.8, gy - 33), (gx_r + 3.0, gy - 28)], "#D8B058")
    for rx_r, rw_r in [(218, 224), (518, 224)]:
        c.rect("near_street", rx_r, gy - 24, rw_r, 1.8, "#1E2226")
        c.rect("near_street", rx_r, gy - 6, rw_r, 2.2, "#1E2226")

    # Classic iconic curved BLACK LONDON CAB parked beside Kensington kerb (x=326..396)
    cx_t, cy_t = 324.0, gy - 28.0
    c.path("near_street", f"M{cx_t},{cy_t + 22}L{cx_t + 4},{cy_t + 10}Q{cx_t + 16},{cy_t + 8},{cx_t + 20},{cy_t}L{cx_t + 54},{cy_t}Q{cx_t + 62},{cy_t + 1},{cx_t + 66},{cy_t + 11}L{cx_t + 72},{cy_t + 14}L{cx_t + 72},{cy_t + 22}Z", "#1D2024")
    c.rect("near_street", cx_t + 22, cy_t + 2.8, 16, 8.2, "#324452", rx=1.4)
    c.rect("near_street", cx_t + 41, cy_t + 2.8, 17, 8.2, "#324452", rx=1.4)
    c.rect("lit_night", cx_t + 23, cy_t + 3.6, 14, 6.6, "#FFE29C", a=0.72, rx=1.0)
    c.rect("lit_night", cx_t + 42, cy_t + 3.6, 15, 6.6, "#FFE29C", a=0.72, rx=1.0)
    # Glowing amber "TAXI" roof light!
    c.rect("near_street", cx_t + 50, cy_t - 3.6, 9.0, 3.6, "#E8A234", rx=1.0)
    c.rect("lit_night", cx_t + 50, cy_t - 3.6, 9.0, 3.6, "#FFD464", a=0.96, rx=1.0)
    c.glow_halo(cx_t + 54.5, cy_t - 2.0, 9, "#FFD464", "#EA9240", 0.28)
    for wh_x in (cx_t + 15, cx_t + 57):
        c.ellipse("near_street", wh_x, cy_t + 22, 6.4, 6.4, "#14161A")
        c.ellipse("near_street", wh_x, cy_t + 22, 3.2, 3.2, "#C6C2BA")
    # Headlight glow cone facing right
    c.ellipse("lit_night", cx_t + 71.5, cy_t + 15.5, 2.0, 2.0, "#FFF6C8", a=0.95)
    c.poly("lit_night", [(cx_t + 72, cy_t + 14), (cx_t + 106, cy_t + 9), (cx_t + 106, cy_t + 22), (cx_t + 72, cy_t + 18)], "#FFE8A8", a=0.18)

    # Sculpted Hyde Park autumn plane & elm trees positioned cleanly clear of windows!
    c.botanical_tree(246, gy, 114, 24, 19, "#2A563C", "#488454", "#76B672", "#A8DC96", seed=19)
    c.botanical_tree(716, gy, 116, 24, 19, "#7C6220", "#AE8C32", "#DAB64C", "#F6DC80", seed=33)

    # Ornate Kensington Victorian street lamps casting golden pools
    for lx in (428, 532, 636):
        c.rect("near_street", lx - 1.6, 152, 3.2, gy - 152, "#1E262A")
        c.poly("near_street", [(lx - 4.4, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.4, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#1E262A")
        c.ellipse("lit_night", lx, 148, 4.2, 4.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 154), (lx + 7, 154), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)

    # Hand-laid Portland Yorkstone promenade slabs
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B4AEA4", "#767068"))
    stone_cols = ["#C2BCB2", "#9E9890", "#D0CABF", "#8A847C"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 30 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F6F0E4", a=0.24)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6F0E6" if i % 2 else "#3E3A36", a=0.20)


def build_kensington() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/london/kensington",
        "Kensington",
        "Royal Albert Hall · White Stucco · London Cab · Hyde Park",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_hyde_park(c)
    _draw_royal_albert_hall(c)
    _draw_kensington_terraces(c)
    _draw_railings_cab_and_walk(c)
    return c.to_scene_dict()
