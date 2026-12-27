"""#208 Thailand · Chiang Mai — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Doi Suthep Golden Chedi & Yi Peng Lanterns:
  - Luminous northern-Thai mountain twilight shifting deep indigo -> magenta-
    plum -> warm saffron-apricot horizon with drifting cumulus, crescent moon
    & Random(20802) starfield
  - Floating golden YI PENG paper sky lanterns (*khom loi*) drifting softly
    upward over the misty forested ridge of Doi Suthep
  - Distant gleaming golden WAT PHRA THAT DOI SUTHEP mountain chedi crowned
    with a multi-tiered umbrella finial perched atop layered emerald hills
  - Shimmering Ping River & lotus reflection pool framed by flanking teak
    LANNA SALA pavilions with sweeping multi-tiered terracotta roofs, gilded
    chofah sky-tassel finials, hanging silk Lanna tung banners & krathong
    candle floats drifting on the water
  - Curved teak-and-sandstone riverside terrace lined with frangipani trees,
    bamboo torch lanterns, lotus blossoms & golden petals
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_lantern(c: PlaceSceneCanvas, cx: float, cy: float, s: float) -> None:
    # Glowing translucent rice-paper Yi Peng khom loi lantern drifting skyward
    c.glow_halo(cx, cy, 13 * s, "#FFE498", "#E67B28", 0.34)
    c.path(
        "lit_night",
        f"M{_r(cx - 3.6 * s)},{_r(cy - 5.2 * s)}Q{_r(cx)},{_r(cy - 6.8 * s)},{_r(cx + 3.6 * s)},{_r(cy - 5.2 * s)}L{_r(cx + 2.8 * s)},{_r(cy + 4.4 * s)}L{_r(cx - 2.8 * s)},{_r(cy + 4.4 * s)}Z",
        "#FFF0B8",
        a=0.92,
    )
    c.ellipse("lit_night", cx, cy + 3.4 * s, 1.8 * s, 1.6 * s, "#FFAF38", a=0.90)
    # Soft warm daytime hint so Golden Hour also celebrates Yi Peng festival
    c.path(
        "sky_haze",
        f"M{_r(cx - 3.0 * s)},{_r(cy - 4.4 * s)}Q{_r(cx)},{_r(cy - 5.8 * s)},{_r(cx + 3.0 * s)},{_r(cy - 4.4 * s)}L{_r(cx + 2.2 * s)},{_r(cy + 3.8 * s)}L{_r(cx - 2.2 * s)},{_r(cy + 3.8 * s)}Z",
        "#FBE0A8",
        a=0.58,
    )


def _draw_lanna_pavilion(c: PlaceSceneCanvas, x: float, w: float, is_left: bool) -> None:
    gy = c.ground_y
    deck_y = gy - 14
    eave_y = gy - 68
    cx = x + w * 0.5
    # Raised sandstone-and-teak plinth base + front steps
    c.rect("mid_architecture", x + 6, deck_y, w - 12, 14, "#6B5D54")
    c.rect("mid_architecture", x + 2, deck_y - 3.2, w - 4, 3.6, "#8D7968")
    for st_i in range(3):
        c.rect("mid_architecture", cx - 18 + st_i * 2, gy - 4 - st_i * 3.5, 36 - st_i * 4, 3.5, "#9A8876")
    # Carved warm dark-teak pavilion interior & glowing golden sanctuary screen
    c.rect("mid_architecture", x + 18, eave_y + 10, w - 36, deck_y - eave_y - 10, "#38221A")
    c.rect("lit_night", x + 24, eave_y + 16, w - 48, deck_y - eave_y - 18, "#FFD178", a=0.72)
    # Teak carved latticework back mullions & carved horizontal transom frieze
    for ml_x in range(int(x + 34), int(x + w - 28), 16):
        c.rect("mid_architecture", ml_x, eave_y + 16, 1.5, deck_y - eave_y - 18, "#4E3024")
        c.rect("lit_night", ml_x, eave_y + 16, 1.5, deck_y - eave_y - 18, "#44281E", a=0.80)
    # Decorative gilded lotus veranda railing flanking front steps
    for rx_s, rx_e in [(x + 12, cx - 20), (cx + 20, x + w - 12)]:
        c.rect("mid_architecture", rx_s, deck_y - 11, rx_e - rx_s, 1.8, "#5A3828")
        for bx_v in range(int(rx_s + 4), int(rx_e), 9):
            c.rect("mid_architecture", bx_v, deck_y - 11, 1.4, 9.0, "#4A2E20")
            c.ellipse("mid_architecture", bx_v + 0.7, deck_y - 6.5, 1.6, 1.8, "#E0AE42", a=0.72)
    # Ornate teak corner columns w/ gilded Lotus capitals
    for px_c in (x + 14, x + w * 0.34, x + w * 0.66, x + w - 18):
        c.rect("mid_architecture", px_c, eave_y + 8, 4.8, deck_y - eave_y - 8, "#4E2E22")
        c.rect("mid_architecture", px_c - 1.4, eave_y + 8, 7.6, 4.0, "#E0AE42")
        c.rect("mid_architecture", px_c - 1.2, deck_y - 6, 7.2, 4.0, "#C99636")
    # Traditional curved two-tiered sweeping Lanna terracotta roof & gilded bargeboards!
    for tier_i, (tw, ty, th) in enumerate([(w + 26, eave_y - 18, 28), (w - 22, eave_y - 40, 26)]):
        tx0, tx1 = cx - tw * 0.5, cx + tw * 0.5
        c.path(
            "mid_architecture",
            f"M{_r(tx0)},{_r(ty + th)}Q{_r(cx - tw * 0.25)},{_r(ty + th * 0.55)},{_r(cx)},{_r(ty)}Q{_r(cx + tw * 0.25)},{_r(ty + th * 0.55)},{_r(tx1)},{_r(ty + th)}Z",
            grad=lin_grad(tx0, ty, tx1, ty + th, "#BA4830", "#6B241C"),
        )
        # Gilded golden Naga bargeboard trim & sweeping upward chofah apex finials!
        c.path(
            "mid_architecture",
            f"M{_r(tx0 - 4)},{_r(ty + th - 2)}Q{_r(cx - tw * 0.24)},{_r(ty + th * 0.52)},{_r(cx)},{_r(ty - 3)}Q{_r(cx + tw * 0.24)},{_r(ty + th * 0.52)},{_r(tx1 + 4)},{_r(ty + th - 2)}L{_r(tx1)},{_r(ty + th + 2)}Q{_r(cx + tw * 0.24)},{_r(ty + th * 0.58)},{_r(cx)},{_r(ty + 2)}Q{_r(cx - tw * 0.24)},{_r(ty + th * 0.58)},{_r(tx0)},{_r(ty + th + 2)}Z",
            "#EAB646",
        )
        # Sweeping terracotta clay-tile courses & scalloped eave drip tiles
        for ti_r in range(1, 5):
            fy_t = ty + th * (ti_r / 5.0)
            span_t = tw * (0.28 + 0.64 * (ti_r / 5.0))
            c.rect("mid_architecture", cx - span_t * 0.5, fy_t, span_t, 1.0, "#4A1B14", a=0.38)
        for sx_d in range(int(tx0 + 6), int(tx1 - 5), 10):
            c.ellipse("mid_architecture", sx_d, ty + th + 0.8, 3.4, 1.8, "#D49B32" if abs(sx_d - cx) < 14 else "#8D3424")
        # Ornate gilded Lanna gable tympanum diamond medallion on upper tier
        if tier_i == 1:
            c.poly("mid_architecture", [(cx, ty + 8), (cx + 12, ty + 18), (cx, ty + 24), (cx - 12, ty + 18)], "#EAB646", a=0.88)
            c.poly("mid_architecture", [(cx, ty + 11.5), (cx + 6.5, ty + 18), (cx, ty + 21.5), (cx - 6.5, ty + 18)], "#8F2D22")
            c.ellipse("mid_architecture", cx, ty + 17.5, 2.2, 2.2, "#FCE28A")
        # Sweeping golden chofah sky-tassel spire at apex
        if tier_i == 1:
            c.path("mid_architecture", f"M{cx - 2.4},{ty + 2}Q{cx},{ty - 14},{cx + 2.6},{ty - 18}Q{cx + 2.8},{ty - 8},{cx + 2.4},{ty + 2}Z", "#F5CF6A")
    # Decorative hanging silk Lanna tung festival flags beneath eaves
    for fi_t, tcol in enumerate(["#E8A632", "#C93E34", "#2E7B74"]):
        fx = x + (24 + fi_t * 14 if is_left else w - 58 + fi_t * 14)
        c.rect("mid_architecture", fx, eave_y + 10, 6.2, 26.0, tcol, a=0.90)
        c.poly("mid_architecture", [(fx, eave_y + 36), (fx + 3.1, eave_y + 42), (fx + 6.2, eave_y + 36)], "#F2CA58")
        c.rect("mid_architecture", fx + 1.0, eave_y + 14, 4.2, 1.4, "#F7DC88")
        c.rect("mid_architecture", fx + 1.0, eave_y + 22, 4.2, 1.4, "#F7DC88")
    # Warm glowing paper temple lanterns hanging symmetrically along pavilion front
    for lx_s in (x + 30, cx, x + w - 30):
        c.rect("mid_architecture", lx_s - 0.5, eave_y + 9, 1.0, 9.0, "#3A2218")
        c.ellipse("mid_architecture", lx_s, eave_y + 21, 4.2, 5.2, "#F2B644")
        c.ellipse("lit_night", lx_s, eave_y + 21, 3.8, 4.6, "#FFF2B6", a=0.94)
        c.glow_halo(lx_s, eave_y + 21, 14, "#FFE088", "#E6822A", 0.30)
    # Stone guardian lotus urn beside steps
    ux = x + (w - 16 if is_left else 16)
    c.rect("near_street", ux - 5.2, gy - 9.0, 10.4, 9.0, "#8B7D6E")
    c.ellipse("near_street", ux, gy - 12.2, 7.2, 4.6, "#316842")
    for mf in (-3, 0, 3):
        c.ellipse("near_street", ux + mf, gy - 14.0 + abs(mf) * 0.3, 2.0, 1.8, "#F2A034")


def _draw_doi_suthep_chedi(c: PlaceSceneCanvas, cx: float, base_y: float) -> None:
    # Stepped gilded square terrace & iconic flaring golden bell-shaped Lanna chedi!
    c.rect("far_horizon", cx - 24, base_y - 10, 48, 10, "#B88424")
    c.rect("far_horizon", cx - 18, base_y - 18, 36, 8, "#D49B32")
    c.path(
        "far_horizon",
        f"M{cx - 15},{base_y - 18}C{cx - 13},{base_y - 34},{cx - 6},{base_y - 44},{cx - 4},{base_y - 54}L{cx + 4},{base_y - 54}C{cx + 6},{base_y - 44},{cx + 13},{base_y - 34},{cx + 15},{base_y - 18}Z",
        grad=lin_grad(cx - 15, base_y - 54, cx + 15, base_y - 18, "#FCE28A", "#BE8220"),
    )
    # Slender spire & tiered golden chattra umbrella finial
    c.rect("far_horizon", cx - 1.2, base_y - 72, 2.4, 20, "#F9D66A")
    for u_i, uw in enumerate((10, 7.5, 5)):
        c.rect("far_horizon", cx - uw * 0.5, base_y - 62 - u_i * 3.5, uw, 1.5, "#FFF0A6")
    # Soft warm golden sanctuary glow atop Doi Suthep
    c.glow_halo(cx, base_y - 38, 38, "#FFE694", "#D87E24", 0.30)


def _draw_sky_and_chiang_mai(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 34
    # Deep indigo -> magenta-plum -> warm saffron twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#16204C", "#F2A274", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, water_top - 38, grad=lin_grad(0, 42, 0, water_top + 6, "#7A5488", "#FFE6BF", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 122, 162, 162, grad=rad_grad(480, 122, 162, "#FFF6DE", "#E88260", 0.36, 0.0))
    c.cirrus_streak(186, 22, 208, 2.8, "#FCE2D0", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E0D6EE", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#42396A", "#AE7492", "#FFE4C4", a=0.36, seed=208)
    c.cumulus_bank(748, 46, 156, 12, "#3C3362", "#A46B8C", "#FADBC0", a=0.36, seed=39)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(20802)
    for i in range(62):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 58)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Drifting Yi Peng golden paper sky lanterns floating gently above Doi Suthep!
    lanterns = [
        (232, 54, 0.72), (276, 42, 0.95), (322, 68, 0.72), (350, 102, 0.58), (370, 34, 1.10),
        (414, 56, 0.85), (448, 88, 0.62), (456, 26, 0.82), (512, 60, 0.70), (542, 46, 0.92),
        (594, 72, 0.74), (618, 104, 0.58), (636, 36, 1.05), (684, 62, 0.80), (722, 90, 0.68),
        (246, 86, 0.65), (756, 48, 0.66), (298, 22, 0.60),
    ]
    for lx, ly, ls in lanterns:
        _draw_sky_lantern(c, lx, ly, ls)

    # Layered emerald Doi Suthep jungle mountain ridge + atmospheric mist bands
    c.path("far_horizon", f"M140,{water_top + 2}Q270,{water_top - 64},388,{water_top - 52}Q480,{water_top - 82},576,{water_top - 54}Q690,{water_top - 68},820,{water_top + 2}Z", "#2E544C")
    c.rect("far_horizon", 160, water_top - 26, 640, 26, grad=lin_grad(160, water_top - 26, 160, water_top, "#B8A6B8", "#2B4A44", 0.0, 0.45))
    c.path("far_horizon", f"M160,{water_top + 2}Q250,{water_top - 32},346,{water_top - 24}Q480,{water_top - 42},620,{water_top - 26}Q716,{water_top - 36},800,{water_top + 2}Z", "#25493F")
    # Iconic gleaming golden Wat Phra That Doi Suthep + twin side temple roofs on crest!
    for sdx, sdw, sdh in [(-46, 28, 14), (46, 28, 14)]:
        c.rect("far_horizon", 480 + sdx - sdw * 0.5, water_top - 64 - sdh * 0.4, sdw, 8, "#8F3524")
        c.poly("far_horizon", [(480 + sdx - sdw * 0.6, water_top - 64 - sdh * 0.3), (480 + sdx, water_top - 64 - sdh * 1.15), (480 + sdx + sdw * 0.6, water_top - 64 - sdh * 0.3)], "#EAB646")
    # Delicate winding golden Naga stairway climbing forested flank toward chedi
    c.path("far_horizon", f"M446,{water_top - 22}Q466,{water_top - 42},478,{water_top - 65}L482,{water_top - 65}Q470,{water_top - 41},452,{water_top - 22}Z", "#E2B54C", a=0.72)
    _draw_doi_suthep_chedi(c, 480.0, water_top - 66.0)
    # Rich multi-tone dappled rainforest ridge canopy silhouettes
    rng_j = random.Random(20833)
    for ji in range(96):
        jx = 178 + (ji % 48) * 12.6 + rng_j.uniform(-5, 5)
        jy = water_top - rng_j.uniform(4, 48 if 300 < jx < 660 else 28)
        col_j = "#1C3B34" if ji % 3 == 0 else ("#2A5647" if ji % 3 == 1 else "#3D7257")
        c.ellipse("far_horizon", jx, jy, rng_j.uniform(6, 12), rng_j.uniform(4, 7.5), col_j, a=0.82)

    # Shimmering Ping River & lotus reflection pool with floating golden krathongs!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 38, grad=lin_grad(0, water_top, 0, gy + 2, "#193D52", "#2C6B72"))
    c.ellipse("mid_water", 480, water_top + 12, 160, 14, grad=rad_grad(480, water_top + 12, 160, "#FFE4A2", "#205462", 0.40, 0.0))
    rng_w = random.Random(20899)
    for _ in range(28):
        wx_g = rng_w.uniform(180, 780)
        wy_g = water_top + rng_w.uniform(3, 30)
        c.wave_glint("mid_water", wx_g, wy_g, rng_w.uniform(18, 46), 1.3, "#FFF0CC" if abs(wx_g - 480) < 130 else "#98D8D4", 0.38)
    # Floating lotus krathong candle boats drifting softly across Ping River
    for kx, ky in [(268, water_top + 20), (356, water_top + 26), (446, water_top + 18), (528, water_top + 24), (622, water_top + 19), (696, water_top + 27)]:
        c.ellipse("mid_water", kx, ky + 1.5, 7.5, 2.6, "#2D6A46")
        c.ellipse("mid_water", kx, ky, 5.2, 2.2, "#E86C96" if int(kx) % 2 == 0 else "#FAF0D8")
        c.ellipse("lit_night", kx, ky - 2.6, 1.5, 2.4, "#FFF4BA", a=0.95)
        c.glow_halo(kx, ky - 2.6, 10, "#FFD876", "#E67B28", 0.36)
        c.wave_glint("mid_water", kx, ky + 4.5, 10, 1.2, "#FFE69E", 0.42)

    # Flanking carved teak Lanna sala pavilions with gilded chofah finials!
    _draw_lanna_pavilion(c, 12, 186, True)
    _draw_lanna_pavilion(c, 762, 186, False)

    # Lush weeping riverside banyan & bamboo clusters framing valley
    for bx_t, lean_t, seed_t in [(224, 14, 20811), (736, -14, 20812)]:
        tx_b, ty_b = bx_t + lean_t, gy - 82
        c.path("near_street", f"M{bx_t - 4.0},{gy}Q{bx_t + lean_t * 0.4 - 2},{gy - 44},{tx_b - 1.8},{ty_b + 8}L{tx_b + 1.8},{ty_b + 8}Q{bx_t + lean_t * 0.4 + 2},{gy - 44},{bx_t + 4.0},{gy}Z", "#524034")
        for ox, oy, rx, ry, col in [(-18, 2, 15, 8.2, "#24583D"), (18, 2, 15, 8.2, "#306C48"), (-4, -12, 19, 9.2, "#3E7F52"), (8, -4, 16, 8.2, "#306C48"), (0, -20, 13, 7.0, "#5B9C63")]:
            c.ellipse("near_street", tx_b + ox, ty_b + oy, rx, ry, col)
        rng_l = random.Random(seed_t)
        for _ in range(44):
            c.ellipse("near_street", tx_b + rng_l.uniform(-28, 28), ty_b + rng_l.uniform(-24, 8), rng_l.uniform(1.8, 3.2), rng_l.uniform(1.2, 2.0), "#5B9C63" if rng_l.random() < 0.55 else "#26583E", a=0.86)
        # Hanging lantern tucked inside riverside tree
        c.ellipse("lit_night", tx_b + (6 if lean_t > 0 else -6), ty_b + 14, 3.4, 4.2, "#FFF2B2", a=0.90)
        c.glow_halo(tx_b + (6 if lean_t > 0 else -6), ty_b + 14, 12, "#FFE088", "#E6822A", 0.28)

    # Low teak riverside railing & warm Lanna standing lantern posts
    c.rect("near_street", 198, gy - 14, 564, 2.2, "#6E4C34")
    c.rect("near_street", 198, gy - 7.5, 564, 1.5, "#5C3E2A")
    for rx_r in range(214, 756, 30):
        c.rect("near_street", rx_r, gy - 14, 2.2, 14, "#4A3022")
    for lx_p in (296, 392, 568, 664):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#3A261C")
        c.rect("near_street", lx_p - 1.5, gy - 36, 3.0, 32, "#4E3222")
        c.poly("near_street", [(lx_p - 6.0, gy - 38), (lx_p, gy - 44), (lx_p + 6.0, gy - 38)], "#BA8A2E")
        c.ellipse("lit_night", lx_p, gy - 35.5, 3.4, 3.6, "#FFF4BC", a=0.95)
        c.glow_halo(lx_p, gy - 35.5, 14, "#FFD876", "#E67B28", 0.32)

    # Warm teak-plank & sandstone Chiang Mai riverside promenade!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E846C", "#6E5A4A"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 7.5, "#8E7A68", a=0.92)
    for ry in (gy + 20, gy + 38, gy + 58, gy + 76):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#4A382B", a=0.42)
    for r_i, (ry0, ry1) in enumerate([(gy + 7.5, gy + 20), (gy + 20, gy + 38), (gy + 38, gy + 58), (gy + 58, gy + 76), (gy + 76, gy + 88)]):
        off_b = (r_i % 2) * 28
        for sx_p in range(off_b, int(PLACE_VB_W), 56):
            c.rect("ground_surface", sx_p, ry0, 1.1, ry1 - ry0, "#4A382B", a=0.28)
    rng = random.Random(208)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 8, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6E8D8" if gi % 2 else "#38281E", a=0.24)
    # Scattered golden & marigold temple petals
    for _ in range(60):
        c.ellipse("ground_surface", rng.uniform(28, 932), rng.uniform(gy + 5, gy + 54), 2.1, 1.2, "#F2B23E" if rng.random() < 0.65 else "#E26C48", a=0.80)
    for lx_p in (104, 296, 392, 480, 568, 664, 856):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFD880", "#6E5A4A", 0.24, 0.0))


def build_chiang_mai() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "th/chiang_mai",
        "Chiang Mai",
        "Doi Suthep · Yi Peng Lanterns · Lanna Sala · Ping River",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_chiang_mai(c)
    return c.to_scene_dict()
