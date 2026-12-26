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
    # Cantilevered modernist concrete-and-glass skylight pavilion
    b.poly([(22, 68), (156, 52), (174, 70), (22, 74)], grad=lin_grad(22, 52, 174, 74, "#E2E6EA", "#AEB6C0"))
    b.two_plane_wall(36, 72, 108, 28, GROUND_Y - 72, "#DCE0E2", texture="plaster", seed=75)
    b.eaves_shadow(36, 72, 136, 8)
    # Wide glowing research atrium glass wall
    b.rect(46, 92, 64, 52, "#426674", rx=3.0)
    b.rect(48, 94, 60, 48, grad=lin_grad(48, 94, 48, 142, "#CFE8EE", "#82BAC4"), rx=2.0)
    b.rect(48, 94, 60, 48, grad=lin_grad(48, 94, 48, 142, "#FFF4C8", "#F0A448"), a=0.82, rx=2.0, is_lit=True)
    for mx in (68, 88):
        b.rect(mx, 92, 2.0, 52, "#384E5A")
    b.rect(118, 118, 20, 54, "#5E8690", rx=2.0)
    b.foliage(26, 158, 13, 12, "#3D624C", "#629066", "#9EC490")
    b.foliage(164, 158, 13, 12, "#3D624C", "#629066", "#9EC490")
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
