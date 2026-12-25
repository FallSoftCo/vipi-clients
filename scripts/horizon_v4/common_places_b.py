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


def _bicycle_workshop() -> dict[str, Any]:
    b = BuildingCanvas("bicycle_workshop", "Bike Shop", "common", ["suburban", "urban"], "global", "office")
    b.poly([(36, 72), (82, 48), (128, 72)], lit("#4F6E62"))
    b.poly([(82, 48), (154, 48), (168, 72), (128, 72)], shade("#385048"))
    b.two_plane_wall(40, 72, 92, 34, GROUND_Y - 72, "#92B29C", texture="brick", seed=20)
    b.eaves_shadow(40, 72, 126, 8)
    b.arch(48, 108, 50, 64, "#3A4E48")
    b.cutout_window(52, 114, 42, 42, arched=True, day_tint="#E6F2EC")
    b.arch(106, 124, 20, 48, "#6E4A3A")
    # Hanging wheel sign
    b.rect(128, 86, 18, 2.2, "#384440")
    b.ellipse(144, 98, 9, 9, "#323E3A")
    b.ellipse(144, 98, 6.2, 6.2, "#F2EAE0")
    b.ellipse(144, 98, 2.0, 2.0, "#C85C46")
    # Parked full bicycle silhouette leaning by the shop wall
    for wx in (22, 40):
        b.ellipse(wx, 163, 7.8, 7.8, "#323E3A")
        b.ellipse(wx, 163, 5.5, 5.5, "#E8E2D8")
        b.ellipse(wx, 163, 1.4, 1.4, "#C85C46")
    b.poly([(22, 163), (30, 152), (38, 152), (40, 163), (38, 163), (36, 154), (31, 154), (24, 163)], "#C85C46")
    b.rect(28, 149, 6, 2.0, "#384440", rx=1.0)
    b.rect(36, 146, 5, 2.0, "#384440", rx=1.0)
    b.brass_sconce(103, 118, 3.5)
    return b.to_dict()


def _community_dojo() -> dict[str, Any]:
    b = BuildingCanvas("community_dojo", "Dojo", "common", ["rural", "suburban"], "JP", "gym_pool")
    b.poly([(24, 82), (100, 40), (176, 82)], lit("#465060"))
    b.poly([(100, 40), (176, 82), (156, 82), (100, 52)], shade("#303846"))
    b.two_plane_wall(36, 82, 96, 32, GROUND_Y - 82, "#C99F6E", texture="wood", seed=24)
    b.eaves_shadow(36, 82, 128, 8)
    # Warm backlit shoji sliding screens
    for sx in (44, 68, 92):
        b.rect(sx, 112, 22, 48, "#FBF2DC", rx=1.0)
        b.rect(sx, 112, 22, 48, "#FFE69E", a=0.88, rx=1.0, is_lit=True)
        for lx in (sx + 7, sx + 14):
            b.rect(lx, 112, 1.4, 48, "#6E4A32", a=0.75)
        for ly in (128, 144):
            b.rect(sx, ly, 22, 1.4, "#6E4A32", a=0.75)
    # River-stone base steps
    for rx, rw in ((40, 24), (70, 28), (104, 22)):
        b.ellipse(rx + rw * 0.5, GROUND_Y - 4, rw * 0.5, 4.5, "#B0A49A")
    b.chochin_lantern(126, 108, 9.0, 14.0)
    b.foliage(26, 152, 15, 20, "#385642", "#588058", "#8EB07A")
    return b.to_dict()


def _rooftop_observatory() -> dict[str, Any]:
    b = BuildingCanvas("rooftop_observatory", "Observatory", "common", ["rural", "urban"], "global", "library")
    b.dome(100, 86, 42, 40, "#C49E62", ribs=True)
    # Telescope dome aperture slit
    b.path("M96,47L108,47L112,86L92,86Z", deep("#3E323A"))
    b.rect(100, 38, 14, 5, "#6E5E68", rx=1.5)
    b.two_plane_wall(52, 86, 70, 28, GROUND_Y - 86, "#EAE4D8", texture="stone", seed=27)
    b.rect(48, 84, 104, 6, lit("#D4CEC2"), rx=1.5)
    b.eaves_shadow(52, 90, 98, 6)
    b.cutout_window(62, 104, 18, 22, arched=True)
    b.cutout_window(94, 104, 18, 22, arched=True)
    b.arch(78, 138, 18, 34, "#4C5E68")
    b.ellipse(100, 42, 4.0, 4.0, "#FFE598", is_lit=True)
    b.foliage(40, 156, 14, 15, "#3E5C48", "#628860", "#98B682")
    b.foliage(160, 158, 12, 12, "#3E5C48", "#628860", "#98B682")
    return b.to_dict()


def _flower_florist() -> dict[str, Any]:
    b = BuildingCanvas("flower_florist", "Florist", "common", ["suburban", "rural"], "global", "market_bazaar")
    b.poly([(36, 72), (82, 44), (128, 72)], lit("#88A690"))
    b.poly([(82, 44), (154, 44), (168, 72), (128, 72)], shade("#5D7C66"))
    b.two_plane_wall(40, 72, 90, 34, GROUND_Y - 72, "#F6E2DA", texture="plaster", seed=31)
    b.eaves_shadow(40, 72, 124, 8)
    b.cutout_window(48, 118, 38, 32, flowerbox=True)
    b.arch(96, 122, 22, 50, "#6E8E76")
    b.striped_awning(34, 132, 92, 110, "#7C9E84", "#FFF8F0", stripes=6)
    # Cascading hydrangea & sunflower buckets
    buckets = [(32, "#7C9ECC"), (46, "#E6A8C2"), (134, "#F2C448"), (148, "#C688C4")]
    for bx, bc in buckets:
        b.poly([(bx - 5, GROUND_Y), (bx + 5, GROUND_Y), (bx + 6.5, 156), (bx - 6.5, 156)], "#B67C5E")
        b.ellipse(bx, 152, 7.5, 6.2, bc)
        b.ellipse(bx - 2, 150, 2.8, 2.4, "#FFF8EC", a=0.55)
    b.brass_sconce(122, 120, 3.6)
    b.foliage(164, 158, 12, 11, blossom="#F4B2C2")
    return b.to_dict()


def _night_diner() -> dict[str, Any]:
    b = BuildingCanvas("night_diner", "Diner", "common", ["urban", "suburban"], "global", "cafe_bakery")
    # Mid-century curved teal & coral diner roofline
    b.rect(24, 82, 152, 14, grad=lin_grad(24, 82, 176, 96, "#E67262", "#B84C42"), rx=7.0)
    b.rect(28, 94, 144, 5.5, "#EAE8E0", rx=2.5)
    b.rect(28, 96, 144, 3.0, "#FFE9A2", a=0.75, is_lit=True)
    b.two_plane_wall(28, 98, 110, 34, GROUND_Y - 98, "#6EA6AA", texture="plaster", seed=35)
    # Mid-century glowing rooftop diner emblem (retro horizontal chrome fins)
    b.rect(48, 56, 52, 22, "#2F4A56", rx=5.0)
    b.rect(52, 60, 44, 14, "#E67262", rx=3.0)
    b.rect(52, 60, 44, 14, "#FFD684", a=0.72, rx=3.0, is_lit=True)
    b.rect(56, 65.5, 36, 3.0, "#FFF6DA", rx=1.5)
    b.rect(68, 78, 3.5, 5.0, "#4C5E68")
    b.rect(79, 78, 3.5, 5.0, "#4C5E68")
    # Stainless fluted lower waist trim
    b.rect(28, 150, 110, 3.5, "#DCE2E0", a=0.75)
    b.rect(28, 156, 110, 2.2, "#BDC6C4", a=0.65)
    # Wide counter window with warm stools silhouette
    b.rect(36, 112, 68, 34, "#2A3E46", rx=4.0)
    b.rect(38, 114, 64, 30, grad=lin_grad(38, 114, 38, 144, "#FFF2C4", "#F2A84E"), rx=3.0)
    b.rect(38, 114, 64, 30, grad=lin_grad(38, 114, 38, 144, "#FFF6D0", "#F0983A"), rx=3.0, is_lit=True)
    for sx in (48, 62, 76, 90):
        b.ellipse(sx, 134, 4.5, 2.8, "#C85648")
        b.rect(sx - 1.2, 136, 2.4, 8, "#384A52")
    b.rect(112, 114, 20, 58, "#E67262", rx=2.0)
    b.cutout_window(115, 120, 14, 22, mullions=False, night_halo=False)
    b.cutout_window(146, 118, 18, 24, mullions=False)
    b.ellipse(70, 129, 44, 24, grad=rad_grad(70, 129, 44, "#FFE8A8", "#FFE8A8", 0.44, 0.0), is_lit=True)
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
