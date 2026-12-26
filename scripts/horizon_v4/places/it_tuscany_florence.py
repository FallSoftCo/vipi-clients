"""#133 Italy · Tuscany · Florence — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Brunelleschi's Duomo, Giotto & Arno (shard-03):
  - Luminous Renaissance Florentine sunset sky (slate-indigo -> glowing
    peach-gold & rose haze), cumulus banks, crescent moon & 34 stars
  - Far Fiesole hills studded with sentinel cypresses & San Miniato villa glow
  - Hero landmarks: Brunelleschi's iconic terracotta-tiled octagonal DUOMO
    with crisp white marble ribs, herringbone tile sheen, Carrara-Prato striped
    drum, blind arcade, marble balustrade, glowing oculus windows & gilded
    lantern cupola, flanked by Giotto's soaring striped Campanile & Palazzo
    Vecchio crenellated tower silhouette!
  - Shimmering River Arno reflecting overhanging Ponte Vecchio goldsmith shop
    bays on timber corbels, arched spans & historic Lungarno globe lamps
  - Flanking Florentine ochre & rust palazzi with green louvered shutters,
    barrel-tile eaves, café awnings, bistro tables & pietra-serena pavers
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_arno(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#243460", "#F8AC76", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        50,
        PLACE_VB_W,
        146,
        grad=lin_grad(0, 50, 0, 196, "#CC7868", "#FFE6B0", 0.0, 0.40),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        260,
        108,
        grad=rad_grad(480, 126, 260, "#FFF6DA", "#E28658", 0.50, 0.0),
    )
    c.cirrus_streak(188, 22, 184, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(736, 18, 186, 3.0, "#F6C2CC", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#6E5E8A", "#D68A8C", "#FFE4B6", a=0.40, seed=57)
    c.cumulus_bank(674, 38, 164, 14, "#605482", "#C87E84", "#FCDAB0", a=0.40, seed=82)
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

    # Distant rolling Fiesole hills with sentinel cypresses & San Miniato villa lights
    c.path(
        "far_horizon",
        "M192,188Q310,126,480,144Q640,122,772,188Z",
        grad=lin_grad(0, 122, 0, 188, "#72728C", "#A48486"),
        a=0.78,
    )
    for cx_f, cy_f, ch_f in [
        (252, 158, 16), (262, 154, 20), (274, 152, 15), (308, 146, 18), (322, 148, 14),
        (612, 144, 18), (624, 142, 22), (636, 146, 16), (674, 148, 19), (688, 152, 15),
    ]:
        c.path(
            "far_horizon",
            f"M{cx_f - 2.6},{cy_f}Q{cx_f - 3.0},{cy_f - ch_f * 0.55},{cx_f},{cy_f - ch_f}"
            f"Q{cx_f + 3.0},{cy_f - ch_f * 0.55},{cx_f + 2.6},{cy_f}Z",
            "#4A5A56",
            a=0.72,
        )
    # Distant Fiesole hillside villas & San Miniato glow specks
    for vx_f, vy_f, vw_f in [(284, 142, 18), (646, 138, 22), (702, 148, 16)]:
        c.rect("far_horizon", vx_f, vy_f, vw_f, 7.5, "#D8C0A2", a=0.74)
        c.poly("far_horizon", [(vx_f - 1.5, vy_f), (vx_f + vw_f * 0.5, vy_f - 4.5), (vx_f + vw_f + 1.5, vy_f)], "#A45E48", a=0.74)
        c.ellipse("lit_night", vx_f + vw_f * 0.5, vy_f + 3.5, 1.4, 1.2, "#FFE09E", a=0.80)

    # Shimmering River Arno reflecting golden Duomo, Ponte Vecchio & bridge lamps
    c.rect("mid_water", 0, 184, PLACE_VB_W, 48, grad=lin_grad(0, 184, 0, 232, "#2A586E", "#163040"))
    for gi in range(84):
        gx_w = 220 + ((gi * 47 + (gi // 9) * 13) % 520)
        gy_w = 197 + ((gi * 5) % 18)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.2, "#D8E8EE" if gi % 2 else "#FFE09E", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFD47E", a=0.34)
    # Soft vertical lamp reflection shimmer beneath Ponte Vecchio arches
    for lx_r in (296, 418, 540, 662):
        for ri in range(4):
            c.rect("lit_night", lx_r - 12 + ri * 2, 204 + ri * 3.2, 24 - ri * 4, 1.4, "#FFD888", a=0.36 - ri * 0.06)


def _draw_duomo_and_giotto(c: PlaceSceneCanvas) -> None:
    # Low warm ochre & terracotta Florentine rooftops anchoring the Duomo
    for bx_r, bw_r, bh_r, rcol in [
        (220, 56, 46, "#DCA46E"), (278, 48, 54, "#C87A56"), (328, 42, 42, "#E4BA82"),
        (586, 48, 48, "#CE825C"), (636, 52, 56, "#E2B278"), (690, 50, 44, "#C67C58"),
    ]:
        c.rect("mid_landmark", bx_r, 186 - bh_r, bw_r, bh_r, rcol)
        c.poly(
            "mid_landmark",
            [(bx_r - 2, 186 - bh_r), (bx_r + 6, 178 - bh_r), (bx_r + bw_r - 6, 178 - bh_r), (bx_r + bw_r + 2, 186 - bh_r)],
            "#A84E36",
        )
        for wx_r in (bx_r + 9, bx_r + 26):
            c.rect("mid_landmark", wx_r, 194 - bh_r, 7.5, 10, "#2E3642")
            if (wx_r // 10) % 2 == 0:
                c.rect("lit_night", wx_r + 0.9, 195 - bh_r, 5.7, 8.2, "#FFE29C", a=0.72)

    # Secondary icon: Palazzo Vecchio crenellated tower silhouette rising right of Duomo!
    pvx, pvw = 602.0, 22.0
    c.rect("mid_landmark", pvx, 74, pvw, 72, grad=lin_grad(pvx, 74, pvx + pvw, 74, "#CCA87E", "#987854"))
    c.rect("mid_landmark", pvx - 4, 64, pvw + 8, 12, "#C49E74")
    for mx_p in range(int(pvx - 4), int(pvx + pvw + 4), 7):
        c.rect("mid_landmark", mx_p, 59, 4.4, 5.2, "#D2AE84")
    c.rect("mid_landmark", pvx + 2, 50, pvw - 4, 10, "#C4A078")
    c.rect("mid_landmark", pvx + 6, 52, 10, 6.5, "#2C323C")
    c.rect("lit_night", pvx + 7, 53, 8, 4.5, "#FFE29C", a=0.78)
    c.poly("mid_landmark", [(pvx, 50), (pvx + pvw * 0.5, 42), (pvx + pvw, 50)], "#B8946C")
    c.rect("mid_landmark", pvx + 10.2, 34, 1.6, 8, "#3C322A")

    # Giotto's soaring striped Carrara-Prato marble CAMPANILE belltower (x=368..398)
    gx_c, gw_c = 368.0, 29.0
    c.rect("mid_landmark", gx_c, 48, gw_c, 138, grad=lin_grad(gx_c, 48, gx_c + gw_c, 48, "#FAF6EE", "#D4CCC0"))
    for sy_c in range(54, 182, 10):
        c.rect("mid_landmark", gx_c + 1.5, sy_c, gw_c - 3, 2.2, "#386852", a=0.76)
        c.rect("mid_landmark", gx_c + 1.5, sy_c + 4.5, gw_c - 3, 1.4, "#CE8A84", a=0.60)
    for wy_c in (60, 88, 118):
        c.path(
            "mid_landmark",
            f"M{gx_c + 6.5},{wy_c + 19}L{gx_c + 6.5},{wy_c + 6}Q{gx_c + 14.5},{wy_c - 1},{gx_c + 22.5},{wy_c + 6}L{gx_c + 22.5},{wy_c + 19}Z",
            "#2E3640",
        )
        c.rect("lit_night", gx_c + 8.0, wy_c + 7, 13, 11, "#FFE29C", a=0.76)
        c.rect("mid_landmark", gx_c + 13.8, wy_c + 4, 1.4, 15, "#FAF6EE")
    c.rect("mid_landmark", gx_c - 3.5, 44, gw_c + 7, 4.8, "#FAF6EE")
    for bm in range(5):
        c.rect("mid_landmark", gx_c - 2 + bm * 6.8, 41.5, 3.2, 2.8, "#386852")

    # HERO LANDMARK: BRUNELLESCHI'S SOARING TERRACOTTA DUOMO DOME (cx=494!)
    cx = 494.0
    drum_y = 128.0
    c.rect("mid_landmark", cx - 58, drum_y, 116, 58, grad=lin_grad(cx - 58, drum_y, cx + 58, drum_y, "#FAF6EE", "#D2C8BC"))
    for hy_d in (drum_y + 4, drum_y + 38, drum_y + 52):
        c.rect("mid_landmark", cx - 58, hy_d, 116, 3.2, "#386852", a=0.80)
    # Iconic marble blind arcade + pierced stone balustrade crowning the drum
    for bx_d in range(int(cx - 54), int(cx + 52), 9):
        c.rect("mid_landmark", bx_d, drum_y - 3.8, 2.2, 4.0, "#FAF6EE")
        c.rect("mid_landmark", bx_d + 2, drum_y + 41, 5.2, 9.0, "#386852", a=0.35)
    c.rect("mid_landmark", cx - 60, drum_y - 5.2, 120, 2.4, "#EFE8DC")
    # Circular drum oculus windows glowing softly at Blue Hour
    for ox_d in (cx - 39, cx - 13, cx + 13, cx + 39):
        c.ellipse("mid_landmark", ox_d, drum_y + 22, 6.6, 6.6, "#386852")
        c.ellipse("mid_landmark", ox_d, drum_y + 22, 4.6, 4.6, "#24323E")
        c.ellipse("lit_night", ox_d, drum_y + 22, 4.1, 4.1, "#FFE49C", a=0.86)
    # Soaring 8-sided terracotta brick dome curve + warm herringbone tile flecks
    c.path(
        "mid_landmark",
        f"M{cx - 55},{drum_y}Q{cx - 49},{58},{cx},{44}Q{cx + 49},{58},{cx + 55},{drum_y}Z",
        grad=lin_grad(cx - 55, 44, cx + 55, drum_y, "#DE6E4A", "#943A26"),
    )
    for ti in range(44):
        ty_d = 60 + ((ti * 7) % 62)
        half_w = 48.0 * ((ty_d - 44.0) / 84.0) ** 0.58
        tx_d = cx - half_w + ((ti * 23) % max(4, int(half_w * 2)))
        c.rect("mid_landmark", tx_d, ty_d, 4.4, 1.5, "#F2946C" if ti % 2 else "#782E1E", a=0.34)
    # Crisp radiating white Carrara marble dome ribs!
    for rb in (-39, -19.5, 0, 19.5, 39):
        c.path(
            "mid_landmark",
            f"M{cx + rb},{drum_y}Q{cx + rb * 0.85},{62},{cx},{45}L{cx + 2.0},{45}Q{cx + rb * 0.85 + 2.4},{62},{cx + rb + 3.2},{drum_y}Z",
            "#FAF6EE",
            a=0.88,
        )
    # White marble Renaissance lantern cupola & gilded summit sphere!
    c.rect("mid_landmark", cx - 9.5, 28, 19, 17, "#FAF6EE")
    c.rect("lit_night", cx - 6.2, 31, 12.4, 10, "#FFF2C0", a=0.90)
    c.glow_halo(cx, 35, 16, "#FFE6A2", "#E89A50", 0.30)
    c.poly("mid_landmark", [(cx - 10.5, 28), (cx, 12), (cx + 10.5, 28)], "#EFE8DC")
    c.ellipse("mid_landmark", cx, 10.5, 3.2, 3.2, "#E8C468")

    # Iconic PONTE VECCHIO with cantilevered pastel goldsmith shop bays on timber corbels!
    c.rect("near_street", 220, 178, 520, 16, "#DFB06E")
    shop_cols = ["#E8BE82", "#DF967A", "#E6D2A2", "#D4886A", "#C4B48C"]
    for si, sx_p in enumerate(range(232, 720, 26)):
        scol = shop_cols[si % len(shop_cols)]
        # Timber corbel struts supporting overhanging goldsmith shops above river!
        c.poly("near_street", [(sx_p + 2, 193), (sx_p + 5, 193), (sx_p + 5, 199)], "#5C3A26")
        c.poly("near_street", [(sx_p + 21, 193), (sx_p + 18, 193), (sx_p + 18, 199)], "#5C3A26")
        sh_h = 16 + (si % 3) * 3
        c.rect("near_street", sx_p, 193 - sh_h, 24.5, sh_h, scol)
        c.poly("near_street", [(sx_p - 1, 193 - sh_h), (sx_p + 12, 188 - sh_h), (sx_p + 25.5, 193 - sh_h)], "#A64E36")
        c.rect("near_street", sx_p + 5, 197 - sh_h, 6.2, 7.0, "#386452")
        c.rect("lit_night", sx_p + 5.9, 198 - sh_h, 4.4, 5.2, "#FFE29C", a=0.84)
        c.rect("near_street", sx_p + 14, 197 - sh_h, 6.2, 7.0, "#386452")
        if si % 2 == 0:
            c.rect("lit_night", sx_p + 14.9, 198 - sh_h, 4.4, 5.2, "#FFE29C", a=0.84)
    # Three stone river arches underneath Ponte Vecchio
    for ax_v in (296, 418, 540, 662):
        c.path("near_street", f"M{ax_v - 44},206Q{ax_v},188,{ax_v + 44},206L{ax_v + 44},193L{ax_v - 44},193Z", "#C69454")
        c.path("near_street", f"M{ax_v - 38},206Q{ax_v},190,{ax_v + 38},206Z", "#1B3444")


def _draw_florentine_palazzi_and_lungarno(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for side, bx, bw, btop, w_hi, w_lo, awc in [
        ("L", 6.0, 214.0, 74.0, "#DF9E5C", "#AA6E38", "#8E2E36"),
        ("R", 740.0, 214.0, 76.0, "#CE7E56", "#985036", "#28564A"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        for fi in range(60):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 200), btop + 8 + ((fi * 17) % 124), 4.6, 1.4, "#FFF4E4" if fi % 2 else "#5A3624", a=0.28)
        c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.5, "#F4E8D4", "#FFFDF6", "#7E5E48")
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
        c.rect("mid_architecture", bx + 8, gy - 58, bw - 16, 58, "#382622")
        c.rect("mid_architecture", bx + 14, gy - 50, bw - 28, 36, "#584030")
        c.rect("lit_night", bx + 14, gy - 50, bw - 28, 36, "#FFD888", a=0.82)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, awc)
            c.rect(ln, bx + 142, gy - 46, 30, 32, awc)
            c.rect(ln, bx + 148, gy - 42, 18, 16, "#FFE6A4", a=0.88)
        for lp_x in (bx + 40, bx + 86, bx + 124):
            c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 4, gy - 72, bw - 8, 14, 10, awc, "#FAF4EA", "#1E1416")

    # Warm sandstone Lungarno parapet with piers, historic globe lamps & stone urns
    c.rect("near_street", 218, gy - 16, 524, 16, grad=lin_grad(218, gy - 16, 218, gy, "#CFC4B0", "#9A8E7E"))
    for bi in range(44):
        c.rect("near_street", 224 + bi * 11.8, gy - 15, 9.5, 13, "#C2B6A0" if bi % 2 else "#B2A690", a=0.45)
    c.rect("near_street", 216, gy - 19, 528, 3.8, "#ECE2D0")
    for lp_x in (256, 404, 556, 704):
        c.rect("near_street", lp_x - 7, gy - 20, 14, 20, "#C4B8A4")
        c.rect("near_street", lp_x - 8, gy - 22, 16, 2.6, "#ECE2D0")
        c.rect("near_street", lp_x - 1.5, gy - 54, 3.0, 32, "#2A2E34")
        c.ellipse("near_street", lp_x, gy - 56, 5.2, 5.2, "#FAF6EA")
        c.ellipse("lit_night", lp_x, gy - 56, 4.6, 4.6, "#FFF2C4")
        c.glow_halo(lp_x, gy - 56, 22, "#FFE6A2", "#E89242", 0.38)
        c.poly("lit_night", [(lp_x - 5, gy - 52), (lp_x + 5, gy - 52), (lp_x + 28, gy + 26), (lp_x - 28, gy + 26)], "#FFE6A2", a=0.14)
    # Cozy Lungarno café bistro tables flanking foreground
    for bx_t in (118, 842):
        c.rect("near_street", bx_t - 12, gy - 16, 24, 2.6, "#FAF6EE")
        c.rect("near_street", bx_t - 1.2, gy - 14, 2.4, 14, "#2B2B30")
        c.rect("near_street", bx_t - 8, gy - 1.8, 16, 2.0, "#2B2B30")
        c.rect("near_street", bx_t - 5, gy - 20, 3.4, 4.0, "#FAF4EC")
        c.rect("near_street", bx_t + 2, gy - 21, 3.4, 5.0, "#D88276")
        c.ellipse("lit_night", bx_t + 8, gy - 19, 1.5, 2.0, "#FFE69C")
        c.glow_halo(bx_t + 8, gy - 19, 8, "#FFE296", "#E89242", 0.28)
        for ch_x in (bx_t - 20, bx_t + 14):
            c.rect("near_street", ch_x, gy - 10, 7.6, 2.0, "#3A322C")
            c.rect("near_street", ch_x + (0 if ch_x < bx_t else 5.8), gy - 18, 1.8, 18, "#3A322C")

    # Pietra-serena gray-sandstone pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9A968E", "#625E58"))
    stone_cols = ["#AAA49C", "#86827C", "#B8B2AA", "#76726C"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 28 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F6F0E6", a=0.22)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6F0E6" if i % 2 else "#383634", a=0.20)


def build_florence() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "it/tuscany/florence",
        "Florence",
        "Duomo Dome · Giotto Campanile · Ponte Vecchio · Arno",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_arno(c)
    _draw_duomo_and_giotto(c)
    _draw_florentine_palazzi_and_lungarno(c)
    return c.to_scene_dict()
