"""Workplaces Wave B (#51–#54) for Horizon v4.5+ (lineless Monument Valley x Ghibli)."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_workplaces_b() -> list[dict[str, Any]]:
    return [
        _artisan_woodshop(),
        _tech_research_lab(),
        _harbor_warehouse(),
        _farmhouse_barn(),
    ]


def _artisan_woodshop() -> dict[str, Any]:
    b = BuildingCanvas("artisan_woodshop", "Woodshop", "workplace", ["rural", "suburban"], "global", "office")
    # Stone hearth chimney rising cleanly from roof slope with weathered stone courses & soft smoke
    b.rect(139.0, 36.0, 14.0, 36.0, "#9E9082", rx=0.6)
    b.rect(147.0, 36.0, 6.0, 36.0, "#837668", rx=0.4)
    for cy, cw, cx in ((44, 5.2, 140.5), (51, 6.0, 145.5), (58, 4.8, 141.0)):
        b.rect(cx, cy, cw, 2.6, "#B6A898", a=0.55, rx=0.4)
    b.rect(137.4, 34.0, 17.2, 2.8, "#74685C", rx=0.4)
    # Soft feathered woodsmoke wisps drifting right
    b.ellipse(149.0, 27.0, 5.0, 2.8, "#F2EAE2", a=0.28)
    b.ellipse(155.0, 21.0, 6.8, 3.4, "#F2EAE2", a=0.20)
    b.ellipse(163.0, 15.5, 8.2, 3.8, "#F2EAE2", a=0.12)
    # Pitched cedar-shingle gable roof + shaded side slope
    b.poly([(22, 86), (86, 42), (146, 86)], grad=lin_grad(22, 42, 146, 86, "#8C5C40", "#643E2A"))
    b.poly([(86, 42), (146, 86), (170, 86), (112, 42)], "#4A3022")
    # Shingle tier shadow courses across shaded side roof
    for t in (0.28, 0.54, 0.78):
        y0 = 42.0 + 44.0 * t
        x0 = 86.0 + 60.0 * t
        x1 = 112.0 + 58.0 * t
        b.beam(x0, y0, x1, y0, 1.0, "#332016", a=0.42)
    # Crisp sunlit timber bargeboards framing front gable
    b.beam(22.0, 86.0, 86.0, 42.0, 3.8, "#4E3222")
    b.beam(86.0, 42.0, 146.0, 86.0, 3.8, "#3B2418")
    # Main board-and-batten honey-cedar wall + shaded return wall & stone plinth
    b.two_plane_wall(32, 84, 104, 30, GROUND_Y - 84, "#C99868", texture="wood", plinth=False, seed=73)
    b.rect(136, 84, 30, GROUND_Y - 84, "#5A4232", a=0.26)
    # Front timber gable triangle filled with warm honey-cedar siding
    b.poly([(32, 84), (86, 47.0), (136, 84)], "#CE9E6E")
    for gx in (50, 68, 86, 104, 120):
        top_y = 47.0 + abs(gx - 86.0) * (37.0 / 54.0)
        b.rect(gx - 0.6, top_y, 1.2, 84.0 - top_y, "#8C5E3C", a=0.35)
    # Cast eaves shadow + timber collar beam & angled left bracket
    b.rect(32.0, 84.0, 104.0, 4.0, "#5E3B26")
    b.poly([(32.0, 88.0), (26.0, 88.0), (32.0, 94.5)], "#5E3B26")
    b.eaves_shadow(32, 88.0, 134, 4.8)
    # Glowing circular gable attic loft window with cross mullions
    b.ellipse(86.0, 68.0, 9.6, 9.6, "#4A3022")
    b.ellipse(86.0, 68.0, 7.6, 7.6, "#7A9EB0")
    b.ellipse(86.0, 68.0, 7.6, 7.6, grad=rad_grad(86, 68, 7.8, "#FFF4C2", "#E89A3E", 0.94, 0.72), is_lit=True)
    for is_l in (False, True):
        b.rect(85.4, 60.4, 1.2, 15.2, "#3E281C", is_lit=is_l)
        b.rect(78.4, 67.4, 15.2, 1.2, "#3E281C", is_lit=is_l)
    # Exposed wrought-iron sliding barn-door track rail (clear of sconce) + roller wheels
    b.rect(37.0, 105.0, 55.0, 3.0, "#2E2A2A", rx=0.6)
    for wx in (48.0, 78.0):
        b.ellipse(wx, 106.5, 2.8, 2.8, "#5A5250")
        b.ellipse(wx, 106.5, 1.1, 1.1, "#2A2424")
        b.rect(wx - 1.2, 108.5, 2.4, 5.2, "#2E2A2A")
    # Crafted X-braced cedar sliding workshop barn door + lit upper peep panes
    b.rect(40.0, 111.0, 48.0, 58.6, "#7F4F32", rx=1.2)
    b.rect(42.0, 113.0, 44.0, 54.6, "#96603E", rx=0.6)
    # Upper workshop glass row glowing amber inside barn door
    b.rect(46.0, 117.0, 36.0, 10.0, "#463022", rx=0.6)
    b.rect(47.4, 118.4, 33.2, 7.2, "#FFEBA2", a=0.84, rx=0.4, is_lit=True)
    for is_l in (False, True):
        for mx in (58.0, 69.0):
            b.rect(mx, 118.4, 1.0, 7.2, "#463022", is_lit=is_l)
    # Iconic raised dark-walnut X-brace crossbars neatly mitered inside rails
    b.beam(44.8, 130.4, 83.2, 164.4, 3.2, "#603A24")
    b.beam(83.2, 130.4, 44.8, 164.4, 3.2, "#603A24")
    b.rect(42.0, 127.4, 44.0, 2.6, "#603A24")
    b.rect(42.0, 165.0, 44.0, 2.6, "#603A24")
    b.rect(81.0, 146.0, 1.6, 7.0, "#2C2424", rx=0.4)
    # Warm backlit carpenter's workbench window showing hanging hand saws & lamp
    b.cutout_window(
        96.0, 109.0, 32.0, 30.0, day_tint="#6D94A4", lintel_col="#5A3824", sill_col="#5A3824",
        interior=lambda c, x, y, w, h, l: [
            c.rect(x + w * 0.5 - 0.6, y, 1.2, h, "#462E20", is_lit=l),
            c.rect(x, y + h * 0.52, w, 1.1, "#462E20", is_lit=l),
            # Hanging shop lamp shade + woodworker tool silhouettes on pegboard
            c.rect(x + 8.0, y, 0.6, 5.2, "#2A2424", is_lit=l),
            c.ellipse(x + 8.3, y + 6.0, 3.2, 1.4, "#3A3430", is_lit=l),
            c.ellipse(x + 8.3, y + 6.8, 1.6, 0.9, "#FFF6C8", a=0.95, is_lit=l),
            c.rect(x + 2.5, y + h - 7.0, 13.0, 7.0, "#5C3C2A", a=0.68, is_lit=l),
            c.rect(x + 20.0, y + 6.0, 1.8, 8.0, "#463022", a=0.58, is_lit=l),
            c.rect(x + 24.0, y + 5.0, 2.2, 9.6, "#463022", a=0.58, is_lit=l),
        ],
    )
    # Warm stone plinth base & shaded return wall lumber window
    b.rect(32.0, 166.0, 104.0, 6.0, "#A09486")
    b.rect(136.0, 166.0, 30.0, 6.0, "#7E7266")
    b.cutout_window(144.0, 112.0, 14.0, 24.0, day_tint="#50707E", lintel_col="#4E3422", sill_col="#4E3422")
    # Hanging painted wooden craftsman sign bracket with iron hanger rings
    b.beam(136.0, 95.6, 150.4, 95.6, 1.6, "#2E2624")
    b.rect(140.4, 95.6, 1.0, 2.6, "#2E2624")
    b.rect(146.6, 95.6, 1.0, 2.6, "#2E2624")
    b.rect(138.0, 97.8, 12.0, 6.4, "#DFB878", rx=0.8)
    b.rect(139.6, 99.8, 8.8, 2.0, "#5E3C26", rx=0.3)
    # Stacked seasoning hardwood timber planks & sawdust pile beside left wall
    for i in range(5):
        w_p = 20.0 if i % 2 == 0 else 18.0
        b.rect(12.0 + (20.0 - w_p) * 0.5, 168.0 - i * 4.2, w_p, 3.6, "#C48E58" if i % 2 == 0 else "#9C6A3E", rx=0.6)
    b.ellipse(30.0, 171.2, 7.5, 2.2, "#E8CE96", a=0.72)
    b.brass_sconce(92.0, 112.0, 3.2)
    # Anchored rural pine/oak tree framing right side
    b.rect(175.0, 148.0, 3.0, 24.0, "#4F3828")
    b.foliage(176.5, 140.0, 12.6, 11.4, "#3B5E3E", "#628A54", "#A4C282", seed=511)
    return b.to_dict()


def _tech_research_lab() -> dict[str, Any]:
    b = BuildingCanvas("tech_research_lab", "Research Lab", "workplace", ["urban", "suburban"], "global", "office")
    # Rooftop angled skylight monitor seated cleanly BEHIND sloped concrete roof edge
    b.poly([(52, 62.0), (62, 46.0), (112, 42.0), (112, 56.0)], "#384A54")
    b.poly([(55, 61.2), (63.5, 48.5), (108, 45.0), (108, 55.2)], "#7DA4B4")
    b.poly([(55, 61.2), (63.5, 48.5), (108, 45.0), (108, 55.2)], grad=lin_grad(55, 45, 55, 61, "#FFF4C4", "#EA9B42"), a=0.76, is_lit=True)
    for is_l in (False, True):
        for mx, by in ((73, 59.0), (90, 56.8)):
            b.rect(mx, 46.5, 1.4, by - 46.5, "#34444E", is_lit=is_l)
    # Main architectural concrete pavilion & shaded return wing
    b.two_plane_wall(38, 72, 102, 28, GROUND_Y - 72, "#E4E2DC", texture="plaster", plinth=False, seed=75)
    b.rect(140, 72, 28, GROUND_Y - 72, "#7C8690", a=0.34)
    # Subtle architectural concrete panel seam joints
    for sy in (98, 124, 150):
        b.rect(38, sy, 102, 0.9, "#B6B2A8", a=0.45)
    for sx in (64, 114):
        b.rect(sx, 74, 0.9, 96, "#B6B2A8", a=0.38)
    # Warm honey-cedar soffit underside beneath soaring cantilevered roof wing
    b.poly([(20, 70), (174, 68), (168, 76), (34, 77)], "#9E6A42")
    for lx in range(36, 156, 10):
        b.rect(lx, 71.2, 1.6, 5.4, "#6A4228", a=0.52)
    # Recessed warm soffit downlights along cantilever overhang
    for dlx in (32, 62, 92, 124):
        b.ellipse(dlx, 73.2, 1.4, 0.7, "#FFEFA8", a=0.88, is_lit=True)
    # Soaring modernist tilted architectural concrete roof canopy
    b.poly([(16, 66), (160, 48), (178, 66), (16, 72)], grad=lin_grad(16, 48, 178, 72, "#EFF2F4", "#BCC4CC"))
    b.poly([(16, 68), (178, 66), (178, 70), (16, 73)], "#7C8690")
    b.eaves_shadow(38, 76.0, 130, 5.0)
    # Slender dark-bronze V-column anchored on footing pad supporting left cantilever
    b.rect(24.2, 168.4, 7.6, 3.6, "#7C848A", rx=0.4)
    b.beam(28.0, 169.0, 24.0, 72.2, 2.2, "#323E48")
    b.beam(28.0, 169.0, 34.0, 72.2, 2.0, "#3D4B56")
    # Wide recessed floor-to-ceiling low-iron glass research atrium
    b.rect(42, 86, 70, 72, "#2D3C46", rx=1.4)
    b.glow_halo(77, 122, 30.0, "#FFEBB2", "#E89C44", 0.34)
    b.rect(44.2, 88.2, 65.6, 67.6, grad=lin_grad(44, 88, 44, 156, "#86B0BE", "#CAE4E6"))
    b.poly([(48, 155.8), (62, 88.2), (68, 88.2), (54, 155.8)], "#F0F8FA", a=0.28)
    b.rect(44.2, 88.2, 65.6, 67.6, grad=lin_grad(44, 88, 44, 156, "#FFF4C4", "#EA9B42"), a=0.86, is_lit=True)
    # Interior lab storytelling: linear pendant bars, lab bench, glassware, shelf & potted ficus
    for is_l in (False, True):
        # Suspended architectural linear light fixtures
        for fx in (55, 87):
            b.rect(fx - 7.5, 96.2, 15.0, 1.4, "#FFF8D4" if is_l else "#E4E8EA", a=0.95, is_lit=is_l)
            b.rect(fx - 5.0, 88.2, 0.5, 8.0, "#2E3A42", is_lit=is_l)
            b.rect(fx + 4.5, 88.2, 0.5, 8.0, "#2E3A42", is_lit=is_l)
        # Tall bookshelf / whiteboard wall panel on left bay
        b.rect(47.2, 114.0, 13.0, 41.8, "#4A423C", a=0.42, is_lit=is_l)
        # Long lab bench across center bay with beaker & microscope silhouettes
        b.rect(65.0, 140.0, 32.0, 15.8, "#48403A", a=0.58, is_lit=is_l)
        b.rect(69.5, 132.5, 3.2, 7.5, "#3E6E78", a=0.66, is_lit=is_l)
        b.rect(74.8, 134.8, 2.4, 5.2, "#9A5E36", a=0.66, is_lit=is_l)
        b.beam(86.0, 140.0, 88.5, 131.0, 1.5, "#2F3A42", a=0.72, is_lit=is_l)
        b.rect(84.2, 138.4, 5.0, 1.6, "#2F3A42", a=0.72, is_lit=is_l)
        # Potted lab ficus plant silhouette on right
        b.rect(100.8, 148.0, 5.4, 7.8, "#8A543E", a=0.65, is_lit=is_l)
        b.ellipse(103.5, 141.0, 4.4, 5.8, "#3B6244", a=0.68, is_lit=is_l)
        # Razor-sharp dark-anodized atrium steel mullions & mid transom
        for mx in (65.6, 87.2):
            b.rect(mx, 88.2, 1.6, 67.6, "#2D3C46", is_lit=is_l)
        b.rect(44.2, 118.0, 65.6, 1.3, "#2D3C46", is_lit=is_l)
    # Recessed teal-glass stairwell & double-entry core pavilion
    b.rect(118.0, 96.0, 20.0, 73.4, "#2F4852", rx=1.0)
    b.rect(119.6, 97.6, 16.8, 70.2, "#5D8A96")
    b.rect(119.6, 97.6, 16.8, 70.2, grad=lin_grad(120, 98, 120, 168, "#FFEEC0", "#D9923E"), a=0.68, is_lit=True)
    for is_l in (False, True):
        # Horizontal floor landing bar & sleek door pull handle
        b.rect(119.6, 122.0, 16.8, 1.6, "#2F4852", is_lit=is_l)
        b.rect(119.6, 144.0, 16.8, 1.6, "#2F4852", is_lit=is_l)
        b.rect(127.4, 145.6, 1.2, 22.2, "#2F4852", is_lit=is_l)
        b.rect(124.8, 154.0, 0.9, 5.2, "#DFB868", rx=0.3, is_lit=is_l)
    # Shaded return wing horizontal ribbon lab window + lower cedar louver screen
    b.rect(146.0, 96.0, 17.0, 20.0, "#2E3C46", rx=0.6)
    b.rect(147.2, 97.2, 14.6, 17.6, "#5C7E90")
    b.rect(147.2, 97.2, 14.6, 17.6, "#F4CA7C", a=0.58, is_lit=True)
    for is_l in (False, True):
        b.rect(154.0, 97.2, 1.0, 17.6, "#2E3C46", is_lit=is_l)
    b.rect(146.0, 134.0, 17.0, 18.0, "#3E3834", rx=0.6)
    for ly in (136.6, 140.2, 143.8, 147.4):
        b.rect(147.4, ly, 14.2, 1.6, "#8C6242", a=0.84)
    # Concrete plaza base plinth & subtle shallow reflecting pool strip
    b.rect(38.0, 169.4, 130.0, 2.6, "#A6A298", rx=0.4)
    b.rect(42.0, 165.4, 70.0, 4.0, "#86949C", rx=0.4)
    b.rect(44.0, 166.4, 66.0, 2.0, "#7AA8BA", a=0.72)
    b.rect(44.0, 166.4, 66.0, 2.0, "#FFD888", a=0.22, is_lit=True)
    # Anchored plaza birch/olive planters flanking pavilion
    for tx, seed in ((15.0, 521), (180.0, 522)):
        b.rect(tx - 6.2, 164.4, 12.4, 7.6, "#B4AFA6", rx=0.6)
        b.rect(tx - 1.2, 147.0, 2.4, 18.0, "#DDD6CA")
        b.foliage(tx, 142.0, 10.6, 9.8, "#3C624A", "#639064", "#A4C68E", seed=seed)
    return b.to_dict()


def _harbor_warehouse() -> dict[str, Any]:
    b = BuildingCanvas("harbor_warehouse", "Wharf House", "workplace", ["rural", "urban"], "global", "market_bazaar")
    # Shimmering harbor water beneath pier with warm Blue-Hour lantern reflections
    b.water_pool(100, 166, 89, 8.6, "#3C7692")
    for rx, rw in ((64, 18), (94, 12), (124, 16)):
        b.rect(rx, 163.2, rw, 1.1, "#B8E2EC", a=0.42, rx=0.5)
    b.rect(58, 165.4, 22, 1.5, "#FFD884", a=0.38, rx=0.6, is_lit=True)
    b.rect(74, 168.0, 14, 1.2, "#FFC868", a=0.28, rx=0.5, is_lit=True)
    # Cross-braced creosote timber pier pilings standing in harbor water
    for px in (34, 66, 98, 130, 160):
        b.rect(px, 148, 7.2, 18.6, "#543B2C")
        b.rect(px + 0.8, 148, 1.6, 17.5, "#785640", a=0.45)
        # Subtle waterline foam ring around piling
        b.rect(px - 1.2, 164.6, 9.6, 1.4, "#CBEAF0", a=0.50, rx=0.5)
    b.beam(41.0, 150.0, 66.0, 162.5, 1.8, "#4A3426", a=0.80)
    b.beam(137.0, 150.0, 160.0, 162.5, 1.8, "#4A3426", a=0.80)
    # Heavy planked timber pier deck & fascia trim
    b.rect(20, 143.4, 160, 6.2, "#8C6848", rx=0.8)
    b.rect(20, 143.0, 160, 1.6, "#BA946C", rx=0.4)
    for dx in range(28, 176, 14):
        b.rect(dx, 144.6, 1.0, 4.4, "#5A3F2E", a=0.48)
    # Rope-wrapped timber mooring bollards on outer pier ends
    for bx in (26.0, 170.0):
        b.rect(bx - 2.6, 132.5, 5.2, 11.2, "#634632", rx=0.6)
        b.rect(bx - 3.0, 131.6, 6.0, 1.6, "#866246", rx=0.4)
        for ry in (135.8, 137.6):
            b.rect(bx - 3.1, ry, 6.2, 1.2, "#D2B486", rx=0.4)
    # Pitched slate-blue shingle gable roof + shaded side slope
    b.poly([(24, 78), (82, 42), (138, 78)], grad=lin_grad(24, 42, 138, 78, "#586E80", "#3F5160"))
    b.poly([(82, 42), (144, 42), (168, 78), (138, 78)], "#334350")
    for t in (0.28, 0.54, 0.78):
        y0 = 42.0 + 36.0 * t
        x0 = 82.0 + 56.0 * t
        x1 = 144.0 + 24.0 * t
        b.beam(x0, y0, x1, y0, 0.9, "#24303B", a=0.44)
    b.beam(82.0, 42.0, 144.0, 42.0, 2.2, "#6E8596")
    # Weathered slate-blue timber wharf loft walls & bargeboards
    b.two_plane_wall(34, 78, 96, 30, 65.4, "#5A788C", texture="wood", plinth=False, seed=77)
    b.rect(130, 78, 30, 65.4, "#3A4E5E", a=0.30)
    b.poly([(34, 78), (82, 46.5), (130, 78)], "#628298")
    for gx in (50, 66, 82, 98, 114):
        ty = 46.5 + abs(gx - 82.0) * (31.5 / 48.0)
        b.rect(gx - 0.5, ty, 1.0, 78.0 - ty, "#3C5668", a=0.38)
    b.beam(24.0, 78.0, 82.0, 42.0, 3.2, "#EFE8DC")
    b.beam(82.0, 42.0, 138.0, 78.0, 3.2, "#C8C0B4")
    b.eaves_shadow(34, 78, 126, 4.6)
    # Glowing upper cargo loft opening framed in ivory trim
    b.rect(68.0, 63.0, 28.0, 26.0, "#382820", rx=0.8)
    b.rect(70.0, 65.0, 24.0, 22.0, grad=lin_grad(70, 65, 70, 87, "#FFEEC0", "#E8983E"), a=0.72, is_lit=True)
    # Hinged timber loft shutters swung open either side
    b.rect(58.0, 63.0, 10.0, 26.0, "#4E3A2C", rx=0.5)
    b.rect(96.0, 63.0, 10.0, 26.0, "#4E3A2C", rx=0.5)
    # Projecting timber cathead hoist gantry beam, iron pulley & suspended strapped cargo crate
    # (redrawn cleanly above Blue-Hour loft glow so rope & crate stay razor-sharp)
    b.rect(80.2, 47.0, 3.6, 8.0, "#5E3F2C")
    b.rect(74.0, 49.0, 16.0, 4.2, "#7C543A", rx=0.6)
    b.ellipse(82.0, 56.2, 3.0, 3.0, "#343A40")
    b.ellipse(82.0, 56.2, 1.2, 1.2, "#7C848C")
    for is_l in (False, True):
        b.rect(81.2, 59.0, 1.6, 20.0, "#4E3A2A" if is_l else "#C8B088", is_lit=is_l)
        b.rect(74.0, 78.4, 16.0, 13.4, "#8E5D36" if is_l else "#BA8654", rx=0.8, is_lit=is_l)
        b.beam(75.0, 79.4, 89.0, 90.8, 1.6, "#5C3A22" if is_l else "#885B36", is_lit=is_l)
        b.rect(74.0, 78.4, 16.0, 1.8, "#A87444" if is_l else "#D4A068", is_lit=is_l)
        b.rect(74.0, 90.0, 16.0, 1.8, "#5C3A22" if is_l else "#885B36", is_lit=is_l)
    # Flanking crisp white-mullioned harbor loft windows
    for wx in (42.0, 104.0):
        b.cutout_window(wx, 97.0, 18.0, 24.0, day_tint="#5C8094", lintel_col="#EFE8DC", sill_col="#EFE8DC")
    # Heavy lower double wharf cargo doors with iron hinges & glowing transom
    b.rect(65.0, 104.0, 34.0, 39.4, "#EFE8DC", rx=0.8)
    b.rect(67.2, 106.2, 29.6, 8.2, "#46687A")
    b.rect(67.2, 106.2, 29.6, 8.2, "#FFEBA2", a=0.84, is_lit=True)
    for is_l in (False, True):
        for mx in (76.6, 86.6):
            b.rect(mx, 106.2, 1.0, 8.2, "#3A2C28", is_lit=is_l)
    b.rect(67.2, 115.6, 29.6, 27.8, "#4A3A34")
    b.rect(81.3, 115.6, 1.4, 27.8, "#2C2220")
    for hy in (121.0, 136.0):
        b.rect(67.2, hy, 5.2, 1.4, "#2B2D30")
        b.rect(91.6, hy, 5.2, 1.4, "#2B2D30")
    # Classic crimson-and-white maritime life preserver ring on right wall
    b.ellipse(113.0, 132.0, 5.2, 5.2, "#E84A3E")
    b.ellipse(113.0, 132.0, 2.5, 2.5, "#5A788C")
    for px, py, pw, ph in ((111.6, 126.8, 2.8, 2.6), (111.6, 134.6, 2.8, 2.6), (107.8, 130.6, 2.6, 2.8), (115.6, 130.6, 2.6, 2.8)):
        b.rect(px, py, pw, ph, "#F6F2EA")
    # Shaded return wall narrow harbor window
    b.cutout_window(139.0, 98.0, 13.0, 22.0, day_tint="#4A6878", lintel_col="#C8C4BC", sill_col="#C8C4BC")
    # Pier deck wooden shipping crate & coiled mooring line on left deck
    b.rect(36.0, 131.0, 14.0, 12.2, "#B48050", rx=0.6)
    b.beam(37.0, 132.0, 49.0, 142.2, 1.4, "#825634")
    b.ellipse(55.5, 141.6, 4.4, 1.8, "#D4B686")
    # Glowing maritime brass cage sconce cleanly clear of window & door trim
    b.rect(128.8, 78.0, 2.2, 65.4, "#DFE0D8", a=0.72)
    b.brass_sconce(62.2, 126.5, 2.8)
    return b.to_dict()


def _farmhouse_barn() -> dict[str, Any]:
    b = BuildingCanvas("farmhouse_barn", "Red Barn", "workplace", ["rural"], "global", "home")
    # Classic round stone silo with ribbed silver galvanized dome & steel hoops
    b.dome(151.0, 56.0, 17.0, 17.0, "#9CA8B4", ribs=True)
    b.rect(147.6, 37.8, 6.8, 2.8, "#6E7B86", rx=0.5)
    b.rect(134.0, 56.0, 34.0, GROUND_Y - 56.0, grad=lin_grad(134, 56, 168, 56, "#DED6C6", "#9A9082"))
    # Subtle weathered stone ashlar patches on silo cylinder
    for sy, sx, sw in ((68, 138, 7), (90, 150, 8), (114, 140, 7), (138, 152, 7)):
        b.rect(sx, sy, sw, 4.2, "#C8BEB0", a=0.45, rx=0.5)
    # Galvanized steel tension hoops across silo
    for ry in (66, 84, 102, 120, 138, 156):
        b.rect(134.0, ry, 34.0, 2.0, "#6A625B", a=0.68)
        b.rect(134.0, ry - 0.8, 34.0, 0.9, "#ECE6DA", a=0.32)
    # Narrow silo unloading chute seated cleanly flush against barn corner trim
    b.rect(136.4, 62.0, 5.4, 98.0, "#8E8276", rx=0.5)
    for hy in (74, 96, 118, 140):
        b.rect(137.4, hy, 3.4, 7.6, "#5C5048", rx=0.4)
    # Silo stone foundation ring
    b.rect(133.0, 165.6, 36.0, 6.4, "#8E8579")
    # Classic red cupola ventilator & gilded arrow weathervane perched on gambrel ridge
    b.rect(81.2, 11.5, 1.6, 12.0, "#C49C46")
    b.beam(74.0, 15.2, 90.0, 15.2, 1.2, "#E4BE5E")
    b.poly([(90.0, 13.0), (94.2, 15.2), (90.0, 17.4)], "#E8C466")
    b.poly([(73.0, 13.4), (76.2, 15.2), (73.0, 17.0)], "#D8B052")
    b.poly([(69.0, 28.0), (82.0, 20.5), (95.0, 28.0)], "#42383D")
    b.rect(72.0, 28.0, 20.0, 12.6, "#B23F34")
    b.rect(71.0, 27.2, 22.0, 1.8, "#F6F0E4", rx=0.3)
    for ly in (30.6, 33.2, 35.8):
        b.rect(75.0, ly, 14.0, 1.3, "#5E2420", a=0.72)
    # Iconic gambrel-roof weathered red-ochre barn body & roof cap
    b.path("M18,96L39,58L82,36L125,58L144,96Z", "#443A40")
    b.path("M28,96L44,61.5L82,42.5L120,61.5L136,96Z", "#AC3F34")
    # Crisp ivory gambrel bargeboard trim along all four roof slopes
    b.beam(18.0, 96.0, 39.0, 58.0, 2.8, "#F6F0E4")
    b.beam(39.0, 58.0, 82.0, 36.0, 2.8, "#F6F0E4")
    b.beam(82.0, 36.0, 125.0, 58.0, 2.8, "#DFD6C8")
    b.beam(125.0, 58.0, 144.0, 96.0, 2.8, "#DFD6C8")
    # Vertical board-and-batten siding across upper gable triangle
    for gx in (42, 54, 66, 78, 90, 102, 114, 124):
        if gx <= 82:
            ty = 61.5 - (gx - 44.0) * (19.0 / 38.0) if gx >= 44 else 96.0
        else:
            ty = 42.5 + (gx - 82.0) * (19.0 / 38.0) if gx <= 120 else 96.0
        b.rect(gx, ty, 1.0, 96.0 - ty, "#782822", a=0.38)
    # Projecting gambrel eaves & hay-hood peak shadow
    b.two_plane_wall(28, 96, 108, 0, GROUND_Y - 96, "#B44438", texture="wood", plinth=False, seed=81)
    b.rect(28.0, 96.0, 2.6, 76.0, "#F4EEE2")
    b.rect(133.4, 96.0, 3.1, 76.0, "#DFD6C8")
    b.eaves_shadow(28, 96, 108, 5.8)
    # Warm glowing lantern hanging under gambrel hay-hood peak
    b.brass_sconce(82.0, 52.0, 3.2)
    # Upper hayloft double window glowing warm golden amber with crisp X-frame muntins
    b.rect(68.0, 65.0, 28.0, 23.0, "#F6F0E4", rx=1.0)
    b.rect(70.4, 67.4, 23.2, 18.2, grad=lin_grad(70, 67, 70, 86, "#5C4430", "#B07C44"))
    b.rect(70.4, 67.4, 23.2, 18.2, grad=lin_grad(70, 67, 70, 86, "#FFF4C4", "#EA9B42"), a=0.88, is_lit=True)
    for is_l in (False, True):
        b.rect(81.4, 67.4, 1.2, 18.2, "#4B3022", is_lit=is_l)
        b.beam(70.8, 67.8, 93.2, 85.2, 1.1, "#4B3022", is_lit=is_l)
        b.beam(93.2, 67.8, 70.8, 85.2, 1.1, "#4B3022", is_lit=is_l)
    # Flanking glowing multi-pane barn stall windows
    for wx in (35.0, 117.0):
        b.cutout_window(wx, 118.0, 12.0, 16.0, day_tint="#5C7A8A", lintel_col="#F4EEE2", sill_col="#F4EEE2")
    # Sliding black wrought-iron barn door track above doors
    b.rect(49.0, 108.4, 66.0, 2.8, "#2C282A", rx=0.6)
    for rx in (64.0, 100.0):
        b.ellipse(rx, 109.8, 2.3, 2.3, "#585250")
    # Iconic ivory-trimmed X-braced double barn doors (rails drawn last for crisp miter joints)
    b.rect(52.0, 112.0, 60.0, 56.8, "#9C342B")
    b.beam(54.8, 114.8, 80.6, 166.2, 3.0, "#F8F2E8")
    b.beam(80.6, 114.8, 54.8, 166.2, 3.0, "#F8F2E8")
    b.beam(83.4, 114.8, 109.2, 166.2, 3.0, "#F8F2E8")
    b.beam(109.2, 114.8, 83.4, 166.2, 3.0, "#F8F2E8")
    b.rect(52.0, 112.0, 60.0, 2.8, "#F8F2E8")
    b.rect(52.0, 166.0, 60.0, 2.8, "#F8F2E8")
    b.rect(52.0, 112.0, 2.8, 56.8, "#F8F2E8")
    b.rect(109.2, 112.0, 2.8, 56.8, "#F8F2E8")
    b.rect(80.6, 112.0, 2.8, 56.8, "#F8F2E8")
    # Dark iron door latch handles & subtle stone threshold base
    b.rect(78.2, 138.0, 1.4, 6.2, "#2A2424", rx=0.3)
    b.rect(84.4, 138.0, 1.4, 6.2, "#2A2424", rx=0.3)
    b.rect(28.0, 168.4, 108.0, 3.6, "#968C80")
    # Subtle whitewashed split-rail pasture fence segment on far left
    for fx in (10.0, 24.0):
        b.rect(fx, 152.0, 2.4, 20.0, "#EDE6DA", rx=0.3)
    b.rect(8.0, 155.4, 20.0, 2.0, "#F4EEE2", rx=0.3)
    b.rect(8.0, 162.4, 20.0, 2.0, "#DFD6C8", rx=0.3)
    # Golden cylindrical rolled hay bale with spiral end-swirl & contact shadow
    b.ellipse(34.0, 171.8, 10.6, 1.4, "#2B221E", a=0.28)
    b.ellipse(34.0, 163.4, 10.6, 8.6, "#C89B3E")
    b.ellipse(34.0, 163.4, 8.2, 6.6, "#E2BC58")
    b.ellipse(34.0, 163.4, 5.2, 4.1, "#BA8C34", a=0.55)
    b.ellipse(34.0, 163.4, 2.6, 2.0, "#F4D87C", a=0.72)
    return b.to_dict()
