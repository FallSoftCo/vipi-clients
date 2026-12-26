"""#197 South Korea · Seoul · Euljiro — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x "Hipjiro" Retro Print Alley, Sewoon Plaza & Pojangmacha:
  - Electric deep-plum-amber-slate Seoul evening sky with drifting clouds,
    crescent moon & Random(19702) starfield
  - Authentic Euljiro industrial-meets-indie character:
      • Iconic elevated concrete modernist SEWOON PLAZA sky-deck spanning the
        midground horizon with warm gridded arcade glow
      • Low weathered concrete & turquoise/ochre-tile retro hardware/print
        workshops topped with glowing vinyl/LP bars & neon blade signs!
      • Classic green & red plastic street-table POJANGMACHA (nogari) alley
        stools tucked neatly beneath thin overhead string-light ribbons!
  - Weathered poured-asphalt & patterned brick backstreet glowing softly with
    amber tungsten & cool cyan/coral reflections!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _euljiro_block(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, wa: str, wb: str, awc: str, mode: str
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wa, wb))
    # Retro Korean mosaic ceramic-tile facade grid courses (denser authentic Euljiro texture!)
    for sy_t in range(int(top_y + 10), int(gy - 50), 9):
        c.rect("mid_architecture", x + 2, sy_t, w - 4, 1.0, "#2E282C", a=0.20)
    for tx_g in range(int(x + 10), int(x + w - 8), 11):
        c.rect("mid_architecture", tx_g, top_y + 6, 0.9, gy - top_y - 54, "#2E282C", a=0.14)
    c.rect("mid_architecture", x - 2, top_y - 4, w + 4, 4.5, "#3E3A40")
    # Rooftop railing, water tank, AC boxes & industrial exhaust pipe
    c.rect("mid_architecture", x + 6, top_y - 10, w - 12, 1.4, "#68646C")
    for rx in range(int(x + 8), int(x + w - 6), 14):
        c.rect("mid_architecture", rx, top_y - 10, 1.2, 6.0, "#68646C")
    c.rect("mid_architecture", x + 16, top_y - 20, 22, 12, "#8C98A4")
    c.rect("mid_architecture", x + 15, top_y - 22, 24, 2.6, "#5C6670")
    c.rect("mid_architecture", x + 48, top_y - 15, 16, 11, "#D0CEC8")
    c.ellipse("mid_architecture", x + 53, top_y - 9.5, 3.6, 3.6, "#58565C")
    # Wall-mounted AC condenser boxes & exposed vertical conduit pipes
    for ay in (top_y + 54, top_y + 72):
        ax = x + (8 if x < 480 else w - 22)
        c.rect("mid_architecture", ax, ay, 14, 10, "#DCD8D0")
        c.ellipse("mid_architecture", ax + 4.8, ay + 5.0, 3.0, 3.0, "#5C5A60")
        for vi in range(3):
            c.rect("mid_architecture", ax + 9.0, ay + 2.0 + vi * 2.4, 3.6, 1.0, "#6E6C72")
    # Cute retro round glowing LP vinyl / bar emblem mounted above upper window
    ex_b = x + w * 0.5
    c.ellipse("mid_architecture", ex_b, top_y + 32, 8.5, 8.5, "#24202A")
    c.ellipse("lit_night", ex_b, top_y + 32, 6.2, 6.2, awc, a=0.88)
    c.ellipse("mid_architecture", ex_b, top_y + 32, 2.4, 2.4, "#24202A")
    # Second-floor "Hipjiro" hidden vinyl/coffee/cocktail bar glow behind industrial mullions
    for ci in range(2):
        wx = x + 18 + ci * (w - 36 - 44)
        wy = top_y + 18
        c.rect("mid_architecture", wx, wy, 44, 26, "#1E1A22")
        c.rect("lit_night", wx + 2, wy + 2, 40, 22, "#FFAA68" if (ci + int(x)) % 2 == 0 else "#7CE4EE", a=0.72)
        for mx in range(1, 3):
            c.rect("mid_architecture", wx + mx * 14.6, wy, 1.3, 26, "#3C363C")
            c.rect("lit_night", wx + mx * 14.6, wy, 1.3, 26, "#302A30", a=0.84)
        c.rect("mid_architecture", wx, wy + 12.5, 44, 1.2, "#3C363C")
        c.rect("lit_night", wx, wy + 12.5, 44, 1.2, "#302A30", a=0.84)
    # Retro glowing neon bar fascia tube right above awning!
    c.rect("mid_architecture", x + 12, gy - 54, w - 24, 5.5, "#262028")
    c.rect("lit_night", x + 14, gy - 52.5, w - 28, 2.8, awc, a=0.92)
    # Ground-floor corrugated print-shop shutter (half-raised!) or glowing cafe entrance
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#241E22")
    if mode == "shutter":
        c.rect("mid_architecture", x + 14, gy - 40, w - 28, 24, "#7C8288")
        for sr_y in range(int(gy - 37), int(gy - 16), 3):
            c.rect("mid_architecture", x + 14, sr_y, w - 28, 1.1, "#4E545A", a=0.68)
        c.rect("lit_night", x + 14, gy - 16, w - 28, 12, "#FFE09A", a=0.64)
    else:
        c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#F8C26E", a=0.66)
        for mi in (x + w * 0.35, x + w * 0.65):
            c.rect("mid_architecture", mi - 1.2, gy - 40, 2.4, 36, "#3C3236")
            c.rect("lit_night", mi - 1.2, gy - 40, 2.4, 36, "#30282C", a=0.84)
    # Retro Korean metal/vinyl corrugated awning
    c.rect("mid_architecture", x + 6, gy - 47, w - 12, 6.0, awc)
    for si in range(int((w - 12) // 10)):
        c.rect("mid_architecture", x + 8 + si * 10, gy - 47, 2.0, 6.0, "#1E1A20", a=0.25)
    # Vertical glowing retro Hangul-inspired neon blade sign on alley corner
    sbx = x + (w - 4 if x < 480 else -10)
    c.rect("mid_architecture", sbx, top_y + 14, 14, 46, "#24202A")
    c.rect("mid_architecture", sbx + 2, top_y + 16, 10, 42, awc)
    c.rect("lit_night", sbx + 2, top_y + 16, 10, 42, awc, a=0.90)
    for gi in range(3):
        c.rect("mid_architecture", sbx + 4.0, top_y + 22 + gi * 11, 6.0, 4.8, "#1E1822", a=0.76)
        c.rect("lit_night", sbx + 4.0, top_y + 22 + gi * 11, 6.0, 4.8, "#1E1822", a=0.84)
    c.glow_halo(sbx + 7, top_y + 37, 16, awc, awc, 0.28)
    # Iconic outdoor Euljiro nogari folding plastic beer table & stools!
    tx_s = x + w * 0.5
    c.rect("near_street", tx_s - 12, gy - 12, 24, 2.4, "#2B7A58" if mode == "shutter" else "#B83A32")
    c.rect("near_street", tx_s - 9, gy - 10, 1.8, 10, "#464246")
    c.rect("near_street", tx_s + 7.2, gy - 10, 1.8, 10, "#464246")
    for dx_st in (-18, 18):
        c.rect("near_street", tx_s + dx_st - 3.6, gy - 8, 7.2, 2.2, "#D44236" if mode == "shutter" else "#2B7A58")
        c.rect("near_street", tx_s + dx_st - 2.8, gy - 6, 1.4, 6.0, "#D44236" if mode == "shutter" else "#2B7A58")
        c.rect("near_street", tx_s + dx_st + 1.4, gy - 6, 1.4, 6.0, "#D44236" if mode == "shutter" else "#2B7A58")
    # Small glowing amber bulb hanging under metal awning
    c.ellipse("lit_night", tx_s, gy - 34, 2.8, 2.8, "#FFF4CE", a=0.94)
    c.glow_halo(tx_s, gy - 34, 15, "#FFE296", "#E89234", 0.32)


def _sewoon_plaza_deck(c: PlaceSceneCanvas, gy: float) -> None:
    # Iconic modernist concrete Sewoon Plaza elevated pedestrian sky-deck!
    dy = gy - 68
    c.rect("mid_landmark", 190, dy - 38, 580, 38, grad=lin_grad(0, dy - 38, 0, dy, "#96908A", "#6C6662"))
    # Vertical concrete brutalist window louver fins & balcony spandrel courses across Sewoon facade
    for sp_y in (dy - 36, dy - 22, dy - 6):
        c.rect("mid_landmark", 192, sp_y, 576, 1.6, "#5C5652", a=0.65)
    for fx in range(202, 760, 12):
        c.rect("mid_landmark", fx, dy - 32, 2.8, 26, "#4E4A46")
        if (fx // 12) % 2 == 0:
            c.rect("lit_night", fx + 4.0, dy - 28, 7.0, 16, "#FFD888" if (fx // 24) % 2 == 0 else "#C6E8F6", a=0.58)
            c.rect("mid_landmark", fx + 4.0, dy - 20, 7.0, 1.2, "#46423E", a=0.55)
            c.rect("lit_night", fx + 4.0, dy - 20, 7.0, 1.2, "#3E3A36", a=0.72)
    # Brutalist elevated pedestrian bridge deck underside, railing & heavy concrete piers
    c.rect("mid_landmark", 184, dy - 42, 592, 3.0, "#746E6A")
    c.rect("mid_landmark", 184, dy - 48, 592, 1.5, "#9C9690")
    for rx_s in range(196, 772, 18):
        c.rect("mid_landmark", rx_s, dy - 48, 1.2, 6.0, "#7C7672")
    c.rect("mid_landmark", 184, dy, 592, 10, "#5C5654")
    c.rect("mid_landmark", 184, dy + 8, 592, 2.4, "#3B3636")
    # Subtle concrete expansion blocks along Sewoon piers + recessed under-deck ceiling bulbs
    for px in (238, 360, 480, 600, 722):
        c.rect("mid_landmark", px - 7, dy + 10, 14, gy - (dy + 10), "#504A48")
        c.rect("mid_landmark", px - 9, dy + 10, 18, 3.5, "#746E6A")
        for py_j in range(int(dy + 18), int(gy - 4), 10):
            c.rect("mid_landmark", px - 6.5, py_j, 13, 1.0, "#3A3634", a=0.45)
    # Recessed fluorescent lights tucked under elevated Sewoon bridge underside
    for fl_x in range(204, 760, 22):
        c.rect("mid_landmark", fl_x, dy + 8.6, 10, 1.4, "#ECE6DC", a=0.55)
        c.rect("lit_night", fl_x, dy + 8.6, 10, 1.6, "#FFF2C8", a=0.72)
    # Warm under-deck night arcade shops with retro neon sign headers peeking cleanly between piers!
    for idx_a, ax in enumerate((270, 392, 514, 636)):
        c.rect("mid_landmark", ax, gy - 30, 56, 30, "#241E1E")
        c.rect("lit_night", ax + 4, gy - 26, 48, 22, "#F6C26E", a=0.60)
        c.rect("mid_landmark", ax + 27, gy - 26, 1.8, 22, "#463832")
        c.rect("lit_night", ax + 6, gy - 36, 44, 3.2, ["#FF6E58", "#5CE4F0", "#FFE278", "#FF9A68"][idx_a], a=0.86)
        c.rect("mid_landmark", ax + 2, gy - 32, 52, 2.2, "#463E42")


def _draw_sky_and_euljiro(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Deep plum-amber-slate Euljiro industrial sunset sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#181C3E", "#E68A66", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#7E486C", "#FFDCA8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFEED2", "#DF8460", 0.34, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F4CEBC", 0.26)
    c.cirrus_streak(760, 22, 190, 3.0, "#CECEDE", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#4A365E", "#A4647C", "#F6D8B8", a=0.38, seed=11)
    c.cumulus_bank(728, 48, 166, 13, "#422E56", "#9A5A72", "#F2D0B2", a=0.38, seed=53)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19702)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Distant Jongno/Euljiro skyscrapers rising cleanly ABOVE Sewoon Plaza (zero night bleed!)
    sewoon_top_y = gy - 108
    for tx_t, tw_t, th_t in [(230, 36, 102), (272, 34, 130), (314, 38, 88), (588, 36, 94), (630, 34, 126), (672, 38, 108)]:
        top_b = gy - 34 - th_t
        c.rect("far_horizon", tx_t, top_b, tw_t, th_t, "#3E3E56", a=0.92)
        c.rect("far_horizon", tx_t, top_b, tw_t * 0.28, th_t, "#5E5E7A", a=0.45)
        c.rect("far_horizon", tx_t + 2, top_b - 3.5, tw_t - 4, 3.5, "#2E2E42")
        for wr in range(2, int(th_t // 10)):
            wy_w = gy - 34 - wr * 9.5
            if wy_w >= sewoon_top_y - 6:
                continue
            for wc in range(3):
                if ((tx_t + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", tx_t + 4 + wc * ((tw_t - 8) / 3.0), wy_w, (tw_t - 14) / 3.0, 2.4, "#FFD880" if (wr + wc) % 2 else "#B4EAFA", a=0.62)

    # Iconic elevated concrete Sewoon Plaza!
    _sewoon_plaza_deck(c, gy)
    # Flanking weathered Euljiro print-shop / Hipjiro neon bar blocks
    _euljiro_block(c, 6, 184, 96, "#C8BEB4", "#988E84", "#FF6858", "shutter")
    _euljiro_block(c, 770, 184, 96, "#B4B8BC", "#848A90", "#58E4F0", "cafe")
    # Thin closed festoon light cables spanning Euljiro nogari alley!
    for x0_f, x1_f, yf in [(190, 480, 118), (480, 770, 118)]:
        mx_f = (x0_f + x1_f) * 0.5
        c.path("near_street", f"M{x0_f},{yf}Q{mx_f},{yf + 16},{x1_f},{yf}L{x1_f},{yf + 1.3}Q{mx_f},{yf + 17.3},{x0_f},{yf + 1.3}Z", "#261E22", a=0.62)
        for bi in range(8):
            t = (bi + 1) / 9.0
            bx = x0_f + (x1_f - x0_f) * t
            by = yf + 16 * 4.0 * t * (1.0 - t)
            bcol = "#FFF2BE" if bi % 2 == 0 else "#FF8872"
            c.ellipse("lit_night", bx, by + 2.4, 2.6, 3.0, bcol, a=0.94)
            c.glow_halo(bx, by + 2.4, 10, bcol, "#E07834", 0.24)
    # Warm center outdoor nogari folding table cluster beneath Sewoon Plaza
    for tx_m, scol_m in [(312, "#2B7A58"), (430, "#B83A32"), (530, "#2B7A58"), (648, "#B83A32")]:
        c.rect("near_street", tx_m - 11, gy - 11, 22, 2.2, scol_m)
        c.rect("near_street", tx_m - 8, gy - 9, 1.8, 9.0, "#464246")
        c.rect("near_street", tx_m + 6.2, gy - 9, 1.8, 9.0, "#464246")
        for dx_st in (-16, 16):
            c.rect("near_street", tx_m + dx_st - 3.2, gy - 7.5, 6.4, 2.0, "#D44236" if scol_m == "#2B7A58" else "#2B7A58")
            c.rect("near_street", tx_m + dx_st - 2.4, gy - 5.5, 1.3, 5.5, "#3A363A")
            c.rect("near_street", tx_m + dx_st + 1.1, gy - 5.5, 1.3, 5.5, "#3A363A")

    # Cute parked retro Korean milk/beer plastic crate stacks beside arcade piers
    for cx_k in (254, 376, 584, 706):
        c.rect("near_street", cx_k, gy - 14, 12, 7.0, "#D44838" if cx_k < 480 else "#2B7A58")
        c.rect("near_street", cx_k, gy - 7, 12, 7.0, "#E4B238" if cx_k < 480 else "#285886")
    # Damp Euljiro poured-asphalt & concrete backstreet lane with glowing pools!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#5C585E", "#38363C"))
    for ry in (gy + 16, gy + 36, gy + 58, gy + 78):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#2A282E", a=0.45)
    for ci_s in range(16):
        cx_s = 30 + ci_s * 60
        c.rect("ground_surface", cx_s, gy, 1.1, 88, "#2A282E", a=0.22)
    for rx_s, rw_s, col_s in [(136, 70, "#FF6E58"), (312, 48, "#FFE096"), (480, 56, "#FFE29C"), (648, 48, "#FFE096"), (824, 70, "#5CE4F0")]:
        c.ellipse("ground_surface", rx_s, gy + 28, rw_s, 15, grad=rad_grad(rx_s, gy + 28, rw_s, col_s, "#38363C", 0.26, 0.0))
    rng = random.Random(197)
    for gi in range(900):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EAE6E8" if gi % 2 else "#222026", a=0.26)
    for _ in range(28):
        rx_l = rng.uniform(32, 928)
        ry_l = rng.uniform(gy + 8, gy + 74)
        c.rect("lit_night", rx_l, ry_l, rng.uniform(20, 48), 1.5, "#FF8872" if rx_l < 300 else ("#68EBF6" if rx_l > 660 else "#FFE49C"), a=0.22)


def build_euljiro() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "kr/seoul/euljiro",
        "Euljiro",
        "Sewoon Plaza · Retro Print Alley · Pojangmacha",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_euljiro(c)
    return c.to_scene_dict()
