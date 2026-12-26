"""#045 Riverdale, The Bronx, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Wave Hill & Hudson Palisades plate (shard-02!):
  - Luminous Hudson Valley golden-apricot-periwinkle sunset w/ diagonal sun
    shafts, cumulus banks, well-dispersed Blue Hour stars, hawks & crescent moon
  - Sheer vertical basalt cliffs of THE PALISADES across shimmering Hudson
    River (layered amber/slate rock strata, autumn ridge crown, sailboat &
    distant Henry Hudson Bridge single steel-arch hint)
  - Iconic WAVE HILL white-columned garden pergola perched overlooking the
    Hudson (fieldstone plinths, heavy timber rafters draped in crimson/gold
    autumn vines, glowing festoon lights & slatted green lawn chairs)
  - Victorian white-framed glass conservatory wing + Tudor-Revival Riverdale
    fieldstone manor house (slate gable roof, brick chimney w/ smoke wisp,
    half-timbered gable, mullioned glowing windows & climbing autumn ivy)
  - Winding Hudson bluestone garden terrace w/ fine gravel border, terracotta
    aster urns, iron garden bench, lantern post, spoked touring bike, two
    soaring autumn maple/beech trees & scattered crimson-gold fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_palisades_and_hudson(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#6A6898", "#FFE0B4", 0.0, 0.86))
    c.rect("sky_haze", 0, 66, PLACE_VB_W, 96, grad=lin_grad(0, 66, 0, 162, "#E89674", "#FFDC9E", 0.0, 0.34))
    c.ellipse("sky_haze", 242, 146, 94, 94, grad=rad_grad(242, 146, 94, "#FFF7D4", "#FFA06A", 0.62, 0.0))
    for sx, sw, tilt, a0 in [(176, 42, -24, 0.14), (242, 68, 16, 0.14), (378, 52, 44, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(224, 24, 214, 3.6, "#FFE8CC", 0.32)
    c.cirrus_streak(678, 22, 224, 3.6, "#FCCCD2", 0.28)
    c.cumulus_bank(396, 46, 188, 18, "#827AA2", "#DA9690", "#FFE0B6", a=0.38, seed=11)
    c.cumulus_bank(792, 44, 178, 17, "#766E9A", "#CE8E8C", "#FCD8B4", a=0.32, seed=17)
    mx, my = 874.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(284, 54, 0.85), (312, 46, 0.65), (528, 42, 0.78)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#4A3A48", a=0.66)
    for i in range(28):
        sx = 34 + ((i * 223 + (i % 5) * 67 + 19) % 892)
        sy = 8 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 58)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.76 if i % 2 else 0.46)

    # Sheer vertical basalt cliffs of THE PALISADES across the Hudson River!
    c.path("far_horizon", f"M0,{wl}L0,118Q68,110,148,112Q252,102,366,110Q488,104,598,114L616,{wl}Z", grad=lin_grad(0, 102, 0, wl, "#74687A", "#484456"))
    # Vertical basalt columnar striations catching warm sunset amber rim
    for cx in range(18, 594, 24):
        w = 10 + (cx % 7)
        c.rect("far_horizon", cx, 114 + (cx % 9), w, wl - (114 + (cx % 9)), "#9E8484" if (cx // 24) % 2 else "#5A5268", a=0.44)
    # Autumn forest crown blanketing top rim of Palisades ridge
    for tx in range(8, 596, 18):
        col = "#B67446" if (tx // 18) % 3 == 0 else "#C89844" if (tx // 18) % 3 == 1 else "#546C42"
        c.ellipse("far_horizon", tx, 112 + (tx % 7), 11.5, 6.2, col, a=0.88)
    # Distant misty single-arch steel hint of Henry Hudson Bridge far left
    c.path("far_horizon", "M0,152Q52,130,104,152L104,156Q52,136,0,156Z", "#56586C", a=0.72)
    c.rect("far_horizon", 0, 144, 110, 2.2, "#46485A", a=0.74)

    # Calm shimmering Hudson River
    c.rect("mid_water", 0, wl, 620, gy - wl, grad=lin_grad(0, wl, 0, gy, "#2D6A8A", "#4898AE"))
    for i in range(12):
        c.wave_glint("mid_water", 242 + ((i * 11) % 15) - 7, wl + 3 + i * 4.4, 86 - i * 4.0, 1.8, "#FFE2B2", 0.54 - i * 0.036)
    for i in range(44):
        c.wave_glint("mid_water", 14 + ((i * 83) % 580), wl + 6 + ((i * 19) % 48), 10 + (i % 4) * 5, 1.1, "#C8F0F6", 0.28 + (i % 3) * 0.08)
    # Graceful distant sailboat gliding down Hudson
    c.poly("mid_water", [(138, 190), (154, 190), (152, 193), (140, 193)], "#FAF4EC", a=0.88)
    c.poly("mid_water", [(146, 189.5), (146, 174), (155, 189.5)], "#FFF2E2", a=0.88)


def _draw_wave_hill_pergola(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic white-columned WAVE HILL garden pergola framing the Palisades sunset (x=196..554)
    px0, px1, ptop = 204.0, 548.0, 140.0
    # Low stacked fieldstone balustrade linking pergola column plinths
    c.rect("mid_landmark", px0 - 6, gy - 14, (px1 - px0) + 12, 16, "#B6A896")
    for sx in range(int(px0) - 4, int(px1) + 4, 16):
        c.rect("mid_landmark", sx, gy - 12, 14, 12, "#CCC0AC" if (sx // 16) % 2 else "#9C8E7E", rx=1.8)
    # Crisp white Classical timber columns resting firmly on stone plinths
    for cx in range(int(px0), int(px1) + 1, 68):
        c.rect("mid_landmark", cx - 5.5, gy - 16, 11, 16, "#DDD2C0")
        c.rect("mid_landmark", cx - 3.6, ptop, 7.2, gy - 16 - ptop, "#F8F2E8")
        c.rect("mid_landmark", cx + 1.0, ptop, 2.6, gy - 16 - ptop, "#C8BEB2")
        c.rect("mid_landmark", cx - 5.5, ptop, 11, 3.6, "#EAE2D4")
    # Heavy white crossbeam pergola rafters + shadow band
    c.rect("mid_landmark", px0 - 14, ptop - 8, (px1 - px0) + 28, 9.0, "#F6F0E6")
    c.rect("mid_landmark", px0 - 12, ptop + 1.0, (px1 - px0) + 24, 2.8, "#8E8478", a=0.40)
    for rx in range(int(px0) - 8, int(px1) + 12, 18):
        c.rect("mid_landmark", rx, ptop - 15, 4.2, 8, "#EAE0D0")
    # Lush continuous scalloped autumn wisteria & grape vine canopy draped over white pergola!
    c.rect("mid_landmark", px0 - 6, ptop - 14, (px1 - px0) + 12, 8, "#2C4E36", rx=3.5, a=0.90)
    for vi in range(74):
        ang = vi * 2.39996
        vx = px0 - 4 + ((vi * 47 + (vi % 5) * 19) % 356)
        vy = ptop - 12 + math.sin(ang) * 5.2
        col = "#A63E34" if vi % 5 == 0 else "#C88436" if vi % 4 == 0 else "#325E3C" if vi % 2 else "#5A8242"
        c.ellipse("mid_landmark", vx, vy, 6.8 + (vi % 3) * 1.8, 4.4 + (vi % 2) * 1.4, col, a=0.92)
    # Softly trailing vine tendrils draping gracefully beneath pergola eaves
    for tx in (242, 310, 396, 466, 522):
        c.cable_quad("mid_landmark", tx, ptop - 4, tx + 6, ptop + 12, tx - 2, ptop + 24, 1.4, "#365E3C", steps=7)
        c.ellipse("mid_landmark", tx + 2, ptop + 15, 2.8, 2.2, "#C84A3E")
        c.ellipse("mid_landmark", tx - 1, ptop + 23, 2.4, 2.0, "#D89A3E")
    # Warm Edison festoon string lights tucked beneath pergola beams
    c.cable_quad("near_street", px0, ptop + 5, 376, ptop + 22, px1, ptop + 5, 1.0, "#342E38", steps=18, a=0.78)
    for fi in range(11):
        t = (fi + 0.5) / 11.0
        fx = (1 - t) ** 2 * px0 + 2 * (1 - t) * t * 376 + t**2 * px1
        fy = (1 - t) ** 2 * (ptop + 5) + 2 * (1 - t) * t * (ptop + 22) + t**2 * (ptop + 5)
        c.ellipse("near_street", fx, fy + 2.0, 1.9, 2.2, "#FFF0BA")
        c.ellipse("lit_night", fx, fy + 2.0, 2.4, 2.7, "#FFE89A", a=0.92)
        c.glow_halo(fx, fy + 2.0, 10, "#FFE496", "#F0A050", 0.22)
    # Iconic Wave Hill Adirondack slatted wooden lawn chairs (wide seat, fanned back, arms!)
    for ax in (254, 344, 444):
        c.poly("mid_landmark", [(ax + 2, gy - 12), (ax - 3, gy - 28), (ax + 7, gy - 28), (ax + 9, gy - 12)], "#2B5644")
        c.poly("mid_landmark", [(ax + 6, gy - 14), (ax + 22, gy - 17), (ax + 22, gy - 13), (ax + 6, gy - 11)], "#3A6E56")
        c.rect("mid_landmark", ax + 4, gy - 20, 17, 2.4, "#528E70")  # flat wooden armrest
        c.rect("mid_landmark", ax + 17, gy - 18, 2.4, 8, "#264A3A")
        c.rect("mid_landmark", ax + 6, gy - 13, 2.4, 5, "#264A3A")


def _draw_conservatory_and_manor(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Victorian White-Framed Wave Hill Glass Conservatory Wing (x=592..704)
    gx, gw, gtop = 592.0, 112.0, 152.0
    c.rect("mid_architecture", gx, gtop, gw, gy - gtop, "#C8E4E6", a=0.90)
    c.rect("lit_night", gx + 4, gtop + 4, gw - 8, gy - gtop - 22, "#FFE09E", a=0.68)
    c.rect("mid_architecture", gx, gy - 22, gw, 22, "#B8A896")  # fieldstone kneewall
    c.path("mid_architecture", f"M{gx - 4},{gtop}Q{gx + gw * 0.5},{gtop - 30},{gx + gw + 4},{gtop}Z", "#E2F2F4", a=0.92)
    c.path("lit_night", f"M{gx},{gtop}Q{gx + gw * 0.5},{gtop - 24},{gx + gw},{gtop}Z", "#FFD88E", a=0.52)
    # Crisp white Victorian glazing mullions + warm interior fern silhouettes!
    # Ornate white Victorian cresting ridge finial + richer interior fern/palm silhouettes
    c.rect("mid_architecture", gx + 20, gtop - 18, gw - 40, 2.2, "#FAF6F0")
    for fx in range(int(gx) + 24, int(gx + gw) - 22, 10):
        c.ellipse("mid_architecture", fx, gtop - 19, 1.8, 2.4, "#F8F4EE")
    for mx in range(int(gx), int(gx + gw) + 1, 14):
        c.rect("mid_architecture", mx, gtop, 2.0, gy - gtop - 22, "#F8F4EE")
        c.rect("lit_night", mx, gtop, 2.0, gy - gtop - 22, "#4E423E", a=0.45)
    for px in (gx + 22, gx + 54, gx + 86):
        for ang in (-0.65, -0.32, 0.0, 0.32, 0.65):
            c.path("mid_architecture", f"M{px},{gy - 22}Q{px + math.sin(ang) * 16},{gy - 50},{px + math.sin(ang) * 20},{gy - 54}Q{px + math.sin(ang) * 6},{gy - 36},{px},{gy - 22}Z", "#2E6A4C", a=0.82)
            c.path("lit_night", f"M{px},{gy - 22}Q{px + math.sin(ang) * 16},{gy - 50},{px + math.sin(ang) * 20},{gy - 54}Q{px + math.sin(ang) * 6},{gy - 36},{px},{gy - 22}Z", "#264838", a=0.34)
    c.rect("mid_architecture", gx, gtop + 28, gw, 2.0, "#F8F4EE")
    c.rect("mid_architecture", gx - 4, gtop - 2, gw + 8, 4.0, "#FAF6F0")

    # 2. Tudor-Revival Riverdale Fieldstone Manor House (x=704..960)
    mx, mw, top = 704.0, 256.0, 128.0
    c.rect("mid_architecture", mx, top, mw, gy - top, grad=lin_grad(mx, top, mx + mw, top, "#DFCBB0", "#B49C84"))
    # 240 staggered weathered fieldstone flecks across manor facade
    for si in range(240):
        sx = mx + 4 + ((si * 37 + (si // 11) * 13) % 246)
        sy = top + 6 + ((si * 17 + (si // 13) * 7) % 94)
        c.rect("mid_architecture", sx, sy, 6.8, 3.2, "#EFE2CC" if si % 4 == 0 else "#96826E" if si % 3 == 0 else "#C8B296", rx=1.0, a=0.50)
    # Steep dark-slate Tudor roof w/ subtle shingle texture flecks + half-timbered gable
    c.poly("mid_architecture", [(mx - 10, top + 2), (mx + 56, 74), (mx + 196, 74), (mx + mw + 10, top + 2)], "#3E4454")
    for si in range(36):
        sx = mx + 12 + ((si * 41) % 232)
        sy = 84 + ((si * 13) % 38)
        c.rect("mid_architecture", sx, sy, 9.0, 2.2, "#545C6E" if si % 2 else "#2C3240", a=0.45)
    c.poly("mid_architecture", [(mx + 62, top), (mx + 122, 68), (mx + 182, top)], "#F2E6D2")
    for tx in (mx + 88, mx + 122, mx + 156):
        c.rect("mid_architecture", tx, 78 + abs(tx - (mx + 122)) * 0.85, 3.2, top - (78 + abs(tx - (mx + 122)) * 0.85), "#4A342A")
    c.rect("mid_architecture", mx + 72, top - 16, 100, 3.2, "#4A342A")
    # Brick chimney w/ soft curling watercolor woodsmoke
    c.rect("mid_architecture", mx + 198, 56, 20, 42, "#8E4438")
    c.rect("mid_architecture", mx + 195, 52, 26, 5, "#6E3028")
    for si, (ox, oy, r) in enumerate([(208, 44, 6), (218, 35, 8), (232, 26, 10)]):
        c.ellipse("sky_haze", mx + ox, oy, r, r * 0.65, "#F6E8E2", a=0.34 - si * 0.08)
    # Warm glowing leaded casement windows (clear of lamp & right maple!) & arched doorway
    for wx, wy, ww, wh in [(mx + 106, 98, 32, 22), (mx + 20, 146, 34, 28), (mx + 168, 146, 34, 28)]:
        c.rect("mid_architecture", wx - 2, wy - 2, ww + 4, wh + 4, "#4A342A")
        c.rect("mid_architecture", wx, wy, ww, wh, "#323848")
        c.rect("lit_night", wx + 1, wy + 1, ww - 2, wh - 2, "#FFCA7A", a=0.78)
        # Subtle warm interior drapery edges & leaded casement crossbars
        c.rect("lit_night", wx + 1, wy + 1, 5.2, wh - 2, "#9A5E40", a=0.46)
        c.rect("lit_night", wx + ww - 6.2, wy + 1, 5.2, wh - 2, "#9A5E40", a=0.46)
        c.rect("mid_architecture", wx + ww * 0.5 - 0.8, wy, 1.6, wh, "#4A342A")
        c.rect("mid_architecture", wx, wy + wh * 0.46, ww, 1.4, "#4A342A")
        c.rect("lit_night", wx + ww * 0.5 - 0.8, wy, 1.6, wh, "#3E2C26", a=0.72)
        c.rect("lit_night", wx, wy + wh * 0.46, ww, 1.4, "#3E2C26", a=0.68)
    # Arched manor doorway w/ radial stone voussoirs, iron handle & organic sprawling Boston ivy!
    c.arch_win("mid_architecture", mx + 95, 173, 54, gy - 173, "#8E7A66")
    for vi in range(7):
        ang = math.pi * (0.10 + vi * 0.13)
        c.ellipse("mid_architecture", mx + 122 - math.cos(ang) * 26.5, 198 - math.sin(ang) * 25.0, 3.2, 2.4, "#EFE2CC" if vi % 2 else "#B49C84")
    c.arch_win("mid_architecture", mx + 101, 179, 42, gy - 179, "#4C3428")
    c.arch_win("lit_night", mx + 105, 183, 34, gy - 183, "#FFBE68", a=0.76)
    c.rect("lit_night", mx + 121, 183, 2.0, gy - 183, "#3C2A22", a=0.72)
    c.cable_quad("mid_architecture", mx + 228, gy - 6, mx + 216, 180, mx + 246, top + 8, 1.5, "#3E2E26", steps=10)
    for bi in range(44):
        ang = bi * 2.39996
        bx = mx + 230 + math.cos(ang) * (6 + (bi % 7) * 2.8)
        by = top + 10 + ((bi * 19 + (bi % 3) * 11) % 108)
        col = "#AC3630" if bi % 4 == 0 else "#CE8438" if bi % 3 == 0 else "#34643E"
        c.ellipse("mid_architecture", bx, by, 2.6 + (bi % 2) * 1.1, 2.2 + (bi % 3) * 0.6, col, a=0.90)


def _draw_terrace_trees_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sun-warmed Hudson bluestone garden terrace w/ fine gravel border (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D6CEC2", "#A8A096"))
    # Organic winding gravel strip bordering bluestone flagstones
    c.path("ground_surface", f"M0,{gy + 58}Q260,{gy + 46},520,{gy + 60}Q760,{gy + 72},960,{gy + 54}L960,{gy + 88}L0,{gy + 88}Z", "#C2B8AA", a=0.66)
    # Irregular hand-laid Hudson bluestone slabs (non-brick pattern!)
    for row, ry in enumerate((gy + 6, gy + 28)):
        rx = 8 + (row * 26)
        while rx < 940:
            sw = 38 + ((rx * 13 + row * 17) % 36)
            col = "#B6B8BE" if (rx // 40 + row) % 3 == 0 else "#C4BEB4" if (rx // 40) % 2 else "#9EA2AA"
            c.rect("ground_surface", rx, ry, sw, 17.5, col, rx=2.6, a=0.62)
            rx += sw + 5
    # 680 fine bluestone mica & gravel flecks
    for i in range(680):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, "#F6F0E6" if i % 3 else "#7A746E", a=0.34 if i % 2 else 0.24)

    # Terracotta urns overflowing w/ purple autumn asters & ornamental grasses
    for px in (188, 566, 790):
        c.poly("ground_surface", [(px - 8, gy - 11), (px + 8, gy - 11), (px + 6, gy + 5), (px - 6, gy + 5)], "#C46A52")
        c.rect("ground_surface", px - 9, gy - 13, 18, 2.8, "#DE8268")
        for ang in (-0.7, -0.3, 0.1, 0.5):
            c.beam("ground_surface", px, gy - 12, px + math.sin(ang) * 12, gy - 26 + abs(ang) * 6, 1.4, "#5E7C48")
        for ax, ay in [(px - 5, gy - 20), (px + 4, gy - 22), (px, gy - 26)]:
            c.ellipse("ground_surface", ax, ay, 2.8, 2.4, "#8E64B2")
            c.ellipse("ground_surface", ax, ay, 0.9, 0.9, "#F6D468")

    # Classic dark-iron & green-wood Wave Hill garden bench
    bx, by = 374.0, gy + 14
    c.ellipse("ground_surface", bx + 26, by + 6, 28, 3.2, "#7C7670", a=0.28)
    c.rect("ground_surface", bx, by - 14, 52, 3.2, "#2F5842")
    c.rect("ground_surface", bx, by - 9, 52, 3.2, "#3E6E52")
    c.rect("ground_surface", bx - 1, by - 3, 54, 3.4, "#2A4C38")
    for lx in (bx + 5, bx + 45):
        c.rect("ground_surface", lx, by - 15, 2.8, 21, "#2A2C36")

    # Spoked sage touring bicycle parked by conservatory terrace
    cx, cy = 636.0, gy + 12
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#D6CEC2")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#4A7C62")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#4A7C62")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#4A7C62")
    c.ellipse("ground_surface", cx - 3, cy - 12, 4.2, 1.8, "#7E4E34")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)

    # Vintage black garden lantern post casting warm conical pool at Blue Hour
    # (778 sits cleanly on the stone pier between left manor window & arched door!)
    for lx in (176, 578, 778):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.ellipse("near_street", lx, 162, 4.6, 5.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.2, 5.8, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)

    # Two soaring Riverdale autumn maple & copper-beech trees + fallen crimson/gold leaves!
    c.botanical_tree(78, gy + 2, 138, 44, 36, "#58342A", "#9E4C36", "#DC7844", "#F2A856", "#42322E", "#6E5248", seed=12, bounce_glow="#FFE09C")
    c.botanical_tree(946, gy + 2, 130, 34, 30, "#464C34", "#84783A", "#C89844", "#E6BE58", "#42322E", "#6A564C", seed=21, bounce_glow="#FFE09C")
    for li in range(84):
        ang = li * 2.39996
        base = 76 if li < 42 else 906
        fx = base + math.cos(ang) * (12 + (li % 11) * 5.2)
        fy = gy + 16 + math.sin(ang) * 11.0
        c.ellipse("ground_surface", fx, fy, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.80)


def build_riverdale() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/bronx/riverdale",
        "Riverdale",
        "Wave Hill Pergola · Hudson Palisades · Conservatory · Autumn Maples",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_palisades_and_hudson(c)
    _draw_wave_hill_pergola(c)
    _draw_conservatory_and_manor(c)
    _draw_terrace_trees_and_props(c)
    return c.to_scene_dict()
