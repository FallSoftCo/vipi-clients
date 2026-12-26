"""#082 Ipanema, Rio de Janeiro — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Morro Dois Irmãos & Posto 9 Sunset (shard-02):
  - Luminous rose-tangerine-indigo Atlantic dusk with sun-shaft glow behind
    the unmistakable twin granite monoliths of MORRO DOIS IRMÃOS, crescent
    moon, rolling coastal cumulus & 30 Blue Hour stars
  - Hero ocean sweep: Turquoise Atlantic surf rollers with frothy foam lips,
    golden Ipanema sand, white POSTO 9 lifeguard tower, colorful striped
    beach umbrellas, beach chairs, standing surfboards & drifting gulls
  - Left architecture: Mid-century tropical MODERNISTA beachfront terrace
    with cantilevered brise-soleil balconies, lush hanging bougainvillea,
    warm recessed ground-floor café & bookshop (brass pendants & pastries!)
  - Right architecture: Open-air seaside QUIOSQUE coconut & açaí pavilion
    under a thatched sapé roof with festoon lights, stacked green coconuts,
    wooden counter & barstools (re-asserted cleanly on lit_night!)
  - Foreground: Sinuous dark-basalt & cream-limestone Ipanema CALÇADÃO wave
    mosaic, leaning ringed coqueiro coconut palms & Blue-Hour globe lamps
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _curved_trunk_poly(
    c: PlaceSceneCanvas,
    x0: float,
    y0: float,
    cx: float,
    cy: float,
    x1: float,
    y1: float,
    w_base: float,
    w_top: float,
    fill: str,
    x_shift: float = 0.0,
    steps: int = 14,
) -> None:
    left_pts: list[tuple[float, float]] = []
    right_pts: list[tuple[float, float]] = []
    for i in range(steps + 1):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * x0 + 2 * mt * t * cx + t * t * x1 + x_shift
        py = mt * mt * y0 + 2 * mt * t * cy + t * t * y1
        half = (w_base + (w_top - w_base) * t) * 0.5
        left_pts.append((px - half, py))
        right_pts.append((px + half, py))
    c.poly("near_street", left_pts + list(reversed(right_pts)), fill)


def _coconut_palm(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    cx_t = x + lean * 0.34
    cy_t = gy - h * 0.56
    _curved_trunk_poly(c, x, gy + 1.5, cx_t, cy_t, tx, ty, 8.6, 5.0, "#664C39")
    _curved_trunk_poly(c, x, gy + 1.5, cx_t, cy_t, tx, ty, 3.6, 2.1, "#9A7A5E", x_shift=-1.6)
    for ri in range(1, 11):
        t = ri / 11.0
        mt = 1.0 - t
        rx = mt * mt * x + 2 * mt * t * cx_t + t * t * tx
        ry = mt * mt * (gy + 1.5) + 2 * mt * t * cy_t + t * t * ty
        rw = (8.6 + (5.0 - 8.6) * t) * 0.92
        c.rect("near_street", rx - rw * 0.5, ry, rw, 1.3, "#432F22", a=0.56)
    frond_cols = ["#28543A", "#376E4A", "#4F8C5B", "#70AE6C"]
    for i in range(10):
        ang = math.radians(-170 + i * 35.0 + (seed % 5) * 4)
        flen = 27.0 + (i % 3) * 5.2
        fx = tx + math.cos(ang) * flen
        fy = ty + math.sin(ang) * flen + abs(math.cos(ang)) * 10.0
        col = frond_cols[(i + seed) % len(frond_cols)]
        mx, my = (tx + fx) * 0.5, min(ty, fy)
        c.path(
            "near_street",
            f"M{_r(tx)},{_r(ty)}Q{_r(mx)},{_r(my - 6.8)},{_r(fx)},{_r(fy)}"
            f"Q{_r(mx)},{_r(my + 3.4)},{_r(tx)},{_r(ty)}Z",
            col,
        )
    for dx, dy in [(-2.6, 2.6), (2.5, 2.8), (0.0, 4.2)]:
        c.ellipse("near_street", tx + dx, ty + dy, 2.5, 2.4, "#5A3D28")
        c.ellipse("near_street", tx + dx - 0.6, ty + dy - 0.5, 1.0, 0.9, "#846042", a=0.72)


def _beach_umbrella(
    c: PlaceSceneCanvas,
    cx: float,
    base_y: float,
    h: float,
    rx: float,
    col_a: str,
    col_b: str,
) -> None:
    top_y = base_y - h
    c.ellipse("mid_water", cx + 4.0, base_y + 1.0, rx * 0.78, 3.0, "#A97D56", a=0.44)
    c.rect("mid_water", cx - 1.0, top_y + 1.5, 2.0, h - 1.0, "#5C4432")
    panels = 5
    for pi in range(panels):
        x0 = cx - rx + (2.0 * rx * pi) / panels
        x1 = cx - rx + (2.0 * rx * (pi + 1)) / panels
        xm = (x0 + x1) * 0.5
        col = col_a if pi % 2 == 0 else col_b
        c.path(
            "mid_water",
            f"M{_r(cx)},{_r(top_y - 3.6)}Q{_r((cx + x0) * 0.5)},{_r(top_y + 1.5)},{_r(x0)},{_r(top_y + 11.2)}"
            f"Q{_r(xm)},{_r(top_y + 8.0)},{_r(x1)},{_r(top_y + 11.2)}"
            f"Q{_r((cx + x1) * 0.5)},{_r(top_y + 1.5)},{_r(cx)},{_r(top_y - 3.6)}Z",
            col,
        )
    c.ellipse("mid_water", cx, top_y - 3.8, 1.6, 1.6, "#F8E8C8")


def _draw_sky_dois_irmaos_and_bay(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 6, grad=lin_grad(0, 0, 0, wl + 6, "#222E64", "#FF9A6E", 0.0, 0.96))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 108, grad=lin_grad(0, 62, 0, wl + 4, "#DF5E62", "#FFD996", 0.0, 0.42))
    c.ellipse("sky_haze", 362, 134, 198, 118, grad=rad_grad(362, 134, 198, "#FFF5CE", "#F07458", 0.62, 0.0))
    for sx, sw, tilt, a0 in [(282, 46, -24, 0.09), (362, 92, 0, 0.13), (448, 52, 26, 0.09)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 40, 0), (sx - sw * 0.5 + tilt - 40, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE4B2", "#FFE4B2", a0, 0.0),
        )
    c.cirrus_streak(224, 24, 186, 3.0, "#FFE4CC", 0.30)
    c.cirrus_streak(662, 22, 210, 3.4, "#F6C0D2", 0.30)
    c.cumulus_bank(312, 48, 146, 13, "#6E5A8F", "#DA7E8E", "#FFE0B4", a=0.40, seed=19)
    c.cumulus_bank(674, 42, 166, 15, "#5B548B", "#C67A90", "#FAD2AC", a=0.38, seed=47)
    mx, my = 868.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.8)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.8)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.8)}Z",
        "#FFF6DC",
        a=0.94,
    )
    c.glow_halo(mx, my, 18, "#FFF2C8", "#F0BA82", 0.30)
    for bx, by, s in [(420, 48, 0.70), (446, 38, 0.56), (478, 54, 0.62), (610, 46, 0.58)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2B44",
            a=0.68,
        )
    for i in range(32):
        sx = 18 + ((i * 227 + (i % 5) * 43 + 17) % 924)
        sy = 6 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.84 if i % 2 else 0.48)

    # Distant coastal ridge + Pedra da Gávea tabletop far west!
    c.path("far_horizon", f"M218,{wl}Q248,118,274,116L294,118Q310,136,334,{wl}Z", "#4D5D66", a=0.84)
    c.path("far_horizon", f"M228,{wl}Q268,144,344,148Q400,152,462,{wl}Z", "#44625A", a=0.86)

    # HERO LANDMARK: Twin Granite Monoliths of MORRO DOIS IRMÃOS (x=312..540)!
    # Taller western brother (Irmão Maior, peak 392, 62) + eastern brother (Irmão Menor, peak 468, 76)
    c.path(
        "mid_landmark",
        f"M314,{wl}Q338,116,368,82Q390,56,412,78Q426,96,436,120L438,{wl}Z",
        grad=lin_grad(330, 58, 434, wl, "#8E7A74", "#4A4854"),
    )
    c.path("mid_landmark", f"M314,{wl}Q338,116,368,82Q384,64,394,76L382,126L364,{wl}Z", "#B59A84", a=0.66)
    c.path(
        "mid_landmark",
        f"M414,{wl}Q434,110,456,82Q470,68,488,92Q506,124,548,{wl}Z",
        grad=lin_grad(420, 72, 540, wl, "#7D6F6E", "#414250"),
    )
    c.path("mid_landmark", f"M414,{wl}Q434,110,456,82Q464,74,470,84L464,132L448,{wl}Z", "#A98F7E", a=0.62)
    # Granite striation flecks along both sheer twin faces
    for fi in range(44):
        fx = 342 + ((fi * 17) % 72) if fi % 2 == 0 else 434 + ((fi * 19) % 62)
        fy = 84 + ((fi * 13) % 72)
        c.rect("mid_landmark", fx, fy, 3.8, 1.3, "#D2B8A0" if fi % 3 else "#363844", a=0.34)
    # Dense Vidigal coastal Atlantic rainforest canopy wrapping the base of Dois Irmãos!
    for i in range(92):
        fx = 292 + ((i * 39 + (i // 6) * 17) % 256)
        fy = 142 + ((i * 11) % 24)
        col = "#2E5840" if i % 3 else "#417050" if i % 2 else "#244734"
        c.ellipse("mid_landmark", fx, fy, 8.2 + (i % 3) * 2.8, 4.5 + (i % 2) * 1.8, col, a=0.90)
    # Vidigal hillside cottages & twinkling dusk lights descending toward the sea
    for hi in range(24):
        hx = 468 + ((hi * 17) % 72)
        hy = 136 + ((hi * 9) % 28)
        c.rect("mid_landmark", hx, hy, 4.8, 3.6, ["#F0DDD0", "#E4A88A", "#DFC686", "#9CC2C4"][hi % 4], a=0.88)
        c.rect("lit_night", hx + 1.0, hy + 0.9, 2.2, 1.7, "#FFE6A2", a=0.86)
    c.cirrus_streak(436, 134, 198, 4.8, "#F8EAE2", 0.24)

    # Turquoise South Atlantic Ocean + rolling surf rollers!
    c.rect("mid_water", 216, wl, 560, 34, grad=lin_grad(216, wl, 216, wl + 34, "#1C6E8F", "#2D9CB2"))
    for i in range(12):
        c.wave_glint("mid_water", 362 + ((i * 7) % 13) - 6, wl + 3 + i * 2.5, 132 - i * 6.0, 1.7, "#FFE0A4", 0.56 - i * 0.032)
    for i in range(230):
        c.wave_glint("mid_water", 224 + ((i * 73) % 534), wl + 2 + ((i * 13) % 28), 7 + (i % 4) * 5, 0.95, "#AEE4F2", 0.26 + (i % 3) * 0.06)
    # Sculpted foaming Atlantic surf bands curving along Ipanema Beach
    for wi, wy, col in [(0, wl + 28, "#D4F0F4"), (1, wl + 34, "#FAF6EE")]:
        pts = [(216, wy + 12)]
        for xi in range(216, 780, 28):
            pts.append((xi, wy + math.sin((xi + wi * 30) * 0.045) * 2.6))
        pts.append((776, wy + 12))
        c.poly("mid_water", pts, col, a=0.72 if wi == 0 else 0.90)
    # Distant sailboat silhouette
    c.poly("mid_water", [(624, wl + 15), (638, wl + 15), (635, wl + 18), (627, wl + 18)], "#F8F2E8")
    c.poly("mid_water", [(631, wl + 1), (631, wl + 14.5), (639, wl + 14.5)], "#FAF6EE")
    c.poly("mid_water", [(630, wl + 4), (630, wl + 14.5), (624, wl + 14.5)], "#FFEAD2", a=0.90)

    # Golden Ipanema Beach sand sweeping from surf to calçadão!
    c.rect("mid_water", 216, wl + 38, 560, gy - (wl + 38), grad=lin_grad(216, wl + 38, 216, gy, "#F2D7A8", "#CFA876"))
    for si in range(250):
        sx = 224 + ((si * 67 + (si // 9) * 19) % 544)
        sy = wl + 40 + ((si * 17) % 24)
        c.rect("mid_water", sx, sy, 1.8, 0.9, "#FAF0DA" if si % 2 else "#9C744A", a=0.28)

    # Iconic white POSTO 9 Lifeguard Tower (x=548)
    px, py = 548.0, gy - 34.0
    c.poly("mid_water", [(px - 10, gy), (px - 6, py + 12), (px - 3, py + 12), (px - 7, gy)], "#DCE0E0")
    c.poly("mid_water", [(px + 10, gy), (px + 6, py + 12), (px + 3, py + 12), (px + 7, gy)], "#C8CECE")
    c.rect("mid_water", px - 13, py + 4, 26, 9, "#F6F2EA", rx=1.4)
    c.rect("mid_water", px - 13, py + 11, 26, 2.2, "#247096")
    c.rect("mid_water", px - 11, py - 4, 22, 8.5, "#1E465E")
    c.rect("lit_night", px - 10, py - 3, 20, 6.5, "#FFE498", a=0.78)
    c.rect("mid_water", px - 16, py - 7, 32, 3.6, "#FAF6EE", rx=1.4)
    c.rect("mid_water", px + 11, py - 24, 1.4, 20, "#6E5A48")
    c.poly("mid_water", [(px + 12.4, py - 23), (px + 22, py - 20.5), (px + 12.4, py - 18)], "#2E9A62")

    # Colorful striped Ipanema beach umbrellas (guarda-sóis), low chairs & standing surfboards!
    for cx, base_y, h, rx, ca, cb in [
        (312, gy - 6, 30, 19, "#E05A4E", "#FAF2E4"),
        (376, gy - 4, 33, 21, "#2A8FA8", "#FAF2E4"),
        (444, gy - 7, 29, 18, "#EAB238", "#FAF2E4"),
        (628, gy - 5, 32, 20, "#D8587A", "#FAF2E4"),
        (692, gy - 6, 30, 19, "#368E68", "#FAF2E4"),
    ]:
        _beach_umbrella(c, cx, base_y, h, rx, ca, cb)
        # Paired low striped beach chairs flanking umbrella pole
        for dx in (-9.5, 9.5):
            c.rect("mid_water", cx + dx - 3.6, base_y - 3.8, 7.2, 2.2, "#FAF0DA", rx=0.6)
            c.rect("mid_water", cx + dx - 3.0, base_y - 2.0, 1.0, 2.5, "#8E6C48")
            c.rect("mid_water", cx + dx + 2.0, base_y - 2.0, 1.0, 2.5, "#8E6C48")
    # Standing surfboards planted in golden sand
    for sbx, sbc, stilt in [(478, "#F27A54", -2.5), (491, "#46A8B8", 2.0), (594, "#F0C24A", -1.5)]:
        c.poly(
            "mid_water",
            [(sbx - 2.2, gy - 2), (sbx - 3.2 + stilt, gy - 20), (sbx + stilt, gy - 29), (sbx + 3.2 + stilt, gy - 20), (sbx + 2.2, gy - 2)],
            sbc,
        )
        c.rect("mid_water", sbx - 0.5 + stilt * 0.4, gy - 26, 1.0, 22, "#FAF6EE", a=0.72)


def _draw_modernista_terrace_left(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Mid-century tropical MODERNISTA beachfront building (x=8..232)
    bx, bw, btop = 8.0, 224.0, 74.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F4EDE2", "#D8CFC2"))
    # Subtle textured plaster flecks
    for fi in range(88):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 214), btop + 6 + ((fi * 17) % 146), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9C8E7E", a=0.25)
    # Deep coral-terracotta parapet cap & cantilevered rooftop pergola
    c.cornice_dentils("mid_architecture", bx - 2, btop - 4, bw + 4, 6.5, "#C86A54", "#FAF0E2", "#6E382C")
    for px_p in range(18, 224, 22):
        c.rect("mid_architecture", px_p, btop - 14, 14, 2.4, "#8E6448")
    c.rect("mid_architecture", bx + 6, btop - 15, bw - 12, 2.6, "#C48A62")
    # Two rows of sunlit cantilevered brise-soleil balconies w/ glass sliding doors & hanging vines!
    for r_idx, ry in enumerate((btop + 16, btop + 56)):
        c.rect("mid_architecture", bx + 10, ry, bw - 20, 26, "#2E4A52")
        # Vertical slatted wood brise-soleil panels alternating with warm apartments
        for bi in range(4):
            ax = bx + 14 + bi * 51
            c.rect("mid_architecture", ax, ry + 1, 36, 24, "#1F363D")
            c.rect("mid_architecture", ax + 17.5, ry + 2, 1.0, 22, "#46585E", a=0.72)
            c.rect("lit_night", ax + 1.5, ry + 2.5, 33, 21, "#FFE096" if (bi + r_idx) % 2 == 0 else "#FFC978", a=0.80)
            c.rect("lit_night", ax + 17.5, ry + 2, 1.0, 22, "#463022", a=0.88)
            for si in range(3):
                c.rect("mid_architecture", ax + 38 + si * 4.2, ry + 1, 2.2, 24, "#C28452")
        # Crisp white cantilevered concrete balcony slab + shadow underside
        c.rect("mid_architecture", bx + 2, ry + 24, bw - 4, 6.5, "#F6F2EA")
        c.rect("mid_architecture", bx + 2, ry + 30.5, bw - 4, 2.6, "#7A6E62", a=0.58)
        # Hanging bougainvillea & tropical philodendron tufts along balconies
        for vx in (bx + 20, bx + 98, bx + 176):
            c.ellipse("mid_architecture", vx, ry + 23, 8.5, 5.0, "#386B46")
            c.ellipse("mid_architecture", vx + 5, ry + 24, 5.2, 3.8, "#518E58")
            c.ellipse("mid_architecture", vx - 2, ry + 25, 2.6, 2.2, "#D84A7C")
            c.ellipse("mid_architecture", vx + 4, ry + 26, 2.2, 2.0, "#EE6A96")
    # Ground-floor Café & Livraria Ipanema recessed storefronts (two distinct bays!)
    c.rect("mid_architecture", bx + 10, gy - 54, 102, 54, "#241D1B")
    c.rect("mid_architecture", bx + 122, gy - 54, 98, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 12, gy - 52, 98, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD98A", a=0.82)
        c.rect(layer_name, bx + 124, gy - 52, 94, 38, "#5E4B3C" if layer_name == "mid_architecture" else "#FFE09E", a=0.80)
        # Café shelves & espresso bottles + arched grounded door
        for bi, bcol in enumerate(["#E0644E", "#E8B63E", "#4A948A", "#FAF0DC"]):
            c.rect(layer_name, bx + 20 + bi * 13, gy - 26, 8, 9, bcol, rx=1.0)
        c.path(layer_name, f"M{bx + 78},{gy - 14}L{bx + 78},{gy - 42}Q{bx + 90},{gy - 50},{bx + 102},{gy - 42}L{bx + 102},{gy - 14}Z", "#2E5E5C")
        c.path(layer_name, f"M{bx + 81},{gy - 18}L{bx + 81},{gy - 39}Q{bx + 90},{gy - 45},{bx + 99},{gy - 39}L{bx + 99},{gy - 18}Z", "#FFE8A8", a=0.86)
        # Bookshop spines + grounded door
        for bi in range(9):
            c.rect(layer_name, bx + 132 + bi * 6.0, gy - 32 + (bi % 2) * 2, 4.6, 15 - (bi % 2) * 2, ["#C84B3E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
        c.rect(layer_name, bx + 190, gy - 46, 22, 32, "#7C4630")
        c.rect(layer_name, bx + 193, gy - 42, 16, 18, "#FFEAB0", a=0.86)
        # Stall bases
        c.rect(layer_name, bx + 12, gy - 14, 98, 14, "#2A6B66" if layer_name == "mid_architecture" else "#1D4E4A")
        c.rect(layer_name, bx + 124, gy - 14, 94, 14, "#B85642" if layer_name == "mid_architecture" else "#8A3E2E")
    # Hanging brass Edison pendants inside both bays
    for lp_x in (bx + 36, bx + 62, bx + 146, bx + 174):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 9.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42, 3.0, 2.8, "#FFF5C8", a=0.96)
        c.glow_halo(lp_x, gy - 42, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 4, gy - 68, 114, 15, 9, "#2A847E", "#FAF4E4", "#183836")
    c.scalloped_awning("mid_architecture", bx + 118, gy - 68, 110, 15, 8, "#D45A46", "#FAF4E4", "#321A18")


def _draw_quiosque_palms_and_calcadao(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic bold curving IPANEMA WAVE CALÇADÃO mosaic promenade (basalt black & cream limestone!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#F2EEE6", "#C8C2B6"))
    # Three bold interlocking Ipanema sweeping wave bands (distinct undulating amplitude from Copacabana!)
    for band in range(3):
        by_w = gy + 10 + band * 25
        for wx_s in range(-20, int(PLACE_VB_W) + 40, 104):
            c.path(
                "ground_surface",
                f"M{wx_s},{by_w}Q{wx_s + 26},{by_w - 11},{wx_s + 52},{by_w}"
                f"Q{wx_s + 78},{by_w + 11},{wx_s + 104},{by_w}"
                f"L{wx_s + 104},{by_w + 10}Q{wx_s + 78},{by_w + 21},{wx_s + 52},{by_w + 10}"
                f"Q{wx_s + 26},{by_w - 1},{wx_s},{by_w + 10}Z",
                "#23262E",
                a=0.76,
            )
    for i in range(740):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#FAF6EE" if i % 2 else "#343740", a=0.22)

    # Right side: Open-air thatched-roof Ipanema Seaside QUIOSQUE Coconut & Açaí Bar (x=760..948)!
    qx, qw = 762.0, 184.0
    roof_y = gy - 76.0
    for layer_name in ("mid_architecture", "lit_night"):
        # Warm interior glow & timber posts
        c.rect(layer_name, qx + 14, roof_y + 14, qw - 28, gy - (roof_y + 14) - 24, "#5E4632" if layer_name == "mid_architecture" else "#FFD98A", a=0.78)
        for px_q in (qx + 12, qx + 68, qx + 122, qx + qw - 14):
            c.rect(layer_name, px_q, roof_y + 10, 5.2, gy - (roof_y + 10) - 2, "#6E4C34")
        # Turquoise painted bar counter + warm timber bar top
        c.rect(layer_name, qx + 8, gy - 26, qw - 16, 25, "#287C86" if layer_name == "mid_architecture" else "#1D5E66")
        c.rect(layer_name, qx + 4, gy - 29, qw - 8, 4.5, "#C89258")
        # Stacked green coco verde pyramids & bright açaí/mango bowls on bar top (clear of tuxedo cat!)
        for cx_c in (qx + 56, qx + 64, qx + 72, qx + 60, qx + 68, qx + 64):
            cy_c = gy - 32.5 if cx_c in (qx + 56, qx + 64, qx + 72) else gy - 38.0 if cx_c in (qx + 60, qx + 68) else gy - 43.2
            c.ellipse(layer_name, cx_c, cy_c, 3.8, 3.8, "#4A884A")
        for bi, bcol in enumerate(["#6C386E", "#F09C38", "#E65C54", "#F2CE46"]):
            c.rect(layer_name, qx + 92 + bi * 18, gy - 37, 11, 8, bcol, rx=1.4)
        # Wooden counter stools grounded right onto gy!
        for st_x in (qx + 28, qx + 66, qx + 104, qx + 142):
            c.rect(layer_name, st_x - 6, gy - 17, 12, 2.8, "#D49B62", rx=1.0)
            c.rect(layer_name, st_x - 4, gy - 14.5, 1.5, 13.5, "#4E3524")
            c.rect(layer_name, st_x + 2.5, gy - 14.5, 1.5, 13.5, "#4E3524")
    # Lush layered thatched sapé palapa gable roof!
    c.poly("mid_architecture", [(qx - 10, roof_y + 18), (qx + qw * 0.5, roof_y - 34), (qx + qw + 10, roof_y + 18)], grad=lin_grad(qx, roof_y - 34, qx, roof_y + 18, "#CFA258", "#8A6232"))
    for ti in range(28):
        tx_r = qx - 4 + (ti * (qw + 8)) / 28.0
        c.poly("mid_architecture", [(tx_r, roof_y + 14), (tx_r + 3.2, roof_y + 23), (tx_r + 6.4, roof_y + 14)], "#9A7038" if ti % 2 else "#B88844")
    # Hanging festoon string lights & brass pendants under the quiosque eaves (day & night!)
    c.cable_quad("mid_architecture", qx + 8, roof_y + 18, qx + qw * 0.5, roof_y + 28, qx + qw - 8, roof_y + 18, 1.0, "#382820", steps=14)
    for fi in range(7):
        t = (fi + 0.5) / 7.0
        fx = qx + 8 + t * (qw - 16)
        fy = roof_y + 18 + 4 * t * (1 - t) * 10
        c.ellipse("mid_architecture", fx, fy + 2.2, 2.2, 2.2, "#F6E2AC", a=0.92)
        c.ellipse("lit_night", fx, fy + 2.2, 2.5, 2.5, "#FFF4C4", a=0.96)
        c.glow_halo(fx, fy + 2.2, 8.5, "#FFE498", "#E89242", 0.30)

    # Tall leaning Brazilian coqueiro coconut palms framing Morro Dois Irmãos!
    _coconut_palm(c, 250, gy, 146, 15, 7)
    _coconut_palm(c, 744, gy, 140, -14, 13)
    # Warm globe beachfront lamp posts casting Blue-Hour cones (clear of Posto 9 tower!)
    for lx in (236, 516, 756):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#24343A")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#24343A")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_ipanema() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "br/rio/ipanema",
        "Ipanema",
        "Morro Dois Irmãos · Posto 9 · Seaside Quiosque · Wave Calçadão",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_dois_irmaos_and_bay(c)
    _draw_modernista_terrace_left(c)
    _draw_quiosque_palms_and_calcadao(c)
    return c.to_scene_dict()
