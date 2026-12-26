"""#010 Bali · Ubud, Indonesia — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x tropical botanical Bali temple plate matching #001-#009 v6.2:
  - Luminous orchid-apricot Bali sunset w/ double tropical light shafts, 4-bank cumulus
    clouds, wispy cirrus, soaring white Bali herons & twilight stars
  - Mist-veiled Mount Agung volcanic cone w/ rose-gold west facets & indigo lava gullies,
    cascading emerald Tegallalang stepped rice terraces w/ flooded sky reflections, rice
    shoot tufts & feathered curving coconut palms (zero plain blob fronds!)
  - Star landmarks: Carved paras volcanic-stone Candi Bentar split gate wrapped in checkered
    black-and-white Poleng cloth, 5-tier thatched Meru pagoda shrine w/ ijuk palm-fiber
    ribs & gilded spire, crimson/saffron Tedung temple umbrellas, stone gate lanterns,
    woven Canang Sari flower offerings w/ incense curls & open-air teak Bale pavilions
    (woven rattan pendant lamps, batik cushions & fine layered alang-alang thatch roofs)
  - Graceful arching Penjor bamboo festival poles w/ woven janur ornaments & lampok lamps,
    frangipani (Jepun) blossom trees, bamboo groves & Monstera/banana-leaf botanical frame
  - Foreground Saraswati sacred lotus pond (V-notched lily pads, pink/ivory lotuses, koi,
    stone water-spout arcs, inverted gate reflections & golden fireflies) beneath an
    elevated staggered teak/bamboo boardwalk w/ grain, lashings & pin heads
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _monstera_leaf(c: PlaceSceneCanvas, layer: str, bx: float, by: float, ang_deg: float, s: float, col: str) -> None:
    rad = math.radians(ang_deg)
    dx, dy = math.cos(rad), math.sin(rad)
    px, py = -dy, dx
    tip_x, tip_y = bx + dx * 42 * s, by + dy * 42 * s
    c.path(
        layer,
        f"M{_r(bx)},{_r(by)}"
        f"Q{_r(bx + dx * 18 * s + px * 16 * s)},{_r(by + dy * 18 * s + py * 16 * s)},{_r(tip_x)},{_r(tip_y)}"
        f"Q{_r(bx + dx * 18 * s - px * 16 * s)},{_r(by + dy * 18 * s - py * 16 * s)},{_r(bx)},{_r(by)}Z",
        fill=col,
    )
    c.beam(layer, bx, by, tip_x * 0.96 + bx * 0.04, tip_y * 0.96 + by * 0.04, 1.1 * s, mix(col, "#FFF0D0", 0.26), a=0.56)


def _frangipani_tree(c: PlaceSceneCanvas, bx: float, by: float, h: float, side: int) -> None:
    """Sculpted Bali frangipani (Jepun) tree w/ forked branches & layered botanical leaves."""
    c.beam("near_street", bx, by, bx + side * 6, by - h * 0.56, 4.2, "#5E4C3E")
    c.beam("near_street", bx + side * 5, by - h * 0.50, bx - 12, by - h * 0.86, 2.6, "#705C4C")
    c.beam("near_street", bx + side * 5, by - h * 0.50, bx + 14, by - h * 0.82, 2.4, "#544234")
    # Radiating glossy lance-shaped plumeria leaf fans (zero round blob circles!)
    for cx_f, cy_f, angs, col in [
        (bx - 12, by - h * 0.88, [-160, -130, -95, -60, -20], "#2B5A3A"),
        (bx + 12, by - h * 0.84, [-155, -115, -75, -35, 5], "#366D44"),
        (bx, by - h * 0.96, [-145, -112, -80, -48, -18], "#4C8852"),
    ]:
        for ang in angs:
            _monstera_leaf(c, "near_street", cx_f, cy_f, ang, 0.34, col)
    for fx, fy in [(bx - 15, by - h * 0.98), (bx + 12, by - h * 0.93), (bx - 2, by - h * 1.07), (bx + 5, by - h * 0.96), (bx - 8, by - h * 0.91)]:
        c.ellipse("near_street", fx, fy, 2.6, 2.4, "#FAF6EE")
        c.ellipse("near_street", fx, fy, 1.1, 1.1, "#F2BE40")


def _lotus_blossom(c: PlaceSceneCanvas, layer: str, cx: float, cy: float, s: float = 1.0, ivory: bool = False) -> None:
    c.ellipse(layer, cx, cy + 1.5 * s, 14 * s, 4.4 * s, "#2C6B4A")
    c.poly(layer, [(cx, cy + 1.5 * s), (cx + 15 * s, cy - 0.5 * s), (cx + 13 * s, cy + 4.2 * s)], "#1B464E", a=0.88)
    c.ellipse(layer, cx - 4 * s, cy + 0.5 * s, 5.2 * s, 1.6 * s, "#4C8E5E", a=0.62)
    petals = [(-5.0, 5.2, "#E4D8CC"), (5.0, 5.2, "#E4D8CC"), (-2.6, 6.8, "#F8F0E6"), (2.6, 6.8, "#F8F0E6"), (0.0, 8.2, "#FFFCF8")] if ivory else [(-5.0, 5.2, "#DF789A"), (5.0, 5.2, "#DF789A"), (-2.6, 6.8, "#F29CB8"), (2.6, 6.8, "#F29CB8"), (0.0, 8.2, "#FCE0E8")]
    for ox, rot_h, col in petals:
        c.ellipse(layer, cx + ox * s, cy - rot_h * 0.45 * s, 2.6 * s, rot_h * 0.6 * s, col)
    c.ellipse(layer, cx, cy - 2.0 * s, 1.6 * s, 1.2 * s, "#F4CA4E")


def _coconut_palm(c: PlaceSceneCanvas, layer: str, bx: float, by: float, h: float, lean: float = 20.0) -> None:
    """Gracefully curved Bali coconut palm w/ segmented trunk & feathered drooping leaflets!"""
    tx, ty = bx + lean, by - h
    for i in range(10):
        t0, t1 = i / 10.0, (i + 1) / 10.0
        mt0, mt1 = 1.0 - t0, 1.0 - t1
        cx_q, cy_q = bx - lean * 0.45, by - h * 0.56
        x0 = mt0 * mt0 * bx + 2 * mt0 * t0 * cx_q + t0 * t0 * tx
        y0 = mt0 * mt0 * by + 2 * mt0 * t0 * cy_q + t0 * t0 * ty
        x1 = mt1 * mt1 * bx + 2 * mt1 * t1 * cx_q + t1 * t1 * tx
        y1 = mt1 * mt1 * by + 2 * mt1 * t1 * cy_q + t1 * t1 * ty
        c.beam(layer, x0, y0, x1, y1, 6.0 - t0 * 2.4, "#5A4230" if i % 2 == 0 else "#76563E")
    for ox, oy, col in [(-2.6, 4.4, "#4E6A32"), (2.6, 4.0, "#3F5828"), (0.0, 5.2, "#5E7B3A")]:
        c.ellipse(layer, tx + ox, ty + oy, 2.6, 2.6, col)
    fronds = [
        (-42, 16, -22, -10, "#1E462C"), (42, 18, 22, -8, "#1E462C"),
        (-38, -4, -19, -20, "#2C5E3A"), (38, -3, 19, -20, "#2C5E3A"),
        (-25, -20, -11, -26, "#447E4C"), (25, -20, 11, -26, "#4E8852"),
        (-9, -28, -3, -30, "#629C5E"), (10, -26, 4, -28, "#589258"),
    ]
    for ex, ey, mx, my, col in fronds:
        c.cable_quad(layer, tx, ty, tx + mx, ty + my, tx + ex, ty + ey, 1.6, col, steps=7)
        for li in range(1, 8):
            t = li / 8.0
            mt = 1.0 - t
            fx = mt * mt * tx + 2 * mt * t * (tx + mx) + t * t * (tx + ex)
            fy = mt * mt * ty + 2 * mt * t * (ty + my) + t * t * (ty + ey)
            c.poly(layer, [(fx, fy), (fx + (ex * 0.12), fy + 7.2 - t * 2.2), (fx - (ex * 0.04), fy + 1.0)], col, a=0.92)


def _poleng_wrap(c: PlaceSceneCanvas, layer: str, x: float, y: float, w: float, h: float, cols: int = 4, rows: int = 3) -> None:
    """Traditional Balinese black-and-white checkered Poleng sacred temple cloth."""
    cw, rh = w / cols, h / rows
    for r_i in range(rows):
        for c_i in range(cols):
            col = "#FAF6EE" if (r_i + c_i) % 2 == 0 else "#252428"
            c.rect(layer, x + c_i * cw, y + r_i * rh, cw + 0.1, rh + 0.1, col)


def _tedung_umbrella(c: PlaceSceneCanvas, layer: str, bx: float, by: float, h: float, col: str) -> None:
    """Ceremonial crimson/saffron Balinese Tedung temple umbrella w/ gilded fringe & finial."""
    c.rect(layer, bx - 1.1, by - h, 2.2, h, "#4E3826")
    c.rect(layer, bx - 3.6, by - 4.0, 7.2, 4.0, "#787068", rx=0.8)  # carved stone stand
    c.path(layer, f"M{_r(bx - 16)},{_r(by - h + 6)}Q{_r(bx)},{_r(by - h - 7)},{_r(bx + 16)},{_r(by - h + 6)}Z", fill=col)
    c.rect(layer, bx - 15.5, by - h + 5.5, 31, 2.2, "#DFB452", rx=0.6)
    for tx_f in (-13, -7, 0, 7, 13):
        c.rect(layer, bx + tx_f - 0.6, by - h + 7.5, 1.2, 3.2, "#F2CC66")
    c.rect(layer, bx - 0.8, by - h - 4.5, 1.6, 5.5, "#DFB452")
    c.ellipse(layer, bx, by - h - 5.2, 1.8, 1.8, "#F2CC66")


def _canang_sari(c: PlaceSceneCanvas, layer: str, cx: float, cy: float) -> None:
    c.rect(layer, cx - 5.5, cy - 3.0, 11.0, 3.0, "#7E9448", rx=0.6)
    for ox, oy, col in [(-2.4, -3.5, "#F2BE46"), (2.4, -3.5, "#E8687A"), (0.0, -4.0, "#FAF4EC")]:
        c.ellipse(layer, cx + ox, cy + oy, 1.8, 1.2, col)
    c.wave_glint(layer, cx + 1.0, cy - 10.0, 2.4, 5.5, "#FAF2E6", 0.34)


def _draw_sky_and_terraces(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#F6A896", "#FFE8BA", 0.0, 0.58))
    # Double warm tropical sunset light shafts fanning behind Mount Agung & temple axis
    c.poly("sky_haze", [(262, 0), (424, 0), (506, 188), (324, 188)], grad=lin_grad(345, 0, 416, 188, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(500, 0), (620, 0), (682, 188), (566, 188)], grad=lin_grad(560, 0, 624, 188, "#FFD8B8", "#FFD8B8", 0.10, 0.0))
    for cx, cy, cw, ch, col, al in [(168, 24, 182, 4.4, "#FFE6D0", 0.30), (404, 40, 134, 3.2, "#FFF2DE", 0.24), (638, 22, 174, 4.0, "#FCDED0", 0.28), (824, 34, 136, 3.4, "#FCD8C6", 0.24)]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(164, 58, 220, 28, "#9C92B6", "#D29FA8", "#FDE4C8", a=0.46, seed=4)
    c.cumulus_bank(776, 54, 226, 28, "#948AAE", "#C896A4", "#FCDEC4", a=0.44, seed=8)
    c.cumulus_bank(396, 70, 146, 18, "#ACA0BE", "#E2B2B0", "#FFE9CE", a=0.26, seed=12)
    c.cumulus_bank(620, 66, 134, 16, "#A496B8", "#DCAAA8", "#FFE4C8", a=0.24, seed=15)
    for gx, gy_b, gs in [(336, 54, 0.85), (360, 44, 0.72), (598, 50, 0.80), (620, 60, 0.66), (470, 40, 0.58)]:
        c.path("sky_haze", f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z", fill="#FAF4EC", a=0.72)
    for st_x, st_y in [(112, 18), (274, 14), (436, 22), (596, 16), (754, 24), (882, 14), (356, 30), (524, 10), (674, 28), (196, 34), (484, 20), (636, 12), (818, 22), (146, 26), (924, 16)]:
        c.ellipse("lit_night", st_x, st_y, 1.2, 1.2, "#FFF8E4", a=0.74)

    # ===== Misty Volcanic MOUNT AGUNG cone w/ sunlit rose-gold west & indigo lava gullies =====
    ax, ay = 576.0, 80.0
    c.path("far_horizon", f"M{ax - 236},{gy}Q{ax - 102},{gy - 52},{ax - 16},{ay + 4}Q{ax},{ay - 4},{ax + 12},{ay + 5}Q{ax + 92},{gy - 48},{ax + 228},{gy}Z", grad=lin_grad(ax - 120, ay, ax + 120, gy, "#5C7C7A", "#2B4A4F"))
    c.path("far_horizon", f"M{ax - 2},{ay}Q{ax + 6},{ay + 2},{ax + 12},{ay + 5}Q{ax + 92},{gy - 48},{ax + 228},{gy}L{ax + 24},{gy}Q{ax + 18},{gy - 72},{ax - 2},{ay}Z", fill="#213A40", a=0.46)
    c.poly("far_horizon", [(ax - 16, ay + 4), (ax - 54, ay + 44), (ax - 98, ay + 74), (ax - 46, ay + 74)], grad=lin_grad(ax - 54, ay + 4, ax - 54, ay + 74, "#F0B8A4", "#F0B8A4", 0.28, 0.0))
    c.ellipse("far_horizon", 492, 134, 266, 13, grad=rad_grad(492, 134, 266, "#FCEAD8", "#FCEAD8", 0.26, 0.0))

    # ===== Lush Jungle Canopy + Sculpted Emerald TEGALLALANG RICE TERRACES! =====
    for i in range(48):
        tx_t = 10 + i * 20.0 + ((i * 11) % 7)
        ty_t = 142 + ((i * 17) % 10)
        c.ellipse("far_horizon", tx_t, ty_t, 12 + (i % 3) * 3.5, 7 + (i % 2) * 2.5, "#234E34" if i % 2 == 0 else "#336842", a=0.88)
    terrace_bands = [
        (146, "#3C6E48", "#74A868"), (164, "#2F5C3E", "#629658"),
        (182, "#264F34", "#52844C"), (200, "#1E422B", "#427242"),
    ]
    for idx, (ty, body_col, rim_col) in enumerate(terrace_bands):
        c.path("far_horizon", f"M0,{ty + 8}Q220,{ty - 14 + idx * 3},480,{ty + 12}Q740,{ty - 12 + idx * 2},964,{ty + 6}L964,{gy}L0,{gy}Z", fill=body_col)
        c.path("far_horizon", f"M0,{ty + 8}Q220,{ty - 14 + idx * 3},480,{ty + 12}Q740,{ty - 12 + idx * 2},964,{ty + 6}L964,{ty + 11}Q740,{ty - 7 + idx * 2},480,{ty + 17}Q220,{ty - 9 + idx * 3},0,{ty + 13}Z", fill=rim_col, a=0.76)
        # Mirror-like flooded rice terrace sky shimmer + upright emerald rice-shoot tufts!
        for gi in range(5):
            gx_r = 40 + _pseudo(idx * 17 + gi, 2.3) * 880.0
            c.wave_glint("far_horizon", gx_r, ty + 14.5, 28 + (gi % 3) * 10, 1.1, "#D8F4EE", 0.30)
        for ri in range(18):
            rx_s = 18 + _pseudo(idx * 31 + ri, 5.1) * 924.0
            ry_s = ty + 10.0 + math.sin(rx_s * 0.012 + idx) * 6.0
            c.rect("far_horizon", rx_s, ry_s - 4.2, 1.2, 4.2, "#7CB85E", a=0.78)
    for px_c, ph_c, ln_c in [(216, 122, -22), (308, 104, 16), (374, 96, -14), (602, 100, 14), (658, 112, -18), (742, 124, 20)]:
        _coconut_palm(c, "far_horizon", px_c, gy - 4, ph_c, lean=ln_c)


def _draw_candi_bentar_and_bales(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gx = 478.0
    # ===== Twin ceremonial Tedung temple umbrellas flanking Candi Bentar! =====
    _tedung_umbrella(c, "mid_landmark", gx - 76, gy, 72, "#C83E38")
    _tedung_umbrella(c, "mid_landmark", gx + 76, gy, 72, "#E0A634")

    # ===== STAR LANDMARK: CANDI BENTAR SPLIT VOLCANIC-STONE GATE (x=478!) =====
    for side in (-1, 1):
        for t in range(8):
            ty = gy - 12 - t * 11.2
            hw = 18.0 - t * 1.4
            inner_x, outer_x = gx + side * 19.0, gx + side * (19.0 + hw * 1.45)
            x0, x1 = min(inner_x, outer_x), max(inner_x, outer_x)
            col = "#6E665E" if (t % 2 == 0) else "#58524C"
            c.rect("mid_landmark", x0, ty, x1 - x0, 11.5, grad=lin_grad(x0, ty, x1, ty, "#867C72" if side < 0 else "#625A54", col))
            c.rect("mid_landmark", x0 - (2 if side < 0 else 0), ty, (x1 - x0) + 2, 2.2, "#9A9084", a=0.68)
            c.rect("mid_landmark", x0 + 3.0, ty + 4.5, max(2.0, (x1 - x0) - 6.0), 3.0, "#46403A", a=0.38)
            if t % 2 == 0 and (x1 - x0) > 12:
                mx_r = x0 + (x1 - x0) * 0.5
                c.poly("mid_landmark", [(mx_r, ty + 3.8), (mx_r + 2.4, ty + 6.0), (mx_r, ty + 8.2), (mx_r - 2.4, ty + 6.0)], "#9A9084", a=0.58)
            if t in (1, 3, 5):
                c.ellipse("mid_landmark", x0 + (x1 - x0) * 0.5, ty + 2.0, 4.5, 1.8, "#4A7246", a=0.72)
        inner_x = gx + side * 19.0
        c.poly("mid_landmark", [(inner_x, gy - 102), (inner_x + side * 12, gy - 102), (inner_x + side * 3, gy - 114)], "#787068")
        # Sacred black-and-white Poleng cloth wrapped neatly around lower gate pillars!
        _poleng_wrap(c, "mid_landmark", min(inner_x, inner_x + side * 24), gy - 22, 24, 14, cols=4, rows=3)

    # ===== Tiered PURA SARASWATI Thatched Meru Shrine rising cleanly behind gate! =====
    c.rect("mid_landmark", gx - 16, gy - 44, 32, 44, "#6A625A")
    for m_i in range(5):
        my = gy - 58 - m_i * 19.0
        mw = 28.0 - m_i * 3.8
        c.rect("mid_landmark", gx - mw * 0.42, my + 8, mw * 0.84, 11.5, "#3E3430")
        c.poly("mid_landmark", [(gx - mw, my + 12), (gx, my - 4), (gx + mw, my + 12)], grad=lin_grad(gx - mw, my - 4, gx + mw, my + 12, "#383434", "#1F1D20"))
        for rk_f in (-0.55, -0.25, 0.25, 0.55):
            c.beam("mid_landmark", gx, my - 3.5, gx + mw * rk_f * 1.4, my + 11.5, 0.8, "#4E4846", a=0.52)
        c.rect("mid_landmark", gx - mw * 0.82, my + 7.2, mw * 1.64, 1.2, "#4C4646", a=0.62)
        c.rect("mid_landmark", gx - mw * 0.85, my + 10.5, mw * 1.7, 1.6, "#C8A44E", a=0.72)
    c.rect("mid_landmark", gx - 1.0, gy - 156, 2.0, 18, "#DFB452")
    c.ellipse("mid_landmark", gx, gy - 156, 2.2, 2.2, "#F2CC66")
    _canang_sari(c, "mid_landmark", gx, gy)
    c.rect("lit_night", gx - 8, gy - 26, 16, 20, grad=rad_grad(gx, gy - 16, 14, "#FFF4C4", "#E68E34", 0.90, 0.65), rx=2.0)
    for lx_s in (gx - 28, gx + 28):
        c.rect("mid_landmark", lx_s - 3.5, gy - 22, 7.0, 22, "#787068")
        c.rect("mid_landmark", lx_s - 5.2, gy - 25, 10.4, 3.6, "#8C847C")
        c.glow_halo(lx_s, gy - 28, 22, "#FFE6A4", "#E88E38", 0.64)
        c.ellipse("lit_night", lx_s, gy - 28, 3.2, 3.8, "#FFF8D4", a=0.98)
    for up_x in (gx - 38, gx + 38):
        c.ellipse("lit_night", up_x, gy - 8, 12, 4.0, grad=rad_grad(up_x, gy - 8, 12, "#FFE8A8", "#E88E38", 0.42, 0.0))
    for um_x in (gx - 76, gx + 76):
        c.ellipse("lit_night", um_x, gy - 2, 18, 5.0, grad=rad_grad(um_x, gy - 2, 18, "#FFE6A4", "#E88E38", 0.28, 0.0))
    for my_u in (gy - 66, gy - 86):
        c.ellipse("lit_night", gx, my_u, 18, 6.0, grad=rad_grad(gx, my_u, 18, "#FFDFA0", "#E88E38", 0.26, 0.0))
    c.glow_halo(gx, gy - 68, 42, "#FFE2A2", "#E88E38", 0.34)

    # ===== Left & Right Open-Air Ubud Teak & Alang-Alang Bale Pavilions! =====
    for bx, bw in [(46, 148), (766, 148)]:
        c.rect("mid_architecture", bx, gy - 10, bw, 10, grad=lin_grad(bx, gy - 10, bx + bw, gy, "#847C74", "#56504A"))
        for sr_x in range(bx + 4, bx + bw - 6, 16):
            c.rect("mid_architecture", sr_x, gy - 8.5, 13, 3.6, "#9A9288" if (sr_x // 16) % 2 == 0 else "#625C56", a=0.45)
        for col_x in (bx + 12, bx + bw * 0.5 - 3, bx + bw - 18):
            c.rect("mid_architecture", col_x, gy - 54, 6.2, 46, grad=lin_grad(col_x, gy - 54, col_x + 6.2, gy - 8, "#8A5E3E", "#4E3422"))
            _poleng_wrap(c, "mid_architecture", col_x - 0.5, gy - 20, 7.2, 8.0, cols=2, rows=2)
            # Carved Balinese wooden knee-braces supporting Bale eaves
            c.beam("mid_architecture", col_x, gy - 44, col_x - 7, gy - 52, 1.8, "#6E4A30", a=0.78)
            c.beam("mid_architecture", col_x + 6.2, gy - 44, col_x + 13.2, gy - 52, 1.8, "#5A3C26", a=0.78)
        c.rect("mid_architecture", bx + 18, gy - 52, bw - 36, 42, "#543E2E", a=0.72)
        for wx_g in range(bx + 26, bx + bw - 26, 12):
            c.rect("mid_architecture", wx_g, gy - 50, 1.0, 38, "#7C5A3E", a=0.34)
        c.rect("mid_architecture", bx + 32, gy - 16, bw - 64, 6.2, "#FAF0DE", rx=1.4)
        c.rect("mid_architecture", bx + 38, gy - 20.5, 14, 5.2, "#C85242", rx=1.4)
        c.rect("mid_architecture", bx + bw - 52, gy - 20.5, 14, 5.2, "#3A7278", rx=1.4)
        c.rect("mid_architecture", bx + bw * 0.5 - 24, gy - 2, 48, 3.0, "#7E766E")
        c.rect("lit_night", bx + 22, gy - 48, bw - 44, 36, grad=rad_grad(bx + bw * 0.5, gy - 30, bw * 0.44, "#FFE6A2", "#C86E28", 0.72, 0.25))
        for px_l in (bx + 44, bx + bw - 44):
            c.rect("mid_architecture", px_l - 0.5, gy - 54, 1.0, 14, "#2A1F18")
            c.ellipse("mid_architecture", px_l, gy - 38, 8.2, 5.8, "#C99A58")
            c.glow_halo(px_l, gy - 38, 22, "#FFE6A8", "#E88E38", 0.62)
            c.ellipse("lit_night", px_l, gy - 38, 7.2, 4.8, grad=rad_grad(px_l, gy - 38, 8, "#FFF8D4", "#E69838", 0.96, 0.80))
        # Sweeping alang-alang thatched roof w/ layered horizontal grass courses!
        c.path("mid_architecture", f"M{_r(bx - 14)},{_r(gy - 50)}Q{_r(bx + bw * 0.5)},{_r(gy - 116)},{_r(bx + bw + 14)},{_r(gy - 50)}L{_r(bx + bw + 8)},{_r(gy - 46)}Q{_r(bx + bw * 0.5)},{_r(gy - 56)},{_r(bx - 8)},{_r(gy - 46)}Z", grad=lin_grad(bx, gy - 110, bx + bw, gy - 46, "#B88C54", "#684B2C"))
        c.rect("mid_architecture", bx + bw * 0.5 - 24, gy - 90, 48, 3.6, "#8C6638", rx=1.2)
        for tr_i in range(6):
            ty_t = gy - 85 + tr_i * 5.8
            hw_t = 30 + tr_i * 11.2
            c.rect("mid_architecture", bx + bw * 0.5 - hw_t, ty_t, hw_t * 2, 1.4, "#D6AA6E" if tr_i % 2 == 0 else "#4F3820", a=0.45)
        for ex_b in range(int(bx + 4), int(bx + bw - 2), 14):
            c.ellipse("mid_architecture", ex_b, gy - 48, 2.0, 1.4, "#D6B076", a=0.72)
        for rx_w in range(int(bx - 6), int(bx + bw + 8), 9):
            c.poly("mid_architecture", [(rx_w, gy - 47), (rx_w + 3.5, gy - 43.2), (rx_w + 7, gy - 47)], "#9E7442", a=0.58)
        c.ellipse("lit_night", bx + bw * 0.5, gy + 12, 62, 9.0, grad=rad_grad(bx + bw * 0.5, gy + 12, 62, "#FFDC94", "#E88E38", 0.24, 0.0))
        c.ellipse("mid_architecture", bx + 6, gy - 12, 3.8, 3.2, "#38683C")
        c.ellipse("mid_architecture", bx + 6, gy - 13, 2.2, 1.9, "#E24E58")

    # Graceful curved ceremonial Penjor poles w/ janur ornaments & lampok bamboo lanterns!
    for px_p, dir_x in [(394, -1), (562, 1)]:
        c.path("near_street", f"M{_r(px_p)},{_r(gy)}Q{_r(px_p + dir_x * 6)},{_r(gy - 92)},{_r(px_p + dir_x * 28)},{_r(gy - 112)}L{_r(px_p + dir_x * 26)},{_r(gy - 110)}Q{_r(px_p + dir_x * 4)},{_r(gy - 90)},{_r(px_p + dir_x * 2)},{_r(gy)}Z", fill="#C8A85A")
        tx_p, ty_p = px_p + dir_x * 27, gy - 111
        for jt in range(5):
            c.path("near_street", f"M{_r(tx_p)},{_r(ty_p + jt * 6.0)}Q{_r(tx_p + dir_x * 6)},{_r(ty_p + jt * 6.0 + 3)},{_r(tx_p + dir_x * 2)},{_r(ty_p + jt * 6.0 + 10)}Q{_r(tx_p - dir_x * 4)},{_r(ty_p + jt * 6.0 + 4)},{_r(tx_p)},{_r(ty_p + jt * 6.0)}Z", fill="#FAF0D2" if jt % 2 == 0 else "#E8C464")
        c.ellipse("near_street", tx_p + dir_x * 2, ty_p + 38, 3.2, 4.2, "#FAF2CE")
        c.glow_halo(tx_p + dir_x * 2, ty_p + 38, 14, "#FFE8A4", "#E89238", 0.62)
        c.ellipse("lit_night", tx_p + dir_x * 2, ty_p + 38, 2.8, 3.8, "#FFFCE2", a=0.98)


def _draw_lotus_pond_boardwalk_and_jungle(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # 1. Mirror-like dark emerald sacred Saraswati lotus pond + inverted reflections
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#245C5E", "#0E2B32"))
    c.rect("ground_surface", 436, gy + 14, 24, 58, "#56524E", a=0.26)
    c.rect("ground_surface", 496, gy + 14, 24, 58, "#56524E", a=0.26)
    for rwy, rww in [(gy + 34, 56), (gy + 48, 72), (gy + 62, 64), (gy + 74, 48)]:
        c.wave_glint("ground_surface", 478, rwy, rww, 1.5, "#B6E8DE", 0.34)
    for fx_r, fw_r, col_r in [(450, 28, "#FFE09A"), (506, 28, "#FFE09A"), (120, 44, "#FFD88E"), (840, 44, "#FFD88E")]:
        c.wave_glint("lit_night", fx_r, gy + 45, fw_r, 1.9, col_r, 0.42)
    # Carved volcanic-stone lotus water-spout pedestals clearly visible beneath boardwalk lip!
    for sx_j, dir_j in [(414, -1), (542, 1)]:
        c.rect("ground_surface", sx_j - 6.0, gy + 24, 12.0, 14.0, "#6E665E", rx=1.2)
        c.rect("ground_surface", sx_j - 7.5, gy + 22.5, 15.0, 3.2, "#92897E", rx=0.6)
        c.ellipse("ground_surface", sx_j + dir_j * 5.0, gy + 29, 2.8, 2.2, "#46403A")
        c.cable_quad("ground_surface", sx_j + dir_j * 5.0, gy + 29, sx_j + dir_j * 19, gy + 25, sx_j + dir_j * 30, gy + 45, 1.6, "#DCF6FA", steps=10, a=0.68)
        c.wave_glint("ground_surface", sx_j + dir_j * 30, gy + 46, 22, 1.5, "#E8FCFF", 0.68)
        c.wave_glint("ground_surface", sx_j + dir_j * 30, gy + 50, 13, 1.1, "#B6E8EE", 0.44)
        c.wave_glint("lit_night", sx_j + dir_j * 30, gy + 46, 18, 1.4, "#FFEEC0", 0.36)

    # 2. Elevated staggered teak/bamboo boardwalk w/ woodgrain, lashings & brass pin heads!
    for px_p in range(44, 940, 96):
        c.rect("ground_surface", px_p, gy + 20, 10, 66, "#3C2B20", rx=1.0)
        c.rect("ground_surface", px_p, gy + 54, 10, 32, "#203830", a=0.52)  # wet moss waterline
        c.rect("ground_surface", px_p - 0.8, gy + 30, 11.6, 2.2, "#C8A464", a=0.72)
        c.wave_glint("ground_surface", px_p + 5, gy + 42, 22, 1.4, "#B8E8DC", 0.38)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 24, grad=lin_grad(0, gy, 0, gy + 24, "#B48656", "#745232"))
    c.rect("ground_surface", 0, gy + 23, PLACE_VB_W, 3.8, "#46301E")
    for r_i in range(4):
        ry = gy + 1.2 + r_i * 5.6
        sx_p = -12.0 + (r_i * 21) % 34
        k = 0
        while sx_p < PLACE_VB_W + 8:
            pw = 34.0 + ((k * 17 + r_i * 11) % 20)
            pcol = ["#C89A68", "#A87C4E", "#B88A5A", "#906640"][(k + r_i) % 4]
            c.rect("ground_surface", sx_p + 0.8, ry, pw - 1.6, 4.6, pcol, a=0.44, rx=0.4)
            c.rect("ground_surface", sx_p + 5, ry + 2.0, min(14.0, pw - 10), 0.8, "#5A3D24", a=0.22)
            c.ellipse("ground_surface", sx_p + 3.0, ry + 2.2, 0.85, 0.65, "#422C1E", a=0.52)
            c.ellipse("ground_surface", sx_p + pw - 3.2, ry + 2.2, 0.85, 0.65, "#422C1E", a=0.52)
            sx_p += pw
            k += 1

    # Koi fish, floating V-notched lily pads, pink & ivory sacred lotuses!
    for kx, ky, kcol in [(142, gy + 54, "#DE6E46"), (626, gy + 56, "#F6E8D8"), (828, gy + 50, "#DE6E46"), (478, gy + 56, "#E88854")]:
        c.ellipse("ground_surface", kx, ky, 6.2, 2.0, kcol, a=0.68)
        c.poly("ground_surface", [(kx - 6, ky), (kx - 10, ky - 3), (kx - 10, ky + 3)], kcol, a=0.62)
    lotuses = [
        (78, gy + 46, 1.05, False), (176, gy + 64, 0.92, True), (288, gy + 50, 1.08, False), (376, gy + 68, 0.96, True),
        (582, gy + 66, 1.02, False), (668, gy + 48, 0.95, True), (784, gy + 64, 1.08, False), (886, gy + 48, 0.94, False),
    ]
    for lx, ly, ls, iv in lotuses:
        c.wave_glint("ground_surface", lx, ly + 5.8 * ls, 26 * ls, 1.2, "#8FD4CA", 0.28)
        _lotus_blossom(c, "ground_surface", lx, ly, ls, ivory=iv)
        c.ellipse("ground_surface", lx + 18 * ls, ly + 4 * ls, 6.4 * ls, 2.2 * ls, "#2A6444", a=0.86)
    # Floating golden & cream frangipani petals drifting softly on mirror pond!
    for pi in range(18):
        px_fl = 36 + _pseudo(pi, 6.1) * 888.0
        py_fl = gy + 36 + _pseudo(pi, 8.7) * 44.0
        c.ellipse("ground_surface", px_fl, py_fl, 2.0, 1.0, "#FAF4EC" if pi % 2 == 0 else "#F4D688", a=0.78)

    # 4. Swaying bamboo groves, frangipani trees, low stone/bamboo rail & Canang Sari trays!
    for bx_b, bh, bcol, dir_x in [(12, 156, "#2D5E38", 1), (22, 142, "#467C46", 1), (944, 152, "#2D5E38", -1), (934, 138, "#467C46", -1)]:
        c.rect("near_street", bx_b, gy - bh, 4.4, bh, bcol, rx=1.2)
        for ny in range(int(gy - bh + 18), int(gy - 8), 22):
            c.rect("near_street", bx_b - 0.6, ny, 5.6, 1.5, "#1E4226")
        for ly_b in (gy - bh + 24, gy - bh + 56, gy - bh + 88):
            for lf in range(3):
                ox, oy = dir_x * (6 + lf * 5.0), -5 + lf * 4.5
                c.path("near_street", f"M{_r(bx_b + 2)},{_r(ly_b)}Q{_r(bx_b + ox)},{_r(ly_b + oy - 4)},{_r(bx_b + ox * 1.9)},{_r(ly_b + oy + 2)}Q{_r(bx_b + ox)},{_r(ly_b + oy + 1)},{_r(bx_b + 2)},{_r(ly_b)}Z", fill="#5C9452" if lf % 2 == 0 else "#3A6E40")
    for rx0, rx1 in [(208, 412), (544, 748)]:
        c.rect("near_street", rx0, gy - 16, rx1 - rx0, 2.6, "#8C6B42")
        for px_r in range(rx0, rx1 + 1, 34):
            c.rect("near_street", px_r - 2.6, gy - 20, 5.2, 20, "#6E665E", rx=0.8)  # stone baluster post
            c.rect("near_street", px_r - 3.4, gy - 22, 6.8, 2.4, "#92897E", rx=0.5)
    _frangipani_tree(c, 224, gy + 2, 74, 1)
    _frangipani_tree(c, 736, gy + 2, 72, -1)
    for cx_s in (276, 682):
        _canang_sari(c, "near_street", cx_s, gy + 2)
    for fx_t in (266, 366, 594, 692):
        _monstera_leaf(c, "near_street", fx_t, gy - 1, -118, 0.44, "#2F6640")
        _monstera_leaf(c, "near_street", fx_t, gy - 1, -64, 0.42, "#46804C")
    for bx_f, by_f, angs in [(4, gy - 12, [-62, -32, -8, 18]), (956, gy - 12, [-118, -148, -172, 162])]:
        for i, ang in enumerate(angs):
            _monstera_leaf(c, "near_street", bx_f, by_f, ang, 1.08 - i * 0.08, ["#1F4A32", "#2F6640", "#42824E", "#5A9858"][i])

    # 5. Glowing tropical fireflies hovering over lotus pond & terraces!
    fireflies = [
        (82, gy + 42), (168, gy + 28), (272, gy - 26), (344, gy - 38), (378, gy + 54),
        (572, gy - 34), (618, gy + 48), (684, gy - 22), (754, gy + 52), (866, gy + 36),
        (308, gy + 44), (642, gy - 46), (428, gy - 58), (528, gy - 52), (196, gy - 48), (764, gy - 48),
    ]
    for fx_f, fy_f in fireflies:
        c.glow_halo(fx_f, fy_f, 7.5, "#FFF4B2", "#B8E858", 0.72)
        c.ellipse("lit_night", fx_f, fy_f, 1.5, 1.5, "#FFFCE0", a=0.98)


def build_ubud() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="id/bali/ubud",
        name="Ubud",
        subtitle="Bali Highlands · Mount Agung, Tegallalang Rice Terraces, Candi Bentar, Meru & Lotus Pond",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_terraces(c)
    _draw_candi_bentar_and_bales(c)
    _draw_lotus_pond_boardwalk_and_jungle(c)
    return c.to_scene_dict()
