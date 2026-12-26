"""#087 Cusco, Peru — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Plaza de Armas & Hatunrumiyoc Stone (shard-03):
  - High-altitude golden-amber-indigo Andean dusk over Sacsayhuamán ridge,
    wispy sunlit clouds, crescent moon & 32 Blue Hour stars
  - Hero landmark: Monumental rose-brown sandstone CATEDRAL DEL CUSCO with
    twin baroque bell towers, dome lantern, carved pediment, triple arched
    portals & glowing stone atrio steps!
  - Left architecture: Iconic CALLE HATUNRUMIYOC fitted polygonal Inca
    andesite masonry plinth (featuring the famous Twelve-Angled Stone!)
    crowned by whitewashed adobe, carved indigo balcón cusqueño & alpaca shop
  - Right architecture: Vaulted colonial Plaza de Armas PORTALES stone
    arcade with hanging brass lanterns, warm café bay & red barrel tiles
  - Foreground: Hand-laid dark-andesite Cusco flagstones, red kantuta
    planters, sculpted Andean trees & ornate colonial globe lamps!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_sacsayhuaman_and_cathedral(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#222B62", "#FFA870", 0.0, 0.96))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 128, grad=lin_grad(0, 62, 0, 196, "#D8645E", "#FFE2A2", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 126, 224, 114, grad=rad_grad(480, 126, 224, "#FFF6D4", "#EC7C56", 0.56, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=17)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=41)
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

    # Steep Sacsayhuamán hillside rising behind Cusco's terracotta rooftops
    c.path("far_horizon", f"M210,{gy}Q298,116,406,126Q516,112,626,128Q698,136,762,{gy}Z", "#55685C", a=0.88)
    for i in range(96):
        fx = 228 + ((i * 41 + (i // 6) * 17) % 512)
        fy = 132 + ((i * 11) % 38)
        c.ellipse("far_horizon", fx, fy, 8.2 + (i % 3) * 2.4, 4.4 + (i % 2) * 1.8, "#3B5946" if i % 2 else "#4E7052", a=0.86)
    # Cascading red clay rooftops along the hillside flanking the cathedral!
    for hi in range(52):
        hx = 228 + ((hi * 31) % 496)
        hy = 152 + ((hi * 9) % 38)
        c.rect("mid_water", hx, hy, 14, 9, ["#EAE0CE", "#E0B492", "#D8A67E"][hi % 3], a=0.90)
        c.poly("mid_water", [(hx - 1.5, hy), (hx + 7, hy - 4.5), (hx + 15.5, hy)], "#AA4A34")
        if abs(hx - 480) > 130:
            c.rect("lit_night", hx + 4, hy + 2.5, 4.5, 3.0, "#FFE49E", a=0.80)

    # HERO LANDMARK: Monumental rose-brown sandstone CATEDRAL DEL CUSCO (x=326..634)!
    cx = 480.0
    # Terraced stone atrio base
    c.rect("mid_landmark", 316, gy - 12, 328, 12, "#A8988A")
    c.rect("mid_landmark", 322, gy - 16, 316, 4.5, "#C2B2A2")
    # Main wide baroque sandstone nave
    c.rect("mid_landmark", 374, 118, 212, gy - 134, grad=lin_grad(374, 118, 586, 118, "#BD8466", "#96634A"))
    # Ornate stepped baroque center gable pediment & golden cross!
    c.poly("mid_landmark", [(432, 118), (446, 98), (480, 86), (514, 98), (528, 118)], "#C99070")
    c.rect("mid_landmark", 478.6, 72, 2.8, 16, "#E8BA54")
    c.rect("mid_landmark", 474, 76, 12, 2.4, "#E8BA54")
    # Recessed stone pilasters framing the main facade
    for px_p in (388, 424, 456, 504, 536, 572):
        c.rect("mid_landmark", px_p - 2.5, 118, 5.0, gy - 134, "#D29B7C")
        c.rect("mid_landmark", px_p + 2.5, 118, 2.0, gy - 134, "#744A36", a=0.68)
    # Sculpted rose-stone triple arched baroque portals!
    for px_a, pw_a, ph_a in [(414, 28, 44), (480, 42, 58), (546, 28, 44)]:
        c.path("mid_landmark", f"M{px_a - pw_a * 0.5},{gy - 16}L{px_a - pw_a * 0.5},{gy - 16 - ph_a + pw_a * 0.5}Q{px_a},{gy - 16 - ph_a},{px_a + pw_a * 0.5},{gy - 16 - ph_a + pw_a * 0.5}L{px_a + pw_a * 0.5},{gy - 16}Z", "#2E221D")
        c.rect("mid_landmark", px_a - pw_a * 0.36, gy - 16 - ph_a * 0.65, pw_a * 0.72, ph_a * 0.65, "#4E3424")
        c.ellipse("lit_night", px_a, gy - 16 - ph_a * 0.74, 3.2, 3.2, "#FFE6A2", a=0.88)
        c.glow_halo(px_a, gy - 16 - ph_a * 0.74, 14, "#FFE296", "#E89242", 0.28)
    # Twin soaring Andean baroque bell towers flanking the nave!
    for tx_t in (330.0, 586.0):
        tw = 44.0
        c.rect("mid_landmark", tx_t, 92, tw, gy - 108, grad=lin_grad(tx_t, 92, tx_t + tw, 92, "#C48B6C", "#915E46"))
        c.rect("mid_landmark", tx_t - 3, 90, tw + 6, 5.2, "#D8A282")
        c.rect("mid_landmark", tx_t - 3, 134, tw + 6, 4.4, "#D8A282")
        # Open belfry arches with hanging bronze bells!
        for ax_b in (tx_t + 9, tx_t + 25):
            c.path("mid_landmark", f"M{ax_b},{126}L{ax_b},{104}Q{ax_b + 5},{97},{ax_b + 10},{104}L{ax_b + 10},{126}Z", "#2A2422")
            c.ellipse("mid_landmark", ax_b + 5, 114, 3.2, 3.6, "#8C7044")
            c.rect("lit_night", ax_b + 2, 108, 6, 12, "#FFD888", a=0.45)
        # Red-trimmed stone cupola dome & golden cross finial
        c.path("mid_landmark", f"M{tx_t + 6},{90}Q{tx_t + tw * 0.5},{66},{tx_t + tw - 6},{90}Z", "#A65A40")
        c.rect("mid_landmark", tx_t + tw * 0.5 - 1.2, 56, 2.4, 15, "#E8BA54")
        c.rect("mid_landmark", tx_t + tw * 0.5 - 4.5, 60, 9.0, 2.0, "#E8BA54")
    # Weathered Andean sandstone texture flecks across cathedral facade & atrio steps
    for fi in range(186):
        c.rect("mid_landmark", 334 + ((fi * 31) % 290), 96 + ((fi * 17) % 118), 3.8, 1.3, "#E0B092" if fi % 2 else "#6A4230", a=0.28)
    for si in range(44):
        c.rect("mid_landmark", 322 + si * 7.2, gy - 11 + (si % 2) * 4.5, 6.2, 3.2, "#BFAEA0" if si % 2 else "#7C6E64", a=0.45)


def _draw_hatunrumiyoc_and_portales(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Calle Hatunrumiyoc — fitted polygonal Inca andesite wall + Indigo Balcón Cusqueño!
    bx, bw, btop = 8.0, 232.0, 82.0
    # Upper whitewashed Spanish colonial story
    c.rect("mid_architecture", bx, btop, bw, 94, grad=lin_grad(bx, btop, bx + bw, btop, "#F6F0E4", "#DFD5C6"))
    for fi in range(62):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 222), btop + 6 + ((fi * 17) % 82), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#A49684", a=0.25)
    c.poly("mid_architecture", [(bx - 6, btop), (bx + 12, btop - 18), (bx + bw - 12, btop - 18), (bx + bw + 6, btop)], "#A64A34")
    for ti in range(18):
        c.rect("mid_architecture", bx + 10 + ti * 12, btop - 16, 4.0, 15, "#CA6448" if ti % 2 else "#843624", a=0.52)
    # Iconic overhanging carved INDIGO-BLUE Balcón Cusqueño!
    c.rect("mid_architecture", bx + 20, btop + 16, 134, 48, "#264B73", rx=1.4)
    c.rect("mid_architecture", bx + 14, btop + 12, 146, 5.5, "#1B3654")
    c.rect("mid_architecture", bx + 16, btop + 62, 142, 4.5, "#1B3654")
    for wx_b in (bx + 32, bx + 68, bx + 104):
        c.rect("mid_architecture", wx_b, btop + 22, 24, 24, "#1E2E3A")
        c.rect("lit_night", wx_b + 1.8, btop + 23.8, 20.4, 20.4, "#FFE29C", a=0.84)
        c.rect("mid_architecture", wx_b + 11.4, btop + 22, 1.2, 24, "#264B73")
        c.rect("lit_night", wx_b + 11.4, btop + 23, 1.2, 22, "#264B73", a=0.92)
    # Right colonial shuttered window
    c.rect("mid_architecture", bx + 178, btop + 20, 32, 34, "#F6EFE0")
    c.rect("mid_architecture", bx + 180.5, btop + 22.5, 27, 29, "#243440")
    c.rect("mid_architecture", bx + 193.5, btop + 22, 1.0, 30, "#465862", a=0.72)
    c.rect("lit_night", bx + 181, btop + 23, 26, 28, "#FFE29C", a=0.80)
    c.rect("lit_night", bx + 193.5, btop + 22.5, 1.0, 29, "#362820", a=0.88)
    # Lower fitted polygonal Inca dark-andesite masonry plinth (Hatunrumiyoc wall!)
    wall_top = gy - 58.0
    c.rect("mid_architecture", bx, wall_top, bw, 58, "#5A5854")
    inca_cols = ["#706D68", "#5E5C57", "#7D7973", "#52504B"]
    for ri, rh in enumerate([16, 14, 15, 13]):
        ry = wall_top + sum([16, 14, 15, 13][:ri])
        xc = bx + 2
        idx = ri * 5
        while xc < bx + bw - 26:
            w = 18 + ((idx * 11) % 14)
            w = min(w, bx + bw - 2 - xc)
            is_twelve = (ri == 1 and 86 < xc < 118)
            c.rect("mid_architecture", xc + 0.8, ry + 0.8, w - 1.6, rh - 1.6, "#8D887E" if is_twelve else inca_cols[idx % 4], rx=2.2)
            c.rect("mid_architecture", xc + 2.0, ry + 2.0, w - 4.0, 1.8, "#B4AEA2", a=0.32 if is_twelve else 0.18)
            xc += w
            idx += 1
    # Grounded warm alpaca boutique doorway carved inside the Inca wall!
    for layer_name in ("mid_architecture", "lit_night"):
        c.path(layer_name, f"M{bx + 172},{gy}L{bx + 172},{gy - 46}Q{bx + 190},{gy - 56},{bx + 208},{gy - 46}L{bx + 208},{gy}Z", "#264B73")
        c.path(layer_name, f"M{bx + 176},{gy - 12}L{bx + 176},{gy - 42}Q{bx + 190},{gy - 50},{bx + 204},{gy - 42}L{bx + 204},{gy - 12}Z", "#FFE6A2" if layer_name == "lit_night" else "#5A4434", a=0.86)
    c.ellipse("lit_night", bx + 166, gy - 40, 2.8, 3.0, "#FFF4C4", a=0.96)
    c.glow_halo(bx + 166, gy - 40, 11, "#FFE498", "#E89242", 0.30)

    # 2. Right: Vaulted Plaza de Armas PORTALES sandstone colonnade & café (x=722..952)
    px, pw, ptop = 722.0, 230.0, 88.0
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#DFC6A6", "#BFA486"))
    for fi in range(74):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 220), ptop + 6 + ((fi * 17) % 132), 3.6, 1.3, "#F8E8CE" if fi % 2 else "#846C54", a=0.25)
    c.poly("mid_architecture", [(px - 6, ptop), (px + 12, ptop - 18), (px + pw - 12, ptop - 18), (px + pw + 6, ptop)], "#A64A34")
    for ti in range(18):
        c.rect("mid_architecture", px + 10 + ti * 12, ptop - 16, 4.0, 15, "#CA6448" if ti % 2 else "#843624", a=0.52)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#C48A62", "#FAE2CA", "#6E462E")
    # Upper colonial windows w/ emerald green shutters
    for wx in (px + 24, px + 94, px + 164):
        c.rect("mid_architecture", wx - 4, ptop + 14, 3.8, 34, "#2F6652")
        c.rect("mid_architecture", wx + 36.2, ptop + 14, 3.8, 34, "#2F6652")
        c.rect("mid_architecture", wx, ptop + 14, 36, 34, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ptop + 16.5, 31.6, 29, "#243440")
        c.rect("mid_architecture", wx + 17.5, ptop + 16, 1.0, 30, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 17, 30.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, ptop + 16.5, 1.0, 29, "#362820", a=0.88)
    # Three vaulted stone Portal arches with warm café interiors & hanging lanterns!
    for ai in range(3):
        ax = px + 16 + ai * 70
        aw_p = 56.0
        for layer_name in ("mid_architecture", "lit_night"):
            c.path(layer_name, f"M{ax},{gy}L{ax},{gy - 40}Q{ax + aw_p * 0.5},{gy - 66},{ax + aw_p},{gy - 40}L{ax + aw_p},{gy}Z", "#5A4230" if layer_name == "mid_architecture" else "#FFD98A", a=0.82)
            c.rect(layer_name, ax + 10, gy - 26, aw_p - 20, 12, "#C84A3E" if ai == 0 else "#2F6652" if ai == 1 else "#D89A3E", rx=1.2)
            c.rect(layer_name, ax, gy - 14, aw_p, 14, "#7E644E" if layer_name == "mid_architecture" else "#5A4636")
        c.rect("lit_night", ax + aw_p * 0.5 - 0.6, gy - 54, 1.2, 10.0, "#38241C", a=0.92)
        c.ellipse("lit_night", ax + aw_p * 0.5, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(ax + aw_p * 0.5, gy - 43, 12, "#FFE498", "#E89242", 0.30)


def _draw_plaza_flagstones_and_lamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid dark-andesite Cusco Plaza de Armas flagstones!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8C857D", "#5E5953"))
    stone_cols = ["#9C958C", "#807972", "#A8A096", "#706A64"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 13) % 10) - 4
            c.rect("ground_surface", x_cur + 1.2, ry + 1.0, w - 2.4, 10.6, stone_cols[idx % len(stone_cols)], rx=2.6, a=0.82)
            c.rect("ground_surface", x_cur + 2.4, ry + 1.8, w - 5.0, 1.8, "#D8CFC2", a=0.26)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#EAE0D2" if i % 2 else "#3E3A36", a=0.22)
    # Sculpted Andean plaza trees & crimson kantuta planters flanking the Cathedral!
    for pl_x in (294, 666):
        c.rect("near_street", pl_x - 10, gy - 14, 20, 14, "#9A5236", rx=1.6)
        for dx, col in [(-6, "#C8344E"), (-2, "#F0B838"), (3, "#C8344E"), (7, "#E85C42")]:
            c.ellipse("near_street", pl_x + dx, gy - 20, 4.0, 5.2, "#346444")
            c.ellipse("near_street", pl_x + dx, gy - 23.5, 2.8, 2.6, col)
    c.botanical_tree(260, gy, 118, 29, 21, "#2A543B", "#447C52", "#6EA870", "#9CD290", seed=13)
    c.botanical_tree(702, gy, 118, 29, 21, "#2A543B", "#447C52", "#6EA870", "#9CD290", seed=29)
    # Ornate colonial globe lamps flanking the central Cathedral axis cleanly!
    for lx in (244, 386, 574, 718):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_cusco() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "pe/sacred_valley/cusco",
        "Cusco",
        "Catedral del Cusco · Twelve-Angled Stone · Balcón Cusqueño · Portales",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_sacsayhuaman_and_cathedral(c)
    _draw_hatunrumiyoc_and_portales(c)
    _draw_plaza_flagstones_and_lamps(c)
    return c.to_scene_dict()
