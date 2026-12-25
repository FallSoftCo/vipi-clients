"""#021 Barrio de Jalatlaco, Oaxaca, Mexico — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x intimate muraled colonial alley editorial craft:
  - Warm golden-amber Sierra Madre sunset glowing down a narrow, vibrant colonial lane
  - Intimate hero landmark peeking down the cobbled alley: TEMPLO DE SAN MATÍAS JALATLACO
    (cream-and-terracotta facade, scalloped Baroque gable, arched ochre belltower w/ bronze
    bell, cobalt-gold cupola dome & cross!)
  - Left: Terracotta-coral & indigo-blue adobe townhouses featuring a tasteful Oaxacan folk-art
    MURAL (golden sunburst, turquoise agave fronds & coral hummingbird!) + scalloped barrel-tile
    eaves, hanging terracotta wall pots & brass sconce
  - Right: Mustard-ochre & deep sage colonial coffee-and-artisan alley facades with carved wood
    doors, wrought-iron balconies, geranium boxes, café bistro table & striped parasol
  - Overhead criss-crossing perforated PAPEL PICADO banners + glowing warm Edison/farolito
    bulbs strung right across the lane above rounded river-stone PIEDRA BOLA cobblestones!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _papel_picado_garland(c: PlaceSceneCanvas, x0: float, y0: float, cx: float, cy: float, x1: float, y1: float, flags: int = 9) -> None:
    c.cable_quad("near_street", x0, y0, cx, cy, x1, y1, 0.9, "#3A2C30", steps=18)
    palette = ["#E84874", "#F4A628", "#2EA8B4", "#EC643E", "#8A56B2", "#4EB474"]
    for i in range(flags):
        t = (i + 0.5) / flags
        mt = 1.0 - t
        fx = mt * mt * x0 + 2 * mt * t * cx + t * t * x1
        fy = mt * mt * y0 + 2 * mt * t * cy + t * t * y1 + 1.0
        col = palette[i % len(palette)]
        fw, fh = 14.5, 11.8
        c.path(
            "near_street",
            f"M{_r(fx - fw * 0.5)},{_r(fy)}L{_r(fx + fw * 0.5)},{_r(fy)}"
            f"L{_r(fx + fw * 0.5)},{_r(fy + fh)}L{_r(fx + fw * 0.25)},{_r(fy + fh - 2.3)}"
            f"L{_r(fx)},{_r(fy + fh)}L{_r(fx - fw * 0.25)},{_r(fy + fh - 2.3)}"
            f"L{_r(fx - fw * 0.5)},{_r(fy + fh)}Z",
            fill=col,
            a=0.95,
        )
        c.poly("near_street", [(fx, fy + 2.6), (fx + 3.0, fy + 5.5), (fx, fy + 8.4), (fx - 3.0, fy + 5.5)], "#FFF4DE", a=0.74)


def _draw_sky_and_san_matias(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 18, PLACE_VB_W, 188, grad=lin_grad(0, 18, 0, 206, "#EB9678", "#FFE6B8", 0.0, 0.72))
    c.cirrus_streak(224, 28, 186, 3.8, "#FFE4CC", 0.28)
    c.cirrus_streak(688, 22, 176, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(480, 52, 238, 22, "#9A82A6", "#D6949C", "#FDE0B8", a=0.40, seed=4)

    # Distant Sierra Madre crest peeking warmly over San Matías church
    c.path(
        "far_horizon",
        "M0,186Q180,148,340,164Q480,138,620,162Q790,144,964,174L964,234L0,234Z",
        grad=lin_grad(480, 138, 480, 234, "#8E7A94", "#584E68", 0.74, 0.90),
    )

    # ===== Hero End-of-Alley Landmark: TEMPLO DE SAN MATÍAS JALATLACO =====
    cx = 480.0
    # Ochre-cream & warm terracotta colonial body
    c.rect("mid_landmark", cx - 56, 128, 112, gy - 130, grad=lin_grad(cx - 56, 128, cx + 56, 128, "#F2DEC0", "#C8AC86"))
    # Terracotta stepped lower dado & carved corner pilasters
    c.rect("mid_landmark", cx - 56, gy - 20, 112, 20, "#B85C46")
    for px_p in (cx - 48, cx - 22, cx + 22, cx + 48):
        c.rect("mid_landmark", px_p - 2.6, 130, 5.2, gy - 150, "#F8ECE0")
    # Scalloped Baroque gable pediment
    c.path(
        "mid_landmark",
        f"M{_r(cx - 56)},{_r(130)}Q{_r(cx - 28)},{_r(102)},{_r(cx)},{_r(98)}Q{_r(cx + 28)},{_r(102)},{_r(cx + 56)},{_r(130)}Z",
        fill="#EED4B0",
    )
    c.rect("mid_landmark", cx - 1.2, 86, 2.4, 14, "#F2CE66")
    c.rect("mid_landmark", cx - 4.6, 91, 9.2, 2.0, "#F2CE66")
    # Slender right-side belltower + bronze bell + cobalt-gold dome!
    tx = cx + 62.0
    c.rect("mid_landmark", tx - 18, 96, 36, gy - 98, grad=lin_grad(tx - 18, 96, tx + 18, 96, "#F4E2C4", "#C4A680"))
    c.cornice_dentils("mid_landmark", tx - 18, 96, 36, 4.4, "#F8EEE0", "#FFF8EE", "#5A4434")
    c.arch_win("mid_landmark", tx - 7, 106, 14, 20, "#383432")
    c.path("mid_landmark", f"M{_r(tx - 4.2)},{_r(121)}Q{_r(tx)},{_r(109)},{_r(tx + 4.2)},{_r(121)}Z", fill="#D6A84E")
    c.path("mid_landmark", f"M{_r(tx - 15)},{_r(96)}Q{_r(tx)},{_r(66)},{_r(tx + 15)},{_r(96)}Z", fill="#2C78A6")
    for rib in (-6, 0, 6):
        c.beam("mid_landmark", tx + rib, 95, tx + rib * 0.16, 72, 1.2, "#F2C854", a=0.85)
    c.rect("mid_landmark", tx - 0.9, 60, 1.8, 12, "#F2CE66")
    c.rect("mid_landmark", tx - 3.6, 64, 7.2, 1.8, "#F2CE66")
    # Warm rose choir window & carved mahogany portal
    c.ellipse("mid_landmark", cx, 146, 10.5, 10.5, "#3A3432")
    c.ellipse("lit_night", cx, 146, 8.6, 8.6, "#FFD278", a=0.92)
    c.rect("lit_night", cx - 0.6, 137.4, 1.2, 17.2, "#46362E")
    c.rect("lit_night", cx - 8.6, 145.4, 17.2, 1.2, "#46362E")
    c.arch_win("mid_landmark", cx - 16, gy - 50, 32, 48, "#4A322A")
    c.arch_win("lit_night", cx - 13, gy - 47, 26, 44, "#FFC868", a=0.45)
    c.rect("mid_landmark", cx - 0.9, gy - 47, 1.8, 44, "#2F1E18")
    c.glow_halo(cx, 146, 36, "#FFE094", "#EA9238", 0.30)


def _draw_muraled_left_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Far-Left: Deep Indigo-Blue Adobe Townhome =====
    ix, iy, iw = 10.0, 118.0, 142.0
    c.rect("mid_architecture", ix, iy, iw, gy - iy, grad=lin_grad(ix, iy, ix + iw, iy, "#2E5494", "#1D3B72"))
    c.poly("mid_architecture", [(ix - 6, iy + 4), (ix + 8, iy - 16), (ix + iw + 4, iy - 16), (ix + iw + 6, iy + 4)], "#B64E38")
    for tx_t in range(int(ix - 4), int(ix + iw + 2), 10):
        c.ellipse("mid_architecture", tx_t + 5, iy + 4, 5.2, 3.0, "#C85E44")
    c.rect("mid_architecture", ix, iy + 6, iw, 4.2, "#122446", a=0.40)
    # Carved cedar door & warm barred window
    c.rect("mid_architecture", ix + 22, gy - 60, 38, 60, "#4C3226")
    c.rect("mid_architecture", ix + 26, gy - 56, 30, 22, "#624032", rx=0.8)
    c.rect("mid_architecture", ix + 82, iy + 32, 38, 44, "#243646")
    c.rect("lit_night", ix + 84, iy + 34, 34, 40, "#FFD278", a=0.90)
    for bx_w in (ix + 94, ix + 101, ix + 108):
        c.rect("mid_architecture", bx_w, iy + 34, 1.1, 40, "#1E262E")
        c.rect("lit_night", bx_w, iy + 34, 1.1, 40, "#2E262A", a=0.85)
    # Hanging terracotta flower pots along indigo wall
    for hx_p in (ix + 68, ix + 128):
        c.rect("mid_architecture", hx_p - 4.0, iy + 52, 8.0, 6.2, "#C65E42", rx=1.0)
        c.ellipse("mid_architecture", hx_p, iy + 50, 6.0, 3.6, "#3C7046")
        c.ellipse("mid_architecture", hx_p - 2, iy + 48.5, 2.0, 1.8, "#E84E78")

    # ===== Mid-Left: Terracotta-Coral Adobe Wall Featuring Tasteful Oaxacan FOLK MURAL! =====
    mx, my, mw = 152.0, 112.0, 174.0
    c.poly("mid_architecture", [(mx + mw, my), (mx + mw + 10, my + 5), (mx + mw + 10, gy), (mx + mw, gy)], "#9C463A")
    c.rect("mid_architecture", mx, my, mw, gy - my, grad=lin_grad(mx, my, mx + mw, my, "#DF785C", "#BE5A44"))
    c.poly("mid_architecture", [(mx - 4, my + 4), (mx + 2, my - 14), (mx + mw + 4, my - 14), (mx + mw + 8, my + 4)], "#9E4432")
    for tx_t in range(int(mx - 2), int(mx + mw + 4), 10):
        c.ellipse("mid_architecture", tx_t + 5, my + 4, 5.2, 3.0, "#B85640")
    c.rect("mid_architecture", mx, my + 6, mw, 4.2, "#3E1E1E", a=0.35)
    # Sunlit cream mural panel framed softly on the adobe facade!
    c.rect("mid_architecture", mx + 22, my + 18, 128, 74, "#F8ECE0", rx=2.2)
    # Painted warm terracotta folk-art foothills across lower mural!
    c.path(
        "mid_architecture",
        f"M{_r(mx + 22)},{_r(my + 90)}Q{_r(mx + 56)},{_r(my + 66)},{_r(mx + 92)},{_r(my + 76)}"
        f"Q{_r(mx + 124)},{_r(my + 62)},{_r(mx + 150)},{_r(my + 78)}L{_r(mx + 150)},{_r(my + 92)}L{_r(mx + 22)},{_r(my + 92)}Z",
        fill="#D6684E",
        a=0.82,
    )
    # Folk-art sunburst rays + marigold core
    scx, scy = mx + 86, my + 48
    for ang_i in range(9):
        ox = (ang_i - 4) * 14.0
        c.poly("mid_architecture", [(scx, scy), (scx + ox - 5, my + 20), (scx + ox + 5, my + 20)], "#F4B438" if ang_i % 2 == 0 else "#EC8436", a=0.84)
    c.ellipse("mid_architecture", scx, scy, 15, 15, "#E8A22C")
    c.ellipse("mid_architecture", scx - 3.5, scy - 3.5, 6.5, 6.5, "#FFE282", a=0.72)
    # Bold anchored turquoise-teal agave rosette rising from bottom center of mural!
    agx, agy = mx + 62.0, my + 91.5
    for tx_a, ty_a, col in [
        (-28, -16, "#246B72"), (28, -16, "#246B72"),
        (-19, -27, "#2E848C"), (19, -27, "#2E848C"),
        (-9, -34, "#3A9EA4"), (9, -34, "#3A9EA4"),
        (0, -37, "#52B4B8"),
    ]:
        c.path(
            "mid_architecture",
            f"M{_r(agx - 4.0)},{_r(agy)}Q{_r(agx + tx_a * 0.55)},{_r(agy + ty_a * 0.72)},{_r(agx + tx_a)},{_r(agy + ty_a)}"
            f"Q{_r(agx + tx_a * 0.35)},{_r(agy + ty_a * 0.45)},{_r(agx + 4.0)},{_r(agy)}Z",
            fill=col,
        )
    # Painted magenta & teal hummingbird silhouette soaring right beside the sun!
    hx, hy = mx + 118, my + 42
    c.ellipse("mid_architecture", hx, hy, 8.5, 4.6, "#28848E")
    c.poly("mid_architecture", [(hx - 2, hy - 2), (hx - 12, hy - 14), (hx + 4, hy - 6)], "#D83C74")
    c.poly("mid_architecture", [(hx - 8, hy + 1), (hx - 18, hy + 7), (hx - 5, hy + 4)], "#245C78")
    c.beam("mid_architecture", hx + 8, hy - 1, hx + 18, hy - 5, 1.4, "#342828")
    # Small marigold blossom accents along bottom-right hill
    for p_i in range(4):
        c.ellipse("mid_architecture", mx + 104 + p_i * 11.5, my + 84, 3.8, 2.8, "#E44A72" if p_i % 2 == 0 else "#F4B438")
    # Brass colonial lantern mounted right beside the mural
    c.rect("mid_architecture", mx + 156, gy - 62, 6.2, 8.6, "#2B2626", rx=0.8)
    c.rect("lit_night", mx + 157.2, gy - 60, 3.8, 5.2, "#FFF2B8")
    c.glow_halo(mx + 159, gy - 57, 22, "#FFD680", "#EA8838", 0.54)


def _draw_artisan_right_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Mid-Right: Warm Mustard-Ochre Artisan Café =====
    sx, sy, sw = 634.0, 114.0, 168.0
    c.poly("mid_architecture", [(sx - 10, sy + 5), (sx, sy), (sx, gy), (sx - 10, gy)], "#B48636")
    c.rect("mid_architecture", sx, sy, sw, gy - sy, grad=lin_grad(sx, sy, sx + sw, sy, "#EFC668", "#C8963E"))
    c.poly("mid_architecture", [(sx - 6, sy + 4), (sx + 2, sy - 14), (sx + sw + 4, sy - 14), (sx + sw + 6, sy + 4)], "#B64E38")
    for tx_t in range(int(sx - 4), int(sx + sw + 2), 10):
        c.ellipse("mid_architecture", tx_t + 5, sy + 4, 5.2, 3.0, "#C85E44")
    c.rect("mid_architecture", sx, sy + 6, sw, 4.2, "#46301C", a=0.35)
    # Lush scalloped cascading bougainvillea over mustard roof corner
    for cx_l, cy_l, w_l, h_l, sd, col in [
        (sx + 26, sy - 2, 48, 22, 2, "#2A5638"),
        (sx + 10, sy + 12, 34, 20, 6, "#244A30"),
        (sx + 32, sy - 6, 24, 14, 10, "#C83E76"),
        (sx + 16, sy + 6, 22, 14, 14, "#E65890"),
        (sx + 40, sy + 4, 16, 12, 18, "#F27AA8"),
    ]:
        c.path("mid_architecture", _scallop_cloud_path(cx_l, cy_l, w_l, h_l, lobes=5, seed=sd), fill=col)
    # Striped teal-and-cream café awning & glowing arches
    c.scalloped_awning("mid_architecture", sx + 14, gy - 46, 140, 12, 10, "#2A7E84", "#FAF2E2", "#261E24")
    for ax in (sx + 24, sx + 96):
        c.arch_win("mid_architecture", ax, gy - 34, 52, 34, "#2E2626")
        c.arch_win("lit_night", ax + 2, gy - 32, 48, 32, "#FFD278", a=0.92)
        c.rect("lit_night", ax + 25.4, gy - 32, 1.2, 32, "#4C342A", a=0.82)
        c.rect("lit_night", ax + 25.4, gy - 32, 1.0, 8.5, "#3A2A24")
        c.poly("lit_night", [(ax + 22, gy - 21), (ax + 30, gy - 21), (ax + 28, gy - 24), (ax + 24, gy - 24)], "#8C422E")
    # Upper arched wrought-iron balcony & geranium box (preserved crisply at night!)
    for wx in (sx + 32, sx + 106):
        c.arch_win("mid_architecture", wx, sy + 20, 22, 28, "#344450")
        c.arch_win("lit_night", wx + 1.5, sy + 21.5, 19, 25, "#FFD47E", a=0.90)
        c.rect("lit_night", wx + 10.5, sy + 21.5, 1.0, 25, "#463628")
        c.rect("mid_architecture", wx - 3, sy + 44, 28, 2.0, "#2A2428")
        c.rect("lit_night", wx - 3, sy + 44, 28, 2.0, "#2A2428", a=0.88)
        c.rect("mid_architecture", wx, sy + 46, 22, 3.6, "#B85C42")
        c.ellipse("mid_architecture", wx + 11, sy + 44, 9.0, 2.6, "#3C6C44")
        c.ellipse("mid_architecture", wx + 7, sy + 43.2, 2.0, 1.6, "#E24E58")

    # ===== Far-Right: Deep Sage-Green Colonial Workshop =====
    rx, ry, rw = 802.0, 122.0, 148.0
    c.rect("mid_architecture", rx, ry, rw, gy - ry, grad=lin_grad(rx, ry, rx + rw, ry, "#56826C", "#3D6250"))
    c.poly("mid_architecture", [(rx - 4, ry + 4), (rx + 4, ry - 14), (rx + rw + 6, ry - 14), (rx + rw + 6, ry + 4)], "#A84C36")
    for tx_t in range(int(rx - 2), int(rx + rw + 2), 10):
        c.ellipse("mid_architecture", tx_t + 5, ry + 4, 5.2, 3.0, "#C05A42")
    c.rect("mid_architecture", rx + 26, gy - 58, 36, 58, "#52362A")
    c.rect("mid_architecture", rx + 82, ry + 26, 38, 42, "#2E3E44")
    c.rect("lit_night", rx + 84, ry + 28, 34, 38, "#FFD278", a=0.90)
    c.rect("lit_night", rx + 100.5, ry + 28, 1.2, 38, "#46382E")


def _draw_piedra_bola_cobbles_and_banners(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Rounded River-Stone PIEDRA BOLA Cobblestones (distinct from Santo Domingo flagstones!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#AEA49E", "#766E6E"))
    stone_palette = ["#C4B8AE", "#9D928E", "#B2A69E", "#8E8482", "#C9B6A2", "#A69B99"]
    for row in range(6):
        ry = gy + 4 + row * 14.0
        rx = -10.0 + ((row * 23) % 28)
        idx = row * 17
        while rx < PLACE_VB_W + 24:
            rw = 14.0 + ((idx * 13) % 10) + row * 1.4
            rh = 5.4 + ((idx * 7) % 3) * 0.6 + row * 0.4
            col = stone_palette[idx % len(stone_palette)]
            c.ellipse("ground_surface", rx + rw * 0.5, ry, rw * 0.52, rh, col, a=0.72)
            c.ellipse("ground_surface", rx + rw * 0.42, ry - rh * 0.25, rw * 0.28, rh * 0.32, "#F4EBE0", a=0.22)
            rx += rw + 2.4
            idx += 1

    # Cozy outdoor café table & terracotta parasol outside mustard café
    btx = 720.0
    c.ellipse("ground_surface", btx + 4, gy + 5, 16, 3.6, "#3A3034", a=0.22)
    c.rect("near_street", btx - 9, gy - 14, 18, 2.2, "#F2EAE0", rx=0.6)
    c.rect("near_street", btx - 1, gy - 12, 2.0, 12, "#2C282E")
    c.rect("near_street", btx - 5, gy - 1, 10, 2.0, "#2C282E")
    c.rect("near_street", btx - 0.8, gy - 34, 1.6, 20, "#46382E")
    c.path("near_street", f"M{_r(btx - 20)},{_r(gy - 28)}Q{_r(btx)},{_r(gy - 44)},{_r(btx + 20)},{_r(gy - 28)}Z", fill="#E05A44")

    # Terracotta potted plants flanking the mural & alley corners
    for px_p in (312.0, 646.0):
        c.poly("near_street", [(px_p - 10, gy - 12), (px_p + 10, gy - 12), (px_p + 7.2, gy + 1), (px_p - 7.2, gy + 1)], "#C46244")
        c.rect("near_street", px_p - 11.2, gy - 14.5, 22.4, 3.2, "#D87454", rx=0.8)
        c.ellipse("near_street", px_p, gy - 18, 9.5, 6.2, "#3C7046")
        c.ellipse("near_street", px_p - 3, gy - 20, 2.4, 2.0, "#E84E78")
        c.ellipse("near_street", px_p + 3.5, gy - 19.5, 2.2, 1.8, "#F2A834")

    # Overhead PAPEL PICADO framing San Matías rose window unobstructed!
    _papel_picado_garland(c, 326, 126, 376, 140, 424, 130, flags=5)
    _papel_picado_garland(c, 560, 128, 598, 140, 634, 124, flags=4)
    c.cable_quad("near_street", 326, 162, 480, 174, 634, 160, 0.9, "#362C30")
    for i in range(7):
        t = (i + 1) / 8.0
        mt = 1.0 - t
        fx_l = mt * mt * 326 + 2 * mt * t * 480 + t * t * 634
        fy_l = mt * mt * 162 + 2 * mt * t * 174 + t * t * 160 + 1.4
        c.ellipse("lit_night", fx_l, fy_l, 2.2, 2.4, "#FFF2BA")
        c.glow_halo(fx_l, fy_l, 12, "#FFD67E", "#EA8838", 0.54)


def build_jalatlaco() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="mx/oaxaca/jalatlaco",
        name="Jalatlaco",
        subtitle="San Matías · Muraled Alley · Oaxaca",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_san_matias(c)
    _draw_muraled_left_lane(c)
    _draw_artisan_right_lane(c)
    _draw_piedra_bola_cobbles_and_banners(c)
    return c.to_scene_dict()
