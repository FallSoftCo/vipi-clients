"""#034 Los Angeles, California, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Hollywood & Griffith Observatory museum plate:
  - Electric LA peach-rose-magenta sunset shafts, coastal cumulus, crescent moon
    & twinkling Mid-Century hillside bungalows nestled in layered chaparral
  - Crisp white hillside HOLLYWOOD sign w/ steel support struts on Mount Lee +
    grounded Art-Deco GRIFFITH OBSERVATORY (3 ribbed oxidized verdigris domes,
    pilasters, terrace balustrade, switchback trail & glowing rotunda)
  - 6 soaring slender Mexican fan palms w/ notched fan blades, golden skirt
    shags & ringed trunks framing both landmarks cleanly
  - Hero Mid-Century GOOGIE Diner (boomerang roof w/ glowing teal neon edge,
    Palos Verdes flagstone pier, red vinyl stools, milkshake/pie counter,
    hanging pendants, checkerboard floor glimpse & starburst CAFE neon pylon)
  - Classic Art-Deco HOLLYWOOD Movie Palace (sunburst crown, stepped fins,
    vertical blade sign, dual-row chased marquee bulbs, framed poster vitrines,
    velvet stanchions & unobstructed octagonal ticket booth) + Spanish Colonial
    corner shop w/ barrel tiles, shelves & cascading magenta bougainvillea
  - Terrazzo Walk-of-Fame star sidewalk, Bird-of-Paradise planters, fluted
    silver LA heritage streetlamps, parking meter, zebra crosswalk, textured
    asphalt w/ twilight glints & 1958 coral-cream swept-fin convertible cruiser!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas

_SIGN_FONT: dict[str, str] = {
    "H": "#.#|#.#|###|#.#|#.#", "O": "###|#.#|#.#|#.#|###", "L": "#..|#..|#..|#..|###",
    "Y": "#.#|#.#|.#.|.#.|.#.", "W": "#.#|#.#|###|###|#.#", "D": "##.|#.#|#.#|#.#|##.",
    "C": "###|#..|#..|#..|###", "A": ".#.|#.#|###|#.#|#.#", "F": "###|#..|##.|#..|#..",
    "E": "###|#..|##.|#..|###",
}


def _block_word(c: PlaceSceneCanvas, layer: str, text: str, x0: float, y0: float, px: float, gap: float, col: str, slope: float = 0.0, a: float = 1.0) -> None:
    for idx, ch in enumerate(text):
        packed = _SIGN_FONT.get(ch)
        if not packed:
            continue
        bx, by = x0 + idx * (3.0 * px + gap), y0 + idx * slope
        for ry, row in enumerate(packed.split("|")):
            rx = 0
            while rx < 3:
                if row[rx] == "#":
                    end = rx + 1
                    while end < 3 and row[end] == "#":
                        end += 1
                    c.rect(layer, bx + rx * px, by + ry * px, (end - rx) * px, px * 1.06, col, a=a)
                    rx = end
                else:
                    rx += 1


def _draw_fan_palm(c: PlaceSceneCanvas, bx: float, by: float, tx: float, ty: float, scale: float = 1.0) -> None:
    """Preserved verbatim for #035 DTLA compatibility (zero unintended sibling drift!)."""
    mx, my = (bx + tx) * 0.5 + (8.0 if tx >= bx else -8.0) * scale, (by + ty) * 0.5
    pts_l, pts_r = [], []
    steps = 12
    for i in range(steps + 1):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * bx + 2 * mt * t * mx + t * t * tx
        py = mt * mt * by + 2 * mt * t * my + t * t * ty
        half = (3.0 * (1.0 - t * 0.52)) * scale
        pts_l.append((px - half, py))
        pts_r.append((px + half, py))
    c.poly("near_street", pts_l + list(reversed(pts_r)), grad=lin_grad(bx - 3, by, tx + 3, ty, "#6C5248", "#3E2E34"))
    c.poly("near_street", [(tx - 6.5 * scale, ty + 14 * scale), (tx, ty + 2 * scale), (tx + 6.5 * scale, ty + 14 * scale)], "#6E4C36")
    for dx, dy, cx_o, cy_o, col in [
        (-28, 12, -14, -4, "#284438"), (-30, -2, -14, -14, "#365C48"), (-18, -18, -8, -22, "#4C7654"),
        (0, -24, 0, -28, "#5A8458"), (18, -18, 8, -22, "#467050"), (30, -2, 14, -14, "#325644"), (28, 12, 14, -4, "#243F34"),
    ]:
        c.path("near_street", f"M{_r(tx)},{_r(ty)}Q{_r(tx + cx_o * scale)},{_r(ty + cy_o * scale)},{_r(tx + dx * scale)},{_r(ty + dy * scale)}Q{_r(tx + cx_o * 0.7 * scale)},{_r(ty + (cy_o + 9) * scale)},{_r(tx)},{_r(ty + 2 * scale)}Z", col)


def _draw_la_fan_palm(c: PlaceSceneCanvas, bx: float, by: float, tx: float, ty: float, scale: float = 1.0) -> None:
    """Upgraded v6.2 Mexican fan palm w/ ringed trunk, skirt shag & feathered fan blades."""
    mx, my = (bx + tx) * 0.5 + (8.0 if tx >= bx else -8.0) * scale, (by + ty) * 0.5
    pts_l, pts_r = [], []
    steps = 12
    for i in range(steps + 1):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * bx + 2 * mt * t * mx + t * t * tx
        py = mt * mt * by + 2 * mt * t * my + t * t * ty
        half = (3.1 * (1.0 - t * 0.52)) * scale
        pts_l.append((px - half, py))
        pts_r.append((px + half, py))
    c.poly("near_street", pts_l + list(reversed(pts_r)), grad=lin_grad(bx - 3, by, tx + 3, ty, "#785C52", "#3C2C34"))
    for i in range(2, steps, 2):
        t = i / steps
        mt = 1.0 - t
        c.rect("near_street", (mt * mt * bx + 2 * mt * t * mx + t * t * tx) - 2.0 * scale, mt * mt * by + 2 * mt * t * my + t * t * ty, 4.0 * scale, 1.1 * scale, "#2E2026", a=0.45)
    c.poly("near_street", [(tx - 7.0 * scale, ty + 14.5 * scale), (tx, ty + 1.5 * scale), (tx + 7.0 * scale, ty + 14.5 * scale)], "#6E4A34")
    c.poly("near_street", [(tx - 4.8 * scale, ty + 11.5 * scale), (tx, ty + 2.5 * scale), (tx + 4.8 * scale, ty + 11.5 * scale)], "#946A46", a=0.72)
    for dx, dy, cx_o, cy_o, col in [
        (-30, 12, -14, -4, "#264438"), (-32, -2, -15, -14, "#345A48"), (-19, -20, -8, -24, "#4A7454"),
        (0, -26, 0, -30, "#5C885A"), (19, -20, 8, -24, "#467050"), (32, -2, 15, -14, "#305444"),
        (30, 12, 14, -4, "#223E32"), (-20, 20, -10, 4, "#203A30"), (20, 20, 10, 4, "#203A30"),
    ]:
        ex, ey = tx + dx * scale, ty + dy * scale
        cx, cy = tx + cx_o * scale, ty + cy_o * scale
        c.path("near_street", f"M{_r(tx)},{_r(ty)}Q{_r(cx)},{_r(cy)},{_r(ex)},{_r(ey)}Q{_r(tx + cx_o * 0.7 * scale)},{_r(ty + (cy_o + 9) * scale)},{_r(tx)},{_r(ty + 2 * scale)}Z", col)
        # Subtle notched sunburst leaflet tips radiating from fan head
        for li in range(-1, 2):
            ang = math.atan2(ey - ty, ex - tx) + li * 0.16
            c.poly("near_street", [(ex - math.sin(ang) * 1.4, ey + math.cos(ang) * 1.4), (ex + math.sin(ang) * 1.4, ey - math.cos(ang) * 1.4), (ex + math.cos(ang) * 6.0 * scale, ey + math.sin(ang) * 6.0 * scale)], col)
    c.ellipse("lit_night", tx, ty + 4 * scale, 14 * scale, 7 * scale, grad=rad_grad(tx, ty + 4 * scale, 14 * scale, "#FFD688", "#E87A42", 0.22, 0.0))


def _draw_sky_hills_and_griffith(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 186, grad=lin_grad(0, 0, 0, 186, "#BA6276", "#FFDFAA", 0.0, 0.84))
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 84, grad=lin_grad(0, 68, 0, 152, "#E07882", "#FFD29E", 0.0, 0.30))
    c.ellipse("sky_haze", 492, 146, 104, 104, grad=rad_grad(492, 146, 104, "#FFF4CE", "#FF866A", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(330, 56, -24, 0.14), (492, 76, 18, 0.16), (642, 54, 42, 0.14)]:
        c.poly("sky_haze", [(sx - sw * 0.5, 166), (sx + sw * 0.5, 166), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE6C4", a=a0)
    c.cirrus_streak(196, 26, 232, 3.6, "#FFE2CC", 0.32)
    c.cirrus_streak(684, 22, 218, 3.8, "#FCC8C8", 0.28)
    c.cumulus_bank(338, 52, 194, 20, "#9E78A4", "#DE8C9C", "#FDE0B4", a=0.40, seed=2)
    c.cumulus_bank(748, 44, 168, 17, "#92709E", "#D68898", "#FCDAB2", a=0.34, seed=7)
    mx, my = 868.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.4)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.4)}Z", "#FFF5D8", a=0.88)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2C088", 0.26)
    for i in range(24):
        c.ellipse("lit_night", 44 + ((i * 189 + 29) % 872), 8 + ((i * 43 + 11) % 58), 1.0 if i % 3 else 1.5, 1.0 if i % 3 else 1.5, "#FFF7DE", a=0.72 if i % 2 else 0.48)

    # Layered chaparral Hollywood Hills, Mount Lee, switchback trail & foothill silhouettes
    c.path("far_horizon", "M0,228L0,148Q126,120,264,136Q384,114,478,120Q566,94,656,104Q768,122,878,138Q924,134,960,132L960,228Z", grad=lin_grad(0, 96, 0, 228, "#7D6678", "#423E4E"))
    c.path("far_horizon", "M304,186Q396,118,488,122Q544,138,572,186Z", "#6E5A6C", a=0.78)
    c.path("far_horizon", "M446,178Q542,110,646,106Q732,118,798,178Z", "#94727A", a=0.56)
    # Griffith Park switchback fire-road curving gently up to Observatory
    c.path("far_horizon", "M404,218Q462,196,522,184Q568,174,524,154Q580,172,534,188Q474,202,422,220Z", "#B8988A", a=0.38)
    # Mid-slope chaparral & coastal live-oak foliage tufts adding authentic foothills depth
    for i in range(44):
        cx_c = 286 + ((i * 53 + (i % 5) * 19) % 440)
        cy_c = 160 + ((i * 29) % 62)
        c.ellipse("far_horizon", cx_c, cy_c, 6.0 + (i % 4) * 2.2, 3.6 + (i % 3) * 1.4, ("#3A3C42", "#4E4A4C", "#5E5056")[i % 3], a=0.56)
    # Hollywood Hills terraced Mid-Century stucco bungalows w/ warm corner windows!
    for hx, hy, hw in [(352, 198, 18), (382, 186, 16), (424, 206, 20), (476, 194, 18), (528, 202, 22), (618, 192, 18), (664, 184, 16), (694, 204, 18), (336, 174, 14), (446, 168, 14), (642, 164, 14)]:
        c.rect("far_horizon", hx, hy, hw, 7.2, "#D8C8BE", a=0.78)
        c.rect("far_horizon", hx - 1.5, hy - 1.2, hw + 3, 2.0, "#54484E")
        c.rect("far_horizon", hx + 3, hy + 2.0, 5.2, 3.2, "#32303A")
        c.rect("lit_night", hx + 3.4, hy + 2.2, 4.4, 2.8, "#FFE292", a=0.86)
        c.rect("lit_night", hx + hw - 6, hy + 2.2, 3.4, 2.8, "#FFD680", a=0.76)

    # Iconic hillside HOLLYWOOD sign w/ subtle steel support struts on Mount Lee
    for lx_p in range(378, 452, 9):
        c.rect("far_horizon", lx_p, 134, 1.0, 7.0, "#3E363E", a=0.68)
    _block_word(c, "far_horizon", "HOLLYWOOD", 376, 128, 1.9, 2.2, "#FAF6EE", slope=-0.22, a=0.94)
    _block_word(c, "lit_night", "HOLLYWOOD", 376, 128, 1.9, 2.2, "#FFFFFF", slope=-0.22, a=0.82)
    c.glow_halo(414, 132, 34, "#FFE8C4", "#D89A88", 0.22)

    # Hero Art-Deco GRIFFITH OBSERVATORY grounded into Mount Hollywood!
    ox, oy = 568.0, 106.0
    c.poly("far_horizon", [(ox - 84, oy + 26), (ox - 64, oy + 4), (ox + 64, oy + 4), (ox + 86, oy + 26)], "#C8BEB2")
    c.path("far_horizon", f"M{_r(ox - 102)},{_r(oy + 36)}Q{_r(ox - 66)},{_r(oy + 8)},{_r(ox - 28)},{_r(oy + 18)}Q{_r(ox + 28)},{_r(oy + 12)},{_r(ox + 104)},{_r(oy + 36)}Z", fill="#504A58")
    # Terrace balustrade & entrance stairs
    c.rect("far_horizon", ox - 60, oy + 4, 120, 2.6, "#EAE2D4")
    for bx in range(int(ox - 54), int(ox + 56), 9):
        c.rect("far_horizon", bx, oy + 6.4, 2.0, 3.0, "#9E948A")
    c.rect("far_horizon", ox - 56, oy - 12, 112, 18, "#EFEAE0")
    c.rect("far_horizon", ox - 20, oy - 22, 40, 28, "#F8F3EA")
    for wx_o in (-48, -32, -12, 10, 30, 46):
        c.rect("far_horizon", ox + wx_o, oy - 8, 2.2, 11, "#C4BCB0")
    for wx_l in (-44, -26, 24, 42):
        c.rect("lit_night", ox + wx_l, oy - 6, 4.2, 6.2, "#FFE090", a=0.72)
    c.path("far_horizon", f"M{_r(ox - 16)},{_r(oy - 22)}Q{_r(ox - 15)},{_r(oy - 42)},{_r(ox)},{_r(oy - 43)}Q{_r(ox + 15)},{_r(oy - 42)},{_r(ox + 16)},{_r(oy - 22)}Z", grad=lin_grad(ox - 16, oy - 43, ox + 16, oy - 22, "#7CB0A4", "#3B6860"))
    for rib in (-8, -3, 3, 8):
        c.path("far_horizon", f"M{_r(ox + rib * 0.1)},{_r(oy - 42)}Q{_r(ox + rib * 1.1)},{_r(oy - 32)},{_r(ox + rib)},{_r(oy - 22)}", "#2F544E", a=0.34)
    for dx_d in (-40.0, 40.0):
        c.rect("far_horizon", ox + dx_d - 9, oy - 18, 18, 10, "#E8E0D2")
        c.path("far_horizon", f"M{_r(ox + dx_d - 9)},{_r(oy - 18)}Q{_r(ox + dx_d - 8)},{_r(oy - 30)},{_r(ox + dx_d)},{_r(oy - 31)}Q{_r(ox + dx_d + 8)},{_r(oy - 30)},{_r(ox + dx_d + 9)},{_r(oy - 18)}Z", grad=lin_grad(ox + dx_d - 9, oy - 31, ox + dx_d + 9, oy - 18, "#74A89E", "#38625B"))
    for bx_g, br in [(ox - 64, 9), (ox - 54, 7), (ox + 56, 8), (ox + 68, 9)]:
        c.ellipse("far_horizon", bx_g, oy + 6, br, br * 0.62, "#3E4A42")
    c.arch_win("lit_night", ox - 5, oy - 10, 10, 14, "#FFE292", a=0.92)
    c.glow_halo(ox, oy - 12, 34, "#FFE6A0", "#82C8BA", 0.34)


def _draw_googie_diner(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    dx, dw = 48.0, 260.0
    c.poly("mid_architecture", [(dx - 16, 126), (dx + 100, 146), (dx + dw + 24, 114), (dx + dw + 26, 124), (dx + 100, 156), (dx - 16, 136)], grad=lin_grad(dx - 16, 114, dx + dw + 26, 156, "#FAF4E8", "#CFC4B4"))
    c.poly("mid_architecture", [(dx - 16, 136), (dx + 100, 156), (dx + dw + 26, 124), (dx + dw + 12, 130), (dx + 100, 162), (dx - 4, 142)], "#347A76")
    # Glowing aqua neon edge tube hugging the boomerang roofline!
    c.beam("lit_night", dx - 10, 138, dx + 100, 158, 1.8, "#70F0E4", a=0.86)
    c.beam("lit_night", dx + 100, 158, dx + dw + 22, 126, 1.8, "#70F0E4", a=0.86)
    for s_off in range(18, 250, 22):
        sy_w = 140 + (16.0 * (s_off / 100.0) if s_off < 100 else 16.0 * (1.0 - (s_off - 100) / 160.0))
        c.ellipse("lit_night", dx + s_off, sy_w + 2, 2.4, 1.4, "#FFF4C8", a=0.82)
    # Palos Verdes flagstone anchor pier w/ subtle grain flecks
    c.rect("mid_architecture", dx + 4, 134, 48, gy - 134, "#CFC3B0")
    for row in range(12):
        sy = 136 + row * 8.0
        for ci in range(3):
            bw = 14.5 + ((row + ci) % 2) * 2.0
            c.rect("mid_architecture", dx + 5 + ci * 15.6, sy, min(bw, 45 - ci * 15.6), 6.2, ("#DFD4C2", "#B8AA94", "#C8BAA4")[(row + ci) % 3], rx=0.8)
    # Tilted wrap-around curtain glass + checkerboard floor glimpse + lived-in counter!
    c.poly("mid_architecture", [(dx + 52, 152), (dx + dw - 6, 134), (dx + dw - 18, gy), (dx + 52, gy)], "#2E545C")
    c.poly("lit_night", [(dx + 56, 156), (dx + dw - 12, 140), (dx + dw - 22, gy - 4), (dx + 56, gy - 4)], "#FFD680", a=0.82)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.90)]:
        for mx_w in (dx + 102, dx + 158, dx + 212):
            c.beam(lay, mx_w, 144, mx_w - 4, gy - 2, 2.2, "#24363C", a=al)
        for px_l in (dx + 80, dx + 132, dx + 188):
            c.rect(lay, px_l - 0.6, 150, 1.2, 18, "#2A2424", a=al)
            c.ellipse(lay, px_l, 169, 4.8, 2.6, "#FFF6D2", a=al)
        c.rect(lay, dx + 60, 206, 178, 5.0, "#EFE4D4", a=al)
        c.rect(lay, dx + 60, 211, 178, 13, "#347470", a=al)
        # Checkerboard retro diner floor edge tiles
        for ch_i in range(18):
            c.rect(lay, dx + 60 + ch_i * 9.8, 224, 9.8, 6.5, "#EFE8DC" if ch_i % 2 == 0 else "#2A282E", a=al * 0.85)
        # Glass cake dome, pie & retro chrome napkin dispensers on counter
        c.ellipse(lay, dx + 118, 202.5, 6.2, 4.6, "#D8EEF2", a=al * 0.72)
        c.rect(lay, dx + 113, 204.2, 10.0, 2.2, "#C88A46", a=al)
        for nd_x in (dx + 84, dx + 148, dx + 196):
            c.rect(lay, nd_x, 201.5, 4.2, 4.5, "#BCC4CC", rx=0.6, a=al)
        for sx_s in range(int(dx + 76), int(dx + 226), 24):
            c.rect(lay, sx_s - 5.5, 198, 11.0, 4.2, "#D64C42", rx=1.8, a=al)
            c.rect(lay, sx_s - 1.2, 202, 2.4, 28, "#C6C8CC", a=al)

    # Atomic Googie coral-and-teal starburst rooftop neon pylon + CAFE lettering
    px_s = dx + 24.0
    c.rect("mid_architecture", px_s - 3.0, 62, 6.0, 74, "#E86852")
    c.rect("mid_architecture", px_s + 2.0, 72, 2.2, 64, "#389C96")
    c.poly("mid_architecture", [(px_s - 24, 82), (px_s + 30, 68), (px_s + 26, 94), (px_s - 20, 100)], "#32908A")
    _block_word(c, "mid_architecture", "CAFE", px_s - 15, 81, 1.8, 2.2, "#FFF4CE")
    _block_word(c, "lit_night", "CAFE", px_s - 15, 81, 1.8, 2.2, "#FFFFFF", a=0.92)
    c.poly("mid_architecture", [(px_s, 48), (px_s + 3, 59), (px_s + 14, 62), (px_s + 3, 65), (px_s, 76), (px_s - 3, 65), (px_s - 14, 62), (px_s - 3, 59)], "#FFE89C")
    c.glow_halo(px_s, 62, 26, "#FFE894", "#FF7852", 0.52)
    c.glow_halo(px_s + 2, 86, 32, "#66E6DE", "#288882", 0.38)


def _draw_movie_palace_and_courtyard(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    mx, mw, mtop = 728.0, 144.0, 86.0
    c.rect("mid_architecture", mx, mtop + 18, mw, gy - (mtop + 18), grad=lin_grad(mx, mtop, mx + mw, mtop, "#F0BEA4", "#C88E7C"))
    # Stepped Art-Deco crown tower + radiating gold sunburst fan!
    c.rect("mid_architecture", mx + 36, mtop, 72, 24, "#F6CEB6")
    for ang_d in (-0.8, -0.4, 0.0, 0.4, 0.8):
        c.beam("mid_architecture", mx + 72, mtop + 22, mx + 72 + math.sin(ang_d) * 28, mtop + 22 - math.cos(ang_d) * 18, 2.0, "#EAB854", a=0.72)
    c.rect("mid_architecture", mx + 50, mtop - 16, 44, 18, "#E8A890")
    c.rect("mid_architecture", mx + 64, mtop - 28, 16, 14, "#3C9690")
    c.rect("mid_architecture", mx + 70.5, mtop - 42, 3.0, 15, "#F6D482")
    for fi_x in (mx + 14, mx + 26, mx + mw - 30, mx + mw - 18):
        c.rect("mid_architecture", fi_x, mtop + 24, 4.2, 118, "#3C9690" if fi_x % 2 else "#E87A64")
    # Stucco texture flecks & gold Art-Deco chevron medallions
    for bi in range(64):
        c.rect("mid_architecture", mx + 8 + ((bi * 31) % 126), mtop + 26 + ((bi * 17) % 112), 8.0 + (bi % 3) * 2.0, 2.8, "#F8D8C6" if bi % 2 else "#B87E6E", a=0.34)
    for cx_m in (mx + 48, mx + 96):
        c.poly("mid_architecture", [(cx_m - 6, 134), (cx_m, 128), (cx_m + 6, 134), (cx_m, 140)], "#EAB854", a=0.80)
    # Glowing trapezoid marquee canopy w/ DUAL-ROW chased golden bulbs!
    c.poly("mid_architecture", [(mx + 10, 164), (mx + mw - 10, 164), (mx + mw - 2, 182), (mx + 2, 182)], "#C8423E")
    c.rect("mid_architecture", mx + 12, 168, mw - 24, 10.5, "#FFF4DC", rx=1.2)
    c.rect("lit_night", mx + 14, 170, mw - 28, 6.5, "#FFF8E4", a=0.92)
    for row_t, rw_t in [(171.2, 86), (174.6, 62)]:
        c.rect("mid_architecture", mx + mw * 0.5 - rw_t * 0.5, row_t, rw_t, 1.5, "#3A2828", a=0.72)
    for bi in range(13):
        bx_m = mx + 8 + bi * 10.6
        for by_m in (165.8, 180.5):
            c.ellipse("mid_architecture", bx_m, by_m, 1.6, 1.6, "#FFE894")
            c.ellipse("lit_night", bx_m, by_m, 1.4, 1.4, "#FFFFFF", a=0.95)
            c.glow_halo(bx_m, by_m, 6.2, "#FFE28A", "#E88232", 0.34)
    # Backlit poster vitrines, velvet stanchions & unobstructed red-velvet ticket booth!
    c.rect("mid_architecture", mx + 16, 186, mw - 32, 46, "#322226")
    c.rect("lit_night", mx + 20, 190, mw - 40, 40, "#FFDC8C", a=0.80)
    for pv_x, pcol in [(mx + 20, "#386878"), (mx + mw - 36, "#C85A44")]:
        c.rect("mid_architecture", pv_x, 194, 16, 24, "#D8B058", rx=1.0)
        c.rect("mid_architecture", pv_x + 2, 196, 12, 20, pcol)
        c.rect("lit_night", pv_x + 2, 196, 12, 20, pcol, a=0.72)
    tx_b = mx + mw * 0.5 - 12
    c.rect("mid_architecture", tx_b, 200, 24, 32, "#A83232", rx=2.0)
    c.rect("mid_architecture", tx_b + 3, 204, 18, 14, "#2A2C34")
    c.rect("lit_night", tx_b + 4, 205, 16, 12, "#FFE6A0", a=0.88)
    c.rect("mid_architecture", tx_b - 2, 197, 28, 3.8, "#E8BA54", rx=1.0)
    c.rect("mid_architecture", mx - 14, 108, 14, 52, "#B83638", rx=2.2)
    c.rect("mid_architecture", mx - 12, 112, 10, 44, "#FFF4CE", rx=1.2)
    c.glow_halo(mx - 7, 134, 26, "#FF8A68", "#C82E36", 0.44)
    for dy_l in range(116, 152, 6):
        c.rect("mid_architecture", mx - 10, dy_l, 6, 2.4, "#8E2028", a=0.80)

    # Right Edge: Spanish Colonial Stucco Shopfront & Bougainvillea
    rx, rw, rt = 872.0, 90.0, 144.0
    c.rect("mid_architecture", rx, rt, rw, gy - rt, grad=lin_grad(rx, rt, rx + rw, rt, "#EABFA6", "#C89882"))
    c.rect("mid_architecture", rx - 2, rt - 4, rw + 4, 6.0, "#A84E3C")
    for tr in range(int(rx), 960, 8):
        c.ellipse("mid_architecture", tr + 3, rt + 2.5, 4.2, 2.6, "#8E3E2E")
    c.scalloped_awning("mid_architecture", rx + 10, rt + 32, 70, 10, 7, "#366E66", "#F6ECE0", "#1E1618")
    c.rect("mid_architecture", rx + 14, rt + 44, 62, 44, "#2A2C30")
    c.rect("lit_night", rx + 17, rt + 47, 56, 38, "#FFDC88", a=0.78)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.86)]:
        c.rect(lay, rx + 22, rt + 68, 46, 2.0, "#5C3C2A", a=al)
        for pi_x, pcol in [(rx + 28, "#C86246"), (rx + 42, "#3C7A72"), (rx + 56, "#D89A3E")]:
            c.rect(lay, pi_x, rt + 60, 7.2, 8.2, pcol, rx=1.4, a=al)
    c.path("mid_architecture", "M866,154Q878,128,904,132Q922,134,934,150Q914,154,894,146Q878,160,866,154Z", "#2B523B")
    for bx_b, by_b, br, col in [
        (874, 142, 6.2, "#9E2E52"), (886, 136, 7.2, "#C8426E"), (896, 144, 6.8, "#DF5E84"),
        (908, 138, 6.2, "#B83862"), (918, 146, 5.4, "#EC7A9C"), (872, 152, 4.8, "#D44C76"),
        (890, 146, 4.6, "#F494B2"), (904, 148, 4.2, "#E4688E"),
    ]:
        c.ellipse("mid_architecture", bx_b, by_b, br, br * 0.78, col)


def _draw_boulevard_palms_and_cruiser(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 28, grad=lin_grad(0, gy - 2, 0, gy + 26, "#D8CEC0", "#B4A89A"))
    for jx in range(0, 960, 68):
        c.rect("ground_surface", jx, gy - 2, 1.3, 27, "#8A8072", a=0.38)
    # Iconic coral-pink terrazzo Walk-of-Fame stars
    for sx_st in range(74, 920, 96):
        cy_st = gy + 11.5
        c.rect("ground_surface", sx_st - 11, cy_st - 6.5, 22, 13, "#4A4448", a=0.72, rx=1.2)
        pts = [(sx_st + math.cos(-math.pi * 0.5 + i * math.pi / 5.0) * (5.4 if i % 2 == 0 else 2.2) * 1.45, cy_st + math.sin(-math.pi * 0.5 + i * math.pi / 5.0) * (5.4 if i % 2 == 0 else 2.2) * 0.85) for i in range(10)]
        c.poly("ground_surface", pts, "#E6827C")
        c.ellipse("ground_surface", sx_st, cy_st, 1.4, 1.0, "#F6D478")
    # Rich quartz/granite terrazzo flecks across sidewalk & bougainvillea petals
    for i in range(260):
        c.rect("ground_surface", (i * 59 + (i % 7) * 13) % 956, gy + 1 + ((i * 13) % 23), 2.8 + (i % 3) * 1.1, 1.2, ("#EFE6D8", "#786E66", "#C8B8A8")[i % 3], a=0.36)
    for i in range(36):
        c.ellipse("ground_surface", 760 + ((i * 41) % 190), gy + 2 + ((i * 11) % 22), 2.0, 1.2, "#DE5882" if i % 2 else "#B83862", a=0.78)
    c.rect("ground_surface", 0, gy + 26, PLACE_VB_W, 4.0, "#7C7468")
    # Sunset Boulevard asphalt roadbed w/ zebra crosswalk, aggregate grain & wet glints
    c.rect("ground_surface", 0, gy + 30, PLACE_VB_W, 62, grad=lin_grad(0, gy + 30, 0, gy + 92, "#38333F", "#201E28"))
    for i in range(220):
        c.rect("ground_surface", (i * 73 + (i % 11) * 17) % 956, gy + 32 + ((i * 19) % 56), 2.6 + (i % 3) * 1.2, 1.2, "#544C5C" if i % 2 else "#181620", a=0.40)
    for cy_z in range(int(gy + 34), int(gy + 88), 9):
        c.rect("ground_surface", 698, cy_z, 34, 4.6, "#EDE6DA", a=0.52)
    for lx in range(36, 660, 88):
        c.rect("ground_surface", lx, gy + 60, 38, 3.0, "#EAB854", a=0.54)
    for lx in range(772, 928, 88):
        c.rect("ground_surface", lx, gy + 60, 38, 3.0, "#EAB854", a=0.54)
    for i in range(42):
        c.wave_glint("ground_surface", 40 + ((i * 83) % 880), gy + 36 + ((i * 17) % 48), 18 + (i % 4) * 8, 1.2, "#9A7E96", 0.24)

    # 6 Soaring v6.2 Mexican Fan Palms framing HOLLYWOOD sign & Griffith Observatory cleanly
    for bx, tx, ty, sc in [(26, 36, 48, 0.96), (322, 312, 42, 1.06), (358, 348, 66, 0.88), (464, 476, 54, 0.96), (656, 668, 44, 1.04), (702, 692, 72, 0.86)]:
        _draw_la_fan_palm(c, bx, gy, tx, ty, scale=sc)

    # Terrazzo Bird-of-Paradise Planters & Velvet Movie Palace Stanchions
    for px in (256.0, 686.0, 916.0):
        c.ellipse("ground_surface", px + 14, gy + 15, 16, 3.2, "#241926", a=0.28)
        c.rect("ground_surface", px, gy + 1, 28, 13, grad=lin_grad(px, gy, px + 28, gy, "#E8DFD2", "#BEB2A2"), rx=2.6)
        c.rect("ground_surface", px - 1.5, gy - 1.2, 31, 3.0, "#F6EFE4")
        for ang, col in [(-0.7, "#2E5E42"), (-0.25, "#3E7652"), (0.25, "#2C583E"), (0.7, "#447C56")]:
            c.beam("ground_surface", px + 14, gy - 2, px + 14 + math.sin(ang) * 18, gy - 2 - math.cos(ang) * 16, 2.8, col)
        for bx_f, col_f in [(8, "#F27A28"), (14, "#6E52A8"), (20, "#F49234")]:
            c.ellipse("ground_surface", px + bx_f, gy - 14.5, 3.2, 2.2, col_f)
    # Red velvet stanchion ropes flanking Movie Palace entrance
    for sx_v in (752.0, 772.0, 826.0, 846.0):
        c.rect("ground_surface", sx_v - 1.0, gy - 10, 2.0, 14, "#E2B854")
        c.ellipse("ground_surface", sx_v, gy - 10.5, 2.0, 2.0, "#F6D478")
    for x0, x1 in [(752.0, 772.0), (826.0, 846.0)]:
        c.cable_quad("ground_surface", x0, gy - 8, (x0 + x1) * 0.5, gy - 3, x1, gy - 8, 1.8, "#A82832", steps=10)

    # Vintage Parking Meter
    mx_p = 434.0
    c.rect("ground_surface", mx_p - 1.0, gy - 2, 2.0, 26, "#888E96")
    c.ellipse("ground_surface", mx_p, gy - 4, 4.2, 5.2, "#A8B0B8")
    c.ellipse("ground_surface", mx_p, gy - 5, 2.6, 2.6, "#2E343A")

    # Classic 1958 Coral-and-Cream Swept-Fin Vintage Convertible Cruiser
    cx, cy_c = 466.0, gy + 16.0
    c.ellipse("ground_surface", cx + 52, cy_c + 24, 58, 5.6, "#14101A", a=0.52)
    c.poly("ground_surface", [(cx - 4, cy_c + 2), (cx + 22, cy_c + 6), (cx + 98, cy_c + 6), (cx + 104, cy_c + 12), (cx + 100, cy_c + 20), (cx, cy_c + 20)], "#E46658")
    c.rect("ground_surface", cx + 2, cy_c + 12.5, 98, 6.2, "#FAF0E2", rx=2.0)
    c.rect("ground_surface", cx + 2, cy_c + 11.4, 99, 1.8, "#E8EEF0")
    c.poly("ground_surface", [(cx + 60, cy_c + 6), (cx + 69, cy_c - 6), (cx + 74, cy_c - 6), (cx + 66, cy_c + 6)], "#C4E6F0")
    c.beam("ground_surface", cx + 63, cy_c + 3, cx + 70, cy_c - 4, 1.4, "#FFFFFF", a=0.45)
    c.rect("ground_surface", cx + 30, cy_c, 15, 6.2, "#C88A56", rx=1.8)
    for wx in (cx + 22, cx + 80):
        c.ellipse("ground_surface", wx, cy_c + 20, 8.6, 8.6, "#1E1E24")
        c.ellipse("ground_surface", wx, cy_c + 20, 5.8, 5.8, "#F6F2E8")
        c.ellipse("ground_surface", wx, cy_c + 20, 3.0, 3.0, "#BCC2C6")
    c.ellipse("lit_night", cx + 101, cy_c + 11, 2.8, 2.8, "#FFF8D8")
    c.glow_halo(cx + 105, cy_c + 11, 24, "#FFE898", "#F0A838", 0.52)
    c.ellipse("lit_night", cx + 122, cy_c + 26, 36, 9, grad=rad_grad(cx + 122, cy_c + 26, 36, "#FFE694", "#E89A34", 0.24, 0.0))
    c.ellipse("lit_night", cx - 1, cy_c + 7, 2.6, 2.4, "#FF4A3E")
    c.glow_halo(cx - 5, cy_c + 7, 16, "#FF6454", "#B82228", 0.46)
    c.ellipse("lit_night", cx - 12, cy_c + 26, 22, 8, grad=rad_grad(cx - 12, cy_c + 26, 22, "#FF604E", "#881822", 0.22, 0.0))

    # Fluted Silver LA Heritage Double-Globe Streetlamps
    for lx in (316.0, 636.0, 718.0):
        c.poly("ground_surface", [(lx - 8, gy + 2), (lx + 8, gy + 2), (lx + 24, gy + 15), (lx + 6, gy + 17)], "#241926", a=0.22)
        c.rect("near_street", lx - 3.0, gy - 12, 6.0, 14, "#92969E", rx=1.2)
        c.rect("near_street", lx - 2.1, gy - 88, 4.2, 78, "#C2C6CE")
        c.rect("near_street", lx - 9.0, gy - 85, 18.0, 2.2, "#9A9FA8")
        for dx_g in (-8.2, 8.2):
            c.ellipse("near_street", lx + dx_g, gy - 90, 4.4, 5.2, "#FFF4D0")
            c.ellipse("lit_night", lx + dx_g, gy - 90, 3.0, 3.6, "#FFFFFF", a=0.88)
            c.glow_halo(lx + dx_g, gy - 90, 22, "#FFE498", "#E88232", 0.42)
        c.poly("lit_night", [(lx - 12, gy - 84), (lx + 12, gy - 84), (lx + 40, gy + 24), (lx - 40, gy + 24)], grad=lin_grad(lx, gy - 84, lx, gy + 24, "#FFD880", "#E88232", 0.12, 0.0))

    for sx, r_s, col, a0 in [(186, 102, "#FFD882", 0.26), (802, 92, "#FFD680", 0.28), (916, 48, "#FFD278", 0.22)]:
        c.ellipse("lit_night", sx, gy + 18, r_s, 18, grad=rad_grad(sx, gy + 18, r_s, col, "#E88232", a0, 0.0))


def build_la() -> dict[str, Any]:
    c = PlaceSceneCanvas(place_id="us/la", name="Los Angeles", subtitle="Griffith Observatory · Hollywood Hills · Sunset Blvd", ground_y=PLACE_GROUND_Y)
    _draw_sky_hills_and_griffith(c)
    _draw_googie_diner(c)
    _draw_movie_palace_and_courtyard(c)
    _draw_boulevard_palms_and_cruiser(c)
    return c.to_scene_dict()
