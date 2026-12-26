"""#150 Turkey · Istanbul · Sultanahmet — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Hagia Sophia & Blue Mosque Plaza (shard-04):
  - Molten Anatolian sunset sky (deep indigo -> rose-coral -> honey gold),
    soaring Bosphorus seabirds, cumulus banks, crescent moon & 36 stars
  - Iconic twin silhouettes flanking Sultanahmet Park:
      • Left: Warm TERRACOTTA-ROSE HAGIA SOPHIA monumental dome, buttresses,
        arched drum windows & twin sandstone minarets
      • Right: Cascading cool SLATE-BLUE mosque domes (Sultan Ahmed / Blue
        Mosque) with 6 slender needle pencil minarets & golden alem finials!
  - Foreground: Mirror-calm octagonal marble Sultanahmet reflecting pool
    with sparkling fountain jet, sentinel Mediterranean cypresses, blooming
    Ottoman crimson-and-gold tulip beds & glowing brass mosaic streetlamps
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _minaret(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float = 5.4, cone: str = "#4A5A6A") -> None:
    top_y = base_y - h
    c.rect(layer, x - w * 0.5, top_y, w, h, grad=lin_grad(x - w * 0.5, top_y, x + w * 0.5, top_y, "#F6EFE2", "#C4B49C"))
    for frac in (0.28, 0.54):
        c.rect(layer, x - w * 0.85, top_y + h * frac, w * 1.7, 3.2, "#EAE0CE")
        c.ellipse("lit_night", x, top_y + h * frac + 1.6, w * 0.82, 1.3, "#FFE49C", a=0.72)
    c.poly(layer, [(x - w * 0.55, top_y), (x, top_y - 20), (x + w * 0.55, top_y)], cone)
    c.rect(layer, x - 0.65, top_y - 26, 1.3, 6.0, "#E8C252")
    c.ellipse(layer, x, top_y - 27.2, 1.6, 1.6, "#E8C252")


def _draw_sky(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E224A", "#F69862", 0.0, 0.96))
    c.rect("sky_haze", 0, 46, PLACE_VB_W, 150, grad=lin_grad(0, 46, 0, 196, "#B64E58", "#FFE4AC", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 126, 290, 114, grad=rad_grad(480, 126, 290, "#FFF2CE", "#DE6C48", 0.54, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE2BA", 0.30)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B4C0", 0.28)
    c.cumulus_bank(304, 42, 152, 13, "#6A486E", "#CE7276", "#FFE0A8", a=0.40, seed=63)
    c.cumulus_bank(678, 38, 166, 14, "#5A3E66", "#C06670", "#FCD4A0", a=0.40, seed=81)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(36):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Distant misty Sea of Marmara hills & Sultanahmet park canopy depth behind plaza
    c.path("far_horizon", "M0,204Q180,188,360,196Q480,184,600,196Q780,188,960,204L960,234L0,234Z", "#7D626E", a=0.45)
    c.path("far_horizon", "M320,214Q400,198,480,204Q560,196,640,214L640,234L320,234Z", "#3B4A4A", a=0.62)
    for px_h, py_h, rx_h, ry_h in [
        (446, 208, 16, 12), (464, 204, 14, 14), (496, 205, 15, 13), (514, 209, 16, 11),
    ]:
        c.ellipse("far_horizon", px_h, py_h, rx_h, ry_h, "#2E463A", a=0.72)
        c.ellipse("far_horizon", px_h - 3, py_h - 3, rx_h * 0.65, ry_h * 0.55, "#4E6A4E", a=0.42)


def _draw_twin_mosques_and_plaza(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO 1 (LEFT): Warm terracotta-rose HAGIA SOPHIA (cx=226)!
    hx = 226.0
    c.rect("mid_landmark", hx - 92, 142, 184, gy - 142, grad=lin_grad(hx - 92, 142, hx + 92, 142, "#DC9276", "#AE6852"))
    # Iconic horizontal striped Byzantine terracotta/cream masonry banding!
    for hy_b in range(150, 224, 14):
        c.rect("mid_landmark", hx - 92, hy_b, 184, 3.6, "#F0DEC4", a=0.45)
    # Massive slanted Hagia Sophia buttress piers!
    for bx_p in (hx - 82, hx - 54, hx + 36, hx + 64):
        c.poly("mid_landmark", [(bx_p, 142), (bx_p + 18, 142), (bx_p + 20, gy), (bx_p - 2, gy)], "#CE8066")
    # Sweeping semi-domes flanking monumental central dome
    for sdx in (hx - 48, hx + 48):
        c.path("mid_landmark", f"M{sdx - 32},142Q{sdx},{106},{sdx + 32},142Z", "#76828E")
    # Central ribbed drum & monumental flattened Byzantine dome!
    c.rect("mid_landmark", hx - 46, 124, 92, 20, "#E4B294")
    for dwi in range(9):
        c.rect("mid_landmark", hx - 40 + dwi * 9.5, 128, 4.6, 8.6, "#2E3038", rx=1.8)
        c.rect("lit_night", hx - 39.2 + dwi * 9.5, 128.8, 3.0, 7.0, "#FFE29C", a=0.80)
    c.path("mid_landmark", f"M{hx - 46},124Q{hx - 44},{84},{hx},{80}Q{hx + 44},{84},{hx + 46},124Z", grad=lin_grad(hx - 46, 80, hx + 46, 124, "#7C8C98", "#4D5C68"))
    c.rect("mid_landmark", hx - 1.0, 68, 2.0, 12, "#E8C252")
    c.ellipse("mid_landmark", hx, 66.2, 2.6, 2.6, "#E8C252")
    # Twin red-sandstone & cream Hagia Sophia minarets
    _minaret(c, "mid_landmark", hx - 104, gy, 142, 6.6, "#4A5A6A")
    _minaret(c, "mid_landmark", hx + 104, gy, 142, 6.6, "#4A5A6A")
    # Ground-floor warm glowing arched narthex openings
    for ax_h in range(int(hx - 64), int(hx + 68), 32):
        c.path("mid_landmark", f"M{ax_h - 10},{gy}L{ax_h - 10},{gy - 22}Q{ax_h},{gy - 32},{ax_h + 10},{gy - 22}L{ax_h + 10},{gy}Z", "#2E2220")
        c.rect("lit_night", ax_h - 7, gy - 22, 14, 21, "#FFD888", a=0.72)

    # HERO 2 (RIGHT): Cool slate-blue BLUE MOSQUE (Sultan Ahmed, cx=734) w/ 4+2 pencil minarets!
    bx = 734.0
    c.rect("mid_landmark", bx - 92, 142, 184, gy - 142, grad=lin_grad(bx - 92, 142, bx + 92, 142, "#EFE8DC", "#BEB2A0"))
    for bi in range(56):
        c.rect("mid_landmark", bx - 84 + ((bi * 29) % 164), 148 + ((bi * 13) % 68), 5.4, 1.8, "#FAF6EE" if bi % 2 else "#8E806E", a=0.34)
    # Cascading slate-blue imperial semi-domes & corner turrets
    for sdx in (bx - 52, bx + 52):
        c.path("mid_landmark", f"M{sdx - 32},142Q{sdx},{104},{sdx + 32},142Z", "#546E84")
    c.rect("mid_landmark", bx - 44, 122, 88, 22, "#EAE0CE")
    for dwi in range(9):
        c.rect("mid_landmark", bx - 38 + dwi * 9.0, 126, 4.4, 8.6, "#2A3642", rx=1.8)
        c.rect("lit_night", bx - 37.2 + dwi * 9.0, 126.8, 2.8, 7.0, "#FFE29C", a=0.82)
    c.path("mid_landmark", f"M{bx - 44},122Q{bx - 42},{78},{bx},{74}Q{bx + 42},{78},{bx + 44},122Z", grad=lin_grad(bx - 44, 74, bx + 44, 122, "#62829E", "#38526A"))
    c.rect("mid_landmark", bx - 1.0, 62, 2.0, 12, "#E8C252")
    c.ellipse("mid_landmark", bx, 60.2, 2.6, 2.6, "#E8C252")
    # Blue Mosque signature slender needle pencil minarets!
    _minaret(c, "mid_landmark", bx - 106, gy, 152, 5.4, "#3E566E")
    _minaret(c, "mid_landmark", bx - 72, gy, 126, 4.8, "#3E566E")
    _minaret(c, "mid_landmark", bx + 72, gy, 126, 4.8, "#3E566E")
    _minaret(c, "mid_landmark", bx + 106, gy, 152, 5.4, "#3E566E")
    for ax_b in range(int(bx - 64), int(bx + 68), 32):
        c.path("mid_landmark", f"M{ax_b - 10},{gy}L{ax_b - 10},{gy - 22}Q{ax_b},{gy - 32},{ax_b + 10},{gy - 22}L{ax_b + 10},{gy}Z", "#26303A")
        c.rect("lit_night", ax_b - 7, gy - 22, 14, 21, "#FFD888", a=0.72)

    # Central Sultanahmet Park cypresses & glowing octagonal marble reflecting fountain!
    for cx_t, h_t, w_t in [(386, 74, 7.6), (408, 58, 6.0), (552, 60, 6.2), (574, 76, 7.8)]:
        c.rect("near_street", cx_t - 1.4, gy - 10, 2.8, 10, "#4A3426")
        c.path("near_street", f"M{cx_t - w_t},{gy - 9}Q{cx_t - w_t * 1.1},{gy - h_t * 0.56},{cx_t},{gy - h_t}Q{cx_t + w_t * 1.1},{gy - h_t * 0.56},{cx_t + w_t},{gy - 9}Z", "#234232")
        c.path("near_street", f"M{cx_t - w_t * 0.72},{gy - 11}Q{cx_t - w_t * 0.78},{gy - h_t * 0.58},{cx_t},{gy - h_t + 4}Q{cx_t - w_t * 0.08},{gy - h_t * 0.52},{cx_t - w_t * 0.16},{gy - 11}Z", "#44704A", a=0.58)
    # Iconic central turquoise marble Sultanahmet Park fountain basin & spray jet
    fx = 480.0
    c.rect("near_street", fx - 46, gy - 14, 92, 14, "#EDE6D8", rx=2.0)
    c.rect("near_street", fx - 49, gy - 17, 98, 3.6, "#FAF6EE", rx=1.2)
    c.rect("near_street", fx - 42, gy - 18.5, 84, 3.2, "#3C96AA")
    c.ellipse("near_street", fx, gy - 22, 10, 3.4, "#ECE4D6")
    c.rect("near_street", fx - 2.6, gy - 34, 5.2, 16, "#FAF6EE")
    c.ellipse("near_street", fx, gy - 39, 3.4, 5.2, "#D2F0F8", a=0.84)
    c.path("near_street", f"M{fx - 2},{gy - 37}Q{fx - 18},{gy - 42},{fx - 26},{gy - 18}L{fx - 24},{gy - 18}Q{fx - 16},{gy - 38},{fx - 1},{gy - 34}Z", "#BCE8F4", a=0.68)
    c.path("near_street", f"M{fx + 2},{gy - 37}Q{fx + 18},{gy - 42},{fx + 26},{gy - 18}L{fx + 24},{gy - 18}Q{fx + 16},{gy - 38},{fx + 1},{gy - 34}Z", "#BCE8F4", a=0.68)
    c.ellipse("lit_night", fx, gy - 28, 3.2, 2.2, "#A8F0FF", a=0.72)

    # Warm Byzantine terracotta-brick courses & ribbed dome seams on Hagia Sophia!
    for bi in range(64):
        c.rect("mid_landmark", hx - 86 + ((bi * 29) % 168), 148 + ((bi * 13) % 72), 5.6, 1.8, "#F4D4BA" if bi % 2 else "#8E4C3C", a=0.34)
    for rb in (-28, -14, 0, 14, 28):
        c.path("mid_landmark", f"M{hx + rb},124Q{hx + rb * 0.72},{88},{hx},{80}L{hx + 1.4},{80}Q{hx + rb * 0.72 + 1.8},{88},{hx + rb + 2.0},124Z", "#94A4B0", a=0.38)
    for rb in (-26, -13, 0, 13, 26):
        c.path("mid_landmark", f"M{bx + rb},122Q{bx + rb * 0.72},{82},{bx},{74}L{bx + 1.4},{74}Q{bx + rb * 0.72 + 1.8},{82},{bx + rb + 2.0},122Z", "#88A8C2", a=0.38)
    # Distant historic Sultanahmet wooden Ottoman konak pavilion houses flanking far center gap
    for kx, kw, ky, kh, col in [
        (356, 48, 168, 64, "#D6A876"), (406, 44, 174, 58, "#B86E58"),
        (510, 46, 172, 60, "#E0BE86"), (558, 48, 166, 66, "#9E6A58"),
    ]:
        c.rect("mid_architecture", kx, ky, kw, kh, col)
        c.poly("mid_architecture", [(kx - 2, ky), (kx + 6, ky - 8), (kx + kw - 6, ky - 8), (kx + kw + 2, ky)], "#7C4234")
        for kwx in (kx + 9, kx + 27):
            c.rect("mid_architecture", kwx, ky + 12, 9.0, 12, "#2A3038")
            c.rect("lit_night", kwx + 1.0, ky + 13, 7.0, 10, "#FFE29C", a=0.80)
    # Carved stone Sultanahmet Park balustrades, ornate wooden benches & Ottoman tulip rows!
    for bx_p in (118, 224, 314, 646, 736, 842):
        c.rect("near_street", bx_p - 16, gy - 10, 32, 2.4, "#7A4C2E")
        c.rect("near_street", bx_p - 16, gy - 17, 32, 2.6, "#7A4C2E")
        c.rect("near_street", bx_p - 14, gy - 17, 2.0, 17, "#2C2E32")
        c.rect("near_street", bx_p + 12, gy - 17, 2.0, 17, "#2C2E32")
    for ptx in (68, 172, 274, 358, 602, 686, 788, 892):
        c.rect("near_street", ptx - 6.0, gy - 14, 12, 14, "#B85C3A", rx=2.0)
        c.rect("near_street", ptx - 7.2, gy - 16.5, 14.4, 3.0, "#CE704A", rx=1.0)
        c.ellipse("near_street", ptx - 2.2, gy - 20, 4.8, 4.0, "#3E6242")
        c.ellipse("near_street", ptx + 2.4, gy - 22, 4.4, 4.4, "#5C8454")
    # Distinct Byzantine arched nave windows & recessed gallery mullions on Hagia Sophia
    for wx_h in (hx - 62, hx - 30, hx + 2, hx + 34, hx + 62):
        c.rect("mid_landmark", wx_h - 4.2, 154, 8.4, 14, "#2E2424", rx=3.2)
        c.rect("lit_night", wx_h - 3.0, 155.2, 6.0, 11.6, "#FFE29C", a=0.78, rx=2.2)
        c.rect("mid_landmark", wx_h - 4.2, 174, 8.4, 12, "#2E2424", rx=3.0)
        c.rect("lit_night", wx_h - 3.0, 175.2, 6.0, 9.6, "#FFD888", a=0.72, rx=2.0)
    # Iconic Blue Mosque upper courtyard windows (double-tier Iznik symmetry!)
    for wx_b in (bx - 62, bx - 30, bx + 2, bx + 34, bx + 62):
        c.rect("mid_landmark", wx_b - 4.0, 152, 8.0, 13, "#26303A", rx=3.0)
        c.rect("lit_night", wx_b - 2.9, 153.2, 5.8, 10.6, "#FFE29C", a=0.80, rx=2.2)
        c.rect("mid_landmark", wx_b - 4.0, 172, 8.0, 11, "#26303A", rx=2.6)
        c.rect("lit_night", wx_b - 2.9, 173.2, 5.8, 8.6, "#B8E8FF", a=0.58, rx=1.8)
    # Blooming Ottoman crimson, magenta & gold tulip beds flanking the central fountain!
    for ti in range(112):
        if ti % 2 == 0:
            tx_p = 36 + ((ti * 29) % 326)
        else:
            tx_p = 596 + ((ti * 29) % 326)
        ty_off = (ti % 3) * 3.0
        c.rect("near_street", tx_p, gy - 8 - ty_off, 1.3, 8 + ty_off, "#3E6E3E")
        c.ellipse("near_street", tx_p + 0.65, gy - 9.4 - ty_off, 2.5, 3.2, "#D83842" if ti % 3 == 0 else ("#F4C038" if ti % 3 == 1 else "#CE4E82"))
    # Grounded marble terrace border along Hagia Sophia & Blue Mosque forecourt
    for ri in range(44):
        c.rect("mid_landmark", 10 + ri * 21.6, gy - 4, 18.0, 3.8, "#F2EAE0", a=0.65)
    # Carved stone low curb edging the two Sultanahmet tulip parterre beds
    for px_c, pw_c in [(30, 338), (590, 340)]:
        c.rect("near_street", px_c, gy - 3.6, pw_c, 3.6, "#E6DDD0", rx=1.0)
        c.rect("near_street", px_c, gy - 4.2, pw_c, 1.2, "#FAF6EE", a=0.72)
    # Warm shimmering fountain basin reflection ripples & turquoise pool water glow
    for ri_p in range(14):
        c.rect("near_street", fx - 38 + (ri_p * 17) % 68, gy - 17.8 + (ri_p % 2) * 1.4, 9.0, 1.0, "#D4F6FF", a=0.65)
        c.rect("lit_night", fx - 38 + (ri_p * 17) % 68, gy - 17.8 + (ri_p % 2) * 1.4, 9.0, 1.0, "#9CF0FF", a=0.60)
    # Subtle minaret shadow-line detailing & Turkish roof ridge finials on Ottoman konaks
    for kx_f in (380, 428, 533, 582):
        c.rect("mid_architecture", kx_f - 10, 178, 20, 4.0, "#7C4C30")
        c.rect("mid_architecture", kx_f - 0.8, 158, 1.6, 8, "#E8C252")
    # Warm ornate brass Ottoman park lamps
    for lx_a in (334, 626):
        c.rect("near_street", lx_a - 2.0, gy - 66, 4.0, 66, "#243038")
        c.ellipse("near_street", lx_a, gy - 71, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 71, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 71, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_a - 5, gy - 66), (lx_a + 5, gy - 66), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Sun-warmed cream Anatolian travertine & rose-marble Sultanahmet Plaza pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D4C6B4", "#988876"))
    stone_cols = ["#E0D2C0", "#C0B2A0", "#EAE0CE", "#B0A290"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF8EC", a=0.24)
            x_cur += w
            idx += 1
    for i in range(560):
        fx_g = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy_g = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx_g, fy_g, 1.6, 1.0, "#FFF8EC" if i % 2 else "#5E4E42", a=0.20)


def build_sultanahmet() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "tr/istanbul/sultanahmet",
        "Sultanahmet",
        "Hagia Sophia · Blue Mosque · Cypress Fountain · Ottoman Tulips",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky(c)
    _draw_twin_mosques_and_plaza(c)
    return c.to_scene_dict()
