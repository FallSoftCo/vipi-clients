"""#004 Lauterbrunnen Valley, Switzerland — v6.2 Master-Craft Lineless Gouache Scene.

Museum-grade Studio Ghibli x Monument Valley x Alto's Odyssey Alpine illustration
matching #001 Williamsburg, #002 Midtown & #003 Park Slope:
  - Rose-gold alpenglow sky strata: diagonal U-valley sunset shafts, cirrus wisps,
    layered cumulus banks, soaring alpine choughs & misty valley separation veils
  - Asymmetrical Bernese Oberland glacial massif (Jungfrau / Mönch / Eiger spurs) w/
    crevasse striations, sunlit rose-gold snow ridges & deep violet-indigo cirques
  - Craggy Staubbach limestone cliff wall w/ vertical buttresses, strata ledges, clinging
    dwarf pines, taut Grütschalp cableway w/ red Swiss aerial gondola, & multi-strand
    Staubbach Waterfall w/ gossamer spray curtain, mist rainbow & foaming plunge basin
  - Sculpted tiered spruce & golden alpine larch forest (ragged scalloped drooping boughs)
  - Whitewashed Lauterbrunnen Church (stone churchyard wall, pitched porch, backlit clock
    dial w/ crisp hands day/night, leaded stained-glass windows, slate spire & gilt cross)
  - 3 Bernese Oberland timber chalets: horizontal larch plank courses, stone-slab roofs w/
    exposed purlin tails, carved scalloped balconies w/ geranium boxes, lived-in glowing
    windows (curtains, pendants, glass sheen), split firewood, milk churn & Simmental cow
  - Winding turquoise Lütschine stream w/ submerged boulders, whitewater eddies, stone-abutted
    arched timber footbridge w/ X-braced rails & post lanterns, trail signpost, split-rail
    fence, clustered edelweiss/gentian/buttercup meadow & wet Blue-Hour reflections
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _jagged_massif(
    c: PlaceSceneCanvas,
    layer: str,
    left_pts: list[tuple[float, float]],
    right_pts: list[tuple[float, float]],
    peak: tuple[float, float],
    lit_col: str,
    sh_col: str,
    snow_lit: str,
    snow_sh: str,
) -> None:
    """Asymmetrical multi-ridge Alpine massif w/ crevasse couloirs & rose-gold snow face."""
    ridge_x = peak[0] - 10.0
    base_y = left_pts[0][1]
    c.poly(layer, left_pts + [peak, (ridge_x, base_y)], lit_col)
    c.poly(layer, [peak] + right_pts + [(ridge_x, base_y)], sh_col)
    lx, ly = (left_pts[-1][0] + peak[0]) * 0.5, (left_pts[-1][1] + peak[1]) * 0.5
    rx, ry = (right_pts[0][0] + peak[0]) * 0.5, (right_pts[0][1] + peak[1]) * 0.5
    c.poly(layer, [(lx - 14, ly + 16), (lx + 10, ly - 6), peak, (ridge_x - 2, peak[1] + 58), (peak[0] - 36, peak[1] + 74), (lx - 6, ly + 36)], snow_lit)
    c.poly(layer, [peak, (rx - 6, ry - 4), (rx + 18, ry + 20), (peak[0] + 38, peak[1] + 66), (ridge_x - 2, peak[1] + 58)], snow_sh)
    # Jagged shoulder snow ribbons & glacial crevasse shadow lines
    for dx, dy, ox, oy, col, al in [
        (-28, 42, -62, -32, snow_lit, 0.58),
        (-12, 26, -34, -46, snow_lit, 0.44),
        (18, 46, 58, -40, snow_sh, 0.46),
        (34, 54, 78, -28, "#3B4268", 0.34),
    ]:
        c.poly(layer, [(peak[0] + dx, peak[1] + dy), (peak[0] + dx + 9, peak[1] + dy + 3), (peak[0] + ox, base_y + oy), (peak[0] + ox - 8, base_y + oy - 4)], col, a=al)


def _spruce_tree(c: PlaceSceneCanvas, layer: str, tx: float, by: float, h: float, w: float, dark: str, mid: str, hi: str) -> None:
    """Ragged multi-tier alpine conifer w/ drooping scalloped boughs (ZERO flat triangles!)."""
    c.rect(layer, tx - 1.6, by - h * 0.24, 3.2, h * 0.26, "#46322A")
    for b_f, t_f, wf in [(0.14, 0.44, 1.06), (0.34, 0.64, 0.84), (0.54, 0.82, 0.62), (0.72, 1.02, 0.38)]:
        yb = by - h * b_f
        yt = by - h * t_f
        hw = w * 0.5 * wf
        # Drooping jagged lower bough profile
        c.poly(layer, [(tx - hw, yb + 1.5), (tx - hw * 0.42, yb - 1.2), (tx, yt), (tx + hw * 0.48, yb - 0.8), (tx + hw * 1.08, yb + 2.8), (tx + hw * 0.62, yb + 3.8), (tx, yb + 1.6), (tx - hw * 0.60, yb + 3.4)], dark)
        c.poly(layer, [(tx - hw, yb + 1.2), (tx, yt), (tx + 1.6, yb + 0.5), (tx - hw * 0.58, yb + 2.8)], mid)
        c.poly(layer, [(tx - hw * 0.90, yb - 0.5), (tx, yt), (tx - hw * 0.28, yb - 1.2)], hi, a=0.76)


def _chalet_window(c: PlaceSceneCanvas, wx: float, wy: float, ww: float, wh: float, is_lit: bool, seed: int) -> None:
    # Green louvered timber shutters
    for sx in (wx - 3.6, wx + ww + 0.5):
        c.rect("mid_architecture", sx, wy, 3.1, wh, "#36624C")
        for ly in range(int(wy + 2), int(wy + wh - 1), 3):
            c.rect("mid_architecture", sx + 0.4, ly, 2.3, 0.8, "#224232", a=0.65)
    c.rect("mid_architecture", wx, wy, ww, wh, "#2A222B", rx=0.8)
    if is_lit:
        c.rect("lit_night", wx + 1.1, wy + 1.1, ww - 2.2, wh - 2.2, grad=lin_grad(wx, wy, wx, wy + wh, "#FFF0BE", "#EAB458"), rx=0.6, a=0.92)
        c.rect("lit_night", wx + 1.1, wy + 1.1, ww - 2.2, 2.2, "#FFF9DE", a=0.62)
        # Cozy gingham curtain edges & hanging brass lamp!
        c.rect("lit_night", wx + 1.1, wy + 1.1, 2.3, wh - 2.2, "#B85C4E", a=0.45)
        c.rect("lit_night", wx + ww - 3.4, wy + 1.1, 2.3, wh - 2.2, "#B85C4E", a=0.45)
        c.ellipse("lit_night", wx + ww * 0.5, wy + 4.4, 1.4, 1.0, "#FFFCE6", a=0.96)
        c.poly("lit_night", [(wx + 2, wy + wh - 2), (wx + ww * 0.55, wy + 2), (wx + ww * 0.72, wy + 2), (wx + ww * 0.25, wy + wh - 2)], "#B8DCF0", a=0.18)
        c.rect("lit_night", wx + ww * 0.5 - 0.45, wy + 1.0, 0.9, wh - 2.0, "#3A2824", a=0.88)
        c.rect("lit_night", wx + 1.0, wy + wh * 0.52, ww - 2.0, 0.9, "#3A2824", a=0.88)
    else:
        c.poly("mid_architecture", [(wx + 2, wy + wh - 2), (wx + ww * 0.55, wy + 2), (wx + ww * 0.75, wy + 2), (wx + ww * 0.28, wy + wh - 2)], "#A4C6DC", a=0.28)
    c.rect("mid_architecture", wx + ww * 0.5 - 0.45, wy, 0.9, wh, "#4A3228")
    c.rect("mid_architecture", wx - 0.8, wy + wh, ww + 1.6, 1.8, "#C9AE8A")


def _swiss_chalet(c: PlaceSceneCanvas, cx: float, gy: float, w: float, h: float, glow_seed: int = 0) -> None:
    hw = w * 0.5
    # Grounded stone cellar base + arched cellar door
    c.rect("mid_architecture", cx - hw, gy - 15, w, 15, "#8E8A84")
    c.rect("mid_architecture", cx - hw, gy - 15, w * 0.34, 15, "#BBB4A8")
    for sy_b in (gy - 10, gy - 5):
        c.rect("mid_architecture", cx - hw, sy_b, w, 0.9, "#5E5A56", a=0.35)
    c.arch_win("mid_architecture", cx - 5, gy - 12, 10, 12, "#382824")
    # Warm weathered honey-larch facade + horizontal plank courses
    c.rect("mid_architecture", cx - hw, gy - h, w, h - 15, grad=lin_grad(cx - hw, gy - h, cx + hw, gy - 15, "#CE9966", "#885B3C"))
    for py_b in range(int(gy - h + 6), int(gy - 16), 5):
        c.rect("mid_architecture", cx - hw + 1, py_b, w - 2, 0.85, "#684028", a=0.22)
    for ox in range(int(-hw + 8), int(hw - 4), 11):
        c.rect("mid_architecture", cx + ox, gy - h, 1.2, h - 15, "#6E462E", a=0.18)
    # Stone chimney w/ curling hearth woodsmoke
    chx = cx + hw * 0.42
    c.rect("mid_architecture", chx, gy - h - 22, 10, 22, "#7C7876")
    c.rect("mid_architecture", chx, gy - h - 22, 3.0, 22, "#AEA8A0", a=0.58)
    c.rect("mid_architecture", chx - 1.5, gy - h - 24, 13, 3.0, "#A49E96")
    c.cirrus_streak(chx + 12, gy - h - 30, 18, 4.0, "#F6ECE2", 0.46)
    c.cirrus_streak(chx + 26, gy - h - 39, 26, 5.2, "#EFE2DC", 0.30)
    # Deep stone-slab shingled alpine gable roof + exposed purlin tails!
    c.rect("mid_architecture", cx - hw - 10, gy - h, w + 20, 6.5, "#3A221E", a=0.40)
    for px_t in (cx - hw - 8, cx - hw + 2, cx + hw - 5, cx + hw + 5):
        c.rect("mid_architecture", px_t, gy - h + 0.5, 3.0, 3.2, "#5E3B26")
    c.poly("mid_architecture", [(cx - hw - 15, gy - h + 2), (cx, gy - h - 27), (cx + hw + 15, gy - h + 2)], "#4A3C38")
    c.poly("mid_architecture", [(cx - hw - 15, gy - h + 2), (cx, gy - h - 27), (cx - 2, gy - h + 2)], "#6F5B50")
    for sh_f in (0.28, 0.52, 0.76):
        sy = gy - h + 2 - 27 * sh_f
        sw = (hw + 15) * (1.0 - sh_f)
        c.rect("mid_architecture", cx - sw, sy, sw * 2, 1.2, "#382C28", a=0.46)
    c.poly("mid_architecture", [(cx - hw - 13, gy - h + 1), (cx, gy - h - 26), (cx - hw * 0.34, gy - h + 1)], "#F4ECE4", a=0.38)
    c.rect("mid_architecture", cx - 0.8, gy - h - 33, 1.6, 7.0, "#7E563A")
    # Carved knee-brackets + overhanging scalloped wooden balcony & geranium boxes
    c.beam("mid_architecture", cx - hw, gy - h + 12, cx - hw - 8, gy - h + 2, 2.2, "#68422C")
    c.beam("mid_architecture", cx + hw, gy - h + 12, cx + hw + 8, gy - h + 2, 2.2, "#543422")
    by = gy - h * 0.48
    c.rect("mid_architecture", cx - hw - 4, by, w + 8, 9.8, "#8E5E3E", rx=0.8)
    c.rect("mid_architecture", cx - hw - 5, by - 1.8, w + 10, 2.2, "#C89566")
    for px in range(int(cx - hw - 1), int(cx + hw + 2), 6):
        c.rect("mid_architecture", px, by + 1.5, 2.2, 6.5, "#5A3826")
    for gx in (cx - hw * 0.56, cx + hw * 0.14):
        c.rect("mid_architecture", gx, by - 4.2, w * 0.42, 4.0, "#5E3C2C", rx=0.6)
        for fi in range(5):
            col = "#D84E44" if fi % 3 == 0 else ("#F08CA0" if fi % 3 == 1 else "#4C7A46")
            c.ellipse("mid_architecture", gx + 4 + fi * (w * 0.08), by - 5.6, 2.7, 2.2, col)
    # Lived-in chalet windows
    for wy, cols in [(gy - h + 14, 3), (gy - 32, 2)]:
        for ci in range(cols):
            wx = cx - hw + 10 + ci * ((w - 20) / cols) + 4
            _chalet_window(c, wx, wy, 12, 13, (ci + glow_seed) % 3 != 2, ci + glow_seed)
    # Split firewood pile under eaves + tiny brass-rimmed wooden milk churn
    for row in range(3):
        for lx in range(4 - row):
            c.ellipse("mid_architecture", cx + hw + 4 + lx * 3.8 + row * 1.9, gy - 2.4 - row * 3.2, 1.9, 1.9, "#A8744A" if (lx + row) % 2 == 0 else "#7C5234")
    if glow_seed == 1:
        c.rect("mid_architecture", cx - hw - 8.5, gy - 9.0, 5.2, 9.0, "#B8C0C8", rx=1.2)
        c.rect("mid_architecture", cx - hw - 7.5, gy - 11.2, 3.2, 2.4, "#8E969E")


def _wildflower_tuft(c: PlaceSceneCanvas, x: float, y: float, col: str, kind: int) -> None:
    c.rect("ground_surface", x - 0.5, y, 1.0, 4.5, "#3B623B", a=0.85)
    c.ellipse("ground_surface", x - 2.0, y + 3.2, 2.2, 1.0, "#4B7844")
    c.ellipse("ground_surface", x + 2.0, y + 3.2, 2.2, 1.0, "#4B7844")
    if kind == 0:
        for ox, oy in [(-1.8, -0.4), (1.8, -0.4), (0, -1.9), (0, 1.1)]:
            c.ellipse("ground_surface", x + ox, y + oy, 1.5, 1.1, col)
        c.ellipse("ground_surface", x, y - 0.4, 1.1, 1.1, "#F2C64E")
    else:
        c.ellipse("ground_surface", x, y - 0.6, 2.4, 2.0, col)


def _draw_sky_and_atmosphere(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 72, PLACE_VB_W, 160, grad=lin_grad(0, 72, 0, 226, "#F8B294", "#FDE4C4", 0.0, 0.58))
    c.ellipse("sky_haze", 482, 146, 310, 100, grad=rad_grad(482, 146, 310, "#FFF0CE", "#F29A80", 0.46, 0.0))
    # Rose-gold alpenglow sunset shaft fanning into the Lauterbrunnen glacial U-valley
    c.poly("sky_haze", [(248, 0), (416, 0), (500, 232), (318, 232)], grad=lin_grad(330, 0, 410, 232, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(450, 0), (566, 0), (620, 232), (506, 232)], grad=lin_grad(508, 0, 560, 232, "#FFDAB8", "#FFDAB8", 0.10, 0.0))
    for cx, cy, cw, ch, col, al in [
        (178, 26, 174, 4.8, "#FDE4C8", 0.30),
        (434, 20, 148, 4.2, "#FCE0C4", 0.24),
        (612, 26, 184, 4.6, "#FCE0C4", 0.28),
        (824, 34, 138, 4.2, "#F8D2BA", 0.24),
    ]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(164, 62, 224, 32, "#B4A2C8", "#D4B8CC", "#FEE4C0", a=0.52, seed=2)
    c.cumulus_bank(510, 48, 264, 34, "#AC98C2", "#CEB4CA", "#FCE0BC", a=0.50, seed=6)
    c.cumulus_bank(828, 62, 226, 30, "#B4A2C8", "#D4B8CC", "#FBD8B6", a=0.48, seed=10)
    for gx, gy, gs in [(388, 66, 0.88), (404, 58, 0.72), (618, 54, 0.80), (266, 78, 0.66), (712, 48, 0.70), (728, 42, 0.56)]:
        c.path("sky_haze", f"M{gx - 7 * gs},{gy}Q{gx - 3.5 * gs},{gy - 3.5 * gs},{gx},{gy - 0.5 * gs}Q{gx + 3.5 * gs},{gy - 3.5 * gs},{gx + 7 * gs},{gy}Q{gx + 2.8 * gs},{gy - 1.8 * gs},{gx},{gy + 1.1 * gs}Q{gx - 2.8 * gs},{gy - 1.8 * gs},{gx - 7 * gs},{gy}Z", fill="#464258", a=0.54)


def _draw_alpine_peaks_and_cliffs(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Asymmetrical Bernese Oberland massif (Jungfrau, Mönch, Eiger spurs)
    _jagged_massif(c, "far_horizon", [(0, gy - 8), (52, 138), (104, 88), (138, 72)], [(236, 76), (304, 132), (382, gy - 8)], (184, 36), "#B69CB8", "#545982", "#FFF4EC", "#B4CAE4")
    _jagged_massif(c, "far_horizon", [(278, gy - 8), (364, 114), (420, 66), (464, 52)], [(580, 66), (656, 118), (748, gy - 8)], (522, 18), "#BC9EB6", "#4D537C", "#FFF6EE", "#B8CEE6")
    _jagged_massif(c, "far_horizon", [(654, gy - 8), (722, 126), (768, 82)], [(874, 70), (924, 108), (964, gy - 8)], (818, 34), "#9E94B6", "#4A5076", "#FFF2EA", "#B0C6E0")
    c.rect("far_horizon", 0, 116, PLACE_VB_W, 64, grad=lin_grad(0, 116, 0, 180, "#F8ECE6", "#F8ECE6", 0.0, 0.36))

    # Left sheer rocky cliff wall + clinging pines + perched Grütschalp cableway!
    c.poly("mid_landmark", [(0, gy), (0, 64), (56, 72), (98, 66), (144, 90), (178, 120), (228, gy)], grad=lin_grad(0, 64, 228, gy, "#84829A", "#484C64"))
    c.poly("mid_landmark", [(0, 64), (98, 66), (80, gy), (0, gy)], "#A49CB0", a=0.46)
    for tx, ty, th in [(24, 68, 16), (48, 72, 14), (76, 70, 18), (118, 82, 14)]:
        _spruce_tree(c, "mid_landmark", tx, ty, th, th * 0.45, "#1E3A34", "#2E5846", "#5D8A62")
    # Perched Grütschalp chalet firmly anchored on a stone ledge terrace + cableway station & pylon!
    c.poly("mid_landmark", [(106, 118), (144, 118), (148, 128), (102, 126)], "#5E6074")
    c.rect("mid_landmark", 108, 116, 34, 4.0, "#9A96A2")
    c.rect("mid_landmark", 118, 108, 16, 10, "#C99A6E")
    c.poly("mid_landmark", [(115, 108), (126, 100), (137, 108)], "#4A3C38")
    c.rect("lit_night", 123, 111, 4.0, 3.6, "#FFE29E", a=0.90)
    # Steel cableway pylon left + stone-anchored cliff terminal w/ lit gable window!
    c.poly("mid_landmark", [(8, 66), (14, 46), (18, 46), (22, 68)], "#3A3C4A")
    c.rect("mid_landmark", 8, 52, 14, 2.2, "#4E5262")
    c.poly("mid_landmark", [(158, 109), (180, 109), (184, 118), (154, 116)], "#5A5C70")
    c.rect("mid_landmark", 162, 99, 14, 11, "#6E6C7A")
    c.poly("mid_landmark", [(160, 99), (169, 93), (178, 99)], "#464452")
    c.rect("lit_night", 166.5, 102, 5.0, 3.6, "#FFE29E", a=0.88)
    c.cable_quad("mid_landmark", 15, 53, 94, 78, 166, 100, 1.0, "#383644", steps=16, a=0.82)
    # Red Swiss aerial gondola cabin (Grütschalp-Mürren)
    gx_c, gy_c = 82.0, 74.5
    c.rect("mid_landmark", gx_c - 0.8, gy_c - 6.0, 1.6, 6.2, "#383644")
    c.rect("mid_landmark", gx_c - 7.5, gy_c, 15, 9.6, "#C83E38", rx=1.8)
    c.rect("mid_landmark", gx_c - 7.5, gy_c + 7.2, 15, 1.4, "#F2EAE0", a=0.72)
    c.rect("mid_landmark", gx_c - 5.6, gy_c + 1.5, 11.2, 3.6, "#2C2A38", rx=0.6)
    c.rect("lit_night", gx_c - 5.0, gy_c + 1.9, 10.0, 2.8, "#FFE6A2", a=0.94)

    # Central craggy Staubbach vertical glacial limestone cliff wall
    c.poly("mid_landmark", [(328, gy), (358, 134), (392, 88), (416, 72), (484, 72), (536, 68), (586, 82), (622, 126), (668, gy)], grad=lin_grad(328, 68, 668, gy, "#82829A", "#40445E"))
    c.poly("mid_landmark", [(358, 134), (416, 72), (464, gy), (328, gy)], "#A29AB2", a=0.44)
    # Vertical limestone rock buttresses + stratified diagonal rock ledges & moss
    for bx, bw, col, al in [(378, 18, "#4A4E6A", 0.32), (410, 12, "#2F344C", 0.38), (488, 22, "#343852", 0.38), (546, 20, "#2C3048", 0.34)]:
        c.poly("mid_landmark", [(bx, 82), (bx + bw, 80), (bx + bw + 8, gy), (bx - 4, gy)], col, a=al)
    for lx, ly, lw in [(384, 108, 48), (408, 134, 62), (484, 118, 56), (512, 152, 68), (468, 92, 42), (496, 180, 74)]:
        c.poly("mid_landmark", [(lx, ly), (lx + lw, ly + 5), (lx + lw - 6, ly + 12), (lx - 4, ly + 8)], "#3A3E56", a=0.40)
        c.poly("mid_landmark", [(lx + 2, ly - 1), (lx + lw * 0.72, ly + 2), (lx + lw * 0.65, ly + 4), (lx, ly + 2)], "#5C7D56", a=0.56)
    for tx, ty, th in [(394, 92, 15), (414, 76, 14), (474, 74, 16), (524, 70, 18), (566, 82, 15)]:
        _spruce_tree(c, "mid_landmark", tx, ty, th, th * 0.45, "#1E3A34", "#2E5846", "#5D8A62")

    # Right craggy rocky shoulder w/ stepped strata ledges & clinging ridge pines
    c.poly("mid_landmark", [(760, gy), (818, 118), (868, 90), (918, 82), (960, 76), (960, gy)], grad=lin_grad(760, 76, 960, gy, "#6E708A", "#40445E"))
    c.poly("mid_landmark", [(818, 118), (868, 90), (904, gy), (760, gy)], "#928EA6", a=0.42)
    for lx, ly, lw in [(836, 114, 52), (878, 138, 66), (892, 102, 54), (860, 166, 70)]:
        c.poly("mid_landmark", [(lx, ly), (lx + lw, ly + 4), (lx + lw - 6, ly + 11), (lx - 4, ly + 7)], "#343850", a=0.42)
        c.poly("mid_landmark", [(lx + 2, ly - 1), (lx + lw * 0.72, ly + 2), (lx + lw * 0.65, ly + 4), (lx, ly + 2)], "#5C7D56", a=0.55)
    for tx, ty, th in [(872, 92, 14), (916, 84, 16), (944, 78, 15)]:
        _spruce_tree(c, "mid_landmark", tx, ty, th, th * 0.45, "#1E3A34", "#2E5846", "#5D8A62")

    # ===== STAR LANDMARK: MULTI-STRAND STAUBBACH WATERFALL, MIST RAINBOW & PLUNGE POOL! =====
    wx = 446.0
    c.poly("mid_landmark", [(wx - 6.0, 72), (wx + 6.0, 72), (wx + 15.0, gy + 2), (wx - 17.0, gy + 2)], grad=lin_grad(wx, 72, wx, gy + 2, "#F8FDFF", "#9AD6F0", 0.94, 0.72))
    for ox, al in [(-3.0, 0.88), (-0.4, 0.76), (2.2, 0.64), (5.2, 0.44), (-5.8, 0.36)]:
        c.rect("mid_landmark", wx + ox, 74, 1.4, gy - 74, "#FFFFFF", a=al)
    # Gossamer wind-blown mist veil drifting right + crisp ribbon rainbow arc over plunge pool!
    c.poly("mid_landmark", [(wx + 4, 138), (wx + 28, 152), (wx + 46, gy), (wx + 8, gy)], grad=lin_grad(wx + 6, 138, wx + 40, gy, "#FFFFFF", "#D8F0FF", 0.36, 0.04))
    for ri, rcol in enumerate(["#F49A86", "#F8DE82", "#8CE0C4", "#8CB8EE"]):
        off = ri * 1.9
        c.cable_quad("mid_landmark", wx + 4 + off, gy - 2, wx + 28, gy - 44 + off * 1.4, wx + 54 - off, gy - 2, 1.7, rcol, steps=14, a=0.34)
    c.path("mid_landmark", _scallop_cloud_path(wx - 2, gy - 2, 74, 24, lobes=6, seed=4), fill="#F2FBFF", a=0.76)
    c.path("mid_landmark", _scallop_cloud_path(wx + 4, gy - 13, 52, 18, lobes=5, seed=9), fill="#FFFFFF", a=0.50)
    c.ellipse("lit_night", wx, gy - 4, 42, 18, grad=rad_grad(wx, gy - 4, 42, "#D8F0FF", "#88B8DC", 0.34, 0.0))


def _draw_alpine_forest_and_village(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Rear deep pine canopy filling valley floor cleanly (<= 1,024 per-layer JSON ceiling!)
    for fx in range(14, 956, 44):
        if 395 < fx < 505:
            continue
        fh = 44 + (fx * 17) % 24
        _spruce_tree(c, "mid_architecture", fx, gy, fh, 26, "#18302E", "#24483D", "#427058")
    # Sunlit uneven scalloped spruce & golden alpine larch trees
    forest = [
        (16, 62, 26, "near_street"), (38, 78, 30, "near_street"), (62, 56, 24, "mid_architecture"),
        (84, 72, 28, "mid_architecture"), (112, 54, 24, "mid_architecture"), (144, 68, 28, "mid_architecture"),
        (174, 48, 22, "mid_architecture"), (244, 56, 24, "mid_architecture"), (272, 72, 28, "mid_architecture"),
        (300, 52, 22, "mid_architecture"), (332, 66, 26, "mid_architecture"), (528, 54, 24, "mid_architecture"),
        (558, 70, 28, "mid_architecture"), (586, 58, 24, "mid_architecture"), (620, 74, 30, "mid_architecture"),
        (652, 52, 22, "mid_architecture"), (766, 64, 26, "mid_architecture"), (794, 78, 30, "mid_architecture"),
        (826, 58, 24, "mid_architecture"), (908, 72, 28, "near_street"), (936, 60, 26, "near_street"),
    ]
    for fx, fh, fw, lyr in forest:
        if fx % 5 == 0:
            _spruce_tree(c, lyr, fx, gy, fh, fw, "#6A4222", "#B87A30", "#ECC05E")
        else:
            _spruce_tree(c, lyr, fx, gy, fh, fw, "#1F3B36", "#315C4A", "#689268")
    c.cirrus_streak(286, gy - 14, 96, 8, "#F8F2EC", 0.24)
    c.cirrus_streak(614, gy - 16, 88, 7, "#F8F2EC", 0.22)

    # Whitewashed Lauterbrunnen Church w/ churchyard wall, porch, clock hands & stained glass!
    chx = 218.0
    c.rect("mid_architecture", chx - 28, gy - 10, 56, 10, "#9E988E")
    c.rect("mid_architecture", chx - 29, gy - 11.5, 58, 2.2, "#CEC6BA")
    c.rect("mid_architecture", chx - 20, gy - 44, 40, 44, "#EFE8DC")
    c.rect("mid_architecture", chx + 6, gy - 44, 14, 44, "#CEC6BA")
    for qy in range(int(gy - 42), int(gy - 4), 10):
        c.rect("mid_architecture", chx - 20, qy, 4.5, 5.0, "#CBC2B4")
    for wx in (chx - 14, chx + 6):
        c.arch_win("mid_architecture", wx, gy - 28, 7.5, 14, "#3A3440")
        c.arch_win("lit_night", wx + 1.0, gy - 27, 5.5, 12, "#FFE09E", a=0.90)
        c.rect("lit_night", wx + 3.4, gy - 26.5, 0.8, 11.5, "#3E2E2A", a=0.84)
        c.rect("lit_night", wx + 1.0, gy - 21.0, 5.5, 0.8, "#3E2E2A", a=0.84)
    # Pitched timber entry porch
    c.poly("mid_architecture", [(chx - 7, gy - 15), (chx, gy - 21), (chx + 7, gy - 15)], "#4A3C38")
    c.rect("mid_architecture", chx - 5, gy - 15, 10, 15, "#5A3C2C")
    c.poly("mid_architecture", [(chx - 24, gy - 44), (chx, gy - 62), (chx + 24, gy - 44)], "#4E464C")
    c.rect("mid_architecture", chx - 8, gy - 96, 16, 54, "#EFE8DC")
    c.rect("mid_architecture", chx + 1, gy - 96, 7, 54, "#CFC6B8")
    # Illuminated church clock dial — crisp hands preserved day AND night!
    c.ellipse("mid_architecture", chx, gy - 68, 4.8, 4.8, "#3E383C")
    c.ellipse("mid_architecture", chx, gy - 68, 3.8, 3.8, "#F8F2E6")
    c.ellipse("lit_night", chx, gy - 68, 3.8, 3.8, "#FFEAB8", a=0.94)
    for lyr in ("mid_architecture", "lit_night"):
        c.rect(lyr, chx - 0.45, gy - 70.8, 0.9, 3.0, "#2E282C")
        c.rect(lyr, chx, gy - 68.4, 2.5, 0.85, "#2E282C")
    c.arch_win("mid_architecture", chx - 3.5, gy - 88, 7, 11, "#3A3440")
    c.rect("lit_night", chx - 2.6, gy - 87, 5.2, 9.2, "#FFE09E", a=0.88)
    c.poly("mid_architecture", [(chx - 10, gy - 96), (chx, gy - 134), (chx + 10, gy - 96)], "#3D4658")
    c.poly("mid_architecture", [(chx - 10, gy - 96), (chx, gy - 134), (chx - 1, gy - 96)], "#687288")
    c.rect("mid_architecture", chx - 0.7, gy - 142, 1.4, 9, "#DFB868")
    c.rect("mid_architecture", chx - 3.0, gy - 139.5, 6.0, 1.2, "#DFB868")
    c.glow_halo(chx, gy - 82, 16, "#FFE09A", "#E88E38", 0.52)

    _swiss_chalet(c, 116.0, gy, 74, 58, glow_seed=0)
    _swiss_chalet(c, 692.0, gy, 84, 64, glow_seed=1)
    _swiss_chalet(c, 868.0, gy, 78, 60, glow_seed=2)

    # Rustic yellow Swiss Wanderweg hiking trail signpost (Wengen / Mürren) unobstructed!
    sx_p = 548.0
    c.rect("near_street", sx_p - 1.3, gy - 28, 2.6, 28, "#5C4432")
    c.rect("near_street", sx_p - 2.6, gy - 3.5, 5.2, 4.0, "#7C7872", rx=0.8)
    c.poly("near_street", [(sx_p, gy - 26), (sx_p + 15, gy - 26), (sx_p + 18.5, gy - 24), (sx_p + 15, gy - 22), (sx_p, gy - 22)], "#F2C63C")
    c.rect("near_street", sx_p + 2.5, gy - 24.4, 9.5, 0.9, "#4A3824", a=0.68)
    c.poly("near_street", [(sx_p, gy - 21), (sx_p - 14, gy - 21), (sx_p - 17.5, gy - 19), (sx_p - 14, gy - 17), (sx_p, gy - 17)], "#E8BA34")
    c.rect("near_street", sx_p - 11.5, gy - 19.4, 9.0, 0.9, "#4A3824", a=0.68)

    # Wooden alpine watering trough filled w/ sparkling turquoise water beside right chalet
    tx_w = 738.0
    c.rect("near_street", tx_w, gy - 9.5, 22, 9.5, "#7C5638", rx=1.0)
    c.rect("near_street", tx_w - 1.0, gy - 10.5, 24, 2.0, "#A87C54", rx=0.6)
    c.rect("near_street", tx_w + 2.0, gy - 8.6, 18, 2.4, "#58B2CA")
    c.wave_glint("near_street", tx_w + 11, gy - 7.4, 12, 0.8, "#EFFAFF", 0.72)


def _draw_meadow_stream_and_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#648858", "#35543E"))
    for dy, col, al in [(6, "#8AA868", 0.36), (26, "#466842", 0.24), (50, "#7C9E5C", 0.24), (72, "#324E3A", 0.28)]:
        c.path("ground_surface", f"M0,{gy + dy}Q280,{gy + dy - 6},540,{gy + dy + 4}Q780,{gy + dy + 10},960,{gy + dy - 3}L960,{gy + dy + 16}L0,{gy + dy + 16}Z", fill=col, a=al)

    # Winding weathered gravel footpath w/ pebble flecks
    c.path("ground_surface", f"M0,{gy + 46}Q220,{gy + 34},440,{gy + 46}Q680,{gy + 58},960,{gy + 40}L960,{gy + 68}Q680,{gy + 82},440,{gy + 70}Q220,{gy + 58},0,{gy + 68}Z", grad=lin_grad(0, gy + 36, 0, gy + 74, "#CEBC9E", "#9C8A70"))
    for i in range(44):
        px = (i * 37 + 17) % 940 + 10
        py = gy + 44 + ((i * 11) % 24)
        c.ellipse("ground_surface", px, py, 2.0 + (i % 2) * 0.8, 1.0, "#7E705C" if i % 2 == 0 else "#EDE2CE", a=0.38)

    # Winding turquoise glacial Lütschine stream w/ submerged stones & foaming eddies
    stream_d = f"M420,{gy}Q442,{gy + 26},410,{gy + 56}Q384,{gy + 78},352,{gy + 88}L438,{gy + 88}Q464,{gy + 72},482,{gy + 48}Q496,{gy + 22},472,{gy}Z"
    c.path("mid_water", stream_d, grad=lin_grad(440, gy, 400, gy + 88, "#58B2CA", "#2A7692"))
    c.path("ground_surface", stream_d, grad=lin_grad(440, gy, 400, gy + 88, "#58B2CA", "#2A7692"))
    for cx, cy, ww in [(450, gy + 12, 26), (446, gy + 28, 32), (434, gy + 44, 28), (416, gy + 64, 34), (398, gy + 78, 38), (464, gy + 18, 18), (408, gy + 72, 20)]:
        c.wave_glint("ground_surface", cx, cy, ww, 2.0, "#EFFAFF", 0.74)
    for sx, sy, sr in [(420, gy + 6, 4.5), (474, gy + 10, 5.2), (432, gy + 24, 4.8), (484, gy + 28, 4.2), (402, gy + 66, 5.5), (446, gy + 72, 4.8), (438, gy + 62, 3.6)]:
        c.ellipse("ground_surface", sx, sy, sr, sr * 0.56, "#8C8A84")
        c.ellipse("ground_surface", sx - 1.2, sy - 0.8, sr * 0.55, sr * 0.30, "#C2BEB4", a=0.65)
    # Warm Blue-Hour reflections in the glacial stream beneath footbridge
    for ry, rw in [(gy + 60, 22), (gy + 70, 28), (gy + 79, 20)]:
        c.wave_glint("lit_night", 418, ry, rw, 2.0, "#FFE09E", 0.34)

    # Stone-abutted arched timber footbridge w/ X-braced rails & post lanterns!
    bx0, bx1, by = 380.0, 504.0, gy + 44.0
    for ax in (bx0 - 4, bx1 - 6):
        c.rect("ground_surface", ax, by - 2, 10, 14, "#8A867E", rx=1.0)
        c.rect("ground_surface", ax, by - 2, 3.5, 14, "#B8B4AC")
    c.ellipse("ground_surface", (bx0 + bx1) * 0.5, by + 18, 54, 5.2, "#1D3B4A", a=0.45)
    c.path("ground_surface", f"M{bx0},{by}Q{(bx0 + bx1) * 0.5},{by - 14},{bx1},{by}L{bx1},{by + 10}Q{(bx0 + bx1) * 0.5},{by - 4},{bx0},{by + 10}Z", fill="#9B6E46")
    c.path("ground_surface", f"M{bx0},{by - 14}Q{(bx0 + bx1) * 0.5},{by - 28},{bx1},{by - 14}L{bx1},{by - 11}Q{(bx0 + bx1) * 0.5},{by - 25},{bx0},{by - 11}Z", fill="#7D5434")
    for px in range(int(bx0 + 6), int(bx1), 18):
        c.rect("ground_surface", px, by - 19, 2.6, 22, "#634028")
        if px + 18 < bx1:
            c.beam("ground_surface", px + 1.5, by - 16, px + 17.5, by - 4, 1.0, "#764E32", 0.72)
            c.beam("ground_surface", px + 17.5, by - 16, px + 1.5, by - 4, 1.0, "#764E32", 0.72)
    for plx in (bx0 + 5, bx1 - 7):
        c.ellipse("ground_surface", plx + 1.3, by - 21, 2.2, 2.2, "#FFF4CE")
        c.glow_halo(plx + 1.3, by - 21, 14, "#FFE49A", "#E88E38", 0.66)

    # Split-rail wooden fences w/ diagonal braces
    for seg_x0, seg_x1 in [(18, 178), (528, 632), (764, 836)]:
        c.rect("near_street", seg_x0, gy - 12, seg_x1 - seg_x0, 2.4, "#8E6846")
        c.rect("near_street", seg_x0, gy - 6, seg_x1 - seg_x0, 2.2, "#78563A")
        for px in range(seg_x0, seg_x1 + 4, 24):
            c.rect("near_street", px, gy - 15, 3.0, 17, "#64442E")
            if px + 24 <= seg_x1:
                c.beam("near_street", px + 1.5, gy - 12, px + 22.5, gy - 4, 1.0, "#6E4C34", 0.68)

    # Mossy granite erratics w/ grass tufts (keep clear of Simmental cow at x=792!)
    for gx_b, gy_b, rx, ry in [(284, gy + 16, 16, 9), (534, gy + 20, 20, 11), (618, gy + 26, 13, 7), (856, gy + 22, 15, 8)]:
        c.ellipse("ground_surface", gx_b + 3, gy_b + 4, rx, ry * 0.55, "#243628", a=0.35)
        c.ellipse("ground_surface", gx_b, gy_b, rx, ry, "#888886")
        c.ellipse("ground_surface", gx_b - rx * 0.25, gy_b - ry * 0.28, rx * 0.62, ry * 0.52, "#BCB8B0", a=0.65)
        c.ellipse("ground_surface", gx_b - rx * 0.12, gy_b - ry * 0.62, rx * 0.45, ry * 0.26, "#5C804A", a=0.72)
        for ox, gh_b in [(-rx + 2, 7.5), (-rx + 5.5, 5.5), (rx - 3, 6.8)]:
            c.poly("ground_surface", [(gx_b + ox - 1.2, gy_b + 3), (gx_b + ox, gy_b - gh_b + 3), (gx_b + ox + 1.2, gy_b + 3)], "#3A5F3E")

    # Wooden alpine viewing bench facing Staubbach Waterfall (x=312, gy+12)
    bnx, bny = 312.0, gy + 12.0
    c.ellipse("ground_surface", bnx + 16, bny + 1.5, 19, 3.0, "#243628", a=0.28)
    c.rect("ground_surface", bnx, bny - 10.5, 32, 2.8, "#A6764E", rx=0.6)
    c.rect("ground_surface", bnx, bny - 6.8, 32, 2.5, "#865E3E", rx=0.6)
    c.rect("ground_surface", bnx + 3, bny - 10.5, 2.2, 11.5, "#4E3A2E")
    c.rect("ground_surface", bnx + 27, bny - 10.5, 2.2, 11.5, "#4E3A2E")

    # Multi-blade meadow grass tufts across the valley floor
    for idx, (gx_t, dy_t) in enumerate([
        (22, 22), (56, 14), (88, 34), (154, 16), (218, 28), (264, 12), (356, 22),
        (518, 28), (586, 14), (654, 30), (704, 16), (748, 28), (854, 18), (924, 32),
        (44, 72), (146, 78), (296, 74), (546, 76), (682, 72), (898, 78),
    ]):
        gcol = "#365B3A" if idx % 2 == 0 else "#7E9C52"
        for ox, gh_t in [(-3.0, 5.5), (0.0, 8.2), (3.0, 6.0)]:
            c.poly("ground_surface", [(gx_t + ox - 1.1, gy + dy_t), (gx_t + ox, gy + dy_t - gh_t), (gx_t + ox + 1.1, gy + dy_t)], gcol, a=0.78)

    # Peaceful Simmental Swiss dairy cow grazing open sunlit meadow (drawn AFTER meadow base!)
    cow_x, cow_y = 792.0, gy + 24.0
    c.ellipse("ground_surface", cow_x, cow_y + 1.8, 14.5, 3.0, "#243628", a=0.32)
    for lx in (cow_x - 7.6, cow_x - 3.2, cow_x + 4.2, cow_x + 7.8):
        c.rect("ground_surface", lx, cow_y - 9.0, 2.2, 9.6, "#F2EAE0")
    c.ellipse("ground_surface", cow_x, cow_y - 12.2, 11.2, 6.0, "#F8F2E8")
    c.ellipse("ground_surface", cow_x - 2.8, cow_y - 13.6, 4.8, 3.4, "#A67248")
    c.ellipse("ground_surface", cow_x + 5.0, cow_y - 11.2, 3.6, 3.0, "#A67248")
    c.ellipse("ground_surface", cow_x - 11.4, cow_y - 13.6, 4.6, 3.8, "#F8F2E8")
    c.ellipse("ground_surface", cow_x - 13.8, cow_y - 12.0, 2.5, 1.7, "#D8A69E")
    c.ellipse("ground_surface", cow_x - 9.6, cow_y - 16.2, 2.0, 1.1, "#C89878")
    c.ellipse("ground_surface", cow_x - 11.6, cow_y - 9.4, 1.6, 1.6, "#DFB868")

    # Clustered organic alpine wildflower patches (edelweiss, buttercup, gentian)
    wildflowers = [
        (36, 16), (48, 22), (68, 28), (78, 22), (112, 12), (124, 18), (168, 26), (178, 19),
        (242, 18), (254, 24), (312, 32), (326, 26), (344, 30), (562, 16), (576, 22), (602, 30),
        (612, 24), (668, 18), (682, 24), (724, 28), (736, 22), (812, 16), (826, 22), (866, 30),
        (912, 20), (88, 76), (104, 72), (192, 74), (588, 78), (602, 74), (712, 74), (842, 76),
        (134, 24), (274, 28), (642, 14), (762, 24), (928, 74), (48, 76), (258, 74), (654, 78),
    ]
    for idx, (fx, dy) in enumerate(wildflowers):
        fcol = "#FFFBF0" if idx % 3 == 0 else ("#F6D052" if idx % 3 == 1 else "#8A7CD8")
        _wildflower_tuft(c, fx, gy + dy, fcol, idx % 3)

    # Timber trail lanterns w/ silky warm Blue-Hour ground pools
    for lx in (198, 376, 514, 744):
        c.rect("near_street", lx - 1.8, gy - 32, 3.6, 34, "#5A3E2A")
        c.rect("near_street", lx - 5.2, gy - 38, 10.4, 7.0, "#382C28", rx=1.2)
        c.rect("lit_night", lx - 3.6, gy - 36.5, 7.2, 4.4, "#FFE6A2", rx=0.6, a=0.95)
        c.glow_halo(lx, gy - 34, 22, "#FFE498", "#E88E38", 0.80)
        c.ellipse("lit_night", lx, gy + 14, 52, 12, grad=rad_grad(lx, gy + 14, 52, "#FFD888", "#E88E38", 0.34, 0.0))
    # Subtle soft Blue-Hour glowing dots echoing distant hillside window & moonlight mist
    c.glow_halo(125, 112, 12, "#FFE29E", "#E88E38", 0.42)
    c.glow_halo(169, 103, 10, "#FFE29E", "#E88E38", 0.36)
    c.glow_halo(82, 77, 14, "#FFE4A2", "#E88E38", 0.44)


def build_lauterbrunnen() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ch/bernese_oberland/lauterbrunnen",
        name="Lauterbrunnen",
        subtitle="Bernese Oberland · Staubbach Waterfall, Glacial Cliffs, Chalets & Alpine Stream",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_atmosphere(c)
    _draw_alpine_peaks_and_cliffs(c)
    _draw_alpine_forest_and_village(c)
    _draw_meadow_stream_and_bridge(c)
    return c.to_scene_dict()
