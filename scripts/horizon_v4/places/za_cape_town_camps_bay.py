"""#164 South Africa · Cape Town · Camps Bay — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Twelve Apostles, Palm Promenade & Atlantic Surf (shard-04):
  - Electric South Atlantic coral-rose-gold sunset sky reflecting molten bronze
    across foaming ocean swells, soaring Cape gulls, cumulus & 44 stars
  - Hero geology: Iconic jagged granite buttresses of THE TWELVE APOSTLES rising
    dramatically sheer behind Camps Bay in sunlit rose-slate & cool indigo ridges!
  - Sweeping crescent Atlantic beach with curling white seafoam surf lines,
    smooth pale granite Cape boulders, shimmering tidal rock pool & striped
    vintage teal/coral/white beach umbrellas!
  - Iconic Victoria Road palm-lined sunset promenade with lush Canary Island
    date palms, breezy white modernist coastal café pavilion with glowing
    string bulbs, timber beach boardwalk & sun-warmed white powder quartz sand!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _palm_tree(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(layer, f"M{x - 3.6},{base_y}Q{x + lean * 0.4 - 2.2},{base_y - h * 0.55},{tx - 1.8},{ty}L{tx + 1.8},{ty}Q{x + lean * 0.4 + 2.2},{base_y - h * 0.55},{x + 3.6},{base_y}Z", "#6E523C")
    for fi in range(7):
        c.rect(layer, x + lean * (fi / 7.0) - 2.8, base_y - (fi + 1) * (h / 8.0), 5.6, 1.4, "#4A3424", a=0.55)
    for dx, dy, cx_off, cy_off, col in [
        (-32, 12, -18, -14, "#2A583E"), (-24, -14, -14, -22, "#427850"),
        (-4, -24, -2, -28, "#5C8E58"), (20, -18, 14, -24, "#427850"),
        (32, 10, 18, -14, "#28543C"), (18, 22, 14, -2, "#1C402E"),
        (-18, 22, -12, -2, "#1C402E"),
    ]:
        c.path(layer, f"M{tx},{ty}Q{tx + cx_off},{ty + cy_off},{tx + dx},{ty + dy}Q{tx + cx_off * 0.6},{ty + cy_off * 0.3},{tx},{ty + 2.0}Z", col)


def _umbrella(c: PlaceSceneCanvas, x: float, base_y: float, col: str, tilt: float = 0.0) -> None:
    tx = x + tilt
    c.poly("near_street", [(x - 1.0, base_y), (tx - 1.0, base_y - 24), (tx + 1.0, base_y - 24), (x + 1.0, base_y)], "#5E4634")
    c.path("near_street", f"M{tx - 22},{base_y - 20}Q{tx},{base_y - 36},{tx + 22},{base_y - 20}Z", col)
    c.path("near_street", f"M{tx - 10},{base_y - 20}Q{tx},{base_y - 36},{tx + 10},{base_y - 20}Z", "#FAF6EE", a=0.90)
    c.ellipse("near_street", tx, base_y - 30.5, 1.8, 1.8, "#FAF6EE")


def _draw_sky_and_apostles(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1B2858", "#FA9C6A", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, 154, grad=lin_grad(0, 42, 0, 196, "#C45C78", "#FFE6B4", 0.0, 0.48))
    c.ellipse("sky_haze", 480, 132, 310, 120, grad=rad_grad(480, 132, 310, "#FFF8DC", "#EA7652", 0.56, 0.0))
    c.ellipse("sky_haze", 480, 132, 26, 26, grad=rad_grad(480, 132, 26, "#FFFCE8", "#FFD078", 0.90, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C8", 0.26)
    c.cumulus_bank(296, 46, 156, 13, "#644272", "#CC7288", "#FFE4B2", a=0.38, seed=43)
    c.cumulus_bank(684, 42, 166, 14, "#543868", "#BC667C", "#FCD6A4", a=0.38, seed=77)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for bx_s, by_s, sc in [(342, 62, 1.0), (362, 56, 0.82), (618, 60, 0.90), (640, 68, 0.78)]:
        c.path("sky_haze", f"M{bx_s - 6 * sc},{by_s}Q{bx_s - 2 * sc},{by_s - 4 * sc},{bx_s},{by_s - 1 * sc}Q{bx_s + 2 * sc},{by_s - 4 * sc},{bx_s + 6 * sc},{by_s}Q{bx_s + 2 * sc},{by_s - 1.5 * sc},{bx_s},{by_s + 1 * sc}Q{bx_s - 2 * sc},{by_s - 1.5 * sc},{bx_s - 6 * sc},{by_s}Z", "#2E2634", a=0.70)
    for i in range(88):
        sx = 16 + ((i * 233 + (i % 7) * 39 + (i // 8) * 19 + 15) % 928)
        sy = 4 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 58)
        r = 1.4 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA" if i % 3 else "#DCE8FF", a=0.88 if i % 2 else 0.50)

    # HERO GEOLOGY: Connected monolithic ridge of THE TWELVE APOSTLES!
    # Continuous jagged ridge silhouette framing the molten Atlantic sunset gap!
    c.path(
        "far_horizon",
        "M0,186L0,130L64,122L122,78L162,74L204,108L236,64L290,62L338,104L368,72L414,76L442,158"
        "L520,156L554,70L602,68L632,102L668,56L722,58L756,104L796,68L852,72L894,116L960,86L960,186Z",
        grad=lin_grad(0, 56, 0, 186, "#7A6A82", "#3E425C"),
    )
    # Sunlit rose-alpenglow left granite buttress facets & deep shadowed vertical couloirs!
    for gx_b, top_b, gw_b, is_sun in [
        (114, 78, 32, True), (232, 64, 38, True), (362, 72, 32, True),
        (548, 70, 34, True), (664, 56, 38, True), (792, 68, 34, True),
        (188, 108, 22, False), (324, 104, 24, False), (620, 102, 22, False), (744, 104, 24, False),
    ]:
        c.poly(
            "far_horizon",
            [(gx_b - 6, 184), (gx_b + 2, top_b), (gx_b + gw_b, top_b + 8), (gx_b + gw_b + 10, 184)],
            "#E0A494" if is_sun else "#2C2E46",
            a=0.38 if is_sun else 0.44,
        )
    # Fine horizontal sandstone cliff bedding ledges across the connected Apostles massif
    for fi in range(180):
        hx_f = ((fi * 2654435761) >> 14) & 0xFFFF
        hy_f = (((fi + 71) * 2246822519) >> 14) & 0xFFFF
        fx_m = 10 + (hx_f % 940)
        fy_m = 66 + (hy_f % 108)
        if 426 < fx_m < 534 and fy_m < 158:
            continue
        c.rect("far_horizon", fx_m, fy_m, 10.0 + (fi % 3) * 3.0, 1.7, "#F2C6B8" if fi % 2 else "#30324A", a=0.28)
    # Lush dark-green fynbos coastal slope apron grounding the Twelve Apostles above beach
    c.path("mid_landmark", "M0,178Q220,162,480,172Q740,160,960,176L960,186L0,186Z", "#385240")
    for fx_s in range(12, 954, 18):
        c.ellipse("mid_landmark", fx_s, 174 + (fx_s % 5), 11.0, 5.2, "#46644A" if fx_s % 2 else "#2B4434", a=0.72)

    # Shimmering Atlantic Ocean swells with foaming surf lines!
    c.rect("mid_water", 0, 182, PLACE_VB_W, 50, grad=lin_grad(0, 182, 0, 232, "#1A6B88", "#0E3C54"))
    c.poly("mid_water", [(454, 183), (506, 183), (534, 230), (426, 230)], "#FFD89C", a=0.22)
    for gi in range(216):
        gx_w = 10 + ((gi * 53 + (gi // 7) * 19) % 940)
        gy_w = 185 + ((gi * 7) % 42)
        c.rect("mid_water", gx_w, gy_w, 14 + (gi % 4) * 6, 1.2, "#CCF0F8" if gi % 2 else "#FFE2A2", a=0.38)
    # Distant white windsurfer sail catching golden sunset breeze across the bay!
    for wsx, wcol in [(434, "#FAF6EE"), (528, "#F8D86A")]:
        c.rect("near_street", wsx - 7, 198.5, 14, 2.0, "#FAF6EE", rx=1.0)
        c.path("near_street", f"M{wsx - 2},198L{wsx + 1},182L{wsx + 7},196Z", wcol, a=0.92)
    # Curling white Atlantic surf foam ribbon sweeping along Camps Bay shore!
    c.path("near_street", "M0,218Q160,210,320,217T640,214T960,218L960,224T640,220T320,224Q160,217,0,224Z", "#FAF8F2", a=0.84)
    c.path("near_street", "M0,225Q200,218,420,226T840,222L960,226L960,234L0,234Z", "#E2F2F8", a=0.58)


def _coastal_cafe_pavilion(c: PlaceSceneCanvas, x: float, w: float, top_y: float, awc: str) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, "#FAF6EE", "#D4CCC0"))
    # Sleek cantilevered modernist white coastal roof overhang
    c.rect("mid_architecture", x - 6, top_y - 4.0, w + 12, 6.2, "#FFFFFF")
    c.rect("mid_architecture", x - 6, top_y + 2.0, w + 12, 2.0, "#7C7E84", a=0.45)
    # Warm timber vertical slatted accent siding on upper pavilion
    for ti in range(int(w // 12)):
        c.rect("mid_architecture", x + 6 + ti * 12, top_y + 8, 2.2, 34, "#A67C52", a=0.52)
    # Panoramic glowing oceanfront glass windows
    for wx in (x + 16, x + w - 58):
        c.rect("mid_architecture", wx, top_y + 12, 42, 28, "#28404E", rx=1.4)
        c.rect("lit_night", wx + 1.5, top_y + 13.5, 39, 25, "#FFE29C", a=0.82, rx=1.0)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, wx + 20.4, top_y + 12, 1.2, 28, "#FAF6EE")
    c.scalloped_awning("mid_architecture", x + 4, gy - 60, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 47, w - 16, 47, "#26282E")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 30, "#FFD888", a=0.84)
    # Warm glowing terrace festoon bulbs tucked beneath overhang
    for bi in range(4):
        bx_b = x + 22 + bi * ((w - 44) / 3.0)
        c.ellipse("lit_night", bx_b, gy - 42, 2.6, 2.6, "#FFF4C4", a=0.90)
        c.glow_halo(bx_b, gy - 42, 9, "#FFE498", "#F2A838", 0.30)


def _draw_beach_promenade_and_sand(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _coastal_cafe_pavilion(c, 6, 174, 124, "#1C7A82")
    _coastal_cafe_pavilion(c, 780, 174, 124, "#D65A42")

    # Iconic Victoria Road Canary Island Date Palms framing Camps Bay sunset!
    _palm_tree(c, "near_street", 214, gy - 2, 118, 14)
    _palm_tree(c, "near_street", 282, gy - 2, 94, -10)
    _palm_tree(c, "near_street", 678, gy - 2, 98, 12)
    _palm_tree(c, "near_street", 746, gy - 2, 120, -14)

    # Smooth sculpted pale Cape granite beach boulders & turquoise tidal pool!
    c.ellipse("near_street", 480, gy - 4.0, 56, 7.5, "#1E7C8E", a=0.84)
    c.ellipse("near_street", 480, gy - 4.0, 48, 5.2, "#46B8C8", a=0.68)
    for bx_r, rx_r, ry_r, col_r in [
        (418, 22, 11, "#9E9892"), (436, 12, 7, "#B8B2AA"),
        (526, 24, 12, "#928C86"), (548, 14, 8, "#ABA69E"),
    ]:
        c.path("near_street", f"M{bx_r - rx_r},{gy}Q{bx_r - rx_r * 0.6},{gy - ry_r * 1.4},{bx_r},{gy - ry_r}Q{bx_r + rx_r * 0.8},{gy - ry_r * 1.2},{bx_r + rx_r},{gy}Z", col_r)
        c.ellipse("near_street", bx_r - rx_r * 0.25, gy - ry_r * 0.65, rx_r * 0.35, ry_r * 0.24, "#ECE8E2", a=0.45)

    # Striped vintage beach umbrellas, bright towels & standing surfboards!
    _umbrella(c, 336, gy - 2, "#1C7A82", -3.0)
    _umbrella(c, 378, gy - 2, "#E45A48", 2.5)
    _umbrella(c, 588, gy - 2, "#E8A632", -2.5)
    _umbrella(c, 632, gy - 2, "#1E5888", 3.0)
    for tx_t, tcol in [(336, "#F4BA34"), (378, "#2BA6A6"), (588, "#E85C52"), (632, "#F6EFE2")]:
        c.rect("ground_surface", tx_t - 12, gy + 1.5, 24, 3.6, tcol, rx=1.2, a=0.88)
        c.rect("ground_surface", tx_t - 10, gy + 2.5, 20, 1.2, "#FFFFFF", a=0.52)
    # Colorful surfboards planted vertically in the white quartz sand near palms!
    for sbx, scol, tilt in [(248, "#F26444", -3.0), (260, "#24A8B2", 2.5), (702, "#F6C236", -2.5), (714, "#E8507E", 3.0)]:
        c.path("near_street", f"M{sbx - 3.6},{gy}Q{sbx - 4.4 + tilt * 0.5},{gy - 18},{sbx + tilt},{gy - 30}Q{sbx + 4.4 + tilt * 0.5},{gy - 18},{sbx + 3.6},{gy}Z", scol)
        c.rect("near_street", sbx - 0.5 + tilt * 0.3, gy - 26, 1.0, 24, "#FAF6EE", a=0.72)
    # Subtle gleaming turquoise tidal-pool shimmer ripples
    for ri_p in range(16):
        c.rect("near_street", 436 + ((ri_p * 23) % 86), gy - 6.0 + (ri_p % 3) * 1.6, 8.0, 1.0, "#D4FAFF", a=0.70)

    # Coastal fynbos dune-grass tufts flanking left & right beach pavilions
    for dx_g in (188, 200, 298, 662, 760, 772):
        for bl in range(5):
            dx = (bl - 2) * 2.6
            c.poly("near_street", [(dx_g, gy), (dx_g + dx, gy - 11 - (bl % 2) * 4), (dx_g + dx + 1.1, gy - 10 - (bl % 2) * 4), (dx_g + 1.2, gy)], "#56744E" if bl % 2 else "#849E62", a=0.82)
    # Soft white Camps Bay powder quartz sand foreground (zero brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#F0E6D2", "#C4B498"))
    for ri in range(14):
        ry_d = gy + 5 + ri * 5.8
        amp = 2.0 + (ri % 3) * 0.9
        phase = (ri * 61) % 140
        c.path(
            "ground_surface",
            f"M-10,{_r(ry_d)}Q{_r(160 + phase * 0.4)},{_r(ry_d - amp)},{_r(360 + phase * 0.2)},{_r(ry_d + amp * 0.6)}"
            f"T{_r(720)},{_r(ry_d - amp * 0.5)}T970,{_r(ry_d + amp * 0.4)}"
            f"L970,{_r(ry_d + 2.0)}T{_r(720)},{_r(ry_d - amp * 0.5 + 2.0)}"
            f"T{_r(360 + phase * 0.2)},{_r(ry_d + amp * 0.6 + 2.0)}Q{_r(160 + phase * 0.4)},{_r(ry_d - amp + 2.0)},-10,{_r(ry_d + 2.0)}Z",
            "#FFFBF0" if ri % 2 == 0 else "#B8A688",
            a=0.22,
        )
    # Fine shimmering white quartz sand grains & scattered pale seashells
    for gi in range(860):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 173) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#FFFFFF" if gi % 2 else "#96866C", a=0.26)
    for si in range(28):
        hx = ((si * 3266489917) >> 14) & 0xFFFF
        hy = (((si + 31) * 668265263) >> 14) & 0xFFFF
        c.ellipse("ground_surface", 24 + (hx % 912), gy + 8 + (hy % 72), 2.6, 1.5, "#F2C6B8" if si % 2 else "#DCE8EC", a=0.68)


def build_camps_bay() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "za/cape_town/camps_bay",
        "Camps Bay",
        "Twelve Apostles · Atlantic Surf · Tidal Pool · Palm Promenade",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_apostles(c)
    _draw_beach_promenade_and_sand(c)
    return c.to_scene_dict()
