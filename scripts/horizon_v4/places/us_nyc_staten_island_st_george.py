"""#061 St. George, Staten Island, NYC, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x St. George Ferry Terminal, Borough Hall & Victorian Hill (shard-02!):
  - Luminous sea-peach & slate-lavender harbor sunset w/ gradient sun shafts, cirrus
    wisps, billowing cumulus banks, crescent moon, soaring gulls & Blue Hour stars
  - Far Horizon: Gently terraced green St. George coastal hillside + distant Lower
    Manhattan spires across the harbor gap + timber ferry-slip dolphin piling clusters
  - Mid Water: Calm St. George Ferry slip inlet (140 wave glints!) w/ safety-orange
    nose of a docked STATEN ISLAND FERRY gleaming beside timber fender pilings
  - Hero Left-Center: Sweeping modern white glass-and-steel ST. GEORGE FERRY TERMINAL
    wave canopy, double-height glowing passenger concourse w/ steel ribs & clock wing
  - Far Left Edge: Red-brick National Lighthouse Museum depot w/ arched freight windows
  - Hero Right-Center: French Renaissance RICHMOND COUNTY BOROUGH HALL perched on a
    granite terrace (salmon brick, limestone quoins, 4-column pediment portico, slate
    mansard w/ dormers & verdigris copper cupola!)
  - Right Hillside: Two unmistakable Painted-Lady VICTORIAN QUEEN ANNE clapboard homes
    (sage-green octagonal turret + wraparound porch & dusty-coral cross-gable w/
    stained-glass attic arch & hydrangea retaining wall!)
  - Granite waterfront promenade (620+ flecks!), harbor railing, wooden benches,
    spoked cobalt bike, hydrangea planters, autumn framing trees, vintage globe lamps
    & 88 golden-angle fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_hillside(c: PlaceSceneCanvas) -> None:
    wl = 186.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#36447E", "#FFD4A6", 0.0, 0.90))
    c.rect("sky_haze", 0, 60, PLACE_VB_W, 126, grad=lin_grad(0, 60, 0, wl, "#DE8272", "#FFDFAA", 0.0, 0.34))
    c.ellipse("sky_haze", 286, 134, 158, 118, grad=rad_grad(286, 134, 158, "#FFF6D8", "#F28E62", 0.54, 0.0))
    for sx, sw, tilt, a0 in [(196, 48, -24, 0.08), (286, 86, 0, 0.10), (376, 48, 24, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE6BA", "#FFE6BA", a0, 0.0),
        )
    c.cirrus_streak(192, 22, 200, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(734, 20, 202, 3.4, "#F6C8D4", 0.28)
    c.cumulus_bank(330, 42, 168, 16, "#6E6A9E", "#D68E96", "#FFE2B8", a=0.38, seed=19)
    c.cumulus_bank(748, 38, 164, 15, "#646296", "#C88492", "#FCD6B4", a=0.32, seed=37)
    mx, my = 886.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(240, 48, 0.72), (264, 40, 0.58), (586, 44, 0.68)]:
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

    # Distant Lower Manhattan spires peeking through the harbor gap (x=298..488)
    for tx, ty, tw, col in [
        (308, 136, 22, "#6E6A92"), (334, 122, 24, "#60648C"), (362, 130, 20, "#6E6E96"),
        (388, 118, 24, "#5C6088"), (418, 128, 22, "#6A6890"), (444, 134, 22, "#747098"),
    ]:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.82)
        for wy in range(ty + 6, int(wl) - 18, 7):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx * 7 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.0, 2.2, "#FFE6A6" if (wx + wy) % 3 else "#F8CAA0", a=0.64)
    # One WTC distant slender silhouette behind the ferry slip
    c.poly("far_horizon", [(392, wl), (394, 90), (406, 90), (408, wl)], "#6886A0", a=0.78)
    c.rect("far_horizon", 399.2, 68, 1.6, 22, "#DCE6F0", a=0.80)
    c.ellipse("lit_night", 400, 68, 1.4, 1.4, "#FF6468", a=0.90)

    # Gently rising green St. George coastal hillside supporting Borough Hall & Victorians (right x=468..960)
    c.path("far_horizon", "M456,232Q540,164,660,152Q810,136,960,124L960,232Z", grad=lin_grad(456, 124, 960, 232, "#4F6B46", "#354932"))
    for ti in range(18):
        tx = 486 + ti * 26.0
        ty = 152 - ti * 1.4 + (ti % 3) * 3.0
        c.ellipse("far_horizon", tx, ty, 15, 11, "#44623E" if ti % 2 else "#8C683A", a=0.85)


def _draw_ferry_slip_and_terminal(c: PlaceSceneCanvas) -> None:
    wl, gy = 186.0, c.ground_y
    # Calm St. George Ferry slip inlet (x=0..492)
    c.rect("mid_water", 0, wl, 492, gy - wl, grad=lin_grad(0, wl, 0, gy, "#265C7E", "#13324A"))
    for i in range(140):
        c.wave_glint("mid_water", 14 + ((i * 83) % 466), wl + 5 + ((i * 19) % 36), 8 + (i % 4) * 5, 1.0, "#9ED2E6", 0.22 + (i % 3) * 0.06)
    for i in range(9):
        c.wave_glint("mid_water", 336 + ((i * 7) % 13) - 6, wl + 6 + i * 3.6, 86 - i * 5.2, 1.8, "#FFE0AA", 0.44 - i * 0.032)

    # Safety-orange Staten Island Ferry bow docked cleanly in the slip (x=318..438)!
    fx, fy = 382.0, wl + 22.0
    c.poly("mid_water", [(fx - 52, fy - 4), (fx + 46, fy - 4), (fx + 52, fy + 4), (fx + 42, fy + 7), (fx - 46, fy + 7)], "#2A303C")
    c.rect("mid_water", fx - 46, fy + 4.4, 90, 1.8, "#B4362C")
    c.rect("mid_water", fx - 48, fy - 13, 94, 9.0, "#E86B26", rx=1.0)
    c.rect("mid_water", fx - 48, fy - 14.2, 94, 1.8, "#F6F2EA")
    c.rect("mid_water", fx - 40, fy - 21.8, 78, 7.6, "#F07832", rx=1.0)
    c.rect("mid_water", fx - 24, fy - 28.0, 48, 6.2, "#F6F2EA", rx=1.2)
    for y_w, x0, x1 in [(fy - 10.8, -42, 40), (fy - 19.6, -34, 32)]:
        for wx in range(x0, x1, 8):
            c.rect("mid_water", fx + wx, y_w, 5.2, 3.8, "#24303C")
            c.rect("lit_night", fx + wx, y_w, 5.2, 3.8, "#FFE498", a=0.92)
    # Timber ferry-slip dolphin piling clusters framing the ferry bow!
    for px in (306, 448, 466):
        for off in (-3.2, 0.0, 3.2):
            c.rect("mid_water", px + off - 1.4, gy - 26, 2.8, 28, "#5A4434")
        c.rect("mid_water", px - 5.2, gy - 22, 10.4, 2.4, "#9A7E5E")

    # Far Left Edge: Red-Brick NATIONAL LIGHTHOUSE MUSEUM DEPOT (x=4..68)
    c.rect("mid_architecture", 4, 148, 64, gy - 148, grad=lin_grad(4, 148, 68, 148, "#B45640", "#82382A"))
    for bi in range(60):
        bx = 7 + ((bi * 31 + (bi // 7) * 13) % 56)
        by = 156 + ((bi * 17 + (bi // 5) * 11) % 68)
        c.rect("mid_architecture", bx, by, 4.6, 1.9, "#CC6E56" if bi % 3 == 0 else "#62241B", a=0.28)
    c.poly("mid_architecture", [(0, 148), (36, 128), (72, 148)], "#3A4454")
    c.rect("mid_architecture", 35.2, 118, 1.6, 11, "#C8A054")
    for wx in (16, 42):
        c.arch_win("mid_architecture", wx, 168, 16, 24, "#2A2C38")
        c.arch_win("lit_night", wx + 1.5, 169.5, 13, 21, "#FFE096", a=0.84)
        c.rect("lit_night", wx + 7.4, 169.5, 1.2, 21, "#34282E", a=0.88)

    # HERO LEFT-CENTER: Sweeping White Glass-and-Steel ST. GEORGE FERRY TERMINAL (x=76..298)!
    tx0, tw = 76.0, 222.0
    # Terraced stone ferry plaza base
    c.rect("mid_landmark", tx0, 184, tw, gy - 184, "#2B3440")
    c.rect("lit_night", tx0 + 6, 166, tw - 12, gy - 166, "#FFE09E", a=0.72)
    # Double-height sweeping wave roof canopy (sculptural sunlit white aluminum shell!)
    c.rect("mid_landmark", tx0, 160, tw, 24, "#6A8298", a=0.55)
    c.path(
        "mid_landmark",
        f"M{_r(tx0 - 8)},158Q{_r(tx0 + 60)},134,{_r(tx0 + 132)},148Q{_r(tx0 + 188)},158,{_r(tx0 + tw + 10)},142L{_r(tx0 + tw + 6)},158Q{_r(tx0 + 184)},170,{_r(tx0 + 128)},160Q{_r(tx0 + 58)},148,{_r(tx0 - 6)},166Z",
        grad=lin_grad(tx0, 134, tx0, 170, "#F8F4EC", "#C2C8CE"),
    )
    # Interior mezzanine railing + twin glowing arched ferry-entrance doors
    c.rect("mid_landmark", tx0 + 44, 196, tw - 48, 3.0, "#6E7B88")
    for ex_d in (148, 224):
        c.arch_win("mid_landmark", ex_d, 198, 26, 34, "#1C242E")
        c.arch_win("lit_night", ex_d + 2, 200, 22, 32, "#FFE6A4", a=0.88)
        c.rect("lit_night", ex_d + 12.2, 200, 1.6, 32, "#2A323E", a=0.92)
    # Terminal tall clock/observation tower wing at left corner (cx=104)
    c.rect("mid_landmark", 84, 102, 36, gy - 102, grad=lin_grad(84, 102, 120, 102, "#E4DBD0", "#ABA49A"))
    c.rect("mid_landmark", 82, 98, 40, 4.8, "#F6F0E6")
    c.ellipse("mid_landmark", 102, 118, 9.2, 9.2, "#323846")
    c.ellipse("mid_landmark", 102, 118, 7.6, 7.6, "#FFF6DC")
    c.ellipse("lit_night", 102, 118, 8.0, 8.0, "#FFEAA8", a=0.92)
    c.beam("mid_landmark", 102, 118, 102, 112.4, 1.3, "#2A2428")
    c.beam("mid_landmark", 102, 118, 106.2, 120.2, 1.2, "#2A2428")
    c.beam("lit_night", 102, 118, 102, 112.4, 1.3, "#2A2428")
    c.beam("lit_night", 102, 118, 106.2, 120.2, 1.2, "#2A2428")
    # Crisp vertical glass curtain-wall steel mullions & safety-orange accent soffit band!
    c.rect("mid_landmark", tx0 + 44, 158, tw - 48, 3.6, "#E86B26")
    c.rect("lit_night", tx0 + 44, 158, tw - 48, 3.6, "#E86B26", a=0.88)
    for mx in range(int(tx0) + 52, int(tx0 + tw) - 8, 22):
        c.rect("mid_landmark", mx, 162, 2.2, gy - 162, "#3C4654")
        c.rect("lit_night", mx, 162, 2.2, gy - 162, "#26303E", a=0.92)
        c.rect("lit_night", mx + 9.0, 170, 3.8, 3.8, "#FFF4C8", a=0.90)
    c.rect("mid_landmark", tx0 + 44, 198, tw - 48, 2.2, "#3C4654")
    c.rect("lit_night", tx0 + 44, 198, tw - 48, 2.2, "#26303E", a=0.90)


def _draw_borough_hall_and_victorians(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Terraced granite hillside plinth supporting Borough Hall (x=488..678)
    c.rect("mid_landmark", 488, 210, 190, gy - 210, "#9A9288")
    c.rect("mid_landmark", 486, 208, 194, 3.6, "#DCD4C6")
    for si in range(4):
        c.rect("mid_landmark", 552 - si * 3, 212 + si * 5.0, 62 + si * 6, 4.4, "#BEB6AA" if si % 2 else "#9E968A")

    # HERO RIGHT-CENTER: French Renaissance RICHMOND COUNTY BOROUGH HALL (x=502..664)!
    bx, bw = 502.0, 162.0
    bmid = bx + bw * 0.5
    c.rect("mid_landmark", bx, 128, bw, 82, grad=lin_grad(bx, 128, bx + bw, 128, "#CE7254", "#984A36"))
    for bi in range(110):
        px = bx + 4 + ((bi * 37 + (bi // 7) * 13) % int(bw - 10))
        py = 136 + ((bi * 19 + (bi // 9) * 11) % 68)
        c.rect("mid_landmark", px, py, 4.8, 2.0, "#E28868" if bi % 3 == 0 else "#783222", a=0.28)
    # Crisp limestone corner quoins
    for qy in range(132, 208, 12):
        c.rect("mid_landmark", bx - 1, qy, 8, 6.2, "#EFE6D8")
        c.rect("mid_landmark", bx + bw - 7, qy, 8, 6.2, "#D8CEBE")
    # Tall slate mansard roof + dormer windows + verdigris copper clock cupola!
    c.poly("mid_landmark", [(bx - 6, 129), (bx + bw + 6, 129), (bx + bw - 14, 102), (bx + 14, 102)], "#384254")
    c.rect("mid_landmark", bx + 14, 100.5, bw - 28, 2.2, "#4D8E80")  # verdigris cresting trim!
    for cx_f in range(int(bx) + 22, int(bx + bw) - 20, 16):
        c.ellipse("mid_landmark", cx_f, 99.6, 1.2, 2.0, "#5FA696")
    c.rect("mid_landmark", bx - 6, 127, bw + 12, 3.8, "#EFE6D8")
    for dx in (bx + 24, bx + 124):
        c.rect("mid_landmark", dx, 110, 14, 16, "#EFE6D8")
        c.poly("mid_landmark", [(dx - 2, 110), (dx + 7, 102), (dx + 16, 110)], "#2F3848")
        c.rect("lit_night", dx + 3, 113, 8, 10, "#FFE296", a=0.88)
    # Iconic green-verdigris copper clock cupola crowning Borough Hall!
    c.rect("mid_landmark", bmid - 16, 86, 32, 18, "#EFE6D8")
    c.rect("mid_landmark", bmid - 18, 84, 36, 3.0, "#DCD2C2")
    c.path("mid_landmark", f"M{_r(bmid - 16)},84Q{_r(bmid - 14)},64,{_r(bmid)},62Q{_r(bmid + 14)},64,{_r(bmid + 16)},84Z", "#4D8E80")
    c.rect("mid_landmark", bmid - 1.2, 48, 2.4, 15, "#E8BA54")
    c.ellipse("mid_landmark", bmid, 48, 2.4, 2.4, "#F6D478")
    c.ellipse("mid_landmark", bmid, 94, 5.4, 5.4, "#FFF4CE")
    c.ellipse("lit_night", bmid, 94, 5.8, 5.8, "#FFEAA0", a=0.92)
    c.glow_halo(bmid, 94, 14, "#FFE498", "#E89A46", 0.30)
    # Grand 4-column neoclassical triangular pediment portico!
    c.poly("mid_landmark", [(bmid - 34, 134), (bmid, 116), (bmid + 34, 134)], "#F2EAE0")
    c.poly("mid_landmark", [(bmid - 26, 132), (bmid, 121), (bmid + 26, 132)], "#D4C8B8")
    for cx_c in (bmid - 26, bmid - 9, bmid + 9, bmid + 26):
        c.rect("mid_landmark", cx_c - 3.0, 134, 6.0, 74, "#F4ECE0")
        c.rect("mid_landmark", cx_c - 4.2, 134, 8.4, 3.0, "#DCD2C2")
        c.rect("mid_landmark", cx_c - 4.2, 205, 8.4, 3.5, "#DCD2C2")
    for wx in (bx + 18, bx + bw - 34):
        for wy in (142, 174):
            c.rect("mid_landmark", wx, wy, 16, 22, "#2A2E3A")
            c.rect("lit_night", wx + 1.5, wy + 1.5, 13, 19, "#FFDE92", a=0.82)
            c.rect("lit_night", wx + 7.4, wy, 1.2, 22, "#34282E", a=0.90)
            c.rect("lit_night", wx, wy + 10.5, 16, 1.2, "#34282E", a=0.90)

    # RIGHT HILLSIDE: Two Painted-Lady VICTORIAN QUEEN ANNE clapboard homes!
    # 1. Sage-Green & Cream Turreted Victorian (x=688..814)
    vx, vw = 688.0, 126.0
    c.rect("mid_architecture", vx, 124, vw, gy - 124, grad=lin_grad(vx, 124, vx + vw, 124, "#7B9C86", "#587664"))
    for cy_s in range(130, 224, 6):
        c.rect("mid_architecture", vx, cy_s, vw, 1.0, "#466050", a=0.35)
    # Steep slate gable roof + octagonal corner witch-hat turret!
    c.poly("mid_architecture", [(vx - 4, 124), (vx + 62, 92), (vx + vw + 4, 124)], "#363E4E")
    c.rect("mid_architecture", vx + 6, 86, 30, 48, grad=lin_grad(vx + 6, 86, vx + 36, 86, "#88AA94", "#547260"))
    c.poly("mid_architecture", [(vx + 2, 86), (vx + 21, 56), (vx + 40, 86)], "#2E3646")
    for sy_t in (64, 71, 78):
        hw_t = (sy_t - 56) * 0.56
        c.rect("mid_architecture", vx + 21 - hw_t, sy_t, hw_t * 2, 1.1, "#4C586C", a=0.58)
    c.rect("mid_architecture", vx + 20, 48, 2.0, 10, "#E8BA54")
    for wy in (100, 138):
        c.rect("mid_architecture", vx + 14, wy, 14, 20, "#2A2E3A")
        c.rect("lit_night", vx + 15.2, wy + 1.2, 11.6, 17.6, "#FFE096", a=0.84)
        c.rect("lit_night", vx + 20.4, wy, 1.2, 20, "#34282E", a=0.90)
    # Wraparound cream timber porch w/ turned balusters & glowing front parlor!
    c.rect("mid_architecture", vx + 48, 134, 24, 26, "#2A2E3A")
    c.rect("mid_architecture", vx + 42, 134, 5.2, 26, "#6E2E38")
    c.rect("mid_architecture", vx + 72.8, 134, 5.2, 26, "#6E2E38")
    c.rect("lit_night", vx + 49.5, 135.5, 21, 23, "#FFDC8E", a=0.80)
    c.rect("lit_night", vx + 59.2, 134, 1.4, 26, "#34282E", a=0.90)
    c.rect("mid_architecture", vx + 84, 134, 24, 26, "#2A2E3A")
    c.rect("lit_night", vx + 85.5, 135.5, 21, 23, "#FFDC8E", a=0.80)
    c.rect("lit_night", vx + 95.2, 134, 1.4, 26, "#34282E", a=0.90)
    c.rect("mid_architecture", vx - 2, 174, vw + 4, 8.0, "#EFE8DC")
    c.poly("mid_architecture", [(vx - 6, 174), (vx + vw + 6, 174), (vx + vw, 166), (vx, 166)], "#3A4454")
    for px_v in range(int(vx) + 4, int(vx + vw) - 2, 28):
        c.rect("mid_architecture", px_v, 182, 3.6, gy - 182, "#F6F0E4")
    c.rect("mid_architecture", vx + 2, 210, vw - 4, 3.0, "#F6F0E4")
    for bx_v in range(int(vx) + 6, int(vx + vw) - 4, 8):
        c.rect("mid_architecture", bx_v, 213, 1.6, 19, "#EFE8DC")
    c.rect("mid_architecture", vx + 48, 186, 22, 46, "#6E2E38")
    c.rect("lit_night", vx + 52, 192, 14, 16, "#FFE296", a=0.88)

    # 2. Dusty-Coral & Ochre Cross-Gabled Victorian (x=818..956)
    cx0, cw0 = 818.0, 138.0
    c.rect("mid_architecture", cx0, 118, cw0, gy - 118, grad=lin_grad(cx0, 118, cx0 + cw0, 118, "#D48470", "#AA6252"))
    for cy_s in range(124, 224, 6):
        c.rect("mid_architecture", cx0, cy_s, cw0, 1.0, "#86463A", a=0.32)
    c.poly("mid_architecture", [(cx0 - 4, 118), (cx0 + 68, 78), (cx0 + cw0 + 4, 118)], "#384050")
    c.rect("mid_architecture", cx0 + 18, 74, 12, 24, "#9A4A38")
    # Arched attic stained-glass window + sunlit cream trim
    c.arch_win("mid_architecture", cx0 + 56, 94, 24, 22, "#EFE6D8")
    c.arch_win("mid_architecture", cx0 + 59, 97, 18, 19, "#4A6E8C")
    c.arch_win("lit_night", cx0 + 60, 98, 16, 17, "#FFE2A2", a=0.88)
    for wx in (cx0 + 22, cx0 + 86):
        c.rect("mid_architecture", wx - 6, 132, 5.0, 28, "#2E4652")
        c.rect("mid_architecture", wx + 27, 132, 5.0, 28, "#2E4652")
        c.rect("mid_architecture", wx, 132, 26, 28, "#2C303C")
        c.rect("lit_night", wx + 1.5, 133.5, 23, 25, "#FFE092", a=0.80)
        c.rect("lit_night", wx + 12.2, 132, 1.6, 28, "#362C30", a=0.90)
        c.rect("lit_night", wx, 145, 26, 1.6, "#362C30", a=0.90)
    # Matching Victorian cream porch roof, turned columns, balustrade & glowing lantern!
    c.poly("mid_architecture", [(cx0 - 2, 174), (cx0 + cw0 + 2, 174), (cx0 + cw0 - 4, 166), (cx0 + 4, 166)], "#3A4454")
    c.rect("mid_architecture", cx0, 174, cw0, 6.0, "#F4ECE0")
    for px_c in (cx0 + 8, cx0 + 48, cx0 + 96, cx0 + 130):
        c.rect("mid_architecture", px_c, 180, 3.4, gy - 180, "#F6F0E4")
    c.rect("mid_architecture", cx0 + 48, 212, cw0 - 52, 2.6, "#F6F0E4")
    for bx_c in range(int(cx0) + 54, int(cx0 + cw0) - 6, 8):
        c.rect("mid_architecture", bx_c, 214.6, 1.5, 17.4, "#EFE8DC")
    c.rect("mid_architecture", cx0 + 14, 184, 24, 48, "#2E5848")
    c.rect("lit_night", cx0 + 18, 190, 16, 16, "#FFE296", a=0.88)
    c.rect("mid_architecture", cx0 + 56, 186, 46, 32, "#2A2E3A")
    c.rect("lit_night", cx0 + 58, 188, 42, 28, "#FFDC8E", a=0.82)
    c.rect("lit_night", cx0 + 78.2, 186, 1.6, 32, "#34282E", a=0.90)
    c.ellipse("lit_night", cx0 + 44, 198, 3.0, 3.6, "#FFF2BE", a=0.94)
    c.glow_halo(cx0 + 44, 198, 12, "#FFE498", "#E89242", 0.34)
    # Hydrangea shrub blossoms along Victorian porch base!
    for hx_s in (vx + 16, vx + 96, cx0 + 112, cx0 + 128):
        c.ellipse("near_street", hx_s, gy - 4, 10, 6.2, "#446B44")
        for bi in range(4):
            c.ellipse("near_street", hx_s - 5 + bi * 3.4, gy - 6.8 + (bi % 2) * 1.4, 2.8, 2.4, "#8EAED6" if bi % 2 else "#D8A8C8")


def _draw_promenade_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid St. George granite waterfront promenade (620 coprime flecks — zero uniform brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C4BCB2", "#88847E"))
    for jx in range(42, int(PLACE_VB_W), 70):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#6E6A64", a=0.34)
    for jy in (gy + 18, gy + 42, gy + 66):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#74706A", a=0.28)
    for i in range(700):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 19) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#625E5C" if i % 2 else "#B69C82"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.32 if i % 2 else 0.22)

    # Low cast-iron harbor railing along ferry slip opening (x=302..488)
    for rx in range(304, 488, 22):
        c.rect("near_street", rx - 0.9, gy - 15, 1.8, 16, "#28303A")
    c.rect("near_street", 300, gy - 16, 190, 2.2, "#28303A")

    # Wooden park benches + spoked cobalt bike + vintage green-iron harbor globe lamps!
    for bx in (264, 578):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#5E5852", a=0.28)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#2F5842")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#3E6E52")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#2A4C38")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#262832")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#262832")
    cx, cy = 418.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#C4BCB2")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#82848E", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#2E6EA6")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#2E6EA6")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#2E6EA6")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)

    for lx in (142, 492, 678):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#243832")
        c.rect("near_street", lx - 5.2, 160, 10.4, 2.2, "#243832")
        c.ellipse("near_street", lx, 155, 4.2, 4.6, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.8, 5.2, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)

    # Framing autumn trees strictly clear of lamps, clocktower, portico & porches!
    c.botanical_tree(316, gy + 2, 98, 21, 18, "#464E34", "#7E843C", "#C29C46", "#E2C058", "#44342E", "#6E584A", seed=29, bounce_glow=True)
    c.botanical_tree(462, gy + 2, 102, 22, 18, "#54362C", "#9E4E38", "#D67A44", "#F0AA56", "#44342E", "#6E5448", seed=41, bounce_glow=True)
    for li in range(88):
        ang = li * 2.39996
        base = 316 if li < 44 else 462
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.4),
            gy + 16 + math.sin(ang) * 10.0,
            2.2,
            1.3,
            "#C44A36" if li % 3 == 0 else "#DC923A" if li % 3 == 1 else "#E4B650",
            a=0.82,
        )


def build_st_george() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/staten_island/st_george",
        "St. George",
        "Ferry Terminal · Borough Hall · Victorian Hills · Lighthouse Depot",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_hillside(c)
    _draw_ferry_slip_and_terminal(c)
    _draw_borough_hall_and_victorians(c)
    _draw_promenade_and_props(c)
    return c.to_scene_dict()
