"""#113 Bibury, The Cotswolds — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Arlington Row, River Coln & Swans (shard-03):
  - Soft golden-apricot English sunset sky over misty Cotswold hills,
    cirrus streaks, pastel cumulus, crescent moon & 32 stars
  - Hero centerpiece: Iconic continuous terrace of 6 steeply gabled 14th-century
    honey-limestone ARLINGTON ROW weavers' cottages with mossy stone-slate
    roofs, tall chimneys, leaded mullioned windows & trailing ivy!
  - Shimmering chalk-stream River Coln running across the bank with white
    gliding swans, watercress reeds & a charming humped honey-stone arched
    footbridge!
  - Flanking Swan Inn / Tea Room cottages with climbing roses & warm glow
  - Foreground: Soft sandy-limestone lane (ZERO brick grid!), grassy
    buttercup verges, sculpted weeping willow & warm village coach lanterns!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_swan(c: PlaceSceneCanvas, sx: float, sy: float, flip: int = 1) -> None:
    c.ellipse("mid_water", sx, sy, 7.2, 2.8, "#FAF8F2")
    c.path(
        "mid_water",
        f"M{_r(sx + flip * 4.2)},{_r(sy - 1.0)}Q{_r(sx + flip * 7.8)},{_r(sy - 6.8)},{_r(sx + flip * 4.4)},{_r(sy - 9.2)}"
        f"L{_r(sx + flip * 5.6)},{_r(sy - 9.6)}Q{_r(sx + flip * 9.8)},{_r(sy - 6.8)},{_r(sx + flip * 5.8)},{_r(sy - 0.6)}Z",
        "#FFFFFF",
    )
    c.ellipse("mid_water", sx + flip * 5.8, sy - 9.6, 1.8, 1.2, "#E88238")
    c.ellipse("mid_water", sx, sy + 2.8, 6.2, 1.4, "#D6ECF2", a=0.45)


def _draw_sky_and_arlington_row(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E3060", "#F8BE8C", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 138, grad=lin_grad(0, 56, 0, 196, "#C88284", "#FFE8B8", 0.0, 0.40))
    c.ellipse("sky_haze", 480, 126, 246, 114, grad=rad_grad(480, 126, 246, "#FFF8E2", "#E69870", 0.50, 0.0))
    c.cirrus_streak(192, 22, 188, 3.0, "#FFEAD2", 0.28)
    c.cirrus_streak(738, 20, 196, 3.2, "#F2CCE0", 0.28)
    c.cumulus_bank(288, 42, 152, 14, "#686C9E", "#D094A6", "#FFE8C8", a=0.40, seed=19)
    c.cumulus_bank(704, 38, 160, 14, "#5C6096", "#C48A9E", "#FCE0BE", a=0.38, seed=37)
    mx, my = 868.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 293 + (i % 5) * 37 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Misty rolling English green hills behind Arlington Row
    c.path("far_horizon", "M0,154Q180,104,380,132Q560,98,756,130Q876,112,960,138L960,200L0,200Z", "#667E6E", a=0.82)
    c.path("far_horizon", "M0,168Q200,126,410,148Q600,118,800,148Q900,134,960,154L960,210L0,210Z", "#4F6D4F", a=0.88)
    for ti in range(44):
        c.ellipse("far_horizon", 18 + ((ti * 53) % 924), 136 + ((ti * 13) % 24), 11.5, 5.2, "#38563A" if ti % 2 else "#496846", a=0.72)

    # HERO LANDMARK: Continuous 6-cottage steeply gabled ARLINGTON ROW (x=220..740)!
    cot_cols = [("#EED4A2", "#C4A472"), ("#E6C996", "#BC9C6C"), ("#F2D8AA", "#C8A878"), ("#E4C694", "#B89668"), ("#F0D6A4", "#C2A272"), ("#E8CC9A", "#BC9B6A")]
    cw = 86.0
    for idx, (w_hi, w_lo) in enumerate(cot_cols):
        cx_l = 222.0 + idx * cw
        ctop = 114.0 + (idx % 2) * 4.0
        # Stone cottage body & weathered honey-stone flecks
        c.rect("mid_landmark", cx_l, ctop, cw, 188 - ctop, grad=lin_grad(cx_l, ctop, cx_l + cw, ctop, w_hi, w_lo))
        for fi_c in range(28):
            c.rect("mid_landmark", cx_l + 4 + ((fi_c * 19) % 76), ctop + 6 + ((fi_c * 13) % 60), 4.6, 1.8, "#FFF2D2" if fi_c % 2 else "#8E744E", a=0.30)
        # Steep stone-slate roof & pointed Cotswold attic gable!
        c.rect("mid_landmark", cx_l - 2, ctop - 28, cw + 4, 30, grad=lin_grad(cx_l, ctop - 28, cx_l, ctop, "#827C74", "#4F4B46"))
        for ri_r in range(18):
            c.rect("mid_landmark", cx_l + 2 + ((ri_r * 13) % 78), ctop - 24 + ((ri_r * 7) % 20), 5.0, 2.0, "#9E988E" if ri_r % 2 else "#647258", a=0.45)
        gx_c = cx_l + cw * 0.5
        c.poly("mid_landmark", [(cx_l + 12, ctop + 4), (gx_c, ctop - 32), (cx_l + cw - 12, ctop + 4)], w_hi)
        c.poly("mid_landmark", [(cx_l + 9, ctop + 4), (gx_c, ctop - 35), (cx_l + cw - 9, ctop + 4), (cx_l + cw - 14, ctop + 4), (gx_c, ctop - 28), (cx_l + 14, ctop + 4)], "#646058")
        # Chimney stack & terracotta pots
        c.rect("mid_landmark", cx_l + 6, ctop - 42, 10, 22, "#DEC292")
        c.rect("mid_landmark", cx_l + 7.5, ctop - 47, 2.8, 5.5, "#B45E42")
        c.rect("mid_landmark", cx_l + 11.5, ctop - 47, 2.8, 5.5, "#B45E42")
        # Attic leaded casement + lower mullioned windows + cottage door
        c.rect("mid_landmark", gx_c - 7, ctop - 10, 14, 14, "#2A3642")
        if idx not in (0, 5):
            c.rect("lit_night", gx_c - 5.8, ctop - 8.8, 11.6, 11.6, "#FFE29C", a=0.80)
        for wx_d in (cx_l + 14, cx_l + 52):
            c.rect("mid_landmark", wx_d - 1.5, ctop + 18, 21, 18, "#FAF2E0")
            c.rect("mid_landmark", wx_d, ctop + 19.5, 18, 15, "#2A3642")
            c.rect("mid_landmark", wx_d + 8.5, ctop + 19.5, 1.0, 15, "#FAF2E0")
            if (idx + int(wx_d)) % 3 != 1 and not (254 <= wx_d <= 290 or 670 <= wx_d <= 708):
                c.rect("lit_night", wx_d + 1.0, ctop + 20.5, 16.0, 13.0, "#FFE29C", a=0.80)
                c.rect("lit_night", wx_d + 8.5, ctop + 20.5, 1.0, 13, "#362820", a=0.88)
        c.rect("mid_landmark", gx_c - 6.5, 162, 13, 26, "#3B6652" if idx % 2 else "#6E4C36")
        # Trailing green cottage ivy & roses
        for iv_i in range(5):
            c.ellipse("mid_landmark", cx_l + 4 + iv_i * 2.4, 184 - iv_i * 8, 3.2, 2.6, "#3B6C42")

    # Grassy Rack Isle water meadow bank + shimmering River Coln chalk stream!
    c.rect("mid_water", 196, 184, 568, 16, "#4F7D46")
    c.rect("mid_water", 196, 196, 568, 36, grad=lin_grad(196, 196, 196, 232, "#3A7284", "#224B5C"))
    for gi in range(60):
        c.rect("mid_water", 210 + ((gi * 49) % 536), 200 + ((gi * 7) % 28), 12 + (gi % 4) * 5, 1.2, "#CFE8EE" if gi % 2 else "#FFE2A2", a=0.34)
        c.rect("lit_night", 212 + ((gi * 49) % 536), 200 + ((gi * 7) % 28), 10 + (gi % 3) * 5, 1.1, "#FFD882", a=0.28)
    # Swaying watercress reeds & gliding white mute swans!
    for rx_w in range(218, 740, 26):
        c.ellipse("mid_water", rx_w, 196, 5.2, 3.4, "#3B6C42", a=0.86)
    _draw_swan(c, 342, 214, 1)
    _draw_swan(c, 616, 216, -1)

    # Charming humped honey-stone arched River Coln FOOTBRIDGE (cx=480, near_street!)
    c.path("near_street", "M424,232L424,210Q480,182,536,210L536,232Z", grad=lin_grad(424, 182, 536, 232, "#EAD2A2", "#B89A6C"))
    c.path("near_street", "M438,232Q480,198,522,232Z", "#1D4454")
    c.path("near_street", "M422,208Q480,178,538,208L538,213Q480,184,422,213Z", "#F4E4BE")


def _draw_flanking_inns(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for bx, bw, btop, door_c, awc in [
        (6.0, 212.0, 94.0, "#3B6652", "#2F5E48"),
        (742.0, 212.0, 96.0, "#8E2834", "#8E2834"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F2D8A6", "#C4A474"))
        for fi in range(52):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 196), btop + 8 + ((fi * 17) % 120), 5.0, 2.0, "#FFF2D2" if fi % 2 else "#8E744E", a=0.28)
        c.poly("mid_architecture", [(bx - 8, btop), (bx + bw * 0.5, btop - 28), (bx + bw + 8, btop)], grad=lin_grad(bx, btop - 28, bx + bw, btop, "#7E7870", "#524E48"))
        for wx in (bx + 26, bx + 92, bx + 158):
            c.rect("mid_architecture", wx - 2, btop + 18, 34, 28, "#FAF2E0")
            c.rect("mid_architecture", wx, btop + 20, 30, 24, "#2A3642")
            c.rect("mid_architecture", wx + 14.4, btop + 20, 1.2, 24, "#FAF2E0")
            c.rect("lit_night", wx + 1.2, btop + 21.2, 27.6, 21.6, "#FFE29C", a=0.80)
            c.rect("lit_night", wx + 14.4, btop + 21.0, 1.2, 22, "#362820", a=0.88)
        c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
        c.rect("mid_architecture", bx + 14, gy - 52, bw - 28, 38, "#624834")
        c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.74)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, door_c if ln == "mid_architecture" else "#201818")
            c.rect(ln, bx + 142, gy - 48, 28, 34, door_c)
            c.rect(ln, bx + 146, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        for lp_x in (bx + 42, bx + 84, bx + 124):
            c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 14, 10, awc, "#FAF4E4", "#1B1818")


def _draw_bibury_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CBBCA0", "#8E8068"))
    c.path("ground_surface", f"M0,{gy + 20}Q240,{gy + 14},480,{gy + 22}Q720,{gy + 30},960,{gy + 18}L960,{gy + 46}Q720,{gy + 58},480,{gy + 48}Q240,{gy + 40},0,{gy + 46}Z", "#B8A88C", a=0.58)
    c.path("ground_surface", f"M0,{gy + 60}Q280,{gy + 52},540,{gy + 64}Q760,{gy + 74},960,{gy + 60}L960,320L0,320Z", "#82745C", a=0.52)
    for gi in range(54):
        gx_v = 8 + ((gi * 67) % 944)
        c.ellipse("ground_surface", gx_v, gy + 1.5, 8.5, 3.6, "#4A7844" if gi % 2 else "#649250", a=0.88)
        if gi % 3 == 0:
            c.ellipse("ground_surface", gx_v + 2.0, gy - 0.5, 1.8, 1.8, "#F4DA58", a=0.90)
    for i in range(620):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 6 + ((i * 31 + (i // 17) * 11) % 78)
        c.ellipse("ground_surface", fx, fy, 1.4 + (i % 3) * 0.7, 0.9 + (i % 2) * 0.4, "#F6EEDA" if i % 3 == 0 else "#5A4E3C" if i % 2 else "#A49478", a=0.36)

    c.botanical_tree(258, gy, 118, 30, 22, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=17)
    c.botanical_tree(704, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=31)

    for lx in (218, 384, 576, 742):
        c.rect("near_street", lx - 1.6, 158, 3.2, gy - 158, "#263030")
        c.poly("near_street", [(lx - 4.8, 158), (lx + 4.8, 158), (lx + 3.4, 162), (lx - 3.4, 162)], "#263030")
        c.ellipse("near_street", lx, 153, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 153, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 153, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 158), (lx + 7, 158), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)


def build_bibury() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/cotswolds/bibury",
        "Bibury",
        "Arlington Row · River Coln · Arched Bridge · Swans",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_arlington_row(c)
    _draw_flanking_inns(c)
    _draw_bibury_lane(c)
    return c.to_scene_dict()
