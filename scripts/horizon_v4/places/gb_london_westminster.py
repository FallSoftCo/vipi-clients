"""#122 London · Westminster — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Trafalgar Square & National Gallery (shard-03):
  - Luminous West End dusk sky (slate-indigo zenith -> warm apricot-rose
    horizon glow), cumulus banks, cirrus streaks, crescent moon & 30 stars
  - Classical backdrop: Neoclassical Portland-stone National Gallery with
    symmetrical central octagonal dome, Corinthian pedimented portico & twin
    flanking corner cupolas across Trafalgar Square
  - Hero monument: Soaring fluted granite Nelson's Column rising to y=20 with
    Admiral Nelson silhouette, gilded capital, bronze relief pedestal &
    flanking crouching Landseer bronze lions
  - Twin iconic Trafalgar Square stone fountain basins with arcing water
    plumes illuminated luminous turquoise-blue at Blue Hour!
  - Flanking Whitehall cream-stone Georgian mansions, red postbox & scarlet
    double-decker bus passing along the north terrace edge
  - Foreground: Hand-laid Portland granite Trafalgar Square flags, ornate
    corner plinth lanterns & soft turquoise fountain puddle reflections
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_gallery(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1D2C4A", "#F2B284", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        56,
        PLACE_VB_W,
        140,
        grad=lin_grad(0, 56, 0, 196, "#AE6E7E", "#FFE4B0", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        122,
        248,
        104,
        grad=rad_grad(480, 122, 248, "#FFF4D2", "#DC8464", 0.44, 0.0),
    )
    c.cirrus_streak(188, 20, 178, 2.8, "#FFE6CC", 0.25)
    c.cirrus_streak(736, 22, 184, 3.0, "#ECC4D4", 0.26)
    c.cumulus_bank(312, 42, 146, 13, "#5E628A", "#C48C94", "#FADAB4", a=0.38, seed=25)
    c.cumulus_bank(674, 38, 160, 14, "#525880", "#B8828E", "#F6D0AC", a=0.38, seed=48)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 16, "#FFF2C8", "#E6B478", 0.26)
    for i in range(30):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # St. Martin-in-the-Fields iconic white Portland spire peeking behind right corner of National Gallery!
    smx = 696.0
    c.rect("far_horizon", smx - 10, 92, 20, 40, "#EFE8D8", a=0.92)
    c.poly("far_horizon", [(smx - 7, 92), (smx, 42), (smx + 7, 92)], "#FAF6EE", a=0.94)
    c.rect("far_horizon", smx - 0.8, 34, 1.6, 10, "#C8A854")
    c.ellipse("far_horizon", smx, 104, 4.2, 4.2, "#383A40")
    c.ellipse("lit_night", smx, 104, 3.2, 3.2, "#FFE8A8", a=0.88)

    # Neoclassical Portland-stone NATIONAL GALLERY stretching across the square!
    gx0, gw, gtop = 222.0, 516.0, 128.0
    c.rect("mid_landmark", gx0, gtop, gw, 76, grad=lin_grad(gx0, gtop, gx0, 204, "#F2E9D6", "#C6BA9E"))
    c.rect("mid_landmark", gx0 - 2, gtop - 3, gw + 4, 4.0, "#FCF8EE")
    # Rooftop parapet balustrade balusters along both gallery wings
    for bi_g in range(224, 738, 8):
        if 414 <= bi_g <= 544:
            continue
        c.rect("mid_landmark", bi_g, gtop - 8.5, 2.8, 5.5, "#ECE2CE")
    c.rect("mid_landmark", gx0 - 1, gtop - 10.0, 194, 1.8, "#FAF5EA")
    c.rect("mid_landmark", 544, gtop - 10.0, 194, 1.8, "#FAF5EA")
    # Ashlar masonry horizontal courses & subtle flecks
    for sy_g in range(int(gtop + 10), 200, 9):
        c.rect("mid_landmark", gx0 + 2, sy_g, gw - 4, 1.0, "#B8AB94", a=0.30)
    for fi_g in range(72):
        c.rect("mid_landmark", gx0 + 8 + ((fi_g * 37) % 496), gtop + 8 + ((fi_g * 13) % 58), 4.6, 1.4, "#FFFDF6" if fi_g % 2 else "#968A76", a=0.30)
    # Central pale-copper neoclassical octagonal dome & flanking corner pepper-pot cupolas
    for dx_g, dw_g, dh_g in [(312, 24, 24), (480, 44, 34), (648, 24, 24)]:
        c.rect("mid_landmark", dx_g - dw_g * 0.5, gtop - 14, dw_g, 14, "#ECE2CC")
        c.path("mid_landmark", f"M{dx_g - dw_g * 0.52},{gtop - 14}Q{dx_g},{gtop - 14 - dh_g},{dx_g + dw_g * 0.52},{gtop - 14}Z", grad=lin_grad(dx_g - dw_g * 0.5, gtop - 14 - dh_g, dx_g + dw_g * 0.5, gtop - 14, "#92B4AE", "#4A6866"))
        c.ellipse("mid_landmark", dx_g, gtop - 14 - dh_g * 0.55 - 8, 2.2, 2.2, "#E8C468")
    # Central classical Corinthian pediment & columns framing gallery entrance
    c.poly("mid_landmark", [(418, gtop), (480, gtop - 22), (542, gtop)], "#FAF4E6")
    c.poly("mid_landmark", [(428, gtop - 2), (480, gtop - 18), (532, gtop - 2)], "#DDD2BA")
    for ci in range(8):
        cx_c = 424 + ci * 15.6
        c.rect("mid_landmark", cx_c, gtop + 2, 4.4, 62, "#FCF8F0")
        c.rect("mid_landmark", cx_c - 1.0, gtop, 6.4, 2.8, "#E8DEC8")
    # Classical gallery wing windows & pilasters
    for wx_g in range(238, 720, 26):
        if 414 <= wx_g <= 544:
            continue
        c.rect("mid_landmark", wx_g, gtop + 14, 14, 24, "#2A3642")
        c.rect("mid_landmark", wx_g - 1.5, gtop + 11, 17, 2.5, "#FAF4E6")
        if (wx_g // 26) % 2 == 0:
            c.rect("lit_night", wx_g + 1.2, gtop + 15.2, 11.6, 21.6, "#FFE29C", a=0.72)


def _draw_nelsons_column_and_fountains(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    cx = 480.0
    # North Terrace balustrade wall spanning behind fountains with recessed stone balusters & arches
    c.rect("mid_water", 220, gy - 28, 520, 28, grad=lin_grad(220, gy - 28, 220, gy, "#CFC6B6", "#9A9082"))
    c.rect("mid_water", 218, gy - 31, 524, 3.8, "#EFE8DC")
    for bl_x in range(226, 734, 12):
        c.rect("mid_water", bl_x, gy - 26, 5.2, 18, "#B4AA98", a=0.65)
        c.rect("mid_water", bl_x + 1.0, gy - 25, 3.2, 16, "#E6DEC8", a=0.45)
    for bi_w in range(52):
        c.rect("mid_water", 226 + ((bi_w * 31) % 506), gy - 22 + ((bi_w * 7) % 16), 5.2, 1.5, "#FFFDF4" if bi_w % 2 else "#7A7266", a=0.28)

    # Twin iconic TRAFALGAR SQUARE FOUNTAINS glowing turquoise-blue at Blue Hour!
    for fx_f in (356.0, 604.0):
        c.rect("near_street", fx_f - 48, gy - 12, 96, 12, "#8E8A84")
        c.rect("near_street", fx_f - 50, gy - 14, 100, 3.0, "#DED8CE")
        # Illuminated turquoise basin water strip
        c.rect("near_street", fx_f - 44, gy - 13.5, 88, 3.0, "#4EBCC2")
        c.rect("lit_night", fx_f - 44, gy - 14.0, 88, 4.2, "#6EF0F0", a=0.82)
        c.glow_halo(fx_f, gy - 14, 22, "#76F4F0", "#2A8CA0", 0.30)
        # Central bronze tier basin & arcing translucent water plumes
        c.rect("near_street", fx_f - 3.6, gy - 28, 7.2, 16, "#4A4844")
        c.ellipse("near_street", fx_f, gy - 26, 14, 3.2, "#5C5852")
        for dir_p in (-1, 1):
            c.path("near_street", f"M{fx_f},{gy - 28}Q{fx_f + dir_p * 18},{gy - 46},{fx_f + dir_p * 30},{gy - 13}", "#C8EEF2", a=0.62)
            c.path("lit_night", f"M{fx_f},{gy - 28}Q{fx_f + dir_p * 18},{gy - 46},{fx_f + dir_p * 30},{gy - 13}", "#92F8F6", a=0.58)
        c.path("near_street", f"M{fx_f - 2.2},{gy - 28}Q{fx_f},{gy - 48},{fx_f + 2.2},{gy - 28}Z", "#E8F8FA", a=0.72)
        # Sparkling fountain mist droplets arcing across basin
        for di_f in range(12):
            ang = -0.9 + di_f * 0.165
            dx_d = fx_f + 28.0 * math.sin(ang)
            dy_d = gy - 34.0 - 12.0 * math.cos(ang * 1.4) + (di_f % 3) * 4.2
            c.ellipse("near_street", dx_d, dy_d, 1.5, 1.5, "#E8FAFC", a=0.78)
            c.ellipse("lit_night", dx_d, dy_d, 1.6, 1.6, "#A2FFF8", a=0.68)

    # HERO LANDMARK: NELSON'S COLUMN soaring high at cx=480 (y=16..gy!)
    # Stepped granite plinth pedestal with bronze Trafalgar relief panel
    c.rect("near_street", cx - 34, gy - 12, 68, 12, "#78726C")
    c.rect("near_street", cx - 26, gy - 24, 52, 12, "#8A847E")
    c.rect("near_street", cx - 18, gy - 54, 36, 30, "#A09A92")
    c.rect("near_street", cx - 13, gy - 46, 26, 16, "#4E4238")
    c.rect("near_street", cx - 20, gy - 57, 40, 4.0, "#C4BEB4")
    # Flanking bronze crouching LANDSEER LIONS guarding the base!
    for dir_l in (-1, 1):
        lx_b = cx + dir_l * 46
        c.rect("near_street", lx_b - 13, gy - 6, 26, 6, "#868078")
        c.poly("near_street", [(lx_b - 11, gy - 6), (lx_b - 9, gy - 15), (lx_b + 6, gy - 15), (lx_b + 10, gy - 20), (lx_b + 14, gy - 16), (lx_b + 12, gy - 6)], "#3A322C")
    # Tall fluted granite Corinthian column rising to capital
    c.poly("near_street", [(cx - 10.5, gy - 57), (cx - 8.2, 42), (cx + 8.2, 42), (cx + 10.5, gy - 57)], grad=lin_grad(cx - 10, 42, cx + 10, gy - 57, "#C8C2B8", "#7A746C"))
    for fl in (-5.0, -1.6, 1.8, 5.2):
        c.rect("near_street", cx + fl, 46, 1.1, gy - 105, "#6E6860", a=0.38)
    # Ornate bronze Corinthian capital & Admiral Nelson statue silhouette
    c.poly("near_street", [(cx - 9, 44), (cx - 13, 35), (cx + 13, 35), (cx + 9, 44)], "#4A423A")
    c.rect("near_street", cx - 14, 33, 28, 2.8, "#C6BEB2")
    # Admiral Nelson silhouette perched aloft
    c.rect("near_street", cx - 3.6, 21, 7.2, 12.5, "#383432", rx=1.2)
    c.ellipse("near_street", cx, 18.2, 2.8, 2.8, "#383432")
    c.poly("near_street", [(cx - 4.4, 17.5), (cx, 13.8), (cx + 4.4, 17.5)], "#2E2A28")

    # Iconic scarlet red double-decker bus glimpsed passing north terrace edge (left)
    bx_b, by_b = 248.0, gy - 51.0
    c.rect("near_street", bx_b, by_b, 50, 19.0, "#C8282E", rx=2.8)
    c.rect("near_street", bx_b + 1, by_b + 8.8, 48, 1.6, "#F2EAE0")
    for wi_b in range(5):
        c.rect("near_street", bx_b + 4 + wi_b * 8.6, by_b + 2.4, 6.2, 5.0, "#263442", rx=0.8)
        c.rect("lit_night", bx_b + 4.6 + wi_b * 8.6, by_b + 3.0, 5.0, 3.8, "#FFE29C", a=0.88)
        if wi_b < 4:
            c.rect("near_street", bx_b + 4 + wi_b * 8.6, by_b + 11.4, 6.2, 4.6, "#263442", rx=0.8)
            c.rect("lit_night", bx_b + 4.6 + wi_b * 8.6, by_b + 12.0, 5.0, 3.4, "#FFE29C", a=0.86)
    for wh_x in (bx_b + 10, bx_b + 39):
        c.ellipse("near_street", wh_x, by_b + 19.0, 3.8, 3.8, "#1E2024")


def _draw_whitehall_flanks_and_square(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for side, bx, bw, btop, awc in [
        ("L", 6.0, 212.0, 74.0, "#7C242C"),
        ("R", 742.0, 212.0, 76.0, "#1F3654"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F2E9D6", "#CDC0AA"))
        for fi in range(58):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 198), btop + 10 + ((fi * 17) % 124), 4.0, 1.3, "#FFF9EE" if fi % 2 else "#9C907E", a=0.26)
        c.poly("mid_architecture", [(bx - 2, btop), (bx + 12, btop - 22), (bx + bw - 12, btop - 22), (bx + bw + 2, btop)], grad=lin_grad(bx, btop - 22, bx, btop, "#505E6E", "#303A46"))
        for ch_x in (bx + 24, bx + bw - 38):
            c.rect("mid_architecture", ch_x, btop - 34, 14, 13, "#CEC2AC")
            c.rect("mid_architecture", ch_x + 2, btop - 39, 3.4, 5.5, "#B6644A")
            c.rect("mid_architecture", ch_x + 8.6, btop - 39, 3.4, 5.5, "#B6644A")
        c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#FAF4E8", "#FFFDF6", "#9E9282")
        for wy in (btop + 16, btop + 56):
            for wx in (bx + 20, bx + 86, bx + 150):
                c.rect("mid_architecture", wx - 2, wy - 2, 40, 32, "#FAF6EC")
                c.rect("mid_architecture", wx, wy, 36, 28, "#223240")
                c.rect("lit_night", wx + 1.4, wy + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 17.2, wy, 1.5, 28, "#362822")
                    c.rect(ln, wx, wy + 13, 36, 1.3, "#362822")
        c.rect("mid_architecture", bx + 8, gy - 58, bw - 16, 58, awc)
        c.rect("mid_architecture", bx + 14, gy - 50, bw - 28, 36, "#544032")
        c.rect("lit_night", bx + 14, gy - 50, bw - 28, 36, "#FFD888", a=0.78)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, "#1C181C")
            for bi in range(8):
                c.rect(ln, bx + 22 + bi * 13, gy - 32 + (bi % 2) * 2, 7.6, 16 - (bi % 2) * 2, ["#C8483E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
            c.rect(ln, bx + 142, gy - 46, 30, 32, awc)
            c.rect(ln, bx + 148, gy - 42, 18, 16, "#FFE6A4", a=0.88)
        for lp_x in (bx + 40, bx + 86, bx + 124):
            c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 4, gy - 72, bw - 8, 14, 10, awc, "#FAF4EA", "#18141A")

    # Ornate Victorian Westminster street lamps
    for lx in (238, 722):
        c.rect("near_street", lx - 1.6, 152, 3.2, gy - 152, "#1E262A")
        c.poly("near_street", [(lx - 4.4, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.4, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#1E262A")
        c.ellipse("lit_night", lx, 148, 4.2, 4.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 154), (lx + 7, 154), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)

    # Hand-laid Portland granite Trafalgar Square paving flags
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B0AAA0", "#726C64"))
    stone_cols = ["#C0BAB0", "#9C968E", "#CEC8BE", "#88827A"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 30 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F6F0E4", a=0.24)
            x_cur += w
            idx += 1
    for px_w, pw_w, py_w in [(356, 56, gy + 28), (604, 56, gy + 28)]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.4, "#74F0EE", a=0.20)
    for i in range(560):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6F0E6" if i % 2 else "#3E3A36", a=0.20)


def build_westminster() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/london/westminster",
        "Westminster",
        "Trafalgar Square · Nelson's Column · National Gallery · Fountains",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_gallery(c)
    _draw_nelsons_column_and_fountains(c)
    _draw_whitehall_flanks_and_square(c)
    return c.to_scene_dict()
