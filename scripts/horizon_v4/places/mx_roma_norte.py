"""#019 Roma Norte, Mexico City, Mexico — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x leafy Avenida Álvaro Obregón editorial craft:
  - Soft rose-peach golden sunset fading into lavender-indigo dusk with delicate cirrus streaks
  - Iconic left pastel BLUSH-TERRACOTTA Art Nouveau casona with curved corner turret &
    oxidized verdigris copper dome, cream stone quoins, ornate balconies with trailing plants,
    and a forest-green & cream striped sidewalk espresso café awning!
  - Iconic right pastel SAGE-MINT & cream Eclectic apartment house with stepped Art Nouveau
    parapet, arched multi-pane windows, mustard-and-cream striped wine-bar/panadería awning,
    and warm backlit interior pendants!
  - Leafy center median promenade framed by blooming violet JACARANDAS & emerald ficus trees,
    classic Álvaro Obregón sculpted marble pedestal fountain, overhead Edison festoon lights,
    sidewalk espresso bistro tables & parasols, vintage cruiser bike, chalkboard A-frame,
    vintage Roma Norte double-globe lamps, and travertine promenade + green ciclovía lane!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _in_roma_canopy(x: float, y: float) -> bool:
    for tx, ty, rx, ry in ((344.0, 108.0, 68.0, 56.0), (618.0, 110.0, 66.0, 56.0)):
        if ((x - tx) / rx) ** 2 + ((y - ty) / ry) ** 2 <= 1.12:
            return True
    return False


def _draw_sky_and_backdrop(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 20, PLACE_VB_W, 182, grad=lin_grad(0, 20, 0, 202, "#E89C92", "#FFE6BC", 0.0, 0.72))
    c.poly("sky_haze", [(256, 0), (416, 0), (508, 198), (324, 198)], grad=lin_grad(340, 0, 418, 198, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(536, 0), (652, 0), (720, 198), (592, 198)], grad=lin_grad(594, 0, 658, 198, "#FFD8B6", "#FFD8B6", 0.10, 0.0))
    c.cirrus_streak(190, 26, 198, 4.0, "#FFE4CE", 0.30)
    c.cirrus_streak(448, 40, 144, 3.0, "#FFF2DE", 0.24)
    c.cirrus_streak(678, 22, 184, 3.6, "#FCD4CC", 0.28)
    c.cirrus_streak(824, 34, 134, 3.2, "#FCD6C4", 0.24)
    c.cumulus_bank(164, 56, 210, 22, "#9C86AA", "#D6949C", "#FDE0BA", a=0.40, seed=4)
    c.cumulus_bank(776, 50, 228, 24, "#927EA2", "#CE8E9A", "#FCD8B2", a=0.40, seed=9)
    c.cumulus_bank(424, 66, 144, 18, "#ACA0BE", "#E4B2AC", "#FFE8C8", a=0.22, seed=13)
    for gx, gy_b, gs in [(362, 52, 0.72), (576, 44, 0.68), (624, 56, 0.56)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#4A3E52", a=0.52)
    # Quadratic-Bezier crescent moon (zero cutout disc!) & 16 stars
    c.path("lit_night", "M542.5,18.5Q533.0,25.5,543.5,32.5Q551.5,33.0,553.0,29.0Q542.0,30.0,542.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(542, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (108, 18), (264, 14), (424, 22), (586, 14), (748, 24), (882, 14), (352, 30), (496, 10),
        (678, 28), (192, 34), (468, 20), (818, 22), (308, 24), (620, 34), (446, 12), (710, 14),
    ]):
        c.ellipse("lit_night", sx, sy, 1.4 if i % 3 == 0 else 1.05, 1.4 if i % 3 == 0 else 1.05, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # Distant soft Roma rooftops & parkway foliage closing the avenue horizon cleanly
    c.path(
        "far_horizon",
        "M0,234L0,174Q120,162,250,170Q360,158,480,168Q600,156,740,170Q870,160,964,168L964,234Z",
        fill="#6A6A82",
        a=0.58,
    )
    # Soft misty block buildings down Álvaro Obregón (lit windows strictly above treeline!)
    for tx, tw, th, col in [(362, 42, 74, "#A69098"), (410, 38, 66, "#9A9A9C"), (514, 44, 72, "#B0948C"), (562, 36, 64, "#8E9696")]:
        c.rect("far_horizon", tx, 234 - th, tw, th, col, a=0.62)
        for wy in range(234 - th + 10, 178, 12):
            if not _in_roma_canopy(tx + tw * 0.5, wy):
                c.rect("lit_night", tx + 8, wy, tw - 16, 3.6, "#FFD888", a=0.45)

    # ===== ICONIC EDIFICIO RIO DE JANEIRO ("Casa de las Brujas" / Witch's House, x=442..518!) =====
    bx, bw, bh = 442.0, 76.0, 118.0
    by = 232.0 - bh
    c.rect("mid_landmark", bx, by, bw, bh, grad=lin_grad(bx, by, bx + bw, 232, "#A84E3E", "#7A342A"))
    for i in range(52):
        c.rect("mid_landmark", bx + 4 + _pseudo(i, 2.7) * (bw - 14), by + 8 + _pseudo(i, 6.1) * (bh - 30), 8.0, 2.8, "#C86852" if i % 2 == 0 else "#6E2A22", a=0.38, rx=0.4)
    for ri in range(10):
        c.rect("mid_landmark", bx + 4, by + 10 + ri * 9.5, bw - 8, 1.0, "#C46854", a=0.28)
    # Stone corner quoins & horizontal stringcourses for unmistakable Porfirian brick rhythm
    for qy_b in range(int(by) + 8, 224, 12):
        c.rect("mid_landmark", bx, qy_b, 4.4, 7.0, "#E8DAC4", a=0.72)
        c.rect("mid_landmark", bx + bw - 4.4, qy_b, 4.4, 7.0, "#C8B8A2", a=0.66)
    c.rect("mid_landmark", bx - 1, by + 2, bw + 2, 3.2, "#EFE4D2")
    c.rect("mid_landmark", bx, by + 35, bw, 2.4, "#E8DAC4", a=0.78)
    c.rect("mid_landmark", bx, by + 59, bw, 2.4, "#E8DAC4", a=0.78)
    # Steeply pitched dark-terracotta "witch's hat" turret spire & circular attic eyes!
    c.poly("mid_landmark", [(bx + 17, by + 2), (bx + 38, by - 46), (bx + 59, by + 2)], grad=lin_grad(bx + 17, by - 46, bx + 59, by + 2, "#743B32", "#341917"))
    for sr_w in (-12, -5, 0, 5, 12):
        c.beam("mid_landmark", bx + 38 + sr_w, by + 1, bx + 38 + sr_w * 0.12, by - 42, 0.75, "#924F42" if sr_w < 0 else "#241010", a=0.52)
    c.rect("mid_landmark", bx + 18, by - 4, 40, 2.2, "#381B18", a=0.55)
    c.rect("mid_landmark", bx + 37.2, by - 57, 1.6, 12.0, "#E4C062")
    c.ellipse("mid_landmark", bx + 38, by - 58, 2.2, 2.2, "#F6DA7C")
    for gx_b in (bx + 6, bx + bw - 22):
        c.poly("mid_landmark", [(gx_b, by + 2), (gx_b + 8, by - 16), (gx_b + 16, by + 2)], "#924236")
        c.rect("mid_landmark", gx_b + 1, by + 1, 14, 1.4, "#EFE4D2", a=0.65)
        c.ellipse("mid_landmark", gx_b + 8, by - 5, 3.3, 3.3, "#38404A")
        c.ellipse("lit_night", gx_b + 8, by - 5, 2.3, 2.3, "#F4B64E", a=0.90)
    for wy_w in (by + 16, by + 40, by + 64):
        for wx_w in (bx + 10, bx + 32, bx + 54):
            c.rect("mid_landmark", wx_w - 1.5, wy_w - 2.0, 15, 2.2, "#EDE2D0")
            c.rect("mid_landmark", wx_w - 1.0, wy_w + 15.8, 14, 1.8, "#DFD2BE")
            c.rect("mid_landmark", wx_w, wy_w, 12, 16, "#343E4A", rx=0.8)
            c.rect("mid_landmark", wx_w + 5.5, wy_w, 1.0, 16, "#EDE2D0", a=0.68)
            c.rect("mid_landmark", wx_w, wy_w + 7.5, 12, 1.0, "#EDE2D0", a=0.64)
            c.rect("lit_night", wx_w + 1, wy_w + 1, 10, 14, "#F4B64E", a=0.88)
            c.rect("lit_night", wx_w + 5.5, wy_w + 1, 1.0, 14, "#4A3026", a=0.72)
    # Central ground entrance portal flanked by brass sconces
    c.arch_win("mid_landmark", bx + 28, by + 90, 20, 28, "#2C2224")
    c.arch_win("lit_night", bx + 30, by + 92, 16, 26, "#FFD480", a=0.86)
    for scx_b in (bx + 23, bx + 53):
        c.ellipse("lit_night", scx_b, by + 98, 2.0, 2.4, "#FFF0B4", a=0.92)
        c.glow_halo(scx_b, by + 98, 8, "#FFD47E", "#D87A34", 0.42)

    # Lush distant avenue treeline along the median promenade
    c.path(
        "far_horizon",
        "M290,234L290,192Q350,172,418,184Q480,168,546,184Q612,170,670,188L670,234Z",
        fill="#325242",
        a=0.88,
    )


def _draw_art_nouveau_casonas(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Left: Blush-Terracotta Art Nouveau Casona w/ Corner Turret & Verdigris Dome =====
    lx, ly, lw, lh = 12.0, 96.0, 266.0, gy - 96.0
    # Corner circular turret tower rising majestically on right corner of mansion!
    tx_c, ty_c, tw_c = lx + lw - 24.0, ly - 16.0, 48.0
    c.rect("mid_architecture", tx_c - tw_c * 0.5, ty_c, tw_c, gy - ty_c, grad=lin_grad(tx_c - tw_c * 0.5, ty_c, tx_c + tw_c * 0.5, ty_c, "#E6A696", "#B6766E"))
    # Oxidized verdigris copper dome + brass finial spire atop turret!
    c.path(
        "mid_architecture",
        f"M{_r(tx_c - 26)},{_r(ty_c + 2)}Q{_r(tx_c - 22)},{_r(ty_c - 34)},{_r(tx_c)},{_r(ty_c - 40)}"
        f"Q{_r(tx_c + 22)},{_r(ty_c - 34)},{_r(tx_c + 26)},{_r(ty_c + 2)}Z",
        grad=lin_grad(tx_c - 24, ty_c, tx_c + 24, ty_c, "#76ABA0", "#3E6B66"),
    )
    for rib in (-12, 0, 12):
        c.beam("mid_architecture", tx_c + rib, ty_c + 1, tx_c + rib * 0.14, ty_c - 36, 1.0, "#A6CEC2", a=0.55)
    c.rect("mid_architecture", tx_c - 1.2, ty_c - 52, 2.4, 14, "#E6C062")
    c.ellipse("mid_architecture", tx_c, ty_c - 53, 2.8, 2.8, "#F8DA7A")
    # Main blush-terracotta facade w/ 90+ hash-scattered limewash stucco patina flecks!
    c.rect("mid_architecture", lx, ly, lw - 22, lh, grad=lin_grad(lx, ly, lx + lw - 22, ly, "#E8AE9C", "#C9897C"))
    for i in range(90):
        c.rect("mid_architecture", lx + 12 + _pseudo(i, 2.3) * (lw - 48), ly + 8 + _pseudo(i, 5.7) * (lh - 54), 10 + (i % 5) * 4, 3.8, "#F6C8B8" if i % 2 == 0 else "#B4766A", a=0.34, rx=0.8)
    # Cream stone corner quoins & subtle horizontal stringcourse bands
    for qy in range(int(ly) + 6, int(gy - 46), 14):
        c.rect("mid_architecture", lx, qy, 9.0, 9.0, "#F4EAD8", a=0.78)
    c.rect("mid_architecture", lx, ly + 58, lw, 4.2, "#F2E6D4")
    c.cornice_dentils("mid_architecture", lx, ly - 1, lw - 22, 5.8, "#F2E6D4", "#FFF8EC", "#5A383A")
    # Turret arched tall windows
    for wy_t in (ty_c + 14, ty_c + 64):
        c.arch_win("mid_architecture", tx_c - 9, wy_t, 18, 28, "#344652")
        c.arch_win("lit_night", tx_c - 7.5, wy_t + 1.5, 15, 25, "#FFD278", a=0.90)
        c.rect("lit_night", tx_c - 0.5, wy_t + 1.5, 1.0, 25, "#4E3632")
        c.rect("mid_architecture", tx_c - 12, wy_t + 26, 24, 2.0, "#2A2428")
    # Two rows of ornate arched Art Nouveau balcony windows with wrought iron, keystones & planters
    for row_y in (ly + 18, ly + 68):
        for wx in (lx + 24, lx + 82, lx + 140, lx + 194):
            c.arch_win("mid_architecture", wx - 3, row_y - 3, 28, 36, "#F4EAD8")
            c.rect("mid_architecture", wx + 8.5, row_y - 4.5, 5.0, 5.0, "#FFF6E6", rx=0.6)
            c.arch_win("mid_architecture", wx, row_y, 22, 31, "#344652")
            c.poly("mid_architecture", [(wx + 2, row_y + 29), (wx + 11, row_y + 3), (wx + 15, row_y + 3), (wx + 6, row_y + 29)], "#C4E2F0", a=0.22)
            c.rect("mid_architecture", wx + 10.5, row_y, 1.0, 31, "#EAE2D4", a=0.68)
            c.rect("mid_architecture", wx, row_y + 15, 22, 1.0, "#EAE2D4", a=0.64)
            c.arch_win("lit_night", wx + 1.5, row_y + 1.5, 19, 28, "#FFD278", a=0.90)
            c.rect("lit_night", wx + 10.5, row_y + 1.5, 1.0, 28, "#4C3430")
            c.rect("lit_night", wx + 1.5, row_y + 15, 19, 1.0, "#4C3430")
            # Swirling wrought-iron balcony railing & lush planter
            c.rect("mid_architecture", wx - 5, row_y + 27, 32, 2.0, "#262428")
            for rx_i in range(int(wx - 3), int(wx + 27), 4):
                c.rect("mid_architecture", rx_i, row_y + 27, 1.0, 6.0, "#262428")
            if wx in (lx + 82, lx + 194):
                c.ellipse("mid_architecture", wx + 11, row_y + 28, 10.0, 3.4, "#3E6E46")
                for bdx, bdy, bcol in [(-6, 27, "#D95284"), (0, 29, "#F07AA2"), (7, 27, "#C83E72"), (12, 31, "#E86E88")]:
                    c.ellipse("mid_architecture", wx + 11 + bdx, row_y + bdy, 2.6, 2.0, bcol)
    # Trailing cascading magenta bougainvillea draping softly off left-center balcony
    for bx_bg, by_bg, brx, bry, bc in [
        (lx + 104, ly + 50, 9, 5, "#426E44"), (lx + 110, ly + 54, 7, 5, "#D95284"),
        (lx + 104, ly + 60, 5.5, 4.5, "#C83C70"), (lx + 114, ly + 64, 4.5, 4, "#F07CA4"),
        (lx + 108, ly + 71, 3.5, 4, "#B83466"),
    ]:
        c.ellipse("mid_architecture", bx_bg, by_bg, brx, bry, bc)
    # Forest-green & cream striped sidewalk café awning + warm pendant shopfront arches!
    c.scalloped_awning("mid_architecture", lx + 12, gy - 44, 240, 12, 16, "#2E5E4E", "#FAF2E2", "#262024")
    c.rect("mid_architecture", lx + 12, gy - 32, 240, 3.2, "#382428", a=0.32)
    for ax in (lx + 22, lx + 92, lx + 162, lx + 218):
        aw_a = 48 if ax < lx + 200 else 30
        c.arch_win("mid_architecture", ax, gy - 32, aw_a, 32, "#2E2626")
        c.arch_win("lit_night", ax + 2, gy - 30, aw_a - 4, 30, "#FFD47E", a=0.92)
        c.rect("lit_night", ax + aw_a * 0.5 - 0.6, gy - 30, 1.2, 30, "#4A342A", a=0.80)
        c.rect("lit_night", ax + aw_a * 0.5 - 0.5, gy - 30, 1.0, 8.0, "#3A2A24")
        c.poly("lit_night", [(ax + aw_a * 0.5 - 3.5, gy - 20), (ax + aw_a * 0.5 + 3.5, gy - 20), (ax + aw_a * 0.5 + 1.8, gy - 23), (ax + aw_a * 0.5 - 1.8, gy - 23)], "#8C422E")
        # Warm golden shopfront spill onto the sidewalk tiles at Blue Hour
        c.poly("lit_night", [(ax + 2, gy), (ax + aw_a - 2, gy), (ax + aw_a + 10, gy + 20), (ax - 8, gy + 20)], grad=lin_grad(ax, gy, ax, gy + 20, "#FFD882", "#FFD882", 0.24, 0.0))

    # ===== Right: Pastel Sage-Mint & Cream Eclectic / Art Deco Apartment House =====
    rx, ry, rw, rh = 682.0, 94.0, 266.0, gy - 94.0
    c.poly("mid_architecture", [(rx - 12, ry + 6), (rx, ry), (rx, gy), (rx - 12, gy)], "#7B988E")
    c.rect("mid_architecture", rx, ry, rw, rh, grad=lin_grad(rx, ry, rx + rw, ry, "#B8D2C6", "#8BA89C"))
    for i in range(90):
        c.rect("mid_architecture", rx + 6 + _pseudo(i, 4.1) * (rw - 24), ry + 8 + _pseudo(i, 8.3) * (rh - 54), 10 + (i % 5) * 4, 3.8, "#CFE4DA" if i % 2 == 0 else "#759286", a=0.34, rx=0.8)
    # Stepped curved Art Deco / Nouveau floral parapet crown!
    c.poly("mid_architecture", [(rx + 56, ry), (rx + 92, ry - 18), (rx + 174, ry - 18), (rx + 210, ry)], "#EFE6D4")
    c.ellipse("mid_architecture", rx + 133, ry - 18, 28, 12, "#EFE6D4")
    c.ellipse("mid_architecture", rx + 133, ry - 16, 12, 6, "#C9897C")
    c.cornice_dentils("mid_architecture", rx, ry - 1, rw, 5.4, "#EFE6D4", "#FFF8EC", "#3E524C")
    c.rect("mid_architecture", rx, ry + 58, rw, 4.2, "#EFE6D4")
    for row_y in (ry + 18, ry + 68):
        for wx in (rx + 22, rx + 76, rx + 134, rx + 190):
            c.rect("mid_architecture", wx - 3, row_y - 2, 30, 35, "#F2EAE0", rx=1.2)
            c.rect("mid_architecture", wx + 9.5, row_y - 3.6, 5.0, 4.0, "#FFF6E6", rx=0.5)
            c.rect("mid_architecture", wx, row_y + 1, 24, 29, "#344650")
            c.poly("mid_architecture", [(wx + 2, row_y + 28), (wx + 12, row_y + 3), (wx + 16, row_y + 3), (wx + 6, row_y + 28)], "#C4E2F0", a=0.22)
            c.rect("mid_architecture", wx + 11.5, row_y + 1, 1.0, 29, "#EAE2D4", a=0.68)
            c.rect("mid_architecture", wx, row_y + 15, 24, 1.0, "#EAE2D4", a=0.64)
            c.rect("lit_night", wx + 1, row_y + 2, 22, 27, "#FFD47E", a=0.90)
            c.rect("lit_night", wx + 11.5, row_y + 2, 1.0, 27, "#463630")
            c.rect("lit_night", wx + 1, row_y + 15, 22, 1.0, "#463630")
            c.rect("mid_architecture", wx - 4, row_y + 27, 32, 2.0, "#2A2428")
            for rx_i in range(int(wx - 2), int(wx + 28), 4):
                c.rect("mid_architecture", rx_i, row_y + 27, 1.0, 5.5, "#2A2428")
            if wx in (rx + 22, rx + 134):
                c.ellipse("mid_architecture", wx + 12, row_y + 28, 9.5, 3.0, "#3A6E4A")
                c.ellipse("mid_architecture", wx + 7, row_y + 26.8, 2.4, 1.8, "#E86E58")
                c.ellipse("mid_architecture", wx + 17, row_y + 27.2, 2.2, 1.8, "#F29C4E")
    # Mustard-ochre & cream striped bakery/wine-bar awning
    c.scalloped_awning("mid_architecture", rx + 14, gy - 44, 238, 12, 16, "#D69E34", "#FAF2E2", "#2C2224")
    c.rect("mid_architecture", rx + 14, gy - 32, 238, 3.2, "#382428", a=0.30)
    for ax_r in (rx + 24, rx + 96, rx + 168):
        c.arch_win("mid_architecture", ax_r, gy - 32, 54, 32, "#2E2626")
        c.arch_win("lit_night", ax_r + 2, gy - 30, 50, 30, "#FFD480", a=0.90)
        c.rect("lit_night", ax_r + 26.4, gy - 30, 1.2, 30, "#4A362A", a=0.80)
        c.poly("lit_night", [(ax_r + 2, gy), (ax_r + 52, gy), (ax_r + 62, gy + 20), (ax_r - 8, gy + 20)], grad=lin_grad(ax_r, gy, ax_r, gy + 20, "#FFD882", "#FFD882", 0.22, 0.0))


def _draw_median_jacarandas_and_sidewalk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Stratified Roma Ground: Hydraulic Tiles -> Travertine -> Curb -> Asphalt -> Ciclovía! =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 46, grad=lin_grad(0, gy, 0, gy + 44, "#DED4C8", "#C8BEB2"))
    # Heritage Roma hydraulic-cement 2-row diamond tile frieze along building apron (gy..gy+22)
    for ti in range(60):
        tx_t = ti * 16.0
        c.rect("ground_surface", tx_t, gy - 1, 15.2, 12.0, "#EAE0D0" if ti % 2 == 0 else "#C8D6CE", a=0.60)
        c.poly("ground_surface", [(tx_t + 7.6, gy + 1.4), (tx_t + 12.4, gy + 5.0), (tx_t + 7.6, gy + 8.6), (tx_t + 2.8, gy + 5.0)], "#C87A68" if ti % 2 == 0 else "#6E8E80", a=0.48)
        c.rect("ground_surface", tx_t, gy + 11.4, 15.2, 10.6, "#C8D6CE" if ti % 2 == 0 else "#EAE0D0", a=0.46)
        c.poly("ground_surface", [(tx_t + 7.6, gy + 13.0), (tx_t + 11.8, gy + 16.5), (tx_t + 7.6, gy + 20.0), (tx_t + 3.4, gy + 16.5)], "#6E8E80" if ti % 2 == 0 else "#C87A68", a=0.36)
    for i in range(250):
        c.rect("ground_surface", 2.0 + _pseudo(i, 3.3) * 954.0, gy + 23 + _pseudo(i, 7.9) * 16.5, 6.0 + (i % 5) * 3.0, 2.0, ["#ECE4D6", "#9A9086", "#C4B8AC"][i % 3], a=0.36, rx=0.5)
    for sx in range(52, 920, 74):
        c.beam("ground_surface", sx, gy + 22, sx - 12, gy + 41, 1.0, "#968C82", a=0.36)
    # Crisp raised limestone curb lip + bevel shadow separating promenade from street lane!
    c.rect("ground_surface", 0, gy + 40, PLACE_VB_W, 3.2, "#EFE6D8")
    c.rect("ground_surface", 0, gy + 43, PLACE_VB_W, 2.8, "#7D756E")
    # Dark rain-kissed charcoal-slate asphalt curb parking lane (gy+45..290)
    c.rect("ground_surface", 0, gy + 45.5, PLACE_VB_W, 14.5, grad=lin_grad(0, gy + 45.5, 0, 292, "#464854", "#323540"))
    for i in range(44):
        c.rect("ground_surface", 4.0 + _pseudo(i, 9.1) * 950.0, gy + 47.0 + _pseudo(i, 1.7) * 10.5, 7.0 + (i % 4) * 3.5, 1.3, "#5E6272" if i % 2 == 0 else "#282A34", a=0.34, rx=0.4)
    # Green painted Ciclovía bike lane (290..314) + outer slate curb (314..322)
    c.rect("ground_surface", 0, 290, PLACE_VB_W, 24, fill="#3D785A", a=0.92)
    c.rect("ground_surface", 0, 290, PLACE_VB_W, 1.8, "#F2EAE0", a=0.72)
    for dx in range(44, 920, 96):
        c.rect("ground_surface", dx, 301.5, 28, 1.8, "#F2EAE0", a=0.52, rx=0.8)
    for bx_ic in (210, 520, 820):
        for wox in (-4.8, 4.8):
            c.ellipse("ground_surface", bx_ic + wox, 303.5, 2.7, 2.2, "#FAF4EC", a=0.86)
            c.ellipse("ground_surface", bx_ic + wox, 303.5, 1.4, 1.2, "#3D785A", a=0.92)
        c.beam("ground_surface", bx_ic - 4.8, 303.5, bx_ic + 0.2, 299.8, 0.95, "#FAF4EC", a=0.86)
        c.beam("ground_surface", bx_ic + 4.8, 303.5, bx_ic + 1.8, 299.6, 0.95, "#FAF4EC", a=0.86)
        c.beam("ground_surface", bx_ic - 1.5, 300.0, bx_ic + 2.2, 300.0, 0.95, "#FAF4EC", a=0.86)
    c.rect("ground_surface", 0, 314, PLACE_VB_W, 8, "#2C303A")

    # ===== Classic Álvaro Obregón Marble Pedestal Fountain (grounded cleanly on promenade!) =====
    fx, fy = 480.0, gy + 2.0
    c.ellipse("ground_surface", fx + 5, fy + 4, 58, 8.2, "#3E3438", a=0.20)
    c.ellipse("ground_surface", fx, fy + 1, 56, 8.2, "#B8B0A4")
    c.ellipse("ground_surface", fx, fy - 2, 50, 6.2, "#2F9BA8")
    c.wave_glint("ground_surface", fx - 12, fy - 2, 22, 1.0, "#DCF8FF", 0.65)
    c.rect("ground_surface", fx - 6.0, fy - 30, 12.0, 28, grad=lin_grad(fx - 6, fy, fx + 6, fy, "#F2EAE0", "#B4AAA0"))
    c.ellipse("ground_surface", fx, fy - 30, 20, 4.4, "#D6CCC0")
    c.rect("ground_surface", fx - 3.2, fy - 46, 6.4, 16, "#EAE0D2")
    # Classic sculptural bronze urn finial silhouette
    c.path("ground_surface", f"M{_r(fx - 5)},{_r(fy - 46)}Q{_r(fx - 8)},{_r(fy - 56)},{_r(fx)},{_r(fy - 60)}Q{_r(fx + 8)},{_r(fy - 56)},{_r(fx + 5)},{_r(fy - 46)}Z", fill="#5E6E64")
    for sgn in (-1, 1):
        c.path("ground_surface", f"M{_r(fx + sgn * 14)},{_r(fy - 29)}Q{_r(fx + sgn * 26)},{_r(fy - 26)},{_r(fx + sgn * 30)},{_r(fy - 4)}Q{_r(fx + sgn * 22)},{_r(fy - 22)},{_r(fx + sgn * 12)},{_r(fy - 28)}Z", fill="#DCF8FF", a=0.72)
    c.ellipse("lit_night", fx, fy - 2, 42, 4.8, "#5CEEF2", a=0.40)

    # ===== Towering Arching JACARANDAS & Emerald Ficus Framing the Median =====
    c.botanical_tree(
        tx=344,
        gy=gy + 2,
        height=162,
        crown_rx=54,
        crown_ry=48,
        deep_col="#4A3474",
        mid_col="#7E5CAE",
        hi_col="#B492DC",
        rim_col="#F6CCF0",
        bark_dark="#44322E",
        bark_lit="#7C6458",
        seed=3,
        bounce_glow=True,
    )
    # Lush layered Jacaranda blossom boughs & drooping purple racemes breaking the silhouette!
    for ox, oy, rx_l, ry_l, col in [
        (-42, -110, 22, 16, "#664894"), (-18, -138, 24, 17, "#9B74CC"), (18, -142, 23, 16, "#8862BC"),
        (44, -112, 21, 15, "#5A3E86"), (-28, -94, 18, 12, "#8662B8"), (26, -92, 18, 12, "#6E4EA2"),
        (-34, -132, 14, 10, "#C4A0E8"), (-4, -150, 17, 11, "#E8BDF0"), (30, -128, 14, 10, "#B894DE"),
        (-52, -96, 12, 10, "#7C5AAC"), (52, -98, 11, 9, "#60428C"), (4, -118, 20, 13, "#9E78CE"),
    ]:
        c.ellipse("near_street", 344 + ox, gy + oy, rx_l, ry_l, col)
    for ri_j in range(18):
        jx = 294.0 + _pseudo(ri_j, 4.4) * 100.0
        jy = gy - 148.0 + _pseudo(ri_j, 8.1) * 58.0
        c.ellipse("near_street", jx, jy, 3.2, 4.8, "#F2C6F2" if ri_j % 3 == 0 else "#C89EEA", a=0.88)

    c.botanical_tree(
        tx=618,
        gy=gy + 2,
        height=160,
        crown_rx=52,
        crown_ry=48,
        deep_col="#204432",
        mid_col="#3B6946",
        hi_col="#769E56",
        rim_col="#E8CA7A",
        bark_dark="#44322E",
        bark_lit="#7C6458",
        seed=7,
        bounce_glow=True,
    )
    # Lush layered Ficus leaf sub-clusters breaking the silhouette organically!
    for ox, oy, rx_l, ry_l, col in [
        (-40, -108, 21, 16, "#29523C"), (-16, -136, 24, 17, "#4F7D4E"), (18, -140, 22, 16, "#3A6842"),
        (42, -110, 20, 15, "#234935"), (-26, -92, 17, 12, "#3E6B44"), (24, -90, 17, 12, "#2D573E"),
        (-30, -130, 14, 10, "#86AE5E"), (-2, -148, 16, 11, "#C8C66E"), (28, -126, 14, 10, "#6E9852"),
        (-48, -94, 12, 9, "#356040"), (49, -96, 11, 9, "#264B37"), (4, -116, 19, 13, "#4A784C"),
    ]:
        c.ellipse("near_street", 618 + ox, gy + oy, rx_l, ry_l, col)
    # Dense fallen violet jacaranda petal carpets beneath left tree & travertine promenade!
    for i in range(112):
        px = 224.0 + _pseudo(i, 2.9) * 224.0
        py = gy + 2.0 + _pseudo(i, 6.7) * 36.0
        pcol = "#B68EE0" if (i % 3 == 0) else ("#8C66BE" if i % 3 == 1 else "#D8B4EE")
        c.ellipse("ground_surface", px, py, 2.6 + (i % 2) * 0.9, 1.15, pcol, a=0.82)

    # ===== Vintage Teal VW Beetle (VOCHO!) parked cleanly ON the asphalt curb lane! =====
    vx, vy = 626.0, gy + 54.0
    c.ellipse("ground_surface", vx, vy + 2.0, 28, 3.2, "#1A1820", a=0.46)
    c.path("ground_surface", f"M{_r(vx - 26)},{_r(vy - 1)}Q{_r(vx - 24)},{_r(vy - 12)},{_r(vx - 14)},{_r(vy - 12)}Q{_r(vx - 6)},{_r(vy - 24)},{_r(vx + 6)},{_r(vy - 23)}Q{_r(vx + 16)},{_r(vy - 20)},{_r(vx + 20)},{_r(vy - 11)}Q{_r(vx + 26)},{_r(vy - 11)},{_r(vx + 26)},{_r(vy - 1)}Z", fill="#3A8C8E")
    c.path("ground_surface", f"M{_r(vx - 11)},{_r(vy - 12)}Q{_r(vx - 4)},{_r(vy - 20)},{_r(vx + 5)},{_r(vy - 20)}L{_r(vx + 12)},{_r(vy - 12)}Z", fill="#C8E4EE", a=0.80)
    c.rect("ground_surface", vx + 0.5, vy - 20, 1.4, 8.2, "#3A8C8E")
    c.rect("ground_surface", vx - 28, vy - 5.2, 6.0, 2.2, "#E4E8EC", rx=0.6)
    c.rect("ground_surface", vx + 22, vy - 5.2, 6.0, 2.2, "#E4E8EC", rx=0.6)
    for wx_v in (vx - 15, vx + 15):
        c.ellipse("ground_surface", wx_v, vy - 1.0, 5.2, 5.2, "#242228")
        c.ellipse("ground_surface", wx_v, vy - 1.0, 3.0, 3.0, "#F4EEE4")
        c.ellipse("ground_surface", wx_v, vy - 1.0, 1.5, 1.5, "#C8D0D4")
    c.poly("lit_night", [(vx - 26, vy - 8), (vx - 82, vy - 15), (vx - 82, vy + 2)], grad=lin_grad(vx - 26, vy - 8, vx - 82, vy - 6, "#FFF2BA", "#FFF2BA", 0.34, 0.0))
    c.ellipse("lit_night", vx - 24.5, vy - 8.2, 2.2, 2.4, "#FFF8D4", a=0.96)
    c.ellipse("lit_night", vx + 24.5, vy - 7.8, 1.9, 1.9, "#FF5244", a=0.92)

    # ===== Retro Red-and-White Ecobici Bike-Share Dock + Parked Bike (ground_surface, 100% VISIBLE!) =====
    ex0, ey0 = 32.0, gy + 14.0
    c.rect("ground_surface", ex0 - 4, ey0 - 1.5, 52, 3.0, "#3E424A", rx=0.6)
    for ei in range(3):
        ex_b = ex0 + 4 + ei * 18
        c.rect("ground_surface", ex_b, ey0 - 14, 2.4, 13.5, "#D94440", rx=0.5)
        c.rect("ground_surface", ex_b - 2, ey0 - 16, 6.4, 2.8, "#FAF4EC", rx=0.5)
    # Iconic red-white Ecobici bike docked on right slot
    ebx, eby = ex0 + 28, ey0
    for wx_e in (ebx - 8, ebx + 8):
        c.ellipse("ground_surface", wx_e, eby - 5.2, 5.2, 5.2, "#2C2E34")
        c.ellipse("ground_surface", wx_e, eby - 5.2, 3.4, 3.4, "#DDD4C8")
    c.beam("ground_surface", ebx - 8, eby - 5.2, ebx - 1, eby - 11.5, 1.5, "#D94440")
    c.beam("ground_surface", ebx - 1, eby - 11.5, ebx + 6, eby - 12, 1.5, "#FAF4EC")
    c.beam("ground_surface", ebx + 6, eby - 12, ebx + 8, eby - 5.2, 1.5, "#D94440")
    c.rect("ground_surface", ebx + 4.5, eby - 14.8, 5.2, 3.2, "#FAF4EC", rx=0.5)

    # ===== Sidewalk Café Chalkboard A-Frame, Terracotta Planters & Bistro Tables! =====
    # Café menu chalkboard easel (x=154)
    ax_e, ay_e = 154.0, gy + 12.0
    c.poly("ground_surface", [(ax_e - 6, ay_e), (ax_e - 4, ay_e - 15), (ax_e + 4, ay_e - 15), (ax_e + 6, ay_e)], "#4E3A2E")
    c.rect("ground_surface", ax_e - 3.6, ay_e - 13.4, 7.2, 10.6, "#283230", rx=0.4)
    for cl_i, cl_w in enumerate((4.8, 3.8, 5.2, 3.2)):
        c.rect("ground_surface", ax_e - cl_w * 0.5, ay_e - 11.5 + cl_i * 2.3, cl_w, 0.85, "#FAF2E0", a=0.72)

    for btx, p_col in [(112.0, "#FAF0E0"), (198.0, "#D65E4A"), (776.0, "#FAF0E0"), (864.0, "#2E6A6E")]:
        c.ellipse("ground_surface", btx + 4, gy + 5, 16, 3.6, "#3E3438", a=0.20)
        # Bentwood café chair silhouettes flanking each marble bistro table
        for csgn in (-1, 1):
            cx_ch = btx + csgn * 13.5
            c.rect("near_street", cx_ch - 3.5, gy - 8, 7.0, 1.4, "#5A3C2A", rx=0.4)
            c.rect("near_street", cx_ch + csgn * 2.2, gy - 16, 1.3, 9.0, "#5A3C2A")
            c.rect("near_street", cx_ch - 2.8, gy - 7, 1.1, 7.0, "#462E20")
            c.rect("near_street", cx_ch + 1.8, gy - 7, 1.1, 7.0, "#462E20")
        c.rect("near_street", btx - 9, gy - 14, 18, 2.2, "#F2EAE0", rx=0.6)
        c.rect("near_street", btx - 1, gy - 12, 2.0, 12, "#2C282E")
        c.rect("near_street", btx - 5, gy - 1, 10, 2.0, "#2C282E")
        c.rect("near_street", btx - 3.8, gy - 17, 3.0, 3.0, "#FAF2E6", rx=0.5)
        c.ellipse("near_street", btx + 3.2, gy - 15.2, 2.8, 1.2, "#F2A89C")
        # Café parasol shading left/right outdoor tables
        c.rect("near_street", btx - 0.8, gy - 34, 1.6, 20, "#46382E")
        c.path("near_street", f"M{_r(btx - 20)},{_r(gy - 28)}Q{_r(btx)},{_r(gy - 44)},{_r(btx + 20)},{_r(gy - 28)}Z", fill=p_col)
        c.path("near_street", f"M{_r(btx - 20)},{_r(gy - 28)}Q{_r(btx)},{_r(gy - 25)},{_r(btx + 20)},{_r(gy - 28)}Z", fill="#3A2C30", a=0.28)

    # Terracotta sidewalk agave/monstera planters flanking the café & panadería doors
    for plx in (256, 738, 922):
        c.poly("near_street", [(plx - 5, gy - 9), (plx + 5, gy - 9), (plx + 3.8, gy + 1), (plx - 3.8, gy + 1)], "#C46A4A")
        c.rect("near_street", plx - 5.6, gy - 10.6, 11.2, 2.0, "#D87E5C", rx=0.4)
        for la_dx, la_dy in [(-4.8, -19), (0, -21), (4.8, -19), (-2.6, -15), (2.8, -15)]:
            c.path("near_street", f"M{_r(plx)},{_r(gy - 10)}Q{_r(plx + la_dx * 0.6)},{_r(gy + la_dy * 0.85)},{_r(plx + la_dx)},{_r(gy + la_dy)}Q{_r(plx + la_dx * 0.25)},{_r(gy + la_dy * 0.65)},{_r(plx)},{_r(gy - 10)}Z", fill="#3A6E48" if la_dx >= 0 else "#4F865A")

    # Vintage cruiser bicycle leaning cleanly on the sunny sage wall edge
    bkx, bky = 708.0, gy + 2.0
    for wx_b in (bkx - 10, bkx + 10):
        c.ellipse("near_street", wx_b, bky - 6.0, 6.2, 6.2, "#323438")
        c.ellipse("near_street", wx_b, bky - 6.0, 4.4, 4.4, "#EDE0CE")
    c.beam("near_street", bkx - 10, bky - 6, bkx - 1, bky - 13, 1.4, "#C85644")
    c.beam("near_street", bkx - 1, bky - 13, bkx + 7, bky - 14, 1.4, "#C85644")
    c.beam("near_street", bkx + 7, bky - 14, bkx + 10, bky - 6, 1.4, "#C85644")
    c.rect("near_street", bkx - 4.8, bky - 15.2, 5.2, 2.0, "#7E5236", rx=0.8)

    # Delicate overhead Edison string festoon lights arching cleanly above fountain!
    c.cable_quad("near_street", 274, 138, 480, 152, 684, 136, 0.9, "#362C30")
    for i in range(9):
        t = (i + 1) / 10.0
        mt = 1.0 - t
        fx_l = mt * mt * 274 + 2 * mt * t * 480 + t * t * 684
        fy_l = mt * mt * 138 + 2 * mt * t * 152 + t * t * 136 + 1.6
        c.ellipse("lit_night", fx_l, fy_l, 2.0, 2.2, "#FFF2BA")
        c.glow_halo(fx_l, fy_l, 11, "#FFD67E", "#EA8838", 0.50)

    # Hanging potted ferns beneath both café & panadería awnings (multi-frond clusters!)
    for hfx in (66, 152, 742, 828):
        c.rect("near_street", hfx, gy - 32, 0.9, 6.2, "#3A2C26")
        c.ellipse("near_street", hfx + 0.5, gy - 23.6, 4.6, 2.8, "#C46E4E")
        for fdx, fdy in [(-7.5, -24.5), (-4.0, -28.0), (0.5, -29.2), (5.0, -28.0), (8.2, -24.5)]:
            c.ellipse("near_street", hfx + fdx, gy + fdy, 3.6, 1.9, "#3A7246" if fdx >= 0 else "#4F8858")
    # Ornate vintage Roma Norte double-globe cast-iron lamps + conical Blue-Hour sidewalk light pools!
    for lx in (286, 672):
        c.rect("near_street", lx - 2.0, gy - 66, 4.0, 68, "#283634")
        c.rect("near_street", lx - 4.0, gy - 6, 8.0, 8, "#1F2C2A", rx=1.2)
        c.rect("near_street", lx - 10, gy - 66, 20, 2.2, "#283634")
        c.poly("lit_night", [(lx - 14, gy - 64), (lx + 14, gy - 64), (lx + 42, gy + 36), (lx - 42, gy + 36)], grad=lin_grad(lx, gy - 64, lx, gy + 36, "#FFD882", "#FFD882", 0.20, 0.0))
        for gx_l in (lx - 8, lx + 8):
            c.ellipse("near_street", gx_l, gy - 70, 4.0, 4.6, "#FAF0D4")
            c.ellipse("lit_night", gx_l, gy - 70, 4.4, 5.0, "#FFF2C0")
            c.glow_halo(gx_l, gy - 70, 20, "#FFD882", "#E88E34", 0.52)


def build_roma_norte() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="mx/cdmx/roma_norte",
        name="Roma Norte",
        subtitle="Álvaro Obregón · Art Nouveau · CDMX",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_backdrop(c)
    _draw_art_nouveau_casonas(c)
    _draw_median_jacarandas_and_sidewalk(c)
    return c.to_scene_dict()
