"""#071 San Francisco · Marina — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Palace of Fine Arts & Marina Yacht Harbor (shard-02!):
  - Luminous California rose-apricot-indigo Bay dusk w/ sun shafts, wispy Karl
    the Fog ribbon, crescent moon, drifting gulls & 32 Blue Hour stars
  - Far Horizon & Bay: Sculpted Marin Headlands bluffs, distant vermilion
    GOLDEN GATE BRIDGE tower & catenary span, sparkling SF Bay (190 wave glints!)
    & Marina Yacht Harbor slips w/ 3 graceful sailboats (clear of friends!)
  - HERO Landmark (cx=562): Iconic terracotta-rose & cream PALACE OF FINE ARTS
    (Corinthian rotunda dome, arched classical drum, flanking curved pergola
    colonnade wings & warm mirror-lagoon reflections!)
  - Left Edge: Crisp white-and-navy shingled MARINA YACHT CLUB boathouse &
    espresso porch w/ brass ship's lantern & nautical striped awning
  - Right Edge: Pair of blush-cream & butter-ochre MEDITERRANEAN MISSION-REVIVAL
    MARINA ROWHOUSES (curved terracotta barrel-tile roofs, arched balconies &
    potted cypress/bougainvillea!)
  - Foreground Seawall: Granite promenade (660 flecks!), harbor iron railing,
    coiled-rope bollards, Monterey cypress trees & vintage waterfront lamps!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_headlands_and_bay(c: PlaceSceneCanvas) -> None:
    wl, gy = 170.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#27356C", "#FFBC8C", 0.0, 0.92))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 114, grad=lin_grad(0, 56, 0, wl, "#DE746E", "#FFDF9E", 0.0, 0.34))
    c.ellipse("sky_haze", 282, 128, 178, 116, grad=rad_grad(282, 128, 178, "#FFF6D8", "#F0845E", 0.54, 0.0))
    for sx, sw, tilt, a0 in [(182, 48, -26, 0.08), (282, 88, 0, 0.10), (382, 48, 26, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 36, 0), (sx - sw * 0.5 + tilt - 36, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE4B6", "#FFE4B6", a0, 0.0),
        )
    c.cirrus_streak(182, 22, 194, 3.0, "#FFE6CC", 0.30)
    c.cirrus_streak(730, 20, 198, 3.2, "#F6C8D4", 0.28)
    c.cumulus_bank(296, 44, 156, 14, "#686296", "#CE8494", "#FFE0B8", a=0.36, seed=11)
    c.cumulus_bank(742, 38, 162, 14, "#605A8E", "#C27E92", "#FAD4B0", a=0.34, seed=37)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(152, 48, 0.70), (176, 40, 0.56), (434, 46, 0.64), (458, 56, 0.50)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 217 + (i % 5) * 53 + 17) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Marin Headlands & distant Golden Gate Bridge silhouette across western bay!
    c.path("far_horizon", f"M80,{wl}Q158,128,236,138Q310,146,386,{wl}Z", "#6E5A6A", a=0.84)
    c.path("far_horizon", f"M340,{wl}Q422,146,506,154Q594,160,678,{wl}Z", "#566374", a=0.66)
    # Distant Golden Gate tower & graceful single catenary span (x=118..364)
    tcx = 236.0
    deck_y = 148.0
    c.cable_quad("far_horizon", 118, deck_y, 178, 142, tcx, 92, 1.8, "#C84B36", steps=14)
    c.cable_quad("far_horizon", tcx, 92, 300, 142, 364, deck_y, 1.8, "#C84B36", steps=14)
    for sx in range(132, 354, 18):
        if abs(sx - tcx) < 10:
            continue
        t = (sx - 118.0) / (tcx - 118.0) if sx < tcx else (sx - tcx) / (364.0 - tcx)
        cy = (1 - t) ** 2 * deck_y + 2 * (1 - t) * t * 142 + t * t * 92 if sx < tcx else (1 - t) ** 2 * 92 + 2 * (1 - t) * t * 142 + t * t * deck_y
        if cy < deck_y - 2:
            c.rect("far_horizon", sx - 0.4, cy, 0.8, deck_y - cy, "#B8422C", a=0.68)
    c.rect("far_horizon", 118, deck_y - 1.2, 246, 3.6, "#9A3020", a=0.86)
    for dl in range(126, 360, 20):
        c.ellipse("lit_night", dl, deck_y - 0.6, 1.1, 1.1, "#FFE6A2", a=0.86)
    c.rect("far_horizon", tcx - 7.0, 90, 3.4, wl - 90, "#C8422C")
    c.rect("far_horizon", tcx + 3.6, 90, 3.4, wl - 90, "#942818")
    for py in (96, 114, 132):
        c.rect("far_horizon", tcx - 7.5, py, 15, 2.8, "#B43824")
    c.ellipse("lit_night", tcx, 88, 1.8, 1.8, "#FF6468", a=0.94)
    c.cirrus_streak(248, 112, 118, 4.6, "#F6F0EC", 0.30)

    # Shimmering SF Bay & Crissy Field lagoon (190 wave glints!)
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#245C80", "#13344E"))
    for i in range(14):
        c.wave_glint("mid_water", 282 + ((i * 7) % 15) - 7, wl + 5 + i * 3.8, 132 - i * 5.8, 1.8, "#FFE2B2", 0.48 - i * 0.028)
    for i in range(280):
        c.wave_glint("mid_water", 18 + ((i * 83) % 920), wl + 4 + ((i * 17) % 54), 7 + (i % 4) * 5, 1.0, "#9ED4E8", 0.22 + (i % 3) * 0.06)
    # Floating wooden Marina Yacht Harbor slip pier + docked rigging masts + 3 hero sailboats!
    c.rect("mid_water", 132, wl + 42, 274, 4.2, "#7C5A3C")
    for px_p in range(140, 406, 22):
        c.rect("mid_water", px_p, wl + 38, 3.0, 12, "#463424")
        c.rect("mid_water", px_p + 1.0, wl + 36.5, 1.0, 2.0, "#C4A672")
    for mx_d in (162, 192, 254, 326, 392):
        c.rect("mid_water", mx_d, wl + 12, 1.0, 30, "#D8D2C8", a=0.55)
        c.poly("mid_water", [(mx_d - 6, wl + 40), (mx_d + 6, wl + 40), (mx_d + 4, wl + 42), (mx_d - 4, wl + 42)], "#5C6874", a=0.72)
    for sbx, sby, ss, hull, jib in [
        (218, wl + 30, 0.92, "#F6F2EA", "#EADFC8"),
        (294, wl + 24, 0.78, "#2F4E66", "#F8F4EC"),
        (366, wl + 32, 0.88, "#C84B3C", "#F6EEE0"),
    ]:
        c.wave_glint("mid_water", sbx - 5, sby + 3.4 * ss, 20 * ss, 1.3, "#E6F4F8", 0.42)
        c.poly("mid_water", [(sbx - 12 * ss, sby), (sbx + 12 * ss, sby), (sbx + 8 * ss, sby + 3.4 * ss), (sbx - 9 * ss, sby + 3.4 * ss)], hull)
        c.rect("mid_water", sbx - 0.5, sby - 26 * ss, 1.1, 26 * ss, "#5E564E")
        c.poly("mid_water", [(sbx + 0.5, sby - 24 * ss), (sbx + 0.5, sby - 2.6 * ss), (sbx + 11 * ss, sby - 2.6 * ss)], "#FAF6EE")
        c.poly("mid_water", [(sbx - 0.5, sby - 21 * ss), (sbx - 0.5, sby - 2.6 * ss), (sbx - 8 * ss, sby - 2.6 * ss)], jib)


def _draw_palace_of_fine_arts(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    cx, base_y = 562.0, gy - 26.0
    # Warm mirror-lagoon reflection directly below Palace rotunda & pergola!
    c.rect("mid_water", 434, base_y, 256, gy - base_y, grad=lin_grad(434, base_y, 434, gy, "#1E4E6E", "#12324A"))
    for ri in range(8):
        c.wave_glint("mid_water", cx, base_y + 3 + ri * 2.8, 76 - ri * 6, 1.6, "#E8A682", 0.28 - ri * 0.025)
    for ri in range(5):
        c.wave_glint("mid_water", cx, base_y + 5 + ri * 4.2, 30 - ri * 3, 1.6, "#FFE6A8", 0.28 - ri * 0.04)
    for side_r in (-80, 80):
        for ri in range(4):
            c.wave_glint("mid_water", cx + side_r, base_y + 5 + ri * 4.5, 44 - ri * 5, 1.3, "#DFC2A6", 0.20 - ri * 0.03)
    # Lush lagoon-bank cypress & willow shrubbery framing the Palace base
    for sh_x, sh_w in [(444, 14), (470, 11), (654, 12), (678, 15)]:
        c.ellipse("mid_landmark", sh_x, base_y - 7.5, sh_w, 6.2, "#385E48")
        c.ellipse("mid_landmark", sh_x - 3, base_y - 9.5, sh_w * 0.6, 4.2, "#56825C")

    # Raised travertine lagoon embankment & green weeping shrubs
    c.rect("mid_landmark", 432, base_y - 6, 260, 6.5, "#C8B6A0")
    # Sweeping symmetrical curved Beaux-Arts PERGOLA COLONNADE wings (left & right!)
    for side in (-1, 1):
        wx0 = cx + side * 44
        wx1 = cx + side * 124
        lo, hi = min(wx0, wx1), max(wx0, wx1)
        c.rect("mid_landmark", lo, base_y - 42, hi - lo, 6.0, "#DFB89A")
        c.rect("mid_landmark", lo, base_y - 44, hi - lo, 2.4, "#F2DEC8")
        c.rect("mid_landmark", lo, base_y - 36, hi - lo, 2.6, "#B48668")
        for col_i in range(5):
            px_c = lo + 8 + col_i * 16
            c.rect("mid_landmark", px_c - 2.4, base_y - 34, 4.8, 28, "#EAD1B6")
            c.rect("mid_landmark", px_c + 0.8, base_y - 34, 1.6, 28, "#B8886A")
            c.rect("mid_landmark", px_c - 3.2, base_y - 35.5, 6.4, 2.0, "#F6E6D4")
    # Central Monumental Rotunda Stylobate + 8 Tall Corinthian Columns (glow pours BETWEEN columns!)
    c.rect("mid_landmark", cx - 44, base_y - 12, 88, 6.5, "#D2BEAA")
    c.rect("mid_landmark", cx - 36, base_y - 66, 72, 54, "#5E3F38", a=0.34)
    c.rect("lit_night", cx - 32, base_y - 62, 64, 48, "#FFCF80", a=0.36)
    for layer_name in ("mid_landmark", "lit_night"):
        for ox in (-34, -24, -14, -4.5, 4.5, 14, 24, 34):
            c.rect(layer_name, cx + ox - 2.6, base_y - 64, 5.2, 52, "#F2DAC0")
            c.rect(layer_name, cx + ox + 1.0, base_y - 64, 1.6, 52, "#B8866A")
            c.rect(layer_name, cx + ox - 3.4, base_y - 66, 6.8, 2.4, "#FAF0E2")
    # Entablature drum + carved sculptural frieze + coffered terracotta-rose DOME!
    c.rect("mid_landmark", cx - 42, base_y - 80, 84, 15, grad=lin_grad(cx - 42, base_y - 80, cx + 42, base_y - 80, "#DFB296", "#A9765E"))
    c.rect("mid_landmark", cx - 44, base_y - 82, 88, 3.0, "#F6E6D4")
    c.rect("mid_landmark", cx - 36, base_y - 96, 72, 15, grad=lin_grad(cx - 36, base_y - 96, cx + 36, base_y - 96, "#C99678", "#96664E"))
    for fx_r in range(-28, 32, 14):
        c.rect("mid_landmark", cx + fx_r - 3, base_y - 93, 6, 9, "#EBD0B6", a=0.72)
    c.path("mid_landmark", f"M{_r(cx - 34)},{_r(base_y - 96)}Q{_r(cx - 34)},{_r(base_y - 134)},{_r(cx)},{_r(base_y - 136)}Q{_r(cx + 34)},{_r(base_y - 134)},{_r(cx + 34)},{_r(base_y - 96)}Z", "#B96F56")
    c.path("mid_landmark", f"M{_r(cx - 34)},{_r(base_y - 96)}Q{_r(cx - 34)},{_r(base_y - 134)},{_r(cx)},{_r(base_y - 136)}L{_r(cx)},{_r(base_y - 96)}Z", "#D88E72")
    for ox in (-22, -11, 0, 11, 22):
        c.cable_quad("mid_landmark", cx + ox, base_y - 96, cx + ox * 0.72, base_y - 122, cx + ox * 0.14, base_y - 135, 1.2, "#F2DEC8", steps=10)
    # Warm golden architectural uplighting glow crowning the Palace dome!
    c.glow_halo(cx, base_y - 104, 34, "#FFE8A8", "#E68C62", 0.30)
    c.rect("mid_landmark", cx - 4.2, base_y - 144, 8.4, 8.2, "#D88E72")
    c.ellipse("mid_landmark", cx, base_y - 146, 3.2, 3.2, "#E8BA54")


def _draw_boathouse_and_marina_rowhouses(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left Edge: Crisp White-and-Navy MARINA YACHT CLUB Boathouse (x=6..114)
    bx, bw, btop = 6.0, 108.0, 114.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F4F0E8", "#D4CFC4"))
    # Yacht Club shingle texture flecks + nautical pennant flagpole + ship's wheel plaque!
    for fi in range(36):
        c.rect("mid_architecture", bx + 4 + ((fi * 23) % 98), btop + 6 + ((fi * 17) % 60), 3.6, 1.1, "#FFFFFF" if fi % 2 else "#B6B0A4", a=0.28)
    c.rect("mid_architecture", bx + bw * 0.5 - 0.8, btop - 42, 1.6, 16, "#E8E2D6")
    c.poly("mid_architecture", [(bx + bw * 0.5 + 0.8, btop - 42), (bx + bw * 0.5 + 14, btop - 38), (bx + bw * 0.5 + 0.8, btop - 34)], "#C84236")
    # Espresso cups + hanging lantern cords inside boathouse porch!
    for cx_e in (bx + 54, bx + 64, bx + 74):
        c.rect("mid_architecture", cx_e, gy - 20.5, 4.2, 4.5, "#F6F0E4")
        c.rect("lit_night", cx_e, gy - 20.5, 4.2, 4.5, "#F6F0E4", a=0.90)
    c.poly("mid_architecture", [(bx - 4, btop), (bx + bw * 0.5, btop - 26), (bx + bw + 4, btop)], "#233C58")
    c.poly("mid_architecture", [(bx - 4, btop), (bx + bw * 0.5, btop - 26), (bx + bw * 0.5, btop)], "#355576")
    c.ellipse("mid_architecture", bx + bw * 0.5, btop - 9, 5.2, 5.2, "#F4F0E8")
    c.ellipse("mid_architecture", bx + bw * 0.5, btop - 9, 2.8, 2.8, "#2C4C6A")
    # Upper harbor windows + shutters + espresso porch!
    for wx in (bx + 18, bx + 64):
        c.rect("mid_architecture", wx - 5, btop + 14, 4.5, 24, "#264462")
        c.rect("mid_architecture", wx + 24.5, btop + 14, 4.5, 24, "#264462")
        c.rect("mid_architecture", wx, btop + 14, 24, 24, "#28303A")
        c.rect("lit_night", wx + 1.8, btop + 16, 20.4, 20, "#FFE4A2", a=0.82)
        c.rect("lit_night", wx + 11.5, btop + 14, 1.0, 24, "#2E343A", a=0.90)
    c.rect("mid_architecture", bx + 10, gy - 54, bw - 20, 54, "#22262B")
    c.rect("mid_architecture", bx + 12, gy - 52, bw - 24, 38, "#56483A", a=0.72)
    c.rect("lit_night", bx + 12, gy - 52, bw - 24, 38, "#FFD888", a=0.82)
    c.rect("mid_architecture", bx + 20, gy - 34, 22, 13, "#B86E3E", rx=1.2)
    c.rect("lit_night", bx + 20, gy - 34, 22, 13, "#9A562C", a=0.90)
    c.rect("mid_architecture", bx + 12, gy - 14, bw - 24, 14, "#264462")
    c.rect("lit_night", bx + 12, gy - 14, bw - 24, 14, "#1C344C", a=0.92)
    for lp_x in (bx + 36, bx + 72):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.32)
    c.scalloped_awning("mid_architecture", bx + 4, gy - 68, bw - 8, 15, 7, "#264B70", "#FAF6EE", "#182434")

    # 2. Right Edge: Mediterranean Mission-Revival MARINA ROWHOUSES (x=736..954)
    houses = [
        (736.0, 106.0, 108.0, "#F0DFC8", "#CFC0A8", "#B85C42"),
        (846.0, 108.0, 96.0, "#EBC8B6", "#C8A494", "#A44834"),
    ]
    for hx, hw, htop, wall_l, wall_r, tile_c in houses:
        c.rect("mid_architecture", hx, htop, hw, gy - htop, grad=lin_grad(hx, htop, hx + hw, htop, wall_l, wall_r))
        for fi in range(56):
            c.rect("mid_architecture", hx + 4 + ((fi * 29) % int(hw - 8)), htop + 8 + ((fi * 17) % int(gy - htop - 16)), 3.8, 1.3, "#FFF6E8" if fi % 2 else "#9C8474", a=0.26)
        # Curved Spanish Mission terracotta barrel-tile hipped roof + parapet scalloped arch!
        c.poly("mid_architecture", [(hx - 3, htop + 2), (hx + 14, htop - 18), (hx + hw - 14, htop - 18), (hx + hw + 3, htop + 2)], tile_c)
        for tx_b in range(int(hx) + 4, int(hx + hw) - 4, 8):
            c.rect("mid_architecture", tx_b, htop - 10, 3.6, 12, "#803424", a=0.38)
        c.rect("mid_architecture", hx - 2, htop + 1, hw + 4, 4.2, "#FAF2E6")
        # Arched Spanish upper windows w/ flush wrought-iron Juliet balconies & warm shutters!
        for fl_y in (htop + 16, htop + 56):
            for wx in (hx + 16, hx + hw - 44):
                c.rect("mid_architecture", wx - 4.5, fl_y + 4, 4.0, 22, "#466E5E")
                c.rect("mid_architecture", wx + 26.5, fl_y + 4, 4.0, 22, "#466E5E")
                c.rect("mid_architecture", wx, fl_y, 26, 28, "#3B3430", rx=8.0)
                c.rect("lit_night", wx + 2.0, fl_y + 2.4, 22, 23.6, "#FFE29C", rx=6.5, a=0.82)
                c.rect("lit_night", wx + 12.5, fl_y + 2, 1.0, 24, "#3A2820", a=0.88)
                c.rect("mid_architecture", wx + 1.0, fl_y + 20, 24, 1.4, "#242428")
                c.rect("lit_night", wx + 1.0, fl_y + 20, 24, 1.4, "#242428", a=0.92)
                for ri in range(int(wx) + 3, int(wx) + 24, 5):
                    c.rect("mid_architecture", ri, fl_y + 20, 1.0, 6.2, "#242428")
                    c.rect("lit_night", ri, fl_y + 20, 1.0, 6.2, "#242428", a=0.92)
        # Arched mahogany courtyard doorway + terracotta cypress pots & magenta bougainvillea!
        c.rect("mid_architecture", hx + hw * 0.5 - 12, gy - 44, 24, 44, "#4C2E24", rx=9.0)
        c.rect("lit_night", hx + hw * 0.5 - 8.5, gy - 38, 17, 16, "#FFE6A4", rx=6.0, a=0.86)
        for px_c in (hx + 14, hx + hw - 14):
            c.poly("mid_architecture", [(px_c - 4.5, gy - 11), (px_c + 4.5, gy - 11), (px_c + 3.2, gy), (px_c - 3.2, gy)], "#BA6042")
            c.ellipse("mid_architecture", px_c, gy - 19, 3.6, 8.8, "#3B6644")
        c.ellipse("mid_architecture", hx + 22, htop + 48, 8.0, 4.2, "#467048")
        c.ellipse("mid_architecture", hx + 18, htop + 47, 2.8, 2.4, "#C84B78")
        c.ellipse("mid_architecture", hx + 26, htop + 49, 2.6, 2.2, "#E26A94")


def _draw_seawall_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid granite Marina Green seawall promenade (680 flecks!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C2BCB2", "#82827C"))
    for jx in range(44, int(PLACE_VB_W), 76):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#64625E", a=0.34)
    for jy in (gy + 19, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.26)
    for i in range(810):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#565856" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    # Scattered windblown coastal cypress needles & pale bay shells along seawall
    for si in range(24):
        sx_f = 22 + ((si * 113) % 916)
        sy_f = gy + 2 + ((si * 19) % 10)
        c.ellipse("ground_surface", sx_f, sy_f, 1.8, 1.0, "#EFE6D8" if si % 2 else "#5A7254", a=0.58)
    # Iron seawall railing flanking yacht harbor (x=118..424) + coiled-rope harbor bollards!
    for rx in range(122, 422, 26):
        c.rect("near_street", rx - 0.9, gy - 15, 1.8, 16, "#28303A")
    c.rect("near_street", 118, gy - 16, 306, 2.2, "#28303A")
    for blx in (148, 286, 396):
        c.rect("near_street", blx - 4.0, gy - 11, 8.0, 11.5, "#323A44", rx=1.2)
        c.rect("near_street", blx - 5.2, gy - 12.2, 10.4, 2.4, "#4A525C", rx=1.0)
        c.rect("near_street", blx - 4.4, gy - 7.5, 8.8, 2.0, "#C4A672")
        c.rect("near_street", blx - 4.4, gy - 5.0, 8.8, 1.8, "#AE8E5C")
    # Sculpted Monterey cypress framing Palace of Fine Arts rotunda!
    c.botanical_tree(420, gy + 2, 116, 29, 19, "#2C483C", "#42684E", "#648E62", "#8AB278", "#544036", "#826A58", seed=17, bounce_glow=True)
    c.botanical_tree(716, gy + 2, 110, 27, 18, "#2E4A3E", "#466E50", "#689464", "#8CB67C", "#544036", "#826A58", seed=49, bounce_glow=True)
    # Vintage SF waterfront acorn globe lamps
    for lx in (122, 404, 704):
        c.rect("near_street", lx - 1.8, 160, 3.6, gy - 158, "#243638")
        c.rect("near_street", lx - 5.2, 158, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 153, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 153, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 153, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 158), (lx + 7, 158), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_marina() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/sf/marina",
        "Marina",
        "Palace of Fine Arts · Yacht Harbor · Golden Gate · Mission Rowhouses",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_headlands_and_bay(c)
    _draw_palace_of_fine_arts(c)
    _draw_boathouse_and_marina_rowhouses(c)
    _draw_seawall_and_promenade(c)
    return c.to_scene_dict()
