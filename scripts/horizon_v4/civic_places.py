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
    # Calm warm chalk-stone clinic with sage-teal entry canopy
    b.two_plane_wall(26, 52, 116, 30, GROUND_Y - 52, "#EFEBE2", texture="plaster", seed=47)
    b.rect(24, 46, 120, 8, "#6E9A98", rx=1.8)
    b.eaves_shadow(26, 54, 144, 7)
    # Clean welcoming coral-red emblem medallion
    b.ellipse(84, 72, 14, 14, "#FFFFFF")
    b.rect(80.5, 62, 7.0, 20.0, "#D4564E", rx=1.2)
    b.rect(74, 68.5, 20.0, 7.0, "#D4564E", rx=1.2)
    # Sunlit atrium glass bays
    for wy in (92, 118):
        for wx in (38, 60, 106, 122):
            b.cutout_window(wx, wy, 14, 18, day_tint="#CBE2E4")
    # Welcoming sage-teal entry canopy
    b.rect(58, 138, 52, 7, "#568886", rx=2.5)
    b.eaves_shadow(58, 145, 52, 6)
    b.rect(68, 145, 32, 27, "#B8D8D8")
    b.rect(68, 145, 32, 27, "#FFE8A8", a=0.72, is_lit=True)
    b.rect(83.2, 145, 1.6, 27, "#4E7876")
    b.foliage(20, 158, 12, 12, "#426652", "#689270", "#9EC294")
    return b.to_dict()


def _post_office() -> dict[str, Any]:
    b = BuildingCanvas("post_office", "Post Office", "civic", ["suburban", "rural", "urban"], "global", "market_bazaar")
    b.poly([(30, 76), (88, 52), (146, 76)], lit("#5C6C7C"))
    b.poly([(88, 52), (156, 52), (168, 76), (146, 76)], shade("#3E4A58"))
    b.two_plane_wall(36, 76, 98, 30, GROUND_Y - 76, "#EFE0C4", texture="brick", seed=49)
    b.eaves_shadow(36, 76, 128, 7)
    # Arched sorting-room windows
    for wx in (46, 104):
        b.cutout_window(wx, 94, 22, 26, arched=True)
    # Classic arched portico doorway + subtle brass envelope emblem
    b.arch(72, 106, 28, 66, "#3C5E74")
    b.rect(76, 90, 20, 12, "#C89B4C", rx=1.8)
    b.poly([(76, 90), (86, 97), (96, 90)], "#E8C678")
    # Iconic red pillar postbox outside
    b.rect(24, 142, 10, 30, "#C4463C", rx=4.0)
    b.rect(26, 150, 6, 2.2, "#382428")
    b.brass_sconce(101, 118, 3.6)
    b.foliage(162, 158, 12, 11, "#446448", "#6C9464", "#A4C488")
    return b.to_dict()
