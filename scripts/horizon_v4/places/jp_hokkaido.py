"""#177 Japan · Hokkaido — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Mount Yōtei, Lake Tōya & Birch Timber Cabin (shard-04):
  - Crisp northern Hokkaido rose-apricot-cerulean-indigo alpenglow dusk sky,
    soaring cranes/swifts, soft layered cumulus, crescent moon & 56 stars
  - Iconic landmark: Symmetrical snow-capped stratovolcano MOUNT YŌTEI ("Ezo Fuji")
    blushed pink-gold by alpine sunset light with carved radial snow couloirs!
  - Glassy cobalt Lake Tōya / Shikotsu mirroring Mount Yōtei's inverted snow cone,
    dotted with pine-topped Nakajima volcanic islet & gliding cedar rowboat!
  - Northern landscape & architecture: Sliver-white Hokkaido SHIRAKABA birch
    trees with golden autumn leaves, drooping Ezo spruces, crimson-roofed timber
    dairy barn & cozy farmstead house with warm hearth glow, split-rail pasture
    fence & frosted granite lakeshore promenade!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _birch_tree(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float) -> None:
    tx = x + lean
    ty = base_y - h
    # Slender ivory-white Hokkaido Shirakaba silver birch trunk w/ dark lenticel marks!
    c.path(
        layer,
        f"M{_r(x - 3.0)},{_r(base_y)}Q{_r(x + lean * 0.45 - 1.8)},{_r(base_y - h * 0.55)},{_r(tx - 1.2)},{_r(ty)}"
        f"L{_r(tx + 1.2)},{_r(ty)}Q{_r(x + lean * 0.45 + 1.8)},{_r(base_y - h * 0.55)},{_r(x + 3.0)},{_r(base_y)}Z",
        "#F2EDE4",
    )
    for li in range(8):
        lx = x + lean * (li / 8.0)
        ly = base_y - (li + 0.8) * (h / 9.2)
        c.rect(layer, lx - 1.8 if li % 2 == 0 else lx - 0.6, ly, 2.8, 1.3, "#3C3634", a=0.72)
    # Delicate forked dark-brown birch branches
    for bx_o, by_o in [(-14, 14), (15, 18), (-10, 30), (11, 34)]:
        c.path(layer, f"M{_r(tx)},{_r(ty + by_o)}L{_r(tx + bx_o)},{_r(ty + by_o - 10)}L{_r(tx + bx_o + 1.4)},{_r(ty + by_o - 8.5)}L{_r(tx)},{_r(ty + by_o + 1.6)}Z", "#4D403A")
    # Airy golden-amber & copper autumn birch leaf clusters (non-ellipse polygons!)
    for ox, oy, rx, ry, col in [
        (-16, 4, 15, 8.5, "#C87A32"),
        (16, 6, 15, 8.0, "#B8662E"),
        (-6, -12, 18, 9.5, "#E4A43C"),
        (8, -4, 16, 8.5, "#D68E36"),
        (0, -22, 14, 7.5, "#F2C050"),
        (-10, 18, 12, 6.0, "#9E542C"),
        (10, 20, 12, 6.0, "#9A502A"),
    ]:
        cx_l, cy_l = tx + ox, ty + oy
        c.poly(
            layer,
            [
                (cx_l - rx, cy_l + 2),
                (cx_l - rx * 0.6, cy_l - ry * 0.78),
                (cx_l, cy_l - ry),
                (cx_l + rx * 0.58, cy_l - ry * 0.72),
                (cx_l + rx, cy_l + 1),
                (cx_l + rx * 0.5, cy_l + ry * 0.5),
                (cx_l - rx * 0.5, cy_l + ry * 0.48),
            ],
            col,
        )


def _ezo_spruce(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float) -> None:
    c.rect(layer, x - 2.0, base_y - h * 0.25, 4.0, h * 0.25, "#42322A")
    for ti in range(5):
        frac = ti / 4.0
        tw = w * (1.0 - frac * 0.66)
        ty = base_y - h * (0.20 + frac * 0.72)
        c.poly(
            layer,
            [(x - tw * 0.52, ty + 10), (x, ty - 14), (x + tw * 0.52, ty + 10), (x + tw * 0.26, ty + 6), (x, ty + 11), (x - tw * 0.26, ty + 6)],
            "#1E4036" if ti % 2 == 0 else "#285042",
        )
        # Soft frost/alpenglow snow dusting on sunlit left spruce boughs
        c.poly(layer, [(x - tw * 0.48, ty + 8), (x, ty - 14), (x - tw * 0.08, ty + 4)], "#D8E4EA", a=0.32)


def _hokkaido_cabin(c: PlaceSceneCanvas, x: float, w: float, top_y: float, roof_a: str, roof_b: str, with_silo: bool) -> None:
    gy = c.ground_y
    if with_silo:
        # Iconic Hokkaido cylindrical timber-and-stone dairy silo beside barn!
        sx_s = x + 16
        c.rect("mid_architecture", sx_s, top_y - 34, 24, gy - (top_y - 34), grad=lin_grad(sx_s, 0, sx_s + 24, 0, "#B8AEA4", "#7C746E"))
        for ri in range(4):
            c.rect("mid_architecture", sx_s, top_y - 24 + ri * 14, 24, 1.8, "#585250", a=0.65)
        c.path("mid_architecture", f"M{sx_s - 2},{top_y - 34}Q{sx_s + 12},{top_y - 52},{sx_s + 26},{top_y - 34}Z", "#8C322A")
        c.rect("mid_architecture", sx_s + 11, top_y - 50, 2.0, 5.0, "#D8BA88")
        x += 34
        w -= 34
    # Warm cedar-clapboard northern Hokkaido farmhouse / lodge
    c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, "#8F6446", "#5E3F2C"))
    for bi in range(int((gy - top_y - 26) // 8)):
        c.rect("mid_architecture", x + 2, top_y + 22 + bi * 8, w - 4, 1.0, "#462C1E", a=0.45)
    # Stone foundation skirt & crisp white corner trim
    c.rect("mid_architecture", x - 2, gy - 12, w + 4, 12, "#7A7672")
    c.rect("mid_architecture", x, top_y + 18, 3.6, gy - top_y - 30, "#F2EAE0", a=0.78)
    c.rect("mid_architecture", x + w - 3.6, top_y + 18, 3.6, gy - top_y - 30, "#F2EAE0", a=0.78)
    # Steep snow-shedding Hokkaido crimson corrugated gable/hip roof
    c.poly(
        "mid_architecture",
        [(x - 12, top_y + 22), (x + 14, top_y - 12), (x + w - 14, top_y - 12), (x + w + 12, top_y + 22)],
        grad=lin_grad(x, top_y - 12, x, top_y + 22, roof_a, roof_b),
    )
    # Standing-seam roof ridges, twin dormer windows & crisp white fascia eaves
    for ri in range(14):
        c.rect("mid_architecture", x - 4 + ri * ((w + 8) / 14.0), top_y + 18, 1.8, 4.5, "#4A1A1A", a=0.58)
    for dx_d in (x + w * 0.30, x + w * 0.70):
        c.poly("mid_architecture", [(dx_d - 10, top_y + 7), (dx_d, top_y - 4), (dx_d + 10, top_y + 7)], roof_b)
        c.rect("mid_architecture", dx_d - 6.5, top_y + 5, 13, 10, "#F2EAE0")
        c.rect("mid_architecture", dx_d - 4.2, top_y + 7, 8.4, 6.2, "#2C1E1A")
        c.rect("lit_night", dx_d - 3.2, top_y + 8, 6.4, 4.2, "#FFD880", a=0.82)
    c.rect("mid_architecture", x + 12, top_y - 14, w - 24, 3.2, "#E8D8CC")
    c.path("mid_architecture", f"M{x - 10},{top_y + 20}Q{x + w * 0.5},{top_y - 8},{x + w + 10},{top_y + 20}L{x + w + 8},{top_y + 22}Q{x + w * 0.5},{top_y - 5},{x - 8},{top_y + 22}Z", "#F2F4F8", a=0.42)
    # Cozy stacked cedar firewood shelter & red geranium barrel by cabin wall
    fx_w = x + 10
    c.rect("mid_architecture", fx_w, gy - 12, 22, 12, "#462E20")
    for lr in range(3):
        for lc in range(5):
            c.ellipse("mid_architecture", fx_w + 3.0 + lc * 4.0, gy - 2.6 - lr * 3.4, 1.8, 1.5, "#B08256" if (lr + lc) % 2 else "#8C623E")
    c.rect("mid_architecture", x + w - 26, gy - 14, 10, 12, "#6E4A32")
    c.rect("mid_architecture", x + w - 27, gy - 10, 12, 1.5, "#3E3836")
    c.ellipse("mid_architecture", x + w - 21, gy - 16, 7.0, 3.8, "#2C5E3A")
    c.ellipse("mid_architecture", x + w - 19, gy - 17, 1.8, 1.5, "#DC4848")
    # Hearth chimney emitting soft translucent curls
    c.rect("mid_architecture", x + w - 30, top_y - 24, 10, 18, "#6E6662")
    for si, (dx_s, dy_s, rx_s) in enumerate([(w - 25, -31, 5.5), (w - 19, -39, 7.5), (w - 12, -46, 9.0)]):
        c.ellipse("mid_architecture", x + dx_s, top_y + dy_s, rx_s, 3.4, "#F6F2EE", a=0.18 - si * 0.04)
    # Cozy warm amber glowing timber-mullioned cabin windows & porch door
    for wi, wx_o in enumerate((18, w * 0.5 - 11, w - 38)):
        ww_w = 22 if wi == 1 else 18
        wh_w = 34 if wi == 1 else 20
        wy_w = gy - 12 - wh_w if wi == 1 else top_y + 34
        c.rect("mid_architecture", x + wx_o - 2.0, wy_w - 2.0, ww_w + 4.0, wh_w + 4.0, "#F2EAE0")
        c.rect("mid_architecture", x + wx_o, wy_w, ww_w, wh_w, "#2C1E1A")
        c.rect("lit_night", x + wx_o + 2, wy_w + 2, ww_w - 4, wh_w - 4, "#FFD476", a=0.84)
        c.rect("mid_architecture", x + wx_o + ww_w * 0.5 - 0.7, wy_w, 1.4, wh_w, "#F2EAE0")
        c.rect("lit_night", x + wx_o + ww_w * 0.5 - 0.7, wy_w, 1.4, wh_w, "#4A2E20", a=0.84)
        c.rect("mid_architecture", x + wx_o, wy_w + wh_w * 0.5, ww_w, 1.4, "#F2EAE0")
        c.rect("lit_night", x + wx_o, wy_w + wh_w * 0.5, ww_w, 1.4, "#4A2E20", a=0.84)
    lx_v = x + w * 0.5
    c.ellipse("lit_night", lx_v, gy - 49, 2.5, 2.8, "#FFF4C2", a=0.95)
    c.glow_halo(lx_v, gy - 49, 17, "#FFE290", "#E8862C", 0.34)


def _draw_sky_yotei_and_lake(c: PlaceSceneCanvas) -> None:
    # Crisp northern Hokkaido rose-apricot-cerulean-indigo alpenglow dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A2552", "#F4A478", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#7D6B94", "#FFE6C2", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 142, 142, grad=rad_grad(480, 118, 142, "#FFF8E4", "#EE9478", 0.34, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8E0D4", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#DCE0EC", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#544C72", "#B8849C", "#FFE8CA", a=0.38, seed=23)
    c.cumulus_bank(728, 48, 166, 13, "#4C466C", "#AC7C94", "#FCE0C0", a=0.38, seed=67)
    # Graceful pair of white Hokkaido red-crowned cranes (Tancho) gliding across dusk!
    for bx, by, sc in [(342, 66, 1.05), (366, 58, 0.88), (618, 62, 0.94)]:
        c.path("sky_haze", f"M{_r(bx - 9 * sc)},{_r(by)}Q{_r(bx - 4 * sc)},{_r(by - 4.2 * sc)},{_r(bx)},{_r(by - 0.6 * sc)}Q{_r(bx + 4 * sc)},{_r(by - 4.2 * sc)},{_r(bx + 9 * sc)},{_r(by)}Q{_r(bx + 3.5 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.1 * sc)}Q{_r(bx - 3.5 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 9 * sc)},{_r(by)}Z", "#FAF6F0", a=0.84)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant indigo volcanic caldera ridges flanking Mount Yōtei
    c.path("far_horizon", "M0,180L0,140Q140,126,280,146L340,180Z", "#4D5C72", a=0.76)
    c.path("far_horizon", "M620,180L680,146Q820,126,960,138L960,180Z", "#46546A", a=0.76)

    # HERO ICON: Symmetrical snow-crowned stratovolcano MOUNT YŌTEI ("Ezo Fuji")!
    c.path(
        "mid_landmark",
        "M240,182Q354,158,426,94Q456,68,480,68Q504,68,534,94Q606,158,720,182Z",
        grad=lin_grad(380, 68, 560, 182, "#626C86", "#3A4660"),
    )
    # Alpenglow pink-ivory snow cap draped across summit crater with carved radial couloirs!
    c.path(
        "mid_landmark",
        "M408,110Q442,76,480,68Q518,76,552,110L538,118L522,108L506,124L492,112L480,126L466,112L450,124L436,108L422,118Z",
        grad=lin_grad(420, 68, 540, 126, "#FFF2E8", "#D4B8CC"),
    )
    # Sunlit western golden-pink slope wash & shaded eastern blue-violet flank
    c.path("mid_landmark", "M408,110Q442,76,480,68L480,126L466,112L450,124L436,108L422,118Z", "#FFE6D4", a=0.45)
    c.path("mid_landmark", "M480,68Q518,76,552,110L538,118L522,108L506,124L492,112L480,126Z", "#7D7A9C", a=0.28)
    # Carved snow-filled radial couloir shading veins down Mount Yōtei flanks
    for x_top, x_bot, col_c in [
        (466, 356, "#9AA4BE"), (474, 412, "#B4B8CC"), (490, 542, "#2E3A54"), (502, 608, "#2A364E"),
    ]:
        c.poly("mid_landmark", [(x_top, 118), (x_top + 4, 118), (x_bot + 16, 178), (x_bot, 178)], col_c, a=0.30)
    # Fine distant secondary Ezo spruce silhouette row behind lakeside forest
    for pi_s in range(38):
        sx_f = 204 + pi_s * 15.0
        if 438 <= sx_f <= 522:
            continue
        sh_f = 15 + ((pi_s * 23) % 12)
        c.poly("mid_landmark", [(sx_f - 4.2, 181), (sx_f, 181 - sh_f), (sx_f + 4.2, 181)], "#17342E", a=0.82)
    # Dense sweeping belt of distant Hokkaido Ezo pine forest ringing Lake Tōya shore!
    for pi_s in range(44):
        sx_f = 196 + pi_s * 13.0
        if 442 <= sx_f <= 518:
            continue
        sh_f = 11 + ((pi_s * 17) % 10)
        c.poly("mid_landmark", [(sx_f - 4.8, 181), (sx_f, 181 - sh_f), (sx_f + 4.8, 181)], "#1F3F36" if pi_s % 2 else "#294D40", a=0.90)
    # Tiny distant lakeside onsen village warm amber window flecks beneath the forest!
    for lx_v in (296, 312, 326, 636, 650, 668):
        c.rect("lit_night", lx_v, 176, 3.2, 2.2, "#FFE08C", a=0.78)
    # Delicate pine-clad volcanic Nakajima islet centered at base of Mount Yōtei
    c.path("mid_landmark", "M438,180Q480,162,522,180Z", "#26483A")
    for px_i in range(9):
        ix = 446 + px_i * 8.5
        c.poly("mid_landmark", [(ix - 4.0, 178), (ix, 161 - (px_i % 3) * 4), (ix + 4.0, 178)], "#1D3B30")

    # Glassy cobalt-teal Lake Tōya reflecting Mount Yōtei's inverted snow cone!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#245C78", "#0E2D42"))
    # Inverted shimmering cone reflection of snow-capped Mount Yōtei
    c.poly("mid_water", [(384, 182), (576, 182), (506, 224), (454, 224)], "#9A9AB4", a=0.28)
    c.poly("mid_water", [(434, 208), (526, 208), (496, 226), (464, 226)], "#F8E4D8", a=0.30)
    for si in range(28):
        sy_r = 181 + si * 1.85
        spread = 28 + si * 3.0
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.55 + (si % 3) * 0.22)
        c.rect("mid_water", 480 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#F8E2CE" if si % 2 == 0 else "#A8C6DC", a=0.38 - si * 0.008)
    for gi in range(300):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 113) * 2246822519) >> 14) & 0xFFFF
        c.rect("mid_water", 10 + (hx % 940), 182 + (hy % 46), 12 + (gi % 4) * 6, 1.1, "#CBE8F2" if gi % 2 else "#FFE2BE", a=0.34)
    # Tiny peaceful wooden rowboat drifting across glassy lake left of Nakajima islet
    bx_r, by_r = 342, 208
    c.path("mid_water", f"M{bx_r - 18},{by_r}Q{bx_r},{by_r + 6},{bx_r + 18},{by_r}L{bx_r + 14},{by_r + 4}L{bx_r - 14},{by_r + 4}Z", "#5C3A28")
    c.rect("mid_water", bx_r - 10, by_r - 2.0, 20, 2.0, "#B88A5A")
    c.ellipse("lit_night", bx_r + 14, by_r - 3.0, 1.9, 2.2, "#FFF2C0", a=0.92)


def _draw_farm_forest_and_shore(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Low weathered Hokkaido timber split-rail lakeside fence framing pasture edge
    for fx_p in range(214, 748, 44):
        c.rect("mid_architecture", fx_p - 1.8, gy - 18, 3.6, 18, "#6E543C")
    for ry_f in (gy - 14, gy - 8):
        c.rect("mid_architecture", 214, ry_f, 534, 2.0, "#8C6E52")

    # Iconic crimson-roofed Hokkaido timber dairy barn w/ silo & cozy lodge!
    _hokkaido_cabin(c, 8, 212, 134, "#A63B32", "#68201E", True)
    _hokkaido_cabin(c, 772, 180, 138, "#9E362E", "#621D1B", False)

    # Sliver-white Hokkaido Shirakaba silver birch trees & Ezo spruces framing Mt. Yōtei!
    _birch_tree(c, "near_street", 238, gy - 2, 108, 10)
    _birch_tree(c, "near_street", 726, gy - 2, 112, -10)
    _ezo_spruce(c, "near_street", 276, gy - 2, 74, 34)
    _ezo_spruce(c, "near_street", 688, gy - 2, 78, 36)

    # Delicate golden-autumn grass tufts & wildflowers tucked along split-rail fence!
    for gx_f in range(224, 742, 22):
        h_g = 6 + ((gx_f * 13) % 7)
        c.poly("near_street", [(gx_f - 5, gy - 2), (gx_f - 1, gy - h_g - 2), (gx_f + 3, gy - 2)], "#8E7A3E" if (gx_f // 22) % 2 else "#5E7A42")
        c.poly("near_street", [(gx_f - 2, gy - 2), (gx_f + 3, gy - h_g), (gx_f + 6, gy - 2)], "#B89448", a=0.78)
    # Cozy timber lakeshore viewing pier extending gently in front of fence
    c.rect("near_street", 456, gy - 5, 48, 3.2, "#8B684A")
    for px_p in (460, 479, 498):
        c.rect("near_street", px_p, gy - 12, 3.2, 12, "#5E4430")
    # Cozy warm Hokkaido timber post lanterns along lakeshore promenade
    for lx_p in (312, 424, 536, 648):
        c.rect("near_street", lx_p - 2.0, gy - 44, 4.0, 44, "#4A3A30")
        c.rect("near_street", lx_p - 4.6, gy - 46, 9.2, 2.4, "#362A24")
        c.ellipse("lit_night", lx_p, gy - 42, 2.5, 3.2, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 42, 16, "#FFE290", "#E8862C", 0.34)

    # Subtle glowing golden fireflies / dusk frost sparkles near birch leaves
    for fi_h in range(14):
        s1, s2 = (fi_h + 3) * 89, (fi_h + 11) * 149
        hx = ((s1 * 2654435761) >> 14) & 0xFFFF
        hy = ((s2 * 2246822519) >> 14) & 0xFFFF
        fx_h = 220 + (hx % 520)
        fy_h = 158 + (hy % 64)
        c.ellipse("lit_night", fx_h, fy_h, 1.3, 1.3, "#FFF6B0", a=0.80)
        c.glow_halo(fx_h, fy_h, 5.5, "#FFE890", "#E8A236", 0.22)

    # Frosted volcanic-granite lakeshore stone promenade foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8B847E", "#5A5554"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 4.2, "#A8A29C", a=0.72)
    row_ys = [gy + 5, gy + 18, gy + 34, gy + 54, gy + 75, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 15 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#989088", "#867E78", "#A09890", "#7C7672", "#908882"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.3, y0 + 1.1), (sx0 + step - 1.3, y0 + 1.1), (sx0 + step + 2.0, y1 - 1.1), (sx0 - 1.4, y1 - 1.1)],
                tone,
                a=0.80,
            )
    # Fine granite & fallen golden birch leaf flecks (independent Knuth primes!)
    for gi in range(740):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 233) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFEAE4" if gi % 2 else "#383436", a=0.28)
    for bi_f in range(34):
        s1 = (bi_f + 5) * 97 + (0 if bi_f % 2 == 0 else 311)
        s2 = (bi_f + 17) * 191 + (0 if bi_f % 2 == 0 else 547)
        hx = ((s1 * 2654435761) >> 14) & 0xFFFF
        hy = ((s2 * 2246822519) >> 14) & 0xFFFF
        bx_f = 188 + (hx % 120) if bi_f % 2 == 0 else 652 + (hx % 120)
        c.ellipse("ground_surface", bx_f, gy + 4 + (hy % 34), 2.3, 1.2, "#E8A638" if bi_f % 2 else "#C86E2E", a=0.72)
    for lx_p in (112, 312, 424, 536, 648, 862):
        c.ellipse("ground_surface", lx_p, gy + 18, 44, 10, grad=rad_grad(lx_p, gy + 18, 44, "#F6C06C", "#5A5554", 0.24, 0.0))


def build_hokkaido() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/hokkaido",
        "Hokkaido",
        "Mount Yōtei · Lake Tōya · Shirakaba Birches · Dairy Barn",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_yotei_and_lake(c)
    _draw_farm_forest_and_shore(c)
    return c.to_scene_dict()
