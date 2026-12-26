"""#112 The Cotswolds, England — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Honey Limestone, Dry-Stone Walls & Sheep:
  - Soft golden-apricot English countryside sunset sky with misty horizon,
    cirrus streaks, pastel cumulus, crescent moon & 32 stars
  - Rolling sage, moss & sunlit emerald Cotswold hills stitched with dark
    hedgerows, meadow pasture & a winding dry-stone limestone field wall!
  - Hero centerpiece: Warm honey-limestone COTSWOLD MANOR with steep
    stone-slate gables, stone mullioned windows, tall chimneys & classic
    English parish church octagonal spire rising behind ancient oaks!
  - Peaceful grazing woolly white Cotswold sheep dot the emerald hillside
  - Flanking honey-stone Tea Room & Village Bakery with sage timber doors,
    climbing pink English roses, vintage red postbox & rustic stone arches!
  - Foreground: Winding sandy-gravel country lane (ZERO brick grid!),
    grassy buttercup verges, sculpted oaks & warm coach lanterns!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sheep(c: PlaceSceneCanvas, sx: float, sy: float, flip: int = 1) -> None:
    # Little woolly white Cotswold sheep grazing peacefully on meadow!
    c.rect("mid_water", sx - 3.6, sy - 4.0, 1.3, 4.2, "#383430")
    c.rect("mid_water", sx + 2.2, sy - 4.0, 1.3, 4.2, "#383430")
    c.ellipse("mid_water", sx, sy - 6.2, 6.2, 4.2, "#F6F2E8")
    c.ellipse("mid_water", sx - 2.2, sy - 7.0, 3.6, 3.0, "#FFFFFF")
    c.ellipse("mid_water", sx + flip * 6.0, sy - 6.6, 2.6, 2.2, "#3A3632")


def _draw_sky_hills_and_manor(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1E3060", "#F8BE8C", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 138, grad=lin_grad(0, 56, 0, 198, "#C88284", "#FFE8B8", 0.0, 0.40))
    c.ellipse("sky_haze", 480, 126, 246, 114, grad=rad_grad(480, 126, 246, "#FFF8E2", "#E69870", 0.50, 0.0))
    c.cirrus_streak(192, 22, 188, 3.0, "#FFEAD2", 0.28)
    c.cirrus_streak(738, 20, 196, 3.2, "#F2CCE0", 0.28)
    c.cumulus_bank(288, 42, 152, 14, "#686C9E", "#D094A6", "#FFE8C8", a=0.40, seed=17)
    c.cumulus_bank(704, 38, 160, 14, "#5C6096", "#C48A9E", "#FCE0BE", a=0.38, seed=31)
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
        sx = 20 + ((i * 289 + (i % 5) * 37 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Rolling misty English Cotswold downs & patchwork hedgerows
    c.path("far_horizon", "M0,158Q168,108,358,136Q548,104,742,134Q864,116,960,144L960,200L0,200Z", "#6E8478", a=0.78)
    c.path("far_horizon", "M0,172Q200,130,404,154Q600,122,800,154Q900,140,960,160L960,210L0,210Z", "#567456", a=0.86)
    for hi in range(42):
        hx_r = 24 + ((hi * 53) % 912)
        hy_r = 140 + ((hi * 17) % 28)
        c.ellipse("far_horizon", hx_r, hy_r, 12.0, 5.2, "#38563A" if hi % 2 else "#496846", a=0.68)

    # Emerald sunlit pasture slope & low dry-stone limestone field wall
    c.path("mid_water", f"M0,{gy}Q260,152,480,156Q700,152,960,{gy}Z", grad=lin_grad(0, 152, 0, gy, "#5C8E4E", "#345E38"))
    for fi_g in range(140):
        c.ellipse("mid_water", 14 + ((fi_g * 47 + (fi_g // 9) * 19) % 932), 162 + ((fi_g * 11) % 52), 10.0, 4.2, "#4A7A42" if fi_g % 3 else "#6A9E56" if fi_g % 2 else "#3A6438", a=0.62)
    # Grazing white Cotswold sheep dot the green meadow!
    for sh_x, sh_y, flp in [(284, 198, 1), (318, 192, -1), (350, 202, 1), (618, 194, -1), (656, 200, 1), (688, 192, -1), (382, 188, 1), (590, 188, -1)]:
        _draw_sheep(c, sh_x, sh_y, flp)
    # Rustic dry-stone Cotswold field wall bordering pasture above lane
    for wx_s in range(0, int(PLACE_VB_W), 16):
        c.rect("mid_water", wx_s + 0.8, gy - 12, 14.4, 5.8, "#DFCFA8" if (wx_s // 16) % 2 else "#C0AF8B", rx=1.8)
        c.rect("mid_water", wx_s + 2.0, gy - 6.6, 12.4, 6.2, "#B4A280" if (wx_s // 16) % 2 else "#CEC09C", rx=1.6)

    # Distant English parish church octagonal stone spire peeking behind manor (cx=562)
    ch_x = 562.0
    c.rect("mid_landmark", ch_x - 16, 98, 32, gy - 98, grad=lin_grad(ch_x - 16, 98, ch_x + 16, 98, "#EAD6B0", "#B4A07E"))
    c.poly("mid_landmark", [(ch_x - 17, 98), (ch_x, 38), (ch_x + 17, 98)], grad=lin_grad(ch_x - 16, 38, ch_x + 16, 98, "#DFCCA6", "#A4906E"))
    c.rect("mid_landmark", ch_x - 0.8, 30, 1.6, 9, "#6E6458")
    c.path("mid_landmark", f"M{ch_x - 5},124L{ch_x - 5},108Q{ch_x},{102},{ch_x + 5},108L{ch_x + 5},124Z", "#2E343E")
    c.path("lit_night", f"M{ch_x - 3.6},122L{ch_x - 3.6},109Q{ch_x},{105},{ch_x + 3.6},109L{ch_x + 3.6},122Z", "#FFE29A", a=0.78)

    # HERO CENTERPIECE: Honey-limestone COTSWOLD MANOR with triple gables & tall chimneys!
    cx = 468.0
    mx_l, mw, mtop = cx - 86, 172.0, 114.0
    c.rect("mid_landmark", mx_l, mtop, mw, gy - mtop, grad=lin_grad(mx_l, mtop, mx_l + mw, mtop, "#F0D6A4", "#C2A272"))
    for fi_m in range(64):
        c.rect("mid_landmark", mx_l + 6 + ((fi_m * 29) % 160), mtop + 8 + ((fi_m * 17) % 102), 5.2, 2.0, "#FFF2D2" if fi_m % 2 else "#8E744E", a=0.28)
    # Steep Cotswold stone-slate pitched roof with mossy slate course flecks + triple dormered gables!
    c.poly("mid_landmark", [(mx_l - 8, mtop), (cx, mtop - 34), (mx_l + mw + 8, mtop)], grad=lin_grad(cx - 90, mtop - 34, cx + 90, mtop, "#7E7870", "#524E48"))
    for ri_m in range(44):
        frac = (ri_m % 11) / 10.0
        ry_r = mtop - 6 - (ri_m // 11) * 7
        span = mw * (1.0 - (mtop - ry_r) / 36.0)
        c.rect("mid_landmark", cx - span * 0.45 + frac * span * 0.85, ry_r, 5.2, 2.0, "#9A948A" if ri_m % 2 else "#68725C", a=0.45)
    for gx_d in (mx_l + 28, cx, mx_l + mw - 28):
        c.poly("mid_landmark", [(gx_d - 24, mtop + 4), (gx_d, mtop - 22), (gx_d + 24, mtop + 4)], "#F2D9AA")
        c.poly("mid_landmark", [(gx_d - 26, mtop + 4), (gx_d, mtop - 24), (gx_d + 26, mtop + 4), (gx_d + 21, mtop + 4), (gx_d, mtop - 18), (gx_d - 21, mtop + 4)], "#646058")
        c.rect("mid_landmark", gx_d - 8, mtop - 6, 16, 14, "#2A3642")
        c.rect("lit_night", gx_d - 6.8, mtop - 4.8, 13.6, 11.6, "#FFE29C", a=0.80)
    # Twin tall honey-stone chimney stacks with terracotta pots
    for ch_p in (mx_l + 18, mx_l + mw - 30):
        c.rect("mid_landmark", ch_p, mtop - 44, 12, 28, "#DEC292")
        c.rect("mid_landmark", ch_p + 1.5, mtop - 50, 3.5, 6.5, "#B45E42")
        c.rect("mid_landmark", ch_p + 7.0, mtop - 50, 3.5, 6.5, "#B45E42")
    # Crisp stone mullioned casement windows & arched sage timber doorway
    for wx_m in (mx_l + 22, mx_l + 68, mx_l + 124):
        c.rect("mid_landmark", wx_m - 2, mtop + 24, 30, 22, "#FAF2E0")
        c.rect("mid_landmark", wx_m, mtop + 26, 26, 18, "#2A3642")
        c.rect("mid_landmark", wx_m + 12.4, mtop + 26, 1.2, 18, "#FAF2E0")
        c.rect("lit_night", wx_m + 1.2, mtop + 27.2, 23.6, 15.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx_m + 12.4, mtop + 27.0, 1.2, 16, "#362820", a=0.88)
    c.path("mid_landmark", f"M{cx - 12},{gy}L{cx - 12},{gy - 30}Q{cx},{gy - 40},{cx + 12},{gy - 30}L{cx + 12},{gy}Z", "#3B6652")
    c.ellipse("lit_night", cx, gy - 22, 2.8, 3.2, "#FFE6A2", a=0.90)


def _draw_flanking_cottages(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for bx, bw, btop, door_c, awc in [
        (6.0, 212.0, 94.0, "#3B6652", "#2F5E48"),
        (742.0, 212.0, 96.0, "#8E2834", "#8E2834"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F2D8A6", "#C4A474"))
        for fi in range(58):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 196), btop + 8 + ((fi * 17) % 120), 5.0, 2.0, "#FFF2D2" if fi % 2 else "#8E744E", a=0.28)
        c.poly("mid_architecture", [(bx - 8, btop), (bx + bw * 0.5, btop - 28), (bx + bw + 8, btop)], grad=lin_grad(bx, btop - 28, bx + bw, btop, "#7E7870", "#524E48"))
        for ri_c in range(36):
            frac_c = (ri_c % 9) / 8.0
            ry_c = btop - 6 - (ri_c // 9) * 6
            span_c = bw * (1.0 - (btop - ry_c) / 30.0)
            c.rect("mid_architecture", bx + bw * 0.5 - span_c * 0.45 + frac_c * span_c * 0.85, ry_c, 5.2, 2.0, "#9A948A" if ri_c % 2 else "#68725C", a=0.45)
        c.rect("mid_architecture", bx + 20, btop - 36, 12, 20, "#DEC292")
        c.rect("mid_architecture", bx + 21.5, btop - 42, 3.5, 6.5, "#B45E42")
        c.rect("mid_architecture", bx + 27.0, btop - 42, 3.5, 6.5, "#B45E42")
        for wx in (bx + 26, bx + 92, bx + 158):
            c.rect("mid_architecture", wx - 2, btop + 18, 34, 28, "#FAF2E0")
            c.rect("mid_architecture", wx, btop + 20, 30, 24, "#2A3642")
            c.rect("mid_architecture", wx + 14.4, btop + 20, 1.2, 24, "#FAF2E0")
            c.rect("lit_night", wx + 1.2, btop + 21.2, 27.6, 21.6, "#FFE29C", a=0.80)
            c.rect("lit_night", wx + 14.4, btop + 21.0, 1.2, 22, "#362820", a=0.88)
        # Climbing English roses along timber Tea Room frontage
        for ri in range(10):
            c.ellipse("mid_architecture", bx + 14 + ri * 4.2, gy - 12 - ri * 5.2, 3.4, 2.8, "#3B6C42")
            if ri % 2 == 0:
                c.ellipse("mid_architecture", bx + 15 + ri * 4.2, gy - 14 - ri * 5.2, 2.4, 2.2, "#E46E88")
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


def _draw_english_country_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Soft winding sandy-limestone Cotswold country lane (ZERO brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CBBCA0", "#8E8068"))
    c.path("ground_surface", f"M0,{gy + 20}Q240,{gy + 14},480,{gy + 22}Q720,{gy + 30},960,{gy + 18}L960,{gy + 46}Q720,{gy + 58},480,{gy + 48}Q240,{gy + 40},0,{gy + 46}Z", "#B8A88C", a=0.58)
    c.path("ground_surface", f"M0,{gy + 60}Q280,{gy + 52},540,{gy + 64}Q760,{gy + 74},960,{gy + 60}L960,320L0,320Z", "#82745C", a=0.52)
    # Lush grassy buttercup verge along top edge of country lane
    for gi in range(54):
        gx_v = 8 + ((gi * 67) % 944)
        c.ellipse("ground_surface", gx_v, gy + 1.5, 8.5, 3.6, "#4A7844" if gi % 2 else "#649250", a=0.88)
        if gi % 3 == 0:
            c.ellipse("ground_surface", gx_v + 2.0, gy - 0.5, 1.8, 1.8, "#F4DA58", a=0.90)
    # Natural sandy pebbles & limestone flecks
    for i in range(690):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 6 + ((i * 31 + (i // 17) * 11) % 78)
        c.ellipse("ground_surface", fx, fy, 1.4 + (i % 3) * 0.7, 0.9 + (i % 2) * 0.4, "#F6EEDA" if i % 3 == 0 else "#5A4E3C" if i % 2 else "#A49478", a=0.36)

    # Classic vintage British RED ROYAL MAIL PILLAR BOX on grassy verge (x=222)
    pb_x = 222.0
    c.rect("near_street", pb_x - 4.8, gy - 22, 9.6, 22, "#B8282C", rx=1.2)
    c.ellipse("near_street", pb_x, gy - 22, 5.8, 3.0, "#CC3236")
    c.rect("near_street", pb_x - 3.0, gy - 16, 6.0, 1.8, "#1E1A1A")
    c.rect("near_street", pb_x - 4.8, gy - 3, 9.6, 3.0, "#242222")

    # Ancient sculpted English oak trees framing the manor
    c.botanical_tree(258, gy, 118, 32, 23, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=17)
    c.botanical_tree(704, gy, 120, 32, 23, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=31)

    for lx in (198, 368, 594, 744):
        c.rect("near_street", lx - 1.6, 158, 3.2, gy - 158, "#263030")
        c.poly("near_street", [(lx - 4.8, 158), (lx + 4.8, 158), (lx + 3.4, 162), (lx - 3.4, 162)], "#263030")
        c.ellipse("near_street", lx, 153, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 153, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 153, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 158), (lx + 7, 158), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)


def build_cotswolds() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/cotswolds",
        "The Cotswolds",
        "Honey Limestone Manor · Sheep Pasture · Dry-Stone Wall",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_hills_and_manor(c)
    _draw_flanking_cottages(c)
    _draw_english_country_lane(c)
    return c.to_scene_dict()
