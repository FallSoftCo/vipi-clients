"""12 new Major Landmarks for Horizon v4.0 (lineless Monument Valley x Ghibli icons)."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_landmarks() -> list[dict[str, Any]]:
    return [
        _eiffel_lattice_tower(),
        _vermilion_torii_gate(),
        _sydney_sail_opera(),
        _big_ben_clock_spire(),
        _golden_gate_arch(),
        _taj_marble_dome(),
        _colosseum_arches(),
        _mount_fuji_pagoda(),
        _sagrada_spires(),
        _parthenon_acropolis(),
        _marina_skyline_sail(),
        _machu_picchu_terrace(),
    ]


def _eiffel_lattice_tower() -> dict[str, Any]:
    b = BuildingCanvas("eiffel_lattice_tower", "Eiffel Tower", "landmark", ["urban"], "FR", "travel_tower")
    # Sweeping tapered wrought-bronze silhouette with lacy inner lattice cutouts
    b.path("M52,172C68,140,86,98,94,30L106,30C114,98,132,140,148,172L124,172C116,144,108,134,100,134C92,134,84,144,76,172Z", grad=lin_grad(60, 30, 140, 172, "#C48A62", "#6E4A42"))
    # Open truss bays (neutral soft haze in day; warm golden Paris uplight at night!)
    b.poly([(86, 124), (114, 124), (108, 92), (92, 92)], "#DCE8EA", a=0.58)
    b.poly([(93, 84), (107, 84), (103, 46), (97, 46)], "#C8DEE6", a=0.52)
    b.poly([(86, 124), (114, 124), (108, 92), (92, 92)], "#5C3D38", a=0.72, is_lit=True)
    b.poly([(93, 84), (107, 84), (103, 46), (97, 46)], "#4A3236", a=0.72, is_lit=True)
    b.ellipse(100, 110, 16, 18, grad=rad_grad(100, 110, 18, "#FFE296", "#E88C46", 0.62, 0.0), is_lit=True)
    # Cross-braced X struts inside cutouts
    b.poly([(87, 124), (91, 124), (108, 92), (104, 92)], "#8E604C")
    b.poly([(113, 124), (109, 124), (92, 92), (96, 92)], "#7A5042")
    b.rect(70, 126, 60, 6, "#5C3D38", rx=1.5)
    b.rect(82, 86, 36, 5, "#5C3D38", rx=1.2)
    b.rect(94, 34, 12, 4, "#5C3D38", rx=1.0)
    b.rect(98.5, 16, 3, 18, "#5C3D38")
    # Warm amber evening sparkle glow + spire beacon
    b.ellipse(100, 16, 16, 16, grad=rad_grad(100, 16, 16, "#FFE8A2", "#E88846", 0.9, 0.0), is_lit=True)
    b.ellipse(100, 16, 3.2, 3.2, "#FFF4CC", is_lit=True)
    for sx, sy in ((84, 108), (112, 114), (96, 68), (74, 146), (124, 148)):
        b.ellipse(sx, sy, 2.2, 2.2, "#FFEEA8", is_lit=True)
    b.foliage(36, 160, 16, 12, "#3E5C48", "#628860", "#9ABA82")
    b.foliage(164, 160, 16, 12, "#3E5C48", "#628860", "#9ABA82")
    return b.to_dict()


def _vermilion_torii_gate() -> dict[str, Any]:
    b = BuildingCanvas("vermilion_torii_gate", "Torii Gate", "landmark", ["rural", "suburban"], "JP", "park")
    # Misty distant cedars behind gate
    b.foliage(48, 122, 28, 48, "#38524A", "#527264", "#7C9C88")
    b.foliage(152, 126, 26, 44, "#38524A", "#527264", "#7C9C88")
    # Dark stone base plinths
    b.rect(50, 152, 20, 20, "#3A343E", rx=2.0)
    b.rect(130, 152, 20, 20, "#3A343E", rx=2.0)
    # Iconic curved vermilion-lacquer pillars & beams
    b.rect(53, 52, 14, 102, grad=lin_grad(53, 52, 67, 52, "#DF5642", "#9E342C"))
    b.rect(133, 52, 14, 102, grad=lin_grad(133, 52, 147, 52, "#DF5642", "#9E342C"))
    b.rect(36, 74, 128, 10, "#CC4A38", rx=2.0)
    b.path("M20,44Q100,56,180,44L174,56Q100,66,26,56Z", "#D84E3C")
    b.path("M18,40Q100,52,182,40L180,46Q100,57,20,46Z", "#2C2832")
    # Center tablet
    b.rect(92, 54, 16, 22, "#2C2832", rx=2.0)
    b.rect(96, 58, 8, 14, "#E4C06E", rx=1.0)
    # Stone lantern glow at foot
    b.ellipse(32, 150, 10, 10, grad=rad_grad(32, 150, 10, "#FFE296", "#E8823E", 0.72, 0.0), is_lit=True)
    b.rect(28, 152, 8, 18, "#8C827E")
    return b.to_dict()


def _sydney_sail_opera() -> dict[str, Any]:
    b = BuildingCanvas("sydney_sail_opera", "Sail Opera", "landmark", ["urban"], "AU", "library")
    b.water_pool(100, 162, 86, 11, "#488BA8")
    # Stepped granite harbor podium
    b.rect(20, 140, 160, 18, "#C6BCB0", rx=2.0)
    # Layered sunlit cream vaulted shells
    shells = [
        ("M32,140C40,94,64,76,84,66C78,100,76,120,78,140Z", "#FAF5EC", "#DCD2C6"),
        ("M62,140C72,82,102,52,126,38C118,86,118,118,122,140Z", "#FFFDF8", "#E0D6CA"),
        ("M106,140C114,96,138,74,158,64C150,98,150,120,152,140Z", "#F5EFE6", "#D2C6BA"),
        ("M134,140C142,110,160,96,174,88C168,112,168,128,170,140Z", "#EFE8DE", "#C6BAB0"),
    ]
    for d, c0, c1 in shells:
        b.path(d, grad=lin_grad(40, 40, 160, 140, c0, c1))
    # Warm golden interior window glow along shell bases
    for gx in (58, 96, 136):
        b.ellipse(gx, 134, 14, 7, "#FFE6A0", a=0.72, is_lit=True)
    return b.to_dict()


def _big_ben_clock_spire() -> dict[str, Any]:
    b = BuildingCanvas("big_ben_clock_spire", "Big Ben", "landmark", ["urban"], "GB", "train_subway")
    # Honey-limestone Gothic clock tower
    b.two_plane_wall(76, 56, 32, 16, GROUND_Y - 56, "#DFC89E", texture="stone", plinth=False, seed=4)
    # Steep slate Gothic spire + golden finial
    b.poly([(72, 56), (92, 14), (108, 56)], lit("#4A5866"))
    b.poly([(92, 14), (124, 56), (108, 56)], shade("#323D4A"))
    b.ellipse(92, 14, 3.0, 3.0, "#E4B852")
    # Ornate belfry band + clock housing
    b.rect(72, 56, 52, 28, lit("#D4B88A"), rx=1.5)
    b.clock_dial(92, 70, 11.0)
    # Gothic vertical ribs
    for rx in (80, 92, 104):
        b.rect(rx, 88, 2.5, 80, "#C6AD82", a=0.65)
    # Adjacent Parliament wing
    b.two_plane_wall(28, 128, 48, 0, GROUND_Y - 128, "#D4BC94", texture="stone", seed=8)
    for wx in (34, 48, 62):
        b.cutout_window(wx, 138, 8, 18, arched=True)
    return b.to_dict()


def _golden_gate_arch() -> dict[str, Any]:
    b = BuildingCanvas("golden_gate_arch", "Suspension Bridge", "landmark", ["urban", "rural"], "US", "travel_tower")
    # Harbor water + peach-lavender fog bank
    b.water_pool(100, 162, 92, 10, "#4F7D96")
    b.ellipse(100, 138, 92, 16, "#F0D8D0", a=0.45)
    # Twin Art Deco International Orange towers
    for tx in (56, 136):
        b.rect(tx, 34, 8, 130, "#C84B36")
        b.rect(tx + 8, 34, 4, 130, "#9E3426")
        for by in (44, 68, 94, 120):
            b.rect(tx - 1, by, 14, 4.5, "#C84B36")
    # Smooth parabolic catenary cable arcs + vertical suspender rods down to deck
    b.path("M12,120Q36,104,62,38Q102,158,142,38Q168,104,188,120L188,124Q168,109,142,45Q102,165,62,45Q36,109,12,124Z", "#D4563E")
    for sx, top_y in ((74, 72), (86, 94), (98, 102), (106, 102), (118, 94), (130, 72), (42, 98), (160, 98)):
        b.rect(sx, top_y, 1.4, max(2, 124 - top_y), "#D4563E", a=0.72)
    # Soft peach-lavender harbor fog ribbon drifting beneath deck
    b.ellipse(100, 144, 88, 12, "#F6E2DA", a=0.46)
    # Road deck + twinkling warm car lights
    b.rect(12, 124, 176, 6, "#B64230")
    for lx in (32, 64, 96, 128, 160):
        b.ellipse(lx, 122, 3.0, 2.2, "#FFEEA8", is_lit=True)
    for tx in (62, 142):
        b.ellipse(tx, 32, 3.0, 3.0, "#FF6E58", is_lit=True)
    return b.to_dict()


def _taj_marble_dome() -> dict[str, Any]:
    b = BuildingCanvas("taj_marble_dome", "Marble Dome", "landmark", ["urban", "rural"], "IN", "library")
    b.water_pool(100, 164, 72, 9, "#6AAEC0")
    # Slender corner minarets
    for mx in (32, 48, 152, 168):
        b.rect(mx - 3, 76, 6, 78, "#F2EAE2")
        b.dome(mx, 76, 4.2, 5.5, "#E8DFD6", ribs=False)
    # Marble terrace & symmetric main facade
    b.rect(24, 144, 152, 12, "#EFE6DE", rx=1.5)
    b.two_plane_wall(58, 92, 64, 20, 52, "#F6F0E8", texture="plaster", plinth=False, seed=10)
    # Luminous onion dome
    b.path("M72,92C68,72,82,56,100,40C118,56,132,72,128,92Z", grad=lin_grad(70, 40, 130, 92, "#FFFFFF", "#DFD2C8"))
    b.rect(98.5, 28, 3, 14, "#D9B266")
    # Central recessed iwan arch + flanking arches
    b.arch(84, 102, 32, 42, "#8C7674")
    b.arch(88, 108, 24, 36, "#5C484C")
    b.ellipse(100, 124, 10, 12, "#FFE5A2", a=0.58, is_lit=True)
    for ax in (64, 120):
        b.arch(ax, 108, 14, 28, "#8C7674")
    return b.to_dict()


def _colosseum_arches() -> dict[str, Any]:
    b = BuildingCanvas("colosseum_arches", "Colosseum", "landmark", ["urban"], "IT", "park")
    # Iconic asymmetric ruined travertine amphitheater silhouette
    b.path("M26,172L26,88L128,88L158,108L174,118L174,172Z", grad=lin_grad(26, 88, 174, 172, "#E8D2B2", "#B29678"))
    b.eaves_shadow(26, 88, 102, 5)
    # Three stacked tiers of sunlit inner vaults
    for row_y, count in ((98, 6), (122, 8), (146, 8)):
        for i in range(count):
            ax = 34 + i * 16.5
            if ax > 162:
                continue
            b.arch(ax, row_y, 11, 18, "#6E5242")
            b.arch(ax + 1.5, row_y + 2, 8, 15, "#FFE2A2", a=0.55, is_lit=True)
    b.foliage(164, 158, 14, 14, "#405E46", "#648A5E", "#98B680")
    return b.to_dict()


def _mount_fuji_pagoda() -> dict[str, Any]:
    b = BuildingCanvas("mount_fuji_pagoda", "Fuji Pagoda", "landmark", ["rural"], "JP", "park")
    # Iconic volcanic snow-capped cone
    b.path("M20,172Q72,118,86,68L114,68Q128,118,180,172Z", grad=lin_grad(20, 68, 180, 172, "#5E6E96", "#3E4A72"))
    b.path("M86,68L114,68Q119,86,126,98L112,92L100,102L88,90L74,98Q81,86,86,68Z", "#FAF8F6")
    # Five-story vermilion pagoda foreground-left
    px = 58
    for tier in range(5):
        ty = 152 - tier * 18
        tw = 36 - tier * 3.8
        b.rect(px - tw * 0.34, ty, tw * 0.68, 14, "#C84E3C")
        b.poly([(px - tw * 0.62, ty + 2), (px, ty - 8), (px + tw * 0.62, ty + 2)], "#384050")
        b.rect(px - 2.5, ty + 4, 5, 5, "#FFEEA8", a=0.82, is_lit=True)
    b.rect(px - 1.2, 56, 2.4, 24, "#D9B266")
    # Cherry blossom foreground framing
    b.foliage(146, 146, 26, 22, "#D68AA2", "#EEA8BC", "#FCE0E8", blossom="#FFF0F4")
    return b.to_dict()


def _sagrada_spires() -> dict[str, Any]:
    b = BuildingCanvas("sagrada_spires", "Sandstone Spires", "landmark", ["urban"], "ES", "library")
    b.two_plane_wall(50, 96, 78, 26, GROUND_Y - 96, "#D8AA7E", texture="stone", seed=22)
    # Four sculpted organic Catalan bell towers
    towers = [(60, 114, 16, "#E2B688"), (82, 134, 18, "#D4A274"), (108, 138, 18, "#CE9A6E"), (130, 116, 16, "#BA8862")]
    for tx, th, tw, col in towers:
        top_y = GROUND_Y - th
        b.path(f"M{tx - tw * 0.5},{GROUND_Y - 68}Q{tx - tw * 0.42},{top_y + 18},{tx},{top_y}Q{tx + tw * 0.42},{top_y + 18},{tx + tw * 0.5},{GROUND_Y - 68}Z", col)
        b.ellipse(tx, top_y - 3, 4.5, 4.5, "#E4B852")
        b.ellipse(tx, top_y - 3, 6.0, 6.0, "#FFEEA8", a=0.58, is_lit=True)
        for vy in (top_y + 24, top_y + 40):
            b.rect(tx - 1.5, vy, 3, 9, "#5C4034")
    # Glowing stained rose window
    b.ellipse(98, 128, 11, 11, "#E89852", is_lit=True)
    b.ellipse(98, 128, 6, 6, "#FFF2B8", is_lit=True)
    b.arch(86, 146, 24, 26, "#5C4034")
    return b.to_dict()


def _parthenon_acropolis() -> dict[str, Any]:
    b = BuildingCanvas("parthenon_acropolis", "Acropolis Temple", "landmark", ["rural", "urban"], "GR", "library")
    # Rocky limestone plateau plinth
    b.poly([(14, 172), (24, 142), (176, 142), (186, 172)], grad=lin_grad(14, 142, 186, 172, "#C2B09C", "#8A7868"))
    # Stepped marble stylobate
    for st in range(3):
        b.rect(36 - st * 4, 134 + st * 4, 128 + st * 8, 4.5, "#EFE4D2")
    # Inner cella warm glow & fluted Doric colonnade
    b.rect(48, 82, 104, 52, "#7C6458")
    b.rect(58, 92, 84, 38, "#FFE6A0", a=0.52, is_lit=True)
    for i in range(8):
        cx = 40 + i * 16.5
        b.rect(cx, 78, 7.5, 56, grad=lin_grad(cx, 78, cx + 7.5, 78, "#FAF2E4", "#C8B8A4"))
    # Entablature & classical triangular pediment
    b.rect(36, 68, 128, 11, "#E6D8C4")
    b.poly([(32, 68), (100, 40), (168, 68)], grad=lin_grad(32, 40, 168, 68, "#F8F0E2", "#CFC0AC"))
    return b.to_dict()


def _marina_skyline_sail() -> dict[str, Any]:
    b = BuildingCanvas("marina_skyline_sail", "Sky Deck", "landmark", ["urban"], "SG", "office")
    b.water_pool(100, 164, 86, 9, "#4888A2")
    # Three modern curved glass hotel towers
    for tx in (44, 88, 132):
        b.path(f"M{tx},156L{tx + 12},64L{tx + 28},64L{tx + 34},156Z", grad=lin_grad(tx, 64, tx + 34, 156, "#6EA2B2", "#3A5A6C"))
        for wy in range(74, 148, 14):
            b.rect(tx + 13, wy, 12, 4.5, "#FFF0B8", a=0.72, is_lit=True)
    # Sculpted cantilevered sky-deck boat spanning all three towers
    b.path("M28,64L174,56L164,70L34,70Z", grad=lin_grad(28, 56, 174, 70, "#E4D8CC", "#9C928C"))
    b.rect(34, 58, 128, 4.5, "#74B8C4", rx=2.0)
    b.ellipse(166, 56, 4.0, 4.0, "#FFEEA8", is_lit=True)
    return b.to_dict()


def _machu_picchu_terrace() -> dict[str, Any]:
    b = BuildingCanvas("machu_picchu_terrace", "Andean Terrace", "landmark", ["rural"], "PE", "park")
    # Layered craggy misty Andean peaks behind terraces
    b.path("M64,132Q92,76,112,56Q134,84,158,132Z", grad=lin_grad(64, 56, 158, 132, "#6E9082", "#4B685E"))
    b.path("M110,124Q132,62,146,32Q156,42,164,58Q174,80,192,124Z", grad=lin_grad(110, 32, 192, 124, "#547664", "#344E46"))
    # Soft drifting cloud mist ribbon separating peaks & citadel
    b.ellipse(132, 102, 58, 10, "#EFEAE0", a=0.42)
    # Stepped emerald-moss agricultural terraces
    terraces = [
        (24, 154, 152, 18, "#547A4E"),
        (34, 138, 132, 18, "#628A56"),
        (46, 122, 108, 18, "#729A62"),
        (60, 108, 82, 16, "#82AA6E"),
    ]
    for tx, ty, tw, th, col in terraces:
        b.rect(tx, ty, tw, th, col, rx=2.0)
        b.rect(tx, ty + th - 6, tw, 6, "#9C9286")
    # Granite citadel structures perched atop upper terrace
    for sx, sw, sh in ((66, 20, 18), (94, 24, 22), (124, 16, 15)):
        b.rect(sx, 108 - sh, sw, sh, "#CFC6BA")
        b.poly([(sx - 2, 108 - sh), (sx + sw * 0.5, 108 - sh - 8), (sx + sw + 2, 108 - sh)], "#A69E92")
        b.rect(sx + sw * 0.35, 108 - sh * 0.55, 4.5, 6.5, "#FFE598", a=0.72, is_lit=True)
    return b.to_dict()
