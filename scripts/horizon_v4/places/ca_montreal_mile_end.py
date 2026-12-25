"""#012 Montreal · Mile End, Canada — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Rue St-Viateur indie neighborhood editorial craft:
  - Warm rosy-amber late-afternoon Montreal sky fading into plum twilight, cirrus & cumulus
  - Far misty northern silhouette of Mount Royal + iconic brick industrial VAN HORNE LOFT
    crowned by a conical wooden rooftop water tower & Saint-Viateur stone church spire!
  - Star centerpiece: iconic WOOD-FIRED BAGEL SHOP (warm brick facade, steaming chimney,
    striped terracotta/cream awning, glowing hearth bakery window filled w/ golden stacked
    bagels, hanging circular bagel emblem sign & sidewalk bench!)
  - Colorful Mile End painted triplexes (sage-green, mustard-ochre, dusty-coral, slate-blue)
    w/ scalloped painted cornices, exterior black wrought-iron spiral staircases, indie café
    & vinyl/bookshop storefronts w/ glowing amber windows!
  - Sidewalk catenary string lights, café terrace umbrella + bistro table w/ espresso cups,
    vintage cruiser bicycle chained to iron post, chalkboard A-frame & autumn maple trees!
  - Organic ground plane (ZERO uniform brick grid!): weathered concrete sidewalk slabs,
    green painted bike-lane edge, rain-kissed street lane & wind-blown maple leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _spiral_stair(c: PlaceSceneCanvas, layer: str, sx: float, top_y: float, bot_y: float) -> None:
    """Signature Montreal exterior wrought-iron spiral staircase."""
    c.rect(layer, sx - 1.4, top_y, 2.8, bot_y - top_y, "#222026")
    steps = 10
    for i in range(steps):
        t = i / (steps - 1)
        sy = top_y + 4 + t * (bot_y - top_y - 6)
        swing = math.sin(t * math.pi * 1.4) * 9.5
        c.rect(layer, min(sx, sx + swing), sy, abs(swing) + 4.2, 2.1, "#32303A", rx=0.5)
        c.rect(layer, sx + swing + (3.0 if swing >= 0 else -1.0), sy - 8.0, 1.0, 8.5, "#2A2830")
    pts = [(sx + math.sin((i / (steps - 1)) * math.pi * 1.4) * 11.0, top_y - 4 + (i / (steps - 1)) * (bot_y - top_y - 6)) for i in range(steps)]
    c.path(layer, "M" + "L".join(f"{_r(x)},{_r(y)}" for x, y in pts) + "L" + "L".join(f"{_r(x)},{_r(y + 1.8)}" for x, y in reversed(pts)) + "Z", fill="#26242C")


def _autumn_tree(c: PlaceSceneCanvas, bx: float, by: float, h: float, rx: float, col_set: tuple[str, str, str], seed: int) -> None:
    deep, mid, hi = col_set
    c.ellipse("ground_surface", bx + 5, by + 2, rx * 0.85, 5.2, "#28222C", a=0.22)
    c.rect("near_street", bx - 2.4, by - h * 0.62, 4.8, h * 0.64, "#4A362C")
    cy = by - h * 0.66
    c.beam("near_street", bx, cy + 7, bx - rx * 0.42, cy - 8, 2.2, "#4A362C")
    c.beam("near_street", bx, cy + 5, bx + rx * 0.40, cy - 6, 2.0, "#382820")
    for ox, oy, sx_c, sy_c, col in [(0, 6, rx * 1.8, rx * 1.15, deep), (-rx * 0.28, -2, rx * 1.4, rx * 0.96, mid), (-rx * 0.14, -12, rx * 1.06, rx * 0.72, hi)]:
        pts = [(bx + ox + math.cos((i / 7.0) * math.tau) * sx_c * 0.5 * (0.86 + 0.16 * math.sin(i * 2.1 + seed)), cy + oy + math.sin((i / 7.0) * math.tau) * sy_c * 0.5 * (0.84 + 0.16 * math.cos(i * 1.9 + seed))) for i in range(7)]
        parts = [f"M{_r(pts[0][0])},{_r(pts[0][1])}"]
        for i in range(7):
            p0, p1 = pts[i], pts[(i + 1) % 7]
            mx, my = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5
            dist = max(1.0, math.hypot(mx - (bx + ox), my - (cy + oy)))
            parts.append(f"Q{_r(mx + (mx - bx - ox) / dist * 5.6)},{_r(my + (my - cy - oy) / dist * 5.6)},{_r(p1[0])},{_r(p1[1])}")
        c.path("near_street", "".join(parts) + "Z", fill=col)


def _draw_sky_and_van_horne(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#F6A888", "#FEE6BE", 0.0, 0.56))
    c.cirrus_streak(174, 24, 178, 4.2, "#FFE6D0", 0.30)
    c.cirrus_streak(636, 22, 168, 4.0, "#FCDED0", 0.28)
    c.cumulus_bank(166, 58, 220, 26, "#A294B6", "#D69EA6", "#FDE4C8", a=0.44, seed=6)
    c.cumulus_bank(776, 54, 224, 28, "#9A8CAE", "#CE98A2", "#FCDEC4", a=0.42, seed=2)
    c.path("far_horizon", f"M0,{gy}Q280,124,520,148Q780,120,964,152L964,{gy}Z", fill="#6C7284", a=0.58)

    # ===== Background Iconic VAN HORNE BRICK LOFT & WOODEN WATER TOWER (x=548..664) =====
    vx, vw, vh = 548.0, 114.0, 88.0
    c.rect("mid_landmark", vx, gy - vh, vw, vh, grad=lin_grad(vx, gy - vh, vx + vw, gy, "#A8624E", "#6E3A32"))
    for wy in (gy - 74, gy - 52, gy - 30):
        for wx in range(int(vx + 10), int(vx + vw - 14), 22):
            c.rect("mid_landmark", wx, wy, 12, 14, "#3A4452", rx=0.6)
            c.rect("lit_night", wx + 1, wy + 1, 10, 12, grad=rad_grad(wx + 6, wy + 7, 8, "#FFEEC0", "#E68E34", 0.88, 0.62))
    # Rooftop cedar water tower w/ iron hoop bands & sunlit conical cap!
    wtx, wty = vx + 78, gy - vh
    c.beam("mid_landmark", wtx - 10, wty, wtx - 7, wty - 20, 1.6, "#343238")
    c.beam("mid_landmark", wtx + 10, wty, wtx + 7, wty - 20, 1.6, "#343238")
    c.beam("mid_landmark", wtx - 9, wty - 3, wtx + 8, wty - 17, 1.0, "#343238")
    c.beam("mid_landmark", wtx + 9, wty - 3, wtx - 8, wty - 17, 1.0, "#343238")
    c.rect("mid_landmark", wtx - 12, wty - 44, 24, 24, grad=lin_grad(wtx - 12, wty - 44, wtx + 12, wty - 20, "#C49062", "#6A462E"))
    for hy_b in (wty - 38, wty - 32, wty - 26):
        c.rect("mid_landmark", wtx - 12, hy_b, 24, 1.2, "#342E30", a=0.72)
    c.poly("mid_landmark", [(wtx - 14, wty - 44), (wtx, wty - 58), (wtx + 14, wty - 44)], grad=lin_grad(wtx - 14, wty - 58, wtx + 14, wty - 44, "#767272", "#423E40"))

    # Detailed Saint-Viateur church stone bell spire w/ belfry arch & copper cross!
    c.rect("mid_landmark", 322, gy - 96, 24, 62, grad=lin_grad(322, gy - 96, 346, gy - 34, "#DED6C8", "#A8A094"))
    c.rect("mid_landmark", 320, gy - 96, 28, 3.2, "#EFE8DC")
    c.rect("mid_landmark", 329, gy - 88, 10, 14, "#3A4452", rx=4.5)
    c.rect("mid_landmark", 322, gy - 68, 24, 2.5, "#B8AFA0")
    c.poly("mid_landmark", [(319, gy - 96), (334, gy - 144), (349, gy - 96)], grad=lin_grad(319, gy - 144, 349, gy - 96, "#5C8E8A", "#345C5A"))
    c.rect("mid_landmark", 333.2, gy - 152, 1.6, 8.5, "#DFB452")
    c.rect("mid_landmark", 330.6, gy - 149, 6.8, 1.4, "#DFB452")


def _draw_bagel_shop_and_triplexes(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR CENTERPIECE: ICONIC MILE END WOOD-FIRED BAGEL SHOP (x=392..546!) =====
    bx, bw, bh = 392.0, 152.0, 92.0
    # Brick oven chimney w/ curling warm wood-fire smoke wisps!
    c.rect("mid_architecture", bx + 114, gy - bh - 34, 16, 38, "#9E503E")
    c.rect("mid_architecture", bx + 112, gy - bh - 37, 20, 3.6, "#6E3228")
    for sy_w, ox_w, sr_w, sa_w in [(gy - bh - 44, 6, 8.5, 0.42), (gy - bh - 55, 18, 12.5, 0.32), (gy - bh - 68, 32, 16, 0.22)]:
        c.ellipse("mid_architecture", bx + 122 + ox_w, sy_w, sr_w, sr_w * 0.56, "#F6EFE6", a=sa_w)
    # Warm red-brick facade w/ staggered masonry patches
    c.rect("mid_architecture", bx, gy - bh, bw, bh, grad=lin_grad(bx, gy - bh, bx + bw, gy, "#C66E54", "#884236"))
    for r_i in range(8):
        for k_i in range(4):
            c.rect("mid_architecture", bx + 6 + ((r_i * 23 + k_i * 19) % 124), gy - bh + 12 + r_i * 9.5, 12, 3.4, "#DA8266" if (r_i + k_i) % 2 == 0 else "#6E342A", a=0.34, rx=0.4)
    c.cornice_dentils("mid_architecture", bx - 2, gy - bh - 3, bw + 4, 8.0, "#2E4C46", "#58867A", "#1E322E")
    # Classic painted bagel signboard (minimal sesame bagel emblem dots!) & hanging bracket
    c.rect("mid_architecture", bx + 20, gy - 54, bw - 40, 12, "#FAF2DE", rx=1.4)
    c.rect("mid_architecture", bx + 22, gy - 52, bw - 44, 8.0, "#B84236", rx=1.0)
    for si in (-28, -14, 0, 14, 28):
        c.ellipse("mid_architecture", bx + bw * 0.5 + si, gy - 48, 2.2, 2.2, "#FAF2DE", a=0.82)
        c.ellipse("mid_architecture", bx + bw * 0.5 + si, gy - 48, 0.9, 0.9, "#B84236")
    c.rect("mid_architecture", bx - 18, gy - 68, 18, 2.0, "#2A2428")
    c.ellipse("mid_architecture", bx - 14, gy - 58, 8.5, 8.5, "#DF9E46")
    c.ellipse("mid_architecture", bx - 14, gy - 58, 3.4, 3.4, "#F6A888")
    # Glowing brick wood-fired oven arch visible behind stacked golden bagels!
    c.scalloped_awning("mid_architecture", bx + 10, gy - 41, bw - 20, 8.0, 8, "#C84E3E", "#FAF4E8")
    c.rect("mid_architecture", bx + 18, gy - 33, 76, 26, "#3C2822")
    c.rect("lit_night", bx + 20, gy - 31, 72, 22, grad=rad_grad(bx + 56, gy - 20, 42, "#FFF4C4", "#E6822E", 0.96, 0.78))
    c.rect("lit_night", bx + 44, gy - 26, 24, 16, "#A64228", rx=10.0, a=0.38)
    # Stacked golden sesame Montreal bagels visible inside the glowing window!
    for bg_i in range(5):
        bgx = bx + 28 + bg_i * 13
        c.ellipse("mid_architecture", bgx, gy - 14, 4.6, 4.6, "#E2A248")
        c.ellipse("mid_architecture", bgx, gy - 14, 1.8, 1.8, "#3C2822")
        c.ellipse("lit_night", bgx, gy - 14, 4.2, 4.2, "#D88E34", a=0.72)
        c.ellipse("lit_night", bgx, gy - 14, 1.6, 1.6, "#5C301E", a=0.80)
    # Warm open wooden bagel shop door on right
    c.rect("mid_architecture", bx + 108, gy - 33, 24, 33, "#2E4C46", rx=1.4)
    c.rect("lit_night", bx + 111, gy - 29, 18, 18, grad=rad_grad(bx + 120, gy - 20, 14, "#FFF4C4", "#E69238", 0.94, 0.76))
    # Upstairs warm apartment windows
    for wx in (bx + 22, bx + 66, bx + 108):
        c.rect("mid_architecture", wx, gy - 80, 22, 20, "#424A56", rx=0.8)
        c.rect("lit_night", wx + 1, gy - 79, 20, 18, grad=rad_grad(wx + 11, gy - 70, 13, "#FFF4C4", "#E69238", 0.96, 0.78))
        c.rect("lit_night", wx + 10.4, gy - 79, 1.2, 18, "#382822", a=0.76)

    # ===== Vibrant Mile End Painted Triplexes (Left & Right!) =====
    houses = [
        (-4, 102, 126, "#6C8E7A", "#C84E42"),  # sage green
        (96, 104, 138, "#DFB462", "#3B5E86"),  # mustard ochre
        (198, 106, 118, "#CE7A6E", "#2F584A"),  # dusty coral
        (666, 102, 122, "#7C96AE", "#C85A42"),  # slate blue
        (766, 102, 136, "#DFBA76", "#3E6254"),  # warm ochre
        (866, 100, 120, "#C86E5C", "#385A7C"),  # terracotta
    ]
    for idx, (hx, hw, hh, wall, accent) in enumerate(houses):
        hy = gy - hh
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, wall, mix(wall, "#382A36", 0.30)))
        c.cornice_dentils("mid_architecture", hx - 1, hy - 2, hw + 2, 7.2, accent, mix(accent, "#FAF4EC", 0.36), "#221E24")
        # Colorful painted arched parapet peak accent!
        c.path("mid_architecture", f"M{_r(hx + hw * 0.25)},{_r(hy - 2)}Q{_r(hx + hw * 0.5)},{_r(hy - 18)},{_r(hx + hw * 0.75)},{_r(hy - 2)}Z", fill=accent)
        for wy in (hy + 22, hy + 56):
            for wx in (hx + 16, hx + hw - 36):
                c.rect("mid_architecture", wx - 2, wy - 3, 24, 3.2, "#EAE2D4")
                c.rect("mid_architecture", wx, wy, 20, 24, "#424A56", rx=0.6)
                c.rect("lit_night", wx + 1, wy + 1, 18, 22, grad=rad_grad(wx + 10, wy + 12, 14, "#FFF4C4", "#E69238", 0.96, 0.78))
                c.rect("mid_architecture", wx + 9.4, wy, 1.2, 24, "#FAF4EC", a=0.72)
                c.rect("lit_night", wx + 9.4, wy, 1.2, 24, "#342824", a=0.76)
                c.rect("lit_night", wx + 1, wy + 11.5, 18, 1.0, "#342824", a=0.70)
        # 2nd-floor wrought-iron balcony landing connecting cleanly to spiral stair!
        c.rect("mid_architecture", hx + 16, hy + 46, hw - 32, 2.2, "#24222A")
        c.rect("mid_architecture", hx + 16, hy + 38, hw - 32, 1.4, "#24222A")
        for bi in range(int(hx + 20), int(hx + hw - 18), 6):
            c.rect("mid_architecture", bi, hy + 38, 1.0, 9.0, "#24222A")
        # Ground-floor indie café / vinyl storefront awnings & spiral stairs
        c.scalloped_awning("mid_architecture", hx + 12, gy - 40, hw - 24, 7.2, 6, accent, "#FAF4E8")
        dcx = hx + hw * 0.5
        c.rect("mid_architecture", dcx - 11, gy - 32, 22, 32, mix(accent, "#1E1A1E", 0.28), rx=2.0)
        c.rect("lit_night", dcx - 8, gy - 28, 16, 18, grad=rad_grad(dcx, gy - 19, 12, "#FFF4C4", "#E69238", 0.92, 0.72))
        _spiral_stair(c, "near_street", dcx + (20 if idx % 2 == 0 else -20), hy + 46, gy)


def _draw_sidewalk_terrace_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Weathered warm sidewalk + green painted bike lane + asphalt avenue!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 30, grad=lin_grad(0, gy, 0, gy + 30, "#D2C8BA", "#9C9286"))
    for fx_s in range(0, 960, 56):
        c.rect("ground_surface", fx_s, gy, 1.2, 30, "#70665E", a=0.34)
    c.rect("ground_surface", 0, gy + 29, PLACE_VB_W, 3.8, "#605A54")
    # Classic Montreal green painted bike lane w/ directional chevron & road dashes!
    c.rect("ground_surface", 0, gy + 32.8, PLACE_VB_W, 13.0, "#46765C", a=0.82)
    c.rect("ground_surface", 0, gy + 45.8, PLACE_VB_W, 1.6, "#FAF4EC", a=0.68)
    for ax_c in (148, 480, 812):
        c.poly("ground_surface", [(ax_c, gy + 36.2), (ax_c + 10, gy + 39.2), (ax_c, gy + 42.2), (ax_c + 3, gy + 39.2)], "#FAF4EC", a=0.72)
    c.rect("ground_surface", 0, gy + 47.4, PLACE_VB_W, gh - 47.4, grad=lin_grad(0, gy + 47.4, 0, 320, "#464854", "#282A36"))
    for dx_r in (72, 206, 340, 474, 608, 742, 876):
        c.rect("ground_surface", dx_r, gy + 66, 38, 2.8, "#E4CA78", a=0.46)
    for rx_a in (152, 468, 816):
        c.rect("lit_night", rx_a - 14, gy + 48, 28, 30, grad=lin_grad(rx_a, gy + 48, rx_a, gy + 78, "#FFE09E", "#E88E38", 0.22, 0.0))
    # Grounding contact shadow bands under buildings
    c.rect("ground_surface", 0, gy, 304, 6.5, grad=lin_grad(0, gy, 0, gy + 6.5, "#261E24", "#3A3038", 0.30, 0.0))
    c.rect("ground_surface", 392, gy, 152, 6.5, grad=lin_grad(392, gy, 392, gy + 6.5, "#261E24", "#3A3038", 0.32, 0.0))
    c.rect("ground_surface", 666, gy, 298, 6.5, grad=lin_grad(666, gy, 666, gy + 6.5, "#261E24", "#3A3038", 0.30, 0.0))

    # Festoon string lights spanning Rue St-Viateur café gaps!
    for sx0, sx1, sy, sag in [(302, 396, gy - 84, 18), (542, 668, gy - 84, 20)]:
        c.path("near_street", f"M{_r(sx0)},{_r(sy)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag)},{_r(sx1)},{_r(sy)}L{_r(sx1)},{_r(sy + 1.4)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag + 1.4)},{_r(sx0)},{_r(sy + 1.4)}Z", fill="#2A2428", a=0.78)
        for bi in range(1, 6):
            t = bi / 6.0
            bx_f, by_f = sx0 + (sx1 - sx0) * t, sy + sag * 0.5 * (4.0 * t * (1.0 - t))
            c.ellipse("near_street", bx_f, by_f + 2.6, 2.3, 2.7, "#FAF2D6")
            c.glow_halo(bx_f, by_f + 2.6, 10, "#FFE8A8", "#E89638", 0.54)
            c.ellipse("lit_night", bx_f, by_f + 2.6, 2.3, 2.7, "#FFF8DC", a=0.98)

    # Charming striped café terrace umbrella, bistro table, chalkboard easel & vintage cruiser bike!
    px_u = 348.0
    c.rect("near_street", px_u - 1.0, gy - 44, 2.0, 44, "#4A3A32")
    c.path("near_street", f"M{_r(px_u - 22)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 52)},{_r(px_u + 22)},{_r(gy - 38)}Z", fill="#3B6E5C")
    c.path("near_street", f"M{_r(px_u - 8)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 50)},{_r(px_u + 8)},{_r(gy - 38)}Z", fill="#FAF4E8")
    c.rect("near_street", px_u - 12, gy - 16, 24, 2.8, "#FAF4E8", rx=0.8)
    c.rect("near_street", px_u - 1.0, gy - 14, 2.0, 14, "#3A3230")
    c.rect("near_street", px_u - 6.0, gy - 18.6, 3.6, 2.6, "#FAF4EC", rx=0.5)
    for cx_b, sgn in [(px_u - 18, -1), (px_u + 18, 1)]:
        c.rect("near_street", cx_b - 4, gy - 10, 8, 1.8, "#3A3230")
        c.rect("near_street", cx_b + sgn * 3.5, gy - 20, 1.4, 20, "#3A3230")
        c.rect("near_street", cx_b - sgn * 3.5, gy - 10, 1.4, 10, "#3A3230")
    c.poly("near_street", [(556, gy), (560, gy - 16), (564, gy - 16), (568, gy)], "#5A4234")
    c.rect("near_street", 559, gy - 14, 6.2, 8.8, "#2A2C34", rx=0.4)
    # Vintage cruiser bicycle resting on sidewalk beside bagel shop
    bkx = 602.0
    for wx_b in (bkx - 10, bkx + 10):
        c.ellipse("near_street", wx_b, gy - 6.8, 6.4, 6.4, "#2A2830")
        c.ellipse("near_street", wx_b, gy - 6.8, 4.6, 4.6, "#9C9286")
    c.beam("near_street", bkx - 10, gy - 7, bkx, gy - 15, 1.8, "#C84E42")
    c.beam("near_street", bkx, gy - 15, bkx + 8, gy - 14, 1.8, "#C84E42")
    c.beam("near_street", bkx + 10, gy - 7, bkx + 8, gy - 18, 1.6, "#C84E42")
    c.rect("near_street", bkx - 2.5, gy - 17, 5.2, 2.0, "#4A3224", rx=0.8)

    # Autumn Mile End sugar maples framing Rue St-Viateur
    _autumn_tree(c, 304, gy + 2, 118, 28, ("#7C2824", "#BA4232", "#E6723A"), 3)
    _autumn_tree(c, 656, gy + 2, 122, 30, ("#8C521C", "#CA7E28", "#EEAC3E"), 7)

    # Naturally wind-scattered autumn maple leaves + warm doorway reflections
    for i in range(36):
        lx_l = (i * 197 + 23) % 940 + 10
        ly_l = gy + 4 + ((i * 13 + 5) % 23)
        c.ellipse("ground_surface", lx_l, ly_l, 2.4, 1.2, ["#C84232", "#E68A32", "#F2BE46", "#9E3426"][i % 4], a=0.80)
    for rx_l in (152, 468, 816):
        c.ellipse("lit_night", rx_l, gy + 12, 48, 9.0, grad=rad_grad(rx_l, gy + 12, 48, "#FFDC94", "#E88E38", 0.22, 0.0))


def build_mile_end() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/montreal/mile_end",
        name="Mile End",
        subtitle="Rue St-Viateur · Wood-Fired Bagel Shop, Painted Triplexes, Van Horne Tower & Bike Lane",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_van_horne(c)
    _draw_bagel_shop_and_triplexes(c)
    _draw_sidewalk_terrace_and_props(c)
    return c.to_scene_dict()
