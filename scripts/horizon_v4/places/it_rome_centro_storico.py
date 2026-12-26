"""#130 Italy · Rome · Centro Storico — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Trevi Fountain & Pantheon (shard-03):
  - Warm Roman golden-rose dusk sky, cumulus banks, crescent moon & 30 stars
  - Soft Pantheon lead dome silhouette peeking over terracotta baroque roofs
  - Hero landmark: Monumental baroque travertine TREVI FOUNTAIN palazzo with
    soaring triumphal central arch, Corinthian pilasters, sculpted travertine
    cascade rocks & luminous aquamarine-turquoise fountain basin glowing at Blue Hour
  - Flanking blush-rose & golden-ochre Centro Storico palazzi with louvered
    sage shutters, barrel-tile eaves, espresso bar & gelateria
  - Foreground: Dark basalt sampietrini piazza reflecting aquamarine Trevi glow
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_pantheon(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#22325A", "#F6AA78", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        52,
        PLACE_VB_W,
        144,
        grad=lin_grad(0, 52, 0, 196, "#C8726E", "#FFE6B4", 0.0, 0.36),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        248,
        104,
        grad=rad_grad(480, 126, 248, "#FFF6DA", "#E08660", 0.46, 0.0),
    )
    c.cirrus_streak(192, 22, 180, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(736, 18, 186, 3.0, "#F6C2CC", 0.26)
    c.cumulus_bank(312, 42, 148, 13, "#6E5E8A", "#D68A8C", "#FFE4B6", a=0.38, seed=49)
    c.cumulus_bank(674, 38, 162, 14, "#605482", "#C87E84", "#FCDAB0", a=0.38, seed=73)
    mx, my = 862.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(30):
        sx = 22 + ((i * 233 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Distant Pantheon low lead dome peeking clearly above Palazzo Poli attic cornice!
    c.path("far_horizon", "M420,86Q480,28,540,86Z", "#7E828E", a=0.86)
    c.rect("far_horizon", 470, 56, 20, 6.0, "#A4A8B2", a=0.88)


def _draw_trevi_fountain(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    cx = 480.0
    px0, pw, ptop = 248.0, 464.0, 86.0

    # Monumental baroque travertine Palazzo Poli backdrop facade
    c.rect("mid_landmark", px0, ptop, pw, gy - ptop, grad=lin_grad(px0, ptop, px0 + pw, ptop, "#F4EBD8", "#CFC2AA"))
    for bi in range(88):
        c.rect("mid_landmark", px0 + 8 + ((bi * 31) % 446), ptop + 8 + ((bi * 13) % 92), 5.6, 1.6, "#FFFBF2" if bi % 2 else "#9C907A", a=0.30)
    # Upper attic frieze, balustrade & classical travertine cornice
    c.rect("mid_landmark", px0 - 3, ptop - 4, pw + 6, 6.0, "#FAF5EA")
    c.rect("mid_landmark", px0 + 2, ptop + 2, pw - 4, 14, "#E6D8C0")
    for bi_p in range(38):
        c.rect("mid_landmark", px0 + 6 + bi_p * 12.0, ptop - 10, 3.6, 6.2, "#EFE5D0")
    c.rect("mid_landmark", px0 + 2, ptop - 12, pw - 4, 2.2, "#FCF8EE")
    # Giant Corinthian order pilasters framing Trevi niches
    for pl_x in (264, 326, 388, 560, 622, 684):
        c.rect("mid_landmark", pl_x, ptop + 16, 11.5, 92, "#FCF8EE")
        c.rect("mid_landmark", pl_x + 2, ptop + 16, 2.0, 92, "#C8B89C", a=0.45)
        c.rect("mid_landmark", pl_x - 2, ptop + 14, 15.5, 4.0, "#EDE0C8")
    # Flanking upper palazzo windows & lower shell-niche arches
    for wx_p in (284, 346, 580, 642):
        c.rect("mid_landmark", wx_p, ptop + 28, 30, 22, "#2A3642")
        c.rect("lit_night", wx_p + 1.5, ptop + 29.5, 27, 19, "#FFE29C", a=0.68)
        c.path("mid_landmark", f"M{wx_p + 2},{ptop + 98}L{wx_p + 2},{ptop + 72}Q{wx_p + 15},{ptop + 58},{wx_p + 28},{ptop + 72}L{wx_p + 28},{ptop + 98}Z", "#C6B89E")
        # Subtle travertine classical statue silhouette in niche
        c.rect("mid_landmark", wx_p + 11.5, ptop + 78, 7.0, 18, "#FAF6EE", rx=2.0)
        c.ellipse("mid_landmark", wx_p + 15, ptop + 74, 3.0, 3.0, "#FAF6EE")

    # Iconic towering central triumphal arch of Trevi Fountain framing Oceanus!
    c.rect("mid_landmark", cx - 72, ptop - 10, 144, 118, "#F8F2E4")
    c.rect("mid_landmark", cx - 76, ptop - 14, 152, 6.0, "#FFFFFF")
    c.path("mid_landmark", f"M{cx - 46},{ptop + 104}L{cx - 46},{ptop + 38}Q{cx},{ptop - 4},{cx + 46},{ptop + 38}L{cx + 46},{ptop + 104}Z", "#3B4A58")
    c.path("lit_night", f"M{cx - 42},{ptop + 102}L{cx - 42},{ptop + 40}Q{cx},{ptop + 2},{cx + 42},{ptop + 40}L{cx + 42},{ptop + 102}Z", "#9EF6EE", a=0.34)
    # Sculpted classical Oceanus silhouette (flowing cape shoulders, raised arm & sea trident!)
    c.path("mid_landmark", f"M{cx - 14},{ptop + 86}Q{cx - 11},{ptop + 60},{cx},{ptop + 56}Q{cx + 12},{ptop + 60},{cx + 16},{ptop + 86}Z", "#FCF8EE")
    c.ellipse("mid_landmark", cx, ptop + 50, 5.2, 5.4, "#FCF8EE")
    c.rect("mid_landmark", cx + 14, ptop + 40, 1.8, 44, "#EDE2CC")
    c.poly("mid_landmark", [(cx + 11, ptop + 44), (cx + 15, ptop + 35), (cx + 19, ptop + 44)], "#EDE2CC")
    c.path("mid_landmark", f"M{cx - 26},{ptop + 88}Q{cx},{ptop + 72},{cx + 26},{ptop + 88}L{cx + 20},{ptop + 98}L{cx - 20},{ptop + 98}Z", "#EAE0CC")

    # Sculpted baroque travertine rock cascade & foaming white waterfalls!
    for rx_k, ry_k, rw_k, rh_k, rcol in [
        (308, 194, 48, 20, "#C4B6A0"), (358, 188, 62, 26, "#D8CCB6"), (424, 184, 56, 30, "#E4D8C4"),
        (480, 184, 58, 30, "#CFC2AC"), (538, 188, 62, 26, "#C4B6A0"), (600, 194, 52, 20, "#B8AA94"),
    ]:
        c.ellipse("near_street", rx_k, ry_k + rh_k * 0.4, rw_k * 0.52, rh_k * 0.55, rcol)
    # Sparkling cascading waterfall streams plunging into aquamarine pool
    for fx_w in (368, 412, 464, 496, 548, 592):
        c.poly("near_street", [(fx_w - 5.5, 192), (fx_w + 5.5, 192), (fx_w + 9.5, gy - 12), (fx_w - 9.5, gy - 12)], "#D6F4F4", a=0.72)
        c.poly("lit_night", [(fx_w - 4.0, 194), (fx_w + 4.0, 194), (fx_w + 7.5, gy - 12), (fx_w - 7.5, gy - 12)], "#9AFFF8", a=0.58)

    # Luminous AQUAMARINE-TURQUOISE TREVI FOUNTAIN BASIN glowing brightly at Blue Hour!
    c.rect("near_street", 232, gy - 16, 496, 16, grad=lin_grad(232, gy - 16, 232, gy, "#52C2C6", "#268A98"))
    c.rect("lit_night", 234, gy - 15, 492, 13, "#78FAF2", a=0.68)
    c.glow_halo(480, gy - 10, 48, "#88FFF8", "#34A8B4", 0.30)
    # Curved white travertine basin rim coping
    c.rect("near_street", 226, gy - 18, 508, 3.8, "#F8F2E6")
    c.rect("near_street", 226, gy - 4.0, 508, 4.0, "#DED2BC")
    for gi in range(44):
        c.rect("near_street", 244 + ((gi * 39) % 472), gy - 13 + (gi % 3) * 3.0, 11, 1.3, "#E8FEFC", a=0.58)


def _draw_centro_palazzi_and_piazza(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for side, bx, bw, btop, w_hi, w_lo, awc in [
        ("L", 6.0, 214.0, 74.0, "#E8B09C", "#BA7E6E", "#8E2E36"),
        ("R", 740.0, 214.0, 76.0, "#ECC276", "#BC8C44", "#28564A"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        for fi in range(58):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 200), btop + 8 + ((fi * 17) % 124), 4.6, 1.4, "#FFF4E4" if fi % 2 else "#6A4234", a=0.28)
        c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.5, "#F6ECDC", "#FFFDF6", "#7E5E48")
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

    # Dark basalt sampietrini piazza reflecting aquamarine Trevi Fountain glow
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#726E72", "#464248"))
    stone_cols = ["#847E82", "#625E62", "#948E90", "#524E52"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 18 + row * 4
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 9
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 6) - 2
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F2EAE4", a=0.22)
            x_cur += w
            idx += 1
    for px_w, pw_w, py_w in [(360, 62, gy + 28), (480, 74, gy + 38), (600, 62, gy + 28)]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.4, "#86FAF4", a=0.22)
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6EFE6" if i % 2 else "#2A282C", a=0.20)


def build_centro_storico() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "it/rome/centro_storico",
        "Centro Storico",
        "Trevi Fountain · Pantheon Dome · Baroque Palazzi · Sampietrini",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_pantheon(c)
    _draw_trevi_fountain(c)
    _draw_centro_palazzi_and_piazza(c)
    return c.to_scene_dict()
