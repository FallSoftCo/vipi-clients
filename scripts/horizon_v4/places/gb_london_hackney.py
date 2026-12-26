"""#117 London · Hackney — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Broadway Market, London Fields & Art Deco (shard-03):
  - Luminous East London dusk sky transitioning from slate-indigo zenith to
    soft peach-coral sunset glow, cumulus banks, cirrus streaks, crescent moon
    & twinkling stars at Blue Hour
  - Far horizon: Soft misty silhouettes of the City of London towers behind
    lush emerald London Fields parkland canopy
  - Hero landmark: Art Deco Portland-stone Hackney Town Hall inspired facade
    with stepped wings, tall bronze-mullioned windows & central lantern clock
    tower (crisp dark hands re-asserted at Blue Hour)
  - Flanking Broadway Market Victorian London stock-brick terraces: sage-green
    sourdough bakery & coffee roastery (backlit Edison pendants, artisan
    loaves) and charcoal-teal florist & vinyl shop with flower buckets
  - Foreground: Striped Broadway Market pop-up stalls beneath glowing festoon
    bulbs, classic parked commuter bicycles on Sheffield stands, sculpted
    London Plane trees (zero window bleed!) & Yorkstone market lane
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_fields(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1E2D4A", "#F2B284", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        56,
        PLACE_VB_W,
        140,
        grad=lin_grad(0, 56, 0, 196, "#AE6E7E", "#FFE2AC", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        244,
        104,
        grad=rad_grad(480, 126, 244, "#FFF2CE", "#DA8464", 0.44, 0.0),
    )
    c.cirrus_streak(192, 20, 174, 2.8, "#FFE4C8", 0.24)
    c.cirrus_streak(736, 22, 184, 3.0, "#ECC2D2", 0.26)
    c.cumulus_bank(312, 42, 146, 13, "#5E628A", "#C48A94", "#FAD8B2", a=0.38, seed=29)
    c.cumulus_bank(674, 38, 160, 14, "#525880", "#B8808C", "#F6CCA6", a=0.38, seed=52)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 16, "#FFF2C8", "#E6B478", 0.26)
    for i in range(30):
        sx = 22 + ((i * 239 + (i % 5) * 37 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Misty distant City of London skyline silhouette peeking past London Fields
    for bx_s, bw_s, bh_s in [
        (246, 22, 48),
        (272, 18, 62),
        (296, 26, 44),
        (634, 24, 52),
        (662, 19, 68),
        (686, 28, 42),
    ]:
        c.rect("far_horizon", bx_s, 188 - bh_s, bw_s, bh_s, "#6E748A", a=0.58)
        for wy_s in range(194 - bh_s, 180, 10):
            for wx_s in range(int(bx_s + 4), int(bx_s + bw_s - 4), 7):
                if (wx_s + wy_s) % 3 == 0:
                    c.rect("lit_night", wx_s, wy_s, 2.8, 3.6, "#FFE2A2", a=0.38)
    # Gherkin-inspired soft curved glass silhouette on right skyline
    c.path("far_horizon", "M716,188Q714,132,726,118Q738,132,736,188Z", "#626E84", a=0.62)

    # Lush emerald London Fields parkland canopy stretching across midground
    c.path("far_horizon", "M210,192Q350,152,480,156Q610,152,750,192Z", "#3B6446", a=0.88)
    for i in range(44):
        tx_p = 224 + ((i * 29 + (i // 4) * 11) % 512)
        ty_p = 166 + ((i * 11) % 24)
        c.ellipse(
            "far_horizon",
            tx_p,
            ty_p,
            12 + (i % 3) * 3,
            7.8,
            "#2D5438" if i % 3 == 0 else ("#3F704A" if i % 2 else "#5A8E5C"),
            a=0.88,
        )
    # Quiet lawn strip visible along park edge
    c.rect("mid_water", 224, 190, 512, 42, grad=lin_grad(224, 190, 224, 232, "#467248", "#2B4A32"))
    # Lush London Fields wildflower tufts & grass blades along meadow edge
    for i in range(42):
        gx_l = 232 + ((i * 41) % 496)
        gy_l = 194 + ((i * 7) % 20)
        c.rect("mid_water", gx_l, gy_l, 8 + (i % 3) * 4, 1.4, "#6EA264" if i % 2 else "#2A4A30", a=0.40)
        if i % 3 == 0:
            c.ellipse("mid_water", gx_l + 3, gy_l - 1.5, 2.0, 1.6, "#F8E074" if i % 2 else "#FAF4EA", a=0.78)


def _draw_art_deco_town_hall(c: PlaceSceneCanvas) -> None:
    # Art Deco Portland-stone Hackney Town Hall inspired centerpiece (cx=480)
    cx = 480.0
    # Symmetrical low flanking Art Deco wings
    c.rect("mid_landmark", cx - 108, 128, 216, 66, grad=lin_grad(cx - 108, 128, cx + 108, 128, "#F2E9D6", "#C8BCA8"))
    c.rect("mid_landmark", cx - 110, 124, 220, 4.5, "#FAF5EA")
    c.rect("mid_landmark", cx - 108, 134, 216, 2.2, "#9E9280", a=0.65)
    # Tall vertical bronze-trimmed Art Deco window bays along both wings
    for wx_o in (-94, -72, -50, 36, 58, 80):
        c.rect("mid_landmark", cx + wx_o, 140, 14, 42, "#2A3642")
        c.rect("lit_night", cx + wx_o + 1.2, 141.2, 11.6, 39.6, "#FFE29C", a=0.72)
        for ln in ("mid_landmark", "lit_night"):
            c.rect(ln, cx + wx_o + 6.4, 140, 1.2, 42, "#6E5A42")
            for ry_w in (153, 167):
                c.rect(ln, cx + wx_o, ry_w, 14, 1.1, "#6E5A42")
    # Stepped central civic pavilion rising behind wings
    c.rect("mid_landmark", cx - 32, 92, 64, 102, grad=lin_grad(cx - 32, 92, cx + 32, 92, "#F6EFE0", "#C6BA9E"))
    c.rect("mid_landmark", cx - 35, 88, 70, 4.5, "#FCF8EE")
    c.rect("mid_landmark", cx - 22, 64, 44, 26, "#EAE0CC")
    c.rect("mid_landmark", cx - 24, 61, 48, 3.6, "#FAF5EA")
    # Bronze-capped Art Deco clock turret & glowing lantern finial
    c.rect("mid_landmark", cx - 10, 44, 20, 18, "#4E6862")
    c.rect("lit_night", cx - 6.8, 47, 13.6, 12, "#FFF2C0", a=0.90)
    c.glow_halo(cx, 53, 16, "#FFE6A2", "#E69A50", 0.30)
    c.poly("mid_landmark", [(cx - 11.5, 44), (cx, 32), (cx + 11.5, 44)], "#3B524E")
    c.rect("mid_landmark", cx - 0.8, 22, 1.6, 12, "#384644")
    # Central bronze civic clock face (re-asserted crisp dark hands on lit_night!)
    cy_c = 76.0
    c.ellipse("mid_landmark", cx, cy_c, 9.6, 9.6, "#7A6242")
    c.ellipse("mid_landmark", cx, cy_c, 7.8, 7.8, "#FFF8E4")
    c.ellipse("lit_night", cx, cy_c, 7.8, 7.8, "#FFF0BE", a=0.95)
    for ln in ("mid_landmark", "lit_night"):
        c.rect(ln, cx - 0.7, cy_c - 5.2, 1.4, 5.6, "#1E2022")
        c.rect(ln, cx, cy_c - 0.6, 5.2, 1.2, "#1E2022")
        c.ellipse(ln, cx, cy_c, 1.1, 1.1, "#8A6A38")
    # Central grand Art Deco doorway portico & glowing glass transom
    c.rect("mid_landmark", cx - 18, 152, 36, 42, "#383430")
    c.rect("lit_night", cx - 14, 156, 28, 34, "#FFD888", a=0.78)
    for ln in ("mid_landmark", "lit_night"):
        c.rect(ln, cx - 0.9, 156, 1.8, 38, "#6E5A42")
        c.rect(ln, cx - 14, 168, 28, 1.5, "#6E5A42")
    # Fluted Art Deco side pilasters & stepped Portland-stone terrace entrance steps
    for pl_x in (cx - 28, cx + 22):
        c.rect("mid_landmark", pl_x, 96, 6.0, 96, "#FAF5EA", a=0.75)
        c.rect("mid_landmark", pl_x + 2.4, 96, 1.2, 96, "#A69882", a=0.45)
    # Recessed ashlar masonry horizontal bands across wings & central pavilion
    for sy_a in range(138, 188, 8):
        c.rect("mid_landmark", cx - 106, sy_a, 212, 1.0, "#B8AB96", a=0.32)
    for fi_h in range(44):
        c.rect("mid_landmark", cx - 102 + ((fi_h * 29) % 204), 130 + ((fi_h * 11) % 58), 4.6, 1.3, "#FFFBF2" if fi_h % 2 else "#8F826E", a=0.28)
    # Art Deco stepped parapet chevrons & bronze torchère sconces flanking entrance
    for ch_i in range(7):
        ox_c = cx - 96 + ch_i * 32
        c.rect("mid_landmark", ox_c - 6, 121.5, 12, 2.8, "#E8DEC8")
        c.rect("mid_landmark", ox_c - 3.5, 119.5, 7, 2.2, "#FAF5EA")
    for tx_d in (cx - 24, cx + 24):
        c.rect("mid_landmark", tx_d - 1.5, 162, 3.0, 22, "#463E38")
        c.ellipse("mid_landmark", tx_d, 159, 3.2, 4.2, "#FFF2C4")
        c.ellipse("lit_night", tx_d, 159, 3.6, 4.6, "#FFE6A2", a=0.92)
        c.glow_halo(tx_d, 159, 12, "#FFE090", "#E89242", 0.28)
    # Twin stepped limestone entrance stairs
    for st_i in range(3):
        c.rect("mid_landmark", cx - 22 - st_i * 4, 188 + st_i * 2.4, 44 + st_i * 8, 2.4, "#DED4C2" if st_i % 2 else "#C8BCA8")


def _draw_broadway_market_terraces(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT: Warm London stock-brick Sourdough Bakery & Coffee Roastery (x=6..226)
    lx, lw, ltop = 6.0, 220.0, 78.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#B89A70", "#866E4E"))
    for bi in range(74):
        c.rect("mid_architecture", lx + 6 + ((bi * 29) % 206), ltop + 8 + ((bi * 13) % 74), 6.2, 2.2, "#CFAF84" if bi % 2 else "#6A543B", a=0.34)
    c.poly("mid_architecture", [(lx - 2, ltop), (lx + 12, ltop - 22), (lx + lw - 12, ltop - 22), (lx + lw + 2, ltop)], grad=lin_grad(lx, ltop - 22, lx, ltop, "#4A5666", "#2E3642"))
    for ch_x in (lx + 26, lx + lw - 40):
        c.rect("mid_architecture", ch_x, ltop - 34, 14, 13, "#9E7E5A")
        c.rect("mid_architecture", ch_x + 2, ltop - 39, 3.4, 5.5, "#B8664C")
        c.rect("mid_architecture", ch_x + 8.6, ltop - 39, 3.4, 5.5, "#B8664C")
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#F2E9D6", "#FFFDF4", "#76644E")
    for wy_l in (ltop + 16, ltop + 54):
        for wx_l in (lx + 22, lx + 88, lx + 154):
            c.rect("mid_architecture", wx_l - 2, wy_l - 2, 40, 32, "#F6EFE0")
            c.rect("mid_architecture", wx_l, wy_l, 36, 28, "#22303C")
            c.rect("lit_night", wx_l + 1.4, wy_l + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_l + 17.2, wy_l, 1.5, 28, "#362822")
                c.rect(ln, wx_l, wy_l + 13, 36, 1.3, "#362822")
    # Sage-green Sourdough Bakery frontage with rustic golden loaves
    c.rect("mid_architecture", lx + 8, gy - 58, lw - 16, 58, "#386454")
    c.rect("mid_architecture", lx + 14, gy - 50, lw - 28, 36, "#543E2E")
    c.rect("lit_night", lx + 14, gy - 50, lw - 28, 36, "#FFD888", a=0.80)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#284A3E" if ln == "mid_architecture" else "#1E1614")
        for li_b, lc in enumerate(["#E2A44C", "#CE8438", "#F0C86E", "#BA7030", "#E8AE52"]):
            c.ellipse(ln, lx + 30 + li_b * 21, gy - 22, 6.8, 4.2, lc)
        c.rect(ln, lx + 148, gy - 46, 30, 32, "#284A3E")
        c.rect(ln, lx + 154, gy - 42, 18, 16, "#FFE6A4", a=0.88)
    for lp_x in (lx + 42, lx + 88, lx + 130):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 4, gy - 72, lw - 8, 14, 10, "#386454", "#F8F2E4", "#18241E")

    # RIGHT: Terracotta-brick Hackney Florist & Vinyl Shop (x=734..954)
    rx, rw, rtop = 734.0, 220.0, 80.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#A85642", "#76382E"))
    for bi in range(74):
        c.rect("mid_architecture", rx + 6 + ((bi * 29) % 206), rtop + 8 + ((bi * 13) % 74), 6.2, 2.2, "#C26E56" if bi % 2 else "#602A22", a=0.34)
    c.poly("mid_architecture", [(rx - 2, rtop), (rx + 12, rtop - 22), (rx + rw - 12, rtop - 22), (rx + rw + 2, rtop)], grad=lin_grad(rx, rtop - 22, rx, rtop, "#4E5A6A", "#303844"))
    for ch_x in (rx + 26, rx + rw - 40):
        c.rect("mid_architecture", ch_x, rtop - 34, 14, 13, "#964638")
        c.rect("mid_architecture", ch_x + 2, rtop - 39, 3.4, 5.5, "#C27256")
        c.rect("mid_architecture", ch_x + 8.6, rtop - 39, 3.4, 5.5, "#C27256")
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#EFE6D4", "#FFFBF2", "#7C6E60")
    for wy_r in (rtop + 16, rtop + 54):
        for wx_r in (rx + 22, rx + 88, rx + 154):
            c.rect("mid_architecture", wx_r - 2, wy_r - 2, 40, 32, "#EFE6D4")
            c.rect("mid_architecture", wx_r, wy_r, 36, 28, "#22303C")
            c.rect("lit_night", wx_r + 1.4, wy_r + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_r + 17.2, wy_r, 1.5, 28, "#362822")
                c.rect(ln, wx_r, wy_r + 13, 36, 1.3, "#362822")
    # Deep charcoal-teal Florist & Vinyl frontage
    c.rect("mid_architecture", rx + 8, gy - 58, rw - 16, 58, "#243E46")
    c.rect("mid_architecture", rx + 14, gy - 50, rw - 28, 36, "#4A3A30")
    c.rect("lit_night", rx + 14, gy - 50, rw - 28, 36, "#FFD888", a=0.78)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#1A2E34" if ln == "mid_architecture" else "#1E1616")
        for vi in range(5):
            c.ellipse(ln, rx + 30 + vi * 20, gy - 26, 6.2, 6.2, "#1C1E22")
            c.ellipse(ln, rx + 30 + vi * 20, gy - 26, 2.2, 2.2, ["#E85C4E", "#F2C448", "#62B6A8", "#D4789C", "#E88C44"][vi])
        c.rect(ln, rx + 148, gy - 46, 30, 32, "#1A2E34")
        c.rect(ln, rx + 154, gy - 42, 18, 16, "#FFE6A4", a=0.88)
    for lp_x in (rx + 42, rx + 88, rx + 130):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 4, gy - 72, rw - 8, 14, 10, "#862E3C", "#F8F2E4", "#1E1618")


def _draw_market_stalls_bikes_and_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Overflowing zinc flower buckets standing beside the florist frontage
    for fx_b, fl_col in [(752, "#F2C848"), (770, "#E05A6E"), (788, "#C89CE2")]:
        c.poly("near_street", [(fx_b - 5.2, gy - 12), (fx_b + 5.2, gy - 12), (fx_b + 4.0, gy), (fx_b - 4.0, gy)], "#8A949A")
        c.ellipse("near_street", fx_b, gy - 15, 6.2, 4.2, "#386A42")
        for bi_f in (-3, 0, 3):
            c.ellipse("near_street", fx_b + bi_f, gy - 18 + abs(bi_f) * 0.4, 2.6, 2.4, fl_col)

    # Cozy Broadway Market stalls framing London Fields meadow edge
    for sx_m, c_a, c_b in [(274, "#8E323C", "#F8F2E2"), (620, "#245C52", "#F8EED8")]:
        c.rect("near_street", sx_m, gy - 34, 2.8, 34, "#4A3628")
        c.rect("near_street", sx_m + 62, gy - 34, 2.8, 34, "#4A3628")
        c.rect("near_street", sx_m + 3, gy - 18, 59, 18, "#724C34")
        c.rect("near_street", sx_m + 3, gy - 20, 59, 2.6, "#CAA87A")
        for gi in range(5):
            c.rect("near_street", sx_m + 8 + gi * 10.2, gy - 26, 7.0, 6.0, ["#E8B648", "#3B7A8C", "#D45848", "#588C54", "#98588E"][gi])
        c.scalloped_awning("near_street", sx_m - 3, gy - 44, 71, 11, 6, c_a, c_b, "#1E1618")

    # Warm festoon lights arching cleanly above Broadway Market stalls
    for sx_s, ex_s in [(262, 358), (608, 704)]:
        for bi in range(8):
            t = bi / 7.0
            bx_f = sx_s + t * (ex_s - sx_s)
            by_f = gy - 48 + math.sin(t * math.pi) * 8.0
            c.ellipse("near_street", bx_f, by_f, 1.8, 1.8, "#FFF2C4")
            c.ellipse("lit_night", bx_f, by_f, 2.2, 2.2, "#FFE498", a=0.94)
            c.glow_halo(bx_f, by_f, 7, "#FFD884", "#E68E40", 0.22)

    # Classic parked East London commuter bicycle on Sheffield hoop stand (x=384)
    bx_k, by_k = 394.0, gy - 1.0
    for wx_k in (bx_k - 14, bx_k + 14):
        c.ellipse("near_street", wx_k, by_k - 8, 8.2, 8.2, "#24282C")
        c.ellipse("near_street", wx_k, by_k - 8, 6.4, 6.4, "#467248")
        c.ellipse("near_street", wx_k, by_k - 8, 1.4, 1.4, "#B8B4AC")
    c.poly("near_street", [(bx_k - 14, by_k - 8), (bx_k - 2, by_k - 20), (bx_k + 10, by_k - 20), (bx_k + 14, by_k - 8), (bx_k + 10, by_k - 18), (bx_k - 2, by_k - 18)], "#2C6E76")
    c.rect("near_street", bx_k - 7, by_k - 23.5, 8.0, 2.2, "#5E3A26")
    c.rect("near_street", bx_k + 7, by_k - 24.0, 5.5, 1.8, "#2A2A2C")

    # Sculpted London Plane trees positioned in park opening (zero window overlap!)
    c.botanical_tree(248, gy, 114, 24, 19, "#2A563C", "#488454", "#76B672", "#A8DC96", seed=27)
    c.botanical_tree(714, gy, 116, 24, 19, "#7C6220", "#AE8C32", "#DAB64C", "#F6DC80", seed=43)

    # Ornate wrought-iron Hackney street lamps casting warm Blue-Hour pools
    for lx in (356, 604):
        c.rect("near_street", lx - 1.6, 152, 3.2, gy - 152, "#1E262A")
        c.poly("near_street", [(lx - 4.4, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.4, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#1E262A")
        c.ellipse("lit_night", lx, 148, 4.2, 4.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 154), (lx + 7, 154), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)

    # Hand-laid Yorkstone & brick-kerb Broadway Market lane
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#A8A096", "#6A645E"))
    stone_cols = ["#B8B0A4", "#948C84", "#C6BEB0", "#827A72"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 28 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F2ECE0", a=0.22)
            x_cur += w
            idx += 1
    for px_w, pw_w, py_w in [(356, 48, gy + 28), (604, 48, gy + 30)]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.0, "#FFD888", a=0.18)
    for i in range(520):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F4EEE2" if i % 2 else "#3E3A36", a=0.20)


def build_hackney() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/london/hackney",
        "Hackney",
        "Broadway Market · London Fields · Art Deco Hall · Florist & Bakery",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_fields(c)
    _draw_art_deco_town_hall(c)
    _draw_broadway_market_terraces(c)
    _draw_market_stalls_bikes_and_lane(c)
    return c.to_scene_dict()
