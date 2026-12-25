"""12 new Common Classes of Places for Horizon v4.0 (Rural / Suburban / Urban)."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_common_places() -> list[dict[str, Any]]:
    return [
        _neighborhood_bakery(),
        _corner_bookshop(),
        _vinyl_record_store(),
        _greenhouse_conservatory(),
        _corner_bodega(),
        _artisan_pottery_studio(),
        _cozy_cinema(),
        _bicycle_workshop(),
        _community_dojo(),
        _rooftop_observatory(),
        _flower_florist(),
        _night_diner(),
    ]


def _bakery_window_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    """Edison pendants, tiered wooden pastry shelves, croissants, boules, cake dome & baguettes."""
    sil = "#462A22"
    b.pendant_lamp(x + w * 0.28, y + 1.5, 6.5, sil, is_lit=is_lit)
    b.pendant_lamp(x + w * 0.72, y + 1.5, 6.5, sil, is_lit=is_lit)
    # Two display shelves spanning window interior
    sy1, sy2 = y + h * 0.62, y + h * 0.84
    b.rect(x + 2.5, sy1, w - 5.0, 2.0, "#6E3E2A", is_lit=is_lit)
    b.rect(x + 2.5, sy2, w - 5.0, 2.4, "#5A3022", is_lit=is_lit)
    # Upper shelf: golden cake dome + two flaky croissants
    b.ellipse(x + w * 0.26, sy1 - 2.6, 5.2, 4.0, "#F6EFE2", a=0.72 if not is_lit else 0.56, is_lit=is_lit)
    b.rect(x + w * 0.26 - 5.6, sy1 - 1.2, 11.2, 1.4, "#C89852", is_lit=is_lit)
    b.ellipse(x + w * 0.62, sy1 - 2.0, 4.0, 2.2, "#B86E32", is_lit=is_lit)
    b.ellipse(x + w * 0.80, sy1 - 1.8, 3.2, 1.9, "#A85E28", is_lit=is_lit)
    # Lower shelf: warm crusty sourdough boules + woven basket of upright baguettes
    for bx, br in ((0.20, 3.6), (0.40, 4.2), (0.58, 3.4)):
        b.ellipse(x + w * bx, sy2 - br * 0.56, br, br * 0.66, "#9E5426" if is_lit else "#BA7038", is_lit=is_lit)
    b.rect(x + w * 0.72, sy2 - 5.0, 7.6, 5.0, "#7C4E2C", rx=0.8, is_lit=is_lit)
    for ox in (1.8, 4.0, 5.8):
        b.beam(x + w * 0.72 + ox, sy2 - 3.0, x + w * 0.72 + ox + 1.2, sy2 - 11.5, 2.1, "#C8843E" if not is_lit else "#8C4E24", is_lit=is_lit)


def _bakery_side_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    b.pendant_lamp(x + w * 0.5, y + 1.5, 5.5, "#3E2622", is_lit=is_lit)
    b.rect(x + 2.0, y + h * 0.68, w - 4.0, 2.0, "#6E3E2A", is_lit=is_lit)
    b.rect(x + 4.0, y + h * 0.68 - 5.0, 3.4, 5.0, "#B87838", rx=0.6, is_lit=is_lit)
    b.ellipse(x + 12.0, y + h * 0.68 - 2.4, 3.2, 2.4, "#A0582C", is_lit=is_lit)


def _croissant_glyph(b: BuildingCanvas, cx: float, cy: float, s: float = 1.0, col: str = "#F2C66E", is_lit: bool = False) -> None:
    """True crescent croissant silhouette with tapered tips (never a donut/bagel!)."""
    d = (
        f"M{cx - 6.2 * s:.1f},{cy + 1.8 * s:.1f}"
        f"Q{cx - 3.5 * s:.1f},{cy - 4.4 * s:.1f},{cx:.1f},{cy - 4.2 * s:.1f}"
        f"Q{cx + 3.5 * s:.1f},{cy - 4.4 * s:.1f},{cx + 6.2 * s:.1f},{cy + 1.8 * s:.1f}"
        f"Q{cx + 3.2 * s:.1f},{cy - 0.2 * s:.1f},{cx:.1f},{cy + 0.4 * s:.1f}"
        f"Q{cx - 3.2 * s:.1f},{cy - 0.2 * s:.1f},{cx - 6.2 * s:.1f},{cy + 1.8 * s:.1f}Z"
    )
    b.path(d, col, is_lit=is_lit)
    b.ellipse(cx, cy - 2.0 * s, 2.1 * s, 1.4 * s, lit(col, 0.24), a=0.72, is_lit=is_lit)


def _neighborhood_bakery() -> dict[str, Any]:
    b = BuildingCanvas("neighborhood_bakery", "Bakery", "common", ["suburban", "urban"], "global", "cafe_bakery")
    # Tall brick chimney with flue pot & curling calligraphic steam
    b.roof_chimney(132, 28, 12.0, 32.0, "#B05A46", with_steam=True)
    # Steep terracotta mansard/hip roof with subtle shingle courses & ridge cap
    b.poly([(32, 72), (48, 42), (128, 42), (122, 72)], grad=lin_grad(32, 42, 124, 72, "#B85E48", "#8A4034"))
    b.tile_roof_courses(48, 126, 42, 32, 122, 72, "#A6503E", rows=3)
    b.poly([(122, 72), (128, 42), (156, 42), (170, 72)], grad=lin_grad(122, 42, 170, 72, "#7C3B32", "#5A2A28"))
    b.tile_roof_courses(128, 156, 42, 122, 170, 72, "#6E342E", rows=3)
    b.rect(47, 40.5, 110, 3.2, shade("#924436"), rx=1.0)
    b.rect(47, 40.5, 82, 1.4, lit("#C86E56"), rx=0.6)
    # Sculpted two-plane slate attic dormer window with brass finial knob
    b.poly([(67, 47), (81, 34), (81, 47)], lit("#5E505B"))
    b.poly([(81, 34), (96, 47), (81, 47)], shade("#40343E"))
    b.ellipse(81, 33.4, 1.4, 1.4, "#D9AE56")
    b.rect(71, 47, 20, 21, lit("#F0D9B8"))
    b.rect(91, 47, 4, 21, shade("#D4B896"))
    b.cutout_window(74, 51, 14, 14, arched=False, day_tint="#44566C", frame_col="#3E2A26", sill_col="#DFCEB8",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.5, y + 1.0, 3.8, "#3E2622", il))
    # Subtle cream limestone facade with shaded return wall & corner quoins
    b.two_plane_wall(36, 72, 92, 38, GROUND_Y - 72, "#F2DEC0", texture="plaster", seed=2)
    for qy in range(82, 158, 14):
        b.rect(36, qy, 5.2, 6.8, lit("#E4CEAE"), a=0.58, rx=0.5)
        b.rect(122.8, qy, 5.2, 6.8, shade("#E0C8A4"), a=0.38, rx=0.5)
    # Rusted copper downspout on front/side corner seam
    b.rect(126.5, 76, 2.4, 92, "#5E5650")
    b.rect(126.5, 76, 0.9, 92, "#8C8278", a=0.68)
    # Heavy projecting cornice with rhythmic dentils & cast facade shadow
    b.cornice_dentils(33, 68, 138, 6.5, "#924838", lit("#DC9476"), "#2E1A22", step=7.0, side_split_x=128)
    # Vintage sculpted Boulangerie fascia signboard with brass trim & crescent croissant
    b.rect(42, 77, 82, 15.5, "#2E1B20", a=0.28, rx=2.2)
    b.rect(41, 76, 82, 15, deep("#5A3228"), rx=2.0)
    b.rect(43, 78, 78, 11, "#442620", rx=1.4)
    b.rect(43, 78, 78, 1.1, "#E4B966", a=0.82)
    b.rect(43, 87.9, 78, 1.1, "#C89848", a=0.72)
    _croissant_glyph(b, 82, 84.5, 1.0, "#F2C66E", is_lit=False)
    _croissant_glyph(b, 82, 84.5, 1.0, "#FFE8A2", is_lit=True)
    for gx, gw in ((49, 8), (59, 11), (94, 10), (106, 8)):
        b.rect(gx, 82.2, gw, 2.5, "#F4D48A", rx=0.8, a=0.88)
        b.rect(gx, 82.2, gw, 2.5, "#FFF2C0", rx=0.8, a=0.92, is_lit=True)
    b.glow_halo(82, 83.5, 22, "#FFE28E", "#E89238", 0.34)
    # Hero arched bakery bow window (unobstructed glass so pastries & baguettes shine!)
    b.cutout_window(45, 118, 46, 39, arched=True, flowerbox=False, day_tint="#445468",
                    lintel_col="#C88E72", sill_col="#E4D4BE", frame_col="#3B2822",
                    interior=_bakery_window_interior)
    # Recessed walnut arched entrance door with glowing fanlight
    b.panel_door(97, 122, 23, 50, "#6E3E2E", arched=True, transom=True, step_col="#DFCEB8")
    # Scalloped terracotta-and-cream striped cloth awning casting shadow onto glass & door
    b.striped_awning(31, 134, 94, 112, "#C85642", "#FFF4E4", stripes=7, shadow_depth=7.0)
    # Twin warm brass coach sconces flanking doorway
    b.brass_sconce(92.5, 122, 3.2)
    b.brass_sconce(123.5, 122, 3.2)
    # Side facade shuttered upper window + pantry window
    b.cutout_window(140, 82, 16, 18, arched=False, day_tint="#3C4E62", lintel_col="#7C5E52",
                    sill_col="#C8B4A0", frame_col="#322422", shutters="#9C4E3E")
    b.cutout_window(136, 122, 22, 24, arched=True, day_tint="#3E4E62", lintel_col="#8C6E5E",
                    sill_col="#C8B4A0", frame_col="#322422", interior=_bakery_side_interior)
    # Wrought-iron hanging croissant bracket sign on LEFT wall (balances right chimney!)
    b.rect(19.5, 81, 16.5, 1.8, "#36282A")
    b.beam(29.0, 82.0, 35.8, 88.5, 1.4, "#36282A")
    b.rect(22.0, 82.6, 1.1, 3.0, "#36282A")
    b.ellipse(22.5, 91.5, 6.2, 6.2, "#462822")
    b.ellipse(22.5, 91.5, 4.9, 4.9, "#6E3A2A")
    _croissant_glyph(b, 22.5, 92.6, 0.72, "#F2C66E", is_lit=False)
    _croissant_glyph(b, 22.5, 92.6, 0.72, "#FFEBA8", is_lit=True)
    # Street-level chalkboard A-frame menu & terracotta potted blossom tree
    b.poly([(16, GROUND_Y), (21, 146), (25, 146), (20, GROUND_Y)], "#5A382C")
    b.poly([(22, 146), (34, 146), (30, GROUND_Y), (18, GROUND_Y)], "#323A36")
    b.poly([(23.2, 148), (32.2, 148), (28.8, GROUND_Y - 2), (19.8, GROUND_Y - 2)], "#3C4640")
    _croissant_glyph(b, 26.5, 154.5, 0.56, "#F2C66E", is_lit=False)
    for cy_l, cw_l in ((159, 8.0), (162.5, 6.4), (166, 7.2)):
        b.rect(22.5, cy_l, cw_l, 1.1, "#F6ECDC", a=0.72, rx=0.4)
    b.potted_plant(166, GROUND_Y, pot_w=12.0, pot_h=11.0, pot_col="#BA6248",
                   deep_col="#3A5B40", mid_col="#628F5A", lit_col="#A0C27E", blossom="#F4A096", seed=12)
    return b.to_dict()


def _corner_bookshop() -> dict[str, Any]:
    b = BuildingCanvas("corner_bookshop", "Bookshop", "common", ["suburban", "urban"], "global", "library")
    b.poly([(36, 70), (50, 42), (126, 42), (126, 70)], lit("#644C4A"))
    b.poly([(126, 42), (154, 42), (168, 70), (126, 70)], shade("#463438"))
    b.two_plane_wall(40, 70, 88, 36, GROUND_Y - 70, "#3D6654", texture="wood", seed=5)
    b.eaves_shadow(40, 70, 124, 8)
    b.rect(48, 78, 72, 12, "#2C4B3E", rx=2.0)
    b.rect(58, 83, 52, 2.2, "#E4C06E")
    # Bow window filled with colorful book spines
    b.arch(48, 102, 46, 52, deep("#2A4438"))
    b.cutout_window(51, 108, 40, 40, arched=True, flowerbox=True)
    spine_cols = ["#C2524A", "#D9A84C", "#5E8C72", "#6A7C9E", "#8A5E7A"]
    for sy in (122, 134, 144):
        b.rect(54, sy, 34, 1.8, "#6E4432", a=0.7)
        for bi in range(6):
            b.rect(56 + bi * 5.2, sy - 6 - (bi % 2) * 2.5, 4.0, 6 + (bi % 2) * 2.5, spine_cols[(bi + int(sy)) % 5], a=0.8)
    b.arch(100, 118, 22, 54, deep("#684232"))
    b.cutout_window(104, 124, 14, 16, arched=True, mullions=False, night_halo=False)
    # Hanging brass book sign bracket
    b.rect(126, 94, 16, 2.4, "#3A2C2E")
    b.rect(134, 96, 14, 14, "#D6A856", rx=2.0)
    b.rect(137, 99, 8, 8, "#3D6654", rx=1.0)
    b.cutout_window(136, 122, 18, 24)
    b.foliage(36, 160, 12, 11, blossom="#F0CFA0")
    return b.to_dict()


def _vinyl_record_store() -> dict[str, Any]:
    b = BuildingCanvas("vinyl_record_store", "Vinyl Shop", "common", ["urban", "suburban"], "global", "cafe_bakery")
    b.rect(42, 58, 88, 12, lit("#D99E44"), rx=2.0)
    b.rect(130, 58, 34, 12, shade("#B57F32"))
    b.two_plane_wall(42, 70, 88, 34, GROUND_Y - 70, "#E0AC4F", texture="brick", seed=8)
    b.eaves_shadow(42, 70, 122, 7)
    # Listening booth indigo upper windows
    b.cutout_window(52, 82, 28, 24, day_tint="#9AC0CA")
    b.cutout_window(90, 82, 28, 24, day_tint="#9AC0CA")
    # Giant vinyl disc motif + tonearm framed over entrance
    b.ellipse(84, 112, 14, 14, "#28222C")
    b.ellipse(84, 112, 10.5, 10.5, "#3E3548", a=0.72)
    b.ellipse(84, 112, 4.5, 4.5, "#C85648")
    b.ellipse(84, 112, 1.4, 1.4, "#FFF5E4")
    b.poly([(96, 98), (99, 99), (92, 116), (90, 115)], "#EAE2D0")
    b.rect(48, 126, 36, 32, deep("#364662"), rx=2.0)
    b.cutout_window(48, 126, 36, 32, mullions=False)
    for si, sc in enumerate(("#C85648", "#3B6C8A", "#E6B44C", "#5E8C68")):
        b.rect(52 + si * 7.5, 144, 6.2, 10, sc, a=0.82, rx=0.6)
    b.rect(92, 126, 26, 46, "#364662", rx=2.0)
    b.cutout_window(96, 132, 18, 20, mullions=False, night_halo=False)
    b.rect(138, 104, 18, 28, shade("#364662"), rx=2.0)
    b.ellipse(147, 116, 6, 6, "#E6A64C", a=0.8)
    b.brass_sconce(126, 122, 3.6)
    return b.to_dict()


def _greenhouse_conservatory() -> dict[str, Any]:
    b = BuildingCanvas("greenhouse_conservatory", "Greenhouse", "common", ["rural", "suburban"], "global", "park")
    # Arched verdigris glass conservatory
    b.dome(100, 104, 58, 56, "#6EA69E", ribs=False)
    b.path("M42,104C42,72,68,48,100,48C132,48,158,72,158,104Z", grad=lin_grad(42, 48, 158, 104, "#BFE2DC", "#689B94"))
    b.path("M42,104C42,72,68,48,100,48C132,48,158,72,158,104Z", grad=lin_grad(42, 48, 158, 104, "#FFF0B8", "#D9A858"), a=0.58, is_lit=True)
    # Lush potted palms visible behind glass
    b.foliage(74, 108, 22, 20, "#3A5F46", "#5D8C62", "#9EC48A")
    b.foliage(126, 112, 20, 18, "#355844", "#56845C", "#94BA84")
    b.foliage(100, 96, 18, 22, "#42684C", "#689668", "#A8CC90")
    # Diagonal glass sheen + thin verdigris structural ribs
    b.poly([(64, 58), (82, 54), (56, 104), (44, 104)], "#FFFFFF", a=0.28)
    for rx in (68, 100, 132):
        b.rect(rx - 1.5, 52 if rx == 100 else 64, 3.0, 100 - (52 if rx == 100 else 64), "#46706A")
    b.two_plane_wall(42, 104, 86, 30, GROUND_Y - 104, "#E2D5C2", texture="stone", seed=3)
    b.cutout_window(50, 114, 28, 36, arched=True, day_tint="#A8D4CC")
    b.cutout_window(102, 114, 20, 36, arched=True, day_tint="#A8D4CC")
    b.arch(78, 118, 22, 54, "#46706A")
    b.cutout_window(82, 124, 14, 24, arched=True, mullions=False, day_tint="#B8DDD6")
    # Terracotta pots outside
    for px in (34, 162):
        b.poly([(px - 5, GROUND_Y), (px + 5, GROUND_Y), (px + 7, 158), (px - 7, 158)], "#BE6B52")
        b.foliage(px, 152, 10, 9, "#46684C", "#6C9464", "#A4C48A")
    return b.to_dict()


def _corner_bodega() -> dict[str, Any]:
    b = BuildingCanvas("corner_bodega", "Bodega", "common", ["urban"], "global", "market_bazaar")
    b.two_plane_wall(36, 56, 92, 38, GROUND_Y - 56, "#D9C3B0", texture="brick", seed=12)
    b.rect(34, 50, 134, 8, shade("#8C584C"), rx=1.5)
    b.eaves_shadow(34, 58, 134, 7)
    # Upper apartment windows
    for wx in (48, 76, 104):
        b.cutout_window(wx, 68, 18, 26, shutters="#3E5C7C")
    # Cobalt & cream striped awning + fruit crates
    b.striped_awning(30, 134, 104, 120, "#355C8C", "#FFF6E8", stripes=7)
    b.cutout_window(46, 128, 38, 28, mullions=False)
    b.rect(92, 126, 28, 46, "#325278", rx=2.0)
    b.cutout_window(96, 132, 20, 20, mullions=False, night_halo=False)
    # Stepped produce crates
    for idx, fc in enumerate(("#E67244", "#F2BA42", "#6FA256")):
        bx = 36 + idx * 18
        b.rect(bx, 156, 16, 16, shade("#946442"), rx=1.5)
        for d in range(3):
            b.ellipse(bx + 4 + d * 4, 154 - (d % 2) * 2.5, 3.8, 3.6, fc)
            b.ellipse(bx + 3 + d * 4, 152.5 - (d % 2) * 2.5, 1.2, 1.0, "#FFFFFF", a=0.45)
    b.cutout_window(136, 118, 20, 26)
    b.brass_sconce(128, 126, 3.5)
    return b.to_dict()


def _artisan_pottery_studio() -> dict[str, Any]:
    b = BuildingCanvas("artisan_pottery_studio", "Pottery Studio", "common", ["rural", "suburban"], "global", "office")
    b.rect(128, 38, 14, 34, shade("#B86852"), rx=1.5)
    b.steam(135, 36, 0.85)
    b.poly([(36, 76), (86, 48), (134, 76)], lit("#C47258"))
    b.poly([(86, 48), (154, 48), (168, 76), (134, 76)], shade("#965042"))
    b.two_plane_wall(40, 76, 92, 34, GROUND_Y - 76, "#EFE0CC", texture="plaster", seed=14)
    b.eaves_shadow(40, 76, 126, 8)
    b.cutout_window(48, 102, 50, 36, arched=True, flowerbox=False)
    # Ceramic vessels lined along sunlit windowsill
    for vx, vc, vh in ((58, "#C6644E", 10), (72, "#5E8C84", 13), (86, "#D9A652", 9)):
        b.ellipse(vx, 138 - vh * 0.45, 4.4, vh * 0.52, vc)
        b.rect(vx - 2.2, 138 - vh, 4.4, 3.2, lit(vc))
    b.arch(106, 124, 20, 48, "#7D503E")
    b.cutout_window(138, 114, 18, 24, arched=True)
    b.foliage(32, 158, 14, 13, "#4A6648", "#6F9464", "#A4C488")
    b.brass_sconce(102, 122, 3.6)
    return b.to_dict()


def _cozy_cinema() -> dict[str, Any]:
    b = BuildingCanvas("cozy_cinema", "Cinema", "common", ["urban", "suburban"], "global", "cafe_bakery")
    # Art Deco stepped coral-cream crown
    b.rect(72, 30, 56, 20, lit("#C85E54"), rx=3.0)
    b.rect(58, 46, 84, 16, lit("#EEDCC4"), rx=2.0)
    b.two_plane_wall(36, 62, 94, 36, GROUND_Y - 62, "#F0DFC8", texture="stone", seed=18)
    for fx in (46, 62, 106, 122):
        b.rect(fx, 62, 3.2, 34, "#D6B89C")
    b.rect(74, 68, 20, 26, "#C85E54", rx=10.0)
    b.rect(78, 72, 12, 18, "#FFF2C8", rx=6.0, is_lit=True)
    # Sculpted marquee canopy with warm bulb row
    b.poly([(24, 100), (140, 100), (134, 118), (30, 118)], "#C85E54")
    b.rect(28, 104, 108, 10, "#FFF4D8", rx=2.0)
    b.rect(28, 104, 108, 10, "#FFF0B8", a=0.85, rx=2.0, is_lit=True)
    for bx in range(34, 134, 12):
        b.ellipse(bx, 117, 2.2, 2.2, "#FFE596", is_lit=True)
    b.eaves_shadow(34, 118, 98, 7)
    # Velvet poster vitrines & rounded ticket booth
    for vx, vc in ((42, "#5E728E"), (106, "#8C4E5A")):
        b.rect(vx, 128, 18, 28, deep("#3E2E36"), rx=2.0)
        b.rect(vx + 2.5, 131, 13, 22, vc, rx=1.2)
    b.arch(70, 128, 26, 44, "#9E4644")
    b.cutout_window(74, 134, 18, 18, arched=True, mullions=False)
    b.cutout_window(138, 122, 18, 28, arched=True)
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
