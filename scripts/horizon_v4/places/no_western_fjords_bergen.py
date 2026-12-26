"""#140 Norway · Western Fjords · Bergen — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Bryggen Hanseatic Wharf & Mount Fløyen (shard-04):
  - Luminous sub-arctic amber-lavender & slate-blue twilight sky, drifting
    coastal cumulus, crescent moon & 36 stars
  - Lush emerald Mount Fløyen hillside rising behind Bergen dotted with warm
    glowing wooden hillside cottages & Fløibanen funicular track glint
  - World-famous row of tall, narrow, timber-clad HANSEATIC BRYGGEN WHARF
    GABLES in Nordic ochre, rust-red, cream-ivory, deep crimson & muted teal
    with steep pitched roofs, white-mullioned loft windows, timber hoists,
    vertical board siding & cozy covered wooden wharf arcade!
  - Mirror-calm Vågen harbour water reflecting the colorful Bryggen facades &
    amber harbor lamps, plus a classic wooden Norwegian fishing trawler!
  - Foreground: Weathered silver-driftwood harbour quay with paired iron nails,
    coiled-rope bollards, stacked wooden fish/lobster crates & warm lanterns
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _nordic_spruce(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float) -> None:
    c.rect(layer, x - 1.4, base_y - 8, 2.8, 8, "#4A3628")
    for ti in range(4):
        frac = ti / 4.0
        ty = base_y - 8 - frac * (h - 12)
        tw = w * (1.0 - frac * 0.68)
        th = (h / 4.0) * 1.45
        c.path(
            layer,
            f"M{_r(x)},{_r(ty - th)}Q{_r(x - tw * 0.6)},{_r(ty - th * 0.3)},{_r(x - tw)},{_r(ty)}"
            f"Q{_r(x)},{_r(ty - th * 0.14)},{_r(x + tw)},{_r(ty)}"
            f"Q{_r(x + tw * 0.6)},{_r(ty - th * 0.3)},{_r(x)},{_r(ty - th)}Z",
            "#1E3E36" if ti % 2 == 0 else "#284E42",
        )


def _draw_sky_and_floyen(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#162846", "#F0AA82", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        52,
        PLACE_VB_W,
        144,
        grad=lin_grad(0, 52, 0, 196, "#586E8C", "#FCE2BA", 0.0, 0.36),
    )
    c.ellipse(
        "sky_haze",
        480,
        128,
        262,
        106,
        grad=rad_grad(480, 128, 262, "#FFF4DA", "#DC8866", 0.46, 0.0),
    )
    c.cirrus_streak(186, 22, 188, 3.0, "#FFEAD2", 0.26)
    c.cirrus_streak(738, 18, 186, 3.0, "#E8D0E4", 0.24)
    c.cumulus_bank(304, 42, 152, 13, "#565A7E", "#C8888E", "#FFE4BA", a=0.38, seed=67)
    c.cumulus_bank(678, 38, 166, 14, "#4C5076", "#BC7E86", "#FCD8B2", a=0.38, seed=83)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(36):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Lush sweeping MOUNT FLØYEN rising directly behind Bergen's colorful wharf!
    c.path(
        "far_horizon",
        "M0,180Q180,68,370,84Q560,44,770,76Q890,56,960,92L960,180Z",
        grad=lin_grad(0, 44, 0, 180, "#3D5858", "#263C40"),
    )
    # Soft sunlit flank highlight & Fløibanen funicular cable line glinting on hillside!
    c.path("far_horizon", "M380,82Q560,46,720,76L680,108Q540,72,380,98Z", "#56746A", a=0.45)
    c.poly("far_horizon", [(618, 60), (622, 60), (664, 128), (660, 128)], "#DCE6E8", a=0.35)
    # Warm glowing Fløibanen summit station + tiny wooden hillside houses!
    c.rect("far_horizon", 608, 52, 24, 10, "#FAF4EA")
    c.poly("far_horizon", [(606, 52), (620, 44), (634, 52)], "#A84434")
    c.ellipse("lit_night", 616, 57, 1.4, 1.2, "#FFE49C", a=0.90)
    c.ellipse("lit_night", 624, 57, 1.4, 1.2, "#FFE49C", a=0.90)
    for hx_f, hy_f in [
        (168, 92), (194, 86), (222, 94), (254, 82), (288, 90),
        (434, 78), (468, 72), (506, 68), (542, 74), (694, 82), (728, 86), (762, 78),
    ]:
        c.rect("far_horizon", hx_f, hy_f, 11, 7.0, "#EAE0CE" if hx_f % 2 == 0 else "#C46248", a=0.72)
        c.ellipse("lit_night", hx_f + 5.5, hy_f + 3.5, 1.2, 1.1, "#FFE49C", a=0.82)
    for tx_f, by_f, h_f in [(142, 112, 22), (326, 98, 20), (402, 94, 24), (796, 92, 22), (836, 96, 20)]:
        _nordic_spruce(c, "far_horizon", tx_f, by_f, h_f, 5.2)

    # Shimmering VÅGEN HARBOUR water reflecting colorful Hanseatic Bryggen gables!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 54, grad=lin_grad(0, 178, 0, 232, "#1D4A5E", "#0F2634"))
    ref_cols = ["#9C2F28", "#C89038", "#E6DCC8", "#A85234", "#2E5E62", "#C43C30", "#D6AA44"]
    for ri in range(12):
        c.rect("mid_water", 136 + ri * 58, 184, 52, 34, ref_cols[ri % len(ref_cols)], a=0.22)
    for gi in range(106):
        gx_w = 16 + ((gi * 53 + (gi // 7) * 19) % 928)
        gy_w = 182 + ((gi * 7) % 44)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#D8E8EE" if gi % 2 else "#FFE09E", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFD47E", a=0.32)


def _bryggen_gable(
    c: PlaceSceneCanvas,
    layer: str,
    x: float,
    w: float,
    top_y: float,
    bot_y: float,
    hi: str,
    lo: str,
    roof: str,
    seed: int,
) -> None:
    cx = x + w * 0.5
    c.rect(layer, x, top_y, w, bot_y - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    # Authentic vertical Nordic timber cladding slats!
    for vx in range(int(x + 4), int(x + w - 2), 6):
        c.rect(layer, vx, top_y + 2, 1.1, bot_y - top_y - 4, "#FFFFFF" if (vx + seed) % 2 else "#1A1210", a=0.14)
    # Steep Hanseatic pitched gable triangle + crisp white fascia bargeboards!
    peak_y = top_y - 36 - (seed % 3) * 6
    c.poly(layer, [(x - 2, top_y), (cx, peak_y), (x + w + 2, top_y)], hi)
    c.poly(
        layer,
        [(x - 3.5, top_y), (cx, peak_y - 2.5), (x + w + 3.5, top_y), (x + w + 3.5, top_y + 3.2), (cx, peak_y + 1.4), (x - 3.5, top_y + 3.2)],
        "#FAF6EE",
    )
    c.rect(layer, x - 3, top_y - 1.5, w + 6, 3.0, roof, a=0.65)
    # Classic wooden warehouse hoist pulley beam jutting below peak!
    c.rect(layer, cx - 2.0, peak_y + 12, 4.0, 4.0, "#FAF6EE")
    c.rect(layer, cx - 0.8, peak_y + 16, 1.6, 5.0, "#2A2422")
    # Small divided-light loft window in gable + white-mullioned facade windows
    c.rect(layer, cx - 7, peak_y + 23, 14, 11, "#FAF6EE")
    c.rect(layer, cx - 5.5, peak_y + 24.5, 11, 8.0, "#24303C")
    if seed % 2 == 0:
        c.rect("lit_night", cx - 4.8, peak_y + 25.2, 9.6, 6.6, "#FFE29C", a=0.82)
    cols = 2 if w >= 52 else 1
    win_w = 13.0 if cols == 2 else 16.0
    for row_y in range(int(top_y + 12), int(bot_y - 38), 26):
        for ci in range(cols):
            wx = (x + 10 + ci * (w - 20 - win_w)) if cols == 2 else (cx - win_w * 0.5)
            c.rect(layer, wx - 1.6, row_y - 1.6, win_w + 3.2, 20.2, "#FAF6EE")
            c.rect(layer, wx, row_y, win_w, 17.0, "#24303C")
            if (ci + seed + row_y) % 4 != 0:
                c.rect("lit_night", wx + 0.8, row_y + 0.8, win_w - 1.6, 15.4, "#FFE29C", a=0.80)
                c.rect("lit_night", wx + win_w * 0.5 - 0.5, row_y, 1.0, 17.0, "#FAF6EE", a=0.86)
                c.rect("lit_night", wx, row_y + 8.0, win_w, 1.0, "#FAF6EE", a=0.86)
            c.rect(layer, wx + win_w * 0.5 - 0.5, row_y, 1.0, 17.0, "#FAF6EE")
            c.rect(layer, wx, row_y + 8.0, win_w, 1.0, "#FAF6EE")
    # Cozy timber-framed ground-level harbourfront arcade doorway
    c.rect(layer, x + 6, bot_y - 30, w - 12, 30, "#2E221E")
    c.rect("lit_night", x + 12, bot_y - 24, w - 24, 18, "#FFD888", a=0.78)
    c.rect(layer, x + 4, bot_y - 32, w - 8, 3.0, "#FAF6EE")


def _draw_bryggen_and_harbour(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # WORLD-FAMOUS ROW OF HANSEATIC BRYGGEN WHARF GABLES (x=126..834)!
    gables = [
        (126, 62, 108, "#A8362C", "#78221C", "#3A3E44", 1),
        (190, 56, 114, "#D69E3E", "#9E7026", "#6A3628", 2),
        (248, 60, 104, "#EAE2D2", "#BEB29E", "#8A3C2C", 3),
        (310, 54, 112, "#B85234", "#823622", "#3A4248", 4),
        (366, 62, 106, "#C83E30", "#8E2820", "#5C3226", 5),
        (430, 58, 114, "#DFB248", "#A8802C", "#7C3828", 6),
        (490, 56, 108, "#2E5E62", "#1C3C40", "#4A3A30", 7),
        (548, 60, 104, "#EFE6D6", "#C4B8A2", "#903E2E", 8),
        (610, 56, 112, "#B63A2E", "#80261E", "#384046", 9),
        (668, 58, 106, "#D69A38", "#9E6E24", "#6E382A", 10),
        (728, 54, 114, "#BA5838", "#843A24", "#3E4246", 11),
        (784, 58, 108, "#E6DAC6", "#B8AA94", "#84382A", 12),
    ]
    for gx, gw, gtop, hi, lo, rf, sd in gables:
        _bryggen_gable(c, "mid_landmark", gx, gw, gtop, 186, hi, lo, rf, sd)

    # Flanking end wharf warehouses anchoring left & right frame margins!
    _bryggen_gable(c, "mid_architecture", 6, 114, 96, gy, "#A8362C", "#74221C", "#3A3E44", 15)
    _bryggen_gable(c, "mid_architecture", 844, 110, 98, gy, "#D69E3E", "#9C7024", "#7C3828", 16)

    # Classic wooden Norwegian FISHING TRAWLER moored in Vågen harbour behind quay!
    tx_b = 486.0
    c.rect("near_street", 122, 186, 718, 22, "#1A4458", a=0.88)
    for gi in range(36):
        c.rect("near_street", 132 + ((gi * 49) % 696), 189 + ((gi * 5) % 16), 14 + (gi % 3) * 5, 1.2, "#D8E8EE" if gi % 2 else "#FFE09E", a=0.34)
    c.poly("near_street", [(tx_b - 48, 198), (tx_b + 54, 198), (tx_b + 46, 208), (tx_b - 40, 208)], "#A8342A")
    c.rect("near_street", tx_b - 42, 195.5, 92, 3.0, "#FAF6EE")
    c.rect("near_street", tx_b - 18, 181, 30, 15, "#FAF6EE", rx=1.4)
    c.rect("near_street", tx_b - 14, 184, 22, 6.0, "#24303C")
    c.rect("lit_night", tx_b - 13, 184.8, 20, 4.4, "#FFE29C", a=0.88)
    # Trawler mast, cross-yard & warm glowing deck masthead lamp
    c.rect("near_street", tx_b + 18, 154, 2.6, 42, "#5E3C26")
    c.rect("near_street", tx_b + 8, 166, 22, 1.8, "#5E3C26")
    c.ellipse("lit_night", tx_b + 19.3, 153, 2.2, 2.2, "#FFF2C0")
    c.glow_halo(tx_b + 19.3, 153, 11, "#FFE498", "#E89242", 0.34)

    # Low timber-and-stone Vågen quay edge, bollards, lobster crates & harbour lamps!
    c.rect("near_street", 122, gy - 24, 718, 24, "#5E4636")
    c.rect("near_street", 120, gy - 27, 722, 3.8, "#8C725C")
    for lx_a in (208, 368, 592, 752):
        c.rect("near_street", lx_a - 2.0, gy - 72, 4.0, 48, "#2A2E34")
        c.rect("near_street", lx_a - 5.2, gy - 76, 10.4, 4.6, "#2A2E34")
        c.rect("lit_night", lx_a - 3.6, gy - 74.6, 7.2, 5.0, "#FFF2C0")
        c.glow_halo(lx_a, gy - 72, 22, "#FFE6A2", "#E89242", 0.38)
        c.poly("lit_night", [(lx_a - 5, gy - 69), (lx_a + 5, gy - 69), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)
    for bol_x in (276, 428, 648):
        c.rect("near_street", bol_x - 4.5, gy - 12, 9.0, 12, "#46423E", rx=1.8)
        c.rect("near_street", bol_x - 5.4, gy - 8.5, 10.8, 2.2, "#C4A676")
    # Stacked wooden fish/lobster crates & coiled dock line
    for cr_x, cr_y in [(296, gy - 12), (314, gy - 12), (305, gy - 23), (664, gy - 12), (682, gy - 12)]:
        c.rect("near_street", cr_x, cr_y, 16, 11.5, "#B88A58")
        c.rect("near_street", cr_x, cr_y + 3.8, 16, 1.2, "#7C5630")
        c.rect("near_street", cr_x, cr_y + 7.8, 16, 1.2, "#7C5630")

    # Weathered silver-driftwood Bryggen wharf boardwalk planks with paired iron nails!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#7E7872", "#4E4842"))
    plank_cols = ["#8C847C", "#706862", "#9A9288", "#645C56"]
    for row in range(7):
        ry = gy + 1 + row * 12.5
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 11.2, plank_cols[row % len(plank_cols)], a=0.90)
        c.rect("ground_surface", 0, ry + 1.0, PLACE_VB_W, 1.3, "#F2ECE4", a=0.18)
        for ji in range(14):
            jx = ((ji * 79 + row * 43) % 940) + 10
            c.rect("ground_surface", jx, ry, 1.4, 11.2, "#36302C", a=0.52)
            c.ellipse("ground_surface", jx - 3.6, ry + 3.2, 0.9, 0.9, "#2E2A26", a=0.70)
            c.ellipse("ground_surface", jx - 3.6, ry + 8.0, 0.9, 0.9, "#2E2A26", a=0.70)
    for i in range(420):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 4.2, 0.9, "#F6EFE6" if i % 2 else "#38322E", a=0.18)


def build_bergen() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "no/western_fjords/bergen",
        "Bergen",
        "Bryggen Wharf Gables · Mount Fløyen · Vågen Harbour · Fishing Trawler",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_floyen(c)
    _draw_bryggen_and_harbour(c)
    return c.to_scene_dict()
