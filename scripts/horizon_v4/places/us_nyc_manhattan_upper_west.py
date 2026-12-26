"""#054 Upper West Side, Manhattan, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Central Park West, The Dakota & San Remo plate (shard-02!):
  - Luminous apricot-rose-indigo October dusk w/ sun shafts, cirrus wisps,
    layered cumulus banks, crescent moon, dispersed Blue Hour stars & park birds
  - Iconic twin classical limestone rooftop temple domes of THE SAN REMO peeking
    cleanly left above the autumn horizon
  - Hero 1884 THE DAKOTA (x=296..664): unmistakable ochre-buff sandstone &
    brick chateau facade, 150 stone flecks, steep charcoal-slate mansard roof
    bristling w/ pointed gable dormers, corner cylindrical turrets & tall brick
    chimneys, grand arched courtyard gate flanked by glowing bronze globe torches,
    ornate terracotta horizontal belt courses & glowing drapery-edged suites
  - Flanking Upper West Side corner blocks (strictly clear of trees & lamps!):
    - Left (x=0..256): Pre-war limestone & terracotta Gourmet Deli w/ orange/cream
      striped scalloped awning, backlit golden bagels & loaves, Edison pendants &
      upper drapery-edged apartment windows
    - Right (x=704..960): Red-brick Upper West Side Independent Bookshop w/
      burgundy scalloped awning, angled colored book spines, cedar rooftop water
      tower, wrought-iron balcony railing (crisp day & night!) & warm pendants
  - Central Park West granite promenade (640 flecks!), green-globe 72nd St.
    subway kiosk, slatted park bench, spoked sage cruiser bike, red hydrant,
    golden-amber autumn elm in open right pocket, seam lamps & 84 fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_san_remo(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy + 4, grad=lin_grad(0, 0, 0, gy + 4, "#4C4B86", "#FFD8AA", 0.0, 0.88))
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 122, grad=lin_grad(0, 68, 0, 190, "#E68874", "#FFDC9E", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 146, 134, 112, grad=rad_grad(480, 146, 134, "#FFF6D4", "#F49468", 0.54, 0.0))
    for sx, sw, tilt, a0 in [(404, 46, -24, 0.13), (480, 74, 14, 0.13), (620, 52, 42, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, gy), (sx + sw * 0.5, gy), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE6C2", a=a0)
    c.cirrus_streak(224, 22, 206, 3.4, "#FFE8CE", 0.30)
    c.cirrus_streak(696, 20, 212, 3.6, "#F8C8D2", 0.28)
    c.cumulus_bank(338, 44, 178, 17, "#7C70A0", "#DA9096", "#FFE0B6", a=0.38, seed=19)
    c.cumulus_bank(748, 42, 168, 16, "#706896", "#CC8892", "#FCD6B4", a=0.32, seed=31)
    mx, my = 876.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(216, 46, 0.78), (242, 38, 0.62), (618, 42, 0.70)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#423448", a=0.66)
    for i in range(30):
        sx = 28 + ((i * 223 + (i % 5) * 61 + 17) % 904)
        sy = 8 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 54)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # Iconic twin classical limestone temple towers of THE SAN REMO peeking left (x=136..292)
    c.rect("far_horizon", 144, 96, 134, gy - 96, "#C8BEB2", a=0.88)
    for tx in (160.0, 232.0):
        c.rect("far_horizon", tx, 56, 30, 42, "#DDD4C6")
        c.rect("far_horizon", tx + 19, 56, 11, 42, "#ACA296", a=0.58)
        for wx in (tx + 5, tx + 13, tx + 21):
            c.rect("far_horizon", wx, 64, 4.2, 22, "#464C5C")
            c.rect("lit_night", wx + 0.6, 65, 3.0, 20, "#FFE296", a=0.76)
        c.rect("far_horizon", tx - 2, 53, 34, 4.0, "#EFE8DC")
        c.path("far_horizon", f"M{tx + 2},53Q{tx + 15},34,{tx + 28},53Z", "#D8CEBE")
        c.ellipse("far_horizon", tx + 15, 33, 3.6, 3.6, "#E6BA5E")
        c.ellipse("lit_night", tx + 15, 33, 2.2, 2.2, "#FFF2A8", a=0.90)


def _draw_the_dakota(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    dx, dw, top = 296.0, 368.0, 88.0
    cx = dx + dw * 0.5
    # Steep charcoal-slate Dakota mansard roof w/ tall brick chimneys & pointed gable dormers!
    c.poly("mid_landmark", [(dx - 6, top), (dx + 24, 48), (dx + dw - 24, 48), (dx + dw + 6, top)], "#3A3E4C")
    for sx in range(int(dx) + 28, int(dx + dw) - 26, 22):
        c.rect("mid_landmark", sx, 54, 1.4, 32, "#282C36", a=0.58)
    for chx in (dx + 58, dx + dw - 72):
        c.rect("mid_landmark", chx, 28, 14, 24, "#9A5E44")
        c.rect("mid_landmark", chx - 2, 24, 18, 4.5, "#C8A678")
    # Iconic ornate pointed Renaissance gable dormers bursting above roof line!
    for gx_d, h_d in [(dx + 96, 26), (cx - 18, 18), (dx + dw - 132, 26)]:
        c.poly("mid_landmark", [(gx_d, 88), (gx_d + 18, h_d), (gx_d + 36, 88)], "#D8BA8E")
        c.rect("mid_landmark", gx_d + 6, h_d + 24, 24, 26, "#323846")
        c.rect("lit_night", gx_d + 7, h_d + 25, 22, 24, "#FFD280", a=0.80)
        c.rect("mid_landmark", gx_d + 17.2, h_d + 24, 1.6, 26, "#EFE4D0")
        c.rect("lit_night", gx_d + 17.2, h_d + 24, 1.6, 26, "#3E2C24", a=0.68)
    # Corner cylindrical turret silhouettes w/ conical slate roofs!
    for tx in (dx + 2, dx + dw - 28):
        c.rect("mid_landmark", tx, 54, 26, gy - 54, "#C8A67C")
        c.poly("mid_landmark", [(tx - 4, 54), (tx + 13, 18), (tx + 30, 54)], "#363A48")
        c.rect("mid_landmark", tx + 12, 10, 2.0, 10, "#E4B85A")
    # Main ochre-buff sandstone & brick chateau facade + 150 weathered stone flecks
    c.rect("mid_landmark", dx + 14, top, dw - 28, gy - top, grad=lin_grad(dx, top, dx + dw, top, "#DEC49C", "#B69A74"))
    for si in range(150):
        sx = dx + 18 + ((si * 37 + (si // 11) * 13) % 332)
        sy = top + 6 + ((si * 17 + (si // 9) * 7) % 126)
        c.rect("mid_landmark", sx, sy, 6.2, 2.2, "#F6E8CC" if si % 3 else "#967C5A", a=0.40)
    # Horizontal molded sandstone floor belt courses
    for ey in (top, 134, 178):
        c.rect("mid_landmark", dx + 10, ey, dw - 20, 4.6, "#EAE0CC")
        c.rect("mid_landmark", dx + 10, ey + 4.6, dw - 20, 1.6, "#7A6A56", a=0.38)
    # Glowing mullioned apartment windows w/ drapery edges
    for wy in (100, 144):
        for wx in (dx + 38, dx + 92, dx + 146, dx + 200, dx + 254, dx + 300):
            c.rect("mid_landmark", wx - 1.5, wy - 1.5, 29, 28, "#F2E6D0")
            c.rect("mid_landmark", wx, wy, 26, 25, "#303644")
            c.rect("lit_night", wx + 1, wy + 1, 24, 23, "#FFD082", a=0.80)
            c.rect("lit_night", wx + 1, wy + 1, 5, 23, "#9A5E42", a=0.44)
            c.rect("lit_night", wx + 20, wy + 1, 5, 23, "#9A5E42", a=0.44)
            c.rect("mid_landmark", wx + 12.2, wy, 1.6, 25, "#F2E6D0")
            c.rect("mid_landmark", wx, wy + 12, 26, 1.4, "#F2E6D0")
            c.rect("lit_night", wx + 12.2, wy, 1.6, 25, "#3E2C24", a=0.68)
            c.rect("lit_night", wx, wy + 12, 26, 1.4, "#3E2C24", a=0.64)
    # Grand arched Dakota courtyard carriage gate flanked by glowing bronze globe torches!
    c.arch_win("mid_landmark", cx - 32, 182, 64, gy - 182, "#8A765C")
    c.arch_win("mid_landmark", cx - 24, 188, 48, gy - 188, "#2A2426")
    c.arch_win("lit_night", cx - 18, 194, 36, gy - 194, "#FFC874", a=0.78)
    for tx_g in (cx - 42, cx + 42):
        c.rect("mid_landmark", tx_g - 2.0, gy - 26, 4.0, 26, "#3A302C")
        c.ellipse("mid_landmark", tx_g, gy - 29, 4.2, 4.2, "#FFF2C8")
        c.ellipse("lit_night", tx_g, gy - 29, 4.8, 4.8, "#FFEAA0", a=0.94)
        c.glow_halo(tx_g, gy - 29, 14, "#FFE496", "#F0A050", 0.28)
    for wx_g in (dx + 44, dx + 98, dx + 244, dx + 298):
        c.rect("mid_landmark", wx_g - 1.5, 192, 29, 28, "#F2E6D0")
        c.rect("mid_landmark", wx_g, 193.5, 26, 25, "#2E3442")
        c.rect("lit_night", wx_g + 1, 194.5, 24, 23, "#FFD082", a=0.80)
        c.rect("lit_night", wx_g + 1, 194.5, 5, 23, "#9A5E42", a=0.44)
        c.rect("lit_night", wx_g + 20, 194.5, 5, 23, "#9A5E42", a=0.44)
        c.rect("mid_landmark", wx_g + 12.2, 193.5, 1.6, 25, "#F2E6D0")
        c.rect("mid_landmark", wx_g, 205.5, 26, 1.4, "#F2E6D0")
        c.rect("lit_night", wx_g + 12.2, 193.5, 1.6, 25, "#3E2C24", a=0.68)
        c.rect("lit_night", wx_g, 205.5, 26, 1.4, "#3E2C24", a=0.64)


def _draw_flanking_uws_blocks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left Pre-War Gourmet Deli & Bakery (x=0..256)
    c.rect("mid_architecture", 0, 106, 256, gy - 106, grad=lin_grad(0, 106, 256, 106, "#DDD0BA", "#B6A68E"))
    c.rect("mid_architecture", 0, 99, 258, 7.5, "#5A5046")
    for dx in range(8, 252, 14):
        c.rect("mid_architecture", dx, 106.5, 4.2, 2.8, "#8A7C6C")
    for si in range(110):
        bx = 4 + ((si * 37 + (si // 11) * 13) % 246)
        by = 114 + ((si * 17) % 58)
        c.rect("mid_architecture", bx, by, 6.2, 2.2, "#F6ECDC" if si % 3 else "#968672", a=0.40)
    for wx in (24, 88, 152, 206):
        ww = 36 if wx < 200 else 32
        c.rect("mid_architecture", wx - 2, 122, ww + 4, 32, "#EFE4D0")
        c.rect("mid_architecture", wx, 124, ww, 28, "#2E3644")
        c.rect("lit_night", wx + 1, 125, ww - 2, 26, "#FFC978", a=0.78)
        c.rect("mid_architecture", wx + ww * 0.5 - 0.8, 124, 1.6, 28, "#EFE4D0")
        c.rect("mid_architecture", wx, 137.5, ww, 1.4, "#EFE4D0")
        c.rect("lit_night", wx + ww * 0.5 - 0.8, 124, 1.6, 28, "#3E2C24", a=0.68)
        c.rect("lit_night", wx, 137.5, ww, 1.4, "#3E2C24", a=0.64)
    # Orange & cream scalloped Deli awning w/ golden bagels & loaves!
    c.poly("mid_architecture", [(14, 178), (242, 178), (244, 190), (12, 190)], "#D86E34")
    for sx in range(12, 242, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#FAF2DF" if (sx // 12) % 2 else "#D86E34")
    c.rect("mid_architecture", 18, 192, 220, gy - 192, "#262220")
    c.rect("lit_night", 20, 194, 216, gy - 196, "#FFD488", a=0.84)
    c.rect("mid_architecture", 20, gy - 8, 216, 8, "#6E4A36")
    c.rect("lit_night", 20, gy - 8, 216, 8, "#523626", a=0.76)
    for px in (54, 108, 162, 206):
        c.rect("mid_architecture", px - 10, gy - 10, 20, 2.2, "#F6F0E6")
        c.ellipse("mid_architecture", px, gy - 13, 8.0, 3.6, "#DC9248")
        c.ellipse("lit_night", px, gy - 13, 8.0, 3.6, "#A6602A", a=0.58)
        c.rect("mid_architecture", px - 0.5, 193, 1.0, 11, "#463022")
        c.ellipse("mid_architecture", px, 205, 2.8, 2.0, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 194, 1.0, 10, "#463022", a=0.72)
        c.ellipse("lit_night", px, 205, 2.8, 2.0, "#FFF2BA", a=0.92)

    # 2. Right Red-Brick Independent Bookshop (x=706..960) + cedar rooftop water tower!
    c.rect("mid_architecture", 706, 102, 254, gy - 102, grad=lin_grad(706, 102, 960, 102, "#A44E3E", "#7C362C"))
    c.rect("mid_architecture", 704, 95, 256, 7.5, "#3E2C2C")
    for dx in range(710, 954, 14):
        c.rect("mid_architecture", dx, 102.5, 4.2, 2.8, "#5C403A")
    c.rect("mid_architecture", 884, 62, 22, 24, "#8A6244")
    c.poly("mid_architecture", [(881, 62), (895, 48), (909, 62)], "#523A2C")
    c.rect("mid_architecture", 884, 70, 22, 1.2, "#3E2C24")
    c.rect("mid_architecture", 887, 86, 2.0, 10, "#3E2C24")
    c.rect("mid_architecture", 901, 86, 2.0, 10, "#3E2C24")
    for si in range(120):
        bx = 710 + ((si * 37 + (si // 11) * 13) % 244)
        by = 110 + ((si * 17) % 60)
        c.rect("mid_architecture", bx, by, 7.0, 2.4, "#C46854" if si % 4 == 0 else "#622822", a=0.46)
    for wx in (732, 798, 864, 916):
        ww = 36 if wx < 910 else 30
        c.rect("mid_architecture", wx - 2, 118, ww + 4, 32, "#EFE2CA")
        c.rect("mid_architecture", wx, 120, ww, 28, "#2E3442")
        c.rect("lit_night", wx + 1, 121, ww - 2, 26, "#FFC978", a=0.78)
        c.rect("mid_architecture", wx + ww * 0.5 - 0.8, 120, 1.6, 28, "#EFE2CA")
        c.rect("lit_night", wx + ww * 0.5 - 0.8, 120, 1.6, 28, "#3E2C24", a=0.68)
    for layer in ("mid_architecture", "lit_night"):
        c.rect(layer, 724, 156, 134, 2.4, "#242830")
        c.rect(layer, 724, 146, 134, 1.4, "#242830")
        for rx in range(730, 854, 10):
            c.rect(layer, rx, 146, 1.2, 10, "#242830")
    c.poly("mid_architecture", [(720, 178), (946, 178), (948, 190), (718, 190)], "#7A2E38")
    for sx in range(718, 946, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#F6EBD8" if (sx // 12) % 2 else "#7A2E38")
    c.rect("mid_architecture", 724, 192, 218, gy - 192, "#242224")
    c.rect("lit_night", 726, 194, 214, gy - 196, "#FFCE82", a=0.80)
    for bi in range(28):
        bx = 732 + bi * 7.2
        bh = 10 + (bi % 3) * 3
        bcol = "#A64638" if bi % 4 == 0 else "#466E88" if bi % 3 == 0 else "#C89A46" if bi % 2 else "#426C50"
        c.rect("mid_architecture", bx, gy - bh - 4, 5.2, bh, bcol)
        c.rect("lit_night", bx, gy - bh - 4, 5.2, bh, bcol, a=0.68)
    for px in (762, 832, 902):
        c.rect("mid_architecture", px - 0.5, 193, 1.0, 10, "#463022")
        c.ellipse("mid_architecture", px, 204, 2.8, 2.0, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 194, 1.0, 9, "#463022", a=0.72)
        c.ellipse("lit_night", px, 204, 2.8, 2.0, "#FFF2BA", a=0.92)


def _draw_promenade_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CCC4B8", "#8A8488"))
    for jx in range(44, int(PLACE_VB_W), 68):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 16, 320), (jx - 19, 320)], "#7E7872", a=0.34)
    for i in range(640):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, "#F6F0E6" if i % 3 else "#6E6A66", a=0.32 if i % 2 else 0.22)
    # 72nd St. green-globe subway kiosk (x=256..292)
    kx = 256.0
    c.rect("near_street", kx, gy - 20, 36, 22, "#243E32")
    for rx in range(int(kx) + 4, int(kx) + 34, 6):
        c.rect("near_street", rx, gy - 18, 1.4, 18, "#3B624E")
    c.rect("near_street", kx + 2, gy - 32, 32, 5.2, "#22342C")
    c.rect("near_street", kx + 6, gy - 30.2, 24, 1.4, "#ECE6DA", a=0.82)
    for gx in (kx + 2, kx + 34):
        c.rect("near_street", gx - 1.5, gy - 34, 3.0, 14, "#243E32")
        c.ellipse("near_street", gx, gy - 37, 4.2, 4.2, "#58C884")
        c.ellipse("lit_night", gx, gy - 37, 4.6, 4.6, "#6EF09E", a=0.92)
        c.glow_halo(gx, gy - 37, 14, "#6CF09C", "#2A9A5A", 0.26)
    # Bench (x=378), spoked sage bike (x=184), red hydrant (x=122) & autumn elm tree in open right seam!
    c.ellipse("ground_surface", 404, gy + 24, 28, 3.2, "#6E6A66", a=0.28)
    c.rect("ground_surface", 378, gy + 8, 52, 3.0, "#2F5842")
    c.rect("ground_surface", 378, gy + 13, 52, 3.0, "#3E6E52")
    c.rect("ground_surface", 377, gy + 18, 54, 3.2, "#2A4C38")
    c.rect("ground_surface", 383, gy + 7, 2.6, 17, "#2A2C36")
    c.rect("ground_surface", 423, gy + 7, 2.6, 17, "#2A2C36")
    c.rect("ground_surface", 118, gy - 13, 8, 15, "#C8423A", rx=1.8)
    c.ellipse("ground_surface", 122, gy - 14, 5.2, 2.4, "#E05A4C")
    cx, cy = 184.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#CCC4B8")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#4A7C62")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#4A7C62")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#4A7C62")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    # 2 vintage cast-iron lamps strictly in open building seams (ZERO window collisions!)
    for lx in (250, 668):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.ellipse("near_street", lx, 162, 4.6, 5.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.2, 5.8, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)
    # Sculpted golden-amber autumn elm tucked cleanly in open right seam pocket!
    c.botanical_tree(684, gy + 2, 126, 28, 26, "#4E4C34", "#988438", "#D4A440", "#F0C858", "#44342E", "#6E564C", seed=73, bounce_glow="#FFE09C")
    for li in range(84):
        ang = li * 2.39996
        base = 684 if li < 56 else 264
        c.ellipse("ground_surface", base + math.cos(ang) * (10 + (li % 10) * 5.4), gy + 18 + math.sin(ang) * 10.5, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.80)


def build_upper_west() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/manhattan/upper_west",
        "Upper West Side",
        "The Dakota · The San Remo · Central Park West · Deli & Bookshop",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_san_remo(c)
    _draw_the_dakota(c)
    _draw_flanking_uws_blocks(c)
    _draw_promenade_and_props(c)
    return c.to_scene_dict()
