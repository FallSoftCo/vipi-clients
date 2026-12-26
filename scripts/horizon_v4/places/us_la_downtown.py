"""#035 Downtown LA, Los Angeles, California, USA — v6.2 Grand Finale Master Plate.

Monument Valley x Studio Ghibli x Grand Ave & Bunker Hill museum-grade craft:
  - Rose-amber SoCal twilight sky w/ sunset shafts, coastal cumulus, crescent
    moon & twinkling DTLA skyline: stepped U.S. BANK TOWER glowing crown ring,
    Wilshire Grand curved sail & ruby beacon, Gas Company blue arch, and the
    iconic turquoise-and-gold Art-Deco EASTERN COLUMBIA BUILDING clocktower
  - Left hero: Frank Gehry's WALT DISNEY CONCERT HALL billowing brushed-steel
    sails (seam sheen glints, limestone terrace, steps, rose-hedge plinth,
    glowing lobby atrium) flanked by a peek of The Broad honeycomb veil
  - Center hero: historic orange ANGELS FLIGHT funicular climbing ribbed Bunker
    Hill (wooden crossties, haul cable, Victorian station portal, chaparral
    slope & passing Sinai / Olivet tangerine cable cars)
  - Right hero: historic GRAND CENTRAL MARKET red-brick arcade (running-bond
    brickwork, dentil cornice, Beaux-Arts arches, backlit MARKET & GRAND CENTRAL
    neon, 3 lively stall interiors: tacos/aguas frescas, ramen lanterns & fresh
    produce crates — re-stamped cleanly on lit_night!)
  - Upgraded Mexican fan palms (imported _draw_la_fan_palm, zero touch to us_la),
    cast-iron double-globe Broadway lamps, granite & brick inlay plaza,
    Disney Hall bench, Metro/DASH pylon, olive planters, patio bistros & bikes!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas
from horizon_v4.places.us_la import _draw_la_fan_palm

_MKT_FONT: dict[str, str] = {
    "M": "#...#|##.##|#.#.#|#...#|#...#", "A": ".###.|#...#|#####|#...#|#...#", "R": "####.|#...#|####.|#..#.|#...#",
    "K": "#..#.|#.#..|##...|#.#..|#..#.", "E": "#####|#....|####.|#....|#####", "T": "#####|..#..|..#..|..#..|..#..",
    "G": ".####|#....|#..##|#...#|#####", "N": "#...#|##..#|#.#.#|#..##|#...#", "D": "####.|#...#|#...#|#...#|####.",
    "C": ".####|#....|#....|#....|.####", "L": "#....|#....|#....|#....|#####", " ": ".....|.....|.....|.....|.....",
}


def _block_neon(c: PlaceSceneCanvas, layer: str, text: str, cx: float, y: float, px: float, gap: float, col: str, a: float = 1.0) -> None:
    cw = 5.0 * px
    x0 = cx - (len(text) * cw + max(0, len(text) - 1) * gap) * 0.5
    for idx, ch in enumerate(text):
        packed = _MKT_FONT.get(ch)
        if not packed:
            continue
        bx = x0 + idx * (cw + gap)
        for ry, row in enumerate(packed.split("|")):
            rx = 0
            while rx < 5:
                if row[rx] == "#":
                    end = rx + 1
                    while end < 5 and row[end] == "#":
                        end += 1
                    c.rect(layer, bx + rx * px, y + ry * px, (end - rx) * px, px * 1.06, col, a=a)
                    rx = end
                else:
                    rx += 1


def _draw_sky_and_dtla_skyline(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#C26A74", "#FFE0AE", 0.0, 0.80))
    c.rect("sky_haze", 0, 74, PLACE_VB_W, 84, grad=lin_grad(0, 74, 0, 158, "#E4887C", "#FFD6A6", 0.0, 0.30))
    for sx, sw, tilt, a0 in [(144, 58, 32, 0.14), (446, 72, 22, 0.14), (744, 56, 38, 0.12)]:
        c.poly("sky_haze", [(sx - sw * 0.5, 168), (sx + sw * 0.5, 168), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE6C4", a=a0)
    c.cirrus_streak(224, 24, 212, 3.6, "#FFE2CC", 0.30)
    c.cirrus_streak(688, 26, 216, 3.6, "#FCCACC", 0.28)
    c.cumulus_bank(476, 48, 194, 18, "#987EA6", "#D48E9A", "#FDE0B6", a=0.38, seed=6)
    c.cumulus_bank(216, 42, 162, 15, "#9278A2", "#CE8A98", "#FFE0B8", a=0.30, seed=11)
    mx, my = 870.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.4)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.4)}Z", "#FFF5D8", a=0.88)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2C088", 0.26)
    for i in range(22):
        c.ellipse("lit_night", 46 + ((i * 189 + 29) % 868), 8 + ((i * 43 + 11) % 58), 1.0 if i % 3 else 1.5, 1.0 if i % 3 else 1.5, "#FFF7DE", a=0.72 if i % 2 else 0.48)

    # Glass curtain-wall DTLA towers framing U.S. Bank & Wilshire Grand
    base_y = 228.0
    for tx, tw, th, col, y_cut in [
        (308, 28, 96, "#54607A", 150), (340, 34, 118, "#5A6882", 142),
        (376, 36, 134, "#4C5A76", 146), (510, 34, 124, "#5C6884", 184),
        (548, 30, 148, "#4C5B78", 186), (620, 36, 114, "#606E88", 198),
    ]:
        c.rect("far_horizon", tx, base_y - th, tw, th, col, a=0.92)
        c.rect("far_horizon", tx, base_y - th, 2.2, th, "#FCD8B8", a=0.40)
        c.rect("far_horizon", tx + tw * 0.56, base_y - th, tw * 0.44, th, "#2E3A50", a=0.30)
        c.rect("far_horizon", tx + 4, base_y - th - 5, tw - 8, 5, "#3E4B62")
        for wy in range(int(base_y - th + 8), y_cut, 8):
            cols = max(2, int((tw - 6) // 7))
            cw = (tw - 6) / cols
            for ci in range(cols):
                if (tx + wy + ci * 7) % 3 != 0:
                    c.rect("lit_night", tx + 3 + ci * cw, wy, cw - 1.8, 2.4, "#FFE094" if (ci + wy) % 2 == 0 else "#A8DCE8", a=0.66)

    # Iconic Gas Company Tower subtle blue glass crown cap (548)
    c.path("far_horizon", "M548,82Q563,68,578,82Z", "#568AA8")
    c.rect("lit_night", 552, 82, 22, 2.4, "#A6E2F6", a=0.72)

    # Sleek Wilshire Grand curved sail crown + illuminated LED rib + ruby spire!
    wx = 416.0
    c.path("far_horizon", f"M{_r(wx - 15)},{_r(base_y)}L{_r(wx - 15)},{_r(base_y - 152)}Q{_r(wx)},{_r(base_y - 170)},{_r(wx + 15)},{_r(base_y - 144)}L{_r(wx + 15)},{_r(base_y)}Z", grad=lin_grad(wx - 15, base_y - 170, wx + 15, base_y, "#86A6C0", "#465C78"))
    c.path("lit_night", f"M{_r(wx - 13)},{_r(base_y - 150)}Q{_r(wx)},{_r(base_y - 166)},{_r(wx + 13)},{_r(base_y - 143)}", "#BCE8FA", a=0.80)
    for wy in range(88, 162, 8):
        c.rect("lit_night", wx - 11, wy, 20, 2.0, "#B4E2F2" if wy % 16 else "#FFE098", a=0.58)
    c.rect("far_horizon", wx + 4, base_y - 196, 2.2, 50, "#EAE4DE")
    c.ellipse("lit_night", wx + 5.1, base_y - 197, 2.2, 2.2, "#FF4E42")
    c.glow_halo(wx + 5.1, base_y - 197, 12, "#FF6E5C", "#B82228", 0.50)

    # Iconic stepped cylindrical U.S. BANK TOWER w/ glowing white glass crown ring!
    ux, uy_top = 468.0, base_y - 188.0
    c.rect("far_horizon", ux - 22, uy_top + 46, 44, 142, "#8E9AB0")
    c.rect("far_horizon", ux + 4, uy_top + 46, 18, 142, "#5E6A82")
    c.rect("far_horizon", ux - 18, uy_top + 24, 36, 22, "#9AA6BC")
    c.rect("far_horizon", ux - 14, uy_top + 10, 28, 14, "#AAB6CA")
    c.rect("far_horizon", ux - 12, uy_top, 24, 10, "#DCE8F0")
    c.rect("lit_night", ux - 12, uy_top + 1, 24, 8, "#FFF4D0", a=0.90)
    c.glow_halo(ux, uy_top + 4, 30, "#FFF2C4", "#A8DCF0", 0.40)
    for wy in range(int(uy_top + 30), 170, 8):
        c.rect("lit_night", ux - 15, wy, 28, 2.2, "#FFE096" if wy % 16 == 0 else "#B8E8F4", a=0.68)

    # Iconic Art-Deco Turquoise & 24k Gold EASTERN COLUMBIA BUILDING clocktower!
    ex, ey_top = 588.0, 98.0
    c.rect("far_horizon", ex - 16, ey_top + 22, 32, 108, grad=lin_grad(ex - 16, ey_top, ex + 16, ey_top, "#3FA2A0", "#226B6E"))
    c.rect("far_horizon", ex - 10, ey_top + 4, 20, 18, "#3BA09E")
    c.rect("far_horizon", ex - 11, ey_top + 2, 22, 3.0, "#ECC252")
    c.rect("far_horizon", ex - 1.4, ey_top - 12, 2.8, 15, "#F2CE62")
    for gf_x in (ex - 14, ex - 6, ex + 4, ex + 12):
        c.rect("far_horizon", gf_x, ey_top + 22, 2.0, 86, "#EAB848", a=0.80)
    for wy_e in range(int(ey_top + 28), 202, 10):
        for wx_e in (ex - 11, ex - 3, ex + 7):
            c.rect("lit_night", wx_e, wy_e, 3.6, 5.2, "#FFE296", a=0.72)
    c.rect("far_horizon", ex - 6, ey_top + 8, 12, 10, "#1E4E52")
    c.ellipse("lit_night", ex, ey_top + 13, 3.8, 3.8, "#FFF4CE", a=0.92)
    c.rect("lit_night", ex - 0.5, ey_top + 10.2, 1.0, 3.0, "#243638", a=0.88)
    c.rect("lit_night", ex, ey_top + 12.6, 2.4, 0.9, "#243638", a=0.88)
    c.glow_halo(ex, ey_top + 13, 18, "#6EE6DC", "#268A88", 0.34)
    for bx_a, by_a in [(357, 106), (563, 74)]:
        c.ellipse("lit_night", bx_a, by_a, 1.6, 1.6, "#FF5244", a=0.92)
        c.glow_halo(bx_a, by_a, 8, "#FF6E5C", "#B82228", 0.42)


def _draw_disney_concert_hall(c: PlaceSceneCanvas) -> None:
    # Subtle peek of The Broad rounded-cell honeycomb concrete veil + warm glow!
    c.rect("mid_landmark", 0, 134, 34, 96, "#ECE6DC")
    for row in range(6):
        for ci in range(3):
            ex_b, ey_b = 3 + ci * 11 + (4 if row % 2 else 0), 141 + row * 13
            c.rect("mid_landmark", ex_b, ey_b, 7.6, 5.2, "#5E5A58", rx=1.8, a=0.55)
            c.rect("lit_night", ex_b + 1.2, ey_b + 1.0, 5.2, 3.2, "#FFE4A6", rx=1.0, a=0.45)

    # Grounded warm limestone museum terrace plinth, wide granite steps & brass rails
    c.rect("mid_landmark", 16, 204, 286, 28, "#CBC2B4")
    for st_y in (210, 216, 222, 228):
        c.rect("mid_landmark", 92, st_y, 114, 2.4, "#9A9082")
    for hr_x in (112, 148, 184):
        c.rect("mid_landmark", hr_x, 206, 1.4, 22, "#B89A58")
    c.rect("mid_landmark", 58, 128, 198, 86, "#283644")

    # Frank Gehry's billowing brushed stainless-steel sails + subtle curved seam glints!
    sails = [
        ("M22,208Q14,132,74,84Q92,138,108,208Z", (22, 84, 108, 208, "#FCE0C6", "#8B98AC")),
        ("M68,208Q78,94,158,66Q136,136,162,208Z", (78, 66, 162, 208, "#FFF0DC", "#9AA6B8")),
        ("M126,208Q144,108,214,82Q192,142,208,208Z", (136, 82, 214, 208, "#8E9CB4", "#4E5C74")),
        ("M186,208Q208,118,284,102Q272,158,288,208Z", (196, 102, 288, 208, "#F8D8BC", "#6E7E94")),
        ("M42,208Q108,158,188,168Q242,154,296,208Z", (42, 158, 296, 208, "#E8ECF0", "#9EAAB8")),
    ]
    for d, (x0, y0, x1, y1, c0, c1) in sails:
        c.path("mid_landmark", d, grad=lin_grad(x0, y0, x1, y1, c0, c1))
    # Subtle brushed-steel vertical seam glints catching twilight rose-gold
    for x0, y0, cx_q, cy_q, x1, y1, col in [
        (46, 202, 42, 146, 72, 92, "#FFF4E4"), (102, 202, 108, 128, 148, 76, "#FFFFFF"),
        (164, 204, 174, 142, 204, 94, "#B8CDE2"), (224, 202, 232, 144, 272, 112, "#FFE8CC"),
    ]:
        c.cable_quad("mid_landmark", x0, y0, cx_q, cy_q, x1, y1, 1.3, col, steps=12, a=0.38)
    # Glowing Grand Ave lobby entrance slot + olive/rose hedge along plinth
    c.poly("mid_landmark", [(124, 208), (138, 178), (176, 178), (168, 208)], "#242C36")
    c.poly("lit_night", [(128, 206), (140, 182), (172, 182), (166, 206)], "#FFE090", a=0.90)
    for mx_d in (144, 158):
        c.beam("mid_landmark", mx_d, 180, mx_d - 3, 206, 1.4, "#2A323C")
        c.beam("lit_night", mx_d, 180, mx_d - 3, 206, 1.4, "#2A323C", a=0.84)
    c.glow_halo(150, 194, 36, "#FFD882", "#E68232", 0.38)
    for hx_r in (34, 52, 72, 224, 244, 264):
        c.ellipse("mid_landmark", hx_r, 204, 11, 5.2, "#3A5842")
        c.ellipse("mid_landmark", hx_r + 2, 202.5, 2.2, 2.0, "#D85C6E")


def _draw_angels_flight_funicular(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.poly("mid_landmark", [(346, gy), (346, 148), (528, 188), (566, gy)], "#3E5A42")
    for ty_l, x_end in [(176, 466), (200, 522)]:
        c.rect("mid_landmark", 346, ty_l, x_end - 346, 4.2, "#8D867A", a=0.58)
    for rx_t in (386, 424, 462, 500):
        top_t = 148 + (rx_t - 346) * (40.0 / 182.0)
        c.rect("mid_landmark", rx_t - 1.6, top_t, 3.2, gy - top_t, "#2C4432", a=0.72)
    for i in range(28):
        sx_b, sy_b = 354 + ((i * 37) % 184), 176 + ((i * 19) % 52)
        if sy_b > 148 + (sx_b - 346) * (80.0 / 214.0) + 10:
            c.ellipse("mid_landmark", sx_b, sy_b, 8.2 + (i % 3) * 2.2, 4.8 + (i % 2) * 1.4, ("#2C4A36", "#4A6C4C", "#385842")[i % 3], a=0.82)
            if i % 4 == 0:
                c.ellipse("mid_landmark", sx_b + 1, sy_b - 2, 1.8, 1.6, "#E8BA46")
    x0, y0, x1, y1 = 368.0, 142.0, 560.0, 228.0
    c.poly("mid_landmark", [(x0, y0), (x1, y1), (x1, y1 + 8), (x0, y0 + 8)], "#3A3E44")
    # Individual wooden railroad crossties & central haul cable
    for i in range(18):
        t = i / 17.0
        tx_t, ty_t = x0 + (x1 - x0) * t, y0 + (y1 - y0) * t
        c.rect("mid_landmark", tx_t - 2.0, ty_t + 1.0, 4.0, 5.2, "#5E4838")
    c.beam("mid_landmark", x0, y0 - 2, x1, y1 - 2, 2.2, "#B8B6B4")
    c.beam("mid_landmark", x0, y0 + 0.5, x1, y1 + 0.5, 0.9, "#5E6268")
    c.beam("mid_landmark", x0, y0 + 3, x1, y1 + 3, 2.2, "#8C8A88")
    # Victorian cream-and-terracotta hilltop arched station portal
    c.rect("mid_landmark", 336, 114, 38, 40, "#EFE4D0")
    c.rect("mid_landmark", 333, 110, 44, 6.0, "#B8523E")
    c.rect("mid_landmark", 352, 102, 6, 8, "#EFE4D0")
    c.arch_win("mid_landmark", 345, 124, 20, 28, "#382824")
    c.arch_win("lit_night", 348, 127, 14, 22, "#FFE090", a=0.88)
    c.glow_halo(355, 134, 24, "#FFD882", "#E68232", 0.42)
    # Tangerine-orange & black vintage funicular cars (Sinai & Olivet!)
    for t in (0.34, 0.72):
        cx, cy = x0 + (x1 - x0) * t, y0 + (y1 - y0) * t - 10
        c.rect("mid_landmark", cx - 18, cy - 8, 36, 18, "#E86C28", rx=2.2)
        c.rect("mid_landmark", cx - 19, cy - 10, 38, 3.6, "#2A282C", rx=1.2)
        c.rect("mid_landmark", cx - 18, cy + 7, 36, 3.2, "#2A282C")
        c.rect("mid_landmark", cx - 11, cy + 4.2, 22, 1.8, "#F8E8C8", a=0.82)  # nameplate strip
        for wx_o in (-12, -3, 6):
            c.rect("mid_landmark", cx + wx_o, cy - 4.5, 7.2, 8.0, "#2C3440")
            c.rect("lit_night", cx + wx_o + 0.6, cy - 3.9, 6.0, 6.8, "#FFDC88", a=0.94)


def _draw_grand_central_market(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    mx, mw, top = 668.0, 282.0, 100.0
    c.rect("mid_architecture", mx, top, mw, gy - top, grad=lin_grad(mx, top, mx + mw, top, "#C27050", "#904632"))
    c.rect("mid_architecture", mx, gy - 14, mw, 14, "#C2B098")
    # Running-bond weathered red brick flecks & corner sandstone quoins
    for bi in range(155):
        c.rect("mid_architecture", mx + 8 + ((bi * 37 + (bi // 7) * 13) % 262), top + 16 + ((bi * 19) % 102), 8.2 + (bi % 4) * 1.4, 2.8, ("#D48262", "#7C3828", "#A8563E")[bi % 3], a=0.44)
    for qi in range(10):
        c.rect("mid_architecture", mx, top + 16 + qi * 11, 7.4 if qi % 2 == 0 else 4.8, 6.4, "#DFD0B8", a=0.72)
    c.cornice_dentils("mid_architecture", mx - 3, top, mw + 6, 13, "#8A4632", "#E6B48E", "#2C1814")
    # Beaux-Arts arched upper loft windows w/ voussoirs, drapes & brick wall sconces!
    for ci in range(4):
        wx = mx + 24 + ci * 62
        for vi in range(5):
            c.ellipse("mid_architecture", wx + 4 + vi * 7.6, top + 26 + abs(vi - 2) * 3.0, 2.8, 2.8, "#DFD0B6")
        c.arch_win("mid_architecture", wx, top + 24, 38, 34, "#2C3640")
        c.arch_win("lit_night", wx + 1.5, top + 26, 35, 30, "#FFD680", a=0.76)
        c.rect("mid_architecture", wx + 1.8, top + 30, 5.2, 26, "#6E463A", a=0.45)
        c.rect("lit_night", wx + 1.8, top + 30, 5.2, 26, "#6E463A", a=0.52)
        c.rect("mid_architecture", wx + 18.2, top + 30, 1.6, 26, "#2C3640")
        c.rect("lit_night", wx + 18.2, top + 30, 1.6, 26, "#2C3640", a=0.88)
        if ci < 3:
            sc_x = wx + 49.0
            c.rect("mid_architecture", sc_x - 1.2, top + 40, 2.4, 5.2, "#322A2A")
            c.ellipse("lit_night", sc_x, top + 39, 2.2, 2.6, "#FFF4C8", a=0.90)
            c.glow_halo(sc_x, top + 39, 10, "#FFE48E", "#E88232", 0.36)

    sx = mx + mw * 0.5
    for lx_s in (-54, 54):
        c.rect("mid_architecture", sx + lx_s, top - 12, 2.6, 14, "#3A3034")
    c.rect("mid_architecture", sx - 72, top - 34, 144, 28, "#9E2026", rx=3.0)
    c.rect("mid_architecture", sx - 68, top - 30, 136, 20, "#78161E", rx=1.8)
    for bi in range(13):
        bx_m = sx - 66 + bi * 11.0
        c.ellipse("mid_architecture", bx_m, top - 7.8, 1.3, 1.3, "#FFE894")
        c.ellipse("lit_night", bx_m, top - 7.8, 1.1, 1.1, "#FFFFFF", a=0.92)
    _block_neon(c, "mid_architecture", "GRAND CENTRAL", sx, top - 28.0, 0.72, 1.8, "#FFE6B0")
    _block_neon(c, "mid_architecture", "MARKET", sx, top - 20.6, 1.38, 3.6, "#FFF4CE")
    _block_neon(c, "lit_night", "GRAND CENTRAL", sx, top - 28.0, 0.72, 1.8, "#FFF6D4", a=0.90)
    _block_neon(c, "lit_night", "MARKET", sx, top - 20.6, 1.38, 3.6, "#FFFFFF", a=0.94)
    c.glow_halo(sx, top - 20, 56, "#FF6E50", "#B82228", 0.40)

    # 3 lively glowing Grand Central Market stall bays (re-stamped cleanly on lit_night!)
    c.rect("mid_architecture", mx + 16, 178, mw - 32, 54, "#2A2426")
    c.rect("lit_night", mx + 20, 182, mw - 40, 48, "#FFDA86", a=0.82)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.90)]:
        for div_x in (mx + 104, mx + 178):
            c.rect(lay, div_x - 1.8, 180, 3.6, 52, "#322624", a=al)
        # Left stall: colorful aguas frescas glass jars on counter
        c.rect(lay, mx + 26, 214, 70, 16, "#5C3C2A", a=al)
        for ji, jcol in enumerate(["#E24858", "#F4ECE0", "#68B458", "#F2A832"]):
            c.rect(lay, mx + 32 + ji * 15, 203, 8.2, 11.2, jcol, rx=1.4, a=al)
        # Center stall: ramen lanterns & cedar bar
        c.rect(lay, mx + 110, 214, 62, 16, "#6E462C", a=al)
        for lx_r in (mx + 124, mx + 141, mx + 158):
            c.ellipse(lay, lx_r, 198, 4.4, 5.8, "#C8382E", a=al)
        # Right stall: produce crates overflowing w/ citrus, greens & tomatoes
        for ci_p, pcol in enumerate(["#E89632", "#4E8248", "#D4483A", "#F2C446"]):
            cx_p = mx + 188 + ci_p * 17
            c.rect(lay, cx_p, 214, 14, 14, "#7C5234", a=al)
            c.ellipse(lay, cx_p + 7, 212.5, 5.6, 3.8, pcol, a=al)
        for px_m in (mx + 58, mx + 141, mx + 220):
            c.rect(lay, px_m - 0.6, 180, 1.2, 12, "#2A1F1D", a=al)
            c.ellipse(lay, px_m, 193, 3.8, 2.4, "#FFF6D4", a=al)
    c.scalloped_awning("mid_architecture", mx + 12, 170, 86, 10, 6, "#C44C38", "#F6ECE0", "#1E1618")
    c.scalloped_awning("mid_architecture", mx + 104, 170, 74, 10, 6, "#2E5448", "#F6ECE0", "#1E1618")
    c.scalloped_awning("mid_architecture", mx + 182, 170, 84, 10, 6, "#D89A36", "#F6ECE0", "#1E1618")


def _draw_plaza_palms_and_streetcraft(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Grand Ave Granite Plaza + Broadway Running-Bond Red-Brick Accent Band
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy - 2, 0, gy + 90, "#CFC5B8", "#A49A8E"))
    for px in range(-40, 1000, 72):
        c.poly("ground_surface", [(px, gy), (px + 38, gy), (px + 84, gy + 90), (px + 46, gy + 90)], "#E0D6C8", a=0.22)
    # Recessed running-bond Broadway brick inlay band on right side (x=632..960)
    cols = ("#A6644E", "#8E5240", "#B47258", "#7E4838")
    for row in range(3):
        by = gy + 22 + row * 7.0
        off = 9 if row % 2 else 0
        for ci in range(19):
            c.rect("ground_surface", 630 + off + ci * 18.2, by, 16.4, 5.4, cols[(ci + row * 3) % 4], a=0.68, rx=0.6)
    # Tactile granite quartz grain flecks across plaza + brick curb highlight & chalkboard easel
    for i in range(360):
        fx, fy = (i * 53 + (i % 7) * 19) % 956, gy + 2 + ((i * 29 + (i % 5) * 11) % 82)
        if not (fx >= 628 and gy + 20 <= fy <= gy + 45):
            c.rect("ground_surface", fx, fy, 3.6 + (i % 3) * 1.2, 1.4, ("#EDE4D6", "#80786E", "#B6ABA0")[i % 3], a=0.38)
    c.rect("ground_surface", 628, gy + 44.0, 332, 1.8, "#DFD2BE", a=0.72)
    c.rect("ground_surface", 0, gy + 64, PLACE_VB_W, 1.6, "#7A7066", a=0.36)
    c.poly("ground_surface", [(718, gy + 20), (722, gy + 3), (731, gy + 3), (735, gy + 20)], "#383236")
    c.rect("ground_surface", 721.5, gy + 5, 10, 10.5, "#23252A")
    for cy_l in (gy + 8, gy + 11.0, gy + 13.8):
        c.rect("ground_surface", 723.0, cy_l, 7.0, 1.0, "#EDE4D0", a=0.72)

    # Upgraded v6.2 Mexican Fan Palms (imported cleanly from us_la!)
    for bx, tx, ty, sc in [(304, 294, 44, 1.02), (334, 344, 68, 0.88), (626, 638, 46, 0.98), (946, 928, 60, 0.94)]:
        _draw_la_fan_palm(c, bx, gy, tx, ty, scale=sc)

    # Vintage DTLA Cast-Iron Double-Globe Broadway Streetlamps
    for lx in (324.0, 616.0, 654.0):
        c.poly("ground_surface", [(lx - 8, gy + 2), (lx + 8, gy + 2), (lx + 24, gy + 15), (lx + 6, gy + 17)], "#241926", a=0.22)
        c.rect("near_street", lx - 2.8, gy - 12, 5.6, 14, "#2A2B32", rx=1.2)
        c.rect("near_street", lx - 1.9, gy - 88, 3.8, 78, "#363842")
        c.rect("near_street", lx - 8.4, gy - 85, 16.8, 2.0, "#2A2B32")
        for dx_g in (-7.8, 7.8):
            c.ellipse("near_street", lx + dx_g, gy - 90, 4.2, 5.0, "#FFF4D2")
            c.ellipse("lit_night", lx + dx_g, gy - 90, 2.9, 3.5, "#FFFFFF", a=0.88)
            c.glow_halo(lx + dx_g, gy - 90, 22, "#FFE498", "#E88232", 0.42)
        c.poly("lit_night", [(lx - 10, gy - 84), (lx + 10, gy - 84), (lx + 38, gy + 24), (lx - 38, gy + 24)], grad=lin_grad(lx, gy - 84, lx, gy + 24, "#FFD880", "#E88232", 0.12, 0.0))

    # Disney Hall modern wood-and-steel granite plaza bench
    bx_b, by_b = 192.0, gy + 12.0
    c.ellipse("ground_surface", bx_b + 26, by_b + 12, 28, 3.2, "#241926", a=0.26)
    for dy_s, col_s in [(-5, "#A47248"), (-0.5, "#8E5E38"), (4.0, "#B48054")]:
        c.rect("ground_surface", bx_b, by_b + dy_s, 52, 3.4, col_s)
    for leg in (bx_b + 6, bx_b + 44):
        c.rect("ground_surface", leg, by_b - 6, 3.0, 17, "#363840")

    # Concrete olive-tree planters flanking Disney Hall & Market
    for px in (256.0, 678.0):
        c.ellipse("ground_surface", px + 14, gy + 15, 16, 3.2, "#241926", a=0.28)
        c.rect("ground_surface", px, gy + 1, 28, 13, "#D2C8BC", rx=1.4)
        c.rect("ground_surface", px - 1.5, gy - 1.2, 31, 3.0, "#EAE0D2")
        for dx, col in [(-2, "#4B6850"), (6, "#627E64"), (14, "#46624C"), (20, "#6A846C")]:
            c.ellipse("ground_surface", px + 4 + dx, gy - 4.8, 6.2, 4.8, col)

    # Metro / DASH orange transit pylon at Hill St
    px_m, py_m = 588.0, gy + 14.0
    c.rect("ground_surface", px_m, py_m - 26, 7.2, 28, "#2C3038", rx=1.0)
    c.rect("ground_surface", px_m + 0.8, py_m - 23, 5.6, 8.0, "#E87028")
    c.rect("lit_night", px_m + 1.4, py_m - 21.5, 4.4, 5.0, "#FFF2C8", a=0.78)

    # Sidewalk Market Bistro Tables + Glowing Candles & Chalkboard Easel
    for tx_c in (790.0, 846.0):
        ty_c = gy + 14.0
        c.ellipse("ground_surface", tx_c + 14, ty_c + 10, 22, 3.6, "#241926", a=0.26)
        c.rect("ground_surface", tx_c + 12.6, ty_c - 6, 2.8, 15.0, "#2E2C34")
        c.ellipse("ground_surface", tx_c + 14, ty_c - 6, 11.5, 3.2, "#F6EEE2")
        c.rect("ground_surface", tx_c + 12.8, ty_c - 10.6, 2.4, 3.8, "#FFF2C8")
        c.glow_halo(tx_c + 14, ty_c - 11.5, 10, "#FFE48A", "#E88232", 0.40)
        for cx_ch in (tx_c + 1.0, tx_c + 27.0):
            c.rect("ground_surface", cx_ch - 3.6, ty_c - 11, 7.2, 2.0, "#423C3E")
            c.rect("ground_surface", cx_ch - 3.6, ty_c - 4, 7.2, 2.2, "#5C463A")
            c.rect("ground_surface", cx_ch - 3.4, ty_c - 11, 1.5, 20.0, "#2E2C34")
            c.rect("ground_surface", cx_ch + 1.9, ty_c - 4, 1.5, 13.0, "#2E2C34")

    # Commuter bike rack w/ 2 spoked bikes right of Market
    kx, ky = 898.0, gy + 16.0
    for b_off, bcol in [(0.0, "#38948E"), (24.0, "#D85C3A")]:
        bx_k = kx + b_off
        for wx_b in (bx_k - 6.5, bx_k + 8.5):
            c.ellipse("ground_surface", wx_b, ky - 4.0, 6.2, 6.2, "#282C32")
            c.ellipse("ground_surface", wx_b, ky - 4.0, 4.4, 4.4, "#BEB4A6")
            c.beam("ground_surface", wx_b - 4.0, ky - 4.0, wx_b + 4.0, ky - 4.0, 0.7, "#565C64")
            c.beam("ground_surface", wx_b, ky - 8.0, wx_b, ky, 0.7, "#565C64")
        for x0, y0, x1, y1 in [(bx_k - 6.5, ky - 4.0, bx_k + 1.0, ky - 11.0), (bx_k + 1.0, ky - 11.0, bx_k + 8.5, ky - 4.0), (bx_k + 8.5, ky - 4.0, bx_k + 7.2, ky - 15.0)]:
            c.beam("ground_surface", x0, y0, x1, y1, 1.6, bcol)
        c.ellipse("lit_night", bx_k + 10.0, ky - 13.5, 1.3, 1.3, "#FFF4CE", a=0.88)

    for i in range(44):
        c.ellipse("ground_surface", 24 + ((i * 89 + i * i * 7) % 912), gy + 3 + ((i * 23 + i * i * 5) % 78), 2.1, 1.0, "#E4B23E" if i % 2 else "#C87A32", a=0.72)

    for sx_p, r_s, col, a0 in [(150, 82, "#FFD882", 0.26), (804, 118, "#FFD278", 0.28), (562, 52, "#FFE092", 0.18)]:
        c.ellipse("lit_night", sx_p, gy + 18, r_s, 18, grad=rad_grad(sx_p, gy + 18, r_s, col, "#E88232", a0, 0.0))


def build_la_downtown() -> dict[str, Any]:
    c = PlaceSceneCanvas(place_id="us/la/downtown", name="Downtown LA", subtitle="Disney Hall · Angels Flight · Grand Central Market", ground_y=PLACE_GROUND_Y)
    _draw_sky_and_dtla_skyline(c)
    _draw_disney_concert_hall(c)
    _draw_angels_flight_funicular(c)
    _draw_grand_central_market(c)
    _draw_plaza_palms_and_streetcraft(c)
    return c.to_scene_dict()
