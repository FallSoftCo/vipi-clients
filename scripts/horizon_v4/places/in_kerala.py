"""#171 India · Kerala — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Kerala Backwaters, Kettuvallam & Cheena Vala (shard-04):
  - Luminous monsoon-dusk amber-rose-jade-indigo sky with soaring white egrets,
    soft layered cumulus banks, crescent moon & 54 twinkling stars
  - Far horizon: Misty emerald-teal palm-fringed lagoon islands across glassy
    Vembanad Lake reflecting golden sky ribbons & warm lantern light!
  - Dual iconic Kerala landmarks:
      • Left-center: Curved woven-coir thatched KETTUVALLAM rice houseboat with
        wooden deck railing, carved portholes, glowing brass bow lantern & wake!
      • Right-center: Monumental cantilevered teak-and-bamboo CHINESE FISHING
        NETS (Cheena Vala) suspended with counterweight boulders over the lagoon!
  - Foreground jetty & laterite bank: Leaning coconut palms with coconuts,
    crimson hibiscus shrubs, elephant-ear taro fronds, moored wooden vallam
    canoe, brass nilavilakku-inspired lamp posts & damp mossy laterite stones!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _palm_tree(
    c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float
) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(
        layer,
        f"M{_r(x - 3.6)},{_r(base_y)}Q{_r(x + lean * 0.42 - 2.2)},{_r(base_y - h * 0.55)},{_r(tx - 1.8)},{_r(ty)}"
        f"L{_r(tx + 1.8)},{_r(ty)}Q{_r(x + lean * 0.42 + 2.2)},{_r(base_y - h * 0.55)},{_r(x + 3.6)},{_r(base_y)}Z",
        "#684D3A",
    )
    for fi in range(8):
        fx = x + lean * (fi / 8.0)
        fy = base_y - (fi + 1) * (h / 9.0)
        c.rect(layer, fx - 2.6, fy, 5.2, 1.3, "#443022", a=0.55)
    for cx_c, cy_c, ccol in [(-2.4, 2.4, "#6A5024"), (2.3, 2.8, "#563E1C")]:
        c.ellipse(layer, tx + cx_c, ty + cy_c, 2.5, 2.3, ccol)
    for dx, dy, cx_o, cy_o, col in [
        (-36, 15, -20, -13, "#215036"),
        (-28, -14, -15, -24, "#356E44"),
        (-6, -26, -3, -30, "#4F8850"),
        (22, -20, 14, -26, "#356E44"),
        (36, 13, 20, -13, "#1F4B34"),
        (20, 24, 15, -2, "#183B28"),
        (-20, 24, -14, -2, "#183B28"),
        (10, -24, 8, -28, "#2C603C"),
    ]:
        c.path(
            layer,
            f"M{_r(tx)},{_r(ty)}Q{_r(tx + cx_o)},{_r(ty + cy_o)},{_r(tx + dx)},{_r(ty + dy)}"
            f"Q{_r(tx + cx_o * 0.58)},{_r(ty + cy_o * 0.28)},{_r(tx)},{_r(ty + 2.2)}Z",
            col,
        )


def _kettuvallam_houseboat(c: PlaceSceneCanvas, x: float, y: float) -> None:
    # Drawn on mid_water so waterline & reflection sit serenely on the emerald lagoon!
    # Graceful upturned dark jackfruit-wood plank hull
    c.path(
        "mid_water",
        f"M{x - 78},{y - 8}Q{x - 62},{y + 8},{x - 36},{y + 8}L{x + 44},{y + 8}Q{x + 68},{y + 8},{x + 84},{y - 12}"
        f"L{x + 76},{y - 14}Q{x + 56},{y + 2},{x + 42},{y + 2}L{x - 36},{y + 2}Q{x - 56},{y + 2},{x - 72},{y - 12}Z",
        grad=lin_grad(x - 78, y - 14, x + 84, y + 8, "#5A3824", "#2E1A10"),
    )
    # Coir-tied golden bamboo & palm-thatch arched canopy (valavara!)
    c.path(
        "mid_water",
        f"M{x - 52},{y + 2}Q{x - 36},{y - 36},{x - 4},{y - 36}L{x + 28},{y - 36}Q{x + 54},{y - 34},{x + 60},{y + 2}Z",
        grad=lin_grad(x, y - 36, x, y + 2, "#B89056", "#6A4E2A"),
    )
    # Woven bamboo ribbing arches across the curved hull roof
    for ri in range(6):
        rx = x - 34 + ri * 15.5
        c.path("mid_water", f"M{rx},{y + 1}Q{rx + 2},{y - 24},{rx + 6},{y - 35}L{rx + 8},{y - 35}Q{rx + 4},{y - 24},{rx + 2},{y + 1}Z", "#4D361C", a=0.58)
    # Carved warm amber cabin windows glowing across emerald lagoon at Blue Hour!
    for wi in range(3):
        wx = x - 28 + wi * 24
        c.rect("mid_water", wx, y - 17, 16, 12, "#2A1B12")
        c.rect("lit_night", wx + 1.5, y - 15.5, 13, 9, "#FFD476", a=0.84)
        c.rect("mid_water", wx + 7.4, y - 16, 1.2, 10, "#4E3422")
        c.rect("lit_night", wx + 7.4, y - 16, 1.2, 10, "#4E3422", a=0.82)
        # Shimmering vertical light reflection beneath each window
        c.rect("lit_night", wx + 2, y + 10, 12, 16, "#FFD476", a=0.20)
    # Glowing brass hurricane bow lantern hanging at the prow
    c.ellipse("lit_night", x + 76, y - 16, 2.5, 3.0, "#FFF4C4", a=0.95)
    c.glow_halo(x + 76, y - 16, 15, "#FFE290", "#E8862C", 0.34)
    # Soft trailing water wake ripples along waterline
    for wi_r, rx_w, rw in [(0, x - 86, 34), (1, x - 12, 118), (2, x + 56, 36)]:
        c.rect("mid_water", rx_w, y + 8.5 + wi_r * 3.0, rw, 1.2, "#D2EAE2", a=0.45)


def _chinese_fishing_net(c: PlaceSceneCanvas, base_x: float, base_y: float) -> None:
    # Iconic Fort Kochi cantilevered teak-and-bamboo Cheena Vala!
    # Vertical shore timber tripod A-frame anchored onto bank/water pilings
    pivot_x, pivot_y = base_x - 28, base_y - 44
    for px_o in (-10, 10):
        c.poly("mid_landmark", [(base_x + px_o - 2.2, base_y + 18), (base_x + px_o + 2.2, base_y + 18), (pivot_x + 2, pivot_y), (pivot_x - 2, pivot_y)], "#543828")
    # Heavy diagonal main cantilever arm sweeping gracefully out over the water
    tip_x, tip_y = base_x - 118, base_y - 106
    tail_x, tail_y = base_x + 48, base_y - 8
    c.poly("mid_landmark", [(tail_x, tail_y - 2.2), (tip_x, tip_y - 2.6), (tip_x, tip_y + 2.6), (tail_x, tail_y + 2.2)], "#684632")
    # Secondary stabilizing brace beam
    c.poly("mid_landmark", [(base_x - 8, base_y - 12), (tip_x + 34, tip_y + 20), (tip_x + 37, tip_y + 23), (base_x - 5, base_y - 9)], "#4A3022")
    # Three suspended hanging granite counterweight boulders tied by ropes at shore tail!
    for bi, bx_o in enumerate((tail_x - 18, tail_x - 4, tail_x + 10)):
        rope_len = 22 + bi * 5
        c.rect("mid_landmark", bx_o - 0.6, tail_y - 14 + bi * 6, 1.2, rope_len, "#3C2C24", a=0.78)
        c.ellipse("mid_landmark", bx_o, tail_y - 14 + bi * 6 + rope_len, 4.6, 5.4, "#5E5858")
        c.ellipse("mid_landmark", bx_o - 1.2, tail_y - 16 + bi * 6 + rope_len, 2.0, 2.2, "#8E8684", a=0.52)
    # Spreading bamboo spider-arms suspending delicate dipped net above lagoon
    net_cx, net_cy = tip_x, tip_y + 62
    for dx_s, dy_s in [(-48, 10), (48, 10), (-28, 22), (28, 22)]:
        c.poly("mid_landmark", [(tip_x - 1.2, tip_y), (net_cx + dx_s - 1.2, net_cy + dy_s), (net_cx + dx_s + 1.2, net_cy + dy_s), (tip_x + 1.2, tip_y)], "#5E402C", a=0.90)
    # Translucent hanging mesh net diamond pouch with woven criss-cross cordage!
    c.poly(
        "mid_landmark",
        [(net_cx - 48, net_cy + 10), (net_cx, net_cy + 30), (net_cx + 48, net_cy + 10), (net_cx, net_cy - 6)],
        "#24343C",
        a=0.38,
    )
    for ni in range(11):
        t = ni / 10.0
        nx = net_cx - 42 + t * 84
        c.rect("mid_landmark", nx, net_cy - 2 + abs(t - 0.5) * 20, 0.9, 24 - abs(t - 0.5) * 18, "#E8D9BE", a=0.52)
    for hi in range(4):
        hy = net_cy + hi * 5.2
        hw = 44 - hi * 9.0
        c.rect("mid_landmark", net_cx - hw, hy, hw * 2, 0.8, "#E8D9BE", a=0.45)
    # Timber pier pilings anchoring shore-side counterweight platform
    for pxi in (-22, -4, 14, 32):
        c.rect("mid_landmark", base_x + pxi, base_y - 6, 3.0, 26, "#4A3022")
    c.rect("mid_landmark", base_x - 26, base_y - 8, 64, 3.2, "#7C5638")
    # Warm timber hanging lantern slung from cantilever pivot
    c.ellipse("lit_night", pivot_x, pivot_y + 10, 2.6, 3.2, "#FFF4C2", a=0.94)
    c.glow_halo(pivot_x, pivot_y + 10, 16, "#FFE290", "#E8862C", 0.34)


def _malabar_cottage(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    # Traditional Kerala whitewashed lime-plaster & warm terracotta Mangalore-tiled cottage!
    c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, "#F4E8D4", "#D8C8AE"))
    c.rect("mid_architecture", x - 2, gy - 12, w + 4, 12, "#8E4432")
    # Sloped double-eave Mangalore terracotta clay-tile hip roof with ridge vents
    c.poly(
        "mid_architecture",
        [(x - 14, top_y + 24), (x + 14, top_y - 12), (x + w - 14, top_y - 12), (x + w + 14, top_y + 24)],
        grad=lin_grad(x, top_y - 12, x, top_y + 24, "#B84C36", "#742C20"),
    )
    for row_t in range(4):
        ry_t = top_y - 5 + row_t * 7.0
        inset = 10 - row_t * 5.2
        c.rect("mid_architecture", x + inset, ry_t, w - inset * 2, 1.5, "#5A1F16", a=0.36)
    for ti in range(18):
        tx_r = x - 8 + ti * ((w + 16) / 18.0)
        c.rect("mid_architecture", tx_r, top_y + 21, 3.0, 4.4, "#8C3424" if ti % 2 else "#5A2018")
    c.rect("mid_architecture", x + 12, top_y - 14, w - 24, 3.2, "#D27A56")
    # Decorative terracotta finial ridge caps
    for fx_f in (x + 14, x + w - 18):
        c.poly("mid_architecture", [(fx_f, top_y - 13), (fx_f + 2, top_y - 19), (fx_f + 4, top_y - 13)], "#D48862")
    # Shaded teak veranda columns & carved doorway glowing warmly at dusk
    for px_c in (x + 10, x + 42, x + w - 46, x + w - 14):
        c.rect("mid_architecture", px_c, top_y + 24, 3.8, gy - 12 - (top_y + 24), "#543424")
        c.rect("lit_night", px_c, top_y + 24, 3.8, gy - 12 - (top_y + 24), "#3C2418", a=0.78)
    # Teak shuttered windows, green wooden shutters & carved doorway
    for wx_c, ww_c, wh_c in [(x + 18, 18, 22), (x + w * 0.5 - 12, 24, 38), (x + w - 38, 18, 22)]:
        wy_c = gy - 12 - wh_c if ww_c == 24 else top_y + 34
        c.rect("mid_architecture", wx_c, wy_c, ww_c, wh_c, "#362218")
        c.rect("lit_night", wx_c + 2, wy_c + 2, ww_c - 4, wh_c - 4, "#FFD274", a=0.80)
        c.rect("mid_architecture", wx_c + ww_c * 0.5 - 0.7, wy_c, 1.4, wh_c, "#5C3A28")
        c.rect("lit_night", wx_c + ww_c * 0.5 - 0.7, wy_c, 1.4, wh_c, "#4A2C1E", a=0.84)
        c.rect("mid_architecture", wx_c - 2.5, wy_c - 2.4, ww_c + 5.0, 2.4, "#8E4432")
        if ww_c == 18:
            c.rect("mid_architecture", wx_c - 5.2, wy_c + 1, 4.6, wh_c - 1, "#245E4C")
            c.rect("mid_architecture", wx_c + ww_c + 0.6, wy_c + 1, 4.6, wh_c - 1, "#245E4C")
            c.rect("mid_architecture", wx_c - 2.5, wy_c + wh_c, ww_c + 5.0, 2.6, "#6E4A36")
        else:
            c.path("mid_architecture", f"M{wx_c - 2},{wy_c}Q{wx_c + ww_c * 0.5},{wy_c - 8},{wx_c + ww_c + 2},{wy_c}Z", "#8E4432")
    # Decorative hanging wall sconces & veranda terracotta pots
    for px_p in (x + 16, x + w - 24):
        c.rect("mid_architecture", px_p, gy - 19, 8.0, 7.0, "#B45638")
        c.ellipse("mid_architecture", px_p + 4.0, gy - 22, 6.2, 4.0, "#2C6B3C")
        c.ellipse("mid_architecture", px_p + 5.2, gy - 23.5, 1.9, 1.6, "#E24452")
    # Low teak porch rail spanning outside columns
    for rx_r in (x + 12, x + w - 44):
        c.rect("mid_architecture", rx_r, gy - 24, 32, 2.0, "#5C3A28")
        for bi_r in range(5):
            c.rect("mid_architecture", rx_r + 3 + bi_r * 6.0, gy - 24, 1.4, 12, "#462A1C")
    # Hanging brass porch oil lamp (tukkuvilakku)
    lx_c = x + w * 0.5
    c.rect("mid_architecture", lx_c - 0.5, top_y + 24, 1.0, 10, "#382418")
    c.ellipse("lit_night", lx_c, top_y + 36, 2.8, 3.0, "#FFF4C2", a=0.95)
    c.glow_halo(lx_c, top_y + 36, 18, "#FFE290", "#E8862C", 0.36)


def _draw_sky_lagoon_and_landmarks(c: PlaceSceneCanvas) -> None:
    # Humid emerald-jade-apricot-indigo Kerala monsoon dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A2B4C", "#F0A264", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#6A6A7C", "#FFE4A6", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 122, 146, 146, grad=rad_grad(480, 122, 146, "#FFF6D8", "#EA8A58", 0.38, 0.0))
    c.ellipse("sky_haze", 480, 122, 25, 25, grad=rad_grad(480, 122, 25, "#FFFDE8", "#FFD078", 0.92, 0.0))
    c.cirrus_streak(200, 26, 200, 3.0, "#F6DCC0", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#D6C4C8", 0.26)
    c.cumulus_bank(268, 52, 168, 14, "#4A4A64", "#AE7A84", "#FFE4B4", a=0.40, seed=53)
    c.cumulus_bank(712, 48, 174, 14, "#44445E", "#A4727E", "#FCD6A8", a=0.40, seed=89)
    # Graceful white paddy egrets gliding home across the lagoon sky
    for bx, by, sc in [(342, 68, 1.0), (366, 62, 0.84), (386, 72, 0.72), (618, 64, 0.92), (642, 70, 0.76)]:
        c.path("sky_haze", f"M{_r(bx - 8 * sc)},{_r(by)}Q{_r(bx - 3.5 * sc)},{_r(by - 3.8 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3.5 * sc)},{_r(by - 3.8 * sc)},{_r(bx + 8 * sc)},{_r(by)}Q{_r(bx + 3.2 * sc)},{_r(by - 1.4 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3.2 * sc)},{_r(by - 1.4 * sc)},{_r(bx - 8 * sc)},{_r(by)}Z", "#F8F2E6", a=0.80)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(54):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant misty Western Ghats ridge & lush emerald coconut palm lagoon shore!
    c.path("far_horizon", "M0,180L0,148Q120,126,246,144Q396,158,546,136Q724,116,960,142L960,180Z", "#4D6462", a=0.68)
    c.path("far_horizon", "M0,180L0,160Q160,148,340,162Q520,170,740,154Q860,148,960,156L960,180Z", "#26523C", a=0.88)
    # Lush organic tropical jungle grove & varied leaning coconut palms on far shore!
    for ti_g in range(34):
        gx_g = ti_g * 29.0
        gr_x = 18 + (ti_g % 4) * 5
        gr_y = 9 + (ti_g % 3) * 3.5
        c.ellipse("far_horizon", gx_g, 168 - (ti_g % 3) * 2.5, gr_x, gr_y, "#1F4832" if ti_g % 2 else "#2B5B3E")
    for px_f, ph_f, lean_f in [
        (36, 22, 4), (72, 28, -5), (144, 24, 6), (206, 26, -3), (262, 20, 5),
        (338, 24, -4), (412, 18, 3), (546, 22, -5), (602, 28, 4), (668, 24, -6),
        (742, 26, 5), (814, 22, -4), (892, 28, 4),
    ]:
        tx_f, ty_f = px_f + lean_f, 166 - ph_f
        c.path("far_horizon", f"M{_r(px_f - 1.1)},168Q{_r(px_f + lean_f * 0.4)},{_r(168 - ph_f * 0.5)},{_r(tx_f - 0.7)},{_r(ty_f)}L{_r(tx_f + 0.7)},{_r(ty_f)}Q{_r(px_f + lean_f * 0.4 + 1.2)},{_r(168 - ph_f * 0.5)},{_r(px_f + 1.1)},168Z", "#1B3626")
        for dx_f, dy_f in [(-11, 2), (-8, -5), (0, -7), (8, -5), (11, 2), (6, 6), (-6, 6)]:
            c.path("far_horizon", f"M{_r(tx_f)},{_r(ty_f)}Q{_r(tx_f + dx_f * 0.55)},{_r(ty_f + dy_f - 4)},{_r(tx_f + dx_f)},{_r(ty_f + dy_f)}L{_r(tx_f)},{_r(ty_f + 1.2)}Z", "#26543A")

    # Glassy emerald-jade Vembanad Kerala Backwaters!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#1E6660", "#0C3236"))
    # Organic golden-mango dusk reflection shimmer ribbons
    for si in range(28):
        sy_r = 181 + si * 1.85
        spread = 28 + si * 3.0
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.55 + (si % 3) * 0.22)
        c.rect("mid_water", 480 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#FFE6AC" if si % 2 == 0 else "#F2AE72", a=0.40 - si * 0.008)
    for gi in range(240):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 79) * 2246822519) >> 14) & 0xFFFF
        gx_w = 10 + (hx % 940)
        gy_w = 182 + (hy % 46)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.1, "#CBEAE0" if gi % 2 else "#FFE2A2", a=0.34)

    # Floating green water-hyacinth clusters along lagoon edge
    for hx_f in (226, 248, 562, 688, 728):
        c.ellipse("mid_water", hx_f, 224, 14, 3.2, "#326B3E", a=0.84)
        c.ellipse("mid_water", hx_f + 4, 223, 8, 2.2, "#548E48", a=0.84)
        c.ellipse("mid_water", hx_f - 2, 222, 1.8, 1.6, "#B48AC8", a=0.78)

    # Hero 1: Curved thatched KETTUVALLAM rice houseboat gliding across lagoon!
    _kettuvallam_houseboat(c, 344, 204)
    # Hero 2: Cantilevered CHEENA VALA (Chinese Fishing Nets) cleanly framed clear of palms!
    _chinese_fishing_net(c, 668, 186)
    # Soft dusk fireflies drifting gently across Kerala lagoon palms & lotus pads
    for fi_k in range(18):
        h1 = ((fi_k * 2654435761) >> 14) & 0xFFFF
        h2 = (((fi_k + 59) * 2246822519) >> 14) & 0xFFFF
        fx_k = 200 + (h1 % 540)
        fy_k = 164 + (h2 % 58)
        c.ellipse("lit_night", fx_k, fy_k, 1.3, 1.3, "#FFF6B0", a=0.84)
        c.glow_halo(fx_k, fy_k, 6.0, "#FFE890", "#E8A236", 0.24)


def _draw_bank_cottages_and_flora(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Traditional Malabar whitewashed & terracotta Mangalore-tiled cottages flanking bank
    _malabar_cottage(c, 12, 168, 142)
    _malabar_cottage(c, 782, 164, 144)

    # Leaning coconut palms framing the backwater vista
    _palm_tree(c, "near_street", 214, gy - 2, 118, 18)
    _palm_tree(c, "near_street", 254, gy - 2, 92, -14)
    _palm_tree(c, "near_street", 726, gy - 2, 112, -16)

    # Lush elephant-ear taro fronds & crimson Kerala hibiscus shrubs along jetty bank!
    for hx_b in (192, 286, 676, 766):
        c.poly("near_street", [(hx_b - 16, gy - 2), (hx_b - 12, gy - 18), (hx_b, gy - 24), (hx_b + 12, gy - 18), (hx_b + 16, gy - 2)], "#235234")
        c.poly("near_street", [(hx_b - 10, gy - 4), (hx_b - 6, gy - 16), (hx_b + 6, gy - 18), (hx_b + 10, gy - 4)], "#397444")
        for fi in range(6):
            h1 = ((fi * 2654435761 + hx_b) >> 14) & 0xFFFF
            h2 = (((fi + 23) * 2246822519 + hx_b) >> 14) & 0xFFFF
            c.ellipse("near_street", hx_b - 11 + (h1 % 22), gy - 20 + (h2 % 14), 2.4, 2.0, "#D83846" if fi % 2 else "#F0646E")
            c.ellipse("near_street", hx_b - 11 + (h1 % 22), gy - 20 + (h2 % 14), 0.7, 0.7, "#F8D856")

    # Small moored dugout wooden vallam canoe pulled up near bank
    c.path("near_street", f"M422,{gy - 2}Q448,{gy + 4},474,{gy - 2}L470,{gy - 7}Q448,{gy - 1.5},426,{gy - 7}Z", "#5C3A26")
    c.rect("near_street", 438, gy - 5.5, 22, 1.8, "#8A6240")
    c.rect("near_street", 430, gy - 12, 1.6, 12, "#462C1E")

    # Warm brass Kerala nilavilakku-inspired jetty lamp posts
    for lx_p in (312, 548, 636):
        c.rect("near_street", lx_p - 1.8, gy - 44, 3.6, 44, "#4E3828")
        c.rect("near_street", lx_p - 5.0, gy - 6, 10.0, 6, "#886636")
        c.ellipse("near_street", lx_p, gy - 44, 5.2, 2.0, "#C89A42")
        c.ellipse("lit_night", lx_p, gy - 47.5, 2.4, 3.2, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 47.5, 16, "#FFE290", "#E8862C", 0.34)

    # Damp mossy laterite-stone Kerala backwater promenade bank foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8E5E48", "#5A3A2E"))
    # Wet slate-stone coping rim along water edge
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 5.2, "#6E665E")
    c.rect("ground_surface", 0, gy + 5.2, PLACE_VB_W, 1.8, "#3B5434", a=0.62)
    row_ys = [gy + 7, gy + 20, gy + 36, gy + 55, gy + 76, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 15 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#9B664E", "#8A5842", "#A87158", "#7E503C", "#915E48"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.3, y0 + 1.1), (sx0 + step - 1.3, y0 + 1.1), (sx0 + step + 2.0, y1 - 1.1), (sx0 - 1.4, y1 - 1.1)],
                tone,
                a=0.80,
            )
            if hx % 5 == 0:
                c.ellipse("ground_surface", sx0 + 3.0, y1 - 1.0, 5.8, 1.6, "#3E623A", a=0.52)
    # Fine red laterite porous mineral speckles via Knuth hash
    for gi in range(740):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 173) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#D8BA9E" if gi % 2 else "#38221A", a=0.28)
    for lx_p in (96, 312, 548, 636, 864):
        c.ellipse("ground_surface", lx_p, gy + 18, 44, 10, grad=rad_grad(lx_p, gy + 18, 44, "#F6C06C", "#5A3A2E", 0.24, 0.0))


def build_kerala() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "in/kerala",
        "Kerala",
        "Vembanad Backwaters · Kettuvallam Houseboat · Chinese Fishing Nets",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_lagoon_and_landmarks(c)
    _draw_bank_cottages_and_flora(c)
    return c.to_scene_dict()
