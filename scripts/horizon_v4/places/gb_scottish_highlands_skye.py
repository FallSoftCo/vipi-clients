"""#124 Scottish Highlands · Isle of Skye — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Portree Harbour & Old Man of Storr (shard-03):
  - Luminous Hebridean Atlantic sunset breaking through indigo mist clouds,
    cumulus banks, cirrus streaks, crescent moon & 32 stars at Blue Hour
  - Dramatic backdrop: Jagged basalt pinnacle of the OLD MAN OF STORR soaring
    above misty Trotternish cliffs & serrated Cuillin mountain silhouettes
  - Iconic colorful Portree Harbour waterfront row: painted coastal cottages
    in cornflower blue, buttercup yellow, coral rose, sage green, whitewash
    & slate-blue hugging the stone quay with glowing mullioned windows
  - Mirror-calm Portree Bay reflecting colorful cottage facades, moored wooden
    fishing trawler with glowing masthead lantern & bobbing white buoy
  - Foreground: Granite harbour pier parapet with cast-iron bollards & coiled
    mooring ropes, pink coastal sea-thrift tufts & weathered flagstones
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_storr_and_bay(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#182944", "#ECA884", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        54,
        PLACE_VB_W,
        142,
        grad=lin_grad(0, 54, 0, 196, "#886484", "#FFDCA8", 0.0, 0.34),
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
    c.cumulus_bank(312, 40, 152, 14, "#545880", "#B88496", "#F8D8B4", a=0.40, seed=42)
    c.cumulus_bank(674, 36, 166, 14, "#4A4E76", "#AA788C", "#F4CEA8", a=0.40, seed=65)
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
        sx = 20 + ((i * 229 + (i % 5) * 41 + 17) % 920)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Distant serrated Cuillin Ridge & Trotternish sea cliffs
    c.poly(
        "far_horizon",
        [(0, 186), (0, 126), (120, 88), (222, 118), (332, 74), (446, 112), (558, 92), (668, 62), (766, 108), (880, 72), (960, 118), (960, 186)],
        grad=lin_grad(0, 62, 0, 186, "#4D5C76", "#787E90"),
    )
    # HERO PEAK: Iconic jagged basalt needle of the OLD MAN OF STORR (cx=668, soaring to y=20!)
    c.poly(
        "far_horizon",
        [(642, 118), (656, 36), (668, 22), (676, 48), (682, 118)],
        grad=lin_grad(642, 22, 682, 118, "#6E768A", "#384052"),
    )
    # Companion Storr pinnacle needle beside main crag
    c.poly("far_horizon", [(624, 120), (632, 64), (639, 76), (644, 120)], "#4A5266")
    # Sunlit edge rim catching warm Atlantic twilight
    c.poly("far_horizon", [(656, 36), (668, 22), (665, 62), (652, 84)], "#E8C4B4", a=0.38)
    # Soft drifting sea-mist ribbon beneath Storr cliffs + craggy basalt rock strata & heather slopes
    c.ellipse("far_horizon", 480, 126, 360, 11, "#F2DFE2", a=0.20)
    for i in range(54):
        hx_m = 20 + ((i * 37 + (i // 4) * 17) % 920)
        hy_m = 114 + ((i * 11) % 52)
        c.ellipse("far_horizon", hx_m, hy_m, 7.2, 3.0, "#6E587A" if i % 3 == 0 else ("#3B5E48" if i % 2 else "#8E96A8"), a=0.45)
    # Wheeling white Hebridean seabirds gliding near Storr pinnacle
    for sbx, sby in [(584, 52), (602, 44), (620, 58), (748, 48), (768, 38)]:
        c.path("far_horizon", f"M{sbx - 5},{sby}Q{sbx - 2},{sby - 4},{sbx},{sby - 1}Q{sbx + 2},{sby - 4},{sbx + 5},{sby}", "#FAF6F0", a=0.72)

    # Deep Atlantic turquoise-indigo Portree Bay water reflecting colorful harbor houses
    c.rect("mid_water", 0, 180, PLACE_VB_W, 52, grad=lin_grad(0, 180, 0, 232, "#24546C", "#132E3E"))
    for gi in range(110):
        gx_w = 18 + ((gi * 53) % 924)
        gy_w = 184 + ((gi * 5) % 32)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.2, "#B8DAE6" if gi % 2 else "#FFE09E", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 9 + (gi % 3) * 5, 1.1, "#FFD47E", a=0.26)


def _draw_portree_harbor_row(c: PlaceSceneCanvas) -> None:
    # Iconic curved Portree Harbour seawall & colorful painted Highland waterfront houses!
    seawall_y = 182.0
    c.rect("mid_landmark", 16, seawall_y - 6, 560, 14, "#686662")
    for bi in range(44):
        c.rect("mid_landmark", 22 + ((bi * 27) % 546), seawall_y - 4 + (bi % 2) * 4, 8.0, 3.0, "#8A8882" if bi % 2 else "#4E4C4A", a=0.45)

    cottages = [
        (22.0, 90.0, 56.0, "#4F7CA8", "#32567C", "#C84246"),   # Cornflower harbour blue
        (112.0, 86.0, 50.0, "#EBC858", "#C29C32", "#264A62"),  # Buttercup yellow
        (198.0, 94.0, 62.0, "#E0847E", "#B25852", "#2C564A"),  # Coral rose
        (292.0, 88.0, 54.0, "#F2ECE0", "#C8C0B2", "#24425E"),  # Crisp whitewash
        (380.0, 90.0, 58.0, "#7AA88E", "#4E7C64", "#8A323E"),  # Sea-sage green
        (470.0, 92.0, 52.0, "#6E8EA8", "#48647C", "#C44E38"),  # Slate coastal blue
    ]
    for idx, (bx, bw, bh, c_hi, c_lo, door_col) in enumerate(cottages):
        by = seawall_y - 6.0 - bh
        c.rect("mid_architecture", bx, by, bw, bh, grad=lin_grad(bx, by, bx + bw, by, c_hi, c_lo))
        # Subtle coastal plaster weathering
        for fi in range(22):
            c.rect("mid_architecture", bx + 5 + ((fi * 23) % int(bw - 12)), by + 8 + ((fi * 13) % int(bh - 14)), 4.0, 1.3, "#FFFFFF" if fi % 2 else "#2A2428", a=0.22)
        # Steep Scottish dark-slate pitched roof with layered slate flecks, white dormer & puffing chimney
        c.poly("mid_architecture", [(bx - 3, by), (bx + 8, by - 20), (bx + bw - 8, by - 20), (bx + bw + 3, by)], grad=lin_grad(bx, by - 20, bx, by, "#444E5C", "#262C36"))
        for si_s in range(18):
            c.rect("mid_architecture", bx + 10 + ((si_s * 17) % int(bw - 24)), by - 16 + (si_s % 3) * 4.5, 5.4, 1.4, "#687686" if si_s % 2 else "#222832", a=0.45)
        c.rect("mid_architecture", bx + 14, by - 29, 12, 14, "#ECE4D6")
        c.rect("mid_architecture", bx + 16, by - 33, 3.2, 4.5, "#B6644A")
        c.rect("mid_architecture", bx + 22, by - 33, 3.2, 4.5, "#B6644A")
        if idx % 2 == 0:
            dx_d = bx + bw * 0.5 - 9
            c.rect("mid_architecture", dx_d, by - 12, 18, 12, "#FAF6EE")
            c.rect("mid_architecture", dx_d + 3, by - 10, 12, 8.5, "#243240")
            c.rect("lit_night", dx_d + 4, by - 9, 10, 6.5, "#FFE29C", a=0.78)
        # Crisp white-framed Hebridean sash windows glowing warmly at Blue Hour
        for wx_o in (bx + 12, bx + bw - 34):
            c.rect("mid_architecture", wx_o - 1.5, by + 10, 25, 20, "#FFFFFF")
            c.rect("mid_architecture", wx_o, by + 11.5, 22, 17, "#243240")
            c.rect("lit_night", wx_o + 1.0, by + 12.5, 20, 15, "#FFE29C", a=0.80)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_o + 10.4, by + 11.5, 1.2, 17, "#F8F2E8")
                c.rect(ln, wx_o, by + 19.5, 22, 1.1, "#F8F2E8")
        # Painted coastal cottage timber door
        c.rect("mid_architecture", bx + bw * 0.5 - 8.5, seawall_y - 30, 17, 24, door_col)
        c.ellipse("mid_architecture", bx + bw * 0.5 + 4.5, seawall_y - 18, 1.3, 1.3, "#E8C468")
        # Soft colorful house reflections shimmering in Portree Bay directly below!
        c.rect("mid_water", bx + 8, seawall_y + 10, bw - 16, 10, c_hi, a=0.22)
        c.rect("lit_night", bx + 16, seawall_y + 11, bw - 32, 6, "#FFE29C", a=0.16)

    # Small red-and-white coastal beacon lighthouse on right headland (x=888)
    lhx = 892.0
    c.poly("mid_landmark", [(lhx - 10, 182), (lhx - 6, 134), (lhx + 6, 134), (lhx + 10, 182)], "#FAF6EE")
    c.rect("mid_landmark", lhx - 8.5, 154, 17, 10, "#C42E36")
    c.rect("mid_landmark", lhx - 7.0, 128, 14, 7.0, "#242C32")
    c.rect("lit_night", lhx - 5.2, 129.5, 10.4, 4.5, "#FFF6C4", a=0.96)
    c.glow_halo(lhx, 131.5, 18, "#FFE6A2", "#E8A252", 0.34)
    c.poly("lit_night", [(lhx, 131), (lhx - 110, 112), (lhx - 110, 144)], "#FFF2C0", a=0.12)
    c.poly("mid_landmark", [(lhx - 8, 128), (lhx, 119), (lhx + 8, 128)], "#C42E36")


def _draw_trawler_and_pier(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Moored wooden Hebridean FISHING TRAWLER bobbing in Portree Bay (x=668..786)
    tx, ty = 678.0, 188.0
    c.poly("near_street", [(tx, ty), (tx + 96, ty), (tx + 106, ty - 9), (tx + 92, ty + 14), (tx + 10, ty + 14)], "#244A64")
    c.rect("near_street", tx + 4, ty + 4, 88, 2.5, "#D84246")
    c.rect("near_street", tx + 6, ty + 1.0, 84, 1.5, "#F6F2EA")
    # Cream wheelhouse cabin with glowing amber bridge window
    c.rect("near_street", tx + 22, ty - 22, 32, 22, "#F6F0E4", rx=1.8)
    c.rect("near_street", tx + 20, ty - 24, 36, 3.0, "#C42E36")
    c.rect("near_street", tx + 28, ty - 17, 18, 8.5, "#263440")
    c.rect("lit_night", tx + 29, ty - 16, 16, 6.5, "#FFE498", a=0.92)
    # Trawler mast, boom, taut rigging stays & glowing masthead lantern
    c.rect("near_street", tx + 60, ty - 48, 2.4, 48, "#6E523C")
    c.poly("near_street", [(tx + 62, ty - 34), (tx + 92, ty - 18), (tx + 91, ty - 16), (tx + 62, ty - 32)], "#58402E")
    for x0, y0, x1, y1 in [(tx + 61, ty - 46, tx + 10, ty), (tx + 61, ty - 46, tx + 102, ty - 8), (tx + 61, ty - 40, tx + 34, ty - 22)]:
        c.poly("near_street", [(x0, y0), (x0 + 0.9, y0), (x1 + 0.9, y1), (x1, y1)], "#8C7866", a=0.55)
    # Stacked wooden Hebridean lobster creel pots resting on Portree pier
    for cr_x, cr_y in [(792, gy - 26), (804, gy - 26), (798, gy - 34)]:
        c.rect("near_street", cr_x, cr_y, 11, 8.2, "#8A623C", rx=2.2)
        c.rect("near_street", cr_x + 2, cr_y + 1.5, 7, 5.2, "#5A3C22", rx=1.4)
    c.ellipse("near_street", tx + 61.2, ty - 49, 2.4, 2.4, "#FFF4C4")
    c.ellipse("lit_night", tx + 61.2, ty - 49, 2.8, 2.8, "#FFE8A2", a=0.95)
    c.glow_halo(tx + 61.2, ty - 49, 10, "#FFE090", "#E89642", 0.28)
    # Bobbing red-and-white harbor buoy
    c.ellipse("near_street", 614, 198, 6.0, 5.2, "#C8343A")
    c.rect("near_street", 609, 196, 10, 2.0, "#FAF4EA")

    # Granite Portree pier parapet wall, bollards & coiled hemp mooring ropes
    c.rect("near_street", 0, gy - 14, PLACE_VB_W, 14, grad=lin_grad(0, gy - 14, 0, gy, "#9C9890", "#686460"))
    c.rect("near_street", 0, gy - 17, PLACE_VB_W, 3.6, "#D8D2C6")
    for blx in (148, 384, 596, 822):
        c.rect("near_street", blx - 4.0, gy - 25, 8.0, 11, "#24282C")
        c.ellipse("near_street", blx, gy - 25, 5.2, 2.8, "#34383E")
        # Coiled golden hemp rope beside bollard
        c.ellipse("near_street", blx + 12, gy - 16, 6.8, 2.6, "#C4A268")
        c.ellipse("near_street", blx + 12, gy - 17.5, 4.6, 1.8, "#A6844E")

    # Pink coastal sea-thrift tufts peeking along pier edges
    for i in range(18):
        fx_t = 34 + i * 52
        c.ellipse("near_street", fx_t, gy - 16, 5.0, 2.8, "#3B6B46", a=0.84)
        c.ellipse("near_street", fx_t, gy - 19, 2.2, 2.0, "#E48AA8", a=0.90)

    # Ornate harbor pier lanterns casting golden cones onto granite flags
    for lx in (248, 492, 742):
        c.rect("near_street", lx - 1.6, 152, 3.2, gy - 152, "#1E262A")
        c.poly("near_street", [(lx - 4.4, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.4, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#1E262A")
        c.ellipse("lit_night", lx, 148, 4.2, 4.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 154), (lx + 7, 154), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)

    # Hand-laid wet granite Skye harbour flagstones
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8E8A84", "#585654"))
    stone_cols = ["#A09C96", "#7E7A76", "#AEAAA2", "#6E6C68"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 28 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F0ECE4", a=0.22)
            x_cur += w
            idx += 1
    for px_w, pw_w, py_w in [(248, 52, gy + 28), (492, 56, gy + 38), (742, 48, gy + 28)]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.0, "#FFD888", a=0.18)
    for i in range(520):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F2EEE8" if i % 2 else "#32302E", a=0.20)


def build_skye() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/scottish_highlands/skye",
        "Isle of Skye",
        "Old Man of Storr · Portree Harbour · Fishing Trawler · Sea Cliffs",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_storr_and_bay(c)
    _draw_portree_harbor_row(c)
    _draw_trawler_and_pier(c)
    return c.to_scene_dict()
