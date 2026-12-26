"""#066 Ballard, Seattle, Washington, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Ballard Locks & Nordic Maritime Avenue plate (shard-02!):
  - Cool Pacific Northwest silver-peach twilight over Salmon Bay w/ gradient sun
    shafts, cirrus wisps, cumulus banks, crescent moon, gulls & Blue Hour stars
  - Far Horizon: Jagged snow-lit OLYMPIC MOUNTAINS rising across Puget Sound above
    evergreen Magnolia bluff pines
  - Mid Water: Calm Salmon Bay Ship Canal (160 wave glints!) w/ wooden commercial
    FISHING TRAWLER (tall rigging mast, wheelhouse glow, orange crab-pots & nav
    lights!) gliding past the foaming lock spillway
  - Mid Landmark: Iconic BALLARD LOCKS red-brick Lockmaster's Control House w/
    copper hip roof, concrete spillway arches, white salmon-ladder cascade &
    Nordic wooden ship-prow pavilion flying Nordic maritime flags
  - Left Streetscape: Ballard Ave red-brick Nordic Bakery (cardamom buns & Edison
    pendants) + Slate-blue Maritime Chandlery (ship's wheel sign, rope & lantern!)
  - Right Streetscape: Charcoal-brick Ballard Brewery (rolled glass bay doors &
    oak barrels) + Cream/crimson Scandinavian gabled Coffee & Oyster House!
  - Timber & granite lockside promenade (680+ flecks!), canal railing, rope-coiled
    bollards, life-ring buoy, bench, spoked blue bike, copper lamps & Douglas firs!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_olympics(c: PlaceSceneCanvas) -> None:
    wl = 172.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#2A4068", "#FFCA9E", 0.0, 0.90))
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 114, grad=lin_grad(0, 58, 0, wl, "#D68278", "#FFDFAC", 0.0, 0.34))
    c.ellipse("sky_haze", 472, 128, 168, 118, grad=rad_grad(472, 128, 168, "#FFF6D8", "#EC8E68", 0.52, 0.0))
    for sx, sw, tilt, a0 in [(374, 50, -24, 0.08), (472, 88, 0, 0.10), (570, 50, 24, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE6BA", "#FFE6BA", a0, 0.0),
        )
    c.cirrus_streak(196, 22, 200, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(730, 20, 204, 3.4, "#F6C8D4", 0.28)
    c.cumulus_bank(312, 42, 164, 15, "#6A6898", "#D08A96", "#FFE0B8", a=0.38, seed=17)
    c.cumulus_bank(748, 38, 168, 15, "#626092", "#C68292", "#FCD6B4", a=0.32, seed=31)
    mx, my = 886.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(248, 46, 0.72), (274, 38, 0.58), (586, 44, 0.66)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(30):
        sx = 22 + ((i * 217 + (i % 5) * 53 + 17) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 50)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # Jagged organic OLYMPIC MOUNTAINS w/ natural snow ridges & Discovery Park shore pines!
    c.poly("far_horizon", [(210, wl), (256, 140), (298, 120), (336, 98), (362, 112), (386, 116), (418, 98), (446, 84), (476, 102), (498, 108), (528, 92), (558, 78), (590, 96), (618, 104), (674, 122), (736, wl)], "#5A6A8E")
    for pts in [
        [(306, 122), (324, 106), (336, 98), (344, 112), (334, 126)],
        [(418, 116), (434, 96), (446, 84), (456, 100), (442, 122)],
        [(528, 110), (544, 90), (558, 78), (568, 96), (552, 118)],
    ]:
        c.poly("far_horizon", pts, "#F2EAE8", a=0.76)
    c.path("far_horizon", f"M210,{wl}Q380,148,540,158Q680,146,740,{wl}Z", "#385252", a=0.88)
    for fi in range(32):
        fx = 248 + fi * 15.2
        fh = 8 + ((fi * 13) % 12)
        c.poly("far_horizon", [(fx - 4.0, wl), (fx, wl - fh), (fx + 4.0, wl)], "#28423C" if fi % 2 else "#345448", a=0.88)


def _draw_canal_locks_and_trawler(c: PlaceSceneCanvas) -> None:
    wl, gy = 172.0, c.ground_y
    # Calm Salmon Bay Ship Canal (mid_water)
    c.rect("mid_water", 240, wl, 460, gy - wl, grad=lin_grad(240, wl, 240, gy, "#245C7A", "#12344A"))
    for i in range(160):
        c.wave_glint("mid_water", 252 + ((i * 83) % 436), wl + 5 + ((i * 19) % 48), 8 + (i % 4) * 5, 1.0, "#9ED2E4", 0.22 + (i % 3) * 0.06)
    for i in range(11):
        c.wave_glint("mid_water", 472 + ((i * 9) % 15) - 7, wl + 6 + i * 3.8, 118 - i * 5.8, 1.8, "#FFE2BA", 0.44 - i * 0.030)

    # HERO CENTER-LEFT: BALLARD LOCKS Control House & Concrete Spillway Dam (x=274..398)
    c.rect("mid_landmark", 274, 168, 124, gy - 168, grad=lin_grad(274, 168, 398, 168, "#BDB6AA", "#8C867C"))
    for fi in range(42):
        c.rect("mid_landmark", 278 + ((fi * 29) % 112), 172 + ((fi * 17) % 52), 3.6, 1.4, "#746E66" if fi % 2 else "#DBD4C8", a=0.35)
    c.rect("mid_landmark", 272, 166, 128, 4.0, "#E4DDD0")
    # Spillway concrete arches w/ vertical steel sluice-gate bars & foaming salmon-ladder cascade!
    for ax in (338, 366):
        c.arch_win("mid_landmark", ax, 178, 22, 34, "#2A4E66")
        for gx_s in (ax + 6, ax + 11, ax + 16):
            c.rect("mid_landmark", gx_s - 0.6, 180, 1.2, 20, "#465460")
        c.poly("mid_landmark", [(ax + 2, 198), (ax + 20, 198), (ax + 24, gy), (ax - 2, gy)], "#EAF6FA", a=0.62)
        c.wave_glint("mid_water", ax + 11, 226, 26, 3.0, "#F4FCFE", 0.72)
    # Cozy red-brick Lockmaster's Control House w/ green copper hipped roof!
    c.rect("mid_landmark", 284, 120, 44, 48, grad=lin_grad(284, 120, 328, 120, "#B45640", "#82382A"))
    c.poly("mid_landmark", [(278, 120), (306, 102), (334, 120)], "#427C70")
    c.rect("mid_landmark", 304.8, 92, 2.4, 11, "#E8BA54")
    for wx in (290, 309):
        c.rect("mid_landmark", wx, 130, 13, 18, "#262C38")
        c.rect("lit_night", wx + 1.2, 131.2, 10.6, 15.6, "#FFE096", a=0.88)
        c.rect("lit_night", wx + 6.0, 130, 1.0, 18, "#34282E", a=0.90)
    c.glow_halo(306, 138, 22, "#FFE498", "#E89242", 0.24)

    # HERO CENTER: Wooden commercial FISHING TRAWLER w/ crab-pots & rigging mast! (cx=482)
    bx, by = 482.0, wl + 30.0
    c.wave_glint("mid_water", bx - 28, by + 5.0, 46, 2.2, "#ECF8FC", 0.48)
    c.poly("mid_water", [(bx - 36, by - 4), (bx + 30, by - 4), (bx + 38, by + 2), (bx + 26, by + 6), (bx - 32, by + 6)], "#243E5C")
    c.rect("mid_water", bx - 32, by - 4.6, 62, 2.2, "#F6F2EA")
    c.rect("mid_water", bx - 32, by + 3.2, 60, 2.0, "#C44234")
    # Cream pilot house + tall mast + rigging stays!
    c.rect("mid_water", bx - 22, by - 17, 22, 13, "#F4EEE4", rx=1.0)
    c.rect("mid_water", bx - 24, by - 18.6, 26, 2.2, "#384A5E")
    c.rect("mid_water", bx - 4, by - 48, 2.2, 32, "#7C5A3E")
    c.beam("mid_water", bx - 3, by - 44, bx + 26, by - 4, 1.0, "#464246", a=0.72)
    c.beam("mid_water", bx - 3, by - 44, bx - 28, by - 18, 1.0, "#464246", a=0.72)
    for wx in (bx - 19, bx - 12, bx - 5):
        c.rect("mid_water", wx, by - 14.2, 4.6, 4.2, "#24303C")
        c.rect("lit_night", wx, by - 14.2, 4.6, 4.2, "#FFE498", a=0.92)
    # Stacked bright orange crab-pots on the aft deck!
    for ci in range(3):
        c.rect("mid_water", bx + 6 + ci * 8.5, by - 10.2, 7.6, 6.2, "#E46E2E", rx=0.8)
    c.ellipse("lit_night", bx + 24, by - 6, 1.6, 1.6, "#6AF09A", a=0.95)
    c.ellipse("lit_night", bx - 3, by - 48, 1.8, 1.8, "#FFEAA0", a=0.95)

    # CENTER-RIGHT: Nordic Maritime Flagpole Cluster & carved wooden ship-prow sculpture!
    for fx, fcol, ccol in [(578, "#22589C", "#F0C844"), (614, "#B82E32", "#F8F4EC")]:
        c.rect("mid_landmark", fx - 1.2, 118, 2.4, gy - 118, "#E6DED2")
        c.ellipse("mid_landmark", fx, 117, 2.4, 2.4, "#E8BA54")
        c.rect("mid_landmark", fx + 1, 120, 26, 16, fcol)
        c.rect("mid_landmark", fx + 8, 120, 3.6, 16, ccol)
        c.rect("mid_landmark", fx + 1, 126.2, 26, 3.6, ccol)
    c.poly("mid_landmark", [(634, gy), (642, 186), (668, 198), (674, gy)], "#7C5234")
    c.poly("mid_landmark", [(640, 188), (656, 178), (664, 196)], "#C8A054")


def _draw_left_bakery_and_chandlery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Historic Ballard Ave Red-Brick NORDIC BAKERY (x=8..138)
    bx, bw = 8.0, 130.0
    c.rect("mid_architecture", bx, 108, bw, gy - 108, grad=lin_grad(bx, 108, bx + bw, 108, "#B45640", "#82382A"))
    for bi in range(96):
        px = bx + 4 + ((bi * 31 + (bi // 7) * 13) % int(bw - 10))
        py = 116 + ((bi * 19 + (bi // 6) * 11) % 108)
        c.rect("mid_architecture", px, py, 4.8, 2.0, "#CC6E56" if bi % 3 == 0 else "#62241B", a=0.28)
    c.cornice_dentils("mid_architecture", bx, 102, bw, 7.6, "#22589C", "#4884CC", "#16345C")
    for wx in (bx + 18, bx + 72):
        c.arch_win("mid_architecture", wx, 122, 28, 30, "#2A2E3A")
        c.arch_win("lit_night", wx + 1.5, 123.5, 25, 27, "#FFDE92", a=0.80)
        c.rect("lit_night", wx + 13.2, 123.5, 1.4, 27, "#34282E", a=0.90)
    # Warm backlit pastry case w/ braided cardamom buns & Edison pendants!
    c.rect("mid_architecture", bx + 8, 178, bw - 16, gy - 178, "#261E1C")
    c.rect("lit_night", bx + 10, 180, bw - 42, gy - 202, "#FFD27A", a=0.76)
    for pi in range(4):
        px_b = bx + 20 + pi * 17
        c.ellipse("mid_architecture", px_b, 207, 6.2, 4.2, "#C87834")
        c.ellipse("mid_architecture", px_b, 206, 4.0, 2.2, "#E8A852")
        c.ellipse("lit_night", px_b, 207, 6.2, 4.2, "#B86624", a=0.88)
    c.rect("mid_architecture", bx + 10, 211, bw - 42, gy - 211, "#5C3A26")
    c.rect("lit_night", bx + 10, 211, bw - 42, gy - 211, "#44281C", a=0.90)
    c.rect("mid_architecture", bx + 96, 180, 24, gy - 180, "#22589C")
    c.rect("lit_night", bx + 100, 186, 16, 22, "#FFE296", a=0.90)
    for lp_x in (bx + 32, bx + 68):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189.5, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189.5, 11, "#FFE498", "#E89646", 0.34)
    c.scalloped_awning("mid_architecture", bx + 2, 165, bw - 4, 15, 9, "#22589C", "#F6F0E4", "#142E52")

    # Slate-blue Nordic MARITIME CHANDLERY & Rope Shop (x=140..264)
    cx0, cw0 = 140.0, 124.0
    c.rect("mid_architecture", cx0, 118, cw0, gy - 118, grad=lin_grad(cx0, 118, cx0 + cw0, 118, "#4A6882", "#344A60"))
    for sy in range(124, 224, 6):
        c.rect("mid_architecture", cx0, sy, cw0, 1.0, "#243646", a=0.36)
    c.cornice_dentils("mid_architecture", cx0, 112, cw0, 7.2, "#F2ECE0", "#FFFFFF", "#263644")
    for wx in (cx0 + 18, cx0 + 72):
        c.rect("mid_architecture", wx, 130, 26, 26, "#242834")
        c.rect("lit_night", wx + 1.5, 131.5, 23, 23, "#FFDE90", a=0.80)
        c.rect("lit_night", wx + 12.2, 130, 1.6, 26, "#34282E", a=0.90)
    # Coiled hemp rope & brass ship's lantern inside glowing window!
    c.rect("mid_architecture", cx0 + 8, 178, cw0 - 16, gy - 178, "#222024")
    c.rect("lit_night", cx0 + 10, 180, cw0 - 20, gy - 202, "#FFD27A", a=0.76)
    for rx_r in (cx0 + 28, cx0 + 58):
        c.ellipse("mid_architecture", rx_r, 205, 8.2, 5.2, "#C8AA74")
        c.ellipse("mid_architecture", rx_r, 205, 4.2, 2.4, "#7C623E")
        c.ellipse("lit_night", rx_r, 205, 8.2, 5.2, "#B8965E", a=0.88)
    c.rect("mid_architecture", cx0 + 84, 198, 10, 13, "#D8BA54", rx=1.4)
    c.ellipse("lit_night", cx0 + 89, 204, 3.2, 4.0, "#FFF4C4", a=0.96)
    c.rect("mid_architecture", cx0 + 10, 211, cw0 - 20, gy - 211, "#4E3828")
    c.rect("lit_night", cx0 + 10, 211, cw0 - 20, gy - 211, "#3A281E", a=0.90)
    c.scalloped_awning("mid_architecture", cx0 + 2, 165, cw0 - 4, 15, 9, "#B8342A", "#F6F0E4", "#221216")
    # Hanging brass ship's wheel emblem blade sign on the Chandlery corner!
    wx_s, wy_s = cx0 + cw0 + 2, 150.0
    c.rect("mid_architecture", wx_s - 6, wy_s - 10, 8, 2.0, "#2A2426")
    c.ellipse("mid_architecture", wx_s + 2, wy_s, 6.2, 6.2, "#B88C40")
    c.ellipse("mid_architecture", wx_s + 2, wy_s, 3.8, 3.8, "#344A60")
    for si in range(4):
        ang = si * math.pi / 4.0
        c.beam("mid_architecture", wx_s + 2 - math.cos(ang) * 7.5, wy_s - math.sin(ang) * 7.5, wx_s + 2 + math.cos(ang) * 7.5, wy_s + math.sin(ang) * 7.5, 1.3, "#D8AE56")


def _draw_right_brewery_and_scandi_house(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Ballard CRAFT BREWERY (x=688..820) w/ glowing roll-up glass bay & oak barrels!
    bx, bw = 688.0, 132.0
    c.rect("mid_architecture", bx, 114, bw, gy - 114, grad=lin_grad(bx, 114, bx + bw, 114, "#4A4644", "#323030"))
    for bi in range(84):
        px = bx + 4 + ((bi * 31 + (bi // 7) * 13) % int(bw - 10))
        py = 122 + ((bi * 19 + (bi // 6) * 11) % 44)
        c.rect("mid_architecture", px, py, 4.6, 1.8, "#645E5A" if bi % 2 else "#222020", a=0.34)
    c.cornice_dentils("mid_architecture", bx, 108, bw, 7.6, "#8C5832", "#BA7E4E", "#222020")
    for wx in (bx + 18, bx + 76):
        c.rect("mid_architecture", wx, 128, 34, 28, "#24262E")
        c.rect("lit_night", wx + 1.5, 129.5, 31, 25, "#FFDC8E", a=0.80)
        c.rect("lit_night", wx + 16.2, 128, 1.6, 28, "#342826", a=0.90)
    c.rect("mid_architecture", bx + 10, 174, bw - 20, gy - 174, "#241E1C")
    c.rect("lit_night", bx + 12, 176, bw - 24, gy - 196, "#FFD47E", a=0.78)
    for mx in (bx + 44, bx + 78):
        c.rect("mid_architecture", mx, 174, 2.2, 38, "#3E342E")
        c.rect("lit_night", mx, 174, 2.2, 38, "#2A221E", a=0.90)
    for bi_o in range(3):
        ox_b = bx + 20 + bi_o * 34
        c.ellipse("mid_architecture", ox_b + 8, 210, 8.2, 10.2, "#8C5832")
        c.rect("mid_architecture", ox_b, 206, 16, 1.6, "#2E2826")
        c.rect("mid_architecture", ox_b, 213, 16, 1.6, "#2E2826")
        c.ellipse("lit_night", ox_b + 8, 210, 8.2, 10.2, "#7C4C2A", a=0.86)
    for lp_x in (bx + 32, bx + 64, bx + 98):
        c.ellipse("lit_night", lp_x, 186, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 186, 11, "#FFE498", "#E89646", 0.32)

    # Scandinavian stepped-gable Coffee & Oyster House (x=824..954) w/ plaster flecks & oyster bar!
    sx, sw = 824.0, 130.0
    c.rect("mid_architecture", sx, 118, sw, gy - 118, grad=lin_grad(sx, 118, sx + sw, 118, "#F2EAE0", "#C8C0B4"))
    for fi in range(72):
        c.rect("mid_architecture", sx + 5 + ((fi * 31 + (fi // 7) * 13) % int(sw - 10)), 124 + ((fi * 19 + (fi // 6) * 11) % 92), 3.8, 1.4, "#A69E94" if fi % 2 else "#FFFFFF", a=0.25)
    # Iconic Nordic stepped gable roof in deep crimson-terracotta trim!
    c.poly("mid_architecture", [(sx - 4, 118), (sx + 18, 118), (sx + 18, 102), (sx + 42, 102), (sx + 42, 86), (sx + 88, 86), (sx + 88, 102), (sx + 112, 102), (sx + 112, 118), (sx + sw + 4, 118)], "#A43A32")
    for wx in (sx + 20, sx + 74):
        c.rect("mid_architecture", wx, 132, 28, 30, "#2A2E3A")
        c.rect("lit_night", wx + 1.5, 133.5, 25, 27, "#FFDE92", a=0.80)
        c.rect("lit_night", wx + 13.2, 132, 1.6, 30, "#34282E", a=0.90)
        c.rect("lit_night", wx, 146, 28, 1.6, "#34282E", a=0.90)
    c.rect("mid_architecture", sx + 14, 180, 56, gy - 180, "#241E1C")
    c.rect("lit_night", sx + 16, 182, 52, gy - 204, "#FFD27A", a=0.78)
    for ox_p in (sx + 28, sx + 48):
        c.ellipse("mid_architecture", ox_p, 207, 7.2, 2.8, "#F4EEE6")
        c.ellipse("mid_architecture", ox_p, 205.5, 3.6, 2.0, "#8DA8A6")
        c.ellipse("lit_night", ox_p, 207, 7.2, 2.8, "#F4EEE6", a=0.90)
    c.rect("mid_architecture", sx + 40, 182, 1.8, 29, "#42342C")
    c.rect("lit_night", sx + 40, 182, 1.8, 29, "#2E241E", a=0.90)
    for lp_x in (sx + 28, sx + 54):
        c.rect("mid_architecture", lp_x - 0.6, 182, 1.2, 7.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 182, 1.2, 7.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 190, 3.0, 3.0, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 190, 10, "#FFE498", "#E89646", 0.30)
    c.rect("mid_architecture", sx + 16, 211, 52, gy - 211, "#5C3A26")
    c.rect("lit_night", sx + 16, 211, 52, gy - 211, "#44281C", a=0.90)
    c.rect("mid_architecture", sx + 82, 180, 32, gy - 180, "#A43A32")
    c.rect("lit_night", sx + 87, 186, 22, 22, "#FFE296", a=0.90)
    c.scalloped_awning("mid_architecture", sx + 2, 165, sw - 4, 15, 9, "#A43A32", "#F6F0E4", "#221216")


def _draw_promenade_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Timber & granite lockside promenade (680 flecks — zero uniform brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 36, grad=lin_grad(0, gy, 0, gy + 36, "#B68E68", "#886648"))
    for py in range(int(gy) + 6, int(gy) + 36, 6):
        c.rect("ground_surface", 0, py, PLACE_VB_W, 1.2, "#5A402A", a=0.45)
    c.rect("ground_surface", 0, gy + 36, PLACE_VB_W, 52, grad=lin_grad(0, gy + 36, 0, 320, "#BCB8B0", "#82827E"))
    for jx in range(44, int(PLACE_VB_W), 72):
        c.poly("ground_surface", [(jx, gy + 36), (jx + 3, gy + 36), (jx - 16, 320), (jx - 19, 320)], "#686662", a=0.32)
    for i in range(740):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#D4A87E" if fy < gy + 36 and i % 3 else "#F4EEE2" if i % 3 else "#5E5A58"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)

    # Canal railing + rope-coiled bollards + life-ring buoy
    for rx in range(268, 682, 26):
        c.rect("near_street", rx - 1.0, gy - 16, 2.0, 17, "#2E3642")
    c.rect("near_street", 264, gy - 17, 422, 2.2, "#2E3642")
    for bx in (408, 560):
        c.rect("near_street", bx - 4.5, gy - 12, 9.0, 14, "#4C3A2E", rx=1.2)
        for ry in (gy - 8.5, gy - 6.0, gy - 3.5):
            c.rect("near_street", bx - 5.2, ry, 10.4, 1.6, "#C8AA7A")
    c.ellipse("near_street", 380, gy - 8, 6.2, 6.2, "#F6F2EA")
    c.ellipse("near_street", 380, gy - 8, 3.0, 3.0, "#1E4C6A")
    for ox, oy in [(0, -4.6), (0, 4.6), (-4.6, 0), (4.6, 0)]:
        c.rect("near_street", 380 + ox - 1.4, gy - 8 + oy - 1.4, 2.8, 2.8, "#D63E32")

    # Harbor bench + spoked blue bike + copper-hooded lamps + Douglas firs!
    bx = 588.0
    c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#54524C", a=0.28)
    c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#2F5842")
    c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#3E6E52")
    c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#2A4C38")
    c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#262832")
    c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#262832")
    cx, cy = 424.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#B68E68")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#746252", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#2E6EA6")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#2E6EA6")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#2E6EA6")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#C49A5C", rx=1.2)

    for lx in (270, 408, 560, 684):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#243A32")
        c.rect("near_street", lx - 5.2, 160, 10.4, 2.2, "#8E5838")
        c.ellipse("near_street", lx, 155, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 32, gy + 26), (lx - 32, gy + 26)], "#FFD888", a=0.14)

    for tx, w in [(266, 20), (682, 20)]:
        c.rect("near_street", tx - 2.6, gy - 22, 5.2, 24, "#4A342A")
        for ti in range(4):
            ty_b = gy - 18 - ti * 20
            tw_b = w - ti * 3.6
            c.poly("near_street", [(tx - tw_b, ty_b), (tx, ty_b - 32), (tx + tw_b, ty_b)], "#2A4A3A" if ti % 2 else "#385E46")
    for li in range(80):
        ang = li * 2.39996
        base = 266 if li < 40 else 682
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.4),
            gy + 16 + math.sin(ang) * 10.0,
            2.2,
            1.3,
            "#C44A36" if li % 3 == 0 else "#DC923A" if li % 3 == 1 else "#E4B650",
            a=0.80,
        )


def build_ballard() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/seattle/ballard",
        "Ballard",
        "Ballard Locks · Fishing Trawler · Olympic Mts · Nordic Avenue",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_olympics(c)
    _draw_canal_locks_and_trawler(c)
    _draw_left_bakery_and_chandlery(c)
    _draw_right_brewery_and_scandi_house(c)
    _draw_promenade_and_props(c)
    return c.to_scene_dict()
