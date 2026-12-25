"""Workplaces Wave A (#47–#50) for Horizon v4.5+ (lineless Monument Valley x Ghibli)."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_workplaces_a() -> list[dict[str, Any]]:
    return [
        _modern_office_tower(),
        _creative_tech_studio(),
        _fire_station(),
        _medical_pharmacy(),
    ]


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
