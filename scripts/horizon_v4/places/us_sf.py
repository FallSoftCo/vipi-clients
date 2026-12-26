"""#068 San Francisco, California, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Golden Gate Bridge, Cable Car & Painted Ladies (shard-02!):
  - Luminous California golden-apricot-violet dusk w/ sun shafts, wispy KARL THE
    FOG ribbons curling past bridge towers, crescent moon, gulls & Blue Hour stars
  - Far Horizon: Sculpted Marin Headlands coastal bluffs, distant ALCATRAZ ISLAND
    w/ lighthouse beacon & Downtown SF skyline crowned by the white tapering
    TRANSAMERICA PYRAMID & curved luminous Salesforce Tower!
  - HERO Mid-Landmark: Monumental International-Orange GOLDEN GATE BRIDGE (twin
    stepped Art Deco towers, open cable_quad catenary cables, vertical suspenders,
    concrete anchorages & glowing deck necklace lights!)
  - Mid Water: Wide shimmering San Francisco Bay (180 wave glints!) w/ vermilion
    bridge reflections, sunset shimmer & white-sailed SF Bay sailboat
  - Right Hillside: Iconic trio of pastel Alamo Square PAINTED LADIES Victorians
    (mint-sage, blush-coral & butter-ochre w/ bay windows, pediments & stoops!)
  - Far Left Edge: Cozy Hyde St. brick & timber espresso kiosk w/ striped awning
  - HERO Foreground Street: Crimson-and-cream SAN FRANCISCO CABLE CAR on embedded
    steel rail tracks (open slatted seats, clerestory roof, glowing windows, brass
    headlamp & bell!) + 680 granite flecks, Monterey cypress & vintage lamps!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_headlands_and_skyline(c: PlaceSceneCanvas) -> None:
    wl = 168.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#2A3870", "#FFB98A", 0.0, 0.90))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 112, grad=lin_grad(0, 56, 0, wl, "#E0746E", "#FFDC9E", 0.0, 0.34))
    c.ellipse("sky_haze", 306, 128, 174, 118, grad=rad_grad(306, 128, 174, "#FFF6D8", "#F2845E", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(206, 52, -26, 0.08), (306, 92, 0, 0.10), (406, 50, 26, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE4B6", "#FFE4B6", a0, 0.0),
        )
    c.cirrus_streak(194, 22, 200, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(730, 20, 204, 3.4, "#F6C8D4", 0.28)
    c.cumulus_bank(312, 42, 162, 15, "#6C6498", "#D28492", "#FFE0B6", a=0.38, seed=13)
    c.cumulus_bank(748, 38, 168, 15, "#625C90", "#C47E90", "#FAD4B2", a=0.32, seed=31)
    mx, my = 886.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(148, 48, 0.72), (174, 40, 0.58), (486, 46, 0.68), (512, 56, 0.52)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 217 + (i % 5) * 53 + 17) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 50)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # Golden-brown Marin Headlands bluffs left + tiny ALCATRAZ ISLAND w/ lighthouse!
    c.path("far_horizon", f"M0,{wl}Q68,126,144,136Q220,148,284,{wl}Z", "#6E5A68", a=0.86)
    c.poly("far_horizon", [(444, wl), (452, 160), (492, 158), (502, wl)], "#5D5E70")
    c.rect("far_horizon", 472, 146, 5.2, 14, "#EDE6DA")
    c.ellipse("lit_night", 474.6, 145, 2.0, 2.0, "#FFEAA0", a=0.95)
    c.glow_halo(474.6, 145, 10, "#FFF0BE", "#F2A852", 0.34)

    # Downtown SAN FRANCISCO Skyline: TRANSAMERICA PYRAMID + Salesforce Tower!
    for tx, ty, tw, col in [
        (522, 126, 22, "#62688C"), (548, 114, 24, "#585E84"), (626, 112, 22, "#60668A"),
        (686, 118, 24, "#5A6086"), (714, 126, 22, "#666C90"),
    ]:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.90)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, wl - ty, "#363858", a=0.44)
        for wy in range(ty + 6, int(wl) - 8, 6):
            for wx in range(tx + 3, tx + tw - 4, 5):
                if (wx * 7 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.0, 2.2, "#FFE6A6" if (wx + wy) % 3 else "#F8CAA0", a=0.68)
    # Iconic tapering white TRANSAMERICA PYRAMID (cx=596) w/ louver floor bands!
    px = 596.0
    c.poly("far_horizon", [(px - 14, wl), (px - 2.0, 58), (px + 2.0, 58), (px + 14, wl)], "#E8E6E0")
    c.poly("far_horizon", [(px, wl), (px, 58), (px + 2.0, 58), (px + 14, wl)], "#B4B6C0")
    for ly in range(74, int(wl) - 8, 9):
        hw = 2.0 + (ly - 58.0) * (12.0 / (wl - 58.0))
        c.rect("far_horizon", px - hw + 1.0, ly, hw * 2 - 2.0, 1.1, "#9094A0", a=0.45)
        if ly % 18 == 0:
            c.rect("lit_night", px - hw + 2.5, ly + 1.5, hw * 2 - 5.0, 2.2, "#FFE6A8", a=0.68)
    c.rect("far_horizon", px - 10, 102, 20, 24, "#C8C6C2")
    c.rect("far_horizon", px - 0.9, 44, 1.8, 15, "#F2F0EC")
    c.ellipse("lit_night", px, 44, 1.6, 1.6, "#FFE6A2", a=0.94)
    # Sleek tapered curved SALESFORCE TOWER (cx=666) w/ glowing sky crown & glass ribs!
    sx = 666.0
    c.poly("far_horizon", [(sx - 12, wl), (sx - 11, 78), (sx - 7, 56), (sx + 7, 56), (sx + 11, 78), (sx + 12, wl)], "#5A7E9C")
    for ly in range(74, int(wl) - 8, 10):
        c.rect("far_horizon", sx - 9.5, ly, 19, 1.0, "#8AB2CE", a=0.38)
        if ly % 20 == 0:
            c.rect("lit_night", sx - 7.5, ly + 2.0, 15, 2.4, "#D8F0FA", a=0.58)
    c.rect("far_horizon", sx - 6.5, 58, 13, 12, "#D8EEF6")
    c.rect("lit_night", sx - 6.0, 58.5, 12, 11, "#FFF2C8", a=0.82)
    c.glow_halo(sx, 63, 18, "#FFEEC0", "#8CD2EC", 0.28)


def _draw_bay_and_golden_gate(c: PlaceSceneCanvas) -> None:
    wl, gy = 168.0, c.ground_y
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl, grad=lin_grad(0, wl, 0, gy, "#22587C", "#12324A"))
    for i in range(14):
        c.wave_glint("mid_water", 306 + ((i * 9) % 17) - 8, wl + 6 + i * 3.8, 138 - i * 6.0, 1.8, "#FFE2B2", 0.50 - i * 0.030)
    # Vermilion International-Orange bridge tower reflections in SF Bay!
    for tx_r in (208, 402):
        for ri in range(5):
            c.wave_glint("mid_water", tx_r, wl + 8 + ri * 6.5, 22 - ri * 2.0, 1.8, "#E06648", 0.28 - ri * 0.04)
    for i in range(180):
        c.wave_glint("mid_water", 18 + ((i * 89) % 920), wl + 5 + ((i * 19) % 52), 8 + (i % 4) * 5, 1.0, "#9ED2E6", 0.22 + (i % 3) * 0.06)
    # Pastel reflections of Transamerica & Salesforce towers in SF Bay!
    for tx_s, col_s in [(596, "#EFECE6"), (666, "#9AD4EA")]:
        for ri in range(4):
            c.wave_glint("mid_water", tx_s, wl + 10 + ri * 7.0, 18 - ri * 2.2, 1.8, col_s, 0.24 - ri * 0.04)
    # White-sailed SF Bay sailboat cleanly centered beneath Golden Gate main span (clear of alpaca!)
    sbx, sby = 312.0, wl + 22.0
    c.wave_glint("mid_water", sbx - 6, sby + 3.6, 22, 1.4, "#E6F4F8", 0.44)
    c.poly("mid_water", [(sbx - 11, sby), (sbx + 12, sby), (sbx + 8, sby + 3.2), (sbx - 9, sby + 3.2)], "#F4EEE4")
    c.rect("mid_water", sbx - 0.5, sby - 20, 1.1, 20, "#6E645A")
    c.poly("mid_water", [(sbx + 0.5, sby - 19), (sbx + 0.5, sby - 2.5), (sbx + 10.5, sby - 2.5)], "#F8F4EC")
    c.poly("mid_water", [(sbx - 0.5, sby - 17), (sbx - 0.5, sby - 2.5), (sbx - 7.5, sby - 2.5)], "#EADFC8")

    # HERO LANDMARK: Monumental International-Orange GOLDEN GATE BRIDGE (x=112..498)!
    t1, t2 = 208.0, 402.0
    deck_y = 142.0
    # Open cable_quad catenary suspension cables!
    for ox in (-1.4, 1.4):
        col = "#E46446" if ox < 0 else "#982C1C"
        c.cable_quad("mid_landmark", 112, deck_y, 160, 134, t1, 64, 2.2 if ox < 0 else 1.5, col, steps=14)
        c.cable_quad("mid_landmark", t1, 64, (t1 + t2) * 0.5, 146, t2, 64, 2.4 if ox < 0 else 1.6, col, steps=24)
        c.cable_quad("mid_landmark", t2, 64, 448, 134, 496, deck_y, 2.2 if ox < 0 else 1.5, col, steps=14)
    # Vertical steel suspenders dropping cleanly to deck!
    for sx in range(126, 488, 14):
        if abs(sx - t1) < 10 or abs(sx - t2) < 10:
            continue
        if sx < t1:
            t = (sx - 112.0) / (t1 - 112.0)
            cy = (1 - t) ** 2 * deck_y + 2 * (1 - t) * t * 134 + t * t * 64
        elif sx < t2:
            t = (sx - t1) / (t2 - t1)
            cy = (1 - t) ** 2 * 64 + 2 * (1 - t) * t * 146 + t * t * 64
        else:
            t = (sx - t2) / (496.0 - t2)
            cy = (1 - t) ** 2 * 64 + 2 * (1 - t) * t * 134 + t * t * deck_y
        if cy < deck_y - 2:
            c.rect("mid_landmark", sx - 0.5, cy, 1.0, deck_y - cy, "#C8422C", a=0.80)
    # Concrete anchorage monoliths + steel deck + glowing necklace lights!
    for ax, aw in [(100, 18), (488, 18)]:
        c.poly("mid_landmark", [(ax, wl), (ax + 2, 136), (ax + aw - 2, 136), (ax + aw, wl)], "#B4ABA0")
    c.rect("mid_landmark", 110, deck_y - 1.8, 390, 5.6, "#8F2A1A")
    c.rect("mid_landmark", 110, deck_y - 2.6, 390, 1.6, "#EC7254")
    for dl in range(118, 492, 16):
        c.ellipse("lit_night", dl, deck_y - 1.0, 1.4, 1.4, "#FFE6A2", a=0.92)
    # Twin stepped Art Deco International-Orange suspension towers!
    for tcx in (t1, t2):
        c.rect("mid_landmark", tcx - 12, 62, 5.6, wl - 62, "#C8422C")
        c.rect("mid_landmark", tcx - 12, 62, 2.0, wl - 62, "#EE7658")
        c.rect("mid_landmark", tcx + 6.4, 62, 5.6, wl - 62, "#922818")
        for py in (66, 88, 112, 136):
            c.rect("mid_landmark", tcx - 12.5, py, 25, 4.2, "#B83824")
            c.rect("mid_landmark", tcx - 12.5, py + 4.2, 25, 1.4, "#6A1C12", a=0.58)
        c.ellipse("lit_night", tcx, 59, 2.0, 2.0, "#FF6468", a=0.96)
        c.glow_halo(tcx, 59, 10, "#FF7E68", "#E64030", 0.34)
    # Signature wispy KARL THE FOG ribbons curling gently past the Golden Gate towers!
    c.cirrus_streak(188, 98, 118, 5.2, "#F6F0EC", 0.34)
    c.cirrus_streak(408, 108, 112, 4.8, "#F4ECF0", 0.30)


def _draw_painted_ladies_and_kiosk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic Alamo Square PAINTED LADIES trio right (x=728..954 — mint, blush-coral & butter-ochre!)
    ladies = [
        (728.0, 74.0, 106.0, "#88B6A4", "#5F8A7A", "#EFE6D8"),
        (802.0, 76.0, 98.0, "#E09A8E", "#B87268", "#F8F2E6"),
        (878.0, 76.0, 108.0, "#E8C676", "#C29E52", "#F6EFE2"),
    ]
    for lx, lw, top_y, body_lit, body_sh, trim in ladies:
        c.rect("mid_architecture", lx, top_y, lw, gy - top_y, grad=lin_grad(lx, top_y, lx + lw, top_y, body_lit, body_sh))
        for fi in range(42):
            c.rect("mid_architecture", lx + 4 + ((fi * 29) % int(lw - 8)), top_y + 8 + ((fi * 17) % int(gy - top_y - 16)), 3.6, 1.3, body_sh if fi % 2 else trim, a=0.25)
        for sy in range(int(top_y) + 6, 224, 6):
            c.rect("mid_architecture", lx, sy, lw, 1.0, body_sh, a=0.35)
        # Ornate cream Victorian triangular gable pediment, sunburst medallion & dentil cornice!
        c.poly("mid_architecture", [(lx - 2, top_y), (lx + lw * 0.5, top_y - 24), (lx + lw + 2, top_y)], "#383C4C")
        c.poly("mid_architecture", [(lx + 6, top_y), (lx + lw * 0.5, top_y - 16), (lx + lw - 6, top_y)], body_lit)
        c.ellipse("mid_architecture", lx + lw * 0.5, top_y - 7.5, 4.6, 4.6, trim)
        c.ellipse("mid_architecture", lx + lw * 0.5, top_y - 7.5, 2.2, 2.2, body_sh)
        c.cornice_dentils("mid_architecture", lx + 1, top_y - 2, lw - 2, 5.2, trim, "#FFFFFF", body_sh)
        # Two-story projecting angled Victorian bay windows w/ carved corbel brackets!
        for fl_y in (top_y + 18, top_y + 58):
            c.rect("mid_architecture", lx + 12, fl_y, 34, 28, trim)
            for cx_b in (lx + 15, lx + 28, lx + 41):
                c.rect("mid_architecture", cx_b, fl_y + 28, 2.6, 4.0, body_sh)
            for wx in (lx + 16, lx + 30):
                c.rect("mid_architecture", wx, fl_y + 3, 12, 22, "#2A2E3A")
                c.rect("lit_night", wx + 1.0, fl_y + 4.0, 10, 20, "#FFE092", a=0.82)
                c.rect("lit_night", wx + 5.4, fl_y + 3, 1.0, 22, "#34282E", a=0.90)
        # Paneled stoop door + white wooden steps + iron handrails + golden poppy planters!
        c.rect("mid_architecture", lx + 52, gy - 44, 16, 44, "#2F4E5A")
        c.rect("lit_night", lx + 55, gy - 38, 10, 14, "#FFE296", a=0.88)
        for si in range(3):
            c.rect("mid_architecture", lx + 49 - si * 1.5, gy - 12 + si * 4.0, 22 + si * 3, 3.6, trim)
        c.beam("mid_architecture", lx + 50, gy - 19, lx + 46, gy - 2, 1.2, "#242830")
        c.beam("mid_architecture", lx + 70, gy - 19, lx + 74, gy - 2, 1.2, "#242830")
        c.ellipse("mid_architecture", lx + 24, gy - 2, 8.2, 4.0, "#466E44")
        c.ellipse("mid_architecture", lx + 21, gy - 4.2, 2.2, 2.0, "#F08C2E")
        c.ellipse("mid_architecture", lx + 27, gy - 3.8, 2.2, 2.0, "#F6A83A")

    # Far Left Edge: Cozy Hyde St. Brick & Timber ESPRESSO KIOSK (x=6..94)
    kx, kw = 6.0, 88.0
    c.rect("mid_architecture", kx, 134, kw, gy - 134, grad=lin_grad(kx, 134, kx + kw, 134, "#B85C46", "#883E30"))
    for bi in range(60):
        c.rect("mid_architecture", kx + 4 + ((bi * 31) % 78), 140 + ((bi * 17) % 84), 4.6, 1.9, "#D2765C" if bi % 3 == 0 else "#64261C", a=0.28)
    c.poly("mid_architecture", [(kx - 4, 134), (kx + kw * 0.5, 114), (kx + kw + 4, 134)], "#2E4652")
    c.rect("mid_architecture", kx + 10, 178, kw - 20, gy - 178, "#241E1C")
    c.rect("lit_night", kx + 12, 180, kw - 24, gy - 202, "#FFD27A", a=0.80)
    c.rect("mid_architecture", kx + 20, 198, 22, 13, "#B86E3E", rx=1.2)
    c.rect("lit_night", kx + 20, 198, 22, 13, "#9A562E", a=0.88)
    c.rect("mid_architecture", kx + 12, 211, kw - 24, gy - 211, "#5C3A26")
    c.rect("lit_night", kx + 12, 211, kw - 24, gy - 211, "#44281C", a=0.90)
    for lp_x in (kx + 28, kx + 60):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.0, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.0, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189, 11, "#FFE498", "#E89646", 0.34)
    c.scalloped_awning("mid_architecture", kx + 2, 165, kw - 4, 15, 7, "#C8422C", "#F6F0E4", "#221414")


def _draw_cable_car_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid SF granite promenade (680 flecks!) + embedded twin steel Cable Car rail tracks!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#BCB8B0", "#82827E"))
    for jx in range(42, int(PLACE_VB_W), 70):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#64625E", a=0.34)
    for jy in (gy + 18, gy + 42, gy + 66):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.28)
    for i in range(740):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 19) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#585A56" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    # Embedded steel cable-car rails + central cable slot running across the boulevard!
    c.rect("ground_surface", 0, gy + 1.2, PLACE_VB_W, 2.2, "#464C54")
    c.rect("ground_surface", 0, gy + 4.4, PLACE_VB_W, 1.2, "#2A2E34")
    c.rect("ground_surface", 0, gy + 6.4, PLACE_VB_W, 2.2, "#464C54")

    # HERO FOREGROUND: Iconic Crimson-and-Cream SAN FRANCISCO CABLE CAR (x=518..658)!
    ccx, ccy = 518.0, gy - 42.0
    # Cast undercarriage & steel wheels seated cleanly on rail track!
    c.rect("near_street", ccx + 12, gy - 8, 116, 8.2, "#24262C")
    for wx in (ccx + 28, ccx + 50, ccx + 90, ccx + 112):
        c.ellipse("near_street", wx, gy - 1.5, 5.2, 5.2, "#3C424C")
        c.ellipse("near_street", wx, gy - 1.5, 2.2, 2.2, "#8C949E")
    # Classic crimson lower aprons + open slatted teak benches + cream upper window band!
    c.rect("near_street", ccx, ccy + 20, 140, 15, "#A82A24", rx=1.8)
    c.rect("near_street", ccx + 2, ccy + 23, 136, 2.2, "#E8BA54")
    c.rect("near_street", ccx + 6, ccy + 4, 128, 16, "#F6F0E4")
    # Warm glowing interior passenger windows + vertical grab poles!
    for wx in range(int(ccx) + 12, int(ccx) + 124, 16):
        c.rect("near_street", wx, ccy + 6.5, 11.5, 11, "#2A303A", rx=1.0)
        c.rect("lit_night", wx + 0.8, ccy + 7.2, 10, 9.6, "#FFE296", a=0.92)
    for px_g in (ccx + 6, ccx + 36, ccx + 104, ccx + 134):
        c.rect("near_street", px_g, ccy + 2, 1.8, 32, "#D8BA68")
    # Curved cream & crimson clerestory monitor roof + brass bell + glowing front headlamp!
    c.rect("near_street", ccx - 4, ccy, 148, 5.2, "#A82A24", rx=2.0)
    c.rect("near_street", ccx + 18, ccy - 6.8, 104, 7.2, "#F6F0E4", rx=2.2)
    for mx in range(int(ccx) + 26, int(ccx) + 114, 16):
        c.rect("lit_night", mx, ccy - 4.8, 10, 3.2, "#FFE6A0", a=0.88)
    # Glowing brass front headlamp projecting a warm beam across the rails!
    c.ellipse("near_street", ccx - 2.0, ccy + 26, 3.6, 3.6, "#D8BA54")
    c.ellipse("lit_night", ccx - 2.4, ccy + 26, 3.8, 3.8, "#FFF6CC", a=0.96)
    c.poly("lit_night", [(ccx - 2, ccy + 24), (ccx - 76, gy + 16), (ccx - 76, gy - 6), (ccx - 2, ccy + 29)], grad=lin_grad(ccx - 2, ccy + 26, ccx - 76, gy + 6, "#FFEAA0", "#FFEAA0", 0.34, 0.0))

    # Harbor iron railing flanking center gap + framing lamps + Monterey cypress tree!
    for rx in range(106, 512, 26):
        c.rect("near_street", rx - 0.9, gy - 15, 1.8, 16, "#28303A")
    c.rect("near_street", 102, gy - 16, 412, 2.2, "#28303A")
    for lx in (118, 496, 712):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#243438")
        c.rect("near_street", lx - 5.2, 160, 10.4, 2.2, "#243438")
        c.ellipse("near_street", lx, 155, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 32, gy + 26), (lx - 32, gy + 26)], "#FFD888", a=0.14)
    # Sculpted windswept California Monterey cypress flanking the left vista!
    c.botanical_tree(94, gy + 2, 114, 28, 18, "#2C483C", "#42684C", "#648C5E", "#88B074", "#544036", "#826A58", seed=31, bounce_glow=True)


def build_sf() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/sf",
        "San Francisco",
        "Golden Gate Bridge · Cable Car · Transamerica · Painted Ladies",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_headlands_and_skyline(c)
    _draw_bay_and_golden_gate(c)
    _draw_painted_ladies_and_kiosk(c)
    _draw_cable_car_and_promenade(c)
    return c.to_scene_dict()
