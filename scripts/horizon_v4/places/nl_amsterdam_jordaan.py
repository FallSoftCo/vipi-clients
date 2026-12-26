"""#138 Netherlands · Amsterdam · Jordaan — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Westerkerk Spire & Cozy Jordaan Lane (shard-04):
  - Luminous amber-mauve Dutch evening sky, drifting cumulus & 34 stars
  - Hero landmark: Soaring slender Dutch Renaissance WESTERKERK spire crowned
    by the unmistakable azure-blue & gold Habsburg Imperial Crown + illuminated
    clock face peeking above cozy brick gabled Jordaan roofs!
  - Intimate tree-lined Jordaan alley (Prinsengracht / Tweede Egelantiersdwarsstraat)
    with warm ochre, terracotta & deep-forest brick rowhouses, Dutch step/bell
    gables, hoisting hooks, glowing ground-floor brown café (bruin café) &
    cozy bookshop vitrines!
  - Vintage wooden *bakfiets* (cargo bike) brimming with tulips, fairy-lit
    canal bridge balustrade, sidewalk café chairs, terracotta window boxes &
    herringbone Dutch clinker pavers
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_westerkerk(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1E2E56", "#F4A476", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        50,
        PLACE_VB_W,
        146,
        grad=lin_grad(0, 50, 0, 196, "#C2726E", "#FFE4B2", 0.0, 0.38),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        262,
        106,
        grad=rad_grad(480, 126, 262, "#FFF4D8", "#DC825C", 0.50, 0.0),
    )
    c.cirrus_streak(186, 22, 188, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(738, 18, 186, 3.0, "#F6C2CE", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#625684", "#D0888E", "#FFE4BA", a=0.40, seed=79)
    c.cumulus_bank(678, 38, 166, 14, "#544C7A", "#C27E88", "#FCDAB2", a=0.40, seed=89)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(34):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.82 if i % 2 else 0.46)

    # HERO LANDMARK: WESTERKERK spire & Imperial Crown rising above Jordaan gables (cx=484!)
    wx = 484.0
    # Lower sandstone & brick church tower shaft
    c.rect("mid_landmark", wx - 22, 86, 44, 146, grad=lin_grad(wx - 22, 86, wx + 22, 86, "#E6D8C2", "#B8A68E"))
    for bi in range(44):
        c.rect("mid_landmark", wx - 18 + ((bi * 11) % 34), 92 + ((bi * 9) % 120), 4.6, 1.5, "#FFF8EA" if bi % 2 else "#7E6C58", a=0.30)
    # Recessed gothic arched bell openings + gilded clock dial
    c.ellipse("mid_landmark", wx, 114, 9.2, 9.2, "#2A323A")
    c.ellipse("mid_landmark", wx, 114, 7.6, 7.6, "#1E2630")
    c.ellipse("lit_night", wx, 114, 7.0, 7.0, "#FFE8A8", a=0.72)
    for ln in ("mid_landmark", "lit_night"):
        c.rect(ln, wx - 0.8, 108.5, 1.6, 6.2, "#382E26" if ln == "lit_night" else "#E8C458")
        c.rect(ln, wx - 0.8, 113.4, 4.8, 1.4, "#382E26" if ln == "lit_night" else "#E8C458")
    # Tiered white limestone Renaissance octagonal lantern tiers!
    c.rect("mid_landmark", wx - 26, 82, 52, 5.2, "#F6F0E4")
    c.rect("mid_landmark", wx - 16, 56, 32, 26, grad=lin_grad(wx - 16, 56, wx + 16, 56, "#FAF6EE", "#D4C8B8"))
    for ox_l in (wx - 8, wx + 2):
        c.rect("mid_landmark", ox_l, 62, 6.2, 14, "#2B323A")
        c.rect("lit_night", ox_l + 0.9, 63, 4.4, 12, "#FFE29C", a=0.80)
    # Blue-slate tapering Baroque cupola tier
    c.poly("mid_landmark", [(wx - 18, 56), (wx - 10, 42), (wx + 10, 42), (wx + 18, 56)], "#325874")
    c.rect("mid_landmark", wx - 10, 32, 20, 10, "#FAF6EE")
    c.rect("lit_night", wx - 6, 34, 12, 6.5, "#FFE6A4", a=0.86)
    # UNMISTAKABLE AZURE-BLUE & GOLD IMPERIAL CROWN atop Westerkerk!
    c.ellipse("mid_landmark", wx, 26, 11.0, 6.8, "#28669C")
    c.rect("mid_landmark", wx - 10.5, 29, 21, 3.0, "#E8C252")
    c.ellipse("mid_landmark", wx, 23, 5.6, 5.2, "#E8C252")
    c.ellipse("mid_landmark", wx, 23, 3.4, 3.6, "#28669C")
    c.rect("mid_landmark", wx - 0.8, 12, 1.6, 9.5, "#E8C252")
    c.rect("mid_landmark", wx - 3.6, 14.5, 7.2, 1.6, "#E8C252")

    # Small calm Jordaan side-canal reflection peeking between bridge arches
    c.rect("mid_water", 220, 198, 520, 34, grad=lin_grad(0, 198, 0, 232, "#244A5C", "#122634"))
    for gi in range(42):
        gx_w = 232 + ((gi * 49) % 496)
        gy_w = 204 + ((gi * 5) % 24)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 3) * 5, 1.2, "#FFE09E" if gi % 2 else "#D8E8EE", a=0.34)
        c.rect("lit_night", gx_w + 1, gy_w, 10, 1.1, "#FFD47E", a=0.30)


def _jordaan_house(
    c: PlaceSceneCanvas,
    layer: str,
    x: float,
    w: float,
    top_y: float,
    bot_y: float,
    hi: str,
    lo: str,
    trim: str,
    style: str,
    seed: int,
) -> None:
    cx = x + w * 0.5
    c.rect(layer, x, top_y, w, bot_y - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    for bi in range(22):
        c.rect(layer, x + 5 + ((bi * 17 + seed * 7) % max(6, int(w - 10))), top_y + 8 + ((bi * 13 + seed * 5) % max(8, int(bot_y - top_y - 16))), 4.8, 1.5, "#FFF4E4" if bi % 2 else "#26181A", a=0.25)
    if style == "step":
        for sw, sh in [(w + 2, 6), (w * 0.70, 14), (w * 0.40, 22)]:
            c.rect(layer, cx - sw * 0.5, top_y - sh, sw, 9.0, hi)
            c.rect(layer, cx - sw * 0.5 - 0.5, top_y - sh - 1.5, sw + 1.0, 2.0, trim)
    elif style == "bell":
        c.path(layer, f"M{x - 1},{top_y}Q{x + w * 0.2},{top_y - 16},{cx},{top_y - 26}Q{x + w * 0.8},{top_y - 16},{x + w + 1},{top_y}Z", hi)
        c.rect(layer, cx - 7, top_y - 25, 14, 2.8, trim)
    else:
        c.poly(layer, [(x - 1, top_y), (cx, top_y - 22), (x + w + 1, top_y)], hi)
        c.rect(layer, cx - 8, top_y - 22, 16, 2.6, trim)
    c.rect(layer, cx - 1.8, top_y - 9, 3.6, 3.6, "#FAF6EE")
    c.rect(layer, cx - 0.8, top_y - 5.5, 1.6, 4.0, "#2A2422")
    cols = 2 if w >= 52 else 1
    win_w = 14.0 if cols == 2 else 16.0
    row_stop = int(bot_y - 80) if bot_y >= PLACE_GROUND_Y - 2 else int(bot_y - 46)
    for row_y in range(int(top_y + 10), row_stop, 28):
        for ci in range(cols):
            wx = (x + 10 + ci * (w - 20 - win_w)) if cols == 2 else (cx - win_w * 0.5)
            c.rect(layer, wx - 1.5, row_y - 1.5, win_w + 3.0, 21.0, trim)
            c.rect(layer, wx, row_y, win_w, 18.0, "#24303C")
            behind_tree = (wx + win_w >= 218 and wx <= 278 and row_y + 18 >= 122 and row_y <= 188) or (
                wx + win_w >= 682 and wx <= 742 and row_y + 18 >= 122 and row_y <= 188
            )
            if (ci + seed + row_y) % 4 != 0 and not behind_tree:
                c.rect("lit_night", wx + 0.8, row_y + 0.8, win_w - 1.6, 16.4, "#FFE29C", a=0.82)
                c.rect("lit_night", wx + win_w * 0.5 - 0.5, row_y, 1.0, 18.0, trim, a=0.86)
                c.rect("lit_night", wx, row_y + 8.5, win_w, 1.0, trim, a=0.86)
            c.rect(layer, wx + win_w * 0.5 - 0.5, row_y, 1.0, 18.0, trim)
            c.rect(layer, wx, row_y + 8.5, win_w, 1.0, trim)


def _draw_jordaan_lane_and_bakfiets(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Cozy tiered Jordaan cottages flanking Westerkerk base
    for hx, hw, htop, hi, lo, sty, sd in [
        (220, 62, 114, "#A85640", "#76382A", "step", 1),
        (284, 58, 122, "#285042", "#18342A", "bell", 2),
        (344, 56, 110, "#C48E54", "#8E6438", "spout", 3),
        (402, 56, 126, "#883638", "#5C2224", "step", 4),
        (510, 58, 118, "#2C3E4E", "#1A2834", "bell", 5),
        (570, 56, 124, "#B86E48", "#824A30", "step", 6),
        (628, 58, 112, "#244A3E", "#163028", "spout", 7),
        (688, 54, 120, "#944038", "#642824", "bell", 8),
    ]:
        _jordaan_house(c, "mid_landmark", hx, hw, htop, 200, hi, lo, "#FAF6EE", sty, sd)

    # Foreground left Bruin Café & right Jordaan Bookshop townhouses!
    _jordaan_house(c, "mid_architecture", 6, 102, 72, gy, "#8E3A36", "#602422", "#FAF6EE", "bell", 11)
    _jordaan_house(c, "mid_architecture", 110, 108, 78, gy, "#22463C", "#142E28", "#F6EFE2", "step", 12)
    _jordaan_house(c, "mid_architecture", 742, 106, 76, gy, "#283440", "#182028", "#FAF6EE", "spout", 13)
    _jordaan_house(c, "mid_architecture", 850, 104, 68, gy, "#B67C46", "#82542C", "#FAF6EE", "bell", 14)
    # Cozy awnings + glowing Dutch café & bookshop windows
    for bx, bw, awc in [(12, 90, "#7C262E"), (116, 96, "#1E4E42"), (748, 94, "#24425E"), (856, 92, "#8E5E2E")]:
        c.rect("mid_architecture", bx + 6, gy - 50, bw - 12, 50, "#2C2220")
        c.rect("lit_night", bx + 12, gy - 44, bw - 24, 34, "#FFD888", a=0.84)
        c.scalloped_awning("mid_architecture", bx, gy - 62, bw, 13, 8, awc, "#FAF4EA", "#1E1416")
        c.rect("mid_architecture", bx + 10, gy - 12, bw - 20, 12, awc)

    # Low Jordaan brick parapet + lush fairy-lit courtyard trees
    c.rect("near_street", 218, gy - 16, 524, 16, "#9A5240")
    c.rect("near_street", 216, gy - 19, 528, 3.4, "#ECE4D4")
    c.rect("near_street", 218, gy - 32, 524, 2.0, "#1C362C")
    for rx_i in range(224, 740, 16):
        c.rect("near_street", rx_i, gy - 32, 1.8, 14, "#1C362C")
    for tx_e, sd_e in [(248, 31), (712, 51)]:
        c.botanical_tree(tx_e, gy - 6, 102, 28, 20, "#284838", "#426E50", "#6A9464", "#A0C086", seed=sd_e)
        for fi in range(7):
            c.ellipse("lit_night", tx_e - 16 + fi * 5.2, gy - 66 - (fi % 3) * 8, 1.6, 1.6, "#FFF2C4", a=0.88)

    # Overhead festoon string bulbs bridging left & right Jordaan townhouses
    for x0, y0, x1, y1 in [(216, 120, 350, 134), (610, 134, 744, 120)]:
        mid_x, mid_y = (x0 + x1) * 0.5, (y0 + y1) * 0.5 + 18.0
        c.path("near_street", f"M{x0},{y0}Q{mid_x},{mid_y},{x1},{y1}L{x1},{y1 + 1.2}Q{mid_x},{mid_y + 1.2},{x0},{y0 + 1.2}Z", "#26201E", a=0.84)
        for li in range(7):
            t = (li + 0.5) / 7.0
            bx_l = (1 - t) ** 2 * x0 + 2 * (1 - t) * t * mid_x + t ** 2 * x1
            by_l = (1 - t) ** 2 * y0 + 2 * (1 - t) * t * mid_y + t ** 2 * y1
            c.ellipse("lit_night", bx_l, by_l + 2.4, 2.2, 2.6, "#FFF2C4")
            c.glow_halo(bx_l, by_l + 2.4, 9, "#FFE498", "#E89242", 0.30)

    # Iconic Dutch BAKFIETS (wooden cargo bike) overflowing with fresh tulips!
    bkx = 408.0
    c.ellipse("near_street", bkx - 16, gy - 8.5, 8.2, 8.2, "#24262A")
    c.ellipse("near_street", bkx + 22, gy - 8.5, 8.2, 8.2, "#24262A")
    c.poly("near_street", [(bkx - 2, gy - 10), (bkx + 32, gy - 10), (bkx + 36, gy - 26), (bkx - 4, gy - 26)], "#A87042")
    c.rect("near_street", bkx - 5, gy - 27, 42, 2.8, "#C68C5A")
    for ti in range(8):
        tx_b = bkx + 1 + ti * 4.5
        c.rect("near_street", tx_b, gy - 32, 1.2, 6.0, "#3E6E3E")
        c.ellipse("near_street", tx_b + 0.6, gy - 33.4, 2.4, 2.8, "#E24456" if ti % 3 == 0 else ("#F4C038" if ti % 3 == 1 else "#D86C9E"))
    c.poly("near_street", [(bkx - 16, gy - 8.5), (bkx - 8, gy - 20), (bkx - 2, gy - 20), (bkx - 2, gy - 10)], "#2E6A8E")
    c.rect("near_street", bkx - 11, gy - 22.5, 6.4, 2.2, "#5A3826")
    c.rect("near_street", bkx - 4, gy - 30, 1.8, 11, "#24262A")

    # Sidewalk café bistro tables & green globe streetlamps
    for bx_t in (118, 842):
        c.rect("near_street", bx_t - 12, gy - 16, 24, 2.6, "#FAF6EE")
        c.rect("near_street", bx_t - 1.2, gy - 14, 2.4, 14, "#2B2B30")
        c.rect("near_street", bx_t - 8, gy - 1.8, 16, 2.0, "#2B2B30")
        c.ellipse("lit_night", bx_t + 6, gy - 19, 1.6, 2.0, "#FFE69C")
        c.glow_halo(bx_t + 6, gy - 19, 9, "#FFE296", "#E89242", 0.28)
    for lx_a in (322, 638):
        c.rect("near_street", lx_a - 2.0, gy - 62, 4.0, 62, "#1A322A")
        c.ellipse("near_street", lx_a, gy - 68, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 68, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 68, 24, "#FFE6A2", "#E89242", 0.38)
        c.poly("lit_night", [(lx_a - 6, gy - 64), (lx_a + 6, gy - 64), (lx_a + 32, gy + 26), (lx_a - 32, gy + 26)], "#FFE6A2", a=0.14)

    # Warm Dutch clinker-brick alley paving (klinkers)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#947064", "#5C443E"))
    brick_cols = ["#A27E72", "#846256", "#B08A7C", "#72544C"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 22 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, brick_cols[idx % len(brick_cols)], rx=1.8, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#F8EAE4", a=0.20)
            x_cur += w
            idx += 1
    for i in range(380):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F8EAE4" if i % 2 else "#382422", a=0.20)


def build_jordaan() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "nl/amsterdam/jordaan",
        "Jordaan",
        "Westerkerk Crown Spire · Bruin Café · Tulip Bakfiets · Festoon Lane",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_westerkerk(c)
    _draw_jordaan_lane_and_bakfiets(c)
    return c.to_scene_dict()
