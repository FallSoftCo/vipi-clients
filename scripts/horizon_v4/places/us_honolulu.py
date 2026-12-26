"""#033 Honolulu, Hawaiʻi, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Waikīkī & Diamond Head museum-plate craft:
  - Luminous coral-mango Hawaiian sunset shafts, trade-wind cumulus & soft
    7-band watercolor rainbow arc curving through mist over Diamond Head
  - Unmistakable sweeping DIAMOND HEAD (Lēʻahi) volcanic tuff crater rim w/
    eroded ridge facets, cliffside white Lighthouse & sweeping beam + subtle
    sunlit Waikīkī coastal resort towers behind the historic strip
  - Turquoise Waikīkī reef lagoon (coral shallows, broken sunset wave_glint
    path, 4 frothy surf ribbons), colorful double-hulled catamaran sailboat,
    traditional Hawaiian outrigger canoe (waʻa) w/ paddlers & surfer
  - Iconic coral-pink ROYAL HAWAIIAN ("Pink Palace") w/ barrel-tile eaves,
    Moorish pilasters, scalloped Baroque gable & pendant-lit arcade beside
    the white-columned MOANA SURFRIDER terrace & colorful Shave-Ice Cabana
  - Truly feathered leaning coconut palms (individual drooping leaflets!),
    crimson hibiscus & plumeria bushes, flickering bamboo tiki torches,
    vibrant upright longboard surfboard rack, striped beach umbrellas & warm
    coral-stone seawall + teak Kalākaua boardwalk promenade!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_feathered_palm(
    c: PlaceSceneCanvas,
    bx: float,
    by: float,
    tx: float,
    ty: float,
    scale: float = 1.0,
    layer: str = "near_street",
) -> None:
    """Arching coconut palm w/ ringed trunk, coconuts & true individual drooping leaflets."""
    mx = (bx + tx) * 0.5 + (15.0 if tx >= bx else -15.0) * scale
    my = (by + ty) * 0.5 - 6.0 * scale
    pts_l, pts_r = [], []
    steps = 12
    for i in range(steps + 1):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * bx + 2 * mt * t * mx + t * t * tx
        py = mt * mt * by + 2 * mt * t * my + t * t * ty
        half = (4.8 * (1.0 - t * 0.58)) * scale
        pts_l.append((px - half, py))
        pts_r.append((px + half, py))
    c.poly(layer, pts_l + list(reversed(pts_r)), grad=lin_grad(bx - 6, by, tx + 6, ty, "#967054", "#543B2A"))
    for i in range(2, steps, 2):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * bx + 2 * mt * t * mx + t * t * tx
        py = mt * mt * by + 2 * mt * t * my + t * t * ty
        c.rect(layer, px - 2.8 * scale, py, 5.6 * scale, 1.3 * scale, "#3E291C", a=0.48)

    # 8 arching fronds built from curved midrib + individual tapered drooping leaflets!
    fronds = [
        (-54, 12, -26, -18, "#28503B", "#3A6E4E"),
        (-46, -14, -22, -30, "#386B4C", "#54905E"),
        (-20, -34, -9, -42, "#4C8456", "#74AC6A"),
        (18, -34, 8, -42, "#447A50", "#68A064"),
        (46, -14, 24, -28, "#346648", "#4E865A"),
        (54, 12, 26, -16, "#244A36", "#356448"),
        (-28, 24, -15, -2, "#224332", "#315E44"),
        (30, 24, 16, -2, "#224332", "#315E44"),
    ]
    for dx, dy, cx_o, cy_o, col_d, col_hi in fronds:
        ex, ey = tx + dx * scale, ty + dy * scale
        cx, cy = tx + cx_o * scale, ty + cy_o * scale
        c.cable_quad(layer, tx, ty, cx, cy, ex, ey, 1.5 * scale, col_d, steps=8)
        n_leaf = 9
        for li in range(1, n_leaf):
            t = li / n_leaf
            mt = 1.0 - t
            lx = mt * mt * tx + 2 * mt * t * cx + t * t * ex
            ly = mt * mt * ty + 2 * mt * t * cy + t * t * ey
            llen = (11.0 - abs(t - 0.42) * 10.5) * scale
            lean = (3.4 if dx >= 0 else -3.4) * scale
            c.poly(layer, [(lx - 1.4 * scale, ly), (lx + 1.4 * scale, ly), (lx + lean, ly + llen)], col_d if li % 2 else col_hi)
            # Subtle upward leaflet edge along upper fronds
            if dy < 0:
                c.poly(layer, [(lx - 1.0 * scale, ly), (lx + 1.0 * scale, ly), (lx + lean * 0.4, ly - llen * 0.55)], col_hi, a=0.82)
    for ox, oy in [(-4.2, 4.0), (0.8, 5.5), (4.6, 3.6)]:
        c.ellipse(layer, tx + ox * scale, ty + oy * scale, 3.0 * scale, 3.2 * scale, "#4E3422")
    # Warm golden tiki/sunset bounce glow kissing underside of palm crown at Blue Hour
    c.ellipse("lit_night", tx, ty + 6 * scale, 22 * scale, 9 * scale, grad=rad_grad(tx, ty + 6 * scale, 22 * scale, "#FFD882", "#E88232", 0.28, 0.0))


def _draw_hibiscus_bush(c: PlaceSceneCanvas, cx: float, cy: float, w: float, seed: int) -> None:
    for i in range(6):
        ox = (-0.42 + i * 0.17) * w
        oy = ((i * 19 + seed * 7) % 5) - 2.0
        c.ellipse("ground_surface", cx + ox, cy + oy, 7.6, 6.0, "#244A36" if i % 2 else "#36684A")
    for i in range(4):
        fx = cx + (-0.32 + i * 0.22) * w
        fy = cy - 2.5 - ((i + seed) % 3) * 1.8
        col = ("#E84C64", "#FFF4E0", "#F49E38", "#F06E86")[(i + seed) % 4]
        for p in range(5):
            ang = p * math.tau / 5.0
            c.ellipse("ground_surface", fx + math.cos(ang) * 2.1, fy + math.sin(ang) * 2.1, 1.8, 1.8, col)
        c.ellipse("ground_surface", fx, fy, 1.1, 1.1, "#F8D04C")


def _draw_sky_and_diamond_head(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 168, grad=lin_grad(0, 0, 0, 168, "#D47A78", "#FFE4B6", 0.0, 0.80))
    # Hawaiian sunset disc & fanning coral-gold shafts
    c.ellipse("sky_haze", 362, 140, 88, 88, grad=rad_grad(362, 140, 88, "#FFF4CE", "#FF9A68", 0.58, 0.0))
    for sx, sw, tilt, a0 in [(284, 48, -28, 0.14), (362, 72, 12, 0.16), (482, 56, 42, 0.14)]:
        c.poly("sky_haze", [(sx - sw * 0.5, 166), (sx + sw * 0.5, 166), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    # Soft 7-band Hawaiian rainbow arc curving gently through mist over Diamond Head!
    for ri, rcol in enumerate(["#F27470", "#F8A86A", "#F6DA72", "#88C88E", "#6CC2D2", "#7E94D6", "#B084CE"]):
        rad = 128.0 - ri * 3.4
        c.path("sky_haze", f"M{_r(592 - rad)},166Q592,{_r(166 - rad * 1.08)},{_r(592 + rad)},166L{_r(592 + rad - 2.9)},166Q592,{_r(166 - (rad - 2.9) * 1.08)},{_r(592 - (rad - 2.9))},166Z", rcol, a=0.30)
    c.cirrus_streak(196, 28, 210, 3.6, "#FFE6CC", 0.30)
    c.cirrus_streak(648, 24, 218, 3.6, "#FCD4CA", 0.26)
    c.cumulus_bank(332, 56, 192, 22, "#A088B0", "#DE989A", "#FDE4BC", a=0.40, seed=3)
    c.cumulus_bank(812, 46, 178, 20, "#947FA6", "#D69098", "#FCDCB6", a=0.38, seed=8)
    # Quadratic-Bezier crescent moon + drifting seabirds + twilight stars
    mx, my = 866.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.4)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.4)}Z", "#FFF5D8", a=0.88)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2C088", 0.26)
    for bx, by, s in [(474, 48, 1.0), (492, 42, 0.8), (512, 52, 0.7), (702, 56, 0.9)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.5 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#4A3A48", a=0.68)
    for i in range(20):
        c.ellipse("lit_night", 46 + ((i * 193 + 31) % 868), 8 + ((i * 47 + 13) % 58), 1.0 if i % 3 else 1.5, 1.0 if i % 3 else 1.5, "#FFF7DE", a=0.72 if i % 2 else 0.48)

    # ===== Sweeping DIAMOND HEAD (Lēʻahi) Crater Rim & Lighthouse =====
    wl = 166.0
    c.path("far_horizon", f"M392,{wl}Q458,144,528,136Q602,118,684,102Q734,80,764,70Q790,90,836,126Q890,154,960,158L960,{wl}Z", grad=lin_grad(500, 70, 800, wl, "#74865C", "#385244"))
    for pts, col, al in [
        ([(620, 166), (684, 102), (764, 70), (734, 118), (694, 166)], "#949C68", 0.72),
        ([(764, 70), (790, 90), (836, 126), (868, 166), (762, 166), (754, 114)], "#324640", 0.84),
        ([(524, 136), (602, 118), (636, 166), (546, 166)], "#809060", 0.60),
        ([(602, 118), (642, 126), (666, 166), (618, 166)], "#3D5446", 0.64),
        ([(452, 146), (512, 138), (536, 166), (464, 166)], "#6B7C54", 0.56),
        ([(696, 112), (730, 98), (748, 122), (716, 142)], "#C4A87C", 0.36),  # eroded tuff strata
    ]:
        c.poly("far_horizon", pts, col, a=al)
    # Coastal cliffside Diamond Head Lighthouse cleanly unobstructed right of cabana!
    lhx, lhy = 924.0, 150.0
    c.rect("far_horizon", lhx + 6, lhy + 2, 14, 8, "#EAE2D4")
    c.poly("far_horizon", [(lhx + 4, lhy + 2), (lhx + 13, lhy - 3), (lhx + 22, lhy + 2)], "#B84C3C")
    c.rect("far_horizon", lhx - 3.8, lhy - 12, 7.6, 22, "#FBF7F0")
    c.rect("far_horizon", lhx - 4.6, lhy - 14.5, 9.2, 3.4, "#C44A3C")
    c.ellipse("lit_night", lhx, lhy - 13, 2.2, 2.2, "#FFF4C8")
    c.glow_halo(lhx, lhy - 13, 22, "#FFE694", "#F0A838", 0.50)
    c.poly("lit_night", [(lhx, lhy - 13), (lhx - 84, lhy - 32), (lhx - 84, lhy - 2)], grad=lin_grad(lhx, lhy - 13, lhx - 84, lhy - 13, "#FFF0B4", "#FFF0B4", 0.32, 0.0))

    # Subtle distant sunlit Waikīkī coastal resort towers framing behind Royal Hawaiian
    for tx, tw, th, col in [(294, 24, 58, "#EFE4D6"), (322, 20, 44, "#D6DCE0"), (346, 28, 66, "#F4E8DA")]:
        c.rect("far_horizon", tx, wl - th, tw, th, col, a=0.82)
        c.rect("far_horizon", tx + tw * 0.62, wl - th, tw * 0.38, th, "#B8B0AA", a=0.52)
        for wy in range(int(wl - th + 6), int(wl - 8), 7):
            c.rect("lit_night", tx + 3, wy, tw - 6, 2.0, "#FFE096" if wy % 14 else "#B0E2EC", a=0.66)


def _draw_waikiki_surf_and_boats(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#1B6B84", "#46B6B8"))
    # Translucent turquoise coral-reef shallows bands
    for rx, ry, rw, rh, col in [(420, 198, 220, 16, "#2C98A4"), (640, 204, 260, 14, "#3AAAB2"), (280, 206, 180, 12, "#2D8FA0")]:
        c.ellipse("mid_water", rx, ry, rw * 0.5, rh * 0.5, col, a=0.45)
    # Shimmering sunset reflection path right under Pacific sun
    for i in range(10):
        c.wave_glint("mid_water", 362 + ((i * 9) % 15) - 7, wl + 5 + i * 4.8, 78 - i * 4.5, 1.8, "#FFE0A8", 0.52 - i * 0.04)
    # Ambient lagoon sparkle wavelets
    for i in range(44):
        wx = 240 + ((i * 71) % 700)
        wy = wl + 6 + ((i * 19) % 44)
        c.wave_glint("mid_water", wx, wy, 10 + (i % 4) * 5, 1.1, "#C8F4F6", 0.28 + (i % 3) * 0.08)
    # 4 curling reef-break whitewater surf ribbons
    for sy, sx0, sx1, al in [(180, 380, 680, 0.44), (190, 280, 860, 0.58), (200, 340, 940, 0.62), (212, 410, 960, 0.52)]:
        c.path("mid_water", f"M{sx0},{sy}Q{(sx0 + sx1) * 0.5},{sy - 4.2},{sx1},{sy}Q{(sx0 + sx1) * 0.5},{sy + 2.4},{sx0},{sy}Z", "#F6FCFC", a=al)

    # Colorful Double-Hulled Waikīkī Catamaran Sailboat under striped sunset sails!
    cx_b, cy_b = 446.0, 186.0
    c.poly("mid_water", [(cx_b - 24, cy_b), (cx_b + 22, cy_b), (cx_b + 16, cy_b + 5.8), (cx_b - 18, cy_b + 5.8)], "#FAF4EC")
    c.rect("mid_water", cx_b - 18, cy_b + 1.6, 36, 1.8, "#E25A4C")
    c.rect("mid_water", cx_b - 16, cy_b + 3.6, 32, 1.2, "#2A8A94")
    c.rect("mid_water", cx_b - 1.0, cy_b - 36, 2.0, 36, "#D8CFC4")
    c.poly("mid_water", [(cx_b, cy_b - 34), (cx_b + 20, cy_b - 3), (cx_b, cy_b - 3)], "#FFF8F0")
    c.poly("mid_water", [(cx_b, cy_b - 22), (cx_b + 13, cy_b - 11), (cx_b + 16, cy_b - 6), (cx_b, cy_b - 15)], "#E86856")
    c.poly("mid_water", [(cx_b, cy_b - 10), (cx_b + 18, cy_b - 3), (cx_b, cy_b - 3)], "#F2BE48")
    c.poly("mid_water", [(cx_b - 1, cy_b - 28), (cx_b - 16, cy_b - 4), (cx_b - 1, cy_b - 4)], "#EE8672", a=0.90)
    c.wave_glint("mid_water", cx_b, cy_b + 9.5, 48, 1.8, "#FFF2DA", 0.40)

    # Traditional Hawaiian Outrigger Canoe (waʻa) w/ lashed ama pontoon & 2 paddlers!
    wx_c, wy_c = 592.0, 198.0
    c.poly("mid_water", [(wx_c - 22, wy_c), (wx_c + 22, wy_c), (wx_c + 16, wy_c + 3.6), (wx_c - 16, wy_c + 3.6)], "#4A2E20")
    c.rect("mid_water", wx_c - 12, wy_c + 5.2, 24, 2.0, "#7C4E32")  # ama outrigger float
    for ib in (wx_c - 6, wx_c + 6):
        c.rect("mid_water", ib, wy_c + 2.8, 1.4, 3.0, "#C6A47E")
    for px_p in (wx_c - 7, wx_c + 6):
        c.ellipse("mid_water", px_p, wy_c - 4.0, 2.2, 2.6, "#342426")
        c.beam("mid_water", px_p + 1, wy_c - 1.5, px_p + 5, wy_c + 4.0, 1.1, "#9A6C44")
    c.wave_glint("mid_water", wx_c, wy_c + 8.5, 42, 1.4, "#D4F6FA", 0.42)

    # Lone longboard surfer & distant sailboat
    c.ellipse("mid_water", 522, 196, 8.8, 2.0, "#F2C454")
    c.ellipse("mid_water", 522, 192, 2.4, 2.8, "#3A2C2E")
    c.poly("mid_water", [(384, 173), (396, 173), (394, 175.5), (386, 175.5)], "#FAF4EC", a=0.86)
    c.poly("mid_water", [(390, 172.5), (390, 159), (397, 172.5)], "#FFF4E4", a=0.86)


def _draw_historic_waikiki_hotels(c: PlaceSceneCanvas) -> None:
    # ===== Iconic Coral-Pink ROYAL HAWAIIAN ("Pink Palace", x=18..228, top=84) =====
    hx, hw, top = 18.0, 210.0, 84.0
    c.rect("mid_landmark", hx - 4, 212, hw + 8, 22, "#DFD2BE")
    c.rect("mid_landmark", hx, top + 34, hw, 178, grad=lin_grad(hx, top, hx + hw, top, "#F2A4AA", "#CC7280"))
    # Subtle coral stucco texture flecks
    for bi in range(88):
        c.rect("mid_landmark", hx + 6 + ((bi * 31) % int(hw - 16)), top + 40 + ((bi * 19) % 126), 10 + (bi % 4) * 2, 3.6, "#FAD0CC" if bi % 2 == 0 else "#C46676", a=0.28)
    for qy in range(int(top + 38), 208, 14):
        c.rect("mid_landmark", hx - 1, qy, 5.0, 8.0, "#F9D6D2", a=0.68)
        c.rect("mid_landmark", hx + hw - 4, qy, 5.0, 8.0, "#BE6472", a=0.58)
    tx0, tw = hx + 66, 78
    c.rect("mid_landmark", tx0, top, tw, 212 - top, grad=lin_grad(tx0, top, tx0 + tw, top, "#F8B2B6", "#CE7482"))
    for px_p in (tx0 + 4, tx0 + tw - 9):
        c.rect("mid_landmark", px_p, top + 6, 5.0, 206 - top, "#FAD0CC", a=0.72)
    # Sculpted Baroque scalloped Moorish gable + terracotta dome + gilded finial
    c.path("mid_landmark", f"M{_r(tx0 - 3)},{_r(top + 2)}Q{_r(tx0 + tw * 0.5)},{_r(top - 22)},{_r(tx0 + tw + 3)},{_r(top + 2)}Z", fill="#E8929C")
    c.rect("mid_landmark", tx0 - 4, top, tw + 8, 4.0, "#FAD2CC")
    c.path("mid_landmark", f"M{_r(tx0 + tw * 0.5 - 16)},{_r(top - 10)}Q{_r(tx0 + tw * 0.5)},{_r(top - 32)},{_r(tx0 + tw * 0.5 + 16)},{_r(top - 10)}Z", fill="#BC5442")
    c.rect("mid_landmark", tx0 + tw * 0.5 - 1.2, top - 30, 2.4, 9, "#EED48A")
    c.ellipse("mid_landmark", tx0 + tw * 0.5, top - 31, 2.8, 2.8, "#F8DE94")
    # Terracotta barrel-tile eaves on flanking wings
    for gx_w in (hx, hx + hw - 66):
        c.rect("mid_landmark", gx_w - 3, top + 30, 69, 6.0, "#B8503E")
        for tx_r in range(int(gx_w - 2), int(gx_w + 64), 7):
            c.ellipse("mid_landmark", tx_r + 3, top + 36, 4.0, 2.8, "#9E4032")
    for row in range(2):
        wy = top + 18 + row * 28
        for cx_w in (tx0 + 16, tx0 + 44):
            c.rect("mid_landmark", cx_w - 2, wy + 19, 22, 2.6, "#FAE2DA")
            c.arch_win("mid_landmark", cx_w, wy, 18, 20, "#3A2C34")
            c.arch_win("lit_night", cx_w + 1.2, wy + 1.2, 15.6, 17.6, "#FFD47E", a=0.78)
            c.rect("mid_landmark", cx_w + 8.4, wy + 4, 1.2, 15, "#42323A")
            c.rect("lit_night", cx_w + 8.4, wy + 4, 1.2, 15, "#42323A", a=0.88)
    for row in range(2):
        wy = top + 46 + row * 26
        for wx_w in (hx + 14, hx + 38, hx + hw - 56, hx + hw - 32):
            c.rect("mid_landmark", wx_w - 1.5, wy + 17, 17, 2.4, "#FAE2DA")
            c.arch_win("mid_landmark", wx_w, wy, 14, 18, "#3A2C34")
            c.arch_win("lit_night", wx_w + 1, wy + 1, 12, 16, "#FFD882", a=0.76)
            c.rect("lit_night", wx_w + 6.4, wy + 3, 1.2, 14, "#42323A", a=0.84)
    # Grand 5-bay arched pink colonnade arcade w/ brass pendant lanterns
    for ai in range(5):
        ax = hx + 14 + ai * 38
        c.arch_win("mid_landmark", ax, 178, 28, 36, "#422C34")
        c.arch_win("lit_night", ax + 2, 180, 24, 32, "#FFDC88", a=0.84)
        c.rect("mid_landmark", ax + 13.4, 180, 1.2, 10, "#322226")
        c.ellipse("mid_landmark", ax + 14, 191, 3.0, 2.2, "#FFF4C8")
        c.rect("lit_night", ax + 13.4, 180, 1.2, 10, "#322226", a=0.88)
        c.ellipse("lit_night", ax + 14, 191, 2.6, 2.0, "#FFFFFF", a=0.92)

    # ===== Historic White-Columned MOANA SURFRIDER Terrace (x=232..326, top=132) =====
    mx, mw, mtop = 232.0, 94.0, 132.0
    c.rect("mid_landmark", mx, mtop + 14, mw, 214 - (mtop + 14), grad=lin_grad(mx, mtop, mx + mw, mtop, "#FAF6EE", "#DBD2C2"))
    c.poly("mid_landmark", [(mx - 4, mtop + 15), (mx + 14, mtop), (mx + mw - 14, mtop), (mx + mw + 4, mtop + 15)], "#4B6260")
    c.poly("mid_landmark", [(mx + mw * 0.5, mtop), (mx + mw - 14, mtop), (mx + mw + 4, mtop + 15), (mx + mw * 0.5, mtop + 15)], "#334644")
    # Two-tier white veranda colonnade glowing softly inside + roof dormers!
    for dmx in (mx + 20, mx + 58):
        c.rect("mid_landmark", dmx, mtop + 3, 14, 10, "#FAF6EE")
        c.poly("mid_landmark", [(dmx - 2, mtop + 4), (dmx + 7, mtop - 3), (dmx + 16, mtop + 4)], "#3B5250")
        c.rect("mid_landmark", dmx + 4, mtop + 6, 6, 5.5, "#323C42")
        c.rect("lit_night", dmx + 4.8, mtop + 6.8, 4.4, 4.0, "#FFD888", a=0.80)
    for tier_y in (mtop + 22, mtop + 52):
        c.rect("mid_landmark", mx + 6, tier_y, mw - 12, 24, "#364046")
        c.rect("lit_night", mx + 8, tier_y + 2, mw - 16, 20, "#FFD888", a=0.76)
        for ci in range(5):
            cx_m = mx + 10 + ci * 18.0
            c.rect("mid_landmark", cx_m, tier_y, 3.0, 26, "#FCF8F2")
            c.rect("lit_night", cx_m, tier_y, 3.0, 26, "#FCF8F2", a=0.84)
        c.rect("mid_landmark", mx + 4, tier_y + 22, mw - 8, 2.8, "#EAE2D4")
    # Soft warm golden colonnade light spills onto Kalākaua boardwalk
    for sx_l, r_l in [(122, 104), (278, 48), (834, 62)]:
        c.ellipse("lit_night", sx_l, 246, r_l, 15, grad=rad_grad(sx_l, 246, r_l, "#FFDA82", "#E88232", 0.24, 0.0))


def _draw_shave_ice_cabana(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    bx, bw, btop = 774.0, 120.0, 174.0
    # Warm cedar/bamboo cabana posts + painted hibiscus-teal counter
    for px in (bx + 6, bx + bw - 12):
        c.rect("mid_architecture", px, btop + 6, 5.4, gy - (btop + 6), "#7C5232")
    c.rect("mid_architecture", bx + 8, btop + 10, bw - 16, 36, "#2D2A30")
    c.rect("lit_night", bx + 11, btop + 13, bw - 22, 30, "#FFD888", a=0.80)
    c.rect("mid_architecture", bx + 4, btop + 38, bw - 8, gy - (btop + 38), grad=lin_grad(bx, btop + 38, bx + bw, btop + 38, "#3BA2A0", "#26787C"))
    c.rect("mid_architecture", bx + 2, btop + 35, bw - 4, 4.2, "#EFE4D0")
    # Colorful shave-ice syrup bottles (mango, guava, blue Hawaiʻi, matcha, lilikoʻi!)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.88)]:
        for si, scol in enumerate(["#F2A832", "#E85C6E", "#38A8D8", "#68B458", "#9A62C4", "#F26E44"]):
            c.rect(lay, bx + 20 + si * 13.5, btop + 26, 5.2, 9.2, scol, rx=1.0, a=al)
            c.rect(lay, bx + 21.4 + si * 13.5, btop + 22.5, 2.4, 3.6, "#EFE8DC", a=al)
    # Thick golden-thatch hipped palm roof w/ scalloped straw fringe!
    c.poly("mid_architecture", [(bx - 10, btop + 12), (bx + 18, btop - 14), (bx + bw - 18, btop - 14), (bx + bw + 10, btop + 12)], grad=lin_grad(bx, btop - 14, bx, btop + 12, "#E4BE74", "#A47A3C"))
    for fi in range(18):
        fx = bx - 8 + fi * 7.6
        c.poly("mid_architecture", [(fx, btop + 10), (fx + 7.2, btop + 10), (fx + 3.6, btop + 18 + (fi % 2) * 2.5)], "#C89E54" if fi % 2 else "#9C7238")
    # Warm Edison string bulbs hanging right under cabana eaves!
    for bi in range(7):
        bx_e = bx + 12 + bi * 16.0
        c.ellipse("mid_architecture", bx_e, btop + 14.5, 1.8, 2.2, "#FFF4C8")
        c.glow_halo(bx_e, btop + 14.5, 9.0, "#FFE48E", "#E88232", 0.44)
    # Cute painted rainbow shave-ice cone sign perched on counter roof
    sx_i, sy_i = bx + bw * 0.5, btop - 22.0
    c.poly("mid_architecture", [(sx_i - 7, sy_i + 6), (sx_i + 7, sy_i + 6), (sx_i, sy_i + 15)], "#F4ECE0")
    for off_x, off_y, col in [(-3.6, 2.4, "#F06276"), (3.6, 2.4, "#3CB4D8"), (0, 0, "#F6CA44")]:
        c.ellipse("mid_architecture", sx_i + off_x, sy_i + off_y, 5.2, 4.6, col)


def _draw_beach_palms_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Golden Waikīkī Beach Sand w/ curved wet swash edge & shell speckles
    c.path("ground_surface", f"M0,{gy - 20}Q260,{gy - 30},540,{gy - 16}Q780,{gy - 8},960,{gy - 20}L960,{gy + 4}L0,{gy + 4}Z", grad=lin_grad(0, gy - 28, 0, gy + 4, "#F4D9A6", "#DFBC84"))
    for i in range(42):
        c.ellipse("ground_surface", 260 + ((i * 61) % 660), gy - 16 + ((i * 7) % 14), 2.4, 1.0, "#FFF4DA" if i % 2 else "#C89C6A", a=0.55)
    # Hand-laid Coral-Limestone Kalākaua Seawall masonry blocks
    c.rect("ground_surface", 0, gy - 3, PLACE_VB_W, 8.0, "#BEB09A")
    for ci in range(38):
        c.rect("ground_surface", ci * 25.4, gy - 2.2, 23.6, 6.2, ("#E8DAC2", "#D0C2AC", "#F0E4CE", "#C6B6A0")[ci % 4], rx=0.8)
    # Warm Teak Boardwalk + Coral-Limestone Kalākaua Promenade (zero bare slab!)
    c.rect("ground_surface", 0, gy + 5, PLACE_VB_W, 86, grad=lin_grad(0, gy + 5, 0, gy + 90, "#D4C4AC", "#AA9A84"))
    # Recessed horizontal teak boardwalk plank band (y=gy+16..gy+56)
    pl_cols = ("#A67B56", "#946A46", "#B48962", "#8C6240")
    for row in range(5):
        py = gy + 16 + row * 8.2
        offset = 18 if row % 2 else 0
        for ci in range(28):
            c.rect("ground_surface", -10 + offset + ci * 36.2, py, 34.4, 6.8, pl_cols[(ci * 3 + row) % 4], a=0.66, rx=0.6)
    # Subtle granite/coral flecks, boardwalk nail pairs & fallen plumeria petals
    for row in range(5):
        py = gy + 16 + row * 8.2
        offset = 18 if row % 2 else 0
        for ci in range(0, 28, 2):
            nx = -10 + offset + ci * 36.2
            c.ellipse("ground_surface", nx + 2.5, py + 3.4, 0.8, 0.8, "#4A3628", a=0.45)
    for i in range(160):
        fx, fy = (i * 67 + (i % 5) * 17) % 956, gy + (7 + (i * 11) % 8 if i % 2 == 0 else 60 + (i * 19) % 24)
        c.rect("ground_surface", fx, fy, 4.4 + (i % 3) * 1.4, 1.6, "#EDE2CE" if i % 2 else "#84725E", a=0.40)
    for i in range(42):
        lx, ly = 24 + ((i * 97 + i * i * 11) % 912), gy + 7 + ((i * 29 + i * 5) % 68)
        c.ellipse("ground_surface", lx, ly, 2.3, 1.4, "#FFF6DE" if i % 3 else "#F48DA4", a=0.84)

    # 5 Truly Feathered Leaning Coconut Palms framing Waikīkī & Diamond Head!
    _draw_feathered_palm(c, 250, gy - 6, 286, 86, scale=1.06)
    _draw_feathered_palm(c, 356, gy - 8, 392, 102, scale=0.88)
    _draw_feathered_palm(c, 650, gy - 8, 616, 92, scale=0.96)
    _draw_feathered_palm(c, 748, gy - 8, 720, 88, scale=0.92)
    _draw_feathered_palm(c, 924, gy - 6, 886, 78, scale=1.10)

    # Hibiscus & Plumeria Seawall Bushes
    for cx_h, cy_h, w_h, sd in [(240, gy - 4, 34, 1), (324, gy - 4, 28, 3), (668, gy - 4, 36, 5), (906, gy - 4, 34, 7)]:
        _draw_hibiscus_bush(c, cx_h, cy_h, w_h, sd)

    # Pair of Striped Beach Umbrellas + woven lauhala mats & ukulele!
    for ux, uy, c_a, c_b in [(462.0, gy - 14, "#2A8C96", "#FFF4E2"), (554.0, gy - 13, "#E86A58", "#FFF2DC")]:
        c.ellipse("ground_surface", ux + 6, uy + 4, 20, 4.0, "#241926", a=0.22)
        c.rect("near_street", ux - 1.2, uy - 24, 2.4, 26, "#6A4E36")
        c.path("near_street", f"M{_r(ux - 26)},{_r(uy - 18)}Q{_r(ux)},{_r(uy - 38)},{_r(ux + 26)},{_r(uy - 18)}Z", fill=c_a)
        c.path("near_street", f"M{_r(ux - 10)},{_r(uy - 18)}Q{_r(ux)},{_r(uy - 38)},{_r(ux + 10)},{_r(uy - 18)}Z", fill=c_b)
        c.rect("ground_surface", ux - 14, uy + 2, 26, 4.5, "#DEC288", rx=0.8)

    # Bright Hand-Shaped Upright Longboard Surfboard Rack (4 vibrant boards on ground_surface!)
    sx = 688.0
    for lay, al in [("ground_surface", 1.0), ("lit_night", 0.90)]:
        c.rect(lay, sx - 2, gy - 4, 62, 3.0, "#6E4C32", a=al)
        c.rect(lay, sx - 2, gy + 8, 62, 3.0, "#6E4C32", a=al)
        for bx_o, col, stripe in [(4, "#E25E50", "#FFF4E0"), (19, "#34A09C", "#FFF6DC"), (34, "#EEB834", "#C84B3C"), (49, "#8E5C9E", "#F8DCE6")]:
            c.ellipse(lay, sx + bx_o + 5.8, gy - 13.5, 6.2, 24.5, "#2C2026", a=0.30 * al)
            c.ellipse(lay, sx + bx_o + 5, gy - 14, 6.0, 24.0, col, a=al)
            c.rect(lay, sx + bx_o + 3.6, gy - 36, 2.8, 44, stripe, a=0.88 * al)

    # Shave-Ice cabana wooden barstools (ON ground_surface, shifted cleanly left of red_fox!)
    for st_x in (788.0, 808.0, 828.0):
        c.ellipse("ground_surface", st_x, gy + 12, 6.0, 2.0, "#241926", a=0.26)
        c.rect("ground_surface", st_x - 3.6, gy - 2, 7.2, 13.0, "#5C3C26")
        c.ellipse("ground_surface", st_x, gy - 2.5, 5.2, 2.0, "#C49460")

    # Flickering Hawaiian Bamboo Tiki Torches lining Kalākaua seawall!
    for tx in (344.0, 488.0, 634.0, 902.0):
        c.poly("ground_surface", [(tx - 4, gy + 8), (tx + 4, gy + 8), (tx + 18, gy + 18), (tx + 4, gy + 18)], "#241926", a=0.20)
        c.rect("ground_surface", tx - 1.9, gy - 28, 3.8, 36, "#7A5234")
        c.poly("ground_surface", [(tx - 4.6, gy - 28), (tx + 4.6, gy - 28), (tx + 2.4, gy - 20), (tx - 2.4, gy - 20)], "#A47244")
        c.rect("ground_surface", tx - 3.2, gy - 25.5, 6.4, 1.4, "#5A3820")
        c.ellipse("ground_surface", tx, gy - 32.5, 3.4, 5.4, "#FF9E38")
        c.ellipse("ground_surface", tx, gy - 31.2, 1.9, 3.2, "#FFF4BA")
        c.glow_halo(tx, gy - 32.5, 28, "#FFD878", "#E87028", 0.48)
        c.ellipse("lit_night", tx, gy + 16, 36, 11, grad=rad_grad(tx, gy + 16, 36, "#FFCF72", "#E87828", 0.24, 0.0))


def build_honolulu() -> dict[str, Any]:
    c = PlaceSceneCanvas(place_id="us/honolulu", name="Honolulu", subtitle="Diamond Head · Waikīkī · Royal Hawaiian", ground_y=PLACE_GROUND_Y)
    _draw_sky_and_diamond_head(c)
    _draw_waikiki_surf_and_boats(c)
    _draw_historic_waikiki_hotels(c)
    _draw_shave_ice_cabana(c)
    _draw_beach_palms_and_promenade(c)
    return c.to_scene_dict()
