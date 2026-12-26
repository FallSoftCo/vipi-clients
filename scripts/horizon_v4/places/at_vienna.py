"""#089 Vienna, Austria — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Stephansdom, Riesenrad & Kaffeehaus (shard-03):
  - Imperial Danube twilight with peach-rose-indigo gradient, sculpted
    cumulus banks, crescent moon, drifting swifts & 32 Blue Hour stars
  - Hero landmark: Soaring Gothic limestone STEPHANSDOM (St. Stephen's
    Cathedral) South Tower ("Steffl") & unmistakable polychrome diamond-
    zigzag glazed tile roof (emerald, gold, burgundy, cream!), flanked by
    the classic crimson WIENER RIESENRAD Ferris wheel peeking past the ridge!
  - Left architecture: Imperial cream-and-gold Gründerzeit KAFFEEHAUS with
    verdigris copper mansard roof, dormer windows, brass chandeliers,
    Sachertorte pastry vitrine & crimson scalloped awning
  - Right architecture: Pastel sage & ochre Ringstraße music-house &
    atelier with arched windows, wrought-iron Juliet balconies & glowing door
  - Foreground: Classic Viennese fan-laid granite cobblestones, sculpted
    autumn linden trees & ornate imperial twin-globe cast-iron lamps!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_stephansdom_and_riesenrad(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#222E64", "#FFA872", 0.0, 0.96))
    c.rect("sky_haze", 0, 60, PLACE_VB_W, 132, grad=lin_grad(0, 60, 0, 196, "#DA6864", "#FFE2A4", 0.0, 0.42))
    c.ellipse("sky_haze", 478, 128, 224, 114, grad=rad_grad(478, 128, 224, "#FFF6D4", "#EC7E58", 0.54, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=13)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=31)
    mx, my = 876.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 219 + (i % 5) * 41 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Distant Vienna Woods (Wienerwald) rolling indigo hills + forested canopy tufts!
    c.path("far_horizon", f"M216,{gy}Q324,132,462,146Q596,128,748,{gy}Z", "#546172", a=0.84)
    for fi in range(85):
        fx = 228 + ((fi * 43 + (fi // 6) * 19) % 508)
        fy = 148 + ((fi * 11) % 34)
        c.ellipse("far_horizon", fx, fy, 8.2 + (fi % 3) * 2.4, 4.4 + (fi % 2) * 1.6, "#3F5456" if fi % 2 else "#4E6862", a=0.82)
    # Companion Icon: Classic crimson WIENER RIESENRAD Ferris wheel (x=632, cy=124)!
    wx_r, wy_r, r_wheel = 632.0, 124.0, 38.0
    for dx_l in (-16, 16):
        c.beam("far_horizon", wx_r + dx_l, gy, wx_r + dx_l * 0.12, wy_r, 3.0, "#3E434E")
    for ring_i in range(16):
        a0 = (ring_i / 16.0) * math.tau
        a1 = ((ring_i + 1) / 16.0) * math.tau
        c.beam("far_horizon", wx_r + math.cos(a0) * r_wheel, wy_r + math.sin(a0) * r_wheel, wx_r + math.cos(a1) * r_wheel, wy_r + math.sin(a1) * r_wheel, 2.2, "#4B4F5B")
        if ring_i % 2 == 0:
            c.beam("far_horizon", wx_r, wy_r, wx_r + math.cos(a0) * r_wheel, wy_r + math.sin(a0) * r_wheel, 1.0, "#5B5F6B")
            gx_c = wx_r + math.cos(a0) * r_wheel
            gy_c = wy_r + math.sin(a0) * r_wheel
            c.rect("mid_landmark", gx_c - 4.0, gy_c - 2.0, 8.0, 5.2, "#B83E3A", rx=0.8)
            c.rect("lit_night", gx_c - 2.6, gy_c - 0.8, 5.2, 2.6, "#FFE6A2", a=0.88)

    # Distant Vienna copper-green baroque rooftops along Stephansplatz
    for bi, (rx, rw, rh, roof_c) in enumerate([
        (240, 56, 62, "#5E8B82"),
        (296, 52, 74, "#6C7884"),
        (518, 62, 68, "#5E8B82"),
        (686, 56, 64, "#746B76"),
    ]):
        c.rect("mid_water", rx, gy - rh, rw, rh, "#E4D8C4" if bi % 2 == 0 else "#D6C4AE")
        c.poly("mid_water", [(rx - 2, gy - rh), (rx + 8, gy - rh - 14), (rx + rw - 8, gy - rh - 14), (rx + rw + 2, gy - rh)], roof_c)
        for wx_d in range(int(rx) + 8, int(rx + rw) - 10, 14):
            c.rect("mid_water", wx_d, gy - rh + 12, 8, 13, "#36444E")
            if all(abs((wx_d + 4) - tx_k) > 28 for tx_k in (254, 708)):
                c.rect("lit_night", wx_d + 1.2, gy - rh + 13.2, 5.6, 10.6, "#FFE29A", a=0.76)

    # HERO LANDMARK: Gothic limestone STEPHANSDOM (x=344..520)!
    # Stepped nave body & iconic steep polychrome diamond-zigzag tiled roof!
    c.rect("mid_landmark", 380, 148, 142, gy - 148, grad=lin_grad(380, 148, 522, 148, "#E6D9C4", "#C2B29C"))
    # Steep Gothic roof with unmistakable Viennese zigzag diamond mosaic!
    c.poly("mid_landmark", [(372, 148), (451, 96), (530, 148)], "#3A5448")
    tile_cols = ["#3A7B64", "#D8A63C", "#8E3434", "#ECE4D0", "#2F4B6E"]
    for ri in range(6):
        ry = 142 - ri * 8.0
        half_w = 72 - ri * 10.5
        n_d = max(3, int((half_w * 2) // 10))
        for di in range(n_d):
            dx = (451 - half_w) + di * ((half_w * 2) / n_d) + 3
            col = tile_cols[(ri + di) % len(tile_cols)]
            c.poly("mid_landmark", [(dx, ry - 4.0), (dx + 4.4, ry), (dx, ry + 4.0), (dx - 4.4, ry)], col)
    # Tall Gothic lancet windows glowing gently at Blue Hour
    for wx_g in (400, 424, 448, 472, 496):
        c.path("mid_landmark", f"M{wx_g},{gy - 16}L{wx_g},{168}Q{wx_g + 6},{156},{wx_g + 12},{168}L{wx_g + 12},{gy - 16}Z", "#2E3A46")
        c.path("lit_night", f"M{wx_g + 1.5},{gy - 18}L{wx_g + 1.5},{169}Q{wx_g + 6},{159},{wx_g + 10.5},{169}L{wx_g + 10.5},{gy - 18}Z", "#FFD888", a=0.72)
    # Iconic soaring Gothic SOUTH TOWER ("STEFFL", x=346..390, spire apex y=24!)
    tx = 346.0
    tw = 42.0
    c.rect("mid_landmark", tx, 94, tw, gy - 94, grad=lin_grad(tx, 94, tx + tw, 94, "#ECE0CC", "#C4B49C"))
    # Stepped buttress pinnacles & Gothic clock/lancets
    for py_s, inset, h_p in [(94, 4, 24), (72, 9, 26), (48, 14, 24)]:
        c.poly("mid_landmark", [(tx + inset, py_s + 4), (tx + tw * 0.5, py_s - h_p), (tx + tw - inset, py_s + 4)], "#DFD2BC" if h_p != 24 else "#C8B8A2")
        c.rect("mid_landmark", tx + inset - 1, py_s, 4.2, 16, "#F4ECE0")
        c.rect("mid_landmark", tx + tw - inset - 3.2, py_s, 4.2, 16, "#BAA994")
    c.rect("mid_landmark", tx + tw * 0.5 - 1.0, 16, 2.0, 12, "#E8BA54")
    c.rect("mid_landmark", tx + tw * 0.5 - 4.0, 20, 8.0, 1.8, "#E8BA54")
    # Glowing clock dial on the Steffl tower
    c.ellipse("mid_landmark", tx + tw * 0.5, 118, 6.8, 6.8, "#FAF4E6")
    c.ellipse("lit_night", tx + tw * 0.5, 118, 5.4, 5.4, "#FFE8A8", a=0.88)
    c.rect("mid_landmark", tx + tw * 0.5 - 0.6, 113.5, 1.2, 4.8, "#2A2420")
    c.rect("mid_landmark", tx + tw * 0.5, 117.5, 4.0, 1.1, "#2A2420")
    c.rect("lit_night", tx + tw * 0.5 - 0.6, 113.5, 1.2, 4.8, "#2A2420", a=0.92)
    c.rect("lit_night", tx + tw * 0.5, 117.5, 4.0, 1.1, "#2A2420", a=0.92)
    for fi in range(178):
        c.rect("mid_landmark", 350 + ((fi * 23) % 168), 102 + ((fi * 17) % 116), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9A8A76", a=0.28)


def _draw_kaffeehaus_and_music_house(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Imperial Cream-and-Gold Gründerzeit Grand KAFFEEHAUS (x=8..236)
    bx, bw, btop = 8.0, 228.0, 82.0
    # Verdigris copper mansard roof & dormers!
    c.poly("mid_architecture", [(bx - 4, btop), (bx + 16, btop - 24), (bx + bw - 16, btop - 24), (bx + bw + 4, btop)], grad=lin_grad(bx, btop - 24, bx, btop, "#5C9286", "#3E6B62"))
    for dx_d in (bx + 36, bx + 104, bx + 172):
        c.rect("mid_architecture", dx_d, btop - 18, 18, 18, "#EFE5D2", rx=1.4)
        c.rect("mid_architecture", dx_d + 3.0, btop - 14, 12, 11, "#243440")
        c.rect("lit_night", dx_d + 3.8, btop - 13.2, 10.4, 9.4, "#FFE29C", a=0.82)
        c.poly("mid_architecture", [(dx_d - 2, btop - 18), (dx_d + 9, btop - 25), (dx_d + 20, btop - 18)], "#3E6B62")
    # Cream stucco imperial facade + gold cornice dentils
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F6EFE0", "#DFD4BE"))
    for fi in range(84):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 218), btop + 6 + ((fi * 17) % 134), 3.6, 1.3, "#FFFBF2" if fi % 2 else "#A69884", a=0.25)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#D8BA88", "#FAF2DC", "#7E6642")
    # Grand arched upper salon windows with gilded pediments!
    for wx in (bx + 24, bx + 96, bx + 168):
        c.rect("mid_architecture", wx - 3, btop + 13, 42, 4.0, "#D8BA88")
        c.path("mid_architecture", f"M{wx},{btop + 56}L{wx},{btop + 28}Q{wx + 18},{btop + 12},{wx + 36},{btop + 28}L{wx + 36},{btop + 56}Z", "#FAF4E6")
        c.path("mid_architecture", f"M{wx + 2.5},{btop + 54}L{wx + 2.5},{btop + 29}Q{wx + 18},{btop + 16},{wx + 33.5},{btop + 29}L{wx + 33.5},{btop + 54}Z", "#263642")
        c.rect("mid_architecture", wx + 17.5, btop + 18, 1.0, 36, "#4A5A62", a=0.72)
        c.path("lit_night", f"M{wx + 2.5},{btop + 54}L{wx + 2.5},{btop + 29}Q{wx + 18},{btop + 16},{wx + 33.5},{btop + 29}L{wx + 33.5},{btop + 54}Z", "#FFE29C", a=0.82)
        c.rect("lit_night", wx + 17.5, btop + 18, 1.0, 36, "#4A3624", a=0.88)
    # Recessed grand Viennese Kaffeehaus vitrine w/ Sachertorte pastries & brass chandeliers!
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 52, bw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        # Marble pastry counter & dark chocolate Sachertorte / Apfelstrudel cakes!
        c.rect(layer_name, bx + 20, gy - 20, 82, 4.0, "#F4EEE2")
        for ci, ccol in enumerate(["#3E241C", "#C89448", "#3E241C", "#E8B654"]):
            c.rect(layer_name, bx + 28 + ci * 18, gy - 26, 12, 6.2, ccol, rx=1.4)
        # Tall mahogany entry door w/ arched glass
        c.path(layer_name, f"M{bx + 150},{gy - 14}L{bx + 150},{gy - 44}Q{bx + 166},{gy - 53},{bx + 182},{gy - 44}L{bx + 182},{gy - 14}Z", "#563222")
        c.path(layer_name, f"M{bx + 154},{gy - 18}L{bx + 154},{gy - 40}Q{bx + 166},{gy - 47},{bx + 178},{gy - 40}L{bx + 178},{gy - 18}Z", "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#6E2832" if layer_name == "mid_architecture" else "#4C1A22")
    for lp_x in (bx + 44, bx + 84, bx + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#8E2834", "#FAF4E4", "#321016")

    # 2. Right: Pastel Sage & Ochre Ringstraße Music House (x=728..952)
    px, pw, ptop = 728.0, 224.0, 86.0
    c.poly("mid_architecture", [(px - 4, ptop), (px + 14, ptop - 22), (px + pw - 14, ptop - 22), (px + pw + 4, ptop)], grad=lin_grad(px, ptop - 22, px, ptop, "#5C6874", "#3C4652"))
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#B8C6B4", "#98A896"))
    for fi in range(78):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 132), 3.6, 1.3, "#DEE8DC" if fi % 2 else "#667864", a=0.26)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#F4ECDC", "#FFF9EE", "#5E6E5C")
    for wx in (px + 24, px + 94, px + 164):
        c.rect("mid_architecture", wx, ptop + 16, 36, 36, "#F6F0E4")
        c.rect("mid_architecture", wx + 2.2, ptop + 18.5, 31.6, 31, "#243440")
        c.rect("mid_architecture", wx + 17.5, ptop + 18, 1.0, 32, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 19, 30.4, 30, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, ptop + 18.5, 1.0, 31, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 2, ptop + 44, 40, 2.2, "#2C3034")
        for bi in range(6):
            c.rect("mid_architecture", wx + 2 + bi * 6.4, ptop + 44, 1.2, 8.5, "#2C3034")
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        # Displayed amber violins & golden brass horn silhouette inside music shop!
        for vx_v in (px + 38, px + 66):
            c.rect(layer_name, vx_v - 1.0, gy - 40, 2.0, 12, "#4A2E1C")
            c.ellipse(layer_name, vx_v, gy - 25, 4.6, 6.2, "#B86E34")
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#2E584E")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#2E584E" if layer_name == "mid_architecture" else "#204038")
    for lp_x in (px + 44, px + 92, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#2E584E", "#FAF4E4", "#182E28")


def _draw_granitpflaster_and_lamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Classic Viennese Granitpflaster pale granite cobble street!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#A49E96", "#746F68"))
    stone_cols = ["#B8B2A9", "#9A948C", "#C6BEB4", "#88837C"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 22 + row * 4
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.6, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.82)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.8, "#EBE4DA", a=0.28)
            x_cur += w
            idx += 1
    for i in range(480):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F0E8DE" if i % 2 else "#4A4640", a=0.22)
    # Sculpted golden autumn Vienna linden trees framing Stephansdom!
    c.botanical_tree(254, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=17)
    c.botanical_tree(708, gy, 118, 29, 21, "#2F5842", "#4B805E", "#78AE7C", "#ACD6A0", seed=29)
    # Ornate imperial Ringstraße globe lamp posts casting Blue-Hour pools
    for lx in (238, 384, 578, 722):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_vienna() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "at/vienna",
        "Vienna",
        "Stephansdom · Wiener Riesenrad · Grand Kaffeehaus · Music House",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_stephansdom_and_riesenrad(c)
    _draw_kaffeehaus_and_music_house(c)
    _draw_granitpflaster_and_lamps(c)
    return c.to_scene_dict()
