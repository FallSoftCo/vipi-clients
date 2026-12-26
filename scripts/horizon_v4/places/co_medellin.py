"""#085 Medellín, Colombia — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Aburrá Valley, Metrocable & Eterna Primavera (shard-02):
  - Luminous Andean valley sunset with peach-rose-indigo clouds, sun shafts,
    crescent moon, drifting birds & 32 Blue Hour stars
  - Hero landmark: Lush emerald Aburrá Valley mountain slopes studded with
    climbing terracotta hillside barrio houses + soaring diagonal steel
    METROCABLE gondola line carrying colorful red, amber & teal cabins!
  - Left architecture: Vibrant Comuna 13-inspired cobalt & saffron terrace
    house with geometric folk mural panels, overflowing Feria de las Flores
    flower baskets & glowing tinto coffee shop (brass pendants & pastries!)
  - Right architecture: Warm cream-and-brick Antioquian colonial panadería
    & orchid gallery with red clay barrel tiles, timber balconies & awning
  - Foreground: Sculpted blooming golden guayacán amarillo & emerald trees,
    heliconia flower planters, warm globe lamps & hand-laid brick/stone
    valley plaza!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_aburra_and_metrocable(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 188, grad=lin_grad(0, 0, 0, 188, "#223068", "#FFA872", 0.0, 0.96))
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 126, grad=lin_grad(0, 58, 0, 186, "#DC6A64", "#FFE0A0", 0.0, 0.38))
    c.ellipse("sky_haze", 480, 128, 212, 114, grad=rad_grad(480, 128, 212, "#FFF5D2", "#EC7A58", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(386, 48, -22, 0.08), (480, 88, 0, 0.11), (576, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 192), (sx + sw * 0.5, 192), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 192, sx + tilt, 0, "#FFE6B8", "#FFE6B8", a0, 0.0),
        )
    c.cirrus_streak(240, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 24, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(332, 46, 146, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=13)
    c.cumulus_bank(678, 40, 158, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=37)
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

    # Layered emerald Aburrá Valley Andean ridges rising sharply on both flanks!
    c.path("far_horizon", f"M210,{gy}Q272,112,356,126Q426,138,480,104Q536,68,618,98Q686,122,762,{gy}Z", "#4D6D62", a=0.86)
    c.path("mid_water", f"M210,{gy}Q284,126,374,146Q454,164,536,138Q618,112,698,136Q732,146,762,{gy}Z", grad=lin_grad(210, 118, 210, gy, "#38684D", "#224634"))
    c.cirrus_streak(480, 148, 300, 7.0, "#F8EAE2", 0.22)
    # Grounded Santo Domingo hillside crest BEHIND the barrio houses & rainforest canopy!
    c.path("mid_water", f"M586,{gy - 10}Q628,108,656,102Q694,96,742,118L762,{gy - 10}Z", "#2D593E")
    c.path("mid_water", f"M612,138Q648,102,688,104L710,140Z", "#3B704D", a=0.90)
    for ci in range(36):
        cx_t = 612 + ((ci * 29 + (ci // 5) * 13) % 126)
        cy_t = 112 + ((ci * 13) % 36)
        c.ellipse("mid_water", cx_t, cy_t, 8.2 + (ci % 3) * 2.4, 4.6 + (ci % 2) * 1.8, "#2E5B41" if ci % 2 else "#447852", a=0.92)
    # Dense Andean cloud-forest canopy tufts across the Aburrá slopes
    for i in range(158):
        fx = 224 + ((i * 41 + (i // 7) * 19) % 518)
        fy = 138 + ((i * 13) % 82)
        col = "#2E5B41" if i % 3 else "#447852" if i % 2 else "#224833"
        c.ellipse("mid_water", fx, fy, 8.8 + (i % 3) * 3.0, 5.0 + (i % 2) * 2.0, col, a=0.90)
    # Iconic terracotta-brick climbing hillside BARRIO houses (clear of Metrocable steel pylons!)
    house_cols = ["#D87C56", "#E2B254", "#C85A4A", "#EAE0CC", "#6EA6A4", "#DE926A"]
    for hi in range(62):
        hx = 238 + ((hi * 31 + (hi // 6) * 17) % 484)
        hy = 148 + ((hi * 11) % 68)
        hw = 9.0 + (hi % 3) * 2.5
        hh = 6.5 + (hi % 2) * 2.0
        c.rect("mid_landmark", hx, hy, hw, hh, house_cols[hi % len(house_cols)], a=0.94)
        c.poly("mid_landmark", [(hx - 1.2, hy), (hx + hw * 0.5, hy - 3.6), (hx + hw + 1.2, hy)], "#9C4634")
        if all(abs((hx + hw * 0.5) - px_t) > 15 for px_t in (302, 476, 654)):
            c.rect("lit_night", hx + 2.2, hy + 1.8, 3.6, 2.2, "#FFE6A2", a=0.84)

    # Subtle curved valley park / Plaza Botero reflecting pool glimpse right behind the promenade
    c.rect("mid_landmark", 342, gy - 14, 276, 14, "#2B758A", a=0.82)
    for ri in range(44):
        c.wave_glint("mid_landmark", 352 + ((ri * 37) % 256), gy - 11 + (ri % 4) * 2.8, 12 + (ri % 3) * 6, 0.9, "#A8E6F0", 0.34)

    # HERO LANDMARK: Soaring diagonal METROCABLE gondola cableway + colorful cabins!
    # Hilltop steel pylon (right ridge) & mid-valley tower + grounded upper station
    for px_t, top_y, base_w in [(302, 134, 14), (476, 114, 16)]:
        c.poly("mid_landmark", [(px_t - base_w * 0.5, gy - 10), (px_t - 3.0, top_y), (px_t + 3.0, top_y), (px_t + base_w * 0.5, gy - 10)], "#39424B")
        c.rect("mid_landmark", px_t - 11, top_y - 2, 22, 4.0, "#4F5A66")
    # Upper Santo Domingo Metrocable Station pavilion solidly grounded on the ridge crest!
    c.rect("mid_landmark", 640, 88, 56, 20, "#F0EAE0", rx=2.0)
    c.rect("mid_landmark", 644, 106, 48, 8, "#5A5A5E")
    c.poly("mid_landmark", [(634, 89), (668, 77), (702, 89)], "#3A848E")
    c.rect("lit_night", 646, 93, 44, 10, "#FFE498", a=0.88)
    # Dual steel haul cables across the Aburrá Valley into the grounded station
    c.cable_quad("mid_landmark", 232, 146, 456, 118, 668, 94, 1.3, "#2A3036", steps=16)
    c.cable_quad("mid_landmark", 232, 152, 456, 124, 668, 100, 0.9, "#48525C", steps=16)
    # Four iconic vivid Metrocable cabins gliding over the valley!
    for cx_c, cy_c, cab_col in [
        (348, 133, "#D83C36"),
        (434, 122, "#E8B03C"),
        (526, 111, "#2F86A0"),
        (606, 102, "#3A9462"),
    ]:
        c.rect("mid_landmark", cx_c - 0.8, cy_c - 7, 1.6, 8, "#2A3036")
        c.rect("mid_landmark", cx_c - 8.5, cy_c + 1, 17, 11.5, cab_col, rx=2.6)
        c.rect("mid_landmark", cx_c - 6.8, cy_c + 2.8, 13.6, 5.2, "#243440", rx=1.2)
        c.rect("lit_night", cx_c - 6.2, cy_c + 3.2, 12.4, 4.4, "#FFF0BA", a=0.90)


def _draw_comuna13_and_panaderia(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Vibrant Comuna 13-inspired Cobalt & Saffron Terrace & Tinto Café (x=8..232)
    bx, bw, btop = 8.0, 224.0, 84.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#2F669E", "#224B78"))
    for fi in range(74):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 214), btop + 6 + ((fi * 17) % 136), 3.6, 1.3, "#6096C8" if fi % 2 else "#183656", a=0.25)
    # Colorful geometric stepped parapet cap (tribute to Comuna 13 murals!)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#E8B03C", "#FCE6A2", "#7E5B1C")
    for mi, mcol in enumerate(["#E05A4E", "#F0B63E", "#46A896", "#E86A8C", "#5E96C6", "#E05A4E"]):
        c.rect("mid_architecture", bx + 12 + mi * 34, btop + 6, 30, 10, mcol, rx=1.0)
    # Upper saffron-trimmed windows + hanging Feria de las Flores silleta baskets!
    for wx in (bx + 22, bx + 94, bx + 166):
        c.rect("mid_architecture", wx - 4, btop + 24, 3.8, 34, "#E8B03C")
        c.rect("mid_architecture", wx + 36.2, btop + 24, 3.8, 34, "#E8B03C")
        c.rect("mid_architecture", wx, btop + 24, 36, 34, "#F6F0E4")
        c.rect("mid_architecture", wx + 2.2, btop + 26.5, 31.6, 29, "#243440")
        c.rect("mid_architecture", wx + 17.5, btop + 26, 1.0, 30, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, btop + 27, 30.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, btop + 26.5, 1.0, 29, "#362820", a=0.88)
        # Vibrant flower box beneath every balcony window!
        c.rect("mid_architecture", wx - 1, btop + 56, 38, 6.5, "#C85A3E", rx=1.0)
        for fi, fcol in enumerate(["#E04E72", "#F2CE42", "#F47E4E", "#8A5EC2", "#E04E72"]):
            c.ellipse("mid_architecture", wx + 4 + fi * 7.2, btop + 54.5, 3.2, 2.8, fcol)
    # Ground-floor recessed Tinto Coffee Shop & Mural Gallery
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 52, bw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for pi, pcol in enumerate(["#E8B03C", "#46A896", "#E05A4E", "#F4EFE0"]):
            c.rect(layer_name, bx + 26 + pi * 20, gy - 28, 12, 10, pcol, rx=1.2)
        c.path(layer_name, f"M{bx + 150},{gy - 14}L{bx + 150},{gy - 42}Q{bx + 163},{gy - 51},{bx + 176},{gy - 42}L{bx + 176},{gy - 14}Z", "#E8B03C")
        c.path(layer_name, f"M{bx + 153},{gy - 18}L{bx + 153},{gy - 39}Q{bx + 163},{gy - 46},{bx + 173},{gy - 39}L{bx + 173},{gy - 18}Z", "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#D85A4A" if layer_name == "mid_architecture" else "#9A3E32")
    for lp_x in (bx + 46, bx + 86, bx + 126):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#E05A4E", "#FAF4E4", "#321614")

    # 2. Right: Cream-and-Brick Antioquian Colonial Panadería & Orchid Gallery (x=736..952)
    px, pw, ptop = 736.0, 216.0, 92.0
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#F4EDE0", "#DDD2C0"))
    for fi in range(74):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 206), ptop + 6 + ((fi * 17) % 128), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9C8E7C", a=0.26)
    c.poly("mid_architecture", [(px - 6, ptop), (px + 12, ptop - 18), (px + pw - 12, ptop - 18), (px + pw + 6, ptop)], "#B44E36")
    for ti in range(17):
        c.rect("mid_architecture", px + 10 + ti * 12, ptop - 16, 4.0, 15, "#CE6648" if ti % 2 else "#923A28", a=0.52)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#B45C42", "#F8DCCE", "#6E3224")
    # Classic Antioquian timber balconies with sage green shutters
    for wx in (px + 24, px + 90, px + 156):
        c.rect("mid_architecture", wx - 4, ptop + 14, 3.8, 34, "#3D6E52")
        c.rect("mid_architecture", wx + 34.2, ptop + 14, 3.8, 34, "#3D6E52")
        c.rect("mid_architecture", wx, ptop + 14, 34, 34, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ptop + 16.5, 29.6, 29, "#243440")
        c.rect("mid_architecture", wx + 16.5, ptop + 16.5, 1.0, 29, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 17, 28.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 16.5, ptop + 16.5, 1.0, 29, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 2, ptop + 40, 38, 2.2, "#6E4A2E")
        for bi in range(6):
            c.rect("mid_architecture", wx + 1 + bi * 6.4, ptop + 40, 1.2, 8.5, "#6E4A2E")
    # Panadería recessed bay w/ golden buñuelos & wooden door!
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for bi in range(6):
            c.ellipse(layer_name, px + 32 + bi * 14, gy - 23, 5.2, 4.4, "#D89A48" if bi % 2 else "#E6B45E")
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#3D6E52")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#3D6E52" if layer_name == "mid_architecture" else "#284B37")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#3D6E52", "#FAF4E4", "#1C3628")


def _draw_plaza_guayacanes_and_lamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Warm terracotta-brick & flagstone Medellín valley plaza!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C4A68E", "#967C68"))
    tile_cols = ["#D0B298", "#B6967E", "#C8A488", "#A4846E"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 5
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.2, ry + 1.0, w - 2.4, 10.5, tile_cols[idx % len(tile_cols)], rx=1.8, a=0.80)
            c.rect("ground_surface", x_cur + 2.4, ry + 1.8, w - 5.0, 1.8, "#F2DEC8", a=0.28)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F6E4D0" if i % 2 else "#5E4636", a=0.22)
    # Blooming orchid & heliconia terracotta planters flanking the valley vista!
    for pl_x in (296, 664):
        c.rect("near_street", pl_x - 10, gy - 14, 20, 14, "#B8563E", rx=1.6)
        c.rect("near_street", pl_x - 12, gy - 16, 24, 3.2, "#D06E52", rx=1.0)
        for dx, col in [(-6, "#E04E72"), (-2, "#F2CE42"), (3, "#E86C3A"), (7, "#9C5EC2")]:
            c.ellipse("near_street", pl_x + dx, gy - 20, 4.0, 5.2, "#386846")
            c.ellipse("near_street", pl_x + dx, gy - 23.5, 2.8, 2.6, col)
    # Sculpted iconic GOLDEN GUAYACÁN AMARILLO & emerald trees flanking the Metrocable vista!
    c.botanical_tree(250, gy, 120, 31, 22, "#9E6C18", "#D49A28", "#F0C446", "#FFE88A", seed=19)
    c.botanical_tree(716, gy, 118, 30, 22, "#28563C", "#428252", "#70B472", "#A6DA94", seed=29)
    # Ornate valley plaza globe lamps casting Blue-Hour cones
    for lx in (238, 480, 730):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_medellin() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "co/medellin",
        "Medellín",
        "Aburrá Valley · Metrocable · Comuna 13 Terrace · Guayacán Amarillo",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_aburra_and_metrocable(c)
    _draw_comuna13_and_panaderia(c)
    _draw_plaza_guayacanes_and_lamps(c)
    return c.to_scene_dict()
