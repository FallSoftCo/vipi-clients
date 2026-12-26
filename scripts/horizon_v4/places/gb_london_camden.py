"""#115 London · Camden Town — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Camden Lock, Narrowboats & High Street (shard-03):
  - Luminous London indie twilight sky transitioning from indigo zenith to
    warm plum-rose & soft amber horizon glow, cumulus banks, crescent moon
    & twinkling stars at Blue Hour
  - Far horizon: Victorian brick railway viaduct arches, Camden Stables roofs
    & distant iron gasometer frame silhouette
  - Hero landmark: Iconic Camden Lock iron-and-brick canal bridge spanning
    Regent's Canal with classic dark-green girder paneling, brick abutments,
    black-and-white wooden lock balance beams & bright emerald-and-crimson
    painted canal narrowboat moored with glowing portholes & roof geraniums
  - Unmistakable eccentric Camden High Street flanking facades: turquoise
    vinyl record shop with giant 3D rooftop LP relief, tangerine vintage boot
    shop with sculpted crimson boot icon, royal-plum live music hall with
    marquee bulbs & mustard-ochre market tea/bookshop
  - Foreground: Striped Camden Market stalls under glowing warm festoon lights,
    black cast-iron canal bollards, weeping canal-side willow clear of window
    glow, and irregular blue-granite Victorian towpath setts with wet puddles
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_viaduct(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1E2646", "#EFA682", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        58,
        PLACE_VB_W,
        138,
        grad=lin_grad(0, 58, 0, 196, "#A65C78", "#FFDAA6", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        244,
        104,
        grad=rad_grad(480, 126, 244, "#FFF0CE", "#D47864", 0.44, 0.0),
    )
    c.cirrus_streak(190, 20, 176, 2.8, "#FFE2CC", 0.24)
    c.cirrus_streak(732, 22, 184, 3.0, "#ECC0D4", 0.26)
    c.cumulus_bank(316, 42, 146, 13, "#5C5886", "#C27E92", "#F8D2B0", a=0.38, seed=18)
    c.cumulus_bank(674, 38, 160, 14, "#504E7C", "#B4748A", "#F4C8A6", a=0.38, seed=43)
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
        sx = 22 + ((i * 227 + (i % 5) * 39 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 21 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Distant Victorian brick railway viaduct & iconic Camden iron gasometer frame
    gx_g, gy_g, gw_g, gh_g = 626.0, 114.0, 62.0, 68.0
    for col_i in range(5):
        cx_g = gx_g + col_i * (gw_g / 4.0)
        c.rect("far_horizon", cx_g - 1.4, gy_g, 2.8, gh_g, "#4A5266", a=0.68)
    for row_i in range(4):
        ry_g = gy_g + row_i * 17
        c.rect("far_horizon", gx_g, ry_g, gw_g, 2.2, "#4A5266", a=0.66)
    c.ellipse("far_horizon", gx_g + gw_g * 0.5, gy_g + 46, 26, 20, "#687082", a=0.45)

    # Background brick Camden Stables terrace & railway arches
    c.rect("far_horizon", 242, 134, 476, 52, "#7A4C44", a=0.80)
    for i in range(8):
        ax_v = 266 + i * 54
        c.path("far_horizon", f"M{ax_v - 18},186Q{ax_v},146,{ax_v + 18},186Z", "#3C3642", a=0.72)
    # Warm distant Roundhouse-inspired low domed roof peeking behind viaduct
    c.path("far_horizon", "M284,134Q346,96,408,134Z", "#5A4848", a=0.78)
    c.rect("far_horizon", 336, 98, 20, 14, "#4E3E40", a=0.78)
    c.rect("lit_night", 339, 102, 14, 7, "#FFD888", a=0.68)
    # Distant brick chimney stack & loft gables
    c.rect("far_horizon", 516, 86, 12, 48, "#6E443C", a=0.80)
    c.rect("far_horizon", 514, 83, 16, 4.0, "#8E5A4E", a=0.82)
    for hx_f, hw_f, hh_f in [(434, 44, 28), (540, 48, 34), (590, 38, 24)]:
        c.rect("far_horizon", hx_f, 134 - hh_f, hw_f, hh_f, "#8E5A4C", a=0.76)
        c.poly("far_horizon", [(hx_f - 2, 134 - hh_f), (hx_f + hw_f * 0.5, 120 - hh_f), (hx_f + hw_f + 2, 134 - hh_f)], "#444854", a=0.82)

    # Shimmering Regent's Canal water strip (visible below lock bridge, above towpath kerb!)
    c.rect("mid_water", 0, 184, PLACE_VB_W, 48, grad=lin_grad(0, 184, 0, 232, "#244A54", "#152D36"))
    for gi in range(56):
        gx_w = 248 + ((gi * 47) % 464)
        gy_w = 198 + ((gi * 5) % 16)
        c.rect("mid_water", gx_w, gy_w, 11 + (gi % 4) * 5, 1.2, "#B8D6DC" if gi % 2 else "#FFDCA0", a=0.34)
        c.rect("lit_night", gx_w + 1.5, gy_w, 9 + (gi % 3) * 5, 1.1, "#FFD07C", a=0.34)


def _draw_camden_lock_and_narrowboat(c: PlaceSceneCanvas) -> None:
    # Classic Camden Lock brick bridge abutments & iconic dark-green iron girder (on near_street!)
    c.rect("mid_landmark", 242, 146, 476, 42, grad=lin_grad(242, 146, 242, 188, "#8E4B3E", "#5A2E28"))
    for bi in range(60):
        c.rect("mid_landmark", 248 + ((bi * 31) % 462), 150 + ((bi * 11) % 34), 7.5, 2.5, "#A86250" if bi % 2 else "#4A221E", a=0.36)
    # Central arched canal bridge opening revealing calm water + distant viaduct
    c.path("mid_landmark", "M348,188Q480,148,612,188Z", "#1B3440")
    c.path("near_street", "M340,188Q480,142,620,188L620,180L340,180Z", "#264B42")
    # Iconic Camden Lock cream-trimmed cast-iron girder & diamond emblem across bridge
    c.rect("near_street", 246, 134, 468, 22, "#1D443B")
    c.rect("near_street", 244, 131, 472, 4.0, "#EAE0CC")
    c.rect("near_street", 244, 155, 472, 3.0, "#D4C8B4")
    # Bold geometric Camden Lock signboard bar (cream border + clean graphic panels)
    c.rect("near_street", 386, 137, 188, 16, "#17362E")
    c.rect("near_street", 388, 138.5, 184, 1.4, "#F2E8D4")
    c.rect("near_street", 388, 150.5, 184, 1.4, "#F2E8D4")
    # Crisp geometric lineless block lettering reading "CAMDEN LOCK" across the iconic green girder!
    _letters: dict[str, list[tuple[float, float, float, float]]] = {
        "C": [(0, 0, 1.0, 0.22), (0, 0.78, 1.0, 0.22), (0, 0, 0.28, 1.0)],
        "A": [(0, 0.18, 0.26, 0.82), (0.74, 0.18, 0.26, 0.82), (0.14, 0, 0.72, 0.22), (0.16, 0.48, 0.68, 0.20)],
        "M": [(0, 0, 0.24, 1.0), (0.76, 0, 0.24, 1.0), (0.24, 0.12, 0.18, 0.34), (0.58, 0.12, 0.18, 0.34), (0.40, 0.30, 0.20, 0.30)],
        "D": [(0, 0, 0.26, 1.0), (0.24, 0, 0.56, 0.20), (0.24, 0.80, 0.56, 0.20), (0.72, 0.16, 0.26, 0.68)],
        "E": [(0, 0, 0.26, 1.0), (0, 0, 0.96, 0.20), (0, 0.41, 0.78, 0.18), (0, 0.80, 0.96, 0.20)],
        "N": [(0, 0, 0.24, 1.0), (0.76, 0, 0.24, 1.0), (0.24, 0.16, 0.18, 0.28), (0.42, 0.36, 0.18, 0.28), (0.58, 0.56, 0.18, 0.28)],
        "L": [(0, 0, 0.28, 1.0), (0, 0.78, 0.96, 0.22)],
        "O": [(0, 0.12, 0.26, 0.76), (0.74, 0.12, 0.26, 0.76), (0.14, 0, 0.72, 0.20), (0.14, 0.80, 0.72, 0.20)],
        "K": [(0, 0, 0.26, 1.0), (0.26, 0.40, 0.32, 0.20), (0.56, 0.02, 0.26, 0.40), (0.56, 0.58, 0.26, 0.42)],
    }
    text_str = "CAMDEN LOCK"
    cur_x = 411.2
    lh = 8.4
    ly_t = 141.1
    for ch in text_str:
        if ch == " ":
            cur_x += 9.5
            continue
        lw_c = 11.0 if ch == "M" else 9.0
        for rx_l, ry_l, rw_l, rh_l in _letters[ch]:
            c.rect("near_street", cur_x + rx_l * lw_c, ly_t + ry_l * lh, rw_l * lw_c, rh_l * lh, "#F8F2E2")
            c.rect("lit_night", cur_x + rx_l * lw_c, ly_t + ry_l * lh, rw_l * lw_c, rh_l * lh, "#FFF2C8", a=0.78)
        cur_x += lw_c + 4.0

    # Classic black-and-white painted wooden canal lock balance beams flanking the arch opening
    for bx_lk, dir_s in [(336, 1), (624, -1)]:
        c.rect("near_street", bx_lk, 166, dir_s * 34, 6.0, "#1E2224")
        c.rect("near_street", bx_lk + (dir_s * 21 if dir_s > 0 else -34), 166, 13, 6.0, "#F6F2EA")
        c.rect("near_street", bx_lk - 3.5, 160, 7, 28, "#222628")

    # Hero narrowboat moored cleanly along Regent's Canal foreground (x=378..576, y=176..210)
    nx, ny, nw = 378.0, 180.0, 196.0
    # Emerald hull with crimson gunwale stripe & golden brass bow trim
    c.poly("near_street", [(nx - 8, ny + 14), (nx + 8, ny + 8), (nx + nw - 8, ny + 8), (nx + nw + 10, ny + 14), (nx + nw, ny + 26), (nx, ny + 26)], "#1D5242")
    c.rect("near_street", nx + 4, ny + 12.5, nw - 8, 2.8, "#B82E34")
    c.rect("near_street", nx + 4, ny + 18.0, nw - 8, 1.8, "#E8BC5E")
    # Cozy cabin superstructure painted warm crimson-burgundy with cream coachline
    c.rect("near_street", nx + 24, ny - 6, nw - 48, 15.5, "#9C2A32", rx=2.4)
    c.rect("near_street", nx + 24, ny - 8.2, nw - 48, 3.0, "#244A3E", rx=1.2)
    c.rect("near_street", nx + 28, ny - 1.5, nw - 56, 1.0, "#F4E6C8")
    # Glowing brass-rimmed cabin portholes & stern cabin window
    for px_b in (nx + 42, nx + 74, nx + 106, nx + 138):
        c.ellipse("near_street", px_b, ny + 1.8, 4.6, 4.6, "#D8AA4C")
        c.ellipse("near_street", px_b, ny + 1.8, 3.4, 3.4, "#243440")
        c.ellipse("lit_night", px_b, ny + 1.8, 3.2, 3.2, "#FFE498", a=0.92)
        c.glow_halo(px_b, ny + 1.8, 9, "#FFE090", "#E89242", 0.24)
    # Cozy stacked stove chimney & potted geranium boxes on narrowboat roof
    c.rect("near_street", nx + 122, ny - 19, 5.2, 11.5, "#26282A")
    c.rect("near_street", nx + 121.2, ny - 20.5, 6.8, 2.4, "#C89B44")
    for rx_p in (nx + 52, nx + 86):
        c.rect("near_street", rx_p, ny - 12.2, 14, 4.5, "#7A4832")
        for fi in range(3):
            c.ellipse("near_street", rx_p + 2.8 + fi * 4.2, ny - 13.8, 3.0, 2.4, "#3A7448")
            c.ellipse("near_street", rx_p + 2.8 + fi * 4.2, ny - 15.2, 1.8, 1.6, "#D8424A")


def _draw_camden_shopfronts(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT BLOCK: Turquoise Vinyl Shop (x=6..124) + Tangerine Vintage Boot Shop (x=126..242)
    shops_left = [
        (6.0, 118.0, 82.0, "#C46A52", "#1C7A82", "#145A62", "#E84852", "vinyl"),
        (124.0, 118.0, 90.0, "#9E5860", "#D65A38", "#9E3C24", "#F4C244", "boot"),
    ]
    # RIGHT BLOCK: Royal-Plum Live Music Hall (x=718..836) + Mustard Tea & Bookshop (x=836..954)
    shops_right = [
        (718.0, 118.0, 76.0, "#4B365E", "#6E2846", "#46182C", "#F6C852", "music"),
        (836.0, 118.0, 86.0, "#C89E4A", "#2C5E50", "#1E4238", "#F4ECE0", "books"),
    ]
    for bx, bw, btop, wall_hi, shop_col, aw_dark, accent, kind in shops_left + shops_right:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, wall_hi, "#2E2630"))
        for fi in range(36):
            c.rect("mid_architecture", bx + 5 + ((fi * 23) % 108), btop + 8 + ((fi * 13) % 92), 4.6, 1.6, "#FFF4E4" if fi % 2 else "#1C1418", a=0.26)
        # Parapet cornice & terracotta chimneys
        c.cornice_dentils("mid_architecture", bx - 1.5, btop - 3, bw + 3, 5.5, "#F2E6D2", "#FFFBF0", "#685C54")
        c.rect("mid_architecture", bx + 16, btop - 18, 13, 16, "#7A483E")
        c.rect("mid_architecture", bx + 18, btop - 23, 3.2, 5.2, "#B8664C")
        c.rect("mid_architecture", bx + 24, btop - 23, 3.2, 5.2, "#B8664C")
        # Upper Victorian sash windows with crisp mullions
        for wy_u in (btop + 16, btop + 52):
            for wx_u in (bx + 16, bx + 68):
                c.rect("mid_architecture", wx_u - 2, wy_u - 2, 36, 28, "#F2E8D6")
                c.rect("mid_architecture", wx_u, wy_u, 32, 24, "#24303C")
                c.rect("lit_night", wx_u + 1.2, wy_u + 1.2, 29.6, 21.6, "#FFE29C", a=0.78)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx_u + 15.2, wy_u, 1.6, 24, "#362822")
                    c.rect(ln, wx_u, wy_u + 11.4, 32, 1.4, "#362822")

        # Vivid painted eccentric ground-floor Camden shopfront
        c.rect("mid_architecture", bx + 4, gy - 58, bw - 8, 58, shop_col)
        c.rect("mid_architecture", bx + 10, gy - 48, bw - 20, 34, "#4A362C")
        c.rect("lit_night", bx + 10, gy - 48, bw - 20, 34, "#FFD888", a=0.80)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 10, gy - 14, bw - 20, 14, aw_dark if ln == "mid_architecture" else "#1E1616")
            if kind == "books":
                for bi in range(6):
                    c.rect(ln, bx + 16 + bi * 9.5, gy - 32 + (bi % 2) * 2, 6.4, 16 - (bi % 2) * 2, ["#C8483E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
            elif kind == "vinyl":
                for vi in range(4):
                    c.ellipse(ln, bx + 22 + vi * 15, gy - 26, 6.2, 6.2, "#1C1E22")
                    c.ellipse(ln, bx + 22 + vi * 15, gy - 26, 2.2, 2.2, accent)
            c.rect(ln, bx + 78, gy - 46, 24, 32, aw_dark)
            c.rect(ln, bx + 82, gy - 42, 16, 16, "#FFE6A4", a=0.88)
        for lp_x in (bx + 26, bx + 54):
            c.ellipse("lit_night", lp_x, gy - 38, 2.8, 2.6, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 38, 9, "#FFE498", "#E69242", 0.28)
        c.scalloped_awning("mid_architecture", bx + 2, gy - 70, bw - 4, 13, 6, aw_dark, "#F8F2E4", "#181416")

        # Iconic sculpted 3D Camden High Street rooftop signage reliefs!
        cx_s = bx + bw * 0.5
        if kind == "vinyl":
            c.ellipse("mid_architecture", cx_s, btop - 12, 22, 22, "#1E2226")
            c.ellipse("mid_architecture", cx_s, btop - 12, 17, 17, "#2C3238")
            c.ellipse("mid_architecture", cx_s, btop - 12, 7.5, 7.5, accent)
            c.ellipse("mid_architecture", cx_s, btop - 12, 2.0, 2.0, "#F8F2E4")
        elif kind == "boot":
            # Sculpted vintage punk lace-up boot with lug sole, heel notch & brass eyelets
            c.poly("mid_architecture", [(cx_s - 12, btop - 29), (cx_s + 2, btop - 29), (cx_s + 2, btop - 12), (cx_s + 21, btop - 9.5), (cx_s + 21, btop - 2), (cx_s - 13, btop - 2)], "#C42E36")
            c.rect("mid_architecture", cx_s - 13, btop - 5.2, 34, 3.2, "#1E1A1C")
            c.rect("mid_architecture", cx_s - 2, btop - 5.2, 4.5, 2.2, "#9E5860")
            c.rect("mid_architecture", cx_s - 13, btop - 6.4, 34, 1.3, "#E8C052")
            for ei in range(4):
                c.ellipse("mid_architecture", cx_s + 0.5, btop - 24.5 + ei * 3.8, 1.3, 1.3, "#F8E8B8")
        elif kind == "music":
            # Glowing marquee bulb border along music hall cornice!
            for mi in range(9):
                mx_b = bx + 11 + mi * 12
                c.ellipse("mid_architecture", mx_b, btop + 6, 2.2, 2.2, "#F8D264")
                c.ellipse("lit_night", mx_b, btop + 6, 2.6, 2.6, "#FFF2B2", a=0.95)
            # Sculpted sunburst guitar crest above parapet
            c.ellipse("mid_architecture", cx_s, btop - 12, 12, 10, "#E0483E")
            c.rect("mid_architecture", cx_s - 2.0, btop - 34, 4.0, 24, "#E8C468")
            c.rect("mid_architecture", cx_s - 3.6, btop - 38, 7.2, 5.2, "#242228")


def _draw_market_stalls_and_towpath(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Granite canal towpath parapet & striped Camden Market pop-up stalls
    c.rect("near_street", 242, gy - 14, 476, 14, grad=lin_grad(242, gy - 14, 242, gy, "#8A827A", "#58524E"))
    c.rect("near_street", 240, gy - 17, 480, 3.5, "#D8D0C4")

    # Cozy flanking Camden Market stalls (clear of central narrowboat!)
    for sx_m, c_a, c_b in [(262, "#C43E46", "#F8F2E2"), (626, "#1E6C72", "#F8EED8")]:
        c.rect("near_street", sx_m, gy - 34, 3.0, 34, "#4A3628")
        c.rect("near_street", sx_m + 66, gy - 34, 3.0, 34, "#4A3628")
        c.rect("near_street", sx_m + 3, gy - 18, 63, 18, "#6E4A32")
        c.rect("near_street", sx_m + 3, gy - 20, 63, 2.8, "#C8A678")
        # Displayed vintage goods / lanterns
        for gi in range(5):
            c.rect("near_street", sx_m + 8 + gi * 11, gy - 26, 7.5, 6.2, ["#E8B648", "#3B7A8C", "#D45848", "#588C54", "#98588E"][gi])
        c.scalloped_awning("near_street", sx_m - 4, gy - 44, 77, 11, 6, c_a, c_b, "#1E1618")

    # Warm festoon string bulbs arching gently over the Camden Market stalls
    for sx_s, ex_s in [(248, 362), (598, 712)]:
        for bi in range(9):
            t = bi / 8.0
            bx_f = sx_s + t * (ex_s - sx_s)
            by_f = gy - 48 + math.sin(t * math.pi) * 9.0
            c.ellipse("near_street", bx_f, by_f, 1.8, 1.8, "#FFF2C4")
            c.ellipse("lit_night", bx_f, by_f, 2.2, 2.2, "#FFE498", a=0.94)
            c.glow_halo(bx_f, by_f, 7, "#FFD884", "#E68E40", 0.22)

    # Classic black-and-gold cast-iron canal bollards along towpath edge
    for blx in (356, 480, 604):
        c.rect("near_street", blx - 3.0, gy - 20, 6.0, 20, "#202428")
        c.ellipse("near_street", blx, gy - 20, 4.0, 3.0, "#2A2E34")
        c.rect("near_street", blx - 3.2, gy - 14, 6.4, 2.0, "#D8B058")

    # Ornate canal lamps casting golden cones at Blue Hour
    for lx in (356, 604):
        c.rect("near_street", lx - 1.6, 152, 3.2, gy - 152, "#1E262A")
        c.poly("near_street", [(lx - 4.4, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.4, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#1E262A")
        c.ellipse("lit_night", lx, 148, 4.2, 4.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 154), (lx + 7, 154), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)

    # Irregular Victorian blue-granite Camden Lock cobble setts
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8E8A8C", "#565258"))
    stone_cols = ["#9C989E", "#7C7880", "#AAA6AA", "#6C6870"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 22 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 9
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#EFEAE6", a=0.22)
            x_cur += w
            idx += 1
    for px_w, pw_w, py_w, col_w in [
        (292, 46, gy + 28, "#72D6D8"),
        (480, 62, gy + 40, "#FFD888"),
        (658, 48, gy + 30, "#F29CA8"),
    ]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.0, col_w, a=0.16)
    for i in range(420):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F4EEE8" if i % 2 else "#38343C", a=0.20)


def build_camden() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/london/camden",
        "Camden",
        "Camden Lock · Regent's Canal · Narrowboat · High Street Market",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_viaduct(c)
    _draw_camden_lock_and_narrowboat(c)
    _draw_camden_shopfronts(c)
    _draw_market_stalls_and_towpath(c)
    return c.to_scene_dict()
