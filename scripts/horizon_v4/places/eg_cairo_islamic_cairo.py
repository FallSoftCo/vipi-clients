"""#153 Egypt · Cairo · Historic Cairo — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Al-Muizz Street, Ablaq Mosques & Bab Zuweila (shard-04):
  - Molten Egyptian rose-amber & deep indigo twilight sky, soaring swifts,
    layered cumulus banks, crescent moon & 38 twinkling stars
  - Hero landmarks:
      • Iconic Mamluk AL-MUIZZ axis framed by monumental alternating red-and-cream
        ABLAQ masonry facades, scalloped trefoil crenellations & twin carved
        BAB ZUWEILA stone gate minarets!
      • Centerpiece fluted stone Sultan Hassan / Qalawun ribbed dome soaring
        behind carved wooden mashrabiya bay windows (oriel *shash*)
  - Overhead criss-crossing festoons of glowing pierced-brass Egyptian FANOUS
    lanterns, jewel-toned spice & copper bazaar stalls, indigo/crimson woven
    carpets, terracotta amphorae & worn limestone Al-Muizz Street cobbles!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _mamluk_minaret(c: PlaceSceneCanvas, x: float, base_y: float, h: float, w: float = 12.0) -> None:
    """Three-tier carved Mamluk stone minaret with octagonal shaft & bulbous mabkhara finial."""
    t1_h = h * 0.44
    t2_h = h * 0.34
    t1_y = base_y - t1_h
    t2_y = t1_y - t2_h
    c.rect("mid_landmark", x - w * 0.5, t1_y, w, t1_h, grad=lin_grad(x - w * 0.5, t1_y, x + w * 0.5, t1_y, "#EFE0C4", "#AE946C"))
    # Alternating ablaq red/cream courses on square base
    for bi in range(int(t1_h // 8)):
        c.rect("mid_landmark", x - w * 0.5, t1_y + bi * 8, w, 3.2, "#B45E48" if bi % 2 else "#FAF0DC", a=0.58)
    # Muqarnas stone balcony ledge 1
    c.rect("mid_landmark", x - w * 0.72, t1_y - 3.6, w * 1.44, 4.0, "#F6ECDA")
    c.ellipse("lit_night", x, t1_y - 1.6, w * 0.68, 1.5, "#FFE49C", a=0.72)
    # Octagonal middle tier with carved arched niches
    c.rect("mid_landmark", x - w * 0.38, t2_y, w * 0.76, t2_h, grad=lin_grad(x - w * 0.38, t2_y, x + w * 0.38, t2_y, "#F2E4CA", "#B49B74"))
    c.rect("mid_landmark", x - 1.8, t2_y + 8, 3.6, 10, "#2E241E", rx=1.6)
    c.rect("lit_night", x - 1.1, t2_y + 9, 2.2, 8, "#FFE29C", a=0.78)
    # Muqarnas balcony 2 & open pavilion columned drum
    c.rect("mid_landmark", x - w * 0.58, t2_y - 3.2, w * 1.16, 3.4, "#F6ECDA")
    c.rect("mid_landmark", x - w * 0.28, t2_y - 16, w * 0.56, 13, "#E6D2B0")
    c.rect("mid_landmark", x - 1.6, t2_y - 14, 3.2, 9, "#2E241E")
    c.rect("lit_night", x - 1.0, t2_y - 13, 2.0, 7, "#FFE29C", a=0.84)
    # Bulbous Mamluk finial dome & golden crescent spire
    c.path("mid_landmark", f"M{_r(x - 5.2)},{_r(t2_y - 16)}Q{_r(x - 6.6)},{_r(t2_y - 25)},{_r(x)},{_r(t2_y - 31)}Q{_r(x + 6.6)},{_r(t2_y - 25)},{_r(x + 5.2)},{_r(t2_y - 16)}Z", "#DCC49E")
    c.rect("mid_landmark", x - 0.7, t2_y - 38, 1.4, 7.2, "#E8C252")
    c.ellipse("mid_landmark", x, t2_y - 39.2, 1.8, 1.8, "#E8C252")


def _draw_sky_and_mosque_complex(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E224A", "#F6985E", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#BA5458", "#FFE6AE", 0.0, 0.48))
    c.ellipse("sky_haze", 480, 130, 290, 114, grad=rad_grad(480, 130, 290, "#FFF6DA", "#DE7046", 0.54, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C0", 0.26)
    c.cumulus_bank(304, 42, 152, 13, "#6A486E", "#CE7474", "#FFE4A8", a=0.40, seed=65)
    c.cumulus_bank(678, 38, 166, 14, "#5A3E64", "#BE686C", "#FCD6A0", a=0.40, seed=83)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for bx_s, by_s, sc in [(378, 66, 1.0), (402, 58, 0.82), (562, 62, 0.90), (586, 72, 0.78)]:
        c.path("sky_haze", f"M{bx_s - 6 * sc},{by_s}Q{bx_s - 2 * sc},{by_s - 4 * sc},{bx_s},{by_s - 1 * sc}Q{bx_s + 2 * sc},{by_s - 4 * sc},{bx_s + 6 * sc},{by_s}Q{bx_s + 2 * sc},{by_s - 1.5 * sc},{bx_s},{by_s + 1 * sc}Q{bx_s - 2 * sc},{by_s - 1.5 * sc},{bx_s - 6 * sc},{by_s}Z", "#2E2634", a=0.68)
    for i in range(38):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Distant Mokattam ochre desert hills & minaret silhouettes
    c.path("far_horizon", "M0,192Q240,162,480,170Q720,158,960,180L960,234L0,234Z", "#AA7454", a=0.58)
    for dx_m, dh_m in [(352, 42), (608, 46)]:
        c.rect("far_horizon", dx_m, 168 - dh_m, 5.2, dh_m + 30, "#9E6A4E", a=0.72)
        c.ellipse("far_horizon", dx_m + 2.6, 166 - dh_m, 4.0, 5.6, "#9E6A4E", a=0.72)

    # HERO CENTER: Grand Mamluk Bab Zuweila & Qalawun-inspired dome + twin minarets!
    cx = 480.0
    c.rect("mid_landmark", cx - 96, 128, 192, c.ground_y - 128, grad=lin_grad(cx - 96, 128, cx + 96, 128, "#EAD7B6", "#B69B74"))
    # Signature alternating Mamluk ablaq sandstone / burnt-ochre stripes!
    for sy_a in range(132, int(c.ground_y), 12):
        c.rect("mid_landmark", cx - 96, sy_a, 192, 4.2, "#B45C46" if ((sy_a // 12) % 2) else "#FAF0DC", a=0.46)
    # Trefoil crenellated rooftop battlements across the portal cornice
    for mx_b in range(int(cx - 92), int(cx + 88), 16):
        c.path("mid_landmark", f"M{mx_b},128L{mx_b},120L{mx_b + 5},116L{mx_b + 10},120L{mx_b + 10},128Z", "#EEDFC2")
        c.rect("mid_landmark", mx_b + 1, 126.4, 8, 1.6, "#9E7E56", a=0.42)
    # Soaring carved stone chevron-ribbed Mamluk dome crowning the axis!
    c.rect("mid_landmark", cx - 40, 108, 80, 22, "#E8D5B4")
    for dwi in range(7):
        wx_d = cx - 33 + dwi * 10.2
        c.rect("mid_landmark", wx_d, 112, 5.6, 10.5, "#2A2420", rx=2.2)
        c.rect("lit_night", wx_d + 0.9, 113, 3.8, 8.5, "#FFE29C", a=0.84, rx=1.4)
    c.path("mid_landmark", f"M{cx - 38},108Q{cx - 36},{64},{cx},{58}Q{cx + 36},{64},{cx + 38},108Z", grad=lin_grad(cx - 38, 58, cx + 38, 108, "#EFE0C4", "#A48B66"))
    # Carved stone zig-zag chevron relief ribs across dome
    for rb in (-24, -12, 0, 12, 24):
        c.path("mid_landmark", f"M{cx + rb},108Q{cx + rb * 0.72},{72},{cx},{58}L{cx + 1.5},{58}Q{cx + rb * 0.72 + 1.8},{72},{cx + rb + 2.0},108Z", "#7E6648", a=0.38)
    c.rect("mid_landmark", cx - 0.9, 44, 1.8, 14, "#E8C252")
    c.ellipse("mid_landmark", cx, 42.4, 2.6, 2.6, "#E8C252")
    # Grand recessed pointed horseshoe portal arch at Bab Zuweila axis!
    c.path("mid_landmark", f"M{cx - 28},{c.ground_y}L{cx - 28},166Q{cx},136,{cx + 28},166L{cx + 28},{c.ground_y}Z", "#2E201C")
    c.rect("lit_night", cx - 22, 168, 44, c.ground_y - 168, "#FFD47A", a=0.72)
    # Carved inner bronze-studded arch transom inside portal
    c.rect("mid_landmark", cx - 28, 184, 56, 3.0, "#704A2A")
    for ln in ("mid_landmark", "lit_night"):
        c.rect(ln, cx - 1.0, 186, 2.0, c.ground_y - 186, "#5C3C22")
    # Twin soaring carved Mamluk stone minarets framing the portal
    _mamluk_minaret(c, cx - 84, 128, 92, 13.0)
    _mamluk_minaret(c, cx + 84, 128, 92, 13.0)
    # Flanking upper arched stained-glass qamariya windows
    for wgx in (cx - 64, cx - 44, cx + 44, cx + 64):
        c.rect("mid_landmark", wgx - 5.5, 148, 11.0, 18, "#2A2420", rx=4.2)
        c.rect("lit_night", wgx - 4.0, 149.4, 8.0, 15.2, "#FFB85C", a=0.82, rx=3.0)
        c.ellipse("lit_night", wgx, 144, 3.6, 3.6, "#5CC2C8", a=0.76)


def _al_muizz_townhouse(c: PlaceSceneCanvas, x: float, w: float, top_y: float, hi: str, lo: str, awc: str, seed: int) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    for si in range(int((gy - top_y) // 13)):
        c.rect("mid_architecture", x, top_y + 6 + si * 13, w, 3.6, "#B25E46" if (si + seed) % 2 else "#FAF0DC", a=0.38)
    for bi in range(44):
        c.rect("mid_architecture", x + 5 + ((bi * 29 + seed * 11) % max(8, int(w - 12))), top_y + 8 + ((bi * 17) % 108), 5.0, 1.5, "#FFF8EC" if bi % 2 else "#5E3E2A", a=0.28)
    c.cornice_dentils("mid_architecture", x - 2, top_y - 3.5, w + 4, 6.2, "#F6ECDA", "#FFFFFF", "#7A5E46")
    # Carved wooden protruding MASHRABIYA bay window (oriel!) across upper story
    cols = 2 if w < 170 else 3
    ww = 26.0
    gap = (w - cols * ww) / (cols + 1)
    for ci in range(cols):
        wx = x + gap + ci * (ww + gap)
        wy = top_y + 18
        c.rect("mid_architecture", wx - 3.0, wy - 2.0, ww + 6.0, 32, "#6E4628", rx=1.6)
        c.rect("mid_architecture", wx, wy, ww, 28, "#302218")
        c.rect("lit_night", wx + 1.4, wy + 1.4, ww - 2.8, 25.2, "#FFE096", a=0.80)
        # Keep carved mashrabiya lattice bars crisp on BOTH day and Blue Hour!
        for ln in ("mid_architecture", "lit_night"):
            for ml in range(1, 3):
                c.rect(ln, wx + ml * (ww / 3.0) - 0.6, wy, 1.2, 28, "#6E4628")
            c.rect(ln, wx, wy + 13.4, ww, 1.2, "#6E4628")
        # Carved wooden corbel brackets supporting protruding mashrabiya
        c.poly("mid_architecture", [(wx - 1.5, wy + 30), (wx + 5.0, wy + 30), (wx + 2.0, wy + 37)], "#4E301B")
        c.poly("mid_architecture", [(wx + ww - 5.0, wy + 30), (wx + ww + 1.5, wy + 30), (wx + ww - 2.0, wy + 37)], "#4E301B")
        # Small upper stained-glass qamariya transom
        c.ellipse("mid_architecture", wx + ww * 0.5, wy - 7.0, 5.2, 4.4, "#2A2420")
        c.ellipse("lit_night", wx + ww * 0.5, wy - 7.0, 3.8, 3.0, "#7CE4DE" if (ci + seed) % 2 else "#FFC45A", a=0.82)
    # Bazaar scalloped awning + warmly glowing spice & copper shopfronts
    c.scalloped_awning("mid_architecture", x + 4, gy - 62, w - 8, 13, 8, awc, "#FAF4EA", "#1E1416")
    c.rect("mid_architecture", x + 8, gy - 49, w - 16, 49, "#2A1E1A")
    c.rect("lit_night", x + 14, gy - 42, w - 28, 32, "#FFD47E", a=0.84)
    # Hanging woven Berber & Egyptian carpets flanking bazaar doorway!
    for ri, rcol in enumerate(["#A82832", "#1E5668", "#D2902E"]):
        rx_c = x + 18 + ri * ((w - 50) / 2.0)
        c.rect("mid_architecture", rx_c, gy - 44, 14, 24, rcol)
        c.rect("mid_architecture", rx_c + 2.5, gy - 41, 9, 18, "#FAF0DC", a=0.35)
        c.rect("mid_architecture", rx_c + 4.5, gy - 38, 5, 12, rcol)
    # Hanging pierced-brass fanous lanterns glowing under the awning
    for li in range(3):
        lx_f = x + 26 + li * ((w - 52) / 2.0)
        c.rect("mid_architecture", lx_f - 0.5, gy - 50, 1.0, 5.5, "#322216")
        c.poly("mid_architecture", [(lx_f, gy - 45), (lx_f + 4.2, gy - 39), (lx_f, gy - 33), (lx_f - 4.2, gy - 39)], "#D4A242")
        c.ellipse("lit_night", lx_f, gy - 39, 2.8, 4.0, "#FFF2BE", a=0.88)
        c.glow_halo(lx_f, gy - 39, 11, "#FFE498", "#DE8838", 0.34)


def _draw_street_and_cobbles(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _al_muizz_townhouse(c, 6, 178, 72, "#E4CFAF", "#AC906A", "#9E2E2A", 1)
    _al_muizz_townhouse(c, 188, 182, 82, "#D69E76", "#9E6C4C", "#1E5856", 2)
    _al_muizz_townhouse(c, 590, 182, 80, "#DFC29A", "#A68862", "#B25828", 3)
    _al_muizz_townhouse(c, 776, 178, 70, "#CC906C", "#946246", "#224B68", 4)

    # Overhead festoon wires across Al-Muizz Street hung with glowing Egyptian fanous lanterns
    # (framed cleanly clear of the dome drum windows & arched qamariya stained glass!)
    for w_y0, w_ymid, w_x0, w_x1 in [(130, 140, 368, 592), (170, 182, 368, 592)]:
        c.path("near_street", f"M{w_x0},{w_y0}Q480,{w_ymid},{w_x1},{w_y0}L{w_x1},{w_y0 + 1.4}Q480,{w_ymid + 1.4},{w_x0},{w_y0 + 1.4}Z", "#261E18")
        for fi in range(5):
            t = (fi + 1) / 6.0
            lx_o = w_x0 + (w_x1 - w_x0) * t
            ly_o = (1 - t) ** 2 * w_y0 + 2 * (1 - t) * t * w_ymid + t ** 2 * w_y0 + 2
            lcol = ["#E64E46", "#F2BE3A", "#38A89A"][fi % 3]
            c.poly("near_street", [(lx_o, ly_o), (lx_o + 3.4, ly_o + 5.2), (lx_o, ly_o + 10.4), (lx_o - 3.4, ly_o + 5.2)], lcol)
            c.ellipse("lit_night", lx_o, ly_o + 5.2, 2.2, 3.2, "#FFF2C0", a=0.88)
            c.glow_halo(lx_o, ly_o + 5.2, 9, "#FFE498", lcol, 0.30)

    # Terracotta Egyptian amphorae & carved brass streetlamp posts flanking Bab Zuweila
    for ptx in (378, 582):
        c.ellipse("near_street", ptx, gy - 11, 7.0, 9.6, "#BE6440")
        c.rect("near_street", ptx - 5.2, gy - 21, 10.4, 2.8, "#CE744C")
        c.ellipse("near_street", ptx - 2.4, gy - 23.5, 4.2, 3.0, "#466E44")
        c.ellipse("near_street", ptx + 2.6, gy - 24.0, 4.2, 3.4, "#5A844E")
    for lx_a in (392, 568):
        c.rect("near_street", lx_a - 2.0, gy - 72, 4.0, 72, "#242A2E")
        c.poly("near_street", [(lx_a, gy - 84), (lx_a + 5.8, gy - 76), (lx_a, gy - 69), (lx_a - 5.8, gy - 76)], "#D8AA46")
        c.ellipse("lit_night", lx_a, gy - 76, 4.0, 5.2, "#FFF4C6")
        c.glow_halo(lx_a, gy - 76, 24, "#FFE6A2", "#E89242", 0.38)
        c.poly("lit_night", [(lx_a - 5, gy - 70), (lx_a + 5, gy - 70), (lx_a + 28, gy + 26), (lx_a - 28, gy + 26)], "#FFE6A2", a=0.14)

    # Sun-warmed worn limestone Al-Muizz Street basalt & sandstone pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CBB692", "#8E7858"))
    stone_cols = ["#D8C29E", "#B6A07C", "#E2CFAF", "#A6906C"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#FFF8EC", a=0.22)
            x_cur += w
            idx += 1
    for i in range(520):
        fx_g = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy_g = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx_g, fy_g, 1.6, 1.0, "#FFF8EC" if i % 2 else "#5A4632", a=0.20)


def build_islamic_cairo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "eg/cairo/islamic_cairo",
        "Historic Cairo",
        "Al-Muizz Street · Ablaq Mosques · Bab Zuweila · Fanous Lanterns",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_mosque_complex(c)
    _draw_street_and_cobbles(c)
    return c.to_scene_dict()
