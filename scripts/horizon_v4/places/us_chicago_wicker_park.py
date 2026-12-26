"""#030 Wicker Park, Chicago, Illinois, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Six Corners Indie Neighborhood editorial craft:
  - Golden Midwest autumn sunset glow with distant Loop skyline (Willis & Hancock)
    peeking subtly down Milwaukee Avenue beyond the rooftops
  - Left hero: classic Chicago Victorian Greystone 3-flat in carved Indiana limestone
    with projecting polygonal bay turret, carved cornice dentils, stoop & glowing parlor glass
  - Center hero: iconic triangular terracotta FLAT IRON ARTS BUILDING at Six Corners
    (dramatic 2-plane acute prow meeting sunlit west & cool-shaded east wings, patinated
    copper parapet, glowing gallery windows & artist studio pendants!)
  - Flanking indie storefronts: vintage Vinyl Record Shop (hanging LP disc bracket sign,
    striped terracotta awning, backlit browsing window) & warm Espresso Café (sage awning,
    Edison festoon string lights, sidewalk bistro table & chalkboard easel!)
  - Fiery crimson & gold autumn Sugar Maples, vintage teal bike on steel loop rack,
    fallen maple leaves & unmistakable green painted Milwaukee Ave bike lane with chevrons!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_distant_loop(c: PlaceSceneCanvas) -> None:
    # Full-height golden-violet Midwest autumn twilight sky w/ double sunset shafts
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#565C8A", "#E29576", 1.0, 1.0))
    c.rect("sky_haze", 0, 50, PLACE_VB_W, 148, grad=lin_grad(0, 50, 0, 198, "#E89A78", "#FFE3B6", 0.0, 0.88))
    for sx0, sw, a_s in ((566, 68, 0.16), (642, 46, 0.10)):
        c.poly("sky_haze", [(sx0, 0), (sx0 + sw, 0), (sx0 + sw + 95, 198), (sx0 + 75, 198)], grad=lin_grad(sx0, 0, sx0 + 85, 198, "#FFEAB8", "#FFE2A6", a_s, 0.0))
    c.cirrus_streak(196, 26, 200, 3.8, "#FFE4CA", 0.30)
    c.cirrus_streak(742, 22, 188, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(270, 54, 186, 22, "#9280A2", "#CF929A", "#FDE0B6", a=0.40, seed=2)
    c.cumulus_bank(706, 48, 178, 20, "#8E7CA2", "#CC8E98", "#FCD8B2", a=0.38, seed=7)
    # Quadratic-Bezier crescent moon (zero cutout disc!) & 14 evening stars
    mx, my = 248.0, 28.0
    c.path("sky_haze", f"M{_r(mx - 2)},{_r(my - 8.5)}Q{_r(mx + 9.5)},{_r(my - 2)},{_r(mx - 1.5)},{_r(my + 8.5)}Q{_r(mx + 3.6)},{_r(my + 0.4)},{_r(mx - 2)},{_r(my - 8.5)}Z", fill="#FFF4D8", a=0.88)
    for si in range(14):
        c.ellipse("lit_night", 28 + ((si * 89 + si * si * 11) % 904), 8 + ((si * 27) % 40), 0.8 + (si % 2) * 0.5, 0.8 + (si % 2) * 0.5, "#FFF6DC", a=0.50 + (si % 3) * 0.14)

    # ===== Six Corners Icon: NORTHWEST TOWER ("The Coyote Building" / Robey Hotel) =====
    base_y = 228.0
    nwx, nwy, nww = 602.0, 74.0, 42.0
    c.rect("far_horizon", nwx, nwy, nww, base_y - nwy, grad=lin_grad(nwx, nwy, nwx + nww, nwy, "#E6DEC8", "#AEA494"))
    c.rect("far_horizon", nwx + 6, nwy - 18, nww - 12, 18, "#D8CEB8")
    c.rect("far_horizon", nwx + 12, nwy - 30, nww - 24, 12, "#EFE6D4")
    c.poly("far_horizon", [(nwx + 14, nwy - 30), (nwx + nww * 0.5, nwy - 42), (nwx + nww - 14, nwy - 30)], "#4C7E76")  # verdigris crown
    c.rect("far_horizon", nwx + nww * 0.5 - 0.8, nwy - 50, 1.6, 9, "#DFB858")
    c.glow_halo(nwx + nww * 0.5, nwy - 24, 22, "#FFE694", "#E89A34", 0.34)
    for rx_n in (nwx + 8, nwx + 16, nwx + 24, nwx + 32):
        c.rect("far_horizon", rx_n, nwy + 4, 1.2, base_y - nwy - 36, "#968C7C", a=0.45)
    # Richer Coyote Building limestone setbacks, vertical fluting & rooftop lights
    for wy in range(int(nwy + 8), int(base_y - 46), 10):
        for ci in range(3):
            if (wy + ci * 7) % 3 == 0:
                continue
            c.rect("lit_night", nwx + 6 + ci * 11, wy, 6.5, 3.0, "#FFE096" if (ci + wy) % 2 == 0 else "#B2E4F0", a=0.72)
    c.rect("far_horizon", nwx - 1.5, nwy, nww + 3, 2.8, "#F2EAE0")
    c.rect("far_horizon", nwx + 4.5, nwy - 18, nww - 9, 2.4, "#F2EAE0")

    # Subtle distant Loop skyline (Willis Tower twin ruby antennas) peeking right of Coyote Building
    for tx, tw, th in [(648, 18, 96), (668, 24, 134), (694, 16, 86)]:
        c.rect("far_horizon", tx, base_y - th, tw, th, "#5E6884", a=0.68)
        for wy in range(int(base_y - th + 10), int(base_y - 44), 12):
            c.rect("lit_night", tx + 4, wy, tw - 8, 2.2, "#FFE096", a=0.52)
    for ax in (676.0, 682.0):
        c.rect("far_horizon", ax, base_y - 152, 1.6, 18, "#DCD8DE", a=0.78)
        c.ellipse("lit_night", ax + 0.8, base_y - 153, 1.6, 1.6, "#FF5244", a=0.84)

    # Elevated Damen CTA Blue Line viaduct & passing 2-car silver-blue train crossing vista gap!
    vy = 186.0
    c.rect("mid_landmark", 584, vy, 126, 7.5, "#363D48")
    for tx_v in range(586, 704, 18):
        c.beam("mid_landmark", tx_v, vy + 1, tx_v + 18, vy + 6.5, 1.1, "#5A6472")
    for cx_t in (592.0, 650.0):
        c.rect("mid_landmark", cx_t, vy - 14, 54, 14, grad=lin_grad(cx_t, vy - 14, cx_t, vy, "#ECEFF2", "#9AA2AC"), rx=1.8)
        c.rect("mid_landmark", cx_t, vy - 6.5, 54, 1.6, "#00A1DE")
        for wi in range(4):
            c.rect("mid_landmark", cx_t + 4 + wi * 12, vy - 11.5, 8.5, 4.0, "#2C3440")
            c.rect("lit_night", cx_t + 4.5 + wi * 12, vy - 11.0, 7.5, 3.0, "#FFE08C", a=0.92)
    c.ellipse("lit_night", 704.5, vy - 4.0, 1.8, 1.8, "#FFF4C8")
    c.glow_halo(706, vy - 4.0, 10, "#FFE89A", "#FFC662", 0.45)


def _draw_greystone_three_flat(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    x0, w, top = 26.0, 204.0, 54.0
    # Main Indiana limestone facade
    c.rect(
        "mid_architecture",
        x0,
        top,
        w,
        gy - top,
        grad=lin_grad(x0, top, x0 + w, top, "#CEC4B2", "#AEA494"),
    )
    # Rusticated ashlar horizontal stone bands across ground floor
    for ry in range(180, int(gy), 9):
        c.rect("mid_architecture", x0, ry, w, 1.2, "#8A8072", a=0.45)
    # Subtle offset limestone tonal blocks (enriched!)
    for i in range(44):
        bx = x0 + 8 + ((i * 47 + i * i * 5) % 182)
        by = top + 18 + ((i * 29 + i * i * 3) % 108)
        c.rect("mid_architecture", bx, by, 14 + (i % 3) * 4, 4.8, "#DDD4C2" if i % 2 == 0 else "#9C9282", a=0.28)
    # Ornate carved stone cornice & frieze with rhythmic dentils
    c.cornice_dentils("mid_architecture", x0 - 3, top, w + 6, 14, "#B8AE9E", "#ECE4D4", "#443B36")

    # Signature projecting polygonal Greystone Bay Turret on left-center!
    bx0, bw = x0 + 20.0, 74.0
    c.rect("mid_architecture", bx0 + 4, top + 16, bw + 4, 152, "#383230", a=0.24)  # cast side shadow
    c.rect("mid_architecture", bx0, top + 14, bw, 150, "#D8CEBC")
    c.rect("mid_architecture", bx0, top + 14, 18, 150, "#E4DCCB")
    c.rect("mid_architecture", bx0 + bw - 18, top + 14, 18, 150, "#A89E8E")
    # Classic Chicago brick chimney peeking behind Greystone slate mansard
    c.rect("mid_landmark", x0 + 148, top - 28, 16, 28, "#8E3E30")
    c.rect("mid_landmark", x0 + 146, top - 30, 20, 3.4, "#E6DEC8")
    for pc in (x0 + 150, x0 + 158):
        c.rect("mid_landmark", pc, top - 35.5, 4.0, 6.0, "#C46A4A")
    # Sloped dark slate mansard turret cap w/ shingle flecks!
    c.poly(
        "mid_architecture",
        [(bx0 - 4, top + 14), (bx0 + bw + 4, top + 14), (bx0 + bw - 8, top - 16), (bx0 + 8, top - 16)],
        grad=lin_grad(bx0, top - 16, bx0 + bw, top + 14, "#4C5866", "#2C343E"),
    )
    for sf in range(18):
        c.rect("mid_architecture", bx0 + 8 + ((sf * 23) % 52), top - 13 + ((sf * 13) % 23), 6.5, 2.0, "#667484" if sf % 2 == 0 else "#252C34", a=0.42)
    c.rect("mid_architecture", bx0 + 8, top - 18, bw - 16, 3.0, "#7C968C")
    # Turret windows across 3 flats (center plate + angled side vents + drapes!)
    for row in range(3):
        wy = top + 28.0 + row * 46.0
        for wx_o, ww in [(bx0 + 6, 10), (bx0 + 21, 32), (bx0 + 58, 10)]:
            c.rect("mid_architecture", wx_o - 1.2, wy - 2.6, ww + 2.4, 2.4, "#EAE2D0")
            c.rect("mid_architecture", wx_o - 1.2, wy + 28, ww + 2.4, 2.0, "#9E9484")
            c.rect("mid_architecture", wx_o, wy, ww, 28, "#2C3640")
            if (row + int(wx_o)) % 3 != 0:
                c.rect("lit_night", wx_o + 1, wy + 1, ww - 2, 26, "#FFD47E", a=0.76)
                if ww > 20:
                    c.rect("lit_night", wx_o + 1.2, wy + 1.2, 4.0, 25.0, "#C4844C", a=0.42)
                    c.rect("lit_night", wx_o + ww - 5.2, wy + 1.2, 4.0, 25.0, "#C4844C", a=0.42)
            # Crisp dark transom bar preserved in lit_night
            c.rect("mid_architecture", wx_o, wy + 11, ww, 1.8, "#282E34")
            c.rect("lit_night", wx_o, wy + 11, ww, 1.8, "#282E34", a=0.88)

    # Right wing windows & classic carved Greystone arched stoop entrance!
    for row in range(2):
        wy = top + 28.0 + row * 46.0
        for wx_r in (x0 + 118, x0 + 158):
            c.rect("mid_architecture", wx_r, wy, 28, 28, "#2C3640")
            c.rect("mid_architecture", wx_r - 2, wy - 3, 32, 3.8, "#E6DEC8")
            c.rect("lit_night", wx_r + 1, wy + 1, 26, 26, "#FFCE76" if row == 1 else "#A4D4E2", a=0.70)
            c.rect("mid_architecture", wx_r, wy + 11, 28, 1.8, "#282E34")
            c.rect("lit_night", wx_r, wy + 11, 28, 1.8, "#282E34", a=0.88)
    # Soft alley ground base behind Milwaukee Ave vista gap so skyline never floats
    c.rect("far_horizon", 584, 198, 128, 34, "#4A4858", a=0.72)
    # Recessed wooden oak entry door & fanlight (stoop steps rendered on ground_surface above sidewalk!)
    dx = x0 + 132.0
    c.arch_win("mid_architecture", dx, 166, 36, 52, "#3B2822")
    c.arch_win("lit_night", dx + 4, 170, 28, 18, "#FFD882", a=0.82)
    c.rect("mid_architecture", dx + 5, 190, 26, 28, "#5A382C")
    for st in range(4):
        c.rect("ground_surface", dx - 6 - st * 2, 214 + st * 4.5, 48 + st * 4, 4.6, "#C4B9A6" if st % 2 == 0 else "#AEA28E")
    # Dark wrought-iron stoop handrails
    c.beam("ground_surface", dx - 4, 200, dx - 14, 224, 1.8, "#26282C")
    c.beam("ground_surface", dx + 40, 200, dx + 50, 224, 1.8, "#26282C")


def _draw_flat_iron_arts_building(c: PlaceSceneCanvas) -> None:
    """Iconic triangular wedge terracotta FLAT IRON ARTS BUILDING at Six Corners!"""
    gy = c.ground_y
    px = 456.0  # crisp dramatic rounded acute corner prow!
    top_y = 48.0
    left_x, right_x = 278.0, 586.0

    # Left (sunlit west terracotta wing) & Right (cool-shaded east brick wing)
    c.poly(
        "mid_architecture",
        [(left_x, top_y + 10), (px, top_y), (px, gy), (left_x, gy)],
        grad=lin_grad(left_x, top_y, px, top_y, "#C6684C", "#DE7E5E"),
    )
    c.poly(
        "mid_architecture",
        [(px, top_y), (right_x, top_y + 16), (right_x, gy), (px, gy)],
        grad=lin_grad(px, top_y, right_x, top_y, "#9C4636", "#783228"),
    )
    # Highlighted narrow rounded prow pier catching golden sunset light
    c.rect("mid_architecture", px - 7, top_y - 2, 14, gy - top_y + 2, grad=lin_grad(px - 7, top_y, px + 7, top_y, "#E68E68", "#A44E3C"))

    # Weathered terracotta tonal masonry patches on both wings (enriched!)
    for i in range(36):
        bx = left_x + 12 + ((i * 41 + i * i * 5) % 150)
        by = top_y + 28 + ((i * 23 + i * i * 3) % 104)
        c.rect("mid_architecture", bx, by, 11 + (i % 3) * 3, 4.2, "#E08A6C" if i % 2 == 0 else "#A84E3A", a=0.30)
    for i in range(28):
        bx = px + 12 + ((i * 37 + i * i * 7) % 106)
        by = top_y + 34 + ((i * 27 + i * i * 3) % 100)
        c.rect("mid_architecture", bx, by, 10 + (i % 3) * 3, 4.2, "#B05844" if i % 2 == 0 else "#622820", a=0.28)

    # Ornate patinated verdigris-copper projecting cornice & stepped parapet wrapping prow
    c.poly("mid_architecture", [(left_x - 4, top_y + 12), (px, top_y + 2), (px, top_y + 15), (left_x - 2, top_y + 24)], "#446D66")
    c.poly("mid_architecture", [(px, top_y + 2), (right_x + 4, top_y + 18), (right_x + 2, top_y + 30), (px, top_y + 15)], "#2E4D48")
    c.poly("mid_architecture", [(px - 10, top_y + 2), (px + 10, top_y + 2), (px + 10, top_y - 12), (px - 10, top_y - 12)], "#3C625B")
    c.rect("mid_architecture", px - 13, top_y - 14, 26, 3.2, "#80ABA0")

    # Classic angled artist-studio windows along sunlit west wing (with sills & lintels!)
    for row in range(3):
        for ci in range(4):
            u = 0.14 + ci * 0.21
            wx_f = left_x + u * (px - left_x)
            top_edge = (top_y + 24) * (1 - u) + (top_y + 15) * u
            wy_f = top_edge + 12 + row * 38.0
            c.rect("mid_architecture", wx_f - 1.5, wy_f - 2.6, 27, 2.4, "#E6BCA0")
            c.rect("mid_architecture", wx_f - 1.5, wy_f + 24, 27, 2.2, "#8C4232")
            c.rect("mid_architecture", wx_f, wy_f, 24, 24, "#2A343E")
            if (row + ci) % 3 != 1:
                c.rect("lit_night", wx_f + 1.2, wy_f + 1.2, 21.6, 21.6, "#FFCE78" if (ci + row) % 2 == 0 else "#A0D2E0", a=0.78)
            c.rect("mid_architecture", wx_f + 11.2, wy_f, 1.6, 24, "#283038")
            c.rect("lit_night", wx_f + 11.2, wy_f, 1.6, 24, "#283038", a=0.88)

    # Shaded east wing studio windows (with sills & lintels!)
    for row in range(3):
        for ci in range(3):
            u = 0.16 + ci * 0.28
            wx_e = px + u * (right_x - px)
            top_edge = (top_y + 15) * (1 - u) + (top_y + 30) * u
            wy_e = top_edge + 12 + row * 37.0
            c.rect("mid_architecture", wx_e - 1.4, wy_e - 2.4, 22.8, 2.2, "#C4826E")
            c.rect("mid_architecture", wx_e - 1.4, wy_e + 22, 22.8, 2.0, "#64261E")
            c.rect("mid_architecture", wx_e, wy_e, 20, 22, "#242C36")
            if (row + ci) % 2 == 0:
                c.rect("lit_night", wx_e + 1.2, wy_e + 1.2, 17.6, 19.6, "#FFCA74", a=0.74)
            c.rect("mid_architecture", wx_e + 9.2, wy_e, 1.5, 22, "#242C36")
            c.rect("lit_night", wx_e + 9.2, wy_e, 1.5, 22, "#242C36", a=0.88)

    # Rounded corner gallery doorway right at the acute prow!
    c.arch_win("mid_architecture", px - 14, 184, 28, 48, "#2A2424")
    c.arch_win("lit_night", px - 11, 187, 22, 43, "#FFE090", a=0.88)
    c.glow_halo(px, 206, 30, "#FFD882", "#E68232", 0.36)

    # Ground-floor West Wing: Indie VINYL RECORD SHOP w/ crates, sleeves, peeking discs & pendants!
    c.rect("mid_architecture", left_x + 12, 184, 146, 48, "#2A2C32")
    c.rect("lit_night", left_x + 16, 188, 138, 42, "#FFD27C", a=0.80)
    # Record display shelf + wooden crate + colorful LP sleeves w/ peeking black vinyl discs!
    for lay, al in (("mid_architecture", 0.90), ("lit_night", 0.88)):
        c.rect(lay, left_x + 20, 218, 130, 10, "#5C3D28", a=al)  # wooden record bins!
        for si, scol in enumerate(("#D4523A", "#3E7A72", "#E0A438", "#62548A", "#C64C64", "#2E6A74")):
            sx_r = left_x + 24 + si * 20
            c.rect(lay, sx_r, 202, 15, 16, scol, a=al)
            if si % 2 == 0:
                c.ellipse(lay, sx_r + 14, 210, 5.2, 5.2, "#1C1C22", a=al)  # peeking vinyl LP!
                c.ellipse(lay, sx_r + 14, 210, 1.8, 1.8, "#E8823A", a=al)
    for px_v in (left_x + 48, left_x + 92, left_x + 132):
        c.rect("lit_night", px_v - 0.5, 188, 1.0, 9.0, "#3A2C22")
        c.ellipse("lit_night", px_v, 197.5, 2.8, 1.9, "#FFF4C4")
    c.scalloped_awning("mid_architecture", left_x + 8, 176, 154, 11, 12, "#A83E30", "#F6ECE0", "#1E1818")
    # Hanging circular black VINYL LP disc bracket sign cleanly ABOVE awning on west pier!
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.94)]:
        c.rect(lay, px - 36, 146, 24, 2.2, "#2A2628", a=al)
        c.ellipse(lay, px - 30, 158, 10.5, 10.5, "#1E1E24", a=al)
        c.ellipse(lay, px - 30, 158, 8.2, 8.2, "#363642", a=al)
        c.ellipse(lay, px - 30, 158, 3.8, 3.8, "#E06A42", a=al)
        c.ellipse(lay, px - 30, 158, 1.2, 1.2, "#F6ECE0", a=al)

    # East Wing glowing art gallery showcase window (redraw canvas art inside lit_night!)
    c.rect("mid_architecture", px + 22, 186, 94, 46, "#2A2C32")
    c.rect("lit_night", px + 26, 190, 86, 40, "#FFE096", a=0.76)
    for fi, fcol in enumerate(["#C85E42", "#4C7E76", "#D8A244"]):
        c.rect("mid_architecture", px + 34 + fi * 26, 198, 18, 22, "#F6EEE2")
        c.rect("mid_architecture", px + 36 + fi * 26, 200, 14, 18, fcol)
        c.rect("lit_night", px + 34 + fi * 26, 198, 18, 22, "#F6EEE2", a=0.82)
        c.rect("lit_night", px + 36 + fi * 26, 200, 14, 18, fcol, a=0.85)


def _draw_cafe_row_and_festoons(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Right Hero: Warm Brick Indie Espresso Café & Bookshop Row =====
    cx, cw, top = 708.0, 238.0, 86.0
    c.rect(
        "mid_architecture",
        cx,
        top,
        cw,
        gy - top,
        grad=lin_grad(cx, top, cx + cw, top, "#B86E4E", "#8E4F38"),
    )
    c.cornice_dentils("mid_architecture", cx - 2, top, cw + 4, 12, "#6E3A2A", "#E6B48E", "#2C1814")
    for row in range(2):
        wy = top + 24.0 + row * 34.0
        # Stop at 3 window columns clear of far-right autumn maple canopy (x=926)
        for ci in range(3):
            wx = cx + 22 + ci * 52
            c.rect("mid_architecture", wx, wy, 32, 22, "#2C343C")
            if (row + ci) % 3 != 1:
                c.rect("lit_night", wx + 1.2, wy + 1.2, 29.6, 19.6, "#FFD684", a=0.74)
            c.rect("mid_architecture", wx + 15.2, wy, 1.6, 22, "#282E34")
            c.rect("lit_night", wx + 15.2, wy, 1.6, 22, "#282E34", a=0.88)

    # Cozy ground-floor Espresso Café storefront + upper flower boxes + sage awning
    for wi_u in range(3):
        ux = cx + 22 + wi_u * 52
        c.rect("mid_architecture", ux - 2, top + 80.5, 36, 4.2, "#282C30", rx=0.5)
        c.ellipse("mid_architecture", ux + 16, top + 79.2, 14, 2.8, "#345C3C")
        for fl_o in (6, 16, 26):
            c.ellipse("mid_architecture", ux + fl_o, top + 78.0, 2.2, 1.6, "#D44834" if fl_o != 16 else "#F6E8CC")
    # Rich kiln-brick flecks & rooftop chimney on café facade
    c.rect("mid_landmark", cx + 196, top - 24, 14, 24, "#883E2C")
    c.rect("mid_landmark", cx + 194, top - 26, 18, 3.0, "#E6DEC8")
    for bi in range(44):
        c.rect("mid_architecture", cx + 10 + ((bi * 43 + bi * bi * 5) % 210), top + 16 + ((bi * 29) % 72), 11, 3.6, "#CE8262" if bi % 2 == 0 else "#783B28", a=0.32)
    c.rect("mid_architecture", cx + 14, 182, 138, 50, "#2A2C30")
    c.rect("lit_night", cx + 18, 186, 130, 44, "#FFDC88", a=0.84)
    # Interior hanging Edison pendant globes & window counter stools preserved in lit_night
    for px_l in (cx + 46, cx + 82, cx + 118):
        c.rect("mid_architecture", px_l - 0.6, 186, 1.2, 13, "#2C201C")
        c.ellipse("mid_architecture", px_l, 200, 3.8, 2.4, "#FFF6D2")
        c.rect("lit_night", px_l - 0.6, 186, 1.2, 13, "#2C201C", a=0.88)
        c.rect("lit_night", px_l - 4, 218, 8, 2.2, "#3E2A20", a=0.72)
        c.rect("lit_night", px_l - 1, 220, 2, 9, "#2E221E", a=0.72)
    c.scalloped_awning("mid_architecture", cx + 10, 174, 146, 11, 10, "#3C6254", "#F4ECE0", "#1A1618")

    # Warm Edison festoon string lights draped cleanly across the Milwaukee Ave vista gap!
    c.cable_quad("near_street", 584, 146, 646, 166, 708, 148, 1.4, "#3A3236")
    for i in range(7):
        t = (i + 1) / 8.0
        mt = 1.0 - t
        fx = mt * mt * 584 + 2 * mt * t * 646 + t * t * 708
        fy = mt * mt * 146 + 2 * mt * t * 166 + t * t * 148 + 3.2
        c.ellipse("near_street", fx, fy, 2.4, 2.8, "#FFF4C8")
        c.glow_halo(fx, fy, 13, "#FFE28A", "#E88232", 0.42)


def _draw_street_trees_bikes_and_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Wide Brushed-Concrete Chicago Sidewalk + 240+ Aggregate Flecks =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 30, grad=lin_grad(0, gy - 2, 0, gy + 28, "#C6BEB0", "#A69E90"))
    for jx in range(0, 960, 56):
        c.rect("ground_surface", jx, gy - 2, 1.3, 29, "#7C7468", a=0.40)
    for i in range(240):
        c.rect("ground_surface", 4 + ((i * 83 + i * i * 7) % 952), gy + ((i * 23 + i * i * 5) % 24), 3.4 + (i % 3) * 1.2, 1.4, "#E2DAD0" if i % 2 == 0 else "#867E72", a=0.38)
    c.rect("ground_surface", 0, gy + 26, PLACE_VB_W, 4.0, "#706860")

    # Iconic painted EMERALD-GREEN Milwaukee Ave protected bike lane with ivory chevrons!
    c.rect("ground_surface", 0, gy + 30, PLACE_VB_W, 24, grad=lin_grad(0, gy + 30, 0, gy + 54, "#3F7C5D", "#33684E"))
    c.rect("ground_surface", 0, gy + 30, PLACE_VB_W, 2.4, "#F2ECE0", a=0.82)
    c.rect("ground_surface", 0, gy + 52, PLACE_VB_W, 2.2, "#F2ECE0", a=0.72)
    for ax in (160, 420, 680, 880):
        c.poly("ground_surface", [(ax, gy + 42), (ax + 12, gy + 36), (ax + 16, gy + 36), (ax + 6, gy + 42), (ax + 16, gy + 48), (ax + 12, gy + 48)], "#F6F0E4", a=0.78)
        c.rect("ground_surface", ax + 10, gy + 40.8, 16, 2.4, "#F6F0E4", a=0.78)
    for i in range(72):
        c.rect("ground_surface", 8 + ((i * 97 + i * i * 7) % 944), gy + 33 + ((i * 19) % 16), 4.0, 1.2, "#5E9C7B" if i % 2 == 0 else "#25503A", a=0.32)

    # Dark charcoal asphalt street edge w/ 240+ subtle aggregate pebble flecks
    c.rect("ground_surface", 0, gy + 54, PLACE_VB_W, 38, grad=lin_grad(0, gy + 54, 0, gy + 92, "#32333B", "#22232A"))
    for i in range(240):
        c.rect("ground_surface", 4 + ((i * 91 + i * i * 11) % 952), gy + 56 + ((i * 23 + i * i * 7) % 32), 3.6 + (i % 3) * 1.4, 1.3, "#4A4E5C" if i % 2 == 0 else "#1B1B22", a=0.36)

    # Soft feathered radial warm storefront & prow light spills onto the concrete sidewalk!
    for sx, r_s, col, a0 in [(456, 56, "#FFDA82", 0.28), (788, 72, "#FFD278", 0.24), (344, 52, "#FFCA72", 0.20)]:
        c.ellipse("lit_night", sx, gy + 12, r_s, 18, grad=rad_grad(sx, gy + 12, r_s, col, "#E88232", a0, 0.0))

    # Fiery Midwest Autumn Sugar Maples framing Six Corners cleanly!
    c.botanical_tree(
        tx=252,
        gy=gy + 2,
        height=138,
        crown_rx=44,
        crown_ry=34,
        deep_col="#7C2E20",
        mid_col="#BC4A28",
        hi_col="#E89436",
        rim_col="#F9D874",
        bark_dark="#3E302A",
        bark_lit="#745E50",
        seed=4,
        bounce_glow=True,
    )
    c.botanical_tree(
        tx=926,
        gy=gy + 2,
        height=144,
        crown_rx=48,
        crown_ry=38,
        deep_col="#6E381E",
        mid_col="#B86426",
        hi_col="#E4A438",
        rim_col="#FBE082",
        bark_dark="#3E302A",
        bark_lit="#745E50",
        seed=11,
        bounce_glow=True,
    )

    # Fallen crimson & golden maple leaves scattered organically along sidewalk & green bike lane
    for i in range(164):
        lx = 16 + ((i * 83 + i * i * 9) % 928)
        ly = gy + 2 + ((i * 29 + i * i * 5) % 82)
        col = "#D4522E" if i % 4 == 0 else ("#E8A638" if i % 4 == 1 else ("#A83824" if i % 4 == 2 else "#E28430"))
        c.ellipse("ground_surface", lx, ly, 2.3 + (i % 2) * 0.8, 1.0 + (i % 2) * 0.2, col, a=0.82)
    # Charming sidewalk terracotta mum planters flanking Flatiron prow & Greystone stoop
    for px_m in (122.0, 424.0, 488.0):
        c.poly("ground_surface", [(px_m - 5, gy + 12), (px_m + 5, gy + 12), (px_m + 6.5, gy + 1), (px_m - 6.5, gy + 1)], "#9E4C38")
        c.ellipse("ground_surface", px_m, gy - 2, 7.0, 4.0, "#355E3D")
        for fl_m in (-4, 0, 4):
            c.ellipse("ground_surface", px_m + fl_m, gy - 4.0, 2.2, 1.8, "#E89A34" if fl_m != 0 else "#C84232")

    # Sidewalk Espresso Bistro Table & Vintage Chairs + Chalkboard A-Frame (ON TOP of sidewalk!)
    # Redraw crisp silhouettes in lit_night so Blue Hour keeps authentic backlit foreground depth!
    tx_b = 768.0
    for lay, al in [("ground_surface", 1.0), ("lit_night", 0.94)]:
        c.rect(lay, tx_b - 1.4, gy - 8, 2.8, 20, "#2C2E32", a=al)
        if lay == "ground_surface":
            c.ellipse(lay, tx_b, gy + 12, 8.0, 2.2, "#221E22", a=0.35)
        c.ellipse(lay, tx_b, gy - 9, 12.5, 3.2, "#EFE4D2", a=al)
        c.ellipse(lay, tx_b - 3, gy - 11.5, 2.4, 1.8, "#F8F2E6", a=al)
        for ch_o in (-17, 17):
            c.rect(lay, tx_b + ch_o - 5, gy - 1, 10, 2.4, "#384C42", a=al)
            c.rect(lay, tx_b + ch_o - 4, gy + 1, 1.8, 11, "#2C2E32", a=al)
            c.rect(lay, tx_b + ch_o + 2.2, gy + 1, 1.8, 11, "#2C2E32", a=al)
            c.rect(lay, tx_b + ch_o + (3.2 if ch_o > 0 else -5), gy - 11, 1.8, 12, "#2C2E32", a=al)
        # Small wooden A-frame chalkboard easel resting cleanly on sidewalk
        c.poly(lay, [(718, gy + 12), (722, gy - 11), (732, gy - 11), (736, gy + 12)], "#5E3F2C", a=al)
        c.rect(lay, 722.5, gy - 8.5, 9.5, 13, "#2A3034", a=al)
        c.rect(lay, 724.5, gy - 5.5, 5.5, 1.2, "#EFE4CE", a=0.75 * al)
        c.rect(lay, 724.5, gy - 2.0, 4.2, 1.0, "#E0A448", a=0.75 * al)

    # Iconic Chicago DIVVY Blue Bike-Share Dock w/ 3 cerulean cruiser bikes!
    c.rect("ground_surface", 812, gy + 12, 92, 4.0, "#343A42", rx=1.0)
    c.rect("ground_surface", 804, gy - 14, 9.0, 29, "#2A8EC4", rx=1.4)  # payment kiosk tower!
    c.rect("ground_surface", 806, gy - 10, 5.0, 8.0, "#D8F2FC", rx=0.6)
    for b_idx, bx in enumerate((826.0, 858.0, 890.0)):
        c.rect("ground_surface", bx - 6, gy - 1, 12, 14, "#242A30", rx=2.5)
        for wx_b in (bx - 10, bx + 10):
            c.ellipse("ground_surface", wx_b, gy + 6, 6.8, 6.8, "#26282C")
            c.ellipse("ground_surface", wx_b, gy + 6, 4.6, 4.6, "#C6BEB0")
        c.beam("ground_surface", bx - 10, gy + 6, bx - 1, gy - 3, 1.8, "#34A8DE")
        c.beam("ground_surface", bx - 1, gy - 3, bx + 10, gy + 6, 1.8, "#34A8DE")
        c.beam("ground_surface", bx - 1, gy - 3, bx + 1, gy + 6, 1.6, "#34A8DE")
        c.rect("ground_surface", bx - 5, gy - 5.5, 5.8, 2.0, "#24282C", rx=0.6)
        c.rect("ground_surface", bx + 5, gy - 6.5, 5.2, 3.8, "#C6E8F6", rx=0.5)
        _ = b_idx

    # Classic Six Corners vintage globe streetlamp tucked cleanly left of vista gap (zero train overlap!)
    lx = 594.0
    c.rect("ground_surface", lx - 2.2, gy - 92, 4.4, 102, "#263632")
    c.rect("ground_surface", lx - 5.5, gy + 4, 11.0, 8.0, "#1E2C28", rx=1.4)
    c.ellipse("ground_surface", lx, gy - 96, 6.2, 7.2, "#FFF4D0")
    c.glow_halo(lx, gy - 96, 28, "#FFE498", "#E88232", 0.50)
    c.poly("lit_night", [(lx - 6.0, gy - 90), (lx + 6.0, gy - 90), (lx + 54, gy + 36), (lx - 54, gy + 36)], grad=lin_grad(lx, gy - 90, lx, gy + 36, "#FFD882", "#E88A30", 0.18, 0.0))


def build_wicker_park() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/chicago/wicker_park",
        name="Wicker Park",
        subtitle="Six Corners · Flat Iron Arts · Milwaukee Ave",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_distant_loop(c)
    _draw_greystone_three_flat(c)
    _draw_flat_iron_arts_building(c)
    _draw_cafe_row_and_festoons(c)
    _draw_street_trees_bikes_and_lane(c)
    return c.to_scene_dict()
