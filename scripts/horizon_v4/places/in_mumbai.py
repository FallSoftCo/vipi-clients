"""#174 India · Mumbai — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Marine Drive ("Queen's Necklace") & Art Deco Bay (shard-04):
  - Electric Arabian Sea mango-magenta-indigo twilight sky with soaring coastal
    gulls, layered cumulus banks, crescent moon & 56 twinkling stars
  - Sweeping Back Bay vista: Distant curving Nariman Point skyline & heritage
    Art Deco oceanfront blocks glowing with warm amber windows, crowned by the
    glowing golden curve of Marine Drive's Queen's Necklace streetlamps!
  - Hero waterfront details: Concrete Y-shaped coastal TETRAPODS defending the
    seawall against foaming Arabian Sea swells, plus shimmering sunset reflections
  - Foreground Marine Drive promenade: Iconic curved twin-arm streetlamps,
    sitting sea-wall parapet, rain-tree & coconut palms, parked vintage black-and-
    yellow KAALI-PEELI taxi, roasted corn cart & speckled seaside promenade!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _art_deco_block(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, wall_a: str, wall_b: str, accent: str
) -> None:
    gy = c.ground_y
    # Classic Mumbai Marine Drive curved-corner Art Deco apartment block!
    c.rect("mid_architecture", x, top_y + 12, w, gy - (top_y + 12), grad=lin_grad(x, top_y + 12, x, gy, wall_a, wall_b))
    # Stepped streamlined Art Deco central ziggurat crown!
    c.rect("mid_architecture", x + w * 0.22, top_y, w * 0.56, 12, wall_a)
    c.rect("mid_architecture", x + w * 0.34, top_y - 9, w * 0.32, 9, wall_a)
    c.rect("mid_architecture", x + w * 0.44, top_y - 16, w * 0.12, 7, accent)
    # Crisp horizontal eyebrow sun-breaker fins, fluted pilasters & nautical porthole windows!
    c.rect("mid_architecture", x - 2, top_y + 12, w + 4, 3.0, accent)
    c.rect("mid_architecture", x - 2, top_y + 15.2, w + 4, 1.4, "#4A3A38", a=0.45)
    for fi in range(3):
        c.rect("mid_architecture", x + w * 0.48 + (fi - 1) * 6, top_y - 6, 2.2, gy - top_y - 20, "#F8F0E2", a=0.55)
    # Iconic Mumbai Art Deco stepped corner nautical porthole medallions
    for px_o in (x + w * 0.28, x + w * 0.72):
        c.ellipse("mid_architecture", px_o, top_y + 6, 4.2, 4.2, accent)
        c.ellipse("mid_architecture", px_o, top_y + 6, 2.5, 2.5, "#2C2630")
        c.ellipse("lit_night", px_o, top_y + 6, 2.0, 2.0, "#FFD880", a=0.84)
    # Rooftop stylized Art Deco radio mast & terracotta water tank
    c.rect("mid_architecture", x + w * 0.5 - 1.0, top_y - 28, 2.0, 12, accent)
    c.ellipse("lit_night", x + w * 0.5, top_y - 29, 1.8, 1.8, "#FF7A62", a=0.90)
    # Recessed rounded corner balconies with warm glowing Deco windows & railings!
    rows = 4
    cols = 3
    cw = (w - 28) / cols
    for r in range(rows):
        wy = top_y + 22 + r * 20
        if wy + 13 > gy - 18:
            break
        # Continuous Deco cantilevered eyebrow ledge & slim horizontal balcony rail
        c.rect("mid_architecture", x + 6, wy - 2.0, w - 12, 2.2, "#F6ECDC", a=0.72)
        c.rect("mid_architecture", x + 8, wy + 8.6, w - 16, 1.1, accent, a=0.65)
        for ci in range(cols):
            wx = x + 10 + ci * (cw + 4)
            c.rect("mid_architecture", wx, wy, cw, 11.5, "#2C2630")
            lit = ((r * 7 + ci * 13 + int(x)) % 5) != 0
            if lit:
                c.rect("lit_night", wx + 1.5, wy + 1.5, cw - 3, 8.5, "#FFD478" if (r + ci) % 2 == 0 else "#FFE8A8", a=0.74)
            c.rect("mid_architecture", wx + cw * 0.5 - 0.6, wy, 1.2, 11.5, "#5A4A48")
            c.rect("lit_night", wx + cw * 0.5 - 0.6, wy, 1.2, 11.5, "#4E3A36", a=0.80)
            # Subtle second vertical Deco muntin bar
            c.rect("mid_architecture", wx + cw * 0.25 - 0.4, wy, 0.8, 11.5, "#5A4A48", a=0.55)
            c.rect("mid_architecture", wx + cw * 0.75 - 0.4, wy, 0.8, 11.5, "#5A4A48", a=0.55)
    # Curved rounded Deco corner veranda bays along inner facade edge
    for cy_d in range(3):
        c.ellipse("mid_architecture", x + 4.5, top_y + 28 + cy_d * 20, 4.5, 6.5, accent, a=0.55)
        c.ellipse("mid_architecture", x + w - 4.5, top_y + 28 + cy_d * 20, 4.5, 6.5, accent, a=0.55)
    # Ground-floor curved awning & glowing Irani-café lobby portal
    c.rect("mid_architecture", x + 10, gy - 18, w - 20, 18, "#2A1F22")
    c.rect("lit_night", x + 14, gy - 16, w - 28, 14, "#F2B052", a=0.58)
    c.scalloped_awning("mid_architecture", x + 6, gy - 20, w - 12, 6.5, 6, accent, "#FAF2E4", "#24181A")


def _kaali_peeli_taxi(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    # Iconic Mumbai vintage black-and-yellow Premier Padmini taxi!
    c.ellipse("near_street", x + 34, gy + 1.5, 36, 3.2, "#1A141C", a=0.34)
    # Lower matte black body tub + upper sunny yellow cabin roof
    c.poly("near_street", [(x + 2, gy - 7), (x + 4, gy - 19), (x + 64, gy - 19), (x + 68, gy - 7)], "#22242A")
    c.rect("near_street", x + 4, gy - 14, 60, 2.5, "#E8B624")
    c.poly("near_street", [(x + 14, gy - 19), (x + 21, gy - 32), (x + 48, gy - 32), (x + 56, gy - 19)], "#F4C22E")
    # Dark tinted front/rear cab windows + crisp yellow pillar
    c.poly("near_street", [(x + 17, gy - 20), (x + 22, gy - 30), (x + 34, gy - 30), (x + 34, gy - 20)], "#283644")
    c.poly("near_street", [(x + 37, gy - 20), (x + 37, gy - 30), (x + 47, gy - 30), (x + 53, gy - 20)], "#283644")
    # Roof chrome luggage carrier bar & tiny yellow TAXI sign
    c.rect("near_street", x + 29, gy - 35.5, 11, 3.5, "#F6C834")
    c.rect("lit_night", x + 30.5, gy - 34.5, 8, 1.8, "#FFF4C4", a=0.90)
    # Chrome bumpers & glowing round headlamp / red taillight
    c.rect("near_street", x, gy - 10, 4.5, 2.8, "#D4D8DC")
    c.rect("near_street", x + 65, gy - 10, 4.5, 2.8, "#D4D8DC")
    c.ellipse("lit_night", x + 3.2, gy - 15.0, 2.4, 2.8, "#FFF4C2", a=0.95)
    c.glow_halo(x + 3.2, gy - 15.0, 18, "#FFE694", "#F2A832", 0.34)
    c.ellipse("lit_night", x + 66.2, gy - 15.0, 1.8, 2.4, "#F25444", a=0.90)
    for wx_t in (x + 15, x + 53):
        c.ellipse("near_street", wx_t, gy - 6.0, 6.2, 6.2, "#1A1B20")
        c.ellipse("near_street", wx_t, gy - 6.0, 2.8, 2.8, "#D8D6CE")


def _palm_tree(
    c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float
) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(
        layer,
        f"M{_r(x - 3.4)},{_r(base_y)}Q{_r(x + lean * 0.4 - 2.0)},{_r(base_y - h * 0.55)},{_r(tx - 1.7)},{_r(ty)}"
        f"L{_r(tx + 1.7)},{_r(ty)}Q{_r(x + lean * 0.4 + 2.0)},{_r(base_y - h * 0.55)},{_r(x + 3.4)},{_r(base_y)}Z",
        "#644838",
    )
    for fi in range(8):
        c.rect(layer, x + lean * (fi / 8.0) - 2.5, base_y - (fi + 1) * (h / 9.0), 5.0, 1.3, "#402C20", a=0.55)
    for dx, dy, cx_o, cy_o, col in [
        (-34, 14, -18, -12, "#24543A"),
        (-26, -14, -15, -24, "#3A7248"),
        (-6, -26, -3, -30, "#548C54"),
        (22, -20, 14, -26, "#3A7248"),
        (34, 12, 18, -12, "#224E36"),
        (19, 22, 14, -2, "#1A3E2C"),
        (-19, 22, -14, -2, "#1A3E2C"),
    ]:
        c.path(
            layer,
            f"M{_r(tx)},{_r(ty)}Q{_r(tx + cx_o)},{_r(ty + cy_o)},{_r(tx + dx)},{_r(ty + dy)}"
            f"Q{_r(tx + cx_o * 0.58)},{_r(ty + cy_o * 0.28)},{_r(tx)},{_r(ty + 2.1)}Z",
            col,
        )


def _draw_sky_bay_and_necklace(c: PlaceSceneCanvas) -> None:
    # Electric Mumbai Arabian Sea mango-magenta-indigo dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A2250", "#FA9A58", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#C25072", "#FFE4A6", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 124, 150, 150, grad=rad_grad(480, 124, 150, "#FFF6D8", "#F28456", 0.42, 0.0))
    c.ellipse("sky_haze", 480, 124, 28, 28, grad=rad_grad(480, 124, 28, "#FFFDE8", "#FFD076", 0.94, 0.0))
    c.cirrus_streak(180, 26, 200, 3.0, "#F8D8BE", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#F0B6C8", 0.26)
    c.cumulus_bank(262, 52, 166, 13, "#603C6E", "#C66E86", "#FFE4B2", a=0.40, seed=37)
    c.cumulus_bank(712, 48, 170, 13, "#543666", "#B8647C", "#FCD6A4", a=0.40, seed=89)
    for bx, by, sc in [(342, 70, 0.96), (364, 62, 0.80), (382, 72, 0.72), (618, 64, 0.92), (640, 70, 0.76)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#382644", a=0.66)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Subtle distant haze hills & Malabar Hill headland framing Back Bay!
    c.path("far_horizon", "M0,180L0,152Q160,138,310,164L380,180Z", "#4D4460", a=0.65)
    c.path("far_horizon", "M580,180L640,164Q790,138,960,150L960,180Z", "#4A425E", a=0.65)
    # Distant Nariman Point / Back Bay towers curving gracefully with stepped crowns!
    towers = [
        (206, 26, 78), (234, 22, 92), (258, 28, 108), (288, 20, 86),
        (310, 26, 74), (338, 18, 66), (358, 24, 58), (384, 18, 48),
        (594, 20, 52), (616, 24, 62), (642, 22, 74), (666, 28, 92),
        (696, 22, 104), (720, 26, 84), (748, 22, 70),
    ]
    for tx_t, tw_t, th_t in towers:
        c.rect("mid_landmark", tx_t, 180 - th_t, tw_t, th_t, "#4B4460", a=0.88)
        c.rect("mid_landmark", tx_t, 180 - th_t, tw_t * 0.35, th_t, "#6E5A78", a=0.45)
        if th_t >= 84:
            c.rect("mid_landmark", tx_t + tw_t * 0.25, 174 - th_t, tw_t * 0.5, 6, "#5C5272", a=0.85)
            c.rect("mid_landmark", tx_t + tw_t * 0.48, 162 - th_t, 1.4, 12, "#847292", a=0.80)
            c.ellipse("lit_night", tx_t + tw_t * 0.48 + 0.7, 161 - th_t, 1.3, 1.3, "#FF7862", a=0.90)
        for wr in range(3, int(th_t // 10)):
            wy_t = 180 - wr * 9.5
            for wc in range(2):
                if ((tx_t + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", tx_t + 3.5 + wc * (tw_t * 0.46), wy_t, tw_t * 0.30, 2.4, "#FFD678", a=0.62)
    # Soft distant Arabian Sea fishing boat silhouettes along the golden sunset horizon
    for bx_h, by_h in [(428, 188), (546, 194)]:
        c.path("mid_water", f"M{bx_h - 10},{by_h}Q{bx_h},{by_h + 3},{bx_h + 10},{by_h}L{bx_h + 7},{by_h + 2.5}L{bx_h - 7},{by_h + 2.5}Z", "#26283C")
        c.ellipse("lit_night", bx_h, by_h - 2, 1.4, 1.4, "#FFE89A", a=0.85)
    # Iconic sweeping golden curve of Marine Drive's QUEEN'S NECKLACE lights!
    for qi in range(26):
        t = qi / 25.0
        qx = 216 + t * 528
        qy = 176 - 6.0 * (1.0 - abs(t - 0.5) * 2.0) ** 1.4 + (4.0 if qi < 5 or qi > 20 else 0.0)
        c.ellipse("lit_night", qx, qy, 2.0, 2.0, "#FFF2B6", a=0.92)
        c.glow_halo(qx, qy, 7.5, "#FFE088", "#F09830", 0.30)

    # Shimmering twilight Arabian Sea across Back Bay
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#1C5E7E", "#0C2B42"))
    for si in range(28):
        sy_r = 181 + si * 1.85
        spread = 28 + si * 3.2
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.55 + (si % 3) * 0.22)
        c.rect("mid_water", 480 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#FFE6AC" if si % 2 == 0 else "#F4AA72", a=0.44 - si * 0.008)
    for gi in range(240):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 89) * 2246822519) >> 14) & 0xFFFF
        c.rect("mid_water", 10 + (hx % 940), 182 + (hy % 46), 12 + (gi % 4) * 6, 1.1, "#CCF0F8" if gi % 2 else "#FFE2A2", a=0.36)
    # Soft white Arabian Sea spray along seawall tetrapods
    c.path("mid_water", "M0,222Q220,216,480,224T960,220L960,234L0,234Z", "#D8EEF2", a=0.62)

    # Signature concrete Y-shaped Mumbai coastal TETRAPODS along Marine Drive edge!
    for tx_p in range(224, 748, 22):
        h_off = (tx_p // 22) % 3
        ty_p = 224 - h_off * 2.5
        c.poly("mid_water", [(tx_p - 8, ty_p + 6), (tx_p, ty_p - 6), (tx_p + 8, ty_p + 6)], "#7A7A7C")
        c.poly("mid_water", [(tx_p - 10, ty_p + 1), (tx_p + 2, ty_p - 2), (tx_p - 2, ty_p + 8)], "#5E5E62")
        c.poly("mid_water", [(tx_p + 1, ty_p - 5), (tx_p + 10, ty_p + 2), (tx_p + 4, ty_p + 7)], "#989490", a=0.80)


def _draw_promenade_and_details(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Low concrete Marine Drive seawall sitting parapet
    c.rect("mid_architecture", 0, gy - 15, PLACE_VB_W, 15, "#8E8A86")
    c.rect("mid_architecture", 0, gy - 18, PLACE_VB_W, 3.6, "#C4BEB6")

    # Iconic flanking cream-and-peach Mumbai Art Deco seafront apartment blocks!
    _art_deco_block(c, 8, 194, 108, "#F2DFC6", "#CBB092", "#2C7E7C")
    _art_deco_block(c, 758, 194, 112, "#F2CEC0", "#C89B8C", "#D06246")

    # Leaning coastal coconut palms framing the bay
    _palm_tree(c, "near_street", 214, gy - 2, 108, 15)
    _palm_tree(c, "near_street", 744, gy - 2, 112, -15)

    # Iconic tall curved Marine Drive twin-arm promenade streetlamps!
    for lx_p in (276, 408, 552, 684):
        c.rect("near_street", lx_p - 2.0, gy - 54, 4.0, 54, "#3A3E44")
        c.rect("near_street", lx_p - 4.8, gy - 7, 9.6, 7, "#565A62")
        c.path("near_street", f"M{lx_p - 12},{gy - 54}Q{lx_p},{gy - 62},{lx_p + 12},{gy - 54}L{lx_p + 11},{gy - 51.5}Q{lx_p},{gy - 59},{lx_p - 11},{gy - 51.5}Z", "#3A3E44")
        for dx_l in (-10.5, 10.5):
            c.ellipse("lit_night", lx_p + dx_l, gy - 50.0, 2.8, 3.4, "#FFF4C2", a=0.95)
            c.glow_halo(lx_p + dx_l, gy - 50.0, 16, "#FFE290", "#E8862C", 0.34)

    # Iconic Mumbai concrete Y-shaped coastal TETRAPODS clearly visible atop seawall, drawn behind taxi & cart!
    for tx_p in range(230, 740, 28):
        h_off = (tx_p // 28) % 2
        ty_p = gy - 20 - h_off * 2.2
        c.poly("near_street", [(tx_p - 9, ty_p + 7), (tx_p, ty_p - 6), (tx_p + 9, ty_p + 7)], "#7E7A76")
        c.poly("near_street", [(tx_p - 11, ty_p + 1), (tx_p + 1, ty_p - 2), (tx_p - 2, ty_p + 8)], "#5E5A58")
        c.poly("near_street", [(tx_p + 1, ty_p - 6), (tx_p + 11, ty_p + 2), (tx_p + 4, ty_p + 7)], "#A49E98", a=0.86)

    # Iconic vintage black-and-yellow kaali-peeli Mumbai taxi parked along Marine Drive!
    _kaali_peeli_taxi(c, 314, gy - 1)
    # Coastal bhel-puri / roasted-corn wooden pushcart
    cx_c = 602
    c.rect("near_street", cx_c, gy - 16, 42, 10, "#9E6A42")
    c.path("near_street", f"M{cx_c - 6},{gy - 30}Q{cx_c + 21},{gy - 40},{cx_c + 48},{gy - 30}Z", "#D85838")
    c.rect("near_street", cx_c + 2, gy - 30, 1.8, 14, "#5E3E26")
    c.rect("near_street", cx_c + 38, gy - 30, 1.8, 14, "#5E3E26")
    c.ellipse("near_street", cx_c + 10, gy - 5.5, 5.5, 5.5, "#3E322C")
    c.ellipse("near_street", cx_c + 32, gy - 5.5, 5.5, 5.5, "#3E322C")
    c.ellipse("lit_night", cx_c + 21, gy - 26, 2.2, 2.6, "#FFF2BE", a=0.92)
    c.glow_halo(cx_c + 21, gy - 26, 13, "#FFE290", "#E8862C", 0.32)

    # Wide warm terrazzo-speckled Marine Drive concrete promenade foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9C948C", "#6A6460"))
    # Crisp inlaid pale-stone promenade expansion grid lines
    row_ys = [gy + 14, gy + 32, gy + 54, gy + 78]
    for ry in row_ys:
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.3, "#544F4D", a=0.45)
    for ci in range(13):
        cx_g = 40 + ci * 76
        c.poly("ground_surface", [(cx_g, gy), (cx_g + 1.5, gy), (cx_g + (cx_g - 480) * 0.14 + 1.5, 320), (cx_g + (cx_g - 480) * 0.14, 320)], "#544F4D", a=0.38)
    # Fine coastal granite terrazzo flecks via Knuth hash
    for gi in range(740):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 199) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EFE6DA" if gi % 2 else "#383436", a=0.28)
    for lx_p in (105, 276, 408, 552, 684, 855):
        c.ellipse("ground_surface", lx_p, gy + 18, 46, 11, grad=rad_grad(lx_p, gy + 18, 46, "#F6C06C", "#6A6460", 0.24, 0.0))


def build_mumbai() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "in/mumbai",
        "Mumbai",
        "Marine Drive · Queen's Necklace · Art Deco · Kaali-Peeli Taxi",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_bay_and_necklace(c)
    _draw_promenade_and_details(c)
    return c.to_scene_dict()
