"""#127 Ireland · Dublin — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Ha'penny Bridge, Liffey & Temple Bar (shard-03):
  - Luminous Emerald Isle twilight sky (slate-indigo zenith -> soft rose-amber
    horizon glow), cumulus banks, cirrus streaks, crescent moon & 32 stars
  - Far horizon: Soft pale-verdigris Custom House neoclassical dome &
    Georgian brick quay roofs lining the north bank of the River Liffey
  - Hero landmark: Iconic white cast-iron elliptical arch of the HA'PENNY
    BRIDGE spanning the shimmering River Liffey with ornate lattice spandrels,
    arched white lantern portals & glowing reflections strictly above parapet!
  - Flanking Dublin architecture: famous crimson-painted Temple Bar corner
    pub with brass hanging lanterns & window flower boxes on left; classic
    Dublin Georgian red-brick townhouses with colorful gloss timber doors
    (emerald & mustard) & semicircular white fanlights on right
  - Foreground: Granite Liffey quayside parapet, ornate iron quay lamps &
    rain-slick Dublin cobbles reflecting warm pub & bridge glow
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_liffey(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1B2C48", "#EEB086", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        56,
        PLACE_VB_W,
        140,
        grad=lin_grad(0, 56, 0, 196, "#A26C80", "#FFE2AC", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        246,
        104,
        grad=rad_grad(480, 126, 246, "#FFF2CE", "#D68264", 0.44, 0.0),
    )
    c.cirrus_streak(190, 22, 180, 2.8, "#FFE6CC", 0.25)
    c.cirrus_streak(736, 18, 186, 3.0, "#ECC2D4", 0.26)
    c.cumulus_bank(312, 42, 148, 13, "#5A6088", "#C08896", "#F8D8B4", a=0.38, seed=41)
    c.cumulus_bank(674, 38, 162, 14, "#4E567E", "#B47E8C", "#F4CCA8", a=0.38, seed=67)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 16, "#FFF2C8", "#E6B478", 0.26)
    for i in range(32):
        sx = 20 + ((i * 239 + (i % 5) * 41 + 17) % 920)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Distant Georgian North Quay rowhouses & pale-copper Custom House dome!
    for bx_q, bw_q, bh_q, qcol in [
        (228, 48, 52, "#C89E7E"),
        (278, 44, 58, "#9E5E4E"),
        (324, 48, 50, "#D8C8AE"),
        (588, 46, 54, "#B86E58"),
        (636, 48, 60, "#D4C2A6"),
        (686, 46, 50, "#9E6A52"),
    ]:
        c.rect("far_horizon", bx_q, 186 - bh_q, bw_q, bh_q, qcol, a=0.86)
        c.rect("far_horizon", bx_q - 1, 183 - bh_q, bw_q + 2, 3.5, "#ECE2CC", a=0.82)
        for wx_q in (bx_q + 10, bx_q + 26):
            c.rect("far_horizon", wx_q, 194 - bh_q, 7.5, 11, "#2E3842")
            c.rect("far_horizon", wx_q, 212 - bh_q, 7.5, 11, "#2E3842")
            if (wx_q // 10) % 2 == 0:
                c.rect("lit_night", wx_q + 0.9, 195 - bh_q, 5.7, 9.0, "#FFE29C", a=0.62)
        c.rect("far_horizon", bx_q + 10, 173 - bh_q, 10, 10, "#9E5E4E")
        c.rect("far_horizon", bx_q + 12, 169 - bh_q, 2.6, 4.2, "#C47254")
        c.rect("far_horizon", bx_q + 16, 169 - bh_q, 2.6, 4.2, "#C47254")
    # Pale verdigris-copper Custom House classical dome & portico colonnade at center far horizon
    dx_ch = 480.0
    c.rect("far_horizon", dx_ch - 52, 146, 104, 40, "#EAE0CC", a=0.90)
    for ci_c in range(9):
        c.rect("far_horizon", dx_ch - 44 + ci_c * 10.6, 150, 2.8, 34, "#FCF8F0", a=0.86)
    c.rect("far_horizon", dx_ch - 18, 122, 36, 24, "#F2EAE0", a=0.92)
    c.path("far_horizon", f"M{dx_ch - 20},122Q{dx_ch},{84},{dx_ch + 20},122Z", grad=lin_grad(dx_ch - 20, 84, dx_ch + 20, 122, "#92BEB4", "#4A7870"))
    # Grounded golden cupola finial resting cleanly at quadratic Bezier dome apex (y=103!)
    c.ellipse("far_horizon", dx_ch, 100.5, 3.0, 5.2, "#D8BA68")

    # Shimmering River Liffey
    c.rect("mid_water", 0, 184, PLACE_VB_W, 48, grad=lin_grad(0, 184, 0, 232, "#244A5E", "#132B3A"))
    for gi in range(112):
        gx_w = 228 + ((gi * 49) % 504)
        gy_w = 197 + ((gi * 5) % 16)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.2, "#C4DCE6" if gi % 2 else "#FFE09E", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 9 + (gi % 3) * 5, 1.1, "#FFD47E", a=0.30)
    # White arched reflection of Ha'penny Bridge on River Liffey strictly above parapet!
    c.path("mid_water", "M288,204Q480,218,672,204", "#DCE8EE", a=0.22)
    for lx_r in (348, 480, 612):
        c.rect("lit_night", lx_r - 6, 204, 12, 2.0, "#FFE298", a=0.36)


def _draw_hapenny_bridge(c: PlaceSceneCanvas) -> None:
    # Hero Landmark: Iconic gleaming white cast-iron elliptical HA'PENNY BRIDGE!
    # Stone bridge abutments anchoring left & right quays
    c.rect("near_street", 220, 174, 48, 42, "#A69E92")
    c.rect("near_street", 692, 174, 48, 42, "#A69E92")
    # Sweeping outer white cast-iron bridge deck arch (spanning x=258..702)
    c.path("near_street", "M256,184Q480,126,704,184L704,193Q480,136,256,193Z", "#FAF6EE")
    c.path("near_street", "M256,174Q480,116,704,174L704,184Q480,126,256,184Z", "#E2DCD2")
    # Delicate white vertical iron railing pickets following the arched deck
    for ri in range(37):
        t = ri / 36.0
        px = 262 + t * 436
        # Quadratic bezier y along arc from (262,174) control (480,116) to (698,174)
        py = (1 - t) ** 2 * 174 + 2 * (1 - t) * t * 116 + t ** 2 * 174
        c.rect("near_street", px - 0.8, py - 11, 1.6, 12, "#FAF6EE")
        if ri % 6 == 0:
            c.rect("near_street", px - 1.8, py - 13, 3.6, 14, "#F2ECE0")
    # Iconic center & flanking arched white cast-iron lamp portals firmly rooted on Ha'penny Bridge arch!
    for lx_p, ly_p in [(352.0, 160.0), (480.0, 146.0), (608.0, 160.0)]:
        c.rect("near_street", lx_p - 8, ly_p - 20, 2.2, 22, "#FAF6EE")
        c.rect("near_street", lx_p + 5.8, ly_p - 20, 2.2, 22, "#FAF6EE")
        c.path("near_street", f"M{lx_p - 8},{ly_p - 20}Q{lx_p},{ly_p - 28},{lx_p + 8},{ly_p - 20}", "#FAF6EE")
        c.ellipse("near_street", lx_p, ly_p - 21, 3.2, 3.4, "#FFF4CE")
        c.ellipse("lit_night", lx_p, ly_p - 21, 3.8, 4.0, "#FFE8A2", a=0.96)
        c.glow_halo(lx_p, ly_p - 21, 14, "#FFE498", "#F0A252", 0.32)


def _draw_temple_bar_and_georgian_doors(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT: Iconic crimson-painted Dublin TEMPLE BAR pub facade (x=6..218)
    lx, lw, ltop = 6.0, 212.0, 76.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#9E2A32", "#6E1C24"))
    for bi in range(58):
        c.rect("mid_architecture", lx + 6 + ((bi * 29) % 198), ltop + 8 + ((bi * 13) % 72), 6.2, 2.2, "#BC424A" if bi % 2 else "#521218", a=0.34)
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#F4E8D4", "#FFFDF6", "#6A1E24")
    # Georgian upper sash windows with crisp white frames & red geranium boxes!
    for wy_l in (ltop + 16, ltop + 56):
        for wx_l in (lx + 20, lx + 86, lx + 150):
            c.rect("mid_architecture", wx_l - 2, wy_l - 2, 40, 32, "#FAF6EE")
            c.rect("mid_architecture", wx_l, wy_l, 36, 28, "#22303C")
            c.rect("lit_night", wx_l + 1.4, wy_l + 1.4, 33.2, 25.2, "#FFE29C", a=0.80)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_l + 17.2, wy_l, 1.5, 28, "#F8F2E8")
                c.rect(ln, wx_l, wy_l + 13, 36, 1.3, "#F8F2E8")
            # Lush floral window box beneath upper panes
            if wy_l == ltop + 16:
                c.rect("mid_architecture", wx_l - 1, wy_l + 27, 38, 4.5, "#285038")
                for fi in range(5):
                    c.ellipse("mid_architecture", wx_l + 4 + fi * 7.5, wy_l + 26.5, 2.8, 2.4, "#F26E84" if fi % 2 else "#F6D458")
    # Glowing Temple Bar ground-floor pub bay + brass pendant lamps & striped awning
    c.rect("mid_architecture", lx + 8, gy - 58, lw - 16, 58, "#7E1E26")
    c.rect("mid_architecture", lx + 14, gy - 50, lw - 28, 36, "#4A3224")
    c.rect("lit_night", lx + 14, gy - 50, lw - 28, 36, "#FFD888", a=0.84)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#54141A")
        for dv_x in (lx + 54, lx + 94, lx + 134):
            c.rect(ln, dv_x, gy - 50, 2.4, 36, "#7E1E26")
        c.rect(ln, lx + 144, gy - 46, 30, 32, "#1E4E3A")
        c.rect(ln, lx + 150, gy - 42, 18, 16, "#FFE6A4", a=0.88)
    for lp_x in (lx + 34, lx + 74, lx + 114):
        c.ellipse("lit_night", lp_x, gy - 40, 3.2, 3.0, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 11, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 4, gy - 72, lw - 8, 14, 10, "#1E4E3A", "#F8F2E4", "#12241C")

    # RIGHT: Classic Dublin Georgian Red-Brick Townhouses with COLORFUL DOORS & white fanlights!
    rx, rw, rtop = 742.0, 212.0, 76.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#9E5242", "#6A3228"))
    for bi in range(68):
        c.rect("mid_architecture", rx + 6 + ((bi * 29) % 198), rtop + 8 + ((bi * 13) % 74), 6.2, 2.2, "#BC6C58" if bi % 2 else "#52241E", a=0.34)
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#F4E8D4", "#FFFDF6", "#6E4A3E")
    for wy_r in (rtop + 16, rtop + 56):
        for wx_r in (rx + 20, rx + 86, rx + 150):
            c.rect("mid_architecture", wx_r - 2, wy_r - 2, 40, 32, "#FAF6EE")
            c.rect("mid_architecture", wx_r, wy_r, 36, 28, "#22303C")
            c.rect("lit_night", wx_r + 1.4, wy_r + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_r + 17.2, wy_r, 1.5, 28, "#F8F2E8")
                c.rect(ln, wx_r, wy_r + 13, 36, 1.3, "#F8F2E8")
    # Iconic twin colorful Dublin Georgian doors (emerald green & warm ochre-gold) with white fanlights!
    for dx_d, dcol in [(rx + 32, "#1E6C4E"), (rx + 122, "#D8A22E")]:
        c.rect("mid_architecture", dx_d - 4, gy - 54, 48, 54, "#FAF6EE")
        c.rect("mid_architecture", dx_d + 2, gy - 44, 36, 44, dcol)
        c.path("mid_architecture", f"M{dx_d + 2},{gy - 44}Q{dx_d + 20},{gy - 58},{dx_d + 38},{gy - 44}Z", "#263644")
        c.path("lit_night", f"M{dx_d + 4},{gy - 44}Q{dx_d + 20},{gy - 55},{dx_d + 36},{gy - 44}Z", "#FFE6A4", a=0.90)
        for fi_f in (-8, 0, 8):
            c.poly("mid_architecture", [(dx_d + 20, gy - 44), (dx_d + 20 + fi_f, gy - 55), (dx_d + 21.2 + fi_f, gy - 55), (dx_d + 21.2, gy - 44)], "#FAF6EE")
        c.ellipse("mid_architecture", dx_d + 20, gy - 22, 2.2, 2.2, "#E8C468")
        c.ellipse("mid_architecture", dx_d + 32, gy - 18, 1.6, 1.6, "#E8C468")

    # Granite Liffey quayside parapet wall, cast-iron bollards & rain-slick Dublin cobblestones
    c.rect("near_street", 218, gy - 16, 524, 16, grad=lin_grad(218, gy - 16, 218, gy, "#A8A29A", "#726C66"))
    c.rect("near_street", 216, gy - 19, 528, 3.8, "#E2DCD0")
    for blx in (272, 368, 480, 592, 688):
        c.rect("near_street", blx - 3.0, gy - 26, 6.0, 10, "#242A2E")
        c.ellipse("near_street", blx, gy - 26, 4.0, 2.2, "#343A40")
    for pi_l in range(14):
        c.rect("near_street", 236 + pi_l * 36, gy - 14, 1.8, 12, "#868078", a=0.45)
    # Potted boxwood & emerald fern planters flanking colorful Georgian Dublin doors
    for plx in (762, 830, 852, 920):
        c.rect("near_street", plx - 4.0, gy - 11, 8.0, 11, "#2A2E32")
        c.ellipse("near_street", plx, gy - 17, 5.4, 5.8, "#2F5E3E")
        c.ellipse("near_street", plx - 1.5, gy - 19, 2.8, 3.0, "#629C60", a=0.70)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#86827E", "#504E4E"))
    stone_cols = ["#98948E", "#76726E", "#A6A29C", "#666260"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 9
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#EFEAE4", a=0.22)
            x_cur += w
            idx += 1
    for px_w, pw_w, py_w in [(152, 56, gy + 28), (480, 62, gy + 38), (792, 48, gy + 28)]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.0, "#FFD888", a=0.18)
    for i in range(620):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F4EFEA" if i % 2 else "#302E2E", a=0.20)


def build_dublin() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ie/dublin",
        "Dublin",
        "Ha'penny Bridge · River Liffey · Temple Bar · Georgian Doors",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_liffey(c)
    _draw_hapenny_bridge(c)
    _draw_temple_bar_and_georgian_doors(c)
    return c.to_scene_dict()
