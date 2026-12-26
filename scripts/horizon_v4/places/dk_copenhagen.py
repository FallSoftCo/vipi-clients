"""#098 Copenhagen, Denmark — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Nyhavn Canal, Spires & Wooden Ships (shard-03):
  - Crisp Nordic amber-to-cobalt twilight sky with cumulus banks, cirrus
    streaks, crescent moon & 32 twinkling stars
  - Iconic skyline spires soaring ABOVE the colorful Nyhavn gables:
    Vor Frelsers Kirke spiraling gold-and-ebony corkscrew spire,
    Christiansborg verdigris-copper tower & Børsen twisted dragon spire!
  - Jewel-bright row of 17th-century Nyhavn gabled townhouses in ochre,
    crimson, teal, coral, cream & sage with crisp white Danish casements,
    clay-tile mansard roofs, dormer hoist beams & cozy quay cafés
  - Shimmering Nyhavn canal reflecting every pastel facade with calligraphic
    glints; moored classic wooden tall ships in front of the row with tall
    tapered masts, rigging stays, furled sails & red-and-white Dannebrog
    pennants!
  - Wide granite cobblestone quay promenade with cast-iron bollards, coiled
    ropes, classic café terrace tables, Danish wicker-basket bicycle &
    warm Blue-Hour Copenhagen quay lamps!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas

QUAY_Y = 188.0


def _draw_sky_and_spires(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 190, grad=lin_grad(0, 0, 0, 190, "#1C2F5E", "#F8B27A", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 130, grad=lin_grad(0, 56, 0, 190, "#C6747C", "#FFE4B0", 0.0, 0.40))
    c.ellipse("sky_haze", 486, 122, 240, 110, grad=rad_grad(486, 122, 240, "#FFF6DA", "#E88B68", 0.50, 0.0))
    c.cirrus_streak(196, 22, 180, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(738, 20, 196, 3.2, "#F2C6D8", 0.28)
    c.cumulus_bank(268, 42, 148, 13, "#60649A", "#C48A9E", "#FFE4BE", a=0.38, seed=19)
    c.cumulus_bank(704, 38, 162, 14, "#545A92", "#B8869C", "#FCD8B6", a=0.36, seed=41)
    mx, my = 868.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 223 + (i % 5) * 37 + 17) % 920)
        sy = 6 + ((i * 41 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Distant harbor skyline backdrop
    c.rect("far_horizon", 0, 140, PLACE_VB_W, 50, grad=lin_grad(0, 140, 0, 190, "#6E6A8E", "#48486A"))

    # Christiansborg verdigris copper tower soaring high above roofs (x=548)
    c.rect("far_horizon", 534, 68, 28, 120, grad=lin_grad(534, 68, 562, 68, "#72708C", "#4E4E6A"))
    c.rect("far_horizon", 531, 64, 34, 6, "#5A5A74")
    c.path("far_horizon", "M533,64Q548,40,563,64Z", "#568E84")
    c.rect("far_horizon", 542.5, 36, 11, 14, "#4C7E74")
    c.poly("far_horizon", [(543.5, 36), (548, 20), (552.5, 36)], "#68A89C")
    c.rect("far_horizon", 547.2, 11, 1.6, 10, "#E8C46A")
    c.ellipse("far_horizon", 548, 11, 2.2, 2.2, "#F6D478")

    # Vor Frelsers Kirke iconic spiral corkscrew spire (hero background spire x=398)
    cx = 398.0
    c.rect("far_horizon", cx - 18, 86, 36, 104, grad=lin_grad(cx - 18, 86, cx + 18, 86, "#A47062", "#5E3C3C"))
    c.rect("far_horizon", cx - 21, 82, 42, 5.5, "#649488")
    for tier, (tw, ty, th) in enumerate([(34, 72, 10), (28, 62, 10), (22, 52, 10), (16, 43, 9), (11, 34, 9), (7.0, 26, 8)]):
        c.poly("far_horizon", [(cx - tw * 0.5, ty + th), (cx - tw * 0.36, ty), (cx + tw * 0.36, ty), (cx + tw * 0.5, ty + th)], "#262834")
        c.poly(
            "far_horizon",
            [
                (cx - tw * 0.56, ty + th - 1.2),
                (cx + tw * 0.56, ty + 1.2),
                (cx + tw * 0.56, ty + 3.2),
                (cx - tw * 0.56, ty + th + 0.8),
            ],
            "#F0C86C",
            a=0.95 if tier < 5 else 0.88,
        )
    c.rect("far_horizon", cx - 0.9, 15, 1.8, 12, "#E8C264")
    c.ellipse("far_horizon", cx, 15, 3.2, 3.2, "#F8D87C")

    # Børsen green copper dragon spire silhouette soaring right of Christiansborg (x=688)
    bx_s = 688.0
    c.rect("far_horizon", bx_s - 20, 96, 40, 92, "#7E4C48")
    c.poly("far_horizon", [(bx_s - 22, 96), (bx_s, 78), (bx_s + 22, 96)], "#4A7E74")
    for ti in range(5):
        c.ellipse("far_horizon", bx_s + (1.8 if ti % 2 else -1.8), 75 - ti * 6.0, 5.0 - ti * 0.8, 4.0, "#5C9C90")
    c.poly("far_horizon", [(bx_s - 2.2, 46), (bx_s, 31), (bx_s + 2.2, 46)], "#72B2A6")
    c.ellipse("far_horizon", bx_s, 31, 2.0, 2.0, "#ECC86E")

    c.rect("far_horizon", 0, QUAY_Y, PLACE_VB_W, gy - QUAY_Y, "#2C4256", a=0.4)


def _draw_nyhavn_house(
    c: PlaceSceneCanvas,
    x: float,
    w: float,
    top: float,
    wall_hi: str,
    wall_lo: str,
    roof_c: str,
    gable_kind: str,
    awning_c: str | None,
) -> None:
    c.rect("mid_architecture", x, top, w, QUAY_Y - top, grad=lin_grad(x, top, x + w, top, wall_hi, wall_lo))
    for fi in range(6):
        fx = x + 6 + ((fi * 23) % max(8, int(w - 14)))
        fy = top + 10 + ((fi * 19) % max(10, int(QUAY_Y - top - 40)))
        c.rect("mid_architecture", fx, fy, 4.2, 1.3, "#FFF6E6" if fi % 2 else "#382824", a=0.20)

    if gable_kind == "stepped":
        c.poly("mid_architecture", [(x, top), (x + 10, top - 16), (x + w - 10, top - 16), (x + w, top)], roof_c)
        for st in range(3):
            ins = st * 9
            c.rect("mid_architecture", x + ins, top - 6 - st * 6, w - ins * 2, 6.5, wall_hi)
            c.rect("mid_architecture", x + ins - 1, top - 7 - st * 6, w - ins * 2 + 2, 1.8, "#FAF4EA")
        c.rect("mid_architecture", x + w * 0.5 - 5, top - 16, 10, 11, "#283644")
        c.rect("mid_architecture", x + w * 0.5 - 1.2, top - 22, 2.4, 6, "#302420")
    elif gable_kind == "dutch":
        c.path(
            "mid_architecture",
            f"M{_r(x)},{_r(top)}Q{_r(x + w * 0.14)},{_r(top - 20)},{_r(x + w * 0.5)},{_r(top - 24)}"
            f"Q{_r(x + w * 0.86)},{_r(top - 20)},{_r(x + w)},{_r(top)}Z",
            wall_hi,
        )
        c.path(
            "mid_architecture",
            f"M{_r(x - 1)},{_r(top)}Q{_r(x + w * 0.14)},{_r(top - 22)},{_r(x + w * 0.5)},{_r(top - 26)}"
            f"Q{_r(x + w * 0.86)},{_r(top - 22)},{_r(x + w + 1)},{_r(top)}"
            f"L{_r(x + w - 2)},{_r(top)}Q{_r(x + w * 0.84)},{_r(top - 18)},{_r(x + w * 0.5)},{_r(top - 22)}"
            f"Q{_r(x + w * 0.16)},{_r(top - 18)},{_r(x + 2)},{_r(top)}Z",
            "#FAF4EA",
        )
        c.rect("mid_architecture", x + w * 0.5 - 5.5, top - 15, 11, 11, "#2A3846")
        c.rect("mid_architecture", x + w * 0.5 - 1.0, top - 20, 2.0, 5, "#2C221E")
    else:
        c.poly("mid_architecture", [(x - 2, top), (x + 8, top - 16), (x + w - 8, top - 16), (x + w + 2, top)], roof_c)
        c.rect("mid_architecture", x + 6, top - 17, w - 12, 2.0, "#382420", a=0.55)
        dx = x + w * 0.5 - 11
        c.poly("mid_architecture", [(dx - 2, top - 9), (dx + 11, top - 21), (dx + 24, top - 9)], "#FAF4EA")
        c.rect("mid_architecture", dx, top - 9, 22, 9, wall_hi)
        c.rect("mid_architecture", dx + 4, top - 7, 14, 6.5, "#263644")
        c.rect("lit_night", dx + 4.8, top - 6.2, 12.4, 5.0, "#FFE29C", a=0.76)

    c.rect("mid_architecture", x - 1.5, top - 1, w + 3, 3.6, "#FAF4EA")
    c.rect("mid_architecture", x, QUAY_Y - 32, w, 2.2, "#FAF4EA", a=0.92)
    c.rect("mid_architecture", x + w - 1.2, top, 1.2, QUAY_Y - top, "#2A1E1E", a=0.28)

    # Upper floors: 2 compact rows of crisp white Danish multi-pane casements
    cols = 3 if w >= 72 else 2
    pad = 9.0
    gap = (w - pad * 2 - cols * 16.0) / max(1, cols - 1)
    for ry in (top + 8, top + 30):
        if ry + 18 >= QUAY_Y - 32:
            continue
        for ci in range(cols):
            wx = x + pad + ci * (16.0 + gap)
            c.rect("mid_architecture", wx, ry, 16, 17, "#FAF4EA")
            c.rect("mid_architecture", wx + 1.4, ry + 1.4, 13.2, 14.2, "#243644")
            c.rect("mid_architecture", wx + 7.5, ry + 1.4, 1.0, 14.2, "#FAF4EA")
            c.rect("mid_architecture", wx + 1.4, ry + 7.8, 13.2, 1.0, "#FAF4EA")
            if (int(x) + ci + int(ry)) % 3 != 1:
                c.rect("lit_night", wx + 1.8, ry + 1.8, 12.4, 13.4, "#FFE29C", a=0.80)
                c.rect("lit_night", wx + 7.5, ry + 1.8, 1.0, 13.4, "#3E2E24", a=0.88)
                c.rect("lit_night", wx + 1.8, ry + 7.8, 12.4, 1.0, "#3E2E24", a=0.84)

    # Ground-floor harbor café / bakery windows & striped awning
    c.rect("mid_architecture", x + 5, QUAY_Y - 27, w - 10, 27, "#241D1B")
    c.rect("mid_architecture", x + 7, QUAY_Y - 25, w - 14, 19, "#5B4430")
    c.rect("lit_night", x + 7, QUAY_Y - 25, w - 14, 19, "#FFD888", a=0.78)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, x + 7, QUAY_Y - 6, w - 14, 6, "#2E404C" if ln == "mid_architecture" else "#1E2A32")
        for mx_d in range(int(x + 22), int(x + w - 14), 18):
            c.rect(ln, mx_d, QUAY_Y - 25, 1.8, 19, "#FAF4EA" if ln == "mid_architecture" else "#382820")
    for lp_x in (x + w * 0.30, x + w * 0.70):
        c.ellipse("lit_night", lp_x, QUAY_Y - 18, 2.4, 2.2, "#FFF5C8", a=0.96)
        c.glow_halo(lp_x, QUAY_Y - 18, 8, "#FFE498", "#E89242", 0.28)
    if awning_c:
        c.scalloped_awning("mid_architecture", x + 3, QUAY_Y - 33, w - 6, 8.5, max(5, int(w // 12)), awning_c, "#FAF4EA", "#221818")


def _draw_nyhavn_row_and_canal(c: PlaceSceneCanvas) -> None:
    houses = [
        (0, 82, 108, "#E8A63C", "#C68426", "#7E362C", "mansard", "#2F6652"),
        (82, 78, 102, "#B83A3A", "#8E282A", "#46383E", "stepped", None),
        (160, 86, 110, "#5C98AC", "#42788A", "#7C3E30", "dutch", "#8E2834"),
        (246, 78, 104, "#F2DEBA", "#D4BE98", "#683C34", "mansard", "#2B5676"),
        (324, 84, 100, "#DC745A", "#B2523E", "#484E5A", "stepped", "#2F6652"),
        (408, 82, 110, "#94B898", "#6E9472", "#7C3E30", "mansard", None),
        (490, 88, 102, "#EEB844", "#CA9428", "#74362C", "dutch", "#8E2834"),
        (578, 76, 112, "#C84A46", "#9E3432", "#3E4654", "stepped", "#2B5676"),
        (654, 80, 106, "#EFE4D0", "#D0C4AE", "#7A4232", "mansard", None),
        (734, 78, 108, "#4E8696", "#386472", "#6A362C", "dutch", "#C68426"),
        (812, 74, 102, "#E28668", "#BC664E", "#444C58", "stepped", "#2F6652"),
        (886, 74, 108, "#A84244", "#822E32", "#463C42", "mansard", None),
    ]
    for hx, hw, htop, whi, wlo, rc, gk, awc in houses:
        _draw_nyhavn_house(c, hx, hw, htop, whi, wlo, rc, gk, awc)

    # Shimmering Nyhavn canal strip & mirrored colorful facade reflections
    c.rect("mid_water", 0, QUAY_Y, PLACE_VB_W, 44, grad=lin_grad(0, QUAY_Y, 0, 232, "#244A68", "#163046"))
    for hx, hw, _, whi, _, _, _, _ in houses:
        c.rect("mid_water", hx + 2, QUAY_Y + 1, hw - 4, 30, whi, a=0.25)
        c.rect("lit_night", hx + 12, QUAY_Y + 3, hw - 24, 18, "#FFE092", a=0.22)
    for gi in range(56):
        gx_w = 8 + ((gi * 61 + (gi % 5) * 17) % 940)
        gy_w = QUAY_Y + 4 + ((gi * 13) % 32)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.3, "#CFE4F0" if gi % 2 else "#FFE2A2", a=0.36)
        c.rect("lit_night", gx_w + 2, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFD882", a=0.34)

    # Moored historic wooden tall-ship sailboats on near_street (so masts soar IN FRONT of gables!)
    for bx, b_len, hull_c, stripe_c, mast_h in [
        (118, 120, "#5A3624", "#E8D8BC", 118),
        (334, 108, "#3A4E5C", "#E2845A", 104),
        (604, 126, "#6A2E26", "#F4E4C4", 122),
        (838, 104, "#2E4A40", "#E8C66A", 100),
    ]:
        # Water reflection beneath hull
        c.poly("mid_water", [(bx - b_len * 0.44, 214), (bx + b_len * 0.44, 214), (bx + b_len * 0.36, 224), (bx - b_len * 0.36, 224)], hull_c, a=0.40)
        # Diagonal rigging stays using thin tapered polygons (behind mast)
        for tx_s in (bx - b_len * 0.44, bx + b_len * 0.44):
            c.poly("near_street", [(bx, 198 - mast_h + 6), (bx + 1.0, 198 - mast_h + 6), (tx_s + 0.9, 196), (tx_s - 0.5, 196)], "#242024", a=0.62)
        # Tall tapered wooden mast, crosstrees & furled cream boom sail
        c.rect("near_street", bx - 1.7, 198 - mast_h, 3.4, mast_h, "#8A6242")
        c.rect("near_street", bx - 12, 198 - mast_h * 0.68, 24, 1.8, "#6E4C32")
        c.poly("near_street", [(bx + 2, 184), (bx + b_len * 0.36, 186), (bx + b_len * 0.34, 191), (bx + 2, 193)], "#F4EBDA")
        # Fluttering red-and-white Dannebrog pennant at masthead
        c.poly("near_street", [(bx + 1.4, 198 - mast_h), (bx + 17, 198 - mast_h + 3.2), (bx + 1.4, 198 - mast_h + 6.4)], "#C82E32")
        c.rect("near_street", bx + 1.4, 198 - mast_h + 2.6, 9.5, 1.2, "#FAF4EA")
        c.rect("near_street", bx + 4.4, 198 - mast_h + 0.8, 1.2, 4.8, "#FAF4EA")
        # Curved wooden hull, white sheer stripe, bowsprit & glowing deckhouse cabin
        c.poly(
            "near_street",
            [
                (bx - b_len * 0.50, 195),
                (bx + b_len * 0.52, 193),
                (bx + b_len * 0.40, 212),
                (bx - b_len * 0.38, 212),
            ],
            hull_c,
        )
        c.poly(
            "near_street",
            [
                (bx - b_len * 0.48, 198),
                (bx + b_len * 0.49, 196),
                (bx + b_len * 0.48, 199),
                (bx - b_len * 0.47, 201),
            ],
            stripe_c,
        )
        c.rect("near_street", bx - 22, 189, 24, 9, "#7C5236")
        c.rect("near_street", bx - 18, 191.5, 6, 4.2, "#FFE49C")
        c.rect("near_street", bx - 8, 191.5, 6, 4.2, "#FFE49C")
        c.rect("lit_night", bx - 18, 191.5, 6, 4.2, "#FFE8A8", a=0.95)
        c.rect("lit_night", bx - 8, 191.5, 6, 4.2, "#FFE8A8", a=0.95)
        c.glow_halo(bx - 10, 193, 11, "#FFE498", "#E89242", 0.24)
        c.poly("near_street", [(bx + b_len * 0.46, 195), (bx + b_len * 0.68, 187), (bx + b_len * 0.68, 189), (bx + b_len * 0.46, 198)], "#8A6242")


def _draw_quay_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy - 6, PLACE_VB_W, 8, "#C6C0B6")
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 2.4, "#5E5A56", a=0.58)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#A4A098", "#6C6864"))
    stone_cols = ["#BCB6AE", "#98948C", "#CAC4BA", "#84807A"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.6, stone_cols[idx % len(stone_cols)], rx=2.0, a=0.82)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.8, "#F0ECE4", a=0.25)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F0ECE6" if i % 2 else "#42403C", a=0.22)

    # Heavy cast-iron quay mooring bollards with coiled hemp ropes
    for blx in (74, 246, 468, 704, 916):
        c.rect("near_street", blx - 4.5, gy - 14, 9.0, 12.0, "#2B3238", rx=1.4)
        c.rect("near_street", blx - 6.0, gy - 15.5, 12.0, 3.0, "#3D464E", rx=1.2)
        c.ellipse("near_street", blx, gy - 7.5, 6.2, 2.6, "#C49E6A")
        c.ellipse("near_street", blx, gy - 9.5, 5.4, 2.2, "#D6B27E")

    # Green Copenhagen café terrace tables & chairs
    for tx_c in (276, 522, 748):
        c.rect("near_street", tx_c - 11, gy - 15, 22, 2.4, "#2F6652")
        c.rect("near_street", tx_c - 1.2, gy - 13, 2.4, 13, "#243030")
        c.rect("near_street", tx_c - 6, gy - 0.5, 12, 1.5, "#243030")
        c.ellipse("lit_night", tx_c, gy - 16.5, 1.8, 2.0, "#FFF2BA", a=0.92)
        for sx_d in (-17, 13):
            c.rect("near_street", tx_c + sx_d, gy - 10, 5.5, 1.8, "#2F6652")
            c.rect("near_street", tx_c + sx_d + (0 if sx_d < 0 else 4.0), gy - 18, 1.6, 18, "#243030")
            c.rect("near_street", tx_c + sx_d + (4.0 if sx_d < 0 else 0), gy - 10, 1.4, 10, "#243030")

    # Classic Danish commuter bicycle with wicker basket
    bx_k = 420.0
    for wx_k in (bx_k - 10, bx_k + 11):
        c.ellipse("near_street", wx_k, gy - 7, 7.2, 7.2, "#242A2E")
        c.ellipse("near_street", wx_k, gy - 7, 5.2, 5.2, "#B8B4AC")
    c.poly("near_street", [(bx_k - 10, gy - 7), (bx_k + 2, gy - 7), (bx_k + 8, gy - 17), (bx_k - 4, gy - 16)], "#C84642", a=0.9)
    c.rect("near_street", bx_k + 6.5, gy - 21, 2.0, 14, "#3A3E42")
    c.rect("near_street", bx_k + 3.5, gy - 22, 6.5, 1.8, "#262A2E")
    c.rect("near_street", bx_k + 8.5, gy - 20.5, 6.2, 5.2, "#C89A5A", rx=0.8)

    # Copenhagen brass quay gaslamps with warm Blue-Hour conical pools
    for lx in (196, 448, 668, 886):
        c.rect("near_street", lx - 1.7, 156, 3.4, gy - 156, "#243036")
        c.rect("near_street", lx - 5.2, 154, 10.4, 2.8, "#243036")
        c.poly("near_street", [(lx - 4.2, 154), (lx - 3.0, 146), (lx + 3.0, 146), (lx + 4.2, 154)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 146), (lx, 141), (lx + 5.2, 146)], "#2E3A40")
        c.ellipse("lit_night", lx, 150, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 150, 17, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 30, gy + 28), (lx - 30, gy + 28)], "#FFD888", a=0.14)


def build_copenhagen() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "dk/copenhagen",
        "Copenhagen",
        "Nyhavn · Colorful Gables · Tall Ships · Vor Frelsers Spire",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_spires(c)
    _draw_nyhavn_row_and_canal(c)
    _draw_quay_promenade(c)
    return c.to_scene_dict()
