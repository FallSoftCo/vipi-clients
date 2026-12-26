"""#060 Staten Island, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Upper New York Bay & Staten Island Ferry plate (shard-02!):
  - Expansive coral-gold-indigo harbor sunset w/ gradient sun shafts, cirrus wisps,
    billowing cumulus banks, crescent moon, soaring harbor gulls & Blue Hour stars
  - Far Horizon Left: Iconic STATUE OF LIBERTY on her granite star-fort pedestal w/
    verdigris gown, spiked crown & glowing golden torch flame
  - Far Horizon Center-Left: Distant LOWER MANHATTAN skyline crowned by tapering
    glass ONE WORLD TRADE CENTER spire & twinkling Financial District towers
  - Far Horizon Right: Monumental VERRAZZANO-NARROWS double-deck suspension bridge
    w/ twin silver-blue steel portal towers, open cable_quad catenary cables,
    vertical beam suspenders & glowing necklace deck lights
  - HERO Mid-Water: Bright safety-orange 3-deck STATEN ISLAND FERRY plowing across
    Upper New York Bay w/ foaming white bow wake, pilot house windows, radar mast,
    nav lights & warm harbor reflection + 190 calligraphic wave glints
  - Left Headland: Fort Wadsworth stone seawall & white harbor lighthouse beacon
  - Right Headland: Wooded Staten Island bluff w/ granite jetty boulders
  - Slatted timber pier + granite bayfront esplanade (720+ flecks!), steel cable
    railing, rope-coiled bollards, brass viewing telescope, green park benches,
    spoked teal bike, twin-globe waterfront lamps, windswept coastal trees & leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_liberty_and_verrazzano(c: PlaceSceneCanvas) -> None:
    wl = 166.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#2A3E78", "#FFCE9C", 0.0, 0.90))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 110, grad=lin_grad(0, 56, 0, wl, "#DE7E6E", "#FFDFAA", 0.0, 0.34))
    c.ellipse("sky_haze", 356, 128, 174, 118, grad=rad_grad(356, 128, 174, "#FFF6D6", "#F08C62", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(254, 52, -26, 0.08), (356, 92, 0, 0.10), (458, 50, 26, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE8BE", "#FFE8BE", a0, 0.0),
        )
    c.cirrus_streak(196, 20, 208, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(734, 22, 204, 3.4, "#F6C8D4", 0.28)
    c.cumulus_bank(262, 42, 168, 16, "#6E6A9E", "#D68E96", "#FFE2B8", a=0.38, seed=13)
    c.cumulus_bank(748, 40, 170, 15, "#646296", "#C88492", "#FCD6B4", a=0.32, seed=31)
    mx, my = 888.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(178, 52, 0.72), (204, 42, 0.58), (496, 48, 0.70), (522, 58, 0.54), (710, 46, 0.62)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 217 + (i % 5) * 53 + 17) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 50)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # 1. STATUE OF LIBERTY on Liberty Island granite star-fort pedestal (x=122)
    lx = 122.0
    c.poly("far_horizon", [(lx - 26, wl), (lx - 22, wl - 8), (lx + 22, wl - 8), (lx + 26, wl)], "#68626E")
    c.rect("far_horizon", lx - 10, wl - 36, 20, 28, "#C8BEB0")
    c.rect("far_horizon", lx + 2, wl - 36, 8, 28, "#8E8478")
    c.rect("far_horizon", lx - 11.5, wl - 38, 23, 3.0, "#E4DACB")
    # Verdigris statue silhouette, tablet arm, raised torch arm & spiked crown
    c.poly("far_horizon", [(lx - 5.5, wl - 38), (lx + 5.5, wl - 38), (lx + 4.0, wl - 60), (lx - 4.0, wl - 60)], "#4D9488")
    c.ellipse("far_horizon", lx, wl - 63, 2.8, 3.2, "#5BA698")
    c.poly("far_horizon", [(lx - 4, wl - 65), (lx, wl - 69), (lx + 4, wl - 65)], "#5BA698")
    c.beam("far_horizon", lx + 2.8, wl - 58, lx + 8.6, wl - 74, 2.0, "#5BA698")
    c.ellipse("far_horizon", lx + 9.0, wl - 76, 2.0, 2.6, "#FFE89A")
    c.glow_halo(lx + 9.0, wl - 76, 11, "#FFF2BE", "#F2A852", 0.56)

    # 2. Distant LOWER MANHATTAN skyline w/ authentic stepped crowns, pyramid spires & ONE WTC!
    for tx, ty, tw, col in [
        (188, 128, 22, "#6E6A92"), (214, 112, 26, "#5E6288"), (244, 122, 22, "#6E6E96"),
        (270, 104, 26, "#5A6088"), (300, 118, 24, "#686890"), (362, 112, 24, "#60648C"),
        (390, 124, 22, "#706E94"), (416, 108, 26, "#5C628A"), (446, 126, 20, "#6E6A92"),
    ]:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.86)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, wl - ty, "#3C3E60", a=0.42)
        for wy in range(ty + 6, int(wl) - 8, 6):
            for wx in range(tx + 3, tx + tw - 4, 5):
                if (wx * 7 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.0, 2.2, "#FFE6A6" if (wx + wy) % 3 else "#F8CAA0", a=0.68)
    # Iconic Lower Manhattan crowns: 40 Wall St. verdigris pyramid, 70 Pine Art Deco needle & stepped ziggurats!
    c.poly("far_horizon", [(219, 112), (227, 94), (235, 112)], "#588C84")
    c.rect("far_horizon", 226.4, 86, 1.2, 8.5, "#C8D4DC")
    c.rect("far_horizon", 276, 94, 14, 10, "#6E749A")
    c.rect("far_horizon", 280, 86, 6, 8, "#8A8EB0")
    c.poly("far_horizon", [(282, 86), (283, 74), (284, 86)], "#E6ECF4")
    c.rect("far_horizon", 367, 104, 14, 8, "#6E7298")
    c.rect("far_horizon", 421, 98, 16, 10, "#6C7298")
    c.poly("far_horizon", [(424, 98), (429, 86), (434, 98)], "#9AA6BC")
    c.ellipse("lit_night", 283, 74, 1.4, 1.4, "#FFE6A0", a=0.90)
    # Pastel reflections of One WTC & Manhattan towers in Upper NY Bay
    for rx_t, rw_t, col_t in [(227, 12, "#5E968E"), (283, 14, "#9A96BC"), (340, 22, "#A8C6E0"), (429, 14, "#9AA8C0")]:
        for ri in range(5):
            c.wave_glint("mid_water", rx_t, wl + 8 + ri * 5.2, rw_t - ri * 1.4, 1.6, col_t, 0.22 - ri * 0.03)
    # ONE WORLD TRADE CENTER tapering faceted glass tower & spire (cx=340)
    ox = 340.0
    c.poly("far_horizon", [(ox - 12, wl), (ox - 10, 66), (ox + 10, 66), (ox + 12, wl)], "#688AA4")
    c.poly("far_horizon", [(ox, wl), (ox - 10, 66), (ox + 10, 66), (ox + 12, wl)], "#48647C")
    c.rect("far_horizon", ox - 7, 58, 14, 8, "#DCE6F0")
    c.rect("far_horizon", ox - 1.2, 28, 2.4, 30, "#E4ECF4")
    c.ellipse("lit_night", ox, 28, 1.8, 1.8, "#FF6468", a=0.94)
    c.glow_halo(ox, 28, 8.0, "#FF7A74", "#E65260", 0.36)

    # 3. Monumental VERRAZZANO-NARROWS double-deck suspension bridge (x=512..912)!
    t1, t2 = 602.0, 818.0
    deck_y = 142.0
    # Open cable_quad catenary suspension cables (left backspan, main center span, right backspan)
    for ox in (-1.5, 1.5):
        col = "#DCE4EC" if ox < 0 else "#627488"
        c.cable_quad("far_horizon", 514, deck_y, 558, 134, t1, 66, 2.0 if ox < 0 else 1.4, col, steps=14)
        c.cable_quad("far_horizon", t1, 66, (t1 + t2) * 0.5, 146, t2, 66, 2.2 if ox < 0 else 1.5, col, steps=24)
        c.cable_quad("far_horizon", t2, 66, 864, 134, 908, deck_y, 2.0 if ox < 0 else 1.4, col, steps=14)
    # Vertical suspender cables dropping cleanly from catenary to roadway deck!
    for sx in range(528, 900, 14):
        if abs(sx - t1) < 10 or abs(sx - t2) < 10:
            continue
        if sx < t1:
            t = (sx - 514.0) / (t1 - 514.0)
            cy = (1 - t) ** 2 * deck_y + 2 * (1 - t) * t * 134 + t * t * 66
        elif sx < t2:
            t = (sx - t1) / (t2 - t1)
            cy = (1 - t) ** 2 * 66 + 2 * (1 - t) * t * 146 + t * t * 66
        else:
            t = (sx - t2) / (908.0 - t2)
            cy = (1 - t) ** 2 * 66 + 2 * (1 - t) * t * 134 + t * t * deck_y
        if cy < deck_y - 2:
            c.rect("far_horizon", sx - 0.5, cy, 1.0, deck_y - cy, "#96A6B8", a=0.72)
    # Double-deck steel roadway truss + glowing necklace deck lights!
    c.rect("far_horizon", 512, deck_y - 2.0, 400, 6.2, "#465466")
    c.rect("far_horizon", 512, deck_y - 2.6, 400, 1.6, "#CFD8E2")
    for dl in range(520, 906, 16):
        c.ellipse("lit_night", dl, deck_y - 1.2, 1.4, 1.4, "#FFE6A2", a=0.90)
    # Concrete Verrazzano bridge anchorages at both ends!
    for ax, aw in [(498, 22), (898, 24)]:
        c.poly("far_horizon", [(ax, wl), (ax + 2, 134), (ax + aw - 2, 134), (ax + aw, wl)], "#949AA6")
        c.rect("far_horizon", ax + aw * 0.62, 134, aw * 0.38, wl - 134, "#626874", a=0.58)
    # Glowing necklace lights along main catenary suspension cables at Blue Hour!
    for sx in range(612, 812, 20):
        t = (sx - t1) / (t2 - t1)
        cy = (1 - t) ** 2 * 66 + 2 * (1 - t) * t * 146 + t * t * 66
        c.ellipse("lit_night", sx, cy, 1.3, 1.3, "#FFF0BE", a=0.78)
    # Twin iconic silver-blue steel Gothic-portal bridge towers!
    for tcx in (t1, t2):
        c.rect("far_horizon", tcx - 11, 64, 5.2, wl - 64, "#92A4B6")
        c.rect("far_horizon", tcx + 5.8, 64, 5.2, wl - 64, "#5E7082")
        for py in (68, 92, 118, 144):
            c.rect("far_horizon", tcx - 11.5, py, 23, 3.6, "#7A8CA0")
        c.rect("far_horizon", tcx - 12.5, 62, 25, 3.2, "#CFDCE8")
        c.arch_win("far_horizon", tcx - 5.5, 74, 11, 16, "#465466", a=0.35)
        c.ellipse("lit_night", tcx, 60, 1.8, 1.8, "#FF6468", a=0.92)


def _draw_harbor_and_staten_island_ferry(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#245C7E", "#12324A"))
    for i in range(14):
        c.wave_glint("mid_water", 356 + ((i * 9) % 17) - 8, wl + 6 + i * 3.8, 142 - i * 6.0, 1.8, "#FFE2B2", 0.50 - i * 0.030)
    for i in range(190):
        c.wave_glint("mid_water", 14 + ((i * 89) % 928), wl + 5 + ((i * 19) % 54), 8 + (i % 4) * 5, 1.0, "#9ED2E8", 0.22 + (i % 3) * 0.06)
    for rx in (122, 340, 602, 818):
        c.wave_glint("lit_night", rx, wl + 20, 28, 2.0, "#FFE09E", 0.34)

    # HERO: Iconic Safety-Orange 3-Deck STATEN ISLAND FERRY plowing across the Bay!
    fx, fy = 376.0, wl + 36.0
    # Bright foaming white bow wave + sunlit orange water reflection beneath hull
    c.wave_glint("mid_water", fx - 76, fy + 8.5, 62, 3.0, "#EDF8FC", 0.56)
    c.wave_glint("mid_water", fx + 24, fy + 9.5, 92, 2.6, "#FFE2B4", 0.42)
    c.wave_glint("mid_water", fx, fy + 13.0, 108, 3.2, "#E86C2C", 0.24)
    # Dark steel lower hull w/ red waterline & iconic double-ended safety-orange bow
    c.poly("mid_water", [(fx - 64, fy - 4), (fx + 64, fy - 4), (fx + 70, fy + 4), (fx + 56, fy + 8), (fx - 56, fy + 8), (fx - 70, fy + 4)], "#2A303C")
    c.rect("mid_water", fx - 58, fy + 4.8, 116, 2.2, "#B4362C")
    c.rect("mid_water", fx - 60, fy - 5.0, 120, 4.2, "#F6F2EA")
    # Deck 1 (main safety-orange saloon deck)
    c.rect("mid_water", fx - 58, fy - 14.5, 116, 9.8, "#E86B26", rx=1.2)
    c.rect("mid_water", fx - 58, fy - 15.8, 116, 2.2, "#F8F4EC")
    # Deck 2 (middle safety-orange promenade deck)
    c.rect("mid_water", fx - 50, fy - 24.5, 100, 9.0, "#F07832", rx=1.0)
    c.rect("mid_water", fx - 50, fy - 25.8, 100, 2.0, "#F8F4EC")
    # Deck 3 (top deck + rounded twin-ended pilot houses!)
    c.rect("mid_water", fx - 38, fy - 33.5, 76, 8.0, "#E86B26", rx=1.0)
    c.rect("mid_water", fx - 24, fy - 40.5, 48, 7.2, "#F6F2EA", rx=1.6)
    c.rect("mid_water", fx - 26, fy - 41.8, 52, 2.0, "#464C58")
    # Mast + radar + glowing beacon
    c.rect("mid_water", fx - 0.9, fy - 52, 1.8, 11, "#D8E0E8")
    c.rect("mid_water", fx - 5.5, fy - 47.5, 11, 1.6, "#9AA8B6")
    c.ellipse("lit_night", fx, fy - 52, 1.8, 1.8, "#FFEAA0", a=0.95)
    # Warm glowing passenger windows across all 3 decks + pilot house!
    for y_w, x0, x1 in [(fy - 12.2, -52, 50), (fy - 22.0, -44, 42), (fy - 31.2, -32, 30)]:
        for wx in range(x0, x1, 8):
            c.rect("mid_water", fx + wx, y_w, 5.4, 4.2, "#24303C")
            c.rect("lit_night", fx + wx, y_w, 5.4, 4.2, "#FFE69C", a=0.92)
    # Twin compact ferry exhaust stacks + arched car-deck portal shadows
    for stx in (fx - 14, fx + 10):
        c.rect("mid_water", stx - 2.4, fy - 45.5, 4.8, 5.2, "#E86B26")
        c.rect("mid_water", stx - 2.4, fy - 45.5, 4.8, 1.6, "#2A303C")
    for wx in (-18, -8, 2, 12):
        c.rect("mid_water", fx + wx, fy - 38.4, 6.2, 3.6, "#24303C")
        c.rect("lit_night", fx + wx, fy - 38.4, 6.2, 3.6, "#FFF0B8", a=0.96)
    # Graceful white-sailed harbor sailboat gliding beneath the Verrazzano span!
    sbx, sby = 706.0, wl + 22.0
    c.wave_glint("mid_water", sbx - 6, sby + 3.6, 22, 1.4, "#E6F4F8", 0.44)
    c.poly("mid_water", [(sbx - 11, sby), (sbx + 12, sby), (sbx + 8, sby + 3.2), (sbx - 9, sby + 3.2)], "#F4EEE4")
    c.rect("mid_water", sbx - 9, sby + 1.2, 17, 1.1, "#2A5882")
    c.rect("mid_water", sbx - 0.5, sby - 20, 1.1, 20, "#6E645A")
    c.poly("mid_water", [(sbx + 0.5, sby - 19), (sbx + 0.5, sby - 2.5), (sbx + 10.5, sby - 2.5)], "#F8F4EC")
    c.poly("mid_water", [(sbx - 0.5, sby - 17), (sbx - 0.5, sby - 2.5), (sbx - 7.5, sby - 2.5)], "#EADFC8")
    c.ellipse("lit_night", fx + 54, fy - 14, 1.8, 1.8, "#6AF09A", a=0.95)
    c.ellipse("lit_night", fx - 54, fy - 14, 1.8, 1.8, "#FF6468", a=0.95)
    c.glow_halo(fx, fy - 18, 48, "#FFE2A2", "#E87A32", 0.22)


def _draw_headlands_and_lighthouse(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left Headland: Fort Wadsworth granite seawall & white harbor lighthouse beacon (x=0..92)
    c.poly("mid_landmark", [(0, 186), (62, 186), (92, gy), (0, gy)], grad=lin_grad(0, 186, 0, gy, "#5C6848", "#3B4634"))
    c.poly("mid_landmark", [(0, 212), (82, 212), (96, gy), (0, gy)], "#7A746C")
    for bi in range(28):
        fx = 4 + ((bi * 29) % 72)
        fy = 215 + ((bi * 11) % 14)
        c.ellipse("mid_landmark", fx, fy, 4.8, 2.8, "#605A54" if bi % 2 else "#928A80", a=0.72)
    # Classic brick lighthouse keeper's cottage nestled beside the lighthouse base!
    c.rect("mid_architecture", 0, 166, 30, 26, grad=lin_grad(0, 166, 30, 166, "#B85C46", "#8A3E30"))
    c.poly("mid_architecture", [(-2, 166), (14, 154), (32, 166)], "#3A4454")
    c.rect("mid_architecture", 6, 150, 4.4, 8, "#8A4032")
    c.rect("mid_architecture", 10, 173, 10, 10, "#2C303C")
    c.rect("lit_night", 11.2, 174.2, 7.6, 7.6, "#FFDC8E", a=0.88)
    c.rect("lit_night", 14.6, 174.2, 0.9, 7.6, "#34282E", a=0.88)
    # Cylindrical whitewashed brick harbor lighthouse + crimson cupola + warm beam!
    lhx = 46.0
    c.poly("mid_landmark", [(lhx - 14, 188), (lhx + 14, 188), (lhx + 10, 114), (lhx - 10, 114)], grad=lin_grad(lhx - 12, 114, lhx + 12, 114, "#F6F0E4", "#C2B8AA"))
    c.rect("mid_landmark", lhx - 12, 148, 24, 9.0, "#B43832")
    for wy in (134, 166):
        c.rect("mid_landmark", lhx - 2.6, wy, 5.2, 7.6, "#2C303C")
        c.rect("lit_night", lhx - 1.8, wy + 1, 3.6, 5.6, "#FFE096", a=0.88)
    c.rect("mid_landmark", lhx - 13, 111, 26, 3.8, "#2C323C")
    c.rect("mid_landmark", lhx - 8, 99, 16, 12.2, "#FFF4CE")
    c.rect("lit_night", lhx - 8, 99, 16, 12.2, "#FFECA8", a=0.96)
    c.poly("mid_landmark", [(lhx - 10.5, 99), (lhx, 86), (lhx + 10.5, 99)], "#B43832")
    c.poly("lit_night", [(lhx + 6, 100), (lhx + 148, 80), (lhx + 148, 128), (lhx + 6, 110)], grad=lin_grad(lhx + 6, 105, lhx + 148, 105, "#FFF4BE", "#FFF4BE", 0.30, 0.0))
    c.glow_halo(lhx, 105, 22, "#FFF4BE", "#F2A650", 0.44)

    # Right Headland: Wooded Staten Island coastal bluff & jetty riprap boulders
    c.poly("mid_landmark", [(886, gy), (912, 198), (960, 186), (960, gy)], grad=lin_grad(886, 186, 960, gy, "#506444", "#34422E"))
    for rx_b, ry_b, rr_x in [(892, 228, 12), (910, 226, 10), (928, 228, 14), (948, 226, 12)]:
        c.ellipse("mid_landmark", rx_b, ry_b, rr_x, 5.2, "#6E6A66")
        c.ellipse("mid_landmark", rx_b - 2, ry_b - 1.5, rr_x * 0.65, 2.8, "#948E86")


def _draw_esplanade_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Timber harbor boardwalk (y=232..268) + hand-laid granite bayfront esplanade (y=268..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 36, grad=lin_grad(0, gy, 0, gy + 36, "#B68E68", "#886648"))
    for py in range(int(gy) + 6, int(gy) + 36, 6):
        c.rect("ground_surface", 0, py, PLACE_VB_W, 1.2, "#5A402A", a=0.45)
    c.rect("ground_surface", 0, gy + 36, PLACE_VB_W, 52, grad=lin_grad(0, gy + 36, 0, 320, "#BCB6AC", "#86827C"))
    for jx in range(44, int(PLACE_VB_W), 72):
        c.poly("ground_surface", [(jx, gy + 36), (jx + 3, gy + 36), (jx - 16, 320), (jx - 19, 320)], "#6A6662", a=0.32)
    for i in range(560):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#D4A87E" if fy < gy + 36 and i % 3 else "#F4EEE2" if i % 3 else "#5E5A58"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)

    # Boardwalk timber end-seams + subtle nail-head rivets + dockside life-ring buoy!
    for px_s in range(44, int(PLACE_VB_W), 140):
        for py_s in range(int(gy), int(gy) + 34, 6):
            off = (py_s % 12) * 3.5
            c.rect("ground_surface", px_s + off, py_s + 0.5, 1.4, 5.2, "#4E3422", a=0.32)
            c.ellipse("ground_surface", px_s + off + 3.0, py_s + 2.8, 0.7, 0.7, "#3B281B", a=0.40)
            c.ellipse("ground_surface", px_s + off - 2.6, py_s + 2.8, 0.7, 0.7, "#3B281B", a=0.40)
    # Red-and-white safety life-ring buoy hung on the harbor railing!
    c.ellipse("near_street", 206, gy - 8, 6.2, 6.2, "#F6F2EA")
    c.ellipse("near_street", 206, gy - 8, 3.0, 3.0, "#1E4C6A")
    for ox, oy in [(0, -4.6), (0, 4.6), (-4.6, 0), (4.6, 0)]:
        c.rect("near_street", 206 + ox - 1.4, gy - 8 + oy - 1.4, 2.8, 2.8, "#D63E32")
    # Riveted-steel harbor esplanade railing + timber mooring bollards w/ coiled rope!
    for rx in range(92, 886, 26):
        c.rect("near_street", rx - 1.0, gy - 16, 2.0, 17, "#2E3642")
    c.rect("near_street", 86, gy - 17, 804, 2.2, "#2E3642")
    c.rect("near_street", 86, gy - 9, 804, 1.2, "#5C6878")
    for bx in (188, 560, 796):
        c.rect("near_street", bx - 4.5, gy - 12, 9.0, 14, "#4C3A2E", rx=1.2)
        for ry in (gy - 8.5, gy - 6.0, gy - 3.5):
            c.rect("near_street", bx - 5.2, ry, 10.4, 1.6, "#C8AA7A")

    # Coin-operated brass harbor viewing telescope (x=526) + green slatted park benches + spoked teal bike!
    tx = 526.0
    c.rect("near_street", tx - 1.8, gy - 22, 3.6, 24, "#3A404A")
    c.rect("near_street", tx - 4.2, gy - 2, 8.4, 3.4, "#2A3038")
    c.poly("near_street", [(tx - 6, gy - 23), (tx + 9, gy - 26), (tx + 9, gy - 20), (tx - 6, gy - 21)], "#D4A84E")
    c.ellipse("near_street", tx + 9, gy - 23, 1.4, 3.0, "#8AB8C8")

    for bx in (264, 646):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#5A524C", a=0.28)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#2F5842")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#3E6E52")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#2A4C38")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#262832")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#262832")
    cx, cy = 414.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#B68E68")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#746252", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#2F8A96")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#2F8A96")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#2F8A96")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#C49A5C", rx=1.2)

    # Classic twin-globe waterfront lamps clear of Ferry, Liberty & Verrazzano!
    for lx in (224, 588, 766):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#242832")
        c.rect("near_street", lx - 5.6, 160, 11.2, 2.0, "#242832")
        for ox in (-5.0, 5.0):
            c.ellipse("near_street", lx + ox, 155.5, 3.6, 4.0, "#FFF4CE")
            c.ellipse("lit_night", lx + ox, 155.5, 4.2, 4.6, "#FFEAA8", a=0.95)
            c.glow_halo(lx + ox, 155.5, 14, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 8, 160), (lx + 8, 160), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)

    # Sculpted windswept framing coastal trees strictly on outer banks!
    c.botanical_tree(74, gy + 2, 108, 26, 20, "#384E3C", "#54764C", "#7FA460", "#AAC876", "#44342E", "#6E584A", seed=23, bounce_glow=True)
    c.botanical_tree(908, gy + 2, 112, 28, 22, "#4E3A2C", "#9A5438", "#D47C44", "#F0AA56", "#44342E", "#6E5448", seed=47, bounce_glow=True)
    for li in range(80):
        ang = li * 2.39996
        base = 74 if li < 40 else 908
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.8),
            gy + 16 + math.sin(ang) * 10.0,
            2.2,
            1.3,
            "#C45238" if li % 3 == 0 else "#D8943A" if li % 3 == 1 else "#8CA852",
            a=0.80,
        )


def build_staten_island() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/staten_island",
        "Staten Island",
        "Upper NY Bay · Staten Island Ferry · Verrazzano-Narrows · Statue of Liberty",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_liberty_and_verrazzano(c)
    _draw_harbor_and_staten_island_ferry(c)
    _draw_headlands_and_lighthouse(c)
    _draw_esplanade_and_props(c)
    return c.to_scene_dict()
