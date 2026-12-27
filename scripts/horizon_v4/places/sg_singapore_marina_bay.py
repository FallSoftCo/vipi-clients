"""#206 Singapore · Marina Bay — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Helix Bridge & Esplanade Twin Domes:
  - Deep sapphire-magenta-apricot Singapore evening sky over Marina Bay
    with crescent moon, wispy cirrus, drifting cumulus & Random(20602) stars
  - Iconic waterfront landmarks distinct from #204 sg/singapore:
      • Centerpiece double-spiral stainless-steel HELIX BRIDGE with curved
        interlocking tubular ribs, glass observation pods & cyan/violet
        nocturnal LED ribbon lighting
      • Left: ESPLANADE – THEATRES ON THE BAY twin domed silver aluminum
        sun-shade shells ("The Durians") with triangular diamond facet grid
      • Right: Sleek curved edge of Marina Bay waterfront & historic white
        arched Cavenagh / Fullerton heritage facade silhouetted by towers
  - Shimmering sapphire Marina Bay water with rainbow bridge reflections,
    calligraphic wave glints, sleek electric water taxi & bayfront
    granite/teak promenade lined with glowing lotus-pod lamps
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_esplanade_dome(
    c: PlaceSceneCanvas, cx: float, base_y: float, rx: float, ry: float
) -> None:
    k = 0.5522847498
    # Curved glass base plinth hugging bay edge
    c.rect("mid_architecture", cx - rx - 4, base_y - 12, (rx + 4) * 2, 12, "#243D56")
    c.rect("lit_night", cx - rx + 2, base_y - 10, (rx - 2) * 2, 8.0, "#FFE09E", a=0.58)
    # Pure cubic-Bezier half-ellipse dome silhouette (zero SVG A arcs!)
    c.path(
        "mid_architecture",
        f"M{_r(cx - rx)},{_r(base_y - 10)}C{_r(cx - rx)},{_r(base_y - 10 - ry * k)},{_r(cx - rx * k)},{_r(base_y - 10 - ry)},{_r(cx)},{_r(base_y - 10 - ry)}C{_r(cx + rx * k)},{_r(base_y - 10 - ry)},{_r(cx + rx)},{_r(base_y - 10 - ry * k)},{_r(cx + rx)},{_r(base_y - 10)}Z",
        grad=rad_grad(cx - rx * 0.34, base_y - 10 - ry * 0.52, rx * 1.35, "#E8EEF2", "#6A7D92"),
    )
    # Iconic Esplanade "Durian" diamond aluminum sun-shade louver spikes (dense 6-row grid!)
    rows = 7
    for ri in range(1, rows):
        frac = ri / float(rows)
        y_r = base_y - 10 - ry * (1.0 - frac * 0.88)
        row_hw = rx * math.sqrt(max(0.06, 1.0 - ((base_y - 10 - y_r) / ry) ** 2))
        count = max(4, int(row_hw / 6.0))
        for ci in range(count):
            t_c = (ci + 0.5) / count
            px = cx - row_hw + t_c * (row_hw * 2.0)
            shade = "#F4F7FA" if px < cx else "#99AABF"
            c.poly(
                "mid_architecture",
                [(px - 4.2, y_r + 3.2), (px, y_r - 4.8), (px + 4.2, y_r + 3.2)],
                shade,
                a=0.84,
            )
            c.poly(
                "mid_architecture",
                [(px - 4.2, y_r + 3.2), (px + 4.2, y_r + 3.2), (px, y_r + 6.2)],
                "#3B4E64",
                a=0.45,
            )


def _draw_helix_bridge(c: PlaceSceneCanvas, x0: float, x1: float, base_y: float) -> None:
    span = x1 - x0
    deck_y = base_y - 24
    # Concrete river piers lifting bridge deck cleanly over bay water
    for frac in (0.14, 0.50, 0.86):
        px = x0 + span * frac
        c.rect("mid_landmark", px - 4.0, deck_y + 4, 8.0, 22, "#46586C")
        c.rect("mid_landmark", px - 4.0, deck_y + 4, 3.0, 22, "#7C90A6", a=0.65)
    # Sleek glowing horizontal steel deck ribbon
    c.rect("mid_landmark", x0, deck_y, span, 6.2, "#CFD8E2")
    c.rect("mid_landmark", x0, deck_y + 4.2, span, 2.0, "#384A5E")
    c.rect("lit_night", x0 + 4, deck_y + 2.2, span - 8, 1.8, "#94F0FF", a=0.86)
    # Iconic double-helix interlocking tubular steel ribbons!
    steps = 44
    for phase, col_d, col_n in [(0.0, "#E4ECF2", "#7CEEFF"), (math.pi, "#B4C4D4", "#F284D0")]:
        for i in range(steps):
            t0 = i / float(steps)
            t1 = (i + 1) / float(steps)
            ax0 = x0 + t0 * span
            ax1 = x0 + t1 * span
            ang0 = t0 * math.pi * 5.0 + phase
            ang1 = t1 * math.pi * 5.0 + phase
            ay0 = deck_y - 20.0 + math.sin(ang0) * 18.0
            ay1 = deck_y - 20.0 + math.sin(ang1) * 18.0
            # Closed ribbon segment for sleek continuous helix coil
            c.poly("mid_landmark", [(ax0, ay0 - 1.7), (ax1, ay1 - 1.7), (ax1, ay1 + 1.7), (ax0, ay0 + 1.7)], col_d, a=0.92)
            c.poly("lit_night", [(ax0, ay0 - 0.9), (ax1, ay1 - 0.9), (ax1, ay1 + 0.9), (ax0, ay0 + 0.9)], col_n, a=0.82)
            # Subtle vertical & diagonal helix strut connectors along coil
            if i % 2 == 0:
                c.rect("mid_landmark", ax0 - 0.5, min(ay0, deck_y), 1.0, abs(deck_y - ay0), "#8FA2B8", a=0.58)
    # Cantilevered glass observation pods jutting along Helix Bridge
    for pf in (0.30, 0.70):
        px = x0 + span * pf
        c.poly("mid_landmark", [(px - 14, deck_y + 1), (px + 14, deck_y + 1), (px + 18, deck_y + 6.5), (px - 18, deck_y + 6.5)], "#9AB6CC")
        c.rect("lit_night", px - 13, deck_y - 1.5, 26, 2.2, "#FFF2BA", a=0.86)


def _draw_fullerton_facade(c: PlaceSceneCanvas, x: float, w: float, top_y: float, base_y: float) -> None:
    # Classic cream-limestone Fullerton Hotel neoclassical riverfront silhouette
    c.rect("mid_architecture", x, top_y, w, base_y - top_y, grad=lin_grad(x, top_y, x + w, base_y, "#ECE5D4", "#B8B09E"))
    c.rect("mid_architecture", x - 2, top_y - 4.0, w + 4, 4.5, "#F6F0E2")
    # Iconic Doric colonnade along upper veranda
    for ci in range(8):
        cx_c = x + 12 + ci * ((w - 24) / 7.0)
        c.rect("mid_architecture", cx_c - 2.0, top_y + 12, 4.0, base_y - top_y - 24, "#F8F3E8")
        c.rect("mid_architecture", cx_c + 2.0, top_y + 12, 7.0, base_y - top_y - 24, "#2B2C38", a=0.72)
        c.rect("lit_night", cx_c + 3.0, top_y + 14, 5.2, base_y - top_y - 30, "#FFE09A", a=0.68)
    # Corner domed cupola turret
    c.rect("mid_architecture", x + 10, top_y - 10, 18, 8, "#E2DAC8")
    c.path("mid_architecture", f"M{x + 10},{top_y - 10}Q{x + 19},{top_y - 24},{x + 28},{top_y - 10}Z", "#5E8B84")
    c.rect("mid_architecture", x + 18.2, top_y - 28, 1.6, 8, "#D4C6A0")


def _draw_sky_and_marina_bay(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 40
    # Rich sapphire-magenta-apricot Marina Bay twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#14204E", "#F09B86", 0.0, 0.96))
    c.rect("sky_haze", 0, 40, PLACE_VB_W, water_top - 36, grad=lin_grad(0, 40, 0, water_top + 6, "#6B528C", "#FFE4C8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 168, 168, grad=rad_grad(480, 118, 168, "#FFF5DC", "#E47892", 0.34, 0.0))
    c.cirrus_streak(190, 24, 212, 2.8, "#FCE4D6", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E0D6F0", 0.26)
    c.cumulus_bank(216, 52, 152, 12, "#3E3668", "#AC7294", "#FFE4C8", a=0.36, seed=206)
    c.cumulus_bank(748, 48, 156, 12, "#3A3162", "#A46B8E", "#FADBC2", a=0.36, seed=48)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(20602)
    for i in range(62):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Distant Raffles Place & Suntec skyscraper silhouette rim
    towers = [
        (16, 38, 108, "#2E3F66"), (60, 32, 128, "#263458"), (98, 36, 94, "#3B4C72"),
        (256, 28, 86, "#36466C"), (292, 34, 118, "#27375C"), (332, 26, 76, "#405078"),
        (612, 30, 84, "#3A4B70"), (648, 34, 122, "#253458"), (690, 28, 92, "#35456C"),
        (838, 34, 112, "#2B3A60"), (878, 30, 126, "#243254"), (914, 34, 88, "#3A4A70"),
    ]
    # Guard rear tower lit_night windows strictly clear of Fullerton colonnade (x=718..866)
    for tx, tw, th, col in towers:
        c.rect("far_horizon", tx, water_top - th, tw, th, col, a=0.92)
        c.rect("far_horizon", tx + 4, water_top - th - 5, tw - 8, 5, "#1E2A48")
        if th >= 118:
            c.rect("far_horizon", tx + tw * 0.48, water_top - th - 20, 1.8, 15, "#A6C2E0")
            c.ellipse("lit_night", tx + tw * 0.48 + 0.9, water_top - th - 21, 1.8, 1.8, "#FF7A7A", a=0.92)
        for wr in range(2, int(th // 9)):
            wy_t = water_top - wr * 8.5
            for wc in range(3 if tw >= 32 else 2):
                wx_t = tx + 4 + wc * ((tw - 8) / (3 if tw >= 32 else 2))
                in_fullerton = (714 <= wx_t <= 868) and (wy_t >= water_top - 52)
                if not in_fullerton and (tx + wr * 7 + wc * 13) % 3 != 0:
                    c.rect("lit_night", wx_t, wy_t, 4.8, 3.0, "#FFE09E" if (wr + wc) % 2 else "#B8EEFF", a=0.60)

    # Shimmering Marina Bay water with rainbow Helix Bridge reflection pools!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 44, grad=lin_grad(0, water_top, 0, gy + 2, "#143456", "#1D5476"))
    for rx_r, rc_r in [(140, "#FFE09C"), (320, "#7CEEFF"), (420, "#F284D0"), (520, "#7CEEFF"), (620, "#F284D0"), (780, "#FFE09C")]:
        c.ellipse("mid_water", rx_r, water_top + 18, 36, 12, grad=rad_grad(rx_r, water_top + 18, 36, rc_r, "#1B486A", 0.30, 0.0))

    # Left: Iconic Esplanade – Theatres on the Bay twin spiky silver domes!
    _draw_esplanade_dome(c, 118.0, water_top + 2, 66.0, 48.0)
    _draw_esplanade_dome(c, 224.0, water_top + 2, 54.0, 40.0)

    # Right: Classic cream neoclassical Fullerton heritage facade silhouette
    _draw_fullerton_facade(c, 718.0, 148.0, water_top - 48.0, water_top + 2.0)

    # Centerpiece: Double-helix stainless-steel HELIX BRIDGE spanning Marina Bay!
    _draw_helix_bridge(c, 294.0, 684.0, water_top + 4.0)

    # Sleek glowing Singapore electric water taxi cruising cleanly under Helix Bridge
    bx_b, by_b = 486.0, water_top + 26.0
    c.ellipse("mid_water", bx_b, by_b + 5.0, 26, 2.8, "#0D2440", a=0.52)
    c.path("mid_water", f"M{bx_b - 22},{by_b - 4}Q{bx_b},{by_b + 5},{bx_b + 22},{by_b - 4}L{bx_b + 18},{by_b + 2}Q{bx_b},{by_b + 5},{bx_b - 18},{by_b + 2}Z", "#F2F5F8")
    c.rect("mid_water", bx_b - 12, by_b - 7.5, 24, 3.8, "#2C425C")
    c.rect("lit_night", bx_b - 9, by_b - 6.5, 18, 2.0, "#A0F2FF", a=0.88)
    c.wave_glint("mid_water", bx_b - 26, by_b + 2, 18, 1.3, "#FFF0D0", 0.42)
    rng_w = random.Random(20699)
    for _ in range(34):
        wx_g = rng_w.uniform(40, 920)
        wy_g = water_top + rng_w.uniform(3, 35)
        c.wave_glint("mid_water", wx_g, wy_g, rng_w.uniform(16, 46), 1.3, "#F284D0" if (int(wx_g) % 3 == 0 and 300 < wx_g < 680) else "#A8F0FF", 0.34)

    # Bayfront esplanade glass railing, lotus-pod promenade lamps & teak benches!
    c.rect("near_street", 0, gy - 14, PLACE_VB_W, 1.8, "#CED6DE")
    c.rect("near_street", 0, gy - 12, PLACE_VB_W, 11.5, "#B0E4EE", a=0.22)
    for rx_p in range(16, int(PLACE_VB_W), 32):
        c.rect("near_street", rx_p, gy - 14, 2.0, 14, "#4A5C70")
    for lx_l in (96, 260, 420, 560, 720, 876):
        c.rect("near_street", lx_l - 1.8, gy - 38, 3.6, 38, "#3B4652")
        c.path("near_street", f"M{lx_l - 7},{gy - 38}Q{lx_l},{gy - 46},{lx_l + 7},{gy - 38}Z", "#5C6B7C")
        c.ellipse("lit_night", lx_l, gy - 36.8, 4.2, 2.8, "#FFF6CE", a=0.95)
        c.glow_halo(lx_l, gy - 36.8, 15, "#FFE8A2", "#7CEEFF", 0.30)
    for bx_n in (176, 340, 640, 800):
        c.rect("near_street", bx_n - 16, gy - 7.5, 32, 2.6, "#9A7046")
        c.rect("near_street", bx_n - 13, gy - 5.0, 4.0, 5.0, "#C8CFD4")
        c.rect("near_street", bx_n + 9, gy - 5.0, 4.0, 5.0, "#C8CFD4")
    # Waterfront sculptural tropical planters flanking bayfront benches
    for px_m in (52, 142, 212, 304, 382, 598, 682, 760, 838, 916):
        c.rect("near_street", px_m - 4.8, gy - 8.2, 9.6, 8.2, "#CFD4DC")
        c.rect("near_street", px_m - 5.6, gy - 9.4, 11.2, 1.8, "#E6EAEF")
        c.ellipse("near_street", px_m, gy - 12.6, 7.2, 4.8, "#2C6B4B")
        c.ellipse("near_street", px_m + 1.8, gy - 14.0, 3.6, 2.2, "#54A064", a=0.84)
        c.ellipse("near_street", px_m - 2.2, gy - 14.0, 2.0, 1.8, "#E86C9C" if px_m % 4 == 0 else "#F49E48")

    # Crisp granite & warm teak-deck bayfront promenade!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#ACAEB6", "#787C8A"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 13, "#9A7652", a=0.88)
    for ty_t in (gy + 4.2, gy + 8.6):
        c.rect("ground_surface", 0, ty_t, PLACE_VB_W, 1.0, "#5C422B", a=0.45)
    for tx_t in range(0, int(PLACE_VB_W), 36):
        c.rect("ground_surface", tx_t, gy, 1.1, 13, "#5C422B", a=0.28)
    for ry in (gy + 26, gy + 44, gy + 64, gy + 82):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#545864", a=0.38)
    for sx_g in range(0, int(PLACE_VB_W), 64):
        c.rect("ground_surface", sx_g, gy + 13, 1.1, 75, "#545864", a=0.24)
    rng = random.Random(206)
    for gi in range(740):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 14, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F4F6FA" if gi % 2 else "#424652", a=0.24)
    for lx_p, pcol in [(96, "#FFE2A2"), (260, "#F284D0"), (420, "#7CEEFF"), (560, "#F284D0"), (720, "#7CEEFF"), (876, "#FFE2A2")]:
        c.ellipse("ground_surface", lx_p, gy + 24, 52, 12, grad=rad_grad(lx_p, gy + 24, 52, pcol, "#787C8A", 0.24, 0.0))


def build_marina_bay() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "sg/singapore/marina_bay",
        "Marina Bay",
        "Helix Bridge · Esplanade Domes · Fullerton · Bayfront",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_marina_bay(c)
    return c.to_scene_dict()
