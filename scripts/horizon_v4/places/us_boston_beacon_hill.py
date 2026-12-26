"""#025 Beacon Hill (Acorn Street & Charles Street), Boston, MA — v6.2 Master-Craft Scene.

Monument Valley x Studio Ghibli x New Yorker cover Federalist autumn editorial gouache:
  - Rose-amber New England twilight sky with double sunset shafts, billowing cumulus banks,
    cirrus streaks, soaring swifts, quadratic-Bezier crescent moon, evening stars & subtle
    peek of the 23k gilded Massachusetts State House dome (ribbed cupola, drum arches &
    balustrade) rising above the stepped brick roofline crest.
  - Continuous shoulder-to-shoulder terraced row of 6 historic Federalist red-brick townhouses
    stepping gently uphill left-to-right:
      * Offset weathered kiln-brick tonal flecks & stone water-table foundation courses
      * Tall stepped brick chimneys w/ corbel caps, terracotta chimney pots & smoke wisps
      * Slate roofs w/ subtle shingle flecks, copper downspouts & arched attic dormers
      * White limestone lintels w/ flared wedge keystones, beveled sills & black louvered shutters
      * 6-over-6 white muntins preserved cleanly day & night, interior drapes & subtle historic
        lavender/amethyst manganese-tinted window panes on select upper sashes
      * Charles Street antique bookshop bow-front window w/ scalloped awning, hanging bracket
        sign, warm backlit oak bookshelves & colorful book spines preserved at Blue Hour
      * Hunter-green, oxblood & navy paneled doors w/ brass knockers, mail slots, oval plaques,
        leaded elliptical fanlights, granite stoop steps & curved wrought-iron handrails
      * Wrought-iron window-box planters overflowing w/ trailing ivy, mums & crimson geraniums
  - Climbing fiery crimson, burnt-orange & amber Boston Ivy draping party-wall seams
  - 3 iconic black cast-iron Beacon Hill gaslamps w/ cross ladder-rest bars, hexagonal copper
    lanterns, flickering warm amber gas-mantle flames, halos & conical Blue-Hour light pools
  - Doorway boxwood urns, bookshop sidewalk cart, sunlit stoop ginger cat & bicycle prop
  - Herringbone red-brick sidewalk verge, worn granite curb blocks, perspective-widening
    Acorn Street rounded river-stone cobblestones & gutter-drifted fallen autumn maple leaves.
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _pseudo(n: int, seed: float = 1.0) -> float:
    return (math.sin(n * 12.9898 + seed * 78.233) * 43758.5453) % 1.0


def _draw_sky_and_state_house_peek(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Rich New England autumn twilight gradient (luminous peach-apricot horizon -> plum-violet zenith)
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy, grad=lin_grad(0, 0, 0, 165, "#6E6A94", "#EB9878", 1.0, 1.0))
    c.rect("sky_haze", 0, 28, PLACE_VB_W, 140, grad=lin_grad(0, 28, 0, 148, "#F2A076", "#FFE8B8", 0.0, 0.92))
    # Soft diagonal golden-hour shafts streaming from the west over the Charles River
    for sx0, sw, a_s in ((76, 110, 0.20), (268, 76, 0.14)):
        c.poly(
            "sky_haze",
            [(sx0, 0), (sx0 + sw, 0), (sx0 + sw + 220, gy), (sx0 + 185, gy)],
            grad=lin_grad(sx0, 0, sx0 + 210, gy, "#FFEAB8", "#FFE2A6", a_s, 0.0),
        )
    # Volumetric autumn cumulus banks & delicate cirrus streaks
    c.cirrus_streak(168, 22, 186, 3.8, "#FFE8CE", 0.34)
    c.cirrus_streak(532, 16, 212, 3.4, "#FCD8C6", 0.28)
    c.cirrus_streak(824, 24, 152, 3.6, "#F8C8BE", 0.30)
    c.cumulus_bank(230, 48, 220, 20, "#AC86A4", "#E69E8E", "#FFE6B4", a=0.46, seed=3)
    c.cumulus_bank(592, 38, 248, 22, "#9A7EA2", "#D89290", "#FFDEA8", a=0.44, seed=7)
    c.cumulus_bank(888, 50, 154, 16, "#8D769C", "#CC8C90", "#FBD0A4", a=0.38, seed=11)

    # Quadratic-Bezier crescent moon (zero cutout disc!) & tiny evening stars at Blue Hour
    mx, my = 148.0, 32.0
    c.path("sky_haze", f"M{_r(mx - 2)},{_r(my - 9.5)}Q{_r(mx + 10.5)},{_r(my - 2)},{_r(mx - 1.5)},{_r(my + 9.5)}Q{_r(mx + 4.0)},{_r(my + 0.5)},{_r(mx - 2)},{_r(my - 9.5)}Z", fill="#FFF4D8", a=0.88)
    c.glow_halo(mx + 1.5, my, 20, "#FFF2C8", "#D4A87E", 0.24)
    for si in range(14):
        sx = 28 + _pseudo(si, 4.1) * 904
        sy = 8 + _pseudo(si, 9.7) * 44
        sr = 0.8 + _pseudo(si, 2.3) * 0.7
        c.ellipse("lit_night", sx, sy, sr, sr, "#FFF6DC", a=0.48 + _pseudo(si, 6.2) * 0.36)

    # Tiny autumn swifts gliding across the peach horizon
    for bx, by, sc in ((368, 34, 1.0), (394, 42, 0.82), (418, 29, 0.76), (796, 36, 0.90)):
        c.path("sky_haze", f"M{_r(bx - 6 * sc)},{_r(by)}Q{_r(bx - 2.5 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.6 * sc)}Q{_r(bx + 2.5 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 6 * sc)},{_r(by)}Q{_r(bx + 2.5 * sc)},{_r(by - 1.6 * sc)},{_r(bx)},{_r(by + 0.8 * sc)}Q{_r(bx - 2.5 * sc)},{_r(by - 1.6 * sc)},{_r(bx - 6 * sc)},{_r(by)}Z", fill="#56414F", a=0.72)

    # Delicate distant white Federalist church steeple peeking gracefully behind House 0 (balances Gold Dome!)
    stx, sty = 86.0, 96.0
    c.rect("far_horizon", stx - 10, sty - 28, 20, 32, "#EFE5D6")
    c.rect("far_horizon", stx - 11.5, sty - 30.5, 23, 3.0, "#FAF2E4")
    c.arch_win("far_horizon", stx - 3.4, sty - 24, 6.8, 12.0, "#4C4E5A", a=0.68)
    c.rect("far_horizon", stx - 7.5, sty - 44, 15, 14, "#F5ECE0")
    c.rect("far_horizon", stx - 8.5, sty - 46, 17, 2.2, "#FAF2E4")
    c.poly("far_horizon", [(stx - 6.0, sty - 46), (stx, sty - 78), (stx + 6.0, sty - 46)], grad=lin_grad(stx - 6, sty - 78, stx + 6, sty - 46, "#FAF2E4", "#C9BEB2"))
    c.rect("far_horizon", stx - 0.6, sty - 85, 1.2, 8.0, "#DFB858")
    c.ellipse("far_horizon", stx, sty - 86, 1.4, 1.4, "#FFE88C")
    c.ellipse("far_horizon", stx, sty - 18, 2.2, 2.2, "#F6E4C0")
    # Subtle Boston Common autumn hill ridge peeking softly behind House 0-1 gap
    c.path("far_horizon", _scallop_cloud_path(44, 96, 84, 34, lobes=5, seed=44), fill="#7E4842", a=0.80)
    c.path("far_horizon", _scallop_cloud_path(252, 84, 68, 22, lobes=4, seed=25), fill="#8D4D3E", a=0.72)

    # Iconic 23k gilded Massachusetts State House dome peeking cleanly over Houses 3 & 4!
    dx, dy = 674.0, 48.0
    # Limestone drum base & recessed shadow arcade arches
    c.rect("mid_landmark", dx - 28, dy + 16, 56, 26, "#EAE0CE")
    c.rect("mid_landmark", dx - 30, dy + 14, 60, 3.6, "#FAF2E4")
    for ax in range(-22, 23, 8):
        c.arch_win("mid_landmark", dx + ax - 2.2, dy + 20, 4.4, 10, "#5C585D", a=0.62)
        c.arch_win("lit_night", dx + ax - 1.6, dy + 21, 3.2, 8.2, "#FFD98A", a=0.58)
    # 23k gold dome silhouette with warm-left sunlit gleam & rich bronze right shading
    c.path("mid_landmark", f"M{_r(dx - 27)},{_r(dy + 15)}Q{_r(dx - 25)},{_r(dy - 14)},{_r(dx)},{_r(dy - 16)}Q{_r(dx + 25)},{_r(dy - 14)},{_r(dx + 27)},{_r(dy + 15)}Z", grad=lin_grad(dx - 26, dy - 16, dx + 26, dy + 15, "#FFE87A", "#AE7418"))
    # Subtle ribbed gold dome facets + sunlit left specular crescent
    for rib_off in (-16, -8, 0, 8, 16):
        col, a_rib = ("#FFF4B0" if rib_off <= 0 else "#946218"), (0.56 if rib_off < 0 else 0.34)
        c.path("mid_landmark", f"M{_r(dx + rib_off)},{_r(dy + 14)}Q{_r(dx + rib_off * 0.78)},{_r(dy - 10)},{_r(dx)},{_r(dy - 15.6)}Q{_r(dx + rib_off * 0.78 + 1.8)},{_r(dy - 10)},{_r(dx + rib_off + 2.0)},{_r(dy + 14)}Z", fill=col, a=a_rib)
    # Golden lantern cupola, miniature columns & pinecone finial
    c.rect("mid_landmark", dx - 8.5, dy - 20.5, 17, 5.2, "#F2C64E")
    c.rect("mid_landmark", dx - 5.4, dy - 27.5, 10.8, 7.6, "#FAF2E4")
    for cx_o in (-3.2, 0.0, 3.2):
        c.rect("mid_landmark", dx + cx_o - 0.6, dy - 27.0, 1.2, 6.8, "#6E6560", a=0.55)
    c.path(
        "mid_landmark",
        f"M{_r(dx - 6.6)},{_r(dy - 27.5)}Q{_r(dx)},{_r(dy - 35)},{_r(dx + 6.6)},{_r(dy - 27.5)}Z",
        grad=lin_grad(dx - 6, dy - 35, dx + 6, dy - 27, "#FFE87A", "#B27A1E"),
    )
    c.rect("mid_landmark", dx - 0.7, dy - 39.5, 1.4, 6.0, "#F8D056")
    c.ellipse("mid_landmark", dx, dy - 40.5, 1.6, 2.2, "#FFE884")
    # Blue-Hour soft architectural uplight halo on gilded State House dome
    c.glow_halo(dx, dy - 6, 40, "#FFE890", "#E89A2E", 0.34)


def _federal_window(
    c: PlaceSceneCanvas,
    wx: float,
    wy: float,
    w: float,
    h: float,
    bowed: bool = False,
    lavender: bool = False,
    lit: bool = True,
    lit_tone: str = "#FFD078",
    shutter_col: str = "#22262B",
    curtains: bool = False,
) -> None:
    """Federalist 6-over-6 window with flared keystone lintel, louvered shutters, optional bow & tint."""
    # Louvered wooden shutters flanking window (2 crisp rhythmic louver bars for clean readability)
    for sx_s in (wx - 5.6, wx + w + 0.8):
        c.rect("mid_architecture", sx_s, wy + 0.5, 4.8, h - 1.0, shutter_col, rx=0.35)
        for ly in (6.5, 16.0):
            if ly < h - 3.5:
                c.rect("mid_architecture", sx_s + 0.6, wy + ly, 3.6, 1.4, "#3C444E", a=0.58)
    # Stone lintel with classic flared center keystone + beveled sill
    c.rect("mid_architecture", wx - 2.2, wy - 4.0, w + 4.4, 3.8, "#ECE2D0")
    c.poly(
        "mid_architecture",
        [(wx + w * 0.5 - 3.0, wy - 5.2), (wx + w * 0.5 + 3.0, wy - 5.2), (wx + w * 0.5 + 2.0, wy + 0.2), (wx + w * 0.5 - 2.0, wy + 0.2)],
        "#F6EEE0",
    )
    c.rect("mid_architecture", wx - 2.6, wy + h, w + 5.2, 2.6, "#DBD0BE")
    c.rect("mid_architecture", wx - 2.2, wy + h + 2.6, w + 4.4, 1.4, "#4A2A28", a=0.34)
    # Window glass (rare authentic Beacon Hill manganese lavender-tinted panes!)
    glass_col = "#68587A" if lavender else "#2F3A48"
    if bowed:
        c.rect("mid_architecture", wx - 2.4, wy + 0.6, w + 4.8, h - 1.2, glass_col, rx=3.6)
        if lit:
            c.rect("lit_night", wx - 1.2, wy + 1.6, w + 2.4, h - 3.2, lit_tone, a=0.90, rx=2.8)
    else:
        c.rect("mid_architecture", wx, wy, w, h, glass_col)
        if lit:
            c.rect("lit_night", wx + 0.9, wy + 0.9, w - 1.8, h - 1.8, lit_tone, a=0.88)
    # Subtle daylight sky glint on upper glass corner
    c.poly(
        "mid_architecture",
        [(wx + 1.5, wy + 1.5), (wx + w * 0.55, wy + 1.5), (wx + 1.5, wy + h * 0.42)],
        "#E6DCF0" if lavender else "#B6CCE0",
        a=0.22,
    )
    # Optional warm drawn linen curtains flanking inside edge
    if curtains and lit:
        for cx_d in (wx + 1.0, wx + w - 4.4):
            c.rect("lit_night", cx_d, wy + 1.2, 3.4, h - 2.4, "#C88652", a=0.48)
    # Crisp 6-over-6 white Federalist muntins preserved cleanly day & night!
    layers = ("mid_architecture", "lit_night") if lit else ("mid_architecture",)
    for ln in layers:
        c.rect(ln, wx + w * 0.5 - 0.55, wy + 0.8, 1.1, h - 1.6, "#F5EDE0", a=0.92)
        c.rect(ln, wx + 0.8, wy + h * 0.34, w - 1.6, 1.0, "#F5EDE0", a=0.88)
        c.rect(ln, wx + 0.8, wy + h * 0.67, w - 1.6, 1.0, "#F5EDE0", a=0.88)


def _door_and_stoop(c: PlaceSceneCanvas, dx: float, gy: float, door_col: str, style: int) -> None:
    """Varied Federalist paneled doorway (flat cornice, arched brick, pediment, or portico)."""
    # Granite & limestone surround pilasters
    c.rect("near_street", dx - 6.0, gy - 50, 40, 50, "#EBE1CE")
    c.rect("near_street", dx - 8.0, gy - 53.5, 44, 3.8, "#F8F0E2")
    if style in (2, 5):
        # Classic triangular Federalist pediment
        c.poly("near_street", [(dx - 9.0, gy - 53.5), (dx + 14.0, gy - 62.0), (dx + 37.0, gy - 53.5)], "#F4EBDC")
    elif style == 3:
        # Rounded Ionic portico hood with soft underside cast shadow & fluted columns
        c.rect("near_street", dx - 8.0, gy - 53.5, 44.0, 3.8, "#3B2220", a=0.30)
        c.path("near_street", f"M{_r(dx - 9.0)},{_r(gy - 53.5)}Q{_r(dx + 14)},{_r(gy - 66.5)},{_r(dx + 37.0)},{_r(gy - 53.5)}Z", fill="#F2E9D8")
        c.rect("near_street", dx - 5.2, gy - 50, 3.0, 46, "#FAF2E4")
        c.rect("near_street", dx + 30.2, gy - 50, 3.0, 46, "#FAF2E4")
    elif style == 1:
        # Bookshop dark painted carved lintel + brass overhang
        c.rect("near_street", dx - 7.5, gy - 55.0, 43, 4.2, "#1E3A2F")
    else:
        # Flat molded limestone cornice with subtle dark shadow underside
        c.rect("near_street", dx - 8.5, gy - 56.0, 45, 2.8, "#F9F1E4")
        c.rect("near_street", dx - 6.5, gy - 50.0, 41, 1.8, "#4A2A28", a=0.28)
    # Recessed paneled door
    c.rect("near_street", dx, gy - 39, 28, 39, door_col)
    for px_p in (dx + 3.2, dx + 15.8):
        for py_p in (gy - 35.5, gy - 19.5):
            c.rect("near_street", px_p, py_p, 9.0, 12.2, mix(door_col, "#000000", 0.24), a=0.55)
            c.rect("near_street", px_p + 0.9, py_p + 0.9, 7.2, 10.4, mix(door_col, "#FFFFFF", 0.08), a=0.45)
    # Leaded elliptical fanlight transom above door (preserved crisply at night!)
    c.path("near_street", f"M{_r(dx - 0.5)},{_r(gy - 40.5)}Q{_r(dx + 14)},{_r(gy - 53.5)},{_r(dx + 28.5)},{_r(gy - 40.5)}Z", fill="#2C3542")
    c.path("lit_night", f"M{_r(dx + 1.0)},{_r(gy - 41.2)}Q{_r(dx + 14)},{_r(gy - 51.5)},{_r(dx + 27.0)},{_r(gy - 41.2)}Z", fill="#FFD582", a=0.94)
    # Radial fanlight lead glazing ribs
    for rx_f in (-8, -3, 3, 8):
        c.beam("lit_night", dx + 14, gy - 41.2, dx + 14 + rx_f * 1.15, gy - 47.0, 0.75, "#F6EFE2", a=0.92)
    # Brass knocker, knob, mail slot & tiny oval brass plaque
    c.ellipse("near_street", dx + 14, gy - 26.0, 2.0, 2.2, "#F2CA58")
    c.ellipse("near_street", dx + 22.8, gy - 17.5, 1.3, 1.3, "#E6BA48")
    c.rect("near_street", dx + 10.2, gy - 12.2, 7.6, 2.2, "#C99B36")
    c.ellipse("near_street", dx - 3.0, gy - 32.0, 2.6, 1.8, "#C99B36")
    # Flanking black carriage lantern sconce w/ warm amber glow
    for sx_l in (dx - 9.5, dx + 37.5):
        c.rect("near_street", sx_l - 1.5, gy - 38.0, 3.0, 5.2, "#24262A")
        c.rect("lit_night", sx_l - 1.0, gy - 37.2, 2.0, 3.6, "#FFE89A", a=0.95)
        c.glow_halo(sx_l, gy - 35.4, 11, "#FFD47A", "#E8882C", 0.36)
    # Granite stoop risers, nosing & curved black wrought-iron handrail
    c.rect("near_street", dx - 6.0, gy - 8.0, 40, 4.2, "#CFC6BA")
    c.rect("near_street", dx - 9.0, gy - 4.0, 46, 4.2, "#B8AFA4")
    c.rect("near_street", dx - 11.0, gy - 0.5, 50, 2.6, "#9C948A")
    # Iron handrail scroll posts
    for r_x in (dx - 6.5, dx + 34.5):
        c.rect("near_street", r_x - 0.8, gy - 18.0, 1.6, 18.2, "#222428")
        c.ellipse("near_street", r_x, gy - 18.4, 1.4, 1.4, "#383C42")


def _window_box(c: PlaceSceneCanvas, wx: float, wy: float, w: float, seed: int) -> None:
    """Wrought-iron window box overflowing with trailing ivy fronds, cream mums & crimson geraniums."""
    c.rect("mid_architecture", wx - 2.0, wy, w + 4.0, 5.0, "#25272B", rx=0.6)
    for ox in range(2, int(w), 6):
        c.rect("mid_architecture", wx + ox, wy + 0.8, 0.9, 3.4, "#3E424A", a=0.7)
    # Rich dark foliage cushion + trailing ivy tips
    c.path("near_street", _scallop_cloud_path(wx + w * 0.5, wy - 1.5, w + 3.0, 6.2, lobes=5, seed=seed), fill="#2E5636")
    for ti in range(4):
        tx = wx + 3.0 + (ti * (w - 6.0) / 3.0)
        tl = 4.5 + _pseudo(seed + ti, 3.7) * 5.0
        c.poly("near_street", [(tx - 2.0, wy + 3.0), (tx + 2.0, wy + 3.0), (tx + 0.4, wy + 3.0 + tl)], "#3F6E42")
    # Geranium & autumn mum blossoms
    for bi in range(6):
        bx = wx + 2.5 + (bi * (w - 5.0) / 5.0)
        by = wy - 2.4 - _pseudo(seed + bi, 7.1) * 1.6
        col = "#D43F34" if bi % 3 == 0 else ("#F6E8CC" if bi % 3 == 1 else "#E69436")
        c.ellipse("near_street", bx, by, 2.2, 1.7, col)


def _charles_st_bookshop_window(c: PlaceSceneCanvas, bx: float, gy: float, w: float) -> None:
    """Iconic Charles Street bow-front antique bookshop with glowing oak shelves & awning."""
    wy = gy - 44.0
    h = 34.0
    # Warm painted wood shopfront frame
    c.rect("mid_architecture", bx - 4.0, wy - 4.0, w + 8.0, h + 14.0, "#243F35")
    c.rect("mid_architecture", bx - 2.0, gy - 10.0, w + 4.0, 10.0, "#1A2E27")
    # Dark interior daytime glass + warm golden Blue-Hour glow
    c.rect("mid_architecture", bx, wy, w, h, "#2D2422")
    c.rect("lit_night", bx + 1.0, wy + 1.0, w - 2.0, h - 2.0, "#FFD17E", a=0.90)
    # Backlit oak bookshelves & tiny colorful antique book spines preserved day & night!
    spine_cols = ["#9E362E", "#2C5846", "#D9A441", "#31496E", "#C8623E", "#EAE0CC", "#6D3B5E"]
    for sh_i in range(3):
        sy = wy + 10.0 + sh_i * 9.8
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 2.0, sy, w - 4.0, 1.5, "#4E3422", a=0.92)
            for bi in range(13):
                bxx = bx + 3.2 + bi * ((w - 7.0) / 13.0)
                bh = 5.2 + _pseudo(sh_i * 20 + bi, 5.2) * 3.0
                bw = 2.6 + _pseudo(sh_i * 17 + bi, 1.9) * 1.1
                col = spine_cols[(sh_i * 5 + bi) % len(spine_cols)]
                c.rect(ln, bxx, sy - bh, bw, bh, col, a=0.92 if ln == "lit_night" else 0.78)
    # Delicate bow-window muntins preserved on top of glowing books
    for ln in ("mid_architecture", "lit_night"):
        for mx_f in (bx + w * 0.33, bx + w * 0.67):
            c.rect(ln, mx_f - 0.5, wy, 1.0, h, "#EFE4D0", a=0.88)
        c.rect(ln, bx, wy + h * 0.52, w, 0.9, "#EFE4D0", a=0.82)
    # Classic scalloped hunter-green & cream striped fabric awning with cast drop shadow
    c.scalloped_awning("near_street", bx - 5.0, wy - 12.0, w + 10.0, 10.5, stripes=8, col_a="#244E3B", col_b="#F4EBD6")
    # Hanging wrought-iron bookshop bracket sign ("BOOKS" emblem with open pages!)
    sgn_x = bx + w + 7.5
    c.rect("near_street", sgn_x - 7.0, wy - 18.0, 14.0, 1.8, "#222428")
    c.rect("near_street", sgn_x + 1.5, wy - 16.0, 11.6, 13.5, "#1E3A2F", rx=1.2)
    c.rect("near_street", sgn_x + 2.5, wy - 15.0, 9.6, 11.5, "#DFB85A", rx=0.6)
    c.rect("near_street", sgn_x + 3.4, wy - 14.0, 7.8, 9.5, "#1E3A2F")
    c.poly("near_street", [(sgn_x + 4.4, wy - 11.2), (sgn_x + 7.3, wy - 10.2), (sgn_x + 7.3, wy - 6.4), (sgn_x + 4.4, wy - 7.4)], "#F6ECD0")
    c.poly("near_street", [(sgn_x + 10.2, wy - 11.2), (sgn_x + 7.3, wy - 10.2), (sgn_x + 7.3, wy - 6.4), (sgn_x + 10.2, wy - 7.4)], "#E8D9B4")
    # Warm glowing brass pendant bulb inside bookshop ceiling
    for px_b in (bx + w * 0.28, bx + w * 0.72):
        c.rect("lit_night", px_b - 0.5, wy + 1.0, 1.0, 6.0, "#3A2C22")
        c.ellipse("lit_night", px_b, wy + 7.4, 2.8, 2.0, "#FFF4C4")
        c.glow_halo(px_b, wy + 7.4, 14, "#FFE28C", "#E88E34", 0.42)


def _draw_beacon_hill_row(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 6 shoulder-to-shoulder terraced Federalist red-brick townhouses stepping gently uphill!
    houses = [
        (0, 146, 102, "#A8493A", "#244C38", 11, False),    # 0: Hunter green door
        (146, 162, 86, "#9C4234", "#233658", 13, True),    # 1: Charles St. Antique Bookshop
        (308, 158, 78, "#BC5A46", "#6D262B", 15, False),   # 2: Oxblood door + 2-story bow
        (466, 156, 70, "#963E34", "#223454", 17, False),   # 3: Navy door + lavender panes
        (622, 164, 74, "#B2523D", "#244C38", 19, False),   # 4: Hunter green + State House peek above
        (786, 174, 64, "#9E4638", "#6C282C", 21, False),   # 5: Uphill oxblood door & maple corner
    ]
    for idx, (hx, hw, hy, brick_col, door_col, hnum, is_bookshop) in enumerate(houses):
        # Tall red-brick chimney stack w/ stone corbel cap & terracotta pots (behind cornice on mid_landmark!)
        chx = hx + hw - 30 if idx % 2 == 0 else hx + 16
        c.rect("mid_landmark", chx, hy - 32, 18, 34, mix(brick_col, "#361D1C", 0.22))
        c.rect("mid_landmark", chx - 2.2, hy - 35, 22.4, 3.8, "#56322E")
        for px_c in (chx + 2.5, chx + 11.0):
            c.rect("mid_landmark", px_c, hy - 41.5, 4.4, 7.0, "#C46A4A")
            c.rect("mid_landmark", px_c - 0.8, hy - 42.5, 6.0, 1.4, "#8E442E")
        if idx in (0, 2, 4):
            c.path(
                "sky_haze",
                f"M{_r(chx + 6)},{_r(hy - 44)}Q{_r(chx + 18)},{_r(hy - 58)},{_r(chx + 36)},{_r(hy - 62)}"
                f"Q{_r(chx + 22)},{_r(hy - 50)},{_r(chx + 6)},{_r(hy - 44)}Z",
                fill="#FFF2E6",
                a=0.34,
            )

        # Slate hipped roof w/ subtle shingle tonal flecks & 1-2 arched attic dormers (behind cornice!)
        c.poly(
            "mid_landmark",
            [(hx - 1, hy + 2), (hx + 8, hy - 14), (hx + hw - 8, hy - 14), (hx + hw + 1, hy + 2)],
            grad=lin_grad(hx, hy - 14, hx, hy + 2, "#46515E", "#2D3540"),
        )
        for sf in range(10):
            sx_r = hx + 12 + _pseudo(idx * 30 + sf, 2.7) * (hw - 28)
            sy_r = hy - 12 + _pseudo(idx * 30 + sf, 8.3) * 11
            c.rect("mid_landmark", sx_r, sy_r, 8.0, 2.4, "#606E7E" if sf % 2 == 0 else "#28303A", a=0.42)
        dormer_xs = (hx + hw * 0.30, hx + hw * 0.70) if hw > 152 else (hx + hw * 0.50,)
        for dm_x in dormer_xs:
            c.arch_win("mid_landmark", dm_x - 9.5, hy - 13.5, 19, 15, "#F2E9D8")
            c.arch_win("mid_landmark", dm_x - 6.8, hy - 10.8, 13.6, 11.4, "#2F3946")
            c.arch_win("lit_night", dm_x - 5.8, hy - 9.8, 11.6, 9.6, "#FFD47E", a=0.82)

        # Main aged Boston kiln-brick facade + lineless offset mortar/brick flecks
        c.rect(
            "mid_architecture",
            hx,
            hy,
            hw,
            gy - hy,
            grad=lin_grad(hx, hy, hx + hw, hy, mix(brick_col, "#FFE2C4", 0.10), mix(brick_col, "#341C20", 0.20)),
        )
        for bi in range(11):
            bx_p = hx + 6 + _pseudo(idx * 100 + bi, 3.1) * (hw - 20)
            by_p = hy + 8 + _pseudo(idx * 100 + bi, 7.9) * (gy - hy - 22)
            bw_p = 7.0 + _pseudo(idx * 100 + bi, 1.4) * 11.0
            c.rect(
                "mid_architecture",
                bx_p,
                by_p,
                bw_p,
                2.8,
                mix(brick_col, "#FFE2C0", 0.18) if bi % 2 == 0 else mix(brick_col, "#36181A", 0.22),
                a=0.40,
            )

        # Granite foundation water-table belt + recessed party-wall shadow seam & copper downspout
        c.rect("mid_architecture", hx, gy - 12, hw, 12, "#8B8179")
        c.rect("mid_architecture", hx, gy - 13.4, hw, 2.2, "#CEC5B8")
        c.rect("mid_architecture", hx, hy, 2.6, gy - hy, "#2C181C", a=0.34)
        c.rect("mid_architecture", hx + hw - 3.0, hy, 2.2, gy - hy, "#6C564A", a=0.68)  # copper downspout!

        # Crisp Federalist dentil cornice
        c.cornice_dentils("mid_architecture", hx, hy - 1, hw, 4.8, "#EFE5D2", "#FFF8EC", "#4B2522")

        # Upper-story shuttered 6-over-6 Federalist windows (varied lit state & lavender glass!)
        rows_y = [hy + 15, hy + 52]
        if gy - hy > 148:
            rows_y.append(hy + 89)
        for r_i, wy in enumerate(rows_y):
            if wy + 28 > gy - 54:
                continue
            for c_i, wx_off in enumerate((22, 68, 114)):
                if wx_off + 24 >= hw:
                    continue
                is_bow = idx == 2 and c_i == 1 and r_i in (0, 1)
                is_lav = idx == 3 and r_i == 0 and c_i in (0, 2)
                is_lit = not ((idx == 0 and r_i == 0 and c_i == 1) or (idx == 4 and r_i == 1 and c_i == 0))
                tone = "#FFD47E" if (idx + r_i + c_i) % 2 == 0 else "#FFC46C"
                _federal_window(
                    c,
                    hx + wx_off,
                    wy,
                    20,
                    26,
                    bowed=is_bow,
                    lavender=is_lav,
                    lit=is_lit,
                    lit_tone=tone,
                    curtains=(c_i == 0),
                )
                if r_i == 1 and c_i == 1 and idx in (0, 2, 3, 5):
                    _window_box(c, hx + wx_off, wy + 26.5, 20, seed=idx * 11 + c_i)

        # Ground floor: Charles St. Antique Bookshop OR Federalist entry door + parlor bay window!
        if is_bookshop:
            _charles_st_bookshop_window(c, hx + 18, gy, 74)
            _door_and_stoop(c, hx + hw - 44, gy, door_col, idx)
        else:
            dx = hx + 24 if idx % 2 == 0 else hx + hw - 58
            pwx = hx + hw - 64 if idx % 2 == 0 else hx + 20
            _door_and_stoop(c, dx, gy, door_col, idx)
            _federal_window(c, pwx, gy - 40, 32, 26, bowed=True, lit=True, lit_tone="#FFD078", curtains=True)
            _window_box(c, pwx, gy - 13.5, 32, seed=idx * 7 + 3)


def _gaslamp(c: PlaceSceneCanvas, lx: float, gy: float) -> None:
    """Iconic Beacon Hill black cast-iron gaslamp with hexagonal copper lantern & conical light pool."""
    # Fluted octagonal pedestal & tapered post
    c.rect("near_street", lx - 4.4, gy - 10, 8.8, 12, "#1C1E22", rx=1.4)
    c.rect("near_street", lx - 3.2, gy - 14, 6.4, 5, "#26292E")
    c.rect("near_street", lx - 2.0, gy - 66, 4.0, 56, "#212327")
    c.rect("near_street", lx - 1.2, gy - 66, 1.0, 54, "#4A505A", a=0.45)  # subtle sunlit edge
    # Horizontal ladder-rest bar (signature Beacon Hill gaslamp detail!)
    c.rect("near_street", lx - 7.8, gy - 62, 15.6, 2.0, "#232528")
    c.ellipse("near_street", lx - 7.8, gy - 61, 1.3, 1.3, "#3C4048")
    c.ellipse("near_street", lx + 7.8, gy - 61, 1.3, 1.3, "#3C4048")
    # Hexagonal copper lantern cage, glazing ribs, domed cap & brass finial
    c.poly("near_street", [(lx - 5.4, gy - 65), (lx + 5.4, gy - 65), (lx + 6.8, gy - 78), (lx - 6.8, gy - 78)], "#332824")
    c.poly("near_street", [(lx - 4.2, gy - 66.2), (lx + 4.2, gy - 66.2), (lx + 5.2, gy - 76.5), (lx - 5.2, gy - 76.5)], "#FFE09A", a=0.78)
    c.poly("lit_night", [(lx - 4.2, gy - 66.2), (lx + 4.2, gy - 66.2), (lx + 5.2, gy - 76.5), (lx - 5.2, gy - 76.5)], "#FFF4C4", a=0.96)
    for ln in ("near_street", "lit_night"):
        c.rect(ln, lx - 0.5, gy - 76.8, 1.0, 10.6, "#2C2422", a=0.80)
    c.poly("near_street", [(lx - 8.2, gy - 78), (lx, gy - 85.5), (lx + 8.2, gy - 78)], "#90583C")
    c.poly("near_street", [(lx - 8.2, gy - 78), (lx, gy - 85.5), (lx - 1.2, gy - 78)], "#C6845E", a=0.65)
    c.ellipse("near_street", lx, gy - 86.5, 1.8, 1.8, "#D49862")
    # Flickering warm gas mantle flame + copper hood bounce glow + conical light pool!
    c.poly("lit_night", [(lx - 6.8, gy - 78), (lx, gy - 84), (lx + 6.8, gy - 78)], "#FFB858", a=0.32)
    c.ellipse("lit_night", lx, gy - 71.0, 2.2, 3.6, "#FFAE40")
    c.ellipse("lit_night", lx, gy - 70.6, 1.1, 2.0, "#FFF9D8")
    c.glow_halo(lx, gy - 71.5, 34, "#FFE08A", "#E8822A", 0.58)
    c.poly(
        "lit_night",
        [(lx - 6.0, gy - 65), (lx + 6.0, gy - 65), (lx + 52, gy + 36), (lx - 52, gy + 36)],
        grad=lin_grad(lx, gy - 65, lx, gy + 36, "#FFD882", "#E88A30", 0.24, 0.0),
    )
    # Warm golden sheen grazing cobblestones beneath lamp cone
    c.ellipse("lit_night", lx, gy + 16, 40, 13, grad=rad_grad(lx, gy + 16, 40, "#FFD47E", "#E8862E", 0.26, 0.0))


def _ivy_vine(c: PlaceSceneCanvas, sx: float, y_top: float, y_bot: float, seed: int) -> None:
    """Lush overlapping Boston Ivy climbing a brick seam (tapered organic leaf sprays, zero gaps)."""
    pal = ("#6E1E1D", "#9B2C22", "#C44428", "#DF742B", "#46582E", "#E89B34")
    # Sinuous woody climbing stem hugging masonry
    pts = [(sx + math.sin((y_bot - y) * 0.08 + seed) * 2.6, y) for y in range(int(y_bot), int(y_top) - 1, -16)]
    for i in range(len(pts) - 1):
        c.beam("near_street", pts[i][0], pts[i][1], pts[i + 1][0], pts[i + 1][1], 1.6, "#3C2622", a=0.78)
    # Dense tapering vertical sprays (deep shadow base -> bright fiery outer leaf clusters)
    for layer_i, (span, col_off, y_step, rx_b) in enumerate(((16.0, 0, 14, 9.5), (12.0, 2, 16, 7.6), (8.0, 4, 18, 5.4))):
        steps = max(3, int((y_bot - y_top) / y_step))
        for i in range(steps):
            t = i / max(1, steps - 1)
            vy = y_bot - t * (y_bot - y_top)
            w_s = (1.0 - t * 0.56) * span
            ox = math.sin(i * 1.4 + seed + layer_i * 2.1) * (w_s * 0.55)
            col = pal[(i + seed + col_off) % len(pal)]
            c.path("near_street", _scallop_cloud_path(sx + ox, vy, (rx_b * 2.1) * (1.0 - t * 0.25), rx_b * 1.55, lobes=4, seed=seed + i * 7 + layer_i), fill=col, a=0.95)


def _draw_foreground_ivy_props_and_cobbles(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Organic climbing Boston Ivy vines along party-wall seams (zero stacked pancake blobs!)
    _ivy_vine(c, 146, 108, gy - 14, seed=2)
    _ivy_vine(c, 466, 86, gy - 14, seed=5)
    _ivy_vine(c, 622, 100, gy - 14, seed=8)
    _ivy_vine(c, 786, 80, gy - 14, seed=11)

    # Graceful autumn sugar-maple branch reaching in from top-right edge (with real twigs!)
    c.beam("near_street", 968, 72, 916, 102, 4.2, "#4A322A")
    c.beam("near_street", 942, 86, 902, 84, 2.4, "#4A322A")
    c.beam("near_street", 928, 96, 898, 118, 2.0, "#4A322A")
    for ox, oy, lr, col in (
        (946, 88, 18, "#7D2824"), (924, 96, 16, "#B43C26"), (906, 84, 14, "#D8642A"),
        (912, 112, 13, "#9E2E24"), (936, 114, 12, "#C84A28"), (894, 98, 11, "#E89834"),
        (940, 74, 15, "#C2462A"), (918, 74, 12, "#E48E32"),
    ):
        c.path("near_street", _scallop_cloud_path(ox, oy, lr * 2.0, lr * 1.4, lobes=5, seed=int(ox + oy)), fill=col)

    # Small doorway terracotta boxwood urns (cleanly flanking stoops!)
    for ux in (16, 128, 324, 482, 770):
        c.poly("near_street", [(ux - 4.2, gy - 1.5), (ux + 4.2, gy - 1.5), (ux + 5.6, gy - 11.5), (ux - 5.6, gy - 11.5)], "#9E4C38")
        c.rect("near_street", ux - 6.2, gy - 12.8, 12.4, 2.2, "#BA6248")
        c.path("near_street", _scallop_cloud_path(ux, gy - 18.0, 13.0, 12.0, lobes=5, seed=int(ux)), fill="#2E5438")
        c.path("near_street", _scallop_cloud_path(ux - 2.0, gy - 19.5, 8.0, 7.0, lobes=4, seed=int(ux) + 3), fill="#4E7C48")

    # Vintage wooden bookshop sidewalk cart beside Charles St. Bookshop
    cx_b = 212.0
    c.rect("near_street", cx_b - 13, gy - 10, 26, 8, "#6E4832")
    c.rect("near_street", cx_b - 11, gy - 15, 22, 5, "#5A3826")
    for wx_c in (cx_b - 9, cx_b + 9):
        c.ellipse("near_street", wx_c, gy - 1.5, 2.6, 2.6, "#2C2422")
    for bi, bc in enumerate(("#A6382E", "#2C5846", "#D9A441", "#31496E", "#EAE0CC")):
        c.rect("near_street", cx_b - 10 + bi * 4.2, gy - 18.2 - (bi % 2) * 1.4, 3.4, 4.6, bc)

    # Charming sleeping ginger tabby cat curled cleanly on House 0's sunlit parlor window sill!
    cat_x, cat_y = 98.0, gy - 41.0
    c.ellipse("near_street", cat_x, cat_y - 2.2, 6.2, 3.5, "#D87C38")
    c.ellipse("near_street", cat_x + 4.4, cat_y - 4.0, 3.2, 2.5, "#E08C46")
    c.poly("near_street", [(cat_x + 2.6, cat_y - 5.8), (cat_x + 3.4, cat_y - 8.0), (cat_x + 4.6, cat_y - 5.8)], "#D87C38")
    c.poly("near_street", [(cat_x + 5.0, cat_y - 5.8), (cat_x + 6.2, cat_y - 8.0), (cat_x + 7.0, cat_y - 5.4)], "#D87C38")
    c.ellipse("near_street", cat_x - 3.8, cat_y - 1.0, 4.0, 1.4, "#B86028")  # curled tail

    # ===== Herringbone Red-Brick Sidewalk Verge + Worn Granite Curb =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 21, grad=lin_grad(0, gy, 0, gy + 19, "#AE5644", "#863E30"))
    # Subtle weathered herringbone brick tonal flecks (lineless!)
    for i in range(110):
        bx = 4 + _pseudo(i, 1.7) * 952
        by = gy + _pseudo(i, 5.3) * 16.5
        col = "#C87058" if i % 3 == 0 else ("#6E2E24" if i % 3 == 1 else "#D48668")
        c.rect("ground_surface", bx, by, 5.4 + (i % 3) * 1.4, 2.0, col, a=0.38)
    # Granite curb blocks with vertical joints & top highlight bevel
    c.rect("ground_surface", 0, gy + 18, PLACE_VB_W, 5.2, "#BDB4A8")
    c.rect("ground_surface", 0, gy + 18, PLACE_VB_W, 1.6, "#DED6C8", a=0.72)
    for kx in range(0, int(PLACE_VB_W), 38):
        c.rect("ground_surface", kx, gy + 18, 1.2, 5.2, "#7C746C", a=0.55)

    # ===== Famous Acorn Street Tightly Laid Rounded Granite River-Stone Cobblestones =====
    c.rect("ground_surface", 0, gy + 23, PLACE_VB_W, 69, grad=lin_grad(0, gy + 23, 0, 320, "#6E6562", "#463F40"))
    stone_palette = ["#9B8E86", "#7E7470", "#8E827C", "#746B68", "#A5958A", "#867B76"]
    for row in range(5):
        ry = gy + 28.5 + row * 13.6
        rx = -10.0 + ((row * 25) % 30)
        idx = row * 19
        while rx < PLACE_VB_W + 24:
            rw = 16.0 + ((idx * 13) % 9) + row * 1.6
            rh = 5.6 + ((idx * 7) % 3) * 0.55 + row * 0.45
            col = stone_palette[idx % len(stone_palette)]
            # Deep contact mortar shadow beneath each river stone for crisp 3D tactile cushion!
            c.ellipse("ground_surface", rx + rw * 0.52, ry + 1.4, rw * 0.51, rh, "#2E2628", a=0.40)
            c.ellipse("ground_surface", rx + rw * 0.5, ry, rw * 0.50, rh * 0.96, col, a=0.92)
            c.ellipse("ground_surface", rx + rw * 0.38, ry - rh * 0.24, rw * 0.26, rh * 0.26, "#E6DCD0", a=0.20)
            rx += rw + 1.3
            idx += 1

    # Soft SE cast shadows on brick sidewalk from gaslamps & urns
    for lx in (154, 472, 792):
        c.poly(
            "ground_surface",
            [(lx - 4, gy + 17), (lx + 6, gy + 17), (lx + 38, gy + 30), (lx + 22, gy + 32)],
            grad=lin_grad(lx, gy + 17, lx + 34, gy + 31, "#241926", "#241926", 0.30, 0.04),
        )

    # Organic scattered fallen crimson & gold autumn maple leaves (collected near curb & cobbles!)
    for i in range(96):
        lx_l = 12 + _pseudo(i, 3.3) * 936
        near_gutter = i % 3 == 0
        ly_l = (gy + 16 + _pseudo(i, 8.1) * 14) if near_gutter else (gy + 3 + _pseudo(i, 6.7) * 80)
        col = "#D44834" if i % 4 == 0 else ("#E8A434" if i % 4 == 1 else ("#A82C26" if i % 4 == 2 else "#E2762E"))
        c.ellipse("ground_surface", lx_l, ly_l, 2.2 + (i % 2) * 0.9, 1.0 + (i % 2) * 0.25, col, a=0.86)

    # ===== Three Flickering Beacon Hill Copper Gaslamps =====
    for lx in (154, 472, 792):
        _gaslamp(c, lx, gy + 17)


def build_beacon_hill() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/boston/beacon_hill",
        name="Beacon Hill",
        subtitle="Acorn Street · Gaslamps · Boston",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_state_house_peek(c)
    _draw_beacon_hill_row(c)
    _draw_foreground_ivy_props_and_cobbles(c)
    return c.to_scene_dict()
