"""#014 Vancouver, Canada — v6.2 Master-Craft Pacific Northwest Editorial Plate.

Monument Valley x Studio Ghibli x Coal Harbour / Stanley Park Seawall illustration:
  - Luminous Pacific Northwest salmon-peach sunset w/ double light shafts, 4-bank coastal
    cumulus, cirrus streaks, soaring gulls, quadratic-Bezier crescent moon & 16 stars
  - Multi-strata snow-dusted North Shore Coast Mountains (The Lions twin granite peaks,
    Grouse Mountain, rocky scree couloirs, 2-band misty foothill forests, cloud wisps &
    twinkling hillside lights)
  - Unobstructed sage-green Lions Gate Suspension Bridge (Art Deco arched towers, backstays,
    catenary cables, suspenders & iconic glowing necklace lights at Blue Hour)
  - Brockton Point Lighthouse & keeper's cottage + carved First Nations cedar totem pole
    proudly framed beside Stanley Park rainforest firs & coastal sword ferns
  - Shimmering Burrard Inlet w/ inverted landmark reflections, orange-and-white SeaBus
    catamaran ferry, Harbour Air floatplane & cruising white sailboats
  - Canada Place's 5 sculpted curved PTFE sails (stay cables, arched convention hall
    promenade, twilight cyan-gold uplights), Harbour Centre UFO tower & 10 Vancouverism
    glass-curtain podium towers w/ mullions, balconies, sky-lobbies & rooftop terraces
  - Coal Harbour cedar Boathouse & Roastery pavilion (glulam trusses, shingled eaves,
    espresso bar glow, pendant lights, Edison bulbs, life-ring & stacked kayaks)
  - Stanley Park laid-granite seawall parapet, damp-misty promenade w/ cyclist icons on
    the terracotta bike lane, continuous rip-rap basalt seawall shoreline w/ curling
    seafoam & driftwood, bolted timber pier pilings & green-iron harbor globe lamps
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _douglas_fir(c: PlaceSceneCanvas, layer: str, bx: float, by: float, h: float, w: float, seed: int) -> None:
    """Multi-tiered asymmetrical Pacific Northwest Douglas fir / western red cedar w/ sword ferns."""
    c.ellipse("ground_surface", bx + 3, by + 2, w * 0.62, 3.8, "#1E2C30", a=0.22)
    c.rect(layer, bx - 2.6, by - h * 0.36, 5.2, h * 0.38, "#4A342A")
    c.rect(layer, bx - 2.6, by - h * 0.36, 1.8, h * 0.36, "#664A3B", a=0.58)
    tiers = 10
    for i in range(tiers):
        t = i / (tiers - 1)
        ty = by - h * (0.18 + t * 0.80)
        hw = (1.0 - t * 0.74) * w + ((i * 5 + seed * 3) % 4)
        skew = ((i + seed) % 3 - 1) * 2.2
        col = ["#193830", "#22483C", "#2E5C4A", "#3F735B"][min(3, i // 3)]
        c.path(
            layer,
            f"M{_r(bx)},{_r(ty - 14.5)}L{_r(bx + hw + skew)},{_r(ty + 6.5)}"
            f"Q{_r(bx + hw * 0.42)},{_r(ty + 2.8)},{_r(bx)},{_r(ty + 7.2)}"
            f"Q{_r(bx - hw * 0.42)},{_r(ty + 2.8)},{_r(bx - hw + skew)},{_r(ty + 6.5)}Z",
            fill=col,
        )
        c.path(
            layer,
            f"M{_r(bx)},{_r(ty - 14.5)}L{_r(bx - hw + skew)},{_r(ty + 6.5)}L{_r(bx - hw * 0.16)},{_r(ty + 1.8)}Z",
            fill=mix(col, "#FFE6C2", 0.24),
            a=0.46,
        )
    # Coastal sword-fern fronds hugging base of fir
    for sgn in (-1, 1):
        c.path(layer, f"M{_r(bx)},{_r(by)}Q{_r(bx + sgn * 8)},{_r(by - 9)},{_r(bx + sgn * 15)},{_r(by - 4)}Q{_r(bx + sgn * 8)},{_r(by - 2)},{_r(bx)},{_r(by)}Z", fill="#3A6A4A", a=0.88)


def _draw_sky_and_mountains(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 136, grad=lin_grad(0, 52, 0, 188, "#EE9E86", "#FFE9C2", 0.0, 0.56))
    c.rect("sky_haze", 0, 118, PLACE_VB_W, 66, grad=lin_grad(0, 118, 0, 184, "#FFE4C0", "#FFF2DA", 0.0, 0.30))
    c.poly("sky_haze", [(248, 0), (412, 0), (508, 184), (312, 184)], grad=lin_grad(330, 0, 412, 184, "#FFE8BE", "#FFE8BE", 0.15, 0.0))
    c.poly("sky_haze", [(536, 0), (654, 0), (724, 184), (598, 184)], grad=lin_grad(600, 0, 664, 184, "#FFDCC0", "#FFDCC0", 0.10, 0.0))
    for cx, cy, cw, ch, col, al in [
        (164, 22, 186, 4.2, "#FFE8D2", 0.32), (382, 34, 148, 3.2, "#FFF2DE", 0.26),
        (548, 18, 136, 3.0, "#FDE4D0", 0.24), (664, 28, 174, 4.0, "#FCDED0", 0.28),
        (832, 24, 136, 3.4, "#FCD6C4", 0.25),
    ]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(156, 56, 224, 28, "#9B90B4", "#D69FA8", "#FDE6CA", a=0.46, seed=4)
    c.cumulus_bank(784, 52, 228, 28, "#9488AA", "#CC98A4", "#FCE0C6", a=0.44, seed=9)
    c.cumulus_bank(396, 66, 152, 18, "#ACA0BE", "#E4B4B2", "#FFEBD0", a=0.28, seed=14)
    c.cumulus_bank(610, 72, 128, 16, "#ACA2C0", "#E2B6B0", "#FFEAD0", a=0.22, seed=21)
    for gx, gy_b, gs in [(312, 54, 0.85), (336, 46, 0.72), (618, 48, 0.82), (484, 38, 0.62), (710, 58, 0.56)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#46425A", a=0.52)
    # Quadratic-Bezier crescent moon (zero cutout disc in Golden Hour!) & 16 twilight stars
    c.path("lit_night", "M602.5,18.5Q593.0,25.5,603.5,32.5Q611.5,33.0,613.0,29.0Q602.0,30.0,602.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(602, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (108, 18), (264, 14), (424, 22), (546, 14), (748, 24), (882, 14), (352, 30), (506, 10),
        (674, 28), (192, 34), (468, 20), (818, 22), (308, 24), (640, 36), (446, 12), (710, 14),
    ]):
        sr = 1.4 if i % 3 == 0 else (0.95 if i % 2 == 0 else 1.15)
        c.ellipse("lit_night", sx, sy, sr, sr, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # ===== Multi-strata North Shore Coast Mountains + Snow-Dusted Twin Peaks of THE LIONS! =====
    c.path(
        "far_horizon",
        "M0,180L64,134L118,124L168,142L218,118L268,104L308,126L348,88L374,110L402,84L448,122L504,102L548,118L592,126L676,96L748,124L834,112L910,122L964,116L964,180Z",
        grad=lin_grad(480, 84, 480, 180, "#6E829C", "#3A4E64"),
    )
    # Deep sculpted ridge shadow faces & secondary alpine rocky ribs
    for f_pts in [
        [(118, 124), (168, 142), (164, 178), (112, 178)],
        [(268, 104), (308, 126), (302, 178), (262, 178)],
        [(348, 88), (374, 110), (376, 178), (344, 178)],
        [(402, 84), (448, 122), (456, 178), (400, 178)],
        [(504, 102), (548, 118), (544, 178), (500, 178)],
        [(676, 96), (748, 124), (742, 178), (672, 178)],
        [(834, 112), (910, 122), (904, 178), (830, 178)],
    ]:
        c.poly("far_horizon", f_pts, "#2A3C50", a=0.40)
    # Curved sunlit snowfields & couloir gullies cascading down alpine granite + rocky scree bands
    for px, py, pw in [(268, 104, 28), (348, 88, 26), (402, 84, 28), (504, 102, 30), (676, 96, 36), (834, 112, 28)]:
        c.path("far_horizon", f"M{_r(px)},{_r(py)}Q{_r(px - pw * 0.45)},{_r(py + 12)},{_r(px - pw * 0.72)},{_r(py + 28)}L{_r(px - pw * 0.35)},{_r(py + 21)}L{_r(px - 6)},{_r(py + 30)}L{_r(px + 2)},{_r(py + 17)}L{_r(px + pw * 0.28)},{_r(py + 24)}Q{_r(px + pw * 0.40)},{_r(py + 12)},{_r(px + pw * 0.56)},{_r(py + 19)}Z", fill="#FAF4F6", a=0.86)
        c.path("far_horizon", f"M{_r(px)},{_r(py)}L{_r(px + 2)},{_r(py + 17)}L{_r(px + pw * 0.56)},{_r(py + 19)}Z", fill="#C2CEE0", a=0.58)
        for sc_i in range(3):
            c.poly("far_horizon", [(px - 8 + sc_i * 7, py + 24 + sc_i * 4), (px - 2 + sc_i * 7, py + 22 + sc_i * 4), (px + 1 + sc_i * 7, py + 32 + sc_i * 4)], "#2A3B4E", a=0.28)
    # Drifting mid-mountain valley cloud wisps + 2-band misty foothill evergreen ridges
    for wx_c, wy_c, ww_c in [(220, 134, 128), (464, 138, 146), (728, 132, 132), (350, 144, 96)]:
        c.ellipse("far_horizon", wx_c, wy_c, ww_c * 0.5, 5.2, "#FCEEE4", a=0.28)
    c.path("far_horizon", "M0,180L0,152Q140,142,290,156Q490,142,680,154Q820,146,964,154L964,180Z", fill="#3A5458", a=0.72)
    for ti in range(40):
        tx = ti * 24.5 + _pseudo(ti, 8.9) * 6.0
        th = 6.5 + _pseudo(ti, 3.1) * 5.5
        c.poly("far_horizon", [(tx, 158 - th), (tx + 5.8, 160), (tx - 5.8, 160)], "#334F50", a=0.62)
    c.rect("far_horizon", 0, 148, PLACE_VB_W, 34, grad=lin_grad(0, 148, 0, 182, "#FCEEE4", "#FCEEE4", 0.0, 0.36))
    for i in range(36):
        c.ellipse("lit_night", 42 + i * 24.5 + _pseudo(i, 4.1) * 12.0, 158 + _pseudo(i, 7.3) * 14.0, 1.2, 1.0, "#FFE4A8", a=0.72)
    c.path("far_horizon", "M0,180L0,164Q180,158,360,168Q620,158,964,168L964,180Z", fill="#294840", a=0.88)
    for ti in range(48):
        tx = ti * 20.5 + _pseudo(ti, 2.7) * 5.0
        th = 10.0 + _pseudo(ti, 6.2) * 9.5
        c.poly("far_horizon", [(tx, 174 - th), (tx + 6.8, 176), (tx - 6.8, 176)], "#1E3C34" if ti % 2 == 0 else "#2E5448", a=0.88)

    # ===== UNOBSTRUCTED LIONS GATE SUSPENSION BRIDGE (x=54..186 in open western channel!) =====
    for bx_t in (84.0, 158.0):
        c.rect("far_horizon", bx_t - 4.0, 126, 8.0, 54, "#6C9A8E")
        c.rect("far_horizon", bx_t - 4.0, 126, 2.2, 54, "#9AC6B8", a=0.62)
        for by_x in (134, 146, 158):
            c.rect("far_horizon", bx_t - 3.4, by_x, 6.8, 2.0, "#4E786E")
        c.rect("far_horizon", bx_t - 5.0, 124, 10.0, 2.6, "#8AB6AA")
        c.ellipse("lit_night", bx_t, 123.0, 1.4, 1.4, "#FF7A6A", a=0.94)
        c.rect("mid_water", bx_t - 3.0, 180, 6.0, 18, "#6C9A8E", a=0.20)
    c.rect("far_horizon", 42, 160, 158, 2.4, "#5A887C")
    for seg_i in range(16):
        t0, t1 = seg_i / 16.0, (seg_i + 1) / 16.0
        x0, x1 = 84.0 + t0 * 74.0, 84.0 + t1 * 74.0
        y0 = 126.0 + 30.0 * (1.0 - (2.0 * t0 - 1.0) ** 2)
        y1 = 126.0 + 30.0 * (1.0 - (2.0 * t1 - 1.0) ** 2)
        c.beam("far_horizon", x0, y0, x1, y1, 1.15, "#74A294", a=0.86)
        if seg_i % 2 == 1:
            c.rect("far_horizon", x0 - 0.35, y0, 0.7, 160 - y0, "#6C9A8E", a=0.58)
            c.ellipse("lit_night", x0, y0, 1.05, 1.05, "#FFF2C8", a=0.92)
    c.beam("far_horizon", 84, 126, 42, 160, 1.0, "#74A294", a=0.78)
    c.beam("far_horizon", 158, 126, 200, 160, 1.0, "#74A294", a=0.78)
    for lx_n in range(48, 198, 16):
        c.ellipse("lit_night", lx_n, 159.4, 0.9, 0.9, "#FFF0C4", a=0.86)

    # ===== Burrard Inlet / Coal Harbour shimmering waters =====
    c.rect("mid_water", 0, 176, PLACE_VB_W, gy - 172, grad=lin_grad(0, 176, 0, gy, "#3E8CA4", "#1A566E"))
    c.rect("mid_water", 0, 176, PLACE_VB_W, 6, grad=lin_grad(0, 176, 0, 182, "#E8BC9E", "#3E8CA4", 0.24, 0.0))
    for i in range(40):
        c.wave_glint("mid_water", 24 + _pseudo(i, 2.3) * 912.0, 182 + _pseudo(i, 5.1) * 44.0, 22 + (i % 4) * 12, 1.3, "#DCF6FA", 0.34 + _pseudo(i, 8.7) * 0.22)
    for si in range(8):
        c.wave_glint("mid_water", 470 + (si % 3 - 1) * 20, 182 + si * 5.0, 28 + si * 4, 1.15, "#FFECC4", 0.26 - si * 0.022)


def _draw_boats_and_floatplane(c: PlaceSceneCanvas, wl: float) -> None:
    sbx, sby = 238.0, wl + 23.0
    c.poly("mid_water", [(sbx - 20, sby - 1), (sbx + 20, sby - 1), (sbx + 17, sby + 4.4), (sbx - 17, sby + 4.4)], "#2A3E4E")
    c.rect("mid_water", sbx - 16, sby - 2.0, 32, 2.0, "#D86838")
    c.rect("mid_water", sbx - 15, sby - 9.0, 30, 7.2, "#FAF4EC", rx=1.0)
    c.rect("mid_water", sbx - 16, sby - 10.2, 32, 1.8, "#D86838")
    for wx_s in range(int(sbx - 12), int(sbx + 12), 5):
        c.rect("mid_water", wx_s, sby - 7.4, 3.6, 3.2, "#3C4E5E")
        c.rect("lit_night", wx_s, sby - 7.4, 3.6, 3.2, "#F6BE54", a=0.94)
    c.ellipse("lit_night", sbx - 16.5, sby - 4.2, 1.0, 1.0, "#F45C50", a=0.92)
    c.ellipse("lit_night", sbx + 16.5, sby - 4.2, 1.0, 1.0, "#54E096", a=0.92)
    c.wave_glint("mid_water", sbx, sby + 5.6, 34, 1.5, "#E8FAFC", 0.50)
    c.wave_glint("lit_night", sbx, sby + 8.0, 34, 1.8, "#FFE0A2", 0.42)

    cx, wy = 640.0, wl + 22.0
    c.rect("mid_water", cx - 15, wy + 2.6, 30, 3.0, "#46525E", rx=1.4)
    c.beam("mid_water", cx - 6.5, wy + 2.6, cx - 4.2, wy - 3.6, 1.2, "#38424C")
    c.beam("mid_water", cx + 6.5, wy + 2.6, cx + 4.2, wy - 3.6, 1.2, "#38424C")
    c.path("mid_water", f"M{_r(cx - 21)},{_r(wy - 4.2)}L{_r(cx + 19)},{_r(wy - 5.2)}Q{_r(cx + 25)},{_r(wy - 4.2)},{_r(cx + 23)},{_r(wy - 1)}L{_r(cx - 19)},{_r(wy - 1)}Z", fill="#FAF4EC")
    c.rect("mid_water", cx - 11, wy - 3.8, 28, 1.8, "#2C7E82")
    c.poly("mid_water", [(cx - 21, wy - 4.2), (cx - 25, wy - 14.5), (cx - 18.5, wy - 14.5), (cx - 12.5, wy - 4.2)], "#E8B63E")
    c.rect("mid_water", cx - 4.5, wy - 9.4, 25, 2.2, "#FAF4EC", rx=0.8)
    c.rect("mid_water", cx + 6, wy - 6.8, 5.5, 2.4, "#3C4E5E", rx=0.5)
    c.ellipse("mid_water", cx + 23.6, wy - 2.8, 1.4, 5.4, "#38424C", a=0.45)
    c.wave_glint("mid_water", cx - 29, wy + 5.2, 28, 1.6, "#EAFBFF", 0.58)
    c.ellipse("lit_night", cx + 20, wy - 3.0, 1.9, 1.9, "#FFF4C4", a=0.95)

    for sx, sy, sc_b in [(336.0, wl + 18.0, 1.0), (734.0, wl + 14.0, 0.78)]:
        c.poly("mid_water", [(sx - 9 * sc_b, sy), (sx + 9 * sc_b, sy), (sx + 6.5 * sc_b, sy + 3.4 * sc_b), (sx - 6.5 * sc_b, sy + 3.4 * sc_b)], "#344656")
        c.poly("mid_water", [(sx, sy - 17 * sc_b), (sx + 8.5 * sc_b, sy - 1 * sc_b), (sx, sy - 1 * sc_b)], "#FAF4EC")
        c.poly("mid_water", [(sx - 0.8, sy - 13 * sc_b), (sx - 6.6 * sc_b, sy - 1 * sc_b), (sx - 0.8, sy - 1 * sc_b)], "#E4ECEE")
        c.wave_glint("mid_water", sx, sy + 4.4 * sc_b, 18 * sc_b, 1.1, "#E4FAFC", 0.44)


def _draw_skyline_and_canada_place(c: PlaceSceneCanvas) -> None:
    wl = 178.0
    # Left cluster shifted right (x=184..274) so Lions Gate Bridge (x=54..186) is 100% unobstructed!
    towers = [
        (184, 20, 56, "#6EA2A8"), (206, 22, 80, "#568A96"), (230, 22, 68, "#7BAEB4"), (254, 22, 94, "#4A7C8A"),
        (686, 22, 72, "#5C8E9A"), (710, 26, 98, "#4A7C8A"), (738, 22, 64, "#74A6AE"), (762, 24, 84, "#548694"),
        (788, 22, 58, "#6EA2A8"),
    ]
    for idx, (tx, tw, th, col) in enumerate(towers):
        c.rect("mid_landmark", tx, wl - th, tw, th, grad=lin_grad(tx, wl - th, tx + tw, wl, mix(col, "#FFF0DE", 0.24), mix(col, "#203240", 0.32)))
        c.rect("mid_landmark", tx, wl - th, 2.2, th, mix(col, "#FFF4E4", 0.38), a=0.60)
        for mx_m in range(int(tx + 5), int(tx + tw - 2), 5):
            c.rect("mid_landmark", mx_m, wl - th, 0.7, th, "#263846", a=0.22)
        if idx % 2 == 0:
            c.rect("mid_landmark", tx + 3.0, wl - th - 6.5, tw - 6, 6.5, mix(col, "#283846", 0.24))
            c.rect("mid_landmark", tx + 3.0, wl - th - 8.5, tw - 6, 2.0, "#90C6C4", a=0.70)
            c.ellipse("mid_landmark", tx + tw * 0.5, wl - th - 9.4, 4.0, 2.2, "#3A6452", a=0.84)
        else:
            c.poly("mid_landmark", [(tx, wl - th), (tx + tw, wl - th - 8.5), (tx + tw, wl - th)], mix(col, "#FFF0DE", 0.26))
        for by_t in range(int(wl - th + 9), int(wl - 8), 10):
            c.rect("mid_landmark", tx, by_t, tw, 1.0, "#DCECEF", a=0.24)
        # Glass podium base atrium + glowing sky-lobby amenity band!
        c.rect("mid_landmark", tx - 1, wl - 12, tw + 2, 12, mix(col, "#243846", 0.34))
        c.rect("lit_night", tx + 2, wl - 9, tw - 4, 6.0, "#F4C268", a=0.68)
        c.rect("lit_night", tx + 2, wl - int(th * 0.52), tw - 4, 2.2, "#BCEAF2", a=0.58)
        if th >= 94:
            c.glow_halo(tx + tw * 0.5, wl - th - 8.5, 7, "#FF8A7A", "#C84238", 0.74)
        for wy in range(int(wl - th + 6), int(wl - 14), 7):
            for wx in range(int(tx + 3), int(tx + tw - 4), 5):
                if (wx + wy + idx) % 3 != 0:
                    c.rect("lit_night", wx, wy, 2.6, 3.2, "#FFE2A2" if (wx + idx) % 4 != 0 else "#98DCE8", a=0.78)
        c.rect("mid_water", tx + 2, wl + 2, tw - 4, th * 0.24, col, a=0.20)
        c.wave_glint("lit_night", tx + tw * 0.5, wl + 6 + (idx % 3) * 5, tw * 0.85, 1.3, "#FFE0A4", 0.24)

    # Harbour Centre Lookout saucer deck (x=296)
    hcx = 296.0
    c.rect("mid_landmark", hcx - 12, wl - 86, 24, 86, "#5C7886")
    for fl_x in (-8, -2, 4, 9):
        c.rect("mid_landmark", hcx + fl_x, wl - 86, 1.2, 86, "#3C5260", a=0.44)
    c.ellipse("mid_landmark", hcx, wl - 88, 21, 7.2, "#FAF6EE")
    c.ellipse("mid_landmark", hcx, wl - 85, 16, 4.2, "#B8C4CE", a=0.55)
    c.rect("mid_landmark", hcx - 17, wl - 91.5, 34, 3.6, "#364C5A")
    c.rect("lit_night", hcx - 16, wl - 91.0, 32, 2.6, "#FFE8A8", a=0.94)
    c.rect("mid_landmark", hcx - 1.1, wl - 112, 2.2, 21, "#D8D4CC")
    c.glow_halo(hcx, wl - 112, 6, "#FF8A7A", "#C84238", 0.72)
    c.glow_halo(hcx, wl - 88, 22, "#FFE6A8", "#508EB4", 0.44)

    # ===== STAR LANDMARK: CANADA PLACE 5 BILLOWING WHITE PTFE SAILS (x=378..598!) =====
    cx0 = 382.0
    c.rect("mid_landmark", cx0 - 12, wl - 15, 216, 15, grad=lin_grad(cx0 - 12, wl - 15, cx0 + 204, wl, "#EDE6DC", "#9BA4AE"))
    c.rect("mid_landmark", cx0 - 12, wl - 17.5, 216, 2.5, "#FAF6EE")
    for ar_i in range(11):
        c.rect("mid_landmark", cx0 - 2 + ar_i * 18.5, wl - 10.0, 9.5, 7.0, "#3E5260", rx=2.6)
        c.rect("lit_night", cx0 - 1 + ar_i * 18.5, wl - 9.0, 7.5, 5.2, "#F2AE44", a=0.86, rx=1.8)
    for si in range(5):
        sx = cx0 + 6 + si * 39.0
        c.path("mid_landmark", f"M{_r(sx)},{_r(wl - 15)}Q{_r(sx + 10)},{_r(wl - 36)},{_r(sx + 18.5)},{_r(wl - 56)}Q{_r(sx + 27)},{_r(wl - 36)},{_r(sx + 37)},{_r(wl - 15)}Z", grad=lin_grad(sx, wl - 56, sx + 37, wl - 15, "#FCF8F4", "#C8D0DA"))
        c.path("mid_landmark", f"M{_r(sx + 18.5)},{_r(wl - 56)}Q{_r(sx + 27)},{_r(wl - 36)},{_r(sx + 37)},{_r(wl - 15)}L{_r(sx + 18.5)},{_r(wl - 15)}Z", fill="#AEB8C8", a=0.46)
        c.rect("mid_landmark", sx + 17.9, wl - 60, 1.2, 45, "#8894A2", a=0.56)
        c.beam("mid_landmark", sx + 18.5, wl - 56, sx + 3.0, wl - 15, 0.55, "#DCE4EC", a=0.64)
        c.beam("mid_landmark", sx + 18.5, wl - 56, sx + 34.0, wl - 15, 0.55, "#8A96A4", a=0.55)
        c.poly("lit_night", [(sx + 4, wl - 16), (sx + 18.5, wl - 52), (sx + 33, wl - 16)], grad=lin_grad(sx + 18.5, wl - 16, sx + 18.5, wl - 52, "#FFE6A8", "#74CBE0", 0.34, 0.16))
        c.poly("mid_water", [(sx + 4, wl + 2), (sx + 33, wl + 2), (sx + 18.5, wl + 25)], "#FAF4EC", a=0.28)
    c.wave_glint("lit_night", cx0 + 96, wl + 12, 146, 2.2, "#FFE0A4", 0.38)


def _draw_stanley_park_edge_and_roastery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Unobstructed Brockton Point Lighthouse + Keeper's Cottage + Cedar Totem (x=72..148!) =====
    tx_t = 74.0
    c.rect("mid_architecture", tx_t - 4.0, gy - 49, 8.0, 49, "#6E4E3A", rx=1.0)
    for ty_b, col_b in [(gy - 44, "#2A585A"), (gy - 35, "#B4443A"), (gy - 26, "#E8D8C0"), (gy - 17, "#2A585A")]:
        c.rect("mid_architecture", tx_t - 4.2, ty_b, 8.4, 4.0, col_b, a=0.92)
    c.poly("mid_architecture", [(tx_t - 14.5, gy - 42), (tx_t - 4, gy - 46), (tx_t - 4, gy - 38)], "#B4443A", a=0.94)
    c.poly("mid_architecture", [(tx_t + 14.5, gy - 42), (tx_t + 4, gy - 46), (tx_t + 4, gy - 38)], "#B4443A", a=0.94)
    # Carved thunderbird beak & eyes accent + base salal ferns
    c.poly("mid_architecture", [(tx_t - 1.5, gy - 43.5), (tx_t + 1.5, gy - 43.5), (tx_t, gy - 40.5)], "#E8C468")
    for sb_x in (tx_t - 8, tx_t + 8, 96, 140):
        c.ellipse("mid_architecture", sb_x, gy - 4, 6.8, 4.2, "#2E5442", a=0.88)
        c.ellipse("mid_architecture", sb_x - 2.0, gy - 5.2, 3.6, 2.4, "#4A7A58", a=0.72)

    lhx = 110.0
    c.rect("mid_architecture", lhx - 16, gy - 18, 48, 18, "#8E8A84")
    for s_i in range(4):
        c.rect("mid_architecture", lhx - 14 + s_i * 11, gy - 13, 9.0, 4.2, "#ACA69C", a=0.52)
    c.rect("mid_architecture", lhx + 9, gy - 32, 20, 14, "#FAF4EC")
    c.rect("mid_architecture", lhx + 24, gy - 43, 3.6, 11, "#9E5E4E")
    c.ellipse("sky_haze", lhx + 26, gy - 48, 4.2, 2.4, "#FAF2EA", a=0.22)
    c.poly("mid_architecture", [(lhx + 7, gy - 32), (lhx + 19, gy - 41), (lhx + 31, gy - 32)], "#B8423C")
    for cw_x in (lhx + 12, lhx + 21):
        c.rect("mid_architecture", cw_x, gy - 28, 4.8, 5.4, "#3A4854", rx=0.4)
        c.rect("lit_night", cw_x + 0.6, gy - 27.4, 3.6, 4.2, "#F6BE54", a=0.92)
    c.rect("mid_architecture", lhx - 7.5, gy - 64, 15, 46, "#FAF4EC", rx=1.2)
    c.rect("mid_architecture", lhx - 7.5, gy - 44, 15, 11.0, "#B8423C")
    c.rect("mid_architecture", lhx - 9.0, gy - 66, 18, 2.8, "#38444E")
    c.rect("mid_architecture", lhx - 5.5, gy - 74, 11, 8.0, "#38444E")
    c.rect("lit_night", lhx - 4.5, gy - 73, 9, 6.0, "#FFF6C8", a=0.96)
    c.poly("mid_architecture", [(lhx - 7.0, gy - 74), (lhx, gy - 82), (lhx + 7.0, gy - 74)], "#B8423C")
    c.glow_halo(lhx, gy - 70, 26, "#FFF0B8", "#E89238", 0.50)

    # ===== Coal Harbour Cedar Boathouse & Seawall Roastery (x=796..882, rich timber craft!) =====
    px, pw, ph = 796.0, 86.0, 50.0
    c.rect("mid_architecture", px, gy - ph, pw, ph, grad=lin_grad(px, gy - ph, px + pw, gy, "#8E684B", "#5E4230"))
    for p_i in range(11):
        c.rect("mid_architecture", px + 3 + p_i * 7.8, gy - ph, 1.3, ph, "#4A3224", a=0.45)
    c.rect("mid_architecture", px - 2, gy - 12, pw + 4, 12, "#4E382A")
    c.poly("mid_architecture", [(px - 8, gy - ph), (px + pw * 0.5, gy - ph - 22), (px + pw + 8, gy - ph)], grad=lin_grad(px, gy - ph - 22, px, gy - ph, "#46585E", "#2C3A3E"))
    for sh_r in range(5):
        c.rect("mid_architecture", px + 2 + sh_r * 6, gy - ph - 3.5 - sh_r * 3.8, pw - 4 - sh_r * 12, 1.0, "#243034", a=0.40)
    # Rooftop ventilation cupola & exposed glulam knee-braces
    c.rect("mid_architecture", px + pw * 0.5 - 7, gy - ph - 27, 14, 7, "#6E503B")
    c.poly("mid_architecture", [(px + pw * 0.5 - 9, gy - ph - 27), (px + pw * 0.5, gy - ph - 32), (px + pw * 0.5 + 9, gy - ph - 27)], "#384A50")
    for kb_x, sgn_k in [(px + 4, 1), (px + pw - 4, -1)]:
        c.beam("mid_architecture", kb_x, gy - ph + 12, kb_x + sgn_k * 10, gy - ph + 2, 2.2, "#4E382A")
    for sw_x in (px + 9, px + 34, px + 59):
        c.rect("mid_architecture", sw_x, gy - 34, 18, 22, "#384650", rx=0.8)
        c.poly("mid_architecture", [(sw_x + 1, gy - 13), (sw_x + 9, gy - 33), (sw_x + 13, gy - 33), (sw_x + 5, gy - 13)], "#C4E2F0", a=0.20)
        c.rect("lit_night", sw_x + 1, gy - 33, 16, 20, grad=rad_grad(sw_x + 9, gy - 23, 12, "#FFF2C0", "#E48C32", 0.94, 0.72))
        c.rect("mid_architecture", sw_x + 8.5, gy - 34, 1.0, 22, "#FAF4EC", a=0.68)
        c.rect("lit_night", sw_x + 8.5, gy - 33, 1.0, 20, "#3A281E", a=0.72)
        c.ellipse("lit_night", sw_x + 9, gy - 28, 1.8, 1.6, "#FFFCE4", a=0.92)
        c.rect("lit_night", sw_x + 2, gy - 17, 14, 3.8, "#4E3426", a=0.40)
    # Life-ring buoy + stacked kayaks + wooden A-frame espresso sign + Edison string bulbs!
    c.ellipse("mid_architecture", px + pw - 6, gy - 41, 4.2, 4.2, "#D84E44")
    c.ellipse("mid_architecture", px + pw - 6, gy - 41, 2.0, 2.0, "#FAF4EC")
    for ky_k, k_col in [(gy - 22, "#D8823A"), (gy - 14, "#3A7E86")]:
        c.path("mid_architecture", f"M{_r(px - 22)},{_r(ky_k)}Q{_r(px - 8)},{_r(ky_k - 4.5)},{_r(px + 2)},{_r(ky_k)}Q{_r(px - 8)},{_r(ky_k + 3.5)},{_r(px - 22)},{_r(ky_k)}Z", fill=k_col)
    for eb in range(7):
        c.ellipse("lit_night", px + 4 + eb * 13.0, gy - ph + 3.5, 1.6, 1.8, "#FFF4C4", a=0.92)


def _draw_seawall_rip_rap_and_cedars(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Lower Burrard Inlet tide water beneath seawall pier pilings
    c.rect("ground_surface", 0, gy + 32, PLACE_VB_W, 56, grad=lin_grad(0, gy + 32, 0, 320, "#2A7288", "#0E384C"))
    # Continuous Stanley Park rip-rap basalt seawall shoreline bank (NO floating rocks!)
    c.path("ground_surface", f"M0,{gy + 32}L960,{gy + 32}L960,{gy + 46}Q820,{gy + 52},640,{gy + 45}Q440,{gy + 53},260,{gy + 45}Q120,{gy + 51},0,{gy + 46}Z", fill="#3F444A")
    for bi in range(64):
        bx_r = 4.0 + _pseudo(bi, 1.9) * 952.0
        by_r = gy + 34.0 + _pseudo(bi, 5.4) * 11.0
        rx_r = 7.0 + _pseudo(bi, 8.2) * 11.0
        ry_r = 4.2 + _pseudo(bi, 2.6) * 5.0
        c.ellipse("ground_surface", bx_r, by_r, rx_r, ry_r, ["#484C52", "#5E6266", "#393E44", "#6D6C6A"][bi % 4], a=0.92)
        c.ellipse("ground_surface", bx_r - rx_r * 0.2, by_r - ry_r * 0.3, rx_r * 0.55, ry_r * 0.36, "#A4AAA8", a=0.32)
    # Seafoam surf wash curling continuously along the basalt shoreline edge!
    c.path("ground_surface", f"M0,{gy + 46}Q160,{gy + 52},320,{gy + 46}Q520,{gy + 53},720,{gy + 46}Q840,{gy + 51},960,{gy + 47}L960,{gy + 51}Q840,{gy + 55},720,{gy + 50}Q520,{gy + 57},320,{gy + 50}Q160,{gy + 56},0,{gy + 50}Z", fill="#E4FAFC", a=0.52)
    for i in range(36):
        c.wave_glint("ground_surface", 18 + _pseudo(i, 3.3) * 924.0, gy + 54 + _pseudo(i, 6.7) * 30.0, 22 + (i % 4) * 10, 1.35, "#DCF6FA", 0.34 + _pseudo(i, 9.1) * 0.16)
    for dl_x, dl_y, dl_w in [(136, gy + 43, 36), (426, gy + 44, 44), (772, gy + 42, 38)]:
        c.rect("ground_surface", dl_x, dl_y, dl_w, 4.8, "#8B7866", rx=2.2)
        c.rect("ground_surface", dl_x + 2, dl_y + 1.0, dl_w - 4, 1.4, "#B8A692", a=0.45)

    # Timber pier pilings emerging cleanly into deeper water w/ cross-bracing & tie-bolts
    piling_xs = list(range(48, 944, 90))
    for i, px in enumerate(piling_xs):
        if i < len(piling_xs) - 1 and i % 2 == 0:
            nx = piling_xs[i + 1]
            c.beam("ground_surface", px + 6, gy + 50, nx + 6, gy + 74, 3.0, "#3E2F26", a=0.72)
            c.beam("ground_surface", px + 6, gy + 74, nx + 6, gy + 50, 3.0, "#4E3C30", a=0.64)
        c.rect("ground_surface", px, gy + 28, 12, 60, grad=lin_grad(px, gy + 28, px + 12, gy + 88, "#6A503E", "#2C201A"))
        c.rect("ground_surface", px + 2, gy + 31, 8, 2.2, "#464C54")
        c.rect("ground_surface", px, gy + 62, 12, 26, "#1E2D2C", a=0.64)
        for bn_i in range(4):
            c.ellipse("ground_surface", px + 2.5 + (bn_i % 3) * 3.4, gy + 63 + bn_i * 3.2, 1.3, 1.0, "#C4C2B8", a=0.58)
        c.wave_glint("ground_surface", px + 6, gy + 68, 28, 1.8, "#E6FAFC", 0.56)

    # 2. Seawall concrete promenade, expansion joints, granite flecks & terracotta bike lane!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 32, grad=lin_grad(0, gy, 0, gy + 32, "#D4CDC2", "#9C968E"))
    for ej_x in range(48, 960, 64):
        c.rect("ground_surface", ej_x, gy, 1.0, 15.2, "#8A847C", a=0.38)
    for i in range(310):
        fx_g = 2.0 + _pseudo(i, 4.1) * 956.0
        fy_g = gy + 1.0 + _pseudo(i, 7.3) * 14.0
        c.rect("ground_surface", fx_g, fy_g, 7.5 + (i % 5) * 3.0, 2.0, ["#E4DDD2", "#8E8880", "#B4ACA2", "#C8C0B4"][i % 4], a=0.34, rx=0.6)
    c.rect("ground_surface", 0, gy + 16, PLACE_VB_W, 11.5, "#B2584E", a=0.84)
    for ax_c in (152, 480, 808):
        c.poly("ground_surface", [(ax_c, gy + 19), (ax_c + 10, gy + 21.8), (ax_c, gy + 24.6), (ax_c + 3, gy + 21.8)], "#FAF4EC", a=0.78)
    # Crisp painted white bicycle icons (hollow-feel wheels + diamond frame + bars/saddle!)
    for bx_ic in (312, 648):
        for wox in (-4.4, 4.4):
            c.ellipse("ground_surface", bx_ic + wox, gy + 23.0, 2.4, 2.0, "#FAF4EC", a=0.82)
            c.ellipse("ground_surface", bx_ic + wox, gy + 23.0, 1.3, 1.05, "#B2584E", a=0.90)
        c.beam("ground_surface", bx_ic - 4.4, gy + 23.0, bx_ic + 0.2, gy + 19.8, 0.85, "#FAF4EC", a=0.84)
        c.beam("ground_surface", bx_ic + 4.4, gy + 23.0, bx_ic + 1.6, gy + 19.6, 0.85, "#FAF4EC", a=0.84)
        c.beam("ground_surface", bx_ic - 1.4, gy + 20.0, bx_ic + 2.0, gy + 20.0, 0.85, "#FAF4EC", a=0.84)
    for dx_l in range(28, 940, 68):
        c.rect("ground_surface", dx_l, gy + 15.2, 26, 1.0, "#FAF4EC", a=0.56)
    # Irregular laid granite stone seawall parapet curb
    c.rect("ground_surface", 0, gy + 28.5, PLACE_VB_W, 5.2, "#464446")
    for ci in range(96):
        c.rect("ground_surface", ci * 10.0 + _pseudo(ci, 5.5) * 3.0, gy + 28.5, 8.5, 3.6, ["#B8B2A6", "#88847C", "#CEC8BE"][ci % 3], rx=0.8, a=0.60)
    for i in range(60):
        c.ellipse("ground_surface", _pseudo(i, 11.7) * 952.0, gy + 2.0 + _pseudo(i, 14.3) * 13.0, 2.2, 1.1, ["#D87C3E", "#C4543A", "#E6B44C"][i % 3], a=0.68)

    # 3. Sleek coastal dark-steel & tempered-glass seawall railing
    c.rect("near_street", 0, gy - 20, PLACE_VB_W, 2.6, "#2C343C")
    for rx_r in range(18, 960, 48):
        c.rect("near_street", rx_r, gy - 20, 2.4, 21, "#3A444E")
        if rx_r < 920:
            c.rect("near_street", rx_r + 3, gy - 17, 44, 14, "#BCE0E8", a=0.16)

    # 4. Vintage green-iron Vancouver harbor globe lamps w/ conical seawall & water pools!
    for lx in (186, 366, 546, 726, 868):
        c.rect("near_street", lx - 3.6, gy - 12, 7.2, 14, "#2F4F46", rx=1.2)
        c.rect("near_street", lx - 1.9, gy - 54, 3.8, 44, "#3B6256")
        c.rect("near_street", lx - 3.2, gy - 34, 6.4, 2.0, "#4B7A6C", rx=0.6)
        c.ellipse("near_street", lx, gy - 56.5, 4.6, 5.2, "#FAF4DE")
        c.glow_halo(lx, gy - 56.5, 22, "#FFE8A8", "#E89638", 0.56)
        c.ellipse("lit_night", lx, gy - 56.5, 4.2, 4.8, "#FFF8DC", a=0.98)
        c.ellipse("lit_night", lx, gy + 12, 44, 9.5, grad=rad_grad(lx, gy + 12, 44, "#FFDC94", "#E88E38", 0.24, 0.0))
        c.wave_glint("lit_night", lx, gy + 56 + (lx % 3) * 6, 32, 1.9, "#FFE09A", 0.44)

    for bx_s in (284, 612):
        c.rect("near_street", bx_s, gy - 14, 42, 3.0, "#9A724E", rx=0.6)
        c.rect("near_street", bx_s - 2, gy - 9, 46, 2.8, "#B48A62", rx=0.6)
        c.rect("near_street", bx_s + 2, gy - 13, 2.4, 13, "#2A2E36")
        c.rect("near_street", bx_s + 37, gy - 13, 2.4, 13, "#2A2E36")
    # Stanley Park trailhead wooden signpost & red-white cyclist bollards
    c.rect("near_street", 156, gy - 38, 2.6, 38, "#4E382A")
    c.poly("near_street", [(150, gy - 34), (170, gy - 34), (174, gy - 31.5), (170, gy - 29), (150, gy - 29)], "#2F584A")
    for b_col_x in (462, 764):
        c.rect("near_street", b_col_x - 2.0, gy - 16, 4.0, 16, "#FAF4EC", rx=0.8)
        c.rect("near_street", b_col_x - 2.0, gy - 12, 4.0, 3.2, "#C8423C")

    # 5. Frame-edge Douglas firs & western red cedars leaving Totem, Lighthouse & Roastery clear!
    for tx, th, tw, sd in [(14, 158, 32, 2), (44, 126, 22, 5), (946, 158, 32, 7), (916, 128, 24, 3)]:
        _douglas_fir(c, "near_street", tx, gy + 2, th, tw, sd)


def build_vancouver() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/vancouver",
        name="Vancouver",
        subtitle="Coal Harbour · The Lions, Lions Gate Bridge, Canada Place, Harbour Centre, SeaBus & Seawall",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_mountains(c)
    _draw_boats_and_floatplane(c, 178.0)
    _draw_skyline_and_canada_place(c)
    _draw_stanley_park_edge_and_roastery(c)
    _draw_seawall_rip_rap_and_cedars(c)
    return c.to_scene_dict()
