"""#015 Vancouver · Gastown, Canada — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Pacific Northwest Victorian heritage editorial craft:
  - Moody copper-apricot Pacific sunset fading into deep indigo twilight, cirrus & cumulus
  - Far misty North Shore ridge + Harbour Centre UFO lookout saucer peeking behind brick roofs!
  - Star centerpiece: iconic whistling GASTOWN STEAM CLOCK on Water Street (dark-iron & brass
    4-sided pedestal, glass-windowed inner weights & steam valves, illuminated cream clock dial
    w/ hands, 5 gleaming brass steam whistles, ornate cupola & billowing backlit steam plumes!)
  - Historic late-Victorian Water Street red-brick warehouses & Flatiron Europe Hotel corner:
    weathered terracotta-red brick courses, carved cream sandstone arched windows & dentil
    cornices, black-iron storefronts, striped awnings, overhead warm festoon strings & hanging
    iron shop signs!
  - Maple Tree Square heritage maple/plane tree, vintage forest-green triple-globe Gastown
    streetlamps, sidewalk café bistro table & planters!
  - Organic ground plane (ZERO uniform brick grid!): rain-kissed Water Street irregular
    cobblestones reflecting warm clock & streetlamp pools, raised sandstone curbs & autumn leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_backdrop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#EE9B7E", "#FEE2B8", 0.0, 0.56))
    c.cirrus_streak(174, 24, 178, 4.2, "#FFE6D0", 0.30)
    c.cirrus_streak(636, 22, 168, 4.0, "#FCDED0", 0.28)
    c.cumulus_bank(166, 58, 220, 26, "#9A8EB2", "#CE9AA4", "#FDE4C8", a=0.44, seed=4)
    c.cumulus_bank(776, 54, 224, 28, "#9286AA", "#C694A0", "#FCDEC4", a=0.42, seed=8)
    # Distant North Shore ridge peeking gently behind Water Street bricks
    c.path("far_horizon", f"M0,{gy}Q260,122,492,138Q720,118,964,142L964,{gy}Z", fill="#5E6E82", a=0.68)
    # Subtle dark heritage downtown podium closing background behind Water Street gap
    c.rect("mid_landmark", 326, gy - 38, 306, 38, "#3B424E")
    for wx_p in range(342, 622, 18):
        if 454 < wx_p < 504:
            continue
        c.rect("mid_landmark", wx_p, gy - 28, 8, 10, "#4D5868")
        c.rect("lit_night", wx_p + 1, gy - 27, 6, 8, "#FFE2A2", a=0.72)
    # Distant Harbour Centre UFO lookout saucer w/ subtle glass window shaft!
    hcx = 368.0
    c.rect("mid_landmark", hcx - 12, gy - 156, 24, 120, grad=lin_grad(hcx - 12, gy - 156, hcx + 12, gy - 36, "#5C7886", "#3E5260"))
    for wy_h in range(int(gy - 146), int(gy - 42), 10):
        c.rect("mid_landmark", hcx - 7, wy_h, 4.0, 5.0, "#7AA4B2", a=0.36)
        c.rect("mid_landmark", hcx + 3, wy_h, 4.0, 5.0, "#7AA4B2", a=0.28)
        if wy_h % 20 == 0:
            c.rect("lit_night", hcx - 7, wy_h, 4.0, 5.0, "#FFE2A2", a=0.72)
    c.ellipse("mid_landmark", hcx, gy - 158, 21, 7.0, "#FAF6EE")
    c.rect("mid_landmark", hcx - 17, gy - 161, 34, 3.6, "#364A58")
    c.rect("lit_night", hcx - 16, gy - 160.5, 32, 2.4, "#FFE8A8", a=0.92)
    c.rect("mid_landmark", hcx - 1.0, gy - 180, 2.0, 20, "#D8D4CC")
    c.glow_halo(hcx, gy - 158, 18, "#FFE6A8", "#508EB4", 0.42)


def _draw_steam_clock(c: PlaceSceneCanvas) -> None:
    """Star centerpiece: iconic whistling GASTOWN STEAM CLOCK (x=478!)"""
    gy = c.ground_y
    cx = 478.0
    # Cast-iron & brushed-brass square pedestal + recessed glass window showing inner brass weights!
    c.rect("mid_landmark", cx - 18, gy - 12, 36, 12, "#2A2C30", rx=1.2)
    c.rect("mid_landmark", cx - 14, gy - 76, 28, 64, grad=lin_grad(cx - 14, gy - 76, cx + 14, gy - 12, "#383C42", "#1E2024"))
    # Brushed brass vertical corner pilasters
    for ox in (-13.5, 11.0):
        c.rect("mid_landmark", cx + ox, gy - 76, 2.5, 64, "#C89B4C")
    # Recessed illuminated cabinet window revealing hanging brass weights & pipes!
    c.rect("mid_landmark", cx - 8.5, gy - 54, 17, 28, "#222426", rx=0.8)
    c.rect("lit_night", cx - 7.5, gy - 53, 15, 26, grad=rad_grad(cx, gy - 40, 15, "#FFE8A4", "#C87828", 0.86, 0.56))
    for wx_p in (-4, 0, 4):
        c.rect("mid_landmark", cx + wx_p - 0.8, gy - 51, 1.6, 22, "#D8AE56")
        c.rect("lit_night", cx + wx_p - 0.8, gy - 51, 1.6, 22, "#8A5E26", a=0.72)
    # Upper brass collar + illuminated cream CLOCK DIAL w/ crisp hands!
    c.rect("mid_landmark", cx - 17, gy - 79, 34, 4.2, "#D4A852")
    c.rect("mid_landmark", cx - 14, gy - 110, 28, 31, "#2A2C30")
    c.ellipse("mid_landmark", cx, gy - 95, 10.5, 10.5, "#C89B4C")
    c.ellipse("mid_landmark", cx, gy - 95, 8.8, 8.8, "#FAF4E4")
    c.ellipse("lit_night", cx, gy - 95, 8.8, 8.8, grad=rad_grad(cx, gy - 95, 9, "#FFF8D4", "#F2B658", 0.98, 0.86))
    c.rect("mid_landmark", cx - 0.7, gy - 101, 1.4, 6.5, "#262220")
    c.rect("mid_landmark", cx - 0.7, gy - 95.6, 5.8, 1.4, "#262220")
    c.rect("lit_night", cx - 0.7, gy - 101, 1.4, 6.5, "#262220", a=0.92)
    c.rect("lit_night", cx - 0.7, gy - 95.6, 5.8, 1.4, "#262220", a=0.92)
    # Ornate copper cupola + 5 gleaming brass steam whistles!
    c.poly("mid_landmark", [(cx - 17, gy - 110), (cx + 17, gy - 110), (cx + 11, gy - 120), (cx - 11, gy - 120)], "#3D6E6A")
    for wi, wh in [(-8, 12), (-4, 15), (0, 18), (4, 15), (8, 12)]:
        c.rect("mid_landmark", cx + wi - 1.3, gy - 120 - wh, 2.6, wh, "#DFB452", rx=0.6)
    # Billowing soft curling WHITE STEAM PLUMES drifting gently east into twilight!
    steam = [
        (cx - 4, gy - 140, 10, 0.46), (cx + 4, gy - 146, 13, 0.42),
        (cx + 13, gy - 154, 16, 0.34), (cx + 25, gy - 163, 19, 0.25),
        (cx + 39, gy - 172, 23, 0.16), (cx + 55, gy - 181, 26, 0.10),
    ]
    for sx_s, sy_s, sr_s, sa_s in steam:
        c.ellipse("mid_landmark", sx_s, sy_s, sr_s, sr_s * 0.62, "#F6F0EC", a=sa_s)
        c.ellipse("lit_night", sx_s, sy_s, sr_s * 0.9, sr_s * 0.55, "#FFE8C2", a=sa_s * 0.55)
    c.glow_halo(cx, gy - 106, 36, "#FFE6A8", "#E88E38", 0.46)


def _draw_victorian_brick_warehouses(c: PlaceSceneCanvas) -> None:
    """Late-Victorian Water Street red-brick heritage buildings & Flatiron Europe Hotel!"""
    gy = c.ground_y
    blocks = [
        (-4, 114, 134, "#A65042", "#2F584A"),
        (108, 116, 122, "#B8664C", "#7E2E36"),
        (222, 108, 112, "#C47858", "#2B4E58"),
        (628, 112, 116, "#BA684E", "#7E2E36"),
        (738, 116, 132, "#A44E40", "#2F584A"),
        (852, 112, 122, "#C27256", "#345C4E"),
    ]
    for idx, (hx, hw, hh, brick, awning_col) in enumerate(blocks):
        hy = gy - hh
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, brick, mix(brick, "#381E20", 0.34)))
        # Aged terracotta brick tonal courses (lineless gouache!)
        for r_i in range(11):
            for k_i in range(4):
                c.rect("mid_architecture", hx + 6 + ((r_i * 23 + k_i * 17 + idx * 7) % max(10, hw - 22)), hy + 16 + r_i * 9.5, 11, 3.2, mix(brick, "#FFE2C8", 0.20) if (r_i + k_i) % 2 == 0 else mix(brick, "#3E1B1A", 0.18), a=0.34, rx=0.4)
        # Carved sandstone Victorian dentil cornice
        c.cornice_dentils("mid_architecture", hx - 2, hy - 3, hw + 4, 8.2, "#DFD6C6", "#F6EFE2", "#2B1E1E")
        # Arched cream-sandstone trimmed Victorian loft windows
        for wy in (hy + 22, hy + 56):
            for wx in (hx + 16, hx + hw - 40):
                c.rect("mid_architecture", wx - 2.5, wy - 4, 29, 28, "#E4DBD0", rx=6.0)
                c.rect("mid_architecture", wx, wy, 24, 24, "#3A404A", rx=4.5)
                c.rect("lit_night", wx + 1, wy + 1, 22, 22, grad=rad_grad(wx + 12, wy + 12, 15, "#FFF4C4", "#E69238", 0.96, 0.78), rx=4.0)
                c.rect("mid_architecture", wx + 11.4, wy, 1.2, 24, "#EAE2D4", a=0.72)
                c.rect("lit_night", wx + 11.4, wy, 1.2, 24, "#342824", a=0.76)
                c.rect("lit_night", wx + 1, wy + 11.5, 22, 1.0, "#342824", a=0.70)
        # Ground-floor dark iron storefront + striped café awning + glowing door
        c.scalloped_awning("mid_architecture", hx + 12, gy - 42, hw - 24, 7.6, 6, awning_col, "#FAF4E8")
        c.rect("mid_architecture", hx + 16, gy - 34, hw - 32, 34, "#242228")
        c.rect("lit_night", hx + 20, gy - 32, hw - 40, 26, grad=rad_grad(hx + hw * 0.5, gy - 19, hw * 0.4, "#FFEEC0", "#D87A34", 0.88, 0.62))
        c.rect("lit_night", hx + hw * 0.5 - 0.8, gy - 32, 1.6, 26, "#2A2426", a=0.76)
        # Hanging iron heritage blade sign & brick chimneys on corner warehouses
        if idx in (0, 4):
            c.rect("mid_architecture", hx + 16, hy - 18, 12, 16, "#8A4236")
            c.rect("mid_architecture", hx + 14, hy - 20, 16, 2.8, "#DFD6C6")
        if idx in (2, 3):
            sx_b = hx + hw - 4 if idx == 2 else hx - 12
            c.rect("mid_architecture", sx_b, gy - 54, 14, 1.8, "#2A2428")
            c.rect("mid_architecture", sx_b + 2, gy - 52, 10, 9.0, "#384A44", rx=1.0)

    # Charming overhead catenary festoon café bulbs flanking Steam Clock plaza!
    for sx0, sx1, sy, sag in [(328, 462, gy - 84, 18), (494, 630, gy - 84, 18)]:
        c.path("near_street", f"M{_r(sx0)},{_r(sy)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag)},{_r(sx1)},{_r(sy)}L{_r(sx1)},{_r(sy + 1.4)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag + 1.4)},{_r(sx0)},{_r(sy + 1.4)}Z", fill="#2A2428", a=0.78)
        for bi in range(1, 7):
            t = bi / 7.0
            bx_f, by_f = sx0 + (sx1 - sx0) * t, sy + sag * 0.5 * (4.0 * t * (1.0 - t))
            c.ellipse("near_street", bx_f, by_f + 2.6, 2.3, 2.7, "#FAF2D6")
            c.glow_halo(bx_f, by_f + 2.6, 10, "#FFE8A8", "#E89638", 0.56)
            c.ellipse("lit_night", bx_f, by_f + 2.6, 2.3, 2.7, "#FFF8DC", a=0.98)


def _draw_water_street_cobbles_and_lamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Raised sandstone sidewalk apron + rain-kissed Water Street cobblestones!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 24, grad=lin_grad(0, gy, 0, gy + 24, "#C6BEB2", "#928A80"))
    c.rect("ground_surface", 0, gy + 23, PLACE_VB_W, 3.8, "#5C5652")
    c.rect("ground_surface", 0, gy + 26.8, PLACE_VB_W, gh - 26.8, grad=lin_grad(0, gy + 26.8, 0, 320, "#6E6866", "#3E3A40"))
    # Grounding contact shadow bands under brick warehouses
    c.rect("ground_surface", 0, gy, 330, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#241C1E", "#382C30", 0.32, 0.0))
    c.rect("ground_surface", 628, gy, 336, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#241C1E", "#382C30", 0.32, 0.0))
    # Varied irregular hand-laid cobblestone facets shimmering softly in rain!
    for i in range(135):
        cx_c = (i * 181 + 17) % 944 + 8
        cy_c = gy + 29 + ((i * 31 + 9) % 56)
        col_c = ["#8C8684", "#5C565A", "#A69E9A", "#4A464C", "#787274"][i % 5]
        c.rect("ground_surface", cx_c, cy_c, 11.0 + (i % 4) * 3.2, 4.4 + (i % 3) * 1.2, col_c, rx=1.6, a=0.46)
    # Soft vertical twilight lamp & clock reflections on damp cobblestones
    for rx_l in (154, 344, 478, 612, 804):
        c.rect("lit_night", rx_l - 8, gy + 30, 16, 42, grad=lin_grad(rx_l, gy + 30, rx_l, gy + 72, "#FFE09E", "#E88E38", 0.24, 0.0))

    # Vintage forest-green cast-iron triple-globe Gastown streetlamps!
    for lx in (338, 618):
        c.rect("near_street", lx - 2.4, gy - 72, 4.8, 74, "#28443C")
        c.rect("near_street", lx - 11, gy - 66, 22, 2.2, "#28443C")
        for ox, oy in [(-10, -69), (0, -76), (10, -69)]:
            c.ellipse("near_street", lx + ox, gy + oy, 4.2, 4.6, "#FAF4DE")
            c.glow_halo(lx + ox, gy + oy, 18, "#FFE8A8", "#E89638", 0.56)
            c.ellipse("lit_night", lx + ox, gy + oy, 3.8, 4.2, "#FFF8DC", a=0.98)

    # Charming Maple Tree Square broad autumn maple cleanly clear of triple-globe lamp!
    bx, by = 556.0, gy + 2.0
    c.rect("near_street", bx - 2.8, by - 72, 5.6, 74, "#4A362C")
    for ox, oy, sx_c, sy_c, col in [(0, -74, 58, 36, "#7A2A24"), (-16, -82, 46, 28, "#BA4830"), (14, -84, 38, 24, "#E68236")]:
        pts = [(bx + ox + math.cos((i / 7.0) * math.tau) * sx_c * 0.5 * (0.86 + 0.16 * math.sin(i * 2.1 + 3)), by + oy + math.sin((i / 7.0) * math.tau) * sy_c * 0.5 * (0.84 + 0.16 * math.cos(i * 1.9 + 3))) for i in range(7)]
        parts = [f"M{_r(pts[0][0])},{_r(pts[0][1])}"]
        for i in range(7):
            p0, p1 = pts[i], pts[(i + 1) % 7]
            mx, my = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5
            dist = max(1.0, math.hypot(mx - (bx + ox), my - (by + oy)))
            parts.append(f"Q{_r(mx + (mx - bx - ox) / dist * 5.8)},{_r(my + (my - by - oy) / dist * 5.8)},{_r(p1[0])},{_r(p1[1])}")
        c.path("near_street", "".join(parts) + "Z", fill=col)

    # Naturally scattered damp autumn leaves on sidewalk
    for i in range(32):
        lx_l = (i * 197 + 23) % 940 + 10
        ly_l = gy + 3 + ((i * 13 + 5) % 19)
        c.ellipse("ground_surface", lx_l, ly_l, 2.3, 1.2, ["#C84232", "#E68A32", "#F2BE46"][i % 3], a=0.80)


def build_gastown() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/vancouver/gastown",
        name="Gastown",
        subtitle="Water Street · Steam Clock, Victorian Brick Warehouses, Maple Tree Square & Cobbles",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_backdrop(c)
    _draw_steam_clock(c)
    _draw_victorian_brick_warehouses(c)
    _draw_water_street_cobbles_and_lamps(c)
    return c.to_scene_dict()
