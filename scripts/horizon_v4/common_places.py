"""12 new Common Classes of Places for Horizon v4.0 (Rural / Suburban / Urban)."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, scallop_path, shade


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


def _bookshop_bow_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    """Twin Edison pendants flanking mullions, 3 packed bookshelves with varied & leaning spines."""
    b.pendant_lamp(x + w * 0.27, y + 3.0, 4.4, "#2E2424", is_lit=is_lit)
    b.pendant_lamp(x + w * 0.73, y + 3.0, 4.4, "#2E2424", is_lit=is_lit)
    spine_cols = ("#C24D44", "#D8A448", "#588C6E", "#5A7298", "#8A5678", "#C87A52")
    dark_spines = ("#7A2D2A", "#8A6228", "#345646", "#344662", "#58344C", "#7E4832")
    for r_idx, sy in enumerate((y + h * 0.44, y + h * 0.68, y + h * 0.90)):
        b.rect(x + 2.0, sy, w - 4.0, 2.0, "#4E3024", is_lit=is_lit)
        bx = x + 3.2
        k = 0
        while bx < x + w - 6.0:
            bw = 3.2 + ((r_idx + k) % 3) * 0.9
            bh = 6.2 + ((k * 3 + r_idx) % 3) * 1.9
            col = dark_spines[(k + r_idx) % 6] if is_lit else spine_cols[(k + r_idx) % 6]
            if k == 4 and r_idx == 1:
                b.beam(bx, sy, bx + 3.2, sy - bh + 1.0, bw * 0.85, col, is_lit=is_lit)
                bx += bw + 2.6
            else:
                b.rect(bx, sy - bh, bw, bh, col, rx=0.4, is_lit=is_lit)
                if r_idx >= 1 and k % 2 == 0:
                    b.rect(bx + 0.4, sy - bh + 1.8, bw - 0.8, 0.8, "#F2D492", a=0.48 if is_lit else 0.62, is_lit=is_lit)
                bx += bw + 0.8
            k += 1


def _open_book_glyph(b: BuildingCanvas, cx: float, cy: float, s: float = 1.0, col: str = "#F2CA74", is_lit: bool = False) -> None:
    d_l = f"M{cx:.1f},{cy + 2.4 * s:.1f}Q{cx - 3.6 * s:.1f},{cy + 0.8 * s:.1f},{cx - 6.6 * s:.1f},{cy + 1.8 * s:.1f}L{cx - 6.6 * s:.1f},{cy - 3.0 * s:.1f}Q{cx - 3.6 * s:.1f},{cy - 4.0 * s:.1f},{cx:.1f},{cy - 2.0 * s:.1f}Z"
    d_r = f"M{cx:.1f},{cy + 2.4 * s:.1f}Q{cx + 3.6 * s:.1f},{cy + 0.8 * s:.1f},{cx + 6.6 * s:.1f},{cy + 1.8 * s:.1f}L{cx + 6.6 * s:.1f},{cy - 3.0 * s:.1f}Q{cx + 3.6 * s:.1f},{cy - 4.0 * s:.1f},{cx:.1f},{cy - 2.0 * s:.1f}Z"
    b.path(d_l, col, is_lit=is_lit)
    b.path(d_r, lit(col, 0.16), is_lit=is_lit)
    b.rect(cx - 0.5 * s, cy - 2.2 * s, 1.0 * s, 4.8 * s, "#3A2820", is_lit=is_lit)


def _corner_bookshop() -> dict[str, Any]:
    b = BuildingCanvas("corner_bookshop", "Bookshop", "common", ["suburban", "urban"], "global", "library")
    # Brick chimney with twin clay pots & wispy smoke
    b.roof_chimney(46, 26, 11.5, 30.0, "#8E4C42", with_steam=True)
    # Steep slate mansard roof with shingle courses & ridge molding
    b.poly([(32, 70), (46, 40), (128, 40), (126, 70)], grad=lin_grad(32, 40, 126, 70, "#5C4D58", "#3E323C"))
    b.tile_roof_courses(46, 128, 40, 32, 126, 70, "#4E404C", rows=3)
    b.poly([(126, 70), (128, 40), (156, 40), (170, 70)], grad=lin_grad(126, 40, 170, 70, "#3A2F3A", "#261F28"))
    b.tile_roof_courses(128, 156, 40, 126, 170, 70, "#322834", rows=3)
    b.rect(45, 38.5, 112, 3.0, "#332934", rx=1.0)
    b.rect(45, 38.5, 84, 1.3, "#786470", rx=0.6)
    # Arched reading-loft dormer window glowing warmly above eaves
    b.arch(78, 35, 26, 33, "#3A5A4A")
    b.arch(80, 37, 22, 31, "#2A4438")
    b.cutout_window(83, 42, 16, 20, arched=True, day_tint="#3E5064", frame_col="#2C2220",
                    sill_col="#CBBAA4", interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 3.2, 3.8, "#2C2220", il))
    # Deep heritage forest-green timber facade with sunlit vertical boards & plinth
    b.two_plane_wall(36, 70, 92, 38, GROUND_Y - 70, "#3D6654", texture="wood", seed=5)
    # Heritage carved cornice dentils casting crisp plum shadow
    b.cornice_dentils(33, 66, 138, 6.8, "#2C4B3E", "#7CA08C", "#1E2E26", step=6.5, side_split_x=128)
    # Fluted framing pilasters flanking storefront bays
    for px, pw in ((37, 5.0), (121.5, 5.0)):
        b.rect(px, 74, pw, 94, "#2D4D3F")
        b.rect(px + 1.0, 74, 1.2, 94, "#5A846E", a=0.55)
    # Gilded antiquarian fascia signboard with open-book centerpiece
    b.rect(44, 77, 76, 15, "#1C2E26", a=0.35, rx=1.8)
    b.rect(43, 76, 76, 14, "#243E33", rx=1.6)
    b.rect(45, 78, 72, 10, "#1D332A", rx=1.0)
    b.rect(45, 78, 72, 1.0, "#E2B962", a=0.86)
    b.rect(45, 87, 72, 1.0, "#C49644", a=0.72)
    _open_book_glyph(b, 81, 83.2, 0.95, "#EFC66C", is_lit=False)
    _open_book_glyph(b, 81, 83.2, 0.95, "#FFF0B8", is_lit=True)
    for gx, gw in ((50, 10), (62, 8), (92, 9), (103, 9)):
        b.rect(gx, 81.8, gw, 2.4, "#EBC672", rx=0.6, a=0.88)
        b.rect(gx, 81.8, gw, 2.4, "#FFF2C0", rx=0.6, a=0.92, is_lit=True)
    b.glow_halo(81, 83, 20, "#FFE28E", "#E89238", 0.30)
    # Dark green transom header trim above bow window
    b.rect(45, 95, 74, 3.0, "#233C31")
    # Hero arched bow window packed with multi-height colorful books & pendant lamp
    b.cutout_window(46, 104, 44, 52, arched=True, flowerbox=False, day_tint="#3C4E62",
                    lintel_col="#233C31", sill_col="#D8C8B0", frame_col="#28201E",
                    interior=_bookshop_bow_interior)
    # Lower timber wainscoting panel beneath bow window
    b.rect(45, 159, 46, 10, "#284438", rx=0.8)
    b.rect(48, 161, 40, 6, "#1F362C", rx=0.6)
    # Recessed walnut arched door with glowing upper pane & brass knob
    b.panel_door(96, 118, 22, 54, "#5E392B", arched=True, transom=True, step_col="#D8C8B0")
    b.brass_sconce(93, 116, 3.2)
    # Shaded right facade: upper shuttered study window + tall reading nook window
    b.cutout_window(141, 80, 17, 21, day_tint="#34465A", lintel_col="#21382E",
                    sill_col="#B8AA98", frame_col="#241E1C", shutters="#6E3E34",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.28, y + 1.5, 4.2, "#281E1C", il))
    b.cutout_window(138, 118, 22, 34, arched=True, day_tint="#36485C", lintel_col="#21382E",
                    sill_col="#B8AA98", frame_col="#241E1C",
                    interior=lambda c, x, y, w, h, il: (
                        c.rect(x + 2, y + h * 0.55, w - 4, 1.8, "#4A2E22", is_lit=il),
                        c.rect(x + 3.5, y + h * 0.55 - 7, 3.4, 7, "#8C3A34" if il else "#C24D44", is_lit=il),
                        c.rect(x + 7.5, y + h * 0.55 - 8.5, 3.6, 8.5, "#4E6884" if not il else "#2E4054", is_lit=il),
                        c.rect(x + 12.0, y + h * 0.55 - 6, 3.8, 6, "#B88A3E" if not il else "#785426", is_lit=il),
                        c.pendant_lamp(x + w * 0.30, y + 3.0, 4.6, "#241E1C", il),
                    ))
    # Hanging wrought-iron open-book bracket sign projecting cleanly on LEFT wall
    b.rect(17.5, 92, 18.5, 1.8, "#2A2424")
    b.beam(28.0, 93.0, 35.8, 100.0, 1.4, "#2A2424")
    b.rect(20.0, 93.6, 1.1, 3.2, "#2A2424")
    b.rect(27.5, 93.6, 1.1, 3.2, "#2A2424")
    b.rect(17.0, 96.8, 14.0, 12.0, "#A87E3C", rx=1.4)
    b.rect(18.6, 98.4, 10.8, 8.8, "#203B30", rx=0.8)
    _open_book_glyph(b, 24.0, 103.0, 0.62, "#F2CA74", is_lit=False)
    _open_book_glyph(b, 24.0, 103.0, 0.62, "#FFF2C0", is_lit=True)
    # Street-level vintage bargain book cart with bottom shelf & leaning books
    b.rect(16, 152, 23, 6.2, "#6E4430", rx=0.8)
    b.rect(17.5, 165, 20, 2.2, "#5A3826")
    b.rect(18.5, 158, 2.2, 14.0, "#4E3022")
    b.rect(34.8, 158, 2.2, 14.0, "#4E3022")
    b.rect(21.5, 161.2, 10.0, 3.8, "#B88A40", rx=0.5)
    for idx, (bc, bh) in enumerate((("#C24D44", 7.8), ("#D8A448", 6.2), ("#588C6E", 8.2))):
        b.rect(18.2 + idx * 4.5, 152 - bh, 3.9, bh, bc, rx=0.4)
    b.beam(32.5, 152, 35.8, 146.0, 3.4, "#5A7298")
    b.potted_plant(168, GROUND_Y, pot_w=12.0, pot_h=11.0, pot_col="#B45E44",
                   deep_col="#34563E", mid_col="#5A8656", lit_col="#9AC07C", blossom="#F4D098", seed=21)
    return b.to_dict()


def _vinyl_window_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    """Edison pendants, tilted LP album jackets on wooden display racks & studio speakers."""
    b.pendant_lamp(x + w * 0.25, y + 1.5, 5.0, "#242A36", is_lit=is_lit)
    b.pendant_lamp(x + w * 0.75, y + 1.5, 5.0, "#242A36", is_lit=is_lit)
    sy = y + h * 0.80
    b.rect(x + 2.0, sy, w - 4.0, 2.2, "#463024", is_lit=is_lit)
    covers = (("#C85648", "#F4D084"), ("#3B6C8A", "#E8E0CC"), ("#E0A63E", "#38282C"), ("#5E8C68", "#F6E8CC"))
    dark_covers = (("#7E322C", "#B88C48"), ("#244254", "#989288"), ("#946824", "#241A1C"), ("#385640", "#A69884"))
    for i in range(4):
        cx = x + 3.2 + i * 9.8
        bg, acc = dark_covers[i] if is_lit else covers[i]
        b.rect(cx, sy - 11.2, 8.2, 11.0, bg, rx=0.5, is_lit=is_lit)
        if i % 2 == 0:
            b.ellipse(cx + 4.1, sy - 5.6, 2.4, 2.4, acc, a=0.88, is_lit=is_lit)
        else:
            b.rect(cx + 1.0, sy - 8.4, 6.2, 2.2, acc, a=0.85, is_lit=is_lit)


def _vinyl_loft_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    b.pendant_lamp(x + w * 0.28, y + 1.5, 4.0, "#242A36", is_lit=is_lit)
    # Minimal bookshelf / speaker pair silhouette
    b.rect(x + w - 9.0, y + h - 10.0, 5.8, 9.0, "#2C2E3C", rx=0.6, is_lit=is_lit)
    b.ellipse(x + w - 6.1, y + h - 5.0, 1.8, 1.8, "#5A586E", is_lit=is_lit)
    b.rect(x + 3.0, y + h - 6.0, 10.0, 1.8, "#4A3428", is_lit=is_lit)


def _vinyl_record_store() -> dict[str, Any]:
    b = BuildingCanvas("vinyl_record_store", "Vinyl Shop", "common", ["urban", "suburban"], "global", "cafe_bakery")
    # Rooftop brick stairwell bulkhead & metal vent stack
    b.rect(104, 42, 22, 14, shade("#B87E36"), rx=0.8)
    b.rect(102, 40, 26, 3.0, "#384256", rx=0.6)
    b.rect(52, 43, 4.5, 13, "#4A4856")
    b.rect(50, 41, 8.5, 2.5, "#6C6A78", rx=0.6)
    # Warm mustard-ochre weathered brick corner building with shaded return wall
    b.two_plane_wall(36, 58, 92, 38, GROUND_Y - 58, "#DCA44A", texture="brick", seed=8)
    # Heavy projecting deep-indigo cornice with dentils & cast facade shadow
    b.cornice_dentils(33, 54, 138, 7.0, "#2B394E", "#6C829C", "#241822", step=6.5, side_split_x=128)
    # Rusted copper downspout on corner seam
    b.rect(126.5, 62, 2.4, 106, "#4A464C")
    b.rect(126.5, 62, 0.9, 106, "#7A7478", a=0.62)
    # Upper listening loft windows with brick lintels, sills, speakers & Edison pendants
    b.cutout_window(46, 68, 28, 21, day_tint="#445C78", lintel_col="#8C5E26",
                    sill_col="#E4D4BE", frame_col="#262C38", flowerbox=True, interior=_vinyl_loft_interior)
    b.cutout_window(86, 68, 28, 21, day_tint="#445C78", lintel_col="#8C5E26",
                    sill_col="#E4D4BE", frame_col="#262C38", interior=_vinyl_loft_interior)
    # Wrought-iron Juliet balcony railing hugging the right upper window sill
    b.rect(84, 85, 32, 1.4, "#262834")
    b.rect(84, 91.5, 32, 1.6, "#262834")
    for rx in range(86, 116, 5):
        b.rect(rx, 85, 1.1, 6.8, "#262834")
    # Mid-facade stone beltcourse
    b.rect(35, 93.5, 132, 2.4, "#DFCEB6", a=0.80)
    # Deep indigo & brass fascia signboard behind full unclipped LP disc
    b.rect(40, 97, 86, 13.5, "#221822", a=0.30, rx=1.8)
    b.rect(39, 96, 86, 13.0, "#24344C", rx=1.6)
    b.rect(41, 98, 82, 9.0, "#1D2B40", rx=1.0)
    b.rect(41, 98, 82, 1.0, "#E4B85A", a=0.85)
    for gx, gw in ((46, 8), (56, 10), (97, 9), (108, 9)):
        b.rect(gx, 101.2, gw, 2.4, "#F2CF78", rx=0.7, a=0.88)
        b.rect(gx, 101.2, gw, 2.4, "#FFF2C0", rx=0.7, a=0.92, is_lit=True)
    # Iconic 3D-shaded giant vinyl LP disc + groove arc + coral label + tonearm (cleanly unclipped!)
    b.ellipse(83, 102.5, 11.2, 11.2, "#221C26", a=0.32)
    b.ellipse(82, 101.5, 10.8, 10.8, "#1E1A24")
    b.ellipse(82, 101.5, 8.2, 8.2, "#363042", a=0.82)
    b.ellipse(82, 101.5, 5.8, 5.8, "#221D2A")
    b.poly([(75, 96.5), (78.5, 93.5), (84.5, 106.0), (81.0, 108.5)], "#FFFFFF", a=0.14)
    b.ellipse(82, 101.5, 3.6, 3.6, "#D25846")
    b.ellipse(82, 101.5, 1.2, 1.2, "#FFF6E4")
    b.beam(92.5, 93.5, 87.0, 104.5, 1.6, "#E8E2D4")
    b.ellipse(92.8, 93.2, 1.9, 1.9, "#C4BAB0")
    b.glow_halo(82, 101.5, 18, "#FFE28E", "#E88E38", 0.30)
    # Compact scalloped cobalt-indigo & warm-cream storefront awning
    b.striped_awning(33, 131, 114.5, 123.0, "#2F4E78", "#FFF3DC", stripes=7, shadow_depth=5.5)
    # Wide showcase window packed with colorful LP album sleeves & twin Edison pendants
    b.cutout_window(42, 127, 45, 31, mullions=True, day_tint="#3B4C62",
                    sill_col="#DFCEB6", frame_col="#222C3C", interior=_vinyl_window_interior)
    b.rect(41, 160, 47, 9, "#24344C", rx=0.8)
    # Deep indigo recessed entrance door with glowing glass pane & brass handle
    b.panel_door(95, 126, 23, 46, "#2E4668", arched=False, transom=True, step_col="#DFCEB6")
    b.brass_sconce(91.5, 127, 3.0)
    b.brass_sconce(121.5, 127, 3.0)
    # Side facade: upper studio window + glowing framed LP poster display box
    b.cutout_window(139, 71, 17, 20, day_tint="#34465A", lintel_col="#6E4A20",
                    sill_col="#BAA892", frame_col="#202630", interior=_vinyl_loft_interior)
    b.rect(136, 108, 22, 28, "#223044", rx=1.4)
    b.rect(138.5, 110.5, 17, 23, "#D25A48", rx=0.8)
    b.ellipse(147, 121.5, 6.2, 6.2, "#1E1A24")
    b.ellipse(147, 121.5, 2.2, 2.2, "#F2CA6E")
    b.ellipse(147, 121.5, 11, 11, grad=rad_grad(147, 121.5, 11, "#FFE498", "#E88E38", 0.34, 0.0), is_lit=True)
    # Street-level wooden LP flip-bin crate on left + sculpted potted olive plant on right
    b.rect(16, 151, 21, 3.0, "#462C1E")
    for idx, sc in enumerate(("#C85648", "#3B6C8A", "#E6B44C", "#5E8C68")):
        b.beam(19.0 + idx * 4.4, 153, 21.0 + idx * 4.4, 145.5, 3.6, sc)
    b.rect(16, 152, 21, 10, "#7C5234", rx=0.8)
    b.rect(16, 152, 21, 1.6, "#9C6E48")
    b.rect(18, 162, 2.0, 10.0, "#4E3422")
    b.rect(33, 162, 2.0, 10.0, "#4E3422")
    b.potted_plant(168, GROUND_Y, pot_w=12.0, pot_h=11.0, pot_col="#A85C46",
                   deep_col="#3A5844", mid_col="#5F8660", lit_col="#9CBC84", seed=33)
    return b.to_dict()


def _palm_fronds(b: BuildingCanvas, cx: float, by: float, scale: float, col: str, is_lit: bool = False) -> None:
    """Graceful arching botanical palm fronds (zero circle blobs!)."""
    s = scale
    b.rect(cx - 1.1 * s, by - 22 * s, 2.2 * s, 22 * s, "#4B3A2C" if not is_lit else "#2E2622", is_lit=is_lit)
    fronds = ((-18, -28, -8, -32), (-14, -18, -6, -24), (18, -28, 8, -32), (14, -18, 6, -24), (0, -34, 2, -26))
    for ex, ey, qx, qy in fronds:
        d = (
            f"M{cx:.1f},{by - 20 * s:.1f}"
            f"Q{cx + qx * s:.1f},{by + qy * s:.1f},{cx + ex * s:.1f},{by + ey * s:.1f}"
            f"Q{cx + qx * s * 0.7:.1f},{by + qy * s + 4.5 * s:.1f},{cx:.1f},{by - 17 * s:.1f}Z"
        )
        b.path(d, col, is_lit=is_lit)


def _greenhouse_dome_rib(b: BuildingCanvas, cx: float, base_y: float, rx_top: float, rx_bot: float, y_top: float, fill: str, is_lit: bool = False) -> None:
    """Curved meridian cast-iron rib tracing the real elliptical dome silhouette."""
    t_mid = 0.45
    mx_l = cx + (rx_top + (rx_bot - rx_top) * 0.76)
    my = y_top + (base_y - y_top) * t_mid
    w = 1.9
    d = (
        f"M{cx + rx_top - w * 0.4:.1f},{y_top:.1f}"
        f"Q{mx_l - w * 0.5:.1f},{my:.1f},{cx + rx_bot - w * 0.5:.1f},{base_y:.1f}"
        f"L{cx + rx_bot + w * 0.5:.1f},{base_y:.1f}"
        f"Q{mx_l + w * 0.5:.1f},{my:.1f},{cx + rx_top + w * 0.4:.1f},{y_top:.1f}Z"
    )
    b.path(d, fill, a=0.92, is_lit=is_lit)


def _greenhouse_win_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    b.pendant_lamp(x + w * 0.30, y + 3.0, 4.4, "#283E3A", is_lit=is_lit)
    pc = "#9E5640" if not is_lit else "#5C362C"
    b.poly([(x + w * 0.5 - 3.6, y + h - 0.5), (x + w * 0.5 + 3.6, y + h - 0.5), (x + w * 0.5 + 4.4, y + h - 7.5), (x + w * 0.5 - 4.4, y + h - 7.5)], pc, is_lit=is_lit)
    fc = "#4E7E58" if not is_lit else "#284434"
    b.path(scallop_path(x + w * 0.5, y + h - 11.2, 13, 9.5, lobes=4, seed=int(x), flat_bottom=True), fc, is_lit=is_lit)


def _greenhouse_conservatory() -> dict[str, Any]:
    b = BuildingCanvas("greenhouse_conservatory", "Greenhouse", "common", ["rural", "suburban"], "global", "park")
    # Victorian stepped cupola lantern crown & antique brass finial
    b.rect(86, 38, 28, 12, "#B8DCD6", rx=1.2)
    b.rect(87, 39, 26, 10, "#FFEFA8", a=0.72, rx=1.0, is_lit=True)
    for lx in (93, 100, 107):
        b.rect(lx - 0.8, 38, 1.6, 12, "#385E58")
        b.rect(lx - 0.8, 38, 1.6, 12, "#2D4A46", is_lit=True)
    b.poly([(82, 39), (100, 29), (100, 39)], "#5C9088")
    b.poly([(100, 29), (118, 39), (100, 39)], "#3C645E")
    b.rect(99.0, 21, 2.0, 9.0, "#D4AE5E")
    b.ellipse(100, 20.2, 2.0, 2.0, "#EBD084")
    # Curved glass conservatory dome shell (soft sea-glass day / magical lantern night)
    dome_d = "M40,104C40,68,66,47,100,47C134,47,160,68,160,104Z"
    b.path(dome_d, grad=lin_grad(42, 47, 158, 104, "#CBE6E0", "#5C8E88"))
    b.path(dome_d, grad=rad_grad(100, 86, 62, "#FFF2BE", "#D89444", 0.78, 0.42), is_lit=True)
    b.glow_halo(100, 78, 56, "#FFE6A2", "#D89844", 0.28)
    # Lush botanical palms & fern mounds visible BEHIND curved glass in BOTH day & night!
    for is_l in (False, True):
        pal_c = "#2B4A38" if is_l else "#487454"
        pal_hi = "#3D6248" if is_l else "#6A9868"
        b.foliage(68, 96, 18, 14, "#243D30" if is_l else "#355840", pal_c, pal_hi, seed=41)
        b.foliage(132, 97, 16, 13, "#22382C" if is_l else "#31523C", pal_c, pal_hi, seed=44)
        _palm_fronds(b, 94, 104, 1.12, "#233C2E" if is_l else "#3A6446", is_lit=is_l)
        _palm_fronds(b, 72, 105, 0.78, "#2A4636" if is_l else "#4A7856", is_lit=is_l)
        _palm_fronds(b, 121, 105, 0.80, "#2A4636" if is_l else "#4A7856", is_lit=is_l)
    # Diagonal pearlescent glass sheen sweeps (tucked cleanly inside dome curve!)
    b.poly([(72, 54), (82, 52), (56, 103), (45, 103)], "#FFFFFF", a=0.25)
    b.poly([(114, 52), (121, 54), (108, 103), (102, 103)], "#FFFFFF", a=0.14)
    # True curved meridian cast-iron ribs & horizontal purlin rings (both day & night!)
    for is_l in (False, True):
        rc = "#2E4E48" if is_l else "#3C645E"
        for rt, rb in ((-12, -46), (-6, -24), (0, 0), (6, 24), (12, 46)):
            _greenhouse_dome_rib(b, 100, 104, rt, rb, 48.0, rc, is_lit=is_l)
        # Curved horizontal transom purlin bars
        b.path("M52,73Q100,68,148,73L149,75.2Q100,70.2,51,75.2Z", rc, a=0.82, is_lit=is_l)
        b.path("M42,88Q100,84,158,88L158.6,90.2Q100,86.2,41.4,90.2Z", rc, a=0.78, is_lit=is_l)
    # Subtle wrought-iron base cresting along dome ring
    b.rect(40, 101.5, 120, 2.5, "#32544E")
    # Warm limestone masonry base with shaded return wall & verdigris cornice dentils
    b.two_plane_wall(36, 104, 92, 34, GROUND_Y - 104, "#E4D7C4", texture="stone", seed=3)
    b.cornice_dentils(33, 101, 132, 6.2, "#46706A", "#86B4AC", "#2A1E24", step=6.5, side_split_x=128)
    # Flanking arched botanical windows with interior potted ferns & crisp verdigris mullions
    b.cutout_window(45, 114, 24, 38, arched=True, day_tint="#527874", lintel_col="#46706A",
                    sill_col="#DFD2BE", frame_col="#2E4E4A", interior=_greenhouse_win_interior)
    b.cutout_window(102, 114, 20, 38, arched=True, day_tint="#527874", lintel_col="#46706A",
                    sill_col="#DFD2BE", frame_col="#2E4E4A", interior=_greenhouse_win_interior)
    # Grand arched verdigris double conservatory door with glowing glass & fanlight
    b.arch(72.5, 114.5, 25.0, 57.5, "#2F4E4A")
    b.arch(74.5, 116.5, 21.0, 55.5, "#46706A")
    b.arch(76.5, 119.5, 17.0, 34.0, grad=lin_grad(76, 119, 76, 153, "#78AAA4", "#4D7C78"))
    b.arch(76.5, 119.5, 17.0, 34.0, grad=lin_grad(76, 119, 76, 153, "#FFF2C0", "#E49A42"), a=0.90, is_lit=True)
    for is_l in (False, True):
        b.rect(84.3, 119.5, 1.4, 34.0, "#2E4E4A", is_lit=is_l)
        b.rect(76.5, 134.0, 17.0, 1.3, "#2E4E4A", is_lit=is_l)
    b.rect(78, 155.5, 14, 9.5, "#345652", rx=0.8)
    b.ellipse(88.2, 149.0, 1.2, 1.2, "#E4BE66")
    b.rect(70, 168.5, 30, 3.5, "#D8CBB6", rx=0.6)
    # Shaded right facade arched conservatory window
    b.cutout_window(136, 116, 19, 34, arched=True, day_tint="#446866", lintel_col="#345652",
                    sill_col="#B8AA98", frame_col="#26423E", interior=_greenhouse_win_interior)
    # Flanking sculpted terracotta urns & copper watering can beside left urn
    b.potted_plant(28, GROUND_Y, pot_w=12.0, pot_h=12.5, pot_col="#BA664A",
                   deep_col="#355840", mid_col="#5B8A58", lit_col="#9EC482", blossom="#F4B2A4", seed=46)
    b.potted_plant(168, GROUND_Y, pot_w=12.0, pot_h=12.5, pot_col="#B05E44",
                   deep_col="#31523C", mid_col="#537E52", lit_col="#92B87A", seed=49)
    # Tiny copper watering can with curved handle
    b.ellipse(13.2, 167.8, 2.2, 2.8, "#9E6230")
    b.ellipse(13.6, 167.8, 1.1, 1.7, "#3E2E28", a=0.65)
    b.rect(14, 164.5, 7.0, 7.5, "#C88248", rx=1.2)
    b.beam(20.5, 169.5, 25.5, 164.0, 1.4, "#B87238")
    b.ellipse(17.5, 164.5, 3.4, 2.2, "#382824", a=0.28)
    return b.to_dict()


def _bodega_window_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    """Edison pendants + stocked corner-store shelves sized strictly to window width."""
    if w >= 32:
        b.pendant_lamp(x + w * 0.25, y + 1.5, 4.2, "#242A36", is_lit=is_lit)
        b.pendant_lamp(x + w * 0.75, y + 1.5, 4.2, "#242A36", is_lit=is_lit)
    else:
        b.pendant_lamp(x + w * 0.30, y + 1.5, 4.0, "#242A36", is_lit=is_lit)
    cols = ("#D25444", "#E6B44C", "#4E8C62", "#4E78A4", "#C87A48")
    dark_cols = ("#84322A", "#9E782C", "#2F583E", "#2E4A68", "#7E482A")
    count = max(2, min(5, int((w - 5.0) // 7.2)))
    step = (w - 6.4) / count
    for r_i, sy in enumerate((y + h * 0.56, y + h * 0.80)):
        b.rect(x + 2.0, sy, w - 4.0, 1.8, "#5A3A28", is_lit=is_lit)
        for i in range(count):
            bx = x + 3.2 + i * step
            bh = 5.0 + (i + r_i) % 2 * 1.8
            b.rect(bx, sy - bh, min(5.2, step - 1.4), bh, dark_cols[i % 5] if is_lit else cols[i % 5], rx=0.6, is_lit=is_lit)


def _mini_water_tower(b: BuildingCanvas, cx: float, roof_y: float, s: float = 1.0) -> None:
    """Compact Williamsburg-style cedar-stave rooftop water tank on X-braced steel legs."""
    b.beam(cx - 7.5 * s, roof_y, cx - 5.2 * s, roof_y - 12 * s, 1.4 * s, "#3A3038")
    b.beam(cx + 7.5 * s, roof_y, cx + 5.2 * s, roof_y - 12 * s, 1.4 * s, "#3A3038")
    b.beam(cx - 6.0 * s, roof_y - 3 * s, cx + 5.8 * s, roof_y - 10 * s, 0.9 * s, "#4E404A")
    b.beam(cx + 6.0 * s, roof_y - 3 * s, cx - 5.8 * s, roof_y - 10 * s, 0.9 * s, "#4E404A")
    b.rect(cx - 8.2 * s, roof_y - 13.5 * s, 16.4 * s, 2.0 * s, "#46383E")
    b.rect(cx - 7.6 * s, roof_y - 28 * s, 15.2 * s, 14.5 * s,
           grad=lin_grad(cx - 7.6 * s, roof_y - 28 * s, cx + 7.6 * s, roof_y - 28 * s, "#C4946A", "#6A4634"))
    for hy in (25.0, 20.5, 16.0):
        b.rect(cx - 7.8 * s, roof_y - hy * s, 15.6 * s, 1.0 * s, "#382D34", a=0.88)
    b.poly([(cx - 9.6 * s, roof_y - 28 * s), (cx, roof_y - 37 * s), (cx + 9.6 * s, roof_y - 28 * s)], "#4A404B")
    b.poly([(cx - 9.6 * s, roof_y - 28 * s), (cx, roof_y - 37 * s), (cx - 1.2 * s, roof_y - 28 * s)], "#82727C")
    b.rect(cx - 0.6 * s, roof_y - 40.5 * s, 1.2 * s, 4.0 * s, "#3A3038")


def _corner_bodega() -> dict[str, Any]:
    b = BuildingCanvas("corner_bodega", "Bodega", "common", ["urban"], "global", "market_bazaar")
    # Rooftop compact NYC cedar water tower & vent stack
    _mini_water_tower(b, 140, 50, 0.92)
    b.rect(48, 40, 4.5, 11, "#4E4652")
    b.rect(46, 38, 8.5, 2.4, "#6E6470", rx=0.6)
    # Warm sandstone-brick corner building with shaded return wall
    b.two_plane_wall(34, 54, 96, 38, GROUND_Y - 54, "#D8BA9E", texture="brick", seed=12)
    # Heavy heritage cornice with rhythmic dentils & cast facade drop shadow
    b.cornice_dentils(31, 49, 140, 6.8, "#7C4C42", lit("#C48A74"), "#2A1822", step=6.5, side_split_x=130)
    # Rusted copper downspout on corner seam
    b.rect(128.5, 57, 2.4, 110, "#4E4846")
    b.rect(128.5, 57, 0.9, 110, "#827A76", a=0.62)
    # Upper tenement apartment windows with louvered slate-blue shutters & Edison pendants
    for idx, wx in enumerate((46, 74, 102)):
        b.cutout_window(wx, 65, 16, 22, shutters="#3A5B7E", day_tint="#44586E",
                        lintel_col="#9C7A68", sill_col="#E4D4BE", frame_col="#2C262E",
                        flowerbox=(idx == 2),
                        interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 1.5, 3.8, "#2C242C", il))
    # Compact Williamsburg wrought-iron fire escape balcony spanning left two windows
    b.rect(42, 88, 52, 2.8, "#341C24", a=0.30)  # cast shadow
    b.rect(41, 86, 52, 2.2, "#2A2430")
    b.rect(41, 79, 52, 1.3, "#2A2430")
    for fx in range(44, 92, 6):
        b.rect(fx, 79, 1.1, 7.2, "#2A2430")
    b.beam(86, 88, 69, 95.8, 1.6, "#2A2430")
    # Vintage cobalt & amber bodega fascia signboard above awning
    b.rect(36, 96, 92, 11.5, "#1E2A3C", rx=1.4)
    b.rect(38, 97.6, 88, 8.2, "#2B4C78", rx=0.8)
    b.rect(38, 97.6, 88, 1.0, "#F0C458", a=0.88)
    for gx, gw in ((46, 12), (61, 8), (72, 14), (89, 10), (102, 14)):
        b.rect(gx, 100.8, gw, 2.4, "#F6D068", rx=0.6, a=0.90)
        b.rect(gx, 100.8, gw, 2.4, "#FFF2C0", rx=0.6, a=0.92, is_lit=True)
    b.glow_halo(82, 102, 22, "#FFE088", "#E88E38", 0.28)
    # Scalloped cobalt-blue & warm-cream striped storefront awning
    b.striped_awning(29, 134, 107, 120, "#2E5688", "#FFF5E4", stripes=7, shadow_depth=6.5)
    # Wide deli showcase window stocked with grocery shelves & twin Edison pendants
    b.cutout_window(41, 125, 42, 31, day_tint="#405468", sill_col="#DECDB6",
                    frame_col="#23344A", interior=_bodega_window_interior)
    # Recessed cobalt bodega door with glowing glass pane & brass handle
    b.panel_door(92, 124, 24, 48, "#2A4D78", arched=False, transom=True, step_col="#DECDB6")
    b.brass_sconce(87.5, 124, 3.0)
    b.brass_sconce(120.5, 124, 3.0)
    # Shaded side facade: upper apartment window + lower glowing deli side window
    b.cutout_window(140, 66, 16, 21, day_tint="#34465A", lintel_col="#7C5E4E",
                    sill_col="#BAA896", frame_col="#242028",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 1.5, 3.8, "#242028", il))
    b.cutout_window(139, 118, 20, 28, day_tint="#384A5E", lintel_col="#7C5E4E",
                    sill_col="#BAA896", frame_col="#222E3E", interior=_bodega_window_interior)
    # Stepped wooden slat produce crates overflowing with oranges, apples & leafy greens
    crate_data = (
        (26, "#E67244", "#F6A472"),
        (46, "#F0B83C", "#FCE08A"),
        (66, "#629852", "#9CC882"),
    )
    for bx, fc, hi in crate_data:
        for ox, oy in ((4.2, 154.5), (9.0, 153.0), (13.8, 154.5)):
            b.ellipse(bx + ox, oy, 3.8, 3.3, fc)
            b.ellipse(bx + ox - 1.0, oy - 1.1, 1.2, 1.0, hi, a=0.72)
        b.rect(bx, 155.5, 18.0, 16.5, "#7C5236", rx=0.8)
        for sy_c in (159.5, 164.0, 168.5):
            b.rect(bx + 1.0, sy_c, 16.0, 1.1, "#4A2E1E", a=0.65)
        b.rect(bx + 10.5, 157.0, 5.2, 3.6, "#FAF2E2", rx=0.4)
    # Bright bodega flower bucket on right corner
    b.poly([(140, GROUND_Y), (152, GROUND_Y), (154, 159), (138, 159)], "#2E4E6E")
    b.foliage(146, 154, 9.5, 8.0, "#3A5E3E", "#628E56", "#A4C67E", blossom="#F4C848", seed=54)
    return b.to_dict()


def _ceramic_vessel(b: BuildingCanvas, cx: float, by: float, w: float, h: float, col: str, is_lit: bool = False) -> None:
    """Sculpted glazed vase/amphora silhouette (body + tapered neck + flared rim)."""
    b.ellipse(cx, by - h * 0.40, w * 0.50, h * 0.42, col, is_lit=is_lit)
    b.rect(cx - w * 0.22, by - h, w * 0.44, h * 0.42, col, rx=0.5, is_lit=is_lit)
    b.rect(cx - w * 0.32, by - h - 1.2, w * 0.64, 1.8, lit(col, 0.20) if not is_lit else col, rx=0.6, is_lit=is_lit)


def _pottery_window_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    b.pendant_lamp(x + w * 0.26, y + 2.5, 5.2, "#382620", is_lit=is_lit)
    b.pendant_lamp(x + w * 0.74, y + 2.5, 5.2, "#382620", is_lit=is_lit)
    sy1, sy2 = y + h * 0.62, y + h * 0.90
    b.rect(x + 2.0, sy1, w - 4.0, 2.0, "#5C3A28", is_lit=is_lit)
    b.rect(x + 2.0, sy2, w - 4.0, 2.2, "#4C2E20", is_lit=is_lit)
    # Upper shelf vessels cleanly flanking center vertical mullion
    c_set = ("#C45E48", "#568A82", "#D8A44C") if not is_lit else ("#7A3A2C", "#365652", "#8E682C")
    _ceramic_vessel(b, x + w * 0.19, sy1, 6.8, 8.6, c_set[0], is_lit=is_lit)
    _ceramic_vessel(b, x + w * 0.37, sy1, 6.0, 10.6, c_set[1], is_lit=is_lit)
    _ceramic_vessel(b, x + w * 0.67, sy1, 7.2, 8.4, c_set[2], is_lit=is_lit)
    _ceramic_vessel(b, x + w * 0.84, sy1, 6.6, 6.8, c_set[0], is_lit=is_lit)
    # Lower shelf bowls & tall pitcher
    _ceramic_vessel(b, x + w * 0.28, sy2, 8.4, 8.0, c_set[1], is_lit=is_lit)
    _ceramic_vessel(b, x + w * 0.72, sy2, 9.2, 6.2, c_set[0], is_lit=is_lit)


def _artisan_pottery_studio() -> dict[str, Any]:
    b = BuildingCanvas("artisan_pottery_studio", "Pottery Studio", "common", ["rural", "suburban"], "global", "office")
    # Tall brick kiln chimney with clay flue pot & curling smoke
    b.roof_chimney(132, 30, 13.0, 32.0, "#B05E46", with_steam=True)
    # Warm terracotta-tiled pitched gable roof with ridge beam & shaded right slope
    b.poly([(86, 44), (156, 44), (172, 76), (132, 76)], grad=lin_grad(86, 44, 172, 76, "#9A5240", "#68362C"))
    b.tile_roof_courses(86, 156, 44, 132, 172, 76, "#7A3E32", rows=3)
    b.poly([(28, 76), (86, 42), (138, 76), (128, 76), (86, 50), (38, 76)], "#B85E46")
    b.poly([(36, 76), (86, 48), (130, 76)], "#EAD8BF")
    # Sun-baked stucco walls with shaded return wall & stone foundation plinth (drawn before eaves & plaque!)
    b.two_plane_wall(36, 76, 94, 38, GROUND_Y - 76, "#F0DEC6", texture="plaster", seed=14)
    b.eaves_shadow(36, 76, 132, 7)
    # Timber tie-beam & exposed rafter tails anchoring gable cleanly to stucco wall
    b.rect(34, 75.0, 96, 3.0, "#6E4632", rx=0.5)
    for rx in range(40, 128, 12):
        b.rect(rx, 77.6, 3.2, 3.6, "#543424", rx=0.4)
    # Hand-painted terracotta & cream studio fascia plaque above arched window
    b.rect(48, 84, 70, 9.8, "#5A3628", rx=1.4)
    b.rect(50, 85.4, 66, 7.0, "#8C4A38", rx=0.8)
    for gx, gw in ((56, 12), (71, 8), (82, 14), (99, 10)):
        b.rect(gx, 87.9, gw, 2.0, "#F6E2BE", rx=0.5, a=0.88)
        b.rect(gx, 87.9, gw, 2.0, "#FFF2C0", rx=0.5, a=0.90, is_lit=True)
    # Circular attic oculus window in front gable glowing softly at night
    b.ellipse(84, 64, 8.8, 8.8, "#6E4632")
    b.ellipse(84, 64, 6.8, 6.8, "#4A5E70")
    b.ellipse(84, 64, 6.8, 6.8, grad=rad_grad(84, 64, 7.0, "#FFF4C0", "#E89C42", 0.94, 0.72), is_lit=True)
    for is_l in (False, True):
        b.rect(83.3, 57.2, 1.4, 13.6, "#3C261E", is_lit=is_l)
        b.rect(77.2, 63.3, 13.6, 1.4, "#3C261E", is_lit=is_l)
    # Wrought-iron hanging amphora sign on LEFT wall
    b.rect(18.5, 92, 17.5, 1.8, "#362824")
    b.beam(29.0, 93.0, 35.8, 99.5, 1.3, "#362824")
    b.ellipse(23.0, 102.0, 6.2, 6.8, "#4A2E26")
    b.ellipse(23.0, 102.0, 4.8, 5.4, "#F2DFC2")
    _ceramic_vessel(b, 23.0, 105.6, 5.2, 6.8, "#C25E46", is_lit=False)
    # Wide arched workshop window lined with sculpted ceramics & Edison pendants
    b.cutout_window(44, 100, 50, 42, arched=True, day_tint="#445668",
                    lintel_col="#8C543E", sill_col="#DFCEB6", frame_col="#3B2820",
                    interior=_pottery_window_interior)
    # Wooden outdoor drying bench with curing terracotta & celadon pots
    b.rect(44, 155, 48, 3.2, "#7C5236", rx=0.6)
    b.rect(47, 158.2, 3.0, 13.8, "#5A3826")
    b.rect(86, 158.2, 3.0, 13.8, "#5A3826")
    _ceramic_vessel(b, 54, 155, 7.6, 7.8, "#C46246")
    _ceramic_vessel(b, 68, 155, 6.4, 9.6, "#5C8E84")
    _ceramic_vessel(b, 82, 155, 8.2, 6.2, "#D8A450")
    # Recessed walnut arched studio door with glowing fanlight
    b.panel_door(101, 120, 22, 52, "#744734", arched=True, transom=True, step_col="#DFCEB6")
    b.brass_sconce(97.5, 118, 3.2)
    # Shaded right facade: upper kiln-loft shuttered window + arched lower ceramic window
    b.cutout_window(140, 82, 16, 18, day_tint="#3A4E62", lintel_col="#6E4434",
                    sill_col="#BFAEA0", frame_col="#302220", shutters="#5C7E76",
                    interior=lambda c, x, y, w, h, il: c.pendant_lamp(x + w * 0.30, y + 1.5, 3.8, "#2C201C", il))
    b.cutout_window(138, 112, 20, 28, arched=True, day_tint="#3C4E62", lintel_col="#7A4C3C",
                    sill_col="#BFAEA0", frame_col="#302220",
                    interior=lambda c, x, y, w, h, il: (
                        c.pendant_lamp(x + w * 0.30, y + 3.0, 4.4, "#2C201C", il),
                        c.rect(x + 2, y + h - 4, w - 4, 2.0, "#503224", is_lit=il),
                        _ceramic_vessel(c, x + w * 0.62, y + h - 4, 6.6, 7.8, "#3B645E" if il else "#5C8E84", is_lit=il),
                    ))
    # Left Mediterranean olive bush & right cobalt glazed ceramic planter
    b.foliage(26, 158, 14, 14, "#3A5A42", "#628E5C", "#9EC080", blossom="#F4D898", seed=63)
    b.potted_plant(168, GROUND_Y, pot_w=12.5, pot_h=12.0, pot_col="#3C648E",
                   deep_col="#385842", mid_col="#608E5C", lit_col="#9EC282", blossom="#EE9692", seed=67)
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
