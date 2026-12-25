"""#001 NYC · Brooklyn · Williamsburg — Museum-Grade Lineless Gouache Scene.

Monument Valley x Studio Ghibli x New Yorker Cover editorial craft:
  - Sky haze: golden-peach/lavender layered cloud wisps & horizon bounce
  - Far Manhattan skyline: 22+ varied towers across 2 depth planes, faceted 1WTC glass prism +
    spire, Empire State Building silhouette, gold sunset rim-lights & clustered twilight windows
  - East River: shimmering multi-band water gradient, broken vertical reflections of 1WTC & towers,
    tapered wave slivers, and a charming NYC Ferry gliding across with a soft cream V-wake
  - Williamsburg Bridge (star landmark): twin silver-steel structural towers with portal cross-beams
    & X-bracing lattice bays, double-deck roadway + elevated J/M/Z subway viaduct with a gliding
    silver subway train silhouette, sweeping parabolic main cables + vertical suspender hangers
  - Waterfront & Bedford/Berry Street architecture: Domino Sugar red-brick refinery with smokestack,
    arched multi-pane factory windows, weathered brick tonal patches & rooftop Domino sign bars;
    adjacent Bedford/Berry brick lofts with zig-zag black-iron fire escapes, balconies & ladders,
    classic Brooklyn conical cedar rooftop water towers on crisscrossed steel trestles, warm
    geometric brick mural, and string-lit rooftop terrace
  - Domino Park & Street Life: specialty coffee shop & vinyl record storefront with striped awnings,
    pastry/LP bay glows, A-frame chalkboard & bistro tables; Domino Park weathered cedar railing &
    teal/rust gantry crane accent; lush multi-lobed London plane trees with iron tree guards & dappled
    ground shadows; parked commuter bicycles, wooden slat benches & dark-green NYC streetlamps
  - Tactile ground: irregular hand-laid granite & warm weathered paver promenade slabs, fallen
    autumn leaves, tree-shadow pools, and warm amber/lavender twilight puddle bounce
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_haze(c: PlaceSceneCanvas) -> None:
    # Warm sunset horizon glow bouncing behind Lower Manhattan & East River
    c.rect(
        "sky_haze",
        0,
        104,
        PLACE_VB_W,
        108,
        grad=lin_grad(0, 104, 0, 206, "#F8B692", "#FDE0B8", 0.0, 0.56),
    )
    c.ellipse(
        "sky_haze",
        286,
        162,
        240,
        70,
        grad=rad_grad(286, 162, 240, "#FFE4B6", "#F09B86", 0.42, 0.0),
    )
    # Hand-sculpted wispy layered cloud streaks (cream undersides + lavender tops)
    c.cloud_wisp(158, 62, 198, 22, "#D2B8CC", "#FDE2C4", 0.56)
    c.cloud_wisp(442, 46, 232, 24, "#C6B0CA", "#FCD8B6", 0.52)
    c.cloud_wisp(730, 74, 210, 20, "#CEB4CA", "#FAD6B4", 0.48)
    c.cloud_wisp(868, 42, 134, 15, "#C4AEC8", "#F7CFAF", 0.42)
    # Graceful distant East River gulls catching sunset light
    for gx, gy, gs in [(408, 62, 1.0), (424, 54, 0.78), (642, 82, 0.85)]:
        c.path(
            "sky_haze",
            f"M{gx - 7 * gs},{gy}Q{gx - 3.5 * gs},{gy - 4 * gs},{gx},{gy - 0.5 * gs}Q{gx + 3.5 * gs},{gy - 4 * gs},{gx + 7 * gs},{gy}Q{gx + 3 * gs},{gy - 2 * gs},{gx},{gy + 1.2 * gs}Q{gx - 3 * gs},{gy - 2 * gs},{gx - 7 * gs},{gy}Z",
            fill="#4F445C",
            a=0.58,
        )


def _draw_far_manhattan(c: PlaceSceneCanvas) -> None:
    river_top = 180.0
    # Plane 1: Far misty blue-violet skyline (14 towers creating dense Manhattan massing)
    far_towers = [
        (0, 34, 52), (32, 28, 78), (58, 36, 62), (90, 26, 94), (114, 34, 68),
        (146, 30, 88), (196, 36, 74), (242, 30, 92), (298, 38, 66), (344, 32, 104),
        (386, 40, 72), (434, 30, 84), (484, 38, 70), (540, 34, 96), (602, 42, 68),
        (652, 32, 82), (710, 38, 74), (776, 34, 88), (836, 44, 62), (900, 38, 76),
    ]
    for tx, tw, th in far_towers:
        c.rect(
            "far_horizon",
            tx,
            river_top - th,
            tw + 1.5,
            th + 2,
            grad=lin_grad(tx, river_top - th, tx + tw, river_top, "#6E6D96", "#4B486E"),
            a=0.78,
        )

    # Plane 2: Nearer crisp indigo-slate Manhattan towers with sunset gold left rim-light
    near_towers = [
        (18, 28, 64, True), (54, 24, 86, False), (84, 32, 72, True),
        (124, 26, 104, False), (156, 34, 68, False), (222, 32, 78, True),
        (264, 28, 92, False), (322, 30, 74, True), (366, 28, 88, False),
        (408, 36, 62, False), (456, 28, 96, True), (504, 34, 72, False),
        (566, 30, 84, True), (628, 28, 70, False), (676, 34, 90, True),
    ]
    for idx, (tx, tw, th, stepped) in enumerate(near_towers):
        c.rect(
            "far_horizon",
            tx,
            river_top - th,
            tw,
            th + 2,
            grad=lin_grad(tx, river_top - th, tx + tw, river_top, "#474A72", "#313252"),
        )
        # Warm golden sunset rim-light catching left edge
        c.rect("far_horizon", tx, river_top - th, 2.2, th, "#F8BE8C", a=0.45)
        if stepped:
            c.rect("far_horizon", tx + 4, river_top - th - 10, tw - 8, 11, "#43466E")
            c.rect("far_horizon", tx + 8, river_top - th - 17, tw - 16, 8, "#4E4D78")
        # Crisp twilight lit office-window bands (clustered, never random dots!)
        rows = int((th - 18) // 11)
        for r in range(rows):
            if (r + idx) % 3 == 0:
                continue
            wy = river_top - th + 10 + r * 11
            if idx % 2 == 0:
                c.rect("lit_night", tx + 4, wy, tw - 8, 2.6, "#FFE0A0", a=0.72)
            else:
                for col in range(max(1, int((tw - 8) // 7))):
                    if (r + col + idx) % 3 == 1:
                        continue
                    c.rect("lit_night", tx + 4 + col * 7, wy, 4.0, 3.2, "#FFD88E", a=0.82)

    # ICONIC ONE WORLD TRADE CENTER (faceted sunlit/shaded glass prism + spire!)
    wtc = 286.0
    c.poly("far_horizon", [(wtc - 15, river_top), (wtc - 9, 60), (wtc + 9, 60), (wtc + 15, river_top)], "#52668E")
    c.poly("far_horizon", [(wtc - 15, river_top), (wtc - 9, 60), (wtc + 1, 60), (wtc + 3, river_top)], "#98BCE0")
    c.poly("far_horizon", [(wtc + 1, 60), (wtc + 9, 60), (wtc + 15, river_top), (wtc + 3, river_top)], "#3F5074")
    c.poly("far_horizon", [(wtc - 15, river_top), (wtc - 9, 60), (wtc - 7, 60), (wtc - 12, river_top)], "#FDE0B6", a=0.65)
    # 1WTC Spire & ruby aviation beacon
    c.rect("far_horizon", wtc - 2.5, 52, 5.0, 9, "#D8E4EE")
    c.rect("far_horizon", wtc - 1.1, 20, 2.2, 34, "#ECEFF6")
    c.ellipse("far_horizon", wtc, 19, 2.4, 2.4, "#FF5B4D")
    c.glow_halo(wtc, 19, 14, "#FF7868", "#FF3B30", 0.90)
    c.glow_halo(wtc, 56, 20, "#FFF2C8", "#8FC4F0", 0.50)

    # Distant EMPIRE STATE BUILDING silhouette further right (adds instant NYC recognition!)
    esb = 524.0
    for tw, th in [(26, 62), (20, 84), (14, 102), (9, 114), (5, 124)]:
        c.rect("far_horizon", esb - tw * 0.5, river_top - th, tw, th, "#43466E")
        c.rect("far_horizon", esb - tw * 0.5, river_top - th, tw * 0.35, th, "#6B6790")
    c.rect("far_horizon", esb - 0.9, river_top - 144, 1.8, 22, "#EAE0D0")
    c.glow_halo(esb, river_top - 126, 18, "#FFE6A4", "#F6A858", 0.72)

    # Soft riverside mist cushion separating distant Manhattan from the East River
    c.rect(
        "far_horizon",
        0,
        158,
        PLACE_VB_W,
        24,
        grad=lin_grad(0, 158, 0, 182, "#F6C9A6", "#F6C9A6", 0.0, 0.28),
    )


def _draw_east_river(c: PlaceSceneCanvas) -> None:
    ry = 179.0
    rh = 54.0
    # Rich multi-band river water gradient
    c.rect(
        "mid_water",
        0,
        ry,
        PLACE_VB_W,
        rh,
        grad=lin_grad(0, ry, 0, ry + rh, "#5D87AE", "#2C4B6C"),
    )
    # Warm golden sunset reflection ribbon near the horizon
    c.rect(
        "mid_water",
        110,
        ry,
        440,
        22,
        grad=lin_grad(0, ry, 0, ry + 22, "#F8C294", "#5D87AE", 0.42, 0.0),
    )
    # Broken vertical shimmer reflection of One World Trade Center!
    for i, rw in enumerate([22, 18, 26, 15, 20, 13, 18]):
        c.rect("mid_water", 286 - rw * 0.5 + (i % 3 - 1) * 3, ry + 4 + i * 6.5, rw, 3.0, "#FFE2B2", a=0.38 - i * 0.03)
    # Soft night-lit broken tower reflections + ruby bridge beacon shimmer on East River!
    for rx in [124, 158, 224, 266, 326, 368, 458, 524, 568, 678]:
        for k in range(3):
            c.rect(
                "lit_night",
                rx + (k % 2) * 3,
                ry + 6 + k * 9.5,
                10 - k * 2,
                2.5,
                "#FFD896",
                a=0.45 - k * 0.10,
            )
    for btx in (344.0, 594.0):
        for k, rw in enumerate([11.0, 8.0, 5.5]):
            c.ellipse("lit_night", btx, ry + 26 + k * 8.5, rw, 1.5, "#FF7868", a=0.42 - k * 0.10)
    # Tapered horizontal wave highlight slivers (zero wireframes!)
    waves = [
        (46, 190, 32), (168, 196, 42), (344, 192, 38), (484, 200, 44),
        (596, 191, 34), (702, 202, 46), (220, 212, 30), (392, 216, 40),
        (618, 214, 32), (760, 194, 28), (104, 208, 36), (528, 220, 34),
    ]
    for wx, wy, ww in waves:
        c.ellipse("mid_water", wx, wy, ww * 0.5, 1.3, "#DCEEF8", a=0.42)

    # Charming tiny NYC FERRY gliding across the East River with feathered foam wake!
    fx, fy = 458.0, 201.0
    for wi, (ox, oy, rx, ry, al) in enumerate([
        (-28, 7.5, 16, 1.8, 0.42),
        (-48, 9.5, 22, 2.2, 0.30),
        (-70, 11.2, 18, 1.8, 0.18),
        (-36, 4.8, 12, 1.3, 0.28),
    ]):
        c.ellipse("mid_water", fx + ox, fy + oy, rx, ry, "#EFF7FC", a=al)
    c.poly("mid_water", [(fx - 20, fy + 3), (fx + 22, fy + 3), (fx + 18, fy + 8), (fx - 18, fy + 8)], "#2E4056")
    c.rect("mid_water", fx - 16, fy - 4, 31, 7.5, "#F6F1E8", rx=1.8)
    c.rect("mid_water", fx - 12, fy - 9, 21, 5.5, "#EAE3D8", rx=1.2)
    # Ferry wheelhouse window band & tiny mast
    c.rect("mid_water", fx + 2, fy - 7.8, 5.5, 2.6, "#3C566E")
    c.rect("mid_water", fx + 1.0, fy - 14.5, 1.0, 6.0, "#46586C")
    c.rect("mid_water", fx - 16, fy + 0.5, 31, 1.8, "#E06D4F")  # orange ferry stripe
    c.rect("lit_night", fx - 13, fy - 2.5, 24, 2.4, "#FFE4A4", a=0.92)
    c.rect("lit_night", fx - 9, fy - 7.5, 15, 2.0, "#FFE4A4", a=0.88)
    # Tiny distant sailboat far right across East River for crisp scale
    sx, sy = 648.0, 193.0
    c.poly("mid_water", [(sx - 6, sy + 2), (sx + 7, sy + 2), (sx + 4, sy + 4.5), (sx - 4, sy + 4.5)], "#3A4E62")
    c.poly("mid_water", [(sx, sy + 1.5), (sx, sy - 11), (sx + 5.8, sy + 1.5)], "#F8F2E8", a=0.90)
    c.poly("mid_water", [(sx - 1.2, sy + 1.5), (sx - 1.2, sy - 7.5), (sx - 5.0, sy + 1.5)], "#E6DCD0", a=0.78)


def _draw_williamsburg_bridge(c: PlaceSceneCanvas) -> None:
    """Star landmark: unmistakable twin silver-steel lattice towers, cables, suspenders & train!"""
    steel_dark = "#4D556E"
    steel_mid = "#6D7692"
    steel_hi = "#A4ACC4"
    x0, x1 = 186.0, 748.0
    t1, t2 = 344.0, 594.0
    deck_y = 178.0
    top_y = 66.0

    # Parabolic suspension main cables (dual upper/lower silhouettes for authentic thickness!)
    c.cable_quad("mid_landmark", x0, deck_y - 2, (x0 + t1) * 0.5 + 16, deck_y - 28, t1, top_y + 4, 2.4, steel_hi, steps=14)
    c.cable_quad("mid_landmark", t1, top_y + 4, (t1 + t2) * 0.5, deck_y - 18, t2, top_y + 4, 2.6, steel_hi, steps=22)
    c.cable_quad("mid_landmark", t2, top_y + 4, (t2 + x1) * 0.5 - 16, deck_y - 28, x1, deck_y - 2, 2.4, steel_hi, steps=14)
    # Faint secondary shadow cable
    c.cable_quad("mid_landmark", t1, top_y + 10, (t1 + t2) * 0.5, deck_y - 12, t2, top_y + 10, 1.3, steel_dark, steps=20, a=0.72)

    # Vertical suspender hangers along main span & back spans
    for i in range(1, 24):
        u = i / 24.0
        hx = t1 + (t2 - t1) * u
        mt = 1.0 - u
        hy = mt * mt * (top_y + 4) + 2 * mt * u * (deck_y - 18) + u * u * (top_y + 4)
        c.rect("mid_landmark", hx - 0.45, hy, 0.9, max(2.0, deck_y - 4 - hy), "#B8C0D6", a=0.72)
    for i in range(1, 8):
        u = i / 8.0
        hx_l = x0 + (t1 - x0) * u
        mt = 1.0 - u
        hy_l = mt * mt * (deck_y - 2) + 2 * mt * u * (deck_y - 28) + u * u * (top_y + 4)
        c.rect("mid_landmark", hx_l - 0.4, hy_l, 0.8, max(2.0, deck_y - 4 - hy_l), "#A8B0C8", a=0.60)
        hx_r = t2 + (x1 - t2) * u
        hy_r = mt * mt * (top_y + 4) + 2 * mt * u * (deck_y - 28) + u * u * (deck_y - 2)
        c.rect("mid_landmark", hx_r - 0.4, hy_r, 0.8, max(2.0, deck_y - 4 - hy_r), "#A8B0C8", a=0.60)

    # Twin structural silver-steel towers with tiered portal cross-beams & X-bracing bays
    for tx in (t1, t2):
        # Concrete pier base rising out of East River
        c.rect("mid_landmark", tx - 18, deck_y + 4, 36, 16, "#5C5B6A", rx=1.5)
        c.rect("mid_landmark", tx - 18, deck_y + 4, 10, 16, "#868292")
        # Twin tapering steel tower legs
        c.poly("mid_landmark", [(tx - 15, deck_y + 5), (tx - 12, top_y), (tx - 6.5, top_y), (tx - 8.5, deck_y + 5)], steel_dark)
        c.poly("mid_landmark", [(tx + 8.5, deck_y + 5), (tx + 6.5, top_y), (tx + 12, top_y), (tx + 15, deck_y + 5)], steel_dark)
        # Sunlit left edge highlight on tower legs
        c.rect("mid_landmark", tx - 12, top_y, 2.2, deck_y - top_y, steel_hi, a=0.80)
        c.rect("mid_landmark", tx + 6.5, top_y, 1.8, deck_y - top_y, steel_hi, a=0.65)
        # Portal crown cap & 5 tiered X-bracing bays
        c.rect("mid_landmark", tx - 15.5, top_y - 4.5, 31, 6.5, steel_mid, rx=1.2)
        c.rect("mid_landmark", tx - 15.5, top_y - 4.5, 11, 2.8, "#C6CEDE")
        bays = [top_y + 4, top_y + 24, top_y + 46, top_y + 68, top_y + 90]
        for b_i, by in enumerate(bays):
            bh = 20.0 if b_i < 4 else 18.0
            c.rect("mid_landmark", tx - 11.5, by, 23, 2.6, steel_mid)
            c.beam("mid_landmark", tx - 10.5, by + 2, tx + 10.5, by + bh, 1.4, steel_hi, 0.78)
            c.beam("mid_landmark", tx + 10.5, by + 2, tx - 10.5, by + bh, 1.4, steel_mid, 0.78)
        # Iconic twin ruby tower-top aviation beacons
        c.ellipse("mid_landmark", tx - 11, top_y - 6.5, 2.2, 2.2, "#FF584A")
        c.ellipse("mid_landmark", tx + 11, top_y - 6.5, 2.2, 2.2, "#FF584A")
        c.glow_halo(tx - 11, top_y - 6.5, 11, "#FF7868", "#FF3024", 0.90)
        c.glow_halo(tx + 11, top_y - 6.5, 11, "#FF7868", "#FF3024", 0.90)

    # Cantilevered double-deck truss roadway + elevated J/M/Z subway viaduct
    c.rect("mid_landmark", x0 - 4, deck_y - 6, (x1 - x0) + 8, 9.5, steel_dark)
    c.rect("mid_landmark", x0 - 4, deck_y - 6, (x1 - x0) + 8, 2.2, steel_hi, a=0.72)
    # Truss diamond web along deck
    tx_d = x0 + 6
    while tx_d < x1 - 12:
        c.beam("mid_landmark", tx_d, deck_y - 5, tx_d + 10, deck_y + 2, 0.95, steel_mid, 0.68)
        c.beam("mid_landmark", tx_d + 10, deck_y - 5, tx_d, deck_y + 2, 0.95, steel_mid, 0.68)
        tx_d += 14.0

    # Cute sunlit silver J/M/Z subway train silhouette gliding across the span!
    tr_x = 468.0
    for car in range(4):
        cx = tr_x + car * 18.0
        c.rect("mid_landmark", cx, deck_y - 10.5, 16.0, 5.2, "#DCE4EE", rx=1.0)
        c.rect("lit_night", cx + 2, deck_y - 9.0, 12.0, 2.2, "#FFF2BE", a=0.95)
    # Warm golden necklace of bridge deck lights at twilight
    lx = x0 + 10
    while lx < x1 - 8:
        c.ellipse("lit_night", lx, deck_y - 5.5, 1.8, 1.8, "#FFF4CE", a=0.92)
        c.glow_halo(lx, deck_y - 5.5, 6.5, "#FFE090", "#E88E38", 0.52)
        lx += 22.0


def _draw_water_tower(c: PlaceSceneCanvas, cx: float, roof_y: float, scale: float = 1.0) -> None:
    """Classic Brooklyn conical cedar wooden rooftop water tower on crisscrossed steel trestle."""
    s = scale
    # Steel trestle frame
    c.beam("mid_architecture", cx - 10 * s, roof_y, cx - 7 * s, roof_y - 17 * s, 1.7 * s, "#3A3138")
    c.beam("mid_architecture", cx + 10 * s, roof_y, cx + 7 * s, roof_y - 17 * s, 1.7 * s, "#3A3138")
    c.beam("mid_architecture", cx - 8.5 * s, roof_y - 5 * s, cx + 8 * s, roof_y - 14 * s, 1.0 * s, "#4C4048")
    c.beam("mid_architecture", cx + 8.5 * s, roof_y - 5 * s, cx - 8 * s, roof_y - 14 * s, 1.0 * s, "#4C4048")
    c.rect("mid_architecture", cx - 10.5 * s, roof_y - 18.5 * s, 21 * s, 2.5 * s, "#46383E")
    # Cylindrical cedar stave barrel with sunlit left gradient + iron hoops
    c.rect(
        "mid_architecture",
        cx - 10 * s,
        roof_y - 38 * s,
        20 * s,
        20 * s,
        grad=lin_grad(cx - 10 * s, roof_y - 38 * s, cx + 10 * s, roof_y - 38 * s, "#C29268", "#7B543C"),
    )
    for hy in (34.5, 29.0, 23.0):
        c.rect("mid_architecture", cx - 10.2 * s, roof_y - hy * s, 20.4 * s, 1.3 * s, "#3D3238", a=0.85)
    # Conical dark-slate roof + tiny finial
    c.poly(
        "mid_architecture",
        [(cx - 12.2 * s, roof_y - 38 * s), (cx, roof_y - 50 * s), (cx + 12.2 * s, roof_y - 38 * s)],
        "#4E4550",
    )
    c.poly(
        "mid_architecture",
        [(cx - 12.2 * s, roof_y - 38 * s), (cx, roof_y - 50 * s), (cx - 1.5 * s, roof_y - 38 * s)],
        "#786B76",
    )
    c.rect("mid_architecture", cx - 0.8 * s, roof_y - 54 * s, 1.6 * s, 5 * s, "#3E343C")


def _draw_fire_escape(c: PlaceSceneCanvas, x: float, top_y: float, floors: int, w: float, step_h: float) -> None:
    """Black-iron zig-zag Williamsburg fire escape with balconies, railings & inclined ladders."""
    iron = "#2A2430"
    for f in range(floors):
        fy = top_y + f * step_h
        # Balcony slab + picket railing
        c.rect("mid_architecture", x, fy, w, 3.0, iron)
        c.rect("mid_architecture", x, fy - 7.5, w, 1.6, iron)
        px = x + 3
        while px < x + w - 2:
            c.rect("mid_architecture", px, fy - 7.5, 1.2, 7.8, iron)
            px += 6.5
        if f < floors - 1:
            if f % 2 == 0:
                c.beam("mid_architecture", x + w - 8, fy + 2, x + 10, fy + step_h - 4, 1.7, iron)
                c.beam("mid_architecture", x + w - 4, fy + 2, x + 14, fy + step_h - 4, 1.2, "#463D4A")
            else:
                c.beam("mid_architecture", x + 10, fy + 2, x + w - 8, fy + step_h - 4, 1.7, iron)
                c.beam("mid_architecture", x + 14, fy + 2, x + w - 4, fy + step_h - 4, 1.2, "#463D4A")


def _draw_waterfront_architecture(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== LEFT: DOMINO SUGAR RED-BRICK REFINERY + SMOKESTACK + ROOFTOP SIGN FRAME =====
    # Tall brick smokestack behind refinery
    c.poly("mid_architecture", [(34, gy - 118), (40, gy - 192), (54, gy - 192), (60, gy - 118)], "#8E4B3E")
    c.poly("mid_architecture", [(34, gy - 118), (40, gy - 192), (46, gy - 192), (42, gy - 118)], "#B86652")
    c.rect("mid_architecture", 38, gy - 195, 18, 5, "#60332D", rx=1.0)
    # Soft curling cream smoke wisp from smokestack
    c.ellipse("sky_haze", 54, gy - 202, 10, 5.5, "#F6E8DE", a=0.45)
    c.ellipse("sky_haze", 68, gy - 210, 14, 6.5, "#F6E8DE", a=0.30)

    # Main Domino Refinery red-brick block (x=0..186)
    c.rect(
        "mid_architecture",
        -4,
        gy - 134,
        190,
        134,
        grad=lin_grad(0, gy - 134, 186, gy, "#B45B47", "#7E3A32"),
    )
    # Subtle weathered lineless brick tonal patches (real masonry feel without wireframe lines!)
    for px, py, pw, ph, col in [
        (12, gy - 120, 26, 7, "#C86F58"), (52, gy - 102, 22, 6, "#8F4338"),
        (110, gy - 124, 30, 7, "#C46B54"), (144, gy - 88, 24, 6, "#96463B"),
        (28, gy - 68, 28, 7, "#C26952"), (88, gy - 72, 22, 6, "#8A4036"),
    ]:
        c.rect("mid_architecture", px, py, pw, ph, col, a=0.52, rx=1.0)
    # Ornate stepped terracotta cornice & stone beltcourse
    c.rect("mid_architecture", -4, gy - 140, 194, 8, "#6E342D")
    c.rect("mid_architecture", -4, gy - 142, 194, 2.5, "#D68A6E")
    c.rect("mid_architecture", -4, gy - 44, 190, 3.5, "#D6BCA2", a=0.72)

    # Iconic retro rooftop yellow/coral Domino Sugar sign trestle frame with abstract letter silhouettes!
    sy = gy - 166
    for sx in (68, 92, 116, 140):
        c.rect("mid_architecture", sx, sy, 2.2, 26, "#3C3238")
    c.rect("mid_architecture", 64, sy + 2, 82, 17, "#4A2C2E", rx=2.5)
    c.rect("mid_architecture", 68, sy + 5.0, 74, 11, "#F6C84C", rx=2.0)
    c.rect("lit_night", 68, sy + 5.0, 74, 11, "#FFE88E", rx=2.0, a=0.92)
    # Stylized vintage illuminated glyph strokes reading unmistakably as a retro rooftop sign
    for gx, gw, gh in [(74, 6.2, 7.2), (83, 5.6, 5.4), (92, 8.2, 5.4), (103, 3.0, 5.6), (109, 6.2, 5.4), (118, 5.8, 5.4), (127, 8.0, 6.6)]:
        gy_s = sy + 6.8 + (7.2 - gh) * 0.5
        c.rect("mid_architecture", gx, gy_s, gw, gh, "#6D3C22", rx=1.4, a=0.85)
        c.rect("lit_night", gx, gy_s, gw, gh, "#964E28", rx=1.4, a=0.85)
    c.glow_halo(105, sy + 10.5, 38, "#FFE280", "#E89238", 0.58)

    # Arched multi-pane industrial factory windows (crisp mullions PRESERVED at night!)
    for r in range(2):
        for col in range(5):
            wx = 12 + col * 34
            wy = gy - 122 + r * 38
            c.arch_win("mid_architecture", wx, wy, 20, 26, "#2F2B3B")
            if (r + col) % 3 != 1:
                c.arch_win("lit_night", wx + 1.5, wy + 1.5, 17, 23, "#FFD888", a=0.88)
                # Keep dark mullions crisply legible inside glowing twilight windows!
                c.rect("lit_night", wx + 9.2, wy + 1.0, 1.5, 24.5, "#3B2D32", a=0.92)
                c.rect("lit_night", wx + 1.0, wy + 14.0, 18.0, 1.4, "#3B2D32", a=0.92)
            else:
                c.arch_win("mid_architecture", wx + 1.5, wy + 1.5, 17, 23, "#6D88A8", a=0.45)
                c.poly("mid_architecture", [(wx + 2, wy + 18), (wx + 12, wy + 4), (wx + 16, wy + 4), (wx + 6, wy + 18)], "#D6E8F8", a=0.22)
            c.rect("mid_architecture", wx + 9.2, wy, 1.5, 26, "#3E3438")
            c.rect("mid_architecture", wx, wy + 14, 20, 1.4, "#3E3438")
            # Stone sill
            c.rect("mid_architecture", wx - 2, wy + 25.5, 24, 3.0, "#D4BFA6")

    # Classic Brooklyn cedar water tower perched atop Domino Refinery
    _draw_water_tower(c, 36, gy - 140, 0.94)
    # Sculpted black-iron zig-zag fire escape on right bay
    _draw_fire_escape(c, 128, gy - 102, 3, 44, 32)

    # Subtle warm geometric Williamsburg brick mural + tiny sidewalk planter accent
    c.rect("mid_architecture", 8, gy - 40, 44, 34, "#F2E2C8", rx=1.5)
    c.ellipse("mid_architecture", 30, gy - 20, 14, 14, "#E07254")
    c.poly("mid_architecture", [(12, gy - 10), (30, gy - 34), (48, gy - 10)], "#427D84", a=0.82)
    c.rect("mid_architecture", 8, gy - 40, 44, 34, "#8E4B3E", a=0.10, rx=1.5)  # weathered brick bleed
    c.rect("near_street", 46, gy - 9, 10, 9, "#A85E42", rx=1.0)
    c.foliage_crown("near_street", 51, gy - 14, 8.0, 5.8, "#345238", "#56804E", "#8EB46C")

    # ===== RIGHT: BEDFORD / BERRY RED-BRICK LOFTS + ROOFTOP STRING-LIGHT TERRACE =====
    # Taller weathered plum-brick loft (x=760..856)
    c.rect(
        "mid_architecture",
        760,
        gy - 146,
        96,
        146,
        grad=lin_grad(760, gy - 146, 856, gy, "#9C5446", "#6D3834"),
    )
    c.rect("mid_architecture", 756, gy - 152, 104, 7, "#562E2C")
    c.rect("mid_architecture", 756, gy - 154, 104, 2.2, "#D28A70")
    for r in range(3):
        for col in range(3):
            wx = 772 + col * 26
            wy = gy - 134 + r * 32
            c.rect("mid_architecture", wx, wy, 17, 22, "#2D2939", rx=1.5)
            if (r * 3 + col) % 4 != 2:
                c.rect("lit_night", wx + 1.5, wy + 1.5, 14, 19, "#FFDC94", rx=1.0, a=0.88)
                c.rect("lit_night", wx + 1.0, wy + 10.5, 15.0, 1.3, "#3D2E30", a=0.90)
            else:
                c.poly("mid_architecture", [(wx + 2, wy + 16), (wx + 11, wy + 3), (wx + 14, wy + 3), (wx + 5, wy + 16)], "#A8C6DC", a=0.22)
            c.rect("mid_architecture", wx, wy + 10.5, 17, 1.3, "#3E3236")
            c.rect("mid_architecture", wx - 1.5, wy + 21.5, 20, 2.6, "#CBB6A0")
    # Charming window-box flowers on two loft sills
    for wbx, wby in [(798, gy - 134 + 21.5), (824, gy - 102 + 21.5)]:
        c.rect("mid_architecture", wbx - 1.0, wby - 4.0, 19, 4.2, "#7C4C38", rx=0.8)
        for fx, fc in [(2, "#5E8654"), (6, "#E87A68"), (10, "#6E9A5C"), (14, "#F2B862")]:
            c.ellipse("mid_architecture", wbx + fx, wby - 5.6, 2.8, 2.4, fc)
    _draw_water_tower(c, 808, gy - 152, 1.06)
    _draw_fire_escape(c, 774, gy - 112, 3, 46, 32)

    # Warm ochre-brick corner loft with rooftop pergola, planters & glowing festoon string lights
    c.rect(
        "mid_architecture",
        854,
        gy - 118,
        112,
        118,
        grad=lin_grad(854, gy - 118, 964, gy, "#C97E58", "#8F543E"),
    )
    c.rect("mid_architecture", 852, gy - 123, 114, 6, "#663A2E")
    # Rooftop potted olive/grass planters
    for ppx in (872, 944):
        c.rect("mid_architecture", ppx - 5, gy - 131, 10, 8, "#A85E42", rx=1.0)
        c.foliage_crown("mid_architecture", ppx, gy - 136, 7.5, 5.2, "#38563C", "#5E8654", "#98BA72")
    # Rooftop string-light pergola posts & catenary warm bulbs!
    for px in (864, 908, 952):
        c.rect("mid_architecture", px, gy - 148, 3.0, 26, "#4A342C")
    c.cable_quad("mid_architecture", 865, gy - 146, 886, gy - 136, 909, gy - 146, 0.9, "#3E3034", steps=10)
    c.cable_quad("mid_architecture", 909, gy - 146, 930, gy - 136, 953, gy - 146, 0.9, "#3E3034", steps=10)
    for bx, by in [(876, gy - 141), (887, gy - 139), (898, gy - 141), (920, gy - 141), (931, gy - 139), (942, gy - 141)]:
        c.ellipse("lit_night", bx, by, 2.0, 2.0, "#FFF4CE")
        c.glow_halo(bx, by, 8.5, "#FFE088", "#E88E38", 0.65)
    # Corner loft upper windows with glass reflection sheen, sash bar & stone sills
    for r in range(2):
        for col in range(3):
            wx = 868 + col * 30
            wy = gy - 104 + r * 30
            c.rect("mid_architecture", wx, wy, 18, 21, "#2E2B3B", rx=1.4)
            if (r + col) % 2 == 0:
                c.rect("lit_night", wx + 1.5, wy + 1.5, 15, 18, "#FFE09E", rx=1.0, a=0.88)
                c.rect("lit_night", wx + 1.0, wy + 10.0, 16, 1.3, "#3D2E30", a=0.90)
            else:
                c.poly("mid_architecture", [(wx + 2, wy + 16), (wx + 12, wy + 3), (wx + 15, wy + 3), (wx + 5, wy + 16)], "#9AB8D0", a=0.26)
            c.rect("mid_architecture", wx, wy + 10.0, 18, 1.3, "#3E3236")
            c.rect("mid_architecture", wx - 1.5, wy + 20.5, 21, 2.6, "#D2BDA6")


def _draw_near_street_and_park(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== DOMINO PARK WATERFRONT RAILING & ICONIC TEAL GANTRY ACCENT =====
    # Iconic weathered industrial blue-teal Domino Park crane gantry frame peeking behind railing!
    gx = 610.0
    c.rect("near_street", gx, gy - 54, 4.5, 56, "#3C6E7C")
    c.rect("near_street", gx + 36, gy - 54, 4.5, 56, "#3C6E7C")
    c.rect("near_street", gx - 6, gy - 56, 52, 5.5, "#4E8896", rx=1.0)
    c.beam("near_street", gx + 2, gy - 50, gx + 38, gy - 26, 2.2, "#3C6E7C")
    c.beam("near_street", gx + 38, gy - 50, gx + 2, gy - 26, 2.2, "#3C6E7C")
    # Weathered cedar waterfront promenade railing across East River view (x=186..758)
    c.rect("near_street", 186, gy - 18, 572, 3.0, "#9E7854")
    c.rect("near_street", 186, gy - 10, 572, 1.8, "#6E5238")
    rx = 192.0
    while rx < 756.0:
        c.rect("near_street", rx, gy - 18, 2.2, 19, "#5E4836")
        rx += 22.0

    # ===== SPECIALTY COFFEE SHOP (LEFT, x=64..176) =====
    c.rect("near_street", 64, gy - 42, 112, 42, "#3B2F34")
    c.rect("near_street", 68, gy - 34, 42, 26, "#4A3A36", rx=2.0)
    c.rect("lit_night", 70, gy - 32, 38, 22, "#FFE09E", rx=1.5, a=0.92)
    # Tiny glowing pendant lamps & pastry tray silhouette inside café window!
    for plx in (80, 96):
        c.rect("near_street", plx - 0.5, gy - 32, 1.0, 8, "#3B2F34")
        c.ellipse("near_street", plx, gy - 23.5, 3.0, 1.8, "#F2B862")
    c.rect("near_street", 75, gy - 14, 28, 2.0, "#8C5A3C")
    for px in (78, 86, 94):
        c.ellipse("near_street", px, gy - 15.5, 2.6, 1.8, "#E6A85C")
    c.rect("near_street", 118, gy - 34, 24, 34, "#5A3C32", rx=1.5)  # Dutch coffee door
    c.rect("lit_night", 121, gy - 30, 18, 16, "#FFE2A6", rx=1.0, a=0.88)
    # Warm brass gooseneck wall sconce above café door + light spill on promenade
    c.rect("near_street", 129, gy - 50, 2.0, 4.0, "#C89B54")
    c.ellipse("near_street", 130, gy - 46, 3.6, 1.8, "#DFB86C")
    c.glow_halo(130, gy - 45, 18, "#FFE69E", "#E88E38", 0.72)
    c.poly("lit_night", [(68, gy + 2), (144, gy + 2), (168, gy + 28), (46, gy + 28)], grad=lin_grad(105, gy + 2, 105, gy + 28, "#FFD888", "#E88E38", 0.34, 0.0))
    # Striped scalloped terracotta-cream café awning with cast shadow
    c.rect("near_street", 60, gy - 38, 120, 4.0, "#2B1E24", a=0.35)
    for i in range(8):
        ax = 60 + i * 15
        col = "#D46A52" if i % 2 == 0 else "#F7EBDA"
        c.poly("near_street", [(ax, gy - 46), (ax + 15, gy - 46), (ax + 17, gy - 38), (ax - 2, gy - 38)], col)
        c.ellipse("near_street", ax + 7.5, gy - 38, 8.2, 3.8, col)
    # Chalkboard A-frame & cozy bistro table + wrought-iron chair outside café
    c.poly("near_street", [(156, gy), (160, gy - 14), (167, gy - 14), (169, gy)], "#363038")
    c.rect("near_street", 159.5, gy - 12, 6.2, 8.0, "#232028")
    c.rect("near_street", 160.8, gy - 9.5, 3.6, 0.9, "#EFE2CC", a=0.72)
    c.rect("near_street", 160.8, gy - 7.5, 2.8, 0.8, "#EFE2CC", a=0.60)
    c.rect("near_street", 184, gy - 11, 1.8, 12, "#383038")
    c.ellipse("near_street", 185, gy - 11, 8.5, 2.5, "#EFE2CC")
    # Tiny espresso cup & saucer + wrought-iron bistro chair
    c.rect("near_street", 183, gy - 14.5, 3.6, 2.8, "#F8F2EC", rx=0.6)
    c.rect("near_street", 174, gy - 14, 1.4, 14, "#342E36")
    c.rect("near_street", 174, gy - 6.5, 6.8, 1.4, "#342E36")
    c.rect("near_street", 179.4, gy - 6.5, 1.4, 6.5, "#342E36")

    # ===== VINYL RECORD STORE (RIGHT, x=854..956) =====
    c.rect("near_street", 854, gy - 42, 102, 42, "#2D3C46")
    c.rect("near_street", 862, gy - 34, 52, 24, "#3A4E5C", rx=2.0)
    c.rect("lit_night", 864, gy - 32, 48, 20, "#FFD88E", rx=1.5, a=0.90)
    # Miniature vinyl record disc silhouette in window + hanging blade sign + night spill!
    c.ellipse("near_street", 888, gy - 22, 7.5, 7.5, "#1E1B24")
    c.ellipse("near_street", 888, gy - 22, 2.6, 2.6, "#E06A4E")
    c.rect("near_street", 844, gy - 56, 12, 1.8, "#2C3842")
    c.ellipse("near_street", 846, gy - 49, 5.2, 5.2, "#1E2832")
    c.ellipse("near_street", 846, gy - 49, 1.9, 1.9, "#E86E50")
    c.poly("lit_night", [(858, gy + 2), (924, gy + 2), (944, gy + 26), (842, gy + 26)], grad=lin_grad(892, gy + 2, 892, gy + 26, "#FFD888", "#E88E38", 0.32, 0.0))
    for i in range(6):
        ax = 852 + i * 17.5
        col = "#4E7890" if i % 2 == 0 else "#F4E8D4"
        c.poly("near_street", [(ax, gy - 45), (ax + 17.5, gy - 45), (ax + 19, gy - 38), (ax - 1.5, gy - 38)], col)
        c.ellipse("near_street", ax + 8.75, gy - 38, 9.2, 3.6, col)

    # ===== LUSH MULTI-LOBED LONDON PLANE TREES (ASYMMETRICAL PAINTERLY CROWNS!) =====
    trees = [
        (214, 92, 40, 26, "#365038", "#587D4B", "#98B86C", False),
        (686, 94, 34, 29, "#6E3F24", "#B86E34", "#F2BE5A", True),  # tall asymmetrical autumn crown!
        (742, 98, 42, 28, "#314E3A", "#507B4A", "#90B46A", False),
    ]
    for tx, th, rx, ry, dcol, mcol, hcol, tall in trees:
        c.ellipse("ground_surface", tx + 10, gy + 12, rx * 0.92, 8.5, "#281E2C", a=0.22)
        c.poly("near_street", [(tx - 5.2, gy + 1), (tx - 3.0, gy - th * 0.68), (tx + 3.0, gy - th * 0.68), (tx + 5.2, gy + 1)], "#58463C")
        c.rect("near_street", tx - 2.6, gy - th * 0.56, 2.2, th * 0.42, "#927E6A", a=0.65)
        c.rect("near_street", tx - 14, gy - 3, 28, 3.2, "#2A2630", rx=1.0)
        c.foliage_crown("near_street", tx, gy - th * 0.78, rx, ry, dcol, mcol, hcol)
        # Painterly outer leaf sprigs breaking the elliptical outline
        c.ellipse("near_street", tx - rx * 0.72, gy - th * 0.84, 8.5, 6.0, mcol)
        c.ellipse("near_street", tx + rx * 0.76, gy - th * 0.72, 7.8, 5.2, dcol)
        c.ellipse("near_street", tx - rx * 0.24, gy - th * 0.99, 10.2, 6.4, hcol)
        if tall:
            c.ellipse("near_street", tx + rx * 0.34, gy - th * 1.04, 14.5, 11.2, mcol)
            c.ellipse("near_street", tx + rx * 0.22, gy - th * 1.11, 10.0, 7.2, hcol)

    # ===== PARKED COMMUTER BICYCLE (OPEN RING WHEELS!), WOODEN BENCH & PLANTER BOX =====
    bx = 776.0
    for wx in (bx - 10, bx + 10):
        c.ellipse("near_street", wx, gy - 6.5, 6.6, 6.6, "#282430")
        c.ellipse("near_street", wx, gy - 6.5, 4.9, 4.9, "#5E4D46")
        c.beam("near_street", wx - 4.4, gy - 6.5, wx + 4.4, gy - 6.5, 0.7, "#A69E98", 0.75)
        c.beam("near_street", wx, gy - 10.9, wx, gy - 2.1, 0.7, "#A69E98", 0.75)
    c.beam("near_street", bx - 10, gy - 6.5, bx - 1, gy - 14.5, 1.5, "#D6664E")
    c.beam("near_street", bx - 1, gy - 14.5, bx + 8.5, gy - 14.5, 1.4, "#D6664E")
    c.beam("near_street", bx + 8.5, gy - 14.5, bx + 10, gy - 6.5, 1.4, "#2A2630")
    c.rect("near_street", bx - 3.6, gy - 16.5, 5.2, 1.6, "#2A2630", rx=0.6)  # saddle
    c.rect("near_street", bx + 6.5, gy - 17.5, 4.4, 1.5, "#2A2630", rx=0.6)  # handlebars

    # Slatted Domino Park wooden benches & coastal-grass cedar planter box
    for bnx in (358.0, 524.0):
        c.rect("near_street", bnx, gy - 11, 36, 3.2, "#A0744E", rx=0.8)
        c.rect("near_street", bnx, gy - 7, 36, 2.8, "#8A6242", rx=0.8)
        c.rect("near_street", bnx + 3, gy - 11, 2.2, 12, "#2E2A34")
        c.rect("near_street", bnx + 31, gy - 11, 2.2, 12, "#2E2A34")
    # Cedar planter box with sage grasses near x=582
    c.rect("near_street", 574, gy - 11, 28, 11, "#8A6242", rx=1.2)
    c.rect("near_street", 573, gy - 13, 30, 3.0, "#A67A54", rx=0.8)
    for gx, gh in [(578, 12), (584, 16), (590, 14), (596, 11)]:
        c.poly("near_street", [(gx - 2.6, gy - 12), (gx, gy - 12 - gh), (gx + 2.6, gy - 12)], "#688E56")

    # Classic dark-green NYC teardrop streetlamps with warm amber cones at twilight!
    for lx in (248, 438, 636, 832):
        c.rect("near_street", lx - 1.8, gy - 74, 3.6, 74, "#224638")
        c.rect("near_street", lx - 4.0, gy - 8, 8.0, 8, "#1A382C", rx=1.2)
        c.cable_quad("near_street", lx, gy - 72, lx + 8, gy - 79, lx + 14, gy - 73, 1.8, "#224638", steps=8)
        c.ellipse("near_street", lx + 14, gy - 70.5, 3.6, 2.6, "#FFF6D8")
        c.glow_halo(lx + 14, gy - 70.5, 22, "#FFE69C", "#E89238", 0.78)
        # Warm downward pool on promenade ground
        c.ellipse("lit_night", lx + 12, gy + 16, 46, 12, grad=rad_grad(lx + 12, gy + 16, 46, "#FFD888", "#E88E38", 0.34, 0.0))


def _draw_tactile_ground(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Warm sunlit waterfront promenade base wash (ZERO flat brick grid!)
    c.rect(
        "ground_surface",
        0,
        gy,
        PLACE_VB_W,
        gh,
        grad=lin_grad(0, gy, 0, 320, "#9E8474", "#5C4842"),
    )
    # Soft sunlit granite lip & weathered curb apron right beneath Domino Park railing
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 3.2, "#DFC8AC", a=0.72)
    c.rect("ground_surface", 186, gy + 3.2, 572, 9.0, "#7E6A60", a=0.32)
    c.rect("ground_surface", 0, gy + 12.2, PLACE_VB_W, 1.4, "#3A282C", a=0.20)
    for i, (cy, col, al) in enumerate([
        (gy + 16, "#B69C8A", 0.24),
        (gy + 36, "#4A3636", 0.16),
        (gy + 60, "#C4A68E", 0.18),
    ]):
        c.path(
            "ground_surface",
            f"M0,{cy}Q260,{cy + (-4 if i % 2 == 0 else 5)},520,{cy}Q760,{cy + (5 if i % 2 == 0 else -4)},960,{cy}L960,{cy + 14}L0,{cy + 14}Z",
            fill=col,
            a=al,
        )
    # Organic hand-laid varied granite & weathered paver slabs (perspective, NON-aligned!)
    slabs = [
        (16, 8, 56, 14), (82, 11, 44, 12), (144, 7, 68, 16), (228, 14, 52, 13),
        (300, 9, 70, 15), (392, 15, 48, 13), (464, 8, 62, 14), (546, 12, 58, 15),
        (628, 8, 46, 12), (696, 14, 66, 16), (786, 9, 54, 13), (862, 12, 72, 15),
        (40, 38, 72, 18), (138, 42, 62, 16), (236, 36, 78, 20), (350, 44, 58, 17),
        (444, 38, 82, 19), (562, 43, 64, 17), (660, 37, 74, 18), (772, 41, 68, 17),
        (870, 38, 66, 18),
        (12, 66, 88, 20), (132, 64, 76, 19), (264, 68, 92, 20), (410, 66, 82, 18),
        (534, 68, 86, 19), (668, 65, 90, 20), (802, 67, 84, 19),
    ]
    for idx, (sx, dy, sw, sh) in enumerate(slabs):
        tone = "#C4B09A" if idx % 3 == 0 else ("#7E685E" if idx % 3 == 1 else "#A48D7C")
        c.poly(
            "ground_surface",
            [(sx + 3, gy + dy), (sx + sw, gy + dy + 1), (sx + sw + 5, gy + dy + sh), (sx - 2, gy + dy + sh)],
            fill=tone,
            a=0.22,
        )
    # Warm twilight & sunset puddle bounce pools
    c.ellipse("lit_night", 318, gy + 44, 74, 12, grad=rad_grad(318, gy + 44, 74, "#FFE0A4", "#7C92B8", 0.30, 0.0))
    c.ellipse("lit_night", 564, gy + 52, 68, 11, grad=rad_grad(564, gy + 52, 68, "#F8B888", "#5B6496", 0.28, 0.0))
    # Scattered autumn London plane leaves
    leaves = [
        (182, 18), (206, 26), (234, 14), (258, 34), (304, 22), (344, 48),
        (418, 28), (506, 18), (664, 24), (692, 32), (718, 16), (736, 40),
        (758, 26), (794, 46), (824, 20), (886, 30),
    ]
    for idx, (lx, dy) in enumerate(leaves):
        lcol = "#D87E38" if idx % 3 == 0 else ("#EBB854" if idx % 3 == 1 else "#B8523A")
        c.ellipse("ground_surface", lx, gy + dy, 3.8, 1.9, lcol, a=0.78)


def build_williamsburg() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/nyc/brooklyn/williamsburg",
        name="Williamsburg",
        subtitle="Brooklyn Waterfront · Williamsburg Bridge, Domino Refinery & East River",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_haze(c)
    _draw_far_manhattan(c)
    _draw_east_river(c)
    _draw_williamsburg_bridge(c)
    _draw_waterfront_architecture(c)
    _draw_tactile_ground(c)
    _draw_near_street_and_park(c)
    return c.to_scene_dict()
