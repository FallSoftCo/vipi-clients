"""#158 Kenya · Nairobi — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x KICC Lotus Tower, Jacarandas & Matatu Avenue (shard-04):
  - Electric East African highland dusk sky (deep indigo -> orchid-magenta ->
    warm golden-apricot horizon haze), layered cumulus, crescent moon & stars
  - Hero landmark: Unmistakable fluted cylindrical KICC (Kenyatta International
    Convention Centre!) terracotta tower crowned with flared concrete lotus
    amphitheatre rim & glowing rooftop helipad spire!
  - Vibrant Nairobi CBD glass skyline (Times Tower & Britam Tower diagonal prism
    homage!) rising above lush violet-blooming JACARANDA tree canopies lining
    Kenyatta Avenue!
  - Foreground storytelling: Colorful painted Kenyan MATATU minibus (teal, amber
    & crimson geometric stripes, roof rack, headlights!), terracotta-brick
    Kenyan coffeehouse & bookshop cafés, red-earth basalt street curbs & warm
    golden-hour sandstone pavers!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _jacaranda_tree(c: PlaceSceneCanvas, x: float, base_y: float, r: float) -> None:
    """Lush violet-lavender blooming Jacaranda mimosifolia flanking Kenyatta Ave."""
    ty = base_y - 36
    c.path("near_street", f"M{x - 3.2},{base_y}Q{x - 2.0},{base_y - 18},{x - 1.6},{ty}L{x + 1.6},{ty}Q{x + 2.0},{base_y - 18},{x + 3.2},{base_y}Z", "#523B30")
    c.path("near_street", f"M{x - 1},{ty + 4}Q{x - 10},{ty - 4},{x - 18},{ty - 10}L{x - 16},{ty - 12}Q{x - 8},{ty - 6},{x + 1},{ty + 2}Z", "#443026")
    c.path("near_street", f"M{x + 1},{ty + 4}Q{x + 10},{ty - 4},{x + 18},{ty - 10}L{x + 16},{ty - 12}Q{x + 8},{ty - 6},{x - 1},{ty + 2}Z", "#443026")
    for ox, oy, rx, ry, col in [
        (-16, -12, 13, 9, "#6E589E"), (15, -13, 13, 9, "#624C92"),
        (0, -21, 16, 11, "#8A72BA"), (-8, -19, 12, 9, "#A08AD0"),
        (9, -18, 11, 8, "#B49CE0"), (0, -10, 14, 7, "#503D7A"),
    ]:
        c.ellipse("near_street", x + ox, ty + oy, rx, ry, col, a=0.92)
    # Scattered fallen lavender jacaranda petals beneath trunk
    for pi in range(10):
        px = x - 22 + ((pi * 17) % 44)
        c.ellipse("ground_surface", px, base_y + 3 + (pi % 3) * 2.0, 2.2, 1.0, "#B49CE0", a=0.58)


def _draw_sky_and_nairobi_skyline(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E224A", "#F6A468", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#A65678", "#FFE6B4", 0.0, 0.46))
    c.ellipse("sky_haze", 480, 130, 290, 114, grad=rad_grad(480, 130, 290, "#FFF6DA", "#DE7658", 0.52, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C8", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#644472", "#C67288", "#FFE2B2", a=0.40, seed=51)
    c.cumulus_bank(678, 38, 166, 14, "#563C6A", "#B8667E", "#FCD6A4", a=0.40, seed=71)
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
        sy = 5 + ((i * 33 + (i // 3) * 19 + (i % 5) * 6) % 54)
        r = 1.35 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant Nairobi Ngong Hills violet silhouette ridge
    c.path("far_horizon", "M0,192Q190,156,360,168Q520,148,680,164Q830,150,960,178L960,234L0,234Z", "#6E526E", a=0.58)
    # Modern Upper Hill & CBD glass towers (including Britam diagonal prism homage!)
    for tx_s, tw_s, th_s in [
        (220, 24, 72), (248, 20, 96), (272, 26, 68), (302, 22, 86), (328, 24, 108),
        (566, 22, 92), (592, 26, 114), (622, 20, 82), (646, 26, 98), (676, 22, 74),
        (702, 24, 64),
    ]:
        c.rect("far_horizon", tx_s, 232 - th_s, tw_s, th_s, grad=lin_grad(tx_s, 232 - th_s, tx_s + tw_s, 232 - th_s, "#526E8C", "#2A3E56"))
        c.rect("far_horizon", tx_s, 232 - th_s, 3.0, th_s, "#88AAC8", a=0.42)
        for wy_s in range(232 - th_s + 8, 222, 10):
            c.rect("far_horizon", tx_s + 2.5, wy_s, tw_s - 5.0, 2.0, "#1C2E42", a=0.48)
            for wx_s in range(tx_s + 3, tx_s + tw_s - 4, 5):
                if (wx_s + wy_s) % 3 == 0:
                    c.rect("lit_night", wx_s, wy_s, 2.8, 3.6, "#FFE6A8", a=0.72)
    # Iconic tapered Britam Tower prism silhouette on right skyline
    c.poly("far_horizon", [(592, 118), (605, 86), (618, 118)], "#5C7EA0")
    c.rect("far_horizon", 604.2, 72, 1.6, 14, "#E6EEF6")
    c.ellipse("lit_night", 605, 72, 1.8, 1.8, "#FF6E5C")

    # HERO LANDMARK: Fluted cylindrical terracotta KICC tower + flared lotus rim (cx=462!)
    kx = 462.0
    c.rect("mid_landmark", kx - 24, 68, 48, 164, grad=lin_grad(kx - 24, 68, kx + 24, 68, "#E2B28A", "#9E6E52"))
    # Vertical architectural brutalist concrete sun-fins across cylinder!
    for fi in range(7):
        fx_k = kx - 21 + fi * 6.8
        c.rect("mid_landmark", fx_k, 70, 2.2, 162, "#F4D4B4" if fi < 3 else "#6E4836", a=0.58)
        if fi < 6:
            for wy_k in range(76, 198, 11):
                c.rect("mid_landmark", fx_k + 2.6, wy_k, 3.6, 5.2, "#2A323C")
                if (fi + wy_k) % 3 != 0:
                    c.rect("lit_night", fx_k + 3.0, wy_k + 0.6, 2.8, 4.0, "#FFE29C", a=0.78)
    # Flared concrete crown & iconic lotus-ribbed KICC helipad platform!
    c.poly("mid_landmark", [(kx - 25, 72), (kx - 36, 58), (kx + 36, 58), (kx + 25, 72)], grad=lin_grad(kx - 36, 58, kx + 36, 72, "#F2E2CC", "#B29A7C"))
    c.rect("mid_landmark", kx - 34, 53, 68, 5.2, "#324250", rx=1.2)
    for wci in range(8):
        c.rect("lit_night", kx - 30 + wci * 8.0, 54.4, 5.2, 2.6, "#FFE6A2", a=0.88)
    c.rect("mid_landmark", kx - 18, 48, 36, 5.2, "#E6D2B8")
    c.rect("mid_landmark", kx - 1.0, 32, 2.0, 16.5, "#F2EAE0")
    c.ellipse("lit_night", kx, 32, 2.4, 2.4, "#FF6E5C")
    c.glow_halo(kx, 32, 12, "#FF8A72", "#DE4232", 0.44)
    # Sculpted curved KICC amphitheatre lotus cone sitting at tower foot!
    c.path("mid_landmark", f"M{kx + 24},232Q{kx + 38},188,{kx + 56},178Q{kx + 74},188,{kx + 88},232Z", grad=lin_grad(kx + 24, 178, kx + 88, 232, "#E6B68E", "#9C6E52"))
    for rib in (-18, -6, 6, 18):
        c.path("mid_landmark", f"M{kx + 56 + rib},232Q{kx + 56 + rib * 0.7},{194},{kx + 56},{178}L{kx + 57.6},{178}Q{kx + 56 + rib * 0.7 + 1.8},{194},{kx + 56 + rib + 2.0},232Z", "#6E4632", a=0.42)


def _nairobi_corner_building(c: PlaceSceneCanvas, x: float, w: float, top_y: float, hi: str, lo: str, awc: str, seed: int) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    c.cornice_dentils("mid_architecture", x - 2, top_y - 3.6, w + 4, 6.2, "#FAF4EA", "#FFFFFF", "#7A5E4E")
    for fi in range(44):
        c.rect("mid_architecture", x + 6 + ((fi * 29 + seed * 13) % max(8, int(w - 14))), top_y + 10 + ((fi * 17) % 112), 5.4, 1.6, "#FFF8EC" if fi % 2 else "#6A483E", a=0.28)
    cols = 3
    ww = 22.0
    gap = (w - cols * ww) / (cols + 1)
    for row_y in (top_y + 16, top_y + 56):
        if row_y + 30 > gy - 64:
            continue
        for ci in range(cols):
            wx = x + gap + ci * (ww + gap)
            c.rect("mid_architecture", wx - 1.8, row_y - 1.8, ww + 3.6, 29.6, "#FAF6EE", rx=1.4)
            c.rect("mid_architecture", wx, row_y, ww, 26, "#28323C")
            if (ci + seed + int(row_y)) % 4 != 0:
                c.rect("lit_night", wx + 1.2, row_y + 1.2, ww - 2.4, 23.6, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + ww * 0.5 - 0.6, row_y, 1.2, 26, "#FAF6EE")
                    c.rect(ln, wx, row_y + 12.4, ww, 1.2, "#FAF6EE")
            c.rect("mid_architecture", wx - 3.4, row_y + 24, ww + 6.8, 2.2, "#262C32")
            for pk in range(5):
                c.rect("mid_architecture", wx - 2.4 + pk * 6.0, row_y + 18.8, 1.1, 5.2, "#262C32")
    c.scalloped_awning("mid_architecture", x + 4, gy - 60, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 47, w - 16, 47, "#2A201E")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 30, "#FFD888", a=0.84)


def _draw_matatu_and_avenue(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _nairobi_corner_building(c, 6, 186, 78, "#D47E62", "#9A523E", "#1E6650", 1)
    _nairobi_corner_building(c, 768, 186, 80, "#ECE0C6", "#B6A88A", "#C43E2C", 2)

    # Lush violet Jacarandas framing Kenyatta Avenue!
    _jacaranda_tree(c, 224, gy - 2, 1.0)
    _jacaranda_tree(c, 738, gy - 2, 1.0)

    # Iconic vibrant Kenyan MATATU minibus (teal/saffron/crimson art livery!)
    mx = 408.0
    c.rect("near_street", mx - 54, gy - 34, 108, 28, "#1A5E6A", rx=4.2)
    # Bold Matatu geometric yellow, crimson & turquoise diagonal livery stripes!
    c.poly("near_street", [(mx - 54, gy - 14), (mx - 16, gy - 14), (mx - 4, gy - 30), (mx - 34, gy - 30)], "#F2BE32")
    c.poly("near_street", [(mx - 18, gy - 14), (mx + 14, gy - 14), (mx + 26, gy - 30), (mx - 6, gy - 30)], "#CE3E3A")
    c.rect("near_street", mx - 54, gy - 13, 108, 3.0, "#F8F2E4")
    # Roof rack & luggage frame
    c.rect("near_street", mx - 40, gy - 37.5, 74, 2.2, "#242A2E")
    for rk in (-36, -12, 12, 30):
        c.rect("near_street", mx + rk, gy - 37.5, 2.0, 4.0, "#242A2E")
    # Glowing cabin passenger windows & headlamp beam
    for wi in range(5):
        c.rect("near_street", mx - 46 + wi * 18.0, gy - 30, 14.0, 11.0, "#222E38", rx=1.4)
        c.rect("lit_night", mx - 44.5 + wi * 18.0, gy - 28.5, 11.0, 8.0, "#FFE49E", a=0.88, rx=1.0)
    c.rect("near_street", mx + 44, gy - 30, 8.0, 11.0, "#222E38", rx=1.4)
    c.ellipse("near_street", mx + 52, gy - 11.5, 2.4, 2.4, "#FFF4C4")
    c.glow_halo(mx + 56, gy - 11.5, 18, "#FFE6A2", "#F2A838", 0.36)
    c.poly("lit_night", [(mx + 54, gy - 14), (mx + 114, gy - 4), (mx + 114, gy + 12), (mx + 54, gy - 8)], "#FFE6A2", a=0.14)
    # Matatu wheels & rims
    for wx in (mx - 34, mx + 34):
        c.ellipse("near_street", wx, gy - 6.0, 7.6, 7.6, "#1E2024")
        c.ellipse("near_street", wx, gy - 6.0, 3.6, 3.6, "#DAD6CC")

    # Kenyatta Ave warm streetlamp posts, terracotta coffeehouse planters & Nairobi avenue bunting
    for ptx in (198, 336, 622, 762):
        c.rect("near_street", ptx - 6.0, gy - 12, 12, 12, "#B85C3A", rx=2.0)
        c.rect("near_street", ptx - 7.0, gy - 14.2, 14, 2.8, "#CE704A", rx=1.0)
        c.ellipse("near_street", ptx - 2.2, gy - 17.6, 4.6, 3.8, "#3B6242")
        c.ellipse("near_street", ptx + 2.4, gy - 18.8, 4.2, 4.0, "#5C8454")
    # Hanging festoon café lanterns glowing beneath flanking awnings!
    for bx_f in (6, 768):
        for li, lcol in enumerate(["#F2BE32", "#E6503E", "#2A988E"]):
            lx_f = bx_f + 36 + li * 57
            c.rect("mid_architecture", lx_f - 0.5, gy - 48, 1.0, 6.0, "#2A201E")
            c.ellipse("mid_architecture", lx_f, gy - 39.5, 3.6, 4.4, lcol)
            c.ellipse("lit_night", lx_f, gy - 39.5, 2.4, 3.0, "#FFF4C4", a=0.86)
            c.glow_halo(lx_f, gy - 39.5, 10, "#FFE498", lcol, 0.28)
    for lx_a in (294, 656):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 68, "#243038")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.ellipse("lit_night", lx_a, gy + 10, 36, 14, grad=rad_grad(lx_a, gy + 10, 36, "#FFC26A", "#DE7632", 0.22, 0.0))

    # Warm red-earth basalt & sandstone Kenyatta Avenue promenade pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9A8476", "#5E4C44"))
    stone_cols = ["#AA9486", "#887266", "#B8A294", "#786458"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF8EC", a=0.20)
            x_cur += w
            idx += 1
    for i in range(560):
        hx = ((i * 2654435761) >> 14) & 0xFFFF
        hy = (((i + 97) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 3 + (hy % 82), 1.6, 1.0, "#FFF8EC" if i % 2 else "#42322A", a=0.20)


def build_nairobi() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ke/nairobi_rift/nairobi",
        "Nairobi",
        "KICC Lotus Tower · Britam Skyline · Jacarandas · Colorful Matatu",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_nairobi_skyline(c)
    _draw_matatu_and_avenue(c)
    return c.to_scene_dict()
