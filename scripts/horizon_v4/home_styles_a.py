"""Home Styles Wave A (#55–#62): 8 iconic residential architectural plates (category='home')."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, rad_grad, shade


def build_home_styles_a() -> list[dict[str, Any]]:
    return [
        _home_craftsman_bungalow(),
        _home_midcentury_modern(),
        _home_victorian_painted_lady(),
        _home_brick_loft_walkup(),
        _home_parisian_haussmann_flat(),
        _home_english_stone_cottage(),
        _home_scandinavian_aframe_cabin(),
        _home_mediterranean_stucco_villa(),
    ]


def _home_craftsman_bungalow() -> dict[str, Any]:
    b = BuildingCanvas("home_craftsman_bungalow", "Craftsman Bungalow", "home", ["suburban", "rural"], "US", "home")
    # Brick chimney on right slope
    b.rect(140.0, 50.0, 12.0, 32.0, "#9E5242", rx=0.6)
    b.rect(138.4, 48.0, 15.2, 2.8, "#DFD4C4", rx=0.4)
    # Broad low-pitched Craftsman gable roof w/ exposed rafter tails
    b.poly([(18, 92), (92, 46), (168, 92)], grad=lin_grad(18, 46, 168, 92, "#6E4A36", "#4B3226"))
    b.tile_roof_courses(82, 102, 52, 22, 164, 90, "#5C3E2E", rows=3)
    b.beam(18.0, 92.0, 92.0, 46.0, 4.0, "#473024")
    b.beam(92.0, 46.0, 168.0, 92.0, 4.0, "#38251C")
    for rx in range(28, 162, 14):
        b.rect(rx, 91.5, 2.4, 3.8, "#3B261B")
    # Charming shed dormer w/ glowing 3-pane window
    b.rect(72, 60, 40, 19, "#6E8068", rx=0.8)
    b.rect(68, 57, 48, 4.2, "#463024", rx=0.6)
    b.rect(77, 65, 30, 11, "#5A7B8A", rx=0.6)
    b.rect(77.8, 65.8, 28.4, 9.4, "#FFEBA4", a=0.88, rx=0.4, is_lit=True)
    for is_l in (False, True):
        for mx in (87, 97):
            b.rect(mx, 65.8, 1.0, 9.4, "#3A2C26", is_lit=is_l)
    # Warm sage-olive clapboard house body & recessed front porch
    b.two_plane_wall(32, 92, 118, 16, GROUND_Y - 92, "#76886C", texture="wood", plinth=False, seed=551)
    for sy in range(98, 162, 7):
        b.rect(32, sy, 118, 0.9, "#4D5B46", a=0.28)
    b.eaves_shadow(32, 92, 134, 6.0)
    # Lower porch overhang roof & triangular timber knee braces
    b.poly([(22, 122), (88, 96), (156, 122)], "#5C3E2E")
    b.rect(20, 120, 138, 4.2, "#432C22", rx=0.6)
    b.rect(32, 124.2, 118, 4.0, "#2B1E20", a=0.34)
    # Cozy shaded front porch interior wall & craftsman door w/ amber panes
    b.rect(42, 124.2, 98, 40.8, "#5A6B54", a=0.55)
    b.rect(81, 132, 22, 33, "#5E3926", rx=0.8)
    b.rect(84, 135, 16, 11, "#7B98A4", rx=0.4)
    b.rect(84.8, 135.8, 14.4, 9.4, "#FFEBA2", a=0.90, is_lit=True)
    for is_l in (False, True):
        for mx in (89.4, 94.2):
            b.rect(mx, 135.8, 0.9, 9.4, "#4A2C1D", is_lit=is_l)
    b.ellipse(100.0, 152.0, 1.1, 1.1, "#E2BE66")
    # Flanking wide craftsman porch windows
    for wx in (46, 110):
        b.cutout_window(wx, 132, 26, 22, day_tint="#5C7C8C", lintel_col="#EFE6D6", sill_col="#EFE6D6")
    # Tapered river-stone Craftsman porch piers + cedar half-columns
    for px in (30, 68, 108, 140):
        b.poly([(px - 1.5, 165), (px + 11.5, 165), (px + 9.5, 145), (px + 0.5, 145)], "#9E9284")
        b.rect(px, 143.5, 10.0, 2.2, "#DFD4C4", rx=0.4)
        b.rect(px + 2.4, 124.0, 5.2, 20.0, "#EFE6D6", rx=0.4)
    # Stone porch foundation deck & central front steps
    b.rect(28, 163.6, 126, 8.4, "#8E8478")
    b.rect(76, 163.6, 32, 8.4, "#B8A694")
    for sy in (166.6, 169.4):
        b.rect(76, sy, 32, 1.0, "#6E6258", a=0.55)
    b.brass_sconce(76, 135, 3.0)
    # Lush garden hydrangea/shrub beds framing steps
    b.foliage(20, 165, 12.0, 7.6, "#395E40", "#5F8B58", "#9EC286", blossom="#E8C6D0", seed=552)
    b.foliage(164, 165, 13.0, 8.2, "#395E40", "#5F8B58", "#9EC286", seed=553)
    return b.to_dict()


def _home_midcentury_modern() -> dict[str, Any]:
    b = BuildingCanvas("home_midcentury_modern", "Mid-Century Modern", "home", ["suburban", "rural"], "US", "home")
    # Soaring Palm Springs flat cantilevered roof w/ warm walnut soffit overhang
    b.rect(18, 86, 164, 6.2, "#F2EEE6", rx=0.8)
    b.rect(18, 85.4, 164, 1.6, "#FFFFFF", a=0.72)
    b.rect(20, 92.2, 158, 5.2, "#8C5834")
    for lx in range(28, 174, 12):
        b.rect(lx, 92.2, 1.6, 5.2, "#5E3922", a=0.50)
    for dlx in (36, 74, 118, 156):
        b.ellipse(dlx, 96.8, 1.4, 0.7, "#FFEFA8", a=0.90, is_lit=True)
    # Slanted clerestory glass strip perched under soaring roof
    b.poly([(44, 85.4), (118, 72.0), (156, 85.4)], "#40525E")
    b.poly([(49, 85.4), (116, 74.6), (149, 85.4)], "#8BB4C4")
    b.poly([(49, 85.4), (116, 74.6), (149, 85.4)], "#FFEBA4", a=0.82, is_lit=True)
    for is_l in (False, True):
        for mx in (78, 108, 134):
            b.rect(mx, 76.0, 1.4, 9.4, "#32404A", is_lit=is_l)
    # Warm travertine & white-stucco volume + slender steel overhang post
    b.rect(28, 97.4, 2.2, 71.6, "#2E3840")
    b.two_plane_wall(42, 97.4, 114, 16, GROUND_Y - 97.4, "#EFEAE0", texture="plaster", plinth=False, seed=561)
    # Iconic cream mid-century breeze-block privacy screen wall on right
    b.rect(134, 102, 22, 66, "#E2DACB", rx=0.6)
    for ry in range(106, 162, 10):
        for rx in (137, 146):
            b.rect(rx, ry, 6.2, 6.2, "#C4B9A6", rx=0.8)
            b.ellipse(rx + 3.1, ry + 3.1, 1.9, 1.9, "#6E655A", a=0.45)
    # Expansive floor-to-ceiling living-room glass wall w/ Eichler interior silhouettes
    b.rect(46, 102, 62, 67, "#2E3A42", rx=0.8)
    b.glow_halo(77, 136, 26.0, "#FFEBB2", "#E89C44", 0.34)
    b.rect(48, 104, 58, 63, grad=lin_grad(48, 104, 48, 167, "#7AA6B6", "#BDD6DE"))
    b.poly([(52, 167), (68, 104), (74, 104), (58, 167)], "#EFF8FA", a=0.25)
    b.rect(48, 104, 58, 63, grad=lin_grad(48, 104, 48, 167, "#FFF4C2", "#EA9B42"), a=0.88, is_lit=True)
    for is_l in (False, True):
        # Mid-century low sofa, Nelson saucer pendant & tall ficus silhouettes
        b.rect(53, 152, 28, 10, "#5C4030", rx=1.2, a=0.62, is_lit=is_l)
        b.rect(55, 162, 2.0, 5.0, "#3E2A20", is_lit=is_l)
        b.rect(77, 162, 2.0, 5.0, "#3E2A20", is_lit=is_l)
        b.rect(66.5, 104, 0.7, 12.0, "#2E3840", is_lit=is_l)
        b.ellipse(66.8, 117.5, 6.2, 2.4, "#FFF8DC" if is_l else "#EFE8D6", a=0.92, is_lit=is_l)
        b.rect(94, 154, 6.0, 13.0, "#8E5A42", a=0.65, is_lit=is_l)
        b.ellipse(97, 146, 5.2, 6.8, "#466E4C", a=0.68, is_lit=is_l)
        # Razor-sharp vertical anodized steel mullions
        for mx in (67.4, 86.8):
            b.rect(mx, 104, 1.5, 63, "#2E3A42", is_lit=is_l)
    # Statement Palm Springs coral-orange front pivot door + brass handle
    b.rect(112, 108, 19, 61, "#2E3A42", rx=0.6)
    b.rect(113.6, 109.6, 15.8, 59.4, "#DF643E", rx=0.4)
    b.rect(116.0, 136.0, 1.2, 8.0, "#E8C66A", rx=0.3)
    # Concrete terrace plinth & slender sparkling turquoise pool strip
    b.rect(34, 168.4, 138, 3.6, "#B8B2A6", rx=0.4)
    b.rect(46, 166.2, 62, 2.2, "#62B6C4", a=0.80)
    b.rect(46, 166.2, 62, 2.2, "#FFE096", a=0.22, is_lit=True)
    # Sculptural blue-green desert agave flanking left corner (clear of roof post)
    for dx, dy in ((-8, -13), (-3, -17), (0, -21), (4, -17), (8, -13)):
        b.beam(16.5, 170.0, 16.5 + dx, 170.0 + dy, 2.6, "#4D7E72")
    b.ellipse(16.5, 170.0, 5.0, 2.0, "#B8A68E")
    return b.to_dict()


def _home_victorian_painted_lady() -> dict[str, Any]:
    b = BuildingCanvas("home_victorian_painted_lady", "Painted Lady", "home", ["urban", "suburban"], "US", "home")
    # Ornate San Francisco Victorian gable pediment + slate roof cresting
    b.poly([(44, 58), (94, 24), (144, 58)], "#485060")
    b.poly([(48, 58), (94, 30), (140, 58)], "#6E8EA8")
    b.beam(44.0, 58.0, 94.0, 24.0, 3.2, "#FBF4E8")
    b.beam(94.0, 24.0, 144.0, 58.0, 3.2, "#E8DFD2")
    # Sunburst wooden pediment medallion inside gable
    b.ellipse(94.0, 48.0, 7.6, 7.6, "#E69E7C")
    b.ellipse(94.0, 48.0, 3.8, 3.8, "#F8D88A")
    b.rect(93.0, 16.0, 2.0, 9.5, "#E8C46A")
    # Pastel periwinkle-blue clapboard Victorian tower + cream corner trim
    b.two_plane_wall(46, 58, 96, 18, GROUND_Y - 58, "#88A4BE", texture="wood", plinth=False, seed=571)
    for sy in range(66, 160, 8):
        b.rect(46, sy, 96, 0.9, "#546D84", a=0.25)
    b.cornice_dentils(42, 55.2, 118, 5.0, "#FBF4E8", hi="#FFFFFF", shadow_col="#2E2638", step=6.0, side_split_x=142)
    b.eaves_shadow(46, 60.2, 114, 4.5)
    # Two-story angled projecting bay window stack (buttercream trim + dusty-rose aprons)
    b.rect(52, 66, 48, 94, "#7B98B2")
    for by in (66, 112):
        # Cornice cap & rose-coral recessed spandrel panel
        b.rect(49, by - 2.4, 54, 4.2, "#FBF4E8", rx=0.6)
        b.rect(52, by + 31, 48, 9.0, "#D98C7E")
        b.rect(56, by + 33, 40, 5.0, "#EAB2A4", rx=0.4)
        for wx, ww in ((54, 12), (70, 12), (86, 12)):
            b.cutout_window(wx, by + 4, ww, 25, day_tint="#5C7C96", lintel_col="#FBF4E8", sill_col="#FBF4E8")
    # Upper-right single sash window w/ buttercream hood molding (clear of cornice shadow)
    b.cutout_window(110, 75, 22, 24, arched=True, day_tint="#5C7C96", lintel_col="#FBF4E8", sill_col="#FBF4E8")
    # Recessed grand Victorian entry porch + arched plum front door
    b.rect(104, 110, 32, 52, "#627A92", a=0.52)
    b.rect(102, 108, 36, 4.2, "#FBF4E8", rx=0.5)
    b.arch(109, 119, 22, 43, "#5B2D48")
    b.arch(112, 122, 16, 18, "#82A6B8")
    b.arch(112, 122, 16, 18, "#FFEBA2", a=0.88, is_lit=True)
    for is_l in (False, True):
        b.rect(119.4, 122, 1.2, 18, "#4A2238", is_lit=is_l)
    b.rect(112, 141, 16, 17, "#442034", rx=0.5)
    b.ellipse(125.0, 149.0, 1.1, 1.1, "#E8C66A")
    # Raised sandstone stoop & stone front staircase w/ wrought-iron rail
    b.rect(46, 158, 96, 14, "#C6B8A8")
    b.rect(104, 158, 32, 14, "#DFD2C2")
    for sy in (161.4, 164.8, 168.2):
        b.rect(104, sy, 32, 1.1, "#908274", a=0.55)
    b.brass_sconce(133, 122, 2.8)
    # Pastel stoop hydrangea bush
    b.foliage(36, 166, 11.0, 7.2, "#395F42", "#62905E", "#A4C68E", blossom="#F2B8C8", seed=572)
    return b.to_dict()


def _home_brick_loft_walkup() -> dict[str, Any]:
    b = BuildingCanvas("home_brick_loft_walkup", "Brick Loft Walk-up", "home", ["urban"], "US", "home")
    # Iconic NYC cedar rooftop water tower silhouette perched on left
    b.rect(44, 34, 1.8, 16, "#3A3234")
    b.rect(58, 34, 1.8, 16, "#3A3234")
    b.rect(42, 18, 20, 17, "#8C6848", rx=0.8)
    b.poly([(40, 18), (52, 8.5), (64, 18)], "#4A4E58")
    for hy in (22, 27, 32):
        b.rect(42, hy, 20, 1.1, "#3A302C", a=0.68)
    # Weathered Brooklyn red-brick loft facade + dark shaded return wall
    b.two_plane_wall(36, 48, 108, 22, GROUND_Y - 48, "#B25242", texture="brick", plinth=False, seed=581)
    b.rect(144, 48, 22, GROUND_Y - 48, "#5A2C2A", a=0.28)
    b.cornice_dentils(32, 44.2, 138, 5.4, "#3A3E48", hi="#707884", shadow_col="#261A20", step=6.4, side_split_x=144)
    b.eaves_shadow(36, 49.6, 130, 4.8)
    # 2 upper floors of tall arched factory-sash loft windows w/ Edison pendants
    for ry in (58, 96):
        for wx in (44, 78, 112):
            b.cutout_window(
                wx, ry, 24, 28, arched=True, day_tint="#547486", lintel_col="#E4D4BE", sill_col="#D8C8B4",
                interior=lambda c, x, y, w, h, l: [
                    c.rect(x + w * 0.5 - 0.55, y, 1.1, h, "#2A2E34", is_lit=l),
                    c.rect(x, y + h * 0.52, w, 1.1, "#2A2E34", is_lit=l),
                    c.pendant_lamp(x + w * 0.5, y + 1.0, 5.4, "#2A282C", is_lit=l),
                ],
            )
    # Classic NYC black wrought-iron fire escape balconies & diagonal stair
    for fy in (86.0, 124.0):
        b.rect(40, fy, 98, 2.2, "#24282E")
        b.rect(40, fy - 9.0, 98, 1.2, "#24282E")
        for bx in range(42, 138, 6):
            b.rect(bx, fy - 8.4, 0.8, 8.6, "#24282E")
    b.beam(62.0, 124.0, 96.0, 86.4, 1.8, "#24282E")
    b.beam(65.0, 124.0, 99.0, 86.4, 1.1, "#24282E")
    # Ground-floor limestone base, recessed arched entry & cafe-lit parlor window
    b.rect(36, 134, 108, 38, "#C6B8A8")
    b.rect(144, 134, 22, 38, "#968A7E")
    b.rect(35, 133, 132, 2.4, "#EFE4D4")
    b.cutout_window(46, 141, 46, 24, day_tint="#547486", lintel_col="#EFE4D4", sill_col="#968878")
    b.arch(106, 138, 26, 34, "#2C3036")
    b.arch(108.4, 140.4, 21.2, 10.6, "#FFEBA2", a=0.86, is_lit=True)
    for is_l in (False, True):
        b.rect(118.4, 140.4, 1.2, 10.6, "#2C3036", is_lit=is_l)
    b.rect(108.4, 151.4, 21.2, 20.6, "#4E342A")
    b.rect(118.4, 151.4, 1.2, 20.6, "#2E1E1A")
    b.rect(116.0, 158.0, 1.0, 4.4, "#E2BE66", rx=0.3)
    b.brass_sconce(101, 142, 2.8)
    # Sidewalk potted fig planter
    b.potted_plant(25, GROUND_Y, pot_w=11.0, pot_h=9.6, pot_col="#B86246", deep_col="#395E42", mid_col="#608E5C", lit_col="#A0C488", seed=582)
    return b.to_dict()


def _home_parisian_haussmann_flat() -> dict[str, Any]:
    b = BuildingCanvas("home_parisian_haussmann_flat", "Haussmann Flat", "home", ["urban"], "FR", "home")
    # Classic Parisian terracotta chimney pots behind mansard zinc roof
    for cx in (48, 56, 136, 144):
        b.rect(cx, 24, 4.4, 14, "#BA6E52", rx=0.4)
        b.rect(cx - 0.6, 23, 5.6, 1.8, "#DFC4A6", rx=0.3)
    # Iconic blue-zinc mansard roof + arched dormer windows
    b.poly([(30, 56), (44, 34), (156, 34), (170, 56)], grad=lin_grad(30, 34, 30, 56, "#627484", "#40505E"))
    for dx in (54, 88, 122):
        b.arch(dx - 1.5, 38.5, 19.0, 17.5, "#6E8090")
        b.arch(dx, 40.0, 16.0, 15.6, "#5C7C92")
        b.arch(dx + 1.0, 41.0, 14.0, 14.2, "#FFEBA4", a=0.88, is_lit=True)
        for is_l in (False, True):
            b.rect(dx + 7.5, 41.0, 1.0, 14.2, "#36404A", is_lit=is_l)
    # Warm golden-cream Lutetian limestone facade + cornice moldings
    b.two_plane_wall(34, 56, 114, 18, GROUND_Y - 56, "#EFE4CE", texture="stone", plinth=False, seed=591)
    b.cornice_dentils(30, 53.0, 142, 4.8, "#DFD0B4", hi="#FFF8EC", shadow_col="#3E3236", step=6.2, side_split_x=148)
    b.eaves_shadow(34, 57.8, 132, 4.4)
    # 2 tall floors of French windows w/ delicate wrought-iron Juliet balconies
    for ry, balcony_full in ((68, True), (104, False)):
        for wx in (44, 79, 114):
            b.cutout_window(wx, ry, 22, 29, day_tint="#5C7C92", lintel_col="#FAF2E4", sill_col="#DFD0B4")
            # Wrought-iron Juliet railing + tiny red geraniums
            b.rect(wx - 2.4, ry + 20.0, 26.8, 1.2, "#262C32")
            for bx in range(int(wx - 1), int(wx + 24), 4):
                b.rect(bx, ry + 21.0, 0.8, 8.2, "#262C32")
            if wx == 79 or balcony_full:
                b.ellipse(wx + 11.0, ry + 28.4, 5.4, 2.4, "#3B6442")
                b.ellipse(wx + 8.5, ry + 27.8, 1.6, 1.4, "#DC524C")
                b.ellipse(wx + 13.5, ry + 27.6, 1.6, 1.4, "#E8685C")
        if balcony_full:
            b.rect(36, ry + 29.0, 110, 2.6, "#DFD0B4", rx=0.4)
    # Arched sapphire-blue Parisian porte-cochère entry portal
    b.rect(34, 138, 114, 2.2, "#DFD0B4")
    b.arch(76, 136, 30, 36, "#DFD0B4")
    b.arch(78.6, 138.6, 24.8, 33.4, "#2F4E6C")
    b.arch(80.8, 140.8, 20.4, 11.2, "#FFEBA4", a=0.84, is_lit=True)
    for is_l in (False, True):
        b.rect(90.4, 140.8, 1.2, 11.2, "#263C52", is_lit=is_l)
    b.rect(90.4, 152.4, 1.2, 19.6, "#223448")
    b.cutout_window(46, 145, 18, 19, arched=True, day_tint="#5C7C92", lintel_col="#FAF2E4", sill_col="#DFD0B4")
    b.cutout_window(118, 145, 18, 19, arched=True, day_tint="#5C7C92", lintel_col="#FAF2E4", sill_col="#DFD0B4")
    b.brass_sconce(109, 142, 2.6)
    return b.to_dict()


def _home_english_stone_cottage() -> dict[str, Any]:
    b = BuildingCanvas("home_english_stone_cottage", "Stone Cottage", "home", ["rural", "suburban"], "GB", "home")
    # Tall Cotswold limestone chimney w/ terracotta pot & woodsmoke
    b.rect(134, 34, 14, 48, "#C8B89A", rx=0.6)
    b.rect(132.4, 32, 17.2, 2.6, "#A6967C", rx=0.4)
    b.rect(138.4, 26, 5.2, 6.2, "#BC6C4E", rx=0.4)
    b.ellipse(144, 20, 5.2, 2.6, "#F4ECE4", a=0.28)
    b.ellipse(151, 14.5, 6.8, 3.2, "#F4ECE4", a=0.18)
    # Thick sculpted warm thatch / mossy-slate cottage roof
    b.path("M18,96Q36,54,88,48Q140,54,162,96Q158,102,150,99Q120,94,88,97Q56,94,26,99Q18,102,18,96Z",
           grad=lin_grad(18, 48, 162, 100, "#A68C64", "#6C563C"))
    b.path("M28,96Q56,88,88,91Q120,88,150,96L150,101Q120,93,88,96Q56,93,28,101Z", "#4D3D2D", a=0.45)
    # Cute rounded arched eyebrow thatch dormer window
    b.path("M66,85Q88,58,110,85Z", "#8C7452")
    b.rect(78.5, 70.5, 19.0, 12.6, "#4B3B30", rx=0.8)
    b.rect(80.1, 72.0, 15.8, 9.6, "#FFEBA2", a=0.90, is_lit=True)
    for is_l in (False, True):
        b.rect(87.5, 72.0, 1.0, 9.6, "#3A2C24", is_lit=is_l)
    b.rect(77.0, 82.8, 22.0, 2.0, "#C6B490", rx=0.4)
    # Honey Cotswold dressed-limestone cottage body
    b.two_plane_wall(34, 96, 106, 20, GROUND_Y - 96, "#E2D0A8", texture="stone", plinth=False, seed=601)
    b.eaves_shadow(34, 96, 126, 6.2)
    # Casement leaded windows w/ cream frames & warm glow
    b.cutout_window(44, 114, 24, 22, day_tint="#5C7A8A", lintel_col="#C6B490", sill_col="#C6B490")
    b.cutout_window(106, 114, 24, 22, day_tint="#5C7A8A", lintel_col="#C6B490", sill_col="#C6B490")
    # Cozy timber-gabled cottage porch + sage plank door
    b.poly([(73, 116), (88, 106), (103, 116)], "#5C4432")
    b.arch(78, 119, 20, 53, "#526F54")
    b.rect(84, 127, 8, 9, "#FFEBA2", a=0.88, rx=0.5, is_lit=True)
    b.ellipse(94.4, 146.0, 1.0, 1.0, "#E6C26A")
    # Stone garden base & climbing English blush roses framing doorway
    b.rect(34, 168.0, 126, 4.0, "#9E907C")
    for rx, ry, seed in ((74, 152, 602), (76, 134, 603), (101, 150, 604), (100, 132, 605)):
        b.foliage(rx, ry, 7.6, 6.2, "#385E3E", "#5B8854", "#98BE80", blossom="#EE9CA8", seed=seed)
    b.foliage(22, 164, 12.0, 8.2, "#385E3E", "#5B8854", "#98BE80", blossom="#F4C2CE", seed=606)
    b.brass_sconce(103, 120, 2.6)
    return b.to_dict()


def _home_scandinavian_aframe_cabin() -> dict[str, Any]:
    b = BuildingCanvas("home_scandinavian_aframe_cabin", "A-Frame Cabin", "home", ["rural"], "NO", "home")
    # Tall flanking Nordic spruce pine trees
    for tx, sy, h, seed in ((22, 168, 86, 611), (176, 168, 94, 612)):
        b.rect(tx - 1.6, 146, 3.2, 26, "#4A3628")
        for tier in range(3):
            ty = 148 - tier * 20
            tw = 18 - tier * 3.8
            b.poly([(tx - tw, ty), (tx, ty - 28), (tx + tw, ty)], "#2C4D3E" if tier == 0 else ("#37604B" if tier == 1 else "#45745A"))
    # Small matte-black woodstove flue chimney rising off roof slope
    b.rect(122, 48, 4.8, 28, "#2C3036")
    b.rect(120.4, 46, 8.0, 2.4, "#3A4048", rx=0.4)
    # Steep Nordic charcoal-metal A-frame triangle roof
    b.poly([(30, 152), (100, 24), (170, 152)], "#303840")
    b.beam(30.0, 152.0, 100.0, 24.0, 4.2, "#56626E")
    b.beam(100.0, 24.0, 170.0, 152.0, 4.2, "#242A30")
    # Warm honey-cedar recessed interior triangle & glowing glass gable wall
    b.poly([(44, 150), (100, 46), (156, 150)], "#8C5B36")
    b.poly([(50, 148), (100, 56), (150, 148)], grad=lin_grad(100, 56, 100, 148, "#6E98AE", "#A2C2CE"))
    b.glow_halo(100, 114, 34.0, "#FFEBB2", "#E89C44", 0.36)
    b.poly([(50, 148), (100, 56), (150, 148)], grad=lin_grad(100, 56, 100, 148, "#FFF4C4", "#EA9B42"), a=0.90, is_lit=True)
    # Cozy cabin interior silhouettes (loft rail, hanging pendant, stove) + dark mullions
    for is_l in (False, True):
        b.rect(68, 104, 64, 3.0, "#4E3422", is_lit=is_l)
        b.rect(99.2, 56, 1.6, 92, "#2C343C", is_lit=is_l)
        b.rect(58, 130, 84, 1.5, "#2C343C", is_lit=is_l)
        b.rect(74, 107, 1.5, 41, "#2C343C", is_lit=is_l)
        b.rect(124.5, 107, 1.5, 41, "#2C343C", is_lit=is_l)
        b.pendant_lamp(100, 62, 16, "#2C2422", is_lit=is_l)
        # Tiny cast-iron woodstove & glowing firebox
        b.rect(86, 136, 9.0, 12.0, "#2C2828", rx=0.6, is_lit=is_l)
        b.rect(88.2, 140.4, 4.6, 4.2, "#FFAA48", a=0.90 if is_l else 0.55, is_lit=is_l)
    # Elevated Nordic spruce deck, timber pilings & central deck steps
    b.rect(34, 150, 132, 6.2, "#9E6E46", rx=0.8)
    for px in (44, 72, 128, 154):
        b.rect(px, 156, 4.8, 16, "#5C3E28")
    b.rect(86, 156, 28, 16, "#B48458")
    for sy in (160, 164, 168):
        b.rect(86, sy, 28, 1.1, "#6E4A2E", a=0.58)
    # Stacked split birch firewood rack tucked under right deck
    for fy in (162, 166.5):
        for fx in (136, 141.5, 147):
            b.ellipse(fx, fy, 2.3, 2.0, "#DFC8A6")
    return b.to_dict()


def _home_mediterranean_stucco_villa() -> dict[str, Any]:
    b = BuildingCanvas("home_mediterranean_stucco_villa", "Stucco Villa", "home", ["rural", "suburban"], "IT", "home")
    # Tall slender Italian cypress trees flanking sunlit villa
    for tx, rx, ry in ((22, 6.2, 26), (176, 6.6, 29)):
        b.rect(tx - 1.2, 154, 2.4, 18, "#4B382C")
        b.ellipse(tx, 134, rx, ry, "#355840")
        b.ellipse(tx - 1.6, 131, rx * 0.48, ry * 0.72, "#547E58", a=0.52)
    # Terracotta barrel-tile hipped roof + warm cream stucco facade
    b.poly([(28, 72), (62, 46), (138, 46), (172, 72)], grad=lin_grad(28, 46, 172, 72, "#D26E4B", "#9A4A32"))
    b.tile_roof_courses(62, 138, 46, 28, 172, 72, "#BC5C3E", rows=4)
    b.two_plane_wall(36, 72, 108, 22, GROUND_Y - 72, "#F2E2CC", texture="plaster", plinth=False, seed=621)
    b.cornice_dentils(32, 69.2, 136, 4.6, "#D8A482", hi="#F8E2CE", shadow_col="#4E3028", step=6.2, side_split_x=144)
    b.eaves_shadow(36, 73.8, 130, 5.2)
    # Upper sage-shuttered Mediterranean windows w/ terracotta flowerboxes
    for wx in (50, 104):
        b.cutout_window(wx, 86, 22, 24, shutters="#5E8264", flowerbox=True, day_tint="#5C7C92", lintel_col="#FAF0E2", sill_col="#DFCAB0")
    # Classic twin-arched ground-floor stucco loggia + glowing timber entry
    b.rect(42, 118, 96, 54, "#B89A7E", a=0.35)
    for ax in (48, 96):
        b.arch(ax, 122, 34, 50, "#5C3A2C")
        b.arch(ax + 4, 126, 26, 46, "#3C2824", a=0.45)
    # Glowing arched transom glass & cedar door tucked inside left loggia arch
    b.arch(56, 134, 18, 38, "#6E4630")
    b.arch(58.4, 136.4, 13.2, 9.6, "#7A9EB0")
    b.arch(58.4, 136.4, 13.2, 9.6, "#FFEBA2", a=0.90, is_lit=True)
    for is_l in (False, True):
        b.rect(64.5, 136.4, 1.0, 9.6, "#4A2E1E", is_lit=is_l)
    b.rect(58.4, 146.4, 13.2, 24.0, "#5B3826", rx=0.4)
    b.cutout_window(103, 134, 20, 26, arched=True, day_tint="#5C7C92", lintel_col="#FAF0E2", sill_col="#DFCAB0")
    b.brass_sconce(90, 128, 3.0)
    # Stone courtyard plinth & potted terracotta lemon tree
    b.rect(34, 168.6, 134, 3.4, "#C8B298")
    b.potted_plant(28, GROUND_Y, pot_w=11.0, pot_h=9.6, pot_col="#C46A46", deep_col="#395E40", mid_col="#5E8A56", lit_col="#A0C484", blossom="#F2CE54", seed=622)
    return b.to_dict()
