"""#026 Cambridge (Harvard Yard, Johnston Gate & Brattle St.), MA — v6.2 Master-Craft Scene.

Monument Valley x Studio Ghibli x collegiate New England autumn editorial gouache:
  - Golden-rose autumn twilight sky with double west-side sunset shafts, billowing cumulus,
    cirrus streaks, soaring birds, quadratic-Bezier crescent moon (zero cutout disc) &
    14 evening stars.
  - Continuous grounded Cambridge autumn treeline ridge holding the distant limestone MIT
    Great Dome (Barker Library) on the left and Eliot House turquoise-copper cupola spire
    peeking cleanly right of the golden elm — zero floating background silhouettes!
  - Star centerpiece: Ivy-draped Georgian red-brick Harvard Yard Hall with slate hipped roof,
    shingle flecks, gabled dormers, chimneys & terracotta pots, tiered white wooden Memorial
    Church spire (clock dial & hands crisp day/night, louvered belfry, gilded dome & weathervane
    comfortably framed inside viewBox), classical pediment w/ carved round oculus, fluted
    Ionic pilasters w/ bases/capitals, tall arched 6-over-6 study windows w/ window boxes &
    interior lamp hints, iron stoop railings & lush overlapping autumn Boston Ivy sprays.
  - Iconic Johnston Gate brick piers w/ limestone ball finials, gilded crimson shield crests,
    pier lanterns, wrought-iron spear-tipped perimeter fence & octagonal Harvard Square
    red-brick Newsstand Kiosk glowing warmly at Blue Hour.
  - Left: Georgian student hall w/ dormers, chimneys, window boxes & reading-room lights.
    Right: Cream-clapboard Brattle St. bookshop & café w/ window boxes, striped awning,
    open-book bracket sign, glowing oak shelves, colorful book spines, brass pendant bulbs,
    sidewalk book cart, café chalkboard easel & steel bike rack w/ 2 commuter bicycles.
  - Sculpted fiery crimson sugar maple & golden elm, Harvard Yard green slat benches,
    3 fluted campus acorn-globe lamps w/ conical Blue-Hour pools, central perspectival
    red-brick Yard walk across tufted autumn turf & weathered foreground herringbone brick
    promenade strewn with fallen crimson & gold leaves.
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _pseudo(n: int, seed: float = 1.0) -> float:
    return (math.sin(n * 12.9898 + seed * 78.233) * 43758.5453) % 1.0


def _georgian_window(
    c: PlaceSceneCanvas,
    wx: float,
    wy: float,
    w: float,
    h: float,
    arch: bool = False,
    shutters: bool = False,
    lit: bool = True,
    curtains: bool = False,
    lamp_hint: bool = False,
    layer: str = "mid_architecture",
) -> None:
    """Georgian 6-over-6 window w/ keystone lintel, optional arch/shutters & crisp night muntins."""
    if shutters:
        for sx_s in (wx - 4.8, wx + w + 0.6):
            c.rect(layer, sx_s, wy + 0.4, 4.2, h - 0.8, "#1F3028", rx=0.35)
    c.rect(layer, wx - 1.8, wy - 3.2, w + 3.6, 3.0, "#F2EAE0")
    c.poly(layer, [(wx + w * 0.5 - 2.4, wy - 4.2), (wx + w * 0.5 + 2.4, wy - 4.2), (wx + w * 0.5 + 1.6, wy + 0.1), (wx + w * 0.5 - 1.6, wy + 0.1)], "#FAF2E6")
    c.rect(layer, wx - 2.0, wy + h, w + 4.0, 2.4, "#E2D7C8")
    if arch:
        c.arch_win(layer, wx, wy, w, h, "#2E3B46")
        if lit:
            c.arch_win("lit_night", wx + 1, wy + 1, w - 2, h - 2, "#FFD278", a=0.90)
    else:
        c.rect(layer, wx, wy, w, h, "#2E3B46")
        if lit:
            c.rect("lit_night", wx + 1, wy + 1, w - 2, h - 2, "#FFD278", a=0.88)
    c.poly(layer, [(wx + 1.4, wy + 1.4), (wx + w * 0.5, wy + 1.4), (wx + 1.4, wy + h * 0.36)], "#C4D6E6", a=0.22)
    if curtains and lit:
        for cx_d in (wx + 1.0, wx + w - 4.0):
            c.rect("lit_night", cx_d, wy + 1.2, 3.0, h - 2.4, "#C4844C", a=0.44)
    if lamp_hint and lit:
        c.ellipse("lit_night", wx + w * 0.5, wy + h * 0.56, 3.2, 2.2, "#FFF4C8", a=0.82)
        c.rect("lit_night", wx + w * 0.5 - 0.6, wy + h * 0.58, 1.2, 4.4, "#6A4224", a=0.68)
    lns = (layer, "lit_night") if lit else (layer,)
    for ln in lns:
        c.rect(ln, wx + w * 0.5 - 0.5, wy + 1, 1.0, h - 2, "#F6EFE4", a=0.92)
        c.rect(ln, wx + 1, wy + h * 0.35, w - 2, 1.0, "#F6EFE4", a=0.88)
        c.rect(ln, wx + 1, wy + h * 0.67, w - 2, 1.0, "#F6EFE4", a=0.88)


def _window_box(c: PlaceSceneCanvas, wx: float, wy: float, w: float, seed: int) -> None:
    """Wrought-iron flower box w/ trailing evergreen ivy & autumn crimson/cream mums."""
    c.rect("mid_architecture", wx - 1.6, wy, w + 3.2, 4.4, "#24282C", rx=0.5)
    c.path("near_street", _scallop_cloud_path(wx + w * 0.5, wy - 1.2, w + 2.6, 5.6, lobes=4, seed=seed), fill="#2E5636")
    for bi in range(4):
        bx = wx + 2.6 + bi * ((w - 5.2) / 3.0)
        col = "#D43F34" if bi % 2 == 0 else "#F6E8CC"
        c.ellipse("near_street", bx, wy - 2.2, 2.0, 1.5, col)


def _ivy_spray(c: PlaceSceneCanvas, sx: float, y_top: float, y_bot: float, seed: int, layer: str = "mid_architecture") -> None:
    """Lush overlapping autumn Boston Ivy sprays hugging brick corners (zero pancake dots)."""
    pal = ("#2B5235", "#436E40", "#8E2B23", "#C24428", "#DF7A2D", "#E89B34")
    for li, (span, off, ystep, rxb) in enumerate(((15.0, 0, 14, 9.0), (11.0, 2, 16, 7.2), (7.5, 4, 18, 5.2))):
        steps = max(3, int((y_bot - y_top) / ystep))
        for i in range(steps):
            t = i / max(1, steps - 1)
            vy = y_bot - t * (y_bot - y_top)
            ox = math.sin(i * 1.45 + seed + li * 2.1) * ((1.0 - t * 0.52) * span * 0.55)
            col = pal[(i + seed + off) % len(pal)]
            c.path(layer, _scallop_cloud_path(sx + ox, vy, rxb * 2.05 * (1.0 - t * 0.25), rxb * 1.5, lobes=4, seed=seed + i * 7 + li), fill=col, a=0.94)


def _draw_sky_and_distant_cambridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy, grad=lin_grad(0, 0, 0, 178, "#6E6D98", "#EC9C7C", 1.0, 1.0))
    c.rect("sky_haze", 0, 34, PLACE_VB_W, 148, grad=lin_grad(0, 34, 0, 168, "#F0A278", "#FFE8BA", 0.0, 0.90))
    for sx0, sw, a_s in ((82, 108, 0.19), (288, 72, 0.13)):
        c.poly("sky_haze", [(sx0, 0), (sx0 + sw, 0), (sx0 + sw + 220, gy), (sx0 + 185, gy)], grad=lin_grad(sx0, 0, sx0 + 210, gy, "#FFEAB8", "#FFE2A6", a_s, 0.0))
    c.cirrus_streak(186, 24, 198, 3.8, "#FFE6CC", 0.34)
    c.cirrus_streak(568, 16, 206, 3.4, "#FCD8C6", 0.28)
    c.cirrus_streak(824, 24, 168, 3.6, "#F8C8BE", 0.28)
    c.cumulus_bank(166, 50, 212, 22, "#A484A4", "#E29C90", "#FFE4B6", a=0.44, seed=3)
    c.cumulus_bank(536, 40, 232, 20, "#9A7EA2", "#D69090", "#FFDEA8", a=0.40, seed=6)
    c.cumulus_bank(826, 48, 218, 22, "#8F789E", "#CD8C92", "#FBD2A6", a=0.40, seed=10)

    # Quadratic-Bezier crescent moon (zero cutout disc!) & 14 soft Blue-Hour stars
    mx, my = 128.0, 30.0
    c.path("sky_haze", f"M{_r(mx - 2)},{_r(my - 9.0)}Q{_r(mx + 10.0)},{_r(my - 2)},{_r(mx - 1.5)},{_r(my + 9.0)}Q{_r(mx + 3.8)},{_r(my + 0.4)},{_r(mx - 2)},{_r(my - 9.0)}Z", fill="#FFF4D8", a=0.88)
    c.glow_halo(mx + 1.5, my, 20, "#FFF2C8", "#D4A87E", 0.22)
    for si in range(14):
        c.ellipse("lit_night", 28 + _pseudo(si, 4.1) * 904, 8 + _pseudo(si, 9.7) * 44, 0.8 + _pseudo(si, 2.3) * 0.7, 0.8 + _pseudo(si, 2.3) * 0.7, "#FFF6DC", a=0.50 + _pseudo(si, 6.2) * 0.34)
    for bx, by, sc in ((356, 42, 0.92), (380, 34, 0.78), (602, 38, 0.84), (626, 46, 0.74)):
        c.path("sky_haze", f"M{_r(bx - 5.5 * sc)},{_r(by)}Q{_r(bx - 2.2 * sc)},{_r(by - 3.4 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 2.2 * sc)},{_r(by - 3.4 * sc)},{_r(bx + 5.5 * sc)},{_r(by)}Q{_r(bx + 2.2 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 0.7 * sc)}Q{_r(bx - 2.2 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 5.5 * sc)},{_r(by)}Z", fill="#54404E", a=0.72)

    # ===== Continuous Grounded Distant MIT Great Dome (Barker Library) & Eliot House Cupola! =====
    mdx, mdy = 236.0, 108.0
    c.rect("far_horizon", mdx - 36, mdy + 6, 72, gy - (mdy + 6), "#E4DBD0")  # grounded solid building base!
    c.rect("far_horizon", mdx - 32, mdy + 4, 64, 3.6, "#F6EEE2")
    for px_m in range(-22, 23, 7):
        c.rect("far_horizon", mdx + px_m - 1.2, mdy + 9, 2.4, 24, "#C2B8AC")
    c.rect("far_horizon", mdx - 20, mdy - 5, 40, 10, "#DFD5C8")
    c.path("far_horizon", f"M{_r(mdx - 20)},{_r(mdy - 5)}Q{_r(mdx)},{_r(mdy - 30)},{_r(mdx + 20)},{_r(mdy - 5)}Z", grad=lin_grad(mdx - 18, mdy - 28, mdx + 18, mdy - 5, "#FAF2E6", "#C4B9AC"))
    c.ellipse("far_horizon", mdx, mdy - 19, 4.0, 1.8, "#FAF2E6", a=0.84)

    # Grounded Eliot House turquoise-copper cupola spire peeking cleanly ABOVE right elm crown!
    ex, ey = 708.0, 74.0
    c.rect("far_horizon", ex - 16, ey + 26, 32, gy - (ey + 26), "#A85644")  # brick Georgian base grounded!
    c.rect("far_horizon", ex - 9, ey + 6, 18, 22, "#FAF2E4")
    c.rect("far_horizon", ex - 11, ey + 4, 22, 2.6, "#EFE4D2")
    c.arch_win("far_horizon", ex - 3.6, ey + 10, 7.2, 10, "#4A525C", a=0.72)
    c.path("far_horizon", f"M{_r(ex - 9.5)},{_r(ey + 4)}Q{_r(ex)},{_r(ey - 18)},{_r(ex + 9.5)},{_r(ey + 4)}Z", grad=lin_grad(ex - 9, ey - 18, ex + 9, ey + 4, "#67B5A5", "#366E68"))
    c.rect("far_horizon", ex - 0.6, ey - 22, 1.2, 9.0, "#DFB858")
    c.ellipse("far_horizon", ex, ey - 23, 1.4, 1.4, "#FFE680")

    # Continuous misty Cambridge autumn treeline ridge grounding the entire horizon gap (ZERO floating!)
    c.rect("far_horizon", 0, 152, PLACE_VB_W, gy - 152, grad=lin_grad(0, 152, 0, gy, "#8A5442", "#5A3B34"))
    for fx, fy, fw, fh, fc in (
        (196, 152, 96, 34, "#9A5238"), (262, 156, 86, 32, "#7C4236"),
        (696, 154, 98, 36, "#B46A32"), (760, 152, 86, 32, "#8D4E36"),
    ):
        c.path("far_horizon", _scallop_cloud_path(fx, fy, fw, fh, lobes=5, seed=int(fx)), fill=fc)


def _draw_georgian_hall_and_memorial_spire(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    hx, hy, hw = 294.0, 114.0, 372.0
    cx = hx + hw * 0.5
    # Flanking Georgian red-brick chimneys w/ corbel caps & terracotta pots
    for chx in (hx + 34, hx + hw - 52):
        c.rect("mid_landmark", chx, hy - 42, 18, 46, "#943D31")
        c.rect("mid_landmark", chx - 2.4, hy - 45, 22.8, 4.0, "#EFE6D6")
        for pc in (chx + 2.8, chx + 11.2):
            c.rect("mid_landmark", pc, hy - 51.5, 4.2, 7.0, "#C46A4A")
    # Slate hipped roof w/ shingle tonal flecks + 4 crisp white gabled dormers
    c.poly("mid_landmark", [(hx - 8, hy + 2), (hx + 24, hy - 28), (hx + hw - 24, hy - 28), (hx + hw + 8, hy + 2)], grad=lin_grad(hx, hy - 28, hx, hy + 2, "#46515E", "#2D3540"))
    for sf in range(36):
        c.rect("mid_landmark", hx + 28 + _pseudo(sf, 2.3) * (hw - 56), hy - 25 + _pseudo(sf, 7.1) * 23, 9.0, 2.5, "#606E7E" if sf % 2 == 0 else "#2A323C", a=0.40)
    for dx in (hx + 66, hx + 126, hx + 246, hx + 306):
        c.poly("mid_landmark", [(dx - 11.5, hy - 6), (dx, hy - 21), (dx + 11.5, hy - 6)], "#F2EAE0")
        c.rect("mid_landmark", dx - 8.5, hy - 6, 17, 9, "#F2EAE0")
        c.rect("mid_landmark", dx - 5.2, hy - 4, 10.4, 6.2, "#323E4A")
        c.rect("lit_night", dx - 4.2, hy - 3, 8.4, 5.0, "#FFD278", a=0.88)

    # ===== Tiered White Wooden Memorial Church Spire (finial comfortably inside viewBox y >= 11!) =====
    c.rect("mid_landmark", cx - 23, hy - 41, 46, 17, "#F2EAE0")
    c.rect("mid_landmark", cx - 25, hy - 43, 50, 2.8, "#FAF2E4")
    c.ellipse("mid_landmark", cx, hy - 33, 6.6, 6.6, "#FAF2E4")
    c.ellipse("lit_night", cx, hy - 33, 5.6, 5.6, "#FFF2C0", a=0.92)
    for ln in ("mid_landmark", "lit_night"):
        c.rect(ln, cx - 0.5, hy - 37.6, 1.0, 5.0, "#24262A")
        c.beam(ln, cx, hy - 33, cx + 3.4, hy - 34.2, 0.95, "#24262A")
    c.rect("mid_landmark", cx - 15, hy - 63, 30, 21, "#FAF2E4")
    for px_c in (cx - 11, cx - 3.6, cx + 3.6, cx + 11):
        c.rect("mid_landmark", px_c - 1.1, hy - 61, 2.2, 17, "#D2C8BC")
    c.arch_win("mid_landmark", cx - 5.0, hy - 57, 10, 12, "#363E48")
    c.path("mid_landmark", f"M{_r(cx - 14.5)},{_r(hy - 63)}Q{_r(cx)},{_r(hy - 78)},{_r(cx + 14.5)},{_r(hy - 63)}Z", grad=lin_grad(cx - 14, hy - 78, cx + 14, hy - 63, "#FFE87A", "#BA821E"))
    c.poly("mid_landmark", [(cx - 3.8, hy - 73), (cx, hy - 98), (cx + 3.8, hy - 73)], grad=lin_grad(cx - 4, hy - 98, cx + 4, hy - 73, "#FAF2E4", "#C9BEB0"))
    c.rect("mid_landmark", cx - 0.6, hy - 103, 1.2, 6.5, "#EAB844")
    c.ellipse("mid_landmark", cx, hy - 103.5, 1.8, 1.8, "#FFE87E")
    c.glow_halo(cx, hy - 68, 34, "#FFE894", "#EA9A34", 0.34)

    # ===== Main Georgian Red-Brick Facade, Pediment w/ Oculus & Ionic Pilasters =====
    c.rect("mid_architecture", hx, hy, hw, gy - hy, grad=lin_grad(hx, hy, hx + hw, hy, "#BE5843", "#983F32"))
    for bi in range(52):
        bx_p = hx + 8 + _pseudo(bi, 2.9) * (hw - 26)
        by_p = hy + 8 + _pseudo(bi, 6.7) * (gy - hy - 22)
        c.rect("mid_architecture", bx_p, by_p, 8.0 + _pseudo(bi, 1.2) * 11.0, 2.8, "#CE6E58" if bi % 2 == 0 else "#7F3026", a=0.38)
    c.rect("mid_architecture", hx, gy - 12, hw, 12, "#8E847C")
    c.rect("mid_architecture", hx, gy - 13.5, hw, 2.2, "#CFC6B8")
    for ax_s in range(int(hx) + 12, int(hx + hw), 26):
        c.rect("mid_architecture", ax_s, gy - 11.0, 1.0, 10.0, "#6E6560", a=0.45)
    c.cornice_dentils("mid_architecture", hx, hy - 1, hw, 5.2, "#F2EAE0", "#FFF8EC", "#4E2420")
    c.poly("mid_architecture", [(cx - 60, hy + 2), (cx, hy - 24), (cx + 60, hy + 2)], "#F4ECE0")
    c.poly("mid_architecture", [(cx - 48, hy + 0.5), (cx, hy - 18), (cx + 48, hy + 0.5)], "#DED3C2", a=0.58)
    c.ellipse("mid_architecture", cx, hy - 7.5, 5.5, 5.5, "#36414C")
    c.ellipse("lit_night", cx, hy - 7.5, 4.4, 4.4, "#FFD47E", a=0.86)
    c.rect("mid_architecture", cx - 50, hy + 2, 100, gy - hy - 2, grad=lin_grad(cx - 50, hy, cx + 50, hy, "#B6503D", "#923C2F"))
    for px_p in (cx - 48, cx - 22, cx + 22, cx + 48):
        c.rect("mid_architecture", px_p - 2.8, hy + 4, 5.6, gy - hy - 6, "#F4ECE0")
        c.rect("mid_architecture", px_p - 4.0, hy + 3, 8.0, 2.6, "#FAF4E8")
        c.rect("mid_architecture", px_p - 4.0, gy - 14.5, 8.0, 3.0, "#E6DCD0")
    for wi, wx in enumerate((hx + 28, hx + 68, hx + 108, cx - 10, hx + 244, hx + 284, hx + 324)):
        _georgian_window(c, wx, hy + 18, 20, 28, arch=(wx == cx - 10), lit=(wi != 1), curtains=(wi in (0, 6)), lamp_hint=(wi == 3))
        if wx != cx - 10:
            _georgian_window(c, wx, hy + 62, 20, 28, lit=(wi != 5), curtains=(wi in (2, 4)), lamp_hint=(wi in (0, 2, 6)))
            if wi in (0, 2, 4, 6):
                _window_box(c, wx, hy + 90.5, 20, seed=30 + wi)
    # Grand arched mahogany entry portal w/ fanlight, carriage lamps & wrought-iron stoop rails
    c.rect("mid_architecture", cx - 20, gy - 48, 40, 48, "#EDE3D2")
    c.arch_win("mid_architecture", cx - 14, gy - 44, 28, 44, "#3A2824")
    c.arch_win("lit_night", cx - 11, gy - 41, 22, 41, "#FFD47E", a=0.68)
    c.rect("mid_architecture", cx - 0.8, gy - 41, 1.6, 41, "#2A1C18")
    for lx_e in (cx - 21, cx + 21):
        c.rect("mid_architecture", lx_e - 1.6, gy - 32, 3.2, 5.4, "#24262A")
        c.rect("lit_night", lx_e - 1.0, gy - 31.2, 2.0, 3.6, "#FFE89A")
        c.glow_halo(lx_e, gy - 29.4, 13, "#FFD880", "#E8882E", 0.36)
    c.rect("mid_architecture", cx - 24, gy - 6, 48, 6, "#C8BFB2")
    c.rect("mid_architecture", cx - 28, gy - 2, 56, 4, "#ACA296")
    for rx_s in (cx - 22, cx + 22):
        c.rect("near_street", rx_s - 0.8, gy - 17, 1.6, 17, "#24262A")
        c.ellipse("near_street", rx_s, gy - 17.5, 1.4, 1.4, "#3C4048")
    _ivy_spray(c, hx + 12, hy + 18, gy - 12, seed=2)
    _ivy_spray(c, hx + hw - 12, hy + 18, gy - 12, seed=9)


def _draw_sides_kiosk_and_johnston_gate(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Left: Classic Georgian Red-Brick Student Hall =====
    lx, ly, lw = 0.0, 128.0, 174.0
    c.rect("mid_architecture", lx, ly, lw, gy - ly, grad=lin_grad(lx, ly, lx + lw, ly, "#AD4A3A", "#89372C"))
    for bi in range(28):
        c.rect("mid_architecture", lx + 8 + _pseudo(bi, 4.1) * (lw - 22), ly + 10 + _pseudo(bi, 8.3) * (gy - ly - 24), 9.0, 2.8, "#C2624E" if bi % 2 == 0 else "#762B22", a=0.38)
    c.rect("mid_architecture", lx, gy - 12, lw, 12, "#8E847C")
    c.poly("mid_landmark", [(lx - 2, ly + 2), (lx + 10, ly - 18), (lx + lw - 10, ly - 18), (lx + lw + 2, ly + 2)], "#3B4552")
    for sf in range(14):
        c.rect("mid_landmark", lx + 14 + _pseudo(sf, 3.1) * (lw - 32), ly - 15 + _pseudo(sf, 8.7) * 14, 8.0, 2.4, "#606E7E" if sf % 2 == 0 else "#2A323C", a=0.40)
    for dm_x in (lx + 48, lx + 126):
        c.poly("mid_landmark", [(dm_x - 10, ly - 4), (dm_x, ly - 16), (dm_x + 10, ly - 4)], "#F2EAE0")
        c.rect("mid_landmark", dm_x - 7, ly - 4, 14, 7, "#F2EAE0")
        c.rect("mid_landmark", dm_x - 4.4, ly - 2.5, 8.8, 4.6, "#323E4A")
        c.rect("lit_night", dm_x - 3.4, ly - 1.5, 6.8, 3.6, "#FFD278", a=0.84)
    c.rect("mid_landmark", lx + 18, ly - 32, 14, 28, "#88362B")
    c.rect("mid_landmark", lx + 16, ly - 34, 18, 3.4, "#ECE2D0")
    c.cornice_dentils("mid_architecture", lx, ly - 1, lw, 4.8, "#F2EAE0", "#FFF8EC", "#4E2420")
    for wi, wx in enumerate((lx + 24, lx + 76, lx + 128)):
        _georgian_window(c, wx, ly + 18, 20, 26, shutters=True, lit=(wi != 2))
        _georgian_window(c, wx, ly + 56, 20, 26, shutters=True, curtains=(wi == 0), lamp_hint=(wi == 1))
        if wi in (0, 1):
            _window_box(c, wx, ly + 82.5, 20, seed=50 + wi)
    _ivy_spray(c, lx + lw - 10, ly + 22, gy - 14, seed=13)

    # ===== Right: Cream-Clapboard Brattle St. Bookshop & Espresso Café =====
    rx, ry, rw = 768.0, 124.0, 192.0
    c.rect("mid_architecture", rx, ry, rw, gy - ry, grad=lin_grad(rx, ry, rx + rw, ry, "#F6ECDC", "#DDD0B8"))
    for py in range(int(ry) + 8, int(gy - 44), 6):
        c.rect("mid_architecture", rx, py, rw, 0.9, "#BFA98C", a=0.30)
    c.poly("mid_landmark", [(rx - 4, ry + 2), (rx + 12, ry - 18), (rx + rw - 10, ry - 18), (rx + rw + 2, ry + 2)], "#3C464D")
    for sf in range(14):
        c.rect("mid_landmark", rx + 16 + _pseudo(sf, 4.4) * (rw - 36), ry - 15 + _pseudo(sf, 6.2) * 14, 8.0, 2.4, "#606E7E" if sf % 2 == 0 else "#2A323C", a=0.40)
    for dm_x in (rx + 56, rx + 136):
        c.poly("mid_landmark", [(dm_x - 10, ry - 4), (dm_x, ry - 16), (dm_x + 10, ry - 4)], "#EFE6D4")
        c.rect("mid_landmark", dm_x - 4.4, ry - 4, 8.8, 5.2, "#323E4A")
        c.rect("lit_night", dm_x - 3.4, ry - 3, 6.8, 3.8, "#FFD278", a=0.84)
    c.cornice_dentils("mid_architecture", rx, ry - 1, rw, 4.8, "#EAE0CC", "#FFF8EC", "#5A4634")
    for wi, wx in enumerate((rx + 26, rx + 82, rx + 138)):
        _georgian_window(c, wx, ry + 18, 20, 26, shutters=True, curtains=True, lamp_hint=(wi == 1))
        _window_box(c, wx, ry + 44.5, 20, seed=70 + wi)
    # Bookshop bow-front window w/ oak shelves, colorful spines & brass pendant bulbs
    c.rect("mid_architecture", rx + 18, gy - 34, 98, 34, "#243D34")
    c.rect("mid_architecture", rx + 22, gy - 32, 90, 30, "#2C2220")
    c.rect("lit_night", rx + 24, gy - 30, 86, 26, "#FFD278", a=0.90)
    spine_cols = ("#A63832", "#2C6872", "#DAA236", "#467646", "#6A4876", "#CE623A", "#EDE2CC")
    for sh_i in range(2):
        sy = gy - 19.0 + sh_i * 11.5
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, rx + 25, sy, 84, 1.4, "#4C3220", a=0.92)
            for bi in range(13):
                bxx = rx + 27 + bi * 6.3
                bh_b = 5.4 + _pseudo(sh_i * 17 + bi, 3.7) * 3.6
                c.rect(ln, bxx, sy - bh_b, 4.6, bh_b, spine_cols[(sh_i * 4 + bi) % len(spine_cols)], a=0.90 if ln == "lit_night" else 0.78)
    for px_b in (rx + 46, rx + 88):
        c.rect("lit_night", px_b - 0.5, gy - 30, 1.0, 5.5, "#382820")
        c.ellipse("lit_night", px_b, gy - 24, 2.8, 1.9, "#FFF4C4")
        c.glow_halo(px_b, gy - 24, 14, "#FFE28C", "#E88E34", 0.38)
    c.rect("mid_architecture", rx + 128, gy - 36, 32, 36, "#254C3A")
    c.rect("mid_architecture", rx + 132, gy - 32, 24, 16, "#32404A")
    c.rect("lit_night", rx + 133, gy - 31, 22, 14, "#FFD684", a=0.90)
    c.ellipse("mid_architecture", rx + 154, gy - 14, 1.3, 1.3, "#E6BA48")
    c.scalloped_awning("near_street", rx + 12, gy - 46, 158, 12, 10, "#24523E", "#FAF2E2", "#242022")
    c.rect("near_street", rx + 114, gy - 62, 14, 1.8, "#222428")
    c.rect("near_street", rx + 120, gy - 60, 11.4, 12.6, "#1E3A2F", rx=1.2)
    c.rect("near_street", rx + 121.2, gy - 58.8, 9.0, 10.2, "#DFB85A", rx=0.6)
    c.rect("near_street", rx + 122.2, gy - 57.8, 7.0, 8.2, "#1E3A2F")
    c.ellipse("near_street", rx + 125.7, gy - 53.7, 2.2, 1.8, "#F6ECD0")

    # ===== Iconic Harvard Square Octagonal Red-Brick Newsstand Kiosk (x = 186..244) =====
    kx = 215.0
    c.rect("near_street", kx - 24, gy - 38, 48, 40, grad=lin_grad(kx - 24, gy, kx + 24, gy, "#A84A3A", "#86362A"))
    c.rect("near_street", kx - 26, gy - 12, 52, 12, "#244A3A")
    c.rect("near_street", kx - 22, gy - 36, 44, 4.5, "#8E262B")  # crimson newsstand fascia band!
    for gx_k in range(-14, 15, 7):
        c.rect("near_street", kx + gx_k - 1.8, gy - 34.8, 3.6, 2.0, "#F6ECE0", a=0.88)
    c.rect("near_street", kx - 18, gy - 30, 36, 17, "#2B2626")
    c.rect("lit_night", kx - 16, gy - 28.5, 32, 13.5, "#FFD680", a=0.92)
    for mi, mc in enumerate(("#C84434", "#2E6A74", "#E2A83A", "#F6EEE0", "#6A4876")):
        c.rect("near_street", kx - 15 + mi * 6.4, gy - 10.5, 5.2, 7.2, mc)
        c.rect("lit_night", kx - 15 + mi * 6.4, gy - 10.5, 5.2, 7.2, mc, a=0.58)
    c.rect("near_street", kx - 29, gy - 40.5, 58, 3.6, "#1E3D31")
    c.path("near_street", f"M{_r(kx - 27)},{_r(gy - 40.5)}Q{_r(kx)},{_r(gy - 62)},{_r(kx + 27)},{_r(gy - 40.5)}Z", grad=lin_grad(kx - 26, gy - 60, kx + 26, gy - 40, "#3A7260", "#1C3B31"))
    c.rect("near_street", kx - 1.0, gy - 64, 2.0, 7.0, "#DFB858")
    c.ellipse("near_street", kx, gy - 64.5, 2.2, 2.2, "#FFE680")
    c.glow_halo(kx, gy - 23, 30, "#FFD882", "#E88E34", 0.36)

    # ===== Iconic Brick & Wrought-Iron JOHNSTON GATE + Perimeter Fence =====
    for gpx in (280.0, 680.0):
        c.rect("near_street", gpx - 11, gy - 58, 22, 60, grad=lin_grad(gpx - 11, gy, gpx + 11, gy, "#B65240", "#893A2E"))
        c.rect("near_street", gpx - 13, gy - 62, 26, 5.0, "#EFE6D4")
        c.ellipse("near_street", gpx, gy - 66.5, 5.6, 5.6, "#F4ECE0")
        c.poly("near_street", [(gpx - 4.2, gy - 38), (gpx + 4.2, gy - 38), (gpx + 3.8, gy - 30), (gpx, gy - 26.5), (gpx - 3.8, gy - 30)], "#DFB85A")
        c.poly("near_street", [(gpx - 3.2, gy - 37), (gpx + 3.2, gy - 37), (gpx + 2.8, gy - 30.8), (gpx, gy - 28.0), (gpx - 2.8, gy - 30.8)], "#8E2228")
        c.rect("near_street", gpx - 3.2, gy - 52, 6.4, 8.6, "#24262A", rx=0.8)
        c.rect("lit_night", gpx - 2.0, gy - 50.5, 4.0, 5.6, "#FFF2B8")
        c.glow_halo(gpx, gy - 48, 24, "#FFD880", "#E88E34", 0.50)
    for x0, x1 in ((244, 269), (691, 764)):
        c.rect("near_street", x0, gy - 14, x1 - x0, 16, "#9C4436")
        c.rect("near_street", x0, gy - 16, x1 - x0, 2.6, "#EFE6D4")
        c.rect("near_street", x0, gy - 36, x1 - x0, 1.8, "#26282C")
        for px_i in range(x0 + 5, x1, 7):
            c.rect("near_street", px_i, gy - 36, 1.4, 20, "#26282C")
            c.poly("near_street", [(px_i - 1.1, gy - 36), (px_i + 0.7, gy - 40), (px_i + 2.5, gy - 36)], "#26282C")


def _acorn_lamp(c: PlaceSceneCanvas, lx: float, gy: float) -> None:
    """Fluted dark-green collegiate Yard acorn-globe lamp post with conical Blue-Hour pool."""
    c.rect("near_street", lx - 4.0, gy - 9, 8.0, 11, "#1C2E26", rx=1.2)
    c.rect("near_street", lx - 2.8, gy - 13, 5.6, 4.4, "#284036")
    c.rect("near_street", lx - 1.8, gy - 62, 3.6, 51, "#22382E")
    c.rect("near_street", lx - 4.4, gy - 63, 8.8, 2.4, "#2A4236")
    c.ellipse("near_street", lx, gy - 68.5, 4.6, 5.8, "#F8E8BA", a=0.88)
    c.ellipse("lit_night", lx, gy - 68.5, 4.2, 5.2, "#FFF4C6", a=0.96)
    c.poly("near_street", [(lx - 4.8, gy - 72), (lx, gy - 76.5), (lx + 4.8, gy - 72)], "#22382E")
    c.glow_halo(lx, gy - 68.5, 32, "#FFE08C", "#E8862E", 0.54)
    c.poly("lit_night", [(lx - 5.0, gy - 63), (lx + 5.0, gy - 63), (lx + 46, gy + 36), (lx - 46, gy + 36)], grad=lin_grad(lx, gy - 63, lx, gy + 36, "#FFD882", "#E88A30", 0.22, 0.0))


def _commuter_bike(c: PlaceSceneCanvas, bkx: float, bky: float, frame_col: str, layer: str = "ground_surface") -> None:
    """Parked collegiate commuter bicycle with spoked wheels, leather saddle & basket."""
    c.ellipse(layer, bkx, bky + 0.5, 13.5, 2.0, "#241926", a=0.28)
    for wx_b in (bkx - 10, bkx + 10):
        c.ellipse(layer, wx_b, bky - 6.0, 6.2, 6.2, "#2E3034")
        c.ellipse(layer, wx_b, bky - 6.0, 4.5, 4.5, "#ECE0CE")
        c.ellipse(layer, wx_b, bky - 6.0, 1.0, 1.0, "#464A52")
    c.beam(layer, bkx - 10, bky - 6, bkx - 1, bky - 13, 1.4, frame_col)
    c.beam(layer, bkx - 1, bky - 13, bkx + 7, bky - 14, 1.4, frame_col)
    c.beam(layer, bkx + 7, bky - 14, bkx + 10, bky - 6, 1.4, frame_col)
    c.beam(layer, bkx - 1, bky - 13, bkx, bky - 6, 1.3, frame_col)
    c.rect(layer, bkx - 4.8, bky - 15.2, 5.2, 2.0, "#7E5236", rx=0.8)
    c.rect(layer, bkx + 5.5, bky - 17.5, 4.6, 3.8, "#C6985C", rx=0.5)


def _draw_yard_lawn_props_and_maples(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#5E7B42", "#3E582F"))
    for i in range(145):
        c.rect("ground_surface", 4 + _pseudo(i, 2.1) * 952, gy + _pseudo(i, 6.9) * 32, 3.8, 1.6, "#7A9852" if i % 2 == 0 else "#334A26", a=0.40)
    # Perspective red-brick central walkway cutting through Johnston Gate!
    c.poly("ground_surface", [(332, gy - 2), (628, gy - 2), (766, 320), (194, 320)], grad=lin_grad(480, gy, 480, 320, "#B86652", "#884234"))
    c.poly("ground_surface", [(326, gy - 2), (334, gy - 2), (198, 320), (186, 320)], "#C6BCB0")
    c.poly("ground_surface", [(626, gy - 2), (634, gy - 2), (774, 320), (762, 320)], "#C6BCB0")
    for i in range(135):
        t = _pseudo(i, 4.7)
        ry = gy + 2 + t * 84
        xl, xr = 334.0 - t * 136.0, 626.0 + t * 136.0
        c.rect("ground_surface", xl + _pseudo(i, 9.1) * (xr - xl - 8), ry, 5.2 + t * 2.2, 2.0, "#CE7860" if i % 2 == 0 else "#6E2E24", a=0.38)

    # Foreground wide herringbone red-brick Cambridge sidewalk promenade!
    c.rect("ground_surface", 0, gy + 28, PLACE_VB_W, 64, grad=lin_grad(0, gy + 28, 0, 320, "#BD6C56", "#8C4838"))
    c.rect("ground_surface", 0, gy + 26, PLACE_VB_W, 3.8, "#C8BEB0")
    for kx in range(0, int(PLACE_VB_W), 44):
        c.rect("ground_surface", kx, gy + 26, 1.2, 3.8, "#7E756C", a=0.55)
    for i in range(385):
        col = "#D4846A" if i % 3 == 0 else ("#6A2C22" if i % 3 == 1 else "#A4503C")
        c.rect("ground_surface", 4 + _pseudo(i, 1.3) * 952, gy + 30 + _pseudo(i, 5.9) * 58, 5.8 + (i % 3) * 1.6, 2.2, col, a=0.36)

    # Classic green Harvard Yard wooden slat benches (left & right, clear of walking friends!)
    for bnx in (106.0, 564.0):
        c.rect("near_street", bnx - 22, gy - 11, 44, 3.2, "#2E5A46", rx=0.6)
        c.rect("near_street", bnx - 22, gy - 5.5, 44, 2.8, "#244836", rx=0.6)
        c.rect("near_street", bnx - 18, gy - 13, 2.4, 14, "#24282C")
        c.rect("near_street", bnx + 15.6, gy - 13, 2.4, 14, "#24282C")

    # Bookshop sidewalk wooden book cart & café chalkboard easel
    cx_b = 788.0
    c.rect("near_street", cx_b - 12, gy - 9, 24, 7.5, "#6E4832")
    for wx_c in (cx_b - 8, cx_b + 8):
        c.ellipse("near_street", wx_c, gy - 1.5, 2.4, 2.4, "#2A2422")
    for bi, bc in enumerate(("#A6382E", "#2C5846", "#D9A441", "#31496E", "#EAE0CC")):
        c.rect("near_street", cx_b - 9.5 + bi * 4.0, gy - 14.5 - (bi % 2) * 1.2, 3.2, 5.8, bc)
    c.poly("near_street", [(922, gy), (928, gy - 18), (938, gy - 18), (944, gy)], "#3B2F28")
    c.rect("near_street", 928.5, gy - 16.5, 9.0, 12.0, "#263230")
    c.rect("near_street", 930.0, gy - 14.0, 6.0, 1.0, "#F4E8CE", a=0.75)
    c.rect("near_street", 930.0, gy - 11.2, 5.0, 0.9, "#E8B85C", a=0.75)

    # Steel campus bike rack w/ 2 commuter bicycles drawn on ground_surface AFTER brick fill!
    bx_r = 876.0
    for ho in (-14, 0, 14):
        c.rect("ground_surface", bx_r + ho - 3.5, gy + 10, 1.4, 14, "#363A40")
        c.rect("ground_surface", bx_r + ho + 2.1, gy + 10, 1.4, 14, "#363A40")
        c.rect("ground_surface", bx_r + ho - 3.5, gy + 9, 7.0, 1.6, "#363A40", rx=0.6)
    _commuter_bike(c, bx_r - 8.0, gy + 26.0, "#2F7E84", layer="ground_surface")
    _commuter_bike(c, bx_r + 12.0, gy + 27.0, "#8E2E34", layer="ground_surface")

    # Sculpted Fiery Crimson Sugar Maple & Golden New England Elm framing the Yard!
    c.botanical_tree(tx=164, gy=gy + 2, height=156, crown_rx=50, crown_ry=38, deep_col="#762622", mid_col="#B8422C", hi_col="#DE7A32", rim_col="#F2B856", bark_dark="#3E302C", bark_lit="#745E52", seed=4, bounce_glow=True)
    c.botanical_tree(tx=736, gy=gy + 2, height=154, crown_rx=48, crown_ry=36, deep_col="#6E3A1E", mid_col="#BC6828", hi_col="#E29A34", rim_col="#F6D06A", bark_dark="#3E302C", bark_lit="#745E52", seed=10, bounce_glow=True)

    # Three slender collegiate acorn-globe Yard lamp posts casting warm Blue-Hour pools
    for lx in (68, 344, 616):
        c.poly("ground_surface", [(lx - 3, gy + 26), (lx + 5, gy + 26), (lx + 34, gy + 38), (lx + 18, gy + 40)], grad=lin_grad(lx, gy + 26, lx + 30, gy + 39, "#241926", "#241926", 0.28, 0.04))
        _acorn_lamp(c, lx, gy + 26)

    # Organic scattered fallen crimson, burnt-orange & gold autumn maple leaves!
    for i in range(154):
        px = 12 + _pseudo(i, 3.7) * 936
        py = gy + 2 + _pseudo(i, 8.9) * 82
        col = "#D44834" if i % 4 == 0 else ("#E8A434" if i % 4 == 1 else ("#A82C26" if i % 4 == 2 else "#E2762E"))
        c.ellipse("ground_surface", px, py, 2.2 + (i % 2) * 0.9, 1.0 + (i % 2) * 0.25, col, a=0.84)


def build_cambridge() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/boston/cambridge",
        name="Cambridge",
        subtitle="Harvard Yard · Brattle St · MA",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_distant_cambridge(c)
    _draw_georgian_hall_and_memorial_spire(c)
    _draw_sides_kiosk_and_johnston_gate(c)
    _draw_yard_lawn_props_and_maples(c)
    return c.to_scene_dict()
