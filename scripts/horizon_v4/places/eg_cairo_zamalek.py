"""#154 Egypt · Cairo · Zamalek — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Gezira Island, Cairo Tower & Nile Houseboats (shard-04):
  - Luminous Egyptian golden-rose twilight sky, cumulus banks, swifts, crescent moon & stars
  - Hero landmark: Soaring slender lotus-lattice CAIRO TOWER (Borg al-Qahira!) rising
    above leafy Gezira Island gardens with diamond concrete lattice pattern, flared
    revolving crown restaurant & glowing aviation beacon!
  - Charming Belle Époque salmon-pink, pistachio & cream Zamalek embassy villas with
    wrought-iron balconies, arched shutters, sunlit terracotta mansards & cornice dentils
  - Shimmering Nile River lined with moored white wooden Zamalek houseboats (dahabiyas),
    graceful lateen felucca sail, crimson-blooming Royal Poinciana & towering royal palms
  - Leafy iron Corniche balustrade, brass globe lamps, terracotta pots & limestone pavers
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
        c.rect(layer, x + lean * (fi / 6.0) - 2.4, base_y - (fi + 1) * (h / 7.0), 4.8, 1.3, "#4A3424", a=0.52)
    for dx, dy, cx_off, cy_off, col in [
        (-28, 10, -16, -12, "#2D5A3E"), (-22, -12, -12, -20, "#447850"),
        (-4, -22, -2, -26, "#5C8E58"), (18, -16, 12, -22, "#447850"),
        (28, 8, 16, -12, "#2B563C"), (16, 18, 12, -2, "#1E422E"),
        (-16, 18, -10, -2, "#1E422E"),
    ]:
        c.path(layer, f"M{tx},{ty}Q{tx + cx_off},{ty + cy_off},{tx + dx},{ty + dy}Q{tx + cx_off * 0.6},{ty + cy_off * 0.3},{tx},{ty + 2.0}Z", col)


def _poinciana_tree(c: PlaceSceneCanvas, x: float, base_y: float, r: float) -> None:
    """Sculpted umbrella-crowned crimson-scarlet Royal Poinciana (*Delonix regia*)."""
    ty = base_y - 38
    c.path("near_street", f"M{x - 3.6},{base_y}Q{x - 2.2},{base_y - 20},{x - 1.8},{ty}L{x + 1.8},{ty}Q{x + 2.2},{base_y - 20},{x + 3.6},{base_y}Z", "#5B3E2B")
    # Forked sweeping canopy limbs
    c.path("near_street", f"M{x - 1},{ty + 6}Q{x - 12},{ty - 2},{x - 22},{ty - 8}L{x - 20},{ty - 10}Q{x - 10},{ty - 4},{x + 1},{ty + 3}Z", "#4A3122")
    c.path("near_street", f"M{x + 1},{ty + 6}Q{x + 12},{ty - 2},{x + 22},{ty - 8}L{x + 20},{ty - 10}Q{x + 10},{ty - 4},{x - 1},{ty + 3}Z", "#4A3122")
    # Layered wide feathery flat-top foliage lobes
    c.path("near_street", f"M{x - r * 1.45},{ty - 6}Q{x - r * 1.1},{ty - 21},{x - r * 0.25},{ty - 22}Q{x + r * 0.5},{ty - 24},{x + r * 1.15},{ty - 16}Q{x + r * 1.55},{ty - 9},{x + r * 1.25},{ty - 4}Q{x},{ty - 2},{x - r * 1.45},{ty - 6}Z", "#264B34")
    c.path("near_street", f"M{x - r * 1.18},{ty - 8}Q{x - r * 0.6},{ty - 22},{x + r * 0.15},{ty - 21}Q{x + r * 0.78},{ty - 22},{x + r * 1.1},{ty - 11}Q{x},{ty - 6},{x - r * 1.18},{ty - 8}Z", "#3E7044", a=0.88)
    # Organic flame-red scarlet Poinciana blossom drifts along sunlit upper crown
    for bx_o, by_o, bw_o, col in [
        (-19, -15, 7.6, "#C8382C"), (-10, -21, 9.2, "#E45236"), (2, -23, 10.0, "#F06E3C"),
        (13, -19, 8.8, "#DC4432"), (22, -13, 6.8, "#C43628"), (-4, -15, 7.2, "#EA5A3A"),
    ]:
        c.path("near_street", f"M{x + bx_o - bw_o},{ty + by_o + 2.4}Q{x + bx_o},{ty + by_o - 3.6},{x + bx_o + bw_o},{ty + by_o + 2.4}Q{x + bx_o},{ty + by_o + 4.8},{x + bx_o - bw_o},{ty + by_o + 2.4}Z", col, a=0.92)


def _draw_sky_and_cairo_tower(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E2650", "#F8A668", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#BE606A", "#FFE8B8", 0.0, 0.46))
    c.ellipse("sky_haze", 480, 128, 290, 114, grad=rad_grad(480, 128, 290, "#FFF6DA", "#E67C4E", 0.52, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C4", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#6A4870", "#D0767E", "#FFE4AE", a=0.40, seed=55)
    c.cumulus_bank(678, 38, 166, 14, "#5A3E68", "#C26A76", "#FCD6A4", a=0.40, seed=75)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(38):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Distant Cairo corniche skyline & lush Gezira Island greenery bank
    for tx_s, tw_s, th_s in [
        (232, 26, 48), (262, 20, 62), (286, 28, 44), (318, 22, 56),
        (618, 24, 54), (646, 28, 66), (678, 22, 46), (704, 26, 52),
    ]:
        c.rect("far_horizon", tx_s, 180 - th_s, tw_s, th_s, grad=lin_grad(tx_s, 180 - th_s, tx_s + tw_s, 180 - th_s, "#B48E82", "#7E6464"))
        for wy_s in range(180 - th_s + 8, 174, 10):
            for wx_s in range(tx_s + 4, tx_s + tw_s - 4, 6):
                if (wx_s + wy_s) % 3 == 0:
                    c.rect("lit_night", wx_s, wy_s, 2.8, 3.6, "#FFE6A8", a=0.70)
    # Lush dark-green Gezira Island garden embankment anchoring Cairo Tower
    c.path("far_horizon", "M198,180Q330,164,480,166Q630,162,762,180L762,186L198,186Z", "#315642")
    c.rect("far_horizon", 198, 179, 564, 5.2, "#D2C2A6")
    c.rect("far_horizon", 198, 178.2, 564, 1.3, "#FAF4E6", a=0.72)

    # HERO LANDMARK: Iconic lotus-lattice CAIRO TOWER (Borg al-Qahira, cx=480!)
    tx = 480.0
    c.poly("mid_landmark", [(tx - 20, 179), (tx - 13, 38), (tx + 13, 38), (tx + 20, 179)], grad=lin_grad(tx - 18, 38, tx + 18, 179, "#EFE2CA", "#AA9270"))
    # Iconic diagonal concrete diamond-lattice weave inspired by the lotus plant!
    for li in range(13):
        ly = 44 + li * 10.2
        half = 12.6 + (li / 13.0) * 6.4
        c.rect("mid_landmark", tx - half, ly, half * 2.0, 1.6, "#6E5840", a=0.52)
        for lx_d in (-half * 0.65, 0.0, half * 0.65):
            c.rect("mid_landmark", tx + lx_d - 2.2, ly + 2.6, 4.4, 5.6, "#3C322A", a=0.45)
            if (li + int(abs(lx_d))) % 3 == 0:
                c.rect("lit_night", tx + lx_d - 1.5, ly + 3.4, 3.0, 4.0, "#FFE49C", a=0.62)
    # Flared iconic lotus-petal crown & rotating restaurant deck!
    c.poly("mid_landmark", [(tx - 14, 42), (tx - 24, 29), (tx + 24, 29), (tx + 14, 42)], grad=lin_grad(tx - 24, 29, tx + 24, 42, "#F6ECDA", "#B6A07E"))
    c.rect("mid_landmark", tx - 22, 23, 44, 6.2, "#324250", rx=1.4)
    for wci in range(6):
        c.rect("lit_night", tx - 18 + wci * 6.5, 24.4, 4.6, 3.4, "#FFE6A2", a=0.90)
    c.rect("mid_landmark", tx - 17, 19, 34, 4.2, "#E4D4B8")
    c.rect("mid_landmark", tx - 1.0, 4, 2.0, 15.5, "#F2EAE0")
    c.ellipse("lit_night", tx, 4.0, 2.4, 2.4, "#FF6E5C")
    c.glow_halo(tx, 4.0, 10, "#FF8A72", "#DE4232", 0.45)

    # Shimmering Nile River reflecting Cairo Tower & twilight sky
    c.rect("mid_water", 0, 184, PLACE_VB_W, 48, grad=lin_grad(0, 184, 0, 232, "#1F6278", "#0F3444"))
    c.poly("mid_water", [(tx - 12, 184), (tx + 12, 184), (tx + 20, 224), (tx - 20, 224)], "#E8C68E", a=0.18)
    for gi in range(118):
        gx_w = 18 + ((gi * 53 + (gi // 7) * 19) % 924)
        gy_w = 187 + ((gi * 7) % 42)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#CBEBF0" if gi % 2 else "#FFE2A2", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFB866", a=0.28)


def _belle_epoque_villa(c: PlaceSceneCanvas, x: float, w: float, top_y: float, hi: str, lo: str, awc: str, seed: int) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    c.cornice_dentils("mid_architecture", x - 2, top_y - 3.6, w + 4, 6.2, "#FAF4EA", "#FFFFFF", "#7E6454")
    # Slanted ochre/slate mansard trim cap
    c.poly("mid_architecture", [(x + 4, top_y - 3.6), (x + 12, top_y - 12), (x + w - 12, top_y - 12), (x + w - 4, top_y - 3.6)], "#5E4C4A")
    for fi in range(42):
        c.rect("mid_architecture", x + 6 + ((fi * 29 + seed * 13) % max(8, int(w - 14))), top_y + 10 + ((fi * 17) % 108), 5.0, 1.5, "#FFF8EC" if bi_mod(fi) else "#6A483E", a=0.26)
    cols = 3
    ww = 22.0
    gap = (w - cols * ww) / (cols + 1)
    for row_y in (top_y + 16, top_y + 56):
        if row_y + 30 > gy - 64:
            continue
        for ci in range(cols):
            wx = x + gap + ci * (ww + gap)
            c.rect("mid_architecture", wx - 1.8, row_y - 1.8, ww + 3.6, 29.6, "#FAF6EE", rx=1.8)
            c.rect("mid_architecture", wx, row_y, ww, 26, "#28323C", rx=1.2)
            if (ci + seed + int(row_y)) % 4 != 0:
                c.rect("lit_night", wx + 1.2, row_y + 1.2, ww - 2.4, 23.6, "#FFE29C", a=0.80, rx=1.0)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + ww * 0.5 - 0.6, row_y, 1.2, 26, "#FAF6EE")
                    c.rect(ln, wx, row_y + 12.4, ww, 1.2, "#FAF6EE")
            c.rect("mid_architecture", wx - 3.4, row_y + 24, ww + 6.8, 2.2, "#242A30")
            for pk in range(5):
                c.rect("mid_architecture", wx - 2.4 + pk * 6.0, row_y + 18.8, 1.1, 5.2, "#242A30")
    c.scalloped_awning("mid_architecture", x + 4, gy - 60, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 47, w - 16, 47, "#2A201E")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 30, "#FFD888", a=0.84)


def bi_mod(i: int) -> bool:
    return i % 2 == 0


def _draw_waterfront_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _belle_epoque_villa(c, 6, 186, 78, "#E8A69A", "#B4746C", "#1E5856", 1)
    _belle_epoque_villa(c, 768, 186, 80, "#F0E2C6", "#BAAB8E", "#9E362E", 2)

    # Moored white wooden Zamalek Nile houseboat (dahabiya) & gliding lateen felucca!
    hb_x = 312.0
    c.rect("near_street", hb_x - 42, 198, 84, 8, "#5A3822", rx=1.2)
    c.rect("near_street", hb_x - 36, 186, 72, 12.5, "#FAF4E8")
    c.rect("near_street", hb_x - 38, 184, 76, 2.4, "#2A5864")
    for wi in range(5):
        c.rect("near_street", hb_x - 29 + wi * 13.0, 189, 8.2, 6.2, "#2E3A44")
        c.rect("lit_night", hb_x - 28 + wi * 13.0, 190, 6.2, 4.2, "#FFE29C", a=0.84)
    # Graceful white lateen felucca sailing past right of Cairo Tower
    fx_b = 648.0
    c.poly("near_street", [(fx_b - 22, 200), (fx_b + 24, 200), (fx_b + 17, 205.5), (fx_b - 17, 205.5)], "#6E4226")
    c.path("near_street", f"M{fx_b - 8},199Q{fx_b + 2},168,{fx_b + 16},154Q{fx_b + 10},182,{fx_b + 14},199Z", "#FAF4E6")
    c.path("near_street", f"M{fx_b - 8},199Q{fx_b + 2},168,{fx_b + 16},154L{fx_b + 14},155Q{fx_b},168,{fx_b - 10},199Z", "#5E3C26")

    # Leafy royal palms & flowering crimson Poinciana trees framing Gezira promenade
    _palm_tree(c, "near_street", 216, gy - 8, 114, 14)
    _palm_tree(c, "near_street", 744, gy - 8, 112, -14)
    _poinciana_tree(c, 392, gy - 14, 24)
    _poinciana_tree(c, 568, gy - 14, 23)

    # Zamalek wrought-iron Nile Corniche parapet & brass globe lamps
    c.rect("near_street", 196, gy - 20, 568, 20, "#D8CEBA")
    for bl in range(44):
        c.rect("near_street", 202 + bl * 12.6, gy - 18, 8.6, 15, "#EAE0CC" if bl % 2 else "#C0B49E", a=0.58)
    c.rect("near_street", 194, gy - 23, 572, 3.4, "#FAF6EE")
    c.rect("near_street", 196, gy - 36, 568, 1.8, "#26363A")
    for rx_i in range(202, 760, 18):
        c.rect("near_street", rx_i, gy - 36, 1.5, 13, "#26363A")
    for lx_a in (266, 694):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 48, "#243038")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_a - 5, gy - 68), (lx_a + 5, gy - 68), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Sun-warmed cream Egyptian limestone Zamalek promenade pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D6C8B2", "#9A8B74"))
    stone_cols = ["#E2D4BE", "#C2B49E", "#ECE0CC", "#B2A48E"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF8EC", a=0.22)
            x_cur += w
            idx += 1
    for i in range(520):
        fx_g = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy_g = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx_g, fy_g, 1.6, 1.0, "#FFF8EC" if i % 2 else "#5E4E42", a=0.20)


def build_zamalek() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "eg/cairo/zamalek",
        "Zamalek",
        "Cairo Tower · Gezira Island · Belle Époque Villas · Nile Houseboats",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_cairo_tower(c)
    _draw_waterfront_and_promenade(c)
    return c.to_scene_dict()
