"""#201 South Korea · Seoul · Mapo — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Yeonnam-dong Gyeongui Line Forest Park & Hongdae:
  - Warm golden-rose-lavender Seoul indie twilight sky with drifting cumulus,
    crescent moon & Random(20102) starfield
  - Iconic Mapo / Hongdae / Yeonnam-dong atmosphere:
      • Lush linear GYEONGUI LINE FOREST PARK lawn & preserved sunken steel
        rail tracks winding through central promenade!
      • Flanking warm red-brick & cream Seoul indie café/bakery townhouses with
        striped awnings, glowing upper loft windows & rooftop terraces
      • Fairy-lit autumn zelkova & golden ginkgo trees strung with thin festoon
        bulbs, parked commuter bikes, wooden park bench & glowing acoustic
        stage mic stand silhouette!
  - Warm timber-plank & brick-edged park promenade scattered with fallen leaves!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _mapo_brick_cafe(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool
) -> None:
    gy = c.ground_y
    wa, wb = ("#B86452", "#8E4A3C") if is_left else ("#E4DAC8", "#BCB09C")
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wa, wb))
    # Subtle red-brick or warm-stucco horizontal relief courses & vertical joints
    for ry in range(int(top_y + 10), int(gy - 46), 8):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.9, "#6E3228" if is_left else "#9E9280", a=0.28)
        if is_left:
            offset = 8 if (ry // 8) % 2 == 0 else 0
            for rx_b in range(int(x + 8 + offset), int(x + w - 8), 22):
                c.rect("mid_architecture", rx_b, ry, 0.8, 7.6, "#6E3228", a=0.22)
    # Stone parapet coping & dentils under cornice
    c.rect("mid_architecture", x - 3, top_y - 4.5, w + 6, 4.8, "#4E3A36" if is_left else "#6E645A")
    for dx in range(int(x + 4), int(x + w - 4), 10):
        c.rect("mid_architecture", dx, top_y + 0.5, 4.5, 2.2, "#3C2C28" if is_left else "#5A5248", a=0.65)
    # Rooftop café railing, string-light umbrella terrace & rooftop planters!
    c.rect("mid_architecture", x + 6, top_y - 12, w - 12, 1.4, "#5E4E4A")
    for rx in range(int(x + 8), int(x + w - 6), 12):
        c.rect("mid_architecture", rx, top_y - 12, 1.2, 7.8, "#5E4E4A")
    ux = x + w * 0.5
    c.rect("mid_architecture", ux - 1.0, top_y - 25, 2.0, 20.5, "#4A3A34")
    c.poly("mid_architecture", [(ux - 22, top_y - 20), (ux, top_y - 30), (ux + 22, top_y - 20)], "#D85848" if is_left else "#2E7878")
    c.poly("mid_architecture", [(ux - 22, top_y - 20), (ux, top_y - 30), (ux, top_y - 20)], "#EA7664" if is_left else "#469490", a=0.72)
    c.poly("mid_architecture", [(ux - 22, top_y - 20), (ux + 22, top_y - 20), (ux + 20, top_y - 18.2), (ux - 20, top_y - 18.2)], "#422422", a=0.32)
    # Rooftop café tables & fairy lights draped across rail
    for tx_r in (x + 34, x + w - 34):
        c.rect("mid_architecture", tx_r - 7, top_y - 10.5, 14, 1.6, "#8E6440")
        c.rect("mid_architecture", tx_r - 0.8, top_y - 9, 1.6, 5.0, "#3A302C")
    for fi in range(7):
        fx_r = x + 16 + fi * ((w - 32) / 6.0)
        fy_r = top_y - 13.0 + (2.5 if fi % 2 else 0.0)
        c.ellipse("lit_night", fx_r, fy_r, 1.3, 1.3, "#FFF4C2", a=0.90)
    # Subtle side rooftop chimney / vent cap & exterior AC louver unit
    ax = x + (10 if is_left else w - 26)
    c.rect("mid_architecture", ax, top_y + 46, 16, 10, "#C4BEB4")
    for ly_a in range(3):
        c.rect("mid_architecture", ax + 2, top_y + 48 + ly_a * 2.6, 7.5, 1.1, "#6C6862")
    c.ellipse("mid_architecture", ax + 12.5, top_y + 51, 2.8, 2.8, "#5A5652")
    # Upper indie studio loft windows with warm interior pendants & mullions
    for ci in range(3):
        wx = x + 14 + ci * ((w - 28 - 32) / 2.0)
        wy = top_y + 16
        c.rect("mid_architecture", wx - 2, wy - 2, 36, 28, "#6E5850" if is_left else "#968A7C", a=0.55)
        c.rect("mid_architecture", wx, wy, 32, 24, "#242024")
        c.rect("lit_night", wx + 2, wy + 2, 28, 20, "#FFE29C" if (ci + int(x)) % 2 == 0 else "#FFE8BE", a=0.78)
        # Tiny interior shelf silhouette & hanging studio lamp
        c.rect("lit_night", wx + 4, wy + 15, 24, 1.4, "#9A6C42", a=0.55)
        c.ellipse("lit_night", wx + 16, wy + 6.5, 2.2, 1.6, "#FFF8D8", a=0.90)
        c.rect("mid_architecture", wx + 15.3, wy, 1.4, 24, "#4A3A34")
        c.rect("lit_night", wx + 15.3, wy, 1.4, 24, "#3E302C", a=0.84)
        c.rect("mid_architecture", wx, wy + 11.4, 32, 1.2, "#4A3A34")
        c.rect("lit_night", wx, wy + 11.4, 32, 1.2, "#3E302C", a=0.78)
        c.rect("mid_architecture", wx - 3, wy + 24, 38, 2.6, "#6E5850")
    # Secondary timber-framed balcony window row
    wy2 = top_y + 54
    if wy2 + 24 < gy - 54:
        for ci in (0, 2):
            wx = x + 14 + ci * ((w - 28 - 32) / 2.0)
            c.rect("mid_architecture", wx, wy2, 32, 22, "#242024")
            c.rect("lit_night", wx + 2, wy2 + 2, 28, 18, "#FFD88E", a=0.74)
            c.rect("mid_architecture", wx + 15.3, wy2, 1.4, 22, "#4A3A34")
            c.rect("lit_night", wx + 15.3, wy2, 1.4, 22, "#3E302C", a=0.82)
            # Flower box on sill
            c.rect("mid_architecture", wx - 1, wy2 + 21, 34, 4.0, "#7E5438")
            for bi_f in range(5):
                c.ellipse("mid_architecture", wx + 4 + bi_f * 6.0, wy2 + 20.5, 2.4, 2.0, "#D86C74" if bi_f % 2 == 0 else "#4A844A")
    # Vertical cream/sage indie café blade sign (visible both Day & Night!)
    bsx = x + w - 4 if is_left else x - 11
    c.rect("mid_architecture", bsx, top_y + 24, 15, 28, "#282224")
    c.rect("mid_architecture", bsx + 2, top_y + 26, 11, 24, "#EDE0C4" if is_left else "#CFE0DC")
    for gi_s in range(3):
        c.rect("mid_architecture", bsx + 4.5, top_y + 30 + gi_s * 6.2, 6, 3.0, "#523228" if is_left else "#284E4A", a=0.72)
    c.rect("lit_night", bsx + 2, top_y + 26, 11, 24, "#F8DDA4" if is_left else "#CFE8E2", a=0.86)
    for gi_s in range(3):
        c.rect("lit_night", bsx + 4.5, top_y + 30 + gi_s * 6.2, 6, 3.0, "#523228" if is_left else "#284E4A", a=0.82)
    # Ground-floor specialty bakery/vinyl café glass front
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#221C1E")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#F8C87A", a=0.68)
    # Warm Edison pendants & interior counter/pastry or vinyl-shelf silhouettes
    for pi_l in (x + w * 0.28, x + w * 0.50, x + w * 0.72):
        c.rect("lit_night", pi_l - 0.5, gy - 40, 1.0, 9.0, "#3E302C", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 30.2, 2.6, 2.2, "#FFF6D2", a=0.92)
    c.rect("lit_night", x + 18, gy - 16, w - 36, 12, "#6E4832", a=0.55)
    for vi_c in range(6):
        vx_c = x + 24 + vi_c * ((w - 52) / 5.0)
        c.rect("lit_night", vx_c, gy - 23, 6.2, 7.0, "#C45448" if vi_c % 2 == 0 else "#42707A", a=0.65)
    # Scalloped awning + soft shadow valance
    c.rect("mid_architecture", x + 8, gy - 38.5, w - 16, 3.2, "#241816", a=0.32)
    c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 8.0, 6, "#2C6E58" if is_left else "#C84A38", "#FAF4EA", "#241C1A")
    for mi in (x + w * 0.36, x + w * 0.66):
        c.rect("mid_architecture", mi - 1.2, gy - 40, 2.4, 36, "#3C302E")
        c.rect("lit_night", mi - 1.2, gy - 40, 2.4, 36, "#302624", a=0.84)
    # Cozy outdoor café wooden bench, chalkboard A-frame menu & potted monstera
    bx = x + (w - 44 if is_left else 16)
    c.rect("near_street", bx, gy - 11, 28, 2.6, "#8E6440")
    c.rect("near_street", bx, gy - 16.5, 28, 2.4, "#8E6440")
    c.rect("near_street", bx + 3, gy - 16.5, 2.0, 16.5, "#322A28")
    c.rect("near_street", bx + 23, gy - 16.5, 2.0, 16.5, "#322A28")
    # Small café A-frame chalkboard easel
    ex_f = x + (w - 72 if is_left else 62)
    c.poly("near_street", [(ex_f - 5, gy), (ex_f, gy - 13), (ex_f + 5, gy)], "#2E2B2A")
    c.rect("near_street", ex_f - 3.6, gy - 10.5, 7.2, 6.2, "#38443C")
    c.rect("near_street", ex_f - 2.4, gy - 9.0, 4.8, 0.9, "#F6EEDB", a=0.82)
    c.rect("near_street", ex_f - 2.4, gy - 7.0, 3.6, 0.9, "#F6EEDB", a=0.68)
    # Parked commuter bicycle on far edge of shopfront
    cbx = x + (34 if is_left else w - 42)
    for woff in (-6.5, 6.5):
        c.ellipse("near_street", cbx + woff, gy - 5.2, 5.2, 5.2, "#2A2426")
        c.ellipse("near_street", cbx + woff, gy - 5.2, 3.8, 3.8, "#9E948A", a=0.72)
        c.ellipse("near_street", cbx + woff, gy - 5.2, 1.0, 1.0, "#2A2426")
    c.poly("near_street", [(cbx - 6.5, gy - 5.2), (cbx - 1.5, gy - 10.5), (cbx + 4.5, gy - 10.5), (cbx - 1.0, gy - 5.2)], "#4A7878" if is_left else "#D47846")
    c.rect("near_street", cbx + 3.6, gy - 13.0, 1.5, 8.0, "#3A3434")
    c.rect("near_street", cbx - 3.0, gy - 12.2, 4.2, 1.4, "#4A3224")
    px_f = x + (16 if is_left else w - 18)
    c.rect("near_street", px_f - 4.8, gy - 8.5, 9.6, 8.5, "#B45638")
    c.rect("near_street", px_f - 5.6, gy - 9.8, 11.2, 2.0, "#C86848")
    c.ellipse("near_street", px_f, gy - 13, 7.2, 5.0, "#326A40")
    c.ellipse("near_street", px_f + 2, gy - 14.5, 3.6, 2.4, "#549254", a=0.84)
    # Warm round café glowing plaque sign above awning (crisp both Day & Night!)
    c.ellipse("mid_architecture", x + w * 0.5, gy - 54, 7.6, 7.6, "#241E22")
    c.ellipse("mid_architecture", x + w * 0.5, gy - 54, 5.4, 5.4, "#F2DFB6")
    c.ellipse("mid_architecture", x + w * 0.5, gy - 54, 2.1, 2.1, "#8A5434", a=0.72)
    c.ellipse("lit_night", x + w * 0.5, gy - 54, 5.4, 5.4, "#FFE6A0", a=0.92)
    c.ellipse("lit_night", x + w * 0.5, gy - 54, 2.1, 2.1, "#8A5434", a=0.68)


def _park_tree(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, autumn: bool) -> None:
    tx, ty = x + lean, gy - h
    c.rect("near_street", x - 11, gy - 3, 22, 3.4, "#5A524C")
    c.path("near_street", f"M{x - 3.6},{gy}Q{x + lean * 0.4 - 1.8},{gy - h * 0.55},{tx - 1.5},{ty + 8}L{tx + 1.5},{ty + 8}Q{x + lean * 0.4 + 1.8},{gy - h * 0.55},{x + 3.6},{gy}Z", "#4D3E34")
    c.path("near_street", f"M{tx},{ty + 22}Q{tx - 14},{ty + 8},{tx - 22},{ty + 2}L{tx - 20},{ty - 1}Q{tx - 12},{ty + 5},{tx},{ty + 17}Z", "#4D3E34")
    c.path("near_street", f"M{tx},{ty + 18}Q{tx + 14},{ty + 4},{tx + 22},{ty - 2}L{tx + 24},{ty + 1}Q{tx + 16},{ty + 7},{tx},{ty + 22}Z", "#4D3E34")
    cols = ["#C8902C", "#B47A24", "#E4B83E", "#D8AA34", "#F2CA52"] if autumn else ["#34643E", "#285032", "#4C824A", "#3E7040", "#649C58"]
    for ox, oy, rx, ry, col in [(-20, 2, 16, 8.5, cols[0]), (20, 2, 16, 8.2, cols[1]), (-5, -13, 20, 9.5, cols[2]), (9, -5, 17, 8.5, cols[3]), (0, -22, 14, 7.6, cols[4])]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng_l = random.Random(int(x) * 23 + 201)
    for _ in range(44):
        c.ellipse("near_street", tx + rng_l.uniform(-32, 32), ty + rng_l.uniform(-28, 10), rng_l.uniform(1.8, 3.2), rng_l.uniform(1.1, 2.0), cols[4] if rng_l.random() < 0.55 else cols[1], a=0.86)
    # Soft white-gold fairy LEDs glittering through Yeonnam park trees
    for _ in range(12):
        fx = tx + rng_l.uniform(-26, 26)
        fy = ty + rng_l.uniform(-22, 8)
        c.ellipse("lit_night", fx, fy, 1.3, 1.3, "#FFF8D8", a=0.92)


def _draw_sky_and_mapo(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm golden-rose-lavender Seoul indie twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1E2654", "#F4A480", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#94648C", "#FFE8C8", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF8E4", "#EC9070", 0.36, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#FCE2D0", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E0D6EC", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#4C406E", "#B67C94", "#FFE8CA", a=0.38, seed=33)
    c.cumulus_bank(728, 48, 166, 13, "#443866", "#AC728A", "#FCE2C4", a=0.38, seed=75)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(20102)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Distant Mapo/Hapjeong mid-rise apartment gables & lush linear park hillock!
    for tx_d, tw_d, th_d in [(214, 34, 68), (254, 30, 82), (290, 38, 60), (632, 36, 66), (674, 32, 86), (712, 34, 62), (336, 26, 50), (596, 28, 52)]:
        c.rect("far_horizon", tx_d, gy - 6 - th_d, tw_d, th_d, "#58566E" if th_d > 56 else "#66627A", a=0.90)
        c.rect("far_horizon", tx_d - 2, gy - 9 - th_d, tw_d + 4, 3.0, "#403E52")
        # Rooftop tank / elevator penthouse silhouette
        c.rect("far_horizon", tx_d + tw_d * 0.35, gy - 14 - th_d, tw_d * 0.32, 5.2, "#46445C")
        for wr in range(2, int(th_d // 12)):
            for wc in range(2):
                if ((tx_d + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", tx_d + 5 + wc * (tw_d - 18), gy - 6 - wr * 11, 7.2, 4.0, "#FFD880", a=0.60)
    # Iconic distant low silhouette of Namsan/Mapo hills across the park corridor
    c.path("far_horizon", f"M320,{gy - 6}Q415,{gy - 48},482,{gy - 36}Q555,{gy - 52},650,{gy - 6}Z", "#4D4A68", a=0.72)
    # Iconic Gyeongui Line Forest Park green berm & central lawn receding gently!
    c.path("far_horizon", f"M184,{gy}Q320,{gy - 25},480,{gy - 18}Q640,{gy - 25},776,{gy}Z", "#3B6A44", a=1.0)
    c.path("far_horizon", f"M218,{gy}Q355,{gy - 16},480,{gy - 12}Q605,{gy - 16},742,{gy}Z", "#4B7E4E", a=0.68)
    # Subtle dappled park shrub tufts along berm edge
    rng_s = random.Random(20144)
    for si_b in range(26):
        sx_b = 205 + si_b * 22.0 + rng_s.uniform(-4, 4)
        sy_b = gy - rng_s.uniform(3, 14)
        c.ellipse("far_horizon", sx_b, sy_b, rng_s.uniform(5, 9), rng_s.uniform(3, 5.5), "#2D5636" if si_b % 2 else "#5A8E54", a=0.78)
    # Subtle preserved steel railway sleepers & dual converging steel rails
    c.poly("mid_landmark", [(432, gy), (528, gy), (498, gy - 22), (462, gy - 22)], "#8E847C", a=0.78)
    c.poly("mid_landmark", [(444, gy), (516, gy), (494, gy - 22), (466, gy - 22)], "#6F6760", a=0.55)
    for si in range(9):
        t_s = si / 8.5
        sy = gy - 1.6 - t_s * 19.6
        sw = 78 - t_s * 42.0
        c.rect("mid_landmark", 480 - sw * 0.5, sy, sw, 1.5 - t_s * 0.5, "#5C4638", a=0.80)
    # Left & right converging steel rails
    c.poly("mid_landmark", [(454, gy), (457, gy), (474, gy - 22), (472.5, gy - 22)], "#C8C4BE")
    c.poly("mid_landmark", [(503, gy), (506, gy), (487.5, gy - 22), (486, gy - 22)], "#C8C4BE")
    # Small park directional signpost ("연남동 / 경의선 숲길")
    c.rect("mid_landmark", 418, gy - 30, 2.2, 30, "#3E3430")
    c.rect("mid_landmark", 408, gy - 27, 22, 6.2, "#355E4B")
    c.rect("mid_landmark", 410, gy - 25.2, 14, 1.2, "#F6EED8", a=0.86)
    c.rect("mid_landmark", 410, gy - 23.0, 9, 1.1, "#F6EED8", a=0.68)
    # Low wooden busking riser, tweed amp, acoustic guitar on stand & mic stand!
    c.rect("near_street", 464, gy - 3.6, 56, 3.6, "#866242")
    c.rect("near_street", 464, gy - 3.6, 56, 1.1, "#A88058", a=0.65)
    c.rect("near_street", 498, gy - 15.5, 13, 12, "#2A2426")
    c.rect("near_street", 500, gy - 13.5, 9, 8, "#5A4E44")
    c.ellipse("near_street", 504.5, gy - 9.5, 2.8, 2.8, "#302A28", a=0.72)
    # Acoustic guitar resting on stand beside mic
    c.rect("near_street", 469.5, gy - 15, 1.6, 11.5, "#3E2C22")
    c.ellipse("near_street", 470.3, gy - 7.8, 4.2, 4.0, "#C4864A")
    c.ellipse("near_street", 470.3, gy - 11.6, 3.0, 2.8, "#D49658")
    c.ellipse("near_street", 470.3, gy - 8.8, 1.2, 1.2, "#2A1E18")
    c.rect("near_street", 479, gy - 30.5, 1.6, 27, "#2A2426")
    c.ellipse("near_street", 479.8, gy - 31.5, 2.3, 2.9, "#6E6A74")
    # Cozy picnic blanket with two iced coffee cups on lawn margin
    c.poly("near_street", [(346, gy - 2), (382, gy - 2), (376, gy - 9), (354, gy - 9)], "#D86A5A", a=0.88)
    c.poly("near_street", [(354, gy - 2), (362, gy - 2), (361, gy - 9), (356, gy - 9)], "#F4E8CE", a=0.58)
    c.poly("near_street", [(368, gy - 2), (376, gy - 2), (372, gy - 9), (366, gy - 9)], "#F4E8CE", a=0.58)
    for cx_cup in (360, 368):
        c.rect("near_street", cx_cup, gy - 8.5, 3.2, 4.6, "#FAF2E4")
        c.rect("near_street", cx_cup - 0.4, gy - 9.1, 4.0, 1.0, "#B09E8E")
    # Flanking warm red-brick & cream Seoul indie café loft townhouses
    _mapo_brick_cafe(c, 6, 188, 98, True)
    _mapo_brick_cafe(c, 766, 188, 98, False)
    # Fairy-lit autumn zelkova & golden ginkgo trees lining Gyeongui Line Forest Park!
    _park_tree(c, 232, gy - 1, 102, 8, False)
    _park_tree(c, 314, gy - 1, 88, -6, True)
    _park_tree(c, 646, gy - 1, 90, 6, True)
    _park_tree(c, 728, gy - 1, 104, -8, False)
    # Continuous thin closed festoon light cable spanning café eaves above park walk
    x0_f, x1_f, yf, sag = 194, 766, 120, 20
    mx_f = (x0_f + x1_f) * 0.5
    c.path("near_street", f"M{x0_f},{yf}Q{mx_f},{yf + sag},{x1_f},{yf}L{x1_f},{yf + 1.3}Q{mx_f},{yf + sag + 1.3},{x0_f},{yf + 1.3}Z", "#382C2E", a=0.58)
    for bi in range(18):
        t = (bi + 1) / 19.0
        bx = x0_f + (x1_f - x0_f) * t
        by = yf + sag * 2.0 * t * (1.0 - t)
        c.ellipse("lit_night", bx, by + 2.4, 2.4, 2.8, "#FFF4C2", a=0.94)
        c.glow_halo(bx, by + 2.4, 10, "#FFE296", "#E89834", 0.26)
    # Classic wooden park lamps lining linear walk
    for lx_p in (368, 430, 530, 592):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#2A2426")
        c.rect("near_street", lx_p - 1.6, gy - 40, 3.2, 36, "#3A3434")
        c.rect("near_street", lx_p - 4.4, gy - 45, 8.8, 1.8, "#282224")
        c.ellipse("lit_night", lx_p, gy - 41.5, 4.0, 3.6, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 41.5, 14, "#FFE69C", "#E89834", 0.32)

    # Warm oak-plank Gyeongui Forest Park boardwalk & brick-edged promenade!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E7E62", "#725844"))
    # Terracotta brick border soldier course edging park boardwalk
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 4.2, "#9C5242", a=0.88)
    for bx_s in range(0, int(PLACE_VB_W), 14):
        c.rect("ground_surface", bx_s, gy, 1.2, 4.2, "#5E3228", a=0.45)
    for ry in (gy + 12, gy + 26, gy + 42, gy + 60, gy + 78):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.3, "#4A3628", a=0.45)
    for tx_w in range(24, 956, 48):
        c.rect("ground_surface", tx_w, gy + 4.2, 1.2, 83.8, "#4A3628", a=0.28)
    rng = random.Random(201)
    for gi in range(690):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 5, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6E8D8" if gi % 2 else "#38281E", a=0.26)
    for _ in range(56):
        lx_l = rng.uniform(190, 380) if rng.random() < 0.5 else rng.uniform(580, 770)
        c.ellipse("ground_surface", lx_l, rng.uniform(gy + 4, gy + 50), 2.4, 1.25, "#E4B23C" if rng.random() < 0.65 else "#548248", a=0.82)
    for lx_p in (100, 368, 430, 530, 592, 860):
        c.ellipse("ground_surface", lx_p, gy + 20, 48, 12, grad=rad_grad(lx_p, gy + 20, 48, "#FFD888", "#725844", 0.24, 0.0))


def build_mapo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "kr/seoul/mapo",
        "Mapo",
        "Gyeongui Forest Park · Brick Cafés · Busking · Boardwalk",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_mapo(c)
    return c.to_scene_dict()
