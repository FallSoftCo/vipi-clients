"""#097 Prenzlauer Berg, Berlin — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Wasserturm, Kollwitzplatz & Pastel Altbaus (shard-03):
  - Soft golden Berlin afternoon-to-Blue-Hour sky over leafy chestnut treetops,
    cirrus streaks, crescent moon & 32 stars
  - Hero landmark: Iconic cylindrical red-brick WASSERTURM ("Dicker Hermann")
    water tower crowned by corbeled brick arcades, conical slate roof,
    patinated copper cupola finial & lush tiered park mound with wrought-iron
    railing framed by pastel Kollwitzkiez Altbau rowhouses!
  - Left architecture: Pastel peach Altbau with terracotta mansard & dormers,
    stucco pilasters, window pediments, overflowing flower boxes, Eisdiele
    blade sign, chalkboard easel & glowing Edison pendants!
  - Right architecture: Pastel mint-green Altbau with slate mansard & dormers,
    Juliette balconies, bookshop & Weinbar shelves, bistro table & crimson
    scalloped awning!
  - Foreground: Wide cobblestone Kollwitzplatz square, sculpted chestnut
    trees, slatted wooden park bench & vintage Berlin gas streetlamps!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_wasserturm_and_park(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#223066", "#FFAC76", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 196, "#DA6A64", "#FFE4A6", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 224, 114, grad=rad_grad(480, 128, 224, "#FFF6D6", "#EC7E5A", 0.54, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=11)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=31)
    mx, my = 876.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 219 + (i % 5) * 41 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Flanking pastel Kollwitzkiez Altbau rowhouses framing the Wasserturm Park
    for bx_r, bw_r, bh_r, wall_c, roof_c in [
        (238, 66, 94, "#E8C8B4", "#8A5446"),
        (304, 62, 106, "#D8DEC8", "#5E6E64"),
        (594, 64, 102, "#F2DEBA", "#9A6244"),
        (658, 68, 92, "#C8D6DE", "#566272"),
    ]:
        top_r = gy - bh_r
        c.rect("far_horizon", bx_r, top_r, bw_r, bh_r, wall_c)
        c.poly("far_horizon", [(bx_r - 2, top_r), (bx_r + 9, top_r - 13), (bx_r + bw_r - 9, top_r - 13), (bx_r + bw_r + 2, top_r)], roof_c)
        c.rect("far_horizon", bx_r - 1, top_r - 1, bw_r + 2, 2.4, "#FAF2E4", a=0.72)
        c.rect("far_horizon", bx_r + bw_r * 0.5 - 6, top_r - 19, 6, 8, "#6E4C42")
        for ry in range(int(top_r) + 12, int(gy) - 24, 24):
            for wx_r in range(bx_r + 10, bx_r + bw_r - 12, 18):
                c.rect("far_horizon", wx_r - 1, ry - 1.5, 11, 2.0, "#FAF2E4", a=0.72)
                c.rect("far_horizon", wx_r, ry, 9, 14, "#34424E")
                if ((wx_r // 18) + (ry // 24)) % 2 == 0 and not (240 <= wx_r <= 268 or 692 <= wx_r <= 722):
                    c.rect("lit_night", wx_r + 1.2, ry + 1.2, 6.6, 11.6, "#FFE49E", a=0.72)

    # Tiered leafy Wasserturm Park mound & wrought-iron Berlin railing
    cx = 480.0
    c.path("mid_water", f"M220,{gy}Q348,154,480,150Q616,154,744,{gy}Z", grad=lin_grad(220, 150, 220, gy, "#5B8B50", "#2A5035"))
    c.path("mid_water", f"M228,{gy}Q356,174,480,170Q608,174,736,{gy}Z", "#264830", a=0.58)
    for tier, cnt, y_base, y_span, rx_b, ry_b, cols in [
        (0, 72, 160, 22, 11.0, 6.5, ("#4A7B46", "#5D9054", "#6FA25A")),
        (1, 96, 174, 26, 9.6, 5.8, ("#35663E", "#447848", "#588C52")),
        (2, 84, 192, 34, 8.8, 5.2, ("#264E32", "#315D3C", "#3E6E46")),
    ]:
        for i in range(cnt):
            fx = 232 + ((i * 53 + tier * 29 + (i // 5) * 17) % 500)
            fy = y_base + ((i * 19 + tier * 11) % y_span)
            c.ellipse("mid_water", fx, fy, rx_b + (i % 3) * 2.2, ry_b + (i % 2) * 1.6, cols[i % 3], a=0.92)
    # Low wrought-iron park border fence along Kollwitzplatz edge
    c.rect("mid_water", 232, gy - 11, 496, 1.5, "#23302E", a=0.88)
    c.rect("mid_water", 232, gy - 4, 496, 1.4, "#23302E", a=0.88)
    for px_f in range(236, 728, 12):
        c.rect("mid_water", px_f, gy - 12, 1.3, 12, "#23302E", a=0.86)
        if px_f % 48 == 4:
            c.rect("mid_water", px_f - 1.4, gy - 14, 4.1, 14, "#1E2826", a=0.95)

    # HERO LANDMARK: Cylindrical red-brick WASSERTURM ("Dicker Hermann", cx=480)
    tw = 76.0
    left_x, right_x = cx - tw * 0.5, cx + tw * 0.5
    c.rect("mid_landmark", left_x, 86, tw, gy - 86, grad=lin_grad(left_x, 86, right_x, 86, "#C4634C", "#6E2B20"))
    # Sunlit left vertical cylinder sheen & cool right ambient occlusion
    c.rect("mid_landmark", left_x + 11, 90, 12, gy - 90, "#DE8268", a=0.22)
    c.rect("mid_landmark", right_x - 14, 90, 14, gy - 90, "#3D1814", a=0.24)
    # Subtle horizontal brick coursing bands & scattered weathered bricks
    for by in range(118, int(gy) - 4, 7):
        c.rect("mid_landmark", left_x + 2, by, tw - 4, 0.9, "#5E241C", a=0.24)
    for bi in range(96):
        rx_b = left_x + 4 + ((bi * 17 + (bi // 7) * 9) % int(tw - 12))
        ry_b = 119 + ((bi * 14) % 102)
        c.rect("mid_landmark", rx_b, ry_b, 5.4, 2.2, "#D47860" if bi % 3 == 0 else "#5A221A", a=0.34)
    # Horizontal stone string courses
    c.rect("mid_landmark", left_x - 1.5, 114, tw + 3, 2.8, "#C9BAA6")
    c.rect("mid_landmark", left_x - 1.5, 166, tw + 3, 2.4, "#B8A896")
    # Corbeled brick arcade ring beneath the conical slate cap
    c.rect("mid_landmark", left_x - 5, 76, tw + 10, 12, "#9B4432")
    for cor_x in range(int(left_x - 3), int(right_x + 2), 8):
        c.rect("mid_landmark", cor_x, 82, 4.8, 7.2, "#C66852")
        c.rect("mid_landmark", cor_x + 4.8, 84, 3.2, 5.2, "#4F2018", a=0.75)
    c.rect("mid_landmark", left_x - 7, 73, tw + 14, 3.8, "#D4745C")
    c.rect("mid_landmark", left_x - 6, 76.8, tw + 12, 1.8, "#4A1E16", a=0.6)
    # 4 arched upper gallery windows with stone sills & dark mullions
    for wx_t in range(int(cx - 28), int(cx + 28), 15):
        c.path("mid_landmark", f"M{wx_t - 1},112L{wx_t - 1},97Q{wx_t + 4},90,{wx_t + 9},97L{wx_t + 9},112Z", "#D8C8B4")
        c.path("mid_landmark", f"M{wx_t},111L{wx_t},98Q{wx_t + 4},93,{wx_t + 8},98L{wx_t + 8},111Z", "#262022")
        c.rect("mid_landmark", wx_t - 1.5, 111.5, 11, 2.2, "#E4D8C6")
        c.path("lit_night", f"M{wx_t + 1.0},110L{wx_t + 1.0},99Q{wx_t + 4},95,{wx_t + 7.0},99L{wx_t + 7.0},110Z", "#FFE6A2", a=0.84)
        c.rect("lit_night", wx_t + 3.6, 95, 0.9, 15.5, "#362620", a=0.85)
    # Recessed lower arched brick doorway with double timber doors & warm lantern
    c.path("mid_landmark", f"M{cx - 12},{gy}L{cx - 12},{gy - 34}Q{cx},{gy - 46},{cx + 12},{gy - 34}L{cx + 12},{gy}Z", "#D6C4AE")
    c.path("mid_landmark", f"M{cx - 9.5},{gy}L{cx - 9.5},{gy - 33}Q{cx},{gy - 42},{cx + 9.5},{gy - 33}L{cx + 9.5},{gy}Z", "#2A1F1D")
    c.rect("mid_landmark", cx - 0.8, gy - 38, 1.6, 38, "#1A1210")
    c.ellipse("mid_landmark", cx, gy - 26, 2.8, 3.4, "#FFE8A8", a=0.86)
    c.ellipse("lit_night", cx, gy - 26, 3.2, 3.8, "#FFF2BE", a=0.95)
    c.glow_halo(cx, gy - 26, 13, "#FFE296", "#E89242", 0.30)
    # Conical slate roof, patinated copper lantern cupola & finial
    c.poly("mid_landmark", [(left_x - 9, 73), (cx, 40), (right_x + 9, 73)], grad=lin_grad(cx - 46, 40, cx + 46, 73, "#566876", "#2C3844"))
    c.poly("mid_landmark", [(left_x - 9, 73), (cx, 40), (cx - 10, 73)], "#748A9A", a=0.30)
    c.rect("mid_landmark", cx - 6.5, 36, 13, 6.5, "#4E8A7E")
    c.rect("mid_landmark", cx - 4.0, 37.5, 8.0, 3.5, "#2C4C46")
    c.poly("mid_landmark", [(cx - 8.5, 36), (cx, 28), (cx + 8.5, 36)], "#62A496")
    c.rect("mid_landmark", cx - 1.0, 21, 2.0, 8, "#3E7068")
    c.ellipse("mid_landmark", cx, 21, 2.1, 2.1, "#D8B064")


def _draw_altbau_window(c: PlaceSceneCanvas, wx: float, wy: float, balcony: bool = False) -> None:
    # Triangular/stepped stucco pediment, reveal, cross-mullions, and optional Juliette balcony
    c.poly("mid_architecture", [(wx - 4, wy - 4), (wx + 18, wy - 10), (wx + 40, wy - 4)], "#FAF4E8")
    c.rect("mid_architecture", wx - 3, wy - 4, 42, 3.5, "#EEE4D2")
    c.rect("mid_architecture", wx, wy, 36, 38, "#FAF4E6")
    c.rect("mid_architecture", wx + 2.2, wy + 2.5, 31.6, 33, "#243440")
    c.rect("mid_architecture", wx + 17.4, wy + 2, 1.2, 34, "#4A5C68", a=0.82)
    c.rect("mid_architecture", wx + 2.2, wy + 16, 31.6, 1.2, "#4A5C68", a=0.78)
    c.rect("lit_night", wx + 2.8, wy + 3, 30.4, 32, "#FFE29C", a=0.78)
    c.rect("lit_night", wx + 17.4, wy + 2.5, 1.2, 33, "#362820", a=0.90)
    c.rect("lit_night", wx + 2.8, wy + 16, 30.4, 1.2, "#362820", a=0.86)
    c.rect("mid_architecture", wx - 2.5, wy + 37.5, 41, 3.2, "#FAF2E4")
    if balcony:
        c.rect("mid_architecture", wx - 2, wy + 24, 40, 1.4, "#243030")
        c.rect("mid_architecture", wx - 2, wy + 37, 40, 1.6, "#243030")
        for bx_i in range(0, 40, 6):
            c.rect("mid_architecture", wx - 1.5 + bx_i, wy + 24, 1.2, 13.5, "#243030")
    else:
        c.rect("mid_architecture", wx - 1, wy + 33, 38, 5.5, "#A65A3E", rx=0.8)
        for fi, fcol in enumerate(["#E04E72", "#F2CE42", "#F47E4E", "#8A5EC2", "#E04E72"]):
            c.ellipse("mid_architecture", wx + 4 + fi * 7.2, wy + 31.5, 3.2, 2.8, fcol)


def _draw_mansard_and_dormers(c: PlaceSceneCanvas, x: float, w: float, top: float, roof_lo: str, roof_hi: str) -> None:
    c.poly("mid_architecture", [(x - 3, top), (x + 12, top - 22), (x + w - 12, top - 22), (x + w + 3, top)], grad=lin_grad(x, top - 22, x, top, roof_hi, roof_lo))
    c.rect("mid_architecture", x + 11, top - 23.5, w - 22, 2.5, "#FAF2E4", a=0.72)
    for dx in (x + 48, x + w - 74):
        c.poly("mid_architecture", [(dx - 2, top - 14), (dx + 13, top - 26), (dx + 28, top - 14)], "#FAF2E4")
        c.rect("mid_architecture", dx, top - 14, 26, 13, "#EAE0CC")
        c.rect("mid_architecture", dx + 4, top - 11, 18, 9.5, "#2A3844")
        c.rect("lit_night", dx + 4.8, top - 10.2, 16.4, 8.0, "#FFE29C", a=0.76)


def _draw_pastel_altbaus(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Pastel Apricot-Peach ALTBAU & Eisdiele / Bio-Bäckerei (x=8..236)
    bx, bw, btop = 8.0, 228.0, 82.0
    _draw_mansard_and_dormers(c, bx, bw, btop, "#6E3A30", "#9E5A48")
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F4C8AC", "#D29E82"))
    for fi in range(74):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 218), btop + 6 + ((fi * 17) % 134), 3.6, 1.3, "#FDE4D4" if fi % 2 else "#A4725A", a=0.25)
    for px_p in (bx + 4, bx + 78, bx + 150, bx + bw - 12):
        c.rect("mid_architecture", px_p, btop + 4, 8.0, gy - btop - 68, "#FAF2E4", a=0.58)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#FAF2E4", "#FFFBF2", "#9A7058")
    for wx in (bx + 24, bx + 96, bx + 168):
        _draw_altbau_window(c, wx, btop + 18, balcony=False)
    # Eisdiele storefront (keep gelato bowls & mullions crisp in BOTH day & night!)
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    c.rect("mid_architecture", bx + 14, gy - 52, bw - 28, 38, "#5A4432")
    c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.72)
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#2F6652" if layer_name == "mid_architecture" else "#204638")
        for mx_w in (bx + 62, bx + 106, bx + 146):
            c.rect(layer_name, mx_w, gy - 52, 2.2, 38, "#2F6652")
        for ci, ccol in enumerate(["#F29CA8", "#FAF2E4", "#A4C8A2", "#E8B654"]):
            c.rect(layer_name, bx + 28 + ci * 28, gy - 22, 12, 8, "#D4C6B2")
            c.ellipse(layer_name, bx + 34 + ci * 28, gy - 25, 5.8, 5.2, ccol)
        c.rect(layer_name, bx + 150, gy - 48, 28, 34, "#2F6652")
        c.rect(layer_name, bx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (bx + 44, bx + 84, bx + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#38867E", "#FAF4E4", "#1B3B38")
    # Hanging Eisdiele blade sign & wooden chalkboard easel
    c.rect("near_street", bx + bw - 2, gy - 82, 11, 1.8, "#243030")
    c.rect("near_street", bx + bw + 4, gy - 80, 12, 14, "#38867E", rx=1.6)
    c.ellipse("near_street", bx + bw + 10, gy - 74.5, 3.2, 3.2, "#F29CA8")
    c.poly("near_street", [(bx + bw + 7.2, gy - 72.5), (bx + bw + 12.8, gy - 72.5), (bx + bw + 10, gy - 67.5)], "#E8C082")
    c.poly("near_street", [(bx + 188, gy + 1), (bx + 195, gy - 16), (bx + 204, gy - 16), (bx + 208, gy + 1)], "#7A5236")
    c.rect("near_street", bx + 194, gy - 14, 9, 10, "#242A2E")

    # 2. Right: Pastel Mint-Green & Cream ALTBAU Bookshop & Weinbar (x=728..952)
    px, pw, ptop = 728.0, 224.0, 86.0
    _draw_mansard_and_dormers(c, px, pw, ptop, "#3C4856", "#5E6E7E")
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#C4DAC9", "#98B4A0"))
    for fi in range(74):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 132), 3.6, 1.3, "#E4F2E8" if fi % 2 else "#647E6C", a=0.25)
    for px_p in (px + 4, px + 76, px + 148, px + pw - 12):
        c.rect("mid_architecture", px_p, ptop + 4, 8.0, gy - ptop - 68, "#FAF4E6", a=0.58)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#FAF4E6", "#FFFBF2", "#627A6A")
    for idx_w, wx in enumerate((px + 24, px + 94, px + 164)):
        _draw_altbau_window(c, wx, ptop + 18, balcony=(idx_w == 1))
    # Bookshop & Weinbar storefront with visible book spines & mullions
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    c.rect("mid_architecture", px + 14, gy - 52, pw - 28, 38, "#5A4432")
    c.rect("lit_night", px + 14, gy - 52, pw - 28, 38, "#FFD888", a=0.72)
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#8E2834" if layer_name == "mid_architecture" else "#621A22")
        for bi in range(11):
            c.rect(layer_name, px + 22 + bi * 10, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C84B3E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#8E2834")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#8E2834", "#FAF4E4", "#321016")
    # Hanging Weinbar blade sign & tiny sidewalk bistro table
    c.rect("near_street", px - 10, gy - 82, 12, 1.8, "#243030")
    c.rect("near_street", px - 14, gy - 80, 12, 14, "#8E2834", rx=1.6)
    c.ellipse("near_street", px - 8, gy - 73, 3.6, 3.6, "#F8E6BE")
    c.rect("near_street", px + 36, gy - 12, 22, 2.2, "#FAF2E4")
    c.rect("near_street", px + 46, gy - 10, 2.0, 11, "#2A3236")
    c.rect("near_street", px + 41, gy + 0.5, 12, 1.5, "#2A3236")


def _draw_kollwitzplatz_cobbles_and_trees(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#A4A099", "#726E69"))
    stone_cols = ["#B8B4AC", "#98948E", "#C6C1B8", "#86827C"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.6, stone_cols[idx % len(stone_cols)], rx=2.0, a=0.82)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.8, "#ECE8E0", a=0.26)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#EFECE6" if i % 2 else "#464440", a=0.22)
    # Slatted wooden Kollwitzplatz park benches flanking Wasserturm Park
    for bx_s in (294, 622):
        c.rect("near_street", bx_s, gy - 11, 38, 2.8, "#7E5636", rx=0.8)
        c.rect("near_street", bx_s, gy - 15.5, 38, 2.6, "#8E6240", rx=0.8)
        c.rect("near_street", bx_s, gy - 20, 38, 2.8, "#9E704A", rx=0.8)
        c.rect("near_street", bx_s + 3, gy - 20, 2.4, 20, "#383632")
        c.rect("near_street", bx_s + 32.5, gy - 20, 2.4, 20, "#383632")
    c.botanical_tree(254, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=17)
    c.botanical_tree(708, gy, 118, 29, 21, "#28563C", "#428252", "#70B472", "#A6DA94", seed=29)
    for lx in (238, 384, 578, 722):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_prenzlauer_berg() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "de/berlin/prenzlauer_berg",
        "Prenzlauer Berg",
        "Wasserturm · Kollwitzplatz · Pastel Altbaus · Bookshop & Weinbar",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_wasserturm_and_park(c)
    _draw_pastel_altbaus(c)
    _draw_kollwitzplatz_cobbles_and_trees(c)
    return c.to_scene_dict()
