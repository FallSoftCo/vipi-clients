"""World Landmarks Wave 5 (#25–#30) — lineless Monument Valley x Ghibli icons."""

from __future__ import annotations

import math
from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_landmarks_a() -> list[dict[str, Any]]:
    return [
        _eiffel_lattice_tower(),
        _vermilion_torii_gate(),
        _sydney_sail_opera(),
        _big_ben_clock_spire(),
        _golden_gate_arch(),
        _taj_marble_dome(),
    ]


def _eiffel_lattice_tower() -> dict[str, Any]:
    b = BuildingCanvas("eiffel_lattice_tower", "Eiffel Tower", "landmark", ["urban"], "FR", "travel_tower")
    # Sweeping tapered wrought-bronze silhouette with lacy inner lattice cutouts
    b.path("M52,172C68,140,86,98,94,30L106,30C114,98,132,140,148,172L124,172C116,144,108,134,100,134C92,134,84,144,76,172Z", grad=lin_grad(60, 30, 140, 172, "#C48A62", "#6E4A42"))
    # Open truss bays (neutral soft haze in day; warm golden Paris uplight at night!)
    b.poly([(86, 124), (114, 124), (108, 92), (92, 92)], "#DCE8EA", a=0.58)
    b.poly([(93, 84), (107, 84), (103, 46), (97, 46)], "#C8DEE6", a=0.52)
    b.poly([(86, 124), (114, 124), (108, 92), (92, 92)], "#5C3D38", a=0.72, is_lit=True)
    b.poly([(93, 84), (107, 84), (103, 46), (97, 46)], "#4A3236", a=0.72, is_lit=True)
    b.ellipse(100, 110, 16, 18, grad=rad_grad(100, 110, 18, "#FFE296", "#E88C46", 0.62, 0.0), is_lit=True)
    # Cross-braced X struts inside cutouts
    b.poly([(87, 124), (91, 124), (108, 92), (104, 92)], "#8E604C")
    b.poly([(113, 124), (109, 124), (92, 92), (96, 92)], "#7A5042")
    b.rect(70, 126, 60, 6, "#5C3D38", rx=1.5)
    b.rect(82, 86, 36, 5, "#5C3D38", rx=1.2)
    b.rect(94, 34, 12, 4, "#5C3D38", rx=1.0)
    b.rect(98.5, 16, 3, 18, "#5C3D38")
    # Warm amber evening sparkle glow + spire beacon
    b.ellipse(100, 16, 16, 16, grad=rad_grad(100, 16, 16, "#FFE8A2", "#E88846", 0.9, 0.0), is_lit=True)
    b.ellipse(100, 16, 3.2, 3.2, "#FFF4CC", is_lit=True)
    for sx, sy in ((84, 108), (112, 114), (96, 68), (74, 146), (124, 148)):
        b.ellipse(sx, sy, 2.2, 2.2, "#FFEEA8", is_lit=True)
    b.foliage(36, 160, 16, 12, "#3E5C48", "#628860", "#9ABA82")
    b.foliage(164, 160, 16, 12, "#3E5C48", "#628860", "#9ABA82")
    return b.to_dict()


def _vermilion_torii_gate() -> dict[str, Any]:
    b = BuildingCanvas("vermilion_torii_gate", "Torii Gate", "landmark", ["rural", "suburban"], "JP", "park")
    # Misty distant cedars behind gate
    b.foliage(48, 122, 28, 48, "#38524A", "#527264", "#7C9C88")
    b.foliage(152, 126, 26, 44, "#38524A", "#527264", "#7C9C88")
    # Dark stone base plinths
    b.rect(50, 152, 20, 20, "#3A343E", rx=2.0)
    b.rect(130, 152, 20, 20, "#3A343E", rx=2.0)
    # Iconic curved vermilion-lacquer pillars & beams
    b.rect(53, 52, 14, 102, grad=lin_grad(53, 52, 67, 52, "#DF5642", "#9E342C"))
    b.rect(133, 52, 14, 102, grad=lin_grad(133, 52, 147, 52, "#DF5642", "#9E342C"))
    b.rect(36, 74, 128, 10, "#CC4A38", rx=2.0)
    b.path("M20,44Q100,56,180,44L174,56Q100,66,26,56Z", "#D84E3C")
    b.path("M18,40Q100,52,182,40L180,46Q100,57,20,46Z", "#2C2832")
    # Center tablet
    b.rect(92, 54, 16, 22, "#2C2832", rx=2.0)
    b.rect(96, 58, 8, 14, "#E4C06E", rx=1.0)
    # Stone lantern glow at foot
    b.ellipse(32, 150, 10, 10, grad=rad_grad(32, 150, 10, "#FFE296", "#E8823E", 0.72, 0.0), is_lit=True)
    b.rect(28, 152, 8, 18, "#8C827E")
    return b.to_dict()


def _sydney_sail_opera() -> dict[str, Any]:
    b = BuildingCanvas("sydney_sail_opera", "Sail Opera", "landmark", ["urban"], "AU", "library")
    b.water_pool(100, 162, 86, 11, "#488BA8")
    # Stepped granite harbor podium
    b.rect(20, 140, 160, 18, "#C6BCB0", rx=2.0)
    # Layered sunlit cream vaulted shells
    shells = [
        ("M32,140C40,94,64,76,84,66C78,100,76,120,78,140Z", "#FAF5EC", "#DCD2C6"),
        ("M62,140C72,82,102,52,126,38C118,86,118,118,122,140Z", "#FFFDF8", "#E0D6CA"),
        ("M106,140C114,96,138,74,158,64C150,98,150,120,152,140Z", "#F5EFE6", "#D2C6BA"),
        ("M134,140C142,110,160,96,174,88C168,112,168,128,170,140Z", "#EFE8DE", "#C6BAB0"),
    ]
    for d, c0, c1 in shells:
        b.path(d, grad=lin_grad(40, 40, 160, 140, c0, c1))
    # Warm golden interior window glow along shell bases
    for gx in (58, 96, 136):
        b.ellipse(gx, 134, 14, 7, "#FFE6A0", a=0.72, is_lit=True)
    return b.to_dict()


def _big_ben_clock_spire() -> dict[str, Any]:
    b = BuildingCanvas("big_ben_clock_spire", "Big Ben", "landmark", ["urban"], "GB", "train_subway")
    # Honey-limestone Gothic clock tower
    b.two_plane_wall(76, 56, 32, 16, GROUND_Y - 56, "#DFC89E", texture="stone", plinth=False, seed=4)
    # Steep slate Gothic spire + golden finial
    b.poly([(72, 56), (92, 14), (108, 56)], lit("#4A5866"))
    b.poly([(92, 14), (124, 56), (108, 56)], shade("#323D4A"))
    b.ellipse(92, 14, 3.0, 3.0, "#E4B852")
    # Ornate belfry band + clock housing
    b.rect(72, 56, 52, 28, lit("#D4B88A"), rx=1.5)
    b.clock_dial(92, 70, 11.0)
    # Gothic vertical ribs
    for rx in (80, 92, 104):
        b.rect(rx, 88, 2.5, 80, "#C6AD82", a=0.65)
    # Adjacent Parliament wing
    b.two_plane_wall(28, 128, 48, 0, GROUND_Y - 128, "#D4BC94", texture="stone", seed=8)
    for wx in (34, 48, 62):
        b.cutout_window(wx, 138, 8, 18, arched=True)
    return b.to_dict()


def _golden_gate_arch() -> dict[str, Any]:
    b = BuildingCanvas("golden_gate_arch", "Suspension Bridge", "landmark", ["urban", "rural"], "US", "travel_tower")
    # Harbor water + peach-lavender fog bank
    b.water_pool(100, 162, 92, 10, "#4F7D96")
    b.ellipse(100, 138, 92, 16, "#F0D8D0", a=0.45)
    # Twin Art Deco International Orange towers
    for tx in (56, 136):
        b.rect(tx, 34, 8, 130, "#C84B36")
        b.rect(tx + 8, 34, 4, 130, "#9E3426")
        for by in (44, 68, 94, 120):
            b.rect(tx - 1, by, 14, 4.5, "#C84B36")
    # Smooth parabolic catenary cable arcs + vertical suspender rods down to deck
    b.path("M12,120Q36,104,62,38Q102,158,142,38Q168,104,188,120L188,124Q168,109,142,45Q102,165,62,45Q36,109,12,124Z", "#D4563E")
    for sx, top_y in ((74, 72), (86, 94), (98, 102), (106, 102), (118, 94), (130, 72), (42, 98), (160, 98)):
        b.rect(sx, top_y, 1.4, max(2, 124 - top_y), "#D4563E", a=0.72)
    # Soft peach-lavender harbor fog ribbon drifting beneath deck
    b.ellipse(100, 144, 88, 12, "#F6E2DA", a=0.46)
    # Road deck + twinkling warm car lights
    b.rect(12, 124, 176, 6, "#B64230")
    for lx in (32, 64, 96, 128, 160):
        b.ellipse(lx, 122, 3.0, 2.2, "#FFEEA8", is_lit=True)
    for tx in (62, 142):
        b.ellipse(tx, 32, 3.0, 3.0, "#FF6E58", is_lit=True)
    return b.to_dict()


def _taj_marble_dome() -> dict[str, Any]:
    b = BuildingCanvas("taj_marble_dome", "Marble Dome", "landmark", ["urban", "rural"], "IN", "library")
    b.water_pool(100, 164, 72, 9, "#6AAEC0")
    # Slender corner minarets
    for mx in (32, 48, 152, 168):
        b.rect(mx - 3, 76, 6, 78, "#F2EAE2")
        b.dome(mx, 76, 4.2, 5.5, "#E8DFD6", ribs=False)
    # Marble terrace & symmetric main facade
    b.rect(24, 144, 152, 12, "#EFE6DE", rx=1.5)
    b.two_plane_wall(58, 92, 64, 20, 52, "#F6F0E8", texture="plaster", plinth=False, seed=10)
    # Luminous onion dome
    b.path("M72,92C68,72,82,56,100,40C118,56,132,72,128,92Z", grad=lin_grad(70, 40, 130, 92, "#FFFFFF", "#DFD2C8"))
    b.rect(98.5, 28, 3, 14, "#D9B266")
    # Central recessed iwan arch + flanking arches
    b.arch(84, 102, 32, 42, "#8C7674")
    b.arch(88, 108, 24, 36, "#5C484C")
    b.ellipse(100, 124, 10, 12, "#FFE5A2", a=0.58, is_lit=True)
    for ax in (64, 120):
        b.arch(ax, 108, 14, 28, "#8C7674")
    return b.to_dict()
