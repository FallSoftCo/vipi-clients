"""Common Places Wave 2 (#07–#12) — lineless gouache buildings."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, scallop_path, shade

def _cinema_poster(b: BuildingCanvas, x: float, y: float, w: float, h: float, variant: int) -> None:
    """Miniature illustrated movie-poster vitrine glowing softly in Blue Hour."""
    b.rect(x - 1.4, y - 1.4, w + 2.8, h + 2.8, "#3B282E", rx=1.4)
    b.rect(x - 0.5, y - 0.5, w + 1.0, h + 1.0, "#C89C4E", rx=1.0)
    if variant == 0:
        b.rect(x, y, w, h, grad=lin_grad(x, y, x, y + h, "#2D4264", "#D88258"), rx=0.6)
        b.ellipse(x + w * 0.52, y + h * 0.34, 3.6, 3.6, "#FCE6A2")
        b.poly([(x, y + h), (x + w * 0.36, y + h * 0.58), (x + w * 0.72, y + h)], "#222E42")
        b.poly([(x + w * 0.32, y + h), (x + w * 0.78, y + h * 0.50), (x + w, y + h)], "#182234")
    else:
        b.rect(x, y, w, h, grad=lin_grad(x, y, x, y + h, "#5E2A3C", "#E8AE62"), rx=0.6)
        b.poly([(x + w * 0.14, y + h), (x + w * 0.50, y + h * 0.24), (x + w * 0.86, y + h)], "#FFF2C4", a=0.22)
        b.rect(x + w * 0.18, y + h * 0.58, 3.4, h * 0.42, "#2A1824")
        b.rect(x + w * 0.46, y + h * 0.44, 3.6, h * 0.56, "#2A1824")
        b.rect(x + w * 0.72, y + h * 0.64, 3.2, h * 0.36, "#2A1824")
    b.rect(x + 2.0, y + h - 4.2, w - 4.0, 1.4, "#FFF2D0", a=0.82)
    b.glow_halo(x + w * 0.5, y + h * 0.5, w * 1.15, "#FFE29A", "#E88E38", 0.24)


def _cinema_lobby_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    b.pendant_lamp(x + w * 0.30, y + 2.8, 3.8, "#3A2226", is_lit=is_lit)
    # Velvet burgundy side curtain drapes framing warm lobby glow
    curt = "#5A1E2A" if is_lit else "#8C3040"
    b.poly([(x + 0.8, y + 1.0), (x + 5.6, y + 1.0), (x + 3.2, y + h - 1.0), (x + 0.8, y + h - 1.0)], curt, is_lit=is_lit)
    b.poly([(x + w - 0.8, y + 1.0), (x + w - 5.6, y + 1.0), (x + w - 3.2, y + h - 1.0), (x + w - 0.8, y + h - 1.0)], curt, is_lit=is_lit)
    # Rounded brass ticket counter sill inside window
    b.rect(x + 2.0, y + h - 3.0, w - 4.0, 2.4, "#4A2E26", is_lit=is_lit)


def _cozy_cinema() -> dict[str, Any]:
    b = BuildingCanvas("cozy_cinema", "Cinema", "common", ["urban", "suburban"], "global", "cafe_bakery")
    # Stepped Art Deco ziggurat crown with brass speedlines & spire finial
    b.rect(81.5, 22, 2.6, 12, "#D8AE58")
    b.ellipse(82.8, 21.5, 2.2, 2.2, "#FCE296")
    b.ellipse(82.8, 21.5, 7.5, 7.5, grad=rad_grad(82.8, 21.5, 7.5, "#FFE89A", "#E88E38", 0.56, 0.0), is_lit=True)
    b.rect(64, 32, 38, 13, lit("#C4584E"), rx=1.8)
    b.rect(64, 35.5, 38, 1.5, "#E4B85E")
    b.rect(50, 43, 66, 15, "#E6D2B8", rx=1.5)
    b.rect(116, 43, 18, 15, shade("#C8B49E"))
    b.rect(50, 46, 66, 2.0, "#C4584E")
    b.rect(50, 50, 66, 1.2, "#D8AE58")
    # Warm limestone Art Deco facade with shaded right return wall
    b.two_plane_wall(34, 58, 98, 36, GROUND_Y - 58, "#EFE0C8", texture="stone", seed=18)
    b.cornice_dentils(31, 55, 138, 6.2, "#B84F46", "#E89886", "#2E1A22", step=6.5, side_split_x=132)
    # Fluted Art Deco vertical pilasters with coral-and-brass capitals
    for fx in (42, 56, 104, 118):
        b.rect(fx, 63, 4.0, 34, "#D6C0A6")
        b.rect(fx + 0.8, 63, 1.2, 34, "#F8ECE0", a=0.65)
        b.rect(fx - 0.6, 63, 5.2, 2.6, "#C4584E")
    # Center glowing Art Deco sunburst arched medallion window
    b.arch(69, 66, 28, 32, "#B84E46")
    b.arch(72.5, 69.5, 21, 28, "#3C4E62")
    b.arch(72.5, 69.5, 21, 28, grad=lin_grad(72, 69, 72, 97, "#FFF4C0", "#E8983E"), a=0.92, is_lit=True)
    for is_l in (False, True):
        b.rect(82.3, 70, 1.4, 27, "#5C2A2C", is_lit=is_l)
        b.beam(83, 86, 74, 76, 1.2, "#5C2A2C", is_lit=is_l)
        b.beam(83, 86, 92, 76, 1.2, "#5C2A2C", is_lit=is_l)
        b.rect(72.5, 85, 21, 1.3, "#5C2A2C", is_lit=is_l)
    b.glow_halo(83, 83, 22, "#FFE28E", "#E88E38", 0.36)
    # Sculpted projecting marquee canopy with title letter-bars & chased bulb lights
    b.poly([(22, 97), (144, 97), (138, 117), (28, 117)], "#2E1A22", a=0.28)
    b.poly([(20, 96), (142, 96), (136, 115), (26, 115)], "#BE4E46")
    b.rect(20, 96, 122, 2.4, "#E89B86")
    b.rect(27, 100.5, 108, 10.5, "#FFF4DA", rx=1.4)
    b.rect(27, 100.5, 108, 10.5, "#FFECAC", a=0.90, rx=1.4, is_lit=True)
    # Vintage changeable marquee movie-title letter dashes (readable day & night!)
    for is_l in (False, True):
        mc = "#442228"
        for gx, gw in ((34, 12), (49, 8), (60, 16), (80, 10), (93, 14), (110, 10), (123, 6)):
            b.rect(gx, 102.8, gw, 2.0, mc, rx=0.4, is_lit=is_l)
        for gx, gw in ((42, 10), (55, 14), (72, 12), (87, 8), (98, 16)):
            b.rect(gx, 106.8, gw, 1.8, "#8E3234", rx=0.4, is_lit=is_l)
    for bx in range(33, 132, 8):
        b.ellipse(bx, 114.0, 1.4, 1.4, "#FFEAA0")
        b.ellipse(bx, 114.0, 2.0, 2.0, "#FFF4C4", is_lit=True)
    b.glow_halo(82, 115, 38, "#FFE088", "#E88E38", 0.30)
    b.eaves_shadow(34, 115, 98, 7.5)
    # Left & Right illuminated brass poster vitrines with mini movie artwork
    _cinema_poster(b, 41, 125, 18, 28, 0)
    _cinema_poster(b, 107, 125, 18, 28, 1)
    # Central arched crimson lobby doorway / ticket booth with velvet drapes
    b.arch(68, 124, 30, 48, "#7D3232")
    b.cutout_window(71, 128, 24, 24, arched=True, mullions=True, day_tint="#443848",
                    frame_col="#3E2226", sill_col="#D8C296", interior=_cinema_lobby_interior)
    b.rect(71, 155, 24, 12.5, "#6E282A", rx=0.8)
    b.rect(74, 157, 18, 8.5, "#8E3636", rx=0.6)
    b.rect(65, 168.5, 36, 3.5, "#DFCEB6", rx=0.6)
    b.rect(72, 168.5, 22, 3.5, "#A8363A")
    # Twin brass stanchion posts flanking cinema entrance
    for sx in (64, 102):
        b.rect(sx - 1.1, 156, 2.2, 15.5, "#C89B4C")
        b.ellipse(sx, 155.5, 2.1, 2.1, "#EED07E")
    # Shaded right facade: arched stairwell & lower window
    b.cutout_window(140, 72, 18, 24, arched=True, day_tint="#3C4E62", lintel_col="#8C403A",
                    sill_col="#BFAEA0", frame_col="#322226",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 3.0, 4.0, "#322226", il))
    b.cutout_window(140, 124, 18, 26, arched=True, day_tint="#3E4E62", lintel_col="#8C403A",
                    sill_col="#BFAEA0", frame_col="#322226", interior=_cinema_lobby_interior)
    # Flanking potted terracotta urns
    b.potted_plant(24, GROUND_Y, pot_w=11.0, pot_h=11.0, pot_col="#A85242",
                   deep_col="#34563E", mid_col="#5A8658", lit_col="#9AC07C", seed=71)
    b.potted_plant(170, GROUND_Y, pot_w=11.0, pot_h=11.0, pot_col="#9E4A3C",
                   deep_col="#30503A", mid_col="#547E52", lit_col="#92B87A", seed=73)
    return b.to_dict()


def _spoked_wheel(b: BuildingCanvas, cx: float, cy: float, r: float, rim_col: str = "#2A3632", hub_col: str = "#C85A44", is_lit: bool = False) -> None:
    """Crisp bicycle wheel with tire ring, rim gap & 6 radial spokes (never a bullseye target!)."""
    b.ellipse(cx, cy, r, r, rim_col, is_lit=is_lit)
    b.ellipse(cx, cy, r * 0.72, r * 0.72, "#E4DDD0" if not is_lit else "#F8E0A0", a=0.92, is_lit=is_lit)
    sp_col = "#36443E"
    for k in range(3):
        dx, dy = (r * 0.72) * (1.0 if k == 0 else 0.5), (0.0 if k == 0 else (r * 0.62) * (1.0 if k == 1 else -1.0))
        b.beam(cx - dx, cy - dy, cx + dx, cy + dy, max(0.7, r * 0.10), sp_col, a=0.85, is_lit=is_lit)
    b.ellipse(cx, cy, max(1.1, r * 0.22), max(1.1, r * 0.22), hub_col, is_lit=is_lit)


def _bike_silhouette(b: BuildingCanvas, x0: float, y_base: float, scale: float, frame_col: str, is_lit: bool = False, basket: bool = False) -> None:
    """Complete diamond-frame commuter bicycle w/ spoked wheels, saddle, bars & optional basket."""
    s = scale
    wr = 6.8 * s
    wl, wr_x = x0, x0 + 18.0 * s
    wy = y_base - wr
    _spoked_wheel(b, wl, wy, wr, "#283230", frame_col, is_lit=is_lit)
    _spoked_wheel(b, wr_x, wy, wr, "#283230", frame_col, is_lit=is_lit)
    # Diamond steel frame tubes
    b.beam(wl, wy, wl + 7.2 * s, wy - 8.2 * s, 1.4 * s, frame_col, is_lit=is_lit)
    b.beam(wl + 7.2 * s, wy - 8.2 * s, wr_x - 2.6 * s, wy - 8.2 * s, 1.4 * s, frame_col, is_lit=is_lit)
    b.beam(wl, wy, wl + 9.0 * s, wy - 0.8 * s, 1.2 * s, frame_col, is_lit=is_lit)
    b.beam(wl + 9.0 * s, wy - 0.8 * s, wl + 6.8 * s, wy - 10.6 * s, 1.3 * s, frame_col, is_lit=is_lit)
    b.beam(wr_x, wy, wr_x - 3.2 * s, wy - 11.4 * s, 1.3 * s, frame_col, is_lit=is_lit)
    b.beam(wl + 9.0 * s, wy - 0.8 * s, wr_x - 2.6 * s, wy - 8.2 * s, 1.3 * s, frame_col, is_lit=is_lit)
    # Leather saddle & handlebars
    b.rect(wl + 4.4 * s, wy - 11.6 * s, 5.0 * s, 1.7 * s, "#5E3C2A", rx=0.7 * s, is_lit=is_lit)
    b.rect(wr_x - 5.2 * s, wy - 12.6 * s, 4.4 * s, 1.5 * s, "#323C3A", rx=0.6 * s, is_lit=is_lit)
    if basket:
        b.rect(wr_x - 1.4 * s, wy - 12.4 * s, 5.4 * s, 4.4 * s, "#B88450", rx=0.6 * s, is_lit=is_lit)
        b.rect(wr_x - 1.4 * s, wy - 10.4 * s, 5.4 * s, 0.8 * s, "#7E5632", is_lit=is_lit)


def _bike_window_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    b.pendant_lamp(x + w * 0.27, y + 2.5, 4.8, "#283430", is_lit=is_lit)
    b.pendant_lamp(x + w * 0.73, y + 2.5, 4.8, "#283430", is_lit=is_lit)
    # Workshop display bench + showcase commuter bike inside window
    b.rect(x + 2.0, y + h - 4.0, w - 4.0, 3.0, "#4E3A2E", is_lit=is_lit)
    _bike_silhouette(b, x + 13.0, y + h - 3.8, 1.0, "#8E382E" if is_lit else "#C85A44", is_lit=is_lit)
    # Spare hanging wheel tucked cleanly inside upper-left glass quadrant
    _spoked_wheel(b, x + 12.2, y + h * 0.32, 4.6, "#323E3A", "#C89A48", is_lit=is_lit)


def _bicycle_workshop() -> dict[str, Any]:
    b = BuildingCanvas("bicycle_workshop", "Bike Shop", "common", ["suburban", "urban"], "global", "office")
    # Small brick roof vent chimney
    b.roof_chimney(132, 32, 11.0, 28.0, "#7E5042", with_steam=False)
    # Slate-green pitched gable roof with shingle courses & shaded right slope
    b.poly([(82, 42), (156, 42), (172, 72), (132, 72)], grad=lin_grad(82, 42, 172, 72, "#466258", "#2E423B"))
    b.tile_roof_courses(82, 156, 42, 132, 172, 72, "#3B524A", rows=3)
    b.poly([(28, 72), (82, 40), (136, 72), (126, 72), (82, 48), (38, 72)], "#58786A")
    b.poly([(36, 72), (82, 46), (128, 72)], "#8EAD98")
    # Cute arched loft dormer window in front gable
    b.ellipse(82, 62, 8.2, 8.2, "#384E46")
    b.ellipse(82, 62, 6.2, 6.2, "#3E5462")
    b.ellipse(82, 62, 6.2, 6.2, grad=rad_grad(82, 62, 6.4, "#FFF4C0", "#E89A42", 0.94, 0.72), is_lit=True)
    for is_l in (False, True):
        b.rect(81.4, 55.8, 1.2, 12.4, "#2A3A34", is_lit=is_l)
        b.rect(75.8, 61.4, 12.4, 1.2, "#2A3A34", is_lit=is_l)
    # Weathered sage-green brick workshop facade with shaded return wall
    b.two_plane_wall(36, 72, 94, 38, GROUND_Y - 72, "#8EAF9A", texture="brick", seed=20)
    b.eaves_shadow(36, 72, 132, 7)
    # Exposed dark timber tie-beam & rafter tails
    b.rect(34, 71.0, 96, 3.0, "#384E46", rx=0.5)
    for rx in range(40, 128, 12):
        b.rect(rx, 73.6, 3.2, 3.6, "#2C3E38", rx=0.4)
    # Rusted copper downspout on corner seam
    b.rect(128.5, 74, 2.2, 94, "#424844")
    # Deep forest-slate fascia signboard with vintage brass border & spoked wheel center
    b.rect(42, 81, 82, 12.8, "#24342E", rx=1.4)
    b.rect(44, 82.6, 78, 9.6, "#1E2C27", rx=0.9)
    b.rect(44, 82.6, 78, 1.0, "#DFB460", a=0.85)
    _spoked_wheel(b, 83, 87.4, 4.0, "#E4C06E", "#C85A44", is_lit=False)
    for gx, gw in ((50, 11), (63, 12), (91, 11), (105, 11)):
        b.rect(gx, 86.2, gw, 2.2, "#F2DFB4", rx=0.6, a=0.88)
        b.rect(gx, 86.2, gw, 2.2, "#FFF2C0", rx=0.6, a=0.90, is_lit=True)
    # Wide arched repair shop showcase window with suspended wheel & commuter bike
    b.cutout_window(43, 102, 50, 50, arched=True, day_tint="#445A62",
                    lintel_col="#3B564C", sill_col="#DFD4C2", frame_col="#283632",
                    interior=_bike_window_interior)
    b.rect(42, 155, 52, 14, "#365046", rx=0.8)
    b.rect(45, 157.5, 46, 9, "#2A3F38", rx=0.6)
    # Recessed walnut arched entrance door with glowing glass pane
    b.panel_door(101, 118, 22, 54, "#6B4636", arched=True, transom=True, step_col="#DCD0BE")
    b.brass_sconce(97.5, 118, 3.0)
    # Wrought-iron hanging spoked bicycle wheel sign on LEFT wall
    b.rect(18.0, 90, 18.0, 1.8, "#2A3430")
    b.beam(29.0, 91.0, 35.8, 97.5, 1.3, "#2A3430")
    b.rect(21.9, 91.0, 1.2, 3.0, "#2A3430")
    _spoked_wheel(b, 22.5, 100.5, 7.6, "#2A3632", "#C85A44", is_lit=False)
    # Shaded right facade: upper shuttered loft window + lower glowing workshop window
    b.cutout_window(140, 82, 16, 18, day_tint="#364C58", lintel_col="#344B42",
                    sill_col="#B8C2BA", frame_col="#24302C", shutters="#B65644",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 1.5, 3.8, "#24302C", il))
    b.cutout_window(138, 116, 20, 28, arched=True, day_tint="#3A505A", lintel_col="#344B42",
                    sill_col="#B8C2BA", frame_col="#24302C",
                    interior=lambda c, x, y, w, h, il: (
                        c.pendant_lamp(x + w * 0.30, y + 3.0, 4.4, "#24302C", il),
                        _spoked_wheel(c, x + w * 0.72, y + h - 7.0, 4.5, "#2A3430", "#C89A48", is_lit=il),
                    ))
    # Street-level parked commuter bicycle with woven wicker basket + terracotta planter
    _bike_silhouette(b, 18, GROUND_Y, 1.0, "#C85A44", basket=True)
    b.potted_plant(168, GROUND_Y, pot_w=12.0, pot_h=11.0, pot_col="#B66248",
                   deep_col="#365840", mid_col="#5D8C58", lit_col="#9EC280", blossom="#F4D084", seed=81)
    return b.to_dict()


def _community_dojo() -> dict[str, Any]:
    b = BuildingCanvas("community_dojo", "Dojo", "common", ["rural", "suburban"], "JP", "gym_pool")
    # Sweeping upturned Japanese kawara-slate tiled roof
    roof_d = "M12,84Q38,68,54,48L146,48Q162,68,188,84Q144,78,100,78Q56,78,12,84Z"
    b.path(roof_d, grad=lin_grad(12, 46, 188, 84, "#5E697D", "#2E3544"))
    # Sunward left slope highlight & subtle vertical kawara tile ridges
    b.path("M14,83Q40,68,55,49L100,49L94,78Q54,78,14,83Z", "#78849A", a=0.28)
    for rx in range(44, 158, 12):
        b.rect(rx, 52, 1.8, 26, "#242A36", a=0.42)
    # Ridge beam & ornate bronze onigawara finial end caps
    b.path("M52,48Q100,44,148,48L147,53.5Q100,49.5,53,53.5Z", "#3B4354")
    b.path("M52,48Q100,44,148,48L147,50.0Q100,46.0,53,50.0Z", "#9EA8BA", a=0.68)
    for fx in (52, 148):
        b.ellipse(fx, 49.0, 4.2, 4.8, "#3B4354")
        b.ellipse(fx, 49.0, 1.5, 1.5, "#D8B058")
    # Under-eave dark timber beam & bracket corbels
    b.rect(32, 77.5, 136, 5.2, "#4B3224")
    for bx in range(40, 160, 16):
        b.rect(bx, 82.0, 4.5, 4.2, "#3C261C", rx=0.4)
    # Honey-cedar post-and-beam facade with shaded side wall
    b.two_plane_wall(36, 82, 96, 32, GROUND_Y - 82, "#C99F6E", texture="wood", plinth=False, seed=24)
    b.eaves_shadow(36, 82, 128, 7.5)
    # Dark walnut structural pillars & horizontal shoji track lintel beam
    for cx in (36, 60, 84, 108, 130):
        b.rect(cx - 1.8, 82, 3.6, 74, "#4B3124")
    b.rect(34, 104.5, 98, 3.5, "#4B3124")
    # Centered cedar dojo nameplate plaque mounted cleanly over beam (AFTER pillars!)
    b.rect(71, 86, 26, 15, "#2C1F1A", rx=1.2)
    b.rect(72.6, 87.6, 22.8, 11.8, "#5A3628", rx=0.8)
    b.rect(82.4, 90.0, 3.2, 7.2, "#E8C674", rx=0.6)
    b.rect(77.4, 91.2, 2.2, 4.8, "#E8C674", rx=0.5, a=0.82)
    b.rect(88.4, 91.2, 2.2, 4.8, "#E8C674", rx=0.5, a=0.82)
    # Three luminous shoji sliding screens with crisp kumiko lattice in BOTH day & night!
    for idx, sx in enumerate((40, 64, 88)):
        b.rect(sx, 108, 18.5, 46, "#F8F0DA", rx=0.8)
        b.rect(sx, 108, 18.5, 46, grad=lin_grad(sx, 108, sx, 154, "#FFF2BE", "#ECA248"), a=0.92, rx=0.8, is_lit=True)
        # Soft interior bamboo/scroll silhouette behind translucent shoji paper
        if idx == 1:
            b.rect(sx + 6.5, 116, 5.5, 22, "#C89862", a=0.40, is_lit=True)
        elif idx == 2:
            b.rect(sx + 3.0, 138, 12.5, 2.0, "#A07046", a=0.38, is_lit=True)
        for is_l in (False, True):
            for lx in (sx + 6.0, sx + 12.2):
                b.rect(lx, 108, 1.2, 46, "#5C3A28", a=0.86, is_lit=is_l)
            for ly in (122, 137):
                b.rect(sx, ly, 18.5, 1.2, "#5C3A28", a=0.86, is_lit=is_l)
            b.rect(sx, 146, 18.5, 8.0, "#7C5236", a=0.88 if not is_l else 0.72, is_lit=is_l)
    b.glow_halo(74, 131, 40, "#FFE088", "#E88E38", 0.30)
    # Shaded right facade lattice window with recessed cedar frame
    b.rect(138.2, 110.2, 21.6, 31.6, "#3C261C", rx=1.0)
    b.rect(140, 112, 18, 28, "#F0E4C8", rx=0.6)
    b.rect(140, 112, 18, 28, grad=lin_grad(140, 112, 140, 140, "#FFEAA8", "#E8983E"), a=0.86, rx=0.8, is_lit=True)
    for is_l in (False, True):
        b.rect(148.4, 112, 1.2, 28, "#4A3022", is_lit=is_l)
        b.rect(140, 125.4, 18, 1.2, "#4A3022", is_lit=is_l)
    # Raised cedar engawa veranda deck on cut-stone foundation blocks + stepstone
    b.rect(32, 154, 104, 5.2, "#9E6E46", rx=0.8)
    b.rect(32, 154, 104, 1.6, "#CFA06E")
    b.rect(32, 159.2, 104, 2.2, "#2A1C1A", a=0.34)
    for tx in (38, 66, 94, 122):
        b.rect(tx, 159.2, 7.0, 12.8, "#5A3C2A")
        b.ellipse(tx + 3.5, 170.5, 5.5, 2.8, "#9C9288")
    b.ellipse(73, 169.0, 12.0, 4.0, "#B8AEA2")
    b.ellipse(73, 167.8, 10.5, 2.2, "#DDD4C8", a=0.65)
    # Twin hanging vermilion chochin paper lanterns on wooden eaves hooks
    b.rect(34, 94.5, 4.5, 1.8, "#3C261C")
    b.rect(125.5, 94.5, 4.5, 1.8, "#3C261C")
    b.chochin_lantern(36, 106, 8.2, 13.5)
    b.chochin_lantern(128, 106, 8.2, 13.5)
    # Graceful staggered Kyoto bamboo culms & feathery angled leaf sprays (zero lollipop!)
    for bx, bh, tilt in ((17, 36, -3.5), (22, 54, 1.5), (27, 44, 3.0)):
        b.beam(bx, GROUND_Y, bx + tilt, GROUND_Y - bh, 2.2, "#5E8654")
        for ny in range(int(GROUND_Y) - bh + 9, int(GROUND_Y), 10):
            u = (GROUND_Y - ny) / bh
            b.rect(bx + tilt * u - 1.6, ny, 3.2, 1.0, "#A8C688", a=0.72)
    b.foliage(15, 136, 8.5, 6.2, "#36563E", "#5A8656", "#98BE7C", seed=91)
    b.foliage(24, 118, 10.5, 6.8, "#32523A", "#568252", "#94BA7A", seed=94)
    b.foliage(29, 130, 8.0, 5.4, "#3A5A42", "#628E5C", "#A0C482", seed=97)
    # Traditional granite toro stone garden lantern on right
    b.rect(164, 160, 8.0, 12.0, "#9E948C", rx=0.8)
    b.rect(161.5, 158, 13.0, 2.6, "#B6ACA2", rx=0.6)
    b.rect(164.5, 151, 7.0, 7.0, "#7C726C")
    b.rect(165.8, 152.2, 4.4, 4.6, "#FFE8A2")
    b.rect(165.8, 152.2, 4.4, 4.6, "#FFF4C4", is_lit=True)
    b.glow_halo(168, 154.5, 13, "#FFE296", "#E88A38", 0.52)
    b.poly([(159, 151.5), (168, 145), (177, 151.5)], "#8E847C")
    b.ellipse(168, 144.2, 1.8, 1.8, "#B6ACA2")
    return b.to_dict()


def _obs_win_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    b.pendant_lamp(x + w * 0.30, y + 2.5, 3.8, "#2C2E3A", is_lit=is_lit)
    # Celestial brass globe on stand inside glowing chart room
    gc = "#8C6834" if is_lit else "#D8AE58"
    b.rect(x + w * 0.62 - 0.8, y + h - 4.5, 1.6, 4.5, "#3E3028", is_lit=is_lit)
    b.ellipse(x + w * 0.62, y + h - 7.0, 3.6, 3.6, gc, is_lit=is_lit)
    b.rect(x + 2.0, y + h - 2.0, w - 4.0, 2.0, "#46362E", is_lit=is_lit)


def _rooftop_observatory() -> dict[str, Any]:
    b = BuildingCanvas("rooftop_observatory", "Observatory", "common", ["rural", "urban"], "global", "library")
    # Slanted protruding brass refractor telescope peeking skyward from dome slit
    b.beam(99.0, 62.0, 118.0, 30.0, 7.2, "#463E4A")
    b.beam(98.2, 61.5, 117.2, 29.5, 2.2, "#B8A692", a=0.72)
    b.beam(114.5, 35.8, 119.5, 27.6, 9.2, "#C89E4E")
    b.ellipse(119.8, 27.2, 4.6, 2.6, "#88B8CE")
    b.ellipse(119.8, 27.2, 8.5, 8.5, grad=rad_grad(119.8, 27.2, 8.5, "#FFF0B8", "#88B8CE", 0.56, 0.0), is_lit=True)
    # Sculpted riveted aged-brass observatory dome
    b.dome(100, 86, 44, 42, "#C8A05E", ribs=False)
    b.path("M56,86C56,62,76,44,100,44C124,44,144,62,144,86Z",
           grad=lin_grad(56, 44, 144, 86, "#E6C682", "#7E5D3E"))
    # Subtle curved meridian plate seam ribs
    b.path("M75,86Q82,58,92,45L94,45.5Q84,58.5,77.5,86Z", "#78583C", a=0.45)
    b.path("M125,86Q118,58,108,45L106,45.5Q116,58.5,122.5,86Z", "#523A2E", a=0.45)
    # Soft sunlit brass highlight sheen
    b.path("M66,76Q72,56,86,49Q78,60,72,78Z", "#FFF8DE", a=0.34)
    # Open deep-indigo telescope aperture slit + sliding shutter rails + warm interior chamber glow
    b.path("M94,45L108,45L114,86L88,86Z", "#262238")
    b.path("M96,50L106,50L110,84L92,84Z", grad=lin_grad(100, 50, 100, 84, "#2A2440", "#FFE296", 0.2, 0.72), is_lit=True)
    b.rect(91.5, 45, 2.4, 41, "#5A4434")
    b.rect(108.5, 45, 2.4, 41, "#44322A")
    # Re-draw lower half of telescope barrel + tiny finder scope emerging out of slit cleanly
    b.beam(100.5, 62.0, 111.0, 44.5, 6.8, "#4E4652")
    b.beam(99.6, 61.5, 110.1, 44.0, 2.0, "#D4C2AC", a=0.72)
    b.beam(105.0, 47.0, 112.0, 35.5, 1.8, "#C89E4E")
    # Wraparound wrought-iron observation catwalk railing (redrawn on lit layer over slit glow!)
    for is_l in (False, True):
        b.rect(48, 78, 104, 1.5, "#32323E", is_lit=is_l)
        for rx in range(52, 150, 8):
            b.rect(rx, 78, 1.3, 8.0, "#32323E", is_lit=is_l)
    # Warm limestone masonry observatory drum with shaded right return wall
    b.two_plane_wall(48, 86, 76, 30, GROUND_Y - 86, "#ECE5D8", texture="stone", seed=27)
    b.cornice_dentils(44, 84, 112, 6.4, "#CFC6B8", "#FAF4E8", "#2E2430", step=6.5, side_split_x=124)
    # Mid-drum stone beltcourse & gilded crescent/star emblem medallion above door
    b.rect(47, 130, 106, 2.4, "#D6CEC0")
    b.ellipse(86, 121, 5.6, 5.6, "#2D3B4E")
    b.ellipse(86, 121, 3.8, 3.8, "#E8BE62")
    b.ellipse(87.4, 120.2, 2.8, 2.8, "#2D3B4E")
    # Flanking tall arched chart-room windows with celestial globes & Edison pendants
    b.cutout_window(56, 98, 19, 26, arched=True, day_tint="#3E5066", lintel_col="#9C9284",
                    sill_col="#DFD6C8", frame_col="#2C323E", interior=_obs_win_interior)
    b.cutout_window(97, 98, 19, 26, arched=True, day_tint="#3E5066", lintel_col="#9C9284",
                    sill_col="#DFD6C8", frame_col="#2C323E", interior=_obs_win_interior)
    # Recessed slate-teal arched entrance portal with glowing fanlight & threshold step
    b.panel_door(74, 134, 24, 38, "#3C5664", arched=True, transom=True, step_col="#D8D0C2")
    b.brass_sconce(69.5, 138, 3.0)
    b.brass_sconce(102.5, 138, 3.0)
    # Shaded right facade stairwell arched window
    b.cutout_window(131, 104, 16, 22, arched=True, day_tint="#34465A", lintel_col="#847C72",
                    sill_col="#C2B8AA", frame_col="#282E38",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 2.8, 3.8, "#282E38", il))
    # Brass sundial cleanly separated on left + grounded garden shrubs
    b.rect(20.8, 159, 2.6, 13.0, "#B8AEA2")
    b.rect(17.8, 170, 8.6, 2.2, "#9C9288")
    b.poly([(17, 159), (27, 159), (25, 157), (19, 157)], "#C89E52")
    b.beam(22.2, 157, 25.4, 153.0, 1.1, "#9E7838")
    b.foliage(38, 165, 12, 9.5, "#385642", "#5D865A", "#98BC80", seed=101)
    b.foliage(164, 164, 13, 11.0, "#34523E", "#567E56", "#90B47A", seed=104)
    return b.to_dict()


def _flower_bucket(b: BuildingCanvas, cx: float, base_y: float, bucket_col: str, bloom_col: str, seed: int = 1) -> None:
    """Galvanized zinc / terracotta bucket overflowing with scalloped leaves & clustered blooms."""
    b.poly([(cx - 5.2, base_y), (cx + 5.2, base_y), (cx + 6.6, base_y - 13.5), (cx - 6.6, base_y - 13.5)],
           grad=lin_grad(cx - 6.6, base_y - 13.5, cx + 6.6, base_y, lit(bucket_col, 0.16), shade(bucket_col, 0.28)))
    b.rect(cx - 7.0, base_y - 14.5, 14.0, 2.2, lit(bucket_col, 0.18), rx=0.6)
    b.rect(cx - 5.6, base_y - 7.5, 11.2, 1.0, shade(bucket_col, 0.36), a=0.55)
    # Stems & scalloped leafy collar
    b.path(scallop_path(cx, base_y - 16.5, 16, 8, lobes=4, seed=seed, flat_bottom=True), "#3E6644")
    b.path(scallop_path(cx - 1.0, base_y - 17.6, 13, 6.5, lobes=3, seed=seed + 2, flat_bottom=True), "#629058")
    # Clustered multi-blossom bouquet (zero plain colored egg!)
    for ox, oy, r in ((-3.8, -18.8, 3.0), (0.2, -21.2, 3.4), (3.8, -18.4, 2.9), (-1.4, -17.2, 2.4), (2.2, -16.8, 2.2)):
        b.ellipse(cx + ox, base_y + oy, r, r * 0.90, bloom_col)
        b.ellipse(cx + ox - 0.7, base_y + oy - 0.8, r * 0.38, r * 0.34, lit(bloom_col, 0.36), a=0.78)


def _florist_window_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    b.pendant_lamp(x + w * 0.27, y + 2.2, 4.4, "#2F4236", is_lit=is_lit)
    b.pendant_lamp(x + w * 0.73, y + 2.2, 4.4, "#2F4236", is_lit=is_lit)
    sy = y + h * 0.80
    b.rect(x + 2.0, sy, w - 4.0, 2.0, "#5C3E2C", is_lit=is_lit)
    pots = ((0.27, "#C26A52", "#F2A0B2"), (0.73, "#6E90A4", "#F4CA58"))
    for fx, pc, bc in pots:
        px = x + w * fx
        pcol = shade(pc, 0.38) if is_lit else pc
        bcol = shade(bc, 0.34) if is_lit else bc
        b.poly([(px - 4.0, sy), (px + 4.0, sy), (px + 4.8, sy - 7.6), (px - 4.8, sy - 7.6)], pcol, is_lit=is_lit)
        b.path(scallop_path(px, sy - 9.8, 13, 8, lobes=3, seed=int(px), flat_bottom=True), "#2C4834" if is_lit else "#4E7E52", is_lit=is_lit)
        b.ellipse(px - 2.0, sy - 11.8, 2.4, 2.2, bcol, is_lit=is_lit)
        b.ellipse(px + 2.0, sy - 11.4, 2.2, 2.0, bcol, is_lit=is_lit)
        b.ellipse(px, sy - 13.4, 2.0, 1.9, bcol, is_lit=is_lit)


def _flower_florist() -> dict[str, Any]:
    b = BuildingCanvas("flower_florist", "Florist", "common", ["suburban", "rural"], "global", "market_bazaar")
    b.roof_chimney(132, 30, 11.0, 26.0, "#B87A6A", with_steam=False)
    # Steep sage-slate mansard roof with shingle courses & ridge molding
    b.poly([(32, 72), (48, 42), (128, 42), (126, 72)], grad=lin_grad(32, 42, 126, 72, "#7C9B86", "#567460"))
    b.tile_roof_courses(48, 128, 42, 32, 126, 72, "#65846E", rows=3)
    b.poly([(126, 72), (128, 42), (156, 42), (170, 72)], grad=lin_grad(126, 42, 170, 72, "#4E6A58", "#364C3E"))
    b.tile_roof_courses(128, 156, 42, 126, 170, 72, "#425A4A", rows=3)
    b.rect(47, 40.5, 110, 3.0, "#46624E", rx=0.8)
    # Cute pitched attic dormer glowing softly with miniature flowerbox
    b.poly([(69, 48), (82, 36), (82, 48)], "#688672")
    b.poly([(82, 36), (95, 48), (82, 48)], "#486252")
    b.rect(72, 48, 20, 20, "#F5E2DA")
    b.cutout_window(75, 52, 14, 13, day_tint="#445A68", frame_col="#384E40",
                    sill_col="#E4D6CC", flowerbox=True,
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 1.5, 3.2, "#324438", il))
    # Blush-cream stucco facade with shaded rose-taupe return wall
    b.two_plane_wall(36, 72, 92, 38, GROUND_Y - 72, "#F6E2DA", texture="plaster", seed=31)
    b.cornice_dentils(33, 68, 138, 6.4, "#5E8068", "#A4C2AA", "#2E2026", step=6.5, side_split_x=128)
    # Deep eucalyptus-sage vintage fascia signboard with blossom centerpiece
    b.rect(41, 77, 82, 13.0, "#385644", rx=1.4)
    b.rect(43, 78.6, 78, 9.8, "#2C4637", rx=0.9)
    b.rect(43, 78.6, 78, 1.0, "#E8C06A", a=0.85)
    for px, py in ((82, 81.2), (84.2, 82.8), (83.4, 85.4), (80.6, 85.4), (79.8, 82.8)):
        b.ellipse(px, py, 1.8, 1.8, "#F29EB2")
    b.ellipse(82, 83.5, 1.5, 1.5, "#F8DE7C")
    for gx, gw in ((49, 10), (61, 11), (92, 11), (105, 9)):
        b.rect(gx, 82.2, gw, 2.2, "#F6E6D4", rx=0.6, a=0.88)
        b.rect(gx, 82.2, gw, 2.2, "#FFF2C0", rx=0.6, a=0.92, is_lit=True)
    # Wrought-iron hanging botanical wreath sign on LEFT wall
    b.rect(17.5, 86, 18.5, 1.8, "#2E3E34")
    b.beam(28.5, 87.0, 35.8, 93.5, 1.3, "#2E3E34")
    b.rect(21.9, 87.4, 1.2, 3.0, "#2E3E34")
    b.ellipse(22.5, 96.5, 6.8, 6.8, "#46704C")
    b.ellipse(22.5, 96.5, 3.4, 3.4, "#F6E2DA")
    for bx, by, bc in ((18.5, 92.5, "#F29CB0"), (26.5, 93.0, "#F6CA58"), (22.5, 101.8, "#E8829E")):
        b.ellipse(bx, by, 2.0, 1.9, bc)
    # Hero florist display window filled with potted bouquets & Edison pendants
    b.cutout_window(44, 114, 44, 42, arched=True, day_tint="#445C68",
                    lintel_col="#6E8E76", sill_col="#EAE0D6", frame_col="#324A3C",
                    interior=_florist_window_interior)
    b.rect(43, 159, 46, 10, "#5C7E66", rx=0.8)
    # Recessed sage-green arched glass door with glowing transom & brass sconce
    b.panel_door(95, 120, 22, 52, "#5E8268", arched=True, transom=True, step_col="#E4D8CE")
    b.brass_sconce(91.5, 120, 3.0)
    # Scalloped sage-green & warm-cream striped awning casting shadow over window & door
    b.striped_awning(31, 134, 92, 108, "#6E9478", "#FFF8F0", stripes=7, shadow_depth=6.5)
    # Shaded right facade: upper shuttered window + arched side display window
    b.cutout_window(140, 82, 16, 18, day_tint="#3A4E60", lintel_col="#52725C",
                    sill_col="#CABAB2", frame_col="#2C3E34", shutters="#D88894",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 1.5, 3.8, "#2C3E34", il))
    b.cutout_window(138, 118, 20, 28, arched=True, day_tint="#3E5462", lintel_col="#52725C",
                    sill_col="#CABAB2", frame_col="#2C3E34",
                    interior=lambda c, x, y, w, h, il: (
                        c.pendant_lamp(x + w * 0.30, y + 3.0, 4.4, "#2C3E34", il),
                        c.rect(x + 2, y + h - 4, w - 4, 2.0, "#4E3424", is_lit=il),
                        c.poly([(x + 9.5, y + h - 4), (x + 15.5, y + h - 4), (x + 16.5, y + h - 9.5), (x + 8.5, y + h - 9.5)], "#784234" if il else "#BA644C", is_lit=il),
                        c.ellipse(x + 12.5, y + h - 11.2, 3.2, 2.4, "#2E4A36" if il else "#548658", is_lit=il),
                    ))
    # Lush stepped sidewalk floral market buckets (hydrangea, peony, sunflower, lavender)
    _flower_bucket(b, 20, GROUND_Y, "#8E9AA0", "#7E9ED6", seed=111)
    _flower_bucket(b, 35, GROUND_Y, "#BE7056", "#EE94B0", seed=114)
    _flower_bucket(b, 141, GROUND_Y, "#8E9AA0", "#F4C648", seed=117)
    b.rect(150.5, 165.5, 16.0, 6.5, "#6E4A32", rx=0.6)
    _flower_bucket(b, 158.5, 165.5, "#B6684E", "#B682CE", seed=120)
    return b.to_dict()


def _diner_coffee_cup(b: BuildingCanvas, cx: float, cy: float, s: float = 1.0, col: str = "#FFF4D4", is_lit: bool = False, handle_hole: str = "#D85E50") -> None:
    b.rect(cx - 3.6 * s, cy - 2.6 * s, 7.2 * s, 5.2 * s, col, rx=1.0 * s, is_lit=is_lit)
    b.rect(cx - 4.6 * s, cy + 2.6 * s, 9.2 * s, 1.3 * s, col, rx=0.5 * s, is_lit=is_lit)
    b.ellipse(cx + 3.8 * s, cy - 0.1 * s, 1.8 * s, 1.8 * s, col, is_lit=is_lit)
    b.ellipse(cx + 3.6 * s, cy - 0.1 * s, 0.9 * s, 1.0 * s, handle_hole, is_lit=is_lit)


def _diner_window_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    """Three chrome dome pendants, counter, pie dome, coffee pot & 4 coral vinyl swivel stools."""
    for fx in (0.18, 0.50, 0.82):
        b.pendant_lamp(x + w * fx, y + 1.5, 5.0, "#2C3E44", is_lit=is_lit)
    # Interior counter ledge + glass pie dome + coffee carafe
    cy_cnt = y + h * 0.64
    b.rect(x + 2.0, cy_cnt, w - 4.0, 2.8, "#6E4C3C" if is_lit else "#9E765E", is_lit=is_lit)
    b.ellipse(x + 14.0, cy_cnt - 2.6, 5.4, 3.6, "#FAF4E8", a=0.68, is_lit=is_lit)
    b.rect(x + 8.0, cy_cnt - 0.9, 12.0, 1.2, "#C89852", is_lit=is_lit)
    b.rect(x + w - 16.0, cy_cnt - 6.0, 6.2, 6.0, "#46302C", rx=0.8, is_lit=is_lit)
    # 4 iconic coral-red vinyl swivel barstools cleanly framed inside the 3 window bays
    seat_c = "#9E362E" if is_lit else "#D65648"
    hi_c = "#E87A68" if not is_lit else "#C44C40"
    for sx in (x + 11.5, x + 29.0, x + 39.2, x + 57.0):
        b.rect(sx - 1.0, cy_cnt + 2.8, 2.0, h - (cy_cnt - y) - 3.0, "#384A52", is_lit=is_lit)
        b.ellipse(sx, cy_cnt + 2.2, 4.4, 2.3, seat_c, is_lit=is_lit)
        b.ellipse(sx - 1.1, cy_cnt + 1.4, 2.0, 0.9, hi_c, a=0.72, is_lit=is_lit)
    # Crisp vertical chrome window dividers
    for mx in (x + w * 0.33, x + w * 0.67):
        b.rect(mx - 0.9, y, 1.8, h, "#2C424A", is_lit=is_lit)


def _night_diner() -> dict[str, Any]:
    b = BuildingCanvas("night_diner", "Diner", "common", ["urban", "suburban"], "global", "cafe_bakery")
    # Rooftop mid-century chrome-finned neon-style DINER marquee sign on twin struts
    for tx in (64, 86):
        b.rect(tx, 72, 3.2, 12, "#465860")
    # Retro horizontal chrome speed fins
    for fy in (54, 60, 66):
        b.rect(39, fy, 74, 2.0, "#DCE2E0", rx=0.8)
    b.rect(47, 49, 58, 24, "#2A424C", rx=4.5)
    b.rect(50, 52, 52, 18, "#DC6052", rx=3.2)
    b.rect(50, 52, 52, 18, "#F2A052", a=0.42, rx=3.2, is_lit=True)
    b.glow_halo(76, 61, 32, "#FFE088", "#E87248", 0.46)
    for is_l in (False, True):
        _diner_coffee_cup(b, 60, 61.5, 0.92, "#FFF6DA", is_lit=is_l)
        for gx, gw in ((69, 6), (77, 8), (87, 9)):
            b.rect(gx, 59.2, gw, 3.2, "#FFF6DA", rx=0.8, is_lit=is_l)
    # Rounded Googie streamline coral-red canopy with double brushed-chrome speedlines
    b.rect(20, 82, 158, 16, grad=lin_grad(20, 82, 178, 98, "#E87464", "#AD4236"), rx=7.5)
    b.rect(22, 86.0, 154, 2.2, "#EFECE4", rx=1.0)
    b.rect(24, 92.8, 150, 4.6, "#DCE2DE", rx=2.0)
    b.rect(26, 95.8, 146, 2.6, "#FFEAA2", a=0.88, is_lit=True)
    b.glow_halo(98, 96, 46, "#FFE498", "#E88E38", 0.24)
    # Turquoise-teal porcelain enamel diner facade with shaded return wall
    b.two_plane_wall(26, 98, 114, 34, GROUND_Y - 98, "#60A0A6", texture="plaster", plinth=False, seed=35)
    b.eaves_shadow(26, 98, 148, 6.5)
    # Fluted brushed-stainless lower waist panel with crisp horizontal chrome ribs
    b.rect(26, 150, 114, 22, grad=lin_grad(26, 150, 26, 172, "#DCE2E0", "#9EA8A8"))
    b.rect(140, 150, 34, 22, "#7C888A")
    for ry in (152.5, 158.0, 163.5, 169.0):
        b.rect(26, ry, 148, 1.4, "#F6F8F6", a=0.58)
        b.rect(26, ry + 1.4, 148, 1.1, "#4E6064", a=0.45)
    # Hero wide counter panorama window with chrome frame, pendants, pie dome & 4 red stools
    b.rect(32.5, 108.5, 73, 37, "#C8D0CE", rx=4.2)
    b.cutout_window(35, 111, 68, 32, mullions=False, day_tint="#445C68",
                    sill_col="#E4E8E4", frame_col="#2C424A", interior=_diner_window_interior)
    # Rounded retro coral entrance door with glowing glass pane & chrome push-bar
    b.rect(111.5, 110, 21.5, 62, "#C8D0CE", rx=2.2)
    b.rect(113.0, 111.5, 18.5, 60.5, "#DC6454", rx=1.6)
    b.rect(116.0, 116.5, 12.5, 22.0, "#445C68", rx=2.0)
    b.rect(116.0, 116.5, 12.5, 22.0, grad=lin_grad(116, 116, 116, 138, "#FFF4C4", "#EEA244"), a=0.92, rx=2.0, is_lit=True)
    b.rect(115.5, 144.0, 13.5, 2.2, "#E4E8E4", rx=0.8)  # chrome push-bar
    b.rect(113.0, 163.0, 18.5, 9.0, "#B8C0BE")  # chrome kickplate
    b.brass_sconce(108.0, 115, 2.8)
    # Shaded right facade booth window with warm pendant & coffee cup
    b.cutout_window(146, 113, 20, 26, mullions=False, day_tint="#384C58",
                    sill_col="#B8C2C0", frame_col="#283C42",
                    interior=lambda c, x, y, w, h, il: (
                        c.pendant_lamp(x + w * 0.5, y + 2.0, 4.0, "#24363C", il),
                        c.rect(x + 2, y + h - 4.5, w - 4, 2.4, "#5A3C2E", is_lit=il),
                        _diner_coffee_cup(c, x + w * 0.5, y + h - 7.8, 0.64, "#F2EAE0" if not il else "#543026", is_lit=il, handle_hole="#384C58" if not il else "#F6CC76"),
                    ))
    # Street-level chalkboard A-frame "DAILY PIE" menu on left
    b.poly([(11, GROUND_Y), (15, 149), (18.5, 149), (14.5, GROUND_Y)], "#5A382C")
    b.poly([(16, 149), (26.5, 149), (23, GROUND_Y), (12.5, GROUND_Y)], "#2C3638")
    b.rect(15.6, 154, 7.6, 1.5, "#F4C668", rx=0.4)
    b.rect(15.0, 158, 6.2, 1.2, "#F6ECDC", a=0.72, rx=0.4)
    b.rect(14.5, 162, 7.0, 1.2, "#F6ECDC", a=0.72, rx=0.4)
    return b.to_dict()


def build_common_places_b() -> list[dict[str, Any]]:
    return [
        _cozy_cinema(),
        _bicycle_workshop(),
        _community_dojo(),
        _rooftop_observatory(),
        _flower_florist(),
        _night_diner(),
    ]
