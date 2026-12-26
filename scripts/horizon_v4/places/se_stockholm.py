"""#146 Sweden · Stockholm — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Gamla Stan, Stadshuset & Riddarfjärden (shard-04):
  - Luminous Nordic golden-peach & slate-cobalt twilight sky, cirrus & 36 stars
  - Iconic Gamla Stan Old Town waterfront skyline: warm saffron-yellow, coral-
    terracotta, burnt-ochre, sage & cream stepped/pitched Nordic merchant gables
  - Towering red-brick STOCKHOLM CITY HALL (*Stadshuset*) square spire crowned
    by the unmistakable golden copper cupola & THREE CROWNS (*Tre Kronor*)
    finial, paired with Riddarholmen Church's openwork cast-iron Gothic spire!
  - Mirror-calm Riddarfjärden / Lake Mälaren water reflecting Gamla Stan glow &
    classic white-and-navy Stockholm Djurgårdsfärjan commuter ferry
  - Flanking Nordic waterfront townhouses, wrought-iron harbour railings,
    coiled-rope bollards, vintage Stockholm globe lamps & granite quay pavers
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_riddarfjarden(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#162A4C", "#F2AA80", 0.0, 0.96))
    c.rect("sky_haze", 0, 50, PLACE_VB_W, 146, grad=lin_grad(0, 50, 0, 196, "#646E94", "#FCE4BA", 0.0, 0.38))
    c.ellipse("sky_haze", 480, 128, 266, 108, grad=rad_grad(480, 128, 266, "#FFF4DA", "#DE8862", 0.48, 0.0))
    c.cirrus_streak(186, 22, 188, 3.0, "#FFEAD2", 0.28)
    c.cirrus_streak(738, 18, 186, 3.0, "#ECCCE0", 0.24)
    c.cumulus_bank(304, 42, 152, 13, "#545E84", "#C88890", "#FFE4BA", a=0.38, seed=71)
    c.cumulus_bank(678, 38, 166, 14, "#4A5278", "#BC7E86", "#FCD8B2", a=0.38, seed=89)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(36):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Mirror-calm Riddarfjärden water reflecting warm Gamla Stan saffron & coral gables
    c.rect("mid_water", 0, 178, PLACE_VB_W, 54, grad=lin_grad(0, 178, 0, 232, "#1D4A62", "#0E2838"))
    ref_cols = ["#D89A3E", "#C65E46", "#E2B86E", "#A44638", "#D4864E", "#8A3E36", "#E4CE9C"]
    for ri in range(11):
        c.rect("mid_water", 190 + ri * 54, 184, 48, 34, ref_cols[ri % len(ref_cols)], a=0.22)
    for gi in range(112):
        gx_w = 16 + ((gi * 53 + (gi // 7) * 19) % 928)
        gy_w = 182 + ((gi * 7) % 46)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#D8E8EE" if gi % 2 else "#FFE09E", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFD47E", a=0.32)


def _gamla_stan_house(
    c: PlaceSceneCanvas,
    layer: str,
    x: float,
    w: float,
    top_y: float,
    bot_y: float,
    hi: str,
    lo: str,
    roof: str,
    style: str,
    seed: int,
) -> None:
    cx = x + w * 0.5
    c.rect(layer, x, top_y, w, bot_y - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    for bi in range(22):
        c.rect(layer, x + 5 + ((bi * 17 + seed * 7) % max(6, int(w - 10))), top_y + 8 + ((bi * 13 + seed * 5) % max(8, int(bot_y - top_y - 16))), 4.8, 1.5, "#FFF4E4" if bi % 2 else "#4E2A22", a=0.26)
    if style == "step":
        for sw, sh in [(w + 2, 6), (w * 0.68, 14), (w * 0.36, 22)]:
            c.rect(layer, cx - sw * 0.5, top_y - sh, sw, 9.0, hi)
            c.rect(layer, cx - sw * 0.5 - 0.5, top_y - sh - 1.5, sw + 1.0, 2.0, "#FAF6EE")
    else:
        c.poly(layer, [(x - 2, top_y), (cx, top_y - 24), (x + w + 2, top_y)], roof)
        c.rect(layer, cx - 5, top_y - 16, 10, 12, "#FAF6EE")
        c.rect(layer, cx - 3.5, top_y - 14.5, 7, 9, "#24303C")
    cols = 4 if w >= 140 else (3 if w >= 108 else (2 if w >= 48 else 1))
    win_w = 12.0 if cols >= 2 else 16.0
    gap = (w - cols * win_w) / (cols + 1)
    row_stop = int(bot_y - 78) if bot_y >= PLACE_GROUND_Y - 2 else int(bot_y - 24)
    for row_y in range(int(top_y + 10), row_stop, 26):
        for ci in range(cols):
            wx = x + gap + ci * (win_w + gap)
            c.rect(layer, wx - 1.5, row_y - 1.5, win_w + 3.0, 19.0, "#FAF6EE")
            c.rect(layer, wx, row_y, win_w, 16.0, "#24303C")
            if (ci + seed + row_y) % 4 != 0:
                c.rect("lit_night", wx + 0.8, row_y + 0.8, win_w - 1.6, 14.4, "#FFE29C", a=0.80)
                c.rect("lit_night", wx + win_w * 0.5 - 0.5, row_y, 1.0, 16.0, "#FAF6EE", a=0.86)
            c.rect(layer, wx + win_w * 0.5 - 0.5, row_y, 1.0, 16.0, "#FAF6EE")


def _draw_stockholm_skyline_and_quay(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO LANDMARK 1: Red-brick STOCKHOLM CITY HALL (Stadshuset) tower & THREE CROWNS!
    stx = 278.0
    c.rect("mid_landmark", stx, 48, 30, 134, grad=lin_grad(stx, 48, stx + 30, 48, "#B84E3E", "#84322A"))
    for bi in range(44):
        c.rect("mid_landmark", stx + 4 + ((bi * 11) % 22), 54 + ((bi * 9) % 108), 4.6, 1.5, "#DE7A64" if bi % 2 else "#5E2018", a=0.34)
    for sy_w in (74, 102, 130):
        c.rect("mid_landmark", stx + 12.5, sy_w, 5.0, 10.0, "#2B2628", rx=1.8)
        c.rect("lit_night", stx + 13.3, sy_w + 0.8, 3.4, 8.4, "#FFE29C", a=0.80)
    # Iconic arched copper-green & gilded Tre Kronor bell-lantern crown!
    c.rect("mid_landmark", stx - 2, 44, 34, 5.0, "#FAF4EA")
    c.rect("mid_landmark", stx + 4, 28, 22, 16, "#2E6A60")
    for ox_s in (stx + 8, stx + 17):
        c.rect("mid_landmark", ox_s, 32, 4.4, 9.0, "#1E2E34")
        c.rect("lit_night", ox_s + 0.6, 32.8, 3.2, 7.4, "#FFE49C", a=0.86)
    c.path("mid_landmark", f"M{stx + 3},28Q{stx + 15},{16},{stx + 27},28Z", "#E8BC4E")
    c.rect("mid_landmark", stx + 14.2, 10, 1.6, 10, "#E8BC4E")
    # Three Golden Crowns (Tre Kronor) gleaming at summit!
    for cr_x, cr_y in [(stx + 11.5, 11), (stx + 18.5, 11), (stx + 15.0, 8.2)]:
        c.ellipse("mid_landmark", cr_x, cr_y, 2.0, 1.8, "#F8D258")

    # HERO LANDMARK 2: Riddarholmen Church openwork cast-iron Gothic spire!
    rhx = 648.0
    c.rect("mid_landmark", rhx - 10, 88, 20, 94, "#B85C42")
    c.poly("mid_landmark", [(rhx - 10, 88), (rhx, 18), (rhx + 10, 88)], "#3A3E46")
    for wy_r in (34, 48, 62, 74):
        c.rect("mid_landmark", rhx - 3.5 + (wy_r - 34) * 0.04, wy_r, 7.0 - (wy_r - 34) * 0.08, 3.6, "#F2AA80", a=0.45)

    # Warm colorful Gamla Stan (Old Town) waterfront gable row spanning center island!
    houses = [
        (312, 52, 102, "#E8B64C", "#B48630", "#383E46", "step", 1),
        (366, 56, 112, "#C85A42", "#8E382A", "#3A4248", "gable", 2),
        (424, 50, 98, "#EAE0CC", "#BEB29E", "#8A3E2C", "step", 3),
        (476, 56, 108, "#DF8A52", "#A85E36", "#363E46", "gable", 4),
        (534, 54, 104, "#C24A3E", "#882E26", "#3A4248", "step", 5),
        (590, 50, 114, "#E2C066", "#B09042", "#383E46", "gable", 6),
        (666, 52, 106, "#9A423A", "#6A2A24", "#363E46", "step", 7),
        (720, 48, 110, "#DC985E", "#A66A3E", "#3A4248", "gable", 8),
    ]
    for hx, hw, htop, hi, lo, rf, sty, sd in houses:
        _gamla_stan_house(c, "mid_landmark", hx, hw, htop, 182, hi, lo, rf, sty, sd)

    # Flanking end waterfront Nordic townhouses framing edges
    _gamla_stan_house(c, "mid_architecture", 6, 118, 76, gy, "#C85A42", "#8E382A", "#383E46", "step", 11)
    _gamla_stan_house(c, "mid_architecture", 126, 98, 84, gy, "#E8B64C", "#B28630", "#3A4248", "gable", 12)
    _gamla_stan_house(c, "mid_architecture", 774, 178, 78, gy, "#D88254", "#9E5636", "#383E46", "step", 13)
    for bx, bw, awc in [(12, 106, "#1E4B68"), (132, 86, "#8A2E34"), (784, 158, "#28564A")]:
        c.scalloped_awning("mid_architecture", bx, gy - 62, bw, 13, 8, awc, "#FAF4EA", "#1E1416")
        c.rect("mid_architecture", bx + 6, gy - 49, bw - 12, 49, "#2C2420")
        c.rect("lit_night", bx + 12, gy - 42, bw - 24, 32, "#FFD888", a=0.82)

    # Classic white-and-navy Stockholm DJURGÅRDSFÄRJAN commuter ferry!
    fx_s = 480.0
    c.rect("near_street", 226, 182, 546, 26, "#1B465E", a=0.88)
    for gi in range(36):
        c.rect("near_street", 236 + ((gi * 49) % 524), 186 + ((gi * 5) % 18), 14 + (gi % 3) * 5, 1.2, "#D8E8EE" if gi % 2 else "#FFE09E", a=0.34)
    c.poly("near_street", [(fx_s - 48, 198), (fx_s + 50, 198), (fx_s + 42, 208), (fx_s - 40, 208)], "#1E3A5E")
    c.rect("near_street", fx_s - 38, 186, 78, 12, "#FAF6EE", rx=2.2)
    c.rect("near_street", fx_s - 18, 178, 36, 9, "#FAF6EE", rx=1.8)
    for wi_f in range(5):
        wx_s = fx_s - 32 + wi_f * 13.5
        c.rect("near_street", wx_s, 189.5, 10.0, 4.8, "#263642")
        c.rect("lit_night", wx_s + 0.6, 190.1, 8.8, 3.6, "#FFE49C", a=0.88)
    c.rect("near_street", fx_s - 4, 172, 2.2, 6.2, "#C83E3A")

    # Granite Skeppsbron quay edge, iron railings, bollards & Stockholm globe lamps
    c.rect("near_street", 226, gy - 22, 546, 22, "#7C7E82")
    c.rect("near_street", 224, gy - 25, 550, 3.6, "#D8D6D0")
    c.rect("near_street", 226, gy - 40, 546, 2.0, "#1E2E34")
    for rx_i in range(232, 768, 16):
        c.rect("near_street", rx_i, gy - 40, 1.8, 15, "#1E2E34")
    for lx_a in (296, 392, 568, 664):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 46, "#1E2E34")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_a - 5, gy - 68), (lx_a + 5, gy - 68), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Cool Nordic granite Skeppsbron cobblestone quay pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8E9094", "#585A60"))
    stone_cols = ["#9EA0A4", "#7C7E82", "#ACAEB2", "#6E7074"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#F2F4F8", a=0.20)
            x_cur += w
            idx += 1
    for i in range(420):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F2F4F8" if i % 2 else "#34363C", a=0.20)


def build_stockholm() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "se/stockholm",
        "Stockholm",
        "Gamla Stan · Stadshuset Three Crowns · Riddarholmen · Djurgårdsfärjan",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_riddarfjarden(c)
    _draw_stockholm_skyline_and_quay(c)
    return c.to_scene_dict()
