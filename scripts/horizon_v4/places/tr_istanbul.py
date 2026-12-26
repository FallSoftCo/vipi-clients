"""#147 Turkey · Istanbul — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Bosphorus, Galata Tower & Ottoman Domes (shard-04):
  - Molten Anatolian sunset sky (deep indigo -> crimson-peach -> honey gold),
    soaring Bosphorus seabirds, cumulus banks, crescent moon & 36 stars
  - Unmistakable Golden Horn skyline: cylindrical conical-roofed GALATA TOWER
    flanked by cascading slate-lead Ottoman imperial mosque domes, semi-domes
    & slender needle pencil minarets topped by golden finials!
  - Shimmering Bosphorus Strait reflecting warm sunset & amber dome lights,
    gliding white-and-yellow Turkish VAPUR ferry & gentle seagull arcs
  - Waterfront bazaar awnings, glowing brass hanging Turkish lanterns,
    Mediterranean cypresses, moored wooden boats & Anatolian granite quay
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _minaret(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float = 6.2) -> None:
    top_y = base_y - h
    c.rect(layer, x - w * 0.5, top_y, w, h, grad=lin_grad(x - w * 0.5, top_y, x + w * 0.5, top_y, "#F6EFE2", "#C4B49C"))
    # Balcony ring (şerefe) with warm glowing ring light!
    c.rect(layer, x - w * 0.85, top_y + h * 0.30, w * 1.7, 3.6, "#EAE0CE")
    c.ellipse("lit_night", x, top_y + h * 0.30 + 1.8, w * 0.9, 1.5, "#FFE49C", a=0.72)
    # Steep Ottoman lead-slate conical spire cap (külah) & brass finial (alem)
    c.poly(layer, [(x - w * 0.55, top_y), (x, top_y - 24), (x + w * 0.55, top_y)], "#4A5A6A")
    c.rect(layer, x - 0.7, top_y - 30, 1.4, 6.2, "#E8C252")
    c.ellipse(layer, x, top_y - 31.2, 1.8, 1.8, "#E8C252")


def _draw_sky_and_bosphorus(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E224A", "#F4925E", 0.0, 0.96))
    c.rect("sky_haze", 0, 46, PLACE_VB_W, 150, grad=lin_grad(0, 46, 0, 196, "#B64E58", "#FFE2A6", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 128, 286, 114, grad=rad_grad(480, 128, 286, "#FFF2CE", "#DE6C48", 0.54, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE2BA", 0.30)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B4C0", 0.28)
    c.cumulus_bank(304, 42, 152, 13, "#6A486E", "#CE7276", "#FFE0A8", a=0.40, seed=53)
    c.cumulus_bank(678, 38, 166, 14, "#5A3E66", "#C06670", "#FCD4A0", a=0.40, seed=71)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    # Soaring Bosphorus seabirds silhouetted over sunset
    for bx_s, by_s, sc in [(378, 72, 1.0), (398, 64, 0.82), (562, 68, 0.90), (584, 78, 0.78), (484, 58, 0.74)]:
        c.path("sky_haze", f"M{bx_s - 6 * sc},{by_s}Q{bx_s - 2 * sc},{by_s - 4 * sc},{bx_s},{by_s - 1 * sc}Q{bx_s + 2 * sc},{by_s - 4 * sc},{bx_s + 6 * sc},{by_s}Q{bx_s + 2 * sc},{by_s - 1.5 * sc},{bx_s},{by_s + 1 * sc}Q{bx_s - 2 * sc},{by_s - 1.5 * sc},{bx_s - 6 * sc},{by_s}Z", "#2E2634", a=0.72)
    for i in range(36):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Soft distant Asian-side Üsküdar ridge & Maiden's Tower echo
    c.path("far_horizon", "M0,186Q180,148,380,158Q580,144,780,162Q890,154,960,172L960,186Z", "#5A4458", a=0.72)
    # Shimmering Bosphorus Strait water reflecting golden sunset!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 54, grad=lin_grad(0, 178, 0, 232, "#244A64", "#12283A"))
    for gi in range(126):
        gx_w = 18 + ((gi * 53 + (gi // 7) * 19) % 924)
        gy_w = 182 + ((gi * 7) % 46)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#F6C892" if gi % 2 else "#D6E8F0", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFB866", a=0.30)


def _draw_istanbul_landmarks_and_quay(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Distant Golden Horn hillside tiered terracotta roofs behind mosques
    for hx_r, hw_r, hy_r, hcol in [
        (206, 56, 146, "#C47858"), (264, 52, 138, "#D89A64"), (318, 48, 148, "#B46450"),
        (602, 54, 144, "#D28E5C"), (658, 50, 136, "#BA6E54"), (710, 56, 148, "#DCA46A"),
    ]:
        c.rect("mid_landmark", hx_r, hy_r, hw_r, 42, hcol)
        c.poly("mid_landmark", [(hx_r - 2, hy_r), (hx_r + 6, hy_r - 6), (hx_r + hw_r - 6, hy_r - 6), (hx_r + hw_r + 2, hy_r)], "#8E4234")
        c.ellipse("lit_night", hx_r + hw_r * 0.5, hy_r + 12, 2.2, 2.6, "#FFE29C", a=0.76)

    # Mediterranean cypresses flanking Galata Tower & cascading Ottoman mosque domes!
    for cx_t, by_t, h_t, w_t in [(296, 184, 52, 5.2), (314, 184, 62, 6.0), (372, 184, 56, 5.6), (626, 184, 58, 5.8)]:
        c.rect("mid_landmark", cx_t - 1.2, by_t - 8, 2.4, 8, "#4A3426")
        c.path("mid_landmark", f"M{cx_t - w_t},{by_t - 7}Q{cx_t - w_t * 1.1},{by_t - h_t * 0.56},{cx_t},{by_t - h_t}Q{cx_t + w_t * 1.1},{by_t - h_t * 0.56},{cx_t + w_t},{by_t - 7}Z", "#244234")
    # HERO LANDMARK 1: Iconic cylindrical GALATA TOWER rising on left ridge (x=326..356)!
    gtx = 340.0
    c.rect("mid_landmark", gtx - 15, 76, 30, 108, grad=lin_grad(gtx - 15, 76, gtx + 15, 76, "#E2CFAF", "#A69072"))
    for bi in range(44):
        c.rect("mid_landmark", gtx - 12 + ((bi * 11) % 22), 82 + ((bi * 9) % 88), 4.6, 1.5, "#F8ECE0" if bi % 2 else "#6E5C48", a=0.34)
    # Viewing balcony gallery + arched upper Romanesque windows!
    c.rect("mid_landmark", gtx - 18, 72, 36, 5.0, "#EFE4D0")
    for wx_g in (gtx - 10, gtx - 2, gtx + 6):
        c.rect("mid_landmark", wx_g, 82, 4.4, 9.0, "#2B2624", rx=1.8)
        c.rect("lit_night", wx_g + 0.7, 82.8, 3.0, 7.4, "#FFE29C", a=0.86)
    # Iconic steep dark-slate conical roof cap!
    c.poly("mid_landmark", [(gtx - 17, 72), (gtx, 32), (gtx + 17, 72)], "#4E5A68")
    c.rect("mid_landmark", gtx - 0.8, 22, 1.6, 10, "#E8C252")
    c.ellipse("mid_landmark", gtx, 20.5, 2.0, 2.0, "#E8C252")

    # HERO LANDMARK 2: Cascading Ottoman Imperial Mosque Domes & Twin Pencil Minarets (cx=528!)
    mx_c = 528.0
    # Lower limestone courtyard masonry base
    c.rect("mid_landmark", mx_c - 64, 134, 128, 52, grad=lin_grad(mx_c - 64, 134, mx_c + 64, 134, "#EFE4D0", "#C0B096"))
    # Side cascading semi-domes
    for sdx in (mx_c - 42, mx_c + 42):
        c.path("mid_landmark", f"M{sdx - 24},134Q{sdx},{102},{sdx + 24},134Z", "#5C6E7E")
    # Monumental central lead-slate Ottoman dome with warm arched drum windows!
    c.rect("mid_landmark", mx_c - 38, 120, 76, 16, "#E6D8C0")
    for dwi in range(7):
        c.rect("mid_landmark", mx_c - 32 + dwi * 10.0, 123, 5.2, 8.2, "#2A323C", rx=1.8)
        c.rect("lit_night", mx_c - 31.2 + dwi * 10.0, 123.8, 3.6, 6.6, "#FFE29C", a=0.80)
    c.path("mid_landmark", f"M{mx_c - 38},120Q{mx_c - 36},{76},{mx_c},{72}Q{mx_c + 36},{76},{mx_c + 38},120Z", grad=lin_grad(mx_c - 38, 72, mx_c + 38, 120, "#687C8E", "#3D4E5E"))
    c.rect("mid_landmark", mx_c - 0.9, 60, 1.8, 12, "#E8C252")
    c.ellipse("mid_landmark", mx_c, 58.2, 2.6, 2.6, "#E8C252")
    # Slender flanking pencil minarets!
    _minaret(c, "mid_landmark", mx_c - 68, 184, 108, 6.0)
    _minaret(c, "mid_landmark", mx_c + 68, 184, 108, 6.0)
    _minaret(c, "mid_landmark", mx_c - 90, 184, 88, 5.2)

    # Flanking Istanbul Grand-Bazaar waterfront townhouses with glowing Turkish lanterns!
    for bx, bw, btop, hi, lo, awc in [
        (6, 194, 80, "#CE7A58", "#985038", "#9A2830"),
        (760, 194, 82, "#C89858", "#966C3A", "#1E5650"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, hi, lo))
        for ti in range(int(bw // 12)):
            c.ellipse("mid_architecture", bx + 6 + ti * 12, btop - 4.0, 6.2, 3.6, "#A64A32" if ti % 2 else "#843624")
        for fi in range(44):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 178), btop + 10 + ((fi * 17) % 114), 4.6, 1.4, "#FFF6EC" if fi % 2 else "#5A3022", a=0.28)
        for wy in (btop + 14, btop + 54):
            for wx in (bx + 22, bx + 84, bx + 146):
                c.rect("mid_architecture", wx - 1.6, wy - 1.6, 25.2, 27.2, "#FAF4E6")
                c.rect("mid_architecture", wx, wy, 22, 24, "#24303C")
                c.rect("lit_night", wx + 1.0, wy + 1.0, 20, 22, "#FFE29C", a=0.80)
                c.rect("mid_architecture", wx + 10.4, wy, 1.2, 24, "#FAF4E6")
                c.rect("mid_architecture", wx, wy + 11.4, 22, 1.2, "#FAF4E6")
                c.rect("mid_architecture", wx - 3.6, wy + 22.8, 29.2, 2.0, "#24282E")
                for pk in range(5):
                    c.rect("mid_architecture", wx - 2.6 + pk * 6.4, wy + 17.6, 1.1, 5.2, "#24282E")
        c.scalloped_awning("mid_architecture", bx + 4, gy - 62, bw - 8, 13, 9, awc, "#FAF4EA", "#1E1416")
        c.rect("mid_architecture", bx + 10, gy - 49, bw - 20, 49, "#2C2220")
        c.rect("lit_night", bx + 16, gy - 42, bw - 32, 32, "#FFD888", a=0.84)
        # Hanging colorful mosaic Turkish bazaar lanterns under awnings!
        for lci, lcol in enumerate(["#E64A52", "#F4BC3A", "#38A89A", "#5678C4"]):
            lx_m = bx + 28 + lci * 44
            c.rect("mid_architecture", lx_m - 0.6, gy - 50, 1.2, 6, "#2A2422")
            c.ellipse("mid_architecture", lx_m, gy - 41, 4.2, 5.2, lcol)
            c.ellipse("lit_night", lx_m, gy - 41, 3.0, 3.8, "#FFF2C0", a=0.82)
            c.glow_halo(lx_m, gy - 41, 10, "#FFE498", lcol, 0.28)

    # Classic white-and-yellow Istanbul VAPUR commuter ferry gliding on the Bosphorus!
    fx_v = 480.0
    c.rect("near_street", 204, 184, 552, 26, "#1B4662", a=0.88)
    for gi in range(38):
        c.rect("near_street", 214 + ((gi * 49) % 532), 187 + ((gi * 5) % 18), 14 + (gi % 3) * 5, 1.2, "#F6C892" if gi % 2 else "#D8E8EE", a=0.34)
    c.poly("near_street", [(fx_v - 54, 198), (fx_v + 58, 198), (fx_v + 48, 208), (fx_v - 46, 208)], "#243038")
    c.rect("near_street", fx_v - 44, 186, 88, 12.5, "#FAF6EE", rx=2.2)
    c.rect("near_street", fx_v - 22, 178, 44, 8.8, "#FAF6EE", rx=1.6)
    c.rect("near_street", fx_v + 4, 169, 6.2, 9.5, "#F2BA36")
    c.rect("near_street", fx_v + 4, 169, 6.2, 2.6, "#24282E")
    for wi_v in range(6):
        wx_v = fx_v - 38 + wi_v * 13.0
        c.rect("near_street", wx_v, 189.5, 9.6, 4.8, "#263642")
        c.rect("lit_night", wx_v + 0.6, 190.1, 8.4, 3.6, "#FFE49C", a=0.90)

    # Granite Eminönü quay edge with ashlar blocks, iron railings, bollards & Istanbul waterfront lamps
    c.rect("near_street", 204, gy - 22, 552, 22, "#928A80")
    for bl in range(44):
        c.rect("near_street", 210 + bl * 12.4, gy - 20, 9.2, 17, "#A49C92" if bl % 2 else "#7A726A", a=0.52)
    c.rect("near_street", 202, gy - 25, 556, 3.6, "#EAE2D4")
    # Fluttering crimson Turkish flag atop harbour pole (right quay)
    c.rect("near_street", 726, gy - 82, 2.0, 58, "#383C42")
    c.path("near_street", f"M728,{gy - 81}Q740,{gy - 84},{752},{gy - 79}Q760,{gy - 76},{764},{gy - 78}L764,{gy - 63}Q756,{gy - 62},{748},{gy - 65}Q738,{gy - 68},{728},{gy - 65}Z", "#C8282C")
    c.ellipse("near_street", 741, gy - 72.5, 4.2, 4.2, "#FAF6EE")
    c.ellipse("near_street", 742.6, gy - 72.5, 3.4, 3.4, "#C8282C")
    c.ellipse("near_street", 748.5, gy - 72.5, 1.4, 1.4, "#FAF6EE")
    for i in range(120):
        c.rect("ground_surface", 6 + ((i * 59) % 948), gy + 2 + ((i * 23) % 82), 2.2, 1.2, "#F8F0E4" if i % 2 else "#38302A", a=0.22)
    c.rect("near_street", 204, gy - 40, 552, 2.0, "#1E2A32")
    for rx_i in range(210, 752, 16):
        c.rect("near_street", rx_i, gy - 40, 1.8, 15, "#1E2A32")
    for lx_a in (288, 672):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 46, "#1E2A32")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_a - 5, gy - 68), (lx_a + 5, gy - 68), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Warm Anatolian limestone & basalt cobblestone promenade pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E9284", "#665C52"))
    stone_cols = ["#AEA294", "#8A7E72", "#BCB0A2", "#7C7066"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#F8F0E4", a=0.20)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F8F0E4" if i % 2 else "#38302A", a=0.20)


def build_istanbul() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "tr/istanbul",
        "Istanbul",
        "Galata Tower · Ottoman Domes & Minarets · Bosphorus Vapur · Bazaar Lanterns",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_bosphorus(c)
    _draw_istanbul_landmarks_and_quay(c)
    return c.to_scene_dict()
