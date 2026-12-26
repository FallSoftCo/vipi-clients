"""#132 Italy · Tuscany — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Rolling Hills, Cypresses & Casale (shard-03):
  - Sun-drenched Tuscan golden-apricot sunset sky, cumulus banks & stars
  - Sweeping layered golden-wheat, sage-olive & sienna Tuscan hill ridges
    crowned by a distant medieval hilltop tower village (San Gimignano echo),
    golden hay bales, combed vineyards & marching sentinel cypresses
  - Hero landmark: Stone Tuscan farmhouse (casale) with terracotta barrel-tile
    roof courses, stone quoins, square colombaia pigeon-tower wing, stone
    chimney with drifting smoke, louvered sage shutters with geranium boxes,
    arched loggia, hanging-vine timber pergola & warm evening lanterns
  - flanking stone cantina shed, dry-stone terrace wall with red poppies &
    terracotta amphorae, stacked oak wine barrels, wrought-iron tasting table,
    silver-green olive trees & warm golden limestone gravel country lane
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _cypress(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float) -> None:
    c.rect(layer, x - 1.6, base_y - 10, 3.2, 10, "#4A3426")
    c.path(
        layer,
        f"M{_r(x - w)},{_r(base_y - 9)}"
        f"Q{_r(x - w * 1.12)},{_r(base_y - h * 0.56)},{_r(x)},{_r(base_y - h)}"
        f"Q{_r(x + w * 1.12)},{_r(base_y - h * 0.56)},{_r(x + w)},{_r(base_y - 9)}Z",
        "#244230",
    )
    c.path(
        layer,
        f"M{_r(x - w * 0.72)},{_r(base_y - 11)}"
        f"Q{_r(x - w * 0.78)},{_r(base_y - h * 0.58)},{_r(x)},{_r(base_y - h + 4)}"
        f"Q{_r(x - w * 0.08)},{_r(base_y - h * 0.52)},{_r(x - w * 0.16)},{_r(base_y - 11)}Z",
        "#487248",
        a=0.60,
    )
    c.path(
        layer,
        f"M{_r(x + w * 0.14)},{_r(base_y - 11)}"
        f"Q{_r(x + w * 0.42)},{_r(base_y - h * 0.46)},{_r(x + w * 0.1)},{_r(base_y - h + 10)}"
        f"Q{_r(x + w * 0.88)},{_r(base_y - h * 0.46)},{_r(x + w * 0.82)},{_r(base_y - 11)}Z",
        "#182E22",
        a=0.44,
    )


def _draw_sky_and_hills(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#243662", "#F8B278", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        46,
        PLACE_VB_W,
        150,
        grad=lin_grad(0, 46, 0, 196, "#D27E66", "#FFE8B4", 0.0, 0.42),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        268,
        110,
        grad=rad_grad(480, 126, 268, "#FFF6DA", "#E68E58", 0.52, 0.0),
    )
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(732, 18, 192, 3.0, "#F6C8D2", 0.26)
    c.cumulus_bank(298, 44, 154, 13, "#74628A", "#DA928C", "#FFE8B8", a=0.40, seed=53)
    c.cumulus_bank(684, 38, 166, 14, "#645682", "#CC8684", "#FCE0B0", a=0.40, seed=79)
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
        r = 1.35 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.82 if i % 2 else 0.46)

    # Far hazy golden-violet Apennine/Chianti hills + warm rim highlights
    c.path(
        "far_horizon",
        "M0,186Q180,114,360,136Q560,100,760,126Q880,114,960,140L960,186Z",
        grad=lin_grad(0, 100, 0, 186, "#887E98", "#C09C8A"),
    )
    # Distant medieval hilltop tower town (San Gimignano echo) anchored firmly on left ridge
    c.path("far_horizon", "M132,146Q144,126,172,126Q200,126,214,146Z", "#6E607A")
    for tx, th, tw in [(146, 22, 6), (156, 30, 6.5), (166, 18, 7), (178, 25, 6), (188, 16, 8)]:
        c.rect("far_horizon", tx, 130 - th, tw, th + 14, "#6F647E")
        c.rect("far_horizon", tx, 130 - th, 2.0, th + 14, "#C49E92", a=0.42)
        c.poly("far_horizon", [(tx - 0.6, 130 - th), (tx + tw * 0.5, 127 - th), (tx + tw + 0.6, 130 - th)], "#985848")
        c.ellipse("lit_night", tx + tw * 0.5, 132 - th + 6, 1.0, 1.0, "#FFD888", a=0.72)
    c.rect("far_horizon", 142, 126, 58, 18, "#6A5F78")

    # Mid sunlit rolling golden-wheat & olive Tuscan hills
    c.path(
        "far_horizon",
        "M0,208Q140,136,310,156Q480,124,670,154Q820,128,960,160L960,208Z",
        grad=lin_grad(0, 124, 0, 208, "#C6A662", "#6A7640"),
    )
    # Warm sunlit ridge-crest strokes + distant amber hill farmhouses
    c.path(
        "far_horizon",
        "M0,174Q140,138,310,158Q480,126,670,156Q820,130,960,162L960,168Q820,136,670,162Q480,132,310,164Q140,144,0,180Z",
        "#F2D28C",
        a=0.38,
    )
    # Distant hay bales resting organically across left & right golden wheat slopes
    for hbx, hby in [(62, 174), (88, 178), (792, 164), (824, 168), (858, 163)]:
        c.ellipse("far_horizon", hbx + 1.5, hby + 3.2, 8.2, 3.0, "#6E5A30", a=0.36)
        c.ellipse("far_horizon", hbx, hby, 7.6, 5.2, "#E4BE6A")
        c.ellipse("far_horizon", hbx - 1.5, hby - 0.5, 4.4, 3.2, "#F6D98E", a=0.58)
        c.ellipse("far_horizon", hbx + 2.8, hby + 0.6, 3.4, 3.8, "#B48C46", a=0.80)
        c.ellipse("far_horizon", hbx + 2.8, hby + 0.6, 1.5, 1.7, "#8F6A30", a=0.60)
    # Diagonal combed vineyard rows carpeting left & right slopes with leaf tufts
    for vi in range(16):
        vx0 = 10 + vi * 21
        c.poly(
            "far_horizon",
            [(vx0, 212), (vx0 + 3.4, 212), (vx0 + 48, 160), (vx0 + 45.2, 160)],
            "#3B5E38",
            a=0.62,
        )
        c.rect("far_horizon", vx0 + 22, 184, 2.2, 2.2, "#6E8E4E", a=0.55)
        vx1 = 626 + vi * 21
        c.poly(
            "far_horizon",
            [(vx1, 212), (vx1 + 3.4, 212), (vx1 - 38, 160), (vx1 - 40.8, 160)],
            "#3B5E38",
            a=0.62,
        )
        c.rect("far_horizon", vx1 - 18, 184, 2.2, 2.2, "#6E8E4E", a=0.55)

    # Winding golden dust lane curving over the far hill ridge
    c.path(
        "mid_water",
        "M436,158Q412,174,458,194Q496,210,470,232L516,232Q538,208,492,190Q438,172,452,158Z",
        grad=lin_grad(440, 158, 510, 232, "#E4CA96", "#B69664"),
        a=0.62,
    )
    # Near rolling sage-olive meadow bank + sun-dappled grass flecks
    c.path(
        "mid_water",
        "M0,232L0,178Q240,158,480,180Q720,156,960,178L960,232Z",
        grad=lin_grad(0, 156, 0, 232, "#7C904C", "#425A30"),
    )
    for gi in range(96):
        gx_f = 12 + ((gi * 53 + (gi // 7) * 19) % 936)
        gy_f = 178 + ((gi * 11) % 48)
        c.rect(
            "mid_water",
            gx_f,
            gy_f,
            7.8,
            1.6,
            "#B2C472" if gi % 2 else "#304824",
            a=0.40,
        )


def _draw_casale_and_winery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Marching sentinel Mediterranean cypress trees crowning ridges & framing farmhouse
    for cx_t, by_t, h_t, w_t in [
        (46, 186, 56, 5.8),
        (74, 184, 68, 7.0),
        (100, 182, 58, 6.0),
        (128, 186, 66, 6.8),
        (158, 190, 52, 5.4),
        (194, 192, 60, 6.2),
        (288, 206, 76, 8.0),
        (314, 208, 62, 6.6),
        (338, 204, 72, 7.4),
        (648, 206, 78, 8.2),
        (676, 208, 64, 6.6),
        (782, 190, 62, 6.6),
        (814, 186, 72, 7.4),
        (848, 188, 56, 5.8),
        (882, 190, 68, 7.0),
        (916, 194, 54, 5.6),
    ]:
        _cypress(c, "near_street" if by_t >= 200 else "mid_landmark", cx_t, by_t, h_t, w_t)

    # HERO LANDMARK: Honey-stone Tuscan farmhouse (CASALE) with colombaia tower wing
    fx, fy, fw, fh = 368.0, 134.0, 218.0, 82.0
    # Tall square Tuscan colombaia (pigeon tower) wing on left + quoins
    c.rect(
        "mid_landmark",
        fx - 4,
        fy - 44,
        64,
        48,
        grad=lin_grad(fx, fy - 44, fx + 60, fy, "#E8D2A2", "#B29262"),
    )
    for qi in range(7):
        qy = fy - 42 + qi * 6.5
        c.rect("mid_landmark", fx - 4, qy, 7.0 if qi % 2 == 0 else 4.8, 5.2, "#D8C094")
        c.rect("mid_landmark", fx + 53 + (2.2 if qi % 2 else 0), qy, 7.0 if qi % 2 == 0 else 4.8, 5.2, "#A48458")
    c.poly(
        "mid_landmark",
        [(fx - 10, fy - 44), (fx + 28, fy - 66), (fx + 66, fy - 44)],
        grad=lin_grad(fx, fy - 66, fx, fy - 44, "#C86242", "#8E3C28"),
    )
    for ti in range(7):
        c.ellipse("mid_landmark", fx - 4 + ti * 11, fy - 44.5, 5.8, 2.8, "#A44C32")
    for lx_a in (fx + 10, fx + 35):
        c.path(
            "mid_landmark",
            f"M{lx_a},{fy - 18}L{lx_a},{fy - 30}Q{lx_a + 6},{fy - 36},{lx_a + 12},{fy - 30}L{lx_a + 12},{fy - 18}Z",
            "#2E2420",
        )
        c.rect("lit_night", lx_a + 1.4, fy - 28, 9.2, 9.2, "#FFE29C", a=0.82)
    # Stone chimney rising from right roof slope + gentle drifting woodsmoke wisps
    c.rect("mid_landmark", fx + 162, fy - 46, 16, 26, "#C4AC82")
    c.rect("mid_landmark", fx + 160, fy - 49, 20, 4, "#A04C34")
    for si, (dx_s, dy_s, rx_s, ry_s) in enumerate(
        [(170, -56, 6.5, 4.0), (178, -64, 9.0, 5.0), (190, -72, 12.0, 5.6), (206, -78, 14.5, 5.8)]
    ):
        c.ellipse("sky_haze", fx + dx_s, fy + dy_s, rx_s, ry_s, "#F4EBE0", a=0.26 - si * 0.04)

    # Main honey-limestone Casale facade + weathered stone courses + corner quoins
    c.rect(
        "mid_landmark",
        fx,
        fy,
        fw,
        fh,
        grad=lin_grad(fx, fy, fx + fw, fy, "#ECE0B2", "#B69668"),
    )
    for bi in range(110):
        c.rect(
            "mid_landmark",
            fx + 5 + ((bi * 31) % 204),
            fy + 6 + ((bi * 13) % 68),
            6.4,
            2.2,
            "#FFF6DE" if bi % 2 else "#846A44",
            a=0.34,
        )
    for qi in range(12):
        qy = fy + 2 + qi * 6.4
        c.rect("mid_landmark", fx, qy, 7.6 if qi % 2 == 0 else 5.0, 5.2, "#DFC89A")
        c.rect("mid_landmark", fx + fw - (7.6 if qi % 2 == 0 else 5.0), qy, 7.6 if qi % 2 == 0 else 5.0, 5.2, "#A08256")
    # Gently pitched terracotta barrel-tile Tuscan roof + shadowed eaves + tile ripples
    c.poly(
        "mid_landmark",
        [(fx - 9, fy), (fx + fw * 0.5, fy - 36), (fx + fw + 9, fy)],
        grad=lin_grad(fx, fy - 36, fx, fy, "#CA6644", "#8A3A26"),
    )
    for rr in range(4):
        ry_t = fy - 8 - rr * 7.2
        half_span = (fw * 0.5 + 6) * (1.0 - (ry_t - (fy - 36)) / 36.0)
        for ti in range(max(2, int((fw - half_span * 1.4) // 13))):
            tx_r = fx + 12 + rr * 18 + ti * 14
            if tx_r < fx + fw - 12 - rr * 18:
                c.ellipse("mid_landmark", tx_r, ry_t, 5.0, 2.2, "#DE7A54" if (ti + rr) % 2 else "#7E3220", a=0.42)
    c.rect("mid_landmark", fx - 4, fy, fw + 8, 4.0, "#6E4A36", a=0.45)
    for ti in range(int(fw // 11) + 1):
        c.ellipse("mid_landmark", fx + ti * 11, fy - 1, 5.8, 3.0, "#A84E34")
    # Shuttered Tuscan sage-green farmhouse windows + geranium flower boxes
    for wx_f in (fx + 22, fx + 78, fx + 132, fx + 178):
        c.rect("mid_landmark", wx_f - 7, fy + 14, 6.2, 20, "#38644E")
        c.rect("mid_landmark", wx_f + 19, fy + 14, 6.2, 20, "#38644E")
        for sl in range(4):
            c.rect("mid_landmark", wx_f - 6, fy + 17 + sl * 4.2, 4.2, 1.2, "#244434", a=0.65)
            c.rect("mid_landmark", wx_f + 20, fy + 17 + sl * 4.2, 4.2, 1.2, "#244434", a=0.65)
        c.rect("mid_landmark", wx_f, fy + 14, 18, 20, "#243038")
        c.rect("lit_night", wx_f + 1.2, fy + 15.2, 15.6, 17.6, "#FFE29C", a=0.86)
        c.rect("lit_night", wx_f + 8.3, fy + 15.2, 1.4, 17.6, "#382A22", a=0.85)
        c.rect("lit_night", wx_f + 1.2, fy + 23.3, 15.6, 1.4, "#382A22", a=0.85)
        c.rect("mid_landmark", wx_f - 2, fy + 33.5, 22, 4.0, "#A45638")
        for gf in range(4):
            c.ellipse("mid_landmark", wx_f + 1.5 + gf * 5.0, fy + 32.2, 2.8, 2.2, "#C83E3A" if gf % 2 == 0 else "#4A7844")
    # Arched stone ground-floor wine-cellar loggia with voussoirs & glowing warmth
    for ai in range(3):
        ax_l = fx + 28 + ai * 58
        c.path(
            "mid_landmark",
            f"M{ax_l},{gy - 16}L{ax_l},{gy - 44}Q{ax_l + 18},{gy - 58},{ax_l + 36},{gy - 44}L{ax_l + 36},{gy - 16}Z",
            "#2A1E1A",
        )
        c.rect("lit_night", ax_l + 4, gy - 44, 28, 26, "#FFD888", a=0.76)
        for vi in range(5):
            vx_v = ax_l + 3 + vi * 7.2
            vy_v = gy - 48 - (4 if vi == 2 else (2 if vi in (1, 3) else 0))
            c.rect("mid_landmark", vx_v, vy_v, 4.6, 4.0, "#DCC498")
    # Wrought-iron wall lanterns beside loggia arches + warm Blue Hour halos
    for lx_w in (fx + 18, fx + 74, fx + 130, fx + 190):
        c.rect("mid_landmark", lx_w - 1.2, gy - 46, 2.4, 6.2, "#2A2422")
        c.rect("mid_landmark", lx_w - 3.2, gy - 40, 6.4, 6.8, "#382C26")
        c.rect("lit_night", lx_w - 2.2, gy - 39, 4.4, 4.8, "#FFE6A4")
        c.glow_halo(lx_w, gy - 37, 16, "#FFE296", "#E88E46", 0.34)

    # Right wing timber grapevine pergola & flanking stone cantina shed (mid_architecture)
    px_0, px_w = fx + fw, 64.0
    c.rect("mid_architecture", px_0, gy - 54, px_w, 4.2, "#5E3C28")
    for post_i in range(3):
        c.rect("mid_architecture", px_0 + post_i * 29, gy - 52, 4.4, 40, "#543624")
    for gl in range(18):
        gx_l = px_0 + 2 + ((gl * 11) % 60)
        gy_l = gy - 56 + ((gl * 5) % 10)
        c.ellipse("mid_architecture", gx_l, gy_l, 5.8, 3.6, "#3C683C" if gl % 2 else "#5A884A")
        if gl % 3 == 0:
            c.ellipse("mid_architecture", gx_l, gy_l + 4.8, 2.2, 3.0, "#563262")
    # Left flanking rustic stone cantina barn
    cx0, cy0, cw0, ch0 = 198.0, 172.0, 82.0, 52.0
    c.rect("mid_architecture", cx0, cy0, cw0, ch0, grad=lin_grad(cx0, cy0, cx0 + cw0, cy0, "#D8C094", "#A4885E"))
    c.poly("mid_architecture", [(cx0 - 6, cy0), (cx0 + cw0 * 0.5, cy0 - 20), (cx0 + cw0 + 6, cy0)], grad=lin_grad(cx0, cy0 - 20, cx0, cy0, "#BC5C3E", "#843A26"))
    for ti in range(8):
        c.ellipse("mid_architecture", cx0 + ti * 11, cy0 - 0.5, 5.6, 2.6, "#9C4830")
    for bi in range(26):
        c.rect("mid_architecture", cx0 + 6 + ((bi * 19) % 68), cy0 + 8 + ((bi * 11) % 38), 6.0, 2.2, "#F4E4BE" if bi % 2 else "#7A6240", a=0.34)
    c.path("mid_architecture", f"M{cx0 + 26},{gy - 14}L{cx0 + 26},{gy - 36}Q{cx0 + 41},{gy - 46},{cx0 + 56},{gy - 36}L{cx0 + 56},{gy - 14}Z", "#5E3C26")
    c.rect("mid_architecture", cx0 + 40.5, gy - 40, 1.6, 26, "#382418")
    c.rect("mid_architecture", cx0 + 8, cy0 + 12, 12, 12, "#243038")
    c.rect("lit_night", cx0 + 9.2, cy0 + 13.2, 9.6, 9.6, "#FFE29C", a=0.80)

    # Low dry-stone terrace wall with coping stones spanning across foreground
    for di in range(62):
        dx_w = 12 + di * 15.2
        c.rect(
            "near_street",
            dx_w,
            gy - 16 + (di % 2) * 1.6,
            14.2,
            15.5 - (di % 2) * 1.6,
            "#BAA88E" if di % 2 else "#94846C",
            rx=2.2,
        )
        c.rect("near_street", dx_w - 0.4, gy - 17.6 + (di % 2) * 1.4, 15.0, 2.6, "#D6C6AA", rx=1.0)
    # Terracotta amphorae & planters brimming with lavender & rosemary
    for ax_p in (224, 344, 624, 738):
        c.ellipse("near_street", ax_p, gy - 11, 7.2, 9.6, "#BE6440")
        c.rect("near_street", ax_p - 5.4, gy - 21.5, 10.8, 3.0, "#CE744C")
        c.ellipse("near_street", ax_p - 2.6, gy - 24, 4.2, 3.2, "#466E44")
        c.ellipse("near_street", ax_p + 2.8, gy - 24.5, 4.2, 3.4, "#5A844E")
        for lv in range(3):
            c.ellipse("near_street", ax_p - 3 + lv * 3, gy - 28.5, 1.5, 3.0, "#8A68A8")
    # Stacked oak wine barrels with iron hoops & wood-grain slats
    for bx_w in (254, 274, 294, 676, 696, 716):
        c.ellipse("near_street", bx_w, gy - 13, 8.2, 11.4, "#8A5434")
        c.ellipse("near_street", bx_w - 2.2, gy - 13, 3.2, 9.6, "#A66A44", a=0.45)
        c.rect("near_street", bx_w - 7.4, gy - 18.5, 14.8, 1.8, "#34302E")
        c.rect("near_street", bx_w - 7.4, gy - 9.0, 14.8, 1.8, "#34302E")
    # Rustic wrought-iron wine-tasting table, two chairs, Chianti bottle & candle in front of wall
    tx_w = 508.0
    c.ellipse("near_street", tx_w, gy + 1.5, 28, 3.2, "#4A3A26", a=0.22)
    c.rect("near_street", tx_w - 14, gy - 19, 28, 2.8, "#5A4234")
    c.rect("near_street", tx_w - 1.4, gy - 17, 2.8, 17, "#2C2826")
    c.rect("near_street", tx_w - 10, gy - 1.5, 20, 2.5, "#2C2826")
    c.rect("near_street", tx_w - 6, gy - 27, 3.8, 8, "#36563A")
    c.rect("near_street", tx_w - 5.2, gy - 31, 2.2, 4, "#36563A")
    c.ellipse("near_street", tx_w + 3, gy - 22.5, 2.0, 2.4, "#7A2232")
    c.rect("near_street", tx_w + 2.6, gy - 20.5, 0.8, 2.0, "#EAE6DC")
    c.rect("near_street", tx_w + 8, gy - 22, 2.0, 3.2, "#F6EFE0")
    c.ellipse("lit_night", tx_w + 9, gy - 23.5, 1.6, 2.2, "#FFE89A")
    c.glow_halo(tx_w + 9, gy - 23.5, 10, "#FFE296", "#E88E46", 0.34)
    for chx in (tx_w - 23, tx_w + 17):
        c.rect("near_street", chx, gy - 11, 8.6, 2.0, "#2E2826")
        c.rect("near_street", chx + (0 if chx < tx_w else 6.8), gy - 21, 1.8, 21.5, "#2E2826")
        c.rect("near_street", chx + (6.8 if chx < tx_w else 0), gy - 11, 1.8, 11.5, "#2E2826")
    # Crimson Tuscan poppies & golden daisies tucked along dry-stone wall
    for pi in range(28):
        px_f = 24 + ((pi * 34 + (pi % 3) * 11) % 912)
        py_f = gy - 2 - (pi % 3) * 2.5
        c.rect("near_street", px_f, py_f - 6, 1.2, 6, "#3E6234")
        c.ellipse(
            "near_street",
            px_f + 0.6,
            py_f - 6.8,
            2.8 if pi % 2 == 0 else 2.4,
            2.1,
            "#CE3A34" if pi % 2 == 0 else "#F4C846",
        )
        c.ellipse("near_street", px_f + 0.6, py_f - 6.8, 0.9, 0.8, "#2A1C16")

    # Silver-green gnarled olive trees flanking Tuscan terrace
    for ox_t, od_s in [(142, 15), (768, 37)]:
        c.botanical_tree(
            ox_t,
            gy - 10,
            96,
            28,
            19,
            "#3E5438",
            "#627A54",
            "#8FA274",
            "#C2CCA4",
            seed=od_s,
        )

    # Golden Tuscan gravel country lane with warm limestone cobbles & pebbles
    c.rect(
        "ground_surface",
        0,
        gy,
        PLACE_VB_W,
        88,
        grad=lin_grad(0, gy, 0, 320, "#D4BE94", "#98825C"),
    )
    stone_cols = ["#DFCCA2", "#C0AA80", "#E8D6AE", "#B09A72"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 10) - 4
            c.rect(
                "ground_surface",
                x_cur + 1.4,
                ry + 1.4,
                w - 2.8,
                10.2,
                stone_cols[idx % len(stone_cols)],
                rx=3.6,
                a=0.80,
            )
            c.rect("ground_surface", x_cur + 2.6, ry + 2.0, w - 5.2, 1.4, "#FFF8E4", a=0.26)
            x_cur += w
            idx += 1
    for i in range(440):
        fx_g = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy_g = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx_g, fy_g, 1.6, 1.0, "#FFF6DE" if i % 2 else "#645034", a=0.24)


def build_tuscany() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "it/tuscany",
        "Tuscany",
        "Rolling Hills · Sentinel Cypresses · Stone Casale · Vineyards",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_hills(c)
    _draw_casale_and_winery(c)
    return c.to_scene_dict()
