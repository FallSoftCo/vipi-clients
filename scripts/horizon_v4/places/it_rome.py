"""#129 Italy · Rome — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Colosseum, Stone Pines & Sampietrini (shard-03):
  - Luminous golden-rose Roman sunset sky (twilight slate-indigo -> glowing
    peach-apricot & warm travertine mist), cumulus banks, crescent moon & stars
  - Iconic flat-topped Roman umbrella stone pines framing the horizon line
  - Hero landmark: Sweeping curved travertine COLOSSEUM amphitheater with its
    unmistakable broken stepped outer rim, 3 stacked arched arcade tiers,
    engaged classical columns & warm golden inner arch uplighting at Blue Hour
  - Flanking Roman ochre & sienna palazzi with green louvered wooden shutters,
    cornice dentils, striped terracotta café awnings, warm espresso bar glow &
    potted rooftop olive/geranium boxes
  - Foreground: Classic parked vintage coral-red scooter, cast-iron Roman
    bollards, glowing iron street lamps & dark basalt sampietrini cobble lane
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_umbrella_pines(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#24345E", "#F8AC76", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        52,
        PLACE_VB_W,
        144,
        grad=lin_grad(0, 52, 0, 196, "#CA746A", "#FFE6B0", 0.0, 0.38),
    )
    c.ellipse(
        "sky_haze",
        480,
        128,
        252,
        104,
        grad=rad_grad(480, 128, 252, "#FFF6DA", "#E2845C", 0.48, 0.0),
    )
    c.cirrus_streak(192, 22, 180, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(736, 18, 186, 3.0, "#F6C2CC", 0.26)
    c.cumulus_bank(312, 42, 148, 13, "#6E5E8A", "#D68A8C", "#FFE4B6", a=0.38, seed=45)
    c.cumulus_bank(674, 38, 162, 14, "#605482", "#C87E84", "#FCDAB0", a=0.38, seed=71)
    mx, my = 862.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(30):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Distant Roman hills & flat-topped umbrella stone pines (Pinus pinea) framing Colosseum
    c.path("far_horizon", "M196,210Q350,158,480,164Q620,158,764,210Z", "#5A524C", a=0.72)
    for px_p, ph_p, cw_p in [(248, 118, 30), (282, 98, 24), (676, 102, 26), (712, 122, 32)]:
        trunk_top = 212 - ph_p
        c.rect("far_horizon", px_p - 2.4, trunk_top + 10, 4.8, ph_p - 10, "#5C4034")
        c.ellipse("far_horizon", px_p, trunk_top + 6, cw_p, 11.0, "#2F4E38")
        c.ellipse("far_horizon", px_p - 5, trunk_top + 2, cw_p * 0.72, 7.2, "#466E48")
        c.ellipse("far_horizon", px_p + 6, trunk_top + 3, cw_p * 0.56, 5.2, "#628E58", a=0.75)


def _draw_colosseum(c: PlaceSceneCanvas) -> None:
    # HERO LANDMARK: Sweeping curved travertine COLOSSEUM with iconic broken stepped outer wall!
    cx, base_y = 480.0, 212.0
    col_w = 278.0
    x0 = cx - col_w * 0.5
    # Inner darkened amphitheater back wall visible past broken right side
    c.rect("mid_landmark", x0 + 18, 118, col_w - 36, base_y - 118, grad=lin_grad(x0, 118, x0 + col_w, 118, "#8C684E", "#4A342C"))
    # Outer sunlit travertine limestone facade with iconic stepped break (tall left -> stepped lower right!)
    c.poly(
        "mid_landmark",
        [
            (x0, base_y),
            (x0, 92),
            (x0 + 168, 92),
            (x0 + 182, 114),
            (x0 + 210, 116),
            (x0 + 224, 138),
            (x0 + col_w, 142),
            (x0 + col_w, base_y),
        ],
        grad=lin_grad(x0, 92, x0 + col_w, base_y, "#EBD0A4", "#9E7854"),
    )
    # Subtle travertine stone block weathering across outer facade
    for bi in range(88):
        bx_f = x0 + 8 + ((bi * 31) % 256)
        by_f = 98 + ((bi * 13) % 106)
        if by_f < 118 and bx_f > x0 + 168:
            continue
        if by_f < 142 and bx_f > x0 + 212:
            continue
        c.rect("mid_landmark", bx_f, by_f, 6.2, 2.0, "#FFF4DA" if bi % 2 else "#7A5A3E", a=0.30)

    # Horizontal cornice bands separating the 4 Colosseum orders (Doric, Ionic, Corinthian, Attic)
    for cy_b, x_end in [(92, 168), (118, 210), (146, 278), (176, 278)]:
        c.rect("mid_landmark", x0 - 1, cy_b, x_end + 2, 3.6, "#F6E2BE")
        c.rect("mid_landmark", x0, cy_b + 3.6, x_end, 1.8, "#8C6848", a=0.58)

    # 3 stacked tiers of classic Colosseum arched arcades glowing golden at Blue Hour!
    arch_rows = [(124, 168, 12), (152, 210, 15), (182, 278, 19)]
    for tier_y, max_w, count in arch_rows:
        for i in range(count):
            ax = x0 + 10 + i * 14.2
            if ax + 9 > x0 + max_w:
                continue
            c.path("mid_landmark", f"M{ax},{tier_y + 20}L{ax},{tier_y + 7}Q{ax + 4.8},{tier_y},{ax + 9.6},{tier_y + 7}L{ax + 9.6},{tier_y + 20}Z", "#3B2B24")
            c.path("lit_night", f"M{ax + 1.0},{tier_y + 19}L{ax + 1.0},{tier_y + 7.5}Q{ax + 4.8},{tier_y + 1.4},{ax + 8.6},{tier_y + 7.5}L{ax + 8.6},{tier_y + 19}Z", "#FFB864", a=0.72)
            # Engaged travertine half-column between arches
            c.rect("mid_landmark", ax + 10.6, tier_y + 1, 2.2, 20, "#F6E4C2", a=0.65)
    # Upper attic blind pilasters & square window openings
    for i in range(11):
        px_a = x0 + 10 + i * 14.2
        c.rect("mid_landmark", px_a + 10.4, 96, 2.2, 22, "#F6E4C2", a=0.65)
        if i % 2 == 0:
            c.rect("mid_landmark", px_a + 2.0, 102, 5.2, 6.2, "#3B2B24")

    # Warm Roman piazza travertine curbing around Colosseum base
    c.rect("mid_water", 218, 210, 524, 22, grad=lin_grad(218, 210, 218, 232, "#A89C8E", "#6E665E"))
    c.rect("mid_water", 216, 208, 528, 3.0, "#E4D8C6")


def _draw_roman_palazzi_and_street(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Flanking warm terracotta-sienna & golden-ochre Roman palazzi
    for side, bx, bw, btop, w_hi, w_lo, awc, shutter in [
        ("L", 6.0, 212.0, 74.0, "#D88254", "#9E5236", "#8E282C", "#2C5644"),
        ("R", 742.0, 212.0, 76.0, "#E2A656", "#AA7434", "#285046", "#2C5644"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        for fi in range(62):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 198), btop + 8 + ((fi * 17) % 124), 4.6, 1.4, "#FFF2DC" if fi % 2 else "#5A3022", a=0.28)
        # Roman barrel-tile terracotta roof eaves & cornice dentils
        c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.5, "#F2E2C8", "#FFF8EC", "#7C4E36")
        for ti in range(int(bw // 12)):
            c.ellipse("mid_architecture", bx + 6 + ti * 12, btop - 6.5, 6.4, 3.8, "#B8563A" if ti % 2 else "#96402C")
        # Upper shuttered Roman windows with wrought-iron Juliette balconies
        for row_i, wy in enumerate((btop + 16, btop + 56)):
            for wx in (bx + 26, bx + 92, bx + 158):
                c.rect("mid_architecture", wx - 11, wy, 9.5, 28, shutter)
                c.rect("mid_architecture", wx + 25.5, wy, 9.5, 28, shutter)
                for lv in range(4, 24, 5):
                    c.rect("mid_architecture", wx - 10, wy + lv, 7.5, 1.2, "#1A382C", a=0.58)
                    c.rect("mid_architecture", wx + 26.5, wy + lv, 7.5, 1.2, "#1A382C", a=0.58)
                c.rect("mid_architecture", wx, wy, 24, 28, "#26323C")
                c.rect("lit_night", wx + 1.2, wy + 1.2, 21.6, 25.6, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 11.4, wy, 1.2, 28, "#FAF4E8")
                    c.rect(ln, wx, wy + 13, 24, 1.2, "#FAF4E8")
        # Street-level Roman espresso café & gelateria with scalloped striped awning
        c.rect("mid_architecture", bx + 8, gy - 58, bw - 16, 58, "#382420")
        c.rect("mid_architecture", bx + 14, gy - 50, bw - 28, 36, "#583E2C")
        c.rect("lit_night", bx + 14, gy - 50, bw - 28, 36, "#FFD888", a=0.82)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, awc)
            for ci_g in range(4):
                c.ellipse(ln, bx + 32 + ci_g * 22, gy - 23, 6.2, 4.0, ["#F2ECE2", "#E88296", "#88C89E", "#E6B442"][ci_g])
            c.rect(ln, bx + 142, gy - 46, 30, 32, awc)
            c.rect(ln, bx + 148, gy - 42, 18, 16, "#FFE6A4", a=0.88)
        for lp_x in (bx + 40, bx + 86, bx + 124):
            c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 4, gy - 72, bw - 8, 14, 10, awc, "#FAF4EA", "#1E1416")

    # Iconic vintage coral-red VESPA scooter parked neatly near left Roman café
    vx, vy = 266.0, gy - 1.0
    for wx_v in (vx - 14, vx + 13):
        c.ellipse("near_street", wx_v, vy - 5.5, 5.8, 5.8, "#222428")
        c.ellipse("near_street", wx_v, vy - 5.5, 2.6, 2.6, "#E8E2D8")
    c.path("near_street", f"M{vx - 18},{vy - 8}Q{vx - 12},{vy - 20},{vx - 4},{vy - 16}L{vx + 6},{vy - 16}L{vx + 10},{vy - 28}L{vx + 16},{vy - 28}L{vx + 14},{vy - 10}Z", "#D8423A")
    c.rect("near_street", vx - 12, vy - 20, 13, 3.6, "#4A2E22", rx=1.4)
    c.ellipse("near_street", vx + 15.5, vy - 26, 2.4, 2.8, "#FFF4CE")
    c.ellipse("lit_night", vx + 15.5, vy - 26, 2.8, 3.0, "#FFE8A2", a=0.95)

    # Terracotta olive planters & classic Roman iron bollards
    for plx in (348, 612):
        c.poly("near_street", [(plx - 6.0, gy - 13), (plx + 6.0, gy - 13), (plx + 4.2, gy), (plx - 4.2, gy)], "#B86242")
        c.ellipse("near_street", plx, gy - 20, 8.2, 7.6, "#486842")
        c.ellipse("near_street", plx - 2, gy - 22, 4.4, 4.0, "#70925E", a=0.72)
    for blx in (412, 548):
        c.rect("near_street", blx - 3.0, gy - 18, 6.0, 18, "#28282C")
        c.ellipse("near_street", blx, gy - 18, 3.8, 2.6, "#3C3C42")

    # Ornate Roman street lamps casting warm golden pools
    for lx in (232, 728):
        c.rect("near_street", lx - 1.6, 152, 3.2, gy - 152, "#1E2428")
        c.poly("near_street", [(lx - 4.4, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.4, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#1E2428")
        c.ellipse("lit_night", lx, 148, 4.2, 4.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 154), (lx + 7, 154), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)

    # Dark basalt Roman SAMPIETRINI cobblestones with warm specular flecks
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#6E6A6C", "#424044"))
    stone_cols = ["#807A7E", "#5E5A5E", "#908A8C", "#4E4A4E"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 18 + row * 4
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 9
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 6) - 2
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F2EAE4", a=0.22)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6EFE6" if i % 2 else "#2A282C", a=0.20)


def build_rome() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "it/rome",
        "Rome",
        "Colosseum · Umbrella Stone Pines · Vespa · Sampietrini",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_umbrella_pines(c)
    _draw_colosseum(c)
    _draw_roman_palazzi_and_street(c)
    return c.to_scene_dict()
