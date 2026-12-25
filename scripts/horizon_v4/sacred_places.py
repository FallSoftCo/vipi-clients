"""Sacred Places (#42–#46) for Horizon v4.5+ (lineless Monument Valley x Ghibli)."""

from __future__ import annotations

import math
from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_sacred_places() -> list[dict[str, Any]]:
    return [
        _village_church(),
        _eastern_temple(),
        _neighborhood_mosque(),
        _heritage_synagogue(),
        _hindu_mandir(),
    ]


def _village_church() -> dict[str, Any]:
    b = BuildingCanvas("village_church", "Church", "sacred", ["rural", "suburban"], "global", "library")
    # Tall Welsh-slate steeple spire with shaded right facet & gilded brass cross finial
    b.poly([(81, 56), (100, 12), (115, 56)], grad=lin_grad(81, 12, 115, 56, "#586376", "#353E4D"))
    b.poly([(100, 12), (115, 56), (124, 56), (106, 20)], shade("#2A303E", 0.34))
    b.rect(98.9, 2.0, 2.2, 11.4, "#D9B058", rx=0.4)
    b.rect(95.2, 5.2, 9.6, 2.2, "#D9B058", rx=0.4)
    # Pitched Welsh-slate side nave roofs behind tower shoulders
    b.poly([(30, 98), (76, 76), (76, 98)], grad=lin_grad(30, 76, 76, 98, "#566070", "#343D4B"))
    b.poly([(124, 76), (168, 98), (124, 98)], shade("#343C4A", 0.30))
    # Honey-limestone central bell tower + lower side nave wings
    b.two_plane_wall(76, 56, 48, 18, GROUND_Y - 56, "#E6D8C2", texture="stone", plinth=False, seed=51)
    b.two_plane_wall(34, 98, 42, 0, GROUND_Y - 98, "#DDD0B8", texture="stone", plinth=False, seed=53)
    b.two_plane_wall(124, 98, 36, 16, GROUND_Y - 98, "#DDD0B8", texture="stone", plinth=False, seed=55)
    # Crisp stone cornice moldings, corner pinnacle spirelets & water-table plinth course
    b.cornice_dentils(73, 55, 70, 4.4, "#F2E6D2", hi="#FFFBF2", shadow_col="#2C2224", step=6.5, side_split_x=124)
    for px in (77.5, 121.5):
        b.poly([(px - 3.2, 54.0), (px, 43.0), (px + 3.2, 54.0)], "#EAE0CC" if px < 100 else "#D6C8B2")
    b.rect(32, 162, 138, 10, "#B8A994")
    b.rect(142, 162, 34, 10, "#948878")
    b.rect(31, 161, 146, 2.0, "#F2E8D8", a=0.72)
    # Louvered Gothic belfry lancet window on bell tower stage
    b.arch(93, 66, 14, 15, "#3E3434")
    b.arch(94.6, 67.6, 10.8, 12.2, "#4C403E")
    for ly in (70.0, 73.2, 76.4):
        b.rect(94.6, ly, 10.8, 1.3, "#2A2022")
    # Glowing stained-glass radial rose window with razor-sharp tracery spokes in Blue Hour!
    b.glow_halo(100, 99, 20.0, "#FFE6A0", "#E8883C", 0.50)
    b.ellipse(100, 99, 12.0, 12.0, "#504054")
    b.ellipse(100, 99, 9.6, 9.6, "#D88248")
    b.ellipse(100, 99, 9.6, 9.6, grad=rad_grad(100, 99, 9.8, "#FFF4C0", "#E6723E", 0.96, 0.80), is_lit=True)
    b.ellipse(100, 99, 4.8, 4.8, "#4E92A8", a=0.86)
    b.ellipse(100, 99, 4.8, 4.8, "#FFE69C", a=0.72, is_lit=True)
    for is_l in (False, True):
        for ang_d in (0, 45, 90, 135):
            dx_s, dy_s = math.cos(math.radians(ang_d)) * 9.2, math.sin(math.radians(ang_d)) * 9.2
            b.beam(100 - dx_s, 99 - dy_s, 100 + dx_s, 99 + dy_s, 0.9, "#3E3036", a=0.88, is_lit=is_l)
    # Tall pointed stained-glass nave lancets with leaded mullions
    for wx in (47, 134):
        b.cutout_window(
            wx, 114, 14, 28, arched=True, mullions=False, day_tint="#4A6478",
            lintel_col="#EFE4D2", sill_col="#EFE4D2",
            interior=lambda c, x, y, w, h, l: [
                c.rect(x + w * 0.5 - 0.5, y + 1.4, 1.0, h - 2.0, "#3A2C2C", a=0.88, is_lit=l),
                c.rect(x + 0.6, y + h * 0.42, w - 1.2, 0.9, "#3A2C2C", a=0.86, is_lit=l),
                c.rect(x + 0.6, y + h * 0.72, w - 1.2, 0.9, "#3A2C2C", a=0.86, is_lit=l),
            ],
        )
    # Deep recessed arched double oak church doors with iron strap hinges & stone doorstep
    b.arch(86, 120, 28, 52, "#F0E4D2")
    b.arch(88.8, 122.8, 22.4, 49.2, "#38241E")
    b.rect(90.4, 134, 19.2, 34.4, "#5C3A28")
    b.rect(99.4, 134, 1.2, 34.4, "#2C1B15")
    for hy in (142, 158):
        b.rect(90.4, hy, 5.8, 1.3, "#262024")
        b.rect(103.8, hy, 5.8, 1.3, "#262024")
    # Glowing amber gothic lancet transom pane inside arched door hood
    b.arch(91.4, 125.0, 17.2, 9.0, grad=lin_grad(91, 125, 91, 134, "#FFF0B8", "#E8983E"), a=0.88, is_lit=True)
    for is_l in (False, True):
        b.rect(99.5, 125.2, 1.0, 8.8, "#38241E", is_lit=is_l)
        b.rect(90.2, 133.6, 19.6, 1.6, "#38241E", is_lit=is_l)
    b.rect(84, 168.4, 32, 3.6, "#E6DACA", rx=0.5)
    b.brass_sconce(83.2, 132, 3.0)
    b.brass_sconce(116.8, 132, 3.0)
    # Slender dark-emerald churchyard cypress trees framing outer nave corners
    for tx in (22, 178):
        b.rect(tx - 1.2, 158, 2.4, 14, "#3A2C26")
        b.path(f"M{tx:.1f},128.0Q{tx - 6.0:.1f},146.0,{tx - 3.8:.1f},160.0L{tx + 3.8:.1f},160.0Q{tx + 6.0:.1f},146.0,{tx:.1f},128.0Z", "#2B4C38")
        b.path(f"M{tx:.1f},130.0Q{tx - 3.6:.1f},145.0,{tx - 2.2:.1f},158.0L{tx + 0.6:.1f},158.0Q{tx + 0.4:.1f},145.0,{tx:.1f},130.0Z", "#4D7C52", a=0.70)
    return b.to_dict()


def _eastern_temple() -> dict[str, Any]:
    b = BuildingCanvas("eastern_temple", "Temple", "sacred", ["rural", "suburban"], "JP", "park")
    # Upper sweeping glazed terracotta upturned roof with fluted ribs & golden ridge chiwen finials
    b.rect(70, 31.0, 60, 4.4, "#D9AE54", rx=1.4)
    b.poly([(64, 34), (72, 27), (76, 35)], "#E8C268")
    b.poly([(136, 34), (128, 27), (124, 35)], "#E8C268")
    b.path("M36,68Q70,56,74,35L126,35Q130,56,164,68Q126,61,100,61Q74,61,36,68Z",
           grad=lin_grad(36, 35, 164, 68, "#D46646", "#8A3628"))
    for i in range(9):
        t = i / 8.0
        b.beam(78 + t * 44, 37.0, 56 + t * 88, 61.4, 1.3, "#6E2A20", a=0.45)
    # Upper vermilion clerestory tier with exposed wooden dougong bracket blocks
    b.rect(58, 61, 84, 21, "#CE4B38")
    b.rect(58, 61, 84, 4.2, "#462822")
    for bx in range(62, 138, 10):
        b.rect(bx, 64.6, 4.2, 3.6, "#DFB868", rx=0.4)
    for wx in (68, 92, 116):
        b.rect(wx, 69.6, 16, 8.6, "#3C2420")
        b.rect(wx + 1.0, 70.6, 14, 6.6, "#FFE69C", a=0.72, is_lit=True)
        for is_l in (False, True):
            b.rect(wx + 7.5, 69.6, 1.0, 8.6, "#3C2420", is_lit=is_l)
    # Lower grand sweeping upturned glazed roof
    b.path("M16,104Q60,88,62,79L138,79Q140,88,184,104Q140,96,100,96Q60,96,16,104Z",
           grad=lin_grad(16, 79, 184, 104, "#DE724E", "#8A3828"))
    for i in range(11):
        t = i / 10.0
        b.beam(68 + t * 64, 81.2, 42 + t * 116, 97.4, 1.5, "#6E2A20", a=0.42)
    b.eaves_shadow(34, 98, 132, 7)
    # Exposed warm cedar rafter tails under main eaves
    b.rect(34, 96.4, 132, 3.4, "#5A3024")
    for rx in range(38, 164, 7):
        b.rect(rx, 97.0, 2.8, 2.4, "#D9B05C", rx=0.4)
    # Shaded deep inner sanctuary gallery wall & carved stone foundation terrace
    b.rect(40, 100, 120, 56, "#4A2A26")
    b.rect(30, 156, 140, 16, "#BFB4A4", rx=0.8)
    b.rect(29, 155, 142, 2.2, "#EFE6DA", a=0.75)
    # Central stone entrance stairway with low side curbs
    b.rect(80, 156, 40, 16, "#D8CEC0")
    for sy in (159.5, 163.5, 167.5):
        b.rect(80, sy, 40, 1.2, "#8C8278", a=0.55)
    # Vermilion lacquered temple columns seated on granite bases
    for cx in (46, 70, 130, 154):
        b.rect(cx - 3.2, 99.6, 6.4, 56.4, grad=lin_grad(cx - 3.2, 100, cx + 3.2, 100, "#E45842", "#9A3026"))
        b.rect(cx - 4.2, 153.4, 8.4, 2.8, "#D4CCC0", rx=0.5)
    # Glowing inner sanctum lattice screen doors (behind crisp dark muntins!)
    b.rect(74, 114, 52, 42, "#38201E")
    b.rect(76.4, 116.4, 47.2, 39.6, grad=lin_grad(76, 116, 76, 156, "#FFF0B8", "#E68E3E"), a=0.86, is_lit=True)
    for is_l in (False, True):
        for mx in (88, 100, 112):
            b.rect(mx - 0.7, 116.4, 1.4, 39.6, "#3C221E", a=0.88, is_lit=is_l)
        for my in (128, 142):
            b.rect(76.4, my, 47.2, 1.2, "#3C221E", a=0.82, is_lit=is_l)
    # Gilded temple lintel & black-and-gold lacquer sanctuary name plaque
    b.rect(70, 111.4, 60, 3.8, "#D9AE54", rx=0.8)
    b.rect(91, 102.6, 18, 10.6, "#241E22", rx=1.0)
    b.rect(92.4, 104.0, 15.2, 7.8, "#E4C068", rx=0.6)
    b.rect(94.0, 105.4, 12.0, 5.0, "#241E22", rx=0.4)
    # Twin glowing chochin silk lanterns flanking central columns
    b.chochin_lantern(58, 118, 8.2, 13.4)
    b.chochin_lantern(142, 118, 8.2, 13.4)
    # Grounded bronze incense burner (koro) with gentle wisps on stone terrace
    b.rect(95.5, 149.4, 9.0, 6.2, "#5E544E", rx=1.2)
    b.rect(94.5, 148.0, 11.0, 1.8, "#B89A58", rx=0.5)
    b.steam(100.0, 147.0, 0.55)
    # Rooted crimson maple & emerald temple pine framing outer terrace
    b.rect(18.6, 148, 3.0, 24, "#432E26")
    b.foliage(20, 143, 13, 12, "#2D4C38", "#4F784E", "#88B074", seed=43)
    b.rect(178.6, 150, 2.8, 22, "#432E26")
    b.foliage(180, 145, 12, 11, "#8C3C36", "#BE5A44", "#E68E62", seed=46)
    return b.to_dict()


def _neighborhood_mosque() -> dict[str, Any]:
    b = BuildingCanvas("neighborhood_mosque", "Mosque", "sacred", ["urban", "suburban", "rural"], "global", "library")
    # Graceful tapered stone minaret with serefe balcony, turquoise spire & gold crescent
    b.poly([(30, 172), (44, 172), (42.4, 54), (31.6, 54)], grad=lin_grad(30, 54, 44, 172, "#F6ECDC", "#C8B8A2"))
    b.rect(30, 114, 14, 2.2, "#46827C")
    b.rect(30.6, 86, 12.8, 2.0, "#46827C")
    # Projecting carved stone serefe balcony & glowing doorway slit
    b.rect(28.0, 50.0, 18.0, 4.6, "#CBB692", rx=0.8)
    b.rect(27.2, 48.8, 19.6, 1.8, "#F2E6D2", rx=0.5)
    b.rect(34.6, 44.0, 4.8, 5.0, "#3A5458")
    b.rect(35.4, 44.8, 3.2, 3.8, "#FFE6A0", a=0.80, is_lit=True)
    b.poly([(31.2, 44.2), (37.0, 19.0), (42.8, 44.2)], grad=lin_grad(31, 19, 43, 44, "#4E9088", "#2B5B58"))
    b.rect(36.3, 14.0, 1.4, 5.5, "#D9AE52")
    b.ellipse(37.0, 13.0, 2.0, 2.0, "#E8C668")
    # Arched clerestory drum supporting luminous ribbed main dome (cleanly above dentil cornice!)
    b.rect(72, 72, 68, 18, "#E8DAC0")
    for dx in (77, 87, 97, 107, 117, 127):
        b.arch(dx, 75.0, 6.2, 10.6, "#3C565A")
        b.arch(dx + 0.9, 76.0, 4.4, 9.0, "#FFE6A0", a=0.78, is_lit=True)
    b.rect(70, 70, 72, 2.8, "#F2E6D2", rx=0.6)
    b.dome(106, 70.0, 34.0, 29.0, "#F0E5D0", ribs=True)
    # Pure gold crescent finial crowning main dome
    b.rect(105.0, 31.0, 2.0, 11.0, "#D9AE52")
    b.path("M106,23.0C101.2,23.0,100.4,31.2,106,31.2C103.0,29.8,103.4,24.8,106,23.0Z", "#E6BE5C")
    # Flanking tiny domed side cupolas
    for cx in (62, 140):
        b.dome(cx, 88.0, 9.0, 7.6, "#4A847E", ribs=False)
        b.ellipse(cx, 79.4, 1.4, 1.4, "#D9AE52")
    # Warm sandstone prayer hall + shaded return wall
    b.two_plane_wall(52, 92, 94, 26, GROUND_Y - 92, "#EAD8BA", texture="plaster", plinth=False, seed=57)
    # Vivid turquoise-gold geometric zellige frieze strictly inside front wall
    b.rect(52, 94, 94, 7.4, "#3A7E78")
    for zx in range(58, 142, 9):
        b.poly([(zx, 95.0), (zx + 3.0, 97.7), (zx, 100.4), (zx - 3.0, 97.7)], "#E8C668", a=0.88)
    b.cornice_dentils(49, 88, 126, 4.8, "#F2E6D2", hi="#FFFBF2", shadow_col="#2C2224", step=6.5, side_split_x=146)
    b.eaves_shadow(52, 92.8, 120, 5.5)
    # Stone lower plinth course continuing under minaret base
    b.rect(28.5, 164, 17, 8, "#BFAEA0")
    b.rect(51, 164, 95, 8, "#BFAEA0")
    b.rect(146, 164, 26, 8, "#96887C")
    # Three deep recessed arched mosque portals with glowing warm arches & hanging brass lanterns
    for idx, ax in enumerate((59, 89, 119)):
        b.arch(ax - 2.0, 114, 24, 58, "#F4EBD8")
        b.arch(ax, 116, 20, 56, "#2D5258")
        b.arch(ax + 2.4, 119, 15.2, 53, grad=lin_grad(ax, 119, ax, 172, "#3A6468", "#1E3A3E"))
        b.arch(ax + 3.0, 121, 14.0, 32, grad=rad_grad(ax + 10, 134, 16, "#FFE8A4", "#E68E3E", 0.72, 0.0), is_lit=True)
        # Fine pierced-brass hanging lantern silhouette inside center & flanking arches
        lx = ax + 10.0
        for is_l in (False, True):
            b.rect(lx - 0.4, 119.2, 0.8, 6.2, "#241A18", is_lit=is_l)
            b.poly([(lx, 125.0), (lx + 2.6, 128.4), (lx, 131.8), (lx - 2.6, 128.4)], "#FFEEA8" if is_l else "#D9AE54", is_lit=is_l)
            b.rect(lx - 2.4, 128.0, 4.8, 0.8, "#38241E", is_lit=is_l)
        # Double cedar doors inside center arch
        if idx == 1:
            b.rect(ax + 3.6, 144, 12.8, 25, "#5A3828")
            b.rect(ax + 9.6, 144, 0.9, 25, "#2E1C16")
    # Shaded return wall arched stained-glass lancet
    b.arch(154, 116, 11, 24, "#28343A", a=0.58)
    b.arch(155, 117.2, 9, 21.6, "#34585C")
    b.arch(155.8, 118.0, 7.4, 20.0, "#F4CE82", a=0.64, is_lit=True)
    for is_l in (False, True):
        b.rect(155, 127.6, 9, 0.9, "#243A3E", is_lit=is_l)
    # Anchored slender emerald courtyard cypress on far right
    b.rect(176.8, 158, 2.4, 14, "#3A2C26")
    b.path("M178.0,126.0Q172.0,145.0,174.2,160.0L181.8,160.0Q184.0,145.0,178.0,126.0Z", "#2E523A")
    b.path("M178.0,128.0Q174.4,144.0,175.8,158.0L178.6,158.0Q178.4,144.0,178.0,128.0Z", "#528256", a=0.72)
    return b.to_dict()


def _heritage_synagogue() -> dict[str, Any]:
    b = BuildingCanvas("heritage_synagogue", "Synagogue", "sacred", ["urban", "suburban"], "global", "library")
    # Warm Jerusalem-limestone gabled roof pediment w/ carved stone coping
    b.poly([(36, 74), (88, 44), (140, 74)], grad=lin_grad(36, 44, 140, 74, "#F2E4C8", "#CFC0A2"))
    b.poly([(33, 75.4), (88, 42.4), (143, 75.4), (140, 77.2), (88, 46.2), (36, 77.2)], "#FAF4E6")
    # Shaded sloped side roof plane behind gable
    b.poly([(88, 44), (114, 44), (162, 74), (140, 74)], shade("#8C7D6C", 0.34))
    # Subtle carved twin stone Tablets accent perched at gable peak
    b.arch(83.2, 54.0, 4.4, 7.6, "#C8A458")
    b.arch(88.4, 54.0, 4.4, 7.6, "#C8A458")
    # Jerusalem-limestone ashlar facade + shaded return wall
    b.two_plane_wall(40, 74, 96, 26, GROUND_Y - 74, "#EAD8B8", texture="stone", plinth=False, seed=59)
    b.cornice_dentils(36, 72, 130, 4.6, "#F4E8D2", hi="#FFFBF2", shadow_col="#2C2224", step=6.5, side_split_x=136)
    b.eaves_shadow(40, 76.6, 122, 5.5)
    # Corner fluted stone pilasters
    for px in (40.0, 131.6):
        b.rect(px, 76, 4.4, 86, "#F2E4CC")
        b.rect(px + 1.4, 78, 0.9, 82, "#B8A68C", a=0.45)
    # Stone lower base plinth course
    b.rect(39, 162, 97, 10, "#BFAEA0")
    b.rect(136, 162, 26, 10, "#96887C")
    b.rect(38, 161, 125, 2.0, "#F4EBD8", a=0.72)
    # Luminous circular cobalt-and-gold stained-glass rosette window w/ hollow 6-point star!
    b.glow_halo(88, 97, 22.0, "#FFE8A4", "#4F7CA8", 0.44)
    b.ellipse(88, 97, 14.4, 14.4, "#5A4D62")
    b.ellipse(88, 97, 12.0, 12.0, "#3D6A96")
    b.ellipse(88, 97, 12.0, 12.0, grad=rad_grad(88, 97, 12.2, "#FFF4C0", "#E89C42", 0.92, 0.72), is_lit=True)
    # Razor-sharp hollow six-point geometric lattice star redrawn on BOTH day & Blue Hour!
    r_st = 9.0
    t1 = [(88 + r_st * math.cos(math.radians(a)), 97 + r_st * math.sin(math.radians(a))) for a in (-90, 30, 150)]
    t2 = [(88 + r_st * math.cos(math.radians(a)), 97 + r_st * math.sin(math.radians(a))) for a in (90, 210, 330)]
    for is_l in (False, True):
        sc = "#FAF2DC" if not is_l else "#3A2C2A"
        for tri in (t1, t2):
            for i in range(3):
                p0, p1 = tri[i], tri[(i + 1) % 3]
                b.beam(p0[0], p0[1], p1[0], p1[1], 1.15, sc, a=0.90, is_lit=is_l)
    # Flanking narrow stained-glass arched lancet windows
    for lx in (48, 118):
        b.cutout_window(
            lx, 96, 10, 24, arched=True, mullions=False, day_tint="#3E6284",
            lintel_col="#F4E8D2", sill_col="#F4E8D2",
            interior=lambda c, x, y, w, h, l: [
                c.rect(x + w * 0.5 - 0.45, y + 1.4, 0.9, h - 2.0, "#3B2E2C", a=0.86, is_lit=l),
                c.rect(x + 0.6, y + h * 0.52, w - 1.2, 0.9, "#3B2E2C", a=0.82, is_lit=l),
            ],
        )
    # Carved twin-arched cedar entry portal with glowing semicircular fanlight transoms
    for dx in (60, 92):
        b.arch(dx - 1.8, 120, 27.6, 52, "#F2E4CC")
        b.arch(dx, 122, 24, 50, "#3D261D")
        b.arch(dx + 1.8, 124, 20.4, 10.6, grad=lin_grad(dx, 124, dx, 134, "#466276", "#6A8696"))
        b.arch(dx + 1.8, 124, 20.4, 10.6, grad=lin_grad(dx, 124, dx, 134, "#FFF2C0", "#E89B42"), a=0.90, is_lit=True)
        for is_l in (False, True):
            b.beam(dx + 12, 134.2, dx + 3.2, 128.0, 0.85, "#F2E4CC", is_lit=is_l)
            b.beam(dx + 12, 134.2, dx + 12, 124.4, 0.85, "#F2E4CC", is_lit=is_l)
            b.beam(dx + 12, 134.2, dx + 20.8, 128.0, 0.85, "#F2E4CC", is_lit=is_l)
            b.rect(dx + 1.2, 134.2, 21.6, 1.8, "#F2E4CC", is_lit=is_l)
        b.rect(dx + 2.0, 136.0, 20.0, 32.4, "#684430")
        b.rect(dx + 4.0, 139.0, 16.0, 12.0, "#4F3224", rx=0.5)
        b.rect(dx + 4.0, 154.0, 16.0, 11.0, "#4F3224", rx=0.5)
        b.ellipse(dx + 18.0, 152.0, 1.1, 1.1, "#E6BE64")
    # Limestone front steps
    b.rect(56, 168.4, 64, 3.6, "#E8DAC2", rx=0.5)
    b.brass_sconce(88, 124, 3.4)
    # Shaded return wall arched stained-glass lancet
    b.arch(143, 112, 11, 26, "#2A2C34", a=0.56)
    b.arch(144, 113.2, 9, 23.6, "#365672")
    b.arch(144.8, 114.0, 7.4, 22.0, "#F4CE82", a=0.62, is_lit=True)
    for is_l in (False, True):
        b.rect(144, 124.6, 9, 0.9, "#DCD2C2", is_lit=is_l)
    # Anchored Mediterranean olive trees flanking outer corners
    for tx in (25, 174):
        b.rect(tx - 1.4, 152, 2.8, 20, "#4B382C")
        b.foliage(tx, 146, 11, 10, "#385640", "#5C825A", "#9EB88C", seed=tx)
    return b.to_dict()


def _hindu_mandir() -> dict[str, Any]:
    b = BuildingCanvas("hindu_mandir", "Mandir", "sacred", ["rural", "urban", "suburban"], "IN", "park")
    # Graceful Nagara parabolic carved sandstone shikhara main spire (exact Bezier edge helper)
    def _shik_x(y: float) -> tuple[float, float]:
        # Solve quadratic Bezier y(t) for Q(118, 74, 40) -> t in [0, 1] bottom-to-top
        # y = 118*(1-t)^2 + 2*74*(1-t)*t + 40*t^2 = 118 - 88*t + 10*t^2
        a_c, b_c, c_c = 10.0, -88.0, 118.0 - y
        disc = max(0.0, b_c * b_c - 4.0 * a_c * c_c)
        t = (-b_c - math.sqrt(disc)) / (2.0 * a_c)
        lx = 66.0 * (1 - t) ** 2 + 2 * 70.0 * (1 - t) * t + 85.0 * t ** 2
        return lx, 194.0 - lx

    b.path("M66,118Q70,74,85,40L109,40Q124,74,128,118Z", grad=lin_grad(66, 40, 128, 118, "#E8A870", "#AA6840"))
    # Central projecting bhadra relief spine giving authentic Nagara depth
    b.path("M85,118Q87,74,92,40L102,40Q107,74,109,118Z", grad=lin_grad(85, 40, 109, 118, "#F2BA84", "#C47C4E"), a=0.72)
    # Curved vertical stone flutes following parabolic shikhara contour
    for u in (0.16, 0.34, 0.50, 0.66, 0.84):
        for idx in range(6):
            y0, y1 = 117.0 - idx * 12.6, 117.0 - (idx + 1) * 12.6
            l0, r0 = _shik_x(y0)
            l1, r1 = _shik_x(y1)
            b.beam(l0 + (r0 - l0) * u, y0, l1 + (r1 - l1) * u, y1, 1.5, "#FCE0BA" if u < 0.5 else "#8E4E2E", a=0.42)
    # Horizontal carved bhumi cornice strata matched edge-to-edge to spire profile
    for sy in (52.0, 64.0, 76.0, 88.0, 100.0, 111.0):
        lx, rx = _shik_x(sy)
        b.rect(lx - 1.1, sy, (rx - lx) + 2.2, 2.4, "#8F5232", a=0.58, rx=0.6)
        b.rect(lx - 1.1, sy - 1.2, (rx - lx) + 2.2, 1.3, "#FBE0B8", a=0.68, rx=0.5)
    # Flanking subsidiary urushringa miniature turret spires with carved tier notches
    for side in (-1.0, 1.0):
        ux = 97.0 + side * 26.8
        col = "#DE9B64" if side < 0 else "#AE6D44"
        b.path(f"M{ux - 9.0:.1f},118.0Q{ux - 7.4:.1f},92.0,{ux:.1f},73.0Q{ux + 7.4:.1f},92.0,{ux + 9.0:.1f},118.0Z", col)
        b.path(f"M{ux - 9.0:.1f},118.0Q{ux - 7.4:.1f},92.0,{ux:.1f},73.0L{ux:.1f},118.0Z", "#F2BE8A", a=0.35 if side < 0 else 0.14)
        for ty, tw in ((86.0, 10.6), (97.0, 14.0), (108.0, 16.4)):
            b.rect(ux - tw * 0.5, ty, tw, 1.5, "#8C5030", a=0.50, rx=0.4)
            b.rect(ux - tw * 0.5, ty - 0.9, tw, 0.9, "#F6D4A8", a=0.52)
        b.ellipse(ux, 71.5, 4.6, 2.3, "#D9AE52")
        b.ellipse(ux, 67.9, 1.7, 2.3, "#E8C468")
    # Ribbed stone amalaka crown disc, golden kalasha finial & fluttering saffron dhwaja pennant
    b.ellipse(97.0, 38.0, 13.0, 5.4, "#D9AE52")
    for rx in (-8.0, -4.0, 0.0, 4.0, 8.0):
        b.rect(97.0 + rx - 0.6, 33.4, 1.2, 9.2, "#926624", a=0.48)
    b.ellipse(97.0, 30.8, 3.6, 3.8, "#E8C468")
    b.rect(96.0, 11.5, 2.0, 19.5, "#B88438")
    b.path("M98.0,12.6Q109.5,10.2,120.0,16.8Q109.0,20.4,98.0,23.2Z", "#E87234")
    b.path("M98.0,12.6Q107.0,11.6,115.0,15.6L98.0,17.0Z", "#F89A54", a=0.42)
    # Mandapa pillared sandstone sanctum pavilion & raised carved jagati plinth
    b.two_plane_wall(40, 118, 98, 24, GROUND_Y - 118, "#E2B284", texture="stone", plinth=False, seed=61)
    # Projecting carved chhajja eave molding trimmed cleanly to wall + drop shadow
    b.cornice_dentils(37, 115, 128, 4.8, "#C98E5C", hi="#F2C89C", shadow_col="#3B2420", step=6.4, side_split_x=138)
    b.eaves_shadow(40, 119.8, 122, 5.2)
    # Carved stepped stone pillars framing mandapa porch
    for cx in (46, 68, 108, 128):
        b.rect(cx, 122, 6.8, 40, grad=lin_grad(cx, 122, cx + 6.8, 122, "#F2C89C", "#A86E48"))
        b.rect(cx + 1.4, 125.2, 1.0, 34.0, "#FCE2C0", a=0.38)
        b.rect(cx - 1.2, 122, 9.2, 3.2, "#E8BA8C", rx=0.5)
        b.rect(cx - 1.2, 159.4, 9.2, 3.0, "#C98E5C", rx=0.5)
    # Deep recessed sanctum doorway glowing warm golden oil-lamp (diya) radiance!
    b.arch(79, 125, 24, 38, "#4B2620")
    b.glow_halo(91, 146, 19.0, "#FFE8A4", "#E88238", 0.54)
    b.arch(82, 129, 18, 34, grad=lin_grad(82, 129, 82, 163, "#5E2E26", "#D9823C"))
    b.arch(83.2, 131, 15.6, 32, grad=lin_grad(83, 131, 83, 163, "#FFE8A0", "#F0983A"), a=0.82, is_lit=True)
    # Warm diya glow spill across top ceremonial step in Blue Hour
    b.ellipse(91.0, 164.2, 13.0, 2.8, "#FFD884", a=0.32, is_lit=True)
    # Pair of glowing oil-lamp flames & hanging brass temple bell inside sanctum doorway
    for is_l in (False, True):
        b.rect(90.5, 128.4, 1.0, 6.2, "#38201B", is_lit=is_l)
        b.poly([(88.2, 137.8), (90.0, 134.0), (92.0, 134.0), (93.8, 137.8)], "#D9AE54" if not is_l else "#4E3022", is_lit=is_l)
    for dx_l in (86.4, 95.6):
        b.ellipse(dx_l, 161.2, 1.8, 0.9, "#6E3824")
        b.ellipse(dx_l, 159.4, 0.9, 1.7, "#FFF4C2", a=0.95, is_lit=True)
    # Festive orange & saffron marigold toran garland on dark-green mango-leaf cord
    b.path("M75,123.6Q91,128.8,107,123.6L107,125.0Q91,130.0,75,125.0Z", "#3B6238")
    for mx, my in ((76, 124.2), (81, 126.0), (86, 127.0), (91, 127.4), (96, 127.0), (101, 126.0), (106, 124.2)):
        b.ellipse(mx, my, 2.1, 1.9, "#F4A638" if int(mx) % 2 == 0 else "#E86C34")
    # Shaded right return wall carved blind-arch niche
    b.arch(144, 130, 12, 22, "#7C5642", a=0.58)
    b.arch(146, 133, 8, 19, "#4E342A", a=0.65)
    # Raised granite jagati terrace plinth & central ceremonial stone steps
    b.rect(36, 162, 102, 10, "#B89A7E")
    b.rect(138, 162, 26, 10, "#947A64")
    b.rect(76, 162, 30, 10, "#DCC2A6")
    for sy in (165.4, 168.6):
        b.rect(76, sy, 30, 1.1, "#8A7058", a=0.52)
    # Anchored marigold terracotta planter flanking left steps
    b.potted_plant(27.5, GROUND_Y, pot_w=12.6, pot_h=11.0, pot_col="#BE6040", deep_col="#3B603A", mid_col="#608E52", lit_col="#9EC478", blossom="#F4A838", seed=46)
    return b.to_dict()
