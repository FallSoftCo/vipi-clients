"""#111 Gordes, Provence — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Perched Luberon Cliff Village & Château:
  - Golden-rose Provençal sunset sky over sweeping Luberon valley ridges,
    cirrus streaks, pastel cumulus, crescent moon & 32 stars
  - Hero centerpiece: Iconic perched village of GORDES cascading dramatically
    up a steep sunlit limestone cliffside! Tiered honey-cream houses with
    terracotta barrel-tile roofs climbing to the Renaissance Château de
    Gordes & Église Saint-Firmin belltower at the summit!
  - Sparkling Blue-Hour warm amber windows peppering every tier of the cliff
  - Flanking honey-stone Provençal olive-oil atelier & village café with
    sage/lavender-blue shutters, stone arches & terracotta roofs
  - Foreground: Irregular hillside limestone calade terrace pavers, sentinel
    cypresses, silvery olive trees, dry-stone parapet & glowing lanterns!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_cypress(c: PlaceSceneCanvas, x: float, base_y: float, h: float, w: float, layer: str = "near_street") -> None:
    c.rect(layer, x - 1.5, base_y - 10, 3.0, 10, "#5E402E")
    c.path(
        layer,
        f"M{_r(x)},{_r(base_y - h)}Q{_r(x - w * 0.72)},{_r(base_y - h * 0.56)},{_r(x - w * 0.52)},{_r(base_y - 8)}"
        f"Q{_r(x)},{_r(base_y - 4)},{_r(x + w * 0.52)},{_r(base_y - 8)}"
        f"Q{_r(x + w * 0.72)},{_r(base_y - h * 0.56)},{_r(x)},{_r(base_y - h)}Z",
        grad=lin_grad(x - w * 0.5, base_y - h, x + w * 0.5, base_y - 8, "#467048", "#1E3A26"),
    )


def _draw_sky_and_gordes_cliff(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#223068", "#FFB87E", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 140, grad=lin_grad(0, 52, 0, 198, "#DE7A7A", "#FFE8B4", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 250, 114, grad=rad_grad(480, 126, 250, "#FFF8DE", "#EE8E66", 0.52, 0.0))
    c.cirrus_streak(186, 22, 192, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(742, 20, 196, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(278, 42, 152, 13, "#6E64A2", "#DA8A9E", "#FFE4BE", a=0.38, seed=13)
    c.cumulus_bank(704, 38, 160, 14, "#605896", "#CA8298", "#FAD8B4", a=0.36, seed=31)
    mx, my = 868.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 283 + (i % 5) * 41 + 17) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Distant Luberon valley violet-gold ridges & sunlit hilltop terraces
    c.path("far_horizon", "M0,176Q160,126,342,152Q480,118,660,148Q820,120,960,158L960,210L0,210Z", "#7E6E98", a=0.76)
    c.path("far_horizon", "M0,188Q180,148,380,168Q560,142,760,168Q880,150,960,174L960,220L0,220Z", "#6E5D86", a=0.80)
    for gi_f in range(36):
        c.ellipse("far_horizon", 22 + ((gi_f * 61) % 916), 152 + ((gi_f * 13) % 24), 8.5, 4.8, "#5A6B54" if gi_f % 2 else "#495B48", a=0.65)
    # Steep terraced limestone cliff escarpment rising out of olive scrub!
    c.path("mid_water", f"M184,{gy}Q268,148,376,120Q480,92,584,120Q692,148,776,{gy}Z", grad=lin_grad(184, 92, 776, gy, "#D6C4A4", "#8B785E"))
    # Vertical stratified rock crags & warm sunlit cliff ledges
    for li in range(74):
        lx_c = 218 + ((li * 31) % 524)
        ly_c = 142 + ((li * 13) % 80)
        c.rect("mid_water", lx_c, ly_c, 22 + (li % 4) * 8, 5.2, "#EFE2C8" if li % 2 else "#6F5E48", a=0.40)
    # Lush olive-green cliff scrub hugging base of rock wall
    for oi in range(132):
        ox = 196 + ((oi * 37 + (oi // 7) * 19) % 568)
        oy = 176 + ((oi * 11) % 48)
        c.ellipse("mid_water", ox, oy, 9.0 + (oi % 3) * 2.5, 5.2, "#386040" if oi % 2 else "#527C52", a=0.90)

    # HERO CASCADING VILLAGE: Tiered golden-cream stone houses stepping up the cliff!
    tiers = [
        # Lower terrace (y_base ~198)
        (254, 152, 40, 42, "#E8D0AC"),
        (296, 156, 38, 38, "#DFC29A"),
        (336, 148, 42, 46, "#F0D8B4"),
        (382, 150, 38, 44, "#DEC29E"),
        (424, 148, 44, 46, "#EAD2AE"),
        (472, 152, 40, 42, "#E2C6A0"),
        (516, 148, 42, 46, "#F2DAB8"),
        (562, 154, 40, 40, "#E4C8A2"),
        (606, 150, 42, 44, "#ECD4B0"),
        (652, 156, 38, 38, "#DEC098"),
        # Middle terrace (y_base ~150)
        (308, 114, 42, 40, "#F0D8B4"),
        (354, 110, 46, 44, "#E2C6A0"),
        (404, 108, 42, 46, "#ECD4B0"),
        (496, 108, 44, 46, "#F2DAB8"),
        (544, 112, 44, 42, "#E0C49E"),
        (592, 116, 40, 38, "#EAD0AA"),
    ]
    for idx, (hx, hy, hw, hh, wall_c) in enumerate(tiers):
        c.rect("mid_landmark", hx, hy, hw, hh, wall_c)
        c.rect("mid_landmark", hx, hy + hh - 6, hw, 6, "#A69478", a=0.35)
        c.poly("mid_landmark", [(hx - 3, hy), (hx + 6, hy - 8), (hx + hw - 6, hy - 8), (hx + hw + 3, hy)], "#C26646" if idx % 2 else "#A44E38")
        c.rect("mid_landmark", hx + 4, hy - 12, 5.5, 6.0, "#DFC8A6")
        for ry_h in (hy + 8, hy + 22):
            for wx_h in range(hx + 6, hx + hw - 8, 12):
                c.rect("mid_landmark", wx_h, ry_h, 5.5, 8.0, "#2A3440")
                if (idx + wx_h + ry_h) % 3 != 1 and not (256 <= wx_h <= 294 or 664 <= wx_h <= 704):
                    c.rect("lit_night", wx_h + 0.8, ry_h + 0.8, 3.9, 6.4, "#FFE29C", a=0.80)

    # SUMMIT LANDMARK: Renaissance CHÂTEAU DE GORDES & Église Saint-Firmin belltower!
    cx = 480.0
    c.rect("mid_landmark", cx - 56, 62, 112, 54, grad=lin_grad(cx - 56, 62, cx + 56, 62, "#F4DEC0", "#C4A47C"))
    c.poly("mid_landmark", [(cx - 60, 62), (cx, 44), (cx + 60, 62)], "#C86A48")
    # Cylindrical Renaissance turret corner bastions
    for tx_c in (cx - 54, cx + 54):
        c.rect("mid_landmark", tx_c - 10, 56, 20, 64, grad=lin_grad(tx_c - 10, 56, tx_c + 10, 56, "#F6E4C8", "#BC9A72"))
        c.poly("mid_landmark", [(tx_c - 12, 56), (tx_c, 38), (tx_c + 12, 56)], "#B6583E")
    # Stone church belltower rising beside the Château
    c.rect("mid_landmark", cx + 10, 32, 24, 34, "#EFE0C4")
    c.path("mid_landmark", f"M{cx + 18},54L{cx + 18},42Q{cx + 22},37,{cx + 26},42L{cx + 26},54Z", "#2E2E36")
    c.poly("mid_landmark", [(cx + 8, 32), (cx + 22, 16), (cx + 36, 32)], "#A44E38")
    for wx_c in (cx - 38, cx - 18, cx + 2, cx + 22, cx + 40):
        c.rect("mid_landmark", wx_c - 4, 72, 8.0, 12.0, "#2C3440")
        c.rect("lit_night", wx_c - 3.0, 73.0, 6.0, 10.0, "#FFE49C", a=0.84)
    for wx_l in (cx - 26, cx, cx + 26):
        c.rect("mid_landmark", wx_l - 4, 94, 8.0, 11.0, "#2C3440")
        c.rect("lit_night", wx_l - 3.0, 95.0, 6.0, 9.0, "#FFE49C", a=0.78)
    c.glow_halo(cx, 66, 46, "#FFE8A8", "#E89652", 0.22)


def _draw_flanking_stone_shops(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    for bx, bw, btop, w_hi, w_lo, shutter_c, awc in [
        (6.0, 212.0, 92.0, "#F2DAC0", "#C8A67E", "#628EA8", "#B4563E"),
        (742.0, 212.0, 96.0, "#EBD0AC", "#BE9B72", "#5C8466", "#7B50A2"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        for fi in range(62):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 196), btop + 8 + ((fi * 17) % 120), 5.0, 2.0, "#FFF2D6" if fi % 2 else "#8E6E4E", a=0.28)
        c.poly("mid_architecture", [(bx - 8, btop), (bx + bw * 0.5, btop - 26), (bx + bw + 8, btop)], grad=lin_grad(bx, btop - 26, bx + bw, btop, "#C86A48", "#8A3E2A"))
        for tx_r in range(int(bx - 4), int(bx + bw + 4), 10):
            c.ellipse("mid_architecture", tx_r + 3, btop + 1.5, 4.4, 2.4, "#D87A56" if (tx_r // 10) % 2 else "#A44E36")
        for wx in (bx + 26, bx + 92, bx + 158):
            c.rect("mid_architecture", wx - 5.5, btop + 18, 5.0, 32, shutter_c)
            c.rect("mid_architecture", wx + 28.5, btop + 18, 5.0, 32, shutter_c)
            c.rect("mid_architecture", wx, btop + 18, 28, 32, "#2A3644")
            c.rect("lit_night", wx + 1.4, btop + 19.4, 25.2, 29.2, "#FFE29C", a=0.80)
            c.rect("lit_night", wx + 13.4, btop + 19.0, 1.2, 30, "#362820", a=0.88)
        c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
        c.rect("mid_architecture", bx + 14, gy - 52, bw - 28, 38, "#624834")
        c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.74)
        for ln in ("mid_architecture", "lit_night"):
            c.rect(ln, bx + 14, gy - 14, bw - 28, 14, awc if ln == "mid_architecture" else "#201818")
            c.rect(ln, bx + 142, gy - 48, 28, 34, awc)
            c.rect(ln, bx + 146, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        for lp_x in (bx + 42, bx + 84, bx + 124):
            c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
            c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
        c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 14, 10, awc, "#FAF4E4", "#241818")


def _draw_gordes_calade_lane(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Irregular pale-gold hillside limestone calade pavers + dry-stone parapet
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CEBE9E", "#8E7E62"))
    stone_cols = ["#DFCFAF", "#BCA98A", "#EAE0C8", "#A8987A"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.6, stone_cols[idx % len(stone_cols)], rx=3.6, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.6, "#FFF7E8", a=0.25)
            x_cur += w
            idx += 1
    for i in range(420):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.ellipse("ground_surface", fx, fy, 1.4, 0.9, "#FAF0DC" if i % 2 else "#5A4C38", a=0.26)

    # Flanking cypresses, silvery olive trees & potted terracotta lavender tubs
    _draw_cypress(c, 240, gy, 114, 15, "near_street")
    _draw_cypress(c, 720, gy, 116, 16, "near_street")
    for ptx in (198, 294, 666, 756):
        c.poly("near_street", [(ptx - 5.5, gy), (ptx + 5.5, gy), (ptx + 7.5, gy - 10), (ptx - 7.5, gy - 10)], "#B85E42")
        c.ellipse("near_street", ptx, gy - 12.5, 7.2, 4.4, "#7E52A4")
        c.ellipse("near_street", ptx - 2, gy - 14.5, 3.2, 2.2, "#B486DC")
    c.botanical_tree(276, gy, 104, 26, 19, "#4E684E", "#6E8E6A", "#9AB892", "#C8DCBE", seed=17)
    c.botanical_tree(686, gy, 106, 27, 20, "#4E684E", "#6E8E6A", "#9AB892", "#C8DCBE", seed=31)

    for lx in (216, 384, 576, 744):
        c.rect("near_street", lx - 1.6, 158, 3.2, gy - 158, "#2A3032")
        c.poly("near_street", [(lx - 4.8, 158), (lx + 4.8, 158), (lx + 3.4, 162), (lx - 3.4, 162)], "#2A3032")
        c.ellipse("near_street", lx, 153, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 153, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 153, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 158), (lx + 7, 158), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)


def build_gordes() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "fr/provence/gordes",
        "Gordes",
        "Hilltop Village · Château de Gordes · Cypresses · Calades",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_gordes_cliff(c)
    _draw_flanking_stone_shops(c)
    _draw_gordes_calade_lane(c)
    return c.to_scene_dict()
