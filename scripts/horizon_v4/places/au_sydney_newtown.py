"""#217 Australia · Sydney · Newtown — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x King Street Terraces, Mural & Cinema Marquee:
  - Warm inner-west Sydney twilight sky w/ crescent moon, cirrus, cumulus &
    Random(21702) starfield
  - Iconic bohemian KING STREET streetscape:
      • Four colorful Victorian heritage terrace facades (ochre, dusty teal,
        plum-rose & terracotta brick) crowned with sculpted parapet urns &
        ornate black wrought-iron lacework balconies
      • Central historic indie CINEMA / THEATRE glowing marquee awning
        lined with warm chase bulbs & poster vitrines
      • Vibrant geometric botanical/rainbow Newtown gable street mural
        painted cleanly on flanking brick wall (pure lineless shapes!)
      • Ground-floor indie vinyl record shop, used bookstore & Thai-vegan
        café fronts with parked commuter bicycles, chalkboards & festoons
  - Weathered bluestone & brick-edged King Street promenade dotted with
    jacaranda petals and glowing amber streetlamp pools
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_newtown_terrace(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, wt: str, wb: str, aw: str, has_mural: bool
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wt, wb))
    # Subtle heritage stucco / brick relief courses
    for ry in range(int(top_y + 10), int(gy - 46), 8):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.85, "#423430", a=0.22)
    # Ornate stepped Victorian parapet pediment & rooftop urn finials
    cx = x + w * 0.5
    c.rect("mid_architecture", x - 2, top_y - 4.0, w + 4, 5.0, "#EFE6D8")
    c.path("mid_architecture", f"M{cx - 28},{top_y - 3}Q{cx},{top_y - 20},{cx + 28},{top_y - 3}Z", "#EFE6D8")
    c.ellipse("mid_architecture", cx, top_y - 9.0, 4.0, 4.0, aw)
    for fx_u in (x + 8, x + w - 8):
        c.ellipse("mid_architecture", fx_u, top_y - 8.5, 3.2, 4.2, "#EFE6D8")
    # Upper paired Victorian sash windows
    for wi in range(2):
        wx = x + 22 + wi * (w - 44 - 30)
        wy = top_y + 18
        c.rect("mid_architecture", wx - 2.5, wy - 2.5, 35, 31, "#EFE6D8")
        c.rect("mid_architecture", wx, wy, 30, 26, "#242022")
        c.rect("lit_night", wx + 2, wy + 2, 26, 22, "#FFE29E" if (wi + int(x)) % 2 == 0 else "#FFD380", a=0.78)
        c.rect("mid_architecture", wx, wy + 12.4, 30, 1.3, "#EFE6D8")
        c.rect("lit_night", wx, wy + 12.4, 30, 1.3, "#3A3430", a=0.80)
        c.rect("mid_architecture", wx + 14.3, wy, 1.4, 26, "#EFE6D8")
        c.rect("lit_night", wx + 14.3, wy, 1.4, 26, "#3A3430", a=0.80)
    # Iconic black wrought-iron lacework veranda balcony!
    by = top_y + 52
    c.rect("mid_architecture", x - 2, by, w + 4, 2.4, "#232024")
    c.rect("mid_architecture", x - 2, by + 13, w + 4, 2.2, "#232024")
    for rx in range(int(x + 4), int(x + w - 2), 9):
        c.rect("mid_architecture", rx, by, 1.2, 13.5, "#232024")
        c.ellipse("mid_architecture", rx + 4.0, by + 6.5, 2.2, 2.2, "#232024", a=0.72)
    # Vibrant geometric botanical Newtown street mural accent strip on outer terrace!
    if has_mural:
        mx_m = x + 12
        for mi, mcol in enumerate(["#E86A54", "#F2C448", "#3CA69A", "#7C64C4", "#EA7CA8"]):
            c.rect("mid_architecture", mx_m + mi * 7.2, by + 17, 7.2, 24, mcol, a=0.82)
        c.ellipse("mid_architecture", mx_m + 18, by + 29, 8.5, 8.5, "#FAF5E8", a=0.88)
        c.ellipse("mid_architecture", mx_m + 18, by + 29, 4.4, 4.4, "#2E7872", a=0.90)
    # Ground-floor indie vinyl / bookshop / café front w/ interior shelves & hanging pendants
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#221C1E")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#F8CA7A", a=0.68)
    for pi_l in (x + w * 0.30, x + w * 0.50, x + w * 0.70):
        c.rect("lit_night", pi_l - 0.5, gy - 40, 1.0, 9.0, "#3E302C", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 30, 2.6, 2.2, "#FFF6D4", a=0.92)
    c.rect("lit_night", x + 18, gy - 16, w - 36, 12, "#6E4832", a=0.56)
    for bi_v in range(7):
        vx_b = x + 22 + bi_v * ((w - 48) / 6.0)
        c.rect("lit_night", vx_b, gy - 23, 5.2, 7.0, "#E86A54" if bi_v % 3 == 0 else ("#3CA69A" if bi_v % 3 == 1 else "#F2C448"), a=0.65)
    c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 8.0, 6, aw, "#FAF5EC", "#231C1A")
    # Cute indie café chalkboard A-frame easel & potted fern
    ex_n = x + 26
    c.poly("near_street", [(ex_n - 4.5, gy), (ex_n, gy - 12), (ex_n + 4.5, gy)], "#2E2B2A")
    c.rect("near_street", ex_n - 3.2, gy - 9.8, 6.4, 5.6, "#38443C")
    c.rect("near_street", ex_n - 2.0, gy - 8.4, 4.0, 0.9, "#F6EEDB", a=0.80)


def _draw_cinema_marquee(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    cx = x + w * 0.5
    c.rect("mid_landmark", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#8A464C", "#542B32"))
    # Art Deco golden speed lines & stepped parapet crown
    c.rect("mid_landmark", x + 18, top_y - 16, w - 36, 16, "#9E5258")
    c.rect("mid_landmark", x + 46, top_y - 28, w - 92, 12, "#B46268")
    c.rect("mid_landmark", x + 14, top_y - 18, w - 28, 3.2, "#F2C45A")
    for sy_d in (top_y + 56, top_y + 62, top_y + 68):
        c.rect("mid_landmark", x + 16, sy_d, w - 32, 1.6, "#E2B252", a=0.65)
    # Crisp movie-title letter strokes glowing inside cinema marquee
    for mi_t, mw_t in [(cx - 72, 22), (cx - 42, 34), (cx, 28), (cx + 38, 36)]:
        c.rect("mid_landmark", mi_t, gy - 54.5, mw_t, 2.4, "#2A1E24", a=0.72)
        c.rect("lit_night", mi_t, gy - 54.5, mw_t, 2.4, "#4A2A24", a=0.58)
    # Classic glowing vertical neon cinema blade sign!
    c.rect("mid_landmark", cx - 10, top_y - 54, 20, 48, "#261E24")
    c.rect("mid_landmark", cx - 8, top_y - 52, 16, 44, "#D83C34")
    c.rect("lit_night", cx - 7, top_y - 50, 14, 40, "#FF6E58", a=0.92)
    for gi in range(4):
        c.rect("mid_landmark", cx - 4.5, top_y - 45 + gi * 9.0, 9.0, 3.0, "#FFF4CE")
        c.rect("lit_night", cx - 4.5, top_y - 45 + gi * 9.0, 9.0, 3.0, "#FFF6D8", a=0.95)
    # Recessed upper Art Deco cinema arched windows
    for wi in range(3):
        wx = x + 24 + wi * ((w - 48 - 28) / 2.0)
        c.rect("mid_landmark", wx, top_y + 16, 28, 32, "#241C20")
        c.rect("lit_night", wx + 2, top_y + 18, 24, 28, "#FFE29A", a=0.72)
        c.rect("mid_landmark", wx + 13.3, top_y + 16, 1.4, 32, "#EFE6D8")
    # Iconic glowing projecting MARQUEE canopy lined with chase bulbs!
    c.rect("mid_landmark", x - 6, gy - 62, w + 12, 18, "#2A1E24")
    c.rect("mid_landmark", x - 2, gy - 58, w + 4, 10, "#FAF2DC")
    c.rect("lit_night", x - 1, gy - 57, w + 2, 8.5, "#FFF4C6", a=0.92)
    for bi in range(13):
        bx_m = x + 4 + bi * ((w - 8) / 12.0)
        c.ellipse("lit_night", bx_m, gy - 60.5, 1.6, 1.6, "#FFE68A", a=0.95)
        c.ellipse("lit_night", bx_m, gy - 45.5, 1.6, 1.6, "#FFE68A", a=0.95)
    c.glow_halo(cx, gy - 54, 48, "#FFE298", "#E87042", 0.24)
    # Glowing foyer glass doors & twin poster vitrines
    c.rect("mid_landmark", cx - 34, gy - 44, 68, 44, "#241C1E")
    c.rect("lit_night", cx - 28, gy - 40, 56, 38, "#FFD880", a=0.74)
    for vx_p in (x + 22, x + w - 42):
        c.rect("mid_landmark", vx_p, gy - 36, 20, 26, "#2A1E24")
        c.rect("mid_landmark", vx_p + 2, gy - 34, 16, 22, "#3CA69A" if vx_p < cx else "#E86A54")
        c.rect("lit_night", vx_p + 2, gy - 34, 16, 22, "#7AE0D4" if vx_p < cx else "#FFA088", a=0.72)


def _draw_sky_and_newtown(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm inner-west Sydney twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1E2658", "#F2A080", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 154, grad=lin_grad(0, 44, 0, 198, "#886694", "#FFE6C6", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 156, 156, grad=rad_grad(480, 120, 156, "#FFF8E4", "#EC8A70", 0.36, 0.0))
    c.cirrus_streak(186, 22, 208, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E0D6F0", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#463E70", "#B47A96", "#FFE8C8", a=0.36, seed=217)
    c.cumulus_bank(748, 46, 156, 12, "#40386A", "#AC7490", "#FADDC4", a=0.36, seed=36)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21702)
    for i in range(60):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Continuous bohemian King Street Victorian heritage terrace row + central cinema marquee!
    _draw_newtown_terrace(c, 8, 180, 96, "#C98D5A", "#9E663A", "#2E7872", True)
    _draw_newtown_terrace(c, 188, 178, 88, "#5A8E8C", "#3B6A68", "#C84E3B", False)
    _draw_cinema_marquee(c, 366, 228, 76)
    _draw_newtown_terrace(c, 594, 178, 90, "#C47D88", "#945662", "#2B568A", False)
    _draw_newtown_terrace(c, 772, 180, 96, "#B66450", "#8A4638", "#3B7A58", True)

    # Parked commuter fixie bikes, chalkboards & vintage King Street streetlamps
    for cbx, bcol in [(148.0, "#2E8A94"), (326.0, "#EE7252"), (638.0, "#E8B63E"), (812.0, "#7C64C4")]:
        for woff in (-6.5, 6.5):
            c.ellipse("near_street", cbx + woff, gy - 5.2, 5.2, 5.2, "#2A2426")
            c.ellipse("near_street", cbx + woff, gy - 5.2, 3.8, 3.8, "#9E948A", a=0.72)
        c.poly("near_street", [(cbx - 6.5, gy - 5.2), (cbx - 1.5, gy - 10.5), (cbx + 4.5, gy - 10.5), (cbx - 1.0, gy - 5.2)], bcol)
    for lx_p in (188, 366, 594, 772):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#242428")
        c.rect("near_street", lx_p - 1.5, gy - 42, 3.0, 38, "#2C2E34")
        c.ellipse("lit_night", lx_p, gy - 44, 4.0, 4.0, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 44, 15, "#FFE69C", "#E89834", 0.32)

    # Bluestone & red-brick edged King Street sidewalk!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8E8A8E", "#625E66"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 7.5, "#A85844", a=0.88)
    for bx_n in range(0, int(PLACE_VB_W), 16):
        c.rect("ground_surface", bx_n, gy, 1.2, 7.5, "#5E2E22", a=0.45)
    for ry in (gy + 22, gy + 42, gy + 64):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#3E3A42", a=0.38)
    for sx_p in range(0, int(PLACE_VB_W), 62):
        c.rect("ground_surface", sx_p, gy + 7.5, 1.0, 80.5, "#3E3A42", a=0.25)
    rng = random.Random(217)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 9, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F4EEE8" if gi % 2 else "#2E2A32", a=0.24)
    for lx_p in (98, 276, 480, 684, 862):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE2A2", "#625E66", 0.24, 0.0))


def build_newtown() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "au/sydney/newtown",
        "Newtown",
        "King Street · Cinema Marquee · Lace Terraces · Murals",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_newtown(c)
    return c.to_scene_dict()
