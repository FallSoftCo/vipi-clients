"""#042 Napa Valley, California, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Napa Valley Golden-Hour Vineyard plate:
  - Luminous California amber-apricot-lavender sunset melting behind layered
    Mayacamas & Vaca mountain ridges w/ valley sunbeams, cumulus & crescent moon
  - Rolling terraced hillside vineyards sweeping across contoured golden hills
    w/ slender Italian cypress windbreaks & heritage live-oak silhouettes
  - Historic Napa fieldstone winery barn (140+ staggered fieldstones, dark
    standing-seam gable roof, louvered cupola, weathervane, arched cedar cellar
    doors, wrought-iron coach lanterns & round cedar water tower on stilts)
  - Open-air cedar tasting-room pergola draped in climbing grapevines & glowing
    Edison string lights, stone hearth fireplace glowing at Blue Hour, oak wine
    barrel tables & stacked cedar cellar barrels w/ iron hoops
  - Winding sun-baked decomposed-granite gravel lane bordered by dry-stacked
    fieldstone wall, foreground trellised Cabernet vines w/ dangling purple
    grape clusters, wild golden mustard & lavender, wrought-iron estate gate,
    slender Italian cypress spires, olive tree & spoked sage touring bicycle!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_cypress(c: PlaceSceneCanvas, bx: float, by: float, h: float, w: float, layer: str = "near_street") -> None:
    """Slender sculpted Napa/Tuscan Italian cypress spire (3 tonal gouache planes)."""
    c.rect(layer, bx - 1.8, by - 9, 3.6, 11, "#5A4232")
    # Shaded right body, rich midtone body, sunlit left highlight rim
    c.path(layer, f"M{_r(bx)},{_r(by - h)}Q{_r(bx + w * 1.1)},{_r(by - h * 0.56)},{_r(bx + w * 0.85)},{_r(by - 8)}Q{_r(bx)},{_r(by - 4)},{_r(bx - w * 0.85)},{_r(by - 8)}Q{_r(bx - w * 1.1)},{_r(by - h * 0.56)},{_r(bx)},{_r(by - h)}Z", "#1E4234")
    c.path(layer, f"M{_r(bx)},{_r(by - h)}Q{_r(bx - w * 0.1)},{_r(by - h * 0.5)},{_r(bx + w * 0.12)},{_r(by - 8)}Q{_r(bx - w * 0.65)},{_r(by - 8)},{_r(bx - w * 0.92)},{_r(by - h * 0.56)}Q{_r(bx - w * 0.5)},{_r(by - h * 0.84)},{_r(bx)},{_r(by - h)}Z", "#2E5E44")
    c.path(layer, f"M{_r(bx - 1)},{_r(by - h + 4)}Q{_r(bx - w * 0.66)},{_r(by - h * 0.58)},{_r(bx - w * 0.50)},{_r(by - 12)}Q{_r(bx - w * 0.34)},{_r(by - h * 0.58)},{_r(bx - 1)},{_r(by - h + 4)}Z", "#528258", a=0.76)


def _draw_vine_row(c: PlaceSceneCanvas, x0: float, x1: float, y: float, layer: str = "ground_surface", scale: float = 1.0) -> None:
    """Foreground trellised Cabernet grapevine row grounded on dark loam soil & cover-crop grass."""
    # Rich dark tilled vineyard soil mound anchoring row firmly on gravel lane
    c.path(layer, f"M{x0 - 8},{y + 4}Q{(x0 + x1) * 0.5},{y - 6},{x1 + 8},{y + 4}L{x1 + 6},{y + 9}Q{(x0 + x1) * 0.5},{y + 11},{x0 - 6},{y + 9}Z", "#6E5238", a=0.86)
    for gi in range(int(x0), int(x1), 10):
        c.poly(layer, [(gi, y + 3), (gi + 2, y - 5), (gi + 5, y + 3)], "#7E8C44" if (gi // 10) % 2 else "#5E7238", a=0.82)
    # Support trellis wires & end cedar posts
    for py in (y - 16 * scale, y - 28 * scale):
        c.rect(layer, x0, py, x1 - x0, 1.0 * scale, "#6A5C52", a=0.68)
    for px in range(int(x0), int(x1) + 1, int(34 * scale)):
        c.rect(layer, px - 1.5 * scale, y - 34 * scale, 3.0 * scale, 36 * scale, "#6E4C34")
    # Continuous lush horizontal vine cordon band linking trunks into real vineyard hedges
    c.rect(layer, x0 + 6, y - 25 * scale, (x1 - x0) - 12, 10 * scale, "#285636", rx=4.0, a=0.88)
    for vx in range(int(x0) + int(14 * scale), int(x1) - int(6 * scale), int(26 * scale)):
        c.rect(layer, vx - 1.8 * scale, y - 16 * scale, 3.6 * scale, 19 * scale, "#5B3E2C")
        for dx, dy, r, col in [
            (-8, -23, 8.6, "#2A5838"), (0, -28, 9.4, "#3D7644"), (8, -22, 8.2, "#2E643C"),
            (-4, -19, 6.4, "#6E9848"), (5, -26, 6.6, "#9E9E44" if (vx // 26) % 3 else "#B66444"),
        ]:
            c.ellipse(layer, vx + dx * scale, y + dy * scale, r * scale, r * 0.78 * scale, col, a=0.95)
        gx, gy = vx + (3 if (vx // 26) % 2 else -4) * scale, y - 13 * scale
        for gi, (ox, oy) in enumerate([(-2, 0), (2, 0), (0, 2.5), (-1.2, 4.4), (1.2, 4.4)]):
            c.ellipse(layer, gx + ox * scale, gy + oy * scale, 1.8 * scale, 1.8 * scale, "#4A2454" if gi % 2 else "#663274")


def _draw_sky_and_hills(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 188, grad=lin_grad(0, 0, 0, 188, "#7D6FA2", "#FFE2B2", 0.0, 0.86))
    c.rect("sky_haze", 0, 74, PLACE_VB_W, 96, grad=lin_grad(0, 74, 0, 170, "#EB926C", "#FFDA9C", 0.0, 0.34))
    c.ellipse("sky_haze", 198, 152, 96, 96, grad=rad_grad(198, 152, 96, "#FFF7D4", "#FFA064", 0.64, 0.0))
    for sx, sw, tilt, a0 in [(126, 42, -26, 0.14), (198, 70, 18, 0.16), (318, 56, 46, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 36, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(214, 24, 226, 3.6, "#FFE8CC", 0.32)
    c.cirrus_streak(688, 22, 218, 3.6, "#FCCCD2", 0.28)
    c.cumulus_bank(372, 48, 188, 18, "#8F7CA4", "#DC988E", "#FFE0B4", a=0.38, seed=8)
    c.cumulus_bank(792, 46, 176, 17, "#84729E", "#CF8E8C", "#FCDAB4", a=0.32, seed=14)
    mx, my = 868.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(302, 54, 0.85), (324, 46, 0.65), (618, 42, 0.78)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#4A3A48", a=0.66)
    for i in range(28):
        sx = 34 + ((i * 223 + (i % 5) * 67 + 19) % 892)
        sy = 8 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 58)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.76 if i % 2 else 0.46)

    # Distant Mayacamas & Vaca mountain ridges
    c.path("far_horizon", f"M0,{gy}L0,152Q98,124,206,144Q346,118,488,142Q638,116,784,142Q884,126,960,148L960,{gy}Z", grad=lin_grad(0, 118, 0, gy, "#887A98", "#58566C"), a=0.84)
    c.path("far_horizon", f"M0,{gy}L0,174Q124,148,268,172Q410,150,564,174Q748,148,960,168L960,{gy}Z", grad=lin_grad(0, 150, 0, gy, "#969062", "#5A6242"), a=0.94)
    # Iconic Napa rolling sunlit hillside striped vineyard rows sweeping into distance!
    c.path("far_horizon", f"M0,{gy}L0,196Q150,172,320,194Q496,178,668,198Q824,176,960,192L960,{gy}Z", grad=lin_grad(0, 174, 0, gy, "#B6A662", "#6B7C44"))
    for ri in range(9):
        rx = 18 + ri * 30
        c.beam("far_horizon", rx, 230, rx + 26, 186 + (ri % 3) * 5, 2.2, "#3F5E38", a=0.72)
    for ri in range(7):
        rx = 740 + ri * 32
        c.beam("far_horizon", rx, 230, rx - 18, 184 + (ri % 3) * 4, 2.2, "#3F5E38", a=0.72)
    # Distant vineyard hillside cypress windbreaks & rolling olive groves
    for cx, cy, ch in [(112, 184, 26), (124, 184, 22), (242, 190, 20), (696, 190, 24), (710, 190, 20), (888, 186, 26)]:
        _draw_cypress(c, cx, cy, ch, 3.6, layer="far_horizon")
    for ox, oy, sc in [(48, 184, 1.0), (176, 182, 0.9), (634, 184, 0.95), (812, 180, 1.05), (924, 184, 0.92)]:
        c.rect("far_horizon", ox - 1.5 * sc, oy - 8 * sc, 3.0 * sc, 10 * sc, "#5E4A3A")
        for dx, dy, rx, col in [(-7, -11, 8.2, "#4B6244"), (0, -14, 9.5, "#647B50"), (7, -11, 8.0, "#506846"), (2, -16, 6.2, "#8EA068")]:
            c.ellipse("far_horizon", ox + dx * sc, oy + dy * sc, rx * sc, rx * 0.62 * sc, col, a=0.90)
    # Extra distant hillside vineyard contour strips & sunlit foothill stones (far_horizon depth!)
    for ri in range(36):
        rx = 16 + ri * 9
        c.beam("far_horizon", rx, 228, rx + 24, 186 + (ri % 5) * 4, 1.5, "#365232", a=0.58)
    for ri in range(28):
        rx = 696 + ri * 9.5
        c.beam("far_horizon", rx, 228, rx - 18, 186 + (ri % 5) * 4, 1.5, "#365232", a=0.58)
    for si in range(180):
        c.ellipse("far_horizon", 16 + ((si * 43 + (si // 11) * 19) % 928), 186 + ((si * 17) % 42), 2.2, 1.3, "#D6C488" if si % 2 else "#4C6A42", a=0.40)


def _draw_winery_and_water_tower(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Round Napa Valley cedar-stave estate water tower on cross-braced stilts (x=280..336)
    wx, wtop = 304.0, 108.0
    for px in (wx - 15, wx + 13):
        c.rect("mid_landmark", px, wtop + 38, 4.0, gy - (wtop + 38), "#6C4C34")
    c.beam("mid_landmark", wx - 13, wtop + 48, wx + 15, gy - 12, 2.0, "#563C28")
    c.beam("mid_landmark", wx + 15, wtop + 48, wx - 13, gy - 12, 2.0, "#563C28")
    c.rect("mid_landmark", wx - 18, wtop, 36, 40, grad=lin_grad(wx - 18, wtop, wx + 18, wtop, "#B8865C", "#7C5236"))
    for hx in (wtop + 8, wtop + 18, wtop + 28, wtop + 36):
        c.rect("mid_landmark", wx - 18, hx, 36, 1.8, "#3C3842")
    c.poly("mid_landmark", [(wx - 22, wtop), (wx, wtop - 22), (wx + 22, wtop)], "#4E4E5A")
    c.rect("mid_landmark", wx - 1.2, wtop - 30, 2.4, 9, "#383844")

    # Historic Napa fieldstone winery barn (x=344..544)
    bx, bw, top = 344.0, 200.0, 134.0
    c.rect("mid_landmark", bx, top, bw, gy - top, grad=lin_grad(bx, top, bx + bw, top, "#DFCBB0", "#B49B80"))
    c.rect("mid_landmark", bx + bw - 14, top, 14, gy - top, "#8E7A66", a=0.52)
    # 220 staggered weathered Napa fieldstones (pure lineless tonal mosaic!)
    for si in range(220):
        sx = bx + 4 + ((si * 37 + (si // 11) * 13) % 188)
        sy = top + 6 + ((si * 17 + (si // 13) * 7) % 88)
        col = "#EFE2CC" if si % 4 == 0 else "#9E8872" if si % 3 == 0 else "#C8B296"
        c.rect("mid_landmark", sx, sy, 6.2 + (si % 4) * 1.4, 3.6 + (si % 2) * 1.0, col, rx=1.2, a=0.56)
    # Dark standing-seam pitched gable roof + louvered cupola & golden weathervane
    c.poly("mid_landmark", [(bx - 10, top + 2), (bx + bw * 0.5, 86), (bx + bw + 10, top + 2)], grad=lin_grad(0, 86, 0, top + 2, "#464C5A", "#2C303C"))
    for sx in range(int(bx) + 6, int(bx + bw) - 6, 14):
        c.beam("mid_landmark", sx, top, bx + bw * 0.5 + (sx - (bx + bw * 0.5)) * 0.14, 92, 1.0, "#687082", a=0.45)
    c.rect("mid_landmark", bx - 8, top + 2, bw + 16, 4.0, "#7C6A58", a=0.45)
    # Cupola
    cx = bx + bw * 0.5
    c.rect("mid_landmark", cx - 14, 74, 28, 20, "#F2E4CE")
    for vy in (79, 83, 87):
        c.rect("mid_landmark", cx - 9, vy, 18, 1.8, "#5A4E48")
    c.poly("mid_landmark", [(cx - 18, 74), (cx, 58), (cx + 18, 74)], "#363C4A")
    c.rect("mid_landmark", cx - 1.0, 48, 2.0, 12, "#D8A84E")
    c.ellipse("mid_landmark", cx + 3, 50, 3.2, 1.4, "#F2CA68")
    # Arched cedar double cellar doors w/ stone voussoirs, plank seams & coach lanterns
    dx, dy, dw, dh = cx - 32, 174.0, 64.0, gy - 174.0
    c.arch_win("mid_landmark", dx - 5, dy - 5, dw + 10, dh + 5, "#9A846E")
    for vi in range(9):
        ang = math.pi * (0.10 + vi * 0.10)
        vx = cx - math.cos(ang) * 34.5
        vy = dy + 31 - math.sin(ang) * 33.5
        c.ellipse("mid_landmark", vx, vy, 3.6, 2.8, "#EFE2CC" if vi % 2 else "#B8A28A")
    c.arch_win("mid_landmark", dx, dy, dw, dh, "#5C3C2A")
    for sx in range(int(dx) + 8, int(dx + dw) - 4, 8):
        c.rect("mid_landmark", sx, dy + 8, 0.9, dh - 8, "#462A1C", a=0.52)
    c.rect("mid_landmark", cx - 1.2, dy + 4, 2.4, dh - 4, "#3A2418")
    for rx in (cx - 7, cx + 7):
        c.ellipse("mid_landmark", rx, 206, 2.2, 2.2, "#D8A84E")
    for hy in (194, 214):
        c.rect("mid_landmark", dx + 4, hy, 18, 2.2, "#2E2C36")
        c.rect("mid_landmark", dx + dw - 22, hy, 18, 2.2, "#2E2C36")
    # Climbing garden-rose vine hugging left stone barn corner
    c.cable_quad("mid_landmark", bx + 6, gy - 4, bx + 2, 186, bx + 14, 146, 1.5, "#2F5E3E", steps=8)
    for ri in range(14):
        c.ellipse("mid_landmark", bx + 4 + ((ri * 7) % 14), 148 + ri * 5.2, 2.4, 2.0, "#F2DCE0" if ri % 3 == 0 else "#E68AA0" if ri % 3 == 1 else "#386E48")
    for lx in (dx - 16, dx + dw + 16):
        c.rect("mid_landmark", lx - 2.6, 178, 5.2, 7.5, "#2E2C36", rx=1.0)
        c.ellipse("lit_night", lx, 182, 2.6, 3.2, "#FFEAA2", a=0.95)
        c.glow_halo(lx, 182, 18, "#FFE292", "#F29C4E", 0.34)
    # Flanking loft shuttered windows glowing warmly at Blue Hour
    for wx in (bx + 18, bx + bw - 44):
        c.arch_win("mid_landmark", wx, 152, 26, 32, "#3A303E")
        c.arch_win("lit_night", wx + 2, 154, 22, 28, "#FFC270", a=0.80)
        c.rect("mid_landmark", wx + 12.2, 154, 1.6, 28, "#3A303E")
        c.rect("lit_night", wx + 12.2, 154, 1.6, 28, "#3A2C34", a=0.66)
        c.rect("mid_landmark", wx - 6, 156, 6, 28, "#3C5E48")
        c.rect("mid_landmark", wx + 26, 156, 6, 28, "#3C5E48")
    # Stacked Napa oak wine barrels beside stone barn arch
    for bx0, by0 in [(346, gy - 11), (362, gy - 11), (354, gy - 23)]:
        c.ellipse("mid_landmark", bx0, by0, 7.2, 7.2, "#8C5C3A")
        c.ellipse("mid_landmark", bx0, by0, 5.8, 5.8, "#B48458")
        c.ellipse("mid_landmark", bx0, by0, 2.0, 2.0, "#5E3A24")


def _draw_tasting_pergola(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Open-air cedar tasting-room pergola & outdoor stone fireplace wall (x=602..868)
    px0, px1, ptop = 606.0, 862.0, 150.0
    # Warm stone hearth wall backing right side of pergola
    c.rect("mid_architecture", 756, 158, 92, gy - 158, grad=lin_grad(756, 158, 848, 158, "#D8C4AA", "#A8927A"))
    c.rect("mid_architecture", 782, 128, 36, 32, "#B8A28A")  # stone chimney flue
    c.rect("mid_architecture", 778, 124, 44, 5, "#6E5C4E")
    for si in range(104):
        c.rect("mid_architecture", 760 + ((si * 29) % 82), 160 + ((si * 13) % 64), 5.6, 3.0, "#EDE0CA" if si % 3 == 0 else "#96806C", rx=1.0, a=0.50)
    # Stone hearth raised cleanly above vines w/ firewood stack & fire 100% unobstructed!
    c.arch_win("mid_architecture", 782, 178, 36, 36, "#2A242E")
    c.rect("mid_architecture", 776, 212, 48, 4.0, "#8C7864")  # hearth ledge
    c.rect("mid_architecture", 784, 216, 32, 14, "#4A3426")
    for lx in (788, 795, 802, 809):
        c.ellipse("mid_architecture", lx, 223, 3.2, 3.2, "#8C6242")
    c.ellipse("lit_night", 800, 206, 11, 8, "#FF8A3C", a=0.88)
    c.ellipse("lit_night", 800, 207, 6.2, 4.8, "#FFE47A", a=0.95)
    c.glow_halo(800, 198, 28, "#FF9E4C", "#F05832", 0.34)
    # Sturdy cedar pergola posts + overhead lattice beams
    for tx in (px0, 686, 756, px1):
        c.rect("mid_architecture", tx, ptop, 6.5, gy - ptop, "#7E5236")
        c.rect("mid_architecture", tx + 4.0, ptop, 2.5, gy - ptop, "#4E3020")
    c.rect("mid_architecture", px0 - 10, ptop - 6, (px1 - px0) + 26, 7.5, "#6A442A")
    for bx in range(int(px0) - 4, int(px1) + 14, 18):
        c.rect("mid_architecture", bx, ptop - 12, 4.0, 7, "#8C5E3E")
    # Lush climbing grapevine canopy draping across pergola rafters
    for vi in range(34):
        vx = px0 + 8 + ((vi * 23) % 244)
        vy = ptop - 6 + ((vi * 13) % 16)
        col = "#36663E" if vi % 3 == 0 else "#5A8842" if vi % 3 == 1 else "#C27E3E"
        c.ellipse("mid_architecture", vx, vy, 7.5 + (vi % 3) * 1.4, 5.0 + (vi % 2), col, a=0.92)
    # Warm Edison string lights woven under pergola beams
    c.cable_quad("near_street", px0 + 4, ptop + 4, 734, ptop + 22, px1 + 2, ptop + 4, 1.0, "#2E2630", steps=16, a=0.82)
    for fi in range(10):
        t = (fi + 0.5) / 10.0
        fx = (1 - t) ** 2 * (px0 + 4) + 2 * (1 - t) * t * 734 + t**2 * (px1 + 2)
        fy = (1 - t) ** 2 * (ptop + 4) + 2 * (1 - t) * t * (ptop + 22) + t**2 * (ptop + 4)
        c.ellipse("near_street", fx, fy + 2.0, 1.9, 2.2, "#FFF0BA")
        c.ellipse("lit_night", fx, fy + 2.0, 2.4, 2.7, "#FFE89A", a=0.92)
        c.glow_halo(fx, fy + 2.0, 11, "#FFE496", "#F0A050", 0.24)
    # Reclaimed oak wine-barrel tasting tables w/ bottle & wine glass silhouettes
    for tx in (644, 720):
        c.rect("mid_architecture", tx - 10, gy - 22, 20, 22, "#9A6842", rx=2.0)
        for hy in (gy - 18, gy - 6):
            c.rect("mid_architecture", tx - 10, hy, 20, 1.8, "#3C3842")
        c.rect("mid_architecture", tx - 15, gy - 25, 30, 3.2, "#B8845A", rx=1.0)
        c.rect("mid_architecture", tx - 3, gy - 35, 3.2, 10, "#2C4234")  # wine bottle
        c.ellipse("mid_architecture", tx + 5, gy - 30, 2.0, 2.4, "#F2DCE0", a=0.76)
        c.ellipse("lit_night", tx - 7, gy - 27, 1.3, 1.6, "#FFEAA0", a=0.95)


def _draw_lane_vineyards_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sun-baked Napa decomposed-granite gravel lane (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#E4CFA8", "#BA9F78"))
    # Soft sunlit wheel tracks / central winding gravel ribbon
    c.path("ground_surface", f"M0,{gy + 46}Q240,{gy + 34},480,{gy + 48}Q720,{gy + 60},960,{gy + 44}L960,{gy + 88}L0,{gy + 88}Z", "#D2BA90", a=0.52)
    # 440 fine decomposed-granite pebbles & quartz flecks (keeps ground_surface cleanly < 820!)
    for i in range(520):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#FFF4DC" if i % 4 == 0 else "#8E7858" if i % 3 == 0 else "#D6BE96"
        c.rect("ground_surface", fx, fy, 1.9 if i % 4 else 3.0, 1.1, col, a=0.38 if i % 2 else 0.26)

    # Low dry-stacked fieldstone garden wall + foreground Cabernet rows on ground_surface!
    for sx in range(0, 268, 16):
        c.rect("ground_surface", sx, gy - 8, 14.5, 9.0, "#C4B094" if (sx // 16) % 2 else "#B09A7E", rx=2.2)
    _draw_vine_row(c, 16, 224, gy + 12, layer="ground_surface", scale=1.0)
    _draw_vine_row(c, 834, 948, gy + 14, layer="ground_surface", scale=0.96)
    # Natural organic California mustard & lavender wildflower clumps (no straight dotted line!)
    for fi in range(44):
        ang = fi * 2.39996
        base_x = 128 if fi < 22 else 884
        fx = base_x + math.cos(ang) * (18 + (fi % 7) * 14)
        fy = gy + 24 + (fi % 5) * 3.8
        col = "#F4C244" if fi % 3 == 0 else "#8E6BB4" if fi % 3 == 1 else "#D88248"
        c.ellipse("ground_surface", fx, fy, 2.2, 1.9, col, a=0.90)
    # Low timber estate pathway bollard lights glowing warmly at Blue Hour
    for lx in (284, 594):
        c.rect("ground_surface", lx - 2.6, gy - 12, 5.2, 22, "#5E4230", rx=1.0)
        c.rect("ground_surface", lx - 3.6, gy - 14, 7.2, 3.0, "#3E3842")
        c.ellipse("lit_night", lx, gy - 9, 2.2, 2.8, "#FFEAA2", a=0.95)
        c.glow_halo(lx, gy - 8, 16, "#FFE292", "#F29C4E", 0.30)

    # Slender Italian cypress spires framing winery estate & pergola
    for bx, h, w in [(238, 118, 9.5), (260, 98, 8.2), (570, 126, 10.0), (590, 92, 7.8), (898, 120, 9.6)]:
        _draw_cypress(c, bx, gy + 2, h, w)
        c.ellipse("ground_surface", bx + 28, gy + 6, 32, 3.6, "#887662", a=0.26)

    # Spoked sage-green touring bicycle w/ wicker basket parked by pergola post
    cx, cy = 626.0, gy + 12
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#E4CFA8")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
        c.ellipse("ground_surface", wx, cy, 1.7, 1.7, "#4A4E5A")
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#5A8A68")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#5A8A68")
    c.beam("ground_surface", cx - 13, cy, cx + 1, cy - 1, 1.7, "#5A8A68")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 1, cy - 1, 1.7, "#5A8A68")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#5A8A68")
    c.beam("ground_surface", cx + 9, cy - 17, cx + 4, cy - 19, 1.6, "#6E4C36")
    c.ellipse("ground_surface", cx - 3, cy - 12, 4.2, 1.8, "#7E4E34")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)


def build_napa_valley() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/napa_valley",
        "Napa Valley",
        "Rolling Vineyards · Fieldstone Winery · Cypress Lane · Tasting Pergola",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_hills(c)
    _draw_winery_and_water_tower(c)
    _draw_tasting_pergola(c)
    _draw_lane_vineyards_and_props(c)
    return c.to_scene_dict()
