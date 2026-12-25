"""12 new Regional Specifics for Horizon v4.0 (authentic global vernacular architecture)."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_regional_places() -> list[dict[str, Any]]:
    return [
        _kyoto_machiya_teahouse(),
        _lisbon_azulejo_townhouse(),
        _moroccan_courtyard_riad(),
        _nordic_fjord_boathouse(),
        _santorini_cycladic_dome(),
        _swiss_alpine_chalet(),
        _oaxaca_terracotta_courtyard(),
        _brooklyn_brownstone_stoop(),
        _london_mews_house(),
        _seoul_hanok_pavilion(),
        _istanbul_wooden_yali(),
        _marrakech_souk_arch(),
    ]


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


def _oaxaca_terracotta_courtyard() -> dict[str, Any]:
    b = BuildingCanvas("oaxaca_terracotta_courtyard", "Oaxaca House", "regional", ["suburban", "rural"], "MX", "home")
    b.two_plane_wall(36, 68, 94, 34, GROUND_Y - 68, "#D96A42", texture="plaster", seed=23)
    # Vibrant marigold accent band & terracotta parapet
    b.rect(36, 62, 128, 8, "#E8A638", rx=1.0)
    b.eaves_shadow(36, 70, 128, 6)
    b.cutout_window(46, 90, 26, 30, shutters="#3A6E74", flowerbox=True)
    b.arch(86, 108, 34, 64, "#6E3E2E")
    b.rect(88, 134, 30, 38, "#5A3024")
    b.cutout_window(95, 114, 16, 16, arched=True, mullions=False)
    # Clay pots & sculpted cactus
    b.rect(26, 136, 7, 36, "#4D7C52", rx=3.5)
    b.rect(19, 146, 8, 5, "#4D7C52", rx=2.5)
    b.rect(32, 142, 8, 5, "#4D7C52", rx=2.5)
    b.poly([(136, GROUND_Y), (150, GROUND_Y), (153, 152), (133, 152)], "#BE5C3E")
    b.foliage(143, 146, 11, 10, "#467048", "#6C9860", "#A6C682", blossom="#F4C244")
    b.brass_sconce(80, 114, 3.6)
    return b.to_dict()


def _brooklyn_brownstone_stoop() -> dict[str, Any]:
    b = BuildingCanvas("brooklyn_brownstone_stoop", "Brownstone", "regional", ["urban"], "US", "home")
    b.two_plane_wall(36, 48, 96, 32, GROUND_Y - 48, "#8C6252", texture="stone", seed=26)
    # Ornate overhanging cornice
    b.rect(30, 42, 138, 9, deep("#6E4A3E"), rx=2.0)
    b.eaves_shadow(34, 51, 130, 8)
    # Stacked bay windows
    for wy in (62, 100):
        b.cutout_window(46, wy, 20, 26)
        b.cutout_window(74, wy, 20, 26)
        b.cutout_window(102, wy, 20, 26)
    # Carved stoop steps rising to parlor door
    for st in range(5):
        sw = 34
        sx = 86
        sy = 140 + st * 6.5
        b.rect(sx, sy, sw, 6.5, lit("#8C6252") if st % 2 == 0 else shade("#8C6252"))
    b.rect(86, 132, 34, 3.0, "#2C2832")
    b.arch(90, 136, 20, 34, "#3A2C2A")
    # Basement iron gate windows
    b.cutout_window(46, 142, 24, 20, mullions=False)
    b.brass_sconce(84, 134, 3.4)
    b.foliage(30, 158, 12, 12, "#3E5E46", "#648C60", "#9ABA82")
    return b.to_dict()


def _london_mews_house() -> dict[str, Any]:
    b = BuildingCanvas("london_mews_house", "London Mews", "regional", ["urban", "suburban"], "GB", "home")
    b.poly([(36, 62), (48, 42), (132, 42), (128, 62)], lit("#4C5462"))
    b.poly([(128, 62), (132, 42), (154, 42), (166, 62)], shade("#343A46"))
    b.two_plane_wall(40, 62, 88, 34, GROUND_Y - 62, "#92B8BE", texture="brick", seed=29)
    b.eaves_shadow(40, 62, 122, 6)
    b.cutout_window(50, 74, 22, 26, flowerbox=True)
    b.cutout_window(94, 74, 22, 26, flowerbox=True)
    # White arched coach-house carriage doors
    b.arch(48, 118, 42, 54, "#F8F6F0")
    b.rect(68.2, 120, 1.6, 52, "#C8C2B8")
    b.arch(98, 126, 22, 46, "#3C5862")
    b.ellipse(114, 148, 2.2, 2.2, "#D9B266")
    b.brass_sconce(94, 124, 3.5)
    b.foliage(36, 160, 12, 11, "#3E6248", "#649062", "#9EBC84", blossom="#E89CB4")
    return b.to_dict()


def _seoul_hanok_pavilion() -> dict[str, Any]:
    b = BuildingCanvas("seoul_hanok_pavilion", "Seoul Hanok", "regional", ["suburban", "rural"], "KR", "library")
    # Full sculpted giwa charcoal-slate tiled roof with upturned sweeping eaves
    b.path("M12,84Q36,68,54,48L146,48Q164,68,188,84Q148,79,100,79Q52,79,12,84Z", grad=lin_grad(12, 46, 188, 84, "#5A6578", "#343B4A"))
    b.path("M52,48Q100,44,148,48L146,54Q100,50,54,54Z", "#768298")
    # Subtle vertical giwa tile ridges
    for rx in range(52, 150, 14):
        b.rect(rx, 54, 2.0, 26, "#2C3240", a=0.45)
    b.rect(36, 78, 128, 5, "#6E4A32")
    b.two_plane_wall(42, 82, 88, 28, GROUND_Y - 82, "#F2EAE0", texture="plaster", plinth=True, seed=32)
    b.eaves_shadow(42, 82, 116, 7)
    # Warm honey-pine columns
    for cx in (42, 70, 100, 128, 156):
        b.rect(cx - 2.5, 82, 5.0, 82, "#9E6C44")
    # Backlit hanji lattice doors
    for dx in (48, 76, 104):
        b.rect(dx, 104, 20, 44, "#FBF2DC", rx=1.0)
        b.rect(dx, 104, 20, 44, "#FFE598", a=0.84, rx=1.0, is_lit=True)
        b.rect(dx + 9.2, 104, 1.5, 44, "#7A5238", a=0.72)
        b.rect(dx, 124, 20, 1.5, "#7A5238", a=0.72)
    b.rect(36, 150, 128, 6, "#B8885E", rx=1.0)
    b.foliage(26, 156, 14, 14, "#406046", "#648C60", "#9ABA82", blossom="#F4C2CE")
    return b.to_dict()


def _istanbul_wooden_yali() -> dict[str, Any]:
    b = BuildingCanvas("istanbul_wooden_yali", "Bosphorus Yali", "regional", ["urban", "suburban"], "TR", "home")
    b.water_pool(100, 165, 82, 9, "#4F94A2")
    b.two_plane_wall(36, 98, 94, 34, 62, "#C8D6BE", texture="wood", plinth=False, seed=34)
    # Cantilevered upper bay cumba floor
    b.two_plane_wall(28, 52, 108, 36, 46, "#D6E2CA", texture="wood", plinth=False, seed=36)
    b.poly([(18, 56), (98, 30), (178, 56)], lit("#9E5442"))
    b.eaves_shadow(28, 98, 144, 7)
    for wx in (38, 66, 94, 120):
        b.cutout_window(wx, 62, 18, 28, arched=True)
    for wx in (46, 78, 110):
        b.cutout_window(wx, 112, 20, 26, arched=True)
    b.poly([(136, 98), (156, 98), (136, 118)], shade("#9CB094"))
    return b.to_dict()


def _marrakech_souk_arch() -> dict[str, Any]:
    b = BuildingCanvas("marrakech_souk_arch", "Souk Arcade", "regional", ["urban"], "MA", "market_bazaar")
    b.two_plane_wall(28, 56, 110, 34, GROUND_Y - 56, "#DFBA92", texture="plaster", seed=38)
    b.rect(26, 48, 146, 10, lit("#C89A6C"), rx=1.5)
    b.eaves_shadow(28, 58, 142, 7)
    # Twin scalloped arcade arches glowing with woven Berber rugs & brass lanterns
    for ax in (40, 90):
        b.arch(ax, 92, 38, 80, "#462E36")
        b.arch(ax + 4, 96, 30, 76, grad=lin_grad(ax, 96, ax, 172, "#7C4C38", "#3E262E"))
        b.ellipse(ax + 19, 124, 16, 20, grad=rad_grad(ax + 19, 124, 22, "#FFE6A0", "#D97E3E", 0.56, 0.0), is_lit=True)
        # Layered woven Berber tapestry strips with geometric diamond accents
        b.rect(ax + 7, 124, 10, 32, "#C84E44", rx=1.0)
        b.poly([(ax + 12, 130), (ax + 15.5, 136), (ax + 12, 142), (ax + 8.5, 136)], "#F2C86E", a=0.82)
        b.rect(ax + 20, 128, 10, 30, "#3B6C8A", rx=1.0)
        b.poly([(ax + 25, 135), (ax + 28, 141), (ax + 25, 147), (ax + 22, 141)], "#F2E2C4", a=0.80)
        # Tiny brass hanging lantern
        b.ellipse(ax + 19, 108, 3.6, 5.2, "#FFEEA8", is_lit=True)
    b.cutout_window(146, 86, 16, 22, arched=True)
    return b.to_dict()
