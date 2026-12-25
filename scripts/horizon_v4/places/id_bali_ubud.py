"""#010 Bali · Ubud, Indonesia — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x tropical botanical editorial craft:
  - Luminous orchid-gold Bali sunset wash fading into twilight indigo, misty valley clouds,
    wispy cirrus & soaring tropical birds
  - Far misty volcanic MOUNT AGUNG silhouette + sculpted emerald TEGALLALANG RICE TERRACES
    cascading in sweeping organic curved tiers w/ shimmering flooded sky reflections!
  - Star landmarks:
    * Iconic Balinese CANDI BENTAR split volcanic-stone temple gate framing the center axis!
    * Tiered PURA TAMAN SARASWATI thatched meru shrine rising softly behind the lotus pond
      (carved mossy stone base, dark palm-fiber ijuk tiers, subtle gilded trim & shrine lanterns!)
  - Open-air Ubud bamboo & alang-alang thatched garden pavilions (bale) on left & right banks
    w/ carved teak columns, warm glowing woven rattan pendant lamps, red hibiscus blooms &
    ceremonial curved bamboo penjor poles!
  - Sculpted tropical foliage framing edges (zero lollipop circles!): broad arching banana leaves,
    notched Monstera deliciosa fronds, swaying bamboo groves & white/gold frangipani blossoms!
  - Organic ground plane (ZERO uniform brick grid!): elevated woven teak/bamboo boardwalk
    spanning right over a mirror-like dark emerald LOTUS POND filled w/ V-notched lily pads,
    sculpted pink lotus blossoms, inverted shimmering reflections of the Candi Bentar gate &
    glowing tropical fireflies at Blue Hour!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _monstera_leaf(c: PlaceSceneCanvas, layer: str, bx: float, by: float, ang_deg: float, s: float, col: str) -> None:
    """Sculpted tropical leaf blade with graceful curve & midrib vein."""
    rad = math.radians(ang_deg)
    dx, dy = math.cos(rad), math.sin(rad)
    px, py = -dy, dx
    tip_x = bx + dx * 42 * s
    tip_y = by + dy * 42 * s
    c.path(
        layer,
        f"M{_r(bx)},{_r(by)}"
        f"Q{_r(bx + dx * 18 * s + px * 16 * s)},{_r(by + dy * 18 * s + py * 16 * s)},{_r(tip_x)},{_r(tip_y)}"
        f"Q{_r(bx + dx * 18 * s - px * 16 * s)},{_r(by + dy * 18 * s - py * 16 * s)},{_r(bx)},{_r(by)}Z",
        fill=col,
    )
    c.beam(layer, bx, by, tip_x * 0.96 + bx * 0.04, tip_y * 0.96 + by * 0.04, 1.1 * s, mix(col, "#FFF0D0", 0.25), a=0.55)


def _lotus_blossom(c: PlaceSceneCanvas, layer: str, cx: float, cy: float, s: float = 1.0) -> None:
    """Floating emerald V-notched lily pad with sculpted layered pink lotus blossom."""
    c.ellipse(layer, cx, cy + 1.5 * s, 14 * s, 4.4 * s, "#2C6B4A")
    # V-notch water cut
    c.poly(layer, [(cx, cy + 1.5 * s), (cx + 15 * s, cy - 0.5 * s), (cx + 13 * s, cy + 4.2 * s)], "#1B464E", a=0.88)
    c.ellipse(layer, cx - 4 * s, cy + 0.5 * s, 5.2 * s, 1.6 * s, "#4C8E5E", a=0.62)
    # Sculpted pink lotus petals
    for ox, rot_h, col in [(-5.0, 5.2, "#DF789A"), (5.0, 5.2, "#DF789A"), (-2.6, 6.8, "#F29CB8"), (2.6, 6.8, "#F29CB8"), (0.0, 8.2, "#FCE0E8")]:
        c.ellipse(layer, cx + ox * s, cy - rot_h * 0.45 * s, 2.6 * s, rot_h * 0.6 * s, col)
    c.ellipse(layer, cx, cy - 2.0 * s, 1.6 * s, 1.2 * s, "#F4CA4E")


def _coconut_palm(c: PlaceSceneCanvas, layer: str, bx: float, by: float, h: float, lean: float = 20.0) -> None:
    """Gracefully curved Bali coconut palm with segmented trunk, coconuts & arching fronds."""
    tx, ty = bx + lean, by - h
    for i in range(9):
        t0, t1 = i / 9.0, (i + 1) / 9.0
        mt0, mt1 = 1.0 - t0, 1.0 - t1
        cx_q, cy_q = bx - lean * 0.45, by - h * 0.56
        x0 = mt0 * mt0 * bx + 2 * mt0 * t0 * cx_q + t0 * t0 * tx
        y0 = mt0 * mt0 * by + 2 * mt0 * t0 * cy_q + t0 * t0 * ty
        x1 = mt1 * mt1 * bx + 2 * mt1 * t1 * cx_q + t1 * t1 * tx
        y1 = mt1 * mt1 * by + 2 * mt1 * t1 * cy_q + t1 * t1 * ty
        w = 6.2 - t0 * 2.4
        c.beam(layer, x0, y0, x1, y1, w, "#5A4230" if i % 2 == 0 else "#76563E")
    c.ellipse(layer, tx - 2.5, ty + 4.5, 2.8, 2.8, "#4E6A32")
    c.ellipse(layer, tx + 2.5, ty + 4.0, 2.6, 2.6, "#3F5828")
    fronds = [
        (-40, 14, -20, -10, "#1E462C"), (40, 16, 20, -8, "#1E462C"),
        (-36, -6, -18, -20, "#2C5E3A"), (36, -5, 18, -20, "#2C5E3A"),
        (-24, -20, -10, -26, "#447E4C"), (24, -20, 10, -26, "#4E8852"),
        (-8, -28, -3, -30, "#629C5E"), (10, -26, 4, -28, "#589258"),
    ]
    for ex, ey, mx, my, col in fronds:
        c.path(
            layer,
            f"M{_r(tx)},{_r(ty)}Q{_r(tx + mx)},{_r(ty + my)},{_r(tx + ex)},{_r(ty + ey)}"
            f"Q{_r(tx + mx * 0.9)},{_r(ty + my + 8)},{_r(tx)},{_r(ty)}Z",
            fill=col,
        )


def _draw_sky_and_terraces(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 134, grad=lin_grad(0, 58, 0, 192, "#F6A896", "#FFE8BA", 0.0, 0.58))
    c.cirrus_streak(168, 24, 178, 4.2, "#FFE6D0", 0.30)
    c.cirrus_streak(638, 22, 168, 4.0, "#FCDED0", 0.28)
    c.cumulus_bank(164, 58, 218, 26, "#9C92B6", "#D29FA8", "#FDE4C8", a=0.44, seed=4)
    c.cumulus_bank(776, 54, 224, 28, "#948AAE", "#C896A4", "#FCDEC4", a=0.42, seed=8)
    for gx, gy_b, gs in [(342, 56, 0.85), (366, 48, 0.72), (598, 52, 0.80)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}"
            f"Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}"
            f"Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}"
            f"Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z",
            fill="#483A4E",
            a=0.52,
        )

    # ===== Misty Volcanic MOUNT AGUNG stratovolcano cone (concave sweeping ridge!) =====
    ax, ay = 576.0, 82.0
    c.path(
        "far_horizon",
        f"M{ax - 230},{gy}Q{ax - 98},{gy - 52},{ax - 16},{ay + 4}Q{ax},{ay - 4},{ax + 12},{ay + 5}"
        f"Q{ax + 90},{gy - 48},{ax + 224},{gy}Z",
        grad=lin_grad(ax - 120, ay, ax + 120, gy, "#5C7C7A", "#2B4A4F"),
    )
    c.path(
        "far_horizon",
        f"M{ax - 2},{ay}Q{ax + 6},{ay + 2},{ax + 12},{ay + 5}Q{ax + 90},{gy - 48},{ax + 224},{gy}"
        f"L{ax + 24},{gy}Q{ax + 18},{gy - 72},{ax - 2},{ay}Z",
        fill="#213A40",
        a=0.46,
    )
    # Soft misty cloud wisps hugging Agung's waist
    c.ellipse("far_horizon", 492, 136, 260, 12, grad=rad_grad(492, 136, 260, "#FCEAD8", "#FCEAD8", 0.24, 0.0))

    # ===== Sculpted Emerald TEGALLALANG RICE TERRACES w/ lush foothill tree band! =====
    for i in range(44):
        tx_t = 14 + i * 21.8 + ((i * 11) % 7)
        ty_t = 144 + ((i * 17) % 10)
        c.ellipse("far_horizon", tx_t, ty_t, 12 + (i % 3) * 3.5, 7 + (i % 2) * 2.5, "#234E34" if i % 2 == 0 else "#336842", a=0.86)
    terrace_bands = [
        (146, "#3C6E48", "#689862"),
        (164, "#2F5C3E", "#5A8A54"),
        (182, "#264F34", "#4A7B48"),
        (200, "#1E422B", "#3B6A3E"),
    ]
    for idx, (ty, body_col, rim_col) in enumerate(terrace_bands):
        c.path(
            "far_horizon",
            f"M0,{ty + 8}Q220,{ty - 14 + idx * 3},480,{ty + 12}Q740,{ty - 12 + idx * 2},964,{ty + 6}L964,{gy}L0,{gy}Z",
            fill=body_col,
        )
        c.path(
            "far_horizon",
            f"M0,{ty + 8}Q220,{ty - 14 + idx * 3},480,{ty + 12}Q740,{ty - 12 + idx * 2},964,{ty + 6}"
            f"L964,{ty + 10.5}Q740,{ty - 7.5 + idx * 2},480,{ty + 16.5}Q220,{ty - 9.5 + idx * 3},0,{ty + 12.5}Z",
            fill=rim_col,
            a=0.72,
        )
    # Lush background curving coconut palms peeking over the rice terraces!
    _coconut_palm(c, "far_horizon", 224, gy - 4, 118, lean=-22)
    _coconut_palm(c, "far_horizon", 316, gy - 4, 102, lean=16)
    _coconut_palm(c, "far_horizon", 652, gy - 4, 108, lean=-18)
    _coconut_palm(c, "far_horizon", 738, gy - 4, 122, lean=20)


def _draw_candi_bentar_and_bales(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR LANDMARK: CANDI BENTAR SPLIT TEMPLE GATE (x=478!) =====
    gx = 478.0
    # Tiered carved volcanic-stone left & right split halves!
    for side in (-1, 1):
        base_x = gx + side * 42.0
        for t in range(8):
            ty = gy - 12 - t * 11.2
            hw = 18.0 - t * 1.4
            ox = base_x - side * (hw - (18.0 - t * 1.4)) * 0.0
            # Inner sheer vertical carved split face; outer stepped ornamental wing!
            inner_x = gx + side * 19.0
            outer_x = inner_x + side * (hw * 1.45)
            x0, x1 = min(inner_x, outer_x), max(inner_x, outer_x)
            col = "#6E665E" if (t % 2 == 0) else "#58524C"
            c.rect("mid_landmark", x0, ty, x1 - x0, 11.5, grad=lin_grad(x0, ty, x1, ty, "#867C72" if side < 0 else "#625A54", col))
            # Carved volcanic-stone moss accent & horizontal cornice lip
            c.rect("mid_landmark", x0 - (2 if side < 0 else 0), ty, (x1 - x0) + 2, 2.2, "#9A9084", a=0.65)
            if t in (1, 3, 5):
                c.ellipse("mid_landmark", x0 + (x1 - x0) * 0.5, ty + 2.0, 4.5, 1.8, "#4A7246", a=0.68)
        # Crown finial pyramid
        inner_x = gx + side * 19.0
        c.poly("mid_landmark", [(inner_x, gy - 102), (inner_x + side * 12, gy - 102), (inner_x + side * 3, gy - 114)], "#787068")
    # ===== Tiered PURA SARASWATI Thatched Meru Shrine rising softly behind gate! =====
    c.rect("mid_landmark", gx - 16, gy - 44, 32, 44, "#6A625A")
    for m_i in range(5):
        my = gy - 58 - m_i * 19.0
        mw = 28.0 - m_i * 3.8
        c.rect("mid_landmark", gx - mw * 0.42, my + 8, mw * 0.84, 11.5, "#3E3430")
        c.poly("mid_landmark", [(gx - mw, my + 12), (gx, my - 4), (gx + mw, my + 12)], grad=lin_grad(gx - mw, my - 4, gx + mw, my + 12, "#383434", "#1F1D20"))
        c.rect("mid_landmark", gx - mw * 0.85, my + 10.5, mw * 1.7, 1.5, "#C8A44E", a=0.65)
    c.rect("mid_landmark", gx - 1.0, gy - 156, 2.0, 18, "#DFB452")
    # Tiny Balinese canang sari floral offering tray resting on stone threshold
    c.rect("mid_landmark", gx - 5.5, gy - 3.5, 11.0, 3.0, "#7E9448", rx=0.6)
    c.ellipse("mid_landmark", gx - 2.2, gy - 4.0, 1.8, 1.2, "#F2BE46")
    c.ellipse("mid_landmark", gx + 2.2, gy - 4.0, 1.8, 1.2, "#E8687A")
    c.ellipse("mid_landmark", gx, gy - 4.5, 1.6, 1.1, "#FAF4EC")
    # Warm glowing shrine interior + stone gate lanterns!
    c.rect("lit_night", gx - 8, gy - 26, 16, 20, grad=rad_grad(gx, gy - 16, 14, "#FFF4C4", "#E68E34", 0.90, 0.65), rx=2.0)
    for lx_s in (gx - 28, gx + 28):
        c.rect("mid_landmark", lx_s - 3.5, gy - 22, 7.0, 22, "#787068")
        c.rect("mid_landmark", lx_s - 5.2, gy - 25, 10.4, 3.6, "#8C847C")
        c.glow_halo(lx_s, gy - 28, 22, "#FFE6A4", "#E88E38", 0.62)
        c.ellipse("lit_night", lx_s, gy - 28, 3.2, 3.8, "#FFF8D4", a=0.98)
    c.glow_halo(gx, gy - 68, 42, "#FFE2A2", "#E88E38", 0.34)

    # ===== Left & Right Open-Air Ubud Bamboo & Alang-Alang Thatched Garden Pavilions (Bale) =====
    for bx, bw, bh in [(46, 148, 74), (766, 148, 74)]:
        # Volcanic-stone raised plinth + carved teak corner columns
        c.rect("mid_architecture", bx, gy - 10, bw, 10, grad=lin_grad(bx, gy - 10, bx + bw, gy, "#847C74", "#56504A"))
        for col_x in (bx + 12, bx + bw * 0.5 - 3, bx + bw - 18):
            c.rect("mid_architecture", col_x, gy - 54, 6.2, 46, grad=lin_grad(col_x, gy - 54, col_x + 6.2, gy - 8, "#8A5E3E", "#4E3422"))
        # Soft woven bamboo back screen + teak bench cushion w/ coral batik pillow!
        c.rect("mid_architecture", bx + 18, gy - 52, bw - 36, 42, "#543E2E", a=0.72)
        c.rect("mid_architecture", bx + 32, gy - 16, bw - 64, 6.2, "#FAF0DE", rx=1.4)
        c.rect("mid_architecture", bx + 38, gy - 20.5, 14, 5.2, "#C85242", rx=1.4)
        c.rect("mid_architecture", bx + bw - 52, gy - 20.5, 14, 5.2, "#3A7278", rx=1.4)
        c.rect("mid_architecture", bx + bw * 0.5 - 24, gy - 2, 48, 3.0, "#7E766E")  # stone step
        c.rect("lit_night", bx + 22, gy - 48, bw - 44, 36, grad=rad_grad(bx + bw * 0.5, gy - 30, bw * 0.44, "#FFE6A2", "#C86E28", 0.72, 0.25))
        for px_l in (bx + 44, bx + bw - 44):
            c.rect("mid_architecture", px_l - 0.5, gy - 54, 1.0, 14, "#2A1F18")
            c.ellipse("mid_architecture", px_l, gy - 38, 8.2, 5.8, "#C99A58")
            c.glow_halo(px_l, gy - 38, 22, "#FFE6A8", "#E88E38", 0.62)
            c.ellipse("lit_night", px_l, gy - 38, 7.2, 4.8, grad=rad_grad(px_l, gy - 38, 8, "#FFF8D4", "#E69838", 0.96, 0.80))
        # Sweeping sculpted alang-alang grass thatched roof w/ layered horizontal tiers & ridge cap!
        c.path(
            "mid_architecture",
            f"M{_r(bx - 14)},{_r(gy - 50)}Q{_r(bx + bw * 0.5)},{_r(gy - 116)},{_r(bx + bw + 14)},{_r(gy - 50)}"
            f"L{_r(bx + bw + 8)},{_r(gy - 46)}Q{_r(bx + bw * 0.5)},{_r(gy - 56)},{_r(bx - 8)},{_r(gy - 46)}Z",
            grad=lin_grad(bx, gy - 110, bx + bw, gy - 46, "#B88C54", "#684B2C"),
        )
        c.rect("mid_architecture", bx + bw * 0.5 - 24, gy - 90, 48, 3.6, "#8C6638", rx=1.2)
        for tr_i in range(4):
            ty_t = gy - 84 + tr_i * 8.5
            hw_t = 34 + tr_i * 15.0
            c.rect("mid_architecture", bx + bw * 0.5 - hw_t, ty_t, hw_t * 2, 1.5, "#D6AA6E" if tr_i % 2 == 0 else "#4F3820", a=0.45)
        # Carved bamboo eaves beam dots & coral hibiscus blossoms at plinth edge
        for ex_b in range(int(bx + 4), int(bx + bw - 2), 14):
            c.ellipse("mid_architecture", ex_b, gy - 48, 2.0, 1.4, "#D6B076", a=0.72)
        c.ellipse("mid_architecture", bx + 6, gy - 12, 3.8, 3.2, "#38683C")
        c.ellipse("mid_architecture", bx + 6, gy - 13, 2.2, 1.9, "#E24E58")

    # Graceful curved Balinese ceremonial bamboo penjor poles w/ sculpted janur palm tassels!
    for px_p, dir_x in [(394, -1), (562, 1)]:
        c.path(
            "near_street",
            f"M{_r(px_p)},{_r(gy)}Q{_r(px_p + dir_x * 6)},{_r(gy - 92)},{_r(px_p + dir_x * 28)},{_r(gy - 112)}"
            f"L{_r(px_p + dir_x * 26)},{_r(gy - 110)}Q{_r(px_p + dir_x * 4)},{_r(gy - 90)},{_r(px_p + dir_x * 2)},{_r(gy)}Z",
            fill="#C8A85A",
        )
        # Layered hanging janur cream-gold coconut-leaf tassel drape
        tx_p, ty_p = px_p + dir_x * 27, gy - 111
        for jt in range(4):
            c.path(
                "near_street",
                f"M{_r(tx_p)},{_r(ty_p + jt * 6.5)}Q{_r(tx_p + dir_x * 6)},{_r(ty_p + jt * 6.5 + 3)},{_r(tx_p + dir_x * 2)},{_r(ty_p + jt * 6.5 + 10)}"
                f"Q{_r(tx_p - dir_x * 4)},{_r(ty_p + jt * 6.5 + 4)},{_r(tx_p)},{_r(ty_p + jt * 6.5)}Z",
                fill="#FAF0D2" if jt % 2 == 0 else "#E8C464",
            )


def _draw_lotus_pond_boardwalk_and_jungle(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # 1. MIRROR-LIKE DARK EMERALD LOTUS WATER TERRACE spanning entire foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#245C5E", "#0E2B32"))
    # Inverted shimmering reflection of Candi Bentar split gate & glowing lanterns!
    c.rect("ground_surface", 436, gy + 14, 24, 58, "#56524E", a=0.26)
    c.rect("ground_surface", 496, gy + 14, 24, 58, "#56524E", a=0.26)
    for rwy, rww in [(gy + 34, 56), (gy + 48, 72), (gy + 62, 64), (gy + 74, 48)]:
        c.wave_glint("ground_surface", 478, rwy, rww, 1.5, "#B6E8DE", 0.34)
    c.wave_glint("lit_night", 450, gy + 44, 28, 2.0, "#FFE09A", 0.44)
    c.wave_glint("lit_night", 506, gy + 44, 28, 2.0, "#FFE09A", 0.44)
    c.wave_glint("lit_night", 120, gy + 46, 44, 1.8, "#FFD88E", 0.36)
    c.wave_glint("lit_night", 840, gy + 46, 44, 1.8, "#FFD88E", 0.36)

    # 2. ELEVATED WOVEN BAMBOO / TEAK BOARDWALK hovering cleanly across water!
    for px_p in range(44, 940, 96):
        c.rect("ground_surface", px_p, gy + 20, 10, 66, "#3C2B20", rx=1.0)
        c.wave_glint("ground_surface", px_p + 5, gy + 42, 22, 1.4, "#B8E8DC", 0.36)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 24, grad=lin_grad(0, gy, 0, gy + 24, "#B48656", "#745232"))
    c.rect("ground_surface", 0, gy + 23, PLACE_VB_W, 3.8, "#46301E")
    for px in range(0, 960, 26):
        c.rect("ground_surface", px + 1, gy + 1, 24, 21, "#C49664" if (px // 26) % 2 == 0 else "#9C7046", a=0.34)
        c.rect("ground_surface", px + 4 + (px % 5), gy + 7 + (px % 3) * 4, 10, 1.0, "#5E4026", a=0.22)
    # Lush fern tufts hugging low boardwalk railing corners
    for fx_t in (266, 366, 594, 692):
        _monstera_leaf(c, "near_street", fx_t, gy - 1, -118, 0.44, "#2F6640")
        _monstera_leaf(c, "near_street", fx_t, gy - 1, -64, 0.42, "#46804C")

    # Subtle dark koi silhouettes gliding gracefully beneath lotus pond water
    for kx, ky, kcol in [(142, gy + 54, "#DE6E46"), (626, gy + 56, "#F6E8D8"), (828, gy + 50, "#DE6E46")]:
        c.ellipse("ground_surface", kx, ky, 6.2, 2.0, kcol, a=0.64)
        c.poly("ground_surface", [(kx - 6, ky), (kx - 10, ky - 3), (kx - 10, ky + 3)], kcol, a=0.58)
    # 3. FLOATING V-NOTCHED LILY PADS & SCULPTED PINK LOTUS BLOSSOMS (+ companion baby pads!)
    lotuses = [
        (78, gy + 46, 1.05), (176, gy + 64, 0.92), (288, gy + 50, 1.08), (376, gy + 68, 0.96),
        (582, gy + 66, 1.02), (668, gy + 48, 0.95), (784, gy + 64, 1.08), (886, gy + 48, 0.94),
    ]
    for lx, ly, ls in lotuses:
        _lotus_blossom(c, "ground_surface", lx, ly, ls)
        c.ellipse("ground_surface", lx + 18 * ls, ly + 4 * ls, 6.4 * ls, 2.2 * ls, "#2A6444", a=0.86)

    # 4. LUSH SWAYING BAMBOO GROVES W/ LEAF SPRAYS + MONSTERA & BANANA-LEAF FRAME!
    for bx_b, bh, bcol, dir_x in [(12, 156, "#2D5E38", 1), (22, 142, "#467C46", 1), (944, 152, "#2D5E38", -1), (934, 138, "#467C46", -1)]:
        c.rect("near_street", bx_b, gy - bh, 4.4, bh, bcol, rx=1.2)
        for ny in range(int(gy - bh + 18), int(gy - 8), 22):
            c.rect("near_street", bx_b - 0.6, ny, 5.6, 1.5, "#1E4226")
        for ly_b in (gy - bh + 24, gy - bh + 56, gy - bh + 88):
            for lf in range(3):
                ox = dir_x * (6 + lf * 5.0)
                oy = -5 + lf * 4.5
                c.path(
                    "near_street",
                    f"M{_r(bx_b + 2)},{_r(ly_b)}Q{_r(bx_b + ox)},{_r(ly_b + oy - 4)},{_r(bx_b + ox * 1.9)},{_r(ly_b + oy + 2)}"
                    f"Q{_r(bx_b + ox)},{_r(ly_b + oy + 1)},{_r(bx_b + 2)},{_r(ly_b)}Z",
                    fill="#5C9452" if lf % 2 == 0 else "#3A6E40",
                )
    # Sculpted low bamboo handrail posts framing temple walkway center
    for rx0, rx1 in [(208, 412), (544, 748)]:
        c.rect("near_street", rx0, gy - 16, rx1 - rx0, 2.6, "#8C6B42")
        for px_r in range(rx0, rx1 + 1, 34):
            c.rect("near_street", px_r - 1.8, gy - 20, 3.6, 20, "#6E5030", rx=0.6)
    # Sculpted Monstera & banana-leaf sprays framing far left/right corners!
    for bx_f, by_f, angs in [(4, gy - 12, [-62, -32, -8, 18]), (956, gy - 12, [-118, -148, -172, 162])]:
        for i, ang in enumerate(angs):
            _monstera_leaf(c, "near_street", bx_f, by_f, ang, 1.08 - i * 0.08, ["#1F4A32", "#2F6640", "#42824E", "#5A9858"][i])
    # Sculpted tropical leaf clusters tucked behind pavilions
    for bx_c, side in [(216, 1), (744, -1)]:
        _monstera_leaf(c, "near_street", bx_c, gy, -110 if side > 0 else -70, 0.92, "#2E623C")
        _monstera_leaf(c, "near_street", bx_c, gy, -75 if side > 0 else -105, 0.85, "#4A8450")
        _monstera_leaf(c, "near_street", bx_c, gy, -140 if side > 0 else -40, 0.78, "#224B30")
        # White & gold frangipani (kamboja) blossoms!
        c.ellipse("near_street", bx_c + side * 6, gy - 22, 3.2, 3.2, "#FAF4EC")
        c.ellipse("near_street", bx_c + side * 6, gy - 22, 1.3, 1.3, "#F2C446")

    # 5. Glowing tropical fireflies hovering over pond & terraces (clear of characters' faces!)
    fireflies = [
        (82, gy + 42), (168, gy + 28), (272, gy - 26), (344, gy - 38), (378, gy + 54),
        (572, gy - 34), (618, gy + 48), (684, gy - 22), (754, gy + 52), (866, gy + 36),
        (308, gy + 44), (642, gy - 46), (428, gy - 58), (528, gy - 52),
    ]
    for fx_f, fy_f in fireflies:
        c.glow_halo(fx_f, fy_f, 7.5, "#FFF4B2", "#B8E858", 0.72)
        c.ellipse("lit_night", fx_f, fy_f, 1.5, 1.5, "#FFFCE0", a=0.98)


def build_ubud() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="id/bali/ubud",
        name="Ubud",
        subtitle="Bali Highlands · Candi Bentar Gate, Mount Agung, Rice Terraces, Lotus Pond & Bamboo",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_terraces(c)
    _draw_candi_bentar_and_bales(c)
    _draw_lotus_pond_boardwalk_and_jungle(c)
    return c.to_scene_dict()
