"""#001 NYC · Brooklyn · Williamsburg — v6.1 Master-Craft Lineless Gouache Scene.

Museum-grade New Yorker Cover x Monument Valley x Studio Ghibli editorial craft:
  - Volumetric sky strata: layered billowing cumulus banks, high-altitude cirrus streaks,
    diagonal Golden Hour sun-glow behind 1WTC, soft river mist veil separating Manhattan from bridge
  - 3-plane Lower Manhattan skyline: 1WTC faceted glass prism, Woolworth Building Gothic crown,
    40 Wall St spire, 30 Park Place stepped crown, Empire State silhouette, warm sunward bevels,
    rooftop water tanks & varied amber/cyan lit office window grids
  - 3D sun-and-shadow Williamsburg Bridge: sunlit west flanges vs slate shaded east faces, riveted
    portal trusses, sloped concrete/granite shoreline anchorages, ruby aviation glow, warm lit J/M/Z
    subway train & sweeping cables/suspenders
  - Alive East River: calligraphic tapered wave glints, broken vertical specular reflections under
    1WTC / piers / deck lights / ferry, NYC Ferry with glowing cabins & tapered foaming V-wake, plus
    a distant tugboat & barge silhouette
  - Lived-in Domino Refinery & right warehouse loft: deep recessed window reveals, hanging Edison
    pendants, loft beams, sill plants, cornice dentils + cast shadows, rusted copper downspout,
    weathered brick patches, curved wood-stave water tower, curling gouache steam, vintage Domino
    marquee, scalloped cloth awnings with shadows, chalkboard A-frame, bistro table/cups/chair,
    rooftop pergola Edison string lights, fire escapes with shadows, commuter bike w/ front basket,
    and sunlit braced Domino Park teal industrial crane gantry
  - Sculpted botanical Bezier London plane trees (ZERO ellipse blobs!), forked bark trunks, cast
    shadows, perspectival stone slabs, boardwalk edge, railing shadows, autumn leaves & Blue-Hour
    lamp pools with warm foliage under-canopy bounce!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_atmosphere(c: PlaceSceneCanvas) -> None:
    # Warm horizon bounce glow & subtle west sunset shaft bleeding past 1WTC across cables
    c.rect(
        "sky_haze",
        0,
        96,
        PLACE_VB_W,
        112,
        grad=lin_grad(0, 96, 0, 206, "#F8B894", "#FDE4BC", 0.0, 0.58),
    )
    c.ellipse(
        "sky_haze",
        276,
        152,
        280,
        88,
        grad=rad_grad(276, 152, 280, "#FFEAC0", "#F09B86", 0.44, 0.0),
    )
    # Soft diagonal Golden Hour atmospheric sun-glow shaft
    c.poly(
        "sky_haze",
        [(188, 0), (350, 0), (540, 224), (274, 224)],
        grad=lin_grad(260, 0, 420, 224, "#FFE6B6", "#FFE6B6", 0.14, 0.0),
    )
    # Fine high-altitude cirrus streaks
    c.cirrus_streak(196, 30, 148, 5.5, "#FDE4C8", 0.30)
    c.cirrus_streak(614, 24, 178, 5.0, "#FCDCC0", 0.26)
    c.cirrus_streak(820, 38, 126, 4.5, "#F8D2B8", 0.24)
    # Layered editorial billowing cumulus banks (peach sunlit undersides + lavender-slate crowns)
    c.cumulus_bank(156, 68, 224, 34, "#B8A2C4", "#D8B6C6", "#FEE2BC", a=0.58, seed=2)
    c.cumulus_bank(446, 52, 270, 38, "#AE9AC0", "#D0B0C4", "#FCD8B2", a=0.54, seed=5)
    c.cumulus_bank(736, 76, 238, 32, "#B6A0C2", "#D6B4C4", "#FAD2AE", a=0.50, seed=8)
    c.cumulus_bank(888, 48, 150, 22, "#A894BC", "#CCB0C4", "#F6CCA8", a=0.44, seed=11)
    # Graceful distant East River gulls catching sunset light
    for gx, gy, gs in [(404, 58, 1.0), (422, 50, 0.78), (646, 78, 0.85), (218, 92, 0.72), (522, 74, 0.68), (538, 66, 0.56)]:
        c.path(
            "sky_haze",
            f"M{gx - 7 * gs},{gy}Q{gx - 3.5 * gs},{gy - 4 * gs},{gx},{gy - 0.5 * gs}"
            f"Q{gx + 3.5 * gs},{gy - 4 * gs},{gx + 7 * gs},{gy}"
            f"Q{gx + 3 * gs},{gy - 2 * gs},{gx},{gy + 1.2 * gs}"
            f"Q{gx - 3 * gs},{gy - 2 * gs},{gx - 7 * gs},{gy}Z",
            fill="#4F445C",
            a=0.56,
        )


def _draw_far_manhattan(c: PlaceSceneCanvas) -> None:
    ry = 180.0
    # ===== PLANE 1: Far misty lavender-blue skyline =====
    plane1 = [
        (0, 32, 48), (30, 26, 72), (56, 34, 58), (88, 24, 86), (112, 32, 66),
        (144, 28, 84), (192, 36, 72), (236, 30, 96), (294, 38, 66), (340, 30, 108),
        (384, 38, 70), (430, 30, 88), (476, 38, 74), (534, 34, 98), (596, 40, 68),
        (644, 32, 84), (702, 38, 76), (766, 34, 90), (826, 42, 64), (892, 38, 78),
    ]
    for tx, tw, th in plane1:
        c.rect(
            "far_horizon",
            tx,
            ry - th,
            tw + 1.5,
            th + 2,
            grad=lin_grad(tx, ry - th, tx + tw, ry, "#7878A0", "#54527A"),
            a=0.72,
        )

    # ===== PLANE 2: Mid slate-violet stepped FiDi/LES towers + sunset bevels =====
    plane2 = [
        (16, 26, 62, True), (52, 24, 84, False), (82, 30, 70, True),
        (122, 24, 98, False), (156, 32, 66, False), (222, 30, 78, True),
        (322, 28, 76, True), (364, 26, 90, False), (408, 34, 62, False),
        (454, 28, 96, True), (562, 28, 86, True), (624, 28, 72, False),
        (672, 32, 92, True), (722, 26, 68, False),
    ]
    for idx, (tx, tw, th, stepped) in enumerate(plane2):
        c.rect(
            "far_horizon",
            tx,
            ry - th,
            tw,
            th + 2,
            grad=lin_grad(tx, ry - th, tx + tw, ry, "#565984", "#3B3C5F"),
        )
        # Crisp warm sunset west-facing vertical bevel highlight
        c.rect("far_horizon", tx, ry - th, 2.4, th, "#F9C492", a=0.52)
        if stepped:
            c.rect("far_horizon", tx + 4, ry - th - 10, tw - 8, 11, "#4C4E78")
            c.rect("far_horizon", tx + 4, ry - th - 10, 2.0, 11, "#F6BE8E", a=0.44)
            c.rect("far_horizon", tx + 8, ry - th - 16, tw - 16, 7, "#565580")
        # Occasional rooftop water tanks on LES towers
        if idx in (1, 5, 11):
            c.rect("far_horizon", tx + tw * 0.55, ry - th - 7, 5.5, 5.5, "#6E5854")
            c.poly("far_horizon", [(tx + tw * 0.55 - 1, ry - th - 7), (tx + tw * 0.55 + 2.75, ry - th - 11), (tx + tw * 0.55 + 6.5, ry - th - 7)], "#4A4352")
        # Organic varied lit office window grids (amber + faint cool cyan glass glints)
        rows = int((th - 16) // 10)
        for r in range(rows):
            if (r + idx) % 3 == 0:
                continue
            wy = ry - th + 10 + r * 10
            if idx % 3 == 0:
                c.rect("lit_night", tx + 4, wy, tw - 8, 2.4, "#FFE0A0", a=0.72)
            elif idx % 3 == 1:
                c.rect("lit_night", tx + 4, wy, tw - 8, 2.2, "#9CD4EE", a=0.42)
            else:
                for col in range(max(1, int((tw - 8) // 6.5))):
                    if (r + col + idx) % 3 == 1:
                        continue
                    wcol = "#FFD88E" if (r + col) % 4 != 0 else "#9ED4EE"
                    wal = 0.84 if wcol == "#FFD88E" else 0.52
                    c.rect("lit_night", tx + 4 + col * 6.5, wy, 3.8, 3.0, wcol, a=wal)

    # ===== PLANE 3: Iconic Lower Manhattan Landmarks =====
    # 1. WOOLWORTH BUILDING Gothic tiered terracotta/limestone crown (x=214)
    wb = 214.0
    c.rect("far_horizon", wb - 10, ry - 94, 20, 94, "#4C5076")
    c.rect("far_horizon", wb - 10, ry - 94, 4, 94, "#E8B894", a=0.40)
    c.rect("far_horizon", wb - 6.5, ry - 112, 13, 20, "#5E6288")
    c.poly("far_horizon", [(wb - 6, ry - 112), (wb, ry - 128), (wb + 6, ry - 112)], "#7A8CA6")
    c.poly("far_horizon", [(wb - 6, ry - 112), (wb, ry - 128), (wb - 0.5, ry - 112)], "#B8D0CE")
    c.glow_halo(wb, ry - 116, 12, "#FFE6B0", "#8AC0C4", 0.55)

    # 2. ONE WORLD TRADE CENTER (faceted glass prism + sunlit west edge + spire, x=286)
    wtc = 286.0
    c.poly("far_horizon", [(wtc - 15.5, ry), (wtc - 9.2, 58), (wtc + 9.2, 58), (wtc + 15.5, ry)], "#52668E")
    c.poly("far_horizon", [(wtc - 15.5, ry), (wtc - 9.2, 58), (wtc + 1.0, 58), (wtc + 3.2, ry)], "#9CC2E6")
    c.poly("far_horizon", [(wtc + 1.0, 58), (wtc + 9.2, 58), (wtc + 15.5, ry), (wtc + 3.2, ry)], "#3C4C70")
    c.poly("far_horizon", [(wtc - 15.5, ry), (wtc - 9.2, 58), (wtc - 6.8, 58), (wtc - 12.2, ry)], "#FFE4BA", a=0.72)
    c.rect("far_horizon", wtc - 2.6, 50, 5.2, 9, "#DCE8F2")
    c.rect("far_horizon", wtc - 1.1, 18, 2.2, 34, "#F0F4FA")
    c.ellipse("far_horizon", wtc, 17, 2.4, 2.4, "#FF5B4D")
    c.glow_halo(wtc, 17, 15, "#FF7E6C", "#FF382C", 0.92)
    c.glow_halo(wtc, 54, 22, "#FFF2C8", "#8FC4F0", 0.54)
    # Faint cyan curtain-wall bands on 1WTC
    for wy in range(72, 172, 14):
        c.rect("lit_night", wtc - 8.5, wy, 17.0, 1.8, "#B4E0FA", a=0.32)

    # 3. 30 PARK PLACE stepped Art-Deco limestone crown (x=256)
    pp = 256.0
    c.rect("far_horizon", pp - 9, ry - 102, 18, 102, "#464970")
    c.rect("far_horizon", pp - 9, ry - 102, 3.0, 102, "#F6C294", a=0.45)
    c.rect("far_horizon", pp - 6, ry - 114, 12, 12, "#5C5F88")
    c.poly("far_horizon", [(pp - 4.5, ry - 114), (pp, ry - 122), (pp + 4.5, ry - 114)], "#8488AA")

    # 4. 40 WALL STREET green-copper pyramid spire (x=316)
    ws = 316.0
    c.rect("far_horizon", ws - 8, ry - 98, 16, 98, "#43466C")
    c.poly("far_horizon", [(ws - 6.5, ry - 98), (ws, ry - 124), (ws + 6.5, ry - 98)], "#5B8F86")
    c.poly("far_horizon", [(ws - 6.5, ry - 98), (ws, ry - 124), (ws - 0.5, ry - 98)], "#9ECAC0")

    # 5. EMPIRE STATE BUILDING silhouette further north/right (x=524)
    esb = 524.0
    for tw, th in [(26, 62), (20, 84), (14, 102), (9, 114), (5, 124)]:
        c.rect("far_horizon", esb - tw * 0.5, ry - th, tw, th, "#43466E")
        c.rect("far_horizon", esb - tw * 0.5, ry - th, tw * 0.36, th, "#766D96")
    c.rect("far_horizon", esb - 0.9, ry - 144, 1.8, 22, "#EAE0D0")
    c.glow_halo(esb, ry - 126, 20, "#FFE6A4", "#F6A858", 0.74)

    # Softly glowing Manhattan waterfront base & warm atmospheric mist veil
    c.rect("lit_night", 0, 168, PLACE_VB_W, 13, grad=lin_grad(0, 168, 0, 181, "#FFE09E", "#FFE09E", 0.0, 0.30))
    c.rect("far_horizon", 0, 152, PLACE_VB_W, 30, grad=lin_grad(0, 152, 0, 182, "#F6C9A6", "#F8D2B2", 0.0, 0.34))


def _draw_east_river(c: PlaceSceneCanvas) -> None:
    ry = 179.0
    rh = 55.0
    c.rect("mid_water", 0, ry, PLACE_VB_W, rh, grad=lin_grad(0, ry, 0, ry + rh, "#5C89B2", "#284666"))
    # Sunset golden reflection ribbon washing beneath 1WTC
    c.rect("mid_water", 104, ry, 460, 26, grad=lin_grad(0, ry, 0, ry + 26, "#FAC698", "#5C89B2", 0.46, 0.0))
    # Broken vertical specular reflection columns directly under 1WTC
    for i, rw in enumerate([24, 18, 28, 16, 22, 14, 18]):
        c.wave_glint("mid_water", 286 + (i % 3 - 1) * 3.0, ry + 5 + i * 6.5, rw, 2.2, "#FFE8BC", 0.48 - i * 0.04)
    # Soft dark pier reflections beneath Williamsburg Bridge steel towers
    for btx in (344.0, 594.0):
        c.rect("mid_water", btx - 16, ry + 8, 32, 30, grad=lin_grad(btx, ry + 8, btx, ry + 38, "#1F2E44", "#1F2E44", 0.46, 0.0))
        for k, rw in enumerate([12.0, 9.0, 6.5]):
            c.wave_glint("lit_night", btx, ry + 20 + k * 9.0, rw * 2, 1.8, "#FF7868", 0.48 - k * 0.12)
    # Broken vertical glowing tower & deck-light reflections at Blue Hour
    for rx in [124, 158, 214, 256, 316, 366, 456, 524, 564, 674]:
        for k in range(3):
            c.wave_glint("lit_night", rx + (k % 2) * 3, ry + 7 + k * 10.5, 16 - k * 3, 1.6, "#FFD896", 0.48 - k * 0.11)
    # Tapered calligraphic gouache wave glints across entire river
    waves = [
        (46, 190, 32), (168, 196, 42), (344, 192, 38), (484, 200, 44),
        (596, 191, 34), (702, 202, 46), (220, 212, 30), (392, 216, 40),
        (618, 214, 32), (760, 194, 28), (104, 208, 36), (528, 220, 34),
        (264, 223, 28), (414, 187, 26), (558, 207, 36), (656, 198, 24),
    ]
    for wx, wy, ww in waves:
        c.wave_glint("mid_water", wx, wy, ww, 1.5, "#DCF0FA", 0.44)

    # Tiny distant tugboat & low barge silhouette + warm water reflection
    tx, ty = 226.0, 194.0
    c.rect("mid_water", tx - 22, ty, 24, 3.8, "#4A4450", rx=0.8)
    c.rect("mid_water", tx - 19, ty - 2.6, 18, 2.8, "#7D6A62")
    c.rect("mid_water", tx + 6, ty - 1.2, 13, 5.0, "#B85242", rx=1.2)
    c.rect("mid_water", tx + 9, ty - 6.0, 7.5, 5.0, "#F6F0E4", rx=1.0)
    c.rect("lit_night", tx + 10.5, ty - 4.6, 4.5, 2.0, "#FFE4A4", a=0.88)
    c.cirrus_streak(tx + 8, ty - 11.5, 11, 2.6, "#F8ECE2", 0.42)  # tug exhaust wisp
    c.wave_glint("lit_night", tx + 12.5, ty + 6.5, 16, 1.5, "#FFD892", 0.42)
    c.wave_glint("mid_water", tx - 10, ty + 5.8, 22, 1.2, "#32445C", 0.36)

    # NYC FERRY gliding across East River with glowing cabin windows & tapered foaming V-wake!
    fx, fy = 458.0, 201.0
    for ox, oy, ww, hh, al in [
        (-28, 7.4, 28, 2.0, 0.48), (-50, 9.2, 40, 2.2, 0.34),
        (-74, 11.0, 34, 1.8, 0.20), (-38, 4.6, 22, 1.4, 0.32),
    ]:
        c.wave_glint("mid_water", fx + ox, fy + oy, ww, hh, "#F2F8FC", al)
    c.poly("mid_water", [(fx - 20, fy + 3), (fx + 23, fy + 3), (fx + 18, fy + 8), (fx - 18, fy + 8)], "#2C3E54")
    c.rect("mid_water", fx - 16, fy - 4.2, 32, 7.8, "#F8F2EA", rx=1.8)
    c.rect("mid_water", fx - 12, fy - 9.4, 22, 5.6, "#ECE5DA", rx=1.2)
    c.rect("mid_water", fx + 2.5, fy - 8.2, 5.6, 2.6, "#3C566E")
    c.rect("mid_water", fx + 1.0, fy - 15.0, 1.0, 6.2, "#46586C")
    c.rect("mid_water", fx - 16, fy + 0.5, 32, 1.9, "#E06D4F")
    c.rect("lit_night", fx - 13, fy - 2.6, 25, 2.5, "#FFE4A4", a=0.95)
    c.rect("lit_night", fx - 9, fy - 7.6, 15.5, 2.2, "#FFE4A4", a=0.90)
    c.wave_glint("lit_night", fx, fy + 10.5, 36, 2.2, "#FFDFA0", 0.38)

    # Distant sailboat for serene harbor scale
    sx, sy = 648.0, 193.0
    c.poly("mid_water", [(sx - 6, sy + 2), (sx + 7, sy + 2), (sx + 4, sy + 4.5), (sx - 4, sy + 4.5)], "#3A4E62")
    c.poly("mid_water", [(sx, sy + 1.5), (sx, sy - 11.5), (sx + 6.0, sy + 1.5)], "#FAF4EA", a=0.92)
    c.poly("mid_water", [(sx - 1.2, sy + 1.5), (sx - 1.2, sy - 7.8), (sx - 5.2, sy + 1.5)], "#E6DCD0", a=0.80)


def _draw_williamsburg_bridge(c: PlaceSceneCanvas) -> None:
    steel_dark = "#40465E"
    steel_mid = "#69728E"
    steel_west = "#B8BDD2"
    steel_sun = "#F6D4AE"
    x0, x1 = 186.0, 748.0
    t1, t2 = 344.0, 594.0
    deck_y = 178.0
    top_y = 66.0

    # Parabolic suspension main cables (dual sunlit/shadowed ribbons)
    c.cable_quad("mid_landmark", x0, deck_y - 2, (x0 + t1) * 0.5 + 16, deck_y - 28, t1, top_y + 4, 2.5, steel_west, steps=14)
    c.cable_quad("mid_landmark", t1, top_y + 4, (t1 + t2) * 0.5, deck_y - 18, t2, top_y + 4, 2.7, steel_west, steps=22)
    c.cable_quad("mid_landmark", t2, top_y + 4, (t2 + x1) * 0.5 - 16, deck_y - 28, x1, deck_y - 2, 2.5, steel_west, steps=14)
    c.cable_quad("mid_landmark", t1, top_y + 10, (t1 + t2) * 0.5, deck_y - 12, t2, top_y + 10, 1.3, steel_dark, steps=20, a=0.72)

    # Vertical suspender hangers
    for i in range(1, 26):
        u = i / 26.0
        hx = t1 + (t2 - t1) * u
        mt = 1.0 - u
        hy = mt * mt * (top_y + 4) + 2 * mt * u * (deck_y - 18) + u * u * (top_y + 4)
        c.rect("mid_landmark", hx - 0.45, hy, 0.9, max(2.0, deck_y - 4 - hy), "#BEC6DC", a=0.72)
    for i in range(1, 8):
        u = i / 8.0
        mt = 1.0 - u
        hx_l = x0 + (t1 - x0) * u
        hy_l = mt * mt * (deck_y - 2) + 2 * mt * u * (deck_y - 28) + u * u * (top_y + 4)
        c.rect("mid_landmark", hx_l - 0.4, hy_l, 0.8, max(2.0, deck_y - 4 - hy_l), "#AEB6CE", a=0.60)
        hx_r = t2 + (x1 - t2) * u
        hy_r = mt * mt * (top_y + 4) + 2 * mt * u * (deck_y - 28) + u * u * (deck_y - 2)
        c.rect("mid_landmark", hx_r - 0.4, hy_r, 0.8, max(2.0, deck_y - 4 - hy_r), "#AEB6CE", a=0.60)

    # Twin 3D sunlit-west / slate-east structural steel towers with granite shoreline anchorages
    for tx in (t1, t2):
        # Sloped granite/concrete pier anchorage rising out of the East River
        c.poly("mid_landmark", [(tx - 21, deck_y + 20), (tx - 17, deck_y + 3), (tx + 17, deck_y + 3), (tx + 21, deck_y + 20)], "#565566")
        c.poly("mid_landmark", [(tx - 21, deck_y + 20), (tx - 17, deck_y + 3), (tx - 4, deck_y + 3), (tx - 6, deck_y + 20)], "#9A929C")
        # Shaded east & mid tapering steel tower legs
        c.poly("mid_landmark", [(tx - 15.5, deck_y + 5), (tx - 12.2, top_y), (tx - 6.2, top_y), (tx - 8.5, deck_y + 5)], steel_dark)
        c.poly("mid_landmark", [(tx + 8.5, deck_y + 5), (tx + 6.2, top_y), (tx + 12.2, top_y), (tx + 15.5, deck_y + 5)], steel_dark)
        # Warm sunset-catching west steel flanges!
        c.rect("mid_landmark", tx - 12.2, top_y, 2.5, deck_y - top_y, steel_sun, a=0.62)
        c.rect("mid_landmark", tx + 6.2, top_y, 2.0, deck_y - top_y, steel_west, a=0.72)
        # Riveted portal crown truss & 5 tiered X-bracing bays
        c.rect("mid_landmark", tx - 16, top_y - 4.8, 32, 6.8, steel_mid, rx=1.2)
        c.rect("mid_landmark", tx - 16, top_y - 4.8, 12, 2.8, steel_sun, a=0.65)
        bays = [top_y + 4, top_y + 24, top_y + 46, top_y + 68, top_y + 90]
        for b_i, by in enumerate(bays):
            bh = 20.0 if b_i < 4 else 18.0
            c.rect("mid_landmark", tx - 12, by, 24, 3.0, steel_mid)
            c.rect("mid_landmark", tx - 12, by, 24, 0.9, steel_west, a=0.65)
            c.beam("mid_landmark", tx - 10.5, by + 2, tx + 10.5, by + bh, 1.5, steel_west, 0.78)
            c.beam("mid_landmark", tx + 10.5, by + 2, tx - 10.5, by + bh, 1.5, steel_mid, 0.78)
        # Twin ruby tower-top aviation beacons
        c.ellipse("mid_landmark", tx - 11, top_y - 6.8, 2.4, 2.4, "#FF584A")
        c.ellipse("mid_landmark", tx + 11, top_y - 6.8, 2.4, 2.4, "#FF584A")
        c.glow_halo(tx - 11, top_y - 6.8, 13, "#FF7868", "#FF3024", 0.92)
        c.glow_halo(tx + 11, top_y - 6.8, 13, "#FF7868", "#FF3024", 0.92)
        # Subtle rivet/gusset plate details on portal beams
        for b_i, by in enumerate(bays):
            for rx in (-10.0, -5.0, 5.0, 10.0):
                c.ellipse("mid_landmark", tx + rx, by + 1.4, 0.7, 0.7, "#D6DCE8", a=0.68)

    # Cantilevered double-deck truss roadway + elevated J/M/Z subway viaduct
    c.rect("mid_landmark", x0 - 4, deck_y - 6, (x1 - x0) + 8, 9.8, steel_dark)
    c.rect("mid_landmark", x0 - 4, deck_y - 6, (x1 - x0) + 8, 2.2, steel_west, a=0.78)
    tx_d = x0 + 6
    while tx_d < x1 - 12:
        c.beam("mid_landmark", tx_d, deck_y - 5, tx_d + 10, deck_y + 2, 0.95, steel_mid, 0.70)
        c.beam("mid_landmark", tx_d + 10, deck_y - 5, tx_d, deck_y + 2, 0.95, steel_mid, 0.70)
        tx_d += 14.0

    # Warm lit silver J/M/Z subway train gliding across the main span
    for car in range(4):
        cx = 468.0 + car * 18.5
        c.rect("mid_landmark", cx, deck_y - 10.8, 16.5, 5.4, "#E2E8F2", rx=1.0)
        c.rect("mid_landmark", cx, deck_y - 10.8, 16.5, 1.3, "#FFF6DE", a=0.68)
        for wx in (2.0, 6.2, 10.4):
            c.rect("lit_night", cx + wx, deck_y - 9.0, 3.2, 2.2, "#FFF2BE", a=0.95)
    # Warm golden necklace of bridge deck lights
    lx = x0 + 10
    while lx < x1 - 8:
        c.ellipse("lit_night", lx, deck_y - 5.5, 1.8, 1.8, "#FFF4CE", a=0.92)
        c.glow_halo(lx, deck_y - 5.5, 7.0, "#FFE090", "#E88E38", 0.56)
        lx += 22.0


def _draw_water_tower(c: PlaceSceneCanvas, cx: float, roof_y: float, scale: float = 1.0) -> None:
    s = scale
    c.beam("mid_architecture", cx - 10 * s, roof_y, cx - 7 * s, roof_y - 17 * s, 1.7 * s, "#3A3138")
    c.beam("mid_architecture", cx + 10 * s, roof_y, cx + 7 * s, roof_y - 17 * s, 1.7 * s, "#3A3138")
    c.beam("mid_architecture", cx - 8.5 * s, roof_y - 5 * s, cx + 8 * s, roof_y - 14 * s, 1.0 * s, "#4C4048")
    c.beam("mid_architecture", cx + 8.5 * s, roof_y - 5 * s, cx - 8 * s, roof_y - 14 * s, 1.0 * s, "#4C4048")
    c.rect("mid_architecture", cx - 10.8 * s, roof_y - 18.6 * s, 21.6 * s, 2.6 * s, "#46383E")
    # Curved wood-stave barrel shading
    c.rect(
        "mid_architecture",
        cx - 10 * s,
        roof_y - 38 * s,
        20 * s,
        20 * s,
        grad=lin_grad(cx - 10 * s, roof_y - 38 * s, cx + 10 * s, roof_y - 38 * s, "#C8986E", "#6F4B36"),
    )
    for ox in (-6.0, -2.0, 2.0, 6.0):
        c.rect("mid_architecture", cx + ox * s, roof_y - 38 * s, 0.8 * s, 20 * s, "#4A3226", a=0.22)
    for hy in (34.5, 29.0, 23.0):
        c.rect("mid_architecture", cx - 10.2 * s, roof_y - hy * s, 20.4 * s, 1.3 * s, "#3A2F36", a=0.88)
    # Conical slate roof with warm west sunset rim-light
    c.poly("mid_architecture", [(cx - 12.6 * s, roof_y - 38 * s), (cx, roof_y - 50.5 * s), (cx + 12.6 * s, roof_y - 38 * s)], "#4B424D")
    c.poly("mid_architecture", [(cx - 12.6 * s, roof_y - 38 * s), (cx, roof_y - 50.5 * s), (cx - 1.5 * s, roof_y - 38 * s)], "#82727C")
    c.poly("mid_architecture", [(cx - 12.6 * s, roof_y - 38 * s), (cx, roof_y - 50.5 * s), (cx - 9.0 * s, roof_y - 38 * s)], "#F8CCA0", a=0.42)
    c.rect("mid_architecture", cx - 0.8 * s, roof_y - 54.5 * s, 1.6 * s, 5 * s, "#3E343C")


def _draw_fire_escape(c: PlaceSceneCanvas, x: float, top_y: float, floors: int, w: float, step_h: float) -> None:
    iron = "#2A2430"
    for f in range(floors):
        fy = top_y + f * step_h
        # Soft cast shadow beneath balcony onto brick wall
        c.rect("mid_architecture", x + 2, fy + 3, w, 4.5, "#3E1E22", a=0.32)
        c.rect("mid_architecture", x, fy, w, 3.0, iron)
        c.rect("mid_architecture", x, fy - 7.5, w, 1.6, iron)
        px = x + 3
        while px < x + w - 2:
            c.rect("mid_architecture", px, fy - 7.5, 1.2, 7.8, iron)
            px += 6.5
        if f < floors - 1:
            if f % 2 == 0:
                c.beam("mid_architecture", x + w - 6, fy + 4, x + 12, fy + step_h, 2.0, "#3A1C20", 0.30)  # shadow
                c.beam("mid_architecture", x + w - 8, fy + 2, x + 10, fy + step_h - 4, 1.7, iron)
                c.beam("mid_architecture", x + w - 4, fy + 2, x + 14, fy + step_h - 4, 1.2, "#463D4A")
            else:
                c.beam("mid_architecture", x + 12, fy + 4, x + w - 6, fy + step_h, 2.0, "#3A1C20", 0.30)
                c.beam("mid_architecture", x + 10, fy + 2, x + w - 8, fy + step_h - 4, 1.7, iron)
                c.beam("mid_architecture", x + 14, fy + 2, x + w - 4, fy + step_h - 4, 1.2, "#463D4A")


def _draw_waterfront_architecture(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== LEFT: DOMINO SUGAR REFINERY =====
    # Brick smokestack + curling gouache steam puffs
    c.poly("mid_architecture", [(34, gy - 118), (40, gy - 194), (54, gy - 194), (60, gy - 118)], "#8E4B3E")
    c.poly("mid_architecture", [(34, gy - 118), (40, gy - 194), (46, gy - 194), (42, gy - 118)], "#BE6C58")
    c.rect("mid_architecture", 38, gy - 197, 18, 5, "#60332D", rx=1.0)
    c.cirrus_streak(64, gy - 204, 34, 8, "#F8ECE2", 0.48)
    c.cirrus_streak(92, gy - 216, 48, 11, "#F4E4DC", 0.30)

    c.rect("mid_architecture", -4, gy - 134, 190, 134, grad=lin_grad(0, gy - 134, 186, gy, "#B85E48", "#7B3730"))
    # Weathered 100-year-old Brooklyn red-brick masonry courses (lineless low-contrast clusters!)
    for r_i in range(16):
        ry_b = gy - 132 + r_i * 7.8
        for k_i in range(6):
            bx_b = ((r_i * 43 + k_i * 31) % 172) + 4
            bw_b = 7.5 + ((r_i + k_i) % 4) * 2.5
            bcol = "#CE765E" if (r_i + k_i) % 3 == 0 else ("#843B34" if (r_i + k_i) % 3 == 1 else "#A85242")
            c.rect("mid_architecture", bx_b, ry_b, bw_b, 2.6, bcol, a=0.38, rx=0.4)
    # Cornice dentils + cast shadow + beltcourse + rusted copper downspout!
    c.cornice_dentils("mid_architecture", -4, gy - 142, 194, 8, "#6E342D", "#DC9074", "#3B1C20")
    c.rect("mid_architecture", -4, gy - 44, 190, 3.8, "#D9C0A6", a=0.78)
    c.rect("mid_architecture", 4, gy - 134, 3.0, 92, "#5E5A54")  # rusted copper downspout
    c.rect("mid_architecture", 4, gy - 134, 1.0, 92, "#8A8276", a=0.65)

    # Vintage backlit Domino rooftop marquee trestle
    sy = gy - 166
    for sx in (68, 92, 116, 140):
        c.rect("mid_architecture", sx, sy, 2.2, 26, "#3C3238")
    c.rect("mid_architecture", 64, sy + 2, 82, 17, "#4A2C2E", rx=2.5)
    c.rect("mid_architecture", 68, sy + 5.0, 74, 11, "#F6C84C", rx=2.0)
    c.rect("lit_night", 68, sy + 5.0, 74, 11, "#FFE88E", rx=2.0, a=0.92)
    for gx, gw, gh in [(74, 6.2, 7.2), (83, 5.6, 5.4), (92, 8.2, 5.4), (103, 3.0, 5.6), (109, 6.2, 5.4), (118, 5.8, 5.4), (127, 8.0, 6.6)]:
        gy_s = sy + 6.8 + (7.2 - gh) * 0.5
        c.rect("mid_architecture", gx, gy_s, gw, gh, "#6D3C22", rx=1.4, a=0.85)
        c.rect("lit_night", gx, gy_s, gw, gh, "#964E28", rx=1.4, a=0.85)
    c.glow_halo(105, sy + 10.5, 40, "#FFE280", "#E89238", 0.60)

    # Deep recessed arched industrial windows with lived-in interior silhouettes & crisp night mullions!
    for r in range(2):
        for col in range(5):
            wx = 12 + col * 34
            wy = gy - 122 + r * 38
            # Brick arched lintel reveal
            c.arch_win("mid_architecture", wx - 1.5, wy - 2.0, 23, 28, "#823C34")
            c.arch_win("mid_architecture", wx, wy, 20, 26, "#2B2736")
            if (r + col) % 3 != 1:
                c.arch_win("lit_night", wx + 1.5, wy + 1.5, 17, 23, "#FFD888", a=0.88)
                # Hanging Edison pendant & subtle loft beam silhouette inside warm glowing window
                c.rect("lit_night", wx + 9.2, wy + 1.5, 1.0, 7.5, "#3E2E2C", a=0.80)
                c.ellipse("lit_night", wx + 9.7, wy + 9.5, 2.2, 1.6, "#FFF8D8", a=0.95)
                c.rect("lit_night", wx + 9.2, wy + 1.0, 1.5, 24.5, "#3B2D32", a=0.92)
                c.rect("lit_night", wx + 1.0, wy + 14.0, 18.0, 1.4, "#3B2D32", a=0.92)
            else:
                c.arch_win("mid_architecture", wx + 1.5, wy + 1.5, 17, 23, "#6D88A8", a=0.45)
                c.poly("mid_architecture", [(wx + 2, wy + 18), (wx + 12, wy + 4), (wx + 16, wy + 4), (wx + 6, wy + 18)], "#D6E8F8", a=0.22)
            c.rect("mid_architecture", wx + 9.2, wy, 1.5, 26, "#3E3438")
            c.rect("mid_architecture", wx, wy + 14, 20, 1.4, "#3E3438")
            c.rect("mid_architecture", wx - 2, wy + 25.5, 24, 3.2, "#D6C2AA")
            if (r, col) in ((0, 1), (1, 3)):
                c.rect("mid_architecture", wx + 2, wy + 22.0, 5.2, 3.8, "#A85E42", rx=0.6)
                c.ellipse("mid_architecture", wx + 4.6, wy + 20.6, 3.4, 2.4, "#5E8654")

    _draw_water_tower(c, 36, gy - 142, 0.94)
    _draw_fire_escape(c, 128, gy - 102, 3, 44, 32)

    # Geometric weathered brick mural
    c.rect("mid_architecture", 8, gy - 40, 44, 34, "#F2E2C8", rx=1.5)
    c.ellipse("mid_architecture", 30, gy - 20, 14, 14, "#E07254")
    c.poly("mid_architecture", [(12, gy - 10), (30, gy - 34), (48, gy - 10)], "#427D84", a=0.82)
    c.rect("mid_architecture", 8, gy - 40, 44, 34, "#8E4B3E", a=0.10, rx=1.5)

    # ===== RIGHT: BEDFORD / BERRY RED-BRICK LOFT & CORNER TERRACE =====
    c.rect("mid_architecture", 760, gy - 146, 96, 146, grad=lin_grad(760, gy - 146, 856, gy, "#A25848", "#6C3632"))
    # Weathered Brooklyn red-brick masonry courses on right loft (lineless tonal texture!)
    for r_i in range(14):
        ry_b = gy - 144 + r_i * 9.6
        for k_i in range(4):
            bx_b = 764 + ((r_i * 29 + k_i * 23) % 78)
            bw_b = 7.0 + ((r_i + k_i) % 3) * 2.2
            bcol = "#BA6A56" if (r_i + k_i) % 3 == 0 else "#7E3E36"
            c.rect("mid_architecture", bx_b, ry_b, bw_b, 2.5, bcol, a=0.36, rx=0.4)
    # Rooftop iron vent stack & hatch beside cedar water tower
    c.rect("mid_architecture", 834, gy - 168, 4.2, 16, "#4A3C42")
    c.rect("mid_architecture", 832, gy - 170, 8.2, 2.4, "#68565C", rx=0.6)
    c.rect("mid_architecture", 768, gy - 160, 14, 7.0, "#5E4C52", rx=0.8)
    c.cornice_dentils("mid_architecture", 756, gy - 154, 104, 8, "#562E2C", "#D68E74", "#2E1A1E")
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
            c.rect("mid_architecture", wx - 1.5, wy + 21.5, 20, 2.8, "#CBB6A0")
    for wbx, wby in [(798, gy - 134 + 21.5), (824, gy - 102 + 21.5)]:
        c.rect("mid_architecture", wbx - 1.0, wby - 4.0, 19, 4.2, "#7C4C38", rx=0.8)
        for fx, fc in [(2, "#5E8654"), (6, "#E87A68"), (10, "#6E9A5C"), (14, "#F2B862")]:
            c.ellipse("mid_architecture", wbx + fx, wby - 5.6, 2.8, 2.4, fc)
    _draw_water_tower(c, 808, gy - 154, 1.06)
    _draw_fire_escape(c, 774, gy - 112, 3, 46, 32)

    c.rect("mid_architecture", 854, gy - 118, 112, 118, grad=lin_grad(854, gy - 118, 964, gy, "#CD825C", "#8D523C"))
    c.cornice_dentils("mid_architecture", 852, gy - 124, 114, 6.5, "#663A2E", "#E0A47C", "#3A201E")
    # Rooftop terrace wrought-iron parapet railing
    c.rect("mid_architecture", 856, gy - 134, 104, 1.5, "#3E3034")
    for rpx in range(860, 962, 12):
        c.rect("mid_architecture", rpx, gy - 134, 1.2, 10, "#3E3034")
    for ppx in (872, 944):
        c.rect("mid_architecture", ppx - 5, gy - 132, 10, 8, "#A85E42", rx=1.0)
        c.path("mid_architecture", f"M{ppx - 7},{gy - 133}Q{ppx - 3},{gy - 144},{ppx},{gy - 140}Q{ppx + 4},{gy - 146},{ppx + 8},{gy - 133}Z", fill="#5E8654")
    for px in (864, 908, 952):
        c.rect("mid_architecture", px, gy - 148, 3.0, 26, "#4A342C")
    c.cable_quad("mid_architecture", 865, gy - 146, 886, gy - 136, 909, gy - 146, 0.9, "#3E3034", steps=10)
    c.cable_quad("mid_architecture", 909, gy - 146, 930, gy - 136, 953, gy - 146, 0.9, "#3E3034", steps=10)
    for bx, by in [(876, gy - 141), (887, gy - 139), (898, gy - 141), (920, gy - 141), (931, gy - 139), (942, gy - 141)]:
        c.ellipse("lit_night", bx, by, 2.0, 2.0, "#FFF4CE")
        c.glow_halo(bx, by, 9.0, "#FFE088", "#E88E38", 0.68)
    for r in range(2):
        for col in range(3):
            wx = 868 + col * 30
            wy = gy - 104 + r * 30
            c.rect("mid_architecture", wx, wy, 18, 21, "#2E2B3B", rx=1.4)
            if (r + col) % 2 == 0:
                c.rect("lit_night", wx + 1.5, wy + 1.5, 15, 18, "#FFE09E", rx=1.0, a=0.88)
                c.rect("lit_night", wx + 8.6, wy + 1.5, 0.9, 6.0, "#3D2E30", a=0.72)
                c.ellipse("lit_night", wx + 9.0, wy + 8.0, 1.8, 1.3, "#FFF8D8", a=0.92)
                c.rect("lit_night", wx + 1.0, wy + 10.0, 16, 1.3, "#3D2E30", a=0.90)
            else:
                c.poly("mid_architecture", [(wx + 2, wy + 16), (wx + 12, wy + 3), (wx + 15, wy + 3), (wx + 5, wy + 16)], "#9AB8D0", a=0.26)
            c.rect("mid_architecture", wx, wy + 10.0, 18, 1.3, "#3E3236")
            c.rect("mid_architecture", wx - 1.5, wy + 20.5, 21, 2.8, "#D2BDA6")


def _draw_tactile_ground(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Warm sunlit waterfront promenade base wash (zero flat brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#A08676", "#58443E"))
    # Weathered timber boardwalk curb edge along East River railing
    c.rect("ground_surface", 186, gy, 572, 4.2, "#C8A682", a=0.85)
    c.rect("ground_surface", 186, gy + 4.2, 572, 8.2, "#867066", a=0.42)
    c.rect("ground_surface", 0, gy + 12.4, PLACE_VB_W, 1.6, "#3A282C", a=0.26)
    # Railing stanchions casting real directional shadows across promenade!
    rx = 192.0
    while rx < 756.0:
        c.poly("ground_surface", [(rx, gy + 1), (rx + 2.2, gy + 1), (rx + 12.0, gy + 14), (rx + 9.2, gy + 14)], "#2A1C24", a=0.22)
        rx += 22.0
    # Perspectival hand-laid waterfront granite slabs (smaller near railing, broader in foreground!)
    rows = [
        (14, 12, 44, 0.20),
        (30, 16, 62, 0.22),
        (52, 20, 82, 0.24),
        (74, 16, 98, 0.20),
    ]
    for r_i, (dy, sh, avg_w, al) in enumerate(rows):
        sx = -10.0 + (r_i * 23) % 34
        k = 0
        while sx < PLACE_VB_W + 10:
            sw = avg_w + ((k * 17 + r_i * 29) % 24) - 10
            tone = "#CAB6A0" if (k + r_i) % 3 == 0 else ("#766056" if (k + r_i) % 3 == 1 else "#A48D7C")
            c.poly(
                "ground_surface",
                [(sx + 3, gy + dy), (sx + sw, gy + dy + 1), (sx + sw + 6, gy + dy + sh), (sx - 3, gy + dy + sh)],
                fill=tone,
                a=al,
            )
            sx += sw + 5.0
            k += 1
    # Subtle granite stone texture flecks across foreground promenade
    for i in range(42):
        fx_s = (i * 59 + 17) % 948 + 6
        fy_s = gy + 16 + ((i * 23 + 7) % 68)
        c.ellipse("ground_surface", fx_s, fy_s, 1.6 + (i % 3) * 0.7, 0.9, "#3A2B2A" if i % 2 == 0 else "#D8C6B2", a=0.22)
    # Warm Blue-Hour reflective puddle bounce pools
    c.ellipse("lit_night", 318, gy + 44, 78, 13, grad=rad_grad(318, gy + 44, 78, "#FFE0A4", "#7C92B8", 0.32, 0.0))
    c.ellipse("lit_night", 564, gy + 52, 72, 12, grad=rad_grad(564, gy + 52, 72, "#F8B888", "#5B6496", 0.30, 0.0))
    # Wind-blown autumn plane-tree leaves clustered organically near tree-pit grates & benches!
    for idx, (lx, dy) in enumerate([
        (198, 6), (206, 9), (218, 4), (228, 12), (234, 18), (258, 34),
        (304, 22), (344, 48), (356, 5), (392, 7), (418, 28), (506, 18),
        (526, 6), (558, 9), (664, 14), (674, 5), (684, 8), (696, 11),
        (718, 16), (728, 6), (738, 10), (748, 7), (758, 26), (794, 46),
        (824, 20), (886, 30), (142, 40), (620, 38),
    ]):
        lcol = "#D87E38" if idx % 3 == 0 else ("#EBB854" if idx % 3 == 1 else "#B8523A")
        c.ellipse("ground_surface", lx, gy + dy, 4.0, 1.9, lcol, a=0.84)


def _draw_near_street_and_park(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Richer Domino Park teal industrial crane gantry with sunlit diagonal bracing!
    gx = 608.0
    c.rect("near_street", gx, gy - 58, 5.0, 60, "#346472")
    c.rect("near_street", gx, gy - 58, 1.8, 60, "#70A8B6")
    c.rect("near_street", gx + 38, gy - 58, 5.0, 60, "#346472")
    c.rect("near_street", gx + 38, gy - 58, 1.8, 60, "#70A8B6")
    c.rect("near_street", gx - 8, gy - 60, 58, 6.0, "#468090", rx=1.0)
    c.rect("near_street", gx - 8, gy - 60, 58, 1.8, "#82BAC6")
    c.beam("near_street", gx + 2, gy - 54, gx + 40, gy - 26, 2.2, "#3C6E7C")
    c.beam("near_street", gx + 40, gy - 54, gx + 2, gy - 26, 2.2, "#3C6E7C")
    c.beam("near_street", gx + 2, gy - 26, gx + 40, gy - 8, 1.8, "#5A92A0")

    # Weathered cedar waterfront promenade railing
    c.rect("near_street", 186, gy - 18, 572, 3.0, "#9E7854")
    c.rect("near_street", 186, gy - 10, 572, 1.8, "#6E5238")
    rx = 192.0
    while rx < 756.0:
        c.rect("near_street", rx, gy - 18, 2.2, 19, "#5E4836")
        rx += 22.0

    # Sidewalk potted fern beside Domino mural
    c.rect("near_street", 46, gy - 9, 10, 9, "#A85E42", rx=1.0)
    c.path("near_street", f"M42,{gy - 10}Q46,{gy - 22},{51},{gy - 18}Q56,{gy - 24},{60},{gy - 10}Z", fill="#56804E")

    # Specialty coffee shop (left) with backlit Edison pendants & pastries preserved at Blue Hour!
    c.rect("near_street", 64, gy - 42, 112, 42, "#3B2F34")
    c.rect("near_street", 68, gy - 34, 42, 26, "#4A3A36", rx=2.0)
    c.rect("lit_night", 70, gy - 32, 38, 22, "#FFE09E", rx=1.5, a=0.92)
    for plx in (80, 96):
        c.rect("near_street", plx - 0.5, gy - 32, 1.0, 8, "#3B2F34")
        c.ellipse("near_street", plx, gy - 23.5, 3.0, 1.8, "#F2B862")
        # Crisp backlit silhouettes preserved at Blue Hour!
        c.rect("lit_night", plx - 0.5, gy - 32, 1.0, 8, "#3A2824", a=0.88)
        c.ellipse("lit_night", plx, gy - 23.8, 3.2, 1.8, "#6E3A26", a=0.88)
        c.ellipse("lit_night", plx, gy - 22.0, 1.8, 1.4, "#FFF8DE", a=0.96)
    c.rect("near_street", 75, gy - 14, 28, 2.0, "#8C5A3C")
    c.rect("lit_night", 75, gy - 14, 28, 2.0, "#5E3A26", a=0.90)
    for px in (78, 86, 94):
        c.ellipse("near_street", px, gy - 15.5, 2.6, 1.8, "#E6A85C")
        c.ellipse("lit_night", px, gy - 15.5, 2.6, 1.8, "#8A4E28", a=0.90)
    # Center mullion bar inside café window
    c.rect("lit_night", 88.2, gy - 32, 1.4, 22, "#3E2C28", a=0.80)
    c.rect("near_street", 118, gy - 34, 24, 34, "#5A3C32", rx=1.5)
    c.rect("lit_night", 121, gy - 30, 18, 16, "#FFE2A6", rx=1.0, a=0.88)
    c.rect("lit_night", 129.3, gy - 30, 1.2, 16, "#3E2C28", a=0.82)
    c.rect("lit_night", 121, gy - 22.5, 18, 1.2, "#3E2C28", a=0.82)
    c.ellipse("near_street", 137.5, gy - 11.0, 1.4, 1.4, "#DFB86C")  # brass doorknob
    c.rect("near_street", 129, gy - 50, 2.0, 4.0, "#C89B54")
    c.ellipse("near_street", 130, gy - 46, 3.6, 1.8, "#DFB86C")
    c.glow_halo(130, gy - 45, 18, "#FFE69E", "#E88E38", 0.72)
    c.poly("lit_night", [(68, gy + 2), (144, gy + 2), (170, gy + 30), (44, gy + 30)], grad=lin_grad(105, gy + 2, 105, gy + 30, "#FFD888", "#E88E38", 0.36, 0.0))
    c.scalloped_awning("near_street", 60, gy - 46, 120, 8.5, 8, "#D46A52", "#F7EBDA")
    # Chalkboard A-frame & bistro table w/ espresso cups + chair
    c.poly("near_street", [(156, gy), (160, gy - 14), (167, gy - 14), (169, gy)], "#363038")
    c.rect("near_street", 159.5, gy - 12, 6.2, 8.0, "#232028")
    c.rect("near_street", 160.8, gy - 9.5, 3.6, 0.9, "#EFE2CC", a=0.72)
    c.rect("near_street", 160.8, gy - 7.5, 2.8, 0.8, "#EFE2CC", a=0.60)
    c.rect("near_street", 184, gy - 11, 1.8, 12, "#383038")
    c.ellipse("near_street", 185, gy - 11, 8.5, 2.5, "#EFE2CC")
    c.rect("near_street", 183, gy - 14.5, 3.6, 2.8, "#F8F2EC", rx=0.6)
    c.rect("near_street", 174, gy - 14, 1.4, 14, "#342E36")
    c.rect("near_street", 174, gy - 6.5, 6.8, 1.4, "#342E36")
    c.rect("near_street", 179.4, gy - 6.5, 1.4, 6.5, "#342E36")

    # Right Vinyl & Bakery Storefront with backlit vinyl disc & LP sleeves preserved at Blue Hour!
    c.rect("near_street", 854, gy - 42, 102, 42, "#2D3C46")
    c.rect("near_street", 862, gy - 34, 52, 24, "#3A4E5C", rx=2.0)
    c.rect("lit_night", 864, gy - 32, 48, 20, "#FFD88E", rx=1.5, a=0.90)
    c.ellipse("near_street", 888, gy - 22, 7.5, 7.5, "#1E1B24")
    c.ellipse("near_street", 888, gy - 22, 2.6, 2.6, "#E06A4E")
    c.ellipse("lit_night", 888, gy - 22, 7.2, 7.2, "#1E1B24", a=0.90)
    c.ellipse("lit_night", 888, gy - 22, 2.4, 2.4, "#E06A4E", a=0.95)
    c.rect("near_street", 867, gy - 14, 42, 1.6, "#4A3A36")
    c.rect("lit_night", 867, gy - 14, 42, 1.6, "#3E2C26", a=0.88)
    for lx in (870, 875, 900, 905):
        lpc = "#C46848" if lx % 2 == 0 else "#4E8296"
        c.rect("near_street", lx, gy - 20, 3.8, 6.0, lpc)
        c.rect("lit_night", lx, gy - 20, 3.8, 6.0, lpc, a=0.90)
    c.rect("near_street", 844, gy - 56, 12, 1.8, "#2C3842")
    c.ellipse("near_street", 846, gy - 49, 5.2, 5.2, "#1E2832")
    c.ellipse("near_street", 846, gy - 49, 1.9, 1.9, "#E86E50")
    c.poly("lit_night", [(858, gy + 2), (924, gy + 2), (944, gy + 28), (842, gy + 28)], grad=lin_grad(892, gy + 2, 892, gy + 28, "#FFD888", "#E88E38", 0.34, 0.0))
    c.scalloped_awning("near_street", 852, gy - 45, 105, 8.0, 6, "#46768E", "#F4E8D4")

    # 3 SCULPTED BOTANICAL BEZIER LONDON PLANE TREES (ZERO ELLIPSE BLOBS!)
    c.botanical_tree(214, gy, 94, 40, 27, "#2E4832", "#527B48", "#8CB062", "#C8D67E", seed=3, bounce_glow=True)
    c.botanical_tree(686, gy, 98, 36, 30, "#6E3A22", "#B86C34", "#EAAC52", "#FCE08A", seed=9, bounce_glow=True)
    c.botanical_tree(742, gy, 102, 42, 29, "#2A4430", "#4A7546", "#86AA60", "#C0D07A", seed=15, bounce_glow=True)

    # Refined commuter bicycle (open spoked rims + frame + handlebars + saddle + FRONT BASKET!)
    bx = 776.0
    for wx in (bx - 10, bx + 10):
        c.ellipse("near_street", wx, gy - 6.5, 6.6, 6.6, "#282430")
        c.ellipse("near_street", wx, gy - 6.5, 4.9, 4.9, "#6E584E")
        c.beam("near_street", wx - 4.4, gy - 6.5, wx + 4.4, gy - 6.5, 0.7, "#A69E98", 0.75)
        c.beam("near_street", wx, gy - 10.9, wx, gy - 2.1, 0.7, "#A69E98", 0.75)
    c.beam("near_street", bx - 10, gy - 6.5, bx - 1, gy - 14.5, 1.5, "#D6664E")
    c.beam("near_street", bx - 1, gy - 14.5, bx + 8.5, gy - 14.5, 1.4, "#D6664E")
    c.beam("near_street", bx + 8.5, gy - 14.5, bx + 10, gy - 6.5, 1.4, "#2A2630")
    c.rect("near_street", bx - 3.6, gy - 16.5, 5.2, 1.6, "#2A2630", rx=0.6)
    c.rect("near_street", bx + 6.5, gy - 17.5, 4.4, 1.5, "#2A2630", rx=0.6)
    c.rect("near_street", bx + 9.2, gy - 15.8, 5.8, 4.6, "#B48654", rx=0.8)  # woven front basket!

    # Slatted Domino Park wooden benches with grounded under-bench shadows + coastal grass planter
    for bnx in (358.0, 524.0):
        c.ellipse("ground_surface", bnx + 18, gy + 2, 20, 3.2, "#241926", a=0.28)
        c.rect("near_street", bnx, gy - 11, 36, 3.2, "#A0744E", rx=0.8)
        c.rect("near_street", bnx, gy - 7, 36, 2.8, "#8A6242", rx=0.8)
        c.rect("near_street", bnx + 3, gy - 11, 2.2, 12, "#2E2A34")
        c.rect("near_street", bnx + 31, gy - 11, 2.2, 12, "#2E2A34")
    c.rect("near_street", 574, gy - 11, 28, 11, "#8A6242", rx=1.2)
    c.rect("near_street", 573, gy - 13, 30, 3.0, "#A67A54", rx=0.8)
    for gx, gh in [(578, 13), (584, 17), (590, 15), (596, 12)]:
        c.poly("near_street", [(gx - 2.6, gy - 12), (gx, gy - 12 - gh), (gx + 2.6, gy - 12)], "#688E56")

    # Classic dark-green NYC teardrop streetlamps with conical Blue-Hour light pools!
    for lx in (248, 438, 636, 832):
        c.rect("near_street", lx - 1.8, gy - 74, 3.6, 74, "#224638")
        c.rect("near_street", lx - 4.0, gy - 8, 8.0, 8, "#1A382C", rx=1.2)
        c.cable_quad("near_street", lx, gy - 72, lx + 8, gy - 79, lx + 14, gy - 73, 1.8, "#224638", steps=8)
        c.ellipse("near_street", lx + 14, gy - 70.5, 3.6, 2.6, "#FFF6D8")
        c.glow_halo(lx + 14, gy - 70.5, 24, "#FFE8A4", "#E89238", 0.80)
        # Soft conical light shaft + bright warm pool on promenade stonework
        c.poly(
            "lit_night",
            [(lx + 11, gy - 68), (lx + 17, gy - 68), (lx + 48, gy + 18), (lx - 20, gy + 18)],
            grad=lin_grad(lx + 14, gy - 68, lx + 14, gy + 18, "#FFE096", "#FFE096", 0.22, 0.0),
        )
        c.ellipse("lit_night", lx + 14, gy + 18, 52, 13, grad=rad_grad(lx + 14, gy + 18, 52, "#FFDC8C", "#E88E38", 0.36, 0.0))
        # Subtle warm twilight bokeh motes floating inside streetlamp cone
        for bx, by, br in [(lx + 6, gy - 44, 1.4), (lx + 22, gy - 32, 1.2), (lx + 10, gy - 16, 1.1)]:
            c.ellipse("lit_night", bx, by, br, br, "#FFF4CE", a=0.52)


def build_williamsburg() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/nyc/brooklyn/williamsburg",
        name="Williamsburg",
        subtitle="Brooklyn Waterfront · Williamsburg Bridge, Domino Refinery & East River",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_atmosphere(c)
    _draw_far_manhattan(c)
    _draw_east_river(c)
    _draw_williamsburg_bridge(c)
    _draw_waterfront_architecture(c)
    _draw_tactile_ground(c)
    _draw_near_street_and_park(c)
    return c.to_scene_dict()
