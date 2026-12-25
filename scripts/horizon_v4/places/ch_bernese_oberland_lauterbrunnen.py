"""#004 Lauterbrunnen Valley, Switzerland — v6.1 Master-Craft Lineless Gouache Scene.

Museum-grade Monument Valley x Alto's Odyssey x Studio Ghibli Alpine illustration:
  - Alpenglow sky strata: rose-apricot glow bouncing off Bernese Oberland glaciers, billowing
    cumulus banks, high-altitude cirrus streaks & soaring alpine choughs
  - Asymmetrical jagged 3-plane Alpine massifs (zero symmetric triangles!): Eiger/Mönch/Jungfrau
    faceted sunlit-west / cool-indigo-east ridges, jagged shoulder spurs, diagonal snow couloirs
    & drifting valley mist ribbons
  - Sculpted Staubbach glacial cliff wall: jagged craggy rim, clinging miniature cliffside pines,
    emerald moss ledges, stratified diagonal rock facets, cascading white waterfall ribbon &
    feathered billowing spray cloud tucked directly into the plunge pool!
  - Rushing turquoise glacial stream (Lütschine) winding across the meadow w/ foaming white-water
    arcs, pebble-lined banks, submerged stones & a curved timber footbridge
  - Two-tier dense spruce/larch forest ridges (rear dark canopy behind sunlit near boughs)
  - Swiss alpine village: honey-pine chalets w/ shingled eaves, carved balconies, crimson geranium
    boxes, firewood piles, hearth smoke + distant hillside chalets + whitewashed village church w/
    clock dial, corner quoins, arched glowing stained-glass windows & brass cross spire
  - Rich wildflower meadow (multi-petal edelweiss, buttercup & gentian tufts), granite boulders,
    split-rail wooden fence & warm glowing timber trail lanterns!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import lin_grad, rad_grad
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
    """Asymmetrical multi-ridge jagged Alpine massif (ZERO plain triangles!)."""
    ridge_x = peak[0] - 8.0
    base_y = left_pts[0][1]
    c.poly(layer, left_pts + [peak, (ridge_x, base_y)], lit_col)
    c.poly(layer, [peak] + right_pts + [(ridge_x, base_y)], sh_col)
    # Jagged snow cap hugging summit & sweeping into diagonal couloir ridges
    lx = (left_pts[-1][0] + peak[0]) * 0.5
    ly = (left_pts[-1][1] + peak[1]) * 0.5
    rx = (right_pts[0][0] + peak[0]) * 0.5
    ry = (right_pts[0][1] + peak[1]) * 0.5
    c.poly(
        layer,
        [
            (lx - 10, ly + 12),
            (lx + 12, ly - 8),
            peak,
            (ridge_x - 2, peak[1] + 54),
            (peak[0] - 32, peak[1] + 68),
            (lx - 4, ly + 32),
        ],
        snow_lit,
    )
    c.poly(
        layer,
        [
            peak,
            (rx - 8, ry - 4),
            (rx + 14, ry + 18),
            (peak[0] + 34, peak[1] + 62),
            (ridge_x - 2, peak[1] + 54),
        ],
        snow_sh,
    )
    # Diagonal snow couloir ribbons descending sunlit & shaded faces
    c.poly(layer, [(peak[0] - 26, peak[1] + 44), (peak[0] - 18, peak[1] + 48), (peak[0] - 58, base_y - 34), (peak[0] - 66, base_y - 38)], snow_lit, a=0.55)
    c.poly(layer, [(peak[0] + 20, peak[1] + 48), (peak[0] + 28, peak[1] + 44), (peak[0] + 62, base_y - 42), (peak[0] + 52, base_y - 38)], snow_sh, a=0.45)


def _spruce_tree(c: PlaceSceneCanvas, layer: str, tx: float, by: float, h: float, w: float, dark: str, mid: str, hi: str) -> None:
    c.rect(layer, tx - 1.5, by - h * 0.20, 3.0, h * 0.22, "#46322A")
    for b_f, t_f, wf in [(0.16, 0.44, 1.00), (0.36, 0.64, 0.80), (0.56, 0.84, 0.58), (0.74, 1.02, 0.36)]:
        yb = by - h * b_f
        yt = by - h * t_f
        hw = w * 0.5 * wf
        c.poly(layer, [(tx - hw, yb), (tx, yt), (tx + hw * 1.06, yb + 2.0)], dark)
        c.poly(layer, [(tx - hw, yb), (tx, yt), (tx + 1.0, yb - 1.0)], mid)
        c.poly(layer, [(tx - hw * 0.92, yb - 1.0), (tx, yt), (tx - hw * 0.32, yb - 2.0)], hi, a=0.72)


def _swiss_chalet(c: PlaceSceneCanvas, cx: float, gy: float, w: float, h: float, glow_seed: int = 0) -> None:
    hw = w * 0.5
    c.rect("mid_architecture", cx - hw, gy - 14, w, 14, "#8E8A84")
    c.rect("mid_architecture", cx - hw, gy - 14, w * 0.34, 14, "#B8B2A8")
    c.rect("mid_architecture", cx - hw, gy - h, w, h - 14, grad=lin_grad(cx - hw, gy - h, cx + hw, gy - 14, "#C99664", "#8A5E3E"))
    for ox in range(int(-hw + 8), int(hw - 4), 10):
        c.rect("mid_architecture", cx + ox, gy - h, 1.2, h - 14, "#6E462E", a=0.22)
    chx = cx + hw * 0.42
    c.rect("mid_architecture", chx, gy - h - 22, 10, 22, "#7C7876")
    c.rect("mid_architecture", chx - 1.5, gy - h - 24, 13, 3.0, "#A49E96")
    c.cirrus_streak(chx + 12, gy - h - 30, 18, 4.0, "#F6ECE2", 0.44)
    c.cirrus_streak(chx + 26, gy - h - 39, 26, 5.2, "#EFE2DC", 0.28)
    # Deep overhanging alpine gable roof w/ weathered timber shingles & frost rim
    c.rect("mid_architecture", cx - hw - 10, gy - h, w + 20, 6.0, "#3E2622", a=0.38)
    c.poly("mid_architecture", [(cx - hw - 14, gy - h + 2), (cx, gy - h - 26), (cx + hw + 14, gy - h + 2)], "#4A3C38")
    c.poly("mid_architecture", [(cx - hw - 14, gy - h + 2), (cx, gy - h - 26), (cx - 2, gy - h + 2)], "#6E5A50")
    for sh_f in (0.30, 0.56, 0.78):
        sy = gy - h + 2 - 26 * sh_f
        sw = (hw + 14) * (1.0 - sh_f)
        c.rect("mid_architecture", cx - sw, sy, sw * 2, 1.2, "#382C28", a=0.45)
    c.poly("mid_architecture", [(cx - hw - 12, gy - h + 1), (cx, gy - h - 25), (cx - hw * 0.35, gy - h + 1)], "#F2EAE2", a=0.36)
    # Carved eaves knee-brackets
    c.beam("mid_architecture", cx - hw, gy - h + 12, cx - hw - 8, gy - h + 2, 2.2, "#68422C")
    c.beam("mid_architecture", cx + hw, gy - h + 12, cx + hw + 8, gy - h + 2, 2.2, "#543422")
    # Carved wooden balcony overflowing w/ crimson geranium boxes
    by = gy - h * 0.48
    c.rect("mid_architecture", cx - hw - 4, by, w + 8, 9.5, "#8E5E3E", rx=0.8)
    c.rect("mid_architecture", cx - hw - 5, by - 1.8, w + 10, 2.2, "#C49264")
    for px in range(int(cx - hw - 1), int(cx + hw + 2), 6):
        c.rect("mid_architecture", px, by + 1.5, 2.2, 6.5, "#5A3826")
    for gx in (cx - hw * 0.56, cx + hw * 0.14):
        c.rect("mid_architecture", gx, by - 4.2, w * 0.42, 4.0, "#5E3C2C", rx=0.6)
        for fi in range(5):
            c.ellipse("mid_architecture", gx + 4 + fi * (w * 0.08), by - 5.6, 2.6, 2.2, "#D84E44" if fi % 2 == 0 else "#4C7A46")
    for wy, cols in [(gy - h + 14, 3), (gy - 32, 2)]:
        for ci in range(cols):
            wx = cx - hw + 10 + ci * ((w - 20) / cols) + 4
            c.rect("mid_architecture", wx - 3.6, wy, 3.2, 13, "#3A644E")
            c.rect("mid_architecture", wx + 12.4, wy, 3.2, 13, "#3A644E")
            c.rect("mid_architecture", wx, wy, 12, 13, "#2C242C", rx=0.8)
            if (ci + glow_seed) % 3 != 2:
                c.rect("lit_night", wx + 1.2, wy + 1.2, 9.6, 10.6, "#FFE096", a=0.90)
                c.rect("lit_night", wx + 5.6, wy + 1.0, 1.0, 11, "#3A2824", a=0.88)
                c.rect("lit_night", wx + 1.0, wy + 6.2, 10, 1.0, "#3A2824", a=0.88)
            c.rect("mid_architecture", wx + 5.6, wy, 1.0, 13, "#4A3228")
    for row in range(3):
        for lx in range(4 - row):
            c.ellipse("mid_architecture", cx + hw + 4 + lx * 3.8 + row * 1.9, gy - 2.4 - row * 3.2, 1.9, 1.9, "#A8744A" if (lx + row) % 2 == 0 else "#7C5234")


def _wildflower_tuft(c: PlaceSceneCanvas, x: float, y: float, col: str, kind: int) -> None:
    """Tiny organic multi-petal edelweiss/buttercup/gentian tuft (zero lone dots!)."""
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
    c.rect("sky_haze", 0, 76, PLACE_VB_W, 152, grad=lin_grad(0, 76, 0, 224, "#F8B89A", "#FDE4C4", 0.0, 0.56))
    c.ellipse("sky_haze", 480, 148, 300, 96, grad=rad_grad(480, 148, 300, "#FFF0CE", "#F2A088", 0.42, 0.0))
    c.cirrus_streak(188, 28, 168, 4.8, "#FDE4C8", 0.30)
    c.cirrus_streak(584, 24, 184, 4.6, "#FCE0C4", 0.28)
    c.cirrus_streak(820, 36, 134, 4.2, "#F8D2BA", 0.24)
    c.cumulus_bank(164, 62, 220, 32, "#B4A2C8", "#D4B8CC", "#FEE4C0", a=0.52, seed=2)
    c.cumulus_bank(510, 48, 260, 34, "#AC98C2", "#CEB4CA", "#FCE0BC", a=0.48, seed=6)
    c.cumulus_bank(826, 62, 224, 30, "#B4A2C8", "#D4B8CC", "#FBD8B6", a=0.46, seed=10)
    for gx, gy, gs in [(388, 66, 0.88), (404, 58, 0.72), (618, 54, 0.80), (266, 78, 0.66)]:
        c.path(
            "sky_haze",
            f"M{gx - 7 * gs},{gy}Q{gx - 3.5 * gs},{gy - 3.5 * gs},{gx},{gy - 0.5 * gs}"
            f"Q{gx + 3.5 * gs},{gy - 3.5 * gs},{gx + 7 * gs},{gy}"
            f"Q{gx + 2.8 * gs},{gy - 1.8 * gs},{gx},{gy + 1.1 * gs}"
            f"Q{gx - 2.8 * gs},{gy - 1.8 * gs},{gx - 7 * gs},{gy}Z",
            fill="#464258",
            a=0.56,
        )


def _draw_alpine_peaks_and_cliffs(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Asymmetrical jagged 3-plane Bernese Oberland massifs (all peaks framed nicely inside y=24..48!)
    _jagged_massif(
        c, "far_horizon",
        [(0, gy - 8), (64, 134), (118, 86), (146, 76)],
        [(236, 72), (294, 128), (376, gy - 8)],
        (192, 34), "#A698BA", "#565B82", "#FFF6EE", "#B4CAE4",
    )
    _jagged_massif(
        c, "far_horizon",
        [(286, gy - 8), (374, 118), (424, 68), (468, 56)],
        [(568, 64), (642, 114), (728, gy - 8)],
        (518, 22), "#AE98B6", "#4F567E", "#FFF8F0", "#B8CEE6",
    )
    _jagged_massif(
        c, "far_horizon",
        [(650, gy - 8), (726, 122), (776, 80)],
        [(872, 74), (924, 112), (964, gy - 8)],
        (824, 38), "#9A94B6", "#4D537A", "#FFF4EC", "#B0C6E0",
    )
    c.rect("far_horizon", 0, 116, PLACE_VB_W, 60, grad=lin_grad(0, 116, 0, 176, "#F8ECE6", "#F8ECE6", 0.0, 0.34))

    # Left sheer rocky cliff wall + clinging miniature spruces + distant hillside chalet!
    c.poly("mid_landmark", [(0, gy), (0, 66), (54, 72), (96, 68), (142, 92), (176, 122), (226, gy)], grad=lin_grad(0, 66, 226, gy, "#84829A", "#4A4E66"))
    c.poly("mid_landmark", [(0, 66), (96, 68), (78, gy), (0, gy)], "#A29CAE", a=0.45)
    for tx, ty, th in [(26, 70, 16), (48, 72, 14), (76, 71, 18), (118, 82, 14)]:
        _spruce_tree(c, "mid_landmark", tx, ty, th, th * 0.45, "#1E3A34", "#2E5846", "#5D8A62")
    # Tiny distant hillside chalet for sweeping valley scale!
    c.rect("mid_landmark", 118, 108, 16, 10, "#C99A6E")
    c.poly("mid_landmark", [(115, 108), (126, 100), (137, 108)], "#4A3C38")
    c.rect("lit_night", 123, 111, 4.0, 3.6, "#FFE29E", a=0.88)

    # Central craggy Staubbach glacial cliff wall
    c.poly("mid_landmark", [(328, gy), (368, 122), (402, 86), (424, 74), (478, 76), (528, 70), (578, 84), (618, 124), (668, gy)], grad=lin_grad(328, 70, 668, gy, "#7E7E98", "#424660"))
    c.poly("mid_landmark", [(368, 122), (424, 74), (464, gy), (328, gy)], "#9E98AE", a=0.42)
    # Stratified diagonal rock fractures & alpine emerald moss ledges
    for lx, ly, lw in [(384, 108, 48), (408, 134, 62), (484, 118, 56), (512, 152, 68), (468, 92, 42)]:
        c.poly("mid_landmark", [(lx, ly), (lx + lw, ly + 5), (lx + lw - 6, ly + 12), (lx - 4, ly + 8)], "#3A3E56", a=0.38)
        c.poly("mid_landmark", [(lx + 2, ly - 1), (lx + lw * 0.72, ly + 2), (lx + lw * 0.65, ly + 4), (lx, ly + 2)], "#5C7D56", a=0.52)
    for tx, ty, th in [(394, 96, 15), (414, 79, 14), (474, 76, 16), (524, 72, 18), (566, 84, 15)]:
        _spruce_tree(c, "mid_landmark", tx, ty, th, th * 0.45, "#1E3A34", "#2E5846", "#5D8A62")

    # Right secondary rocky shoulder
    c.poly("mid_landmark", [(760, gy), (838, 104), (912, 86), (960, 88), (960, gy)], "#565A76")
    c.poly("mid_landmark", [(838, 104), (960, 88), (960, 128), (866, 134)], "#8D8CA4", a=0.42)

    # ===== STAR LANDMARK: CASCADING WHITE STAUBBACH WATERFALL TUCKED INTO PLUNGE POOL! =====
    wx = 446.0
    c.poly("mid_landmark", [(wx - 5.5, 76), (wx + 5.5, 76), (wx + 12.0, gy + 2), (wx - 15.0, gy + 2)], grad=lin_grad(wx, 76, wx, gy + 2, "#F8FDFF", "#A6DCF2", 0.94, 0.76))
    for ox, al in [(-2.5, 0.85), (1.8, 0.68), (4.8, 0.46), (-5.2, 0.36)]:
        c.rect("mid_landmark", wx + ox, 78, 1.5, gy - 78, "#FFFFFF", a=al)
    # Feathery billowing Bezier spray cloud anchored directly into plunge pool at gy!
    c.path("mid_landmark", _scallop_cloud_path(wx - 2, gy - 2, 68, 22, lobes=6, seed=4), fill="#F0FAFF", a=0.72)
    c.path("mid_landmark", _scallop_cloud_path(wx + 4, gy - 12, 48, 16, lobes=5, seed=9), fill="#FFFFFF", a=0.48)
    c.ellipse("lit_night", wx, gy - 4, 38, 16, grad=rad_grad(wx, gy - 4, 38, "#D8F0FF", "#88B8DC", 0.32, 0.0))


def _draw_alpine_forest_and_village(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Rear dark pine canopy filling valley floor with lush depth (zero bare gaps!)
    for fx in range(8, 956, 36):
        if 395 < fx < 505:
            continue
        fh = 44 + (fx * 17) % 24
        _spruce_tree(c, "mid_architecture", fx, gy, fh, 26, "#18302E", "#24483D", "#427058")
    # Foreground sunlit uneven spruce & golden alpine larch trees
    forest = [
        (16, 62, 26), (38, 78, 30), (62, 56, 24), (84, 72, 28), (112, 54, 24),
        (144, 68, 28), (174, 48, 22), (244, 56, 24), (272, 72, 28), (300, 52, 22),
        (332, 66, 26), (528, 54, 24), (558, 70, 28), (586, 58, 24), (620, 74, 30),
        (652, 52, 22), (766, 64, 26), (794, 78, 30), (826, 58, 24), (898, 72, 28), (932, 60, 26),
    ]
    for fx, fh, fw in forest:
        if fx % 5 == 0:
            _spruce_tree(c, "mid_architecture", fx, gy, fh, fw, "#6A4222", "#B87A30", "#ECC05E")
        else:
            _spruce_tree(c, "mid_architecture", fx, gy, fh, fw, "#1F3B36", "#315C4A", "#689268")
    # Soft drifting mist wisps hugging the spruce treeline
    c.cirrus_streak(286, gy - 14, 96, 8, "#F8F2EC", 0.24)
    c.cirrus_streak(614, gy - 16, 88, 7, "#F8F2EC", 0.22)

    # Whitewashed Swiss Alpine Village Church w/ clock dial, corner quoins & stained glass!
    chx = 218.0
    c.rect("mid_architecture", chx - 20, gy - 44, 40, 44, "#EDE6DA")
    c.rect("mid_architecture", chx + 6, gy - 44, 14, 44, "#CEC6BA")
    for qy in range(int(gy - 42), int(gy - 4), 10):
        c.rect("mid_architecture", chx - 20, qy, 4.5, 5.0, "#CBC2B4")
    for wx in (chx - 14, chx + 6):
        c.arch_win("mid_architecture", wx, gy - 28, 7.5, 14, "#3A3440")
        c.arch_win("lit_night", wx + 1.0, gy - 27, 5.5, 12, "#FFE09E", a=0.88)
        c.rect("lit_night", wx + 3.4, gy - 26.5, 0.8, 11.5, "#3E2E2A", a=0.82)
        c.rect("lit_night", wx + 1.0, gy - 21.0, 5.5, 0.8, "#3E2E2A", a=0.82)
    c.poly("mid_architecture", [(chx - 24, gy - 44), (chx, gy - 62), (chx + 24, gy - 44)], "#4E464C")
    c.rect("mid_architecture", chx - 8, gy - 96, 16, 54, "#EFE8DC")
    c.rect("mid_architecture", chx + 1, gy - 96, 7, 54, "#CFC6B8")
    # Village church clock dial!
    c.ellipse("mid_architecture", chx, gy - 68, 4.5, 4.5, "#3E383C")
    c.ellipse("mid_architecture", chx, gy - 68, 3.6, 3.6, "#F8F2E6")
    c.rect("mid_architecture", chx - 0.5, gy - 70.6, 1.0, 2.8, "#2E282C")
    c.rect("mid_architecture", chx, gy - 68.4, 2.4, 0.9, "#2E282C")
    c.arch_win("mid_architecture", chx - 3.5, gy - 88, 7, 11, "#3A3440")
    c.rect("lit_night", chx - 2.6, gy - 87, 5.2, 9.2, "#FFE09E", a=0.86)
    c.poly("mid_architecture", [(chx - 10, gy - 96), (chx, gy - 134), (chx + 10, gy - 96)], "#3D4658")
    c.poly("mid_architecture", [(chx - 10, gy - 96), (chx, gy - 134), (chx - 1, gy - 96)], "#687288")
    c.rect("mid_architecture", chx - 0.7, gy - 142, 1.4, 9, "#DFB868")
    c.rect("mid_architecture", chx - 3.0, gy - 139.5, 6.0, 1.2, "#DFB868")
    c.glow_halo(chx, gy - 82, 14, "#FFE09A", "#E88E38", 0.50)

    _swiss_chalet(c, 116.0, gy, 74, 58, glow_seed=0)
    _swiss_chalet(c, 692.0, gy, 84, 64, glow_seed=1)
    _swiss_chalet(c, 868.0, gy, 78, 60, glow_seed=2)


def _draw_meadow_stream_and_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#628656", "#35543E"))
    for dy, col, al in [(8, "#86A868", 0.34), (30, "#466842", 0.24), (56, "#7A9E5C", 0.22)]:
        c.path("ground_surface", f"M0,{gy + dy}Q280,{gy + dy - 6},540,{gy + dy + 4}Q780,{gy + dy + 10},960,{gy + dy - 3}L960,{gy + dy + 16}L0,{gy + dy + 16}Z", fill=col, a=al)

    c.path(
        "ground_surface",
        f"M0,{gy + 46}Q220,{gy + 34},440,{gy + 46}Q680,{gy + 58},960,{gy + 40}"
        f"L960,{gy + 68}Q680,{gy + 82},440,{gy + 70}Q220,{gy + 58},0,{gy + 68}Z",
        grad=lin_grad(0, gy + 36, 0, gy + 74, "#CEBC9E", "#9C8A70"),
    )
    # Pebble flecks along gravel trail
    for i in range(28):
        px = (i * 41 + 17) % 940 + 10
        py = gy + 44 + ((i * 13) % 24)
        c.ellipse("ground_surface", px, py, 2.0 + (i % 2) * 0.8, 1.0, "#7E705C" if i % 2 == 0 else "#EDE2CE", a=0.36)

    # Rushing turquoise glacial stream (Lütschine)
    stream_d = (
        f"M422,{gy}Q442,{gy + 26},412,{gy + 56}Q386,{gy + 78},354,{gy + 88}"
        f"L436,{gy + 88}Q462,{gy + 72},480,{gy + 48}Q494,{gy + 22},470,{gy}Z"
    )
    c.path("mid_water", stream_d, grad=lin_grad(440, gy, 400, gy + 88, "#58B2CA", "#2D7A96"))
    c.path("ground_surface", stream_d, grad=lin_grad(440, gy, 400, gy + 88, "#58B2CA", "#2D7A96"))
    for cx, cy, ww in [(450, gy + 12, 26), (446, gy + 28, 32), (434, gy + 44, 28), (416, gy + 64, 34), (398, gy + 78, 38)]:
        c.wave_glint("ground_surface", cx, cy, ww, 2.0, "#EFFAFF", 0.72)
    # River-smoothed bank stones lining stream edge
    for sx, sy, sr in [(420, gy + 6, 4.5), (474, gy + 10, 5.2), (432, gy + 24, 4.8), (484, gy + 28, 4.2), (402, gy + 66, 5.5), (446, gy + 72, 4.8)]:
        c.ellipse("ground_surface", sx, sy, sr, sr * 0.56, "#8C8A84")
        c.ellipse("ground_surface", sx - 1.2, sy - 0.8, sr * 0.55, sr * 0.30, "#C2BEB4", a=0.65)

    # Timber plank alpine footbridge arching cleanly across the rushing stream
    bx0, bx1 = 382.0, 502.0
    by = gy + 44.0
    c.ellipse("ground_surface", (bx0 + bx1) * 0.5, by + 18, 52, 5.0, "#1D3B4A", a=0.45)
    c.path("ground_surface", f"M{bx0},{by}Q{(bx0 + bx1) * 0.5},{by - 14},{bx1},{by}L{bx1},{by + 10}Q{(bx0 + bx1) * 0.5},{by - 4},{bx0},{by + 10}Z", fill="#9B6E46")
    c.path("ground_surface", f"M{bx0},{by - 14}Q{(bx0 + bx1) * 0.5},{by - 28},{bx1},{by - 14}L{bx1},{by - 11}Q{(bx0 + bx1) * 0.5},{by - 25},{bx0},{by - 11}Z", fill="#7D5434")
    for px in range(int(bx0 + 6), int(bx1), 18):
        c.rect("ground_surface", px, by - 19, 2.6, 22, "#634028")

    for seg_x0, seg_x1 in [(18, 178), (528, 656), (764, 836)]:
        c.rect("near_street", seg_x0, gy - 12, seg_x1 - seg_x0, 2.4, "#8E6846")
        c.rect("near_street", seg_x0, gy - 6, seg_x1 - seg_x0, 2.2, "#78563A")
        for px in range(seg_x0, seg_x1 + 4, 24):
            c.rect("near_street", px, gy - 15, 3.0, 17, "#64442E")

    for gx_b, gy_b, rx, ry in [(284, gy + 16, 16, 9), (534, gy + 20, 20, 11), (618, gy + 26, 13, 7), (784, gy + 18, 15, 8)]:
        c.ellipse("ground_surface", gx_b + 3, gy_b + 4, rx, ry * 0.55, "#243628", a=0.35)
        c.ellipse("ground_surface", gx_b, gy_b, rx, ry, "#888886")
        c.ellipse("ground_surface", gx_b - rx * 0.25, gy_b - ry * 0.28, rx * 0.62, ry * 0.52, "#BCB8B0", a=0.65)
        # Tiny meadow grass blade tuft tucking boulder into ground
        for ox, gh_b in [(-rx + 2, 7.5), (-rx + 5.5, 5.5), (rx - 3, 6.8)]:
            c.poly("ground_surface", [(gx_b + ox - 1.2, gy_b + 3), (gx_b + ox, gy_b - gh_b + 3), (gx_b + ox + 1.2, gy_b + 3)], "#3A5F3E")
    # Multi-petal alpine wildflower tufts!
    for idx, (fx, dy) in enumerate([
        (36, 16), (68, 28), (112, 12), (168, 26), (242, 18), (312, 32),
        (562, 16), (602, 30), (668, 18), (724, 28), (812, 16), (866, 30),
        (912, 20), (88, 76), (192, 74), (588, 78), (712, 74), (842, 76),
        (134, 24), (274, 28), (642, 14), (762, 24),
    ]):
        fcol = "#FFFBF0" if idx % 3 == 0 else ("#F6D052" if idx % 3 == 1 else "#8A7CD8")
        _wildflower_tuft(c, fx, gy + dy, fcol, idx % 3)

    for lx in (198, 376, 514, 744):
        c.rect("near_street", lx - 1.8, gy - 32, 3.6, 34, "#5A3E2A")
        c.rect("near_street", lx - 5.2, gy - 38, 10.4, 7.0, "#382C28", rx=1.2)
        c.rect("lit_night", lx - 3.6, gy - 36.5, 7.2, 4.4, "#FFE6A2", rx=0.6, a=0.95)
        c.glow_halo(lx, gy - 34, 20, "#FFE498", "#E88E38", 0.78)
        c.ellipse("lit_night", lx, gy + 12, 42, 11, grad=rad_grad(lx, gy + 12, 42, "#FFD888", "#E88E38", 0.30, 0.0))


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
