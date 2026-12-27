"""#209 Thailand · Chiang Mai · Nimman — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Nimmanhaemin Creative Café Soi:
  - Warm northern-Thai pastel dusk sky with Doi Suthep forested silhouette
    rising softly across the street vista & Random(20902) starfield
  - Flanking Nimman modernist-tropical indie café townhouses (sage concrete,
    warm teak slat screens, terracotta planters, hanging coffee blade signs
    & glowing recessed Edison pendant interiors)
  - Iconic parked crimson Chiang Mai SONGTHAEW (Red Truck / Rod Daeng)
    complete with covered rear canopy bench, brass grab rails & yellow plate
  - Continuous thin closed festoon light catenary draped between raintree
    eaves above lush terrazzo café courtyard, parked vintage scooter &
    ceramic iced-matcha sidewalk tables
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_nimman_cafe(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool
) -> None:
    gy = c.ground_y
    wa, wb = ("#EDE4D2", "#C9BEAA") if is_left else ("#6B8478", "#4A6156")
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wa, wb))
    # Subtle horizontal architectural board-form concrete / plaster reveal courses
    for ry in range(int(top_y + 12), int(gy - 52), 9):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.85, "#8A7E6E" if is_left else "#3A4E44", a=0.22)
    # Modernist warm teak louver screen upper balcony + rooftop tropical terrace
    c.rect("mid_architecture", x - 3, top_y - 4, w + 6, 4.5, "#3E322C")
    for dx in range(int(x + 4), int(x + w - 4), 10):
        c.rect("mid_architecture", dx, top_y + 0.5, 4.5, 2.0, "#2E2420", a=0.58)
    for rx in range(int(x + 12), int(x + w - 8), 10):
        c.rect("mid_architecture", rx, top_y - 11, 1.4, 7.0, "#4E3D34")
    c.rect("mid_architecture", x + 10, top_y - 12, w - 20, 1.6, "#4E3D34")
    # Rooftop café parasol umbrella & glowing string lights
    ux_r = x + w * 0.5
    c.rect("mid_architecture", ux_r - 1.0, top_y - 24, 2.0, 20, "#4A3A30")
    c.poly("mid_architecture", [(ux_r - 22, top_y - 19), (ux_r, top_y - 28), (ux_r + 22, top_y - 19)], "#C85A3E" if is_left else "#E2A642")
    c.poly("mid_architecture", [(ux_r - 22, top_y - 19), (ux_r, top_y - 28), (ux_r, top_y - 19)], "#E07A5B" if is_left else "#F2C662", a=0.72)
    # Rooftop hanging string lights & lush rooftop potted palms
    for fi in range(8):
        c.ellipse("lit_night", x + 18 + fi * ((w - 36) / 7.0), top_y - 13.5 + (2.0 if fi % 2 else 0.0), 1.4, 1.4, "#FFF4C2", a=0.90)
    for px_r in (x + 26, x + w - 26):
        c.rect("mid_architecture", px_r - 5, top_y - 9, 10, 5, "#B85E3E")
        c.ellipse("mid_architecture", px_r, top_y - 12.5, 7.5, 4.5, "#2F6C46")
    # Upper studio windows framed by vertical teak sun-breaker slats
    for ci in range(3):
        wx = x + 16 + ci * ((w - 32 - 36) / 2.0)
        wy = top_y + 18
        c.rect("mid_architecture", wx, wy, 36, 32, "#24201E")
        c.rect("lit_night", wx + 2, wy + 2, 32, 28, "#FFE29E" if (ci + int(x)) % 2 == 0 else "#FFD380", a=0.76)
        # Warm interior bookshelf/hanging plant silhouette
        c.ellipse("lit_night", wx + 10, wy + 8, 3.0, 2.2, "#467848", a=0.55)
        c.rect("lit_night", wx + 4, wy + 21, 28, 1.4, "#8E5E38", a=0.55)
        c.rect("mid_architecture", wx + 17.3, wy, 1.4, 32, "#4E3628")
        c.rect("lit_night", wx + 17.3, wy, 1.4, 32, "#3B281E", a=0.82)
        c.rect("mid_architecture", wx - 3, wy + 32, 42, 3.0, "#7C583A")
        # Hanging terracotta sill planter & cascading pothos leaf dots
        c.rect("mid_architecture", wx + 4, wy + 34, 10, 4.2, "#B45638")
        for pl_i in range(4):
            c.ellipse("mid_architecture", wx + 5.5 + pl_i * 2.4, wy + 36.5 + (pl_i % 2) * 3.0, 2.2, 2.0, "#3D7E4E" if pl_i % 2 == 0 else "#5AA264")
    # Vertical teak slat architectural screen strip beside mid-facade
    sx_t = x + (w - 38 if is_left else 10)
    for ti in range(6):
        c.rect("mid_architecture", sx_t + ti * 4.8, top_y + 62, 2.6, 34, "#8A5E3B")
    # Crisp round/rectangular indie coffeehouse blade sign (both Day & Night!)
    bsx = x + (w - 4 if is_left else -12)
    c.rect("mid_architecture", bsx, top_y + 28, 16, 28, "#282222")
    c.rect("mid_architecture", bsx + 2, top_y + 30, 12, 24, "#F5E7CE")
    c.ellipse("mid_architecture", bsx + 8, top_y + 42, 3.8, 3.8, "#C94E38" if is_left else "#2E7872")
    c.rect("lit_night", bsx + 2, top_y + 30, 12, 24, "#FFE6A8", a=0.86)
    c.ellipse("lit_night", bsx + 8, top_y + 42, 3.8, 3.8, "#C94E38" if is_left else "#2E7872", a=0.92)
    # Recessed wooden espresso bar & floor-to-ceiling café glass wall
    c.rect("mid_architecture", x + 12, gy - 48, w - 24, 48, "#221C1A")
    c.rect("lit_night", x + 16, gy - 44, w - 32, 40, "#F9CA7A", a=0.70)
    for pi_l in (x + w * 0.25, x + w * 0.50, x + w * 0.75):
        c.rect("lit_night", pi_l - 0.5, gy - 44, 1.0, 9.5, "#3E2C22", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 33.5, 2.8, 2.4, "#FFF6D4", a=0.92)
    c.rect("lit_night", x + 22, gy - 16, w - 44, 12, "#6E4832", a=0.58)
    for si_c in range(8):
        sx_c = x + 26 + si_c * ((w - 58) / 7.0)
        c.rect("lit_night", sx_c, gy - 23, 5.2, 7.0, "#C95A42" if si_c % 2 == 0 else "#427A6E", a=0.66)
    for mi in (x + w * 0.36, x + w * 0.66):
        c.rect("mid_architecture", mi - 1.2, gy - 44, 2.4, 40, "#3E302C")
        c.rect("lit_night", mi - 1.2, gy - 44, 2.4, 40, "#302624", a=0.84)
    # Canvas scalloped café awning + shadow valance
    c.rect("mid_architecture", x + 8, gy - 42, w - 16, 3.0, "#241816", a=0.32)
    c.scalloped_awning("mid_architecture", x + 6, gy - 50, w - 12, 8.2, 7, "#C85A3E" if is_left else "#2E7866", "#FAF4EA", "#231B19")
    # Cozy teak bench, chalkboard easel & terracotta monstera urn
    bx = x + (w - 46 if is_left else 16)
    c.rect("near_street", bx, gy - 11.5, 30, 2.6, "#8E6440")
    c.rect("near_street", bx + 3, gy - 9.0, 2.0, 9.0, "#322A28")
    c.rect("near_street", bx + 25, gy - 9.0, 2.0, 9.0, "#322A28")
    px_f = x + (16 if is_left else w - 18)
    c.rect("near_street", px_f - 5.2, gy - 9.0, 10.4, 9.0, "#B8563A")
    c.ellipse("near_street", px_f, gy - 13.5, 7.6, 5.2, "#2F6C42")
    c.ellipse("near_street", px_f + 2.0, gy - 15.0, 3.6, 2.4, "#54A060", a=0.84)
    # Exterior AC louver unit
    ax_u = x + (12 if is_left else w - 28)
    c.rect("mid_architecture", ax_u, top_y + 62, 16, 9.5, "#C8C3BA")
    for ly_a in range(3):
        c.rect("mid_architecture", ax_u + 2, top_y + 64 + ly_a * 2.5, 7.5, 1.0, "#6E6A64")
    c.ellipse("mid_architecture", ax_u + 12.2, top_y + 66.8, 2.4, 2.4, "#5A5652")


def _draw_songthaew(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    # Iconic crimson Chiang Mai SONGTHAEW (Rod Daeng) pickup passenger truck!
    c.ellipse("near_street", cx, gy - 0.5, 42, 3.2, "#1E1918", a=0.45)
    # Covered rear passenger canopy bed & roof rack
    c.rect("near_street", cx - 36, gy - 32, 46, 19, "#B62E28")
    c.rect("near_street", cx - 38, gy - 34.5, 50, 3.0, "#8E221D")
    # Open rear side bench window showing dark shaded interior & golden grab rail
    c.rect("near_street", cx - 32, gy - 28.5, 38, 10.5, "#2A1F20")
    c.rect("lit_night", cx - 30, gy - 27.0, 34, 7.8, "#FFD684", a=0.68)
    c.rect("near_street", cx - 32, gy - 23.0, 38, 1.2, "#D8B666")
    # Pickup truck lower body & front cab
    c.rect("near_street", cx - 36, gy - 15, 62, 10.5, "#CC342D")
    c.poly("near_street", [(cx + 10, gy - 15), (cx + 10, gy - 30), (cx + 26, gy - 30), (cx + 34, gy - 15)], "#CC342D")
    # Windshield & driver side window
    c.poly("near_street", [(cx + 14, gy - 27), (cx + 25, gy - 27), (cx + 30, gy - 17), (cx + 14, gy - 17)], "#89B4C4", a=0.82)
    # White horizontal Chiang Mai route trim stripe & chrome bumper
    c.rect("near_street", cx - 36, gy - 11.2, 68, 2.0, "#F6F0E4", a=0.90)
    c.rect("near_street", cx + 31, gy - 9.0, 6.0, 3.2, "#CFD6DE")
    # Glowing headlight & warm beam
    c.ellipse("lit_night", cx + 34.5, gy - 11.5, 2.2, 2.4, "#FFF6CE", a=0.95)
    c.glow_halo(cx + 34.5, gy - 11.5, 11, "#FFE8A2", "#F2A842", 0.36)
    # Twin rubber wheels w/ bright steel rims
    for wx_t in (cx - 22, cx + 21):
        c.ellipse("near_street", wx_t, gy - 4.8, 6.0, 6.0, "#1E1C1E")
        c.ellipse("near_street", wx_t, gy - 4.8, 3.2, 3.2, "#C8CFD6")
        c.ellipse("near_street", wx_t, gy - 4.8, 1.2, 1.2, "#323438")


def _draw_raintree(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    c.path("near_street", f"M{x - 4.0},{gy}Q{x + lean * 0.4 - 2.0},{gy - h * 0.54},{tx - 1.6},{ty + 8}L{tx + 1.6},{ty + 8}Q{x + lean * 0.4 + 2.0},{gy - h * 0.54},{x + 4.0},{gy}Z", "#524136")
    c.path("near_street", f"M{tx},{ty + 20}Q{tx - 14},{ty + 8},{tx - 24},{ty + 2}L{tx - 22},{ty - 1}Q{tx - 12},{ty + 5},{tx},{ty + 16}Z", "#524136")
    c.path("near_street", f"M{tx},{ty + 18}Q{tx + 14},{ty + 6},{tx + 24},{ty - 1}L{tx + 26},{ty + 2}Q{tx + 16},{ty + 8},{tx},{ty + 22}Z", "#524136")
    cols = ["#255A3D", "#337048", "#4B8F59", "#69AD6C"]
    for ox, oy, rx, ry, col in [(-20, 2, 16, 8.2, cols[0]), (20, 2, 16, 8.2, cols[1]), (-5, -13, 20, 9.4, cols[2]), (9, -5, 17, 8.5, cols[1]), (0, -21, 14, 7.6, cols[3])]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng = random.Random(seed)
    for _ in range(44):
        c.ellipse("near_street", tx + rng.uniform(-32, 32), ty + rng.uniform(-28, 10), rng.uniform(1.9, 3.2), rng.uniform(1.2, 2.0), cols[3] if rng.random() < 0.55 else cols[1], a=0.86)
    for _ in range(10):
        c.ellipse("lit_night", tx + rng.uniform(-26, 26), ty + rng.uniform(-22, 8), 1.3, 1.3, "#FFF8D8", a=0.92)


def _draw_sky_and_nimman(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm northern-Thai pastel dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1F2C5C", "#F4A480", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 154, grad=lin_grad(0, 44, 0, 198, "#8C6D96", "#FFE8C6", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 152, 152, grad=rad_grad(480, 120, 152, "#FFF8E4", "#EC8F74", 0.36, 0.0))
    c.cirrus_streak(188, 22, 208, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(766, 20, 196, 2.8, "#E2DCEB", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#463F70", "#B47A96", "#FFE8C8", a=0.36, seed=209)
    c.cumulus_bank(746, 46, 156, 12, "#40386A", "#AC7490", "#FADDC4", a=0.36, seed=62)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(20902)
    for i in range(60):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Distant forested Doi Suthep foothill silhouette framing Nimman soi vista!
    c.path("far_horizon", f"M176,{gy}Q296,{gy - 68},420,{gy - 52}Q496,{gy - 74},604,{gy - 46}Q718,{gy - 60},790,{gy}Z", "#3B5E54")
    c.path("far_horizon", f"M196,{gy}Q320,{gy - 34},480,{gy - 28}Q640,{gy - 36},766,{gy}Z", "#2B4A42")
    # Subtle dappled tree crown clusters along foothill edge
    rng_h = random.Random(20944)
    for hi in range(68):
        hx = 192 + (hi % 34) * 16.5 + rng_h.uniform(-4, 4)
        c.ellipse("far_horizon", hx, gy - rng_h.uniform(4, 38 if 300 < hx < 660 else 22), rng_h.uniform(7, 12), rng_h.uniform(4.2, 7.2), "#214038" if hi % 3 == 0 else ("#2E5649" if hi % 3 == 1 else "#40745A"), a=0.82)
    # Distant pastel Nimman low-rise boutique hotel silhouettes (crisp frames Day & Night!)
    for tx_d, tw_d, th_d, col_d in [(226, 36, 56, "#D8C8B4"), (268, 30, 44, "#92A8A0"), (662, 34, 52, "#D2B8A6"), (704, 36, 46, "#889FA0")]:
        c.rect("far_horizon", tx_d, gy - th_d, tw_d, th_d, col_d, a=0.88)
        c.rect("far_horizon", tx_d - 2, gy - th_d - 3, tw_d + 4, 3.0, "#4E423E")
        for wr in range(2):
            for wc in range(2):
                c.rect("far_horizon", tx_d + 6 + wc * 14, gy - th_d + 10 + wr * 14, 7.2, 5.2, "#322E30")
                c.rect("lit_night", tx_d + 6.8 + wc * 14, gy - th_d + 10.8 + wr * 14, 5.6, 3.6, "#FFE096", a=0.72)

    # Flanking warm plaster & sage concrete Nimman indie cafés!
    _draw_nimman_cafe(c, 8, 198, 92, True)
    _draw_nimman_cafe(c, 754, 198, 92, False)

    # Lush string-lit raintrees lining Nimman soi
    _draw_raintree(c, 250, gy, 94, 10, 20911)
    _draw_raintree(c, 710, gy, 96, -10, 20912)
    # Iconic continuous thin closed festoon light catenary + bright Lanna tung pennants!
    x0_f, x1_f, yf, sag = 206, 754, 118, 22
    mx_f = (x0_f + x1_f) * 0.5
    c.path("near_street", f"M{x0_f},{yf}Q{mx_f},{yf + sag},{x1_f},{yf}L{x1_f},{yf + 1.3}Q{mx_f},{yf + sag + 1.3},{x0_f},{yf + 1.3}Z", "#382C2E", a=0.58)
    pen_cols = ("#E8A632", "#C93E34", "#2E7B74", "#E26C96", "#F7E6B8")
    for bi in range(18):
        t = (bi + 1) / 19.0
        bx = x0_f + (x1_f - x0_f) * t
        by = yf + sag * 2.0 * t * (1.0 - t)
        if bi % 2 == 0:
            c.poly("near_street", [(bx - 3.6, by + 1.0), (bx + 3.6, by + 1.0), (bx, by + 10.5)], pen_cols[(bi // 2) % 5], a=0.88)
        else:
            c.ellipse("lit_night", bx, by + 2.8, 2.4, 2.8, "#FFF4C2", a=0.94)
            c.glow_halo(bx, by + 2.8, 10, "#FFE296", "#E89834", 0.26)

    # Hero parked crimson Chiang Mai SONGTHAEW red truck + outdoor iced-matcha table!
    _draw_songthaew(c, 524.0, gy)
    # Sidewalk café wooden table w/ striped umbrella & mint ceramic cups
    tx_u = 372.0
    c.rect("near_street", tx_u - 1.0, gy - 36, 2.0, 36, "#4A3A30")
    c.poly("near_street", [(tx_u - 24, gy - 31), (tx_u, gy - 41), (tx_u + 24, gy - 31)], "#2E7866")
    c.poly("near_street", [(tx_u - 24, gy - 31), (tx_u, gy - 41), (tx_u, gy - 31)], "#3E927C", a=0.72)
    c.rect("near_street", tx_u - 12, gy - 12, 24, 2.4, "#8E6440")
    c.rect("near_street", tx_u - 3.5, gy - 16, 3.0, 4.0, "#75B87A")
    c.rect("near_street", tx_u + 1.5, gy - 16, 3.0, 4.0, "#FAF2E4")
    # Charming parked vintage mint scooter beside songthaew curb
    scx = 426.0
    for wx_s in (scx - 8, scx + 8):
        c.ellipse("near_street", wx_s, gy - 3.6, 3.6, 3.6, "#1E1C1E")
        c.ellipse("near_street", wx_s, gy - 3.6, 1.8, 1.8, "#C8CFD6")
    c.path("near_street", f"M{scx - 11},{gy - 6}Q{scx - 4},{gy - 13},{scx + 3},{gy - 10}L{scx + 6},{gy - 18}L{scx + 9},{gy - 18}L{scx + 11},{gy - 6}Z", "#6BB8AA")
    c.rect("near_street", scx - 8, gy - 12, 8.5, 2.2, "#5A3A26")
    c.ellipse("lit_night", scx + 10.5, gy - 16.5, 1.6, 1.6, "#FFF6CE", a=0.92)
    # Café A-frame menu chalkboard beside umbrella
    ex_n = 342.0
    c.poly("near_street", [(ex_n - 5, gy), (ex_n, gy - 13), (ex_n + 5, gy)], "#2E2B2A")
    c.rect("near_street", ex_n - 3.6, gy - 10.5, 7.2, 6.2, "#38443C")
    c.rect("near_street", ex_n - 2.4, gy - 9.0, 4.8, 0.9, "#F6EEDB", a=0.82)
    c.rect("near_street", ex_n - 2.4, gy - 7.0, 3.6, 0.9, "#F6EEDB", a=0.68)
    # Classic streetlamps flanking Nimman lane
    for lx_p in (312, 648):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#2A2426")
        c.rect("near_street", lx_p - 1.5, gy - 40, 3.0, 36, "#3A3434")
        c.ellipse("lit_night", lx_p, gy - 42, 4.0, 4.0, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 42, 14, "#FFE69C", "#E89834", 0.32)

    # Warm cream terrazzo & brick-edged Nimman café lane!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B0A090", "#7D7066"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 6.5, "#9C5440", a=0.88)
    for bx_n in range(0, int(PLACE_VB_W), 16):
        c.rect("ground_surface", bx_n, gy, 1.2, 6.5, "#5A2E22", a=0.45)
    for ry in (gy + 22, gy + 44, gy + 66):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#4A423C", a=0.36)
    for sx_n in range(0, int(PLACE_VB_W), 68):
        c.rect("ground_surface", sx_n, gy + 6.5, 1.0, 81.5, "#4A423C", a=0.22)
    rng = random.Random(209)
    for gi in range(780):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 8, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#FAF2E4" if gi % 2 else "#423832", a=0.26)
    for lx_p in (106, 312, 372, 524, 648, 854):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE096", "#7D7066", 0.24, 0.0))


def build_nimman() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "th/chiang_mai/nimman",
        "Nimman",
        "Songthaew Red Truck · Indie Cafés · Tung Flags · Doi Suthep",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_nimman(c)
    return c.to_scene_dict()
