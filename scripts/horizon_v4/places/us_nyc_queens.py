"""#056 Queens, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Flushing Meadows–Corona Park & The Unisphere plate (shard-02!):
  - Sweeping luminous peach-gold-periwinkle Queens open-park sunset w/ sun shafts,
    cirrus wisps, layered cumulus banks, crescent moon, dispersed Blue Hour
    stars & soaring park gulls
  - Iconic 1964 World's Fair NEW YORK STATE PAVILION ("Tent of Tomorrow") left:
    mid-century fluted red/white scalloped oval suspension ring on slender
    columns + the three iconic Astro-View concrete observation towers w/ saucer
    decks & glowing Blue Hour beacon rims
  - Distant Long Island City skyline + elevated 7-Train steel viaduct right w/
    2-car stainless-steel MTA subway train & signature purple route stripe!
  - Hero gleaming stainless-steel THE UNISPHERE (cx=480, cy=122, r=56): sculpted
    3-legged tripod pedestal, layered curved latitude/longitude meridian bands,
    diagonal orbital satellite rings, warm sunset left / cool steel right
    shading & dramatic Blue Hour uplight wash
  - Shimmering Unisphere reflecting fountain pool (mid_water) w/ white mist
    fountain plumes, calligraphic wave glints & mirrored globe reflection
  - Broad World's Fair terrazzo-and-granite park promenade (680 flecks!), mossy
    lawn border, mid-century park benches, spoked blue bike, 3 sculpted autumn
    framing trees, twin-orb park lamps & 96 golden-angle fallen autumn leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_pavilion(c: PlaceSceneCanvas) -> None:
    wl, gy = 178.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#4A4E86", "#FFD8AC", 0.0, 0.88))
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 110, grad=lin_grad(0, 68, 0, 178, "#E48674", "#FFDC9E", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 134, 146, 116, grad=rad_grad(480, 134, 146, "#FFF7D6", "#F49468", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(386, 48, -26, 0.14), (480, 82, 0, 0.14), (574, 48, 26, 0.13)]:
        c.poly("sky_haze", [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 30, 0), (sx - sw * 0.5 + tilt - 30, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(218, 22, 214, 3.4, "#FFE8CE", 0.32)
    c.cirrus_streak(712, 20, 212, 3.6, "#F8C8D4", 0.28)
    c.cumulus_bank(338, 44, 176, 17, "#7C70A0", "#DA9096", "#FFE0B6", a=0.38, seed=19)
    c.cumulus_bank(748, 42, 168, 16, "#706896", "#CC8892", "#FCD6B4", a=0.32, seed=31)
    mx, my = 886.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(208, 48, 0.78), (234, 40, 0.62), (628, 42, 0.70)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#423448", a=0.66)
    for i in range(30):
        sx = 28 + ((i * 223 + (i % 5) * 61 + 17) % 904)
        sy = 8 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 54)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # Iconic 1964 NEW YORK STATE PAVILION ("Tent of Tomorrow") + 3 Astro-View Observation Towers!
    px, pw = 148.0, 152.0
    for cx_p in range(int(px) + 6, int(px + pw), 18):
        c.rect("far_horizon", cx_p, 136, 3.2, wl - 136, "#DCD2C6", a=0.90)
    # Fluted red-and-white scalloped suspension roof ring
    c.rect("far_horizon", px, 128, pw, 9.0, "#EFE8DC")
    for rx_i in range(8):
        c.rect("far_horizon", px + rx_i * 19, 128, 9.5, 9.0, "#C44E46" if rx_i % 2 else "#EFE8DC")
    c.rect("far_horizon", px - 2, 136, pw + 4, 2.4, "#8E847A", a=0.60)
    # Three stepped slender concrete Astro-View observation towers w/ saucer decks!
    for tx, top_y in [(176.0, 84.0), (204.0, 56.0), (232.0, 72.0)]:
        c.rect("far_horizon", tx - 3.6, top_y + 6, 7.2, wl - top_y - 6, "#E0D6CA")
        c.rect("far_horizon", tx + 0.6, top_y + 6, 3.0, wl - top_y - 6, "#A69E96", a=0.58)
        c.ellipse("far_horizon", tx, top_y + 6, 15.0, 4.6, "#F0E8DC")
        c.ellipse("far_horizon", tx, top_y + 4, 10.5, 3.0, "#C44E46", a=0.80)
        c.ellipse("lit_night", tx, top_y + 5, 11.5, 2.2, "#FFE6A0", a=0.84)
        c.rect("far_horizon", tx - 0.8, top_y - 10, 1.6, 14, "#E6DED4")
        c.ellipse("lit_night", tx, top_y - 10, 1.6, 1.6, "#FF6470", a=0.94)

    # Distant Long Island City skyline + elevated 7-Train purple-stripe steel viaduct (right x=628..960)!
    for tx, ty, tw, col in [(610, 120, 28, "#827CA0"), (642, 114, 28, "#7C769A"), (674, 96, 30, "#6C7296"), (710, 108, 26, "#827A9E"), (742, 86, 32, "#70789C"), (780, 104, 28, "#7E789C"), (816, 112, 30, "#767294"), (852, 98, 28, "#72789A"), (886, 118, 28, "#807A9E")]:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.84)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, wl - ty, "#484A6A", a=0.44)
        for wy in range(ty + 6, int(wl) - 24, 7):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx * 5 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.4, 2.6, "#FFE6A6" if (wx + wy) % 3 else "#F8CCA0", a=0.70)
    for vx in (632, 686, 740, 794, 848, 902):
        c.rect("far_horizon", vx - 3, 152, 6, wl - 152, "#464C56")
        c.rect("far_horizon", vx - 5, 166, 10, 4, "#363C44")
    c.rect("far_horizon", 622, 144, 338, 9.0, "#464C56")
    # 2-car stainless-steel MTA 7-Train gliding past with signature purple stripe!
    for tx in (676.0, 774.0):
        c.rect("far_horizon", tx, 126, 92, 18, "#D4DCE2", rx=2.0)
        c.rect("far_horizon", tx, 138, 92, 2.2, "#924C9E")  # iconic 7-Train purple line!
        c.ellipse("far_horizon", tx + 46, 139, 3.0, 3.0, "#924C9E")
        for wx in range(int(tx) + 6, int(tx) + 84, 12):
            c.rect("far_horizon", wx, 130, 8.2, 5.8, "#2A323E", rx=0.8)
            c.rect("lit_night", wx + 0.8, 130.8, 6.6, 4.2, "#FFE098", a=0.90)
    # Distant rolling autumn tree horizon bordering Flushing Meadows
    for ti in range(44):
        tx = 8 + ti * 22.0
        if 346 < tx < 614:
            continue
        col = "#B64A36" if ti % 4 == 0 else "#D88E38" if ti % 3 == 0 else "#C89E42" if ti % 2 else "#4E6A42"
        c.ellipse("far_horizon", tx, wl - 4 + (ti % 3) * 2.5, 16, 10, col, a=0.90)


def _draw_unisphere_and_pool(c: PlaceSceneCanvas) -> None:
    wl, gy = 178.0, c.ground_y
    cx, cy, r = 480.0, 114.0, 56.0
    # Wide circular-perspective Unisphere reflecting fountain pool (mid_water, y=178..232)
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#2C627E", "#1A3E56"))
    c.ellipse("mid_water", cx, wl + 26, 198, 22, "#387898", a=0.62)
    c.rect("mid_water", 0, wl, PLACE_VB_W, 4.2, "#DCD4C8", a=0.72)  # limestone pool coping rim
    for i in range(14):
        c.wave_glint("mid_water", cx + ((i * 9) % 15) - 7, wl + 6 + i * 3.5, 120 - i * 5.6, 1.8, "#FFE2B2", 0.50 - i * 0.032)
    for i in range(160):
        c.wave_glint("mid_water", 14 + ((i * 89) % 928), wl + 6 + ((i * 19) % 44), 9 + (i % 4) * 5, 1.0, "#A8D6E6", 0.22 + (i % 3) * 0.06)
    for rx in (176, 204, 232, 692, 756, 816):
        c.wave_glint("lit_night", rx, wl + 18, 26, 2.0, "#FFD88E", 0.36)
    # Soft white fountain mist spray arcs ringing the Unisphere pedestal
    for fx_o, fw in [(-96, 18), (-56, 22), (56, 22), (96, 18)]:
        c.poly("mid_water", [(cx + fx_o - 2, wl + 20), (cx + fx_o + 2, wl + 20), (cx + fx_o + fw * 0.4, wl + 2), (cx + fx_o - fw * 0.4, wl + 2)], "#F2FAFC", a=0.40)
        c.ellipse("mid_water", cx + fx_o, wl + 20, fw * 0.5, 2.8, "#E8F6FA", a=0.58)

    # Sculpted 3-legged tripod pedestal supporting THE UNISPHERE
    c.poly("mid_landmark", [(cx - 32, wl + 12), (cx - 10, cy + r - 6), (cx - 2, cy + r - 6), (cx - 18, wl + 12)], "#9EA8B4")
    c.poly("mid_landmark", [(cx + 32, wl + 12), (cx + 10, cy + r - 6), (cx + 2, cy + r - 6), (cx + 18, wl + 12)], "#64707E")
    c.rect("mid_landmark", cx - 3.6, cy + r - 8, 7.2, wl + 12 - (cy + r - 8), "#BCC6D0")
    c.ellipse("mid_landmark", cx, wl + 12, 38, 6.0, "#D8E0E8")

    # HERO: Iconic OPEN stainless-steel THE UNISPHERE (built purely w/ cable_quad bands — ZERO filled surfboard lens!)
    # Subtle translucent atmospheric core glow behind the open steel lattice
    c.ellipse("mid_landmark", cx, cy, r, r, grad=rad_grad(cx - 14, cy - 14, r * 1.1, "#E8F4FA", "#5C7894", 0.16, 0.08))
    # Outer stainless-steel circular meridian frame (36-segment open ring)
    seg_n = 36
    for i in range(seg_n):
        a0 = (i / seg_n) * math.tau
        a1 = ((i + 1) / seg_n) * math.tau
        col = "#F4F8FC" if math.cos(a0 + 0.7) < 0 else "#627284"
        c.beam("mid_landmark", cx + math.cos(a0) * r, cy + math.sin(a0) * r, cx + math.cos(a1) * r, cy + math.sin(a1) * r, 3.0, col, a=0.92)
    # Curved latitude stainless-steel bands (double highlight + shaded rim!)
    for lat in (-44, -30, -16, 0, 16, 30, 44):
        hw = math.sqrt(max(1.0, r * r - lat * lat))
        c.cable_quad("mid_landmark", cx - hw, cy + lat, cx, cy + lat + (4.5 if lat >= 0 else -4.5), cx + hw, cy + lat, 2.2, "#546476", steps=14, a=0.80)
        c.cable_quad("mid_landmark", cx - hw, cy + lat - 1.0, cx, cy + lat + (3.5 if lat >= 0 else -5.5), cx + hw, cy + lat - 1.0, 1.0, "#EEF4FA", steps=10, a=0.62)
    # Curved longitude open meridian ribbons (true cable_quad arcs, NO filled path!)
    for lon_w in (-42, -24, 0, 24, 42):
        col = "#EEF4FA" if lon_w <= 0 else "#5A6A7C"
        c.cable_quad("mid_landmark", cx, cy - r, cx + lon_w * 1.45, cy, cx, cy + r, 2.0, col, steps=16, a=0.82)
    # Stylized brushed-steel continental plates mounted on the open latitude grid
    for lx_o, ly_o, rx_l, ry_l in [(-24, -14, 15, 11), (-16, 16, 10, 14), (16, -16, 17, 11), (22, 12, 11, 13), (-4, -28, 12, 6)]:
        c.ellipse("mid_landmark", cx + lx_o, cy + ly_o, rx_l, ry_l, "#DCE6EE", a=0.72)
        c.ellipse("mid_landmark", cx + lx_o + 2, cy + ly_o + 1, rx_l * 0.72, ry_l * 0.65, "#9BAAB8", a=0.55)
    # Three iconic diagonal stainless-steel orbital satellite rings + tiny satellite beads!
    for tilt, ry_o, w_o in [(-18, 13, r + 18), (22, 11, r + 22), (-2, 16, r + 14)]:
        c.cable_quad("mid_landmark", cx - w_o, cy + tilt, cx, cy - ry_o * 1.85, cx + w_o, cy - tilt, 2.1, "#F2F6FA", steps=18, a=0.88)
        c.cable_quad("mid_landmark", cx - w_o, cy + tilt, cx, cy + ry_o * 1.85, cx + w_o, cy - tilt, 1.8, "#5A6A7C", steps=18, a=0.66)
        c.ellipse("mid_landmark", cx + w_o * 0.56, cy - tilt * 0.45 - ry_o * 0.85, 2.6, 2.6, "#FFF4CE")
        c.ellipse("lit_night", cx + w_o * 0.56, cy - tilt * 0.45 - ry_o * 0.85, 2.8, 2.8, "#FFE89A", a=0.92)
    # Blue Hour luminous architectural floodlight glow bathing the Unisphere!
    c.glow_halo(cx, cy + 8, 76, "#FFECC0", "#7EC2E6", 0.24)
    c.wave_glint("lit_night", cx, wl + 22, 92, 2.6, "#FFE2A4", 0.36)


def _draw_promenade_trees_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Broad World's Fair terrazzo-and-granite promenade (y=232..320 — zero brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D4CCC0", "#969088"))
    c.path("ground_surface", f"M0,{gy + 60}Q260,{gy + 46},520,{gy + 62}Q780,{gy + 72},960,{gy + 52}L960,{gy + 88}L0,{gy + 88}Z", "#5C744A", a=0.72)
    for jx in range(44, int(PLACE_VB_W), 72):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 16, gy + 56), (jx - 19, gy + 56)], "#807A72", a=0.34)
    for i in range(740):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#7EA064" if fy > gy + 62 and i % 3 else "#F6F0E6" if i % 3 else "#6E6A66"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.32 if i % 2 else 0.22)
    # Subtle manicured World's Fair shrub tufts along far park lawn border
    for gx_s in range(14, 948, 34):
        c.ellipse("near_street", gx_s, 314, 5.2, 3.0, "#4A6842", a=0.68)
        c.ellipse("near_street", gx_s + 2.0, 312.5, 3.2, 1.8, "#6E9254", a=0.58)
    # Low black post-and-chain park fence flanking the reflecting pool edge
    for start_x, end_x in [(12, 256), (704, 948)]:
        for fpx in range(start_x, end_x, 36):
            c.rect("near_street", fpx - 1.4, gy - 11, 2.8, 13, "#262A30")
            c.ellipse("near_street", fpx, gy - 11.5, 2.0, 2.0, "#3C424C")
            if fpx + 36 <= end_x:
                c.cable_quad("near_street", fpx, gy - 8, fpx + 18, gy - 3, fpx + 36, gy - 8, 1.0, "#262A30", steps=5, a=0.82)
    # Slatted park benches (left x=264 & right x=646) + spoked blue bike (x=344)
    for bx in (264, 646):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#6E6A66", a=0.28)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#2F5842")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#3E6E52")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#2A4C38")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#2A2C36")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#2A2C36")
    cx, cy = 344.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#D4CCC0")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#386BA6")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#386BA6")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#386BA6")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    # 1964 mid-century twin-orb World's Fair park lamps strictly clear of landmarks!
    for lx in (140, 316, 636, 822):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.rect("near_street", lx - 6.0, 164, 12.0, 2.0, "#2A2E38")
        for ox in (-5.5, 5.5):
            c.ellipse("near_street", lx + ox, 160, 3.8, 4.2, "#FFF4CE")
            c.ellipse("lit_night", lx + ox, 160, 4.4, 4.8, "#FFEAA8", a=0.95)
            c.glow_halo(lx + ox, 160, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 8, 166), (lx + 8, 166), (lx + 36, gy + 26), (lx - 36, gy + 26)], "#FFD888", a=0.14)
    # 3 sculpted autumn framing trees strictly clear of Pavilion towers & Unisphere!
    c.botanical_tree(66, gy + 2, 142, 44, 36, "#58342A", "#9E4C36", "#DC7844", "#F2A856", "#44342E", "#6E5248", seed=23, bounce_glow="#FFE09C")
    c.botanical_tree(118, gy + 2, 114, 32, 26, "#464C34", "#84783A", "#C89844", "#E6BE58", "#44342E", "#6E564C", seed=39, bounce_glow="#FFE09C")
    c.botanical_tree(898, gy + 2, 142, 44, 36, "#58342A", "#A84436", "#D86A42", "#F2A650", "#44342E", "#6E5248", seed=59, bounce_glow="#FFE09C")
    for li in range(96):
        ang = li * 2.39996
        base = 88 if li < 48 else 886
        c.ellipse("ground_surface", base + math.cos(ang) * (12 + (li % 11) * 5.8), gy + 16 + math.sin(ang) * 11.0, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.82)


def build_queens() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/queens",
        "Queens",
        "Flushing Meadows · The Unisphere · NY State Pavilion · 7-Train",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_pavilion(c)
    _draw_unisphere_and_pool(c)
    _draw_promenade_trees_and_props(c)
    return c.to_scene_dict()
