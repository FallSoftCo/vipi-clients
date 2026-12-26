"""#079 Buenos Aires · Palermo — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x El Rosedal Pergola, Murals & Soho Cafés (shard-02!):
  - Luminous Rioplatense rose-lilac-amber spring twilight w/ sun shafts, wispy
    clouds, crescent moon, drifting birds & 32 Blue Hour stars
  - HERO Center Vista (cx=480): Romantic EL ROSEDAL DE PALERMO classical white
    wrought-iron rose pergola colonnade arching over a shimmering park lagoon
    (220 wave glints, white swan & blooming crimson/blush/ivory climbing roses!)
  - Left Streetscape: Vivid PALERMO SOHO street-art mural wall (sunburst arc,
    pampas plumes & stylized cardinal birds!) + dusty-rose colonial design
    boutique w/ ceramic display & wrought-iron balcony!
  - Right Streetscape: Mustard-ochre & deep-olive CAFÉ & PARRILLA courtyard
    (Edison festoons, brass espresso bar, marble bistro table!) + sage-teal
    INDIE BOOK & VINYL corner shop!
  - Foreground: Blooming purple Jacaranda & emerald Tipa trees, fallen lavender
    petals & hand-laid cobblestone adoquines promenade (760 flecks!)
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_rosedal(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 182, grad=lin_grad(0, 0, 0, 182, "#2C2E66", "#FFB49E", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 120, grad=lin_grad(0, 62, 0, 182, "#D86F84", "#FFE0B0", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 130, 188, 120, grad=rad_grad(480, 130, 188, "#FFF5DC", "#E68282", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(384, 48, -22, 0.08), (480, 92, 0, 0.11), (576, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 178, sx + tilt, 0, "#FFE6C2", "#FFE6C2", a0, 0.0),
        )
    c.cirrus_streak(192, 22, 188, 3.0, "#FFE6D8", 0.30)
    c.cirrus_streak(732, 20, 196, 3.2, "#E8C2E4", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#685896", "#C882A4", "#FFE0C2", a=0.38, seed=19)
    c.cumulus_bank(668, 42, 158, 14, "#5E508C", "#BC789E", "#FAD4BE", a=0.34, seed=47)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(404, 48, 0.64), (428, 40, 0.52), (538, 44, 0.62)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 213 + (i % 5) * 47 + 19) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Bosques de Palermo lush park grove backdrop + wispy mist
    c.path("far_horizon", "M280,234Q390,148,480,160Q580,146,680,234Z", "#42644E", a=0.92)
    for i in range(32):
        fx = 310 + ((i * 41) % 340)
        fy = 158 + ((i * 13) % 28)
        c.ellipse("far_horizon", fx, fy, 12 + (i % 3) * 3, 7.5 + (i % 2) * 2.5, "#365642" if i % 2 else "#527658", a=0.86)
    c.cirrus_streak(480, 152, 230, 5.5, "#F6EAF0", 0.22)

    # Shimmering Rosedal Lagoon + gliding white swan silhouette!
    wl = gy - 34.0
    c.rect("mid_water", 324, wl, 312, gy - wl, grad=lin_grad(324, wl, 324, gy, "#24587A", "#133248"))
    for i in range(215):
        c.wave_glint("mid_water", 332 + ((i * 79) % 296), wl + 3 + ((i * 13) % 28), 6 + (i % 4) * 5, 1.0, "#9ED4E8", 0.24 + (i % 3) * 0.06)
    for ri in range(5):
        c.wave_glint("mid_water", 480, wl + 5 + ri * 5.0, 92 - ri * 9, 1.6, "#FFE2B2", 0.30 - ri * 0.03)
    # Gliding white swan cleanly left of alpaca (x=392!)
    c.ellipse("mid_water", 392, wl + 18, 6.2, 3.0, "#FAF6EE")
    c.cable_quad("mid_water", 396, wl + 17, 400, wl + 12, 398, wl + 9.5, 1.8, "#FAF6EE", steps=6)
    c.ellipse("mid_water", 399, wl + 9.5, 1.6, 1.3, "#E09A48")

    # HERO LANDMARK (cx=480): Romantic White Classical EL ROSEDAL ROSE PERGOLA!
    cx, base_y = 480.0, wl + 1.0
    c.rect("mid_landmark", cx - 108, base_y - 6, 216, 6.5, "#D8CFC2")
    # Graceful curved pergola lattice roof + classical cream columns!
    for ox in range(-96, 104, 24):
        c.rect("mid_landmark", cx + ox - 2.4, base_y - 54, 4.8, 48, "#FAF4E8")
        c.rect("mid_landmark", cx + ox + 0.8, base_y - 54, 1.6, 48, "#C6BCB0")
    c.rect("mid_landmark", cx - 104, base_y - 58, 208, 4.8, "#FAF4E8")
    for rx in range(int(cx) - 96, int(cx) + 100, 14):
        c.rect("mid_landmark", rx, base_y - 62, 5.2, 4.4, "#E8DFD2")
    # Central arched white rose-covered gazebo dome + hanging warm lantern!
    c.path("mid_landmark", f"M{_r(cx - 26)},{_r(base_y - 58)}Q{_r(cx)},{_r(base_y - 88)},{_r(cx + 26)},{_r(base_y - 58)}Z", "#F6F0E4")
    c.cable_quad("mid_landmark", cx - 26, base_y - 58, cx, base_y - 86, cx + 26, base_y - 58, 2.0, "#3D6648", steps=14)
    c.ellipse("lit_night", cx, base_y - 44, 3.0, 3.4, "#FFF4C4", a=0.96)
    c.glow_halo(cx, base_y - 44, 18, "#FFE498", "#F09E4A", 0.34)
    # Climbing crimson, blush-pink & ivory Palermo roses festooned across pergola!
    rose_cols = ["#D84E68", "#F298AA", "#FAF0DC", "#C43E52", "#E87A90"]
    for i in range(42):
        rx_f = cx - 98 + ((i * 23) % 196)
        ry_f = base_y - 56 - ((i * 7) % 10)
        c.ellipse("mid_landmark", rx_f, ry_f, 4.2, 3.2, "#3E6B48")
        c.ellipse("mid_landmark", rx_f + (i % 3 - 1) * 1.4, ry_f - 0.6, 2.4, 2.2, rose_cols[i % len(rose_cols)])
    # Low manicured rosebush borders flanking pergola embankment
    for bx_r in range(382, 582, 18):
        c.ellipse("mid_landmark", bx_r, base_y - 8.0, 6.2, 3.8, "#3B6644")
        c.ellipse("mid_landmark", bx_r + 1.5, base_y - 9.2, 2.0, 1.9, rose_cols[(bx_r // 18) % len(rose_cols)])


def _draw_left_mural_and_boutique(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Vivid PALERMO SOHO Street-Art Mural Wall (x=8..178)
    mx, mw, mtop = 8.0, 170.0, 108.0
    c.rect("mid_architecture", mx, mtop, mw, gy - mtop, grad=lin_grad(mx, mtop, mx + mw, mtop, "#C86A54", "#9E4C3E"))
    c.rect("mid_architecture", mx - 2, mtop - 5, mw + 4, 5.5, "#6E3A32")
    cx0, cy0, cw, ch = mx + 8, mtop + 10, mw - 16, gy - mtop - 22
    c.rect("mid_architecture", cx0, cy0, cw, ch, "#28506C")
    scx, scy = cx0 + cw * 0.5, cy0 + ch * 0.54
    for ai in range(9):
        ang = math.radians(190 + ai * 20)
        c.beam("mid_architecture", scx, scy - 6, scx + math.cos(ang) * 56, scy + math.sin(ang) * 48, 1.8, "#F8D878", a=0.38)
    for mr, mcol in [(44, "#E86C52"), (34, "#F2B642"), (24, "#D86A9C"), (14, "#FFF0BE")]:
        c.path("mid_architecture", f"M{_r(scx - mr)},{_r(scy)}Q{_r(scx)},{_r(scy - mr * 1.12)},{_r(scx + mr)},{_r(scy)}Z", mcol)
    c.path("mid_architecture", f"M{_r(cx0)},{_r(cy0 + ch)}L{_r(cx0)},{_r(cy0 + ch * 0.62)}Q{_r(cx0 + cw * 0.35)},{_r(cy0 + ch * 0.42)},{_r(cx0 + cw * 0.65)},{_r(cy0 + ch * 0.66)}Q{_r(cx0 + cw * 0.85)},{_r(cy0 + ch * 0.50)},{_r(cx0 + cw)},{_r(cy0 + ch * 0.62)}L{_r(cx0 + cw)},{_r(cy0 + ch)}Z", "#3B7E74")
    for qx_b, qy_b in [(cx0 + 32, cy0 + 24), (cx0 + 122, cy0 + 22)]:
        c.path("mid_architecture", f"M{_r(qx_b - 8)},{_r(qy_b)}Q{_r(qx_b - 3.5)},{_r(qy_b - 6)},{_r(qx_b)},{_r(qy_b)}Q{_r(qx_b + 3.5)},{_r(qy_b - 6)},{_r(qx_b + 8)},{_r(qy_b)}Q{_r(qx_b + 3.5)},{_r(qy_b - 2)},{_r(qx_b)},{_r(qy_b + 2.5)}Q{_r(qx_b - 3.5)},{_r(qy_b - 2)},{_r(qx_b - 8)},{_r(qy_b)}Z", "#82D8C4")
    for px_p in (cx0 + 24, cx0 + cw - 24):
        c.cable_quad("mid_architecture", px_p, cy0 + ch - 4, px_p - 4, cy0 + ch - 26, px_p + 2, cy0 + ch - 42, 1.4, "#F2DFC6", steps=8)
        c.ellipse("mid_architecture", px_p + 2, cy0 + ch - 42, 4.2, 8.2, "#E8D2A4")
    for ulx in (cx0 + 38, cx0 + cw - 38):
        c.ellipse("lit_night", ulx, gy - 8, 3.0, 2.4, "#FFE6A2", a=0.92)
        c.glow_halo(ulx, gy - 26, 26, "#FFE4A0", "#F09858", 0.20)

    # 2. Dusty-Rose Colonial PH DESIGN BOUTIQUE (x=184..326)
    dx, dw, dtop = 184.0, 142.0, 112.0
    c.rect("mid_architecture", dx, dtop, dw, gy - dtop, grad=lin_grad(dx, dtop, dx + dw, dtop, "#DC9B92", "#B2746E"))
    for fi in range(52):
        c.rect("mid_architecture", dx + 4 + ((fi * 23) % 132), dtop + 6 + ((fi * 17) % 112), 3.6, 1.3, "#F4C2BC" if fi % 2 else "#844A46", a=0.26)
    c.cornice_dentils("mid_architecture", dx - 2, dtop - 3, dw + 4, 6.2, "#F6EFE0", "#FFFFFF", "#7A423E")
    for wx in (dx + 18, dx + 82):
        c.rect("mid_architecture", wx, dtop + 14, 38, 30, "#F6EFE0", rx=8.0)
        c.rect("mid_architecture", wx + 2.4, dtop + 16.5, 33.2, 25, "#242A30", rx=6.5)
        c.rect("lit_night", wx + 3.0, dtop + 17.2, 32, 23.6, "#FFE29C", rx=6.0, a=0.80)
        c.rect("lit_night", wx + 18.5, dtop + 16.5, 1.0, 25, "#362820", a=0.88)
        c.rect("mid_architecture", wx + 1.0, dtop + 38, 36, 1.4, "#242428")
        c.rect("lit_night", wx + 1.0, dtop + 38, 36, 1.4, "#242428", a=0.92)
    c.rect("mid_architecture", dx + 10, gy - 54, dw - 20, 54, "#241E1C")
    c.rect("mid_architecture", dx + 12, gy - 52, dw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", dx + 12, gy - 52, dw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for cx_v, vh, vcol in [(dx + 32, 13, "#EAE2D2"), (dx + 48, 10, "#C45E48"), (dx + 64, 15, "#427A82")]:
            c.ellipse(layer_name, cx_v, gy - 20, 4.4, vh * 0.5, vcol, a=0.90)
        c.rect(layer_name, dx + 92, gy - 50, 24, 36, "#4A3224")
        c.rect(layer_name, dx + 95, gy - 46, 18, 22, "#FFE6A4", a=0.84)
    for lp_x in (dx + 40, dx + 76):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", dx + 12, gy - 14, dw - 24, 14, "#4A5E56")
    c.rect("lit_night", dx + 12, gy - 14, dw - 24, 14, "#364640", a=0.92)
    c.scalloped_awning("mid_architecture", dx + 4, gy - 68, dw - 8, 15, 9, "#3B6B5C", "#F8F0E0", "#1E2420")


def _draw_right_cafe_and_vinyl(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Mustard-Ochre & Olive CAFÉ & PARRILLA Courtyard (x=634..796)
    cx, cw, ctop = 634.0, 162.0, 108.0
    c.rect("mid_architecture", cx, ctop, cw, gy - ctop, grad=lin_grad(cx, ctop, cx + cw, ctop, "#DFB45E", "#B68C3C"))
    for fi in range(58):
        c.rect("mid_architecture", cx + 4 + ((fi * 29) % 152), ctop + 6 + ((fi * 17) % 116), 3.8, 1.3, "#F6DA94" if fi % 2 else "#7E5C22", a=0.26)
    c.cornice_dentils("mid_architecture", cx - 2, ctop - 3, cw + 4, 6.2, "#465C3E", "#F6EFE0", "#2C3B26")
    for wx in (cx + 18, cx + 68, cx + 118):
        c.rect("mid_architecture", wx, ctop + 14, 28, 30, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ctop + 16.5, 23.6, 25, "#242A2E")
        c.rect("lit_night", wx + 2.8, ctop + 17.2, 22.4, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 13.5, ctop + 16.5, 1.0, 25, "#362820", a=0.88)
    c.cable_quad("mid_architecture", cx + 6, ctop + 48, cx + cw * 0.5, ctop + 56, cx + cw - 6, ctop + 48, 1.0, "#2A2422", steps=12)
    for fi in range(6):
        t = (fi + 1) / 7.0
        fx_e = cx + 6 + (cw - 12) * t
        fy_e = (1 - t) ** 2 * (ctop + 48) + 2 * (1 - t) * t * (ctop + 56) + t * t * (ctop + 48)
        c.ellipse("mid_architecture", fx_e, fy_e + 2.0, 1.8, 2.0, "#FFF4C4")
        c.ellipse("lit_night", fx_e, fy_e + 2.0, 2.2, 2.4, "#FFE89C", a=0.96)
    c.rect("mid_architecture", cx + 10, gy - 54, cw - 20, 54, "#241E1C")
    c.rect("mid_architecture", cx + 12, gy - 52, cw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", cx + 12, gy - 52, cw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, cx + 26, gy - 34, 24, 14, "#B86F3E", rx=1.4)
        for wx_b in (cx + 96, cx + 106, cx + 116):
            c.rect(layer_name, wx_b, gy - 32, 3.6, 12, "#345C3E")
    for lp_x in (cx + 46, cx + 114):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", cx + 12, gy - 14, cw - 24, 14, "#465C3E")
    c.rect("lit_night", cx + 12, gy - 14, cw - 24, 14, "#31422C", a=0.92)
    c.scalloped_awning("mid_architecture", cx + 4, gy - 68, cw - 8, 15, 10, "#465E3E", "#F8F0E0", "#1E261C")
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, 708, gy - 16, 20, 2.4, "#F4EEE2")
        c.rect(layer_name, 717, gy - 14, 2.0, 14, "#2A2E34")
        c.rect(layer_name, 712, gy - 1.5, 12, 1.8, "#2A2E34")

    # 2. Sage-Teal INDIE BOOK & VINYL Corner (x=802..954)
    vx, vw, vtop = 802.0, 152.0, 102.0
    c.rect("mid_architecture", vx, vtop, vw, gy - vtop, grad=lin_grad(vx, vtop, vx + vw, vtop, "#4E8284", "#345E62"))
    for fi in range(56):
        c.rect("mid_architecture", vx + 4 + ((fi * 29) % 142), vtop + 6 + ((fi * 17) % 124), 3.8, 1.3, "#78B2B4" if fi % 2 else "#224246", a=0.26)
    c.cornice_dentils("mid_architecture", vx - 2, vtop - 3, vw + 4, 6.2, "#F6EFE0", "#FFFFFF", "#244446")
    for wx in (vx + 18, vx + 86):
        c.rect("mid_architecture", wx - 5, vtop + 14, 4.5, 30, "#244446")
        c.rect("mid_architecture", wx + 38.5, vtop + 14, 4.5, 30, "#244446")
        c.rect("mid_architecture", wx, vtop + 14, 38, 30, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.4, vtop + 16.5, 33.2, 25, "#242A2E")
        c.rect("lit_night", wx + 3.0, vtop + 17.2, 32, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 18.5, vtop + 16.5, 1.0, 25, "#362820", a=0.88)
    c.rect("mid_architecture", vx + 10, gy - 54, vw - 20, 54, "#24201E")
    c.rect("mid_architecture", vx + 12, gy - 52, vw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", vx + 12, gy - 52, vw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for li, lcol in enumerate(["#D84E4E", "#E8B03C", "#7C4E94", "#4A8C62"]):
            c.rect(layer_name, vx + 22 + li * 16, gy - 32, 12.5, 12.5, lcol, a=0.90)
        c.rect(layer_name, vx + 100, gy - 50, 24, 36, "#2D4E52")
        c.rect(layer_name, vx + 103, gy - 46, 18, 22, "#FFE6A4", a=0.84)
    for lp_x in (vx + 46, vx + 82):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", vx + 12, gy - 14, vw - 24, 14, "#2A4A4C")
    c.rect("lit_night", vx + 12, gy - 14, vw - 24, 14, "#1E3638", a=0.92)
    c.scalloped_awning("mid_architecture", vx + 4, gy - 68, vw - 8, 15, 9, "#B84C46", "#F8F0E0", "#241414")


def _draw_palermo_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid Palermo cobblestone adoquines + scattered lavender jacaranda petals!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#BCB4AA", "#7E7A74"))
    for jy in (gy + 16, gy + 36, gy + 58, gy + 78):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#625E58", a=0.28)
    for i in range(740):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#565856" if i % 2 else "#9C948A"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    for pi in range(44):
        px_f = 18 + ((pi * 83) % 924)
        py_f = gy + 2 + ((pi * 17) % 24)
        c.ellipse("ground_surface", px_f, py_f, 2.1, 1.1, "#9B7EC8" if pi % 2 else "#C8B2E6", a=0.72)
    # Blooming violet Jacaranda & lush green Tipa street trees framing El Rosedal!
    c.botanical_tree(342, gy + 2, 116, 30, 20, "#4B3C78", "#6E56A4", "#9A7EC8", "#C8B2E6", "#544036", "#826A58", seed=13, bounce_glow=True)
    c.botanical_tree(618, gy + 2, 114, 29, 19, "#2E4A3E", "#466E50", "#689464", "#8CB67C", "#544036", "#826A58", seed=53, bounce_glow=True)
    for lx in (180, 360, 598):
        c.rect("near_street", lx - 1.8, 158, 3.6, gy - 156, "#243638")
        c.rect("near_street", lx - 5.2, 156, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 151, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 151, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 151, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_palermo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ar/buenos_aires/palermo",
        "Palermo",
        "El Rosedal Pergola · Soho Murals · Parrilla Café · Jacarandas",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_rosedal(c)
    _draw_left_mural_and_boutique(c)
    _draw_right_cafe_and_vinyl(c)
    _draw_palermo_promenade(c)
    return c.to_scene_dict()
