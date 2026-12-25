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
    # Steep collegiate slate gable + clock dormer + corner spirelets
    b.poly([(24, 74), (92, 34), (160, 74)], lit("#4C5668"))
    b.poly([(92, 34), (160, 74), (176, 74), (118, 34)], shade("#343C4A"))
    for sx in (34, 150):
        b.poly([(sx - 6, 74), (sx, 48), (sx + 6, 74)], "#3E4858")
    b.two_plane_wall(30, 74, 112, 30, GROUND_Y - 74, "#D6CEBC", texture="stone", seed=43)
    b.eaves_shadow(30, 74, 142, 7)
    # Central limestone clock gable
    b.poly([(72, 74), (92, 48), (112, 74)], lit("#E6DEC8"))
    b.rect(74, 74, 36, GROUND_Y - 74, lit("#DED6C2"))
    b.clock_dial(92, 68, 8.2)
    # Leaded Gothic bay windows
    for wy in (88, 122):
        for wx in (40, 56, 116):
            b.cutout_window(wx, wy, 12, 24, arched=True, day_tint="#E8F0E8")
    # Grand arched quad portal
    b.arch(78, 122, 28, 50, "#463834")
    b.arch(82, 126, 20, 46, "#664C3A")
    # Climbing ivy clusters across limestone facade
    b.foliage(38, 108, 14, 22, "#385640", "#5A8054", "#8FAE76")
    b.foliage(136, 134, 12, 24, "#385640", "#5A8054", "#8FAE76")
    return b.to_dict()


def _town_hall() -> dict[str, Any]:
    b = BuildingCanvas("town_hall", "Town Hall", "civic", ["suburban", "urban"], "global", "office")
    # Classical dome lantern + gentle fluttering pennant
    b.dome(96, 56, 24, 20, "#6E9286", ribs=True)
    b.rect(94.8, 22, 2.4, 16, "#8C7864")
    b.poly([(97.2, 23), (114, 27), (97.2, 32)], "#C85C4E")
    b.rect(68, 56, 56, 10, lit("#E6D8C2"), rx=1.5)
    # Honey-sandstone civic facade + triangular pediment
    b.two_plane_wall(28, 82, 114, 28, GROUND_Y - 82, "#DFC69E", texture="stone", seed=45)
    b.rect(24, 78, 122, 6, lit("#EFE2CA"), rx=1.2)
    b.poly([(46, 82), (96, 60), (146, 82)], lit("#EDE0C8"))
    # Fluted portico columns
    for cx in (54, 72, 90, 108, 126):
        b.rect(cx, 84, 7.0, 68, grad=lin_grad(cx, 84, cx + 7, 84, "#FAF2E2", "#C6AE88"))
    b.rect(42, 152, 106, 20, "#CBB492")
    for st in range(3):
        b.rect(48 + st * 4, 158 + st * 4, 94 - st * 8, 4.5, lit("#E4D4BA"))
    b.arch(84, 118, 24, 34, "#5E4234")
    b.ellipse(96, 116, 18, 20, grad=rad_grad(96, 116, 20, "#FFE598", "#F09C3A", 0.56, 0.0), is_lit=True)
    for wx in (36, 134):
        b.cutout_window(wx, 100, 10, 22, arched=True)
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
