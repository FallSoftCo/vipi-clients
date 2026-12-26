"""#029 The Loop, Chicago, Illinois, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x State & Lake Loop Canyon editorial craft:
  - Golden-hour amber canyon glow with distant Willis Tower & Board of Trade Art Deco crown
    receding down the State Street corridor between warm terracotta & limestone towers
  - Unmistakable riveted dark-steel elevated 'L' viaduct with diagonal truss bracing,
    H-columns, timber ties & warm glowing under-track soffit lamps
  - Sleek corrugated silver CTA elevated train (3-car consist) gliding unobstructed across
    the canyon with Blue/Brown route plaque, lit cabin interiors, twin headlights & tail glow
  - Iconic Beaux-Arts CHICAGO Theatre rising on State & Lake: arched garlanded triumphal
    window, copper cresting, cantilevered bulb-lit marquee & soaring crimson vertical blade
    sign spelling CHICAGO in crisp lineless geometric letterforms
  - Left Louis Sullivan-inspired oxblood terracotta & cast-iron arcade building + right
    buff-limestone corner office, STATE/LAKE 'L' entrance signboard & double-globe lamps
  - Rain-kissed State Street asphalt with crisp crosswalk bars & shimmering vertical
    reflections of the marquee, blade sign, soffit lamps & vintage streetlamps!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_canyon_skyline(c: PlaceSceneCanvas) -> None:
    # Moody twilight Loop canyon sky fading down into warm golden-amber horizon glow
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#454D78", "#DF8B68", 1.0, 1.0))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 140, grad=lin_grad(0, 56, 0, 196, "#E59472", "#FFE2B2", 0.0, 0.86))
    for sx0, sw, a_s in ((348, 72, 0.16), (446, 54, 0.10)):
        c.poly("sky_haze", [(sx0, 0), (sx0 + sw, 0), (sx0 + sw + 130, 196), (sx0 + 105, 196)], grad=lin_grad(sx0, 0, sx0 + 120, 196, "#FFEAB8", "#FFE2A6", a_s, 0.0))
    c.cirrus_streak(416, 24, 210, 4.0, "#FFE4C8", 0.30)
    c.cirrus_streak(760, 18, 170, 3.4, "#FCD2C6", 0.24)
    c.cumulus_bank(418, 62, 188, 22, "#927EA2", "#CE8E98", "#FDE0B6", a=0.40, seed=3)
    # Quadratic-Bezier crescent moon (zero cutout disc!) & 14 evening stars
    mx, my = 478.0, 30.0
    c.path("sky_haze", f"M{_r(mx - 2)},{_r(my - 8.5)}Q{_r(mx + 9.5)},{_r(my - 2)},{_r(mx - 1.5)},{_r(my + 8.5)}Q{_r(mx + 3.6)},{_r(my + 0.4)},{_r(mx - 2)},{_r(my - 8.5)}Z", fill="#FFF4D8", a=0.88)
    for si in range(14):
        sx = 290 + ((si * 67 + si * si * 7) % 260)
        sy = 8 + ((si * 29) % 44)
        c.ellipse("lit_night", sx, sy, 0.8 + (si % 2) * 0.5, 0.8 + (si % 2) * 0.5, "#FFF6DC", a=0.52 + (si % 3) * 0.14)

    # ===== Deep Canyon Backdrop Towers receding down State Street =====
    base_y = 228.0
    for tx, tw, th, col in [(286, 42, 162, "#5E6B84"), (332, 36, 134, "#6A7690"), (456, 38, 146, "#5C6880"), (534, 32, 140, "#626E88")]:
        c.rect("far_horizon", tx, base_y - th, tw, th, col, a=0.86)
        c.rect("far_horizon", tx, base_y - th, 2.2, th, "#FCD8B6", a=0.36)
        for mx_m in range(int(tx + 8), int(tx + tw - 4), 9):
            c.rect("far_horizon", mx_m, base_y - th + 4, 0.8, th - 10, "#96B0CE", a=0.22)
        for wy in range(int(base_y - th + 9), int(base_y - 24), 9):
            if (tx + wy) % 5 == 0:
                continue
            cols = max(2, int((tw - 6) // 8))
            cw = (tw - 8) / cols
            for ci in range(cols):
                if (tx + wy + ci * 7) % 3 == 0:
                    continue
                c.rect("lit_night", tx + 4 + ci * cw, wy, cw - 2.0, 2.4, "#FFE094" if (ci + wy) % 2 == 0 else "#A8DCE8", a=0.62)

    # ===== Iconic CARBIDE & CARBON BUILDING (dark-green terracotta + gleaming 24k GOLD crown!) =====
    cbx, cbw, cbh = 496.0, 32.0, 168.0
    c.rect("far_horizon", cbx, base_y - cbh, cbw, cbh, "#1E3B33")
    c.rect("far_horizon", cbx, base_y - cbh, 2.0, cbh, "#4A7E6E", a=0.45)
    c.rect("far_horizon", cbx + 5, base_y - cbh - 20, cbw - 10, 20, grad=lin_grad(cbx + 5, base_y - cbh - 20, cbx + cbw - 5, base_y - cbh, "#FFE47A", "#B4801E"))
    c.poly("far_horizon", [(cbx + 9, base_y - cbh - 20), (cbx + cbw * 0.5, base_y - cbh - 32), (cbx + cbw - 9, base_y - cbh - 20)], "#F2C44E")
    c.rect("far_horizon", cbx + cbw * 0.5 - 0.8, base_y - cbh - 40, 1.6, 9, "#FFE888")
    c.glow_halo(cbx + cbw * 0.5, base_y - cbh - 16, 22, "#FFE88E", "#E89A2E", 0.36)
    for wy in range(int(base_y - cbh + 8), int(base_y - 26), 11):
        c.rect("lit_night", cbx + 5, wy, 6, 2.6, "#FFE096", a=0.72)
        c.rect("lit_night", cbx + 21, wy, 6, 2.6, "#A8E6F2", a=0.68)

    # Distant Willis Tower (bundled dark-bronze tubes + twin white antennas)
    wx = 398.0
    for dx, bw, bh in [(-18, 14, 128), (-6, 14, 174), (6, 14, 152), (16, 12, 114)]:
        c.rect("far_horizon", wx + dx, base_y - bh, bw, bh, "#2F3440", a=0.90)
        c.rect("far_horizon", wx + dx, base_y - bh, 1.8, bh, "#808698", a=0.38)
    for ax in (wx - 3.0, wx + 4.5):
        c.rect("far_horizon", ax - 1.0, base_y - 196, 2.0, 24, "#EBE4DC")
        c.ellipse("lit_night", ax, base_y - 197, 2.0, 2.0, "#FF4E42")
        c.glow_halo(ax, base_y - 197, 10, "#FF6E58", "#E84434", 0.42)

    # Distant Chicago Board of Trade Art Deco stepped limestone crown + Ceres silhouette
    bx = 446.0
    c.rect("far_horizon", bx - 16, base_y - 134, 32, 134, "#747A88", a=0.88)
    c.rect("far_horizon", bx - 12, base_y - 148, 24, 14, "#848A98", a=0.88)
    c.poly("far_horizon", [(bx - 11, base_y - 148), (bx + 11, base_y - 148), (bx + 6, base_y - 158), (bx - 6, base_y - 158)], "#525E70")
    c.rect("far_horizon", bx - 1.4, base_y - 165, 2.8, 7.5, "#E8D292")


def _draw_elevated_l_and_cta_train(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    deck_y = 152.0
    deck_h = 16.0

    # ===== Riveted Dark-Steel Elevated 'L' Viaduct spanning the entire Loop =====
    # Heavy H-columns anchored cleanly into sidewalk curbs (clear of marquee & friends)
    for cx in (148.0, 326.0, 514.0, 912.0):
        c.rect("mid_landmark", cx - 5.5, deck_y + deck_h - 1, 11, gy - (deck_y + deck_h) + 2, "#282D34")
        c.rect("mid_landmark", cx - 5.5, deck_y + deck_h - 1, 2.4, gy - (deck_y + deck_h) + 2, "#545C66")
        c.rect("mid_landmark", cx - 8.5, deck_y + deck_h - 2, 17, 6.5, "#343B44")
        # Angled knee braces supporting steel box girder
        c.beam("mid_landmark", cx - 5, deck_y + deck_h + 18, cx - 22, deck_y + deck_h, 3.0, "#343B44")
        c.beam("mid_landmark", cx + 5, deck_y + deck_h + 18, cx + 22, deck_y + deck_h, 3.0, "#343B44")
        # Concrete pier base plinth
        c.rect("mid_landmark", cx - 7.5, gy - 8, 15, 9, "#6E6C68")

    # Main riveted horizontal steel girder & upper rail guard
    c.rect(
        "mid_landmark",
        0,
        deck_y,
        PLACE_VB_W,
        deck_h,
        grad=lin_grad(0, deck_y, 0, deck_y + deck_h, "#464E58", "#23282E"),
    )
    c.rect("mid_landmark", 0, deck_y - 2.0, PLACE_VB_W, 2.6, "#66707C")
    c.rect("mid_landmark", 0, deck_y + deck_h - 2.0, PLACE_VB_W, 2.2, "#1A1E24")
    # Diagonal Pratt truss cross-bracing bays & rivet ticks along girder
    for tx in range(0, 960, 26):
        c.beam("mid_landmark", tx, deck_y + 2, tx + 26, deck_y + deck_h - 2, 1.5, "#2C333B")
        c.beam("mid_landmark", tx + 26, deck_y + 2, tx, deck_y + deck_h - 2, 1.5, "#3C444E")
        c.rect("mid_landmark", tx + 1, deck_y + 3, 1.6, 1.6, "#6E7884", a=0.65)
        c.rect("mid_landmark", tx + 13, deck_y + deck_h - 4.5, 1.6, 1.6, "#6E7884", a=0.65)

    # Warm incandescent under-track soffit lamps lighting the damp canyon street ONLY
    for lx in (306, 386, 466, 528):
        c.rect("mid_landmark", lx - 3.2, deck_y + deck_h - 1, 6.4, 3.0, "#2E3238")
        c.ellipse("mid_landmark", lx, deck_y + deck_h + 2.2, 2.6, 1.8, "#FFF2C8")
        c.glow_halo(lx, deck_y + deck_h + 4, 22, "#FFD67E", "#E88234", 0.40)
        c.poly(
            "lit_night",
            [(lx - 8, deck_y + deck_h + 2), (lx + 8, deck_y + deck_h + 2), (lx + 34, gy + 16), (lx - 34, gy + 16)],
            grad=lin_grad(lx, deck_y + deck_h + 2, lx, gy + 16, "#FFDA82", "#FFDA82", 0.14, 0.0),
        )

    # ===== Sleek Corrugated Silver 4-Car CTA Elevated 'L' Train (100% clear of CHICAGO sign!) =====
    car_w, car_h, train_y, gap, start_x = 66.0, 26.0, deck_y - 27.5, 4.0, 266.0
    for ci in range(4):
        cx = start_x + ci * (car_w + gap)
        for bx in (cx + 14, cx + car_w - 14):
            c.rect("mid_landmark", bx - 9, train_y + car_h - 2, 18, 4.5, "#1E2228")
            c.ellipse("mid_landmark", bx - 5, train_y + car_h + 1.2, 3.2, 3.2, "#3A404A")
            c.ellipse("mid_landmark", bx + 5, train_y + car_h + 1.2, 3.2, 3.2, "#3A404A")
        c.rect("mid_landmark", cx, train_y, car_w, car_h, grad=lin_grad(cx, train_y, cx, train_y + car_h, "#F0F2F4", "#9AA2AC"), rx=2.6)
        c.rect("mid_landmark", cx + 2, train_y - 2.4, car_w - 4, 3.2, "#CFD4DA", rx=1.6)
        for fy in (train_y + 16.5, train_y + 19.5, train_y + 22.5):
            c.rect("mid_landmark", cx + 2, fy, car_w - 4, 0.9, "#7C848E", a=0.55)
        c.rect("mid_landmark", cx + 1, train_y + 13.5, car_w - 2, 2.2, "#00A1DE")
        if ci < 3:
            c.rect("mid_landmark", cx + car_w, train_y + 3, gap, car_h - 4, "#2A2E34")
        for wi in range(4):
            wx_c = cx + 5 + wi * 15.0
            c.rect("mid_landmark", wx_c, train_y + 5.2, 11.4, 7.2, "#2C3440", rx=1.0)
            c.rect("lit_night", wx_c + 0.7, train_y + 5.8, 10.0, 6.0, "#FFDC88", a=0.95)
            if (ci + wi) % 2 == 0:
                c.ellipse("lit_night", wx_c + 5.7, train_y + 9.0, 1.9, 1.9, "#4B3B3A", a=0.65)
        if ci == 3:
            c.rect("mid_landmark", cx + car_w - 4.4, train_y + 1.5, 4.4, 22, "#242A32", rx=1.0)
            c.rect("lit_night", cx + car_w - 3.8, train_y + 3.2, 3.2, 2.6, "#5CE0FF", a=0.95)
            c.ellipse("lit_night", cx + car_w + 0.5, train_y + 19.0, 2.2, 2.2, "#FFF8DC")
            c.glow_halo(cx + car_w + 4, train_y + 19.0, 14, "#FFF2B6", "#FFC662", 0.54)
        if ci == 0:
            c.ellipse("lit_night", cx - 0.5, train_y + 18.8, 2.2, 2.2, "#FF4A3E")
            c.glow_halo(cx - 2, train_y + 18.8, 10, "#FF6454", "#C82824", 0.45)


def _draw_chicago_letter(c: PlaceSceneCanvas, ch: str, cx: float, y: float, col: str) -> None:
    """Crisp lineless geometric block letterforms for the vertical CHICAGO blade sign."""
    w, h, t = 11.0, 11.0, 2.5
    x = cx - w * 0.5
    if ch == "C":
        c.rect("mid_architecture", x, y, w, t, col)
        c.rect("mid_architecture", x, y, t, h, col)
        c.rect("mid_architecture", x, y + h - t, w, t, col)
    elif ch == "H":
        c.rect("mid_architecture", x, y, t, h, col)
        c.rect("mid_architecture", x + w - t, y, t, h, col)
        c.rect("mid_architecture", x, y + h * 0.5 - t * 0.5, w, t, col)
    elif ch == "I":
        c.rect("mid_architecture", cx - t * 0.6, y, t * 1.2, h, col)
        c.rect("mid_architecture", cx - 4.0, y, 8.0, 1.8, col)
        c.rect("mid_architecture", cx - 4.0, y + h - 1.8, 8.0, 1.8, col)
    elif ch == "A":
        c.poly("mid_architecture", [(cx - 1.2, y), (cx + 1.2, y), (x + w, y + h), (x + w - 2.6, y + h)], col)
        c.poly("mid_architecture", [(cx - 1.2, y), (cx + 1.2, y), (x + 2.6, y + h), (x, y + h)], col)
        c.rect("mid_architecture", x + 2.0, y + h * 0.58, w - 4.0, 2.0, col)
    elif ch == "G":
        c.rect("mid_architecture", x, y, w, t, col)
        c.rect("mid_architecture", x, y, t, h, col)
        c.rect("mid_architecture", x, y + h - t, w, t, col)
        c.rect("mid_architecture", x + w - t, y + h * 0.48, t, h * 0.52, col)
        c.rect("mid_architecture", cx - 0.5, y + h * 0.48, w * 0.55, 2.1, col)
    elif ch == "O":
        c.rect("mid_architecture", x, y, w, t, col)
        c.rect("mid_architecture", x, y + h - t, w, t, col)
        c.rect("mid_architecture", x, y, t, h, col)
        c.rect("mid_architecture", x + w - t, y, t, h, col)


def _draw_chicago_theatre_and_neighbors(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y

    # ===== Left Block: Louis Sullivan-Inspired Oxblood Terracotta Department Store =====
    lx, lw, lt = 0.0, 276.0, 32.0
    c.rect(
        "mid_architecture",
        lx,
        lt,
        lw,
        gy - lt,
        grad=lin_grad(lx, lt, lx + lw, lt, "#A64F3C", "#7D392C"),
    )
    # Ornate projecting dark-bronze cornice with gilded dentils
    c.cornice_dentils("mid_architecture", lx, lt, lw, 14, "#4C2924", "#D89A68", "#2B1616")
    # Subtle offset masonry texture blocks + ornate Sullivan cast-iron corner filigree dots
    for i in range(44):
        bx = 8 + ((i * 53 + i * i * 7) % 256)
        by = 50 + ((i * 31 + i * i * 5) % 116)
        c.rect("mid_architecture", bx, by, 12 + (i % 3) * 4, 4.2, "#BA624C" if i % 2 == 0 else "#6E3126", a=0.28)
    # Iconic Marshall Field's / Macy's emerald-bronze corner clock (hands crisp day & night!)
    ckx, cky = 276.0, 162.0
    c.rect("ground_surface", ckx - 14, cky - 3, 14, 6, "#2E5448")
    c.ellipse("ground_surface", ckx + 2, cky, 9.5, 9.5, "#366354")
    c.ellipse("ground_surface", ckx + 2, cky, 7.6, 7.6, "#FAF2DE")
    c.ellipse("lit_night", ckx + 2, cky, 7.0, 7.0, "#FFF2C0", a=0.94)
    for ln in ("ground_surface", "lit_night"):
        c.rect(ln, ckx + 1.5, cky - 5.2, 1.0, 5.6, "#24262A")
        c.beam(ln, ckx + 2, cky, ckx + 5.8, cky + 1.8, 0.95, "#24262A")
    c.glow_halo(ckx + 2, cky, 18, "#FFE694", "#E89A34", 0.34)
    # Classic wide "Chicago windows" (central plate + narrow flanking vents) inside dark-green piers
    for row in range(3):
        wy = 58.0 + row * 38.0
        for col_i in range(4):
            wx_c = 18.0 + col_i * 62.0
            c.rect("mid_architecture", wx_c - 2, wy - 2, 50, 26, "#4A221C")
            c.rect("mid_architecture", wx_c, wy, 46, 22, "#2B3844")
            c.rect("lit_night", wx_c + 1, wy + 1, 44, 20, "#FFCF78" if (row + col_i) % 3 != 0 else "#9ED4E0", a=0.72)
            # Re-draw crisp vertical Chicago window mullions inside lit_night for sharp Blue Hour
            for mx in (wx_c + 11, wx_c + 34):
                c.rect("mid_architecture", mx, wy, 1.8, 22, "#283038")
                c.rect("lit_night", mx, wy, 1.8, 22, "#283038", a=0.92)
    # Ground-floor dark verdigris cast-iron arcade & warm glowing boutique display windows
    c.rect("mid_architecture", 0, 174, lw, 58, "#2C423A")
    c.rect("mid_architecture", 0, 170, lw, 5.5, "#4E6B5E")
    # Ornate cast-iron botanical spandrel medallions above Sullivan arcade arches
    for ai in range(3):
        ax = 16 + ai * 84
        for fx_s in (ax + 12, ax + 34, ax + 56):
            c.ellipse("mid_architecture", fx_s, 179.0, 3.2, 2.2, "#5E8674", a=0.72)
        c.arch_win("mid_architecture", ax, 182, 68, 48, "#232C32")
        c.arch_win("lit_night", ax + 3, 186, 62, 42, "#FFD27C", a=0.80)
        for px_l in (ax + 20, ax + 48):
            c.rect("mid_architecture", px_l - 0.6, 186, 1.2, 12, "#2A1F1D")
            c.ellipse("mid_architecture", px_l, 198, 4.2, 2.6, "#FFF2C6")
            c.rect("lit_night", px_l - 0.6, 186, 1.2, 12, "#2A1F1D", a=0.88)
        c.scalloped_awning("mid_architecture", ax - 4, 176, 76, 10, 8, "#2E5448", "#EFE4CE", "#1B1618")

    # ===== Center-Right Hero: Iconic Beaux-Arts CHICAGO Theatre (State & Lake!) =====
    tx, tw, tt = 582.0, 232.0, 24.0
    c.rect(
        "mid_architecture",
        tx,
        tt,
        tw,
        gy - tt,
        grad=lin_grad(tx, tt, tx + tw, tt, "#EFE2CC", "#CBB79A"),
    )
    # Patinated verdigris copper cresting & grand Beaux-Arts cornice
    c.rect("mid_architecture", tx + 10, tt - 8, tw - 20, 8, "#4C7E76", rx=2.0)
    c.cornice_dentils("mid_architecture", tx - 4, tt, tw + 8, 16, "#DFCFB6", "#FFF4DF", "#4A3A36")
    # Fluted Corinthian limestone pilasters framing the grand triumphal arch + soft warm uplights
    for px_p in (tx + 12, tx + 34, tx + tw - 48, tx + tw - 26):
        c.rect("mid_architecture", px_p, tt + 18, 14, 142, "#E4D4BA")
        c.rect("mid_architecture", px_p + 10, tt + 18, 4, 142, "#B8A286")
        c.rect("mid_architecture", px_p - 2, tt + 16, 18, 7, "#C8A66E")
        c.glow_halo(px_p + 7, tt + 152, 20, "#FFD888", "#E6923A", 0.22)
    # Grand 6-story triumphal stained-glass arched window (signature CHICAGO Theatre icon!)
    ax_c = tx + tw * 0.5
    c.arch_win("mid_architecture", ax_c - 56, tt + 28, 112, 128, "#3B2624")
    c.arch_win("mid_architecture", ax_c - 50, tt + 34, 100, 122, "#243040")
    c.arch_win("lit_night", ax_c - 47, tt + 38, 94, 116, "#FFCE76", a=0.72)
    # Inner stained-glass arch tracery & radial fanlight spokes
    c.rect("mid_architecture", ax_c - 52, tt + 84, 104, 3.0, "#382624")
    c.rect("mid_architecture", ax_c - 52, tt + 116, 104, 2.4, "#382624")
    for sx in (-26, 0, 26):
        c.rect("mid_architecture", ax_c + sx - 1.2, tt + 84, 2.4, 72, "#382624")
        c.rect("lit_night", ax_c + sx - 1.2, tt + 84, 2.4, 72, "#382624", a=0.88)
    for ang_dx in (-38, -20, 0, 20, 38):
        c.beam("mid_architecture", ax_c, tt + 84, ax_c + ang_dx, tt + 46, 1.8, "#382624")
        c.beam("lit_night", ax_c, tt + 84, ax_c + ang_dx, tt + 46, 1.8, "#382624", a=0.82)
    # Warm terracotta wreath relief emblem at the crown of the triumphal arch
    c.ellipse("mid_architecture", ax_c, tt + 24, 11, 7, "#B8523E")
    c.ellipse("mid_architecture", ax_c, tt + 24, 6.2, 3.8, "#DFB868")

    # Curved Cantilevered Crimson & Cream Marquee Canopy lined with warm chase bulbs!
    my = 166.0
    c.poly("mid_architecture", [(tx + 12, my + 24), (tx + tw - 12, my + 24), (tx + tw - 4, my + 32), (tx + 4, my + 32)], "#2C181C", a=0.45)
    c.rect("mid_architecture", tx - 10, my, tw + 20, 24, "#9A2228", rx=3.2)
    c.rect("mid_architecture", tx - 10, my, tw + 20, 4.0, "#E8C068")
    c.rect("mid_architecture", tx - 4, my + 6.5, tw + 8, 11.5, "#FFF3D6", rx=1.4)
    # Clean stylized marquee show-listing text lines (no noisy fake words)
    c.rect("mid_architecture", tx + 32, my + 9.8, tw - 64, 2.0, "#7C2026")
    c.rect("mid_architecture", tx + 54, my + 13.6, tw - 108, 1.6, "#342428")
    # Glowing chase bulbs rimming marquee top & bottom
    for bx_m in range(int(tx - 4), int(tx + tw + 10), 12):
        c.ellipse("mid_architecture", bx_m, my + 2.2, 1.8, 1.8, "#FFF4C8")
        c.ellipse("lit_night", bx_m, my + 23.0, 2.2, 2.2, "#FFF2B2")
        if bx_m % 24 == 0:
            c.glow_halo(bx_m, my + 23.0, 12, "#FFE498", "#E68232", 0.36)
    # Bright glowing theater lobby foyer & brass doors under marquee
    c.rect("mid_architecture", tx + 24, 190, tw - 48, 42, "#2C1C1C")
    for di in range(4):
        dx = tx + 38 + di * 40
        c.rect("mid_architecture", dx, 196, 30, 36, "#4A2E26")
        c.rect("lit_night", dx + 2, 198, 26, 32, "#FFE090", a=0.90)
        c.rect("mid_architecture", dx + 14, 198, 2.0, 32, "#6E4A36")
    # Brass ticket booth silhouette center-front
    c.rect("mid_architecture", ax_c - 10, 200, 20, 32, "#C89E4C", rx=1.8)
    c.rect("mid_architecture", ax_c - 7, 204, 14, 13, "#FFF0B8")
    c.glow_halo(ax_c, 208, 26, "#FFE088", "#E0782C", 0.44)

    # ===== SOARING ICONIC VERTICAL CRIMSON & GOLD `CHICAGO` BLADE SIGN! =====
    sx, sy, sw, sh = 554.0, 24.0, 30.0, 138.0
    # Soft outer crimson neon aura spilling into twilight sky
    for gy_s in (sy + 26, sy + 72, sy + 118):
        c.glow_halo(sx + sw * 0.5, gy_s, 36, "#FF7A56", "#B82228", 0.38)
    # Iron mounting brackets anchoring blade sign to the Beaux-Arts corner
    for by_b in (sy + 22, sy + 68, sy + 116):
        c.rect("mid_architecture", sx + sw - 2, by_b, 14, 4.0, "#3A3236")
    # Curved top finial & outer gilded gold border
    c.rect("mid_architecture", sx, sy, sw, sh, "#A81E24", rx=3.6)
    c.rect("mid_architecture", sx + 2.5, sy + 2.5, sw - 5.0, sh - 5.0, "#8C1820", rx=2.4)
    c.rect("mid_architecture", sx - 1.5, sy, 3.0, sh, "#F0C868", rx=1.2)
    c.rect("mid_architecture", sx + sw - 1.5, sy, 3.0, sh, "#F0C868", rx=1.2)
    c.ellipse("mid_architecture", sx + sw * 0.5, sy + 1.0, sw * 0.52, 6.0, "#F0C868")
    # Vertical spelled-out C-H-I-C-A-G-O in crisp warm glowing cream-gold block letters!
    for idx, ch in enumerate("CHICAGO"):
        ly = sy + 10.0 + idx * 17.5
        _draw_chicago_letter(c, ch, sx + sw * 0.5, ly, "#FFF4CE")
        # Duplicate subtle glowing halo strip for Blue Hour pop
        c.ellipse("lit_night", sx + sw * 0.5, ly + 5.5, 8.5, 6.0, "#FFE28A", a=0.22)

    # ===== Far Right Block: Buff-Limestone Beaux-Arts Office & STATE/LAKE Corner =====
    rx, rw, rt = 824.0, 140.0, 42.0
    c.rect(
        "mid_architecture",
        rx,
        rt,
        rw,
        gy - rt,
        grad=lin_grad(rx, rt, rx + rw, rt, "#CBBFA8", "#A29682"),
    )
    c.cornice_dentils("mid_architecture", rx - 2, rt, rw + 4, 12, "#B4A690", "#E8DCC8", "#3E3834")
    for af in range(18):
        c.rect("mid_architecture", rx + 8 + ((af * 41) % 118), rt + 18 + ((af * 23) % 118), 10 + (af % 3) * 3, 3.0, "#E4D8C4" if af % 2 == 0 else "#968A76", a=0.34)
    for row in range(4):
        wy = 66.0 + row * 28.0
        for ci in range(4):
            wx_r = rx + 14 + ci * 30
            c.rect("mid_architecture", wx_r - 1.5, wy - 2.4, 23, 2.2, "#E4DAC6")
            c.rect("mid_architecture", wx_r - 1.5, wy + 18, 23, 2.0, "#9E9280")
            c.rect("mid_architecture", wx_r, wy, 20, 18, "#303A44")
            if (row + ci) % 3 != 1:
                c.rect("lit_night", wx_r + 1.2, wy + 1.2, 17.6, 15.6, "#FFD484" if (row + ci) % 2 == 0 else "#A8DCE8", a=0.72)
                c.rect("lit_night", wx_r + 9.5, wy + 1.2, 1.0, 15.6, "#2E363E", a=0.84)
                c.rect("lit_night", wx_r + 1.2, wy + 8.6, 17.6, 0.9, "#2E363E", a=0.78)
    # Corner espresso awning + STATE/LAKE 'L' station plaque
    c.scalloped_awning("mid_architecture", rx + 10, 178, 86, 10, 8, "#365B4E", "#EFE4CE", "#1B1618")
    c.rect("mid_architecture", rx + 16, 192, 74, 38, "#2A3238")
    c.rect("lit_night", rx + 19, 195, 68, 32, "#FFD278", a=0.76)


def _draw_wet_street_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Rain-Kissed State Street Sidewalk Curb & Shimmering Charcoal Asphalt (ZERO brick grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 18, grad=lin_grad(0, gy - 2, 0, gy + 16, "#888078", "#68625C"))
    c.rect("ground_surface", 0, gy + 15, PLACE_VB_W, 4.0, "#4E4844")
    # Crisp expansion joints + 240+ weathered granite sidewalk aggregate flecks!
    for jx in range(0, 960, 58):
        c.rect("ground_surface", jx, gy - 2, 1.4, 17, "#4E4846", a=0.45)
    for i in range(240):
        px = 4 + ((i * 83 + i * i * 7) % 952)
        py = gy + ((i * 19 + i * i * 3) % 14)
        c.rect("ground_surface", px, py, 3.2 + (i % 3) * 1.2, 1.4, "#A69E94" if i % 2 == 0 else "#4C4744", a=0.38)

    # Damp charcoal-slate asphalt roadbed w/ 320+ rain-slick wet aggregate sheen flecks!
    c.rect("ground_surface", 0, gy + 19, PLACE_VB_W, 74, grad=lin_grad(0, gy + 19, 0, gy + 93, "#2A2B32", "#17171E"))
    for i in range(320):
        ax = 4 + ((i * 97 + i * i * 11) % 952)
        ay = gy + 21 + ((i * 29 + i * i * 7) % 68)
        col = "#4A5268" if i % 3 == 0 else ("#3A3644" if i % 3 == 1 else "#5E4C52")
        c.rect("ground_surface", ax, ay, 4.0 + (i % 4) * 1.8, 1.3, col, a=0.30)
    # Perspective painted ivory State Street crosswalk bars + double-yellow lane dashes!
    for ci in range(7):
        bx = 104.0 + ci * 36.0
        c.poly("ground_surface", [(bx, gy + 36), (bx + 20, gy + 36), (bx + 28, gy + 66), (bx + 4, gy + 66)], "#DAD4C8", a=0.38)
    for dy_x in range(418, 948, 62):
        c.rect("ground_surface", dy_x, gy + 52, 34, 2.0, "#D8AA46", a=0.44)
        c.rect("ground_surface", dy_x, gy + 55.6, 34, 2.0, "#D8AA46", a=0.44)
    # Subtle emerald subway-globe & golden taxi headlight reflections on wet asphalt
    c.wave_glint("lit_night", 843, gy + 34, 34, 3.0, "#5AE8AA", 0.28)
    c.wave_glint("lit_night", 412, gy + 30, 48, 2.4, "#FFE694", 0.30)
    # Subtle golden autumn leaves clinging to wet granite curb
    for i in range(16):
        lx = 36 + ((i * 73 + i * i * 11) % 880)
        ly = gy + 2 + (i % 4) * 3.2
        col = "#D4642E" if i % 2 == 0 else "#E8A638"
        c.ellipse("ground_surface", lx, ly, 2.4, 1.0, col, a=0.72)

    # Shimmering Vertical Rain-Slick Asphalt Reflections beneath CHICAGO Marquee, Blade Sign & 'L' Lamps!
    # Soft feathered radial puddle washes so wet State Street gleams organically with ZERO oval rim!
    c.ellipse(
        "lit_night",
        698,
        gy + 46,
        128,
        28,
        grad=rad_grad(698, gy + 46, 128, "#FFCF68", "#B82228", 0.24, 0.0),
    )
    c.ellipse(
        "lit_night",
        569,
        gy + 48,
        42,
        28,
        grad=rad_grad(569, gy + 48, 42, "#FF5A46", "#881822", 0.30, 0.0),
    )
    c.ellipse(
        "lit_night",
        386,
        gy + 44,
        96,
        26,
        grad=rad_grad(386, gy + 44, 96, "#FFE090", "#4A5A78", 0.20, 0.0),
    )
    for rx, rw, col, a0 in [
        (569, 28, "#FF624A", 0.42),
        (698, 142, "#FFDA82", 0.34),
        (306, 36, "#FFD882", 0.26),
        (386, 40, "#FFE096", 0.26),
        (466, 36, "#FFD882", 0.22),
        (858, 42, "#FFCF72", 0.24),
    ]:
        for row in range(6):
            sy = gy + 23 + row * 9.5
            jitter = ((row * 13 + rx) % 9) - 4
            c.wave_glint("lit_night", rx + jitter, sy, rw * (1.0 - row * 0.06), 2.6, col, a0 * (1.0 - row * 0.12))

    # Vintage green Chicago Loop newsstand/coffee kiosk drawn on ground_surface (crisp in front of arcade!)
    kx = 79.0
    c.rect("ground_surface", kx - 24, gy - 32, 48, 34, "#1E3F35")
    c.rect("ground_surface", kx - 26, gy - 35, 52, 4.0, "#142E26")
    c.path("ground_surface", f"M{_r(kx - 25)},{_r(gy - 35)}Q{_r(kx)},{_r(gy - 50)},{_r(kx + 25)},{_r(gy - 35)}Z", grad=lin_grad(kx - 24, gy - 48, kx + 24, gy - 35, "#3E7A66", "#1C3C32"))
    c.rect("ground_surface", kx - 18, gy - 28, 36, 16, "#2A2422")
    c.rect("lit_night", kx - 16, gy - 26, 32, 12, "#FFD47E", a=0.90)
    for mi, mc in enumerate(("#C84434", "#2E6A74", "#E2A83A", "#F6EEE0")):
        c.rect("ground_surface", kx - 14 + mi * 7.6, gy - 10, 5.6, 7.2, mc)
    c.glow_halo(kx, gy - 20, 22, "#FFD882", "#E88E34", 0.36)

    # State Street Subway Stairwell cast-iron railing & glowing green globe (crisp on ground_surface!)
    c.rect("ground_surface", 842, gy - 14, 62, 1.8, "#1E3A30")
    for sx_p in range(842, 906, 10):
        c.rect("ground_surface", sx_p, gy - 14, 1.6, 14, "#1E3A30")
    c.rect("ground_surface", 842, gy - 30, 2.2, 30, "#1E3A30")
    c.ellipse("ground_surface", 843, gy - 32.5, 4.0, 4.0, "#38986E")
    c.ellipse("lit_night", 843, gy - 32.5, 3.6, 3.6, "#7AE8B4")
    c.glow_halo(843, gy - 32.5, 16, "#6AF0B4", "#2E9A6E", 0.42)

    # Yellow Chicago taxi cab drawn cleanly on ground_surface AFTER asphalt fill!
    tx_c = 342.0
    c.ellipse("ground_surface", tx_c + 26, gy + 13.5, 29, 2.6, "#0E0F14", a=0.45)
    c.rect("ground_surface", tx_c, gy - 3, 52, 14, "#EAB22E", rx=3.5)
    c.poly("ground_surface", [(tx_c + 8, gy - 3), (tx_c + 15, gy - 11), (tx_c + 37, gy - 11), (tx_c + 44, gy - 3)], "#F2C242")
    c.rect("ground_surface", tx_c + 14, gy - 9.5, 24, 5.8, "#2C3846", rx=1.0)
    c.rect("ground_surface", tx_c + 22, gy - 14.0, 8, 3.0, "#FFF4C4", rx=0.6)  # rooftop TAXI beacon
    for cx_b in range(int(tx_c + 6), int(tx_c + 44), 6):
        c.rect("ground_surface", cx_b, gy + 3.8, 3.0, 2.0, "#1E2228")
    c.ellipse("ground_surface", tx_c + 12, gy + 11, 5.2, 5.2, "#1A1E24")
    c.ellipse("ground_surface", tx_c + 12, gy + 11, 2.4, 2.4, "#B8B8C0")
    c.ellipse("ground_surface", tx_c + 40, gy + 11, 5.2, 5.2, "#1A1E24")
    c.ellipse("ground_surface", tx_c + 40, gy + 11, 2.4, 2.4, "#B8B8C0")
    c.ellipse("lit_night", tx_c + 50, gy + 5, 2.2, 2.0, "#FFF4C8")
    c.glow_halo(tx_c + 53, gy + 5, 18, "#FFE898", "#F0A838", 0.46)
    c.ellipse("lit_night", tx_c + 1.5, gy + 5, 2.0, 1.8, "#FF4A3E")

    # Subtle curling white Chicago Loop street steam wisp near canyon curb
    c.cirrus_streak(482, gy - 16, 28, 7.0, "#EEF0F4", 0.24)
    c.cirrus_streak(486, gy - 32, 34, 8.5, "#F2F4F8", 0.16)

    # Classic Dark-Green Chicago Loop Cast-Iron Double-Globe Streetlamps (on ground_surface!)
    for lx in (286.0, 822.0):
        c.rect("ground_surface", lx - 2.4, gy - 92, 4.8, 102, "#243A34")
        c.rect("ground_surface", lx - 6.0, gy + 4, 12.0, 8.0, "#1E302B", rx=1.5)
        c.rect("ground_surface", lx - 14.0, gy - 90, 28.0, 3.0, "#2B463E", rx=1.0)
        for gx_o in (-11.0, 11.0):
            c.ellipse("ground_surface", lx + gx_o, gy - 94, 5.4, 6.2, "#FFF4D0")
            c.glow_halo(lx + gx_o, gy - 94, 24, "#FFE498", "#E88232", 0.48)

    # Vintage green-and-ivory STATE/LAKE 'L' station hanging bracket sign & planter on ground_surface!
    c.rect("ground_surface", 914, 174, 34, 10, "#1D4C3A", rx=1.6)
    c.rect("ground_surface", 918, 178, 26, 2.0, "#EFE4CE")
    c.rect("ground_surface", 914, gy - 6, 32, 14, "#3A3638", rx=1.2)
    c.rect("ground_surface", 912, gy - 8, 36, 3.2, "#4C4648", rx=0.8)
    for mx_p, my_p, mrx, mry, mcol in [
        (922, gy - 11, 8.5, 5.5, "#6E3A26"),
        (936, gy - 11, 8.5, 5.2, "#8A4428"),
        (928, gy - 14, 9.5, 5.5, "#C85A2A"),
        (920, gy - 13, 5.5, 3.8, "#E6A236"),
        (938, gy - 13, 5.0, 3.5, "#E08E2C"),
        (930, gy - 16, 4.5, 3.0, "#F6CA58"),
    ]:
        c.ellipse("ground_surface", mx_p, my_p, mrx, mry, mcol)


def build_loop() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/chicago/loop",
        name="The Loop",
        subtitle="State & Lake · 'L' Train · Chicago Theatre",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_canyon_skyline(c)
    _draw_elevated_l_and_cta_train(c)
    _draw_chicago_theatre_and_neighbors(c)
    _draw_wet_street_and_props(c)
    return c.to_scene_dict()
