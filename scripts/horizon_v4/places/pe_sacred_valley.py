"""#086 Sacred Valley, Peru — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Urubamba Andenes & Inca Terraces (shard-03!):
  - High-altitude Andean twilight with luminous peach-rose-indigo gradient,
    wispy cirrus bands, crescent moon, soaring Andean condors & 32 stars
  - Hero landmark: Towering snow-dusted CORDILLERA URUBAMBA peak in golden
    alpenglow rising above stepped crescent Inca agricultural stone ANDENES
    terraces, dry-stone trapezoidal citadel gateway & emerald Urubamba River!
  - Left architecture: Warm ochre-adobe Sacred Valley weaving cooperative
    draped in vibrant hand-woven Quechua AGUAYO textiles (crimson, indigo,
    marigold, turquoise!), exposed cedar vigas & clay barrel tiles
  - Right architecture: Polygonal Inca-ashlar plinth & cream-adobe CAFÉ /
    CHICHERÍA with terracotta amphorae, carved wooden door & brass pendants
  - Foreground: Sculpted silver-green Andean eucalyptus trees, sacred crimson
    kantuta blooms & hand-laid polygonal riverstone valley promenade!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_cordillera_and_andenes(c: PlaceSceneCanvas) -> None:
    wl, gy = 188.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#1F2A62", "#FFB076", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, wl + 4, "#D66662", "#FFE2A4", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 224, 114, grad=rad_grad(480, 128, 224, "#FFF6D4", "#EC7C56", 0.56, 0.0))
    c.cirrus_streak(252, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(706, 20, 202, 3.2, "#F6C4D4", 0.28)
    c.cumulus_bank(338, 44, 146, 13, "#6A5C92", "#D28094", "#FFE0B6", a=0.38, seed=11)
    c.cumulus_bank(684, 38, 158, 14, "#5C548E", "#C47E92", "#FAD4AE", a=0.36, seed=31)
    mx, my = 876.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    # Soaring Andean condors over the Cordillera Urubamba!
    for bx, by, s in [(386, 52, 0.90), (424, 42, 0.72), (558, 48, 0.78)]:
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

    # Distant snow-dusted Cordillera Urubamba (Nevado Verónica alpenglow!)
    c.poly("far_horizon", [(212, wl), (274, 108), (336, 128), (412, 82), (478, 44), (518, 76), (562, 62), (618, 106), (694, 124), (754, wl)], grad=lin_grad(300, 44, 680, wl, "#6E6E8A", "#434A64"))
    c.poly("far_horizon", [(412, 82), (478, 44), (492, 74), (446, 108), (398, 104)], "#F6D2BA", a=0.86)
    c.poly("far_horizon", [(478, 44), (518, 76), (562, 62), (576, 92), (512, 104), (484, 80)], "#E4ECF2", a=0.80)
    c.poly("far_horizon", [(274, 108), (304, 128), (262, 134)], "#EAEFF4", a=0.68)
    c.cirrus_streak(480, 126, 260, 5.2, "#F8EAE2", 0.24)

    # HERO LANDMARK: Stepped crescent Inca agricultural ANDENES terraces & trapezoidal gateway!
    terrace_cols = [("#6D8A46", "#888074"), ("#5E7A3C", "#7A7266"), ("#4F6A34", "#6E665C"), ("#40582B", "#625B52")]
    for ti, (grass_c, wall_c) in enumerate(terrace_cols):
        ty_top = 122 + ti * 16
        spread = ti * 38
        # Curved green terrace crop deck + battered stone retaining wall
        c.path("mid_landmark", f"M{288 - spread},{ty_top + 18}Q480,{ty_top - 10},{672 + spread},{ty_top + 18}L{672 + spread},{ty_top + 28}Q480,{ty_top + 2},{288 - spread},{ty_top + 28}Z", grass_c)
        c.path("mid_landmark", f"M{288 - spread},{ty_top + 20}Q480,{ty_top - 6},{672 + spread},{ty_top + 20}L{672 + spread},{ty_top + 32}Q480,{ty_top + 6},{288 - spread},{ty_top + 32}Z", wall_c)
        # Fitted Inca dry-stone course flecks tucked cleanly inside each curved retaining wall!
        for fi in range(34 + ti * 8):
            frac = (fi + 0.5) / (34 + ti * 8)
            fx = (288 - spread) + frac * (384 + 2 * spread)
            fy_curve = ty_top + 20 - 26 * frac * (1 - frac) * 4
            fy = fy_curve + 2.0 + (fi % 2) * 4.2
            if 228 < fx < 732:
                c.rect("mid_landmark", fx, fy, 6.2, 3.4, "#9A9286" if fi % 2 else "#524C44", a=0.52)
    # Iconic hilltop Inca dry-stone lookout wall & trapezoidal doorway!
    c.poly("mid_landmark", [(444, 120), (450, 96), (510, 96), (516, 120)], "#8A8276")
    c.poly("mid_landmark", [(450, 96), (480, 82), (510, 96)], "#746C62")
    c.poly("mid_landmark", [(470, 120), (473, 102), (487, 102), (490, 120)], "#2F2C2A")
    c.ellipse("lit_night", 480, 110, 3.0, 3.2, "#FFE498", a=0.80)
    c.glow_halo(480, 110, 14, "#FFE296", "#E89242", 0.26)
    # Roaring emerald Urubamba River strip winding past the lowest terrace!
    c.rect("mid_water", 218, wl, 530, gy - wl, grad=lin_grad(218, wl, 218, gy, "#1E7886", "#134B56"))
    for i in range(14):
        c.wave_glint("mid_water", 480 + ((i * 7) % 15) - 7, wl + 4 + i * 3.0, 134 - i * 5.8, 1.7, "#FFE2AC", 0.44 - i * 0.025)
    for i in range(280):
        c.wave_glint("mid_water", 224 + ((i * 79) % 514), wl + 2 + ((i * 15) % 38), 7 + (i % 4) * 5, 0.95, "#A6E4EA", 0.28 + (i % 3) * 0.06)


def _draw_weaver_house_and_chicheria(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Ochre-Adobe Sacred Valley Weaving Cooperative & Quechua Aguayo Market (x=8..234)
    bx, bw, btop = 8.0, 226.0, 88.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#DFAC62", "#B8843E"))
    for fi in range(78):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 216), btop + 6 + ((fi * 17) % 134), 3.8, 1.3, "#F8D89E" if fi % 2 else "#845A24", a=0.26)
    c.poly("mid_architecture", [(bx - 8, btop), (bx + 14, btop - 20), (bx + bw - 14, btop - 20), (bx + bw + 8, btop)], "#A64A34")
    for ti in range(18):
        c.rect("mid_architecture", bx + 10 + ti * 12, btop - 18, 4.0, 17, "#C86244" if ti % 2 else "#863826", a=0.52)
    # Projecting cedar roof vigas beneath clay eaves
    for vx_v in range(int(bx) + 12, int(bx + bw) - 6, 18):
        c.rect("mid_architecture", vx_v, btop + 1.5, 4.0, 4.5, "#5A3B24")
    # Upper cobalt shuttered windows + vibrant woven Quechua AGUAYO blankets draped under eaves!
    for wx in (bx + 24, bx + 98, bx + 170):
        c.rect("mid_architecture", wx - 4, btop + 18, 3.8, 32, "#2C648E")
        c.rect("mid_architecture", wx + 34.2, btop + 18, 3.8, 32, "#2C648E")
        c.rect("mid_architecture", wx, btop + 18, 34, 32, "#F6F0E4")
        c.rect("mid_architecture", wx + 2.2, btop + 20.5, 29.6, 27, "#243440")
        c.rect("mid_architecture", wx + 16.5, btop + 20, 1.0, 28, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, btop + 21, 28.4, 26, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 16.5, btop + 20.5, 1.0, 27, "#362820", a=0.88)
    # Wooden hanging rod + vibrant woven Quechua textiles hung along the arcade beam!
    c.rect("mid_architecture", bx + 14, gy - 70.5, bw - 28, 2.4, "#5A3B24", rx=1.0)
    for ti, (tx_a, base_c, stripe_a, stripe_b) in enumerate([
        (bx + 18, "#C8344E", "#F0B838", "#2B6EA0"),
        (bx + 54, "#2B6EA0", "#E85C84", "#F2CE42"),
        (bx + 90, "#6E3A86", "#42A28E", "#F47E4E"),
        (bx + 126, "#D85A36", "#FAF0DC", "#2B6EA0"),
        (bx + 162, "#C8344E", "#42A28E", "#F0B838"),
    ]):
        c.rect("mid_architecture", tx_a, gy - 68, 28, 17, base_c, rx=1.0)
        c.rect("mid_architecture", tx_a, gy - 63, 28, 3.2, stripe_a)
        c.rect("mid_architecture", tx_a, gy - 57, 28, 2.6, stripe_b)
    # Ground-floor warm recessed weaving shop & doorway
    c.rect("mid_architecture", bx + 12, gy - 50, bw - 24, 50, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 48, bw - 28, 34, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for ri, rcol in enumerate(["#C8344E", "#F0B838", "#2B6EA0", "#42A28E", "#6E3A86"]):
            c.ellipse(layer_name, bx + 32 + ri * 16, gy - 22, 4.6, 4.6, rcol)
        c.rect(layer_name, bx + 160, gy - 44, 26, 30, "#2C648E")
        c.rect(layer_name, bx + 164, gy - 40, 18, 16, "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#7E5634" if layer_name == "mid_architecture" else "#5A3C24")
    for lp_x in (bx + 48, bx + 98, bx + 140):
        c.rect("lit_night", lp_x - 0.6, gy - 48, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 39, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 39, 10, "#FFE498", "#E89242", 0.30)

    # 2. Right: Cream-Adobe & Fitted Polygonal Inca-Ashlar Plinth CHICHERÍA Café (x=736..952)
    px, pw, ptop = 736.0, 216.0, 92.0
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#F4ECE0", "#DBD0BE"))
    for fi in range(74):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 206), ptop + 6 + ((fi * 17) % 128), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9C8E7C", a=0.25)
    c.poly("mid_architecture", [(px - 6, ptop), (px + 12, ptop - 18), (px + pw - 12, ptop - 18), (px + pw + 6, ptop)], "#A64A34")
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#C46246", "#F8DCCE", "#6E3224")
    # Classic teal wooden colonial balcony spanning upper windows
    for wx in (px + 24, px + 90, px + 156):
        c.rect("mid_architecture", wx - 4, ptop + 14, 3.8, 34, "#2F6C72")
        c.rect("mid_architecture", wx + 34.2, ptop + 14, 3.8, 34, "#2F6C72")
        c.rect("mid_architecture", wx, ptop + 14, 34, 34, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ptop + 16.5, 29.6, 29, "#243440")
        c.rect("mid_architecture", wx + 16.5, ptop + 16.5, 1.0, 29, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 17, 28.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 16.5, ptop + 16.5, 1.0, 29, "#362820", a=0.88)
    # Recessed chichería doorway & stacked terracotta amphorae atop polygonal Inca-ashlar base!
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for ax_p in (px + 34, px + 56, px + 78):
            c.ellipse(layer_name, ax_p, gy - 21, 5.8, 7.6, "#C4623E")
            c.rect(layer_name, ax_p - 3.2, gy - 29.5, 6.4, 3.2, "#A84E2E")
        c.path(layer_name, f"M{px + 144},{gy - 14}L{px + 144},{gy - 42}Q{px + 157},{gy - 51},{px + 170},{gy - 42}L{px + 170},{gy - 14}Z", "#2F6C72")
        c.path(layer_name, f"M{px + 147},{gy - 18}L{px + 147},{gy - 39}Q{px + 157},{gy - 46},{px + 167},{gy - 39}L{px + 167},{gy - 18}Z", "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#7C766E" if layer_name == "mid_architecture" else "#5A5650")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#C84A3E", "#FAF4E4", "#321614")


def _draw_inca_promenade_and_flora(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid irregular polygonal Inca riverstone promenade!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E968A", "#6B655D"))
    stone_cols = ["#B0A89C", "#948C82", "#C0B6A6", "#827B72"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 13) % 12) - 5
            c.rect("ground_surface", x_cur + 1.2, ry + 1.0, w - 2.4, 10.6, stone_cols[idx % len(stone_cols)], rx=3.2, a=0.82)
            c.rect("ground_surface", x_cur + 2.4, ry + 1.8, w - 5.0, 2.0, "#E4DACB", a=0.28)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#EAE0D2" if i % 2 else "#48423C", a=0.22)
    # Sacred crimson-and-gold kantuta flowering planters flanking the Urubamba vista!
    for pl_x in (294, 666):
        c.rect("near_street", pl_x - 10, gy - 14, 20, 14, "#9A5236", rx=1.6)
        for dx, col in [(-6, "#C8344E"), (-2, "#F0B838"), (3, "#C8344E"), (7, "#E85C42")]:
            c.ellipse("near_street", pl_x + dx, gy - 20, 4.0, 5.2, "#346444")
            c.ellipse("near_street", pl_x + dx, gy - 23.5, 2.8, 2.6, col)
    # Sculpted silver-green Andean eucalyptus trees framing Cordillera Urubamba!
    c.botanical_tree(250, gy, 124, 30, 22, "#2F5852", "#4B8074", "#7AA896", "#B0D4C0", seed=7)
    c.botanical_tree(716, gy, 122, 31, 22, "#2F5852", "#4B8074", "#7AA896", "#B0D4C0", seed=17)
    # Forged-iron Andean lantern posts (flanking cleanly clear of central Inca doorway!)
    for lx in (238, 368, 592, 730):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_sacred_valley() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "pe/sacred_valley",
        "Sacred Valley",
        "Cordillera Urubamba · Inca Andenes · Quechua Aguayos · Riverstone Lane",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_cordillera_and_andenes(c)
    _draw_weaver_house_and_chicheria(c)
    _draw_inca_promenade_and_flora(c)
    return c.to_scene_dict()
