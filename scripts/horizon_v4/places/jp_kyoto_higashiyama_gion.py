"""#006 Kyoto · Higashiyama · Gion, Japan — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Kawase Hasui woodblock-print editorial craft
matching #001 Williamsburg, #002 Midtown, #003 Park Slope, #004 Lauterbrunnen & #005 Marrakech:
  - Soft sakura-apricot sunset shafts, layered cumulus/cirrus, drifting swallows & mist veils
  - Distant snow-capped Mt. Fuji + 3 misty cedar-crested Higashiyama mountain ridges
  - Hero 5-story Yasaka Pagoda (Hokan-ji): kawara swept roofs w/ onigawara ridge finials,
    ribbed tile highlights, carved tokyo brackets, vermilion balustrades (preserved night-safe!),
    wind-bells, ornate gilded sorin spire, Blue-Hour uplights & stepped mossy torii shrine path
  - Authentic Hanamikoji machiya & ochaya teahouses: yakisugi cedar planking, ochre juraku
    plaster, individual kawara roof-tile courses & onigawara caps, curved slatted bamboo
    inuyarai barriers, koshi latticework, glowing shoji screens w/ pendants & sudare blinds,
    dyed noren kamon crests, komafuda nameplates, crimson tea bench & glowing chochin lanterns
  - Signature Kyoto botanicals: 2 sculpted weeping cherry (shidarezakura) trees, crimson
    Japanese maple (momiji) tufts by the torii, delicate weeping willow (yanagi) drapes & bamboo
  - Organic Shirakawa canal (Taiko-bashi vermilion bridge w/ reflections, koi, floating sakura)
    bordered by hand-laid ishidatami granite flagstones, moss-tucked joints, raked gravel,
    tobi-ishi stepping stones, granite curb gutter & glowing toro/andon lanterns
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _chochin_lantern(c: PlaceSceneCanvas, cx: float, cy: float, s: float = 1.0, body_col: str = "#C8423A") -> None:
    rx, ry = 5.4 * s, 7.6 * s
    c.rect("near_street", cx - 0.5, cy - ry - 7 * s, 1.0, 6.5 * s, "#2C201C")
    c.ellipse("near_street", cx, cy, rx, ry, grad=lin_grad(cx - rx, cy - ry, cx + rx, cy + ry, mix(body_col, "#FFD8B0", 0.35), mix(body_col, "#3E1414", 0.32)))
    for ry_off in (-0.45, 0.0, 0.45):
        rw = rx * math.sqrt(max(0.1, 1.0 - ry_off * ry_off))
        c.rect("near_street", cx - rw, cy + ry_off * ry - 0.4, rw * 2, 0.85, "#4E1E1A", a=0.45)
    c.rect("near_street", cx - 3.0 * s, cy - ry - 1.2 * s, 6.0 * s, 2.2 * s, "#2A1E1B", rx=0.6)
    c.rect("near_street", cx - 2.8 * s, cy + ry - 1.0 * s, 5.6 * s, 2.0 * s, "#2A1E1B", rx=0.6)
    c.rect("near_street", cx - 0.6 * s, cy + ry + 1.0 * s, 1.2 * s, 4.2 * s, "#8E2824")
    c.glow_halo(cx, cy, 19 * s, "#FFE4A6", "#E86832", 0.68)
    c.ellipse("lit_night", cx, cy, rx * 0.94, ry * 0.94, grad=rad_grad(cx, cy, ry * 1.1, "#FFF2C2", body_col, 0.96, 0.88))
    for ry_off in (-0.45, 0.0, 0.45):
        rw = rx * 0.92 * math.sqrt(max(0.1, 1.0 - ry_off * ry_off))
        c.rect("lit_night", cx - rw, cy + ry_off * ry - 0.4, rw * 2, 0.85, "#4E1E1A", a=0.58)
    c.rect("lit_night", cx - 0.4, cy - 2.2 * s, 0.8, 4.4 * s, "#3A1814", a=0.50)  # calligraphy brush stroke
    c.rect("lit_night", cx - 3.0 * s, cy - ry - 1.2 * s, 6.0 * s, 2.2 * s, "#2A1E1B", rx=0.6)
    c.rect("lit_night", cx - 2.8 * s, cy + ry - 1.0 * s, 5.6 * s, 2.0 * s, "#2A1E1B", rx=0.6)


def _sakura_bough_cloud(c: PlaceSceneCanvas, layer: str, cx: float, cy: float, w: float, h: float, col: str, seed: int) -> None:
    n = 7
    pts = [(cx + math.cos(i / n * math.tau) * w * 0.5 * (0.86 + 0.16 * math.sin(i * 2.3 + seed)), cy + math.sin(i / n * math.tau) * h * 0.5 * (0.82 + 0.18 * math.cos(i * 1.9 + seed * 1.3))) for i in range(n)]
    parts = [f"M{_r(pts[0][0])},{_r(pts[0][1])}"]
    for i in range(n):
        p0, p1 = pts[i], pts[(i + 1) % n]
        mx, my = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5
        nx, ny = mx - cx, my - cy
        dist = max(1.0, math.hypot(nx, ny))
        bump = 8.0 + ((i * 7 + seed * 3) % 5)
        parts.append(f"Q{_r(mx + nx / dist * bump)},{_r(my + ny / dist * bump)},{_r(p1[0])},{_r(p1[1])}")
    parts.append("Z")
    c.path(layer, "".join(parts), fill=col)


def _sakura_tree(c: PlaceSceneCanvas, bx: float, by: float, h: float, lean: float, seed: int) -> None:
    tx, ty = bx + lean, by - h
    c.ellipse("ground_surface", bx + lean * 0.35 + 10, by + 3, 46, 7.5, "#3E2A34", a=0.22)
    c.path("near_street", f"M{_r(bx - 6.0)},{_r(by + 2)}Q{_r(bx - 9)},{_r(by - h * 0.44)},{_r(tx - 2.6)},{_r(ty + 4)}L{_r(tx + 3.2)},{_r(ty + 4)}Q{_r(bx + 4.5)},{_r(by - h * 0.44)},{_r(bx + 7.0)},{_r(by + 2)}Z", fill="#3B2928")
    for x1, y1, th, col in [(-32, -14, 4.6, "#4A3432"), (34, -12, 4.2, "#402C2A"), (-48, -2, 2.6, "#4A3432"), (48, 2, 2.4, "#402C2A"), (-12, -26, 2.8, "#3B2928")]:
        c.beam("near_street", tx, ty + 8, tx + x1, ty + y1, th, col)
    for ox, oy, bw, bh, col, s_off in [(-32, -4, 54, 28, "#A96378", 0), (32, -2, 56, 28, "#9E586E", 1), (0, -12, 76, 36, "#C2758A", 2), (-22, -16, 56, 28, "#E29CAE", 3), (20, -15, 52, 26, "#DA92A6", 4), (-8, -25, 56, 26, "#F6C4D0", 5), (14, -23, 40, 20, "#FCE0E6", 6)]:
        _sakura_bough_cloud(c, "near_street", tx + ox, ty + oy, bw, bh, col, seed + s_off)
    c.beam("near_street", tx - 12, ty - 4, tx - 26, ty - 14, 1.8, "#3F2B2A")
    c.beam("near_street", tx + 10, ty - 6, tx + 24, ty - 16, 1.6, "#3F2B2A")
    for i in range(8):
        side = -1 if i % 2 == 0 else 1
        sx, sy = tx - 40 + i * 11.4, ty - 2 + ((i * 5 + seed * 3) % 8)
        drop = 18 + ((i * 11 + seed * 7) % 20)
        cx1, ex = sx + side * (5 + (i % 3) * 3), sx + side * (9 + (i % 3) * 4)
        for bi in range(4):
            t = bi / 3.0
            px = (1 - t) ** 2 * sx + 2 * (1 - t) * t * cx1 + t * t * ex
            c.ellipse("near_street", px, sy + t * drop, 3.6 - t * 1.4, 2.3 - t * 0.8, ["#F6C2CE", "#FCE0E6", "#E294A8"][(i + bi + seed) % 3], a=0.90)
    for i in range(18):
        c.ellipse("near_street", tx - 40 + ((i * 19 + seed * 11) % 80), ty - 31 + ((i * 13 + seed * 7) % 24), 2.4, 1.4, "#FFF4F6" if i % 2 == 0 else "#F6B4C4", a=0.88)


def _willow_tree(c: PlaceSceneCanvas, bx: float, by: float) -> None:
    """Shirakawa-inspired weeping willow (yanagi) draping over canal boulder clear of shoji glow."""
    tx, ty = bx + 10.0, by - 82.0
    c.path("near_street", f"M{_r(bx - 3.6)},{_r(by + 2)}Q{_r(bx + 1)},{_r(by - 42)},{_r(tx - 1.8)},{_r(ty)}L{_r(tx + 2.2)},{_r(ty)}Q{_r(bx + 6)},{_r(by - 42)},{_r(bx + 4.2)},{_r(by + 2)}Z", fill="#4A3E36")
    for ox, oy, bw, bh, col in [(-10, 0, 32, 16, "#4A6E4E"), (8, -4, 30, 15, "#5C845A"), (-2, -9, 24, 13, "#7BA46C")]:
        _sakura_bough_cloud(c, "near_street", tx + ox, ty + oy, bw, bh, col, 9)
    for i in range(9):
        sx = tx - 20 + i * 5.2
        drop = 28 + ((i * 13) % 22)
        for bi in range(5):
            t = bi / 4.0
            c.ellipse("near_street", sx + math.sin(t * 2.5 + i) * 2.8, ty + 4 + t * drop, 2.0 - t * 0.5, 3.6 - t * 0.7, ["#4A7250", "#6B9662", "#88B070"][(i + bi) % 3], a=0.88)


def _toro_stone_lantern(c: PlaceSceneCanvas, cx: float, by: float) -> None:
    c.ellipse("ground_surface", cx + 2, by + 2, 16, 4.0, "#34282E", a=0.28)
    c.rect("near_street", cx - 10, by - 5, 20, 5, "#6E6A66", rx=1.2)
    c.ellipse("near_street", cx - 7, by - 4.5, 4.5, 2.0, "#4F7046", a=0.85)
    c.rect("near_street", cx - 4.2, by - 25, 8.4, 20, grad=lin_grad(cx - 4.2, by - 25, cx + 4.2, by - 5, "#9A968E", "#64625E"))
    c.poly("near_street", [(cx - 10.5, by - 28), (cx + 10.5, by - 28), (cx + 6.5, by - 24), (cx - 6.5, by - 24)], "#8C8880")
    c.rect("near_street", cx - 7.0, by - 40, 14.0, 12.0, "#6E6A64", rx=0.6)
    c.rect("near_street", cx - 4.2, by - 38, 8.4, 8.0, "#EED8A2", rx=0.4)
    c.path("near_street", f"M{_r(cx - 15)},{_r(by - 39.5)}Q{_r(cx - 9)},{_r(by - 45)},{_r(cx)},{_r(by - 49)}Q{_r(cx + 9)},{_r(by - 45)},{_r(cx + 15)},{_r(by - 39.5)}Z", grad=lin_grad(cx - 14, by - 49, cx + 14, by - 39, "#ABA69E", "#686460"))
    c.ellipse("near_street", cx, by - 51, 3.0, 3.6, "#9A968E")
    c.glow_halo(cx, by - 34, 26, "#FFE6A8", "#E88A38", 0.58)
    c.rect("lit_night", cx - 4.2, by - 38, 8.4, 8.0, grad=rad_grad(cx, by - 34, 6, "#FFF8D0", "#F4A642", 0.98, 0.88), rx=0.4)
    c.rect("lit_night", cx - 0.5, by - 38, 1.0, 8.0, "#4E4640", a=0.78)
    c.ellipse("lit_night", cx, by - 26.0, 8.5, 2.0, "#FFE4A0", a=0.38)
    c.ellipse("lit_night", cx, by + 4, 34, 9.0, grad=rad_grad(cx, by + 4, 34, "#FFE096", "#E88838", 0.34, 0.0))


def _draw_sky_and_higashiyama(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 166, grad=lin_grad(0, 68, 0, 224, "#F6B4B4", "#FEE4C8", 0.0, 0.58))
    c.ellipse("sky_haze", 510, 152, 336, 100, grad=rad_grad(510, 152, 336, "#FFF0D6", "#EA9EA0", 0.46, 0.0))
    # Soft sakura-gold diagonal sunset shafts fanning across Yasaka Pagoda & Mt. Fuji
    c.poly("sky_haze", [(384, 0), (546, 0), (620, 232), (434, 232)], grad=lin_grad(465, 0, 520, 232, "#FFE6BE", "#FFE6BE", 0.13, 0.0))
    c.poly("sky_haze", [(596, 0), (710, 0), (790, 232), (656, 232)], grad=lin_grad(654, 0, 720, 232, "#FFDCC0", "#FFDCC0", 0.09, 0.0))
    for cx, cy, cw, ch, col, al in [(196, 26, 178, 4.2, "#FFE6DA", 0.32), (638, 22, 168, 4.0, "#FCDED6", 0.28), (420, 42, 128, 3.0, "#FFF0E4", 0.24)]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(154, 58, 212, 26, "#A696AE", "#D49EA8", "#FCE4D0", a=0.46, seed=2)
    c.cumulus_bank(776, 54, 228, 28, "#9E90AA", "#CC98A4", "#FAE0CC", a=0.42, seed=7)
    for bx, by, bs in [(344, 62, 0.85), (366, 52, 0.72), (618, 56, 0.80), (638, 48, 0.65), (274, 48, 0.74)]:
        c.path("sky_haze", f"M{bx - 6 * bs},{by}Q{bx - 3 * bs},{by - 3.6 * bs},{bx},{by - 0.5 * bs}Q{bx + 3 * bs},{by - 3.6 * bs},{bx + 6 * bs},{by}Q{bx + 2.5 * bs},{by - 1.8 * bs},{bx},{by + 1.0 * bs}Q{bx - 2.5 * bs},{by - 1.8 * bs},{bx - 6 * bs},{by}Z", fill="#483A4E", a=0.50)

    # Distant snow-capped Mt. Fuji silhouette
    fx, fy = 578.0, 96.0
    c.path("far_horizon", f"M{fx - 156},{gy}Q{fx - 64},{gy - 52},{fx - 20},{fy}L{fx + 20},{fy}Q{fx + 64},{gy - 52},{fx + 156},{gy}Z", grad=lin_grad(fx - 96, fy, fx + 96, gy, "#A8A0BE", "#6E6A8E"))
    c.path("far_horizon", f"M{fx - 20},{fy}L{fx + 20},{fy}Q{fx + 33},{fy + 18},{fx + 48},{fy + 31}L{fx + 25},{fy + 22}L{fx + 9},{fy + 34}L{fx - 8},{fy + 23}L{fx - 26},{fy + 33}L{fx - 46},{fy + 29}Q{fx - 31},{fy + 16},{fx - 20},{fy}Z", fill="#FAF2F4", a=0.88)
    c.poly("far_horizon", [(fx, fy), (fx + 20, fy), (fx + 48, fy + 31), (fx + 25, fy + 22), (fx + 9, fy + 34), (fx + 3, fy + 16)], "#C8CCE0", a=0.58)
    # 3 misty layered Higashiyama cedar ridges + atmospheric fog veils + scalloped cedar crests!
    c.path("far_horizon", f"M0,{gy}Q140,118,318,150Q488,124,672,162Q820,126,960,148L960,{gy}Z", fill="#7D8596", a=0.72)
    c.rect("far_horizon", 0, 148, PLACE_VB_W, 44, grad=lin_grad(0, 148, 0, 192, "#FCE2D8", "#FCE2D8", 0.0, 0.30))
    c.path("far_horizon", f"M0,{gy}Q192,140,420,174Q640,146,960,168L960,{gy}Z", fill="#506264", a=0.82)
    c.rect("far_horizon", 0, 170, PLACE_VB_W, 28, grad=lin_grad(0, 170, 0, 198, "#F8EAE2", "#F8EAE2", 0.0, 0.18))
    c.path("far_horizon", f"M0,{gy}Q260,162,564,192Q780,158,960,188L960,{gy}Z", fill="#3A504E", a=0.88)
    # Soft misty 2-tier scalloped Kyoto sugi cedar silhouettes cresting near ridge (zero flat cones!)
    for tx_c, ty_c, th_c in [(346, 180, 18), (374, 174, 22), (434, 176, 20), (528, 178, 19), (558, 172, 22), (618, 178, 20)]:
        _sakura_bough_cloud(c, "far_horizon", tx_c, ty_c - th_c * 0.35, 22, th_c * 0.9, "#2D4242", tx_c)
        _sakura_bough_cloud(c, "far_horizon", tx_c - 2, ty_c - th_c * 0.65, 14, th_c * 0.55, "#3E5856", tx_c + 3)


def _draw_yasaka_pagoda(c: PlaceSceneCanvas) -> None:
    gy, px = c.ground_y, 478.0
    c.poly("lit_night", [(px - 36, gy), (px - 8, gy), (px - 18, gy - 140), (px - 44, gy - 140)], grad=lin_grad(px - 24, gy, px - 24, gy - 140, "#FFDC94", "#E88A38", 0.30, 0.0))
    c.poly("lit_night", [(px + 8, gy), (px + 36, gy), (px + 44, gy - 140), (px + 18, gy - 140)], grad=lin_grad(px + 24, gy, px + 24, gy - 140, "#FFDC94", "#E88A38", 0.28, 0.0))
    c.rect("mid_landmark", px - 38, gy - 14, 76, 14, grad=lin_grad(px - 38, gy - 14, px + 38, gy, "#969086", "#5E5A56"))
    tiers = [(gy - 46, 30, 56, 32), (gy - 78, 26, 49, 28), (gy - 108, 22, 43, 25), (gy - 135, 18, 37, 22), (gy - 160, 14, 31, 19)]
    for idx, (top_y, core_hw, eave_hw, story_h) in enumerate(tiers):
        c.rect("mid_landmark", px - core_hw, top_y, core_hw * 2, story_h, grad=lin_grad(px - core_hw, top_y, px + core_hw, top_y, "#4C342B", "#2B1E1A"))
        c.rect("mid_landmark", px - core_hw + 5, top_y + 4, core_hw * 2 - 10, story_h - 6, "#EAE0CC", a=0.80)
        for col_f in (-0.7, -0.25, 0.25, 0.7):
            c.rect("mid_landmark", px + core_hw * col_f - 1.2, top_y + 2, 2.4, story_h - 2, "#3A241E")
        c.rect("lit_night", px - 7, top_y + 8, 14, story_h - 15, "#FFDC94", a=0.58 if idx % 2 == 0 else 0.36, rx=0.6)
        c.rect("lit_night", px - 0.6, top_y + 8, 1.2, story_h - 15, "#3A241E", a=0.82)
        c.rect("lit_night", px - 7, top_y + story_h * 0.5, 14, 1.0, "#3A241E", a=0.76)
        # Vermilion lacquer balustrade preserved crisp BOTH day & Blue Hour!
        for lyr in ("mid_landmark", "lit_night"):
            c.rect(lyr, px - core_hw - 3, top_y + story_h - 7, (core_hw + 3) * 2, 2.5, "#B83B32" if lyr == "mid_landmark" else "#9E3028")
            c.rect(lyr, px - core_hw - 2, top_y + story_h - 4, (core_hw + 2) * 2, 1.7, "#8A2822")
        for br in range(-core_hw + 4, core_hw - 2, 8):
            c.rect("mid_landmark", px + br, top_y + 2.2, 3.0, 2.8, "#38241C", a=0.85)
        c.rect("mid_landmark", px - core_hw - 2, top_y, (core_hw + 2) * 2, 3.6, "#1E1414", a=0.42)
        ry_base, ry_peak = top_y + 2.5, top_y - 11.5 + idx * 0.4
        c.path("mid_landmark", f"M{_r(px - eave_hw)},{_r(ry_base - 4)}Q{_r(px - eave_hw * 0.62)},{_r(ry_base + 1)},{_r(px - core_hw * 0.86)},{_r(ry_peak)}L{_r(px + core_hw * 0.86)},{_r(ry_peak)}Q{_r(px + eave_hw * 0.62)},{_r(ry_base + 1)},{_r(px + eave_hw)},{_r(ry_base - 4)}Q{_r(px + eave_hw * 0.55)},{_r(ry_base + 4)},{_r(px)},{_r(ry_base + 3)}Q{_r(px - eave_hw * 0.55)},{_r(ry_base + 4)},{_r(px - eave_hw)},{_r(ry_base - 4)}Z", grad=lin_grad(px - eave_hw, ry_peak, px + eave_hw, ry_base + 4, "#5E6874", "#323A44"))
        c.path("mid_landmark", f"M{_r(px - eave_hw + 2)},{_r(ry_base - 3.5)}Q{_r(px - eave_hw * 0.6)},{_r(ry_base - 0.5)},{_r(px - core_hw * 0.86)},{_r(ry_peak + 0.5)}L{_r(px - core_hw * 0.35)},{_r(ry_peak + 1.5)}Q{_r(px - eave_hw * 0.4)},{_r(ry_base - 1)},{_r(px - eave_hw + 2)},{_r(ry_base - 3.5)}Z", fill="#8D99A6", a=0.48)
        # Decorative onigawara corner ridge finials & bronze furin wind-bells!
        for side in (-1, 1):
            ex = px + side * (eave_hw - 1.5)
            c.poly("mid_landmark", [(ex - 2, ry_base - 4), (ex, ry_base - 7.5), (ex + 2, ry_base - 4)], "#7A8694")
            c.rect("mid_landmark", px + side * (eave_hw - 3.6) - 0.7, ry_base - 1, 1.4, 3.8, "#C9A258")
    # Ornate bronze sōrin spire
    spire_base = gy - 170
    c.rect("mid_landmark", px - 5.5, spire_base - 4, 11.0, 5.0, "#4E4A44")
    c.rect("mid_landmark", px - 1.4, spire_base - 44, 2.8, 41, "#B89852")
    for r_i in range(9):
        c.rect("mid_landmark", px - 4.4, spire_base - 12 - r_i * 3.0, 8.8, 1.5, "#D6B868", rx=0.5)
    c.ellipse("mid_landmark", px, spire_base - 45, 3.4, 4.2, "#E8CE82")
    c.glow_halo(px, spire_base - 42, 18, "#FFE8A8", "#E8A23C", 0.50)

    # Mossy hillside vermilion torii path + crimson Japanese maple (momiji) clusters!
    tx, ty = 398.0, gy - 98
    c.path("mid_landmark", f"M{_r(tx - 40)},{_r(gy - 18)}Q{_r(tx)},{_r(gy - 84)},{_r(tx + 40)},{_r(gy - 18)}Z", fill="#445C4E", a=0.92)
    c.poly("mid_landmark", [(tx - 15.5, ty + 32), (tx - 12.5, ty + 32), (tx - 11, ty + 62), (tx - 16, ty + 62)], "#68645E", a=0.86)
    c.poly("mid_landmark", [(tx + 12.5, ty + 32), (tx + 15.5, ty + 32), (tx + 16, ty + 62), (tx + 11, ty + 62)], "#585450", a=0.86)
    for st in range(6):
        c.rect("mid_landmark", tx - 13 + st * 0.4, ty + 32 + st * 5.2, 26 - st * 0.8, 3.0, "#A29E96" if st % 2 == 0 else "#86827A", rx=0.6)
    c.ellipse("lit_night", tx, ty + 58, 16, 5.0, grad=rad_grad(tx, ty + 58, 16, "#FFE09E", "#E88E38", 0.34, 0.0))
    for mx_m, my_m, col in [(tx - 24, ty + 46, "#B84034"), (tx + 24, ty + 42, "#CE5A38"), (tx + 30, ty + 50, "#4B6E4A"), (tx - 18, ty + 52, "#3C5E44")]:
        _sakura_bough_cloud(c, "mid_landmark", mx_m, my_m, 16, 10, col, int(mx_m))
    c.rect("mid_landmark", tx - 14, ty, 3.2, 34, "#B83B32")
    c.rect("mid_landmark", tx + 10.8, ty, 3.2, 34, "#B83B32")
    c.path("mid_landmark", f"M{_r(tx - 22)},{_r(ty - 3)}Q{_r(tx)},{_r(ty + 1.5)},{_r(tx + 22)},{_r(ty - 3)}L{_r(tx + 21)},{_r(ty + 1)}Q{_r(tx)},{_r(ty + 5)},{_r(tx - 21)},{_r(ty + 1)}Z", fill="#262022")
    c.rect("mid_landmark", tx - 18, ty + 1, 36, 2.8, "#C44238")
    c.rect("mid_landmark", tx - 16, ty + 7, 32, 2.4, "#B83B32")
    # Braided shimenawa rope + delicate white paper shide zigzags hanging below torii lintel
    c.cable_quad("mid_landmark", tx - 12, ty + 10, tx, ty + 12.2, tx + 12, ty + 10, 1.0, "#C9B080", steps=8)
    for sx_s in (tx - 6.5, tx, tx + 6.5):
        c.poly("mid_landmark", [(sx_s - 0.8, ty + 11.2), (sx_s + 0.8, ty + 11.2), (sx_s + 1.4, ty + 14.2), (sx_s - 0.4, ty + 15.6)], "#FAF6EE")


def _draw_machiya_teahouses(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    left_row = [(-6, 108, 92, "#46352E", "#344A72"), (98, 114, 104, "#5A4236", "#8E3436"), (208, 106, 94, "#4E3A30", "#3F5E48")]
    right_row = [(644, 110, 96, "#4E3A30", "#8E3436"), (750, 114, 104, "#5E4638", "#344A72"), (860, 108, 92, "#44342C", "#465D4C")]
    for idx, (mx, mw, mh, wcol, ncol) in enumerate(left_row + right_row):
        sh = mix(wcol, "#1C1414", 0.36)
        c.rect("mid_architecture", mx, gy - mh, mw, mh, grad=lin_grad(mx, gy - mh, mx + mw, gy, wcol, sh))
        c.rect("mid_architecture", mx + 5, gy - mh + 10, mw - 10, mh * 0.40, "#8A6D54" if idx % 2 == 0 else "#785D48", a=0.38)
        for px_g in range(int(mx + 6), int(mx + mw - 4), 10):
            c.rect("mid_architecture", px_g, gy - mh + 6, 4.2, mh - 6, mix(wcol, "#FFE2C8", 0.08) if (px_g // 10) % 2 == 0 else mix(wcol, "#160E0E", 0.14), a=0.36)
        # Swept kawara roof + ribbed tile lines + onigawara ridge caps!
        c.path("mid_architecture", f"M{_r(mx - 6)},{_r(gy - mh + 4)}Q{_r(mx + mw * 0.5)},{_r(gy - mh - 14)},{_r(mx + mw + 6)},{_r(gy - mh + 4)}L{_r(mx + mw + 4)},{_r(gy - mh + 8)}L{_r(mx - 4)},{_r(gy - mh + 8)}Z", grad=lin_grad(mx, gy - mh - 14, mx, gy - mh + 8, "#5D6672", "#2D343E"))
        for ex in range(int(mx), int(mx + mw + 2), 9):
            c.ellipse("mid_architecture", ex, gy - mh + 7.5, 3.2, 2.0, "#76808C", a=0.72)
            c.rect("mid_architecture", ex - 0.5, gy - mh - 3, 1.0, 9.0, "#3A424E", a=0.34)
        for ox_e in (mx - 3, mx + mw + 3):
            c.poly("mid_architecture", [(ox_e - 2.4, gy - mh + 4), (ox_e, gy - mh - 1.2), (ox_e + 2.4, gy - mh + 4)], "#7A8694")
        # Lower pent roof (hisashi) w/ individual tile scallops & eaves drop shadow
        c.rect("mid_architecture", mx - 2, gy - 44, mw + 4, 4.0, "#241916", a=0.45)
        c.poly("mid_architecture", [(mx - 5, gy - 42), (mx + mw + 5, gy - 42), (mx + mw + 2, gy - 50), (mx - 2, gy - 50)], grad=lin_grad(mx, gy - 50, mx, gy - 42, "#545C68", "#2B313A"))
        for ex in range(int(mx + 1), int(mx + mw), 8):
            c.ellipse("mid_architecture", ex, gy - 42.2, 2.6, 1.5, "#747E8A", a=0.65)
        # Glowing upstairs shoji sliding screen w/ preserved muntins & interior pendants
        wx, wy, ww, wh = mx + mw * 0.20, gy - mh + 20, mw * 0.60, 24.0
        c.rect("mid_architecture", wx - 2, wy - 2, ww + 4, wh + 4, "#2A1E1A", rx=0.8)
        c.rect("mid_architecture", wx, wy, ww, wh, "#DFC89E", a=0.82)
        c.rect("lit_night", wx, wy, ww, wh, grad=rad_grad(wx + ww * 0.5, wy + wh * 0.5, ww * 0.65, "#FFF4C8", "#E69B40", 0.96, 0.84))
        if idx in (1, 4):
            c.rect("lit_night", wx + ww * 0.5 - 0.5, wy, 1.0, 6.0, "#4E3426", a=0.45)
            c.ellipse("lit_night", wx + ww * 0.5, wy + 8.5, 4.2, 2.6, "#FFF8D8", a=0.88)
        elif idx in (0, 5):
            c.ellipse("lit_night", wx + ww * 0.30, wy + wh - 4.0, 6.0, 5.2, "#5A3828", a=0.22)
        if idx in (2, 3):
            c.rect("mid_architecture", wx - 1, wy - 1, ww + 2, 4.8, "#B49664", rx=1.4)
            c.rect("mid_architecture", wx - 1, wy + 3.0, ww + 2, 1.2, "#6E5434", a=0.55)
        for lx in range(int(wx + 8), int(wx + ww - 2), 9):
            c.rect("mid_architecture", lx, wy, 1.1, wh, "#36251F")
            c.rect("lit_night", lx, wy, 1.1, wh, "#36251F", a=0.84)
        for ly in range(int(wy + 7), int(wy + wh - 2), 8):
            c.rect("mid_architecture", wx, ly, ww, 1.0, "#36251F")
            c.rect("lit_night", wx, ly, ww, 1.0, "#36251F", a=0.84)
        # Ground-floor fine vertical wooden koshi latticework + recessed stone threshold
        c.rect("mid_architecture", mx + 6, gy - 40, mw - 12, 40, "#241916")
        c.rect("lit_night", mx + 10, gy - 38, mw - 20, 36, grad=rad_grad(mx + mw * 0.5, gy - 20, mw * 0.45, "#FFE8A8", "#C8722C", 0.90, 0.55))
        for kx in range(int(mx + 10), int(mx + mw - 10), 4):
            c.rect("mid_architecture", kx, gy - 40, 1.3, 40, "#4B352A")
            c.rect("lit_night", kx, gy - 40, 1.3, 40, "#4B352A", a=0.76)
        # Vertical wooden komafuda nameplate beside entrance
        c.rect("mid_architecture", mx + mw - 14, gy - 34, 4.4, 12.0, "#D8BA88", rx=0.5)
        c.rect("mid_architecture", mx + mw - 12.3, gy - 32, 1.0, 8.0, "#3A2822", a=0.72)
        # Authentic slatted curved bamboo inuyarai barrier (ZERO flat beige trapezoid!)
        if idx in (0, 2, 3, 5):
            for bi in range(9):
                bx_i = mx + 4 + bi * 3.0
                bh_i = 16.0 if bi >= 2 else 9.0 + bi * 3.5
                c.rect("near_street", bx_i, gy - bh_i, 2.1, bh_i, "#AE8E5E" if bi % 2 == 0 else "#7E643E", rx=0.8)
            c.rect("near_street", mx + 4, gy - 16.2, 26.5, 1.8, "#6E5232", rx=0.6)
        elif idx in (1, 4):
            # Traditional crimson-cloth koshikake tea bench + nodate parasol + andon + bonsai!
            c.rect("near_street", mx + 8, gy - 10.0, 26, 3.2, "#B83B32", rx=0.6)
            c.rect("near_street", mx + 8, gy - 7.0, 26, 2.2, "#8A5E3E", rx=0.4)
            c.rect("near_street", mx + 10, gy - 6.8, 2.2, 6.8, "#5E3E28")
            c.rect("near_street", mx + 30, gy - 6.8, 2.2, 6.8, "#5E3E28")
            # Iconic red wagasa / nodate outdoor tea parasol (night-safe over lit_night koshi glow!)
            px_u = mx + 21.0
            for lyr, c_main, c_hi, c_pole in [
                ("near_street", "#C83E36", "#DF564C", "#4E3424"),
                ("lit_night", "#A8322B", "#BF443B", "#34221A"),
            ]:
                c.rect(lyr, px_u - 0.9, gy - 32, 1.8, 22, c_pole)
                c.poly(lyr, [(px_u - 16, gy - 28), (px_u, gy - 35), (px_u + 16, gy - 28)], c_main)
                c.poly(lyr, [(px_u - 16, gy - 28), (px_u, gy - 35), (px_u - 1, gy - 28)], c_hi, a=0.72)
                c.rect(lyr, px_u - 16, gy - 28.4, 32, 1.2, "#FAF0DC", a=0.62)
            c.rect("near_street", mx + 38, gy - 6.8, 7.4, 6.8, "#5A4E48", rx=1.2)
            c.ellipse("near_street", mx + 41.7, gy - 9.5, 5.0, 3.8, "#4A7246")
            c.ellipse("near_street", mx + 40.4, gy - 10.6, 2.4, 1.8, "#6E985A", a=0.82)
            # Glowing wooden andon standing paper lantern
            ax_l = mx + mw - 20
            c.rect("near_street", ax_l - 4.0, gy - 16, 8.0, 16, "#3A2820", rx=0.6)
            c.rect("lit_night", ax_l - 2.6, gy - 13.5, 5.2, 9.5, "#FFF0B8", rx=0.4)
            c.glow_halo(ax_l, gy - 9, 14, "#FFE29A", "#E88234", 0.54)
            c.ellipse("lit_night", ax_l, gy + 8.5, 16, 4.0, grad=rad_grad(ax_l, gy + 8.5, 16, "#FFE096", "#E88234", 0.32, 0.0))
        # Split noren curtain w/ wooden noren-bo rod & circular kamon crest preserved at Blue Hour
        ncx, nw_p = mx + mw * 0.5, 11.5
        c.rect("mid_architecture", ncx - 21, gy - 42.4, 42, 1.8, "#4A3224", rx=0.6)
        c.rect("lit_night", ncx - 21, gy - 42.4, 42, 1.8, "#362218", rx=0.6)
        for ni in range(3):
            nx_p = ncx - (nw_p * 1.5 + 1.5) + ni * (nw_p + 1.5)
            c.rect("mid_architecture", nx_p, gy - 41, nw_p, 19.5, ncol, rx=0.6)
            c.rect("mid_architecture", nx_p, gy - 23.0, nw_p, 1.6, "#1E1414", a=0.22)
            c.rect("lit_night", nx_p, gy - 41, nw_p, 19.5, mix(ncol, "#1A1214", 0.24), rx=0.6, a=0.92)
            if ni == 1:
                for lyr, fc, ic in [("mid_architecture", "#FAF0DC", ncol), ("lit_night", "#FBEED2", mix(ncol, "#1A1214", 0.24))]:
                    c.ellipse(lyr, nx_p + nw_p * 0.5, gy - 31.5, 3.2, 3.2, fc, a=0.90)
                    c.ellipse(lyr, nx_p + nw_p * 0.5, gy - 31.5, 1.8, 1.8, ic, a=0.92)
        _chochin_lantern(c, mx + 22 if idx % 2 == 0 else mx + mw - 22, gy - 34, 1.0, "#C8423A" if idx % 2 == 0 else "#F4DEC0")


def _draw_canal_tobi_ishi_and_sakura(c: PlaceSceneCanvas) -> None:
    gy, gh = c.ground_y, 320.0 - c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#ABA296", "#6A635D"))
    c.rect("ground_surface", 0, gy, 316, 7.5, grad=lin_grad(0, gy, 0, gy + 7.5, "#281D1A", "#3A2C28", 0.34, 0.0))
    c.rect("ground_surface", 642, gy, 318, 7.5, grad=lin_grad(0, gy, 0, gy + 7.5, "#281D1A", "#3A2C28", 0.34, 0.0))
    # Subtle granite curb gutter & drainage grate anchoring foreground bottom edge!
    c.rect("ground_surface", 0, 300, PLACE_VB_W, 20, grad=lin_grad(0, 300, 0, 320, "#504C48", "#363332"))
    c.rect("ground_surface", 0, 298.5, PLACE_VB_W, 2.8, "#BEB6AA", a=0.72)
    for gx_d in range(18, 940, 120):
        c.rect("ground_surface", gx_d, 302, 22, 6.0, "#2C2A2A", rx=0.6)
        for sx_d in range(gx_d + 3, gx_d + 20, 4):
            c.rect("ground_surface", sx_d, 303, 1.2, 4.0, "#565250")
    for rwy in (gy + 12, gy + 20, gy + 28, gy + 58, gy + 66):
        c.path("ground_surface", f"M0,{rwy}Q240,{rwy - 2.5},480,{rwy + 1.5}Q720,{rwy + 4},960,{rwy - 2}L960,{rwy + 1.8}Q720,{rwy + 5.8},480,{rwy + 3.3}Q240,{rwy - 0.7},0,{rwy + 1.8}Z", fill="#CFC8BC", a=0.28)
    for m_x, m_w in [(0, 290), (670, 290)]:
        c.path("ground_surface", f"M{m_x},{gy}L{m_x + m_w},{gy}Q{m_x + m_w * 0.5},{gy + 14},{m_x},{gy + 9}Z", fill="#4D6E46", a=0.68)

    # Shirakawa canal + Taiko-bashi bridge + koi + reflections
    cy_w = gy + 36.0
    c.path("mid_water", f"M306,{cy_w - 12}Q410,{cy_w - 22},482,{cy_w - 14}Q566,{cy_w - 6},654,{cy_w - 14}L654,{cy_w + 18}Q566,{cy_w + 26},482,{cy_w + 18}Q410,{cy_w + 10},306,{cy_w + 20}Z", fill="#2F5D6B")
    c.path("ground_surface", f"M298,{cy_w - 16}Q410,{cy_w - 27},482,{cy_w - 19}Q566,{cy_w - 11},662,{cy_w - 19}L662,{cy_w + 23}Q566,{cy_w + 31},482,{cy_w + 23}Q410,{cy_w + 15},298,{cy_w + 24}Z", fill="#66625E")
    c.path("ground_surface", f"M308,{cy_w - 12}Q410,{cy_w - 22},482,{cy_w - 14}Q566,{cy_w - 6},652,{cy_w - 14}L652,{cy_w + 17}Q566,{cy_w + 25},482,{cy_w + 17}Q410,{cy_w + 9},308,{cy_w + 19}Z", grad=lin_grad(480, cy_w - 20, 480, cy_w + 24, "#4A8492", "#204854"))
    for bx_r, by_r, rx_r, ry_r in [(302, cy_w - 10, 12, 6.5), (314, cy_w + 18, 10, 5.5), (654, cy_w - 12, 13, 7.0), (644, cy_w + 18, 11, 5.8)]:
        c.ellipse("ground_surface", bx_r, by_r, rx_r, ry_r, "#7C7872")
        c.ellipse("ground_surface", bx_r - 2, by_r - 3, rx_r * 0.55, ry_r * 0.45, "#4E7246", a=0.78)
    c.rect("ground_surface", 462, cy_w - 12, 32, 24, "#4A3A3A", a=0.28)
    c.ellipse("ground_surface", 374, cy_w + 2, 6.2, 2.1, "#DE6444", a=0.68)
    c.poly("ground_surface", [(368, cy_w + 2), (364, cy_w - 1), (364, cy_w + 5)], "#DE6444", a=0.62)
    c.ellipse("ground_surface", 584, cy_w + 7, 5.4, 1.9, "#F6E8D8", a=0.66)
    c.ellipse("ground_surface", 586, cy_w + 7, 2.0, 1.5, "#D85838", a=0.72)
    for wx_g, wy_g, ww_g, al_g in [(478, cy_w - 3, 48, 0.44), (408, cy_w + 4, 42, 0.36), (554, cy_w + 5, 40, 0.38)]:
        c.wave_glint("ground_surface", wx_g, wy_g, ww_g, 1.5, "#DCF2F6", al_g)
    for kpx, kpy in [(342, cy_w + 6), (392, cy_w - 6), (446, cy_w + 9), (558, cy_w - 4), (618, cy_w + 8)]:
        c.ellipse("ground_surface", kpx, kpy, 2.4, 1.1, "#FCD2DE", a=0.82)
    # Glowing toro lantern water reflections inside Shirakawa canal + Taiko-bashi arch reflection
    for wx_l, wy_l, ww_l, col_l in [(478, cy_w + 2, 52, "#FFE09E"), (364, cy_w + 3, 24, "#FFAA64"), (596, cy_w + 4, 24, "#FFAA64"), (478, cy_w + 13, 36, "#C84A3E"), (368, cy_w - 8, 18, "#FFE6A8"), (588, cy_w - 8, 18, "#FFE6A8")]:
        c.wave_glint("lit_night", wx_l, wy_l, ww_l, 2.0, col_l, 0.44)
    c.ellipse("ground_surface", 478, cy_w + 14, 58, 7.5, "#122B34", a=0.38)
    c.path("ground_surface", f"M420,{cy_w - 14}Q478,{cy_w - 34},536,{cy_w - 14}L536,{cy_w + 14}Q478,{cy_w - 4},420,{cy_w + 14}Z", grad=lin_grad(420, cy_w - 28, 536, cy_w + 12, "#C2A47C", "#7C6040"))
    for bi in range(6):
        c.rect("ground_surface", 428 + bi * 19.5, cy_w - 27 + abs(bi - 2.5) * 2.8, 2.6, 12.5, "#9E342C")
    c.path("ground_surface", f"M420,{cy_w - 22}Q478,{cy_w - 40},536,{cy_w - 22}L536,{cy_w - 18.5}Q478,{cy_w - 36.5},420,{cy_w - 18.5}Z", fill="#B83B32")
    # Carved stone abutment pads anchoring Taiko-bashi bridge ends
    for abx in (414.0, 530.0):
        c.rect("ground_surface", abx, cy_w + 6, 12, 8, "#7E7A74", rx=1.4)
        c.rect("ground_surface", abx, cy_w + 6, 12, 2.4, "#B8B2A8", rx=0.8)

    # Hand-laid ishidatami granite flagstones w/ moss tufts & granite flecks
    for f_row, fy_s, fh_s in [(0, gy + 14, 14), (1, gy + 31, 17), (2, gy + 51, 17)]:
        for f_side in [(0, 294), (664, 956)]:
            fx_cur, f_idx = float(f_side[0] + (f_row * 17) % 24), f_row * 7
            while fx_cur < f_side[1] - 18:
                fw_s = min(f_side[1] - fx_cur, 34.0 + ((f_idx * 19 + f_row * 11) % 30))
                c.rect("ground_surface", fx_cur + 1.5, fy_s, fw_s - 3.0, fh_s, ["#8F8980", "#9E978C", "#837E77", "#ABA498"][f_idx % 4], rx=2.2, a=0.40)
                if f_idx % 5 == 0:
                    c.ellipse("ground_surface", fx_cur + 2.0, fy_s + fh_s * 0.5, 2.8, 1.4, "#4F7046", a=0.62)
                fx_cur += fw_s
                f_idx += 1
    for i in range(44):
        fx_g = (i * 59 + 11) % 948 + 6
        fy_g = gy + 12 + ((i * 19 + 5) % 54)
        if not (302 < fx_g < 658 and gy + 16 < fy_g < gy + 58):
            c.ellipse("ground_surface", fx_g, fy_g, 1.7, 0.85, "#423D3B" if i % 2 == 0 else "#EBE4D8", a=0.22)
    stones = [(36, gy + 44, 22, 7.5), (96, gy + 48, 26, 8.2), (160, gy + 42, 24, 7.8), (222, gy + 50, 22, 7.4), (280, gy + 46, 20, 7.0), (682, gy + 46, 22, 7.4), (742, gy + 50, 25, 8.0), (808, gy + 43, 24, 7.6), (872, gy + 49, 26, 8.2), (930, gy + 44, 20, 7.0)]
    for i, (sx, sy, rx, ry) in enumerate(stones):
        c.ellipse("ground_surface", sx + 1.5, sy + 1.8, rx, ry, "#3E3834", a=0.28)
        c.path("ground_surface", f"M{_r(sx - rx)},{_r(sy + 1)}Q{_r(sx - rx * 0.7)},{_r(sy - ry)},{_r(sx + rx * 0.1)},{_r(sy - ry * 0.92)}Q{_r(sx + rx)},{_r(sy - ry * 0.35)},{_r(sx + rx * 0.92)},{_r(sy + ry * 0.6)}Q{_r(sx + rx * 0.2)},{_r(sy + ry * 1.1)},{_r(sx - rx * 0.85)},{_r(sy + ry * 0.78)}Z", grad=lin_grad(sx - rx, sy - ry, sx + rx, sy + ry, "#D4CEC2" if i % 2 == 0 else "#C2BBB0", "#868078"))
        if i % 3 == 0:
            c.ellipse("ground_surface", sx - rx * 0.55, sy + ry * 0.45, 5.2, 2.2, "#4F7046", a=0.72)

    # Sculpted weeping sakura, delicate Shirakawa willow (over canal bank clear of shoji!) & bamboo
    _willow_tree(c, 304, gy + 2)
    _sakura_tree(c, 336, gy + 2, 114, -18, 2)
    _sakura_tree(c, 646, gy + 2, 118, 22, 5)
    for bx_b, bh, bcol, dir_x in [(14, 152, "#466C44", 1), (24, 138, "#5A8450", 1), (944, 148, "#466C44", -1), (934, 132, "#5A8450", -1)]:
        c.rect("near_street", bx_b, gy - bh, 4.2, bh, bcol, rx=1.2)
        for ny in range(int(gy - bh + 18), int(gy - 8), 22):
            c.rect("near_street", bx_b - 0.6, ny, 5.4, 1.5, "#325230")
        for ly_b in (gy - bh + 24, gy - bh + 54, gy - bh + 86):
            for lf in range(3):
                ox, oy = dir_x * (6 + lf * 5.0), -5 + lf * 4.5
                c.path("near_street", f"M{_r(bx_b + 2)},{_r(ly_b)}Q{_r(bx_b + ox)},{_r(ly_b + oy - 4)},{_r(bx_b + ox * 1.9)},{_r(ly_b + oy + 2)}Q{_r(bx_b + ox)},{_r(ly_b + oy + 1)},{_r(bx_b + 2)},{_r(ly_b)}Z", fill="#689858" if lf % 2 == 0 else "#466C44")
    _toro_stone_lantern(c, 368, gy + 12)
    _toro_stone_lantern(c, 588, gy + 12)
    for lxp in (118, 232, 728, 842):
        c.ellipse("lit_night", lxp, gy + 30, 52, 11, grad=rad_grad(lxp, gy + 30, 52, "#FFDC8C", "#E88E38", 0.30, 0.0))
        c.wave_glint("lit_night", lxp, 300.8, 38, 1.8, "#FFE2A2", 0.28)
    for i in range(44):
        c.ellipse("ground_surface", (i * 61 + 23) % 944 + 8, gy + 8 + ((i * 29 + 7) % 72), 2.5, 1.2, "#F8C6D2" if i % 2 == 0 else "#FDE6EC", a=0.78)
    for i in range(18):
        px_a, py_a = 180 + ((i * 47 + 13) % 600), 72 + ((i * 31 + 19) % 148)
        c.ellipse("near_street", px_a, py_a, 2.4, 1.1, "#FCD4DE", a=0.76)
        if i % 3 == 0:
            c.ellipse("lit_night", px_a, py_a, 2.4, 1.1, "#FFE6EC", a=0.72)


def build_gion() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="jp/kyoto/higashiyama/gion",
        name="Gion",
        subtitle="Kyoto Higashiyama · Yasaka Pagoda, Mt. Fuji, Machiya Teahouses, Sakura & Shirakawa Canal",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_higashiyama(c)
    _draw_yasaka_pagoda(c)
    _draw_machiya_teahouses(c)
    _draw_canal_tobi_ishi_and_sakura(c)
    return c.to_scene_dict()
