"""#114 London, United Kingdom — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Palace of Westminster, Big Ben & Thames (shard-03):
  - Luminous misty London dusk sky transitioning from slate-indigo zenith to
    warm amber-rose Thames sunset glow, cumulus banks, cirrus streaks, crescent
    moon & twinkling stars at Blue Hour
  - Hero landmarks: Iconic Palace of Westminster (Victoria Tower, Gothic
    pinnacles, lancet arcades, copper roofs) & Elizabeth Tower (Big Ben) with
    corbeled clock stage, Roman-tick glowing dial (crisp dark hands re-asserted
    at night), verdigris spire & Ayrton Light beacon
  - Distant London Eye silhouette gently curving on the South Bank behind
    classic sage-green Westminster Bridge with elliptical arches, Gothic
    quatrefoils, stone piers & a red double-decker bus crossing the bridge
  - Shimmering River Thames with calligraphic glints & golden Big Ben
    reflection strictly above the granite Victoria Embankment parapet
  - Flanking Victorian red-brick pub (green paneled frontage, hanging bracket
    sign, glowing leaded panes) & cream-stucco Georgian bookshop/tea merchant
    with Portland stone cornices, mansards & chimney pots
  - Foreground: Iconic red K6 telephone box, red Royal Mail pillar box,
    sculpted London Plane trees, ornate wrought-iron Dolphin lamps casting
    warm Blue-Hour cones & hand-laid Yorkstone promenade pavers
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_thames(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1E2D4C", "#F0AE7E", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        56,
        PLACE_VB_W,
        140,
        grad=lin_grad(0, 56, 0, 196, "#B96C72", "#FFE2A8", 0.0, 0.36),
    )
    c.ellipse(
        "sky_haze",
        472,
        130,
        242,
        104,
        grad=rad_grad(472, 130, 242, "#FFF2CE", "#DC8262", 0.48, 0.0),
    )
    c.cirrus_streak(188, 22, 178, 2.8, "#FFE6C8", 0.25)
    c.cirrus_streak(738, 18, 184, 3.0, "#EDC2CE", 0.26)
    c.cumulus_bank(312, 42, 146, 13, "#60648C", "#C88A94", "#FBD8B2", a=0.38, seed=14)
    c.cumulus_bank(668, 36, 162, 14, "#545880", "#BC808C", "#F6CEA8", a=0.38, seed=41)
    mx, my = 864.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 16, "#FFF2C8", "#E6B478", 0.26)
    for i in range(30):
        sx = 24 + ((i * 239 + (i % 5) * 43 + 19) % 912)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Distant South Bank skyline silhouette + subtle London Eye ferris wheel on right horizon
    for bx_s, bw_s, bh_s in [(624, 34, 46), (660, 28, 36), (690, 42, 54), (732, 26, 38)]:
        c.rect("far_horizon", bx_s, 184 - bh_s, bw_s, bh_s, "#687084", a=0.62)
    ex, ey, er = 682.0, 128.0, 44.0
    # A-frame support legs
    c.poly("far_horizon", [(ex - 26, 184), (ex - 2, ey), (ex + 3, ey), (ex - 19, 184)], "#505A6E", a=0.72)
    c.poly("far_horizon", [(ex + 22, 184), (ex + 1, ey), (ex + 6, ey), (ex + 29, 184)], "#505A6E", a=0.72)
    # Outer & inner rim segments + delicate radiating spokes
    segs = 24
    for si in range(segs):
        a0 = 2.0 * math.pi * si / segs
        a1 = 2.0 * math.pi * (si + 1) / segs
        p0 = (ex + er * math.cos(a0), ey + er * math.sin(a0))
        p1 = (ex + er * math.cos(a1), ey + er * math.sin(a1))
        q0 = (ex + (er - 2.6) * math.cos(a0), ey + (er - 2.6) * math.sin(a0))
        q1 = (ex + (er - 2.6) * math.cos(a1), ey + (er - 2.6) * math.sin(a1))
        c.poly("far_horizon", [p0, p1, q1, q0], "#C4CCD8", a=0.58)
        if si % 2 == 0:
            c.poly(
                "far_horizon",
                [
                    (ex + 3 * math.cos(a0), ey + 3 * math.sin(a0)),
                    (ex + (er - 2) * math.cos(a0), ey + (er - 2) * math.sin(a0)),
                    (ex + (er - 2) * math.cos(a0 + 0.025), ey + (er - 2) * math.sin(a0 + 0.025)),
                ],
                "#AAB4C4",
                a=0.40,
            )
        # Oval passenger capsule
        c.ellipse("far_horizon", ex + (er + 1.8) * math.cos(a0), ey + (er + 1.8) * math.sin(a0), 2.8, 2.0, "#E4E8EE", a=0.72)
        c.ellipse("lit_night", ex + (er + 1.8) * math.cos(a0), ey + (er + 1.8) * math.sin(a0), 1.6, 1.2, "#FFE6A4", a=0.72)
    c.ellipse("far_horizon", ex, ey, 3.6, 3.6, "#8C96A6", a=0.80)

    # Shimmering River Thames (strictly above Victoria Embankment parapet at gy-16 = 216)
    c.rect("mid_water", 0, 184, PLACE_VB_W, 48, grad=lin_grad(0, 184, 0, 232, "#295066", "#183040"))
    for gi in range(60):
        gx_w = 226 + ((gi * 49) % 506)
        gy_w = 197 + ((gi * 5) % 16)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.2, "#C8DEE8" if gi % 2 else "#FFE09E", a=0.34)
        c.rect("lit_night", gx_w + 1.5, gy_w, 9 + (gi % 3) * 5, 1.1, "#FFD47E", a=0.34)
    # Warm golden Elizabeth Tower (Big Ben) reflection strictly above parapet!
    for ry_b, rw_b in [(198, 26), (201, 22), (204, 18), (207, 15), (210, 12)]:
        c.rect("lit_night", 568 - rw_b * 0.5, ry_b, rw_b, 1.8, "#FFE094", a=0.40)
    # Warm soft Parliament arcade reflections
    for px_r in range(286, 540, 22):
        c.rect("lit_night", px_r, 199 + (px_r % 3), 10, 1.4, "#FFD684", a=0.28)


def _draw_westminster_and_big_ben(c: PlaceSceneCanvas) -> None:
    # Victoria Tower on left edge of Palace of Westminster (x=244..284)
    vx, vw = 244.0, 40.0
    c.rect("mid_landmark", vx, 58, vw, 118, grad=lin_grad(vx, 58, vx + vw, 58, "#DFC69C", "#A8906C"))
    for ty in range(74, 162, 14):
        for tx_w in (vx + 6, vx + 16, vx + 26):
            c.rect("mid_landmark", tx_w, ty, 6.2, 9.8, "#363A44")
            # Guard lower-left windows behind foreground London Plane tree canopy from lit_night bleed
            if (ty // 14 + int(tx_w // 10)) % 2 == 0 and not (ty >= 114 and tx_w <= vx + 16):
                c.rect("lit_night", tx_w + 0.8, ty + 0.8, 4.6, 8.2, "#FFE098", a=0.72)
    # Corner Gothic turrets & copper flagstaff
    for tx_t in (vx - 1, vx + vw - 7):
        c.rect("mid_landmark", tx_t, 44, 8, 18, "#E8D2A8")
        c.poly("mid_landmark", [(tx_t - 1, 44), (tx_t + 4, 30), (tx_t + 9, 44)], "#C6AE82")
    c.rect("mid_landmark", vx + vw * 0.5 - 0.8, 22, 1.6, 36, "#5C5852")
    # Small stylized Union-inspired pennant flag (horizontal/vertical bars + navy cantons)
    fx_0 = vx + vw * 0.5 + 1
    c.rect("mid_landmark", fx_0, 24, 16, 7.6, "#1E3A6E")
    c.rect("mid_landmark", fx_0, 26.2, 16, 3.2, "#F8F4EC")
    c.rect("mid_landmark", fx_0 + 6.4, 24, 3.2, 7.6, "#F8F4EC")
    c.rect("mid_landmark", fx_0, 27.0, 16, 1.6, "#B42C34")
    c.rect("mid_landmark", fx_0 + 7.2, 24, 1.6, 7.6, "#B42C34")

    # Long riverfront facade of Palace of Westminster (x=284..548, seated cleanly above bridge deck at y=176!)
    px, pw, ptop = 284.0, 264.0, 122.0
    c.rect("mid_landmark", px, ptop, pw, 54, grad=lin_grad(px, ptop, px, 176, "#DFC496", "#A48B66"))
    # Steep verdigris/slate Gothic roof
    c.poly("mid_landmark", [(px, ptop), (px + 10, ptop - 16), (px + pw - 10, ptop - 16), (px + pw, ptop)], grad=lin_grad(px, ptop - 16, px, ptop, "#5A7672", "#3A4E4E"))
    # Central slender octagonal lantern spire (Central Lobby)
    c.poly("mid_landmark", [(404, 106), (414, 66), (424, 106)], "#687E78")
    c.rect("mid_landmark", 408, 102, 12, 14, "#D6BC90")
    c.rect("mid_landmark", 413.4, 52, 1.2, 16, "#585A56")
    # Repeating Gothic parapet pinnacles, buttresses & glowing riverside lancet windows
    for i in range(17):
        bx_p = px + 4 + i * 15
        c.rect("mid_landmark", bx_p, ptop - 6, 4.2, 60, "#C8AE82", a=0.72)
        c.poly("mid_landmark", [(bx_p - 0.5, ptop - 6), (bx_p + 2.1, ptop - 16 - (i % 2) * 3), (bx_p + 4.7, ptop - 6)], "#E6CE9E")
        if i < 16:
            wx_p = bx_p + 5.8
            for wy_p in (ptop + 8, ptop + 28):
                c.rect("mid_landmark", wx_p, wy_p, 7.2, 14, "#323640")
                c.rect("mid_landmark", wx_p + 3.2, wy_p, 0.8, 14, "#9E8864")
                # Keep windows cleanly clear of foreground red Routemaster bus (x=394..458, y>=150)
                if (i + int(wy_p)) % 3 != 0 and not (392 <= wx_p <= 462 and wy_p >= ptop + 22):
                    c.rect("lit_night", wx_p + 0.8, wy_p + 0.8, 5.6, 12.2, "#FFE096", a=0.74)
    # Stone ashlar horizontal bands / stringcourses
    for sy_p in (ptop + 2, ptop + 24, ptop + 45):
        c.rect("mid_landmark", px, sy_p, pw, 2.0, "#EFE0BC", a=0.75)

    # HERO LANDMARK: ELIZABETH TOWER (BIG BEN) (cx=568, soaring to y=14!)
    cx = 568.0
    bw = 42.0
    bx = cx - bw * 0.5
    # Main honey-ochre Gothic stone shaft
    c.rect("mid_landmark", bx, 104, bw, 80, grad=lin_grad(bx, 104, bx + bw, 104, "#E8D0A2", "#B2986E"))
    # Vertical recessed Gothic lancet strips along shaft
    for si in range(5):
        sx_l = bx + 4 + si * 7.6
        c.rect("mid_landmark", sx_l, 108, 4.2, 70, "#5E5448", a=0.55)
        c.rect("mid_landmark", sx_l + 0.8, 110, 2.6, 66, "#D6BC8E", a=0.50)
        for ry_l in (122, 142, 162):
            c.rect("lit_night", sx_l + 0.9, ry_l, 2.4, 10, "#FFE096", a=0.55)
    # Projecting corbeled clock stage
    c.rect("mid_landmark", bx - 4, 62, bw + 8, 44, grad=lin_grad(bx - 4, 62, bx + bw + 4, 62, "#F2DCAC", "#BBA074"))
    c.rect("mid_landmark", bx - 5, 104, bw + 10, 4.2, "#9E8660")
    c.rect("mid_landmark", bx - 5, 60, bw + 10, 3.6, "#9E8660")
    # Dark gothic corner pinnacles flanking the clock face
    for px_c in (bx - 4, bx + bw - 2):
        c.rect("mid_landmark", px_c, 46, 6, 16, "#2D363A")
        c.poly("mid_landmark", [(px_c - 1, 46), (px_c + 3, 34), (px_c + 7, 46)], "#445856")
    # Verdigris-slate steep stepped Gothic belfry & spire
    c.poly("mid_landmark", [(bx - 3, 60), (cx - 14, 34), (cx + 14, 34), (bx + bw + 3, 60)], grad=lin_grad(bx, 34, bx, 60, "#4E6E6C", "#2A3E40"))
    c.rect("mid_landmark", cx - 10, 29, 20, 6, "#D4BA88")
    # Ayrton Light lantern chamber (glows warm at Blue Hour!)
    c.rect("mid_landmark", cx - 4.2, 20, 8.4, 9.5, "#364648")
    c.rect("lit_night", cx - 3.2, 21, 6.4, 7.5, "#FFF4C4", a=0.96)
    c.glow_halo(cx, 24.5, 16, "#FFE8A4", "#F2A858", 0.36)
    c.poly("mid_landmark", [(cx - 5.2, 20), (cx, 6), (cx + 5.2, 20)], "#384E50")
    c.ellipse("mid_landmark", cx, 6.5, 1.8, 1.8, "#E8C468")
    # Iconic Big Ben clock dial (gilded frame, luminous cream dial, Roman ticks, crisp dark hands!)
    cy_clk = 83.0
    c.ellipse("mid_landmark", cx, cy_clk, 16.5, 16.5, "#B89452")
    c.ellipse("mid_landmark", cx, cy_clk, 14.5, 14.5, "#2A2C2E")
    c.ellipse("mid_landmark", cx, cy_clk, 12.6, 12.6, "#FFF7E2")
    c.ellipse("lit_night", cx, cy_clk, 12.6, 12.6, "#FFF0BE", a=0.95)
    c.glow_halo(cx, cy_clk, 22, "#FFE8A4", "#E89E52", 0.28)
    for ln in ("mid_landmark", "lit_night"):
        for hi in range(12):
            ang = 2.0 * math.pi * hi / 12.0
            tx = cx + 9.8 * math.sin(ang)
            ty = cy_clk - 9.8 * math.cos(ang)
            c.ellipse(ln, tx, ty, 0.85 if hi % 3 else 1.25, 0.85 if hi % 3 else 1.25, "#1E2022")
        # Hour hand (5:45 / 8:15 evocative London twilight -> ~5:45 Golden Hour)
        c.poly(ln, [(cx - 1.1, cy_clk + 0.8), (cx + 1.1, cy_clk - 0.8), (cx - 0.5, cy_clk + 6.8), (cx - 2.2, cy_clk + 6.2)], "#1B1D20")
        # Minute hand
        c.poly(ln, [(cx - 0.7, cy_clk + 0.4), (cx + 0.7, cy_clk - 0.4), (cx - 8.2, cy_clk - 6.0), (cx - 9.0, cy_clk - 4.8)], "#1B1D20")
        c.ellipse(ln, cx, cy_clk, 1.4, 1.4, "#B89048")


def _draw_westminster_bridge_and_bus(c: PlaceSceneCanvas) -> None:
    # Classic sage-green cast-iron Westminster Bridge spanning x=228..732 (on near_street so it sits cleanly in front of Parliament!)
    c.rect("near_street", 228, 174, 504, 7.5, "#3E6B62")
    c.rect("near_street", 228, 172, 504, 2.2, "#92B4A6")
    for ax_w in (290, 390, 490, 590, 690):
        # Elliptical arch spandrel & carved stone pier
        c.path("near_street", f"M{ax_w - 44},196Q{ax_w},175,{ax_w + 44},196L{ax_w + 44},181L{ax_w - 44},181Z", "#3B665D")
        c.path("near_street", f"M{ax_w - 39},196Q{ax_w},178,{ax_w + 39},196Z", "#1B3444")
        c.rect("near_street", ax_w - 50, 179, 10, 19, "#8E8A80")
        c.rect("near_street", ax_w - 49, 179, 8, 2.2, "#C8C2B6")
        # Subtle glowing bridge globe lamps
        c.rect("near_street", ax_w - 45.8, 161, 1.6, 12, "#202A28")
        c.ellipse("near_street", ax_w - 45.0, 160, 2.6, 2.6, "#FFF2C8")
        c.ellipse("lit_night", ax_w - 45.0, 160, 3.0, 3.0, "#FFE498", a=0.92)
        c.glow_halo(ax_w - 45.0, 160, 10, "#FFE090", "#EA9A48", 0.28)

    # Iconic scarlet-red Routemaster DOUBLE-DECKER BUS crossing Westminster Bridge in clear view!
    bx_b, by_b = 396.0, 150.0
    c.rect("near_street", bx_b, by_b, 58, 22.0, "#C8282E", rx=3.2)
    c.rect("near_street", bx_b + 1, by_b + 10.0, 56, 2.0, "#F2EAE0")
    # Roof route-number sign header
    c.rect("near_street", bx_b + 4, by_b + 0.8, 12, 2.0, "#242426")
    for wi_b in range(6):
        c.rect("near_street", bx_b + 4 + wi_b * 8.4, by_b + 3.0, 6.4, 5.8, "#283644", rx=1.0)
        c.rect("lit_night", bx_b + 4.8 + wi_b * 8.4, by_b + 3.6, 4.8, 4.6, "#FFE29C", a=0.88)
        if wi_b < 5:
            c.rect("near_street", bx_b + 4 + wi_b * 8.4, by_b + 13.0, 6.4, 5.2, "#283644", rx=1.0)
            c.rect("lit_night", bx_b + 4.8 + wi_b * 8.4, by_b + 13.6, 4.8, 4.0, "#FFE29C", a=0.86)
    for wh_x in (bx_b + 11, bx_b + 46):
        c.ellipse("near_street", wh_x, by_b + 21.8, 4.4, 4.4, "#1E2024")
        c.ellipse("near_street", wh_x, by_b + 21.8, 1.9, 1.9, "#B8B4AC")
    # Headlight glow cone facing right along Westminster Bridge
    c.ellipse("lit_night", bx_b + 57.2, by_b + 17.5, 2.0, 2.0, "#FFF6C8", a=0.95)
    c.poly("lit_night", [(bx_b + 58, by_b + 16), (bx_b + 84, by_b + 12), (bx_b + 84, by_b + 24), (bx_b + 58, by_b + 20)], "#FFE8A8", a=0.20)


def _draw_flanking_london_blocks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT: Classic Victorian red-brick & emerald-green London Pub ("The Westminster Arms")
    lx, lw, ltop = 6.0, 218.0, 80.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#A64E3E", "#76342A"))
    for bi in range(74):
        c.rect("mid_architecture", lx + 6 + ((bi * 29) % 204), ltop + 8 + ((bi * 13) % 72), 6.2, 2.2, "#BC6652" if bi % 2 else "#642820", a=0.34)
    # Steep slate mansard roof, stone dormers & brick chimney stack
    c.poly("mid_architecture", [(lx - 2, ltop), (lx + 12, ltop - 22), (lx + lw - 12, ltop - 22), (lx + lw + 2, ltop)], grad=lin_grad(lx, ltop - 22, lx, ltop, "#4A5666", "#2E3642"))
    for ch_x in (lx + 24, lx + lw - 38):
        c.rect("mid_architecture", ch_x, ltop - 34, 15, 13, "#964638")
        c.rect("mid_architecture", ch_x + 2, ltop - 39, 3.6, 5.5, "#C27256")
        c.rect("mid_architecture", ch_x + 9.4, ltop - 39, 3.6, 5.5, "#C27256")
    for dx_l in (lx + 38, lx + 102, lx + 162):
        c.poly("mid_architecture", [(dx_l - 2, ltop - 8), (dx_l + 10, ltop - 22), (dx_l + 22, ltop - 8)], "#EAE2D0")
        c.rect("mid_architecture", dx_l + 2, ltop - 10, 16, 10, "#24303C")
        c.rect("lit_night", dx_l + 3.2, ltop - 9, 13.6, 8, "#FFE29C", a=0.78)
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#EFE6D4", "#FFFBF2", "#7C6E60")
    for wy_l in (ltop + 16, ltop + 54):
        for wx_l in (lx + 20, lx + 86, lx + 152):
            c.rect("mid_architecture", wx_l - 2, wy_l - 2, 42, 32, "#EFE6D4")
            c.rect("mid_architecture", wx_l, wy_l, 38, 28, "#22303C")
            c.rect("mid_architecture", wx_l + 18.2, wy_l, 1.6, 28, "#F4ECDC", a=0.80)
            c.rect("mid_architecture", wx_l, wy_l + 13, 38, 1.4, "#F4ECDC", a=0.76)
            c.rect("lit_night", wx_l + 1.4, wy_l + 1.4, 35.2, 25.2, "#FFE29C", a=0.76)
            c.rect("lit_night", wx_l + 18.2, wy_l + 1.0, 1.6, 26, "#36261E", a=0.86)
            c.rect("lit_night", wx_l + 1.4, wy_l + 13, 35.2, 1.4, "#36261E", a=0.82)
    # Emerald-green timber London pub frontage + brass bracket sign + scalloped burgundy awning
    c.rect("mid_architecture", lx + 8, gy - 58, lw - 16, 58, "#1F443A")
    c.rect("mid_architecture", lx + 14, gy - 50, lw - 28, 36, "#4A3628")
    c.rect("lit_night", lx + 14, gy - 50, lw - 28, 36, "#FFD888", a=0.78)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#17342C" if ln == "mid_architecture" else "#1E1614")
        # Paneled leaded window dividers & cozy hanging pub pendant lamps
        for dv_x in (lx + 54, lx + 94, lx + 134):
            c.rect(ln, dv_x, gy - 50, 2.2, 36, "#1F443A")
        c.rect(ln, lx + 146, gy - 46, 32, 32, "#7C262E")
        c.rect(ln, lx + 152, gy - 42, 20, 16, "#FFE6A4", a=0.88)
    for lp_x in (lx + 34, lx + 74, lx + 114):
        c.ellipse("lit_night", lp_x, gy - 40, 3.2, 3.0, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 11, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 4, gy - 72, lw - 8, 14, 10, "#7C242C", "#F6EFE0", "#1E1414")
    # Projecting wrought-iron hanging pub sign cleanly mounted on brick corner (clear of Victoria Tower!)
    c.rect("mid_architecture", lx + lw - 2, gy - 84, 16, 2.0, "#242A2E")
    c.rect("mid_architecture", lx + lw + 2, gy - 82, 12, 17, "#8C2C32", rx=1.4)
    c.ellipse("mid_architecture", lx + lw + 8.0, gy - 73.5, 3.8, 3.8, "#E8C468")

    # RIGHT: Cream-stucco Belgravia Georgian Townhouse & Navy Bookshop / Tea Merchant
    rx, rw, rtop = 736.0, 218.0, 82.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#F2E9D6", "#D2C6B0"))
    for fi in range(60):
        c.rect("mid_architecture", rx + 6 + ((fi * 31) % 204), rtop + 10 + ((fi * 17) % 124), 4.2, 1.3, "#FFF9EE" if fi % 2 else "#9C907E", a=0.26)
    c.poly("mid_architecture", [(rx - 2, rtop), (rx + 12, rtop - 22), (rx + rw - 12, rtop - 22), (rx + rw + 2, rtop)], grad=lin_grad(rx, rtop - 22, rx, rtop, "#566272", "#343E4A"))
    for ch_x in (rx + 26, rx + rw - 40):
        c.rect("mid_architecture", ch_x, rtop - 34, 14, 13, "#CEC2AC")
        c.rect("mid_architecture", ch_x + 2, rtop - 39, 3.4, 5.5, "#B6644A")
        c.rect("mid_architecture", ch_x + 8.6, rtop - 39, 3.4, 5.5, "#B6644A")
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#FAF4E8", "#FFFDF6", "#9E9282")
    for wy_r in (rtop + 16, rtop + 54):
        for wx_r in (rx + 22, rx + 88, rx + 154):
            c.rect("mid_architecture", wx_r - 2, wy_r - 2, 40, 32, "#FAF6EC")
            c.rect("mid_architecture", wx_r, wy_r, 36, 28, "#223240")
            c.rect("mid_architecture", wx_r + 17.2, wy_r, 1.5, 28, "#F8F2E4", a=0.80)
            c.rect("mid_architecture", wx_r, wy_r + 13, 36, 1.3, "#F8F2E4", a=0.76)
            c.rect("lit_night", wx_r + 1.4, wy_r + 1.4, 33.2, 25.2, "#FFE29C", a=0.76)
            c.rect("lit_night", wx_r + 17.2, wy_r + 1.0, 1.5, 26, "#32261E", a=0.86)
            c.rect("lit_night", wx_r + 1.4, wy_r + 13, 33.2, 1.3, "#32261E", a=0.82)
    # Navy timber Bookshop / Tea Merchant storefront
    c.rect("mid_architecture", rx + 8, gy - 58, rw - 16, 58, "#213654")
    c.rect("mid_architecture", rx + 14, gy - 50, rw - 28, 36, "#544032")
    c.rect("lit_night", rx + 14, gy - 50, rw - 28, 36, "#FFD888", a=0.76)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#182840" if ln == "mid_architecture" else "#1E1818")
        # Colorful book spines & tea caddies
        for bi in range(11):
            c.rect(ln, rx + 22 + bi * 10.2, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C8483E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
        c.rect(ln, rx + 146, gy - 46, 32, 32, "#213654")
        c.rect(ln, rx + 152, gy - 42, 20, 16, "#FFE6A4", a=0.88)
    for lp_x in (rx + 42, rx + 88, rx + 128):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 4, gy - 72, rw - 8, 14, 10, "#213654", "#F8F2E4", "#161B24")


def _draw_embankment_and_icons(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Granite Victoria Embankment parapet wall framing the Thames promenade
    c.rect("near_street", 224, gy - 16, 512, 16, grad=lin_grad(224, gy - 16, 224, gy, "#CFC8BC", "#9A938A"))
    c.rect("near_street", 222, gy - 19, 516, 4.0, "#EFE8DC")
    for pi in range(12):
        px_b = 236 + pi * 42
        c.rect("near_street", px_b, gy - 15, 2.0, 14, "#8A847C", a=0.45)

    # Iconic RED K6 TELEPHONE BOX on left embankment (x=276..298)
    kx, ky, kw, kh = 276.0, gy - 50.0, 22.0, 50.0
    c.rect("near_street", kx, ky + 6, kw, kh - 6, "#C4262E")
    c.path("near_street", f"M{kx - 1},{ky + 6}Q{kx + kw * 0.5},{ky - 4},{kx + kw + 1},{ky + 6}Z", "#B01E26")
    c.rect("near_street", kx + 3, ky + 3, kw - 6, 3.2, "#F6EFE4")
    # Classic 3x5 paned glass grid glowing warmly inside at Blue Hour!
    c.rect("near_street", kx + 3.2, ky + 9, kw - 6.4, 28, "#283640")
    c.rect("lit_night", kx + 3.8, ky + 9.6, kw - 7.6, 26.8, "#FFE6A2", a=0.90)
    c.glow_halo(kx + kw * 0.5, ky + 22, 14, "#FFE298", "#E68248", 0.30)
    for ln in ("near_street", "lit_night"):
        for r_i in range(1, 4):
            c.rect(ln, kx + 3.2, ky + 9 + r_i * 7.0, kw - 6.4, 1.2, "#B8222A")
        for c_i in (1, 2):
            c.rect(ln, kx + 3.2 + c_i * 5.2, ky + 9, 1.2, 28, "#B8222A")
    c.rect("near_street", kx - 1, gy - 3, kw + 2, 3.2, "#2C2E32")

    # Classic red Royal Mail PILLAR BOX on right embankment (x=686..700)
    px_m, pw_m = 686.0, 14.0
    c.rect("near_street", px_m, gy - 32, pw_m, 29, "#C6242C")
    c.ellipse("near_street", px_m + pw_m * 0.5, gy - 32, pw_m * 0.5 + 1.0, 4.2, "#AC1E26")
    c.rect("near_street", px_m + 3.2, gy - 23, 7.6, 2.2, "#1E1C1E")
    c.rect("near_street", px_m + 3.5, gy - 17, 7.0, 6.2, "#F6F0E4")
    c.rect("near_street", px_m - 0.8, gy - 3.2, pw_m + 1.6, 3.2, "#242426")

    # Sculpted London Plane trees positioned in the embankment opening (zero window overlap!)
    c.botanical_tree(246, gy, 114, 26, 20, "#2A563C", "#488454", "#76B672", "#A8DC96", seed=23)
    c.botanical_tree(720, gy, 116, 26, 20, "#7C6220", "#AE8C32", "#DAB64C", "#F6DC80", seed=37)

    # Ornate wrought-iron London embankment Dolphin Lamps casting warm golden cones
    for lx in (340, 480, 622):
        c.rect("near_street", lx - 1.8, 152, 3.6, gy - 152, "#1E262A")
        c.poly("near_street", [(lx - 5.4, 152), (lx + 5.4, 152), (lx + 3.8, 156), (lx - 3.8, 156)], "#1E262A")
        c.poly("near_street", [(lx - 4.4, 152), (lx - 3.0, 143), (lx + 3.0, 143), (lx + 4.4, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.4, 143), (lx, 138), (lx + 5.4, 143)], "#1E262A")
        c.ellipse("lit_night", lx, 148, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 8, 154), (lx + 8, 154), (lx + 32, gy + 28), (lx - 32, gy + 28)], "#FFD888", a=0.14)

    # Hand-laid Yorkstone promenade slabs & warm wet specular flecks
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#A8A298", "#6C6862"))
    stone_cols = ["#B8B2A6", "#969088", "#C4BEB2", "#827C74"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 30 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F2ECE0", a=0.22)
            x_cur += w
            idx += 1
    # Subtle evening rainwater puddle reflections along embankment pavement
    for px_w, pw_w, py_w in [(336, 48, gy + 28), (478, 56, gy + 38), (618, 44, gy + 26)]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.2, "#FFD886", a=0.18)
    for i in range(420):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F4EEE2" if i % 2 else "#3E3A36", a=0.20)


def build_london() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/london",
        "London",
        "Big Ben · Palace of Westminster · Thames · K6 Phone Box & Bus",
        ground_y=PLACE_GROUND_Y,
    )
    # Call _draw_westminster_bridge_and_bus AFTER _draw_westminster_and_big_ben so near_street bus/bridge cleanly sit in front!
    _draw_sky_and_thames(c)
    _draw_westminster_and_big_ben(c)
    _draw_flanking_london_blocks(c)
    _draw_westminster_bridge_and_bus(c)
    _draw_embankment_and_icons(c)
    return c.to_scene_dict()
