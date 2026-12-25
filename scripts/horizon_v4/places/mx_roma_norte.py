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

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_backdrop(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 20, PLACE_VB_W, 182, grad=lin_grad(0, 20, 0, 202, "#E89C92", "#FFE6BC", 0.0, 0.72))
    c.cirrus_streak(190, 28, 198, 4.0, "#FFE4CE", 0.30)
    c.cirrus_streak(678, 24, 184, 3.6, "#FCD4CC", 0.28)
    c.cumulus_bank(164, 58, 210, 22, "#9C86AA", "#D6949C", "#FDE0BA", a=0.38, seed=4)
    c.cumulus_bank(776, 52, 228, 24, "#927EA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=9)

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
            c.rect("lit_night", tx + 8, wy, tw - 16, 3.6, "#FFD888", a=0.45)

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
    # Main blush-terracotta facade
    c.rect("mid_architecture", lx, ly, lw - 22, lh, grad=lin_grad(lx, ly, lx + lw - 22, ly, "#E8AE9C", "#C9897C"))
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
    # Two rows of ornate arched Art Nouveau balcony windows with wrought iron & trailing ferns
    for row_y in (ly + 18, ly + 68):
        for wx in (lx + 24, lx + 82, lx + 140, lx + 194):
            c.arch_win("mid_architecture", wx - 3, row_y - 3, 28, 36, "#F4EAD8")
            c.arch_win("mid_architecture", wx, row_y, 22, 31, "#344652")
            c.arch_win("lit_night", wx + 1.5, row_y + 1.5, 19, 28, "#FFD278", a=0.90)
            c.rect("lit_night", wx + 10.5, row_y + 1.5, 1.0, 28, "#4C3430")
            c.rect("lit_night", wx + 1.5, row_y + 15, 19, 1.0, "#4C3430")
            # Swirling wrought-iron balcony railing & planter
            c.rect("mid_architecture", wx - 5, row_y + 27, 32, 2.0, "#262428")
            for rx_i in range(int(wx - 3), int(wx + 27), 4):
                c.rect("mid_architecture", rx_i, row_y + 27, 1.0, 6.0, "#262428")
            if wx in (lx + 82, lx + 194):
                c.ellipse("mid_architecture", wx + 11, row_y + 28, 9.0, 3.0, "#3E6E46")
                c.ellipse("mid_architecture", wx + 6, row_y + 27, 2.2, 1.8, "#E86E88")
    # Forest-green & cream striped sidewalk café awning + warm pendant shopfront arches!
    c.scalloped_awning("mid_architecture", lx + 12, gy - 44, 240, 12, 16, "#2E5E4E", "#FAF2E2", "#262024")
    for ax in (lx + 22, lx + 92, lx + 162, lx + 218):
        aw_a = 48 if ax < lx + 200 else 30
        c.arch_win("mid_architecture", ax, gy - 32, aw_a, 32, "#2E2626")
        c.arch_win("lit_night", ax + 2, gy - 30, aw_a - 4, 30, "#FFD47E", a=0.92)
        c.rect("lit_night", ax + aw_a * 0.5 - 0.6, gy - 30, 1.2, 30, "#4A342A", a=0.80)
        c.rect("lit_night", ax + aw_a * 0.5 - 0.5, gy - 30, 1.0, 8.0, "#3A2A24")
        c.poly("lit_night", [(ax + aw_a * 0.5 - 3.5, gy - 20), (ax + aw_a * 0.5 + 3.5, gy - 20), (ax + aw_a * 0.5 + 1.8, gy - 23), (ax + aw_a * 0.5 - 1.8, gy - 23)], "#8C422E")

    # ===== Right: Pastel Sage-Mint & Cream Eclectic / Art Deco Apartment House =====
    rx, ry, rw, rh = 682.0, 94.0, 266.0, gy - 94.0
    c.poly("mid_architecture", [(rx - 12, ry + 6), (rx, ry), (rx, gy), (rx - 12, gy)], "#7B988E")
    c.rect("mid_architecture", rx, ry, rw, rh, grad=lin_grad(rx, ry, rx + rw, ry, "#B8D2C6", "#8BA89C"))
    # Stepped curved Art Deco / Nouveau floral parapet crown!
    c.poly("mid_architecture", [(rx + 56, ry), (rx + 92, ry - 18), (rx + 174, ry - 18), (rx + 210, ry)], "#EFE6D4")
    c.ellipse("mid_architecture", rx + 133, ry - 18, 28, 12, "#EFE6D4")
    c.ellipse("mid_architecture", rx + 133, ry - 16, 12, 6, "#C9897C")
    c.cornice_dentils("mid_architecture", rx, ry - 1, rw, 5.4, "#EFE6D4", "#FFF8EC", "#3E524C")
    c.rect("mid_architecture", rx, ry + 58, rw, 4.2, "#EFE6D4")
    for row_y in (ry + 18, ry + 68):
        for wx in (rx + 22, rx + 76, rx + 134, rx + 190):
            c.rect("mid_architecture", wx - 3, row_y - 2, 30, 35, "#F2EAE0", rx=1.2)
            c.rect("mid_architecture", wx, row_y + 1, 24, 29, "#344650")
            c.rect("lit_night", wx + 1, row_y + 2, 22, 27, "#FFD47E", a=0.90)
            c.rect("lit_night", wx + 11.5, row_y + 2, 1.0, 27, "#463630")
            c.rect("lit_night", wx + 1, row_y + 15, 22, 1.0, "#463630")
            c.rect("mid_architecture", wx - 4, row_y + 27, 32, 2.0, "#2A2428")
            for rx_i in range(int(wx - 2), int(wx + 28), 4):
                c.rect("mid_architecture", rx_i, row_y + 27, 1.0, 5.5, "#2A2428")
    # Mustard-ochre & cream striped bakery/wine-bar awning
    c.scalloped_awning("mid_architecture", rx + 14, gy - 44, 238, 12, 16, "#D69E34", "#FAF2E2", "#2C2224")
    for ax_r in (rx + 24, rx + 96, rx + 168):
        c.arch_win("mid_architecture", ax_r, gy - 32, 54, 32, "#2E2626")
        c.arch_win("lit_night", ax_r + 2, gy - 30, 50, 30, "#FFD480", a=0.90)
        c.rect("lit_night", ax_r + 26.4, gy - 30, 1.2, 30, "#4A362A", a=0.80)


def _draw_median_jacarandas_and_sidewalk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Pale Travertine Sidewalk + Dark-Green Ciclovía Bike Lane (ZERO uniform brick grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#DCD2C6", "#B6ABA0"))
    for sx in range(52, 920, 74):
        c.beam("ground_surface", sx, gy - 2, sx - 16, gy + 58, 1.0, "#9E948A", a=0.32)
    # Green painted Roma Norte Ciclovía bike lane running cleanly across foreground!
    c.rect("ground_surface", 0, 290, PLACE_VB_W, 20, fill="#3D785A", a=0.84)
    for dx in range(44, 920, 96):
        c.rect("ground_surface", dx, 299, 28, 2.0, "#F2EAE0", a=0.52, rx=0.8)

    # ===== Classic Álvaro Obregón Marble Pedestal Fountain (grounded cleanly above travertine!) =====
    fx, fy = 480.0, gy + 1.0
    c.ellipse("ground_surface", fx + 5, fy + 4, 58, 8.2, "#3E3438", a=0.18)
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
    c.ellipse("lit_night", fx, fy - 2, 42, 4.8, "#5CEEF2", a=0.38)

    # ===== Towering Arching JACARANDAS & Emerald Ficus Framing the Median =====
    c.botanical_tree(
        tx=344,
        gy=gy + 2,
        height=162,
        crown_rx=58,
        crown_ry=42,
        deep_col="#4E3878",
        mid_col="#7E5CAE",
        hi_col="#B08ED6",
        rim_col="#F2C8EC",
        bark_dark="#44322E",
        bark_lit="#7C6458",
        seed=3,
        bounce_glow=True,
    )
    c.botanical_tree(
        tx=618,
        gy=gy + 2,
        height=160,
        crown_rx=56,
        crown_ry=42,
        deep_col="#224634",
        mid_col="#3D6B48",
        hi_col="#7A9C56",
        rim_col="#E8CA7A",
        bark_dark="#44322E",
        bark_lit="#7C6458",
        seed=7,
        bounce_glow=True,
    )
    # Fallen violet jacaranda petal carpets beneath left tree & sidewalk!
    for i in range(38):
        px = 230 + ((i * 31) % 210)
        py = gy + 3 + ((i * 17) % 26)
        pcol = "#B68EE0" if (i % 3 == 0) else ("#8C66BE" if i % 3 == 1 else "#D8B4EE")
        c.ellipse("ground_surface", px, py, 2.8 + (i % 2), 1.2, pcol, a=0.80)

    # ===== Sidewalk Espresso Bistro Tables & Cream/Terracotta Parasols! =====
    for btx, p_col in [(112.0, "#FAF0E0"), (198.0, "#D65E4A"), (776.0, "#FAF0E0"), (864.0, "#2E6A6E")]:
        c.ellipse("ground_surface", btx + 4, gy + 5, 16, 3.6, "#3E3438", a=0.20)
        c.rect("near_street", btx - 9, gy - 14, 18, 2.2, "#F2EAE0", rx=0.6)
        c.rect("near_street", btx - 1, gy - 12, 2.0, 12, "#2C282E")
        c.rect("near_street", btx - 5, gy - 1, 10, 2.0, "#2C282E")
        c.rect("near_street", btx - 3.2, gy - 17, 3.0, 3.0, "#FAF2E6", rx=0.5)
        # Café parasol shading left/right outdoor tables
        c.rect("near_street", btx - 0.8, gy - 34, 1.6, 20, "#46382E")
        c.path("near_street", f"M{_r(btx - 20)},{_r(gy - 28)}Q{_r(btx)},{_r(gy - 44)},{_r(btx + 20)},{_r(gy - 28)}Z", fill=p_col)
        c.path("near_street", f"M{_r(btx - 20)},{_r(gy - 28)}Q{_r(btx)},{_r(gy - 25)},{_r(btx + 20)},{_r(gy - 28)}Z", fill="#3A2C30", a=0.28)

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

    # Ornate vintage Roma Norte double-globe cast-iron lamps!
    for lx in (286, 672):
        c.rect("near_street", lx - 2.0, gy - 66, 4.0, 68, "#283634")
        c.rect("near_street", lx - 4.0, gy - 6, 8.0, 8, "#1F2C2A", rx=1.2)
        c.rect("near_street", lx - 10, gy - 66, 20, 2.2, "#283634")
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
