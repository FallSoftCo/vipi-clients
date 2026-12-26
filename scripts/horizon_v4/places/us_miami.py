"""#039 Miami, Florida, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Biscayne Bay Downtown Miami museum-plate craft:
  - Electric subtropical flamingo-coral-turquoise-lavender sunset over Biscayne
    Bay w/ low sun orb, diagonal atmospheric shafts, cumulus banks & crescent moon
  - Unmistakable Downtown Miami & Brickell skyline reflected in Biscayne Bay:
    - Miami Tower (triple-tiered setback crown lit in signature cyan/pink neon!)
    - One Thousand Museum (sculptural white curved exoskeleton over glass!)
    - Southeast Financial Center slanted stepped crown + 16 varied curtain-wall
      high-rises w/ sunlit-left/shaded-right planes, lit windows & red beacons
  - MacArthur Causeway distant low arched bridge, gliding white yacht & sailboat
  - Iconic Mediterranean-Revival Freedom Tower (warm salmon-cream stucco, ornate
    belfry, gilded octagonal cupola lantern & barrel-tile arcade wings)
  - Bayside coral-and-turquoise Ventanita Cuban cafe pavilion w/ scalloped awning,
    warm Edison interior, espresso counter silhouette & cascading bougainvillea
  - Sun-bleached Miami coral-limestone Bayfront seawall w/ nautical cable rail,
    iconic curved white-trunk royal palms, pale herringbone wave promenade pavers,
    turquoise waterfront globe lamps, bench, hibiscus urns & spoked cruiser bike!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_royal_palm(c: PlaceSceneCanvas, bx: float, by: float, tx: float, ty: float, scale: float = 1.0) -> None:
    """Signature Miami royal palm: smooth pale-grey column trunk, emerald crownshaft & arched plumes."""
    mx, my = (bx + tx) * 0.5 + (bx - tx) * 0.14, (by + ty) * 0.5
    steps = 10
    for i in range(steps):
        t0, t1 = i / steps, (i + 1) / steps
        x0 = (1 - t0) ** 2 * bx + 2 * (1 - t0) * t0 * mx + t0**2 * tx
        y0 = (1 - t0) ** 2 * by + 2 * (1 - t0) * t0 * my + t0**2 * ty
        x1 = (1 - t1) ** 2 * bx + 2 * (1 - t1) * t1 * mx + t1**2 * tx
        y1 = (1 - t1) ** 2 * by + 2 * (1 - t1) * t1 * my + t1**2 * ty
        w = (5.4 - 1.8 * t0) * scale
        col = "#D4CFC8" if i % 2 == 0 else "#C4BEB8"
        c.beam("near_street", x0, y0, x1, y1, w, col, a=0.98)
        c.beam("near_street", x0 + w * 0.24, y0, x1 + w * 0.24, y1, w * 0.34, "#8E8A8C", a=0.55)
    # Glossy emerald green crownshaft unique to Florida royal palms
    c.beam("near_street", tx, ty + 14 * scale, tx, ty + 1.5 * scale, 4.4 * scale, "#2F7D56")
    c.beam("near_street", tx + 1.0 * scale, ty + 14 * scale, tx + 1.0 * scale, ty + 1.5 * scale, 1.8 * scale, "#1E583C")
    # Arching feathery royal palm fronds across 3 depth tones
    for ang_deg, length, droop, col in [
        (-168, 34, 16, "#1E5844"), (-146, 38, 12, "#2B7A58"), (-118, 33, 6, "#3C9668"),
        (-86, 26, -2, "#54B278"), (-52, 34, 6, "#3C9668"), (-24, 38, 13, "#2B7A58"),
        (-4, 33, 18, "#1E5844"), (14, 24, 19, "#1A4C3C"),
    ]:
        ang = math.radians(ang_deg)
        ex = tx + math.cos(ang) * length * scale
        ey = ty + math.sin(ang) * length * scale + droop * scale
        cx = tx + math.cos(ang) * length * 0.56 * scale
        cy = ty + math.sin(ang) * length * 0.62 * scale - 4.0 * scale
        c.path("near_street", f"M{_r(tx)},{_r(ty + 1.5 * scale)}Q{_r(cx)},{_r(cy - 3.6 * scale)},{_r(ex)},{_r(ey)}Q{_r(cx)},{_r(cy + 4.8 * scale)},{_r(tx)},{_r(ty + 4.0 * scale)}Z", col, a=0.95)
    c.ellipse("near_street", tx, ty + 3.0 * scale, 4.0 * scale, 3.0 * scale, "#6A4B34", a=0.72)


def _draw_sky_and_bay(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#6C5696", "#FFD8B6", 0.0, 0.86))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 96, grad=lin_grad(0, 62, 0, 158, "#F27FA2", "#FFD2A8", 0.0, 0.36))
    c.ellipse("sky_haze", 142, 146, 92, 92, grad=rad_grad(142, 146, 92, "#FFF6D4", "#FF868A", 0.66, 0.0))
    c.ellipse("sky_haze", 142, 146, 26, 26, "#FFF4CE", a=0.70)
    for sx, sw, tilt, a0 in [(96, 40, -24, 0.14), (144, 68, 22, 0.16), (272, 54, 44, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8D4", a=a0)
    c.cirrus_streak(224, 24, 220, 3.5, "#FFE8E0", 0.34)
    c.cirrus_streak(638, 22, 232, 3.6, "#FCC6DC", 0.30)
    c.cumulus_bank(332, 52, 182, 18, "#7C64A0", "#DF88A6", "#FFE0C0", a=0.38, seed=7)
    c.cumulus_bank(684, 48, 196, 17, "#725A98", "#CE7EA2", "#FCD6BC", a=0.32, seed=13)
    mx, my = 886.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2A8C2", 0.28)
    for bx, by, s in [(216, 46, 0.85), (238, 38, 0.65), (482, 40, 0.78), (506, 48, 0.60)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#44324A", a=0.66)
    for i in range(28):
        sx = 34 + ((i * 223 + (i % 5) * 67 + 19) % 892)
        sy = 8 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 58)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.76 if i % 2 else 0.46)

    # Glassy turquoise Biscayne Bay
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#1D7898", "#3CC2BE"))
    for i in range(12):
        c.wave_glint("mid_water", 142 + ((i * 11) % 17) - 8, wl + 3 + i * 4.4, 86 - i * 4.2, 1.8, "#FFE2B6", 0.56 - i * 0.038)
    for i in range(60):
        c.wave_glint("mid_water", 14 + ((i * 89) % 740), wl + 6 + ((i * 19) % 48), 10 + (i % 4) * 5, 1.1, "#C4F8FA", 0.28 + (i % 3) * 0.08)
    # MacArthur Causeway distant low arched white bridge on left bay edge
    c.rect("mid_water", 0, 162, 174, 3.2, "#EFEAE6", a=0.84)
    for px in range(12, 172, 26):
        c.rect("mid_water", px, 164, 3.2, 7.0, "#C4BEC4", a=0.78)
    # Sleek Miami white motor yacht & catamaran sailboat on bay
    c.poly("mid_water", [(94, 188), (144, 188), (138, 194), (98, 194)], "#FAF8F6")
    c.poly("mid_water", [(106, 188), (114, 181), (134, 181), (138, 188)], "#E4EEF4")
    c.rect("mid_water", 116, 183, 14, 2.4, "#2B465E")
    c.wave_glint("mid_water", 118, 196, 48, 1.8, "#F8FFFF", 0.52)
    c.poly("mid_water", [(62, 178), (78, 178), (76, 181), (64, 181)], "#FFF8F0")
    c.poly("mid_water", [(70, 177.5), (70, 160), (79, 177.5)], "#FFE8D8", a=0.90)


def _draw_miami_skyline(c: PlaceSceneCanvas) -> None:
    wl = 166.0
    # Background pastel-haze towers (Brickell / Edgewater)
    back_towers = [
        (178, 108, 22, "#9A8EB6"), (204, 88, 26, "#8EA6C8"), (234, 114, 20, "#AC92B4"),
        (294, 92, 28, "#88A0C4"), (328, 76, 26, "#A096BE"), (402, 84, 30, "#8EA4C8"),
        (468, 96, 26, "#9C92BC"), (534, 72, 32, "#86A0C6"), (606, 90, 26, "#A292BA"),
        (672, 102, 28, "#889EC2"), (704, 112, 26, "#9A8EB4"),
    ]
    for tx, ty, tw, col in back_towers:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.80)
        c.rect("far_horizon", tx + tw * 0.72, ty, tw * 0.28, wl - ty, "#645C84", a=0.45)
        for wy in range(ty + 6, int(wl) - 6, 8):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx * 7 + wy * 3) % 5:
                    c.rect("lit_night", wx, wy, 3.0, 3.4, "#FFE6A6" if (wx + wy) % 3 else "#9AF4F2", a=0.72)

    # HERO 1: Southeast Financial Center (slanted sawtooth glass crown, x=254..290)
    c.poly("far_horizon", [(254, wl), (254, 76), (290, 56), (290, wl)], grad=lin_grad(254, 56, 290, 166, "#D8EAF4", "#5482A8"))
    c.poly("far_horizon", [(278, wl), (278, 63), (290, 56), (290, wl)], "#3A6084", a=0.68)
    for wy in range(74, int(wl) - 4, 7):
        c.rect("far_horizon", 256, wy, 20, 1.4, "#E8F6FC", a=0.42)
        c.rect("lit_night", 258, wy + 2, 16, 2.2, "#FFE8B0" if wy % 21 else "#94F0F4", a=0.68)

    # HERO 2: Iconic MIAMI TOWER (triple-tiered setback crown w/ signature cyan/pink neon bands!)
    mx, mw = 358.0, 38.0
    c.rect("far_horizon", mx, 96, mw, wl - 96, grad=lin_grad(mx, 96, mx + mw, 96, "#F4F6FA", "#8CA6C4"))
    c.rect("far_horizon", mx + 26, 96, 12, wl - 96, "#5C7498", a=0.58)
    c.rect("far_horizon", mx + 4, 74, mw - 8, 22, grad=lin_grad(mx + 4, 74, mx + mw - 4, 74, "#F8FAFC", "#8EA8C8"))
    c.rect("far_horizon", mx + 10, 56, mw - 20, 18, grad=lin_grad(mx + 10, 56, mx + mw - 10, 56, "#FFFFFF", "#9AB4D4"))
    c.rect("far_horizon", mx + 18, 44, 2.2, 12, "#DCE6F2")
    # Signature Miami Tower neon illuminated tier edges (magenta + turquoise + white!)
    for ty, tw, col in [(95.5, mw, "#4CEEE8"), (73.5, mw - 8, "#FF6EA8"), (55.5, mw - 20, "#FFF6DE")]:
        x0 = mx + (mw - tw) * 0.5
        c.rect("far_horizon", x0, ty, tw, 2.8, col, a=0.90)
        c.rect("lit_night", x0 - 1, ty - 0.8, tw + 2, 4.4, col, a=0.96)
    c.glow_halo(mx + mw * 0.5, 74, 34, "#FF80BA", "#4CEEE8", 0.28)
    c.ellipse("lit_night", mx + 19, 44, 2.0, 2.0, "#FF5266", a=0.95)
    # Matching Miami Tower neon reflection rippling strongly in Biscayne Bay!
    for i, col in enumerate(["#4CEEE8", "#FF6EA8", "#FFF2CE", "#4CEEE8", "#FF6EA8"]):
        c.wave_glint("mid_water", mx + 19 + (i % 2) * 3 - 1.5, wl + 9 + i * 9, 24 - i * 2.5, 2.0, col, 0.34 - i * 0.04)
        c.wave_glint("lit_night", mx + 19 + (i % 2) * 4 - 2, wl + 9 + i * 9, 28 - i * 3, 2.6, col, 0.62 - i * 0.08)

    # HERO 3: ONE THOUSAND MUSEUM (Zaha Hadid curved tapered white exoskeleton, x=494..530)
    ox, ow = 494.0, 36.0
    c.rect("far_horizon", ox, 62, ow, wl - 62, grad=lin_grad(ox, 62, ox + ow, 62, "#3A5A82", "#1A2E4E"))
    c.path("far_horizon", f"M{ox - 1},{wl}Q{ox + 6},114,{ox + 2},{62}L{ox + 7},62Q{ox + 11},114,{ox + 4},{wl}Z", "#F8F4F0")
    c.path("far_horizon", f"M{ox + ow + 1},{wl}Q{ox + ow - 6},114,{ox + ow - 2},{62}L{ox + ow - 7},62Q{ox + ow - 11},114,{ox + ow - 4},{wl}Z", "#E2DCD6")
    # Sinuous arched white diagrid ribs hugging curved exoskeleton
    for ly in (78, 104, 130, 152):
        c.path("far_horizon", f"M{ox + 3},{ly}Q{ox + ow * 0.5},{ly + 14},{ox + ow - 3},{ly}L{ox + ow - 3},{ly + 3.5}Q{ox + ow * 0.5},{ly + 17.5},{ox + 3},{ly + 3.5}Z", "#F6F2EE")
        c.path("far_horizon", f"M{ox + 3},{ly + 12}Q{ox + ow * 0.5},{ly - 2},{ox + ow - 3},{ly + 12}L{ox + ow - 3},{ly + 15}Q{ox + ow * 0.5},{ly + 1},{ox + 3},{ly + 15}Z", "#E6E0DA", a=0.88)
    for wy in range(70, int(wl) - 8, 8):
        c.rect("lit_night", ox + 7, wy, ow - 14, 1.9, "#9CF0F6", a=0.58)
    c.rect("lit_night", ox + 6, wl - 10, ow - 12, 8, "#FFE6A6", a=0.72)

    # Additional foreground sunlit Miami residential condo towers (brickell pastel-glass vibe)
    front_towers = [
        (434, 88, 30, "#F6E2DC", "#6C8EA8"),
        (572, 82, 30, "#E4F0F6", "#587E9E"),
        (636, 76, 32, "#F8ECE2", "#6A86A4"),
    ]
    for tx, ty, tw, hi, gl in front_towers:
        c.rect("far_horizon", tx, ty, tw, wl - ty, grad=lin_grad(tx, ty, tx + tw, ty, hi, gl))
        for fy in range(ty + 6, int(wl) - 4, 8):
            c.rect("far_horizon", tx - 1, fy, tw + 2, 1.6, "#FFF8F2", a=0.72)  # crisp balcony slabs
            if (tx + fy) % 16 == 0:
                c.rect("lit_night", tx + 4, fy + 2, tw - 10, 3.0, "#FFE4A2", a=0.78)
        c.ellipse("lit_night", tx + tw * 0.5, ty - 2, 1.5, 1.5, "#FF5866", a=0.88)
        # Soft reflection shimmer on Biscayne Bay at night
        c.wave_glint("lit_night", tx + tw * 0.5, wl + 18, tw * 0.85, 2.0, "#FFE0B2", 0.30)
        c.wave_glint("lit_night", tx + tw * 0.5, wl + 36, tw * 0.65, 1.6, "#78EAE8", 0.24)


def _draw_freedom_tower_and_cafe(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic Mediterranean-Revival FREEDOM TOWER (x=768..856, cupola rising to y=42!)
    fx, fw = 772.0, 80.0
    # Low barrel-tile colonnade wings flanking tower shaft (scalloped terracotta tiles!)
    c.rect("mid_landmark", fx - 4, 152, fw + 8, gy - 152, grad=lin_grad(fx, 152, fx + fw, 152, "#F8DCD0", "#D69E92"))
    c.rect("mid_landmark", fx - 6, 146, fw + 12, 7, "#C85A4A")
    for tx in range(int(fx) - 5, int(fx + fw) + 6, 5):
        c.ellipse("mid_landmark", tx + 2.5, 153, 2.8, 2.0, "#A84438")
    for ax in (fx + 4, fx + 24, fx + 54):
        c.arch_win("mid_landmark", ax - 1.5, 172, 21, 58, "#C8786A", a=0.68)
        c.arch_win("mid_landmark", ax, 174, 18, 56, "#4A3242")
        c.arch_win("lit_night", ax + 2, 176, 14, 52, "#FFC270", a=0.72)
    # Central soaring Freedom Tower belfry shaft w/ molded belt courses & pilasters
    sx, sw = fx + 18, 44.0
    c.rect("mid_landmark", sx, 84, sw, gy - 84, grad=lin_grad(sx, 84, sx + sw, 84, "#FBE6DA", "#DCABA0"))
    c.rect("mid_landmark", sx + sw - 10, 84, 10, gy - 84, "#B87E78", a=0.58)
    for px in (sx + 2, sx + 19, sx + 38):
        c.rect("mid_landmark", px, 88, 3.2, gy - 90, "#FFF0E6", a=0.48)
    for by in (116, 142, 168):
        c.rect("mid_landmark", sx - 2, by, sw + 4, 3.2, "#E8BEB0")
        c.rect("mid_landmark", sx - 2, by + 3.2, sw + 4, 1.5, "#A67670", a=0.45)
    # Golden crest medallion above main tower portal
    c.ellipse("mid_landmark", sx + 22, 176, 4.6, 5.2, "#E8BA64")
    c.ellipse("mid_landmark", sx + 22, 176, 2.6, 3.2, "#FBE6DA")
    for si in range(56):
        c.rect("mid_landmark", sx + 4 + ((si * 17) % 34), 90 + ((si * 13) % 128), 2.2, 1.0, "#B8847A" if si % 2 else "#FFF2EA", a=0.32)
    # Ornate arched Renaissance windows w/ fine cream mullions ascending shaft
    for wy in (147, 121, 96):
        for wx in (sx + 6.5, sx + 25.5):
            c.arch_win("mid_landmark", wx - 1.2, wy - 1.2, 14.4, 20.4, "#C87A6C", a=0.72)
            c.arch_win("mid_landmark", wx, wy, 12, 18, "#4A3648")
            c.arch_win("lit_night", wx + 1.5, wy + 2, 9, 14, "#FFD284", a=0.78)
            c.rect("mid_landmark", wx + 5.4, wy + 2, 1.2, 15, "#F6E4D8", a=0.70)
            c.rect("mid_landmark", wx + 1.5, wy + 9, 9, 1.2, "#F6E4D8", a=0.70)
    c.rect("mid_landmark", sx - 4, 82, sw + 8, 6, "#C85A4A")
    c.rect("mid_landmark", sx - 2, 88, sw + 4, 2.6, "#8E5E5C", a=0.45)
    # Corner Spanish-Baroque finials framing belfry gallery
    for fx0 in (sx - 2, sx + sw - 2):
        c.rect("mid_landmark", fx0, 74, 4, 8, "#F8E0D4")
        c.ellipse("mid_landmark", fx0 + 2, 73, 2.4, 2.8, "#E8BA64")
    # Belfry gallery w/ warm glowing triple arches & gilded octagonal cupola lantern!
    c.rect("mid_landmark", sx + 4, 62, sw - 8, 20, "#F8E0D4")
    for wx in (sx + 8, sx + 18, sx + 28):
        c.arch_win("mid_landmark", wx, 66, 7.5, 13, "#4A3648")
        c.arch_win("lit_night", wx + 1, 67, 5.5, 11, "#FFE498", a=0.92)
    c.path("mid_landmark", f"M{sx + 4},62L{sx + 22},46L{sx + 40},62Z", grad=lin_grad(sx + 4, 46, sx + 40, 62, "#F6CA6A", "#BE8442"))
    c.rect("mid_landmark", sx + 18, 42, 8, 7, "#FBE4C8")
    c.ellipse("lit_night", sx + 22, 46, 3.2, 3.2, "#FFF2B2", a=0.96)
    c.glow_halo(sx + 22, 54, 30, "#FFE496", "#F29C58", 0.30)
    c.rect("mid_landmark", sx + 21.2, 34, 1.6, 9, "#F6CA6A")

    # Bayside pastel turquoise & coral Ventanita Cuban Cafe (x=856..960)
    cx, cy, cw = 856.0, 146.0, 104.0
    c.rect("mid_architecture", cx, cy, cw, gy - cy, grad=lin_grad(cx, cy, cx + cw, cy, "#9AE0DC", "#5AB2B4"))
    c.cornice_dentils("mid_architecture", cx - 2, cy - 6, cw + 4, 8, "#FFF2DE", "#FFFFFF", "#3E848A")
    for gi in range(44):
        c.rect("mid_architecture", cx + 6 + ((gi * 29) % 90), cy + 12 + ((gi * 17) % 44), 2.2, 1.0, "#3E8E92" if gi % 2 else "#D8F6F4", a=0.34)
    # Recessed Ventanita shuttered espresso counter window, wooden shutters, cups & menu!
    for shx in (cx + 3, cx + 54):
        c.rect("mid_architecture", shx, 181, 6.2, 30, "#2E7E7E", rx=0.8)
        for sy in range(184, 209, 4):
            c.rect("mid_architecture", shx + 1, sy, 4.2, 1.2, "#1F585A", a=0.72)
    c.rect("mid_architecture", cx + 10, 180, 44, 32, "#FFF0D6", rx=1.5)
    c.rect("mid_architecture", cx + 13, 183, 38, 26, "#362C42")
    c.rect("lit_night", cx + 13, 183, 38, 26, "#FFBC68", a=0.84)
    c.rect("mid_architecture", cx + 8, 210, 48, 4.2, "#D8825E")  # wooden coffee ledge
    c.rect("lit_night", cx + 13, 202, 38, 7, "#3E2E36", a=0.56)  # espresso machine bar silhouette
    for cup_x in (cx + 18, cx + 26, cx + 38):
        c.rect("mid_architecture", cup_x, 206.5, 3.2, 3.5, "#FFF8EE")
        c.rect("lit_night", cup_x, 206.5, 3.2, 3.5, "#FFF6DE", a=0.90)
    for px in (cx + 22, cx + 42):
        c.rect("mid_architecture", px - 0.5, 183, 1.0, 6, "#2E2432")
        c.ellipse("lit_night", px, 189.5, 2.1, 2.1, "#FFF4C4", a=0.95)
    c.rect("mid_architecture", cx + 64, 178, 28, gy - 178, "#4E3430")
    c.rect("mid_architecture", cx + 68, 184, 20, 26, "#3A2C42")
    c.rect("lit_night", cx + 68, 184, 20, 26, "#FFC270", a=0.80)
    c.rect("mid_architecture", cx + 77.2, 184, 1.6, 26, "#4E3430")
    c.rect("mid_architecture", cx + 68, 196, 20, 1.5, "#4E3430")
    c.scalloped_awning("mid_architecture", cx + 6, 168, 92, 12, 10, "#F07882", "#FFF4DC", "#3A7C82")
    # Tiny chalkboard menu easel on Ventanita side
    c.poly("near_street", [(cx + 46, gy), (cx + 50, gy - 18), (cx + 56, gy - 18), (cx + 60, gy)], "#5E3E2E")
    c.poly("near_street", [(cx + 48, gy - 3), (cx + 51, gy - 15.5), (cx + 55, gy - 15.5), (cx + 58, gy - 3)], "#283238")
    c.rect("near_street", cx + 51, gy - 12, 4, 1.0, "#FFE4A6", a=0.82)
    c.rect("near_street", cx + 50.5, gy - 8.5, 5, 1.0, "#F6C8B0", a=0.72)
    # Organic bougainvillea vine accent on cafe upper right corner
    c.cable_quad("mid_architecture", cx + 82, cy + 4, cx + 98, cy + 32, cx + 90, cy + 60, 1.5, "#2C6248", steps=8)
    for bi in range(22):
        ang = bi * 2.39996
        bx = cx + 88 + math.cos(ang) * ((bi % 6) * 2.4)
        by = cy + 10 + bi * 2.2
        c.ellipse("mid_architecture", bx, by, 2.6 + (bi % 2), 2.1, "#326E50" if bi % 4 == 0 else "#E24482" if bi % 2 else "#F686AC", a=0.92)


def _draw_seawall_promenade_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sun-bleached Miami coral-limestone seawall parapet & nautical cable rail (x=0..768)
    c.rect("near_street", 0, gy - 12, 768, 12, grad=lin_grad(0, gy - 12, 0, gy, "#FAF2EA", "#CFC4BC"))
    c.rect("near_street", 0, gy - 14, 768, 3.0, "#FFFFFF")
    for rx in range(28, 764, 52):
        c.rect("near_street", rx - 2.0, gy - 32, 4.0, 20, "#D6D8DC")
        c.rect("near_street", rx + 0.4, gy - 32, 1.6, 20, "#8E949E")
    for ry in (gy - 29, gy - 23, gy - 18):
        c.rect("near_street", 0, ry, 768, 1.0, "#E4E8EE", a=0.80)

    # Pale coral-cream Bayfront wave promenade deck (y=232..320, ground_surface)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#EFE4D6", "#C8B8AC"))
    # Subtle signature Bayfront Park wave ribbon inlays across promenade
    for wy, col, al in [(254, "#94C8C6", 0.34), (276, "#F0B6B4", 0.28), (298, "#8AC2C8", 0.34)]:
        d = f"M0,{wy}"
        for wx in range(0, int(PLACE_VB_W), 120):
            d += f"Q{wx + 30},{wy - 6},{wx + 60},{wy}Q{wx + 90},{wy + 6},{wx + 120},{wy}"
        d += f"L{PLACE_VB_W},{wy + 6}"
        for wx in range(int(PLACE_VB_W), 0, -120):
            d += f"Q{wx - 30},{wy + 12},{wx - 60},{wy + 6}Q{wx - 90},{wy},{wx - 120},{wy + 6}"
        c.path("ground_surface", d + "Z", col, a=al)
    # 580 fine coral-shell & limestone terrazzo flecks + diagonal palm-frond cast shadows
    for i in range(580):
        fx = 4 + ((i * 59 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 19) * 11) % 82)
        col = "#FFFFFF" if i % 4 == 0 else "#B89E92" if i % 3 == 0 else "#E2C0B8"
        c.rect("ground_surface", fx, fy, 1.8 if i % 5 else 2.9, 1.1, col, a=0.38 if i % 2 else 0.26)
    for sx in (58, 304, 526, 742):
        for fi in range(4):
            ang = -0.35 + fi * 0.28
            c.path("ground_surface", f"M{sx},{gy + 6}Q{sx + 28 + fi * 10},{gy + 20 + math.sin(ang) * 16},{sx + 58 + fi * 14},{gy + 34 + math.sin(ang) * 24}Q{sx + 30 + fi * 8},{gy + 28 + math.sin(ang) * 14},{sx},{gy + 12}Z", "#8C7882", a=0.11)
    # Coin-operated bayfront vista binoculars overlooking Biscayne Bay
    bx0 = 336.0
    c.rect("ground_surface", bx0 - 2.2, gy - 28, 4.4, 34, "#4C5866")
    c.rect("ground_surface", bx0 - 5.5, gy + 2, 11, 5.0, "#38424E")
    c.rect("ground_surface", bx0 - 7.5, gy - 31, 15, 5.2, "#388A90", rx=2.0)
    c.ellipse("ground_surface", bx0 - 8.2, gy - 28.4, 2.2, 2.6, "#1E2A36")

    # Terracotta hibiscus urns framing Freedom Tower & Ventanita Cafe (clear of archway!)
    for px in (758, 854, 948):
        c.poly("ground_surface", [(px - 9, gy - 12), (px + 9, gy - 12), (px + 6.5, gy + 5), (px - 6.5, gy + 5)], "#C86A54")
        c.rect("ground_surface", px - 10, gy - 14, 20, 3.0, "#DE826A")
        for bi in range(9):
            ang = -1.2 + bi * 0.30
            c.ellipse("ground_surface", px + math.sin(ang) * 10, gy - 18 - math.cos(ang) * 5, 4.4, 3.2, "#2F7854")
        for hx, hy in [(px - 5, gy - 20), (px + 5, gy - 19), (px, gy - 24)]:
            c.ellipse("ground_surface", hx, hy, 2.8, 2.6, "#F0567E")
            c.ellipse("ground_surface", hx, hy, 0.9, 0.9, "#FFE486")

    # Crisp white coastal boardwalk benches overlooking Biscayne Bay
    for bx in (218.0, 560.0):
        by = gy + 12
        c.ellipse("ground_surface", bx + 26, by + 6, 28, 3.2, "#8C7C78", a=0.28)
        c.rect("ground_surface", bx, by - 14, 52, 3.2, "#FAF4EE")
        c.rect("ground_surface", bx, by - 9, 52, 3.2, "#EAE0D8")
        c.rect("ground_surface", bx - 1, by - 3, 54, 3.4, "#DED4CC")
        for lx in (bx + 5, bx + 45):
            c.rect("ground_surface", lx, by - 15, 2.8, 21, "#2E7880")

    # Spoked coral beach cruiser parked near Cuban Ventanita Cafe
    cx, cy = 918.0, gy + 10
    for wx in (cx - 14, cx + 14):
        c.ellipse("ground_surface", wx, cy, 9.2, 9.2, "#2A3038")
        c.ellipse("ground_surface", wx, cy, 7.6, 7.6, "#EFE4D6")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.4, cy + math.sin(ang) * 7.4, 0.7, "#8A8C96", a=0.72)
        c.ellipse("ground_surface", wx, cy, 1.8, 1.8, "#565A66")
    c.beam("ground_surface", cx - 14, cy, cx - 2, cy - 10, 1.9, "#F06E78")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 11, cy - 12, 1.9, "#F06E78")
    c.beam("ground_surface", cx - 14, cy, cx + 1, cy - 1, 1.8, "#F06E78")
    c.beam("ground_surface", cx + 14, cy, cx + 10, cy - 18, 1.9, "#F06E78")
    c.beam("ground_surface", cx + 10, cy - 18, cx + 5, cy - 20, 1.7, "#6E4C36")
    c.ellipse("ground_surface", cx - 3, cy - 12, 4.4, 1.8, "#7E4E34")
    c.rect("ground_surface", cx + 12, cy - 18, 8, 6.5, "#D6A868", rx=1.2)

    # Signature turquoise double-globe waterfront lamps + warm conical pavement glow
    for lx in (152, 412, 682):
        c.rect("near_street", lx - 2.2, 166, 4.4, gy - 164, "#2A7E84")
        c.rect("near_street", lx - 5.0, gy - 6, 10.0, 8, "#205E64")
        c.beam("near_street", lx - 10, 168, lx + 10, 168, 2.2, "#2A7E84")
        for gx in (lx - 10, lx + 10):
            c.ellipse("near_street", gx, 163, 4.2, 4.6, "#FFF4CE")
            c.ellipse("lit_night", gx, 163, 4.8, 5.2, "#FFEAA8", a=0.95)
            c.glow_halo(gx, 163, 20, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 12, 168), (lx + 12, 168), (lx + 42, gy + 28), (lx - 42, gy + 28)], "#FFD888", a=0.14)

    # 5 curving white-trunk Florida royal palms framing Biscayne Bay & Freedom Tower
    for bx, tx, ty, sc in [
        (52, 34, 88, 0.96),
        (298, 282, 76, 1.02),
        (522, 540, 82, 0.94),
        (736, 720, 68, 1.06),
        (942, 932, 78, 0.90),
    ]:
        _draw_royal_palm(c, bx, gy + 2, tx, ty, scale=sc)


def build_miami() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/miami",
        "Miami",
        "Biscayne Bay · Miami Tower · Freedom Tower · Royal Palms",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_bay(c)
    _draw_miami_skyline(c)
    _draw_freedom_tower_and_cafe(c)
    _draw_seawall_promenade_and_props(c)
    return c.to_scene_dict()
