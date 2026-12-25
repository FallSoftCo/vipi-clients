"""#013 Montreal · Old Port (Vieux-Montréal), Canada — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x European-colonial North American editorial craft:
  - Luminous St. Lawrence rose-amber sunset fading into deep indigo twilight, cirrus & cumulus
  - Far St. Lawrence River shimmer + distant Jacques Cartier Bridge silhouette + glowing
    LA GRANDE ROUE DE MONTREAL Ferris wheel w/ radial spokes & warm rim lights!
  - Star landmarks:
    * NOTRE-DAME BASILICA (twin Gothic Revival limestone bell towers, arched lancet louvers,
      central balustrade, triple pointed-arch portals & warm rose/clerestory glow!)
    * OLD PORT CLOCK TOWER (Tour de l'Horloge — crisp white shaft, oxidized verdigris pyramid
      cap, illuminated clock dial & warm pier beacon!)
  - Historic 18th-century Place Jacques-Cartier greystone facades: warm silver-beige limestone
    ashlar courses, steep zinc/verdigris-copper dormer roofs, striped burgundy/forest bistro
    awnings, arched stone doorways & glowing multi-pane brass windows!
  - Organic ground plane (ZERO uniform brick grid!): irregular hand-laid Rue Saint-Paul
    warm/cool cobblestones, wrought-iron promenade railing, twin-globe heritage streetlamps,
    outdoor café bistro tables w/ striped parasols & twilight cobblestone shimmer!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_river(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, 190, "#F4A488", "#FEE6BE", 0.0, 0.56))
    c.cirrus_streak(168, 24, 178, 4.2, "#FFE6D0", 0.30)
    c.cirrus_streak(638, 22, 168, 4.0, "#FCDED0", 0.28)
    c.cumulus_bank(166, 58, 220, 26, "#A294B6", "#D69EA6", "#FDE4C8", a=0.44, seed=4)
    c.cumulus_bank(776, 54, 224, 28, "#9A8CAE", "#CE98A2", "#FCDEC4", a=0.42, seed=9)
    # Distant South Shore & St. Lawrence River strip
    c.path("far_horizon", "M0,180Q260,152,480,164Q720,148,964,166L964,196L0,196Z", fill="#7E869E", a=0.68)
    c.rect("mid_water", 260, 180, 440, 54, grad=lin_grad(480, 180, 480, 234, "#4A8BA0", "#225068"))
    for wx, wy, wl in [(312, 192, 40), (432, 200, 52), (564, 194, 46), (632, 210, 38)]:
        c.wave_glint("mid_water", wx, wy, wl, 1.4, "#DCF6FA", 0.44)

    # ===== LA GRANDE ROUE DE MONTREAL FERRIS WHEEL (x=312!) =====
    fx, fy, fr = 312.0, gy - 54.0, 34.0
    c.beam("mid_landmark", fx - 18, gy - 2, fx, fy, 2.2, "#464C58")
    c.beam("mid_landmark", fx + 18, gy - 2, fx, fy, 2.2, "#383E4A")
    # Rim circles via polygon ring + spokes & glowing gondolas!
    pts_o = [(fx + math.cos((i / 20.0) * math.tau) * fr, fy + math.sin((i / 20.0) * math.tau) * fr) for i in range(20)]
    pts_i = [(fx + math.cos((i / 20.0) * math.tau) * (fr - 2.6), fy + math.sin((i / 20.0) * math.tau) * (fr - 2.6)) for i in range(20)]
    for i in range(20):
        j = (i + 1) % 20
        c.poly("mid_landmark", [pts_o[i], pts_o[j], pts_i[j], pts_i[i]], "#EAE4DC")
    for i in range(10):
        ang = (i / 10.0) * math.tau
        c.beam("mid_landmark", fx, fy, fx + math.cos(ang) * fr, fy + math.sin(ang) * fr, 0.9, "#C8C2BA", a=0.72)
        gx_w = fx + math.cos(ang) * fr
        gy_w = fy + math.sin(ang) * fr
        c.ellipse("mid_landmark", gx_w, gy_w, 2.8, 2.8, "#FAF4EC")
        c.ellipse("lit_night", gx_w, gy_w, 2.4, 2.4, "#FFE69E", a=0.96)
    c.glow_halo(fx, fy, 42, "#FFF2CA", "#4C88B4", 0.24)
    c.wave_glint("lit_night", fx, gy - 14, 48, 2.0, "#FFE0A4", 0.36)
    # Charming St. Lawrence River sightseeing boat gliding past Old Port!
    bx_s, wy_s = 378.0, 200.0
    c.poly("mid_water", [(bx_s - 20, wy_s), (bx_s + 20, wy_s), (bx_s + 16, wy_s + 4.5), (bx_s - 16, wy_s + 4.5)], "#2E4658")
    c.rect("mid_water", bx_s - 14, wy_s - 6.0, 28, 6.0, "#FAF4EC", rx=0.8)
    for wx_f in range(int(bx_s - 11), int(bx_s + 11), 5):
        c.rect("mid_water", wx_f, wy_s - 4.2, 3.0, 2.0, "#465868")
        c.rect("lit_night", wx_f, wy_s - 4.2, 3.0, 2.0, "#FFE4A2", a=0.92)
    c.wave_glint("mid_water", bx_s - 22, wy_s + 4.0, 18, 1.3, "#EAF8FC", 0.48)


def _draw_notre_dame_and_clock_tower(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR LANDMARK 1: NOTRE-DAME BASILICA TWIN TOWERS (x=478!) =====
    cx = 478.0
    # Center nave facade & pediment
    c.rect("mid_landmark", cx - 24, gy - 84, 48, 84, grad=lin_grad(cx - 24, gy - 84, cx + 24, gy, "#D8D0C2", "#A49C90"))
    # Twin Gothic Revival limestone bell towers!
    for side in (-1, 1):
        tx = cx + side * 34.0
        c.rect("mid_landmark", tx - 14, gy - 134, 28, 134, grad=lin_grad(tx - 14, gy - 134, tx + 14, gy, "#DDD6C8", "#A0988C"))
        # Horizontal Gothic cornice moldings & corner pinnacles
        for my in (gy - 134, gy - 98, gy - 66):
            c.rect("mid_landmark", tx - 15.5, my, 31, 3.2, "#EFE8DC")
        for px_f in (tx - 13, tx + 10):
            c.rect("mid_landmark", px_f, gy - 146, 3.0, 12, "#D6CEC0")
            c.poly("mid_landmark", [(px_f - 1, gy - 146), (px_f + 1.5, gy - 154), (px_f + 4, gy - 146)], "#ECE6DC")
        # Pointed Gothic belfry lancet arches
        for ox in (-5.5, 5.5):
            c.rect("mid_landmark", tx + ox - 3.0, gy - 122, 6.0, 18, "#3B4250", rx=2.6)
            c.rect("mid_landmark", tx + ox - 2.6, gy - 88, 5.2, 16, "#3B4250", rx=2.2)
            c.rect("lit_night", tx + ox - 2.0, gy - 120, 4.0, 14, grad=rad_grad(tx + ox, gy - 113, 6, "#FFEAA8", "#E68E34", 0.72, 0.40), rx=1.8)
    # Central pointed-arch triple entrance portals + glowing rose window!
    c.ellipse("mid_landmark", cx, gy - 64, 9.0, 9.0, "#3A4250")
    c.ellipse("lit_night", cx, gy - 64, 7.2, 7.2, grad=rad_grad(cx, gy - 64, 7.5, "#FFF2C0", "#C86842", 0.94, 0.72))
    for px_p, pw_p, ph_p in [(cx - 22, 12, 26), (cx - 8, 16, 34), (cx + 10, 12, 26)]:
        c.rect("mid_landmark", px_p, gy - ph_p, pw_p, ph_p, "#2D2A32", rx=pw_p * 0.45)
        c.rect("lit_night", px_p + 2, gy - ph_p + 4, pw_p - 4, ph_p - 6, grad=rad_grad(px_p + pw_p * 0.5, gy - ph_p * 0.5, pw_p * 0.7, "#FFE8A8", "#D87E34", 0.88, 0.62), rx=pw_p * 0.35)
    c.glow_halo(cx, gy - 104, 42, "#FFE6A8", "#E8923C", 0.32)

    # ===== STAR LANDMARK 2: OLD PORT WHITE CLOCK TOWER on stone pier jetty (x=632!) =====
    kx = 632.0
    c.rect("mid_landmark", kx - 26, gy - 12, 52, 12, "#8C867C")  # stone harbor jetty plinth
    c.rect("mid_landmark", kx - 12, gy - 112, 24, 102, grad=lin_grad(kx - 12, gy - 112, kx + 12, gy - 10, "#FAF6EE", "#C4BEB4"))
    c.rect("mid_landmark", kx - 14, gy - 114, 28, 3.2, "#EAE4DA")
    c.poly("mid_landmark", [(kx - 14, gy - 114), (kx, gy - 142), (kx + 14, gy - 114)], grad=lin_grad(kx - 14, gy - 142, kx + 14, gy - 114, "#5C9892", "#2F5E5C"))
    c.ellipse("mid_landmark", kx, gy - 94, 6.2, 6.2, "#3E4652")
    c.ellipse("mid_landmark", kx, gy - 94, 5.2, 5.2, "#FAF4EC")
    c.ellipse("lit_night", kx, gy - 94, 5.2, 5.2, grad=rad_grad(kx, gy - 94, 5.5, "#FFF8D4", "#F2B658", 0.98, 0.86))
    c.rect("mid_landmark", kx - 0.5, gy - 98, 1.0, 4.4, "#2C2424")
    c.rect("mid_landmark", kx - 0.5, gy - 94.5, 3.8, 1.0, "#2C2424")
    c.rect("lit_night", kx - 0.5, gy - 98, 1.0, 4.4, "#2C2424", a=0.90)
    c.rect("lit_night", kx - 0.5, gy - 94.5, 3.8, 1.0, "#2C2424", a=0.90)
    c.glow_halo(kx, gy - 94, 20, "#FFE6A4", "#E88E38", 0.50)


def _draw_place_jacques_cartier(c: PlaceSceneCanvas) -> None:
    """Historic 18th-century Place Jacques-Cartier greystone facades & bistros."""
    gy = c.ground_y
    blocks = [
        (-4, 126, 128, "#D4CBC0", "#7E2E36", "#465864"),
        (120, 126, 114, "#DFD2BE", "#2F584A", "#4B8682"),
        (718, 124, 116, "#CFC7BA", "#2F584A", "#465864"),
        (840, 124, 130, "#DAC6BA", "#7E2E36", "#4B8682"),
    ]
    for idx, (hx, hw, hh, stone, awning_col, roof_col) in enumerate(blocks):
        hy = gy - hh
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, stone, mix(stone, "#4A4244", 0.28)))
        # Subtle limestone ashlar masonry patches (zero wireframe grid!)
        for r_i in range(11):
            for k_i in range(4):
                c.rect("mid_architecture", hx + 6 + ((r_i * 23 + k_i * 19) % max(10, hw - 22)), hy + 16 + r_i * 9.5, 13, 4.0, mix(stone, "#FAF4EC", 0.20) if (r_i + k_i) % 2 == 0 else mix(stone, "#4E4644", 0.16), a=0.30, rx=0.4)
        # Steep sloped zinc / verdigris-copper Mansard roof w/ gabled dormer windows!
        c.cornice_dentils("mid_architecture", hx - 1, hy - 2, hw + 2, 7.2, "#464246", "#787274", "#221E24")
        c.poly("mid_architecture", [(hx - 2, hy - 2), (hx + 14, hy - 26), (hx + hw - 14, hy - 26), (hx + hw + 2, hy - 2)], grad=lin_grad(hx, hy - 26, hx, hy - 2, mix(roof_col, "#D8E4E4", 0.16), mix(roof_col, "#1E242C", 0.34)))
        for dx_d in (hx + 22, hx + hw - 42):
            c.rect("mid_architecture", dx_d, hy - 20, 20, 18, "#EAE2D4")
            c.poly("mid_architecture", [(dx_d - 3, hy - 20), (dx_d + 10, hy - 29), (dx_d + 23, hy - 20)], "#323A44")
            c.rect("mid_architecture", dx_d + 4, hy - 16, 12, 12, "#424A56")
            c.rect("lit_night", dx_d + 5, hy - 15, 10, 10, grad=rad_grad(dx_d + 10, hy - 10, 8, "#FFF4C4", "#E69238", 0.94, 0.76))
        # Subtle vertical stone corner quoins & geranium flower boxes on upper windows!
        for q_y in range(int(hy + 12), int(gy - 8), 16):
            c.rect("mid_architecture", hx + 1, q_y, 5.5, 7.0, mix(stone, "#FAF4EC", 0.24), a=0.52)
            c.rect("mid_architecture", hx + hw - 6.5, q_y, 5.5, 7.0, mix(stone, "#4E4644", 0.20), a=0.45)
        for wy in (hy + 22, hy + 56):
            for wx in (hx + 18, hx + hw - 44):
                c.rect("mid_architecture", wx - 2, wy - 4, 28, 4.0, "#EAE2D4")
                c.rect("mid_architecture", wx, wy, 24, 24, "#3E4854", rx=0.8)
                c.rect("lit_night", wx + 1, wy + 1, 22, 22, grad=rad_grad(wx + 12, wy + 12, 15, "#FFF4C4", "#E69238", 0.96, 0.78))
                c.rect("mid_architecture", wx + 11.4, wy, 1.2, 24, "#FAF4EC", a=0.72)
                c.rect("lit_night", wx + 11.4, wy, 1.2, 24, "#342824", a=0.76)
                c.rect("lit_night", wx + 1, wy + 11.5, 22, 1.0, "#342824", a=0.70)
                if wy == hy + 22:
                    c.rect("mid_architecture", wx, wy + 22, 24, 4.0, "#5C4030", rx=0.6)
                    for gx_f in (wx + 5, wx + 12, wx + 19):
                        c.ellipse("mid_architecture", gx_f, wy + 21, 2.8, 2.2, "#467048")
                        c.ellipse("mid_architecture", gx_f, wy + 19.2, 1.8, 1.5, "#DF4C46")
        # Ground-floor striped French bistro awning + arched doorway!
        c.scalloped_awning("mid_architecture", hx + 14, gy - 42, hw - 28, 7.6, 7, awning_col, "#FAF4E8")
        dcx = hx + hw * 0.5
        c.rect("mid_architecture", dcx - 12, gy - 34, 24, 34, "#3E2A22", rx=10.0)
        c.rect("lit_night", dcx - 9, gy - 30, 18, 28, grad=rad_grad(dcx, gy - 16, 15, "#FFEEC0", "#D87A34", 0.92, 0.72), rx=7.5)


def _draw_cobblestone_plaza_and_lamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Historic irregular hand-laid Rue Saint-Paul cobblestone plaza (ZERO uniform brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#9E9890", "#66625E"))
    # Grounding contact shadow bands under greystone facades
    c.rect("ground_surface", 0, gy, 248, 7.0, grad=lin_grad(0, gy, 0, gy + 7.0, "#241E24", "#383038", 0.34, 0.0))
    c.rect("ground_surface", 718, gy, 246, 7.0, grad=lin_grad(718, gy, 718, gy + 7.0, "#241E24", "#383038", 0.34, 0.0))
    # Varied hand-laid cobblestone rounded tonal facets (coprime scatter — zero rigid grid!)
    for i in range(155):
        cx_c = (i * 179 + 17) % 944 + 8
        cy_c = gy + 6 + ((i * 37 + 11) % 76)
        w_c = 11.0 + (i % 4) * 3.5
        h_c = 4.6 + (i % 3) * 1.4
        col_c = ["#B4AEA4", "#86807A", "#C2BBB0", "#76726E", "#A49E94"][i % 5]
        c.rect("ground_surface", cx_c, cy_c, w_c, h_c, col_c, rx=1.8, a=0.46)

    # Wrought-iron Old Port promenade railing cleanly opening before Notre-Dame triple portal!
    for rx0, rx1 in [(252, 428), (528, 712)]:
        c.rect("near_street", rx0, gy - 20, rx1 - rx0, 2.8, "#2C282E")
        c.rect("near_street", rx0, gy - 4, rx1 - rx0, 3.6, "#2C282E")
        for rx_r in range(rx0 + 8, rx1 - 2, 14):
            c.rect("near_street", rx_r, gy - 19, 1.8, 16, "#36323A")
    # Granite plaza steps grounding Notre-Dame Basilica doorway
    c.rect("ground_surface", 434, gy - 3, 88, 3.6, "#C4BCB0")
    c.rect("ground_surface", 428, gy, 100, 4.0, "#A8A094")

    # Twin-globe European heritage streetlamps
    for lx in (268, 412, 548, 692):
        c.rect("near_street", lx - 2.0, gy - 68, 4.0, 70, "#2A282E")
        c.rect("near_street", lx - 10, gy - 62, 20, 2.2, "#2A282E")
        for ox in (-9, 9):
            c.ellipse("near_street", lx + ox, gy - 65, 4.6, 5.2, "#FAF4DE")
            c.glow_halo(lx + ox, gy - 65, 18, "#FFE8A8", "#E89638", 0.56)
            c.ellipse("lit_night", lx + ox, gy - 65, 4.2, 4.8, "#FFF8DC", a=0.98)
        c.ellipse("lit_night", lx, gy + 16, 46, 10, grad=rad_grad(lx, gy + 16, 46, "#FFDC94", "#E88E38", 0.24, 0.0))

    # Charming outdoor café bistro parasol & chairs on left corner!
    px_u = 286.0
    c.rect("near_street", px_u - 1.0, gy - 44, 2.0, 44, "#4A3A32")
    c.path("near_street", f"M{_r(px_u - 22)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 52)},{_r(px_u + 22)},{_r(gy - 38)}Z", fill="#7E2E36")
    c.path("near_street", f"M{_r(px_u - 8)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 50)},{_r(px_u + 8)},{_r(gy - 38)}Z", fill="#FAF4E8")
    c.rect("near_street", px_u - 12, gy - 16, 24, 2.8, "#FAF4E8", rx=0.8)
    c.rect("near_street", px_u - 1.0, gy - 14, 2.0, 14, "#3A3230")
    for cx_b, sgn in [(px_u - 18, -1), (px_u + 18, 1)]:
        c.rect("near_street", cx_b - 4, gy - 10, 8, 1.8, "#3A3230")
        c.rect("near_street", cx_b + sgn * 3.5, gy - 20, 1.4, 20, "#3A3230")
        c.rect("near_street", cx_b - sgn * 3.5, gy - 10, 1.4, 10, "#3A3230")


def build_old_port() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/montreal/old_port",
        name="Old Montreal",
        subtitle="Vieux-Montréal · Notre-Dame Basilica, Clock Tower, Grande Roue & Cobblestone Quays",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_river(c)
    _draw_notre_dame_and_clock_tower(c)
    _draw_place_jacques_cartier(c)
    _draw_cobblestone_plaza_and_lamps(c)
    return c.to_scene_dict()
