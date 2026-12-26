"""#051 Chinatown, Manhattan, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Mott Street & Doyers Street Lantern Dusk plate (shard-02!):
  - Luminous vermilion-apricot-plum twilight pouring down narrow Mott Street w/
    sun shafts, layered cumulus, crescent moon & well-dispersed Blue Hour stars
  - Sweeping crisscrossed overhead silk-lantern canopy (14 glowing crimson & gold
    round/cylindrical lanterns w/ brass caps, tassels & Blue Hour ruby halos!)
  - Hero MOTT STREET PAGODA-EAVE BUILDING (x=318..642): tiered upturned
    jade-green glazed-tile curved eaves, crimson lacquered cornice brackets,
    painted balconies, gold-framed calligraphic vertical blade signs & warm
    amber-lit upper tea-room windows
  - Iconic NYC CHINATOWN PAGODA-TOPPED PHONE BOOTH (x=262): crimson columns,
    jade-green upturned pagoda roof cap & softly glowing Blue Hour interior
  - Flanking lived-in storefronts (strictly clear of lamps & fire escapes crisp day/night!):
    - Left (x=0..242): Vermilion-brick Dim Sum Parlor & Herbal Apothecary w/
      stacked bamboo steamer baskets, curling watercolor steam, apothecary
      drawer grid, hanging pendants, crimson awning & day/night fire escape
    - Right (x=718..960): Ochre-terracotta Bakery & Tea Shop w/ jade awning,
      golden mooncakes & egg tarts on white trays, ruby/gold blade sign &
      day/night wrought-iron fire escape
  - Rain-kissed irregular granite/slate cobblestone lane (620 flecks!) mirroring
    crimson lantern pools & gold window glows, produce crates on ground_surface
    (bok choy, oranges, dragonfruit — sharp day & night!), bamboo urns, tea
    table & stools, red fire hydrant & spoked vintage utility bike!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_lantern_canopy(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy + 4, grad=lin_grad(0, 0, 0, gy + 4, "#3C325E", "#F8B88E", 0.0, 0.88))
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 118, grad=lin_grad(0, 68, 0, 186, "#C85A56", "#FFC88A", 0.0, 0.36))
    c.ellipse("sky_haze", 480, 146, 132, 108, grad=rad_grad(480, 146, 132, "#FFF2C8", "#E66A52", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(420, 44, -22, 0.12), (480, 70, 8, 0.12), (546, 46, 30, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, gy), (sx + sw * 0.5, gy), (sx + sw * 0.5 + tilt + 30, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE2B6", a=a0)
    c.cirrus_streak(224, 22, 206, 3.4, "#FFE0C4", 0.28)
    c.cumulus_bank(396, 42, 168, 16, "#6C5682", "#C87478", "#FFD8AE", a=0.34, seed=29)
    mx, my = 868.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for i in range(28):
        sx = 34 + ((i * 223 + (i % 5) * 61 + 19) % 892)
        sy = 8 + ((i * 37 + (i // 3) * 17) % 52)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # Distant alley tenements glimpsed cleanly inside narrow side pockets (x=242..318 & x=642..718)
    for tx, ty, tw, col in [(240, 108, 42, "#7C4E5A"), (282, 122, 38, "#66485E"), (640, 118, 42, "#7A4C58"), (682, 104, 38, "#64465C")]:
        c.rect("far_horizon", tx, ty, tw, gy - ty, col, a=0.88)
        for wy in range(ty + 10, int(gy) - 24, 16):
            for wx in range(tx + 7, tx + tw - 8, 14):
                c.rect("far_horizon", wx, wy, 7.0, 9.0, "#342834", a=0.76)
                if (wx + wy) % 3:
                    c.rect("lit_night", wx + 1, wy + 1, 5.0, 7.0, "#FFD888", a=0.74)

    # Sweeping overhead crisscrossed silk-lantern catenary cables (14 glowing crimson/gold lanterns!)
    for y0, ym, y1, count, is_front in [(56, 86, 52, 7, False), (42, 68, 48, 7, True)]:
        c.cable_quad("near_street", 0, y0, 480, ym, PLACE_VB_W, y1, 1.1, "#2A2228", steps=20, a=0.82)
        for i in range(count):
            t = (i + 0.5) / float(count)
            lx = (1 - t) ** 2 * 0 + 2 * (1 - t) * t * 480 + t**2 * PLACE_VB_W
            ly = (1 - t) ** 2 * y0 + 2 * (1 - t) * t * ym + t**2 * y1
            rx, ry = (7.2, 8.8) if is_front else (6.0, 7.2)
            col = "#D63A34" if (i + (1 if is_front else 0)) % 2 == 0 else "#E8A236"
            glow = "#FF6E4E" if col == "#D63A34" else "#FFD868"
            c.rect("near_street", lx - 0.6, ly, 1.2, 6.0, "#2A2228")
            c.ellipse("near_street", lx, ly + 6 + ry, rx, ry, col)
            c.rect("near_street", lx - 3.6, ly + 5.0, 7.2, 2.2, "#C8983E")
            c.rect("near_street", lx - 3.2, ly + 6 + ry * 2 - 1.2, 6.4, 2.0, "#C8983E")
            c.rect("near_street", lx - 0.8, ly + 6 + ry * 2 + 0.8, 1.6, 7.0, "#E4B248")
            c.ellipse("lit_night", lx, ly + 6 + ry, rx * 0.92, ry * 0.92, glow, a=0.86)
            c.glow_halo(lx, ly + 6 + ry, 18 if is_front else 14, "#FFE08C", glow, 0.28)


def _draw_pagoda_building_and_phone_booth(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO: MOTT STREET JADE & VERMILION PAGODA-EAVE BUILDING (x=318..642)
    px, pw, top = 318.0, 324.0, 102.0
    c.rect("mid_landmark", px, top, pw, gy - top, grad=lin_grad(px, top, px + pw, top, "#C8483E", "#8E302C"))
    # 160 weathered lacquered-brick flecks
    for bi in range(160):
        bx = px + 6 + ((bi * 37 + (bi // 11) * 13) % 312)
        by = top + 10 + ((bi * 17 + (bi // 9) * 7) % 86)
        c.rect("mid_landmark", bx, by, 6.8, 2.4, "#E46458" if bi % 4 == 0 else "#6E2220" if bi % 3 == 0 else "#B23E36", a=0.44)
    # Tiered upturned JADE-GREEN glazed-tile curved pagoda eaves (upper + lower mezzanine!)
    for ey, ew in [(top - 2, pw + 26), (168.0, pw + 18)]:
        ex0 = px - (ew - pw) * 0.5
        ex1 = ex0 + ew
        c.path("mid_landmark", f"M{ex0 - 10},{ey - 6}Q{ex0 + 28},{ey + 8},{ex0 + 54},{ey - 10}L{ex1 - 54},{ey - 10}Q{ex1 - 28},{ey + 8},{ex1 + 10},{ey - 6}L{ex1 + 4},{ey + 4}L{ex0 - 4},{ey + 4}Z", "#2E7A64")
        c.path("mid_landmark", f"M{ex0 - 6},{ey - 2}Q{ex0 + 28},{ey + 10},{ex0 + 54},{ey - 6}L{ex1 - 54},{ey - 6}Q{ex1 - 28},{ey + 10},{ex1 + 6},{ey - 2}Z", "#48A286", a=0.72)
        # Subtle tile rib notches across jade roof eaves
        for rx in range(int(ex0) + 12, int(ex1) - 10, 14):
            c.rect("mid_landmark", rx, ey - 8, 2.0, 11, "#1F5446", a=0.62)
        c.rect("mid_landmark", ex0 + 10, ey + 4, ew - 20, 3.0, "#D8A444")  # gold frieze trim
        c.ellipse("mid_landmark", ex0 - 6, ey - 6.5, 2.2, 2.2, "#E8BA54")
        c.ellipse("mid_landmark", ex1 + 6, ey - 6.5, 2.2, 2.2, "#E8BA54")
    # Ornate painted second-floor tea-room windows & vermilion balcony railing (crisp day & night!)
    for wx in (348, 412, 476, 540, 588):
        ww = 38 if wx < 580 else 32
        c.rect("mid_landmark", wx - 2, 118, ww + 4, 34, "#D8A444")
        c.rect("mid_landmark", wx, 120, ww, 30, "#2A242C")
        c.rect("lit_night", wx + 1, 121, ww - 2, 28, "#FFD47E", a=0.82)
        c.rect("mid_landmark", wx + ww * 0.5 - 0.8, 120, 1.6, 30, "#5E2A24")
        c.rect("lit_night", wx + ww * 0.5 - 0.8, 120, 1.6, 30, "#461E1A", a=0.72)
    for layer in ("mid_landmark", "lit_night"):
        c.rect(layer, px + 14, 152, pw - 28, 2.4, "#2C1E1C")
        c.rect(layer, px + 14, 142, pw - 28, 1.6, "#D8A444")
        for rx in range(int(px) + 20, int(px + pw) - 18, 12):
            c.rect(layer, rx, 142, 1.4, 11, "#D8A444")
    # Ground-floor grand Dim Sum / Tea House arched storefront w/ lacquered columns, teapots & ruby lanterns!
    c.rect("mid_landmark", 350, 182, 260, gy - 182, "#281C1E")
    c.rect("lit_night", 354, 186, 252, gy - 188, "#FFCE76", a=0.84)
    c.rect("mid_landmark", 354, gy - 10, 252, 10, "#5E3828")
    c.rect("lit_night", 354, gy - 10, 252, 10, "#4A2A1E", a=0.78)
    for col_x in (416, 480, 544):
        c.rect("mid_landmark", col_x - 3, 184, 6, gy - 184, "#8E2E28")
        c.rect("lit_night", col_x - 3, 184, 6, gy - 184, "#6A201E", a=0.82)
        # Warm ceramic teapot & teacup silhouette on tea-house counter
        c.ellipse("mid_landmark", col_x - 24, gy - 13, 4.8, 3.6, "#E2B24E")
        c.ellipse("mid_landmark", col_x - 24, gy - 17, 2.0, 1.4, "#F2CA68")
        c.ellipse("lit_night", col_x - 24, gy - 13, 4.8, 3.6, "#B68432", a=0.70)
    for lx_s in (384, 448, 512, 576):
        c.rect("mid_landmark", lx_s - 0.6, 183, 1.2, 10, "#3A221E")
        c.ellipse("mid_landmark", lx_s, 197, 4.8, 5.6, "#D63A34")
        c.rect("lit_night", lx_s - 0.6, 183, 1.2, 10, "#3A221E", a=0.86)
        c.ellipse("lit_night", lx_s, 197, 4.8, 5.6, "#E64638", a=0.92)
        c.ellipse("lit_night", lx_s, 197, 2.4, 3.0, "#FFB86C", a=0.65)
    # Ornate gold-and-crimson vertical calligraphy blade signs flanking center building
    for sx, bcol in [(328, "#C8342E"), (618, "#286C58")]:
        c.rect("mid_landmark", sx, 118, 14, 48, bcol, rx=1.8)
        c.rect("mid_landmark", sx + 1.5, 120, 11, 44, "#E4B24A", rx=1.2, a=0.32)
        c.glow_halo(sx + 7, 142, 16, "#FFE296", "#F07040", 0.20)
        for cy_s in range(124, 158, 8):
            c.rect("lit_night", sx + 3.5, cy_s, 7.0, 4.0, "#FFF0A8", a=0.90)

    # Iconic NYC CHINATOWN PAGODA-TOPPED PHONE BOOTH (x=252..276)!
    pb = 264.0
    c.rect("near_street", pb - 10, gy - 38, 20, 38, "#B83430")
    c.rect("near_street", pb - 7, gy - 34, 14, 24, "#3A4252")
    c.rect("lit_night", pb - 6, gy - 33, 12, 22, "#FFE292", a=0.86)
    c.path("near_street", f"M{pb - 15},{gy - 37}Q{pb},{gy - 52},{pb + 15},{gy - 37}L{pb + 12},{gy - 34}L{pb - 12},{gy - 34}Z", "#2E7A64")
    c.ellipse("near_street", pb, gy - 47, 2.2, 2.2, "#E8BA54")


def _draw_flanking_storefronts(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left Vermilion-brick Dim Sum & Herbal Apothecary (x=0..240)
    c.rect("mid_architecture", 0, 96, 240, gy - 96, grad=lin_grad(0, 96, 240, 96, "#9E4638", "#743026"))
    c.rect("mid_architecture", 0, 90, 242, 7.0, "#3A2826")
    for bi in range(130):
        bx = 4 + ((bi * 37 + (bi // 11) * 13) % 230)
        by = 104 + ((bi * 17) % 68)
        c.rect("mid_architecture", bx, by, 7.0, 2.4, "#BA5E4E" if bi % 4 == 0 else "#5A241E" if bi % 3 == 0 else "#8A3E32", a=0.46)
    for wx in (22, 84, 152):
        c.rect("mid_architecture", wx - 2, 114, 38, 34, "#EFE2CA")
        c.rect("mid_architecture", wx, 116, 34, 30, "#2E3240")
        c.rect("lit_night", wx + 1, 117, 32, 28, "#FFC978", a=0.78)
        c.rect("mid_architecture", wx + 16.2, 116, 1.5, 30, "#EFE2CA")
        c.rect("lit_night", wx + 16.2, 116, 1.5, 30, "#3E2C24", a=0.68)
    for layer in ("mid_architecture", "lit_night"):
        c.rect(layer, 14, 154, 192, 2.4, "#242830")
        c.rect(layer, 14, 144, 192, 1.4, "#242830")
        for rx in range(20, 202, 12):
            c.rect(layer, rx, 144, 1.2, 10, "#242830")
    # Crimson awning + stacked bamboo steamer baskets w/ curling watercolor steam!
    c.poly("mid_architecture", [(10, 178), (226, 178), (228, 190), (8, 190)], "#B83430")
    for sx in range(8, 226, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#F2C652" if (sx // 12) % 2 else "#B83430")
    c.rect("mid_architecture", 14, 192, 206, gy - 192, "#282022")
    c.rect("lit_night", 16, 194, 202, gy - 196, "#FFD280", a=0.84)
    c.rect("mid_architecture", 16, gy - 8, 202, 8, "#6A4230")
    c.rect("lit_night", 16, gy - 8, 202, 8, "#4E2E22", a=0.76)
    for stx in (44, 72, 100):
        for sh in range(3):
            c.rect("mid_architecture", stx - 9, gy - 12 - sh * 5, 18, 4.4, "#DFBC86" if sh % 2 else "#C89E64", rx=1.0)
            c.rect("lit_night", stx - 9, gy - 12 - sh * 5, 18, 4.4, "#A67C46", a=0.62)
        c.ellipse("sky_haze", stx + 1, gy - 32, 5.2, 3.6, "#FAF2E6", a=0.40)
    # Herbal apothecary wooden drawer wall grid (x=140..208)
    for dr in range(4):
        for dc in range(4):
            c.rect("mid_architecture", 142 + dc * 15, gy - 28 + dr * 5.2, 12.5, 4.0, "#7E4C34")
            c.ellipse("mid_architecture", 148 + dc * 15, gy - 26 + dr * 5.2, 0.9, 0.9, "#E4B85A")

    # 2. Right Ochre-terracotta Chinese Bakery & Roast Shop (x=720..960)
    c.rect("mid_architecture", 720, 102, 240, gy - 102, grad=lin_grad(720, 102, 960, 102, "#D29658", "#A46E3C"))
    c.rect("mid_architecture", 718, 96, 242, 7.0, "#463026")
    for bi in range(120):
        bx = 724 + ((bi * 37 + (bi // 11) * 13) % 230)
        by = 110 + ((bi * 17) % 62)
        c.rect("mid_architecture", bx, by, 7.0, 2.4, "#EAB87A" if bi % 4 == 0 else "#865632", a=0.44)
    for wx in (744, 810, 876):
        c.rect("mid_architecture", wx - 2, 118, 38, 32, "#EFE2CA")
        c.rect("mid_architecture", wx, 120, 34, 28, "#2E3240")
        c.rect("lit_night", wx + 1, 121, 32, 26, "#FFC978", a=0.78)
        c.rect("mid_architecture", wx + 16.2, 120, 1.5, 28, "#EFE2CA")
        c.rect("lit_night", wx + 16.2, 120, 1.5, 28, "#3E2C24", a=0.68)
    for layer in ("mid_architecture", "lit_night"):
        c.rect(layer, 738, 156, 188, 2.4, "#242830")
        c.rect(layer, 738, 146, 188, 1.4, "#242830")
        for rx in range(744, 922, 12):
            c.rect(layer, rx, 146, 1.2, 10, "#242830")
    c.poly("mid_architecture", [(732, 178), (948, 178), (950, 190), (730, 190)], "#286E5C")
    for sx in range(730, 948, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#F8ECE0" if (sx // 12) % 2 else "#286E5C")
    c.rect("mid_architecture", 736, 192, 208, gy - 192, "#262022")
    c.rect("lit_night", 738, 194, 204, gy - 196, "#FFD484", a=0.84)
    c.rect("mid_architecture", 738, gy - 8, 204, 8, "#6A4230")
    c.rect("lit_night", 738, gy - 8, 204, 8, "#4E2E22", a=0.76)
    for px in (768, 816, 864, 912):
        c.rect("mid_architecture", px - 10, gy - 10, 20, 2.2, "#F6F0E6")
        c.ellipse("mid_architecture", px, gy - 13, 8.0, 3.6, "#DF943E")
        c.ellipse("lit_night", px, gy - 13, 8.0, 3.6, "#A86226", a=0.58)
        c.rect("mid_architecture", px - 0.5, 193, 1.0, 11, "#463022")
        c.ellipse("mid_architecture", px, 205, 2.8, 2.0, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 194, 1.0, 10, "#463022", a=0.72)
        c.ellipse("lit_night", px, 205, 2.8, 2.0, "#FFF2BA", a=0.92)


def _draw_cobblestone_street_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Rain-kissed irregular granite/slate Mott Street lane (y=232..320 — zero brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E9694", "#5C5C68"))
    for row in range(5):
        ry = gy + 4 + row * 16.0
        rx = 6 + (row % 2) * 14
        while rx < 944:
            cw = 22 + ((rx * 13 + row * 19) % 20)
            col = "#86828A" if (rx + row) % 3 == 0 else "#AAA2A0" if (rx + row) % 2 else "#72707E"
            c.rect("ground_surface", rx, ry, cw, 11.5, col, rx=2.6, a=0.66)
            rx += cw + 4.5
    # 620 fine wet-stone & granite mica flecks
    for i in range(620):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, "#F6F0E6" if i % 3 else "#4A464C", a=0.30 if i % 2 else 0.20)
    # Shimmering ruby & gold silk-lantern puddle reflections dancing on wet Mott St. cobbles!
    for rx, col in [(164, "#FF8A68"), (342, "#FFD880"), (480, "#FF6E58"), (618, "#FFD880"), (796, "#FF8A68")]:
        c.wave_glint("lit_night", rx, gy + 48, 62, 2.6, col, 0.36)
    # Stacked market produce crates on ground_surface (bok choy, oranges, dragonfruit — sharp day/night!)
    for cx_p, pcol in [(652, "#54A448"), (674, "#EA8C34"), (696, "#D8446E")]:
        c.rect("ground_surface", cx_p, gy - 14, 19, 16, "#A6764C")
        c.rect("ground_surface", cx_p, gy - 10, 19, 1.4, "#6A462C")
        for fi in range(3):
            c.ellipse("ground_surface", cx_p + 4.5 + fi * 5, gy - 16, 3.0, 2.6, pcol)
    # Potted bamboo urns flanking hero Pagoda entrance
    for px in (338, 622):
        c.poly("ground_surface", [(px - 8, gy - 11), (px + 8, gy - 11), (px + 6, gy + 5), (px - 6, gy + 5)], "#9E4234")
        c.rect("ground_surface", px - 9, gy - 13, 18, 2.8, "#D8A444")
        for sx_o in (-3, 0, 3):
            c.rect("ground_surface", px + sx_o - 0.8, gy - 32, 1.6, 20, "#467C4C")
            c.ellipse("ground_surface", px + sx_o * 1.4, gy - 34, 4.2, 2.0, "#68A45C")
    # Small tea bistro table w/ jade teacup & matching stools (x=136)
    c.ellipse("ground_surface", 136, gy + 24, 18, 3.0, "#5C585C", a=0.28)
    c.rect("ground_surface", 135, gy + 10, 2.2, 14, "#2A2C34")
    c.ellipse("ground_surface", 136, gy + 9, 12, 3.0, "#E4B24E")
    c.rect("ground_surface", 133, gy + 5.5, 4.2, 2.8, "#38846C")
    c.rect("ground_surface", 118, gy + 15, 7, 2.0, "#6E4230")
    c.rect("ground_surface", 119, gy + 17, 1.6, 7, "#2A2C34")
    c.rect("ground_surface", 123, gy + 17, 1.6, 7, "#2A2C34")
    c.rect("ground_surface", 147, gy + 15, 7, 2.0, "#6E4230")
    c.rect("ground_surface", 148, gy + 17, 1.6, 7, "#2A2C34")
    c.rect("ground_surface", 152, gy + 17, 1.6, 7, "#2A2C34")
    c.rect("ground_surface", 194, gy - 13, 8, 15, "#C8423A", rx=1.8)
    c.ellipse("ground_surface", 198, gy - 14, 5.2, 2.4, "#E05A4C")
    cx, cy = 786.0, gy + 16
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#9E9694")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#4A484C", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#2E7A64")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#2E7A64")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#2E7A64")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    # 2 vintage cast-iron corner lamps strictly in open alley seams (ZERO window collisions!)
    for lx in (236, 722):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.ellipse("near_street", lx, 162, 4.6, 5.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.2, 5.8, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)


def build_chinatown() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/manhattan/chinatown",
        "Chinatown",
        "Mott St. · Silk Lantern Canopy · Pagoda Eaves · Phone Booth · Dim Sum",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_lantern_canopy(c)
    _draw_pagoda_building_and_phone_booth(c)
    _draw_flanking_storefronts(c)
    _draw_cobblestone_street_and_props(c)
    return c.to_scene_dict()
