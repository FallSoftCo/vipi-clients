"""#175 India · Mumbai · Bandra — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Bandra-Worli Sea Link & Ranwar Village (shard-04):
  - Luminous Arabian Sea tangerine-magenta-indigo dusk sky with soaring gulls,
    layered glowing cumulus banks, crescent moon & 56 stars
  - Hero engineering icon: Soaring white inverted-Y cable-stayed BANDRA-WORLI
    SEA LINK bridge sweeping across Mahim Bay with delicate harp stay cables,
    tapered twin pylons, golden viaduct deck lights & shimmering sea reflections!
  - Flanking Ranwar Village heritage: Warm Portuguese-Goan pastel ochre, teal &
    coral-terracotta cottages with Mangalore clay-tile roofs, carved wooden
    balcão balconies, shuttered windows & cascading pink bougainvillea!
  - Iconic Bandra streetscape: Sculpted scarlet-blossoming GULMOHAR canopy tree,
    Chapel Road colorful botanical mural wall, Bandra Fort stone parapet edge,
    string-lit heritage café lamps & basalt seaside promenade pavers!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _gulmohar_tree(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float) -> None:
    tx = x + lean
    ty = base_y - h
    # Broad spreading dark-bark Royal Poinciana trunk & forked umbrella boughs
    c.path(
        layer,
        f"M{_r(x - 4.4)},{_r(base_y)}Q{_r(x + lean * 0.4 - 2.6)},{_r(base_y - h * 0.52)},{_r(tx - 2.0)},{_r(ty + 10)}"
        f"L{_r(tx + 2.0)},{_r(ty + 10)}Q{_r(x + lean * 0.4 + 2.6)},{_r(base_y - h * 0.52)},{_r(x + 4.4)},{_r(base_y)}Z",
        "#4E3A30",
    )
    for bx_o, by_o in [(-24, -6), (26, -8), (-12, -16), (14, -14)]:
        c.path(layer, f"M{_r(tx)},{_r(ty + 12)}L{_r(tx + bx_o)},{_r(ty + by_o)}L{_r(tx + bx_o + 2.0)},{_r(ty + by_o + 2.2)}L{_r(tx + 2)},{_r(ty + 14)}Z", "#3D2C24")
    # Layered umbrella-flat ferny green canopy polygons
    for ox, oy, rx, ry, col in [
        (-28, -4, 24, 9, "#265234"),
        (28, -6, 23, 8.5, "#2B5B38"),
        (-6, -18, 28, 10, "#386F42"),
        (10, -10, 22, 8.5, "#32663E"),
        (-16, 4, 18, 7, "#1E422A"),
        (18, 4, 18, 7, "#1E422A"),
    ]:
        cx_l, cy_l = tx + ox, ty + oy
        c.poly(
            layer,
            [
                (cx_l - rx, cy_l + 2),
                (cx_l - rx * 0.62, cy_l - ry * 0.72),
                (cx_l, cy_l - ry),
                (cx_l + rx * 0.58, cy_l - ry * 0.68),
                (cx_l + rx, cy_l + 1),
                (cx_l + rx * 0.5, cy_l + ry * 0.5),
                (cx_l - rx * 0.5, cy_l + ry * 0.5),
            ],
            col,
        )
    # Fiery crimson-orange Gulmohar blossom clusters crowning the umbrella canopy (independent Knuth scatter!)
    for bi in range(44):
        s1 = (bi + 1) * 73 + int(x) * 19
        s2 = (bi + 1) * 137 + int(x) * 31
        h1 = ((s1 * 2654435761) >> 14) & 0xFFFF
        h2 = ((s2 * 2246822519) >> 14) & 0xFFFF
        fx = tx - 44 + (h1 % 88)
        fy = ty - 28 + (h2 % 24)
        fcol = ["#DC3E2C", "#F06434", "#C82C26", "#F89238"][bi % 4]
        c.ellipse(layer, fx, fy, 3.6 + (bi % 2) * 1.2, 2.2, fcol, a=0.92)


def _portuguese_cottage(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, wall_a: str, wall_b: str, trim: str, shutter: str
) -> None:
    gy = c.ground_y
    # Vibrant Ranwar Village Bandra Portuguese-Goan cottage!
    c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, wall_a, wall_b))
    c.rect("mid_architecture", x - 2, gy - 12, w + 4, 12, "#6E5848")
    # Crisp white plaster corner quoins & floor band molding
    c.rect("mid_architecture", x, top_y + 18, 4.5, gy - top_y - 30, trim, a=0.80)
    c.rect("mid_architecture", x + w - 4.5, top_y + 18, 4.5, gy - top_y - 30, trim, a=0.80)
    c.rect("mid_architecture", x - 2, top_y + 52, w + 4, 3.0, trim)
    # Steep Mangalore clay-tile hip roof with warm weathered ridge
    c.poly(
        "mid_architecture",
        [(x - 12, top_y + 22), (x + 16, top_y - 12), (x + w - 16, top_y - 12), (x + w + 12, top_y + 22)],
        grad=lin_grad(x, top_y - 12, x, top_y + 22, "#B44B36", "#742B20"),
    )
    for rt in range(4):
        ins = 12 - rt * 5.8
        c.rect("mid_architecture", x + ins, top_y - 5 + rt * 6.8, w - ins * 2, 1.4, "#581F16", a=0.35)
    for ti in range(int((w + 16) // 9)):
        c.rect("mid_architecture", x - 6 + ti * 9, top_y + 19, 3.0, 4.2, "#8E3424" if ti % 2 else "#5A2018")
    c.rect("mid_architecture", x + 14, top_y - 14, w - 28, 3.0, "#D48862")
    # Upper arched French windows with wooden louvered shutters & balcão rail
    for wi in range(2):
        wx = x + 28 + wi * (w - 82)
        c.rect("mid_architecture", wx - 2.5, top_y + 27, 30, 26, trim, a=0.82)
        c.rect("mid_architecture", wx, top_y + 29, 25, 22, "#2A1F1E")
        c.rect("lit_night", wx + 2, top_y + 31, 21, 18, "#FFD478", a=0.80)
        c.rect("mid_architecture", wx + 11.7, top_y + 29, 1.6, 22, "#5E3C28")
        c.rect("lit_night", wx + 11.7, top_y + 29, 1.6, 22, "#4A2E1E", a=0.82)
        c.rect("mid_architecture", wx - 6.0, top_y + 30, 5.2, 20, shutter)
        c.rect("mid_architecture", wx + 25.8, top_y + 30, 5.2, 20, shutter)
        # Delicate wrought-iron Juliet balcony rail
        c.rect("mid_architecture", wx - 5, top_y + 49, 35, 1.8, "#2A2428")
        for bi_r in range(7):
            c.rect("mid_architecture", wx - 3 + bi_r * 5.2, top_y + 42, 1.1, 7.5, "#2A2428")
    # Lower arched doorway + cozy Chapel Road colorful botanical mural panel!
    dx = x + 26
    c.rect("mid_architecture", dx, gy - 42, 26, 30, "#2C1D18")
    c.path("mid_architecture", f"M{dx},{gy - 41}Q{dx + 13},{gy - 51},{dx + 26},{gy - 41}Z", "#2C1D18")
    c.rect("lit_night", dx + 3, gy - 39, 20, 25, "#FFD274", a=0.78)
    c.rect("mid_architecture", dx + 12.2, gy - 41, 1.6, 28, "#4E3022")
    c.rect("lit_night", dx + 12.2, gy - 41, 1.6, 28, "#4E3022", a=0.82)
    c.ellipse("lit_night", dx + 13, gy - 46, 2.4, 2.6, "#FFF4C2", a=0.94)
    c.glow_halo(dx + 13, gy - 46, 15, "#FFE290", "#E8862C", 0.34)
    # Authentic Chapel Road Bandra painted botanical lotus-and-sunburst street mural!
    mx_p = x + w - 78
    c.rect("mid_architecture", mx_p - 2, gy - 48, 60, 32, "#FAF4EA")
    c.rect("mid_architecture", mx_p, gy - 46, 56, 28, "#1B5E6C")
    # Warm ochre sunburst dome & radial sun rays
    c.path("mid_architecture", f"M{mx_p + 12},{gy - 18}Q{mx_p + 28},{gy - 44},{mx_p + 44},{gy - 18}Z", "#F2A836", a=0.88)
    for ri_m in range(5):
        ang = -0.9 + ri_m * 0.45
        import math
        c.poly(
            "mid_architecture",
            [(mx_p + 28, gy - 20), (mx_p + 28 + math.sin(ang) * 24 - 1.5, gy - 20 - math.cos(ang) * 22), (mx_p + 28 + math.sin(ang) * 24 + 1.5, gy - 20 - math.cos(ang) * 22)],
            "#F8D86A",
            a=0.52,
        )
    # Layered painted pink-coral Bandra lotus petals in foreground of mural
    for dx_l, dy_l, lcol in [(-10, -10, "#C83E62"), (10, -10, "#C83E62"), (-5, -14, "#E86482"), (5, -14, "#E86482"), (0, -17, "#F8B4C2")]:
        c.poly("mid_architecture", [(mx_p + 28, gy - 18), (mx_p + 28 + dx_l - 4, gy - 18 + dy_l), (mx_p + 28 + dx_l + 4, gy - 18 + dy_l)], lcol, a=0.92)
    c.rect("mid_architecture", mx_p, gy - 20, 56, 2.5, "#1E4232")
    # Delicate painted hanging terracotta wall sconce & planter beneath window
    for px_c in (x + 26, x + w - 42):
        c.rect("mid_architecture", px_c - 4.0, top_y + 52, 8.0, 5.2, "#B45638")
        c.ellipse("mid_architecture", px_c, top_y + 50, 6.2, 3.0, "#2C643A")
        c.ellipse("mid_architecture", px_c + 1.5, top_y + 49, 1.8, 1.5, "#E0446C")
    # Upper-floor horizontal wooden sill brackets & extra white cornice band
    c.rect("mid_architecture", x - 2, top_y + 22, w + 4, 2.4, trim, a=0.65)
    # Cascading magenta bougainvillea tumbling across roof eave corner
    bx_v = x + w - 16
    c.ellipse("mid_architecture", bx_v, top_y + 24, 14, 7.5, "#285836")
    for bi_v in range(10):
        h1 = ((bi_v * 2654435761 + int(x)) >> 14) & 0xFFFF
        h2 = (((bi_v + 17) * 2246822519 + int(x)) >> 14) & 0xFFFF
        c.ellipse("mid_architecture", bx_v - 11 + (h1 % 22), top_y + 18 + (h2 % 14), 2.3, 1.9, "#DC3E6C" if bi_v % 2 else "#F47B96")


def _sea_link_bridge(c: PlaceSceneCanvas) -> None:
    # Hero engineering icon: soaring white cable-stayed BANDRA-WORLI SEA LINK!
    deck_y = 166.0
    # Continuous sweeping concrete sea-link viaduct deck across Mahim Bay
    c.rect("mid_landmark", 164, deck_y, 646, 5.2, "#E8E2DA")
    c.rect("mid_landmark", 164, deck_y + 5.2, 646, 2.2, "#7C7880")
    # Support piers marching into the Arabian Sea + subtle waterline foam
    for px_p in range(184, 800, 38):
        c.rect("mid_landmark", px_p - 2.6, deck_y + 7.2, 5.2, 22.0, "#9E9896")
        c.rect("mid_landmark", px_p - 4.0, 190, 8.0, 1.6, "#D8EEF2", a=0.55)
    # Twin iconic towering white inverted-Y diamond pylons!
    for py_x, py_h in [(378.0, 118.0), (582.0, 102.0)]:
        top_y = deck_y - py_h
        # Sculpted splayed A-frame legs rising smoothly above deck
        c.poly("mid_landmark", [(py_x - 24, deck_y + 18), (py_x - 16, deck_y + 18), (py_x - 2.5, top_y), (py_x - 7, top_y)], "#F4EEE6")
        c.poly("mid_landmark", [(py_x + 16, deck_y + 18), (py_x + 24, deck_y + 18), (py_x + 7, top_y), (py_x + 2.5, top_y)], "#DCD4CE")
        # Horizontal tie cross-beams connecting pylon legs
        c.rect("mid_landmark", py_x - 12, deck_y - py_h * 0.36, 24, 3.2, "#ECE6DE")
        c.rect("mid_landmark", py_x - 6, deck_y - py_h * 0.72, 12, 2.8, "#ECE6DE")
        # Crisp glowing amber/cool-white aviation warning beacon atop each pylon!
        c.ellipse("lit_night", py_x, top_y - 2.0, 2.2, 2.2, "#FF6E58", a=0.95)
        c.glow_halo(py_x, top_y - 2.0, 11, "#FF9A80", "#E84838", 0.34)
        # Signature radiating delicate harp stay-cables fanning left & right!
        for ci in range(1, 10):
            ay = top_y + ci * (py_h * 0.08)
            dx = 16 + ci * 13.5
            for sgn in (-1, 1):
                c.poly(
                    "mid_landmark",
                    [(py_x + sgn * 3.0, ay), (py_x + sgn * 3.0, ay + 1.0), (py_x + sgn * dx + 0.9, deck_y), (py_x + sgn * dx - 0.9, deck_y)],
                    "#F8F2EC",
                    a=0.68,
                )
        # Soft uplight illuminating white pylon shaft at Blue Hour
        c.glow_halo(py_x, deck_y - py_h * 0.4, 38, "#FFF0D2", "#F2AE64", 0.16)
    # Warm shimmering golden stream of car-deck lamps running across entire Sea Link!
    for li in range(38):
        lx = 178 + li * 16.6
        c.ellipse("lit_night", lx, deck_y + 1.2, 1.5, 1.5, "#FFE8A4", a=0.88)
        c.rect("lit_night", lx - 0.8, 186, 1.6, 20, "#FFD880", a=0.18)


def _draw_sky_and_bay(c: PlaceSceneCanvas) -> None:
    # Luminous Arabian Sea dusk sky behind the white cable-stayed Sea Link
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A2352", "#F89A5A", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#BE5272", "#FFE2A2", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 122, 148, 148, grad=rad_grad(480, 122, 148, "#FFF6D8", "#F28656", 0.40, 0.0))
    c.ellipse("sky_haze", 480, 122, 26, 26, grad=rad_grad(480, 122, 26, "#FFFDE8", "#FFD076", 0.94, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8D8BE", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#F0B6C8", 0.26)
    c.cumulus_bank(262, 52, 166, 13, "#603C6E", "#C66E86", "#FFE4B2", a=0.40, seed=47)
    c.cumulus_bank(712, 48, 170, 13, "#543666", "#B8647C", "#FCD6A4", a=0.40, seed=91)
    for bx, by, sc in [(312, 68, 0.94), (334, 62, 0.78), (642, 64, 0.90), (664, 70, 0.74)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#382644", a=0.66)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant Worli headland & hazy high-rises across Mahim Bay
    c.path("far_horizon", "M0,180L0,152L180,148L320,162L620,164L780,146L960,152L960,180Z", "#5C5470", a=0.72)
    for tx_w, tw_w, th_w in [(662, 18, 42), (684, 22, 54), (708, 16, 38), (726, 20, 48)]:
        c.rect("far_horizon", tx_w, 178 - th_w, tw_w, th_w, "#4A4462", a=0.82)
        for wr in range(2, int(th_w // 10)):
            c.rect("lit_night", tx_w + 4, 178 - wr * 9.5, tw_w - 8, 2.0, "#FFD880", a=0.52)
    # Matching western distant shoreline headland glow & low skyline silhouette
    for tx_w, tw_w, th_w in [(226, 20, 38), (248, 18, 46), (268, 22, 34)]:
        c.rect("far_horizon", tx_w, 178 - th_w, tw_w, th_w, "#4E4664", a=0.78)
        for wr in range(2, int(th_w // 10)):
            c.rect("lit_night", tx_w + 4, 178 - wr * 9.5, tw_w - 8, 2.0, "#FFD880", a=0.46)

    # Glassy shimmering Mahim Bay / Arabian Sea water
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#1C5C7C", "#0C2B42"))
    for si in range(28):
        sy_r = 181 + si * 1.85
        spread = 28 + si * 3.0
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.55 + (si % 3) * 0.22)
        c.rect("mid_water", 480 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#FFE6AC" if si % 2 == 0 else "#F4AA72", a=0.44 - si * 0.008)
    for gi in range(230):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 97) * 2246822519) >> 14) & 0xFFFF
        c.rect("mid_water", 10 + (hx % 940), 182 + (hy % 46), 12 + (gi % 4) * 6, 1.1, "#CCF0F8" if gi % 2 else "#FFE2A2", a=0.36)
    c.path("mid_water", "M0,224Q220,218,480,226T960,222L960,234L0,234Z", "#D8EEF2", a=0.60)

    # Soaring white cable-stayed BANDRA-WORLI SEA LINK!
    _sea_link_bridge(c)


def _draw_ranwar_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Low weathered Bandra Fort basalt stone sea-wall parapet
    c.rect("mid_architecture", 0, gy - 15, PLACE_VB_W, 15, "#6E6660")
    c.rect("mid_architecture", 0, gy - 18, PLACE_VB_W, 3.6, "#9C9288")
    for pi in range(36):
        c.rect("mid_architecture", 8 + pi * 26.5, gy - 13, 18, 9, "#544E4A", a=0.62)

    # Vibrant Ranwar Village Portuguese-heritage pastel cottages flanking bay!
    _portuguese_cottage(c, 8, 198, 126, "#F2C66E", "#C89A46", "#FAF4EA", "#1D6A62")
    _portuguese_cottage(c, 754, 198, 126, "#88C0BA", "#5B928C", "#FAF4EA", "#B44434")

    # Iconic scarlet-blossoming Gulmohar trees framing Bandstand promenade!
    _gulmohar_tree(c, "near_street", 232, gy - 2, 92, 12)
    _gulmohar_tree(c, "near_street", 726, gy - 2, 96, -12)

    # Warm vintage Bandstand café string-lit streetlamps + subtle festoon bulbs!
    for lx_p in (296, 424, 536, 664):
        c.rect("near_street", lx_p - 1.8, gy - 46, 3.6, 46, "#34363C")
        c.rect("near_street", lx_p - 4.8, gy - 6, 9.6, 6, "#50525A")
        c.ellipse("lit_night", lx_p, gy - 48.5, 2.8, 3.4, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 48.5, 16, "#FFE290", "#E8862C", 0.34)
    for x0_f, x1_f in [(296, 424), (536, 664)]:
        c.path("near_street", f"M{x0_f},{gy - 46}Q{(x0_f + x1_f) * 0.5},{gy - 34},{x1_f},{gy - 46}", "#2A2428", a=0.52)
        for bi_f in range(6):
            t = (bi_f + 1) / 7.0
            fx_s = x0_f + (x1_f - x0_f) * t
            fy_s = gy - 46 + 12 * 4.0 * t * (1.0 - t)
            c.ellipse("lit_night", fx_s, fy_s + 1.4, 1.7, 1.9, "#FFF4C2", a=0.88)
            c.glow_halo(fx_s, fy_s + 1.4, 6.5, "#FFE290", "#E89830", 0.22)
    # Lush terracotta bougainvillea & fern planters flanking Bandstand benches
    for px_b in (330, 402, 558, 634):
        c.rect("near_street", px_b - 6.0, gy - 10, 12.0, 10, "#B45638")
        c.rect("near_street", px_b - 7.0, gy - 12, 14.0, 2.4, "#8E4028")
        c.ellipse("near_street", px_b, gy - 16, 8.8, 5.6, "#285836")
        for bi_b in range(5):
            c.ellipse("near_street", px_b - 5 + bi_b * 2.5, gy - 17 + (bi_b % 2) * 2.5, 1.9, 1.6, "#E0446C" if bi_b % 2 else "#F47E96")
    # Cozy timber seaside benches facing the Bandra-Worli Sea Link!
    for bx_b in (352, 588):
        c.rect("near_street", bx_b, gy - 11, 34, 3.0, "#7C5234")
        c.rect("near_street", bx_b, gy - 16, 34, 2.6, "#664228")
        c.rect("near_street", bx_b + 3, gy - 11, 2.4, 11, "#2E3034")
        c.rect("near_street", bx_b + 28.6, gy - 11, 2.4, 11, "#2E3034")

    # Weathered warm basalt-and-sandstone Bandstand promenade flagstones foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8E847A", "#5A524C"))
    row_ys = [gy, gy + 14, gy + 31, gy + 51, gy + 74, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 15 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#9C9186", "#8A8076", "#A4988C", "#7C746C", "#948A7E"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.3, y0 + 1.1), (sx0 + step - 1.3, y0 + 1.1), (sx0 + step + 2.0, y1 - 1.1), (sx0 - 1.4, y1 - 1.1)],
                tone,
                a=0.80,
            )
    # Fine coastal basalt flecks & naturally scattered scarlet Gulmohar petals (zero diagonal banding!)
    for gi in range(740):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 211) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFE4D6" if gi % 2 else "#383230", a=0.28)
    for pi_f in range(36):
        s1 = (pi_f + 7) * 97 + (0 if pi_f % 2 == 0 else 313)
        s2 = (pi_f + 13) * 193 + (0 if pi_f % 2 == 0 else 541)
        hx = ((s1 * 2654435761) >> 14) & 0xFFFF
        hy = ((s2 * 2246822519) >> 14) & 0xFFFF
        px_p = 176 + (hx % 134) if pi_f % 2 == 0 else 650 + (hx % 134)
        c.ellipse("ground_surface", px_p, gy + 4 + (hy % 34), 2.2, 1.2, "#E44A34" if pi_f % 3 else "#F27438", a=0.72)
    for lx_p in (106, 296, 424, 536, 664, 854):
        c.ellipse("ground_surface", lx_p, gy + 18, 44, 10, grad=rad_grad(lx_p, gy + 18, 44, "#F6C06C", "#5A524C", 0.24, 0.0))


def build_bandra() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "in/mumbai/bandra",
        "Bandra",
        "Bandra-Worli Sea Link · Ranwar Cottages · Gulmohar · Bandstand",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_bay(c)
    _draw_ranwar_and_promenade(c)
    return c.to_scene_dict()
