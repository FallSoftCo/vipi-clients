"""Home Styles Wave B (#63–#70): 8 iconic residential architectural plates (category='home')."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, rad_grad, shade


def build_home_styles_b() -> list[dict[str, Any]]:
    return [
        _home_desert_adobe_casita(),
        _home_japanese_machiya_home(),
        _home_tropical_stilt_bungalow(),
        _home_modern_glass_penthouse(),
        _home_canal_houseboat(),
        _home_suburban_colonial_house(),
        _home_italian_terracotta_apartment(),
        _home_seoul_brick_villa(),
    ]


def _home_desert_adobe_casita() -> dict[str, Any]:
    b = BuildingCanvas("home_desert_adobe_casita", "Adobe Casita", "home", ["rural", "suburban"], "US", "home")
    # Sculpted rounded Santa Fe Pueblo stepped adobe walls
    b.rect(40, 72, 102, 98, grad=lin_grad(40, 72, 142, 170, "#DF9E74", "#BC7852"), rx=6.0)
    b.rect(128, 86, 36, 84, grad=lin_grad(128, 86, 164, 170, "#BA744E", "#8F5438"), rx=5.0)
    b.rect(58, 52, 62, 26, grad=lin_grad(58, 52, 120, 78, "#E6A87E", "#C8845C"), rx=5.5)
    # Soft sunlit sand parapet highlights
    b.rect(62, 52.8, 54, 2.2, "#F6CBA4", a=0.65, rx=1.0)
    b.rect(44, 72.8, 92, 2.2, "#F6CBA4", a=0.58, rx=1.0)
    # Projecting peeled-cedar vigas roof beams casting crisp drop shadows
    for vx in (48, 62, 76, 90, 104, 118, 132):
        b.ellipse(vx + 0.8, 82.6, 2.5, 2.4, "#5E3224", a=0.38)
        b.ellipse(vx, 81.4, 2.4, 2.4, "#6C4630")
        b.ellipse(vx - 0.5, 80.9, 1.0, 0.9, "#9E6E4E", a=0.55)
    for vx in (66, 80, 94, 108):
        b.ellipse(vx, 61.6, 2.0, 2.0, "#6C4630")
    # Deep-set glowing adobe windows w/ rustic cedar lintels
    b.cutout_window(52, 104, 22, 24, day_tint="#5C7E90", lintel_col="#7C5236", sill_col="#D8A078")
    b.cutout_window(114, 104, 18, 22, day_tint="#5C7E90", lintel_col="#7C5236", sill_col="#D8A078")
    b.cutout_window(78, 64, 22, 12, mullions=False, day_tint="#5C7E90", lintel_col="#7C5236", sill_col="#D8A078")
    # Vibrant turquoise recessed Santa Fe wooden portal door
    b.arch(80, 118, 24, 52, "#7C5236")
    b.arch(82.4, 120.4, 19.2, 49.6, "#3C9696")
    b.rect(86, 126, 12, 12, "#FFEBA2", a=0.86, rx=0.6, is_lit=True)
    for is_l in (False, True):
        b.rect(91.5, 126, 1.0, 12, "#2A6B6B", is_lit=is_l)
    b.rect(85.6, 144, 12.8, 18, "#2E7A7A", rx=0.6)
    b.ellipse(98.0, 152, 1.0, 1.0, "#E8C66A")
    # Crimson chili ristra hanging beside turquoise door w/ green twine loop
    b.rect(75.6, 118.4, 1.2, 3.2, "#466840")
    for ry in range(122, 146, 4):
        b.ellipse(76.2, ry, 2.0, 2.8, "#C63C32" if (ry // 4) % 2 == 0 else "#A82A22")
    # Adobe terrace base, clay pottery vessel & prickly pear cactus (clear of wall)
    b.rect(38, 168.4, 128, 3.6, "#B6805C", rx=1.2)
    b.ellipse(152, 165, 5.4, 6.2, "#B86042")
    b.rect(149, 157, 6.0, 2.8, "#9E4C34", rx=0.6)
    b.ellipse(24, 162, 5.0, 7.6, "#4D7A52")
    b.ellipse(18, 150, 4.2, 6.2, "#5D8C5E")
    b.ellipse(30, 149, 4.0, 5.8, "#4D7A52")
    b.ellipse(18, 144, 1.6, 1.4, "#F2984A")
    b.brass_sconce(107, 124, 2.6)
    return b.to_dict()


def _home_japanese_machiya_home() -> dict[str, Any]:
    b = BuildingCanvas("home_japanese_machiya_home", "Machiya Home", "home", ["urban", "suburban"], "JP", "home")
    # Sweeping dark-silver kawara clay-tile upper roof
    b.poly([(24, 72), (48, 50), (154, 50), (174, 72)], grad=lin_grad(24, 50, 174, 72, "#525C68", "#353C46"))
    b.tile_roof_courses(48, 154, 50, 24, 174, 72, "#46505C", rows=3)
    b.rect(46, 48.0, 110, 3.2, "#6E7884", rx=0.8)
    # Warm dark-cedar townhouse facade & plaster upper band
    b.two_plane_wall(36, 72, 108, 22, GROUND_Y - 72, "#5C4030", texture="wood", plinth=False, seed=641)
    b.eaves_shadow(36, 72, 130, 5.2)
    # Upper shoji lattice screen glowing warmly amber inside dark timber frame
    b.rect(44, 80, 92, 22, "#382820", rx=0.6)
    b.rect(46, 82, 88, 18, "#EFE8D6")
    b.rect(46, 82, 88, 18, grad=lin_grad(46, 82, 46, 100, "#FFF4C4", "#EA9B42"), a=0.86, is_lit=True)
    for is_l in (False, True):
        for lx in range(53, 134, 7):
            b.rect(lx, 82, 1.0, 18, "#3B281E", is_lit=is_l)
        b.rect(46, 90.5, 88, 1.0, "#3B281E", is_lit=is_l)
    # Lower projecting hisashi kawara tile eave over ground-floor kōshi facade
    b.poly([(28, 118), (38, 106), (144, 106), (150, 118)], "#46505C")
    b.rect(36, 118, 108, 3.6, "#2E1E1A", a=0.35)
    # Vertical cedar kōshi lattice bay glowing gently with backlit shōji paper
    b.rect(42, 124, 52, 42, "#38261E")
    b.rect(44, 126, 48, 38, "#F2E9D6")
    b.rect(44, 126, 48, 38, grad=lin_grad(44, 126, 44, 164, "#FFF4C4", "#EA9B42"), a=0.88, is_lit=True)
    for is_l in (False, True):
        for lx in range(47, 92, 4):
            b.rect(lx, 126, 1.2, 38, "#4A3224", is_lit=is_l)
        b.rect(44, 144, 48, 1.2, "#4A3224", is_lit=is_l)
    # Sliding wooden genkan entry w/ classic indigo split noren curtain
    b.rect(100, 124, 34, 46, "#38261E")
    b.rect(102, 126, 30, 44, "#FFEBA2", a=0.68, is_lit=True)
    for is_l in (False, True):
        b.rect(102, 126, 30, 16, "#2F4868", is_lit=is_l)
        b.rect(111.5, 130, 1.0, 12, "#FFEBA2" if is_l else "#2A3C52", is_lit=is_l)
        b.rect(121.5, 130, 1.0, 12, "#FFEBA2" if is_l else "#2A3C52", is_lit=is_l)
        b.ellipse(107, 134, 2.0, 2.0, "#F6F0E4", a=0.82, is_lit=is_l)
        b.ellipse(117, 134, 1.4, 1.4, "#F6F0E4", a=0.72, is_lit=is_l)
        b.ellipse(127, 134, 2.0, 2.0, "#F6F0E4", a=0.82, is_lit=is_l)
    # Hanging warm paper chochin lantern beside entry + stone threshold
    b.rect(136, 118, 0.8, 6.0, "#2E2424")
    b.glow_halo(136.4, 129.0, 11.0, "#FFE0A0", "#E88238", 0.42)
    b.ellipse(136.4, 129.0, 3.6, 5.2, "#F6EFE2")
    b.ellipse(136.4, 129.0, 3.4, 4.9, "#FFDC94", a=0.82, is_lit=True)
    b.rect(36, 168.4, 130, 3.6, "#8E8A84")
    # Copper rain-chain (kusari-doi) & sculpted crimson Japanese maple
    for ry in range(118, 166, 7):
        b.ellipse(39.0, ry, 1.2, 2.0, "#B87A4A")
    b.rect(164.8, 150, 2.4, 22, "#4B362C")
    b.foliage(166, 142, 11.0, 9.2, "#6E2B2A", "#B2463A", "#DF7452", seed=642)
    return b.to_dict()


def _home_tropical_stilt_bungalow() -> dict[str, Any]:
    b = BuildingCanvas("home_tropical_stilt_bungalow", "Stilt Bungalow", "home", ["rural"], "ID", "home")
    # Arching coastal coconut palm silhouette on left
    b.beam(24.0, 172.0, 20.0, 118.0, 3.2, "#6B523E")
    b.beam(20.0, 118.0, 22.0, 82.0, 2.4, "#7C6048")
    for ang_pts in (
        [(22, 82), (8, 72), (2, 82)],
        [(22, 82), (10, 62), (22, 58)],
        [(22, 82), (34, 62), (44, 70)],
        [(22, 82), (38, 82), (46, 94)],
    ):
        b.path(f"M{ang_pts[0][0]},{ang_pts[0][1]}Q{ang_pts[1][0]},{ang_pts[1][1]},{ang_pts[2][0]},{ang_pts[2][1]}Q{ang_pts[1][0]},{ang_pts[1][1] + 5},{ang_pts[0][0]},{ang_pts[0][1]}Z", "#48744C")
    # Coral-sand plinth pad & cross-braced teak timber stilts
    b.rect(38, 168.4, 128, 3.6, "#DFC8A6", rx=0.8)
    for sx in (48, 84, 120, 152):
        b.rect(sx, 134, 5.4, 35, "#60422C")
    b.beam(53, 140, 84, 166, 1.8, "#4D3424")
    b.beam(125, 140, 152, 166, 1.8, "#4D3424")
    # Steep tropical hipped palm-shingle roof w/ vented ridge gable
    b.poly([(24, 96), (72, 50), (132, 50), (176, 96)], grad=lin_grad(24, 50, 176, 96, "#8C623E", "#5C3E28"))
    b.tile_roof_courses(72, 132, 50, 24, 176, 96, "#7A5434", rows=4)
    b.rect(86, 44, 32, 7.6, "#4E3422", rx=0.8)
    # Warm cream & teak bungalow cabin perched on stilts
    b.two_plane_wall(44, 96, 104, 14, 38, "#E8D8BE", texture="wood", plinth=False, seed=651)
    b.eaves_shadow(44, 96, 118, 5.4)
    # Louvered teal-sage tropical shutters & central glowing cabin doorway
    b.cutout_window(54, 104, 20, 20, shutters="#4C827E", day_tint="#5C7C92", lintel_col="#5E3E2A", sill_col="#5E3E2A")
    b.cutout_window(118, 104, 20, 20, shutters="#4C827E", day_tint="#5C7C92", lintel_col="#5E3E2A", sill_col="#5E3E2A")
    b.rect(88, 102, 18, 32, "#5E3C26", rx=0.6)
    b.rect(91, 105, 12, 14, "#FFEBA2", a=0.88, rx=0.4, is_lit=True)
    # Wide elevated wrap-around teak verandah deck, balustrade & hanging porch lantern
    b.rect(36, 132, 128, 5.6, "#8E5E38", rx=0.8)
    b.rect(38, 121, 124, 1.4, "#7C5030")
    for bx in range(42, 160, 8):
        if 86 <= bx <= 108:
            continue
        b.rect(bx, 122, 1.0, 10.2, "#7C5030")
    # Wooden verandah staircase down to coral sand
    b.rect(86, 137.6, 22, 31.0, "#9E6C42")
    for sy in range(142, 168, 5):
        b.rect(86, sy, 22, 1.2, "#5C3C26")
    b.brass_sconce(110, 106, 3.0)
    return b.to_dict()


def _home_modern_glass_penthouse() -> dict[str, Any]:
    b = BuildingCanvas("home_modern_glass_penthouse", "Glass Penthouse", "home", ["urban"], "global", "home")
    # Ground stone-and-glass podium base lifting the terraced penthouse
    b.two_plane_wall(42, 114, 102, 20, GROUND_Y - 114, "#C8C4BA", texture="stone", plinth=False, seed=661)
    b.rect(144, 114, 20, GROUND_Y - 114, "#8E8A80", a=0.35)
    b.cutout_window(
        52, 128, 44, 28, mullions=False, day_tint="#5C7C8E", lintel_col="#EAE6DC", sill_col="#EAE6DC",
        interior=lambda c, x, y, w, h, l: [
            c.rect(x + w * 0.5 - 0.6, y, 1.2, h, "#2C3842", is_lit=l),
            c.pendant_lamp(x + w * 0.28, y + 0.8, 5.2, "#2A282C", is_lit=l),
        ],
    )
    b.rect(108, 128, 22, 44, "#3A4650", rx=0.6)
    b.rect(111, 131, 16, 38, "#FFEBA2", a=0.72, is_lit=True)
    # Cantilevered architectural concrete terrace deck + cedar soffit
    b.rect(22, 104, 152, 10.4, "#ECEAE2", rx=1.0)
    b.rect(24, 114.4, 148, 3.8, "#8C5A34")
    for dlx in (34, 68, 136, 160):
        b.ellipse(dlx, 117.4, 1.3, 0.7, "#FFEFA8", a=0.90, is_lit=True)
    # Terraced rooftop glass apartment pavilion w/ cedar roof soffit
    b.rect(42, 42, 108, 6.2, "#ECEAE2", rx=0.8)
    b.rect(44, 48.2, 104, 4.4, "#966038")
    b.rect(48, 52.6, 94, 51.4, "#2C3842", rx=0.8)
    b.glow_halo(95, 78, 30.0, "#FFEBB2", "#E89C44", 0.34)
    b.rect(50, 54.6, 90, 47.4, grad=lin_grad(50, 54, 50, 102, "#7CA6B6", "#C2DCE2"))
    b.poly([(56, 102), (72, 54.6), (78, 54.6), (62, 102)], "#EFF8FA", a=0.28)
    b.rect(50, 54.6, 90, 47.4, grad=lin_grad(50, 54, 50, 102, "#FFF4C4", "#EA9B42"), a=0.88, is_lit=True)
    for is_l in (False, True):
        # Cozy interior penthouse living room (pendant, sofa, bookshelf, plant) + mullions
        b.rect(58, 86, 26, 10, "#5C4030", rx=1.2, a=0.58, is_lit=is_l)
        b.rect(112, 66, 16, 36, "#4A3A32", a=0.46, is_lit=is_l)
        b.pendant_lamp(71, 55, 10, "#2A282C", is_lit=is_l)
        for mx in (78, 108):
            b.rect(mx, 54.6, 1.5, 47.4, "#2C3842", is_lit=is_l)
    # Crisp glass terrace guardrail & overflowing balcony planter troughs
    b.rect(24, 92.0, 148, 1.4, "#3A4650")
    b.rect(24, 93.4, 148, 10.6, "#B6D4DE", a=0.26)
    for px, seed in ((32, 662), (160, 663)):
        b.rect(px - 6.8, 99.0, 13.6, 5.0, "#BA6848", rx=0.6)
        b.foliage(px, 95.0, 10.0, 6.8, "#3B6244", "#62905C", "#A4C688", seed=seed)
    return b.to_dict()


def _home_canal_houseboat() -> dict[str, Any]:
    b = BuildingCanvas("home_canal_houseboat", "Canal Houseboat", "home", ["urban", "suburban"], "NL", "home")
    # Shimmering Dutch canal water surface & warm porthole reflections
    b.water_pool(100, 162, 89, 10.4, "#3A7A96")
    for rx, rw in ((46, 22), (88, 28), (132, 20)):
        b.rect(rx, 158.0, rw, 1.2, "#B8E2EC", a=0.42, rx=0.5)
    for rx in (68, 98, 128):
        b.rect(rx - 6, 162.5, 12, 1.6, "#FFD884", a=0.42, rx=0.6, is_lit=True)
    # Wooden mooring posts standing in canal
    for px in (24, 174):
        b.rect(px, 134, 6.4, 30, "#5A3F2E", rx=0.6)
        b.rect(px - 0.6, 133, 7.6, 1.8, "#7C5840", rx=0.4)
    # Gently pitched zinc cabin roof & tiny woodstove chimney pipe
    b.rect(128, 72, 4.4, 18, "#2C3036")
    b.rect(126.4, 70, 7.6, 2.4, "#3E444C", rx=0.4)
    b.ellipse(134, 64, 4.8, 2.6, "#F4ECE4", a=0.28)
    b.path("M42,92Q100,80,154,92L152,98L44,98Z", "#4A5864")
    # Cozy honey-cedar houseboat cabin walls & wide curtain-framed windows
    b.rect(46, 98, 106, 38, "#C28C5C", rx=1.4)
    for wx in range(52, 148, 8):
        b.rect(wx, 98, 1.0, 38, "#8A5B36", a=0.35)
    for wx in (54, 88, 120):
        b.cutout_window(wx, 104, 24, 20, mullions=True, day_tint="#5C7E92", lintel_col="#EFE6D8", sill_col="#EFE6D8")
    # Terracotta rooftop flowerboxes seated cleanly on curved zinc roof
    for fx, fy, fc, seed in ((64, 87.2, "#E8565C", 671), (98, 84.8, "#F2B642", 672), (132, 87.2, "#E8687C", 673)):
        b.rect(fx - 8, fy, 16, 4.6, "#BE6444", rx=0.6)
        b.foliage(fx, fy - 1.8, 9.6, 5.2, "#395E40", "#62905C", "#A0C488", blossom=fc, seed=seed)
    # Classic dark-navy painted steel houseboat hull w/ crimson waterline stripe
    b.path("M28,136L170,136L158,158L40,158Z", "#2E3E50")
    b.path("M36,151L162,151L158,158L40,158Z", "#C2463A")
    b.rect(28, 134, 142, 3.0, "#EFE6D8", rx=0.6)
    # Glowing brass hull portholes along boat side
    for px in (62, 94, 126):
        b.ellipse(px, 144.0, 4.6, 4.6, "#D8B058")
        b.ellipse(px, 144.0, 3.1, 3.1, "#4B6878")
        b.ellipse(px, 144.0, 3.1, 3.1, "#FFEBA2", a=0.92, is_lit=True)
    # Hanging bow deck lantern
    b.brass_sconce(38, 124, 2.8)
    return b.to_dict()


def _home_suburban_colonial_house() -> dict[str, Any]:
    b = BuildingCanvas("home_suburban_colonial_house", "Colonial House", "home", ["suburban", "rural"], "US", "home")
    # Classic red-brick end chimney
    b.rect(142, 34, 12, 42, "#A8483C", rx=0.6)
    b.rect(140.4, 32, 15.2, 2.6, "#EFE6D6", rx=0.4)
    # Symmetrical charcoal-slate gable roof w/ 2 charming gabled dormers
    b.poly([(24, 78), (48, 46), (144, 46), (168, 78)], grad=lin_grad(24, 46, 168, 78, "#4A5260", "#323842"))
    b.tile_roof_courses(48, 144, 46, 24, 168, 78, "#3F4754", rows=3)
    for dx in (56, 118):
        b.poly([(dx - 2, 62), (dx + 10, 50), (dx + 22, 62)], "#38404C")
        b.rect(dx + 1, 61, 18, 17, "#EAE4D8")
        b.cutout_window(dx + 4, 63, 12, 12, day_tint="#5C7C92", lintel_col="#FFFFFF", sill_col="#FFFFFF")
    # Crisp soft-ivory clapboard two-story facade & white cornice dentils
    b.two_plane_wall(36, 78, 112, 14, GROUND_Y - 78, "#EDE8DC", texture="wood", plinth=False, seed=681)
    for sy in range(84, 166, 8):
        b.rect(36, sy, 112, 0.8, "#B8B0A0", a=0.25)
    b.cornice_dentils(32, 74.6, 134, 4.6, "#F6F2EA", hi="#FFFFFF", shadow_col="#2E2630", step=6.4, side_split_x=148)
    b.eaves_shadow(36, 79.2, 126, 4.5)
    # Symmetrical 5-window Colonial layout w/ forest-green louvered shutters
    for wx in (48, 83, 118):
        b.cutout_window(wx, 88, 18, 22, shutters="#3E6B4C", day_tint="#5C7C92", lintel_col="#FFFFFF", sill_col="#FFFFFF")
    for wx in (48, 118):
        b.cutout_window(wx, 126, 18, 24, shutters="#3E6B4C", day_tint="#5C7C92", lintel_col="#FFFFFF", sill_col="#FFFFFF")
    # Classic columned portico + crimson paneled front door w/ glowing sidelights
    b.rect(76, 118, 32, 4.2, "#F6F2EA", rx=0.6)
    b.poly([(74, 118), (92, 110), (110, 118)], "#FFFFFF")
    for cx in (79, 101):
        b.rect(cx, 122.2, 4.0, 41.0, "#F6F2EA")
    b.rect(85, 128, 14, 35, "#9C342C", rx=0.6)
    b.rect(88, 132, 8, 8, "#FFEBA2", a=0.88, rx=0.4, is_lit=True)
    # Glowing vertical glass sidelights flanking crimson Colonial front door
    for slx in (83.2, 99.6):
        b.rect(slx, 128.4, 2.0, 22.0, "#6E90A0")
        b.rect(slx, 128.4, 2.0, 22.0, "#FFEBA2", a=0.86, is_lit=True)
    b.ellipse(96.4, 148, 1.0, 1.0, "#E6C26A")
    # Brick front stoop & manicured boxwood shrubs
    b.rect(36, 165.4, 126, 6.6, "#9C8E80")
    b.rect(74, 163.2, 36, 8.8, "#AE5644")
    for sy in (166.2, 169.0):
        b.rect(74, sy, 36, 1.0, "#6E3228", a=0.52)
    b.foliage(26, 164, 11.0, 7.6, "#375C3E", "#5A8652", "#96BA7C", seed=682)
    b.foliage(168, 164, 11.0, 7.6, "#375C3E", "#5A8652", "#96BA7C", seed=683)
    b.brass_sconce(105, 126, 2.6)
    return b.to_dict()


def _home_italian_terracotta_apartment() -> dict[str, Any]:
    b = BuildingCanvas("home_italian_terracotta_apartment", "Terracotta Apartment", "home", ["urban", "suburban"], "IT", "home")
    # Aged Roman terracotta chimney pots behind pitched tile roof
    for cx in (46, 54, 134):
        b.rect(cx, 28, 4.8, 14, "#BA6646", rx=0.4)
        b.rect(cx - 0.6, 27, 6.0, 1.8, "#DFC2A0")
    b.poly([(28, 52), (56, 36), (144, 36), (170, 52)], grad=lin_grad(28, 36, 170, 52, "#CE6846", "#96462E"))
    b.tile_roof_courses(56, 144, 36, 28, 170, 52, "#B45638", rows=2)
    # Sun-washed golden-ochre Roman apartment plaster wall
    b.two_plane_wall(36, 52, 108, 22, GROUND_Y - 52, "#DF9E64", texture="plaster", plinth=False, seed=691)
    b.cornice_dentils(32, 48.6, 138, 5.2, "#EFE0CA", hi="#FFF6E8", shadow_col="#4E3024", step=6.4, side_split_x=144)
    b.eaves_shadow(36, 53.8, 130, 4.8)
    # 2 upper floors w/ sage-green louvered shutters & cascading geranium balconies
    for ry in (66, 100):
        b.rect(36, ry + 26.8, 108, 1.8, "#EAD8C0")
        for wx in (48, 84, 118):
            b.cutout_window(wx, ry, 18, 24, shutters="#4E7A5C", day_tint="#5C7C92", lintel_col="#F6EAD8", sill_col="#DFCAB0")
        if ry == 100:
            # Central wrought-iron balcony overflowing w/ trailing ivy & crimson geraniums
            b.rect(74, 118, 38, 1.4, "#2A2C30")
            for bx in range(76, 112, 5):
                b.rect(bx, 119, 0.8, 7.6, "#2A2C30")
            b.foliage(84, 125.0, 9.0, 5.0, "#396040", "#5F8C58", "#9DC284", blossom="#DF4C46", seed=692)
            b.foliage(102, 125.4, 8.6, 4.6, "#396040", "#5F8C58", "#9DC284", blossom="#E86258", seed=693)
    # Travertine lower stringcourse shadow, arched timber portone & mullion
    b.rect(34, 132, 134, 3.0, "#EFE0CA")
    b.rect(36, 135, 130, 1.6, "#4E3024", a=0.24)
    b.arch(78, 138, 26, 34, "#EFE0CA")
    b.arch(80.6, 140.6, 20.8, 31.4, "#6A422C")
    b.arch(82.4, 142.4, 17.2, 8.8, "#FFEBA2", a=0.80, is_lit=True)
    for is_l in (False, True):
        b.rect(90.4, 142.4, 1.2, 8.8, "#462A1C", is_lit=is_l)
    b.rect(90.4, 151.6, 1.2, 20.4, "#462A1C")
    b.cutout_window(46, 142, 22, 22, arched=True, day_tint="#5C7C92", lintel_col="#F6EAD8", sill_col="#DFCAB0")
    b.cutout_window(116, 142, 20, 22, arched=True, day_tint="#5C7C92", lintel_col="#F6EAD8", sill_col="#DFCAB0")
    b.brass_sconce(108, 144, 2.6)
    b.potted_plant(26, GROUND_Y, pot_w=10.6, pot_h=9.6, pot_col="#C06846", deep_col="#395E40", mid_col="#5F8B58", lit_col="#9EC286", blossom="#DF584C", seed=694)
    return b.to_dict()


def _home_seoul_brick_villa() -> dict[str, Any]:
    b = BuildingCanvas("home_seoul_brick_villa", "Seoul Brick Villa", "home", ["urban"], "KR", "home")
    # Stepped rooftop terrace pergola w/ warm string bulbs & potted shrubs
    b.rect(48, 30, 2.2, 18, "#4A3A32")
    b.rect(88, 30, 2.2, 18, "#4A3A32")
    b.rect(44, 28, 50, 2.8, "#7C563C", rx=0.5)
    for sx in (54, 66, 78):
        b.ellipse(sx, 33.4, 3.2, 2.2, "#FFD884", a=0.24, is_lit=True)
        b.ellipse(sx, 33.4, 1.1, 1.1, "#FFF4BC", a=0.95, is_lit=True)
    b.foliage(68, 42, 14.0, 7.6, "#395F42", "#62905C", "#A4C68E", seed=701)
    # Warm Seoul red-brick upper stories contrasting w/ pale limestone ground podium
    b.two_plane_wall(36, 48, 108, 22, GROUND_Y - 48, "#B45A46", texture="brick", plinth=False, seed=702)
    b.rect(144, 48, 22, GROUND_Y - 48, "#5E302C", a=0.28)
    b.rect(34, 45.2, 134, 4.4, "#ECE6DA", rx=0.6)
    b.eaves_shadow(36, 49.6, 130, 4.2)
    # Recessed upper Seoul billa balconies w/ dark-steel railings & warm lit sliding glass
    for ry in (58, 96):
        b.rect(44, ry, 58, 28, "#343C46", rx=0.8)
        b.rect(46, ry + 2, 54, 24, grad=lin_grad(46, ry, 46, ry + 26, "#789CAE", "#B2CCD4"))
        b.rect(46, ry + 2, 54, 24, grad=lin_grad(46, ry, 46, ry + 26, "#FFF4C4", "#EA9B42"), a=0.88, is_lit=True)
        for is_l in (False, True):
            b.rect(72.4, ry + 2, 1.2, 24, "#2B323A", is_lit=is_l)
            b.pendant_lamp(59, ry + 2, 4.6, "#2C2A2E", is_lit=is_l)
        # Sleek dark steel balcony guardrail + potted balcony herb
        b.rect(42, ry + 18.6, 62, 1.3, "#2A3036")
        for bx in range(44, 104, 6):
            b.rect(bx, ry + 19.8, 0.8, 8.2, "#2A3036")
        b.foliage(52, ry + 25.0, 6.8, 4.2, "#395E40", "#62905C", "#A0C488", seed=703 + int(ry))
        b.cutout_window(112, ry + 2, 24, 22, day_tint="#5C7C92", lintel_col="#ECE6DA", sill_col="#ECE6DA")
    # Pale limestone ground podium + warm timber café-style residential lobby entry
    b.rect(36, 134, 108, 38, "#E6DFD2")
    b.rect(144, 134, 22, 38, "#B4AA9A")
    b.rect(34, 132.4, 134, 2.8, "#F8F2E8")
    b.rect(46, 140, 48, 32, "#4B3428", rx=0.8)
    b.rect(48.4, 142.4, 43.2, 29.6, "#FFEBA2", a=0.82, is_lit=True)
    for is_l in (False, True):
        b.rect(69.4, 142.4, 1.2, 29.6, "#3B281E", is_lit=is_l)
    b.cutout_window(104, 142, 30, 22, mullions=False, day_tint="#5C7C92", lintel_col="#F8F2E8", sill_col="#B4AA9A")
    b.brass_sconce(98, 144, 2.8)
    # Slender street ginkgo tree framing right corner cleanly inside viewBox
    b.rect(172, 148, 2.4, 24, "#544234")
    b.foliage(173, 139, 10.6, 10.0, "#8E7A30", "#C8AA42", "#F0D86E", seed=705)
    return b.to_dict()
