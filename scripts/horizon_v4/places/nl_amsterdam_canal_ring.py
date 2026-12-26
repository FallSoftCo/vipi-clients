"""#137 Netherlands · Amsterdam · Canal Ring — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Grachtengordel, Magere Brug & Houseboat (shard-04):
  - Luminous rose-amber & twilight-indigo Dutch evening sky, cumulus & stars
  - Grand 17th-century patrician merchant mansions with classical sandstone
    pediments, double-stoep staircases, tall divided-light parlor windows &
    soft glowing interior chandeliers
  - Iconic white-timber Magere Brug (Skinny Bridge) inspired twin bascule
    lift-beams, overhead balance chains & hanging lantern arch over the Amstel
  - Glassy canal water reflecting illuminated bridge arches & golden fairy lights
  - Moored Dutch houseboat (woonboot) with rooftop tulip garden, glowing brass
    portholes, wooden gangplank & gentle chimney smoke
  - Lush fairy-lit canal elms, vintage commuter bikes & Dutch klinker pavers
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_canal(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1B2C52", "#F2A074", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        50,
        PLACE_VB_W,
        146,
        grad=lin_grad(0, 50, 0, 196, "#B86E74", "#FFE0AE", 0.0, 0.38),
    )
    c.ellipse(
        "sky_haze",
        480,
        126,
        266,
        106,
        grad=rad_grad(480, 126, 266, "#FFF4D8", "#D67E5C", 0.50, 0.0),
    )
    c.cirrus_streak(186, 22, 188, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(738, 18, 186, 3.0, "#F6C2CE", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#5E5682", "#CC868E", "#FFE2B8", a=0.40, seed=73)
    c.cumulus_bank(678, 38, 166, 14, "#504A78", "#BE7C88", "#FCD8B0", a=0.40, seed=97)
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

    # Distant gilded canal treeline glow
    c.path("far_horizon", "M220,184Q360,136,480,148Q620,132,740,184Z", "#4A5668", a=0.55)

    # Mirrored Canal Ring water with vertical golden arch & fairy-light reflections
    c.rect("mid_water", 0, 178, PLACE_VB_W, 54, grad=lin_grad(0, 178, 0, 232, "#1E4658", "#0F222E"))
    for ri in range(6):
        rx_c = 250 + ri * 78
        for step in range(4):
            c.rect("lit_night", rx_c - 10 + step * 2, 188 + step * 8, 20 - step * 4, 2.0, "#FFD888", a=0.32 - step * 0.05)
    for gi in range(96):
        gx_w = 18 + ((gi * 53 + (gi // 7) * 19) % 924)
        gy_w = 182 + ((gi * 7) % 44)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#D8E8EE" if gi % 2 else "#FFE09E", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFD47E", a=0.34)


def _patrician_mansion(
    c: PlaceSceneCanvas,
    layer: str,
    x: float,
    w: float,
    top_y: float,
    bot_y: float,
    w_hi: str,
    w_lo: str,
    trim: str,
    seed: int,
) -> None:
    cx = x + w * 0.5
    c.rect(layer, x, top_y, w, bot_y - top_y, grad=lin_grad(x, top_y, x + w, top_y, w_hi, w_lo))
    # Subtle stone/brick courses
    for bi in range(28):
        c.rect(layer, x + 5 + ((bi * 19 + seed * 7) % max(6, int(w - 12))), top_y + 8 + ((bi * 13 + seed * 5) % max(8, int(bot_y - top_y - 16))), 5.4, 1.5, "#FFF4E4" if bi % 2 else "#26181A", a=0.24)
    # Classical sandstone balustrade cornice & triangular pediment
    c.cornice_dentils(layer, x - 2, top_y - 3, w + 4, 6.2, trim, "#FFFDF6", "#6A5C52")
    c.poly(layer, [(cx - w * 0.36, top_y - 3), (cx, top_y - 20), (cx + w * 0.36, top_y - 3)], trim)
    c.poly(layer, [(cx - w * 0.28, top_y - 5), (cx, top_y - 16), (cx + w * 0.28, top_y - 5)], w_lo, a=0.45)
    # Tall multi-pane parlor windows + warm glowing interior chandeliers
    cols = 3 if w >= 92 else 2
    gap = (w - cols * 18.0) / (cols + 1)
    for row_y in range(int(top_y + 14), int(bot_y - 34), 32):
        for ci in range(cols):
            wx = x + gap + ci * (18.0 + gap)
            c.rect(layer, wx - 1.6, row_y - 1.6, 21.2, 25.2, trim)
            c.rect(layer, wx, row_y, 18.0, 22.0, "#24303C")
            behind_elm = (wx + 18 >= 208 and wx <= 264 and row_y + 22 >= 118 and row_y <= 186) or (
                wx + 18 >= 696 and wx <= 752 and row_y + 22 >= 118 and row_y <= 186
            )
            if (ci + seed + row_y) % 4 != 0 and not behind_elm:
                c.rect("lit_night", wx + 0.9, row_y + 0.9, 16.2, 20.2, "#FFE29C", a=0.80)
                c.ellipse("lit_night", wx + 9.0, row_y + 5.5, 3.2, 1.6, "#FFF8DC", a=0.90)
                c.rect("lit_night", wx + 8.4, row_y, 1.2, 22.0, trim, a=0.86)
                c.rect("lit_night", wx, row_y + 10.4, 18.0, 1.2, trim, a=0.86)
            c.rect(layer, wx + 8.4, row_y, 1.2, 22.0, trim)
            c.rect(layer, wx, row_y + 10.4, 18.0, 1.2, trim)
    # Iconic elevated double-stoep sandstone entrance staircase if flanking foreground
    if bot_y >= PLACE_GROUND_Y - 2:
        c.rect(layer, cx - 18, bot_y - 44, 36, 44, "#2A2422")
        c.rect("lit_night", cx - 12, bot_y - 38, 24, 24, "#FFD888", a=0.78)
        c.rect(layer, cx - 22, bot_y - 18, 44, 18, trim)
        for st in range(4):
            c.rect(layer, cx - 26 - st * 4, bot_y - 14 + st * 3.6, 52 + st * 8, 3.4, "#DCD4C6")
        c.rect(layer, cx - 22, bot_y - 26, 44, 2.0, "#1E2226")


def _draw_bridge_houseboat_and_mansions(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Distant patrician canal mansions lining far bank behind Magere Brug
    for hx, hw, htop, hi, lo, sd in [
        (222, 82, 86, "#303E4E", "#1E2834", 1),
        (306, 76, 92, "#92443A", "#682C26", 2),
        (384, 90, 82, "#C6B69C", "#94846E", 3),
        (476, 92, 86, "#244A3E", "#163028", 4),
        (570, 80, 90, "#7E3A3E", "#56262A", 5),
        (652, 86, 84, "#2A3642", "#1A222A", 6),
    ]:
        _patrician_mansion(c, "mid_landmark", hx, hw, htop, 180, hi, lo, "#FAF6EE", sd)

    # Flanking grand double-wide foreground merchant mansions (mid_architecture)
    _patrician_mansion(c, "mid_architecture", 6, 102, 66, gy, "#C6B298", "#94806A", "#FAF6EE", 11)
    _patrician_mansion(c, "mid_architecture", 110, 108, 72, gy, "#22463C", "#142E28", "#F6EFE2", 12)
    _patrician_mansion(c, "mid_architecture", 742, 106, 70, gy, "#883638", "#5C2224", "#FAF6EE", 13)
    _patrician_mansion(c, "mid_architecture", 850, 104, 64, gy, "#2C3A48", "#1C2630", "#FAF6EE", 14)

    # ICONIC WHITE-TIMBER MAGERE BRUG (SKINNY BRIDGE) double bascule lift-beams + depth shadow!
    bx_m = 480.0
    c.rect("mid_landmark", 356, 174, 248, 5.5, "#1E2D38", a=0.38)
    c.rect("mid_landmark", 356, 166, 248, 8.0, "#F6F4EE")
    c.rect("mid_landmark", 356, 173.5, 248, 3.0, "#C8C2B6")
    # Twin tall white wooden Dutch lift-portal frames + soft dark backing shadow + chains!
    for px_s in (bx_m - 64, bx_m + 64):
        c.rect("mid_landmark", px_s - 6.0, 90, 12.0, 78, "#2A3642", a=0.32)
        c.rect("mid_landmark", px_s - 4.0, 92, 8.0, 76, "#FAF8F2")
        c.rect("mid_landmark", px_s - 1.5, 92, 3.0, 76, "#DCD6CA", a=0.55)
        c.rect("mid_landmark", px_s - 12, 90, 24, 6.2, "#FAF8F2")
    c.rect("mid_landmark", bx_m - 76, 102.5, 152, 3.0, "#2A3642", a=0.28)
    c.rect("mid_landmark", bx_m - 76, 98, 152, 5.2, "#FAF8F2")
    for px_s, sgn in [(bx_m - 64, -1), (bx_m + 64, 1)]:
        # Angled overhead balance beam (wip) + counterweights
        c.poly("mid_landmark", [(px_s, 92), (px_s + sgn * 48, 82), (px_s + sgn * 48, 87.5), (px_s, 97.5)], "#FAF8F2")
        c.rect("mid_landmark", px_s + sgn * 44 - (8 if sgn < 0 else 0), 80, 12, 9.5, "#EAE4D8")
        # Hanging iron chain down to bridge leaf
        c.rect("mid_landmark", px_s + sgn * 24 - 0.7, 89, 1.4, 78, "#4A4E56", a=0.80)
    # Festive warm twilight string bulbs arcing across Magere Brug!
    for li in range(15):
        t = li / 14.0
        lx_b = bx_m - 62 + t * 124
        ly_b = 104 + 4 * t * (1 - t) * 14
        c.ellipse("lit_night", lx_b, ly_b, 2.2, 2.2, "#FFF2C0")
        if li % 2 == 0:
            c.glow_halo(lx_b, ly_b, 8, "#FFE6A2", "#E89242", 0.30)

    # Cozy moored Dutch WOONBOOT (houseboat) with rooftop tulip garden & chimney smoke!
    hx_b = 334.0
    c.poly("mid_water", [(hx_b - 58, 194), (hx_b + 60, 194), (hx_b + 54, 206), (hx_b - 52, 206)], "#1E2E36")
    c.rect("mid_water", hx_b - 48, 179, 98, 16, grad=lin_grad(hx_b - 48, 179, hx_b + 50, 179, "#2A5A4E", "#1A3A32"))
    c.rect("mid_water", hx_b - 50, 176.5, 102, 3.0, "#EFE6D4")
    # Glowing brass portholes & cabin windows along houseboat hull
    for px_h in range(int(hx_b - 38), int(hx_b + 42), 18):
        c.ellipse("mid_water", px_h, 187, 4.8, 4.8, "#C8A458")
        c.ellipse("lit_night", px_h, 187, 3.4, 3.4, "#FFE49C", a=0.90)
    # Miniature rooftop tulip & herb garden along houseboat roof!
    for ti in range(10):
        tx_h = hx_b - 40 + ti * 8.6
        c.rect("mid_water", tx_h, 171, 1.4, 6.0, "#3E6E3E")
        c.ellipse("mid_water", tx_h + 0.7, 170, 2.2, 2.6, "#E24456" if ti % 2 == 0 else "#F4C238")
    # Cozy cabin stovepipe + gentle drifting smoke puffs
    c.rect("mid_water", hx_b + 28, 165, 3.6, 12, "#2A2A2E")
    for si, (dx, dy, r) in enumerate([(30, 160, 4.2), (35, 154, 5.4), (42, 148, 6.5)]):
        c.ellipse("sky_haze", hx_b + dx, dy, r, r * 0.65, "#F2EAE2", a=0.22 - si * 0.05)

    # Low stone quay balustrade with fairy-lit canal-side elm trees & Dutch bikes!
    c.rect("near_street", 218, gy - 16, 524, 16, grad=lin_grad(218, gy - 16, 218, gy, "#A85642", "#74382A"))
    c.rect("near_street", 216, gy - 19, 528, 3.4, "#ECE4D4")
    c.rect("near_street", 218, gy - 34, 524, 2.2, "#1C362C")
    for rx_i in range(224, 740, 16):
        c.rect("near_street", rx_i, gy - 34, 1.8, 16, "#1C362C")
    # Warm fairy-light garland draped along iron canal railing
    for fi in range(26):
        fx_l = 228 + fi * 20
        fy_l = gy - 30 + (3.2 if fi % 2 else 0.0)
        c.ellipse("lit_night", fx_l, fy_l, 1.9, 1.9, "#FFF2C0")
        if fi % 3 == 0:
            c.glow_halo(fx_l, fy_l, 9, "#FFE6A2", "#E89242", 0.28)
    # Lush fairy-lit canal elm trees framing left & right canal embankments
    for tx_e, sd_e in [(236, 21), (724, 43)]:
        c.botanical_tree(tx_e, gy - 6, 108, 30, 21, "#264438", "#3E664E", "#648C64", "#9AB884", seed=sd_e)
        for fi in range(7):
            c.ellipse("lit_night", tx_e - 18 + fi * 6.0, gy - 72 - (fi % 3) * 8, 1.6, 1.6, "#FFF2C4", a=0.88)
    # Iconic Amsterdam wrought-iron globe quay lamps casting warm cones
    for lx_a in (334, 480, 626):
        c.rect("near_street", lx_a - 2.0, gy - 66, 4.0, 48, "#1A322A")
        c.ellipse("near_street", lx_a, gy - 72, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 72, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 72, 24, "#FFE6A2", "#E89242", 0.38)
        c.poly("lit_night", [(lx_a - 6, gy - 68), (lx_a + 6, gy - 68), (lx_a + 32, gy + 26), (lx_a - 32, gy + 26)], "#FFE6A2", a=0.14)

    # Classic Amsterdam bicycles parked beside elm trees
    for bx_k, fcol in [(274, "#2E6A8E"), (684, "#C83E3A")]:
        c.ellipse("near_street", bx_k - 10, gy - 9, 8.0, 8.0, "#24262A")
        c.ellipse("near_street", bx_k + 12, gy - 9, 8.0, 8.0, "#24262A")
        c.poly("near_street", [(bx_k - 10, gy - 9), (bx_k, gy - 19), (bx_k + 9, gy - 19), (bx_k + 12, gy - 9)], fcol)
        c.rect("near_street", bx_k - 3.0, gy - 21, 6.2, 2.2, "#5A3826")
        c.rect("near_street", bx_k + 8.5, gy - 26, 1.8, 8.0, "#24262A")
        c.rect("near_street", bx_k + 6.5, gy - 26.8, 5.8, 1.8, "#24262A")

    # Warm Dutch clinker-brick quay paving (klinkers)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8E6E64", "#5A423E"))
    brick_cols = ["#9C7A70", "#7E5E56", "#AA867A", "#6E524A"]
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


def build_canal_ring() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "nl/amsterdam/canal_ring",
        "Canal Ring",
        "Grachtengordel Mansions · Magere Brug · Houseboat · Fairy-Lit Elms",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_canal(c)
    _draw_bridge_houseboat_and_mansions(c)
    return c.to_scene_dict()
