"""#126 Greece · Cyclades · Oia — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Santorini Oia Three Blue Domes Sunset (shard-03):
  - World-famous glowing Santorini caldera sunset sky (twilight violet-blue
    zenith -> flaming coral-rose -> radiant peach-gold sun path), cumulus
    banks, cirrus streaks, crescent moon & 32 stars at Blue Hour
  - Deep cobalt volcanic caldera Aegean Sea far below with golden sunset
    reflection path & distant Nea Kameni volcano island ridge
  - Hero landmark: Iconic Oia THREE BLUE DOMES cascading down the cliffside
    with crisp white hilltop crosses, pink-trimmed whitewashed bell-gables
    carrying hanging bronze bells & warm glowing chapel arches
  - Tiered cliff-hugging cave houses painted sunlit whitewash, blush rose,
    soft apricot & warm buttercream along the terracotta volcanic caldera rim
  - Cascading vivid magenta bougainvillea, terracotta amphorae, glowing
    brass cliff sconces & white-marble Oia sunset promenade terrace
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_caldera(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#24346C", "#FF9A68", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        48,
        PLACE_VB_W,
        148,
        grad=lin_grad(0, 48, 0, 196, "#D66678", "#FFE6A8", 0.0, 0.42),
    )
    # Radiant glowing Santorini sunset disc halo above caldera horizon
    c.ellipse(
        "sky_haze",
        480,
        134,
        262,
        110,
        grad=rad_grad(480, 134, 262, "#FFF8DE", "#EE7252", 0.56, 0.0),
    )
    c.ellipse("sky_haze", 480, 148, 28, 28, "#FFF7D8", a=0.86)
    c.cirrus_streak(190, 22, 184, 3.0, "#FFE8CC", 0.30)
    c.cirrus_streak(736, 18, 188, 3.0, "#F8C2D4", 0.28)
    c.cumulus_bank(304, 42, 152, 14, "#7C5A8E", "#E68A8E", "#FFE4B6", a=0.40, seed=36)
    c.cumulus_bank(668, 38, 166, 14, "#6C5286", "#DA7E88", "#FCE0B0", a=0.40, seed=64)
    mx, my = 862.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(32):
        sx = 20 + ((i * 233 + (i % 5) * 41 + 17) % 920)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF8E2", a=0.80 if i % 2 else 0.46)

    # Distant dark volcanic caldera island ridge (Nea Kameni / Therasia)
    c.poly("far_horizon", [(180, 174), (296, 148), (432, 160), (546, 156), (692, 142), (806, 174)], "#5C4C6A", a=0.68)

    # Deep cobalt caldera Aegean Sea gleaming with golden Santorini sunset path!
    c.rect("mid_water", 0, 168, PLACE_VB_W, 64, grad=lin_grad(0, 168, 0, 232, "#244C82", "#142B54"))
    for gi in range(72):
        gx_w = 18 + ((gi * 53) % 924)
        gy_w = 172 + ((gi * 5) % 42)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.3, "#FFD8A8" if gi % 2 else "#DCE8F6", a=0.38)
        c.rect("lit_night", gx_w + 1.5, gy_w, 9 + (gi % 3) * 5, 1.1, "#FFD488", a=0.22)
    # Radiant sunset shimmer column across caldera water
    for ry_s, rw_s in [(174, 48), (179, 40), (184, 34), (189, 28), (194, 22)]:
        c.rect("mid_water", 480 - rw_s * 0.5, ry_s, rw_s, 2.2, "#FFE6B4", a=0.48)


def _draw_three_blue_domes(c: PlaceSceneCanvas) -> None:
    # Stepped dark-terracotta volcanic cliff base beneath Oia village
    c.path("mid_landmark", "M212,232L232,162Q358,136,480,124Q612,134,728,162L750,232Z", grad=lin_grad(480, 124, 480, 232, "#C48A74", "#70423C"))
    for bi in range(44):
        c.rect("mid_landmark", 242 + ((bi * 31) % 476), 160 + ((bi * 11) % 58), 9.0, 2.6, "#E2AC94" if bi % 2 else "#5A322C", a=0.34)

    # ICONIC OIA THREE BLUE DOMES cascading along the whitewashed caldera rim!
    domes = [
        (376.0, 152.0, 38.0, 42.0, 24.0, "#FAF6EE"),   # Left chapel dome
        (480.0, 126.0, 48.0, 52.0, 30.0, "#FFFFFF"),   # Center hero dome
        (586.0, 156.0, 36.0, 40.0, 22.0, "#FAF2EC"),   # Right chapel dome
    ]
    for dx, base_y, w_b, h_b, r_d, wcol in domes:
        # Whitewashed cylindrical drum / chapel cube
        c.rect("mid_landmark", dx - w_b * 0.5, base_y - h_b * 0.65, w_b, h_b * 0.72, grad=lin_grad(dx - w_b * 0.5, base_y - h_b, dx + w_b * 0.5, base_y, wcol, "#DDD2C8"))
        # Vibrant Aegean-cobalt dome hemisphere with sunlit rim highlight
        d_top = base_y - h_b * 0.65
        c.path("mid_landmark", f"M{dx - r_d},{d_top}Q{dx - r_d},{d_top - r_d * 1.15},{dx},{d_top - r_d * 1.2}Q{dx + r_d},{d_top - r_d * 1.15},{dx + r_d},{d_top}Z", grad=lin_grad(dx - r_d, d_top - r_d, dx + r_d, d_top, "#3688E0", "#164A94"))
        c.path("mid_landmark", f"M{dx - r_d * 0.72},{d_top - 4}Q{dx - r_d * 0.62},{d_top - r_d * 0.85},{dx - r_d * 0.2},{d_top - r_d * 0.98}", "#9CD2FF", a=0.45)
        # Crisp white rooftop cross crowning each dome
        c.rect("mid_landmark", dx - 1.1, d_top - r_d * 1.2 - 11, 2.2, 12, "#FFFFFF")
        c.rect("mid_landmark", dx - 4.4, d_top - r_d * 1.2 - 7.5, 8.8, 2.0, "#FFFFFF")
        # Glowing warm sanctuary arch window in white drum
        c.path("mid_landmark", f"M{dx - 6},{base_y - 4}L{dx - 6},{base_y - 16}Q{dx},{base_y - 24},{dx + 6},{base_y - 16}L{dx + 6},{base_y - 4}Z", "#263644")
        c.path("lit_night", f"M{dx - 4.6},{base_y - 5}L{dx - 4.6},{base_y - 15}Q{dx},{base_y - 22},{dx + 4.6},{base_y - 15}L{dx + 4.6},{base_y - 5}Z", "#FFE49C", a=0.90)

    # Iconic arched pink-trimmed Oia BELL-GABLE (kampos) between left & center domes
    bx_b, by_b = 426.0, 146.0
    c.rect("mid_landmark", bx_b - 13, by_b - 36, 26, 36, "#F4B4AC")
    c.rect("mid_landmark", bx_b - 11, by_b - 34, 22, 32, "#FFFFFF")
    for ox_b in (bx_b - 5, bx_b + 5):
        c.path("mid_landmark", f"M{ox_b - 3.6},{by_b - 14}L{ox_b - 3.6},{by_b - 24}Q{ox_b},{by_b - 29},{ox_b + 3.6},{by_b - 24}L{ox_b + 3.6},{by_b - 14}Z", "#243448")
        c.ellipse("mid_landmark", ox_b, by_b - 19, 2.2, 3.0, "#C49C4C")

    # Tiered cascading Oia cave houses filling the caldera cliffside (zero bare brown hill!)
    cave_rows = [
        # Lower cliff tier
        (236, 178, 52, 34, "#F4BAB0"), (290, 166, 50, 44, "#FFFFFF"), (342, 174, 48, 38, "#F8DEC0"),
        (392, 168, 46, 42, "#FFFFFF"), (440, 176, 44, 34, "#F6C8B8"), (486, 168, 48, 42, "#FFFFFF"),
        (536, 174, 46, 38, "#F6D4A6"), (584, 166, 50, 44, "#FFFFFF"), (636, 174, 52, 36, "#F2B6A8"),
        (690, 178, 42, 32, "#FFFFFF"),
        # Mid cliff tier nestled directly under Three Blue Domes
        (314, 152, 42, 24, "#F6D6AE"), (414, 148, 38, 22, "#FFFFFF"), (454, 142, 48, 28, "#F8CEC4"),
        (504, 148, 42, 24, "#FFFFFF"), (548, 152, 36, 22, "#F4B8AC"),
    ]
    for cx_h, cy_h, cw_h, ch_h, hcol in cave_rows:
        c.rect("mid_landmark", cx_h, cy_h, cw_h, ch_h, hcol, rx=2.2)
        c.rect("mid_landmark", cx_h - 1.5, cy_h - 2, cw_h + 3, 3.6, "#FFFFFF", rx=1.8)
        for wx_h in (cx_h + 8, cx_h + cw_h - 18):
            c.rect("mid_landmark", wx_h, cy_h + 7, 10, 10, "#245C9E")
            c.rect("lit_night", wx_h + 1.2, cy_h + 8.2, 7.6, 7.6, "#FFE29C", a=0.84)
        # Scattered cascading magenta bougainvillea clusters on Oia cliff terraces
        if int(cx_h) % 3 == 0:
            c.ellipse("mid_landmark", cx_h + cw_h * 0.5, cy_h - 1, 7.0, 3.4, "#2F643E", a=0.86)
            c.ellipse("mid_landmark", cx_h + cw_h * 0.5 + 2, cy_h, 4.8, 2.8, "#DE3A8A", a=0.92)
    # Winding white-marble cliffside donkey steps descending the caldera rim
    for st_i in range(6):
        c.rect("mid_landmark", 464 + st_i * 3, 186 + st_i * 4.2, 26, 2.4, "#FAF4EC", a=0.82)


def _draw_oia_terrace_and_bougainvillea(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT & RIGHT sun-bleached Oia cave-villa framing walls (blush rose & luminous whitewash!)
    for side, bx, bw, btop, w_hi, w_lo, shutter in [
        ("L", 6.0, 212.0, 82.0, "#FFFFFF", "#E4D8CE", "#2464B8"),
        ("R", 742.0, 212.0, 84.0, "#F8D2C6", "#DCAC9E", "#2464B8"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, w_hi, w_lo))
        for fi in range(48):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 198), btop + 8 + ((fi * 17) % 124), 4.6, 1.4, "#FFFFFF" if fi % 2 else "#B8A89E", a=0.32)
        # Signature softly rounded Cycladic parapet crown
        c.rect("mid_architecture", bx - 2, btop - 3, bw + 4, 5.5, "#FFFDF8", rx=2.8)
        for wy in (btop + 18, btop + 56):
            for wx in (bx + 26, bx + 92, bx + 158):
                c.rect("mid_architecture", wx - 11, wy, 9.5, 24, shutter)
                c.rect("mid_architecture", wx + 25.5, wy, 9.5, 24, shutter)
                for lv in range(4, 21, 5):
                    c.rect("mid_architecture", wx - 10, wy + lv, 7.5, 1.3, "#143E80", a=0.58)
                    c.rect("mid_architecture", wx + 26.5, wy + lv, 7.5, 1.3, "#143E80", a=0.58)
                c.rect("mid_architecture", wx, wy, 24, 24, "#263644")
                c.rect("lit_night", wx + 1.2, wy + 1.2, 21.6, 21.6, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 11.4, wy, 1.2, 24, "#FAF6EE")
                    c.rect(ln, wx, wy + 11.4, 24, 1.2, "#FAF6EE")
        # Arched cobalt doorway & glowing warm sunset terrace lantern
        dx_c = bx + bw * 0.5 - 16
        c.path("mid_architecture", f"M{dx_c},{gy}L{dx_c},{gy - 36}Q{dx_c + 16},{gy - 50},{dx_c + 32},{gy - 36}L{dx_c + 32},{gy}Z", shutter)
        c.ellipse("mid_architecture", dx_c + 24, gy - 20, 1.8, 1.8, "#E8C468")
        c.ellipse("lit_night", dx_c - 10, gy - 32, 3.0, 3.4, "#FFF4C4", a=0.96)
        c.glow_halo(dx_c - 10, gy - 32, 13, "#FFE498", "#F09C4C", 0.30)
        # Lush cascading magenta bougainvillea along roof parapet (zero window bleed!)
        for vi in range(20):
            vx_b = bx + 8 + ((vi * 11) % 196)
            vy_b = btop + 2 + (vi % 4) * 2.8
            c.ellipse("mid_architecture", vx_b, vy_b, 5.4, 3.8, "#2F643E", a=0.88)
            c.ellipse("mid_architecture", vx_b + 1.4, vy_b + 2.0, 3.8, 3.0, "#DE3A8A" if vi % 2 else "#B82870", a=0.92)

    # Whitewashed cliffside sunset parapet wall overlooking the caldera
    c.rect("near_street", 218, gy - 18, 524, 18, grad=lin_grad(218, gy - 18, 218, gy, "#FFFFFF", "#DDD4CC"))
    c.rect("near_street", 216, gy - 21, 528, 4.0, "#FFFDF8", rx=2.0)

    # Terracotta amphora planters with olive sprigs + white/cobalt sunset terrace bistro sets
    for px_a in (244, 412, 548, 716):
        c.ellipse("near_street", px_a, gy - 10, 7.6, 9.8, "#C66E4E")
        c.rect("near_street", px_a - 4.6, gy - 21, 9.2, 3.2, "#D8805E")
        for oi in (-4, 0, 4):
            c.ellipse("near_street", px_a + oi, gy - 25 + abs(oi) * 0.4, 3.8, 2.2, "#5E7C52")
    for tx_b in (314, 646):
        c.rect("near_street", tx_b - 1.2, gy - 18, 2.4, 18, "#2A445E")
        c.rect("near_street", tx_b - 12, gy - 20, 24, 3.2, "#FAF6EE", rx=1.4)
        for sd in (-1, 1):
            cx_ch = tx_b + sd * 18
            c.rect("near_street", cx_ch - 5, gy - 11, 10, 2.4, "#2464B8")
            c.rect("near_street", cx_ch + (3 if sd > 0 else -5), gy - 22, 2.2, 22, "#2464B8")
            c.rect("near_street", cx_ch + (-5 if sd > 0 else 3), gy - 11, 2.0, 11, "#1A4A8A")

    # Warm cream-marble Oia sunset terrace promenade with delicate white-gold mortar joints
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#F8F2E8", "#DED4C6"))
    stone_cols = ["#ECE2D4", "#DFD3C2", "#F4ECE0", "#D0C4B4"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 28 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 9) - 4
            c.rect("ground_surface", x_cur + 2.0, ry + 1.8, w - 4.0, 9.8, stone_cols[idx % len(stone_cols)], rx=2.6, a=0.88)
            c.rect("ground_surface", x_cur + 3.2, ry + 2.4, w - 6.4, 1.4, "#FFFFFF", a=0.30)
            x_cur += w
            idx += 1
    for i in range(620):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#FFFFFF" if i % 2 else "#8E7E70", a=0.22)


def build_oia() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gr/cyclades/oia",
        "Oia",
        "Santorini Sunset · Three Blue Domes · Bell-Gable · Caldera",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_caldera(c)
    _draw_three_blue_domes(c)
    _draw_oia_terrace_and_bougainvillea(c)
    return c.to_scene_dict()
