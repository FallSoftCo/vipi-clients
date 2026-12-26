"""#107 Montmartre, Paris — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Sacré-Cœur, La Maison Rose & Artists (shard-03):
  - Luminous rose-amber-to-indigo Parisian dusk sky above the Butte Montmartre,
    cirrus streaks, pastel cumulus, crescent moon & 32 twinkling stars
  - Hero landmark: Iconic white travertine BASILIQUE DU SACRÉ-CŒUR crowning
    the emerald terraced hill with its tall elongated ribbed central dome,
    4 flanking Byzantine onion domes, square rear campanile belltower &
    triple arched entrance portico bathed in golden twilight!
  - Grand limestone hillside stairways ascending the manicured green slope
    alongside the iconic red-and-cream Montmartre Funiculaire cabin!
  - Flanking bohemian village facades: pastel La Maison Rose-inspired café
    with sage shutters, Montmartre Atelier / Boulangerie, peeking wooden
    Moulin windmill sails & outdoor wooden artist easel with canvas!
  - Foreground: Granite Montmartre cobbles, sculpted chestnut trees, classic
    park bench & glowing Parisian lampadaires!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_sacre_coeur(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1C2A5C", "#FFB47E", 0.0, 0.96))
    c.rect("sky_haze", 0, 52, PLACE_VB_W, 140, grad=lin_grad(0, 52, 0, 198, "#DA7272", "#FFE6B0", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 120, 246, 114, grad=rad_grad(480, 120, 246, "#FFF8E0", "#EC8664", 0.52, 0.0))
    c.cirrus_streak(196, 20, 186, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(732, 20, 194, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(298, 40, 144, 13, "#665E96", "#D28294", "#FFE2BA", a=0.38, seed=13)
    c.cumulus_bank(686, 38, 156, 14, "#5A548E", "#C47E92", "#FAD6B2", a=0.36, seed=29)
    mx, my = 868.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 269 + (i % 5) * 37 + 13) % 920)
        sy = 7 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Subtle Moulin windmill peeking on the upper right hill crest (x=666)
    # Hilltop Montmartre pastel village gables & Moulin windmill peeking behind hill crest
    for hx_m, hw_m, hh_m, hcol_m in [(248, 42, 48, "#F2D8C4"), (292, 38, 52, "#DFD4CE"), (606, 40, 46, "#ECE0CA")]:
        c.rect("far_horizon", hx_m, 168 - hh_m, hw_m, hh_m, hcol_m, a=0.88)
        c.poly("far_horizon", [(hx_m - 2, 168 - hh_m), (hx_m + 6, 158 - hh_m), (hx_m + hw_m - 6, 158 - hh_m), (hx_m + hw_m + 2, 168 - hh_m)], "#566272")
        for wx_m in range(hx_m + 8, hx_m + hw_m - 10, 14):
            c.rect("far_horizon", wx_m, 178 - hh_m, 6.5, 10, "#2C3846")
            if hx_m != 248:
                c.rect("lit_night", wx_m + 0.8, 179 - hh_m, 4.9, 8.0, "#FFE29C", a=0.72)
    wx_m, wy_m = 666.0, 108.0
    c.poly("far_horizon", [(wx_m - 11, 146), (wx_m - 7, wy_m), (wx_m + 7, wy_m), (wx_m + 11, 146)], "#7D5242")
    c.poly("far_horizon", [(wx_m - 9, wy_m), (wx_m, wy_m - 8), (wx_m + 9, wy_m)], "#5A362C")
    for dx_b, dy_b in [(-20, -18), (20, -18), (20, 18), (-20, 18)]:
        c.poly("far_horizon", [(wx_m, wy_m + 2), (wx_m + dx_b - 2, wy_m + 2 + dy_b), (wx_m + dx_b + 3, wy_m - 2 + dy_b)], "#9E3436", a=0.86)

    # Emerald terraced Butte Montmartre hillside & manicured foliage tiers!
    c.path("mid_water", f"M218,{gy}Q348,142,480,138Q612,142,742,{gy}Z", grad=lin_grad(218, 138, 218, gy, "#5B8E54", "#284F36"))
    for tier, cnt, y_b, y_sp, rx_t, ry_t, cols in [
        (0, 66, 148, 20, 11.0, 6.2, ("#4A7E4A", "#5E9456", "#70A65E")),
        (1, 86, 166, 26, 9.6, 5.6, ("#356840", "#467A4A", "#588E54")),
        (2, 74, 188, 34, 8.6, 5.0, ("#264E32", "#315D3C", "#3E6E46")),
    ]:
        for i in range(cnt):
            fx = 232 + ((i * 53 + tier * 29 + (i // 5) * 17) % 496)
            fy = y_b + ((i * 19 + tier * 11) % y_sp)
            c.ellipse("mid_water", fx, fy, rx_t + (i % 3) * 2.0, ry_t + (i % 2) * 1.4, cols[i % 3], a=0.92)

    # HERO LANDMARK: BASILIQUE DU SACRÉ-CŒUR (white travertine Byzantine domes, cx=480!)
    cx = 480.0
    # Warm travertine terraced retaining wall, balustrade pickets & monumental double stairs
    c.rect("mid_landmark", cx - 92, 132, 184, 16, "#E6DEC8")
    c.rect("mid_landmark", cx - 96, 129, 192, 4.0, "#F6F0E2")
    for px_b in range(int(cx - 88), int(cx + 89), 8):
        c.rect("mid_landmark", px_b, 124, 3.0, 6.0, "#EFE8D6")
    for fi_s in range(44):
        c.rect("mid_landmark", cx - 74 + ((fi_s * 23) % 146), 94 + ((fi_s * 11) % 34), 4.0, 1.4, "#FFFFFF" if fi_s % 2 else "#B6AA98", a=0.35)
    for st in range(10):
        sy = 148 + st * 7.8
        sw_s = 68 + st * 5.0
        c.rect("mid_landmark", cx - sw_s * 0.5, sy, sw_s, 4.2, "#EFE8D6" if st % 2 else "#CFC5B2")
        c.rect("mid_landmark", cx - sw_s * 0.5 - 2, sy - 2, 4, 9, "#E2D9C6")
        c.rect("mid_landmark", cx + sw_s * 0.5 - 2, sy - 2, 4, 9, "#E2D9C6")

    # Main white travertine basilica body & triple arched entrance portico
    c.rect("mid_landmark", cx - 78, 92, 156, 40, grad=lin_grad(cx - 78, 92, cx + 78, 92, "#FCF8F0", "#D0C6B6"))
    for ax_p in (cx - 28, cx, cx + 28):
        c.path("mid_landmark", f"M{ax_p - 9},132L{ax_p - 9},110Q{ax_p},98,{ax_p + 9},110L{ax_p + 9},132Z", "#3C322E")
        c.path("lit_night", f"M{ax_p - 6.5},131L{ax_p - 6.5},112Q{ax_p},103,{ax_p + 6.5},112L{ax_p + 6.5},131Z", "#FFE498", a=0.72)

    # Rear soaring square Campanile belltower
    c.rect("mid_landmark", cx + 44, 46, 22, 54, grad=lin_grad(cx + 44, 46, cx + 66, 46, "#FCF8F0", "#CBC1B0"))
    c.path("mid_landmark", f"M{cx + 42},46Q{cx + 55},24,{cx + 68},46Z", "#F2ECE0")
    c.rect("mid_landmark", cx + 54.2, 22, 1.6, 8, "#C8B89A")
    for by_c in (56, 68):
        c.rect("mid_landmark", cx + 49, by_c, 4.2, 8.5, "#3E3834")
        c.rect("mid_landmark", cx + 57, by_c, 4.2, 8.5, "#3E3834")

    # 4 flanking Byzantine elongated onion domes + towering central ribbed dome!
    for dx_d, dw_d, dy_top, dh_d in [
        (cx - 60, 22, 56, 38),
        (cx - 32, 20, 62, 34),
        (cx + 32, 20, 62, 34),
        (cx + 60, 22, 56, 38),
        (cx, 40, 22, 72),
    ]:
        c.rect("mid_landmark", dx_d - dw_d * 0.44, dy_top + dh_d * 0.46, dw_d * 0.88, dh_d * 0.56, "#F6F2E8")
        c.path(
            "mid_landmark",
            f"M{_r(dx_d - dw_d * 0.48)},{_r(dy_top + dh_d * 0.48)}"
            f"Q{_r(dx_d - dw_d * 0.52)},{_r(dy_top + 10)},{_r(dx_d)},{_r(dy_top)}"
            f"Q{_r(dx_d + dw_d * 0.52)},{_r(dy_top + 10)},{_r(dx_d + dw_d * 0.48)},{_r(dy_top + dh_d * 0.48)}Z",
            grad=lin_grad(dx_d - dw_d * 0.5, dy_top, dx_d + dw_d * 0.5, dy_top + dh_d, "#FFFCF6", "#CBC4B8"),
        )
        c.rect("mid_landmark", dx_d - 3.6, dy_top - 6, 7.2, 7.0, "#F6F2E8")
        c.rect("mid_landmark", dx_d - 0.8, dy_top - 12, 1.6, 7, "#D8C6A2")
        c.ellipse("lit_night", dx_d, dy_top - 3, 2.0, 2.2, "#FFF6C8", a=0.88)
    # Soft warm uplight glow washing Sacré-Cœur at Blue Hour!
    c.glow_halo(cx, 92, 62, "#FFF4CE", "#F2A868", 0.24)

    # Diagonal Funiculaire de Montmartre cable track & tiny red-cream cabin (left slope)!
    c.poly("near_street", [(312, gy), (398, 134), (402, 134), (318, gy)], "#62666C")
    c.poly("near_street", [(316, gy), (402, 134), (404, 134), (320, gy)], "#3E4248")
    c.poly("near_street", [(346, 174), (366, 162), (370, 174), (350, 186)], "#C84642")
    c.rect("near_street", 352, 170, 10, 6.5, "#FFE8A8")
    c.rect("lit_night", 352, 170, 10, 6.5, "#FFF2C0", a=0.92)


def _draw_bohemian_flanks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Pastel LA MAISON ROSE-inspired Montmartre Café (x=6..230)
    lx, lw, ltop = 6.0, 224.0, 80.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#F4C2C4", "#D0989C"))
    for fi in range(60):
        c.rect("mid_architecture", lx + 6 + ((fi * 29) % 210), ltop + 10 + ((fi * 17) % 128), 4.0, 1.3, "#FDE4E6" if fi % 2 else "#9C666C", a=0.25)
    c.poly("mid_architecture", [(lx - 2, ltop), (lx + 12, ltop - 22), (lx + lw - 12, ltop - 22), (lx + lw + 2, ltop)], grad=lin_grad(lx, ltop - 22, lx, ltop, "#5A6C80", "#3A4858"))
    for dx_m in (lx + 36, lx + 100, lx + 164):
        c.path("mid_architecture", f"M{dx_m},{ltop - 11}Q{dx_m + 12},{ltop - 22},{dx_m + 24},{ltop - 11}L{dx_m + 24},{ltop}L{dx_m},{ltop}Z", "#F4ECE0")
        c.rect("mid_architecture", dx_m + 4.5, ltop - 11, 15, 10, "#2A3846")
        c.rect("lit_night", dx_m + 5.5, ltop - 10, 13, 8.2, "#FFE29C", a=0.76)
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#FAF4E8", "#FFFDF6", "#9E7678")
    for wx in (lx + 24, lx + 94, lx + 164):
        c.rect("mid_architecture", wx - 5.5, ltop + 18, 5.0, 32, "#467658")
        c.rect("mid_architecture", wx + 36.5, ltop + 18, 5.0, 32, "#467658")
        c.rect("mid_architecture", wx, ltop + 18, 36, 32, "#243442")
        c.rect("mid_architecture", wx + 17.4, ltop + 18, 1.2, 32, "#4A5C68", a=0.78)
        c.rect("lit_night", wx + 1.4, ltop + 19.4, 33.2, 29.2, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.4, ltop + 19.0, 1.2, 30, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 3, ltop + 42, 42, 1.5, "#243030")
        c.rect("mid_architecture", wx - 3, ltop + 49, 42, 2.2, "#243030")
        for bi in range(0, 38, 6):
            c.rect("mid_architecture", wx - 1 + bi, ltop + 42, 1.2, 7.0, "#243030")
    for fi_l in range(42):
        c.rect("mid_architecture", lx + 8 + ((fi_l * 29) % 208), ltop + 56 + ((fi_l * 13) % 26), 3.6, 1.2, "#FDE4E6" if fi_l % 2 else "#9C666C", a=0.25)
    c.rect("mid_architecture", lx + 12, gy - 54, lw - 24, 54, "#241D1B")
    c.rect("mid_architecture", lx + 14, gy - 52, lw - 28, 38, "#624834")
    c.rect("lit_night", lx + 14, gy - 52, lw - 28, 38, "#FFD888", a=0.74)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#3B6C52" if ln == "mid_architecture" else "#264836")
        for pi, pcol in enumerate(["#E8A64E", "#D68240", "#F2CE74", "#C86832"]):
            c.ellipse(ln, lx + 32 + pi * 22, gy - 22, 6.2, 3.8, pcol)
        c.rect(ln, lx + 150, gy - 48, 28, 34, "#3B6C52")
        c.rect(ln, lx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (lx + 44, lx + 88, lx + 132):
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 6, gy - 68, lw - 12, 14, 10, "#3B6C52", "#FAF4E4", "#1B3326")

    # 2. Right: Cream-and-Ochre Montmartre Atelier / Boulangerie (x=730..954)
    rx, rw, rtop = 730.0, 224.0, 82.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#F2E4CC", "#CCB89C"))
    for fi in range(60):
        c.rect("mid_architecture", rx + 6 + ((fi * 29) % 210), rtop + 10 + ((fi * 17) % 128), 4.0, 1.3, "#FFF9EE" if fi % 2 else "#9A8874", a=0.25)
    c.poly("mid_architecture", [(rx - 2, rtop), (rx + 12, rtop - 22), (rx + rw - 12, rtop - 22), (rx + rw + 2, rtop)], grad=lin_grad(rx, rtop - 22, rx, rtop, "#5A6C80", "#3A4858"))
    for dx_m in (rx + 36, rx + 100, rx + 164):
        c.path("mid_architecture", f"M{dx_m},{rtop - 11}Q{dx_m + 12},{rtop - 22},{dx_m + 24},{rtop - 11}L{dx_m + 24},{rtop}L{dx_m},{rtop}Z", "#F4ECE0")
        c.rect("mid_architecture", dx_m + 4.5, rtop - 11, 15, 10, "#2A3846")
        c.rect("lit_night", dx_m + 5.5, rtop - 10, 13, 8.2, "#FFE29C", a=0.76)
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#FAF4E8", "#FFFDF6", "#9A8E80")
    for wx in (rx + 24, rx + 94, rx + 164):
        c.rect("mid_architecture", wx - 5.5, rtop + 18, 5.0, 32, "#2F5674")
        c.rect("mid_architecture", wx + 36.5, rtop + 18, 5.0, 32, "#2F5674")
        c.rect("mid_architecture", wx, rtop + 18, 36, 32, "#243442")
        c.rect("mid_architecture", wx + 17.4, rtop + 18, 1.2, 32, "#4A5C68", a=0.78)
        c.rect("lit_night", wx + 1.4, rtop + 19.4, 33.2, 29.2, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.4, rtop + 19.0, 1.2, 30, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 3, rtop + 42, 42, 1.5, "#243030")
        c.rect("mid_architecture", wx - 3, rtop + 49, 42, 2.2, "#243030")
        for bi in range(0, 38, 6):
            c.rect("mid_architecture", wx - 1 + bi, rtop + 42, 1.2, 7.0, "#243030")
    for fi_r in range(42):
        c.rect("mid_architecture", rx + 8 + ((fi_r * 29) % 208), rtop + 56 + ((fi_r * 13) % 26), 3.6, 1.2, "#FFF9EE" if fi_r % 2 else "#9A8874", a=0.25)
    c.rect("mid_architecture", rx + 12, gy - 54, rw - 24, 54, "#241D1B")
    c.rect("mid_architecture", rx + 14, gy - 52, rw - 28, 38, "#5A4432")
    c.rect("lit_night", rx + 14, gy - 52, rw - 28, 38, "#FFD888", a=0.74)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#8E2834" if ln == "mid_architecture" else "#5E1A22")
        for ai in range(4):
            c.rect(ln, rx + 26 + ai * 26, gy - 40, 18, 22, "#FAF2E4")
            c.rect(ln, rx + 29 + ai * 26, gy - 37, 12, 16, ["#3D7294", "#E0A83C", "#C84B3E", "#4A8258"][ai])
        c.rect(ln, rx + 150, gy - 48, 28, 34, "#8E2834")
        c.rect(ln, rx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
    for lp_x in (rx + 44, rx + 88, rx + 132):
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 6, gy - 68, rw - 12, 14, 10, "#8E2834", "#FAF4E4", "#321016")


def _draw_montmartre_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B0A89E", "#726C66"))
    stone_cols = ["#BEB8AE", "#9C968E", "#CCC6BA", "#88827A"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.0, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.6, "#F4EFE4", a=0.25)
            x_cur += w
            idx += 1
    for i in range(420):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6EFE4" if i % 2 else "#423E38", a=0.20)

    # Artist wooden easel with painted Montmartre sunset canvas!
    ex = 626.0
    c.poly("near_street", [(ex - 8, gy), (ex, gy - 28), (ex + 2, gy - 28), (ex - 6, gy)], "#7E5636")
    c.poly("near_street", [(ex + 8, gy), (ex, gy - 28), (ex + 2, gy - 28), (ex + 10, gy)], "#6A482C")
    c.rect("near_street", ex - 7.5, gy - 24, 16, 13, "#FAF2E4")
    c.rect("near_street", ex - 6.0, gy - 22.5, 13, 6.0, "#F29C78")
    c.rect("near_street", ex - 6.0, gy - 16.5, 13, 4.0, "#4E7E4E")

    c.botanical_tree(258, gy, 118, 29, 21, "#2A583C", "#468654", "#74B874", "#A8DC96", seed=17)
    c.botanical_tree(702, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=31)

    for lx in (232, 384, 576, 728):
        c.rect("near_street", lx - 1.7, 152, 3.4, gy - 152, "#243430")
        c.poly("near_street", [(lx - 5.2, 152), (lx + 5.2, 152), (lx + 3.8, 156), (lx - 3.8, 156)], "#243430")
        c.poly("near_street", [(lx - 4.2, 152), (lx - 2.8, 143), (lx + 2.8, 143), (lx + 4.2, 152)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 143), (lx, 138), (lx + 5.2, 143)], "#243430")
        c.ellipse("lit_night", lx, 148, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 148, 18, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 8, 154), (lx + 8, 154), (lx + 30, gy + 28), (lx - 30, gy + 28)], "#FFD888", a=0.14)


def build_montmartre() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "fr/paris/montmartre",
        "Montmartre",
        "Sacré-Cœur · La Maison Rose · Funiculaire · Easels",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_sacre_coeur(c)
    _draw_bohemian_flanks(c)
    _draw_montmartre_promenade(c)
    return c.to_scene_dict()
