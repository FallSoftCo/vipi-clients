"""#014 Vancouver, Canada — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Pacific Northwest coastal editorial craft:
  - Luminous salmon-peach sunset fading into misty steel-blue twilight, soft coastal cloud
    banks & soaring sea gulls
  - Far North Shore Mountains featuring the unmistakable snow-dusted twin granite peaks of
    THE LIONS + lush dark Douglas-fir forest line & drifting Pacific valley fog
  - Shimmering Coal Harbour / Burrard Inlet waters w/ broken vertical reflections, sailboats,
    and an iconic white-and-teal Harbour Air FLOATPLANE gliding onto the water!
  - Star landmarks:
    * CANADA PLACE (five gleaming sculpted white Teflon sails jutting over Coal Harbour!)
    * Slender sea-glass green Vancouver condo towers w/ lit twilight suites + unmistakable
      HARBOUR CENTRE UFO rotating observation deck tower!
  - Stanley Park / Coal Harbour Seawall promenade (ZERO uniform brick grid!): concrete deck,
    red painted bike lane w/ arrows, sleek dark-steel railing, weathered timber pier pilings
    over water, tall layered Pacific cedar & Douglas-fir conifers framing both edges, and
    warm bollard pathway lights!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _douglas_fir(c: PlaceSceneCanvas, bx: float, by: float, h: float, w: float, seed: int) -> None:
    """Layered asymmetrical Pacific Northwest Douglas fir / western red cedar."""
    c.ellipse("ground_surface", bx + 4, by + 2, w * 0.65, 4.2, "#243238", a=0.22)
    c.rect("near_street", bx - 2.6, by - h * 0.34, 5.2, h * 0.36, "#4A342A")
    tiers = 8
    for i in range(tiers):
        t = i / (tiers - 1)
        ty = by - h * (0.24 + t * 0.74)
        hw = (1.0 - t * 0.72) * w + ((i * 5 + seed * 3) % 4)
        skew = ((i + seed) % 3 - 1) * 2.0
        col = ["#1E3D36", "#274E42", "#346250", "#467860"][min(3, i // 2)]
        c.path(
            "near_street",
            f"M{_r(bx)},{_r(ty - 14)}L{_r(bx + hw + skew)},{_r(ty + 6)}"
            f"Q{_r(bx + hw * 0.4)},{_r(ty + 3)},{_r(bx)},{_r(ty + 7)}"
            f"Q{_r(bx - hw * 0.4)},{_r(ty + 3)},{_r(bx - hw + skew)},{_r(ty + 6)}Z",
            fill=col,
        )
        c.path("near_street", f"M{_r(bx)},{_r(ty - 14)}L{_r(bx - hw + skew)},{_r(ty + 6)}L{_r(bx - hw * 0.2)},{_r(ty + 2)}Z", fill=mix(col, "#FFE4C0", 0.22), a=0.45)


def _floatplane(c: PlaceSceneCanvas, cx: float, wy: float) -> None:
    """Iconic white-and-teal Vancouver Harbour Air floatplane taxiing on Coal Harbour!"""
    # Twin pontoons & water spray wake
    c.rect("mid_water", cx - 14, wy + 2.5, 28, 3.0, "#46525E", rx=1.4)
    c.beam("mid_water", cx - 6, wy + 2.5, cx - 4, wy - 3.5, 1.2, "#38424C")
    c.beam("mid_water", cx + 6, wy + 2.5, cx + 4, wy - 3.5, 1.2, "#38424C")
    # Fuselage, tail fin & high wing
    c.path("mid_water", f"M{_r(cx - 20)},{_r(wy - 4)}L{_r(cx + 18)},{_r(wy - 5)}Q{_r(cx + 24)},{_r(wy - 4)},{_r(cx + 22)},{_r(wy - 1)}L{_r(cx - 18)},{_r(wy - 1)}Z", fill="#FAF4EC")
    c.rect("mid_water", cx - 10, wy - 3.6, 26, 1.8, "#2C7E82")  # teal stripe
    c.poly("mid_water", [(cx - 20, wy - 4), (cx - 24, wy - 14), (cx - 18, wy - 14), (cx - 12, wy - 4)], "#E8B63E")
    c.rect("mid_water", cx - 4, wy - 9.2, 24, 2.2, "#FAF4EC", rx=0.8)  # high wing
    c.ellipse("mid_water", cx + 22.5, wy - 2.8, 1.4, 5.2, "#38424C", a=0.45)  # spinning prop blur
    c.wave_glint("mid_water", cx - 28, wy + 5.0, 26, 1.6, "#EAFBFF", 0.58)
    c.ellipse("lit_night", cx + 19, wy - 3.0, 1.8, 1.8, "#FFF4C4", a=0.95)


def _draw_sky_and_lions(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#F4AA92", "#FFE6BC", 0.0, 0.56))
    c.cirrus_streak(174, 24, 178, 4.2, "#FFE6D0", 0.30)
    c.cirrus_streak(636, 22, 168, 4.0, "#FCDED0", 0.28)
    c.cumulus_bank(166, 58, 220, 26, "#9E94B6", "#D2A0AA", "#FDE4C8", a=0.44, seed=4)
    c.cumulus_bank(776, 54, 224, 28, "#948AAE", "#C898A4", "#FCDEC4", a=0.42, seed=8)
    for gx, gy_b, gs in [(312, 56, 0.85), (334, 48, 0.72), (618, 52, 0.80)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}"
            f"Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}"
            f"Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}"
            f"Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z",
            fill="#48465E",
            a=0.52,
        )

    # ===== North Shore Mountains + Iconic Snow-Dusted Twin Peaks of THE LIONS! =====
    c.path(
        "far_horizon",
        f"M0,180L110,126L194,142L272,102L302,126L330,96L382,128L456,108L522,82L544,104L568,84L632,122L718,104L824,132L964,116L964,180Z",
        grad=lin_grad(480, 82, 480, 180, "#6A7C96", "#3E5266"),
    )
    # Sunlit/shadowed snow facets on The Lions twin peaks & surrounding ridges!
    for px, py, pw in [(272, 102, 26), (330, 96, 30), (522, 82, 24), (568, 84, 24), (718, 104, 34)]:
        c.poly("far_horizon", [(px - pw * 0.65, py + 22), (px, py), (px + pw * 0.55, py + 18), (px + 4, py + 14), (px - 6, py + 18)], "#FAF4F6", a=0.84)
        c.poly("far_horizon", [(px, py), (px + pw * 0.55, py + 18), (px + 4, py + 14)], "#C8D0E0", a=0.56)
    # Sunlit/shadowed ridge facets across North Shore Mountains for Monument Valley 3D volume!
    for f_pts in [
        [(272, 102), (302, 126), (296, 178), (242, 178)],
        [(330, 96), (382, 128), (380, 178), (332, 178)],
        [(522, 82), (544, 104), (552, 178), (518, 178)],
        [(568, 84), (632, 122), (628, 178), (566, 178)],
        [(718, 104), (824, 132), (812, 178), (714, 178)],
    ]:
        c.poly("far_horizon", f_pts, "#2D3E52", a=0.34)
    # Warm twinkling North Shore hillside house lights at Blue Hour
    for hx_n in range(60, 890, 44):
        c.ellipse("lit_night", hx_n, 162 + (hx_n % 9), 1.3, 1.1, "#FFE4A8", a=0.68)
    # Soft drifting Pacific valley fog separating North Shore forests from harbour!
    c.rect("far_horizon", 0, 152, PLACE_VB_W, 30, grad=lin_grad(0, 152, 0, 182, "#FCEEE4", "#FCEEE4", 0.0, 0.34))
    # Dark forested Stanley Park lower shoreline ridge
    c.path("far_horizon", "M0,180Q140,158,312,174Q560,162,964,174L964,180Z", fill="#2C4E46", a=0.88)

    # ===== Coal Harbour / Burrard Inlet shimmering waters =====
    c.rect("mid_water", 0, 176, PLACE_VB_W, gy - 172, grad=lin_grad(0, 176, 0, gy, "#3E8CA4", "#1A566E"))
    for wx, wy, wl, wa in [(184, 188, 42, 0.44), (344, 198, 56, 0.46), (522, 192, 48, 0.44), (702, 204, 58, 0.40), (412, 214, 62, 0.38)]:
        c.wave_glint("mid_water", wx, wy, wl, 1.4, "#DCF6FA", wa)


def _draw_skyline_and_canada_place(c: PlaceSceneCanvas) -> None:
    wl = 178.0
    # ===== Slender sea-glass Vancouver condo towers & HARBOUR CENTRE UFO saucer! =====
    towers = [
        (134, 24, 56, "#6EA2A8"), (160, 26, 76, "#5C8E9A"), (188, 24, 66, "#7BAEB4"),
        (214, 28, 92, "#4C7E8C"), (244, 26, 68, "#6A9EA6"),
        (686, 26, 72, "#5C8E9A"), (714, 28, 96, "#4A7C8A"), (744, 24, 64, "#74A6AE"),
        (770, 26, 82, "#548694"), (798, 26, 58, "#6EA2A8"),
    ]
    for idx, (tx, tw, th, col) in enumerate(towers):
        c.rect("mid_landmark", tx, wl - th, tw, th, grad=lin_grad(tx, wl - th, tx + tw, wl, mix(col, "#FFF0DE", 0.20), mix(col, "#223442", 0.30)))
        c.rect("mid_landmark", tx, wl - th, 2.2, th, mix(col, "#FFF4E4", 0.36), a=0.58)
        # Architectural stepped penthouse crowns & horizontal glass balcony bands
        if idx % 2 == 0:
            c.rect("mid_landmark", tx + 4, wl - th - 6, tw - 8, 6.0, mix(col, "#283846", 0.25))
            c.rect("mid_landmark", tx + 4, wl - th - 8, tw - 8, 2.0, "#8CC2C0", a=0.65)
        else:
            c.poly("mid_landmark", [(tx, wl - th), (tx + tw, wl - th - 8), (tx + tw, wl - th)], mix(col, "#FFF0DE", 0.24))
        for by_t in range(int(wl - th + 12), int(wl - 10), 14):
            c.rect("mid_landmark", tx, by_t, tw, 1.1, "#DCECEF", a=0.22)
        if th >= 90:
            c.glow_halo(tx + tw * 0.5, wl - th - 8, 7, "#FF8A7A", "#C84238", 0.72)
        for wy in range(int(wl - th + 6), int(wl - 10), 8):
            for wx in range(int(tx + 4), int(tx + tw - 5), 5):
                if (wx + wy) % 3 != 0:
                    c.rect("lit_night", wx, wy, 2.8, 3.6, "#FFE2A2", a=0.76)
        c.rect("mid_water", tx + 2, wl + 2, tw - 4, th * 0.24, col, a=0.22)

    # Iconic Harbour Centre Lookout saucer deck (x=284!)
    hcx = 284.0
    c.rect("mid_landmark", hcx - 12, wl - 86, 24, 86, "#5C7886")
    c.ellipse("mid_landmark", hcx, wl - 88, 20, 6.8, "#FAF6EE")
    c.rect("mid_landmark", hcx - 16, wl - 91, 32, 3.4, "#3B5260")
    c.rect("lit_night", hcx - 15, wl - 90.5, 30, 2.4, "#FFE8A8", a=0.92)
    c.rect("mid_landmark", hcx - 1.0, wl - 110, 2.0, 20, "#D8D4CC")
    c.glow_halo(hcx, wl - 88, 20, "#FFE6A8", "#508EB4", 0.44)

    # ===== STAR LANDMARK: CANADA PLACE 5 WHITE TEFLON SAILS (x=378..582!) =====
    cx0 = 382.0
    # Cruise-ship-style concrete pier podium
    c.rect("mid_landmark", cx0 - 10, wl - 14, 212, 14, grad=lin_grad(cx0 - 10, wl - 14, cx0 + 202, wl, "#E8E2D8", "#9CA4AE"))
    for pl in range(10):
        c.ellipse("lit_night", cx0 + 6 + pl * 19, wl - 6.5, 1.8, 1.8, "#FFE4A2", a=0.88)
    for si in range(5):
        sx = cx0 + 8 + si * 38.0
        # Sculpted double-sided peaked white Teflon sail tent
        c.path(
            "mid_landmark",
            f"M{_r(sx)},{_r(wl - 14)}Q{_r(sx + 10)},{_r(wl - 34)},{_r(sx + 18)},{_r(wl - 52)}"
            f"Q{_r(sx + 26)},{_r(wl - 34)},{_r(sx + 36)},{_r(wl - 14)}Z",
            grad=lin_grad(sx, wl - 52, sx + 36, wl - 14, "#FCF8F4", "#C8CED8"),
        )
        c.path("mid_landmark", f"M{_r(sx + 18)},{_r(wl - 52)}Q{_r(sx + 26)},{_r(wl - 34)},{_r(sx + 36)},{_r(wl - 14)}L{_r(sx + 18)},{_r(wl - 14)}Z", fill="#B6C0CE", a=0.45)
        c.rect("mid_landmark", sx + 17.4, wl - 56, 1.2, 42, "#8A96A4", a=0.52)
        # Soft twilight blue-gold uplight kissing sails!
        c.poly("lit_night", [(sx + 4, wl - 15), (sx + 18, wl - 48), (sx + 32, wl - 15)], grad=lin_grad(sx + 18, wl - 15, sx + 18, wl - 48, "#FFE6A8", "#7CC8DC", 0.34, 0.14))
        # Upside-down rippled sail reflections on Coal Harbour
        c.poly("mid_water", [(sx + 4, wl + 2), (sx + 32, wl + 2), (sx + 18, wl + 24)], "#FAF4EC", a=0.28)
    c.wave_glint("lit_night", cx0 + 96, wl + 12, 134, 2.0, "#FFE0A4", 0.36)

    # ===== Harbour Air Floatplane taxiing + delicate white sailboat =====
    _floatplane(c, 622, wl + 22)
    c.poly("mid_water", [(328, wl + 18), (344, wl + 18), (341, wl + 21), (331, wl + 21)], "#364656")
    c.poly("mid_water", [(336, wl + 2), (344, wl + 17), (336, wl + 17)], "#FAF4EC")
    c.poly("mid_water", [(335, wl + 6), (329, wl + 17), (335, wl + 17)], "#E4ECEE")


def _draw_seawall_promenade_and_cedars(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Lower Coal Harbour water beneath seawall pier pilings
    c.rect("ground_surface", 0, gy + 32, PLACE_VB_W, 56, grad=lin_grad(0, gy + 32, 0, 320, "#2A7288", "#103A4E"))
    for i in range(16):
        c.wave_glint("ground_surface", 44 + ((i * 79) % 872), gy + 44 + (i % 4) * 10, 38, 1.5, "#DCF6FA", 0.40)
    # Visible barnacled timber pier pilings w/ diagonal cross-bracing & wet tide lines!
    piling_xs = list(range(52, 940, 92))
    for i, px in enumerate(piling_xs):
        if i < len(piling_xs) - 1 and i % 2 == 0:
            nx = piling_xs[i + 1]
            c.beam("ground_surface", px + 6, gy + 34, nx + 6, gy + 62, 3.2, "#3E2F26", a=0.72)
            c.beam("ground_surface", px + 6, gy + 62, nx + 6, gy + 34, 3.2, "#4E3C30", a=0.64)
        c.rect("ground_surface", px, gy + 28, 12, 60, grad=lin_grad(px, gy + 28, px + 12, gy + 88, "#6A503E", "#30241E"))
        c.rect("ground_surface", px, gy + 62, 12, 26, "#1E2D2C", a=0.62)
        c.wave_glint("ground_surface", px + 6, gy + 68, 26, 1.8, "#E6FAFC", 0.58)
    # Subtle deep ocean swell bands below pier
    for dy, col, al in [(46, "#174B60", 0.34), (70, "#50AAC0", 0.16)]:
        c.path("ground_surface", f"M0,{gy + dy}Q240,{gy + dy - 3},480,{gy + dy + 3}Q720,{gy + dy + 7},960,{gy + dy - 2}L960,{gy + dy + 9}L0,{gy + dy + 9}Z", fill=col, a=al)

    # 2. Stanley Park / Coal Harbour Seawall deck + red bike path lane (ZERO brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 32, grad=lin_grad(0, gy, 0, gy + 32, "#D2CBC0", "#9E9890"))
    c.rect("ground_surface", 0, gy + 16, PLACE_VB_W, 11.5, "#B2584E", a=0.78)  # iconic seawall red bike lane
    for ax_c in (152, 480, 808):
        c.poly("ground_surface", [(ax_c, gy + 19), (ax_c + 10, gy + 21.8), (ax_c, gy + 24.6), (ax_c + 3, gy + 21.8)], "#FAF4EC", a=0.72)
    c.rect("ground_surface", 0, gy + 29, PLACE_VB_W, 4.5, "#4C4848")

    # 3. Sleek coastal dark-steel & glass seawall railing
    c.rect("near_street", 0, gy - 20, PLACE_VB_W, 2.8, "#2C343C")
    for rx_r in range(18, 960, 48):
        c.rect("near_street", rx_r, gy - 20, 2.6, 21, "#3A444E")
        if rx_r < 920:
            c.rect("near_street", rx_r + 3, gy - 17, 44, 14, "#BCE0E8", a=0.18)

    # 4. Warm seawall bollard lights w/ water reflection shimmer!
    for lx in (164, 344, 524, 704, 864):
        c.rect("near_street", lx - 2.6, gy - 16, 5.2, 18, "#2E363E", rx=0.8)
        c.rect("near_street", lx - 2.2, gy - 14, 4.4, 4.2, "#FAF4DE")
        c.glow_halo(lx, gy - 12, 18, "#FFE8A8", "#E89638", 0.56)
        c.ellipse("lit_night", lx, gy - 12, 3.2, 3.2, "#FFF8DC", a=0.98)
        c.ellipse("lit_night", lx, gy + 8, 34, 7.5, grad=rad_grad(lx, gy + 8, 34, "#FFDC94", "#E88E38", 0.24, 0.0))
        c.wave_glint("lit_night", lx, gy + 48 + (lx % 3) * 6, 28, 1.8, "#FFE09A", 0.42)

    # Weathered cedar seawall benches facing Coal Harbour
    for bx_s in (278, 668):
        c.rect("near_street", bx_s, gy - 14, 42, 3.0, "#9A724E", rx=0.6)
        c.rect("near_street", bx_s - 2, gy - 9, 46, 2.8, "#B48A62", rx=0.6)
        c.rect("near_street", bx_s + 2, gy - 13, 2.4, 13, "#2A2E36")
        c.rect("near_street", bx_s + 37, gy - 13, 2.4, 13, "#2A2E36")
    # 5. Tall Pacific Northwest western red cedars & Douglas firs framing Coal Harbour!
    _douglas_fir(c, 22, gy + 2, 148, 34, 2)
    _douglas_fir(c, 74, gy + 2, 128, 28, 5)
    _douglas_fir(c, 938, gy + 2, 152, 34, 7)
    _douglas_fir(c, 888, gy + 2, 126, 28, 3)


def build_vancouver() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/vancouver",
        name="Vancouver",
        subtitle="Coal Harbour · The Lions Peaks, Canada Place Sails, Harbour Centre, Floatplane & Seawall",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_lions(c)
    _draw_skyline_and_canada_place(c)
    _draw_seawall_promenade_and_cedars(c)
    return c.to_scene_dict()
