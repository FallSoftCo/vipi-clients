"""#202 Nepal · Kathmandu — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Boudhanath Stupa & Durbar Square Newari Lane:
  - High-altitude Himalayan twilight sky shifting indigo -> rose -> apricot
    alpenglow with crescent moon, cirrus streaks & Random(20202) starfield
  - Snow-capped Langtang / Ganesh Himal ridges glowing warm peach on sunlit
    west faces and cool glacier-indigo on shaded east flanks
  - Centerpiece BOUDHANATH STUPA:
      • Three-tiered whitewashed stepped mandala plinth lined with prayer
        wheel alcoves & marigold garlands
      • Luminous white hemisphere dome with cascading saffron lotus-petal
        swags
      • Golden harmika painted with Buddha Wisdom Eyes, third-eye urna &
        Nepali numeral '1' (ek) nose
      • 13-stepped golden spire (bhumis), gilded lotus umbrella & pinnacle
      • Four sweeping closed-ribbon cables hung with blue/white/red/green/
        yellow (lung-ta) prayer flags
  - Flanking Newari terracotta brick townhouses with tiered clay-tile pagoda
    eaves, angled carved tundal struts, latticework ankhi jhya windows,
    butter-lamp offering shelves, singing-bowl & thangka shopfronts
  - Brick-and-flagstone kora circumambulation plaza dusted with marigold
    petals and warm butter-lamp pools
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas

FLAG_COLORS = ("#2B6CB0", "#F7F3EA", "#C93B36", "#2E7D54", "#E5B230")


def _newari_house(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool
) -> None:
    gy = c.ground_y
    # Warm kiln-fired Newari dachi appa terracotta brick facade
    wa, wb = ("#B6543E", "#7E3528") if is_left else ("#A9503B", "#743025")
    c.rect("mid_architecture", x, top_y + 18, w, gy - top_y - 18, grad=lin_grad(x, top_y + 18, x, gy, wa, wb))
    # Crisp horizontal brick relief courses & staggered vertical joints
    for ry in range(int(top_y + 24), int(gy - 46), 7):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.85, "#5A241C", a=0.30)
        off = 8 if (ry // 7) % 2 == 0 else 0
        for rx_b in range(int(x + 6 + off), int(x + w - 6), 20):
            c.rect("mid_architecture", rx_b, ry, 0.75, 6.8, "#5A241C", a=0.22)
    # Tiered pagoda jhingati clay-tile roof + carved overhanging eaves
    roof_col_l, roof_col_r = "#4B3834", "#2E211F"
    c.poly("mid_architecture", [(x - 16, top_y + 24), (x + 12, top_y - 2), (x + w - 12, top_y - 2), (x + w + 16, top_y + 24)], roof_col_l)
    c.poly("mid_architecture", [(x + w * 0.5, top_y - 2), (x + w - 12, top_y - 2), (x + w + 16, top_y + 24), (x + w * 0.5, top_y + 24)], roof_col_r, a=0.68)
    # Clay tile ridge courses & scalloped drip tiles along roof edge
    for tr_i in range(4):
        ty_r = top_y + 3 + tr_i * 5.2
        spread = (tr_i + 1) * 5.8
        c.rect("mid_architecture", x + 8 - spread * 0.7, ty_r, w - 16 + spread * 1.4, 1.1, "#2A1D1B", a=0.45)
    for sx_t in range(int(x - 14), int(x + w + 15), 9):
        c.ellipse("mid_architecture", sx_t, top_y + 24, 3.6, 2.0, "#6E5248" if sx_t < x + w * 0.5 else "#3E2C28")
    # Decorative golden gajur ridge finial at pagoda crest
    fx_g = x + w * 0.5
    c.rect("mid_architecture", x + 10, top_y - 5.2, w - 20, 3.6, "#8D6846")
    c.poly("mid_architecture", [(fx_g - 5, top_y - 5), (fx_g, top_y - 16), (fx_g + 5, top_y - 5)], "#E5B44A")
    c.ellipse("mid_architecture", fx_g, top_y - 12, 3.2, 2.0, "#F7D47A")
    # Angled dark-walnut tundal carved wooden roof struts under eaves
    for st_x in range(int(x + 12), int(x + w - 8), 26):
        c.poly("mid_architecture", [(st_x, top_y + 35), (st_x + 4, top_y + 35), (st_x - 3 if is_left else st_x + 7, top_y + 22), (st_x - 7 if is_left else st_x + 3, top_y + 22)], "#3B241A")
    # Middle cornice molding separating upper ankhi jhya lattice level
    c.rect("mid_architecture", x - 6, top_y + 68, w + 12, 5.2, "#462A20")
    for md_x in range(int(x), int(x + w), 11):
        c.rect("mid_architecture", md_x, top_y + 73, 5.5, 2.4, "#2B1812", a=0.72)
    # Upper triple carved Newari lattice windows (ankhi jhya)
    for ci in range(3):
        wx = x + 14 + ci * ((w - 28 - 34) / 2.0)
        wy = top_y + 36
        # Deep carved wooden surround & stepped cornice lintel
        c.rect("mid_architecture", wx - 3.5, wy - 3.5, 41, 31, "#3A2218")
        c.rect("mid_architecture", wx - 5.5, wy - 5.8, 45, 3.2, "#543222")
        c.rect("mid_architecture", wx + 1, wy + 1, 32, 23, "#211819")
        c.rect("lit_night", wx + 2.5, wy + 2.5, 29, 20, "#FFCB70" if (ci + int(x)) % 2 == 0 else "#FFE098", a=0.76)
        # Fine carved diamond/grid wood lattice over warm glow
        for lx_g in (wx + 9, wx + 17, wx + 25):
            c.rect("mid_architecture", lx_g, wy + 1, 1.4, 23, "#3A2218")
            c.rect("lit_night", lx_g, wy + 1, 1.4, 23, "#331D15", a=0.82)
        for ly_g in (wy + 8, wy + 15.5):
            c.rect("mid_architecture", wx + 1, ly_g, 32, 1.3, "#3A2218")
            c.rect("lit_night", wx + 1, ly_g, 32, 1.3, "#331D15", a=0.78)
        # Tiny marigold flower swag beneath window sill
        for mf in range(5):
            c.ellipse("mid_architecture", wx + 4 + mf * 6.5, wy + 28, 2.2, 1.8, "#F29C2E" if mf % 2 == 0 else "#DE6B26")
    # Secondary timber bay / balcony strip with hanging khata & prayer scroll
    by2 = top_y + 78
    if by2 + 24 < gy - 50:
        for ci in (0, 2):
            wx = x + 14 + ci * ((w - 28 - 34) / 2.0)
            c.rect("mid_architecture", wx - 2.5, by2 - 2.5, 39, 27, "#3A2218")
            c.rect("mid_architecture", wx + 1, by2 + 1, 32, 20, "#211819")
            c.rect("lit_night", wx + 2.5, by2 + 2.5, 29, 17, "#FFD888", a=0.74)
            c.rect("mid_architecture", wx + 16.2, by2 + 1, 1.5, 20, "#3A2218")
            c.rect("lit_night", wx + 16.2, by2 + 1, 1.5, 20, "#331D15", a=0.82)
        # Hanging crimson/gold Tibetan shop banner centered between windows
        bn_x = x + w * 0.5 - 10
        c.rect("mid_architecture", bn_x, by2 - 1, 20, 26, "#8F2522")
        c.rect("mid_architecture", bn_x + 2, by2 + 1, 16, 22, "#B4352E")
        c.rect("mid_architecture", bn_x + 4, by2 + 5, 12, 2.0, "#F0C552")
        c.ellipse("mid_architecture", bn_x + 10, by2 + 13.5, 4.2, 4.2, "#EAB844")
        c.ellipse("mid_architecture", bn_x + 10, by2 + 13.5, 2.2, 2.2, "#8F2522")
    # Ground-floor carved colonnade & singing-bowl / thangka shopfront
    c.rect("mid_architecture", x + 8, gy - 46, w - 16, 46, "#221819")
    c.rect("lit_night", x + 12, gy - 42, w - 24, 38, "#F8BE68", a=0.68)
    # Interior hanging brass lamps & thangka/singing-bowl display silhouettes
    for pi_l in (x + w * 0.28, x + w * 0.50, x + w * 0.72):
        c.rect("lit_night", pi_l - 0.5, gy - 42, 1.0, 9.0, "#3E241C", a=0.72)
        c.ellipse("lit_night", pi_l, gy - 32, 2.5, 2.0, "#FFF4C8", a=0.92)
    c.rect("lit_night", x + 16, gy - 16, w - 32, 12, "#5E3422", a=0.58)
    for bi_s in range(5):
        bx_b = x + 24 + bi_s * ((w - 52) / 4.0)
        c.ellipse("lit_night", bx_b, gy - 19, 4.4, 2.4, "#F0C24A", a=0.82)
        c.ellipse("lit_night", bx_b, gy - 20, 3.0, 1.2, "#9A6624", a=0.62)
    # Carved wooden shop pillars + saffron/crimson scalloped fabric valance
    c.rect("mid_architecture", x + 6, gy - 40, w - 12, 3.2, "#241614", a=0.35)
    c.scalloped_awning("mid_architecture", x + 4, gy - 47, w - 8, 8.2, 6, "#A62D29" if is_left else "#D4882A", "#F6D98B", "#261614")
    for px_c in (x + 12, x + w * 0.36, x + w * 0.64, x + w - 16):
        c.rect("mid_architecture", px_c, gy - 41, 4.0, 41, "#3B2218")
        c.rect("mid_architecture", px_c - 1.2, gy - 41, 6.4, 3.4, "#543222")
        c.rect("mid_architecture", px_c - 1.0, gy - 4, 6.0, 4, "#6C6058")
    # Foreground Newari stone plinth, glowing butter-lamp rack & copper gagri jugs
    rk_x = x + (w - 52 if is_left else 14)
    c.rect("near_street", rk_x, gy - 11, 38, 3.2, "#3E261C")
    c.rect("near_street", rk_x + 3, gy - 8, 2.2, 8, "#2C1B14")
    c.rect("near_street", rk_x + 32.8, gy - 8, 2.2, 8, "#2C1B14")
    for di_l in range(6):
        lx_d = rk_x + 4 + di_l * 6.0
        c.rect("near_street", lx_d - 1.8, gy - 13.5, 3.6, 2.5, "#C99632")
        c.ellipse("lit_night", lx_d, gy - 15.2, 1.3, 2.0, "#FFF4BA", a=0.95)
        c.ellipse("lit_night", lx_d, gy - 15.2, 2.8, 3.4, "#FFB43B", a=0.36)
    jx = x + (18 if is_left else w - 22)
    c.ellipse("near_street", jx, gy - 6.5, 5.2, 6.5, "#B86634")
    c.ellipse("near_street", jx - 1.4, gy - 8, 1.8, 2.8, "#E89A5C", a=0.68)
    c.rect("near_street", jx - 2.6, gy - 14.5, 5.2, 3.0, "#A45528")
    # Marigold garland urn on corner edge
    ux_m = x + (w - 14 if is_left else 58)
    c.rect("near_street", ux_m - 4.5, gy - 8.5, 9.0, 8.5, "#A44830")
    c.ellipse("near_street", ux_m, gy - 11.5, 6.2, 4.4, "#2F6638")
    for mg in (-3, 0, 3):
        c.ellipse("near_street", ux_m + mg, gy - 13.2 + abs(mg) * 0.3, 2.0, 1.8, "#F29C2E")


def _prayer_flag_strand(
    c: PlaceSceneCanvas, x0: float, y0: float, x1: float, y1: float, sag: float, count: int
) -> None:
    mx = (x0 + x1) * 0.5
    cy = (y0 + y1) * 0.5 + sag
    # Thin closed ribbon cord (zero open filled crescents!)
    c.path(
        "mid_landmark",
        f"M{_r(x0)},{_r(y0)}Q{_r(mx)},{_r(cy)},{_r(x1)},{_r(y1)}L{_r(x1)},{_r(y1 + 1.1)}Q{_r(mx)},{_r(cy + 1.1)},{_r(x0)},{_r(y0 + 1.1)}Z",
        "#423836",
        a=0.72,
    )
    for i in range(count):
        t = (i + 0.6) / (count + 0.2)
        it = 1.0 - t
        px = it * it * x0 + 2 * it * t * mx + t * t * x1
        py = it * it * y0 + 2 * it * t * cy + t * t * y1
        # Tiny dangling square/rectangular lung-ta flag
        dx = 2 * it * (mx - x0) + 2 * t * (x1 - mx)
        dy = 2 * it * (cy - y0) + 2 * t * (y1 - cy)
        norm = math.hypot(dx, dy) or 1.0
        ux, uy = dx / norm, dy / norm
        col = FLAG_COLORS[i % 5]
        fw, fh = 6.2, 7.6
        c.poly(
            "mid_landmark",
            [
                (px - ux * fw * 0.5, py + 0.8 - uy * fw * 0.5),
                (px + ux * fw * 0.5, py + 0.8 + uy * fw * 0.5),
                (px + ux * fw * 0.5 - 0.5, py + fh + uy * fw * 0.5),
                (px - ux * fw * 0.5 - 0.5, py + fh - uy * fw * 0.5),
            ],
            col,
            a=0.92,
        )


def _draw_boudhanath_stupa(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    # Three-tiered whitewashed stepped mandala base plinth
    tiers = [
        (246, gy - 22, 22),
        (210, gy - 38, 16),
        (172, gy - 50, 12),
    ]
    for tw, ty, th in tiers:
        x0 = cx - tw * 0.5
        c.rect("mid_landmark", x0, ty, tw, th, grad=lin_grad(x0, ty, x0 + tw, ty, "#F8F3E8", "#C8C8D4"))
        c.rect("mid_landmark", x0 - 2, ty, tw + 4, 2.4, "#ECE4D6")
        c.rect("mid_landmark", x0, ty + th - 2.6, tw, 2.6, "#9A9AA8", a=0.45)
    # Recessed brass/crimson prayer-wheel alcoves along lowest kora wall!
    for wi in range(13):
        wx = cx - 112 + wi * 18.6
        c.rect("mid_landmark", wx - 5.2, gy - 17, 10.4, 12, "#462A24")
        c.rect("mid_landmark", wx - 3.6, gy - 15.2, 7.2, 8.6, "#D69E36")
        c.rect("mid_landmark", wx - 1.2, gy - 15.2, 2.4, 8.6, "#F4CA60", a=0.72)
        c.rect("mid_landmark", wx - 3.6, gy - 11.4, 7.2, 1.1, "#7B4E1E", a=0.65)
    # Saffron lotus-petal draped garland edge around middle terrace
    for mi in range(17):
        mx_g = cx - 98 + mi * 12.2
        c.ellipse("mid_landmark", mx_g, gy - 36.2, 5.4, 2.6, "#E8962E" if mi % 2 == 0 else "#C94630", a=0.88)
    # Luminous whitewashed Boudhanath hemisphere dome (pure cubic Beziers for Android+iOS parity!)
    dome_y = gy - 50
    dw, dh = 78.0, 68.0
    k = 0.5522847498
    c.path(
        "mid_landmark",
        f"M{_r(cx - dw)},{_r(dome_y)}C{_r(cx - dw)},{_r(dome_y - dh * k)},{_r(cx - dw * k)},{_r(dome_y - dh)},{_r(cx)},{_r(dome_y - dh)}C{_r(cx + dw * k)},{_r(dome_y - dh)},{_r(cx + dw)},{_r(dome_y - dh * k)},{_r(cx + dw)},{_r(dome_y)}Z",
        grad=rad_grad(cx - 28, dome_y - 40, 108, "#FFFDF8", "#BCC3D6"),
    )
    # Cool shaded east crescent on whitewashed dome for rich sculptural volume
    c.path(
        "mid_landmark",
        f"M{_r(cx + 8)},{_r(dome_y - dh + 0.6)}C{_r(cx + dw * 0.62)},{_r(dome_y - dh + 2)},{_r(cx + dw)},{_r(dome_y - dh * k)},{_r(cx + dw)},{_r(dome_y)}L{_r(cx + 36)},{_r(dome_y)}C{_r(cx + 42)},{_r(dome_y - dh * 0.56)},{_r(cx + 26)},{_r(dome_y - dh + 6)},{_r(cx + 8)},{_r(dome_y - dh + 0.6)}Z",
        "#9EA8C2",
        a=0.34,
    )
    # Subtle soft shadow band beneath the golden harmika plinth
    c.ellipse("mid_landmark", cx, dome_y - dh + 2.5, 24, 3.6, "#7B8298", a=0.36)
    # Signature scalloped saffron lotus-petal washes cascading down the white dome!
    for si in range(9):
        sx_d = cx - 64 + si * 16.0
        dist = abs(sx_d - cx) / 76.0
        top_s = dome_y - 52 * math.sqrt(max(0.05, 1.0 - dist * dist * 0.72))
        c.path(
            "mid_landmark",
            f"M{_r(sx_d - 8.2)},{_r(top_s)}Q{_r(sx_d)},{_r(top_s + 26)},{_r(sx_d + 8.2)},{_r(top_s)}L{_r(sx_d + 7.2)},{_r(top_s - 4)}L{_r(sx_d - 7.2)},{_r(top_s - 4)}Z",
            "#EEB946",
            a=0.52,
        )
        c.ellipse("mid_landmark", sx_d, top_s + 13.5, 4.0, 2.2, "#DE8D24", a=0.46)
    # Tiny saffron crown wash ring hugging the top shoulder of the dome
    c.path(
        "mid_landmark",
        f"M{_r(cx - 28)},{_r(dome_y - dh + 8)}Q{_r(cx)},{_r(dome_y - dh + 18)},{_r(cx + 28)},{_r(dome_y - dh + 8)}L{_r(cx + 22)},{_r(dome_y - dh + 1)}L{_r(cx - 22)},{_r(dome_y - dh + 1)}Z",
        "#F2BE48",
        a=0.48,
    )
    # Golden Harmika (square tower with Buddha Wisdom Eyes!)
    hy = dome_y - 68
    c.rect("mid_landmark", cx - 22, hy - 22, 44, 24, grad=lin_grad(cx - 22, hy - 22, cx + 22, hy - 22, "#F6C956", "#BE8626"))
    c.rect("mid_landmark", cx - 24, hy - 25, 48, 4.2, "#FBE086")
    c.rect("mid_landmark", cx - 24, hy - 21.2, 48, 1.6, "#8B5218")
    # Crisp white eye-band panel + iconic Wisdom Eyes, urna & Nepali '1' (ek) nose
    c.rect("mid_landmark", cx - 19, hy - 19, 38, 18, "#FAF4E4")
    for side in (-1, 1):
        ex = cx + side * 9.5
        ey = hy - 11.2
        c.path("mid_landmark", f"M{_r(ex - 6.8)},{_r(ey)}Q{_r(ex)},{_r(ey - 4.4)},{_r(ex + 6.8)},{_r(ey)}Q{_r(ex)},{_r(ey + 3.8)},{_r(ex - 6.8)},{_r(ey)}Z", "#1E1920")
        c.ellipse("mid_landmark", ex, ey, 3.2, 2.5, "#F9F5EB")
        c.ellipse("mid_landmark", ex, ey, 2.0, 2.0, "#2B4C7E")
        c.ellipse("mid_landmark", ex, ey, 0.9, 0.9, "#151218")
        # Gentle eyebrow arc above eye
        c.path("mid_landmark", f"M{_r(ex - 7.6)},{_r(ey - 4.2)}Q{_r(ex)},{_r(ey - 7.4)},{_r(ex + 7.6)},{_r(ey - 4.2)}L{_r(ex + 7.2)},{_r(ey - 3.0)}Q{_r(ex)},{_r(ey - 5.9)},{_r(ex - 7.2)},{_r(ey - 3.0)}Z", "#1E1920")
    # Crimson third-eye urna + curled Nepali '1' nose
    c.ellipse("mid_landmark", cx, hy - 16.0, 2.0, 2.0, "#C42E2B")
    c.ellipse("mid_landmark", cx, hy - 16.0, 0.8, 0.8, "#F8D86A")
    c.path("mid_landmark", f"M{cx - 2.6},{hy - 8.2}Q{cx},{hy - 11.4},{cx + 2.6},{hy - 8.2}Q{cx + 3.6},{hy - 4.2},{cx},{hy - 2.8}Q{cx - 2.4},{hy - 2.6},{cx - 2.0},{hy - 4.8}L{cx - 0.6},{hy - 4.6}Q{cx - 0.8},{hy - 3.8},{cx},{hy - 4.0}Q{cx + 1.8},{hy - 4.8},{cx + 1.2},{hy - 7.8}Q{cx},{hy - 9.4},{cx - 1.4},{hy - 7.8}Z", "#1E1920")
    # Crimson lotus neck & 13-stepped golden spire (bhumis)
    sy_base = hy - 25
    c.rect("mid_landmark", cx - 19, sy_base - 4, 38, 4.2, "#9F2825")
    for st in range(13):
        frac = st / 12.0
        sw = 34 * (1.0 - frac * 0.64)
        sy_s = sy_base - 6.8 - st * 2.9
        c.rect("mid_landmark", cx - sw * 0.5, sy_s, sw, 2.4, "#F7CD5A" if st % 2 == 0 else "#CE9128")
        c.rect("mid_landmark", cx - sw * 0.5, sy_s + 2.1, sw, 0.7, "#7A4C16", a=0.55)
    # Gilded lotus parasol (chattra) & pinnacle finial
    top_p = sy_base - 6.8 - 13 * 2.9
    c.poly("mid_landmark", [(cx - 10, top_p + 1), (cx, top_p - 6.5), (cx + 10, top_p + 1)], "#F9DC7B")
    c.rect("mid_landmark", cx - 1.3, top_p - 16, 2.6, 11, "#F4C64A")
    c.ellipse("mid_landmark", cx, top_p - 16, 3.0, 2.6, "#FFF2B2")
    # Soft warm golden night halo behind Boudhanath Wisdom Eyes & spire
    c.glow_halo(cx, hy - 14, 46, "#FFE294", "#D87E28", 0.24)
    # Four iconic sweeping prayer-flag garlands radiating from golden spire neck
    _prayer_flag_strand(c, cx - 12, sy_base - 18, 198, gy - 62, 26, 22)
    _prayer_flag_strand(c, cx + 12, sy_base - 18, 762, gy - 62, 26, 22)
    _prayer_flag_strand(c, cx - 14, sy_base - 12, 240, gy - 12, 18, 20)
    _prayer_flag_strand(c, cx + 14, sy_base - 12, 720, gy - 12, 18, 20)


def _draw_sky_and_kathmandu(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # High-altitude Himalayan twilight sky (deep indigo -> rose -> warm apricot alpenglow)
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#182452", "#F3A374", 0.0, 0.96))
    c.rect("sky_haze", 0, 48, PLACE_VB_W, 150, grad=lin_grad(0, 48, 0, 198, "#8A628C", "#FFE4BD", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 116, 158, 158, grad=rad_grad(480, 116, 158, "#FFF5DC", "#EA8C66", 0.34, 0.0))
    c.cirrus_streak(180, 24, 210, 2.8, "#FCE2D0", 0.28)
    c.cirrus_streak(765, 20, 200, 2.8, "#E0D6EE", 0.26)
    c.cumulus_bank(218, 52, 150, 12, "#463D6B", "#B07A96", "#FFE4C4", a=0.36, seed=202)
    c.cumulus_bank(748, 48, 156, 12, "#403664", "#A46F8D", "#FADBC0", a=0.36, seed=91)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(20202)
    for i in range(68):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 58)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.92))

    # Organic snow-capped Langtang / Ganesh Himal massif (multi-ridge silhouettes, zero harsh cones!)
    c.path(
        "far_horizon",
        f"M160,{gy}L196,{gy - 58}L232,{gy - 78}L264,{gy - 62}L306,{gy - 104}L344,{gy - 74}L384,{gy - 92}L428,{gy - 66}L480,{gy - 82}L532,{gy - 64}L576,{gy - 98}L618,{gy - 70}L664,{gy - 108}L708,{gy - 76}L748,{gy - 88}L796,{gy - 46}L800,{gy}Z",
        "#687498",
        a=0.92,
    )
    # Sunlit west snow flanks & glacier shadow ridges sculpted along main peaks
    ridge_facets = [
        (306, gy - 104, 242, gy - 42, 314, gy - 48, 344, gy - 74),
        (384, gy - 92, 344, gy - 54, 392, gy - 48, 428, gy - 66),
        (576, gy - 98, 532, gy - 52, 584, gy - 46, 618, gy - 70),
        (664, gy - 108, 614, gy - 50, 672, gy - 46, 708, gy - 76),
    ]
    for px, py, lx, ly, mx_f, my_f, rx, ry in ridge_facets:
        c.poly("far_horizon", [(lx, ly), (px, py), (mx_f, my_f)], "#FAF1E2", a=0.88)
        c.poly("far_horizon", [(px, py), (rx, ry), (mx_f, my_f)], "#8FA0C0", a=0.58)
        c.poly("far_horizon", [(px, py), (lx + (px - lx) * 0.45, ly + (py - ly) * 0.45), (px - 6, py + 26)], "#FFF9EF", a=0.92)
    # Soft Kathmandu Valley atmospheric mist band & terraced dark hills
    c.rect("far_horizon", 160, gy - 46, 640, 46, grad=lin_grad(160, gy - 46, 160, gy, "#C9A6B2", "#4E4D6E", 0.0, 0.60))
    c.path("far_horizon", f"M160,{gy}Q268,{gy - 52},365,{gy - 26}Q480,{gy - 46},598,{gy - 28}Q704,{gy - 54},800,{gy}Z", "#4A4766")
    # Distant silhouette tiered rooftops along Kathmandu bowl ridge
    for hx_d, hw_d, hh_d in [(208, 30, 32), (244, 26, 26), (280, 34, 38), (646, 34, 36), (684, 28, 28), (718, 32, 34)]:
        c.rect("far_horizon", hx_d, gy - hh_d, hw_d, hh_d, "#6E3A32", a=0.72)
        c.poly("far_horizon", [(hx_d - 4, gy - hh_d + 2), (hx_d + hw_d * 0.5, gy - hh_d - 8), (hx_d + hw_d + 4, gy - hh_d + 2)], "#3E2C30", a=0.82)
        c.rect("lit_night", hx_d + hw_d * 0.3, gy - hh_d + 8, 6.0, 4.0, "#FFD880", a=0.58)
        c.rect("lit_night", hx_d + hw_d * 0.62, gy - hh_d + 8, 5.5, 4.0, "#FFD880", a=0.52)

    # Flanking Newari brick townhouses (strictly clear of central stupa silhouette)
    _newari_house(c, 6, 192, 92, True)
    _newari_house(c, 762, 192, 92, False)

    # Centerpiece Boudhanath Stupa & prayer-flag garlands!
    _draw_boudhanath_stupa(c, 480.0, gy)

    # Subtle tall vertical darchog prayer-flag poles flanking kora entrance
    for dx_p in (224, 736):
        c.rect("near_street", dx_p - 1.6, gy - 84, 3.2, 84, "#5E4836")
        c.rect("near_street", dx_p + 1.6, gy - 80, 12.0, 52.0, "#F5EFE2", a=0.84)
        for fi_v in range(10):
            c.rect("near_street", dx_p + 2.4, gy - 78 + fi_v * 5.0, 9.6, 1.3, FLAG_COLORS[fi_v % 5], a=0.68)
        c.ellipse("near_street", dx_p, gy - 86, 2.8, 3.6, "#E5B448")

    # Ornate bronze incense burner urns flanking stupa plinth w/ soft drifting gouache smoke
    for ix_u in (306, 654):
        c.rect("near_street", ix_u - 10, gy - 10, 20, 10, "#5E5650")
        c.ellipse("near_street", ix_u, gy - 14, 11.5, 6.2, "#46362E")
        c.ellipse("near_street", ix_u, gy - 16.5, 9.0, 3.0, "#9E6C34")
        c.ellipse("near_street", ix_u, gy - 17.2, 4.8, 1.4, "#F29834", a=0.88)
        c.ellipse("lit_night", ix_u, gy - 17.5, 3.6, 1.6, "#FFE6A0", a=0.90)
        for sm_i in range(4):
            sx_m = ix_u + math.sin(sm_i * 1.4) * 3.8
            sy_m = gy - 24 - sm_i * 6.5
            c.ellipse("near_street", sx_m, sy_m, 4.5 + sm_i * 1.4, 2.4 + sm_i * 0.6, "#EFE7DC", a=0.22 - sm_i * 0.04)

    # Warm brass standing temple butter-lamp lanterns along kora courtyard
    for lx_t in (266, 344, 616, 694):
        c.rect("near_street", lx_t - 3.0, gy - 4, 6.0, 4, "#4A3A30")
        c.rect("near_street", lx_t - 1.5, gy - 34, 3.0, 30, "#5B3E28")
        c.rect("near_street", lx_t - 4.8, gy - 38.5, 9.6, 2.0, "#D49B36")
        c.poly("near_street", [(lx_t - 5.2, gy - 38.5), (lx_t, gy - 44), (lx_t + 5.2, gy - 38.5)], "#C98D2C")
        c.ellipse("lit_night", lx_t, gy - 35.5, 3.2, 3.2, "#FFF4C2", a=0.94)
        c.glow_halo(lx_t, gy - 35.5, 13, "#FFD87A", "#E28426", 0.30)

    # Brick-edged grey slate kora circumambulation courtyard!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E9286", "#6D625A"))
    # Terracotta Newari running-bond brick border edging plaza
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 5.2, "#A04E3A", a=0.92)
    for bx_k in range(0, int(PLACE_VB_W), 16):
        c.rect("ground_surface", bx_k, gy, 1.3, 5.2, "#5E2B20", a=0.50)
    # Stone courtyard courses & staggered joints
    for ry in (gy + 15, gy + 31, gy + 50, gy + 70):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.3, "#4A423C", a=0.40)
    for r_idx, (ry0, ry1) in enumerate([(gy + 5, gy + 15), (gy + 15, gy + 31), (gy + 31, gy + 50), (gy + 50, gy + 70), (gy + 70, gy + 88)]):
        off_s = (r_idx % 2) * 26
        for sx_f in range(off_s, int(PLACE_VB_W), 52):
            c.rect("ground_surface", sx_f, ry0, 1.2, ry1 - ry0, "#4A423C", a=0.28)
    rng = random.Random(202)
    for gi in range(620):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 6, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F2E6D6" if gi % 2 else "#38302C", a=0.24)
    # Scattered golden & orange marigold offering petals across stone courtyard
    for _ in range(64):
        c.ellipse("ground_surface", rng.uniform(28, 932), rng.uniform(gy + 4, gy + 54), 2.0, 1.15, "#F29C2E" if rng.random() < 0.65 else "#D65A28", a=0.78)
    for lx_p in (100, 266, 344, 480, 616, 694, 860):
        c.ellipse("ground_surface", lx_p, gy + 20, 48, 12, grad=rad_grad(lx_p, gy + 20, 48, "#FFD680", "#6D625A", 0.24, 0.0))


def build_kathmandu() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "np/kathmandu",
        "Kathmandu",
        "Boudhanath Stupa · Himalayas · Newari Brick · Prayer Flags",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_kathmandu(c)
    return c.to_scene_dict()
