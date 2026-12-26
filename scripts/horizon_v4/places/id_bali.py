"""#166 Indonesia · Bali — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Mount Agung, Lake Bratan & Pura Ulun Danu (shard-04):
  - Luminous tropical orchid-gold Balinese twilight sky, sunlit volcano mist,
    layered cumulus, crescent moon & 44 stars
  - Hero geology: Soaring sacred volcanic cone of MOUNT AGUNG framed by misty
    emerald highland ridges of Bedugul!
  - Hero landmark: Iconic floating 11-tiered thatched-palm-fiber (*ijuk*)
    PURA ULUN DANU BERATAN water temple rising cleanly from glassy emerald-
    cobalt Lake Bratan with warm mirror reflection & lotus pads!
  - Flanking carved dark volcanic-stone Balinese CANDI BENTAR split gate,
    swaying coconut palms, bamboo Balinese penjor ceremonial poles, crimson
    hibiscus/frangipani blossoms, warm basalt temple courtyard & mossy flagstones!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _palm_tree(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(layer, f"M{x - 3.4},{base_y}Q{x + lean * 0.4 - 2.2},{base_y - h * 0.55},{tx - 1.8},{ty}L{tx + 1.8},{ty}Q{x + lean * 0.4 + 2.2},{base_y - h * 0.55},{x + 3.4},{base_y}Z", "#6E523C")
    for fi in range(6):
        c.rect(layer, x + lean * (fi / 6.0) - 2.6, base_y - (fi + 1) * (h / 7.0), 5.2, 1.3, "#4A3424", a=0.52)
    for dx, dy, cx_off, cy_off, col in [
        (-30, 12, -17, -13, "#2A583E"), (-22, -13, -13, -21, "#427850"),
        (-4, -22, -2, -26, "#5C8E58"), (18, -17, 13, -23, "#427850"),
        (30, 9, 17, -13, "#28543C"), (17, 20, 13, -2, "#1C402E"),
        (-17, 20, -11, -2, "#1C402E"),
    ]:
        c.path(layer, f"M{tx},{ty}Q{tx + cx_off},{ty + cy_off},{tx + dx},{ty + dy}Q{tx + cx_off * 0.6},{ty + cy_off * 0.3},{tx},{ty + 2.0}Z", col)


def _meru_temple(c: PlaceSceneCanvas, x: float, base_y: float, tiers: int, base_w: float, tier_h: float) -> None:
    """Iconic Balinese multi-tiered thatched palm-fiber (*ijuk*) Meru shrine."""
    c.rect("mid_landmark", x - base_w * 0.44, base_y - 16, base_w * 0.88, 16, "#A69E92")
    c.rect("mid_landmark", x - base_w * 0.50, base_y - 4.0, base_w, 4.0, "#7E766C")
    # Warm glowing recessed inner sanctum shrine door
    c.rect("mid_landmark", x - 5.2, base_y - 13, 10.4, 9.0, "#2A1E1A")
    c.rect("lit_night", x - 4.0, base_y - 12, 8.0, 7.0, "#FFD880", a=0.86)
    y_cur = base_y - 16
    for ti in range(tiers):
        frac = 1.0 - (ti / (tiers + 1.4)) * 0.72
        tw = base_w * frac
        c.poly("mid_landmark", [(x - tw * 0.62, y_cur), (x - tw * 0.32, y_cur - tier_h), (x + tw * 0.32, y_cur - tier_h), (x + tw * 0.62, y_cur)], "#222428" if ti % 2 else "#2C2E34")
        c.rect("mid_landmark", x - tw * 0.60, y_cur - 1.2, tw * 1.20, 1.4, "#5E564E", a=0.62)
        c.rect("mid_landmark", x - tw * 0.30, y_cur - tier_h, tw * 0.60, 2.2, "#8A7C6E", a=0.72)
        y_cur -= (tier_h - 1.5)
    c.rect("mid_landmark", x - 0.8, y_cur - 8, 1.6, 8.5, "#D8A646")
    c.ellipse("mid_landmark", x, y_cur - 9.0, 1.8, 1.8, "#E8BA46")


def _candi_bentar_half(c: PlaceSceneCanvas, x: float, base_y: float, flip: bool) -> None:
    """Carved volcanic-andesite Balinese split gateway wing."""
    d = -1.0 if flip else 1.0
    # Inner vertical sheer cut face (signature split!)
    pts = [
        (x, base_y), (x, base_y - 98), (x + d * 12, base_y - 94), (x + d * 14, base_y - 82),
        (x + d * 22, base_y - 78), (x + d * 24, base_y - 62), (x + d * 32, base_y - 56),
        (x + d * 36, base_y - 34), (x + d * 44, base_y - 26), (x + d * 48, base_y),
    ]
    c.poly("near_street", pts, grad=lin_grad(x, base_y - 98, x + d * 48, base_y, "#68625C", "#3C3836"))
    # Stepped carved horizontal stone temple relief ledges
    for sy_o, sw_o in [(18, 42), (38, 34), (58, 25), (76, 16), (90, 9)]:
        lx = x if not flip else x - sw_o
        c.rect("near_street", lx, base_y - sy_o, sw_o, 2.4, "#A69E92", a=0.58)
    # Warm stone offering niche glowing on gate cheek
    nx = x + d * 14
    c.rect("near_street", nx - 3.6, base_y - 24, 7.2, 10.0, "#241E1A", rx=1.2)
    c.rect("lit_night", nx - 2.4, base_y - 22.8, 4.8, 7.6, "#FFE29C", a=0.88)


def _draw_sky_agung_and_temple(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E2654", "#F8A26C", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#BA5C78", "#FFE6B8", 0.0, 0.46))
    c.ellipse("sky_haze", 480, 128, 300, 118, grad=rad_grad(480, 128, 300, "#FFF6DA", "#DE7658", 0.52, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C8", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#644474", "#C67288", "#FFE4B2", a=0.40, seed=55)
    c.cumulus_bank(678, 38, 166, 14, "#563C6A", "#B8667E", "#FCD6A4", a=0.40, seed=75)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(44):
        sx = 18 + ((i * 233 + (i % 7) * 39 + 15) % 924)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        r = 1.35 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Sacred volcanic cone of MOUNT AGUNG framed by misty emerald highland ridges!
    c.path("far_horizon", "M0,180L138,128L282,144L412,96L472,42L494,42L566,104L694,138L832,120L960,158L960,192L0,192Z", grad=lin_grad(0, 42, 0, 192, "#62587A", "#3A465C"))
    # Sunlit rose-alpenglow left slope & volcanic radial gullies across Mount Agung!
    c.poly("far_horizon", [(412, 96), (472, 42), (482, 44), (470, 152), (370, 152)], "#D4908E", a=0.38)
    for gx0, gx1 in [(-18, -56), (-6, -24), (8, 28), (22, 62)]:
        c.poly("far_horizon", [(482 + gx0, 48), (482 + gx0 + 2.4, 48), (482 + gx1 + 5.0, 154), (482 + gx1, 154)], "#2E3048" if gx0 > 0 else "#EAA89A", a=0.28)
    # Lush misty green Bedugul highland shoreline bank grounding temple reflection
    c.path("far_horizon", "M0,180Q220,156,480,166Q740,154,960,178L960,186L0,186Z", "#2E5442")
    for tx_d in range(18, 948, 14):
        c.ellipse("far_horizon", tx_d, 173 + (tx_d % 5), 11.5, 5.8, "#3C6E4E" if tx_d % 2 else "#264B38", a=0.80)
        if tx_d % 42 == 18:
            c.rect("far_horizon", tx_d - 0.8, 158, 1.6, 15, "#5C402C")
            c.ellipse("far_horizon", tx_d, 157, 6.2, 3.0, "#386B46")
    # Flanking Balinese wooden-pillared thatched Bale gazebos nestled along far shores!
    for bx_b in (28, 868):
        c.rect("mid_architecture", bx_b, 168, 64, 14, "#6E5A4C")
        c.rect("mid_architecture", bx_b + 8, 144, 3.6, 24, "#4A2E1E")
        c.rect("mid_architecture", bx_b + 52, 144, 3.6, 24, "#4A2E1E")
        c.rect("lit_night", bx_b + 14, 148, 36, 16, "#FFD880", a=0.45)
        c.poly("mid_architecture", [(bx_b - 6, 148), (bx_b + 32, 124), (bx_b + 70, 148)], "#3A2C24")
        c.poly("mid_architecture", [(bx_b - 2, 148), (bx_b + 32, 127), (bx_b + 32, 148)], "#5E4636", a=0.58)
        c.rect("mid_architecture", bx_b + 26, 121, 12, 3.2, "#D8A646")
    # Delicate glowing Balinese fireflies hovering over Lake Bratan lotus pond at dusk!
    for fi in range(28):
        hx = ((fi * 2654435761) >> 14) & 0xFFFF
        hy = (((fi + 89) * 2246822519) >> 14) & 0xFFFF
        c.ellipse("lit_night", 250 + (hx % 460), 146 + (hy % 68), 1.5, 1.5, "#FFF28E", a=0.84)

    # Glassy caldera LAKE BRATAN reflecting the floating temple!
    c.rect("mid_water", 0, 180, PLACE_VB_W, 52, grad=lin_grad(0, 180, 0, 232, "#246674", "#103442"))
    for gi in range(148):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 47) * 2246822519) >> 14) & 0xFFFF
        gx_w = 14 + (hx % 932)
        gy_w = 183 + (hy % 44)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.2, "#D2F2F2" if gi % 2 else "#FFE2A2", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFB866", a=0.28)
    # Soft inverted Meru silhouette shimmer in calm Lake Bratan
    c.poly("mid_water", [(420, 186), (480, 224), (540, 186)], "#1A2226", a=0.24)
    # Pink lotus blossoms floating on glassy temple pond
    for lx_l, ly_l in [(336, 206), (362, 212), (402, 209), (558, 210), (596, 207), (624, 213)]:
        c.ellipse("mid_water", lx_l, ly_l, 7.2, 2.2, "#326B46")
        c.ellipse("mid_water", lx_l, ly_l - 1.6, 3.2, 2.0, "#F48AB0")

    # HERO LANDMARK: Floating 11-tier PURA ULUN DANU BERATAN water temple!
    c.rect("mid_landmark", 374, 180, 212, 6.2, "#A69E92")
    _meru_temple(c, 480.0, 181.0, 9, 54.0, 11.2)
    _meru_temple(c, 412.0, 181.0, 3, 34.0, 9.6)
    _meru_temple(c, 548.0, 181.0, 3, 34.0, 9.6)


def _draw_gate_palms_and_courtyard(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic flanking volcanic-stone Candi Bentar split gate!
    _candi_bentar_half(c, 224.0, gy, True)
    _candi_bentar_half(c, 736.0, gy, False)

    # Swaying Balinese coconut palms framing the sacred mountain & water temple
    _palm_tree(c, "near_street", 94, gy - 2, 122, 16)
    _palm_tree(c, "near_street", 156, gy - 2, 98, -10)
    _palm_tree(c, "near_street", 804, gy - 2, 102, 12)
    _palm_tree(c, "near_street", 868, gy - 2, 124, -16)

    # Ceremonial curving bamboo Balinese PENJOR poles flanking the split gate!
    for px_p, d in [(274, 1.0), (686, -1.0)]:
        c.path("near_street", f"M{px_p - 1.2},{gy}Q{px_p + d * 4},{gy - 66},{px_p + d * 24},{gy - 94}L{px_p + d * 25},{gy - 92}Q{px_p + d * 6},{gy - 64},{px_p + 1.2},{gy}Z", "#B8A658")
        # Hanging decorative cream palm-leaf tassel (lamac)
        c.poly("near_street", [(px_p + d * 24, gy - 92), (px_p + d * 21, gy - 72), (px_p + d * 27, gy - 72)], "#F8F2DE")

    # Low carved stone Balinese courtyard wall & ceremonial black-white poleng cloth accents!
    c.rect("near_street", 224, gy - 10, 80, 10, "#6E665E")
    c.rect("near_street", 656, gy - 10, 80, 10, "#6E665E")
    c.rect("near_street", 222, gy - 12, 84, 2.6, "#9A9288")
    c.rect("near_street", 654, gy - 12, 84, 2.6, "#9A9288")
    # Traditional black-and-white checkered poleng sarong cloth wrapped around lamp plinths!
    for bx_l in (312, 648):
        c.rect("near_street", bx_l - 4.0, gy - 28, 8.0, 28, "#6E665E")
        for pr in range(2):
            for pc in range(2):
                c.rect("near_street", bx_l - 4.2 + pc * 4.2, gy - 15 + pr * 4.2, 4.2, 4.2, "#FAF6EE" if (pr + pc) % 2 == 0 else "#1E2024")
        c.rect("near_street", bx_l - 5.6, gy - 32, 11.2, 4.4, "#8E867E")
        c.ellipse("lit_night", bx_l, gy - 34, 3.2, 3.8, "#FFF4C4")
        c.glow_halo(bx_l, gy - 34, 20, "#FFE498", "#E89242", 0.36)
        c.ellipse("lit_night", bx_l, gy + 10, 34, 13, grad=rad_grad(bx_l, gy + 10, 34, "#FFC26A", "#DE7632", 0.22, 0.0))
    # Woven palm-leaf canang sari flower offerings placed beside Candi Bentar split gate!
    for ox in (212, 238, 722, 748):
        c.rect("near_street", ox - 4.5, gy - 3.2, 9.0, 3.2, "#6E9A48", rx=0.6)
        c.ellipse("near_street", ox - 2.0, gy - 4.0, 1.4, 1.4, "#F2C838")
        c.ellipse("near_street", ox + 1.8, gy - 4.0, 1.4, 1.4, "#E84862")

    # Tropical hibiscus & frangipani flowering shrub clusters at gate foot
    for fx_h in (62, 246, 714, 898):
        c.ellipse("near_street", fx_h, gy - 10, 14, 9, "#2A5438")
        c.ellipse("near_street", fx_h - 4, gy - 13, 9, 6, "#42764C")
        for dx_f, dy_f, fcol in [(-5, -14, "#E84862"), (4, -12, "#FAF6EE"), (0, -8, "#F2C838")]:
            c.ellipse("near_street", fx_h + dx_f, gy + dy_f, 2.4, 2.4, fcol)

    # Additional lotus ripples & volcanic crater slope ribs across Bedugul ridges
    for ri_m in range(104):
        hx_r = ((ri_m * 2654435761) >> 14) & 0xFFFF
        c.rect("mid_water", 140 + (hx_r % 680), 182 + ((ri_m * 7) % 36), 10.0, 1.1, "#9CE2DE" if ri_m % 2 else "#FFE2A2", a=0.40)
    for fi_m in range(24):
        hx_f = ((fi_m * 3266489917) >> 14) & 0xFFFF
        hy_f = (((fi_m + 37) * 668265263) >> 14) & 0xFFFF
        c.rect("far_horizon", 24 + (hx_f % 912), 130 + (hy_f % 36), 9.0, 1.6, "#D89A94" if fi_m % 2 else "#2A3448", a=0.30)
    # Moss-accented dark volcanic-andesite Balinese temple flagstones
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#7C766E", "#4A4642"))
    stone_cols = ["#8C867E", "#6C6660", "#989288", "#5E5A54"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            if idx % 7 == 0:
                c.rect("ground_surface", x_cur + 1.0, ry + 10.6, w - 2.0, 1.4, "#547642", a=0.68)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#F2EFE8", a=0.18)
            x_cur += w
            idx += 1
    for i in range(560):
        hx = ((i * 2654435761) >> 14) & 0xFFFF
        hy = (((i + 59) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 3 + (hy % 82), 1.6, 1.0, "#F2EFE8" if i % 2 else "#2A2824", a=0.20)


def build_bali() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "id/bali",
        "Bali",
        "Mount Agung · Pura Ulun Danu · Candi Bentar · Lake Bratan",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_agung_and_temple(c)
    _draw_gate_palms_and_courtyard(c)
    return c.to_scene_dict()
