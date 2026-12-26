"""#069 San Francisco · Haight-Ashbury — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Summer of Love Victorian Streetscape (shard-02!):
  - Luminous California rose-amber-violet coastal dusk w/ sun shafts, wispy fog
    ribbons, crescent moon, drifting gulls & 32 Blue Hour stars
  - Far Horizon: Eucalyptus-cloaked Buena Vista / Golden Gate Park slopes &
    ICONIC white-glass Victorian CONSERVATORY OF FLOWERS (central octagonal dome,
    arched glazed ribs, lantern cupola & symmetrical glasshouse wings!)
  - Left Row: Plum Queen Anne Victorian corner turret (fish-scale shingles,
    conical witch-hat roof, bay windows & ferns) + ochre-marigold INDEPENDENT
    VINYL RECORD SHOP (striped awning, colorful LP sleeves, guitar & LP crates!)
  - Right Row: Turquoise & coral vintage boutique w/ sculptural Summer-of-Love
    sunburst wave mural + dusty-rose & forest-green Book & Tea House (bookshelves
    & steaming teapots re-asserted on lit_night!)
  - Street Icons: Haight & Ashbury green-enamel twin street sign lamp (x=378),
    two-tone cream-and-turquoise classic CAMPER VAN w/ roof rack & surfboard
    (x=652..744), eucalyptus/cypress framing trees & granite pavement (600 flecks)!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_conservatory(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 178, grad=lin_grad(0, 0, 0, 178, "#2C3366", "#FFBE8C", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 118, grad=lin_grad(0, 62, 0, 180, "#DF736B", "#FFE0A4", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 134, 186, 120, grad=rad_grad(480, 134, 186, "#FFF4D2", "#EE8260", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(386, 48, -24, 0.08), (480, 88, 0, 0.11), (576, 48, 24, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 176), (sx + sw * 0.5, 176), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 176, sx + tilt, 0, "#FFE4B6", "#FFE4B6", a0, 0.0),
        )
    c.cirrus_streak(204, 24, 188, 3.2, "#FFE6CE", 0.30)
    c.cirrus_streak(734, 22, 194, 3.2, "#F5C6D2", 0.28)
    c.cumulus_bank(338, 46, 152, 14, "#6A6094", "#D08496", "#FFE0B8", a=0.38, seed=17)
    c.cumulus_bank(668, 42, 158, 14, "#60588C", "#C27E92", "#FAD4B0", a=0.34, seed=41)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(414, 52, 0.68), (436, 44, 0.54), (540, 48, 0.64)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 213 + (i % 5) * 47 + 19) % 916)
        sy = 7 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Buena Vista & Golden Gate Park undulating wooded slopes + eucalyptus canopy silhouette + wispy fog!
    c.path("far_horizon", "M0,182Q160,122,310,142Q480,118,650,140Q810,116,960,148L960,234L0,234Z", "#4D695B", a=0.92)
    c.path("far_horizon", "M0,196Q190,152,370,168Q510,150,670,164Q830,148,960,174L960,234L0,234Z", "#3B564C", a=0.96)
    for px_r, py_r, pr, pcol in [
        (372, 134, 15, "#3E5B4D"), (396, 128, 18, "#4A6957"), (424, 126, 14, "#3A5749"),
        (536, 126, 15, "#3A5749"), (562, 129, 17, "#486856"), (590, 134, 14, "#3E5B4D"),
        (456, 121, 13, "#436352"), (504, 121, 13, "#436352"),
    ]:
        c.ellipse("far_horizon", px_r, py_r, pr, pr * 0.78, pcol, a=0.90)
    c.cirrus_streak(482, 148, 224, 6.2, "#F6EFEA", 0.24)
    for tx, ty, tr, col in [
        (388, 178, 12, "#2E4A3E"), (410, 174, 14, "#365646"), (554, 174, 13, "#365646"),
        (578, 179, 11, "#2E4A3E"), (374, 184, 10, "#274036"), (594, 184, 10, "#274036"),
    ]:
        c.ellipse("far_horizon", tx, ty, tr, tr * 0.72, col, a=0.88)

    # HERO LANDMARK: White-glass Victorian CONSERVATORY OF FLOWERS (cx=480, w=178)!
    cx, base_y = 480.0, gy - 4.0
    # Symmetrical glazed side wings + recessed sunlit glass bays
    c.rect("mid_landmark", cx - 86, base_y - 36, 172, 36, "#F4F0E8")
    c.rect("mid_landmark", cx - 86, base_y - 11, 172, 11, "#C8C2B6")
    for wx in range(int(cx) - 80, int(cx) + 78, 13):
        if abs(wx + 5 - cx) < 24:
            continue
        c.rect("mid_landmark", wx, base_y - 32, 9.4, 21, "#A6CAD4")
        c.rect("lit_night", wx + 0.8, base_y - 31, 7.8, 19, "#FFE2A2", a=0.72)
        # Tropical greenhouse fern silhouettes visible inside glass bays!
        c.ellipse("mid_landmark", wx + 4.7, base_y - 16, 3.2, 5.2, "#467554", a=0.42)
        c.ellipse("lit_night", wx + 4.7, base_y - 16, 3.0, 4.8, "#3B6448", a=0.38)
        c.rect("mid_landmark", wx + 4.3, base_y - 32, 0.9, 21, "#F4F0E8")
    # Sloped glazed wing roofs w/ delicate glazing ribs & scalloped cresting!
    for side in (-1, 1):
        x0 = cx + side * 24
        x1 = cx + side * 88
        c.poly("mid_landmark", [(x0, base_y - 50), (x1, base_y - 36), (x0, base_y - 36)], "#D8ECEF" if side < 0 else "#B8D6DE")
        c.rect("mid_landmark", min(x0, x1), base_y - 37.5, abs(x1 - x0), 2.4, "#F8F4EC")
        for rib in range(1, 5):
            rx = x0 + (x1 - x0) * (rib / 5.0)
            ry_top = base_y - 50 + 14 * (rib / 5.0)
            c.beam("mid_landmark", rx, ry_top, rx, base_y - 36, 0.9, "#F6F2EA")
    # Stepped central Victorian octagonal glass dome + cupola finial!
    c.rect("mid_landmark", cx - 26, base_y - 56, 52, 56, "#F6F2EA")
    c.rect("mid_landmark", cx - 28, base_y - 57, 56, 3.2, "#DFD9CC")
    c.poly("mid_landmark", [(cx - 24, base_y - 56), (cx - 19, base_y - 78), (cx + 19, base_y - 78), (cx + 24, base_y - 56)], "#B4D6DE")
    c.poly("mid_landmark", [(cx - 24, base_y - 56), (cx - 19, base_y - 78), (cx, base_y - 78), (cx, base_y - 56)], "#E6F4F8")
    c.poly("lit_night", [(cx - 20, base_y - 58), (cx - 16, base_y - 75), (cx + 16, base_y - 75), (cx + 20, base_y - 58)], "#FFE4A6", a=0.66)
    # Soft backlit conservatory palm frond inside main octagonal atrium!
    c.ellipse("mid_landmark", cx, base_y - 64, 8.5, 6.2, "#467554", a=0.38)
    for ox in (-16, -8, 0, 8, 16):
        c.beam("mid_landmark", cx + ox, base_y - 56, cx + ox * 0.78, base_y - 78, 1.0, "#F8F4EC")
    # Upper clerestory drum w/ tiny arched lights & lantern cupola + golden finial
    c.rect("mid_landmark", cx - 19, base_y - 84, 38, 6.5, "#F6F2EA")
    for dx_a in (-13, -6.5, 0, 6.5, 13):
        c.rect("mid_landmark", cx + dx_a - 1.8, base_y - 82.8, 3.6, 4.4, "#8EB8C4", rx=1.2)
        c.rect("lit_night", cx + dx_a - 1.4, base_y - 82.4, 2.8, 3.6, "#FFE6A4", a=0.78)
    c.path("mid_landmark", f"M{_r(cx - 18)},{_r(base_y - 84)}Q{_r(cx)},{_r(base_y - 108)},{_r(cx + 18)},{_r(base_y - 84)}Z", "#C8E4EC")
    c.path("mid_landmark", f"M{_r(cx - 18)},{_r(base_y - 84)}Q{_r(cx)},{_r(base_y - 108)},{_r(cx)},{_r(base_y - 84)}Z", "#F2F8FA")
    c.path("lit_night", f"M{_r(cx - 14)},{_r(base_y - 85)}Q{_r(cx)},{_r(base_y - 104)},{_r(cx + 14)},{_r(base_y - 85)}Z", "#FFEAA8", a=0.62)
    c.beam("mid_landmark", cx, base_y - 106, cx, base_y - 84, 0.9, "#F8F4EC")
    c.cable_quad("mid_landmark", cx - 9, base_y - 84, cx - 5, base_y - 98, cx, base_y - 106, 0.9, "#F8F4EC", steps=8)
    c.cable_quad("mid_landmark", cx + 9, base_y - 84, cx + 5, base_y - 98, cx, base_y - 106, 0.9, "#D8E8EE", steps=8)
    c.rect("mid_landmark", cx - 4.5, base_y - 111, 9, 8, "#F8F4EC")
    c.poly("mid_landmark", [(cx - 5, base_y - 111), (cx, base_y - 122), (cx + 5, base_y - 111)], "#DFD8CA")
    c.rect("mid_landmark", cx - 0.8, base_y - 130, 1.6, 9, "#D8B65A")
    # Grand arched glass entrance portico & floral lawn bed
    c.path("mid_landmark", f"M{_r(cx - 12)},{_r(base_y - 4)}L{_r(cx - 12)},{_r(base_y - 28)}Q{_r(cx)},{_r(base_y - 44)},{_r(cx + 12)},{_r(base_y - 28)}L{_r(cx + 12)},{_r(base_y - 4)}Z", "#4A6E7A")
    c.path("lit_night", f"M{_r(cx - 9.5)},{_r(base_y - 6)}L{_r(cx - 9.5)},{_r(base_y - 27)}Q{_r(cx)},{_r(base_y - 40)},{_r(cx + 9.5)},{_r(base_y - 27)}L{_r(cx + 9.5)},{_r(base_y - 6)}Z", "#FFE6A4", a=0.84)
    c.rect("mid_landmark", cx - 92, base_y - 5, 184, 5.5, "#3E6B42")
    for fx in range(int(cx) - 86, int(cx) + 86, 12):
        col_f = ["#F27278", "#F4BA4E", "#D86CA8", "#F6E8B8"][(fx // 12) % 4]
        c.ellipse("mid_landmark", fx, base_y - 4.2, 2.4, 1.9, col_f)


def _draw_left_queen_anne_and_vinyl_shop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Plum-terracotta QUEEN ANNE VICTORIAN CORNER TURRET (x=8..134)
    qx, qw, qtop = 8.0, 126.0, 96.0
    c.rect("mid_architecture", qx, qtop, qw, gy - qtop, grad=lin_grad(qx, qtop, qx + qw, qtop, "#98505C", "#6E3644"))
    for fi in range(60):
        c.rect("mid_architecture", qx + 4 + ((fi * 29) % 116), qtop + 8 + ((fi * 17) % 120), 4.0, 1.4, "#B86A78" if fi % 2 else "#562632", a=0.28)
    for sy in range(int(qtop) + 6, int(gy) - 42, 6):
        c.rect("mid_architecture", qx, sy, qw, 0.9, "#5E2C38", a=0.34)
    # Gable + conical witch-hat corner turret + fish-scale bands + brass finial!
    c.poly("mid_architecture", [(qx + 32, qtop), (qx + 84, qtop - 30), (qx + qw + 2, qtop)], "#323644")
    c.poly("mid_architecture", [(qx + 42, qtop), (qx + 84, qtop - 22), (qx + qw - 6, qtop)], "#98505C")
    c.cornice_dentils("mid_architecture", qx + 36, qtop - 2, qw - 38, 5.2, "#EFE5D4", "#FFFFFF", "#6E3644")
    tcx = qx + 28.0
    c.rect("mid_architecture", tcx - 22, qtop - 10, 44, gy - qtop + 10, grad=lin_grad(tcx - 22, qtop, tcx + 22, qtop, "#A65A66", "#5D2A38"))
    for sy in range(int(qtop) - 6, int(qtop) + 22, 6):
        for sx in range(int(tcx) - 20, int(tcx) + 18, 8):
            c.ellipse("mid_architecture", sx + (sy % 12) * 0.3, sy, 3.8, 2.2, "#C67E66" if (sx + sy) % 16 else "#7A3A48", a=0.65)
    c.poly("mid_architecture", [(tcx - 26, qtop - 10), (tcx, qtop - 66), (tcx + 26, qtop - 10)], "#2F3A42")
    c.poly("mid_architecture", [(tcx - 26, qtop - 10), (tcx, qtop - 66), (tcx, qtop - 10)], "#46585E")
    c.rect("mid_architecture", tcx - 24, qtop - 11, 48, 3.2, "#EFE5D4")
    c.rect("mid_architecture", tcx - 0.9, qtop - 78, 1.8, 14, "#E0B856")
    c.ellipse("mid_architecture", tcx, qtop - 79, 2.6, 2.6, "#F2CE6C")
    # Turret curved windows + upper bay window + hanging fern!
    for wy in (qtop + 18, qtop + 60):
        for wx in (tcx - 14, tcx + 2):
            c.rect("mid_architecture", wx, wy, 11, 22, "#EFE5D4")
            c.rect("mid_architecture", wx + 1.4, wy + 2, 8.2, 18, "#262832")
            c.rect("lit_night", wx + 1.8, wy + 2.4, 7.4, 17.2, "#FFE096", a=0.84)
            c.rect("lit_night", wx + 5.1, wy + 2, 0.9, 18, "#3A282E", a=0.88)
        for bx in (qx + 66, qx + 92):
            c.rect("mid_architecture", bx, wy - 2.6, 18, 2.8, "#EFE5D4")
            c.rect("mid_architecture", bx, wy, 18, 26, "#88AA94")
            c.rect("mid_architecture", bx + 2.2, wy + 2.4, 13.6, 21.2, "#242830")
            c.rect("lit_night", bx + 2.8, wy + 3.0, 12.4, 20.0, "#FFDFA0", a=0.80)
            c.rect("lit_night", bx + 8.6, wy + 2.4, 0.9, 21.2, "#34262B", a=0.88)
            c.rect("mid_architecture", bx - 1.0, wy + 25.5, 20, 3.0, "#6E3A30")
            c.ellipse("mid_architecture", bx + 4.5, wy + 25.0, 2.4, 1.8, "#4A784C")
            c.ellipse("mid_architecture", bx + 12.5, wy + 25.0, 2.2, 1.7, "#D86A78")
    # Carved cream corner pilaster + iron gable cresting finial
    c.rect("mid_architecture", qx + qw - 4.5, qtop + 3, 4.2, gy - qtop - 3, "#EFE5D4", a=0.72)
    c.rect("mid_architecture", qx + 83.2, qtop - 36, 1.6, 7.2, "#E0B856")
    c.rect("mid_architecture", qx + 68, gy - 44, 22, 44, "#2F4E46")
    c.rect("lit_night", qx + 71.5, gy - 38, 15, 16, "#FFE296", a=0.88)
    c.scalloped_awning("mid_architecture", qx + 60, gy - 54, 66, 12, 6, "#5C846E", "#F4ECE0", "#22181B")

    # 2. Ochre-Marigold INDEPENDENT VINYL RECORD SHOP (x=140..348)
    vx, vw, vtop = 140.0, 208.0, 118.0
    c.rect("mid_architecture", vx, vtop, vw, gy - vtop, grad=lin_grad(vx, vtop, vx + vw, vtop, "#E2A648", "#B67C32"))
    for fi in range(84):
        c.rect("mid_architecture", vx + 4 + ((fi * 37) % 198), vtop + 6 + ((fi * 19) % 104), 4.2, 1.4, "#F2C46E" if fi % 2 else "#8C5820", a=0.26)
    c.cornice_dentils("mid_architecture", vx - 2, vtop - 3, vw + 4, 6.2, "#F6E8CC", "#FFFFFF", "#7A481E")
    c.rect("mid_architecture", vx - 2, vtop - 8, vw + 4, 5.2, "#9E3438")
    # Upper studio windows w/ colorful potted sills
    for wx in range(int(vx) + 18, int(vx) + 182, 46):
        c.rect("mid_architecture", wx, vtop + 14, 28, 30, "#F6E8CC")
        c.rect("mid_architecture", wx + 2.4, vtop + 16.5, 23.2, 25, "#262830")
        c.rect("lit_night", wx + 3.0, vtop + 17.2, 22, 23.6, "#FFE298", a=0.78)
        c.rect("lit_night", wx + 13.5, vtop + 16.5, 1.0, 25, "#3A2820", a=0.88)
        c.rect("mid_architecture", wx - 1, vtop + 43, 30, 3.6, "#7A4A28")
        c.ellipse("mid_architecture", wx + 7, vtop + 42, 3.6, 2.2, "#467048")
        c.ellipse("mid_architecture", wx + 20, vtop + 42, 3.6, 2.2, "#C84B58")
    # Wide glowing vinyl storefront window + colorful LP sleeves + acoustic guitar!
    c.rect("mid_architecture", vx + 10, gy - 54, vw - 20, 54, "#241B1A")
    c.rect("lit_night", vx + 12, gy - 52, vw - 24, 38, "#FFD47E", a=0.82)
    lp_cols = ["#D84E4E", "#3B7A8C", "#E8B03C", "#7C4E94", "#4A8C62", "#E07442", "#2F5078", "#D86A92"]
    for li in range(10):
        lx = vx + 18 + li * 16.5
        if abs(lx - (vx + 106)) < 18:
            continue
        col = lp_cols[li % len(lp_cols)]
        c.rect("mid_architecture", lx, gy - 34, 12.5, 12.5, col)
        c.rect("lit_night", lx, gy - 34, 12.5, 12.5, col, a=0.86)
        c.ellipse("lit_night", lx + 6.2, gy - 27.8, 3.6, 3.6, "#F8E8C8", a=0.72)
    # Recessed wooden shop door + mullions + pendant lamps re-asserted on lit_night!
    c.rect("mid_architecture", vx + 94, gy - 50, 26, 50, "#5E3228")
    c.rect("lit_night", vx + 97, gy - 46, 20, 26, "#FFE6A4", a=0.90)
    c.rect("lit_night", vx + 106.5, gy - 46, 1.0, 26, "#4A261E", a=0.90)
    for lp_x in (vx + 48, vx + 158):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#36221C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.4, 3.2, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 12, "#FFE498", "#E89242", 0.34)
    # Acoustic guitar silhouette leaning in window + wooden sidewalk LP crate!
    gx_r = vx + 182
    c.ellipse("mid_architecture", gx_r, gy - 22, 4.6, 4.6, "#9A4E2A")
    c.ellipse("lit_night", gx_r, gy - 22, 4.6, 4.6, "#884222", a=0.90)
    c.ellipse("lit_night", gx_r, gy - 28.5, 3.2, 3.2, "#884222", a=0.90)
    c.rect("lit_night", gx_r - 0.9, gy - 40, 1.8, 12, "#4E2618", a=0.92)
    c.rect("mid_architecture", vx + 14, gy - 14, vw - 28, 14, "#5E3624")
    c.rect("lit_night", vx + 14, gy - 14, vw - 28, 14, "#4A281A", a=0.92)
    c.rect("near_street", vx + 22, gy - 11, 24, 11, "#B67C46")
    for ci, col in enumerate(["#D84E4E", "#3B7A8C", "#E8B03C", "#7C4E94"]):
        c.rect("near_street", vx + 24 + ci * 5, gy - 16, 4.2, 6, col)
    c.scalloped_awning("mid_architecture", vx + 4, gy - 68, vw - 8, 15, 12, "#A83038", "#F8ECD6", "#261414")
    # Retro circular neon vinyl blade sign mounted cleanly high on ochre corner (clear of tree canopy!)
    c.rect("mid_architecture", vx + vw - 22, vtop - 22, 2.0, 15, "#322424")
    c.ellipse("mid_architecture", vx + vw - 21, vtop - 22, 11.5, 11.5, "#1E2228")
    c.ellipse("lit_night", vx + vw - 21, vtop - 22, 10.2, 10.2, "#2B2230", a=0.94)
    c.ellipse("lit_night", vx + vw - 21, vtop - 22, 4.4, 4.4, "#F26E5E", a=0.96)
    c.ellipse("lit_night", vx + vw - 21, vtop - 22, 1.4, 1.4, "#FFF6D8", a=0.96)
    # Vintage horizontal music-note neon bars across fascia band
    for ni in range(7):
        c.rect("mid_architecture", vx + 18 + ni * 22, vtop - 6.6, 14, 2.2, "#F6E8CC", a=0.68)
        c.rect("lit_night", vx + 18 + ni * 22, vtop - 6.6, 14, 2.2, "#FFE6A0", a=0.78)


def _draw_right_boutique_and_teahouse(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Turquoise & Coral Vintage Boutique w/ SUMMER OF LOVE SUNBURST MURAL (x=604..794)
    bx, bw, btop = 604.0, 190.0, 108.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#3C8F94", "#28656C"))
    for fi in range(72):
        c.rect("mid_architecture", bx + 4 + ((fi * 31) % 180), btop + 6 + ((fi * 17) % 116), 3.8, 1.4, "#68B8BC" if fi % 2 else "#1C494E", a=0.26)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.2, "#F2A87E", "#FFF2DF", "#1F4F56")
    c.rect("mid_architecture", bx - 2, btop - 10, bw + 4, 7.0, "#CE5A5E")
    # Iconic lineless concentric rainbow-sunburst mural panel + radiating sun rays!
    mcx, mcy = bx + 95, btop + 48
    for ai in range(9):
        ang = math.radians(190 + ai * 20)
        x2, y2 = mcx + math.cos(ang) * 46, mcy + math.sin(ang) * 44
        c.beam("mid_architecture", mcx, mcy - 4, x2, y2, 1.4, "#F8D878", a=0.45)
    for mr, mcol in [(38, "#E86C52"), (30, "#F2B644"), (22, "#D86A9C"), (14, "#66C2B0"), (7, "#FFF0BE")]:
        c.path("mid_architecture", f"M{_r(mcx - mr)},{_r(mcy)}Q{_r(mcx)},{_r(mcy - mr * 1.16)},{_r(mcx + mr)},{_r(mcy)}Z", mcol)
    c.rect("mid_architecture", mcx - 42, mcy, 84, 3.2, "#F6E8CC")
    # Flanking ornate bay windows w/ warm glowing curtains
    for wx in (bx + 14, bx + bw - 44):
        c.rect("mid_architecture", wx, btop + 14, 30, 34, "#F6E8CC")
        c.rect("mid_architecture", wx + 2.4, btop + 16.5, 25.2, 29, "#242A30")
        c.rect("lit_night", wx + 3.0, btop + 17.2, 24, 27.6, "#FFE29A", a=0.80)
        c.rect("lit_night", wx + 14.5, btop + 16.5, 1.0, 29, "#362626", a=0.88)
    # Glowing boutique display window + pastel dress silhouettes & wood entry
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241E20")
    c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.80)
    for dx, dcol in [(bx + 42, "#DF6A78"), (bx + 132, "#7C5CA4"), (bx + 156, "#E8983E")]:
        c.poly("lit_night", [(dx - 5, gy - 20), (dx - 2, gy - 36), (dx + 2, gy - 36), (dx + 5, gy - 20)], dcol, a=0.88)
        c.ellipse("lit_night", dx, gy - 39, 1.6, 1.8, "#5A3830", a=0.88)
    c.rect("mid_architecture", bx + 78, gy - 50, 30, 50, "#6E3840")
    c.rect("lit_night", bx + 82, gy - 46, 22, 26, "#FFE6A8", a=0.90)
    c.rect("mid_architecture", bx + 14, gy - 14, bw - 28, 14, "#4C2E2E")
    c.rect("lit_night", bx + 14, gy - 14, bw - 28, 14, "#3A2224", a=0.92)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 11, "#E07250", "#FAF0DC", "#241818")

    # 2. Dusty-Rose & Forest-Green BOOK & TEA HOUSE (x=800..954)
    tx, tw, ttop = 800.0, 154.0, 114.0
    c.rect("mid_architecture", tx, ttop, tw, gy - ttop, grad=lin_grad(tx, ttop, tx + tw, ttop, "#C9807B", "#9A5B5A"))
    for fi in range(60):
        c.rect("mid_architecture", tx + 4 + ((fi * 29) % 144), ttop + 6 + ((fi * 17) % 112), 4.0, 1.4, "#E2A29E" if fi % 2 else "#723C3E", a=0.26)
    c.cornice_dentils("mid_architecture", tx - 2, ttop - 3, tw + 4, 5.8, "#EFE4D2", "#FFFFFF", "#6A3638")
    for wx in (tx + 18, tx + 64, tx + 110):
        c.rect("mid_architecture", wx, ttop + 14, 26, 30, "#EFE4D2")
        c.rect("mid_architecture", wx + 2.2, ttop + 16, 21.6, 26, "#242A2E")
        c.rect("lit_night", wx + 2.8, ttop + 16.8, 20.4, 24.4, "#FFE098", a=0.80)
        c.rect("lit_night", wx + 12.5, ttop + 16, 0.9, 26, "#362624", a=0.88)
    # Book & Tea ground window w/ bookshelves & steaming teapots (BOTH Golden Hour & Blue Hour!)
    c.rect("mid_architecture", tx + 10, gy - 54, tw - 20, 54, "#24221E")
    c.rect("mid_architecture", tx + 12, gy - 52, tw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", tx + 12, gy - 52, tw - 24, 38, "#FFD684", a=0.82)
    for sh_y in (gy - 39, gy - 28):
        c.rect("mid_architecture", tx + 16, sh_y, 58, 1.8, "#3C261A")
        c.rect("lit_night", tx + 16, sh_y, 58, 1.8, "#5A3828", a=0.92)
        for bi in range(8):
            bcol = ["#3B7A8C", "#B84448", "#4A7C50", "#D89A3C", "#6E4A7E"][(bi + int(sh_y)) % 5]
            bh = 7.5 + (bi % 2) * 2.0
            c.rect("mid_architecture", tx + 18 + bi * 6.8, sh_y - bh, 5.0, bh, bcol)
            c.rect("lit_night", tx + 18 + bi * 6.8, sh_y - bh, 5.0, bh, bcol, a=0.90)
    # Steaming ceramic teapots & teacup rack on right counter ledge
    for px_t, pcol in [(tx + 96, "#3E7A74"), (tx + 116, "#C85A4A")]:
        c.ellipse("mid_architecture", px_t, gy - 20, 4.8, 3.8, pcol)
        c.beam("mid_architecture", px_t + 3.8, gy - 20, px_t + 7.2, gy - 23, 1.4, pcol)
        c.ellipse("mid_architecture", px_t, gy - 24, 2.2, 1.1, "#F4ECDC")
        c.ellipse("lit_night", px_t, gy - 20, 4.8, 3.8, pcol, a=0.92)
        c.beam("lit_night", px_t + 3.8, gy - 20, px_t + 7.2, gy - 23, 1.4, pcol)
        c.ellipse("lit_night", px_t, gy - 24, 2.2, 1.1, "#F4ECDC", a=0.90)
        c.cirrus_streak(px_t, gy - 30, 6.2, 1.8, "#FFF8EE", 0.36)
    # Hanging brass pendant globes inside Book & Tea window!
    for lp_x in (tx + 44, tx + 106):
        c.rect("mid_architecture", lp_x - 0.6, gy - 52, 1.2, 8.0, "#2A2018")
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.2, 3.0, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 11, "#FFE498", "#E89242", 0.32)
    c.rect("mid_architecture", tx + 12, gy - 14, tw - 24, 14, "#3A5442")
    c.rect("lit_night", tx + 12, gy - 14, tw - 24, 14, "#2B4032", a=0.92)
    c.scalloped_awning("mid_architecture", tx + 6, gy - 68, tw - 12, 15, 9, "#3B6B54", "#F4ECE0", "#1E221E")
    # Sidewalk wooden A-frame chalkboard pushed cleanly right of tuxedo cat (x=806 -> 878!)
    ax = 878.0
    c.poly("near_street", [(ax, gy + 2), (ax + 4, gy - 22), (ax + 19, gy - 22), (ax + 23, gy + 2)], "#5C3A28")
    c.rect("near_street", ax + 5.5, gy - 19, 12, 13, "#2A3236")
    c.rect("near_street", ax + 7.5, gy - 15.5, 8, 1.4, "#F2E6C8")
    c.rect("near_street", ax + 7.5, gy - 12, 6, 1.2, "#E8BA54")


def _draw_street_icons_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid SF granite pavement + warm terracotta crosswalk apron (600 flecks, <= 900!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#BCB6AE", "#7C7B78"))
    for jx in range(44, int(PLACE_VB_W), 76):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#605E5A", a=0.34)
    for jy in (gy + 19, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#686662", a=0.26)
    for cx_s in range(366, 590, 26):
        c.poly("ground_surface", [(cx_s, gy + 2), (cx_s + 14, gy + 2), (cx_s + 10, gy + 15), (cx_s - 4, gy + 15)], "#EAE4D8", a=0.52)
    for i in range(740):
        fx = 4 + ((i * 67 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#545654" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    # Scattered windblown golden & sage eucalyptus leaves along curb!
    for li in range(28):
        lx_f = 18 + ((li * 97) % 924)
        ly_f = gy + 1.5 + ((li * 13) % 9)
        c.ellipse("ground_surface", lx_f, ly_f, 2.2, 1.0, "#C48A46" if li % 3 else "#5D8054", a=0.58)

    # ICONIC Two-Tone Retro CAMPER VAN parked cleanly along curb (gy - 31; re-asserted on lit_night!)
    vx, vy = 652.0, gy - 31.0
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, vx + 4, gy - 2.0, 84, 3.0, "#242228", a=0.38)
        c.rect(layer_name, vx, vy + 12, 92, 16, "#3D8886", rx=3.2)
        c.rect(layer_name, vx + 2, vy + 1.5, 88, 12, "#F6EEE0", rx=4.2)
        c.rect(layer_name, vx + 16, vy - 1.5, 58, 2.2, "#8A929A")
        c.ellipse(layer_name, vx + 46, vy - 3.6, 26, 2.4, "#E89242")
        c.rect(layer_name, vx + 30, vy - 4.4, 32, 1.4, "#F8F0DC")
        for wx, ww in [(vx + 6, 16), (vx + 28, 22), (vx + 56, 22)]:
            c.rect(layer_name, wx, vy + 3.8, ww, 7.6, "#2C343A" if layer_name == "near_street" else "#FFE4A2", rx=1.2)
        c.poly(layer_name, [(vx, vy + 13), (vx + 12, vy + 22), (vx + 22, vy + 13)], "#F6EEE0")
        c.ellipse(layer_name, vx + 9, vy + 18, 2.8, 2.8, "#C8A658")
        c.ellipse(layer_name, vx + 1.2, vy + 22, 3.2, 3.2, "#FFF2C4" if layer_name == "near_street" else "#FFF8D4")
        for wx in (vx + 18, vx + 74):
            c.ellipse(layer_name, wx, gy - 2.6, 5.4, 5.4, "#24262B")
            c.ellipse(layer_name, wx, gy - 2.6, 3.4, 3.4, "#EFEAE0")
            c.ellipse(layer_name, wx, gy - 2.6, 1.8, 1.8, "#B4BCC2")
    # Classic round headlamp casting forward low street beam (stays off dresses!)
    c.poly("lit_night", [(vx + 1, vy + 21), (vx - 44, gy + 8), (vx - 44, gy - 5), (vx + 1, vy + 25)], grad=lin_grad(vx, vy + 23, vx - 44, gy + 2, "#FFEAA0", "#FFEAA0", 0.30, 0.0))

    # Sculpted California eucalyptus & cypress framing trees flanking Conservatory vista!
    c.botanical_tree(366, gy + 2, 118, 28, 19, "#2C483C", "#426A52", "#628E66", "#88B280", "#544236", "#826E5C", seed=19, bounce_glow=True)
    c.botanical_tree(596, gy + 2, 112, 28, 18, "#304C3C", "#487052", "#689668", "#8AB882", "#544236", "#826E5C", seed=53, bounce_glow=True)

    # ICONIC HAIGHT & ASHBURY Twin Green-Enamel Street Sign Lamp (x=390!) + Framing Lamps
    for lx in (134, 390, 594):
        c.rect("near_street", lx - 1.8, 158, 3.6, gy - 156, "#243638")
        c.rect("near_street", lx - 5.2, 156, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 151, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 151, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 151, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)
    # Perpendicular green enamel street sign plaques at x=390!
    sx = 390.0
    c.rect("near_street", sx - 20, 168, 22, 6.2, "#1F5D46", rx=1.0)
    c.rect("near_street", sx - 18.2, 170.4, 18.4, 1.4, "#F6F2E8")
    c.rect("near_street", sx - 2, 176, 24, 6.2, "#1F5D46", rx=1.0)
    c.rect("near_street", sx + 0.0, 178.4, 20.0, 1.4, "#F6F2E8")


def build_haight() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/sf/haight",
        "Haight-Ashbury",
        "Conservatory of Flowers · Queen Anne Turrets · Vinyl Shop · Camper Van",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_conservatory(c)
    _draw_left_queen_anne_and_vinyl_shop(c)
    _draw_right_boutique_and_teahouse(c)
    _draw_street_icons_and_promenade(c)
    return c.to_scene_dict()
