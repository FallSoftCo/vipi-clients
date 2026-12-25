"""18 new Civic, Sacred & Workplace buildings for Horizon v4.5 (lineless Monument Valley x Ghibli)."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_civic_and_workplaces() -> list[dict[str, Any]]:
    return [
        # Education & Civic (5)
        _neighborhood_school(),
        _university_hall(),
        _town_hall(),
        _community_hospital(),
        _post_office(),
        # Spiritual & Sacred (5)
        _village_church(),
        _eastern_temple(),
        _neighborhood_mosque(),
        _heritage_synagogue(),
        _hindu_mandir(),
        # Workplaces & Industry (8)
        _modern_office_tower(),
        _creative_tech_studio(),
        _fire_station(),
        _medical_pharmacy(),
        _artisan_woodshop(),
        _tech_research_lab(),
        _harbor_warehouse(),
        _farmhouse_barn(),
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


def _village_church() -> dict[str, Any]:
    b = BuildingCanvas("village_church", "Church", "sacred", ["rural", "suburban"], "global", "library")
    # Slender slate steeple & gilded finial
    b.poly([(84, 58), (100, 10), (116, 58)], lit("#4C5466"))
    b.poly([(100, 10), (116, 58), (124, 58), (106, 18)], shade("#323846"))
    b.rect(99.0, 2, 2.0, 11, "#D8B058")
    b.rect(95.5, 5, 9.0, 2.0, "#D8B058")
    # Honey-stone nave + pitched chapel roof
    b.poly([(36, 96), (78, 72), (164, 96)], shade("#564E5C"))
    b.two_plane_wall(76, 58, 48, 18, GROUND_Y - 58, "#E6D8C2", texture="stone", seed=51)
    b.two_plane_wall(36, 96, 40, 0, GROUND_Y - 96, "#DDD0B8", texture="stone", seed=53)
    b.two_plane_wall(124, 96, 36, 16, GROUND_Y - 96, "#DDD0B8", texture="stone", seed=55)
    # Glowing stained-glass rose window
    b.ellipse(100, 96, 12, 12, "#5E4C6C")
    b.ellipse(100, 96, 9.2, 9.2, "#E89854")
    b.ellipse(100, 96, 9.2, 9.2, "#FFD978", a=0.88, is_lit=True)
    b.ellipse(100, 96, 4.6, 4.6, "#78B2C6", a=0.85)
    b.ellipse(100, 96, 16, 16, grad=rad_grad(100, 96, 16, "#FFE8A8", "#FFE8A8", 0.42, 0.0), is_lit=True)
    for wx in (48, 134):
        b.cutout_window(wx, 112, 14, 28, arched=True, day_tint="#E8B878")
    b.arch(88, 128, 24, 44, "#5E3E2E")
    b.foliage(26, 156, 14, 15, "#3A5A44", "#5C845A", "#90B47C")
    return b.to_dict()


def _eastern_temple() -> dict[str, Any]:
    b = BuildingCanvas("eastern_temple", "Temple", "sacred", ["rural", "suburban"], "JP", "park")
    # Two-tier sweeping terracotta-and-gilded upturned eaves
    b.path("M42,68Q100,26,158,68Q126,62,100,62Q74,62,42,68Z", grad=lin_grad(42, 28, 158, 68, "#C86246", "#8C3E2C"))
    b.rect(72, 34, 56, 4.5, "#D9AE54", rx=2.0)
    b.rect(58, 66, 84, 26, lit("#D4503E"))
    b.path("M20,104Q100,72,180,104Q140,98,100,98Q60,98,20,104Z", grad=lin_grad(20, 74, 180, 104, "#D46E4E", "#8A3A28"))
    b.eaves_shadow(38, 104, 124, 7)
    # Stone platform + vermilion lacquered columns
    b.rect(34, 154, 132, 18, "#C4B8AA", rx=2.0)
    for cx in (44, 70, 100, 130, 156):
        b.rect(cx - 3.5, 102, 7.0, 54, "#C24634")
    # Warm glowing inner sanctum with gilded lintel accent
    b.rect(74, 114, 52, 40, "#462A28", rx=2.0)
    b.rect(78, 118, 44, 36, grad=lin_grad(78, 118, 78, 154, "#FFE9A2", "#E68E3E"), a=0.84, is_lit=True)
    b.rect(70, 112, 60, 4.2, "#D9AE54", rx=1.2)
    b.chochin_lantern(57, 118, 8.0, 13.0)
    b.chochin_lantern(143, 118, 8.0, 13.0)
    b.foliage(22, 154, 14, 16, "#385842", "#588256", "#8EB47A")
    return b.to_dict()


def _neighborhood_mosque() -> dict[str, Any]:
    b = BuildingCanvas("neighborhood_mosque", "Mosque", "sacred", ["urban", "suburban", "rural"], "global", "library")
    # Graceful pencil minaret on left
    b.rect(32, 54, 12, 118, lit("#F0E4D0"))
    b.rect(30, 50, 16, 6, "#CBB692", rx=1.2)
    b.poly([(32, 50), (38, 22), (44, 50)], "#4E8680")
    b.ellipse(38, 20, 2.2, 2.2, "#D9AE52")
    # Luminous ivory-ochre dome with pure gold crescent finial (no sky-blue mask dot!)
    b.dome(108, 92, 42, 40, "#EFE2C8", ribs=True)
    b.rect(107, 42, 2.0, 12, "#D9AE52")
    b.path("M108,33C103,33,102,42,108,42C105,40.5,105.5,35,108,33Z", "#E2B854")
    # Warm sandstone prayer hall + scalloped keyhole arches
    b.two_plane_wall(54, 92, 92, 24, GROUND_Y - 92, "#EAD8BA", texture="plaster", seed=57)
    b.rect(52, 88, 120, 6, lit("#D4B890"), rx=1.2)
    b.eaves_shadow(54, 94, 116, 6)
    for ax in (68, 96, 124):
        b.arch(ax, 118, 20, 54, "#3A5A5E")
        b.ellipse(ax + 10, 134, 8, 12, "#FFE59E", a=0.72, is_lit=True)
    b.brass_sconce(106, 118, 3.4)
    b.foliage(168, 158, 12, 13, "#4A6E4E", "#709866", "#A4C488")
    return b.to_dict()


def _heritage_synagogue() -> dict[str, Any]:
    b = BuildingCanvas("heritage_synagogue", "Synagogue", "sacred", ["urban", "suburban"], "global", "library")
    # Warm Jerusalem-limestone twin-arch facade
    b.poly([(40, 74), (100, 44), (160, 74)], lit("#E6D4B2"))
    b.two_plane_wall(40, 74, 96, 24, GROUND_Y - 74, "#EAD8B8", texture="stone", seed=59)
    b.rect(36, 70, 126, 6, lit("#F2E4CC"), rx=1.2)
    b.eaves_shadow(40, 76, 120, 6)
    # Glowing circular stained-glass rosette window
    b.ellipse(88, 96, 15, 15, "#5A4E68")
    b.ellipse(88, 96, 12, 12, "#4F7CA8")
    b.ellipse(88, 96, 12, 12, "#FFE088", a=0.82, is_lit=True)
    # Crisp subtle six-point geometric lattice inside rosette
    b.poly([(88, 86), (96.5, 101), (79.5, 101)], "#FAF2DC", a=0.78)
    b.poly([(88, 106), (96.5, 91), (79.5, 91)], "#FAF2DC", a=0.78)
    # Carved cedar twin arched portal
    b.arch(60, 122, 24, 50, "#6E4832")
    b.arch(92, 122, 24, 50, "#6E4832")
    b.brass_sconce(88, 122, 3.6)
    b.foliage(26, 156, 13, 14, "#406046", "#648C60", "#98B680")
    return b.to_dict()


def _hindu_mandir() -> dict[str, Any]:
    b = BuildingCanvas("hindu_mandir", "Mandir", "sacred", ["rural", "urban", "suburban"], "IN", "park")
    # Sculpted stepped warm sandstone shikhara spire
    tiers = [
        (68, 102, 64, 16, "#DF9E68"),
        (74, 86, 52, 16, "#E6A872"),
        (80, 70, 40, 16, "#D8925C"),
        (86, 54, 28, 16, "#E2A26C"),
        (91, 40, 18, 14, "#CC8450"),
    ]
    for tx, ty, tw, th, col in tiers:
        b.rect(tx, ty, tw, th, grad=lin_grad(tx, ty, tx + tw, ty, lit(col), shade(col)), rx=3.0)
        b.rect(tx + 4, ty + th - 3.5, tw - 8, 2.5, "#8E4E34", a=0.35)
    # Amalaka crown & saffron pennant
    b.ellipse(100, 36, 11, 5, "#D9AE52")
    b.rect(99, 14, 2.0, 22, "#B88438")
    b.poly([(101, 15), (120, 20), (101, 27)], "#E87A38")
    # Mandapa columned sanctum pavilion base
    b.two_plane_wall(40, 118, 96, 24, GROUND_Y - 118, "#E2B284", texture="stone", seed=61)
    b.eaves_shadow(40, 118, 120, 6)
    for cx in (48, 68, 108, 128):
        b.rect(cx, 124, 6.5, 42, "#C88E60")
    b.arch(80, 126, 24, 46, "#5C3028")
    b.ellipse(92, 148, 10, 14, "#FFE69C", a=0.84, is_lit=True)
    b.foliage(26, 158, 12, 12, "#466842", "#6C9458", "#A4C680", blossom="#F4B444")
    return b.to_dict()


def _modern_office_tower() -> dict[str, Any]:
    b = BuildingCanvas("modern_office_tower", "Office Tower", "workplace", ["urban"], "global", "office")
    # Tall sunlit stone-and-glass mid-rise workplace
    b.two_plane_wall(48, 24, 72, 28, GROUND_Y - 24, "#C8D6DE", texture="plaster", seed=63)
    # Rooftop greenery terrace & pergola
    b.rect(46, 20, 104, 6, "#586878", rx=1.2)
    b.foliage(68, 18, 14, 8, "#3F644C", "#649266", "#A2C490")
    b.foliage(98, 18, 12, 7, "#3F644C", "#649266", "#A2C490")
    # Crisp glowing studio office window rows
    for ry in range(34, 146, 16):
        for cx in (56, 74, 92):
            b.rect(cx, ry, 14, 10, "#8AB2C4", rx=1.0)
            if (ry + cx) % 32 != 0:
                b.rect(cx, ry, 14, 10, "#FFE8A4", a=0.85, rx=1.0, is_lit=True)
        b.rect(126, ry, 14, 10, "#5C7686", rx=1.0)
    # Ground lobby glass pavilion
    b.rect(54, 148, 60, 24, "#3A4E5C", rx=1.5)
    b.rect(58, 152, 52, 20, "#FFE8A8", a=0.84, rx=1.0, is_lit=True)
    b.rect(83.2, 152, 1.6, 20, "#3A4E5C")
    return b.to_dict()


def _creative_tech_studio() -> dict[str, Any]:
    b = BuildingCanvas("creative_tech_studio", "Tech Studio", "workplace", ["urban", "suburban"], "global", "office")
    # Timber-and-glass coworking loft with cantilevered balcony
    b.two_plane_wall(36, 48, 96, 30, GROUND_Y - 48, "#C99A6C", texture="wood", seed=65)
    b.rect(28, 42, 114, 7, "#3C4652", rx=1.5)
    # Cantilevered glass studio bay projecting left
    b.rect(22, 82, 118, 36, "#7BA6B6", rx=2.5)
    b.rect(24, 84, 114, 32, grad=lin_grad(24, 84, 24, 116, "#FFF2C8", "#EBA852"), a=0.72, is_lit=True)
    for mx in (52, 82, 112):
        b.rect(mx, 82, 2.4, 36, "#38444E")
    # Upper terrace planters
    for px in (44, 72, 100):
        b.foliage(px, 76, 9, 7, "#40664A", "#689464", "#A4C68C")
    b.cutout_window(46, 56, 36, 20, mullions=False, day_tint="#CBE2E8")
    b.cutout_window(90, 56, 32, 20, mullions=False, day_tint="#CBE2E8")
    b.arch(82, 128, 28, 44, "#3C4652")
    b.cutout_window(44, 128, 30, 28, mullions=False)
    b.brass_sconce(116, 126, 3.6)
    return b.to_dict()


def _fire_station() -> dict[str, Any]:
    b = BuildingCanvas("fire_station", "Fire Station", "workplace", ["urban", "suburban"], "global", "office")
    # Classic red-brick firehouse + brass bell tower
    b.two_plane_wall(122, 34, 24, 14, GROUND_Y - 34, "#B84C42", texture="brick", seed=67)
    b.poly([(118, 34), (141, 16), (164, 34)], "#444A58")
    b.ellipse(134, 48, 5.0, 5.0, "#D9AE52")
    b.two_plane_wall(30, 68, 94, 0, GROUND_Y - 68, "#C25648", texture="brick", seed=69)
    b.rect(26, 62, 102, 8, "#EFE4D6", rx=1.4)
    b.eaves_shadow(30, 70, 94, 6)
    # Upper crew quarters windows
    for wx in (42, 68, 94):
        b.cutout_window(wx, 82, 18, 24)
    # Twin arched apparatus bay doors
    for dx in (38, 80):
        b.arch(dx, 118, 34, 54, "#E6E0D6")
        b.arch(dx + 3, 121, 28, 51, "#C84238")
        b.rect(dx + 6, 134, 22, 10, "#FFE9A2", rx=1.0)
        b.rect(dx + 6, 134, 22, 10, "#FFF2BE", a=0.88, rx=1.0, is_lit=True)
    b.brass_sconce(76, 116, 3.6)
    return b.to_dict()


def _medical_pharmacy() -> dict[str, Any]:
    b = BuildingCanvas("medical_pharmacy", "Pharmacy", "workplace", ["urban", "suburban"], "global", "market_bazaar")
    b.two_plane_wall(36, 68, 94, 30, GROUND_Y - 68, "#E6ECE4", texture="plaster", seed=71)
    b.rect(34, 62, 128, 8, "#56886C", rx=1.5)
    b.eaves_shadow(36, 70, 124, 6)
    b.cutout_window(48, 82, 24, 22)
    b.cutout_window(86, 82, 24, 22)
    # Projecting sage apothecary cross sign
    b.rect(128, 92, 14, 2.4, "#3A5648")
    b.rect(142, 84, 18, 18, "#56886C", rx=3.5)
    b.rect(149, 87, 4.0, 12.0, "#FFFFFF", rx=0.8)
    b.rect(145, 91, 12.0, 4.0, "#FFFFFF", rx=0.8)
    b.striped_awning(32, 134, 110, 120, "#56886C", "#FFFBF2", stripes=6)
    b.cutout_window(44, 128, 42, 28, mullions=False, day_tint="#DFF0E8")
    b.arch(94, 124, 24, 48, "#467058")
    b.brass_sconce(124, 122, 3.4)
    return b.to_dict()


def _artisan_woodshop() -> dict[str, Any]:
    b = BuildingCanvas("artisan_woodshop", "Woodshop", "workplace", ["rural", "suburban"], "global", "office")
    b.poly([(26, 84), (92, 46), (154, 84)], lit("#7C543A"))
    b.poly([(92, 46), (154, 84), (170, 84), (112, 46)], shade("#563826"))
    b.two_plane_wall(34, 84, 102, 28, GROUND_Y - 84, "#C89B6E", texture="wood", seed=73)
    b.eaves_shadow(34, 84, 130, 7)
    # Wide sliding barn-style workshop door
    b.rect(42, 112, 46, 60, "#7E4E34", rx=2.0)
    b.poly([(46, 116), (84, 168), (80, 168), (44, 118)], "#5E3824")
    b.poly([(84, 116), (46, 168), (50, 168), (86, 118)], "#5E3824")
    b.rect(38, 108, 56, 4.0, "#3A2C2A")
    # Warm glowing workbench window
    b.cutout_window(98, 112, 28, 28)
    # Stacked timber planks beside wall
    for i in range(4):
        b.rect(18, 166 - i * 4.5, 18, 3.8, "#B88454" if i % 2 == 0 else "#9A6A42", rx=1.0)
    b.brass_sconce(94, 114, 3.6)
    return b.to_dict()


def _tech_research_lab() -> dict[str, Any]:
    b = BuildingCanvas("tech_research_lab", "Research Lab", "workplace", ["urban", "suburban"], "global", "office")
    # Cantilevered modernist concrete-and-glass skylight pavilion
    b.poly([(22, 68), (156, 52), (174, 70), (22, 74)], grad=lin_grad(22, 52, 174, 74, "#E2E6EA", "#AEB6C0"))
    b.two_plane_wall(36, 72, 108, 28, GROUND_Y - 72, "#DCE0E2", texture="plaster", seed=75)
    b.eaves_shadow(36, 72, 136, 8)
    # Wide glowing research atrium glass wall
    b.rect(46, 92, 64, 52, "#426674", rx=3.0)
    b.rect(48, 94, 60, 48, grad=lin_grad(48, 94, 48, 142, "#CFE8EE", "#82BAC4"), rx=2.0)
    b.rect(48, 94, 60, 48, grad=lin_grad(48, 94, 48, 142, "#FFF4C8", "#F0A448"), a=0.82, rx=2.0, is_lit=True)
    for mx in (68, 88):
        b.rect(mx, 92, 2.0, 52, "#384E5A")
    b.rect(118, 118, 20, 54, "#5E8690", rx=2.0)
    b.foliage(26, 158, 13, 12, "#3D624C", "#629066", "#9EC490")
    b.foliage(164, 158, 13, 12, "#3D624C", "#629066", "#9EC490")
    return b.to_dict()


def _harbor_warehouse() -> dict[str, Any]:
    b = BuildingCanvas("harbor_warehouse", "Wharf House", "workplace", ["rural", "urban"], "global", "market_bazaar")
    b.water_pool(100, 165, 86, 9, "#4886A0")
    # Timber pier pilings over water
    for px in (36, 68, 100, 132, 162):
        b.rect(px, 148, 7.0, 20, "#5C4030")
    b.rect(24, 144, 152, 6, "#8C6848", rx=1.0)
    # Weathered slate-blue wharf loft
    b.poly([(30, 78), (82, 46), (132, 78)], lit("#6A8496"))
    b.poly([(82, 46), (144, 46), (164, 78), (132, 78)], shade("#4C6272"))
    b.two_plane_wall(36, 78, 96, 30, 66, "#5C788C", texture="wood", plinth=False, seed=77)
    b.eaves_shadow(36, 78, 126, 6)
    # Projecting timber hoist gantry beam
    b.rect(68, 52, 24, 4.5, "#6E4A32")
    b.rect(78, 56, 2.0, 22, "#382C2E")
    b.rect(72, 78, 14, 12, "#B88454", rx=1.0)
    b.cutout_window(46, 94, 18, 22)
    b.cutout_window(102, 94, 18, 22)
    b.rect(68, 106, 26, 38, "#4A3A36", rx=2.0)
    b.brass_sconce(64, 108, 3.4)
    return b.to_dict()


def _farmhouse_barn() -> dict[str, Any]:
    b = BuildingCanvas("farmhouse_barn", "Red Barn", "workplace", ["rural"], "global", "home")
    # Round stone silo attached on right
    b.dome(150, 56, 16, 16, "#9AA4B0", ribs=True)
    b.two_plane_wall(134, 56, 22, 10, GROUND_Y - 56, "#CFC6B8", texture="stone", seed=79)
    for ry in (76, 102, 128, 152):
        b.rect(134, ry, 32, 2.2, "#8C8276", a=0.55)
    # Classic gambrel-roof weathered red-ochre barn
    b.path("M20,96L42,58L82,36L122,58L142,96Z", lit("#4A3E44"))
    b.poly([(42, 58), (82, 36), (122, 58), (118, 64), (82, 44), (46, 64)], "#7A6A6E", a=0.55)
    b.two_plane_wall(28, 96, 106, 0, GROUND_Y - 96, "#B44438", texture="wood", seed=81)
    b.eaves_shadow(28, 96, 106, 7)
    # Hayloft window glowing warmly
    b.rect(70, 68, 24, 20, "#F6EED8", rx=1.2)
    b.rect(72, 70, 20, 16, "#FFE6A0", rx=1.0, is_lit=True)
    # Iconic white X-braced double barn doors
    b.rect(52, 114, 60, 58, "#9E362C")
    b.rect(52, 114, 60, 3.0, "#F8F2E8")
    b.rect(52, 169, 60, 3.0, "#F8F2E8")
    b.rect(80.5, 114, 3.0, 58, "#F8F2E8")
    b.poly([(54, 116), (59, 116), (80, 168), (75, 168)], "#F8F2E8")
    b.poly([(80, 116), (75, 116), (54, 168), (59, 168)], "#F8F2E8")
    b.poly([(85, 116), (90, 116), (111, 168), (106, 168)], "#F8F2E8")
    b.poly([(111, 116), (106, 116), (85, 168), (90, 168)], "#F8F2E8")
    # Golden hay bale accent outside
    b.ellipse(34, 164, 10, 7, "#E2B854")
    b.ellipse(32, 162, 6, 4, "#F2D478", a=0.65)
    return b.to_dict()
