"""#199 South Korea · Seoul · Jongno — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Gyeongbokgung Gwanghwamun Gate & Bukhansan:
  - Crisp Korean royal-indigo-persimmon-gold twilight sky rising behind the
    dramatic jagged granite spires of MT. BUKHANSAN (Baegundae Peak)!
  - Unmistakable iconic Jongno landmark:
      • Grand Joseon-dynasty GWANGHWAMUN Gate with three arched granite hongyemun
        portals, vibrant teal-and-vermilion dancheong timber eaves, sweeping dark
        giwa clay-tile double roof & flanking royal stone walls!
      • Pair of carved stone HAETAE mythic guardian pedestals framing approach
  - Historic Jongno foreground charm:
      • Flanking Korean hanok-modern tea & ceramic shops with red/blue silk
        cheongsachorong lanterns, pine/maple courtyard trees & granite square!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _gwanghwamun_gate(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    # Wide granite fortress base with ashlar courses & flanking royal palace walls
    for sgn in (-1, 1):
        wx = cx + sgn * 168 - 70
        c.rect("mid_landmark", wx, gy - 26, 140, 26, "#ABA29A")
        for ry in (gy - 20, gy - 12, gy - 5):
            c.rect("mid_landmark", wx, ry, 140, 1.1, "#6E6660", a=0.45)
        c.rect("mid_landmark", wx - 2, gy - 29, 144, 4.0, "#383A44")
    c.rect("mid_landmark", cx - 98, gy - 38, 196, 38, grad=lin_grad(cx - 98, gy - 38, cx + 98, gy, "#C2B8B0", "#8E847E"))
    for ry in (gy - 30, gy - 22, gy - 14, gy - 6):
        c.rect("mid_landmark", cx - 96, ry, 192, 1.2, "#6A605A", a=0.48)
        for bx in range(int(cx - 92), int(cx + 92), 16):
            c.rect("mid_landmark", bx + (int(ry) % 2) * 8, ry - 8.0, 1.1, 8.0, "#6A605A", a=0.35)
    # Three iconic arched granite hongyemun portals (center tallest!)
    for dx_p, pw_p, ph_p in [(-54, 24, 22), (0, 30, 28), (54, 24, 22)]:
        px = cx + dx_p
        c.path("mid_landmark", f"M{px - pw_p * 0.5},{gy}L{px - pw_p * 0.5},{gy - ph_p * 0.55}Q{px},{gy - ph_p},{px + pw_p * 0.5},{gy - ph_p * 0.55}L{px + pw_p * 0.5},{gy}Z", "#261E1C")
        c.path("lit_night", f"M{px - pw_p * 0.42},{gy}L{px - pw_p * 0.42},{gy - ph_p * 0.50}Q{px},{gy - ph_p * 0.88},{px + pw_p * 0.42},{gy - ph_p * 0.50}L{px + pw_p * 0.42},{gy}Z", "#FFD888", a=0.58)
    # Lower timber pavilion with vivid Joseon dancheong teal & vermilion brackets
    c.rect("mid_landmark", cx - 80, gy - 58, 160, 20, "#B83B2E")
    c.rect("mid_landmark", cx - 80, gy - 58, 160, 4.5, "#2C8278")
    for px in range(int(cx - 74), int(cx + 76), 15):
        c.rect("mid_landmark", px, gy - 58, 3.4, 20, "#7C221C")
    for bi in range(19):
        c.rect("mid_landmark", cx - 78 + bi * 8.6, gy - 62, 4.2, 4.2, "#E4B858" if bi % 2 == 0 else "#2C8278")
    # Royal signboard plaque centered beneath upper eave
    c.rect("mid_landmark", cx - 22, gy - 66, 44, 10, "#FAF4EA")
    c.rect("mid_landmark", cx - 19, gy - 63, 38, 4.0, "#242026", a=0.80)
    # Sweeping lower giwa clay-tile roof
    c.path("mid_landmark", f"M{cx - 104},{gy - 56}Q{cx - 56},{gy - 72},{cx - 38},{gy - 78}L{cx + 38},{gy - 78}Q{cx + 56},{gy - 72},{cx + 104},{gy - 56}Z", "#353742")
    # Upper pavilion tier & soaring double-eave giwa palace roof
    c.rect("mid_landmark", cx - 58, gy - 82, 116, 14, "#B83B2E")
    c.rect("mid_landmark", cx - 58, gy - 82, 116, 4.0, "#2C8278")
    for ui in range(11):
        c.rect("mid_landmark", cx - 52 + ui * 10.2, gy - 78, 3.0, 7.0, "#2A1816")
    c.path("mid_landmark", f"M{cx - 82},{gy - 78}Q{cx - 40},{gy - 96},{cx},{gy - 108}Q{cx + 40},{gy - 96},{cx + 82},{gy - 78}Z", "#30323C")
    for ry_i, rw_i in [(gy - 85, 134), (gy - 92, 98), (gy - 99, 64)]:
        c.rect("mid_landmark", cx - rw_i * 0.5, ry_i, rw_i, 1.2, "#1E2028", a=0.58)
    c.rect("mid_landmark", cx - 28, gy - 106, 56, 3.2, "#6E707A")
    # Golden ridge finials (chimi)
    c.rect("mid_landmark", cx - 30, gy - 109, 4.5, 5.2, "#C8A458")
    c.rect("mid_landmark", cx + 25.5, gy - 109, 4.5, 5.2, "#C8A458")
    # Carved stone Haetae guardian pedestals framing royal plaza axis
    for hx in (cx - 118, cx + 118):
        c.rect("near_street", hx - 10, gy - 14, 20, 14, "#A69E98")
        c.rect("near_street", hx - 12, gy - 16, 24, 2.5, "#C2B8B0")
        c.ellipse("near_street", hx, gy - 22, 6.2, 6.2, "#928A84")
        c.ellipse("near_street", hx + (3 if hx < cx else -3), gy - 27, 4.0, 3.8, "#827A74")


def _jongno_hanok_shop(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    # Trim stucco wall strictly below curved giwa eaves (ZERO corner ears sticking out!)
    c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, "#EBE2D4", "#C8BCA8"))
    # Exposed dark timber Hanok framing & low granite wall base (seokgyeon)
    for tx in (x + 6, x + w * 0.5, x + w - 10):
        c.rect("mid_architecture", tx, top_y + 18, 4.2, gy - top_y - 18, "#4A3628")
    c.rect("mid_architecture", x, gy - 18, w, 18, "#9C928C")
    for ry in (gy - 12, gy - 6):
        c.rect("mid_architecture", x + 2, ry, w - 4, 1.0, "#6E6460", a=0.45)
        for bx_s in range(int(x + 8), int(x + w - 4), 14):
            c.rect("mid_architecture", bx_s + (int(ry) % 2) * 7, ry - 6.0, 1.0, 6.0, "#6E6460", a=0.35)
    # Graceful curved dark giwa clay-tile roof projecting cleanly into the twilight sky!
    c.path("mid_architecture", f"M{x - 14},{top_y + 22}Q{x + w * 0.5},{top_y - 14},{x + w + 14},{top_y + 22}Z", "#363842")
    for rr_y, rr_in in [(top_y + 6, 30), (top_y + 13, 12)]:
        c.rect("mid_architecture", x + rr_in, rr_y, w - rr_in * 2, 1.2, "#22242C", a=0.55)
    c.rect("mid_architecture", x + w * 0.5 - 26, top_y + 2.0, 52, 3.0, "#686A76")
    for ti in range(int((w + 20) // 9)):
        c.rect("mid_architecture", x - 9 + ti * 9, top_y + 19, 3.2, 3.8, "#585A66" if ti % 2 else "#22242C")
    # Wooden bracket band beneath eaves (gongpo)
    for bi in range(int((w - 8) // 12)):
        c.rect("mid_architecture", x + 6 + bi * 12, top_y + 22, 4.4, 3.4, "#2C7E74" if bi % 2 == 0 else "#B83B2E", a=0.82)
    # Warm glowing hanji paper lattice windows preserved cleanly on lit_night!
    for ci in range(2):
        wx = x + 16 + ci * (w - 32 - 48)
        wy = top_y + 34
        c.rect("mid_architecture", wx - 2, wy - 2, 52, 38, "#5E4432")
        c.rect("mid_architecture", wx, wy, 48, 34, "#2E221C")
        c.rect("lit_night", wx + 2, wy + 2, 44, 30, "#FFE09A", a=0.78)
        for mx in range(1, 4):
            c.rect("mid_architecture", wx + mx * 12, wy, 1.3, 34, "#4A3628")
            c.rect("lit_night", wx + mx * 12, wy, 1.3, 34, "#3E2E22", a=0.84)
        for my in (11, 22):
            c.rect("mid_architecture", wx, wy + my, 48, 1.3, "#4A3628")
            c.rect("lit_night", wx, wy + my, 48, 1.3, "#3E2E22", a=0.84)
    # Ground-floor wooden sliding entry door & small ceramic jangdokdae jar display
    dx_d = x + w * 0.5 - 16
    c.rect("mid_architecture", dx_d, gy - 42, 32, 24, "#4A3628")
    c.rect("lit_night", dx_d + 3, gy - 39, 11, 18, "#FFE098", a=0.68)
    c.rect("lit_night", dx_d + 18, gy - 39, 11, 18, "#FFE098", a=0.68)
    for jx_o, jh_o in [(14, 10), (26, 8), (36, 11)]:
        jx = x + (jx_o if is_left else w - jx_o - 8)
        c.ellipse("near_street", jx + 4, gy - jh_o * 0.5, 4.2, jh_o * 0.5, "#3E2C24")
        c.rect("near_street", jx + 1.5, gy - jh_o - 1.5, 5.0, 2.0, "#5C4236")
    # Signature Korean red-and-blue silk cheongsachorong lanterns with dark caps!
    for lx_c in (x + 28, x + w - 28):
        c.rect("mid_architecture", lx_c - 3.0, gy - 46, 6.0, 1.8, "#2A201E")
        c.ellipse("lit_night", lx_c, gy - 42, 4.2, 3.0, "#D84838" if is_left else "#2E5E96", a=0.92)
        c.ellipse("lit_night", lx_c, gy - 36.5, 4.2, 3.0, "#2E5E96" if is_left else "#D84838", a=0.92)
        c.rect("mid_architecture", lx_c - 3.0, gy - 34, 6.0, 1.6, "#2A201E")
        c.glow_halo(lx_c, gy - 39, 14, "#FFD89C", "#D85848", 0.28)
    # Small potted pine tree framing shop corner
    px_p = x + (w - 18 if is_left else 18)
    c.rect("near_street", px_p - 5.5, gy - 9, 11.0, 9.0, "#6A5E56")
    c.ellipse("near_street", px_p, gy - 16, 10, 6.2, "#345C42")
    c.ellipse("near_street", px_p - 2.5, gy - 21, 6.5, 4.2, "#467652")


def _draw_sky_and_jongno(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Crisp Korean royal-indigo-persimmon-gold twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A224E", "#F2A074", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#8A5E8A", "#FFE8C4", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF8E4", "#EC8E66", 0.36, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#FCE2CC", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E0D6EC", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#4A3E6C", "#B07894", "#FFE6CA", a=0.38, seed=19)
    c.cumulus_bank(728, 48, 166, 13, "#423664", "#A66E8A", "#FCE0C2", a=0.38, seed=63)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19902)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Dramatic organic granite peaks of MT. BUKHANSAN (Baegundae!) behind palace — zero sticker triangles!
    c.path("far_horizon", f"M0,{gy}L0,152Q110,118,220,136L318,90Q340,76,362,88L422,102L468,72Q490,56,512,72L558,96L610,82Q634,68,658,84L746,128Q850,112,960,148L960,{gy}Z", "#4D5670", a=0.94)
    # Sweeping natural sunlit-left granite ridge planes flowing organically down peak flanks
    c.path("far_horizon", f"M190,140L318,90Q340,76,348,84L336,158L190,164Z", "#78809A", a=0.42)
    c.path("far_horizon", f"M388,136L468,72Q490,56,496,68L484,162L388,164Z", "#828AA4", a=0.44)
    c.path("far_horizon", f"M552,138L610,82Q634,68,640,80L628,158L552,162Z", "#767E98", a=0.40)
    # Soft misty valley haze ribbon curling along Bukhansan base
    c.rect("far_horizon", 0, gy - 68, PLACE_VB_W, 24, grad=lin_grad(0, gy - 68, 0, gy - 44, "#928EA4", "#4D5670", 0.24, 0.0))
    # Lush pine-green wooded palace backdrop foothills with dappled highlights
    rng_f = random.Random(19905)
    for px_f in range(186, 778, 30):
        c.ellipse("far_horizon", px_f, gy - 26, 28, 18, "#2E4E42", a=1.0)
        for _ in range(16):
            c.ellipse("far_horizon", px_f + rng_f.uniform(-24, 24), gy - 27 + rng_f.uniform(-14, 9), rng_f.uniform(2.6, 5.2), rng_f.uniform(1.8, 3.6), "#4C7A5E" if rng_f.random() < 0.55 else "#223C32", a=1.0)

    # Grand Joseon Gwanghwamun Gate & flanking Haetae pedestals!
    _gwanghwamun_gate(c, 480, gy)
    # Flanking traditional-modern Jongno Hanok tea & ceramic shops
    _jongno_hanok_shop(c, 6, 178, 114, True)
    _jongno_hanok_shop(c, 776, 178, 114, False)
    # Traditional warm iron palace-square lanterns lining royal walk
    for lx_p in (244, 326, 634, 716):
        c.rect("near_street", lx_p - 1.8, gy - 42, 3.6, 42, "#383436")
        c.rect("near_street", lx_p - 5.5, gy - 43, 11.0, 2.2, "#383436")
        c.ellipse("lit_night", lx_p, gy - 36, 3.8, 4.8, "#FFF2BE", a=0.95)
        c.glow_halo(lx_p, gy - 36, 15, "#FFE296", "#E89234", 0.34)

    # Broad ceremonial Gwanghwamun granite-flagstone square!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B0A8A0", "#827A74"))
    c.rect("ground_surface", 390, gy, 180, 88, "#C8C0B8", a=0.45)
    row_ys = [gy, gy + 14, gy + 32, gy + 54, gy + 76, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 17 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#B8B0A8", "#A49C94", "#C2BAB2", "#989088", "#AEA69E"][hx % 5]
            c.poly("ground_surface", [(sx0 + 1.1, y0 + 1.0), (sx0 + step - 1.1, y0 + 1.0), (sx0 + step + 1.6, y1 - 1.0), (sx0 - 1.1, y1 - 1.0)], tone, a=0.80)
    rng = random.Random(199)
    for gi in range(860):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6EFE8" if gi % 2 else "#4C4440", a=0.28)
    for lx_p in (95, 244, 326, 480, 634, 716, 865):
        c.ellipse("ground_surface", lx_p, gy + 20, 48, 12, grad=rad_grad(lx_p, gy + 20, 48, "#FFD888", "#827A74", 0.24, 0.0))


def build_jongno() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "kr/seoul/jongno",
        "Jongno",
        "Gwanghwamun Gate · Bukhansan · Haetae · Cheongsachorong",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_jongno(c)
    return c.to_scene_dict()
