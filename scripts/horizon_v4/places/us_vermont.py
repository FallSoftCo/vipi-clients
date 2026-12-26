"""#076 Vermont, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Green Mountains, Red Dairy Barn & Silo (shard-02!):
  - Luminous crisp New England autumn amber-rose-violet dusk w/ sun shafts,
    valley mist ribbon, crescent moon, drifting geese & 32 Blue Hour stars
  - Far Horizon: Layered GREEN MOUNTAINS rolling slopes dappled w/ crimson,
    ochre & russet autumn maple foliage patches!
  - HERO Left Architecture (x=10..274): Classic weathered-crimson gambrel-roof
    RED DAIRY BARN (white X-braced hayloft & sliding doors, louvered cupola w/
    golden weathervane!) + tall cylindrical FIELDSTONE SILO w/ galvanized dome!
  - Center Pasture: Rolling emerald-gold hay meadow, split-rail cedar fence,
    round golden hay bales & peaceful black-and-white grazing HOLSTEIN COW!
  - Right Row: Historic white clapboard VILLAGE SCHOOLHOUSE w/ bell belfry &
    slate roof + timber CIDER MILL & FARMSTAND (crimson/gold apple crates &
    warm cider jugs!)
  - Foreground: Fiery crimson/amber autumn sugar maples, gravel country lane
    (740 flecks!) & scattered fallen autumn maple leaves!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_green_mountains(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 184, grad=lin_grad(0, 0, 0, 184, "#293566", "#FFBE88", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 122, grad=lin_grad(0, 62, 0, 184, "#DC746A", "#FFE0A4", 0.0, 0.34))
    c.ellipse("sky_haze", 470, 134, 188, 118, grad=rad_grad(470, 134, 188, "#FFF5D6", "#EC825E", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(374, 48, -22, 0.08), (470, 92, 0, 0.11), (566, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 178, sx + tilt, 0, "#FFE4B6", "#FFE4B6", a0, 0.0),
        )
    c.cirrus_streak(196, 22, 188, 3.0, "#FFE6CC", 0.30)
    c.cirrus_streak(732, 20, 196, 3.2, "#F5C6D4", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#686296", "#CE8494", "#FFE0B8", a=0.38, seed=17)
    c.cumulus_bank(668, 42, 158, 14, "#605A8E", "#C27E92", "#FAD4B0", a=0.34, seed=41)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    # V-formation migrating autumn Canada geese
    for bx, by, s in [(386, 48, 0.68), (402, 42, 0.60), (418, 38, 0.54), (408, 52, 0.56)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.70,
        )
    for i in range(32):
        sx = 22 + ((i * 213 + (i % 5) * 47 + 19) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Layered rolling GREEN MOUNTAINS w/ patchwork crimson/ochre/amber autumn groves!
    c.path("far_horizon", "M0,186Q160,118,320,142Q480,108,640,136Q800,112,960,150L960,234L0,234Z", "#5C6878", a=0.88)
    c.path("far_horizon", "M0,200Q180,142,360,162Q510,134,670,156Q820,136,960,174L960,234L0,234Z", "#526952", a=0.96)
    fol_cols = ["#C45A38", "#D88E38", "#A43E32", "#E2B246", "#5D784A", "#9E3A28", "#C87A2E"]
    for i in range(135):
        fx = 22 + ((i * 71 + (i // 7) * 19) % 916)
        fy = 148 + ((i * 17 + (i // 11) * 13) % 44)
        c.ellipse("far_horizon", fx, fy, 9 + (i % 4) * 3.5, 5.2 + (i % 2) * 2.2, fol_cols[i % len(fol_cols)], a=0.76)
    c.cirrus_streak(468, 166, 260, 6.2, "#F6F0E8", 0.24)
    # Lush emerald-ochre Vermont hay pasture slope + meadow wildflowers behind fence!
    c.path("far_horizon", f"M264,{gy}Q454,{gy - 30},646,{gy - 10}L646,{gy + 4}L264,{gy + 4}Z", "#6E8848")
    for wi in range(60):
        wx_f = 282 + ((wi * 53) % 344)
        wy_f = gy - 4 - ((wi * 11) % 14)
        c.ellipse("far_horizon", wx_f, wy_f, 1.8, 1.4, "#F2C852" if wi % 3 else "#FAF0D6" if wi % 2 else "#D87A48", a=0.80)


def _draw_red_barn_and_pasture(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Tall Cylindrical FIELDSTONE SILO w/ galvanized ribbed steel dome (x=218..264)
    sx, sw, stop = 218.0, 44.0, 96.0
    c.rect("mid_landmark", sx, stop, sw, gy - stop, grad=lin_grad(sx, stop, sx + sw, stop, "#A6A298", "#74726B"))
    for fi in range(62):
        c.rect("mid_landmark", sx + 3 + ((fi * 17) % 36), stop + 5 + ((fi * 13) % 124), 4.6, 2.2, "#C8C2B8" if fi % 2 else "#5C5852", a=0.45)
    for hy in range(int(stop) + 12, int(gy) - 8, 16):
        c.rect("mid_landmark", sx, hy, sw, 1.4, "#4A4844", a=0.62)
    # Ribbed galvanized dome cap + ladder chute
    c.path("mid_landmark", f"M{_r(sx - 2)},{_r(stop)}Q{_r(sx + sw * 0.5)},{_r(stop - 34)},{_r(sx + sw + 2)},{_r(stop)}Z", "#C4C9CE")
    c.path("mid_landmark", f"M{_r(sx - 2)},{_r(stop)}Q{_r(sx + sw * 0.5)},{_r(stop - 34)},{_r(sx + sw * 0.5)},{_r(stop)}Z", "#E6EAEE")
    c.rect("mid_landmark", sx - 2, stop - 1.5, sw + 4, 3.0, "#7E848A")
    for ox in (sx + 11, sx + 22, sx + 33):
        c.cable_quad("mid_landmark", ox, stop, (ox + sx + sw * 0.5) * 0.5, stop - 14, sx + sw * 0.5, stop - 18, 0.9, "#888E94", steps=6)

    # 2. Classic Crimson Gambrel-Roof RED DAIRY BARN (x=12..218)
    bx, bw, btop = 12.0, 206.0, 128.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#A63832", "#7C2622"))
    for vx in range(int(bx) + 6, int(bx + bw) - 4, 8):
        c.rect("mid_architecture", vx, btop + 4, 1.2, gy - btop - 4, "#5E1A18", a=0.38)
    for fi in range(72):
        c.rect("mid_architecture", bx + 6 + ((fi * 29) % 192), btop + 8 + ((fi * 17) % 86), 4.0, 1.4, "#D25C52" if fi % 2 else "#641C18", a=0.30)
    # Iconic gambrel barn roof + slate shingle flecks + white fascia trim!
    c.poly("mid_architecture", [(bx - 6, btop), (bx + 26, btop - 32), (bx + bw * 0.5, btop - 52), (bx + bw - 26, btop - 32), (bx + bw + 6, btop)], "#363A42")
    c.poly("mid_architecture", [(bx - 6, btop), (bx + 26, btop - 32), (bx + bw * 0.5, btop - 52), (bx + bw * 0.5, btop)], "#4A505A")
    for si in range(44):
        sx_r = bx + 18 + ((si * 37) % 168)
        sy_r = btop - 10 - ((si * 13) % 24)
        c.rect("mid_architecture", sx_r, sy_r, 4.4, 1.6, "#646C78" if si % 2 else "#26282E", a=0.34)
    c.poly("mid_architecture", [(bx + 8, btop), (bx + 32, btop - 28), (bx + bw * 0.5, btop - 45), (bx + bw - 32, btop - 28), (bx + bw - 8, btop)], "#A63832")
    c.rect("mid_architecture", bx - 2, btop - 2, bw + 4, 3.2, "#F6F0E4")
    # Louvered white barn cupola + golden weathervane!
    cx_b = bx + bw * 0.5
    c.rect("mid_architecture", cx_b - 13, btop - 66, 26, 18, "#F2ECE0")
    for ly in range(int(btop) - 62, int(btop) - 52, 4):
        c.rect("mid_architecture", cx_b - 9, ly, 18, 1.8, "#4A4E56")
    c.poly("mid_architecture", [(cx_b - 16, btop - 66), (cx_b, btop - 80), (cx_b + 16, btop - 66)], "#363A42")
    c.rect("mid_architecture", cx_b - 0.8, btop - 92, 1.6, 13, "#DFB858")
    c.beam("mid_architecture", cx_b - 6, btop - 86, cx_b + 6, btop - 86, 1.4, "#DFB858")
    # Upper white X-braced hayloft door + warm glowing hayloft lantern!
    c.rect("mid_architecture", cx_b - 22, btop - 24, 44, 34, "#8E2C26")
    c.rect("mid_architecture", cx_b - 22, btop - 24, 44, 2.8, "#F6F0E4")
    c.rect("mid_architecture", cx_b - 22, btop + 7.2, 44, 2.8, "#F6F0E4")
    c.rect("mid_architecture", cx_b - 22, btop - 24, 2.8, 34, "#F6F0E4")
    c.rect("mid_architecture", cx_b + 19.2, btop - 24, 2.8, 34, "#F6F0E4")
    c.beam("mid_architecture", cx_b - 20, btop - 22, cx_b + 20, btop + 8, 2.4, "#F6F0E4")
    c.beam("mid_architecture", cx_b + 20, btop - 22, cx_b - 20, btop + 8, 2.4, "#F6F0E4")
    # Lower double sliding barn doors + flanking glowing stall windows!
    c.rect("mid_architecture", cx_b - 36, gy - 54, 72, 54, "#882822")
    for ox in (-36, -1.5, 33):
        c.rect("mid_architecture", cx_b + ox, gy - 54, 3.0, 54, "#F6F0E4")
    c.rect("mid_architecture", cx_b - 36, gy - 54, 72, 3.2, "#F6F0E4")
    for sgn in (-1, 1):
        x0 = cx_b + sgn * 18
        c.beam("mid_architecture", x0 - 16, gy - 52, x0 + 16, gy - 2, 2.2, "#F6F0E4")
        c.beam("mid_architecture", x0 + 16, gy - 52, x0 - 16, gy - 2, 2.2, "#F6F0E4")
    for wx in (bx + 24, bx + bw - 52):
        c.rect("mid_architecture", wx, gy - 44, 28, 24, "#F6F0E4")
        c.rect("mid_architecture", wx + 2.4, gy - 41.6, 23.2, 19.2, "#242A2E")
        c.rect("lit_night", wx + 3.0, gy - 41.0, 22, 18, "#FFE29C", a=0.82)
        c.rect("lit_night", wx + 13.5, gy - 41.6, 1.0, 19.2, "#442820", a=0.88)
        c.rect("lit_night", wx + 3.0, gy - 32.5, 22, 0.9, "#442820", a=0.80)
    c.ellipse("lit_night", cx_b, gy - 61, 3.2, 3.2, "#FFF4C4", a=0.96)
    c.glow_halo(cx_b, gy - 61, 18, "#FFE498", "#F09E4A", 0.34)

    # Dry-stone New England field wall + split-rail cedar fence + hay bales + 2 HOLSTEIN COWS!
    for si in range(52):
        sx_w = 276 + ((si * 23) % 352)
        sy_w = gy - 4 - (si % 3) * 2.2
        c.ellipse("mid_landmark", sx_w, sy_w, 4.4 + (si % 2) * 1.4, 2.4, "#9A948A" if si % 3 else "#6E6A62" if si % 2 else "#B8B2A6")
    for fx_p in range(278, 634, 42):
        c.rect("near_street", fx_p - 1.8, gy - 20, 3.6, 21, "#6E543E")
    for ry in (gy - 16, gy - 9):
        c.rect("near_street", 278, ry, 354, 2.2, "#8A6E54")
    # Golden coiled round hay bales seated cleanly in pasture
    for hx_b, hy_b, hr in [(336, gy - 11, 11.5), (362, gy - 10, 10.0), (546, gy - 11, 11.5)]:
        c.ellipse("mid_landmark", hx_b, hy_b, hr, hr * 0.92, "#D8B058")
        c.ellipse("mid_landmark", hx_b, hy_b, hr * 0.66, hr * 0.60, "#BF9642")
        c.ellipse("mid_landmark", hx_b, hy_b, hr * 0.34, hr * 0.30, "#A47E32")
    # Two peaceful black-and-white grazing Holstein dairy cows (x=408 & x=582, clear of 470!)
    for cx_w, cy_w, flip in [(408.0, gy - 16.0, 1), (582.0, gy - 15.0, -1)]:
        c.ellipse("mid_landmark", cx_w, cy_w, 12.5, 7.6, "#F6F2EA")
        c.ellipse("mid_landmark", cx_w - 4 * flip, cy_w - 2.2, 4.4, 3.2, "#24262B")
        c.ellipse("mid_landmark", cx_w + 5 * flip, cy_w + 1.0, 3.8, 3.0, "#24262B")
        c.ellipse("mid_landmark", cx_w + 13 * flip, cy_w - 3.6, 4.8, 3.8, "#F6F2EA")
        c.ellipse("mid_landmark", cx_w + 15.8 * flip, cy_w - 2.8, 2.2, 1.8, "#E0A4A0")
        for lx_c in (cx_w - 8, cx_w - 3, cx_w + 4, cx_w + 9):
            c.rect("mid_landmark", lx_c, cy_w + 5, 2.2, 9.0, "#24262B")


def _draw_schoolhouse_and_cider_mill(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Historic White Clapboard VILLAGE SCHOOLHOUSE w/ belfry (x=638..792)
    sx, sw, stop = 638.0, 154.0, 126.0
    c.rect("mid_architecture", sx, stop, sw, gy - stop, grad=lin_grad(sx, stop, sx + sw, stop, "#F6F0E4", "#DCD4C4"))
    for sy in range(int(stop) + 6, int(gy) - 4, 6):
        c.rect("mid_architecture", sx, sy, sw, 0.8, "#BFB6A6", a=0.42)
    c.rect("mid_architecture", sx, gy - 10, sw, 10, "#8A847A")
    for fi in range(38):
        c.rect("mid_architecture", sx + 4 + ((fi * 23) % 144), stop + 6 + ((fi * 17) % 88), 3.6, 1.2, "#FFFFFF" if fi % 2 else "#B4ACA0", a=0.30)
    c.poly("mid_architecture", [(sx - 5, stop), (sx + sw * 0.5, stop - 34), (sx + sw + 5, stop)], "#3C4650")
    c.poly("mid_architecture", [(sx - 5, stop), (sx + sw * 0.5, stop - 34), (sx + sw * 0.5, stop)], "#52606C")
    # Wooden bell belfry & bronze bell + weathervane!
    cx_s = sx + sw * 0.5
    c.rect("mid_architecture", cx_s - 14, stop - 52, 28, 22, "#F6F0E4")
    c.rect("mid_architecture", cx_s - 7, stop - 48, 14, 14, "#3A4048", rx=4.0)
    c.poly("mid_architecture", [(cx_s - 4.5, stop - 38), (cx_s - 2.5, stop - 45), (cx_s + 2.5, stop - 45), (cx_s + 4.5, stop - 38)], "#C69A4A")
    c.poly("mid_architecture", [(cx_s - 16, stop - 52), (cx_s, stop - 70), (cx_s + 16, stop - 52)], "#3C4650")
    c.rect("mid_architecture", cx_s - 0.8, stop - 80, 1.6, 11, "#DFB858")
    # Tall glowing schoolhouse windows w/ green shutters + recessed red front door!
    for wx in (sx + 16, sx + 108):
        c.rect("mid_architecture", wx - 5.5, gy - 68, 4.8, 42, "#355C46")
        c.rect("mid_architecture", wx + 30.7, gy - 68, 4.8, 42, "#355C46")
        c.rect("mid_architecture", wx, gy - 68, 30, 42, "#262C30")
        c.rect("lit_night", wx + 2.2, gy - 65.8, 25.6, 37.6, "#FFE29C", a=0.82)
        c.rect("lit_night", wx + 14.5, gy - 65.8, 1.0, 37.6, "#382820", a=0.88)
        c.rect("lit_night", wx + 2.2, gy - 47.0, 25.6, 1.0, "#382820", a=0.82)
    c.rect("mid_architecture", cx_s - 15, gy - 50, 30, 50, "#9E3430")
    c.rect("lit_night", cx_s - 10, gy - 44, 20, 18, "#FFE6A4", a=0.88)
    c.ellipse("lit_night", cx_s, gy - 58, 3.0, 3.0, "#FFF4C4", a=0.96)
    c.glow_halo(cx_s, gy - 58, 14, "#FFE498", "#F09E4A", 0.30)

    # 2. Weathered Timber CIDER MILL & APPLE FARMSTAND (x=800..954)
    mx, mw, mtop = 800.0, 154.0, 128.0
    c.rect("mid_architecture", mx, mtop, mw, gy - mtop, grad=lin_grad(mx, mtop, mx + mw, mtop, "#9E7852", "#725438"))
    for vx in range(int(mx) + 6, int(mx + mw) - 4, 8):
        c.rect("mid_architecture", vx, mtop + 4, 1.2, gy - mtop - 4, "#543B26", a=0.38)
    for fi in range(44):
        c.rect("mid_architecture", mx + 5 + ((fi * 23) % 142), mtop + 6 + ((fi * 13) % 84), 3.8, 1.2, "#C49A6E" if fi % 2 else "#4A3420", a=0.28)
    c.poly("mid_architecture", [(mx - 4, mtop), (mx + mw * 0.5, mtop - 26), (mx + mw + 4, mtop)], "#3E3834")
    c.rect("mid_architecture", mx + 10, gy - 54, mw - 20, 54, "#241E1C")
    c.rect("mid_architecture", mx + 12, gy - 52, mw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", mx + 12, gy - 52, mw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for ji in range(3):
            c.rect(layer_name, mx + 26 + ji * 16, gy - 26, 9.5, 11, "#C97E32", rx=2.2)
            c.rect(layer_name, mx + 28.5 + ji * 16, gy - 29, 4.5, 3.2, "#EFEAE0")
        c.rect(layer_name, mx + 92, gy - 50, 26, 36, "#4A3224")
        c.rect(layer_name, mx + 95, gy - 46, 20, 22, "#FFE6A4", a=0.84)
    c.rect("mid_architecture", mx + 12, gy - 14, mw - 24, 14, "#6A4B32")
    c.rect("lit_night", mx + 12, gy - 14, mw - 24, 14, "#4E3622", a=0.92)
    for lp_x in (mx + 46, mx + 104):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", mx + 4, gy - 68, mw - 8, 15, 9, "#9E3C2E", "#F6ECDC", "#261614")
    # Slatted wooden outdoor apple crates right of tuxedo cat (re-asserted on lit_night!)
    for layer_name in ("near_street", "lit_night"):
        for bi, acol in enumerate(["#C83A32", "#E2B246", "#B8322E"]):
            bx_c = 868.0 + bi * 24.0
            c.rect(layer_name, bx_c, gy - 11, 20, 11.5, "#8E643E")
            for ai in range(3):
                c.ellipse(layer_name, bx_c + 4.5 + ai * 5.2, gy - 12.2, 2.6, 2.4, acol)


def _draw_maples_and_gravel_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid warm Vermont gravel country lane + scattered crimson & gold maple leaves!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C4B49A", "#867A68"))
    for i in range(790):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4E8CE" if i % 3 else "#5C5448" if i % 2 else "#A4947A"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.34 if i % 2 else 0.24)
    for li in range(42):
        lx_f = 18 + ((li * 83) % 924)
        ly_f = gy + 2 + ((li * 17) % 24)
        col_l = ["#C84830", "#E29A38", "#A63228", "#EEBF48"][li % 4]
        c.ellipse("ground_surface", lx_f, ly_f, 2.4, 1.2, col_l, a=0.72)
    # Fiery crimson & amber autumn Vermont sugar maples framing pasture!
    c.botanical_tree(296, gy + 2, 118, 32, 22, "#7C2A22", "#B03C2A", "#D45E32", "#EE9442", "#543E32", "#826856", seed=13, bounce_glow=True)
    c.botanical_tree(618, gy + 2, 114, 30, 20, "#8E4A1E", "#C06C22", "#E09632", "#F4C24C", "#543E32", "#826856", seed=43, bounce_glow=True)
    # Warm timber roadside lantern posts
    for lx in (272, 634):
        c.rect("near_street", lx - 2.0, 162, 4.0, gy - 160, "#4E3A2E")
        c.rect("near_street", lx - 5.2, 160, 10.4, 2.4, "#2C2E34")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_vermont() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/vermont",
        "Vermont",
        "Green Mountains · Red Barn & Silo · Schoolhouse · Cider Mill",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_green_mountains(c)
    _draw_red_barn_and_pasture(c)
    _draw_schoolhouse_and_cider_mill(c)
    _draw_maples_and_gravel_lane(c)
    return c.to_scene_dict()
