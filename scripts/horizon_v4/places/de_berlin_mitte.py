"""#096 Mitte, Berlin — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Berliner Dom, Museumsinsel & Hackesche Höfe (shard-03):
  - Refined Berlin rose-amber-indigo twilight over the Spree Island canal,
    cirrus streaks, crescent moon & 32 Blue Hour stars
  - Hero landmark: Monumental baroque limestone BERLINER DOM with soaring
    verdigris-copper central dome, golden cross finial, 4 flanking corner
    cupolas & Museum Island colonnade reflected in the Spree!
  - Left architecture: Glazed-brick Jugendstil HACKESCHE HÖFE café arcade
    with arched windows, brass pendants, emerald awning & warm interior
  - Right architecture: Crisp Auguststraße Bauhaus limestone ART GALLERY
    showing bold geometric modernist canvases behind black steel mullions
  - Foreground: Unter den Linden sculpted linden trees, classic Berlin gas
    lamps & pale granite riverside promenade!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_berliner_dom_and_spree(c: PlaceSceneCanvas) -> None:
    wl, gy = 186.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#1E2C62", "#FFA874", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, wl + 4, "#D66664", "#FFE2A2", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 224, 114, grad=rad_grad(480, 128, 224, "#FFF6D4", "#EC7A56", 0.56, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=17)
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

    # Distant Museum Island classical colonnade flanking Berliner Dom!
    c.rect("far_horizon", 220, 146, 128, wl - 144, "#D6CEBC")
    for col_x in range(230, 342, 14):
        c.rect("far_horizon", col_x, 150, 5.2, 32, "#EFE8D8")
    c.rect("far_horizon", 614, 146, 128, wl - 144, "#CFC6B4")
    for col_x in range(624, 736, 14):
        c.rect("far_horizon", col_x, 150, 5.2, 32, "#E8E0D0")

    # HERO LANDMARK: Monumental verdigris-domed BERLINER DOM (x=348..612)!
    cx = 480.0
    c.rect("mid_landmark", 348, 126, 264, wl - 124, grad=lin_grad(348, 126, 612, 126, "#E8DECC", "#C4B8A4"))
    c.rect("mid_landmark", 342, 122, 276, 6.0, "#F4ECE0")
    # Classic baroque facade columns & glowing arched nave portals
    for px_c in range(364, 602, 22):
        c.rect("mid_landmark", px_c, 128, 5.5, wl - 128, "#F2E9D8")
    for ax_p in (404, 444, 480, 516, 556):
        c.path("mid_landmark", f"M{ax_p - 9},{wl}L{ax_p - 9},{154}Q{ax_p},{142},{ax_p + 9},{154}L{ax_p + 9},{wl}Z", "#2D3640")
        c.path("lit_night", f"M{ax_p - 7},{wl - 2}L{ax_p - 7},{156}Q{ax_p},{146},{ax_p + 7},{156}L{ax_p + 7},{wl - 2}Z", "#FFE49C", a=0.76)
    # Flanking smaller verdigris corner bell towers & cupolas!
    for tx_t in (354.0, 568.0):
        c.rect("mid_landmark", tx_t, 96, 38, 26, "#E4DAC6")
        c.path("mid_landmark", f"M{tx_t - 2},{96}Q{tx_t + 19},{66},{tx_t + 40},{96}Z", "#528E82")
        c.rect("mid_landmark", tx_t + 18, 70, 2.0, 14, "#E8BA54")
        c.rect("mid_landmark", tx_t + 12, 102, 14, 14, "#283440")
        c.rect("lit_night", tx_t + 13.5, 103.5, 11, 11, "#FFE49C", a=0.82)
    # Towering Central VERDIGRIS-COPPER BAROQUE DOME & golden cross finial!
    c.rect("mid_landmark", cx - 52, 92, 104, 30, "#EAE2D2")
    for wx_d in range(int(cx) - 42, int(cx) + 42, 16):
        c.rect("mid_landmark", wx_d, 98, 9, 16, "#283440", rx=2.0)
        c.rect("lit_night", wx_d + 1.4, 99.4, 6.2, 13.2, "#FFE49C", a=0.84)
    c.path("mid_landmark", f"M{cx - 56},{92}Q{cx},{24},{cx + 56},{92}Z", grad=lin_grad(cx - 56, 34, cx + 56, 92, "#62A496", "#386B62"))
    # Vertical copper dome ribs
    for ri in (-36, -18, 0, 18, 36):
        c.path("mid_landmark", f"M{cx + ri},{92}Q{cx + ri * 0.35},{42},{cx},{28}Q{cx + ri * 0.35 - 2},{42},{cx + ri - 2},{92}Z", "#2D5950", a=0.45)
    # Lantern cupola & golden cross crowning Berliner Dom!
    c.rect("mid_landmark", cx - 10, 26, 20, 16, "#EAE2D2")
    c.path("mid_landmark", f"M{cx - 12},{26}Q{cx},{12},{cx + 12},{26}Z", "#528E82")
    c.rect("mid_landmark", cx - 1.2, 6, 2.4, 12, "#E8BA54")
    c.rect("mid_landmark", cx - 4.5, 10, 9.0, 2.0, "#E8BA54")
    for fi in range(88):
        c.rect("mid_landmark", 354 + ((fi * 29) % 252), 128 + ((fi * 13) % 52), 3.8, 1.3, "#FFF9EE" if fi % 2 else "#8E8270", a=0.28)

    # Shimmering Spree River canal (310 wave glints!)
    c.rect("mid_water", 218, wl, 530, gy - wl, grad=lin_grad(218, wl, 218, gy, "#1B5F7A", "#10394E"))
    for i in range(14):
        c.wave_glint("mid_water", 480 + ((i * 7) % 15) - 7, wl + 4 + i * 3.0, 134 - i * 5.8, 1.7, "#FFE2AC", 0.44 - i * 0.025)
    for i in range(310):
        c.wave_glint("mid_water", 224 + ((i * 79) % 514), wl + 2 + ((i * 15) % 42), 7 + (i % 4) * 5, 0.95, "#9ADAE8", 0.26 + (i % 3) * 0.06)


def _draw_hackesche_hofe_and_gallery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Glazed-brick Jugendstil HACKESCHE HÖFE Café Arcade (x=8..236)
    bx, bw, btop = 8.0, 228.0, 82.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#D89A62", "#B27646"))
    for fi in range(74):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 218), btop + 6 + ((fi * 17) % 134), 4.6, 1.8, "#F4CFA0" if fi % 2 else "#7A4C2A", a=0.28)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#3A7268", "#62A496", "#1C3C36")
    for wx in (bx + 24, bx + 96, bx + 168):
        c.path("mid_architecture", f"M{wx},{btop + 56}L{wx},{btop + 28}Q{wx + 18},{btop + 12},{wx + 36},{btop + 28}L{wx + 36},{btop + 56}Z", "#F6F0E4")
        c.path("mid_architecture", f"M{wx + 2.5},{btop + 54}L{wx + 2.5},{btop + 29}Q{wx + 18},{btop + 16},{wx + 33.5},{btop + 29}L{wx + 33.5},{btop + 54}Z", "#263642")
        c.rect("mid_architecture", wx + 17.5, btop + 18, 1.0, 36, "#4A5A62", a=0.72)
        c.path("lit_night", f"M{wx + 2.5},{btop + 54}L{wx + 2.5},{btop + 29}Q{wx + 18},{btop + 16},{wx + 33.5},{btop + 29}L{wx + 33.5},{btop + 54}Z", "#FFE29C", a=0.82)
        c.rect("lit_night", wx + 17.5, btop + 18, 1.0, 36, "#4A3624", a=0.88)
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 52, bw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for ci in range(4):
            c.rect(layer_name, bx + 26 + ci * 20, gy - 26, 12, 9, "#FAF2E4" if ci % 2 else "#3A7268", rx=1.4)
        c.path(layer_name, f"M{bx + 150},{gy - 14}L{bx + 150},{gy - 44}Q{bx + 166},{gy - 53},{bx + 182},{gy - 44}L{bx + 182},{gy - 14}Z", "#2F6652")
        c.path(layer_name, f"M{bx + 154},{gy - 18}L{bx + 154},{gy - 40}Q{bx + 166},{gy - 47},{bx + 178},{gy - 40}L{bx + 178},{gy - 18}Z", "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#2F6652" if layer_name == "mid_architecture" else "#204638")
    for lp_x in (bx + 44, bx + 84, bx + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#2F6652", "#FAF4E4", "#182E26")

    # 2. Right: Auguststraße Bauhaus Limestone ART GALLERY (x=728..952)
    px, pw, ptop = 728.0, 224.0, 86.0
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#EAE4D8", "#CEC6B8"))
    for fi in range(74):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 132), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#968E80", a=0.25)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#2C3036", "#4A525C", "#181A1E")
    for wx in (px + 20, px + 90, px + 160):
        c.rect("mid_architecture", wx, ptop + 18, 42, 34, "#2C3036")
        c.rect("mid_architecture", wx + 2.2, ptop + 20.5, 37.6, 29, "#243440")
        c.rect("mid_architecture", wx + 20.5, ptop + 20, 1.0, 30, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 21, 36.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 20.5, ptop + 20.5, 1.0, 29, "#362820", a=0.88)
    # Recessed double-bay Bauhaus gallery displaying bold modernist canvases!
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFE0A0", a=0.84)
        for gi, gcol in enumerate(["#C83430", "#2A5888", "#EAB238"]):
            c.rect(layer_name, px + 26 + gi * 34, gy - 44, 24, 22, "#FAF6EE")
            c.rect(layer_name, px + 29 + gi * 34, gy - 41, 18, 16, gcol)
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#2C3036")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#383B44" if layer_name == "mid_architecture" else "#262830")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#383B44", "#FAF4E4", "#181A20")


def _draw_unter_den_linden_promenade(c: PlaceSceneCanvas) -> None:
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
    c.botanical_tree(254, gy, 120, 30, 22, "#28563C", "#428252", "#70B472", "#A6DA94", seed=17)
    c.botanical_tree(708, gy, 118, 29, 21, "#28563C", "#428252", "#70B472", "#A6DA94", seed=29)
    for lx in (238, 384, 578, 722):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_mitte() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "de/berlin/mitte",
        "Mitte",
        "Berliner Dom · Museumsinsel · Hackesche Höfe · Bauhaus Gallery",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_berliner_dom_and_spree(c)
    _draw_hackesche_hofe_and_gallery(c)
    _draw_unter_den_linden_promenade(c)
    return c.to_scene_dict()
