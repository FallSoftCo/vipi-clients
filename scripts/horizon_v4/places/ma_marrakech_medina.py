"""#161 Morocco · Marrakech · Medina — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Covered Souk Alley, Zellij Fountain & Berber Rugs (shard-04):
  - Warm terracotta-amber sky glimpsed through the iconic criss-crossing cedar
    PERGOLA LATTICE roof covering Marrakech's vibrant covered souk lane!
  - Hero centerpiece: Ornate arched Moroccan RIAD horseshoe gateway framed with
    emerald-cobalt-saffron ZELLIJ mosaic wall tilework & a splashing scalloped
    green marble wall fountain with brass spout!
  - Rich artisan stalls bursting with color: Hanging crimson, indigo, saffron
    & emerald woven BERBER CARPETS, round stacked Moroccan leather poufs,
    conical jewel-toned spice pyramids (turmeric, paprika, saffron, cumin!),
    and clusters of glowing pierced-brass lanterns
  - Worn ochre-rose medina flagstones dappled with warm diagonal sunlight bars
    filtered through the overhead cedar souk pergola slats!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_pergola(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E224A", "#F6985E", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#B85258", "#FFE6AE", 0.0, 0.48))
    c.ellipse("sky_haze", 480, 128, 290, 114, grad=rad_grad(480, 128, 290, "#FFF6DA", "#DE7046", 0.54, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C0", 0.26)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(38):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Distant Medina rose-plaster rooftop parapet silhouettes & slender minaret echo
    for rx_m, rw_m, ry_m, col_m in [
        (312, 54, 108, "#CE7A62"), (368, 48, 102, "#DC8E70"),
        (544, 52, 104, "#D68268"), (598, 56, 110, "#C47058"),
    ]:
        c.rect("far_horizon", rx_m, ry_m, rw_m, 126, col_m)
        c.rect("far_horizon", rx_m - 1, ry_m - 2.6, rw_m + 2, 3.0, "#F4E4D0", a=0.65)
    # Distant little mosque minaret peeking right behind pergola slats
    c.rect("far_horizon", 422, 42, 18, 66, "#D88266")
    c.rect("far_horizon", 422, 48, 18, 4.0, "#1F6E76")
    c.ellipse("far_horizon", 431, 36, 3.0, 3.0, "#E8BA46")

    # Iconic overhead slatted cedar wood SOUK PERGOLA anchored into flanking riad walls!
    for px_s in range(312, 650, 14):
        c.rect("near_street", px_s, 84, 5.4, 3.8, "#5A3620")
        c.rect("near_street", px_s, 87.8, 5.4, 1.4, "#321C10", a=0.60)
    c.rect("near_street", 306, 81, 348, 3.6, "#7A4C2C")
    c.rect("near_street", 306, 89.2, 348, 2.8, "#4A2C1A")
    # Solid cedar corbel brackets anchoring pergola ends squarely into the flanking walls
    c.poly("near_street", [(306, 92), (318, 92), (306, 108)], "#4A2C1A")
    c.poly("near_street", [(654, 92), (642, 92), (654, 108)], "#4A2C1A")

    # HERO CENTER: Grand ZELLIJ Mosaic Fountain Courtyard & Riad Horseshoe Gate!
    gy = c.ground_y
    cx = 480.0
    c.rect("mid_landmark", cx - 96, 108, 192, gy - 108, grad=lin_grad(cx - 96, 108, cx + 96, 108, "#DF8C6E", "#A65A48"))
    for bi in range(62):
        c.rect("mid_landmark", cx - 90 + ((bi * 31) % 176), 114 + ((bi * 13) % 108), 6.4, 2.0, "#F8CCA8" if bi % 2 else "#72362C", a=0.32)
    # Trefoil stepped Moroccan courtyard parapet crest
    for mx_p in range(int(cx - 92), int(cx + 88), 16):
        c.path("mid_landmark", f"M{mx_p},108L{mx_p},100L{mx_p + 5},95L{mx_p + 10},100L{mx_p + 10},108Z", "#E69678")
    # Ornate emerald/cobalt/saffron ZELLIJ glazed tile frame around central riad archway!
    c.rect("mid_landmark", cx - 42, 134, 84, gy - 134, "#1C5A62")
    for zi in range(10):
        tx_z = cx - 38 + zi * 7.8
        c.rect("mid_landmark", tx_z, 137, 5.2, 5.2, "#F2C83C" if zi % 2 else "#38A8A8")
    for zy_i in range(11):
        ty_z = 146 + zy_i * 7.8
        c.rect("mid_landmark", cx - 38.5, ty_z, 4.6, 5.0, "#F2C83C" if zy_i % 2 else "#52B8B8")
        c.rect("mid_landmark", cx + 33.9, ty_z, 4.6, 5.0, "#52B8B8" if zy_i % 2 else "#F2C83C")
    # Recessed carved cedar wood riad horseshoe doorway glowing warmly at night
    c.path("mid_landmark", f"M{cx - 26},{gy}L{cx - 26},172Q{cx},146,{cx + 26},172L{cx + 26},{gy}Z", "#2E1C16")
    c.rect("lit_night", cx - 20, 174, 40, gy - 174, "#FFD47A", a=0.72)
    c.rect("mid_landmark", cx - 1.0, 172, 2.0, gy - 172, "#5E3A22")
    # Carved brass Moroccan wall sconces glowing above both turquoise zellij fountains!
    for fx_m in (cx - 68, cx + 68):
        c.rect("mid_landmark", fx_m - 0.8, 152, 1.6, 5.6, "#2A1E1A")
        c.poly("mid_landmark", [(fx_m, 156), (fx_m + 3.8, 161), (fx_m, 166), (fx_m - 3.8, 161)], "#D8AA46")
        c.ellipse("lit_night", fx_m, 161, 2.4, 3.2, "#FFF4C4", a=0.88)
        c.glow_halo(fx_m, 161, 14, "#FFE498", "#E08434", 0.34)
        c.rect("mid_landmark", fx_m - 14, gy - 44, 28, 44, "#1F646C", rx=4.0)
        c.rect("mid_landmark", fx_m - 11, gy - 41, 22, 32, "#32A0A6", rx=3.0)
        c.ellipse("mid_landmark", fx_m, gy - 28, 2.2, 2.2, "#E8BA46")
        c.rect("mid_landmark", fx_m - 1.0, gy - 26, 2.0, 15, "#B8F0FA", a=0.78)
        c.rect("mid_landmark", fx_m - 17, gy - 12, 34, 12, "#F2EAE0", rx=1.8)
        c.rect("mid_landmark", fx_m - 14, gy - 13.4, 28, 3.0, "#389EB0")
        c.ellipse("lit_night", fx_m, gy - 12.6, 8.0, 1.4, "#A0F2FF", a=0.72)


def _souk_stall_building(c: PlaceSceneCanvas, x: float, w: float, top_y: float, hi: str, lo: str, awc: str, seed: int) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    for fi in range(44):
        c.rect("mid_architecture", x + 6 + ((fi * 29 + seed * 11) % max(8, int(w - 14))), top_y + 8 + ((fi * 17) % 108), 5.6, 1.8, "#F8CCA8" if fi % 2 else "#6A362C", a=0.30)
    for mx_b in range(int(x + 4), int(x + w - 8), 14):
        c.path("mid_architecture", f"M{mx_b},{top_y}L{mx_b},{top_y - 5.5}L{mx_b + 4.5},{top_y - 9.5}L{mx_b + 9},{top_y - 5.5}L{mx_b + 9},{top_y}Z", hi)
    cols = 2
    ww = 22.0
    gap = (w - cols * ww) / (cols + 1)
    for row_y in (top_y + 18, top_y + 56):
        if row_y + 28 > gy - 68:
            continue
        for ci in range(cols):
            wx = x + gap + ci * (ww + gap)
            c.rect("mid_architecture", wx - 1.8, row_y - 1.8, ww + 3.6, 28.6, "#FAF2E4", rx=5.2)
            c.rect("mid_architecture", wx, row_y, ww, 25, "#2A201E", rx=4.2)
            c.rect("lit_night", wx + 1.2, row_y + 1.2, ww - 2.4, 22.6, "#FFE29C", a=0.80, rx=3.2)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx + ww * 0.5 - 0.6, row_y, 1.2, 25, "#242A2E")
                c.rect(ln, wx, row_y + 11.8, ww, 1.2, "#242A2E")
    c.scalloped_awning("mid_architecture", x + 4, gy - 64, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 51, w - 16, 51, "#2A1E1A")
    c.rect("lit_night", x + 14, gy - 44, w - 28, 34, "#FFD47E", a=0.82)
    # Hanging vibrant Berber woven carpets (crimson, cobalt, saffron!)
    for ri, rcol in enumerate(["#A82832", "#1C5676", "#D89428"]):
        rx_c = x + 16 + ri * ((w - 48) / 2.0)
        c.rect("mid_architecture", rx_c, gy - 46, 15, 27, rcol)
        c.rect("mid_architecture", rx_c + 2.5, gy - 43, 10, 21, "#FAF0DC", a=0.38)
        c.poly("mid_architecture", [(rx_c + 7.5, gy - 40), (rx_c + 10.5, gy - 32.5), (rx_c + 7.5, gy - 25), (rx_c + 4.5, gy - 32.5)], rcol)
        # Keep carpet silhouettes softly echoed at Blue Hour!
        c.rect("lit_night", rx_c + 2.0, gy - 44, 11, 23, rcol, a=0.45)
    # Stacked conical jewel-toned Moroccan spice pyramids flanking doorway!
    for si, scol in enumerate(["#E8A622", "#C43426", "#D26422", "#5A7836"]):
        sx_p = x + 22 + si * 30
        if sx_p + 12 < x + w - 10:
            c.rect("near_street", sx_p - 8, gy - 7.5, 16, 7.5, "#8E5C36", rx=1.2)
            c.poly("near_street", [(sx_p - 7.5, gy - 7.5), (sx_p, gy - 17.5), (sx_p + 7.5, gy - 7.5)], scol)
    # Hanging pierced brass souk lanterns glowing beneath awning
    for li, lcol in enumerate(["#E8B238", "#38A89A", "#E65242"]):
        lx_l = x + 26 + li * ((w - 52) / 2.0)
        c.rect("mid_architecture", lx_l - 0.5, gy - 52, 1.0, 6.0, "#2A1E1A")
        c.poly("mid_architecture", [(lx_l, gy - 46), (lx_l + 4.2, gy - 40), (lx_l, gy - 34), (lx_l - 4.2, gy - 40)], lcol)
        c.ellipse("lit_night", lx_l, gy - 40, 2.8, 3.8, "#FFF4C4", a=0.88)
        c.glow_halo(lx_l, gy - 40, 11, "#FFE498", lcol, 0.34)


def _draw_souk_alley_and_dappled_stone(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _souk_stall_building(c, 6, 150, 74, "#DC866A", "#A25846", "#1C5A52", 1)
    _souk_stall_building(c, 160, 148, 82, "#E4A076", "#AA6E4E", "#A82E2A", 2)
    _souk_stall_building(c, 652, 148, 82, "#D88E6C", "#9E6046", "#1E4C78", 3)
    _souk_stall_building(c, 804, 150, 74, "#DF9670", "#A66648", "#8E422C", 4)

    # Stacked round Moroccan leather poufs flanking zellij gate
    for px_p, pcol in [(336, "#C4722C"), (354, "#B83430"), (606, "#1E5E6A"), (624, "#C8942E")]:
        c.ellipse("near_street", px_p, gy - 5.0, 8.2, 5.2, pcol)
        c.ellipse("near_street", px_p, gy - 6.8, 5.8, 2.2, "#F6E4BE", a=0.42)
    # Cluster of glowing pierced-brass lanterns hanging from the cedar pergola!
    for lx_p, ly_p, lcol in [
        (368, 96, "#E8A638"), (414, 102, "#E65242"), (480, 106, "#38A89A"),
        (546, 102, "#E8A638"), (592, 96, "#E65242"),
    ]:
        c.rect("near_street", lx_p - 0.6, 89, 1.2, ly_p - 89, "#2A1E1A")
        c.poly("near_street", [(lx_p, ly_p), (lx_p + 4.4, ly_p + 6.4), (lx_p, ly_p + 12.8), (lx_p - 4.4, ly_p + 6.4)], "#D8AA46")
        c.ellipse("lit_night", lx_p, ly_p + 6.4, 2.8, 4.0, "#FFF4C4", a=0.90)
        c.glow_halo(lx_p, ly_p + 6.4, 14, "#FFE498", lcol, 0.36)

    # Warm ochre-rose medina flagstones dappled with diagonal pergola sunlight shafts!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CB967A", "#8A5A46"))
    stone_cols = ["#D8A488", "#B48066", "#E2B296", "#A47058"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF2E2", a=0.22)
            x_cur += w
            idx += 1
    # Signature warm diagonal dappled sun bars filtered through the cedar pergola!
    for di in range(8):
        dx_s = 326 + di * 36
        c.poly("ground_surface", [(dx_s, gy), (dx_s + 16, gy), (dx_s - 22, 320), (dx_s - 38, 320)], "#FFE4B6", a=0.14)
    for i in range(520):
        hx = ((i * 2654435761) >> 14) & 0xFFFF
        hy = (((i + 59) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 3 + (hy % 82), 1.6, 1.0, "#FFF2E2" if i % 2 else "#5A3428", a=0.20)


def build_medina() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ma/marrakech/medina",
        "Medina",
        "Covered Souk · Cedar Pergola · Zellij Fountain · Berber Rugs",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_pergola(c)
    _draw_souk_alley_and_dappled_stone(c)
    return c.to_scene_dict()
