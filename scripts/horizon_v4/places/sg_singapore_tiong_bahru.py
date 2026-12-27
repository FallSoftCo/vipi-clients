"""#207 Singapore · Tiong Bahru — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Streamline Moderne Art Deco & Café Lane:
  - Soft equatorial twilight sky shifting indigo-violet -> rose-peach ->
    pale sunlit cream with cirrus, cumulus & Random(20702) stars
  - Unmistakable whitewashed 1930s SIT TIONG BAHRU Art Deco blocks:
      • Rounded Streamline Moderne curved balcony corners, horizontal speed
        fins & mint/terracotta awning eyebrow lips
      • Exposed spiral exterior stairwells, circular porthole windows &
        breeze-block ventilation screens
      • Ground-floor specialty bakery, vinyl bookstore & kopi café fronts
        with striped canvas awnings & glowing interior pendants
  - Lush tropical angsana & raintree framing, hanging traditional bamboo
    birdcage silhouette, retro green streetlamp, vintage bicycle & warm
    red-clay brick/terracotta sidewalk dusted with yellow petals
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_deco_block(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, accent_col: str, awning_col: str, is_left: bool
) -> None:
    gy = c.ground_y
    k = 0.5522847498
    rad = 22.0
    # Classic whitewashed curved-corner Streamline Moderne plaster facade (pure Beziers!)
    c.path(
        "mid_architecture",
        f"M{_r(x)},{_r(gy)}L{_r(x)},{_r(top_y + rad)}C{_r(x)},{_r(top_y + rad * (1 - k))},{_r(x + rad * (1 - k))},{_r(top_y)},{_r(x + rad)},{_r(top_y)}"
        f"L{_r(x + w - rad)},{_r(top_y)}C{_r(x + w - rad * (1 - k))},{_r(top_y)},{_r(x + w)},{_r(top_y + rad * (1 - k))},{_r(x + w)},{_r(top_y + rad)}L{_r(x + w)},{_r(gy)}Z",
        grad=lin_grad(x, top_y, x + w, gy, "#F7F3EA", "#D8D2C6"),
    )
    # Iconic horizontal Streamline Moderne wrap-around flat concrete eyebrow fins!
    for fy in (top_y + 20, top_y + 62, top_y + 104):
        if fy < gy - 42:
            c.rect("mid_architecture", x - 5, fy, w + 10, 4.2, "#EFEBE0")
            c.rect("mid_architecture", x - 4, fy + 4.2, w + 8, 2.2, "#9B968D", a=0.52)
            # Signature sage-teal or terracotta accent trim stripe!
            c.rect("mid_architecture", x - 3, fy + 0.8, w + 6, 1.8, accent_col, a=0.88)
    # Rooftop flat parapet coping & vintage curved stair bulkhead
    bx_s = x + (w - 48 if is_left else 14)
    c.rect("mid_architecture", bx_s, top_y - 16, 34, 16, "#EFEBE0")
    c.rect("mid_architecture", bx_s - 2, top_y - 18, 38, 3.2, accent_col)
    c.ellipse("mid_architecture", bx_s + 17, top_y - 9, 4.5, 4.5, "#282628")
    c.ellipse("lit_night", bx_s + 17, top_y - 9, 3.2, 3.2, "#FFE3A0", a=0.78)
    # Signature exposed circular porthole stairwell windows + breeze-block screen
    px_h = x + (w - 28 if is_left else 28)
    for py_h in (top_y + 42, top_y + 84):
        if py_h < gy - 54:
            c.ellipse("mid_architecture", px_h, py_h, 9.5, 9.5, accent_col, a=0.88)
            c.ellipse("mid_architecture", px_h, py_h, 7.2, 7.2, "#242224")
            c.ellipse("lit_night", px_h, py_h, 5.4, 5.4, "#FFE4A4", a=0.82)
            c.rect("mid_architecture", px_h - 0.7, py_h - 7, 1.4, 14, "#EFEBE0")
            c.rect("mid_architecture", px_h - 7, py_h - 0.7, 14, 1.4, "#EFEBE0")
    # Recessed rounded residential balcony windows & timber shutters
    for row_i, ry_w in enumerate((top_y + 30, top_y + 72)):
        if ry_w + 26 < gy - 48:
            for ci in range(3):
                wx = x + (16 if is_left else 58) + ci * 46
                if wx + 32 < x + w - (42 if is_left else 10):
                    c.rect("mid_architecture", wx, ry_w, 32, 22, "#252224")
                    c.rect("lit_night", wx + 2, ry_w + 2, 28, 18, "#FFE09A" if (ci + row_i) % 2 == 0 else "#FFE8C0", a=0.76)
                    # Decorative teal/terracotta louver shutter flanking right edge
                    c.rect("mid_architecture", wx + 32, ry_w, 6.5, 22, accent_col)
                    for lv in range(4):
                        c.rect("mid_architecture", wx + 33, ry_w + 3 + lv * 4.5, 4.5, 1.0, "#1E2224", a=0.42)
                    c.rect("mid_architecture", wx + 15.2, ry_w, 1.5, 22, "#EFEBE0")
                    c.rect("lit_night", wx + 15.2, ry_w, 1.5, 22, "#3E3834", a=0.80)
                    # Potted bougainvillea on Art Deco balcony ledge
                    c.rect("mid_architecture", wx + 4, ry_w + 20, 7.2, 4.0, "#B4563E")
                    c.ellipse("mid_architecture", wx + 7.6, ry_w + 18.8, 4.2, 2.4, "#326B46")
                    c.ellipse("mid_architecture", wx + 9.0, ry_w + 18.2, 1.8, 1.6, "#E25C8E")
    # Classic Tiong Bahru vertical painted breeze-block screen strip
    vx_b = x + (w - 46 if is_left else 12)
    for by_b in range(int(top_y + 28), int(gy - 52), 8):
        for bx_b in range(3):
            c.rect("mid_architecture", vx_b + bx_b * 6.0, by_b, 4.2, 4.8, "#5A5652", a=0.65)
    # Ground-floor hipster Tiong Bahru bakery / bookshop café frontage
    c.rect("mid_architecture", x + 12, gy - 44, w - 24, 44, "#231F20")
    c.rect("lit_night", x + 16, gy - 40, w - 32, 36, "#F8CA7A", a=0.68)
    for pi_l in (x + w * 0.22, x + w * 0.40, x + w * 0.60, x + w * 0.78):
        c.rect("lit_night", pi_l - 0.5, gy - 40, 1.0, 9.0, "#3E302C", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 30.2, 2.6, 2.2, "#FFF6D2", a=0.92)
    # Interior warm pastry/bookshop counter & colorful book-spine shelf silhouettes
    c.rect("lit_night", x + 20, gy - 16, w - 40, 12, "#6E4832", a=0.58)
    for bi_i in range(9):
        bx_i = x + 26 + bi_i * ((w - 58) / 8.0)
        c.rect("lit_night", bx_i, gy - 23.5, 5.4, 7.5, "#C85A48" if bi_i % 3 == 0 else ("#2E7872" if bi_i % 3 == 1 else "#E2A842"), a=0.66)
    c.rect("mid_architecture", x + 8, gy - 38.5, w - 16, 3.0, "#241816", a=0.30)
    c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 8.0, 7, awning_col, "#FAF5EA", "#231C1A")
    for mi in (x + w * 0.36, x + w * 0.66):
        c.rect("mid_architecture", mi - 1.2, gy - 40, 2.4, 36, "#3C302E")
        c.rect("lit_night", mi - 1.2, gy - 40, 2.4, 36, "#302624", a=0.84)
    # Charming subtle exterior AC louver units tucked beside upper fins
    for ay_u in (top_y + 28, top_y + 70):
        ax_u = x + (w - 64 if is_left else 48)
        c.rect("mid_architecture", ax_u, ay_u, 15, 9, "#C8C3BA")
        for ly_a in range(3):
            c.rect("mid_architecture", ax_u + 2, ay_u + 1.8 + ly_a * 2.4, 7.0, 1.0, "#6E6A64")
        c.ellipse("mid_architecture", ax_u + 11.8, ay_u + 4.5, 2.4, 2.4, "#5A5652")
    # Hanging bakery blade plaque + sidewalk A-frame chalkboard & potted monstera
    bsx_t = x + (w - 4 if is_left else -10)
    c.rect("mid_architecture", bsx_t, top_y + 44, 14, 24, "#2A2424")
    c.rect("mid_architecture", bsx_t + 2, top_y + 46, 10, 20, "#F5E9CE")
    c.ellipse("mid_architecture", bsx_t + 7, top_y + 56, 3.0, 3.0, accent_col)
    c.rect("lit_night", bsx_t + 2, top_y + 46, 10, 20, "#FFE8B4", a=0.84)
    c.ellipse("lit_night", bsx_t + 7, top_y + 56, 3.0, 3.0, accent_col, a=0.90)
    ex_f = x + (64 if is_left else w - 72)
    c.poly("near_street", [(ex_f - 5, gy), (ex_f, gy - 13), (ex_f + 5, gy)], "#2E2B2A")
    c.rect("near_street", ex_f - 3.6, gy - 10.5, 7.2, 6.2, "#38443C")
    c.rect("near_street", ex_f - 2.4, gy - 9.0, 4.8, 0.9, "#F6EEDB", a=0.82)
    px_f = x + (10 if is_left else w - 12)
    c.rect("near_street", px_f - 4.6, gy - 8.2, 9.2, 8.2, "#B45638")
    c.ellipse("near_street", px_f, gy - 12.6, 7.0, 4.8, "#326A40")
    c.ellipse("near_street", px_f + 1.8, gy - 14.0, 3.4, 2.2, "#549254", a=0.84)
    # Charming hanging traditional bamboo songbird cage on veranda corner!
    cx_bc = x + (w - 18 if is_left else 18)
    c.rect("near_street", cx_bc - 0.5, gy - 68, 1.0, 12.0, "#3A2C22")
    c.ellipse("near_street", cx_bc, gy - 52, 6.2, 7.6, "#C99E58")
    c.ellipse("near_street", cx_bc, gy - 52, 4.6, 6.0, "#3A2C22", a=0.38)
    for br_i in (-2.5, 0.0, 2.5):
        c.rect("near_street", cx_bc + br_i - 0.4, gy - 58, 0.8, 12, "#8E6430")
    # Cozy outdoor café wooden bench & chalkboard easel
    bx = x + (22 if is_left else w - 52)
    c.rect("near_street", bx, gy - 11, 30, 2.4, "#8E6440")
    c.rect("near_street", bx + 3, gy - 8.6, 2.0, 8.6, "#322A28")
    c.rect("near_street", bx + 25, gy - 8.6, 2.0, 8.6, "#322A28")
    # Parked vintage commuter bicycle
    cbx = x + (w - 56 if is_left else 46)
    for woff in (-6.5, 6.5):
        c.ellipse("near_street", cbx + woff, gy - 5.2, 5.2, 5.2, "#2A2426")
        c.ellipse("near_street", cbx + woff, gy - 5.2, 3.8, 3.8, "#9E948A", a=0.72)
    c.poly("near_street", [(cbx - 6.5, gy - 5.2), (cbx - 1.5, gy - 10.5), (cbx + 4.5, gy - 10.5), (cbx - 1.0, gy - 5.2)], accent_col)


def _draw_angsana_tree(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    c.path("near_street", f"M{x - 4.0},{gy}Q{x + lean * 0.4 - 2.0},{gy - h * 0.54},{tx - 1.6},{ty + 8}L{tx + 1.6},{ty + 8}Q{x + lean * 0.4 + 2.0},{gy - h * 0.54},{x + 4.0},{gy}Z", "#524136")
    c.path("near_street", f"M{tx},{ty + 20}Q{tx - 14},{ty + 8},{tx - 24},{ty + 2}L{tx - 22},{ty - 1}Q{tx - 12},{ty + 5},{tx},{ty + 16}Z", "#524136")
    c.path("near_street", f"M{tx},{ty + 18}Q{tx + 14},{ty + 6},{tx + 24},{ty - 1}L{tx + 26},{ty + 2}Q{tx + 16},{ty + 8},{tx},{ty + 22}Z", "#524136")
    cols = ["#265A3D", "#35734A", "#4C8E59", "#69AD6C"]
    for ox, oy, rx, ry, col in [(-20, 2, 16, 8.2, cols[0]), (20, 2, 16, 8.2, cols[1]), (-5, -13, 20, 9.4, cols[2]), (9, -5, 17, 8.5, cols[1]), (0, -21, 14, 7.6, cols[3])]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng = random.Random(seed)
    for _ in range(44):
        c.ellipse("near_street", tx + rng.uniform(-32, 32), ty + rng.uniform(-28, 10), rng.uniform(1.9, 3.2), rng.uniform(1.2, 2.0), cols[3] if rng.random() < 0.55 else cols[1], a=0.86)
    # Tiny golden angsana blossoms sprinkling the canopy
    for _ in range(14):
        c.ellipse("near_street", tx + rng.uniform(-26, 26), ty + rng.uniform(-24, 8), 1.6, 1.5, "#F6C844", a=0.90)


def _draw_sky_and_tiong_bahru(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm nostalgic pastel-lavender -> apricot Tiong Bahru dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#222E60", "#F3AA88", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 154, grad=lin_grad(0, 44, 0, 198, "#8E6F9A", "#FFE8C8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 152, 152, grad=rad_grad(480, 118, 152, "#FFF8E4", "#EC8F76", 0.36, 0.0))
    c.cirrus_streak(188, 22, 208, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(766, 20, 196, 2.8, "#E2DCEB", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#463F70", "#B47A96", "#FFE8C8", a=0.36, seed=207)
    c.cumulus_bank(746, 46, 156, 12, "#40386A", "#AC7490", "#FADDC4", a=0.36, seed=71)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(20702)
    for i in range(60):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Central distant iconic Tiong Bahru Market terracotta-tiled roofline & HDB hint!
    c.rect("far_horizon", 316, gy - 78, 328, 78, "#E4DDD0", a=0.92)
    c.poly("far_horizon", [(308, gy - 76), (344, gy - 98), (616, gy - 98), (652, gy - 76)], "#A8523C")
    for rt_x in range(324, 636, 14):
        c.rect("far_horizon", rt_x, gy - 94, 1.3, 16, "#6B3022", a=0.38)
    c.rect("far_horizon", 316, gy - 76, 328, 6, "#2E7872", a=0.88)
    # Horizontal roof louver ribbon & upper ventilation transom blocks across Tiong Bahru Market
    for mx_v in range(328, 632, 12):
        c.rect("far_horizon", mx_v, gy - 66, 7.2, 8.0, "#5E726C", a=0.65)
    # Market ground archways glowing softly w/ striped hawker stall valance banners
    for ai_m in range(7):
        ax_m = 344 + ai_m * 44
        c.rect("far_horizon", ax_m - 12, gy - 42, 24, 42, "#2B2624")
        c.rect("lit_night", ax_m - 10, gy - 39, 20, 36, "#FFCA74", a=0.66)
        c.rect("far_horizon", ax_m - 13, gy - 45, 26, 4.2, "#C84E3B" if ai_m % 2 == 0 else "#2E7872")
        c.rect("far_horizon", ax_m - 10, gy - 34, 20, 1.4, "#F5E8CE", a=0.65)
    # Iconic hanging Tiong Bahru Market painted clock tower gable w/ crisp dark bronze bezel!
    c.rect("far_horizon", 454, gy - 118, 52, 24, "#EFEBE0")
    c.rect("far_horizon", 451, gy - 121, 58, 4.0, "#2E7872")
    c.rect("far_horizon", 460, gy - 98, 40, 3.2, "#A8523C")
    c.ellipse("far_horizon", 480, gy - 106, 9.2, 9.2, "#2A3E3C")
    c.ellipse("far_horizon", 480, gy - 106, 7.4, 7.4, "#FAF4E6")
    c.ellipse("lit_night", 480, gy - 106, 6.8, 6.8, "#FFF4CE", a=0.90)
    for tk in range(12):
        ang = tk * (math.pi / 6.0)
        c.ellipse("far_horizon", 480 + math.cos(ang) * 5.6, gy - 106 + math.sin(ang) * 5.6, 0.75, 0.75, "#2C2626")
    c.rect("far_horizon", 479.3, gy - 111.5, 1.4, 5.8, "#2C2626")
    c.rect("far_horizon", 479.3, gy - 106.5, 4.8, 1.3, "#2C2626")
    c.rect("lit_night", 479.3, gy - 111.5, 1.4, 5.8, "#2C2626", a=0.94)
    c.rect("lit_night", 479.3, gy - 106.5, 4.8, 1.3, "#2C2626", a=0.94)

    # Flanking curved Streamline Moderne whitewashed Art Deco blocks!
    _draw_deco_block(c, 8, 256, 74, "#2F7A74", "#C84E3B", True)
    _draw_deco_block(c, 696, 256, 74, "#CC5B44", "#2B6E5B", False)

    # Lush flowering yellow-blossom angsana trees & vintage park lamps
    _draw_angsana_tree(c, 294, gy, 88, 12, 20711)
    _draw_angsana_tree(c, 666, gy, 90, -12, 20712)
    # Sidewalk café marble tables & tiny espresso cups facing Tiong Bahru Market
    for tx_k in (398, 480, 562):
        c.rect("near_street", tx_k - 10, gy - 12.2, 20, 2.2, "#F6F1E6")
        c.rect("near_street", tx_k - 1.2, gy - 10.0, 2.4, 10.0, "#382C26")
        c.rect("near_street", tx_k - 5.2, gy - 1.8, 10.4, 1.8, "#382C26")
        c.rect("near_street", tx_k - 2.6, gy - 14.5, 4.0, 2.3, "#F8F4EC")
        c.rect("near_street", tx_k - 3.4, gy - 12.6, 5.6, 0.7, "#2E7872")
        for st_o in (-13, 13):
            c.rect("near_street", tx_k + st_o - 3.6, gy - 8.0, 7.2, 1.8, "#8E5E3B")
            c.rect("near_street", tx_k + st_o - 2.4, gy - 6.4, 1.4, 6.4, "#5C3C24")
            c.rect("near_street", tx_k + st_o + 1.0, gy - 6.4, 1.4, 6.4, "#5C3C24")
    # Classic round Singapore green heritage lamps flanking market lane
    for lx_p in (368, 434, 526, 592):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#22463A")
        c.rect("near_street", lx_p - 1.5, gy - 42, 3.0, 38, "#2A5446")
        c.ellipse("lit_night", lx_p, gy - 44, 4.0, 4.0, "#FFF5C8", a=0.95)
        c.glow_halo(lx_p, gy - 44, 15, "#FFE69C", "#E89834", 0.32)

    # Warm terracotta-brick edged Tiong Bahru sidewalk & neighborhood road
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#A69688", "#74685E"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 8.5, "#A85642", a=0.88)
    for bx_t in range(0, int(PLACE_VB_W), 16):
        c.rect("ground_surface", bx_t, gy, 1.2, 8.5, "#602E22", a=0.45)
    for ry in (gy + 24, gy + 44, gy + 66):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#4A423D", a=0.36)
    for sx_t in range(0, int(PLACE_VB_W), 72):
        c.rect("ground_surface", sx_t, gy + 8.5, 1.0, 79.5, "#4A423D", a=0.22)
    rng = random.Random(207)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 10, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6E8D8" if gi % 2 else "#38302C", a=0.24)
    # Fallen golden angsana petals beside left/right trees
    for _ in range(44):
        px_f = rng.uniform(220, 360) if rng.random() < 0.5 else rng.uniform(600, 740)
        c.ellipse("ground_surface", px_f, rng.uniform(gy + 9, gy + 52), 2.0, 1.2, "#F6C844", a=0.82)
    for lx_p in (136, 368, 434, 526, 592, 824):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE096", "#74685E", 0.24, 0.0))


def build_tiong_bahru() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "sg/singapore/tiong_bahru",
        "Tiong Bahru",
        "Art Deco Blocks · Portholes · Market Clock · Angsana",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_tiong_bahru(c)
    return c.to_scene_dict()
