"""#091 Grindelwald, Switzerland — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Eiger North Face & First Gondola (shard-03):
  - High-altitude Swiss twilight with glowing rose-amber-indigo sky, crisp
    lenticular cloud wisps, crescent moon & 32 Blue Hour stars
  - Hero landmark: Monumental sheer limestone cliff of the EIGER NORDWAND
    soaring directly over rolling emerald alpine pastures (no lake!), with
    a soaring diagonal GRINDELWALD FIRST gondola cableway & white-steepled
    village chapel nestled on the meadow knoll!
  - Left architecture: Dark weathered larch SKI & MOUNTAINEERING CHALET
    with standing vintage wooden skis outside the stone porch, warm glowing
    hearth windows, stone chimney wisp & red geranium boxes
  - Right architecture: Cream-and-timber BÄCKEREI & TEA ROOM displaying
    golden bretzels & pastries, forest-green shutters & scalloped awning
  - Foreground: Sculpted tiered alpine Norway spruces, wooden trail bench,
    wild meadow daisies & hand-laid slate/granite village lane!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _alpine_spruce(c: PlaceSceneCanvas, x: float, gy: float, h: float, w: float, seed: int) -> None:
    c.rect("near_street", x - 2.6, gy - h * 0.24, 5.2, h * 0.26, "#4A362A")
    for ti in range(5):
        frac = ti / 4.0
        ty = gy - h * (0.24 + frac * 0.62)
        tw = w * (1.0 - frac * 0.56)
        th = h * (0.26 - frac * 0.02)
        col = ["#1F4334", "#295440", "#34684C", "#437C58", "#589464"][(ti + seed % 2) % 5]
        c.poly("near_street", [(x - tw * 0.5, ty + th * 0.35), (x, ty - th * 0.72), (x + tw * 0.5, ty + th * 0.35)], col)
        c.poly("near_street", [(x - tw * 0.44, ty + th * 0.32), (x, ty - th * 0.72), (x - tw * 0.04, ty + th * 0.26)], "#6EA474", a=0.28)


def _draw_sky_eiger_and_gondola(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1D2C66", "#FFA874", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 196, "#D66864", "#FFE2A2", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 224, 114, grad=rad_grad(480, 126, 224, "#FFF6D6", "#EC7C5A", 0.54, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=19)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=37)
    mx, my = 876.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 219 + (i % 5) * 41 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # HERO LANDMARK: Monumental sheer limestone cliff of the EIGER NORDWAND (x=220..740)!
    c.poly(
        "far_horizon",
        [(208, gy), (272, 118), (332, 92), (382, 46), (448, 30), (508, 62), (566, 86), (624, 108), (684, 96), (758, gy)],
        grad=lin_grad(300, 30, 680, gy, "#6C6E80", "#3B4254"),
    )
    # Dramatic concave dark rock face & jagged sunlit alpenglow crag ridge!
    c.poly("far_horizon", [(382, 46), (448, 30), (464, 72), (448, 86), (424, 102), (402, 96), (366, 108), (350, 92)], "#F4D0B8", a=0.86)
    c.poly("far_horizon", [(448, 30), (508, 62), (542, 104), (476, 120), (448, 66)], "#4C5368", a=0.90)
    # Continuous shadowed glacier apron across the steep limestone face
    c.poly("far_horizon", [(262, 148), (318, 122), (384, 128), (448, 114), (522, 126), (596, 118), (674, 134), (734, 154), (702, 168), (242, 168)], "#DFE8F0", a=0.72)
    for fi in range(200):
        fx = 276 + ((fi * 29) % 404)
        fy = 82 + ((fi * 17) % 86)
        c.rect("far_horizon", fx, fy, 4.4, 1.3, "#ECE4DA" if fi % 3 == 0 else "#2E3444", a=0.34)
    c.cirrus_streak(480, 144, 300, 6.0, "#F8EAE2", 0.22)

    # Lush rolling Grindelwald emerald alpine meadows & spruce forest bands!
    c.path("mid_water", f"M210,{gy}Q328,154,480,170Q618,148,760,{gy}Z", grad=lin_grad(210, 152, 210, gy, "#4F7D4C", "#2E5838"))
    for i in range(335):
        fx = 224 + ((i * 41 + (i // 7) * 19) % 518)
        fy = 164 + ((i * 11) % 62)
        c.ellipse("mid_water", fx, fy, 8.2 + (i % 3) * 2.6, 4.4 + (i % 2) * 1.8, "#264B34" if i % 3 else "#3D6E45" if i % 2 else "#5A8E50", a=0.90)
    # Charming white-washed Grindelwald Alpine Chapel w/ needle spire perched on the meadow knoll!
    cx_ch = 576.0
    c.rect("mid_landmark", cx_ch - 20, 162, 40, 26, "#F4EFE4")
    c.poly("mid_landmark", [(cx_ch - 23, 162), (cx_ch, 148), (cx_ch + 23, 162)], "#3E4A56")
    c.rect("mid_landmark", cx_ch + 4, 134, 11, 30, "#EAE4D8")
    c.poly("mid_landmark", [(cx_ch + 2.5, 134), (cx_ch + 9.5, 112), (cx_ch + 16.5, 134)], "#4A5864")
    for wx_c in (cx_ch - 12, cx_ch - 3):
        c.rect("mid_landmark", wx_c, 169, 4.8, 9.0, "#2A3640")
        c.rect("lit_night", wx_c + 0.8, 170, 3.2, 7.0, "#FFE498", a=0.88)
    # Tiny hillside wooden Swiss barns (Ställe) dotting the pasture!
    for hx, hy in [(296, 178), (344, 186), (488, 190), (636, 182)]:
        c.rect("mid_landmark", hx, hy, 18, 11, "#8A6242")
        c.poly("mid_landmark", [(hx - 2.5, hy), (hx + 9, hy - 6.5), (hx + 20.5, hy)], "#44505C")
        c.rect("lit_night", hx + 6, hy + 3.2, 5.5, 4.0, "#FFE498", a=0.82)

    # Diagonal GRINDELWALD FIRST aerial gondola cableway (anchored behind flanking buildings!)
    c.cable_quad("mid_landmark", 216, 170, 474, 128, 748, 90, 1.1, "#2A3038", steps=16)
    c.poly("mid_landmark", [(472, gy - 18), (476, 124), (480, 124), (484, gy - 18)], "#3E4650")
    c.rect("mid_landmark", 468, 122, 20, 3.6, "#545E6A")
    for gx_c, gy_c, cab_c in [(328, 151, "#C83430"), (424, 134, "#EAE4D8"), (542, 117, "#C83430"), (638, 103, "#365C7A")]:
        c.rect("mid_landmark", gx_c - 0.7, gy_c - 6, 1.4, 7, "#2A3038")
        c.rect("mid_landmark", gx_c - 7.5, gy_c + 1, 15, 10.5, cab_c, rx=2.4)
        c.rect("mid_landmark", gx_c - 5.8, gy_c + 2.6, 11.6, 4.6, "#243440", rx=1.0)
        c.rect("lit_night", gx_c - 5.2, gy_c + 3.0, 10.4, 3.8, "#FFF0BA", a=0.90)


def _draw_ski_chalet_and_backerei(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Dark weathered larch SKI & MOUNTAINEERING CHALET (x=8..236)
    bx, bw, btop = 8.0, 228.0, 92.0
    c.rect("mid_architecture", bx + 32, btop - 42, 20, 44, "#746E68")
    for cx_s, cy_s, rx_s in [(bx + 44, btop - 50, 6.5), (bx + 54, btop - 57, 8.5), (bx + 68, btop - 64, 10.5)]:
        c.ellipse("sky_haze", cx_s, cy_s, rx_s, rx_s * 0.56, "#F6EEE6", a=0.34)
    c.poly("mid_architecture", [(bx - 12, btop + 6), (bx + bw * 0.5, btop - 32), (bx + bw + 12, btop + 6)], grad=lin_grad(bx, btop - 32, bx, btop + 6, "#46525E", "#2C3640"))
    for vx_v in range(int(bx) + 6, int(bx + bw), 22):
        c.rect("mid_architecture", vx_v, btop + 2, 4.5, 4.8, "#3E2B1E")
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#78533A", "#563B28"))
    for wy in range(int(btop) + 10, int(gy) - 48, 9):
        c.rect("mid_architecture", bx, wy, bw, 1.1, "#3A261A", a=0.45)
    for fi in range(48):
        c.rect("mid_architecture", bx + 6 + ((fi * 29) % 214), btop + 8 + ((fi * 17) % 80), 4.2, 1.2, "#A87C56" if fi % 2 else "#382418", a=0.28)
    c.rect("mid_architecture", bx, gy - 50, bw, 50, "#EAE0CE")
    for wx in (bx + 24, bx + 98, bx + 170):
        c.rect("mid_architecture", wx - 4, btop + 16, 3.8, 30, "#2F6652")
        c.rect("mid_architecture", wx + 34.2, btop + 16, 3.8, 30, "#2F6652")
        c.rect("mid_architecture", wx, btop + 16, 34, 30, "#F6F0E4")
        c.rect("mid_architecture", wx + 2.2, btop + 18.5, 29.6, 25, "#243440")
        c.rect("mid_architecture", wx + 16.5, btop + 18, 1.0, 26, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, btop + 19, 28.4, 24, "#FFE29C", a=0.82)
        c.rect("lit_night", wx + 16.5, btop + 18.5, 1.0, 25, "#4A3222", a=0.88)
        c.rect("mid_architecture", wx - 1, btop + 45, 36, 5.5, "#4E3422", rx=0.8)
        for gi in range(5):
            c.ellipse("mid_architecture", wx + 4 + gi * 6.5, btop + 43.5, 3.2, 2.8, "#C83838" if gi % 2 == 0 else "#E65854")
    # Recessed mountaineering shop w/ vintage wooden skis leaning outside!
    c.rect("mid_architecture", bx + 12, gy - 46, bw - 24, 46, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 44, bw - 28, 30, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for sx_k, scol in [(bx + 32, "#C83430"), (bx + 42, "#2F6C8E"), (bx + 52, "#E8B03C")]:
            c.rect(layer_name, sx_k, gy - 42, 4.2, 28, scol, rx=1.4)
        c.rect(layer_name, bx + 152, gy - 42, 26, 28, "#2F6652")
        c.rect(layer_name, bx + 156, gy - 38, 18, 16, "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#746C64" if layer_name == "mid_architecture" else "#56504A")
    for lp_x in (bx + 76, bx + 114):
        c.rect("lit_night", lp_x - 0.6, gy - 44, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 35, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 35, 10, "#FFE498", "#E89242", 0.30)

    # 2. Right: Cream-and-timber Alpine BÄCKEREI & Tea Room (x=728..952)
    px, pw, ptop = 728.0, 224.0, 92.0
    c.poly("mid_architecture", [(px - 8, ptop + 2), (px + 14, ptop - 22), (px + pw - 14, ptop - 22), (px + pw + 8, ptop + 2)], "#3E4A56")
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#F6F0E4", "#DFD4C2"))
    for fi in range(74):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 128), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9C8E7C", a=0.25)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#8A5E38", "#C8986E", "#4A321C")
    for wx in (px + 24, px + 92, px + 160):
        c.rect("mid_architecture", wx - 4, ptop + 14, 3.8, 34, "#A83630")
        c.rect("mid_architecture", wx + 34.2, ptop + 14, 3.8, 34, "#A83630")
        c.rect("mid_architecture", wx, ptop + 14, 34, 34, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ptop + 16.5, 29.6, 29, "#243440")
        c.rect("mid_architecture", wx + 16.5, ptop + 16.5, 1.0, 29, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 17, 28.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 16.5, ptop + 16.5, 1.0, 29, "#362820", a=0.88)
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for bi in range(5):
            c.ellipse(layer_name, px + 32 + bi * 16, gy - 22, 5.4, 3.8, "#C88E46" if bi % 2 else "#E0AE58")
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#A83630")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#6E4A2E" if layer_name == "mid_architecture" else "#4C321E")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#2F6652", "#FAF4E4", "#182E26")


def _draw_meadow_lane_bench_and_spruces(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid pale alpine granite flagstone lane!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#A49E96", "#746F68"))
    stone_cols = ["#B8B2A9", "#9A948C", "#C6BEB4", "#88837C"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 24 + row * 4
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.6, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.82)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.8, "#EBE4DA", a=0.28)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F0E8DE" if i % 2 else "#4A4640", a=0.22)
    # Wooden alpine hiking bench & meadow daisies!
    c.rect("near_street", 294, gy - 12, 36, 3.2, "#7E5636", rx=0.8)
    c.rect("near_street", 294, gy - 18, 36, 3.2, "#926642", rx=0.8)
    c.rect("near_street", 297, gy - 18, 2.4, 18, "#4A3424")
    c.rect("near_street", 324.5, gy - 18, 2.4, 18, "#4A3424")
    for dx_f in (280, 344, 650, 682):
        c.ellipse("near_street", dx_f, gy - 3.5, 4.0, 3.0, "#386842")
        c.ellipse("near_street", dx_f - 2.0, gy - 5.5, 1.8, 1.8, "#FAF6EE")
        c.ellipse("near_street", dx_f + 2.2, gy - 4.8, 1.6, 1.6, "#F2CE42")
    _alpine_spruce(c, 254, gy, 118, 44, 3)
    _alpine_spruce(c, 712, gy, 122, 46, 5)
    for lx in (238, 376, 584, 724):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_grindelwald() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ch/bernese_oberland/grindelwald",
        "Grindelwald",
        "Eiger Nordwand · First Gondola · Alpine Chapel · Ski Chalet",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_eiger_and_gondola(c)
    _draw_ski_chalet_and_backerei(c)
    _draw_meadow_lane_bench_and_spruces(c)
    return c.to_scene_dict()
