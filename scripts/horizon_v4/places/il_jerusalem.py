"""#155 Jerusalem — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Old City, Dome of the Rock & Olive Groves (shard-04):
  - Luminous Jerusalem-gold & dusky rose-indigo twilight sky over Judean Hills,
    high cirrus wisps, crescent moon, soaring swifts & 38 twinkling stars
  - Hero landmark: Iconic golden-domed octagonal DOME OF THE ROCK crowned with
    burnished 24k gold dome & crescent finial over cobalt-and-turquoise Iznik
    tiled upper drum, cream Jerusalem-stone arcade & stepped Temple Mount terrace!
  - Surrounding honey-gold Old City stone walls with crenellated battlements,
    carved arched Damascus-style portals, weathered ashlar blocks & flanking
    Old City sandstone domes, church belltower & warm glowing arched alleys
  - Ancient gnarled silver-green olive trees, sentinel Mediterranean cypresses,
    terracotta amphorae, wrought-iron lantern sconces & worn Jerusalem stone cobbles
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _olive_tree(c: PlaceSceneCanvas, x: float, base_y: float, scale: float = 1.0) -> None:
    """Ancient gnarled silver-green olive tree flanking Mount of Olives vista."""
    c.path("near_street", f"M{x - 5 * scale},{base_y}Q{x - 7 * scale},{base_y - 14 * scale},{x - 2 * scale},{base_y - 28 * scale}L{x + 3 * scale},{base_y - 28 * scale}Q{x + 6 * scale},{base_y - 14 * scale},{x + 5 * scale},{base_y}Z", "#5E4B3A")
    c.path("near_street", f"M{x - 1 * scale},{base_y - 24 * scale}Q{x - 12 * scale},{base_y - 30 * scale},{x - 20 * scale},{base_y - 35 * scale}L{x - 18 * scale},{base_y - 38 * scale}Q{x - 10 * scale},{base_y - 33 * scale},{x + 1 * scale},{base_y - 27 * scale}Z", "#4E3D2E")
    c.path("near_street", f"M{x + 1 * scale},{base_y - 24 * scale}Q{x + 12 * scale},{base_y - 30 * scale},{x + 20 * scale},{base_y - 35 * scale}L{x + 18 * scale},{base_y - 38 * scale}Q{x + 10 * scale},{base_y - 33 * scale},{x - 1 * scale},{base_y - 27 * scale}Z", "#4E3D2E")
    for ox, oy, rx, ry, col in [
        (-16, -40, 14, 10, "#4B604C"), (15, -39, 13, 10, "#445A46"),
        (0, -48, 17, 12, "#627A62"), (-8, -46, 12, 9, "#7A9476"),
        (8, -45, 11, 8, "#8AA486"), (0, -37, 15, 8, "#3B4E3C"),
    ]:
        c.ellipse("near_street", x + ox * scale, base_y + oy * scale, rx * scale, ry * scale, col, a=0.92)


def _draw_sky_and_old_city(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E244C", "#F6A86C", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#BC6A68", "#FFE8B8", 0.0, 0.48))
    c.ellipse("sky_haze", 480, 126, 296, 116, grad=rad_grad(480, 126, 296, "#FFF8DC", "#E48652", 0.56, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE6C0", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6C0C8", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#6E4C72", "#D27E7A", "#FFE6AE", a=0.40, seed=67)
    c.cumulus_bank(678, 38, 166, 14, "#5E4266", "#C27070", "#FCDAA4", a=0.40, seed=85)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for bx_s, by_s, sc in [(378, 66, 1.0), (402, 58, 0.82), (562, 62, 0.90), (586, 72, 0.78)]:
        c.path("sky_haze", f"M{bx_s - 6 * sc},{by_s}Q{bx_s - 2 * sc},{by_s - 4 * sc},{bx_s},{by_s - 1 * sc}Q{bx_s + 2 * sc},{by_s - 4 * sc},{bx_s + 6 * sc},{by_s}Q{bx_s + 2 * sc},{by_s - 1.5 * sc},{bx_s},{by_s + 1 * sc}Q{bx_s - 2 * sc},{by_s - 1.5 * sc},{bx_s - 6 * sc},{by_s}Z", "#2E2634", a=0.68)
    for i in range(38):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Rolling sunlit Judean Hills / Mount of Olives horizon ridge + terraced stone village!
    c.path("far_horizon", "M0,188Q180,152,360,162Q580,148,780,164Q900,156,960,174L960,234L0,234Z", "#B89A7C", a=0.66)
    c.path("far_horizon", "M0,198Q240,172,480,180Q720,170,960,190L960,234L0,234Z", "#9E8264", a=0.68)
    for tx_o, tw_o, ty_o, col_o in [
        (170, 38, 152, "#D8C29E"), (210, 32, 146, "#CCAE86"), (248, 36, 154, "#E0CBA8"),
        (286, 30, 148, "#C4A67E"), (362, 34, 150, "#DEC6A2"),
        (566, 34, 152, "#D4B992"), (602, 38, 146, "#E2CFAF"), (644, 34, 154, "#CAAE84"),
        (722, 36, 148, "#DFC8A4"), (760, 38, 152, "#C8AB82"),
    ]:
        c.rect("far_horizon", tx_o, ty_o, tw_o, 36, col_o)
        c.rect("far_horizon", tx_o - 1, ty_o - 2.4, tw_o + 2, 2.8, "#F4EAD6", a=0.72)
        c.path("far_horizon", f"M{tx_o + 6},{ty_o}Q{tx_o + tw_o * 0.5},{ty_o - 11},{tx_o + tw_o - 6},{ty_o}Z", "#D2B892")
        for wx_t in (tx_o + 7, tx_o + tw_o - 13):
            c.rect("far_horizon", wx_t, ty_o + 7, 5.2, 7.6, "#3C322A", a=0.72)
            c.rect("lit_night", wx_t + 0.8, ty_o + 8, 3.6, 5.6, "#FFE29C", a=0.78)
    # Terraced olive-grove tree dots dotting the Judean hillside
    for hi in range(28):
        hx_d = 166 + ((hi * 47) % 624)
        hy_d = 160 + ((hi * 11) % 16)
        c.ellipse("far_horizon", hx_d, hy_d, 5.4, 3.6, "#5B7254" if hi % 2 else "#485E44", a=0.68)

    # Continuous honey-gold Old City Jerusalem stone rampart wall grounding the plateau!
    gy = c.ground_y
    c.rect("mid_landmark", 160, 178, 640, gy - 178, grad=lin_grad(160, 178, 160, gy, "#EAD8B8", "#BEA47E"))
    for bi in range(112):
        c.rect("mid_landmark", 166 + ((bi * 37) % 624), 182 + ((bi * 11) % 44), 11.4, 3.4, "#FAF0DC" if bi % 2 else "#9C8260", a=0.38)
    # Crenellated Old City battlements running along wall crest
    for mx_w in range(164, 796, 16):
        c.rect("mid_landmark", mx_w, 171, 9.6, 7.2, "#EFE0C4")
        c.rect("mid_landmark", mx_w, 171, 9.6, 1.4, "#FFF8EA", a=0.65)
        c.rect("mid_landmark", mx_w + 3.8, 174, 2.0, 3.6, "#5E4C3A", a=0.45)
    # Carved Old City arched stone gate portals with radial voussoir blocks!
    for gx_o in (312, 480, 648):
        for vi in range(7):
            ang = vi / 6.0
            vx = gx_o - 16 + ang * 32
            vy = gy - 24 - (1.0 - abs(ang - 0.5) * 2.0) * 12
            c.rect("mid_landmark", vx - 2.6, vy - 2.0, 5.2, 4.4, "#F6ECDA" if vi % 2 else "#C8B08A", rx=0.8)
        c.path("mid_landmark", f"M{gx_o - 14},{gy}L{gx_o - 14},{gy - 22}Q{gx_o},{gy - 34},{gx_o + 14},{gy - 22}L{gx_o + 14},{gy}Z", "#2E241E")
        c.rect("lit_night", gx_o - 10, gy - 22, 20, 21, "#FFD47A", a=0.68)
        c.rect("mid_landmark", gx_o - 1.0, gy - 26, 2.0, 26, "#583E26", a=0.82)

    # HERO LANDMARK: Golden DOME OF THE ROCK rising above the Old City ramparts!
    cx = 480.0
    # Lower cream Jerusalem-stone octagonal arcade base
    c.rect("mid_landmark", cx - 78, 134, 156, 44, grad=lin_grad(cx - 78, 134, cx + 78, 134, "#F2E4C8", "#C8B28E"))
    # Upper cobalt-blue & turquoise Iznik glazed ceramic tile band with diamond medallions!
    c.rect("mid_landmark", cx - 78, 124, 156, 12, grad=lin_grad(cx - 78, 124, cx + 78, 124, "#1F5A8A", "#2C8E98"))
    for ti in range(14):
        tx_i = cx - 74 + ti * 11.0
        c.rect("mid_landmark", tx_i, 126.5, 6.4, 7.0, "#F2D278" if ti % 3 == 0 else "#48A8B4", a=0.72)
        c.ellipse("mid_landmark", tx_i + 3.2, 130.0, 1.8, 1.8, "#163B5C", a=0.80)
    c.rect("mid_landmark", cx - 79, 123, 158, 1.8, "#F2D278", a=0.85)
    c.rect("mid_landmark", cx - 79, 135.4, 158, 1.6, "#FAF4E4", a=0.78)
    # Recessed blind pointed arcades around the octagonal walls
    for ai in range(7):
        ax_o = cx - 64 + ai * 21.4
        c.path("mid_landmark", f"M{ax_o - 7},178L{ax_o - 7},148Q{ax_o},139,{ax_o + 7},148L{ax_o + 7},178Z", "#384B62", a=0.72)
        c.rect("mid_landmark", ax_o - 4.4, 150, 8.8, 13, "#2A323C", rx=2.2)
        c.rect("lit_night", ax_o - 3.2, 151.2, 6.4, 10.6, "#FFE29C", a=0.80, rx=1.4)
    # Tiled cobalt drum & iconic gleaming 24k GOLDEN DOME!
    c.rect("mid_landmark", cx - 39, 104, 78, 22, grad=lin_grad(cx - 39, 104, cx + 39, 104, "#246496", "#1A4268"))
    for dwi in range(7):
        wx_d = cx - 32 + dwi * 10.0
        c.rect("mid_landmark", wx_d, 108, 5.4, 10.0, "#182C40", rx=2.0)
        c.rect("lit_night", wx_d + 0.9, 109, 3.6, 8.0, "#FFE6A2", a=0.86, rx=1.2)
    c.path("mid_landmark", f"M{cx - 40},104Q{cx - 44},{54},{cx},{48}Q{cx + 44},{54},{cx + 40},104Z", grad=lin_grad(cx - 40, 48, cx + 40, 104, "#FFE47A", "#C48420"))
    c.path("mid_landmark", f"M{cx - 32},100Q{cx - 30},{60},{cx - 6},{52}Q{cx - 16},{68},{cx - 18},100Z", "#FFF8D4", a=0.52)
    c.glow_halo(cx, 66, 26, "#FFF2B2", "#E8A638", 0.30)
    c.rect("mid_landmark", cx - 1.0, 34, 2.0, 14.5, "#E8B638")
    c.ellipse("mid_landmark", cx, 32.0, 2.8, 2.8, "#F8D258")

    # Distant Old City golden-stone domes & slender church belltower flanking center
    for dx_c, dy_c, r_c in [(254, 168, 20), (696, 168, 22)]:
        c.rect("mid_landmark", dx_c - r_c * 1.1, dy_c, r_c * 2.2, 14, "#EAD8B8")
        c.path("mid_landmark", f"M{dx_c - r_c},{dy_c}Q{dx_c},{dy_c - r_c * 1.25},{dx_c + r_c},{dy_c}Z", "#DFC9A6")
    # Graceful stone church campanile silhouette echoing Mount of Olives / Redeemer
    bt_x = 342.0
    c.rect("mid_landmark", bt_x - 8.0, 118, 16.0, 62, grad=lin_grad(bt_x - 8, 118, bt_x + 8, 118, "#F0E0C2", "#BCA480"))
    c.rect("mid_landmark", bt_x - 3.6, 126, 7.2, 12, "#2C241E", rx=2.6)
    c.rect("lit_night", bt_x - 2.6, 127, 5.2, 10, "#FFE29C", a=0.78, rx=2.0)
    c.poly("mid_landmark", [(bt_x - 9.0, 118), (bt_x, 96), (bt_x + 9.0, 118)], "#8E7A62")


def _jerusalem_stone_house(c: PlaceSceneCanvas, x: float, w: float, top_y: float, hi: str, lo: str, awc: str, seed: int) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    # Rich honey-gold Jerusalem limestone ashlar courses
    for bi in range(68):
        c.rect("mid_architecture", x + 6 + ((bi * 29 + seed * 11) % max(8, int(w - 14))), top_y + 8 + ((bi * 15) % 116), 8.2, 2.6, "#FFF8EC" if bi % 2 else "#8C7454", a=0.34)
    # Traditional stone vaulted roof dome cap above Old City townhouse
    dx = x + w * 0.5
    c.path("mid_architecture", f"M{dx - 28},{top_y}Q{dx},{top_y - 24},{dx + 28},{top_y}Z", "#DFCBAA")
    c.cornice_dentils("mid_architecture", x - 2, top_y - 3.5, w + 4, 5.4, "#F4EAD8", "#FFFFFF", "#8A7458")
    cols = 2
    ww = 24.0
    gap = (w - cols * ww) / (cols + 1)
    for row_y in (top_y + 14, top_y + 52):
        for ci in range(cols):
            wx = x + gap + ci * (ww + gap)
            c.rect("mid_architecture", wx - 1.8, row_y - 1.8, ww + 3.6, 27.6, "#FAF4E8", rx=4.2)
            c.rect("mid_architecture", wx, row_y, ww, 24, "#2A3036", rx=3.2)
            c.rect("lit_night", wx + 1.2, row_y + 1.2, ww - 2.4, 21.6, "#FFE29C", a=0.80, rx=2.4)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx + ww * 0.5 - 0.6, row_y, 1.2, 24, "#FAF4E8")
                c.rect(ln, wx, row_y + 11.4, ww, 1.2, "#FAF4E8")
            c.rect("mid_architecture", wx - 3.6, row_y + 22.4, ww + 7.2, 2.2, "#2C2C2E")
            for pk in range(5):
                c.rect("mid_architecture", wx - 2.4 + pk * 6.8, row_y + 17.6, 1.1, 5.0, "#2C2C2E")
    c.scalloped_awning("mid_architecture", x + 4, gy - 60, w - 8, 13, 7, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 47, w - 16, 47, "#2A201E")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 30, "#FFD888", a=0.84)
    # Hanging brass bazaar lanterns & spice baskets along Old City shopfront!
    for li, lcol in enumerate(["#E8A638", "#38A89A", "#DE5842"]):
        lx_l = x + 26 + li * ((w - 52) / 2.0)
        c.rect("mid_architecture", lx_l - 0.5, gy - 48, 1.0, 6, "#2A201C")
        c.poly("mid_architecture", [(lx_l, gy - 42), (lx_l + 3.8, gy - 36.5), (lx_l, gy - 31), (lx_l - 3.8, gy - 36.5)], lcol)
        c.ellipse("lit_night", lx_l, gy - 36.5, 2.4, 3.4, "#FFF4C4", a=0.86)
        c.glow_halo(lx_l, gy - 36.5, 9, "#FFE498", lcol, 0.28)
    for si_b, scol in enumerate(["#D84E28", "#E6B428", "#6B8E3A"]):
        bx_s = x + 28 + si_b * 34
        c.rect("near_street", bx_s - 8, gy - 10, 16, 10, "#9E6B3E", rx=1.4)
        c.ellipse("near_street", bx_s, gy - 11.4, 6.8, 3.6, scol)


def _draw_foreground_and_cobbles(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _jerusalem_stone_house(c, 6, 152, 92, "#F0E0C4", "#C2AA84", "#1F5874", 1)
    _jerusalem_stone_house(c, 802, 152, 94, "#E8D2AE", "#B89A70", "#9E362E", 2)

    # Ancient gnarled olive trees & sentinel Mediterranean cypresses framing Old City walls
    for cx_t, h_t, w_t in [(208, 72, 6.8), (228, 56, 5.4), (732, 62, 5.8), (754, 76, 7.2)]:
        c.rect("near_street", cx_t - 1.4, gy - 10, 2.8, 10, "#4A3426")
        c.path("near_street", f"M{cx_t - w_t},{gy - 9}Q{cx_t - w_t * 1.1},{gy - h_t * 0.56},{cx_t},{gy - h_t}Q{cx_t + w_t * 1.1},{gy - h_t * 0.56},{cx_t + w_t},{gy - 9}Z", "#264636")
        c.path("near_street", f"M{cx_t - w_t * 0.72},{gy - 11}Q{cx_t - w_t * 0.78},{gy - h_t * 0.58},{cx_t},{gy - h_t + 4}Q{cx_t - w_t * 0.08},{gy - h_t * 0.52},{cx_t - w_t * 0.16},{gy - 11}Z", "#4A7250", a=0.58)
    _olive_tree(c, 374, gy - 2, 0.96)
    _olive_tree(c, 586, gy - 2, 0.96)

    # Terracotta planters & wrought-iron Jerusalem stone lanterns
    for ptx in (176, 426, 534, 784):
        c.ellipse("near_street", ptx, gy - 10, 6.6, 8.8, "#BE6440")
        c.rect("near_street", ptx - 4.8, gy - 19, 9.6, 2.6, "#CE744C")
        c.ellipse("near_street", ptx - 2.2, gy - 21.5, 4.0, 2.8, "#52704A")
        c.ellipse("near_street", ptx + 2.4, gy - 22.0, 4.0, 3.0, "#6E8E62")
    for lx_a in (268, 692):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 68, "#262C32")
        c.poly("near_street", [(lx_a, gy - 79), (lx_a + 5.4, gy - 72), (lx_a, gy - 65), (lx_a - 5.4, gy - 72)], "#D4A446")
        c.ellipse("lit_night", lx_a, gy - 72, 3.8, 4.8, "#FFF4C6")
        c.glow_halo(lx_a, gy - 72, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_a - 5, gy - 66), (lx_a + 5, gy - 66), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Sun-warmed worn cream-gold Jerusalem limestone flagstones
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#DECBA8", "#A48E6A"))
    stone_cols = ["#E8D6B4", "#C8B490", "#F0E0C0", "#B8A480"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF8EC", a=0.24)
            x_cur += w
            idx += 1
    for i in range(560):
        fx_g = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy_g = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx_g, fy_g, 1.6, 1.0, "#FFF8EC" if i % 2 else "#64523C", a=0.20)


def build_jerusalem() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "il/jerusalem",
        "Jerusalem",
        "Dome of the Rock · Old City Walls · Olive Trees · Jerusalem Stone",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_old_city(c)
    _draw_foreground_and_cobbles(c)
    return c.to_scene_dict()
