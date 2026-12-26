"""#053 SoHo, Manhattan, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Greene & Mercer St. Cast-Iron District plate (shard-02!):
  - Luminous peach-amber-periwinkle late-afternoon Manhattan dusk w/ sun shafts,
    cirrus wisps, crescent moon, well-dispersed Blue Hour stars & cedar water tower
  - Three monumental contiguous 19th-century SOHO CAST-IRON loft facades w/
    fluted pilasters, repeating Palladian arched windows, molded horizontal
    cornice dentils & stepped diagonal wrought-iron fire escapes (crisp day & night!):
    - Left (x=0..316): Cream-ivory "Queen of Greene St." cast-iron loft w/
      patisserie/café ground floor (sage scalloped awning, tiered cake stands,
      pendants, sidewalk bistro table w/ espresso cups & chalk A-frame)
    - Center Hero (x=316..644): Sage-celadon Beaux-Arts cast-iron art gallery
      w/ grand pediment cornice, double-height arched bays & sunlit/lit framed
      abstract canvases inside the soaring ground-floor gallery window
    - Right (x=644..960): Terracotta-brick & cream Mercer St. loft w/ cedar
      rooftop water tower, day/night fire escape, charcoal/cream striped awning
      & design/book boutique displaying sculptural vases & art books
  - Hand-laid irregular Belgian-block granite cobblestone street w/ SoHo's
    signature circular sidewalk vault-light curb strip, 560 granite/mica flecks,
    wet Blue Hour puddle glints, terracotta planters, spoked mint bike & corner
    cast-iron lamps strictly in open building seams!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_cast_iron_facades(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy + 4, grad=lin_grad(0, 0, 0, gy + 4, "#4C4E86", "#FFD8AC", 0.0, 0.88))
    c.rect("sky_haze", 0, 20, PLACE_VB_W, 80, grad=lin_grad(0, 20, 0, 100, "#E48674", "#FFDC9E", 0.0, 0.28))
    c.ellipse("sky_haze", 480, 48, 134, 88, grad=rad_grad(480, 48, 134, "#FFF7D6", "#F49468", 0.44, 0.0))
    c.cirrus_streak(224, 18, 212, 3.4, "#FFE8CE", 0.30)
    c.cirrus_streak(720, 16, 204, 3.2, "#F8C8D2", 0.26)
    mx, my = 876.0, 18.0
    c.path("sky_haze", f"M{_r(mx - 3.4)},{_r(my - 6.0)}Q{_r(mx + 5.2)},{_r(my)},{_r(mx - 3.4)},{_r(my + 6.0)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.4)},{_r(my - 6.0)}Z", "#FFF5D8", a=0.90)
    for i in range(24):
        sx = 34 + ((i * 227 + (i % 5) * 61 + 13) % 892)
        sy = 6 + ((i * 29 + (i // 3) * 11) % 32)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # 1. Left Cream-Ivory "Queen of Greene St." Cast-Iron Loft (x=0..314, top=42)
    c.rect("mid_architecture", 0, 42, 314, gy - 42, grad=lin_grad(0, 42, 314, 42, "#EFE6D4", "#CFC2AE"))
    c.rect("mid_architecture", 0, 34, 318, 9.0, "#7E7468")
    for dx in range(8, 312, 14):
        c.rect("mid_architecture", dx, 43, 4.5, 4.0, "#B4A692")
    for si in range(110):
        bx = 4 + ((si * 37 + (si // 11) * 13) % 302)
        by = 50 + ((si * 17) % 126)
        c.rect("mid_architecture", bx, by, 6.2, 2.2, "#FAF4E8" if si % 3 else "#A89A88", a=0.40)
    # Horizontal molded cast-iron floor entablatures + fluted pilasters
    for ey in (90, 136, 178):
        c.rect("mid_architecture", 0, ey, 314, 4.4, "#DFD4C0")
        c.rect("mid_architecture", 0, ey + 4.4, 314, 1.6, "#7C7268", a=0.38)
    for row_y in (54, 100, 144):
        for wx in (24, 96, 168, 240):
            c.arch_win("mid_architecture", wx - 2, row_y - 2, 42, 34, "#8E8476")
            c.arch_win("mid_architecture", wx, row_y, 38, 30, "#303846")
            if (wx + row_y) % 2 == 0 or row_y == 144:
                c.arch_win("lit_night", wx + 1, row_y + 1, 36, 28, "#FFD082", a=0.78)
            c.rect("mid_architecture", wx + 18.2, row_y + 4, 1.6, 26, "#EFE6D4")
            c.rect("mid_architecture", wx, row_y + 16, 38, 1.4, "#EFE6D4")
            c.rect("lit_night", wx + 18.2, row_y + 4, 1.6, 26, "#3C2E26", a=0.66)
            c.rect("lit_night", wx, row_y + 16, 38, 1.4, "#3C2E26", a=0.64)
    # Stepped diagonal black wrought-iron fire escape (crisp BOTH day & night!)
    for ry in (86, 132, 176):
        for layer in ("mid_architecture", "lit_night"):
            c.rect(layer, 158, ry, 132, 2.4, "#242830")
            c.rect(layer, 158, ry - 9, 132, 1.4, "#242830")
            for rx_o in range(162, 286, 10):
                c.rect(layer, rx_o, ry - 9, 1.2, 10, "#242830")
    for layer in ("mid_architecture", "lit_night"):
        c.beam(layer, 206, 86, 250, 132, 2.0, "#242830")
        c.beam(layer, 250, 132, 206, 176, 2.0, "#242830")
    # Left ground-floor Sage Patisserie Café
    c.poly("mid_architecture", [(16, 182), (168, 182), (170, 194), (14, 194)], "#2C5E48")
    for sx in range(14, 168, 12):
        c.ellipse("mid_architecture", sx + 6, 194, 6.2, 4.0, "#F6ECDC" if (sx // 12) % 2 else "#2C5E48")
    c.rect("mid_architecture", 20, 196, 144, gy - 196, "#262224")
    c.rect("lit_night", 22, 198, 140, gy - 200, "#FFD488", a=0.84)
    c.rect("mid_architecture", 22, gy - 8, 140, 8, "#6E4A36")
    c.rect("lit_night", 22, gy - 8, 140, 8, "#523626", a=0.76)
    for px in (46, 88, 130):
        c.rect("mid_architecture", px - 9, gy - 10, 18, 2.2, "#F6F0E6")
        c.ellipse("mid_architecture", px, gy - 13, 7.6, 3.6, "#DC9248")
        c.ellipse("lit_night", px, gy - 13, 7.6, 3.6, "#A6602A", a=0.58)
        c.rect("mid_architecture", px - 0.5, 197, 1.0, 11, "#463022")
        c.ellipse("mid_architecture", px, 209, 2.8, 2.0, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 198, 1.0, 10, "#463022", a=0.72)
        c.ellipse("lit_night", px, 209, 2.8, 2.0, "#FFF2BA", a=0.92)


def _draw_center_gallery_and_right_loft(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 2. Hero Center Sage-Celadon Beaux-Arts Cast-Iron Gallery (x=316..644, top=32)
    gx, gw = 316.0, 328.0
    c.rect("mid_landmark", gx, 32, gw, gy - 32, grad=lin_grad(gx, 32, gx + gw, 32, "#A6BEB4", "#7C9890"))
    c.rect("mid_landmark", gx - 4, 24, gw + 8, 9.0, "#465C56")
    c.poly("mid_landmark", [(gx + 96, 24), (gx + gw * 0.5, 8), (gx + gw - 96, 24)], "#C8D8D0")
    for dx in range(int(gx) + 8, int(gx + gw) - 6, 14):
        c.rect("mid_landmark", dx, 33, 4.5, 4.0, "#D2E0D8")
    for si in range(110):
        bx = gx + 6 + ((si * 37 + (si // 11) * 13) % 316)
        by = 42 + ((si * 17) % 128)
        c.rect("mid_landmark", bx, by, 6.2, 2.2, "#DAE8E2" if si % 3 else "#5C7870", a=0.38)
    for ey in (84, 132, 174):
        c.rect("mid_landmark", gx, ey, gw, 4.4, "#CEDCD4")
    # Fluted cast-iron pilasters separating center gallery arched bays
    for px in (gx + 8, gx + 84, gx + 161, gx + 238, gx + 314):
        c.rect("mid_landmark", px, 36, 5.2, 138, "#D6E4DC", a=0.72)
    for row_y in (48, 94, 140):
        for wx in (gx + 22, gx + 100, gx + 178, gx + 256):
            c.arch_win("mid_landmark", wx - 2, row_y - 2, 48, 34, "#5A726A")
            c.arch_win("mid_landmark", wx, row_y, 44, 30, "#2E3A44")
            c.arch_win("lit_night", wx + 1, row_y + 1, 42, 28, "#FFD68A", a=0.76)
            for mx in (wx + 14, wx + 29):
                c.rect("mid_landmark", mx, row_y + 4, 1.4, 26, "#CAD8D0")
                c.rect("lit_night", mx, row_y + 4, 1.4, 26, "#3C322A", a=0.64)
            c.rect("mid_landmark", wx, row_y + 16, 44, 1.3, "#CAD8D0")
            c.rect("lit_night", wx, row_y + 16, 44, 1.3, "#3C322A", a=0.62)
    # Grand double-height gallery vitrine showing sunlit/lit abstract canvases & track lights!
    c.rect("mid_landmark", gx + 28, 180, gw - 56, gy - 180, "#22262A")
    c.rect("lit_night", gx + 32, 184, gw - 64, gy - 186, "#FFF0D2", a=0.88)
    for tlx in (gx + 78, gx + 162, gx + 244):
        c.rect("mid_landmark", tlx - 0.5, 182, 1.0, 8, "#3A3E44")
        c.ellipse("mid_landmark", tlx, 190, 2.8, 1.8, "#FFF2BA")
        c.rect("lit_night", tlx - 0.5, 182, 1.0, 8, "#3A3E44", a=0.80)
        c.ellipse("lit_night", tlx, 190, 3.0, 2.0, "#FFF4C0", a=0.92)
    for ax_c, w_c, col1, col2 in [(gx + 54, 48, "#D65A4C", "#F2BE52"), (gx + 132, 60, "#2A5E7C", "#E28A54"), (gx + 220, 48, "#4A8C6C", "#D66C84")]:
        c.rect("mid_landmark", ax_c, 192, w_c, 28, "#FAF6EE")
        c.rect("mid_landmark", ax_c + 3, 195, w_c - 6, 22, col1)
        c.ellipse("mid_landmark", ax_c + w_c * 0.5, 206, 9, 7, col2)
        c.rect("lit_night", ax_c + 3, 195, w_c - 6, 22, col1, a=0.76)
        c.ellipse("lit_night", ax_c + w_c * 0.5, 206, 9, 7, col2, a=0.80)

    # 3. Right Terracotta-Brick Mercer St. Loft & Design Boutique (x=646..960, top=46)
    c.rect("mid_architecture", 646, 46, 314, gy - 46, grad=lin_grad(646, 46, 960, 46, "#B45C46", "#8A4032"))
    c.rect("mid_architecture", 642, 38, 318, 9.0, "#462E2A")
    for si in range(130):
        bx = 650 + ((si * 37 + (si // 11) * 13) % 304)
        by = 54 + ((si * 17) % 120)
        c.rect("mid_architecture", bx, by, 7.0, 2.4, "#D0765E" if si % 4 == 0 else "#6A2E24" if si % 3 == 0 else "#A24E3C", a=0.46)
    # Cedar water tower peeking top right
    c.rect("mid_architecture", 884, 8, 22, 22, "#8A6244")
    c.poly("mid_architecture", [(881, 8), (895, -4), (909, 8)], "#523A2C")
    c.rect("mid_architecture", 884, 16, 22, 1.2, "#3E2C24")
    c.rect("mid_architecture", 887, 30, 2.0, 10, "#3E2C24")
    c.rect("mid_architecture", 901, 30, 2.0, 10, "#3E2C24")
    for row_y in (58, 102, 144):
        for wx in (674, 742, 810, 878):
            c.arch_win("mid_architecture", wx - 2, row_y - 2, 42, 32, "#EFE2CA")
            c.arch_win("mid_architecture", wx, row_y, 38, 28, "#2E3442")
            if (wx + row_y) % 2 == 0 or row_y == 144:
                c.arch_win("lit_night", wx + 1, row_y + 1, 36, 26, "#FFCE82", a=0.76)
            c.rect("mid_architecture", wx + 18.2, row_y + 4, 1.6, 24, "#EFE2CA")
            c.rect("lit_night", wx + 18.2, row_y + 4, 1.6, 24, "#3E2C24", a=0.66)
            c.rect("mid_architecture", wx, row_y + 16, 38, 1.3, "#EFE2CA")
            c.rect("lit_night", wx, row_y + 16, 38, 1.3, "#3E2C24", a=0.64)
    for ry in (90, 134):
        for layer in ("mid_architecture", "lit_night"):
            c.rect(layer, 668, ry, 126, 2.4, "#242830")
            c.rect(layer, 668, ry - 9, 126, 1.4, "#242830")
            for rx_o in range(672, 790, 10):
                c.rect(layer, rx_o, ry - 9, 1.2, 10, "#242830")
    for layer in ("mid_architecture", "lit_night"):
        c.beam(layer, 712, 90, 756, 134, 2.0, "#242830")
    # Charcoal/cream striped Design Boutique awning & glowing vases/books!
    c.poly("mid_architecture", [(664, 182), (944, 182), (946, 194), (662, 194)], "#363A44")
    for sx in range(662, 944, 12):
        c.ellipse("mid_architecture", sx + 6, 194, 6.2, 4.0, "#F6ECDC" if (sx // 12) % 2 else "#363A44")
    c.rect("mid_architecture", 668, 196, 272, gy - 196, "#242228")
    c.rect("lit_night", 670, 198, 268, gy - 200, "#FFD488", a=0.84)
    c.rect("mid_architecture", 670, gy - 8, 268, 8, "#6E4A36")
    c.rect("lit_night", 670, gy - 8, 268, 8, "#523626", a=0.76)
    for vx, vcol in [(710, "#D4664E"), (772, "#3E7A8C"), (834, "#D8A644"), (896, "#4C8464")]:
        c.ellipse("mid_architecture", vx, gy - 15, 6.0, 7.2, vcol)
        c.rect("mid_architecture", vx - 2.4, gy - 23, 4.8, 4.0, vcol)
        c.ellipse("lit_night", vx, gy - 15, 6.0, 7.2, vcol, a=0.72)
        c.rect("mid_architecture", vx - 0.5, 197, 1.0, 10, "#463022")
        c.ellipse("mid_architecture", vx, 208, 2.6, 1.9, "#FFF2BA")
        c.rect("lit_night", vx - 0.5, 198, 1.0, 9, "#463022", a=0.72)
        c.ellipse("lit_night", vx, 208, 2.8, 2.0, "#FFF2BA", a=0.92)


def _draw_belgian_blocks_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Signature SoHo vault-light granite sidewalk + irregular Belgian-block cobblestone street!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C4BEB6", "#6A6A78"))
    c.rect("ground_surface", 0, gy + 44, PLACE_VB_W, 44, "#747482", a=0.74)
    for row in range(3):
        ry = gy + 46 + row * 13.5
        rx = 6 + (row % 2) * 12
        while rx < 944:
            cw = 18 + ((rx * 13 + row * 19) % 16)
            col = "#868492" if (rx + row) % 3 == 0 else "#AAA4A6" if (rx + row) % 2 else "#727282"
            c.rect("ground_surface", rx, ry, cw, 10.2, col, rx=2.2, a=0.72)
            rx += cw + 3.4
    # SoHo's iconic circular purple-grey sidewalk vault-light panels
    for vx in range(32, int(PLACE_VB_W), 160):
        c.rect("ground_surface", vx, gy + 6, 48, 12, "#868292", rx=1.4, a=0.58)
        for dx in range(6, 44, 8):
            c.ellipse("ground_surface", vx + dx, gy + 12, 2.0, 2.0, "#C6BCD4", a=0.74)
    for i in range(560):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, "#F6F0E6" if i % 3 else "#4A4852", a=0.30 if i % 2 else 0.20)
    for rx in (314, 480, 646):
        c.wave_glint("lit_night", rx, gy + 60, 62, 2.4, "#FFD88A", 0.34)
    # Sidewalk café bistro table & chairs (left) + chalk A-frame + terracotta planters + spoked mint bike!
    c.ellipse("ground_surface", 112, gy + 24, 18, 3.0, "#6E6A66", a=0.28)
    c.rect("ground_surface", 111, gy + 10, 2.2, 14, "#2A2C34")
    c.ellipse("ground_surface", 112, gy + 9, 13, 3.2, "#F2EAE0")
    c.rect("ground_surface", 106, gy + 5.5, 4.0, 2.6, "#C45E4C")
    c.rect("ground_surface", 115, gy + 5.5, 4.0, 2.6, "#FAF4EC")
    c.rect("ground_surface", 94, gy + 14, 9, 2.2, "#3C5E58")
    c.rect("ground_surface", 94, gy + 3, 2.0, 21, "#2A2C34")
    c.rect("ground_surface", 121, gy + 14, 9, 2.2, "#3C5E58")
    c.rect("ground_surface", 128, gy + 3, 2.0, 21, "#2A2C34")
    c.poly("ground_surface", [(184, gy + 20), (192, gy), (198, gy + 20)], "#3C322C")
    c.rect("ground_surface", 187, gy + 3, 7.5, 11, "#2A3236")
    for px in (338, 622):
        c.poly("ground_surface", [(px - 8, gy - 10), (px + 8, gy - 10), (px + 6, gy + 5), (px - 6, gy + 5)], "#C46A52")
        c.ellipse("ground_surface", px, gy - 16, 7.2, 7.0, "#467048")
    cx, cy = 742.0, gy + 16
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#C4BEB6")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#4DA08A")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#4DA08A")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#4DA08A")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    # 2 vintage cast-iron lamps strictly in open building seams (ZERO window collisions!)
    for lx in (314, 646):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.ellipse("near_street", lx, 162, 4.6, 5.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.2, 5.8, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)


def build_soho() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/manhattan/soho",
        "SoHo",
        "Cast-Iron District · Greene St. · Art Gallery · Vault Lights · Belgian Blocks",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_cast_iron_facades(c)
    _draw_center_gallery_and_right_loft(c)
    _draw_belgian_blocks_and_props(c)
    return c.to_scene_dict()
