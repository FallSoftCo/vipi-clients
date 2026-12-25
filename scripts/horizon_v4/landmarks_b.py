"""World Landmarks Wave 6 (#31–#36) — lineless Monument Valley x Ghibli icons."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, lin_grad


def build_landmarks_b() -> list[dict[str, Any]]:
    return [
        _colosseum_arches(),
        _mount_fuji_pagoda(),
        _sagrada_spires(),
        _parthenon_acropolis(),
        _marina_skyline_sail(),
        _machu_picchu_terrace(),
    ]


def _colosseum_arches() -> dict[str, Any]:
    b = BuildingCanvas("colosseum_arches", "Colosseum", "landmark", ["urban"], "IT", "park")
    # Warm exposed Roman brick & tufa inner arena wall visible along ruined diagonal break
    b.path("M28,172L28,74L114,74L130,86L146,104L170,122L170,172Z", grad=lin_grad(28, 74, 170, 172, "#C48A68", "#8A5E4B"))
    # Outer iconic stepped travertine marble amphitheater shell curving from bright left to shaded right
    b.path(
        "M20,172L20,66L114,66L116,90L138,94L142,118L162,122L166,144L178,146L178,172Z",
        grad=lin_grad(20, 66, 178, 172, "#F2DFBE", "#B49474"),
    )
    # Recessed lower travertine Roman cobblestone podium & shadow lip
    b.rect(18, 166, 162, 6.0, "#8E7866", rx=0.6)
    b.rect(18, 165.0, 162, 1.6, "#DFCCB2", a=0.72)
    # Upper 4th-story attic wall (x=20..114, y=66..90) with square windows & velarium mast corbels
    b.rect(20, 66, 94, 2.8, "#F8EBD0")
    b.rect(20, 68.8, 94, 2.4, "#5A4236", a=0.32)
    for wx in range(28, 108, 13):
        b.rect(wx, 75, 5.2, 6.2, "#4B3830", rx=0.5)
        b.rect(wx - 2.6, 70.6, 1.8, 3.0, "#D8C2A2", rx=0.4)
        b.rect(wx + 6.0, 70.6, 1.8, 3.0, "#D8C2A2", rx=0.4)
    # Horizontal projecting travertine cornice bands & drop shadows between all 3 arcade tiers
    for cy, cw in ((90, 96), (116, 122), (142, 146)):
        b.rect(20, cy, cw, 3.2, "#F8EAD0")
        b.rect(20, cy + 3.2, cw, 2.2, "#3D2A24", a=0.30)
    # Three stacked tiers of deeply vaulted Roman arcades with engaged half-columns & uplight!
    tiers = [
        (95.0, 7, 114.0),   # 3rd story (Corinthian)
        (121.0, 9, 138.0),  # 2nd story (Ionic)
        (147.0, 10, 162.0), # 1st story (Doric)
    ]
    for row_y, count, max_x in tiers:
        for i in range(count):
            ax = 27.0 + i * 14.2
            if ax + 9.2 > max_x + 12.0:
                continue
            # Deep shaded vaulted arch recess
            b.arch(ax, row_y, 9.2, 19.0, "#5E4337")
            b.arch(ax + 1.2, row_y + 1.6, 6.8, 17.4, "#3F2B24")
            # Warm golden Roman floodlight rising softly from arch floor in Blue Hour
            b.arch(ax + 1.2, row_y + 2.0, 6.8, 16.8, grad=lin_grad(ax, row_y + 2.0, ax, row_y + 19.0, "#D98E44", "#FFE8A8", 0.28, 0.86), is_lit=True)
            # Engaged travertine half-column pilaster flanking each arch
            b.rect(ax - 3.2, row_y - 1.0, 2.6, 20.6, "#EDE0C6", a=0.80)
            b.rect(ax - 3.6, row_y - 1.4, 3.4, 1.8, "#F8EAD0", rx=0.3)
    # Ruined brick arches peeking on far right diagonal break
    for rx, ry in ((144, 106), (156, 128)):
        b.arch(rx, ry, 7.6, 12.0, "#523830", a=0.80)
    # Flanking iconic Roman umbrella stone pine (left, clear of lit arches!) & slender cypresses (right)
    b.rect(10.0, 134, 2.8, 38, "#4A342A")
    b.foliage(11.4, 129, 11.5, 8.5, "#2D4A36", "#4B724A", "#82A86C", seed=31)
    for tx in (177, 185):
        b.rect(tx - 1.0, 158, 2.0, 14, "#3A2C26")
        b.path(f"M{tx:.1f},134.0Q{tx - 5.2:.1f},149.0,{tx - 3.2:.1f},160.0L{tx + 3.2:.1f},160.0Q{tx + 5.2:.1f},149.0,{tx:.1f},134.0Z", "#2B4A34")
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
