"""#144 Portugal · Lisbon · Baixa — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Elevador de Santa Justa & Pombaline Grid (shard-04):
  - Luminous Atlantic peach-gold & slate-indigo evening sky, cumulus & 34 stars
  - Hero landmark: Towering neo-Gothic wrought-iron ELEVADOR DE SANTA JUSTA
    lift tower in dark weathered charcoal-bronze with pointed lancet arches,
    lacy filigree struts, twin wooden cabin shafts, octagonal viewing terrace
    & skywalk footbridge connecting to Carmo Convent hill!
  - Symmetrical 18th-century Pombaline pastel-ochre, sage & dusty-rose
    townhouses along Rua do Carmo with stone mansards, dormers & café awnings
  - Classic vintage Portuguese chestnut-roaster cart (*castanhas assadas*)
    with glowing brazier & gentle smoke wisps + undulating Calçada Portuguesa
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E2F60", "#F8AC78", 0.0, 0.96))
    c.rect("sky_haze", 0, 48, PLACE_VB_W, 148, grad=lin_grad(0, 48, 0, 196, "#CE786E", "#FFE8B8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 270, 110, grad=rad_grad(480, 128, 270, "#FFF6DE", "#E48A5A", 0.50, 0.0))
    c.cirrus_streak(180, 22, 188, 3.0, "#FFE8CC", 0.28)
    c.cirrus_streak(736, 18, 186, 3.0, "#F6C2CE", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#685886", "#D4868E", "#FFE4B6", a=0.40, seed=59)
    c.cumulus_bank(678, 38, 166, 14, "#5C4E7E", "#C67E86", "#FCDAB0", a=0.40, seed=77)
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

    # Distant Carmo Convent Gothic open-sky buttress & arches supporting left skywalk!
    c.rect("far_horizon", 310, 62, 28, 170, "#B8A996", a=0.88)
    c.rect("far_horizon", 308, 56, 32, 6.5, "#DCD0BE", a=0.92)
    for ax_c in (315,):
        c.path("far_horizon", f"M{ax_c},108L{ax_c},82Q{ax_c + 9},{72},{ax_c + 18},{82}L{ax_c + 18},108Z", "#F8AC78", a=0.45)
    # Soft atmospheric distant Rossio / Baixa rooftops & church dome filling rear gap!
    c.path("far_horizon", "M336,232L336,158L416,158L416,144L478,144L478,162L552,162L552,148L624,148L624,160L656,160L656,232Z", "#B29A94", a=0.68)
    # Distant teal-copper Rossio dome & belltower peaking softly on right side
    c.path("far_horizon", "M568,148Q570,126,590,122Q610,126,612,148Z", "#6E8E88", a=0.78)
    c.rect("far_horizon", 587, 114, 6.0, 9.0, "#EFE6D8", a=0.78)
    for rx_w, ry_w in [(352, 174), (376, 174), (398, 174), (566, 172), (590, 172), (612, 172), (634, 174)]:
        c.rect("far_horizon", rx_w, ry_w, 8.0, 11.0, "#463838", a=0.45)
        if rx_w % 2 == 0:
            c.rect("lit_night", rx_w + 1.0, ry_w + 1.0, 6.0, 9.0, "#FFE29C", a=0.65)
    # Subtle rear terracotta roof rims on distant Baixa blocks
    for rbx, rbw, rby in [(336, 80, 158), (416, 62, 144), (552, 72, 148)]:
        c.rect("far_horizon", rbx, rby - 3.5, rbw, 4.0, "#A85E48", a=0.62)


def _draw_santa_justa_and_baixa(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    cx = 480.0
    # HERO LANDMARK: NEO-GOTHIC WROUGHT-IRON ELEVADOR DE SANTA JUSTA (cx=480!)
    # Elevated iron skywalk bridge connecting left Carmo Convent ridge to tower crown!
    c.rect("mid_landmark", 320, 68, 128, 7.2, "#32363C")
    for xi in range(326, 444, 10):
        c.rect("mid_landmark", xi, 62, 1.8, 12, "#2A2E34")
    c.rect("mid_landmark", 320, 62, 128, 1.8, "#3C4048")
    # Towering dark-bronze neo-Gothic wrought-iron lift frame
    tx, tw = cx - 44, 88.0
    c.rect("mid_landmark", tx, 56, tw, gy - 56, "#2E3238")
    # Twin glowing inner mahogany elevator shafts!
    for sh_x in (tx + 12, tx + 48):
        c.rect("mid_landmark", sh_x, 76, 28, gy - 84, "#3A2C26")
        c.rect("lit_night", sh_x + 4, 84, 20, gy - 102, "#FFD888", a=0.36)
    # Iconic elevated glowing timber lift cab poised halfway up left shaft!
    c.rect("mid_landmark", tx + 13, 124, 26, 26, "#6E4226", rx=2.0)
    c.rect("lit_night", tx + 16, 127, 20, 14, "#FFE6A4", a=0.92)
    c.glow_halo(tx + 26, 134, 16, "#FFE498", "#E89242", 0.36)
    # Tiered lacy Gothic lancet arch bands, diagonal lattice X-bracing & filigree rosettes!
    for tier_y in (76, 114, 152, 190):
        c.rect("mid_landmark", tx - 3, tier_y - 3, tw + 6, 4.5, "#3E424A")
        for lx_g in (tx + 6, tx + 42, tx + 78):
            c.rect("mid_landmark", lx_g - 2.0, tier_y, 4.0, 38, "#22262C")
            c.rect("mid_landmark", lx_g - 1.0, tier_y + 2, 2.0, 34, "#4C5058", a=0.52)
        for ax_g in (tx + 12, tx + 48):
            c.path("mid_landmark", f"M{ax_g},{tier_y + 18}Q{ax_g + 14},{tier_y + 2},{ax_g + 28},{tier_y + 18}L{ax_g + 28},{tier_y + 12}Q{ax_g + 14},{tier_y - 2},{ax_g},{tier_y + 12}Z", "#42464E")
            c.ellipse("mid_landmark", ax_g + 14, tier_y + 24, 4.0, 4.0, "#4E525C", a=0.65)
            c.ellipse("mid_landmark", ax_g + 14, tier_y + 24, 2.0, 2.0, "#24262C")
            c.poly("mid_landmark", [(ax_g, tier_y + 36), (ax_g + 28, tier_y + 16), (ax_g + 28, tier_y + 18.2), (ax_g, tier_y + 38.2)], "#383C44", a=0.68)
            c.poly("mid_landmark", [(ax_g, tier_y + 16), (ax_g + 28, tier_y + 36), (ax_g + 28, tier_y + 38.2), (ax_g, tier_y + 18.2)], "#383C44", a=0.68)
    # Flaring octagonal crown observation deck & lacy cresting!
    c.poly("mid_landmark", [(tx - 6, 56), (tx - 12, 46), (tx + tw + 12, 46), (tx + tw + 6, 56)], "#3A3E46")
    c.rect("mid_landmark", tx - 12, 38, tw + 24, 9.0, "#2A2E34")
    for fi in range(11):
        px_f = tx - 10 + fi * 10.6
        c.rect("mid_landmark", px_f, 31, 2.2, 7.5, "#42464E")
        c.ellipse("mid_landmark", px_f + 1.1, 30, 2.0, 2.0, "#42464E")
    # Warm fairy-like observation deck lanterns glowing atop Santa Justa
    for ltx in (tx - 4, cx, tx + tw + 4):
        c.ellipse("lit_night", ltx, 41, 2.4, 2.4, "#FFF2C0")
        c.glow_halo(ltx, 41, 11, "#FFE6A2", "#E89242", 0.34)

    # Flanking symmetrical Pombaline pastel-ochre, sage & dusty-rose facades!
    for bx, bw, btop, hi, lo, awc in [
        (6, 152, 68, "#E6BE6C", "#B48E44", "#8A2E34"),
        (160, 152, 74, "#A6BEAE", "#789282", "#1E4B78"),
        (648, 152, 74, "#DC928A", "#A8625C", "#28564A"),
        (802, 152, 68, "#D4AE74", "#A07E4E", "#8A2E34"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, hi, lo))
        # Mansard slate roof & dormer windows
        c.poly("mid_architecture", [(bx - 2, btop), (bx + 14, btop - 18), (bx + bw - 14, btop - 18), (bx + bw + 2, btop)], "#384652")
        for dm_x in (bx + 34, bx + 98):
            c.rect("mid_architecture", dm_x, btop - 14, 18, 14, "#FAF6EE")
            c.rect("mid_architecture", dm_x + 3, btop - 11, 12, 9, "#24303C")
            c.rect("lit_night", dm_x + 4, btop - 10, 10, 7.2, "#FFE29C", a=0.78)
        for fi in range(32):
            c.rect("mid_architecture", bx + 6 + ((fi * 23) % 136), btop + 8 + ((fi * 17) % 92), 4.2, 1.4, "#FFF6EC" if fi % 2 else "#5A3828", a=0.26)
        for wy in (btop + 14, btop + 52):
            if wy + 30 > gy - 68:
                continue
            for wx in (bx + 20, bx + 64, bx + 108):
                c.rect("mid_architecture", wx - 1.6, wy - 1.6, 23.2, 27.2, "#FAF6EE")
                c.rect("mid_architecture", wx, wy, 20, 24, "#24303C")
                c.rect("lit_night", wx + 1.0, wy + 1.0, 18, 22, "#FFE29C", a=0.80)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + 9.4, wy, 1.2, 24, "#FAF6EE")
                    c.rect(ln, wx, wy + 11.4, 20, 1.2, "#FAF6EE")
                c.rect("mid_architecture", wx - 3.6, wy + 22.4, 27.2, 2.0, "#24282E")
                for pk in range(5):
                    c.rect("mid_architecture", wx - 2.5 + pk * 6.0, wy + 17.5, 1.1, 5.2, "#24282E")
                c.ellipse("mid_architecture", wx + 4, wy + 21.6, 2.4, 1.9, "#C83E46")
                c.ellipse("mid_architecture", wx + 15, wy + 21.6, 2.4, 1.9, "#467648")
        c.scalloped_awning("mid_architecture", bx + 4, gy - 62, bw - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
        c.rect("mid_architecture", bx + 8, gy - 49, bw - 16, 49, "#2C2220")
        c.rect("lit_night", bx + 14, gy - 42, bw - 28, 32, "#FFD888", a=0.82)

    # Classic vintage Portuguese chestnut-roaster cart (castanhas assadas!) with smoke wisps!
    cx_c = 588.0
    c.ellipse("near_street", cx_c - 10, gy - 8, 7.2, 7.2, "#282422")
    c.rect("near_street", cx_c - 16, gy - 26, 28, 14, "#A45434", rx=1.8)
    c.rect("near_street", cx_c - 17, gy - 28, 30, 3.0, "#383432")
    c.ellipse("lit_night", cx_c - 2, gy - 24, 5.2, 2.2, "#FF8A3C", a=0.88)
    c.glow_halo(cx_c - 2, gy - 24, 12, "#FFA852", "#D84E24", 0.34)
    c.rect("near_street", cx_c + 8, gy - 42, 3.6, 16, "#383432")
    for si, (dx, dy, r) in enumerate([(10, -48, 4.6), (14, -55, 6.0), (20, -63, 7.2)]):
        c.ellipse("sky_haze", cx_c + dx, gy + dy, r, r * 0.65, "#F2EAE2", a=0.26 - si * 0.06)

    # Sidewalk espresso kiosks, olive planters & vintage Lisbon streetlamps
    # Ground the right terracotta/amber streetlamp cleanly & add tiny sidewalk awning bistro bench
    c.rect("near_street", 540, gy - 10, 32, 2.4, "#7A4C2E")
    c.rect("near_street", 540, gy - 17, 32, 2.6, "#7A4C2E")
    c.rect("near_street", 542, gy - 17, 2.0, 17, "#2C2E32")
    c.rect("near_street", 568, gy - 17, 2.0, 17, "#2C2E32")
    for bx_t in (84, 236, 724, 876):
        c.rect("near_street", bx_t - 11, gy - 16, 22, 2.4, "#FAF6EE")
        c.rect("near_street", bx_t - 1.2, gy - 14, 2.4, 14, "#2B2B30")
        c.rect("near_street", bx_t - 7.5, gy - 1.8, 15, 2.0, "#2B2B30")
        c.ellipse("lit_night", bx_t + 5, gy - 19, 1.5, 2.0, "#FFE69C")
        c.glow_halo(bx_t + 5, gy - 19, 8, "#FFE296", "#E89242", 0.28)
    for ptx in (330, 412, 548, 668):
        c.rect("near_street", ptx - 6.0, gy - 14, 12, 14, "#B85C3A", rx=2.0)
        c.rect("near_street", ptx - 7.2, gy - 16.5, 14.4, 3.0, "#CE704A", rx=1.0)
        c.ellipse("near_street", ptx - 2.2, gy - 20, 4.8, 4.0, "#3E6242")
        c.ellipse("near_street", ptx + 2.4, gy - 22, 4.4, 4.4, "#5C8454")
    for lx_l in (368, 632):
        c.rect("near_street", lx_l - 2.0, gy - 68, 4.0, 68, "#243038")
        c.ellipse("near_street", lx_l, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_l, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_l, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_l - 5, gy - 68), (lx_l + 5, gy - 68), (lx_l + 28, gy + 24), (lx_l - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Smooth undulating Calçada Portuguesa mar largo wave mosaic plaza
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
    for i in range(880):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.8, 1.2, "#FFFFFF" if i % 2 else "#22242A", a=0.22)


def build_baixa() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "pt/lisbon/baixa",
        "Baixa",
        "Elevador de Santa Justa · Carmo Convent · Pombaline Grid · Castanhas",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky(c)
    _draw_santa_justa_and_baixa(c)
    return c.to_scene_dict()
