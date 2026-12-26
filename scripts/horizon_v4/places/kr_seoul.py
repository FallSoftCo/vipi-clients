"""#196 South Korea · Seoul — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Namsan Seoul Tower, Han River & Sungnyemun Dusk:
  - Luminous Korean twilight jade-rose-plum sky above layered blue Bukhansan &
    Namsan mountain silhouettes with Random(19602) starfield & crescent moon
  - Unmistakable iconic Seoul skyline landmarks:
      • Soaring slender white NAMSAN SEOUL TOWER rising atop wooded Namsan peak
        with glowing cyan-teal cylindrical observatory deck & spire beacon!
      • Sweeping tapered glass LOTTE WORLD TOWER needle rising gently on east
        horizon beside Banpo-style softly glowing river bridge
      • Traditional Joseon-era SUNGNYEMUN (Namdaemun) arched stone gate with
        dancheong-striped teal/vermilion upturned giwa clay-tile roof!
  - Foreground storytelling:
      • Calm reflecting HAN RIVER glistening beneath low steel railings
      • Flanking golden autumn Korean GINKGO trees & modern-traditional café
        pavilion corner storefronts + granite riverside boardwalk!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _namsan_tower(c: PlaceSceneCanvas, cx: float, top_y: float) -> None:
    # Lush wooded Namsan peak rising cleanly behind city skyline (separate from Sungnyemun!)
    c.path("far_horizon", f"M{cx - 118},{c.ground_y - 36}Q{cx - 56},{top_y + 58},{cx},{top_y + 48}Q{cx + 56},{top_y + 58},{cx + 118},{c.ground_y - 36}Z", "#2E4A4C", a=1.0)
    rng_n = random.Random(19609)
    for _ in range(42):
        nx = cx + rng_n.uniform(-76, 76)
        ny = top_y + 56 + ((nx - cx) ** 2) * 0.009 + rng_n.uniform(0, 32)
        if ny < c.ground_y - 42:
            c.ellipse("far_horizon", nx, ny, rng_n.uniform(4.5, 8.5), rng_n.uniform(2.8, 5.0), "#3E625C" if rng_n.random() < 0.55 else "#243C3E", a=1.0)
    # Slender ivory Namsan Seoul Tower shaft & observation drum
    c.rect("mid_landmark", cx - 3.6, top_y - 8, 7.2, 60, "#EAE8EE")
    c.rect("mid_landmark", cx - 14, top_y - 22, 28, 16, "#F4F2F6")
    c.rect("mid_landmark", cx - 12, top_y - 17, 24, 6.0, "#243448")
    c.rect("lit_night", cx - 11, top_y - 16, 22, 4.0, "#7CF0FA", a=0.92)
    c.glow_halo(cx, top_y - 14, 26, "#88F6FF", "#28B0C8", 0.34)
    # Upper glass turret & tall slender spire mast
    c.rect("mid_landmark", cx - 6.0, top_y - 30, 12.0, 9.0, "#E0DEE6")
    c.rect("mid_landmark", cx - 1.4, top_y - 58, 2.8, 30, "#F2F0F6")
    c.ellipse("lit_night", cx, top_y - 59, 2.2, 2.2, "#FF6E58", a=0.95)
    c.glow_halo(cx, top_y - 59, 14, "#FF9A80", "#E84838", 0.32)
    # Cable-car station silhouette tucked on Namsan slope
    c.rect("far_horizon", cx - 42, top_y + 52, 18, 10, "#525866")
    c.rect("lit_night", cx - 39, top_y + 55, 12, 4.0, "#FFE298", a=0.72)


def _sungnyemun_gate(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    # Wide Joseon granite fortress base with ashlar block courses (hongyemun arch)
    c.rect("mid_landmark", cx - 64, gy - 34, 128, 34, grad=lin_grad(cx - 64, gy - 34, cx + 64, gy, "#B4ACA8", "#847C7A"))
    for ry in (gy - 26, gy - 18, gy - 10):
        c.rect("mid_landmark", cx - 62, ry, 124, 1.2, "#5E5856", a=0.48)
        for bx in range(int(cx - 56), int(cx + 58), 16):
            c.rect("mid_landmark", bx + (int(ry) % 2) * 8, ry - 8.0, 1.2, 8.0, "#5E5856", a=0.38)
    # Central arched granite portal glowing gently amber
    c.path("mid_landmark", f"M{cx - 14},{gy}L{cx - 14},{gy - 14}Q{cx},{gy - 26},{cx + 14},{gy - 14}L{cx + 14},{gy}Z", "#261E1E")
    c.path("lit_night", f"M{cx - 11},{gy}L{cx - 11},{gy - 13}Q{cx},{gy - 22},{cx + 11},{gy - 13}L{cx + 11},{gy}Z", "#FFD888", a=0.58)
    # Lower timber pavilion with iconic Korean dancheong teal & vermilion eaves!
    c.rect("mid_landmark", cx - 48, gy - 50, 96, 16, "#B63A2E")
    c.rect("mid_landmark", cx - 48, gy - 50, 96, 4.0, "#2C7E74")
    for px in range(int(cx - 44), int(cx + 46), 14):
        c.rect("mid_landmark", px, gy - 50, 3.2, 16, "#7A221C")
    for bi in range(13):
        c.rect("mid_landmark", cx - 50 + bi * 8.2, gy - 54, 4.0, 4.0, "#E4B858" if bi % 2 == 0 else "#2C7E74")
    c.path("mid_landmark", f"M{cx - 68},{gy - 48}Q{cx - 32},{gy - 60},{cx - 24},{gy - 66}L{cx + 24},{gy - 66}Q{cx + 32},{gy - 60},{cx + 68},{gy - 48}Z", "#383A44")
    # Upper pavilion tier & sweeping curved giwa clay-tile roof silhouetted crisply against sky!
    c.rect("mid_landmark", cx - 34, gy - 72, 68, 12, "#B63A2E")
    c.rect("mid_landmark", cx - 34, gy - 72, 68, 3.6, "#2C7E74")
    for ui in range(7):
        c.rect("mid_landmark", cx - 30 + ui * 9.6, gy - 69, 3.0, 6.0, "#2A1816")
    c.path("mid_landmark", f"M{cx - 52},{gy - 68}Q{cx - 24},{gy - 82},{cx},{gy - 90}Q{cx + 24},{gy - 82},{cx + 52},{gy - 68}Z", "#32343E")
    c.rect("mid_landmark", cx - 20, gy - 88, 40, 2.8, "#6E707A")
    # Traditional Korean wooden roof ridge finials (chimi)
    c.rect("mid_landmark", cx - 22, gy - 90, 4.2, 4.8, "#C8A458")
    c.rect("mid_landmark", cx + 17.8, gy - 90, 4.2, 4.8, "#C8A458")


def _korean_ginkgo(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float) -> None:
    tx, ty = x + lean, gy - h
    c.rect("near_street", x - 11, gy - 3, 22, 3.5, "#5C5862")
    c.path("near_street", f"M{x - 3.6},{gy}Q{x + lean * 0.4 - 1.8},{gy - h * 0.55},{tx - 1.5},{ty + 8}L{tx + 1.5},{ty + 8}Q{x + lean * 0.4 + 1.8},{gy - h * 0.55},{x + 3.6},{gy}Z", "#4D423A")
    for ox, oy, rx, ry, col in [
        (-18, 2, 16, 8.5, "#C89428"), (18, 2, 16, 8.0, "#B88424"),
        (-4, -12, 20, 9.5, "#E4B83A"), (8, -4, 16, 8.5, "#D8AA32"), (0, -22, 14, 7.8, "#F2CA4E"),
    ]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng_g = random.Random(int(x) * 29 + 17)
    for _ in range(52):
        c.ellipse("near_street", tx + rng_g.uniform(-34, 34), ty + rng_g.uniform(-28, 12), rng_g.uniform(1.8, 3.2), rng_g.uniform(1.1, 2.0), "#F6D86A" if rng_g.random() < 0.6 else "#C89020", a=0.88)


def _seoul_cafe_block(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#DCD6CE", "#B0A8A0") if is_left else lin_grad(x, top_y, x, gy, "#465268", "#2B3446"))
    # Brick-and-steel horizontal relief lines
    for ry in range(int(top_y + 12), int(gy - 46), 11):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.9, "#9C948C" if is_left else "#364054", a=0.40)
    c.rect("mid_architecture", x - 2, top_y - 4, w + 4, 4.5, "#6E6A72" if is_left else "#242A3A")
    # Rooftop railing & vertical glowing Korean café blade sign
    c.rect("mid_architecture", x + 6, top_y - 9, w - 12, 1.4, "#8E888C" if is_left else "#5A667C")
    for rx in range(int(x + 8), int(x + w - 6), 14):
        c.rect("mid_architecture", rx, top_y - 9, 1.2, 5.0, "#8E888C" if is_left else "#5A667C")
    sbx = x + (w - 4 if is_left else -10)
    c.rect("mid_architecture", sbx, top_y + 16, 14, 42, "#2A242E")
    c.rect("mid_architecture", sbx + 2, top_y + 18, 10, 38, "#FFE29C" if is_left else "#88E6F2")
    c.rect("lit_night", sbx + 2, top_y + 18, 10, 38, "#FFE29C" if is_left else "#88E6F2", a=0.88)
    for gi in range(3):
        c.rect("mid_architecture", sbx + 4.0, top_y + 24 + gi * 10, 6.0, 4.5, "#284E54" if is_left else "#9E362C", a=0.78)
        c.rect("lit_night", sbx + 4.0, top_y + 24 + gi * 10, 6.0, 4.5, "#284E54" if is_left else "#9E362C", a=0.86)
    # Upper modern Korean café windows with mullions preserved on lit_night
    for fl in range(2):
        for ci in range(3):
            wx = x + 16 + ci * ((w - 32 - 28) / 2.0)
            wy = top_y + 14 + fl * 24
            c.rect("mid_architecture", wx, wy, 28, 17, "#24222E")
            if (fl + ci + int(x)) % 3 != 0:
                c.rect("lit_night", wx + 2, wy + 2, 24, 13, "#FFE29C" if is_left else "#C4E4F8", a=0.74)
            c.rect("mid_architecture", wx + 13.3, wy, 1.4, 17, "#4A4652")
            c.rect("lit_night", wx + 13.3, wy, 1.4, 17, "#3E3A46", a=0.82)
    # Ground-floor warm Seoul specialty coffee / bakery window
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#242026")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#F8C87A" if is_left else "#CBE6F8", a=0.64)
    c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 8.0, 6, "#2C6C6E" if is_left else "#C84E3E", "#FAF6EE", "#241E24")
    for mi in (x + w * 0.35, x + w * 0.65):
        c.rect("mid_architecture", mi - 1.2, gy - 40, 2.4, 36, "#3C343A")
        c.rect("lit_night", mi - 1.2, gy - 40, 2.4, 36, "#30282E", a=0.84)
    for pi in range(3):
        px_i = x + 36 + pi * ((w - 72) / 2.0)
        c.ellipse("lit_night", px_i, gy - 30, 3.0, 2.2, "#FFF6CE", a=0.92)


def _draw_sky_and_seoul(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wy = gy - 36.0
    # Luminous Korean jade-rose-plum dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A244C", "#F2A280", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#7E6490", "#FFE8C8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF8E4", "#EC8E6E", 0.34, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8DEC8", 0.26)
    c.cirrus_streak(760, 22, 190, 3.0, "#DCE0F0", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#4A426E", "#AC7A94", "#FCE6CC", a=0.38, seed=21)
    c.cumulus_bank(728, 48, 166, 13, "#423A66", "#A2708A", "#F8DEC4", a=0.38, seed=77)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19602)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Distant blue Bukhansan ridges & tapered Lotte World Tower on eastern horizon!
    c.path("far_horizon", f"M0,{wy}Q160,124,340,142T680,128T960,148L960,{wy}Z", "#4A526E", a=0.80)
    # Tapered sleek glass needle of Lotte World Tower (Jamsil)
    c.poly("far_horizon", [(680, wy), (692, 46), (696, 46), (708, wy)], "#6E7E9C", a=0.90)
    c.poly("far_horizon", [(692, 46), (693.5, 46), (693.5, wy), (682, wy)], "#8EA0BE", a=0.55)
    c.ellipse("lit_night", 694, 44, 1.8, 1.8, "#FF7862", a=0.92)
    # Soft central Seoul high-rise towers with parapets, beacons & mullions
    for tx_t, tw_t, th_t in [(210, 32, 86), (248, 28, 114), (282, 34, 76), (594, 30, 92), (630, 34, 108), (714, 30, 82)]:
        c.rect("mid_landmark", tx_t, wy - th_t, tw_t, th_t, "#3C445E", a=0.94)
        c.rect("mid_landmark", tx_t, wy - th_t, tw_t * 0.30, th_t, "#5C6886", a=0.45)
        c.rect("mid_landmark", tx_t + 2, wy - 4 - th_t, tw_t - 4, 4.0, "#2C3248")
        if th_t >= 100:
            c.rect("mid_landmark", tx_t + tw_t * 0.5 - 0.8, wy - 14 - th_t, 1.6, 10, "#8A96B2")
            c.ellipse("lit_night", tx_t + tw_t * 0.5, wy - 15 - th_t, 1.4, 1.4, "#FF6E58", a=0.90)
        for wr in range(2, int(th_t // 10)):
            c.rect("mid_landmark", tx_t + 2, wy - 2 - wr * 9.5, tw_t - 4, 1.0, "#2C3248", a=0.40)
            for wc in range(3):
                if ((tx_t + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", tx_t + 3.5 + wc * ((tw_t - 7) / 3.0), wy - wr * 9.5, (tw_t - 12) / 3.0, 2.2, "#FFD880" if (wr + wc) % 2 else "#B4EAFA", a=0.62)

    # Wooded Namsan Peak & glowing N Seoul Tower shifted cleanly left of Sungnyemun!
    _namsan_tower(c, 358, 76)
    # Subtle Banpo-style distant Han River bridge with glowing fountain deck!
    c.rect("mid_water", 174, wy - 2, 612, 4.2, "#464C5E")
    for bp in range(214, 760, 72):
        c.rect("mid_water", bp, wy + 2, 6.0, 14, "#3A3E4E")
    for bi in range(18):
        bx_f = 194 + bi * 32
        c.ellipse("lit_night", bx_f, wy + 1.5, 2.2, 1.1, ["#7CF0FA", "#FFE29C", "#FF9CB8"][bi % 3], a=0.62)
    # Calm shimmering Han River band reflecting Lotte, Namsan & city gold
    c.rect("mid_water", 170, wy + 2, 620, 34, grad=lin_grad(0, wy + 2, 0, gy, "#46647C", "#2C4256"))
    rng_w = random.Random(19605)
    for _ in range(72):
        c.rect("mid_water", rng_w.uniform(180, 770), rng_w.uniform(wy + 4, gy - 3), rng_w.uniform(14, 42), 1.4, "#F8DEC8", a=0.22)
    for rx_r, col_r in [(358, "#7CF0FA"), (694, "#FFE2A2"), (512, "#FFD488")]:
        c.ellipse("mid_water", rx_r, wy + 18, 36, 10, grad=rad_grad(rx_r, wy + 18, 36, col_r, "#2C4256", 0.28, 0.0))
    # Subtle steel riverside guardrail along Hangang promenade
    c.rect("near_street", 174, gy - 12, 612, 1.8, "#D4D2DC")
    c.rect("near_street", 174, gy - 6.0, 612, 1.4, "#B8B6C0")
    for px_r in range(180, 786, 26):
        c.rect("near_street", px_r, gy - 13, 2.0, 13, "#9C9AA6")

    # Iconic Joseon-era Sungnyemun arched gate cleanly separated right of Namsan!
    _sungnyemun_gate(c, 512, gy)
    # Flanking modern-traditional Seoul café corner blocks
    _seoul_cafe_block(c, 6, 178, 114, True)
    _seoul_cafe_block(c, 776, 178, 114, False)
    # Golden autumn Korean ginkgo trees framing Hangang vista!
    _korean_ginkgo(c, 224, gy - 1, 106, 10)
    _korean_ginkgo(c, 736, gy - 1, 108, -10)
    # Modern sleek Seoul riverwalk streetlamps
    for lx_p in (312, 392, 568, 648):
        c.rect("near_street", lx_p - 1.6, gy - 44, 3.2, 44, "#343A46")
        c.rect("near_street", lx_p - 6.8, gy - 45.5, 13.6, 2.2, "#343A46")
        c.ellipse("lit_night", lx_p, gy - 43, 3.8, 2.2, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 43, 15, "#FFE69C", "#E89834", 0.34)

    # Crisp granite Han River promenade scattered with golden ginkgo leaves!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E989C", "#6E6A70"))
    for ry in (gy + 16, gy + 36, gy + 58, gy + 78):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#4C4850", a=0.45)
    for ci in range(13):
        cx_g = 40 + ci * 76
        c.poly("ground_surface", [(cx_g, gy), (cx_g + 1.4, gy), (cx_g + (cx_g - 480) * 0.14 + 1.4, 320), (cx_g + (cx_g - 480) * 0.14, 320)], "#4C4850", a=0.38)
    rng = random.Random(196)
    for gi in range(860):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F2ECEF" if gi % 2 else "#38343E", a=0.28)
    for _ in range(52):
        lx_l = rng.uniform(170, 320) if rng.random() < 0.5 else rng.uniform(640, 790)
        c.ellipse("ground_surface", lx_l, rng.uniform(gy + 3, gy + 44), 2.3, 1.3, "#EAB83C", a=0.80)
    for lx_p in (95, 312, 392, 480, 568, 648, 865):
        c.ellipse("ground_surface", lx_p, gy + 20, 48, 12, grad=rad_grad(lx_p, gy + 20, 48, "#FFD888", "#6E6A70", 0.24, 0.0))


def build_seoul() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "kr/seoul",
        "Seoul",
        "Namsan Tower · Sungnyemun · Han River · Lotte Tower",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_seoul(c)
    return c.to_scene_dict()
