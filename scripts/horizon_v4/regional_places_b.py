"""Regional Places Wave 4 (#19–#24) — lineless gouache vernacular architecture."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, scallop_path, shade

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


def build_regional_places_b() -> list[dict[str, Any]]:
    return [
        _oaxaca_terracotta_courtyard(),
        _brooklyn_brownstone_stoop(),
        _london_mews_house(),
        _seoul_hanok_pavilion(),
        _istanbul_wooden_yali(),
        _marrakech_souk_arch(),
    ]
