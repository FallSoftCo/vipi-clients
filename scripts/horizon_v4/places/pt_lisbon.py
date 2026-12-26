"""#142 Portugal · Lisbon — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Praça do Comércio, Arco da Rua Augusta & Tagus (shard-04):
  - Luminous Atlantic golden-peach & cobalt sunset sky, cirrus, cumulus & stars
  - Far south bank silhouette with soaring crimson Ponte 25 de Abril suspension
    bridge & distant Cristo Rei monument on Almada bluff
  - Hero landmarks: Monumental white-limestone ARCO DA RUA AUGUSTA triumphal
    arch with carved columns, backlit clock dial & crown statue, flanked by
    iconic saffron-yellow Pombaline PRAÇA DO COMÉRCIO colonnade arcades!
  - Shimmering Tagus River (*Tejo*) with Cais das Colunas twin marble piers,
    orange-and-white Cacilheiro ferry & graceful sailboats
  - Flanking pastel-rose & ochre Lisbon facades with cobalt azulejo bands,
    wrought-iron balconies & iconic black-and-white Calçada Portuguesa waves
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_tagus(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E3264", "#F8AC76", 0.0, 0.96))
    c.rect("sky_haze", 0, 48, PLACE_VB_W, 148, grad=lin_grad(0, 48, 0, 196, "#D67A6E", "#FFE8B8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 272, 110, grad=rad_grad(480, 128, 272, "#FFF6DE", "#E68A58", 0.52, 0.0))
    c.cirrus_streak(180, 22, 188, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(736, 18, 186, 3.0, "#F6C2CE", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#6E5A88", "#D68A8E", "#FFE4B6", a=0.40, seed=53)
    c.cumulus_bank(678, 38, 166, 14, "#605080", "#C87E86", "#FCDAB0", a=0.40, seed=71)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(34):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.82 if i % 2 else 0.46)

    # Distant Almada south-bank ridge + Cristo Rei silhouette
    c.path("far_horizon", "M0,188Q180,156,360,164Q560,150,760,166Q880,158,960,174L960,188Z", "#78728E", a=0.72)
    # Cristo Rei pedestal & open-arms silhouette on distant bluff
    cx_r = 716.0
    c.poly("far_horizon", [(cx_r - 4.0, 166), (cx_r - 2.0, 144), (cx_r + 2.0, 144), (cx_r + 4.0, 166)], "#68627C")
    c.rect("far_horizon", cx_r - 1.2, 136, 2.4, 8.2, "#68627C")
    c.rect("far_horizon", cx_r - 5.2, 137.5, 10.4, 1.8, "#68627C")

    # Iconic distant crimson PONTE 25 DE ABRIL suspension bridge spanning right-left horizon!
    c.rect("far_horizon", 220, 152, 520, 2.4, "#B8443A", a=0.74)
    for tx_b in (312, 648):
        c.rect("far_horizon", tx_b - 2.2, 102, 4.4, 68, "#A83A32", a=0.80)
        c.rect("far_horizon", tx_b - 5.2, 102, 10.4, 2.0, "#A83A32", a=0.80)
        c.rect("far_horizon", tx_b - 4.2, 120, 8.4, 1.6, "#A83A32", a=0.80)
        c.ellipse("lit_night", tx_b, 100.5, 1.5, 1.5, "#FF7A6A", a=0.85)
    c.path("far_horizon", "M220,148Q266,138,312,103Q480,158,648,103Q694,138,740,148L740,150Q694,140,648,105.5Q480,160.5,312,105.5Q266,140,220,150Z", "#B8443A", a=0.58)
    for sx_v in range(236, 728, 22):
        # Vertical suspender cables dropping from parabolic main suspension cable to bridge deck
        if sx_v < 312:
            t = (312 - sx_v) / 92.0
            yc = 104 + t * t * 44
        elif sx_v > 648:
            t = (sx_v - 648) / 92.0
            yc = 104 + t * t * 44
        else:
            t = (sx_v - 480) / 168.0
            yc = 132 - t * t * 28
        c.rect("far_horizon", sx_v, yc, 0.9, max(2.0, 152 - yc), "#B8443A", a=0.42)

    # Shimmering Atlantic Tagus River (Rio Tejo)
    c.rect("mid_water", 0, 180, PLACE_VB_W, 52, grad=lin_grad(0, 180, 0, 232, "#245C78", "#123244"))
    for gi in range(118):
        gx_w = 18 + ((gi * 53 + (gi // 7) * 19) % 924)
        gy_w = 184 + ((gi * 7) % 44)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#E4F2F6" if gi % 2 else "#FFE2A2", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFD47E", a=0.30)


def _draw_praca_do_comercio_and_arch(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    cx = 480.0
    # Iconic saffron-yellow Pombaline PRAÇA DO COMÉRCIO arcade wings flanking the grand arch!
    for wing_x, wing_w in [(206, 212), (542, 212)]:
        c.rect("mid_landmark", wing_x, 126, wing_w, 60, grad=lin_grad(wing_x, 126, wing_x + wing_w, 126, "#EAB84E", "#C89032"))
        c.rect("mid_landmark", wing_x - 2, 122, wing_w + 4, 5.0, "#FAF6EE")
        c.rect("mid_landmark", wing_x - 2, 118, wing_w + 4, 4.2, "#B8563A")
        for bi in range(44):
            c.rect("mid_landmark", wing_x + 6 + ((bi * 29) % (wing_w - 14)), 132 + ((bi * 11) % 24), 5.6, 1.8, "#FCE49C" if bi % 2 else "#9A6C22", a=0.38)
        # Upper Pombaline uniform rectangular windows with sage shutters
        for wi in range(6):
            wx = wing_x + 14 + wi * 32.0
            c.rect("mid_landmark", wx, 134, 15, 18, "#283642")
            c.rect("mid_landmark", wx - 1.5, 132.5, 18, 2.2, "#FAF6EE")
            if (wi + int(wing_x)) % 3 != 0:
                c.rect("lit_night", wx + 1.0, 135, 13, 16, "#FFE29C", a=0.80)
            c.rect("mid_landmark", wx + 7.0, 134, 1.0, 18, "#FAF6EE")
        # Ground-floor white-trimmed vaulted colonnade arcades!
        for ai in range(6):
            ax = wing_x + 10 + ai * 33.0
            c.path("mid_landmark", f"M{ax},186L{ax},166Q{ax + 12},{156},{ax + 24},{166}L{ax + 24},186Z", "#2E2622")
            c.rect("lit_night", ax + 3, 166, 18, 19, "#FFD888", a=0.74)
            c.rect("mid_landmark", ax - 3.5, 164, 4.2, 22, "#FAF6EE")

    # HERO LANDMARK: Monumental white-limestone ARCO DA RUA AUGUSTA triumphal arch!
    ax0, aw = cx - 64, 128.0
    c.rect("mid_landmark", ax0, 88, aw, 98, grad=lin_grad(ax0, 88, ax0 + aw, 88, "#FAF6EE", "#D8CFC0"))
    # Deep central vaulted passage opening straight to Rua Augusta glow
    c.path("mid_landmark", f"M{cx - 26},186L{cx - 26},134Q{cx},104,{cx + 26},134L{cx + 26},186Z", "#2A2422")
    c.rect("lit_night", cx - 22, 136, 44, 48, "#FFD888", a=0.72)
    # 6 engaged Corinthian limestone pilasters flanking the grand arch
    for px_a in (ax0 + 6, ax0 + 22, ax0 + 36, ax0 + aw - 44, ax0 + aw - 30, ax0 + aw - 14):
        c.rect("mid_landmark", px_a, 98, 7.6, 88, "#F2ECE0")
        c.rect("mid_landmark", px_a - 1.4, 96, 10.4, 4.0, "#EFE6D6")
    # Entablature cornice, carved clock dial & rooftop triumphant crown statue!
    c.rect("mid_landmark", ax0 - 5, 84, aw + 10, 7.0, "#FAF6EE")
    c.rect("mid_landmark", ax0 + 18, 66, aw - 36, 19, "#EFE8DC")
    c.ellipse("mid_landmark", cx, 75, 7.2, 7.2, "#2A323A")
    c.ellipse("mid_landmark", cx, 75, 5.8, 5.8, "#FAF6EE")
    c.ellipse("lit_night", cx, 75, 5.4, 5.4, "#FFF2C0", a=0.88)
    for ln in ("mid_landmark", "lit_night"):
        c.rect(ln, cx - 0.6, 70.5, 1.2, 4.8, "#2A2622")
        c.rect(ln, cx - 0.6, 74.4, 3.8, 1.2, "#2A2622")
    # Rooftop crest statue & flanking sculptural spires
    c.ellipse("mid_landmark", cx, 55, 6.2, 8.6, "#E2D8C8")
    c.rect("mid_landmark", cx - 1.6, 42, 3.2, 9.0, "#E2D8C8")
    c.rect("mid_landmark", cx - 32, 58, 5.0, 9.0, "#E2D8C8")
    c.rect("mid_landmark", cx + 27, 58, 5.0, 9.0, "#E2D8C8")

    # Flanking Lisbon pastel-rose & ochre merchant townhouses with cobalt azulejo bands!
    for bx, bw, btop, hi, lo, awc in [
        (6, 192, 76, "#DA8E88", "#A8605C", "#1E4B78"),
        (762, 192, 78, "#D49E66", "#9E6E40", "#8A2E34"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, hi, lo))
        for ti in range(int(bw // 12)):
            c.ellipse("mid_architecture", bx + 6 + ti * 12, btop - 4.5, 6.2, 3.6, "#B8563A" if ti % 2 else "#96402C")
        # Decorative cobalt-and-white Portuguese azulejo tile dado band + weathered plaster flecks
        for az in range(int(bw // 10)):
            c.rect("mid_architecture", bx + 2 + az * 10, btop + 48, 8.2, 6.0, "#245494" if az % 2 == 0 else "#F6F4EE", a=0.72)
        for fi in range(44):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 178), btop + 10 + ((fi * 17) % 120), 4.6, 1.4, "#FFF6EC" if fi % 2 else "#643832", a=0.26)
        # Black wrought-iron Juliet balconies with crimson geranium pots
        for wy in (btop + 14, btop + 58):
            for wx in (bx + 22, bx + 84, bx + 146):
                c.rect("mid_architecture", wx - 1.8, wy - 1.8, 25.6, 29.6, "#FAF6EE")
                c.rect("mid_architecture", wx, wy, 22, 26, "#24303C")
                c.rect("lit_night", wx + 1.0, wy + 1.0, 20, 24, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 10.4, wy, 1.2, 26, "#FAF6EE")
                    c.rect(ln, wx, wy + 12.4, 22, 1.2, "#FAF6EE")
                c.rect("mid_architecture", wx - 3.5, wy + 24, 29, 2.0, "#24282E")
                c.ellipse("mid_architecture", wx + 4, wy + 22.8, 2.8, 2.2, "#C83E46")
                c.ellipse("mid_architecture", wx + 17, wy + 22.8, 2.8, 2.2, "#467648")
        c.scalloped_awning("mid_architecture", bx + 4, gy - 62, bw - 8, 13, 9, awc, "#FAF4EA", "#1E1416")
        c.rect("mid_architecture", bx + 10, gy - 49, bw - 20, 49, "#2C2420")
        c.rect("lit_night", bx + 16, gy - 42, bw - 32, 32, "#FFD888", a=0.82)

    # Cais das Colunas twin marble piers & orange-and-white Cacilheiro Tagus ferry
    fx_c = 588.0
    c.poly("near_street", [(204, 186), (756, 186), (756, 210), (204, 210)], "#1E526E", a=0.88)
    for gi in range(36):
        c.rect("near_street", 214 + ((gi * 49) % 532), 189 + ((gi * 5) % 16), 14 + (gi % 3) * 5, 1.2, "#D8E8EE" if gi % 2 else "#FFE09E", a=0.34)
    c.poly("near_street", [(fx_c - 34, 198), (fx_c + 38, 198), (fx_c + 32, 206), (fx_c - 28, 206)], "#E67234")
    c.rect("near_street", fx_c - 26, 188, 52, 10.5, "#FAF6EE", rx=1.8)
    c.rect("near_street", fx_c - 22, 191, 44, 4.4, "#263442")
    c.rect("lit_night", fx_c - 21, 191.6, 42, 3.2, "#FFE49C", a=0.88)
    for col_x in (398, 562):
        c.rect("near_street", col_x - 5.5, gy - 46, 11, 24, "#ECE4D4")
        c.rect("near_street", col_x - 7.5, gy - 49, 15, 3.4, "#FAF6EE")
    # Graceful white Atlantic sailboats & equestrian Dom José I plinth on plaza
    for sb_x in (272, 344):
        c.poly("near_street", [(sb_x - 14, 200), (sb_x + 14, 200), (sb_x + 10, 204.5), (sb_x - 10, 204.5)], "#FAF6EE")
        c.poly("near_street", [(sb_x - 1, 199), (sb_x - 1, 178), (sb_x + 11, 199)], "#FFFBF2")
        c.poly("near_street", [(sb_x - 2.5, 199), (sb_x - 2.5, 184), (sb_x - 10, 199)], "#F2ECE0")
    # Waterfront limestone balustrade with balusters + terracotta planters + Lisbon river lamps
    c.rect("near_street", 204, gy - 22, 552, 22, "#DCD4C4")
    for bl in range(44):
        c.rect("near_street", 210 + bl * 12.4, gy - 20, 7.6, 17, "#C8BEB0", a=0.52)
    c.rect("near_street", 202, gy - 25, 556, 3.6, "#FAF6EE")
    # Iconic bronze Dom José I pedestal silhouette at center of Praça do Comércio
    c.rect("near_street", 468, gy - 44, 24, 20, "#E4DAC6")
    c.rect("near_street", 465, gy - 46.5, 30, 3.2, "#FAF6EE")
    c.ellipse("near_street", 480, gy - 52, 6.2, 4.4, "#2B4A42")
    c.ellipse("near_street", 480, gy - 58, 2.8, 3.6, "#2B4A42")
    for lx_l in (268, 368, 592, 692):
        c.rect("near_street", lx_l - 2.0, gy - 68, 4.0, 44, "#243038")
        c.ellipse("near_street", lx_l, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_l, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_l, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_l - 5, gy - 68), (lx_l + 5, gy - 68), (lx_l + 30, gy + 26), (lx_l - 30, gy + 26)], "#FFE6A2", a=0.14)

    # Iconic smooth undulating Calçada Portuguesa mar largo wave mosaic plaza!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#EAE4D8", "#C8C0B2"))
    for wi_m in range(7):
        wy_m = gy + 6 + wi_m * 12.5
        amp = 3.2 + wi_m * 0.45
        d_wave = f"M0,{_r(wy_m)}"
        for seg in range(16):
            sx0 = seg * 60.0
            d_wave += f"Q{_r(sx0 + 15)},{_r(wy_m - amp)},{_r(sx0 + 30)},{_r(wy_m)}Q{_r(sx0 + 45)},{_r(wy_m + amp)},{_r(sx0 + 60)},{_r(wy_m)}"
        for seg in range(15, -1, -1):
            sx0 = seg * 60.0
            d_wave += f"Q{_r(sx0 + 45)},{_r(wy_m + amp + 4.4)},{_r(sx0 + 30)},{_r(wy_m + 4.4)}Q{_r(sx0 + 15)},{_r(wy_m - amp + 4.4)},{_r(sx0)},{_r(wy_m + 4.4)}"
        d_wave += "Z"
        c.path("ground_surface", d_wave, "#34363C", a=0.78)
    for i in range(780):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.8, 1.2, "#FFFFFF" if i % 2 else "#22242A", a=0.22)


def build_lisbon() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "pt/lisbon",
        "Lisbon",
        "Praça do Comércio · Arco da Rua Augusta · Ponte 25 de Abril · Calçada",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_tagus(c)
    _draw_praca_do_comercio_and_arch(c)
    return c.to_scene_dict()
