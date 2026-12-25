"""Regional Places Wave 4 (#19–#24) — lineless gouache vernacular architecture."""

from __future__ import annotations

import math
from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, scallop_path, shade

def _oaxaca_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    if is_lit:
        # Warm backlit colonial pendant lamp + patterned curtain drapes
        b.pendant_lamp(x + w * 0.5, y + 1.0, h * 0.24, "#3A221E", is_lit=True)
        b.poly([(x + 0.8, y + 0.8), (x + w * 0.28, y + 0.8), (x + w * 0.16, y + h * 0.90), (x + 0.8, y + h * 0.90)], "#6A2B26", a=0.72, is_lit=True)
        b.poly([(x + w - 0.8, y + 0.8), (x + w * 0.72, y + 0.8), (x + w * 0.84, y + h * 0.90), (x + w - 0.8, y + h * 0.90)], "#6A2B26", a=0.72, is_lit=True)
    # Wrought-iron colonial reja grille bars (redrawn on both day & Blue Hour!)
    for gx in (0.28, 0.50, 0.72):
        b.rect(x + w * gx - 0.5, y + 0.6, 1.0, h - 1.2, "#2C2026", a=0.84, is_lit=is_lit)
    b.rect(x + 0.6, y + h * 0.34, w - 1.2, 1.1, "#2C2026", a=0.80, is_lit=is_lit)
    b.rect(x + 0.6, y + h * 0.68, w - 1.2, 1.1, "#2C2026", a=0.80, is_lit=is_lit)


def _oaxaca_saguaro(b: BuildingCanvas, cx: float, base_y: float) -> None:
    """Sculpted curved-arm cactus in a cobalt talavera pot (zero boxy cross!)."""
    # Pot shadow + cobalt talavera planter
    b.ellipse(cx + 2.0, base_y + 0.8, 9.2, 2.5, "#281A22", a=0.28)
    b.poly([(cx - 6.8, base_y), (cx + 6.8, base_y), (cx + 8.6, base_y - 12.0), (cx - 8.6, base_y - 12.0)],
           grad=lin_grad(cx - 8.6, base_y - 12.0, cx + 8.6, base_y, "#4B7CA6", "#234264"))
    b.rect(cx - 9.4, base_y - 13.8, 18.8, 2.8, "#F4EEE2", rx=0.8)
    b.rect(cx - 8.0, base_y - 8.6, 16.0, 3.0, "#F4EEE2", a=0.88)
    for dx in (-5.0, 0.0, 5.0):
        b.poly([(cx + dx, base_y - 8.4), (cx + dx + 1.8, base_y - 7.1), (cx + dx, base_y - 5.8), (cx + dx - 1.8, base_y - 7.1)], "#D96A42")
    # Curved cactus trunk + upturned organic arms
    b.path(
        f"M{cx - 4.0:.1f},{base_y - 12.6:.1f}L{cx - 4.0:.1f},{base_y - 42.0:.1f}"
        f"Q{cx:.1f},{base_y - 47.0:.1f},{cx + 4.0:.1f},{base_y - 42.0:.1f}L{cx + 4.0:.1f},{base_y - 12.6:.1f}Z",
        grad=lin_grad(cx - 4.0, base_y - 44.0, cx + 4.0, base_y - 12.6, "#669E60", "#2F5836"),
    )
    # Left curved arm
    b.path(
        f"M{cx - 3.6:.1f},{base_y - 25.0:.1f}Q{cx - 11.2:.1f},{base_y - 25.2:.1f},{cx - 10.6:.1f},{base_y - 34.0:.1f}"
        f"Q{cx - 10.4:.1f},{base_y - 36.6:.1f},{cx - 7.8:.1f},{base_y - 36.2:.1f}"
        f"Q{cx - 6.6:.1f},{base_y - 35.8:.1f},{cx - 6.8:.1f},{base_y - 33.2:.1f}"
        f"Q{cx - 7.0:.1f},{base_y - 29.0:.1f},{cx - 3.6:.1f},{base_y - 29.2:.1f}Z",
        "#4E824E",
    )
    # Right curved arm
    b.path(
        f"M{cx + 3.6:.1f},{base_y - 29.0:.1f}Q{cx + 11.0:.1f},{base_y - 29.2:.1f},{cx + 10.6:.1f},{base_y - 38.6:.1f}"
        f"Q{cx + 10.4:.1f},{base_y - 41.2:.1f},{cx + 7.8:.1f},{base_y - 40.8:.1f}"
        f"Q{cx + 6.6:.1f},{base_y - 40.4:.1f},{cx + 6.8:.1f},{base_y - 37.8:.1f}"
        f"Q{cx + 7.0:.1f},{base_y - 33.2:.1f},{cx + 3.6:.1f},{base_y - 33.4:.1f}Z",
        "#3A683E",
    )
    # Subtle sunlit vertical ribs & coral blossom
    b.rect(cx - 1.8, base_y - 42.2, 1.1, 29.0, "#A4CE88", a=0.45, rx=0.5)
    b.rect(cx + 1.2, base_y - 41.6, 1.0, 28.4, "#244428", a=0.36, rx=0.5)
    b.ellipse(cx - 0.8, base_y - 44.6, 2.2, 1.8, "#F27A58")
    b.ellipse(cx + 0.6, base_y - 45.2, 1.4, 1.3, "#F8C858")


def _oaxaca_terracotta_courtyard() -> dict[str, Any]:
    b = BuildingCanvas("oaxaca_terracotta_courtyard", "Oaxaca House", "regional", ["suburban", "rural"], "MX", "home")
    # Sloped barrel-tile colonial terracotta hip roof peek behind parapet
    b.poly([(32, 62), (48, 46), (138, 46), (134, 62)], grad=lin_grad(48, 46, 134, 62, "#C45E42", "#8E3E2E"))
    b.poly([(134, 62), (138, 46), (156, 46), (168, 62)], shade("#8A3A2C", 0.34))
    for rx in range(44, 134, 7):
        b.rect(rx, 48, 2.6, 13, "#7A3226", a=0.36, rx=1.0)
        b.rect(rx + 2.2, 48, 1.8, 13, "#EC926C", a=0.22, rx=0.8)
    # Small plastered chimney with clay vent cap
    b.roof_chimney(118, 36, 10, 14, "#D66842", with_steam=True)
    # Two-plane weathered cochineal-terracotta plaster facade + limestone plinth
    b.two_plane_wall(36, 66, 96, 32, GROUND_Y - 66, "#D86942", texture="plaster", plinth=False, seed=23)
    # Carved warm cantera stone corner pilasters
    b.rect(35, 66, 5.5, GROUND_Y - 66, lit("#DFCBB0", 0.14))
    b.rect(126.5, 66, 5.5, GROUND_Y - 66, "#CBB69A")
    # Cantera limestone base dado plinth
    b.rect(35, 158, 97, 14, "#CBB49A")
    b.rect(132, 158, 32, 14, shade("#B69C82", 0.30))
    b.rect(34, 156.5, 131, 2.4, lit("#EDE0CE", 0.24))
    # Marigold colonial frieze band + carved cantera cornice dentils + cast shadow
    b.rect(35, 64, 97, 8, "#E8A638")
    b.rect(132, 64, 32, 8, shade("#D28E28", 0.26))
    for fx in range(43, 126, 10):
        b.poly([(fx, 65.4), (fx + 3.2, 68.0), (fx, 70.6), (fx - 3.2, 68.0)], "#336B78", a=0.88)
        b.ellipse(fx, 68.0, 1.0, 1.0, "#F8E8C8")
    b.cornice_dentils(35, 59, 129, 6.0, "#E4D4BE", hi="#FFF6E8", step=7.0, side_split_x=132)
    # Exposed dark cedar vigas (projecting beam ends under eaves)
    b.eaves_shadow(36, 72, 128, 7)
    for vx in range(46, 124, 14):
        b.rect(vx, 72.5, 3.6, 3.6, "#4A2C22", rx=0.5)
        b.rect(vx + 0.5, 73.0, 1.2, 1.2, "#8A5A42", a=0.45)
    # Festive papel picado pennants strung subtly along upper return edge
    for i, (px, pc) in enumerate(((134, "#F4C244"), (141, "#E85474"), (148, "#4AA4A8"), (155, "#F28242"))):
        py = 73 + (1.4 if i in (1, 2) else 0.0)
        b.poly([(px, py), (px + 6.0, py), (px + 6.0, py + 7.2), (px + 3.0, py + 5.6), (px, py + 7.2)], pc, a=0.88)
    b.beam(132, 72.8, 163, 72.8, 0.8, "#5A3A2E", a=0.75)
    # Left shuttered colonial window w/ wrought-iron reja, Edison pendant & flowerbox
    b.cutout_window(
        45, 89, 26, 36, shutters="#2F6A72", flowerbox=True, mullions=False,
        day_tint="#3E5868", lintel_col="#E4D4BE", sill_col="#DFCDB4",
        interior=_oaxaca_interior,
    )
    # Hand-painted talavera ceramic house-number plaque beside doorway
    b.rect(78, 96, 9.5, 7.2, "#F6F0E4", rx=1.1)
    b.rect(79, 97, 7.5, 5.2, "#2F6490", rx=0.7)
    b.rect(80.8, 98.8, 1.3, 1.8, "#F6F0E4")
    b.rect(83.2, 98.8, 2.0, 1.8, "#F6F0E4")
    # Deep recessed cantera limestone arched doorway + carved double cedar doors
    b.arch(88, 94, 36, 78, "#E4D4BE")
    b.arch(91, 97, 30, 75, "#3E221A")
    # Sunlit radial fanlight transom glass glowing warm at Blue Hour (cleanly clipped above bar)
    b.arch(94, 100, 24, 15.6, grad=lin_grad(94, 100, 94, 116, "#466276", "#6A8696"))
    b.arch(94, 100, 24, 15.6, grad=lin_grad(94, 100, 94, 116, "#FFF2BA", "#E8983E"), a=0.92, is_lit=True)
    for is_l in (False, True):
        b.beam(106, 115, 95, 106, 1.0, "#3A221A", a=0.88, is_lit=is_l)
        b.beam(106, 115, 106, 100.5, 1.0, "#3A221A", a=0.88, is_lit=is_l)
        b.beam(106, 115, 117, 106, 1.0, "#3A221A", a=0.88, is_lit=is_l)
        b.rect(93, 115.2, 26, 2.4, "#E4D4BE" if not is_l else "#D2BFA6", is_lit=is_l)
    # Double studded walnut/cedar doors
    b.rect(94, 117.6, 24, 51.4, "#663626")
    b.rect(105.3, 117.6, 1.4, 51.4, "#341B14")
    for dx in (96.2, 108.4):
        b.rect(dx, 121.2, 7.2, 18, "#522A1E", rx=0.6)
        b.rect(dx, 143, 7.2, 20, "#522A1E", rx=0.6)
        b.rect(dx + 0.8, 122.2, 5.6, 1.2, "#92543A", a=0.45)
        for ry in (124, 136, 146, 160):
            b.ellipse(dx + 1.3, ry, 0.8, 0.8, "#D9B258")
            b.ellipse(dx + 5.9, ry, 0.8, 0.8, "#D9B258")
    b.ellipse(103.0, 141, 1.4, 1.4, "#E6BF64")
    b.ellipse(109.0, 141, 1.4, 1.4, "#E6BF64")
    # Carved stone doorstep
    b.rect(87, 167.5, 38, 4.5, "#DFCEB6", rx=0.6)
    b.rect(87, 167.5, 38, 1.2, "#FFF8EC", a=0.58)
    # Recessed wrought-iron side return wall niche with glowing Oaxacan tin lantern
    b.arch(140, 102, 16, 28, "#3C2026")
    b.arch(142, 104, 12, 26, "#5C3028")
    b.glow_halo(148, 118, 14, "#FFD888", "#E88E38", 0.44)
    b.ellipse(148, 118, 3.2, 4.8, "#FFEAA0", is_lit=True)
    for is_l in (False, True):
        b.rect(147.6, 113.4, 0.8, 9.2, "#382420", a=0.75, is_lit=is_l)
        b.rect(145.8, 111.5, 4.4, 2.0, "#382420", is_lit=is_l)
        b.rect(145.4, 122.4, 5.2, 1.8, "#382420", is_lit=is_l)
    b.rect(139, 129, 18, 2.2, "#CBB69A", rx=0.5)
    # Brass colonial lantern sconce cleanly centered under plaque beside doorway
    b.brass_sconce(83.2, 115.5, 3.4)
    # Sculpted curved-arm cactus in cobalt talavera pot (left) & marigold terracotta pot (right)
    _oaxaca_saguaro(b, 26, GROUND_Y)
    b.potted_plant(146, GROUND_Y, pot_w=15.0, pot_h=12.5, pot_col="#C65C3C", deep_col="#3D6440", mid_col="#629058", lit_col="#A2C87E", blossom="#F4B838", seed=23)
    # Small low clay pot accent beside stoop
    b.potted_plant(42, GROUND_Y, pot_w=9.5, pot_h=8.0, pot_col="#BE5E3E", deep_col="#405E3E", mid_col="#6A8E5A", lit_col="#A8CC86", blossom="#E85A7C", seed=29)
    return b.to_dict()


def _brownstone_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool, style: str = "parlor") -> None:
    if is_lit:
        b.pendant_lamp(x + w * 0.5, y + 0.8, h * 0.24, "#322220", is_lit=True)
        # Sheer drawn curtains framing inner amber warmth
        b.poly([(x + 0.8, y + 0.8), (x + w * 0.28, y + 0.8), (x + w * 0.14, y + h * 0.90), (x + 0.8, y + h * 0.90)], "#6B4C48", a=0.58, is_lit=True)
        b.poly([(x + w - 0.8, y + 0.8), (x + w * 0.72, y + 0.8), (x + w * 0.86, y + h * 0.90), (x + w - 0.8, y + h * 0.90)], "#6B4C48", a=0.58, is_lit=True)
        if style == "library":
            b.rect(x + w * 0.22, y + h * 0.72, w * 0.56, h * 0.24, "#4A2E26", a=0.72, is_lit=True)
            b.rect(x + w * 0.24, y + h * 0.64, w * 0.14, h * 0.10, "#9E463C", a=0.80, is_lit=True)
            b.rect(x + w * 0.42, y + h * 0.62, w * 0.14, h * 0.12, "#3B6278", a=0.80, is_lit=True)
            b.rect(x + w * 0.60, y + h * 0.65, w * 0.14, h * 0.09, "#C88E46", a=0.80, is_lit=True)
    # Double-hung sash meeting rail (horizontal center bar heavier than vertical)
    b.rect(x + 0.6, y + h * 0.48, w - 1.2, 1.5, "#342426", a=0.92, is_lit=is_lit)


def _brooklyn_brownstone_stoop() -> dict[str, Any]:
    b = BuildingCanvas("brooklyn_brownstone_stoop", "Brownstone", "regional", ["urban"], "US", "home")
    # Brick rooftop chimney with terracotta pots peeking over cornice
    b.roof_chimney(124, 28, 12, 18, "#8A4C40", with_steam=True)
    # Warm chocolate-sandstone brownstone facade + shaded return wall
    b.two_plane_wall(36, 46, 98, 32, GROUND_Y - 46, "#8D5F4E", texture="stone", plinth=False, seed=26)
    # Subtle horizontal rusticated ashlar joint lines across front & shaded return wall
    for ay in range(56, 136, 12):
        b.rect(36, ay, 98, 0.9, "#54362C", a=0.22)
        b.rect(134, ay, 32, 0.9, "#2E1C22", a=0.20)
    # Recessed narrow side return windows for 3D brownstone depth
    for rwy in (62, 100):
        b.rect(144, rwy - 1.4, 12, 24.4, "#2D1C22", a=0.48, rx=0.8)
        b.rect(145, rwy, 10, 21.5, grad=lin_grad(145, rwy, 145, rwy + 21.5, "#2C3A4C", "#445466"), rx=0.6)
        b.rect(145.8, rwy + 0.8, 8.4, 19.9, grad=lin_grad(145.8, rwy, 145.8, rwy + 20, "#F5CC82", "#C47836"), a=0.62, rx=0.4, is_lit=True)
        for is_l in (False, True):
            b.rect(145, rwy + 10.2, 10, 1.3, "#2A1B20", a=0.90, is_lit=is_l)
        b.rect(143.6, rwy + 21.2, 12.8, 2.2, "#7C5448", rx=0.5)
        b.rect(143.6, rwy - 2.6, 12.8, 2.4, "#744D42", rx=0.5)
    # Rusticated darker English basement base course
    b.rect(36, 136, 98, 36, "#6B463A")
    b.rect(134, 136, 32, 36, deep("#5E3C32", 0.34))
    for by in (145, 154, 163):
        b.rect(36, by, 98, 1.0, "#3D2620", a=0.32)
    # Heavy projecting water-table molding separating parlor & basement
    b.rect(34, 134, 134, 3.0, lit("#A67560", 0.16), rx=0.6)
    b.rect(34, 137, 100, 2.2, "#2A181E", a=0.28)
    # Ornate projecting Italianate walnut cornice w/ carved modillion brackets & dentils
    b.cornice_dentils(32, 38, 138, 9.0, "#4E342C", hi="#845E4E", shadow_col="#26171E", step=6.0, side_split_x=134)
    for mx in (37, 57, 77, 97, 117, 130):
        b.poly([(mx, 47), (mx + 5.0, 47), (mx + 3.8, 55.5), (mx + 1.2, 55.5)], "#432B24")
        b.rect(mx + 0.8, 47.4, 1.4, 6.2, "#7C584A", a=0.45)
    b.eaves_shadow(36, 47, 130, 8)
    # Third-floor bedroom sash windows w/ carved brownstone hood lintels & sills
    for idx, wx in enumerate((45, 73, 101)):
        style = "library" if idx == 1 else "parlor"
        b.cutout_window(
            wx, 60, 20, 26, mullions=False, day_tint="#3E5466",
            lintel_col="#A87660", sill_col="#AE7D68", frame_col="#342224",
            interior=lambda c, x, y, w, h, l, st=style: _brownstone_interior(c, x, y, w, h, l, st),
        )
        # Subtle carved pediment keystone over lintel
        b.poly([(wx - 2.6, 56.4), (wx + 10.0, 52.8), (wx + 22.6, 56.4)], lit("#9E6D58", 0.14))
        b.rect(wx + 8.4, 53.6, 3.2, 3.0, lit("#B2846E", 0.20))
    # Parlor-floor tall windows (left two full height; right bay transitions to portico entry)
    for idx, wx in enumerate((45, 73)):
        b.cutout_window(
            wx, 97, 20, 31, mullions=False, day_tint="#42586A",
            lintel_col="#A87660", sill_col="#AE7D68", frame_col="#342224",
            interior=lambda c, x, y, w, h, l: _brownstone_interior(c, x, y, w, h, l, "library"),
        )
        b.poly([(wx - 2.6, 93.4), (wx + 10.0, 89.6), (wx + 22.6, 93.4)], lit("#9E6D58", 0.14))
        b.rect(wx + 8.4, 90.6, 3.2, 3.0, lit("#B2846E", 0.20))
    # Recessed parlor entrance portico & double mahogany doors
    b.rect(97, 92, 30, 42, "#5B3B32", rx=0.8)
    b.rect(96, 89.5, 32, 3.4, lit("#AD7D68", 0.16), rx=0.6)
    b.rect(100.5, 96, 23, 38, "#2A1B1C")
    # Warm leaded rectangular transom window (cleanly clipped above door rail)
    b.rect(102, 97.5, 20, 7.2, grad=lin_grad(102, 97.5, 102, 104.7, "#486074", "#6C8496"))
    b.rect(102, 97.5, 20, 7.2, grad=lin_grad(102, 97.5, 102, 104.7, "#FFF4C2", "#EA9B42"), a=0.92, is_lit=True)
    for is_l in (False, True):
        b.rect(108.5, 97.5, 1.0, 7.2, "#321E1C", is_lit=is_l)
        b.rect(115.0, 97.5, 1.0, 7.2, "#321E1C", is_lit=is_l)
        b.rect(101, 104.7, 22, 1.8, "#5A382E", is_lit=is_l)
    # Double mahogany parlor doors w/ brass knobs & house number
    for dx in (102.2, 112.6):
        b.rect(dx, 106.5, 9.2, 27.5, "#4E2A24")
        b.rect(dx + 1.4, 109.0, 6.4, 10.5, "#3A1E1A", rx=0.5)
        b.rect(dx + 1.4, 121.8, 6.4, 9.5, "#3A1E1A", rx=0.5)
    b.ellipse(110.2, 119.5, 1.1, 1.1, "#E6BF64")
    b.ellipse(113.8, 119.5, 1.1, 1.1, "#E6BF64")
    # Basement English-garden window with iron bars (under left bay)
    b.cutout_window(
        46, 144, 24, 19, mullions=False, day_tint="#344656",
        lintel_col="#8E6250", sill_col="#9E7260", frame_col="#2A1E20",
        interior=lambda c, x, y, w, h, l: [
            c.rect(x + w * fx - 0.45, y + 0.5, 0.9, h - 1.0, "#261E24", a=0.88, is_lit=l)
            for fx in (0.25, 0.50, 0.75)
        ],
    )
    # Small under-stoop basement iron door alcove
    b.arch(76, 144, 14, 28, "#2C1E22")
    b.rect(78, 148, 10, 24, "#3A292A")
    # Wrought-iron front areaway garden fence with spear finials & gate post
    b.rect(40, 160, 52, 1.8, "#242028")
    b.rect(40, 167, 52, 1.6, "#242028")
    for fx in range(42, 92, 6):
        b.rect(fx, 155, 1.3, 17, "#242028")
        b.poly([(fx - 0.6, 155.4), (fx + 0.65, 151.6), (fx + 1.9, 155.4)], "#242028")
    b.rect(73.2, 152, 2.2, 20, "#1D1920")
    # Iconic raised brownstone stoop descending forward-right with stepped perspective treads
    b.poly([(94, 134), (130, 134), (144, 172), (104, 172)], "#6F493E")
    for st in range(6):
        sy = 134 + st * 6.3
        sx = 96 + st * 1.4
        sw = 32
        b.rect(sx, sy, sw, 2.4, lit("#AE7D68", 0.16), rx=0.4)
        b.rect(sx + 0.6, sy + 2.4, sw - 0.6, 3.9, shade("#7C5344", 0.22 if st % 2 else 0.10))
    # Flanking stepped sandstone stoop cheek walls / balustrades
    b.poly([(92, 131), (98, 131), (104, 166), (94, 166)], lit("#9E6E58", 0.08))
    b.poly([(127, 131), (133, 131), (145, 166), (136, 166)], shade("#7A5244", 0.22))
    # Diagonal wrought-iron stoop handrails meeting newel pedestals cleanly
    b.beam(94, 127, 97.5, 155, 1.8, "#221E26")
    b.beam(130, 127, 139.0, 155, 1.8, "#221E26")
    for k in range(5):
        t = k / 4.0
        b.rect(94 + t * 3.5, 127 + t * 28.0, 1.0, 8.0, "#221E26")
        b.rect(130 + t * 9.0, 127 + t * 28.0, 1.0, 8.0, "#221E26")
    # Carved stoop newel posts crowned with glowing cast-iron globe gaslamps!
    for nx in (97.5, 139.0):
        b.rect(nx - 4.0, 156, 8.0, 16, "#885C4C", rx=0.6)
        b.rect(nx - 4.8, 154.5, 9.6, 2.4, lit("#B2846E", 0.16), rx=0.5)
        b.rect(nx - 1.2, 148.5, 2.4, 6.2, "#242028")
        b.glow_halo(nx, 145.6, 15, "#FFE6A4", "#E88E38", 0.52)
        b.ellipse(nx, 145.6, 3.6, 3.6, "#FFF2C8")
        b.ellipse(nx, 145.6, 3.6, 3.6, "#FFF7D8", a=0.92, is_lit=True)
        b.ellipse(nx, 149.2, 2.2, 0.9, "#242028")
    # Brass portico wall sconce beside door
    b.brass_sconce(98.5, 112, 3.0)
    # Rooted street tree-pit hydrangea shrub with wooden stem & granite curb
    b.rect(26.5, 159, 3.2, 10, "#4E362C")
    b.rect(17, 168.0, 22, 4.0, "#6E5850", rx=0.6)
    b.rect(17, 168.0, 22, 1.1, "#9E887C", a=0.55)
    b.foliage(28, 154, 14, 13, "#31523A", "#527C52", "#88AE74", blossom="#DCE6F8", seed=26)
    return b.to_dict()


def _mews_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    if is_lit:
        b.pendant_lamp(x + w * 0.5, y + 0.8, h * 0.24, "#30242A", is_lit=True)
        b.poly([(x + 0.8, y + 0.8), (x + w * 0.26, y + 0.8), (x + w * 0.14, y + h * 0.88), (x + 0.8, y + h * 0.88)], "#5E7C7E", a=0.52, is_lit=True)
        b.poly([(x + w - 0.8, y + 0.8), (x + w * 0.74, y + 0.8), (x + w * 0.86, y + h * 0.88), (x + w - 0.8, y + h * 0.88)], "#5E7C7E", a=0.52, is_lit=True)
    # Classic 6-over-6 white Georgian glazing bars
    for is_f in (True,):
        b.rect(x + w * 0.5 - 0.55, y + 0.6, 1.1, h - 1.2, "#F4F0E8", a=0.92, is_lit=is_lit)
        b.rect(x + 0.6, y + h * 0.36, w - 1.2, 1.0, "#F4F0E8", a=0.88, is_lit=is_lit)
        b.rect(x + 0.6, y + h * 0.68, w - 1.2, 1.0, "#F4F0E8", a=0.88, is_lit=is_lit)


def _london_mews_house() -> dict[str, Any]:
    b = BuildingCanvas("london_mews_house", "London Mews", "regional", ["urban", "suburban"], "GB", "home")
    # Tall London brick chimney stack with twin terracotta chimney pots & woodsmoke
    b.rect(120, 26, 14, 24, "#9A5B48")
    b.rect(118.6, 24.4, 16.8, 3.0, "#704236", rx=0.6)
    for px in (122.4, 128.4):
        b.rect(px, 19.2, 3.6, 5.4, "#B86446", rx=0.5)
        b.rect(px - 0.5, 18.6, 4.6, 1.2, "#D27E5A")
    b.steam(127, 17.5, 0.80)
    # Welsh slate mansard roof w/ slope-clipped shingle courses & lead ridge cap
    b.poly([(34, 62), (46, 38), (134, 38), (130, 62)], grad=lin_grad(46, 38, 130, 62, "#545E6E", "#38404E"))
    b.poly([(130, 62), (134, 38), (154, 38), (166, 62)], shade("#2C323E", 0.30))
    b.tile_roof_courses(46, 134, 38, 34, 130, 62, "#464F5E", rows=3)
    b.rect(45, 36.8, 110, 2.6, "#8892A2", rx=0.8)
    # Two charming gabled dormer windows tucked cleanly inside Welsh slate mansard
    for dx in (56, 98):
        b.poly([(dx - 2, 48), (dx + 9, 39.2), (dx + 20, 48)], "#4A5262")
        b.poly([(dx, 48), (dx + 9, 41.2), (dx + 18, 48)], "#F4EFE6")
        b.rect(dx + 1, 48, 16, 11.2, "#F2EDE4")
        b.rect(dx + 3.2, 49.4, 11.6, 8.8, "#3C5062")
        b.rect(dx + 3.6, 49.8, 10.8, 8.0, grad=lin_grad(dx + 3, 49, dx + 3, 58, "#FFF2C0", "#EA9B42"), a=0.88, is_lit=True)
        for is_l in (False, True):
            b.rect(dx + 8.6, 49.4, 0.9, 8.8, "#F4F0E8", is_lit=is_l)
            b.rect(dx + 3.2, 53.6, 11.6, 0.9, "#F4F0E8", is_lit=is_l)
    # Soft duck-egg painted brick facade + darker shaded return wall
    b.two_plane_wall(40, 62, 90, 32, GROUND_Y - 62, "#8BB2B9", texture="brick", plinth=False, seed=29)
    # Crisp white Georgian cornice & dentils + cast facade shadow
    b.cornice_dentils(37, 59, 128, 5.2, "#F2EDE4", hi="#FFFFFF", shadow_col="#262E38", step=6.5, side_split_x=130)
    b.eaves_shadow(40, 64, 122, 6)
    # Subtle white corner quoin blocks along left facade edge
    for qy in range(69, 160, 12):
        b.rect(39.4, qy, 4.6 if (qy // 12) % 2 == 0 else 3.2, 6.0, "#EFEAE0", a=0.72, rx=0.4)
    # Cobbled mews plinth course
    b.rect(39, 164, 91, 8, "#7D7A7E")
    b.rect(130, 164, 32, 8, "#58565C")
    for cx in range(41, 128, 9):
        b.rect(cx, 165.4, 7.2, 4.8, "#949094" if (cx // 9) % 2 == 0 else "#6E6C72", rx=1.2)
    # Twin upper Georgian sash windows w/ white mullions, backlit interiors & pink geranium boxes
    for wx in (50, 95):
        b.cutout_window(
            wx, 75, 22, 26, mullions=False, flowerbox=True, day_tint="#445C6C",
            lintel_col="#F2EDE4", sill_col="#F2EDE4", frame_col="#F4F0E8",
            interior=_mews_interior,
        )
    # Side return cottage window for 3D mews depth
    b.rect(141, 75, 11, 22, "#2A343E", a=0.52, rx=0.6)
    b.rect(142, 76, 9, 20, "#344858", rx=0.5)
    b.rect(142.8, 76.8, 7.4, 18.4, grad=lin_grad(142, 76, 142, 95, "#F6D48A", "#C87A38"), a=0.66, is_lit=True)
    for is_l in (False, True):
        b.rect(142, 85.4, 9, 1.0, "#DCD7CE", is_lit=is_l)
    b.rect(140.5, 95.8, 12, 2.0, "#DCD7CE", rx=0.4)
    # Iconic glossy ivory-white coach-house double carriage doors w/ black strap hinges
    b.arch(47, 116, 44, 56, "#E6E0D4")
    b.arch(49.5, 118.5, 39, 53.5, "#F8F6F0")
    b.rect(68.3, 120, 1.4, 52, "#BCB6AA")
    for vx in (53.5, 58.2, 63.0, 73.2, 78.0, 82.8):
        b.rect(vx, 128, 0.8, 42, "#DDD7CC", a=0.68)
    # Raised coach-door recessed bottom panels
    for px in (52, 71.5):
        b.rect(px, 148, 14.5, 17, "#EAE5DA", rx=0.6)
        b.rect(px + 1.0, 149, 12.5, 15, "#F8F6F0", rx=0.4)
    # Sleek black iron carriage strap hinges w/ brass bolt tips & twin ring handles
    for hy in (138, 158):
        b.rect(49.6, hy, 9.0, 1.3, "#2C2E34", rx=0.4)
        b.rect(79.4, hy, 9.0, 1.3, "#2C2E34", rx=0.4)
        b.ellipse(57.2, hy + 0.65, 0.6, 0.6, "#5C5E64")
        b.ellipse(80.8, hy + 0.65, 0.6, 0.6, "#5C5E64")
    b.ellipse(65.4, 145, 1.6, 1.6, "#D4AE5E")
    b.ellipse(72.6, 145, 1.6, 1.6, "#D4AE5E")
    # Glossy British deep-teal pedestrian door w/ white surround & semicircular fanlight
    b.arch(97, 121, 26, 51, "#F2EDE4")
    b.arch(99.5, 123.5, 21, 48.5, "#1E4B52")
    # Glowing fanlight transom clipped cleanly above white rail
    b.arch(101.2, 125.2, 17.6, 10.6, grad=lin_grad(101, 125, 101, 136, "#466276", "#6A8696"))
    b.arch(101.2, 125.2, 17.6, 10.6, grad=lin_grad(101, 125, 101, 136, "#FFF2C0", "#EA9B42"), a=0.92, is_lit=True)
    for is_l in (False, True):
        b.beam(110, 135.4, 102, 129, 0.9, "#F2EDE4", is_lit=is_l)
        b.beam(110, 135.4, 110, 125.6, 0.9, "#F2EDE4", is_lit=is_l)
        b.beam(110, 135.4, 118, 129, 0.9, "#F2EDE4", is_lit=is_l)
        b.rect(100, 135.4, 20, 1.8, "#F2EDE4", is_lit=is_l)
    # Recessed door panels, brass knocker, letterbox slot & stone doorstep
    b.rect(102.6, 140, 6.2, 12, "#16383E", rx=0.5)
    b.rect(111.2, 140, 6.2, 12, "#16383E", rx=0.5)
    b.rect(102.6, 155.5, 14.8, 12, "#16383E", rx=0.5)
    b.rect(107.6, 158.6, 4.8, 1.6, "#E2BE66", rx=0.4)
    b.ellipse(110.0, 146.0, 1.2, 1.2, "#E6C26A")
    b.ellipse(116.8, 151.6, 1.2, 1.2, "#E6C26A")
    b.rect(96, 168.6, 28, 3.4, "#ECE6DA", rx=0.5)
    b.rect(96, 168.6, 28, 1.0, "#FFFFFF", a=0.72)
    # Twin black cast-iron carriage lanterns flanking coach/pedestrian doors
    for lx in (94, 44):
        b.glow_halo(lx, 122, 13, "#FFE49E", "#E88E38", 0.44)
        b.rect(lx - 0.8, 117.6, 1.6, 3.0, "#24242A")
        b.poly([(lx - 2.6, 120.2), (lx + 2.6, 120.2), (lx + 2.0, 125.0), (lx - 2.0, 125.0)], "#24242A")
        b.rect(lx - 1.3, 121.0, 2.6, 3.2, "#FFF2C0", is_lit=True)
        b.rect(lx - 1.1, 121.2, 2.2, 2.8, "#F8E0A0", a=0.72)
    # Climbing pink roses softly framing left coach door pilaster
    b.potted_plant(36, GROUND_Y, pot_w=13.0, pot_h=11.0, pot_col="#BA6448", deep_col="#355A42", mid_col="#5A8A58", lit_col="#98BE7C", blossom="#EFA2B8", seed=29)
    # Neatly clipped bay-tree topiary in terracotta pot on right corner
    b.poly([(127, GROUND_Y), (137, GROUND_Y), (138.6, 161), (125.4, 161)], "#B86044")
    b.rect(124.6, 159.4, 14.8, 2.2, "#CA7050", rx=0.5)
    b.rect(130.8, 150, 2.4, 10, "#5C3E2E")
    b.foliage(132, 144, 8.8, 9.0, "#2E5038", "#4E7A50", "#82AA72", blossom="#F4C2CE", seed=31)
    return b.to_dict()


def _seoul_hanok_pavilion() -> dict[str, Any]:
    b = BuildingCanvas("seoul_hanok_pavilion", "Seoul Hanok", "regional", ["suburban", "rural"], "KR", "library")
    # Sweeping upturned giwa charcoal-slate tiled roof (paljak silhouette)
    b.path(
        "M10,85Q35,69,52,46L148,46Q165,69,190,85Q152,79,100,79Q48,79,10,85Z",
        grad=lin_grad(10, 44, 190, 85, "#5A6578", "#2B313F"),
    )
    # Sculpted curved main yongmaru ridge beam with traditional white lime-plaster end finials
    b.path("M50,45Q100,41,150,45L148,51Q100,47,52,51Z", "#78849A")
    b.path("M50,45Q100,42,150,45L150,46.6Q100,43.6,50,46.6Z", "#EAE4D8")
    b.rect(47.2, 42.6, 5.2, 6.2, "#ECE6DA", rx=1.2)
    b.rect(147.6, 42.6, 5.2, 6.2, "#ECE6DA", rx=1.2)
    # Graceful fluted sukiwa tile ridges following roof fan
    for i in range(11):
        t = i / 10.0
        tx = 54 + t * 92
        bx = 24 + t * 152
        ey = 78.6 - math.sin(t * math.pi) * 2.2
        b.beam(tx, 50.6, bx, ey, 1.8, "#252B36", a=0.52)
        b.beam(tx + 1.4, 50.6, bx + 1.6, ey, 1.0, "#8B96AC", a=0.22)
    # Subtle pale circular eave-end medallions (sumaksae) cleanly along bottom tile edge
    for i in range(11):
        t = i / 10.0
        bx = 24 + t * 152
        by = 78.4 - math.sin(t * math.pi) * 2.2
        b.ellipse(bx, by, 2.0, 1.4, "#747F94")
        b.ellipse(bx, by, 0.8, 0.6, "#282F3D")
    # Warm timber fascia & subtle celadon/vermilion dancheong eave trim
    b.rect(32, 79.4, 136, 4.6, "#5C3D28")
    b.rect(34, 83.2, 132, 1.8, "#3B7A6E")
    b.rect(34, 85.0, 132, 1.1, "#B64B3C")
    # Exposed round cedar seokkarae rafter tails beneath the eaves
    for rx in range(36, 166, 6):
        b.ellipse(rx, 80.6, 1.6, 1.6, "#8D5E3C")
        b.ellipse(rx, 80.6, 0.7, 0.7, "#E8C69C", a=0.45)
    # Weathered lime-plaster core wall + shaded return side wall
    b.two_plane_wall(42, 85, 88, 28, GROUND_Y - 85, "#F2EAE0", texture="plaster", plinth=False, seed=32)
    b.eaves_shadow(40, 85, 120, 8)
    # Decorative grey-brick lower wall skirt & dressed granite gidan foundation plinth
    b.rect(42, 146, 88, 12, "#8A827C")
    for bx in range(44, 128, 8):
        b.rect(bx, 148, 6.4, 3.0, "#A0968E", rx=0.4)
        b.rect(bx + 2.0, 152.6, 6.0, 3.0, "#756D68", rx=0.4)
    b.rect(34, 158, 102, 14, "#B8B0A4", rx=0.6)
    b.rect(136, 158, 26, 14, shade("#948C82", 0.28), rx=0.6)
    for gx in (42, 66, 90, 114):
        b.rect(gx, 159.6, 18, 10.6, "#C8C0B4", a=0.52, rx=0.6)
    b.rect(33, 157, 130, 2.2, "#EAE2D6", a=0.72)
    # Warm honey-pine cylindrical columns (gidung) seated on carved granite base stones
    for cx in (42, 70, 100, 128, 156):
        b.rect(cx - 2.6, 85, 5.2, 66, grad=lin_grad(cx - 2.6, 85, cx + 2.6, 85, "#BA8254", "#7C5232"))
        b.rect(cx - 3.6, 150, 7.2, 3.0, "#D4CCC0", rx=0.6)
    # Three backlit changhoji / hanji lattice sliding doors (razor-sharp kkotsal grid in Blue Hour!)
    for idx, dx in enumerate((48, 76, 104)):
        b.rect(dx - 1.2, 97.6, 22.4, 48.6, "#5C3D28", rx=0.8)
        b.rect(dx, 99, 20, 37.4, "#FBF2DC", rx=0.6)
        b.glow_halo(dx + 10, 118, 19, "#FFD888", "#E88E38", 0.36)
        b.rect(dx, 99, 20, 37.4, grad=lin_grad(dx, 99, dx, 136.4, "#FFF4C4", "#EA9B42"), a=0.88, rx=0.6, is_lit=True)
        # Subtle low tea table (soban) silhouette inside center bay on Blue Hour
        if idx == 1:
            b.rect(dx + 4.0, 127.0, 12.0, 2.0, "#784C2C", a=0.52, is_lit=True)
            b.rect(dx + 5.6, 129.0, 1.4, 6.2, "#784C2C", a=0.50, is_lit=True)
            b.rect(dx + 13.0, 129.0, 1.4, 6.2, "#784C2C", a=0.50, is_lit=True)
            b.ellipse(dx + 10.0, 125.4, 2.0, 1.6, "#663E26", a=0.52, is_lit=True)
        # Crisp geometric hanji wooden lattice bars redrawn on both base & Blue Hour
        for is_l in (False, True):
            for vx in (dx + 6.4, dx + 13.2):
                b.rect(vx, 99, 1.0, 37.4, "#6B472E", a=0.82, is_lit=is_l)
            for hy in (108, 117.5, 127):
                b.rect(dx, hy, 20, 1.0, "#6B472E", a=0.82, is_lit=is_l)
            # Lower solid cedar kick panel (kept opaque on Blue Hour too!)
            b.rect(dx, 136.4, 20, 8.6, "#885B3A" if not is_l else "#6A462B", is_lit=is_l)
            b.rect(dx + 1.4, 138.0, 17.2, 5.4, "#744C2F" if not is_l else "#583923", rx=0.4, is_lit=is_l)
    # Recessed hanji upper transom vent on shaded side return wall
    b.rect(136, 99, 14, 18, "#543828", rx=0.6)
    b.rect(137.4, 100.4, 11.2, 15.2, "#EDE2CE")
    b.rect(137.4, 100.4, 11.2, 15.2, "#F6CA7E", a=0.62, is_lit=True)
    for is_l in (False, True):
        b.rect(142.5, 100.4, 1.0, 15.2, "#5E3D28", is_lit=is_l)
        b.rect(137.4, 107.6, 11.2, 1.0, "#5E3D28", is_lit=is_l)
    # Raised honey-pine daecheong wooden veranda (maru) & carved stepping stones
    b.rect(34, 146, 100, 5.6, "#BC895C", rx=0.8)
    b.rect(34, 146, 100, 1.2, "#ECCAA2", a=0.65)
    b.rect(36, 151.6, 96, 2.8, "#5C3C26", a=0.38)
    b.rect(74, 160, 22, 4.2, "#D8D0C4", rx=0.8)
    b.rect(70, 164.6, 30, 5.6, "#CCC4B6", rx=0.8)
    # Traditional glowing silk cheongsachorong lantern hanging cleanly in left-eave bay
    lx = 58
    b.glow_halo(lx, 96, 15, "#FFD888", "#E87042", 0.48)
    b.rect(lx - 0.6, 85.0, 1.2, 4.2, "#2C2224")
    b.rect(lx - 3.4, 89.0, 6.8, 1.8, "#2C2224", rx=0.5)
    b.rect(lx - 3.0, 90.8, 6.0, 5.2, "#C63E3A")
    b.rect(lx - 3.0, 96.0, 6.0, 5.2, "#2C4C78")
    b.rect(lx - 3.0, 90.8, 6.0, 10.4, grad=rad_grad(lx, 96.0, 7.2, "#FFF4C4", "#EC7C44", 0.62, 0.16), is_lit=True)
    b.rect(lx - 3.4, 101.2, 6.8, 1.8, "#2C2224", rx=0.5)
    b.poly([(lx - 1.0, 103.0), (lx + 1.0, 103.0), (lx + 1.8, 106.8), (lx - 1.8, 106.8)], "#B83634")
    # Pair of glossy brown-glazed onggi ceramic crock jars on terrace right side
    for ox, ow, oh in ((144, 11, 13), (154, 8.5, 10)):
        b.ellipse(ox, GROUND_Y - oh * 0.45, ow * 0.5, oh * 0.52, grad=lin_grad(ox - ow * 0.5, GROUND_Y - oh, ox + ow * 0.5, GROUND_Y, "#6B3C2A", "#321A14"))
        b.ellipse(ox - ow * 0.18, GROUND_Y - oh * 0.55, ow * 0.12, oh * 0.24, "#C48A68", a=0.35)
        b.rect(ox - ow * 0.42, GROUND_Y - oh - 0.8, ow * 0.84, 2.4, "#4A281D", rx=0.6)
    # Blooming Korean plum-blossom (maehwa) shrub & twisted dark trunk beside left corner
    b.rect(24.6, 152, 3.0, 20, "#4B362C")
    b.foliage(26, 149, 14, 13, "#34523A", "#567E52", "#90B478", blossom="#F6C8D6", seed=32)
    return b.to_dict()


def _yali_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    if is_lit:
        b.pendant_lamp(x + w * 0.5, y + 3.0, h * 0.22, "#362220", is_lit=True)
        b.poly([(x + 0.8, y + 3.0), (x + w * 0.28, y + 3.0), (x + w * 0.16, y + h * 0.90), (x + 0.8, y + h * 0.90)], "#6E2F34", a=0.58, is_lit=True)
        b.poly([(x + w - 0.8, y + 3.0), (x + w * 0.72, y + 3.0), (x + w * 0.84, y + h * 0.90), (x + w - 0.8, y + h * 0.90)], "#6E2F34", a=0.58, is_lit=True)
    # Ottoman sash cross-bars & cream diamond upper kafes lattice
    b.rect(x + 0.6, y + h * 0.44, w - 1.2, 1.3, "#F2EDE0", a=0.90, is_lit=is_lit)
    b.rect(x + w * 0.5 - 0.5, y + 1.0, 1.0, h - 1.6, "#F2EDE0", a=0.88, is_lit=is_lit)
    b.beam(x + 1.4, y + h * 0.42, x + w * 0.5, y + 1.6, 0.8, "#F2EDE0", a=0.72, is_lit=is_lit)
    b.beam(x + w - 1.4, y + h * 0.42, x + w * 0.5, y + 1.6, 0.8, "#F2EDE0", a=0.72, is_lit=is_lit)


def _istanbul_wooden_yali() -> dict[str, Any]:
    b = BuildingCanvas("istanbul_wooden_yali", "Bosphorus Yali", "regional", ["urban", "suburban"], "TR", "home")
    # Slim Ottoman brick chimney peeking over hipped roof
    b.roof_chimney(124, 24, 10, 18, "#9E5442", with_steam=True)
    # Shimmering Bosphorus turquoise water band + horizontal wave gleams
    b.water_pool(100, 166, 86, 10, "#3E8E9E")
    # Golden Blue-Hour lantern/window ripples dancing across Bosphorus water
    for rx, rw in ((46, 14), (74, 18), (104, 16), (132, 12)):
        b.rect(rx, 163.5, rw, 1.6, "#FFD888", a=0.42, rx=0.8, is_lit=True)
        b.rect(rx + 2, 167.2, rw * 0.65, 1.3, "#FFCA72", a=0.30, rx=0.6, is_lit=True)
    # Dressed marble waterfront quay (rihtim) behind water edge
    b.rect(28, 152, 106, 10, "#DFD8CA", rx=0.6)
    b.rect(134, 152, 34, 10, "#A9A198", rx=0.6)
    b.rect(27, 151, 142, 2.2, "#F6F2E8", a=0.80)
    # Lower pistachio-sage Ottoman timber clapboard wall
    b.two_plane_wall(36, 98, 94, 34, 54, "#B8CCB0", texture="wood", plinth=False, seed=34)
    # Cream horizontal clapboard siding seams & carved corner pilasters
    for sy in range(106, 150, 7):
        b.rect(36, sy, 94, 0.8, "#6E8268", a=0.22)
    b.rect(35, 98, 4.4, 54, "#F2EDE0")
    b.rect(126, 98, 4.4, 54, "#E2DCce")
    # Arched waterside kayikhane boathouse door (right front bay)
    b.arch(100, 114, 22, 38, "#F2EDE0")
    b.arch(102.2, 116.2, 17.6, 35.8, "#5A382C")
    b.rect(110.4, 118, 1.2, 34, "#3A221A")
    for hy in (126, 140):
        b.rect(102.2, hy, 5.2, 1.2, "#2C1E1B")
        b.rect(114.6, hy, 5.2, 1.2, "#2C1E1B")
    # Lower arched Ottoman windows (left & center bays)
    for wx in (46, 72):
        b.cutout_window(
            wx, 112, 20, 27, arched=True, mullions=False, day_tint="#3E5868",
            lintel_col="#F2EDE0", sill_col="#F2EDE0", frame_col="#F2EDE0",
            interior=_yali_interior,
        )
    # Brass waterfront sconce beside boathouse door
    b.brass_sconce(97, 121, 3.3)
    # Deep shadow cast underneath cantilevered upper cumba floor
    b.eaves_shadow(28, 98, 144, 8)
    # Sculpted curved Ottoman S-scroll brackets (elibogrunde) supporting cumba overhang
    for bx in (34, 64, 94, 123):
        b.path(
            f"M{bx:.1f},98.0L{bx + 6.4:.1f},98.0L{bx + 6.4:.1f},111.0"
            f"Q{bx + 5.6:.1f},106.0,{bx + 2.0:.1f},103.6Q{bx:.1f},101.6,{bx:.1f},98.0Z",
            "#EAE2D2",
        )
    # Right side return scroll brace supporting upper overhang
    b.path("M164,98L170,98L164,113Z", shade("#A6B49E", 0.30))
    # Cantilevered upper cumba floor projecting wider in pistachio-sage clapboard
    b.two_plane_wall(28, 52, 108, 36, 46, "#C8D8BC", texture="wood", plinth=False, seed=36)
    for sy in range(60, 96, 7):
        b.rect(28, sy, 108, 0.8, "#72866C", a=0.22)
    # Crisp cream trim molding & pilasters framing cumba bay
    b.rect(27, 95.8, 146, 3.2, "#F2EDE0", rx=0.6)
    b.rect(27, 52, 4.2, 46, "#F4EFE4")
    b.rect(132, 52, 4.2, 46, "#E2DCCE")
    # Tall arched upper Ottoman windows with delicate cream kafes diamond grilles
    for wx in (38, 63, 88, 112):
        b.cutout_window(
            wx, 60, 17, 29, arched=True, mullions=False, day_tint="#445E70",
            lintel_col="#F4EFE4", sill_col="#F2EDE0", frame_col="#F4EFE4",
            interior=_yali_interior,
        )
    # Recessed shaded side return windows (upper & lower)
    for rwy, rwh in ((61, 26), (112, 24)):
        b.arch(148, rwy, 12, rwh, "#2D3840", a=0.48)
        b.arch(149, rwy + 1.0, 10, rwh - 2.0, "#384E5C")
        b.arch(149.8, rwy + 1.8, 8.4, rwh - 3.6, grad=lin_grad(149, rwy, 149, rwy + rwh, "#F5CC82", "#C47836"), a=0.62, is_lit=True)
        for is_l in (False, True):
            b.rect(149, rwy + rwh * 0.48, 10, 1.0, "#DCD6CA", is_lit=is_l)
        b.rect(147.6, rwy + rwh - 1.2, 12.8, 2.0, "#DCD6CA", rx=0.4)
    # Wide overhanging Ottoman hipped terracotta barrel-tile roof + tucked white dentil cornice
    b.cornice_dentils(30, 53.0, 140, 3.8, "#F2EDE0", hi="#FFFFFF", shadow_col="#2C2428", step=6.5, side_split_x=136)
    b.poly([(14, 54.4), (96, 27), (144, 27), (138, 54.4)], grad=lin_grad(14, 27, 138, 54.4, "#B85E48", "#843C2E"))
    b.poly([(138, 54.4), (144, 27), (185, 54.4)], shade("#7A362A", 0.34))
    b.tile_roof_courses(96, 144, 27, 14, 138, 54.4, "#9E4C38", rows=4)
    b.rect(94, 26, 52, 2.8, "#D47C62", rx=0.8)
    # Wooden jetty mooring bollards on quay
    for bx in (33, 127):
        b.rect(bx, 150, 4.2, 8.2, "#5E3E2E", rx=0.8)
        b.rect(bx - 0.8, 148.8, 5.8, 2.0, "#7C523E", rx=0.5)
    # Graceful crescent-prow Ottoman kaik wooden rowboat floating squarely in Bosphorus water
    b.path("M121,164.0Q143,172.0,167,163.5Q169,160.5,170,159.5Q163,164.1,143,164.1Q125,164.1,118,159.5Z", "#7E3E2C")
    b.path("M119,160.5Q143,165.3,169,160.5L167,163.5Q143,168.5,121,163.7Z", "#C8A06E")
    b.rect(139, 161.9, 8.0, 1.4, "#5A2E22")
    # Thin rope tying kaik prow directly to right quay mooring bollard
    b.beam(121, 162.0, 129, 154.0, 0.8, "#C6AC84", a=0.82)
    return b.to_dict()


def _brass_lantern(b: BuildingCanvas, cx: float, top_y: float, r: float = 4.0) -> None:
    """Crisp pierced-brass Moroccan diamond lantern (redrawn on Blue Hour so never a soft blob!)."""
    cy = top_y + 10.0
    b.glow_halo(cx, cy, r * 3.8, "#FFE6A0", "#D97E3E", 0.56)
    for is_l in (False, True):
        b.rect(cx - 0.5, top_y, 1.0, 5.4, "#2C1D1A", is_lit=is_l)
        b.poly([(cx - r * 0.72, cy - r * 0.35), (cx, cy - r * 1.15), (cx + r * 0.72, cy - r * 0.35)], "#C89B48" if not is_l else "#523522", is_lit=is_l)
        b.poly([(cx - r * 0.72, cy - r * 0.35), (cx + r * 0.72, cy - r * 0.35), (cx + r * 0.52, cy + r * 0.58), (cx - r * 0.52, cy + r * 0.58)],
               "#FFEEA8" if is_l else "#E8B85C", a=0.92, is_lit=is_l)
        b.poly([(cx - r * 0.52, cy + r * 0.58), (cx + r * 0.52, cy + r * 0.58), (cx, cy + r * 1.18)], "#C89B48" if not is_l else "#523522", is_lit=is_l)
        # Fine brass silhouette ribs kept razor-sharp at Blue Hour
        b.rect(cx - 0.4, cy - r * 0.35, 0.8, r * 0.94, "#4A2E1E", a=0.72, is_lit=is_l)
        b.rect(cx - r * 0.65, cy - r * 0.38, r * 1.30, 0.8, "#4A2E1E", a=0.80, is_lit=is_l)


def _marrakech_souk_arch() -> dict[str, Any]:
    b = BuildingCanvas("marrakech_souk_arch", "Souk Arcade", "regional", ["urban"], "MA", "market_bazaar")
    # Lush courtyard date-palm fronds peeking behind upper-left roof terrace
    b.foliage(48, 42, 16, 11, "#2E5438", "#4B7E4A", "#86B06A", seed=39)
    # Warm rose-ochre tadelakt plaster facade + shaded terracotta return wall
    b.two_plane_wall(26, 56, 112, 34, GROUND_Y - 56, "#DC9F7A", texture="plaster", plinth=False, seed=38)
    # Lower carved limestone dado plinth
    b.rect(25, 162, 113, 10, "#C49E82")
    b.rect(138, 162, 34, 10, shade("#A68268", 0.32))
    # Stepped Moroccan crenellated merlons w/ emerald-glazed qarmoud tile caps
    for mx in range(28, 134, 16):
        b.rect(mx, 44, 10.6, 10, "#D89872", rx=0.6)
        b.poly([(mx - 1.2, 44.4), (mx + 5.3, 39.2), (mx + 11.8, 44.4)], "#2A7A68")
    # Shaded parapet side return cap
    b.rect(138, 49, 34, 8, shade("#B87E5C", 0.28))
    b.rect(138, 47.4, 34, 2.4, "#205E50")
    # Exposed dark cedar arar beam ends projecting under eaves
    b.rect(24, 54, 114, 4.4, "#8E5A3C")
    for vx in range(30, 134, 12):
        b.rect(vx, 58.6, 3.2, 3.0, "#462A1E", rx=0.4)
    # Vivid turquoise-cobalt-gold zellige mosaic frieze strictly inside front wall
    b.rect(27, 63.4, 110, 8.6, "#F4EDE0")
    for zx in range(33, 132, 9):
        b.poly([(zx, 64.6), (zx + 3.6, 67.7), (zx, 70.8), (zx - 3.6, 67.7)], "#267C7E" if (zx // 9) % 2 == 0 else "#C85A3C")
        b.ellipse(zx, 67.7, 1.2, 1.2, "#F2C456")
    b.eaves_shadow(26, 58, 146, 5)
    # Twin deep recessed Moorish keyhole/horseshoe arches with carved cream alfiz borders
    for idx, ax in enumerate((35, 86)):
        # Outer rectangular carved cream stucco alfiz frame
        b.rect(ax - 3.0, 80, 44, 92, "#EFE6D6", rx=0.8)
        b.rect(ax - 1.2, 82, 40.4, 90, "#C98D68", rx=0.6)
        # Decorative turquoise sebka diamonds in upper spandrel corners
        for sx in (ax + 4.0, ax + 34.0):
            b.poly([(sx, 84.4), (sx + 2.6, 87.0), (sx, 89.6), (sx - 2.6, 87.0)], "#28767A")
        # Dark recessed vaulted souk alcove
        b.arch(ax + 1.0, 88, 36, 84, "#3A2226")
        b.arch(ax + 4.0, 91, 30, 81, grad=lin_grad(ax, 91, ax, 172, "#744230", "#321C22"))
        # Warm golden interior wash glow in Blue Hour
        b.ellipse(ax + 19, 128, 15, 22, grad=rad_grad(ax + 19, 128, 24, "#FFE6A0", "#D97E3E", 0.48, 0.0), is_lit=True)
        if idx == 0:
            # Left alcove: wooden dowel rod & hanging handwoven Berber kilim rugs w/ fringe!
            b.rect(ax + 4.4, 116.2, 29.0, 2.2, "#462A1E", rx=0.6)
            b.rect(ax + 6.4, 118, 11.4, 34, "#B8423A", rx=0.8)
            b.rect(ax + 6.4, 121.6, 11.4, 1.4, "#F2C662")
            b.poly([(ax + 12.1, 127), (ax + 16.0, 134), (ax + 12.1, 141), (ax + 8.2, 134)], "#F4DFBA")
            b.poly([(ax + 12.1, 130.5), (ax + 14.0, 134), (ax + 12.1, 137.5), (ax + 10.2, 134)], "#2A5A78")
            for fx in (7.4, 10.0, 12.6, 15.2):
                b.rect(ax + fx, 152, 1.0, 3.2, "#EFE2CA")
            b.rect(ax + 19.6, 122, 11.4, 30, "#2F6082", rx=0.8)
            b.poly([(ax + 25.3, 129), (ax + 28.8, 135), (ax + 25.3, 141), (ax + 21.8, 135)], "#F2C662")
            b.poly([(ax + 25.3, 132.2), (ax + 27.0, 135), (ax + 25.3, 137.8), (ax + 23.6, 135)], "#D25842")
            for fx in (20.6, 23.2, 25.8, 28.4):
                b.rect(ax + fx, 152, 1.0, 3.0, "#EFE2CA")
        else:
            # Right alcove: cedar bazaar counter w/ spice cones & grounded brass berrad teapot
            b.rect(ax + 4.4, 142, 29.2, 30, "#6E422C")
            b.rect(ax + 3.4, 140.4, 31.2, 2.8, "#945E40", rx=0.6)
            # Colorful saffron, paprika & turmeric spice mounds in terracotta bowls
            for sx, sc in ((ax + 9.6, "#E8A630"), (ax + 18.8, "#C63D2F"), (ax + 27.8, "#D46E2A")):
                b.poly([(sx - 3.6, 140.4), (sx, 132.6), (sx + 3.6, 140.4)], sc)
                b.rect(sx - 3.8, 139.2, 7.6, 2.0, "#A8563C", rx=0.5)
            # Back wooden display shelf holding gleaming Moroccan brass berrad teapot
            b.rect(ax + 8.6, 127.6, 20.8, 2.0, "#4E2E20", rx=0.4)
            b.ellipse(ax + 19.0, 124.2, 3.8, 3.4, "#D9AE54")
            b.poly([(ax + 16.4, 121.6), (ax + 19.0, 118.4), (ax + 21.6, 121.6)], "#E6BF6A")
            b.beam(ax + 22.4, 124.6, ax + 25.4, 121.0, 1.0, "#C89A44")
            b.ellipse(ax + 14.8, 124.0, 1.6, 2.2, "#C89A44")
        # Crisp pierced-brass Moroccan hanging lantern inside each arch (redrawn on Blue Hour!)
        _brass_lantern(b, ax + 19.0, 91.2, r=3.8)
        # Stepped interior stone sill
        b.rect(ax + 1.0, 169.4, 36, 2.6, "#D8BEA2", rx=0.5)
    # Shaded right return wall: upper arched cobalt-painted mashrabiya window & lower vent arch
    b.arch(145, 84, 18, 26, "#2E4A5C")
    b.arch(146.8, 86, 14.4, 24, "#3A5A6E")
    b.arch(147.6, 87.2, 12.8, 21.6, grad=lin_grad(147, 87, 147, 108, "#F8D284", "#C87836"), a=0.72, is_lit=True)
    for is_l in (False, True):
        for gx in (150.6, 154.0, 157.4):
            b.rect(gx, 87.4, 0.9, 21.4, "#264050", a=0.86, is_lit=is_l)
        for gy in (93, 99, 104):
            b.rect(147.4, gy, 13.2, 0.9, "#264050", a=0.86, is_lit=is_l)
    b.rect(143.6, 109.4, 20.8, 2.2, "#C49C80", rx=0.5)
    b.arch(149, 126, 10, 16, "#2C1E22", a=0.75)
    # Sidewalk bazaar props: woven straw basket (left) & glazed turquoise amphora (right)
    b.poly([(18, GROUND_Y), (28, GROUND_Y), (30, 158), (16, 158)], "#C69A5A")
    b.rect(15.4, 156.6, 15.2, 2.2, "#DFBA78", rx=0.6)
    for by in (161, 165, 169):
        b.rect(17.2, by, 11.6, 0.8, "#946A36", a=0.45)
    # Glazed emerald-turquoise Moroccan amphora urn with gouache sheen
    b.ellipse(154, 161.5, 6.2, 9.6, grad=lin_grad(148, 152, 160, 171, "#3A948A", "#1C5652"))
    b.ellipse(151.6, 158.6, 1.5, 4.4, "#88DCD2", a=0.40)
    b.rect(151.6, 148.6, 4.8, 5.0, "#2A7A72")
    b.rect(150.6, 147.4, 6.8, 1.8, "#56B0A4", rx=0.6)
    b.rect(150, 170.0, 8.0, 2.0, "#2A1E22", a=0.35)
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
