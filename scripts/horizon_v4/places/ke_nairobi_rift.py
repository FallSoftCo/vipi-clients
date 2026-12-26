"""#157 Kenya · Great Rift Valley — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Mount Longonot, Soda Lake & Umbrella Acacias (shard-04):
  - Sweeping molten East African savanna sunset sky (deep twilight indigo ->
    magenta-coral -> glowing golden sun disc haze), layered cumulus & stars
  - Hero geology: Iconic stratified volcanic cone of MOUNT LONGONOT rising past
    dramatic terraced Great Rift Valley escarpment walls in atmospheric violet-blue!
  - Shimmering soda LAKE NAIVASHA / NAKURU dotted with unmistakable graceful
    PINK FLAMINGO flocks wading across glassy turquoise-rose shallows!
  - Sculpted iconic flat-topped East African UMBRELLA ACACIA (*Acacia tortilis*)
    silhouettes, wandering Rothschild GIRAFFES & small antelope silhouettes
  - Foreground: Sun-warmed golden savanna grass blades, red Rift laterite trail,
    scattered volcanic basalt boulders & glowing safari timber viewing rail!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _umbrella_acacia(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, span: float) -> None:
    """Iconic flat-topped East African umbrella acacia with forked limbs."""
    ty = base_y - h
    trunk_col = "#36261E"
    c.path(layer, f"M{x - 3.6},{base_y}Q{x - 2.2},{base_y - h * 0.5},{x - 1.8},{ty + 10}L{x + 1.8},{ty + 10}Q{x + 2.4},{base_y - h * 0.5},{x + 3.6},{base_y}Z", trunk_col)
    for dx_l, dy_l in [(-span * 0.62, -6), (-span * 0.24, -11), (span * 0.26, -10), (span * 0.64, -5)]:
        c.path(layer, f"M{x},{ty + 14}Q{x + dx_l * 0.45},{ty + 2},{x + dx_l},{ty + dy_l}L{x + dx_l + 2.0},{ty + dy_l}Q{x + dx_l * 0.45 + 2.0},{ty + 4},{x + 2.0},{ty + 14}Z", trunk_col)
    # Layered flat-bottomed feathered umbrella foliage shelf
    c.path(layer, f"M{x - span},{ty - 4}Q{x - span * 0.86},{ty - 20},{x - span * 0.3},{ty - 22}Q{x},{ty - 27},{x + span * 0.32},{ty - 22}Q{x + span * 0.88},{ty - 19},{x + span},{ty - 4}Z", "#263B28")
    c.path(layer, f"M{x - span * 0.86},{ty - 7}Q{x - span * 0.4},{ty - 20},{x + span * 0.1},{ty - 22}Q{x + span * 0.65},{ty - 19},{x + span * 0.84},{ty - 7}Z", "#425E36", a=0.78)
    c.path(layer, f"M{x - span * 0.56},{ty - 11}Q{x - span * 0.2},{ty - 21},{x + span * 0.28},{ty - 19}Q{x + span * 0.48},{ty - 14},{x + span * 0.46},{ty - 11}Z", "#788E46", a=0.45)


def _giraffe_silhouette(c: PlaceSceneCanvas, layer: str, x: float, y: float, sc: float = 1.0, flip: bool = False) -> None:
    d = -1.0 if flip else 1.0
    col = "#2E1C1A"
    # Slender legs
    for lx in (-4.8, -2.6, 2.2, 4.4):
        c.rect(layer, x + d * lx * sc, y - 16 * sc, 1.3 * sc, 16.5 * sc, col)
    # Angled torso & long graceful neck
    c.poly(layer, [(x - d * 6 * sc, y - 15 * sc), (x + d * 6 * sc, y - 20 * sc), (x + d * 6.5 * sc, y - 13 * sc), (x - d * 5 * sc, y - 12 * sc)], col)
    c.poly(layer, [(x + d * 4 * sc, y - 19 * sc), (x + d * 10 * sc, y - 42 * sc), (x + d * 12.2 * sc, y - 42 * sc), (x + d * 7 * sc, y - 16 * sc)], col)
    # Head & ears
    c.ellipse(layer, x + d * 12.6 * sc, y - 42 * sc, 3.4 * sc, 1.9 * sc, col)
    c.rect(layer, x + d * 9.8 * sc, y - 45.2 * sc, 1.0 * sc, 3.4 * sc, col)
    # Tail
    c.path(layer, f"M{x - d * 5.8 * sc},{y - 14 * sc}L{x - d * 7.8 * sc},{y - 6 * sc}L{x - d * 6.8 * sc},{y - 5.6 * sc}L{x - d * 4.8 * sc},{y - 13 * sc}Z", col)


def _flamingo(c: PlaceSceneCanvas, x: float, y: float, sc: float = 1.0) -> None:
    c.ellipse("near_street", x, y + 1.8, 3.6 * sc, 1.0 * sc, "#FFD2DE", a=0.35)
    c.rect("near_street", x - 0.6, y - 5.4 * sc, 0.7, 6.2 * sc, "#D66B7A")
    c.rect("near_street", x + 1.1, y - 5.0 * sc, 0.7, 5.8 * sc, "#D66B7A")
    c.ellipse("near_street", x, y - 6.0 * sc, 3.6 * sc, 2.1 * sc, "#F88EA0")
    c.path("near_street", f"M{x + 2.4 * sc},{y - 6.6 * sc}Q{x + 5.6 * sc},{y - 10.6 * sc},{x + 3.0 * sc},{y - 13.0 * sc}L{x + 5.4 * sc},{y - 12.2 * sc}L{x + 3.6 * sc},{y - 11.2 * sc}Q{x + 6.4 * sc},{y - 9.8 * sc},{x + 3.2 * sc},{y - 5.6 * sc}Z", "#FFA8B8")


def _draw_sky_and_longonot(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1B1E46", "#FA9C52", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, 154, grad=lin_grad(0, 42, 0, 196, "#C65458", "#FFE69C", 0.0, 0.48))
    # Iconic glowing low East African savanna sun disc hovering behind Mount Longonot
    c.ellipse("sky_haze", 480, 134, 300, 118, grad=rad_grad(480, 134, 300, "#FFF8D8", "#E6723A", 0.56, 0.0))
    c.ellipse("sky_haze", 480, 132, 34, 34, grad=rad_grad(480, 132, 34, "#FFFCE8", "#FFD078", 0.92, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C0", 0.26)
    c.cumulus_bank(296, 46, 162, 13, "#66406A", "#CC7272", "#FFE4A6", a=0.38, seed=47)
    c.cumulus_bank(684, 42, 168, 14, "#583862", "#BE666C", "#FCD69E", a=0.38, seed=73)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for bx_s, by_s, sc in [(364, 70, 1.0), (384, 64, 0.8), (582, 68, 0.88), (602, 76, 0.72)]:
        c.path("sky_haze", f"M{bx_s - 6 * sc},{by_s}Q{bx_s - 2 * sc},{by_s - 4 * sc},{bx_s},{by_s - 1 * sc}Q{bx_s + 2 * sc},{by_s - 4 * sc},{bx_s + 6 * sc},{by_s}Q{bx_s + 2 * sc},{by_s - 1.5 * sc},{bx_s},{by_s + 1 * sc}Q{bx_s - 2 * sc},{by_s - 1.5 * sc},{bx_s - 6 * sc},{by_s}Z", "#38222C", a=0.70)
    for i in range(132):
        sx = 16 + ((i * 227 + (i % 7) * 39 + (i // 9) * 17 + 13) % 928)
        sy = 4 + ((i * 31 + (i // 3) * 17 + (i % 5) * 6) % 68)
        r = 1.4 if i % 5 == 0 else (1.0 if i % 2 else 0.74)
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA" if i % 3 else "#DCE8FF", a=0.88 if i % 2 else 0.50)

    # HERO GEOLOGY: Dramatic Rift Valley escarpments & sculpted volcanic MOUNT LONGONOT!
    c.path("far_horizon", "M0,174L118,128L236,136L318,162L388,160L438,106L468,102L494,104L526,102L576,158L656,154L744,122L856,126L960,158L960,192L0,192Z", grad=lin_grad(0, 102, 0, 192, "#6E526A", "#463854"))
    # Sunlit caldera rim & radial volcanic erosion gullies on Mount Longonot!
    c.poly("far_horizon", [(438, 106), (468, 102), (480, 106), (462, 166), (402, 164)], "#D88A6A", a=0.38)
    for gi_l, (gx0, gx1) in enumerate([(-22, -46), (-8, -22), (8, 20), (22, 46), (34, 68)]):
        c.poly("far_horizon", [(480 + gx0, 106), (480 + gx0 + 2.6, 106), (480 + gx1 + 5.0, 168), (480 + gx1, 168)], "#362640" if gi_l >= 2 else "#F0AA80", a=0.34)
    for ri in range(118):
        rx_f = 18 + ((ri * 73 + (ri % 5) * 19) % 924)
        ry_f = 128 + ((ri * 11) % 38)
        c.rect("far_horizon", rx_f, ry_f, 12.0 + (ri % 3) * 4, 1.8, "#C68674" if ri % 2 else "#382842", a=0.26)
    # Lush sweeping sage-olive Rift Valley floor bench ending cleanly AT THE LAKE SHORE (y=184)!
    c.path("mid_landmark", "M0,180Q180,158,340,174Q480,164,620,176Q780,156,960,180L960,186L0,186Z", grad=lin_grad(0, 158, 0, 186, "#7C7E48", "#4A5232"))
    # Scattered distant savanna thorn trees dotting the escarpment bench
    for tx_d in range(44, 924, 58):
        if 350 < tx_d < 610:
            continue
        c.rect("mid_landmark", tx_d - 0.8, 164, 1.6, 8, "#2F261E")
        c.ellipse("mid_landmark", tx_d, 163, 6.2, 2.8, "#34462A")
    # Pale cream Rift Valley soda lake shore rim grounding the lake beneath the green hills
    c.rect("near_street", 0, 184, PLACE_VB_W, 38, grad=lin_grad(0, 184, 0, 222, "#2A7A8C", "#164858"))
    c.rect("near_street", 0, 183.4, PLACE_VB_W, 2.2, "#E4D4BE", a=0.68)
    # Reflected golden savanna sun column & rosy alkaline sheen rippling across water!
    c.ellipse("near_street", 480, 198, 220, 15, "#F8B696", a=0.24)
    c.poly("near_street", [(454, 185), (506, 185), (528, 220), (432, 220)], "#FFE4A6", a=0.20)
    for gi in range(156):
        gx_w = 10 + ((gi * 53 + (gi // 7) * 19) % 940)
        gy_w = 187 + ((gi * 7) % 32)
        c.rect("near_street", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#FFD2B4" if gi % 2 else "#B8E8EC", a=0.36)
    # Sculpted lush golden-olive papyrus reeds & lakeside grasses along shore!
    for rx_p in range(16, 948, 22):
        if 350 < rx_p < 610 and rx_p % 44 != 0:
            continue
        for rd in (-3, 0, 3):
            rh = 10 + ((rx_p * 7 + rd * 5) % 8)
            c.rect("near_street", rx_p + rd, 224 - rh, 1.4, rh, "#4B5D2E" if rd == 0 else "#6E7A38", a=0.82)
            c.ellipse("near_street", rx_p + rd + 0.7, 224 - rh, 2.2, 1.8, "#8E9440", a=0.72)

    # Distant pink flamingo V-formation silhouetted high across golden sunset haze!
    for fx_v, fy_v, fsc in [(216, 86, 0.9), (234, 80, 0.8), (252, 86, 0.85), (722, 84, 0.9), (740, 78, 0.8), (758, 84, 0.82)]:
        c.path("sky_haze", f"M{fx_v - 7 * fsc},{fy_v}Q{fx_v - 2 * fsc},{fy_v - 3.6 * fsc},{fx_v},{fy_v - 0.8 * fsc}Q{fx_v + 2 * fsc},{fy_v - 3.6 * fsc},{fx_v + 7 * fsc},{fy_v}Q{fx_v + 2 * fsc},{fy_v - 1.2 * fsc},{fx_v},{fy_v + 0.8 * fsc}Q{fx_v - 2 * fsc},{fy_v - 1.2 * fsc},{fx_v - 7 * fsc},{fy_v}Z", "#E07884", a=0.72)

    # Graceful wading PINK FLAMINGO flocks shining clearly across the soda lake shallows!
    for fx_m, fy_m, fsc in [
        (254, 206, 0.96), (274, 211, 0.88), (294, 207, 1.00), (314, 212, 0.84), (336, 209, 0.92),
        (596, 208, 0.94), (618, 212, 0.98), (636, 207, 0.88), (656, 211, 0.95), (678, 206, 0.86),
        (418, 209, 0.92), (442, 212, 0.84), (520, 211, 0.88), (546, 208, 0.92),
    ]:
        _flamingo(c, fx_m, fy_m, fsc)


def _draw_acacias_wildlife_and_savanna(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm sunlit narrow grassy bank hugging the foreground edge of the soda lake
    c.path("near_street", "M0,220Q220,214,480,222Q740,214,960,220L960,234L0,234Z", "#6E6434")
    c.path("near_street", "M0,226Q260,218,520,226T960,224L960,234L0,234Z", "#524C28", a=0.72)

    # Sculpted iconic flat-topped umbrella Acacia tortilis framing Mount Longonot!
    _umbrella_acacia(c, "near_street", 118, gy - 4, 108, 72)
    _umbrella_acacia(c, "near_street", 232, gy - 8, 72, 46)
    _umbrella_acacia(c, "near_street", 846, gy - 4, 112, 76)
    _umbrella_acacia(c, "near_street", 732, gy - 8, 76, 48)
    # Delicate hanging golden weaver-bird nests suspended from acacia canopy edges!
    for nx_w, ny_w in [(78, 128), (156, 130), (806, 124), (882, 126)]:
        c.rect("near_street", nx_w - 0.5, ny_w - 6, 1.0, 6.2, "#46301E")
        c.ellipse("near_street", nx_w, ny_w + 1.5, 2.8, 3.6, "#B69648")

    # Iconic wandering Rothschild Giraffes silhouetted on the left & right banks!
    _giraffe_silhouette(c, "near_street", 174, gy - 10, 0.92, False)
    _giraffe_silhouette(c, "near_street", 784, gy - 10, 0.82, True)

    # Rustic Rift Valley timber viewing fence & warm brass safari trail lanterns!
    for px_f in range(324, 646, 36):
        c.rect("near_street", px_f - 2.2, gy - 22, 4.4, 22, "#5E3E26")
        c.rect("near_street", px_f - 2.2, gy - 22, 1.4, 22, "#8A5E3A", a=0.58)
    c.rect("near_street", 322, gy - 18, 318, 3.0, "#6E4A2C")
    c.rect("near_street", 322, gy - 10, 318, 2.8, "#5A3B22")
    for lx_s in (356, 604):
        c.rect("near_street", lx_s - 1.8, gy - 46, 3.6, 46, "#4A301E")
        c.ellipse("near_street", lx_s, gy - 50, 4.2, 4.8, "#D8A846")
        c.ellipse("lit_night", lx_s, gy - 50, 3.2, 3.8, "#FFF4C4")
        c.glow_halo(lx_s, gy - 50, 22, "#FFD880", "#E07834", 0.36)
        c.ellipse("lit_night", lx_s, gy + 10, 38, 14, grad=rad_grad(lx_s, gy + 10, 38, "#FFC26A", "#DE7632", 0.22, 0.0))

    # Scattered red-earth basalt boulders & lush swaying golden savanna grass tufts
    for bx_r, rx_r, ry_r in [(42, 16, 8), (68, 10, 5.5), (300, 14, 7), (664, 15, 7.5), (904, 18, 9), (930, 12, 6)]:
        c.path("near_street", f"M{bx_r - rx_r},{gy}Q{bx_r - rx_r * 0.6},{gy - ry_r * 1.4},{bx_r},{gy - ry_r}Q{bx_r + rx_r * 0.7},{gy - ry_r * 1.2},{bx_r + rx_r},{gy}Z", "#5E4638")
    for gx_t in range(20, 948, 28):
        if 324 < gx_t < 638 and gx_t % 56 != 0:
            continue
        for bl in range(5):
            dx = (bl - 2) * 2.8
            bh = 10 + ((gx_t + bl * 7) % 8)
            c.path("near_street", f"M{gx_t},{gy}Q{gx_t + dx},{gy - bh * 0.7},{gx_t + dx * 1.3},{gy - bh}Q{gx_t + dx * 0.5},{gy - bh * 0.4},{gx_t + 1.2},{gy}Z", "#8C823E" if (gx_t + bl) % 2 else "#B49C46")

    # Sun-warmed red Rift Valley laterite trail & golden savanna grass ground (zero brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E6A44", "#5A3826"))
    # Organic meandering ochre dust trail across foreground
    c.path("ground_surface", f"M-10,{gy + 16}Q220,{gy + 6},480,{gy + 20}T970,{gy + 12}L970,{gy + 46}T480,{gy + 52}Q220,{gy + 40},-10,{gy + 48}Z", "#C48A58", a=0.52)
    # Natural non-repeating Knuth-hashed savanna grass tufts & red laterite pebbles (zero banding!)
    for gi in range(740):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 137) * 2246822519) >> 14) & 0xFFFF
        gx_s = 4 + (hx % 952)
        gy_s = gy + 2 + (hy % 84)
        if gi % 3 == 0:
            lean = -1.5 if gi % 2 == 0 else 1.7
            c.poly("ground_surface", [(gx_s, gy_s), (gx_s + lean, gy_s - 4.2), (gx_s + lean + 1.1, gy_s - 4.0), (gx_s + 1.3, gy_s)], "#A69842" if gi % 6 == 0 else "#6A7234", a=0.58)
        else:
            c.rect("ground_surface", gx_s, gy_s, 2.2 if gi % 4 == 0 else 1.4, 1.2, "#F2C692" if gi % 2 else "#4E2E1E", a=0.26)
    for pi in range(64):
        hx = ((pi * 3266489917) >> 14) & 0xFFFF
        hy = (((pi + 53) * 668265263) >> 14) & 0xFFFF
        px_s = 22 + (hx % 916)
        py_s = gy + 6 + (hy % 74)
        c.ellipse("ground_surface", px_s, py_s, 3.0 + (pi % 3) * 0.8, 1.6 + (pi % 2) * 0.5, "#6E3A26" if pi % 2 else "#9E6440", a=0.54)


def build_nairobi_rift() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ke/nairobi_rift",
        "Rift Valley",
        "Mount Longonot · Soda Lake Flamingos · Umbrella Acacias · Giraffes",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_longonot(c)
    _draw_acacias_wildlife_and_savanna(c)
    return c.to_scene_dict()
