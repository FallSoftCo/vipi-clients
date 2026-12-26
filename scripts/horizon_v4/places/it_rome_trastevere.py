"""#131 Italy · Rome · Trastevere — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Santa Maria, Ivy Alleys & Trattorias (shard-03):
  - Warm Roman amber-rose dusk sky, cumulus banks, crescent moon & 30 stars
  - Hero centerpiece: Romanesque Santa Maria in Trastevere inspired brick
    belltower (campanile), arched belfry louvers & golden mosaic pediment
    gazing over a cozy medieval piazza fountain
  - Intimate ochre, terracotta & rose stucco Trastevere townhouses draped
    in cascading emerald ivy, fluttering laundry lines strung high between
    windows, louvered shutters & terracotta barrel-tile roofs
  - Warm overhead trattoria festoon string bulbs, checkered-cloth outdoor
    bistro tables, vintage scooter & dark basalt sampietrini cobblestones
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#223056", "#F8AC7A", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        52,
        PLACE_VB_W,
        144,
        grad=lin_grad(0, 52, 0, 196, "#C87066", "#FFE8B6", 0.0, 0.36),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        248,
        104,
        grad=rad_grad(480, 126, 248, "#FFF6DA", "#E0845C", 0.46, 0.0),
    )
    c.cirrus_streak(192, 22, 180, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(736, 18, 186, 3.0, "#F6C2CC", 0.26)
    c.cumulus_bank(312, 42, 148, 13, "#6E5E8A", "#D68A8C", "#FFE4B6", a=0.38, seed=51)
    c.cumulus_bank(674, 38, 162, 14, "#605482", "#C87E84", "#FCDAB0", a=0.38, seed=77)
    mx, my = 862.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(30):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)


def _draw_santa_maria_and_fountain(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    cx = 480.0
    # Warm ochre Santa Maria in Trastevere inspired basilica facade & golden mosaic frieze!
    c.rect("mid_landmark", cx - 104, 118, 208, gy - 118, grad=lin_grad(cx - 104, 118, cx + 104, 118, "#EED4A2", "#BFA06E"))
    for bi in range(60):
        c.rect("mid_landmark", cx - 98 + ((bi * 31) % 194), 124 + ((bi * 13) % 92), 5.6, 1.6, "#FFF6DE" if bi % 2 else "#8C7048", a=0.30)
    # Shimmering Byzantine golden mosaic frieze band across upper church gable
    c.rect("mid_landmark", cx - 96, 126, 192, 16, "#D8A43C")
    c.rect("lit_night", cx - 94, 128, 188, 12, "#FFE074", a=0.58)
    for mi in range(11):
        mx_m = cx - 86 + mi * 17
        c.ellipse("mid_landmark", mx_m, 134, 4.2, 5.2, "#9E5C2E" if mi % 2 else "#2A4C6A", a=0.68)
    c.poly("mid_landmark", [(cx - 108, 118), (cx, 88), (cx + 108, 118)], "#B8563A")
    # Low warm ochre Trastevere courtyard garden wall grounding the piazza flanks
    c.rect("mid_landmark", 218, gy - 32, 524, 32, "#C8A474")
    c.rect("mid_landmark", 216, gy - 35, 528, 4.0, "#EAD4AE")
    # Classic Romanesque square red-brick CAMPANILE belltower grounded solidly to gy!
    tx = 328.0
    c.rect("mid_landmark", tx, 42, 34, gy - 42, grad=lin_grad(tx, 42, tx + 34, 42, "#B85A42", "#7C382A"))
    for bi in range(44):
        c.rect("mid_landmark", tx + 4 + ((bi * 17) % 26), 48 + ((bi * 13) % 116), 5.2, 1.8, "#D47458" if bi % 2 else "#5A241C", a=0.35)
    c.poly("mid_landmark", [(tx - 4, 42), (tx + 17, 26), (tx + 38, 42)], "#8E402E")
    for ly_b in (54, 78):
        for lx_b in (tx + 6, tx + 19):
            c.path("mid_landmark", f"M{lx_b},{ly_b + 16}L{lx_b},{ly_b + 5}Q{lx_b + 4.5},{ly_b},{lx_b + 9},{ly_b + 5}L{lx_b + 9},{ly_b + 16}Z", "#2E2220")
            c.rect("lit_night", lx_b + 1.2, ly_b + 5, 6.6, 10, "#FFD888", a=0.58)
    # Church portico arches & glowing warm timber doors
    for ai in range(5):
        ax = cx - 80 + ai * 36
        c.path("mid_landmark", f"M{ax},{gy}L{ax},{gy - 36}Q{ax + 12},{gy - 50},{ax + 24},{gy - 36}L{ax + 24},{gy}Z", "#382820")
        c.rect("lit_night", ax + 3, gy - 36, 18, 32, "#FFD888", a=0.68)

    # Cozy central Piazza Santa Maria octagonal travertine fountain!
    c.rect("near_street", cx - 36, gy - 12, 72, 12, "#D2C6B2")
    c.rect("near_street", cx - 39, gy - 14.5, 78, 3.2, "#EFE6D4")
    c.rect("near_street", cx - 32, gy - 13.5, 64, 2.8, "#52B8BC")
    c.rect("near_street", cx - 3.6, gy - 30, 7.2, 18, "#C6BAA4")
    c.ellipse("near_street", cx, gy - 26, 13, 3.4, "#DED2BC")
    for dr in (-1, 1):
        c.path("near_street", f"M{cx},{gy - 28}Q{cx + dr * 12},{gy - 38},{cx + dr * 18},{gy - 13}", "#C8EEF2", a=0.68)


def _draw_trastevere_alleys_and_festoon(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for side, bx, bw, btop, w_hi, w_lo, awc in [
        ("L", 6.0, 214.0, 72.0, "#D87C50", "#9E4E34", "#8E2E36"),
        ("R", 740.0, 214.0, 74.0, "#E4B25C", "#AE7E38", "#2C5848"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        for fi in range(60):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 200), btop + 8 + ((fi * 17) % 124), 4.6, 1.4, "#FFF2DC" if fi % 2 else "#5A3022", a=0.28)
        c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.5, "#F4E4C8", "#FFF8EC", "#7C4E36")
        for ti in range(int(bw // 12)):
            c.ellipse("mid_architecture", bx + 6 + ti * 12, btop - 6.5, 6.4, 3.8, "#B8563A" if ti % 2 else "#96402C")
        for wy in (btop + 16, btop + 56):
            for wx in (bx + 26, bx + 92, bx + 158):
                c.rect("mid_architecture", wx - 11, wy, 9.5, 28, "#386452")
                c.rect("mid_architecture", wx + 25.5, wy, 9.5, 28, "#386452")
                for lv in range(4, 24, 5):
                    c.rect("mid_architecture", wx - 10, wy + lv, 7.5, 1.2, "#1E3C30", a=0.58)
                    c.rect("mid_architecture", wx + 26.5, wy + lv, 7.5, 1.2, "#1E3C30", a=0.58)
                c.rect("mid_architecture", wx, wy, 24, 28, "#26323C")
                c.rect("lit_night", wx + 1.2, wy + 1.2, 21.6, 25.6, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 11.4, wy, 1.2, 28, "#FAF4E8")
                    c.rect(ln, wx, wy + 13, 24, 1.2, "#FAF4E8")
        # Cascading emerald ivy & bougainvillea draping across upper cornice band (zero window bleed!)
        for vi in range(18):
            vx_i = bx + 8 + ((vi * 12) % 198)
            vy_i = btop + 3.0 + (vi % 3) * 3.0
            c.ellipse("mid_architecture", vx_i, vy_i, 5.8, 3.6, "#2E623C", a=0.88)
            if vi % 3 == 0:
                c.ellipse("mid_architecture", vx_i + 1.5, vy_i + 1.8, 3.0, 2.4, "#DE4A84", a=0.90)
        c.rect("mid_architecture", bx + 8, gy - 58, bw - 16, 58, "#382622")
        c.rect("mid_architecture", bx + 14, gy - 50, bw - 28, 36, "#584030")
        c.rect("lit_night", bx + 14, gy - 50, bw - 28, 36, "#FFD888", a=0.82)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, awc)
            c.rect(ln, bx + 142, gy - 46, 30, 32, awc)
            c.rect(ln, bx + 148, gy - 42, 18, 16, "#FFE6A4", a=0.88)
        for lp_x in (bx + 40, bx + 86, bx + 124):
            c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 4, gy - 72, bw - 8, 14, 10, awc, "#FAF4EA", "#1E1416")

    # Iconic curved catenary clothesline cord anchored between left & right palazzi + fluttering shirts!
    for si_l in range(28):
        t0, t1 = si_l / 28.0, (si_l + 1) / 28.0
        x0, x1 = 218 + t0 * 524, 218 + t1 * 524
        y0 = 104 + math.sin(t0 * math.pi) * 14.0
        y1 = 104 + math.sin(t1 * math.pi) * 14.0
        c.poly("near_street", [(x0, y0), (x1, y1), (x1, y1 + 1.4), (x0, y0 + 1.4)], "#3B322E", a=0.78)
    for li_c in range(7):
        t = (li_c + 1) / 8.0
        lx_c = 218 + t * 524
        ly_c = 104 + math.sin(t * math.pi) * 14.0
        scol = ["#FAF6EE", "#E68274", "#7AA6C4", "#F2CE6C", "#FAF6EE", "#8EB892", "#FAF6EE"][li_c]
        c.rect("near_street", lx_c - 8, ly_c + 1.0, 16, 18, scol, rx=1.2, a=0.92)
        c.rect("near_street", lx_c - 11.5, ly_c + 1.0, 23, 5.2, scol, rx=1.0, a=0.92)
        c.rect("near_street", lx_c - 5.5, ly_c - 1.5, 2.0, 4.2, "#8E6442")
        c.rect("near_street", lx_c + 3.5, ly_c - 1.5, 2.0, 4.2, "#8E6442")
    # Curved catenary wire supporting warm trattoria festoon string bulbs
    for si_f in range(28):
        t0, t1 = si_f / 28.0, (si_f + 1) / 28.0
        x0, x1 = 220 + t0 * 520, 220 + t1 * 520
        y0 = gy - 58 + math.sin(t0 * math.pi) * 11.0
        y1 = gy - 58 + math.sin(t1 * math.pi) * 11.0
        c.poly("near_street", [(x0, y0), (x1, y1), (x1, y1 + 1.2), (x0, y0 + 1.2)], "#342C28", a=0.68)
    for bi in range(17):
        t = bi / 16.0
        bx_f = 224 + t * 512
        by_f = gy - 58 + math.sin(t * math.pi) * 11.0
        c.ellipse("near_street", bx_f, by_f, 1.8, 1.8, "#FFF2C4")
        c.ellipse("lit_night", bx_f, by_f, 2.2, 2.2, "#FFE498", a=0.94)
        c.glow_halo(bx_f, by_f, 7, "#FFD884", "#E68E40", 0.22)

    # Cozy outdoor trattoria checkered-cloth bistro tables flanking fountain
    for tx_b in (284, 676):
        c.rect("near_street", tx_b - 1.4, gy - 18, 2.8, 18, "#2A2422")
        c.rect("near_street", tx_b - 15, gy - 21, 30, 4.2, "#C83238", rx=1.2)
        c.rect("near_street", tx_b - 12, gy - 21, 6, 4.2, "#FAF6EE")
        c.rect("near_street", tx_b, gy - 21, 6, 4.2, "#FAF6EE")
        c.rect("near_street", tx_b + 10, gy - 21, 5, 4.2, "#FAF6EE")

    # Dark basalt sampietrini cobblestone piazzetta
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#726C6E", "#444046"))
    stone_cols = ["#847E80", "#625C5E", "#948E8E", "#524C50"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 18 + row * 4
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 9
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 6) - 2
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F2EAE4", a=0.22)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6EFE6" if i % 2 else "#2A282C", a=0.20)


def build_trastevere() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "it/rome/trastevere",
        "Trastevere",
        "Santa Maria Belltower · Ivy Alleys · Laundry · Trattoria Lights",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky(c)
    _draw_santa_maria_and_fountain(c)
    _draw_trastevere_alleys_and_festoon(c)
    return c.to_scene_dict()
