"""#088 Ollantaytambo, Peru — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Temple Hill Terraces & Living Inca Canal (shard-03):
  - High-altitude golden-coral-indigo Andean sunset over Pinkuylluna cliffs,
    cirrus bands, crescent moon, soaring condors & 32 Blue Hour stars
  - Hero landmark: Monumental steep straight-edged TEMPLE HILL masonry
    terraces rising to the rose-pink granite WALL OF THE SIX MONOLITHS
    (Temple of the Sun) with diagonal Inca stone stairs + distant Qollqa
    storehouses clinging to the steep russet cliffside!
  - Left architecture: Authentic living Inca CANCHA stone-and-adobe house
    with trapezoidal lintel doorway, thick golden thatched ichu-grass roof
    & hanging dried Andean corn cobs
  - Right architecture: Corner adobe panadería with brick chimney smoke
    wisp, cobalt shutters, terracotta barrel tiles & glowing Edison pendants
  - Foreground: Iconic Ollantaytambo Inca flagstone lane split cleanly by
    a gleaming stone-lined running mountain ACEQUIA water canal!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_temple_hill_and_qollqas(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#202A60", "#FFA870", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 196, "#D8645E", "#FFE0A0", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 224, 114, grad=rad_grad(480, 126, 224, "#FFF6D4", "#EC7C56", 0.56, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=19)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=37)
    mx, my = 876.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for bx, by, s in [(394, 48, 0.86), (434, 38, 0.70)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 10 * s)},{_r(by)}Q{_r(bx - 4 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.5 * s)}"
            f"Q{_r(bx + 4 * s)},{_r(by - 4 * s)},{_r(bx + 10 * s)},{_r(by)}"
            f"Q{_r(bx + 4 * s)},{_r(by - 1.5 * s)},{_r(bx)},{_r(by + 1.8 * s)}"
            f"Q{_r(bx - 4 * s)},{_r(by - 1.5 * s)},{_r(bx - 10 * s)},{_r(by)}Z",
            "#2E2436",
            a=0.76,
        )
    for i in range(32):
        sx = 20 + ((i * 219 + (i % 5) * 41 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Steep Pinkuylluna rocky mountain shoulder (right flank) w/ clinging Inca QOLLQA grain storehouses!
    c.poly("far_horizon", [(520, gy), (586, 114), (636, 76), (696, 88), (762, gy)], grad=lin_grad(540, 76, 740, gy, "#826B62", "#524646"))
    for fi in range(110):
        fx = 556 + ((fi * 29) % 184)
        fy = 104 + ((fi * 17) % 116)
        c.rect("far_horizon", fx, fy, 4.4, 1.3, "#B89A88" if fi % 2 else "#3E3434", a=0.34)
    for qi, (qx, qy) in enumerate([(624, 112), (642, 116), (660, 120), (634, 134), (652, 138)]):
        c.rect("far_horizon", qx, qy, 13, 10, "#B8A28E")
        c.poly("far_horizon", [(qx - 1.5, qy), (qx + 6.5, qy - 4.0), (qx + 14.5, qy)], "#8A6D54")
        c.rect("far_horizon", qx + 2.5, qy + 3.0, 2.2, 4.2, "#322A26")
        c.rect("far_horizon", qx + 8.0, qy + 3.0, 2.2, 4.2, "#322A26")
    # Distant western valley peak rising behind Temple Hill
    c.poly("far_horizon", [(212, gy), (262, 108), (316, 124), (378, 92), (434, 128), (520, gy)], "#566374", a=0.88)
    c.cirrus_streak(480, 126, 260, 5.2, "#F8EAE2", 0.22)

    # HERO LANDMARK: Monumental steep straight-edged TEMPLE HILL & WALL OF THE SIX MONOLITHS (x=254..586)!
    # Seven stepped battered stone masonry terraces rising straight up the cliff!
    for ti in range(7):
        tw = 328 - ti * 30
        tx0 = 418 - tw * 0.5
        ty = gy - 16 - ti * 17
        # Emerald grass terrace ledge + battered rose-grey granite retaining wall
        c.rect("mid_landmark", tx0, ty - 4.2, tw, 5.0, "#5B7A3B" if ti % 2 == 0 else "#6B8A45")
        c.rect("mid_landmark", tx0, ty, tw, 13.5, "#8E7E74" if ti % 2 == 0 else "#7E6E66")
        # Fitted polygonal masonry flecks strictly inside each terrace wall band
        n_st = max(8, int(tw // 12))
        for si in range(n_st):
            fx = tx0 + 3 + si * (tw - 8) / n_st
            c.rect("mid_landmark", fx, ty + 2.0 + (si % 2) * 4.2, 8.2, 3.6, "#A6968A" if si % 2 else "#5E524A", a=0.52)
    # Steep diagonal Inca stone staircase climbing right up the terraces!
    c.poly("mid_landmark", [(332, gy - 10), (350, gy - 10), (414, gy - 122), (398, gy - 122)], "#B4A498")
    for st_i in range(18):
        sy_s = gy - 14 - st_i * 6.0
        sx_s = 335 + st_i * 3.6
        c.rect("mid_landmark", sx_s, sy_s, 14, 1.5, "#6A5E56", a=0.68)
    # Iconic rose-pink granite WALL OF THE SIX MONOLITHS crowning the summit!
    mon_y = gy - 150.0
    c.rect("mid_landmark", 342, mon_y, 152, 22, "#7C645A")
    mon_cols = ["#C68E7E", "#B88072", "#CE9686", "#B27A6C", "#C48B7B", "#BA8274"]
    for mi in range(6):
        mx_m = 348 + mi * 23.5
        c.rect("mid_landmark", mx_m, mon_y - 2, 19.5, 22, mon_cols[mi], rx=1.4)
        c.rect("mid_landmark", mx_m + 19.5, mon_y - 1, 2.8, 20, "#6A5248", a=0.72)
    # Sunlit warm alpenglow wash & tiny sacred temple lantern niche
    c.ellipse("lit_night", 418, mon_y + 9, 2.8, 3.0, "#FFE6A2", a=0.80)
    c.glow_halo(418, mon_y + 9, 14, "#FFE296", "#E89242", 0.24)
    # Base terrace greenery & scrub bushes
    for i in range(110):
        fx = 228 + ((i * 37) % 506)
        fy = gy - 6 + ((i * 7) % 7)
        c.ellipse("mid_water", fx, fy, 7.6 + (i % 3) * 2.4, 3.8 + (i % 2) * 1.4, "#365E42" if i % 2 else "#4C7A50", a=0.92)


def _draw_cancha_and_panaderia(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Authentic living Inca CANCHA dwelling with ichu-grass thatch roof (x=8..232)
    bx, bw, btop = 8.0, 224.0, 96.0
    # Thick golden-ochre thatched ichu-grass pitched roof!
    c.poly("mid_architecture", [(bx - 12, btop + 6), (bx + bw * 0.5, btop - 32), (bx + bw + 12, btop + 6)], grad=lin_grad(bx, btop - 32, bx, btop + 6, "#D8A958", "#946C2E"))
    for ti in range(30):
        tx_r = bx - 6 + ti * ((bw + 12) / 30.0)
        c.poly("mid_architecture", [(tx_r, btop + 2), (tx_r + 3.8, btop + 11), (tx_r + 7.6, btop + 2)], "#B4863C" if ti % 2 else "#9A702E")
    # Sun-baked ochre adobe upper wall + pink-granite Inca masonry base!
    c.rect("mid_architecture", bx, btop, bw, gy - btop - 52, grad=lin_grad(bx, btop, bx + bw, btop, "#E0B478", "#BC9058"))
    for fi in range(62):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 214), btop + 12 + ((fi * 17) % 68), 3.8, 1.3, "#F6DCAC" if fi % 2 else "#8C6636", a=0.25)
    # Upper cobalt shuttered windows + hanging dried Andean corn cobs!
    for wx in (bx + 26, bx + 112):
        c.rect("mid_architecture", wx - 4, btop + 20, 3.8, 30, "#2C648E")
        c.rect("mid_architecture", wx + 36.2, btop + 20, 3.8, 30, "#2C648E")
        c.rect("mid_architecture", wx, btop + 20, 36, 30, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, btop + 22.5, 31.6, 25, "#243440")
        c.rect("mid_architecture", wx + 17.5, btop + 22, 1.0, 26, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, btop + 23, 30.4, 24, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, btop + 22.5, 1.0, 25, "#362820", a=0.88)
    for cx_c in (bx + 186, bx + 194, bx + 202):
        c.ellipse("mid_architecture", cx_c, btop + 26, 2.8, 7.2, "#E8B03C" if cx_c != bx + 194 else "#B8423E")
    # Fitted pink-granite lower Inca cancha wall + iconic trapezoidal double-jamb doorway!
    wall_top = gy - 52.0
    c.rect("mid_architecture", bx, wall_top, bw, 52, "#786258")
    stone_cols = ["#9C8276", "#826A60", "#B09688", "#705C54"]
    for ri, rh in enumerate([18, 17, 17]):
        ry = wall_top + sum([18, 17, 17][:ri])
        xc = bx + 2
        idx = ri * 5
        while xc < bx + bw - 2:
            w = 20 + ((idx * 13) % 14)
            w = min(w, bx + bw - 2 - xc)
            c.rect("mid_architecture", xc + 0.8, ry + 0.8, w - 1.6, rh - 1.6, stone_cols[idx % 4], rx=2.0)
            xc += w
            idx += 1
    for layer_name in ("mid_architecture", "lit_night"):
        c.poly(layer_name, [(bx + 132, gy), (bx + 139, gy - 44), (bx + 179, gy - 44), (bx + 186, gy)], "#2E241E")
        c.poly(layer_name, [(bx + 138, gy), (bx + 144, gy - 39), (bx + 174, gy - 39), (bx + 180, gy)], "#FFD888" if layer_name == "lit_night" else "#6A4E38", a=0.84)
        c.rect(layer_name, bx + 132, gy - 48, 54, 6.0, "#B09688" if layer_name == "mid_architecture" else "#8A7468", rx=1.2)
    c.ellipse("lit_night", bx + 122, gy - 34, 2.8, 3.0, "#FFF4C4", a=0.96)
    c.glow_halo(bx + 122, gy - 34, 11, "#FFE498", "#E89242", 0.30)

    # 2. Right: Adobe corner village panadería & clay oven chimney (x=728..952)
    px, pw, ptop = 728.0, 224.0, 92.0
    c.rect("mid_architecture", px + 168, ptop - 40, 20, 42, "#9A5236")
    for cx_s, cy_s, rx_s in [(px + 180, ptop - 48, 6.5), (px + 190, ptop - 55, 8.5), (px + 204, ptop - 62, 10.5)]:
        c.ellipse("sky_haze", cx_s, cy_s, rx_s, rx_s * 0.56, "#F6EEE6", a=0.34)
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#F2E9DA", "#D8CCBA"))
    for fi in range(74):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 128), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9A8C7A", a=0.25)
    c.poly("mid_architecture", [(px - 6, ptop), (px + 12, ptop - 18), (px + pw - 12, ptop - 18), (px + pw + 6, ptop)], "#A64A34")
    for ti in range(18):
        c.rect("mid_architecture", px + 10 + ti * 12, ptop - 16, 4.0, 15, "#CA6448" if ti % 2 else "#843624", a=0.52)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#C46246", "#F8DCCE", "#6E3224")
    for wx in (px + 24, px + 92, px + 160):
        c.rect("mid_architecture", wx - 4, ptop + 14, 3.8, 34, "#2C648E")
        c.rect("mid_architecture", wx + 34.2, ptop + 14, 3.8, 34, "#2C648E")
        c.rect("mid_architecture", wx, ptop + 14, 34, 34, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ptop + 16.5, 29.6, 29, "#243440")
        c.rect("mid_architecture", wx + 16.5, ptop + 16.5, 1.0, 29, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 17, 28.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 16.5, ptop + 16.5, 1.0, 29, "#362820", a=0.88)
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for bi in range(6):
            c.ellipse(layer_name, px + 32 + bi * 14, gy - 23, 5.2, 4.0, "#D49648" if bi % 2 else "#E2AE5C")
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#2C648E")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#7A624E" if layer_name == "mid_architecture" else "#5A4636")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#2C648E", "#FAF4E4", "#182D42")


def _draw_acequia_canal_and_stones(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Authentic Ollantaytambo stone-slab alley SPLIT by a sparkling running mountain ACEQUIA water canal!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E9489", "#6B635B"))
    stone_cols = ["#B0A69A", "#948A80", "#C0B4A4", "#827970"]
    for row in range(6):
        ry = gy + 3 + row * 14
        if row in (2, 3):
            continue
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 13) % 10) - 4
            c.rect("ground_surface", x_cur + 1.2, ry + 1.0, w - 2.4, 10.6, stone_cols[idx % len(stone_cols)], rx=2.6, a=0.82)
            c.rect("ground_surface", x_cur + 2.4, ry + 1.8, w - 5.0, 1.8, "#E4DACB", a=0.26)
            x_cur += w
            idx += 1
    # Running stone-lined mountain ACEQUIA water channel across the entire street!
    c.rect("ground_surface", 0, gy + 28, PLACE_VB_W, 28, "#4D4842")
    c.rect("ground_surface", 0, gy + 31, PLACE_VB_W, 22, grad=lin_grad(0, gy + 31, 0, gy + 53, "#24849E", "#17546A"))
    for i in range(390):
        c.wave_glint("ground_surface", 8 + ((i * 73) % 944), gy + 33 + ((i * 11) % 18), 8 + (i % 4) * 6, 0.95, "#B6EEF6", 0.34 + (i % 3) * 0.08)
    for i in range(260):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 24) if i % 2 == 0 else gy + 58 + ((i * 19) % 26)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#EAE0D2" if i % 2 else "#423C36", a=0.22)
    # Sculpted Andean eucalyptus/molle trees & glowing forged-iron trailhead lamps!
    c.botanical_tree(252, gy, 118, 29, 21, "#2F584A", "#4A7E66", "#78A888", "#ACD4AE", seed=9)
    c.botanical_tree(708, gy, 118, 29, 21, "#2F584A", "#4A7E66", "#78A888", "#ACD4AE", seed=21)
    for lx in (238, 374, 586, 724):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_ollantaytambo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "pe/sacred_valley/ollantaytambo",
        "Ollantaytambo",
        "Temple Hill · Six Monoliths · Qollqas · Running Inca Acequia",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_temple_hill_and_qollqas(c)
    _draw_cancha_and_panaderia(c)
    _draw_acequia_canal_and_stones(c)
    return c.to_scene_dict()
