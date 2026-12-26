"""#090 Bernese Oberland, Switzerland — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Eiger, Mönch & Jungfrau Trio & Viaduct Train (shard-03):
  - Luminous Swiss alpine twilight with alpenglow peach-rose-indigo sky,
    sculpted cumulus clouds, crescent moon & 32 Blue Hour stars
  - Hero landmark: Towering snow-and-granite triple massif of EIGER, MÖNCH
    & JUNGFRAU rising above emerald Lake Brienz glints and a curved stone
    alpine viaduct carrying the iconic crimson Swiss mountain train!
  - Left architecture: Honey-larch Swiss GASTHOF chalet with overhanging
    carved purlins, red geranium window boxes, stone chimney smoke wisp &
    warm fondue dining windows
  - Right architecture: Cream-stucco KÄSEREI alpine cheese & bakery shop
    displaying golden cheese wheels, forest-green shutters & brass pendants
  - Foreground: Sculpted tiered alpine Norway spruces, wooden Swiss water
    trough fountain, yellow Wanderweg signpost & granite alpine flagstones!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _alpine_spruce(c: PlaceSceneCanvas, x: float, gy: float, h: float, w: float, seed: int) -> None:
    c.rect("near_street", x - 2.6, gy - h * 0.24, 5.2, h * 0.26, "#4A362A")
    tiers = 5
    for ti in range(tiers):
        frac = ti / (tiers - 1)
        ty = gy - h * (0.24 + frac * 0.62)
        tw = w * (1.0 - frac * 0.56)
        th = h * (0.26 - frac * 0.02)
        col = ["#1F4334", "#295440", "#34684C", "#437C58", "#589464"][(ti + seed % 2) % 5]
        c.poly("near_street", [(x - tw * 0.5, ty + th * 0.35), (x, ty - th * 0.72), (x + tw * 0.5, ty + th * 0.35)], col)
        c.poly("near_street", [(x - tw * 0.44, ty + th * 0.32), (x, ty - th * 0.72), (x - tw * 0.04, ty + th * 0.26)], "#6EA474", a=0.28)


def _draw_sky_jungfrau_and_viaduct(c: PlaceSceneCanvas) -> None:
    wl, gy = 186.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#1E2D66", "#FFB07A", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, wl + 4, "#D66866", "#FFE4A6", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 224, 114, grad=rad_grad(480, 126, 224, "#FFF6D6", "#EC7C5A", 0.54, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=11)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=31)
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

    # HERO LANDMARK: Towering triple massif of EIGER, MÖNCH & JUNGFRAU (x=212..754)!
    c.poly("far_horizon", [(212, wl), (272, 114), (322, 102), (370, 56), (402, 86), (446, 78), (478, 36), (512, 74), (548, 80), (592, 42), (642, 92), (696, 116), (754, wl)], grad=lin_grad(280, 36, 700, wl, "#686E84", "#40495E"))
    # Fiery alpenglow sunlit western faces clipped cleanly above the glacier apron!
    c.poly("far_horizon", [(322, 102), (370, 56), (382, 88), (356, 120), (316, 118)], "#F6D4BC", a=0.86)
    c.poly("far_horizon", [(446, 78), (478, 36), (492, 76), (464, 112), (432, 108)], "#FAE0CA", a=0.90)
    c.poly("far_horizon", [(548, 80), (592, 42), (608, 84), (576, 108), (540, 112)], "#F4CEB6", a=0.86)
    # Continuous shadowed glacier apron across the triple massif saddles
    c.poly("far_horizon", [(252, 146), (316, 118), (376, 126), (438, 108), (506, 122), (576, 108), (644, 124), (710, 148), (684, 158), (268, 158)], "#DFE8F0", a=0.72)
    c.cirrus_streak(480, 134, 280, 5.2, "#F8EAE2", 0.24)
    # Emerald alpine meadows & spruce forested lower slopes
    c.path("mid_landmark", f"M212,{wl}Q318,144,442,158Q578,142,754,{wl}Z", "#2F5B42")
    for i in range(106):
        fx = 224 + ((i * 41 + (i // 6) * 19) % 518)
        fy = 152 + ((i * 11) % 34)
        c.ellipse("mid_landmark", fx, fy, 7.6 + (i % 3) * 2.4, 4.4 + (i % 2) * 1.6, "#264B37" if i % 2 else "#3A6E4E", a=0.90)

    # Curved 5-arch grey-granite ALPINE VIADUCT carrying the iconic crimson Swiss train!
    vy = 158.0
    c.rect("mid_landmark", 232, vy, 496, wl - vy + 2, "#A8A29A")
    for ai in range(6):
        ax = 250 + ai * 80
        c.path("mid_landmark", f"M{ax},{wl + 2}L{ax},{vy + 14}Q{ax + 26},{vy + 2},{ax + 52},{vy + 14}L{ax + 52},{wl + 2}Z", "#284B3C")
    for fi in range(62):
        c.rect("mid_landmark", 236 + ((fi * 31) % 484), vy + 3 + ((fi * 7) % 10), 4.8, 2.2, "#CCC4BA" if fi % 2 else "#78726C", a=0.45)
    # Subtle catenary wire & masts carrying the iconic crimson Swiss mountain train!
    for mx_p in (364, 480, 596):
        c.rect("mid_landmark", mx_p - 0.9, vy - 22, 1.8, 22, "#464C54")
    c.cable_quad("mid_landmark", 232, vy - 19, 480, vy - 18, 728, vy - 19, 0.7, "#3E444C", steps=14)
    # Classic crimson-and-cream Swiss mountain cogwheel train gliding over the viaduct!
    for ci, tx_c in enumerate([396, 456, 516]):
        c.rect("mid_landmark", tx_c, vy - 12.5, 54, 12.5, "#C83430", rx=2.0)
        c.rect("mid_landmark", tx_c + 2, vy - 5.2, 50, 2.2, "#F6F0E4")
        c.rect("mid_landmark", tx_c - 1, vy - 14.0, 56, 2.2, "#8A8E94", rx=1.0)
        for wx_t in (tx_c + 6, tx_c + 22, tx_c + 38):
            c.rect("mid_landmark", wx_t, vy - 10.5, 10, 4.6, "#243440", rx=0.8)
            c.rect("lit_night", wx_t + 1.0, vy - 9.8, 8.0, 3.2, "#FFF0B8", a=0.92)
    # Shimmering emerald-turquoise Lake Brienz foreground glimpse!
    c.rect("mid_water", 218, wl, 530, gy - wl, grad=lin_grad(218, wl, 218, gy, "#1D7F8F", "#124E5B"))
    for i in range(14):
        c.wave_glint("mid_water", 480 + ((i * 7) % 15) - 7, wl + 4 + i * 3.0, 134 - i * 5.8, 1.7, "#FFE2AC", 0.44 - i * 0.025)
    for i in range(290):
        c.wave_glint("mid_water", 224 + ((i * 79) % 514), wl + 2 + ((i * 15) % 40), 7 + (i % 4) * 5, 0.95, "#A8ECF0", 0.28 + (i % 3) * 0.06)


def _draw_chalet_and_kaserei(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Honey-larch Swiss GASTHOF Alpine Chalet (x=8..236)
    bx, bw, btop = 8.0, 228.0, 92.0
    c.rect("mid_architecture", bx + 34, btop - 42, 20, 44, "#746E68")
    for cx_s, cy_s, rx_s in [(bx + 46, btop - 50, 6.5), (bx + 56, btop - 57, 8.5), (bx + 70, btop - 64, 10.5)]:
        c.ellipse("sky_haze", cx_s, cy_s, rx_s, rx_s * 0.56, "#F6EEE6", a=0.34)
    # Deep wide overhanging Swiss slate-shingle gable roof + exposed purlins!
    c.poly("mid_architecture", [(bx - 12, btop + 6), (bx + bw * 0.5, btop - 32), (bx + bw + 12, btop + 6)], grad=lin_grad(bx, btop - 32, bx, btop + 6, "#4A5662", "#2E3842"))
    for vx_v in range(int(bx) + 6, int(bx + bw), 22):
        c.rect("mid_architecture", vx_v, btop + 2, 4.5, 4.8, "#5A3B24")
    # Honey-larch board siding + stone cellar plinth
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#C48A56", "#96643A"))
    for wy in range(int(btop) + 10, int(gy) - 48, 9):
        c.rect("mid_architecture", bx, wy, bw, 1.1, "#6A4224", a=0.40)
    c.rect("mid_architecture", bx, gy - 50, bw, 50, "#EAE0CE")
    # Red-shuttered upper windows + overflowing crimson geranium boxes!
    for wx in (bx + 24, bx + 98, bx + 170):
        c.rect("mid_architecture", wx - 4, btop + 16, 3.8, 30, "#A83630")
        c.rect("mid_architecture", wx + 34.2, btop + 16, 3.8, 30, "#A83630")
        c.rect("mid_architecture", wx, btop + 16, 34, 30, "#F6F0E4")
        c.rect("mid_architecture", wx + 2.2, btop + 18.5, 29.6, 25, "#243440")
        c.rect("mid_architecture", wx + 16.5, btop + 18, 1.0, 26, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, btop + 19, 28.4, 24, "#FFE29C", a=0.82)
        c.rect("lit_night", wx + 16.5, btop + 18.5, 1.0, 25, "#4A3222", a=0.88)
        c.rect("mid_architecture", wx - 1, btop + 45, 36, 5.5, "#6E4A2E", rx=0.8)
        for gi in range(5):
            c.ellipse("mid_architecture", wx + 4 + gi * 6.5, btop + 43.5, 3.2, 2.8, "#C83838" if gi % 2 == 0 else "#E65854")
    # Cozy fondue Gasthof ground floor!
    c.rect("mid_architecture", bx + 12, gy - 46, bw - 24, 46, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 44, bw - 28, 30, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for tb_x in (bx + 42, bx + 90):
            c.rect(layer_name, tb_x - 10, gy - 23, 20, 2.8, "#F2ECE0")
            c.rect(layer_name, tb_x - 1.2, gy - 20.5, 2.4, 7.0, "#4E3524")
            c.ellipse(layer_name, tb_x, gy - 25.2, 4.2, 2.6, "#C84A36")
        c.rect(layer_name, bx + 152, gy - 42, 26, 28, "#2F6652")
        c.rect(layer_name, bx + 156, gy - 38, 18, 16, "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#746C64" if layer_name == "mid_architecture" else "#56504A")
    for lp_x in (bx + 46, bx + 92, bx + 132):
        c.rect("lit_night", lp_x - 0.6, gy - 44, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 35, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 35, 10, "#FFE498", "#E89242", 0.30)

    # 2. Right: Cream-stucco Alpine KÄSEREI Cheese & Bakery Shop (x=728..952)
    px, pw, ptop = 728.0, 224.0, 92.0
    c.poly("mid_architecture", [(px - 8, ptop + 2), (px + 14, ptop - 22), (px + pw - 14, ptop - 22), (px + pw + 8, ptop + 2)], "#3E4A56")
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#F4EFE4", "#DCD3C2"))
    for fi in range(74):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 128), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9C8E7C", a=0.25)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#6E4A2E", "#B68052", "#3A2618")
    for wx in (px + 24, px + 92, px + 160):
        c.rect("mid_architecture", wx - 4, ptop + 14, 3.8, 34, "#2F6652")
        c.rect("mid_architecture", wx + 34.2, ptop + 14, 3.8, 34, "#2F6652")
        c.rect("mid_architecture", wx, ptop + 14, 34, 34, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ptop + 16.5, 29.6, 29, "#243440")
        c.rect("mid_architecture", wx + 16.5, ptop + 16.5, 1.0, 29, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 17, 28.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 16.5, ptop + 16.5, 1.0, 29, "#362820", a=0.88)
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        # Golden Emmental alpine cheese wheels stacked inside Käserei vitrine!
        for ci in range(4):
            c.ellipse(layer_name, px + 34 + ci * 18, gy - 21, 6.8, 4.8, "#E8BA46" if ci % 2 else "#D8A438")
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#2F6652")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#2F6652" if layer_name == "mid_architecture" else "#204638")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#C83430", "#FAF4E4", "#381212")


def _draw_alpine_lane_spruces_and_fountain(c: PlaceSceneCanvas) -> None:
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
    # Traditional Swiss wooden Brunnen water trough fountain + yellow Wanderweg signpost!
    c.rect("near_street", 292, gy - 12, 34, 11.5, "#6E4C34", rx=1.2)
    c.rect("near_street", 294, gy - 10.5, 30, 3.0, "#3898AE")
    c.rect("near_street", 296, gy - 26, 4.4, 16, "#5A3D28")
    c.rect("near_street", 300, gy - 22, 6.0, 1.6, "#3C3E44")
    c.rect("near_street", 304.5, gy - 20.5, 1.4, 11, "#8CD6E6", a=0.82)
    c.rect("near_street", 666, gy - 40, 2.8, 40, "#4E4E52")
    c.poly("near_street", [(668, gy - 38), (696, gy - 38), (702, gy - 34), (696, gy - 30), (668, gy - 30)], "#F0C438")
    c.poly("near_street", [(668, gy - 28), (646, gy - 28), (640, gy - 24), (646, gy - 20), (668, gy - 20)], "#F0C438")
    # Sculpted alpine Norway spruces framing Eiger, Mönch & Jungfrau!
    _alpine_spruce(c, 254, gy, 116, 44, 1)
    _alpine_spruce(c, 712, gy, 122, 46, 2)
    for lx in (238, 376, 584, 724):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_bernese_oberland() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ch/bernese_oberland",
        "Bernese Oberland",
        "Eiger, Mönch & Jungfrau · Alpine Viaduct · Swiss Gasthof · Käserei",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_jungfrau_and_viaduct(c)
    _draw_chalet_and_kaserei(c)
    _draw_alpine_lane_spruces_and_fountain(c)
    return c.to_scene_dict()
