"""Sacred Places (#42–#46) for Horizon v4.5+ (lineless Monument Valley x Ghibli)."""

from __future__ import annotations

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
