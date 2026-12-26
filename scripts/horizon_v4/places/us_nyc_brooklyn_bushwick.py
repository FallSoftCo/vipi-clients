"""#047 Bushwick, Brooklyn, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Myrtle-Broadway & Bushwick Collective plate (shard-02!):
  - Warm amber-coral-violet Brooklyn industrial dusk w/ sun shafts, layered
    cumulus banks, cirrus wisps, crescent moon, dispersed Blue Hour stars &
    silhouetted rooftops/cedar water towers
  - Soaring overhead elevated J/M/Z riveted steel trestle viaduct spanning the
    full skyline on cross-braced H-columns seated cleanly in facade seams,
    carrying a 3-car stainless-steel MTA subway train w/ route bullets, lit
    passenger windows, red marker light & glowing Blue Hour headlight beam!
  - Left Loft Warehouse & Coffee Roastery (x=0..232): weathered brick facade,
    vibrant Bushwick Collective geometric-botanical mural (sun-arcs, coral
    sunburst & teal fronds), sage coffee roastery w/ mustard scalloped awning,
    Edison pendants, pour-over bar & chalk A-frame
  - Center Viaduct Vista (x=232..468): distant Brooklyn brick walkups in
    sunset haze, crisscrossing alley festoon string lights, sculpted autumn
    plane tree & painted wooden neighborhood planter box
  - Center-Right Taqueria & Classic Bodega (x=468..714): teal-awning Taqueria
    w/ mini papel-picado banner & warm counter, guava-crimson-gold Bodega w/
    lit deli interior, vertical DELI blade sign & colorful stacked produce
    crates on ground_surface (razor-sharp day & night!)
  - Right Print & Vinyl Loft (x=714..960): slate-blue/brick studio facade,
    second bold Bushwick Collective wave/botanical mural, backlit display of
    art prints & vinyl LP sleeves w/ gooseneck lamps & wrought-iron fire escape
  - Broad granite-curb Brooklyn avenue: 680 asphalt/granite mica flecks, white
    crosswalk bars, wet Blue Hour reflection glints, spoked fixie bike, red
    fire hydrant, pier-mounted streetlamps & golden-angle autumn leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_backdrop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy + 4, grad=lin_grad(0, 0, 0, gy + 4, "#4A4478", "#FFCA98", 0.0, 0.88))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 134, grad=lin_grad(0, 62, 0, 196, "#DE7468", "#FFD096", 0.0, 0.36))
    c.ellipse("sky_haze", 354, 152, 128, 108, grad=rad_grad(354, 152, 128, "#FFF4CE", "#EC8262", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(274, 48, -24, 0.13), (354, 72, 18, 0.13), (528, 56, 42, 0.09)]:
        c.poly("sky_haze", [(sx - sw * 0.5, gy), (sx + sw * 0.5, gy), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE4BE", a=a0)
    c.cirrus_streak(188, 22, 206, 3.4, "#FFE8CC", 0.32)
    c.cirrus_streak(696, 20, 212, 3.6, "#F8C2D2", 0.28)
    c.cumulus_bank(310, 44, 180, 17, "#76689A", "#D8868E", "#FFE0B6", a=0.38, seed=23)
    c.cumulus_bank(748, 42, 174, 17, "#6A5C90", "#C87A88", "#FCD6B2", a=0.32, seed=37)
    mx, my = 884.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(216, 46, 0.78), (242, 38, 0.62), (618, 42, 0.72)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#423048", a=0.66)
    for i in range(30):
        sx = 28 + ((i * 227 + (i % 5) * 61 + 13) % 904)
        sy = 8 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 54)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # Background Bushwick brick walkups & cedar water towers framed inside center viaduct pocket
    backs = [(238, 146, 46, "#8C585C"), (286, 134, 54, "#6E5872"), (342, 150, 48, "#94645C"), (392, 138, 46, "#66526E"), (440, 148, 34, "#865A5E")]
    for tx, ty, tw, col in backs:
        c.rect("far_horizon", tx, ty, tw, gy - ty, col, a=0.84)
        c.rect("far_horizon", tx, ty - 3, tw, 3.6, "#4A3A48", a=0.82)
        for wy in range(ty + 8, int(gy) - 18, 14):
            for wx in range(tx + 7, tx + tw - 8, 14):
                c.rect("far_horizon", wx, wy, 7.0, 9.0, "#382E3E", a=0.70)
                if (wx + wy) % 3 != 0:
                    c.rect("lit_night", wx + 1, wy + 1, 5.0, 7.0, "#FFDA8C", a=0.70)
    # Two iconic cedar rooftop water towers anchored cleanly behind the viaduct deck!
    for wtx, wty in [(142, 62), (664, 62)]:
        c.rect("far_horizon", wtx, wty + 14, 20, 22, "#7C5844", a=0.88)
        c.poly("far_horizon", [(wtx - 3, wty + 14), (wtx + 10, wty), (wtx + 23, wty + 14)], "#4A3634", a=0.90)
        c.rect("far_horizon", wtx, wty + 21, 20, 1.2, "#342828", a=0.84)
        c.rect("far_horizon", wtx, wty + 28, 20, 1.2, "#342828", a=0.84)
        c.rect("far_horizon", wtx + 2, wty + 36, 2.2, 6, "#342828", a=0.84)
        c.rect("far_horizon", wtx + 15.8, wty + 36, 2.2, 6, "#342828", a=0.84)


def _draw_elevated_jmz_viaduct(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Stout riveted dark-olive/charcoal H-columns seated cleanly in facade seams!
    for cx in (238, 464, 712):
        c.rect("mid_landmark", cx - 5.5, 118, 3.6, gy - 118, "#384040")
        c.rect("mid_landmark", cx + 2.0, 118, 3.6, gy - 118, "#222828")
        c.rect("mid_landmark", cx - 7.5, gy - 8, 15, 8, "#565A58")  # concrete pier footing
        for ry in range(126, int(gy) - 16, 18):
            c.beam("mid_landmark", cx - 4.0, ry, cx + 4.0, ry + 12, 1.2, "#464E4C")
            c.beam("mid_landmark", cx + 4.0, ry, cx - 4.0, ry + 12, 1.2, "#2A3030")
    # Riveted elevated steel plate girder spanning full width (y=102..118)
    c.rect("mid_landmark", 0, 102, PLACE_VB_W, 16, grad=lin_grad(0, 102, 0, 118, "#4A5252", "#262C2E"))
    c.rect("mid_landmark", 0, 100, PLACE_VB_W, 3.0, "#626C6C")
    c.rect("mid_landmark", 0, 116, PLACE_VB_W, 2.6, "#1E2224")
    # Crisp vertical stiffener ribs & subtle rivets along girder
    for gx in range(8, int(PLACE_VB_W), 22):
        c.rect("mid_landmark", gx, 103, 2.2, 13, "#303638")
        c.ellipse("mid_landmark", gx + 10, 106, 0.9, 0.9, "#6E7878", a=0.72)
        c.ellipse("mid_landmark", gx + 10, 112, 0.9, 0.9, "#6E7878", a=0.72)
    # 3-car stainless-steel MTA J/M/Z subway train gliding east across center frame!
    for ci, tx in enumerate((258.0, 386.0, 514.0)):
        cw, ty, ch = 122.0, 74.0, 26.0
        c.rect("mid_landmark", tx, ty, cw, ch, grad=lin_grad(tx, ty, tx, ty + ch, "#D6DCE2", "#8E98A2"), rx=2.4)
        c.rect("mid_landmark", tx, ty + 2, cw, 2.2, "#F2F6FA", a=0.70)
        # Signature MTA fluted corrugation lines + J-train warm brown accent stripe
        c.rect("mid_landmark", tx, ty + 16.5, cw, 2.2, "#9A6838")
        c.rect("mid_landmark", tx, ty + 20.5, cw, 1.0, "#6E7882", a=0.65)
        c.rect("mid_landmark", tx + 4, ty + ch, cw - 8, 2.2, "#1E2226")  # bogie shadow
        # Illuminated passenger windows + amber J route bullet!
        for wx in range(int(tx) + 8, int(tx + cw) - 10, 16):
            c.rect("mid_landmark", wx, ty + 6, 11, 8.2, "#2A323E", rx=1.2)
            c.rect("lit_night", wx + 1, ty + 7, 9, 6.2, "#FFE098", a=0.90)
        c.ellipse("mid_landmark", tx + 61, ty + 17.5, 4.2, 4.2, "#9A6634")
        c.ellipse("lit_night", tx + 61, ty + 17.5, 4.2, 4.2, "#C88A44", a=0.88)
        if ci < 2:
            c.rect("mid_landmark", tx + cw, ty + 4, 6, ch - 5, "#262B30")
    # Forward headlight beam & rear crimson marker lamp
    c.ellipse("lit_night", 636, 91, 2.6, 2.6, "#FFF8CE", a=0.96)
    c.poly("lit_night", [(636, 89), (710, 74), (710, 108), (636, 93)], "#FFE89A", a=0.18)
    c.ellipse("lit_night", 258, 91, 2.2, 2.2, "#FF525A", a=0.94)
    # Warm alley festoon string lights crisscrossing cleanly inside center viaduct pocket
    c.cable_quad("near_street", 242, 124, 354, 152, 460, 124, 1.0, "#2C2832", steps=16, a=0.80)
    for fi in range(9):
        t = (fi + 0.5) / 9.0
        fx = (1 - t) ** 2 * 242 + 2 * (1 - t) * t * 354 + t**2 * 460
        fy = (1 - t) ** 2 * 124 + 2 * (1 - t) * t * 152 + t**2 * 124
        c.ellipse("near_street", fx, fy + 2.0, 1.9, 2.2, "#FFF0BA")
        c.ellipse("lit_night", fx, fy + 2.0, 2.4, 2.7, "#FFE89A", a=0.92)
        c.glow_halo(fx, fy + 2.0, 9, "#FFE496", "#F0A050", 0.22)


def _draw_left_loft_mural_and_roastery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Brick warehouse loft facade sitting gracefully below elevated trestle (x=0..232, top=126)
    c.rect("mid_architecture", 0, 126, 232, gy - 126, grad=lin_grad(0, 126, 232, 126, "#9A4E3E", "#76362C"))
    c.rect("mid_architecture", 0, 122, 234, 5.5, "#3E2C2C")
    for bi in range(120):
        bx = 4 + ((bi * 31 + (bi // 7) * 13) % 222)
        by = 132 + ((bi * 11 + (bi // 9) * 5) % 56)
        c.rect("mid_architecture", bx, by, 7.0, 2.4, "#BA6650" if bi % 4 == 0 else "#622822" if bi % 3 == 0 else "#8E4436", a=0.48)
    # HERO BUSHWICK COLLECTIVE MURAL #1 (x=10..118, y=134..220): Monument-Valley botanical sunburst!
    mx, my, mw, mh = 10.0, 134.0, 108.0, 86.0
    c.rect("mid_architecture", mx, my, mw, mh, "#1F4F5A")
    c.ellipse("mid_architecture", mx + 54, my + 48, 34, 34, "#F2B04C")
    c.ellipse("mid_architecture", mx + 54, my + 48, 22, 22, "#E45F50")
    c.path("mid_architecture", f"M{mx},{my + 66}Q{mx + 34},{my + 38},{mx + 62},{my + 70}T{mx + mw},{my + 58}L{mx + mw},{my + mh}L{mx},{my + mh}Z", "#2E7C74")
    c.path("mid_architecture", f"M{mx},{my + 78}Q{mx + 42},{my + 60},{mx + mw},{my + 76}L{mx + mw},{my + mh}L{mx},{my + mh}Z", "#F2CE7E")
    for ang, lx_o in [(-0.75, 22), (-0.30, 32), (0.25, 76), (0.72, 86)]:
        c.path("mid_architecture", f"M{mx + lx_o},{my + 86}Q{mx + lx_o + math.sin(ang) * 20},{my + 48},{mx + lx_o + math.sin(ang) * 28},{my + 32}Q{mx + lx_o + math.sin(ang) * 6},{my + 56},{mx + lx_o},{my + 86}Z", "#52A88C")
    c.ellipse("mid_architecture", mx + 54, my + 24, 14, 14, "#FFF0D2", a=0.22)
    # Upper loft steel industrial windows + sage Coffee Roastery storefront (x=126..226)
    for wx in (134, 180):
        c.rect("mid_architecture", wx - 1.5, 138, 35, 28, "#2A3038")
        c.rect("mid_architecture", wx, 139.5, 32, 25, "#323B48")
        c.rect("lit_night", wx + 1, 140.5, 30, 23, "#FFCE82", a=0.78)
        for gx_o in (10, 21):
            c.rect("mid_architecture", wx + gx_o, 139.5, 1.4, 25, "#2A3038")
            c.rect("lit_night", wx + gx_o, 139.5, 1.4, 25, "#362C28", a=0.72)
    # Mustard scalloped awning & warm Edison Roastery interior
    c.poly("mid_architecture", [(126, 178), (226, 178), (228, 190), (124, 190)], "#D69A3C")
    for sx in range(124, 226, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#FAF2DF" if (sx // 12) % 2 else "#D69A3C")
    c.rect("mid_architecture", 130, 192, 92, gy - 192, "#242224")
    c.rect("lit_night", 132, 194, 88, gy - 196, "#FFD488", a=0.84)
    c.rect("mid_architecture", 132, gy - 10, 88, 10, "#5E4030")
    c.rect("lit_night", 132, gy - 10, 88, 10, "#462E22", a=0.76)
    # Pour-over kettle, ceramic mugs & brass grinder inside Roastery window
    c.rect("mid_architecture", 146, gy - 19, 10, 9, "#C49A52", rx=1.2)
    c.rect("mid_architecture", 162, gy - 15, 6, 5, "#FAF4EC")
    c.rect("mid_architecture", 172, gy - 15, 6, 5, "#FAF4EC")
    c.rect("lit_night", 146, gy - 19, 10, 9, "#8A6232", a=0.70)
    for px in (152, 176, 200):
        c.rect("mid_architecture", px - 0.5, 193, 1.0, 11, "#463022")
        c.ellipse("mid_architecture", px, 205, 3.0, 2.2, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 194, 1.0, 10, "#463022", a=0.72)
        c.ellipse("lit_night", px, 205, 3.0, 2.2, "#FFF2BA", a=0.92)


def _draw_taqueria_bodega_and_right_loft(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Warm terracotta Taqueria (x=468..590) & classic mustard Bodega (x=590..712)
    c.rect("mid_architecture", 468, 130, 122, gy - 130, grad=lin_grad(468, 130, 590, 130, "#CC6E52", "#9E4C3C"))
    c.rect("mid_architecture", 590, 126, 122, gy - 126, grad=lin_grad(590, 126, 712, 126, "#D8A456", "#B0803C"))
    c.rect("mid_architecture", 466, 125, 126, 6.0, "#462E2A")
    c.rect("mid_architecture", 588, 122, 126, 5.5, "#3E3228")
    for bi in range(110):
        bx = 472 + ((bi * 31) % 236)
        by = 134 + ((bi * 13) % 44)
        c.rect("mid_architecture", bx, by, 6.2, 2.2, "#E4886C" if bx < 590 else "#EBC074", a=0.38)
    for wx in (488, 536, 610, 658):
        c.rect("mid_architecture", wx - 1.5, 140, 31, 27, "#EFE4D0")
        c.rect("mid_architecture", wx, 141.5, 28, 24, "#2E3644")
        c.rect("lit_night", wx + 1, 142.5, 26, 22, "#FFC978", a=0.78)
        c.rect("mid_architecture", wx + 13.2, 141.5, 1.5, 24, "#EFE4D0")
        c.rect("lit_night", wx + 13.2, 141.5, 1.5, 24, "#3E2C24", a=0.68)
    # Taqueria teal awning + festive mini papel-picado banner
    c.poly("mid_architecture", [(476, 178), (582, 178), (584, 190), (474, 190)], "#286E74")
    for sx in range(474, 582, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#F8ECE0" if (sx // 12) % 2 else "#286E74")
    c.rect("mid_architecture", 480, 192, 98, gy - 192, "#242224")
    c.rect("lit_night", 482, 194, 94, gy - 196, "#FFD488", a=0.84)
    c.rect("mid_architecture", 482, gy - 10, 94, 10, "#5C3C2E")
    c.rect("lit_night", 482, gy - 10, 94, 10, "#462C22", a=0.76)
    for pi, pcol in enumerate(["#E85A4A", "#F2C044", "#48A89A", "#E66CA0", "#F28C44", "#58A4D0"]):
        c.poly("mid_architecture", [(488 + pi * 14, 194), (500 + pi * 14, 194), (494 + pi * 14, 203)], pcol)
        c.poly("lit_night", [(488 + pi * 14, 194), (500 + pi * 14, 194), (494 + pi * 14, 203)], pcol, a=0.86)
    # Classic Brooklyn Bodega guava-crimson/gold awning + DELI blade sign!
    c.rect("mid_architecture", 584, 136, 12, 36, "#C83E38", rx=1.8)
    c.glow_halo(590, 154, 16, "#FFE69C", "#E87050", 0.20)
    for ry in range(141, 168, 6):
        c.rect("lit_night", 587.2, ry, 5.6, 2.2, "#FFF0A8", a=0.92)
    c.poly("mid_architecture", [(598, 178), (704, 178), (706, 190), (596, 190)], "#C43E38")
    for sx in range(596, 704, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#F6CA48" if (sx // 12) % 2 else "#C43E38")
    c.rect("mid_architecture", 602, 192, 98, gy - 192, "#262220")
    # Stop lit_night deli pane cleanly above produce crates (y=194..214) so fruit stays saturated!
    c.rect("lit_night", 604, 194, 94, 20, "#FFCE82", a=0.82)
    for px in (624, 650, 676):
        c.rect("lit_night", px - 0.5, 194, 1.0, 8, "#463022", a=0.72)
        c.ellipse("lit_night", px, 203, 2.8, 2.0, "#FFF2BA", a=0.92)

    # 2. Right Print & Vinyl Loft (x=714..960) w/ Mural #2!
    c.rect("mid_architecture", 714, 126, 246, gy - 126, grad=lin_grad(714, 126, 960, 126, "#4A5C70", "#324050"))
    c.rect("mid_architecture", 714, 122, 246, 5.5, "#26303A")
    # HERO BUSHWICK COLLECTIVE MURAL #2 (x=726..818, y=134..220): ultramarine wave & botanical arcs!
    mx2, my2, mw2, mh2 = 726.0, 134.0, 92.0, 86.0
    c.rect("mid_architecture", mx2, my2, mw2, mh2, "#2A3E7C")
    c.path("mid_architecture", f"M{mx2},{my2 + 44}Q{mx2 + 30},{my2 + 12},{mx2 + 62},{my2 + 46}T{mx2 + mw2},{my2 + 32}L{mx2 + mw2},{my2 + mh2}L{mx2},{my2 + mh2}Z", "#E26258")
    c.path("mid_architecture", f"M{mx2},{my2 + 66}Q{mx2 + 34},{my2 + 44},{mx2 + mw2},{my2 + 62}L{mx2 + mw2},{my2 + mh2}L{mx2},{my2 + mh2}Z", "#F2BE52")
    c.ellipse("mid_architecture", mx2 + 46, my2 + 24, 13, 13, "#F8DEC0")
    for ang, ox in [(-0.55, 22), (0.05, 48), (0.58, 72)]:
        c.path("mid_architecture", f"M{mx2 + ox},{my2 + 86}Q{mx2 + ox + math.sin(ang) * 14},{my2 + 54},{mx2 + ox + math.sin(ang) * 20},{my2 + 42}Q{mx2 + ox + math.sin(ang) * 4},{my2 + 60},{mx2 + ox},{my2 + 86}Z", "#3C8E92")
    for wx in (836, 892):
        c.rect("mid_architecture", wx - 1.5, 138, 42, 28, "#262C36")
        c.rect("mid_architecture", wx, 139.5, 39, 25, "#303A48")
        c.rect("lit_night", wx + 1, 140.5, 37, 23, "#FFCA7A", a=0.78)
        for gx_o in (12, 25):
            c.rect("mid_architecture", wx + gx_o, 139.5, 1.4, 25, "#262C36")
            c.rect("lit_night", wx + gx_o, 139.5, 1.4, 25, "#342A26", a=0.72)
    for layer in ("mid_architecture", "lit_night"):
        c.rect(layer, 830, 166, 110, 2.4, "#242830")
        c.rect(layer, 830, 156, 110, 1.4, "#242830")
        for rx in range(836, 938, 10):
            c.rect(layer, rx, 156, 1.2, 10, "#242830")
    # Print/Vinyl studio window w/ peeking LP discs & gooseneck wall lamps
    for gx_l in (856, 916):
        c.rect("near_street", gx_l - 1, 180, 2.0, 6.0, "#242830")
        c.ellipse("near_street", gx_l, 186, 4.6, 2.4, "#3A424E")
        c.ellipse("lit_night", gx_l, 187.5, 3.6, 1.8, "#FFE89A", a=0.92)
        c.glow_halo(gx_l, 187.5, 11, "#FFE496", "#F0A050", 0.24)
    c.rect("mid_architecture", 832, 188, 112, gy - 188, "#22242C")
    c.rect("lit_night", 834, 190, 108, gy - 192, "#FFD286", a=0.82)
    for vi in range(5):
        vx = 842 + vi * 19.5
        vcol = "#D4584C" if vi % 3 == 0 else "#428496" if vi % 2 else "#DEA644"
        c.ellipse("mid_architecture", vx + 9, gy - 14, 5.2, 5.2, "#22222A")
        c.rect("mid_architecture", vx, gy - 20, 12, 12, vcol)
        c.ellipse("lit_night", vx + 9, gy - 14, 5.2, 5.2, "#1A1A22", a=0.78)
        c.rect("lit_night", vx, gy - 20, 12, 12, vcol, a=0.72)


def _draw_avenue_trees_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Broad Brooklyn granite-curb sidewalk & asphalt avenue (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C8C0B6", "#88848A"))
    c.rect("ground_surface", 0, gy + 52, PLACE_VB_W, 36, "#5C5C68", a=0.68)
    c.rect("ground_surface", 0, gy + 50, PLACE_VB_W, 3.0, "#E0D8CE", a=0.66)
    for cx_w in range(340, 440, 22):
        c.poly("ground_surface", [(cx_w, gy + 54), (cx_w + 13, gy + 54), (cx_w + 9, gy + 86), (cx_w - 4, gy + 86)], "#EAE4DC", a=0.62)
    for jx in range(36, int(PLACE_VB_W), 68):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 16, gy + 50), (jx - 19, gy + 50)], "#7C7672", a=0.34)
    # 680 fine granite & asphalt flecks
    for i in range(680):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, "#F6F0E6" if i % 3 else "#5C5858", a=0.32 if i % 2 else 0.22)
    # Wet Blue Hour reflection glints along avenue
    for rx in (254, 452, 704):
        c.wave_glint("lit_night", rx, gy + 66, 52, 2.2, "#FFD88A", 0.34)
    # Classic Bodega stacked wooden produce crates (placed on ground_surface — sharp day & night!)
    for ci, (cx_p, pcol) in enumerate([(608, "#5DA448"), (630, "#EA8C34"), (652, "#C83E3A")]):
        c.rect("ground_surface", cx_p, gy - 14, 19, 16, "#A6764C")
        c.rect("ground_surface", cx_p, gy - 10, 19, 1.4, "#6A462C")
        for fi in range(3):
            c.ellipse("ground_surface", cx_p + 4.5 + fi * 5, gy - 16, 3.0, 2.6, pcol)
    # Painted neighborhood wooden curb planter box (x=378..434)
    c.rect("ground_surface", 378, gy + 6, 56, 16, "#7A543E")
    c.rect("ground_surface", 376, gy + 4, 60, 3.2, "#9A6C50")
    for fx in range(386, 430, 10):
        c.ellipse("ground_surface", fx, gy + 1, 4.2, 4.8, "#4A7A4E")
        c.ellipse("ground_surface", fx, gy - 3, 2.4, 2.4, "#E86E58" if (fx // 10) % 2 else "#F2C448")
    # Chalk A-frame coffee menu by Roastery corner (clear of hydrant & bike!)
    c.poly("ground_surface", [(142, gy + 18), (150, gy - 2), (156, gy + 18)], "#3C322C")
    c.rect("ground_surface", 145, gy + 1, 7.5, 11, "#2A3236")
    c.rect("ground_surface", 146.5, gy + 4, 4.5, 1.2, "#EFE8DC", a=0.82)
    c.rect("ground_surface", 146.5, gy + 7, 4.5, 1.2, "#E8B85C", a=0.82)
    # Red fire hydrant (x=118) & spoked fixie commuter bike (x=196)
    c.ellipse("ground_surface", 118, gy + 2, 7.5, 2.0, "#6E6A66", a=0.28)
    c.rect("ground_surface", 114, gy - 13, 8, 15, "#C8423A", rx=1.8)
    c.ellipse("ground_surface", 118, gy - 14, 5.2, 2.4, "#E05A4C")
    cx, cy = 196.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#C8C0B6")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#E05A4A")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#E05A4A")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#E05A4A")
    c.ellipse("ground_surface", cx - 3, cy - 12, 4.2, 1.8, "#2A2C34")
    # 3 vintage streetlamps strictly in viaduct seam piers (ZERO window collisions!)
    for lx in (254, 452, 704):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.ellipse("near_street", lx, 162, 4.6, 5.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.2, 5.8, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)
    # Sculpted autumn London plane tree in open center viaduct pocket (clear of storefronts!)
    c.botanical_tree(312, gy + 2, 108, 34, 28, "#464C34", "#84783A", "#C89844", "#E6BE58", "#44342E", "#6E564C", seed=53, bounce_glow="#FFE09C")
    for li in range(48):
        ang = li * 2.39996
        fx = 312 + math.cos(ang) * (10 + (li % 9) * 5.2)
        fy = gy + 16 + math.sin(ang) * 10.0
        c.ellipse("ground_surface", fx, fy, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.80)


def build_bushwick() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/brooklyn/bushwick",
        "Bushwick",
        "J/M/Z Viaduct · Bushwick Collective Murals · Roastery · Bodega",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_backdrop(c)
    _draw_elevated_jmz_viaduct(c)
    _draw_left_loft_mural_and_roastery(c)
    _draw_taqueria_bodega_and_right_loft(c)
    _draw_avenue_trees_and_props(c)
    return c.to_scene_dict()
