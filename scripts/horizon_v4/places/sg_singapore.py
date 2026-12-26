"""#204 Singapore — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Marina Bay Sands & Gardens by the Bay:
  - Equatorial twilight sky shifting deep cerulean-indigo -> orchid-plum ->
    warm apricot Marina Bay glow with cirrus, cumulus & Random(20402) stars
  - Centerpiece MARINA BAY SANDS:
      • Three curved glass curtain-wall towers leaning gracefully into twin
        slender silhouettes with sunlit cyan west planes & warm interior grids
      • Iconic cantilevered SkyPark infinity-pool boat deck crowned with
        tiny skyline palm silhouettes & soft aqua horizon rim
  - Flanking Singapore icons:
      • Left: Glowing Supertree Grove funnels with terracotta-magenta lattice
        ribs, botanical canopy foliage & elevated OCBC Skyway ribbon bridge
      • Right: Sculpted white ArtScience Museum lotus petals rising above the
        bay beside a distant spoked Singapore Flyer wheel silhouette
  - Marina Bay sapphire water with colorful reflected light ribbons, a
    cruising wooden bumboat & pale granite/teak esplanade promenade
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_supertree(
    c: PlaceSceneCanvas, cx: float, base_y: float, h: float, crown_w: float, accent: str, glow: str
) -> None:
    top_y = base_y - h
    hw = crown_w * 0.5
    # Flaring funnel concrete core + lush vertical botanical sleeve
    c.path(
        "mid_architecture",
        f"M{_r(cx - 10)},{_r(base_y)}C{_r(cx - 8)},{_r(base_y - h * 0.56)},{_r(cx - hw * 0.52)},{_r(top_y + 22)},{_r(cx - hw)},{_r(top_y)}L{_r(cx + hw)},{_r(top_y)}C{_r(cx + hw * 0.52)},{_r(top_y + 22)},{_r(cx + 8)},{_r(base_y - h * 0.56)},{_r(cx + 10)},{_r(base_y)}Z",
        "#29584B",
    )
    # Sunlit left botanical highlight edge
    c.path(
        "mid_architecture",
        f"M{_r(cx - 9)},{_r(base_y)}C{_r(cx - 7)},{_r(base_y - h * 0.56)},{_r(cx - hw * 0.48)},{_r(top_y + 22)},{_r(cx - hw)},{_r(top_y)}L{_r(cx - hw * 0.35)},{_r(top_y)}C{_r(cx - hw * 0.22)},{_r(top_y + 24)},{_r(cx - 2)},{_r(base_y - h * 0.56)},{_r(cx - 2)},{_r(base_y)}Z",
        "#3D7E62",
        a=0.72,
    )
    # Iconic magenta-terracotta flared steel exoskeletal ribs fanning upward!
    for ri in (-1.0, -0.62, -0.25, 0.25, 0.62, 1.0):
        bx = cx + ri * 7.5
        tx = cx + ri * hw * 0.96
        mx = cx + ri * hw * 0.34
        my = top_y + h * 0.36
        c.path(
            "mid_architecture",
            f"M{_r(bx - 1.0)},{_r(base_y)}Q{_r(mx - 1.0)},{_r(my)},{_r(tx - 1.1)},{_r(top_y)}L{_r(tx + 1.1)},{_r(top_y)}Q{_r(mx + 1.0)},{_r(my)},{_r(bx + 1.0)},{_r(base_y)}Z",
            accent,
            a=0.88,
        )
        # Subtle glowing rib edge on Blue Hour
        c.path(
            "lit_night",
            f"M{_r(bx - 0.6)},{_r(base_y - 6)}Q{_r(mx - 0.6)},{_r(my)},{_r(tx - 0.7)},{_r(top_y + 2)}L{_r(tx + 0.7)},{_r(top_y + 2)}Q{_r(mx + 0.6)},{_r(my)},{_r(bx + 0.6)},{_r(base_y - 6)}Z",
            glow,
            a=0.72,
        )
    # Horizontal canopy crown ring, lush botanical rings & scalloped rim foliage
    for ring_t, ring_w in [(0.24, hw * 0.24), (0.42, hw * 0.34), (0.60, hw * 0.46), (0.78, hw * 0.68)]:
        ry_r = base_y - h * ring_t
        c.rect("mid_architecture", cx - ring_w, ry_r, ring_w * 2.0, 1.8, "#1F443A", a=0.72)
        for fi_t in range(4):
            fx_t = cx - ring_w * 0.72 + fi_t * (ring_w * 1.44 / 3.0)
            c.ellipse("mid_architecture", fx_t, ry_r + 1.0, 4.0, 2.2, "#469265" if fi_t % 2 == 0 else "#D65A8A", a=0.80)
    c.ellipse("mid_architecture", cx, top_y + 1.5, hw * 1.02, 5.2, "#462A4C")
    c.ellipse("mid_architecture", cx, top_y + 0.5, hw * 0.96, 3.6, accent, a=0.84)
    c.ellipse("lit_night", cx, top_y + 0.8, hw * 0.92, 3.8, glow, a=0.78)
    for fi in range(9):
        fx = cx - hw * 0.82 + fi * (hw * 1.64 / 8.0)
        c.ellipse("mid_architecture", fx, top_y + 6.5, 5.8, 3.2, "#357358" if fi % 2 == 0 else "#4C946B", a=0.88)
        c.ellipse("mid_architecture", fx, top_y + 8.8, 3.2, 2.4, "#E26C9A" if fi % 3 == 0 else "#2E6A52", a=0.75)
    c.glow_halo(cx, top_y + 10, hw * 0.92, glow, accent, 0.24)


def _draw_mbs_tower(
    c: PlaceSceneCanvas, bx: float, base_y: float, top_y: float, w: float, lean: float
) -> None:
    h = base_y - top_y
    # Main sleek glass curtain-wall slab tapering slightly upward
    c.poly(
        "mid_landmark",
        [(bx - w * 0.5, base_y), (bx - w * 0.36 + lean, top_y), (bx + w * 0.44 + lean, top_y), (bx + w * 0.48, base_y)],
        grad=lin_grad(bx - w * 0.5, top_y, bx + w * 0.5, base_y, "#4B86A6", "#1D3856"),
    )
    # Sunlit west glass leg facet (signature MBS curving silhouette!)
    c.poly(
        "mid_landmark",
        [(bx - w * 0.5, base_y), (bx - w * 0.36 + lean, top_y), (bx - w * 0.08 + lean, top_y), (bx - w * 0.14, base_y)],
        "#7BBAD2",
        a=0.58,
    )
    # Vertical sunlit curtain-wall mullions
    for mi_t in (-0.30, -0.05, 0.22):
        c.poly(
            "mid_landmark",
            [(bx + w * mi_t, base_y), (bx + w * mi_t * 0.8 + lean, top_y), (bx + w * mi_t * 0.8 + lean + 0.9, top_y), (bx + w * mi_t + 0.9, base_y)],
            "#1A324C",
            a=0.35,
        )
    # Crisp horizontal hotel-balcony atrium bands & glowing suite windows
    floors = 16
    for fi in range(1, floors):
        t = fi / float(floors)
        fy = base_y - t * h
        lx = bx - w * 0.48 + t * (w * 0.12 + lean)
        rx = bx + w * 0.47 + t * (-w * 0.03 + lean)
        c.rect("mid_landmark", lx, fy, rx - lx, 1.0, "#1A324C", a=0.48)
        cols = 5
        span = (rx - lx - 6)
        for ci in range(cols):
            if (fi * 3 + ci * 7 + int(bx)) % 3 != 0:
                wx = lx + 3 + ci * (span / cols)
                c.rect("lit_night", wx, fy + 1.5, max(2.2, span / cols - 2.4), max(2.0, h / floors - 3.6), "#FFE3A0" if (fi + ci) % 2 == 0 else "#C8F0FF", a=0.68)


def _draw_artscience_lotus(c: PlaceSceneCanvas, cx: float, base_y: float) -> None:
    # Quiet shallow lotus reflecting plinth
    c.rect("mid_landmark", cx - 44, base_y - 5.5, 88, 5.5, "#1E4B64")
    c.rect("mid_landmark", cx - 40, base_y - 7.5, 80, 2.2, "#D8D4CC")
    # Sculpted curved white lotus petals fanning asymmetrically skyward!
    petals = [
        (-42, -34, -22, -16, "#DCE2EA"),
        (-34, -52, -14, -24, "#F2F4F6"),
        (-20, -64, -6, -34, "#FFFFFF"),
        (-4, -58, 8, -32, "#E8EDF2"),
        (14, -68, 22, -34, "#FAFBFD"),
        (32, -52, 24, -24, "#E2E8EE"),
        (44, -32, 24, -14, "#CBD4DF"),
    ]
    for tip_x, tip_y, base_off, ctrl_x, col in petals:
        px0 = cx + base_off * 0.42
        px1 = cx + base_off * 0.42 + 12.0
        tx = cx + tip_x
        ty = base_y - 7 + tip_y
        c.path(
            "mid_landmark",
            f"M{_r(px0)},{_r(base_y - 7)}Q{_r(cx + ctrl_x * 1.1)},{_r(base_y - 26)},{_r(tx)},{_r(ty)}Q{_r(cx + tip_x * 0.48)},{_r(base_y - 34)},{_r(px1)},{_r(base_y - 7)}Z",
            col,
        )
    # Warm museum foyer glass base glow
    c.rect("mid_landmark", cx - 18, base_y - 16, 36, 8.5, "#24303C")
    c.rect("lit_night", cx - 16, base_y - 14.5, 32, 6.0, "#FFE0A0", a=0.72)


def _draw_singapore_flyer(c: PlaceSceneCanvas, cx: float, cy: float, r: float) -> None:
    # Subtle distant A-frame steel legs & rim of the Singapore Flyer
    c.poly("far_horizon", [(cx - r * 0.42, cy + r + 16), (cx - 2.2, cy), (cx + 2.2, cy), (cx - r * 0.30, cy + r + 16)], "#3A4E6C", a=0.72)
    c.poly("far_horizon", [(cx + r * 0.42, cy + r + 16), (cx + 2.2, cy), (cx - 2.2, cy), (cx + r * 0.30, cy + r + 16)], "#3A4E6C", a=0.72)
    # Closed thin circular wheel rim using pure cubic Beziers
    k = 0.5522847498
    def _ring(rad: float, w: float, col: str, alpha: float) -> None:
        ro, ri = rad, rad - w
        c.path(
            "far_horizon",
            f"M{_r(cx - ro)},{_r(cy)}C{_r(cx - ro)},{_r(cy - ro * k)},{_r(cx - ro * k)},{_r(cy - ro)},{_r(cx)},{_r(cy - ro)}"
            f"C{_r(cx + ro * k)},{_r(cy - ro)},{_r(cx + ro)},{_r(cy - ro * k)},{_r(cx + ro)},{_r(cy)}"
            f"C{_r(cx + ro)},{_r(cy + ro * k)},{_r(cx + ro * k)},{_r(cy + ro)},{_r(cx)},{_r(cy + ro)}"
            f"C{_r(cx - ro * k)},{_r(cy + ro)},{_r(cx - ro)},{_r(cy + ro * k)},{_r(cx - ro)},{_r(cy)}Z"
            f"M{_r(cx - ri)},{_r(cy)}C{_r(cx - ri)},{_r(cy + ri * k)},{_r(cx - ri * k)},{_r(cy + ri)},{_r(cx)},{_r(cy + ri)}"
            f"C{_r(cx + ri * k)},{_r(cy + ri)},{_r(cx + ri)},{_r(cy + ri * k)},{_r(cx + ri)},{_r(cy)}"
            f"C{_r(cx + ri)},{_r(cy - ri * k)},{_r(cx + ri * k)},{_r(cy - ri)},{_r(cx)},{_r(cy - ri)}"
            f"C{_r(cx - ri * k)},{_r(cy - ri)},{_r(cx - ri)},{_r(cy - ri * k)},{_r(cx - ri)},{_r(cy)}Z",
            col,
            a=alpha,
        )
    _ring(r, 2.2, "#8CA4C2", 0.65)
    # Radiating passenger capsule dots around rim (avoid fill-rule dependency risk for tiny ring interior!)
    for pi in range(18):
        ang = pi * (2 * math.pi / 18.0)
        px = cx + math.cos(ang) * r
        py = cy + math.sin(ang) * r
        c.ellipse("far_horizon", px, py, 2.1, 1.8, "#DDE8F4", a=0.82)
        c.ellipse("lit_night", px, py, 1.6, 1.5, "#B8F2FF", a=0.78)
    # Crisp thin spokes
    for si in range(9):
        ang = si * (math.pi / 9.0)
        dx, dy = math.cos(ang) * (r - 1.5), math.sin(ang) * (r - 1.5)
        nx, ny = -math.sin(ang) * 0.6, math.cos(ang) * 0.6
        c.poly("far_horizon", [(cx - dx - nx, cy - dy - ny), (cx + dx - nx, cy + dy - ny), (cx + dx + nx, cy + dy + ny), (cx - dx + nx, cy - dy + ny)], "#8CA4C2", a=0.45)
    c.ellipse("far_horizon", cx, cy, 3.0, 3.0, "#DDE8F4", a=0.85)


def _draw_rain_tree(c: PlaceSceneCanvas, x: float, gy: float, h: float, span: float) -> None:
    ty = gy - h
    # Wide tropical Samanea saman buttressed trunk & spreading umbrella limbs
    c.path("near_street", f"M{x - 5.2},{gy}Q{x - 2.6},{gy - h * 0.5},{x - 2.4},{ty + 10}L{x + 2.4},{ty + 10}Q{x + 2.6},{gy - h * 0.5},{x + 5.2},{gy}Z", "#4D3D34")
    for ox, oy in [(-span * 0.42, 4), (span * 0.42, 4), (-span * 0.22, -4), (span * 0.22, -4)]:
        c.path("near_street", f"M{x},{ty + 18}Q{x + ox * 0.45},{ty + 8},{x + ox},{ty + oy}L{x + ox * 0.96},{ty + oy + 2.5}Q{x + ox * 0.42},{ty + 11},{x},{ty + 22}Z", "#4D3D34")
    # Lush layered broad umbrella canopy (zero ellipse blobs — dappled leaf clusters!)
    cols = ["#215A40", "#2C704D", "#3F8A5B", "#5BA669"]
    for ox, oy, rx, ry, col in [
        (-span * 0.40, 2, 18, 7.5, cols[0]),
        (span * 0.40, 2, 18, 7.5, cols[0]),
        (-span * 0.18, -5, 22, 9.0, cols[1]),
        (span * 0.18, -5, 22, 9.0, cols[1]),
        (0, -10, 24, 9.2, cols[2]),
    ]:
        c.ellipse("near_street", x + ox, ty + oy, rx, ry, col)
    rng_l = random.Random(int(x) * 31 + 204)
    for _ in range(52):
        lx = x + rng_l.uniform(-span * 0.52, span * 0.52)
        ly = ty + rng_l.uniform(-16, 8)
        c.ellipse("near_street", lx, ly, rng_l.uniform(2.0, 3.6), rng_l.uniform(1.2, 2.2), cols[3] if rng_l.random() < 0.55 else cols[1], a=0.86)


def _draw_sky_and_singapore(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 36
    # Equatorial orchid-plum-apricot Marina Bay sunset sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#182454", "#F29D84", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, water_top - 40, grad=lin_grad(0, 44, 0, water_top + 6, "#7A588E", "#FFE4C8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 122, 162, 162, grad=rad_grad(480, 122, 162, "#FFF4DA", "#E87A88", 0.34, 0.0))
    c.cirrus_streak(192, 24, 210, 2.8, "#FCE2D6", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E0D6F0", 0.26)
    c.cumulus_bank(216, 54, 150, 12, "#42396A", "#B27496", "#FFE4C8", a=0.36, seed=204)
    c.cumulus_bank(746, 50, 158, 12, "#3C3362", "#A66A8E", "#FADCC2", a=0.36, seed=55)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(20402)
    for i in range(62):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Distant CBD Singapore high-rises framing Marina Bay horizon w/ stepped crowns & louvers
    for tx_d, tw_d, th_d, col_d in [
        (16, 36, 98, "#3B4A6E"), (58, 30, 118, "#2F3E62"), (96, 34, 86, "#465678"),
        (134, 24, 68, "#4A587E"), (804, 20, 66, "#48567C"),
        (826, 34, 90, "#3D4C70"), (866, 32, 114, "#2F3E62"), (906, 38, 82, "#465678"),
    ]:
        c.rect("far_horizon", tx_d, water_top - th_d, tw_d, th_d, col_d, a=0.92)
        c.rect("far_horizon", tx_d + 4, water_top - th_d - 6, tw_d - 8, 6, "#273556")
        if th_d >= 110:
            c.rect("far_horizon", tx_d + tw_d * 0.48, water_top - th_d - 22, 1.8, 16, "#A6C2E0")
            c.ellipse("lit_night", tx_d + tw_d * 0.48 + 0.9, water_top - th_d - 23, 1.8, 1.8, "#FF7A7A", a=0.92)
        for wr in range(2, int(th_d // 9)):
            for wc in range(3 if tw_d >= 30 else 2):
                if (tx_d + wr * 5 + wc * 11) % 3 != 0:
                    c.rect("lit_night", tx_d + 4 + wc * ((tw_d - 8) / (3 if tw_d >= 30 else 2)), water_top - wr * 8.5, 5.2, 3.2, "#FFE09E" if (wr + wc) % 2 else "#B8EEFF", a=0.62)
    # Distant spoked Singapore Flyer wheel silhouetted on east bank
    _draw_singapore_flyer(c, 782.0, water_top - 48.0, 34.0)

    # Shimmering Marina Bay sapphire-teal water reflecting landmarks!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 40, grad=lin_grad(0, water_top, 0, gy + 2, "#193A5E", "#245C7A"))
    c.ellipse("mid_water", 480, water_top + 14, 170, 16, grad=rad_grad(480, water_top + 14, 170, "#FFCCAA", "#1E4B6C", 0.34, 0.0))
    # Colorful reflected vertical light columns from MBS & Supertrees
    for rx_r, rc_r in [(420, "#C4F2FF"), (480, "#FFE4A2"), (540, "#C4F2FF"), (206, "#F078B8"), (286, "#6BE8D2"), (684, "#FFF4CE")]:
        c.ellipse("mid_water", rx_r, water_top + 16, 22, 12, grad=rad_grad(rx_r, water_top + 16, 22, rc_r, "#1E4B6C", 0.30, 0.0))

    # Centerpiece MARINA BAY SANDS (3 curved towers + cantilevered SkyPark boat!)
    _draw_mbs_tower(c, 424.0, water_top + 2, 76.0, 38.0, 6.0)
    _draw_mbs_tower(c, 482.0, water_top + 2, 76.0, 38.0, 2.0)
    _draw_mbs_tower(c, 540.0, water_top + 2, 76.0, 38.0, -2.0)
    # Iconic sweeping SkyPark boat deck cantilevered strongly over left tower
    c.path(
        "mid_landmark",
        "M362,68C392,77,424,78,568,78L572,70C468,69,418,68,364,62Z",
        grad=lin_grad(362, 62, 572, 78, "#E8EFF4", "#8FA3B6"),
    )
    # Glass podium Mall (The Shoppes at MBS) grounding all 3 towers cleanly
    c.rect("mid_landmark", 392, water_top - 12, 180, 14, "#28445E")
    c.rect("mid_landmark", 390, water_top - 13.5, 184, 2.2, "#8EB8D0")
    for gi_p in range(14):
        c.rect("lit_night", 398 + gi_p * 12.2, water_top - 9.5, 8.2, 8.0, "#FFE2A2", a=0.62)
    # Luminous infinity-pool cyan rim strip & delicate sculpted palm fans atop SkyPark
    c.path("mid_landmark", "M382,66C414,70,468,71,562,71L562,73C468,73,414,72,382,68Z", "#6AE6F0", a=0.72)
    c.path("lit_night", "M382,66C414,70,468,71,562,71L562,73.2C468,73.2,414,72.2,382,68.2Z", "#8BF6FF", a=0.88)
    c.rect("lit_night", 374, 71.5, 22, 2.0, "#FFE4A6", a=0.78)
    for px_s in range(412, 558, 16):
        c.rect("mid_landmark", px_s - 0.6, 65.5, 1.2, 4.5, "#3E3228")
        c.poly("mid_landmark", [(px_s, 65.5), (px_s - 5.2, 63.0), (px_s - 2.0, 66.2)], "#2C6B4B")
        c.poly("mid_landmark", [(px_s, 65.5), (px_s + 5.2, 63.0), (px_s + 2.0, 66.2)], "#449061")
        c.poly("mid_landmark", [(px_s, 65.5), (px_s, 61.8), (px_s + 2.8, 64.5)], "#58A86C")
    # Subtle tower crown aviation beacons
    for bx_t in (430, 484, 538):
        c.ellipse("lit_night", bx_t, 73, 1.8, 1.8, "#FF7A7A", a=0.92)

    # Left: Iconic glowing Gardens by the Bay Supertree Grove (3-tree depth!) + OCBC Skyway!
    _draw_supertree(c, 245.0, water_top + 4, 74.0, 36.0, "#8E4B8E", "#A4E6FF")
    _draw_supertree(c, 204.0, water_top + 4, 108.0, 58.0, "#C9487C", "#FF86CA")
    _draw_supertree(c, 286.0, water_top + 4, 92.0, 50.0, "#B84D8E", "#8AE8FF")
    # Closed thin OCBC Skyway ribbon suspension bridge + vertical stanchion posts
    c.path("mid_architecture", "M204,142Q245,150,286,144L286,147Q245,153,204,145Z", "#DDE6F0")
    c.path("lit_night", "M204,143Q245,151,286,145L286,146.5Q245,152.5,204,144.5Z", "#9AF0FF", a=0.82)
    for si_w in range(9):
        t_w = (si_w + 1) / 10.0
        sx_w = 204 + 82 * t_w
        sy_w = (1 - t_w) ** 2 * 142 + 2 * (1 - t_w) * t_w * 150 + t_w ** 2 * 144
        c.rect("mid_architecture", sx_w - 0.5, sy_w - 4.0, 1.0, 4.5, "#B0C2D6")
    # Iconic miniature Merlion statue & water-spray arc on bay promontory!
    c.rect("mid_water", 316, water_top - 4, 16, 6, "#CBD4DF")
    c.path("mid_water", f"M320,{water_top - 4}Q321,{water_top - 15},326,{water_top - 17}Q330,{water_top - 15},328,{water_top - 4}Z", "#F4F6F8")
    c.ellipse("mid_water", 326.5, water_top - 16.5, 3.0, 2.4, "#FFFFFF")
    c.path("mid_water", f"M329,{water_top - 16}Q346,{water_top - 22},362,{water_top + 4}L360,{water_top + 5}Q345,{water_top - 19},329,{water_top - 14.5}Z", "#EBF9FF", a=0.72)

    # Right: Sculpted white ArtScience Museum lotus pavilion!
    _draw_artscience_lotus(c, 684.0, water_top + 3)

    # Sleek cruising wooden Singapore bumboat water taxi on Marina Bay
    bx_b, by_b = 588.0, water_top + 22.0
    c.ellipse("mid_water", bx_b, by_b + 5.5, 28, 3.0, "#102844", a=0.52)
    c.path("mid_water", f"M{bx_b - 22},{by_b - 4}Q{bx_b},{by_b + 5},{bx_b + 22},{by_b - 4}L{bx_b + 18},{by_b + 2}Q{bx_b},{by_b + 5},{bx_b - 18},{by_b + 2}Z", "#5A3828")
    c.rect("mid_water", bx_b - 12, by_b - 7.5, 24, 4.0, "#2E4054")
    c.rect("lit_night", bx_b - 9, by_b - 6.5, 18, 2.2, "#FFE3A0", a=0.88)
    c.wave_glint("mid_water", bx_b + 26, by_b + 2, 18, 1.3, "#FFF0D0", 0.42)
    # Layered horizontal bay wave glints
    rng_w = random.Random(20499)
    for _ in range(30):
        wx_g = rng_w.uniform(120, 840)
        wy_g = water_top + rng_w.uniform(3, 33)
        c.wave_glint("mid_water", wx_g, wy_g, rng_w.uniform(16, 44), 1.3, "#FFE8C6" if abs(wx_g - 480) < 120 else "#9FE8F5", 0.36)

    # Flanking sweeping tropical rain trees & modern Marina Bay esplanade railing
    _draw_rain_tree(c, 82, gy + 1, 96, 86)
    _draw_rain_tree(c, 878, gy + 1, 98, 88)
    # Sleek glass-and-steel waterfront esplanade guardrail along bay edge
    c.rect("near_street", 0, gy - 14, PLACE_VB_W, 1.8, "#CDD6DE")
    c.rect("near_street", 0, gy - 12, PLACE_VB_W, 11.5, "#B8E2EC", a=0.22)
    for rx_p in range(18, int(PLACE_VB_W), 34):
        c.rect("near_street", rx_p, gy - 14, 2.0, 14, "#4C5E70")
    # Minimalist white-concrete & teak waterfront benches, tropical orchid planters & glowing bollards
    for bx_n in (148, 356, 610, 812):
        c.rect("near_street", bx_n - 16, gy - 7.5, 32, 2.6, "#9A7046")
        c.rect("near_street", bx_n - 13, gy - 5.0, 4.0, 5.0, "#C8CFD4")
        c.rect("near_street", bx_n + 9, gy - 5.0, 4.0, 5.0, "#C8CFD4")
    for px_o in (122, 180, 322, 386, 580, 646, 782, 840):
        c.rect("near_street", px_o - 5.0, gy - 8.5, 10.0, 8.5, "#D2D6DC")
        c.rect("near_street", px_o - 5.8, gy - 9.8, 11.6, 1.8, "#E6EAEF")
        c.ellipse("near_street", px_o, gy - 13.0, 7.6, 5.0, "#2B6B4A")
        for fl_o in (-3.2, 0.2, 3.0):
            c.ellipse("near_street", px_o + fl_o, gy - 14.5 + abs(fl_o) * 0.25, 2.0, 1.8, "#E86A9C" if px_o % 4 == 0 else "#F49442")
    for lx_b in (244, 396, 566, 720):
        c.rect("near_street", lx_b - 2.0, gy - 18, 4.0, 18, "#3C4652")
        c.ellipse("lit_night", lx_b, gy - 16.5, 2.8, 2.6, "#FFF6CE", a=0.94)
        c.glow_halo(lx_b, gy - 16.5, 13, "#FFE6A0", "#8AE8FF", 0.30)

    # Pale granite & warm teak-inlaid Marina Bay waterfront promenade!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B4B6BC", "#7E828E"))
    # Warm timber teak deck boardwalk ribbon along railing edge
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 14, "#9A7652", a=0.88)
    for ty_t in (gy + 4.5, gy + 9.2):
        c.rect("ground_surface", 0, ty_t, PLACE_VB_W, 1.0, "#5C422B", a=0.45)
    for tx_t in range(0, int(PLACE_VB_W), 38):
        c.rect("ground_surface", tx_t, gy, 1.1, 14, "#5C422B", a=0.28)
    # Crisp architectural granite slab grid
    for ry in (gy + 26, gy + 44, gy + 64, gy + 82):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#545864", a=0.38)
    for sx_g in range(0, int(PLACE_VB_W), 64):
        c.rect("ground_surface", sx_g, gy + 14, 1.1, 74, "#545864", a=0.24)
    rng = random.Random(204)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 15, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F4F6FA" if gi % 2 else "#424652", a=0.24)
    for lx_p, pcol in [(148, "#FFE2A2"), (244, "#F084C2"), (396, "#8AE8FF"), (566, "#FFE2A2"), (720, "#8AE8FF"), (812, "#FFE2A2")]:
        c.ellipse("ground_surface", lx_p, gy + 24, 52, 12, grad=rad_grad(lx_p, gy + 24, 52, pcol, "#7E828E", 0.24, 0.0))


def build_singapore() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "sg/singapore",
        "Singapore",
        "Marina Bay Sands · Supertrees · ArtScience Lotus · Waterfront",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_singapore(c)
    return c.to_scene_dict()
