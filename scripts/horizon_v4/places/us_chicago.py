"""#027 Chicago, Illinois, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x iconic Chicago Riverwalk editorial craft:
  - Crisp amber-coral Great Lakes sunset fading into deep cobalt-indigo twilight
  - Unmistakable Chicago architectural skyline across the river:
    * WILLIS (SEARS) TOWER (bundled dark-steel stepped tubes + twin white/red antennas!)
    * JOHN HANCOCK CENTER (tapered bronze-charcoal trapezoid w/ crisp X-bracing + twin spires!)
    * MARINA CITY "CORNCOB" TOWERS (twin scalloped cylindrical balcony concrete towers!)
    * Gleaming cream-terracotta WRIGLEY BUILDING clocktower left-center
  - Star hero landmark spanning shore-to-shore over the emerald-teal Chicago River:
    * Terracotta-red BASCULE DRAWBRIDGE w/ twin carved limestone bridgehouses, steel trusses &
      warm glowing deck lamps!
  - Emerald-jade Chicago River with vertical skyline reflections & an architecture-tour boat
    gliding gracefully past the timber-and-limestone Riverwalk promenade!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_chicago_skyline(c: PlaceSceneCanvas) -> None:
    wl = 190.0
    c.rect("sky_haze", 0, 20, PLACE_VB_W, 172, grad=lin_grad(0, 20, 0, 192, "#E89882", "#FFE6BC", 0.0, 0.72))
    c.cirrus_streak(186, 26, 212, 4.0, "#FFE4CA", 0.28)
    c.cirrus_streak(688, 22, 198, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(154, 58, 214, 22, "#9886AA", "#D4969E", "#FDE0BA", a=0.38, seed=4)
    c.cumulus_bank(792, 52, 228, 24, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=9)

    # ===== Far Misty Downtown Mid-Rises edge-to-edge (multi-column lit office panes!) =====
    for tx, tw, th in [
        (32, 34, 56), (72, 30, 74), (108, 24, 62),
        (132, 32, 76), (168, 28, 94), (254, 30, 82), (366, 32, 72),
        (584, 28, 80), (618, 30, 96), (748, 32, 74), (784, 30, 86),
        (820, 32, 68), (858, 34, 58), (898, 30, 50),
    ]:
        c.rect("far_horizon", tx, wl - th, tw, th, "#586882", a=0.82)
        c.rect("far_horizon", tx, wl - th, 2.0, th, "#FAD6B4", a=0.36)
        for wy in range(int(wl - th + 8), int(wl - 10), 9):
            if (tx + wy) % 5 == 0:
                continue
            cols = max(2, int((tw - 6) // 8))
            cw = (tw - 8) / cols
            for ci in range(cols):
                if (tx + wy + ci * 7) % 3 == 0:
                    continue
                c.rect("lit_night", tx + 4 + ci * cw, wy, cw - 2.0, 2.4, "#FFE096" if (ci + wy) % 2 == 0 else "#B6E8F4", a=0.64)

    # ===== Iconic Gleaming Cream-Terracotta WRIGLEY BUILDING Clocktower (hands preserved!) =====
    wx, ww, wy_top = 204.0, 36.0, wl - 110.0
    c.rect("far_horizon", wx, wy_top + 28, ww, 82, grad=lin_grad(wx, wy_top, wx + ww, wy_top, "#FAF4EA", "#CFC4B4"))
    c.rect("far_horizon", wx + 7, wy_top + 10, ww - 14, 18, "#F2EAE0")
    for l_c in ("far_horizon", "lit_night"):
        c.ellipse(l_c, wx + ww * 0.5, wy_top + 19, 4.4 if l_c == "far_horizon" else 3.8, 4.4 if l_c == "far_horizon" else 3.8, "#FAF2DE" if l_c == "far_horizon" else "#FFF2C0")
        c.rect(l_c, wx + ww * 0.5 - 0.5, wy_top + 16.0, 1.0, 3.2, "#342E2E")
        c.rect(l_c, wx + ww * 0.5, wy_top + 18.6, 2.8, 1.0, "#342E2E")
    c.poly("far_horizon", [(wx + 10, wy_top + 10), (wx + ww * 0.5, wy_top - 10), (wx + ww - 10, wy_top + 10)], "#E8DFCE")
    c.rect("far_horizon", wx + ww * 0.5 - 0.9, wy_top - 20, 1.8, 12, "#F2D274")

    # ===== Iconic WILLIS (SEARS) TOWER (bundled stepped black-steel tubes + twin antennas!) =====
    sx = 310.0
    # Base 3 bundled tubes (full 9-tube profile suggested in 3 stepped setbacks!)
    c.rect("far_horizon", sx, wl - 118, 16, 118, "#2B323C")
    c.rect("far_horizon", sx + 16, wl - 142, 18, 142, "#232932")
    c.rect("far_horizon", sx + 34, wl - 106, 16, 106, "#343C48")
    # Crisp white horizontal setback accents & glowing skydeck band
    for sy_b, sw_b in [(wl - 142, 18), (wl - 118, 16), (wl - 106, 16)]:
        c.rect("far_horizon", sx + (16 if sw_b == 18 else (0 if sy_b == wl - 118 else 34)), sy_b, sw_b, 2.0, "#7C8898", a=0.55)
    for wy in range(int(wl - 134), int(wl - 10), 10):
        c.rect("lit_night", sx + 19, wy, 12, 2.2, "#FFE096" if (wy % 20 == 0) else "#B4E8F6", a=0.68)
        if wy > wl - 114:
            c.rect("lit_night", sx + 3, wy, 10, 2.2, "#FFE096", a=0.58)
        if wy > wl - 102:
            c.rect("lit_night", sx + 37, wy, 10, 2.2, "#B4E8F6", a=0.58)
    # Iconic TWIN white/red broadcast antennas!
    for ax in (sx + 20.5, sx + 29.5):
        c.rect("far_horizon", ax - 1.2, wl - 168, 2.4, 28, "#EAE4DE")
        c.ellipse("lit_night", ax, wl - 169, 2.0, 2.0, "#FF4E42")
        c.glow_halo(ax, wl - 169, 10, "#FF6E58", "#E84434", 0.45)

    # ===== Iconic Twin MARINA CITY "CORNCOB" TOWERS (warm glowing balconies at Blue Hour!) =====
    for mcx in (442.0, 488.0):
        c.rect("far_horizon", mcx - 11, wl - 100, 22, 100, grad=lin_grad(mcx - 11, wl, mcx + 11, wl, "#E6DEC8", "#ABA294"))
        for by_d in range(int(wl - 98), int(wl - 14), 5):
            c.rect("far_horizon", mcx - 12.6, by_d, 25.2, 2.2, "#C8BEB0")
            if by_d % 10 == 0:
                c.rect("lit_night", mcx - 9.5, by_d + 2.2, 19.0, 2.2, "#FFE096", a=0.78)
        c.rect("far_horizon", mcx - 8, wl - 106, 16, 6.5, "#B4ABA0")

    # ===== Iconic JOHN HANCOCK CENTER (875 N. Michigan — tapered X-braced + twin spires!) =====
    hx, hy_top = 678.0, wl - 134.0
    c.poly("far_horizon", [(hx - 24, wl), (hx - 14, hy_top), (hx + 14, hy_top), (hx + 24, wl)], "#2A3038")
    # Signature diagonal exterior structural X-bracing bays!
    for tier in range(5):
        t0 = tier / 5.0
        t1 = (tier + 1) / 5.0
        y0 = hy_top + t0 * (wl - hy_top)
        y1 = hy_top + t1 * (wl - hy_top)
        w0 = 14.0 + t0 * 10.0
        w1 = 14.0 + t1 * 10.0
        c.beam("far_horizon", hx - w0, y0, hx + w1, y1, 1.4, "#5E6874")
        c.beam("far_horizon", hx + w0, y0, hx - w1, y1, 1.4, "#5E6874")
        if tier < 4:
            c.rect("lit_night", hx - w0 + 4, y0 + 10, (w0 - 4) * 2.0, 2.6, "#FFE296" if tier % 2 == 0 else "#A8E0EE", a=0.68)
    for ax in (hx - 7.0, hx + 7.0):
        c.rect("far_horizon", ax - 1.2, hy_top - 26, 2.4, 28, "#EAE4DE")
        c.ellipse("lit_night", ax, hy_top - 27, 2.0, 2.0, "#FF4E42")


def _draw_chicago_river_and_bascule_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wl = 190.0
    # ===== Iconic Emerald-Jade CHICAGO RIVER cleanly below the skyline base! =====
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl + 2, grad=lin_grad(0, wl, 0, gy, "#2C8E78", "#185A52"))
    # Vertical broken skyline reflections shimmering down emerald river
    for rx, rw, rcol in [(222, 16, "#FAF0D6"), (334, 18, "#8CE0CA"), (465, 22, "#E8D8BE"), (678, 20, "#FFE298")]:
        for i in range(5):
            c.wave_glint("mid_water", rx + ((i * 5) % 4) - 2, wl + 5 + i * 7.2, rw - i * 1.4, 1.4, rcol, 0.36 - i * 0.04)
    for wx, wy, wl_g in [(112, 204, 42), (384, 214, 48), (582, 208, 52), (838, 216, 46)]:
        c.wave_glint("mid_water", wx, wy, wl_g, 1.3, "#D2F8EE", 0.38)

    # ===== Hero Landmark: Terracotta-Red BASCULE DRAWBRIDGE + Limestone Bridgehouses! =====
    by = 190.0
    c.rect("mid_landmark", 0, by - 4.0, PLACE_VB_W + 4, 6.0, "#A84838")
    c.rect("mid_landmark", 0, by + 2.0, PLACE_VB_W + 4, 2.2, "#6E2E26")
    # Classic upper steel diagonal truss portal railings on bascule bridge!
    for tx_b in range(254, 710, 26):
        c.beam("mid_landmark", tx_b, by - 3.5, tx_b + 13, by - 11.5, 1.3, "#8C3A2E")
        c.beam("mid_landmark", tx_b + 13, by - 11.5, tx_b + 26, by - 3.5, 1.3, "#8C3A2E")
    c.rect("mid_landmark", 242, by - 12.0, 476, 1.8, "#9E4234")
    # Underside steel arch meeting cleanly at mid-channel
    c.path("mid_landmark", f"M232,{by + 16}Q480,{by},728,{by + 16}L728,{by + 2}L232,{by + 2}Z", fill="#7E342A", a=0.82)
    c.path("mid_landmark", f"M244,{by + 16}Q480,{by + 4},716,{by + 16}Q480,{by + 8},244,{by + 16}Z", fill="#1D5A52", a=0.92)
    # Twin carved Beaux-Arts limestone bridgehouse control pavilions!
    for bhx in (224.0, 736.0):
        c.rect("mid_landmark", bhx - 18, by - 28, 36, gy - by + 30, grad=lin_grad(bhx - 18, by, bhx + 18, by, "#EFE6D4", "#B8AE9E"))
        c.poly("mid_landmark", [(bhx - 21, by - 28), (bhx - 12, by - 40), (bhx + 12, by - 40), (bhx + 21, by - 28)], "#48525A")
        c.rect("mid_landmark", bhx - 10, by - 22, 20, 12, "#323C46")
        c.rect("lit_night", bhx - 8.5, by - 20.5, 17, 9, "#FFD47E", a=0.90)
        c.rect("lit_night", bhx - 0.5, by - 20.5, 1.0, 9, "#4A3A32")
        c.glow_halo(bhx, by - 16, 18, "#FFD882", "#EA8838", 0.36)
    # Warm bridge deck streetlamps
    for lx in range(88, 900, 96):
        if abs(lx - 224) < 30 or abs(lx - 736) < 30:
            continue
        c.rect("mid_landmark", lx - 0.9, by - 18, 1.8, 14, "#362C2C")
        c.ellipse("lit_night", lx, by - 19.5, 2.2, 2.2, "#FFF2BA")
        c.glow_halo(lx, by - 19.5, 12, "#FFD882", "#EA8838", 0.48)

    # ===== Chicago Architecture-Tour Boat gliding along the emerald river! =====
    bx, by_b = 524.0, 214.0
    c.poly("mid_water", [(bx - 36, by_b), (bx + 36, by_b), (bx + 30, by_b + 6), (bx - 32, by_b + 6)], "#F8F2E8")
    c.rect("mid_water", bx - 24, by_b - 6.5, 48, 6.5, "#364652", rx=1.0)
    for wx_b in range(int(bx - 20), int(bx + 20), 8):
        c.rect("lit_night", wx_b, by_b - 5.2, 5.4, 3.6, "#FFF0B4")
    c.rect("mid_water", bx - 16, by_b - 10, 32, 3.5, "#C84838", rx=0.6)  # tour boat canopy!
    c.wave_glint("mid_water", bx - 44, by_b + 6.5, 32, 1.3, "#E2FCF4", 0.62)


def _draw_riverwalk_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Sleek Chicago Riverwalk Limestone & Timber Deck Promenade =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#D6CEC2", "#AEA69C"))
    c.rect("ground_surface", 0, gy - 4, PLACE_VB_W, 4.5, "#9E9488")
    for sx in range(52, 940, 74):
        c.beam("ground_surface", sx, gy, sx - 16, 320, 1.0, "#867F78", a=0.30)
    # Warm timber boardwalk café strip running along lower foreground
    c.rect("ground_surface", 0, 290, PLACE_VB_W, 24, grad=lin_grad(0, 290, 0, 314, "#A67C52", "#7E5B3A"))
    # Sleek modern Riverwalk dark-steel safety railing
    c.rect("near_street", 0, gy - 14, PLACE_VB_W, 1.6, "#2C3238")
    for px in range(18, 960, 24):
        c.rect("near_street", px, gy - 14, 1.4, 12, "#2C3238")
    # Lush concrete Riverwalk planters w/ ornamental grasses & warm globe lamps
    for plx in (148, 812):
        c.rect("near_street", plx - 18, gy - 10, 36, 11, "#C4BBB0", rx=1.2)
        c.ellipse("near_street", plx, gy - 14, 14, 5.2, "#3C6E46")
    for lx in (322, 638):
        c.rect("near_street", lx - 2.0, gy - 58, 4.0, 60, "#2C343A")
        c.ellipse("near_street", lx, gy - 62, 4.2, 4.8, "#FAF0D4")
        c.ellipse("lit_night", lx, gy - 62, 4.6, 5.2, "#FFF2C0")
        c.glow_halo(lx, gy - 62, 22, "#FFD882", "#E88E34", 0.48)


def build_chicago() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/chicago",
        name="Chicago",
        subtitle="Riverwalk · Michigan Ave · IL",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_chicago_skyline(c)
    _draw_chicago_river_and_bascule_bridge(c)
    _draw_riverwalk_promenade(c)
    return c.to_scene_dict()
