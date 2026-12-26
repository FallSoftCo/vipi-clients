"""#168 Indonesia · Bali · Uluwatu — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Pura Luhur Uluwatu Limestone Cliffs (shard-04):
  - Luminous Indian Ocean saffron-coral-indigo twilight sky with soaring frigatebirds,
    soft layered cumulus banks, crescent moon & 56 twinkling stars
  - Sheer 70m carved Bukit Peninsula white-limestone sea cliffs plunging straight
    into crashing emerald-cobalt Indian Ocean reef swells & curling left-hand barrels
  - Hero cliff-top Pura Luhur Uluwatu temple silhouette: multi-tier ijuk-thatched
    Meru towers, carved coral-stone Candi Bentar split gate, ceremonial umbul-umbul
    banners, poleng-wrapped shrines & glowing dusk temple lanterns
  - Foreground cliffside terrace: weathered pale limestone flagstones, low carved
    balustrade parapet, glowing stone oil-lamp pedestals, thatched bale bengong
    lookout pavilion, cascading coral bougainvillea, frangipani trees & canang sari!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pandanus_or_frangipani(
    c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float, blossoms: bool
) -> None:
    tx = x + lean
    ty = base_y - h
    # Forked gnarled woody trunk
    c.path(
        layer,
        f"M{_r(x - 3.6)},{_r(base_y)}Q{_r(x + lean * 0.4 - 2.0)},{_r(base_y - h * 0.55)},{_r(tx - 1.8)},{_r(ty)}"
        f"L{_r(tx + 1.8)},{_r(ty)}Q{_r(x + lean * 0.4 + 2.0)},{_r(base_y - h * 0.55)},{_r(x + 3.6)},{_r(base_y)}Z",
        "#5D483C",
    )
    for bx_o, by_o, bw in [(-18, -10, 1.8), (16, -12, 1.6), (-4, -18, 1.6), (8, -2, 1.5)]:
        c.path(
            layer,
            f"M{_r(tx)},{_r(ty + 6)}L{_r(tx + bx_o)},{_r(ty + by_o)}L{_r(tx + bx_o + bw)},{_r(ty + by_o + 1.6)}L{_r(tx + 1.8)},{_r(ty + 8)}Z",
            "#4C3A30",
        )
    # Sculpted layered leaf tufts (non-ellipse organic canopy!)
    clusters = [
        (tx - 22, ty - 8, 18, "#264F38"),
        (tx + 20, ty - 10, 17, "#2E5D40"),
        (tx - 6, ty - 18, 20, "#3A7048"),
        (tx + 6, ty - 12, 16, "#4A8250"),
        (tx - 14, ty + 2, 14, "#1E422E"),
        (tx + 14, ty + 2, 14, "#1E422E"),
    ]
    for cx_l, cy_l, rad, col in clusters:
        pts = [
            (cx_l - rad, cy_l + 2),
            (cx_l - rad * 0.65, cy_l - rad * 0.52),
            (cx_l - rad * 0.12, cy_l - rad * 0.66),
            (cx_l + rad * 0.48, cy_l - rad * 0.48),
            (cx_l + rad, cy_l + 1),
            (cx_l + rad * 0.62, cy_l + rad * 0.36),
            (cx_l - rad * 0.52, cy_l + rad * 0.34),
        ]
        c.poly(layer, pts, col)
    # Warm sunlit top highlight leaf fans
    for hx_l, hy_l in [(tx - 12, ty - 19), (tx + 4, ty - 22), (tx + 18, ty - 16)]:
        c.poly(layer, [(hx_l - 8, hy_l), (hx_l, hy_l - 5.5), (hx_l + 8, hy_l + 1)], "#7BA864", a=0.42)
    if blossoms:
        for bi in range(18):
            h1 = ((bi * 2654435761) >> 14) & 0xFFFF
            h2 = (((bi + 37) * 2246822519) >> 14) & 0xFFFF
            fx = tx - 26 + (h1 % 52)
            fy = ty - 22 + (h2 % 24)
            c.ellipse(layer, fx, fy, 2.0, 1.4, "#FFFDF5", a=0.92)
            c.ellipse(layer, fx, fy, 0.8, 0.6, "#F4B428", a=0.94)


def _meru_tower(c: PlaceSceneCanvas, layer: str, cx: float, base_y: float, tiers: int, w0: float) -> None:
    # Stepped carved volcanic/coral stone plinth
    c.rect(layer, cx - w0 * 0.52, base_y - 10, w0 * 1.04, 10, "#6E6058")
    c.rect(layer, cx - w0 * 0.44, base_y - 14, w0 * 0.88, 4, "#88766A")
    # Wooden chamber & red/gold Balinese carved door
    c.rect(layer, cx - w0 * 0.30, base_y - 26, w0 * 0.60, 12, "#46302A")
    c.rect(layer, cx - 3.6, base_y - 22, 7.2, 8, "#A8402C")
    c.rect(layer, cx - 2.2, base_y - 21, 4.4, 7, "#2E1C1A")
    c.ellipse("lit_night", cx, base_y - 16.5, 2.6, 2.2, "#FFE694", a=0.88)
    c.glow_halo(cx, base_y - 16.5, 13, "#FFD880", "#EA8230", 0.36)
    # Multi-tier dark ijuk palm-fiber thatched roofs
    for t in range(tiers):
        frac = t / max(tiers, 1)
        tw = w0 * (1.06 - frac * 0.54)
        ty = base_y - 25 - t * 9.5
        c.poly(
            layer,
            [
                (cx - tw * 0.56, ty + 2.0),
                (cx - tw * 0.24, ty - 7.5),
                (cx + tw * 0.24, ty - 7.5),
                (cx + tw * 0.56, ty + 2.0),
            ],
            grad=lin_grad(cx - tw * 0.5, ty - 8, cx + tw * 0.5, ty + 2, "#38343E", "#1A1822"),
        )
        c.rect(layer, cx - tw * 0.36, ty + 1.5, tw * 0.72, 2.2, "#5E4C46")
        # Gold-bronze corner roof finials
        c.rect(layer, cx - tw * 0.52, ty + 0.5, 2.0, 2.2, "#D2A24C")
        c.rect(layer, cx + tw * 0.52 - 2.0, ty + 0.5, 2.0, 2.2, "#D2A24C")
    top_y = base_y - 25 - (tiers - 1) * 9.5 - 7.5
    c.poly(layer, [(cx - 5.5, top_y), (cx, top_y - 9.0), (cx + 5.5, top_y)], "#221E2A")
    c.rect(layer, cx - 1.0, top_y - 14.5, 2.0, 6.2, "#E0B458")


def _candi_bentar(c: PlaceSceneCanvas, layer: str, cx: float, base_y: float, h: float) -> None:
    gap = 9.0
    for side in (-1, 1):
        ox = cx + side * gap
        for st in range(7):
            sw = 18.0 - st * 1.9
            sy = base_y - (st + 1) * (h / 7.0)
            sh = (h / 7.0) + 0.6
            if side == -1:
                c.rect(layer, ox - sw, sy, sw, sh, "#A89886" if st % 2 else "#847468")
                c.rect(layer, ox - sw, sy, sw * 0.35, sh, "#C6B6A2", a=0.45)
            else:
                c.rect(layer, ox, sy, sw, sh, "#786A60" if st % 2 else "#64564E")
                c.rect(layer, ox, sy, 2.2, sh, "#C8B8A2", a=0.42)
            # Carved cornice lip on each stone tier
            c.rect(layer, ox - (sw + 1.4 if side == -1 else 0), sy, sw + 1.4, 1.4, "#544842", a=0.58)
    # Stone stair steps inside split gate
    for sti in range(3):
        c.rect(layer, cx - gap, base_y - (3 - sti) * 2.2, gap * 2, 2.2, "#B8A694" if sti % 2 else "#9C8C7C")


def _umbul_banner(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, col: str, dir_b: int) -> None:
    # Tall gently arching Balinese ceremonial bamboo banner pole
    tx = x + dir_b * 10
    ty = base_y - h
    c.path(layer, f"M{_r(x - 0.9)},{_r(base_y)}Q{_r(x + dir_b * 2)},{_r(base_y - h * 0.6)},{_r(tx)},{_r(ty)}L{_r(tx + dir_b * 1.4)},{_r(ty + 0.5)}Q{_r(x + dir_b * 3.4)},{_r(base_y - h * 0.6)},{_r(x + 0.9)},{_r(base_y)}Z", "#886C3E")
    c.path(
        layer,
        f"M{_r(tx)},{_r(ty)}Q{_r(x + dir_b * 14)},{_r(base_y - h * 0.62)},{_r(x + dir_b * 6)},{_r(base_y - 8)}"
        f"L{_r(x + dir_b * 2)},{_r(base_y - 10)}Q{_r(x + dir_b * 8)},{_r(base_y - h * 0.62)},{_r(tx - dir_b * 2)},{_r(ty + 3)}Z",
        col,
        a=0.92,
    )
    c.rect(layer, x + dir_b * 2.5, base_y - 14, 3.2, 4.0, "#F4EAD4")


def _bale_pavilion(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    # Warm carved Balinese limestone plinth
    c.rect("mid_architecture", x + 6, gy - 12, w - 12, 12, "#A89684")
    c.rect("mid_architecture", x + 4, gy - 14, w - 8, 2.8, "#C6B6A2")
    for ci in range(int((w - 16) // 10)):
        c.rect("mid_architecture", x + 8 + ci * 10, gy - 10, 6, 6, "#887666", a=0.58)
    # Dark teak pillars & rear open railing
    for px_p in (x + 12, x + w * 0.5 - 2.0, x + w - 16):
        c.rect("mid_architecture", px_p, top_y + 22, 4.0, gy - 14 - (top_y + 22), "#4E3426")
        # Gold-painted Balinese capital bracket
        c.rect("mid_architecture", px_p - 1.5, top_y + 21, 7.0, 3.0, "#C69442")
        c.rect("lit_night", px_p, top_y + 22, 4.0, gy - 14 - (top_y + 22), "#3A261C", a=0.80)
    # Carved teak rear bench & crimson/gold woven ikat cushions inside pavilion!
    c.rect("mid_architecture", x + 16, gy - 20, w - 32, 3.6, "#62402C")
    c.rect("mid_architecture", x + 18, gy - 16.5, 2.2, 4.5, "#462C1E")
    c.rect("mid_architecture", x + w - 20.2, gy - 16.5, 2.2, 4.5, "#462C1E")
    for ci_k in range(int((w - 44) // 22)):
        kx = x + 22 + ci_k * 22
        c.rect("mid_architecture", kx, gy - 24.5, 16, 4.5, "#A83B2C" if ci_k % 2 == 0 else "#C8943C")
        c.rect("mid_architecture", kx + 2, gy - 23.2, 12, 1.4, "#F2DFB4", a=0.65)
    # Warm lantern hanging inside pavilion center + twin flanking brass oil sconces
    lx_b = x + w * 0.5
    c.rect("mid_architecture", lx_b - 0.5, top_y + 22, 1.0, 14, "#2A1B12")
    c.poly("mid_architecture", [(lx_b - 5.5, top_y + 42), (lx_b, top_y + 34), (lx_b + 5.5, top_y + 42)], "#8E5E30")
    c.ellipse("lit_night", lx_b, top_y + 43, 3.4, 2.6, "#FFF2C0", a=0.94)
    c.glow_halo(lx_b, top_y + 44, 22, "#FFE498", "#E88E2E", 0.36)
    for sx_sc in (x + 28, x + w - 28):
        c.rect("mid_architecture", sx_sc - 0.5, top_y + 22, 1.0, 10, "#2A1B12")
        c.ellipse("lit_night", sx_sc, top_y + 34, 2.0, 2.4, "#FFE89A", a=0.88)
        c.glow_halo(sx_sc, top_y + 34, 11, "#FFD97E", "#E8862E", 0.28)
    # Raised tiered wood-and-thatch Balinese hip roof
    c.poly(
        "mid_architecture",
        [(x - 8, top_y + 26), (x + 18, top_y - 10), (x + w - 18, top_y - 10), (x + w + 8, top_y + 26)],
        grad=lin_grad(x, top_y - 10, x, top_y + 26, "#4A4042", "#282228"),
    )
    for tr in range(4):
        c.rect("mid_architecture", x + 12 - tr * 4.5, top_y - 2 + tr * 6.5, w - 24 + tr * 9.0, 1.5, "#685852", a=0.45)
    c.rect("mid_architecture", x + 16, top_y - 12, w - 32, 3.2, "#B8523A")
    # Carved terracotta ridge crowns
    for rx_f in (x + 16, x + w - 20):
        c.poly("mid_architecture", [(rx_f, top_y - 11), (rx_f + 2, top_y - 18), (rx_f + 4, top_y - 11)], "#C89A48")
    # Hanging woven palm leaf trims
    for fi in range(14):
        c.rect("mid_architecture", x - 4 + fi * ((w + 8) / 14.0), top_y + 25, 2.8, 3.8, "#5A4A42" if fi % 2 else "#342C2E")


def _stone_lamp_pedestal(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    c.rect("near_street", x - 6.5, gy - 6, 13, 6, "#7A6C62")
    c.rect("near_street", x - 4.5, gy - 22, 9, 16, "#96867A")
    # Iconic black-and-white checkered poleng sacred cloth wrap
    for r in range(3):
        for col_i in range(3):
            is_dark = (r + col_i) % 2 == 0
            c.rect("near_street", x - 4.5 + col_i * 3.0, gy - 18 + r * 3.2, 3.0, 3.2, "#242228" if is_dark else "#F4EFE6")
    c.rect("near_street", x - 6.0, gy - 25, 12, 3, "#6E6058")
    c.rect("near_street", x - 3.6, gy - 31, 7.2, 6, "#A69688")
    c.poly("near_street", [(x - 6.8, gy - 31), (x, gy - 38), (x + 6.8, gy - 31)], "#726258")
    c.ellipse("lit_night", x, gy - 28, 2.4, 2.8, "#FFF4C4", a=0.95)
    c.glow_halo(x, gy - 28, 17, "#FFE290", "#E8822A", 0.36)


def _draw_sky_and_ocean(c: PlaceSceneCanvas) -> None:
    # Luminous Indian Ocean saffron-coral-indigo dusk sky (zero hard oval rim!)
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A2352", "#F89A5A", 0.0, 0.96))
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 140, grad=lin_grad(0, 58, 0, 198, "#BD5672", "#FFE2A2", 0.0, 0.44))
    # Sun sinking warmly west (left-of-center off the Uluwatu cliff!)
    c.ellipse("sky_haze", 548, 122, 146, 146, grad=rad_grad(548, 122, 146, "#FFF4D4", "#F28656", 0.42, 0.0))
    c.ellipse("sky_haze", 548, 122, 27, 27, grad=rad_grad(548, 122, 27, "#FFFDE8", "#FFCE72", 0.95, 0.0))
    c.cirrus_streak(220, 26, 210, 3.0, "#F6D4B8", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#F0B6C8", 0.26)
    c.cirrus_streak(520, 44, 170, 2.4, "#FFDCA8", 0.24)
    c.cumulus_bank(310, 52, 166, 14, "#5E3E6E", "#C67084", "#FFE4B2", a=0.40, seed=31)
    c.cumulus_bank(748, 48, 168, 14, "#543868", "#BA6678", "#FCD6A4", a=0.40, seed=83)
    # Soaring cliff-top frigatebirds riding Uluwatu sea thermals
    for bx, by, sc in [(408, 66, 1.05), (434, 58, 0.86), (456, 72, 0.72), (668, 62, 0.95), (694, 70, 0.76), (310, 86, 0.68)]:
        c.path("sky_haze", f"M{_r(bx - 8 * sc)},{_r(by)}Q{_r(bx - 3.5 * sc)},{_r(by - 4.2 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3.5 * sc)},{_r(by - 4.2 * sc)},{_r(bx + 8 * sc)},{_r(by)}Q{_r(bx + 3.2 * sc)},{_r(by - 1.6 * sc)},{_r(bx)},{_r(by + 1.2 * sc)}Q{_r(bx - 3.2 * sc)},{_r(by - 1.6 * sc)},{_r(bx - 8 * sc)},{_r(by)}Z", "#342640", a=0.68)
    mx, my = 868.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        r = 1.35 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant curving Bukit Peninsula limestone sea headlands (far horizon)
    c.path("far_horizon", "M0,180L0,136L110,124L224,132L312,150L348,180Z", "#766E72", a=0.72)
    c.path("far_horizon", "M696,180L728,148L812,130L960,124L960,180Z", "#6E666C", a=0.72)
    # Lush emerald coastal scrub cap over far headlands
    c.path("far_horizon", "M0,136L110,120L224,128L312,146L304,154L216,136L108,128L0,144Z", "#2E543E", a=0.78)
    c.path("far_horizon", "M726,148L812,126L960,120L960,128L814,136L736,154Z", "#2B4E3A", a=0.78)

    # Deep sapphire-to-turquoise Indian Ocean reef shelf
    c.rect("mid_water", 0, 176, PLACE_VB_W, 60, grad=lin_grad(0, 176, 0, 236, "#165C7E", "#0C2F46"))
    # Bright aquamarine shallow coral reef shelf near the limestone cliffs
    c.path("mid_water", "M280,236Q460,192,690,198Q830,204,960,224L960,236Z", "#1E8898", a=0.52)
    # Organic tapering golden sun reflection shimmer ribbons
    for si in range(28):
        sy_r = 179 + si * 1.9
        spread = 20 + si * 2.6
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.55 + (si % 3) * 0.22)
        c.rect("mid_water", 548 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#FFE6AC" if si % 2 == 0 else "#F6AE70", a=0.46 - si * 0.008)
    for gi in range(230):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 67) * 2246822519) >> 14) & 0xFFFF
        gx_w = 180 + (hx % 760)
        gy_w = 180 + (hy % 52)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#CCF2F8" if gi % 2 else "#FFE2A2", a=0.36)
    # Iconic Uluwatu left-hander curling barrel wave & reef foam lines!
    for wy_b, ph, h_w in [(194, 18, 7.2), (210, 74, 6.2)]:
        c.path(
            "mid_water",
            f"M220,{wy_b + 3}Q{380 + ph},{wy_b - h_w},560,{wy_b + 1}T840,{wy_b - h_w * 0.7}T970,{wy_b + 1}"
            f"L970,{wy_b + 7}T840,{wy_b + 2}T560,{wy_b + 6}Q{380 + ph},{wy_b - 1},220,{wy_b + 7}Z",
            "#2490A0",
            a=0.88,
        )
        c.path(
            "mid_water",
            f"M220,{wy_b}Q{380 + ph},{wy_b - h_w - 1},560,{wy_b}T840,{wy_b - h_w * 0.7 - 1}T970,{wy_b}"
            f"L970,{wy_b + 3.2}T840,{wy_b - h_w * 0.7 + 2.4}T560,{wy_b + 3.2}Q{380 + ph},{wy_b - h_w + 2.6},220,{wy_b + 3.2}Z",
            "#FAF8F2",
            a=0.86,
        )
    # Dramatic towering pale-limestone ULUWATU SEA CLIFF on mid_landmark (left-center hero!)
    c.poly(
        "mid_landmark",
        [(0, 232), (0, 128), (186, 120), (318, 118), (378, 128), (402, 152), (414, 194), (428, 232)],
        grad=lin_grad(120, 118, 428, 232, "#E4D4BE", "#8C7D74"),
    )
    # Layered sunlit/shaded vertical limestone strata & eroded sea cave notch
    for ci, (x0, x1, col, al) in enumerate([
        (40, 148, "#C6B49E", 0.56),
        (164, 248, "#F2E4D0", 0.52),
        (264, 336, "#9C8D82", 0.62),
        (342, 396, "#645858", 0.76),
    ]):
        c.poly("mid_landmark", [(x0, 124 + ci * 2), (x1, 122 + ci * 2), (x1 + 14, 230), (x0 - 8, 230)], col, a=al)
    for si in range(7):
        sy_c = 136 + si * 12.5
        c.path("mid_landmark", f"M8,{sy_c}Q160,{sy_c - 4},340,{sy_c + 2}L398,{sy_c + 8}L396,{sy_c + 10.5}L338,{sy_c + 4.5}Q160,{sy_c - 1.5},8,{sy_c + 2.5}Z", "#5E524E", a=0.32)
    # Vertical limestone erosion fissures & dangling cliffside emerald vines!
    for fx_v, fy_top, fy_bot in [(168, 128, 206), (222, 126, 198), (288, 124, 214), (344, 130, 218), (376, 142, 208)]:
        c.path("mid_landmark", f"M{fx_v},{fy_top}L{fx_v + 3},{fy_top + 28}L{fx_v - 1},{fy_top + 52}L{fx_v + 2},{fy_bot}L{fx_v + 5},{fy_bot}L{fx_v + 2},{fy_top + 52}L{fx_v + 6},{fy_top + 28}L{fx_v + 2.5},{fy_top}Z", "#4D4446", a=0.36)
    for vx_c, vh_c in [(192, 24), (242, 32), (316, 28), (364, 34)]:
        c.path("mid_landmark", f"M{vx_c},120Q{vx_c - 2},{120 + vh_c * 0.5},{vx_c + 2},{120 + vh_c}L{vx_c + 5},{120 + vh_c - 2}Q{vx_c + 1},{120 + vh_c * 0.5},{vx_c + 4},120Z", "#2E5E3E", a=0.84)
        for vi in range(4):
            c.ellipse("mid_landmark", vx_c + 1.5 + (vi % 2) * 2.2, 124 + vi * (vh_c / 4.2), 3.0, 2.0, "#467C4E", a=0.85)
    # Sea cave shadow recess & towering exploding white cliff-foot surf spray!
    c.path("mid_landmark", "M354,232Q366,196,392,202Q408,210,414,232Z", "#262834", a=0.76)
    for sp_x, sp_y, sp_rx, sp_ry in [
        (398, 224, 28, 7.5), (422, 220, 22, 10.5), (442, 226, 26, 6.2),
        (408, 206, 12, 7.5), (428, 209, 10, 5.5), (376, 228, 18, 5.0),
    ]:
        c.ellipse("mid_landmark", sp_x, sp_y, sp_rx, sp_ry, "#FAF6EE", a=0.80)
    # Extra crisp warm golden sunlit western bevel along temple terrace rim
    c.poly("mid_landmark", [(166, 120), (318, 118), (378, 128), (376, 132), (316, 122), (166, 124)], "#F4DFC0", a=0.45)
    # Delicate temple stone balusters along cliff terrace wall
    for bi_t in range(18):
        bx_t = 172 + bi_t * 11.0
        c.rect("mid_landmark", bx_t, 98, 2.4, 6.0, "#C4B4A2", a=0.72)
    # Lush emerald cliff-lip jungle cap draping over top of limestone cliff
    c.path("mid_landmark", "M0,122L186,112L322,110L382,122L388,132L318,122L182,124L0,132Z", "#2A543B")
    for gi in range(28):
        gx_c = 12 + gi * 13.0
        gy_c = 116 + ((gi * 17) % 10)
        c.ellipse("mid_landmark", gx_c, gy_c, 11, 5.5, "#3E704A" if gi % 2 else "#224632")
    # Small coral-stone cliffside retaining wall right along the temple terrace rim
    c.rect("mid_landmark", 168, 104, 198, 10, "#9A8B7C")
    for bi in range(16):
        c.rect("mid_landmark", 172 + bi * 12, 106, 8, 6, "#B8A694" if bi % 2 else "#786A60", a=0.68)

    # Iconic PURA LUHUR ULUWATU perched dramatically on the cliff lip!
    _meru_tower(c, "mid_landmark", 312, 104, 5, 42)
    _meru_tower(c, "mid_landmark", 252, 104, 3, 30)
    _candi_bentar(c, "mid_landmark", 204, 106, 40)
    # Fluttering Balinese golden & white ceremonial umbul-umbul banners along temple wall!
    _umbul_banner(c, "mid_landmark", 176, 108, 42, "#F2C038", -1)
    _umbul_banner(c, "mid_landmark", 228, 106, 38, "#FAF4E4", 1)
    _umbul_banner(c, "mid_landmark", 348, 108, 44, "#F2C038", 1)
    _umbul_banner(c, "mid_landmark", 362, 112, 36, "#D85838", 1)

    # Tiny distant surfer silhouettes riding below the sheer cliff
    for sx_f, sy_f in [(524, 212), (618, 206), (694, 216)]:
        c.ellipse("mid_water", sx_f, sy_f + 1.5, 8.4, 1.5, "#1E2632", a=0.80)
        c.ellipse("mid_water", sx_f, sy_f - 4.0, 2.0, 4.4, "#1E2632", a=0.80)


def _draw_terrace_and_details(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sculpted low carved coral-stone cliffside parapet balustrade across midground edge
    c.rect("mid_architecture", 0, gy - 18, PLACE_VB_W, 18, "#8C7D72", a=0.92)
    c.rect("mid_architecture", 0, gy - 21, PLACE_VB_W, 3.8, "#C6B6A2")
    for pi in range(38):
        px_p = 8 + pi * 25.0
        c.rect("mid_architecture", px_p, gy - 16, 14, 12, "#A89886" if pi % 2 else "#6E6058", a=0.72)
        c.rect("mid_architecture", px_p + 2, gy - 14, 10, 8, "#3C3434", a=0.45)

    # Right-side open-air thatched Balinese bale bengong lookout pavilion overlooking Uluwatu!
    _bale_pavilion(c, 742, 202, 128)
    # Left-side smaller ceremonial shrine gate pavilion anchoring the west cliff
    _bale_pavilion(c, 16, 152, 138)

    # Sculpted white-blossom frangipani trees flanking the cliff-edge promenade
    _pandanus_or_frangipani(c, "near_street", 214, gy - 2, 76, 10, True)
    _pandanus_or_frangipani(c, "near_street", 698, gy - 2, 82, -12, True)
    _pandanus_or_frangipani(c, "near_street", 942, gy - 2, 68, -10, False)

    # Organic cascading magenta-coral bougainvillea tumbling over the coral-stone parapet!
    for idx_v, bx_v in enumerate((254, 412, 578, 656)):
        c.poly(
            "near_street",
            [(bx_v - 20, gy - 21), (bx_v - 10, gy - 27), (bx_v + 8, gy - 26), (bx_v + 20, gy - 20), (bx_v + 16, gy - 9), (bx_v + 4, gy - 5), (bx_v - 10, gy - 7), (bx_v - 18, gy - 14)],
            "#2A5436",
        )
        c.poly(
            "near_street",
            [(bx_v - 14, gy - 22), (bx_v - 4, gy - 26), (bx_v + 12, gy - 23), (bx_v + 6, gy - 14), (bx_v - 8, gy - 15)],
            "#3C7046",
            a=0.78,
        )
        for bi in range(22):
            seed_b = bi * 31 + idx_v * 97 + 13
            h1 = ((seed_b * 2654435761) >> 14) & 0xFFFF
            h2 = (((seed_b + 41) * 2246822519) >> 14) & 0xFFFF
            fx_b = bx_v - 17 + (h1 % 34)
            fy_b = gy - 25 + (h2 % 18)
            fcol = ["#D83B68", "#F06E8A", "#B82A54", "#F896A4"][bi % 4]
            c.ellipse("near_street", fx_b, fy_b, 2.2 + (bi % 2) * 0.6, 1.8, fcol)
            if bi % 3 == 0:
                c.ellipse("near_street", fx_b + 0.5, fy_b - 0.5, 0.9, 0.7, "#FFE8EC", a=0.70)

    # Low sculpted coral-stone ground candles / fireflies flickering at dusk
    for fi_c in range(18):
        h1 = ((fi_c * 2654435761) >> 14) & 0xFFFF
        h2 = (((fi_c + 73) * 2246822519) >> 14) & 0xFFFF
        fx_c = 190 + (h1 % 560)
        fy_c = gy - 68 + (h2 % 56)
        c.ellipse("lit_night", fx_c, fy_c, 1.4, 1.4, "#FFF4A8", a=0.82)
        c.glow_halo(fx_c, fy_c, 6.5, "#FFE890", "#E8A236", 0.24)

    # Iconic poleng-wrapped Balinese stone temple lamp pedestals along promenade
    for lx_s in (184, 344, 520, 668):
        _stone_lamp_pedestal(c, lx_s, gy - 1)

    # Tiny woven palm-leaf canang sari daily offering trays with marigold petals & incense!
    for ox_c in (232, 438, 616):
        c.rect("near_street", ox_c - 5.0, gy + 1.5, 10.0, 2.8, "#52783C")
        for px_f, fcol in [(-3.0, "#F29C22"), (0.0, "#FAF4EC"), (3.0, "#E04868")]:
            c.ellipse("near_street", ox_c + px_f, gy + 1.2, 1.8, 1.2, fcol)
        c.ellipse("lit_night", ox_c, gy - 1.2, 1.1, 1.1, "#FF9A44", a=0.92)
        c.path("near_street", f"M{ox_c},{gy - 1.5}Q{ox_c - 2.5},{gy - 6.5},{ox_c + 1.5},{gy - 11.5}", "#EAE6F0", a=0.42)

    # Warm carved Bukit pale-limestone flagstone cliff-edge terrace foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B8A692", "#7E6F62"))
    # Organic perspectival pale limestone slabs (non-brick staggered stone geometry!)
    row_ys = [gy, gy + 14, gy + 31, gy + 51, gy + 74, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 14 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#C8B6A0", "#BBA892", "#AF9D88", "#D0BFA8", "#A4927E"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.4, y0 + 1.2), (sx0 + step - 1.4, y0 + 1.2), (sx0 + step + 2.4, y1 - 1.2), (sx0 - 1.6, y1 - 1.2)],
                tone,
                a=0.78,
            )
            # Subtle mossy crevice tuft on occasional stone joints
            if hx % 6 == 0:
                c.ellipse("ground_surface", sx0 + 2.0, y1 - 1.0, 5.2, 1.5, "#5A7648", a=0.48)
    # Fine warm limestone fossil/quartz grain flecks via Knuth hash (zero diagonal banding!)
    for gi in range(600):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 149) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F4EAD8" if gi % 2 else "#5E5046", a=0.30)
    # Warm conical dusk glow pools thrown by stone lanterns onto limestone pavers
    for lx_s in (184, 344, 520, 668, 843):
        c.ellipse("ground_surface", lx_s, gy + 18, 42, 10, grad=rad_grad(lx_s, gy + 18, 42, "#F4BC68", "#7E6F62", 0.24, 0.0))


def build_uluwatu() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "id/bali/uluwatu",
        "Uluwatu",
        "Pura Luhur Uluwatu · Sea Cliffs · Reef Break · Limestone Terrace",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_ocean(c)
    _draw_terrace_and_details(c)
    return c.to_scene_dict()
