"""#194 Japan · Tokyo · Taito · Asakusa — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Sensō-ji Kaminarimon, Five-Story Pagoda & Nakamise:
  - Electric warm vermilion-apricot-indigo Edo twilight sky with drifting cumulus
    banks, crescent moon & Random(19402) starfield
  - Unmistakable iconic Asakusa centerpiece:
      • Grand vermilion KAMINARIMON (Thunder Gate) with curved kawara roof,
        lattice timber pillars, carved guardian alcoves & the world-famous
        oversized glowing crimson-and-gold CHŌCHIN paper lantern!
      • Soaring five-story vermilion ASAKUSA GOJŪ-NO-TŌ pagoda rising left
        with slender bronze spire (sōrin) & upturned dark eaves
      • Subtle glowing blue Tokyo Skytree needle rising harmoniously right!
  - Lively Nakamise-dōri streetscape:
      • Flanking wooden souvenir & ningyō-yaki sweet stalls with striped red-white
        eave valances, glowing paper lanterns & hanging indigo/scarlet noren
      • Hand-laid granite-and-ochre temple approach flagstones!
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _kaminarimon_gate(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    # Wide stone plinth foundation
    c.rect("mid_landmark", cx - 104, gy - 8, 208, 8.0, "#7E787C")
    c.rect("mid_landmark", cx - 108, gy - 10, 216, 2.4, "#A09A9E")
    # Grand vermilion main bays flanking central lantern portal
    for sgn in (-1, 1):
        bx = cx + sgn * 72 - 22
        c.rect("mid_landmark", bx, gy - 68, 44, 58, "#C23B2E")
        c.rect("mid_landmark", bx + 6, gy - 60, 32, 42, "#2A1816")
        # Guardian alcove subtle bronze lantern glow inside side bays
        c.rect("mid_landmark", bx + 12, gy - 50, 20, 28, "#4A2E28", a=0.72)
        c.ellipse("lit_night", bx + 22, gy - 56, 3.0, 3.8, "#FFE6A0", a=0.88)
        for px in (bx, bx + 40):
            c.rect("mid_landmark", px, gy - 68, 4.5, 58, "#8E261C")
    # Central massive portal pillars & upper gilded crossbeam
    c.rect("mid_landmark", cx - 44, gy - 68, 8.0, 58, "#B43226")
    c.rect("mid_landmark", cx + 36, gy - 68, 8.0, 58, "#B43226")
    c.rect("mid_landmark", cx - 98, gy - 72, 196, 7.5, "#9A281E")
    c.rect("mid_landmark", cx - 98, gy - 64, 196, 3.0, "#E8C458", a=0.78)
    # Dark wood eave bracket courses (tokyō)
    for bi in range(15):
        c.rect("mid_landmark", cx - 92 + bi * 13.0, gy - 77, 5.2, 5.2, "#462A22")
    # Sweeping curved heavy kawara-tiled hip-and-gable roof with full horizontal tile ribs
    c.path("mid_landmark", f"M{cx - 128},{gy - 74}Q{cx - 72},{gy - 96},{cx - 48},{gy - 110}L{cx + 48},{gy - 110}Q{cx + 72},{gy - 96},{cx + 128},{gy - 74}Z", "#35333C")
    for ry_i, rw_i in [(gy - 82, 198), (gy - 90, 162), (gy - 98, 128), (gy - 105, 102)]:
        c.rect("mid_landmark", cx - rw_i * 0.5, ry_i, rw_i, 1.3, "#24222A", a=0.58)
    for bx_w in (cx - 122, cx + 122):
        c.rect("mid_landmark", bx_w - 0.6, gy - 74, 1.2, 5.0, "#E8C458")
        c.ellipse("mid_landmark", bx_w, gy - 68.5, 2.2, 2.2, "#E8C458")
    c.rect("mid_landmark", cx - 50, gy - 114, 100, 5.0, "#5E5A68")
    c.ellipse("mid_landmark", cx - 50, gy - 114, 4.5, 5.5, "#E8C458")
    c.ellipse("mid_landmark", cx + 50, gy - 114, 4.5, 5.5, "#E8C458")
    for ri in range(19):
        rx = cx - 98 + ri * 10.8
        c.rect("mid_landmark", rx, gy - 82 if abs(rx - cx) < 62 else gy - 78, 1.4, 8.0, "#222028", a=0.68)
    # Recessed lower wooden threshold & guardian bay grille lattices
    for sgn in (-1, 1):
        bx = cx + sgn * 72 - 14
        for li in range(3):
            c.rect("mid_landmark", bx + li * 10.0, gy - 50, 1.2, 28, "#2A1816")
    # Classic wooden temple signboard plaque flanked by hanging braided shimenawa rope above lantern
    c.rect("mid_landmark", cx - 22, gy - 76, 44, 11.0, "#2A1E1A")
    c.rect("mid_landmark", cx - 19, gy - 73, 38, 5.0, "#E8C458", a=0.80)
    # Iconic oversized giant crimson KAMINARIMON CHŌCHIN paper lantern!
    c.rect("mid_landmark", cx - 14, gy - 66, 28, 4.5, "#241818")
    c.ellipse("mid_landmark", cx, gy - 41, 22, 26, grad=rad_grad(cx - 4, gy - 44, 28, "#FF7A56", "#B6261E", 0.96, 0.96))
    c.ellipse("lit_night", cx, gy - 41, 21, 25, grad=rad_grad(cx - 4, gy - 44, 26, "#FF9A6A", "#C82C22", 0.92, 0.90))
    # Subtle horizontal bamboo lantern ribs & gilded dragon bottom medallion
    for ly_r in (gy - 56, gy - 49, gy - 41, gy - 33, gy - 26):
        c.rect("mid_landmark", cx - 18, ly_r, 36, 1.1, "#7A1C16", a=0.45)
        c.rect("lit_night", cx - 18, ly_r, 36, 1.0, "#7A1C16", a=0.48)
    c.rect("mid_landmark", cx - 12, gy - 17, 24, 4.2, "#241818")
    c.ellipse("mid_landmark", cx, gy - 15, 5.0, 2.2, "#E8C458")
    # Stylized bold ink calligraphed silhouette strokes (abstracted — zero gibberish!)
    for sy_c, sw_c in [(gy - 53, 10), (gy - 46, 14), (gy - 39, 9), (gy - 32, 12)]:
        c.rect("mid_landmark", cx - sw_c * 0.5, sy_c, sw_c, 3.2, "#1C1214", a=0.80)
        c.rect("lit_night", cx - sw_c * 0.5, sy_c, sw_c, 3.2, "#1C1214", a=0.86)
    c.glow_halo(cx, gy - 41, 68, "#FFB880", "#E2422E", 0.34)


def _asakusa_pagoda(c: PlaceSceneCanvas, cx: float, gy: float) -> None:
    # Classic five-story vermilion Sensō-ji Gojū-no-tō pagoda with balcony rails & wind-bells!
    for ti in range(5):
        bw = 48 - ti * 5.2
        by = gy - 26 - ti * 24
        c.rect("far_horizon", cx - bw * 0.5, by, bw, 18, "#B83A2C")
        # Subtle balcony veranda rail wrapping each story
        c.rect("far_horizon", cx - bw * 0.5 - 3, by + 13, bw + 6, 1.8, "#6E1E16")
        for bi_r in range(5):
            c.rect("far_horizon", cx - bw * 0.5 - 2 + bi_r * ((bw + 4) / 4.0), by + 13, 1.1, 4.5, "#6E1E16")
        for pi in range(3):
            px = cx - bw * 0.36 + pi * (bw * 0.36)
            c.rect("far_horizon", px - 1.2, by, 2.4, 18, "#7E221A")
        c.path("far_horizon", f"M{cx - bw * 0.80},{by + 2}Q{cx},{by - 12},{cx + bw * 0.80},{by + 2}L{cx + bw * 0.62},{by - 6}L{cx - bw * 0.62},{by - 6}Z", "#383640")
        for sx_b in (-1, 1):
            c.ellipse("far_horizon", cx + sx_b * (bw * 0.74), by + 4.5, 1.5, 2.0, "#E8C458")
        c.rect("lit_night", cx - 3.5, by + 6, 7.0, 7.0, "#FFE298", a=0.72)
    # Lotus base & slender bronze finial spire (sōrin) with 9 traditional rings!
    c.rect("far_horizon", cx - 7.5, gy - 144, 15.0, 5.0, "#C8A44E")
    c.rect("far_horizon", cx - 1.8, gy - 178, 3.6, 36, "#C8A44E")
    for ri_s in range(9):
        c.rect("far_horizon", cx - 4.2, gy - 172 + ri_s * 3.0, 8.4, 1.2, "#E8C868")
    c.ellipse("far_horizon", cx, gy - 179, 2.6, 2.6, "#F4D678")


def _nakamise_stall(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#5C4434", "#382820"))
    for sx in range(int(x + 8), int(x + w - 4), 11):
        c.rect("mid_architecture", sx, top_y + 18, 1.2, gy - top_y - 62, "#2A1E18", a=0.45)
    # Sloped kawara eaves
    c.poly("mid_architecture", [(x - 8, top_y + 20), (x + 12, top_y - 6), (x + w - 12, top_y - 6), (x + w + 8, top_y + 20)], "#383640")
    for ti in range(int((w + 12) // 9)):
        c.rect("mid_architecture", x - 4 + ti * 9, top_y + 17, 3.2, 3.6, "#54505E" if ti % 2 else "#22202A")
    # Upper glowing shōji lattice window
    for ci in range(2):
        wx = x + 16 + ci * (w - 32 - 48)
        wy = top_y + 30
        c.rect("mid_architecture", wx, wy, 48, 28, "#281E1A")
        c.rect("lit_night", wx + 2, wy + 2, 44, 24, "#FFD888", a=0.76)
        for mx in range(1, 4):
            c.rect("mid_architecture", wx + mx * 12, wy, 1.2, 28, "#4A3628")
            c.rect("lit_night", wx + mx * 12, wy, 1.2, 28, "#3C2C20", a=0.84)
        c.rect("mid_architecture", wx, wy + 13.5, 48, 1.2, "#4A3628")
        c.rect("lit_night", wx, wy + 13.5, 48, 1.2, "#3C2C20", a=0.84)
    # Festive Nakamise-dōri ground-floor souvenir / ningyō-yaki stall!
    c.rect("mid_architecture", x + 10, gy - 46, w - 20, 46, "#241A16")
    c.rect("lit_night", x + 14, gy - 42, w - 28, 38, "#FFD07E", a=0.68)
    c.scalloped_awning("mid_architecture", x + 6, gy - 48, w - 12, 8.5, 6, "#C23B2E" if is_left else "#244A68", "#FAF4EA", "#241816")
    # Hanging noren cloth panels & colorful paper lanterns / fans displayed!
    for ni in range(4):
        nw = (w - 36) / 4.0
        ncol = "#B8382C" if is_left else "#244A6E"
        c.rect("mid_architecture", x + 18 + ni * nw + 1, gy - 40, nw - 2, 16, ncol)
        c.rect("lit_night", x + 18 + ni * nw + 1, gy - 40, nw - 2, 16, ncol, a=0.84)
        c.ellipse("mid_architecture", x + 18 + ni * nw + nw * 0.5, gy - 32, 2.5, 2.5, "#FAF0DA", a=0.78)
    # Wooden counter displaying sweet boxes & folding fans
    c.rect("mid_architecture", x + 18, gy - 14, w - 36, 10, "#8E643C")
    for fi in range(4):
        fx = x + 28 + fi * ((w - 56) / 3.0)
        c.ellipse("mid_architecture", fx, gy - 18, 5.2, 3.6, ["#F6C868", "#E85C4E", "#FAF2E4", "#5EA88C"][fi])
    for lx_c in (x + 26, x + w * 0.5, x + w - 26):
        c.ellipse("lit_night", lx_c, gy - 32, 3.6, 5.0, "#FF6444" if is_left else "#FFF2BE", a=0.94)
        c.glow_halo(lx_c, gy - 32, 13, "#FFA872", "#D8482C", 0.30)


def _draw_sky_and_asakusa(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm Edo vermilion-apricot-indigo twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A1E46", "#F28C68", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#9C4E72", "#FFE6C2", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 146, 146, grad=rad_grad(480, 120, 146, "#FFF8E2", "#EC8258", 0.36, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#FCE0CC", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#E4C6D8", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#543A68", "#BC748E", "#FFE4C2", a=0.38, seed=13)
    c.cumulus_bank(728, 48, 166, 13, "#4A3260", "#B06A86", "#FCE0BC", a=0.38, seed=59)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_stars = random.Random(19402)
    for i in range(60):
        sx = rng_stars.uniform(18, 942)
        sy = rng_stars.uniform(6, 56)
        rad = rng_stars.uniform(1.1, 1.55) if i % 4 == 0 else rng_stars.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF6DA", a=rng_stars.uniform(0.45, 0.90))

    # Distant eastern Tokyo Skytree needle rising cleanly right of Kaminarimon!
    c.poly("far_horizon", [(676, gy), (684, 52), (688, 52), (696, gy)], "#686282", a=0.80)
    for dy_s in range(100, int(gy - 12), 14):
        frac = (dy_s - 52) / (gy - 52)
        hw = 2.0 + frac * 8.0
        c.rect("far_horizon", 686 - hw, dy_s, hw * 2, 1.2, "#8E88A8", a=0.55)
    c.rect("far_horizon", 681, 88, 10.0, 4.8, "#7C7496", a=0.90)
    c.rect("lit_night", 682, 89.2, 8.0, 2.4, "#92ECFA", a=0.82)
    c.ellipse("lit_night", 686, 50, 1.6, 1.6, "#88E8F8", a=0.92)
    # Soft dappled garden pines, distant Edo temple wall & festive pagoda framing!
    c.rect("far_horizon", 184, gy - 22, 592, 22, "#463D42", a=0.88)
    c.rect("far_horizon", 184, gy - 24, 592, 3.0, "#6E686C")
    rng_p = random.Random(19405)
    for tx_e, rx_e, ry_e in [(198, 26, 17), (240, 24, 15), (294, 28, 18), (338, 24, 16), (616, 26, 17), (654, 24, 15), (728, 28, 18), (766, 24, 15)]:
        c.ellipse("far_horizon", tx_e, gy - 16, rx_e, ry_e, "#2F4E3E", a=1.0)
        for _ in range(18):
            c.ellipse("far_horizon", tx_e + rng_p.uniform(-rx_e * 0.72, rx_e * 0.72), gy - 17 + rng_p.uniform(-ry_e * 0.65, ry_e * 0.45), rng_p.uniform(2.5, 4.8), rng_p.uniform(1.8, 3.2), "#4C7E5A" if rng_p.random() < 0.55 else "#223C30", a=1.0)
    # Soft blossoming sakura sprigs flanking the temple gate
    for sx_a, sy_a in [(226, gy - 44), (344, gy - 42), (616, gy - 42), (734, gy - 46)]:
        c.rect("far_horizon", sx_a - 1.8, sy_a, 3.6, 28, "#4D3834")
        c.ellipse("far_horizon", sx_a, sy_a - 2, 18, 11, "#E8A8BC", a=1.0)
        for _ in range(18):
            c.ellipse("far_horizon", sx_a + rng_p.uniform(-16, 16), sy_a - 2 + rng_p.uniform(-10, 8), rng_p.uniform(1.8, 3.2), rng_p.uniform(1.2, 2.2), "#FCE6EE" if rng_p.random() < 0.6 else "#D98EA6", a=1.0)
    # Distant gentle low Asakusa townhouses tucked beneath Skytree
    for bx_a, bw_a, bh_a in [(610, 32, 42), (646, 28, 36), (712, 34, 46), (748, 28, 38)]:
        c.rect("far_horizon", bx_a, gy - 20 - bh_a, bw_a, bh_a, "#544C5E", a=0.90)
        c.rect("far_horizon", bx_a - 2, gy - 22 - bh_a, bw_a + 4, 2.5, "#3E3848")
        for wr_a in range(2):
            c.rect("lit_night", bx_a + 6, gy - 34 - wr_a * 12, bw_a - 12, 3.2, "#FFD880", a=0.58)
    _asakusa_pagoda(c, 276, gy)

    # Iconic crimson Sensō-ji KAMINARIMON gate & giant lantern!
    _kaminarimon_gate(c, 480, gy)
    # Flanking Nakamise-dōri traditional sweet & fan stalls!
    _nakamise_stall(c, 6, 180, 108, True)
    _nakamise_stall(c, 774, 180, 108, False)

    # Festive overhead lantern festoons linking side stalls toward Kaminarimon (thin closed ribbon!)
    for x0_f, x1_f, yf in [(184, 356, 128), (604, 776, 128)]:
        mx_f = (x0_f + x1_f) * 0.5
        c.path("near_street", f"M{x0_f},{yf}Q{mx_f},{yf + 16},{x1_f},{yf}L{x1_f},{yf + 1.3}Q{mx_f},{yf + 17.3},{x0_f},{yf + 1.3}Z", "#2C1E1C", a=0.62)
        for bi in range(6):
            t = (bi + 1) / 7.0
            bx = x0_f + (x1_f - x0_f) * t
            by = yf + 16 * 4.0 * t * (1.0 - t)
            c.ellipse("lit_night", bx, by + 2.4, 2.8, 3.4, "#FF6E4E" if bi % 2 == 0 else "#FFF2BE", a=0.94)
            c.glow_halo(bx, by + 2.4, 10, "#FFB07A", "#E0442E", 0.24)

    # Classic vermilion festival lantern posts & sakura accents flanking approach
    for tx_l in (224, 356, 604, 736):
        c.rect("near_street", tx_l - 2.2, gy - 44, 4.4, 44, "#4A2E26")
        c.rect("near_street", tx_l - 6.0, gy - 45, 12.0, 2.4, "#4A2E26")
        c.ellipse("lit_night", tx_l, gy - 36, 4.2, 5.6, "#FF6C4A", a=0.95)
        c.rect("near_street", tx_l - 2.6, gy - 42, 5.2, 1.4, "#241816")
        c.rect("near_street", tx_l - 2.6, gy - 30.8, 5.2, 1.4, "#241816")
        c.glow_halo(tx_l, gy - 36, 15, "#FFAE78", "#E0442E", 0.34)
    # Small potted pine/bonsai urns flanking Kaminarimon steps
    for bx_p in (376, 584):
        c.rect("near_street", bx_p - 6, gy - 9, 12, 9, "#6E686C")
        c.ellipse("near_street", bx_p, gy - 14, 10, 6.0, "#345C40")
        c.ellipse("near_street", bx_p - 3, gy - 18, 6.0, 4.0, "#467652")

    # Warm hand-laid ochre-and-granite Nakamise temple flagstones!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#AC9C8E", "#7C6E64"))
    # Central ceremonial granite runner leading straight through Kaminarimon!
    c.rect("ground_surface", 392, gy, 176, 88, "#C6BEB4", a=0.45)
    row_ys = [gy, gy + 14, gy + 32, gy + 54, gy + 76, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 17 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#B4A496", "#A29284", "#C0B2A4", "#968678", "#AB9B8E"][hx % 5]
            c.poly("ground_surface", [(sx0 + 1.1, y0 + 1.0), (sx0 + step - 1.1, y0 + 1.0), (sx0 + step + 1.6, y1 - 1.0), (sx0 - 1.1, y1 - 1.0)], tone, a=0.80)
    rng = random.Random(194)
    for gi in range(820):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 2, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6EFE6" if gi % 2 else "#4A3F38", a=0.28)
    for _ in range(32):
        px_p = rng.uniform(190, 360) if rng.random() < 0.5 else rng.uniform(600, 770)
        c.ellipse("ground_surface", px_p, rng.uniform(gy + 3, gy + 36), 2.2, 1.2, "#F6C2D2", a=0.76)
    for lx_p in (96, 224, 356, 480, 604, 736, 864):
        c.ellipse("ground_surface", lx_p, gy + 20, 48, 12, grad=rad_grad(lx_p, gy + 20, 48, "#FFD078", "#7C6E64", 0.25, 0.0))


def build_asakusa() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/tokyo/taito/asakusa",
        "Asakusa",
        "Kaminarimon Lantern · Five-Story Pagoda · Nakamise",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_asakusa(c)
    return c.to_scene_dict()
