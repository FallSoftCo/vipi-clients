"""#179 Japan · Hokkaido · Niseko — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Niseko Powder-Snow Village & Timber Chalets (shard-04):
  - Crisp cobalt-violet-peach winter twilight sky with delicate drifting snow
    flurries, soft glowing clouds, crescent moon & 56 stars
  - Towering powder-covered MOUNT YŌTEI rising directly behind the snow-blanketed
    Hirafu ridge with soft alpenglow blush & sculpted diagonal ski-lift cables!
  - Iconic Niseko Hirafu snow village: Twin steep A-frame cedar-and-stone ski
    chalet lodges piled with scalloped snowdrifts on roofs, glowing warm amber
    windows, red izakaya chōchin paper lanterns, steamy onsen smoke wisps &
    stacked snow-dusted timber fences!
  - Foreground: Compacted blue-white Hokkaido powder snow lane scattered with
    golden lantern spill pools, snow-laden Ezo spruces & drifting snowflakes!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _snow_spruce(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float) -> None:
    c.rect(layer, x - 2.2, base_y - h * 0.24, 4.4, h * 0.24, "#42322A")
    for ti in range(5):
        frac = ti / 4.0
        tw = w * (1.0 - frac * 0.64)
        ty = base_y - h * (0.20 + frac * 0.72)
        c.poly(
            layer,
            [(x - tw * 0.54, ty + 11), (x, ty - 14), (x + tw * 0.54, ty + 11), (x + tw * 0.24, ty + 7), (x, ty + 12), (x - tw * 0.24, ty + 7)],
            "#1E3A3C" if ti % 2 == 0 else "#284B4A",
        )
        # Heavy pillowy Hokkaido powder-snow caps clinging to every spruce tier!
        c.poly(
            layer,
            [(x - tw * 0.52, ty + 5), (x - tw * 0.16, ty - 8), (x, ty - 14), (x + tw * 0.22, ty - 6), (x + tw * 0.48, ty + 4), (x + tw * 0.12, ty + 0), (x - tw * 0.16, ty + 2)],
            "#F0F4FA",
            a=0.92,
        )


def _ski_chalet(c: PlaceSceneCanvas, x: float, w: float, top_y: float, left_side: bool) -> None:
    gy = c.ground_y
    # Deep cedar timber chalet walls resting on rough-hewn basalt snow plinth
    c.rect("mid_architecture", x, top_y + 20, w, gy - (top_y + 20), grad=lin_grad(x, top_y + 20, x, gy, "#6C4A36", "#462E22"))
    for bi in range(int((gy - top_y - 26) // 8)):
        c.rect("mid_architecture", x + 2, top_y + 24 + bi * 8, w - 4, 1.0, "#342018", a=0.48)
    c.rect("mid_architecture", x - 2, gy - 12, w + 4, 12, "#5E5A62")
    # Steep A-frame powder-shedding alpine roof capped with thick scalloped snow!
    c.poly("mid_architecture", [(x - 16, top_y + 24), (x + w * 0.5, top_y - 36), (x + w + 16, top_y + 24)], "#3E3236")
    c.path(
        "mid_architecture",
        f"M{x - 18},{top_y + 22}L{x + w * 0.5},{top_y - 40}L{x + w + 18},{top_y + 22}"
        f"Q{x + w * 0.78},{top_y + 28},{x + w * 0.5},{top_y + 20}Q{x + w * 0.22},{top_y + 28},{x - 18},{top_y + 22}Z",
        grad=lin_grad(x, top_y - 40, x + w, top_y + 24, "#FAF8FC", "#CFD8E8"),
    )
    # Delicate translucent icicles dripping along the snow-draped chalet eaves!
    for ic in range(int(w // 12)):
        ix_c = x - 6 + ic * 12
        ih_c = 4.0 + ((ic * 17) % 6)
        c.poly("mid_architecture", [(ix_c, top_y + 23), (ix_c + 2.8, top_y + 23), (ix_c + 1.4, top_y + 23 + ih_c)], "#DCE8F6", a=0.72)
    # Stone hearth chimney emitting gentle curling steam wisps
    cx_ch = x + (34 if left_side else w - 44)
    c.rect("mid_architecture", cx_ch, top_y - 30, 12, 26, "#6A646E")
    c.rect("mid_architecture", cx_ch - 2, top_y - 32, 16, 4.0, "#EFF4FA")
    for si, (dx_s, dy_s, rx_s) in enumerate([(6, -39, 6), (13, -47, 8), (22, -55, 10)]):
        c.ellipse("mid_architecture", cx_ch + dx_s, top_y + dy_s, rx_s, 3.6, "#F6F6FC", a=0.16 - si * 0.04)
    # Side flanking warm glowing chalet windows & timber balcony railing
    for sx_w in (x + 18, x + w - 40):
        c.rect("mid_architecture", sx_w - 2, gy - 40, 26, 22, "#462E22")
        c.rect("mid_architecture", sx_w, gy - 38, 22, 18, "#2A1E22")
        c.rect("lit_night", sx_w + 2, gy - 36, 18, 14, "#FFD476", a=0.80)
        c.rect("mid_architecture", sx_w + 10.2, gy - 38, 1.6, 18, "#462E22")
        c.rect("lit_night", sx_w + 10.2, gy - 38, 1.6, 18, "#462E22", a=0.84)
        c.rect("mid_architecture", sx_w - 3, gy - 20, 28, 2.8, "#EEF2FA", a=0.88)
    # Stacked cedar firewood rack beside chalet wall
    fx_r = x + (14 if left_side else w - 38)
    c.rect("mid_architecture", fx_r, gy - 12, 24, 12, "#3C261A")
    for lr in range(3):
        for lc in range(5):
            c.ellipse("mid_architecture", fx_r + 3.2 + lc * 4.4, gy - 2.6 - lr * 3.4, 2.0, 1.5, "#B08256" if (lr + lc) % 2 else "#8C623E")
    # Dramatic glowing tall triangular A-frame glass chalet window!
    gx_c = x + w * 0.5
    c.poly("mid_architecture", [(gx_c - 32, gy - 44), (gx_c, top_y - 12), (gx_c + 32, gy - 44)], "#2A1E22")
    c.poly("lit_night", [(gx_c - 28, gy - 46), (gx_c, top_y - 6), (gx_c + 28, gy - 46)], "#FFD678", a=0.84)
    # Crisp timber mullions preserved on lit_night!
    c.rect("mid_architecture", gx_c - 1.2, top_y - 10, 2.4, gy - 34 - top_y, "#462E22")
    c.rect("lit_night", gx_c - 1.2, top_y - 10, 2.4, gy - 34 - top_y, "#462E22", a=0.88)
    c.rect("mid_architecture", gx_c - 28, top_y + 22, 56, 2.0, "#462E22")
    c.rect("lit_night", gx_c - 28, top_y + 22, 56, 2.0, "#462E22", a=0.88)
    # Ground-floor warm cedar entrance door & timber ski rack
    c.rect("mid_architecture", gx_c - 12, gy - 36, 24, 24, "#2A1E22")
    c.rect("lit_night", gx_c - 9, gy - 33, 18, 19, "#FFD274", a=0.80)
    c.rect("mid_architecture", gx_c - 0.8, gy - 34, 1.6, 22, "#462E22")
    c.rect("lit_night", gx_c - 0.8, gy - 34, 1.6, 22, "#462E22", a=0.84)
    # Iconic hanging crimson-and-ivory izakaya CHŌCHIN paper lanterns under eaves!
    for lx_l in (x + 26, x + w - 26):
        c.rect("mid_architecture", lx_l - 0.5, top_y + 24, 1.0, 12, "#2A1C1A")
        c.ellipse("mid_architecture", lx_l, top_y + 42, 5.2, 7.6, "#C8382E")
        c.rect("mid_architecture", lx_l - 3.6, top_y + 34.5, 7.2, 1.8, "#2A1C1A")
        c.rect("mid_architecture", lx_l - 3.6, top_y + 48.5, 7.2, 1.8, "#2A1C1A")
        c.ellipse("lit_night", lx_l, top_y + 42, 4.2, 6.2, "#FF8A5C", a=0.86)
        c.glow_halo(lx_l, top_y + 42, 20, "#FFB880", "#DC4E36", 0.38)
    # Colorful alpine skis resting upright outside the chalet wall!
    sx_b = x + (w - 18 if left_side else 14)
    for ox_s, scol in [(0, "#D84838"), (5.5, "#2488A6"), (11, "#E8B42E")]:
        c.rect("near_street", sx_b + ox_s, gy - 28, 3.0, 28, scol)
        c.ellipse("near_street", sx_b + ox_s + 1.5, gy - 28, 1.8, 2.6, scol)


def _draw_sky_and_mountain(c: PlaceSceneCanvas) -> None:
    # Crisp cobalt-lavender-apricot Hokkaido winter twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#18234E", "#EE9E84", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#6E6A9E", "#FFE8D8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 142, 142, grad=rad_grad(480, 118, 142, "#FFF8EC", "#EA9EA6", 0.34, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F6E2E8", 0.26)
    c.cirrus_streak(760, 22, 190, 3.0, "#DDE2F2", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#4A4B74", "#A48EA8", "#FCE6D8", a=0.38, seed=31)
    c.cumulus_bank(728, 48, 166, 13, "#44466E", "#9884A0", "#F8E0D4", a=0.38, seed=79)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant snow-draped Annupuri ridge flanks
    c.path("far_horizon", "M0,200L0,142Q140,122,290,148L360,200Z", "#5A6B8A", a=0.82)
    c.path("far_horizon", "M600,200L670,148Q820,120,960,140L960,200Z", "#526282", a=0.82)
    c.path("far_horizon", "M0,142Q140,122,290,148L276,158Q140,134,0,152Z", "#EEF2FA", a=0.72)
    c.path("far_horizon", "M670,148Q820,120,960,140L960,150Q820,132,684,158Z", "#E6ECF6", a=0.72)

    # Towering powder-blanketed MOUNT YŌTEI rising dead-center behind Niseko Hirafu!
    c.path(
        "mid_landmark",
        "M218,228Q346,162,422,92Q456,64,480,64Q504,64,538,92Q614,162,742,228Z",
        grad=lin_grad(380, 64, 560, 228, "#D4DAE8", "#727FA0"),
    )
    # Soft curved ridge blend down Mount Yōtei flank (eliminates hard vertical center seam!)
    c.path("mid_landmark", "M218,228Q346,162,422,92Q456,64,480,64Q466,118,454,228Z", "#FFF4EE", a=0.40)
    c.path("mid_landmark", "M480,64Q504,64,538,92Q614,162,742,228L454,228Q466,118,480,64Z", "#4D5C80", a=0.26)
    # Radial winter wind-carved snow couloirs
    for x_top, x_bot in [(462, 344), (474, 412), (492, 558), (506, 628)]:
        c.poly("mid_landmark", [(x_top, 92), (x_top + 4, 92), (x_bot + 16, 226), (x_bot, 226)], "#9AA6C0", a=0.28)
    # Diagonal Niseko gondola / ski-lift cable sweeping up west ridge with tiny red gondolas!
    c.poly("mid_landmark", [(218, 220), (424, 152), (424, 153.4), (218, 221.4)], "#2A303E", a=0.72)
    for px_l, py_l in [(254, 208), (318, 187), (382, 166)]:
        c.rect("mid_landmark", px_l - 1.4, py_l, 2.8, 28, "#3B4252")
        c.rect("mid_landmark", px_l - 6.0, py_l - 1.2, 12.0, 2.0, "#3B4252")
    for gx_c, gy_c in [(284, 198), (350, 176), (402, 159)]:
        c.rect("mid_landmark", gx_c - 0.5, gy_c, 1.0, 5.5, "#2A303E")
        c.rect("mid_landmark", gx_c - 4.2, gy_c + 5.5, 8.4, 6.5, "#C83E32")
        c.rect("lit_night", gx_c - 2.6, gy_c + 6.8, 5.2, 3.0, "#FFE296", a=0.90)
    # Dense double-layered snow-dusted pine forest + glowing Hirafu ski-village cabins!
    for pi_s in range(48):
        sx_f = 192 + pi_s * 12.2
        sh_f = 16 + ((pi_s * 23) % 12)
        c.poly("mid_landmark", [(sx_f - 4.8, 226), (sx_f, 226 - sh_f), (sx_f + 4.8, 226)], "#1A3038")
    for pi_s in range(44):
        sx_f = 200 + pi_s * 12.8
        sh_f = 12 + ((pi_s * 17) % 10)
        c.poly("mid_landmark", [(sx_f - 4.8, 226), (sx_f, 226 - sh_f), (sx_f + 4.8, 226)], "#243E46")
        c.poly("mid_landmark", [(sx_f - 3.6, 220 - sh_f * 0.4), (sx_f, 226 - sh_f), (sx_f + 3.6, 220 - sh_f * 0.4)], "#EEF2FA", a=0.80)
    # Cozy distant lit Hirafu ski lodges tucked among the snow-laden pines!
    for vx_c, vw_c in [(254, 16), (318, 20), (412, 18), (546, 20), (624, 16), (694, 18)]:
        c.rect("mid_landmark", vx_c, 214, vw_c, 10, "#46342A")
        c.poly("mid_landmark", [(vx_c - 2, 214), (vx_c + vw_c * 0.5, 207), (vx_c + vw_c + 2, 214)], "#EDF2FA")
        c.rect("lit_night", vx_c + 3, 216, 4.2, 4.0, "#FFE08C", a=0.84)
        c.rect("lit_night", vx_c + vw_c - 7, 216, 4.2, 4.0, "#FFE08C", a=0.84)
    # Tiny twinkling ski-trail lamps winding down the snowy valley
    for lx_t, ly_t in [(446, 172), (464, 184), (484, 196), (502, 208), (520, 218)]:
        c.ellipse("lit_night", lx_t, ly_t, 1.6, 1.6, "#FFE69C", a=0.88)
        c.glow_halo(lx_t, ly_t, 6.0, "#FFD880", "#F0A234", 0.24)


def _draw_village_and_snow_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Low snow-banked wooden fence across center opening
    for fx_p in range(214, 748, 42):
        c.rect("mid_architecture", fx_p - 1.8, gy - 16, 3.6, 16, "#5C4434")
    c.rect("mid_architecture", 214, gy - 12, 534, 2.0, "#7A5E48")
    # Pillowy snowdrifts piled softly along fence & chalet bases
    c.path("mid_architecture", f"M214,{gy - 2}Q280,{gy - 10},360,{gy - 4}T540,{gy - 6}T748,{gy - 2}L748,{gy + 4}L214,{gy + 4}Z", "#EBF0F8")

    # Twin cozy cedar-and-snow Niseko Hirafu ski chalet lodges!
    _ski_chalet(c, 8, 204, 128, True)
    _ski_chalet(c, 748, 204, 128, False)

    # Heavy snow-laden Hokkaido Ezo spruces framing village edge!
    _snow_spruce(c, "near_street", 242, gy - 2, 108, 46)
    _snow_spruce(c, "near_street", 286, gy - 2, 78, 36)
    _snow_spruce(c, "near_street", 674, gy - 2, 82, 38)
    _snow_spruce(c, "near_street", 718, gy - 2, 112, 48)

    # Warm vintage iron streetlamps dusted with snow caps + glowing winter festoon lights!
    for lx_p in (338, 442, 518, 622):
        c.rect("near_street", lx_p - 1.8, gy - 46, 3.6, 46, "#32343C")
        c.rect("near_street", lx_p - 4.8, gy - 48, 9.6, 2.2, "#24262E")
        c.path("near_street", f"M{lx_p - 5.2},{gy - 48}Q{lx_p},{gy - 52},{lx_p + 5.2},{gy - 48}Z", "#F4F6FC")
        c.ellipse("lit_night", lx_p, gy - 43.5, 2.6, 3.4, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 43.5, 18, "#FFE290", "#E8862C", 0.36)
    for x0_f, x1_f in [(338, 442), (442, 518), (518, 622)]:
        c.path("near_street", f"M{x0_f},{gy - 46}Q{(x0_f + x1_f) * 0.5},{gy - 35},{x1_f},{gy - 46}", "#2A2E38", a=0.52)
        for bi_f in range(5):
            t = (bi_f + 1) / 6.0
            fx_s = x0_f + (x1_f - x0_f) * t
            fy_s = gy - 46 + 11 * 4.0 * t * (1.0 - t)
            c.ellipse("lit_night", fx_s, fy_s + 1.4, 1.7, 1.9, "#FFF4C2", a=0.88)
            c.glow_halo(fx_s, fy_s + 1.4, 6.5, "#FFE290", "#E89830", 0.22)

    # Full-width gently falling Hokkaido powder snowflakes (even edge-to-edge spread!)
    import random
    rng = random.Random(179)
    for fi_s in range(210):
        fx_sn = rng.uniform(12, 948)
        fy_sn = rng.uniform(8, 226)
        r_s = 1.65 if fi_s % 5 == 0 else (1.15 if fi_s % 2 == 0 else 0.85)
        c.ellipse("lit_night", fx_sn, fy_sn, r_s, r_s, "#FFFFFF", a=0.72 if fi_s % 2 else 0.44)

    # Compacted gleaming blue-ivory Hokkaido POWDER SNOW street foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#DCE4F0", "#9EAEC6"))
    # Subtle soft wind-sculpted powder snowdrift ribbons + snow-capped trail bollards
    for bx_p in (270, 386, 574, 690):
        c.rect("near_street", bx_p - 2.6, gy - 12, 5.2, 12, "#5E4636")
        c.path("near_street", f"M{bx_p - 3.6},{gy - 12}Q{bx_p},{gy - 17},{bx_p + 3.6},{gy - 12}Z", "#F4F6FC")
    for ri in range(8):
        ry_d = gy + 8 + ri * 10.2
        c.path(
            "ground_surface",
            f"M-10,{ry_d}Q240,{ry_d - 3.5},480,{ry_d + 2.0}T970,{ry_d - 2.0}L970,{ry_d + 4.0}T480,{ry_d + 6.0}Q240,{ry_d + 0.5},-10,{ry_d + 4.0}Z",
            "#F6F8FC" if ri % 2 == 0 else "#BCC9DC",
            a=0.45,
        )
    # Fine shimmering ice crystals & boot-track snow flecks (full-width random seed!)
    for gi in range(900):
        gx_s = rng.uniform(4, 956)
        gy_s = rng.uniform(gy + 2, 318)
        c.rect("ground_surface", gx_s, gy_s, 2.0 if gi % 4 == 0 else 1.3, 1.0, "#FFFFFF" if gi % 2 else "#7A8CA8", a=0.34)
    # Warm golden-amber pools thrown across blue-white snow from lanterns & chalet windows!
    for lx_p in (110, 338, 442, 518, 622, 850):
        c.ellipse("ground_surface", lx_p, gy + 18, 48, 12, grad=rad_grad(lx_p, gy + 18, 48, "#FFD078", "#9EAEC6", 0.30, 0.0))


def build_niseko() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/hokkaido/niseko",
        "Niseko",
        "Mount Yōtei Powder · Ski Chalets · Chōchin Lanterns · Gondola",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_mountain(c)
    _draw_village_and_snow_lane(c)
    return c.to_scene_dict()
