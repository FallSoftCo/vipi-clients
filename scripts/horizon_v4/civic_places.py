"""Civic Places (#37–#41) for Horizon v4.5+ (lineless Monument Valley x Ghibli)."""

from __future__ import annotations

import math
from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_civic_places() -> list[dict[str, Any]]:
    return [
        _neighborhood_school(),
        _university_hall(),
        _town_hall(),
        _community_hospital(),
        _post_office(),
    ]


def _clock_hands_lit(b: BuildingCanvas, cx: float, cy: float, r: float) -> None:
    """Redraws crisp dark clock hands & hour ticks on Blue Hour so clock_dial never washes out."""
    for i in range(12):
        ang = i * (math.pi / 6.0)
        tr = 0.85 if i % 3 == 0 else 0.45
        b.ellipse(cx + math.cos(ang) * r * 0.78, cy + math.sin(ang) * r * 0.78, tr, tr, "#322422", is_lit=True)
    b.poly([(cx - 0.6, cy + 0.6), (cx + 0.6, cy - 0.6), (cx - r * 0.46, cy - r * 0.30), (cx - r * 0.50, cy - r * 0.18)], "#322422", is_lit=True)
    b.poly([(cx - 0.6, cy - 0.6), (cx + 0.6, cy + 0.6), (cx + r * 0.60, cy - r * 0.34), (cx + r * 0.54, cy - r * 0.42)], "#322422", is_lit=True)


def _school_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    if is_lit:
        b.pendant_lamp(x + w * 0.5, y + 2.4, h * 0.22, "#322220", is_lit=True)
    b.rect(x + 0.6, y + h * 0.52, w - 1.2, 1.1, "#F4EFE6", a=0.90, is_lit=is_lit)
    b.rect(x + w * 0.5 - 0.45, y + 1.4, 0.9, h - 2.0, "#F4EFE6", a=0.86, is_lit=is_lit)


def _neighborhood_school() -> dict[str, Any]:
    b = BuildingCanvas("neighborhood_school", "School", "civic", ["suburban", "rural"], "global", "library")
    # Brick rooftop chimney with terracotta flue pot & curling woodsmoke
    b.roof_chimney(124, 34, 10, 22, "#9A4A3E", with_steam=True)
    # Classic pitched Welsh-slate roof with slope-clipped shingle courses
    b.poly([(20, 82), (92, 44), (168, 82)], grad=lin_grad(20, 44, 168, 82, "#546070", "#343D4B"))
    b.poly([(92, 44), (168, 82), (176, 82), (108, 44)], shade("#2C3442", 0.34))
    b.tile_roof_courses(92, 92, 44, 20, 168, 82, "#465060", rows=3)
    # Sculpted louvered ivory bell cupola housing brass school bell & finial spire
    b.rect(78, 43, 28, 7, "#E8DFD2", rx=0.8)
    b.rect(80, 26, 24, 18, "#F6F0E4", rx=1.0)
    b.arch(85.5, 29.5, 13, 14, "#3A4656")
    b.arch(87.0, 31.0, 10, 12.5, "#FFE498", a=0.55, is_lit=True)
    # Hanging brass school bell silhouetted inside cupola arch
    for is_l in (False, True):
        b.ellipse(92, 37.5, 3.6, 4.0, "#D9AE54" if not is_l else "#5E4322", is_lit=is_l)
        b.rect(91.4, 30.8, 1.2, 4.2, "#4E3A26", is_lit=is_l)
    b.poly([(75, 27), (92, 11), (109, 27)], grad=lin_grad(75, 11, 109, 27, "#586476", "#323A48"))
    b.rect(91.2, 5.5, 1.6, 6.5, "#C89B4C")
    b.ellipse(92.0, 5.0, 1.8, 1.8, "#E8C66A")
    # Warm red-brick Georgian schoolhouse body + shaded side return wall
    b.two_plane_wall(28, 82, 114, 30, GROUND_Y - 82, "#B8594A", texture="brick", plinth=False, seed=41)
    # Crisp ivory dentil cornice & corner quoin blocks
    b.cornice_dentils(24, 79, 152, 5.0, "#F2EAE0", hi="#FFFFFF", shadow_col="#2C1C22", step=6.5, side_split_x=142)
    b.eaves_shadow(28, 84, 144, 6)
    for qy in range(89, 160, 12):
        qw = 4.6 if (qy // 12) % 2 == 0 else 3.2
        b.rect(27.5, qy, qw, 6.0, "#EFE6DA", a=0.78, rx=0.4)
    # Stone water-table plinth course
    b.rect(27, 162, 115, 10, "#C4B4A2")
    b.rect(142, 162, 30, 10, shade("#A69686", 0.30))
    b.rect(26, 161, 147, 2.0, "#EFE6D8", a=0.72)
    # Central projecting cream entrance gable with razor-sharp clock dial (Blue-Hour safe!)
    b.poly([(69, 82), (92, 60), (115, 82)], "#F2EAE0")
    b.poly([(67, 82.8), (92, 58.6), (117, 82.8), (114.6, 84.4), (92, 62.0), (69.4, 84.4)], "#FAF4EC")
    b.rect(72, 82, 40, GROUND_Y - 82, "#F0E4D4")
    b.rect(72, 82, 2.4, GROUND_Y - 82, "#FAF4EC", a=0.65)
    b.glow_halo(92, 88, 16, "#FFF2C2", "#E8A242", 0.38)
    b.clock_dial(92, 88, 8.8)
    _clock_hands_lit(b, 92, 88, 8.8)
    # Tall sunlit arched 6-over-6 classroom windows
    for wx in (38, 54, 120):
        for wy in (95, 129):
            b.cutout_window(
                wx, wy, 12, 24, arched=True, mullions=False, day_tint="#445C6C",
                lintel_col="#EFE6D8", sill_col="#EFE6D8", frame_col="#F4EFE6",
                interior=_school_interior,
            )
    # Recessed shaded side return windows for 3D depth
    for rwy in (96, 130):
        b.arch(151, rwy, 11, 22, "#2A2028", a=0.52)
        b.arch(152, rwy + 1.2, 9, 19.6, "#344656")
        b.arch(152.8, rwy + 2.0, 7.4, 18.0, "#F4CE82", a=0.62, is_lit=True)
        for is_l in (False, True):
            b.rect(152, rwy + 10.6, 9, 1.0, "#DDD4C8", is_lit=is_l)
        b.rect(150.2, rwy + 20.6, 12.6, 1.8, "#DDD4C8", rx=0.4)
    # Deep recessed oak double entrance doors with glowing fanlight transom
    b.arch(79, 118, 26, 54, "#E2D4C0")
    b.arch(81.5, 120.5, 21, 51.5, "#3E261E")
    b.arch(83.0, 122.0, 18, 10.6, grad=lin_grad(83, 122, 83, 133, "#466276", "#6A8696"))
    b.arch(83.0, 122.0, 18, 10.6, grad=lin_grad(83, 122, 83, 133, "#FFF2C0", "#E89B42"), a=0.92, is_lit=True)
    for is_l in (False, True):
        b.beam(92, 132.2, 84, 126, 0.9, "#EFE6D8", is_lit=is_l)
        b.beam(92, 132.2, 92, 122.4, 0.9, "#EFE6D8", is_lit=is_l)
        b.beam(92, 132.2, 100, 126, 0.9, "#EFE6D8", is_lit=is_l)
        b.rect(82, 132.2, 20, 1.8, "#EFE6D8", is_lit=is_l)
    for dx in (83.2, 92.6):
        b.rect(dx, 134, 8.2, 31, "#623C2D")
        b.rect(dx + 1.2, 137, 5.8, 11, "#4A2C22", rx=0.4)
        b.rect(dx + 1.2, 151, 5.8, 11, "#4A2C22", rx=0.4)
    b.ellipse(90.4, 148, 1.0, 1.0, "#E6BF64")
    b.ellipse(93.6, 148, 1.0, 1.0, "#E6BF64")
    # Sandstone entrance steps
    b.rect(74, 165, 36, 3.6, "#E2D6C6", rx=0.5)
    b.rect(71, 168.6, 42, 3.4, "#D2C4B2", rx=0.5)
    b.brass_sconce(76, 126, 3.0)
    b.brass_sconce(108, 126, 3.0)
    # Rooted crimson autumn maple tree on left lawn
    b.rect(16.6, 148, 3.0, 24, "#4A342A")
    b.foliage(18, 143, 13, 12, "#8C3C36", "#BC5A44", "#E68E62", seed=41)
    # Grounded shrub on right corner
    b.foliage(172, 163, 9, 8, "#34543E", "#567F52", "#8FB678", seed=44)
    return b.to_dict()


def _university_hall() -> dict[str, Any]:
    b = BuildingCanvas("university_hall", "University", "civic", ["urban", "suburban"], "global", "library")
    # Steep Collegiate Gothic Welsh-slate roof with slope-clipped courses & flanking corner spirelets
    b.poly([(22, 74), (92, 32), (160, 74)], grad=lin_grad(22, 32, 160, 74, "#546072", "#323A4A"))
    b.poly([(92, 32), (160, 74), (176, 74), (114, 32)], shade("#2A3240", 0.34))
    b.tile_roof_courses(92, 92, 32, 22, 160, 74, "#444E60", rows=3)
    for sx in (34, 148):
        b.rect(sx - 4.2, 64, 8.4, 10, "#DFD6C4")
        b.poly([(sx - 5.6, 64), (sx, 43), (sx + 5.6, 64)], grad=lin_grad(sx - 5.6, 43, sx + 5.6, 64, "#505B6C", "#2C3442"))
        b.ellipse(sx, 42.4, 1.5, 1.5, "#C9A252")
    # Warm Cotswold/Oxford limestone ashlar facade + shaded side return wall
    b.two_plane_wall(30, 74, 112, 30, GROUND_Y - 74, "#D6CEBC", texture="stone", plinth=False, seed=43)
    b.cornice_dentils(27, 71, 148, 4.8, "#E8DFCE", hi="#FAF4E8", shadow_col="#2C2224", step=6.5, side_split_x=142)
    b.eaves_shadow(30, 75.5, 142, 6)
    # Limestone ashlar base plinth
    b.rect(29, 162, 113, 10, "#B2A898")
    b.rect(142, 162, 30, 10, "#8A8276")
    b.rect(28, 161, 145, 2.0, "#EFE6D8", a=0.72)
    # Subtle stepped vertical Gothic buttresses framing center bay
    for bx in (70.0, 110.0):
        b.rect(bx, 74, 4.2, 88, "#C6BDA9")
        b.rect(bx, 74, 1.2, 88, "#F2EAE0", a=0.45)
    # Central projecting limestone clock gable with carved coping & razor-sharp Blue-Hour clock
    b.poly([(70, 74), (92, 46), (114, 74)], "#E8DFCC")
    b.poly([(68, 74.8), (92, 44.4), (116, 74.8), (113.4, 76.2), (92, 48.0), (70.6, 76.2)], "#F8F2E6")
    b.rect(74, 74, 36, GROUND_Y - 74, "#DED6C2")
    b.ellipse(92, 44.4, 2.0, 2.4, "#C9A252")
    b.glow_halo(92, 67, 15, "#FFF2C2", "#E8A242", 0.40)
    b.clock_dial(92, 67, 8.2)
    _clock_hands_lit(b, 92, 67, 8.2)
    # Tall leaded Collegiate Gothic lancet library windows (clear of ivy!)
    for wy in (89, 123):
        for wx in (38, 54, 120):
            b.cutout_window(
                wx, wy, 12, 24, arched=True, mullions=False, day_tint="#3E5466",
                lintel_col="#EAE2D2", sill_col="#E4DAC6",
                interior=lambda c, x, y, w, h, l: [
                    c.pendant_lamp(x + w * 0.5, y + 2.2, h * 0.22, "#2E2222", is_lit=True) if l else None,
                    c.rect(x + w * 0.5 - 0.45, y + 1.2, 0.9, h - 1.8, "#3B2E2A", a=0.88, is_lit=l),
                    c.rect(x + 0.6, y + h * 0.52, w - 1.2, 1.0, "#3B2E2A", a=0.86, is_lit=l),
                ],
            )
    # Shaded side return Gothic lancet windows
    for rwy in (90, 124):
        b.arch(151, rwy, 11, 22, "#2A2428", a=0.52)
        b.arch(152, rwy + 1.2, 9, 19.6, "#344656")
        b.arch(152.8, rwy + 2.0, 7.4, 18.0, "#F4CE82", a=0.60, is_lit=True)
        for is_l in (False, True):
            b.rect(152, rwy + 10.6, 9, 1.0, "#CFC6B6", is_lit=is_l)
        b.rect(150.2, rwy + 20.6, 12.6, 1.8, "#CFC6B6", rx=0.4)
    # Deep recessed arched Gothic quad portal with studded oak doors & hanging lantern
    b.arch(78, 116, 28, 56, "#4A3E38")
    b.arch(81, 119, 22, 53, "#2A1F1D")
    b.rect(82.5, 130, 19, 39, "#5E3C2B")
    b.rect(91.4, 130, 1.2, 39, "#2E1C16")
    for dx in (84.4, 93.8):
        b.rect(dx, 134, 5.8, 13, "#4A2E22", rx=0.4)
        b.rect(dx, 151, 5.8, 13, "#4A2E22", rx=0.4)
    # Glowing archway fanlight transom & hanging wrought-iron lantern
    b.arch(83.2, 121.0, 17.6, 9.2, grad=lin_grad(83, 121, 83, 130, "#465C6E", "#6E8696"))
    b.arch(83.2, 121.0, 17.6, 9.2, grad=lin_grad(83, 121, 83, 130, "#FFF2C0", "#E89B42"), a=0.90, is_lit=True)
    for is_l in (False, True):
        b.rect(91.5, 121.2, 1.0, 8.8, "#3B2822", is_lit=is_l)
        b.rect(82, 129.8, 20, 1.6, "#4A342A", is_lit=is_l)
    b.rect(75, 168.4, 34, 3.6, "#DFD6C6", rx=0.5)
    # Grounded manicured boxwood shrubs anchored solidly to stone curb beds
    b.rect(24.6, 162, 2.8, 10, "#4A342A")
    b.foliage(26, 161, 10, 10, "#2E4E38", "#4F784E", "#88B074", seed=43)
    b.rect(139.8, 165, 2.4, 7, "#4A342A")
    b.foliage(141, 164, 8.2, 7.8, "#2E4E38", "#4F784E", "#88B074", seed=46)
    b.brass_sconce(75, 128, 3.0)
    b.brass_sconce(109, 128, 3.0)
    return b.to_dict()


def _town_hall() -> dict[str, Any]:
    b = BuildingCanvas("town_hall", "Town Hall", "civic", ["suburban", "urban"], "global", "office")
    # Ribbed verdigris-copper classical dome on colonnaded drum arcade
    b.rect(68, 54, 52, 16, "#DFD2BA")
    for dx in (73, 81, 89, 97, 105, 113):
        b.arch(dx, 56.6, 4.4, 9.6, "#3C464E")
        b.arch(dx + 0.6, 57.4, 3.2, 8.2, "#FFE6A0", a=0.72, is_lit=True)
    b.rect(66, 52, 56, 3.0, "#EFE2CA", rx=0.6)
    b.dome(94, 52.0, 23.0, 20.0, "#5E8B80", ribs=True)
    # Lantern cupola, finial mast & fluttering crimson civic pennant
    b.rect(89.5, 29.0, 9.0, 4.8, "#EFE2CA", rx=0.5)
    b.dome(94, 29.0, 5.2, 3.8, "#4E786E", ribs=False)
    b.rect(93.0, 14.0, 2.0, 12.0, "#C9A252")
    b.path("M95.0,15.0Q103.5,12.5,112.0,18.2Q103.5,21.0,95.0,22.4Z", "#C84E42")
    # Warm honey-sandstone neoclassical civic facade + shaded return wall
    b.two_plane_wall(28, 82, 114, 28, GROUND_Y - 82, "#DFC69E", texture="stone", plinth=False, seed=45)
    b.cornice_dentils(24, 79, 148, 5.0, "#EFE2CA", hi="#FFF9EE", shadow_col="#2C201E", step=6.5, side_split_x=142)
    b.eaves_shadow(28, 84, 142, 6)
    # Deeply recessed dark portico shadow niche behind columns (glow strictly in side bays!)
    b.rect(52, 86, 84, 66, "#5C473C")
    for gx in (58.0, 111.0):
        b.rect(gx, 88.0, 14.0, 62.0, grad=lin_grad(gx, 88, gx, 150, "#D48E48", "#FFE6A2", 0.22, 0.56), is_lit=True)
    # Deep recessed arched double oak civic doors centered cleanly between inner columns
    b.arch(81, 114, 26, 38, "#3B2822")
    b.rect(83, 125, 22, 27, "#5C3A2B")
    b.rect(93.4, 125, 1.2, 27, "#2E1C16")
    b.arch(83.6, 116.4, 20.8, 9.0, grad=lin_grad(83, 116, 83, 125, "#FFF2C0", "#E89B42"), a=0.88, is_lit=True)
    for is_l in (False, True):
        b.beam(94, 125.0, 85, 119.5, 0.9, "#EFE2CA", is_lit=is_l)
        b.beam(94, 125.0, 94, 116.6, 0.9, "#EFE2CA", is_lit=is_l)
        b.beam(94, 125.0, 103, 119.5, 0.9, "#EFE2CA", is_lit=is_l)
        b.rect(82, 124.8, 24, 1.8, "#3B2822", is_lit=is_l)
    # 4 tapered fluted Ionic portico columns (symmetric around center doorway x=94!)
    for cx in (54.0, 76.0, 108.0, 130.0):
        b.poly([(cx - 3.6, 152.0), (cx + 3.6, 152.0), (cx + 2.9, 86.0), (cx - 2.9, 86.0)],
               grad=lin_grad(cx - 3.6, 86, cx + 3.6, 152, "#FAF2E2", "#C4AC88"))
        b.rect(cx - 1.0, 88, 0.8, 62, "#8F7A60", a=0.28)
        b.rect(cx - 4.6, 84.0, 9.2, 2.4, "#FAF2E4", rx=0.4)
        b.rect(cx - 4.4, 150.0, 8.8, 2.4, "#DFCEB4", rx=0.4)
    # Sculpted classical triangular pediment with recessed tympanum & gilded civic wreath
    b.poly([(43, 84), (94, 59), (145, 84)], grad=lin_grad(43, 59, 145, 84, "#FAF2E4", "#CBB898"))
    b.poly([(52, 82), (94, 63), (136, 82)], "#9E8970")
    b.ellipse(94, 75.0, 4.6, 4.6, "#D9B258")
    b.ellipse(94, 75.0, 2.6, 2.6, "#8F7A60")
    # Flanking arched wing windows & shaded side return arched window
    for wx in (34, 130):
        if wx == 34:
            b.cutout_window(wx, 102, 12, 26, arched=True, lintel_col="#EFE2CA", sill_col="#EFE2CA")
        else:
            b.arch(151, 102, 11, 24, "#2B2226", a=0.52)
            b.arch(152, 103.2, 9, 21.6, "#344656")
            b.arch(152.8, 104.0, 7.4, 20.0, "#F4CE82", a=0.60, is_lit=True)
            for is_l in (False, True):
                b.rect(152, 113.6, 9, 1.0, "#CFC0A8", is_lit=is_l)
            b.rect(150.2, 124.2, 12.6, 1.8, "#CFC0A8", rx=0.4)
    # Broad marble civic grand staircase & flanking stone cheek pedestals
    b.rect(28, 152, 114, 20, "#C4AE8E")
    b.rect(142, 152, 28, 20, "#9E8A72")
    for st in range(4):
        sy = 152.0 + st * 5.0
        b.rect(48.0 - st * 3.0, sy, 92.0 + st * 6.0, 4.2, "#EFE4D0" if st % 2 == 0 else "#DFD0B8", rx=0.4)
        b.rect(48.0 - st * 3.0, sy, 92.0 + st * 6.0, 1.0, "#FFF9EE", a=0.65)
    # Pair of bronze globe civic entrance lamp pedestals flanking grand stairs
    for lx in (44, 144):
        b.rect(lx - 3.6, 156, 7.2, 16, "#BFA98A", rx=0.5)
        b.rect(lx - 4.2, 154.5, 8.4, 2.2, "#E4D4BA", rx=0.4)
        b.rect(lx - 1.0, 148.5, 2.0, 6.2, "#2C262A")
        b.glow_halo(lx, 145.6, 14, "#FFE6A4", "#E88E38", 0.50)
        b.ellipse(lx, 145.6, 3.4, 3.4, "#FFF2C8")
        b.ellipse(lx, 145.6, 3.4, 3.4, "#FFF7D8", a=0.90, is_lit=True)
    return b.to_dict()


def _community_hospital() -> dict[str, Any]:
    b = BuildingCanvas("community_hospital", "Hospital", "civic", ["urban", "suburban"], "global", "office")
    # Rooftop glass healing solarium penthouse cleanly seated above sage-teal parapet
    b.rect(48, 33, 72, 18, "#4E6868", rx=1.2)
    b.rect(50, 35, 68, 14, grad=lin_grad(50, 35, 50, 49, "#92BEC2", "#5C8E92"))
    b.rect(50, 35, 68, 14, grad=lin_grad(50, 35, 50, 49, "#FFF2C4", "#EBA248"), a=0.72, is_lit=True)
    for is_l in (False, True):
        for mx in (67, 84, 101):
            b.rect(mx, 35, 1.4, 14, "#3A4E50", is_lit=is_l)
    b.rect(46, 31, 76, 3.2, "#5E8C8A", rx=0.8)
    for tx in (36, 130):
        b.rect(tx - 1.0, 46, 2.0, 6, "#4A362C")
        b.foliage(tx, 43.5, 7.0, 5.5, "#345A46", "#56865C", "#8EBA80", seed=tx)
    # Calm warm chalk-limestone facade + shaded side return wall
    b.two_plane_wall(26, 54, 116, 30, GROUND_Y - 54, "#EFEAE0", texture="plaster", plinth=False, seed=47)
    # Sage-teal overhanging parapet cornice & warm terracotta architectural stringcourses
    b.cornice_dentils(23, 50, 150, 5.6, "#5C8C8A", hi="#86B4B0", shadow_col="#2A3236", step=7.0, side_split_x=142)
    b.eaves_shadow(26, 55.6, 144, 6)
    b.rect(26, 86, 116, 2.0, "#D8A88C", a=0.65)
    b.rect(26, 112, 116, 2.0, "#D8A88C", a=0.65)
    # Stone lower ground-floor plinth course
    b.rect(25, 162, 117, 10, "#B8B0A4")
    b.rect(142, 162, 30, 10, "#908A80")
    b.rect(24, 161, 149, 2.0, "#F2ECE2", a=0.72)
    # Sculpted coral-red emblem medallion framed in warm brushed-brass bezel
    b.glow_halo(84, 71, 20, "#FFF0D0", "#D9564E", 0.34)
    b.ellipse(84, 71, 13.8, 13.8, "#C9A254")
    b.ellipse(84, 71, 11.8, 11.8, "#FFFFFF")
    b.rect(80.8, 62.6, 6.4, 16.8, "#D45248", rx=1.0)
    b.rect(75.6, 67.8, 16.8, 6.4, "#D45248", rx=1.0)
    # Symmetric serene ward windows with interior drapes & soft amber glow
    for wy in (92, 117):
        for wx in (36, 58, 96, 118):
            b.cutout_window(
                wx, wy, 15, 17, mullions=False, day_tint="#4C6C76",
                lintel_col="#DCE4E0", sill_col="#DFE2DC", frame_col="#3E5C5E",
                interior=lambda c, x, y, w, h, l: [
                    c.poly([(x + 0.8, y + 0.8), (x + w * 0.28, y + 0.8), (x + w * 0.16, y + h * 0.88), (x + 0.8, y + h * 0.88)], "#688E8C", a=0.58, is_lit=l) if l else None,
                    c.rect(x + w * 0.5 - 0.5, y + 0.6, 1.0, h - 1.2, "#3C585A", a=0.86, is_lit=l),
                    c.rect(x + 0.6, y + h * 0.56, w - 1.2, 0.9, "#3C585A", a=0.82, is_lit=l),
                ],
            )
    # Shaded side return wall windows for 3D depth
    for rwy in (92, 117):
        b.rect(150, rwy, 13, 17, "#2E3A3E", a=0.52, rx=0.6)
        b.rect(151, rwy + 1.0, 11, 15, "#3E5660", rx=0.5)
        b.rect(151.8, rwy + 1.8, 9.4, 13.4, "#F6D48A", a=0.58, is_lit=True)
        for is_l in (False, True):
            b.rect(151, rwy + 8.6, 11, 0.9, "#CFD6D2", is_lit=is_l)
    # Welcoming cantilevered sage-teal entry canopy w/ under-brackets & double sliding doors
    b.poly([(58, 145.4), (64, 145.4), (64, 152.0)], "#3D5858")
    b.poly([(110, 145.4), (104, 145.4), (104, 152.0)], "#3D5858")
    b.rect(56, 139, 56, 6.4, "#528280", rx=1.8)
    b.rect(56, 139, 56, 1.8, "#82B2AE", a=0.65, rx=0.8)
    b.eaves_shadow(58, 145.4, 52, 5.5)
    # Recessed sliding double glass lobby atrium doors (razor-sharp mullions on Blue Hour!)
    b.rect(64, 145.4, 40, 26.6, "#344E52")
    b.rect(66, 147.0, 36, 25.0, "#7CA8AE")
    b.rect(66, 147.0, 36, 25.0, grad=lin_grad(66, 147, 66, 172, "#FFF4C8", "#EBA248"), a=0.86, is_lit=True)
    for is_l in (False, True):
        for mx in (75.0, 84.0, 93.0):
            b.rect(mx - 0.6, 147.0, 1.2, 25.0, "#385456", a=0.88, is_lit=is_l)
        b.rect(66, 159.0, 36, 1.0, "#385456", a=0.80, is_lit=is_l)
    # Under-canopy warm downlight halos
    for lx in (66, 84, 102):
        b.ellipse(lx, 145.0, 2.2, 1.0, "#FFF4C4", is_lit=True)
        b.glow_halo(lx, 146.5, 9.0, "#FFE8A8", "#E89638", 0.36)
    # Grounded stone planter beds with serene greenery & warm bollard path lights
    for px in (24, 134):
        b.rect(px - 10, 162, 20, 10, "#9E968C", rx=0.8)
        b.rect(px - 10.6, 161.2, 21.2, 2.0, "#DED6CA", rx=0.5)
        b.foliage(px, 158, 10.5, 8.5, "#345C46", "#588A60", "#92BC86", blossom="#F4D8DC", seed=px)
    for bx in (54, 114):
        b.rect(bx - 1.4, 161, 2.8, 11, "#3A4E4E", rx=0.5)
        b.glow_halo(bx, 161.6, 8.0, "#FFE8A4", "#E89238", 0.44)
        b.rect(bx - 1.0, 161.6, 2.0, 2.2, "#FFF2C0", is_lit=True)
    return b.to_dict()


def _post_office() -> dict[str, Any]:
    b = BuildingCanvas("post_office", "Post Office", "civic", ["suburban", "rural", "urban"], "global", "market_bazaar")
    # Brick chimney stack with terracotta flue pot & curling woodsmoke
    b.roof_chimney(120, 38, 10, 18, "#9E5C48", with_steam=True)
    # Hipped Welsh-slate roof with slope-clipped shingle courses & ridge cap
    b.poly([(28, 76), (88, 49), (144, 76)], grad=lin_grad(28, 49, 144, 76, "#58687A", "#384350"))
    b.poly([(88, 49), (154, 49), (168, 76), (144, 76)], shade("#343E4C", 0.34))
    b.tile_roof_courses(88, 88, 49, 28, 144, 76, "#4A5868", rows=3)
    b.rect(86, 47.6, 70, 2.4, "#8894A4", rx=0.6)
    # Warm cream-sandstone brick facade + shaded return wall
    b.two_plane_wall(36, 76, 98, 30, GROUND_Y - 76, "#EFE0C4", texture="brick", plinth=False, seed=49)
    # White dentil cornice & corner quoin blocks
    b.cornice_dentils(33, 73, 134, 4.8, "#F8F2E6", hi="#FFFFFF", shadow_col="#2C2224", step=6.5, side_split_x=134)
    b.eaves_shadow(36, 77.8, 128, 6)
    for qy in range(84, 160, 12):
        b.rect(35.4, qy, 4.2 if (qy // 12) % 2 == 0 else 2.8, 5.8, "#FAF4E8", a=0.78, rx=0.4)
    # Stone lower plinth course
    b.rect(35, 162, 99, 10, "#BFAEA0")
    b.rect(134, 162, 30, 10, "#968A80")
    b.rect(34, 161, 131, 2.0, "#F2EAE0", a=0.72)
    # Sculpted gilded brass envelope relief emblem w/ crimson wax seal above doorway arch!
    b.rect(74, 86, 22, 13, "#C89B4C", rx=1.4)
    b.rect(75.2, 87.2, 19.6, 10.6, "#E2BE66", rx=1.0)
    b.poly([(75.2, 87.2), (85, 93.6), (94.8, 87.2)], "#B88A3E")
    b.poly([(75.2, 87.2), (85, 92.6), (94.8, 87.2)], "#F2D480")
    b.ellipse(85, 93.2, 2.0, 2.0, "#B83B34")
    # Twin arched sorting-room windows w/ backlit Edison pendants & flowerboxes
    for wx in (44, 104):
        b.cutout_window(
            wx, 102, 20, 28, arched=True, flowerbox=True, mullions=False, day_tint="#445C6C",
            lintel_col="#FAF4E8", sill_col="#FAF4E8", frame_col="#F8F2E6",
            interior=lambda c, x, y, w, h, l: [
                c.pendant_lamp(x + w * 0.5, y + 2.2, h * 0.22, "#322422", is_lit=True) if l else None,
                c.rect(x + w * 0.5 - 0.5, y + 1.4, 1.0, h - 2.0, "#F8F2E6", a=0.88, is_lit=l),
                c.rect(x + 0.6, y + h * 0.52, w - 1.2, 1.0, "#F8F2E6", a=0.86, is_lit=l),
            ],
        )
    # Shaded side return arched sorting window
    b.arch(144, 102, 12, 24, "#2B262C", a=0.52)
    b.arch(145, 103.2, 10, 21.6, "#364A5A")
    b.arch(145.8, 104.0, 8.4, 20.0, "#F4CE82", a=0.62, is_lit=True)
    for is_l in (False, True):
        b.rect(145, 113.6, 10, 1.0, "#DCD2C2", is_lit=is_l)
    b.rect(143.2, 124.2, 13.6, 1.8, "#DCD2C2", rx=0.4)
    # Deep recessed Georgian portico archway with postal-blue paneled doors & fanlight transom
    b.arch(70, 108, 30, 64, "#F6EFE2")
    b.arch(72.6, 110.6, 24.8, 61.4, "#2B4A60")
    b.arch(74.2, 112.2, 21.6, 11.4, grad=lin_grad(74, 112, 74, 124, "#466276", "#6A8696"))
    b.arch(74.2, 112.2, 21.6, 11.4, grad=lin_grad(74, 112, 74, 124, "#FFF2C0", "#E89B42"), a=0.92, is_lit=True)
    for is_l in (False, True):
        b.beam(85, 123.4, 75.5, 116.5, 0.9, "#F6EFE2", is_lit=is_l)
        b.beam(85, 123.4, 85, 112.8, 0.9, "#F6EFE2", is_lit=is_l)
        b.beam(85, 123.4, 94.5, 116.5, 0.9, "#F6EFE2", is_lit=is_l)
        b.rect(73, 123.2, 24, 1.8, "#F6EFE2", is_lit=is_l)
    for dx in (74.6, 85.8):
        b.rect(dx, 125.0, 9.6, 43.4, "#2E526A")
        b.rect(dx + 1.4, 129.0, 6.8, 14, "#223E52", rx=0.5)
        b.rect(dx + 1.4, 147.0, 6.8, 16, "#223E52", rx=0.5)
    b.ellipse(82.8, 145.5, 1.2, 1.2, "#E6C068")
    b.ellipse(87.2, 145.5, 1.2, 1.2, "#E6C068")
    b.rect(68, 168.4, 34, 3.6, "#E8DFD0", rx=0.5)
    # Iconic crimson cast-iron pillar postbox with domed cap, black plinth & collection plate
    b.rect(20.5, 164, 11.0, 8.0, "#2C2428", rx=0.8)
    b.rect(21.4, 140, 9.2, 24.4, grad=lin_grad(21.4, 140, 30.6, 164, "#D4483C", "#9A2C24"))
    b.dome(26.0, 140.4, 5.4, 4.2, "#C44034", ribs=False)
    b.rect(23.2, 146.4, 5.6, 1.8, "#281C1E", rx=0.4)
    b.rect(23.4, 151.6, 5.2, 6.4, "#FAF4EC", rx=0.5)
    b.brass_sconce(101.5, 122, 3.2)
    b.brass_sconce(68.5, 122, 3.2)
    # Terracotta bay-tree planter anchoring right corner
    b.poly([(154, GROUND_Y), (164, GROUND_Y), (165.6, 161), (152.4, 161)], "#B86044")
    b.rect(151.6, 159.4, 14.8, 2.2, "#CA7050", rx=0.5)
    b.rect(157.8, 151, 2.4, 9, "#5C3E2E")
    b.foliage(159, 145, 8.6, 8.8, "#2E5038", "#4E7A50", "#82AA72", blossom="#F4C2CE", seed=49)
    return b.to_dict()
