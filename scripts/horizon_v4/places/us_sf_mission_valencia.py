"""#073 San Francisco · Mission · Valencia Street — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Sutro Tower, Green Bike Lane & Parklets (shard-02!):
  - Luminous California golden-peach-indigo dusk w/ sun shafts, wispy fog,
    crescent moon, drifting gulls & 32 Blue Hour twilight stars
  - Far Horizon: Sunlit olive-plum TWIN PEAKS slopes rising behind the street
  - HERO Landmark (cx=480): Iconic three-legged red-and-white steel lattice
    SUTRO TOWER (open truss bracing, tapered legs, horizontal decks & glowing
    crimson aviation warning beacons!)
  - Left Row: Sage-teal & bleached-cedar COFFEE ROASTER (copper pour-over bar,
    bean sacks, pendant globes!) + ochre-cream INDIE BOOKSHOP & ZINE GALLERY
    (colorful spine-lined shelves visible both Golden Hour & Blue Hour!)
  - Right Row: Charcoal-slate & mustard CUSTOM BIKE SHOP (2 silhouetted road
    bicycles hanging in wide glass rollup bay!) + dusty-coral CERAMIC & VINYL
    corner shop (terracotta vessels & colorful LP sleeves!)
  - Signature Foreground: Iconic green-painted VALENCIA ST. PROTECTED BIKE LANE
    (cream edge stripes, white soft-hit flex bollards & chevron marks!), timber
    curbside parklet w/ hanging ferns, London plane trees & granite flecks!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_twin_peaks_and_sutro(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 182, grad=lin_grad(0, 0, 0, 182, "#2A3566", "#FFBA8C", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 120, grad=lin_grad(0, 62, 0, 182, "#DD726C", "#FFE0A4", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 134, 186, 120, grad=rad_grad(480, 134, 186, "#FFF5D4", "#EC8260", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(384, 48, -22, 0.08), (480, 92, 0, 0.11), (576, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 178, sx + tilt, 0, "#FFE4B6", "#FFE4B6", a0, 0.0),
        )
    c.cirrus_streak(196, 22, 188, 3.0, "#FFE6CC", 0.30)
    c.cirrus_streak(732, 20, 194, 3.2, "#F5C6D4", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#686296", "#D08494", "#FFE0B8", a=0.38, seed=13)
    c.cumulus_bank(664, 42, 158, 14, "#605A8E", "#C27E92", "#FAD4B0", a=0.34, seed=41)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(408, 48, 0.64), (432, 40, 0.52), (538, 44, 0.62)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 217 + (i % 5) * 47 + 19) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # TWIN PEAKS rolling olive-plum ridges + dense pastel SF hillside rowhouse cluster + cypress tufts!
    c.path("far_horizon", "M320,192Q412,138,476,158Q530,132,640,174L640,234L320,234Z", "#6E6B7A", a=0.88)
    c.path("far_horizon", "M320,204Q418,162,486,174Q558,154,640,186L640,234L320,234Z", "#4D6356", a=0.96)
    for tx_c, ty_c, tr_c in [(384, 198, 7), (434, 186, 8), (470, 184, 7), (512, 188, 9), (582, 192, 8)]:
        c.ellipse("far_horizon", tx_c, ty_c, tr_c, tr_c * 0.72, "#395244", a=0.92)
    for hx_t, hy_t, hw_t, hcol, rcol in [
        (394, 192, 18, "#EAE0CE", "#8C5A48"), (414, 185, 16, "#D8A294", "#5A4E5C"),
        (444, 194, 17, "#9BB8AE", "#4A5A5C"), (492, 190, 16, "#E6CE9E", "#6E4E42"),
        (528, 182, 18, "#C6D0D4", "#465864"), (548, 188, 18, "#E8C882", "#7E4C3E"),
    ]:
        c.rect("far_horizon", hx_t, hy_t, hw_t, 26, hcol, a=0.92)
        c.poly("far_horizon", [(hx_t - 1.5, hy_t), (hx_t + hw_t * 0.5, hy_t - 7.5), (hx_t + hw_t + 1.5, hy_t)], rcol, a=0.92)
        for wx_h in (hx_t + 3, hx_t + hw_t - 6.5):
            c.rect("far_horizon", wx_h, hy_t + 4, 3.2, 4.4, "#464C58", a=0.80)
            c.rect("lit_night", wx_h + 0.3, hy_t + 4.3, 2.6, 3.8, "#FFE4A2", a=0.76)
    c.cirrus_streak(480, 150, 220, 6.2, "#F6EFEA", 0.24)

    # HERO LANDMARK (cx=480): Iconic 3-legged red-and-white lattice SUTRO TOWER!
    cx, base_y = 480.0, 158.0
    # Lower white legs tapering up to upper red steel truss frame + 3 needle antennas!
    legs = [(-22.0, -7.0), (0.0, 0.0), (22.0, 7.0)]
    for bx_o, tx_o in legs:
        x0, x1 = cx + bx_o, cx + tx_o * 1.45
        xm, ym = (x0 + x1) * 0.5, base_y - 54.0
        c.beam("mid_landmark", x0, base_y, xm, ym, 3.2, "#ECE6DC")
        c.beam("mid_landmark", xm, ym, x1, base_y - 102, 2.8, "#C84836")
        c.beam("mid_landmark", x1, base_y - 102, cx + tx_o * 1.15, base_y - 134, 1.3, "#ECE6DC")
    # Horizontal steel deck trusses & diagonal cross-bracing!
    for dy, hw, col in [(26, 20, "#ECE6DC"), (54, 16, "#C84836"), (78, 13, "#ECE6DC"), (102, 11.5, "#C84836")]:
        c.rect("mid_landmark", cx - hw, base_y - dy, hw * 2, 3.0, col)
    for dy0, hw0, dy1, hw1, bcol in [(0, 22, 26, 20, "#DFD9CE"), (26, 20, 54, 16, "#DFD9CE"), (54, 16, 78, 13, "#C84836"), (78, 13, 102, 11.5, "#C84836")]:
        c.beam("mid_landmark", cx - hw0, base_y - dy0, cx + hw1, base_y - dy1, 1.1, bcol)
        c.beam("mid_landmark", cx + hw0, base_y - dy0, cx - hw1, base_y - dy1, 1.1, bcol)
    # Glowing crimson aviation beacons at top of all 3 Sutro needle tips & mid-decks!
    for ax_o in (-8.2, 0.0, 8.2):
        c.ellipse("lit_night", cx + ax_o, base_y - 135, 2.0, 2.0, "#FF5C62", a=0.98)
        c.glow_halo(cx + ax_o, base_y - 135, 9, "#FF7A68", "#E63830", 0.36)
    for mx_b in (-16, 16):
        c.ellipse("lit_night", cx + mx_b, base_y - 54, 1.5, 1.5, "#FF5C62", a=0.92)


def _draw_left_roaster_and_bookshop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Sage-Teal & Cedar COFFEE ROASTER (x=8..180)
    rx, rw, rtop = 8.0, 172.0, 108.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#4C7D76", "#325A56"))
    for fi in range(64):
        c.rect("mid_architecture", rx + 4 + ((fi * 29) % 162), rtop + 6 + ((fi * 17) % 116), 3.8, 1.3, "#78ABA2" if fi % 2 else "#22423E", a=0.26)
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.2, "#EFE4D2", "#FFFFFF", "#264642")
    for wx in (rx + 18, rx + 72, rx + 126):
        c.rect("mid_architecture", wx - 5.5, rtop + 15, 4.8, 30, "#2A4642")
        c.rect("mid_architecture", wx + 28.7, rtop + 15, 4.8, 30, "#2A4642")
        c.rect("mid_architecture", wx, rtop + 14, 28, 32, "#EFE4D2")
        c.rect("mid_architecture", wx + 2.2, rtop + 16.5, 23.6, 27, "#242A2E")
        c.rect("lit_night", wx + 2.8, rtop + 17.2, 22.4, 25.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 13.5, rtop + 16.5, 1.0, 27, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 1.5, rtop + 45.5, 31, 3.2, "#6E4A34")
        c.ellipse("mid_architecture", wx + 8, rtop + 44.5, 3.2, 2.0, "#4A784C")
        c.ellipse("mid_architecture", wx + 20, rtop + 44.5, 3.0, 1.9, "#D86A5E")
    # Glowing espresso pour-over counter + copper roaster drum + grounded bean sacks & menu!
    c.rect("mid_architecture", rx + 10, gy - 54, rw - 20, 54, "#241E1C")
    c.rect("mid_architecture", rx + 12, gy - 52, rw - 24, 38, "#5A4234", a=0.72)
    c.rect("lit_night", rx + 12, gy - 52, rw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, rx + 26, gy - 36, 28, 18, "#B86F3E", rx=2.0)
        c.rect(layer_name, rx + 30, gy - 41, 6, 6, "#88502C")
        c.rect(layer_name, rx + 64, gy - 17, 46, 2.6, "#5C3A26")
        for sx_b in (rx + 72, rx + 87, rx + 102):
            c.rect(layer_name, sx_b - 5.2, gy - 27, 10.4, 10.5, "#BFA06B", rx=3.2)
            c.rect(layer_name, sx_b - 3.6, gy - 25.5, 7.2, 2.2, "#8C5438")
        c.rect(layer_name, rx + 70, gy - 44, 32, 11, "#2A3236")
        c.rect(layer_name, rx + 73, gy - 40, 26, 1.3, "#F2E6C8")
        c.rect(layer_name, rx + 73, gy - 36.5, 18, 1.2, "#E8BA54")
        c.rect(layer_name, rx + 122, gy - 50, 24, 36, "#4A3224")
        c.rect(layer_name, rx + 125, gy - 46, 18, 22, "#FFE6A4", a=0.84)
    c.rect("mid_architecture", rx + 12, gy - 14, rw - 24, 14, "#6E4A34")
    c.rect("lit_night", rx + 12, gy - 14, rw - 24, 14, "#543624", a=0.92)
    for lp_x in (rx + 46, rx + 92):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 4, gy - 68, rw - 8, 15, 11, "#3B2820", "#F8F0E0", "#1E1614")

    # 2. Ochre-Cream INDIE BOOKSHOP & ZINE GALLERY (x=186..354)
    bx, bw, btop = 186.0, 168.0, 114.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#E8D2A4", "#C8B080"))
    for bi in range(60):
        c.rect("mid_architecture", bx + 4 + ((bi * 29) % 158), btop + 6 + ((bi * 17) % 108), 3.8, 1.3, "#FFF6DE" if bi % 2 else "#9A8254", a=0.26)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.2, "#9E3C3C", "#F6E8CC", "#682626")
    for wx in (bx + 18, bx + 72, bx + 124):
        c.rect("mid_architecture", wx, btop + 14, 28, 28, "#F8F0DC")
        c.rect("mid_architecture", wx + 2.2, btop + 16.5, 23.6, 23, "#242A2E")
        c.rect("lit_night", wx + 2.8, btop + 17.2, 22.4, 21.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 13.5, btop + 16.5, 1.0, 23, "#362820", a=0.88)
    # Wide bookshop display window packed w/ colorful spines visible day & night!
    c.rect("mid_architecture", bx + 10, gy - 54, bw - 20, 54, "#24221E")
    c.rect("mid_architecture", bx + 12, gy - 52, bw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", bx + 12, gy - 52, bw - 24, 38, "#FFD888", a=0.82)
    for sh_y in (gy - 39, gy - 28):
        c.rect("mid_architecture", bx + 16, sh_y, 82, 1.8, "#3C261A")
        c.rect("lit_night", bx + 16, sh_y, 82, 1.8, "#5A3828", a=0.92)
        for bi in range(11):
            bcol = ["#3B7A8C", "#B84448", "#4A7C50", "#D89A3C", "#6E4A7E"][(bi + int(sh_y)) % 5]
            bh = 7.4 + (bi % 2) * 2.0
            c.rect("mid_architecture", bx + 18 + bi * 7.2, sh_y - bh, 5.2, bh, bcol)
            c.rect("lit_night", bx + 18 + bi * 7.2, sh_y - bh, 5.2, bh, bcol, a=0.90)
    c.rect("mid_architecture", bx + 114, gy - 50, 26, 50, "#7C3230")
    c.rect("lit_night", bx + 117, gy - 46, 20, 26, "#FFE6A4", a=0.90)
    c.rect("mid_architecture", bx + 12, gy - 14, bw - 24, 14, "#6E3A36")
    c.rect("lit_night", bx + 12, gy - 14, bw - 24, 14, "#542B28", a=0.92)
    for lp_x in (bx + 46, bx + 86):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 4, gy - 68, bw - 8, 15, 11, "#9E3C3C", "#F8F0E0", "#2A1616")


def _draw_right_bikeshop_and_ceramic(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Charcoal-Slate & Mustard CUSTOM BIKE SHOP (x=606..780)
    kx, kw, ktop = 606.0, 174.0, 110.0
    c.rect("mid_architecture", kx, ktop, kw, gy - ktop, grad=lin_grad(kx, ktop, kx + kw, ktop, "#434A54", "#2E343C"))
    for fi in range(60):
        c.rect("mid_architecture", kx + 4 + ((fi * 29) % 164), ktop + 6 + ((fi * 17) % 112), 4.0, 1.3, "#6C7480" if fi % 2 else "#1C2026", a=0.26)
    c.rect("mid_architecture", kx - 2, ktop - 6, kw + 4, 6.2, "#D89A3C")
    for wx in (kx + 18, kx + 76, kx + 132):
        c.rect("mid_architecture", wx, ktop + 14, 28, 28, "#D89A3C")
        c.rect("mid_architecture", wx + 2.2, ktop + 16.5, 23.6, 23, "#242A2E")
        c.rect("lit_night", wx + 2.8, ktop + 17.2, 22.4, 21.6, "#FFE29C", a=0.80)
    # Wide illuminated garage rollup window w/ 2 hanging road bikes (re-asserted on lit_night!)
    c.rect("mid_architecture", kx + 12, gy - 58, kw - 24, 58, "#1E2226")
    c.rect("mid_architecture", kx + 14, gy - 56, kw - 28, 44, "#4A423A", a=0.72)
    c.rect("lit_night", kx + 14, gy - 56, kw - 28, 44, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for bcx, fcol in [(kx + 56, "#C84B3E"), (kx + 118, "#3B7A8C")]:
            for wx_o in (-10.5, 10.5):
                c.ellipse(layer_name, bcx + wx_o, gy - 26, 6.8, 6.8, "#22262A")
                c.ellipse(layer_name, bcx + wx_o, gy - 26, 4.8, 4.8, "#6E6254")
            c.beam(layer_name, bcx - 10.5, gy - 26, bcx, gy - 26, 1.5, fcol)
            c.beam(layer_name, bcx - 10.5, gy - 26, bcx - 4, gy - 36, 1.5, fcol)
            c.beam(layer_name, bcx, gy - 26, bcx + 8, gy - 36, 1.5, fcol)
            c.beam(layer_name, bcx - 4, gy - 36, bcx + 8, gy - 36, 1.5, fcol)
            c.beam(layer_name, bcx + 8, gy - 36, bcx + 10.5, gy - 26, 1.5, fcol)
            c.rect(layer_name, bcx - 6.8, gy - 38.2, 5.2, 1.8, "#3A2820")
            c.beam(layer_name, bcx + 8, gy - 36, bcx + 6.5, gy - 41, 1.3, "#2A2E34")
    # Edison market string lights draped across bike-shop loft rollup!
    c.cable_quad("mid_architecture", kx + 10, gy - 62, kx + kw * 0.5, gy - 54, kx + kw - 10, gy - 62, 1.0, "#242424", steps=12)
    for fi in range(6):
        t = (fi + 1) / 7.0
        fx_b = kx + 10 + (kw - 20) * t
        fy_b = (1 - t) ** 2 * (gy - 62) + 2 * (1 - t) * t * (gy - 54) + t * t * (gy - 62)
        c.ellipse("mid_architecture", fx_b, fy_b + 2.0, 1.8, 2.0, "#FFF4C4")
        c.ellipse("lit_night", fx_b, fy_b + 2.0, 2.2, 2.4, "#FFE89C", a=0.96)
    c.rect("mid_architecture", kx + 14, gy - 12, kw - 28, 12, "#2A3036")
    c.rect("lit_night", kx + 14, gy - 12, kw - 28, 12, "#20242A", a=0.92)
    for lp_x in (kx + 56, kx + 118):
        c.rect("lit_night", lp_x - 0.6, gy - 56, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 47, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 47, 10, "#FFE498", "#E89242", 0.30)

    # 2. Dusty-Coral & Cream CERAMIC & VINYL Corner Shop (x=786..954)
    vx, vw, vtop = 786.0, 168.0, 104.0
    c.rect("mid_architecture", vx, vtop, vw, gy - vtop, grad=lin_grad(vx, vtop, vx + vw, vtop, "#D88980", "#AC635E"))
    for fi in range(56):
        c.rect("mid_architecture", vx + 4 + ((fi * 29) % 158), vtop + 6 + ((fi * 17) % 120), 3.8, 1.3, "#F2B2AA" if fi % 2 else "#804240", a=0.26)
    c.cornice_dentils("mid_architecture", vx - 2, vtop - 3, vw + 4, 6.2, "#F6EFE0", "#FFFFFF", "#763C38")
    for wx in (vx + 18, vx + 72, vx + 124):
        c.rect("mid_architecture", wx, vtop + 14, 28, 32, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, vtop + 16.5, 23.6, 27, "#242A2E")
        c.rect("lit_night", wx + 2.8, vtop + 17.2, 22.4, 25.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 13.5, vtop + 16.5, 1.0, 27, "#362820", a=0.88)
    c.rect("mid_architecture", vx + 10, gy - 54, vw - 20, 54, "#24201E")
    c.rect("mid_architecture", vx + 12, gy - 52, vw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", vx + 12, gy - 52, vw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for cx_v, vh, vcol in [(vx + 32, 13, "#EAE2D2"), (vx + 46, 10, "#C45E48"), (vx + 60, 15, "#427A82")]:
            c.ellipse(layer_name, cx_v, gy - 20, 4.2, vh * 0.5, vcol, a=0.90)
        for li, lcol in enumerate(["#E8B03C", "#7C4E94", "#D84E4E"]):
            c.rect(layer_name, vx + 94 + li * 16, gy - 32, 12, 12, lcol, a=0.90)
    c.rect("mid_architecture", vx + 12, gy - 14, vw - 24, 14, "#4A5E56")
    c.rect("lit_night", vx + 12, gy - 14, vw - 24, 14, "#364640", a=0.92)
    c.scalloped_awning("mid_architecture", vx + 4, gy - 68, vw - 8, 15, 11, "#3B6B5C", "#F8F0E0", "#1E2420")


def _draw_bike_lane_parklet_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid SF granite sidewalk + ICONIC GREEN VALENCIA ST. PROTECTED BIKE LANE!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#BCB6AE", "#7E7E7A"))
    for jx in range(44, int(PLACE_VB_W), 76):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#62605C", a=0.34)
    for jy in (gy + 19, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.26)
    # Green-painted bike lane ribbon along street edge (gy+2..gy+18) w/ cream edge lines & chevrons!
    c.rect("ground_surface", 0, gy + 2, PLACE_VB_W, 15, "#3B8B6C", a=0.84)
    c.rect("ground_surface", 0, gy + 2, PLACE_VB_W, 1.6, "#F4F0E6", a=0.80)
    for dx in range(18, int(PLACE_VB_W), 38):
        c.rect("ground_surface", dx, gy + 15.8, 22, 1.6, "#F4F0E6", a=0.78)
    for cx_m in (128, 324, 540, 742):
        c.poly("ground_surface", [(cx_m, gy + 7), (cx_m + 10, gy + 9.5), (cx_m, gy + 12), (cx_m + 3, gy + 9.5)], "#F4F0E6", a=0.66)
    for i in range(810):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 20 + ((i * 31 + (i // 17) * 13) % 65)
        col = "#F4EEE2" if i % 3 else "#565856" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    for li in range(22):
        lx_f = 22 + ((li * 107) % 916)
        ly_f = gy + 21 + ((li * 17) % 14)
        c.ellipse("ground_surface", lx_f, ly_f, 2.1, 1.0, "#C48A46" if li % 2 else "#5D8054", a=0.56)

    # Signature timber slatted Valencia St. CURBSIDE PARKLET (re-asserted on lit_night so glow never washes out!)
    px, pw = 622.0, 102.0
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, px, gy - 12, pw, 12.5, "#8E5E38")
        for sx in range(int(px) + 6, int(px + pw) - 4, 8):
            c.rect(layer_name, sx, gy - 11, 2.0, 11, "#6A4224")
        c.rect(layer_name, px - 2, gy - 13.5, pw + 4, 2.5, "#B07C4E")
        for fx_p in (px + 14, px + pw - 14):
            c.ellipse(layer_name, fx_p, gy - 16, 8.5, 4.8, "#467048")
            c.ellipse(layer_name, fx_p - 2, gy - 17.5, 4.8, 3.0, "#689868")
    # Small white soft-hit bike lane flex bollards along lane edge
    for bx_p in (228, 344, 578, 766):
        c.rect("near_street", bx_p - 1.2, gy - 8, 2.4, 9, "#F4F0E8")
        c.rect("near_street", bx_p - 1.4, gy - 6.5, 2.8, 1.4, "#D86A3C")
    # Lush London plane street trees flanking Sutro Tower vista!
    c.botanical_tree(366, gy + 2, 114, 28, 19, "#2E4A3E", "#466E50", "#689668", "#8AB882", "#544236", "#826E5C", seed=17, bounce_glow=True)
    c.botanical_tree(596, gy + 2, 110, 27, 18, "#304C3C", "#487052", "#6A9868", "#8EBA84", "#544236", "#826E5C", seed=53, bounce_glow=True)
    # Vintage SF acorn globe streetlamps
    for lx in (184, 392, 588):
        c.rect("near_street", lx - 1.8, 158, 3.6, gy - 156, "#243638")
        c.rect("near_street", lx - 5.2, 156, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 151, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 151, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 151, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_valencia() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/sf/mission/valencia",
        "Valencia Street",
        "Sutro Tower · Green Bike Lane · Parklet · Roaster · Bike Shop",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_twin_peaks_and_sutro(c)
    _draw_left_roaster_and_bookshop(c)
    _draw_right_bikeshop_and_ceramic(c)
    _draw_bike_lane_parklet_and_promenade(c)
    return c.to_scene_dict()
