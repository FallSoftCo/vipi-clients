"""Civic Places (#37–#41) for Horizon v4.5+ (lineless Monument Valley x Ghibli)."""

from __future__ import annotations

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


def _neighborhood_school() -> dict[str, Any]:
    b = BuildingCanvas("neighborhood_school", "School", "civic", ["suburban", "rural"], "global", "library")
    # Classic pitched slate roof + bright white bell cupola
    b.poly([(22, 82), (92, 46), (168, 82)], lit("#4A5666"))
    b.poly([(92, 46), (168, 82), (178, 82), (112, 46)], shade("#323B48"))
    b.rect(80, 26, 24, 24, lit("#F6F0E4"), rx=1.5)
    b.rect(86, 31, 12, 11, "#4E5B6C", rx=6.0)
    b.ellipse(92, 37, 3.6, 4.2, "#D9AE54")
    b.poly([(76, 28), (92, 12), (108, 28)], "#4A5666")
    b.rect(91.2, 8, 1.6, 6, "#C89B4C")
    # Warm red-brick schoolhouse body
    b.two_plane_wall(28, 82, 114, 30, GROUND_Y - 82, "#B85C4C", texture="brick", seed=41)
    b.eaves_shadow(28, 82, 144, 7)
    # Central projecting cream entrance gable with clock face
    b.poly([(70, 82), (92, 62), (114, 82)], lit("#F2E6D6"))
    b.rect(72, 82, 40, GROUND_Y - 82, lit("#F0E2D0"))
    b.clock_dial(92, 88, 9.0)
    # Tall sunlit arched classroom windows
    for wx in (38, 54, 120):
        b.cutout_window(wx, 94, 12, 24, arched=True)
        b.cutout_window(wx, 128, 12, 24, arched=True)
    b.arch(80, 126, 24, 46, "#5C3A2E")
    b.rect(74, 166, 36, 6, "#D8CCC0", rx=1.0)
    b.brass_sconce(76, 128, 3.2)
    b.foliage(20, 158, 12, 13, "#3F5E48", "#658D62", "#9EBC86")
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
