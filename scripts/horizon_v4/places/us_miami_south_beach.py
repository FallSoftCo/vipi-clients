"""#040 South Beach, Miami Beach, Florida, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Ocean Drive Art Deco Historic District craft:
  - Pastel sherbet sunrise/twilight sky (buttercream, peach, cotton-candy rose &
    lavender) w/ cumulus banks, well-dispersed Blue Hour stars & crescent moon
  - Shimmering turquoise Atlantic Ocean peeking left w/ curling surf whitecaps
  - Iconic candy-striped South Beach Art Deco Lifeguard Stand (slanted coral-
    turquoise cabin, propped storm shutter, ladder, rescue buoy & teal flag)
  - 3 iconic Ocean Drive Streamline Moderne Art Deco Hotels (stepped ziggurat
    fin spires, cantilevered window "eyebrows", corner portholes, racing speed
    lines, glowing mint/pink/gold neon trim re-stamped at Blue Hour!):
      1. Coral-blush & seafoam Beacon/Colony-style hotel w/ vertical fin spire
      2. Butter-yellow & aqua Carlyle-style hotel w/ twin eyebrows & portholes
      3. Cotton-candy pink & white hotel w/ fluted glass doorway & marquee
  - Powder-white sand drift w/ sea oats, striped beach umbrellas, pastel pink
    vintage convertible coupe w/ whitewalls, Ocean Drive terrazzo sidewalk w/
    Art Deco diamond border inlays, outdoor bistro umbrellas, coconut palms,
    mint globe lamps, bird-of-paradise urns & spoked seafoam cruiser bike!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_coconut_palm(c: PlaceSceneCanvas, bx: float, by: float, tx: float, ty: float, scale: float = 1.0) -> None:
    """Graceful leaning South Beach coconut palm w/ warm ringed trunk & golden coconuts."""
    mx, my = (bx + tx) * 0.5 + (bx - tx) * 0.24, (by + ty) * 0.5
    steps = 10
    for i in range(steps):
        t0, t1 = i / steps, (i + 1) / steps
        x0 = (1 - t0) ** 2 * bx + 2 * (1 - t0) * t0 * mx + t0**2 * tx
        y0 = (1 - t0) ** 2 * by + 2 * (1 - t0) * t0 * my + t0**2 * ty
        x1 = (1 - t1) ** 2 * bx + 2 * (1 - t1) * t1 * mx + t1**2 * tx
        y1 = (1 - t1) ** 2 * by + 2 * (1 - t1) * t1 * my + t1**2 * ty
        w = (4.6 - 1.6 * t0) * scale
        c.beam("near_street", x0, y0, x1, y1, w, "#C8B29A" if i % 2 else "#B49C84")
        c.beam("near_street", x0 + w * 0.25, y0, x1 + w * 0.25, y1, w * 0.34, "#7C6858", a=0.52)
    for ang_deg, length, droop, col in [
        (-168, 30, 15, "#246652"), (-140, 34, 10, "#34886A"), (-106, 28, 4, "#4BA87A"),
        (-74, 29, 3, "#5CBC86"), (-40, 35, 11, "#34886A"), (-10, 31, 17, "#246652"),
        (14, 22, 18, "#1C5244"),
    ]:
        ang = math.radians(ang_deg)
        ex = tx + math.cos(ang) * length * scale
        ey = ty + math.sin(ang) * length * scale + droop * scale
        cx = tx + math.cos(ang) * length * 0.56 * scale
        cy = ty + math.sin(ang) * length * 0.60 * scale - 4.0 * scale
        c.path("near_street", f"M{_r(tx)},{_r(ty)}Q{_r(cx)},{_r(cy - 3.6 * scale)},{_r(ex)},{_r(ey)}Q{_r(cx)},{_r(cy + 4.4 * scale)},{_r(tx)},{_r(ty + 2.8 * scale)}Z", col, a=0.95)
    for ox, oy in [(-2.4, 3.0), (2.2, 2.8), (0.0, 4.4)]:
        c.ellipse("near_street", tx + ox * scale, ty + oy * scale, 1.9 * scale, 2.1 * scale, "#966A3E")


def _draw_sky_and_atlantic(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#7B6AA6", "#FFE4CC", 0.0, 0.86))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 96, grad=lin_grad(0, 62, 0, 158, "#FCA2B8", "#FFE2BE", 0.0, 0.34))
    c.ellipse("sky_haze", 104, 148, 86, 86, grad=rad_grad(104, 148, 86, "#FFF8DE", "#FF98A8", 0.64, 0.0))
    for sx, sw, tilt, a0 in [(54, 38, -22, 0.14), (104, 62, 18, 0.16), (220, 48, 42, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 30, 0), (sx - sw * 0.5 + tilt, 0)], "#FFEAE0", a=a0)
    c.cirrus_streak(188, 26, 200, 3.4, "#FFEAE4", 0.34)
    c.cirrus_streak(648, 20, 224, 3.6, "#FAD0E2", 0.30)
    c.cumulus_bank(262, 54, 168, 17, "#907CAC", "#ECA0B8", "#FFE8CC", a=0.40, seed=5)
    c.cumulus_bank(742, 46, 188, 17, "#8672A6", "#DF96B4", "#FFE0C6", a=0.34, seed=12)
    mx, my = 886.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2A8C2", 0.28)
    for bx, by, s in [(184, 48, 0.85), (206, 40, 0.65), (412, 42, 0.72), (594, 36, 0.80)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#4A364C", a=0.66)
    for i in range(26):
        sx = 38 + ((i * 223 + (i % 5) * 67 + 19) % 888)
        sy = 8 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 58)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.76 if i % 2 else 0.46)

    # Distant white ocean cruiser & sailboat silhouette on far Atlantic horizon
    c.poly("far_horizon", [(16, wl), (64, wl), (62, wl + 2.8), (18, wl + 2.8)], "#FAF4EE", a=0.76)
    c.rect("far_horizon", 22, wl - 5.5, 36, 5.5, "#FFF9F4", a=0.76)
    c.rect("far_horizon", 30, wl - 9.0, 20, 3.6, "#FFE8E0", a=0.72)
    for px in range(25, 55, 5):
        c.ellipse("lit_night", px, wl - 3.2, 0.9, 0.9, "#FFE4A2", a=0.80)
    c.poly("far_horizon", [(212, wl), (226, wl), (224, wl + 2.4), (214, wl + 2.4)], "#FAF4EE", a=0.82)
    c.poly("far_horizon", [(219, wl - 0.3), (219, wl - 12), (227, wl - 0.3)], "#FFEFE2", a=0.82)

    # Shimmering Atlantic turquoise surf peeking left (x=0..290)
    c.rect("mid_water", 0, wl, 300, gy - wl, grad=lin_grad(0, wl, 0, gy, "#1D90A8", "#5ADAD2"))
    for i in range(11):
        c.wave_glint("mid_water", 104 + ((i * 9) % 15) - 7, wl + 4 + i * 4.6, 78 - i * 4.2, 1.8, "#FFE6C4", 0.56 - i * 0.04)
    for i in range(36):
        c.wave_glint("mid_water", 8 + ((i * 71) % 256), wl + 6 + ((i * 19) % 48), 9 + (i % 4) * 5, 1.1, "#D8FCFC", 0.30 + (i % 3) * 0.08)
    for sy, sx1, al in [(182, 260, 0.52), (196, 282, 0.64), (210, 268, 0.58)]:
        c.path("mid_water", f"M0,{sy}Q{sx1 * 0.5},{sy - 4.2},{sx1},{sy + 2.0}Q{sx1 * 0.5},{sy + 2.8},0,{sy + 2.2}Z", "#F6FFFF", a=al)


def _draw_art_deco_hotel_1(c: PlaceSceneCanvas, gy: float) -> None:
    """Hotel 1 (x=276..484): Coral-Blush & Seafoam Beacon/Colony-style Streamline Moderne."""
    hx, hy, hw = 276.0, 102.0, 208.0
    c.rect("mid_architecture", hx, hy, hw, gy - hy, grad=lin_grad(hx, hy, hx + hw, hy, "#FFEBE2", "#F4C2BE"))
    c.rect("mid_architecture", hx + hw - 14, hy, 14, gy - hy, "#CE9A9A", a=0.48)
    # Central stepped Art Deco ziggurat fin spire + starburst crest + glowing mint/pink neon!
    cx = hx + hw * 0.5
    for w, h, y, col in [(62, 16, hy - 14, "#FCE4DC"), (44, 14, hy - 28, "#FFF2EC"), (24, 14, hy - 42, "#46CCC0"), (8, 22, hy - 62, "#F686AC")]:
        c.rect("mid_architecture", cx - w * 0.5, y, w, h, col)
    # Iconic sunburst chevron crest framing pylon base
    for ang_deg in (-55, -28, 0, 28, 55):
        ang = math.radians(ang_deg - 90)
        c.beam("mid_architecture", cx, hy - 1, cx + math.cos(ang) * 20, hy - 1 + math.sin(ang) * 14, 1.8, "#F2BA54", a=0.86)
    c.rect("mid_architecture", cx - 1.5, hy - 62, 3.0, 74, "#44D8CE")
    c.rect("lit_night", cx - 2.0, hy - 64, 4.0, 78, "#5CF4EA", a=0.95)
    c.glow_halo(cx, hy - 34, 30, "#68F6EC", "#FF86B4", 0.30)
    # Horizontal Streamline Moderne speed-lines & stucco grain flecks
    for sy in (hy + 6, hy + 13, hy + 20):
        c.rect("mid_architecture", hx + 12, sy, hw - 24, 2.2, "#42B8B2")
        c.rect("lit_night", hx + 14, sy, hw - 28, 2.0, "#70F2EA", a=0.72)
    for gi in range(60):
        c.rect("mid_architecture", hx + 8 + ((gi * 37) % 188), hy + 26 + ((gi * 19) % 44), 2.2, 1.0, "#D4A09C" if gi % 2 else "#FFFFFF", a=0.34)
    # Cantilevered eyebrow sun-visors over grouped corner casement windows
    for ry in (132, 156):
        c.rect("mid_architecture", hx + 14, ry - 4, 62, 3.4, "#FFFFFF")
        c.rect("mid_architecture", hx + 14, ry - 0.6, 62, 2.0, "#C08E8E", a=0.45)
        c.rect("mid_architecture", hx + 132, ry - 4, 62, 3.4, "#FFFFFF")
        c.rect("mid_architecture", hx + 132, ry - 0.6, 62, 2.0, "#C08E8E", a=0.45)
        for wx in (hx + 18, hx + 46, hx + 136, hx + 164):
            c.rect("mid_architecture", wx, ry, 22, 14, "#344458", rx=1.2)
            c.rect("lit_night", wx + 1, ry + 1, 20, 12, "#FFC878", a=0.74)
            c.rect("mid_architecture", wx + 10.2, ry, 1.6, 14, "#FFFFFF")
            c.rect("mid_architecture", wx, ry + 6.4, 22, 1.2, "#FFFFFF")
    # Twin mint nautical portholes flanking central entrance bay
    for px in (cx - 26, cx + 26):
        c.ellipse("mid_architecture", px, 148, 7.2, 7.2, "#46BEB6")
        c.ellipse("mid_architecture", px, 148, 5.0, 5.0, "#344458")
        c.ellipse("lit_night", px, 148, 4.4, 4.4, "#FFD68A", a=0.80)
    # Curved marquee canopy, scalloped cafe awning & warm backlit Art Deco lobby
    c.rect("mid_architecture", cx - 34, 178, 68, 8, "#46CCC0", rx=3.5)
    c.rect("lit_night", cx - 30, 180, 60, 3.8, "#FFF4CE", a=0.92)
    c.rect("mid_architecture", cx - 22, 186, 44, gy - 186, "#362C42")
    c.rect("lit_night", cx - 19, 188, 38, gy - 190, "#FFB864", a=0.82)
    c.rect("mid_architecture", cx - 1.5, 188, 3.0, gy - 188, "#FFFFFF")
    c.rect("lit_night", cx - 1.5, 188, 3.0, gy - 188, "#3B2F3C", a=0.62)
    c.rect("lit_night", cx - 19, 206, 38, 2.0, "#3B2F3C", a=0.52)
    for px in (cx - 10, cx + 10):
        c.ellipse("lit_night", px, 195, 2.2, 2.2, "#FFF4C2", a=0.95)
    # Soft diagonal palm shadow across sunlit coral stucco
    c.path("mid_architecture", f"M{hx + 18},112Q{hx + 46},134,{hx + 66},162Q{hx + 40},142,{hx + 18},122Z", "#B8848C", a=0.14)
    c.scalloped_awning("mid_architecture", hx + 10, 178, 56, 10, 8, "#F2788A", "#FFF6E8", "#CE9A9A")
    c.scalloped_awning("mid_architecture", hx + 142, 178, 56, 10, 8, "#F2788A", "#FFF6E8", "#CE9A9A")


def _draw_art_deco_hotel_2(c: PlaceSceneCanvas, gy: float) -> None:
    """Hotel 2 (x=484..726): Butter-Yellow & Aqua Carlyle-style Streamline Moderne."""
    hx, hy, hw = 484.0, 86.0, 242.0
    c.rect("mid_architecture", hx, hy, hw, gy - hy, grad=lin_grad(hx, hy, hx + hw, hy, "#FFF0BE", "#EED286"))
    c.rect("mid_architecture", hx + hw - 16, hy, 16, gy - hy, "#C4A85E", a=0.50)
    # Stepped twin vertical aqua racing fin piers + glowing pink-coral neon vertical bars
    for fx in (hx + 84, hx + 146):
        c.rect("mid_architecture", fx, hy - 28, 12, 36, "#46C4BE")
        c.rect("mid_architecture", fx + 2.5, hy - 38, 7, 12, "#F2829A")
        c.rect("lit_night", fx + 4.5, hy - 36, 3.0, 44, "#FF7CB0", a=0.92)
    c.glow_halo(hx + 121, hy - 14, 34, "#FF88BC", "#5AF0E8", 0.28)
    # Horizontal roof parapet cornice + turquoise terrazzo trim bands
    c.rect("mid_architecture", hx - 3, hy - 6, hw + 6, 8, "#3BB6B0")
    c.rect("mid_architecture", hx + 6, hy + 8, hw - 12, 3.0, "#F27A94")
    c.rect("lit_night", hx + 6, hy + 8, hw - 12, 2.2, "#FF88B4", a=0.76)
    for gi in range(72):
        c.rect("mid_architecture", hx + 8 + ((gi * 41) % 222), hy + 16 + ((gi * 17) % 62), 2.4, 1.0, "#C4A85C" if gi % 2 else "#FFF8DE", a=0.34)
    # Signature rounded cantilevered double eyebrow window ribbons
    for ry in (116, 146):
        c.rect("mid_architecture", hx + 14, ry - 4, hw - 28, 3.6, "#FFFFFF", rx=1.8)
        c.rect("mid_architecture", hx + 14, ry - 0.4, hw - 28, 2.2, "#BFA45C", a=0.45)
        for wx in (hx + 22, hx + 58, hx + 102, hx + 150, hx + 188):
            c.rect("mid_architecture", wx, ry, 28, 16, "#2E4054", rx=1.5)
            c.rect("lit_night", wx + 1, ry + 1, 26, 14, "#FFC674", a=0.76)
            c.rect("lit_night", wx + 1, ry + 1, 5.5, 14, "#5A4440", a=0.38)  # subtle curtain drape!
            c.rect("mid_architecture", wx + 13.2, ry, 1.6, 16, "#FFFFFF")
            c.rect("lit_night", wx + 13.2, ry, 1.6, 16, "#3E323A", a=0.52)
    # Arched ground-floor mosaic colonnade w/ radial Art Deco fanlight bars & warm chandeliers!
    c.rect("mid_architecture", hx + 6, 174, hw - 12, 6, "#3BB6B0")
    for ax in (hx + 20, hx + 72, hx + 124, hx + 176):
        c.arch_win("mid_architecture", ax - 2, 182, 42, 50, "#F68298", a=0.76)
        c.arch_win("mid_architecture", ax, 184, 38, 48, "#342B42")
        c.arch_win("lit_night", ax + 2, 186, 34, 44, "#FFB864", a=0.80)
        c.rect("mid_architecture", ax + 18, 186, 2.0, 44, "#FFF4DC", a=0.72)
        c.rect("lit_night", ax + 18, 186, 2.0, 44, "#3A2C38", a=0.58)
        for ang_deg in (-55, -26, 26, 55):
            ang = math.radians(ang_deg - 90)
            c.beam("mid_architecture", ax + 19, 203, ax + 19 + math.cos(ang) * 16, 203 + math.sin(ang) * 16, 1.0, "#FFF4DC", a=0.78)
            c.beam("lit_night", ax + 19, 203, ax + 19 + math.cos(ang) * 16, 203 + math.sin(ang) * 16, 1.0, "#3A2C38", a=0.45)
        c.ellipse("lit_night", ax + 19, 198, 2.6, 2.4, "#FFF6C8", a=0.95)
        c.rect("lit_night", ax + 3, 212, 32, 18, "#3A2B36", a=0.22)


def _draw_art_deco_hotel_3(c: PlaceSceneCanvas, gy: float) -> None:
    """Hotel 3 (x=726..960): Cotton-Candy Pink & White Streamline Moderne Corner Hotel."""
    hx, hy, hw = 726.0, 108.0, 234.0
    c.rect("mid_architecture", hx, hy, hw, gy - hy, grad=lin_grad(hx, hy, hx + hw, hy, "#FBD6E0", "#EA9CB8"))
    # Stepped corner ziggurat tower rising on right corner
    c.rect("mid_architecture", hx + 150, hy - 22, 72, 24, "#FFE4EC")
    c.rect("mid_architecture", hx + 168, hy - 36, 36, 16, "#46C8BE")
    c.rect("lit_night", hx + 172, hy - 33, 28, 3.0, "#FFF4CE", a=0.95)
    c.rect("mid_architecture", hx + 184, hy - 54, 4, 20, "#FFF2C8")
    c.glow_halo(hx + 186, hy - 42, 26, "#FFE8A8", "#5CF2EA", 0.28)
    for sy in (hy + 6, hy + 14):
        c.rect("mid_architecture", hx + 8, sy, hw - 16, 2.4, "#FFFFFF")
        c.rect("mid_architecture", hx + 8, sy + 2.4, hw - 16, 1.8, "#46C8BE")
    # Geometric Art Deco chevron frieze along Hotel 3 upper cornice
    for cx0 in range(int(hx) + 12, int(hx + hw) - 18, 16):
        c.poly("mid_architecture", [(cx0, hy + 24), (cx0 + 7, hy + 19), (cx0 + 14, hy + 24), (cx0 + 7, hy + 22)], "#46C8BE", a=0.68)
    for gi in range(56):
        c.rect("mid_architecture", hx + 8 + ((gi * 31) % 216), hy + 24 + ((gi * 17) % 44), 2.2, 1.0, "#C87E9C" if gi % 2 else "#FFF4F8", a=0.34)
    for wx in (hx + 22, hx + 64, hx + 106, hx + 162, hx + 196):
        c.rect("mid_architecture", wx, 134, 24, 18, "#344458", rx=1.4)
        c.rect("lit_night", wx + 1, 135, 22, 16, "#FFCA7C", a=0.76)
        c.rect("mid_architecture", wx + 11.2, 135, 1.6, 16, "#FFFFFF")
    # Classic Art Deco porthole trio + rounded teal neon marquee & fluted doorway
    for px in (hx + 34, hx + 76, hx + 118):
        c.ellipse("mid_architecture", px, 164, 5.8, 5.8, "#FFFFFF")
        c.ellipse("mid_architecture", px, 164, 3.8, 3.8, "#344458")
        c.ellipse("lit_night", px, 164, 3.4, 3.4, "#FFE096", a=0.84)
    c.rect("mid_architecture", hx + 14, 178, hw - 28, 9, "#46CCC0", rx=4.0)
    c.rect("lit_night", hx + 18, 180.5, hw - 36, 3.6, "#FFF4CE", a=0.92)
    for dx in (hx + 28, hx + 158):
        c.rect("mid_architecture", dx, 187, 46, gy - 187, "#362B42")
        c.rect("lit_night", dx + 3, 189, 40, gy - 191, "#FFBA68", a=0.80)
        for mx in range(int(dx) + 12, int(dx) + 42, 10):
            c.rect("mid_architecture", mx, 189, 1.8, gy - 189, "#FFFFFF")
            c.rect("lit_night", mx, 189, 1.8, gy - 189, "#3A2C38", a=0.58)
        c.ellipse("lit_night", dx + 23, 198, 2.4, 2.4, "#FFF4C4", a=0.95)
    # Patio striped cafe umbrella peeking left of entrance
    c.scalloped_awning("mid_architecture", hx + 86, 187, 56, 10, 8, "#3ABAB4", "#FFF6EC", "#C27E98")


def _draw_lifeguard_sand_and_ocean_drive(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sun-bleached Ocean Drive pastel terrazzo sidewalk (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#F4EBE2", "#D0C2BE"))
    # Geometric Art Deco teal/coral diamond border band running along Ocean Drive promenade
    c.rect("ground_surface", 268, 286, 692, 18, "#E6DAD4")
    c.rect("ground_surface", 268, 286, 692, 1.8, "#46BEB6", a=0.72)
    c.rect("ground_surface", 268, 304, 692, 1.8, "#F27A94", a=0.72)
    for dx in range(282, 956, 30):
        c.poly("ground_surface", [(dx, 295), (dx + 8, 289), (dx + 16, 295), (dx + 8, 301)], "#46BEB6" if (dx // 30) % 2 else "#F27A94", a=0.46)
    # 600 fine coral/quartz terrazzo flecks + diagonal palm-frond cast shadows
    for i in range(600):
        fx = 252 + ((i * 53 + (i // 11) * 19) % 704)
        fy = gy + 3 + ((i * 29 + (i // 17) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.1, "#FFFFFF" if i % 4 == 0 else "#C0ACA8" if i % 3 else "#F0B6C0", a=0.38 if i % 2 else 0.26)
    for sx in (286, 492, 742):
        for fi in range(4):
            ang = -0.35 + fi * 0.26
            c.path("ground_surface", f"M{sx},{gy + 6}Q{sx + 26 + fi * 9},{gy + 18 + math.sin(ang) * 14},{sx + 54 + fi * 12},{gy + 32 + math.sin(ang) * 20}Q{sx + 28 + fi * 7},{gy + 26 + math.sin(ang) * 12},{sx},{gy + 12}Z", "#96808C", a=0.11)

    # Outdoor Ocean Drive wicker cafe bistro tables w/ pastel umbrellas & tabletop candles!
    for tx, col_a in [(594, "#F27A94"), (656, "#46C4BE")]:
        ty = gy + 14
        c.ellipse("ground_surface", tx, ty + 10, 14, 2.8, "#94828A", a=0.28)
        c.rect("ground_surface", tx - 1.2, ty - 2, 2.4, 12, "#443A46")
        c.ellipse("ground_surface", tx, ty - 2, 11.5, 2.8, "#FFF6EC")
        c.rect("ground_surface", tx - 1.0, ty - 24, 2.0, 22, "#C8B098")
        for si in range(5):
            x0 = tx - 17 + si * 6.8
            c.poly("ground_surface", [(tx, ty - 31), (x0, ty - 22), (x0 + 6.8, ty - 22)], col_a if si % 2 == 0 else "#FFF8F0")
        c.ellipse("lit_night", tx, ty - 4.5, 1.4, 1.8, "#FFEAA2", a=0.95)
        c.glow_halo(tx, ty - 5, 10, "#FFE498", "#F2A058", 0.24)

    # Powder-white South Beach sand drifting organically left of Ocean Drive
    c.path("ground_surface", f"M0,{gy}L292,{gy}Q268,258,304,278Q278,298,324,320L0,320Z", grad=lin_grad(0, gy, 0, 320, "#FFF6EA", "#E4D2BA"))
    for i in range(160):
        c.rect("ground_surface", 6 + ((i * 43) % 280), gy + 3 + ((i * 31) % 82), 2.0, 1.0, "#FFFFFF" if i % 2 else "#CDB89C", a=0.40)
    # Subtle tufts of waving sea oats at the dune edge
    for ox in (244, 258, 272):
        for ang in (-0.35, 0.0, 0.35):
            c.beam("ground_surface", ox, gy + 2, ox + math.sin(ang) * 9, gy - 14 + abs(ang) * 4, 1.3, "#6D9C6C")

    # ICONIC South Beach Candy-Striped Art Deco Lifeguard Stand (grounded on white sand!)
    lx, ly = 112.0, gy - 4.0
    c.ellipse("ground_surface", lx, ly + 12, 34, 5.2, "#B8A494", a=0.38)
    for px in (lx - 18, lx + 14):
        c.rect("ground_surface", px, ly - 16, 4.4, 28, "#F2EAE0")
        c.rect("ground_surface", px + 2.6, ly - 16, 1.8, 28, "#B4AAA4")
    c.rect("ground_surface", lx - 24, ly - 16, 48, 5.0, "#FFFFFF")  # deck platform
    c.beam("ground_surface", lx - 22, ly - 16, lx - 22, ly + 8, 2.0, "#F2EAE0")
    for sy in range(int(ly - 12), int(ly + 8), 5):
        c.rect("ground_surface", lx - 22, sy, 6.0, 1.8, "#D4C6BC")
    # Slanted coral/turquoise striped booth cabin + pitched cantilevered roof
    c.poly("ground_surface", [(lx - 18, ly - 16), (lx - 15, ly - 44), (lx + 16, ly - 44), (lx + 18, ly - 16)], "#FFF8F2")
    for si in range(6):
        c.rect("ground_surface", lx - 16 + si * 5.6, ly - 44, 2.8, 28, "#46C4BE" if si % 2 == 0 else "#F27488")
    c.rect("ground_surface", lx - 11, ly - 38, 22, 11, "#2A3A4E")  # shaded lookout window
    c.rect("lit_night", lx - 10, ly - 37, 20, 9, "#FFE096", a=0.58)
    c.poly("ground_surface", [(lx - 26, ly - 42), (lx + 26, ly - 46), (lx + 24, ly - 51), (lx - 24, ly - 47)], "#46C4BE")
    # Rescue buoy + flag pole
    c.rect("ground_surface", lx + 19, ly - 64, 1.6, 20, "#E4D8CC")
    c.poly("ground_surface", [(lx + 20.6, ly - 64), (lx + 32, ly - 60), (lx + 20.6, ly - 56)], "#34B8AE")
    c.rect("ground_surface", lx - 21, ly - 24, 3.6, 10, "#F0584E", rx=1.6)

    # Striped beach towel & shells on powder-white sand
    c.poly("ground_surface", [(148, 276), (188, 273), (196, 288), (154, 291)], "#FFF4E4")
    for bi, col in enumerate(["#46C4BE", "#F2788A", "#F6C858"]):
        c.poly("ground_surface", [(152 + bi * 12, 276 - bi * 0.9), (157 + bi * 12, 275.6 - bi * 0.9), (164 + bi * 12, 290 - bi * 0.9), (159 + bi * 12, 290.4 - bi * 0.9)], col, a=0.84)
    for sx, sy, col in [(74, 296, "#FFE6DC"), (116, 304, "#F8DCE6"), (226, 296, "#FFF2E4")]:
        c.ellipse("ground_surface", sx, sy, 2.8, 2.0, col)

    # Pastel striped beach umbrellas on powder-white sand
    for ux, uy, rad, col_a, col_b in [(42, 260, 20, "#F2788A", "#FFF8F0"), (198, 264, 18, "#46C4BE", "#FFF8F0")]:
        c.ellipse("ground_surface", ux + 5, uy + 22, rad * 0.78, 4.2, "#C4B2A2", a=0.38)
        c.beam("ground_surface", ux, uy + 20, ux - 2, uy - 8, 2.2, "#D6BEA6")
        for si in range(5):
            x0 = ux - 2 - rad + si * (rad * 2.0 / 5.0)
            c.poly("ground_surface", [(ux - 2, uy - 12), (x0, uy - 1), (x0 + rad * 2.0 / 5.0, uy - 1)], col_a if si % 2 == 0 else col_b)

    # Vintage pastel pink 1950s South Beach convertible coupe parked on Ocean Drive curb!
    vx, vy = 376.0, gy + 12
    c.ellipse("ground_surface", vx + 30, vy + 9, 36, 4.2, "#8C7E84", a=0.32)
    c.poly("ground_surface", [(vx, vy + 4), (vx + 4, vy - 7), (vx + 22, vy - 8), (vx + 36, vy - 16), (vx + 44, vy - 15), (vx + 40, vy - 8), (vx + 60, vy - 7), (vx + 64, vy + 4)], "#F68AA8")
    c.rect("ground_surface", vx + 2, vy - 1, 60, 2.2, "#FFFFFF")  # chrome side spear
    c.rect("ground_surface", vx + 30, vy - 14, 12, 5.5, "#C8EEF4", a=0.72)  # windshield
    c.ellipse("ground_surface", vx + 24, vy - 9, 4.0, 2.2, "#4A3238")  # leather headrest
    for wx in (vx + 13, vx + 51):
        c.ellipse("ground_surface", wx, vy + 5, 6.4, 6.4, "#2A2E38")
        c.ellipse("ground_surface", wx, vy + 5, 4.4, 4.4, "#FFFFFF")  # whitewall!
        c.ellipse("ground_surface", wx, vy + 5, 2.2, 2.2, "#D4DCE4")
    c.ellipse("lit_night", vx + 62, vy - 3, 2.6, 2.2, "#FFF4BC", a=0.95)
    c.poly("lit_night", [(vx + 64, vy - 4), (vx + 96, vy - 10), (vx + 96, vy + 8), (vx + 64, vy - 2)], "#FFE89A", a=0.18)

    # Terracotta bird-of-paradise urns & spoked seafoam cruiser bike
    for px in (484, 726, 944):
        c.poly("ground_surface", [(px - 8, gy - 11), (px + 8, gy - 11), (px + 6, gy + 4), (px - 6, gy + 4)], "#D87E74")
        c.rect("ground_surface", px - 9, gy - 13, 18, 2.8, "#F29C92")
        for ang in (-0.65, -0.2, 0.25, 0.65):
            c.path("ground_surface", f"M{px},{gy - 12}Q{px + math.sin(ang) * 14},{gy - 28},{px + math.sin(ang) * 10},{gy - 32}Q{px + math.sin(ang) * 4},{gy - 22},{px},{gy - 12}Z", "#2E7E5C")
        c.ellipse("ground_surface", px + 2, gy - 30, 3.0, 2.0, "#F28A38")
    cx, cy = 892.0, gy + 11
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3038")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#F4EBE2")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.70)
        c.ellipse("ground_surface", wx, cy, 1.8, 1.8, "#565A66")
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#46C4BE")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#46C4BE")
    c.beam("ground_surface", cx - 13, cy, cx + 1, cy - 1, 1.7, "#46C4BE")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 1, cy - 1, 1.7, "#46C4BE")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#46C4BE")
    c.beam("ground_surface", cx + 9, cy - 17, cx + 4, cy - 19, 1.6, "#7A5238")
    c.ellipse("ground_surface", cx - 3, cy - 12, 4.2, 1.8, "#FFFFFF")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#DCAA68", rx=1.2)

    # Vintage mint globe lamps + warm conical evening light pools
    for lx in (238, 560, 774):
        c.rect("near_street", lx - 2.0, 168, 4.0, gy - 166, "#3CA8A2")
        c.ellipse("near_street", lx, 164, 4.8, 5.4, "#FFF6DA")
        c.ellipse("lit_night", lx, 164, 5.4, 6.0, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 164, 22, "#FFE498", "#F2A2A8", 0.30)
        c.poly("lit_night", [(lx - 6, 170), (lx + 6, 170), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFE09E", a=0.14)

    # 5 graceful leaning South Beach coconut palms framing Ocean Drive Art Deco
    for bx, tx, ty, sc in [(206, 184, 64, 1.00), (272, 256, 56, 1.02), (484, 470, 50, 1.06), (724, 738, 62, 0.96), (934, 920, 68, 0.92)]:
        _draw_coconut_palm(c, bx, gy + 2, tx, ty, scale=sc)


def build_south_beach() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/miami/south_beach",
        "South Beach",
        "Ocean Drive · Art Deco Hotels · Lifeguard Stand · Coconut Palms",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_atlantic(c)
    _draw_art_deco_hotel_1(c, c.ground_y)
    _draw_art_deco_hotel_2(c, c.ground_y)
    _draw_art_deco_hotel_3(c, c.ground_y)
    _draw_lifeguard_sand_and_ocean_drive(c)
    return c.to_scene_dict()
