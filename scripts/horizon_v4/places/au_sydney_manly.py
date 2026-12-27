"""#216 Australia · Sydney · Manly — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x The Corso Norfolk Pines & Manly Wharf:
  - Distinct coastal town-avenue composition from #007 beachfront:
      • Warm Tasman sunset-to-peach sky w/ drifting cumulus, gliding
        pelicans/gulls, crescent moon & Random(21602) starfield
      • Iconic THE CORSO pedestrian mall framed by flanking sunlit coastal
        Federation brick-and-cream surf-shop / gelato terraces with red
        terracotta hip roofs, timber verandas & festoon string lights
      • Central vista opening straight down The Corso to towering tiered
        NORFOLK ISLAND PINES, historic Manly Surf Club pavilion, gentle
        turquoise Manly Cove surf & North Head sandstone bluff!
      • Classic brick-and-paver pedestrian Corso mall dusted with pine
        needles, wooden surfboards, striped café umbrellas & benches
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_corso_shop(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    wa, wb = ("#EEDEC6", "#C8B294") if is_left else ("#DFE6E4", "#B2C2C0")
    c.rect("mid_architecture", x, top_y + 14, w, gy - top_y - 14, grad=lin_grad(x, top_y + 14, x, gy, wa, wb))
    # Subtle weatherboard / masonry relief courses
    for ry in range(int(top_y + 22), int(gy - 46), 8):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.85, "#9A866E" if is_left else "#7A8C8A", a=0.25)
    # Classic Australian terracotta Marseille barrel-tile hip roof & cresting
    c.poly("mid_architecture", [(x - 10, top_y + 16), (x + 16, top_y - 6), (x + w - 16, top_y - 6), (x + w + 10, top_y + 16)], "#B65238")
    for tx_r in range(int(x + 6), int(x + w - 4), 9):
        c.rect("mid_architecture", tx_r, top_y - 4, 1.3, 18, "#72301F", a=0.38)
    for sx_e in range(int(x - 8), int(x + w + 9), 9):
        c.ellipse("mid_architecture", sx_e, top_y + 16, 3.4, 1.8, "#823824")
    # Upper coastal Federation arched windows w/ teal/terracotta shutters & flower boxes
    for ci in range(3):
        wx = x + 14 + ci * ((w - 28 - 32) / 2.0)
        wy = top_y + 28
        c.rect("mid_architecture", wx - 5.0, wy, 5.0, 26, "#2E7C88" if is_left else "#C4543E")
        c.rect("mid_architecture", wx + 32, wy, 5.0, 26, "#2E7C88" if is_left else "#C4543E")
        c.rect("mid_architecture", wx, wy, 32, 26, "#242224")
        c.rect("lit_night", wx + 2, wy + 2, 28, 22, "#FFE29E" if (ci + int(x)) % 2 == 0 else "#FFD380", a=0.78)
        c.rect("mid_architecture", wx + 15.2, wy, 1.6, 26, "#F4EEE2")
        c.rect("lit_night", wx + 15.2, wy, 1.6, 26, "#3C3630", a=0.80)
        c.rect("mid_architecture", wx - 3, wy + 26, 38, 2.8, "#7C6450")
    # Hanging surf-shop / gelato blade sign (crisp Day & Night!)
    bsx = x + (w - 4 if is_left else -11)
    c.rect("mid_architecture", bsx, top_y + 26, 15, 26, "#24363E")
    c.rect("mid_architecture", bsx + 2, top_y + 28, 11, 22, "#F6EED8")
    c.ellipse("mid_architecture", bsx + 7.5, top_y + 39, 3.4, 3.4, "#2E8A94" if is_left else "#EE7252")
    c.rect("lit_night", bsx + 2, top_y + 28, 11, 22, "#FFE8B0", a=0.86)
    c.ellipse("lit_night", bsx + 7.5, top_y + 39, 3.4, 3.4, "#2E8A94" if is_left else "#EE7252", a=0.92)
    # Ground-floor gelato/espresso/surf shopfront w/ scalloped striped awning
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#23201E")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#F8CA7A", a=0.70)
    for pi_l in (x + w * 0.30, x + w * 0.50, x + w * 0.70):
        c.rect("lit_night", pi_l - 0.5, gy - 40, 1.0, 9.0, "#3E302C", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 30, 2.6, 2.2, "#FFF6D4", a=0.92)
    c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 8.2, 6, "#2E8A94" if is_left else "#D85E42", "#FAF5EC", "#241E1C")
    # Leaning pastel surfboards & sidewalk bench
    sbx = x + (w - 24 if is_left else 24)
    c.path("near_street", f"M{sbx - 3},{gy}Q{sbx - 5},{gy - 22},{sbx},{gy - 34}Q{sbx + 5},{gy - 22},{sbx + 3},{gy}Z", "#EE7A52" if is_left else "#3CA8A4")
    c.rect("near_street", sbx - 0.6, gy - 28, 1.2, 26, "#FAF4E6", a=0.82)
    bx = x + (16 if is_left else w - 48)
    c.rect("near_street", bx, gy - 11, 30, 2.6, "#8E6440")
    c.rect("near_street", bx + 3, gy - 8.4, 2.0, 8.4, "#322A28")
    c.rect("near_street", bx + 25, gy - 8.4, 2.0, 8.4, "#322A28")


def _draw_norfolk_pine(c: PlaceSceneCanvas, x: float, gy: float, h: float) -> None:
    c.rect("near_street", x - 3.0, gy - h, 6.0, h, "#4D3B30")
    for ti in range(9):
        frac = ti / 8.0
        tw = 30 - frac * 22
        ty = gy - h * (0.24 + frac * 0.76)
        c.poly("near_street", [(x - tw, ty + 7), (x, ty - 5), (x + tw, ty + 7)], "#1F4F3B" if ti % 2 == 0 else "#2D6B4B")
        c.poly("near_street", [(x - tw, ty + 7), (x, ty - 5), (x, ty + 7)], "#3E8058", a=0.45)


def _draw_sky_and_manly(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 26
    # Warm Tasman sunset-to-peach sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#1B467C", "#F6A880", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, water_top - 38, grad=lin_grad(0, 42, 0, water_top + 6, "#887AA0", "#FFEAC8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 158, 158, grad=rad_grad(480, 120, 158, "#FFF8E4", "#F2906C", 0.36, 0.0))
    c.cirrus_streak(186, 22, 210, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E2DCEB", 0.26)
    c.cumulus_bank(216, 48, 152, 12, "#464B76", "#B68098", "#FFE8CA", a=0.36, seed=216)
    c.cumulus_bank(748, 46, 156, 12, "#3E4370", "#AC7490", "#FADDC4", a=0.36, seed=44)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21602)
    for i in range(58):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))
    # Gliding gulls over The Corso
    for gx_b, gy_b in [(352, 68), (374, 60), (586, 66), (610, 58)]:
        c.path("sky_haze", f"M{gx_b - 6},{gy_b}Q{gx_b - 3},{gy_b - 3.4},{gx_b},{gy_b}Q{gx_b + 3},{gy_b - 3.4},{gx_b + 6},{gy_b}L{gx_b + 5.2},{gy_b + 1.0}Q{gx_b + 3},{gy_b - 1.9},{gx_b},{gy_b + 1.2}Q{gx_b - 3},{gy_b - 1.9},{gx_b - 5.2},{gy_b + 1.0}Z", "#F8F4EC", a=0.72)

    # Distant North Head sandstone bluff & turquoise Manly Cove surf vista
    c.path("far_horizon", f"M180,{water_top + 2}Q360,{water_top - 42},560,{water_top - 26}Q690,{water_top - 36},780,{water_top + 2}Z", "#6E7884", a=0.76)
    c.rect("mid_water", 180, water_top, 600, 30, grad=lin_grad(180, water_top, 180, gy, "#1E7F9C", "#52CEC8"))
    rng_w = random.Random(21699)
    for _ in range(22):
        c.wave_glint("mid_water", rng_w.uniform(220, 740), water_top + rng_w.uniform(3, 21), rng_w.uniform(18, 42), 1.3, "#FFF0D0", 0.36)
    # Historic brick-and-cream Manly Surf Club pavilion crowning Corso beach end!
    c.rect("mid_landmark", 412, gy - 44, 136, 38, "#EFE4D0")
    c.poly("mid_landmark", [(404, gy - 42), (424, gy - 58), (536, gy - 58), (556, gy - 42)], "#B45238")
    for rt_m in range(422, 540, 12):
        c.rect("mid_landmark", rt_m, gy - 56, 1.2, 14, "#74301E", a=0.35)
    c.rect("mid_landmark", 479, gy - 76, 2.0, 18, "#E8E4DC")
    c.rect("mid_landmark", 481, gy - 75, 11, 4.2, "#D8342A")
    c.rect("mid_landmark", 481, gy - 70.8, 11, 4.2, "#F6C834")
    for wi in range(5):
        c.rect("mid_landmark", 426 + wi * 24, gy - 34, 12, 16, "#2A3238")
        c.rect("lit_night", 427 + wi * 24, gy - 33, 10, 14, "#FFE29E", a=0.76)
        c.rect("mid_landmark", 431.4 + wi * 24, gy - 34, 1.2, 16, "#EFE4D0")
    c.rect("mid_landmark", 408, gy - 10, 144, 10, "#9E523E")
    for sx_a in (402, 558):
        c.rect("near_street", sx_a - 4.5, gy - 8.2, 9.0, 8.2, "#C46B4C")
        c.ellipse("near_street", sx_a, gy - 11.8, 6.6, 4.2, "#326B46")

    # Iconic flanking The Corso surf-shop & gelato terraces!
    _draw_corso_shop(c, 8, 192, 92, True)
    _draw_corso_shop(c, 760, 192, 92, False)

    # Signature tall tiered Norfolk Island Pines lining The Corso pedestrian mall!
    _draw_norfolk_pine(c, 240, gy, 118)
    _draw_norfolk_pine(c, 326, gy, 98)
    _draw_norfolk_pine(c, 634, gy, 100)
    _draw_norfolk_pine(c, 720, gy, 120)

    # Continuous thin closed festoon light catenary spanning The Corso mall
    x0_f, x1_f, yf, sag = 200, 760, 122, 20
    mx_f = (x0_f + x1_f) * 0.5
    c.path("near_street", f"M{x0_f},{yf}Q{mx_f},{yf + sag},{x1_f},{yf}L{x1_f},{yf + 1.3}Q{mx_f},{yf + sag + 1.3},{x0_f},{yf + 1.3}Z", "#382C2E", a=0.58)
    for bi in range(18):
        t = (bi + 1) / 19.0
        bx = x0_f + (x1_f - x0_f) * t
        by = yf + sag * 2.0 * t * (1.0 - t)
        c.ellipse("lit_night", bx, by + 2.6, 2.4, 2.8, "#FFF4C2", a=0.94)
        c.glow_halo(bx, by + 2.6, 10, "#FFE296", "#E89834", 0.26)
    # Striped café umbrellas, timber Corso benches & potted coastal agaves
    for ux_u, ucol in [(378, "#2E8A94"), (582, "#EE7252")]:
        c.rect("near_street", ux_u - 1.0, gy - 32, 2.0, 32, "#6E5844")
        c.poly("near_street", [(ux_u - 24, gy - 26), (ux_u, gy - 37), (ux_u + 24, gy - 26)], ucol)
        c.poly("near_street", [(ux_u - 12, gy - 26), (ux_u, gy - 37), (ux_u + 12, gy - 26)], "#FAF5EC", a=0.72)
        c.rect("near_street", ux_u - 11, gy - 12, 22, 2.2, "#8E6440")
    for px_c in (218, 268, 348, 612, 692, 742):
        c.rect("near_street", px_c - 4.4, gy - 8.0, 8.8, 8.0, "#B85E42")
        c.ellipse("near_street", px_c, gy - 11.6, 6.4, 4.2, "#2F6C46")
        c.ellipse("near_street", px_c + 1.5, gy - 13.0, 3.0, 2.0, "#54A064", a=0.84)
    for lx_p in (284, 412, 548, 676):
        c.rect("near_street", lx_p - 2.4, gy - 4, 4.8, 4, "#2A3238")
        c.rect("near_street", lx_p - 1.4, gy - 38, 2.8, 34, "#323E46")
        c.ellipse("lit_night", lx_p, gy - 40, 3.8, 3.8, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 40, 14, "#FFE69C", "#E89834", 0.30)

    # Warm herringbone terracotta-brick & sandstone Corso pedestrian mall!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B89A82", "#886E5C"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 7.0, "#A85E46", a=0.88)
    for ry in (gy + 18, gy + 34, gy + 52, gy + 70):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#543A2C", a=0.38)
    for r_i, (ry0, ry1) in enumerate([(gy + 7, gy + 18), (gy + 18, gy + 34), (gy + 34, gy + 52), (gy + 52, gy + 70), (gy + 70, gy + 88)]):
        off_b = (r_i % 2) * 24
        for sx_p in range(off_b, int(PLACE_VB_W), 48):
            c.rect("ground_surface", sx_p, ry0, 1.0, ry1 - ry0, "#543A2C", a=0.26)
    rng = random.Random(216)
    for gi in range(790):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 8, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F8F0E2" if gi % 2 else "#423228", a=0.24)
    for lx_p in (104, 284, 412, 548, 676, 856):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE2A2", "#886E5C", 0.24, 0.0))


def build_manly_corso() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "au/sydney/manly",
        "Manly",
        "The Corso · Norfolk Pines · Surf Club · Manly Cove",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_manly(c)
    return c.to_scene_dict()
