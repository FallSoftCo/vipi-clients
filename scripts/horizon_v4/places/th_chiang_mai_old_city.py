"""#210 Thailand · Chiang Mai · Old City — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Tha Phae Gate, Fortress Moat & Lanna Wat:
  - Warm amber-plum Chiang Mai twilight sky w/ crescent moon, cirrus,
    drifting cumulus & Random(21002) starfield
  - Iconic centerpiece THA PHAE GATE:
      • Aged kiln-fired terracotta-brick crenelated fortress city wall with
        weathered mortar courses, notched battlements & moss tufts
      • Recessed shadowed teak-beam archway framing the glowing multi-tiered
        gilded Lanna Wat Phra Singh gable & tapering golden chedi spire
        rising majestically behind the gate!
  - Flanking traditional teak-and-brick Old City shophouses with hanging
    gold/crimson Yi Peng paper lanterns, striped awnings & brass gong urns
  - Calm lotus-strewn Old City fortress moat reflecting brick battlements,
    golden lights & parked blue-and-yellow Thai tuk-tuk beside warm brick
    promenade paved with marigold petals
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_tha_phae_gate(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    water_top = gy - 30
    wall_top = gy - 92
    # Iconic wide weathered terracotta-brick Tha Phae Gate fortress wall
    c.rect("mid_landmark", cx - 224, wall_top, 448, water_top - wall_top + 4, grad=lin_grad(cx - 224, wall_top, cx + 224, water_top, "#AC4D38", "#7D3124"))
    # Crisp weathered brick courses & subtle staggered mortar joints
    for ry in range(int(wall_top + 8), int(water_top + 2), 6):
        c.rect("mid_landmark", cx - 222, ry, 444, 0.8, "#521E16", a=0.32)
        off = 8 if (ry // 6) % 2 == 0 else 0
        for rx_b in range(int(cx - 216 + off), int(cx + 218), 22):
            c.rect("mid_landmark", rx_b, ry, 0.75, 5.6, "#521E16", a=0.22)
    # Notched crenelated battlements (merlons!) crowning entire fortress wall
    for mx_b in range(int(cx - 224), int(cx + 222), 26):
        c.rect("mid_landmark", mx_b, wall_top - 11, 18, 12, "#B8563E" if mx_b < cx else "#8E3828")
        c.rect("mid_landmark", mx_b - 1, wall_top - 12.5, 20, 2.5, "#CFA082", a=0.72)
    # Subtle soft moss & ancient fern tufts tucked along damp brick seams
    rng_m = random.Random(21077)
    for _ in range(28):
        c.ellipse("mid_landmark", rng_m.uniform(cx - 210, cx + 210), rng_m.uniform(wall_top + 4, water_top - 4), rng_m.uniform(4, 9), rng_m.uniform(1.8, 3.2), "#386B42", a=0.45)
    # Central projecting fortress gatehouse portal & dark teak doors
    c.rect("mid_landmark", cx - 54, wall_top - 6, 108, water_top - wall_top + 10, "#9E402D")
    c.rect("mid_landmark", cx - 34, gy - 72, 68, 44, "#241816")
    c.rect("lit_night", cx - 28, gy - 68, 56, 38, "#FFCE78", a=0.62)
    # Heavy open crimson-teak wooden gate leaves with brass studs
    for gx_l in (cx - 34, cx + 20):
        c.rect("mid_landmark", gx_l, gy - 72, 14, 44, "#5A2C1E")
        for sy_s in (gy - 62, gy - 50, gy - 38):
            c.ellipse("mid_landmark", gx_l + 7, sy_s, 1.4, 1.4, "#E2B246")
    # Small brick pedestrian causeway bridge crossing moat into Tha Phae Gate
    c.rect("mid_water", cx - 44, water_top - 2, 88, 32, "#8C7B6E")
    c.rect("mid_water", cx - 44, water_top - 2, 88, 4.5, "#AC9888")
    for br_x in (cx - 42, cx + 38):
        c.rect("near_street", br_x, water_top - 10, 4.5, 12, "#8C3828")
        c.ellipse("lit_night", br_x + 2.25, water_top - 12.5, 3.2, 3.6, "#FFF2B2", a=0.92)
    # Warm golden architectural uplighting bathing Tha Phae Gate brick walls at night!
    for ux_g in (cx - 160, cx - 90, cx + 90, cx + 160):
        c.ellipse("lit_night", ux_g, water_top - 10, 28, 22, grad=rad_grad(ux_g, water_top - 10, 28, "#FFCE74", "#7D3124", 0.34, 0.0))


def _draw_wat_behind_wall(c: PlaceSceneCanvas, cx: float, base_y: float) -> None:
    # Multi-tiered gilded Lanna Wat Phra Singh roof & slender golden chedi spire rising behind wall!
    for ti, (tw, ty, th) in enumerate([(134, base_y - 26, 26), (98, base_y - 46, 24)]):
        c.path(
            "far_horizon",
            f"M{cx - tw * 0.5},{ty + th}Q{cx - tw * 0.25},{ty + th * 0.52},{cx},{ty}Q{cx + tw * 0.25},{ty + th * 0.52},{cx + tw * 0.5},{ty + th}Z",
            grad=lin_grad(cx - tw * 0.5, ty, cx + tw * 0.5, ty + th, "#B8462E", "#6B2219"),
        )
        c.path(
            "far_horizon",
            f"M{cx - tw * 0.5 - 3},{ty + th - 2}Q{cx - tw * 0.24},{ty + th * 0.50},{cx},{ty - 3}Q{cx + tw * 0.24},{ty + th * 0.50},{cx + tw * 0.5 + 3},{ty + th - 2}L{cx + tw * 0.5},{ty + th + 2}Q{cx + tw * 0.24},{ty + th * 0.56},{cx},{ty + 2}Q{cx - tw * 0.24},{ty + th * 0.56},{cx - tw * 0.5},{ty + th + 2}Z",
            "#EEBA4A",
        )
    # Tapered golden bell-shaped chedi beside viharn gable
    gx_c = cx + 84
    c.rect("far_horizon", gx_c - 18, base_y - 12, 36, 12, "#C48C28")
    c.path("far_horizon", f"M{gx_c - 14},{base_y - 12}C{gx_c - 11},{base_y - 30},{gx_c - 5},{base_y - 42},{gx_c - 3.5},{base_y - 54}L{gx_c + 3.5},{base_y - 54}C{gx_c + 5},{base_y - 42},{gx_c + 11},{base_y - 30},{gx_c + 14},{base_y - 12}Z", "#F6CF62")
    c.rect("far_horizon", gx_c - 1.1, base_y - 68, 2.2, 16, "#FCE28A")
    c.glow_halo(gx_c, base_y - 36, 34, "#FFE694", "#D87E24", 0.26)
    # Glowing Yi Peng festival lanterns suspended on timber bracket pegs below battlements!
    for lx_s in (cx - 190, cx - 130, cx + 130, cx + 190):
        c.rect("mid_landmark", lx_s - 0.8, base_y - 2, 1.6, 10.0, "#3E261C")
        c.ellipse("mid_landmark", lx_s, base_y + 12, 4.4, 5.2, "#E89834")
        c.rect("mid_landmark", lx_s - 2.6, base_y + 6.8, 5.2, 1.6, "#6B3820")
        c.ellipse("lit_night", lx_s, base_y + 12, 3.8, 4.6, "#FFF2B6", a=0.94)
        c.glow_halo(lx_s, base_y + 12, 13, "#FFE088", "#E67B28", 0.30)


def _draw_old_city_shophouse(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y + 16, w, gy - top_y - 16, grad=lin_grad(x, top_y + 16, x, gy, "#E8D4B4" if is_left else "#D4C6B2", "#B8A082"))
    # Subtle lime-plaster reveals & timber veranda railing band
    for ry_w in range(int(top_y + 24), int(gy - 48), 9):
        c.rect("mid_architecture", x + 2, ry_w, w - 4, 0.85, "#8E7A64", a=0.22)
    c.rect("mid_architecture", x - 2, top_y + 64, w + 4, 4.0, "#6E4A32")
    # Pitched clay-tile Thai roof + decorative teak bargeboard trim
    c.poly("mid_architecture", [(x - 10, top_y + 20), (x + 14, top_y - 2), (x + w - 14, top_y - 2), (x + w + 10, top_y + 20)], "#7E3224")
    for rt_i in range(4):
        ty_r = top_y + 2 + rt_i * 4.5
        c.rect("mid_architecture", x + 12 - rt_i * 5, ty_r, w - 24 + rt_i * 10, 1.0, "#421812", a=0.40)
    for sx_e in range(int(x - 8), int(x + w + 9), 9):
        c.ellipse("mid_architecture", sx_e, top_y + 20, 3.4, 1.8, "#5C2218")
    # Upper teak louvered windows w/ shutters & marigold sill boxes
    for ci in range(3):
        wx = x + 14 + ci * ((w - 28 - 32) / 2.0)
        wy = top_y + 30
        c.rect("mid_architecture", wx - 5.5, wy, 5.5, 26, "#4A6E56" if is_left else "#7A382C")
        c.rect("mid_architecture", wx + 32, wy, 5.5, 26, "#4A6E56" if is_left else "#7A382C")
        c.rect("mid_architecture", wx, wy, 32, 26, "#281C18")
        c.rect("lit_night", wx + 2, wy + 2, 28, 22, "#FFE09A" if (ci + int(x)) % 2 == 0 else "#FFCD74", a=0.78)
        c.rect("mid_architecture", wx + 15.2, wy, 1.6, 26, "#4E3022")
        c.rect("lit_night", wx + 15.2, wy, 1.6, 26, "#3C241A", a=0.82)
        c.rect("mid_architecture", wx - 3, wy + 26, 38, 2.8, "#6E4A32")
        for mf in range(4):
            c.ellipse("mid_architecture", wx + 6 + mf * 6.5, wy + 25.0, 2.1, 1.7, "#F29C2E" if mf % 2 == 0 else "#3D7E4E")
    # Hanging painted wooden shop blade sign (crisp Day & Night!)
    bsx_o = x + (w - 4 if is_left else -11)
    c.rect("mid_architecture", bsx_o, top_y + 32, 15, 24, "#3A2218")
    c.rect("mid_architecture", bsx_o + 2, top_y + 34, 11, 20, "#F5E2BC")
    c.ellipse("mid_architecture", bsx_o + 7.5, top_y + 44, 3.2, 3.2, "#B8352B")
    c.rect("lit_night", bsx_o + 2, top_y + 34, 11, 20, "#FFE4A4", a=0.84)
    c.ellipse("lit_night", bsx_o + 7.5, top_y + 44, 3.2, 3.2, "#B8352B", a=0.90)
    # Ground-floor lantern & silk shopfront
    c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#241A18")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#F8C470", a=0.68)
    for pi_l in (x + w * 0.30, x + w * 0.50, x + w * 0.70):
        c.rect("lit_night", pi_l - 0.5, gy - 40, 1.0, 9.0, "#3E261E", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 30, 2.6, 2.2, "#FFF6D4", a=0.92)
    c.rect("mid_architecture", x + 8, gy - 38.5, w - 16, 3.0, "#241816", a=0.30)
    c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 8.0, 6, "#B63228" if is_left else "#D4882A", "#F6E2A2", "#241816")
    # Cluster of hanging glowing paper lanterns + low teak bench & terracotta urn
    for lx_l in (x + 28, x + w - 28):
        c.ellipse("mid_architecture", lx_l, gy - 26, 4.4, 5.4, "#E25236")
        c.ellipse("lit_night", lx_l, gy - 26, 3.8, 4.6, "#FFF2B2", a=0.92)
        c.glow_halo(lx_l, gy - 26, 12, "#FFE088", "#E67B28", 0.30)
    ux_o = x + (14 if is_left else w - 16)
    c.rect("near_street", ux_o - 5.0, gy - 8.5, 10.0, 8.5, "#B05238")
    c.ellipse("near_street", ux_o, gy - 12.2, 7.0, 4.6, "#2F6C42")
    for mf in (-2.6, 0.2, 2.8):
        c.ellipse("near_street", ux_o + mf, gy - 13.8, 2.0, 1.8, "#F29C2E")
    bx_o = x + (w - 46 if is_left else 16)
    c.rect("near_street", bx_o, gy - 11, 28, 2.4, "#8E6440")
    c.rect("near_street", bx_o + 3, gy - 8.6, 2.0, 8.6, "#322A28")
    c.rect("near_street", bx_o + 23, gy - 8.6, 2.0, 8.6, "#322A28")


def _draw_tuk_tuk(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    # Iconic cobalt-blue & marigold-gold Thai TUK-TUK auto-rickshaw!
    c.ellipse("near_street", cx, gy - 0.5, 24, 2.8, "#1E1918", a=0.45)
    c.rect("near_street", cx - 18, gy - 26, 34, 3.4, "#1C4F8A")
    c.rect("near_street", cx - 16, gy - 23, 2.0, 14, "#C8CFD6")
    c.rect("near_street", cx + 12, gy - 23, 2.0, 14, "#C8CFD6")
    c.poly("near_street", [(cx - 18, gy - 12), (cx + 12, gy - 12), (cx + 18, gy - 18), (cx + 22, gy - 10), (cx + 20, gy - 5), (cx - 18, gy - 5)], "#235CA0")
    c.rect("near_street", cx - 16, gy - 10, 26, 2.0, "#F2BA34")
    c.ellipse("lit_night", cx + 21.5, gy - 11.5, 2.2, 2.2, "#FFF6CE", a=0.95)
    c.glow_halo(cx + 21.5, gy - 11.5, 9, "#FFE6A0", "#F2A842", 0.36)
    for wx_t in (cx - 12, cx + 14):
        c.ellipse("near_street", wx_t, gy - 4.0, 4.4, 4.4, "#1E1C1E")
        c.ellipse("near_street", wx_t, gy - 4.0, 2.1, 2.1, "#CFD6DE")


def _draw_sky_and_old_city(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 30
    # Warm amber-plum Chiang Mai Old City twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#18214F", "#F2A072", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, water_top - 38, grad=lin_grad(0, 42, 0, water_top + 6, "#7A5286", "#FFE4BD", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 160, 160, grad=rad_grad(480, 118, 160, "#FFF6DC", "#E87E5E", 0.34, 0.0))
    c.cirrus_streak(186, 22, 208, 2.8, "#FCE2D0", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E0D6EE", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#42396A", "#AE7492", "#FFE4C4", a=0.36, seed=210)
    c.cumulus_bank(748, 46, 156, 12, "#3C3362", "#A46B8C", "#FADBC0", a=0.36, seed=85)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21002)
    for i in range(62):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Gilded Lanna Wat Phra Singh gable & golden chedi peeking behind Tha Phae Gate!
    _draw_wat_behind_wall(c, 480.0, gy - 92.0)

    # Shimmering Old City fortress moat studded w/ lotus pads!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 34, grad=lin_grad(0, water_top, 0, gy + 2, "#193F52", "#2C6B72"))
    rng_w = random.Random(21099)
    for _ in range(28):
        wx_g = rng_w.uniform(180, 780)
        wy_g = water_top + rng_w.uniform(3, 25)
        c.wave_glint("mid_water", wx_g, wy_g, rng_w.uniform(18, 44), 1.3, "#FFE6A8" if abs(wx_g - 480) < 120 else "#98D8D4", 0.36)
    for lx_l in (244, 286, 336, 384, 578, 624, 676, 722):
        ly_l = water_top + rng_w.uniform(10, 22)
        c.ellipse("mid_water", lx_l, ly_l, 8.2, 2.8, "#2A6B46")
        if int(lx_l) % 2 == 0:
            c.ellipse("mid_water", lx_l + 1.5, ly_l - 2.0, 3.2, 2.4, "#EA7AA4")

    # Centerpiece aged brick THA PHAE GATE fortress wall & causeway!
    _draw_tha_phae_gate(c, 480.0, gy)

    # Flanking warm plaster & teak Old City lantern shophouses!
    _draw_old_city_shophouse(c, 8, 186, 98, True)
    _draw_old_city_shophouse(c, 766, 186, 98, False)

    # Parked cobalt-and-gold Thai tuk-tuk beside Tha Phae Square promenade!
    _draw_tuk_tuk(c, 362.0, gy)

    # Warm standing Old City brass lanterns flanking moat edge
    for lx_p in (224, 304, 656, 736):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#3A261C")
        c.rect("near_street", lx_p - 1.5, gy - 36, 3.0, 32, "#4E3222")
        c.poly("near_street", [(lx_p - 6.0, gy - 38), (lx_p, gy - 44), (lx_p + 6.0, gy - 38)], "#C6902E")
        c.ellipse("lit_night", lx_p, gy - 35.5, 3.4, 3.6, "#FFF4BC", a=0.95)
        c.glow_halo(lx_p, gy - 35.5, 14, "#FFD876", "#E67B28", 0.32)

    # Warm Tha Phae Square red-brick & sandstone promenade!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#AA8E7A", "#7A6052"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 8.0, "#9E4634", a=0.92)
    for bx_s in range(0, int(PLACE_VB_W), 16):
        c.rect("ground_surface", bx_s, gy, 1.2, 8.0, "#5A241A", a=0.45)
    for ry in (gy + 22, gy + 40, gy + 60, gy + 78):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#4E362B", a=0.38)
    for r_i, (ry0, ry1) in enumerate([(gy + 8, gy + 22), (gy + 22, gy + 40), (gy + 40, gy + 60), (gy + 60, gy + 78), (gy + 78, gy + 88)]):
        off_s = (r_i % 2) * 28
        for sx_p in range(off_s, int(PLACE_VB_W), 56):
            c.rect("ground_surface", sx_p, ry0, 1.1, ry1 - ry0, "#4E362B", a=0.28)
    rng = random.Random(210)
    for gi in range(620):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 9, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6E8D8" if gi % 2 else "#3E2A20", a=0.24)
    for _ in range(52):
        c.ellipse("ground_surface", rng.uniform(28, 932), rng.uniform(gy + 6, gy + 54), 2.0, 1.2, "#F2B23E" if rng.random() < 0.65 else "#E26C48", a=0.80)
    for lx_p in (100, 224, 304, 480, 656, 736, 860):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFD880", "#7A6052", 0.24, 0.0))


def build_old_city() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "th/chiang_mai/old_city",
        "Old City",
        "Tha Phae Gate · Brick Moat · Lanna Wat · Tuk-Tuk",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_old_city(c)
    return c.to_scene_dict()
