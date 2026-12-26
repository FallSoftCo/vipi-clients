"""#134 Italy · Tuscany · Siena — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Piazza del Campo & Torre del Mangia (shard-03):
  - Warm burnt-sienna Tuscan sunset sky, cumulus banks, crescent moon & 34 stars
  - Far Tuscan cypress hills + striped black-and-white Siena Duomo dome echo
  - Hero landmarks: Iconic red-brick Gothic PALAZZO PUBBLICO with crenellated
    Ghibelline merlons, white-and-blue Balzana crest, triple-arched bifora
    windows & pointed arcade, crowned by the soaring slender brick TORRE DEL
    MANGIA with white clock face, flaring travertine crown & bronze bell
  - Carved white-marble Fonte Gaia basin with turquoise water & stone spouts
  - Flanking burnt-sienna & ochre Gothic Sienese palazzi with louvered sage
    shutters, hanging festive contrada banners, catenary Palio pennants,
    wrought-iron wall torchères, olive planters & aperitivo bistro tables
  - Foreground: Iconic warm terracotta-brick Piazza del Campo paving with
    radiating pale travertine shell guide strips
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_far(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#24325C", "#F6A874", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        50,
        PLACE_VB_W,
        146,
        grad=lin_grad(0, 50, 0, 196, "#C87266", "#FFE4AE", 0.0, 0.40),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        258,
        108,
        grad=rad_grad(480, 126, 258, "#FFF6DA", "#DE8258", 0.50, 0.0),
    )
    c.cirrus_streak(190, 22, 184, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(736, 18, 186, 3.0, "#F6C2CC", 0.26)
    c.cumulus_bank(308, 42, 152, 13, "#6E5E8A", "#D68A8C", "#FFE4B6", a=0.40, seed=61)
    c.cumulus_bank(674, 38, 164, 14, "#605482", "#C87E84", "#FCDAB0", a=0.40, seed=85)
    mx, my = 862.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(34):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.82 if i % 2 else 0.46)

    # Distant rolling Crete Senesi hills & striped Siena Duomo dome echo!
    c.path(
        "far_horizon",
        "M208,210Q330,136,480,152Q620,124,756,210Z",
        grad=lin_grad(0, 124, 0, 210, "#84788E", "#B8907E"),
        a=0.72,
    )
    # Glimpsed cypress silhouettes in left & right side gaps between palazzi & Palazzo Pubblico
    for cx_f, cy_f, ch_f in [(240, 178, 28), (252, 174, 34), (266, 178, 24), (694, 176, 30), (708, 172, 36), (722, 178, 24)]:
        c.path(
            "far_horizon",
            f"M{cx_f - 3.0},{cy_f}Q{cx_f - 3.4},{cy_f - ch_f * 0.56},{cx_f},{cy_f - ch_f}"
            f"Q{cx_f + 3.4},{cy_f - ch_f * 0.56},{cx_f + 3.0},{cy_f}Z",
            "#3C5646",
            a=0.78,
        )
    # Iconic striped black-and-white Siena Duomo dome & drum seated solidly behind Palazzo Pubblico!
    dx, dy = 636.0, 94.0
    c.rect("far_horizon", dx - 20, dy - 1, 40, 28, "#6A7C78")
    for sy_dr in range(int(dy + 2), int(dy + 24), 6):
        c.rect("far_horizon", dx - 20, sy_dr, 40, 2.2, "#EDE6DA", a=0.62)
    for ox_d in (dx - 11, dx, dx + 11):
        c.rect("far_horizon", ox_d - 2.2, dy + 6, 4.4, 8.0, "#343E44")
    c.rect("far_horizon", dx - 23, dy - 2.2, 46, 2.8, "#FAF6EE")
    c.path("far_horizon", f"M{dx - 22},{dy}Q{dx - 20},{dy - 26},{dx},{dy - 30}Q{dx + 20},{dy - 26},{dx + 22},{dy}Z", "#6A827E")
    for sy_d in range(int(dy - 22), int(dy), 6):
        hw = 21.0 * ((dy - sy_d) / 30.0) ** 0.36
        c.rect("far_horizon", dx - hw, sy_d, hw * 2, 1.8, "#EDE6DA", a=0.60)
    c.rect("far_horizon", dx - 5, dy - 38, 10, 9, "#FAF6EE")
    c.poly("far_horizon", [(dx - 5.5, dy - 38), (dx, dy - 46), (dx + 5.5, dy - 38)], "#E2D8C8")


def _draw_palazzo_pubblico_and_torre(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    cx = 480.0
    px0, pw, ptop = 286.0, 388.0, 118.0
    # Warm Sienese terracotta-brick PALAZZO PUBBLICO facade
    c.rect("mid_landmark", px0, ptop, pw, gy - ptop, grad=lin_grad(px0, ptop, px0 + pw, ptop, "#C46646", "#883E2E"))
    for bi in range(106):
        c.rect("mid_landmark", px0 + 8 + ((bi * 31) % 372), ptop + 8 + ((bi * 13) % 92), 6.2, 2.0, "#DE8260" if bi % 2 else "#642A1E", a=0.34)
    # Raised central section & crenellated Ghibelline merlons
    c.rect("mid_landmark", cx - 104, ptop - 16, 208, 18, "#B85C3E")
    c.rect("mid_landmark", px0 - 2, ptop - 2, pw + 4, 3.2, "#7C3424", a=0.45)
    for mx_c in range(int(px0 + 4), int(px0 + pw - 6), 14):
        base_m = ptop - 16 if cx - 104 <= mx_c <= cx + 98 else ptop
        c.rect("mid_landmark", mx_c, base_m - 6.8, 8.2, 6.8, "#C86846")
        c.rect("mid_landmark", mx_c, base_m - 6.8, 8.2, 1.4, "#E68E6C", a=0.55)
    # Classic Siena white-and-blue Medici/Christogram roundel crest above center
    c.ellipse("mid_landmark", cx, ptop - 4, 9.2, 9.2, "#FAF6EE")
    c.ellipse("mid_landmark", cx, ptop - 4, 6.2, 6.2, "#243A5E")
    c.ellipse("mid_landmark", cx, ptop - 4, 2.4, 2.4, "#E8C468")
    # Flanking tiny black-and-white Siena Balzana shields
    for sh_x in (cx - 42, cx + 42):
        c.rect("mid_landmark", sh_x - 3.6, ptop - 8, 7.2, 4.5, "#FAF6EE")
        c.rect("mid_landmark", sh_x - 3.6, ptop - 3.5, 7.2, 4.5, "#26282E")
    # Gothic pointed trifora/bifora windows with white marble frames & glowing amber interiors
    for row_y in (ptop + 14, ptop + 48):
        for i in range(9):
            wx = px0 + 18 + i * 41.0
            c.rect("mid_landmark", wx - 2, row_y - 2, 24, 24, "#FAF4E6", rx=3.0)
            c.rect("mid_landmark", wx, row_y, 20, 20, "#2A2426", rx=2.0)
            c.rect("lit_night", wx + 1.2, row_y + 1.2, 17.6, 17.6, "#FFE29C", a=0.78, rx=1.4)
            for ln in ("mid_landmark", "lit_night"):
                c.rect(ln, wx + 6.2, row_y, 1.2, 20, "#FAF4E6")
                c.rect(ln, wx + 12.6, row_y, 1.2, 20, "#FAF4E6")
            c.rect("mid_landmark", wx - 2.5, row_y + 21.8, 25, 2.0, "#8A402E", a=0.45)
    # Ground-floor pointed Gothic palace arcade + hanging iron lanterns
    for i in range(7):
        ax = px0 + 22 + i * 52.0
        c.path("mid_landmark", f"M{ax},{gy}L{ax},{gy - 28}Q{ax + 15},{gy - 42},{ax + 30},{gy - 28}L{ax + 30},{gy}Z", "#2E2220")
        c.rect("lit_night", ax + 4, gy - 28, 22, 26, "#FFD888", a=0.70)
        if i % 2 == 0:
            c.ellipse("lit_night", ax + 15, gy - 32, 2.6, 2.8, "#FFF2C0")
            c.glow_halo(ax + 15, gy - 32, 12, "#FFE498", "#E68E40", 0.30)

    # HERO TOWER: Soaring razor-slender TORRE DEL MANGIA rising on left corner (x=314..340)
    tx = 314.0
    c.rect("mid_landmark", tx, 46, 26, 74, grad=lin_grad(tx, 46, tx + 26, 46, "#C86A4A", "#863E2C"))
    for bi in range(36):
        c.rect("mid_landmark", tx + 4 + ((bi * 13) % 18), 50 + ((bi * 9) % 66), 4.6, 1.6, "#E28664" if bi % 2 else "#5E261A", a=0.35)
    # Iconic Torre del Mangia white marble clock dial on shaft!
    c.ellipse("mid_landmark", tx + 13, 98, 7.6, 7.6, "#FAF6EE")
    c.ellipse("mid_landmark", tx + 13, 98, 6.2, 6.2, "#EFE6D4")
    c.rect("mid_landmark", tx + 12.4, 93.2, 1.2, 5.2, "#2B2624")
    c.rect("mid_landmark", tx + 12.4, 97.4, 4.2, 1.2, "#2B2624")
    # Flaring WHITE TRAVERTINE upper crown loggia & crenellations + cast underside shadow
    c.rect("mid_landmark", tx - 1, 45.5, 28, 2.8, "#5A2418", a=0.42)
    c.poly("mid_landmark", [(tx - 2, 46), (tx - 6.5, 36), (tx + 32.5, 36), (tx + 28, 46)], "#F6F0E4")
    c.rect("mid_landmark", tx - 5.5, 28, 37, 9.0, "#FAF6EE")
    for mx_t in range(int(tx - 5), int(tx + 30), 7):
        c.rect("mid_landmark", mx_t, 23.5, 4.2, 4.5, "#FAF6EE")
    # Open white marble belfry lantern, hanging bronze bell & lightning rod
    c.rect("mid_landmark", tx + 1, 14, 24, 14, "#EFE6D4")
    c.rect("mid_landmark", tx + 6, 17, 14, 9, "#2A3038")
    c.rect("lit_night", tx + 7, 18, 12, 7.5, "#FFE49C", a=0.88)
    c.poly("mid_landmark", [(tx + 10, 24), (tx + 13, 18.5), (tx + 16, 24)], "#6E5236")
    c.rect("mid_landmark", tx, 12, 26, 2.8, "#FAF6EE")
    c.rect("mid_landmark", tx + 12.4, 4.5, 1.2, 7.8, "#3C3632")


def _draw_siena_palazzi_and_campo(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for side, bx, bw, btop, w_hi, w_lo, awc, banner in [
        ("L", 6.0, 218.0, 74.0, "#D88E56", "#A25E36", "#8E282C", "#1E5648"),
        ("R", 736.0, 218.0, 76.0, "#C45E42", "#8E3E2C", "#244A64", "#D8A234"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        for fi in range(60):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 204), btop + 8 + ((fi * 17) % 124), 4.6, 1.4, "#FFF2DC" if fi % 2 else "#5A3022", a=0.28)
        c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.5, "#F4E4C8", "#FFF8EC", "#7C4E36")
        for ti in range(int(bw // 12)):
            c.ellipse("mid_architecture", bx + 6 + ti * 12, btop - 6.5, 6.4, 3.8, "#B8563A" if ti % 2 else "#96402C")
        for wy in (btop + 16, btop + 56):
            for wx in (bx + 26, bx + 92, bx + 158):
                c.rect("mid_architecture", wx - 11, wy, 9.5, 28, "#386452")
                c.rect("mid_architecture", wx + 25.5, wy, 9.5, 28, "#386452")
                for lv in range(4, 24, 5):
                    c.rect("mid_architecture", wx - 10, wy + lv, 7.5, 1.2, "#1E3C30", a=0.58)
                    c.rect("mid_architecture", wx + 26.5, wy + lv, 7.5, 1.2, "#1E3C30", a=0.58)
                c.rect("mid_architecture", wx, wy, 24, 28, "#26323C")
                c.rect("lit_night", wx + 1.2, wy + 1.2, 21.6, 25.6, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 11.4, wy, 1.2, 28, "#FAF4E8")
                    c.rect(ln, wx, wy + 13, 24, 1.2, "#FAF4E8")
        # Hanging medieval Palio contrada banner + wrought-iron bracket
        bnx = bx + (bw - 24 if side == "L" else 10)
        c.rect("mid_architecture", bnx - 2, btop + 12.2, 18, 2.0, "#2C2826")
        c.poly("mid_architecture", [(bnx, btop + 14), (bnx + 14, btop + 14), (bnx + 14, btop + 48), (bnx + 7, btop + 42), (bnx, btop + 48)], banner)
        c.rect("mid_architecture", bnx, btop + 26, 14, 4.0, "#FAF4EA")
        c.rect("mid_architecture", bx + 8, gy - 58, bw - 16, 58, "#382420")
        c.rect("mid_architecture", bx + 14, gy - 50, bw - 28, 36, "#583E2C")
        c.rect("lit_night", bx + 14, gy - 50, bw - 28, 36, "#FFD888", a=0.82)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, awc)
            c.rect(ln, bx + 142, gy - 46, 30, 32, awc)
            c.rect(ln, bx + 148, gy - 42, 18, 16, "#FFE6A4", a=0.88)
        for lp_x in (bx + 40, bx + 86, bx + 124):
            c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 4, gy - 72, bw - 8, 14, 10, awc, "#FAF4EA", "#1E1416")

    # Catenary Palio contrada pennant cords bridging side palazzi to Palazzo Pubblico!
    pen_cols = ["#C83E32", "#1E5648", "#E6B638", "#26486E", "#FAF4EA"]
    for x0, y0, x1, y1, seed in [(222, 118, 288, 126, 0), (674, 126, 738, 120, 2)]:
        mid_x, mid_y = (x0 + x1) * 0.5, (y0 + y1) * 0.5 + 14.0
        c.path("near_street", f"M{x0},{y0}Q{mid_x},{mid_y + 10},{x1},{y1}L{x1},{y1 + 1.4}Q{mid_x},{mid_y + 11.4},{x0},{y0 + 1.4}Z", "#2E2622", a=0.85)
        for pi in range(6):
            t = (pi + 0.5) / 6.0
            px_p = (1 - t) ** 2 * x0 + 2 * (1 - t) * t * mid_x + t ** 2 * x1
            py_p = (1 - t) ** 2 * y0 + 2 * (1 - t) * t * (mid_y + 10) + t ** 2 * y1
            c.poly("near_street", [(px_p - 4.0, py_p + 0.6), (px_p + 4.0, py_p + 0.6), (px_p, py_p + 9.2)], pen_cols[(pi + seed) % len(pen_cols)])

    # Iconic white-marble FONTE GAIA rectangular basin in Piazza del Campo!
    fgx, fgw = 432.0, 96.0
    c.rect("near_street", fgx - 4, gy - 20, fgw + 8, 20, grad=lin_grad(fgx, gy - 20, fgx + fgw, gy - 20, "#F6F0E4", "#CFC6B8"))
    c.rect("near_street", fgx - 6, gy - 23, fgw + 12, 3.6, "#FAF8F2")
    for panel_i in range(7):
        px_f = fgx + 4 + panel_i * 13.0
        c.rect("near_street", px_f, gy - 17, 9.6, 12, "#DCD4C6")
        c.ellipse("near_street", px_f + 4.8, gy - 11.5, 2.2, 2.6, "#C4BAAE")
    # Shimmering turquoise basin water & gentle lion-spout arcs
    c.rect("near_street", fgx + 2, gy - 24, fgw - 4, 2.6, "#4A96A8")
    for sp_x in (fgx + 24, fgx + 48, fgx + 72):
        c.ellipse("near_street", sp_x, gy - 25.5, 2.4, 2.0, "#A8DCE8", a=0.82)
        c.rect("near_street", sp_x - 0.8, gy - 24, 1.6, 4.0, "#D6F2F8", a=0.72)

    # Terracotta olive planters & aperitivo bistro tables flanking the Piazza
    for ptx in (248, 356, 604, 712):
        c.rect("near_street", ptx - 6.5, gy - 14, 13, 14, "#B85C3A", rx=2.0)
        c.rect("near_street", ptx - 7.8, gy - 16.5, 15.6, 3.0, "#CE704A", rx=1.0)
        c.ellipse("near_street", ptx - 2.5, gy - 20, 5.2, 4.2, "#3E6242")
        c.ellipse("near_street", ptx + 2.8, gy - 22, 4.8, 4.6, "#5C8454")
        c.ellipse("near_street", ptx, gy - 26, 4.0, 3.6, "#7FA06C")
    for bx_t in (118, 842):
        c.rect("near_street", bx_t - 13, gy - 16, 26, 2.6, "#FAF6EE")
        c.rect("near_street", bx_t - 1.2, gy - 14, 2.4, 14, "#2B2B30")
        c.rect("near_street", bx_t - 8, gy - 1.8, 16, 2.0, "#2B2B30")
        c.rect("near_street", bx_t - 6, gy - 21, 3.6, 5.0, "#E86C34")
        c.rect("near_street", bx_t + 1, gy - 20, 3.4, 4.0, "#FAF4EC")
        c.ellipse("lit_night", bx_t + 8, gy - 19, 1.5, 2.0, "#FFE69C")
        c.glow_halo(bx_t + 8, gy - 19, 9, "#FFE296", "#E89242", 0.30)
        for ch_x in (bx_t - 21, bx_t + 15):
            c.rect("near_street", ch_x, gy - 10, 7.6, 2.0, "#3A322C")
            c.rect("near_street", ch_x + (0 if ch_x < bx_t else 5.8), gy - 18, 1.8, 18, "#3A322C")

    # Iconic warm terracotta-brick shell Piazza del Campo with radiating pale travertine ribs
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B86B4E", "#7C4232"))
    brick_cols = ["#C87858", "#A85E44", "#D48464", "#965038"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 22 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, brick_cols[idx % len(brick_cols)], rx=2.0, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#FCE8D6", a=0.22)
            x_cur += w
            idx += 1
    for rib_x in (-240, -60, 120, 300, 480, 660, 840, 1020, 1200):
        tx_r = 480 + (rib_x - 480) * 0.28
        c.poly("ground_surface", [(tx_r - 2.2, gy), (tx_r + 2.2, gy), (rib_x + 5.5, 320), (rib_x - 5.5, 320)], "#EFE4D0", a=0.68)
    for i in range(420):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#FCEEE0" if i % 2 else "#4C261E", a=0.20)


def build_siena() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "it/tuscany/siena",
        "Siena",
        "Torre del Mangia · Palazzo Pubblico · Piazza del Campo · Contrade",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_far(c)
    _draw_palazzo_pubblico_and_torre(c)
    _draw_siena_palazzi_and_campo(c)
    return c.to_scene_dict()
