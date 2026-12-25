"""Regional Places Wave 4 (#19–#24) — lineless gouache vernacular architecture."""

from __future__ import annotations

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
