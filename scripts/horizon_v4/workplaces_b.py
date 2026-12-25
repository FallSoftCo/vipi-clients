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
    b.poly([(26, 84), (92, 46), (154, 84)], lit("#7C543A"))
    b.poly([(92, 46), (154, 84), (170, 84), (112, 46)], shade("#563826"))
    b.two_plane_wall(34, 84, 102, 28, GROUND_Y - 84, "#C89B6E", texture="wood", seed=73)
    b.eaves_shadow(34, 84, 130, 7)
    # Wide sliding barn-style workshop door
    b.rect(42, 112, 46, 60, "#7E4E34", rx=2.0)
    b.poly([(46, 116), (84, 168), (80, 168), (44, 118)], "#5E3824")
    b.poly([(84, 116), (46, 168), (50, 168), (86, 118)], "#5E3824")
    b.rect(38, 108, 56, 4.0, "#3A2C2A")
    # Warm glowing workbench window
    b.cutout_window(98, 112, 28, 28)
    # Stacked timber planks beside wall
    for i in range(4):
        b.rect(18, 166 - i * 4.5, 18, 3.8, "#B88454" if i % 2 == 0 else "#9A6A42", rx=1.0)
    b.brass_sconce(94, 114, 3.6)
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
