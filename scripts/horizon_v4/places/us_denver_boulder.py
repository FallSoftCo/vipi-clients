"""#032 Boulder, Colorado, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Pearl Street & Flatirons museum-plate craft:
  - Rose-copper Colorado alpenglow behind the 52-degree tilted Fountain Formation
    FLATIRONS (1st, 2nd & 3rd sandstone monoliths w/ sedimentary strata fissures
    & sunlit/shaded cliff planes) rising above layered ponderosa pine foothills
  - Historic wooden Chautauqua Auditorium & CU Boulder Tuscan-sandstone Old Main
    tower (red barrel-tile roof & glowing belfry) + winding Chautauqua meadow
    trail, sandstone outcrops & layered spruce slopes
  - Pearl Street Pedestrian Mall flanked by:
    - Left: Kiln-fired red-brick Outdoor Climbing Gear Outfitter (coiled ropes,
      daypack, A-frame tent, pegboard & boot sign) & Espresso Roastery (machine,
      pendants, burlap bean sacks & mullions re-stamped cleanly on lit_night!)
    - Right: Buff-sandstone Boulder Book Store (Romanesque voussoirs, multi-row
      spines, reading pendants & open-book sign) & Dushanbe-inspired Teahouse
      (mosaic tile frieze, carved arch bay & brass filigree lanterns)
  - Overhead Edison festoons, golden quaking aspens, hanging-basket green globe
    lamps, hand-laid red-brick & sandstone mall paving, raised wildflower
    planters, mall bench, red BCycle dock, bistro patio, easel & book cart!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_flatirons(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#C4726A", "#FFE3B4", 0.0, 0.74))
    c.rect("sky_haze", 0, 72, PLACE_VB_W, 92, grad=lin_grad(0, 72, 0, 164, "#E69278", "#FFDBAC", 0.0, 0.30))
    for sx, sw, tilt, a0 in [(302, 54, 28, 0.14), (484, 68, 36, 0.16), (628, 48, 26, 0.12)]:
        c.poly("sky_haze", [(sx - sw * 0.5, 166), (sx + sw * 0.5, 166), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(482, 22, 234, 3.6, "#FFE8CC", 0.30)
    c.cirrus_streak(286, 36, 152, 3.0, "#FCD4CA", 0.24)
    c.cumulus_bank(612, 46, 192, 20, "#8E7CA2", "#CE909A", "#FDE0B6", a=0.38, seed=5)
    c.cumulus_bank(372, 38, 148, 14, "#9484A8", "#D4969E", "#FFE4BC", a=0.28, seed=9)
    mx, my = 566.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.4)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.4)}Z", "#FFF5D8", a=0.88)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2C088", 0.26)
    for i in range(20):
        c.ellipse("lit_night", 284 + ((i * 157 + 23) % 392), 8 + ((i * 43 + 11) % 58), 1.0 if i % 3 else 1.5, 1.0 if i % 3 else 1.5, "#FFF7DE", a=0.72 if i % 2 else 0.48)

    # Flagstaff / Green Mountain Back-Massif & 3 Monumental Tilted Flatirons
    c.path("far_horizon", "M236,216L252,130Q296,90,346,106Q408,42,478,68Q540,52,598,90Q648,104,700,134L714,216Z", grad=lin_grad(0, 48, 0, 216, "#56586C", "#2C3E38"))
    for ld, sd, (gx0, gy0, gx1, gy1, c0, c1), sh_col, (rx0, ry0, rx1, ry1) in [
        ("M512,206Q540,122,586,78Q608,72,622,102L658,206Z", "M588,78Q610,74,624,106L658,206L570,206Z", (522, 206, 610, 78, "#B8604A", "#DE8664"), "#583440", (526, 182, 586, 80)),
        ("M420,206Q460,102,518,56Q544,50,556,84L590,206Z", "M520,56Q546,52,558,88L590,206L492,206Z", (432, 206, 540, 56, "#C6664E", "#EB926C"), "#623644", (434, 184, 518, 58)),
        ("M306,208Q354,92,424,46Q450,42,462,78L500,208Z", "M426,46Q452,44,464,82L500,208L396,208Z", (318, 208, 444, 46, "#D47052", "#F4A276"), "#663846", (322, 186, 424, 48)),
    ]:
        c.path("far_horizon", ld, grad=lin_grad(gx0, gy0, gx1, gy1, c0, c1))
        c.path("far_horizon", sd, fill=sh_col)
        c.beam("lit_night", rx0, ry0, rx1, ry1, 2.4, "#FFAA78", a=0.38)
    for bx0, by0, bx1, by1, w_b, col, al in [
        (332, 178, 412, 82, 2.6, "#F8C296", 0.28), (350, 186, 424, 96, 1.8, "#8A4236", 0.32),
        (370, 188, 438, 108, 2.2, "#F6BE92", 0.22), (442, 178, 512, 86, 2.6, "#F8C296", 0.26),
        (462, 186, 526, 100, 1.8, "#8A4236", 0.30), (482, 190, 538, 114, 2.0, "#F4BA90", 0.22),
        (532, 180, 586, 104, 2.2, "#F4BA90", 0.24), (552, 188, 598, 118, 1.6, "#7A3A34", 0.28),
    ]:
        c.beam("far_horizon", bx0, by0, bx1, by1, w_b, col, a=al)
    for tx, tw in [(342, 34), (456, 38), (546, 30)]:
        c.poly("far_horizon", [(tx - tw * 0.5, 206), (tx, 184), (tx + tw * 0.5, 206)], "#9C6E60", a=0.45)

    # Multi-layer Chautauqua Foothills w/ meadow clearing, winding trail & sandstone outcrops!
    c.path("mid_landmark", "M238,232L238,186Q312,158,390,174Q474,148,558,172Q636,156,704,180L704,232Z", grad=lin_grad(0, 148, 0, 232, "#3E624A", "#243A2E"))
    # Sunlit Chautauqua meadow slope band & winding ochre hiking trail
    c.path("mid_landmark", "M264,232Q354,196,466,204Q566,192,690,232Z", grad=lin_grad(0, 192, 0, 232, "#547452", "#314A38"), a=0.82)
    c.path("mid_landmark", "M386,232Q424,210,456,206Q492,202,482,188Q496,200,468,210Q434,218,408,232Z", "#C8A67C", a=0.62)
    # Scattered warm foothills sandstone boulders & sagebrush flecks
    for bx, by, br in [(312, 214, 6.2), (416, 208, 4.8), (522, 206, 5.6), (558, 218, 4.4), (620, 214, 5.2)]:
        c.ellipse("mid_landmark", bx, by, br, br * 0.48, "#8E7A6C")
        c.ellipse("mid_landmark", bx - 1.4, by - 1.0, br * 0.56, br * 0.28, "#BAA692", a=0.72)
    for fi in range(28):
        c.ellipse("mid_landmark", 296 + ((fi * 67) % 368), 202 + ((fi * 17) % 24), 2.4, 1.3, ("#6D8C62", "#D8A84C", "#8B7CC0", "#4A6E4E")[fi % 4], a=0.74)

    # Historic Wooden Chautauqua Auditorium (left-center pines)
    cx_a, cy_a = 326.0, 166.0
    c.rect("mid_landmark", cx_a, cy_a + 10, 48, 18, "#C6AD86")
    c.rect("mid_landmark", cx_a + 32, cy_a + 10, 16, 18, "#A28966")
    c.poly("mid_landmark", [(cx_a - 4, cy_a + 11), (cx_a + 24, cy_a - 1), (cx_a + 52, cy_a + 11)], "#3A5A48")
    c.poly("mid_landmark", [(cx_a + 24, cy_a - 1), (cx_a + 52, cy_a + 11), (cx_a + 28, cy_a + 11)], "#284032")
    for wx_a in (cx_a + 6, cx_a + 16, cx_a + 26, cx_a + 36):
        c.rect("mid_landmark", wx_a, cy_a + 15, 5.2, 7.6, "#2E2624")
        c.rect("lit_night", wx_a + 0.6, cy_a + 15.6, 4.0, 6.4, "#FFD684", a=0.80)
    c.glow_halo(cx_a + 24, cy_a + 19, 18, "#FFD880", "#E88232", 0.24)
    # CU Boulder Tuscan-sandstone Old Main / Macky Tower (right-center pines)
    ux_m, uy_m = 584.0, 152.0
    c.rect("mid_landmark", ux_m + 10, uy_m - 6, 20, 32, "#DECEB2")
    c.rect("mid_landmark", ux_m + 22, uy_m - 6, 8, 32, "#B8A68A")
    c.poly("mid_landmark", [(ux_m + 7, uy_m - 5), (ux_m + 20, uy_m - 17), (ux_m + 33, uy_m - 5)], "#B64E38")
    c.poly("mid_landmark", [(ux_m + 20, uy_m - 17), (ux_m + 33, uy_m - 5), (ux_m + 20, uy_m - 5)], "#863424")
    c.rect("mid_landmark", ux_m, uy_m + 14, 42, 18, "#D8C6A8")
    c.poly("mid_landmark", [(ux_m - 3, uy_m + 15), (ux_m + 21, uy_m + 8), (ux_m + 45, uy_m + 15)], "#B64E38")
    for wx_u in (ux_m + 14, ux_m + 21):
        c.arch_win("mid_landmark", wx_u, uy_m - 1, 4.2, 8.0, "#2E2626")
        c.arch_win("lit_night", wx_u + 0.5, uy_m - 0.5, 3.2, 7.0, "#FFD888", a=0.80)
    c.glow_halo(ux_m + 20, uy_m + 4, 16, "#FFD880", "#E88232", 0.24)
    # Two-depth irregular ponderosa pines across foothills
    for idx, (px, py, ph) in enumerate([
        (282, 178, 28), (296, 172, 36), (312, 178, 24), (382, 174, 30), (398, 168, 38),
        (414, 176, 24), (446, 170, 28), (464, 164, 38), (482, 158, 42), (498, 166, 30),
        (518, 170, 26), (542, 172, 32), (562, 170, 36), (634, 172, 34), (650, 176, 28), (668, 180, 24),
        (338, 212, 22), (424, 216, 20), (512, 214, 24), (598, 212, 22),
    ]):
        col = "#1F372B" if idx < 16 and idx % 2 == 0 else ("#2A4838" if idx < 16 else "#3A604A")
        for tier in range(3):
            tw = (ph * 0.42) * (1.0 - tier * 0.24)
            c.poly("mid_landmark", [(px - tw, py - ph * (0.14 + tier * 0.24) + 12), (px, py - ph * (0.48 + tier * 0.26)), (px + tw, py - ph * (0.14 + tier * 0.24) + 12)], col if tier < 2 else mix(col, "#62865C", 0.26))


def _draw_left_gear_and_roastery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    lx, lw, lt = 0.0, 282.0, 74.0
    c.rect("mid_architecture", lx, lt, lw, gy - lt, grad=lin_grad(lx, lt, lx + lw, lt, "#B2543E", "#863A2C"))
    c.rect("mid_architecture", lx, gy - 14, lw, 14, "#B89A82")
    c.rect("mid_architecture", 38, lt - 22, 20, 22, "#8C3E2E")
    c.rect("mid_architecture", 35, lt - 25, 26, 3.6, "#C8B69E")
    for px_c in (41.5, 50.5):
        c.rect("mid_architecture", px_c, lt - 31, 4.4, 6.2, "#B86E4E")
    for qi in range(12):
        c.rect("mid_architecture", lw - (8.0 if qi % 2 == 0 else 5.0), lt + 16 + qi * 11, 8.0 if qi % 2 == 0 else 5.0, 7.0, "#D6BEA2", a=0.72)
    for bi in range(155):
        c.rect("mid_architecture", 8 + ((bi * 37 + (bi // 7) * 13) % 256), lt + 18 + ((bi * 19) % 86), 8.0 + (bi % 4) * 1.4, 3.0, ("#C86C52", "#723024", "#9C4834")[bi % 3], a=0.44)
    c.cornice_dentils("mid_architecture", lx, lt, lw + 2, 13, "#365E56", "#88B2A4", "#241414")

    for row in range(2):
        wy = lt + 26 + row * 38
        for ci in range(4):
            wx = 18 + ci * 63
            c.rect("mid_architecture", wx - 2, wy - 4, 40, 4.2, "#D8C6AA")
            c.rect("mid_architecture", wx - 1, wy + 26, 38, 2.6, "#C8B498")
            c.rect("mid_architecture", wx, wy, 36, 26, "#28323C")
            if (row + ci) % 3 != 1:
                c.rect("lit_night", wx + 1.2, wy + 1.2, 33.6, 23.6, "#FFD684", a=0.78)
                c.rect("mid_architecture", wx + 1.2, wy + 1.2, 5.2, 23.6, "#6C463A", a=0.46)
                c.rect("lit_night", wx + 1.2, wy + 1.2, 5.2, 23.6, "#6C463A", a=0.52)
            for mx_l, my_l, mw_l, mh_l in [(wx + 17.2, wy, 1.6, 26), (wx, wy + 12.2, 36, 1.4)]:
                c.rect("mid_architecture", mx_l, my_l, mw_l, mh_l, "#282E34")
                c.rect("lit_night", mx_l, my_l, mw_l, mh_l, "#282E34", a=0.88)
            if row == 1 and ci in (0, 2, 3):
                c.rect("mid_architecture", wx + 2, wy + 26.5, 32, 4.6, "#5C3C2A", rx=0.8)
                for fl_i in range(5):
                    c.ellipse("mid_architecture", wx + 6 + fl_i * 6.0, wy + 25.2, 3.2, 2.6, "#3C6446")
                    c.ellipse("mid_architecture", wx + 6 + fl_i * 6.0, wy + 23.6, 2.0, 1.8, "#D4483E" if fl_i % 2 == 0 else "#F2C450")

    # Left bay (x=14..136): Outdoor Climbing Gear Outfitter (crisp in BOTH GH & BH!)
    c.rect("mid_architecture", 14, 184, 122, 48, "#26282C")
    c.rect("lit_night", 18, 188, 114, 42, "#FFD888", a=0.80)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.88)]:
        for rx_r, col_r in [(34, "#D8623A"), (52, "#34848E")]:
            c.ellipse(lay, rx_r, 204, 6.2, 8.2, col_r, a=al)
            c.ellipse(lay, rx_r, 204, 3.4, 5.2, "#26282C", a=al)
        c.rect(lay, 72, 198, 15, 21, "#4A6E58", rx=3.0, a=al)
        c.rect(lay, 74, 200, 11, 6.0, "#D89A3E", rx=1.4, a=al)
        c.poly(lay, [(96, 224), (112, 202), (126, 224)], "#C84A3A", a=al)
        c.poly(lay, [(112, 202), (126, 224), (116, 224)], "#8C3226", a=al)
        # Storefront bronze mullions & transom bar
        c.rect(lay, 63, 186, 2.0, 44, "#2A2424", a=al)
        c.rect(lay, 16, 196, 118, 1.8, "#2A2424", a=al)
    c.scalloped_awning("mid_architecture", 10, 176, 130, 11, 8, "#2E5848", "#F4ECE0", "#1E1618")

    # Right bay (x=146..268): Pearl St Espresso Roastery (crisp in BOTH GH & BH!)
    c.rect("mid_architecture", 146, 184, 122, 48, "#26282C")
    c.rect("lit_night", 150, 188, 114, 42, "#FFDC8C", a=0.80)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.88)]:
        c.rect(lay, 154, 216, 106, 12, "#5E3E2A", a=al)
        c.rect(lay, 162, 206, 18, 10.5, "#788490", rx=1.2, a=al)
        c.rect(lay, 165, 208, 12, 2.4, "#2A2E36", a=al)
        c.ellipse(lay, 246, 221, 7.2, 8.2, "#9A7C58", a=al)  # burlap coffee-bean sack
        for mug_x in (190, 202, 216, 228):
            c.rect(lay, mug_x, 212, 4.8, 4.0, "#F6EEE2", rx=0.8, a=al)
        for pd_x in (172, 208, 244):
            c.rect(lay, pd_x - 0.6, 188, 1.2, 11, "#2A1F1D", a=al)
        c.rect(lay, 206, 186, 2.0, 44, "#2A2424", a=al)
        c.rect(lay, 148, 196, 118, 1.8, "#2A2424", a=al)
    for pd_x in (172, 208, 244):
        c.ellipse("lit_night", pd_x, 200, 3.6, 2.6, "#FFF8D8", a=0.94)
    c.scalloped_awning("mid_architecture", 142, 176, 130, 11, 8, "#345464", "#F4ECE0", "#1E1618")


def _draw_right_bookstore_and_teahouse(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    rx, rw, rt = 678.0, 286.0, 76.0
    c.rect("mid_architecture", rx, rt, rw, gy - rt, grad=lin_grad(rx, rt, rx + rw, rt, "#E2D0B0", "#BA9E7A"))
    c.rect("mid_architecture", rx, gy - 14, rw, 14, "#B8A484")
    for bi in range(135):
        c.rect("mid_architecture", rx + 8 + ((bi * 41 + (bi // 6) * 17) % 262), rt + 18 + ((bi * 23) % 86), 11.0 + (bi % 4) * 2.4, 3.6, ("#EFE0C6", "#A89474", "#CBB694")[bi % 3], a=0.40)
    c.path("mid_architecture", f"M{_r(rx + 80)},{_r(rt)}Q{_r(rx + 140)},{_r(rt - 26)},{_r(rx + 200)},{_r(rt)}Z", fill="#D6C29E")
    c.ellipse("mid_architecture", rx + 140, rt - 10, 9.0, 5.2, "#EFE2C8")
    for di_x in (-16, -8, 8, 16):
        c.rect("mid_architecture", rx + 140 + di_x, rt - 11.5, 2.4, 3.2, "#8C7458")
    c.rect("mid_architecture", rx + 232, rt - 22, 18, 22, "#B89E7C")
    c.rect("mid_architecture", rx + 229, rt - 25, 24, 3.4, "#E2D2B4")
    c.cornice_dentils("mid_architecture", rx - 2, rt, rw + 4, 12, "#C2AE8C", "#F6EBD6", "#463830")
    for qi in range(12):
        c.rect("mid_architecture", rx, rt + 16 + qi * 11, 8.0 if qi % 2 == 0 else 5.0, 7.0, "#EFE2C8", a=0.72)

    for row in range(2):
        wy = rt + 26 + row * 38
        for ci in range(4):
            wx = rx + 20 + ci * 63
            for vi in range(5):
                c.ellipse("mid_architecture", wx + 4 + vi * 7.0, wy + 2 + abs(vi - 2) * 3.0, 2.8, 2.8, "#EFE2C8")
            c.arch_win("mid_architecture", wx, wy, 36, 28, "#2A343E")
            c.rect("mid_architecture", wx - 1, wy + 28, 38, 2.6, "#EFE2C8")
            if (row + ci) % 3 != 0:
                c.arch_win("lit_night", wx + 1.6, wy + 1.6, 32.8, 24.8, "#FFCE76", a=0.78)
                c.rect("mid_architecture", wx + 2.0, wy + 6, 4.6, 20.4, "#744A3A", a=0.45)
                c.rect("lit_night", wx + 2.0, wy + 6, 4.6, 20.4, "#744A3A", a=0.52)
            c.rect("mid_architecture", wx + 17.2, wy + 6, 1.6, 22, "#282E34")
            c.rect("lit_night", wx + 17.2, wy + 6, 1.6, 22, "#282E34", a=0.88)

    # Left bay (rx+14..rx+144): Boulder Book Store (re-stamped cleanly on lit_night!)
    c.rect("mid_architecture", rx + 14, 184, 130, 48, "#282A2E")
    c.rect("lit_night", rx + 18, 188, 122, 42, "#FFDC8A", a=0.80)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.88)]:
        for row_y in (206, 220):
            c.rect(lay, rx + 22, row_y, 114, 1.8, "#4E3222", a=al)
            for bi in range(18):
                bc = ("#B8443A", "#346878", "#D89A36", "#4A6E4E", "#6E5284", "#C86246")[bi % 6]
                bh = 8.4 + (bi % 3) * 1.6
                c.rect(lay, rx + 24 + bi * 6.1, row_y - bh, 4.8, bh, bc, a=al * 0.94)
        for pd_x in (rx + 46, rx + 82, rx + 116):
            c.rect(lay, pd_x - 0.5, 188, 1.0, 9.0, "#2E2424", a=al)
        c.rect(lay, rx + 78, 186, 2.0, 44, "#2A2424", a=al)
        c.rect(lay, rx + 16, 196, 126, 1.8, "#2A2424", a=al)
    for pd_x in (rx + 46, rx + 82, rx + 116):
        c.ellipse("lit_night", pd_x, 198, 2.8, 3.0, "#FFF6D2", a=0.94)
    c.scalloped_awning("mid_architecture", rx + 10, 176, 138, 11, 8, "#B6583E", "#F6ECE0", "#1E1618")

    # Right bay (rx+156..rx+272): Dushanbe-inspired Teahouse (mosaic frieze + crisp lanterns!)
    for ti in range(14):
        c.rect("mid_architecture", rx + 156 + ti * 8.2, 167, 7.2, 8.2, ("#2C7C84", "#D89A3A", "#B84C52", "#4E8E72")[ti % 4])
        c.ellipse("mid_architecture", rx + 159.6 + ti * 8.2, 171.1, 2.0, 2.0, "#F6E8CC", a=0.75)
    c.rect("mid_architecture", rx + 156, 184, 116, 48, "#28282C")
    c.rect("lit_night", rx + 160, 188, 108, 42, "#FFD884", a=0.80)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.88)]:
        for lx_t in (rx + 182, rx + 214, rx + 246):
            c.rect(lay, lx_t - 0.5, 188, 1.0, 10, "#2C2224", a=al)
            c.ellipse(lay, lx_t, 202, 4.6, 6.0, "#A47228", a=al)
        c.rect(lay, rx + 212, 186, 2.0, 44, "#2A2424", a=al)
        c.rect(lay, rx + 158, 196, 112, 1.8, "#2A2424", a=al)
    for lx_t in (rx + 182, rx + 214, rx + 246):
        c.ellipse("lit_night", lx_t, 202, 2.8, 4.0, "#FFF6CE", a=0.95)
    c.scalloped_awning("mid_architecture", rx + 152, 176, 124, 11, 8, "#266870", "#F4ECE0", "#1E1618")


def _draw_festoons_and_trees(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for x0, y0, cx_q, cy_q, x1, y1 in [(282, 122, 480, 148, 678, 124), (282, 138, 480, 166, 678, 140)]:
        c.cable_quad("near_street", x0, y0, cx_q, cy_q, x1, y1, 1.3, "#362E34")
        for i in range(11):
            t = (i + 1) / 12.0
            mt = 1.0 - t
            fx = mt * mt * x0 + 2 * mt * t * cx_q + t * t * x1
            fy = mt * mt * y0 + 2 * mt * t * cy_q + t * t * y1 + 2.8
            c.ellipse("near_street", fx, fy, 2.1, 2.5, "#FFF4C8")
            c.glow_halo(fx, fy, 11, "#FFE48E", "#E88232", 0.36)

    for tx, h, rx_c, seed, deep, mid, hi, rim in [
        (300, 134, 34, 6, "#7C5622", "#C6942E", "#EECC48", "#FEF092"),
        (660, 130, 34, 12, "#704E20", "#BA8C2A", "#E8C242", "#FDE688"),
    ]:
        c.botanical_tree(tx=tx, gy=gy + 2, height=h, crown_rx=rx_c, crown_ry=30, deep_col=deep, mid_col=mid, hi_col=hi, rim_col=rim, bark_dark="#6E665C", bark_lit="#E6E0D4", seed=seed, bounce_glow=True)
        for ey in range(int(gy - 48), int(gy - 12), 9):
            c.ellipse("near_street", tx + (ey % 3 - 1) * 1.4, ey, 2.4, 0.9, "#3A322E", a=0.65)

    # Clear visible hanging blade signs (mountain boot left + open book right!)
    c.rect("near_street", 280, 160, 16, 2.0, "#2C282E")
    c.rect("near_street", 284, 163, 10, 8.2, "#B85C3A", rx=1.4)
    c.rect("near_street", 284, 170.2, 13, 3.6, "#5C3626", rx=1.2)
    c.rect("near_street", 662, 160, 17, 2.0, "#2C282E")
    c.poly("near_street", [(664, 164), (670, 162), (676, 164), (676, 173), (670, 171), (664, 173)], "#EFE6D4")
    c.rect("near_street", 669.4, 162.5, 1.2, 8.8, "#6C4A3A")

    # Vintage hunter-green Pearl Street globe lamps w/ hanging floral baskets!
    for lx, b_side in [(344.0, -1), (616.0, 1)]:
        c.poly("ground_surface", [(lx - 10, gy + 2), (lx + 10, gy + 2), (lx + 26, gy + 15), (lx + 6, gy + 17)], "#241926", a=0.22)
        c.rect("near_street", lx - 2.6, gy - 12, 5.2, 14, "#24322E", rx=1.2)
        c.rect("near_street", lx - 1.9, gy - 84, 3.8, 74, "#2E3E38")
        c.rect("near_street", lx - 6.6, gy - 83, 13.2, 1.8, "#24322E")
        # Hanging floral basket arm + blooms
        bx_h = lx + b_side * 10.0
        c.rect("near_street", min(lx, bx_h), gy - 66, 10.0, 1.6, "#24322E")
        c.poly("near_street", [(bx_h - 4.5, gy - 61), (bx_h + 4.5, gy - 61), (bx_h + 3.0, gy - 55), (bx_h - 3.0, gy - 55)], "#6E4A32")
        for fx_b, col_b in [(-3, "#3C6E48"), (0, "#E8544A"), (3, "#F2C64C")]:
            c.ellipse("near_street", bx_h + fx_b, gy - 62.5, 2.6, 2.2, col_b)
        c.ellipse("near_street", lx, gy - 88, 5.6, 6.4, "#FFF4D2")
        c.ellipse("lit_night", lx, gy - 88, 3.8, 4.4, "#FFFFFF", a=0.88)
        c.glow_halo(lx, gy - 88, 26, "#FFE69E", "#E88232", 0.46)
        c.poly("lit_night", [(lx - 8, gy - 82), (lx + 8, gy - 82), (lx + 38, gy + 26), (lx - 38, gy + 26)], grad=lin_grad(lx, gy - 82, lx, gy + 26, "#FFD880", "#E88232", 0.14, 0.0))


def _draw_pearl_street_mall_ground(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy - 2, 0, gy + 90, "#C49C80", "#96725A"))
    c.rect("ground_surface", 0, gy + 12, PLACE_VB_W, 4.2, "#DFCEB4")
    c.rect("ground_surface", 0, gy + 62, PLACE_VB_W, 4.8, "#D4C2A6")
    cols = ("#B46A52", "#9C5A46", "#C07A5E", "#8E503E", "#AE7056")
    for row in range(6):
        py = gy + 17.6 + row * 7.2
        offset = 11 if row % 2 else 0
        for ci in range(44):
            c.rect("ground_surface", -8 + offset + ci * 22.4, py, 20.6, 5.8, cols[(ci * 3 + row * 5) % 5], a=0.72, rx=0.6)
    for i in range(136):
        fx = (i * 61 + (i % 5) * 19) % 956
        fy = gy + (2 + (i * 11) % 9 if i % 3 == 0 else (68 + (i * 17) % 18 if i % 3 == 1 else 18 + (i * 23) % 42))
        c.rect("ground_surface", fx, fy, 4.0 + (i % 3) * 1.4, 1.5, "#EDE0CA" if i % 2 else "#7A5E4C", a=0.32)

    # Raised brick & sandstone wildflower/tulip planters
    for px in (352.0, 580.0):
        c.ellipse("ground_surface", px + 18, gy + 15, 20, 3.4, "#241926", a=0.28)
        c.rect("ground_surface", px, gy + 1, 36, 13, "#9C543E", rx=1.0)
        c.rect("ground_surface", px - 2, gy - 1.5, 40, 3.2, "#EFE2CA")
        for bi in range(4):
            c.rect("ground_surface", px + 2 + bi * 8.6, gy + 4.0, 7.2, 3.6, "#B86E52", a=0.65)
        for dx, col in [(-1, "#3E6648"), (8, "#567E5C"), (18, "#3C6244"), (26, "#5C8460")]:
            c.ellipse("ground_surface", px + 5 + dx, gy - 4.8, 6.4, 4.6, col)
        for fx_p, col in [(6, "#8876D0"), (13, "#E84C42"), (20, "#F6F0E4"), (26, "#F0B838"), (31, "#8876D0")]:
            c.ellipse("ground_surface", px + fx_p, gy - 8.6, 2.4, 2.6, col)

    # Wooden & dark-iron Pearl Street mall bench
    bx_b, by_b = 446.0, gy + 10.0
    c.ellipse("ground_surface", bx_b + 24, by_b + 12, 26, 3.2, "#241926", a=0.26)
    for dy_s, col_s, ex_s in [(-6, "#9A6842", 0), (-1.4, "#825434", 0), (3.2, "#AD7A50", 1)]:
        c.rect("ground_surface", bx_b - ex_s, by_b + dy_s, 48 + ex_s * 2, 3.5, col_s)
    for leg in (bx_b + 5, bx_b + 41):
        c.rect("ground_surface", leg, by_b - 7, 3.0, 18.0, "#2C2E32")

    # Classic Crimson Boulder BCycle Bike-Share Dock (2 spoked red bikes + kiosk!)
    kx, ky = 516.0, gy + 14.0
    c.rect("ground_surface", kx, ky - 22, 10.0, 24.0, "#383C44", rx=1.6)
    c.rect("ground_surface", kx + 1.6, ky - 19, 6.8, 8.0, "#C83E34", rx=0.8)
    c.rect("lit_night", kx + 2.4, ky - 17.5, 5.2, 4.5, "#FFF2C8", a=0.72)
    for b_off in (20.0, 44.0):
        bx_k = kx + b_off
        for wx_b in (bx_k - 7.5, bx_k + 9.5):
            c.ellipse("ground_surface", wx_b, ky - 4.0, 6.8, 6.8, "#282C32")
            c.ellipse("ground_surface", wx_b, ky - 4.0, 4.8, 4.8, "#BA9478")
            c.beam("ground_surface", wx_b - 4.4, ky - 4.0, wx_b + 4.4, ky - 4.0, 0.7, "#565C64")
            c.beam("ground_surface", wx_b, ky - 8.4, wx_b, ky + 0.4, 0.7, "#565C64")
        for x0, y0, x1, y1 in [(bx_k - 7.5, ky - 4.0, bx_k + 1.0, ky - 11.5), (bx_k + 1.0, ky - 11.5, bx_k + 9.5, ky - 4.0), (bx_k + 9.5, ky - 4.0, bx_k + 8.0, ky - 16.0)]:
            c.beam("ground_surface", x0, y0, x1, y1, 1.7, "#C8382E")
        c.rect("ground_surface", bx_k + 5.0, ky - 17.5, 6.4, 2.0, "#343840")
        c.ellipse("lit_night", bx_k + 11.0, ky - 14.5, 1.4, 1.4, "#FFF4CE", a=0.88)

    # Roastery bistro table & chairs + warm candle + chalkboard easel
    tx_c, ty_c = 192.0, gy + 15.0
    c.ellipse("ground_surface", tx_c + 16, ty_c + 10, 25, 3.8, "#241926", a=0.26)
    c.rect("ground_surface", tx_c + 14.5, ty_c - 6, 3.0, 15.5, "#2E2C34")
    c.ellipse("ground_surface", tx_c + 16, ty_c - 6, 12.5, 3.5, "#F6EEE2")
    c.rect("ground_surface", tx_c + 14.6, ty_c - 10.8, 2.8, 4.0, "#FFF2C8")
    c.glow_halo(tx_c + 16, ty_c - 12, 11, "#FFE48A", "#E88232", 0.40)
    for cx_ch in (tx_c + 1.0, tx_c + 31.0):
        c.rect("ground_surface", cx_ch - 4.0, ty_c - 11.5, 8.0, 2.0, "#423C3E")
        c.rect("ground_surface", cx_ch - 4.0, ty_c - 4, 8.0, 2.2, "#5C463A")
        c.rect("ground_surface", cx_ch - 3.8, ty_c - 11.5, 1.6, 20.5, "#2E2C34")
        c.rect("ground_surface", cx_ch + 2.2, ty_c - 4, 1.6, 13.0, "#2E2C34")
    c.poly("ground_surface", [(240, gy + 18), (244, gy + 1), (253, gy + 1), (257, gy + 18)], "#383236")
    c.rect("ground_surface", 243.5, gy + 3, 10, 10.5, "#23252A")
    for cy_l in (gy + 6, gy + 9.0, gy + 11.8):
        c.rect("ground_surface", 245.0, cy_l, 7.0, 1.0, "#EDE4D0", a=0.72)

    # Boulder Book Store rolling wooden book cart
    bc_x, bc_y = 706.0, gy + 14.0
    c.ellipse("ground_surface", bc_x + 21, bc_y + 7, 22, 3.0, "#241926", a=0.26)
    c.rect("ground_surface", bc_x, bc_y - 11, 42, 14, "#7C5234", rx=1.2)
    c.rect("ground_surface", bc_x - 1, bc_y - 12.5, 44, 2.4, "#9C6C46")
    for bi in range(8):
        c.rect("ground_surface", bc_x + 2.5 + bi * 4.7, bc_y - 18.5 - (bi % 2) * 1.4, 3.8, 6.4 + (bi % 2) * 1.4, ("#B8443A", "#386878", "#D89A36", "#5E5484")[bi % 4])
    for wx_c in (bc_x + 7, bc_x + 35):
        c.ellipse("ground_surface", wx_c, bc_y + 4.5, 3.2, 3.2, "#2A2C32")

    for i in range(62):
        lx, ly = 18 + ((i * 89 + i * i * 7) % 924), gy + 3 + ((i * 23 + i * i * 5) % 78)
        c.ellipse("ground_surface", lx, ly, 2.2 + (i % 2) * 0.8, 1.0, ("#F0C842", "#D4862C", "#F6DA64", "#B86424")[i % 4], a=0.80)

    for sx, r_s, col, a0 in [(142, 112, "#FFD882", 0.26), (814, 112, "#FFD882", 0.26), (480, 66, "#FFE092", 0.18)]:
        c.ellipse("lit_night", sx, gy + 16, r_s, 18, grad=rad_grad(sx, gy + 16, r_s, col, "#E88232", a0, 0.0))


def build_boulder() -> dict[str, Any]:
    c = PlaceSceneCanvas(place_id="us/denver/boulder", name="Boulder", subtitle="The Flatirons · Pearl Street Mall · Colorado", ground_y=PLACE_GROUND_Y)
    _draw_sky_and_flatirons(c)
    _draw_left_gear_and_roastery(c)
    _draw_right_bookstore_and_teahouse(c)
    _draw_festoons_and_trees(c)
    _draw_pearl_street_mall_ground(c)
    return c.to_scene_dict()
