"""#211 Taiwan · Taipei — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Taipei 101 & Raohe Night Market:
  - Luminous Taiwanese basin dusk sky shifting indigo-violet -> coral-rose
    -> warm tangerine horizon with cumulus, crescent moon & Random(21102) stars
  - Iconic centerpiece TAIPEI 101 towering above lush Elephant Mountain
    (Xiangshan) ridge:
      • Unmistakable tapered podium base + 8 stacked flared jade-glass
        bamboo-box pagoda segments with sunlit cyan west facets
      • Signature circular bronze/gold ruyi lucky-coin medallions at base
        of upper shaft + stepped crown & slender lightning spire
  - Flanking bustling Taipei Night Market arcade shophouses (ceramic tile
    upper stories, stacked neon vertical blade signs in teal/amber/crimson,
    striped stall awnings, glowing crimson paper lanterns & steam clouds
    curling from street-food carts!)
  - Continuous closed festoon lantern catenary across rain-slick terrazzo
    market lane reflecting red & golden night-market lights!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_taipei_101(c: PlaceSceneCanvas, cx: float, base_y: float) -> None:
    # Tapered stone-and-glass podium pedestal anchoring Taipei 101 above Elephant Mountain
    c.poly("mid_landmark", [(cx - 32, base_y), (cx - 21, base_y - 38), (cx + 21, base_y - 38), (cx + 32, base_y)], grad=lin_grad(cx - 32, base_y - 38, cx + 32, base_y, "#4C8292", "#203B4C"))
    # Circular signature golden Ruyi lucky-coin medallion crest atop podium
    c.ellipse("mid_landmark", cx, base_y - 33, 6.8, 6.8, "#D4A446")
    c.ellipse("mid_landmark", cx, base_y - 33, 2.8, 2.8, "#294D5C")
    # Iconic 8 stacked flared bamboo-box pagoda modules!
    seg_h = 11.4
    for si in range(8):
        sy_bot = base_y - 38 - si * seg_h
        sy_top = sy_bot - seg_h
        bot_hw = 17.5 - si * 0.25
        top_hw = 22.8 - si * 0.30
        c.poly(
            "mid_landmark",
            [(cx - bot_hw, sy_bot), (cx - top_hw, sy_top), (cx + top_hw, sy_top), (cx + bot_hw, sy_bot)],
            grad=lin_grad(cx - top_hw, sy_top, cx + top_hw, sy_bot, "#58A6AC", "#245466"),
        )
        # Sunlit west cyan highlight edge on each flared segment
        c.poly(
            "mid_landmark",
            [(cx - bot_hw, sy_bot), (cx - top_hw, sy_top), (cx - top_hw * 0.35, sy_top), (cx - bot_hw * 0.35, sy_bot)],
            "#8CD8D8",
            a=0.58,
        )
        # Crisp dark structural notch separating bamboo-box tiers & subtle glowing rim!
        c.rect("mid_landmark", cx - top_hw - 0.8, sy_top, (top_hw + 0.8) * 2, 1.8, "#1C3B48")
        c.rect("lit_night", cx - top_hw + 1.5, sy_top + 1.8, (top_hw - 1.5) * 2, 1.6, "#8CF2E8", a=0.72)
        # Tiny corner Ruyi scroll brackets, vertical curtain mullions & illuminated office strips
        for mx_m in (-13, -6, 0, 6, 13):
            c.rect("mid_landmark", cx + mx_m - 0.4, sy_top + 1.8, 0.8, seg_h - 1.8, "#1A3742", a=0.45)
        for sx_c in (-top_hw + 0.5, top_hw - 3.0):
            c.rect("mid_landmark", cx + sx_c, sy_top + 2.0, 2.5, 2.5, "#C8A44C", a=0.72)
        for wc in (-11, -4, 4, 11):
            if (si + wc) % 2 == 0:
                c.rect("lit_night", cx + wc - 1.8, sy_top + 4.4, 3.6, 3.8, "#FFE6A4", a=0.66)
    # Stepped pinnacle crown, observation deck & needle lightning spire
    top_y = base_y - 38 - 8 * seg_h
    c.rect("mid_landmark", cx - 12, top_y - 9, 24, 9, "#366E7C")
    c.rect("mid_landmark", cx - 7, top_y - 17, 14, 8, "#4A8896")
    c.rect("lit_night", cx - 10, top_y - 7, 20, 2.0, "#FFE49C", a=0.82)
    c.rect("mid_landmark", cx - 1.2, top_y - 44, 2.4, 28, "#C6E2E8")
    c.ellipse("lit_night", cx, top_y - 45, 2.0, 2.0, "#FF7A7A", a=0.95)
    c.glow_halo(cx, top_y - 45, 9, "#FF9A8A", "#FF4A4A", 0.36)
    # Subtle soft atmospheric night halo behind Taipei 101 upper shaft
    c.glow_halo(cx, base_y - 96, 46, "#8CEAE0", "#2A6B78", 0.18)


def _draw_taipei_arcade(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool
) -> None:
    gy = c.ground_y
    wa, wb = ("#E2C5AC", "#BA9880") if is_left else ("#C8C4BC", "#9A968E")
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wa, wb))
    # Characteristic Taiwanese glazed ceramic wall tile grid courses
    for ry in range(int(top_y + 10), int(gy - 48), 8):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.8, "#6E5648" if is_left else "#5E5A54", a=0.25)
    for rx_t in range(int(x + 14), int(x + w - 10), 22):
        c.rect("mid_architecture", rx_t, top_y + 6, 0.7, gy - top_y - 54, "#6E5648" if is_left else "#5E5A54", a=0.16)
    # Rooftop parapet, safety railing & corrugated metal water tank
    c.rect("mid_architecture", x - 2, top_y - 4.0, w + 4, 4.5, "#5A4C46")
    c.rect("mid_architecture", x + 8, top_y - 10, w - 16, 1.2, "#4C4442")
    for rx_r in range(int(x + 10), int(x + w - 8), 14):
        c.rect("mid_architecture", rx_r, top_y - 10, 1.1, 6.0, "#4C4442")
    tx_w = x + (22 if is_left else w - 42)
    c.rect("mid_architecture", tx_w, top_y - 18, 20, 14, "#B8C0C8")
    c.ellipse("mid_architecture", tx_w + 10, top_y - 18, 10, 3.0, "#D4DCE4")
    # Upper apartment windows with iconic Taiwanese stainless-steel security grilles & AC boxes
    for ci in range(3):
        wx = x + 14 + ci * ((w - 28 - 34) / 2.0)
        wy = top_y + 18
        c.rect("mid_architecture", wx, wy, 34, 24, "#242022")
        c.rect("lit_night", wx + 2, wy + 2, 30, 20, "#FFE29C" if (ci + int(x)) % 2 == 0 else "#FFD278", a=0.76)
        c.rect("mid_architecture", wx + 16.3, wy, 1.4, 24, "#4A423E")
        c.rect("lit_night", wx + 16.3, wy, 1.4, 24, "#3A322E", a=0.82)
        # Signature Taiwanese stainless-steel window cage grille (*tiechuang*)
        for gx_w in (wx + 6, wx + 11.5, wx + 22.5, wx + 28):
            c.rect("mid_architecture", gx_w, wy, 0.85, 24, "#B8C0C6", a=0.58)
            c.rect("lit_night", gx_w, wy, 0.85, 24, "#8E969C", a=0.45)
        c.rect("mid_architecture", wx - 2.5, wy + 24, 39, 2.5, "#6E6058")
        # Exterior window AC box
        c.rect("mid_architecture", wx + 20, wy + 18, 13, 7.5, "#C8C4BC")
        for ly_a in range(2):
            c.rect("mid_architecture", wx + 21.5, wy + 19.8 + ly_a * 2.4, 6.0, 0.9, "#6E6A64")
    # Secondary timber-louver balcony band & hanging ferns
    by2 = top_y + 56
    if by2 + 16 < gy - 50:
        for ci in (0, 2):
            wx = x + 14 + ci * ((w - 28 - 34) / 2.0)
            c.rect("mid_architecture", wx, by2, 34, 18, "#242022")
            c.rect("lit_night", wx + 2, by2 + 2, 30, 14, "#FFD888", a=0.74)
            c.rect("mid_architecture", wx + 16.3, by2, 1.4, 18, "#4A423E")
            c.rect("lit_night", wx + 16.3, by2, 1.4, 18, "#3A322E", a=0.80)
            c.rect("mid_architecture", wx - 2, by2 + 18, 38, 3.0, "#6E5A4C")
            for pf_i in range(4):
                c.ellipse("mid_architecture", wx + 4 + pf_i * 7.5, by2 + 17.5, 2.4, 1.9, "#367248" if pf_i % 2 == 0 else "#E26C48")
    # Stacked colorful Taiwanese vertical neon blade signs (crisp Day & Night!)
    signs = [(top_y + 16, 36, "#D84236", "#FFE89E"), (top_y + 58, 30, "#2C7E76", "#C8FFF4")] if is_left else [(top_y + 18, 34, "#E2A634", "#FFF4CC"), (top_y + 58, 32, "#C84A68", "#FFD8E4")]
    for sy_s, sh_s, bg_s, fg_s in signs:
        bsx = x + (w - 4 if is_left else -14)
        c.rect("mid_architecture", bsx, sy_s, 18, sh_s, "#241E20")
        c.rect("mid_architecture", bsx + 2, sy_s + 2, 14, sh_s - 4, bg_s)
        c.rect("lit_night", bsx + 2, sy_s + 2, 14, sh_s - 4, bg_s, a=0.92)
        for gi_s in range(3):
            c.rect("mid_architecture", bsx + 5, sy_s + 6 + gi_s * ((sh_s - 14) / 2.2), 8, 2.8, fg_s, a=0.92)
            c.rect("lit_night", bsx + 5, sy_s + 6 + gi_s * ((sh_s - 14) / 2.2), 8, 2.8, fg_s, a=0.95)
    # Bustling ground-floor Taiwanese night market food-stall & boba arcade (*qilou*)
    c.rect("mid_architecture", x + 10, gy - 46, w - 20, 46, "#221A1A")
    c.rect("lit_night", x + 14, gy - 42, w - 28, 38, "#FFCB72", a=0.72)
    for pi_l in (x + w * 0.28, x + w * 0.50, x + w * 0.72):
        c.rect("lit_night", pi_l - 0.5, gy - 42, 1.0, 9.0, "#3E261E", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 32, 2.6, 2.2, "#FFF6D4", a=0.92)
    c.rect("mid_architecture", x + 8, gy - 40, w - 16, 3.0, "#241816", a=0.32)
    c.scalloped_awning("mid_architecture", x + 6, gy - 48, w - 12, 8.2, 7, "#C8342E" if is_left else "#2E7872", "#FAF0DA", "#241816")
    # Glowing crimson Raohe-style hanging paper lanterns + steaming food cart!
    for lx_l in (x + 32, x + w * 0.5, x + w - 32):
        c.ellipse("mid_architecture", lx_l, gy - 28, 4.6, 5.4, "#D6342A")
        c.ellipse("lit_night", lx_l, gy - 28, 4.0, 4.8, "#FF8A54", a=0.88)
        c.rect("mid_architecture", lx_l - 2.4, gy - 34, 4.8, 1.5, "#E8C054")
        c.rect("mid_architecture", lx_l - 2.4, gy - 22.8, 4.8, 1.5, "#E8C054")
        c.glow_halo(lx_l, gy - 28, 12, "#FFAA64", "#D8382A", 0.30)
    # Street-level night-market stall steam puff
    st_x = x + (w - 46 if is_left else 46)
    c.rect("near_street", st_x - 16, gy - 16, 32, 16, "#8E5E3B")
    c.rect("near_street", st_x - 18, gy - 17.5, 36, 2.2, "#C8CFD6")
    for sm_i in range(3):
        c.ellipse("near_street", st_x - 4 + sm_i * 4.5, gy - 23 - sm_i * 5.0, 4.2 + sm_i, 2.2 + sm_i * 0.5, "#F6F2EC", a=0.28 - sm_i * 0.06)


def _draw_sky_and_taipei(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Luminous Taiwanese basin dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#172352", "#F29D7C", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, 156, grad=lin_grad(0, 42, 0, 198, "#7D588C", "#FFE4C2", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 162, 162, grad=rad_grad(480, 120, 162, "#FFF5DC", "#EA8266", 0.34, 0.0))
    c.cirrus_streak(188, 22, 208, 2.8, "#FCE2D2", 0.28)
    c.cirrus_streak(766, 20, 196, 2.8, "#E0D6F0", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#42396A", "#B27494", "#FFE4C6", a=0.36, seed=211)
    c.cumulus_bank(748, 46, 156, 12, "#3C3362", "#A66A8E", "#FADCC0", a=0.36, seed=52)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21102)
    for i in range(62):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Distant Xinyi skyscrapers & lush Elephant Mountain (Xiangshan) ridge
    for tx_d, tw_d, th_d, col_d in [
        (216, 34, 82, "#3D4B6E"), (258, 30, 96, "#2E3D60"), (296, 36, 70, "#465578"),
        (626, 34, 74, "#404F72"), (668, 32, 100, "#2D3C5E"), (708, 34, 84, "#3B4A6E"),
    ]:
        c.rect("far_horizon", tx_d, gy - th_d, tw_d, th_d, col_d, a=0.92)
        for wr in range(2, int(th_d // 10)):
            for wc in range(2):
                if (tx_d + wr * 7 + wc * 11) % 3 != 0:
                    c.rect("lit_night", tx_d + 5 + wc * (tw_d - 16), gy - wr * 9, 5.6, 3.4, "#FFE09E" if wr % 2 else "#AEE8F2", a=0.60)
    # Lush forested Elephant Mountain foothills framing base of Taipei 101
    c.path("far_horizon", f"M184,{gy}Q296,{gy - 52},418,{gy - 38}Q528,{gy - 54},652,{gy - 32}Q726,{gy - 42},776,{gy}Z", "#2E5446")
    rng_m = random.Random(21144)
    for mi in range(52):
        mx_j = 200 + (mi % 26) * 21.5 + rng_m.uniform(-4, 4)
        c.ellipse("far_horizon", mx_j, gy - rng_m.uniform(4, 28), rng_m.uniform(7, 12), rng_m.uniform(4, 7), "#214036" if mi % 2 else "#386852", a=0.82)

    # Centerpiece unmistakable TAIPEI 101!
    _draw_taipei_101(c, 480.0, gy - 12.0)

    # Flanking bustling Taipei night-market shophouse arcades!
    _draw_taipei_arcade(c, 8, 198, 92, True)
    _draw_taipei_arcade(c, 754, 198, 92, False)

    # Continuous thin closed festoon cable hung with glowing crimson Raohe night-market lanterns!
    x0_f, x1_f, yf, sag = 206, 754, 126, 22
    mx_f = (x0_f + x1_f) * 0.5
    c.path("near_street", f"M{x0_f},{yf}Q{mx_f},{yf + sag},{x1_f},{yf}L{x1_f},{yf + 1.3}Q{mx_f},{yf + sag + 1.3},{x0_f},{yf + 1.3}Z", "#382C2E", a=0.58)
    for bi in range(16):
        t = (bi + 1) / 17.0
        bx = x0_f + (x1_f - x0_f) * t
        by = yf + sag * 2.0 * t * (1.0 - t)
        c.ellipse("near_street", bx, by + 5.2, 4.2, 5.0, "#D4362C" if bi % 2 == 0 else "#E89834")
        c.ellipse("lit_night", bx, by + 5.2, 3.6, 4.2, "#FF8A54" if bi % 2 == 0 else "#FFF0A8", a=0.90)
        c.glow_halo(bx, by + 5.2, 11, "#FFB068", "#D8382A", 0.28)

    # Iconic painted Raohe/Shilin red-and-gold night market gateway posts + twin street-food stalls!
    for gx_p in (272, 688):
        c.rect("near_street", gx_p - 3.6, gy - 44, 7.2, 44, "#9E2B24")
        c.rect("near_street", gx_p - 5.2, gy - 46, 10.4, 3.2, "#E8B646")
        c.ellipse("lit_night", gx_p, gy - 49, 3.6, 3.6, "#FFF4C0", a=0.95)
        c.glow_halo(gx_p, gy - 49, 13, "#FFE28C", "#E67B28", 0.30)
    for st_cx, aw_col in [(352, "#C8342E"), (608, "#2E7872")]:
        c.rect("near_street", st_cx - 28, gy - 17, 56, 17, "#5E3C28")
        c.rect("near_street", st_cx - 30, gy - 18.5, 60, 2.2, "#CBD2D8")
        c.rect("near_street", st_cx - 26, gy - 38, 2.0, 20, "#3A2C26")
        c.rect("near_street", st_cx + 24, gy - 38, 2.0, 20, "#3A2C26")
        c.scalloped_awning("near_street", st_cx - 30, gy - 44, 60, 7.5, 5, aw_col, "#FAF0DA", "#241816")
        for bi_m in (-14, 0, 14):
            c.ellipse("lit_night", st_cx + bi_m, gy - 32, 2.6, 3.0, "#FFF4C0", a=0.92)
            c.glow_halo(st_cx + bi_m, gy - 32, 9, "#FFE28C", "#E67B28", 0.28)
        for st_o in (-16, 0, 16):
            c.rect("near_street", st_cx + st_o - 3.2, gy - 6.8, 6.4, 1.6, "#C83E34" if st_o == 0 else "#2E6EA0")
            c.rect("near_street", st_cx + st_o - 2.2, gy - 5.2, 1.2, 5.2, "#464244")
            c.rect("near_street", st_cx + st_o + 1.0, gy - 5.2, 1.2, 5.2, "#464244")
        for sm_i in range(3):
            c.ellipse("near_street", st_cx - 8 + sm_i * 7.0, gy - 24 - sm_i * 4.5, 4.0 + sm_i, 2.2 + sm_i * 0.5, "#F6F2EC", a=0.26 - sm_i * 0.05)
    # Parked vintage Taipei scooters flanking night-market walkway
    for scx, scol in [(238.0, "#5EB0A4"), (724.0, "#E07B56")]:
        for wx_s in (scx - 8, scx + 8):
            c.ellipse("near_street", wx_s, gy - 3.6, 3.6, 3.6, "#1E1C1E")
            c.ellipse("near_street", wx_s, gy - 3.6, 1.8, 1.8, "#C8CFD6")
        c.path("near_street", f"M{scx - 11},{gy - 6}Q{scx - 4},{gy - 13},{scx + 3},{gy - 10}L{scx + 6},{gy - 18}L{scx + 9},{gy - 18}L{scx + 11},{gy - 6}Z", scol)
        c.rect("near_street", scx - 8, gy - 12, 8.5, 2.2, "#4E3222")
        c.ellipse("lit_night", scx + 10.5, gy - 16.5, 1.6, 1.6, "#FFF6CE", a=0.92)

    # Rain-slick granite/terrazzo Taipei night market lane reflecting neon & lanterns!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#6E6A74", "#46424E"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 5.5, "#B05A4A", a=0.82)
    for ry in (gy + 20, gy + 40, gy + 62):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#322E38", a=0.42)
    for sx_t in range(0, int(PLACE_VB_W), 64):
        c.rect("ground_surface", sx_t, gy + 5.5, 1.0, 82.5, "#322E38", a=0.25)
    rng = random.Random(211)
    for gi in range(790):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 7, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F4EAE2" if gi % 2 else "#26222C", a=0.22)
    # Warm glowing crimson, gold & jade neon puddles reflected across rain-slick lane!
    for lx_p, rcol in [(106, "#FF8A54"), (272, "#FFD876"), (380, "#8CF2E8"), (480, "#FF8A54"), (580, "#8CF2E8"), (688, "#FFD876"), (854, "#FF8A54")]:
        c.ellipse("ground_surface", lx_p, gy + 24, 50, 12, grad=rad_grad(lx_p, gy + 24, 50, rcol, "#46424E", 0.24, 0.0))


def build_taipei() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "tw/taipei",
        "Taipei",
        "Taipei 101 · Elephant Mountain · Night Market Lanterns",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_taipei(c)
    return c.to_scene_dict()
