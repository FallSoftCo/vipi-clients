"""#203 Philippines · Palawan — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x El Nido Limestone Karst & Bangka Lagoon:
  - Luminous tropical twilight sky shifting cerulean-violet -> guava-coral ->
    warm golden horizon with trade-wind cirrus, cumulus & Random(20302) stars
  - Dramatic vertical El Nido limestone karst cliffs & sea stacks capped with
    lush cascading jungle crowns rising out of turquoise water
  - Shimmering aquamarine lagoon with submerged reef shadows, cliff
    reflections & layered wave glints
  - Graceful traditional wooden Filipino bangka outrigger boat with bamboo
    ama floats, striped sun canopy & glowing bow lantern
  - Flanking stilted bahay kubo nipa cottages with layered thatched roofs,
    woven sawali walls, propped bamboo shutters, capiz lanterns & surfboard
  - Feathered curving coconut palms & warm coral-sand / driftwood shoreline
    dusted with shells and frangipani blossoms
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_karst_cliff(
    c: PlaceSceneCanvas,
    cx: float,
    base_y: float,
    w: float,
    h: float,
    crown_col: str,
    seed: int,
) -> None:
    rng = random.Random(seed)
    hw = w * 0.5
    top_y = base_y - h
    # Dramatic vertical limestone spire silhouette with terraced rock ribs
    pts_l = [
        (cx - hw, base_y),
        (cx - hw * 0.94, base_y - h * 0.32),
        (cx - hw * 0.80, base_y - h * 0.62),
        (cx - hw * 0.68, base_y - h * 0.86),
        (cx - hw * 0.36, top_y + rng.uniform(0, 6)),
        (cx + hw * 0.08, top_y - rng.uniform(2, 8)),
        (cx + hw * 0.48, top_y + rng.uniform(2, 8)),
        (cx + hw * 0.72, base_y - h * 0.82),
        (cx + hw * 0.86, base_y - h * 0.54),
        (cx + hw * 0.98, base_y - h * 0.24),
        (cx + hw, base_y),
    ]
    c.poly("far_horizon", pts_l, "#344A58")
    # Sunlit warm ivory-ochre west limestone strata face
    sun_pts = [
        (cx - hw, base_y),
        (cx - hw * 0.94, base_y - h * 0.32),
        (cx - hw * 0.80, base_y - h * 0.62),
        (cx - hw * 0.68, base_y - h * 0.86),
        (cx - hw * 0.36, top_y + 4),
        (cx - hw * 0.04, top_y + 8),
        (cx - hw * 0.14, base_y - h * 0.55),
        (cx - hw * 0.06, base_y),
    ]
    c.poly("far_horizon", sun_pts, "#7D8B8E", a=0.72)
    # Warm pale-peach sunlit cliff highlight strips
    for vi in range(4):
        fx = cx - hw * (0.76 - vi * 0.18)
        fh = h * rng.uniform(0.55, 0.88)
        c.poly(
            "far_horizon",
            [(fx, base_y - 2), (fx + 4.5, base_y - fh), (fx + 10.5, base_y - fh + 8), (fx + 8.5, base_y - 2)],
            "#B8B2A4",
            a=0.38,
        )
    # Deep cool teal-indigo vertical fissure shadows on east face
    for si in range(3):
        fx = cx + hw * (0.14 + si * 0.22)
        c.poly(
            "far_horizon",
            [(fx, base_y), (fx + 3, base_y - h * 0.72), (fx + 11, base_y - h * 0.66), (fx + 9, base_y)],
            "#1F323E",
            a=0.52,
        )
    # Horizontal subtle karst water-cut undercut notch at sea level
    c.rect("far_horizon", cx - hw * 1.02, base_y - 5.5, w * 1.04, 5.5, "#1E313D", a=0.55)
    # Lush tumbling tropical jungle canopy capping cliff crest & ledges (tightly anchored to crest width!)
    for ki in range(9):
        frac = ki / 8.0
        kx = cx - hw * 0.62 + frac * (hw * 1.24)
        ky = top_y + abs(frac - 0.5) * 14.0 + rng.uniform(-2.5, 4.0)
        c.ellipse("far_horizon", kx, ky, rng.uniform(9, 14), rng.uniform(6.0, 9.5), crown_col if ki % 2 == 0 else "#3B7A56")
        c.ellipse("far_horizon", kx - 2.0, ky - 2.0, rng.uniform(4.5, 7.5), rng.uniform(2.8, 4.5), "#65A86E", a=0.64)
    # Soft trailing jungle tufts hugging the upper cliff shoulders
    for sx_j in (-hw * 0.56, hw * 0.54):
        c.ellipse("far_horizon", cx + sx_j, top_y + 12, 9.5, 5.5, "#2A6044", a=0.88)
    # Draped cliffside vines/ferns along mid ledges
    for li in range(5):
        lx = cx + rng.uniform(-hw * 0.44, hw * 0.44)
        ly = base_y - h * rng.uniform(0.30, 0.70)
        c.ellipse("far_horizon", lx, ly, rng.uniform(7, 13), rng.uniform(3.8, 6.5), "#2E694C", a=0.82)
    # Soft inverted limestone reflection shimmering on turquoise lagoon below
    c.poly(
        "mid_water",
        [(cx - hw * 0.92, base_y + 1), (cx + hw * 0.92, base_y + 1), (cx + hw * 0.76, base_y + min(26, h * 0.24)), (cx - hw * 0.76, base_y + min(26, h * 0.24))],
        "#1E5E6A",
        a=0.34,
    )


def _draw_coconut_palm(
    c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int
) -> None:
    rng = random.Random(seed)
    tx, ty = x + lean, gy - h
    mx, my = x + lean * 0.34, gy - h * 0.54
    # Curved ringed palm trunk (closed ribbon taper!)
    c.path(
        "near_street",
        f"M{_r(x - 4.4)},{_r(gy)}Q{_r(mx - 2.6)},{_r(my)},{_r(tx - 1.8)},{_r(ty)}L{_r(tx + 1.8)},{_r(ty)}Q{_r(mx + 2.8)},{_r(my)},{_r(x + 4.4)},{_r(gy)}Z",
        "#7D6249",
    )
    # Sunlit left trunk highlight & horizontal leaf-scar rings
    c.path(
        "near_street",
        f"M{_r(x - 4.0)},{_r(gy)}Q{_r(mx - 2.2)},{_r(my)},{_r(tx - 1.5)},{_r(ty)}L{_r(tx)},{_r(ty)}Q{_r(mx - 0.3)},{_r(my)},{_r(x - 1.2)},{_r(gy)}Z",
        "#A38364",
        a=0.58,
    )
    for ri in range(1, 13):
        t = ri / 13.0
        it = 1.0 - t
        rx_p = it * it * x + 2 * it * t * mx + t * t * tx
        ry_p = it * it * gy + 2 * it * t * my + t * t * ty
        rw = 4.2 * (1.0 - t * 0.54)
        c.rect("near_street", rx_p - rw, ry_p, rw * 2.0, 1.3, "#4A3828", a=0.52)
    # Hanging clusters of green-gold coconuts under crown
    for cx_n, cy_n, col_n in [(-3.2, 4.0, "#6E8E3A"), (2.8, 3.6, "#8AA644"), (0.0, 5.8, "#5A782E")]:
        c.ellipse("near_street", tx + cx_n, ty + cy_n, 2.8, 3.0, col_n)
    # Lush feathered palm fronds radiating symmetrically (individual curved leaflets!)
    frond_defs = [
        (-168, 42, "#245C3E"),
        (-140, 48, "#2F724B"),
        (-112, 44, "#408B58"),
        (-74, 38, "#56A464"),
        (-36, 46, "#3C8554"),
        (-8, 42, "#2B6A44"),
        (16, 36, "#1E5236"),
        (158, 36, "#1F5438"),
    ]
    for deg, flen, col in frond_defs:
        ang = math.radians(deg)
        ex = tx + math.cos(ang) * flen
        ey = ty + math.sin(ang) * flen + 11.0
        cmx = tx + math.cos(ang) * flen * 0.56
        cmy = ty + math.sin(ang) * flen * 0.56 - 6.0
        # Curved midrib ribbon
        c.path(
            "near_street",
            f"M{_r(tx)},{_r(ty)}Q{_r(cmx)},{_r(cmy)},{_r(ex)},{_r(ey)}L{_r(ex)},{_r(ey + 1.4)}Q{_r(cmx)},{_r(cmy + 2.2)},{_r(tx)},{_r(ty + 1.8)}Z",
            "#4A7F44",
        )
        # Hanging feathered leaflet blades along frond spine
        for li in range(1, 10):
            t = li / 10.0
            it = 1.0 - t
            lx = it * it * tx + 2 * it * t * cmx + t * t * ex
            ly = it * it * ty + 2 * it * t * cmy + t * t * ey
            blen = (10.5 - abs(t - 0.45) * 10.0) + rng.uniform(-1, 1.5)
            side_x = -math.sin(ang) * 1.4
            c.poly(
                "near_street",
                [(lx - 1.4, ly), (lx + 1.4, ly), (lx + side_x + math.cos(ang) * 2.5, ly + blen)],
                col if li % 2 == 0 else "#62AE6D",
                a=0.92,
            )


def _draw_bahay_kubo(c: PlaceSceneCanvas, x: float, w: float, is_left: bool) -> None:
    gy = c.ground_y
    deck_y = gy - 26
    wall_top = deck_y - 42
    # Timber pilings standing in coastal sand/lagoon edge
    for px_s in (x + 16, x + w * 0.38, x + w * 0.64, x + w - 20):
        c.rect("mid_architecture", px_s, deck_y, 5.2, 26, "#4A3222")
        c.rect("mid_architecture", px_s, deck_y, 2.0, 26, "#6E4E36", a=0.58)
    # Cross bracing beneath stilt house
    c.poly("mid_architecture", [(x + 19, deck_y + 22), (x + w * 0.38 + 2, deck_y + 4), (x + w * 0.38 + 4.5, deck_y + 4), (x + 21.5, deck_y + 22)], "#3E291C")
    # Cozy shadowed under-house veranda recess + leaning surfboard!
    sbx = x + (w - 38 if is_left else 28)
    c.poly("near_street", [(sbx - 5, gy), (sbx - 2, gy - 28), (sbx + 4, gy - 32), (sbx + 6, gy - 26), (sbx + 1, gy)], "#3CA6A4" if is_left else "#EE7A52")
    c.rect("near_street", sbx + 0.5, gy - 27, 1.4, 24, "#FAF2DF", a=0.78)
    # Bamboo ladder steps descending from veranda to warm sand
    lx_l = x + (w - 58 if is_left else 36)
    c.rect("mid_architecture", lx_l, deck_y, 2.4, 26, "#6E4E34")
    c.rect("mid_architecture", lx_l + 15, deck_y, 2.4, 26, "#6E4E34")
    for st_i in range(5):
        c.rect("mid_architecture", lx_l, deck_y + 4 + st_i * 4.8, 17.4, 1.8, "#94704E")
    # Slatted bamboo veranda deck & porch balustrade
    c.rect("mid_architecture", x + 6, deck_y - 3.5, w - 12, 4.8, "#8A6644")
    c.rect("mid_architecture", x + 6, deck_y - 17, w - 12, 1.8, "#6E4E34")
    for bx_r in range(int(x + 12), int(x + w - 10), 11):
        c.rect("mid_architecture", bx_r, deck_y - 17, 1.6, 13.5, "#6E4E34")
    # Woven sawali bamboo wall panels (warm golden-tan & subtle diamond weave)
    c.rect(
        "mid_architecture",
        x + 14,
        wall_top,
        w - 28,
        deck_y - wall_top - 3,
        grad=lin_grad(x + 14, wall_top, x + w - 14, wall_top, "#D8BC8E", "#9E825A"),
    )
    for wy_s in range(int(wall_top + 6), int(deck_y - 4), 7):
        c.rect("mid_architecture", x + 15, wy_s, w - 30, 0.85, "#6E5434", a=0.34)
    for wx_s in range(int(x + 22), int(x + w - 18), 16):
        c.rect("mid_architecture", wx_s, wall_top + 2, 0.85, deck_y - wall_top - 6, "#6E5434", a=0.26)
    # Corner timber posts
    for px_w in (x + 14, x + w - 18):
        c.rect("mid_architecture", px_w, wall_top, 4.2, deck_y - wall_top - 2, "#543B26")
    # Glowing interior windows with propped-up bamboo tukod shutters!
    for wi in range(2):
        wx = x + 32 + wi * ((w - 64 - 38))
        wy = wall_top + 10
        c.rect("mid_architecture", wx, wy, 38, 22, "#241C16")
        c.rect("lit_night", wx + 2, wy + 2, 34, 18, "#FFE096" if wi == 0 else "#FFCC70", a=0.80)
        c.rect("mid_architecture", wx + 18.2, wy, 1.6, 22, "#5A3F28")
        c.rect("lit_night", wx + 18.2, wy, 1.6, 22, "#46301E", a=0.82)
        # Propped-up woven nipa awning shutter angled outward with bamboo rod
        c.poly("mid_architecture", [(wx - 3, wy), (wx + 41, wy), (wx + 45, wy - 8.5), (wx - 7, wy - 8.5)], "#9E7848")
        c.rect("mid_architecture", wx + 3, wy - 6, 1.2, 16, "#5C4026")
        c.rect("mid_architecture", wx + 34, wy - 6, 1.2, 16, "#5C4026")
    # Steep iconic thatched nipa-palm hipped gable roof
    r_top = wall_top - 36
    c.poly(
        "mid_architecture",
        [(x - 10, wall_top + 8), (x + 34, r_top), (x + w - 34, r_top), (x + w + 10, wall_top + 8)],
        grad=lin_grad(x, r_top, x, wall_top + 8, "#C69A5B", "#785730"),
    )
    c.poly(
        "mid_architecture",
        [(x + w * 0.5, r_top), (x + w - 34, r_top), (x + w + 10, wall_top + 8), (x + w * 0.5, wall_top + 8)],
        "#5D4224",
        a=0.45,
    )
    # Layered thatched palm-frond texture courses & scalloped eave fringe!
    for ty_i in range(5):
        t_y = r_top + 6 + ty_i * 7.2
        spread = (ty_i + 1) * 8.2
        c.rect("mid_architecture", x + 32 - spread, t_y, w - 64 + spread * 2.0, 1.3, "#4C341D", a=0.42)
    for sx_n in range(int(x - 8), int(x + w + 9), 8):
        c.poly("mid_architecture", [(sx_n - 4, wall_top + 8), (sx_n, wall_top + 13.5), (sx_n + 4, wall_top + 8)], "#8E6A3A" if sx_n < x + w * 0.5 else "#634625")
    # Bamboo ridge beam cap
    c.rect("mid_architecture", x + 30, r_top - 3.0, w - 60, 4.2, "#9A7442")
    # Hanging glowing woven capiz-shell veranda lanterns
    for li_c in (x + 28, x + w * 0.5, x + w - 28):
        c.rect("mid_architecture", li_c - 0.6, wall_top + 7, 1.2, 10, "#3A281A")
        c.ellipse("mid_architecture", li_c, wall_top + 19, 3.8, 4.4, "#F2E2B8")
        c.ellipse("lit_night", li_c, wall_top + 19, 3.4, 4.0, "#FFF2BA", a=0.92)
        c.glow_halo(li_c, wall_top + 19, 13, "#FFE28C", "#E88E34", 0.30)
    # Coastal potted hibiscus bush beside stairs
    hx = x + (16 if is_left else w - 18)
    c.rect("near_street", hx - 4.8, gy - 8, 9.6, 8, "#A6583E")
    c.ellipse("near_street", hx, gy - 12.5, 7.6, 5.4, "#2F6C42")
    for flx, fly in [(-3, -13), (2.5, -14.5), (0.5, -11)]:
        c.ellipse("near_street", hx + flx, gy + fly, 2.0, 2.0, "#EE6068")


def _draw_bangka_boat(c: PlaceSceneCanvas, cx: float, wy: float) -> None:
    # Subtle water shadow reflection under wooden bangka hull
    c.ellipse("mid_water", cx, wy + 7.5, 68, 5.5, "#114656", a=0.52)
    # Bamboo outrigger katig poles & twin sleek ama floats skimming lagoon surface
    for bx_p in (cx - 26, cx + 26):
        c.rect("mid_water", bx_p - 1.2, wy - 4.5, 2.4, 9.0, "#B08D54")
    c.rect("mid_water", cx - 54, wy + 2.8, 108, 2.8, "#C6A468")
    c.ellipse("mid_water", cx - 54, wy + 4.2, 5.0, 2.0, "#C6A468")
    c.ellipse("mid_water", cx + 54, wy + 4.2, 5.0, 2.0, "#C6A468")
    # Graceful curved double-prow wooden Filipino bangka hull
    c.path(
        "mid_water",
        f"M{cx - 44},{wy - 6}Q{cx - 32},{wy + 4},{cx},{wy + 4}Q{cx + 32},{wy + 4},{cx + 44},{wy - 6}L{cx + 38},{wy - 2}Q{cx},{wy + 1},{cx - 38},{wy - 2}Z",
        "#F4EFE2",
    )
    c.path(
        "mid_water",
        f"M{cx - 40},{wy - 2.5}Q{cx},{wy + 2.2},{cx + 40},{wy - 2.5}L{cx + 36},{wy + 1.8}Q{cx},{wy + 4.6},{cx - 36},{wy + 1.8}Z",
        "#238A92",
    )
    # Curved mahogany bow accent & striped sun-canopy roof on slender bamboo uprights
    for px_c in (cx - 18, cx + 18):
        c.rect("mid_water", px_c - 0.9, wy - 19, 1.8, 16, "#7B5B38")
    c.rect("mid_water", cx - 22, wy - 20.5, 44, 3.6, "#FAF2E4")
    for st_x in range(int(cx - 20), int(cx + 20), 8):
        c.rect("mid_water", st_x, wy - 20.5, 4.0, 3.6, "#2D7C86" if (st_x // 8) % 2 == 0 else "#E56A4E")
    # Warm glowing bow navigation lantern reflected softly on aquamarine water
    c.ellipse("lit_night", cx + 41, wy - 7.5, 2.2, 2.2, "#FFF4C2", a=0.95)
    c.glow_halo(cx + 41, wy - 7.5, 9, "#FFE28A", "#F28B34", 0.34)
    c.wave_glint("mid_water", cx + 41, wy + 7.0, 14, 1.4, "#FFE6A2", 0.42)


def _draw_sky_and_palawan(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 36
    # Luminous tropical coral-peach-cerulean Palawan sunset sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#1E3B6E", "#F4A27E", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, water_top - 40, grad=lin_grad(0, 44, 0, water_top + 6, "#88769C", "#FFE8C4", 0.0, 0.40))
    c.ellipse("sky_haze", 480, 126, 152, 152, grad=rad_grad(480, 126, 152, "#FFF9E4", "#F28E6E", 0.38, 0.0))
    c.cirrus_streak(188, 26, 210, 2.8, "#FDE4D2", 0.28)
    c.cirrus_streak(768, 22, 198, 2.8, "#E2DCEB", 0.26)
    c.cumulus_bank(240, 56, 154, 12, "#464B76", "#B68098", "#FFE6C6", a=0.36, seed=203)
    c.cumulus_bank(736, 52, 160, 12, "#3E4370", "#AA748E", "#FADBC0", a=0.36, seed=82)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(20302)
    for i in range(62):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(6, 58)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Crystal aquamarine-jade El Nido lagoon water!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 42, grad=lin_grad(0, water_top, 0, gy + 4, "#1C6B7C", "#4BC0B8"))
    # Sunset warm rose-gold shimmer ribbon across mid lagoon
    c.ellipse("mid_water", 480, water_top + 10, 150, 14, grad=rad_grad(480, water_top + 10, 150, "#FFE4B4", "#32969E", 0.42, 0.0))
    # Subtle submerged coral-sand reef patches for translucent shallow feel
    for rx_r, rw_r in [(260, 74), (420, 96), (620, 82), (710, 56)]:
        c.ellipse("mid_water", rx_r, water_top + 26, rw_r * 0.5, 5.2, "#6AD6C4", a=0.34)
    # Distant misty Bacuit Bay outer island ridge across lagoon horizon
    c.path(
        "far_horizon",
        f"M160,{water_top + 2}Q240,{water_top - 22},320,{water_top - 10}Q410,{water_top - 32},486,{water_top - 14}Q566,{water_top - 36},650,{water_top - 12}Q726,{water_top - 24},800,{water_top + 2}Z",
        "#6D7F94",
        a=0.42,
    )
    # Iconic towering El Nido limestone karst pinnacles & sea stacks!
    _draw_karst_cliff(c, 250, water_top + 2, 108, 96, "#2A6B4A", 2031)
    _draw_karst_cliff(c, 356, water_top + 4, 82, 118, "#266246", 2032)
    _draw_karst_cliff(c, 480, water_top + 1, 62, 68, "#2E7350", 2033)
    _draw_karst_cliff(c, 608, water_top + 4, 92, 112, "#245E44", 2034)
    _draw_karst_cliff(c, 718, water_top + 2, 106, 88, "#2B6E4C", 2035)
    # Layered horizontal calligraphic wave glints across turquoise lagoon
    rng_w = random.Random(20399)
    for wi in range(28):
        wx_g = rng_w.uniform(180, 780)
        wy_g = water_top + rng_w.uniform(3, 33)
        c.wave_glint("mid_water", wx_g, wy_g, rng_w.uniform(18, 44), 1.3, "#FFF0D0" if abs(wx_g - 480) < 130 else "#B8F2E8", 0.42)
    # Hero wooden Filipino bangka outrigger boat floating gently in open lagoon sightline!
    _draw_bangka_boat(c, 522.0, water_top + 20.0)

    # Flanking stilted bahay kubo nipa cottages + curving feathered coconut palms
    _draw_bahay_kubo(c, 12, 182, True)
    _draw_bahay_kubo(c, 766, 182, False)
    _draw_coconut_palm(c, 214, gy + 1, 118, 34, 20351)
    _draw_coconut_palm(c, 290, gy, 94, 24, 20352)
    _draw_coconut_palm(c, 672, gy, 96, -24, 20353)
    _draw_coconut_palm(c, 746, gy + 1, 120, -34, 20354)
    # Warm beach bamboo torch lanterns along shoreline path
    for lx_b in (348, 434, 526, 612):
        c.rect("near_street", lx_b - 1.6, gy - 32, 3.2, 32, "#7C5A38")
        c.rect("near_street", lx_b - 3.6, gy - 34, 7.2, 4.0, "#9E7648")
        c.ellipse("lit_night", lx_b, gy - 36.2, 3.0, 4.0, "#FFF2B2", a=0.95)
        c.glow_halo(lx_b, gy - 36.2, 14, "#FFD87A", "#E67F28", 0.34)
    # Warm weathered driftwood beach boardwalk edging lagoon sand
    c.rect("ground_surface", 0, gy - 3.5, PLACE_VB_W, 7.5, "#8E7256")
    for px_d in range(0, int(PLACE_VB_W), 28):
        c.rect("ground_surface", px_d, gy - 3.5, 1.3, 7.5, "#4E3C2B", a=0.42)
    # Gentle white sea-foam & wet-sand tide curve
    c.path("ground_surface", f"M0,{gy + 4}Q160,{gy + 1},320,{gy + 5}Q480,{gy + 2},640,{gy + 6}Q800,{gy + 1},960,{gy + 4}L960,{gy + 12}L0,{gy + 12}Z", "#EBF6F2", a=0.46)
    # Warm coral-ivory Palawan shoreline sand & subtle coastal driftwood texture
    c.rect("ground_surface", 0, gy + 4, PLACE_VB_W, 84, grad=lin_grad(0, gy + 4, 0, 320, "#DFC8A6", "#B69872"))
    # Gentle horizontal sand-ripple shadow bands
    for sy_r in (gy + 20, gy + 38, gy + 58, gy + 74):
        c.path("ground_surface", f"M0,{sy_r}Q240,{sy_r - 2.2},480,{sy_r + 1.4}Q720,{sy_r - 2.0},960,{sy_r + 0.8}L960,{sy_r + 2.4}Q720,{sy_r},480,{sy_r + 3.0}Q240,{sy_r - 0.6},0,{sy_r + 1.8}Z", "#9E7E5A", a=0.22)
    rng = random.Random(203)
    for gi in range(620):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 6, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#FFF6E6" if gi % 2 else "#7A6248", a=0.26)
    # Tiny pastel coral shells & fallen white-gold frangipani blossoms
    for _ in range(44):
        fx_b = rng.uniform(28, 932)
        fy_b = rng.uniform(gy + 6, gy + 54)
        c.ellipse("ground_surface", fx_b, fy_b, 2.2, 1.3, "#FFF8EC" if rng.random() < 0.65 else "#F2A89C", a=0.84)
        c.ellipse("ground_surface", fx_b, fy_b, 0.9, 0.6, "#F4C244", a=0.78)
    for lx_p in (100, 348, 434, 526, 612, 860):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE096", "#B69872", 0.24, 0.0))


def build_palawan() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ph/palawan",
        "Palawan",
        "El Nido Karsts · Turquoise Lagoon · Bangka · Bahay Kubo",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_palawan(c)
    return c.to_scene_dict()
