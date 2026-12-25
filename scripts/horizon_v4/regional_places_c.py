"""Regional Places Wave 4b (#22–#24) — lineless gouache vernacular architecture."""

from __future__ import annotations

import math
from typing import Any

from .builder import BuildingCanvas, GROUND_Y, lin_grad, rad_grad, shade

def _seoul_hanok_pavilion() -> dict[str, Any]:
    b = BuildingCanvas("seoul_hanok_pavilion", "Seoul Hanok", "regional", ["suburban", "rural"], "KR", "library")
    # Sweeping upturned giwa charcoal-slate tiled roof (paljak silhouette)
    b.path(
        "M10,85Q35,69,52,46L148,46Q165,69,190,85Q152,79,100,79Q48,79,10,85Z",
        grad=lin_grad(10, 44, 190, 85, "#5A6578", "#2B313F"),
    )
    # Sculpted curved main yongmaru ridge beam with traditional white lime-plaster end finials
    b.path("M50,45Q100,41,150,45L148,51Q100,47,52,51Z", "#78849A")
    b.path("M50,45Q100,42,150,45L150,46.6Q100,43.6,50,46.6Z", "#EAE4D8")
    b.rect(47.2, 42.6, 5.2, 6.2, "#ECE6DA", rx=1.2)
    b.rect(147.6, 42.6, 5.2, 6.2, "#ECE6DA", rx=1.2)
    # Graceful fluted sukiwa tile ridges following roof fan
    for i in range(11):
        t = i / 10.0
        tx = 54 + t * 92
        bx = 24 + t * 152
        ey = 78.6 - math.sin(t * math.pi) * 2.2
        b.beam(tx, 50.6, bx, ey, 1.8, "#252B36", a=0.52)
        b.beam(tx + 1.4, 50.6, bx + 1.6, ey, 1.0, "#8B96AC", a=0.22)
    # Subtle pale circular eave-end medallions (sumaksae) cleanly along bottom tile edge
    for i in range(11):
        t = i / 10.0
        bx = 24 + t * 152
        by = 78.4 - math.sin(t * math.pi) * 2.2
        b.ellipse(bx, by, 2.0, 1.4, "#747F94")
        b.ellipse(bx, by, 0.8, 0.6, "#282F3D")
    # Warm timber fascia & subtle celadon/vermilion dancheong eave trim
    b.rect(32, 79.4, 136, 4.6, "#5C3D28")
    b.rect(34, 83.2, 132, 1.8, "#3B7A6E")
    b.rect(34, 85.0, 132, 1.1, "#B64B3C")
    # Exposed round cedar seokkarae rafter tails beneath the eaves
    for rx in range(36, 166, 6):
        b.ellipse(rx, 80.6, 1.6, 1.6, "#8D5E3C")
        b.ellipse(rx, 80.6, 0.7, 0.7, "#E8C69C", a=0.45)
    # Weathered lime-plaster core wall + shaded return side wall
    b.two_plane_wall(42, 85, 88, 28, GROUND_Y - 85, "#F2EAE0", texture="plaster", plinth=False, seed=32)
    b.eaves_shadow(40, 85, 120, 8)
    # Decorative grey-brick lower wall skirt & dressed granite gidan foundation plinth
    b.rect(42, 146, 88, 12, "#8A827C")
    for bx in range(44, 128, 8):
        b.rect(bx, 148, 6.4, 3.0, "#A0968E", rx=0.4)
        b.rect(bx + 2.0, 152.6, 6.0, 3.0, "#756D68", rx=0.4)
    b.rect(34, 158, 102, 14, "#B8B0A4", rx=0.6)
    b.rect(136, 158, 26, 14, shade("#948C82", 0.28), rx=0.6)
    for gx in (42, 66, 90, 114):
        b.rect(gx, 159.6, 18, 10.6, "#C8C0B4", a=0.52, rx=0.6)
    b.rect(33, 157, 130, 2.2, "#EAE2D6", a=0.72)
    # Warm honey-pine cylindrical columns (gidung) seated on carved granite base stones
    for cx in (42, 70, 100, 128, 156):
        b.rect(cx - 2.6, 85, 5.2, 66, grad=lin_grad(cx - 2.6, 85, cx + 2.6, 85, "#BA8254", "#7C5232"))
        b.rect(cx - 3.6, 150, 7.2, 3.0, "#D4CCC0", rx=0.6)
    # Three backlit changhoji / hanji lattice sliding doors (razor-sharp kkotsal grid in Blue Hour!)
    for idx, dx in enumerate((48, 76, 104)):
        b.rect(dx - 1.2, 97.6, 22.4, 48.6, "#5C3D28", rx=0.8)
        b.rect(dx, 99, 20, 37.4, "#FBF2DC", rx=0.6)
        b.glow_halo(dx + 10, 118, 19, "#FFD888", "#E88E38", 0.36)
        b.rect(dx, 99, 20, 37.4, grad=lin_grad(dx, 99, dx, 136.4, "#FFF4C4", "#EA9B42"), a=0.88, rx=0.6, is_lit=True)
        # Subtle low tea table (soban) silhouette inside center bay on Blue Hour
        if idx == 1:
            b.rect(dx + 4.0, 127.0, 12.0, 2.0, "#784C2C", a=0.52, is_lit=True)
            b.rect(dx + 5.6, 129.0, 1.4, 6.2, "#784C2C", a=0.50, is_lit=True)
            b.rect(dx + 13.0, 129.0, 1.4, 6.2, "#784C2C", a=0.50, is_lit=True)
            b.ellipse(dx + 10.0, 125.4, 2.0, 1.6, "#663E26", a=0.52, is_lit=True)
        # Crisp geometric hanji wooden lattice bars redrawn on both base & Blue Hour
        for is_l in (False, True):
            for vx in (dx + 6.4, dx + 13.2):
                b.rect(vx, 99, 1.0, 37.4, "#6B472E", a=0.82, is_lit=is_l)
            for hy in (108, 117.5, 127):
                b.rect(dx, hy, 20, 1.0, "#6B472E", a=0.82, is_lit=is_l)
            # Lower solid cedar kick panel (kept opaque on Blue Hour too!)
            b.rect(dx, 136.4, 20, 8.6, "#885B3A" if not is_l else "#6A462B", is_lit=is_l)
            b.rect(dx + 1.4, 138.0, 17.2, 5.4, "#744C2F" if not is_l else "#583923", rx=0.4, is_lit=is_l)
    # Recessed hanji upper transom vent on shaded side return wall
    b.rect(136, 99, 14, 18, "#543828", rx=0.6)
    b.rect(137.4, 100.4, 11.2, 15.2, "#EDE2CE")
    b.rect(137.4, 100.4, 11.2, 15.2, "#F6CA7E", a=0.62, is_lit=True)
    for is_l in (False, True):
        b.rect(142.5, 100.4, 1.0, 15.2, "#5E3D28", is_lit=is_l)
        b.rect(137.4, 107.6, 11.2, 1.0, "#5E3D28", is_lit=is_l)
    # Raised honey-pine daecheong wooden veranda (maru) & carved stepping stones
    b.rect(34, 146, 100, 5.6, "#BC895C", rx=0.8)
    b.rect(34, 146, 100, 1.2, "#ECCAA2", a=0.65)
    b.rect(36, 151.6, 96, 2.8, "#5C3C26", a=0.38)
    b.rect(74, 160, 22, 4.2, "#D8D0C4", rx=0.8)
    b.rect(70, 164.6, 30, 5.6, "#CCC4B6", rx=0.8)
    # Traditional glowing silk cheongsachorong lantern hanging cleanly in left-eave bay
    lx = 58
    b.glow_halo(lx, 96, 15, "#FFD888", "#E87042", 0.48)
    b.rect(lx - 0.6, 85.0, 1.2, 4.2, "#2C2224")
    b.rect(lx - 3.4, 89.0, 6.8, 1.8, "#2C2224", rx=0.5)
    b.rect(lx - 3.0, 90.8, 6.0, 5.2, "#C63E3A")
    b.rect(lx - 3.0, 96.0, 6.0, 5.2, "#2C4C78")
    b.rect(lx - 3.0, 90.8, 6.0, 10.4, grad=rad_grad(lx, 96.0, 7.2, "#FFF4C4", "#EC7C44", 0.62, 0.16), is_lit=True)
    b.rect(lx - 3.4, 101.2, 6.8, 1.8, "#2C2224", rx=0.5)
    b.poly([(lx - 1.0, 103.0), (lx + 1.0, 103.0), (lx + 1.8, 106.8), (lx - 1.8, 106.8)], "#B83634")
    # Pair of glossy brown-glazed onggi ceramic crock jars on terrace right side
    for ox, ow, oh in ((144, 11, 13), (154, 8.5, 10)):
        b.ellipse(ox, GROUND_Y - oh * 0.45, ow * 0.5, oh * 0.52, grad=lin_grad(ox - ow * 0.5, GROUND_Y - oh, ox + ow * 0.5, GROUND_Y, "#6B3C2A", "#321A14"))
        b.ellipse(ox - ow * 0.18, GROUND_Y - oh * 0.55, ow * 0.12, oh * 0.24, "#C48A68", a=0.35)
        b.rect(ox - ow * 0.42, GROUND_Y - oh - 0.8, ow * 0.84, 2.4, "#4A281D", rx=0.6)
    # Blooming Korean plum-blossom (maehwa) shrub & twisted dark trunk beside left corner
    b.rect(24.6, 152, 3.0, 20, "#4B362C")
    b.foliage(26, 149, 14, 13, "#34523A", "#567E52", "#90B478", blossom="#F6C8D6", seed=32)
    return b.to_dict()


def _yali_interior(b: BuildingCanvas, x: float, y: float, w: float, h: float, is_lit: bool) -> None:
    if is_lit:
        b.pendant_lamp(x + w * 0.5, y + 3.0, h * 0.22, "#362220", is_lit=True)
        b.poly([(x + 0.8, y + 3.0), (x + w * 0.28, y + 3.0), (x + w * 0.16, y + h * 0.90), (x + 0.8, y + h * 0.90)], "#6E2F34", a=0.58, is_lit=True)
        b.poly([(x + w - 0.8, y + 3.0), (x + w * 0.72, y + 3.0), (x + w * 0.84, y + h * 0.90), (x + w - 0.8, y + h * 0.90)], "#6E2F34", a=0.58, is_lit=True)
    # Ottoman sash cross-bars & cream diamond upper kafes lattice
    b.rect(x + 0.6, y + h * 0.44, w - 1.2, 1.3, "#F2EDE0", a=0.90, is_lit=is_lit)
    b.rect(x + w * 0.5 - 0.5, y + 1.0, 1.0, h - 1.6, "#F2EDE0", a=0.88, is_lit=is_lit)
    b.beam(x + 1.4, y + h * 0.42, x + w * 0.5, y + 1.6, 0.8, "#F2EDE0", a=0.72, is_lit=is_lit)
    b.beam(x + w - 1.4, y + h * 0.42, x + w * 0.5, y + 1.6, 0.8, "#F2EDE0", a=0.72, is_lit=is_lit)


def _istanbul_wooden_yali() -> dict[str, Any]:
    b = BuildingCanvas("istanbul_wooden_yali", "Bosphorus Yali", "regional", ["urban", "suburban"], "TR", "home")
    # Slim Ottoman brick chimney peeking over hipped roof
    b.roof_chimney(124, 24, 10, 18, "#9E5442", with_steam=True)
    # Shimmering Bosphorus turquoise water band + horizontal wave gleams
    b.water_pool(100, 166, 86, 10, "#3E8E9E")
    # Golden Blue-Hour lantern/window ripples dancing across Bosphorus water
    for rx, rw in ((46, 14), (74, 18), (104, 16), (132, 12)):
        b.rect(rx, 163.5, rw, 1.6, "#FFD888", a=0.42, rx=0.8, is_lit=True)
        b.rect(rx + 2, 167.2, rw * 0.65, 1.3, "#FFCA72", a=0.30, rx=0.6, is_lit=True)
    # Dressed marble waterfront quay (rihtim) behind water edge
    b.rect(28, 152, 106, 10, "#DFD8CA", rx=0.6)
    b.rect(134, 152, 34, 10, "#A9A198", rx=0.6)
    b.rect(27, 151, 142, 2.2, "#F6F2E8", a=0.80)
    # Lower pistachio-sage Ottoman timber clapboard wall
    b.two_plane_wall(36, 98, 94, 34, 54, "#B8CCB0", texture="wood", plinth=False, seed=34)
    # Cream horizontal clapboard siding seams & carved corner pilasters
    for sy in range(106, 150, 7):
        b.rect(36, sy, 94, 0.8, "#6E8268", a=0.22)
    b.rect(35, 98, 4.4, 54, "#F2EDE0")
    b.rect(126, 98, 4.4, 54, "#E2DCce")
    # Arched waterside kayikhane boathouse door (right front bay)
    b.arch(100, 114, 22, 38, "#F2EDE0")
    b.arch(102.2, 116.2, 17.6, 35.8, "#5A382C")
    b.rect(110.4, 118, 1.2, 34, "#3A221A")
    for hy in (126, 140):
        b.rect(102.2, hy, 5.2, 1.2, "#2C1E1B")
        b.rect(114.6, hy, 5.2, 1.2, "#2C1E1B")
    # Lower arched Ottoman windows (left & center bays)
    for wx in (46, 72):
        b.cutout_window(
            wx, 112, 20, 27, arched=True, mullions=False, day_tint="#3E5868",
            lintel_col="#F2EDE0", sill_col="#F2EDE0", frame_col="#F2EDE0",
            interior=_yali_interior,
        )
    # Brass waterfront sconce beside boathouse door
    b.brass_sconce(97, 121, 3.3)
    # Deep shadow cast underneath cantilevered upper cumba floor
    b.eaves_shadow(28, 98, 144, 8)
    # Sculpted curved Ottoman S-scroll brackets (elibogrunde) supporting cumba overhang
    for bx in (34, 64, 94, 123):
        b.path(
            f"M{bx:.1f},98.0L{bx + 6.4:.1f},98.0L{bx + 6.4:.1f},111.0"
            f"Q{bx + 5.6:.1f},106.0,{bx + 2.0:.1f},103.6Q{bx:.1f},101.6,{bx:.1f},98.0Z",
            "#EAE2D2",
        )
    # Right side return scroll brace supporting upper overhang
    b.path("M164,98L170,98L164,113Z", shade("#A6B49E", 0.30))
    # Cantilevered upper cumba floor projecting wider in pistachio-sage clapboard
    b.two_plane_wall(28, 52, 108, 36, 46, "#C8D8BC", texture="wood", plinth=False, seed=36)
    for sy in range(60, 96, 7):
        b.rect(28, sy, 108, 0.8, "#72866C", a=0.22)
    # Crisp cream trim molding & pilasters framing cumba bay
    b.rect(27, 95.8, 146, 3.2, "#F2EDE0", rx=0.6)
    b.rect(27, 52, 4.2, 46, "#F4EFE4")
    b.rect(132, 52, 4.2, 46, "#E2DCCE")
    # Tall arched upper Ottoman windows with delicate cream kafes diamond grilles
    for wx in (38, 63, 88, 112):
        b.cutout_window(
            wx, 60, 17, 29, arched=True, mullions=False, day_tint="#445E70",
            lintel_col="#F4EFE4", sill_col="#F2EDE0", frame_col="#F4EFE4",
            interior=_yali_interior,
        )
    # Recessed shaded side return windows (upper & lower)
    for rwy, rwh in ((61, 26), (112, 24)):
        b.arch(148, rwy, 12, rwh, "#2D3840", a=0.48)
        b.arch(149, rwy + 1.0, 10, rwh - 2.0, "#384E5C")
        b.arch(149.8, rwy + 1.8, 8.4, rwh - 3.6, grad=lin_grad(149, rwy, 149, rwy + rwh, "#F5CC82", "#C47836"), a=0.62, is_lit=True)
        for is_l in (False, True):
            b.rect(149, rwy + rwh * 0.48, 10, 1.0, "#DCD6CA", is_lit=is_l)
        b.rect(147.6, rwy + rwh - 1.2, 12.8, 2.0, "#DCD6CA", rx=0.4)
    # Wide overhanging Ottoman hipped terracotta barrel-tile roof + tucked white dentil cornice
    b.cornice_dentils(30, 53.0, 140, 3.8, "#F2EDE0", hi="#FFFFFF", shadow_col="#2C2428", step=6.5, side_split_x=136)
    b.poly([(14, 54.4), (96, 27), (144, 27), (138, 54.4)], grad=lin_grad(14, 27, 138, 54.4, "#B85E48", "#843C2E"))
    b.poly([(138, 54.4), (144, 27), (185, 54.4)], shade("#7A362A", 0.34))
    b.tile_roof_courses(96, 144, 27, 14, 138, 54.4, "#9E4C38", rows=4)
    b.rect(94, 26, 52, 2.8, "#D47C62", rx=0.8)
    # Wooden jetty mooring bollards on quay
    for bx in (33, 127):
        b.rect(bx, 150, 4.2, 8.2, "#5E3E2E", rx=0.8)
        b.rect(bx - 0.8, 148.8, 5.8, 2.0, "#7C523E", rx=0.5)
    # Graceful crescent-prow Ottoman kaik wooden rowboat floating squarely in Bosphorus water
    b.path("M121,164.0Q143,172.0,167,163.5Q169,160.5,170,159.5Q163,164.1,143,164.1Q125,164.1,118,159.5Z", "#7E3E2C")
    b.path("M119,160.5Q143,165.3,169,160.5L167,163.5Q143,168.5,121,163.7Z", "#C8A06E")
    b.rect(139, 161.9, 8.0, 1.4, "#5A2E22")
    # Thin rope tying kaik prow directly to right quay mooring bollard
    b.beam(121, 162.0, 129, 154.0, 0.8, "#C6AC84", a=0.82)
    return b.to_dict()


def _brass_lantern(b: BuildingCanvas, cx: float, top_y: float, r: float = 4.0) -> None:
    """Crisp pierced-brass Moroccan diamond lantern (redrawn on Blue Hour so never a soft blob!)."""
    cy = top_y + 10.0
    b.glow_halo(cx, cy, r * 3.8, "#FFE6A0", "#D97E3E", 0.56)
    for is_l in (False, True):
        b.rect(cx - 0.5, top_y, 1.0, 5.4, "#2C1D1A", is_lit=is_l)
        b.poly([(cx - r * 0.72, cy - r * 0.35), (cx, cy - r * 1.15), (cx + r * 0.72, cy - r * 0.35)], "#C89B48" if not is_l else "#523522", is_lit=is_l)
        b.poly([(cx - r * 0.72, cy - r * 0.35), (cx + r * 0.72, cy - r * 0.35), (cx + r * 0.52, cy + r * 0.58), (cx - r * 0.52, cy + r * 0.58)],
               "#FFEEA8" if is_l else "#E8B85C", a=0.92, is_lit=is_l)
        b.poly([(cx - r * 0.52, cy + r * 0.58), (cx + r * 0.52, cy + r * 0.58), (cx, cy + r * 1.18)], "#C89B48" if not is_l else "#523522", is_lit=is_l)
        # Fine brass silhouette ribs kept razor-sharp at Blue Hour
        b.rect(cx - 0.4, cy - r * 0.35, 0.8, r * 0.94, "#4A2E1E", a=0.72, is_lit=is_l)
        b.rect(cx - r * 0.65, cy - r * 0.38, r * 1.30, 0.8, "#4A2E1E", a=0.80, is_lit=is_l)


def _marrakech_souk_arch() -> dict[str, Any]:
    b = BuildingCanvas("marrakech_souk_arch", "Souk Arcade", "regional", ["urban"], "MA", "market_bazaar")
    # Lush courtyard date-palm fronds peeking behind upper-left roof terrace
    b.foliage(48, 42, 16, 11, "#2E5438", "#4B7E4A", "#86B06A", seed=39)
    # Warm rose-ochre tadelakt plaster facade + shaded terracotta return wall
    b.two_plane_wall(26, 56, 112, 34, GROUND_Y - 56, "#DC9F7A", texture="plaster", plinth=False, seed=38)
    # Lower carved limestone dado plinth
    b.rect(25, 162, 113, 10, "#C49E82")
    b.rect(138, 162, 34, 10, shade("#A68268", 0.32))
    # Stepped Moroccan crenellated merlons w/ emerald-glazed qarmoud tile caps
    for mx in range(28, 134, 16):
        b.rect(mx, 44, 10.6, 10, "#D89872", rx=0.6)
        b.poly([(mx - 1.2, 44.4), (mx + 5.3, 39.2), (mx + 11.8, 44.4)], "#2A7A68")
    # Shaded parapet side return cap
    b.rect(138, 49, 34, 8, shade("#B87E5C", 0.28))
    b.rect(138, 47.4, 34, 2.4, "#205E50")
    # Exposed dark cedar arar beam ends projecting under eaves
    b.rect(24, 54, 114, 4.4, "#8E5A3C")
    for vx in range(30, 134, 12):
        b.rect(vx, 58.6, 3.2, 3.0, "#462A1E", rx=0.4)
    # Vivid turquoise-cobalt-gold zellige mosaic frieze strictly inside front wall
    b.rect(27, 63.4, 110, 8.6, "#F4EDE0")
    for zx in range(33, 132, 9):
        b.poly([(zx, 64.6), (zx + 3.6, 67.7), (zx, 70.8), (zx - 3.6, 67.7)], "#267C7E" if (zx // 9) % 2 == 0 else "#C85A3C")
        b.ellipse(zx, 67.7, 1.2, 1.2, "#F2C456")
    b.eaves_shadow(26, 58, 146, 5)
    # Twin deep recessed Moorish keyhole/horseshoe arches with carved cream alfiz borders
    for idx, ax in enumerate((35, 86)):
        # Outer rectangular carved cream stucco alfiz frame
        b.rect(ax - 3.0, 80, 44, 92, "#EFE6D6", rx=0.8)
        b.rect(ax - 1.2, 82, 40.4, 90, "#C98D68", rx=0.6)
        # Decorative turquoise sebka diamonds in upper spandrel corners
        for sx in (ax + 4.0, ax + 34.0):
            b.poly([(sx, 84.4), (sx + 2.6, 87.0), (sx, 89.6), (sx - 2.6, 87.0)], "#28767A")
        # Dark recessed vaulted souk alcove
        b.arch(ax + 1.0, 88, 36, 84, "#3A2226")
        b.arch(ax + 4.0, 91, 30, 81, grad=lin_grad(ax, 91, ax, 172, "#744230", "#321C22"))
        # Warm golden interior wash glow in Blue Hour
        b.ellipse(ax + 19, 128, 15, 22, grad=rad_grad(ax + 19, 128, 24, "#FFE6A0", "#D97E3E", 0.48, 0.0), is_lit=True)
        if idx == 0:
            # Left alcove: wooden dowel rod & hanging handwoven Berber kilim rugs w/ fringe!
            b.rect(ax + 4.4, 116.2, 29.0, 2.2, "#462A1E", rx=0.6)
            b.rect(ax + 6.4, 118, 11.4, 34, "#B8423A", rx=0.8)
            b.rect(ax + 6.4, 121.6, 11.4, 1.4, "#F2C662")
            b.poly([(ax + 12.1, 127), (ax + 16.0, 134), (ax + 12.1, 141), (ax + 8.2, 134)], "#F4DFBA")
            b.poly([(ax + 12.1, 130.5), (ax + 14.0, 134), (ax + 12.1, 137.5), (ax + 10.2, 134)], "#2A5A78")
            for fx in (7.4, 10.0, 12.6, 15.2):
                b.rect(ax + fx, 152, 1.0, 3.2, "#EFE2CA")
            b.rect(ax + 19.6, 122, 11.4, 30, "#2F6082", rx=0.8)
            b.poly([(ax + 25.3, 129), (ax + 28.8, 135), (ax + 25.3, 141), (ax + 21.8, 135)], "#F2C662")
            b.poly([(ax + 25.3, 132.2), (ax + 27.0, 135), (ax + 25.3, 137.8), (ax + 23.6, 135)], "#D25842")
            for fx in (20.6, 23.2, 25.8, 28.4):
                b.rect(ax + fx, 152, 1.0, 3.0, "#EFE2CA")
        else:
            # Right alcove: cedar bazaar counter w/ spice cones & grounded brass berrad teapot
            b.rect(ax + 4.4, 142, 29.2, 30, "#6E422C")
            b.rect(ax + 3.4, 140.4, 31.2, 2.8, "#945E40", rx=0.6)
            # Colorful saffron, paprika & turmeric spice mounds in terracotta bowls
            for sx, sc in ((ax + 9.6, "#E8A630"), (ax + 18.8, "#C63D2F"), (ax + 27.8, "#D46E2A")):
                b.poly([(sx - 3.6, 140.4), (sx, 132.6), (sx + 3.6, 140.4)], sc)
                b.rect(sx - 3.8, 139.2, 7.6, 2.0, "#A8563C", rx=0.5)
            # Back wooden display shelf holding gleaming Moroccan brass berrad teapot
            b.rect(ax + 8.6, 127.6, 20.8, 2.0, "#4E2E20", rx=0.4)
            b.ellipse(ax + 19.0, 124.2, 3.8, 3.4, "#D9AE54")
            b.poly([(ax + 16.4, 121.6), (ax + 19.0, 118.4), (ax + 21.6, 121.6)], "#E6BF6A")
            b.beam(ax + 22.4, 124.6, ax + 25.4, 121.0, 1.0, "#C89A44")
            b.ellipse(ax + 14.8, 124.0, 1.6, 2.2, "#C89A44")
        # Crisp pierced-brass Moroccan hanging lantern inside each arch (redrawn on Blue Hour!)
        _brass_lantern(b, ax + 19.0, 91.2, r=3.8)
        # Stepped interior stone sill
        b.rect(ax + 1.0, 169.4, 36, 2.6, "#D8BEA2", rx=0.5)
    # Shaded right return wall: upper arched cobalt-painted mashrabiya window & lower vent arch
    b.arch(145, 84, 18, 26, "#2E4A5C")
    b.arch(146.8, 86, 14.4, 24, "#3A5A6E")
    b.arch(147.6, 87.2, 12.8, 21.6, grad=lin_grad(147, 87, 147, 108, "#F8D284", "#C87836"), a=0.72, is_lit=True)
    for is_l in (False, True):
        for gx in (150.6, 154.0, 157.4):
            b.rect(gx, 87.4, 0.9, 21.4, "#264050", a=0.86, is_lit=is_l)
        for gy in (93, 99, 104):
            b.rect(147.4, gy, 13.2, 0.9, "#264050", a=0.86, is_lit=is_l)
    b.rect(143.6, 109.4, 20.8, 2.2, "#C49C80", rx=0.5)
    b.arch(149, 126, 10, 16, "#2C1E22", a=0.75)
    # Sidewalk bazaar props: woven straw basket (left) & glazed turquoise amphora (right)
    b.poly([(18, GROUND_Y), (28, GROUND_Y), (30, 158), (16, 158)], "#C69A5A")
    b.rect(15.4, 156.6, 15.2, 2.2, "#DFBA78", rx=0.6)
    for by in (161, 165, 169):
        b.rect(17.2, by, 11.6, 0.8, "#946A36", a=0.45)
    # Glazed emerald-turquoise Moroccan amphora urn with gouache sheen
    b.ellipse(154, 161.5, 6.2, 9.6, grad=lin_grad(148, 152, 160, 171, "#3A948A", "#1C5652"))
    b.ellipse(151.6, 158.6, 1.5, 4.4, "#88DCD2", a=0.40)
    b.rect(151.6, 148.6, 4.8, 5.0, "#2A7A72")
    b.rect(150.6, 147.4, 6.8, 1.8, "#56B0A4", rx=0.6)
    b.rect(150, 170.0, 8.0, 2.0, "#2A1E22", a=0.35)
    return b.to_dict()


def build_regional_places_c() -> list[dict[str, Any]]:
    return [
        _seoul_hanok_pavilion(),
        _istanbul_wooden_yali(),
        _marrakech_souk_arch(),
    ]
