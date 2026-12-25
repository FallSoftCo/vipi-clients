"""Regional Places Wave 3 (#13–#18) — lineless gouache vernacular architecture."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, scallop_path, shade

def _kyoto_machiya_teahouse() -> dict[str, Any]:
    b = BuildingCanvas("kyoto_machiya_teahouse", "Kyoto Machiya", "regional", ["urban", "suburban"], "JP", "cafe_bakery")
    b.poly([(22, 92), (100, 62), (178, 92)], lit("#424B5A"))
    b.poly([(100, 62), (178, 92), (154, 92), (100, 72)], shade("#2C3340"))
    b.poly([(36, 56), (100, 32), (164, 56)], lit("#4A5364"))
    b.two_plane_wall(36, 56, 94, 34, 34, "#5C453C", texture="wood", plinth=False, seed=4)
    # Upper wooden koshi lattice screen
    for lx in range(44, 124, 6):
        b.rect(lx, 62, 2.4, 24, "#3C2C26")
    b.two_plane_wall(36, 90, 94, 34, GROUND_Y - 90, "#4F3B34", texture="wood", seed=6)
    b.eaves_shadow(36, 90, 128, 7)
    b.rect(46, 114, 72, 46, "#F8EED6", rx=1.0)
    b.rect(46, 114, 72, 46, "#FFE296", a=0.88, rx=1.0, is_lit=True)
    for lx in range(52, 116, 8):
        b.rect(lx, 114, 1.5, 46, "#463028", a=0.72)
    # Split indigo noren curtains
    for nx in (48, 72, 96):
        b.rect(nx, 96, 20, 26, "#2D4264", rx=1.5)
        b.ellipse(nx + 10, 108, 4.2, 4.2, "#FFF5E4", a=0.72)
    b.chochin_lantern(38, 116, 9.5, 16.0)
    b.chochin_lantern(126, 116, 9.5, 16.0)
    b.steam(142, 34, 0.8)
    return b.to_dict()


def _lisbon_azulejo_townhouse() -> dict[str, Any]:
    b = BuildingCanvas("lisbon_azulejo_townhouse", "Lisbon Azulejo", "regional", ["urban", "suburban"], "PT", "home")
    b.poly([(36, 56), (50, 38), (132, 38), (126, 56)], lit("#C05E44"))
    b.poly([(126, 56), (132, 38), (154, 38), (166, 56)], shade("#944432"))
    b.two_plane_wall(40, 56, 86, 36, GROUND_Y - 56, "#EFE8DC", texture="plaster", seed=9)
    # Cobalt & cream azulejo tile bands
    for row in range(6):
        for col in range(6):
            if (row + col) % 2 == 0:
                b.rect(44 + col * 13, 62 + row * 16, 8, 8, "#3B6CA8", a=0.36, rx=1.0)
            else:
                b.ellipse(48 + col * 13, 66 + row * 16, 2.2, 2.2, "#E4B854", a=0.38)
    b.eaves_shadow(40, 56, 122, 6)
    b.cutout_window(50, 68, 22, 30, shutters="#C05E44")
    b.cutout_window(90, 68, 22, 30, shutters="#C05E44")
    # Wrought-iron balcony rail
    b.rect(46, 96, 72, 2.5, "#2F2C38")
    for rx in range(48, 118, 6):
        b.rect(rx, 88, 1.5, 9, "#2F2C38")
    b.cutout_window(50, 120, 26, 28, flowerbox=True)
    b.arch(92, 124, 22, 48, "#C05E44")
    b.brass_sconce(86, 124, 3.4)
    return b.to_dict()


def _moroccan_courtyard_riad() -> dict[str, Any]:
    b = BuildingCanvas("moroccan_courtyard_riad", "Moroccan Riad", "regional", ["urban", "suburban"], "MA", "home")
    b.two_plane_wall(36, 54, 96, 34, GROUND_Y - 54, "#DC9272", texture="plaster", seed=13)
    # Stepped crenellated roof parapet
    for cx in range(36, 132, 16):
        b.rect(cx, 46, 10, 9, lit("#DC9272"), rx=1.0)
    b.eaves_shadow(36, 54, 130, 7)
    # Carved cedar upper mashrabiya balcony
    b.rect(58, 74, 52, 22, "#7C4E38", rx=2.0)
    for lx in range(62, 108, 5):
        b.rect(lx, 77, 2.0, 16, "#4A2C22")
    # Sculpted horseshoe keyhole arch doorway
    b.arch(68, 112, 34, 60, "#4A3238")
    b.ellipse(85, 132, 19, 17, "#4A3238")
    b.ellipse(85, 132, 14, 13, grad=rad_grad(85, 130, 16, "#FFE6A0", "#C87842", 0.9, 0.85))
    b.ellipse(85, 132, 14, 13, grad=rad_grad(85, 130, 18, "#FFF2B8", "#D97E3E", 0.95, 0.4), is_lit=True)
    # Hanging brass lantern inside arch
    b.rect(84.4, 116, 1.2, 10, "#382428")
    b.poly([(85, 125), (89, 132), (81, 132)], "#D9A852")
    b.ellipse(85, 133, 3.2, 4.0, "#FFEEA8", is_lit=True)
    b.foliage(32, 152, 13, 18, "#3E6246", "#649062", "#9EBC84", blossom="#E87A84")
    b.cutout_window(140, 82, 16, 22, arched=True)
    return b.to_dict()


def _nordic_fjord_boathouse() -> dict[str, Any]:
    b = BuildingCanvas("nordic_fjord_boathouse", "Fjord Boathouse", "regional", ["rural"], "NO", "train_subway")
    # Calm slate fjord water + pier pilings
    b.water_pool(100, 164, 78, 10, "#4F7D96")
    for px in (44, 72, 128, 156):
        b.rect(px, 148, 6, 22, "#5A4236")
    b.rect(34, 144, 132, 5, "#8C684E", rx=1.0)
    # Falun-red vertical timber boathouse with crisp white gable trim
    b.two_plane_wall(46, 76, 78, 34, 68, "#9E3E38", texture="wood", plinth=False, seed=15)
    b.poly([(46, 76), (85, 36), (124, 76)], lit("#9E3E38"))
    b.poly([(36, 78), (85, 30), (85, 38), (44, 80)], "#384452")
    b.poly([(85, 30), (168, 78), (160, 82), (85, 38)], "#26303E")
    # Crisp white Nordic trim
    b.poly([(44, 76), (85, 34), (85, 39), (48, 78)], "#F8F4EC")
    b.poly([(85, 34), (126, 76), (122, 78), (85, 39)], "#F8F4EC")
    b.rect(45, 76, 3.2, 68, "#F8F4EC")
    b.rect(121, 76, 3.2, 68, "#F8F4EC")
    b.cutout_window(73, 56, 24, 18)
    b.cutout_window(56, 98, 22, 24)
    b.rect(90, 102, 24, 42, "#5A362E", rx=1.5)
    b.cutout_window(134, 100, 18, 20)
    return b.to_dict()


def _santorini_cycladic_dome() -> dict[str, Any]:
    b = BuildingCanvas("santorini_cycladic_dome", "Santorini Dome", "regional", ["rural", "suburban"], "GR", "sleeping")
    # Sculpted chalk-white stepped volumes
    b.two_plane_wall(36, 102, 54, 24, GROUND_Y - 102, "#F6F4F0", texture="plaster", plinth=False, seed=17)
    b.two_plane_wall(84, 76, 58, 24, GROUND_Y - 76, "#FCFBF8", texture="plaster", plinth=False, seed=19)
    # Iconic cobalt-blue Cycladic dome & bell arch
    b.dome(113, 76, 30, 32, "#2E64B2", ribs=True)
    b.rect(111.5, 36, 3, 10, "#2E64B2")
    b.rect(108, 39, 10, 2.6, "#2E64B2")
    # Stepped bell arch on left terrace
    b.arch(48, 72, 24, 30, "#F6F4F0")
    b.arch(54, 78, 12, 18, "#8AB4D8")
    b.ellipse(60, 84, 4.0, 4.5, "#C89E54")
    b.cutout_window(94, 96, 16, 20, arched=True, shutters="#2E64B2")
    b.arch(100, 130, 22, 42, "#2E64B2")
    b.cutout_window(46, 122, 18, 20, arched=True, shutters="#2E64B2")
    # Vibrant bougainvillea spill
    b.foliage(80, 108, 16, 12, "#46684C", "#6A8E62", "#9EBC84", blossom="#D84E8A")
    return b.to_dict()


def _swiss_alpine_chalet() -> dict[str, Any]:
    b = BuildingCanvas("swiss_alpine_chalet", "Alpine Chalet", "regional", ["rural"], "CH", "home")
    b.two_plane_wall(42, 78, 86, 32, GROUND_Y - 78, "#9C6E44", texture="wood", seed=21)
    # White plaster ground base
    b.rect(42, 128, 86, 44, lit("#EDE4D6"))
    b.rect(128, 128, 32, 44, shade("#D8CDBE"))
    # Deep overhanging alpine timber gable
    b.poly([(16, 84), (88, 36), (178, 84), (166, 90), (88, 46), (26, 90)], "#5A443C")
    b.poly([(42, 78), (88, 44), (128, 78)], lit("#9C6E44"))
    # Carved wooden balcony with bright red geraniums
    b.rect(36, 104, 98, 4, "#6E482C")
    for rx in range(40, 132, 7):
        b.rect(rx, 108, 3.2, 12, "#7C5234")
    for fx in (46, 68, 92, 114):
        b.ellipse(fx, 103, 5.2, 4.0, "#D84C4C")
        b.ellipse(fx + 5, 103, 4.0, 3.2, "#54824E")
    b.cutout_window(52, 82, 20, 18, shutters="#4A6E56")
    b.cutout_window(94, 82, 20, 18, shutters="#4A6E56")
    b.arch(74, 136, 22, 36, "#5C3A28")
    # Recessed dark timber woodshed alcove with stacked split logs
    b.rect(101, 146, 26, 26, "#4A362C", rx=2.0)
    for ry in (152, 159, 166):
        for lx in (106, 112, 118, 124):
            b.ellipse(lx, ry, 2.9, 2.6, "#C49566" if (lx + ry) % 2 == 0 else "#A87B50")
            b.ellipse(lx - 0.5, ry - 0.5, 1.0, 0.9, "#EAD0AA", a=0.55)
    b.brass_sconce(68, 136, 3.4)
    return b.to_dict()


def build_regional_places_a() -> list[dict[str, Any]]:
    return [
        _kyoto_machiya_teahouse(),
        _lisbon_azulejo_townhouse(),
        _moroccan_courtyard_riad(),
        _nordic_fjord_boathouse(),
        _santorini_cycladic_dome(),
        _swiss_alpine_chalet(),
    ]
