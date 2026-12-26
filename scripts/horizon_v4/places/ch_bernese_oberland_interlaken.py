"""#092 Interlaken, Switzerland — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Höhematte Meadow, Paragliders & Grand Hotel (shard-03):
  - Luminous Swiss alpine dusk with rose-amber-indigo sky, drifting cirrus
    streaks, crescent moon, 32 Blue Hour stars & FOUR colorful paragliders
    gliding serenely past the sunlit Jungfrau snow peak!
  - Hero landmark: Iconic twin-cupola cream Belle Époque GRAND HOTEL rising
    above the open green Höhematte promenade & sparkling turquoise Aare
    canal connecting Lake Thun & Lake Brienz!
  - Left architecture: Classic Höheweg CONFISERIE & WATCHMAKER townhouse
    with slate mansard roof, dormers, glowing Swiss chocolate & watch window
    plus crimson scalloped awning
  - Right architecture: Lakeside white-and-emerald BOOTSVERLEIH ticket
    pavilion with red Swiss cross flag, lifebuoy ring & brass pendants
  - Foreground: Sculpted golden & emerald linden trees, colorful Höhematte
    flower borders & pale granite cobblestone Höheweg promenade!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _paraglider(c: PlaceSceneCanvas, cx: float, cy: float, w: float, col: str) -> None:
    hw = w * 0.5
    c.path(
        "sky_haze",
        f"M{_r(cx - hw)},{_r(cy + 2.5)}Q{_r(cx)},{_r(cy - 8.5)},{_r(cx + hw)},{_r(cy + 2.5)}"
        f"Q{_r(cx)},{_r(cy - 2.6)},{_r(cx - hw)},{_r(cy + 2.5)}Z",
        col,
        a=0.92,
    )
    c.beam("sky_haze", cx - hw * 0.62, cy + 1.8, cx, cy + 11.5, 0.55, "#342E38", a=0.68)
    c.beam("sky_haze", cx + hw * 0.62, cy + 1.8, cx, cy + 11.5, 0.55, "#342E38", a=0.68)
    c.ellipse("sky_haze", cx, cy + 12.2, 1.5, 1.8, "#2C2832")


def _draw_sky_jungfrau_paragliders_and_hotel(c: PlaceSceneCanvas) -> None:
    wl, gy = 188.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#1F2E68", "#FFB07A", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, wl + 4, "#D66866", "#FFE4A6", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 224, 114, grad=rad_grad(480, 126, 224, "#FFF6D6", "#EC7C5A", 0.54, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=13)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=29)
    mx, my = 876.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    # Iconic drifting Interlaken PARAGLIDERS soaring past Jungfrau!
    for px_g, py_g, pw_g, col_g in [
        (338, 60, 22, "#E05A4E"),
        (430, 42, 19, "#2A8FA8"),
        (548, 52, 21, "#EAB238"),
        (642, 68, 18, "#3A9462"),
    ]:
        _paraglider(c, px_g, py_g, pw_g, col_g)
    for i in range(32):
        sx = 20 + ((i * 219 + (i % 5) * 41 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Framed distant sunlit Jungfrau peak peeking cleanly above the Höhematte gap!
    c.poly("far_horizon", [(212, wl), (274, 114), (356, 128), (434, 80), (480, 42), (528, 82), (602, 124), (696, 116), (754, wl)], grad=lin_grad(300, 42, 680, wl, "#686E84", "#40495E"))
    c.poly("far_horizon", [(434, 80), (480, 42), (494, 78), (456, 114), (416, 110)], "#F8D8C2", a=0.88)
    c.poly("far_horizon", [(480, 42), (528, 82), (546, 108), (492, 114), (482, 76)], "#E6EEF4", a=0.82)
    c.cirrus_streak(480, 126, 260, 5.2, "#F8EAE2", 0.22)
    # Lush forested Harder Kulm / Rugen green foothills
    c.path("mid_landmark", f"M212,{wl}Q324,142,480,158Q624,142,754,{wl}Z", "#2E5B42")
    for i in range(96):
        fx = 224 + ((i * 41 + (i // 6) * 19) % 518)
        fy = 152 + ((i * 11) % 34)
        c.ellipse("mid_landmark", fx, fy, 7.6 + (i % 3) * 2.4, 4.4 + (i % 2) * 1.6, "#264B37" if i % 2 else "#3A6E4E", a=0.90)

    # HERO LANDMARK: Historic twin-cupola cream Belle Époque GRAND HOTEL (x=344..616)!
    hx, hw, htop = 348.0, 264.0, 132.0
    c.rect("mid_landmark", hx, htop, hw, wl - htop + 2, grad=lin_grad(hx, htop, hx + hw, htop, "#F4EDE0", "#DBD0BE"))
    c.poly("mid_landmark", [(hx - 4, htop), (hx + 16, htop - 16), (hx + hw - 16, htop - 16), (hx + hw + 4, htop)], "#465460")
    # Twin verdigris copper corner cupolas flanking the grand hotel crest!
    for tx_c in (hx + 4.0, hx + hw - 42.0):
        c.rect("mid_landmark", tx_c, htop - 22, 38, 22, "#EAE2D2")
        c.path("mid_landmark", f"M{tx_c - 3},{htop - 22}Q{tx_c + 19},{htop - 52},{tx_c + 41},{htop - 22}Z", "#528E82")
        c.rect("mid_landmark", tx_c + 18, htop - 48, 2.0, 14, "#E8BA54")
        c.rect("mid_landmark", tx_c + 11, htop - 15, 16, 12, "#243440")
        c.rect("lit_night", tx_c + 12.2, htop - 13.8, 13.6, 9.6, "#FFE29C", a=0.84)
    # Central arched grand clock pediment
    c.poly("mid_landmark", [(444, htop), (458, htop - 22), (502, htop - 22), (516, htop)], "#EFE6D6")
    c.ellipse("mid_landmark", 480, htop - 11, 6.2, 6.2, "#FAF4E6")
    c.ellipse("lit_night", 480, htop - 11, 4.8, 4.8, "#FFE8A8", a=0.86)
    # Rhythmic lit rows of Grand Hotel guest windows
    for ry in (htop + 8, htop + 28):
        for wx_h in range(int(hx) + 18, int(hx + hw) - 34, 24):
            c.rect("mid_landmark", wx_h, ry, 12, 14, "#2A3A46", rx=1.2)
            c.rect("lit_night", wx_h + 1.4, ry + 1.4, 9.2, 11.2, "#FFE49C", a=0.84 if (wx_h + ry) % 3 else 0.56)
    for fi in range(74):
        c.rect("mid_landmark", hx + 8 + ((fi * 31) % 246), htop + 6 + ((fi * 17) % 44), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9C8E7C", a=0.25)

    # Sparkling turquoise Aare River canal connecting Lake Thun & Lake Brienz!
    c.rect("mid_water", 218, wl, 530, gy - wl, grad=lin_grad(218, wl, 218, gy, "#1D8092", "#124E5E"))
    for i in range(14):
        c.wave_glint("mid_water", 480 + ((i * 7) % 15) - 7, wl + 4 + i * 3.0, 134 - i * 5.8, 1.7, "#FFE2AC", 0.44 - i * 0.025)
    for i in range(310):
        c.wave_glint("mid_water", 224 + ((i * 79) % 514), wl + 2 + ((i * 15) % 40), 7 + (i % 4) * 5, 0.95, "#A8ECF0", 0.28 + (i % 3) * 0.06)


def _draw_confiserie_and_boathouse(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Belle Époque Höheweg CONFISERIE & WATCHMAKER (x=8..236)
    bx, bw, btop = 8.0, 228.0, 82.0
    c.poly("mid_architecture", [(bx - 4, btop), (bx + 16, btop - 24), (bx + bw - 16, btop - 24), (bx + bw + 4, btop)], grad=lin_grad(bx, btop - 24, bx, btop, "#4E5C68", "#343F4A"))
    for dx_d in (bx + 36, bx + 104, bx + 172):
        c.rect("mid_architecture", dx_d, btop - 18, 18, 18, "#EFE5D2", rx=1.4)
        c.rect("mid_architecture", dx_d + 3.0, btop - 14, 12, 11, "#243440")
        c.rect("lit_night", dx_d + 3.8, btop - 13.2, 10.4, 9.4, "#FFE29C", a=0.82)
        c.poly("mid_architecture", [(dx_d - 2, btop - 18), (dx_d + 9, btop - 25), (dx_d + 20, btop - 18)], "#343F4A")
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F5EFE2", "#DCD2C0"))
    for fi in range(74):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 218), btop + 6 + ((fi * 17) % 134), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9C8E7C", a=0.25)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#C4A878", "#FAF2DC", "#6E5A38")
    for wx in (bx + 24, bx + 96, bx + 168):
        c.rect("mid_architecture", wx, btop + 16, 36, 36, "#FAF4E6")
        c.rect("mid_architecture", wx + 2.2, btop + 18.5, 31.6, 31, "#243440")
        c.rect("mid_architecture", wx + 17.5, btop + 18, 1.0, 32, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, btop + 19, 30.4, 30, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, btop + 18.5, 1.0, 31, "#362820", a=0.88)
    # Recessed Swiss Confiserie & Watchmaker vitrine
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 52, bw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for ci, ccol in enumerate(["#563022", "#C89648", "#3E2218", "#E8B654"]):
            c.rect(layer_name, bx + 26 + ci * 18, gy - 25, 11, 7.2, ccol, rx=1.4)
        c.ellipse(layer_name, bx + 114, gy - 34, 6.2, 6.2, "#FAF4E6")
        c.rect(layer_name, bx + 152, gy - 48, 28, 34, "#8E2834")
        c.rect(layer_name, bx + 156, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#6E2832" if layer_name == "mid_architecture" else "#4C1A22")
    for lp_x in (bx + 44, bx + 84, bx + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#C83430", "#FAF4E4", "#381212")

    # 2. Right: Lakeside white-and-emerald BOOTSVERLEIH ticket pavilion + Swiss flag! (x=728..952)
    px, pw, ptop = 728.0, 224.0, 96.0
    c.rect("mid_architecture", px + 186, ptop - 48, 2.0, 48, "#3C4044")
    c.rect("mid_architecture", px + 188, ptop - 46, 22, 15, "#C83430")
    c.rect("mid_architecture", px + 197.2, ptop - 43.2, 3.6, 9.6, "#FAF6EE")
    c.rect("mid_architecture", px + 194.2, ptop - 40.2, 9.6, 3.6, "#FAF6EE")
    c.poly("mid_architecture", [(px - 8, ptop + 2), (px + 14, ptop - 22), (px + pw - 14, ptop - 22), (px + pw + 8, ptop + 2)], "#3E4A56")
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#F4EFE4", "#DCD3C2"))
    for fi in range(68):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 126), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9C8E7C", a=0.25)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#2F6652", "#5C9880", "#18382C")
    for wx in (px + 24, px + 92, px + 160):
        c.rect("mid_architecture", wx - 4, ptop + 14, 3.8, 32, "#2F6652")
        c.rect("mid_architecture", wx + 34.2, ptop + 14, 3.8, 32, "#2F6652")
        c.rect("mid_architecture", wx, ptop + 14, 34, 32, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ptop + 16.5, 29.6, 27, "#243440")
        c.rect("mid_architecture", wx + 16.5, ptop + 16, 1.0, 28, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 17, 28.4, 26, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 16.5, ptop + 16.5, 1.0, 27, "#362820", a=0.88)
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        # Red-and-white lifebuoy ring hung on the boathouse counter!
        c.ellipse(layer_name, px + 52, gy - 26, 7.6, 7.6, "#FAF6EE")
        c.ellipse(layer_name, px + 52, gy - 26, 3.6, 3.6, "#5A4230" if layer_name == "mid_architecture" else "#FFD888")
        c.rect(layer_name, px + 44.5, gy - 27.6, 4.0, 3.2, "#C83430")
        c.rect(layer_name, px + 55.5, gy - 27.6, 4.0, 3.2, "#C83430")
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#2F6652")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#2F6652" if layer_name == "mid_architecture" else "#204638")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#2F6652", "#FAF4E4", "#182E26")


def _draw_hoheweg_promenade_and_flora(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid pale granite cobblestone Höheweg promenade!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#A49E96", "#746F68"))
    stone_cols = ["#B8B2A9", "#9A948C", "#C6BEB4", "#88837C"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 24 + row * 4
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.6, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.82)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.8, "#EBE4DA", a=0.28)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F0E8DE" if i % 2 else "#4A4640", a=0.22)
    # Colorful Höhematte flower planters framing the Grand Hotel & Jungfrau!
    for pl_x in (294, 666):
        c.rect("near_street", pl_x - 10, gy - 14, 20, 14, "#9A5236", rx=1.6)
        for dx, col in [(-6, "#E04E72"), (-2, "#F2CE42"), (3, "#C8344E"), (7, "#5E96C6")]:
            c.ellipse("near_street", pl_x + dx, gy - 20, 4.0, 5.2, "#346444")
            c.ellipse("near_street", pl_x + dx, gy - 23.5, 2.8, 2.6, col)
    c.botanical_tree(254, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=17)
    c.botanical_tree(708, gy, 118, 29, 21, "#2F5842", "#4B805E", "#78AE7C", "#ACD6A0", seed=29)
    for lx in (238, 376, 584, 724):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_interlaken() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ch/bernese_oberland/interlaken",
        "Interlaken",
        "Paragliders · Grand Hotel · Jungfrau · Bootsverleih",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_jungfrau_paragliders_and_hotel(c)
    _draw_confiserie_and_boathouse(c)
    _draw_hoheweg_promenade_and_flora(c)
    return c.to_scene_dict()
