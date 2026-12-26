"""#165 Hong Kong — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Victoria Harbour, BoC Tower & Star Ferry (shard-04):
  - Electric subtropical Hong Kong harbor twilight sky (deep indigo -> orchid-
    magenta -> glowing golden-apricot mist), layered cumulus, crescent moon & stars
  - Far backdrop: Lush misty peaks of VICTORIA PEAK rising directly behind the
    dazzling vertical Hong Kong Island canyon skyline!
  - Hero landmarks:
      • Iconic triangular diagonal X-braced prism of I.M. Pei's BANK OF CHINA
        TOWER with crisp glowing silver lattice edges & twin spire antennas!
      • Soaring stepped glass-and-silver IFC TWO crown skyscraper!
  - Shimmering VICTORIA HARBOUR water reflecting emerald/gold/crimson neon glints:
      • Classic green-and-cream STAR FERRY crossing the harbor!
      • Iconic crimson ribbed-sail wooden Chinese JUNK BOAT (Aqua Luna homage!)
  - Foreground: Tsim Sha Tsui promenade steel railing, globe lamps, glowing
    Cantonese neon blade signs & classic Hong Kong red-and-silver taxi / granite quay!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_peak_and_skyline(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#161E4A", "#F68E68", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#9A4E7E", "#FFDCA8", 0.0, 0.46))
    c.ellipse("sky_haze", 480, 128, 300, 118, grad=rad_grad(480, 128, 300, "#FFF4CE", "#D86A6A", 0.50, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.26)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B4D0", 0.24)
    c.cumulus_bank(304, 42, 152, 13, "#5A3C70", "#BE6E8E", "#FFE0B2", a=0.38, seed=49)
    c.cumulus_bank(678, 38, 166, 14, "#4C3268", "#B06284", "#FCD4A8", a=0.38, seed=71)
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

    # Lush misty VICTORIA PEAK rising behind Hong Kong Island towers
    c.path(
        "far_horizon",
        "M0,180L140,126L264,138L392,98L486,92L596,112L748,96L864,128L960,146L960,186L0,186Z",
        grad=lin_grad(0, 92, 0, 186, "#4C4E6E", "#2A344E"),
    )
    # Dense gleaming Central/Admiralty glass skyscraper canyon!
    towers = [
        (206, 28, 72, "#426080"), (238, 22, 98, "#385270"), (264, 30, 82, "#4E6E90"),
        (298, 26, 108, "#3A5472"), (328, 24, 92, "#486888"), (356, 28, 118, "#36506E"),
        (468, 24, 96, "#486888"), (546, 28, 86, "#3C5876"), (578, 22, 110, "#4A6A8C"),
        (604, 30, 94, "#385270"), (638, 24, 122, "#446484"), (666, 28, 88, "#3C5876"),
        (698, 26, 76, "#4C6C8E"), (728, 24, 68, "#36506E"),
    ]
    for tx_s, tw_s, th_s, col_s in towers:
        c.rect("mid_landmark", tx_s, 180 - th_s, tw_s, th_s, grad=lin_grad(tx_s, 180 - th_s, tx_s + tw_s, 180 - th_s, col_s, "#1E2E44"))
        c.rect("mid_landmark", tx_s, 180 - th_s, 2.6, th_s, "#94B6D8", a=0.38)
        for wy_s in range(180 - th_s + 7, 174, 9):
            c.rect("mid_landmark", tx_s + 2.5, wy_s, tw_s - 5.0, 1.8, "#162436", a=0.48)
            for wx_s in range(tx_s + 3, tx_s + tw_s - 4, 5):
                if (wx_s + wy_s) % 3 == 0:
                    c.rect("lit_night", wx_s, wy_s + 0.2, 2.6, 3.2, "#FFE6A2" if (wx_s + tx_s) % 2 else "#8EE8FF", a=0.78)

    # HERO LANDMARK 1: Iconic triangular X-braced BANK OF CHINA TOWER (cx=418!)
    bx = 418.0
    c.rect("mid_landmark", bx - 22, 46, 44, 134, grad=lin_grad(bx - 22, 46, bx + 22, 46, "#88AACC", "#2E4A68"))
    # Signature angled stepped-prism crown roof!
    c.poly("mid_landmark", [(bx - 22, 46), (bx + 22, 74), (bx + 22, 46)], "#1A2C46", a=0.65)
    # Crisp glowing diagonal silver X-brace structural trusses!
    for y0, y1 in [(56, 98), (98, 140), (140, 180)]:
        for ln in ("mid_landmark", "lit_night"):
            c.poly(ln, [(bx - 22, y0), (bx + 22, y1), (bx + 22, y1 - 2.6), (bx - 22, y0 - 2.6)], "#E8F6FF", a=0.84)
            c.poly(ln, [(bx + 22, y0), (bx - 22, y1), (bx - 22, y1 - 2.6), (bx + 22, y0 - 2.6)], "#E8F6FF", a=0.84)
            c.rect(ln, bx - 22, y0 - 1.2, 44, 2.2, "#E8F6FF", a=0.84)
    # Twin iconic BoC Tower rooftop needle spires!
    for sx_o in (-12, 12):
        c.rect("mid_landmark", bx + sx_o - 0.9, 14, 1.8, 34, "#EAF4FC")
        c.ellipse("lit_night", bx + sx_o, 14, 1.9, 1.9, "#FF7262")

    # HERO LANDMARK 2: Soaring stepped-glass IFC TWO skyscraper (cx=518!)
    ix = 518.0
    c.rect("mid_landmark", ix - 22, 34, 44, 146, grad=lin_grad(ix - 22, 34, ix + 22, 34, "#A6C8E2", "#426484"))
    c.rect("mid_landmark", ix - 22, 34, 6.0, 146, "#E6F4FF", a=0.52)
    c.rect("mid_landmark", ix - 16, 26, 32, 9.0, "#C4DCF0")
    # Crisp serrated IFC Two crown fins
    for fx_i in (-16, -8, 0, 8, 16):
        c.rect("mid_landmark", ix + fx_i - 1.2, 20, 2.4, 8.0, "#EBF6FF")
        c.ellipse("lit_night", ix + fx_i, 20, 1.4, 1.4, "#8CE8FF", a=0.90)
    for wy_i in range(42, 174, 8):
        c.rect("mid_landmark", ix - 18, wy_i, 36, 1.5, "#264058", a=0.45)
        if wy_i % 16 == 0:
            c.rect("lit_night", ix - 15, wy_i + 1.8, 30, 2.2, "#B8F0FF", a=0.55)

    # Shimmering VICTORIA HARBOUR water reflecting emerald, crimson & golden skyline!
    c.rect("mid_landmark", 180, 178, 600, 5.2, "#C4BCB0")
    c.rect("mid_water", 0, 183, PLACE_VB_W, 49, grad=lin_grad(0, 183, 0, 232, "#184664", "#0C2236"))
    for gi in range(186):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 53) * 2246822519) >> 14) & 0xFFFF
        gx_w = 10 + (hx % 940)
        gy_w = 186 + (hy % 42)
        col_w = ["#FFE29A", "#7CE8F2", "#FF6E7E", "#88F2B8"][gi % 4]
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.2, col_w, a=0.38)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, col_w, a=0.48)


def _kowloon_shopfront(c: PlaceSceneCanvas, x: float, w: float, top_y: float, hi: str, lo: str, awc: str, sign_col: str, seed: int) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    c.cornice_dentils("mid_architecture", x - 2, top_y - 3.6, w + 4, 6.0, "#F2EAE0", "#FFFFFF", "#5A606A")
    # Classic mosaic-tiled Hong Kong tong lau exterior specks
    for fi in range(44):
        c.rect("mid_architecture", x + 6 + ((fi * 29 + seed * 11) % max(8, int(w - 14))), top_y + 10 + ((fi * 17) % 108), 5.2, 1.6, "#FFF8EC" if fi % 2 else "#2E3A46", a=0.26)
    cols = 3
    ww = 22.0
    gap = (w - cols * ww) / (cols + 1)
    for row_y in (top_y + 16, top_y + 56):
        if row_y + 28 > gy - 64:
            continue
        for ci in range(cols):
            wx = x + gap + ci * (ww + gap)
            c.rect("mid_architecture", wx - 1.6, row_y - 1.6, ww + 3.2, 27.6, "#FAF6EE", rx=1.0)
            c.rect("mid_architecture", wx, row_y, ww, 24, "#24303C")
            if (ci + seed + int(row_y)) % 4 != 0:
                c.rect("lit_night", wx + 1.2, row_y + 1.2, ww - 2.4, 21.6, "#FFE29C" if ci % 2 else "#9CEEFF", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + ww * 0.5 - 0.6, row_y, 1.2, 24, "#FAF6EE")
                    c.rect(ln, wx, row_y + 11.4, ww, 1.2, "#FAF6EE")
    # Iconic glowing overhanging Hong Kong vertical neon blade sign!
    sx_b = x + w + 2 if x < 480 else x - 14
    c.rect("mid_architecture", sx_b, top_y + 26, 12.0, 56.0, sign_col, rx=1.8)
    c.rect("lit_night", sx_b + 1.4, top_y + 28, 9.2, 52.0, sign_col, a=0.92, rx=1.4)
    for ni in range(5):
        c.rect("lit_night", sx_b + 3.2, top_y + 33 + ni * 9.5, 5.6, 5.2, "#FFF8E4", a=0.88, rx=0.8)
    c.glow_halo(sx_b + 6.0, top_y + 54, 22, sign_col, "#FF8A9E", 0.34)
    c.scalloped_awning("mid_architecture", x + 4, gy - 60, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 47, w - 16, 47, "#242224")
    c.rect("lit_night", x + 14, gy - 40, w - 28, 30, "#FFD888", a=0.84)


def _draw_harbour_vessels_and_quay(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _kowloon_shopfront(c, 6, 174, 82, "#E4D4BE", "#AE9C84", "#1B6E52", "#E63E54", 1)
    _kowloon_shopfront(c, 780, 174, 82, "#D2B8A6", "#9A8070", "#B82E3A", "#22B8B0", 2)

    # Classic green-and-white Hong Kong STAR FERRY gliding across Victoria Harbour!
    fx = 312.0
    c.poly("near_street", [(fx - 36, 198), (fx + 40, 198), (fx + 32, 206), (fx - 28, 206)], "#1D6A4E")
    c.rect("near_street", fx - 33, 200.6, 68, 1.8, "#FAF6EE")
    c.rect("near_street", fx - 26, 190, 54, 8.2, "#FAF6EE")
    c.rect("near_street", fx - 28, 187.8, 58, 2.6, "#1D6A4E")
    for wi in range(6):
        c.rect("near_street", fx - 21 + wi * 8.2, 191.6, 5.4, 4.2, "#24303C")
        c.rect("lit_night", fx - 20.2 + wi * 8.2, 192.4, 3.8, 2.6, "#FFE6A2", a=0.86)
    c.rect("near_street", fx - 3.6, 180, 7.2, 8.0, "#F2C448")
    c.rect("near_street", fx - 3.6, 180, 7.2, 2.2, "#1D6A4E")

    # Iconic crimson ribbed-sail wooden Chinese JUNK BOAT (Aqua Luna homage!)
    jx = 636.0
    c.poly("near_street", [(jx - 30, 199), (jx + 34, 199), (jx + 24, 206), (jx - 22, 206)], "#4E2E1E")
    c.rect("near_street", jx - 28, 197.8, 60, 1.8, "#B8302E")
    for mx_j, h_j, w_j in [(jx - 8, 38, 22), (jx + 14, 30, 16)]:
        c.rect("near_street", mx_j - 0.9, 198 - h_j, 1.8, h_j, "#3A2216")
        c.poly("near_street", [(mx_j, 198 - h_j + 2), (mx_j + w_j, 198 - h_j + 8), (mx_j + w_j - 4, 195), (mx_j, 195)], "#C82832")
        for rib in range(4):
            ry_j = 198 - h_j + 8 + rib * (h_j / 5.0)
            c.rect("near_street", mx_j, ry_j, w_j - 1.5, 1.2, "#6E181E", a=0.72)

    # Tsim Sha Tsui promenade steel rail & warm harbour globe lamps
    c.rect("near_street", 184, gy - 20, 592, 20, "#4B5E68")
    for bl in range(46):
        c.rect("near_street", 190 + bl * 12.8, gy - 18, 8.6, 15, "#5C727C" if bl % 2 else "#3D4E58", a=0.58)
    c.rect("near_street", 182, gy - 23, 596, 3.4, "#E6EAE8")
    c.rect("near_street", 184, gy - 36, 592, 1.8, "#223038")
    for rx_i in range(190, 770, 18):
        c.rect("near_street", rx_i, gy - 36, 1.6, 13, "#223038")
    for lx_a in (266, 694):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 48, "#243038")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.ellipse("lit_night", lx_a, gy + 10, 36, 14, grad=rad_grad(lx_a, gy + 10, 36, "#FFC26A", "#DE7632", 0.22, 0.0))

    # Cool granite Tsim Sha Tsui waterfront promenade pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#949290", "#565658"))
    stone_cols = ["#A2A09E", "#807E7C", "#B0AEAC", "#706E6E"]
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
    for i in range(520):
        hx = ((i * 2654435761) >> 14) & 0xFFFF
        hy = (((i + 67) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 3 + (hy % 82), 1.6, 1.0, "#FFF8EC" if i % 2 else "#2C2E32", a=0.20)


def build_hong_kong() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "hk/hong_kong",
        "Hong Kong",
        "Victoria Harbour · Bank of China · Star Ferry · Crimson Junk",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_peak_and_skyline(c)
    _draw_harbour_vessels_and_quay(c)
    return c.to_scene_dict()
