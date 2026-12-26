"""#022 Austin, Texas, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Lady Bird Lake & Texas Hill Country editorial craft:
  - Copper-magenta & amber Texas sunset with double diagonal light shafts, 3-bank cumulus,
    cirrus streaks, quadratic-Bezier crescent moon & 18 stars over cedar Hill Country ridges
  - Dense unmistakable Downtown Austin skyline across Lady Bird Lake (14+ glass towers w/
    mullions, penthouses & beacons): rose-granite TEXAS STATE CAPITOL dome, frosted-blue
    FROST BANK TOWER owl-glass crown & twin ears, cantilevered THE INDEPENDENT ("Jenga Tower"),
    and stepped sapphire SIXTH & GUADALUPE supertall spire!
  - Shore-to-shore CONGRESS AVENUE BRIDGE (7 sweeping parabolic concrete arches, vaulted shadow
    soffits, pier foam collars, railing pickets & golden streetlamp necklace reflected down into
    the lake!) + graceful S-ribbon TWILIGHT BAT EMERGENCE soaring out from beneath the arches!
  - Shimmering Lady Bird Lake with broken tower/sunset reflections, bright yellow KAYAK & teal
    SUP paddleboarder + shoreline reeds!
  - Ann & Roy Butler Hike-and-Bike Trail: undulating grassy bank, split-timber curb, cedar
    boardwalk deck w/ nail pairs, 360+ hash-scattered crushed decomposed-granite pebbles (ZERO
    brick grid!), Hill Country limestone boulders, bluebonnets, prickly-pear & coral red yucca!
  - Trailside live-oak & drooping bald-cypress framing with silver AIRSTREAM taco food trailer
    (aluminum seams, striped serving awning, warm window & chalkboard easel!), Edison festoon
    lights, wooden picnic table & vintage Austin park globe lamps w/ conical Blue-Hour pools!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _bat_silhouette(c: PlaceSceneCanvas, bx: float, by: float, sc: float, flap: float, layer: str = "near_street") -> None:
    """Delicate curved Mexican free-tailed bat silhouette soaring in the dusk emergence ribbon."""
    w = 6.2 * sc
    h = 2.6 * sc * flap
    c.path(
        layer,
        f"M{_r(bx - w)},{_r(by - h)}Q{_r(bx - w * 0.45)},{_r(by - h * 1.45)},{_r(bx)},{_r(by - 0.5 * sc)}"
        f"Q{_r(bx + w * 0.45)},{_r(by - h * 1.45)},{_r(bx + w)},{_r(by - h)}"
        f"Q{_r(bx + w * 0.5)},{_r(by + 0.6 * sc)},{_r(bx)},{_r(by + 1.2 * sc)}"
        f"Q{_r(bx - w * 0.5)},{_r(by + 0.6 * sc)},{_r(bx - w)},{_r(by - h)}Z",
        fill="#2E2634",
        a=0.80,
    )


def _bald_cypress(c: PlaceSceneCanvas, bx: float, gy: float, h: float, seed: int = 1) -> None:
    """Feathery drooping Texas bald cypress framing the Lady Bird Lake shoreline."""
    # Flared buttress trunk
    c.poly("near_street", [(bx - 5.5, gy + 2), (bx - 2.6, gy - h * 0.65), (bx + 2.6, gy - h * 0.65), (bx + 5.8, gy + 2)], "#584438")
    c.rect("near_street", bx - 1.8, gy - h * 0.65, 2.2, h * 0.65, "#7E6654", a=0.55)
    # Tiered feathery needle boughs w/ warm amber-sage sunset tips
    for tier in range(6):
        ty = gy - h * 0.28 - tier * (h * 0.125)
        tw = 30.0 - tier * 3.8
        col = ["#2B4F3B", "#3A6444", "#557C4C", "#7C9654"][min(3, tier // 2)]
        c.ellipse("near_street", bx, ty, tw * 0.55, 6.4, col)
        c.ellipse("near_street", bx - tw * 0.34, ty + 2.0, tw * 0.30, 4.8, mix(col, "#E6BE72", 0.22 if tier >= 3 else 0.0))
        c.ellipse("near_street", bx + tw * 0.34, ty + 2.4, tw * 0.28, 4.4, "#203B2C")
    # Delicate Spanish moss wisps hanging subtly below lower boughs
    for mx_o in (-10, 4, 12):
        c.rect("near_street", bx + mx_o + (seed % 2), gy - h * 0.42, 1.3, 12.0, "#7E907C", a=0.55, rx=0.6)


def _draw_sky_and_austin_skyline(c: PlaceSceneCanvas) -> None:
    wl = 178.0
    # Warm Texas Hill Country copper-magenta & amber-gold sunset wash + double shafts
    c.rect("sky_haze", 0, 22, PLACE_VB_W, 158, grad=lin_grad(0, 22, 0, 180, "#E4887C", "#FFE4B0", 0.0, 0.72))
    c.poly("sky_haze", [(204, 0), (364, 0), (464, 180), (264, 180)], grad=lin_grad(280, 0, 360, 180, "#FFE4B4", "#FFE4B4", 0.14, 0.0))
    c.poly("sky_haze", [(508, 0), (636, 0), (708, 180), (576, 180)], grad=lin_grad(572, 0, 640, 180, "#FFD4B8", "#FFD4B8", 0.10, 0.0))
    c.ellipse("sky_haze", 290, 134, 150, 150, grad=rad_grad(290, 134, 150, "#FFF4CE", "#F8A068", 0.34, 0.0))
    c.cirrus_streak(186, 28, 212, 4.0, "#FFE4CA", 0.30)
    c.cirrus_streak(448, 34, 156, 3.0, "#FFF2DE", 0.24)
    c.cirrus_streak(688, 24, 198, 3.6, "#FCD4CA", 0.28)
    c.cirrus_streak(832, 36, 128, 3.0, "#FCD6C4", 0.24)
    c.cumulus_bank(154, 58, 218, 22, "#9A84AA", "#D6949C", "#FDE0BA", a=0.40, seed=4)
    c.cumulus_bank(476, 48, 168, 18, "#AC92B4", "#E2A4A6", "#FFE8C4", a=0.26, seed=11)
    c.cumulus_bank(792, 52, 232, 24, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=9)
    # Quadratic-Bezier crescent moon (zero cutout disc!) & 18 stars
    c.path("lit_night", "M692.5,18.5Q683.0,25.5,693.5,32.5Q701.5,33.0,703.0,29.0Q692.0,30.0,692.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(692, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (98, 14), (218, 12), (326, 20), (424, 12), (534, 22), (624, 14), (748, 24), (886, 16),
        (158, 30), (288, 26), (382, 10), (484, 30), (578, 14), (656, 28), (824, 18), (924, 32),
        (456, 22), (792, 34),
    ]):
        c.ellipse("lit_night", sx, sy, 1.45 if i % 3 == 0 else 1.05, 1.45 if i % 3 == 0 else 1.05, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # Soft rolling Texas Hill Country distant cedar ridge behind skyline
    c.path(
        "far_horizon",
        "M0,178Q120,148,260,162Q380,154,500,166Q640,146,790,158Q890,152,964,164L964,180L0,180Z",
        fill="#6D6A86",
        a=0.64,
    )

    # ===== Plane 1: Dense Edge-to-Edge Austin Glass High-Rises (14 varied towers!) =====
    for tx, tw, th, base_c in [
        (114, 24, 42, "#546680"), (142, 26, 54, "#4A5C76"), (174, 26, 60, "#5A6C88"), (204, 30, 72, "#4F627E"),
        (238, 24, 52, "#586A86"), (338, 28, 68, "#4E607A"), (370, 30, 88, "#5D718C"), (404, 28, 66, "#4A5C78"),
        (434, 20, 56, "#566884"), (596, 26, 64, "#546682"), (626, 32, 86, "#4C607A"), (662, 28, 68, "#5A6E88"),
        (694, 30, 56, "#4E627C"), (728, 26, 46, "#586A84"),
    ]:
        c.rect("far_horizon", tx, wl - th, tw, th, base_c, a=0.88)
        c.rect("far_horizon", tx, wl - th, 2.2, th, "#FFDDB8", a=0.40)
        # Mechanical penthouse cap & red aviation beacon on taller towers
        c.rect("far_horizon", tx + tw * 0.2, wl - th - 4.5, tw * 0.6, 4.5, "#3E4C62", a=0.88)
        if th >= 70:
            c.ellipse("lit_night", tx + tw * 0.5, wl - th - 6.0, 1.3, 1.3, "#FF5848", a=0.90)
        # Vertical glass curtain-wall mullions + diagonal sunset sheen stripe
        for mx_i in range(int(tx + 5), int(tx + tw - 4), 6):
            c.rect("far_horizon", mx_i, wl - th + 3, 0.9, th - 6, "#88A8C0", a=0.22)
        c.poly("far_horizon", [(tx + 2, wl - th + 4), (tx + tw * 0.45, wl - th + 4), (tx + 2, wl - th + min(30, th * 0.55))], "#E6F2FA", a=0.14)
        for wy in range(int(wl - th + 7), int(wl - 8), 5):
            cols = max(2, int((tw - 6) // 5.5))
            cw = (tw - 8) / cols
            for ci in range(cols):
                if _pseudo(int(tx * 3 + wy * 7 + ci * 13), 4.1) < 0.42:
                    continue
                c.rect("lit_night", tx + 4 + ci * cw, wy, max(1.6, cw - 1.5), 2.3, "#FFE096" if ((ci + wy) % 2 == 0) else "#A8E0EE", a=0.72)

    # ===== Iconic Sunset-Pink Granite TEXAS STATE CAPITOL DOME (left-center, x=286!) =====
    cx, cy = 286.0, wl - 42.0
    c.rect("far_horizon", cx - 34, cy + 16, 68, 28, "#D49E8E")
    for px_c in range(int(cx - 28), int(cx + 30), 8):
        c.rect("far_horizon", px_c, cy + 18, 2.4, 24, "#E6BCB0", a=0.68)
    c.rect("far_horizon", cx - 18, cy + 2, 36, 16, "#E2B2A2")
    for dx_c in (-12, -5, 2, 9):
        c.rect("far_horizon", cx + dx_c, cy + 5, 3.2, 10, "#5E484A", a=0.62)
        c.rect("lit_night", cx + dx_c + 0.5, cy + 6, 2.2, 8, "#FFD888", a=0.72)
    c.path(
        "far_horizon",
        f"M{_r(cx - 16)},{_r(cy + 2)}Q{_r(cx - 14)},{_r(cy - 24)},{_r(cx)},{_r(cy - 26)}"
        f"Q{_r(cx + 14)},{_r(cy - 24)},{_r(cx + 16)},{_r(cy + 2)}Z",
        grad=lin_grad(cx - 15, cy - 26, cx + 15, cy + 2, "#F2C6B4", "#B87C70"),
    )
    for rib in (-10, -4, 0, 4, 10):
        c.beam("far_horizon", cx + rib, cy + 1, cx + rib * 0.14, cy - 24, 0.9, "#FAF0E6", a=0.58)
    c.rect("far_horizon", cx - 2.6, cy - 33, 5.2, 7.2, "#E8B8A4")
    c.rect("far_horizon", cx - 0.9, cy - 42, 1.8, 10.0, "#F6DE98")
    c.glow_halo(cx, cy - 22, 24, "#FFE4A6", "#F09A48", 0.36)

    # ===== Iconic FROST BANK TOWER (frosted blue-glass stepped OWL CROWN!) =====
    fx, fw, fy = 456.0, 34.0, wl - 104.0
    c.rect("far_horizon", fx, fy + 26, fw, 78, grad=lin_grad(fx, fy, fx + fw, fy, "#7DB6C8", "#426E84"))
    c.poly("far_horizon", [(fx + 2, fy + 26), (fx + 7, fy + 10), (fx + fw - 7, fy + 10), (fx + fw - 2, fy + 26)], "#9AD0DE")
    c.poly("far_horizon", [(fx + 7, fy + 10), (fx + 10, fy - 4), (fx + fw - 10, fy - 4), (fx + fw - 7, fy + 10)], "#B6E2EC")
    c.poly("far_horizon", [(fx + 10, fy - 4), (fx + 12, fy - 15), (fx + 16, fy - 4)], "#D8F4FA")
    c.poly("far_horizon", [(fx + fw - 16, fy - 4), (fx + fw - 12, fy - 15), (fx + fw - 10, fy - 4)], "#D8F4FA")
    c.rect("lit_night", fx + 8, fy + 12, fw - 16, 10, "#C4F2FF", a=0.78)
    c.glow_halo(fx + fw * 0.5, fy + 6, 26, "#C4F4FF", "#4E90B0", 0.32)
    for wy in range(int(fy + 30), int(wl - 6), 7):
        c.rect("far_horizon", fx + 2, wy, fw - 4, 1.3, "#A6D4E0", a=0.40)
        if wy % 14 == 0:
            c.rect("lit_night", fx + 4, wy + 2, fw - 8, 2.8, "#FFE296", a=0.70)

    # ===== Iconic THE INDEPENDENT ("Jenga Tower" — shifting cantilevered cubes!) =====
    jx, jw = 504.0, 26.0
    cur_y = wl
    for _, th, shift in [(0, 18, 0), (18, 16, -4), (34, 18, 3), (50, 18, -3), (68, 18, 4), (86, 16, -2)]:
        cur_y -= th
        c.rect("far_horizon", jx + shift, cur_y, jw, th, grad=lin_grad(jx + shift, cur_y, jx + shift + jw, cur_y, "#84A4BC", "#4B647C"))
        c.rect("far_horizon", jx + shift, cur_y, jw, 1.6, "#C4DCE8", a=0.48)
        c.rect("lit_night", jx + shift + 4, cur_y + 5, jw - 8, 3.0, "#FFE4A2" if (int(cur_y) % 2 == 0) else "#B6E8F6", a=0.72)

    # ===== Iconic SIXTH & GUADALUPE (tall stepped sapphire-glass supertall spire!) =====
    sux, suw, suh = 548.0, 28.0, 118.0
    c.rect("far_horizon", sux, wl - suh + 18, suw, suh - 18, grad=lin_grad(sux, wl - suh, sux + suw, wl - suh, "#6B96BA", "#385878"))
    c.poly("far_horizon", [(sux + 2, wl - suh + 18), (sux + 6, wl - suh), (sux + suw - 4, wl - suh), (sux + suw - 2, wl - suh + 18)], "#8CB8DA")
    c.rect("far_horizon", sux + 12.5, wl - suh - 14, 2.4, 15, "#DCEEF8")
    c.ellipse("lit_night", sux + 13.7, wl - suh - 15, 1.5, 1.5, "#FF5848", a=0.92)
    c.rect("lit_night", sux + 5, wl - suh + 4, suw - 10, 4.0, "#BCEEFF", a=0.78)
    for wy in range(int(wl - suh + 24), int(wl - 8), 8):
        c.rect("lit_night", sux + 4, wy, suw - 8, 2.6, "#A6E2F6" if wy % 16 == 0 else "#FFE096", a=0.64)

    # Lush continuous leafy river shoreline bank + serrated north-shore cypress tufts & waterfront lights!
    c.path("far_horizon", f"M0,{wl}Q140,{wl - 14},320,{wl - 4}Q580,{wl - 12},964,{wl - 2}L964,{wl + 4}L0,{wl + 4}Z", fill="#2D4C42", a=0.94)
    for i in range(44):
        tx_s = 12.0 + _pseudo(i, 4.7) * 936.0
        c.ellipse("far_horizon", tx_s, wl - 4.0 - _pseudo(i, 8.1) * 5.0, 9.0 + (i % 4) * 3.0, 5.2 + (i % 3) * 1.6, "#244036" if i % 2 == 0 else "#385A4A", a=0.90)
        if i % 3 == 0:
            c.ellipse("lit_night", tx_s + 2.0, wl - 1.5, 1.3, 1.1, "#FFD888", a=0.72)


def _draw_lady_bird_lake_and_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wl = 178.0
    # ===== Lady Bird Lake Shimmering Teal-Copper Water =====
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl + 2, grad=lin_grad(0, wl, 0, gy, "#3B7E96", "#1C4F68"))
    for rx, rw, rcol in [(286, 18, "#F2B68E"), (472, 22, "#9CE2F2"), (516, 16, "#FFE2A6"), (562, 18, "#9AD8EE"), (386, 16, "#D8A688"), (630, 18, "#8ED2E6")]:
        for i in range(8):
            c.wave_glint("mid_water", rx + ((i * 7) % 5) - 2, wl + 4 + i * 5.8, rw - i * 1.1, 1.35, rcol, 0.38 - i * 0.035)
    for wx, wy, wl_g in [
        (82, 206, 36), (112, 194, 42), (178, 214, 38), (218, 212, 48), (274, 218, 42), (344, 204, 52),
        (430, 220, 44), (506, 210, 40), (598, 216, 46), (676, 206, 44), (764, 202, 54), (866, 218, 42),
    ]:
        c.wave_glint("mid_water", wx, wy, wl_g, 1.3, "#DCF4FA", 0.38)
    for ri_w in range(68):
        c.wave_glint("mid_water", 18.0 + _pseudo(ri_w, 3.8) * 924.0, 198.0 + _pseudo(ri_w, 7.2) * 26.0, 14.0 + (ri_w % 4) * 8.0, 0.9, "#C6EEF8" if ri_w % 2 == 0 else "#F4CFA8", 0.30)
    for gi_n in range(38):
        c.wave_glint("lit_night", 24.0 + _pseudo(gi_n, 2.9) * 912.0, 198.0 + _pseudo(gi_n, 6.4) * 25.0, 7.0 + (gi_n % 3) * 4.0, 0.95, "#FFE096" if gi_n % 2 == 0 else "#A6E2F6", 0.42)

    # ===== Hero Landmark: CONGRESS AVENUE BRIDGE spanning edge-to-edge across Lady Bird Lake! =====
    by = 192.0
    c.rect("mid_landmark", 0, by - 5.0, PLACE_VB_W + 4, 6.2, "#E4DAC6")
    c.rect("mid_landmark", 0, by - 5.4, PLACE_VB_W + 4, 1.4, "#F6EEE0")
    c.rect("mid_landmark", 0, by + 1.2, PLACE_VB_W + 4, 2.2, "#A69B8A")
    span_w = 132.0
    for i in range(8):
        px = 16.0 + i * span_w
        c.rect("mid_landmark", px - 7.5, by + 1.0, 15.0, gy - by + 2, grad=lin_grad(px - 7.5, by, px + 7.5, by, "#DDD2BE", "#9E9282"))
        c.wave_glint("mid_water", px, by + 24.0, 22.0, 1.6, "#E2FCFF", 0.56)
        if i < 7:
            ax0, ax1 = px + 7.5, px + span_w - 7.5
            acx = (ax0 + ax1) * 0.5
            c.path("mid_landmark", f"M{_r(ax0)},{_r(by + 16)}Q{_r(acx)},{_r(by - 2)},{_r(ax1)},{_r(by + 16)}L{_r(ax1)},{_r(by + 1.0)}L{_r(ax0)},{_r(by + 1.0)}Z", fill="#C8BDA8")
            c.path("mid_landmark", f"M{_r(ax0 + 4)},{_r(by + 16)}Q{_r(acx)},{_r(by + 1.5)},{_r(ax1 - 4)},{_r(by + 16)}Q{_r(acx)},{_r(by + 5.5)},{_r(ax0 + 4)},{_r(by + 16)}Z", fill="#4E4C58", a=0.52)
    # Bridge pedestrian guardrail & pickets + golden streetlamp necklace!
    c.rect("mid_landmark", 0, by - 9.0, PLACE_VB_W + 4, 1.4, "#5A5452")
    for rx_p in range(6, int(PLACE_VB_W), 14):
        c.rect("mid_landmark", rx_p, by - 8.8, 0.9, 4.0, "#5A5452", a=0.72)
    for lx in range(82, 920, 66):
        c.rect("mid_landmark", lx - 0.9, by - 19, 1.8, 14, "#3A3638")
        c.ellipse("lit_night", lx, by - 20.5, 2.4, 2.4, "#FFF2BA")
        c.glow_halo(lx, by - 20.5, 13, "#FFD882", "#EA8838", 0.50)
        c.wave_glint("lit_night", lx, by + 26, 8.0, 2.2, "#FFD888", 0.44)

    # ===== ICONIC AUSTIN DUSK BAT EMERGENCE sweeping in a graceful S-ribbon! =====
    for i in range(26):
        t = i / 25.0
        bx = 418.0 + t * 264.0 + math.sin(t * 7.5) * 14.0
        by_b = 198.0 - t * 148.0 - math.sin(t * 4.8) * 12.0
        sc = 0.54 + (i % 4) * 0.14
        flap = 0.65 + ((i * 3) % 5) * 0.14
        _bat_silhouette(c, bx, by_b, sc, flap, layer="near_street")
        if i % 2 == 0:
            _bat_silhouette(c, bx + 11.0, by_b + 7.0, sc * 0.78, 0.9, layer="near_street")

    # Bright coral-yellow KAYAK w/ paddler gliding across open channel
    kx, ky = 332.0, 221.0
    c.path("mid_water", f"M{_r(kx - 20)},{_r(ky)}Q{_r(kx)},{_r(ky - 4.2)},{_r(kx + 20)},{_r(ky)}Q{_r(kx)},{_r(ky + 3.4)},{_r(kx - 20)},{_r(ky)}Z", fill="#F2BA3E")
    c.ellipse("mid_water", kx - 1, ky - 6.8, 1.8, 2.0, "#3A363E")
    c.rect("mid_water", kx - 2.8, ky - 5.0, 3.6, 4.6, "#E25C48", rx=0.8)
    c.beam("mid_water", kx - 10, ky - 7, kx + 10, ky + 1.5, 1.0, "#362C28")
    c.wave_glint("mid_water", kx - 22, ky + 3.2, 24, 1.1, "#E8FCFF", 0.56)

    # Teal STAND-UP PADDLEBOARD (SUP) w/ paddler gliding near right arches!
    px_s, py_s = 602.0, 222.0
    c.ellipse("mid_water", px_s, py_s, 17.0, 2.4, "#2BA8B2")
    c.rect("mid_water", px_s - 1.6, py_s - 13.0, 3.2, 12.2, "#384654", rx=0.8)
    c.ellipse("mid_water", px_s, py_s - 15.2, 1.9, 2.0, "#382E2E")
    c.beam("mid_water", px_s - 2.5, py_s - 9.0, px_s + 5.8, py_s + 2.0, 0.95, "#362A24")
    c.wave_glint("mid_water", px_s - 18, py_s + 2.8, 20, 1.0, "#E4FCFF", 0.50)

    # Shoreline cattails & reeds tucking along left and right banks
    for rx_r in (104, 112, 122, 838, 846, 856):
        rh = 10.0 + (rx_r % 5) * 2.2
        c.rect("mid_water", rx_r, gy - rh - 1, 1.2, rh + 2, "#3D6038")
        c.ellipse("mid_water", rx_r + 0.6, gy - rh, 1.4, 3.0, "#6E4A32")


def _draw_granite_trail_live_oaks_and_bluebonnets(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Ann & Roy Butler Decomposed-Granite Hike-and-Bike Trail + Boardwalk Deck! =====
    c.path(
        "ground_surface",
        f"M0,{gy - 2}Q240,{gy - 8},480,{gy - 1}Q720,{gy + 4},964,{gy - 4}L964,{gy + 16}L0,{gy + 16}Z",
        fill="#5C7C46",
    )
    # Warm crushed peach-ochre decomposed-granite Texas running trail (ZERO brick grid!)
    c.rect("ground_surface", 0, gy + 12, PLACE_VB_W, 80, grad=lin_grad(0, gy + 12, 0, 320, "#DFC8A6", "#B69C78"))
    # 660+ hash-scattered tactile decomposed-granite pebbles & fallen live oak leaves!
    for i in range(660):
        px = 2.0 + _pseudo(i, 3.3) * 956.0
        py = gy + 14.0 + _pseudo(i, 7.7) * 74.0
        c.rect("ground_surface", px, py, 2.4 + (i % 4) * 1.5, 1.3, ["#EFE0C6", "#9E8668", "#C8B08E"][i % 3], a=0.40, rx=0.5)
    for li in range(28):
        lx_o = (16.0 + _pseudo(li, 5.1) * 190.0) if li % 2 == 0 else (760.0 + _pseudo(li, 6.2) * 184.0)
        ly_o = gy + 14.0 + _pseudo(li, 8.8) * 62.0
        c.ellipse("ground_surface", lx_o, ly_o, 2.4, 1.0, "#7C7E48" if li % 2 == 0 else "#B89A58", a=0.66)
    # Split-timber rustic trail curb edging grassy bank
    c.rect("ground_surface", 0, gy + 11, PLACE_VB_W, 3.2, "#7C5E42", a=0.86)
    # Sleek horizontal lakeside cedar overlook deck flush against shoreline bank (zero vertical picket fence!)
    c.rect("ground_surface", 412, gy + 9.0, 136, 14.0, "#8B6440", rx=0.8)
    for py_b in range(4):
        c.rect("ground_surface", 414, gy + 10.0 + py_b * 3.1, 132, 2.2, "#B48A62" if py_b % 2 == 0 else "#9E7650", rx=0.4)
    c.rect("ground_surface", 412, gy + 22.8, 136, 2.8, "#523B28")
    c.rect("ground_surface", 414, gy + 25.4, 132, 2.2, "#32241E", a=0.22)
    for px_d in (413, 545):
        c.rect("ground_surface", px_d, gy + 7.5, 3.2, 16.0, "#5E432C", rx=0.5)

    # Pale Hill Country limestone boulders tucked along shoreline bank!
    for bx, bw, bh in [(152, 22, 10), (176, 16, 8), (378, 18, 9), (748, 24, 11), (776, 18, 8.5)]:
        c.path("ground_surface", f"M{_r(bx - bw * 0.5)},{_r(gy + 10)}L{_r(bx - bw * 0.34)},{_r(gy + 10 - bh)}L{_r(bx + bw * 0.2)},{_r(gy + 10 - bh * 1.1)}L{_r(bx + bw * 0.52)},{_r(gy + 10)}Z", fill="#CFC6B4")
        c.poly("ground_surface", [(bx + bw * 0.1, gy + 10 - bh * 1.08), (bx + bw * 0.52, gy + 10), (bx + bw * 0.08, gy + 10)], "#9E9484", a=0.45)

    # ===== Native Texas Xeriscape: Prickly Pear, Red Yucca, Bluebonnets & Indian Paintbrush =====
    for fx in (198, 212, 224, 246, 336, 348, 356, 368, 568, 580, 668, 682, 696, 714, 728, 792):
        fy = gy + 6.0 + ((fx * 7) % 5)
        c.rect("ground_surface", fx - 0.6, fy - 7.5, 1.2, 8.0, "#38603A")
        is_pb = fx in (336, 568, 792)
        c.ellipse("ground_surface", fx, fy - 9.0, 2.3, 4.2, "#DC523C" if is_pb else "#2F58A8")
        c.ellipse("ground_surface", fx, fy - 11.8, 1.4, 1.5, "#F8BE68" if is_pb else "#F8F4F0")
    for ppx in (284.0, 742.0):
        for ox, oy, rx_p, ry_p, col in [(0, -4, 4.6, 6.2, "#3C6E44"), (-5.2, -10, 3.8, 5.0, "#4B8050"), (5.0, -9, 3.6, 4.8, "#325F3C")]:
            c.ellipse("ground_surface", ppx + ox, gy + 8 + oy, rx_p, ry_p, col)
        c.ellipse("ground_surface", ppx - 5.2, gy - 6.8, 1.5, 1.6, "#D84862")
    for yx in (306.0, 766.0):
        for dx_y in (-6, -2, 2, 6):
            c.beam("ground_surface", yx, gy + 8, yx + dx_y, gy - 2, 1.1, "#4E7848")
        c.beam("ground_surface", yx, gy + 8, yx + 1.5, gy - 12, 1.0, "#8E4A42")
        for by_y in (-11, -8, -5):
            c.ellipse("ground_surface", yx + 1.6, gy + by_y, 1.8, 1.4, "#E25C48")

    # ===== Silver AIRSTREAM Taco Food Trailer + Chalkboard Easel (left trailside, x=140..216!) =====
    ax_t, ay_t = 178.0, gy + 11.5
    c.ellipse("ground_surface", ax_t, ay_t + 1.5, 42, 3.4, "#282226", a=0.34)
    c.path("ground_surface", f"M{_r(ax_t - 40)},{_r(ay_t - 3)}L{_r(ax_t - 40)},{_r(ay_t - 22)}Q{_r(ax_t - 40)},{_r(ay_t - 36)},{_r(ax_t - 24)},{_r(ay_t - 36)}L{_r(ax_t + 24)},{_r(ay_t - 36)}Q{_r(ax_t + 40)},{_r(ay_t - 36)},{_r(ax_t + 40)},{_r(ay_t - 22)}L{_r(ax_t + 40)},{_r(ay_t - 3)}Z", grad=lin_grad(ax_t, ay_t - 36, ax_t, ay_t - 3, "#EEF2F4", "#9AA4AE"))
    for ry_a in (-28, -20, -12):
        c.rect("ground_surface", ax_t - 38, ay_t + ry_a, 76, 0.9, "#7C8690", a=0.40)
    # Warm panoramic service window, overhang shadow, bottles & teal-cream striped serving awning
    c.rect("ground_surface", ax_t - 18, ay_t - 25, 36, 13, "#2E2626", rx=1.4)
    c.rect("lit_night", ax_t - 16, ay_t - 23.5, 32, 10, "#FFD47E", a=0.94)
    for bt_i in range(4):
        c.rect("lit_night", ax_t - 12 + bt_i * 7.2, ay_t - 18.2, 2.6, 4.2, "#8C422E" if bt_i % 2 == 0 else "#2A787E", rx=0.5, a=0.72)
    c.rect("ground_surface", ax_t - 20, ay_t - 12, 40, 2.2, "#E4DCCE", rx=0.6)
    c.scalloped_awning("ground_surface", ax_t - 22, ay_t - 30, 44, 6.5, 5, "#2A7E84", "#FAF2E2", "#261E24")
    c.poly("lit_night", [(ax_t - 18, ay_t - 12), (ax_t + 18, ay_t - 12), (ax_t + 28, ay_t + 14), (ax_t - 28, ay_t + 14)], grad=lin_grad(ax_t, ay_t - 12, ax_t, ay_t + 14, "#FFD882", "#FFD882", 0.24, 0.0))
    c.ellipse("ground_surface", ax_t + 10, ay_t - 1.5, 5.2, 5.2, "#26262C")
    c.ellipse("ground_surface", ax_t + 10, ay_t - 1.5, 2.8, 2.8, "#DCE2E6")
    # Small chalkboard A-frame menu easel beside trailer
    ex_t = 228.0
    c.poly("ground_surface", [(ex_t - 5.2, ay_t), (ex_t - 3.6, ay_t - 13), (ex_t + 3.6, ay_t - 13), (ex_t + 5.2, ay_t)], "#4E3A2E")
    c.rect("ground_surface", ex_t - 3.0, ay_t - 11.4, 6.0, 9.0, "#283230", rx=0.4)
    for cl_i, cl_w in enumerate((4.0, 3.2, 4.4)):
        c.rect("ground_surface", ex_t - cl_w * 0.5, ay_t - 9.6 + cl_i * 2.3, cl_w, 0.8, "#FAF2E0", a=0.72)

    # ===== Sprawling Texas Live Oaks + Sculpted Sub-Boughs + Spanish Moss + Bald Cypresses! =====
    for ox_t, sd_t in ((62, 2), (898, 8)):
        c.botanical_tree(tx=ox_t, gy=gy + 6, height=150, crown_rx=60, crown_ry=46, deep_col="#20402E", mid_col="#3B6642", hi_col="#749450", rim_col="#EFC476", bark_dark="#44342C", bark_lit="#7C6456", seed=sd_t, bounce_glow=True)
        for bx_o, by_o, rx_o, ry_o, col_o in [
            (-42, -98, 22, 15, "#264B35"), (-18, -124, 25, 17, "#4D7B4C"), (18, -128, 24, 16, "#38653E"),
            (42, -100, 21, 14, "#20422E"), (-26, -118, 15, 10, "#84A658"), (0, -134, 17, 11, "#DEC072"),
            (28, -116, 15, 10, "#688E4E"), (-46, -86, 14, 10, "#31583C"), (46, -86, 14, 10, "#244832"),
        ]:
            c.ellipse("near_street", ox_t + bx_o, gy + by_o, rx_o, ry_o, col_o)
        for moss_x in (-30, -8, 18, 34):
            c.rect("near_street", ox_t + moss_x, gy - 84, 1.5, 12.0 + (abs(moss_x) % 5), "#7F917C", a=0.52, rx=0.7)
    _bald_cypress(c, 134, gy + 4, 92, seed=1)
    _bald_cypress(c, 816, gy + 4, 96, seed=2)

    # Overhead Edison festoon lights draping symmetrically from BOTH Live Oaks to Park Globe Lamps!
    for x0, cx_f, y0, cy_f, x1, y1 in ((98, 186, 146, 172, 268, 184), (718, 790, 184, 174, 864, 148)):
        c.cable_quad("near_street", x0, y0, cx_f, cy_f, x1, y1, 0.9, "#362C30")
        for i in range(8):
            t = (i + 1) / 9.0
            mt = 1.0 - t
            fx_l = mt * mt * x0 + 2 * mt * t * cx_f + t * t * x1
            fy_l = mt * mt * y0 + 2 * mt * t * cy_f + t * t * y1 + 1.4
            c.ellipse("lit_night", fx_l, fy_l, 2.0, 2.2, "#FFF2BA")
            c.glow_halo(fx_l, fy_l, 11, "#FFD67E", "#EA8838", 0.50)

    # Wooden Butler Trail picnic table & bench overlooking Lady Bird Lake (ON ground_surface!)
    bnx, bny = 626.0, gy + 11.0
    c.ellipse("ground_surface", bnx, bny + 1.4, 28, 2.6, "#2E2424", a=0.22)
    c.rect("ground_surface", bnx - 24, bny - 12.0, 48, 3.0, "#9E6E44", rx=0.6)
    c.rect("ground_surface", bnx - 26, bny - 6.8, 52, 2.4, "#845836", rx=0.6)
    for lx_b in (bnx - 18, bnx + 16):
        c.rect("ground_surface", lx_b, bny - 12.0, 2.4, 13.0, "#32383A")
    # Vintage Austin park globe lamps w/ conical Blue-Hour trail pools!
    for lxp in (268.0, 480.0, 718.0):
        c.rect("near_street", lxp - 1.8, gy - 44, 3.6, 52, "#2E3638")
        c.rect("near_street", lxp - 3.6, gy + 2, 7.2, 6, "#22282A", rx=0.8)
        c.ellipse("near_street", lxp, gy - 47, 4.0, 4.4, "#FAF0D4")
        c.ellipse("lit_night", lxp, gy - 47, 4.4, 4.8, "#FFF2C0")
        c.glow_halo(lxp, gy - 47, 18, "#FFD882", "#E88E34", 0.50)
        c.poly("lit_night", [(lxp - 9, gy - 42), (lxp + 9, gy - 42), (lxp + 34, gy + 32), (lxp - 34, gy + 32)], grad=lin_grad(lxp, gy - 42, lxp, gy + 32, "#FFD882", "#FFD882", 0.18, 0.0))


def build_austin() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/austin",
        name="Austin",
        subtitle="Congress Ave Bridge · Lady Bird Lake · TX",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_austin_skyline(c)
    _draw_lady_bird_lake_and_bridge(c)
    _draw_granite_trail_live_oaks_and_bluebonnets(c)
    return c.to_scene_dict()
