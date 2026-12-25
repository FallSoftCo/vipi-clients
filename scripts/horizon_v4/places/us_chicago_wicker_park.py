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
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#E29576", "#FFE3B6", 0.0, 0.72),
    )
    c.cirrus_streak(196, 26, 200, 3.8, "#FFE4CA", 0.28)
    c.cirrus_streak(742, 22, 188, 3.6, "#FCD4CA", 0.26)
    c.cumulus_bank(270, 56, 186, 22, "#9280A2", "#CF929A", "#FDE0B6", a=0.38, seed=2)
    c.cumulus_bank(706, 50, 178, 20, "#8E7CA2", "#CC8E98", "#FCD8B2", a=0.36, seed=7)

    # Subtle distant Loop skyline peeking southeast down Milwaukee Avenue (gap x=585..695)
    base_y = 228.0
    for tx, tw, th in [(594, 18, 84), (616, 22, 118), (642, 16, 96), (664, 24, 132), (692, 18, 88)]:
        c.rect("far_horizon", tx, base_y - th, tw, th, "#68708C", a=0.58)
    # Tiny distant Willis Tower twin antennas
    c.rect("far_horizon", 671, base_y - 148, 1.5, 18, "#C8C6CC", a=0.65)
    c.rect("far_horizon", 676, base_y - 148, 1.5, 18, "#C8C6CC", a=0.65)
    c.ellipse("lit_night", 671.8, base_y - 149, 1.5, 1.5, "#FF5244", a=0.78)
    c.ellipse("lit_night", 676.8, base_y - 149, 1.5, 1.5, "#FF5244", a=0.78)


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
    # Subtle offset limestone tonal blocks
    for i in range(16):
        bx = x0 + 10 + ((i * 47) % 176)
        by = top + 20 + ((i * 29) % 108)
        c.rect("mid_architecture", bx, by, 22, 7.5, "#DDD4C2" if i % 2 == 0 else "#9C9282", a=0.22)
    # Ornate carved stone cornice & frieze with rhythmic dentils
    c.cornice_dentils("mid_architecture", x0 - 3, top, w + 6, 14, "#B8AE9E", "#ECE4D4", "#443B36")

    # Signature projecting polygonal Greystone Bay Turret on left-center!
    bx0, bw = x0 + 20.0, 74.0
    c.rect("mid_architecture", bx0 + 4, top + 16, bw + 4, 152, "#383230", a=0.24)  # cast side shadow
    c.rect("mid_architecture", bx0, top + 14, bw, 150, "#D8CEBC")
    c.rect("mid_architecture", bx0, top + 14, 18, 150, "#E4DCCB")
    c.rect("mid_architecture", bx0 + bw - 18, top + 14, 18, 150, "#A89E8E")
    # Sloped dark slate mansard turret cap
    c.poly(
        "mid_architecture",
        [(bx0 - 4, top + 14), (bx0 + bw + 4, top + 14), (bx0 + bw - 8, top - 16), (bx0 + 8, top - 16)],
        grad=lin_grad(bx0, top - 16, bx0 + bw, top + 14, "#4C5866", "#2C343E"),
    )
    c.rect("mid_architecture", bx0 + 8, top - 18, bw - 16, 3.0, "#7C968C")
    # Turret windows across 3 flats (center plate + angled side vents)
    for row in range(3):
        wy = top + 28.0 + row * 46.0
        for wx_o, ww in [(bx0 + 6, 10), (bx0 + 21, 32), (bx0 + 58, 10)]:
            c.rect("mid_architecture", wx_o, wy, ww, 28, "#2C3640")
            if (row + int(wx_o)) % 3 != 0:
                c.rect("lit_night", wx_o + 1, wy + 1, ww - 2, 26, "#FFD47E", a=0.76)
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

    # Weathered terracotta tonal masonry patches on both wings
    for i in range(14):
        bx = left_x + 14 + ((i * 41) % 146)
        by = top_y + 28 + ((i * 23) % 102)
        c.rect("mid_architecture", bx, by, 14, 5.5, "#E08A6C" if i % 2 == 0 else "#A84E3A", a=0.26)
    for i in range(10):
        bx = px + 14 + ((i * 37) % 104)
        by = top_y + 34 + ((i * 27) % 98)
        c.rect("mid_architecture", bx, by, 12, 5.5, "#B05844" if i % 2 == 0 else "#622820", a=0.24)

    # Ornate patinated verdigris-copper projecting cornice & stepped parapet wrapping prow
    c.poly("mid_architecture", [(left_x - 4, top_y + 12), (px, top_y + 2), (px, top_y + 15), (left_x - 2, top_y + 24)], "#446D66")
    c.poly("mid_architecture", [(px, top_y + 2), (right_x + 4, top_y + 18), (right_x + 2, top_y + 30), (px, top_y + 15)], "#2E4D48")
    c.poly("mid_architecture", [(px - 10, top_y + 2), (px + 10, top_y + 2), (px + 10, top_y - 12), (px - 10, top_y - 12)], "#3C625B")
    c.rect("mid_architecture", px - 13, top_y - 14, 26, 3.2, "#80ABA0")

    # Classic angled artist-studio windows along sunlit west wing (3 rows x 4 cols)
    for row in range(3):
        t = (row + 1) / 4.2
        for ci in range(4):
            u = 0.14 + ci * 0.21
            wx_f = left_x + u * (px - left_x)
            top_edge = (top_y + 24) * (1 - u) + (top_y + 15) * u
            wy_f = top_edge + 12 + row * 38.0
            c.rect("mid_architecture", wx_f, wy_f, 24, 24, "#2A343E")
            if (row + ci) % 3 != 1:
                c.rect("lit_night", wx_f + 1.2, wy_f + 1.2, 21.6, 21.6, "#FFCE78" if (ci + row) % 2 == 0 else "#A0D2E0", a=0.78)
            c.rect("mid_architecture", wx_f + 11.2, wy_f, 1.6, 24, "#283038")
            c.rect("lit_night", wx_f + 11.2, wy_f, 1.6, 24, "#283038", a=0.88)

    # Shaded east wing studio windows (perspective-slanted columns)
    for row in range(3):
        for ci in range(3):
            u = 0.16 + ci * 0.28
            wx_e = px + u * (right_x - px)
            top_edge = (top_y + 15) * (1 - u) + (top_y + 30) * u
            wy_e = top_edge + 12 + row * 37.0
            c.rect("mid_architecture", wx_e, wy_e, 20, 22, "#242C36")
            if (row + ci) % 2 == 0:
                c.rect("lit_night", wx_e + 1.2, wy_e + 1.2, 17.6, 19.6, "#FFCA74", a=0.74)
            c.rect("mid_architecture", wx_e + 9.2, wy_e, 1.5, 22, "#242C36")
            c.rect("lit_night", wx_e + 9.2, wy_e, 1.5, 22, "#242C36", a=0.88)

    # Rounded corner gallery doorway right at the acute prow!
    c.arch_win("mid_architecture", px - 14, 184, 28, 48, "#2A2424")
    c.arch_win("lit_night", px - 11, 187, 22, 43, "#FFE090", a=0.88)
    c.glow_halo(px, 206, 30, "#FFD882", "#E68232", 0.36)

    # Ground-floor West Wing: Indie VINYL RECORD SHOP w/ terracotta striped awning & LP bracket sign!
    c.rect("mid_architecture", left_x + 12, 184, 146, 48, "#2A2C32")
    c.rect("lit_night", left_x + 16, 188, 138, 42, "#FFD27C", a=0.78)
    # Stylized colorful vinyl record sleeves displayed inside glowing window!
    for si, scol in enumerate(["#D4523A", "#3E7A72", "#E0A438", "#62548A", "#C64C64"]):
        c.rect("mid_architecture", left_x + 28 + si * 24, 206, 16, 16, scol)
        c.rect("lit_night", left_x + 28 + si * 24, 206, 16, 16, scol, a=0.72)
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

    # Cozy ground-floor Espresso Café storefront + sage/cream striped scalloped awning
    c.rect("mid_architecture", cx + 14, 182, 138, 50, "#2A2C30")
    c.rect("lit_night", cx + 18, 186, 130, 44, "#FFDC88", a=0.84)
    # Interior hanging Edison pendant globes preserved in lit_night
    for px_l in (cx + 46, cx + 82, cx + 118):
        c.rect("mid_architecture", px_l - 0.6, 186, 1.2, 13, "#2C201C")
        c.ellipse("mid_architecture", px_l, 200, 3.8, 2.4, "#FFF6D2")
        c.rect("lit_night", px_l - 0.6, 186, 1.2, 13, "#2C201C", a=0.88)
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
    # ===== Wide Brushed-Concrete Chicago Sidewalk + Unmistakable GREEN Milwaukee Ave Bike Lane =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 30, grad=lin_grad(0, gy - 2, 0, gy + 28, "#C6BEB0", "#A69E90"))
    for jx in range(0, 960, 56):
        c.rect("ground_surface", jx, gy - 2, 1.3, 29, "#7C7468", a=0.40)
    c.rect("ground_surface", 0, gy + 26, PLACE_VB_W, 4.0, "#706860")

    # Iconic painted EMERALD-GREEN Milwaukee Ave protected bike lane with ivory chevrons!
    c.rect("ground_surface", 0, gy + 30, PLACE_VB_W, 24, grad=lin_grad(0, gy + 30, 0, gy + 54, "#3F7C5D", "#33684E"))
    c.rect("ground_surface", 0, gy + 30, PLACE_VB_W, 2.4, "#F2ECE0", a=0.82)
    c.rect("ground_surface", 0, gy + 52, PLACE_VB_W, 2.2, "#F2ECE0", a=0.72)
    for ax in (160, 420, 680, 880):
        c.poly(
            "ground_surface",
            [(ax, gy + 42), (ax + 12, gy + 36), (ax + 16, gy + 36), (ax + 6, gy + 42), (ax + 16, gy + 48), (ax + 12, gy + 48)],
            "#F6F0E4",
            a=0.78,
        )
        c.rect("ground_surface", ax + 10, gy + 40.8, 16, 2.4, "#F6F0E4", a=0.78)

    # Dark charcoal asphalt street edge in foreground
    c.rect("ground_surface", 0, gy + 54, PLACE_VB_W, 38, grad=lin_grad(0, gy + 54, 0, gy + 92, "#32333B", "#22232A"))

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
    for i in range(30):
        lx = 24 + ((i * 83 + i * i * 9) % 912)
        ly = gy + 2 + ((i * 29 + i * i * 5) % 48)
        col = "#D4522E" if i % 3 == 0 else ("#E8A638" if i % 3 == 1 else "#A83824")
        c.ellipse("ground_surface", lx, ly, 2.5 + (i % 2), 1.1, col, a=0.80)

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

    # Vintage Teal Cruiser Bicycle locked to classic dark-steel Chicago bike loop rack!
    bx = 858.0
    c.rect("ground_surface", bx - 10, gy - 6, 20, 18, "#30343A", rx=5.0)
    c.rect("ground_surface", bx - 7.5, gy - 3.5, 15, 15.5, "#C0B8AA", rx=3.5)
    for wx_b in (bx - 13, bx + 11):
        c.ellipse("ground_surface", wx_b, gy + 5, 8.2, 8.2, "#26282C")
        c.ellipse("ground_surface", wx_b, gy + 5, 5.8, 5.8, "#C6BEB0")
        c.ellipse("ground_surface", wx_b, gy + 5, 1.6, 1.6, "#5C6066")
    c.beam("ground_surface", bx - 13, gy + 5, bx - 2, gy - 5, 2.0, "#3C8886")
    c.beam("ground_surface", bx - 2, gy - 5, bx + 11, gy + 5, 2.0, "#3C8886")
    c.beam("ground_surface", bx - 2, gy - 5, bx + 1, gy + 5, 2.0, "#3C8886")
    c.beam("ground_surface", bx + 11, gy + 5, bx + 7, gy - 9, 1.8, "#3C8886")
    c.rect("ground_surface", bx - 7, gy - 8, 7.0, 2.2, "#6A422C", rx=0.8)  # leather saddle

    # Classic Six Corners vintage dark-iron globe streetlamp framing the vista gap
    lx = 626.0
    c.rect("near_street", lx - 2.2, gy - 92, 4.4, 102, "#263632")
    c.rect("near_street", lx - 5.5, gy + 4, 11.0, 8.0, "#1E2C28", rx=1.4)
    c.ellipse("near_street", lx, gy - 96, 6.2, 7.2, "#FFF4D0")
    c.glow_halo(lx, gy - 96, 26, "#FFE498", "#E88232", 0.48)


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
