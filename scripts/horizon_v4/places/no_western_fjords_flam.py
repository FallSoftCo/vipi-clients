"""#141 Norway · Western Fjords · Flåm — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Flåmsbana Railway & Aurlandsfjord (shard-04):
  - Luminous Nordic twilight sky (deep slate-blue -> peach-rose valley glow),
    wispy drifting cirrus, crescent moon & 36 stars
  - Towering steep emerald-and-slate Aurlandsfjord mountain walls with organic
    snow-drift ridges, faceted granite strata & twin cascading waterfall wisps
  - Hero icon: Classic dark forest-green & cream-striped FLÅMSBANA vintage
    mountain railway train (locomotive w/ glowing headlamp + 3 wooden coaches)
    gliding across a stone-arch embankment overlooking mirror-calm fjord water!
  - Heritage crimson-and-ochre wooden FLÅM STASJON station building with white
    fascia trim, hanging backlit station clock & glowing waiting-room windows
  - Sculpted drooping Nordic spruces, wooden pier w/ moored red rowboat,
    purple fireweed blooms, stacked suitcases & weathered timber quay platform
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _nordic_spruce(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float) -> None:
    c.rect(layer, x - 1.5, base_y - 9, 3.0, 9, "#4A3628")
    for ti in range(5):
        frac = ti / 5.0
        ty = base_y - 9 - frac * (h - 13)
        tw = w * (1.0 - frac * 0.70)
        th = (h / 5.0) * 1.45
        c.path(
            layer,
            f"M{_r(x)},{_r(ty - th)}Q{_r(x - tw * 0.6)},{_r(ty - th * 0.3)},{_r(x - tw)},{_r(ty)}"
            f"Q{_r(x)},{_r(ty - th * 0.14)},{_r(x + tw)},{_r(ty)}"
            f"Q{_r(x + tw * 0.6)},{_r(ty - th * 0.3)},{_r(x)},{_r(ty - th)}Z",
            "#1E3E36" if ti % 2 == 0 else "#284E42",
        )
        c.path(
            layer,
            f"M{_r(x)},{_r(ty - th)}Q{_r(x - tw * 0.5)},{_r(ty - th * 0.3)},{_r(x - tw * 0.86)},{_r(ty - 1)}"
            f"Q{_r(x - tw * 0.2)},{_r(ty - th * 0.22)},{_r(x)},{_r(ty - th * 0.35)}Z",
            "#44725E",
            a=0.50,
        )


def _draw_sky_and_valley(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#162A4A", "#F0AE86", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 144, grad=lin_grad(0, 52, 0, 196, "#547090", "#FCE4BC", 0.0, 0.36))
    c.ellipse("sky_haze", 480, 130, 260, 108, grad=rad_grad(480, 130, 260, "#FFF6DE", "#DA8A66", 0.46, 0.0))
    c.cirrus_streak(180, 24, 188, 3.0, "#FFEAD2", 0.26)
    c.cirrus_streak(736, 20, 186, 3.0, "#E4D4EC", 0.24)
    c.cumulus_bank(310, 44, 152, 13, "#545E80", "#C88890", "#FFE4BA", a=0.38, seed=47)
    c.cumulus_bank(684, 40, 164, 14, "#4A5476", "#BE808A", "#FCD8B2", a=0.38, seed=63)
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

    # Far snow-capped Flåmsdalen peaks rising behind Aurlandsfjord valley notch
    c.poly("far_horizon", [(260, 184), (398, 96), (478, 124), (566, 86), (694, 184)], grad=lin_grad(480, 86, 480, 184, "#8696AE", "#4A6278"))
    c.path("far_horizon", "M398,96Q378,120,398,118Q416,120,428,126L398,96Z", "#F2F5F8", a=0.88)
    c.path("far_horizon", "M566,86Q538,118,566,114Q592,118,602,126L566,86Z", "#F6F9FC", a=0.90)
    for mx_w, my_w, rx_w, ry_w in [(372, 146, 110, 13), (584, 140, 124, 15)]:
        c.ellipse("far_horizon", mx_w, my_w, rx_w, ry_w, "#F0ECE6", a=0.24)

    # Towering left & right lush emerald-granite Aurlandsfjord valley walls
    c.poly("mid_landmark", [(0, 42), (144, 58), (288, 96), (396, 178), (0, 178)], grad=lin_grad(0, 42, 396, 178, "#3B545A", "#263B40"))
    c.poly("mid_landmark", [(960, 46), (822, 60), (674, 98), (564, 178), (960, 178)], grad=lin_grad(960, 46, 564, 178, "#466064", "#283E42"))
    # Organic snow streaks & rocky strata along valley walls
    c.path("mid_landmark", "M16,48Q78,52,138,64Q104,76,58,68Q24,62,16,48Z", "#EDF2F6", a=0.72)
    c.path("mid_landmark", "M826,64Q888,52,944,50Q918,66,872,72Q840,74,826,64Z", "#EEF3F7", a=0.76)
    for fi in range(72):
        lx = 14 + ((fi * 41) % 300)
        ly = 74 + ((fi * 17) % 92)
        if ly > 48 + lx * 0.30:
            c.rect("mid_landmark", lx, ly, 9 + (fi % 4) * 5, 1.8, "#58786C" if fi % 2 else "#1F3034", a=0.38)
        rx = 640 + ((fi * 43) % 300)
        ry = 76 + ((fi * 19) % 90)
        if ry > 50 + (960 - rx) * 0.28:
            c.rect("mid_landmark", rx, ry, 9 + (fi % 4) * 5, 1.8, "#608074" if fi % 2 else "#1F3034", a=0.38)
    # Slender mountain valley cascade on left cliff shelf (clear of Flåm Stasjon roof!)
    c.ellipse("mid_landmark", 38, 92, 6.2, 3.0, "#EEF6FA", a=0.78)
    c.rect("mid_landmark", 34, 92, 8.2, 82, grad=lin_grad(34, 92, 34, 174, "#F6FAFC", "#B2D6E4"), a=0.84)
    for st in range(4):
        c.rect("mid_landmark", 35.4, 98 + st * 18, 5.2, 7.0, "#FFFFFF", a=0.58)
    c.ellipse("mid_landmark", 38, 174, 22, 8, "#EDF5F8", a=0.66)

    # Mirror-calm Aurlandsfjord water reflecting mountains & heritage station lights
    c.rect("mid_water", 0, 176, PLACE_VB_W, 56, grad=lin_grad(0, 176, 0, 232, "#1E5262", "#0F2B38"))
    for gi in range(114):
        gx_w = 14 + ((gi * 53 + (gi // 7) * 19) % 932)
        gy_w = 180 + ((gi * 7) % 48)
        c.rect("mid_water", gx_w, gy_w, 14 + (gi % 4) * 6, 1.2, "#D2EBF0" if gi % 2 else "#96C4C8", a=0.30)
        if gi % 3 == 0:
            c.rect("lit_night", gx_w + 1.0, gy_w, 10 + (gi % 3) * 5, 1.1, "#FFE09E", a=0.22)
    # Classic wooden Norwegian rowboat moored in open fjord water
    rx_b = 708.0
    c.poly("mid_water", [(rx_b - 22, 198), (rx_b + 24, 198), (rx_b + 16, 205), (rx_b - 15, 205)], "#9E342A")
    c.rect("mid_water", rx_b - 20, 196.8, 42, 1.8, "#FAF4E8")
    c.rect("mid_water", rx_b - 2, 194, 4, 3, "#5E3C26")


def _draw_flamsbana_and_station(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Stone-arch railway viaduct embankment with ashlar blocks & voussoirs carrying the Flåmsbana!
    c.rect("mid_landmark", 268, 176, 392, 14, "#8E8A84")
    c.rect("mid_landmark", 268, 174, 392, 2.8, "#C2BCB2")
    for si in range(74):
        c.rect("mid_landmark", 272 + ((si * 29) % 382), 178 + (si % 3) * 3.4, 7.2, 2.2, "#B2ACA2" if si % 2 else "#6E6A64", a=0.45)
    for ax_v in (306, 368, 430, 492, 554, 616):
        c.path("mid_landmark", f"M{ax_v - 28},204L{ax_v - 28},186L{ax_v + 28},186L{ax_v + 28},204Z", "#78746E")
        c.path("mid_landmark", f"M{ax_v - 22},204Q{ax_v},188,{ax_v + 22},204Z", "#1B4656")
        for vi in range(5):
            c.rect("mid_landmark", ax_v - 18 + vi * 8.2, 189 - (2.8 if vi == 2 else (1.4 if vi in (1, 3) else 0)), 4.6, 3.0, "#C4BEB4")
    # Tiny red hillside fjord farmstead cottages nestled on grassy terrace shelves
    for fx_h, fy_h in [(722, 128), (748, 124), (802, 118)]:
        c.ellipse("mid_landmark", fx_h + 6.5, fy_h + 8.5, 14.0, 3.2, "#3E6242")
        c.rect("mid_landmark", fx_h, fy_h, 13, 8.5, "#B4362C")
        c.poly("mid_landmark", [(fx_h - 1.5, fy_h), (fx_h + 6.5, fy_h - 4.5), (fx_h + 14.5, fy_h)], "#383E44")
        c.ellipse("lit_night", fx_h + 6.5, fy_h + 4.2, 1.3, 1.2, "#FFE49C", a=0.86)
    # Dark steel rail, wooden sleepers & overhead catenary line above the Flåmsbana train
    c.rect("mid_landmark", 268, 172.5, 392, 1.8, "#383A3E")
    for sl_x in range(272, 656, 12):
        c.rect("mid_landmark", sl_x, 173.4, 5.2, 1.8, "#4E3A2A")
    c.rect("mid_landmark", 268, 144, 392, 1.0, "#2E3238", a=0.65)
    for px_c in (310, 464, 618):
        c.rect("mid_landmark", px_c, 142, 2.2, 32, "#383C42")
        c.rect("mid_landmark", px_c - 6, 143.5, 14, 1.6, "#383C42")

    # HERO ICON: Forest-green & cream-striped FLÅMSBANA mountain railway train!
    for ci in range(3):
        tx_c = 286 + ci * 86
        c.rect("mid_landmark", tx_c, 152, 80, 20, grad=lin_grad(tx_c, 152, tx_c, 172, "#24543E", "#163628"), rx=2.2)
        c.rect("mid_landmark", tx_c + 1, 162.5, 78, 2.4, "#ECE2C2")
        c.rect("mid_landmark", tx_c - 1, 150, 82, 3.0, "#B8B4AC", rx=1.2)
        c.rect("mid_landmark", tx_c + 80, 164, 6, 3.0, "#28282A")
        for wi in range(5):
            wx_t = tx_c + 6 + wi * 14.5
            c.rect("mid_landmark", wx_t, 155.5, 11.2, 6.2, "#22303A", rx=0.8)
            c.rect("lit_night", wx_t + 0.8, 156.2, 9.6, 4.8, "#FFE49C", a=0.90)
        for wh_x in (tx_c + 14, tx_c + 66):
            c.ellipse("mid_landmark", wh_x, 172.5, 3.4, 3.4, "#24262A")
    # Classic dark-green electric EL-18 style locomotive at front right (x=544..614)!
    lx = 544.0
    c.rect("mid_landmark", lx, 150, 68, 22, grad=lin_grad(lx, 150, lx, 172, "#1E4B38", "#133226"), rx=3.2)
    c.rect("mid_landmark", lx + 1, 162, 66, 2.4, "#F2C94C")
    c.rect("mid_landmark", lx + 4, 148, 56, 2.8, "#A8A49C", rx=1.0)
    # Diamond pantograph touching catenary wire
    c.poly("mid_landmark", [(lx + 24, 148), (lx + 30, 144), (lx + 36, 148)], "#3A3E44")
    c.rect("mid_landmark", lx + 50, 153, 12, 6.5, "#263642", rx=1.0)
    c.rect("lit_night", lx + 51, 154, 10, 4.8, "#FFE8A8", a=0.90)
    # Bright glowing locomotive headlamp cone ahead along rails!
    c.ellipse("lit_night", lx + 67.5, 164, 3.0, 3.0, "#FFF8D4")
    c.glow_halo(lx + 67.5, 164, 14, "#FFF4C2", "#E8B058", 0.42)
    c.poly("lit_night", [(lx + 68, 162), (lx + 116, 154), (lx + 116, 174), (lx + 68, 166)], "#FFF2BE", a=0.16)

    # HERITAGE WOODEN FLÅM STASJON building on left waterfront (mid_architecture)
    sx, sw, sb = 54.0, 198.0, gy - 4
    c.rect("mid_architecture", sx, sb - 68, sw, 68, grad=lin_grad(sx, sb - 68, sx + sw, sb - 68, "#C63E32", "#8E2820"))
    for vx in range(int(sx + 6), int(sx + sw - 4), 8):
        c.rect("mid_architecture", vx, sb - 66, 1.2, 64, "#FFFFFF" if vx % 2 else "#1E1210", a=0.14)
    # Steep Nordic slate gable roof + crisp white bargeboards
    c.poly("mid_architecture", [(sx - 12, sb - 68), (sx + sw * 0.5, sb - 106), (sx + sw + 12, sb - 68)], "#363E46")
    c.poly("mid_architecture", [(sx - 13, sb - 68), (sx + sw * 0.5, sb - 108), (sx + sw + 13, sb - 68), (sx + sw + 13, sb - 64.5), (sx + sw * 0.5, sb - 104.2), (sx - 13, sb - 64.5)], "#FAF6EE")
    # Station platform canopy, ornate timber brackets, wooden waiting bench & cream heritage windows
    c.rect("mid_architecture", sx + 12, sb - 38, sw - 24, 4.5, "#363E46")
    c.rect("mid_architecture", sx + 12, sb - 34, sw - 24, 2.2, "#FAF6EE")
    for br_x in (sx + 24, sx + 64, sx + 132, sx + 172):
        c.rect("mid_architecture", br_x, sb - 33, 2.8, 32, "#FAF6EE")
        c.poly("mid_architecture", [(br_x + 2.8, sb - 33), (br_x + 11, sb - 33), (br_x + 2.8, sb - 24)], "#FAF6EE", a=0.72)
    # Station wooden waiting bench & red railway semaphore signal post
    c.rect("mid_architecture", sx + 28, sb - 11, 34, 2.6, "#7A4C2E")
    c.rect("mid_architecture", sx + 28, sb - 18, 34, 3.0, "#7A4C2E")
    c.rect("mid_architecture", sx + 30, sb - 18, 2.0, 18, "#2C2E32")
    c.rect("mid_architecture", sx + 58, sb - 18, 2.0, 18, "#2C2E32")
    # Green-aspect railway signal post beside viaduct entrance
    c.rect("mid_architecture", 662, gy - 54, 2.6, 54, "#363A40")
    c.rect("mid_architecture", 659, gy - 58, 8.6, 14, "#24282C", rx=2.0)
    c.ellipse("lit_night", 663.3, gy - 53.5, 2.0, 2.0, "#5EE49C")
    c.glow_halo(663.3, gy - 53.5, 8, "#6EF0AA", "#2E9C66", 0.34)
    # Flåm Stasjon dark-slate roof shingle texture + hanging flower planters
    for ri in range(32):
        rx_s = sx + 8 + ((ri * 23) % 176)
        ry_s = sb - 94 + ((ri * 7) % 24)
        c.rect("mid_architecture", rx_s, ry_s, 6.0, 1.8, "#4C5862" if ri % 2 else "#262C34", a=0.45)
    for bp_x in (sx + 48, sx + 148):
        c.rect("mid_architecture", bp_x - 5.5, sb - 29, 11, 5.2, "#8C5438")
        c.ellipse("mid_architecture", bp_x - 2.5, sb - 30.5, 3.0, 2.4, "#D64E68")
        c.ellipse("mid_architecture", bp_x + 2.5, sb - 30.5, 3.0, 2.4, "#E8C446")
    for wx_s in (sx + 22, sx + 70, sx + 148):
        c.rect("mid_architecture", wx_s - 2.0, sb - 58, 28, 17, "#FAF6EE")
        c.rect("mid_architecture", wx_s, sb - 56, 24, 13, "#24303C")
        c.rect("lit_night", wx_s + 1.0, sb - 55, 22, 11, "#FFE29C", a=0.86)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, wx_s + 11.4, sb - 56, 1.2, 13, "#FAF6EE")
    # Iconic hanging backlit round Flåm Stasjon clock w/ crisp hands day & night!
    clk_x, clk_y = sx + 118, sb - 52
    c.rect("mid_architecture", clk_x - 1.2, sb - 66, 2.4, 8, "#2A2A2E")
    c.ellipse("mid_architecture", clk_x, clk_y, 7.6, 7.6, "#2A2E34")
    c.ellipse("mid_architecture", clk_x, clk_y, 6.2, 6.2, "#FAF6EE")
    c.ellipse("lit_night", clk_x, clk_y, 5.8, 5.8, "#FFF2C0", a=0.88)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, clk_x - 0.7, clk_y - 4.4, 1.4, 4.6, "#2A2622")
        c.rect(ln, clk_x - 0.7, clk_y - 0.7, 3.8, 1.4, "#2A2622")
    # Station arched waiting-room double door
    c.rect("mid_architecture", sx + 104, sb - 32, 28, 32, "#462A1E")
    c.rect("mid_architecture", sx + 108, sb - 28, 20, 14, "#24303C")
    c.rect("lit_night", sx + 109, sb - 27, 18, 12, "#FFD888", a=0.86)

    # Stacked vintage leather suitcases on station platform + drooping spruces
    for lix, liy, lw, lh, col in [
        (264, gy - 9, 18, 9, "#7C462A"), (267, gy - 16, 12, 7, "#B67C3E"),
        (286, gy - 10, 16, 10, "#385648"),
    ]:
        c.rect("near_street", lix, liy, lw, lh, col, rx=1.4)
        c.rect("near_street", lix + 3, liy, 1.4, lh, "#3A261A", a=0.45)
        c.rect("near_street", lix + lw - 4.4, liy, 1.4, lh, "#3A261A", a=0.45)
    for sx_t, by_t, h_t, w_t in [
        (20, gy - 4, 96, 18), (40, gy - 4, 72, 14),
        (764, gy - 4, 94, 18), (792, gy - 4, 74, 14),
        (856, gy - 4, 88, 17), (892, gy - 4, 102, 20), (928, gy - 4, 70, 14),
    ]:
        _nordic_spruce(c, "near_street", sx_t, by_t, h_t, w_t)
    # Wild Nordic purple fireweed, yellow buttercups & mossy boulders tucked beside station platform
    for fi in range(62):
        px_f = 296 + ((fi * 17 + (fi % 3) * 7) % 462)
        c.rect("near_street", px_f, gy - 7, 1.2, 7, "#3E643A")
        c.ellipse("near_street", px_f + 0.6, gy - 8.2, 1.9, 3.0, "#B85C9E" if fi % 3 == 0 else ("#F2C848" if fi % 3 == 1 else "#E87A96"))
    for bx_r, bw_r, bh_r in [(312, 22, 10), (412, 18, 9), (584, 20, 9), (714, 24, 11), (824, 20, 9)]:
        c.ellipse("near_street", bx_r, gy - 2, bw_r * 0.5, bh_r * 0.5, "#686E74")
        c.ellipse("near_street", bx_r - 2, gy - 4, bw_r * 0.34, bh_r * 0.28, "#8A9298", a=0.55)
        c.ellipse("near_street", bx_r + 3, gy - bh_r * 0.45, 5.0, 2.2, "#5A7848", a=0.65)
    for fi in range(160):
        c.rect("ground_surface", 6 + ((fi * 61) % 948), gy + 2 + ((fi * 23) % 82), 5.6, 1.0, "#463E38" if fi % 2 else "#E8E0D4", a=0.20)
    # Warm vintage Flåm harbor/station globe lanterns flanking platform
    for lx_a in (338, 636, 742):
        c.rect("near_street", lx_a - 2.0, gy - 54, 4.0, 54, "#2B2D30")
        c.rect("near_street", lx_a - 5.2, gy - 58, 10.4, 4.6, "#2B2D30")
        c.rect("lit_night", lx_a - 3.6, gy - 56.6, 7.2, 5.2, "#FFF2C0")
        c.glow_halo(lx_a, gy - 54, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_a - 5, gy - 51), (lx_a + 5, gy - 51), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Weathered silver-driftwood Norwegian station quay boardwalk planks!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#7E7872", "#4E4842"))
    plank_cols = ["#8C847C", "#706862", "#9A9288", "#645C56"]
    for row in range(7):
        ry = gy + 1 + row * 12.5
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 11.2, plank_cols[row % len(plank_cols)], a=0.90)
        c.rect("ground_surface", 0, ry + 1.0, PLACE_VB_W, 1.3, "#F2ECE4", a=0.18)
        for ji in range(14):
            jx = ((ji * 79 + row * 43) % 940) + 10
            c.rect("ground_surface", jx, ry, 1.4, 11.2, "#36302C", a=0.52)
            c.ellipse("ground_surface", jx - 3.6, ry + 3.2, 0.9, 0.9, "#2E2A26", a=0.70)
            c.ellipse("ground_surface", jx - 3.6, ry + 8.0, 0.9, 0.9, "#2E2A26", a=0.70)
    for i in range(420):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 4.2, 0.9, "#F6EFE6" if i % 2 else "#38322E", a=0.18)


def build_flam() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "no/western_fjords/flam",
        "Flåm",
        "Flåmsbana Mountain Railway · Flåm Stasjon · Aurlandsfjord · Fireweed",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_valley(c)
    _draw_flamsbana_and_station(c)
    return c.to_scene_dict()
