"""#136 Netherlands · Amsterdam — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Dutch Gabled Canal Row & Bridge (shard-04):
  - Luminous twilight-salmon & Delft-blue Dutch canal sunset sky, drifting
    polder cirrus, cumulus banks, crescent moon & 34 stars
  - Unmistakable leaning narrow Dutch canal houses (*grachtenpanden*) in
    deep canal-green, burgundy-brick, ochre-slate, black-pitch & burnt
    terracotta with distinct step-gables, neck-gables, bell-gables, spout-gables,
    white-mullioned multi-pane windows, hoisting beams & hooks (*hijsbalken*)!
  - Iconic arched historic brick canal bridge with ornate dark-green iron
    railings, vintage Amsterdam globe lamps & glowing cones reflected cleanly
    in the shimmering mirrored canal water!
  - Moored Dutch canal saloon boat/barge passing underneath with warm cabin
    portholes, foreground red-and-black *oma* commuter bicycles chained to the
    bridge railing, terracotta tulip boxes & warm clinker-brick quay pavers
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_canal(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1E3058", "#F4A478", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        50,
        PLACE_VB_W,
        146,
        grad=lin_grad(0, 50, 0, 196, "#C47270", "#FFE2B2", 0.0, 0.38),
    )
    c.ellipse(
        "sky_haze",
        480,
        128,
        262,
        106,
        grad=rad_grad(480, 128, 262, "#FFF4D8", "#DC825C", 0.50, 0.0),
    )
    c.cirrus_streak(186, 22, 188, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(738, 18, 186, 3.0, "#F6C2CE", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#625884", "#D08890", "#FFE4BA", a=0.40, seed=71)
    c.cumulus_bank(678, 38, 166, 14, "#544C7A", "#C27E88", "#FCDAB2", a=0.40, seed=93)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(34):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.82 if i % 2 else 0.46)

    # Distant muted Delft-slate windmill & church spire silhouette above far canal bend
    c.path("far_horizon", "M0,188L0,136L960,136L960,188Z", "#48526A", a=0.40)
    # Distant traditional Dutch windmill rising cleanly above mid ochre spout-gable roofline
    wmx, wmy = 384.0, 62.0
    c.poly("far_horizon", [(wmx - 11, wmy + 42), (wmx - 5.5, wmy), (wmx + 5.5, wmy), (wmx + 11, wmy + 42)], "#585E74", a=0.82)
    c.ellipse("far_horizon", wmx, wmy, 5.5, 4.0, "#646A82", a=0.88)
    for ang_d in [(-22, -20), (22, 20), (-20, 22), (20, -22)]:
        c.poly("far_horizon", [(wmx, wmy), (wmx + ang_d[0], wmy + ang_d[1]), (wmx + ang_d[0] + 2.6, wmy + ang_d[1] - 1.4), (wmx + 2.0, wmy - 1.2)], "#4A4E64", a=0.78)
        c.poly("far_horizon", [(wmx + ang_d[0] * 0.25, wmy + ang_d[1] * 0.25), (wmx + ang_d[0] * 0.95, wmy + ang_d[1] * 0.95), (wmx + ang_d[0] * 0.95 - 4.0, wmy + ang_d[1] * 0.95 + 3.0), (wmx + ang_d[0] * 0.25 - 4.0, wmy + ang_d[1] * 0.25 + 3.0)], "#EAE2D4", a=0.35)

    # Mirrored Amsterdam canal water (Herengacht/Prinsengracht dusk reflection)
    c.rect("mid_water", 0, 178, PLACE_VB_W, 54, grad=lin_grad(0, 178, 0, 232, "#244A5E", "#122634"))
    # Inverted soft colorful reflections of gabled canal houses in calm water!
    ref_cols = ["#6E342E", "#1E463A", "#8A6238", "#2B323A", "#7A3634", "#2E4A5C", "#8E6E46"]
    for ri in range(14):
        rx_c = 224 + ri * 37.5
        c.rect("mid_water", rx_c, 184, 34, 34, ref_cols[ri % len(ref_cols)], a=0.22)
    for gi in range(96):
        gx_w = 18 + ((gi * 53 + (gi // 7) * 19) % 924)
        gy_w = 182 + ((gi * 7) % 44)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#D8E8EE" if gi % 2 else "#FFE09E", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFD47E", a=0.34)


def _dutch_gable(
    c: PlaceSceneCanvas,
    layer: str,
    x: float,
    w: float,
    top_y: float,
    bot_y: float,
    wall_hi: str,
    wall_lo: str,
    trim: str,
    style: str,
    seed: int,
) -> None:
    c.rect(layer, x, top_y, w, bot_y - top_y, grad=lin_grad(x, top_y, x + w, top_y, wall_hi, wall_lo))
    # Subtle weathered Dutch clinker brick texture flecks
    for bi in range(18):
        bx_f = x + 4 + ((bi * 17 + seed * 7) % max(6, int(w - 10)))
        by_f = top_y + 8 + ((bi * 13 + seed * 5) % max(8, int(bot_y - top_y - 14)))
        c.rect(layer, bx_f, by_f, 4.6, 1.5, "#FFF4E8" if bi % 2 else "#26181A", a=0.24)
    # Iconic Dutch gable silhouettes!
    cx = x + w * 0.5
    if style == "step":
        for si, (sw, sh) in enumerate([(w + 2, 6), (w * 0.72, 14), (w * 0.44, 22), (w * 0.22, 28)]):
            c.rect(layer, cx - sw * 0.5, top_y - sh, sw, 9.0, wall_hi)
            c.rect(layer, cx - sw * 0.5 - 0.6, top_y - sh - 1.6, sw + 1.2, 2.2, trim)
    elif style == "bell":
        c.path(
            layer,
            f"M{x - 1},{top_y}Q{x + w * 0.14},{top_y - 10},{x + w * 0.26},{top_y - 20}"
            f"Q{cx},{top_y - 32},{x + w * 0.74},{top_y - 20}"
            f"Q{x + w * 0.86},{top_y - 10},{x + w + 1},{top_y}Z",
            wall_hi,
        )
        c.rect(layer, cx - 7, top_y - 26, 14, 3.0, trim)
    elif style == "neck":
        c.rect(layer, x + w * 0.24, top_y - 24, w * 0.52, 25, wall_hi)
        c.rect(layer, x + w * 0.20, top_y - 27, w * 0.60, 3.6, trim)
        c.ellipse(layer, cx, top_y - 27, w * 0.22, 6.2, trim)
        # Decorative white sandstone neck-gable side volutes (klauwstukken)
        c.poly(layer, [(x + 2, top_y), (x + w * 0.24, top_y - 18), (x + w * 0.24, top_y)], trim)
        c.poly(layer, [(x + w - 2, top_y), (x + w * 0.76, top_y - 18), (x + w * 0.76, top_y)], trim)
    else:  # spout
        c.poly(layer, [(x - 1, top_y), (cx, top_y - 26), (x + w + 1, top_y)], wall_hi)
        c.poly(layer, [(x - 2, top_y), (cx, top_y - 28), (x + w + 2, top_y), (x + w + 2, top_y + 2.4), (cx, top_y - 24.4), (x - 2, top_y + 2.4)], trim)
    # Iconic Amsterdam hoisting beam & iron hook (hijsbalk) jutting beneath peak!
    c.rect(layer, cx - 1.8, top_y - 11, 3.6, 3.6, "#FAF6EE")
    c.rect(layer, cx - 0.8, top_y - 7.5, 1.6, 4.6, "#2A2422")
    # Crisp white-framed tall multi-pane Dutch windows + warm glowing interiors
    cols = 2 if w >= 38 else 1
    win_w = 12.0 if cols == 2 else 16.0
    row_stop = int(bot_y - 78) if bot_y >= PLACE_GROUND_Y - 2 else int(bot_y - 28)
    for row_y in range(int(top_y + 10), row_stop, 26):
        for ci in range(cols):
            wx = (x + 8 + ci * (w - 16 - win_w)) if cols == 2 else (cx - win_w * 0.5)
            c.rect(layer, wx - 1.5, row_y - 1.5, win_w + 3.0, 20.0, trim)
            c.rect(layer, wx, row_y, win_w, 17.0, "#24303C")
            if (ci + seed + row_y) % 5 != 0:
                c.rect("lit_night", wx + 0.8, row_y + 0.8, win_w - 1.6, 15.4, "#FFE29C", a=0.80)
                c.rect("lit_night", wx + win_w * 0.5 - 0.5, row_y, 1.0, 17.0, trim, a=0.86)
                c.rect("lit_night", wx, row_y + 8.0, win_w, 1.0, trim, a=0.86)
            c.rect(layer, wx + win_w * 0.5 - 0.5, row_y, 1.0, 17.0, trim)
            c.rect(layer, wx, row_y + 8.0, win_w, 1.0, trim)


def _draw_canal_houses_and_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic row of tall narrow multicolored Dutch canal houses framing the central canal!
    houses = [
        (222, 46, 86, "#362C2E", "#1F191C", "#FAF6EE", "step", 1),
        (270, 42, 92, "#923E38", "#682824", "#F6EFE2", "bell", 2),
        (314, 48, 82, "#244C40", "#16322A", "#FAF6EE", "neck", 3),
        (364, 40, 96, "#C48A4C", "#8E6030", "#FAF6EE", "spout", 4),
        (406, 46, 84, "#7C3638", "#542224", "#F4ECE0", "step", 5),
        (454, 44, 90, "#2C3E4E", "#1A2834", "#FAF6EE", "neck", 6),
        (500, 46, 86, "#A65A3C", "#763C28", "#FAF6EE", "bell", 7),
        (548, 42, 94, "#26463C", "#162E28", "#F4ECE0", "spout", 8),
        (592, 48, 82, "#883638", "#5C2224", "#FAF6EE", "step", 9),
        (642, 44, 90, "#B88E56", "#886638", "#FAF6EE", "neck", 10),
        (688, 48, 86, "#2E323C", "#1C2026", "#F6EFE2", "bell", 11),
    ]
    for hx, hw, htop, hi, lo, trim, sty, sd in houses:
        _dutch_gable(c, "mid_landmark", hx, hw, htop, 180, hi, lo, trim, sty, sd)

    # Flanking tall foreground Dutch merchant houses framing left & right edges (mid_architecture)
    _dutch_gable(c, "mid_architecture", 6, 102, 70, gy, "#8E3A36", "#602422", "#FAF6EE", "neck", 13)
    _dutch_gable(c, "mid_architecture", 110, 108, 78, gy, "#22463C", "#142E28", "#F6EFE2", "step", 14)
    _dutch_gable(c, "mid_architecture", 742, 106, 76, gy, "#283440", "#182028", "#FAF6EE", "bell", 15)
    _dutch_gable(c, "mid_architecture", 850, 104, 68, gy, "#B67C46", "#82542C", "#FAF6EE", "neck", 16)
    # Cozy street-level café awnings, glowing doors & flower boxes on flanking houses
    for bx, bw, awc in [(12, 90, "#1E4E42"), (116, 96, "#8A2E34"), (748, 94, "#8E5E2E"), (856, 92, "#24425E")]:
        c.rect("mid_architecture", bx + 6, gy - 50, bw - 12, 50, "#2C2220")
        c.rect("lit_night", bx + 12, gy - 44, bw - 24, 34, "#FFD888", a=0.82)
        c.scalloped_awning("mid_architecture", bx, gy - 62, bw, 13, 8, awc, "#FAF4EA", "#1E1416")
        c.rect("mid_architecture", bx + 10, gy - 12, bw - 20, 12, awc)

    # Iconic moored Dutch canal saloon boat gliding behind bridge railing (drawn after houses)

    # HERO FOREGROUND: Arched historic Dutch red-brick canal bridge spanning quay!
    c.rect("near_street", 218, gy - 26, 524, 10, grad=lin_grad(218, gy - 26, 218, gy - 16, "#A65440", "#76382C"))
    c.rect("near_street", 216, gy - 29, 528, 3.6, "#EAE2D2")
    for bi in range(40):
        c.rect("near_street", 224 + bi * 12.8, gy - 24, 9.2, 5.0, "#C06A52" if bi % 2 else "#843E30", a=0.45)
    # Three stone-keyed brick canal bridge arches dropping down to water
    for ax_b in (310, 480, 650):
        c.path("near_street", f"M{ax_b - 68},{gy}L{ax_b - 68},{gy - 18}L{ax_b + 68},{gy - 18}L{ax_b + 68},{gy}Z", "#8C4234")
        c.path("near_street", f"M{ax_b - 58},{gy}Q{ax_b},{gy - 28},{ax_b + 58},{gy}Z", "#162E3C")
        c.path("near_street", f"M{ax_b - 60},{gy}Q{ax_b},{gy - 30},{ax_b + 60},{gy}L{ax_b + 58},{gy}Q{ax_b},{gy - 28},{ax_b - 58},{gy}Z", "#EAE2D2")
    # Dark canal-green wrought-iron bridge railings + tulip flower boxes!
    # Draw moored Dutch canal saloon boat in the water opening right behind the railing!
    bx_s = 480.0
    c.rect("near_street", 218, 180, 524, 24, "#1C3F52", a=0.86)
    for gi in range(28):
        c.rect("near_street", 226 + ((gi * 49) % 508), 183 + ((gi * 5) % 18), 14 + (gi % 3) * 5, 1.2, "#D8E8EE" if gi % 2 else "#FFE09E", a=0.32)
    c.poly("near_street", [(bx_s - 40, 196), (bx_s + 42, 196), (bx_s + 36, 204), (bx_s - 34, 204)], "#162A36")
    c.rect("near_street", bx_s - 30, 186, 62, 10.5, "#F6F0E4", rx=2.0)
    c.rect("near_street", bx_s - 26, 188, 54, 5.4, "#283642")
    c.rect("lit_night", bx_s - 25, 188.6, 52, 4.2, "#FFE29C", a=0.90)
    c.rect("near_street", bx_s - 31, 184.4, 64, 1.8, "#1E4A3E")
    c.rect("near_street", 218, gy - 44, 524, 2.4, "#1C382E")
    for px_r in range(224, 740, 14):
        c.rect("near_street", px_r, gy - 44, 1.8, 16, "#1C382E")
    for fx_b in (284, 396, 564, 676):
        c.rect("near_street", fx_b - 12, gy - 44, 24, 6.2, "#8C5438")
        for ti in range(5):
            c.rect("near_street", fx_b - 9 + ti * 4.5, gy - 49, 1.2, 5.2, "#3E6E3E")
            c.ellipse("near_street", fx_b - 8.4 + ti * 4.5, gy - 50.2, 2.4, 2.8, "#E24456" if ti % 2 == 0 else "#F4B834")
    # Iconic green Amsterdam globe bridge lamps + warm glowing cones at Blue Hour
    for lx_a in (242, 376, 584, 718):
        c.rect("near_street", lx_a - 2.0, gy - 70, 4.0, 42, "#1A322A")
        c.rect("near_street", lx_a - 5.2, gy - 72, 10.4, 2.8, "#1A322A")
        c.ellipse("near_street", lx_a, gy - 77, 5.4, 5.8, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 77, 4.8, 5.2, "#FFF2C4")
        c.glow_halo(lx_a, gy - 77, 24, "#FFE6A2", "#E89242", 0.38)
        c.poly("lit_night", [(lx_a - 6, gy - 72), (lx_a + 6, gy - 72), (lx_a + 32, gy + 26), (lx_a - 32, gy + 26)], "#FFE6A2", a=0.14)

    # Classic Amsterdam commuter bicycles chained to bridge railing!
    for bx_k, fcol in [(328, "#C83E3A"), (626, "#2E6A8E")]:
        c.ellipse("near_street", bx_k - 10, gy - 9, 8.2, 8.2, "#24262A")
        c.ellipse("near_street", bx_k - 10, gy - 9, 5.8, 5.8, "#C8BEB0", a=0.18)
        c.ellipse("near_street", bx_k + 12, gy - 9, 8.2, 8.2, "#24262A")
        c.ellipse("near_street", bx_k + 12, gy - 9, 5.8, 5.8, "#C8BEB0", a=0.18)
        c.poly("near_street", [(bx_k - 10, gy - 9), (bx_k, gy - 19), (bx_k + 9, gy - 19), (bx_k + 12, gy - 9)], fcol, a=0.92)
        c.rect("near_street", bx_k - 3.0, gy - 21, 6.2, 2.2, "#5A3826")
        c.rect("near_street", bx_k + 8.5, gy - 26, 1.8, 8.0, "#24262A")
        c.rect("near_street", bx_k + 6.5, gy - 26.8, 5.8, 1.8, "#24262A")
        # Cute woven front bicycle basket with yellow tulips!
        c.rect("near_street", bx_k + 12, gy - 25, 7.6, 6.0, "#C49258")
        c.ellipse("near_street", bx_k + 14.5, gy - 26.5, 1.8, 2.2, "#E8485A")
        c.ellipse("near_street", bx_k + 17.5, gy - 26.5, 1.8, 2.2, "#F6C83A")

    # Warm Dutch clinker-brick quay paving (klinkers)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8E6E64", "#5A423E"))
    brick_cols = ["#9C7A70", "#7E5E56", "#AA867A", "#6E524A"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 22 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, brick_cols[idx % len(brick_cols)], rx=1.8, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#F8EAE4", a=0.20)
            x_cur += w
            idx += 1
    for i in range(380):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F8EAE4" if i % 2 else "#382422", a=0.20)


def build_amsterdam() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "nl/amsterdam",
        "Amsterdam",
        "Gabled Canal Houses · Brick Bridge · Commuter Bikes · Canal Boat",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_canal(c)
    _draw_canal_houses_and_bridge(c)
    return c.to_scene_dict()
