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
    b.water_pool(100, 165, 86, 9, "#4886A0")
    # Timber pier pilings over water
    for px in (36, 68, 100, 132, 162):
        b.rect(px, 148, 7.0, 20, "#5C4030")
    b.rect(24, 144, 152, 6, "#8C6848", rx=1.0)
    # Weathered slate-blue wharf loft
    b.poly([(30, 78), (82, 46), (132, 78)], lit("#6A8496"))
    b.poly([(82, 46), (144, 46), (164, 78), (132, 78)], shade("#4C6272"))
    b.two_plane_wall(36, 78, 96, 30, 66, "#5C788C", texture="wood", plinth=False, seed=77)
    b.eaves_shadow(36, 78, 126, 6)
    # Projecting timber hoist gantry beam
    b.rect(68, 52, 24, 4.5, "#6E4A32")
    b.rect(78, 56, 2.0, 22, "#382C2E")
    b.rect(72, 78, 14, 12, "#B88454", rx=1.0)
    b.cutout_window(46, 94, 18, 22)
    b.cutout_window(102, 94, 18, 22)
    b.rect(68, 106, 26, 38, "#4A3A36", rx=2.0)
    b.brass_sconce(64, 108, 3.4)
    return b.to_dict()


def _farmhouse_barn() -> dict[str, Any]:
    b = BuildingCanvas("farmhouse_barn", "Red Barn", "workplace", ["rural"], "global", "home")
    # Round stone silo attached on right
    b.dome(150, 56, 16, 16, "#9AA4B0", ribs=True)
    b.two_plane_wall(134, 56, 22, 10, GROUND_Y - 56, "#CFC6B8", texture="stone", seed=79)
    for ry in (76, 102, 128, 152):
        b.rect(134, ry, 32, 2.2, "#8C8276", a=0.55)
    # Classic gambrel-roof weathered red-ochre barn
    b.path("M20,96L42,58L82,36L122,58L142,96Z", lit("#4A3E44"))
    b.poly([(42, 58), (82, 36), (122, 58), (118, 64), (82, 44), (46, 64)], "#7A6A6E", a=0.55)
    b.two_plane_wall(28, 96, 106, 0, GROUND_Y - 96, "#B44438", texture="wood", seed=81)
    b.eaves_shadow(28, 96, 106, 7)
    # Hayloft window glowing warmly
    b.rect(70, 68, 24, 20, "#F6EED8", rx=1.2)
    b.rect(72, 70, 20, 16, "#FFE6A0", rx=1.0, is_lit=True)
    # Iconic white X-braced double barn doors
    b.rect(52, 114, 60, 58, "#9E362C")
    b.rect(52, 114, 60, 3.0, "#F8F2E8")
    b.rect(52, 169, 60, 3.0, "#F8F2E8")
    b.rect(80.5, 114, 3.0, 58, "#F8F2E8")
    b.poly([(54, 116), (59, 116), (80, 168), (75, 168)], "#F8F2E8")
    b.poly([(80, 116), (75, 116), (54, 168), (59, 168)], "#F8F2E8")
    b.poly([(85, 116), (90, 116), (111, 168), (106, 168)], "#F8F2E8")
    b.poly([(111, 116), (106, 116), (85, 168), (90, 168)], "#F8F2E8")
    # Golden hay bale accent outside
    b.ellipse(34, 164, 10, 7, "#E2B854")
    b.ellipse(32, 162, 6, 4, "#F2D478", a=0.65)
    return b.to_dict()
