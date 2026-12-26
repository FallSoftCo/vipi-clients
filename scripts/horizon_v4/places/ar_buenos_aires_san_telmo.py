"""#080 Buenos Aires · San Telmo — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Mercado de San Telmo & Plaza Dorrego (shard-02!):
  - Luminous Rioplatense golden-rose-plum twilight w/ sun shafts, wispy clouds,
    crescent moon, drifting birds & 32 Blue Hour stars
  - HERO Landmark (cx=480): Historic cast-iron & brick MERCADO DE SAN TELMO
    (arched sage-steel glass market facade, glowing fanlight rosette mullions,
    clock pediment, hanging market lanterns & vibrant produce stalls inside!)
  - Left Streetscape: Weathered ochre Plaza Dorrego colonial mansion (emerald
    louvered shutters, iron balconies, crimson awning & chandelier!) + dusty-rose
    ANTIQUE SHOP (brass table lamps, ceramic urns & vintage clock!)
  - Right Streetscape: Burnt-sienna TANGO MILONGA CAFÉ (draped Edison festoons,
    arched crimson doorway & marble café table!) + cobalt-blue LIBRERÍA DE
    ANTIGUOS (colorful antique bookshop shelves day & night!)
  - Foreground: Irregular hand-laid adoquines cobblestone lane (760 flecks!),
    cast-iron San Telmo farol streetlamps & wooden antique crates!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_mercado(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 182, grad=lin_grad(0, 0, 0, 182, "#2A2B5E", "#FFAD88", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 120, grad=lin_grad(0, 62, 0, 182, "#D46974", "#FFDFAA", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 128, 188, 120, grad=rad_grad(480, 128, 188, "#FFF4D6", "#E47E68", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(384, 48, -22, 0.08), (480, 92, 0, 0.11), (576, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 178, sx + tilt, 0, "#FFE4BA", "#FFE4BA", a0, 0.0),
        )
    c.cirrus_streak(192, 22, 188, 3.0, "#FFE6D4", 0.30)
    c.cirrus_streak(732, 20, 196, 3.2, "#EFC2D8", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#685890", "#C87E94", "#FFE0BA", a=0.38, seed=17)
    c.cumulus_bank(668, 42, 158, 14, "#5E5088", "#BC7690", "#FAD4B4", a=0.34, seed=41)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(404, 48, 0.64), (428, 40, 0.52), (538, 44, 0.62)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 213 + (i % 5) * 47 + 19) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Distant historic San Telmo rooftops behind Mercado dome
    for tx, ty, tw, col in [(336, 134, 34, "#7B6B7A"), (590, 132, 36, "#726372")]:
        c.rect("far_horizon", tx, ty, tw, gy - ty, col, a=0.84)
        for wy in range(ty + 10, int(gy) - 24, 10):
            c.rect("lit_night", tx + 8, wy, 4.0, 5.2, "#FFE4A6", a=0.55)
            c.rect("lit_night", tx + 20, wy, 4.0, 5.2, "#FFE4A6", a=0.55)
    c.cirrus_streak(480, 152, 232, 5.6, "#F6E8EA", 0.22)

    # HERO LANDMARK (cx=480): Cast-Iron & Brick MERCADO DE SAN TELMO (1897!)
    cx, base_y = 480.0, gy - 4.0
    # Wide brick market flanks w/ weathered masonry flecks
    c.rect("mid_landmark", cx - 108, base_y - 78, 216, 78, grad=lin_grad(cx - 108, base_y - 78, cx + 108, base_y - 78, "#B45E4A", "#884436"))
    for fi in range(74):
        c.rect("mid_landmark", cx - 102 + ((fi * 29) % 202), base_y - 72 + ((fi * 17) % 62), 4.0, 1.5, "#D28068" if fi % 2 else "#642C22", a=0.28)
    # Iconic vaulted sage-steel & glass arched barrel-roof market hall crown!
    c.path("mid_landmark", f"M{_r(cx - 72)},{_r(base_y - 78)}Q{_r(cx)},{_r(base_y - 132)},{_r(cx + 72)},{_r(base_y - 78)}Z", "#4D726C")
    c.path("mid_landmark", f"M{_r(cx - 64)},{_r(base_y - 78)}Q{_r(cx)},{_r(base_y - 122)},{_r(cx + 64)},{_r(base_y - 78)}Z", "#94BEC4")
    c.path("lit_night", f"M{_r(cx - 60)},{_r(base_y - 78)}Q{_r(cx)},{_r(base_y - 118)},{_r(cx + 60)},{_r(base_y - 78)}Z", "#FFE29C", a=0.68)
    # Radial iron fanlight rosette ribs + backlit market clock medallion!
    for layer_name in ("mid_landmark", "lit_night"):
        for ox in (-42, -22, 0, 22, 42):
            c.beam(layer_name, cx, base_y - 78, cx + ox, base_y - 112 + abs(ox) * 0.42, 1.3, "#36524E")
        c.ellipse(layer_name, cx, base_y - 88, 9.2, 9.2, "#36524E")
        c.ellipse(layer_name, cx, base_y - 88, 7.2, 7.2, "#F6F0E4")
        c.beam(layer_name, cx, base_y - 88, cx, base_y - 93, 1.1, "#2A2E34")
        c.beam(layer_name, cx, base_y - 88, cx + 4.0, base_y - 86, 1.0, "#2A2E34")
    # Grand flat-bottom arched market entrance portal + hanging lanterns + produce stalls!
    c.rect("mid_landmark", cx - 108, base_y - 80, 216, 4.2, "#DFD4C2")
    c.path("mid_landmark", f"M{_r(cx - 52)},{_r(base_y)}L{_r(cx - 52)},{_r(base_y - 34)}Q{_r(cx)},{_r(base_y - 84)},{_r(cx + 52)},{_r(base_y - 34)}L{_r(cx + 52)},{_r(base_y)}Z", "#2A2422")
    c.path("lit_night", f"M{_r(cx - 48)},{_r(base_y - 1)}L{_r(cx - 48)},{_r(base_y - 33)}Q{_r(cx)},{_r(base_y - 78)},{_r(cx + 48)},{_r(base_y - 33)}L{_r(cx + 48)},{_r(base_y - 1)}Z", "#FFD47E", a=0.76)
    for lx_l in (cx - 24, cx + 24):
        c.rect("lit_night", lx_l - 0.6, base_y - 54, 1.2, 9.0, "#36241E", a=0.92)
        c.ellipse("lit_night", lx_l, base_y - 44, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lx_l, base_y - 44, 10, "#FFE498", "#E89242", 0.30)
    for layer_name in ("mid_landmark", "lit_night"):
        for lx_m, mcol in [(cx - 32, "#D85A48"), (cx - 18, "#E8A63C"), (cx + 18, "#5D9258"), (cx + 32, "#E87A3C")]:
            c.rect(layer_name, lx_m - 6, base_y - 18, 12, 10, "#6E4A32")
            c.ellipse(layer_name, lx_m, base_y - 20, 4.8, 3.0, mcol, a=0.92)
    # Flanking brick market arcade windows
    for wx in (cx - 94, cx + 68):
        c.rect("mid_landmark", wx, base_y - 54, 26, 36, "#2E363A", rx=6.0)
        c.rect("lit_night", wx + 2.2, base_y - 51.5, 21.6, 31.5, "#FFE29C", rx=4.5, a=0.82)
        c.rect("lit_night", wx + 12.5, base_y - 51.5, 1.0, 31.5, "#382820", a=0.88)


def _draw_left_colonial_and_antiques(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Weathered Ochre Plaza Dorrego COLONIAL MANSION (x=8..190)
    ox, ow, otop = 8.0, 182.0, 98.0
    c.rect("mid_architecture", ox, otop, ow, gy - otop, grad=lin_grad(ox, otop, ox + ow, otop, "#DDB86E", "#B28E4A"))
    for fi in range(72):
        c.rect("mid_architecture", ox + 4 + ((fi * 29) % 172), otop + 6 + ((fi * 17) % 126), 4.0, 1.4, "#F6DC9E" if fi % 2 else "#7A5A28", a=0.28)
    c.cornice_dentils("mid_architecture", ox - 2, otop - 3, ow + 4, 6.2, "#F4E8D2", "#FFFFFF", "#705224")
    for wx in (ox + 18, ox + 78, ox + 136):
        c.rect("mid_architecture", wx - 5.5, otop + 16, 4.8, 34, "#2F5B48")
        c.rect("mid_architecture", wx + 28.7, otop + 16, 4.8, 34, "#2F5B48")
        c.rect("mid_architecture", wx, otop + 16, 28, 34, "#F4E8D2", rx=6.0)
        c.rect("lit_night", wx + 2.2, otop + 18.2, 23.6, 29.6, "#FFE29C", rx=4.5, a=0.82)
        c.rect("lit_night", wx + 13.5, otop + 18, 1.0, 30, "#362820", a=0.88)
        c.rect("mid_architecture", wx + 1.0, otop + 42, 26, 1.4, "#242428")
        c.rect("lit_night", wx + 1.0, otop + 42, 26, 1.4, "#242428", a=0.92)
    c.rect("mid_architecture", ox + 10, gy - 54, ow - 20, 54, "#241E1C")
    c.rect("mid_architecture", ox + 12, gy - 52, ow - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", ox + 12, gy - 52, ow - 24, 38, "#FFD888", a=0.82)
    for lp_x in (ox + 48, ox + 92, ox + 136):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.6, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 11, "#FFE498", "#E89242", 0.32)
    for mx_c in (ox + 68, ox + 114):
        c.rect("mid_architecture", mx_c, gy - 52, 1.8, 38, "#3E2C22")
        c.rect("lit_night", mx_c, gy - 52, 1.8, 38, "#4A3224", a=0.90)
    c.rect("mid_architecture", ox + 12, gy - 14, ow - 24, 14, "#4A3228")
    c.rect("lit_night", ox + 12, gy - 14, ow - 24, 14, "#36221C", a=0.92)
    c.scalloped_awning("mid_architecture", ox + 4, gy - 68, ow - 8, 15, 11, "#8C2C38", "#F8F0E0", "#241416")

    # 2. Dusty-Rose Vintage ANTIQUE SHOP (x=196..330)
    ax, aw, atop = 196.0, 134.0, 114.0
    c.rect("mid_architecture", ax, atop, aw, gy - atop, grad=lin_grad(ax, atop, ax + aw, atop, "#CE8F8A", "#A26864"))
    for fi in range(48):
        c.rect("mid_architecture", ax + 4 + ((fi * 23) % 124), atop + 6 + ((fi * 17) % 108), 3.6, 1.3, "#EBB8B4" if fi % 2 else "#784240", a=0.26)
    c.cornice_dentils("mid_architecture", ax - 2, atop - 3, aw + 4, 6.0, "#F6EFE0", "#FFFFFF", "#6E3A38")
    for wx in (ax + 18, ax + 78):
        c.rect("mid_architecture", wx, atop + 14, 38, 28, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, atop + 16.5, 33.6, 23, "#242A30")
        c.rect("lit_night", wx + 2.8, atop + 17.2, 32.4, 21.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 18.5, atop + 16.5, 1.0, 23, "#362820", a=0.88)
    c.rect("mid_architecture", ax + 10, gy - 54, aw - 20, 54, "#241E1C")
    c.rect("mid_architecture", ax + 12, gy - 52, aw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", ax + 12, gy - 52, aw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        # Brass vintage lamp + ceramic urn + grandfather clock silhouette!
        c.rect(layer_name, ax + 32, gy - 26, 2.2, 10, "#C99A44")
        c.poly(layer_name, [(ax + 26, gy - 26), (ax + 40, gy - 26), (ax + 37, gy - 33), (ax + 29, gy - 33)], "#F0D284")
        c.ellipse(layer_name, ax + 58, gy - 21, 4.2, 6.2, "#3E7A82")
        c.rect(layer_name, ax + 82, gy - 44, 14, 28, "#5E3A28")
        c.ellipse(layer_name, ax + 89, gy - 37, 3.6, 3.6, "#F6F0E4")
    c.rect("mid_architecture", ax + 12, gy - 14, aw - 24, 14, "#4A5854")
    c.rect("lit_night", ax + 12, gy - 14, aw - 24, 14, "#35403E", a=0.92)
    c.scalloped_awning("mid_architecture", ax + 4, gy - 68, aw - 8, 15, 9, "#3B5E58", "#F8F0E0", "#1E2624")


def _draw_right_milonga_and_libreria(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Burnt-Sienna TANGO MILONGA CAFÉ w/ draped Edison festoons (x=630..796)
    tx, tw, ttop = 630.0, 166.0, 108.0
    c.rect("mid_architecture", tx, ttop, tw, gy - ttop, grad=lin_grad(tx, ttop, tx + tw, ttop, "#C46246", "#964430"))
    for fi in range(60):
        c.rect("mid_architecture", tx + 4 + ((fi * 29) % 156), ttop + 6 + ((fi * 17) % 116), 3.8, 1.3, "#E69276" if fi % 2 else "#6A2C1E", a=0.26)
    c.cornice_dentils("mid_architecture", tx - 2, ttop - 3, tw + 4, 6.2, "#F6EFE0", "#FFFFFF", "#6A2C1E")
    for wx in (tx + 20, tx + 72, tx + 122):
        c.rect("mid_architecture", wx, ttop + 14, 28, 30, "#F6EFE0", rx=6.0)
        c.rect("mid_architecture", wx + 2.2, ttop + 16.5, 23.6, 25, "#242A2E", rx=4.5)
        c.rect("lit_night", wx + 2.8, ttop + 17.2, 22.4, 23.6, "#FFE29C", rx=4.0, a=0.80)
        c.rect("lit_night", wx + 13.5, ttop + 16.5, 1.0, 25, "#362820", a=0.88)
    c.cable_quad("mid_architecture", tx + 6, ttop + 48, tx + tw * 0.5, ttop + 56, tx + tw - 6, ttop + 48, 1.0, "#2A2422", steps=12)
    for fi in range(6):
        t = (fi + 1) / 7.0
        fx_e = tx + 6 + (tw - 12) * t
        fy_e = (1 - t) ** 2 * (ttop + 48) + 2 * (1 - t) * t * (ttop + 56) + t * t * (ttop + 48)
        c.ellipse("mid_architecture", fx_e, fy_e + 2.0, 1.8, 2.0, "#FFF4C4")
        c.ellipse("lit_night", fx_e, fy_e + 2.0, 2.2, 2.4, "#FFE89C", a=0.96)
    c.rect("mid_architecture", tx + 10, gy - 54, tw - 20, 54, "#241E1C")
    c.rect("mid_architecture", tx + 12, gy - 52, tw - 24, 38, "#5A4234", a=0.72)
    c.rect("lit_night", tx + 12, gy - 52, tw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for wx_b in (tx + 28, tx + 38, tx + 48):
            c.rect(layer_name, wx_b, gy - 32, 3.6, 12, "#345C3E")
        c.rect(layer_name, tx + 106, gy - 50, 26, 36, "#5C2A24", rx=4.0)
        c.rect(layer_name, tx + 110, gy - 45, 18, 22, "#FFE6A4", a=0.86)
    for lp_x in (tx + 46, tx + 86):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", tx + 12, gy - 14, tw - 24, 14, "#6E302C")
    c.rect("lit_night", tx + 12, gy - 14, tw - 24, 14, "#522220", a=0.92)
    c.scalloped_awning("mid_architecture", tx + 4, gy - 68, tw - 8, 15, 10, "#8C2C30", "#F8F0E0", "#241414")
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, 704, gy - 16, 20, 2.4, "#F4EEE2")
        c.rect(layer_name, 713, gy - 14, 2.0, 14, "#2A2E34")
        c.rect(layer_name, 708, gy - 1.5, 12, 1.8, "#2A2E34")

    # 2. Cobalt-Blue Old LIBRERÍA DE ANTIGUOS (x=802..954)
    bx, bw, btop = 802.0, 152.0, 102.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#44628C", "#2E4668"))
    for fi in range(56):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 142), btop + 6 + ((fi * 17) % 124), 3.8, 1.3, "#7092BC" if fi % 2 else "#1F304A", a=0.26)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.2, "#F6EFE0", "#FFFFFF", "#1F304A")
    for wx in (bx + 18, bx + 86):
        c.rect("mid_architecture", wx, btop + 14, 38, 30, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.4, btop + 16.5, 33.2, 25, "#242A30")
        c.rect("lit_night", wx + 3.0, btop + 17.2, 32, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 18.5, btop + 16.5, 1.0, 25, "#362820", a=0.88)
    c.rect("mid_architecture", bx + 10, gy - 54, bw - 20, 54, "#24201E")
    c.rect("mid_architecture", bx + 12, gy - 52, bw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", bx + 12, gy - 52, bw - 24, 38, "#FFD888", a=0.82)
    for sh_y in (gy - 39, gy - 28):
        c.rect("mid_architecture", bx + 16, sh_y, 76, 1.8, "#3C261A")
        c.rect("lit_night", bx + 16, sh_y, 76, 1.8, "#5A3828", a=0.92)
        for bi in range(10):
            bcol = ["#3B7A8C", "#B84448", "#4A7C50", "#D89A3C", "#6E4A7E"][(bi + int(sh_y)) % 5]
            bh = 7.4 + (bi % 2) * 2.0
            c.rect("mid_architecture", bx + 18 + bi * 7.2, sh_y - bh, 5.2, bh, bcol)
            c.rect("lit_night", bx + 18 + bi * 7.2, sh_y - bh, 5.2, bh, bcol, a=0.90)
    for lp_x in (bx + 44, bx + 84):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", bx + 104, gy - 50, 24, 36, "#2E425C")
    c.rect("lit_night", bx + 107, gy - 46, 18, 22, "#FFE6A4", a=0.86)
    c.rect("mid_architecture", bx + 12, gy - 14, bw - 24, 14, "#2E425C")
    c.rect("lit_night", bx + 12, gy - 14, bw - 24, 14, "#202E42", a=0.92)
    c.scalloped_awning("mid_architecture", bx + 4, gy - 68, bw - 8, 15, 9, "#C48A3E", "#F8F0E0", "#261E14")
    # Small vintage antique wooden crates cleanly right of tuxedo cat (x=806 -> 872..934!)
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, 872, gy - 11, 24, 11.5, "#7E5636")
        c.rect(layer_name, 902, gy - 14, 24, 14.5, "#946842")
        c.rect(layer_name, 906, gy - 18, 14, 4.5, "#D8A642")


def _draw_adoquines_and_farols(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid San Telmo granite adoquines cobblestone street (780 flecks!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B4ACA2", "#74706A"))
    for jy in (gy + 16, gy + 36, gy + 58, gy + 78):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.3, "#5A5652", a=0.32)
    for i in range(780):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F0E8DA" if i % 3 else "#4E4C4A" if i % 2 else "#968E84"
        c.rect("ground_surface", fx, fy, 2.2 if i % 4 else 3.2, 1.2, col, a=0.32 if i % 2 else 0.24)
    # Framing cast-iron San Telmo farol streetlamps!
    for lx in (190, 356, 604):
        c.rect("near_street", lx - 1.8, 158, 3.6, gy - 156, "#242A30")
        c.rect("near_street", lx - 5.2, 156, 10.4, 2.4, "#242A30")
        c.ellipse("near_street", lx, 151, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 151, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 151, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_san_telmo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ar/buenos_aires/san_telmo",
        "San Telmo",
        "Mercado de San Telmo · Plaza Dorrego · Antiques · Tango Café",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_mercado(c)
    _draw_left_colonial_and_antiques(c)
    _draw_right_milonga_and_libreria(c)
    _draw_adoquines_and_farols(c)
    return c.to_scene_dict()
