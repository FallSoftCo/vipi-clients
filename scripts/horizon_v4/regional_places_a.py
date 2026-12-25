"""Regional Places Wave 3 (#13–#18) — lineless gouache vernacular architecture."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, scallop_path, shade

def _kyoto_machiya_teahouse() -> dict[str, Any]:
    b = BuildingCanvas("kyoto_machiya_teahouse", "Kyoto Machiya", "regional", ["urban", "suburban"], "JP", "cafe_bakery")
    # Small curling teakettle steam wisp rising behind roof
    b.steam(136, 36, 0.72)
    # Upper sweeping kawara-slate tiled roof with ridge beam & bronze onigawara caps
    b.path("M20,58Q44,44,58,32L142,32Q156,44,180,58Q142,53,100,53Q58,53,20,58Z",
           grad=lin_grad(20, 32, 180, 58, "#5A6578", "#2E3544"))
    for rx in range(52, 152, 13):
        b.rect(rx, 36, 1.6, 18, "#232936", a=0.42)
    b.path("M56,32Q100,29,144,32L143,36.5Q100,33.5,57,36.5Z", "#3B4354")
    for fx in (56, 144):
        b.ellipse(fx, 33.5, 3.4, 3.8, "#3B4354")
        b.ellipse(fx, 33.5, 1.3, 1.3, "#D8B058")
    # Upper yakisugi smoked-cedar facade with warm backlit koshi lattice screen
    b.two_plane_wall(34, 54, 96, 36, 36, "#5C4238", texture="wood", plinth=False, seed=4)
    b.eaves_shadow(34, 54, 132, 5.5)
    b.rect(42, 60, 80, 24, "#F6E8CC", rx=0.6)
    b.rect(42, 60, 80, 24, grad=lin_grad(42, 60, 42, 84, "#FFE89E", "#E69642"), a=0.88, rx=0.6, is_lit=True)
    for is_l in (False, True):
        for lx in range(44, 122, 6):
            b.rect(lx, 60, 2.2, 24, "#36251F", is_lit=is_l)
        b.rect(42, 71.4, 80, 1.2, "#36251F", is_lit=is_l)
        b.rect(42, 59.5, 80, 2.0, "#2E1F1A", is_lit=is_l)
        b.rect(42, 82.8, 80, 2.2, "#2E1F1A", is_lit=is_l)
    # Shaded right upper lattice window with recessed frame
    b.rect(138.4, 60.4, 21.2, 21.2, "#2C1E1A", rx=0.8)
    b.rect(140, 62, 18, 18, "#E8D8B8", rx=0.4)
    b.rect(140, 62, 18, 18, "#FFD888", a=0.78, rx=0.6, is_lit=True)
    for is_l in (False, True):
        for lx in range(142, 158, 5):
            b.rect(lx, 62, 1.6, 18, "#2C1E1A", is_lit=is_l)
    # Lower projecting hisashi kawara-slate eave canopy
    b.path("M14,96Q44,86,58,82L144,82Q158,86,184,96Q144,92,100,92Q56,92,14,96Z",
           grad=lin_grad(14, 82, 184, 96, "#556074", "#2B3140"))
    for rx in range(38, 166, 12):
        b.rect(rx, 85, 1.4, 8.0, "#232936", a=0.40)
    # Lower ground teahouse timber facade
    b.two_plane_wall(34, 92, 96, 36, GROUND_Y - 92, "#4E3830", texture="wood", plinth=False, seed=6)
    b.eaves_shadow(34, 92, 132, 6.5)
    b.rect(34, 91.5, 132, 2.8, "#2C1D18")
    # Copper rain-chain (kusari-doi) linked by dark bronze rod
    b.rect(129.6, 94, 0.9, 69, "#3E2C22")
    for ry in range(97, 160, 7):
        b.ellipse(130, ry, 1.8, 2.2, "#9C7450")
    # Luminous shoji sliding doors with razor-sharp kumiko lattice (BOTH day & night!)
    b.rect(42, 114, 80, 50, "#F8EED8", rx=0.8)
    b.rect(42, 114, 80, 50, grad=lin_grad(42, 114, 42, 164, "#FFF2C0", "#E8983E"), a=0.92, rx=0.8, is_lit=True)
    for is_l in (False, True):
        for lx in range(42, 123, 10):
            b.rect(lx, 114, 1.4, 50, "#3F2B22", is_lit=is_l)
        for ly in (129, 144):
            b.rect(42, ly, 80, 1.3, "#3F2B22", is_lit=is_l)
        b.rect(42, 155, 80, 9.0, "#5E3E2E", is_lit=is_l)
    b.glow_halo(82, 138, 42, "#FFE088", "#E88E38", 0.30)
    # Split indigo-dyed noren curtain panels with white mon family-crest circles (above mullions!)
    b.rect(39, 98, 86, 2.2, "#2A1F1A")
    for is_l in (False, True):
        nc = "#243756" if not is_l else "#1F304A"
        for nx in (44, 69, 94):
            b.rect(nx, 100, 21.0, 22.0, nc, rx=1.2, is_lit=is_l)
            b.ellipse(nx + 10.5, 110.5, 4.0, 4.0, "#F8F0E0", a=0.88 if not is_l else 0.78, is_lit=is_l)
    # Stone plinth, threshold stepstone & tsukubai stone water basin beneath rain-chain
    b.rect(34, 164, 132, 8.0, "#867E78")
    b.ellipse(82, 169.5, 14.0, 3.6, "#BEB4A8")
    b.ellipse(130, 168.0, 5.8, 3.8, "#9C948E")
    b.ellipse(130, 166.0, 4.0, 1.7, "#6AA4B4")
    # Twin hanging vermilion chochin paper lanterns
    b.chochin_lantern(36, 116, 8.4, 14.0)
    b.chochin_lantern(127, 116, 8.4, 14.0)
    # Shaded side window with recessed frame & low teahouse wooden bench (shogi)
    b.rect(137.4, 116.4, 23.2, 29.2, "#2C1E1A", rx=0.8)
    b.rect(139, 118, 20, 26, "#E8D8B8", rx=0.4)
    b.rect(139, 118, 20, 26, "#FFD888", a=0.82, rx=0.6, is_lit=True)
    for is_l in (False, True):
        b.rect(148.4, 118, 1.2, 26, "#34241E", is_lit=is_l)
        b.rect(139, 130.5, 20, 1.2, "#34241E", is_lit=is_l)
    b.rect(13, 159, 24, 3.2, "#7C5036", rx=0.6)
    b.rect(15, 158, 20, 2.0, "#C4423A")
    b.rect(16, 162.2, 2.2, 9.8, "#4A3022")
    b.rect(32, 162.2, 2.2, 9.8, "#4A3022")
    b.ellipse(23, 156.2, 2.8, 2.0, "#467062")  # matcha chawan bowl
    return b.to_dict()


def _azulejo_tile(b: BuildingCanvas, x: float, y: float, s: float, a: float = 0.52) -> None:
    """Crisp cobalt-blue & marigold-gold geometric Portuguese azulejo tile."""
    h = s * 0.5
    b.poly([(x + h, y), (x + s, y + h), (x + h, y + s), (x, y + h)], "#2E64A8", a=a)
    b.ellipse(x + h, y + h, s * 0.16, s * 0.16, "#E6B84C", a=min(1.0, a + 0.16))


def _lisbon_azulejo_townhouse() -> dict[str, Any]:
    b = BuildingCanvas("lisbon_azulejo_townhouse", "Lisbon Azulejo", "regional", ["urban", "suburban"], "PT", "home")
    # Classic Iberian terracotta chimney with clay pot
    b.roof_chimney(124, 24, 10.5, 24.0, "#C05E44", with_steam=False)
    # Terracotta barrel-tile hip roof with ridge cap & shingle courses
    b.poly([(30, 56), (48, 34), (132, 34), (126, 56)], grad=lin_grad(30, 34, 128, 56, "#CC6648", "#964432"))
    b.tile_roof_courses(48, 130, 34, 30, 126, 56, "#B4543C", rows=3)
    b.poly([(126, 56), (132, 34), (156, 34), (170, 56)], grad=lin_grad(126, 34, 170, 56, "#863E30", "#5C2A24"))
    b.tile_roof_courses(132, 156, 34, 126, 170, 56, "#723228", rows=3)
    b.rect(47, 32.5, 110, 3.0, "#8E4030", rx=0.8)
    # Warm cream facade with shaded return wall & crisp corner quoins
    b.two_plane_wall(36, 56, 92, 38, GROUND_Y - 56, "#F2EAE0", texture="plaster", seed=9)
    b.cornice_dentils(33, 52, 138, 6.4, "#E2D6C6", "#FAF4EC", "#2E2028", step=6.5, side_split_x=128)
    # Authentic ordered cobalt-blue & marigold-gold azulejo tilework frieze & full lower dado grid!
    for tx in range(40, 120, 9):
        _azulejo_tile(b, tx, 61.5, 7.6, a=0.58)
    for ty in (106, 116, 126, 136, 146):
        for tx in range(40, 120, 9):
            _azulejo_tile(b, tx, ty, 7.6, a=0.46)
    # Thin cobalt horizontal tile borders framing the azulejo bands
    b.rect(38, 60.0, 88, 1.3, "#2E64A8", a=0.65)
    b.rect(38, 70.0, 88, 1.3, "#2E64A8", a=0.65)
    b.rect(38, 104.2, 88, 1.3, "#2E64A8", a=0.65)
    # Upper story shuttered French balcony doors with Edison pendants
    for wx in (48, 88):
        b.cutout_window(wx, 73, 20, 27, shutters="#B8523B", day_tint="#40566E",
                        lintel_col="#2E64A8", sill_col="#EAE2D6", frame_col="#38282A",
                        interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.5, 4.0, "#38282A", il))
    # Continuous wrought-iron Lisbon Juliet balcony + stone slab + cast drop shadow
    b.rect(42, 101.5, 78, 3.2, "#2A1E26", a=0.28)
    b.rect(40, 99.5, 82, 2.8, "#DFD4C6", rx=0.6)
    b.rect(41, 91.5, 80, 1.4, "#2A2834")
    for rx in range(44, 120, 6):
        b.rect(rx, 91.5, 1.2, 8.2, "#2A2834")
    # Small decorative balcony geranium planters tucked behind rails
    for gx in (58, 98):
        b.ellipse(gx, 96.5, 5.2, 2.8, "#4A784C")
        b.ellipse(gx - 2.0, 95.8, 1.9, 1.7, "#E05A5A")
        b.ellipse(gx + 2.0, 96.0, 1.8, 1.6, "#F08480")
    # Ground floor shuttered window w/ flowerbox & blue house-number plaque
    b.cutout_window(46, 121, 24, 27, shutters="#B8523B", flowerbox=True, day_tint="#3E546A",
                    lintel_col="#2E64A8", sill_col="#EAE2D6", frame_col="#38282A",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.5, 4.0, "#38282A", il))
    b.rect(81, 128, 7.6, 5.4, "#2E64A8", rx=0.6)
    b.rect(82.4, 129.6, 4.8, 2.2, "#F8F4EC", rx=0.4)
    # Recessed terracotta-painted arched Lisbon paneled door with glowing transom
    b.panel_door(92, 120, 23, 52, "#B4503B", arched=True, transom=True, step_col="#DFD4C4")
    b.brass_sconce(84.8, 120, 3.0)
    # Shaded right facade: upper shuttered window + petite lower arched window
    b.cutout_window(140, 74, 16, 22, shutters="#8E3C2E", day_tint="#36485C",
                    lintel_col="#284E82", sill_col="#C2B6AA", frame_col="#2E2224",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.0, 3.6, "#2E2224", il))
    b.cutout_window(139, 124, 18, 24, arched=True, day_tint="#36485C",
                    lintel_col="#284E82", sill_col="#C2B6AA", frame_col="#2E2224",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.5, 4.0, "#2E2224", il))
    # Street-level terracotta potted bougainvillea shrub on right & olive pot on left
    b.potted_plant(25, GROUND_Y, pot_w=10.5, pot_h=10.5, pot_col="#BC6248",
                   deep_col="#385842", mid_col="#608E5A", lit_col="#A0C280", seed=141)
    b.potted_plant(168, GROUND_Y, pot_w=11.5, pot_h=11.5, pot_col="#B45A40",
                   deep_col="#36563E", mid_col="#5A8656", lit_col="#98BE7C", blossom="#D84E8A", seed=144)
    return b.to_dict()


def _moroccan_courtyard_riad() -> dict[str, Any]:
    b = BuildingCanvas("moroccan_courtyard_riad", "Moroccan Riad", "regional", ["urban", "suburban"], "MA", "home")
    # Rooftop peeking palm frond silhouette rising from inner courtyard garden
    b.path("M118,52Q132,30,148,36Q134,40,124,52Z", "#3E6644")
    b.path("M116,52Q118,28,134,26Q126,38,120,52Z", "#5C8A58")
    b.path("M112,52Q98,32,88,42Q102,42,110,52Z", "#4E7A4E")
    # Warm blush-terracotta tadelakt lime-plaster walls with shaded return wall
    b.two_plane_wall(34, 54, 96, 36, GROUND_Y - 54, "#DE9270", texture="plaster", seed=13)
    # Stepped Moroccan crenellated merlons with pointed caps & emerald qarmoud trim
    for mx in range(36, 130, 15):
        b.rect(mx, 46, 10.0, 9.0, lit("#DE9270", 0.10))
        b.poly([(mx - 0.5, 46), (mx + 5.0, 41), (mx + 10.5, 46)], lit("#DE9270", 0.18))
    b.rect(32, 53.0, 136, 3.0, "#3A7268", rx=0.5)
    b.cornice_dentils(32, 55.5, 136, 5.4, "#BA6E54", "#F0B092", "#2C1822", step=6.5, side_split_x=130)
    # Turquoise & gold geometric zellige mosaic frieze strip
    for zx in range(40, 124, 9):
        b.poly([(zx + 3.5, 62.5), (zx + 7, 65.5), (zx + 3.5, 68.5), (zx, 65.5)], "#387C78", a=0.72)
        b.ellipse(zx + 3.5, 65.5, 1.3, 1.3, "#EFC45C", a=0.82)
    # Projecting carved cedar mashrabiya lattice bay window on corbels (razor-sharp at night!)
    for cx in (54, 68, 82, 96, 110):
        b.rect(cx, 94.5, 3.6, 5.0, "#4E2E22")
    b.rect(50, 71, 64, 24, "#5E3828", rx=1.4)
    b.rect(48, 69.5, 68, 3.0, "#42261C", rx=0.8)
    b.rect(54, 74, 56, 18, "#E8BA72", rx=0.8)
    b.rect(54, 74, 56, 18, grad=lin_grad(54, 74, 54, 92, "#FFF2BE", "#E69238"), a=0.92, rx=0.8, is_lit=True)
    for is_l in (False, True):
        for lx in range(56, 110, 5):
            b.rect(lx, 74, 1.8, 18, "#4A2C20", is_lit=is_l)
        b.rect(54, 82.4, 56, 1.5, "#4A2C20", is_lit=is_l)
    b.glow_halo(82, 83, 28, "#FFE28E", "#E88E38", 0.28)
    # Ornate turquoise/cobalt/gold zellige mosaic alfiz portal frame
    b.rect(57, 106, 50, 66, "#38746E", rx=1.4)
    b.rect(60, 109, 44, 63, "#EED8BA", rx=0.8)
    for ty in range(112, 166, 9):
        for tx in (58.0, 102.0):
            b.poly([(tx + 2.5, ty), (tx + 5.0, ty + 2.5), (tx + 2.5, ty + 5.0), (tx, ty + 2.5)], "#EFC45C", a=0.88)
    # Sculpted Moroccan pointed horseshoe keyhole arch doorway
    b.arch(65, 113, 34, 59, "#3F262C")
    b.ellipse(82, 130, 18.5, 16.0, "#3F262C")
    b.arch(69, 117, 26, 55, grad=lin_grad(82, 117, 82, 172, "#7C4630", "#3A2226"))
    b.ellipse(82, 131, 14.5, 13.0, grad=rad_grad(82, 130, 18, "#FFE8A4", "#C8723E", 0.88, 0.72))
    b.ellipse(82, 131, 14.5, 13.0, grad=rad_grad(82, 130, 22, "#FFF4C4", "#DE7E3C", 0.96, 0.30), is_lit=True)
    # Carved cedar double doors partially recessed beneath golden arch
    b.rect(69, 142, 26, 30, "#6E3E2A")
    b.rect(81.3, 142, 1.4, 30, "#3A2018")
    for nx in (74, 78, 86, 90):
        for ny in (150, 158, 164):
            b.ellipse(nx, ny, 0.9, 0.9, "#D8AE58")
    # Hanging pierced-brass Moroccan lantern on chain (crisp silhouette BOTH day & night!)
    for is_l in (False, True):
        b.rect(81.4, 114, 1.2, 8.8, "#2E1C1E", is_lit=is_l)
        b.poly([(82, 122.2), (86.4, 129.0), (77.6, 129.0)], "#B88430" if is_l else "#D8A84E", is_lit=is_l)
        b.poly([(86.4, 129.0), (82, 136.0), (77.6, 129.0)], "#FFF0A8" if is_l else "#FFEEA8", is_lit=is_l)
        b.poly([(82, 124.2), (84.4, 129.0), (82, 133.8), (79.6, 129.0)], "#FFF6CE", a=0.92, is_lit=is_l)
    b.glow_halo(82, 129.5, 18, "#FFE69C", "#E88A38", 0.44)
    # Carved marble threshold step
    b.rect(62, 168.5, 40, 3.5, "#EAE2D6", rx=0.6)
    # Shaded right facade: arched keyhole upper window & lower emerald zellige vent arch
    b.cutout_window(140, 76, 16, 22, arched=True, day_tint="#3B4658", lintel_col="#386E66",
                    sill_col="#C6B4A6", frame_col="#322024",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 3.0, 3.8, "#322024", il))
    b.arch(142, 124, 12, 18, "#366862")
    b.arch(144, 126, 8, 14, "#243C3E")
    b.ellipse(148, 132, 2.6, 3.0, "#F2C672", a=0.72, is_lit=True)
    # Glazed emerald terracotta amphorae flanking portal + potted bougainvillea
    for px, pc in ((51, "#3A746E"), (113, "#B85E42")):
        b.ellipse(px, 164.5, 4.6, 6.2, pc)
        b.rect(px - 2.2, 155.5, 4.4, 4.0, pc, rx=0.6)
        b.rect(px - 3.0, 154.5, 6.0, 1.6, lit(pc, 0.18), rx=0.5)
    b.potted_plant(26, GROUND_Y, pot_w=12.0, pot_h=11.5, pot_col="#B85C42",
                   deep_col="#365A3E", mid_col="#5C8A58", lit_col="#9AC07C", blossom="#E2648C", seed=151)
    return b.to_dict()


def _nordic_fjord_boathouse() -> dict[str, Any]:
    b = BuildingCanvas("nordic_fjord_boathouse", "Fjord Boathouse", "regional", ["rural"], "NO", "train_subway")
    # Small curling hearth woodsmoke & stone chimney rooted solidly into roof slope
    b.roof_chimney(124, 30, 9.5, 30.0, "#7C7472", with_steam=True)
    # Calm layered slate-blue fjord water w/ tapered wave glints & night lantern reflection
    b.water_pool(100, 165, 86, 10.5, "#3E6F88")
    b.rect(42, 160, 44, 1.4, "#B8DCE8", a=0.44, rx=0.7)
    b.rect(112, 163, 38, 1.4, "#B8DCE8", a=0.42, rx=0.7)
    # Broken golden water reflection beneath glowing wharf lantern & front window at Blue Hour
    for ry, rw, al in ((158, 14, 0.56), (162, 10, 0.40), (166, 7, 0.24)):
        b.ellipse(83, ry, rw * 0.5, 1.2, "#FFD888", a=al, is_lit=True)
    for ry, rw, al in ((159, 18, 0.44), (164, 12, 0.28)):
        b.ellipse(63, ry, rw * 0.5, 1.2, "#FFE098", a=al, is_lit=True)
    # Cross-braced dark soaked timber pier pilings & weathered cedar deck
    for px in (40, 68, 100, 128, 156):
        b.rect(px, 146, 5.8, 22, "#4B372E")
        b.rect(px, 156, 5.8, 12, "#2F2426", a=0.52)
    b.beam(44, 149, 69, 160, 1.8, "#3B2B24")
    b.beam(128, 149, 105, 160, 1.8, "#3B2B24")
    b.rect(28, 142, 144, 5.4, "#8E694C", rx=0.8)
    b.rect(28, 142, 144, 1.6, "#BA9472")
    # Small clinker wooden rowboat floating cleanly inside left fjord water
    b.poly([(22, 162), (50, 162), (45, 168.0), (27, 168.0)], "#6E4632")
    b.poly([(23, 162), (49, 162), (47, 164.0), (25, 164.0)], "#E8DFD2")
    # Falun-red vertical board-and-batten boathouse walls w/ shaded return wall
    b.two_plane_wall(44, 74, 80, 36, 68, "#A23E36", texture="wood", plinth=False, seed=15)
    # Front gable triangle
    b.poly([(44, 74), (84, 34), (124, 74)], lit("#A23E36", 0.08))
    # Steep slate-shingle pitched roof with crisp ridge courses strictly inside slope
    b.poly([(84, 28), (170, 76), (160, 80), (84, 36)], "#2B3442")
    b.poly([(84, 28), (124, 74), (160, 80), (170, 76)], "#222936")
    for k in (0.30, 0.56, 0.80):
        lx = 84 + 40 * k
        rx = 84 + 86 * k
        ry = 30 + 46 * k
        b.rect(lx, ry, max(2.0, rx - lx - 1), 1.3, "#4A566A", a=0.38)
    b.poly([(32, 76), (84, 28), (84, 36), (40, 79)], "#424E60")
    # Crisp chalk-white Nordic cornerboards, fascia & gable bargeboards
    b.poly([(42, 75), (84, 32), (84, 37), (46, 77)], "#F8F4EC")
    b.poly([(84, 32), (126, 75), (122, 77), (84, 37)], "#F8F4EC")
    b.rect(43, 74, 3.2, 68, "#F8F4EC")
    b.rect(121.2, 74, 3.2, 68, "#F8F4EC")
    # White-trimmed gable louver vent & loft casement window
    b.ellipse(84, 43.2, 4.2, 4.2, "#F8F4EC")
    b.ellipse(84, 43.2, 2.8, 2.8, "#5A3828")
    b.rect(81.6, 42.6, 4.8, 1.0, "#F8F4EC")
    b.cutout_window(73, 52, 22, 17, day_tint="#445C70", lintel_col="#F8F4EC",
                    sill_col="#F8F4EC", frame_col="#F8F4EC",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 1.8, 3.2, "#322424", il))
    # Main facade Nordic casement window w/ white frame & flowerbox
    b.cutout_window(52, 96, 23, 25, day_tint="#445C70", lintel_col="#F8F4EC",
                    sill_col="#F8F4EC", frame_col="#F8F4EC", flowerbox=True,
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.2, 4.0, "#322424", il))
    # Cross-braced double boathouse cargo doors framed in crisp white trim
    b.rect(86.5, 96.5, 29.0, 45.5, "#F8F4EC", rx=0.8)
    b.rect(89.0, 99.0, 24.0, 43.0, "#5E382E")
    b.rect(100.3, 99.0, 1.4, 43.0, "#3A221C")
    for dx in (89.0, 101.7):
        b.beam(dx + 1.0, 101.0, dx + 10.3, 139.0, 1.8, "#7D4E3E")
        b.beam(dx + 10.3, 101.0, dx + 1.0, 139.0, 1.8, "#7D4E3E")
        b.rect(dx + 9.2 if dx == 89.0 else dx + 1.0, 121.0, 1.6, 4.5, "#E4B854")
    # Classic red-and-white lifebuoy ring mounted on left corner wall + glowing brass sconce
    b.ellipse(150, 128, 5.2, 5.2, "#F8F4EC")
    b.rect(144.8, 126.8, 10.4, 2.4, "#C84238")
    b.rect(148.8, 122.8, 2.4, 10.4, "#C84238")
    b.ellipse(150, 128, 2.6, 2.6, shade("#A23E36", 0.28))
    b.brass_sconce(82.5, 104, 3.2)
    # Shaded right facade white-trimmed harbor window
    b.cutout_window(135, 96, 18, 21, day_tint="#384E60", lintel_col="#E4DFD6",
                    sill_col="#E4DFD6", frame_col="#EAE4DC",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.0, 3.6, "#2E2220", il))
    # Iron mooring bollard & coiled hemp rope on right pier
    b.rect(155, 136.5, 4.2, 5.8, "#2C2E38", rx=0.8)
    b.rect(154, 135.5, 6.2, 1.8, "#464A58", rx=0.5)
    b.ellipse(147, 141.0, 5.0, 2.0, "#C8A46E")
    return b.to_dict()


def _santorini_cycladic_dome() -> dict[str, Any]:
    b = BuildingCanvas("santorini_cycladic_dome", "Santorini Dome", "regional", ["rural", "suburban"], "GR", "sleeping")
    # Classic stepped whitewashed Cycladic lime-plaster cubes w/ cool Aegean lavender shadow
    b.two_plane_wall(34, 102, 54, 14, GROUND_Y - 102, "#F6F4F0", texture="plaster", plinth=False, seed=17)
    b.rect(34, 101, 56, 3.0, "#2C64B4", rx=0.8)
    b.two_plane_wall(82, 76, 62, 26, GROUND_Y - 76, "#FCFBF8", texture="plaster", plinth=False, seed=19)
    # Cool lavender-blue shadow seam along right return wall (iconic Santorini twilight!)
    b.rect(144, 76, 26, GROUND_Y - 76, grad=lin_grad(144, 76, 170, GROUND_Y, "#C8D0E0", "#9EA8C2"))
    b.rect(82, 75, 64, 3.0, "#FAF9F6", rx=1.0)
    # Arched whitewashed drum supporting the cobalt Cycladic dome
    b.rect(88, 66, 52, 11, "#F6F4F0", rx=1.2)
    b.rect(126, 66, 14, 11, "#CDD4E4")
    for wx in (96, 109, 122):
        b.arch(wx, 69, 6.2, 7.5, "#3E5876")
        b.arch(wx + 0.8, 70, 4.6, 5.8, "#FFE69E", a=0.88, is_lit=True)
    # Iconic cobalt-blue Cycladic dome w/ smooth painted gouache sheen & crisp finial cross
    b.dome(114, 67, 29, 28, "#2C64B4", ribs=False)
    b.path("M91,63Q96,46,109,42Q101,50,97,64Z", "#7CA8E2", a=0.45)
    b.rect(112.6, 31, 2.8, 9.5, "#2C64B4")
    b.rect(108.8, 34, 10.4, 2.5, "#2C64B4")
    # Authentic Cycladic twin-arch bellcote (kampanario) with hanging bronze bells
    b.rect(40, 68, 34, 35, "#F6F4F0", rx=1.8)
    b.rect(40, 68, 34, 3.0, "#2C64B4", rx=0.8)
    b.ellipse(57, 66, 4.2, 4.2, "#F6F4F0")
    b.ellipse(57, 66, 2.2, 2.2, "#2C64B4")
    for bx in (44, 60):
        b.arch(bx, 76, 10.5, 19.0, "#4F6B8C")
        b.arch(bx + 1.0, 77.6, 8.5, 17.4, "#88B0D4")
        b.rect(bx + 4.8, 76.5, 1.0, 4.5, "#3E3430")
        b.poly([(bx + 2.2, 87), (bx + 8.3, 87), (bx + 6.8, 80.5), (bx + 3.7, 80.5)], "#C89C4E")
        b.ellipse(bx + 5.2, 87.5, 1.4, 1.2, "#8A682E")
    # Upper & left arched Cycladic windows w/ cobalt louvered shutters & glowing pendants
    b.cutout_window(99, 92, 22, 24, arched=True, shutters="#2C64B4", day_tint="#3E5674",
                    sill_col="#E4E2DC", frame_col="#2A4672",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 3.0, 3.8, "#2A4672", il))
    b.cutout_window(49, 120, 19, 24, arched=True, shutters="#2C64B4", day_tint="#3E5674",
                    sill_col="#E4E2DC", frame_col="#2A4672",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 3.0, 3.8, "#2A4672", il))
    # Recessed cobalt arched chapel door w/ glowing transom, brass knob & stepped lime threshold
    b.panel_door(101, 128, 24, 44, "#2C64B4", arched=True, transom=True, step_col="#E8E4DE")
    b.rect(96, 168.5, 34, 3.5, "#F2EFEA", rx=0.6)
    b.brass_sconce(96.0, 130, 3.0)
    # Shaded right facade arched Cycladic window
    b.cutout_window(150, 96, 14, 20, arched=True, day_tint="#384E68",
                    sill_col="#B4BCCC", frame_col="#264066",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.5, 3.2, "#264066", il))
    # Grounded terracotta amphora overflowing w/ vibrant magenta bougainvillea (ZERO floating oval!)
    b.potted_plant(27, GROUND_Y, pot_w=12.0, pot_h=12.0, pot_col="#C2684A",
                   deep_col="#3E6244", mid_col="#628E58", lit_col="#9EC080", blossom="#D84688", seed=171)
    # Subtle lime plinth grounding the left stepped volume
    b.rect(34, 166.5, 48, 5.5, "#DFDCD4")
    b.rect(144, 160, 26, 12.0, "#B8C2D4")
    b.potted_plant(158, 160, pot_w=9.5, pot_h=8.5, pot_col="#C2684A",
                   deep_col="#3E6244", mid_col="#628E58", lit_col="#9EC080", blossom="#E85A98", seed=175)
    return b.to_dict()


def _alpine_spruce(b: BuildingCanvas, cx: float, by: float, h: float = 42.0) -> None:
    """Layered Monument Valley x Ghibli alpine spruce tree (zero circle blobs!)."""
    b.rect(cx - 2.0, by - 9.0, 4.0, 9.0, "#4E3426")
    tiers = ((0.20, 14.5, 16.0), (0.44, 12.0, 14.5), (0.68, 9.0, 12.5), (0.88, 6.0, 10.0))
    for frac, hw, th in tiers:
        ty = by - h * frac
        b.poly([(cx - hw, ty), (cx, ty - th), (cx + hw, ty)], "#2F4E3E")
        b.poly([(cx - hw, ty), (cx, ty - th), (cx + hw * 0.10, ty)], "#487458")


def _swiss_alpine_chalet() -> dict[str, Any]:
    b = BuildingCanvas("swiss_alpine_chalet", "Alpine Chalet", "regional", ["rural"], "CH", "home")
    # Robust fieldstone hearth chimney w/ curling pine woodsmoke
    b.roof_chimney(124, 24, 12.0, 32.0, "#8E847C", with_steam=True)
    # Warm honey-larch timber upper walls & whitewashed plaster ground floor w/ shaded return wall
    b.two_plane_wall(40, 74, 90, 34, 52, "#9F7046", texture="wood", plinth=False, seed=21)
    b.poly([(40, 74), (85, 36), (130, 74)], lit("#9F7046", 0.10))
    b.two_plane_wall(40, 126, 90, 34, GROUND_Y - 126, "#EFE7DA", texture="plaster", plinth=True, seed=23)
    # Deep overhanging alpine slate-shingle gable roof (solid right slope — zero notch gap!)
    b.poly([(85, 29), (180, 82), (168, 88), (128, 74), (85, 40)], "#383034")
    b.poly([(85, 29), (180, 82), (168, 88), (130, 74)], "#2D262B")
    for k in (0.34, 0.58, 0.80):
        lx, rx, ry = 85 + 45 * k, 85 + 95 * k, 32 + 50 * k
        b.rect(lx, ry, max(2.0, rx - lx - 1), 1.3, "#645658", a=0.38)
    b.poly([(14, 82), (85, 29), (85, 40), (24, 88)], "#5C4740")
    b.poly([(14, 82), (85, 29), (85, 32.2), (17, 84.2)], "#8E7466")  # sunlit eaves ridge
    # Exposed dark timber purlin beam ends under gable overhang
    for px, py in ((42, 72), (56, 61), (112, 61), (126, 72)):
        b.rect(px - 2.0, py, 4.0, 4.8, "#4A3022", rx=0.5)
    # Cute diamond attic gable loft window glowing warmly at night
    b.poly([(85, 46), (92, 54), (85, 62), (78, 54)], "#4A3022")
    b.poly([(85, 48.2), (89.8, 54), (85, 59.8), (80.2, 54)], "#FFE89E", is_lit=True)
    b.poly([(85, 48.2), (89.8, 54), (85, 59.8), (80.2, 54)], "#506478", a=0.72)
    b.rect(84.4, 48, 1.2, 12, "#3A241A", is_lit=True)
    b.rect(80.2, 53.4, 9.6, 1.2, "#3A241A", is_lit=True)
    # Upper story shuttered alpine casement windows w/ glowing pendants
    for wx in (50, 92):
        b.cutout_window(wx, 78, 22, 22, shutters="#446C52", day_tint="#445A6E",
                        lintel_col="#5A3A26", sill_col="#6E482C", frame_col="#3E281E",
                        interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.2, 3.6, "#3E281E", il))
    # Cantilevered carved timber balcony on angled brackets casting shadow on plaster
    b.rect(36, 122, 98, 4.2, "#2E1C22", a=0.28)
    for bx in (46, 84, 120):
        b.beam(bx, 122, bx, 130, 3.0, "#5C3A24")
    b.rect(34, 118, 102, 4.2, "#6E462C", rx=0.6)
    b.rect(34, 106.5, 102, 2.2, "#7C5234", rx=0.5)
    for rx in range(38, 134, 7):
        b.rect(rx, 108.5, 3.4, 9.5, "#5E3B26", rx=0.6)
    # Lush cascading alpine red geranium boxes lined along balcony rail
    for gx in (50, 74, 98, 118):
        b.path(scallop_path(gx, 105.0, 15, 7.5, lobes=4, seed=gx, flat_bottom=True), "#3C6242")
        for ox, oy in ((-3.5, 104.2), (0.0, 103.0), (3.5, 104.2)):
            b.ellipse(gx + ox, oy, 2.2, 2.0, "#DC4C4C")
            b.ellipse(gx + ox - 0.6, oy - 0.6, 0.8, 0.7, "#F89A8E", a=0.72)
    # Shaded right facade shuttered upper window
    b.cutout_window(139, 82, 16, 20, shutters="#34523E", day_tint="#384C5E",
                    lintel_col="#4E3222", sill_col="#5A3A28", frame_col="#34221A",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.0, 3.4, "#34221A", il))
    # Recessed walnut arched entrance door w/ glowing transom & brass sconce
    b.panel_door(62, 134, 23, 38, "#603A28", arched=True, transom=True, step_col="#D8CEBE")
    b.brass_sconce(57.5, 136, 3.2)
    # Recessed dark timber woodshed alcove w/ stacked split birch/pine firewood logs
    b.rect(94, 144, 30, 28, "#3E2B24", rx=1.4)
    b.poly([(92, 144), (126, 144), (124, 141), (94, 141)], "#5C4438")
    for row_i, ry in enumerate((150, 157, 164.5)):
        off = 2.0 if row_i % 2 == 1 else 0.0
        for lx in (99 + off, 105.5 + off, 112 + off, 118.5 + off):
            if lx < 122:
                b.ellipse(lx, ry, 3.1, 2.8, "#C69664" if (int(lx) + row_i) % 2 == 0 else "#A8784C")
                b.ellipse(lx - 0.6, ry - 0.6, 1.1, 1.0, "#EFE0C2", a=0.62)
    # Ground-floor shaded right window + alpine spruce tree on left
    b.cutout_window(139, 136, 16, 18, day_tint="#384C5E", lintel_col="#8C7E72",
                    sill_col="#C2B8AC", frame_col="#362620",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.0, 3.4, "#362620", il))
    _alpine_spruce(b, 19, GROUND_Y, 46.0)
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
