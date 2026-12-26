"""#003 NYC · Brooklyn · Park Slope — v6.2 Master-Craft Lineless Gouache Scene.

Museum-grade New Yorker Cover x Monument Valley x Studio Ghibli editorial craft
matching #001 Williamsburg v6.1 & #002 Midtown v6.2:
  - Golden October sky strata: double diagonal sunset shafts, horizon mist veil, layered
    peach/lavender cumulus banks, cirrus wisps & soaring autumn park birds
  - Distant Downtown Brooklyn clocktower spire & church steeple behind Prospect Park
    multi-tier scalloped autumn canopy ridge + Long Meadow pond glimpse
  - Hero Grand Army Plaza Soldiers' & Sailors' Arch: weathered limestone ashlar, fluted
    Corinthian pilasters w/ capitals, radial voussoirs & keystone, winged Victory spandrels,
    coffered inner barrel vault framing a Prospect Park meadow vista, multi-plane bronze
    Quadriga & flanking pedestals, and warm Blue-Hour architectural uplights
  - Continuous terraced row of 7 Brooklyn Brownstones w/ varied rooflines (slate mansards,
    Queen Anne gable, cast-iron cresting), ashlar courses, bracketed cornices, copper
    downspouts, climbing autumn ivy, pedimented parlor bay windows w/ lived-in backlit
    interiors (Edison pendants, bookshelves, curtains, ferns), perspective stoops w/ stone
    ball finials, English basement gates, glowing fanlights & bronze newel gaslamps
  - Park Slope curb-to-stoop life: Little Free Library, wrought-iron park fence & urn piers,
    5 sculpted botanical Bezier autumn trees, curved-neck cast-iron park lamps w/ silky
    wet pools & bokeh, slatted benches, vintage bicycle w/ basket on hoop rack, terracotta
    mum planters, organic leaf drifts & wet-bluestone wave_glint reflections
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_atmosphere(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 88, PLACE_VB_W, 144, grad=lin_grad(0, 88, 0, 226, "#F8B68E", "#FDE5BF", 0.0, 0.58))
    c.ellipse("sky_haze", 706, 152, 276, 94, grad=rad_grad(706, 152, 276, "#FFEDC4", "#EA987C", 0.44, 0.0))
    # Double October sunset shafts sweeping across Grand Army Plaza Arch & brownstone cornices
    c.poly("sky_haze", [(628, 0), (812, 0), (684, 232), (438, 232)], grad=lin_grad(710, 0, 560, 232, "#FFE6B4", "#FFE6B4", 0.16, 0.0))
    c.poly("sky_haze", [(824, 0), (938, 0), (830, 232), (710, 232)], grad=lin_grad(876, 0, 770, 232, "#FFDCA0", "#FFDCA0", 0.11, 0.0))
    # High-altitude cirrus wisps & layered cumulus cloud banks
    for cx, cy, cw, ch, col, al in [
        (164, 26, 168, 4.8, "#FDE4C8", 0.28),
        (430, 20, 142, 4.0, "#FCDCC2", 0.24),
        (602, 30, 178, 4.6, "#FCDAC0", 0.26),
        (842, 34, 138, 4.2, "#F8D2B8", 0.24),
    ]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(156, 62, 228, 32, "#B49EC2", "#D8B6C6", "#FEE2BC", a=0.54, seed=4)
    c.cumulus_bank(498, 52, 264, 35, "#AE98BE", "#D0B0C4", "#FCD8B4", a=0.52, seed=9)
    c.cumulus_bank(832, 64, 222, 31, "#B69EC2", "#D6B4C4", "#FAD2AE", a=0.50, seed=13)
    # Soft atmospheric horizon mist veil separating park ridge & spires from arch/row
    c.rect("sky_haze", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#FCD8B4", "#FBE4C6", 0.0, 0.30))
    # Flock of autumn birds drifting over Prospect Park
    for gx, gy, gs in [(614, 58, 0.85), (632, 49, 0.70), (648, 62, 0.62), (792, 60, 0.78), (808, 52, 0.64), (398, 44, 0.66)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy}Q{gx - 3 * gs},{gy - 3.5 * gs},{gx},{gy - 0.5 * gs}"
            f"Q{gx + 3 * gs},{gy - 3.5 * gs},{gx + 6 * gs},{gy}"
            f"Q{gx + 2.5 * gs},{gy - 1.8 * gs},{gx},{gy + 1.1 * gs}"
            f"Q{gx - 2.5 * gs},{gy - 1.8 * gs},{gx - 6 * gs},{gy}Z",
            fill="#4F445C",
            a=0.48,
        )


def _draw_far_park_ridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Subtle distant Downtown Brooklyn One Hanson / Williamsburg Savings clocktower spire
    tx = 648.0
    c.rect("far_horizon", tx - 10, gy - 188, 20, 62, grad=lin_grad(tx - 10, gy - 188, tx + 10, gy - 188, "#C2A8B4", "#7C7288"))
    c.rect("far_horizon", tx - 10, gy - 188, 3.0, 62, "#F2CCA6", a=0.52)
    c.rect("far_horizon", tx - 8, gy - 202, 16, 14, "#9A8EA0")
    c.ellipse("far_horizon", tx, gy - 195, 3.6, 3.6, "#F8E8C8", a=0.72)
    c.ellipse("lit_night", tx, gy - 195, 3.4, 3.4, "#FFE8A8", a=0.88)
    c.poly("far_horizon", [(tx - 6.5, gy - 202), (tx, gy - 216), (tx + 6.5, gy - 202)], "#687082")
    c.rect("far_horizon", tx - 0.7, gy - 226, 1.4, 11, "#D6C4B8")
    c.ellipse("lit_night", tx, gy - 226, 1.8, 1.8, "#FF7A68", a=0.90)
    # Soft faint neighboring Brooklyn skyline silhouettes peeking right of ridge
    for bx, bw, bh in [(618, 20, 146), (674, 24, 152), (836, 22, 142), (866, 18, 154)]:
        c.rect("far_horizon", bx, gy - bh, bw, bh - 68, grad=lin_grad(bx, gy - bh, bx + bw, gy - bh, "#AE98A8", "#746E84"), a=0.68)
        c.rect("far_horizon", bx, gy - bh, 2.2, bh - 68, "#F0C8A4", a=0.35)
        for wy in range(int(gy - bh + 8), int(gy - 92), 10):
            c.rect("lit_night", bx + 4, wy, 2.2, 3.2, "#FFD892", a=0.42)
            c.rect("lit_night", bx + bw - 7, wy, 2.2, 3.2, "#FFD892", a=0.34)
    # Subtle Park Slope church slate steeple rising behind brownstone row
    c.rect("far_horizon", 174, gy - 182, 22, 52, "#6E6072")
    c.rect("far_horizon", 174, gy - 182, 3.2, 52, "#B49CA2", a=0.55)
    c.ellipse("far_horizon", 185, gy - 168, 3.2, 3.2, "#3E384A")
    c.poly("far_horizon", [(171, gy - 182), (185, gy - 222), (199, gy - 182)], "#4E5466")
    c.poly("far_horizon", [(171, gy - 182), (185, gy - 222), (182, gy - 182)], "#767E94", a=0.55)
    c.rect("far_horizon", 184, gy - 231, 2.0, 10, "#E6D2BC")
    # Weathered brick chimneys w/ flue pots & curling autumn woodsmoke wisps
    for chx, chy in [(36, 168), (126, 180), (222, 168), (308, 180), (402, 174), (488, 178), (576, 164)]:
        c.rect("far_horizon", chx, gy - chy, 13, 20, "#6E4036")
        c.rect("far_horizon", chx, gy - chy, 3.2, 20, "#9E624E", a=0.65)
        c.rect("far_horizon", chx - 1.2, gy - chy - 2.6, 15.4, 3.0, "#4A2C28")
        c.rect("far_horizon", chx + 2.0, gy - chy - 6.8, 3.2, 4.4, "#B8664A")
        c.rect("far_horizon", chx + 7.6, gy - chy - 6.8, 3.2, 4.4, "#A65A42")
        if chx in (126, 308, 488):
            c.cirrus_streak(chx + 15, gy - chy - 12, 22, 4.2, "#F6E8DE", 0.34)
            c.cirrus_streak(chx + 30, gy - chy - 20, 32, 5.4, "#F0E0D8", 0.20)
    # Multi-tier scalloped Prospect Park autumn forest ridge behind the Arch (x=548..960)
    deep_ridge = [
        (586, 132, 74, "#4A3636"), (646, 148, 80, "#5C3A2E"), (716, 128, 76, "#2E4A34"),
        (788, 154, 86, "#6E4228"), (856, 140, 78, "#58302C"), (924, 148, 84, "#2F4E34"),
    ]
    mid_ridge = [
        (598, 114, 68, "#8A4632"), (656, 128, 72, "#B86234"), (724, 108, 66, "#466E44"),
        (796, 132, 78, "#CE8234"), (862, 118, 72, "#9E4634"), (922, 126, 76, "#4E7446"),
    ]
    for arr, al in [(deep_ridge, 0.90), (mid_ridge, 0.88)]:
        for cx, h, w, col in arr:
            c.path(
                "far_horizon",
                f"M{cx - w},{gy}Q{cx - w * 0.72},{gy - h * 0.72},{cx - w * 0.42},{gy - h * 0.82}"
                f"Q{cx - w * 0.14},{gy - h * 1.08},{cx + w * 0.16},{gy - h * 0.86}"
                f"Q{cx + w * 0.48},{gy - h * 1.02},{cx + w * 0.76},{gy - h * 0.66}"
                f"Q{cx + w * 0.94},{gy - h * 0.34},{cx + w},{gy}Z",
                fill=col,
                a=al,
            )
            c.path(
                "far_horizon",
                f"M{cx - w * 0.64},{gy - h * 0.32}Q{cx - w * 0.22},{gy - h * 0.98},{cx + w * 0.14},{gy - h * 0.56}"
                f"Q{cx - w * 0.18},{gy - h * 0.28},{cx - w * 0.64},{gy - h * 0.32}Z",
                fill=mix(col, "#F6CA78", 0.36),
                a=0.40,
            )
    c.rect("far_horizon", 548, gy - 46, 412, 46, grad=lin_grad(548, gy - 46, 548, gy, "#F6CFA2", "#F6CFA2", 0.0, 0.26))
    c.rect("lit_night", 548, gy - 26, 412, 26, grad=lin_grad(548, gy - 26, 548, gy, "#FFD894", "#FFD894", 0.0, 0.16))


def _draw_park_pond_glimpse(c: PlaceSceneCanvas) -> None:
    """Shimmering Prospect Park Long Meadow pond peeking cleanly inside & beside the Arch."""
    gy = c.ground_y
    c.rect("mid_water", 704, gy - 20, 98, 22, grad=lin_grad(704, gy - 20, 704, gy + 2, "#6E9CB6", "#3C627C"))
    for wx, ww in [(728, 26), (758, 34), (746, 18), (776, 22), (714, 16), (788, 18)]:
        c.wave_glint("mid_water", wx, gy - 10 + (wx % 7), ww, 1.4, "#F8E6C6", 0.58)
    c.wave_glint("lit_night", 752, gy - 8, 36, 2.0, "#FFE09E", 0.50)


def _draw_grand_army_plaza_arch(c: PlaceSceneCanvas) -> None:
    """Monumental Soldiers' & Sailors' Triumphal Arch at Grand Army Plaza (x=752)."""
    gy = c.ground_y
    ax = 752.0
    # Stepped granite plinth + flanking classical pedestal bronze lamp stanchions
    c.rect("mid_landmark", ax - 58, gy - 6, 116, 7, "#8A8078")
    c.rect("mid_landmark", ax - 54, gy - 13, 108, 7.5, "#A89E92")
    c.rect("mid_landmark", ax - 54, gy - 13, 36, 7.5, "#D6CCBE")
    # Main limestone piers (sunlit west left bevel, cool plum-warm east right)
    c.rect("mid_landmark", ax - 49, gy - 134, 98, 121, grad=lin_grad(ax - 49, gy - 134, ax + 49, gy, "#EEE2D0", "#B4A698"))
    c.rect("mid_landmark", ax - 49, gy - 134, 3.0, 121, "#FFF6E6", a=0.58)
    # Weathered ashlar limestone masonry courses (zero lines!)
    for r_i in range(11):
        ay_b = gy - 124 + r_i * 10.2
        c.rect("mid_landmark", ax - 48, ay_b, 96, 1.0, "#9A8E82", a=0.24)
        for k_i in range(3):
            bx = ax - 45 + ((r_i * 17 + k_i * 29) % 72)
            c.rect("mid_landmark", bx, ay_b + 1.4, 15, 7.8, "#F8EFE2" if (r_i + k_i) % 2 == 0 else "#988A7E", a=0.14)
    # 4 Fluted Corinthian pilasters w/ stepped bases, shadow flutes & carved capitals
    for px in (ax - 43, ax - 30, ax + 24, ax + 37):
        c.rect("mid_landmark", px - 1.2, gy - 18, 8.4, 5.2, "#CEC2B2")
        c.rect("mid_landmark", px, gy - 124, 6.2, 106, "#DDD0BE")
        c.rect("mid_landmark", px + 1.4, gy - 124, 1.1, 106, "#A6988A", a=0.52)
        c.rect("mid_landmark", px + 4.4, gy - 124, 1.8, 106, "#8C8076", a=0.58)
        # Carved acanthus capital block
        c.rect("mid_landmark", px - 1.6, gy - 130, 9.4, 6.0, "#E4D8C6")
        c.rect("mid_landmark", px - 2.2, gy - 132.5, 10.6, 2.6, "#F6EFE4")
    # Recessed coffered central barrel arch opening & Prospect Park autumn vista!
    c.arch_win("mid_landmark", ax - 21, gy - 85, 42, 85, "#322E3E")
    c.arch_win("mid_landmark", ax - 18, gy - 82, 36, 82, "#4C4456")
    # Radial trapezoidal stone arch voussoirs & protruding carved keystone (NO bead gaps!)
    import math
    # Clean continuous outer stone archivolt molding ring
    c.arch_win("mid_landmark", ax - 24.5, gy - 88.5, 49, 88.5, "#C8BAAA")
    c.arch_win("mid_landmark", ax - 21.5, gy - 85.5, 43, 85.5, "#EAE0D0")
    for vi in range(11):
        a0 = math.pi + (vi / 11.0) * math.pi
        a1 = math.pi + ((vi + 1) / 11.0) * math.pi
        r_in = 20.6
        r_out = 25.4 if vi != 5 else 27.6
        pts = [
            (ax + math.cos(a0) * r_in, (gy - 64) + math.sin(a0) * r_in),
            (ax + math.cos(a0) * r_out, (gy - 64) + math.sin(a0) * r_out),
            (ax + math.cos(a1) * r_out, (gy - 64) + math.sin(a1) * r_out),
            (ax + math.cos(a1) * r_in, (gy - 64) + math.sin(a1) * r_in),
        ]
        c.poly("mid_landmark", pts, "#F2E8D8" if vi % 2 == 0 else "#CFC2B2")
    # Crisp inner coffered arch barrel reveal & park vista re-cut cleanly on top!
    c.arch_win("mid_landmark", ax - 20.5, gy - 84.5, 41, 84.5, "#322E3E")
    c.arch_win("mid_landmark", ax - 18.0, gy - 82.0, 36, 82.0, "#504658")
    # Concentric recessed coffer ribs strictly inside the vault reveal
    for ci in range(3):
        ang_c = math.pi + (ci + 1) * (math.pi / 4.0)
        cx_c = ax + math.cos(ang_c) * 16.5
        cy_c = (gy - 64) + math.sin(ang_c) * 16.5
        c.ellipse("mid_landmark", cx_c, cy_c, 2.2, 1.8, "#2A2434", a=0.55)
    c.arch_win("mid_landmark", ax - 16, gy - 78, 32, 78, "#A8C0CE", a=0.82)
    c.path("mid_landmark", f"M{ax - 16},{gy - 36}Q{ax - 5},{gy - 58},{ax + 16},{gy - 42}L{ax + 16},{gy}L{ax - 16},{gy}Z", fill="#5E7E4C")
    c.path("mid_landmark", f"M{ax - 16},{gy - 42}Q{ax - 8},{gy - 56},{ax + 4},{gy - 44}L{ax + 4},{gy - 32}L{ax - 16},{gy - 32}Z", fill="#C4783A", a=0.72)
    c.poly("mid_landmark", [(ax - 11, gy), (ax - 2.5, gy - 28), (ax + 3.5, gy - 28), (ax + 11, gy)], "#E2CCA6", a=0.86)
    c.ellipse("mid_landmark", ax + 7, gy - 28, 1.4, 1.4, "#FFF0BE")
    c.rect("lit_night", ax - 16, gy - 20, 32, 20, grad=lin_grad(ax, gy - 20, ax, gy, "#FFE09E", "#FFE09E", 0.0, 0.46))
    c.ellipse("lit_night", ax, gy - 64, 15.0, 15.0, grad=rad_grad(ax, gy - 64, 15.0, "#FFE2A2", "#E88E38", 0.30, 0.0))
    # Sculpted Winged Victory spandrel bas-reliefs flanking the arch crown
    for side in (-1, 1):
        cx = ax + side * 24.5
        c.poly("mid_landmark", [(cx, gy - 98), (cx - side * 5, gy - 103), (cx + side * 6, gy - 106), (cx + side * 4, gy - 96)], "#CFC2B2")
        c.poly("mid_landmark", [(cx, gy - 98), (cx + side * 5, gy - 102), (cx + side * 2, gy - 94)], "#F4ECE0", a=0.80)
        c.ellipse("mid_landmark", cx - side * 2, gy - 96, 2.6, 2.6, "#EAE0D0")
    # Cornice dentils + attic frieze inscription block + flanking bronze Army/Navy pedestals!
    c.cornice_dentils("mid_landmark", ax - 53, gy - 143, 106, 9.0, "#B0A496", "#F6EFE4", "#544A4A")
    c.rect("mid_landmark", ax - 43, gy - 163, 86, 20, grad=lin_grad(ax - 43, gy - 163, ax + 43, gy - 143, "#EAE0CE", "#ACA092"))
    # Carved attic frieze band
    for fi in range(7):
        c.rect("mid_landmark", ax - 34 + fi * 10, gy - 154, 6.2, 2.6, "#9A8E82", a=0.45)
    c.rect("mid_landmark", ax - 45, gy - 166.5, 90, 3.8, "#F4ECE0")
    # Flanking bronze Army/Navy pier sculptures (resting on plinth shoulders)
    for side in (-1, 1):
        sx = ax + side * 37
        c.rect("mid_landmark", sx - 6, gy - 170, 12, 4.0, "#46685E")
        c.poly("mid_landmark", [(sx - 4, gy - 170), (sx - 2, gy - 180), (sx + 2, gy - 180), (sx + 4, gy - 170)], "#547B70")
        c.poly("mid_landmark", [(sx - 1, gy - 180), (sx - side * 4, gy - 186), (sx + side * 2, gy - 182)], "#7CA698")
    # Sculpted multi-plane verdigris-patina bronze Quadriga (chariot + 4 rearing horses + Nike)
    c.rect("mid_landmark", ax - 28, gy - 172, 56, 6.0, "#42645A", rx=1.2)
    c.rect("mid_landmark", ax - 28, gy - 172, 18, 2.2, "#92BCAC", a=0.65)
    # 4 layered horses (west sunlit rim, east shaded bronze)
    for hx, hs in [(ax - 24, -1), (ax - 15, -1), (ax + 15, 1), (ax + 24, 1)]:
        c.rect("mid_landmark", hx - 4.2, gy - 180, 8.4, 8.2, "#4B7066", rx=1.8)
        c.poly("mid_landmark", [(hx, gy - 178), (hx + hs * 5.2, gy - 186), (hx + hs * 2.2, gy - 188), (hx - hs * 1.6, gy - 180)], "#628E80")
        c.poly("mid_landmark", [(hx + hs * 2.0, gy - 187), (hx + hs * 4.8, gy - 189), (hx + hs * 3.8, gy - 183)], "#8CB8A8")
    # Chariot cab, spoked wheel sheen, bronze reins & Winged Victory w/ sunlit rim
    c.rect("mid_landmark", ax - 8.5, gy - 181, 17, 10, "#4A6E64", rx=1.6)
    c.ellipse("mid_landmark", ax - 5, gy - 174, 3.8, 3.8, "#94BEB0", a=0.78)
    c.ellipse("mid_landmark", ax - 5, gy - 174, 2.2, 2.2, "#46685E")
    c.beam("mid_landmark", ax - 2, gy - 186, ax - 19, gy - 181, 0.85, "#A6CEBE", 0.85)
    c.beam("mid_landmark", ax + 2, gy - 186, ax + 19, gy - 181, 0.85, "#A6CEBE", 0.78)
    c.poly("mid_landmark", [(ax - 5.5, gy - 181), (ax - 1.2, gy - 199), (ax + 2.2, gy - 199), (ax + 5.8, gy - 181)], "#689688")
    c.poly("mid_landmark", [(ax - 1.0, gy - 194), (ax - 16, gy - 204), (ax - 8, gy - 191), (ax - 3.5, gy - 187)], "#8CB8A8")
    c.poly("mid_landmark", [(ax + 2.0, gy - 194), (ax + 16, gy - 204), (ax + 9, gy - 191), (ax + 4.0, gy - 187)], "#6C9688")
    c.ellipse("mid_landmark", ax + 0.5, gy - 201, 2.2, 2.4, "#A0C8B8")
    # Framing plaza bronze lantern bollards beside the plinth
    for plx in (ax - 60, ax + 60):
        c.rect("mid_landmark", plx - 2.6, gy - 16, 5.2, 16, "#4A5250", rx=0.8)
        c.rect("mid_landmark", plx - 3.4, gy - 18, 6.8, 2.4, "#74807C", rx=0.6)
        c.ellipse("mid_landmark", plx, gy - 20.6, 2.4, 2.4, "#FFF4CE")
        c.glow_halo(plx, gy - 20.6, 12, "#FFE090", "#E88E38", 0.72)
    # Warm Blue-Hour architectural uplights kissing pilasters, coffered vault & bronze Quadriga!
    c.poly("lit_night", [(ax - 44, gy - 13), (ax - 24, gy - 13), (ax - 22, gy - 126), (ax - 46, gy - 126)], grad=lin_grad(ax - 34, gy - 13, ax - 34, gy - 126, "#FFE296", "#FFE296", 0.28, 0.0))
    c.poly("lit_night", [(ax + 24, gy - 13), (ax + 44, gy - 13), (ax + 46, gy - 126), (ax + 22, gy - 126)], grad=lin_grad(ax + 34, gy - 13, ax + 34, gy - 126, "#FFE296", "#FFE296", 0.26, 0.0))
    c.glow_halo(ax - 34, gy - 18, 26, "#FFE49E", "#E88E38", 0.62)
    c.glow_halo(ax + 34, gy - 18, 26, "#FFE49E", "#E88E38", 0.60)
    c.glow_halo(ax, gy - 154, 36, "#FFE6A8", "#D8A464", 0.46)
    c.glow_halo(ax, gy - 186, 26, "#FFE8AE", "#90C0AE", 0.34)


def _draw_brownstone_window(
    c: PlaceSceneCanvas,
    wx: float,
    wy: float,
    ww: float,
    wh: float,
    is_lit: bool,
    lintel_style: str,
    sill_col: str,
    is_parlor: bool,
    seed: int,
) -> None:
    """Lived-in double-hung Brooklyn brownstone window w/ lintels, curtains, pendants & bookshelves."""
    # Decorative carved lintel above reveal
    if lintel_style == "pediment":
        c.poly("mid_architecture", [(wx - 2.6, wy - 0.5), (wx + ww * 0.5, wy - 6.0), (wx + ww + 2.6, wy - 0.5)], sill_col)
        c.poly("mid_architecture", [(wx - 1.2, wy - 0.5), (wx + ww * 0.5, wy - 4.2), (wx + ww + 1.2, wy - 0.5)], mix(sill_col, "#4E3A32", 0.28))
    elif lintel_style == "bracketed":
        c.rect("mid_architecture", wx - 2.6, wy - 4.0, ww + 5.2, 4.0, sill_col, rx=0.6)
        c.rect("mid_architecture", wx - 1.8, wy - 0.4, 2.2, 3.2, mix(sill_col, "#4E3A32", 0.32))
        c.rect("mid_architecture", wx + ww - 0.4, wy - 0.4, 2.2, 3.2, mix(sill_col, "#4E3A32", 0.32))
    else:
        c.rect("mid_architecture", wx - 2.0, wy - 3.2, ww + 4.0, 3.4, sill_col, rx=0.8)
    # Recessed dark window frame
    c.rect("mid_architecture", wx, wy, ww, wh, "#2A2434", rx=1.2)
    if is_lit:
        c.rect("lit_night", wx + 1.3, wy + 1.3, ww - 2.6, wh - 2.6, grad=lin_grad(wx, wy, wx, wy + wh, "#FFF0BE", "#EAB862"), rx=0.8, a=0.92)
        # Warm ceiling glow band
        c.rect("lit_night", wx + 1.3, wy + 1.3, ww - 2.6, 3.0, "#FFF9DE", a=0.68)
        # Parlor bookshelves w/ colorful book spines OR table lamp silhouette!
        if is_parlor and seed % 2 == 0:
            by = wy + wh - 6.6
            c.rect("lit_night", wx + 2.4, by, ww - 4.8, 1.0, "#5E3C2C", a=0.82)
            for bi, bc in enumerate(["#A84438", "#3E6A6E", "#C88E38", "#4A5A7E", "#8A4A52"]):
                bx = wx + 3.2 + bi * ((ww - 8.4) / 5.0)
                if bx + 2.4 < wx + ww - 3.0:
                    c.rect("lit_night", bx, by - 4.2 + (bi % 2), 2.1, 4.2 - (bi % 2), bc, a=0.84)
        elif seed % 3 == 1:
            # Cozy potted sill fern silhouette
            c.ellipse("lit_night", wx + ww * 0.5, wy + wh - 4.2, 4.2, 2.4, "#3E603A", a=0.82)
            c.rect("lit_night", wx + ww * 0.5 - 2.2, wy + wh - 3.2, 4.4, 2.4, "#8E4A36", a=0.85)
        # Sheer pleated curtains
        cw = max(3.6, ww * 0.16)
        c.rect("lit_night", wx + 1.3, wy + 1.3, cw, wh - 2.6, "#B26C52", a=0.48)
        c.rect("lit_night", wx + ww - 1.3 - cw, wy + 1.3, cw, wh - 2.6, "#B26C52", a=0.48)
        # Hanging Edison pendant bulb
        c.rect("lit_night", wx + ww * 0.5 - 0.45, wy + 1.3, 0.9, 5.4, "#3A2C2E", a=0.78)
        c.ellipse("lit_night", wx + ww * 0.5, wy + 7.2, 1.8, 1.3, "#FFFBE2", a=0.96)
        # Diagonal glass sheen preserved cleanly at Blue Hour
        c.poly("lit_night", [(wx + 2.5, wy + wh - 3.0), (wx + ww * 0.55, wy + 2.5), (wx + ww * 0.72, wy + 2.5), (wx + ww * 0.22, wy + wh - 3.0)], "#B8DCF0", a=0.18)
        # Double-hung sash rail
        c.rect("lit_night", wx + 0.8, wy + wh * 0.5, ww - 1.6, 1.4, "#3B2E30", a=0.90)
    else:
        # Cool dusk reflection sheen on unlit glass
        c.poly("mid_architecture", [(wx + 2.5, wy + wh - 3.0), (wx + ww * 0.55, wy + 2.5), (wx + ww * 0.72, wy + 2.5), (wx + ww * 0.22, wy + wh - 3.0)], "#A6C6DC", a=0.26)
    c.rect("mid_architecture", wx, wy + wh * 0.5, ww, 1.3, "#3E3236")
    # Projecting stone sill + under-sill cast shadow
    c.rect("mid_architecture", wx - 1.5, wy + wh + 2.2, ww + 3.0, 1.8, "#26181A", a=0.32)
    c.rect("mid_architecture", wx - 2.0, wy + wh - 0.5, ww + 4.0, 2.8, sill_col, rx=0.5)


def _draw_brownstone_row(c: PlaceSceneCanvas) -> None:
    """Continuous terraced row of 7 stately Brooklyn Brownstones (x=-4..612)."""
    gy = c.ground_y
    specs = [
        (-4, 88, 152, "#7C4E3E", "#5A362C", "#422A28", "bracketed", False, False),
        (84, 88, 162, "#9A6650", "#724838", "#4A2E26", "pediment", True, False),
        (172, 88, 148, "#6E483E", "#4C302A", "#3B2624", "flat", False, False),
        (260, 88, 164, "#A87A5C", "#7C5642", "#4E342A", "pediment", False, True),
        (348, 88, 154, "#865644", "#603B30", "#3E2624", "bracketed", True, False),
        (436, 88, 158, "#94624E", "#6C4436", "#462C26", "pediment", False, False),
        (524, 88, 146, "#7A4C40", "#56342C", "#3C2422", "flat", False, False),
    ]
    for idx, (bx, bw, bh, wall, shade, cornice, lintel, has_mansard, has_gable) in enumerate(specs):
        sill_col = mix(wall, "#F0DEC8", 0.38)
        # Main sandstone facade + sunlit west bevel + cool shaded party edge
        c.rect("mid_architecture", bx, gy - bh, bw + 1, bh, grad=lin_grad(bx, gy - bh, bx + bw, gy, wall, shade))
        c.rect("mid_architecture", bx, gy - bh, 2.2, bh, mix(wall, "#FFE4C2", 0.24), a=0.50)
        # Optional slate mansard roof w/ dormers & cresting OR stepped Queen Anne gable
        if has_mansard:
            c.poly("mid_architecture", [(bx + 2, gy - bh - 9), (bx + 10, gy - bh - 24), (bx + bw - 10, gy - bh - 24), (bx + bw - 2, gy - bh - 9)], "#42485A")
            c.rect("mid_architecture", bx + 10, gy - bh - 24.5, bw - 20, 1.8, "#8A94A8", a=0.65)
            # Delicate cast-iron rooftop cresting spikes
            for crx in range(int(bx + 13), int(bx + bw - 12), 7):
                c.rect("mid_architecture", crx, gy - bh - 28, 1.0, 4.0, "#383E4C")
                c.ellipse("mid_architecture", crx + 0.5, gy - bh - 28.4, 0.9, 0.9, "#6E788E")
            for dx in (bx + 18, bx + 52):
                c.rect("mid_architecture", dx, gy - bh - 21, 16, 12, "#2E2A3A", rx=1.0)
                c.poly("mid_architecture", [(dx - 2, gy - bh - 21), (dx + 8, gy - bh - 27), (dx + 18, gy - bh - 21)], "#687286")
                c.rect("lit_night", dx + 2, gy - bh - 19, 12, 8.5, "#FFD88E", a=0.78)
        elif has_gable:
            c.poly("mid_architecture", [(bx + 6, gy - bh - 9), (bx + 22, gy - bh - 24), (bx + bw - 22, gy - bh - 24), (bx + bw - 6, gy - bh - 9)], wall)
            c.rect("mid_architecture", bx + 20, gy - bh - 26, bw - 40, 3.0, sill_col)
            c.rect("mid_architecture", bx + bw * 0.5 - 0.8, gy - bh - 33, 1.6, 8.0, "#465852")
            c.ellipse("mid_architecture", bx + bw * 0.5, gy - bh - 17, 5.2, 5.2, "#2C2434")
            c.ellipse("lit_night", bx + bw * 0.5, gy - bh - 17, 4.0, 4.0, "#FFD88E", a=0.84)
        # Rusticated vermiculated basement plinth strip
        c.rect("mid_architecture", bx, gy - 18, bw + 1, 18, shade)
        for rb in range(3):
            c.rect("mid_architecture", bx, gy - 18 + rb * 6, bw + 1, 1.1, "#2A1B1A", a=0.28)
        # Weathered ashlar masonry courses (zero lines!)
        for r_i in range(13):
            ry_b = gy - bh + 12 + r_i * 10.2
            for k_i in range(3):
                ax_b = bx + 4 + ((r_i * 29 + k_i * 23 + idx * 11) % 62)
                c.rect("mid_architecture", ax_b, ry_b, 14, 3.0, mix(wall, "#FFF0DE", 0.14) if (r_i + k_i) % 2 == 0 else shade, a=0.26, rx=0.4)
        # Party-wall copper downspout
        c.rect("mid_architecture", bx + bw - 3.6, gy - bh - 4, 2.4, bh + 2, "#46685E", a=0.78)
        c.rect("mid_architecture", bx + bw - 3.6, gy - bh - 4, 0.9, bh + 2, "#7BA696", a=0.55)
        # Ornate projecting bracketed cornice + cast shadow
        c.cornice_dentils("mid_architecture", bx - 1, gy - bh - 9, bw + 2, 9.0, cornice, mix(cornice, "#EAD4BE", 0.36), "#26181A")
        # Projecting polygonal bay window column w/ 3D bevel
        bay_x = bx + 10
        bay_w = bw * 0.44
        c.rect("mid_architecture", bay_x, gy - bh + 22, bay_w, bh - 42, shade, a=0.38)
        c.rect("mid_architecture", bay_x, gy - bh + 22, 3.2, bh - 42, mix(wall, "#F4DEC8", 0.22), a=0.38)
        for r in range(3):
            wy = gy - bh + 24 + r * 32
            wh = 24.0 if r == 2 else 20.0
            # Keep panes behind street tree crowns (x=172, 350, 524) unlit so ZERO night bleed crosses foliage!
            bay_x1 = bay_x + bay_w - 4
            occluded_bay = r >= 1 and any((bay_x + 4 < tx + 46 and bay_x1 > tx - 46) for tx in (172.0, 350.0, 524.0))
            is_lit = (not occluded_bay) and ((idx + r) % 3 != 1)
            _draw_brownstone_window(c, bay_x + 4, wy, bay_w - 8, wh, is_lit, lintel, sill_col, r == 2, idx * 7 + r)
            if r < 2:
                swx = bx + bw * 0.62
                occluded_side = r >= 1 and any((swx < tx + 44 and swx + 20 > tx - 44) for tx in (172.0, 350.0, 524.0))
                _draw_brownstone_window(c, swx, wy, 20, wh, (not occluded_side) and ((idx * 2 + r) % 3 == 0), "flat", sill_col, False, idx * 5 + r)
        # Overflowing parlor window flower boxes
        if idx % 2 == 0:
            c.rect("mid_architecture", bay_x + 3, gy - 44, bay_w - 6, 4.4, "#5E3C2C", rx=0.8)
            for fx, fc in [(6, "#4E7848"), (12, "#D86E56"), (18, "#5E8A52"), (24, "#F2B858"), (30, "#4E7848")]:
                c.ellipse("mid_architecture", bay_x + fx, gy - 45.8, 3.1, 2.4, fc)
        # Carved sandstone entrance stoop w/ cheek walls, ball finials, English basement & gaslamp!
        sx = bx + bw * 0.56
        sw = bw * 0.36
        # Recessed dark-wood double door + stained-glass fanlight transom (skip glow behind trunks)
        c.arch_win("mid_architecture", sx + 4, gy - 54, sw - 8, 28, "#362420")
        if all(abs(sx + sw * 0.5 - tx) > 28 for tx in (172.0, 350.0, 524.0)):
            c.rect("lit_night", sx + 7, gy - 46, sw - 14, 7.0, "#FFE4A6", a=0.92)
        c.rect("mid_architecture", sx + sw * 0.5 - 0.6, gy - 46, 1.2, 7.0, "#3A2824")
        c.ellipse("mid_architecture", sx + sw * 0.5 + 3, gy - 34, 1.2, 1.2, "#DFB86C")
        # Perspective stone stoop treads w/ shadow risers
        c.rect("mid_architecture", sx, gy - 26, sw, 26, shade)
        for st in range(5):
            ty = gy - 25 + st * 5.0
            c.rect("mid_architecture", sx, ty + 2.4, sw, 2.0, "#241618", a=0.35)
            c.rect("mid_architecture", sx, ty, sw, 2.6, mix(wall, "#F2DEC8", 0.34))
        # Stepped cheek wall + carved sandstone ball finial + terracotta mum pot!
        c.rect("mid_architecture", sx - 2.6, gy - 30, 3.8, 30, mix(wall, "#DFC8B0", 0.20))
        c.ellipse("mid_architecture", sx - 0.7, gy - 32.5, 2.6, 2.6, sill_col)
        c.rect("mid_architecture", sx + sw - 1.2, gy - 30, 3.4, 30, shade)
        # Wrought-iron balustrade & glowing stoop newel bronze globe lantern!
        c.rect("mid_architecture", sx - 1.2, gy - 36, 2.2, 36, "#24222C")
        c.rect("mid_architecture", sx + sw - 1.0, gy - 35, 2.2, 35, "#24222C")
        c.ellipse("mid_architecture", sx - 0.1, gy - 38.5, 2.8, 2.8, "#FFF4CE")
        c.glow_halo(sx - 0.1, gy - 38.5, 14, "#FFE090", "#E88E38", 0.78)
        # English basement recessed gate beneath bay window + single clean spear fence!
        c.rect("mid_architecture", bay_x + 4, gy - 12, 12, 12, "#241C24")
        c.rect("lit_night", bay_x + 6, gy - 10, 8, 5.5, "#FFD284", a=0.46)
        c.rect("mid_architecture", bay_x - 2, gy - 12, bay_w + 4, 1.6, "#262430")
        for fx in range(int(bay_x), int(bay_x + bay_w + 2), 6):
            c.rect("mid_architecture", fx, gy - 13.5, 1.2, 13.5, "#262430")
        # Climbing Boston ivy turning crimson-gold up party walls (multi-tuft organic clusters!)
        if idx in (1, 4, 6):
            for iv_i in range(8):
                iy = gy - 16 - iv_i * 11
                ix = bx + 5 + (iv_i % 2) * 3.5
                col = "#466E44" if iv_i % 3 == 0 else ("#C45234" if iv_i % 3 == 1 else "#E09840")
                c.ellipse("mid_architecture", ix, iy, 4.2, 3.0, col, a=0.88)
                c.ellipse("mid_architecture", ix + 2.4, iy - 2.2, 2.8, 2.0, mix(col, "#FFE096", 0.25), a=0.68)
        # Terracotta mum pot tucked beside stoops on alternating houses
        if idx in (0, 2, 5):
            c.rect("mid_architecture", sx + sw + 2, gy - 6.2, 5.2, 6.2, "#B45C3E", rx=0.8)
            c.ellipse("mid_architecture", sx + sw + 4.6, gy - 8.2, 4.4, 3.0, "#D4783A" if idx == 2 else "#A83E38")


def _draw_park_and_sidewalk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Hand-laid bluestone flagstone sidewalk (warm-blue slate palette, ZERO uniform bricks!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#AFA69C", "#5E5A5E"))
    # Cobble curb apron + rounded curb gutter stones along bottom edge (y=302..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 3.8, "#DED4C4", a=0.74)
    c.rect("ground_surface", 0, gy + 12.0, PLACE_VB_W, 1.8, "#342E34", a=0.26)
    c.rect("ground_surface", 0, 300, PLACE_VB_W, 20, grad=lin_grad(0, 300, 0, 320, "#4C4A52", "#34323A"))
    c.rect("ground_surface", 0, 298.5, PLACE_VB_W, 2.8, "#BDB6AC", a=0.68)
    for gx_c in range(0, 960, 22):
        c.rect("ground_surface", gx_c + 1, 304, 19, 14, "#5E5C64" if (gx_c // 22) % 2 == 0 else "#4A4850", a=0.42, rx=2.2)
    rows = [(14, 13, 54, 0.24), (31, 17, 74, 0.26), (52, 20, 94, 0.24), (74, 15, 114, 0.20)]
    for r_i, (dy, sh, avg_w, al) in enumerate(rows):
        sx = -14.0 + (r_i * 31) % 42
        k = 0
        while sx < PLACE_VB_W + 10:
            sw = avg_w + ((k * 19 + r_i * 23) % 26) - 10
            tone = "#CEC8BE" if (k + r_i) % 3 == 0 else ("#7C7A82" if (k + r_i) % 3 == 1 else "#A49E98")
            c.poly("ground_surface", [(sx + 2, gy + dy), (sx + sw, gy + dy + 1), (sx + sw + 5, gy + dy + sh), (sx - 2, gy + dy + sh)], fill=tone, a=al)
            sx += sw + 5.0
            k += 1
    # Limestone/bluestone granite micro-flecks
    for i in range(60):
        fx = (i * 53 + 13) % 948 + 6
        fy = gy + 15 + ((i * 19 + 5) % 69)
        c.ellipse("ground_surface", fx, fy, 1.7 + (i % 3) * 0.6, 0.85, "#3E383C" if i % 2 == 0 else "#ECE4D8", a=0.22)
    # Cast fence/stoop shadow striations stretching SE across upper edge
    for sx in range(0, 610, 44):
        c.poly("ground_surface", [(sx, gy), (sx + 18, gy), (sx + 34, gy + 14), (sx + 16, gy + 14)], "#2A202E", a=0.14)

    # Low limestone Prospect Park garden wall + wrought-iron spear fence + carved urn piers!
    for wx, ww in [(614, 84), (808, 156)]:
        c.rect("near_street", wx, gy - 16, ww, 16, "#BFB4A4", rx=1.0)
        c.rect("near_street", wx, gy - 10, ww, 1.0, "#8E8276", a=0.35)
        c.rect("near_street", wx - 2, gy - 18.5, ww + 4, 3.2, "#E8DDD0", rx=0.8)
        # Wrought-iron spear park fence crowning wall
        c.rect("near_street", wx, gy - 32, ww, 1.6, "#202A28")
        for fx in range(wx + 4, wx + ww - 2, 7):
            c.rect("near_street", fx, gy - 34, 1.2, 16, "#202A28")
            c.poly("near_street", [(fx - 0.8, gy - 34), (fx + 0.6, gy - 37), (fx + 2.0, gy - 34)], "#202A28")
    for pix in (694.0, 808.0):
        c.rect("near_street", pix - 5, gy - 26, 10, 26, "#D2C6B6", rx=1.0)
        c.rect("near_street", pix - 6.8, gy - 28.5, 13.6, 3.2, "#EFE4D6", rx=0.8)
        c.ellipse("near_street", pix, gy - 32.5, 4.8, 3.8, "#5A4E4C")
        c.ellipse("near_street", pix, gy - 36.2, 5.4, 3.0, "#4E7848")
        c.ellipse("near_street", pix - 2.0, gy - 37.6, 2.2, 1.8, "#D46E4E")
        c.ellipse("near_street", pix + 2.2, gy - 37.2, 2.0, 1.6, "#F0B856")
    for hx, hw in [(624, 52), (822, 64), (904, 52)]:
        c.path("near_street", f"M{hx},{gy - 18}Q{hx + hw * 0.25},{gy - 34},{hx + hw * 0.5},{gy - 28}Q{hx + hw * 0.78},{gy - 35},{hx + hw},{gy - 18}Z", fill="#466E44")

    # 5 SCULPTED BOTANICAL BEZIER AUTUMN TREES framing party walls cleanly (zero lit window bleed!)
    c.botanical_tree(172, gy, 112, 42, 31, "#6E2E22", "#B85432", "#E88E44", "#FBD076", seed=4, bounce_glow=True)
    c.botanical_tree(350, gy, 116, 44, 32, "#7A481E", "#C8822E", "#F2BE4E", "#FDE696", seed=8, bounce_glow=True)
    c.botanical_tree(524, gy, 108, 40, 29, "#2E4A32", "#507848", "#8AB060", "#C8D67E", seed=12, bounce_glow=True)
    c.botanical_tree(660, gy, 120, 46, 33, "#6E2B26", "#AE4636", "#DE7E52", "#F8C284", seed=17, bounce_glow=True)
    c.botanical_tree(886, gy, 118, 48, 32, "#72441E", "#C27E32", "#F0BA4C", "#FDE490", seed=23, bounce_glow=True)

    # Little Free Library wooden book-box perched openly beside brownstone #2 stoop (x=252)
    lfx = 252.0
    c.rect("near_street", lfx - 1.5, gy - 20, 3.0, 20, "#5C3E2E")
    c.rect("near_street", lfx - 8.5, gy - 33, 17, 13.5, "#3E6B62", rx=0.8)
    c.poly("near_street", [(lfx - 10.5, gy - 33), (lfx, gy - 39), (lfx + 10.5, gy - 33)], "#9A4A36")
    c.rect("near_street", lfx - 6.8, gy - 30.8, 13.6, 9.4, "#2A242E")
    c.rect("lit_night", lfx - 6.2, gy - 30.2, 12.4, 8.2, "#FFE2A2", a=0.86)
    c.rect("lit_night", lfx - 6.2, gy - 30.2, 12.4, 1.8, "#FFF8DC", a=0.78)
    for bi, bc in enumerate(["#A84438", "#3E6E78", "#D4963C", "#5E7A4A", "#8A4458"]):
        c.rect("near_street", lfx - 5.4 + bi * 2.2, gy - 28.0 + (bi % 2), 1.8, 6.2 - (bi % 2), bc)
    c.rect("near_street", lfx - 0.5, gy - 30.8, 1.0, 9.4, "#2F4E48", a=0.72)
    c.glow_halo(lfx, gy - 27, 14, "#FFE4A2", "#D88E38", 0.42)

    # Slatted Prospect Park green-iron & wood benches + dark-green cast-iron trash bin
    for bnx in (626.0, 822.0):
        c.ellipse("ground_surface", bnx + 18, gy + 2, 22, 3.4, "#241926", a=0.30)
        c.rect("near_street", bnx, gy - 12, 38, 3.2, "#A6764E", rx=0.8)
        c.rect("near_street", bnx, gy - 8, 38, 2.8, "#865E3E", rx=0.8)
        c.rect("near_street", bnx + 3, gy - 13, 2.2, 13.5, "#1E3C2E")
        c.rect("near_street", bnx + 33, gy - 13, 2.2, 13.5, "#1E3C2E")
        c.rect("near_street", bnx + 1, gy - 11.5, 4.0, 1.4, "#2C5040")
        c.rect("near_street", bnx + 33, gy - 11.5, 4.0, 1.4, "#2C5040")
    c.rect("near_street", 674, gy - 15, 9.5, 15, "#243E32", rx=1.4)
    c.rect("near_street", 673, gy - 16.5, 11.5, 2.2, "#192C24", rx=0.8)

    # Black iron hoop bike rack + vintage teal commuter bicycle w/ wicker basket (x=422)
    bx = 422.0
    c.rect("near_street", bx - 15, gy - 16, 1.8, 16, "#2C2E38")
    c.rect("near_street", bx + 13, gy - 16, 1.8, 16, "#2C2E38")
    c.rect("near_street", bx - 15, gy - 16.5, 29.8, 1.8, "#2C2E38", rx=0.8)
    for wx in (bx - 10, bx + 10):
        c.ellipse("near_street", wx, gy - 6.5, 6.4, 6.4, "#282430")
        c.ellipse("near_street", wx, gy - 6.5, 4.7, 4.7, "#8C7868")
        c.beam("near_street", wx - 4.2, gy - 6.5, wx + 4.2, gy - 6.5, 0.7, "#BEB4AA", 0.75)
        c.beam("near_street", wx, gy - 10.7, wx, gy - 2.3, 0.7, "#BEB4AA", 0.75)
    c.beam("near_street", bx - 10, gy - 6.5, bx - 1, gy - 14.2, 1.5, "#3E6E78")
    c.beam("near_street", bx - 1, gy - 14.2, bx + 8.2, gy - 14.2, 1.4, "#3E6E78")
    c.beam("near_street", bx + 8.2, gy - 14.2, bx + 10, gy - 6.5, 1.4, "#2A2630")
    c.rect("near_street", bx - 3.6, gy - 16.2, 5.2, 1.5, "#2A2630", rx=0.6)
    c.rect("near_street", bx + 9.0, gy - 15.6, 5.6, 4.4, "#B88A56", rx=0.8)
    c.ellipse("near_street", bx + 11.8, gy - 16.8, 2.6, 1.8, "#D46E4E")

    # Drifting mid-air autumn leaves
    for idx, (lx, ly) in enumerate([
        (146, gy - 68), (168, gy - 44), (368, gy - 72), (388, gy - 48),
        (574, gy - 64), (686, gy - 58), (854, gy - 66), (912, gy - 42),
    ]):
        c.ellipse("near_street", lx, ly, 2.8, 1.4, "#F0B64A" if idx % 2 == 0 else "#D45834", a=0.84)

    # Ornate curved-neck NYC Park cast-iron streetlamps + silky wet rain pools & bokeh
    for lx in (224, 466, 704, 932):
        c.rect("near_street", lx - 1.8, gy - 72, 3.6, 74, "#213E34")
        c.rect("near_street", lx - 4.4, gy - 10, 8.8, 10, "#193028", rx=1.4)
        c.cable_quad("near_street", lx, gy - 70, lx + 8, gy - 77, lx + 14, gy - 71, 1.8, "#213E34", steps=8)
        c.ellipse("near_street", lx + 14, gy - 68.5, 3.8, 2.8, "#FFF6D8")
        c.glow_halo(lx + 14, gy - 68.5, 26, "#FFE8A4", "#E89238", 0.82)
        c.poly("lit_night", [(lx + 11, gy - 66), (lx + 17, gy - 66), (lx + 54, gy + 18), (lx - 26, gy + 18)], grad=lin_grad(lx + 14, gy - 66, lx + 14, gy + 18, "#FFE096", "#FFE096", 0.24, 0.0))
        c.ellipse("lit_night", lx + 14, gy + 18, 64, 12, grad=rad_grad(lx + 14, gy + 18, 64, "#FFDC8C", "#E88E38", 0.34, 0.0))
        c.wave_glint("lit_night", lx + 14, 301.2, 54, 1.8, "#FFE2A2", 0.28)
        for bxp, byp, br in [(lx + 6, gy - 44, 1.3), (lx + 22, gy - 32, 1.1), (lx + 10, gy - 16, 1.2), (lx + 18, gy - 54, 1.0)]:
            c.ellipse("lit_night", bxp, byp, br, br, "#FFF4CE", a=0.52)

    # Organic wind-blown maple/oak leaf drifts tucked along curb, tree pits & flagstones
    leaf_clusters = [
        (100, 6), (110, 10), (124, 5), (132, 14), (144, 22), (176, 30), (210, 18), (242, 42),
        (288, 26), (316, 7), (328, 12), (344, 6), (356, 16), (378, 38), (412, 24), (446, 48),
        (484, 28), (528, 8), (540, 11), (558, 6), (572, 16), (596, 34), (636, 22), (652, 7),
        (666, 12), (682, 8), (716, 32), (764, 44), (804, 20), (848, 36), (872, 7), (888, 11),
        (904, 6), (924, 26), (62, 34), (26, 22), (154, 54), (362, 58), (512, 62), (702, 56),
        (812, 54), (918, 48), (44, 60), (262, 64), (470, 68), (642, 64),
        (84, 66), (188, 67), (326, 65), (422, 66), (568, 66), (748, 67), (866, 66),
    ]
    for idx, (lx, dy) in enumerate(leaf_clusters):
        lcol = "#D45834" if idx % 3 == 0 else ("#F0B64A" if idx % 3 == 1 else "#C87236")
        w = 4.6 if idx % 4 == 0 else 3.4
        c.poly("ground_surface", [(lx - w, gy + dy), (lx, gy + dy - 1.8), (lx + w, gy + dy + 0.4), (lx + 0.5, gy + dy + 1.8)], lcol, a=0.86)
    # Soft dappled shadow beneath each autumn tree + broken wet-bluestone reflections!
    for tx in (172, 350, 524, 660, 886):
        c.ellipse("ground_surface", tx + 18, gy + 20, 38, 7.5, "#241926", a=0.14)
    for rx, rw, col in [
        (46, 22, "#FFE09A"), (134, 24, "#FFD88E"), (310, 26, "#FFE2A2"), (398, 22, "#FFD892"),
        (486, 24, "#FFE09A"), (692, 16, "#FFE29E"), (752, 44, "#FFE4A6"), (812, 16, "#FFE29E"),
    ]:
        for ri in range(4):
            c.wave_glint("lit_night", rx + (ri % 2) * 5 - 2, gy + 24 + ri * 14, rw + ri * 8, 1.8, col, 0.24 - ri * 0.04)


def build_park_slope() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/nyc/brooklyn/park_slope",
        name="Park Slope",
        subtitle="Brooklyn Brownstones · Grand Army Plaza Arch, Prospect Park & Autumn Canopy",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_atmosphere(c)
    _draw_far_park_ridge(c)
    _draw_park_pond_glimpse(c)
    _draw_grand_army_plaza_arch(c)
    _draw_brownstone_row(c)
    _draw_park_and_sidewalk(c)
    return c.to_scene_dict()
