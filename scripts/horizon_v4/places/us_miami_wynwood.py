"""#041 Wynwood, Miami, Florida, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Wynwood Walls Street-Art District craft:
  - Golden-amber-magenta Miami inland twilight sky w/ distant Midtown skyline
    tips peeking above sawtooth industrial warehouse roofs, cumulus & stars
  - 4 iconic Wynwood Walls muraled warehouses spanning the entire street:
      1. Geometric Sunburst & Tropical-Palm mural gallery w/ sawtooth skylight
         roof, roll-up shutter door & glowing downward gooseneck floodlights
      2. Iconic Black-and-Cream Op-Art Wave mural wall (Wynwood signature!) w/
         cyan/coral accent spheres & open-air garage coffee bar glowing inside
      3. Flamingo-and-Teal-Palm Tropical-Pop mural warehouse w/ clerestory
         monitors, muralist ladder & spray-paint crate storytelling props
      4. Coral-Brick Vinyl/Roastery & Brewery warehouse w/ multi-pane steel
         factory windows, glowing sunset-neon sign & cascading bougainvillea
  - Overhead Edison courtyard festoon string lights, concrete painted mural
    crosswalk apron, giant monstera & bird-of-paradise planters, industrial
    picnic bench, vintage gallery easel, spoked mustard fixie bike on hoop
    rack, gooseneck streetlamps & fine aggregate asphalt/concrete grain!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_gooseneck_flood(c: PlaceSceneCanvas, x: float, y: float) -> None:
    c.rect("mid_architecture", x - 1.2, y - 4, 2.4, 8, "#2A2C38")
    c.path("mid_architecture", f"M{x - 6},{y + 4}L{x + 6},{y + 4}L{x + 4},{y - 1}L{x - 4},{y - 1}Z", "#383C4A")
    c.ellipse("lit_night", x, y + 4.5, 4.2, 1.8, "#FFF4CE", a=0.95)
    c.poly("lit_night", [(x - 5, y + 5), (x + 5, y + 5), (x + 30, y + 72), (x - 30, y + 72)], "#FFE4A2", a=0.14)


def _draw_sky_and_midtown_tips(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 130, grad=lin_grad(0, 0, 0, 130, "#5C447A", "#FFBC8E", 0.0, 0.88))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 68, grad=lin_grad(0, 56, 0, 124, "#E6728C", "#FFD09C", 0.0, 0.34))
    c.ellipse("sky_haze", 718, 92, 92, 72, grad=rad_grad(718, 92, 92, "#FFF2C8", "#FF8678", 0.56, 0.0))
    c.cirrus_streak(190, 24, 210, 3.6, "#FFE6D4", 0.34)
    c.cirrus_streak(614, 20, 224, 3.8, "#FCC2D6", 0.30)
    c.cumulus_bank(332, 46, 178, 17, "#765C92", "#D8829E", "#FFE0B8", a=0.38, seed=6)
    c.cumulus_bank(798, 42, 170, 16, "#6C548A", "#CE7A96", "#FCD6B4", a=0.32, seed=15)
    mx, my = 890.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2A8C2", 0.28)
    for i in range(28):
        sx = 30 + ((i * 223 + (i % 5) * 67 + 19) % 900)
        sy = 8 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 52)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.76 if i % 2 else 0.46)

    # Distant Midtown / Brickell high-rise silhouettes + peeking tropical palms behind warehouses
    for tx, ty, tw, col in [(226, 56, 26, "#887BA4"), (258, 44, 30, "#7C729E"), (308, 62, 24, "#9280A8"), (466, 50, 28, "#8278A2"), (500, 64, 24, "#9682A8")]:
        c.rect("far_horizon", tx, ty, tw, 120 - ty, col, a=0.74)
        for wy in range(ty + 6, 108, 8):
            for wx in range(tx + 4, tx + tw - 5, 6):
                if (wx + wy) % 3:
                    c.rect("lit_night", wx, wy, 2.8, 3.0, "#FFE6A6" if (wx * 3 + wy) % 4 else "#8EF2EE", a=0.68)
    for pbx, pty in [(248, 72), (518, 68), (754, 74)]:
        c.beam("far_horizon", pbx, 118, pbx + 4, pty, 3.2, "#46384E", a=0.78)
        for ang_deg in (-160, -125, -88, -50, -15):
            ang = math.radians(ang_deg)
            c.path("far_horizon", f"M{pbx + 4},{pty}Q{pbx + 4 + math.cos(ang) * 18},{pty + math.sin(ang) * 12 - 5},{pbx + 4 + math.cos(ang) * 32},{pty + math.sin(ang) * 14 + 8}Q{pbx + 4 + math.cos(ang) * 16},{pty + math.sin(ang) * 6 + 4},{pbx + 4},{pty + 2}Z", "#26484E", a=0.82)


def _draw_warehouse_1_sunburst(c: PlaceSceneCanvas, gy: float) -> None:
    """Warehouse 1 (x=0..256): Sawtooth-roof gallery w/ bold geometric tropical sunburst mural."""
    x0, w, top = 0.0, 256.0, 108.0
    # Sawtooth industrial skylight roof silhouettes
    for sx in range(0, 250, 64):
        c.poly("mid_architecture", [(sx, top), (sx + 48, top - 22), (sx + 64, top)], "#3B485C")
        c.poly("mid_architecture", [(sx + 48, top - 22), (sx + 56, top - 11), (sx + 64, top)], "#8ED8DE")
        c.poly("lit_night", [(sx + 48, top - 22), (sx + 56, top - 11), (sx + 64, top)], "#FFD88E", a=0.66)
    c.rect("mid_architecture", x0, top, w, gy - top, "#213248")
    # Bold Bauhaus-Tropical Mural spanning full facade
    for ri, (pts, col) in enumerate([
        ([(0, top + 20), (88, top), (138, top), (0, gy - 44)], "#F25C72"),
        ([(36, gy), (120, top), (188, top), (108, gy)], "#28B4AE"),
        ([(144, gy), (204, top), (256, top), (256, gy)], "#F4B844"),
    ]):
        c.poly("mid_architecture", pts, col, a=0.94)
    # Golden half-sun burst w/ ray wedges + proper notched tropical monstera fronds
    c.ellipse("mid_architecture", 122, gy - 48, 38, 38, "#FFE694")
    c.ellipse("mid_architecture", 122, gy - 48, 22, 22, "#F25A78")
    for ang_deg in (-145, -110, -70, -35):
        ang = math.radians(ang_deg)
        c.poly("mid_architecture", [(122, gy - 48), (122 + math.cos(ang - 0.10) * 52, gy - 48 + math.sin(ang - 0.10) * 52), (122 + math.cos(ang + 0.10) * 52, gy - 48 + math.sin(ang + 0.10) * 52)], "#FFF0B0", a=0.30)
    # Sweeping botanical tropical fronds arcing cleanly from lower wall corners (not lollipops!)
    for ox, oy, ang_list, col in [
        (104, gy, [-128, -98, -68, -42], "#1B4466"),
        (246, gy, [-162, -134, -108], "#1E525C"),
    ]:
        for ang_deg in ang_list:
            ang = math.radians(ang_deg)
            tx = ox + math.cos(ang) * 46
            ty = oy + math.sin(ang) * 46
            mx = ox + math.cos(ang - 0.14) * 28
            my = oy + math.sin(ang - 0.14) * 28
            c.path("mid_architecture", f"M{ox},{oy}Q{_r(mx)},{_r(my)},{_r(tx)},{_r(ty)}Q{_r(ox + math.cos(ang + 0.18) * 26)},{_r(oy + math.sin(ang + 0.18) * 26)},{ox},{oy}Z", col, a=0.92)
    for si in range(72):
        c.rect("mid_architecture", 8 + ((si * 37) % 240), top + 6 + ((si * 23) % 110), 2.6, 1.1, "#FFFFFF" if si % 2 else "#1A2636", a=0.16)
    # Corrugated steel roll-up gallery door w/ crisp horizontal slats & gallery placard frame
    dx, dy, dw, dh = 28.0, 176.0, 68.0, gy - 176.0
    c.rect("mid_architecture", dx - 3, dy - 3, dw + 6, dh + 3, "#1A2230")
    c.rect("mid_architecture", dx, dy, dw, dh, "#4C586C")
    for sy in range(int(dy) + 5, int(gy) - 2, 6):
        c.rect("mid_architecture", dx, sy, dw, 1.6, "#2E3848")
    c.rect("mid_architecture", 104, 200, 12, 16, "#FFF6EC", rx=0.8)
    c.rect("mid_architecture", 106, 203, 8, 2.0, "#242834")
    c.rect("mid_architecture", 106, 207, 8, 1.2, "#7C8492")
    c.rect("mid_architecture", 106, 210, 6, 1.2, "#7C8492")
    c.rect("mid_architecture", x0, top, w, 4.0, "#EAE0D6")
    c.rect("mid_architecture", x0, top + 4.0, w, 3.0, "#1E222E", a=0.32)
    for lx in (62, 134, 210):
        _draw_gooseneck_flood(c, lx, top + 10)


def _draw_warehouse_2_opart(c: PlaceSceneCanvas, gy: float) -> None:
    """Warehouse 2 (x=256..508): Signature Black & Cream Op-Art Wave mural + open-air cafe bay!"""
    x0, w, top = 256.0, 252.0, 96.0
    c.rect("mid_architecture", x0, top, w, gy - top, "#FFF6EC")
    c.rect("mid_architecture", x0, top - 6, w, 8, "#2A2432")
    # Dramatic Wynwood Walls optical alternating wave ribbons
    for wi in range(11):
        wy = top + 6 + wi * 12.0
        col = "#241E2E" if wi % 2 == 0 else "#FFF4E8"
        d = f"M{x0},{wy}"
        for sx in range(int(x0), int(x0 + w), 42):
            d += f"Q{sx + 10.5},{wy - 6.5},{sx + 21},{wy}Q{sx + 31.5},{wy + 6.5},{sx + 42},{wy}"
        d += f"L{x0 + w},{wy + 12}"
        for sx in range(int(x0 + w), int(x0), -42):
            d += f"Q{sx - 10.5},{wy + 18.5},{sx - 21},{wy + 12}Q{sx - 31.5},{wy + 5.5},{sx - 42},{wy + 12}"
        c.path("mid_architecture", d + "Z", col)
    # Bold electric cyan & coral spheres w/ cast shadows & concentric pop-art rings
    c.ellipse("mid_architecture", x0 + 66, top + 45, 22, 22, "#241E2E", a=0.28)
    c.ellipse("mid_architecture", x0 + 62, top + 40, 22, 22, "#38D4CE")
    c.ellipse("mid_architecture", x0 + 62, top + 40, 13, 13, "#209CA0", a=0.52)
    c.ellipse("mid_architecture", x0 + 68, top + 34, 7.5, 7.5, "#C8FCFA", a=0.76)
    c.ellipse("mid_architecture", x0 + 190, top + 57, 26, 26, "#241E2E", a=0.28)
    c.ellipse("mid_architecture", x0 + 186, top + 52, 26, 26, "#F45C78")
    c.ellipse("mid_architecture", x0 + 186, top + 52, 16, 16, "#C83C5C", a=0.52)
    c.ellipse("mid_architecture", x0 + 194, top + 44, 8.5, 8.5, "#FFC8D4", a=0.76)
    # Open-air rolled-up coffee bar garage portal w/ espresso machine, cups & stools!
    px, py, pw, ph = x0 + 82, 168.0, 92.0, gy - 168.0
    c.rect("mid_architecture", px - 4, py - 6, pw + 8, ph + 6, "#1E1C28")
    c.rect("mid_architecture", px, py, pw, ph, "#362C3C")
    c.rect("lit_night", px, py, pw, ph, "#FFB660", a=0.84)
    c.rect("mid_architecture", px, py, pw, 14, "#4A5260")
    for sy in (py + 4, py + 9):
        c.rect("mid_architecture", px, sy, pw, 1.5, "#282E3A")
    # Back menu board + espresso machine silhouette + counter + ceramic cups + bar stools
    c.rect("lit_night", px + 18, py + 24, 56, 16, "#362A34", a=0.58)
    c.rect("mid_architecture", px + 8, gy - 22, pw - 16, 22, "#54362C")
    c.rect("lit_night", px + 8, gy - 22, pw - 16, 22, "#3E2620", a=0.78)
    c.rect("mid_architecture", px + 14, gy - 32, 18, 10, "#C4C8D0")
    c.rect("mid_architecture", px + 6, gy - 24, pw - 12, 3.2, "#DCA468")
    for cup_x in (px + 42, px + 52, px + 64):
        c.rect("mid_architecture", cup_x, gy - 28, 3.8, 4.0, "#FFF8EE")
    for stx in (px + 20, px + 46, px + 72):
        c.rect("mid_architecture", stx - 4, gy - 13, 8, 2.2, "#2A242E")
        c.rect("mid_architecture", stx - 0.8, gy - 11, 1.6, 11, "#2A242E")
    for bx in (px + 20, px + 46, px + 72):
        c.rect("mid_architecture", bx - 0.6, py + 14, 1.2, 11, "#2A222E")
        c.poly("mid_architecture", [(bx - 4, py + 26), (bx + 4, py + 26), (bx + 2.5, py + 22), (bx - 2.5, py + 22)], "#2A222E")
        c.ellipse("mid_architecture", bx, py + 27, 2.4, 2.4, "#FFF2BA")
        c.ellipse("lit_night", bx, py + 27, 3.0, 3.0, "#FFF6C8", a=0.96)
    for lx in (x0 + 48, x0 + 206):
        _draw_gooseneck_flood(c, lx, top + 12)


def _draw_warehouse_3_flamingo(c: PlaceSceneCanvas, gy: float) -> None:
    """Warehouse 3 (x=508..748): Tropical-Pop Flamingo & Teal Palm mural + painter ladder!"""
    x0, w, top = 508.0, 240.0, 104.0
    # Twin clerestory roof monitors + warm rooftop HVAC pipe
    for mx in (x0 + 28, x0 + 132):
        c.rect("mid_architecture", mx, top - 16, 72, 16, "#2E4658")
        c.rect("mid_architecture", mx + 6, top - 12, 60, 8, "#8ED6DC")
        c.rect("lit_night", mx + 6, top - 12, 60, 8, "#FFD68A", a=0.68)
    c.rect("mid_architecture", x0, top, w, gy - top, "#F8F0E6")
    # Cinderblock subtle masonry courses & galvanized rooftop vent turbine
    c.rect("mid_architecture", x0 + 98, top - 10, 12, 10, "#8A929E")
    c.ellipse("mid_architecture", x0 + 104, top - 12, 8.5, 4.5, "#B8C0CC")
    for gi in range(110):
        c.rect("mid_architecture", x0 + 6 + ((gi * 37) % 224), top + 8 + ((gi * 19) % 108), 5.0, 1.2, "#D8C8BC" if gi % 2 else "#FFFFFF", a=0.40)
    # Bold Tropical-Pop Flamingo Mural composition w/ subtle drips & lush leaf corners!
    c.rect("mid_architecture", x0 + 14, top + 12, 146, 104, "#248C94")
    c.ellipse("mid_architecture", x0 + 88, top + 56, 42, 42, "#F6A44C")
    c.ellipse("mid_architecture", x0 + 88, top + 56, 28, 28, "#FCE27C")
    for dx, dh in [(58, 12), (72, 8), (108, 14), (122, 9)]:
        c.rect("mid_architecture", x0 + dx, top + 92, 2.2, dh, "#F6A44C", rx=1.0, a=0.68)
    # Stylized pink flamingo silhouette (graceful S-neck, beak & teardrop wing)
    c.ellipse("mid_architecture", x0 + 82, top + 64, 18, 12, "#F45C92")
    c.path("mid_architecture", f"M{x0 + 94},{top + 56}Q{x0 + 108},{top + 36},{x0 + 96},{top + 26}Q{x0 + 84},{top + 22},{x0 + 86},{top + 30}Q{x0 + 96},{top + 32},{x0 + 88},{top + 56}Z", "#F45C92")
    c.poly("mid_architecture", [(x0 + 85, top + 27), (x0 + 75, top + 31), (x0 + 85, top + 33)], "#262030")
    c.beam("mid_architecture", x0 + 80, top + 74, x0 + 78, top + 108, 2.0, "#F45C92")
    c.beam("mid_architecture", x0 + 88, top + 74, x0 + 94, top + 92, 2.0, "#F45C92")
    c.beam("mid_architecture", x0 + 94, top + 92, x0 + 82, top + 98, 2.0, "#F45C92")
    # Stylized teal & emerald tropical palm fronds framing flamingo mural
    for ang_deg in (-145, -110, 28, 65):
        ang = math.radians(ang_deg)
        bx, by = x0 + 30 if ang_deg < 0 else x0 + 144, top + 108
        c.path("mid_architecture", f"M{bx},{by}Q{bx + math.cos(ang) * 24},{by + math.sin(ang) * 24 - 16},{bx + math.cos(ang) * 44},{by + math.sin(ang) * 22}Q{bx + math.cos(ang) * 22},{by + math.sin(ang) * 14},{bx},{by}Z", "#1B585A")
    # Recessed teal corrugated loading-bay door on right half of warehouse
    lx, ly, lw = x0 + 174, 174.0, 56.0
    c.rect("mid_architecture", lx - 2, ly - 2, lw + 4, gy - ly + 2, "#1E4C52")
    c.rect("mid_architecture", lx, ly, lw, gy - ly, "#389FA0")
    for sy in range(int(ly) + 6, int(gy) - 2, 6):
        c.rect("mid_architecture", lx, sy, lw, 1.6, "#247074")
    # Living Wynwood storytelling props: wooden muralist stepladder & spray-can crate!
    c.beam("near_street", x0 + 148, gy, x0 + 158, gy - 42, 2.2, "#B8844E")
    c.beam("near_street", x0 + 168, gy, x0 + 158, gy - 42, 2.2, "#9A6838")
    for ry in (gy - 10, gy - 20, gy - 30):
        c.rect("near_street", x0 + 152, ry, 12, 1.8, "#D4A068")
    c.rect("near_street", x0 + 124, gy - 11, 18, 11, "#7E5238", rx=1.0)
    for ci, col in enumerate(["#F45C92", "#38D4CE", "#F6C848", "#FFFFFF"]):
        c.rect("near_street", x0 + 126 + ci * 3.8, gy - 18, 3.0, 7, col)
    _draw_gooseneck_flood(c, x0 + 88, top + 8)
    _draw_gooseneck_flood(c, x0 + 202, top + 12)


def _draw_warehouse_4_brick(c: PlaceSceneCanvas, gy: float) -> None:
    """Warehouse 4 (x=748..960): Coral-Brick Vinyl/Roastery & Craft Brewery + Neon Sign!"""
    x0, w, top = 748.0, 212.0, 110.0
    c.rect("mid_architecture", x0, top, w, gy - top, grad=lin_grad(x0, top, x0 + w, top, "#C86250", "#9E463C"))
    c.rect("mid_architecture", x0 - 2, top - 6, w + 4, 8, "#383444")
    # Weathered coral brick courses (160 staggered lineless tonal flecks!)
    for bi in range(160):
        bx = x0 + 4 + ((bi * 31 + (bi // 9) * 11) % 200)
        by = top + 8 + ((bi * 17 + (bi // 13) * 5) % 114)
        c.rect("mid_architecture", bx, by, 7.6, 2.8, "#E27E68" if bi % 2 else "#84342C", a=0.40)
    # Rooftop galvanized exhaust pipe + hanging brewery keg blade sign
    c.rect("mid_architecture", x0 + 42, top - 16, 6.0, 14, "#68707E")
    c.rect("mid_architecture", x0 + 39, top - 18, 12, 3.0, "#9EA6B4")
    c.beam("near_street", x0 + 4, 152, x0 - 16, 152, 2.0, "#2A2E3A")
    c.ellipse("near_street", x0 - 11, 162, 6.5, 7.5, "#7E5034")
    c.rect("near_street", x0 - 16, 159, 10, 1.5, "#D6AE68")
    c.rect("near_street", x0 - 16, 164, 10, 1.5, "#D6AE68")
    # Multi-pane black steel industrial factory windows glowing warmly at Blue Hour
    for wx in (x0 + 22, x0 + 96):
        c.rect("mid_architecture", wx, 134, 52, 34, "#262834")
        c.rect("lit_night", wx + 2, 136, 48, 30, "#FFB864", a=0.80)
        for mx in (wx + 18, wx + 34):
            c.rect("mid_architecture", mx, 134, 2.0, 34, "#262834")
            c.rect("lit_night", mx, 134, 2.0, 34, "#262834", a=0.80)
        c.rect("mid_architecture", wx, 150, 52, 2.0, "#262834")
        c.rect("lit_night", wx, 150, 52, 2.0, "#262834", a=0.80)
    # Slate corrugated steel patio awning + glowing neon sunburst gallery sign
    c.scalloped_awning("mid_architecture", x0 + 14, 174, 146, 12, 14, "#2E3444", "#546074", "#7C362E")
    c.rect("mid_architecture", x0 + 28, 186, 54, gy - 186, "#322A38")
    c.rect("lit_night", x0 + 32, 189, 46, gy - 191, "#FFBC6C", a=0.82)
    c.rect("mid_architecture", x0 + 54, 189, 2.0, gy - 189, "#322A38")
    c.rect("mid_architecture", x0 + 98, 186, 48, gy - 186, "#322A38")
    c.rect("lit_night", x0 + 102, 189, 40, gy - 191, "#FFC270", a=0.78)
    # Neon-pink sculptural sun-wave badge on right corner brick wall
    c.ellipse("mid_architecture", x0 + 178, 144, 16, 16, "#262030")
    c.ellipse("lit_night", x0 + 178, 144, 11, 11, "#FF6EA8", a=0.92)
    c.ellipse("lit_night", x0 + 178, 144, 6.2, 6.2, "#FFF2C8", a=0.95)
    c.glow_halo(x0 + 178, 144, 28, "#FF76B2", "#5AF0E8", 0.30)
    # Organic cascading bougainvillea spilling over far right parapet corner
    c.cable_quad("mid_architecture", x0 + 188, top + 2, x0 + 206, top + 40, x0 + 196, top + 82, 1.8, "#2A5E42", steps=10)
    for bi in range(36):
        ang = bi * 2.39996
        bx = x0 + 192 + math.cos(ang) * ((bi % 7) * 2.6)
        by = top + 8 + bi * 2.1
        c.ellipse("mid_architecture", bx, by, 2.8 + (bi % 2), 2.2, "#326C4E" if bi % 4 == 0 else "#DF3E7C" if bi % 2 else "#F682AE", a=0.92)


def _draw_street_courtyard_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sun-warmed Wynwood asphalt & concrete courtyard street (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#5B5866", "#3E3C48"))
    # Sun-bleached concrete sidewalk apron along base of mural walls
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 24, grad=lin_grad(0, gy, 0, gy + 24, "#DDD2C6", "#BFB2A8"))
    c.rect("ground_surface", 0, gy + 24, PLACE_VB_W, 2.6, "#968A84")
    # Iconic Wynwood painted teal/coral/mustard geometric courtyard crosswalk carpet!
    for ci in range(7):
        col = "#38B8B4" if ci % 3 == 0 else "#F26684" if ci % 3 == 1 else "#F4C24E"
        bx0 = 318 + ci * 46
        c.rect("ground_surface", bx0, gy + 36, 34, 42, col, a=0.52, rx=2.0)
        c.poly("ground_surface", [(bx0 + 4, gy + 36), (bx0 + 30, gy + 36), (bx0 + 17, gy + 54)], "#FFF8F0", a=0.28)
        c.poly("ground_surface", [(bx0 + 4, gy + 78), (bx0 + 30, gy + 78), (bx0 + 17, gy + 60)], "#241E2E", a=0.20)
    # 760 fine asphalt/quartz aggregate flecks (ZERO brick grid!)
    for i in range(760):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        if fy < gy + 24:
            col = "#FFFFFF" if i % 3 else "#9A8E88"
        else:
            col = "#8C889A" if i % 4 else "#2E2C36"
        c.rect("ground_surface", fx, fy, 1.8 if i % 5 else 2.8, 1.0, col, a=0.34 if i % 2 else 0.24)

    # Overhead crisscrossed Edison courtyard festoon string lights
    for x0, y0, cx, cy, x1, y1 in [(226, 114, 384, 152, 540, 118), (540, 118, 668, 150, 796, 120)]:
        c.cable_quad("near_street", x0, y0, cx, cy, x1, y1, 1.0, "#2E2836", steps=16, a=0.84)
        for fi in range(9):
            t = (fi + 0.5) / 9.0
            fx = (1 - t) ** 2 * x0 + 2 * (1 - t) * t * cx + t**2 * x1
            fy = (1 - t) ** 2 * y0 + 2 * (1 - t) * t * cy + t**2 * y1
            c.ellipse("near_street", fx, fy + 2.0, 1.9, 2.2, "#FFF0BA")
            c.ellipse("lit_night", fx, fy + 2.0, 2.4, 2.7, "#FFE89A", a=0.92)
            c.glow_halo(fx, fy + 2.0, 11, "#FFE496", "#F0A050", 0.22)

    # Concrete geometric planters bursting w/ giant Swiss-cheese monstera leaves!
    for px in (254, 506, 746):
        c.rect("ground_surface", px - 13, gy - 14, 26, 18, "#C6BEB8", rx=1.5)
        c.rect("ground_surface", px - 13, gy - 14, 26, 3.0, "#F45C78" if px == 506 else "#38B8B4")
        for ang, dx, dy, col in [(-0.7, -10, -24, "#225E48"), (-0.25, -4, -30, "#2F805E"), (0.28, 5, -28, "#3C966E"), (0.72, 11, -22, "#225E48")]:
            c.path("ground_surface", f"M{px},{gy - 13}Q{px + dx - 5},{gy + dy},{px + dx},{gy + dy - 4}Q{px + dx + 6},{gy + dy + 2},{px},{gy - 13}Z", col)

    # Industrial wood-and-iron patio picnic bench & gallery A-frame easel
    bx, by = 148.0, gy + 16
    c.ellipse("ground_surface", bx + 28, by + 7, 30, 3.4, "#2E2C36", a=0.34)
    c.rect("ground_surface", bx, by - 12, 56, 3.4, "#B88450")
    c.rect("ground_surface", bx + 4, by - 6, 48, 3.2, "#9E6E3E")
    for lx in (bx + 6, bx + 48):
        c.rect("ground_surface", lx, by - 13, 2.8, 19, "#2A2E3A")
    # Gallery A-frame chalkboard easel beside coffee bay
    ex = 456.0
    c.poly("ground_surface", [(ex, gy + 6), (ex + 5, gy - 18), (ex + 13, gy - 18), (ex + 18, gy + 6)], "#5E3E2E")
    c.poly("ground_surface", [(ex + 2, gy + 2), (ex + 6, gy - 15), (ex + 12, gy - 15), (ex + 16, gy + 2)], "#262E34")
    c.rect("ground_surface", ex + 6, gy - 11, 6, 1.1, "#FFE4A6", a=0.84)
    c.rect("ground_surface", ex + 5.5, gy - 7, 7, 1.1, "#F4789C", a=0.80)

    # Spoked mustard fixie bike locked to true OPEN tubular steel hoop rack (no filled blob!)
    rx, ry = 876.0, gy + 12
    c.rect("ground_surface", rx - 10, ry - 14, 2.4, 22, "#464C5A")
    c.rect("ground_surface", rx + 8, ry - 14, 2.4, 22, "#464C5A")
    c.beam("ground_surface", rx - 9, ry - 14, rx + 9, ry - 14, 2.4, "#5C6474")
    cx, cy = 898.0, gy + 10
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#222630")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#CFC6BC")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
        c.ellipse("ground_surface", wx, cy, 1.7, 1.7, "#484E5A")
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.9, "#F0B642")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.9, "#F0B642")
    c.beam("ground_surface", cx - 13, cy, cx + 1, cy - 1, 1.7, "#F0B642")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 1, cy - 1, 1.7, "#F0B642")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.9, "#F0B642")
    c.beam("ground_surface", cx + 9, cy - 17, cx + 4, cy - 19, 1.7, "#5C3E2E")
    c.ellipse("ground_surface", cx - 3, cy - 12, 4.2, 1.8, "#5C3E2E")

    # Tall black industrial gooseneck streetlamps shifted CLEAR of all 4 hero murals!
    for lx in (272, 514, 742):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E3A")
        c.rect("near_street", lx - 4.6, gy - 6, 9.2, 8, "#1E222C")
        c.beam("near_street", lx, 166, lx + 12, 164, 2.2, "#2A2E3A")
        c.ellipse("near_street", lx + 13, 166, 4.4, 2.6, "#FFF4CE")
        c.ellipse("lit_night", lx + 13, 166, 5.2, 3.2, "#FFEAA8", a=0.95)
        c.glow_halo(lx + 13, 168, 24, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx + 6, 170), (lx + 20, 170), (lx + 50, gy + 32), (lx - 24, gy + 32)], "#FFD888", a=0.14)


def build_wynwood() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/miami/wynwood",
        "Wynwood",
        "Wynwood Walls · Street-Art Warehouses · Op-Art Cafe · Monstera",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_midtown_tips(c)
    _draw_warehouse_1_sunburst(c, c.ground_y)
    _draw_warehouse_2_opart(c, c.ground_y)
    _draw_warehouse_3_flamingo(c, c.ground_y)
    _draw_warehouse_4_brick(c, c.ground_y)
    _draw_street_courtyard_and_props(c)
    return c.to_scene_dict()
