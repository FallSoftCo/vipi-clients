"""#023 South Congress Avenue ("SoCo"), Austin, Texas — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x iconic 1950s South Congress Ave editorial craft:
  - Straight-north Capitol vista framed cleanly on axis by the rose-granite TEXAS STATE CAPITOL
    dome & distant Austin skyline rising in copper-coral Texas dusk haze w/ double shafts,
    3-bank cumulus, cirrus streaks, quadratic-Bezier crescent moon & 18 stars!
  - Left: Cream limestone & red-brick SoCo BOOT & MUSIC SHOP (80+ masonry/limewash flecks,
    dentil cornice, sculpted retro turquoise-and-coral COWBOY BOOT rooftop neon sign w/ stitch
    scroll & pull-tabs, iconic green-wall heart-gesture coffee corner, arched upper windows w/
    sheen & muntins, striped awning w/ drop shadow, backlit cowboy-boot & guitar display bays
    crisp day & night)!
  - Right: Mid-century sage-mint CONTINENTAL CLUB / HOTEL SAN JOSÉ (90+ stucco flecks, cedar
    louver breeze-screen, cantilevered retro vertical neon MARQUEE blade sign w/ chasing bulbs
    & tiny glowing guitar crest, teal striped awning & backlit vinyl/bar bays crisp day & night)!
  - Sculpted towering TEXAS FAN PALMS framing the open vista, symmetric Edison patio festoons,
    double-globe boulevard lamps w/ conical Blue-Hour glow pools, gleaming silver AIRSTREAM
    TACO TRAILER, limestone planters w/ prickly-pear & agave rosettes, café bistro table &
    retro TURQUOISE 1950s PICKUP parked cleanly at the diagonal SoCo asphalt curb w/ whitewalls
    & headlight cone above sun-bleached terrazzo sidewalk & perspective crosswalk!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _fan_palm(c: PlaceSceneCanvas, bx: float, gy: float, h: float, seed: int = 1) -> None:
    """Graceful curving Texas Mexican fan palm with feathered arched fronds."""
    sway = 6.0 if seed % 2 == 0 else -5.0
    tx, ty = bx + sway, gy - h
    # Tapered ringed trunk
    c.path("near_street", f"M{_r(bx - 4.2)},{_r(gy + 2)}Q{_r(bx + sway * 0.4 - 2.6)},{_r(gy - h * 0.5)},{_r(tx - 2.0)},{_r(ty)}L{_r(tx + 2.0)},{_r(ty)}Q{_r(bx + sway * 0.4 + 2.6)},{_r(gy - h * 0.5)},{_r(bx + 4.4)},{_r(gy + 2)}Z", fill="#6E5442")
    for ri in range(8):
        f = 0.14 + ri * 0.10
        rx_r = bx + sway * 0.4 * f * 1.4
        ry_r = gy - h * f
        c.rect("near_street", rx_r - 2.6, ry_r, 5.2, 1.3, "#4A3628", a=0.55)
    # 7 arched palm fronds radiating softly (deep shadow + sunlit olive tips!)
    for dx_f, dy_f, col in [
        (-28, -4, "#2A523B"), (-24, -18, "#3B6A45"), (-10, -26, "#4F804E"),
        (0, -28, "#6E9852"), (12, -25, "#4A7A4B"), (24, -16, "#346040"), (28, -2, "#244734"),
    ]:
        c.path("near_street", f"M{_r(tx)},{_r(ty + 1)}Q{_r(tx + dx_f * 0.55)},{_r(ty + dy_f - 10)},{_r(tx + dx_f)},{_r(ty + dy_f)}Q{_r(tx + dx_f * 0.5)},{_r(ty + dy_f * 0.5 + 4)},{_r(tx)},{_r(ty + 2)}Z", fill=col)


def _draw_sky_and_capitol_vista(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 20, PLACE_VB_W, 186, grad=lin_grad(0, 20, 0, 206, "#EC9276", "#FFE6B6", 0.0, 0.72))
    c.poly("sky_haze", [(262, 0), (424, 0), (508, 206), (344, 206)], grad=lin_grad(350, 0, 424, 206, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(536, 0), (664, 0), (722, 206), (596, 206)], grad=lin_grad(600, 0, 660, 206, "#FFD6B4", "#FFD6B4", 0.10, 0.0))
    c.ellipse("sky_haze", 480, 146, 150, 150, grad=rad_grad(480, 146, 150, "#FFF4CE", "#F8A068", 0.36, 0.0))
    c.cirrus_streak(186, 28, 198, 3.8, "#FFE4CA", 0.30)
    c.cirrus_streak(468, 38, 154, 3.0, "#FFF2DE", 0.24)
    c.cirrus_streak(688, 24, 186, 3.6, "#FCD4CA", 0.28)
    c.cirrus_streak(824, 36, 128, 3.0, "#FCD6C4", 0.24)
    c.cumulus_bank(164, 58, 208, 22, "#9A84AA", "#D6949C", "#FDE0BA", a=0.38, seed=3)
    c.cumulus_bank(480, 50, 156, 18, "#AC94B6", "#E2A6A8", "#FFE8C4", a=0.24, seed=12)
    c.cumulus_bank(792, 52, 224, 24, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=8)
    # Quadratic-Bezier crescent moon (zero cutout disc!) & 18 stars
    c.path("lit_night", "M604.5,18.5Q595.0,25.5,605.5,32.5Q613.5,33.0,615.0,29.0Q604.0,30.0,604.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(604, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (98, 14), (218, 12), (326, 20), (424, 12), (534, 22), (656, 14), (748, 24), (886, 16),
        (158, 30), (288, 26), (382, 10), (484, 30), (578, 14), (696, 28), (824, 18), (924, 32),
        (456, 22), (792, 34),
    ]):
        c.ellipse("lit_night", sx, sy, 1.45 if i % 3 == 0 else 1.05, 1.45 if i % 3 == 0 else 1.05, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # Dense distant Austin glass skyline towers flanking the Capitol vista (windows STRICTLY above treeline!)
    for tx, tw, th in [
        (338, 22, 54), (362, 24, 68), (388, 26, 80), (416, 20, 60),
        (542, 22, 62), (566, 26, 76), (594, 28, 86), (624, 24, 58),
    ]:
        c.rect("far_horizon", tx, gy - th, tw, th, "#6C7A96", a=0.58)
        for mx_f in range(int(tx + 5), int(tx + tw - 3), 6):
            c.rect("far_horizon", mx_f, gy - th + 3, 0.9, th - 6, "#8AA8C0", a=0.22)
        for wy in range(int(gy - th + 7), 174, 5):
            cols = max(2, int((tw - 6) // 5.5))
            cw = (tw - 8) / cols
            for ci in range(cols):
                if _pseudo(int(tx * 3 + wy * 7 + ci * 11), 3.7) < 0.36:
                    continue
                c.rect("lit_night", tx + 4 + ci * cw, wy, max(1.5, cw - 1.4), 2.2, "#FFE096" if (ci + wy) % 2 == 0 else "#A8E0EE", a=0.68)
    # Distant Frost owl-crown silhouette peeking gently right of the Capitol dome
    c.poly("far_horizon", [(526, gy - 68), (532, gy - 84), (542, gy - 84), (548, gy - 68)], "#8AC2D4", a=0.52)

    # ===== Hero End-of-Avenue Vista: Sunset-Pink Granite TEXAS STATE CAPITOL DOME =====
    cx, base_y = 480.0, gy
    c.rect("mid_landmark", cx - 54, base_y - 46, 108, 48, "#CE9688")
    for i in range(24):
        c.rect("mid_landmark", cx - 50 + _pseudo(i, 2.5) * 92, base_y - 42 + _pseudo(i, 6.7) * 34, 6.0, 2.4, "#E8C0B0" if i % 2 == 0 else "#AE766A", a=0.40, rx=0.4)
    for px_c in range(int(cx - 42), int(cx + 46), 14):
        c.rect("mid_landmark", px_c, base_y - 42, 4.2, 38, "#E8C0AE", a=0.68)
    c.rect("mid_landmark", cx - 28, base_y - 68, 56, 24, "#DCAB9C")
    c.path(
        "mid_landmark",
        f"M{_r(cx - 24)},{_r(base_y - 66)}Q{_r(cx - 20)},{_r(base_y - 106)},{_r(cx)},{_r(base_y - 110)}"
        f"Q{_r(cx + 20)},{_r(base_y - 106)},{_r(cx + 24)},{_r(base_y - 66)}Z",
        grad=lin_grad(cx - 24, base_y - 110, cx + 24, base_y - 66, "#F4C8B4", "#B87C70"),
    )
    for rib in (-12, -5, 0, 5, 12):
        c.beam("mid_landmark", cx + rib, base_y - 67, cx + rib * 0.14, base_y - 106, 1.0, "#FAF0E6", a=0.58)
    c.rect("mid_landmark", cx - 4.0, base_y - 120, 8.0, 11, "#E8B8A4")
    c.rect("mid_landmark", cx - 1.1, base_y - 131, 2.2, 12, "#F6DE98")
    for wx in (cx - 16, cx - 5, cx + 6, cx + 17):
        c.rect("lit_night", wx - 2.0, base_y - 62, 4.0, 9.0, "#FFE096", a=0.76)
    c.glow_halo(cx, base_y - 98, 34, "#FFE4A6", "#F09A48", 0.38)
    # Lush low SoCo avenue treeline w/ serrated botanical leaf mounds flanking Capitol vista!
    c.path("far_horizon", f"M290,{gy}L290,192Q360,174,420,188Q480,174,540,188Q600,172,670,190L670,{gy}Z", fill="#345640", a=0.94)
    for i in range(28):
        tx_m = 296.0 + _pseudo(i, 4.9) * 366.0
        if not (424 < tx_m < 536):
            c.ellipse("far_horizon", tx_m, 188.0 + _pseudo(i, 2.3) * 14.0, 12.0 + (i % 4) * 3.0, 7.2 + (i % 3) * 1.8, "#284836" if i % 2 == 0 else "#3E6648", a=0.92)


def _draw_boot_shop_left(c: PlaceSceneCanvas) -> None:
    """Left: Cream limestone & red-brick SoCo Boot & Music Shop w/ neon cowboy boot & green mural!"""
    gy = c.ground_y
    lx, ly, lw = 12.0, 120.0, 276.0
    c.poly("mid_architecture", [(lx + lw, ly), (lx + lw + 10, ly + 5), (lx + lw + 10, gy), (lx + lw, gy)], "#B4A490")
    c.rect("mid_architecture", lx, ly, lw, gy - ly, grad=lin_grad(lx, ly, lx + lw, ly, "#F2E6D0", "#D6C4AA"))
    # 72 hash-scattered limestone patina flecks!
    for i in range(72):
        c.rect("mid_architecture", lx + 64 + _pseudo(i, 3.1) * (lw - 74), ly + 8 + _pseudo(i, 7.3) * (gy - ly - 52), 8 + (i % 4) * 3, 3.0, "#FAF2E4" if i % 2 == 0 else "#C4B296", a=0.38, rx=0.6)
    # Warm red-brick corner band w/ crisp masonry courses & Texas limestone base
    c.rect("mid_architecture", lx, ly, 62, gy - ly, "#B65C4A")
    for rc_y in range(int(ly) + 10, int(gy - 16), 8):
        c.rect("mid_architecture", lx + 2, rc_y, 58, 0.9, "#8E3E30", a=0.38)
    for i in range(44):
        c.rect("mid_architecture", lx + 4 + _pseudo(i, 4.7) * 44, ly + 8 + _pseudo(i, 8.2) * (gy - ly - 24), 10.0, 3.2, "#CC725C" if i % 2 == 0 else "#8E4234", a=0.44, rx=0.4)
    c.rect("mid_architecture", lx, gy - 16, lw, 16, "#9A9084")
    for qx_l in range(int(lx) + 64, int(lx + lw - 4), 22):
        c.rect("mid_architecture", qx_l, gy - 16, 1.0, 16, "#7A7066", a=0.40)
    c.cornice_dentils("mid_architecture", lx, ly - 1, lw, 5.2, "#EFE2CC", "#FFF8EC", "#5A4434")

    # Iconic Jo's-inspired forest-green mural coffee wall tucked on right side return (wordless heart gesture!)
    c.rect("mid_architecture", lx + lw - 1, gy - 44, 10, 44, "#3A6848")
    c.ellipse("mid_architecture", lx + lw + 4.5, gy - 26, 2.2, 2.0, "#E4524E")

    # ===== ICONIC SCULPTED RETRO COWBOY BOOT ROOFTOP SIGN! =====
    bx, by = lx + 178.0, ly - 2.0
    c.rect("mid_architecture", bx - 16, by - 10, 2.2, 12, "#3C383A")
    c.rect("mid_architecture", bx + 10, by - 10, 2.2, 12, "#3C383A")
    c.path(
        "mid_architecture",
        f"M{_r(bx - 18)},{_r(by - 58)}Q{_r(bx - 4)},{_r(by - 52)},{_r(bx + 10)},{_r(by - 58)}"
        f"Q{_r(bx + 9)},{_r(by - 40)},{_r(bx + 11)},{_r(by - 28)}"
        f"Q{_r(bx + 26)},{_r(by - 22)},{_r(bx + 42)},{_r(by - 14)}"
        f"Q{_r(bx + 44)},{_r(by - 9)},{_r(bx + 36)},{_r(by - 7)}"
        f"L{_r(bx + 8)},{_r(by - 7)}Q{_r(bx + 2)},{_r(by - 12)},{_r(bx - 5)},{_r(by - 11)}"
        f"L{_r(bx - 8)},{_r(by - 6)}L{_r(bx - 21)},{_r(by - 6)}L{_r(bx - 19)},{_r(by - 18)}"
        f"Q{_r(bx - 18)},{_r(by - 38)},{_r(bx - 18)},{_r(by - 58)}Z",
        fill="#2CA2AC",
    )
    c.path(
        "mid_architecture",
        f"M{_r(bx + 10)},{_r(by - 28)}Q{_r(bx + 26)},{_r(by - 22)},{_r(bx + 42)},{_r(by - 14)}"
        f"Q{_r(bx + 44)},{_r(by - 9)},{_r(bx + 36)},{_r(by - 7)}L{_r(bx + 8)},{_r(by - 7)}"
        f"Q{_r(bx + 6)},{_r(by - 18)},{_r(bx + 10)},{_r(by - 28)}Z",
        fill="#E85A4A",
    )
    c.poly("mid_architecture", [(bx - 21, by - 6), (bx - 8, by - 6), (bx - 7, by - 14), (bx - 19, by - 14)], "#4A3026")
    c.path("mid_architecture", f"M{_r(bx - 11)},{_r(by - 46)}Q{_r(bx - 4)},{_r(by - 34)},{_r(bx + 3)},{_r(by - 46)}L{_r(bx - 4)},{_r(by - 26)}Z", fill="#FAF2DE", a=0.84)
    c.rect("mid_architecture", bx - 16, by - 64, 5.6, 7.0, "#F2C654", rx=1.2)
    c.rect("mid_architecture", bx + 3, by - 64, 5.6, 7.0, "#F2C654", rx=1.2)
    c.glow_halo(bx + 6, by - 32, 38, "#74F4FF", "#28B8C8", 0.46)
    for nx_b, ny_b in [(-14, -50), (-14, -36), (-14, -22), (7, -50), (7, -36), (18, -22), (30, -16), (37, -11)]:
        c.ellipse("lit_night", bx + nx_b, by + ny_b, 1.5, 1.5, "#FFF4C8")

    # Striped terracotta-and-cream awning w/ drop shadow + glowing display bays!
    c.scalloped_awning("mid_architecture", lx + 68, gy - 46, 200, 12, 12, "#C85644", "#FAF2E2", "#261E22")
    c.rect("mid_architecture", lx + 68, gy - 34, 200, 3.0, "#382428", a=0.32)
    for wx in (lx + 78, lx + 168):
        c.rect("mid_architecture", wx, gy - 34, 76, 34, "#2E2626")
        c.rect("lit_night", wx + 2, gy - 32, 72, 32, "#FFD27A", a=0.92)
        c.rect("lit_night", wx + 37.5, gy - 32, 1.2, 32, "#4C342A", a=0.82)
        c.poly("lit_night", [(wx + 2, gy), (wx + 74, gy), (wx + 82, gy + 18), (wx - 6, gy + 18)], grad=lin_grad(wx, gy, wx, gy + 18, "#FFD882", "#FFD882", 0.22, 0.0))
    # Left display bay: pair of vintage cowboy boots crisp DAY & NIGHT!
    for sl in ("mid_architecture", "lit_night"):
        for ox_bt, bc in ((lx + 96, "#2A98A4"), (lx + 126, "#C85242")):
            c.rect(sl, ox_bt - 5, gy - 12, 14, 3.0, "#5E3E2A")
            c.rect(sl, ox_bt - 2, gy - 23, 6.2, 11.2, bc, rx=0.8)
            c.rect(sl, ox_bt - 2, gy - 15.2, 10.6, 3.2, bc, rx=1.0)
    # Right display bay: acoustic guitar + coral sunburst electric guitar crisp DAY & NIGHT (shifted clear of friend!)
    for gx, g_b, g_n in ((lx + 216, "#A85E32", "#4C2E1E"), (lx + 236, "#D85844", "#2E2428")):
        gy_w = gy - 14
        for layer_g, col_b, col_n in [("mid_architecture", g_b, g_n), ("lit_night", "#5A301C", "#2C1810")]:
            c.ellipse(layer_g, gx, gy_w + 4, 5.4, 6.8, col_b)
            c.ellipse(layer_g, gx, gy_w - 3, 4.0, 4.0, col_b)
            c.rect(layer_g, gx - 1.1, gy_w - 15, 2.2, 12, col_n)
            c.ellipse(layer_g, gx, gy_w + 2, 1.5, 1.5, col_n)
    # Upper arched music-loft windows w/ Golden-Hour sheen, muntins & iron Juliet railings!
    for wx in (lx + 84, lx + 150, lx + 216):
        c.arch_win("mid_architecture", wx - 2.4, ly + 19.6, 28.8, 32, "#EFE4D0")
        c.arch_win("mid_architecture", wx, ly + 22, 24, 28, "#344450")
        c.poly("mid_architecture", [(wx + 2, ly + 48), (wx + 12, ly + 24), (wx + 16, ly + 24), (wx + 6, ly + 48)], "#C4E2F0", a=0.22)
        c.arch_win("lit_night", wx + 1.5, ly + 23.5, 21, 25, "#FFD278", a=0.90)
        c.rect("lit_night", wx + 11.5, ly + 23.5, 1.0, 25, "#4A362C")
        c.rect("lit_night", wx + 1.5, ly + 36, 21, 1.0, "#4A362C")
        c.rect("mid_architecture", wx - 3.6, ly + 46, 31.2, 2.0, "#2A2428")
        for rix in range(int(wx - 2), int(wx + 28), 4):
            c.rect("mid_architecture", rix, ly + 46, 1.0, 5.2, "#2A2428")
        c.ellipse("mid_architecture", wx + 12, ly + 45.2, 8.6, 2.6, "#386842")
        c.ellipse("mid_architecture", wx + 8, ly + 44.0, 2.0, 1.6, "#E25C48")


def _draw_hotel_right(c: PlaceSceneCanvas) -> None:
    """Right: Mid-century sage-mint Continental Club / Hotel San José w/ retro vertical marquee!"""
    gy = c.ground_y
    rx, ry, rw = 672.0, 112.0, 276.0
    c.poly("mid_architecture", [(rx - 12, ry + 6), (rx, ry), (rx, gy), (rx - 12, gy)], "#7B988C")
    c.rect("mid_architecture", rx, ry, rw, gy - ry, grad=lin_grad(rx, ry, rx + rw, ry, "#A8C6B8", "#7E9E92"))
    for i in range(92):
        c.rect("mid_architecture", rx + 6 + _pseudo(i, 4.3) * (rw - 18), ry + 8 + _pseudo(i, 8.1) * (gy - ry - 52), 9 + (i % 4) * 3, 3.2, "#C2DDD0" if i % 2 == 0 else "#6A8A7E", a=0.34, rx=0.6)
    # Corrugated-metal mid-century fascia band + horizontal cedar louver breeze-screen panel + starburst!
    c.rect("mid_architecture", rx + 18, ry + 18, 96, 44, "#4A3A30")
    for ly_s in range(int(ry + 22), int(ry + 60), 5):
        c.rect("mid_architecture", rx + 20, ly_s, 92, 2.4, "#C29264")
    # Mid-century atomic starburst emblem accenting right club wall
    stx, sty = rx + 66.0, ry + 40.0
    for ang_s in range(8):
        ang = ang_s * (math.pi / 4.0)
        c.beam("mid_architecture", stx, sty, stx + math.cos(ang) * 11.0, sty + math.sin(ang) * 11.0, 1.1, "#F4D688", a=0.80)
    c.ellipse("mid_architecture", stx, sty, 3.0, 3.0, "#F8E8B4")
    # Iconic cantilevered retro vertical MARQUEE blade sign + chasing bulbs & glowing guitar crest atop!
    mx, my = rx - 24.0, ry - 12.0
    c.rect("mid_architecture", rx - 4, my + 24, 6.0, 3.0, "#383436")
    c.rect("mid_architecture", rx - 4, my + 56, 6.0, 3.0, "#383436")
    c.rect("mid_architecture", mx, my, 24, 86, "#E25648", rx=3.5)
    c.rect("mid_architecture", mx + 3, my + 3, 18, 80, "#FAF2E2", rx=2.2)
    for dy_m in range(int(my + 10), int(my + 76), 13):
        c.rect("mid_architecture", mx + 7, dy_m, 10, 6.5, "#2C6E76", rx=1.0)
        c.ellipse("lit_night", mx + 1.5, dy_m + 3, 1.5, 1.5, "#FFF4C0")
        c.ellipse("lit_night", mx + 22.5, dy_m + 3, 1.5, 1.5, "#FFF4C0")
    for bmx in (mx + 6, mx + 12, mx + 18):
        c.ellipse("lit_night", bmx, my + 1.6, 1.4, 1.4, "#FFF4C0")
        c.ellipse("lit_night", bmx, my + 84.4, 1.4, 1.4, "#FFF4C0")
    c.ellipse("mid_architecture", mx + 12, my - 9, 4.6, 5.2, "#F2BA3E")
    c.rect("mid_architecture", mx + 11.2, my - 21, 1.6, 12, "#2A6B74")
    c.glow_halo(mx + 12, my + 42, 36, "#FFAE84", "#E85648", 0.46)
    c.cornice_dentils("mid_architecture", rx, ry - 1, rw, 5.2, "#EFE4D2", "#FFF8EC", "#3E524C")
    # Corrugated-metal lower fascia ribs spanning above club awning!
    for cr_x in range(int(rx + 18), int(rx + 252), 8):
        c.rect("mid_architecture", cr_x, gy - 52, 2.0, 6.0, "#6E8B80", a=0.55)
    c.scalloped_awning("mid_architecture", rx + 18, gy - 46, 236, 12, 14, "#2B7078", "#FAF2E2", "#261E24")
    c.rect("mid_architecture", rx + 18, gy - 34, 236, 3.0, "#382428", a=0.30)
    for wx in (rx + 132, rx + 200):
        c.rect("mid_architecture", wx - 2, ry + 18, 52, 38, "#EFE4D0", rx=1.0)
        c.rect("mid_architecture", wx, ry + 20, 48, 34, "#344650")
        c.poly("mid_architecture", [(wx + 4, ry + 52), (wx + 18, ry + 22), (wx + 24, ry + 22), (wx + 10, ry + 52)], "#C4E2F0", a=0.22)
        c.rect("lit_night", wx + 2, ry + 22, 44, 30, "#FFD47E", a=0.90)
        c.rect("lit_night", wx + 23.5, ry + 22, 1.2, 30, "#4A362E")
        c.rect("lit_night", wx + 2, ry + 36, 44, 1.0, "#4A362E")
        c.rect("mid_architecture", wx - 3.6, ry + 54, 55.2, 2.2, "#2A2428")
    for ax_r in (rx + 28, rx + 124, rx + 196):
        aw_r = 78 if ax_r < rx + 100 else 56
        c.rect("mid_architecture", ax_r, gy - 34, aw_r, 34, "#2E2626")
        c.rect("lit_night", ax_r + 2, gy - 32, aw_r - 4, 32, "#FFD278", a=0.92)
        # Backlit bar stools, hanging pendants & vinyl LP disc accents inside club windows
        c.rect("lit_night", ax_r + aw_r * 0.5 - 0.5, gy - 32, 1.0, 9.0, "#3A2A24")
        c.poly("lit_night", [(ax_r + aw_r * 0.5 - 3.6, gy - 21), (ax_r + aw_r * 0.5 + 3.6, gy - 21), (ax_r + aw_r * 0.5 + 1.8, gy - 24), (ax_r + aw_r * 0.5 - 1.8, gy - 24)], "#8C422E")
        for si in range(3 if aw_r > 60 else 2):
            sx_b = ax_r + 14 + si * 20
            c.rect("lit_night", sx_b - 4, gy - 14, 8, 2.0, "#4A3228")
            c.rect("lit_night", sx_b - 1, gy - 12, 2.0, 12, "#4A3228")
        c.poly("lit_night", [(ax_r + 2, gy), (ax_r + aw_r - 2, gy), (ax_r + aw_r + 8, gy + 18), (ax_r - 6, gy + 18)], grad=lin_grad(ax_r, gy, ax_r, gy + 18, "#FFD882", "#FFD882", 0.22, 0.0))


def _draw_soco_avenue_streetlife(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Sun-Bleached Terrazzo Sidewalk + Asphalt SoCo Avenue + Perspective Crosswalk! =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 30, grad=lin_grad(0, gy, 0, gy + 28, "#E2D8C8", "#C4B8A8"))
    # 440+ hash-scattered terrazzo stone flecks!
    for i in range(440):
        c.rect("ground_surface", 2.0 + _pseudo(i, 3.1) * 954.0, gy + _pseudo(i, 6.7) * 26.0, 3.8 + (i % 4) * 1.6, 1.4, ["#F2EAE0", "#9E9284", "#D0C4B4"][i % 3], a=0.38, rx=0.4)
    for sx in range(44, 940, 68):
        c.beam("ground_surface", sx, gy - 2, sx - 12, gy + 28, 1.0, "#9E9284", a=0.36)
    c.rect("ground_surface", 0, gy + 27, PLACE_VB_W, 4.5, "#6E6662")
    c.rect("ground_surface", 0, gy + 31.5, PLACE_VB_W, 56, grad=lin_grad(0, gy + 31, 0, 320, "#4A4652", "#34323E"))
    for i in range(320):
        c.rect("ground_surface", 2.0 + _pseudo(i, 5.1) * 954.0, gy + 33.0 + _pseudo(i, 9.2) * 52.0, 4.0 + (i % 4) * 2.0, 1.2, ["#605C68", "#2A2834", "#504C5A"][i % 3], a=0.34, rx=0.4)
    for cx_w in range(288, 682, 44):
        dx = (cx_w - 480.0) * 0.22
        c.poly("ground_surface", [(cx_w, gy + 38), (cx_w + 22, gy + 38), (cx_w + 26 + dx, gy + 66), (cx_w - 2 + dx, gy + 66)], "#EFE8DC", a=0.76)

    # ===== Silver Vintage AIRSTREAM Taco Trailer + Chalkboard (ground_surface -> 100% VISIBLE!) =====
    tx, ty = 582.0, gy + 12.0
    c.ellipse("ground_surface", tx + 4, ty + 2, 52, 4.6, "#3A3034", a=0.24)
    c.path("ground_surface", f"M{_r(tx - 50)},{_r(ty - 7)}Q{_r(tx - 52)},{_r(ty - 42)},{_r(tx - 26)},{_r(ty - 42)}L{_r(tx + 26)},{_r(ty - 42)}Q{_r(tx + 52)},{_r(ty - 42)},{_r(tx + 50)},{_r(ty - 7)}Z", grad=lin_grad(tx, ty - 42, tx, ty - 7, "#EFF4F6", "#9DA8B0"))
    c.rect("ground_surface", tx - 48, ty - 18, 96, 3.2, "#E45E48")
    c.rect("ground_surface", tx - 28, ty - 31, 42, 13, "#2E2628")
    c.rect("lit_night", tx - 26, ty - 29, 38, 11, "#FFD47E", a=0.92)
    c.scalloped_awning("ground_surface", tx - 32, ty - 39, 50, 7.5, 6, "#E45E48", "#FAF2E2", "#2C2026")
    for wx_a in (tx - 10, tx + 12):
        c.ellipse("ground_surface", wx_a, ty - 5.5, 5.6, 5.6, "#2A282C")
        c.ellipse("ground_surface", wx_a, ty - 5.5, 2.3, 2.3, "#E2E6E8")
    c.glow_halo(tx - 7, ty - 23, 20, "#FFD882", "#EA8838", 0.46)
    ax = tx - 46.0
    c.poly("ground_surface", [(ax - 4, ty), (ax + 2, ty - 14), (ax + 8, ty)], "#363638")
    c.rect("ground_surface", ax, ty - 9, 4.2, 1.0, "#F6E8CA")
    c.rect("ground_surface", ax - 0.5, ty - 6, 5.2, 1.0, "#E8986E")

    # ===== Retro Turquoise 1950s Classic PICKUP TRUCK at far-left SoCo Curb (clear of ALL friends!) =====
    px_t, py_t = 104.0, gy + 56.0
    c.ellipse("ground_surface", px_t, py_t + 2.4, 42, 3.8, "#1A1820", a=0.46)
    # Curved bed + cab + rounded hood
    c.rect("ground_surface", px_t - 40, py_t - 15, 36, 12, "#2A8E96", rx=2.0)
    c.rect("ground_surface", px_t - 38, py_t - 16.5, 32, 2.0, "#8C5E3C")
    c.path("ground_surface", f"M{_r(px_t - 4)},{_r(py_t - 3)}L{_r(px_t - 4)},{_r(py_t - 28)}Q{_r(px_t + 6)},{_r(py_t - 29)},{_r(px_t + 14)},{_r(py_t - 26)}L{_r(px_t + 20)},{_r(py_t - 15)}L{_r(px_t + 40)},{_r(py_t - 13)}Q{_r(px_t + 42)},{_r(py_t - 7)},{_r(px_t + 40)},{_r(py_t - 3)}Z", fill="#329CA4")
    c.path("ground_surface", f"M{_r(px_t)},{_r(py_t - 24)}L{_r(px_t + 11)},{_r(py_t - 24)}L{_r(px_t + 16)},{_r(py_t - 15)}L{_r(px_t)},{_r(py_t - 15)}Z", fill="#C6E4EE", a=0.80)
    c.rect("ground_surface", px_t + 38, py_t - 9, 4.4, 3.0, "#E4E8EC", rx=0.6)
    c.rect("ground_surface", px_t - 42, py_t - 7, 5.0, 2.6, "#E4E8EC", rx=0.6)
    for wx_p in (px_t - 22, px_t + 24):
        c.ellipse("ground_surface", wx_p, py_t - 1.5, 6.2, 6.2, "#242228")
        c.ellipse("ground_surface", wx_p, py_t - 1.5, 3.6, 3.6, "#F4EEE4")
        c.ellipse("ground_surface", wx_p, py_t - 1.5, 1.8, 1.8, "#C8D0D4")
    c.poly("lit_night", [(px_t + 40, py_t - 10), (px_t + 116, py_t - 18), (px_t + 116, py_t + 4)], grad=lin_grad(px_t + 40, py_t - 10, px_t + 116, py_t - 6, "#FFF2BA", "#FFF2BA", 0.34, 0.0))
    c.ellipse("lit_night", px_t + 39.5, py_t - 10.5, 2.4, 2.6, "#FFF8D4", a=0.96)
    c.ellipse("lit_night", px_t - 39.5, py_t - 9.5, 2.0, 2.0, "#FF5244", a=0.92)

    # ===== Towering Texas Fan Palms (clear of Marquee!), Live Oak & Sub-Boughs + Cacti Planters! =====
    _fan_palm(c, 314, gy + 2, 118, seed=1)
    _fan_palm(c, 926, gy + 2, 128, seed=2)
    c.botanical_tree(tx=362, gy=gy + 2, height=132, crown_rx=42, crown_ry=32, deep_col="#224432", mid_col="#3D6844", hi_col="#769452", rim_col="#EFC476", bark_dark="#44342C", bark_lit="#7C6456", seed=6, bounce_glow=True)
    for bx_o, by_o, rx_o, ry_o, col_o in [
        (-28, -88, 16, 12, "#264B35"), (-10, -108, 18, 13, "#4D7B4C"), (16, -106, 17, 12, "#38653E"),
        (30, -86, 15, 11, "#20422E"), (-14, -104, 11, 8, "#84A658"), (4, -114, 12, 8, "#DEC072"),
    ]:
        c.ellipse("near_street", 362 + bx_o, gy + by_o, rx_o, ry_o, col_o)
    for moss_x in (-18, 4, 22):
        c.rect("near_street", 362 + moss_x, gy - 72, 1.3, 10.0, "#7F917C", a=0.50, rx=0.6)
    # Cozy red-parasol taco patio table beside Airstream trailer!
    btx = 516.0
    c.ellipse("ground_surface", btx + 3, gy + 12.0, 15, 2.8, "#2E2424", a=0.22)
    c.rect("ground_surface", btx - 8.5, gy - 4.0, 17.0, 2.2, "#F2EAE0", rx=0.6)
    c.rect("ground_surface", btx - 1.0, gy - 2.0, 2.0, 12.5, "#2C282E")
    c.rect("ground_surface", btx - 4.6, gy + 9.5, 9.2, 1.8, "#2C282E")
    c.rect("near_street", btx - 0.8, gy - 32, 1.6, 28, "#46382E")
    c.path("near_street", f"M{_r(btx - 18)},{_r(gy - 26)}Q{_r(btx)},{_r(gy - 40)},{_r(btx + 18)},{_r(gy - 26)}Z", fill="#E05A44")

    # Limestone prickly-pear & red yucca planters flanking storefronts (ground_surface -> 100% VISIBLE!)
    for px_p in (66.0, 682.0, 916.0):
        c.rect("ground_surface", px_p - 12, gy + 1, 24, 10, "#CFC6B4", rx=0.8)
        c.rect("ground_surface", px_p - 13, gy - 1, 26, 2.6, "#E4DCCB", rx=0.6)
        c.ellipse("ground_surface", px_p, gy - 8, 4.8, 6.8, "#3F7248")
        c.ellipse("ground_surface", px_p - 5.8, gy - 14, 3.8, 5.4, "#4B8254")
        c.ellipse("ground_surface", px_p + 5.8, gy - 14, 3.6, 5.2, "#386842")
        c.ellipse("ground_surface", px_p - 5.8, gy - 19.6, 1.5, 1.6, "#D84862")
        c.beam("ground_surface", px_p + 7.2, gy - 1, px_p + 9.2, gy - 18, 0.9, "#8E4A42")
        c.ellipse("ground_surface", px_p + 9.2, gy - 17, 1.6, 1.3, "#E25C48")

    # Overhead patio Edison bulbs draped cleanly across SoCo vista gap!
    c.cable_quad("near_street", 286, 150, 480, 174, 650, 148, 0.9, "#362C30")
    for i in range(9):
        t = (i + 1) / 10.0
        mt = 1.0 - t
        fx_l = mt * mt * 286 + 2 * mt * t * 480 + t * t * 650
        fy_l = mt * mt * 150 + 2 * mt * t * 174 + t * t * 148 + 1.4
        c.ellipse("lit_night", fx_l, fy_l, 2.0, 2.2, "#FFF2BA")
        c.glow_halo(fx_l, fy_l, 11, "#FFD67E", "#EA8838", 0.50)

    # Double-globe vintage SoCo boulevard lamps w/ conical Blue-Hour glow pools!
    for lxp in (290.0, 668.0):
        c.rect("near_street", lxp - 1.8, gy - 60, 3.6, 62, "#2A3634")
        c.rect("near_street", lxp - 3.6, gy - 6, 7.2, 8, "#202A28", rx=0.8)
        c.rect("near_street", lxp - 9, gy - 60, 18, 2.0, "#2A3634")
        c.poly("lit_night", [(lxp - 12, gy - 58), (lxp + 12, gy - 58), (lxp + 38, gy + 32), (lxp - 38, gy + 32)], grad=lin_grad(lxp, gy - 58, lxp, gy + 32, "#FFD882", "#FFD882", 0.18, 0.0))
        for gx_l in (lxp - 7.5, lxp + 7.5):
            c.ellipse("near_street", gx_l, gy - 63.5, 3.6, 4.2, "#FAF0D4")
            c.ellipse("lit_night", gx_l, gy - 63.5, 4.0, 4.6, "#FFF2C0")
            c.glow_halo(gx_l, gy - 63.5, 18, "#FFD882", "#E88E34", 0.50)


def build_south_congress() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/austin/south_congress",
        name="South Congress",
        subtitle="SoCo · Capitol Vista · Austin",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_capitol_vista(c)
    _draw_boot_shop_left(c)
    _draw_hotel_right(c)
    _draw_soco_avenue_streetlife(c)
    return c.to_scene_dict()
