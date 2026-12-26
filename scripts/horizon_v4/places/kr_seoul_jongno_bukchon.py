"""#200 South Korea · Seoul · Jongno · Bukchon — v6.2 Master-Craft Lineless Gouache Scene.

200th Studio Scene Milestone! Monument Valley x Studio Ghibli x Bukchon Hanok Village:
  - Luminous Korean autumn apricot-plum-indigo twilight sky overlooking the
    classic Bukchon hillside postcard view down to Namsan Seoul Tower & city!
  - Cascading traditional Joseon-era HANOK courtyard homes stepping up the lane:
      • Iconic curving dark charcoal giwa clay-tile roofs with scalloped eave
        tiles & raised ridge crests (yongmaru)
      • Warm ochre/terracotta-mud & granite diamond-pattern courtyard walls
        (kkotdam floral brick walls!)
      • Glowing warm hanji paper-lattice wooden doors & low stone stepping curbs
  - Iconic autumn storybook flora:
      • Knotted Korean PERSIMMON tree (gamnamu) heavy with bright orange fruit!
      • Ceramic jangdokdae fermentation crocks, red/blue cheongsachorong silk
        lanterns & warm stepped basalt-stone Bukchon hillside alley!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _hanok_house(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, base_y: float, is_left: bool
) -> None:
    # Traditional Hanok kkotdam mud-and-granite patterned wall strictly below curved roof
    c.rect("mid_architecture", x, top_y + 18, w, base_y - (top_y + 18), grad=lin_grad(x, top_y + 18, x, base_y, "#DFCFB6", "#B6A288"))
    # Decorative geometric terracotta-brick diamond wall band (kkotdam!)
    c.rect("mid_architecture", x + 2, base_y - 30, w - 4, 16, "#9C7A68", a=0.55)
    for di in range(int((w - 12) // 14)):
        dx = x + 10 + di * 14
        c.poly("mid_architecture", [(dx, base_y - 26), (dx + 5, base_y - 22), (dx, base_y - 18), (dx - 5, base_y - 22)], "#D4B696", a=0.80)
    # Granite foundation ashlar stone courses (gidan)
    c.rect("mid_architecture", x, base_y - 14, w, 14, "#968E88")
    for rx_g in range(int(x + 8), int(x + w - 4), 16):
        c.rect("mid_architecture", rx_g, base_y - 14, 1.1, 14, "#665E5A", a=0.45)
    c.rect("mid_architecture", x, base_y - 7.5, w, 1.1, "#665E5A", a=0.45)
    # Exposed dark timber pillars & lintel beam
    for px in (x + 6, x + w * 0.5, x + w - 10):
        c.rect("mid_architecture", px, top_y + 18, 4.0, base_y - top_y - 32, "#463226")
    # Sweeping curved giwa clay-tile roof projecting cleanly outward
    c.path("mid_architecture", f"M{x - 16},{top_y + 22}Q{x + w * 0.5},{top_y - 16},{x + w + 16},{top_y + 22}Z", "#343640")
    for rr_y, rr_in in [(top_y + 5, 28), (top_y + 13, 10)]:
        c.rect("mid_architecture", x + rr_in, rr_y, w - rr_in * 2, 1.2, "#20222A", a=0.58)
    c.rect("mid_architecture", x + w * 0.5 - 24, top_y + 1.0, 48, 3.2, "#6E707C")
    for ti in range(int((w + 22) // 9)):
        c.rect("mid_architecture", x - 11 + ti * 9, top_y + 19, 3.2, 3.8, "#585A66" if ti % 2 else "#22242C")
    # Subtle colorful dancheong timber brackets beneath eaves
    for bi in range(int((w - 8) // 13)):
        c.rect("mid_architecture", x + 6 + bi * 13, top_y + 22, 4.2, 3.2, "#2C7E74" if bi % 2 == 0 else "#B83B2E", a=0.78)
    # Warm glowing hanji lattice wooden doors (changhoji!)
    for ci in range(2):
        wx = x + 16 + ci * (w - 32 - 42)
        wy = top_y + 32
        c.rect("mid_architecture", wx - 2, wy - 2, 46, 32, "#5E4432")
        c.rect("mid_architecture", wx, wy, 42, 28, "#2C201A")
        c.rect("lit_night", wx + 2, wy + 2, 38, 24, "#FFE09A", a=0.78)
        for mx in range(1, 3):
            c.rect("mid_architecture", wx + mx * 14, wy, 1.3, 28, "#4A3628")
            c.rect("lit_night", wx + mx * 14, wy, 1.3, 28, "#3E2E22", a=0.84)
        c.rect("mid_architecture", wx, wy + 13.5, 42, 1.3, "#4A3628")
        c.rect("lit_night", wx, wy + 13.5, 42, 1.3, "#3E2E22", a=0.84)
    # Silk red/blue cheongsachorong lantern flanking doorway
    lx_c = x + (w - 22 if is_left else 22)
    c.rect("mid_architecture", lx_c - 2.8, base_y - 46, 5.6, 1.6, "#281E1C")
    c.ellipse("lit_night", lx_c, base_y - 42, 3.8, 2.8, "#D84838" if is_left else "#2E5E96", a=0.92)
    c.ellipse("lit_night", lx_c, base_y - 36.8, 3.8, 2.8, "#2E5E96" if is_left else "#D84838", a=0.92)
    c.glow_halo(lx_c, base_y - 39, 13, "#FFD89C", "#D85848", 0.28)
    # Terracotta jangdokdae fermentation crocks lined cleanly along foundation
    for jx_o, jh_o in [(14, 10), (24, 8), (34, 11)]:
        jx = x + (jx_o if is_left else w - jx_o - 8)
        c.ellipse("near_street", jx + 4, base_y - jh_o * 0.5, 4.2, jh_o * 0.5, "#3E2C24")
        c.rect("near_street", jx + 1.5, base_y - jh_o - 1.5, 5.0, 2.0, "#5C4236")


def _persimmon_tree(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float) -> None:
    tx, ty = x + lean, gy - h
    c.rect("near_street", x - 9, gy - 3, 18, 3.4, "#6A6260")
    c.path("near_street", f"M{x - 3.2},{gy}Q{x + lean * 0.4 - 1.8},{gy - h * 0.55},{tx - 1.5},{ty + 8}L{tx + 1.5},{ty + 8}Q{x + lean * 0.4 + 1.8},{gy - h * 0.55},{x + 3.2},{gy}Z", "#4D382E")
    c.path("near_street", f"M{tx},{ty + 20}Q{tx - 14},{ty + 8},{tx - 22},{ty + 2}L{tx - 20},{ty - 1}Q{tx - 12},{ty + 5},{tx},{ty + 15}Z", "#4D382E")
    c.path("near_street", f"M{tx},{ty + 18}Q{tx + 14},{ty + 6},{tx + 22},{ty}L{tx + 24},{ty + 3}Q{tx + 16},{ty + 9},{tx},{ty + 22}Z", "#4D382E")
    for ox, oy, rx, ry, col in [
        (-16, 2, 14, 7.8, "#B4562C"), (16, 2, 14, 7.6, "#C46232"),
        (-4, -12, 18, 9.0, "#D87A3A"), (8, -4, 15, 7.8, "#E48E42"),
    ]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    # Soft glowing dappled persimmon foliage highlights + bright hanging fruit
    rng_p = random.Random(int(x) * 31 + 200)
    for _ in range(36):
        c.ellipse("near_street", tx + rng_p.uniform(-28, 28), ty + rng_p.uniform(-22, 10), rng_p.uniform(1.8, 3.2), rng_p.uniform(1.1, 2.0), "#F2A854" if rng_p.random() < 0.5 else "#9A3E24", a=0.86)
    for _ in range(18):
        px = tx + rng_p.uniform(-24, 24)
        py = ty + rng_p.uniform(-20, 8)
        c.ellipse("near_street", px, py, 2.8, 2.4, "#FF7A28")
        c.ellipse("near_street", px - 0.8, py - 0.8, 0.9, 0.7, "#FFE0B0", a=0.80)


def _draw_sky_and_bukchon(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Luminous Korean autumn apricot-plum-indigo Bukchon twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A204C", "#F6986E", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#98587C", "#FFE8C4", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 122, 146, 146, grad=rad_grad(480, 122, 146, "#FFF8E4", "#F08C60", 0.36, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#FCE2CC", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E0D4EC", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#4E3E6C", "#BC7890", "#FFE8CA", a=0.38, seed=25)
    c.cumulus_bank(728, 48, 166, 13, "#443462", "#B26E86", "#FCE2C0", a=0.38, seed=67)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(20002)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Iconic Bukchon postcard vista: distant Seoul skyline & grounded Namsan Tower!
    c.path("far_horizon", f"M0,{gy}L0,148Q180,126,380,142Q480,118,580,142Q780,126,960,148L960,{gy}Z", "#424864", a=0.88)
    for tx_t, tw_t, th_t in [(362, 26, 72), (392, 22, 92), (420, 26, 66), (514, 26, 68), (544, 22, 96), (570, 26, 76)]:
        c.rect("far_horizon", tx_t, gy - 26 - th_t, tw_t, th_t, "#4C506C", a=0.90)
        for wr in range(2, int(th_t // 11)):
            c.rect("lit_night", tx_t + 4, gy - 26 - wr * 10, tw_t - 8, 2.2, "#FFD880" if wr % 2 == 0 else "#A8E6F4", a=0.58)
    # Slender Namsan Seoul Tower grounded cleanly into dark wooded Namsan ridge cap!
    c.rect("mid_landmark", 478, 72, 4.0, 74, "#EAE8EE")
    c.rect("mid_landmark", 470, 62, 20, 11, "#F4F2F6")
    c.rect("lit_night", 472, 65, 16, 4.2, "#7CF0FA", a=0.92)
    c.glow_halo(480, 67, 22, "#88F6FF", "#28B0C8", 0.34)
    c.rect("mid_landmark", 479, 44, 2.0, 18, "#F2F0F6")
    c.ellipse("lit_night", 480, 43, 1.8, 1.8, "#FF6E58", a=0.95)
    # Wooded ridge crest hugging Namsan Tower base so tower feels 100% anchored!
    c.path("mid_landmark", f"M392,164Q480,122,568,164Z", "#2E4648", a=1.0)
    rng_n = random.Random(20009)
    for _ in range(32):
        nx = rng_n.uniform(416, 544)
        ny = 132 + ((nx - 480) ** 2) * 0.006 + rng_n.uniform(0, 16)
        c.ellipse("mid_landmark", nx, ny, rng_n.uniform(3.5, 6.2), rng_n.uniform(2.2, 3.8), "#426860" if rng_n.random() < 0.55 else "#223A3A", a=1.0)
    # Subtle stepped hillside alley stone stair with vertical slab joints receding to Namsan vista
    for si in range(9):
        sw = 148 - si * 8
        sy = gy - 4 - si * 6.5
        c.rect("mid_landmark", 480 - sw * 0.5, sy, sw, 6.6, "#8E847E" if si % 2 == 0 else "#786E6A")
        c.rect("mid_landmark", 480 - sw * 0.5, sy, sw, 1.2, "#B8ADA6", a=0.58)
        for jx in range(4):
            cx_j = 480 - sw * 0.36 + jx * (sw * 0.24)
            c.rect("mid_landmark", cx_j, sy + 1.2, 1.0, 5.2, "#5A524E", a=0.45)
    c.poly("mid_landmark", [(400, gy), (408, gy), (442, gy - 60), (434, gy - 60)], "#6A605C")
    c.poly("mid_landmark", [(560, gy), (552, gy), (518, gy - 60), (526, gy - 60)], "#6A605C")

    # Cascading layered Bukchon Hanok courtyard residences flanking the vista!
    _hanok_house(c, 8, 168, 108, gy, True)
    _hanok_house(c, 188, 152, 126, gy, True)
    _hanok_house(c, 620, 152, 126, gy, False)
    _hanok_house(c, 784, 168, 108, gy, False)
    # Secondary upper-tier Hanok curved eaves peeking behind lower homes with subtle tile courses!
    for ux, uw, uy in [(112, 118, 92), (730, 118, 92)]:
        c.path("far_horizon", f"M{ux - 10},{uy + 18}Q{ux + uw * 0.5},{uy - 10},{ux + uw + 10},{uy + 18}Z", "#2E303A", a=0.94)
        c.rect("far_horizon", ux + 24, uy + 5, uw - 48, 2.0, "#4E505C")
        for ti_u in range(int(uw // 12)):
            c.rect("far_horizon", ux + 6 + ti_u * 12, uy + 14, 2.0, 4.0, "#1E2028", a=0.65)
        c.rect("far_horizon", ux, uy + 18, uw, 26, "#4A4446", a=0.90)

    # Knotted autumn persimmon trees flanking the central Bukchon lane!
    _persimmon_tree(c, 366, gy - 1, 88, 8)
    _persimmon_tree(c, 594, gy - 1, 90, -8)
    # Traditional warm low stone street lanterns along Bukchon lane
    for lx_p in (322, 408, 552, 638):
        c.rect("near_street", lx_p - 2.0, gy - 38, 4.0, 38, "#3C3432")
        c.rect("near_street", lx_p - 5.5, gy - 39, 11.0, 2.2, "#3C3432")
        c.ellipse("lit_night", lx_p, gy - 32, 3.6, 4.6, "#FFF2BE", a=0.95)
        c.glow_halo(lx_p, gy - 32, 14, "#FFE296", "#E89234", 0.34)

    # Warm stepped basalt-and-granite Bukchon alley flagstones scattered with persimmon leaves!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9A908A", "#68605C"))
    row_ys = [gy, gy + 14, gy + 32, gy + 54, gy + 76, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 17 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#A49A94", "#908680", "#AEA49C", "#827872", "#9A9088"][hx % 5]
            c.poly("ground_surface", [(sx0 + 1.1, y0 + 1.0), (sx0 + step - 1.1, y0 + 1.0), (sx0 + step + 1.6, y1 - 1.0), (sx0 - 1.1, y1 - 1.0)], tone, a=0.80)
    rng = random.Random(200)
    for gi in range(800):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6EFE8" if gi % 2 else "#423A38", a=0.28)
    for _ in range(44):
        c.ellipse("ground_surface", rng.uniform(280, 680), rng.uniform(gy + 3, gy + 44), 2.3, 1.3, "#E47E3A" if rng.random() < 0.65 else "#C85A32", a=0.80)
    for lx_p in (92, 264, 408, 480, 552, 696, 868):
        c.ellipse("ground_surface", lx_p, gy + 20, 46, 11, grad=rad_grad(lx_p, gy + 20, 46, "#FFD888", "#68605C", 0.24, 0.0))


def build_bukchon() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "kr/seoul/jongno/bukchon",
        "Bukchon",
        "Hanok Giwa Roofs · Kkotdam Walls · Persimmon · Namsan",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_bukchon(c)
    return c.to_scene_dict()
