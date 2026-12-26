"""#148 Turkey · Istanbul · Beyoğlu — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x İstiklal Avenue, Nostalji Tram & Galata Tower (shard-04):
  - Luminous rose-amber & slate-indigo Bosphorus evening sky, cumulus & stars
  - Hero landmark: Soaring cylindrical stone GALATA TOWER rising straight at the
    axis end of İstiklal Avenue with arched viewing gallery & conical slate roof!
  - Iconic vintage crimson-red NOSTALJI TRAMWAY (Taksim–Tünel heritage tram!)
    with brass headlamp, cream window sashes, roof pantograph & glowing interior
  - Grand Belle Époque ochre, ivory & rose Levantine stone passages with
    wrought-iron balconies, arched passage galleries & colorful mosaic Turkish
    bazaar lanterns strung beneath scalloped café awnings
  - Overhead catenary tram wire + Turkish crescent pennant bunting & granite cobbles
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_galata(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E224A", "#F69862", 0.0, 0.96))
    c.rect("sky_haze", 0, 46, PLACE_VB_W, 150, grad=lin_grad(0, 46, 0, 196, "#B8525A", "#FFE4AE", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 280, 112, grad=rad_grad(480, 128, 280, "#FFF4D4", "#DE724A", 0.52, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C4", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#6A4A70", "#CE7478", "#FFE2AC", a=0.40, seed=61)
    c.cumulus_bank(678, 38, 166, 14, "#5A4068", "#C06872", "#FCD6A2", a=0.40, seed=79)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(36):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Distant terraced Beyoğlu hillside roofs flanking Galata Tower
    for bx_r, bw_r, by_r, col in [
        (292, 66, 142, "#D28A62"), (360, 56, 134, "#C6745A"),
        (544, 58, 136, "#D89A68"), (604, 66, 144, "#BA6E56"),
    ]:
        c.rect("far_horizon", bx_r, by_r, bw_r, 88, col)
        c.rect("far_horizon", bx_r - 1, by_r - 3, bw_r + 2, 3.6, "#8E4432")
        for wx_d in (bx_r + 12, bx_r + 34):
            c.rect("far_horizon", wx_d, by_r + 10, 7.2, 10, "#2E3038", a=0.65)
            c.rect("lit_night", wx_d + 0.8, by_r + 11, 5.6, 8, "#FFE29C", a=0.72)

    # HERO LANDMARK: Towering stone GALATA TOWER centered straight down İstiklal Avenue!
    gtx = 480.0
    c.rect("mid_landmark", gtx - 24, 72, 48, 160, grad=lin_grad(gtx - 24, 72, gtx + 24, 72, "#E4D2B4", "#AA9474"))
    for bi in range(66):
        c.rect("mid_landmark", gtx - 20 + ((bi * 15) % 36), 78 + ((bi * 11) % 136), 5.6, 1.8, "#FAF0E0" if bi % 2 else "#6E5C48", a=0.34)
    c.rect("mid_landmark", gtx - 28, 67, 56, 6.0, "#EFE4D0")
    for wx_g in (gtx - 15, gtx - 3, gtx + 9):
        c.rect("mid_landmark", wx_g, 79, 6.2, 12, "#2A2624", rx=2.2)
        c.rect("lit_night", wx_g + 0.9, 80, 4.4, 10, "#FFE29C", a=0.86)
    c.rect("mid_landmark", gtx - 16, 104, 32, 3.0, "#C4B294")
    c.poly("mid_landmark", [(gtx - 26, 67), (gtx, 16), (gtx + 26, 67)], "#4B5666")
    c.rect("mid_landmark", gtx - 1.0, 6, 2.0, 10, "#E8C252")
    c.ellipse("mid_landmark", gtx, 5.0, 2.2, 2.2, "#E8C252")


def _belle_epoque_passage(
    c: PlaceSceneCanvas,
    x: float,
    w: float,
    top_y: float,
    hi: str,
    lo: str,
    awc: str,
    seed: int,
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    c.cornice_dentils("mid_architecture", x - 2, top_y - 3, w + 4, 6.2, "#FAF4E8", "#FFFFFF", "#7C6450")
    for fi in range(38):
        c.rect("mid_architecture", x + 6 + ((fi * 23 + seed * 7) % max(6, int(w - 14))), top_y + 8 + ((fi * 17) % 108), 4.6, 1.4, "#FFF6EC" if fi % 2 else "#5A362A", a=0.26)
    cols = 2
    win_w = 22.0
    gap = (w - cols * win_w) / (cols + 1)
    for row_y in (top_y + 14, top_y + 56):
        if row_y + 30 > gy - 68:
            continue
        for ci in range(cols):
            wx = x + gap + ci * (win_w + gap)
            c.rect("mid_architecture", wx - 1.8, row_y - 1.8, win_w + 3.6, 29.6, "#FAF6EE")
            c.rect("mid_architecture", wx, row_y, win_w, 26, "#24303C")
            if (ci + seed + row_y) % 4 != 0:
                c.rect("lit_night", wx + 1.0, row_y + 1.0, win_w - 2.0, 24, "#FFE29C", a=0.82)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + win_w * 0.5 - 0.6, row_y, 1.2, 26, "#FAF6EE")
                    c.rect(ln, wx, row_y + 12.4, win_w, 1.2, "#FAF6EE")
            c.rect("mid_architecture", wx - 3.6, row_y + 24, win_w + 7.2, 2.2, "#24282E")
            for pk in range(5):
                c.rect("mid_architecture", wx - 2.6 + pk * 6.2, row_y + 18.8, 1.1, 5.2, "#24282E")
    c.scalloped_awning("mid_architecture", x + 4, gy - 62, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 49, w - 16, 49, "#2C2220")
    c.rect("lit_night", x + 14, gy - 42, w - 28, 32, "#FFD888", a=0.84)
    # Hanging colorful Turkish mosaic lanterns under passage awnings
    for lci, lcol in enumerate(["#E64A52", "#F4BC3A", "#38A89A"]):
        lx_m = x + 24 + lci * (w - 48) / 2.0
        c.rect("mid_architecture", lx_m - 0.6, gy - 50, 1.2, 6, "#2A2422")
        c.ellipse("mid_architecture", lx_m, gy - 41, 4.0, 5.0, lcol)
        c.ellipse("lit_night", lx_m, gy - 41, 2.8, 3.6, "#FFF2C0", a=0.82)
        c.glow_halo(lx_m, gy - 41, 9, "#FFE498", lcol, 0.28)


def _draw_istiklal_and_tram(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _belle_epoque_passage(c, 6, 144, 66, "#E2CAA8", "#AE9470", "#9A2830", 1)
    _belle_epoque_passage(c, 152, 138, 72, "#D68A72", "#A05E4A", "#1E5650", 2)
    _belle_epoque_passage(c, 670, 138, 72, "#D8A866", "#A47840", "#244A6E", 3)
    _belle_epoque_passage(c, 810, 144, 66, "#E4D4BA", "#B09E82", "#8E342E", 4)

    # Overhead catenary tram wire & festive crescent pennant garland!
    c.rect("near_street", 288, 128, 384, 1.2, "#2A2A2E", a=0.72)
    for y_start, y_sag in [(96, 18), (118, 14)]:
        x0, x1 = 286.0, 674.0
        mx_b, my_b = (x0 + x1) * 0.5, y_start + y_sag
        c.path("near_street", f"M{x0},{y_start}Q{mx_b},{my_b},{x1},{y_start}L{x1},{y_start + 1.2}Q{mx_b},{my_b + 1.2},{x0},{y_start + 1.2}Z", "#26201E", a=0.82)
        for pi in range(11):
            t = (pi + 0.5) / 11.0
            px = (1 - t) ** 2 * x0 + 2 * (1 - t) * t * mx_b + t ** 2 * x1
            py = (1 - t) ** 2 * y_start + 2 * (1 - t) * t * my_b + t ** 2 * y_start
            if y_start < 105:
                c.poly("near_street", [(px - 5.2, py + 0.6), (px + 5.2, py + 0.6), (px, py + 11.0)], "#C8282C" if pi % 2 == 0 else "#FAF4EA")
            else:
                c.ellipse("lit_night", px, py + 2.6, 2.2, 2.6, "#FFF2C0")
                c.glow_halo(px, py + 2.6, 9, "#FFE498", "#E89242", 0.30)

    # HERO ICON: Classic crimson-red NOSTALJI TRAMWAY (Taksim–Tünel!)
    tx_t = 480.0
    c.rect("near_street", tx_t - 58, gy - 54, 116, 48, grad=lin_grad(tx_t - 58, gy - 54, tx_t + 58, gy - 54, "#C82A2E", "#8E1C22"), rx=5.2)
    c.rect("near_street", tx_t - 58, gy - 58, 116, 6.2, "#FAF6EE", rx=3.0)
    c.rect("near_street", tx_t - 60, gy - 26, 120, 3.0, "#F2C448")
    # Open delicate steel V-pantograph bars reaching cleanly up to overhead catenary wire!
    c.poly("near_street", [(tx_t - 15, gy - 58), (tx_t - 2, 128), (tx_t + 0.4, 128), (tx_t - 12.6, gy - 58)], "#34383E")
    c.poly("near_street", [(tx_t + 15, gy - 58), (tx_t + 2, 128), (tx_t - 0.4, 128), (tx_t + 12.6, gy - 58)], "#34383E")
    c.rect("near_street", tx_t - 8, gy - 68, 16, 1.4, "#34383E")
    c.rect("near_street", tx_t - 6, 127, 12, 2.0, "#34383E")
    # 5 glowing arched mahogany tram windows
    for wi in range(5):
        wx_t = tx_t - 49 + wi * 20.5
        c.rect("near_street", wx_t, gy - 47, 16.5, 17, "#2A2422", rx=2.0)
        c.rect("lit_night", wx_t + 1.0, gy - 46, 14.5, 15, "#FFE49C", a=0.90, rx=1.4)
    # Bright glowing brass headlamp beam at front right
    c.ellipse("lit_night", tx_t + 52, gy - 16, 3.2, 3.2, "#FFF8D4")
    c.glow_halo(tx_t + 52, gy - 16, 16, "#FFF2BE", "#E8B058", 0.42)
    c.rect("near_street", tx_t - 56, gy - 8, 112, 4.0, "#24262A")
    for wh_x in (tx_t - 36, tx_t + 36):
        c.ellipse("near_street", wh_x, gy - 5.5, 5.4, 5.4, "#24262A")

    # Flanking potted Mediterranean cypresses & vintage İstiklal globe lamps
    for ptx in (330, 630):
        c.rect("near_street", ptx - 5.5, gy - 12, 11, 12, "#B85C3A", rx=1.8)
        c.path("near_street", f"M{ptx - 4.4},{gy - 12}Q{ptx - 4.8},{gy - 30},{ptx},{gy - 42}Q{ptx + 4.8},{gy - 30},{ptx + 4.4},{gy - 12}Z", "#264838")
    for lx_b in (312, 648):
        c.rect("near_street", lx_b - 1.8, gy - 64, 3.6, 64, "#242A32")
        c.ellipse("near_street", lx_b, gy - 69, 4.8, 5.2, "#FAF6EA")
        c.ellipse("lit_night", lx_b, gy - 69, 4.2, 4.6, "#FFF2C4")
        c.glow_halo(lx_b, gy - 69, 20, "#FFE6A2", "#E89242", 0.34)
    # Cozy sidewalk Turkish çay bistro tables with tulip tea glasses!
    for bx_t in (78, 222, 742, 882):
        c.rect("near_street", bx_t - 11, gy - 16, 22, 2.4, "#FAF6EE")
        c.rect("near_street", bx_t - 1.2, gy - 14, 2.4, 14, "#2B2B30")
        c.rect("near_street", bx_t - 7.5, gy - 1.8, 15, 2.0, "#2B2B30")
        c.ellipse("near_street", bx_t - 4, gy - 18.5, 1.5, 2.4, "#B83834")
        c.ellipse("lit_night", bx_t + 5, gy - 19, 1.5, 2.0, "#FFE69C")
        c.glow_halo(bx_t + 5, gy - 19, 8, "#FFE296", "#E89242", 0.28)
    # Twin recessed steel tram rails running smoothly along granite İstiklal pavers!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E9286", "#645A52"))
    stone_cols = ["#AEA296", "#8A7E74", "#BCB0A4", "#7C7066"]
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
    c.rect("ground_surface", 0, gy + 5.5, PLACE_VB_W, 1.8, "#383A3E", a=0.68)
    c.rect("ground_surface", 0, gy + 11.5, PLACE_VB_W, 1.8, "#383A3E", a=0.68)
    for i in range(560):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F8F0E4" if i % 2 else "#38302A", a=0.20)


def build_beyoglu() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "tr/istanbul/beyoglu",
        "Beyoğlu",
        "İstiklal Avenue · Red Nostalji Tram · Galata Tower · Mosaic Lanterns",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_galata(c)
    _draw_istiklal_and_tram(c)
    return c.to_scene_dict()
