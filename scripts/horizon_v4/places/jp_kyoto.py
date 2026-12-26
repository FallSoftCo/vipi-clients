"""#181 Japan · Kyoto — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Kinkaku-ji Golden Pavilion & Mirror Pond (shard-04):
  - Luminous Kyoto autumn maple-gold-rose-indigo twilight sky with soaring cranes,
    soft layered cumulus banks, crescent moon & 56 twinkling stars
  - Far horizon: Soft layered emerald-amber Kinugasa & Higashiyama foothills
  - Iconic hero landmark: Three-tiered gold-leaf KINKAKU-JI (Golden Pavilion)
    perched above glassy Kyōko-chi (Mirror Pond), crowned with upturned cypress-
    shingle roofs, delicate golden phoenix finial, glowing shōji screen panels
    & shimmering inverted golden reflection rippling across Mirror Pond!
  - Japanese garden framing: Sculpted crimson/scarlet MOMIJI autumn Japanese
    maples, clipped cloud-pruned black pines, mossy carved granite tōrō stone
    lanterns, red-barked cedar bridges & hand-laid mossy granite flagstones!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _momiji_maple(
    c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float, crimson: bool
) -> None:
    tx = x + lean
    ty = base_y - h
    # Graceful curving dark-bark Japanese maple trunk & spreading boughs
    c.path(
        layer,
        f"M{_r(x - 3.6)},{_r(base_y)}Q{_r(x + lean * 0.4 - 2.0)},{_r(base_y - h * 0.55)},{_r(tx - 1.5)},{_r(ty + 8)}"
        f"L{_r(tx + 1.5)},{_r(ty + 8)}Q{_r(x + lean * 0.4 + 2.0)},{_r(base_y - h * 0.55)},{_r(x + 3.6)},{_r(base_y)}Z",
        "#48342E",
    )
    for bx_o, by_o in [(-22, -4), (24, -6), (-12, -14), (12, -12)]:
        c.path(layer, f"M{_r(tx)},{_r(ty + 10)}L{_r(tx + bx_o)},{_r(ty + by_o)}L{_r(tx + bx_o + 1.8)},{_r(ty + by_o + 2.0)}L{_r(tx + 1.8)},{_r(ty + 12)}Z", "#382824")
    cols = (
        ["#8E2622", "#B8362C", "#D85434", "#EA7E3E", "#701C1B"]
        if crimson
        else ["#A65424", "#CC762E", "#E69E3C", "#F2BE4E", "#843E1C"]
    )
    for ox, oy, rx, ry, ci in [
        (-26, -2, 22, 9.0, 0), (26, -4, 21, 8.5, 1), (-6, -16, 25, 10.0, 2),
        (10, -8, 21, 8.5, 3), (-16, 7, 17, 7.0, 4), (16, 7, 17, 7.0, 4),
    ]:
        cx_l, cy_l = tx + ox, ty + oy
        c.poly(
            layer,
            [
                (cx_l - rx, cy_l + 2), (cx_l - rx * 0.6, cy_l - ry * 0.72), (cx_l, cy_l - ry),
                (cx_l + rx * 0.58, cy_l - ry * 0.68), (cx_l + rx, cy_l + 1),
                (cx_l + rx * 0.5, cy_l + ry * 0.5), (cx_l - rx * 0.5, cy_l + ry * 0.48),
            ],
            cols[ci],
        )
    # Individual dappled maple-leaf jewel highlights across canopy!
    import random
    rng_m = random.Random(int(x) * 31 + (1 if crimson else 7))
    for _ in range(34):
        fx_m = tx + rng_m.uniform(-42, 42)
        fy_m = ty + rng_m.uniform(-24, 10)
        c.ellipse(layer, fx_m, fy_m, rng_m.uniform(2.2, 4.0), rng_m.uniform(1.4, 2.2), cols[rng_m.randint(2, 3)], a=0.78)


def _toro_stone_lantern(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    c.rect("near_street", x - 6.8, gy - 5, 13.6, 5, "#6E6E68")
    c.rect("near_street", x - 3.6, gy - 20, 7.2, 15, "#84827A")
    c.rect("near_street", x - 7.2, gy - 23, 14.4, 3.2, "#6E6E68")
    c.rect("near_street", x - 4.8, gy - 30, 9.6, 7.0, "#7C7A72")
    c.ellipse("lit_night", x, gy - 26.5, 2.8, 3.0, "#FFF4C2", a=0.95)
    c.glow_halo(x, gy - 26.5, 17, "#FFE290", "#E8862C", 0.34)
    # Wide sweeping curved granite lantern hood & moss tuft
    c.path("near_street", f"M{x - 11.5},{gy - 30}Q{x},{gy - 40},{x + 11.5},{gy - 30}Z", "#6A6A64")
    c.ellipse("near_street", x - 4.0, gy - 34, 4.0, 1.5, "#4E7244", a=0.72)
    c.ellipse("near_street", x, gy - 37.5, 2.2, 2.6, "#7A7A72")


def _kinkakuji_pavilion(c: PlaceSceneCanvas, gy: float) -> None:
    cx = 480.0
    base_y = 186.0
    # Granite foundation terrace & mossy rock outcrop rising above Mirror Pond
    c.path("mid_landmark", f"M356,{base_y + 4}Q480,{base_y - 4},604,{base_y + 4}L604,{base_y + 8}L356,{base_y + 8}Z", "#5D5B56")
    # Tier 1: White plaster & dark cypress timber Shinden-zukuri ground floor!
    c.rect("mid_landmark", cx - 86, base_y - 26, 172, 26, "#EDE4D4")
    for px_t in range(9):
        c.rect("mid_landmark", cx - 82 + px_t * 20.0, base_y - 26, 2.8, 26, "#4A3628")
    # Tier 1 sculpted eaves brackets & projecting lakeside timber terrace railing!
    c.rect("mid_landmark", cx - 94, base_y - 4, 188, 3.0, "#4A3628")
    for bi_t in range(19):
        c.rect("mid_landmark", cx - 92 + bi_t * 10.2, base_y - 11, 1.8, 7.5, "#4A3628")
    c.rect("mid_landmark", cx - 94, base_y - 12, 188, 1.8, "#5E4230")
    for wi in range(4):
        wx = cx - 64 + wi * 34
        c.rect("mid_landmark", wx, base_y - 20, 22, 16, "#36261E")
        c.rect("lit_night", wx + 2, base_y - 18, 18, 12, "#FFD880", a=0.78)
        c.rect("mid_landmark", wx + 10.4, base_y - 20, 1.2, 16, "#4A3628")
        c.rect("lit_night", wx + 10.4, base_y - 20, 1.2, 16, "#4A3628", a=0.84)
        c.rect("mid_landmark", wx, base_y - 12.6, 22, 1.0, "#4A3628")
        c.rect("lit_night", wx, base_y - 12.6, 22, 1.0, "#4A3628", a=0.84)
    # Sculpted cloud-pruned Japanese black pines (niwaki) perched beside Golden Pavilion!
    for px_n, lean_n in [(378, -6), (582, 6)]:
        c.path("mid_landmark", f"M{px_n - 2},{base_y + 2}Q{px_n + lean_n},{base_y - 16},{px_n + lean_n * 1.4},{base_y - 28}L{px_n + lean_n * 1.4 + 2},{base_y - 28}Q{px_n + lean_n + 2},{base_y - 16},{px_n + 2},{base_y + 2}Z", "#4A3830")
        for ox, oy, rx in [(-8, -18, 12), (8, -22, 11), (0, -30, 13)]:
            c.ellipse("mid_landmark", px_n + lean_n + ox, base_y + oy, rx, 4.4, "#234C36")
            c.ellipse("mid_landmark", px_n + lean_n + ox - 2, base_y + oy - 1.2, rx * 0.65, 2.2, "#3E7048", a=0.70)
    # Dramatic upturned cypress-shingle Tier 1 roof eave
    c.path(
        "mid_landmark",
        f"M{cx - 108},{base_y - 24}Q{cx - 72},{base_y - 34},{cx - 56},{base_y - 40}"
        f"L{cx + 56},{base_y - 40}Q{cx + 72},{base_y - 34},{cx + 108},{base_y - 24}"
        f"Q{cx + 68},{base_y - 20},{cx},{base_y - 22}Q{cx - 68},{base_y - 20},{cx - 108},{base_y - 24}Z",
        grad=lin_grad(cx - 108, base_y - 40, cx + 108, base_y - 22, "#4B4440", "#282426"),
    )
    # Tier 2: Glowing GOLD-LEAF Buke-zukuri middle floor!
    c.rect("mid_landmark", cx - 62, base_y - 62, 124, 24, grad=lin_grad(cx - 62, base_y - 62, cx + 62, base_y - 38, "#F4CA56", "#C69028"))
    c.rect("mid_landmark", cx - 68, base_y - 42, 136, 2.2, "#B47A1E")
    for bi in range(13):
        c.rect("mid_landmark", cx - 65 + bi * 10.6, base_y - 49, 1.8, 7.0, "#B47A1E")
    for wi in range(4):
        wx = cx - 48 + wi * 26
        c.rect("mid_landmark", wx, base_y - 57, 16, 13, "#6E4A16")
        c.rect("lit_night", wx + 1.5, base_y - 55.5, 13, 10, "#FFE89A", a=0.86)
        c.rect("mid_landmark", wx + 7.4, base_y - 57, 1.2, 13, "#7A5218")
        c.rect("lit_night", wx + 7.4, base_y - 57, 1.2, 13, "#6A4614", a=0.84)
    # Tier 2 upturned cypress-shingle roof
    c.path(
        "mid_landmark",
        f"M{cx - 84},{base_y - 60}Q{cx - 56},{base_y - 70},{cx - 42},{base_y - 75}"
        f"L{cx + 42},{base_y - 75}Q{cx + 56},{base_y - 70},{cx + 84},{base_y - 60}"
        f"Q{cx + 52},{base_y - 56},{cx},{base_y - 58}Q{cx - 52},{base_y - 56},{cx - 84},{base_y - 60}Z",
        grad=lin_grad(cx - 84, base_y - 75, cx + 84, base_y - 58, "#4B4440", "#282426"),
    )
    # Tier 3: Luminous Zen-style square gold-leaf top chamber & bell-shaped katōmado windows!
    c.rect("mid_landmark", cx - 34, base_y - 95, 68, 22, grad=lin_grad(cx - 34, base_y - 95, cx + 34, base_y - 73, "#F8D664", "#D09A2E"))
    for wi in range(2):
        wx = cx - 22 + wi * 28
        c.path("mid_landmark", f"M{wx},{base_y - 78}L{wx},{base_y - 88}Q{wx + 8},{base_y - 93},{wx + 16},{base_y - 88}L{wx + 16},{base_y - 78}Z", "#6A4614")
        c.path("lit_night", f"M{wx + 2},{base_y - 79}L{wx + 2},{base_y - 87}Q{wx + 8},{base_y - 91},{wx + 14},{base_y - 87}L{wx + 14},{base_y - 79}Z", "#FFF0B0", a=0.90)
    # Graceful sweeping pyramidal top roof crowned with iconic GOLDEN PHOENIX (Hōō)!
    c.path(
        "mid_landmark",
        f"M{cx - 54},{base_y - 93}Q{cx - 24},{base_y - 108},{cx},{base_y - 122}"
        f"Q{cx + 24},{base_y - 108},{cx + 54},{base_y - 93}"
        f"Q{cx + 28},{base_y - 89},{cx},{base_y - 91}Q{cx - 28},{base_y - 89},{cx - 54},{base_y - 93}Z",
        grad=lin_grad(cx - 54, base_y - 122, cx + 54, base_y - 91, "#4B4440", "#242022"),
    )
    # Grounded golden sphere & soaring Hōō phoenix finial!
    c.rect("mid_landmark", cx - 1.2, base_y - 126, 2.4, 8.0, "#F4CA56")
    c.ellipse("mid_landmark", cx, base_y - 127.5, 2.8, 2.8, "#FFE278")
    c.path("mid_landmark", f"M{cx - 6.5},{base_y - 132}Q{cx},{base_y - 136},{cx + 7.5},{base_y - 131}Q{cx + 2},{base_y - 129},{cx},{base_y - 127}Q{cx - 3},{base_y - 129},{cx - 6.5},{base_y - 132}Z", "#FFE888")
    # Warm golden radiance encircling the Golden Pavilion at Blue Hour!
    c.glow_halo(cx, base_y - 58, 92, "#FFE68C", "#E09A26", 0.24)


def _draw_sky_and_pond(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Luminous Kyoto autumn maple-gold-rose-indigo twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A2250", "#F4A268", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#A65A76", "#FFE4AE", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 144, 144, grad=rad_grad(480, 118, 144, "#FFF6D8", "#EE8E58", 0.36, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F8D8C2", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E4BECA", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#5E3E6E", "#C27488", "#FFE6BA", a=0.38, seed=13)
    c.cumulus_bank(728, 48, 166, 13, "#543866", "#B66A7E", "#FCE0B0", a=0.38, seed=71)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Soft Kinugasa-yama forested foothills tinted emerald, crimson & amber
    c.path("far_horizon", "M0,188L0,138Q180,108,360,138Q520,160,680,126Q820,104,960,132L960,188Z", "#3B4A4A", a=0.88)
    for ci_t in range(44):
        tx_t = ci_t * 22.5
        col_t = ["#284E3A", "#345C42", "#7E3228", "#A65A2C", "#244634"][ci_t % 5]
        c.ellipse("far_horizon", tx_t, 164 - (ci_t % 3) * 6, 18 + (ci_t % 3) * 4, 11, col_t, a=0.86)

    # Glassy Kyōko-chi (Mirror Pond) reflecting the Golden Pavilion!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#244C4E", "#0E242B"))
    # Inverted shimmering gold reflection of Kinkaku-ji!
    c.rect("mid_water", 412, 188, 136, 36, "#E6B442", a=0.28)
    for ri in range(12):
        ry = 190 + ri * 3.0
        w_r = 152 - ri * 6.0
        c.rect("mid_water", 480 - w_r * 0.5 + (ri % 3 - 1) * 4, ry, w_r, 1.3, "#FFE284" if ri % 2 == 0 else "#A87424", a=0.40)
    for gi in range(280):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 127) * 2246822519) >> 14) & 0xFFFF
        c.rect("mid_water", 10 + (hx % 940), 182 + (hy % 46), 12 + (gi % 4) * 6, 1.1, "#D2E8E2" if gi % 2 else "#FFE2A2", a=0.34)
    # Mossy cloud-pine volcanic boulders jutting gently from Mirror Pond
    for rx_p, rw_p in [(248, 28), (308, 20), (656, 26), (718, 30)]:
        c.path("mid_water", f"M{rx_p - rw_p},{gy - 8}Q{rx_p},{gy - 22},{rx_p + rw_p},{gy - 8}Z", "#52504C")
        c.ellipse("mid_water", rx_p - 4, gy - 16, 10, 4.0, "#3A643E", a=0.78)
    # Subtle koi carp glints swimming past pond rocks
    for kx, ky, kcol in [(332, 220, "#F06E38"), (358, 224, "#FAF4EC"), (606, 222, "#F29834"), (634, 218, "#E04832")]:
        c.ellipse("mid_water", kx, ky, 5.2, 1.8, kcol, a=0.82)

    # HERO ICON: Three-tiered gold-leaf KINKAKU-JI (Golden Pavilion)!
    _kinkakuji_pavilion(c, gy)


def _draw_garden_and_stone_walk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Low weathered bamboo-and-timber garden fence framing Mirror Pond shore (with vertical slats!)
    for fx_p in range(18, 232, 34):
        c.rect("mid_architecture", fx_p - 1.6, gy - 16, 3.2, 16, "#6A5638")
        c.rect("mid_architecture", fx_p + 10, gy - 14, 1.6, 14, "#8E764C", a=0.78)
        c.rect("mid_architecture", fx_p + 21, gy - 14, 1.6, 14, "#8E764C", a=0.78)
    for fx_p in range(728, 946, 34):
        c.rect("mid_architecture", fx_p - 1.6, gy - 16, 3.2, 16, "#6A5638")
        c.rect("mid_architecture", fx_p + 10, gy - 14, 1.6, 14, "#8E764C", a=0.78)
        c.rect("mid_architecture", fx_p + 21, gy - 14, 1.6, 14, "#8E764C", a=0.78)
    for x0_f, w_f in [(18, 214), (728, 218)]:
        c.rect("mid_architecture", x0_f, gy - 13, w_f, 2.0, "#9A8052")
        c.rect("mid_architecture", x0_f, gy - 7, w_f, 2.0, "#866E46")

    # Sculpted crimson & golden MOMIJI autumn Japanese maples framing Golden Pavilion!
    _momiji_maple(c, "near_street", 94, gy - 2, 118, 12, True)
    _momiji_maple(c, "near_street", 218, gy - 2, 92, -8, False)
    _momiji_maple(c, "near_street", 742, gy - 2, 96, 8, False)
    _momiji_maple(c, "near_street", 866, gy - 2, 122, -12, True)

    # Mossy carved granite tōrō stone lanterns glowing gently at dusk!
    for lx_t in (156, 312, 648, 804):
        _toro_stone_lantern(c, lx_t, gy - 1)

    # Soft dusk fireflies twinkling across Mirror Pond & maples
    for fi_k in range(20):
        s1, s2 = (fi_k + 7) * 89, (fi_k + 19) * 157
        hx = ((s1 * 2654435761) >> 14) & 0xFFFF
        hy = ((s2 * 2246822519) >> 14) & 0xFFFF
        c.ellipse("lit_night", 180 + (hx % 600), 152 + (hy % 72), 1.3, 1.3, "#FFF6B0", a=0.82)
        c.glow_halo(180 + (hx % 600), 152 + (hy % 72), 5.5, "#FFE890", "#E8A236", 0.22)

    # Hand-laid mossy Kyoto granite garden flagstones foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#7E7A72", "#504E4A"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 5.0, "#4B6E42", a=0.72)
    row_ys = [gy + 5, gy + 18, gy + 34, gy + 54, gy + 75, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 14 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#8A867E", "#78746D", "#948F86", "#6D6963", "#827E76"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.4, y0 + 1.2), (sx0 + step - 1.4, y0 + 1.2), (sx0 + step + 2.0, y1 - 1.2), (sx0 - 1.5, y1 - 1.2)],
                tone,
                a=0.80,
            )
            if hx % 4 == 0:
                c.ellipse("ground_surface", sx0 + 2.5, y1 - 1.1, 6.2, 1.7, "#446A3E", a=0.58)
    # Fine Kyoto granite flecks & scattered fallen scarlet/gold momiji maple leaves!
    import random
    rng_k = random.Random(181)
    for gi in range(720):
        c.rect("ground_surface", rng_k.uniform(4, 956), rng_k.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EAE4DA" if gi % 2 else "#343230", a=0.28)
    for mi_f in range(56):
        mx_f = rng_k.uniform(36, 265) if mi_f % 2 == 0 else rng_k.uniform(695, 924)
        c.ellipse("ground_surface", mx_f, rng_k.uniform(gy + 4, gy + 42), 2.4, 1.3, "#D6402C" if mi_f % 2 else "#E8A236", a=0.78)
    for lx_t in (156, 312, 480, 648, 804):
        c.ellipse("ground_surface", lx_t, gy + 18, 46, 11, grad=rad_grad(lx_t, gy + 18, 46, "#FFD078", "#504E4A", 0.24, 0.0))


def build_kyoto() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/kyoto",
        "Kyoto",
        "Kinkaku-ji · Mirror Pond · Autumn Maples · Stone Lanterns",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_pond(c)
    _draw_garden_and_stone_walk(c)
    return c.to_scene_dict()
