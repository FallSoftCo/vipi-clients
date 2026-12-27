"""#214 Australia · Sydney · Bondi — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Bondi Icebergs Ocean Pool & Bondi Pavilion:
  - Luminous Pacific coral-gold-cerulean twilight sky w/ wispy cirrus,
    drifting cumulus, crescent moon & Random(21402) starfield
  - Iconic BONDI BEACH & HEADLANDS:
      • Layered warm ochre-sandstone Ben Buckler headland curving past
        foaming turquoise Pacific surf breakers
      • Unmistakable white Mediterranean-Art Deco BONDI PAVILION with
        terracotta Spanish barrel-tile roofs, arched loggia colonnade &
        warm amber courtyard lights
      • Signature emerald-turquoise BONDI ICEBERGS ocean rockpool perched
        above the surf with crisp painted lap lanes & white safety rails!
  - Classic red-and-yellow Aussie Surf Life Saving beach flags, striped
    beach umbrellas, coastal Norfolk pine silhouette & sunlit golden sand
    promenade dotted with shells and surfboard silhouettes
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_bondi_pavilion(c: PlaceSceneCanvas, x: float, w: float, base_y: float) -> None:
    top_y = base_y - 54
    # Classic cream-white Art Deco Mediterranean Bondi Pavilion facade
    c.rect("mid_architecture", x, top_y, w, base_y - top_y, grad=lin_grad(x, top_y, x, base_y, "#FAF6EE", "#DFD7C8"))
    # Pitched Spanish terracotta barrel-tile central & wing roofs
    c.poly("mid_architecture", [(x - 8, top_y + 2), (x + 18, top_y - 14), (x + w - 18, top_y - 14), (x + w + 8, top_y + 2)], "#B8563A")
    for tx_r in range(int(x + 8), int(x + w - 6), 9):
        c.rect("mid_architecture", tx_r, top_y - 12, 1.3, 13, "#78321F", a=0.38)
    # Central projecting pediment gable w/ iconic Bondi terracotta crest
    cx = x + w * 0.5
    c.rect("mid_architecture", cx - 36, top_y - 10, 72, 12, "#FAF6EE")
    c.poly("mid_architecture", [(cx - 42, top_y - 10), (cx, top_y - 26), (cx + 42, top_y - 10)], "#B8563A")
    c.ellipse("mid_architecture", cx, top_y - 5, 6.2, 6.2, "#2E7C88")
    c.ellipse("mid_architecture", cx, top_y - 5, 3.0, 3.0, "#F5ECD8")
    # Classic Bondi Art Deco cornice dentils & subtle plaster courses
    for ry in range(int(top_y + 12), int(base_y - 34), 8):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.85, "#C2B8A6", a=0.35)
    for dx in range(int(x + 8), int(x + w - 8), 10):
        c.rect("mid_architecture", dx, top_y + 4.4, 4.5, 2.0, "#B8B0A0", a=0.65)
    # Graceful repeating Spanish colonnade arches w/ white keystone surrounds & warm sconces!
    for ai in range(7):
        ax = x + 22 + ai * ((w - 44) / 6.0)
        c.rect("mid_architecture", ax - 11.5, base_y - 26, 23, 26, "#FAF6EE")
        c.rect("mid_architecture", ax - 9.5, base_y - 26, 19, 26, "#2A2B30")
        c.ellipse("mid_architecture", ax, base_y - 26, 9.5, 8.2, "#2A2B30")
        c.rect("lit_night", ax - 7.5, base_y - 24, 15, 22, "#FFE09A", a=0.66)
        c.ellipse("lit_night", ax, base_y - 24, 7.5, 6.6, "#FFE09A", a=0.66)
        # Tiny interior arch cross-mullion & keystone crest
        c.rect("mid_architecture", ax - 0.7, base_y - 24, 1.4, 22, "#3E3834")
        c.rect("lit_night", ax - 0.7, base_y - 24, 1.4, 22, "#3A3430", a=0.78)
        c.rect("mid_architecture", ax - 1.8, base_y - 35.5, 3.6, 3.2, "#2E7C88", a=0.80)
    # Striped teal-and-cream beach kiosk awning over central arches + potted coastal agaves
    c.scalloped_awning("mid_architecture", cx - 42, base_y - 34, 84, 7.2, 6, "#2E8A94", "#FAF5EC", "#241E1C")
    for px_b in (x + 12, x + w - 12, cx - 50, cx + 50):
        c.rect("near_street", px_b - 4.5, gy_b := base_y + 12 - 8, 9.0, 8.0, "#C46B4C")
        c.ellipse("near_street", px_b, gy_b - 3.5, 6.5, 4.2, "#3B7A58")
        c.ellipse("near_street", px_b + 1.5, gy_b - 4.8, 3.0, 2.0, "#62A874", a=0.82)
    # Upper cornice speed-line accent & classic porthole vents
    c.rect("mid_architecture", x - 2, top_y + 1, w + 4, 3.2, "#2E8A94")
    for px_v in (x + 28, x + w - 28):
        c.ellipse("mid_architecture", px_v, top_y + 13, 5.2, 5.2, "#2E7C88")
        c.ellipse("lit_night", px_v, top_y + 13, 3.4, 3.4, "#FFE4A4", a=0.78)


def _draw_icebergs_pool(c: PlaceSceneCanvas, x: float, w: float, gy: float) -> None:
    # Iconic bright-white concrete Bondi Icebergs rockpool perched along south cliff!
    top_y = gy - 26
    c.rect("mid_landmark", x - 4, top_y - 2, w + 8, 28, "#EEF2F4")
    # Glowing aquamarine-emerald ocean-fed swimming pool water
    c.rect("mid_landmark", x + 4, top_y + 3, w - 8, 19, grad=lin_grad(x, top_y + 3, x, gy, "#1DA8B4", "#4FE0D8"))
    # Crisp painted black/white Olympic lap lanes across pool
    for li in range(1, 5):
        ly = top_y + 3 + li * 3.8
        c.rect("mid_landmark", x + 6, ly, w - 12, 0.9, "#FAFBFD", a=0.78)
    # Crisp white corner pool diving blocks & safety handrail
    c.rect("near_street", x - 2, top_y - 9, w + 4, 1.5, "#FFFFFF")
    for rx in range(int(x + 4), int(x + w), 16):
        c.rect("near_street", rx, top_y - 9, 1.2, 8.0, "#DDE4E8")
    for bi in range(4):
        c.rect("mid_landmark", x + 6, top_y + 4.5 + bi * 4.2, 4.2, 2.4, "#D63E34")
    # Gentle white Pacific sea-foam splashing against outer Icebergs wall
    c.path("mid_water", f"M{x - 16},{gy - 2}Q{x - 6},{gy - 12},{x + 6},{gy - 3}L{x + 6},{gy + 3}L{x - 16},{gy + 3}Z", "#F2FBFA", a=0.78)


def _draw_sky_and_bondi(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 38
    # Luminous Pacific coral-gold-cerulean twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#1B467C", "#F6AA82", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, water_top - 38, grad=lin_grad(0, 42, 0, water_top + 6, "#887BA2", "#FFEACA", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 122, 158, 158, grad=rad_grad(480, 122, 158, "#FFF9E4", "#F4946E", 0.36, 0.0))
    c.cirrus_streak(186, 22, 210, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E2DCEB", 0.26)
    c.cumulus_bank(216, 48, 152, 12, "#464B76", "#B68098", "#FFE8CA", a=0.36, seed=214)
    c.cumulus_bank(748, 46, 156, 12, "#3E4370", "#AC7490", "#FADDC4", a=0.36, seed=69)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21402)
    for i in range(58):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Iconic distant tiered coastal Norfolk Island Pine trees framing headland & pavilion!
    for nbx, nby, nh in [(14, gy - 12, 84), (274, gy - 12, 66), (942, water_top - 48, 56)]:
        c.rect("far_horizon", nbx - 2.0, nby - nh, 4.0, nh, "#4A3A30")
        for ti in range(6):
            frac = ti / 5.0
            tw = 32 - frac * 22
            ty = nby - nh * (0.28 + frac * 0.72)
            c.poly("far_horizon", [(nbx - tw, ty + 6), (nbx, ty - 5), (nbx + tw, ty + 6)], "#24543E" if ti % 2 else "#326B4D")
    # Distant Ben Buckler sandstone headland w/ cliffside pastel apartments & coastal scrub!
    c.path("far_horizon", f"M580,{water_top + 2}Q720,{water_top - 42},840,{water_top - 30}L960,{water_top - 52}L960,{water_top + 2}Z", "#8C7864")
    c.path("far_horizon", f"M660,{water_top + 2}Q780,{water_top - 28},960,{water_top - 38}L960,{water_top + 2}Z", "#4D6D4C", a=0.72)
    rng_sc = random.Random(21477)
    for si_h in range(42):
        sx_h = 620 + si_h * 8.0 + rng_sc.uniform(-3, 3)
        sy_h = water_top - rng_sc.uniform(6, 26)
        c.ellipse("far_horizon", sx_h, sy_h, rng_sc.uniform(5, 9), rng_sc.uniform(2.8, 4.8), "#325E44" if si_h % 2 else "#5A8258", a=0.80)
    for hx_c, hw_c, hh_c, hcol in [(770, 26, 18, "#EFE4D0"), (800, 22, 16, "#E2B8A6"), (866, 28, 20, "#D8E2E4"), (902, 24, 18, "#F2E6CE")]:
        hy_c = water_top - 28 - (hx_c - 760) * 0.14
        c.rect("far_horizon", hx_c, hy_c - hh_c, hw_c, hh_c, hcol, a=0.90)
        c.rect("far_horizon", hx_c - 1, hy_c - hh_c - 2, hw_c + 2, 2.2, "#B05A42")
        c.rect("far_horizon", hx_c + 4, hy_c - hh_c + 5, 5.0, 3.6, "#323A42")
        c.rect("far_horizon", hx_c + hw_c - 9, hy_c - hh_c + 5, 5.0, 3.6, "#323A42")
        c.rect("lit_night", hx_c + 4.5, hy_c - hh_c + 5.5, 4.0, 2.6, "#FFE2A2", a=0.72)
        c.rect("lit_night", hx_c + hw_c - 8.5, hy_c - hh_c + 5.5, 4.0, 2.6, "#FFE2A2", a=0.72)
    # Graceful distant gliding Pacific seagulls
    for gx_b, gy_b in [(336, 72), (358, 64), (496, 56), (522, 66), (642, 74)]:
        c.path("sky_haze", f"M{gx_b - 6},{gy_b}Q{gx_b - 3},{gy_b - 3.6},{gx_b},{gy_b}Q{gx_b + 3},{gy_b - 3.6},{gx_b + 6},{gy_b}L{gx_b + 5.2},{gy_b + 1.0}Q{gx_b + 3},{gy_b - 2.0},{gx_b},{gy_b + 1.2}Q{gx_b - 3},{gy_b - 2.0},{gx_b - 5.2},{gy_b + 1.0}Z", "#F8F4EC", a=0.72)

    # Turquoise rolling Pacific surf & white foaming shore breaks!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 42, grad=lin_grad(0, water_top, 0, gy + 2, "#197C98", "#50CCC8"))
    for wy_f, freq in [(water_top + 10, 120), (water_top + 22, 95), (water_top + 32, 110)]:
        pts_w = []
        for wx_i in range(0, int(PLACE_VB_W) + 40, 40):
            wy_o = (4 if (wx_i // freq) % 2 == 0 else -2)
            pts_w.append(f"{wx_i},{wy_f + wy_o}")
        c.path("mid_water", f"M0,{wy_f + 3}Q160,{wy_f - 4},320,{wy_f + 2}Q480,{wy_f - 5},640,{wy_f + 2}Q800,{wy_f - 4},960,{wy_f + 2}L960,{wy_f + 6}L0,{wy_f + 6}Z", "#EEF9F7", a=0.68)
    rng_w = random.Random(21499)
    for _ in range(28):
        c.wave_glint("mid_water", rng_w.uniform(240, 880), water_top + rng_w.uniform(4, 30), rng_w.uniform(20, 48), 1.3, "#FFF0D0", 0.36)

    # Left: Iconic white Art Deco Bondi Pavilion!
    _draw_bondi_pavilion(c, 18.0, 248.0, gy - 12.0)

    # Right: Iconic emerald Bondi Icebergs Ocean Pool!
    _draw_icebergs_pool(c, 692.0, 248.0, gy)

    # Classic red-and-yellow Aussie Surf Life Saving beach flags & striped umbrellas!
    for fx_f in (364, 542):
        c.rect("near_street", fx_f - 1.2, gy - 38, 2.4, 38, "#DCE2E6")
        c.rect("near_street", fx_f + 1.2, gy - 37, 16, 6.2, "#D8342A")
        c.rect("near_street", fx_f + 1.2, gy - 30.8, 16, 6.2, "#F6C834")
    for ux_u, ucol in [(312, "#2E8A94"), (414, "#D85C76"), (492, "#EE7252"), (586, "#3B7E58"), (646, "#E8B63E")]:
        c.rect("near_street", ux_u - 1.0, gy - 32, 2.0, 32, "#6E5844")
        c.poly("near_street", [(ux_u - 24, gy - 26), (ux_u, gy - 37), (ux_u + 24, gy - 26)], ucol)
        c.poly("near_street", [(ux_u - 12, gy - 26), (ux_u, gy - 37), (ux_u + 12, gy - 26)], "#FAF5EC", a=0.72)
    # Upright retro surfboards leaning beside pavilion sand edge
    for sbx, scol in [(274, "#EE7A52"), (286, "#3CA8A4")]:
        c.path("near_street", f"M{sbx - 3},{gy}Q{sbx - 5},{gy - 22},{sbx},{gy - 34}Q{sbx + 5},{gy - 22},{sbx + 3},{gy}Z", scol)
        c.rect("near_street", sbx - 0.6, gy - 28, 1.2, 26, "#FAF4E6", a=0.80)
    # Warm Bondi promenade globe bollards along beach wall
    for lx_p in (92, 212, 690, 816, 926):
        c.rect("near_street", lx_p - 1.8, gy - 28, 3.6, 28, "#3B4A52")
        c.ellipse("lit_night", lx_p, gy - 30, 3.8, 3.8, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 30, 14, "#FFE69C", "#E89834", 0.30)

    # Iconic blue-painted Bondi surf wall + coastal sand!
    c.rect("ground_surface", 0, gy - 4, PLACE_VB_W, 8.0, "#6BA8A4", a=0.84)
    for bx_s in range(0, int(PLACE_VB_W), 32):
        c.rect("ground_surface", bx_s, gy - 4, 1.2, 8.0, "#427876", a=0.45)
    c.rect("ground_surface", 0, gy + 4, PLACE_VB_W, 84, grad=lin_grad(0, gy + 4, 0, 320, "#E4CC9E", "#C0A072"))
    for sy_r in (gy + 20, gy + 40, gy + 60, gy + 76):
        c.path("ground_surface", f"M0,{sy_r}Q240,{sy_r - 2},480,{sy_r + 1.5}Q720,{sy_r - 2},960,{sy_r + 1}L960,{sy_r + 2.5}Q720,{sy_r},480,{sy_r + 3.0}Q240,{sy_r - 0.5},0,{sy_r + 2}Z", "#A08056", a=0.20)
    rng = random.Random(214)
    for gi in range(790):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 6, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#FFF6E6" if gi % 2 else "#7A6242", a=0.24)
    for _ in range(42):
        c.ellipse("ground_surface", rng.uniform(28, 932), rng.uniform(gy + 6, gy + 54), 2.0, 1.2, "#FFF8EC" if rng.random() < 0.65 else "#F2A89C", a=0.82)
    for lx_p in (92, 212, 452, 690, 816, 926):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE2A2", "#C0A072", 0.24, 0.0))
    # Colorful woven beach towels resting visibly atop sunlit golden sand!
    for tw_x, tw_col in [(318, "#E86C7A"), (492, "#389EA4"), (594, "#F2C448")]:
        c.poly("ground_surface", [(tw_x - 18, gy + 18), (tw_x + 18, gy + 18), (tw_x + 13, gy + 10), (tw_x - 13, gy + 10)], tw_col, a=0.84)
        c.poly("ground_surface", [(tw_x - 11, gy + 18), (tw_x - 5, gy + 18), (tw_x - 3.5, gy + 10), (tw_x - 8.5, gy + 10)], "#FAF4E8", a=0.68)
        c.poly("ground_surface", [(tw_x + 5, gy + 18), (tw_x + 11, gy + 18), (tw_x + 8.5, gy + 10), (tw_x + 3.5, gy + 10)], "#FAF4E8", a=0.68)


def build_bondi() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "au/sydney/bondi",
        "Bondi",
        "Bondi Pavilion · Icebergs Ocean Pool · Surf Flags · Golden Sand",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_bondi(c)
    return c.to_scene_dict()
