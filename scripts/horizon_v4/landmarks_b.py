"""World Landmarks Wave 6 (#31–#36) — lineless Monument Valley x Ghibli icons."""

from __future__ import annotations

import math
from typing import Any

from .builder import BuildingCanvas, GROUND_Y, lin_grad, rad_grad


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
    # Graceful concave volcanic Mount Fuji cone (sunlit lavender-blue left, deep indigo right)
    b.path("M14,172Q74,122,94,66L118,66Q138,122,190,172Z", grad=lin_grad(14, 66, 190, 172, "#6E79A4", "#323B60"))
    # Subtle sunlit rose-lavender west flank sheen
    b.path("M14,172Q74,122,94,66L104,66Q92,118,64,172Z", "#8C8EB8", a=0.22)
    # Sculpted wind-streaked snowcap fingers & crisp crater rim
    b.path("M94,66L118,66Q124,84,134,100L121,93L114,104L106,91L98,103L90,92L79,101Q88,83,94,66Z", "#FAF7F5")
    b.path("M108,66L118,66Q124,84,134,100L121,93L114,104L110,84Z", "#D8E0EE", a=0.65)
    # Soft ukiyo-e feathered cloud mist wisps curling across Fuji's waist (zero clipped ellipse!)
    b.path("M66,144Q88,136,112,140Q132,134,154,142Q138,148,112,146Q84,150,66,144Z", "#F4E6E8", a=0.26)
    # Dressed stone Chureito pagoda base terrace plinth with masonry seams
    b.rect(34, 158, 42, 14, "#8E847E", rx=1.0)
    b.rect(33, 156.6, 44, 2.2, "#CEC4BA", rx=0.6)
    for bx in (42, 54, 66):
        b.rect(bx, 160, 0.9, 12, "#625A58", a=0.38)
    b.rect(34, 165, 42, 0.9, "#625A58", a=0.38)
    # Five-story vermilion Chureito pagoda with sweeping upturned slate roofs & balconies
    px = 55.0
    for tier in range(5):
        ty = 144.0 - tier * 17.5
        tw = 36.0 - tier * 3.8
        # Vermilion core body with crisp white plaster recessed panel & glowing window
        b.rect(px - tw * 0.34, ty, tw * 0.68, 13.0, grad=lin_grad(px - tw * 0.34, ty, px + tw * 0.34, ty, "#DE563E", "#9C3226"))
        b.rect(px - tw * 0.24, ty + 2.6, tw * 0.48, 8.2, "#F2EAE0", a=0.72)
        b.rect(px - 2.8, ty + 3.8, 5.6, 6.2, "#382824")
        b.rect(px - 2.2, ty + 4.4, 4.4, 5.0, "#FFEEA8", a=0.90, is_lit=True)
        b.rect(px - 0.35, ty + 3.8, 0.7, 6.2, "#382824", is_lit=True)
        # Carved dark balcony balustrade
        b.rect(px - tw * 0.42, ty + 11.4, tw * 0.84, 1.8, "#3B2824", rx=0.4)
        # Sweeping upturned charcoal-slate tiled eaves & tiny hanging bronze furin bells
        ew = tw * 0.72
        b.path(
            f"M{px - ew:.1f},{ty + 2.2:.1f}Q{px - ew * 0.46:.1f},{ty - 1.4:.1f},{px:.1f},{ty - 6.6:.1f}"
            f"Q{px + ew * 0.46:.1f},{ty - 1.4:.1f},{px + ew:.1f},{ty + 2.2:.1f}"
            f"Q{px:.1f},{ty + 0.6:.1f},{px - ew:.1f},{ty + 2.2:.1f}Z",
            grad=lin_grad(px - ew, ty - 6.6, px + ew, ty + 2.2, "#4B5568", "#272D3B"),
        )
        b.rect(px - ew * 0.90, ty + 2.2, 1.0, 2.2, "#C69F4E")
        b.rect(px + ew * 0.90 - 1.0, ty + 2.2, 1.0, 2.2, "#C69F4E")
    # Ornate gilded sorin spire finial with stacked rings (kurin)
    b.rect(px - 2.2, 61.5, 4.4, 4.0, "#C9A04A", rx=0.6)
    b.rect(px - 0.9, 44.0, 1.8, 18.0, "#D9B45C")
    for ry in (47.0, 50.2, 53.4, 56.6, 59.8):
        b.rect(px - 2.4, ry, 4.8, 1.1, "#E8C872", rx=0.4)
    # Dark-barked foreground cherry-blossom (sakura) tree framing right corner
    b.rect(152.0, 142, 4.4, 30, "#432F2B")
    b.beam(153.2, 148, 138.0, 132, 2.6, "#4E3630")
    b.beam(155.0, 146, 170.0, 134, 2.4, "#3A2825")
    b.foliage(139, 130, 17, 13, "#C4708C", "#E89CB4", "#F9D6E2", blossom="#FFF0F5", seed=32)
    b.foliage(166, 132, 16, 12, "#BE6A86", "#E496AE", "#F6D0DE", blossom="#FFEEF4", seed=35)
    b.foliage(152, 120, 19, 14, "#CE7A96", "#F0A8BE", "#FCE0EA", blossom="#FFF4F7", seed=38)
    # Subtle drifting sakura petals floating on dusk breeze
    for sx, sy in ((118, 126), (124, 142), (108, 152)):
        b.ellipse(sx, sy, 1.5, 0.9, "#FCE0E8", a=0.85)
    return b.to_dict()


def _sagrada_tower(b: BuildingCanvas, cx: float, base_y: float, h: float, w: float, col: str, mosaic_col: str, lit_a: float = 0.72) -> None:
    """Organic parabolic Gaudí bell tower with vertical flutes, acoustic slits & trencadis mosaic crown."""
    top_y = base_y - h
    b.path(
        f"M{cx - w * 0.50:.1f},{base_y:.1f}Q{cx - w * 0.44:.1f},{top_y + h * 0.34:.1f},{cx - w * 0.22:.1f},{top_y + 10.0:.1f}"
        f"Q{cx:.1f},{top_y:.1f},{cx + w * 0.22:.1f},{top_y + 10.0:.1f}"
        f"Q{cx + w * 0.44:.1f},{top_y + h * 0.34:.1f},{cx + w * 0.50:.1f},{base_y:.1f}Z",
        grad=lin_grad(cx - w * 0.5, top_y, cx + w * 0.5, base_y, col, "#9C704E"),
    )
    # Subtle vertical stone ribs flanking acoustic louver openings
    for rx in (-w * 0.26, w * 0.26):
        b.rect(cx + rx - 0.5, top_y + 16, 1.0, h - 18, "#6E4A36", a=0.42)
    # Rhythmic stacked acoustic louver slits with warm golden interior glow at Blue Hour
    y = top_y + 18.0
    while y < base_y - 10.0:
        b.rect(cx - 1.6, y, 3.2, 5.4, "#4A3228", rx=0.6)
        b.rect(cx - 1.0, y + 0.6, 2.0, 4.2, "#FFD888", a=lit_a, is_lit=True)
        y += 8.6
    # Vibrant Venetian-mosaic trencadis mitre finial & star crown
    b.glow_halo(cx, top_y - 2.0, 10.5, "#FFE8A0", "#E88E38", 0.46)
    b.ellipse(cx, top_y + 4.0, w * 0.28, 3.0, "#EFE6D8")
    b.poly([(cx - w * 0.22, top_y + 2.8), (cx, top_y - 8.2), (cx + w * 0.22, top_y + 2.8)], mosaic_col)
    b.ellipse(cx, top_y - 9.0, 2.8, 2.8, "#F2C85B")
    b.rect(cx - 0.6, top_y - 14.5, 1.2, 6.0, "#F4D47A")
    b.rect(cx - 2.6, top_y - 12.2, 5.2, 1.2, "#F4D47A")


def _sagrada_spires() -> dict[str, Any]:
    b = BuildingCanvas("sagrada_spires", "Sandstone Spires", "landmark", ["urban"], "ES", "library")
    # Rear sculpted emerald cypress pinnacle (Tree of Life) centered behind Nativity facade
    b.rect(94.5, 86, 5.0, 24, "#D6AA7E")
    b.path("M97.0,56.0Q87.5,72.0,91.0,90.0L103.0,90.0Q106.5,72.0,97.0,56.0Z", "#2E6A52")
    b.path("M97.0,59.0Q91.0,73.0,93.2,88.0L97.4,88.0Q97.6,73.0,97.0,59.0Z", "#4D9470", a=0.72)
    b.ellipse(97.0, 54.0, 2.4, 2.4, "#F2C85B")
    # Four iconic organic Catalan parabolic bell towers with mosaic trencadis crowns
    _sagrada_tower(b, 58, 114, 72, 15.0, "#E8BA8C", "#C84B3E", 0.68)
    _sagrada_tower(b, 80, 114, 90, 17.0, "#DFAD7E", "#2C6B8A", 0.76)
    _sagrada_tower(b, 114, 114, 92, 17.0, "#D49E72", "#3A7E64", 0.76)
    _sagrada_tower(b, 136, 114, 70, 15.0, "#C48E66", "#D98A32", 0.64)
    # Main Nativity honey-ochre limestone facade & shaded right return wall
    b.two_plane_wall(46, 102, 92, 24, GROUND_Y - 102, "#D8A87A", texture="stone", plinth=False, seed=22)
    # Sculpted Catalan stepped cresting & side turret finials breaking up flat roof line!
    for cx, cw, ch, col in ((49, 10, 8, "#E2B68A"), (65, 12, 7, "#D9AA7E"), (80, 14, 9, "#E4B88C"), (97, 14, 11, "#E8BC90"), (114, 14, 9, "#CFA074"), (130, 10, 7, "#C6946A")):
        b.poly([(cx - cw * 0.5, 102.6), (cx, 102.6 - ch), (cx + cw * 0.5, 102.6)], col)
    b.rect(45, 164, 118, 8.0, "#9E7858")
    b.rect(45, 163.0, 118, 1.8, "#E8C8A2", a=0.65)
    # Flanking sculpted tall narrow Gothic lancet slits on upper sandstone shoulders
    for lx in (58, 123):
        b.arch(lx, 109, 6.2, 16.0, "#50352A")
        b.arch(lx + 1.0, 110.2, 4.2, 13.8, "#FFCF78", a=0.72, is_lit=True)
    # Three steep pointed Gothic-Modernist portal gables (Charity, Hope, Faith)
    for gx, gw, gh, col in ((64, 22, 26, "#E2B486"), (92, 34, 38, "#ECD0A4"), (120, 22, 26, "#D4A074")):
        b.poly([(gx - gw * 0.5, 146), (gx, 146 - gh), (gx + gw * 0.5, 146)], col)
        b.poly([(gx - gw * 0.5 + 3.0, 146), (gx, 146 - gh + 5.5), (gx + gw * 0.5 - 3.0, 146)], "#7D543C", a=0.38)
        b.rect(gx - 0.8, 146 - gh - 4.0, 1.6, 5.0, "#E6BE64")
    # Deep recessed arched central & flanking portal doorways
    for dx, dw, dh in ((57, 14, 26), (80, 24, 34), (113, 14, 26)):
        b.arch(dx, GROUND_Y - dh, dw, dh, "#4A3026")
        b.arch(dx + 2.0, GROUND_Y - dh + 3.0, dw - 4.0, dh - 3.0, "#FFD888", a=0.42 if dw < 20 else 0.60, is_lit=True)
    # Jewel-toned radial stained-glass rose window glowing brilliantly at Blue Hour
    b.ellipse(92, 124, 10.6, 10.6, "#5C3C2E")
    b.glow_halo(92, 124, 20.0, "#FFD888", "#E87A3E", 0.52)
    b.ellipse(92, 124, 8.8, 8.8, grad=rad_grad(92, 124, 9.0, "#FFF6C4", "#E8683C", 0.96, 0.84), is_lit=True)
    b.ellipse(92, 124, 8.6, 8.6, "#D8824A", a=0.72)
    b.ellipse(92, 124, 4.6, 4.6, "#4A9E96", a=0.80)
    b.ellipse(92, 124, 4.6, 4.6, "#FFF2B8", a=0.72, is_lit=True)
    # Crisp dark stone rose tracery spokes redrawn on BOTH day & Blue Hour
    for is_l in (False, True):
        for ang_d in (0, 45, 90, 135):
            dx_s, dy_s = math.cos(math.radians(ang_d)) * 8.4, math.sin(math.radians(ang_d)) * 8.4
            b.beam(92 - dx_s, 124 - dy_s, 92 + dx_s, 124 + dy_s, 0.9, "#4B3026", a=0.88, is_lit=is_l)
    # Narrow Gothic lancet side return wall window for 3D depth
    b.arch(144, 122, 9.0, 24.0, "#46302A")
    b.arch(145.4, 123.6, 6.2, 20.8, "#F2B658", a=0.72, is_lit=True)
    return b.to_dict()


def _parthenon_acropolis() -> dict[str, Any]:
    b = BuildingCanvas("parthenon_acropolis", "Acropolis Temple", "landmark", ["rural", "urban"], "GR", "library")
    # Craggy sunlit-and-shaded Acropolis limestone cliff plateau
    b.path("M10,172L18,150Q26,141,38,142L162,142Q174,141,182,150L190,172Z", grad=lin_grad(10, 142, 190, 172, "#C4B29C", "#7C6B5E"))
    # Sculpted rock cleavage facets catching directional top-left sunlight
    b.poly([(18, 172), (32, 142), (62, 142), (50, 172)], "#D4C2AC", a=0.38)
    b.poly([(136, 142), (168, 142), (182, 172), (144, 172)], "#5C4E46", a=0.38)
    b.poly([(82, 142), (108, 142), (100, 172), (76, 172)], "#A4927E", a=0.28)
    # Sparse Mediterranean olive-sage scrub tufts clinging to cliff base
    b.foliage(26, 163, 9, 6.5, "#3A5440", "#5C7D56", "#92AE7E", seed=34)
    b.foliage(172, 164, 9, 6.0, "#344C3A", "#52704D", "#86A074", seed=37)
    # 3-stepped Pentelic marble stylobate platform
    for st in range(3):
        sx = 34 - st * 4.0
        sy = 130.0 + st * 4.0
        sw = 132.0 + st * 8.0
        b.rect(sx, sy, sw, 4.2, "#ECE0CC" if st % 2 == 0 else "#DFD2BC", rx=0.4)
        b.rect(sx, sy, sw, 1.0, "#FFF9EE", a=0.72)
    # Recessed inner cella sanctuary wall + 7 inter-column floodlight glow bays (columns stay razor-sharp!)
    b.rect(45, 76, 110, 54, "#6C564C")
    for i in range(7):
        gx = 42.0 + i * 16.57 + 3.4
        gw = 16.57 - 6.8
        b.rect(gx, 78.0, gw, 51.6, grad=lin_grad(gx, 78.0, gx, 129.6, "#C98440", "#FFE6A2", 0.30, 0.84), is_lit=True)
    # 8 graceful slightly-tapered fluted Doric columns with echinus & abacus capitals
    for i in range(8):
        cx = 42.0 + i * 16.57
        b.poly(
            [(cx - 3.6, 130.0), (cx + 3.6, 130.0), (cx + 2.9, 77.5), (cx - 2.9, 77.5)],
            grad=lin_grad(cx - 3.6, 77.5, cx + 3.6, 130.0, "#FAF2E2", "#C0AE9A"),
        )
        # Subtle vertical Doric flute groove lines
        b.rect(cx - 1.1, 79.0, 0.8, 49.5, "#8E7B6A", a=0.28)
        b.rect(cx + 0.9, 79.0, 0.8, 49.5, "#FFF9EE", a=0.24)
        # Carved Doric echinus cushion & square abacus block
        b.poly([(cx - 4.4, 75.0), (cx + 4.4, 75.0), (cx + 3.0, 77.8), (cx - 3.0, 77.8)], "#EFE2CE")
        b.rect(cx - 4.6, 73.2, 9.2, 2.0, "#FAF2E4", rx=0.3)
    # Cast shadow beneath architrave onto column tops
    b.rect(35, 72.6, 130, 2.4, "#3A2B26", a=0.28)
    # Entablature: architrave + rhythmic triglyph/metope frieze + cornice
    b.rect(35, 68.0, 130, 4.8, "#E8DAC4")
    b.rect(35, 62.6, 130, 5.4, "#F2E6D2")
    for tx in range(38, 160, 11):
        b.rect(tx, 63.0, 4.2, 4.6, "#C4B29C")
        b.rect(tx + 1.0, 63.2, 0.7, 4.2, "#8C7B6A", a=0.45)
        b.rect(tx + 2.5, 63.2, 0.7, 4.2, "#8C7B6A", a=0.45)
    b.rect(32, 60.4, 136, 2.6, "#FAF2E4", rx=0.4)
    # Classical triangular pediment with recessed tympanum & carved sculptural relief group
    b.poly([(29, 61.0), (100, 34.0), (171, 61.0)], grad=lin_grad(29, 34, 171, 61, "#FAF2E4", "#C8B8A2"))
    b.poly([(41, 58.8), (100, 38.6), (159, 58.8)], "#9E8A78")
    b.poly([(43, 58.8), (100, 40.0), (157, 58.8)], "#867264", a=0.72)
    # Subtle classical marble pediment sculptural frieze (Athena center & flanking draped figures)
    for fx, fw, fh in ((100, 5.2, 11.4), (89, 4.4, 9.2), (111, 4.4, 9.2), (77, 4.2, 6.8), (123, 4.2, 6.8)):
        b.poly([(fx - fw * 0.52, 58.6), (fx - fw * 0.28, 58.6 - fh * 0.76), (fx + fw * 0.28, 58.6 - fh * 0.76), (fx + fw * 0.52, 58.6)], "#E6D8C2", a=0.78)
        b.ellipse(fx, 58.6 - fh * 0.90, 1.5, 1.5, "#EFE2CC", a=0.82)
    # Subtle pediment golden uplight at Blue Hour
    b.poly([(43, 58.8), (100, 40.0), (157, 58.8)], "#FFE4A2", a=0.18, is_lit=True)
    # Three classical acroterion finial ornaments crowning roof ridge & corners
    for ax, ay in ((100, 32.0), (31, 58.8), (169, 58.8)):
        b.ellipse(ax, ay, 2.2, 3.0, "#EFE2CC")
    return b.to_dict()


def _marina_skyline_sail() -> dict[str, Any]:
    b = BuildingCanvas("marina_skyline_sail", "Sky Deck", "landmark", ["urban"], "SG", "office")
    # Shimmering Marina Bay water pool + golden tower reflections at Blue Hour
    b.water_pool(100, 165, 88, 9.5, "#3A7E9A")
    for rx, rw in ((46, 16), (92, 18), (138, 16)):
        b.rect(rx, 161.8, rw, 1.5, "#FFE296", a=0.38, rx=0.7, is_lit=True)
        b.rect(rx + 2, 165.4, rw * 0.72, 1.3, "#78DCE6", a=0.30, rx=0.6, is_lit=True)
    # Sleek waterfront granite promenade podium & glowing glass lobby atrium
    b.rect(26, 148, 148, 12, "#8C98A4", rx=1.0)
    b.rect(26, 147.2, 148, 1.6, "#DAE2E8", a=0.75)
    for ax in (36, 80, 124):
        b.rect(ax, 150.2, 34, 8.2, "#324658", rx=0.8)
        b.rect(ax + 1.0, 151.0, 32, 6.6, grad=lin_grad(ax, 151, ax, 157, "#FFF0B8", "#E89242"), a=0.80, is_lit=True)
        for is_l in (False, True):
            for mx in (8.5, 17.0, 25.5):
                b.rect(ax + mx, 150.2, 0.9, 8.2, "#2A3642", a=0.85, is_lit=is_l)
    # Three iconic leaning curved paired hotel towers (Safdie A-frame silhouettes!)
    for tidx, tx in enumerate((38.0, 82.0, 126.0)):
        # Sloping west glass face (sunlit teal-blue) & shaded east tower leg
        b.path(f"M{tx:.1f},150.0Q{tx + 10.0:.1f},106.0,{tx + 14.0:.1f},64.0L{tx + 28.0:.1f},64.0L{tx + 34.0:.1f},150.0Z",
               grad=lin_grad(tx, 64, tx + 34, 150, "#6DA2B4", "#36566A"))
        b.path(f"M{tx + 22.0:.1f},64.0L{tx + 28.0:.1f},64.0L{tx + 34.0:.1f},150.0L{tx + 25.0:.1f},150.0Z", "#2C4658", a=0.68)
        # Subtle curved sky-tower spine rib & horizontal balcony louvers
        b.beam(tx + 14.0, 64.0, tx + 2.0, 148.0, 1.4, "#A6CFD8", a=0.55)
        for row_i, wy in enumerate(range(70, 146, 8)):
            t = (wy - 64.0) / 86.0
            lx = tx + 13.8 * (1.0 - t * 0.72)
            lw = 13.0 + t * 11.0
            b.rect(lx, wy, lw, 1.2, "#293F50", a=0.52)
            # Varied warm-amber & soft-ice hotel suite illumination in Blue Hour
            for col_i in range(3):
                if (row_i + col_i + tidx) % 4 == 0:
                    continue
                sw = (lw - 3.0) / 3.0
                sx = lx + col_i * (sw + 1.0)
                sc = "#FFEFA8" if (row_i + tidx + col_i) % 3 != 0 else "#AEE8F0"
                b.rect(sx, wy + 1.8, sw, 4.2, sc, a=0.72, rx=0.4, is_lit=True)
    # Sculpted rooftop tropical palm silhouettes peeking along SkyPark garden deck
    for px in (46, 62, 102, 122, 148):
        b.rect(px - 0.6, 51.0, 1.2, 6.0, "#384E44")
        b.foliage(px, 49.4, 5.0, 3.6, "#2A5440", "#4A845C", "#82B87A", seed=px)
    # Soaring cantilevered Marina Bay Sands SkyPark vessel with upward prow!
    b.path("M20,62.0Q98,59.0,180,52.0Q176,63.0,164,66.0L28,66.0Q21,65.5,20,62.0Z",
           grad=lin_grad(20, 52, 180, 66, "#EFE7DC", "#8F8A8C"))
    # Glowing aquamarine rooftop infinity-pool glass edge
    b.rect(30, 58.6, 130, 3.6, "#5EC8D4", rx=1.4)
    b.rect(30, 58.6, 130, 1.6, "#A6F6FF", a=0.68, rx=0.8, is_lit=True)
    # Warm champagne under-deck uplights & dramatic SkyPark prow beacon
    for lx in range(34, 162, 16):
        b.ellipse(lx, 65.8, 1.4, 1.0, "#FFEEA8", a=0.80, is_lit=True)
    b.glow_halo(177, 52.4, 11.0, "#FFF2C0", "#72E2EC", 0.56)
    b.ellipse(177, 52.4, 2.2, 2.2, "#FFF8DE", is_lit=True)
    return b.to_dict()


def _machu_picchu_terrace() -> dict[str, Any]:
    b = BuildingCanvas("machu_picchu_terrace", "Andean Terrace", "landmark", ["rural"], "PE", "park")
    # Secondary misty Andean ridge peak grounded solidly behind left-center terraces
    b.path("M20,172Q58,92,86,62Q112,88,144,172Z", grad=lin_grad(20, 62, 144, 172, "#6E9282", "#3A544B"))
    # Iconic soaring Huayna Picchu granite spire grounded cleanly to y=172!
    b.path("M92,172Q120,76,142,30Q154,38,164,58Q178,94,192,172Z", grad=lin_grad(92, 30, 192, 172, "#5D806C", "#2A403A"))
    b.path("M142,30Q146,58,144,96L120,152L96,172Q122,76,142,30Z", "#7CA086", a=0.34)
    b.path("M142,30Q154,38,164,58Q178,94,192,172L152,172Q148,88,142,30Z", "#243632", a=0.34)
    # Soft billowing rounded Andean cloud wisps curling softly behind citadel (zero sharp leaf tips!)
    b.ellipse(122, 86, 22, 5.5, "#F2ECE4", a=0.22)
    b.ellipse(134, 83, 14, 4.5, "#F6F1EA", a=0.20)
    b.ellipse(152, 74, 16, 4.2, "#F6F1EA", a=0.18)
    # Five sweeping stepped curved Inca agricultural terraces (andenes) with dry-stone walls
    terraces = [
        (16, 158, 168, 14, "#4C7246"),
        (26, 144, 148, 14, "#5A824F"),
        (36, 130, 128, 14, "#689258"),
        (46, 116, 108, 14, "#76A060"),
        (56, 103, 88, 13, "#86AE6C"),
    ]
    for tidx, (tx, ty, tw, th, grass_col) in enumerate(terraces):
        # Lush emerald grass terrace cap
        b.rect(tx, ty, tw, th, grass_col, rx=1.4)
        b.rect(tx, ty, tw, 2.2, "#9EC67E", a=0.58, rx=0.8)
        # Weathered ashlar grey Inca dry-stone retaining wall with subtle masonry seams
        wy = ty + 4.4
        wh = th - 4.4
        b.rect(tx + 0.4, wy, tw - 0.8, wh, "#9C9288")
        b.rect(tx + tw * 0.65, wy, tw * 0.35 - 0.4, wh, "#766D66", a=0.45)
        for sx in range(int(tx + 10), int(tx + tw - 8), 16):
            b.rect(sx, wy + 1.0, 0.9, wh - 2.0, "#645C56", a=0.38)
        # Cast shadow under grass lip
        b.rect(tx + 0.4, wy, tw - 0.8, 1.8, "#3B3430", a=0.28)
    # Central stepped granite Inca stairway spine ascending the terraces
    for si in range(5):
        sy = 160 - si * 13.5
        sx = 94 - si * 1.4
        b.rect(sx, sy, 12, 12, "#C2B8AC", rx=0.4)
        b.rect(sx, sy + 3.0, 12, 1.2, "#7C746C", a=0.50)
        b.rect(sx, sy + 7.0, 12, 1.2, "#7C746C", a=0.50)
    # Authentic granite Inca citadel huts (wayrona) with trapezoidal windows & golden ichu-thatch roofs
    for sx, sw, sh in ((62, 20, 16), (88, 26, 20), (120, 16, 13)):
        hy = 103.0 - sh
        # Ashlar grey Inca granite wall
        b.rect(sx, hy, sw, sh, "#CFC6BA")
        b.rect(sx + sw * 0.68, hy, sw * 0.32, sh, "#A49A90", a=0.65)
        # Classic Inca trapezoidal doorway glowing warmly at Blue Hour
        dw_b = 5.4 if sw >= 20 else 4.2
        dw_t = dw_b * 0.68
        dh = sh * 0.56
        cx_d = sx + sw * 0.44
        b.poly([(cx_d - dw_b * 0.5, 103.0), (cx_d - dw_t * 0.5, 103.0 - dh), (cx_d + dw_t * 0.5, 103.0 - dh), (cx_d + dw_b * 0.5, 103.0)], "#3E322C")
        b.poly([(cx_d - dw_b * 0.36, 102.6), (cx_d - dw_t * 0.36, 103.4 - dh), (cx_d + dw_t * 0.36, 103.4 - dh), (cx_d + dw_b * 0.36, 102.6)], "#FFE6A0", a=0.82, is_lit=True)
        # Peaked golden ichu-thatch pitched roof with overhanging eaves
        b.poly([(sx - 2.6, hy + 1.0), (sx + sw * 0.5, hy - 9.0), (sx + sw + 2.6, hy + 1.0)],
               grad=lin_grad(sx - 2.6, hy - 9.0, sx + sw + 2.6, hy + 1.0, "#C9A268", "#8C6A42"))
        b.poly([(sx - 2.6, hy + 1.0), (sx + sw + 2.6, hy + 1.0), (sx + sw + 2.0, hy + 2.4), (sx - 2.0, hy + 2.4)], "#4A3A2C", a=0.35)
    # Carved stepped Intihuatana ritual sun-stone perched cleanly on left upper ledge
    b.rect(56, 98.4, 7.6, 4.6, "#B4AAA0", rx=0.5)
    b.rect(58.4, 94.6, 2.8, 4.0, "#D4CABD", rx=0.4)
    # Lush Andean moss scrub accents hugging lower terrace corners
    b.foliage(26, 159, 9, 6, "#34543A", "#567F4E", "#8FB676", seed=36)
    b.foliage(172, 160, 8, 5.5, "#2E4C34", "#4E7448", "#82A86C", seed=39)
    return b.to_dict()
