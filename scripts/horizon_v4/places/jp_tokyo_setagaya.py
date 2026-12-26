"""#187 Japan · Tokyo · Setagaya — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Setagaya Streetcar, Level Crossing & Quiet Lane (shard-04):
  - Warm golden-apricot-lavender residential Tokyo sunset sky, overhead catenary
    power lines, soaring crows/sparrows, cumulus clouds & crescent moon
  - Signature Setagaya neighborhood icon: Pastel emerald-and-cream TŌKYŪ SETAGAYA
    LINE two-car streetcar gliding past a striped yellow-and-black railway level
    crossing (fumikiri) with glowing red twin warning lights!
  - Cozy Japanese suburban architecture: Sloped blue/terracotta kawara-tiled
    two-story family homes, recessed balconies, hanging laundry/wind-chimes,
    low concrete-block walls (hei) lined with potted hydrangeas & ferns,
    glowing red street vending machine & classic asphalt lane w/ white curb edge!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _setagaya_house(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, wall_a: str, wall_b: str, roof_a: str, roof_b: str, with_vending: bool
) -> None:
    gy = c.ground_y
    # Classic cozy Tokyo suburban stucco-and-timber two-story home!
    c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, wall_a, wall_b))
    # Subtle horizontal clapboard / stucco expansion bands
    for sy_s in range(int(top_y + 30), int(gy - 30), 12):
        c.rect("mid_architecture", x + 2, sy_s, w - 4, 1.0, "#D8CEBC" if with_vending else "#CFC4B4", a=0.45)
    # Overhanging sloped kawara clay-tile gabled/hip roof with full scalloped tile courses
    c.poly("mid_architecture", [(x - 10, top_y + 22), (x + 14, top_y - 12), (x + w - 14, top_y - 12), (x + w + 10, top_y + 22)], grad=lin_grad(x, top_y - 12, x, top_y + 22, roof_a, roof_b))
    for r_idx, rr_y in enumerate((top_y - 6, top_y + 1, top_y + 8, top_y + 15)):
        inset = max(0, 11 - r_idx * 4.0)
        c.rect("mid_architecture", x + inset, rr_y, w - inset * 2, 1.2, "#1E2634" if with_vending else "#462018", a=0.42)
        for tc in range(int((w - inset * 2) // 10)):
            c.rect("mid_architecture", x + inset + tc * 10 + (r_idx % 2) * 4, rr_y - 4.0, 1.2, 5.2, "#242C3A" if with_vending else "#4E241C", a=0.32)
    for ti in range(int((w + 16) // 8)):
        c.rect("mid_architecture", x - 5 + ti * 8, top_y + 19, 3.0, 3.8, "#4E5668" if ti % 2 else "#2A303E")
    c.rect("mid_architecture", x + 12, top_y - 14, w - 24, 3.2, "#7E8494")
    c.rect("mid_architecture", x + 14, top_y - 16, w - 28, 2.0, "#A0A6B4")
    # Small roof ridge end-caps (onigawara tiles) & copper rain gutter + downspout
    c.rect("mid_architecture", x + 10, top_y - 17, 4.5, 5.0, "#464C5C")
    c.rect("mid_architecture", x + w - 14.5, top_y - 17, 4.5, 5.0, "#464C5C")
    c.rect("mid_architecture", x + w - 20, top_y + 22, 2.4, gy - top_y - 50, "#46424A")
    # Upper-floor sliding balcony glass doors, amado shutter boxes & steel railing
    c.rect("mid_architecture", x + 10, top_y + 30, 8.0, 28, "#6E665C")
    c.rect("mid_architecture", x + 18, top_y + 30, w - 58, 28, "#2A2C34")
    c.rect("lit_night", x + 21, top_y + 32, w - 64, 24, "#FFD880", a=0.78)
    c.rect("mid_architecture", x + 18 + (w - 58) * 0.5 - 1.0, top_y + 30, 2.0, 28, "#5A5A62")
    c.rect("lit_night", x + 18 + (w - 58) * 0.5 - 1.0, top_y + 30, 2.0, 28, "#484850", a=0.84)
    c.rect("mid_architecture", x + 12, top_y + 49, w - 46, 2.2, "#464C58")
    for bi in range(int((w - 46) // 9)):
        c.rect("mid_architecture", x + 14 + bi * 9, top_y + 50, 1.4, 9.0, "#464C58")
    # Hanging laundry towel & delicate wind-chime accent on sunlit balcony
    c.rect("mid_architecture", x + 36, top_y + 38, 12, 11, "#F4F0E8", a=0.88)
    c.rect("mid_architecture", x + 52, top_y + 38, 10, 9.5, "#8BB6CE", a=0.88)
    # Small side bathroom/hallway frosted window with grid & tiny AC condenser box
    c.rect("mid_architecture", x + w - 32, top_y + 32, 18, 16, "#2A2C34")
    c.rect("lit_night", x + w - 30, top_y + 34, 14, 12, "#FFE6A8", a=0.72)
    c.rect("mid_architecture", x + w - 23.6, top_y + 32, 1.2, 16, "#4C4E56")
    c.rect("lit_night", x + w - 23.6, top_y + 32, 1.2, 16, "#42444C", a=0.80)
    c.rect("mid_architecture", x + w - 36, gy - 44, 15, 11, "#D8D4CC")
    c.ellipse("mid_architecture", x + w - 31, gy - 38.5, 3.6, 3.6, "#58565E")
    # Ground-floor warm genkan entry door & cedar eave (hisashi)
    c.rect("mid_architecture", x + 12, gy - 50, 44, 4.0, "#5E4638")
    c.rect("mid_architecture", x + 22, gy - 46, 24, 22, "#382C26")
    c.rect("lit_night", x + 26, gy - 43, 16, 14, "#FFD680", a=0.68)
    # Iconic low Japanese residential concrete-block garden wall (hei!) & courses
    wall_w = w - (26 if with_vending else 0)
    c.rect("mid_architecture", x, gy - 26, wall_w, 26, "#ABA59C")
    for r_h in (gy - 18, gy - 10):
        c.rect("mid_architecture", x + 2, r_h, wall_w - 4, 1.2, "#868078", a=0.62)
    for c_x in range(int(x + 14), int(x + wall_w - 4), 16):
        c.rect("mid_architecture", c_x, gy - 26, 1.2, 26, "#8A847C", a=0.45)
    c.rect("mid_architecture", x - 2, gy - 28, wall_w + 4, 3.0, "#C4BEB4")
    # Wooden sliding garden gate & classic tiny Japanese postbox
    c.rect("mid_architecture", x + 14, gy - 25, 22, 25, "#5A4436")
    for gs in range(4):
        c.rect("mid_architecture", x + 16 + gs * 5.0, gy - 24, 1.4, 24, "#3A2A20")
    c.rect("mid_architecture", x + 40, gy - 19, 7.0, 9.0, "#B8382C")
    # Lush dappled garden foliage peeking over wall + potted hydrangeas in ceramic bowls!
    rng_f = random.Random(int(x) * 31 + 17)
    for tx_g, ty_g, rx_g, ry_g, col_g in [
        (x + 74, gy - 32, 16, 11, "#2A5834"), (x + 114, gy - 30, 14, 9, "#346A40"),
        (x + 92, gy - 38, 13, 9.0, "#3E7A46"), (x + 132, gy - 34, 12, 8.0, "#30623A"),
    ]:
        c.ellipse("mid_architecture", tx_g, ty_g, rx_g, ry_g, col_g)
        for _ in range(10):
            c.ellipse("mid_architecture", tx_g + rng_f.uniform(-rx_g * 0.72, rx_g * 0.72), ty_g + rng_f.uniform(-ry_g * 0.72, ry_g * 0.55), rng_f.uniform(2.0, 3.6), rng_f.uniform(1.4, 2.4), "#5A9858" if rng_f.random() < 0.55 else "#22482A", a=0.82)
    # Charming tiny potted terracotta balcony herbs & hanging wind-chime
    for px_b in (x + 28, x + 98, x + 114):
        c.rect("mid_architecture", px_b, top_y + 44, 6.0, 5.0, "#A86644")
        c.ellipse("mid_architecture", px_b + 3.0, top_y + 42.5, 4.5, 2.8, "#4A8448")
    for hx_p, hcol in [(x + 56, "#6E8EC8"), (x + 86, "#C87CA4"), (x + 118, "#6E8EC8"), (x + 144, "#9E82CC")]:
        c.rect("near_street", hx_p - 6.0, gy - 8, 12.0, 8.0, "#A66A4A")
        c.ellipse("near_street", hx_p, gy - 11, 10.5, 5.8, "#2E603A")
        for ox_h, oy_h in [(-3.0, -3.5), (2.2, -3.0), (0.0, -5.2), (4.2, -1.2), (-4.0, -1.5)]:
            c.ellipse("near_street", hx_p + ox_h, gy - 10 + oy_h, 2.8, 2.5, hcol)
        c.ellipse("near_street", hx_p - 1.2, gy - 12.8, 1.3, 1.1, "#F4F2FA", a=0.72)
    if with_vending:
        vx = x + w - 22
        c.rect("mid_architecture", vx, gy - 35, 19, 35, "#D83E32")
        c.rect("lit_night", vx + 2, gy - 32, 15, 15, "#FFF4CE", a=0.92)
        c.glow_halo(vx + 9.5, gy - 24, 15, "#FFE69C", "#F0A842", 0.34)
        for cr_v in range(2):
            for ci_v in range(4):
                c.rect("mid_architecture", vx + 3.0 + ci_v * 3.4, gy - 30 + cr_v * 6.0, 2.4, 4.2, ["#2E86AB", "#48A860", "#F09C32", "#C84238"][(ci_v + cr_v) % 4])
        c.rect("mid_architecture", vx + 2.5, gy - 12, 14, 6.5, "#26242C")
    # Charming parked commuter mamachari bicycle leaning by right-side wall!
    else:
        bx_c = x + 64
        for wx_b in (bx_c - 10, bx_c + 10):
            c.ellipse("near_street", wx_b, gy - 6.8, 6.8, 6.8, "#24242A")
            c.ellipse("near_street", wx_b, gy - 6.8, 4.8, 4.8, "#ABA59C")
        c.poly("near_street", [(bx_c - 10, gy - 6.8), (bx_c - 2, gy - 16), (bx_c + 8, gy - 16), (bx_c + 10, gy - 6.8), (bx_c + 8, gy - 6.8), (bx_c + 6.5, gy - 14.5), (bx_c - 1, gy - 14.5), (bx_c - 8, gy - 6.8)], "#3A6E82")
        c.rect("near_street", bx_c - 11, gy - 21, 5.5, 4.5, "#6E523C")
        c.rect("near_street", bx_c + 6, gy - 21, 4.0, 1.8, "#2A2422")
    # Warm entrance porch lantern glowing over wall gate
    c.ellipse("lit_night", x + 18, gy - 41, 2.8, 3.2, "#FFF4C2", a=0.94)
    c.glow_halo(x + 18, gy - 41, 16, "#FFE290", "#E8862C", 0.34)


def _setagaya_streetcar(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    # Charming sunlit green-and-ivory Tokyu Setagaya Line streetcar crossing lane!
    c.rect("mid_landmark", x, gy - 44, 158, 34, "#FAF6EE")
    c.rect("mid_landmark", x, gy - 22, 158, 12, "#469474")
    c.rect("mid_landmark", x, gy - 40, 158, 3.0, "#469474")
    c.rect("mid_landmark", x, gy - 23.5, 158, 1.5, "#E2C258")
    c.rect("mid_landmark", x - 2, gy - 47, 162, 4.0, "#8E949E")
    # Roof AC cooling pods & twin vent domes
    for ac_x in (x + 22, x + 104):
        c.rect("mid_landmark", ac_x, gy - 52, 30, 5.2, "#C8CCD2")
        c.rect("mid_landmark", ac_x + 3, gy - 50.5, 24, 1.5, "#7C828C")
    # Pantograph diamond touching overhead catenary wire
    c.poly("mid_landmark", [(x + 70, gy - 47), (x + 78, gy - 61), (x + 86, gy - 47), (x + 84, gy - 47), (x + 78, gy - 59), (x + 72, gy - 47)], "#323640")
    c.rect("mid_landmark", x + 70, gy - 62, 16, 1.8, "#262A32")
    # Car center articulation seam
    c.rect("mid_landmark", x + 77.5, gy - 44, 3.0, 34, "#2A3038")
    # Recessed sliding passenger doors & warm illuminated windows
    for wi in range(6):
        wx = x + 9 + wi * 23.8
        is_door = wi in (1, 4)
        c.rect("mid_landmark", wx, gy - 35 if not is_door else gy - 36, 18 if not is_door else 17, 11.5 if not is_door else 25, "#283640" if not is_door else "#DCE2DC")
        if is_door:
            c.rect("mid_landmark", wx + 2.0, gy - 34, 5.8, 10.5, "#283640")
            c.rect("mid_landmark", wx + 9.2, gy - 34, 5.8, 10.5, "#283640")
            c.rect("lit_night", wx + 2.8, gy - 33, 4.2, 8.5, "#FFE6A2", a=0.86)
            c.rect("lit_night", wx + 10.0, gy - 33, 4.2, 8.5, "#FFE6A2", a=0.86)
        else:
            c.rect("lit_night", wx + 1.5, gy - 33.5, 15, 8.5, "#FFE6A2", a=0.88)
            c.rect("mid_landmark", wx + 8.6, gy - 35, 1.2, 11.5, "#4E5860")
    # Destination headsign glow & front/rear brass headlight lamps
    c.rect("mid_landmark", x + 3, gy - 43, 12, 3.2, "#1E242C")
    c.rect("lit_night", x + 4.5, gy - 42.2, 9, 1.6, "#FFE8A8", a=0.88)
    for hx_f, hcol_f in [(x + 4.0, "#FFF4C4"), (x + 154.0, "#FF6454")]:
        c.ellipse("lit_night", hx_f, gy - 16.5, 2.8, 2.8, hcol_f, a=0.95)
        c.glow_halo(hx_f, gy - 16.5, 16, hcol_f, "#F2A832" if hx_f < x + 80 else "#D8382C", 0.34)
    # Bogie skirts & steel flanged wheelsets
    for bg_x in (x + 18, x + 98):
        c.rect("mid_landmark", bg_x, gy - 10, 42, 4.2, "#323842")
    for wx_r in (x + 26, x + 52, x + 106, x + 132):
        c.ellipse("mid_landmark", wx_r, gy - 5.2, 5.2, 5.2, "#282C34")
        c.ellipse("mid_landmark", wx_r, gy - 5.2, 2.2, 2.2, "#6E7480")


def _fumikiri_crossing(c: PlaceSceneCanvas, x: float, gy: float, dir_b: int) -> None:
    # Classic Japanese striped yellow-and-black railroad crossing pole (fumikiri!)
    c.rect("near_street", x - 5.0, gy - 4, 10.0, 4.0, "#7C7872")
    for ri in range(10):
        c.rect("near_street", x - 2.2, gy - 56 + ri * 5.6, 4.4, 5.6, "#F2C22E" if ri % 2 == 0 else "#242228")
    # Iconic crossed yellow-black X sign at top
    c.poly("near_street", [(x - 9, gy - 64), (x - 6, gy - 67), (x + 9, gy - 52), (x + 6, gy - 49)], "#F2C22E")
    c.poly("near_street", [(x + 9, gy - 64), (x + 6, gy - 67), (x - 9, gy - 52), (x - 6, gy - 49)], "#F2C22E")
    # Acoustic bell speaker box & emergency red push-button control cabinet
    c.rect("near_street", x + dir_b * 4.5 - 3, gy - 47, 6.0, 6.0, "#464850")
    c.rect("near_street", x - dir_b * 6.5 - 3, gy - 20, 6.0, 12.0, "#D8382C")
    c.rect("lit_night", x - dir_b * 6.5 - 1.5, gy - 17, 3.0, 3.0, "#FFE296", a=0.88)
    # Twin glowing crimson warning lights!
    for dx_l in (-7.0, 7.0):
        c.ellipse("near_street", x + dx_l, gy - 36, 4.2, 4.2, "#2A2428")
        c.ellipse("lit_night", x + dx_l, gy - 36, 2.8, 2.8, "#FF5848", a=0.96)
        c.glow_halo(x + dx_l, gy - 36, 16, "#FF8A74", "#E2382C", 0.38)
    # Lowered striped barrier arm stretching gently across tracks
    c.rect("near_street", x + (2 if dir_b > 0 else -58), gy - 22, 56, 3.0, "#F2C22E")
    for bi in range(4):
        bx_s = x + (10 + bi * 12 if dir_b > 0 else -50 + bi * 12)
        c.rect("near_street", bx_s, gy - 22, 5.5, 3.0, "#242228")


def _draw_sky_and_setagaya(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm golden-apricot-lavender residential Tokyo sunset sky (Makoto Shinkai palette!)
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#223468", "#F6A678", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#AE6E8C", "#FFE8C4", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF8E2", "#F2946A", 0.38, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#FCE2CC", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E4C8DA", 0.26)
    c.cumulus_bank(260, 52, 166, 14, "#5D4A74", "#C68696", "#FFECD0", a=0.40, seed=19)
    c.cumulus_bank(712, 48, 170, 14, "#54426C", "#BC7E8E", "#FCE2C4", a=0.40, seed=67)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(18702)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Distant Tokyo residential rooflines & warm low apartment silhouettes behind tracks!
    c.path("far_horizon", "M0,224L0,162L140,154L240,166L380,158L580,160L740,152L960,160L960,224Z", "#5E5A6C", a=0.72)
    bldg_specs = [
        (216, 32, 56, "hip"), (250, 38, 48, "flat"), (292, 42, 42, "gable"), (340, 40, 54, "hip"),
        (386, 34, 44, "flat"), (546, 32, 46, "gable"), (582, 40, 50, "flat"), (626, 38, 56, "hip"),
        (670, 44, 44, "gable"), (718, 30, 58, "flat"),
    ]
    for tx_b, tw_b, th_b, rkind in bldg_specs:
        ty_b = gy - 6 - th_b
        c.rect("far_horizon", tx_b, ty_b, tw_b, th_b, "#6A6274", a=0.92)
        c.rect("far_horizon", tx_b, ty_b, tw_b * 0.28, th_b, "#82788A", a=0.45)
        if rkind == "hip":
            c.poly("far_horizon", [(tx_b - 3, ty_b + 1), (tx_b + 6, ty_b - 9), (tx_b + tw_b - 6, ty_b - 9), (tx_b + tw_b + 3, ty_b + 1)], "#484256")
        elif rkind == "gable":
            c.poly("far_horizon", [(tx_b - 3, ty_b + 1), (tx_b + tw_b * 0.5, ty_b - 12), (tx_b + tw_b + 3, ty_b + 1)], "#58444E")
        else:
            c.rect("far_horizon", tx_b - 2, ty_b - 3, tw_b + 4, 3.0, "#4E485A")
            c.rect("far_horizon", tx_b + tw_b * 0.5 - 5, ty_b - 10, 10, 7, "#5C5668")
        for wr_b in range(3):
            wy_b = gy - 18 - wr_b * 12
            if wy_b < ty_b + 6:
                break
            c.rect("far_horizon", tx_b + 3, wy_b + 6.0, tw_b - 6, 1.4, "#4C4656", a=0.65)
            for wc_b in range(2):
                wx_b = tx_b + 5.5 + wc_b * (tw_b - 18)
                c.rect("far_horizon", wx_b, wy_b, 7.5, 5.5, "#3E3848")
                if ((tx_b + wr_b * 7 + wc_b * 11) % 3) != 0:
                    c.rect("lit_night", wx_b + 0.8, wy_b + 0.8, 5.9, 4.0, "#FFD880", a=0.72)
    # Lush opaque garden tree crowns behind the Setagaya tracks (zero translucent overlaps)
    rng_t = random.Random(18705)
    for gx_t, gy_t, gr_t, gcol in [
        (332, gy - 26, 20, "#385A46"), (388, gy - 22, 16, "#466A4E"),
        (566, gy - 24, 18, "#385A46"), (636, gy - 22, 17, "#486C4E"),
    ]:
        c.ellipse("far_horizon", gx_t, gy_t, gr_t, gr_t * 0.72, gcol, a=1.0)
        for _ in range(12):
            c.ellipse("far_horizon", gx_t + rng_t.uniform(-gr_t * 0.7, gr_t * 0.7), gy_t + rng_t.uniform(-gr_t * 0.5, gr_t * 0.4), rng_t.uniform(2.5, 4.2), rng_t.uniform(1.8, 3.0), "#5A865C" if rng_t.random() < 0.5 else "#2C4836", a=1.0)

    # Signature overhead Tokyo concrete/wood denchu utility poles, transformers, pegs & sagging wires!
    for px_u in (224, 736):
        c.rect("mid_landmark", px_u - 2.6, 56, 5.2, gy - 56, "#4A4448")
        c.rect("mid_landmark", px_u - 18, 72, 36, 2.8, "#3B363A")
        c.rect("mid_landmark", px_u - 13, 86, 26, 2.4, "#3B363A")
        # Climbing step bolts up the pole
        for bi_p in range(10):
            s_dir = -1 if bi_p % 2 == 0 else 1
            c.rect("mid_landmark", px_u + s_dir * 2.5 - (3.0 if s_dir < 0 else 0.0), 104 + bi_p * 12, 3.2, 1.4, "#68646C")
        # Cylindrical utility transformer drum, warning band & ceramic pin insulators
        c.rect("mid_landmark", px_u + (6 if px_u < 480 else -14), 94, 8.0, 13.0, "#5C6066")
        c.rect("mid_landmark", px_u - 2.8, gy - 42, 5.6, 12.0, "#F2C22E", a=0.72)
        for ix_u in (-14, -6, 6, 14):
            c.rect("mid_landmark", px_u + ix_u - 1.0, 68.5, 2.0, 4.0, "#D8DFE6")
        # Diagonal brace struts beneath cross-arm
        c.poly("mid_landmark", [(px_u - 11, 74), (px_u - 9, 74), (px_u - 1.5, 83), (px_u - 3.5, 83)], "#3B363A")
        c.poly("mid_landmark", [(px_u + 11, 74), (px_u + 9, 74), (px_u + 3.5, 83), (px_u + 1.5, 83)], "#3B363A")
        # Street-corner warm pole lamp mounted on each utility pole!
        l_dir = 1 if px_u < 480 else -1
        c.rect("mid_landmark", px_u + (0 if l_dir > 0 else -14), 124, 14, 2.2, "#464850")
        c.ellipse("lit_night", px_u + l_dir * 12, 126.5, 3.2, 2.0, "#FFF6CE", a=0.92)
        c.glow_halo(px_u + l_dir * 12, 127, 14, "#FFE69C", "#E89834", 0.30)
    # Iconic orange circular convex Japanese traffic corner mirror (kabu mira!) on left pole
    c.rect("mid_landmark", 226, 148, 8, 2.2, "#464850")
    c.ellipse("mid_landmark", 236, 149, 6.2, 6.2, "#E86C2A")
    c.ellipse("mid_landmark", 236, 149, 4.8, 4.8, "#B8D0DC")
    c.ellipse("mid_landmark", 234.5, 147.2, 1.8, 1.2, "#F6FAFC", a=0.80)
    for wy_u in (73, 87, 172):
        c.path("mid_landmark", f"M-10,{wy_u}Q224,{wy_u + 14},480,{wy_u + 6}T970,{wy_u + 2}L970,{wy_u + 3.2}T480,{wy_u + 7.2}Q224,{wy_u + 15.2},-10,{wy_u + 1.2}Z", "#2E2A32", a=0.58)
    # Tiny silhouetted evening sparrows seated flush on the upper wire!
    # Left curve M(-10,73) Q(224,87) (480,79) -> at x=310..332, y≈82.6..82.0; right curve T(970,75) -> y≈76.4
    for bx_s, by_s in [(310, 82.2), (322, 81.8), (332, 81.5), (618, 75.5), (630, 75.3)]:
        c.ellipse("mid_landmark", bx_s, by_s, 2.8, 2.0, "#241E26")
        c.ellipse("mid_landmark", bx_s + 2.0, by_s - 1.2, 1.6, 1.5, "#241E26")
        c.poly("mid_landmark", [(bx_s - 2, by_s), (bx_s - 6, by_s + 2.2), (bx_s - 4, by_s + 0.5)], "#241E26")

    # Pastel emerald-and-cream Tōkyū Setagaya Line streetcar crossing lane!
    _setagaya_streetcar(c, 401, gy - 1)

    # Cozy flanking Setagaya suburban homes & garden walls!
    _setagaya_house(c, 8, 198, 118, "#F2E8D8", "#CFC2AE", "#44546E", "#283244", True)
    _setagaya_house(c, 754, 198, 118, "#EDE2D4", "#C8BAA8", "#8A4638", "#562822", False)

    # Striped yellow-and-black railway level crossing (fumikiri) gates!
    _fumikiri_crossing(c, 268, gy - 1, 1)
    _fumikiri_crossing(c, 692, gy - 1, -1)

    # Quiet residential Tokyo asphalt lane with wooden rail sleepers, side stripe & steel tram rails!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#7E7E88", "#54545E"))
    for s_x in range(8, 956, 22):
        c.rect("ground_surface", s_x, gy + 0.8, 12, 8.2, "#4A3C34", a=0.58)
    c.rect("ground_surface", 0, gy + 1.5, PLACE_VB_W, 1.8, "#2C2E36")
    c.rect("ground_surface", 0, gy + 7.2, PLACE_VB_W, 1.8, "#2C2E36")
    # Crisp white residential lane side-stripe & soft zebra crossing dashes
    c.rect("ground_surface", 0, gy + 22, PLACE_VB_W, 2.8, "#F4F2EC", a=0.78)
    for zi in range(7):
        c.rect("ground_surface", 386 + zi * 28, gy + 36, 18, 34, "#F2EFE8", a=0.45)
    # Fine weathered asphalt aggregate flecks & fallen petals along curb gutter
    rng = random.Random(187)
    for gi in range(800):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFEAEF" if gi % 2 else "#2E2E36", a=0.28)
    for _ in range(36):
        c.ellipse("ground_surface", rng.uniform(12, 948), rng.uniform(gy + 9, gy + 21), 2.0, 1.1, "#9E7854" if rng.random() < 0.6 else "#5C784C", a=0.62)
    for lx_p in (110, 268, 480, 692, 850):
        c.ellipse("ground_surface", lx_p, gy + 20, 48, 12, grad=rad_grad(lx_p, gy + 20, 48, "#FFD078", "#54545E", 0.24, 0.0))


def build_setagaya() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/setagaya",
        "Setagaya",
        "Setagaya Line Streetcar · Fumikiri Crossing · Quiet Lane",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_setagaya(c)
    return c.to_scene_dict()
