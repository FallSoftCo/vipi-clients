"""#139 Norway · Western Fjords — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Geirangerfjord, Waterfall & Rorbu (shard-04):
  - Luminous Nordic twilight sky (deep indigo -> rose-peach horizon haze) with
    a delicate emerald-mint aurora whisper, drifting mist & 36 stars
  - Dramatic towering V-shaped faceted granite fjord cliffs plunging straight
    into mirror-calm emerald-teal fjord water beneath snow-dusted summits
  - Cascading multi-ribbon Seven Sisters style white waterfall plunging down
    the sheer cliff face into billowing spray mist
  - Traditional crimson-red Norwegian wooden *rorbu* boathouse & turf-roofed
    cabin perched on timber pier pilings with glowing amber window reflections
  - Classic white-and-blue Norwegian fjord ferry gliding across mirrored water,
    Nordic drooping spruces, mossy granite boulders & weathered timber quay
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _nordic_spruce(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float) -> None:
    c.rect(layer, x - 1.6, base_y - 10, 3.2, 10, "#4A3628")
    tiers = 5
    for ti in range(tiers):
        frac = ti / float(tiers)
        ty = base_y - 10 - frac * (h - 14)
        tw = w * (1.0 - frac * 0.70)
        th = (h / tiers) * 1.45
        c.path(
            layer,
            f"M{_r(x)},{_r(ty - th)}Q{_r(x - tw * 0.6)},{_r(ty - th * 0.3)},{_r(x - tw)},{_r(ty)}"
            f"Q{_r(x)},{_r(ty - th * 0.14)},{_r(x + tw)},{_r(ty)}"
            f"Q{_r(x + tw * 0.6)},{_r(ty - th * 0.3)},{_r(x)},{_r(ty - th)}Z",
            "#1E3E36" if ti % 2 == 0 else "#284E42",
        )
        c.path(
            layer,
            f"M{_r(x)},{_r(ty - th)}Q{_r(x - tw * 0.5)},{_r(ty - th * 0.3)},{_r(x - tw * 0.86)},{_r(ty - 1)}"
            f"Q{_r(x - tw * 0.2)},{_r(ty - th * 0.22)},{_r(x)},{_r(ty - th * 0.35)}Z",
            "#467460",
            a=0.52,
        )


def _draw_sky_and_fjords(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#142644", "#ECA888", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        52,
        PLACE_VB_W,
        144,
        grad=lin_grad(0, 52, 0, 196, "#4C6A88", "#FCE2BA", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        134,
        248,
        104,
        grad=rad_grad(480, 134, 248, "#FFF4DA", "#D4886A", 0.44, 0.0),
    )
    # Subtle Nordic emerald-teal aurora whisper glowing softly at Blue Hour!
    c.path(
        "lit_night",
        "M96,46Q280,14,470,42Q680,70,884,26L884,48Q680,92,470,62Q280,34,96,68Z",
        grad=lin_grad(96, 20, 884, 70, "#50E2B4", "#6AB2E8", 0.0, 0.24),
        a=0.26,
    )
    c.cirrus_streak(186, 24, 188, 3.0, "#FFEAD2", 0.24)
    c.cirrus_streak(738, 20, 186, 3.0, "#E4D4EC", 0.22)
    # Delicate soaring Nordic seabirds gliding through the fjord gap
    for bx_s, by_s, sc in [(394, 82, 1.0), (412, 74, 0.85), (528, 66, 0.9), (552, 78, 0.78), (470, 90, 0.72)]:
        c.path("sky_haze", f"M{bx_s - 6 * sc},{by_s}Q{bx_s - 2 * sc},{by_s - 4 * sc},{bx_s},{by_s - 1 * sc}Q{bx_s + 2 * sc},{by_s - 4 * sc},{bx_s + 6 * sc},{by_s}Q{bx_s + 2 * sc},{by_s - 1.5 * sc},{bx_s},{by_s + 1 * sc}Q{bx_s - 2 * sc},{by_s - 1.5 * sc},{bx_s - 6 * sc},{by_s}Z", "#F2EEE8", a=0.72)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(36):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Distant snow-capped inner fjord peaks centered inside the dramatic V-notch!
    c.poly("far_horizon", [(320, 186), (430, 108), (484, 126), (546, 94), (656, 186)], grad=lin_grad(480, 94, 480, 186, "#8896AE", "#4A6078"))
    # Crisp snow cap sunlit planes on distant fjord peaks
    c.poly("far_horizon", [(430, 108), (410, 130), (432, 124), (452, 132)], "#F2F4F8", a=0.86)
    c.poly("far_horizon", [(546, 94), (522, 122), (548, 118), (572, 128)], "#F8FAFC", a=0.90)
    # Soft drifting mist ribbons hugging the mid fjord chasm
    for mx_w, my_w, rx_w, ry_w in [(380, 152, 112, 14), (580, 144, 124, 16), (480, 168, 150, 12)]:
        c.ellipse("far_horizon", mx_w, my_w, rx_w, ry_w, "#F0EBE6", a=0.24)

    # Dramatic LEFT sheer faceted fjord wall plunging straight into water!
    c.poly("mid_landmark", [(0, 26), (118, 42), (242, 72), (346, 114), (412, 184), (0, 184)], grad=lin_grad(0, 26, 412, 184, "#3A4B5C", "#233344"))
    c.poly("mid_landmark", [(0, 26), (118, 42), (176, 184), (0, 184)], "#4E6274", a=0.55)
    c.poly("mid_landmark", [(118, 42), (242, 72), (268, 184), (176, 184)], "#2D3F50", a=0.70)
    # Organic scalloped snow ridges hugging left & right cliff contours (no boxy bars!)
    c.path("mid_landmark", "M12,32Q68,36,118,46Q86,58,48,50Q22,46,12,32Z", "#EEF3F7", a=0.76)
    c.path("mid_landmark", "M142,56Q194,64,232,76Q204,88,168,78Q146,72,142,56Z", "#E6ECF2", a=0.68)
    # Dramatic RIGHT sheer faceted fjord wall!
    c.poly("mid_landmark", [(960, 34), (836, 48), (710, 82), (618, 122), (558, 184), (960, 184)], grad=lin_grad(960, 34, 558, 184, "#4C5C6C", "#263646"))
    c.poly("mid_landmark", [(960, 34), (836, 48), (776, 184), (960, 184)], "#5C6E80", a=0.52)
    c.poly("mid_landmark", [(836, 48), (710, 82), (694, 184), (776, 184)], "#304252", a=0.68)
    c.path("mid_landmark", "M840,52Q892,40,944,38Q918,56,876,60Q850,62,840,52Z", "#EEF3F7", a=0.78)
    c.path("mid_landmark", "M718,84Q764,68,804,64Q786,80,746,88Q724,92,718,84Z", "#E4EAF0", a=0.68)
    # Multi-ribbon cascading SEVEN SISTERS WHITE WATERFALL emerging organically from cliff shelf!
    for wx_f, wy_top, ww_f in [(248, 86, 6.2), (262, 88, 10.5), (280, 96, 5.4), (292, 102, 4.2)]:
        c.ellipse("mid_landmark", wx_f + ww_f * 0.5, wy_top + 1.5, ww_f * 0.85, 3.2, "#EEF6FA", a=0.78)
        c.rect("mid_landmark", wx_f, wy_top, ww_f, 184 - wy_top, grad=lin_grad(wx_f, wy_top, wx_f, 184, "#F6FAFC", "#B8DDE8"), a=0.88)
        for st in range(5):
            c.rect("mid_landmark", wx_f + 1.0, wy_top + 6 + st * 16, max(1.4, ww_f - 2.4), 7.5, "#FFFFFF", a=0.58)
    for fi in range(88):
        lx_g = 12 + ((fi * 37) % 320)
        ly_g = 64 + ((fi * 17) % 112)
        if ly_g > 36 + lx_g * 0.30:
            c.rect("mid_landmark", lx_g, ly_g, 10 + (fi % 4) * 5, 2.0, "#5C7488" if fi % 3 == 0 else ("#2A483E" if fi % 3 == 1 else "#1A2836"), a=0.38)
        rx_g = 620 + ((fi * 41) % 324)
        ry_g = 68 + ((fi * 19) % 108)
        if ry_g > 34 + (960 - rx_g) * 0.28:
            c.rect("mid_landmark", rx_g, ry_g, 10 + (fi % 4) * 5, 2.0, "#6E8496" if fi % 3 == 0 else ("#2E4E42" if fi % 3 == 1 else "#1C2A38"), a=0.38)
    # Iconic high-shelf Norwegian cliffside farmstead (Skageflå echo) clinging to right fjord ledge!
    c.poly("mid_landmark", [(718, 122), (768, 118), (784, 130), (708, 132)], "#3E6242")
    c.rect("mid_landmark", 734, 112, 16, 10, "#B4362C")
    c.poly("mid_landmark", [(732, 112), (742, 106), (752, 112)], "#4A5A42")
    c.ellipse("lit_night", 742, 117, 1.4, 1.3, "#FFE49C", a=0.86)
    # Traditional Lofoten/fjord wooden stockfish drying A-frame rack (hjell) & weathered barrel shed (mid_architecture)
    gy = c.ground_y
    hx_j = 852.0
    c.rect("mid_architecture", hx_j, gy - 42, 54, 42, grad=lin_grad(hx_j, gy - 42, hx_j + 54, gy - 42, "#8A6248", "#5E402C"))
    for bi in range(18):
        c.rect("mid_architecture", hx_j + 4 + ((bi * 11) % 44), gy - 38 + ((bi * 7) % 30), 4.6, 1.5, "#B68C6E" if bi % 2 else "#382418", a=0.35)
    c.poly("mid_architecture", [(hx_j - 5, gy - 42), (hx_j + 27, gy - 58), (hx_j + 59, gy - 42)], "#3A4E3C")
    c.rect("mid_architecture", hx_j + 20, gy - 26, 14, 26, "#3A261A")
    # Classic wooden stockfish A-frame rack overlooking fjord
    rx_j = 304.0
    for px_j in (rx_j, rx_j + 34):
        c.poly("mid_architecture", [(px_j - 6, gy - 4), (px_j, gy - 34), (px_j + 2.4, gy - 34), (px_j - 3.6, gy - 4)], "#6E523C")
        c.poly("mid_architecture", [(px_j + 6, gy - 4), (px_j, gy - 34), (px_j + 2.4, gy - 34), (px_j + 8.4, gy - 4)], "#5E4430")
    c.rect("mid_architecture", rx_j - 2, gy - 28, 38, 2.2, "#7C5E46")
    for fi_c in range(6):
        c.rect("mid_architecture", rx_j + 2 + fi_c * 5.6, gy - 26, 2.2, 8.5, "#DFD4BC")
        c.ellipse("mid_architecture", rx_j + 3.1 + fi_c * 5.6, gy - 17.5, 1.8, 1.4, "#C4B69A")
    # Extra mossy snow-flecked granite strata & alpine tundra flecks along sheer walls
    for fi in range(64):
        lx_t = 18 + ((fi * 43) % 300)
        ly_t = 80 + ((fi * 19) % 92)
        if ly_t > 44 + lx_t * 0.30:
            c.rect("mid_architecture", lx_t, ly_t, 8 + (fi % 3) * 4, 1.6, "#88A0B0" if fi % 2 else "#385A48", a=0.30)
    # Slender secondary bridal-veil waterfall emerging cleanly below right cliff ridge
    for rw_x, rw_top, rw_w in [(662, 114, 4.2), (670, 112, 3.0)]:
        c.ellipse("mid_landmark", rw_x + rw_w * 0.5, rw_top + 1.2, rw_w * 0.9, 2.6, "#EEF6FA", a=0.72)
        c.rect("mid_landmark", rw_x, rw_top, rw_w, 184 - rw_top, grad=lin_grad(rw_x, rw_top, rw_x, 184, "#F2F8FA", "#A8D4E4"), a=0.82)
        for st in range(4):
            c.rect("mid_landmark", rw_x + 0.6, rw_top + 6 + st * 15, max(1.0, rw_w - 1.4), 6.5, "#FFFFFF", a=0.56)
    c.ellipse("mid_landmark", 667, 183, 24, 9, "#EBF4F8", a=0.62)
    # Billowing luminous waterfall splash mist at left base + drifting lower gorge haze
    for mx_s, my_s, rx_s, ry_s in [(266, 182, 38, 12), (244, 184, 24, 9), (290, 183, 26, 9), (266, 174, 20, 7)]:
        c.ellipse("mid_landmark", mx_s, my_s, rx_s, ry_s, "#EEF6FA", a=0.68)

    # Mirror-calm EMERALD-INDIGO fjord water reflecting snow peaks & crimson rorbu!
    c.rect("mid_water", 0, 180, PLACE_VB_W, 52, grad=lin_grad(0, 180, 0, 232, "#1D4E5E", "#0E2836"))
    # Inverted soft mountain reflection
    c.poly("mid_water", [(320, 182), (430, 224), (484, 212), (546, 228), (656, 182)], "#4A7288", a=0.22)
    # Shimmering fjord ripples & waterfall foam streaks
    for gi in range(118):
        gx_w = 14 + ((gi * 53 + (gi // 7) * 19) % 932)
        gy_w = 183 + ((gi * 7) % 45)
        c.rect("mid_water", gx_w, gy_w, 14 + (gi % 4) * 6, 1.2, "#D2EBF0" if gi % 2 else "#96C4C8", a=0.30)
        if gi % 3 == 0:
            c.rect("lit_night", gx_w + 1.0, gy_w, 10 + (gi % 3) * 5, 1.1, "#8AE8CE", a=0.22)


def _draw_rorbu_ferry_and_quay(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Classic solid white-and-cobalt Norwegian FJORD FERRY gliding clearly in open fjord water!
    fx_b = 480.0
    c.poly("mid_water", [(fx_b - 52, 200), (fx_b + 54, 200), (fx_b + 46, 209), (fx_b - 44, 209)], "#183E68")
    c.rect("mid_water", fx_b - 42, 188, 86, 12.5, "#F6F8FA", rx=2.2)
    c.rect("mid_water", fx_b - 22, 179, 44, 10.0, "#F6F8FA", rx=1.8)
    c.rect("mid_water", fx_b - 40, 198, 82, 2.2, "#C83E3A")
    # Crisp saloon deck windows (subdued blue-gray day, warm amber glow night)
    for wi_f in range(6):
        wx_s = fx_b - 36 + wi_f * 12.5
        c.rect("mid_water", wx_s, 191, 9.2, 4.8, "#2C4256")
        c.rect("lit_night", wx_s + 0.6, 191.6, 8.0, 3.6, "#FFE49C", a=0.88)
    c.rect("mid_water", fx_b - 17, 181.5, 34, 4.5, "#2C4256")
    c.rect("lit_night", fx_b - 15.8, 182.2, 31.6, 3.2, "#FFE49C", a=0.88)
    c.rect("mid_water", fx_b + 8, 171, 5.2, 8.0, "#C83E3A")
    c.rect("mid_water", fx_b + 8, 171, 5.2, 2.2, "#183E68")
    c.rect("mid_water", fx_b - 8, 169, 1.8, 10.0, "#46525E")
    # Soft white ferry wake trailing behind stern
    c.rect("mid_water", fx_b - 92, 206, 42, 2.2, "#E4F4F8", a=0.45)

    # HERO FOREGROUND LANDMARKS: Crimson Norwegian wooden RORBU boathouses on timber pilings!
    for rx_r, rw_r, rh_r, col_hi, col_lo, roof in [
        (68, 92, 68, "#B4362C", "#7C221C", "#3A4046"),
        (166, 74, 58, "#D49838", "#9C6E24", "#4A5A42"),
        (748, 96, 72, "#B4362C", "#7C221C", "#363E44"),
    ]:
        # Timber pilings descending down to waterline
        for px_p in range(int(rx_r + 6), int(rx_r + rw_r - 2), 16):
            c.rect("near_street", px_p, gy - 14, 4.4, 16, "#4A3426")
        by_top = gy - 12 - rh_r
        c.rect("near_street", rx_r, by_top, rw_r, rh_r, grad=lin_grad(rx_r, by_top, rx_r + rw_r, by_top, col_hi, col_lo))
        # Vertical Nordic wood-board cladding texture lines
        for vx_b in range(int(rx_r + 5), int(rx_r + rw_r - 3), 7):
            c.rect("near_street", vx_b, by_top + 2, 1.2, rh_r - 4, "#FFFFFF" if (vx_b % 2) else "#1E1210", a=0.14)
        # Crisp white Norwegian fascia trim & pitched slate/grass roof!
        c.poly("near_street", [(rx_r - 8, by_top), (rx_r + rw_r * 0.5, by_top - 26), (rx_r + rw_r + 8, by_top)], roof)
        c.poly("near_street", [(rx_r - 9, by_top), (rx_r + rw_r * 0.5, by_top - 28), (rx_r + rw_r + 9, by_top), (rx_r + rw_r + 9, by_top + 3.2), (rx_r + rw_r * 0.5, by_top - 24.4), (rx_r - 9, by_top + 3.2)], "#FAF6EE")
        # Crisp white-framed Nordic multi-pane glowing cabin windows!
        cols = 2 if rw_r >= 78 else 1
        for ci in range(cols):
            wx = rx_r + (18 + ci * (rw_r - 56)) if cols == 2 else (rx_r + rw_r * 0.5 - 10)
            wy = by_top + 18
            c.rect("near_street", wx - 2.0, wy - 2.0, 24.0, 24.0, "#FAF6EE")
            c.rect("near_street", wx, wy, 20.0, 20.0, "#24303C")
            c.rect("lit_night", wx + 1.0, wy + 1.0, 18.0, 18.0, "#FFE29C", a=0.86)
            for ln in ("near_street", "lit_night"):
                c.rect(ln, wx + 9.4, wy, 1.2, 20.0, "#FAF6EE")
                c.rect(ln, wx, wy + 9.4, 20.0, 1.2, "#FAF6EE")
        # Boat-shed wooden double door & warm brass bulkhead lamp
        dx_d = rx_r + rw_r * 0.5 - 10
        c.rect("near_street", dx_d, gy - 34, 20, 22, "#462A1E")
        c.rect("near_street", dx_d + 9.4, gy - 34, 1.2, 22, "#FAF6EE")
        c.ellipse("lit_night", dx_d + 24, gy - 26, 2.4, 2.6, "#FFF2C0")
        c.glow_halo(dx_d + 24, gy - 26, 12, "#FFE498", "#E89242", 0.34)

    # Sculpted drooping Nordic spruces framing left & right granite shoreline ledges
    for sx_t, by_t, h_t, w_t in [
        (22, gy - 4, 96, 18), (44, gy - 4, 72, 14),
        (266, gy - 4, 82, 16), (294, gy - 4, 62, 12),
        (698, gy - 4, 86, 16), (726, gy - 4, 68, 13),
        (882, gy - 4, 98, 19), (916, gy - 4, 76, 15),
    ]:
        _nordic_spruce(c, "near_street", sx_t, by_t, h_t, w_t)

    # Coiled-rope timber bollards, wooden lobster crates, mossy boulders & harbor lanterns (flanking ferry cleanly!)
    for bx_p in (348, 612):
        c.rect("near_street", bx_p - 2.0, gy - 54, 4.0, 54, "#2B2D30")
        c.rect("near_street", bx_p - 5.2, gy - 58, 10.4, 4.6, "#2B2D30")
        c.rect("lit_night", bx_p - 3.6, gy - 56.6, 7.2, 5.2, "#FFF2C0")
        c.glow_halo(bx_p, gy - 54, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(bx_p - 5, gy - 51), (bx_p + 5, gy - 51), (bx_p + 28, gy + 24), (bx_p - 28, gy + 24)], "#FFE6A2", a=0.14)
    for bol_x in (392, 568):
        c.rect("near_street", bol_x - 4.5, gy - 12, 9.0, 12, "#46423E", rx=1.8)
        c.rect("near_street", bol_x - 5.4, gy - 8.5, 10.8, 2.2, "#C4A676")
        c.rect("near_street", bol_x - 5.4, gy - 5.5, 10.8, 2.2, "#A88C5E")
    # Hanging orange Norwegian mooring buoys on rorbu walls + wooden fish crates
    for bu_x in (78, 150, 756, 834):
        c.ellipse("near_street", bu_x, gy - 26, 4.2, 5.2, "#E45C36")
        c.ellipse("near_street", bu_x - 1.2, gy - 27.5, 1.6, 2.0, "#F89A74", a=0.55)
    for cr_x, cr_y in [(248, gy - 11), (266, gy - 11), (257, gy - 22), (664, gy - 11), (682, gy - 11)]:
        c.rect("near_street", cr_x, cr_y, 16, 11.0, "#B88A58")
        c.rect("near_street", cr_x, cr_y + 3.6, 16, 1.2, "#7C5630")
        c.rect("near_street", cr_x, cr_y + 7.4, 16, 1.2, "#7C5630")
    # Mossy granite fjord boulders & coastal heather tufts along boardwalk edge
    for rx_r, rw_r, rh_r in [(18, 24, 11), (42, 16, 8), (316, 22, 10), (636, 20, 9), (860, 26, 12), (912, 20, 9)]:
        c.ellipse("near_street", rx_r, gy - 2, rw_r * 0.5, rh_r * 0.5, "#686E74")
        c.ellipse("near_street", rx_r - 2, gy - 4, rw_r * 0.34, rh_r * 0.28, "#8A9298", a=0.55)
        c.ellipse("near_street", rx_r + 3, gy - rh_r * 0.45, 5.2, 2.4, "#5A7848", a=0.65)
    # Extra weathered timber plank texture + iron nails along boardwalk
    for fi in range(180):
        c.rect("ground_surface", 6 + ((fi * 61) % 948), gy + 2 + ((fi * 23) % 82), 5.6, 1.0, "#463E38" if fi % 2 else "#E8E0D4", a=0.20)

    # Weathered silver-driftwood Norwegian coastal quay boardwalk planks!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#7E7872", "#4E4842"))
    plank_cols = ["#8C847C", "#706862", "#9A9288", "#645C56"]
    for row in range(7):
        ry = gy + 1 + row * 12.5
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 11.2, plank_cols[row % len(plank_cols)], a=0.90)
        c.rect("ground_surface", 0, ry + 1.0, PLACE_VB_W, 1.3, "#F2ECE4", a=0.18)
        for ji in range(14):
            jx = ((ji * 79 + row * 43) % 940) + 10
            c.rect("ground_surface", jx, ry, 1.4, 11.2, "#36302C", a=0.52)
            # Paired iron boardwalk nails on each plank joint
            c.ellipse("ground_surface", jx - 3.6, ry + 3.2, 0.9, 0.9, "#2E2A26", a=0.70)
            c.ellipse("ground_surface", jx - 3.6, ry + 8.0, 0.9, 0.9, "#2E2A26", a=0.70)
    for i in range(420):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 4.2, 0.9, "#F6EFE6" if i % 2 else "#38322E", a=0.18)


def build_western_fjords() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "no/western_fjords",
        "Western Fjords",
        "Sheer Granite Cliffs · Seven Sisters Waterfall · Crimson Rorbu · Fjord Ferry",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_fjords(c)
    _draw_rorbu_ferry_and_quay(c)
    return c.to_scene_dict()
