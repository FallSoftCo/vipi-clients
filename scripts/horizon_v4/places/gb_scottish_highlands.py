"""#123 Scottish Highlands — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Glenfinnan Viaduct & Jacobite Express (shard-03):
  - Atmospheric Highland sunset breaking through slate-indigo clouds onto
    warm rose-gold mist, cumulus banks, crescent moon & 32 stars at Blue Hour
  - Layered misty purple-heather Munro ridges & dramatic glaciated glen peaks
  - Hero landmark: Iconic sweeping stone multi-arch Glenfinnan Viaduct with
    classic black steam locomotive & crimson Jacobite Express carriages
    trailing curling white gouache steam plumes across the dusk sky!
  - Mirror-calm Loch Shiel reflecting stone viaduct arches & twilight peaks
  - Flanking Highland storytelling: whitewashed stone bothy cottage with warm
    glowing hearth window, peat chimney smoke & dry-stone dyke wall on left;
    sculpted Scots pines, purple heather banks & shaggy ginger Highland cow
    with pale curved horns on right
  - Foreground: Irregular weathered Highland slate-stone lane bordered by
    mossy turf, golden bracken & purple heather sprigs
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_munros(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1B2942", "#EEAE86", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        54,
        PLACE_VB_W,
        142,
        grad=lin_grad(0, 54, 0, 196, "#966480", "#FFE2B2", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        122,
        252,
        104,
        grad=rad_grad(480, 122, 252, "#FFF2CE", "#CE7E68", 0.42, 0.0),
    )
    c.cirrus_streak(188, 22, 184, 3.0, "#FFE4CC", 0.25)
    c.cirrus_streak(736, 18, 190, 3.0, "#EBC4D8", 0.25)
    c.cumulus_bank(312, 40, 152, 14, "#545880", "#B88496", "#F8D8B4", a=0.40, seed=39)
    c.cumulus_bank(674, 36, 166, 14, "#4A4E76", "#AA788C", "#F4CEA8", a=0.40, seed=62)
    mx, my = 864.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 16, "#FFF2C8", "#E6B478", 0.26)
    for i in range(32):
        sx = 20 + ((i * 233 + (i % 5) * 41 + 17) % 920)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Far misty Highland Munro ridges (cool violet-blue atmospheric depth)
    c.poly(
        "far_horizon",
        [(0, 188), (0, 128), (112, 82), (242, 124), (362, 74), (496, 118), (628, 66), (766, 114), (888, 76), (960, 116), (960, 188)],
        grad=lin_grad(0, 66, 0, 188, "#5A6284", "#8A7A94"),
    )
    # Sunlit ridge highlight faces catching rose-gold Highland dusk
    c.poly("far_horizon", [(112, 82), (144, 96), (118, 128), (82, 114)], "#C69EA8", a=0.35)
    c.poly("far_horizon", [(362, 74), (398, 92), (366, 126), (326, 108)], "#D2A8A8", a=0.34)
    c.poly("far_horizon", [(628, 66), (668, 88), (634, 122), (590, 104)], "#C8A0A8", a=0.34)
    # Closer purple-heather glen slopes framing Loch Shiel
    c.poly(
        "far_horizon",
        [(0, 196), (0, 136), (168, 116), (332, 152), (480, 168), (628, 148), (792, 112), (960, 134), (960, 196)],
        grad=lin_grad(0, 112, 0, 196, "#4C4E62", "#343E3A"),
    )
    # Soft drifting glen mist ribbon along mountain base & distant Scots pine silhouettes
    c.ellipse("far_horizon", 480, 148, 320, 12, "#F2DCE0", a=0.22)
    for i in range(62):
        hx_m = 20 + ((i * 37 + (i // 5) * 19) % 920)
        hy_m = 148 + ((i * 11) % 36)
        c.ellipse("far_horizon", hx_m, hy_m, 7.5, 3.6, "#6C4C74" if i % 2 else "#385642", a=0.58)
    for i in range(24):
        px_f = 160 + i * 28
        py_f = 168 + (i % 3) * 6
        c.poly("far_horizon", [(px_f - 4.5, py_f + 16), (px_f, py_f), (px_f + 4.5, py_f + 16)], "#2B463A", a=0.72)

    # Mirror-calm Loch Shiel reflecting viaduct arches & sunset sky
    c.rect("mid_water", 138, 184, 684, 48, grad=lin_grad(0, 184, 0, 232, "#2E4E62", "#1B3242"))
    # Small moored wooden Highland rowboat floating peacefully on Loch Shiel
    c.poly("mid_water", [(384, 214), (414, 214), (410, 221), (388, 221)], "#6E4632")
    c.rect("mid_water", 386, 213, 26, 1.5, "#C8A67E")
    for gi in range(62):
        gx_w = 186 + ((gi * 49) % 588)
        gy_w = 192 + ((gi * 5) % 24)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.2, "#C8DDE6" if gi % 2 else "#FFE09E", a=0.34)
        c.rect("lit_night", gx_w + 1.5, gy_w, 9 + (gi % 3) * 5, 1.1, "#FFD47E", a=0.28)


def _draw_glenfinnan_viaduct_and_train(c: PlaceSceneCanvas) -> None:
    # Hero landmark: Iconic GLENFINNAN VIADUCT sweeping multi-arch stone bridge grounded deep into Loch Shiel!
    vx0, vx1, deck_y, base_y = 148.0, 812.0, 128.0, 232.0
    # Solid weathered granite viaduct parapet & masonry piers
    c.rect("mid_landmark", vx0, deck_y - 4, vx1 - vx0, 10.5, grad=lin_grad(vx0, deck_y - 4, vx0, deck_y + 7, "#B8B0A4", "#7C756C"))
    c.rect("mid_landmark", vx0, deck_y - 6, vx1 - vx0, 2.4, "#DCD4C6")
    arch_count = 11
    span = (vx1 - vx0) / arch_count
    for i in range(arch_count + 1):
        px_p = vx0 + i * span
        # Tapered masonry pier rising cleanly out of Loch Shiel water!
        c.poly("mid_landmark", [(px_p - 6.8, base_y), (px_p - 4.8, deck_y + 4), (px_p + 4.8, deck_y + 4), (px_p + 6.8, base_y)], grad=lin_grad(px_p - 6, deck_y, px_p + 6, deck_y, "#ACA498", "#68625A"))
        # Dark wet waterline plinth band at base of each submerged pier
        c.rect("mid_landmark", px_p - 7.0, 224, 14.0, 8.0, "#243642", a=0.42)
        if i < arch_count:
            ax_m = px_p + span * 0.5
            c.path("mid_landmark", f"M{px_p + 4},{deck_y + 24}Q{ax_m},{deck_y + 4},{px_p + span - 4},{deck_y + 24}L{px_p + span - 4},{deck_y + 4}L{px_p + 4},{deck_y + 4}Z", "#8C857A")
            c.path("mid_landmark", f"M{px_p + 6},{deck_y + 23}Q{ax_m},{deck_y + 7},{px_p + span - 6},{deck_y + 23}", "#CEC6B8", a=0.35)
    for bi in range(132):
        c.rect("mid_landmark", vx0 + 6 + ((bi * 31) % 648), deck_y + ((bi * 7) % 10), 6.2, 1.8, "#E2DAD0" if bi % 2 else "#5E5850", a=0.34)

    # Classic STEAM JACOBITE EXPRESS crossing Glenfinnan Viaduct!
    lx_t = 532.0
    # Black steam locomotive & tender
    c.rect("mid_landmark", lx_t, deck_y - 17, 42, 12.5, "#1E2024", rx=1.8)
    c.rect("mid_landmark", lx_t + 30, deck_y - 24, 6.2, 8.2, "#1E2024")
    c.rect("mid_landmark", lx_t + 29, deck_y - 25.5, 8.2, 2.0, "#383A40")
    c.rect("mid_landmark", lx_t, deck_y - 22, 16, 17, "#24262A")
    c.rect("mid_landmark", lx_t + 3, deck_y - 19, 8.2, 6.2, "#38322C")
    c.rect("lit_night", lx_t + 3.8, deck_y - 18.2, 6.6, 4.6, "#FFA448", a=0.92)
    c.ellipse("lit_night", lx_t + 42.2, deck_y - 11.5, 2.2, 2.2, "#FFF4C4", a=0.96)
    c.poly("lit_night", [(lx_t + 43, deck_y - 13), (lx_t + 88, deck_y - 22), (lx_t + 88, deck_y - 3), (lx_t + 43, deck_y - 9)], "#FFE8A8", a=0.22)
    # 4 crimson-burgundy Jacobite passenger carriages with warmly glowing windows!
    for ci in range(4):
        cx_c = lx_t - 48 - ci * 46
        c.rect("mid_landmark", cx_c, deck_y - 18, 43, 13.5, "#8E2632", rx=1.4)
        c.rect("mid_landmark", cx_c, deck_y - 19.8, 43, 2.4, "#545256")
        c.rect("mid_landmark", cx_c + 1, deck_y - 8.2, 41, 1.2, "#D8B45E")
        for wi in range(5):
            c.rect("mid_landmark", cx_c + 4 + wi * 7.6, deck_y - 15.2, 5.4, 5.2, "#24303C")
            c.rect("lit_night", cx_c + 4.7 + wi * 7.6, deck_y - 14.5, 4.0, 3.8, "#FFE49C", a=0.88)
        c.rect("mid_landmark", cx_c + 43, deck_y - 15, 3.0, 9.5, "#262426")

    # Iconic curling white gouache STEAM PLUME trailing dramatically behind the locomotive!
    puffs = [
        (lx_t + 32, deck_y - 28, 8.5, 6.0, 0.90),
        (lx_t + 16, deck_y - 37, 13.5, 9.0, 0.84),
        (lx_t - 8, deck_y - 45, 19.0, 11.5, 0.76),
        (lx_t - 38, deck_y - 51, 24.0, 13.0, 0.66),
        (lx_t - 72, deck_y - 54, 28.0, 14.0, 0.54),
        (lx_t - 110, deck_y - 55, 32.0, 14.0, 0.40),
        (lx_t - 152, deck_y - 54, 34.0, 12.0, 0.28),
    ]
    for px_s, py_s, rx_s, ry_s, al in puffs:
        c.ellipse("mid_landmark", px_s, py_s + 2.5, rx_s * 0.96, ry_s * 0.85, "#B8AEC2", a=al * 0.65)
        c.ellipse("mid_landmark", px_s, py_s, rx_s, ry_s, "#FAF4EE", a=al)


def _draw_bothy_cow_and_moorland(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Gentle heather-covered moorland banks flanking Loch Shiel
    c.path("near_street", "M0,232L0,188Q98,170,224,232Z", "#3B563A")
    c.path("near_street", "M736,232Q862,168,960,186L960,232Z", "#385236")

    # LEFT: Cozy whitewashed Scottish stone BOTHY cottage drawn cleanly on near_street (zero hill occlusion!)
    bx, by, bw, bh = 28.0, gy - 54.0, 128.0, 54.0
    c.rect("near_street", bx, by, bw, bh, grad=lin_grad(bx, by, bx + bw, by, "#F2ECE0", "#C8C0B2"))
    for bi in range(48):
        c.rect("near_street", bx + 5 + ((bi * 23) % 116), by + 6 + ((bi * 11) % 44), 5.0, 1.8, "#FFFFFF" if bi % 2 else "#9C9486", a=0.30)
    # Steep Highland slate gable roof with layered slate flecks & stone chimney
    c.poly("near_street", [(bx - 6, by), (bx + bw * 0.5, by - 34), (bx + bw + 6, by)], grad=lin_grad(bx, by - 34, bx, by, "#4A5462", "#2C323C"))
    for si_r in range(28):
        ry_s = by - 26 + (si_r % 5) * 5.0
        half_r = max(6.0, ((ry_s - (by - 34)) / 34.0) * (bw * 0.46))
        rx_s = bx + bw * 0.5 - half_r + ((si_r * 17) % int(half_r * 1.8))
        c.rect("near_street", rx_s, ry_s, 6.2, 1.8, "#6A7686" if si_r % 2 else "#262E38", a=0.45)
    c.rect("near_street", bx + 12, by - 40, 16, 22, "#A6A096")
    c.rect("near_street", bx + 10, by - 42, 20, 3.0, "#C8C2B8")
    # Cozy peat smoke curling gently upward
    for si, (dx_p, dy_p, r_p) in enumerate([(0, -6, 4.5), (-7, -14, 6.2), (-16, -21, 7.6), (-26, -26, 8.8)]):
        c.ellipse("near_street", bx + 20 + dx_p, by - 42 + dy_p, r_p, r_p * 0.65, "#ECE4E2", a=0.55 - si * 0.10)
    # Red wooden cottage door & glowing warm mullioned windows
    c.rect("near_street", bx + 52, gy - 36, 24, 36, "#9E2E34")
    c.ellipse("near_street", bx + 70, gy - 18, 1.6, 1.6, "#E8C468")
    for wx_c in (bx + 14, bx + 88):
        c.rect("near_street", wx_c - 2, gy - 34, 28, 22, "#FAF6EE")
        c.rect("near_street", wx_c, gy - 32, 24, 18, "#26323E")
        c.rect("lit_night", wx_c + 1.2, gy - 30.8, 21.6, 15.6, "#FFE29C", a=0.88)
        for ln in ("near_street", "lit_night"):
            c.rect(ln, wx_c + 11.4, gy - 32, 1.2, 18, "#362822")
            c.rect(ln, wx_c, gy - 23.5, 24, 1.2, "#362822")
    # Traditional Scottish dry-stone dyke wall running from bothy
    for di in range(12):
        dx_w = 158 + di * 13
        c.rect("near_street", dx_w, gy - 15 + (di % 2) * 1.5, 12.0, 14.5 - (di % 2) * 1.5, "#928C82" if di % 2 else "#787268", rx=2.2)

    # RIGHT: Iconic shaggy ginger HIGHLAND COW (Heilan Coo) grazing beside heather & Scots pines!
    cx_h, cy_h = 816.0, gy - 1.0
    # Legs
    for lx_c in (-16, -8, 10, 18):
        c.rect("near_street", cx_h + lx_c - 2.4, cy_h - 14, 4.8, 14, "#8E4A24")
    # Shaggy rounded ginger-auburn body & flowing skirt fringe
    c.ellipse("near_street", cx_h, cy_h - 24, 26, 15, "#B66432")
    c.ellipse("near_street", cx_h - 6, cy_h - 29, 14, 7.5, "#D68246", a=0.65)
    for fi in range(7):
        c.poly("near_street", [(cx_h - 20 + fi * 6.5, cy_h - 17), (cx_h - 17 + fi * 6.5, cy_h - 10), (cx_h - 14 + fi * 6.5, cy_h - 17)], "#9E5228")
    # Shaggy head with iconic sweeping fringe (dossan) & long pale curved horns!
    hx, hy = cx_h - 24.0, cy_h - 30.0
    c.ellipse("near_street", hx, hy, 11.5, 9.8, "#C26E38")
    c.ellipse("near_street", hx - 1, hy - 5.5, 10.5, 5.2, "#D8864C")
    c.ellipse("near_street", hx - 8.5, hy + 4.5, 4.2, 3.0, "#6E3A24")
    c.path("near_street", f"M{hx - 5},{hy - 6}Q{hx - 20},{hy - 18},{hx - 14},{hy - 26}Q{hx - 13},{hy - 15},{hx - 2},{hy - 7}Z", "#F2E9D6")
    c.path("near_street", f"M{hx + 4},{hy - 6}Q{hx + 16},{hy - 18},{hx + 10},{hy - 26}Q{hx + 9},{hy - 15},{hx + 1},{hy - 7}Z", "#E2D6BE")

    # Sculpted Scots Pines framing right moorland
    for px_t, ph_t, seed_t in [(892, 112, 17), (934, 96, 31)]:
        c.poly("near_street", [(px_t - 3.6, gy), (px_t - 1.8, gy - ph_t + 26), (px_t + 1.8, gy - ph_t + 26), (px_t + 3.6, gy)], "#7A4C36")
        c.ellipse("near_street", px_t, gy - ph_t + 24, 24, 14, "#244A3A")
        c.ellipse("near_street", px_t - 6, gy - ph_t + 16, 18, 10, "#38684E")
        c.ellipse("near_street", px_t + 8, gy - ph_t + 20, 15, 9, "#4C825C", a=0.80)

    # Rich purple Scottish heather clumps & golden bracken dotting both verges
    for i in range(42):
        hx_f = 16 + ((i * 23) % 210) if i % 2 == 0 else 736 + ((i * 27) % 212)
        hy_f = gy - 2 - (i % 5) * 3.0
        c.ellipse("near_street", hx_f, hy_f, 5.2, 3.6, "#7E4B7C" if i % 3 else "#A8669E", a=0.88)
        if i % 2 == 0:
            c.ellipse("near_street", hx_f + 3, hy_f + 1, 3.8, 2.4, "#B8943E", a=0.72)

    # Irregular weathered Highland slate-stone lane bordered by mossy turf
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#7C7E76", "#4A4E48"))
    stone_cols = ["#92928A", "#70726B", "#A2A096", "#60645C"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 28 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 9) - 4
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.6, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#ECEAE0", a=0.22)
            x_cur += w
            idx += 1
    for i in range(680):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.6, 1.0, "#EFECE4" if i % 2 else "#343832", a=0.22)


def build_scottish_highlands() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/scottish_highlands",
        "Scottish Highlands",
        "Glenfinnan Viaduct · Jacobite Express · Loch Shiel · Highland Cow",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_munros(c)
    _draw_glenfinnan_viaduct_and_train(c)
    _draw_bothy_cow_and_moorland(c)
    return c.to_scene_dict()
