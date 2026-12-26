"""#128 Iceland · Reykjavik — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Hallgrimskirkja, Rainbow Street & Aurora (shard-03):
  - Deep Arctic dusk-to-starlight sky crowned at Blue Hour by sweeping,
    undulating emerald, mint, teal & violet AURORA BOREALIS ribbons dancing
    above crisp twinkling stars & crescent moon!
  - Far horizon: Snow-dusted flat-topped Mount Esja across Faxafloi Bay
    reflecting soft polar sunset rose & emerald aurora shimmer
  - Hero landmark: Unmistakable soaring stepped basalt-column spire of
    HALLGRIMSKIRKJA centered at cx=480 with symmetrical stepped organ-pipe
    wings, tall glowing lancet nave portal & crisp clock dial
  - Flanking Reykjavik corrugated-iron Nordic houses painted vibrant fjord
    blue, crimson red, mustard ochre & seafoam mint with steep gabled roofs,
    warm sunlit timber trim, glowing sash windows & cozy cafe/bookshop bays
  - Foreground: Iconic rainbow-painted Skolavordustigur street stripes
    (red, orange, yellow, green, blue, violet!) leading across granite flags
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_aurora_and_esja(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#0E1C36", "#E8A690", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        62,
        PLACE_VB_W,
        134,
        grad=lin_grad(0, 62, 0, 196, "#5C4E78", "#FFDAB4", 0.0, 0.30),
    )
    c.ellipse(
        "sky_haze",
        480,
        132,
        248,
        104,
        grad=rad_grad(480, 132, 248, "#FFF0D4", "#B86E78", 0.38, 0.0),
    )
    # Subtle polar twilight cirrus & twinkling Arctic stars
    c.cirrus_streak(196, 26, 178, 2.8, "#D4F0EC", 0.22)
    c.cirrus_streak(736, 22, 184, 3.0, "#E4C8EC", 0.22)
    mx, my = 864.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#E2FFF4", "#8CE4C8", 0.26)
    for i in range(42):
        sx = 18 + ((i * 223 + (i % 5) * 41 + 17) % 924)
        sy = 6 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 66)
        r = 1.4 if i % 4 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF8E6", a=0.86 if i % 2 else 0.50)

    # MAGICAL UNDULATING AURORA BOREALIS (Northern Lights!) sweeping across Blue Hour sky!
    aurora_ribbons = [
        ("M60,82Q240,26,420,66Q620,104,880,30L880,58Q620,126,420,90Q240,52,60,104Z", "#3EF0B0", 0.28),
        ("M104,70Q280,18,460,54Q660,92,850,18L850,40Q660,112,460,72Q280,38,104,90Z", "#78FFD4", 0.22),
        ("M148,54Q340,10,540,42Q710,70,836,12L836,28Q710,84,540,56Q340,26,148,68Z", "#B286F8", 0.16),
    ]
    for d_str, col_a, al in aurora_ribbons:
        c.path("lit_night", d_str, col_a, a=al)
    # Soft vertical luminous aurora curtain rays
    for ri in range(18):
        rx_a = 140 + ri * 40
        ry_a = 38 + (ri % 5) * 8
        c.poly("lit_night", [(rx_a - 4, ry_a), (rx_a + 4, ry_a), (rx_a + 9, ry_a + 42), (rx_a - 9, ry_a + 42)], "#5EFFC4" if ri % 2 else "#9C84F8", a=0.10)

    # Distant snow-dusted flat-topped MOUNT ESJA across Faxafloi Bay!
    c.poly(
        "far_horizon",
        [(0, 186), (0, 146), (112, 126), (236, 124), (344, 140), (480, 152), (618, 134), (732, 118), (856, 122), (960, 144), (960, 186)],
        grad=lin_grad(0, 118, 0, 186, "#586886", "#828CA4"),
    )
    # Crisp snow-dusted glacial plateau caps along Mount Esja
    for sx_e, sy_e, sw_e in [(112, 126, 124), (618, 134, 112), (732, 118, 124)]:
        c.poly("far_horizon", [(sx_e, sy_e), (sx_e + sw_e, sy_e - 2), (sx_e + sw_e - 12, sy_e + 12), (sx_e + 16, sy_e + 10)], "#EBF2F8", a=0.72)

    # Shimmering dark-slate Faxafloi Bay reflecting aurora & sunset glow
    c.rect("mid_water", 0, 182, PLACE_VB_W, 50, grad=lin_grad(0, 182, 0, 232, "#203E58", "#122436"))
    for gi in range(118):
        gx_w = 220 + ((gi * 49) % 520)
        gy_w = 188 + ((gi * 5) % 28)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 5, 1.2, "#B6D6E8" if gi % 2 else "#FFE2A8", a=0.32)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 9 + (gi % 3) * 5, 1.1, "#6EF4C2" if gi % 4 else "#FFD894", a=0.22)


def _draw_hallgrimskirkja(c: PlaceSceneCanvas) -> None:
    # HERO LANDMARK: HALLGRIMSKIRKJA stepped basalt-column spire (cx=480, y=14..206!)
    cx = 480.0
    base_y = 208.0
    # Symmetrical stepped concrete organ-pipe basalt columns (7 steps each flank!)
    for step_i in range(7):
        off_x = 86.0 - step_i * 11.2
        col_w = 11.6
        col_h = 34.0 + step_i * 19.0
        top_y = base_y - col_h
        for side in (-1, 1):
            x_c = cx + side * off_x - (col_w * 0.5)
            col_hi = "#F2F0EC" if side == -1 else "#CFD4DC"
            col_lo = "#D4D8DE" if side == -1 else "#A4AAB8"
            c.rect("mid_landmark", x_c, top_y, col_w, col_h, grad=lin_grad(x_c, top_y, x_c + col_w, top_y, col_hi, col_lo))
            # Crisp dark vertical shadow groove & horizontal architectural formwork ribs on each basalt column
            c.rect("mid_landmark", x_c + (col_w - 1.4 if side == -1 else 0), top_y, 1.4, col_h, "#8E96A4", a=0.58)
            c.rect("mid_landmark", x_c, top_y, col_w, 2.2, "#FFFFFF", a=0.80)
            for ry_c in range(int(top_y + 12), int(base_y - 6), 14):
                c.rect("mid_landmark", x_c + 1.0, ry_c, col_w - 2.0, 1.0, "#7E8898", a=0.35)
    # Central soaring main belltower spire tapering sharply to pinnacle cross!
    c.rect("mid_landmark", cx - 14, 44, 28, base_y - 44, grad=lin_grad(cx - 14, 44, cx + 14, 44, "#F8F6F2", "#BFC6D2"))
    c.poly("mid_landmark", [(cx - 14, 44), (cx, 16), (cx + 14, 44)], grad=lin_grad(cx - 14, 16, cx + 14, 44, "#FFFFFF", "#B8C0CE"))
    # Slender rooftop cross finial
    c.rect("mid_landmark", cx - 0.9, 6, 1.8, 12, "#E8ECF2")
    c.rect("mid_landmark", cx - 3.6, 9, 7.2, 1.6, "#E8ECF2")
    # Iconic tall glowing arched sanctuary window & dark belfry clock dial
    c.path("mid_landmark", f"M{cx - 6.8},{base_y}L{cx - 6.8},{base_y - 52}Q{cx},{base_y - 68},{cx + 6.8},{base_y - 52}L{cx + 6.8},{base_y}Z", "#263442")
    c.path("lit_night", f"M{cx - 5.2},{base_y - 2}L{cx - 5.2},{base_y - 50}Q{cx},{base_y - 64},{cx + 5.2},{base_y - 50}L{cx + 5.2},{base_y - 2}Z", "#FFE6A4", a=0.90)
    c.glow_halo(cx, base_y - 28, 18, "#FFE6A4", "#E69E52", 0.30)
    for ln in ("mid_landmark", "lit_night"):
        c.rect(ln, cx - 0.8, base_y - 60, 1.6, 58, "#38424C")
        for ry_w in (base_y - 18, base_y - 34, base_y - 48):
            c.rect(ln, cx - 5.8, ry_w, 11.6, 1.2, "#38424C")
    # Minimal round tower clock face (dark hands crisp day & night!)
    cy_cl = 82.0
    c.ellipse("mid_landmark", cx, cy_cl, 7.2, 7.2, "#3A4452")
    c.ellipse("mid_landmark", cx, cy_cl, 5.6, 5.6, "#FAF6EE")
    c.ellipse("lit_night", cx, cy_cl, 5.6, 5.6, "#FFF2C8", a=0.95)
    for ln in ("mid_landmark", "lit_night"):
        c.rect(ln, cx - 0.6, cy_cl - 3.8, 1.2, 4.2, "#1E2228")
        c.rect(ln, cx, cy_cl - 0.5, 3.8, 1.0, "#1E2228")
    # Upper narrow belfry louver slits
    for ly_s in (52, 62):
        c.rect("mid_landmark", cx - 5.0, ly_s, 3.0, 7.5, "#36404E")
        c.rect("mid_landmark", cx + 2.0, ly_s, 3.0, 7.5, "#36404E")


def _draw_corrugated_houses_and_rainbow_street(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Colorful Reykjavik corrugated-iron Nordic houses flanking the plaza!
    houses = [
        (6.0, 112.0, 88.0, "#2C648E", "#1C4464", "#D84246"),    # Fjord blue
        (118.0, 108.0, 96.0, "#D8A83C", "#AC7E22", "#1E4658"),  # Mustard ochre
        (734.0, 108.0, 94.0, "#B83B3F", "#84262A", "#F4EFE4"),  # Nordic crimson
        (842.0, 112.0, 86.0, "#3A8074", "#24584E", "#E6B442"),  # Seafoam teal
    ]
    for bx, bw, btop, c_hi, c_lo, trim_col in houses:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, c_hi, c_lo))
        # Iconic crisp vertical corrugated-iron siding ribs!
        for rx_i in range(6, int(bw - 4), 6):
            c.rect("mid_architecture", bx + rx_i, btop + 2, 1.2, gy - btop - 4, "#FFFFFF" if rx_i % 12 else "#1A222A", a=0.14)
        # Steep Nordic gabled roof with crisp white eaves fascia & snow rim!
        c.poly("mid_architecture", [(bx - 5, btop), (bx + bw * 0.5, btop - 32), (bx + bw + 5, btop)], grad=lin_grad(bx, btop - 32, bx, btop, "#384452", "#202832"))
        c.poly("mid_architecture", [(bx - 6, btop), (bx + bw * 0.5, btop - 34), (bx + bw * 0.5, btop - 30), (bx - 2, btop + 2)], "#F2F6FA")
        c.poly("mid_architecture", [(bx + bw + 6, btop), (bx + bw * 0.5, btop - 34), (bx + bw * 0.5, btop - 30), (bx + bw + 2, btop + 2)], "#DCE4EE")
        # Cozy roof dormer window & chimney
        c.rect("mid_architecture", bx + 16, btop - 32, 12, 18, "#4A5462")
        dx_a = bx + bw * 0.5 - 11
        c.rect("mid_architecture", dx_a, btop - 18, 22, 14, "#FAF6EE")
        c.rect("mid_architecture", dx_a + 3, btop - 15, 16, 10, "#243240")
        c.rect("lit_night", dx_a + 4, btop - 14, 14, 8, "#FFE29C", a=0.80)
        # White-framed Nordic windows with warm glowing interiors
        for wy in (btop + 18, btop + 56):
            for wx in (bx + 16, bx + bw - 48):
                c.rect("mid_architecture", wx - 2.5, wy - 2.5, 37, 29, "#FFFFFF")
                c.rect("mid_architecture", wx, wy, 32, 24, "#243240")
                c.rect("lit_night", wx + 1.2, wy + 1.2, 29.6, 21.6, "#FFE29C", a=0.82)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 15.2, wy, 1.5, 24, "#FAF6EE")
                    c.rect(ln, wx, wy + 11.4, 32, 1.3, "#FAF6EE")
        # Ground-floor cozy café / bookshop doorway & Nordic brass sconce
        c.rect("mid_architecture", bx + bw * 0.5 - 14, gy - 42, 28, 42, trim_col)
        c.rect("mid_architecture", bx + bw * 0.5 - 9, gy - 36, 18, 16, "#243240")
        c.rect("lit_night", bx + bw * 0.5 - 8, gy - 35, 16, 14, "#FFE6A4", a=0.88)
        for sx_d in (-20, 20):
            c.ellipse("near_street", bx + bw * 0.5 + sx_d, gy - 28, 2.2, 2.6, "#FFF4CE")
            c.ellipse("lit_night", bx + bw * 0.5 + sx_d, gy - 28, 2.6, 3.0, "#FFE498", a=0.92)
            c.glow_halo(bx + bw * 0.5 + sx_d, gy - 28, 10, "#FFE090", "#E89242", 0.24)
    # Iconic Nordic wooden benches & dwarf-pine planters flanking Hallgrimskirkja plaza
    for plx in (242, 326, 634, 718):
        c.rect("near_street", plx - 5.2, gy - 12, 10.4, 12, "#5A4E44")
        c.poly("near_street", [(plx - 8, gy - 12), (plx, gy - 32), (plx + 8, gy - 12)], "#2C5642")
        c.poly("near_street", [(plx - 6, gy - 22), (plx, gy - 38), (plx + 6, gy - 22)], "#3E7254")
        c.ellipse("near_street", plx - 1, gy - 36, 3.2, 1.8, "#F2F6FA", a=0.82)
    # Gentle drifting Reykjavik snowflakes at Blue Hour!
    for sni in range(36):
        snx = 18 + ((sni * 197 + (sni // 3) * 43) % 924)
        sny = 12 + ((sni * 61 + (sni % 5) * 29) % 192)
        c.ellipse("near_street", snx, sny, 1.2 if sni % 3 else 1.7, 1.2 if sni % 3 else 1.7, "#F4F8FC", a=0.62)

    # Low stone Reykjavik plaza curb & warm Nordic iron globe lamps
    c.rect("near_street", 226, gy - 12, 508, 12, "#8C929C")
    c.rect("near_street", 224, gy - 15, 512, 3.4, "#E8ECF2")
    for lx in (284, 392, 568, 676):
        c.rect("near_street", lx - 1.5, 162, 3.0, gy - 162, "#222A32")
        c.ellipse("near_street", lx, 159, 4.4, 4.4, "#FFF6DA")
        c.ellipse("lit_night", lx, 159, 5.0, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 159, 16, "#FFE498", "#F0A252", 0.30)
        c.poly("lit_night", [(lx - 7, 164), (lx + 7, 164), (lx + 26, gy + 26), (lx - 26, gy + 26)], "#FFD888", a=0.14)

    # Wet basalt Icelandic paving flags on outer flanks
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#6E7480", "#424652"))
    stone_cols = ["#7E8492", "#5E6470", "#8E94A0", "#525864"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 9
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.0, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#ECEFF4", a=0.22)
            x_cur += w
            idx += 1

    # ICONIC SKOLAVORDUSTIGUR RAINBOW STREET leading straight to Hallgrimskirkja!
    rainbow = ["#E04648", "#F28B30", "#F6CE3C", "#42A866", "#3680CC", "#7E52AC"]
    bw_top = 42.0
    bw_bot = 82.0
    for ri, rcol in enumerate(rainbow):
        tx0 = 480.0 - 3 * bw_top + ri * bw_top
        tx1 = tx0 + bw_top
        bx0 = 480.0 - 3 * bw_bot + ri * bw_bot
        bx1 = bx0 + bw_bot
        c.poly("ground_surface", [(tx0, gy), (tx1, gy), (bx1, 320), (bx0, 320)], rcol, a=0.86)
        # Subtle painted asphalt grain across rainbow stripe
        c.poly("ground_surface", [(tx0, gy), (tx1, gy), (bx1, gy + 10), (bx0, gy + 10)], "#FFFFFF", a=0.14)

    for i in range(600):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F0F4F8" if i % 2 else "#262A34", a=0.18)


def build_reykjavik() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "is/reykjavik",
        "Reykjavík",
        "Hallgrímskirkja · Rainbow Street · Aurora Borealis · Mount Esja",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_aurora_and_esja(c)
    _draw_hallgrimskirkja(c)
    _draw_corrugated_houses_and_rainbow_street(c)
    return c.to_scene_dict()
